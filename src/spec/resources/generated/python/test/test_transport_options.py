import dataclasses
import os
import sys

import pytest
from types import MappingProxyType

if sys.version_info >= (3, 11):
    import tomllib
else:
    import tomli as tomllib

from petstore_client.errors import OpenAPIException
from petstore_client.transport_options import TransportOptions


class TestTransportOptions:
    def test_bhv_options_043_verify_ssl_defaults_to_true(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.verify_ssl is True

    def test_bhv_options_018_ca_cert_path_defaults_to_null(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.ca_cert_path is None

    def test_bhv_options_032_proxy_defaults_to_null(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.proxy is None

    def test_bhv_options_038_timeout_defaults_to_ten_seconds(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.timeout == 60000

    def test_bhv_options_020_follow_redirects_defaults_to_true(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.follow_redirects is True

    def test_bhv_options_025_max_redirects_defaults_to_null(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.max_redirects is None

    def test_bhv_options_041_user_agent_defaults_to_non_empty_string(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.user_agent is not None
        assert len(opts.user_agent) > 0

    def test_bhv_options_042_user_agent_default_names_the_published_distribution(
        self,
    ) -> None:
        with open(os.path.join(os.getcwd(), "pyproject.toml"), "rb") as handle:
            project = tomllib.load(handle)["project"]
        opts = TransportOptions.builder().build()
        assert opts.user_agent == f"{project['name']}/{project['version']} (python)"

    def test_bhv_options_019_default_headers_defaults_to_empty(self) -> None:
        opts = TransportOptions.builder().build()
        assert len(opts.default_headers) == 0

    def test_bhv_options_022_inject_request_id_defaults_to_false(self) -> None:
        opts = TransportOptions.builder().build()
        assert opts.inject_request_id is False

    def test_bhv_options_026_max_retries_defaults_to_two(self) -> None:
        assert TransportOptions.builder().build().max_retries == 2
        assert TransportOptions().max_retries == 2

    def test_bhv_options_027_max_retries_is_set_by_the_builder_and_zero_disables_retries(
        self,
    ) -> None:
        assert TransportOptions.builder().max_retries(5).build().max_retries == 5
        assert TransportOptions.builder().max_retries(0).build().max_retries == 0

    @pytest.mark.parametrize("value", [-1, True])
    def test_bhv_options_007_an_invalid_max_retries_is_rejected_with_the_canonical_message(
        self, value: int
    ) -> None:
        message = f"Invalid max_retries: must be an integer of at least 0 (got {value})"
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().max_retries(value)
        assert str(exc_info.value) == message
        with pytest.raises(ValueError) as direct:
            TransportOptions(max_retries=value)
        assert str(direct.value) == message

    def test_bhv_options_017_builder_sets_all_fields(self) -> None:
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

    def test_bhv_options_021_follow_redirects_defaults_to_true_with_null_max_redirects(
        self,
    ) -> None:
        opts = TransportOptions.builder().follow_redirects(True).build()

        assert opts.follow_redirects is True
        assert opts.max_redirects is None

    @pytest.mark.parametrize("value", [-1, 0])
    def test_bhv_options_033_a_non_positive_timeout_is_rejected_with_the_canonical_message(
        self, value: int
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

    def test_bhv_misc_134_a_zero_timeout_is_a_value_error_and_not_an_sdk_error(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().timeout(0)
        assert type(exc_info.value) is ValueError
        assert not isinstance(exc_info.value, OpenAPIException)

    def test_bhv_options_045_a_negative_max_redirects_is_rejected_at_configuration(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().max_redirects(-1)
        assert str(exc_info.value) == (
            "Invalid max_redirects: must be an integer of at least 0 (got -1)"
        )
        with pytest.raises(ValueError):
            TransportOptions(max_redirects=-1)
        assert TransportOptions.builder().max_redirects(0).build().max_redirects == 0

    def test_bhv_options_047_a_negative_timeout_is_rejected_at_configuration(
        self,
    ) -> None:
        with pytest.raises(ValueError):
            TransportOptions.builder().timeout(-1)
        with pytest.raises(ValueError):
            TransportOptions(timeout=-1)

    def test_bhv_options_068_a_socks_proxy_is_refused_at_construction_with_the_documented_message(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy("socks5://proxy.example.com:1080")
        assert str(exc_info.value) == (
            "Invalid proxy URL (must use http or https scheme): socks5://proxy.example.com:1080"
        )

    def test_bhv_misc_026_a_configuration_mistake_is_not_an_api_error(self) -> None:
        from petstore_client.errors import ApiException

        with pytest.raises(ValueError) as exc_info:
            TransportOptions(timeout=-1)
        assert not isinstance(exc_info.value, ApiException)

    def test_bhv_options_051_a_proxy_url_with_a_scheme_other_than_http_or_https_is_rejected(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy("socks5://proxy.example.com:1080")
        assert str(exc_info.value) == (
            "Invalid proxy URL (must use http or https scheme): socks5://proxy.example.com:1080"
        )

    def test_bhv_options_024_invalid_proxy_url_throws_exception(self) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy("not-a-url").build()
        assert type(exc_info.value) is ValueError
        assert not isinstance(exc_info.value, OpenAPIException)

    def test_bhv_options_046_constructing_directly_with_a_non_http_proxy_scheme_raises(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions(proxy="ftp://proxy.example.com:21")
        assert str(exc_info.value) == (
            "Invalid proxy URL (must use http or https scheme): ftp://proxy.example.com:21"
        )

    def test_bhv_options_011_constructing_directly_with_a_proxy_without_host_raises(
        self,
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions(proxy="http://")
        assert str(exc_info.value) == "Invalid proxy URL (missing host): http://"

    def test_bhv_options_013_replacing_the_proxy_with_an_invalid_url_raises(
        self,
    ) -> None:
        valid = TransportOptions(proxy="http://proxy.example.com:3128")
        with pytest.raises(ValueError):
            dataclasses.replace(valid, proxy="socks5://proxy.example.com:1080")

    def test_bhv_options_067_constructing_directly_with_a_valid_proxy_is_accepted(
        self,
    ) -> None:
        assert TransportOptions(proxy="https://proxy.example.com:3128").proxy == (
            "https://proxy.example.com:3128"
        )
        assert TransportOptions().proxy is None

    def test_bhv_misc_056_clearing_the_proxy_with_none_removes_a_proxy_set_earlier(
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

    def test_bhv_options_030_null_proxy_url_is_accepted(self) -> None:
        opts = TransportOptions.builder().proxy(None).build()
        assert opts.proxy is None

    def test_bhv_options_052_a_proxy_url_carrying_credentials_is_accepted(self) -> None:
        proxy = "http://proxy-user:" + "not-a-real-secret" + "@proxy.example.com:3128"

        assert TransportOptions(proxy=proxy).proxy == proxy
        assert TransportOptions.builder().proxy(proxy).build().proxy == proxy

    def test_bhv_options_015_builder_methods_return_same_instance(self) -> None:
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

    def test_bhv_options_012_accumulates_headers_from_default_header_calls(
        self,
    ) -> None:
        opts = (
            TransportOptions.builder()
            .default_header("X-First", "one")
            .default_header("X-Second", "two")
            .build()
        )

        assert len(opts.default_headers) == 2
        assert opts.default_headers["X-First"] == "one"
        assert opts.default_headers["X-Second"] == "two"

    def test_bhv_options_028_merges_headers_from_default_headers_call(self) -> None:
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

    def test_bhv_options_029_modifying_source_map_does_not_affect_built_options(
        self,
    ) -> None:
        headers = {"X-Original": "original"}

        opts = TransportOptions.builder().default_headers(headers).build()

        headers["X-Added"] = "added"

        assert len(opts.default_headers) == 1
        assert opts.default_headers["X-Original"] == "original"
        assert "X-Added" not in opts.default_headers
        assert isinstance(opts.default_headers, MappingProxyType)

    def test_bhv_options_016_builder_produces_independent_instances(self) -> None:
        builder = TransportOptions.builder().verify_ssl(False)
        first = builder.build()
        second = builder.build()

        assert first.verify_ssl == second.verify_ssl
        assert first is not second

    # TimeoutConfigTests

    def test_bhv_options_039_timeout_defaults_to_ten_seconds_in_timeout_group(
        self,
    ) -> None:
        # Default TransportOptions has a 60s end-to-end timeout.
        opts = TransportOptions.builder().build()
        assert opts.timeout == 60000

    def test_bhv_options_037_timeout_can_be_explicitly_disabled(self) -> None:
        opts = TransportOptions.builder().timeout(None).build()
        assert opts.timeout is None

    def test_bhv_options_036_setting_timeout_is_accessible(self) -> None:
        opts = TransportOptions.builder().timeout(5000).build()
        assert opts.timeout == 5000

    def test_bhv_options_040_timeout_field_is_named_timeout(self) -> None:
        # Verify via the attribute that the field is named 'timeout'
        # (not e.g. 'connection_timeout' or 'open_timeout').
        opts = TransportOptions.builder().timeout(1000).build()
        assert opts.timeout is not None
        assert opts.timeout == 1000

    # ProxyConfigTests

    def test_bhv_options_035_proxy_url_is_preserved_on_read_back(self) -> None:
        opts = TransportOptions.builder().proxy("http://proxy.example.com:8080").build()
        assert opts.proxy == "http://proxy.example.com:8080"

    def test_bhv_options_034_setting_proxy_is_supported_on_all_platforms(self) -> None:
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
    def test_bhv_options_010_an_unterminated_ipv6_literal_is_rejected_with_the_exact_message(
        self, proxy: str, shown: str
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy(proxy)

        assert type(exc_info.value) is ValueError
        assert (
            str(exc_info.value)
            == f"Invalid proxy URL (unterminated IPv6 literal): {shown}"
        )

    @pytest.mark.parametrize(
        "proxy",
        [
            "http://user:pw@proxy:3128",
            "http://user@proxy",
            "http://[::1]:3128",
            "http://proxy:3128/path?q=1",
        ],
    )
    def test_bhv_options_009_a_proxy_with_user_info_an_ipv6_literal_or_a_path_is_accepted(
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
    def test_bhv_options_031_builder_rejects_the_proxy_with_the_exact_message(
        self, proxy: str, message: str
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            TransportOptions.builder().proxy(proxy)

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
    def test_bhv_options_008_the_message_shows_the_userinfo_as_stars_never_the_password(
        self, proxy: str, message: str
    ) -> None:
        with pytest.raises(ValueError) as builder_exc:
            TransportOptions.builder().proxy(proxy)
        with pytest.raises(ValueError) as direct_exc:
            TransportOptions(proxy=proxy)

        assert str(builder_exc.value) == message
        assert str(direct_exc.value) == message
        assert "s3cret" not in str(builder_exc.value)

    @pytest.mark.parametrize(
        "proxy", ["HTTP://proxy.example.com:3128", "Https://proxy.example.com:3128"]
    )
    def test_bhv_options_014_an_upper_case_scheme_is_accepted(self, proxy: str) -> None:
        assert TransportOptions.builder().proxy(proxy).build().proxy == proxy


class TestTransportOptionsRepr:
    def test_bhv_misc_180_the_repr_shows_non_sensitive_default_header_values_and_hides_sensitive_ones(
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

    def test_bhv_options_065_repr_masks_the_proxy_password(self) -> None:
        opts = (
            TransportOptions.builder()
            .proxy("http://user:s3cret@proxy.example.com:3128")
            .build()
        )

        assert "s3cret" not in repr(opts)
        assert "s3cret" not in str(opts)
        assert "proxy='http://user:***@proxy.example.com:3128'" in repr(opts)

    def test_bhv_options_066_repr_keeps_a_proxy_without_userinfo(self) -> None:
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
    def test_bhv_options_023_repr_masks_sensitive_default_header_values(
        self, name: str
    ) -> None:
        opts = TransportOptions.builder().default_header(name, "hunter2").build()

        assert "hunter2" not in repr(opts)
        assert f"{name!r}: '***'" in repr(opts)

    def test_bhv_lang_python_196_repr_keeps_other_default_header_values(self) -> None:
        opts = TransportOptions.builder().default_header("Accept", "text/plain").build()

        assert "'Accept': 'text/plain'" in repr(opts)


class TestTransportOptionsBehaviours:
    def test_bhv_options_060_the_builder_defaults_match_a_direct_build(self) -> None:
        assert TransportOptions.builder().build() == TransportOptions()

    def test_bhv_options_061_a_user_agent_is_kept_as_given_and_none_leaves_it_unset(
        self,
    ) -> None:
        assert (
            TransportOptions.builder().user_agent("MyApp/1.0").build().user_agent
            == "MyApp/1.0"
        )
        assert TransportOptions.builder().user_agent(None).build().user_agent is None

    def test_bhv_options_062_an_options_object_reports_the_values_it_was_built_with(
        self,
    ) -> None:
        opts = TransportOptions.builder().timeout(5000).build()

        assert opts.timeout == 5000
        assert opts.proxy is None
        assert opts.ca_cert_path is None

    def test_bhv_options_064_the_printable_form_shows_the_configured_retries(
        self,
    ) -> None:
        opts = TransportOptions.builder().max_retries(3).build()

        assert "max_retries=3" in repr(opts)

    def test_bhv_options_069_max_response_bytes_defaults_to_none_round_trips_and_refuses_a_non_positive_value(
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

    def test_bhv_transport_802_a_content_decoder_name_that_is_not_a_token_or_is_identity_is_refused(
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

    def test_bhv_transport_080_a_proxy_the_client_cannot_apply_fails_construction(
        self,
    ) -> None:
        with pytest.raises(ValueError):
            TransportOptions.builder().proxy("socks5://127.0.0.1:1080").build()


class TestCredentialHeaderNames:
    def test_bhv_misc_175_credential_header_names_are_recognised_in_any_letter_case_and_ordinary_names_are_not(
        self,
    ) -> None:
        from petstore_client.transport_options import _is_sensitive_header

        assert _is_sensitive_header("X-API-KEY") is True
        assert _is_sensitive_header("x-auth-TOKEN") is True
        assert _is_sensitive_header("Authorization") is True
        assert _is_sensitive_header("Accept") is False
        assert _is_sensitive_header("X-Request-Id") is False


def test_bhv_misc_135_the_builder_stores_the_client_level_cancellation_token() -> None:
    from petstore_client.cancellation_token import CancellationToken

    token = CancellationToken()
    assert (
        TransportOptions.builder().cancellation_token(token).build().cancellation_token
        is token
    )
