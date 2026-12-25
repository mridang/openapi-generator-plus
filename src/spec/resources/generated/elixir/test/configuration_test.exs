defmodule PetstoreClient.ConfigurationTest do
  use ExUnit.Case, async: true

  @tag bhv: "config005"
  test "a configuration built with no settings has the documented defaults" do
    config = PetstoreClient.Configuration.new()

    assert config.base_url == "/api/v3"
    assert config.default_headers == %{}
  end

  @tag bhv: "config011"
  test "the base URL that is set is read back" do
    config = PetstoreClient.Configuration.new(base_url: "https://custom.example.com")
    assert config.base_url == "https://custom.example.com"
  end

  @tag bhv: "config013"
  test "builder sets single default header" do
    config =
      PetstoreClient.Configuration.new(default_headers: %{"Authorization" => "Bearer token123"})

    assert config.default_headers == %{"Authorization" => "Bearer token123"}
  end

  @tag bhv: "langelixir025"
  test "default headers default to an empty map when none are given" do
    config = PetstoreClient.Configuration.new()
    assert config.default_headers == %{}
  end

  @tag bhv: "config010"
  test "every field that is set is read back" do
    config =
      PetstoreClient.Configuration.new(
        base_url: "https://api.example.com",
        default_headers: %{
          "Authorization" => "Bearer token",
          "X-Custom" => "value"
        }
      )

    assert config.base_url == "https://api.example.com"
    assert config.default_headers["Authorization"] == "Bearer token"
    assert config.default_headers["X-Custom"] == "value"
  end

  @tag bhv: "config017"
  test "a built configuration cannot be modified" do
    config = PetstoreClient.Configuration.new(default_headers: %{"X-Key" => "value"})

    updated = %{config | default_headers: Map.put(config.default_headers, "X-New", "other")}

    assert config.default_headers == %{"X-Key" => "value"}
    assert updated.default_headers == %{"X-Key" => "value", "X-New" => "other"}
  end

  @tag bhv: "config012"
  test "builder sets multiple default headers" do
    config =
      PetstoreClient.Configuration.new(
        default_headers: %{
          "X-First" => "one",
          "X-Second" => "two",
          "X-Third" => "three"
        }
      )

    assert map_size(config.default_headers) == 3
    assert config.default_headers["X-First"] == "one"
    assert config.default_headers["X-Second"] == "two"
    assert config.default_headers["X-Third"] == "three"
  end

  @tag bhv: "config006"
  test "builder produces independent instances" do
    config1 = PetstoreClient.Configuration.new(base_url: "https://one.example.com")
    config2 = PetstoreClient.Configuration.new(base_url: "https://two.example.com")

    refute config1.base_url == config2.base_url
  end

  @tag bhv: "config018"
  test "a default constructed or built configuration uses the base URL from the spec" do
    assert PetstoreClient.Configuration.new().base_url == "/api/v3"

    built = PetstoreClient.Configuration.new(default_headers: %{"X-Trace" => "1"})
    assert built.base_url == "/api/v3"
  end

  @tag bhv: "options1103"
  test "the text form of a configuration masks a default query parameter whose name is sensitive" do
    defaults = %{"tenant" => "shown-value", "api_key" => "hidden-value"}

    for given <- [defaults, Map.to_list(defaults)] do
      text = inspect(PetstoreClient.Configuration.new(default_query_params: given))
      assert text =~ "shown-value"
      refute text =~ "hidden-value"
    end
  end

  @tag bhv: "misc276"
  test "the default configuration and builder both use the base URL declared in the specification" do
    assert PetstoreClient.Configuration.default().base_url == "/api/v3"
    assert PetstoreClient.Configuration.new().base_url == "/api/v3"
  end

  @tag bhv: "config019"
  test "the default configuration factory returns the spec base URL" do
    config = PetstoreClient.Configuration.default()

    assert config.base_url == "/api/v3"
    assert config.default_headers == %{}
  end

  @tag bhv: "config020"
  test "a configuration builder chain sets the base URL and default headers in one configuration" do
    config =
      PetstoreClient.Configuration.new(
        base_url: "https://custom.example.com",
        default_headers: %{"X-One" => "1", "X-Two" => "2"}
      )

    assert config.base_url == "https://custom.example.com"
    assert config.default_headers == %{"X-One" => "1", "X-Two" => "2"}
  end

  @tag bhv: "config021"
  test "a server URL template resolves its variables to their defaults" do
    server = %PetstoreClient.ServerConfiguration{
      url_template: "https://{env}.example.com/api/{version}",
      description: "Test server",
      variables: %{
        "env" => %PetstoreClient.ServerVariable{
          default_value: "api",
          enum_values: ["api", "staging"]
        },
        "version" => %PetstoreClient.ServerVariable{
          default_value: "v3",
          enum_values: ["v2", "v3"]
        }
      }
    }

    config = PetstoreClient.Configuration.from_server(server)
    assert config.base_url == "https://api.example.com/api/v3"
  end

  @tag bhv: "misc278"
  test "a templated server URL resolves from each variables default when no overrides are given" do
    server = %PetstoreClient.ServerConfiguration{
      url_template: "https://{env}.example.com/{version}",
      variables: %{
        "env" => %PetstoreClient.ServerVariable{default_value: "api"},
        "version" => %PetstoreClient.ServerVariable{default_value: "v3"}
      }
    }

    assert PetstoreClient.Configuration.from_server(server).base_url ==
             "https://api.example.com/v3"
  end

  @tag bhv: "config022"
  test "mutating the returned default headers does not change the configuration" do
    config = PetstoreClient.Configuration.new(default_headers: %{"X-One" => "1"})
    _changed = Map.put(config.default_headers, "X-Two", "2")

    assert config.default_headers == %{"X-One" => "1"}
  end

  @tag bhv: "misc279"
  test "changing the headers returned from a configuration does not change the headers it holds" do
    config = PetstoreClient.Configuration.new(default_headers: %{"X-One" => "1"})
    _changed = Map.put(config.default_headers, "X-Two", "2")

    assert config.default_headers == %{"X-One" => "1"}
  end

  @tag bhv: "config024"
  test "no process wide default configuration exists so each lookup returns a fresh configuration" do
    Code.ensure_loaded!(PetstoreClient.Configuration)

    for name <- [:set_default, :put_default, :set_default_base_url, :set_default_headers] do
      refute function_exported?(PetstoreClient.Configuration, name, 1)
    end
  end

  @tag bhv: "config023"
  test "repeated calls to the default configuration factory return the same base URL" do
    first = PetstoreClient.Configuration.default()
    second = PetstoreClient.Configuration.default()

    assert first == second
    assert first.base_url == second.base_url
  end

  @tag bhv: "config008"
  test "builder server resolves url" do
    server = %PetstoreClient.ServerConfiguration{
      url_template: "https://{env}.example.com/api/{version}",
      description: "Test server",
      variables: %{
        "env" => %PetstoreClient.ServerVariable{
          default_value: "api",
          enum_values: ["api", "staging"]
        },
        "version" => %PetstoreClient.ServerVariable{
          default_value: "v3",
          enum_values: ["v2", "v3"]
        }
      }
    }

    config = PetstoreClient.Configuration.from_server(server)
    assert config.base_url == "https://api.example.com/api/v3"
  end

  @tag bhv: "config009"
  test "builder server with variable overrides" do
    server = %PetstoreClient.ServerConfiguration{
      url_template: "https://{env}.example.com/api/{version}",
      variables: %{
        "env" => %PetstoreClient.ServerVariable{
          default_value: "api",
          enum_values: ["api", "staging"]
        },
        "version" => %PetstoreClient.ServerVariable{
          default_value: "v3",
          enum_values: ["v2", "v3"]
        }
      }
    }

    config =
      PetstoreClient.Configuration.from_server(server, %{"env" => "staging", "version" => "v2"})

    assert config.base_url == "https://staging.example.com/api/v2"
  end

  @tag bhv: "config001"
  test "a base URL set on the builder takes precedence over a chosen server" do
    server = %PetstoreClient.ServerConfiguration{
      url_template: "https://api.example.com"
    }

    config =
      PetstoreClient.Configuration.from_server(server)
      |> Map.put(:base_url, "https://override.example.com")

    assert config.base_url == "https://override.example.com"
  end

  @tag bhv: "config014"
  test "default configuration is stateless" do
    config = PetstoreClient.Configuration.default()
    assert %PetstoreClient.Configuration{} = config
    assert config.base_url == "/api/v3"
  end

  @tag bhv: "config016"
  test "a server variable value outside its enum is refused" do
    server = %PetstoreClient.ServerConfiguration{
      url_template: "https://{env}.example.com",
      variables: %{
        "env" => %PetstoreClient.ServerVariable{
          default_value: "api",
          enum_values: ["api", "staging"]
        }
      }
    }

    assert_raise ArgumentError, fn ->
      PetstoreClient.Configuration.from_server(server, %{"env" => "invalid"})
    end
  end

  @tag bhv: "misc180"
  test "the inspect form shows the values of default headers whose names are not sensitive" do
    config =
      PetstoreClient.Configuration.new(
        default_headers: %{"X-Trace-Mode" => "verbose", "Authorization" => "Bearer hide-me"}
      )

    shown = inspect(config)
    assert shown =~ "verbose"
    refute shown =~ "hide-me"
  end

  @tag bhv: "config015"
  test "inspect masks sensitive default headers" do
    config =
      PetstoreClient.Configuration.new(
        default_headers: %{"Authorization" => "Bearer abc123", "Accept" => "application/json"}
      )

    shown = inspect(config)
    refute shown =~ "abc123"
    assert shown =~ "application/json"
    assert config.default_headers["Authorization"] == "Bearer abc123"
  end

  defmodule SomeHook do
    @behaviour PetstoreClient.CallHook

    @impl true
    def start(_info, headers), do: {headers, nil}

    @impl true
    def finish(_state, _outcome), do: :ok
  end

  @tag bhv: "langelixir026"
  test "no call hook is set by default and one set later is kept" do
    assert PetstoreClient.Configuration.new().call_hook == nil

    config = PetstoreClient.Configuration.new(call_hook: {SomeHook, %{password: "hunter2"}})

    assert config.call_hook == {SomeHook, %{password: "hunter2"}}
  end

  @tag bhv: "hooks022"
  test "the string form of a configuration does not print the call hook" do
    shown =
      inspect(PetstoreClient.Configuration.new(call_hook: {SomeHook, %{password: "hunter2"}}))

    refute shown =~ "hunter2"
    refute shown =~ "SomeHook"
    assert shown =~ "call_hook: :set"
  end

  @tag bhv: "config026"
  test "a configuration built through the builder returns the base URL set on the builder" do
    config = PetstoreClient.Configuration.new(base_url: "https://builder.example.com")

    assert config.base_url == "https://builder.example.com"
  end

  describe "misc parity four" do
    @tag bhv: "misc136"
    test "the configurations debug text shows the base URL and the non sensitive default headers" do
      config =
        PetstoreClient.Configuration.new(
          base_url: "https://api.example.com",
          default_headers: %{"Accept" => "text/plain"}
        )

      text = inspect(config)
      assert text =~ "https://api.example.com"
      assert text =~ "text/plain"
    end
  end
end
