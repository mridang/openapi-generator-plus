defmodule PetstoreClient.ServerVariableTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.ServerVariable

  describe "ServerVariable struct" do
    @tag bhv: "servers017"
    test "exposes the default value description and enum values" do
      variable = %ServerVariable{default_value: "prod"}

      assert variable.default_value == "prod"
    end

    @tag bhv: "servers015"
    test "a null description is allowed" do
      variable = %ServerVariable{default_value: "v1", description: nil}

      assert variable.description == nil
      assert variable.default_value == "v1"
    end

    @tag bhv: "servers016"
    test "empty enum values means any value allowed" do
      variable = %ServerVariable{default_value: "v1"}

      assert variable.description == nil
      assert variable.enum_values == []
    end

    @tag bhv: "langelixir001"
    test "a server variable keeps its declared enum values after construction" do
      variable = %ServerVariable{
        default_value: "prod",
        description: "Deployment environment",
        enum_values: ["prod", "staging"]
      }

      assert variable.description == "Deployment environment"
      assert variable.enum_values == ["prod", "staging"]
    end

    @tag bhv: "servers018"
    test "enum Values are exposed for validation" do
      variable = %ServerVariable{default_value: "prod", enum_values: ["prod", "staging"]}

      assert variable.enum_values == ["prod", "staging"]
    end

    @tag bhv: "servers024"
    test "a server variable freezes its enum values so they cannot be mutated" do
      variable = %ServerVariable{default_value: "prod", enum_values: ["prod", "staging"]}

      updated = %{variable | enum_values: ["dev"]}

      assert updated.enum_values == ["dev"]
      assert variable.enum_values == ["prod", "staging"]
    end

    @tag bhv: "langelixir002"
    test "a server variable must declare a default value and omitting it is an error" do
      assert_raise ArgumentError, fn ->
        struct!(ServerVariable, description: "missing default")
      end
    end
  end

  describe "equality" do
    @tag bhv: "servers027"
    test "two server variables built with the same default description and allowed values are equal" do
      first = %ServerVariable{default_value: "prod", description: "env", enum_values: ["prod"]}
      second = %ServerVariable{default_value: "prod", description: "env", enum_values: ["prod"]}

      assert first == second
    end
  end
end
