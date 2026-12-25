from types import MappingProxyType
from typing import Any

import pytest
from typing import Optional

from petstore_client.call_hook import CallInfo, CallObserver
from petstore_client.configuration import Configuration, ConfigurationBuilder
from petstore_client.server_configuration import ServerConfiguration, ServerVariable


class TestConfigurationDefaults:
    @pytest.mark.bhv("config018")
    def test_a_default_constructed_or_built_configuration_uses_the_base_url_from_the_spec(
        self,
    ) -> None:
        config = Configuration()

        assert config.base_url == "/api/v3"
        assert len(config.default_headers) == 0

    @pytest.mark.bhv("config005")
    def test_builder_produces_correct_defaults(self) -> None:
        config = Configuration.builder().build()

        assert config.base_url == "/api/v3"
        assert len(config.default_headers) == 0

    @pytest.mark.bhv("config007")
    def test_builder_returns_configuration_builder_instance(self) -> None:
        builder = Configuration.builder()

        assert isinstance(builder, ConfigurationBuilder)

    @pytest.mark.bhv("misc276")
    def test_the_default_configuration_and_builder_both_use_the_base_url_declared_in_the_specification(
        self,
    ) -> None:
        assert Configuration.builder().build().base_url == "/api/v3"

    @pytest.mark.bhv("misc277")
    def test_each_call_to_the_default_configuration_returns_a_distinct_configuration_object(
        self,
    ) -> None:
        assert Configuration() is not Configuration()

    @pytest.mark.bhv("misc279")
    def test_changing_the_headers_returned_from_a_configuration_does_not_change_the_headers_it_holds(
        self,
    ) -> None:
        config = Configuration(
            base_url="https://example.com", default_headers={"X-Keep": "yes"}
        )

        headers = config.default_headers
        with pytest.raises(TypeError):
            headers["X-New"] = "no"  # type: ignore[index]

        assert "X-New" not in config.default_headers


class TestConfigurationBuilder:
    @pytest.mark.bhv("config011")
    def test_the_base_url_that_is_set_is_read_back(self) -> None:
        config = Configuration.builder().base_url("https://custom.example.com").build()

        assert config.base_url == "https://custom.example.com"

    @pytest.mark.bhv("config013")
    def test_builder_sets_single_default_header(self) -> None:
        config = (
            Configuration.builder()
            .default_header("Authorization", "Bearer token123")
            .build()
        )

        assert config.default_headers["Authorization"] == "Bearer token123"

    @pytest.mark.bhv("config012")
    def test_builder_sets_multiple_default_headers(self) -> None:
        config = (
            Configuration.builder()
            .default_headers(
                {
                    "Authorization": "Bearer token123",
                    "X-Custom": "value",
                }
            )
            .build()
        )

        assert config.default_headers["Authorization"] == "Bearer token123"
        assert config.default_headers["X-Custom"] == "value"

    @pytest.mark.bhv("config002")
    def test_builder_accumulates_headers(self) -> None:
        config = (
            Configuration.builder()
            .default_header("X-First", "one")
            .default_header("X-Second", "two")
            .default_headers({"X-Third": "three"})
            .build()
        )

        assert len(config.default_headers) == 3
        assert config.default_headers["X-First"] == "one"
        assert config.default_headers["X-Second"] == "two"
        assert config.default_headers["X-Third"] == "three"

    @pytest.mark.bhv("config004")
    def test_builder_merges_single_and_bulk_headers(self) -> None:
        config = (
            Configuration.builder()
            .default_header("X-First", "one")
            .default_headers({"X-Second": "two"})
            .default_header("X-Third", "three")
            .build()
        )

        assert len(config.default_headers) == 3
        assert config.default_headers["X-First"] == "one"
        assert config.default_headers["X-Second"] == "two"
        assert config.default_headers["X-Third"] == "three"

    @pytest.mark.bhv("config020")
    def test_a_configuration_builder_chain_sets_the_base_url_and_default_headers_in_one_configuration(
        self,
    ) -> None:
        config = (
            Configuration.builder()
            .base_url("https://api.example.com")
            .default_header("Authorization", "Bearer token")
            .build()
        )

        assert config.base_url == "https://api.example.com"
        assert config.default_headers["Authorization"] == "Bearer token"

    @pytest.mark.bhv("config006")
    def test_builder_produces_independent_instances(self) -> None:
        builder = Configuration.builder().base_url("https://example.com")
        first = builder.build()
        second = builder.build()

        assert first is not second
        assert first.base_url == second.base_url

    @pytest.mark.bhv("config010")
    def test_builder_sets_all_fields(self) -> None:
        config = (
            Configuration.builder()
            .base_url("https://api.example.com")
            .default_header("Authorization", "Bearer token")
            .default_headers({"X-Custom": "value"})
            .build()
        )

        assert config.base_url == "https://api.example.com"
        assert config.default_headers["Authorization"] == "Bearer token"
        assert config.default_headers["X-Custom"] == "value"

    @pytest.mark.bhv("config003")
    def test_every_builder_setter_returns_the_same_builder_so_calls_chain(self) -> None:
        builder = Configuration.builder()

        assert builder is builder.base_url("https://example.com")
        assert builder is builder.default_header("X-Key", "value")
        assert builder is builder.default_headers({"X-Other": "val"})

        server = ServerConfiguration(url_template="https://example.com")
        assert builder is builder.server(server)


class TestConfigurationServerResolution:
    @pytest.mark.bhv("config008")
    def test_builder_server_resolves_url(self) -> None:
        server = ServerConfiguration(
            url_template="https://{env}.example.com/api/{version}",
            description="Test server",
            variables={
                "env": ServerVariable(
                    default_value="api",
                    enum_values=["api", "staging"],
                ),
                "version": ServerVariable(
                    default_value="v3",
                    enum_values=["v2", "v3"],
                ),
            },
        )

        config = Configuration.builder().server(server).build()

        assert config.base_url == "https://api.example.com/api/v3"

    @pytest.mark.bhv("config009")
    def test_builder_server_with_variable_overrides(self) -> None:
        server = ServerConfiguration(
            url_template="https://{env}.example.com/api/{version}",
            variables={
                "env": ServerVariable(
                    default_value="api",
                    enum_values=["api", "staging"],
                ),
                "version": ServerVariable(
                    default_value="v3",
                    enum_values=["v2", "v3"],
                ),
            },
        )

        config = (
            Configuration.builder()
            .server(server, {"env": "staging", "version": "v2"})
            .build()
        )

        assert config.base_url == "https://staging.example.com/api/v2"

    @pytest.mark.bhv("config016")
    def test_a_server_variable_value_outside_its_enum_is_refused(self) -> None:
        server = ServerConfiguration(
            url_template="https://{env}.example.com/api",
            variables={
                "env": ServerVariable(
                    default_value="api",
                    enum_values=["api", "staging"],
                ),
            },
        )

        with pytest.raises(ValueError) as exc_info:
            Configuration.builder().server(server, {"env": "dev"})

        assert type(exc_info.value) is ValueError

    @pytest.mark.bhv("config021")
    def test_a_server_url_template_resolves_its_variables_to_their_defaults(
        self,
    ) -> None:
        server = ServerConfiguration(
            url_template="https://{env}.example.com/api/{version}",
            variables={
                "env": ServerVariable(
                    default_value="api",
                    enum_values=["api", "staging"],
                ),
                "version": ServerVariable(
                    default_value="v3",
                    enum_values=["v2", "v3"],
                ),
            },
        )

        config = Configuration.builder().server(server).build()

        assert config.base_url == "https://api.example.com/api/v3"

    @pytest.mark.bhv("config001")
    def test_a_base_url_set_on_the_builder_takes_precedence_over_a_chosen_server(
        self,
    ) -> None:
        server = ServerConfiguration(url_template="https://api.example.com")

        config = (
            Configuration.builder()
            .server(server)
            .base_url("https://override.example.com")
            .build()
        )

        assert config.base_url == "https://override.example.com"


class TestDefaultConfiguration:
    @pytest.mark.bhv("config014")
    def test_default_configuration_is_stateless(self) -> None:
        config = Configuration.default_configuration()

        assert isinstance(config, Configuration)
        assert config.base_url == "/api/v3"

    @pytest.mark.bhv("config019")
    def test_the_default_configuration_factory_returns_the_spec_base_url(self) -> None:
        config = Configuration.default_configuration()

        assert config.base_url == "/api/v3"
        assert len(config.default_headers) == 0

    @pytest.mark.bhv("config023")
    def test_repeated_calls_to_the_default_configuration_factory_return_the_same_base_url(
        self,
    ) -> None:
        # There is no settable process-wide default: every call builds a new
        # Configuration, so nothing one caller does can change what another
        # gets.
        first = Configuration.default_configuration()
        second = Configuration.default_configuration()

        assert first is not second
        assert first.base_url == second.base_url

    @pytest.mark.bhv("config024")
    def test_no_process_wide_default_configuration_exists_so_each_lookup_returns_a_fresh_configuration(
        self,
    ) -> None:
        assert not hasattr(Configuration, "set_default")
        assert not hasattr(Configuration, "get_default")


class TestConfigurationImmutability:
    @pytest.mark.bhv("config022")
    def test_mutating_the_returned_default_headers_does_not_change_the_configuration(
        self,
    ) -> None:
        config = Configuration.builder().default_header("X-Test", "value").build()
        headers: Any = config.default_headers

        with pytest.raises(TypeError):
            headers["X-Mutated"] = "should-not-affect-config"

        assert "X-Mutated" not in config.default_headers

    @pytest.mark.bhv("config017")
    def test_configuration_is_immutable(self) -> None:
        config = Configuration.builder().default_header("X-Key", "value").build()

        assert isinstance(config.default_headers, MappingProxyType)
        assert config.default_headers["X-Key"] == "value"


class TestConfigurationRepr:
    @pytest.mark.bhv("config026")
    def test_a_configuration_built_through_the_builder_returns_the_base_url_set_on_the_builder(
        self,
    ) -> None:
        config = Configuration.builder().base_url("https://builder.example.com").build()

        assert config.base_url == "https://builder.example.com"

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
    @pytest.mark.bhv("config015")
    def test_inspect_masks_sensitive_default_headers(self, name: str) -> None:
        config = Configuration.builder().default_header(name, "hunter2").build()

        assert "hunter2" not in repr(config)
        assert "hunter2" not in str(config)
        assert f"{name!r}: '***'" in repr(config)

    @pytest.mark.bhv("options1103")
    def test_the_text_form_masks_a_default_query_parameter_whose_name_is_sensitive(
        self,
    ) -> None:
        config = (
            Configuration.builder()
            .default_query_params({"tenant": "shown-value", "api_key": "hidden-value"})
            .build()
        )

        assert "shown-value" in repr(config)
        assert "hidden-value" not in repr(config)

    @pytest.mark.bhv("langpython055")
    def test_repr_keeps_the_base_url_and_other_header_values(self) -> None:
        config = (
            Configuration.builder()
            .base_url("https://api.example.com")
            .default_header("Accept", "text/plain")
            .build()
        )

        assert "base_url='https://api.example.com'" in repr(config)
        assert "'Accept': 'text/plain'" in repr(config)

    @pytest.mark.bhv("misc136")
    def test_the_configurations_debug_text_shows_the_base_url_and_the_non_sensitive_default_headers(
        self,
    ) -> None:
        config = (
            Configuration.builder()
            .base_url("https://api.example.com")
            .default_header("Accept", "text/plain")
            .build()
        )

        text = repr(config)
        assert "https://api.example.com" in text
        assert "'Accept': 'text/plain'" in text


class _Hook:
    def start(self, info: CallInfo, headers: dict[str, str]) -> Optional[CallObserver]:
        return None


class TestConfigurationCallHook:
    @pytest.mark.bhv("langpython056")
    def test_there_is_no_call_hook_by_default(self) -> None:
        assert Configuration().call_hook is None
        assert Configuration.builder().build().call_hook is None

    @pytest.mark.bhv("langpython057")
    def test_the_builder_sets_the_call_hook_and_the_configuration_reads_it_back(
        self,
    ) -> None:
        hook = _Hook()

        config = Configuration.builder().call_hook(hook).build()

        assert config.call_hook is hook

    @pytest.mark.bhv("hooks022")
    def test_the_string_form_of_a_configuration_does_not_print_the_call_hook(
        self,
    ) -> None:
        config = Configuration.builder().call_hook(_Hook()).build()

        assert "_Hook" not in repr(config)
        assert "call_hook" not in repr(config)
