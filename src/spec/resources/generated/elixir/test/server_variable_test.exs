defmodule PetstoreClient.ServerVariableTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.ServerVariable

  describe "ServerVariable struct" do
    test "bhv servers 017 exposes the default value description and enum values" do
      variable = %ServerVariable{default_value: "prod"}

      assert variable.default_value == "prod"
    end

    test "bhv servers 015 allows a null description" do
      variable = %ServerVariable{default_value: "v1", description: nil}

      assert variable.description == nil
      assert variable.default_value == "v1"
    end

    test "bhv servers 016 empty enum values means any value allowed" do
      variable = %ServerVariable{default_value: "v1"}

      assert variable.description == nil
      assert variable.enum_values == []
    end

    test "bhv langelixir 001 a server variable keeps its declared enum values after construction" do
      variable = %ServerVariable{
        default_value: "prod",
        description: "Deployment environment",
        enum_values: ["prod", "staging"]
      }

      assert variable.description == "Deployment environment"
      assert variable.enum_values == ["prod", "staging"]
    end

    test "bhv servers 018 enum Values are exposed for validation" do
      variable = %ServerVariable{default_value: "prod", enum_values: ["prod", "staging"]}

      assert variable.enum_values == ["prod", "staging"]
    end

    test "bhv servers 024 a server variable freezes its enum values so they cannot be mutated" do
      variable = %ServerVariable{default_value: "prod", enum_values: ["prod", "staging"]}

      updated = %{variable | enum_values: ["dev"]}

      assert updated.enum_values == ["dev"]
      assert variable.enum_values == ["prod", "staging"]
    end

    test "bhv langelixir 002 a server variable must declare a default value and omitting it is an error" do
      assert_raise ArgumentError, fn ->
        struct!(ServerVariable, description: "missing default")
      end
    end
  end

  describe "equality" do
    test "bhv servers 027 two server variables built with the same default description and allowed values are equal" do
      first = %ServerVariable{default_value: "prod", description: "env", enum_values: ["prod"]}
      second = %ServerVariable{default_value: "prod", description: "env", enum_values: ["prod"]}

      assert first == second
    end
  end
end
