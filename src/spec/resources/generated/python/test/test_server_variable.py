from petstore_client.server_configuration import ServerVariable


class TestServerVariable:
    def test_bhv_servers_017_exposes_the_default_value_description_and_enum_values(
        self,
    ) -> None:
        # The default value is what ServerConfiguration falls back to when a
        # variable is left unset, so it must be carried through verbatim.
        var = ServerVariable(default_value="v1", description="API version")

        assert var.default_value == "v1"
        assert var.description == "API version"

    def test_bhv_servers_016_empty_enum_values_means_any_value_allowed(self) -> None:
        var = ServerVariable(default_value="prod")

        assert var.enum_values == ()
        assert var.description is None

    def test_bhv_servers_018_enum_values_are_exposed_for_validation(self) -> None:
        # ServerConfiguration validates overrides against this set, so the
        # enum list must surface exactly the allowed values.
        var = ServerVariable(
            default_value="prod",
            description="deployment environment",
            enum_values=["prod", "staging"],
        )

        assert var.enum_values == ("prod", "staging")
        assert "prod" in var.enum_values
        assert "staging" in var.enum_values

    def test_bhv_servers_019_enum_does_not_contain_a_value_outside_the_allowed_set(
        self,
    ) -> None:
        # An out-of-set value (e.g. "dev") is absent from the enum, which is
        # what drives ServerConfiguration to reject it.
        var = ServerVariable(default_value="prod", enum_values=["prod", "staging"])

        assert "dev" not in var.enum_values

    def test_bhv_servers_026_changing_the_allowed_values_a_server_variable_was_built_from_does_not_change_them(
        self,
    ) -> None:
        allowed = ["prod", "staging"]
        var = ServerVariable(default_value="prod", enum_values=allowed)

        allowed.append("dev")

        assert var.enum_values == ("prod", "staging")

    def test_bhv_servers_024_a_server_variable_freezes_its_enum_values_so_they_cannot_be_mutated(
        self,
    ) -> None:
        var = ServerVariable(default_value="prod", enum_values=["prod", "staging"])

        assert isinstance(var.enum_values, tuple)
        assert not hasattr(var.enum_values, "append")


class TestServerVariableEquality:
    def test_bhv_servers_027_two_server_variables_built_with_the_same_default_description_and_allowed_values_are_equal(
        self,
    ) -> None:
        first = ServerVariable(default_value="1", enum_values=["1", "2"])
        second = ServerVariable(default_value="1", enum_values=["1", "2"])

        assert first == second
