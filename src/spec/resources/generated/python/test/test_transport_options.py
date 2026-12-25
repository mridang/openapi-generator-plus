import dataclasses
import os
import sys

import pytest
from types import MappingProxyType
from typing import Any

if sys.version_info >= (3, 11):
    import tomllib
else:
    import tomli as tomllib

from petstore_client import __version__
from petstore_client.errors import OpenAPIException
from petstore_client.transport_options import TransportOptions


class TestTransportOptions:
    @pytest.mark.bhv("options043")
    def test_the_verify_ssl_option_defaults_to_true(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.verify_ssl is True

    @pytest.mark.bhv("options018")
    def test_the_ca_certificate_path_is_unset_by_default(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.ca_cert_path is None

    @pytest.mark.bhv("options032")
    def test_the_proxy_is_unset_by_default(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.proxy is None

    @pytest.mark.bhv("options038")
    def test_the_timeout_defaults_to_60_seconds(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.timeout == 60000

    @pytest.mark.bhv("options020")
    def test_the_follow_redirects_option_defaults_to_true(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.follow_redirects is True

    @pytest.mark.bhv("options025")
    def test_max_redirects_defaults_to_null(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.max_redirects is None

    @pytest.mark.bhv("options041")
    def test_user_agent_defaults_to_non_empty_string(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.user_agent is not None
        assert len(opts.user_agent) > 0

    @pytest.mark.bhv("options042")
    def test_user_agent_defaults_to_the_published_artifact_name_version_and_language(
        self,
    ) -> None:
        with open(os.path.join(os.getcwd(), "pyproject.toml"), "rb") as handle:
            project = tomllib.load(handle)["project"]
        opts = TransportOptions.builder().build()
        assert opts.user_agent == f"{project['name']}/{project['version']} (python)"

    @pytest.mark.bhv("options940")
    def test_the_version_constant_is_the_version_the_default_user_agent_names(
        self,
    ) -> None:
        assert __version__ == "2.4.1"
        expected = f"petstore-client/{__version__} (python)"
        assert TransportOptions.builder().build().user_agent == expected
        assert TransportOptions().user_agent == expected

    @pytest.mark.bhv("options019")
    def test_default_headers_defaults_to_empty_map(self) -> None:
        opts = TransportOptions.builder().build()
        assert len(opts.default_headers) == 0

    @pytest.mark.bhv("options022")
    def test_inject_request_id_defaults_to_false(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.inject_request_id is False

    @pytest.mark.bhv("options026")
    def test_the_retry_limit_defaults_to_2(self) -> None:
        assert TransportOptions.builder().build().max_retries == 2
        assert TransportOptions().max_retries == 2

    @pytest.mark.bhv("options027")
    def test_max_retries_is_set_by_the_builder_and_by_the_constructor_0_disabling_retries(
        self,
    ) -> None:
        assert TransportOptions.builder().max_retries(5).build().max_retries == 5
        assert TransportOptions.builder().max_retries(0).build().max_retries == 0

    @pytest.mark.parametrize("value", [-1, True])
    @pytest.mark.bhv("options007")
    def test_a_negative_max_retries_is_rejected(self, value: int) -> None:
        message = f"Invalid maxRetries: must be a non-negative integer (got {value})"
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().max_retries(value)
        assert str(exc_info.value) == message
        with pytest.raises(ValueError) as direct:
            TransportOptions(max_retries=value)
        assert str(direct.value) == message

    @pytest.mark.bhv("config010")
    def test_builder_sets_all_fields(self) -> None:
        opts = (
            TransportOptions.builder()
            .verify_ssl(False)
            .ca_cert_path("/path/to/ca.pem")
            .proxy("http://proxy:8080")
            .timeout(5000)
            .follow_redirects(False)
            .max_redirects(3)
            .user_agent("TestAgent/1.0")
            .default_header("X-Custom", "value")
            .inject_request_id(True)
            .build()
        )

        assert opts.verify_ssl is False
        assert opts.ca_cert_path == "/path/to/ca.pem"
        assert opts.proxy == "http://proxy:8080"
        assert opts.timeout == 5000
        assert opts.follow_redirects is False
        assert opts.max_redirects == 3
        assert opts.user_agent == "TestAgent/1.0"
        assert opts.default_headers["X-Custom"] == "value"
        assert opts.inject_request_id is True

    @pytest.mark.bhv("options021")
    def test_the_follow_redirects_option_defaults_to_true_with_a_null_max_redirects(
        self,
    ) -> None:
        opts = TransportOptions.builder().follow_redirects(True).build()

        assert opts.follow_redirects is True
        assert opts.max_redirects is None

    @pytest.mark.parametrize("value", [-1, 0, 0.5, float("nan"), float("inf"), "30"])
    @pytest.mark.bhv("options033")
    def test_rejects_a_non_positive_timeout_with_the_canonical_message(
        self, value: Any
    ) -> None:
        message = (
            f"Invalid timeout: must be a positive number of milliseconds (got {value})"
        )
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().timeout(value)
        assert str(exc_info.value) == message
        with pytest.raises(ValueError) as direct:
            TransportOptions(timeout=value)
        assert str(direct.value) == message

    @pytest.mark.bhv("misc134")
    def test_a_zero_timeout_is_refused_when_the_configuration_is_built_with_an_argument_error(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().timeout(0)
        assert type(exc_info.value) is ValueError
        assert not isinstance(exc_info.value, OpenAPIException)

    @pytest.mark.bhv("options071")
    def test_a_negative_idle_timeout_is_refused_on_the_options_and_for_one_stream_call(
        self,
    ) -> None:
        from petstore_client.stream_options import StreamOptions

        for refused in (
            lambda: TransportOptions.builder().idle_timeout(-1),
            lambda: TransportOptions(idle_timeout=-1),
            lambda: StreamOptions(idle_timeout=-1),
        ):
            with pytest.raises(ValueError) as raised:
                refused()
            assert str(raised.value) == (
                "Invalid idleTimeout: must be a non-negative number of milliseconds (got -1)"
            )

    @pytest.mark.bhv("options045")
    def test_a_negative_max_redirects_is_rejected_at_configuration(self) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().max_redirects(-1)
        assert str(exc_info.value) == (
            "Invalid maxRedirects: must be a non-negative integer (got -1)"
        )
        with pytest.raises(ValueError):
            TransportOptions(max_redirects=-1)
        assert TransportOptions.builder().max_redirects(0).build().max_redirects == 0

    @pytest.mark.bhv("options047")
    def test_a_negative_timeout_is_rejected_at_configuration(self) -> None:
        with pytest.raises(ValueError):
            TransportOptions.builder().timeout(-1)
        with pytest.raises(ValueError):
            TransportOptions(timeout=-1)

    @pytest.mark.bhv("options068")
    def test_a_socks_proxy_scheme_fails_at_construction_with_the_documented_error_message(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy("socks5://proxy.example.com:1080").build()
        assert str(exc_info.value) == (
            "Invalid proxy URL (must use http or https scheme): socks5://proxy.example.com:1080"
        )

    @pytest.mark.bhv("misc026")
    def test_configuration_mistakes_and_wrong_call_order_produce_errors_that_are_not_api_errors(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        with pytest.raises(ValueError) as exc_info:
            TransportOptions(timeout=-1)
        assert not isinstance(exc_info.value, ApiException)

    @pytest.mark.bhv("options051")
    def test_a_proxy_url_with_a_scheme_other_than_http_or_https_is_rejected(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy("socks5://proxy.example.com:1080").build()
        assert str(exc_info.value) == (
            "Invalid proxy URL (must use http or https scheme): socks5://proxy.example.com:1080"
        )

    @pytest.mark.bhv("options024")
    def test_an_invalid_proxy_url_is_refused(self) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy("not-a-url").build()
        assert type(exc_info.value) is ValueError
        assert not isinstance(exc_info.value, OpenAPIException)

    @pytest.mark.bhv("options046")
    def test_constructing_transport_options_directly_with_a_non_http_proxy_scheme_is_rejected(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions(proxy="ftp://proxy.example.com:21")
        assert str(exc_info.value) == (
            "Invalid proxy URL (must use http or https scheme): ftp://proxy.example.com:21"
        )

    @pytest.mark.bhv("options011")
    def test_a_proxy_url_with_no_host_is_rejected(self) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions(proxy="http://")
        assert str(exc_info.value) == "Invalid proxy URL (missing host): http://"

    @pytest.mark.bhv("options013")
    def test_an_invalid_proxy_url_is_rejected_at_build_not_in_the_setter(self) -> None:
        builder = TransportOptions.builder().proxy("socks5://proxy.example.com:1080")
        with pytest.raises(ValueError):
            builder.build()
        valid = TransportOptions(proxy="http://proxy.example.com:3128")
        with pytest.raises(ValueError):
            dataclasses.replace(valid, proxy="socks5://proxy.example.com:1080")

    @pytest.mark.bhv("options067")
    def test_transport_options_built_with_a_valid_proxy_url_keep_it_and_with_no_proxy_it_is_unset(
        self,
    ) -> None:
        assert TransportOptions(proxy="https://proxy.example.com:3128").proxy == (
            "https://proxy.example.com:3128"
        )
        assert TransportOptions().proxy is None

    @pytest.mark.bhv("misc056")
    def test_clearing_the_proxy_with_no_value_removes_a_proxy_set_earlier_and_an_empty_string_is_refused(
        self,
    ) -> None:
        opts = (
            TransportOptions.builder()
            .proxy("http://proxy.example.com:3128")
            .proxy(None)
            .build()
        )
        assert opts.proxy is None
        with pytest.raises(ValueError):
            TransportOptions.builder().proxy("http://proxy.example.com:3128").proxy(
                ""
            ).build()

    @pytest.mark.bhv("options030")
    def test_null_proxy_url_is_accepted(self) -> None:
        opts = TransportOptions.builder().proxy(None).build()
        assert opts.proxy is None

    @pytest.mark.bhv("options052")
    def test_a_proxy_url_carrying_credentials_is_accepted(self) -> None:
        proxy = "http://proxy-user:" + "not-a-real-secret" + "@proxy.example.com:3128"

        assert TransportOptions(proxy=proxy).proxy == proxy
        assert TransportOptions.builder().proxy(proxy).build().proxy == proxy

    @pytest.mark.bhv("options015")
    def test_builder_methods_return_same_instance(self) -> None:
        builder = TransportOptions.builder()

        assert builder.verify_ssl(True) is builder
        assert builder.ca_cert_path(None) is builder
        assert builder.proxy(None) is builder
        assert builder.timeout(None) is builder
        assert builder.follow_redirects(True) is builder
        assert builder.max_redirects(None) is builder
        assert builder.user_agent(None) is builder
        assert builder.default_header("X-Key", "val") is builder
        assert builder.default_headers({}) is builder
        assert builder.inject_request_id(False) is builder

    @pytest.mark.bhv("options012")
    def test_accumulates_headers_from_default_header_calls(self) -> None:
        opts = (
            TransportOptions.builder()
            .default_header("X-First", "one")
            .default_header("X-Second", "two")
            .build()
        )

        assert len(opts.default_headers) == 2
        assert opts.default_headers["X-First"] == "one"
        assert opts.default_headers["X-Second"] == "two"

    @pytest.mark.bhv("options028")
    def test_merges_headers_from_default_headers_call(self) -> None:
        opts = (
            TransportOptions.builder()
            .default_header("X-First", "one")
            .default_headers({"X-Second": "two", "X-Third": "three"})
            .build()
        )

        assert len(opts.default_headers) == 3
        assert opts.default_headers["X-First"] == "one"
        assert opts.default_headers["X-Second"] == "two"
        assert opts.default_headers["X-Third"] == "three"

    @pytest.mark.bhv("options029")
    def test_modifying_source_map_does_not_affect_built_options(self) -> None:
        headers = {"X-Original": "original"}

        opts = TransportOptions.builder().default_headers(headers).build()

        headers["X-Added"] = "added"

        assert len(opts.default_headers) == 1
        assert opts.default_headers["X-Original"] == "original"
        assert "X-Added" not in opts.default_headers
        assert isinstance(opts.default_headers, MappingProxyType)

    @pytest.mark.bhv("config006")
    def test_builder_produces_independent_instances(self) -> None:
        builder = TransportOptions.builder().verify_ssl(False)
        first = builder.build()
        second = builder.build()

        assert first.verify_ssl == second.verify_ssl
        assert first is not second

    # TimeoutConfigTests

    @pytest.mark.bhv("options039")
    def test_the_timeout_defaults_to_60000_ms_which_is_60_seconds(self) -> None:
        # Default TransportOptions has a 60s end-to-end timeout.
        opts = TransportOptions.builder().build()
        assert opts.timeout == 60000

    @pytest.mark.bhv("options037")
    def test_timeout_can_be_explicitly_disabled(self) -> None:
        opts = TransportOptions.builder().timeout(None).build()
        assert opts.timeout is None

    @pytest.mark.bhv("options036")
    def test_setting_timeout_to_5000_is_accessible(self) -> None:
        opts = TransportOptions.builder().timeout(5000).build()
        assert opts.timeout == 5000

    @pytest.mark.bhv("options040")
    def test_timeout_field_is_named_exactly_timeout(self) -> None:
        # Verify via the attribute that the field is named 'timeout'
        # (not e.g. 'connection_timeout' or 'open_timeout').
        opts = TransportOptions.builder().timeout(1000).build()
        assert opts.timeout is not None
        assert opts.timeout == 1000

    # ProxyConfigTests

    @pytest.mark.bhv("options035")
    def test_setting_proxy_url_is_preserved_on_read_back(self) -> None:
        opts = TransportOptions.builder().proxy("http://proxy.example.com:8080").build()
        assert opts.proxy == "http://proxy.example.com:8080"

    @pytest.mark.bhv("options034")
    def test_setting_proxy_is_supported_on_all_platforms(self) -> None:
        # Proxy configuration must not raise on any platform.
        opts = TransportOptions.builder().proxy("http://proxy.example.com:8080").build()
        assert opts.proxy == "http://proxy.example.com:8080"


class TestProxyUrlValidation:
    @pytest.mark.parametrize(
        ("proxy", "shown"),
        [
            ("http://[::1:3128", "http://[::1:3128"),
            ("http://user@[::1:3128", "http://***@[::1:3128"),
        ],
    )
    @pytest.mark.bhv("options010")
    def test_a_proxy_url_with_an_unterminated_i_pv6_literal_is_rejected(
        self, proxy: str, shown: str
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy(proxy).build()

        assert type(exc_info.value) is ValueError
        assert str(exc_info.value) == f"Invalid proxy URL: {shown}"

    @pytest.mark.parametrize(
        "proxy",
        [
            "http://user:pw@proxy:3128",
            "http://user@proxy",
            "http://[::1]:3128",
            "http://proxy:3128/path?q=1",
        ],
    )
    @pytest.mark.bhv("options009")
    def test_a_proxy_url_with_an_ipv6_literal_host_is_accepted_and_kept_verbatim(
        self, proxy: str
    ) -> None:
        assert TransportOptions.builder().proxy(proxy).build().proxy == proxy

    @pytest.mark.parametrize(
        ("proxy", "message"),
        [
            ("", "Invalid proxy URL (must use http or https scheme): "),
            (
                "ftp://proxy.example.com:21",
                "Invalid proxy URL (must use http or https scheme): ftp://proxy.example.com:21",
            ),
            (
                "socks5://proxy.example.com:1080",
                "Invalid proxy URL (must use http or https scheme): socks5://proxy.example.com:1080",
            ),
            (
                "not a valid url ^%$",
                "Invalid proxy URL (must use http or https scheme): not a valid url ^%$",
            ),
            ("http://", "Invalid proxy URL (missing host): http://"),
            ("https:///path", "Invalid proxy URL (missing host): https:///path"),
        ],
    )
    @pytest.mark.bhv("options031")
    def test_a_proxy_url_is_rejected_with_the_canonical_message(
        self, proxy: str, message: str
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy(proxy).build()

        assert type(exc_info.value) is ValueError
        assert str(exc_info.value) == message

    @pytest.mark.parametrize(
        ("proxy", "message"),
        [
            (
                "socks5://svc:s3cret@proxy.example.com:1080",
                "Invalid proxy URL (must use http or https scheme): socks5://***@proxy.example.com:1080",
            ),
            (
                "ftp://svc@proxy.example.com:21",
                "Invalid proxy URL (must use http or https scheme): ftp://***@proxy.example.com:21",
            ),
            (
                "http://svc:s3cret@",
                "Invalid proxy URL (missing host): http://***@",
            ),
        ],
    )
    @pytest.mark.bhv("options008")
    def test_a_proxy_url_error_never_carries_the_user_info(
        self, proxy: str, message: str
    ) -> None:
        with pytest.raises(ValueError) as builder_exc:
            TransportOptions.builder().proxy(proxy).build()
        with pytest.raises(ValueError) as direct_exc:
            TransportOptions(proxy=proxy)

        assert str(builder_exc.value) == message
        assert str(direct_exc.value) == message
        assert "s3cret" not in str(builder_exc.value)

    @pytest.mark.parametrize(
        "proxy", ["HTTP://proxy.example.com:3128", "Https://proxy.example.com:3128"]
    )
    @pytest.mark.bhv("options014")
    def test_an_upper_case_proxy_scheme_is_accepted(self, proxy: str) -> None:
        assert TransportOptions.builder().proxy(proxy).build().proxy == proxy


class TestTransportOptionsRepr:
    @pytest.mark.bhv("misc180")
    def test_the_inspect_form_shows_the_values_of_default_headers_whose_names_are_not_sensitive(
        self,
    ) -> None:
        options = (
            TransportOptions.builder()
            .default_header("X-Visible", "shown-value")
            .default_header("Authorization", "Bearer hidden-secret")
            .build()
        )

        text = repr(options)

        assert "shown-value" in text
        assert "hidden-secret" not in text

    @pytest.mark.bhv("options065")
    def test_the_printable_transport_options_never_show_a_proxy_password_or_caller_supplied_hook_values(
        self,
    ) -> None:
        opts = (
            TransportOptions.builder()
            .proxy("http://user:s3cret@proxy.example.com:3128")
            .build()
        )

        assert "s3cret" not in repr(opts)
        assert "s3cret" not in str(opts)
        assert "proxy='http://user:***@proxy.example.com:3128'" in repr(opts)

    @pytest.mark.bhv("options066")
    def test_the_printable_transport_options_show_a_proxy_url_with_no_credentials_exactly_as_configured(
        self,
    ) -> None:
        opts = TransportOptions.builder().proxy("http://proxy.example.com:3128").build()

        assert "proxy='http://proxy.example.com:3128'" in repr(opts)

    @pytest.mark.parametrize(
        "name",
        [
            "Authorization",
            "proxy-authorization",
            "Cookie",
            "X-Api-Key",
            "X-Auth-Token",
            "x-client-SECRET",
        ],
    )
    @pytest.mark.bhv("options023")
    def test_inspect_masks_the_proxy_password_and_sensitive_default_headers(
        self, name: str
    ) -> None:
        opts = TransportOptions.builder().default_header(name, "hunter2").build()

        assert "hunter2" not in repr(opts)
        assert f"{name!r}: '***'" in repr(opts)

    @pytest.mark.bhv("langpython196")
    def test_repr_keeps_other_default_header_values(self) -> None:
        opts = TransportOptions.builder().default_header("Accept", "text/plain").build()

        assert "'Accept': 'text/plain'" in repr(opts)


class TestTransportOptionsBehaviours:
    @pytest.mark.bhv("options060")
    def test_the_transport_options_builder_entry_point_carries_the_values_set_on_it_and_the_same_defaults(
        self,
    ) -> None:
        assert TransportOptions.builder().build() == TransportOptions()

    @pytest.mark.bhv("options061")
    def test_a_user_agent_set_on_transport_options_is_kept_as_given_and_none_sends_no_user_agent_header(
        self,
    ) -> None:
        assert (
            TransportOptions.builder().user_agent("MyApp/1.0").build().user_agent
            == "MyApp/1.0"
        )
        assert TransportOptions.builder().user_agent(None).build().user_agent is None

    @pytest.mark.bhv("options062")
    def test_an_options_object_reports_the_values_it_was_built_with_and_unset_fields_read_back_as_absent(
        self,
    ) -> None:
        opts = TransportOptions.builder().timeout(5000).build()

        assert opts.timeout == 5000
        assert opts.proxy is None
        assert opts.ca_cert_path is None

    @pytest.mark.bhv("options064")
    def test_the_printable_form_of_transport_options_shows_the_configured_maximum_number_of_retries(
        self,
    ) -> None:
        opts = TransportOptions.builder().max_retries(3).build()

        assert "max_retries=3" in repr(opts)

    @pytest.mark.bhv("options069")
    def test_the_maximum_response_size_is_off_by_default_and_refuses_zero_or_a_negative_value(
        self,
    ) -> None:
        assert TransportOptions.builder().build().max_response_bytes is None
        assert TransportOptions().max_response_bytes is None

        opts = TransportOptions.builder().max_response_bytes(1024).build()
        assert opts.max_response_bytes == 1024
        assert "max_response_bytes=1024" in repr(opts)

        for value in (0, -1):
            message = f"Invalid maxResponseBytes: must be a positive number of bytes (got {value})"
            with pytest.raises(ValueError) as exc_info:
                TransportOptions.builder().max_response_bytes(value)
            assert str(exc_info.value) == message
            with pytest.raises(ValueError) as direct:
                TransportOptions(max_response_bytes=value)
            assert str(direct.value) == message

    @pytest.mark.bhv("retries069")
    def test_an_idempotency_header_is_off_by_default_and_a_name_that_is_not_a_valid_header_name_is_refused(
        self,
    ) -> None:
        assert TransportOptions.builder().build().idempotency_header is None
        assert TransportOptions().idempotency_header is None

        opts = TransportOptions.builder().idempotency_header("Idempotency-Key").build()
        assert opts.idempotency_header == "Idempotency-Key"
        assert "idempotency_header='Idempotency-Key'" in repr(opts)

        for name in ("", "Idempotency Key", "Key:", "Key\r\nX-Evil", "Key\n", "Clé"):
            message = f"Invalid idempotencyHeader: must be a valid HTTP header name (got '{name}')"
            with pytest.raises(ValueError) as exc_info:
                TransportOptions.builder().idempotency_header(name)
            assert str(exc_info.value) == message
            with pytest.raises(ValueError) as direct:
                TransportOptions(idempotency_header=name)
            assert str(direct.value) == message

    @pytest.mark.bhv("retries962")
    def test_an_attempt_header_is_off_by_default_and_a_name_that_is_not_a_valid_header_name_is_refused(
        self,
    ) -> None:
        for off in (TransportOptions.builder().build(), TransportOptions()):
            assert off.attempt_header is None
            assert off.compress_requests is False

        name = "X-Attempt-Number"
        opts = (
            TransportOptions.builder()
            .attempt_header(name)
            .compress_requests(True)
            .build()
        )
        assert opts.attempt_header == name
        assert opts.compress_requests is True
        assert f"attempt_header='{name}', compress_requests=True" in repr(opts)

        for name in (
            "",
            "Attempt Number",
            "Attempt:",
            "Attempt\r\nX-Evil",
            "Attempt\n",
            "Clé",
        ):
            message = f"Invalid attemptHeader: must be a valid HTTP header name (got '{name}')"
            with pytest.raises(ValueError) as exc_info:
                TransportOptions.builder().attempt_header(name)
            assert str(exc_info.value) == message
            with pytest.raises(ValueError) as direct:
                TransportOptions(attempt_header=name)
            assert str(direct.value) == message

    @pytest.mark.bhv("transport802")
    def test_a_decoder_registered_under_a_non_token_name_or_under_identity_is_refused_naming_the_name(
        self,
    ) -> None:
        for name in ("", "x reverse", "x,reverse", "identity", "Identity"):
            with pytest.raises(ValueError) as exc_info:
                TransportOptions.builder().content_decoder(
                    name, lambda encoded: encoded
                )
            assert type(exc_info.value) is ValueError
            assert str(exc_info.value) == (
                f"Invalid content decoder name: must be an HTTP token other than identity (got '{name}')"
            )

    @pytest.mark.bhv("transport080")
    def test_a_proxy_setting_the_client_cannot_apply_fails_construction_rather_than_being_dropped(
        self,
    ) -> None:
        with pytest.raises(ValueError):
            TransportOptions.builder().proxy("socks5://127.0.0.1:1080").build()


class TestCredentialHeaderNames:
    @pytest.mark.bhv("misc175")
    def test_credential_bearing_header_names_are_recognised_in_any_letter_case_others_are_not(
        self,
    ) -> None:
        from petstore_client.transport_options import _is_sensitive_header

        assert _is_sensitive_header("X-API-KEY") is True
        assert _is_sensitive_header("x-auth-TOKEN") is True
        assert _is_sensitive_header("Authorization") is True
        assert _is_sensitive_header("Accept") is False
        assert _is_sensitive_header("X-Request-Id") is False


@pytest.mark.bhv("misc135")
def test_a_cancellation_handle_given_to_the_builder_is_stored_on_the_built_configuration() -> (
    None
):
    from petstore_client.cancellation_token import CancellationToken

    token = CancellationToken()
    assert (
        TransportOptions.builder().cancellation_token(token).build().cancellation_token
        is token
    )
