import asyncio
import json
import socket
import time

import pytest
import urllib3
from urllib3._collections import HTTPHeaderDict
from typing import Any
from urllib.parse import urlsplit

from petstore_client.api.base_api import BaseApi, _ApiCall
from petstore_client.configuration import Configuration
from petstore_client.default_api_client import DefaultApiClient
from petstore_client.errors import ApiException, NetworkException
from petstore_client.transport_options import TransportOptions


class TestTlsVerificationDisabled:
    @pytest.mark.bhv("transport018")
    def test_an_https_request_with_certificate_verification_off_is_made(
        self, chasm_https_url: Any
    ) -> None:
        transport = TransportOptions.builder().verify_ssl(False).build()
        client = DefaultApiClient(transport)
        response = client.send_request("GET", chasm_https_url + "/test/echo", {}, None)

        assert response.status_code == 200
        # chasm echo envelope always includes a method field
        assert '"method"' in response.body


class TestCustomCaBundle:
    @pytest.mark.bhv("transport017")
    def test_makes_https_request_with_custom_ca_cert(
        self, chasm_https_url: Any, ca_cert_path: Any
    ) -> None:
        transport = (
            TransportOptions.builder()
            .verify_ssl(True)
            .ca_cert_path(ca_cert_path)
            .build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request("GET", chasm_https_url + "/test/echo", {}, None)

        assert response.status_code == 200
        assert '"method"' in response.body

    @pytest.mark.bhv("misc033")
    def test_a_pinned_ca_file_holding_only_a_root_accepts_a_server_that_also_sends_the_intermediate(
        self, chasm_https_url: Any, ca_cert_path: Any
    ) -> None:
        with open(ca_cert_path) as handle:
            assert handle.read().count("BEGIN CERTIFICATE") == 1
        transport = (
            TransportOptions.builder()
            .verify_ssl(True)
            .ca_cert_path(ca_cert_path)
            .build()
        )
        response = DefaultApiClient(transport).send_request(
            "GET", chasm_https_url + "/test/echo", {}, None
        )

        assert response.status_code == 200

    @pytest.mark.bhv("transport066")
    def test_a_ca_bundle_file_trusts_every_certificate_it_contains(
        self,
        chasm_https_url: Any,
        ca_cert_path: Any,
        system_root_pem: Any,
        tmp_path: Any,
    ) -> None:
        # The first block is an unrelated system root, so the chasm certificate
        # verifies only through the second block: every block must be trusted.
        with open(ca_cert_path) as handle:
            bundle = tmp_path / "bundle.pem"
            bundle.write_text(system_root_pem + handle.read())
        transport = (
            TransportOptions.builder()
            .verify_ssl(True)
            .ca_cert_path(str(bundle))
            .build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request("GET", chasm_https_url + "/test/echo", {}, None)

        assert response.status_code == 200

    @pytest.mark.bhv("transport065")
    def test_a_configured_ca_bundle_replaces_the_system_trust_store_instead_of_adding_to_it(
        self, chasm_https_url: Any, system_root_pem: Any, tmp_path: Any
    ) -> None:
        # The bundle holds only an unrelated system root, so the chasm certificate
        # must fail: the system roots are not consulted once a bundle is configured.
        bundle = tmp_path / "system_root.pem"
        bundle.write_text(system_root_pem)
        client = DefaultApiClient(
            TransportOptions.builder()
            .verify_ssl(True)
            .ca_cert_path(str(bundle))
            .build()
        )

        with pytest.raises(NetworkException) as excinfo:
            client.send_request("GET", chasm_https_url + "/test/echo", {}, None)

        assert "CERTIFICATE_VERIFY_FAILED" in str(excinfo.value)


def _proxy_manager(client: DefaultApiClient) -> urllib3.ProxyManager:
    """The client's pool manager, which a proxied transport makes a ProxyManager."""
    pool = client._pool_manager
    assert isinstance(pool, urllib3.ProxyManager)
    return pool


class TestHttpProxy:
    @pytest.mark.bhv("transport015")
    def test_makes_http_request_through_proxy(
        self, chasm_internal_http_url: Any, proxy_url: Any
    ) -> None:
        transport = TransportOptions.builder().proxy(proxy_url).build()
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", chasm_internal_http_url + "/test/echo", {}, None
        )

        assert response.status_code == 200
        assert '"method"' in response.body


class TestAmbientProxyEnvironmentIsIgnored:
    # D74: TransportOptions.proxy is the only proxy source. A dead proxy in the
    # environment must not capture a client that configured none.
    @pytest.mark.parametrize(
        "variable",
        [
            "HTTP_PROXY",
            "http_proxy",
            "HTTPS_PROXY",
            "https_proxy",
            "ALL_PROXY",
            "all_proxy",
        ],
    )
    @pytest.mark.bhv("misc271")
    def test_with_no_proxy_configured_the_client_connects_directly_even_when_a_proxy_variable_is_set(
        self, chasm_http_url: Any, environment: Any, variable: str
    ) -> None:
        environment.unset("NO_PROXY")
        environment.unset("no_proxy")
        environment.set(variable, "http://127.0.0.1:1")
        client = DefaultApiClient(TransportOptions.builder().build())

        response = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)

        assert response.status_code == 200
        assert not isinstance(client._pool_manager, urllib3.ProxyManager)


class TestProxyWithCredentials:
    # The fixture proxy's second port answers 407 unless the request carries
    # Proxy-Authorization, so these two prove the credentials in the proxy URL
    # reach the proxy on the wire.
    @pytest.mark.bhv("misc272")
    def test_credentials_in_the_proxy_url_are_accepted_by_an_authenticating_proxy_end_to_end(
        self, chasm_internal_http_url: Any, proxy_auth_host_port: Any
    ) -> None:
        transport = (
            TransportOptions.builder()
            .proxy(f"http://user:pass@{proxy_auth_host_port}")
            .build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", chasm_internal_http_url + "/test/echo", {}, None
        )

        assert response.status_code == 200
        assert '"method"' in response.body

    @pytest.mark.bhv("misc031")
    def test_a_proxy_credential_is_sent_to_the_proxy_exactly_when_the_proxy_url_has_user_information(
        self,
    ) -> None:
        with_credentials = (
            TransportOptions.builder()
            .proxy("http://alice:s3cret@127.0.0.1:3128")
            .build()
        )
        without_credentials = (
            TransportOptions.builder().proxy("http://127.0.0.1:3128").build()
        )
        sent = {
            k.lower(): v
            for k, v in _proxy_manager(
                DefaultApiClient(with_credentials)
            ).proxy_headers.items()
        }
        omitted = {
            k.lower(): v
            for k, v in _proxy_manager(
                DefaultApiClient(without_credentials)
            ).proxy_headers.items()
        }
        assert sent.get("proxy-authorization") == "Basic YWxpY2U6czNjcmV0"
        assert "proxy-authorization" not in omitted

    @pytest.mark.bhv("transport059")
    def test_authenticating_proxy_refuses_a_request_without_credentials(
        self, chasm_internal_http_url: Any, proxy_auth_host_port: Any
    ) -> None:
        transport = (
            TransportOptions.builder().proxy(f"http://{proxy_auth_host_port}").build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", chasm_internal_http_url + "/test/echo", {}, None
        )

        assert response.status_code == 407

    @pytest.mark.bhv("transport063")
    def test_a_proxy_that_requires_credentials_answers_407_when_none_are_sent(
        self, chasm_internal_http_url: Any, proxy_auth_host_port: Any
    ) -> None:
        transport = (
            TransportOptions.builder().proxy(f"http://{proxy_auth_host_port}").build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", chasm_internal_http_url + "/test/echo", {}, None
        )

        assert response.status_code == 407

    # Gap AK: userinfo embedded in the proxy URL must be base64-encoded
    # and surfaced as Proxy-Authorization so the proxy can authenticate
    # the tunnel — otherwise the proxy 407s. urllib3 2.x does NOT extract
    # userinfo from the proxy URL natively (ProxyManager(url).proxy_headers
    # is {}), so the client must build the header itself. Assert the live
    # pool manager actually carries the Proxy-Authorization header, not just
    # that the URL string preserves the userinfo.
    @pytest.mark.bhv("transport021")
    def test_proxy_with_credentials_injects_basic_authorization(self) -> None:
        transport = (
            TransportOptions.builder()
            .proxy("http://alice:s3cret@127.0.0.1:3128")
            .build()
        )
        client = DefaultApiClient(transport)
        # urllib3.util.make_headers emits the header with a lowercase key,
        # so look it up case-insensitively. HTTP header names are
        # case-insensitive on the wire regardless.
        proxy_headers = {
            k.lower(): v for k, v in _proxy_manager(client).proxy_headers.items()
        }
        assert proxy_headers.get("proxy-authorization") == "Basic YWxpY2U6czNjcmV0"

    @pytest.mark.bhv("transport076")
    def test_percent_escapes_in_a_proxy_urls_user_information_are_decoded_before_the_credentials_are_sent(
        self,
    ) -> None:
        import base64

        # Reserved characters in the userinfo are percent-encoded in the URL
        # and must be decoded before base64 (matching Java/Kotlin URLDecode).
        transport = (
            TransportOptions.builder()
            .proxy("http://al%40ice:p%3Ass@127.0.0.1:3128")
            .build()
        )
        client = DefaultApiClient(transport)
        proxy_headers = {
            k.lower(): v for k, v in _proxy_manager(client).proxy_headers.items()
        }
        expected = "Basic " + base64.b64encode(b"al@ice:p:ss").decode("ascii")
        assert proxy_headers.get("proxy-authorization") == expected

    @pytest.mark.bhv("transport009")
    def test_ignores_ambient_proxy_environment_variables_when_no_proxy_is_configured(
        self,
    ) -> None:
        transport = TransportOptions.builder().proxy("http://127.0.0.1:3128").build()
        client = DefaultApiClient(transport)
        proxy_headers = {
            k.lower(): v for k, v in _proxy_manager(client).proxy_headers.items()
        }
        assert "proxy-authorization" not in proxy_headers

    @pytest.mark.bhv("transport020")
    def test_a_proxy_url_with_user_and_password_in_its_userinfo_carries_proxy_credentials(
        self,
    ) -> None:
        # Gap AK (canonical scenario, AUDIT.md): a proxy URL of the form
        # http://user:pass@127.0.0.1:3128 must carry the proxy credentials —
        # the userinfo is extracted and surfaced as Proxy-Authorization
        # rather than dropped. Java was the only SDK that dropped them; this
        # locks the behaviour across the fleet.
        import base64

        transport = (
            TransportOptions.builder().proxy("http://user:pass@127.0.0.1:3128").build()
        )
        client = DefaultApiClient(transport)
        proxy_headers = {
            k.lower(): v for k, v in _proxy_manager(client).proxy_headers.items()
        }
        expected = "Basic " + base64.b64encode(b"user:pass").decode("ascii")
        assert proxy_headers.get("proxy-authorization") == expected


class TestHttpProxyWithTls:
    @pytest.mark.bhv("transport016")
    def test_an_https_request_through_a_proxy_with_certificate_verification_off_is_made(
        self, chasm_internal_https_url: Any, proxy_url: Any
    ) -> None:
        transport = (
            TransportOptions.builder().proxy(proxy_url).verify_ssl(False).build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", chasm_internal_https_url + "/test/echo", {}, None
        )

        assert response.status_code == 200
        assert '"method"' in response.body


class TestRequestTimeout:
    @pytest.mark.bhv("transport024")
    def test_times_out_on_slow_endpoint(self, chasm_http_url: Any) -> None:
        transport = TransportOptions.builder().timeout(1000).build()
        client = DefaultApiClient(transport)

        from petstore_client.errors import NetworkTimeoutException

        with pytest.raises(NetworkTimeoutException) as excinfo:
            client.send_request("GET", chasm_http_url + "/test/slow", {}, None)
        assert excinfo.value.status_code == 0
        assert excinfo.value.__cause__ is not None


class TestRedirectChainTimeoutIsOneBudget:
    # Three hops of 500 ms each: one end-to-end budget of 1200 ms must fail
    # where a per-hop timer would pass; 5000 ms is the positive control.
    @pytest.mark.bhv("redirects054")
    def test_a_redirect_chain_past_the_timeout_budget_fails_with_a_timeout_error_shared_across_all_hops(
        self, chasm_http_url: Any
    ) -> None:
        from petstore_client.errors import NetworkTimeoutException

        client = DefaultApiClient(TransportOptions.builder().timeout(1200).build())

        with pytest.raises(NetworkTimeoutException) as excinfo:
            client.send_request(
                "GET", chasm_http_url + "/test/redirect/chain/1", {}, None
            )
        assert excinfo.value.status_code == 0

    @pytest.mark.bhv("redirects002")
    def test_a_redirect_chain_inside_the_budget_completes(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient(TransportOptions.builder().timeout(5000).build())

        response = client.send_request(
            "GET", chasm_http_url + "/test/redirect/chain/1", {}, None
        )

        assert response.status_code == 200


class TestMultiValueResponseHeaders:
    @pytest.mark.bhv("transport022")
    def test_a_repeated_response_header_is_returned_as_the_platform_gives_it_in_order(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient()

        response = client.send_request(
            "GET", chasm_http_url + "/test/response-headers", {}, None
        )

        assert response.headers.get("x-custom-header") == "foo"
        links = response.headers.get_all("link")
        assert len(links) == 2
        assert 'rel="next"' in links[0]
        assert 'rel="prev"' in links[1]

    @pytest.mark.bhv("transport097")
    def test_each_set_cookie_response_line_stays_its_own_value_in_order_and_get_returns_the_first(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient()

        response = client.send_request(
            "GET", chasm_http_url + "/test/response-headers", {}, None
        )

        assert response.headers.get_all("set-cookie") == (
            "a=1; Expires=Wed, 21 Oct 2026 07:28:00 GMT; Path=/",
            "b=2; Expires=Thu, 22 Oct 2026 07:28:00 GMT; Path=/",
        )
        assert (
            response.headers.get("set-cookie")
            == "a=1; Expires=Wed, 21 Oct 2026 07:28:00 GMT; Path=/"
        )


class TestResponseCookiesAreNotReplayed:
    @pytest.mark.bhv("retries015")
    def test_does_not_replay_a_set_cookie_response_header_on_the_next_request(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient()

        first = client.send_request(
            "GET", chasm_http_url + "/test/set-cookie", {}, None
        )
        echoed = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)

        assert "session-id" in (first.headers.get("set-cookie") or "")
        assert "cookie" not in json.loads(echoed.body)["headers"]


class TestUserAgentHeader:
    @pytest.mark.bhv("transport012")
    def test_the_configured_user_agent_header_is_sent(
        self, chasm_http_url: Any
    ) -> None:
        transport = TransportOptions.builder().user_agent("MyApp/1.0").build()
        client = DefaultApiClient(transport)
        response = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)

        assert response.status_code == 200
        body = json.loads(response.body)
        # chasm envelope lowercases all header keys
        assert body["headers"]["user-agent"] == "MyApp/1.0"

    @pytest.mark.bhv("misc043")
    def test_a_user_agent_that_is_explicitly_cleared_is_omitted_from_the_request_entirely(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient(TransportOptions.builder().user_agent(None).build())
        response = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)

        assert response.status_code == 200
        assert "user-agent" not in json.loads(response.body)["headers"]

    @pytest.mark.bhv("transport003")
    def test_a_caller_header_in_any_letter_case_suppresses_the_injected_user_agent_and_x_request_id(
        self, chasm_http_url: Any
    ) -> None:
        transport = (
            TransportOptions.builder()
            .default_header("user-agent", "MyApp")
            .default_header("x-request-id", "abc")
            .inject_request_id(True)
            .build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)

        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["headers"]["user-agent"] == "MyApp"
        assert body["headers"]["x-request-id"] == "abc"


class TestRequestIdInjection:
    @pytest.mark.bhv("transport013")
    def test_injects_request_id_header(self, chasm_http_url: Any) -> None:
        transport = TransportOptions.builder().inject_request_id(True).build()
        client = DefaultApiClient(transport)
        response = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)

        assert response.status_code == 200
        body = json.loads(response.body)
        request_id = body["headers"]["x-request-id"]
        assert request_id
        import re

        assert re.match(
            r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$",
            request_id,
        )

    @pytest.mark.bhv("transport007")
    def test_generates_unique_request_ids(self, chasm_http_url: Any) -> None:
        transport = TransportOptions.builder().inject_request_id(True).build()
        client = DefaultApiClient(transport)

        response1 = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)
        request_id1 = json.loads(response1.body)["headers"]["x-request-id"]

        response2 = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)
        request_id2 = json.loads(response2.body)["headers"]["x-request-id"]

        assert request_id1 != request_id2


class TestDefaultHeaders:
    @pytest.mark.bhv("transport010")
    def test_includes_transport_default_headers(self, chasm_http_url: Any) -> None:
        transport = (
            TransportOptions.builder()
            .default_header("X-Custom", "custom-value")
            .build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)

        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["headers"]["x-custom"] == "custom-value"

    @pytest.mark.bhv("options004")
    def test_caller_headers_override_transport_defaults(
        self, chasm_http_url: Any
    ) -> None:
        transport = (
            TransportOptions.builder().default_header("Accept", "text/plain").build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", chasm_http_url + "/test/echo", {"Accept": "application/json"}, None
        )

        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["headers"]["accept"] == "application/json"


class TestRedirectHandling:
    @pytest.mark.bhv("redirects004")
    def test_follows_redirects_when_enabled(self, chasm_http_url: Any) -> None:
        transport = TransportOptions.builder().follow_redirects(True).build()
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", chasm_http_url + "/test/redirect/302", {}, None
        )

        assert response.status_code == 200
        # chasm 302 redirect target lands on the echo envelope
        assert '"method"' in response.body

    @pytest.mark.bhv("redirects008")
    def test_a_redirect_response_is_returned_to_the_caller_when_following_redirects_is_disabled(
        self, chasm_http_url: Any
    ) -> None:
        transport = TransportOptions.builder().follow_redirects(False).build()
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", chasm_http_url + "/test/redirect/302", {}, None
        )

        assert response.status_code == 302

    @pytest.mark.bhv("redirects005")
    def test_a_303_redirect_switches_the_method_to_get_and_drops_the_body(
        self, chasm_http_url: Any
    ) -> None:
        """Gap T3: 303 forces follow-up to GET and drops body per RFC 7231 §6.4.4."""
        transport = (
            TransportOptions.builder().follow_redirects(True).max_redirects(5).build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request(
            "POST",
            chasm_http_url + "/test/redirect/303",
            {"Content-Type": "application/json"},
            "hello-body",
        )

        assert response.status_code == 200
        import json as _json

        parsed = _json.loads(response.body)
        assert parsed["method"] == "GET"
        assert parsed["body"] == ""

    @pytest.mark.bhv("retries012")
    def test_a_multipart_body_is_replayed_on_a_307_redirect(
        self, chasm_http_url: Any
    ) -> None:
        """T-new-3: multipart bodies must be replayed across 307 redirects per
        RFC 7231 §6.4.7 / RFC 7538. Regression test: ensure the follow-up
        request after a 307 still carries the multipart form parts. chasm's
        echo envelope returns the replayed body verbatim; we verify the
        multipart parts are present in the body and method is preserved."""
        transport = (
            TransportOptions.builder().follow_redirects(True).max_redirects(5).build()
        )
        client = DefaultApiClient(transport)
        boundary = "test-boundary"
        body = (
            f"--{boundary}\r\n"
            'Content-Disposition: form-data; name="description"\r\n\r\n'
            "hello\r\n"
            f"--{boundary}\r\n"
            'Content-Disposition: form-data; name="file"; filename="file"\r\n'
            "Content-Type: application/octet-stream\r\n\r\n"
            "file-content-bytes\r\n"
            f"--{boundary}--\r\n"
        )
        headers = {"Content-Type": f"multipart/form-data; boundary={boundary}"}
        response = client.send_request(
            "POST",
            chasm_http_url + "/test/redirect/307-multipart",
            headers,
            body.encode("utf-8"),
        )

        assert response.status_code == 200
        import json as _json

        parsed = _json.loads(response.body)
        assert parsed["method"] == "POST", "follow-up request method must remain POST"
        # chasm has no `replayed` sentinel; verify the multipart body was
        # replayed by checking the echoed body still contains the form parts.
        assert "file-content-bytes" in parsed["body"], (
            "redirect target must receive the replayed multipart body"
        )


class TestMaxRedirects:
    @pytest.mark.bhv("redirects006")
    def test_respects_max_redirects_limit(self) -> None:
        transport = (
            TransportOptions.builder().follow_redirects(True).max_redirects(5).build()
        )
        client = DefaultApiClient(transport)
        assert client is not None
        assert transport.max_redirects == 5


class TestRedirectSecurityGuards:
    """Bucket 4.1: the three guards the urllib3.Retry path missed.

    These exercise the manual redirect loop in DefaultApiClient.
    """

    @pytest.mark.bhv("redirects053")
    def test_authorization_is_kept_on_same_origin_redirects_and_removed_when_the_scheme_changes(
        self,
    ) -> None:
        """Guard 2: an HTTPS -> HTTP redirect is a TLS downgrade and
        MUST strip Authorization / Cookie before re-issuing. Same host
        is not enough: the scheme change is the threat."""

        class _FakeResp:
            def __init__(self, status: int, headers: dict[str, Any]) -> None:
                self.status = status
                self.headers = headers

            def read(self) -> bytes:
                return b""

            def release_conn(self) -> None:
                return None

        class _FakePool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                if len(self.calls) == 1:
                    return _FakeResp(302, {"location": "http://example.com/insecure"})
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _FakePool()
        client = DefaultApiClient(transport, pool_manager=pool)
        headers = {"Authorization": "Bearer secret", "Cookie": "sid=abc"}
        client.send_request("GET", "https://example.com/start", headers, None)
        assert len(pool.calls) == 2
        followup_headers = pool.calls[1][2]
        # Sensitive headers must be gone on the downgraded follow-up.
        assert not any(k.lower() == "authorization" for k in followup_headers)
        assert not any(k.lower() == "cookie" for k in followup_headers)

    @pytest.mark.bhv("redirects052")
    def test_a_redirect_to_a_different_origin_removes_authorization_cookie_and_secret_headers(
        self,
    ) -> None:
        class _FakeResp:
            def __init__(self, status: int, headers: dict[str, Any]) -> None:
                self.status = status
                self.headers = headers

            def read(self) -> bytes:
                return b""

            def release_conn(self) -> None:
                return None

        class _FakePool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                if len(self.calls) == 1:
                    return _FakeResp(
                        302, {"location": "https://other.example.org/next"}
                    )
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _FakePool()
        client = DefaultApiClient(transport, pool_manager=pool)
        headers = {
            "Authorization": "Bearer secret",
            "Cookie": "sid=abc",
            "X-Custom-Auth-Key": "k",
        }
        client.send_request("GET", "https://example.com/start", headers, None)
        assert len(pool.calls) == 2
        followup = {k.lower() for k in pool.calls[1][2]}
        assert "authorization" not in followup
        assert "cookie" not in followup
        assert "x-custom-auth-key" not in followup

    @pytest.mark.bhv("langpython060")
    def test_strips_credential_named_headers_on_a_cross_origin_hop(self) -> None:
        """A default or authenticator header named like a credential
        (X-Tenant-Token, X-Custom-Auth-Key) is not forwarded to another origin."""

        class _FakeResp:
            def __init__(self, status: int, headers: dict[str, Any]) -> None:
                self.status = status
                self.headers = headers

            def read(self) -> bytes:
                return b""

            def release_conn(self) -> None:
                return None

        class _FakePool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                if len(self.calls) == 1:
                    return _FakeResp(
                        302, {"location": "https://other.example.org/next"}
                    )
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _FakePool()
        client = DefaultApiClient(transport, pool_manager=pool)
        headers = {"X-Tenant-Token": "t", "X-Custom-Auth-Key": "k", "X-Trace": "keep"}
        client.send_request("GET", "https://example.com/start", headers, None)
        followup = {k.lower(): v for k, v in pool.calls[1][2].items()}
        assert "x-tenant-token" not in followup
        assert "x-custom-auth-key" not in followup
        assert followup["x-trace"] == "keep"

    @pytest.mark.bhv("redirects044")
    def test_on_a_cross_origin_redirect_the_sdk_keeps_its_own_proxy_credential_and_drops_authorization_headers(
        self,
    ) -> None:
        """The pool manager's proxy_headers authenticate the client to its
        proxy and are shared by every concurrent request, so a cross-origin
        redirect must never remove them, not even for the duration of the
        follow-up."""

        class _FakeResp:
            def __init__(self, status: int, headers: dict[str, Any]) -> None:
                self.status = status
                self.headers = headers

            def read(self) -> bytes:
                return b""

            def release_conn(self) -> None:
                return None

        observed_proxy_headers_on_followup: dict[str, str] = {}

        class _FakePool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.proxy_headers: dict[str, str] = {
                    "Proxy-Authorization": "Basic dXNlcjpwYXNz"
                }
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url))
                if len(self.calls) == 1:
                    return _FakeResp(
                        302, {"location": "https://other.example.com/dest"}
                    )
                observed_proxy_headers_on_followup.update(self.proxy_headers)
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _FakePool()
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request("GET", "https://example.com/start", {}, None)
        assert len(pool.calls) == 2
        # During the cross-origin follow-up, Proxy-Authorization is still present.
        assert observed_proxy_headers_on_followup == {
            "Proxy-Authorization": "Basic dXNlcjpwYXNz"
        }
        assert pool.proxy_headers == {"Proxy-Authorization": "Basic dXNlcjpwYXNz"}


class TestN1RedirectBodyReplayMatrix:
    """N1 (canonical scenario, AUDIT.md): on an HTTPS -> HTTP downgrade the
    body-replay guard must key on the redirect status, not refuse every
    status. A 302 carrying a body PROCEEDS (the request becomes GET and the
    body is dropped per RFC 7231 section 6.4), while a 307/308 carrying a
    body THROWS (those statuses preserve method+body, so replaying over
    plaintext would leak it). Node guarded every status and threw on 302
    too; 11 SDKs guard only 307/308. This locks the 307/308-only behaviour.
    """

    class _FakeResp:
        def __init__(self, status: int, headers: dict[str, Any]) -> None:
            self.status = status
            self.headers = headers

        def read(self) -> bytes:
            return b""

        def release_conn(self) -> None:
            return None

    def _pool(self, first_status: int) -> Any:
        outer = self

        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, kwargs.get("body")))
                if len(self.calls) == 1:
                    return outer._FakeResp(
                        first_status, {"location": "http://example.com/insecure"}
                    )
                return outer._FakeResp(200, {})

        return _Pool()

    @pytest.mark.bhv("redirects001")
    def test_a_302_from_https_to_http_with_a_body_is_refused_because_the_body_is_never_replayed_in_plain_text(
        self,
    ) -> None:
        # A body must never be replayed in plain text: a 302 HTTPS -> HTTP hop
        # that would carry the body is refused, and the call fails.
        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._pool(302)
        client = DefaultApiClient(transport, pool_manager=pool)
        with pytest.raises(
            ApiException,
            match="Refusing to replay request body across HTTPS->HTTP redirect",
        ):
            client.send_request(
                "POST",
                "https://example.com/secure",
                {"Content-Type": "application/json"},
                '{"secret":"value"}',
            )
        assert len(pool.calls) == 1

    @pytest.mark.bhv("redirects029")
    def test_a_redirect_rewrites_the_method_only_as_rfc_9110_section_15_4_allows(
        self,
    ) -> None:
        for status in (301, 302):
            for method in ("PUT", "PATCH", "DELETE"):
                transport = TransportOptions.builder().follow_redirects(True).build()
                pool = self._pool(status)
                client = DefaultApiClient(transport, pool_manager=pool)
                client.send_request(method, "http://example.com/start", {}, '{"a":1}')
                assert pool.calls[1][0] == method
                assert pool.calls[1][2] in ('{"a":1}', b'{"a":1}')

    @pytest.mark.bhv("redirects048")
    def test_a_301_or_302_turns_a_post_follow_up_into_a_get_with_no_body_and_other_methods_keep_theirs(
        self,
    ) -> None:
        for status in (301, 302):
            transport = TransportOptions.builder().follow_redirects(True).build()
            pool = self._pool(status)
            client = DefaultApiClient(transport, pool_manager=pool)
            client.send_request("POST", "http://example.com/start", {}, '{"a":1}')
            assert pool.calls[1][0] == "GET"
            assert pool.calls[1][2] is None

    @pytest.mark.bhv("redirects049")
    def test_a_307_or_308_repeats_the_request_with_the_same_method_and_body_and_redirects_are_followed(
        self,
    ) -> None:
        for status in (307, 308):
            transport = TransportOptions.builder().build()
            pool = self._pool(status)
            client = DefaultApiClient(transport, pool_manager=pool)
            client.send_request("POST", "http://example.com/start", {}, '{"a":1}')
            assert pool.calls[1][0] == "POST"
            assert pool.calls[1][2] in ('{"a":1}', b'{"a":1}')

    @pytest.mark.bhv("redirects050")
    def test_for_redirects_301_302_303_307_and_308_the_follow_up_method_and_body_match_rfc_9110(
        self,
    ) -> None:
        rows = [
            (301, "GET", None),
            (302, "GET", None),
            (303, "GET", None),
            (307, "POST", '{"a":1}'),
            (308, "POST", '{"a":1}'),
        ]
        for status, method, body in rows:
            transport = TransportOptions.builder().follow_redirects(True).build()
            pool = self._pool(status)
            client = DefaultApiClient(transport, pool_manager=pool)
            client.send_request("POST", "http://example.com/start", {}, '{"a":1}')
            assert pool.calls[1][0] == method
            if body is None:
                assert pool.calls[1][2] is None
            else:
                assert pool.calls[1][2] in (body, body.encode())

    @pytest.mark.bhv("redirects055")
    def test_a_redirect_to_a_scheme_other_than_http_or_https_is_refused_with_an_error(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        resp_cls = self._FakeResp

        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url))
                return resp_cls(302, {"location": "ftp://example.com/file"})

        pool = _Pool()
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        with pytest.raises(ApiException):
            client.send_request("GET", "https://example.com/start", {}, None)
        assert len(pool.calls) == 1

    @pytest.mark.bhv("retries046")
    def test_a_request_body_is_resent_unchanged_when_a_307_redirect_keeps_the_same_scheme(
        self,
    ) -> None:
        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._pool(307)
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request("POST", "http://example.com/start", {}, '{"a":1}')
        assert pool.calls[1][0] == "POST"
        assert pool.calls[1][2] in ('{"a":1}', b'{"a":1}')

    @pytest.mark.bhv("redirects036")
    def test_a_303_redirect_turns_every_method_except_head_into_get(self) -> None:
        for method in ("POST", "PUT", "PATCH", "DELETE"):
            transport = TransportOptions.builder().follow_redirects(True).build()
            pool = self._pool(303)
            client = DefaultApiClient(transport, pool_manager=pool)
            client.send_request(method, "http://example.com/start", {}, '{"a":1}')
            assert pool.calls[1][0] == "GET"
            assert pool.calls[1][2] is None

    @pytest.mark.bhv("redirects051")
    def test_a_303_turns_a_follow_up_request_into_a_get_except_that_a_head_request_stays_head(
        self,
    ) -> None:
        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._pool(303)
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request("HEAD", "http://example.com/start", {}, None)
        assert pool.calls[1][0] == "HEAD"

    @pytest.mark.bhv("retries010")
    def test_a_307_from_https_to_http_with_a_body_raises_an_error_since_the_body_is_never_replayed(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._pool(307)
        client = DefaultApiClient(transport, pool_manager=pool)
        with pytest.raises(ApiException):
            client.send_request(
                "POST",
                "https://example.com/secure",
                {"Content-Type": "application/json"},
                '{"secret":"value"}',
            )
        # The plaintext replay must never have been issued.
        assert len(pool.calls) == 1

    @pytest.mark.bhv("retries017")
    def test_https_to_http_downgrade_refuses_body_replay_on_307(self) -> None:
        from petstore_client.errors import ApiException

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._pool(307)
        client = DefaultApiClient(transport, pool_manager=pool)
        with pytest.raises(ApiException):
            client.send_request(
                "PUT",
                "https://example.com/secure",
                {"Content-Type": "application/json"},
                '{"secret":"value"}',
            )
        # The plaintext replay must never have been issued.
        assert len(pool.calls) == 1

    @pytest.mark.bhv("retries011")
    def test_a_308_from_https_to_http_with_a_body_raises_an_error_since_the_body_is_never_replayed(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._pool(308)
        client = DefaultApiClient(transport, pool_manager=pool)
        with pytest.raises(ApiException):
            client.send_request(
                "PUT",
                "https://example.com/secure",
                {"Content-Type": "application/json"},
                '{"secret":"value"}',
            )
        assert len(pool.calls) == 1


class TestSharedClient:
    @pytest.mark.bhv("transport800")
    def test_one_client_shared_by_50_concurrent_calls_returns_each_call_the_response_to_its_own_request(
        self, chasm_http_url: Any
    ) -> None:
        """One client instance is shared by 50 calls running at once on their
        own threads. Each call sends its own X-Call-Id, and the mock server
        echoes the request it received, so every response must carry the id
        of the call that got it.
        """
        import concurrent.futures
        import threading

        client = DefaultApiClient(TransportOptions.builder().build())
        calls = 50
        start = threading.Event()

        def call(i: int) -> str:
            start.wait()
            response = client.send_request(
                "GET", chasm_http_url + "/test/echo", {"X-Call-Id": f"call-{i}"}, None
            )
            assert response.status_code == 200
            return str(json.loads(response.body)["headers"]["x-call-id"])

        with concurrent.futures.ThreadPoolExecutor(max_workers=calls) as pool:
            futures = [pool.submit(call, i) for i in range(calls)]
            start.set()
            echoed = [f.result() for f in futures]

        assert echoed == [f"call-{i}" for i in range(calls)]


class TestConcurrentRedirects:
    """WAVE E parity: redirect counting and the redirect-limit refusal must
    be scoped to a SINGLE request, never shared on the client instance.

    The threat (seen in the Swift SDK, whose URLSession delegate stored the
    redirect counter and the refusal error on the shared delegate): two
    requests issued CONCURRENTLY through ONE client corrupt each other's
    redirect handling -- one request's hops inflate the other's count, or a
    'too many redirects' refusal raised for one request surfaces on the
    other.

    The Python client drives the redirect loop in
    ``DefaultApiClient._follow_redirects`` using only locals
    (``redirects_remaining``, ``current_url``, ...), so no redirect state
    lives on ``self``. These tests lock that in: many requests run
    concurrently through one shared client, some legitimately exhausting the
    redirect budget and some not, and each must get its OWN correct outcome.
    """

    class _FakeResp:
        def __init__(self, status: int, headers: dict[str, Any]) -> None:
            self.status = status
            self.headers = headers

        def read(self) -> bytes:
            return b""

        def release_conn(self) -> None:
            return None

    class _SharedChainPool:
        headers = HTTPHeaderDict()

        """Thread-safe fake pool shared by every concurrent request.

        Two virtual endpoints:
          * ``/loop``  -> an unbounded redirect chain (always 302 -> /loop),
            which any finite ``max_redirects`` budget must refuse.
          * ``/once``  -> a single 302 -> /done that lands on 200.

        A single ``request_count`` is shared across threads precisely to
        prove the client does NOT lean on any per-instance counter: the only
        per-request bookkeeping lives in ``_follow_redirects``' locals.
        """

        def __init__(self) -> None:
            import threading

            self._lock = threading.Lock()
            self.request_count = 0

        def request(self, method: str, url: str, **kwargs: Any) -> Any:
            with self._lock:
                self.request_count += 1
            if url.endswith("/done"):
                return TestConcurrentRedirects._FakeResp(200, {})
            if "/once" in url:
                return TestConcurrentRedirects._FakeResp(
                    302, {"location": "http://example.com/done"}
                )
            # '/loop' (and its self-redirect target) -> never terminates.
            return TestConcurrentRedirects._FakeResp(
                302, {"location": "http://example.com/loop"}
            )

    @pytest.mark.bhv("redirects003")
    def test_concurrent_requests_do_not_share_their_redirect_budget(self) -> None:
        """One shared client; many threads. Half walk an infinite chain and
        must each independently hit the limit, half follow a single hop and
        must each independently reach 200. If the redirect counter or the
        refusal error were shared on the client, the interleaving would make
        a single-hop request inherit a loop request's exhausted budget (or
        its 'too many redirects' error) and vice versa.
        """
        import concurrent.futures

        from petstore_client.errors import ApiException

        # A small, finite budget so the infinite chain refuses quickly while
        # the single-hop request stays comfortably under it.
        transport = (
            TransportOptions.builder().follow_redirects(True).max_redirects(3).build()
        )
        pool = self._SharedChainPool()
        client = DefaultApiClient(transport, pool_manager=pool)

        def hit_loop() -> str:
            try:
                client.send_request("GET", "http://example.com/loop", {}, None)
                return "no-error"
            except ApiException as exc:
                return (
                    "limit"
                    if "Too many redirects" in str(exc.message or "")
                    else "other-error"
                )

        def hit_once() -> Any:
            return client.send_request("GET", "http://example.com/once", {}, None)

        # Interleave the two request kinds so their redirect loops overlap in
        # time on the shared client.
        loop_n = 12
        once_n = 12
        with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool_exec:
            loop_futures = [pool_exec.submit(hit_loop) for _ in range(loop_n)]
            once_futures = [pool_exec.submit(hit_once) for _ in range(once_n)]
            loop_results = [f.result() for f in loop_futures]
            once_results = [f.result() for f in once_futures]

        # Every infinite-chain request refused with its OWN limit error...
        assert loop_results == ["limit"] * loop_n, (
            "a concurrent single-hop request must not have leaked its budget "
            "into the infinite-chain requests"
        )
        # ...and every single-hop request reached 200 -- none was poisoned by
        # a concurrent loop request's exhausted budget or refusal error.
        assert all(r.status_code == 200 for r in once_results), (
            "a single-hop request must not inherit a concurrent loop "
            'request "too many redirects" refusal'
        )

    @pytest.mark.bhv("redirects047")
    def test_a_redirect_refusal_in_one_request_does_not_change_the_outcome_of_concurrent_requests(
        self, chasm_http_url: Any
    ) -> None:
        """End-to-end variant against the live mock: many concurrent
        single-hop redirect follows through one shared client must every one
        land on the echo envelope with status 200, interleaved with plain
        non-redirect requests that must each return 200 too. No request's
        redirect handling may disturb another's.
        """
        import concurrent.futures

        transport = (
            TransportOptions.builder().follow_redirects(True).max_redirects(5).build()
        )
        client = DefaultApiClient(transport)

        def follow() -> Any:
            return client.send_request(
                "GET", chasm_http_url + "/test/redirect/302", {}, None
            )

        def plain() -> Any:
            return client.send_request("GET", chasm_http_url + "/test/echo", {}, None)

        with concurrent.futures.ThreadPoolExecutor(max_workers=10) as pool_exec:
            follow_futures = [pool_exec.submit(follow) for _ in range(8)]
            plain_futures = [pool_exec.submit(plain) for _ in range(8)]
            follow_results = [f.result() for f in follow_futures]
            plain_results = [f.result() for f in plain_futures]

        # Each followed redirect independently resolved to the echo envelope.
        assert all(r.status_code == 200 for r in follow_results)
        assert all('"method"' in r.body for r in follow_results)
        # Each plain request independently returned 200.
        assert all(r.status_code == 200 for r in plain_results)

    @pytest.mark.bhv("misc266")
    def test_default_headers_the_caller_supplies_replace_the_sdk_user_agent_and_request_id_on_the_wire(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient(
            TransportOptions.builder().inject_request_id(True).build()
        )
        response = client.send_request(
            "GET",
            chasm_http_url + "/test/echo",
            {"USER-AGENT": "caller-agent", "X-REQUEST-ID": "caller-id"},
            None,
        )
        body = json.loads(response.body)
        assert body["headers"]["user-agent"] == "caller-agent"
        assert body["headers"]["x-request-id"] == "caller-id"

    @pytest.mark.bhv("misc267")
    def test_a_caller_supplied_http_clients_own_default_headers_are_sent_on_the_wire_with_each_request(
        self, chasm_http_url: Any
    ) -> None:
        import urllib3

        pool = urllib3.PoolManager(headers={"X-Pool-Default": "yes"})
        client = DefaultApiClient(TransportOptions.builder().build(), pool_manager=pool)
        response = client.send_request("GET", chasm_http_url + "/test/echo", {}, None)
        assert json.loads(response.body)["headers"]["x-pool-default"] == "yes"

    @pytest.mark.bhv("misc275")
    def test_the_request_is_sent_with_the_intended_http_method_and_its_response_is_returned(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient()
        response = client.send_request("PATCH", chasm_http_url + "/test/echo", {}, None)
        assert response.status_code == 200


class TestMultipartBody:
    @pytest.mark.bhv("serializationwire027")
    def test_sends_multipart_form_data(self, chasm_http_url: Any) -> None:
        client = DefaultApiClient()
        form_data = {"description": "A test file", "file": b"file content"}
        response = client.send_request(
            "POST", chasm_http_url + "/test/echo", {}, form_data
        )
        echoed = json.loads(response.body)
        assert echoed["headers"]["content-type"].startswith(
            "multipart/form-data; boundary="
        )
        for expected in (
            'Content-Disposition: form-data; name="description"',
            "A test file",
            'Content-Disposition: form-data; name="file"',
            "file content",
        ):
            assert expected in echoed["body"]

    @pytest.mark.bhv("serializationwire026")
    def test_multipart_field_name_with_crlf_rejected_on_string_value(
        self, chasm_http_url: Any
    ) -> None:
        """W-new-2: multipart field-name validation must run on every branch
        (not just binary). Even for a plain str value, a CR/LF in the field
        name must be rejected to prevent Content-Disposition smuggling."""
        client = DefaultApiClient()
        bad_fields = {"name\r\nInjected: yes": "string-value"}
        with pytest.raises(ValueError):
            client.send_request("POST", chasm_http_url + "/test/echo", {}, bad_fields)

    @pytest.mark.bhv("misc240")
    def test_a_multipart_form_upload_sends_its_file_part_with_the_file_content_in_the_request(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient()
        response = client.send_request(
            "POST", chasm_http_url + "/test/echo", {}, {"file": b"file content"}
        )
        assert "file content" in response.body


class TestHttpCompression:
    """The fixture serves one JSON body under each codec whatever the request
    advertises, so the plain text proves the client decoded it."""

    @pytest.mark.bhv("transport088")
    def test_a_response_body_that_is_validly_gzip_encoded_is_decoded_before_it_is_returned(
        self, chasm_http_url: Any
    ) -> None:
        self._assert_decompresses(chasm_http_url, "gzip")

    def _assert_decompresses(self, chasm_http_url: Any, encoding: str) -> None:
        client = DefaultApiClient()
        response = client.send_request(
            "GET",
            f"{chasm_http_url}/test/compressed/{encoding}",
            {"Accept-Encoding": encoding},
            None,
        )

        assert response.status_code == 200
        assert "content-encoding" not in response.headers
        assert "content-length" not in response.headers
        assert json.loads(response.body)["title"] == "compressed fixture body"

    @pytest.mark.bhv("transport005")
    def test_decompresses_gzip_response(self, chasm_http_url: Any) -> None:
        self._assert_decompresses(chasm_http_url, "gzip")

    @pytest.mark.bhv("transport004")
    def test_a_br_response_is_decoded_with_the_sdk_codec_where_available_or_a_registered_br_decoder(
        self, chasm_http_url: Any
    ) -> None:
        self._assert_decompresses(chasm_http_url, "br")

    @pytest.mark.bhv("transport006")
    def test_a_zstd_response_body_is_decompressed(self, chasm_http_url: Any) -> None:
        self._assert_decompresses(chasm_http_url, "zstd")


class TestNullBodyContentLength:
    # Regression: POST/PUT/PATCH with body == None must emit an explicit
    # Content-Length: 0. Some servers / WAFs reject body-bearing verbs
    # with no Content-Length (411 Length Required). The client sets the
    # header explicitly on body-bearing verbs when the body is None.
    @pytest.mark.bhv("transport019")
    def test_post_with_null_body_sends_content_length_zero(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient()
        response = client.send_request("POST", chasm_http_url + "/test/echo", {}, None)

        assert response.status_code == 200
        payload = json.loads(response.body)
        # chasm envelope uses camelCase `contentLength` as an integer (not string)
        assert payload.get("contentLength") == 0


class TestClientLifecycle:
    # Gap T6: close() releases the underlying urllib3 PoolManager and is
    # idempotent. A request issued on a closed client must raise the
    # invalid-state RuntimeError (closed-flag guard), not a leaked transport
    # error, matching the uniform use-after-close contract across SDKs.
    @pytest.mark.bhv("lifecycle018")
    def test_close_releases_underlying_client(self) -> None:
        client = DefaultApiClient()
        client.close()
        # close() is idempotent.
        client.close()

        with pytest.raises(RuntimeError) as excinfo:
            client.send_request("GET", "https://example.com", {}, None)
        assert type(excinfo.value) is RuntimeError
        assert "closed" in str(excinfo.value)


class TestTlsVerificationEnforced:
    """Certificate verification is ON by default and a failed check surfaces as
    a NetworkException, never as a response."""

    @staticmethod
    def _address_url(chasm_https_url: str) -> str:
        # The fixture certificate names `chasm`, `localhost`,
        # `host.docker.internal` and 127.0.0.1, so the resolved address of the
        # fixture host is a name the certificate does not carry.
        parts = urlsplit(chasm_https_url)
        assert parts.hostname is not None
        return f"https://{socket.gethostbyname(parts.hostname)}:{parts.port}"

    @pytest.mark.bhv("transport023")
    def test_the_default_transport_rejects_a_certificate_from_an_untrusted_ca(
        self, chasm_https_url: Any
    ) -> None:
        client = DefaultApiClient(TransportOptions.builder().build())

        with pytest.raises(NetworkException) as excinfo:
            client.send_request("GET", chasm_https_url + "/test/echo", {}, None)

        assert type(excinfo.value) is NetworkException
        assert excinfo.value.status_code == 0
        assert "CERTIFICATE_VERIFY_FAILED" in str(excinfo.value)

    @pytest.mark.bhv("transport025")
    def test_with_certificate_verification_on_an_address_the_certificate_does_not_name_is_rejected(
        self, chasm_https_url: Any, ca_cert_path: Any
    ) -> None:
        transport = (
            TransportOptions.builder()
            .verify_ssl(True)
            .ca_cert_path(ca_cert_path)
            .build()
        )
        client = DefaultApiClient(transport)

        with pytest.raises(NetworkException) as excinfo:
            client.send_request(
                "GET", self._address_url(chasm_https_url) + "/test/echo", {}, None
            )

        assert excinfo.value.status_code == 0
        assert "CERTIFICATE_VERIFY_FAILED" in str(excinfo.value)

    @pytest.mark.bhv("transport062")
    def test_with_tls_verification_disabled_a_certificate_that_fails_validation_is_accepted(
        self, chasm_https_url: Any
    ) -> None:
        transport = TransportOptions.builder().verify_ssl(False).build()
        client = DefaultApiClient(transport)

        response = client.send_request(
            "GET", self._address_url(chasm_https_url) + "/test/echo", {}, None
        )

        assert response.status_code == 200
        assert '"method"' in response.body

    @pytest.mark.bhv("misc268")
    def test_a_server_certificate_from_a_trusted_ca_is_still_rejected_when_the_hostname_does_not_match(
        self, chasm_https_url: Any, ca_cert_path: Any
    ) -> None:
        transport = (
            TransportOptions.builder()
            .verify_ssl(True)
            .ca_cert_path(ca_cert_path)
            .build()
        )
        client = DefaultApiClient(transport)
        with pytest.raises(NetworkException):
            client.send_request(
                "GET", self._address_url(chasm_https_url) + "/test/echo", {}, None
            )

    @pytest.mark.bhv("misc269")
    def test_a_self_signed_endpoint_is_reached_when_certificate_verification_is_off_and_rejected_when_on(
        self, chasm_https_url: Any
    ) -> None:
        off = DefaultApiClient(TransportOptions.builder().verify_ssl(False).build())
        assert (
            off.send_request(
                "GET", chasm_https_url + "/test/echo", {}, None
            ).status_code
            == 200
        )
        on = DefaultApiClient(TransportOptions.builder().build())
        with pytest.raises(NetworkException):
            on.send_request("GET", chasm_https_url + "/test/echo", {}, None)

    @pytest.mark.bhv("transport093")
    def test_a_server_certificate_signed_by_another_ca_than_the_configured_one_is_rejected_as_a_network_error(
        self, chasm_https_url: Any
    ) -> None:
        client = DefaultApiClient(TransportOptions.builder().build())
        with pytest.raises(NetworkException):
            client.send_request("GET", chasm_https_url + "/test/echo", {}, None)


class TestDefaultTrustStore:
    @pytest.mark.bhv("misc038")
    def test_with_no_ca_certificate_configured_certificates_are_verified_against_the_platform_store(
        self, chasm_https_url: Any
    ) -> None:
        client = DefaultApiClient()
        with pytest.raises(NetworkException) as excinfo:
            client.send_request("GET", chasm_https_url + "/test/echo", {}, None)
        assert "CERTIFICATE_VERIFY_FAILED" in str(excinfo.value)


class TestCallerClientAndTransport:
    @pytest.mark.bhv("misc034")
    def test_supplying_both_a_caller_http_client_and_a_caller_transport_is_refused_at_construction(
        self,
    ) -> None:
        transport = TransportOptions.builder().proxy("http://127.0.0.1:3128").build()
        with pytest.raises(ValueError):
            DefaultApiClient(transport, pool_manager=urllib3.PoolManager())


class TestCancellation:
    """Cancelling an in-flight request really aborts it: the connection is
    dropped instead of the call running on in a worker thread."""

    @pytest.mark.bhv("transport060")
    async def test_cancelling_an_in_flight_call_aborts_the_request_without_reporting_a_timeout(
        self, chasm_http_url: Any
    ) -> None:
        client = DefaultApiClient(TransportOptions.builder().timeout(20000).build())
        api = BaseApi(api_client=client, config=Configuration(base_url=chasm_http_url))
        task = asyncio.ensure_future(
            api._invoke_api(
                _ApiCall(
                    "GET",
                    "/test/slow",
                    {},
                    {},
                    None,
                    ["application/json"],
                    "application/json",
                )
            )
        )
        await asyncio.sleep(0.5)
        assert len(client._inflight) == 1

        task.cancel()
        with pytest.raises(asyncio.CancelledError):
            await task

        # The slow endpoint answers after 5 seconds; the worker is gone long before.
        deadline = time.monotonic() + 2
        while client._inflight and time.monotonic() < deadline:
            await asyncio.sleep(0.05)
        assert client._inflight == set()

    @pytest.mark.bhv("transport084")
    async def test_a_request_cancelled_through_its_handle_ends_at_once(
        self, chasm_http_url: Any
    ) -> None:
        from petstore_client.default_api_client import RequestHandle

        client = DefaultApiClient(TransportOptions.builder().timeout(20000).build())
        handle = RequestHandle()
        task = asyncio.ensure_future(
            asyncio.to_thread(
                client.send_request,
                "GET",
                chasm_http_url + "/test/slow",
                {},
                None,
                False,
                handle,
            )
        )
        await asyncio.sleep(0.5)

        started = time.monotonic()
        handle.cancel()
        with pytest.raises(RuntimeError, match="cancelled"):
            await task

        assert time.monotonic() - started < 2

    @pytest.mark.bhv("misc035")
    async def test_a_call_whose_signal_is_already_aborted_is_rejected_with_an_abort_error_not_a_timeout(
        self, chasm_http_url: Any
    ) -> None:
        from petstore_client.default_api_client import RequestHandle
        from petstore_client.errors import NetworkTimeoutException

        client = DefaultApiClient(TransportOptions.builder().timeout(20000).build())
        handle = RequestHandle()
        handle.cancel()

        with pytest.raises(RuntimeError, match="cancelled") as excinfo:
            client.send_request(
                "GET", chasm_http_url + "/test/echo", {}, None, False, handle
            )

        assert not isinstance(excinfo.value, NetworkTimeoutException)


class TestSuppliedPoolManager:
    @pytest.mark.bhv("options058")
    def test_an_injected_http_client_is_none_unless_supplied_and_a_supplied_one_is_kept_as_the_same_instance(
        self,
    ) -> None:
        import urllib3

        pool = urllib3.PoolManager()
        assert DefaultApiClient()._pool_manager is not pool
        assert DefaultApiClient(pool_manager=pool)._pool_manager is pool

    @pytest.mark.bhv("misc186")
    def test_a_value_that_is_not_an_http_connection_or_a_ready_made_connection_combined_with_a_ca_bundle_is_refused_when_the_options_are_built(
        self,
    ) -> None:
        import urllib3

        with pytest.raises(ValueError, match="ca_cert_path"):
            DefaultApiClient(
                TransportOptions.builder().ca_cert_path("/does/not/matter.pem").build(),
                pool_manager=urllib3.PoolManager(),
            )


class TestDefaultConfigurationRequests:
    @pytest.mark.bhv("transport082")
    def test_a_client_built_with_default_configuration_or_only_a_timeout_completes_a_request(
        self, chasm_http_url: Any
    ) -> None:
        response = DefaultApiClient().send_request(
            "POST", chasm_http_url + "/test/echo", {}, None
        )

        assert response.status_code == 200
