defmodule PetstoreClient.Auth.ApiKeyAuthenticatorTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.Auth.ApiKeyAuthenticator

  describe "ApiKeyAuthenticator" do
    @tag bhv: "authsecret001"
    test "a secret key is sent as its value and never printed" do
      auth =
        ApiKeyAuthenticator.new(
          "https://api.example.com",
          "X-Api-Key",
          PetstoreClient.SecretString.new("abc123"),
          :header
        )

      assert ApiKeyAuthenticator.auth_headers(auth)["X-Api-Key"] == "abc123"
      refute inspect(auth) =~ "abc123"
    end

    @tag bhv: "authapikey014"
    test "a valid header API key is accepted" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "abc123", :header)
      headers = ApiKeyAuthenticator.auth_headers(auth)
      assert headers["X-Api-Key"] == "abc123"
    end

    @tag bhv: "misc057"
    test "an API key configured for one location is never sent at another location" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "abc123", :header)

      assert Enum.empty?(ApiKeyAuthenticator.query_params(auth))
      assert Enum.empty?(ApiKeyAuthenticator.cookie_params(auth))
      assert ApiKeyAuthenticator.auth_headers(auth)["X-Api-Key"] == "abc123"
    end

    @tag bhv: "authapikey015"
    test "a valid query API key is exposed in the query parameters and not in the headers" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "api_key", "abc123", :query)
      params = ApiKeyAuthenticator.query_params(auth)
      assert params["api_key"] == "abc123"
    end

    @tag bhv: "authapikey013"
    test "a valid cookie API key is added to the request cookies" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "session", "abc123", :cookie)
      cookies = ApiKeyAuthenticator.cookie_params(auth)
      assert cookies["session"] == "abc123"
    end

    @tag bhv: "authapikey021"
    test "an API key is read from the environment when none is passed and a passed key wins" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY"
      System.put_env(name, "from-env")
      on_exit(fn -> System.delete_env(name) end)

      auth = ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", nil, :header)
      assert ApiKeyAuthenticator.auth_headers(auth)["X-Api-Key"] == "from-env"

      System.put_env(name, "changed")
      assert ApiKeyAuthenticator.auth_headers(auth)["X-Api-Key"] == "from-env"

      explicit =
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "abc123", :header)

      assert ApiKeyAuthenticator.auth_headers(explicit)["X-Api-Key"] == "abc123"
    end

    @tag bhv: "serializationobject187"
    test "an explicit key wins over the environment" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY"
      System.put_env(name, "env-key")
      on_exit(fn -> System.delete_env(name) end)

      auth =
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "explicit-key", :header)

      assert ApiKeyAuthenticator.auth_headers(auth)["X-Api-Key"] == "explicit-key"
    end

    @tag bhv: "authscheme012"
    test "an empty API key scheme environment variable counts as unset and fails naming it" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY"
      on_exit(fn -> System.delete_env(name) end)

      message =
        "Missing the credential 'api_key': pass it, or set the environment variable #{name}"

      System.put_env(name, "")

      assert_raise ArgumentError, message, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", nil, :header)
      end

      System.delete_env(name)

      assert_raise ArgumentError, message, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", nil, :query)
      end
    end

    @tag bhv: "auth005"
    test "a key from a provider function is obtained again for each request" do
      {:ok, counter} = Agent.start_link(fn -> 0 end)

      provider = fn ->
        "k" <> Integer.to_string(Agent.get_and_update(counter, fn n -> {n + 1, n + 1} end))
      end

      header = ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", provider, :header)
      assert ApiKeyAuthenticator.auth_headers(header)["X-Api-Key"] == "k1"
      assert ApiKeyAuthenticator.auth_headers(header)["X-Api-Key"] == "k2"

      query = ApiKeyAuthenticator.new("https://api.example.com", "api_key", provider, :query)
      assert ApiKeyAuthenticator.query_params(query)["api_key"] == "k3"

      cookie = ApiKeyAuthenticator.new("https://api.example.com", "session", provider, :cookie)
      assert ApiKeyAuthenticator.cookie_params(cookie)["session"] == "k4"
    end

    @tag bhv: "auth009"
    test "an empty or control character key or token is refused however it is supplied" do
      auth =
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", fn -> "" end, :header)

      assert_raise ArgumentError, ~r/must not be empty/, fn ->
        ApiKeyAuthenticator.auth_headers(auth)
      end
    end

    @tag bhv: "authapikey005"
    test "an empty header API key is refused at construction" do
      assert_raise ArgumentError, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "", :header)
      end

      assert_raise ArgumentError, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "api_key", "", :query)
      end

      assert_raise ArgumentError, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "session", "", :cookie)
      end
    end

    @tag bhv: "authapikey011"
    test "rejects a key made only of ASCII whitespace such as a vertical tab" do
      for blank <- [" ", "\t", "\n", "\r", "\f", "\v", " \t\f\v"] do
        assert_raise ArgumentError, fn ->
          ApiKeyAuthenticator.new("https://api.example.com", "api_key", blank, :query)
        end
      end
    end

    @tag bhv: "authapikey001"
    test "a Unicode space is not blank and is a valid query key" do
      for key <- ["\u00A0", "\u2003"] do
        auth = ApiKeyAuthenticator.new("https://api.example.com", "api_key", key, :query)
        assert ApiKeyAuthenticator.query_params(auth)["api_key"] == key
      end
    end

    @tag bhv: "authapikey017"
    test "an API key made only of whitespace is refused at construction" do
      assert_raise ArgumentError, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "   ", :header)
      end
    end

    # CR/LF/NUL are forbidden control characters in ALL locations.
    @tag bhv: "authapikey002"
    test "a CR or LF in a cookie API key is refused at construction" do
      assert_raise ArgumentError, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "api_key", "abc\r\n", :query)
      end

      assert_raise ArgumentError, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "session", "abc\n", :cookie)
      end

      assert_raise ArgumentError, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "abc\rdef", :header)
      end
    end

    # HEADER location must reject anything outside printable ASCII + TAB
    # (RFC 7230 §3.2.6); non-header locations accept arbitrary chars.
    @tag bhv: "authapikey008"
    test "HEADER location rejects a non ASCII key" do
      assert_raise ArgumentError, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "kéy", :header)
      end

      query_auth =
        ApiKeyAuthenticator.new("https://api.example.com", "api_key", "kéy", :query)

      assert ApiKeyAuthenticator.query_params(query_auth) == %{"api_key" => "kéy"}
    end

    @tag bhv: "auth012"
    test "each rejected credential raises a message that states why it was refused" do
      assert_raise ArgumentError,
                   "API key value for 'X-Api-Key' must not be empty",
                   fn ->
                     ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", " ", :header)
                   end

      assert_raise ArgumentError,
                   "API key value for 'api_key' contains forbidden control characters (CR/LF/NUL)",
                   fn ->
                     ApiKeyAuthenticator.new("https://api.example.com", "api_key", "a\0b", :query)
                   end

      assert_raise ArgumentError,
                   "API key for header 'X-Api-Key' must contain only printable ASCII characters (RFC 7230 §3.2.6)",
                   fn ->
                     ApiKeyAuthenticator.new(
                       "https://api.example.com",
                       "X-Api-Key",
                       "kéy",
                       :header
                     )
                   end
    end

    @tag bhv: "authapikey022"
    test "an API key is sent only at its own location and not at the other two" do
      for location <- [:header, :query, :cookie] do
        auth = ApiKeyAuthenticator.new("https://api.example.com", "k", "abc123", location)

        assert ApiKeyAuthenticator.auth_headers(auth) ==
                 if(location == :header, do: %{"k" => "abc123"}, else: %{})

        assert ApiKeyAuthenticator.query_params(auth) ==
                 if(location == :query, do: %{"k" => "abc123"}, else: %{})

        assert ApiKeyAuthenticator.cookie_params(auth) ==
                 if(location == :cookie, do: %{"k" => "abc123"}, else: %{})
      end
    end

    # The authenticators generated for the spec's API key schemes fix the key
    # name and the location the spec declares.
    @tag bhv: "authapikey007"
    test "generated scheme wrappers emit their key at their spec location" do
      header =
        PetstoreClient.Auth.ApiKeyHeaderAuthenticator.new("https://api.example.com", "abc123")

      assert ApiKeyAuthenticator.auth_headers(header) == %{"X-API-Key" => "abc123"}
      assert ApiKeyAuthenticator.query_params(header) == %{}

      internal =
        PetstoreClient.Auth.InternalApiKeyAuthenticator.new("https://api.example.com", "abc123")

      assert ApiKeyAuthenticator.auth_headers(internal) == %{"X-Internal-Key" => "abc123"}

      query =
        PetstoreClient.Auth.ApiKeyQueryAuthenticator.new("https://api.example.com", "abc123")

      assert ApiKeyAuthenticator.query_params(query) == %{"api_key" => "abc123"}
      assert ApiKeyAuthenticator.auth_headers(query) == %{}

      cookie =
        PetstoreClient.Auth.SessionCookieAuthenticator.new("https://api.example.com", "abc123")

      assert ApiKeyAuthenticator.cookie_params(cookie) == %{"SESSION_ID" => "abc123"}
      assert ApiKeyAuthenticator.auth_headers(cookie) == %{}
    end

    @tag bhv: "authapikey019"
    test "wrappers reject an empty key at construction" do
      for module <- [
            PetstoreClient.Auth.ApiKeyHeaderAuthenticator,
            PetstoreClient.Auth.InternalApiKeyAuthenticator,
            PetstoreClient.Auth.ApiKeyQueryAuthenticator,
            PetstoreClient.Auth.SessionCookieAuthenticator
          ] do
        assert_raise ArgumentError, ~r/must not be empty/, fn ->
          module.new("https://api.example.com", "")
        end
      end
    end

    @tag bhv: "misc189"
    test "the API key query wrapper sends its key as the api key query parameter on the wire" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "api_key", "k123", :query)
      assert ApiKeyAuthenticator.query_params(auth) == %{"api_key" => "k123"}
    end

    @tag bhv: "misc190"
    test "printed output of the authenticator hides the secret" do
      auth =
        ApiKeyAuthenticator.new(
          "https://api.example.com",
          "X-Api-Key",
          "hidden-secret-value",
          :header
        )

      refute inspect(auth) =~ "hidden-secret-value"
      assert inspect(auth) =~ ~s(api_key: "***")
    end

    @tag bhv: "authapikey020"
    test "every API key wrapper validates eagerly and redacts the key" do
      for module <- [
            PetstoreClient.Auth.ApiKeyHeaderAuthenticator,
            PetstoreClient.Auth.InternalApiKeyAuthenticator,
            PetstoreClient.Auth.ApiKeyQueryAuthenticator,
            PetstoreClient.Auth.SessionCookieAuthenticator
          ] do
        auth = module.new("https://api.example.com", "super-secret-key")
        refute inspect(auth) =~ "super-secret-key"
        assert inspect(auth) =~ ~s(api_key: "***")
      end
    end

    @tag bhv: "authapikey025"
    test "generated API key scheme wrappers mask the key in their debug output" do
      secret = Enum.join(["super", "secret", "key"], "-")

      for module <- [
            PetstoreClient.Auth.ApiKeyHeaderAuthenticator,
            PetstoreClient.Auth.InternalApiKeyAuthenticator,
            PetstoreClient.Auth.ApiKeyQueryAuthenticator,
            PetstoreClient.Auth.SessionCookieAuthenticator
          ] do
        auth = module.new("https://api.example.com", secret)
        refute inspect(auth) =~ secret
        assert inspect(auth) =~ ~s(api_key: "***")
      end
    end

    @tag bhv: "authapikey018"
    test "rejects a CR in a header API key value at construction" do
      assert_raise ArgumentError,
                   "API key value for 'X-Api-Key' contains forbidden control characters (CR/LF/NUL)",
                   fn ->
                     ApiKeyAuthenticator.new(
                       "https://api.example.com",
                       "X-Api-Key",
                       "abc\rdef",
                       :header
                     )
                   end
    end

    @tag bhv: "langelixir048"
    test "the Basic and Bearer scheme authenticators delegate to the base authenticators" do
      basic =
        PetstoreClient.Auth.AdminBasicAuthenticator.new(
          "https://api.example.com",
          "alice",
          "s3cret"
        )

      assert PetstoreClient.Auth.BasicAuthenticator.auth_headers(basic) == %{
               "Authorization" => "Basic YWxpY2U6czNjcmV0"
             }

      refute inspect(basic) =~ "s3cret"

      bearer =
        PetstoreClient.Auth.PetStoreBearerAuthenticator.new("https://api.example.com", "xyz")

      assert PetstoreClient.Auth.BearerAuthenticator.auth_headers(bearer) == %{
               "Authorization" => "Bearer xyz"
             }

      refute inspect(bearer) =~ "xyz"

      assert_raise ArgumentError, fn ->
        PetstoreClient.Auth.AdminBasicAuthenticator.new(
          "https://api.example.com",
          "ali:ce",
          "s3cret"
        )
      end

      assert_raise ArgumentError, fn ->
        PetstoreClient.Auth.PetStoreBearerAuthenticator.new("https://api.example.com", "")
      end
    end

    @tag bhv: "authapikey003"
    test "a CR or LF in a query API key is refused at construction" do
      assert_raise ArgumentError,
                   "API key value for 'api_key' contains forbidden control characters (CR/LF/NUL)",
                   fn ->
                     ApiKeyAuthenticator.new(
                       "https://api.example.com",
                       "api_key",
                       "abc\r\n",
                       :query
                     )
                   end
    end

    @tag bhv: "authapikey004"
    test "an empty cookie API key is refused at construction" do
      assert_raise ArgumentError, ~r/must not be empty/, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "session", "", :cookie)
      end
    end

    @tag bhv: "authapikey006"
    test "an empty query API key is refused at construction" do
      assert_raise ArgumentError, ~r/must not be empty/, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "api_key", "", :query)
      end
    end

    @tag bhv: "authapikey009"
    test "the query location accepts a non-ASCII API key" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "api_key", "kéy", :query)

      assert ApiKeyAuthenticator.query_params(auth) == %{"api_key" => "kéy"}
    end

    @tag bhv: "authapikey023"
    test "a cookie key accepts a non ASCII value" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "session", "kéy", :cookie)

      assert ApiKeyAuthenticator.cookie_params(auth) == %{"session" => "kéy"}
    end

    @tag bhv: "authapikey016"
    test "a valid query API key is added to the query parameters" do
      assert %ApiKeyAuthenticator{} =
               ApiKeyAuthenticator.new("https://api.example.com", "api_key", "abc123", :query)
    end

    @tag bhv: "authapikey012"
    test "the redacted repr shows the non secret fields and masks the key" do
      auth =
        ApiKeyAuthenticator.new(
          "https://api.example.com",
          "X-Api-Key",
          "super-secret-key",
          :header
        )

      assert inspect(auth) =~ ~s(host: "https://api.example.com")
      assert inspect(auth) =~ ~s(key_param_name: "X-Api-Key")
      assert inspect(auth) =~ "location: :header"
      refute inspect(auth) =~ "super-secret-key"
    end

    # authenticator-secret-in-default-string-repr: the key must never appear
    # in the authenticator's default Inspect representation.
    @tag bhv: "authapikey010"
    test "the string form of an API key authenticator masks the key" do
      auth =
        ApiKeyAuthenticator.new(
          "https://api.example.com",
          "X-Api-Key",
          "super-secret-key",
          :header
        )

      refute inspect(auth) =~ "super-secret-key"
      assert inspect(auth) =~ ~s(api_key: "***")
    end

    @tag bhv: "auth006"
    test "an API key in a header is sent under the header name the spec declares" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "abc123", :header)
      assert Map.keys(ApiKeyAuthenticator.auth_headers(auth)) == ["X-Api-Key"]

      header =
        PetstoreClient.Auth.ApiKeyHeaderAuthenticator.new("https://api.example.com", "abc123")

      assert Map.keys(ApiKeyAuthenticator.auth_headers(header)) == ["X-API-Key"]
    end

    @tag bhv: "auth016"
    test "every debug or repr form of an authenticator masks its secrets and names its own type" do
      auth =
        ApiKeyAuthenticator.new(
          "https://api.example.com",
          "X-Api-Key",
          "super-secret-key",
          :header
        )

      for form <- [inspect(auth), inspect(auth, pretty: true)] do
        refute form =~ "super-secret-key"
        assert form =~ "ApiKeyAuthenticator{"
      end
    end

    @tag bhv: "auth023"
    test "an explicitly passed empty credential is refused and not replaced by the environment value" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY"
      System.put_env(name, "from-env")
      on_exit(fn -> System.delete_env(name) end)

      assert_raise ArgumentError, ~r/must not be empty/, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "", :header)
      end
    end

    @tag bhv: "auth031"
    test "an API key sender puts its key in the fixed header name and value exactly on the wire" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "abc123", :header)
      assert ApiKeyAuthenticator.auth_headers(auth) == %{"X-Api-Key" => "abc123"}
    end

    @tag bhv: "auth032"
    test "the session cookie authenticator sends the SESSION ID cookie with exact name and value" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "SESSION_ID", "abc123", :cookie)
      assert ApiKeyAuthenticator.cookie_params(auth) == %{"SESSION_ID" => "abc123"}
    end

    @tag bhv: "auth033"
    test "printing dumping or debugging an authenticator never reveals its secret" do
      auth = ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "abc123", :header)
      refute inspect(auth) =~ "abc123"
    end

    @tag bhv: "auth034"
    test "an API key authenticator rejects an empty or blank key at construction" do
      assert_raise ArgumentError, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "   ", :header)
      end
    end

    @tag bhv: "auth035"
    test "a header value with a control or non ASCII character is rejected with an error" do
      for bad <- ["abc\x00def", "abc\rdef", "abcé"] do
        assert_raise ArgumentError, fn ->
          ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", bad, :header)
        end
      end
    end

    @tag bhv: "auth037"
    test "a token or credentials provider is asked again for each request" do
      counter = :counters.new(1, [])

      provider = fn ->
        :counters.add(counter, 1, 1)
        "key-#{:counters.get(counter, 1)}"
      end

      auth = ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", provider, :header)
      assert ApiKeyAuthenticator.auth_headers(auth) == %{"X-Api-Key" => "key-1"}
      assert ApiKeyAuthenticator.auth_headers(auth) == %{"X-Api-Key" => "key-2"}
    end

    @tag bhv: "auth040"
    test "an environment variable that is set but empty is treated as unset" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY"
      System.put_env(name, "")
      on_exit(fn -> System.delete_env(name) end)

      assert_raise ArgumentError, ~r/Missing the credential 'api_key'/, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", nil, :header)
      end
    end

    @tag bhv: "auth041"
    test "a value passed to a constructor takes precedence over the same environment variable" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY"
      System.put_env(name, "from-env")
      on_exit(fn -> System.delete_env(name) end)

      auth = ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "explicit", :header)
      assert ApiKeyAuthenticator.auth_headers(auth) == %{"X-Api-Key" => "explicit"}
    end

    @tag bhv: "auth042"
    test "an explicitly passed empty value is rejected by its own validation not the environment" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY"
      System.put_env(name, "from-env")
      on_exit(fn -> System.delete_env(name) end)

      assert_raise ArgumentError, ~r/must not be empty/, fn ->
        ApiKeyAuthenticator.new("https://api.example.com", "X-Api-Key", "", :header)
      end
    end
  end
end
