defmodule PetstoreClient.ServerConfigurationTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.ServerConfiguration
  alias PetstoreClient.ServerVariable

  describe "url/2" do
    test "bhv servers 011 template without variables is returned unchanged" do
      config = %ServerConfiguration{url_template: "https://api.example.com/v1"}

      assert ServerConfiguration.url(config) == "https://api.example.com/v1"
    end

    test "bhv servers 010 substitutes variables with their default values" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com/v{version}",
        variables: %{
          "env" => %ServerVariable{default_value: "prod"},
          "version" => %ServerVariable{default_value: "2"}
        }
      }

      assert ServerConfiguration.url(config) == "https://prod.api.example.com/v2"
    end

    test "bhv servers 003 accepts an override value that is in the variable enum" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{
          "env" => %ServerVariable{
            default_value: "prod",
            enum_values: ["prod", "staging"]
          }
        }
      }

      assert ServerConfiguration.url(config, %{"env" => "staging"}) ==
               "https://staging.api.example.com"
    end

    test "bhv servers 009 resolves url template using default variable values" do
      config = %ServerConfiguration{
        url_template: "https://{region}.{env}.example.com",
        variables: %{
          "region" => %ServerVariable{default_value: "eu"},
          "env" => %ServerVariable{default_value: "prod"}
        }
      }

      assert ServerConfiguration.url(config) == "https://eu.prod.example.com"
    end

    test "bhv servers 019 enum does not contain a value outside the allowed set" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{
          "env" => %ServerVariable{default_value: "prod", enum_values: ["prod", "staging"]}
        }
      }

      for allowed <- ["prod", "staging"] do
        assert ServerConfiguration.url(config, %{"env" => allowed}) ==
                 "https://#{allowed}.api.example.com"
      end

      assert_raise ArgumentError, fn ->
        ServerConfiguration.url(config, %{"env" => "dev"})
      end
    end

    test "bhv servers 008 rejects override value outside the variable enum" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{
          "env" => %ServerVariable{
            default_value: "prod",
            enum_values: ["prod", "staging"]
          }
        }
      }

      assert_raise ArgumentError, fn ->
        ServerConfiguration.url(config, %{"env" => "dev"})
      end
    end

    test "bhv misc 260 passing nil for an enum variable is rejected with an error instead of being substituted" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{
          "env" => %ServerVariable{default_value: "prod", enum_values: ["prod", "staging"]}
        }
      }

      assert_raise ArgumentError, fn -> ServerConfiguration.url(config, %{"env" => nil}) end
    end

    test "bhv servers 012 the rejection names the value the variable and the allowed values" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{
          "env" => %ServerVariable{default_value: "prod", enum_values: ["prod", "staging"]}
        }
      }

      assert_raise ArgumentError,
                   ~s(Invalid value 'dev' for server variable 'env'. Allowed values: [prod, staging]),
                   fn -> ServerConfiguration.url(config, %{"env" => "dev"}) end
    end

    test "bhv servers 501 a server keeps the name it was built with and a server built without a name has none" do
      named = %ServerConfiguration{url_template: "https://api.example.com", name: "primary"}
      unnamed = %ServerConfiguration{url_template: "https://api.example.com"}

      assert named.name == "primary"
      assert unnamed.name == nil
    end

    test "bhv servers 502 looking up a server by a name that no server has fails listing the known names" do
      assert_raise ArgumentError,
                   ~s(Unknown server name 'missing'. Known names: []),
                   fn -> PetstoreClient.Servers.by_name("missing") end
    end

    test "bhv langelixir 019 the allowed values of an enum server variable are shown as a comma separated list" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{
          "env" => %ServerVariable{default_value: "a", enum_values: ["a", "b", "c"]}
        }
      }

      assert_raise ArgumentError,
                   ~s(Invalid value 'z' for server variable 'env'. Allowed values: [a, b, c]),
                   fn -> ServerConfiguration.url(config, %{"env" => "z"}) end
    end

    test "bhv servers 005 does not expand a placeholder that a substituted value introduces" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com/{version}",
        variables: %{
          "env" => %ServerVariable{default_value: "prod"},
          "version" => %ServerVariable{default_value: "v2"}
        }
      }

      assert ServerConfiguration.url(config, %{"env" => "{version}"}) ==
               "https://{version}.api.example.com/v2"
    end

    test "bhv servers 029 a placeholder introduced by a substituted value stays literal and is never expanded again" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com/{version}",
        variables: %{
          "env" => %ServerVariable{default_value: "{version}"},
          "version" => %ServerVariable{default_value: "v2"}
        }
      }

      assert ServerConfiguration.url(config) == "https://{version}.api.example.com/v2"

      override = %ServerConfiguration{
        url_template: "https://{env}.example.com",
        variables: %{
          "env" => %ServerVariable{default_value: "prod"},
          "region" => %ServerVariable{default_value: "eu"}
        }
      }

      assert ServerConfiguration.url(override, %{"env" => "{region}"}) ==
               "https://{region}.example.com"
    end

    test "bhv servers 023 a server variable value containing replacement patterns is substituted literally" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{"env" => %ServerVariable{default_value: "a\\1b$&"}}
      }

      assert ServerConfiguration.url(config) == "https://a\\1b$&.api.example.com"
    end

    test "bhv misc 261 a value containing backslash sequences is inserted into the URL exactly as given" do
      value = "a\\n\\1\\\\b"

      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{"env" => %ServerVariable{default_value: "prod"}}
      }

      assert ServerConfiguration.url(config, %{"env" => value}) ==
               "https://#{value}.api.example.com"
    end

    test "bhv servers 007 leaves an unknown placeholder in the template untouched" do
      config = %ServerConfiguration{url_template: "https://{unknown}.example.com"}

      assert ServerConfiguration.url(config) == "https://{unknown}.example.com"
    end

    test "bhv misc 259 a placeholder with no declared variable stays in the URL exactly as written" do
      config = %ServerConfiguration{
        url_template: "https://{env}.{region}.api.example.com",
        variables: %{"env" => %ServerVariable{default_value: "prod"}}
      }

      assert ServerConfiguration.url(config) == "https://prod.{region}.api.example.com"
    end

    test "bhv servers 004 default value outside the enum is rejected" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{
          "env" => %ServerVariable{default_value: "dev", enum_values: ["prod", "staging"]}
        }
      }

      assert_raise ArgumentError,
                   ~s(Invalid value 'dev' for server variable 'env'. Allowed values: [prod, staging]),
                   fn -> ServerConfiguration.url(config) end
    end

    test "bhv servers 014 variable without an enum accepts any override" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{"env" => %ServerVariable{default_value: "prod"}}
      }

      assert ServerConfiguration.url(config, %{"env" => "anything-goes"}) ==
               "https://anything-goes.api.example.com"
    end

    test "bhv misc 258 when no override is supplied for a variable its default value is used in the URL" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{
          "env" => %ServerVariable{default_value: "staging", enum_values: ["prod", "staging"]}
        }
      }

      assert ServerConfiguration.url(config) == "https://staging.api.example.com"
    end

    test "bhv misc 257 a variable declared with an empty enum accepts any value and the URL uses it" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{"env" => %ServerVariable{default_value: "prod", enum_values: []}}
      }

      assert ServerConfiguration.url(config, %{"env" => "anything-goes"}) ==
               "https://anything-goes.api.example.com"
    end

    test "bhv servers 001 a partial override keeps the other variables defaults" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com/v{version}",
        variables: %{
          "env" => %ServerVariable{default_value: "prod"},
          "version" => %ServerVariable{default_value: "2"}
        }
      }

      assert ServerConfiguration.url(config, %{"version" => "3"}) ==
               "https://prod.api.example.com/v3"
    end

    test "bhv servers 002 a variable repeated in the template is replaced everywhere" do
      config = %ServerConfiguration{
        url_template: "https://{region}.example.com/{region}/v1",
        variables: %{"region" => %ServerVariable{default_value: "eu"}}
      }

      assert ServerConfiguration.url(config) == "https://eu.example.com/eu/v1"
    end

    test "bhv misc 297 server URL template variables are replaced with the supplied values when the URL is built" do
      config = %ServerConfiguration{
        url_template: "https://{env}.{region}.example.com/v{version}",
        variables: %{
          "env" => %ServerVariable{default_value: "prod"},
          "region" => %ServerVariable{default_value: "eu"},
          "version" => %ServerVariable{default_value: "1"}
        }
      }

      assert ServerConfiguration.url(config, %{
               "env" => "staging",
               "region" => "us",
               "version" => "2"
             }) ==
               "https://staging.us.example.com/v2"
    end

    test "bhv servers 006 exposes the raw template and description" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        description: "Deployment server",
        variables: %{"env" => %ServerVariable{default_value: "prod"}}
      }

      assert config.url_template == "https://{env}.api.example.com"
      assert config.description == "Deployment server"
    end
  end

  describe "the hostile third global server" do
    test "bhv servers 021 a server URL with special characters in its defaults and enum values resolves them raw" do
      server = PetstoreClient.Servers.server_2()
      assert ServerConfiguration.url(server) == "https://o'neil.example.com/api"

      assert ServerConfiguration.url(server, %{"tenant" => "a&b"}) ==
               "https://a&b.example.com/api"
    end

    test "bhv servers 013 the third global server keeps its hostile text unchanged" do
      config = PetstoreClient.Servers.server_2()
      tenant = config.variables["tenant"]

      assert config.url_template == "https://{tenant}.example.com/api"
      assert config.description == ~S(Bob's "sandbox" & co: $5 #{x} a*/b)
      assert tenant.default_value == "o'neil"
      assert tenant.description == ~S(Tenant's "id")
      assert tenant.enum_values == ["o'neil", "a&b"]
      assert ServerConfiguration.url(config) == "https://o'neil.example.com/api"
    end
  end

  describe "Servers.all/0" do
    test "bhv misc 156 the list of all generated servers keeps the order in which they are declared" do
      assert PetstoreClient.Servers.all() == [
               PetstoreClient.Servers.server_0(),
               PetstoreClient.Servers.server_1(),
               PetstoreClient.Servers.server_2()
             ]

      assert File.read!("SKILLS.md") =~
               "returning a `ServerConfiguration`, plus a `PetstoreClient.Servers.all/0` list."
    end
  end

  describe "copies and the generated server list" do
    test "bhv servers 025 changing the variables map a server configuration was built from does not change it" do
      variables = %{"env" => %ServerVariable{default_value: "prod"}}

      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: variables
      }

      _changed = Map.put(variables, "env", %ServerVariable{default_value: "dev"})

      assert ServerConfiguration.url(config) == "https://prod.api.example.com"
    end

    test "bhv servers 026 changing the allowed values a server variable was built from does not change them" do
      enum_values = ["prod", "staging"]
      variable = %ServerVariable{default_value: "prod", enum_values: enum_values}

      _changed = List.delete(enum_values, "staging")

      assert variable.enum_values == ["prod", "staging"]
    end

    test "bhv servers 028 the generated server list and its variables cannot be changed after creation" do
      servers = PetstoreClient.Servers.all()

      assert Enum.all?(servers, &match?(%ServerConfiguration{}, &1))
      assert PetstoreClient.Servers.all() == servers
    end
  end

  describe "misc parity five" do
    test "bhv misc 154 editing the variables map from a server configuration does not change the configuration" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com",
        variables: %{"env" => %ServerVariable{default_value: "prod"}}
      }

      edited = Map.put(config.variables, "env", %ServerVariable{default_value: "dev"})
      assert edited["env"].default_value == "dev"
      assert config.variables["env"].default_value == "prod"
    end

    test "bhv misc 157 a server built with explicit variable values resolves those values into its URL" do
      config = %ServerConfiguration{
        url_template: "https://{env}.api.example.com/v{version}",
        variables: %{
          "env" => %ServerVariable{default_value: "prod"},
          "version" => %ServerVariable{default_value: "2"}
        }
      }

      assert ServerConfiguration.url(config, %{"env" => "dev", "version" => "3"}) ==
               "https://dev.api.example.com/v3"
    end

    test "bhv misc 158 a server built with a fixed URL reports exactly that URL unchanged" do
      config = %ServerConfiguration{url_template: "https://api.example.com/v1"}

      assert ServerConfiguration.url(config) == "https://api.example.com/v1"
    end
  end
end
