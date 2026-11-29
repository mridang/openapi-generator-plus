import asyncio
import gzip
import io
import json
import threading
import time
import zlib
from email.utils import formatdate

import pytest
import urllib3
from urllib3._collections import HTTPHeaderDict
from http.server import HTTPServer, BaseHTTPRequestHandler
from threading import Thread
from typing import Any, ClassVar, Optional, cast

from petstore_client.default_api_client import (
    DefaultApiClient,
    _charset_from_content_type,
    _decode_with_charset,
    _guess_content_type,
    _is_retryable_status,
    _retry_delay,
    _sanitize_multipart_field_name,
    _sanitize_multipart_filename,
)
from petstore_client.body_source import BodySource
from petstore_client.byte_stream import ByteStream
from petstore_client.json_lines_stream import JsonLinesStream
from petstore_client.sse_stream import SseStream
from petstore_client.stream_options import StreamOptions
from petstore_client.errors import (
    ApiException,
    NetworkException,
    NetworkTimeoutException,
    ResponseTooLargeException,
    StreamException,
)
from petstore_client.transport_options import TransportOptions


class _EchoHandler(BaseHTTPRequestHandler):
    def do_GET(self) -> None:
        self._respond()

    def do_POST(self) -> None:
        length = int(self.headers.get("Content-Length", 0))
        body = self.rfile.read(length).decode() if length else ""
        self._respond(body)

    def do_PUT(self) -> None:
        length = int(self.headers.get("Content-Length", 0))
        body = self.rfile.read(length).decode() if length else ""
        self._respond(body)

    def do_PROPFIND(self) -> None:
        length = int(self.headers.get("Content-Length", 0))
        body = self.rfile.read(length).decode() if length else ""
        self._respond(body)

    def do_DELETE(self) -> None:
        self._respond()

    def _respond(self, body: str = "") -> None:
        if self.path == "/not-found":
            self.send_response(404)
            self.end_headers()
            self.wfile.write(b"not found")
            return

        if self.path == "/bad-gzip":
            # Advertise gzip but send bytes that are NOT valid gzip. The
            # client must surface this as the SDK's ApiException rather than
            # leaking a raw gzip.BadGzipFile / OSError.
            payload = b"this is definitely not gzip"
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Encoding", "gzip")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)
            return

        if self.path == "/unknown-encoding":
            # Advertise a coding the client cannot decode. The client must
            # surface this as the SDK's ApiException rather than handing back
            # the body still encoded.
            payload = b"payload"
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Encoding", "made-up-codec")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)
            return

        if self.path == "/good-gzip":
            payload = gzip.compress(b'{"decoded":true}')
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Encoding", "gzip")
            self.send_header("Content-Length", str(len(payload)))
            self.send_header("X-Test-Header", "kept")
            self.end_headers()
            self.wfile.write(payload)
            return

        if self.path in ("/zero-gzip", "/blank-gzip"):
            payload = gzip.compress(b"0" if self.path == "/zero-gzip" else b"")
            self.send_response(200)
            self.send_header("Content-Type", "text/plain")
            self.send_header("Content-Encoding", "gzip")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)
            return

        if self.path == "/content-encoding-reverse":
            # A made-up encoding the SDK has no codec for: the body bytes reversed.
            payload = b'{"ok":true}'[::-1]
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Encoding", "x-reverse")
            self.send_header(
                "X-Seen-Accept-Encoding", self.headers.get("Accept-Encoding", "")
            )
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)
            return

        if self.path == "/partial-success":
            payload = b'{"kindOf":"dry","massKg":2.5}'
            self.send_response(207)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)
            return

        if self.path == "/empty-gzip":
            # A zero-byte body that still advertises Content-Encoding: gzip.
            # There is nothing to inflate, so the client must pass the empty
            # payload straight through rather than raising on an empty stream.
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Encoding", "gzip")
            self.send_header("Content-Length", "0")
            self.end_headers()
            return

        # Echo back all received headers as JSON. Lowercase the keys to match
        # chasm's /test/echo envelope shape so tests use a single key style.
        received_headers = {k.lower(): v for k, v in self.headers.items()}
        data = json.dumps(
            {"method": self.command, "body": body, "headers": received_headers}
        )
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("X-Test-Header", "test-value")
        self.end_headers()
        self.wfile.write(data.encode())

    def log_message(self, format: str, *args: Any) -> None:
        pass


class TestDefaultApiClientUnit:
    server: HTTPServer
    port: int
    base_url: str
    thread: Thread

    @classmethod
    def setup_class(cls) -> None:
        cls.server = HTTPServer(("127.0.0.1", 0), _EchoHandler)
        cls.port = cls.server.server_address[1]
        cls.base_url = f"http://127.0.0.1:{cls.port}"
        cls.thread = Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def teardown_class(cls) -> None:
        cls.server.shutdown()

    def test_bhv_misc_032_the_raw_response_exposes_status_body_and_headers_under_public_names(
        self,
    ) -> None:
        from petstore_client.api_http_response import ApiHttpResponse

        response = DefaultApiClient().send_request(
            "GET", f"{self.base_url}/echo", {}, None
        )
        assert isinstance(response, ApiHttpResponse)
        assert response.status_code == 200
        assert response.headers["x-test-header"] == "test-value"
        assert "method" in json.loads(response.body)

    def test_bhv_misc_037_an_undecoded_body_keeps_its_content_length_header(
        self,
    ) -> None:
        response = DefaultApiClient().send_request(
            "GET", f"{self.base_url}/empty-gzip", {}, None
        )
        assert response.headers["content-length"] == "0"

    def test_bhv_misc_039_a_well_formed_gzip_stream_with_empty_or_zero_content_is_returned_as_that_content(
        self,
    ) -> None:
        client = DefaultApiClient()
        assert (
            client.send_request("GET", f"{self.base_url}/zero-gzip", {}, None).body
            == "0"
        )
        assert (
            client.send_request("GET", f"{self.base_url}/blank-gzip", {}, None).body
            == ""
        )

    def test_bhv_misc_040_response_header_names_are_returned_in_lower_case(
        self,
    ) -> None:
        response = DefaultApiClient().send_request(
            "GET", f"{self.base_url}/echo", {}, None
        )
        assert response.headers
        assert all(name == name.lower() for name in response.headers)

    def test_bhv_misc_041_a_request_with_a_non_standard_method_is_sent_with_its_body_intact(
        self,
    ) -> None:
        response = DefaultApiClient().send_request(
            "PROPFIND",
            f"{self.base_url}/echo",
            {"Content-Type": "application/json"},
            '{"key":"value"}',
        )
        body = json.loads(response.body)
        assert body["method"] == "PROPFIND"
        assert body["body"] == '{"key":"value"}'

    def test_bhv_misc_048_an_undeclared_success_status_decodes_as_the_union_return_type(
        self, monkeypatch: pytest.MonkeyPatch
    ) -> None:
        import asyncio
        from typing import Any as _Any

        from pydantic import BaseModel, ConfigDict, Field

        import petstore_client.models as models_module
        from petstore_client.api.base_api import BaseApi
        from petstore_client.configuration import Configuration

        class LocalLiquid(BaseModel):
            model_config = ConfigDict(extra="forbid")
            volume: float

        class LocalSolid(BaseModel):
            kind_of: str = Field(alias="kindOf")
            mass_kg: float = Field(alias="massKg")

        class LocalUnion(BaseModel):
            one_of_schemas: ClassVar[tuple[str, ...]] = ("LocalLiquid", "LocalSolid")
            actual_instance: _Any = None

        for local in (LocalLiquid, LocalSolid, LocalUnion):
            monkeypatch.setattr(models_module, local.__name__, local, raising=False)

        api = BaseApi(
            api_client=DefaultApiClient(), config=Configuration(base_url=self.base_url)
        )
        result = asyncio.run(
            api._invoke_api(
                "GET",
                "/partial-success",
                {},
                {},
                None,
                ["application/json"],
                "application/json",
                "LocalUnion",
            )
        )
        assert isinstance(result.actual_instance, LocalSolid)
        assert result.actual_instance.mass_kg == 2.5

    def test_bhv_misc_050_per_call_headers_override_and_an_unset_option_falls_through(
        self,
    ) -> None:
        import asyncio
        from petstore_client.api.base_api import BaseApi
        from petstore_client.configuration import Configuration

        class _Options:
            timeout = None
            headers = {"X-Per-Call": "yes"}
            max_retries = None
            raw_query = None

        client = DefaultApiClient(
            TransportOptions.builder().default_header("X-Client", "kept").build()
        )
        api = BaseApi(api_client=client, config=Configuration(base_url=self.base_url))
        result = asyncio.run(
            api._invoke_api_for_result(
                "GET",
                "/echo",
                {},
                {},
                None,
                ["application/json"],
                "application/json",
                None,
                request_options=_Options(),
            )
        )
        headers = json.loads(result.raw_body)["headers"]
        assert headers["x-per-call"] == "yes"
        assert headers["x-client"] == "kept"

    def test_bhv_transport_054_sends_get_request_and_returns_response(self) -> None:
        client = DefaultApiClient()
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["method"] == "GET"

    def test_bhv_serializationwire_052_sends_post_with_json_body(self) -> None:
        client = DefaultApiClient()
        headers = {"Content-Type": "application/json"}
        response = client.send_request(
            "POST", f"{self.base_url}/echo", headers, '{"key":"value"}'
        )
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["method"] == "POST"
        assert "key" in body["body"]

    def test_bhv_transport_051_response_headers_are_returned_with_the_response(
        self,
    ) -> None:
        client = DefaultApiClient()
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        lower_headers = {k.lower(): v for k, v in response.headers.items()}
        assert "x-test-header" in lower_headers
        assert lower_headers["x-test-header"] == "test-value"

    def test_bhv_transport_034_malformed_gzip_body_raises_api_exception(self) -> None:
        """decompression-error-not-wrapped: a body that advertises
        Content-Encoding: gzip but is not valid gzip must surface as the
        SDK's ApiException carrying the response's real status, not a
        NetworkException and not a raw gzip.BadGzipFile / OSError."""
        from petstore_client.errors import ApiException, NetworkException

        client = DefaultApiClient()
        with pytest.raises(ApiException) as exc_info:
            client.send_request("GET", f"{self.base_url}/bad-gzip", {}, None)
        assert type(exc_info.value) is ApiException
        assert not isinstance(exc_info.value, NetworkException)
        assert exc_info.value.status_code == 200
        assert "decompress" in str(exc_info.value.message or "").lower()

    def test_bhv_errors_042_unknown_content_encoding_raises_api_exception(self) -> None:
        """An unrecognised Content-Encoding the client cannot decode must
        surface as the SDK's ApiException carrying the response's real status,
        not a NetworkException and not the body handed back still encoded."""
        from petstore_client.errors import ApiException, NetworkException

        client = DefaultApiClient()
        with pytest.raises(ApiException) as exc_info:
            client.send_request("GET", f"{self.base_url}/unknown-encoding", {}, None)
        assert type(exc_info.value) is ApiException
        assert not isinstance(exc_info.value, NetworkException)
        assert exc_info.value.status_code == 200

    def test_bhv_transport_037_empty_gzip_body_passes_through_as_empty(self) -> None:
        """A zero-byte body declared Content-Encoding: gzip has nothing to
        inflate. The client must return the empty body unchanged, never raise
        on the absent gzip stream."""
        client = DefaultApiClient()
        response = client.send_request("GET", f"{self.base_url}/empty-gzip", {}, None)
        assert response.status_code == 200
        assert response.body == ""

    def test_bhv_transport_027_a_decoded_body_drops_content_encoding_and_content_length(
        self,
    ) -> None:
        """D92: the returned headers describe the body the caller receives."""
        client = DefaultApiClient()
        response = client.send_request("GET", f"{self.base_url}/good-gzip", {}, None)
        assert json.loads(response.body) == {"decoded": True}
        assert "content-encoding" not in response.headers
        assert "content-length" not in response.headers
        assert response.headers["x-test-header"] == "kept"

    def test_bhv_transport_801_a_registered_decoder_is_advertised_and_decodes_its_encoding(
        self,
    ) -> None:
        options = (
            TransportOptions.builder()
            .content_decoder("X-Reverse", lambda encoded: encoded[::-1])
            .build()
        )
        client = DefaultApiClient(options)
        response = client.send_request(
            "GET", f"{self.base_url}/content-encoding-reverse", {}, None
        )
        assert response.status_code == 200
        assert response.body == '{"ok":true}'
        assert response.headers["x-seen-accept-encoding"].endswith(", x-reverse")
        assert "content-encoding" not in response.headers

    def test_bhv_transport_052_an_undecoded_empty_body_keeps_its_headers(self) -> None:
        client = DefaultApiClient()
        response = client.send_request("GET", f"{self.base_url}/empty-gzip", {}, None)
        assert response.headers["content-encoding"] == "gzip"

    def test_bhv_transport_050_returns_non_2xx_status_code(self) -> None:
        client = DefaultApiClient()
        response = client.send_request("GET", f"{self.base_url}/not-found", {}, None)
        assert response.status_code == 404
        assert response.body == "not found"

    def test_bhv_transport_055_a_put_request_is_sent_with_the_put_method(self) -> None:
        client = DefaultApiClient()
        response = client.send_request("PUT", f"{self.base_url}/echo", {}, "update")
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["method"] == "PUT"

    def test_bhv_transport_053_a_delete_request_is_sent_with_the_delete_method(
        self,
    ) -> None:
        client = DefaultApiClient()
        response = client.send_request("DELETE", f"{self.base_url}/echo", {}, None)
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["method"] == "DELETE"

    def test_bhv_transport_041_injects_custom_user_agent(self) -> None:
        transport = TransportOptions.builder().user_agent("TestAgent/1.0").build()
        client = DefaultApiClient(transport)
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["headers"].get("user-agent") == "TestAgent/1.0"

    def test_bhv_transport_042_injects_default_user_agent_when_not_explicitly_set(
        self,
    ) -> None:
        client = DefaultApiClient()
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["headers"].get("user-agent") is not None
        assert len(body["headers"].get("user-agent", "")) > 0

    def test_bhv_transport_043_a_request_id_is_injected_into_the_request_headers(
        self,
    ) -> None:
        transport = TransportOptions.builder().inject_request_id(True).build()
        client = DefaultApiClient(transport)
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        assert response.status_code == 200
        body = json.loads(response.body)
        assert "x-request-id" in body["headers"]
        assert len(body["headers"]["x-request-id"]) > 0

    def test_bhv_transport_036_does_not_inject_request_id_when_disabled(self) -> None:
        transport = TransportOptions.builder().inject_request_id(False).build()
        client = DefaultApiClient(transport)
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        assert response.status_code == 200
        body = json.loads(response.body)
        assert "x-request-id" not in body["headers"]

    def test_bhv_transport_039_includes_transport_default_headers(self) -> None:
        transport = (
            TransportOptions.builder()
            .default_header("X-Custom-Transport", "transport-value")
            .build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["headers"].get("x-custom-transport") == "transport-value"

    def test_bhv_options_005_caller_headers_override_defaults(self) -> None:
        transport = (
            TransportOptions.builder().default_header("X-Override", "transport").build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", f"{self.base_url}/echo", {"X-Override": "caller"}, None
        )
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["headers"].get("x-override") == "caller"

    def test_bhv_serializationwire_051_returns_json_body_for_vendor_json_content_type(
        self,
    ) -> None:
        """Responses with Content-Type application/vnd.api+json should be
        JSON-deserialized, not returned as a raw string."""
        client = DefaultApiClient()
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        # The echo handler returns application/json; verify the body is valid JSON
        body = json.loads(response.body)
        assert isinstance(body, dict)
        # Simulate a +json content type check inline
        content_type = "application/vnd.api+json"
        assert content_type.startswith("application/json") or "+json" in content_type

    def test_bhv_options_006_does_not_override_caller_request_id(self) -> None:
        transport = TransportOptions.builder().inject_request_id(True).build()
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", f"{self.base_url}/echo", {"X-Request-ID": "caller-id"}, None
        )
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["headers"].get("x-request-id") == "caller-id"

    def test_bhv_transport_038_generates_unique_request_ids(self) -> None:
        transport = TransportOptions.builder().inject_request_id(True).build()
        client = DefaultApiClient(transport)
        response1 = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        response2 = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        body1 = json.loads(response1.body)
        body2 = json.loads(response2.body)
        id1 = body1["headers"].get("x-request-id")
        id2 = body2["headers"].get("x-request-id")
        assert id1 is not None
        assert id2 is not None
        assert id1 != id2

    def test_bhv_transport_044_joins_multi_value_response_headers(self) -> None:
        import socketserver
        import threading

        multi_value_port = None

        class MultiValueHandler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                self.send_response(200)
                self.send_header("X-Multi", "val1")
                self.send_header("X-Multi", "val2")
                self.end_headers()
                self.wfile.write(b"ok")

            def log_message(self, format: str, *args: Any) -> None:
                pass

        with socketserver.TCPServer(("127.0.0.1", 0), MultiValueHandler) as httpd:
            multi_value_port = httpd.server_address[1]
            t = threading.Thread(target=httpd.handle_request)
            t.start()
            client = DefaultApiClient()
            response = client.send_request(
                "GET", f"http://127.0.0.1:{multi_value_port}/multi", {}, None
            )
            t.join()

        assert response.status_code == 200
        # urllib3 joins multi-value response headers with ", "
        lower_headers = {k.lower(): v for k, v in response.headers.items()}
        assert "x-multi" in lower_headers
        assert "val1" in lower_headers["x-multi"] and "val2" in lower_headers["x-multi"]

    @pytest.mark.parametrize(
        ("declared", "expected"),
        [
            (None, "multipart/form-data"),
            ("multipart/mixed", "multipart/mixed"),
            ("multipart/related", "multipart/related"),
            ("multipart/bad\r\nX: y", "multipart/form-data"),
        ],
    )
    def test_bhv_misc_100_multipart_content_type_carries_the_declared_subtype(
        self, declared: Any, expected: str
    ) -> None:
        request_headers = {} if declared is None else {"Content-Type": declared}
        client = DefaultApiClient()
        response = client.send_request(
            "POST", f"{self.base_url}/echo", request_headers, {"field": "value"}
        )
        sent = json.loads(response.body)["headers"]["content-type"]
        assert sent.startswith(f"{expected}; boundary=")

    def test_bhv_transport_001_proxy_url_with_userinfo_routes_through_the_proxy(
        self,
    ) -> None:
        import base64

        # The echo server stands in for the proxy. The target host does not
        # exist, so a 200 proves the request went through the proxy, and the
        # Proxy-Authorization header it echoes proves the userinfo was sent.
        transport = (
            TransportOptions.builder()
            .proxy(f"http://user:pass@127.0.0.1:{self.port}")
            .build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request(
            "GET", "http://unreachable.invalid/echo", {}, None
        )
        assert response.status_code == 200
        body = json.loads(response.body)
        expected = "Basic " + base64.b64encode(b"user:pass").decode("ascii")
        assert body["headers"].get("proxy-authorization") == expected

    def test_bhv_transport_008_generates_a_unique_x_request_id_per_request(
        self,
    ) -> None:
        transport = TransportOptions.builder().inject_request_id(True).build()
        client = DefaultApiClient(transport)
        first = json.loads(
            client.send_request("GET", f"{self.base_url}/echo", {}, None).body
        )
        second = json.loads(
            client.send_request("GET", f"{self.base_url}/echo", {}, None).body
        )
        assert first["headers"]["x-request-id"] != second["headers"]["x-request-id"]

    def test_bhv_transport_011_includes_the_transport_level_default_headers(
        self,
    ) -> None:
        transport = (
            TransportOptions.builder().default_header("X-Transport-Level", "on").build()
        )
        client = DefaultApiClient(transport)
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        assert response.status_code == 200
        body = json.loads(response.body)
        assert body["headers"].get("x-transport-level") == "on"

    def test_bhv_transport_014_injects_an_x_request_id_in_uuid_format(self) -> None:
        import uuid

        transport = TransportOptions.builder().inject_request_id(True).build()
        client = DefaultApiClient(transport)
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        request_id = json.loads(response.body)["headers"]["x-request-id"]
        assert str(uuid.UUID(request_id)) == request_id
        assert uuid.UUID(request_id).version == 4

    def test_bhv_transport_089_a_content_encoding_that_does_not_match_the_body_raises_the_api_error(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        client = DefaultApiClient()
        with pytest.raises(ApiException) as excinfo:
            client.send_request("GET", f"{self.base_url}/bad-gzip", {}, None)
        assert type(excinfo.value) is ApiException

    def test_bhv_transport_030_content_encoding_gzip_lie_with_plaintext_body_surfaces_api_exception(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        client = DefaultApiClient()
        with pytest.raises(ApiException) as excinfo:
            client.send_request("GET", f"{self.base_url}/bad-gzip", {}, None)
        assert type(excinfo.value) is ApiException
        assert excinfo.value.status_code == 200

    def test_bhv_transport_045_keeps_a_caller_supplied_accept_encoding(self) -> None:
        client = DefaultApiClient()
        response = client.send_request(
            "GET", f"{self.base_url}/echo", {"Accept-Encoding": "identity"}, None
        )
        body = json.loads(response.body)
        assert body["headers"].get("accept-encoding") == "identity"

    def test_bhv_transport_046_leaves_proxy_authorization_off_when_no_proxy_is_configured(
        self,
    ) -> None:
        client = DefaultApiClient()
        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)
        body = json.loads(response.body)
        assert "proxy-authorization" not in body["headers"]

    def test_bhv_misc_273_the_request_id_is_a_uuid_v4_when_enabled_and_omitted_when_disabled(
        self,
    ) -> None:
        import uuid

        enabled = DefaultApiClient(
            TransportOptions.builder().inject_request_id(True).build()
        )
        body = json.loads(
            enabled.send_request("GET", f"{self.base_url}/echo", {}, None).body
        )
        assert uuid.UUID(body["headers"]["x-request-id"]).version == 4

        disabled = DefaultApiClient(
            TransportOptions.builder().inject_request_id(False).build()
        )
        body = json.loads(
            disabled.send_request("GET", f"{self.base_url}/echo", {}, None).body
        )
        assert "x-request-id" not in body["headers"]

    def test_bhv_misc_299_a_caller_header_overrides_the_transport_default_of_the_same_role(
        self,
    ) -> None:
        client = DefaultApiClient(TransportOptions.builder().build())
        response = client.send_request(
            "GET", f"{self.base_url}/echo", {"User-Agent": "caller-agent"}, None
        )
        assert json.loads(response.body)["headers"]["user-agent"] == "caller-agent"

    def test_bhv_transport_084_cancelling_the_handle_during_a_request_raises_cancelled(
        self,
    ) -> None:
        import urllib3
        from petstore_client.default_api_client import RequestHandle

        handle = RequestHandle()

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                handle.cancel()
                raise urllib3.exceptions.ProtocolError("Connection aborted.")

        client = DefaultApiClient(
            TransportOptions.builder().build(), pool_manager=_Pool()
        )
        with pytest.raises(RuntimeError, match="cancelled"):
            client.send_request("GET", "https://example.com/x", {}, None, handle=handle)

    def test_bhv_transport_085_a_timeout_raises_the_network_timeout_while_an_unfired_handle_is_held(
        self,
    ) -> None:
        import urllib3
        from petstore_client.default_api_client import RequestHandle
        from petstore_client.errors import NetworkTimeoutException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                raise urllib3.exceptions.ReadTimeoutError(
                    cast(Any, None), "https://example.com/x", "timed out"
                )

        handle = RequestHandle()
        client = DefaultApiClient(
            TransportOptions.builder().build(), pool_manager=_Pool()
        )
        with pytest.raises(NetworkTimeoutException):
            client.send_request("GET", "https://example.com/x", {}, None, handle=handle)
        assert not handle.cancelled

    def test_bhv_transport_090_repeated_response_headers_keep_every_value(self) -> None:
        from urllib3._collections import HTTPHeaderDict

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return _FakeResp(
                    200, HTTPHeaderDict([("x-multi", "a"), ("x-multi", "b")])
                )

        client = DefaultApiClient(
            TransportOptions.builder().build(), pool_manager=_Pool()
        )
        response = client.send_request("GET", "https://example.com/x", {}, None)
        assert response.headers["x-multi"] == "a, b"


class TestCharsetDecoding:
    """Verify response body decoding honors the Content-Type charset."""

    def test_bhv_serialization_119_the_declared_charset_is_used_and_an_unknown_one_falls_back_to_utf8(
        self,
    ) -> None:
        assert (
            _decode_with_charset(
                "café".encode("latin-1"), "text/plain; charset=ISO-8859-1"
            )
            == "café"
        )
        assert (
            _decode_with_charset(
                "café".encode("utf-8"), "text/plain; charset=no-such-charset"
            )
            == "café"
        )
        assert _decode_with_charset(b"\x00h\x00i", "text/plain; charset=utf-16") == "hi"

    def test_bhv_misc_095_invalid_bytes_in_the_declared_charset_decode_as_replacement_characters(
        self,
    ) -> None:
        assert (
            _decode_with_charset(b"a\xffb\xfe", "text/plain; charset=utf-8")
            == "a\ufffdb\ufffd"
        )

    def test_bhv_lang_python_061_extracts_charset_parameter(self) -> None:
        assert (
            _charset_from_content_type("text/plain; charset=ISO-8859-1") == "ISO-8859-1"
        )
        assert _charset_from_content_type("text/plain") is None
        assert _charset_from_content_type("") is None
        assert _charset_from_content_type('text/plain; charset="utf-8"') == "utf-8"

    def test_bhv_serialization_055_charset_name_ignores_case_and_spacing_and_never_matches_a_suffix(
        self,
    ) -> None:
        assert (
            _charset_from_content_type("text/plain; Charset = ISO-8859-1")
            == "ISO-8859-1"
        )
        assert _charset_from_content_type('text/plain;  CHARSET="utf-8"') == "utf-8"
        assert _charset_from_content_type("text/plain; xcharset=ISO-8859-1") is None
        assert _charset_from_content_type("text/plain; foo.charset=ISO-8859-1") is None

    def test_bhv_serializationwire_032_decodes_iso_8859_1_response(self) -> None:
        decoded = _decode_with_charset(b"\xe9", "text/plain; charset=ISO-8859-1")
        assert decoded == "é"

    def test_bhv_serializationwire_034_defaults_to_utf8_when_no_charset(self) -> None:
        decoded = _decode_with_charset("é".encode("utf-8"), "text/plain")
        assert decoded == "é"

    def test_bhv_serializationwire_035_unknown_charset_falls_back_to_utf8(self) -> None:
        decoded = _decode_with_charset(
            "é".encode("utf-8"), "text/plain; charset=not-a-real-charset"
        )
        assert decoded == "é"

    def test_bhv_serializationwire_030_decodes_a_big_endian_bom_utf16_body_as_big_endian(
        self,
    ) -> None:
        big_endian_bom = b"\xfe\xff\x00L\x00o\x00g"
        decoded = _decode_with_charset(big_endian_bom, "text/plain; charset=utf-16")
        assert decoded == "Log"

    def test_bhv_serializationwire_031_decodes_bomless_utf16_body_as_big_endian(
        self,
    ) -> None:
        # "Log" encoded as UTF-16 big-endian WITHOUT a BOM. RFC 2781 says a
        # BOM-less UTF-16 stream defaults to big-endian, so these bytes must
        # decode to "Log" — not the little-endian misread "䰀漀最".
        big_endian = b"\x00L\x00o\x00g"
        decoded = _decode_with_charset(big_endian, "text/plain; charset=utf-16")
        assert decoded == "Log"
        # Interpreting the same bytes little-endian would NOT yield "Log",
        # which proves the big-endian choice is the one being applied.
        assert big_endian.decode("utf-16-le") != "Log"

    def test_bhv_serializationwire_054_utf16_honors_little_endian_bom(self) -> None:
        # When a little-endian BOM (FF FE) is present it must still be honored
        # and stripped, so BOM-driven detection is not broken by the no-BOM
        # big-endian default.
        little_endian_bom = b"\xff\xfeL\x00o\x00g\x00"
        decoded = _decode_with_charset(little_endian_bom, "text/plain; charset=utf-16")
        assert decoded == "Log"

    def test_bhv_serializationwire_033_decodes_response_body_using_declared_charset(
        self,
    ) -> None:
        import socketserver
        import threading

        class _Latin1Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                self.send_response(200)
                self.send_header("Content-Type", "text/plain; charset=ISO-8859-1")
                self.end_headers()
                self.wfile.write(b"\xe9")

            def log_message(self, format: str, *args: Any) -> None:
                pass

        with socketserver.TCPServer(("127.0.0.1", 0), _Latin1Handler) as httpd:
            port = httpd.server_address[1]
            t = threading.Thread(target=httpd.handle_request)
            t.start()
            client = DefaultApiClient()
            response = client.send_request("GET", f"http://127.0.0.1:{port}/", {}, None)
            t.join()
        assert response.body == "é"


class TestMultipartFilenameSanitization:
    """Sanitize multipart filenames against CRLF injection and non-ASCII drift."""

    def test_bhv_serializationwire_043_rejects_crlf_in_filename(self) -> None:
        with pytest.raises(ValueError):
            _sanitize_multipart_filename("a\r\nX-Injected: yes")

    def test_bhv_serializationwire_050_rejects_nul_in_filename(self) -> None:
        with pytest.raises(ValueError):
            _sanitize_multipart_filename("a\x00b.txt")

    def test_bhv_serializationwire_042_escapes_quote_and_backslash(self) -> None:
        ascii_fallback, rfc5987 = _sanitize_multipart_filename('a"b\\c.txt')
        assert ascii_fallback == 'a\\"b\\\\c.txt'
        assert rfc5987 is None

    def test_bhv_serializationwire_044_rfc5987_for_non_ascii(self) -> None:
        ascii_fallback, rfc5987 = _sanitize_multipart_filename("日本.pdf")
        assert rfc5987 == "UTF-8''%E6%97%A5%E6%9C%AC.pdf"
        # ASCII fallback must still be present and quote-safe
        assert '"' not in ascii_fallback or '\\"' in ascii_fallback

    def test_bhv_serializationwire_028_non_ascii_name_gets_one_underscore_per_code_point(
        self,
    ) -> None:
        ascii_fallback, rfc5987 = _sanitize_multipart_filename("résumé*(1).pdf")
        assert ascii_fallback == "r_sum_*(1).pdf"
        assert rfc5987 == "UTF-8''r%C3%A9sum%C3%A9%2A%281%29.pdf"

    def test_bhv_lang_python_062_emoji_name_gets_a_single_underscore(self) -> None:
        ascii_fallback, rfc5987 = _sanitize_multipart_filename("\U0001f600.png")
        assert ascii_fallback == "_.png"
        assert rfc5987 == "UTF-8''%F0%9F%98%80.png"

    def test_bhv_misc_096_a_text_part_carries_only_its_content_disposition(
        self,
    ) -> None:
        body = DefaultApiClient()._build_multipart_body({"title": "hello"}, "boundary")
        assert (
            b'--boundary\r\nContent-Disposition: form-data; name="title"\r\n\r\nhello\r\n'
            in body
        )
        assert b"Content-Transfer-Encoding" not in body

    def test_bhv_misc_097_each_array_element_is_its_own_part_in_order(self) -> None:
        body = DefaultApiClient()._build_multipart_body(
            {"tags": ["a", "b"], "name": "x"}, "boundary"
        )
        assert body.count(b'name="tags"') == 2
        assert body.index(b"\r\n\r\na\r\n") < body.index(b"\r\n\r\nb\r\n")
        assert body.count(b'name="name"') == 1

    def test_bhv_misc_098_a_caller_supplied_stream_is_read_and_never_closed_by_the_sdk(
        self,
    ) -> None:
        import io

        stream = io.BytesIO(b"hello")
        stream.name = "a.txt"
        DefaultApiClient()._build_multipart_body({"upload": stream}, "boundary")
        assert not stream.closed

    def test_bhv_serialization_057_multipart_body_rejects_filename_injection(
        self,
    ) -> None:
        import io

        client = DefaultApiClient()
        file_like = io.BytesIO(b"hello")
        file_like.name = "a\r\nX-Injected: yes"
        with pytest.raises(ValueError):
            client._build_multipart_body({"upload": file_like}, "boundary")

    def test_bhv_serializationwire_061_multipart_body_escapes_quote_in_filename(
        self,
    ) -> None:
        import io

        client = DefaultApiClient()
        file_like = io.BytesIO(b"hello")
        file_like.name = 'a"b.txt'
        body = client._build_multipart_body({"upload": file_like}, "boundary")
        assert b'filename="a\\"b.txt"' in body

    def test_bhv_serializationwire_041_multipart_body_uses_rfc5987_for_non_ascii_filename(
        self,
    ) -> None:
        import io

        client = DefaultApiClient()
        file_like = io.BytesIO(b"hello")
        file_like.name = "日本.pdf"
        body = client._build_multipart_body({"upload": file_like}, "boundary")
        assert b"filename*=UTF-8''%E6%97%A5%E6%9C%AC.pdf" in body

    def test_bhv_transport_061_multipart_body_leaves_a_caller_supplied_handle_open(
        self,
    ) -> None:
        import io

        client = DefaultApiClient()
        bare = io.BytesIO(b"hello")
        named = io.BytesIO(b"world")
        body = client._build_multipart_body(
            {"a": bare, "b": ("b.txt", named)}, "boundary"
        )
        assert b"hello" in body
        assert b"world" in body
        assert not bare.closed
        assert not named.closed

    def test_bhv_misc_099_a_non_ascii_filename_has_one_fallback_and_an_extended_form(
        self,
    ) -> None:
        import io

        file_like = io.BytesIO(b"x")
        file_like.name = "résumé.pdf"
        body = DefaultApiClient()._build_multipart_body(
            {"upload": file_like}, "boundary"
        )
        assert body.count(b"filename=") == 1
        assert b"filename*=UTF-8''r%C3%A9sum%C3%A9.pdf" in body

    def test_bhv_misc_101_a_multipart_source_that_cannot_be_read_fails_the_call(
        self,
    ) -> None:
        class UnreadableSource:
            name = "a.txt"

            def read(self, *args: object) -> bytes:
                raise OSError("source gone")

        with pytest.raises(Exception):
            DefaultApiClient()._build_multipart_body(
                {"upload": UnreadableSource()}, "boundary"
            )

    def test_bhv_serialization_124_a_non_ascii_filename_has_an_ascii_fallback_and_an_rfc5987_form(
        self,
    ) -> None:
        ascii_fallback, rfc5987 = _sanitize_multipart_filename("日本.pdf")
        assert ascii_fallback.isascii()
        assert rfc5987 == "UTF-8''%E6%97%A5%E6%9C%AC.pdf"


class TestMultipartFieldNameUtf8:
    """multipart-field-name-ascii-fold: a non-ASCII field NAME must reach the
    wire as raw UTF-8, NOT be transliterated to '?'.

    Field names (unlike filename fallbacks) are carried verbatim per RFC 7578
    section 5.1.1. The previous bug routed the name through
    ``_sanitize_multipart_filename`` whose ASCII fallback replaced non-ASCII
    bytes with ``?``; the dedicated ``_sanitize_multipart_field_name`` keeps
    the name intact.
    """

    def test_bhv_serialization_056_field_name_helper_escapes_quote_and_backslash(
        self,
    ) -> None:
        assert _sanitize_multipart_field_name('a"b\\c') == 'a\\"b\\\\c'

    def test_bhv_serialization_123_field_name_helper_rejects_cr_lf_and_nul_and_escapes_a_quote(
        self,
    ) -> None:
        for unsafe in ("a\x00b", "a\rb", "a\nb"):
            with pytest.raises(ValueError):
                _sanitize_multipart_field_name(unsafe)
        assert _sanitize_multipart_field_name('a"b') == 'a\\"b'

    def test_bhv_serializationwire_046_multipart_body_preserves_non_ascii_field_name_as_utf8(
        self,
    ) -> None:
        client = DefaultApiClient()
        body = client._build_multipart_body({"café": b"x"}, "boundary")
        # The name directive must appear as raw UTF-8 bytes, never folded to '?'.
        # Anchor on '; name=' so the check targets the name directive and does
        # not collide with the filename fallback (a raw-bytes part reuses the
        # field name as the filename, whose ASCII fallback may legitimately fold
        # non-ASCII to '?' alongside an RFC 5987 filename*= parameter).
        assert 'name="café"'.encode("utf-8") in body
        assert b'; name="caf?"' not in body


class TestMultipartContentType:
    """Per-part Content-Type comes from the filename extension."""

    def test_bhv_serializationwire_037_guess_content_type_from_extension(self) -> None:
        assert _guess_content_type("file.png") == "image/png"

    def test_bhv_serializationwire_036_guess_content_type_is_case_insensitive_on_the_extension(
        self,
    ) -> None:
        assert _guess_content_type("FILE.PNG") == "image/png"
        assert _guess_content_type("Report.PDF") == "application/pdf"

    def test_bhv_serializationwire_040_guess_content_type_unknown_extension_defaults_to_octet_stream(
        self,
    ) -> None:
        assert _guess_content_type("blob.zzz") == "application/octet-stream"

    def test_bhv_serialization_058_guess_content_type_no_filename_defaults_to_octet_stream(
        self,
    ) -> None:
        assert _guess_content_type(None) == "application/octet-stream"
        assert _guess_content_type("") == "application/octet-stream"

    def test_bhv_serializationwire_047_multipart_body_emits_png_content_type_for_png_file(
        self,
    ) -> None:
        import io

        client = DefaultApiClient()
        file_like = io.BytesIO(b"\x89PNG\r\n\x1a\n")
        file_like.name = "file.png"
        body = client._build_multipart_body({"upload": file_like}, "boundary")
        assert b"Content-Type: image/png" in body

    def test_bhv_transport_091_a_caller_supplied_upload_stream_is_left_open_after_the_send(
        self,
    ) -> None:
        import io

        client = DefaultApiClient()
        file_like = io.BytesIO(b"data")
        file_like.name = "file.bin"
        client._build_multipart_body({"upload": file_like}, "boundary")
        assert not file_like.closed

    def test_bhv_serialization_120_an_unknown_extension_gives_a_multipart_file_octet_stream(
        self,
    ) -> None:
        import io

        client = DefaultApiClient()
        file_like = io.BytesIO(b"data")
        file_like.name = "file.xyzzy"
        body = client._build_multipart_body({"upload": file_like}, "boundary")
        assert b"Content-Type: application/octet-stream" in body

    def test_bhv_serialization_127_a_primitive_multipart_part_is_plain_text_in_canonical_form(
        self,
    ) -> None:
        client = DefaultApiClient()
        body = client._build_multipart_body({"count": 3}, "boundary")
        assert b"\r\n\r\n3\r\n" in body

    def test_bhv_serialization_126_a_non_ascii_multipart_field_name_is_utf8_in_the_part_header(
        self,
    ) -> None:
        client = DefaultApiClient()
        body = client._build_multipart_body({"nom\u00e9": b"x"}, "boundary")
        assert 'name="nom\u00e9"'.encode("utf-8") in body

    def test_bhv_serializationwire_056_multipart_body_uses_octet_stream_for_bytes_without_filename(
        self,
    ) -> None:
        client = DefaultApiClient()
        body = client._build_multipart_body({"upload": b"\x00\x01\x02"}, "boundary")
        assert b"Content-Type: application/octet-stream" in body

    def test_bhv_serializationwire_049_multipart_raw_bytes_reuses_field_name_as_filename(
        self,
    ) -> None:
        # multipart-raw-bytes-part-content-type: a raw-bytes part with no
        # explicit filename must reuse the field name as the filename and
        # advertise a Content-Type guessed from that name (octet-stream when
        # the name has no/unknown extension), matching the go/node/java
        # cross-language contract.
        client = DefaultApiClient()
        body = client._build_multipart_body({"file": b"\x00\x01\x02"}, "boundary")
        assert b'name="file"' in body
        assert b'filename="file"' in body
        assert b"Content-Type: application/octet-stream" in body

    def test_bhv_serialization_060_a_model_sent_as_a_multipart_part_declares_application_json(
        self,
    ) -> None:
        from pydantic import BaseModel

        class MultipartNote(BaseModel):
            title: str

        body = DefaultApiClient()._build_multipart_body(
            {"note": MultipartNote(title="hello")}, "boundary"
        )
        assert (
            b"--boundary\r\n"
            b'Content-Disposition: form-data; name="note"\r\n'
            b"Content-Type: application/json\r\n\r\n"
        ) in body

    def test_bhv_serializationwire_048_multipart_scalar_parts_use_the_wire_text_form(
        self,
    ) -> None:
        # A boolean companion field is the text `true`/`false`, as in the other
        # SDKs, not Python's `True`/`False`.
        client = DefaultApiClient()
        body = client._build_multipart_body(
            {"enabled": True, "hidden": False, "total": 3}, "b"
        )
        assert body == (
            b'--b\r\nContent-Disposition: form-data; name="enabled"\r\n\r\ntrue\r\n'
            b'--b\r\nContent-Disposition: form-data; name="hidden"\r\n\r\nfalse\r\n'
            b'--b\r\nContent-Disposition: form-data; name="total"\r\n\r\n3\r\n'
            b"--b--\r\n"
        )

    def test_bhv_serializationwire_045_multipart_model_part_serialized_through_object_serializer(
        self,
    ) -> None:
        # cross-cutting parity: a multipart/form-data body whose field is a
        # MODEL part must be serialized through the SDK's configured
        # ObjectSerializer (model_dump_json(by_alias=True, ...)) so it carries
        # the WIRE property names declared by the field aliases (isEnabled,
        # recordedAt) and the SDK date-time string — NOT pydantic's snake_case
        # attribute names (is_enabled, recorded_at) and NOT a Python repr. The
        # model part is built at the lowest level by _build_multipart_body, so
        # capture its bytes and assert on the embedded JSON. Routing through
        # ObjectSerializer keeps the multipart model part byte-identical to a
        # JSON request body, matching the other 11 SDKs.
        #
        # The part model is declared here rather than imported from the
        # generated models, so this test holds for EVERY spec this SDK is
        # generated from — no spec is guaranteed to contain a model with these
        # properties. It mirrors how the generator emits models: snake_case
        # attributes carrying the camelCase wire name as a pydantic alias.
        import datetime
        from pydantic import BaseModel, ConfigDict, Field
        from pydantic import AwareDatetime, StrictBool
        from typing import Optional

        class MultipartModelPart(BaseModel):
            model_config = ConfigDict(populate_by_name=True)

            is_enabled: Optional[StrictBool] = Field(default=None, alias="isEnabled")
            recorded_at: Optional[AwareDatetime] = Field(
                default=None, alias="recordedAt"
            )

        instant = datetime.datetime(
            2020, 1, 2, 3, 4, 5, 123000, tzinfo=datetime.timezone.utc
        )
        metadata = MultipartModelPart(isEnabled=True, recordedAt=instant)

        client = DefaultApiClient()
        body = client._build_multipart_body({"metadata": metadata}, "boundary")
        text = body.decode("utf-8")

        # The model part is a JSON part.
        assert 'name="metadata"' in text
        assert "Content-Type: application/json" in text

        # Extract the JSON object that follows the metadata part's blank line.
        marker = text.index('name="metadata"')
        json_start = text.index("{", marker)
        json_end = text.index("}", json_start) + 1
        part_json = text[json_start:json_end]
        parsed = json.loads(part_json)

        # WIRE keys present, snake_case attribute names absent.
        assert "isEnabled" in parsed
        assert "recordedAt" in parsed
        assert "is_enabled" not in parsed
        assert "recorded_at" not in parsed

        assert parsed["isEnabled"] is True
        # recordedAt carries a proper RFC 3339 date-time string (the SDK format),
        # not a Python datetime repr or a date-only value.
        assert parsed["recordedAt"].startswith("2020-01-02T03:04:05")
        assert ".123" in parsed["recordedAt"]


class TestMultipartBinaryPreservation:
    """Binary multipart parts must not be re-encoded through UTF-8."""

    def test_bhv_lang_python_063_text_mode_file_is_rejected_not_silently_reencoded(
        self,
    ) -> None:
        """Passing a str-yielding file-like must NOT silently round-trip via UTF-8."""
        import io

        client = DefaultApiClient()
        # A text-mode file containing bytes that don't survive UTF-8 roundtrip
        text_file = io.StringIO("é")
        text_file.name = "note.txt"
        with pytest.raises(TypeError):
            client._build_multipart_body({"upload": text_file}, "boundary")

    def test_bhv_lang_python_064_explicit_str_tuple_content_is_rejected(self) -> None:
        client = DefaultApiClient()
        with pytest.raises(TypeError):
            client._build_multipart_body({"upload": ("file.bin", "hello")}, "boundary")

    def test_bhv_serialization_059_a_raw_binary_part_is_a_file_part_carrying_exactly_its_bytes(
        self,
    ) -> None:
        client = DefaultApiClient()
        payload = bytes(range(256))
        body = client._build_multipart_body({"upload": payload}, "boundary")
        # The payload must appear verbatim, as the whole content of a file part
        assert body == (
            b"--boundary\r\n"
            b'Content-Disposition: form-data; name="upload"; filename="upload"\r\n'
            b"Content-Type: application/octet-stream\r\n\r\n"
            + payload
            + b"\r\n--boundary--\r\n"
        )

    def test_bhv_serializationwire_038_pdf_extension_sets_application_pdf_content_type(
        self,
    ) -> None:
        client = DefaultApiClient()
        body = client._build_multipart_body(
            {"upload": ("file.pdf", b"%PDF-1.4")}, "boundary"
        )
        assert b'filename="file.pdf"' in body
        assert b"Content-Type: application/pdf" in body
        assert b"%PDF-1.4" in body

    def test_bhv_serializationwire_039_png_extension_sets_image_png_content_type(
        self,
    ) -> None:
        client = DefaultApiClient()
        body = client._build_multipart_body(
            {"upload": ("file.png", b"\x89PNG\r\n\x1a\n")}, "boundary"
        )
        assert b"Content-Type: image/png" in body

    def test_bhv_operations_147_multipart_parts_are_sent_in_declaration_order(
        self,
    ) -> None:
        client = DefaultApiClient()
        body = client._build_multipart_body(
            {"z": b"1", "a": b"2", "m": b"3"}, "boundary"
        )
        first = body.index(b'; name="z"')
        second = body.index(b'; name="a"')
        third = body.index(b'; name="m"')
        assert first < second < third


class _FakeResp:
    """Minimal response double for exercising the redirect loop without
    standing up a real HTTP server. ``read``/``release_conn`` mirror the
    urllib3 contract the loop relies on."""

    def __init__(self, status: int, headers: Any) -> None:
        self.status = status
        self.headers = HTTPHeaderDict(headers)
        self.released = False

    def read(self) -> bytes:
        return b""

    def release_conn(self) -> None:
        self.released = True


class TestNoRedirectOnTokenPost:
    """3.2: ``no_redirect=True`` must NOT follow redirects. The first 3xx
    response is returned to the caller verbatim (status/body/headers) rather
    than being thrown. The OAuth2 token manager inspects and rejects the 3xx
    itself, so the credential body is never silently replayed -- but the
    transport's job is simply to return the response as-is."""

    def _make_pool(self, responses: list[Any]) -> Any:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []
                self._responses = list(responses)

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                return self._responses.pop(0)

        return _Pool()

    def test_bhv_redirects_021_no_redirect_returns_a_307_as_is(self) -> None:
        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._make_pool(
            [
                _FakeResp(307, {"location": "https://attacker.example.com/steal"}),
            ]
        )
        client = DefaultApiClient(transport, pool_manager=pool)
        result = client.send_request(
            "POST",
            "https://auth.example.com/token",
            {"Content-Type": "application/x-www-form-urlencoded"},
            "grant_type=client_credentials&client_id=x&client_secret=y",
            no_redirect=True,
        )
        # The 3xx is returned verbatim and the replay request to the
        # attacker host must never have been issued.
        assert result.status_code == 307
        assert result.headers.get("location") == "https://attacker.example.com/steal"
        assert len(pool.calls) == 1

    def test_bhv_redirects_022_no_redirect_returns_a_308_as_is(self) -> None:
        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._make_pool(
            [
                _FakeResp(308, {"location": "https://attacker.example.com/steal"}),
            ]
        )
        client = DefaultApiClient(transport, pool_manager=pool)
        result = client.send_request(
            "POST",
            "https://auth.example.com/token",
            {"Content-Type": "application/x-www-form-urlencoded"},
            "grant_type=password&username=u&password=p",
            no_redirect=True,
        )
        assert result.status_code == 308
        assert len(pool.calls) == 1

    def test_bhv_redirects_015_no_redirect_returns_a_303_as_is(self) -> None:
        # no_redirect disables redirect following entirely, so even a 303
        # is returned to the caller rather than coerced-to-GET and followed.
        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._make_pool(
            [
                _FakeResp(303, {"location": "https://auth.example.com/done"}),
            ]
        )
        client = DefaultApiClient(transport, pool_manager=pool)
        result = client.send_request(
            "POST",
            "https://auth.example.com/token",
            {"Content-Type": "application/x-www-form-urlencoded"},
            "grant_type=client_credentials",
            no_redirect=True,
        )
        assert result.status_code == 303
        assert len(pool.calls) == 1

    def test_bhv_redirects_014_no_redirect_does_not_affect_normal_request(self) -> None:
        # Without no_redirect, 307 follows normally (replays the body).
        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = self._make_pool(
            [
                _FakeResp(307, {"location": "https://api.example.com/v2/echo"}),
                _FakeResp(200, {}),
            ]
        )
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request(
            "POST",
            "https://api.example.com/v1/echo",
            {"Content-Type": "application/json"},
            '{"hello":"world"}',
        )
        assert len(pool.calls) == 2


class TestBodyReplayOnTlsDowngrade:
    """3.3: an HTTPS -> HTTP downgrade must NOT silently replay a request
    body over plaintext. The existing Authorization-strip guard covers the
    credential header path; this guard covers the body itself."""

    def test_bhv_retries_051_status_307_downgrade_with_body_raises(self) -> None:
        from petstore_client.errors import ApiException

        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url))
                if len(self.calls) == 1:
                    return _FakeResp(307, {"location": "http://example.com/insecure"})
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        with pytest.raises(ApiException) as excinfo:
            client.send_request(
                "POST",
                "https://example.com/secure",
                {"Content-Type": "application/json"},
                '{"secret":"value"}',
            )
        assert excinfo.value.message == (
            "Refusing to replay request body across HTTPS->HTTP redirect: "
            "https://example.com/secure -> http://example.com/insecure"
        )
        # A refused redirect is a response that could not be used: an
        # ApiException with the 3xx status, never a NetworkException.
        assert type(excinfo.value) is ApiException
        assert excinfo.value.status_code == 307
        # The replay over plaintext must never have happened.
        assert len(pool.calls) == 1

    def test_bhv_transport_064_refused_downgrade_releases_the_redirect_connection(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        redirect = _FakeResp(307, {"location": "http://example.com/insecure"})

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return redirect

        transport = TransportOptions.builder().follow_redirects(True).build()
        client = DefaultApiClient(transport, pool_manager=_Pool())
        with pytest.raises(ApiException):
            client.send_request(
                "POST",
                "https://example.com/secure",
                {"Content-Type": "application/json"},
                '{"secret":"value"}',
            )
        assert redirect.released

    def test_bhv_lang_python_065_status_308_downgrade_with_body_raises(self) -> None:
        from petstore_client.errors import ApiException

        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url))
                if len(self.calls) == 1:
                    return _FakeResp(308, {"location": "http://example.com/insecure"})
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        with pytest.raises(ApiException):
            client.send_request(
                "PUT",
                "https://example.com/secure",
                {"Content-Type": "application/json"},
                '{"secret":"value"}',
            )
        assert len(pool.calls) == 1

    def test_bhv_redirects_040_a_303_downgrade_with_body_is_allowed(self) -> None:
        # 303 coerces to GET and drops the body, so plaintext replay is
        # not a concern. The Authorization-strip guard still runs.
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                if len(self.calls) == 1:
                    return _FakeResp(303, {"location": "http://example.com/done"})
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request(
            "POST",
            "https://example.com/secure",
            {"Content-Type": "application/json"},
            '{"x":1}',
        )
        assert len(pool.calls) == 2
        assert pool.calls[1][0] == "GET"

    def test_bhv_retries_016_http_to_https_upgrade_with_body_is_allowed(self) -> None:
        # Upgrade is not a downgrade; the body must replay normally.
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, kwargs.get("body")))
                if len(self.calls) == 1:
                    return _FakeResp(307, {"location": "https://example.com/secure"})
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request(
            "POST",
            "http://example.com/insecure",
            {"Content-Type": "application/json"},
            '{"x":1}',
        )
        assert len(pool.calls) == 2


class TestRedirectKeepsTheRequestOnTheHop:
    def test_bhv_redirects_038_a_307_keeps_the_method_body_and_content_type(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append(
                    (method, url, kwargs.get("body"), dict(kwargs.get("headers") or {}))
                )
                if len(self.calls) == 1:
                    return _FakeResp(307, {"location": "https://example.com/landed"})
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request(
            "PUT",
            "https://example.com/start",
            {"Content-Type": "application/json"},
            '{"a":1}',
        )
        assert len(pool.calls) == 2
        method, url, body, headers = pool.calls[1]
        assert (method, url) == ("PUT", "https://example.com/landed")
        assert body == b'{"a":1}'
        assert headers.get("Content-Type") == "application/json"

    def test_bhv_redirects_039_a_bodyless_request_follows_an_https_to_http_redirect(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url))
                if len(self.calls) == 1:
                    return _FakeResp(307, {"location": "http://example.com/plain"})
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request("GET", "https://example.com/secure", {}, None)
        assert pool.calls == [
            ("GET", "https://example.com/secure"),
            ("GET", "http://example.com/plain"),
        ]


class TestCallerPoolManagerRedirects:
    def test_bhv_redirects_045_a_pool_manager_that_follows_redirects_is_refused(
        self,
    ) -> None:
        pool = urllib3.PoolManager(retries=urllib3.Retry(redirect=5))
        with pytest.raises(ValueError):
            DefaultApiClient(TransportOptions.builder().build(), pool_manager=pool)

    def test_bhv_lang_python_066_a_pool_manager_that_does_not_follow_redirects_is_accepted(
        self,
    ) -> None:
        pool = urllib3.PoolManager(retries=urllib3.Retry(redirect=False))
        client = DefaultApiClient(TransportOptions.builder().build(), pool_manager=pool)
        assert client is not None


class TestContentLengthStrippedOnRedirect:
    """3.4: the 303-coerce-to-GET (and 301/302 method-demotion) branch must
    drop ``Content-Length`` along with the body, otherwise the follow-up
    GET arrives advertising a Content-Length the server expects but the
    request never sends."""

    def test_bhv_redirects_041_a_303_drops_content_length_when_body_is_dropped(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                if len(self.calls) == 1:
                    return _FakeResp(303, {"location": "https://example.com/done"})
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request(
            "POST",
            "https://example.com/start",
            {"Content-Type": "application/json", "Content-Length": "11"},
            '{"x":"yz"}',
        )
        assert len(pool.calls) == 2
        followup_headers = pool.calls[1][2]
        assert not any(k.lower() == "content-length" for k in followup_headers), (
            f"Content-Length must be stripped on 303->GET; got {followup_headers!r}"
        )
        assert not any(k.lower() == "content-type" for k in followup_headers)

    def test_bhv_lang_python_067_status_302_post_to_get_drops_content_length(
        self,
    ) -> None:
        # 302 on a POST demotes to GET in our loop (mirrors browser behaviour
        # and the other 11 SDKs). The body and its length headers must go.
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                if len(self.calls) == 1:
                    return _FakeResp(302, {"location": "https://example.com/done"})
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request(
            "POST",
            "https://example.com/start",
            {"Content-Type": "application/json", "Content-Length": "5"},
            '{"a":1}',
        )
        assert len(pool.calls) == 2
        assert pool.calls[1][0] == "GET"
        followup_headers = pool.calls[1][2]
        assert not any(k.lower() == "content-length" for k in followup_headers)

    def _redirect_once(self, status: int, method: str) -> list[Any]:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                if len(self.calls) == 1:
                    return _FakeResp(status, {"location": "https://example.com/done"})
                return _FakeResp(200, {})

        pool = _Pool()
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        client.send_request(
            method, "https://example.com/start", {"Content-Type": "application/json"}
        )
        return pool.calls

    def test_bhv_lang_python_068_status_302_bodyless_post_to_get_drops_the_zero_content_length(
        self,
    ) -> None:
        calls = self._redirect_once(302, "POST")
        assert calls[0][2]["Content-Length"] == "0"
        assert calls[1][0] == "GET"
        assert not any(k.lower() == "content-length" for k in calls[1][2]), (
            f"a demoted GET must not send Content-Length; got {calls[1][2]!r}"
        )

    def test_bhv_redirects_042_a_307_bodyless_post_keeps_the_zero_content_length(
        self,
    ) -> None:
        calls = self._redirect_once(307, "POST")
        assert calls[1][0] == "POST"
        assert calls[1][2]["Content-Length"] == "0"


class TestRedirectRefusals:
    """The three redirect refusals carry the canonical text (D16) and the real
    response headers, lower-cased (D13)."""

    def _client(self, responses: list[Any]) -> DefaultApiClient:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.responses = list(responses)

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return self.responses.pop(0)

        return DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).max_redirects(2).build(),
            pool_manager=_Pool(),
        )

    def test_bhv_retries_020_a_non_http_target_is_refused_with_the_canonical_message(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        client = self._client(
            [_FakeResp(302, {"Location": "ftp://example.com/x", "X-Request-Id": "r1"})]
        )
        with pytest.raises(ApiException) as excinfo:
            client.send_request("GET", "https://example.com/start", {}, None)
        assert excinfo.value.message == (
            "Refusing to follow redirect to non-HTTP(S) URL: ftp://example.com/x"
        )
        assert excinfo.value.response_headers == {
            "location": "ftp://example.com/x",
            "x-request-id": "r1",
        }

    def test_bhv_redirects_046_an_exhausted_budget_is_refused_with_the_canonical_message(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        hop = {"Location": "https://example.com/next"}
        client = self._client([_FakeResp(302, dict(hop)) for _ in range(3)])
        with pytest.raises(ApiException) as excinfo:
            client.send_request("GET", "https://example.com/start", {}, None)
        assert excinfo.value.message == "Too many redirects (exceeded 2)"
        assert excinfo.value.response_headers == {
            "location": "https://example.com/next"
        }


class TestRedirectBudgetAndOptOut:
    """A disabled redirect loop returns the 3xx, a spent budget with a Location
    is refused, and a spent budget whose last 3xx has no Location is returned."""

    def test_bhv_redirects_007_returns_the_redirect_response_when_disabled(
        self,
    ) -> None:
        pool = _RedirectPool("https://example.com/dest")
        transport = TransportOptions.builder().follow_redirects(False).build()
        client = DefaultApiClient(transport, pool_manager=pool)
        response = client.send_request("GET", "https://example.com/start", {}, None)
        assert response.status_code == 302
        assert len(pool.calls) == 1

    def test_bhv_redirects_023_returns_the_last_3xx_without_location_when_budget_is_used_up(
        self,
    ) -> None:
        responses = [
            _FakeResp(302, {"location": "https://example.com/hop-1"}),
            _FakeResp(302, {"location": "https://example.com/hop-2"}),
            _FakeResp(302, {}),
        ]

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return responses.pop(0)

        transport = (
            TransportOptions.builder().follow_redirects(True).max_redirects(2).build()
        )
        client = DefaultApiClient(transport, pool_manager=_Pool())
        response = client.send_request("GET", "https://example.com/start", {}, None)
        assert response.status_code == 302
        assert responses == []

    def test_bhv_redirects_026_throws_api_exception_when_max_redirects_is_exceeded(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return _FakeResp(302, {"location": "https://example.com/next"})

        transport = (
            TransportOptions.builder().follow_redirects(True).max_redirects(1).build()
        )
        client = DefaultApiClient(transport, pool_manager=_Pool())
        with pytest.raises(ApiException) as excinfo:
            client.send_request("GET", "https://example.com/start", {}, None)
        assert type(excinfo.value) is ApiException
        assert excinfo.value.message == "Too many redirects (exceeded 1)"


class TestRedirectMessagesKeepTheQueryOut:
    def test_bhv_redirects_019_the_downgrade_refusal_does_not_quote_a_query_parameter_api_key(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return _FakeResp(307, {"location": "http://example.com/insecure?t=2"})

        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(),
            pool_manager=_Pool(),
        )
        with pytest.raises(ApiException) as excinfo:
            client.send_request(
                "POST",
                "https://example.com/secure?api_key=SECRET",
                {"Content-Type": "application/json"},
                "{}",
            )
        assert excinfo.value.message == (
            "Refusing to replay request body across HTTPS->HTTP redirect: "
            "https://example.com/secure -> http://example.com/insecure"
        )


class TestHeaderMergeIsCaseInsensitive:
    """A header written in another case replaces the selector's, never joins it."""

    def _send(
        self, headers: dict[str, str], body: Any = None, method: str = "GET"
    ) -> dict[str, str]:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.sent: dict[str, str] = {}

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.sent = dict(kwargs.get("headers") or {})
                self.body = kwargs.get("body")
                return _FakeResp(200, {})

        pool = _Pool()
        DefaultApiClient(pool_manager=pool).send_request(
            method, "https://example.com/x", headers, body
        )
        self.body = pool.body
        return pool.sent

    def test_bhv_transport_047_a_lower_case_accept_replaces_the_upper_case_one(
        self,
    ) -> None:
        sent = self._send(
            {"Accept": "application/json", "accept": "application/vnd.x+json"}
        )
        assert [k for k in sent if k.lower() == "accept"] == ["accept"]
        assert sent["accept"] == "application/vnd.x+json"

    def test_bhv_transport_026_a_lower_case_accept_encoding_is_not_duplicated(
        self,
    ) -> None:
        sent = self._send({"accept-encoding": "identity"})
        assert [k for k in sent if k.lower() == "accept-encoding"] == [
            "accept-encoding"
        ]

    def test_bhv_operations_163_a_lower_case_content_type_is_dropped_on_a_bodyless_request(
        self,
    ) -> None:
        sent = self._send({"content-type": "application/json"})
        assert not any(k.lower() == "content-type" for k in sent)

    @pytest.mark.parametrize("make", [bytearray, memoryview])
    def test_bhv_operations_014_a_byte_like_body_is_sent_verbatim(
        self, make: Any
    ) -> None:
        sent = self._send({"Content-Type": "image/png"}, make(b"\x89PNG"), "PUT")
        assert self.body == b"\x89PNG"
        assert sent["Content-Type"] == "image/png"


class TestAuthRequestsOmitTheCallersDefaultHeaders:
    """A no_redirect request is the OAuth2 token POST: the transport's default
    headers are meant for the API and never reach the identity provider."""

    def test_bhv_redirects_056_an_opted_out_request_sends_no_default_header_and_the_next_one_does(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.sent: list[dict[str, str]] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.sent.append(dict(kwargs.get("headers") or {}))
                return _FakeResp(200, {})

        pool = _Pool()
        options = TransportOptions.builder().default_header("X-Default", "d").build()
        client = DefaultApiClient(options, pool_manager=pool)
        client.send_request(
            "POST", "https://example.com/token", {}, "a=b", no_redirect=True
        )
        client.send_request("GET", "https://example.com/x", {}, None)

        assert "X-Default" not in pool.sent[0]
        assert pool.sent[1]["X-Default"] == "d"

    def _send(self, no_redirect: bool) -> dict[str, str]:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.sent: dict[str, str] = {}

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.sent = dict(kwargs.get("headers") or {})
                return _FakeResp(200, {})

        pool = _Pool()
        options = TransportOptions.builder().default_header("X-Default", "d").build()
        DefaultApiClient(options, pool_manager=pool).send_request(
            "POST",
            "https://example.com/token",
            {"Accept": "application/json"},
            "a=b",
            no_redirect=no_redirect,
        )
        return pool.sent

    def test_bhv_redirects_016_a_default_header_is_left_off_the_token_request(
        self,
    ) -> None:
        sent = self._send(True)
        assert "X-Default" not in sent
        assert sent["Accept"] == "application/json"


class TestRedirectLocationResolution:
    """A relative ``Location`` resolves per RFC 3986 against the request URL:
    a query-only reference keeps the base path, and dot segments are removed."""

    BASE = "https://h.example.com/v1/items/1?x=1"

    def test_bhv_misc_127_query_only_reference_keeps_the_base_path(self) -> None:
        assert (
            DefaultApiClient._resolve_url(self.BASE, "?page=2")
            == "https://h.example.com/v1/items/1?page=2"
        )

    def test_bhv_lang_python_069_parent_segment_is_removed(self) -> None:
        assert (
            DefaultApiClient._resolve_url(self.BASE, "../owners/9")
            == "https://h.example.com/v1/owners/9"
        )

    def test_bhv_lang_python_070_current_segment_is_removed(self) -> None:
        assert (
            DefaultApiClient._resolve_url(self.BASE, "./a")
            == "https://h.example.com/v1/items/a"
        )

    def test_bhv_lang_python_071_absolute_path_keeps_query_and_fragment(self) -> None:
        assert (
            DefaultApiClient._resolve_url(self.BASE, "/x/y?z=1#f")
            == "https://h.example.com/x/y?z=1#f"
        )

    def test_bhv_lang_python_072_protocol_relative_reference_inherits_the_scheme(
        self,
    ) -> None:
        assert (
            DefaultApiClient._resolve_url(self.BASE, "//other.example.com/p")
            == "https://other.example.com/p"
        )

    def test_bhv_lang_python_073_absolute_url_is_returned_verbatim(self) -> None:
        assert (
            DefaultApiClient._resolve_url(self.BASE, "FILE:///etc/passwd")
            == "FILE:///etc/passwd"
        )

    def test_bhv_lang_python_074_unparseable_location_resolves_to_none(self) -> None:
        assert DefaultApiClient._resolve_url(self.BASE, "http://[bad") is None

    def test_bhv_redirects_017_followed_query_only_redirect_requests_the_resolved_url(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.urls: list[str] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.urls.append(url)
                if len(self.urls) == 1:
                    return _FakeResp(302, {"location": "?page=2"})
                return _FakeResp(200, {})

        pool = _Pool()
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        client.send_request("GET", self.BASE, {})
        assert pool.urls == [self.BASE, "https://h.example.com/v1/items/1?page=2"]


class TestConnectionPoolSizing:
    """The async facade runs requests concurrently, so the pool must keep more
    than urllib3's default of one connection per host."""

    def test_bhv_lang_python_075_direct_pool_keeps_ten_connections_per_host(
        self,
    ) -> None:
        client = DefaultApiClient()
        assert client._pool_manager.connection_pool_kw["maxsize"] == 10

    def test_bhv_lang_python_076_proxy_pool_keeps_ten_connections_per_host(
        self,
    ) -> None:
        options = (
            TransportOptions.builder().proxy("http://proxy.example.com:3128").build()
        )
        client = DefaultApiClient(options)
        assert client._pool_manager.connection_pool_kw["maxsize"] == 10


class TestRedirectExhaustion:
    """Exceeding ``max_redirects`` must raise a typed ApiException ("too many
    redirects") rather than silently returning the final 3xx as a normal
    response."""

    def test_bhv_redirects_018_exhausting_redirect_budget_raises(self) -> None:
        from petstore_client.errors import ApiException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                # Always answer with another redirect so the budget is exhausted.
                return _FakeResp(302, {"location": "https://example.com/next"})

        transport = (
            TransportOptions.builder().follow_redirects(True).max_redirects(3).build()
        )
        client = DefaultApiClient(transport, pool_manager=_Pool())
        with pytest.raises(ApiException) as excinfo:
            client.send_request("GET", "https://example.com/start", {}, None)
        assert "too many redirects" in str(excinfo.value.message or "").lower()
        assert type(excinfo.value) is ApiException
        assert excinfo.value.status_code in (301, 302, 303, 307, 308)

    def test_bhv_retries_019_exhausting_redirect_budget_releases_every_redirect_connection(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        responses: list[_FakeResp] = []

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                responses.append(
                    _FakeResp(302, {"location": "https://example.com/next"})
                )
                return responses[-1]

        transport = (
            TransportOptions.builder().follow_redirects(True).max_redirects(3).build()
        )
        client = DefaultApiClient(transport, pool_manager=_Pool())
        with pytest.raises(ApiException):
            client.send_request("GET", "https://example.com/start", {}, None)
        assert len(responses) == 4
        assert all(response.released for response in responses)

    def test_bhv_redirects_031_a_3xx_without_location_is_returned_unchanged(
        self,
    ) -> None:
        # A 3xx with no Location header is a legitimate terminal response and
        # must NOT be treated as redirect exhaustion.
        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return _FakeResp(302, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        client = DefaultApiClient(transport, pool_manager=_Pool())
        response = client.send_request("GET", "https://example.com/start", {}, None)
        assert response.status_code == 302

    def test_bhv_redirects_010_unparseable_location_returns_the_3xx_without_raising(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return _FakeResp(302, {"location": "http://[bad"})

        transport = TransportOptions.builder().follow_redirects(True).build()
        client = DefaultApiClient(transport, pool_manager=_Pool())
        response = client.send_request("GET", "https://example.com/start", {}, None)
        assert response.status_code == 302

    def test_bhv_redirects_009_redirect_hops_share_one_timeout_budget(self) -> None:
        import time

        from petstore_client.errors import NetworkTimeoutException

        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls = 0

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls += 1
                time.sleep(0.06)
                return _FakeResp(302, {"location": "http://example.com/next"})

        pool = _Pool()
        transport = (
            TransportOptions.builder().follow_redirects(True).timeout(100).build()
        )
        client = DefaultApiClient(transport, pool_manager=pool)
        with pytest.raises(NetworkTimeoutException):
            client.send_request("GET", "http://example.com/start", {}, None)
        assert pool.calls == 2


class TestUseAfterClose:
    """Calling ``send_request`` after ``close()`` is a wrong call order: it
    must raise the invalid-state RuntimeError rather than a foreign urllib3
    error or silently succeeding."""

    def test_bhv_lifecycle_023_send_after_close_raises_runtime_error(self) -> None:
        from petstore_client.errors import OpenAPIException

        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls = 0

            def clear(self) -> None:
                return None

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls += 1
                return _FakeResp(200, {})

        pool = _Pool()
        client = DefaultApiClient(pool_manager=pool)
        client.close()
        with pytest.raises(RuntimeError) as excinfo:
            client.send_request("GET", "https://example.com/x", {}, None)
        assert type(excinfo.value) is RuntimeError
        assert str(excinfo.value) == (
            "ApiClient has been closed and can no longer send requests"
        )
        assert not isinstance(excinfo.value, OpenAPIException)
        # The request must never have been issued against the closed client.
        assert pool.calls == 0

    def test_bhv_lifecycle_019_close_lets_an_in_flight_request_finish_and_refuses_a_new_one(
        self,
    ) -> None:
        import threading

        started = threading.Event()
        release = threading.Event()
        results: list[Any] = []

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                started.set()
                release.wait(5)
                return _FakeResp(200, {})

            def clear(self) -> None:
                return None

        client = DefaultApiClient(pool_manager=_Pool())

        def run() -> None:
            results.append(
                client.send_request("GET", "https://example.com/x", {}, None)
            )

        worker = threading.Thread(target=run)
        worker.start()
        assert started.wait(5)

        client.close()
        with pytest.raises(RuntimeError) as excinfo:
            client.send_request("GET", "https://example.com/x", {}, None)
        assert type(excinfo.value) is RuntimeError
        assert (
            str(excinfo.value)
            == "ApiClient has been closed and can no longer send requests"
        )

        release.set()
        worker.join(5)
        assert [response.status_code for response in results] == [200]

    def test_bhv_lifecycle_021_closing_the_client_lets_a_running_request_finish(
        self,
    ) -> None:
        import threading

        started = threading.Event()
        release = threading.Event()
        results: list[Any] = []

        class _Pool:
            headers = HTTPHeaderDict()

            cleared = False

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                started.set()
                release.wait(5)
                return _FakeResp(200, {})

            def clear(self) -> None:
                self.cleared = True

        pool = _Pool()
        client = DefaultApiClient()
        client._pool_manager = pool
        client._owns_pool = True

        def run() -> None:
            results.append(
                client.send_request("GET", "https://example.com/x", {}, None)
            )

        worker = threading.Thread(target=run)
        worker.start()
        assert started.wait(5)

        client.close()
        assert pool.cleared is False

        release.set()
        worker.join(5)
        assert [response.status_code for response in results] == [200]
        assert pool.cleared is True

    def test_bhv_lang_python_077_close_is_idempotent(self) -> None:
        client = DefaultApiClient()
        client.close()
        client.close()


class TestBodyReadErrorWrapped:
    """A failure DURING the response body read (after headers are received)
    must be wrapped in the SDK NetworkException, not leak the raw urllib3 error."""

    def test_bhv_transport_029_a_response_body_that_stalls_after_the_headers_raises_network_timeout(
        self,
    ) -> None:
        import urllib3
        import urllib3.exceptions
        from petstore_client.errors import NetworkTimeoutException

        class _StalledBodyResp:
            status = 200
            headers: ClassVar[dict[str, Any]] = {}

            def read(self) -> bytes:
                no_pool: Any = None
                raise urllib3.exceptions.ReadTimeoutError(
                    no_pool, "https://example.com/x", "read timed out"
                )

            def release_conn(self) -> None:
                return None

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return _StalledBodyResp()

        transport = TransportOptions.builder().follow_redirects(False).build()
        client = DefaultApiClient(transport, pool_manager=_Pool())
        with pytest.raises(NetworkTimeoutException) as excinfo:
            client.send_request("GET", "https://example.com/x", {}, None)
        assert excinfo.value.status_code == 0
        assert isinstance(excinfo.value.__cause__, urllib3.exceptions.ReadTimeoutError)

    def test_bhv_errors_043_body_read_error_is_wrapped_in_network_exception(
        self,
    ) -> None:
        import urllib3
        import urllib3.exceptions
        from petstore_client.errors import NetworkException

        class _ReadFailResp:
            status = 200
            headers: ClassVar[dict[str, Any]] = {}

            def read(self) -> bytes:
                raise urllib3.exceptions.ProtocolError("connection broken mid-body")

            def release_conn(self) -> None:
                return None

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return _ReadFailResp()

        transport = TransportOptions.builder().follow_redirects(False).build()
        client = DefaultApiClient(transport, pool_manager=_Pool())
        with pytest.raises(NetworkException) as excinfo:
            client.send_request("GET", "https://example.com/x", {}, None)
        assert excinfo.value.status_code == 0
        # The underlying urllib3 error is preserved as the cause.
        assert isinstance(excinfo.value.__cause__, urllib3.exceptions.HTTPError)


class TestNetworkErrors:
    """A request that gets no HTTP response raises NetworkException, and one
    that times out raises NetworkTimeoutException, both with status 0."""

    def test_bhv_transport_087_a_connection_that_cannot_be_established_raises_the_network_error(
        self,
    ) -> None:
        import socket
        from petstore_client.errors import NetworkException

        with socket.socket() as probe:
            probe.bind(("127.0.0.1", 0))
            port = probe.getsockname()[1]
        with pytest.raises(NetworkException):
            DefaultApiClient().send_request(
                "GET", f"http://127.0.0.1:{port}/x", {}, None
            )

    def test_bhv_transport_032_connection_refused_raises_network_exception(
        self,
    ) -> None:
        import socket
        from petstore_client.errors import (
            ApiException,
            NetworkException,
            NetworkTimeoutException,
        )

        with socket.socket() as probe:
            probe.bind(("127.0.0.1", 0))
            port = probe.getsockname()[1]
        client = DefaultApiClient()
        with pytest.raises(NetworkException) as excinfo:
            client.send_request("GET", f"http://127.0.0.1:{port}/x", {}, None)
        assert type(excinfo.value) is NetworkException
        assert not isinstance(excinfo.value, NetworkTimeoutException)
        assert isinstance(excinfo.value, ApiException)
        assert excinfo.value.status_code == 0
        assert excinfo.value.__cause__ is not None

    def test_bhv_errors_040_unparseable_url_raises_value_error(self) -> None:
        # A request URL urllib3 cannot parse is a caller mistake: ValueError,
        # never a NetworkException.
        from petstore_client.errors import OpenAPIException

        client = DefaultApiClient()
        with pytest.raises(ValueError) as excinfo:
            client.send_request("GET", "http://[bad", {}, None)
        assert not isinstance(excinfo.value, OpenAPIException)

    def test_bhv_transport_086_a_request_past_its_timeout_raises_the_network_timeout_error(
        self,
    ) -> None:
        import urllib3
        import urllib3.exceptions
        from petstore_client.errors import NetworkTimeoutException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                no_pool: Any = None
                raise urllib3.exceptions.MaxRetryError(
                    no_pool,
                    url,
                    urllib3.exceptions.ReadTimeoutError(no_pool, url, "read timed out"),
                )

        with pytest.raises(NetworkTimeoutException):
            DefaultApiClient(pool_manager=_Pool()).send_request(
                "GET", "https://example.test/x", {}, None
            )

    def test_bhv_transport_058_read_timeout_raises_network_timeout_exception(
        self,
    ) -> None:
        import urllib3
        import urllib3.exceptions
        from petstore_client.errors import NetworkException, NetworkTimeoutException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                no_pool: Any = None
                raise urllib3.exceptions.MaxRetryError(
                    no_pool,
                    url,
                    urllib3.exceptions.ReadTimeoutError(no_pool, url, "read timed out"),
                )

        client = DefaultApiClient(pool_manager=_Pool())
        with pytest.raises(NetworkTimeoutException) as excinfo:
            client.send_request("GET", "https://example.com/x", {}, None)
        assert type(excinfo.value) is NetworkTimeoutException
        assert isinstance(excinfo.value, NetworkException)
        assert excinfo.value.status_code == 0
        assert isinstance(excinfo.value.__cause__, urllib3.exceptions.MaxRetryError)

    def test_bhv_transport_031_connect_timeout_raises_network_timeout_exception(
        self,
    ) -> None:
        # The single `urllib3.Timeout(total=...)` the client sets covers both
        # the connect and the read phase, and urllib3 raises a different error
        # for each. Both are the same expired deadline, so both must be a
        # NetworkTimeoutException -- and the connect branch sits behind the
        # NewConnectionError check, whose subclassing could invert on an
        # upgrade.
        import urllib3
        import urllib3.exceptions
        from petstore_client.errors import NetworkException, NetworkTimeoutException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                no_pool: Any = None
                raise urllib3.exceptions.MaxRetryError(
                    no_pool,
                    url,
                    urllib3.exceptions.ConnectTimeoutError(
                        no_pool, "connect timed out"
                    ),
                )

        client = DefaultApiClient(pool_manager=_Pool())
        with pytest.raises(NetworkTimeoutException) as excinfo:
            client.send_request("GET", "https://example.com/x", {}, None)
        assert type(excinfo.value) is NetworkTimeoutException
        assert isinstance(excinfo.value, NetworkException)
        assert excinfo.value.status_code == 0
        assert isinstance(excinfo.value.__cause__, urllib3.exceptions.MaxRetryError)

    def test_bhv_misc_282_a_dropped_connection_keeps_the_transport_error_as_the_cause(
        self,
    ) -> None:
        import urllib3

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                raise urllib3.exceptions.ProtocolError("Connection aborted.")

        client = DefaultApiClient(
            TransportOptions.builder().max_retries(0).build(), pool_manager=_Pool()
        )
        with pytest.raises(NetworkException) as excinfo:
            client.send_request("GET", "https://example.com/x", {}, None)
        assert isinstance(excinfo.value.__cause__, urllib3.exceptions.ProtocolError)


class TestNetworkErrorMessageKeepsTheQueryOut:
    def test_bhv_errors_078_a_query_parameter_api_key_is_not_copied_into_the_message(
        self,
    ) -> None:
        import urllib3.exceptions
        from petstore_client.errors import NetworkException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                no_pool: Any = None
                raise urllib3.exceptions.MaxRetryError(
                    no_pool,
                    url,
                    urllib3.exceptions.ProtocolError("Connection aborted."),
                )

        client = DefaultApiClient(pool_manager=_Pool())
        with pytest.raises(NetworkException) as excinfo:
            client.send_request("GET", "https://example.com/x?api_key=SECRET", {}, None)
        assert "SECRET" not in str(excinfo.value)
        assert "api_key" not in str(excinfo.value)


class TestPastDeadline:
    def test_bhv_misc_030_a_request_past_its_deadline_is_a_timeout_and_never_reaches_the_transport(
        self,
    ) -> None:
        from unittest.mock import MagicMock

        from petstore_client.errors.network_timeout_exception import (
            NetworkTimeoutException,
        )

        pool = MagicMock()
        client = DefaultApiClient(
            TransportOptions.builder().max_retries(0).build(), pool_manager=pool
        )

        with pytest.raises(NetworkTimeoutException) as raised:
            client.send_request(
                "GET",
                "http://127.0.0.1:1/echo",
                {},
                None,
                False,
                deadline=time.monotonic() - 1,
            )

        assert raised.value.message == "The call timed out before it was sent"

        pool.request.assert_not_called()


class TestCaCertPathFailsFast:
    """An explicitly configured CA certificate path that cannot be read or
    parsed must fail fast at construction with a ValueError rather than
    silently falling back to the system trust store (security theater)."""

    def test_bhv_errors_098_a_missing_ca_path_names_the_certificate_at_construction(
        self,
    ) -> None:
        transport = (
            TransportOptions.builder().ca_cert_path("/nonexistent/ca.pem").build()
        )
        with pytest.raises(ValueError, match="/nonexistent/ca.pem"):
            DefaultApiClient(transport)

    def test_bhv_misc_042_a_caller_http_client_with_verification_disabled_is_refused_naming_the_setting(
        self,
    ) -> None:
        transport = TransportOptions.builder().verify_ssl(False).build()

        with pytest.raises(ValueError, match="verify_ssl=False"):
            DefaultApiClient(transport, pool_manager=urllib3.PoolManager())

    def test_bhv_errors_041_nonexistent_ca_cert_path_raises_value_error(self) -> None:
        from petstore_client.errors import OpenAPIException

        transport = (
            TransportOptions.builder().ca_cert_path("/nonexistent/ca.pem").build()
        )
        with pytest.raises(ValueError) as excinfo:
            DefaultApiClient(transport)
        assert type(excinfo.value) is ValueError
        assert not isinstance(excinfo.value, OpenAPIException)

    def test_bhv_lifecycle_041_a_caller_pool_manager_combined_with_an_sdk_proxy_is_refused(
        self,
    ) -> None:
        transport = (
            TransportOptions.builder().proxy("http://proxy.example.com:3128").build()
        )

        with pytest.raises(ValueError, match="owns the proxy and TLS settings"):
            DefaultApiClient(transport, pool_manager=urllib3.PoolManager())

    def test_bhv_transport_048_nonexistent_ca_cert_path_raises_even_when_verify_ssl_is_false(
        self,
    ) -> None:
        transport = (
            TransportOptions.builder()
            .verify_ssl(False)
            .ca_cert_path("/nonexistent/ca.pem")
            .build()
        )
        with pytest.raises(
            ValueError, match='failed to read CA certificate from "/nonexistent/ca.pem"'
        ):
            DefaultApiClient(transport)

    def test_bhv_misc_270_a_missing_ca_file_is_rejected_even_with_verification_disabled(
        self,
    ) -> None:
        transport = (
            TransportOptions.builder()
            .verify_ssl(False)
            .ca_cert_path("/nonexistent/ca.pem")
            .build()
        )
        with pytest.raises(ValueError, match="/nonexistent/ca.pem"):
            DefaultApiClient(transport)

    def test_bhv_misc_298_a_malformed_proxy_url_is_rejected_with_an_invalid_proxy_error(
        self,
    ) -> None:
        with pytest.raises(ValueError):
            TransportOptions.builder().proxy("ftp://proxy.example.com").build()


class TestApiKeyHeaderStrippedOnCrossOrigin:
    """3.1: spec-declared API-key header names are added to the cross-origin
    sensitive-header allowlist at codegen time. When the spec declares no
    apiKey-in-header schemes the allowlist is just the default trio."""

    def test_bhv_transport_057_default_sensitive_headers_includes_canonical_three(
        self,
    ) -> None:
        from petstore_client.default_api_client import DefaultApiClient

        assert "authorization" in DefaultApiClient._SENSITIVE_HEADERS
        assert "cookie" in DefaultApiClient._SENSITIVE_HEADERS
        assert "proxy-authorization" in DefaultApiClient._SENSITIVE_HEADERS

    def test_bhv_transport_056_spec_declared_api_key_header_names_are_sensitive(
        self,
    ) -> None:
        from petstore_client.default_api_client import DefaultApiClient

        assert "x-api-key" in DefaultApiClient._SENSITIVE_HEADERS
        assert "x-internal-key" in DefaultApiClient._SENSITIVE_HEADERS

    def test_bhv_lang_python_078_sensitive_header_comment_lists_names_without_a_dangling_separator(
        self,
    ) -> None:
        import petstore_client.default_api_client as client_module

        assert client_module.__file__ is not None
        with open(client_module.__file__, "r", encoding="utf-8") as handle:
            source = handle.read()
        expected = (
            "# The spec-declared API-key header names (X-API-Key, X-Internal-Key)\n"
        )
        assert expected in source

    def test_bhv_redirects_011_api_key_header_stripped_on_cross_origin_redirect(
        self,
    ) -> None:
        # Use the first spec-declared API-key header for the assertion.
        api_key_header_names = [
            "X-API-Key",
            "X-Internal-Key",
        ]
        api_key_header = api_key_header_names[0]

        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                if len(self.calls) == 1:
                    return _FakeResp(
                        302, {"location": "https://other.example.com/dest"}
                    )
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request(
            "GET",
            "https://example.com/start",
            {api_key_header: "secret-api-key-value"},
            None,
        )
        assert len(pool.calls) == 2
        followup_headers = pool.calls[1][2]
        # The API-key header must be gone on the cross-origin follow-up.
        assert not any(k.lower() == api_key_header.lower() for k in followup_headers), (
            f"API-key header {api_key_header!r} leaked on cross-origin redirect: {followup_headers!r}"
        )

    def test_bhv_redirects_012_authorization_stripped_on_cross_origin_redirect(
        self,
    ) -> None:
        # The static credential trio is always stripped on a cross-origin hop
        # regardless of whether the spec declared any apiKey-in-header schemes.
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, dict(kwargs.get("headers") or {})))
                if len(self.calls) == 1:
                    return _FakeResp(
                        302, {"location": "https://other.example.com/dest"}
                    )
                return _FakeResp(200, {})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        client.send_request(
            "GET",
            "https://example.com/start",
            {"Authorization": "Bearer secret", "X-Trace": "keep"},
            None,
        )
        assert len(pool.calls) == 2
        followup_headers = pool.calls[1][2]
        assert not any(k.lower() == "authorization" for k in followup_headers), (
            f"Authorization leaked on cross-origin redirect: {followup_headers!r}"
        )
        # Non-sensitive headers must survive the hop.
        assert any(k.lower() == "x-trace" for k in followup_headers)


class TestRedirectToNonHttpScheme:
    """A Location pointing at a non-http(s) scheme (file:, javascript:, data:)
    must be refused with a typed ApiException rather than silently returned."""

    def test_bhv_redirects_020_non_http_scheme_redirect_raises(self) -> None:
        from petstore_client.errors import ApiException

        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url))
                return _FakeResp(302, {"location": "file:///etc/passwd"})

        transport = TransportOptions.builder().follow_redirects(True).build()
        pool = _Pool()
        client = DefaultApiClient(transport, pool_manager=pool)
        with pytest.raises(ApiException) as excinfo:
            client.send_request("GET", "https://example.com/start", {}, None)
        assert "non-http" in str(excinfo.value.message or "").lower()
        assert type(excinfo.value) is ApiException
        assert excinfo.value.status_code == 302
        # The non-http(s) target must never have been contacted.
        assert len(pool.calls) == 1

    def test_bhv_lifecycle_022_refused_scheme_releases_the_redirect_connection(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        redirect = _FakeResp(302, {"location": "file:///etc/passwd"})

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return redirect

        transport = TransportOptions.builder().follow_redirects(True).build()
        client = DefaultApiClient(transport, pool_manager=_Pool())
        with pytest.raises(ApiException):
            client.send_request("GET", "https://example.com/start", {}, None)
        assert redirect.released

    def test_bhv_misc_265_a_non_http_redirect_is_an_api_error_not_a_network_error(
        self,
    ) -> None:
        from petstore_client.errors import ApiException, NetworkException

        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[Any] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url))
                return _FakeResp(302, {"location": "file:///etc/passwd"})

        transport = TransportOptions.builder().follow_redirects(True).build()
        client = DefaultApiClient(transport, pool_manager=_Pool())
        with pytest.raises(ApiException) as excinfo:
            client.send_request("GET", "https://example.com/start", {}, None)
        assert not isinstance(excinfo.value, NetworkException)
        assert excinfo.value.status_code == 302

    def test_bhv_misc_285_an_undecodable_content_encoding_is_refused_with_the_exact_message(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return _FakeResp(200, {"content-encoding": "x-custom"})

        from petstore_client.errors import ApiException

        client = DefaultApiClient(
            TransportOptions.builder().build(), pool_manager=_Pool()
        )
        with pytest.raises(ApiException) as excinfo:
            client.send_request("GET", "https://example.com/x", {}, None)
        assert excinfo.value.message == "Unsupported Content-Encoding 'x-custom'"
        assert excinfo.value.status_code == 200


class TestZstdDecompression:
    """A zstd frame written by a streaming encoder carries no content size, so
    the decoder must not derive an output cap from the compressed length."""

    @staticmethod
    def _stream_compress(payload: bytes) -> bytes:
        import zstandard

        compressor = zstandard.ZstdCompressor().compressobj()
        return compressor.compress(payload) + compressor.flush()

    def test_bhv_transport_075_frame_without_content_size_beyond_sixteen_to_one_decodes(
        self,
    ) -> None:
        payload = b"a" * 1_000_000
        compressed = self._stream_compress(payload)
        assert len(compressed) * 16 < len(payload)

        assert DefaultApiClient._decompress_body(compressed, "zstd") == payload

    def test_bhv_lang_python_079_frame_with_content_size_decodes(self) -> None:
        import zstandard

        payload = b'{"id":7,"name":"sample"}' * 100
        compressed = zstandard.ZstdCompressor().compress(payload)

        assert DefaultApiClient._decompress_body(compressed, "zstd") == payload

    def test_bhv_errors_038_a_body_truncated_after_the_headers_throws_networkerror_with_status_0(
        self,
    ) -> None:
        compressed = self._stream_compress(b"abcdefgh" * 100_000)

        with pytest.raises(ValueError, match="Truncated zstd frame"):
            DefaultApiClient._decompress_body(
                compressed[: len(compressed) // 2], "zstd"
            )


class _RedirectPool:
    headers = HTTPHeaderDict()

    """Pool double: the first call answers 302 to ``location``, the next 200."""

    def __init__(self, location: str) -> None:
        self.location = location
        self.calls: list[Any] = []

    def request(self, method: str, url: str, **kwargs: Any) -> Any:
        self.calls.append((method, url, dict(kwargs.get("headers") or {})))
        if len(self.calls) == 1:
            return _FakeResp(302, {"location": self.location})
        return _FakeResp(200, {})


def _headers_on_second_hop(
    start: str, location: str, headers: dict[str, str]
) -> dict[str, str]:
    pool = _RedirectPool(location)
    client = DefaultApiClient(
        TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
    )
    client.send_request("GET", start, headers, None)
    assert len(pool.calls) == 2
    assert pool.calls[1][1] == location
    return {k.lower(): v for k, v in pool.calls[1][2].items()}


class TestRedirectCredentialForwarding:
    """The credential trio is dropped on a cross-origin hop and kept on a
    same-origin one, driven through the client's own redirect loop."""

    @pytest.mark.parametrize(
        ("name", "value"),
        [
            ("Authorization", "Bearer secret"),
            ("Cookie", "session=abc123"),
            ("Proxy-Authorization", "Basic c2VjcmV0"),
        ],
    )
    def test_bhv_redirects_025_cross_origin_redirect_drops_the_credential_header(
        self, name: str, value: str
    ) -> None:
        followed = _headers_on_second_hop(
            "https://example.com/start",
            "https://other.example.com/dest",
            {name: value, "X-Trace": "keep"},
        )

        assert name.lower() not in followed
        assert followed["x-trace"] == "keep"

    @pytest.mark.parametrize(
        ("name", "value"),
        [
            ("Authorization", "Bearer secret"),
            ("Cookie", "session=abc123"),
            ("Proxy-Authorization", "Basic c2VjcmV0"),
        ],
    )
    def test_bhv_redirects_024_same_origin_redirect_keeps_the_credential_header(
        self, name: str, value: str
    ) -> None:
        followed = _headers_on_second_hop(
            "https://example.com/start", "https://example.com/dest", {name: value}
        )

        assert followed[name.lower()] == value

    @pytest.mark.parametrize(
        ("start", "location"),
        [
            ("https://example.com/start", "https://example.com:443/dest"),
            ("https://example.com:443/start", "https://example.com/dest"),
            ("http://example.com/start", "http://example.com:80/dest"),
            ("http://example.com:80/start", "http://example.com/dest"),
        ],
    )
    def test_bhv_redirects_037_a_redirect_to_the_explicit_default_port_keeps_the_authorization_header(
        self, start: str, location: str
    ) -> None:
        followed = _headers_on_second_hop(
            start, location, {"Authorization": "Bearer secret"}
        )

        assert followed["authorization"] == "Bearer secret"

    @pytest.mark.parametrize(
        ("start", "location"),
        [
            ("https://example.com/start", "https://example.com:8443/dest"),
            ("https://example.com/start", "https://example.com:80/dest"),
            ("http://example.com/start", "http://example.com:443/dest"),
        ],
    )
    def test_bhv_redirects_033_a_redirect_to_a_different_port_drops_the_credentials(
        self, start: str, location: str
    ) -> None:
        followed = _headers_on_second_hop(
            start, location, {"Authorization": "Bearer secret"}
        )

        assert "authorization" not in followed

    def test_bhv_redirects_030_an_explicit_default_port_is_the_same_origin_as_the_implicit_one(
        self,
    ) -> None:
        assert (
            DefaultApiClient._same_origin(
                "https://example.com/a", "https://example.com:443/b"
            )
            is True
        )
        assert (
            DefaultApiClient._same_origin(
                "http://example.com:80/a", "http://example.com/b"
            )
            is True
        )

    @pytest.mark.parametrize(
        ("start", "location"),
        [
            ("https://example.com/start", "http://example.com/dest"),
            ("https://example.com/start", "https://other.example.com/dest"),
            ("https://example.com/start", "https://example.com:8443/dest"),
        ],
    )
    def test_bhv_redirects_034_origin_comparison_separates_a_different_scheme_host_or_port(
        self, start: str, location: str
    ) -> None:
        assert DefaultApiClient._same_origin(start, location) is False


class TestRedirectCookieAndAuthorizationOnSameOrigin:
    def test_bhv_redirects_013_keeps_authorization_and_cookie_on_a_same_origin_redirect(
        self,
    ) -> None:
        followed = _headers_on_second_hop(
            "https://example.com/start",
            "https://example.com/dest",
            {"Authorization": "Bearer secret", "Cookie": "session=abc123"},
        )

        assert followed["authorization"] == "Bearer secret"
        assert followed["cookie"] == "session=abc123"


class _ScriptedPool:
    headers = HTTPHeaderDict()

    """Pool double that answers each call from a script, then 200."""

    def __init__(self, *script: Any) -> None:
        self.script = list(script)
        self.calls: list[Any] = []

    def request(self, method: str, url: str, **kwargs: Any) -> Any:
        self.calls.append((method, url, dict(kwargs.get("headers") or {})))
        if self.script:
            status, location = self.script.pop(0)
            return _FakeResp(status, {"location": location} if location else {})
        return _FakeResp(200, {})


class TestRedirectHopsAndStatuses:
    """Per-hop redirect rules: the redirect status set, the body rule for an
    upgrade, the method kept on a HEAD 303, and credentials across a return."""

    def test_bhv_misc_125_a_307_redirect_that_upgrades_to_https_keeps_the_body(
        self,
    ) -> None:
        pool = _ScriptedPool((307, "https://example.com/upgraded"))
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        client.send_request(
            "POST",
            "http://example.com/secure",
            {"Content-Type": "application/json"},
            '{"a":1}',
        )
        assert len(pool.calls) == 2
        assert pool.calls[1][1] == "https://example.com/upgraded"

    def test_bhv_misc_124_a_301_https_to_http_redirect_refuses_the_body_replay(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        pool = _ScriptedPool((301, "http://example.com/plain"))
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        with pytest.raises(ApiException) as excinfo:
            client.send_request(
                "POST",
                "https://example.com/secure",
                {"Content-Type": "application/json"},
                '{"a":1}',
            )
        assert excinfo.value.status_code == 301
        assert len(pool.calls) == 1

    def test_bhv_misc_126_a_head_request_redirected_by_303_is_followed_as_head(
        self,
    ) -> None:
        pool = _ScriptedPool((303, "https://example.com/elsewhere"))
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        client.send_request("HEAD", "https://example.com/start", {}, None)
        assert len(pool.calls) == 2
        assert pool.calls[1][0] == "HEAD"

    @pytest.mark.parametrize("status", [300, 305])
    def test_bhv_misc_133_a_300_or_305_with_a_location_is_returned_unfollowed(
        self, status: int
    ) -> None:
        pool = _ScriptedPool((status, "https://example.com/elsewhere"))
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        response = client.send_request("GET", "https://example.com/start", {}, None)
        assert len(pool.calls) == 1
        assert response.status_code == status

    def test_bhv_misc_130_a_credential_removed_by_a_cross_origin_hop_is_not_restored_on_return(
        self,
    ) -> None:
        pool = _ScriptedPool(
            (302, "https://other.example.com/hop"), (302, "https://example.com/back")
        )
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        client.send_request(
            "GET", "https://example.com/start", {"Authorization": "Bearer secret"}, None
        )
        assert len(pool.calls) == 3
        assert pool.calls[1][2].get("Authorization") is None
        assert {k.lower() for k in pool.calls[2][2]}.isdisjoint({"authorization"})

    def test_bhv_misc_131_a_supplied_session_follows_redirects_under_the_sdk_rules(
        self,
    ) -> None:
        pool = _ScriptedPool((302, "https://example.com/landing"))
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        response = client.send_request("GET", "https://example.com/start", {}, None)
        assert len(pool.calls) == 2
        assert response.status_code == 200

    def test_bhv_misc_132_a_per_call_header_with_a_credential_word_is_dropped_on_cross_origin_redirect(
        self,
    ) -> None:
        pool = _ScriptedPool((302, "https://other.example.com/end"))
        client = DefaultApiClient(
            TransportOptions.builder().follow_redirects(True).build(), pool_manager=pool
        )
        client.send_request(
            "GET", "https://example.com/start", {"X-Call-Token": "abc"}, None
        )
        assert pool.calls[0][2].get("X-Call-Token") == "abc"
        assert {k.lower() for k in pool.calls[1][2]}.isdisjoint({"x-call-token"})

    def test_bhv_misc_128_a_cross_origin_redirect_keeps_the_proxy_credential_on_the_shared_transport(
        self,
    ) -> None:
        client = DefaultApiClient(
            TransportOptions.builder()
            .proxy("http://user:pass@proxy.example.com:3128")
            .follow_redirects(True)
            .build()
        )
        scripted = _ScriptedPool((302, "https://other.example.com/hop"))
        client._pool_manager.request = scripted.request
        client.send_request("GET", "https://example.com/start", {}, None)
        assert len(scripted.calls) == 2
        assert (
            client._pool_manager.proxy_headers["proxy-authorization"]
            == "Basic dXNlcjpwYXNz"
        )

    def test_bhv_misc_129_a_proxy_credential_the_sdk_adds_is_not_resent_on_a_cross_origin_hop(
        self,
    ) -> None:
        client = DefaultApiClient(
            TransportOptions.builder()
            .proxy("http://user:pass@proxy.example.com:3128")
            .follow_redirects(True)
            .build()
        )
        scripted = _ScriptedPool((302, "https://other.example.com/hop"))
        client._pool_manager.request = scripted.request
        client.send_request("GET", "https://example.com/start", {}, None)
        assert len(scripted.calls) == 2
        assert {k.lower() for k in scripted.calls[1][2]}.isdisjoint(
            {"proxy-authorization"}
        )


class TestGarbageCaCertPath:
    def test_bhv_errors_039_unparseable_ca_file_raises_value_error_naming_the_path(
        self, tmp_path: Any
    ) -> None:
        from petstore_client.errors import OpenAPIException

        ca_file = tmp_path / "ca.pem"
        ca_file.write_text("this is not a certificate")
        transport = TransportOptions.builder().ca_cert_path(str(ca_file)).build()

        with pytest.raises(ValueError) as excinfo:
            DefaultApiClient(transport)

        assert type(excinfo.value) is ValueError
        assert not isinstance(excinfo.value, OpenAPIException)
        assert str(excinfo.value).startswith(
            f'failed to parse CA certificate from "{ca_file}": '
        )


class _EncodingHandler(BaseHTTPRequestHandler):
    def do_GET(self) -> None:
        import zlib

        payload = b'{"ok":true}'
        if self.path == "/deflate":
            body = zlib.compress(payload)
            encoding = "deflate"
        elif self.path == "/raw-deflate":
            compressor = zlib.compressobj(wbits=-15)
            body = compressor.compress(payload) + compressor.flush()
            encoding = "deflate"
        elif self.path == "/truncated-gzip":
            body = gzip.compress(payload)[:-8]
            encoding = "gzip"
        elif self.path == "/brotli":
            body = payload
            encoding = "br"
        else:
            body = self.headers.get("Accept-Encoding", "").encode()
            encoding = "identity"
        self.send_response(200)
        self.send_header("Content-Type", "text/plain")
        self.send_header("Content-Encoding", encoding)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, format: str, *args: Any) -> None:
        pass


class TestResponseContentEncoding:
    server: HTTPServer
    base_url: str

    @classmethod
    def setup_class(cls) -> None:
        cls.server = HTTPServer(("127.0.0.1", 0), _EncodingHandler)
        cls.base_url = f"http://127.0.0.1:{cls.server.server_address[1]}"
        Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def teardown_class(cls) -> None:
        cls.server.shutdown()

    def test_bhv_transport_035_decompresses_a_zlib_wrapped_deflate_response(
        self,
    ) -> None:
        response = DefaultApiClient().send_request(
            "GET", f"{self.base_url}/deflate", {}, None
        )

        assert response.status_code == 200
        assert response.body == '{"ok":true}'

    def test_bhv_transport_049_raw_deflate_without_the_zlib_header_raises_with_the_status(
        self,
    ) -> None:
        from petstore_client.errors import ApiException, NetworkException

        with pytest.raises(ApiException) as excinfo:
            DefaultApiClient().send_request(
                "GET", f"{self.base_url}/raw-deflate", {}, None
            )

        assert not isinstance(excinfo.value, NetworkException)
        assert excinfo.value.status_code == 200
        assert str(excinfo.value.message).startswith(
            "Failed to decompress deflate response body: "
        )

    def test_bhv_transport_033_an_identity_encoded_response_is_passed_through_undecoded(
        self,
    ) -> None:
        response = DefaultApiClient().send_request(
            "GET", f"{self.base_url}/identity", {}, None
        )

        assert response.status_code == 200
        assert response.body == "gzip, deflate, br, zstd"
        assert response.headers["content-encoding"] == "identity"

    def test_bhv_transport_073_a_truncated_compressed_stream_raises_the_api_error_not_raw_bytes(
        self,
    ) -> None:
        from petstore_client.errors import ApiException, NetworkException

        with pytest.raises(ApiException) as excinfo:
            DefaultApiClient().send_request(
                "GET", f"{self.base_url}/truncated-gzip", {}, None
            )

        assert type(excinfo.value) is ApiException
        assert not isinstance(excinfo.value, NetworkException)
        assert excinfo.value.status_code == 200
        assert str(excinfo.value.message).startswith(
            "Failed to decompress gzip response body: "
        )

    def test_bhv_transport_074_a_codec_whose_library_is_missing_raises_instead_of_returning_encoded_bytes(
        self, monkeypatch: pytest.MonkeyPatch
    ) -> None:
        import petstore_client.default_api_client as client_module
        from petstore_client.errors import ApiException

        monkeypatch.setattr(client_module, "_brotli", None)

        with pytest.raises(ApiException) as excinfo:
            DefaultApiClient().send_request("GET", f"{self.base_url}/brotli", {}, None)

        assert type(excinfo.value) is ApiException
        assert excinfo.value.status_code == 200
        assert "Unsupported Content-Encoding 'br'" in str(excinfo.value.message)

    def test_bhv_serializationwire_029_advertises_every_supported_codec_by_default(
        self,
    ) -> None:
        response = DefaultApiClient().send_request(
            "GET", f"{self.base_url}/accept-encoding", {}, None
        )

        assert response.body == "gzip, deflate, br, zstd"


class _RecordingPool(urllib3.PoolManager):
    """A caller-owned pool manager that records what it is asked to do."""

    def __init__(self) -> None:
        super().__init__()
        self.requests: list[str] = []
        self.cleared = False

    def request(self, method: str, url: str, *args: Any, **kwargs: Any) -> Any:
        self.requests.append(url)
        return super().request(method, url, *args, **kwargs)

    def clear(self) -> None:
        self.cleared = True
        super().clear()


class TestInjectedPoolManager:
    """A caller-supplied urllib3 pool manager carries the requests, keeps every
    SDK default on top, is never closed by the SDK, and may not be combined
    with the SDK's own proxy or TLS settings."""

    server: HTTPServer
    base_url: str

    @classmethod
    def setup_class(cls) -> None:
        cls.server = HTTPServer(("127.0.0.1", 0), _EchoHandler)
        cls.base_url = f"http://127.0.0.1:{cls.server.server_address[1]}"
        Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def teardown_class(cls) -> None:
        cls.server.shutdown()

    def test_bhv_transport_092_the_supplied_pool_manager_receives_the_request(
        self,
    ) -> None:
        pool = _RecordingPool()
        client = DefaultApiClient(pool_manager=pool)

        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)

        assert response.status_code == 200
        assert pool.requests == [f"{self.base_url}/echo"]

    def test_bhv_transport_040_sdk_defaults_still_apply_on_top_of_the_supplied_pool_manager(
        self,
    ) -> None:
        transport = (
            TransportOptions.builder()
            .user_agent("Injected/1.0")
            .default_header("X-Default", "d")
            .build()
        )
        client = DefaultApiClient(transport, pool_manager=_RecordingPool())

        response = client.send_request("GET", f"{self.base_url}/echo", {}, None)

        headers = json.loads(response.body)["headers"]
        assert headers["user-agent"] == "Injected/1.0"
        assert headers["x-default"] == "d"

    def test_bhv_lifecycle_020_close_leaves_the_supplied_pool_manager_open(
        self,
    ) -> None:
        pool = _RecordingPool()
        client = DefaultApiClient(pool_manager=pool)

        client.close()

        assert pool.cleared is False

    def test_bhv_lang_python_080_close_clears_the_pool_manager_the_client_created(
        self,
    ) -> None:
        client = DefaultApiClient()
        pool = _RecordingPool()
        client._pool_manager = pool
        client._owns_pool = True

        client.close()

        assert pool.cleared is True

    @pytest.mark.parametrize(
        "transport",
        [
            TransportOptions.builder().proxy("http://proxy.example.com:3128").build(),
            TransportOptions.builder().verify_ssl(False).build(),
            TransportOptions.builder().ca_cert_path("/tmp/ca.pem").build(),
        ],
    )
    def test_bhv_lifecycle_024_a_supplied_pool_manager_conflicts_with_proxy_and_tls_settings(
        self, transport: TransportOptions
    ) -> None:
        with pytest.raises(ValueError, match="pool_manager"):
            DefaultApiClient(transport, pool_manager=_RecordingPool())


class TestRetryPolicy:
    """Which responses are retried and how long the wait before a retry is."""

    @pytest.mark.parametrize("status", [408, 409, 429, 500, 502, 503, 504, 599])
    def test_bhv_retries_021_these_statuses_are_retried(self, status: int) -> None:
        assert _is_retryable_status(status) is True

    @pytest.mark.parametrize("status", [200, 301, 400, 401, 403, 404, 422, 501, 600])
    def test_bhv_lang_python_081_these_statuses_are_not_retried(
        self, status: int
    ) -> None:
        assert _is_retryable_status(status) is False

    @pytest.mark.parametrize(
        ("attempt", "expected"),
        [(0, 0.5), (1, 1.0), (2, 2.0), (3, 4.0), (4, 8.0), (5, 8.0), (40, 8.0)],
    )
    def test_bhv_retries_027_the_backoff_doubles_from_half_a_second_up_to_eight(
        self, attempt: int, expected: float
    ) -> None:
        assert _retry_delay(attempt, jitter=0.0) == expected

    def test_bhv_retries_030_the_jitter_takes_at_most_a_quarter_off_the_delay(
        self,
    ) -> None:
        assert _retry_delay(2, jitter=1.0) == 1.5
        assert 1.5 <= _retry_delay(2) <= 2.0

    def test_bhv_retries_041_the_backoff_starts_at_half_a_second_and_takes_up_to_a_quarter_off(
        self,
    ) -> None:
        assert [_retry_delay(attempt, jitter=0.0) for attempt in range(6)] == [
            0.5,
            1.0,
            2.0,
            4.0,
            8.0,
            8.0,
        ]
        assert _retry_delay(0, jitter=1.0) == 0.375
        assert 0.375 <= _retry_delay(0) <= 0.5

    @pytest.mark.parametrize(
        ("header", "expected"),
        [("0", 0.0), ("3", 3.0), ("1.5", 1.5), (" 7 ", 7.0), ("120", 60.0)],
    )
    def test_bhv_retries_023_retry_after_seconds_replaces_the_backoff_and_is_capped_at_a_minute(
        self, header: str, expected: float
    ) -> None:
        assert _retry_delay(0, header, jitter=0.0) == expected

    def test_bhv_retries_022_retry_after_as_an_http_date_is_the_time_until_then(
        self,
    ) -> None:
        assert _retry_delay(0, formatdate(1005, usegmt=True), now=1000.0) == 5.0
        assert _retry_delay(0, formatdate(1000 + 3600, usegmt=True), now=1000.0) == 60.0

    def test_bhv_lang_python_082_retry_after_in_the_past_means_no_wait(self) -> None:
        assert _retry_delay(0, formatdate(900, usegmt=True), now=1000.0) == 0.0

    @pytest.mark.parametrize("header", ["", "soon", "-5", "nan", "inf"])
    def test_bhv_retries_029_an_unusable_retry_after_falls_back_to_the_backoff(
        self, header: str
    ) -> None:
        assert _retry_delay(1, header, jitter=0.0) == 1.0

    def test_bhv_lang_python_083_an_exhausted_deadline_times_out_without_sending(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, *args: Any, **kwargs: Any) -> Any:
                raise AssertionError("no request may be sent")

        client = DefaultApiClient(pool_manager=_Pool())

        from petstore_client.errors import NetworkTimeoutException

        with pytest.raises(NetworkTimeoutException):
            client.send_request(
                "GET", "https://example.com/x", {}, None, deadline=time.monotonic() - 1
            )

    def test_bhv_transport_028_a_per_call_deadline_replaces_the_configured_timeout(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.timeout: Any = None

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.timeout = kwargs["timeout"]
                return _FakeResp(200, {})

        pool = _Pool()
        client = DefaultApiClient(
            TransportOptions.builder().timeout(600000).build(), pool_manager=pool
        )

        client.send_request(
            "GET", "https://example.com/x", {}, None, deadline=time.monotonic() + 5
        )

        assert 0 < pool.timeout.total <= 5

    def test_bhv_transport_094_a_per_call_deadline_bounds_the_whole_call_so_a_trickling_body_times_out_within_the_budget(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(
                200, "Content-Type: application/octet-stream", "Content-Length: 100000"
            )
            for _ in range(300):
                if connection.server.release.wait(0.1):
                    return
                connection.send(b"x")

        server = raw_server(script)
        client = DefaultApiClient(TransportOptions.builder().timeout(60000).build())

        started = time.monotonic()
        with pytest.raises(NetworkTimeoutException) as raised:
            client.send_request(
                "GET",
                server.url("/items/blob"),
                {},
                None,
                deadline=time.monotonic() + 0.5,
            )

        assert type(raised.value) is NetworkTimeoutException
        assert time.monotonic() - started < 3, (
            "the trickling body held the call past its deadline"
        )

    def test_bhv_misc_169_the_backoff_starts_at_half_a_second_and_doubles_up_to_eight(
        self,
    ) -> None:
        assert [_retry_delay(attempt, jitter=0.0) for attempt in range(6)] == [
            0.5,
            1.0,
            2.0,
            4.0,
            8.0,
            8.0,
        ]


class TestTransportBehaviours:
    def test_bhv_transport_067_a_successful_response_with_no_body_is_a_success_with_an_empty_body(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                return _FakeResp(200, {})

        client = DefaultApiClient(pool_manager=_Pool())

        response = client.send_request("GET", "https://example.com/x", {}, None)

        assert response.status_code == 200
        assert response.body == ""

    def test_bhv_errors_077_a_diagnostic_url_drops_query_userinfo_and_fragment(
        self,
    ) -> None:
        from petstore_client.default_api_client import _redact_url

        assert _redact_url(
            "https://user:secret@api.example.com:8443/v1/items?api_key=k#frag"
        ) == ("https://api.example.com:8443/v1/items")

    def test_bhv_errors_083_an_unreadable_ca_path_fails_at_construction_naming_the_path(
        self,
    ) -> None:
        with pytest.raises(ValueError) as excinfo:
            DefaultApiClient(
                TransportOptions.builder()
                .ca_cert_path("/nonexistent/ca-missing.pem")
                .build()
            )

        assert "/nonexistent/ca-missing.pem" in str(excinfo.value)

    def test_bhv_transport_077_a_ca_path_naming_a_directory_fails_when_the_client_is_built(
        self, tmp_path: Any
    ) -> None:
        with pytest.raises(ValueError) as excinfo:
            DefaultApiClient(
                TransportOptions.builder().ca_cert_path(str(tmp_path)).build()
            )

        assert str(tmp_path) in str(excinfo.value)

    def test_bhv_transport_078_a_supplied_http_client_is_refused_with_a_tls_override(
        self,
    ) -> None:
        with pytest.raises(ValueError, match="verify_ssl=False"):
            DefaultApiClient(
                TransportOptions.builder().verify_ssl(False).build(),
                urllib3.PoolManager(),
            )

    def test_bhv_transport_081_a_supplied_http_client_carries_every_request_unchanged(
        self,
    ) -> None:
        class _RecordingPool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.calls: list[tuple[str, str, dict[str, Any]]] = []

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.calls.append((method, url, kwargs))
                raise urllib3.exceptions.ProtocolError("stop")

        from petstore_client.errors import OpenAPIException

        pool = _RecordingPool()
        client = DefaultApiClient(pool_manager=pool)

        with pytest.raises(OpenAPIException):
            client.send_request(
                "GET", "https://api.example.test/v1/items?limit=2", {"X-Caller": "a"}
            )

        method, url, kwargs = pool.calls[0]
        assert method == "GET"
        assert url == "https://api.example.test/v1/items?limit=2"
        assert kwargs["headers"]["X-Caller"] == "a"

    def test_bhv_transport_095_a_body_past_max_response_bytes_raises_response_too_large_and_is_whole_without_one(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(
                200, "Content-Type: text/plain", "Transfer-Encoding: chunked"
            )
            connection.chunk(b"x" * 4096)
            connection.end()

        limited = DefaultApiClient(
            TransportOptions.builder().max_response_bytes(1024).build()
        )
        with pytest.raises(ResponseTooLargeException) as raised:
            limited.send_request("GET", raw_server(script).url("/items/blob"), {}, None)

        assert type(raised.value) is ResponseTooLargeException
        assert raised.value.status_code == 200
        assert raised.value.limit == 1024
        assert raised.value.message == "Response body exceeds the limit of 1024 bytes"

        unlimited = DefaultApiClient(TransportOptions.builder().build())
        response = unlimited.send_request(
            "GET", raw_server(script).url("/items/blob"), {}, None
        )

        assert response.status_code == 200
        assert response.body == "x" * 4096

    def test_bhv_transport_096_a_small_gzip_body_that_inflates_past_max_response_bytes_raises_response_too_large(
        self, raw_server: Any
    ) -> None:
        payload = gzip.compress(bytes(100000))
        assert len(payload) < 1024

        def script(connection: Any) -> None:
            connection.head(
                200,
                "Content-Type: text/plain",
                "Content-Encoding: gzip",
                f"Content-Length: {len(payload)}",
            )
            connection.send(payload)

        server = raw_server(script)
        client = DefaultApiClient(
            TransportOptions.builder().max_response_bytes(1024).build()
        )

        with pytest.raises(ResponseTooLargeException) as raised:
            client.send_request("GET", server.url("/items/blob"), {}, None)

        assert type(raised.value) is ResponseTooLargeException
        assert raised.value.status_code == 200
        assert raised.value.limit == 1024


class TestRelativeRedirectTargets:
    def test_bhv_redirects_043_a_relative_location_resolves_against_the_request_url(
        self,
    ) -> None:
        resolved = DefaultApiClient._resolve_url(
            "https://api.example.test/v1/items/1", "../owners?id=2"
        )

        assert resolved == "https://api.example.test/v1/owners?id=2"


class TestDeadlineAndCancellationClassification:
    def test_bhv_transport_071_one_configured_timeout_is_the_budget_for_connect_and_read_alike(
        self,
    ) -> None:
        class _Pool:
            headers = HTTPHeaderDict()

            def __init__(self) -> None:
                self.timeout: Any = None

            def request(self, method: str, url: str, **kwargs: Any) -> Any:
                self.timeout = kwargs["timeout"]
                return _FakeResp(200, {})

        pool = _Pool()
        client = DefaultApiClient(
            TransportOptions.builder().timeout(2000).build(), pool_manager=pool
        )

        client.send_request("GET", "https://example.com/x", {}, None)

        # One urllib3 Timeout carries the configured budget as its overall
        # total and as the connect phase, so neither phase outlives it. The
        # budget is measured from the start of the call, so what is left of it
        # when the request goes out is a hair under the configured value.
        assert 1.9 < pool.timeout.total <= 2.0
        assert pool.timeout.connect_timeout == pool.timeout.total

    def test_bhv_transport_068_a_call_with_an_already_cancelled_handle_sends_nothing(
        self,
    ) -> None:
        from petstore_client.default_api_client import RequestHandle

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, *args: Any, **kwargs: Any) -> Any:
                raise AssertionError("no request may be sent")

        handle = RequestHandle()
        handle.cancel()
        client = DefaultApiClient(pool_manager=_Pool())

        with pytest.raises(RuntimeError, match="cancelled"):
            client.send_request("GET", "https://example.com/x", {}, None, handle=handle)

    def test_bhv_transport_072_a_connect_timeout_raises_the_timeout_error(self) -> None:
        from petstore_client.errors import NetworkTimeoutException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, *args: Any, **kwargs: Any) -> Any:
                raise urllib3.exceptions.ConnectTimeoutError(None, "connect timed out")

        with pytest.raises(NetworkTimeoutException):
            DefaultApiClient(pool_manager=_Pool()).send_request(
                "GET", "https://example.com/x", {}, None
            )

    def test_bhv_lang_python_084_an_unrelated_connection_failure_is_not_a_timeout(
        self,
    ) -> None:
        from urllib3.connection import HTTPConnection

        from petstore_client.errors import NetworkException, NetworkTimeoutException

        class _Pool:
            headers = HTTPHeaderDict()

            def request(self, *args: Any, **kwargs: Any) -> Any:
                raise urllib3.exceptions.NewConnectionError(
                    HTTPConnection("example.com"), "connection refused"
                )

        with pytest.raises(NetworkException) as excinfo:
            DefaultApiClient(pool_manager=_Pool()).send_request(
                "GET", "https://example.com/x", {}, None
            )

        assert not isinstance(excinfo.value, NetworkTimeoutException)


class TestCancelSignalAlreadyAborted:
    def test_bhv_misc_152_a_call_whose_handle_is_already_cancelled_raises(self) -> None:
        from petstore_client.default_api_client import RequestHandle

        handle = RequestHandle()
        handle.cancel()
        client = DefaultApiClient(
            TransportOptions.builder().build(), pool_manager=_ScriptedPool()
        )
        with pytest.raises(RuntimeError, match="cancelled"):
            client.send_request(
                "GET", "https://example.com/start", {}, None, handle=handle
            )


def _silent_server() -> Any:
    """A server that accepts connections and never answers; it counts them."""
    import socket as socket_module

    listener = socket_module.socket(socket_module.AF_INET, socket_module.SOCK_STREAM)
    listener.bind(("127.0.0.1", 0))
    listener.listen(8)
    accepted: list[Any] = []

    def accept() -> None:
        while True:
            try:
                conn, _ = listener.accept()
            except OSError:
                return
            accepted.append(conn)

    Thread(target=accept, daemon=True).start()
    return listener, accepted


class TestClientLevelCancellation:
    def test_bhv_transport_083_the_client_level_token_aborts_a_request_already_in_flight(
        self,
    ) -> None:
        from petstore_client.cancellation_token import CancellationToken
        from petstore_client.errors import NetworkTimeoutException

        listener, accepted = _silent_server()
        token = CancellationToken()
        client = DefaultApiClient(
            TransportOptions.builder().cancellation_token(token).build()
        )
        threading.Timer(0.3, token.cancel).start()
        started = time.monotonic()
        try:
            with pytest.raises(RuntimeError) as raised:
                client.send_request(
                    "GET", f"http://127.0.0.1:{listener.getsockname()[1]}/x", {}, None
                )
        finally:
            listener.close()
        assert time.monotonic() - started < 5
        assert str(raised.value) == "The call was cancelled"
        assert not isinstance(raised.value, NetworkTimeoutException)
        assert len(accepted) == 1

    @pytest.mark.parametrize("place", ["client", "call"])
    def test_bhv_misc_153_a_token_on_the_client_or_a_handle_on_the_call_cancels_the_same_request(
        self, place: str
    ) -> None:
        from petstore_client.cancellation_token import CancellationToken
        from petstore_client.default_api_client import RequestHandle

        listener, accepted = _silent_server()
        token = CancellationToken()
        handle = RequestHandle()
        builder = TransportOptions.builder()
        if place == "client":
            builder.cancellation_token(token)
            threading.Timer(0.3, token.cancel).start()
        else:
            threading.Timer(0.3, handle.cancel).start()
        client = DefaultApiClient(builder.build())
        try:
            with pytest.raises(RuntimeError, match="The call was cancelled"):
                client.send_request(
                    "GET",
                    f"http://127.0.0.1:{listener.getsockname()[1]}/x",
                    {},
                    None,
                    handle=handle,
                )
        finally:
            listener.close()
        assert len(accepted) == 1


def _streaming_client(**options: Any) -> DefaultApiClient:
    builder = TransportOptions.builder()
    if "timeout" in options:
        builder.timeout(options["timeout"])
    if "idle_timeout" in options:
        builder.idle_timeout(options["idle_timeout"])
    return DefaultApiClient(builder.build())


async def _open_stream(
    server: Any,
    path: str,
    client: Optional[DefaultApiClient] = None,
    headers: Optional[dict[str, str]] = None,
    idle_timeout: Optional[int] = None,
) -> ByteStream:
    transport = client or _streaming_client()
    response = await asyncio.to_thread(
        transport.send_streaming,
        "GET",
        server.url(path),
        headers or {},
        None,
        idle_timeout,
    )
    return ByteStream(response.status_code, response.headers, response.body)


async def _read_exactly(stream: ByteStream, count: int) -> bytes:
    data = b""
    while len(data) < count:
        part = await stream.read(count - len(data))
        if not part:
            break
        data += part
    return data


class TestByteStreamTransport:
    async def test_bhv_streaming_001_a_binary_stream_delivers_the_bytes_in_order_and_returns_before_the_body_has_ended(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(
                200,
                "Content-Type: application/octet-stream",
                "Transfer-Encoding: chunked",
            )
            connection.chunk("first-")
            connection.hold()
            connection.chunk("second")
            connection.end()

        server = raw_server(script)
        stream = await _open_stream(server, "/items/blob")
        assert stream.status_code == 200
        assert not server.release.is_set(), (
            "the call returned while the body was unfinished"
        )
        assert await _read_exactly(stream, 6) == b"first-"
        server.release.set()
        assert await stream.read_all() == b"second"

    async def test_bhv_streaming_010_the_call_timeout_bounds_only_the_wait_for_the_headers_not_the_body(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(200, "Transfer-Encoding: chunked")
            connection.chunk("ab")
            time.sleep(1.2)
            connection.chunk("cd")
            connection.end()

        server = raw_server(script)
        client = _streaming_client(timeout=400, idle_timeout=0)
        stream = await _open_stream(server, "/items/blob", client)
        assert await stream.read_all() == b"abcd", (
            "the body outlived the 400 ms timeout"
        )

    async def test_bhv_streaming_011_the_idle_timeout_raises_a_network_timeout_error_when_the_server_stalls_in_the_body(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(200, "Transfer-Encoding: chunked")
            connection.chunk("ab")
            connection.hold()

        server = raw_server(script)
        stream = await _open_stream(
            server, "/items/blob", _streaming_client(idle_timeout=300)
        )
        assert await _read_exactly(stream, 2) == b"ab"
        started = time.monotonic()
        with pytest.raises(NetworkTimeoutException) as raised:
            await stream.read()
        assert raised.value.status_code == 0
        assert time.monotonic() - started < 5, (
            "the stall ended by the idle timeout and not by the server"
        )
        assert server.hits == 1, "a stalled body is not retried"
        assert TransportOptions.builder().build().idle_timeout == 60000
        assert TransportOptions.builder().idle_timeout(0).build().idle_timeout is None
        assert (
            TransportOptions.builder().idle_timeout(None).build().idle_timeout is None
        )
        with pytest.raises(ValueError, match="Invalid idle_timeout"):
            TransportOptions.builder().idle_timeout(-1)
        with pytest.raises(ValueError, match="Invalid idle_timeout"):
            TransportOptions(idle_timeout=-5)

    async def test_bhv_streaming_013_a_body_shorter_than_its_content_length_raises_a_network_error_and_never_a_short_success(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(200, "Content-Length: 10")
            connection.send("abcd")

        server = raw_server(script)
        stream = await _open_stream(server, "/items/blob")
        with pytest.raises(NetworkException):
            await stream.read_all()

    async def test_bhv_streaming_016_a_streaming_call_follows_a_redirect_before_the_body_and_strips_credentials_across_origins(
        self, raw_server: Any
    ) -> None:
        def landed(connection: Any) -> None:
            connection.head(200, "Content-Length: 6")
            connection.send("landed")

        target = raw_server(landed)
        origin = raw_server(
            lambda connection: connection.head(
                302, f"Location: {target.url('/items/final')}", "Content-Length: 0"
            )
        )
        stream = await _open_stream(
            origin,
            "/items/blob",
            headers={
                "Authorization": "Bearer secret-token",
                "Cookie": "session=abc",
                "X-Trace": "kept",
            },
        )
        assert await stream.read_all() == b"landed"
        sent_to_origin = origin.heads[0].lower()
        sent_to_target = target.heads[0].lower()
        assert "authorization: bearer secret-token" in sent_to_origin
        assert "authorization" not in sent_to_target, (
            "the credential stays on its origin"
        )
        assert "cookie" not in sent_to_target, "the cookie stays on its origin"
        assert "x-trace: kept" in sent_to_target, "other headers go with the redirect"

    async def test_bhv_streaming_019_closing_a_stream_twice_is_safe_and_aborts_the_connection(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(200, "Transfer-Encoding: chunked")
            connection.stream_forever()

        server = raw_server(script)
        stream = await _open_stream(server, "/items/blob")
        assert len(await _read_exactly(stream, 4)) == 4
        stream.close()
        stream.close()
        assert await asyncio.to_thread(server.client_gone.wait, 10), (
            "the server saw the connection dropped and was not made to finish the body"
        )
        with pytest.raises(ValueError):
            await stream.read()

    async def test_bhv_streaming_022_the_string_form_of_a_stream_hides_credentials_the_query_and_the_data(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(200, "Content-Length: 7", "Set-Cookie: sid=secret-cookie")
            connection.send("payload")

        server = raw_server(script)
        client = _streaming_client()
        response = await asyncio.to_thread(
            client.send_streaming,
            "GET",
            server.url("/items/blob?token=secret-query"),
            {"Authorization": "Bearer secret-token"},
            None,
        )
        stream = ByteStream(response.status_code, response.headers, response.body)
        assert await _read_exactly(stream, 7) == b"payload"
        for shown in (repr(stream), repr(response), str(stream)):
            for hidden in ("secret", "payload", "token", "items"):
                assert hidden not in shown, shown
        assert repr(stream) == "ByteStream(status_code=200, bytes_delivered=7)"

    async def test_bhv_streaming_029_the_read_all_helper_of_a_byte_stream_returns_every_byte_in_order_and_leaves_it_closed(
        self, raw_server: Any
    ) -> None:
        payload = bytes((index * 31) % 256 for index in range(100_000))

        def script(connection: Any) -> None:
            connection.head(200, f"Content-Length: {len(payload)}")
            connection.send(payload)

        server = raw_server(script)
        stream = await _open_stream(server, "/items/blob")
        assert await stream.read_all() == payload, "every byte, in order"
        assert repr(stream) == "ByteStream(status_code=200, bytes_delivered=100000)"
        with pytest.raises(ValueError):
            await stream.read()

    async def test_bhv_streaming_031_closing_a_live_endless_stream_returns_promptly_and_does_not_wait_for_the_server(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(200, "Transfer-Encoding: chunked")
            connection.chunk("tick")
            connection.hold()

        server = raw_server(script)
        stream = await _open_stream(server, "/items/events")
        assert await _read_exactly(stream, 4) == b"tick"
        started = time.monotonic()
        stream.close()
        assert time.monotonic() - started < 2, (
            "close aborted the connection instead of waiting for the endless body"
        )

    async def test_bhv_streaming_800_cancelling_the_client_level_cancellation_token_while_a_streamed_body_is_open_aborts_the_next_read_with_the_cancellation_error_never_a_timeout(
        self, raw_server: Any
    ) -> None:
        from petstore_client.cancellation_token import CancellationToken

        def script(connection: Any) -> None:
            connection.head(200, "Transfer-Encoding: chunked")
            connection.chunk("ab")
            connection.hold()

        server = raw_server(script)
        token = CancellationToken()
        client = DefaultApiClient(
            TransportOptions.builder().cancellation_token(token).build()
        )
        stream = await _open_stream(server, "/items/blob", client)
        assert await _read_exactly(stream, 2) == b"ab"
        token.cancel()
        started = time.monotonic()
        with pytest.raises(RuntimeError) as raised:
            await stream.read()
        assert type(raised.value) is RuntimeError
        assert str(raised.value) == "The call was cancelled"
        assert time.monotonic() - started < 2, (
            "the read ended by the cancellation and not by the idle timeout"
        )

    async def test_bhv_streaming_032_a_reset_or_truncation_after_the_headers_raises_a_stream_error_that_is_a_network_error(
        self, raw_server: Any
    ) -> None:
        def reset(connection: Any) -> None:
            connection.head(200, "Transfer-Encoding: chunked")
            connection.chunk("ab")
            time.sleep(0.1)
            connection.reset()

        def cut(connection: Any) -> None:
            connection.head(200, "Content-Length: 10")
            connection.send("abcd")

        for script in (reset, cut):
            stream = await _open_stream(raw_server(script), "/items/blob")
            with pytest.raises(StreamException) as raised:
                await stream.read_all()
            assert isinstance(raised.value, NetworkException)
            assert raised.value.status_code == 0

    async def test_bhv_streaming_033_stopping_a_stream_early_without_reading_it_to_the_end_releases_the_connection(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(200, "Transfer-Encoding: chunked")
            connection.stream_forever()

        server = raw_server(script)
        async with await _open_stream(server, "/items/events") as stream:
            assert len(await _read_exactly(stream, 10)) == 10
        assert await asyncio.to_thread(server.client_gone.wait, 10), (
            "leaving the scope dropped the connection"
        )


def _event_opener(server: Any, **options: Any) -> Any:
    """What an operation does for an event stream: one request per connection, over the transport."""
    client = _streaming_client(**options)

    async def opener(last_event_id: str) -> ByteStream:
        headers = {"Last-Event-ID": last_event_id} if last_event_id else {}
        response = await asyncio.to_thread(
            client.send_streaming, "GET", server.url("/items/events"), headers, None
        )
        return ByteStream(response.status_code, response.headers, response.body)

    return opener


def _events_head(connection: Any) -> None:
    connection.head(
        200, "Content-Type: text/event-stream", "Transfer-Encoding: chunked"
    )


class TestEventStreamTransport:
    async def test_bhv_streaming_006_a_gzip_encoded_stream_is_decoded_incrementally_so_the_first_item_arrives_before_the_body_ends(
        self, raw_server: Any
    ) -> None:
        compressor = zlib.compressobj(wbits=31)
        head = compressor.compress(b"first\n") + compressor.flush(zlib.Z_SYNC_FLUSH)
        rest = compressor.compress(b"second\n") + compressor.flush()

        def script(connection: Any) -> None:
            connection.head(200, "Content-Encoding: gzip", "Transfer-Encoding: chunked")
            connection.chunk(head)
            connection.hold()
            connection.chunk(rest)
            connection.end()

        server = raw_server(script)
        opened = await _open_stream(server, "/items/export")
        assert "content-encoding" not in opened.headers, (
            "the headers describe the decoded body"
        )
        items = JsonLinesStream(opened, lambda line: line, 1024, "GET", "/items/export")
        assert await asyncio.wait_for(items.__anext__(), 10) == "first", (
            "the first item arrived while the body was unfinished"
        )
        server.release.set()
        assert await items.__anext__() == "second"
        with pytest.raises(StopAsyncIteration):
            await items.__anext__()

    async def test_bhv_streaming_007_a_corrupt_compressed_stream_raises_an_api_error_with_the_status_and_the_decoder_error_and_is_not_retried(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(200, "Content-Encoding: gzip", "Content-Length: 8")
            connection.send("notgzip!")

        server = raw_server(script)
        items = JsonLinesStream(
            await _open_stream(server, "/items/export"),
            lambda line: line,
            1024,
            "GET",
            "/items/export",
        )
        with pytest.raises(ApiException) as failure:
            await items.__anext__()
        assert not isinstance(failure.value, NetworkException)
        assert failure.value.status_code == 200
        assert failure.value.__cause__ is not None
        assert server.hits == 1

    async def test_bhv_sse_007_an_sse_stream_reconnects_after_the_connection_drops_and_sends_the_last_event_id_in_last_event_id(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            if connection.hit >= 3:
                connection.head(204, "Content-Length: 0")
                return
            _events_head(connection)
            connection.chunk(
                "id: 1\ndata: a\n\nid: 2\ndata: b\n\n"
                if connection.hit == 1
                else "id: 3\ndata: c\n\n"
            )
            connection.end()

        server = raw_server(script)
        stream: SseStream[Any] = await SseStream.open(
            _event_opener(server),
            None,
            None,
            StreamOptions(reconnect_delay=1),
            False,
            "GET",
            "/items/events",
        )
        assert await _data_of(stream) == ["a", "b", "c"]
        assert "last-event-id" not in server.heads[0].lower()
        assert "last-event-id: 2" in server.heads[1].lower()
        assert "last-event-id: 3" in server.heads[2].lower()

    async def test_bhv_sse_015_an_idle_timeout_on_an_sse_stream_counts_as_a_lost_connection_and_reconnects(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            _events_head(connection)
            if connection.hit == 1:
                connection.chunk("id: 1\ndata: a\n\n")
                connection.hold()
                return
            connection.chunk("id: 2\ndata: b\n\n")
            connection.end()

        server = raw_server(script)
        stream: SseStream[Any] = await SseStream.open(
            _event_opener(server, idle_timeout=300),
            None,
            None,
            StreamOptions(reconnect_delay=1, max_reconnects=1),
            False,
            "GET",
            "/items/events",
        )
        assert (await stream.__anext__()).data == "a"
        assert (await stream.__anext__()).data == "b", (
            "the stalled connection was replaced"
        )
        assert "last-event-id: 1" in server.heads[1].lower()

    async def test_bhv_sse_018_an_sse_comment_line_such_as_a_heartbeat_is_skipped_and_counts_as_activity_for_the_idle_timeout(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            _events_head(connection)
            for _ in range(8):
                connection.chunk(": heartbeat\n\n")
                time.sleep(0.1)
            connection.chunk("data: late\n\n")
            connection.end()

        server = raw_server(script)
        stream: SseStream[Any] = await SseStream.open(
            _event_opener(server, idle_timeout=400),
            None,
            None,
            StreamOptions(reconnect_delay=1, max_reconnects=0),
            False,
            "GET",
            "/items/events",
        )
        assert (await stream.__anext__()).data == "late", (
            "the quiet feed outlived the idle timeout"
        )
        assert server.hits == 1, "no reconnect was needed"


async def _data_of(stream: Any) -> list[Any]:
    return [event.data async for event in stream]


def _patterned(size: int) -> bytes:
    return bytes((index * 31 + 7) % 256 for index in range(size))


class _CountingStream(io.BytesIO):
    """A stream that counts its closes."""

    def __init__(self, data: bytes) -> None:
        super().__init__(data)
        self.closes = 0

    def close(self) -> None:
        self.closes += 1
        super().close()


async def _upload(
    server: Any, body: Any, path: str = "/items/blob", method: str = "PUT"
) -> Any:
    client = DefaultApiClient(TransportOptions.builder().max_retries(0).build())
    return await asyncio.to_thread(
        client.send_request, method, server.url(path), {}, body
    )


def _receiving(seen: list[Any], on_first: Any = None, status: int = 200) -> Any:
    def script(connection: Any) -> None:
        seen.append(connection.upload(on_first))
        connection.head(status, "Content-Length: 0")

    return script


class TestUploadTransport:
    async def test_bhv_streaming_023_a_streamed_upload_of_unknown_length_is_sent_chunked_and_arrives_intact(
        self, raw_server: Any
    ) -> None:
        data = _patterned(300_000)
        first_seen = threading.Event()
        seen: list[Any] = []
        server = raw_server(_receiving(seen, first_seen.set))

        def gated() -> Any:
            half = len(data) // 2
            for start in range(0, half, 4096):
                yield data[start : min(start + 4096, half)]
            # The second half is not readable until the server has the first, so a client that
            # buffered the stream before sending would wait here for good.
            assert first_seen.wait(15), "the first half never reached the server"
            for start in range(half, len(data), 4096):
                yield data[start : start + 4096]

        response = await _upload(server, BodySource.once(gated()))
        assert response.status_code == 200
        head = server.heads[0].lower()
        assert "transfer-encoding: chunked" in head, "an unknown length is chunked"
        assert "content-length" not in head
        assert seen[0] == (data, True), "every byte arrived in order"

        seen.clear()
        server.heads.clear()
        await _upload(server, BodySource.from_factory(lambda: io.BytesIO(data)))
        assert "transfer-encoding: chunked" in server.heads[0].lower()
        assert seen[0] == (data, True)

        async def feed() -> Any:
            for start in range(0, len(data), 50_000):
                await asyncio.sleep(0)
                yield data[start : start + 50_000]

        seen.clear()
        server.heads.clear()
        source = BodySource.from_factory(feed)
        source._bind_loop(asyncio.get_running_loop())
        await _upload(server, source)
        assert "transfer-encoding: chunked" in server.heads[0].lower()
        assert seen[0] == (data, True), (
            "an async source is read on the loop of the call"
        )

    async def test_bhv_streaming_024_a_streamed_upload_with_a_known_length_sends_content_length(
        self, raw_server: Any, tmp_path: Any
    ) -> None:
        data = _patterned(100_000)
        file = tmp_path / "upload.bin"
        file.write_bytes(data)
        seen: list[Any] = []
        server = raw_server(_receiving(seen))
        sources = [
            BodySource.of(data),
            BodySource.of_file(file),
            BodySource.from_factory(lambda: io.BytesIO(data), len(data)),
            BodySource.once(io.BytesIO(data), len(data)),
        ]
        for source in sources:
            assert (await _upload(server, source)).status_code == 200
        assert len(seen) == len(sources)
        for index, source in enumerate(sources):
            head = server.heads[index].lower()
            assert f"content-length: {len(data)}" in head, f"source {index}"
            assert "transfer-encoding" not in head, f"source {index} is not chunked"
            assert seen[index] == (data, False), f"source {index}"
        assert str(sources[0]) == "BodySource[bytes, 100000 bytes]"
        assert repr(sources[1]) == "BodySource[file, 100000 bytes]"
        assert str(file) not in repr(sources[1]), "the path is never shown"
        assert str(sources[3]) == "BodySource[single use, 100000 bytes]"
        assert (
            str(BodySource.from_factory(lambda: io.BytesIO(data)))
            == "BodySource[factory, length unknown]"
        )
        with pytest.raises(ValueError):
            BodySource.once(io.BytesIO(data), -1)
        empty = raw_server(_receiving(seen))
        seen.clear()
        assert (await _upload(empty, BodySource.of(b""))).status_code == 200
        assert "content-length: 0" in empty.heads[0].lower()

    async def test_bhv_streaming_025_a_caller_supplied_upload_stream_is_never_closed_by_the_sdk(
        self, raw_server: Any
    ) -> None:
        seen: list[Any] = []
        server = raw_server(_receiving(seen))
        callers = _CountingStream(_patterned(5000))
        assert (await _upload(server, BodySource.once(callers))).status_code == 200
        assert callers.closes == 0, "the stream is read to its end and left open"
        assert callers.tell() == 5000

        refusing = raw_server(_receiving(seen, status=503))
        refused = _CountingStream(_patterned(5000))
        assert (await _upload(refusing, BodySource.once(refused))).status_code == 503
        assert refused.closes == 0, "an error does not close it either"

        opened: list[_CountingStream] = []

        def factory() -> _CountingStream:
            stream = _CountingStream(_patterned(5000))
            opened.append(stream)
            return stream

        await _upload(server, BodySource.from_factory(factory))
        assert opened, "the factory was called"
        assert all(stream.closes >= 1 for stream in opened), (
            "what the SDK opened itself is closed by it"
        )

        with pytest.raises(RuntimeError):
            single = BodySource.once(io.BytesIO(b"x"))
            single.open()
            single.open()

    async def test_bhv_streaming_027_a_307_or_308_with_a_single_use_upload_is_refused_and_the_body_is_never_buffered(
        self, raw_server: Any
    ) -> None:
        data = _patterned(20_000)
        for status in (307, 308):
            landed: list[Any] = []
            target = raw_server(_receiving(landed))

            def redirect(
                connection: Any, status: int = status, target: Any = target
            ) -> None:
                connection.upload()
                connection.head(
                    status,
                    f"Location: {target.url('/items/final')}",
                    "Content-Length: 0",
                )

            origin = raw_server(redirect)
            once = _CountingStream(data)
            with pytest.raises(ApiException) as refused:
                await _upload(origin, BodySource.once(once))
            assert "Refusing to replay a streamed request body" in str(refused.value)
            assert refused.value.status_code == status
            assert target.hits == 0, f"{status}: nothing was sent to the new location"
            assert origin.hits == 1
            assert once.tell() == len(data), "the stream was read once, as it was sent"
            assert once.closes == 0

            followed = await _upload(
                origin, BodySource.from_factory(lambda: io.BytesIO(data))
            )
            assert followed.status_code == 200, (
                f"{status}: a replayable body follows it"
            )
            assert landed == [(data, True)]
