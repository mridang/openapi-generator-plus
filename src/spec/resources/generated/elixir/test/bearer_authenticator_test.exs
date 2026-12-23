defmodule PetstoreClient.Auth.BearerAuthenticatorTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.Auth.BearerAuthenticator

  describe "BearerAuthenticator" do
    @tag bhv: "authsecret001"
    test "a secret token is sent as its value and never printed" do
      auth =
        BearerAuthenticator.new(
          "https://api.example.com",
          PetstoreClient.SecretString.new("opaque-value")
        )

      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer opaque-value"
      refute inspect(auth) =~ "opaque-value"
    end

    @tag bhv: "misc194"
    test "a token from a token provider is sent under the same Bearer prefix rule as a static token" do
      for {provider, expected} <- [
            {fn -> "xyz" end, "Bearer xyz"},
            {fn -> "Bearer xyz" end, "Bearer xyz"}
          ] do
        auth = BearerAuthenticator.new("https://api.example.com", provider)
        assert BearerAuthenticator.auth_headers(auth)["Authorization"] == expected
      end
    end

    @tag bhv: "misc195"
    test "a whitespace only token from a token provider is rejected when the request is made" do
      auth = BearerAuthenticator.new("https://api.example.com", fn -> "   " end)

      assert_raise ArgumentError, fn ->
        BearerAuthenticator.auth_headers(auth)
      end
    end

    @tag bhv: "misc196"
    test "a scheme wrapper with no token from its argument or environment fails with an error" do
      System.delete_env("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN")

      assert_raise ArgumentError, fn ->
        BearerAuthenticator.new("https://api.example.com", nil)
      end
    end

    @tag bhv: "misc205"
    test "when a credential is found nowhere the error names the variable that should supply it" do
      System.delete_env("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN")

      assert_raise ArgumentError, ~r/SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN/, fn ->
        BearerAuthenticator.new("https://api.example.com", nil)
      end
    end

    @tag bhv: "misc208"
    test "an environment variable set to an empty value is treated as unset by the implicit authenticator" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      System.put_env(name, "")
      on_exit(fn -> System.delete_env(name) end)

      assert_raise ArgumentError, ~r/Missing the credential/, fn ->
        BearerAuthenticator.new("https://api.example.com", nil)
      end
    end

    @tag bhv: "misc174"
    test "a header value refused for a line break or NUL byte is not repeated in the error" do
      for bad <- ["secret-token\r\nX-Injected: yes", "secret-token\0"] do
        error =
          assert_raise ArgumentError, fn ->
            BearerAuthenticator.new("https://api.example.com", bad)
          end

        refute Exception.message(error) =~ "secret-token"
      end
    end

    @tag bhv: "misc187"
    test "a client built without a host or token takes each from the environment when not passed" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      System.put_env(name, "from-env")
      on_exit(fn -> System.delete_env(name) end)

      auth = BearerAuthenticator.new("https://api.example.com", nil)
      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer from-env"
    end

    @tag bhv: "authbearer009"
    test "raw token is prefixed with bearer" do
      auth = BearerAuthenticator.new("https://api.example.com", "xyz")
      headers = BearerAuthenticator.auth_headers(auth)
      assert headers["Authorization"] == "Bearer xyz"
    end

    @tag bhv: "authbearer003"
    test "already prefixed token is not doubled" do
      auth = BearerAuthenticator.new("https://api.example.com", "Bearer xyz")
      headers = BearerAuthenticator.auth_headers(auth)
      assert headers["Authorization"] == "Bearer xyz"
    end

    @tag bhv: "authbearer007"
    test "a lowercase bearer prefix on the token is stripped" do
      auth = BearerAuthenticator.new("https://api.example.com", "bearer xyz")
      headers = BearerAuthenticator.auth_headers(auth)
      assert headers["Authorization"] == "Bearer xyz"
    end

    @tag bhv: "authbearer008"
    test "mixed case bearer prefix is stripped" do
      auth = BearerAuthenticator.new("https://api.example.com", "BeArEr xyz")
      headers = BearerAuthenticator.auth_headers(auth)
      assert headers["Authorization"] == "Bearer xyz"
    end

    # bearer-no-empty-token-guard: an empty/whitespace token would emit a
    # bare "Authorization: Bearer " header, sending the request
    # unauthenticated, so new/2 must reject it.
    @tag bhv: "authbearer005"
    test "empty token is rejected at construction" do
      assert_raise ArgumentError, ~r/Bearer token must not be empty/, fn ->
        BearerAuthenticator.new("https://api.example.com", "")
      end
    end

    @tag bhv: "authbearer017"
    test "whitespace only token is rejected at construction" do
      assert_raise ArgumentError, fn ->
        BearerAuthenticator.new("https://api.example.com", "   ")
      end
    end

    # RFC 7230 §3.2.6 — field-value is HTAB / SP / VCHAR / obs-text. Reject
    # CR/LF (header injection) and non-ASCII (silent UTF-8 mangling).
    @tag bhv: "authbearer012"
    test "rejects CR LF and non ASCII characters per RFC 7230" do
      assert_raise ArgumentError, fn ->
        BearerAuthenticator.new("https://api.example.com", "tok\r\nInjected: yes")
      end

      assert_raise ArgumentError, fn ->
        BearerAuthenticator.new("https://api.example.com", "ñoño")
      end
    end

    @tag bhv: "authbearer028"
    test "a bearer token containing CRLF is rejected at construction" do
      assert_raise ArgumentError, ~r/printable ASCII/, fn ->
        BearerAuthenticator.new("https://api.example.com", "abc\r\ndef")
      end
    end

    @tag bhv: "authbearer016"
    test "unicode space is not blank so the printable ascii check rejects it" do
      error =
        assert_raise ArgumentError, fn ->
          BearerAuthenticator.new("https://api.example.com", "\u00A0\u2003")
        end

      assert error.message ==
               "Bearer token must contain only printable ASCII characters (RFC 7230 §3.2.6)"
    end

    @tag bhv: "authbearer015"
    test "token that merely begins with the word bearer is kept whole" do
      auth = BearerAuthenticator.new("https://api.example.com", "bearerxyz")
      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer bearerxyz"
    end

    @tag bhv: "authbearer004"
    test "doubled bearer prefix is stripped only once" do
      auth = BearerAuthenticator.new("https://api.example.com", "Bearer Bearer xyz")
      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer Bearer xyz"
    end

    @tag bhv: "authbearer010"
    test "reads the token from the environment when none is passed" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      System.put_env(name, "from-env")
      on_exit(fn -> System.delete_env(name) end)

      auth = BearerAuthenticator.new("https://api.example.com", nil)
      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer from-env"

      System.put_env(name, "changed")
      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer from-env"

      explicit = BearerAuthenticator.new("https://api.example.com", "xyz")
      assert BearerAuthenticator.auth_headers(explicit)["Authorization"] == "Bearer xyz"
    end

    @tag bhv: "auth038"
    test "a passed token provider is used even when the environment holds a token" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      System.put_env(name, "from-env")
      on_exit(fn -> System.delete_env(name) end)

      auth = BearerAuthenticator.new("https://api.example.com", fn -> "from-provider" end)
      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer from-provider"
    end

    @tag bhv: "authbearer018"
    test "an explicit token wins over the environment" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      System.put_env(name, "env-token")
      on_exit(fn -> System.delete_env(name) end)

      auth = BearerAuthenticator.new("https://api.example.com", "explicit-token")
      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer explicit-token"
    end

    @tag bhv: "authscheme011"
    test "an empty environment variable of a second bearer scheme counts as unset and fails naming it" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      on_exit(fn -> System.delete_env(name) end)
      message = "Missing the credential 'token': pass it, or set the environment variable #{name}"

      System.put_env(name, "")

      assert_raise ArgumentError, message, fn ->
        BearerAuthenticator.new("https://api.example.com", nil)
      end
    end

    @tag bhv: "lifecycle013"
    test "fails when the client is built with no token and no variable" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      on_exit(fn -> System.delete_env(name) end)
      message = "Missing the credential 'token': pass it, or set the environment variable #{name}"

      System.put_env(name, "")

      assert_raise ArgumentError, message, fn ->
        BearerAuthenticator.new("https://api.example.com", nil)
      end

      System.delete_env(name)

      assert_raise ArgumentError, message, fn ->
        BearerAuthenticator.new("https://api.example.com", nil)
      end
    end

    @tag bhv: "authbearer010"
    test "a client built without a token reads it from the environment" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      System.put_env(name, "env-token")
      on_exit(fn -> System.delete_env(name) end)

      auth = BearerAuthenticator.new("https://api.example.com", nil)

      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer env-token"
    end

    @tag bhv: "lifecycle016"
    test "with token fails when no token provider or environment variable gives one" do
      auth =
        BearerAuthenticator.new("https://api.example.com", fn -> raise "token provider failed" end)

      assert_raise RuntimeError, "token provider failed", fn ->
        BearerAuthenticator.auth_headers(auth)
      end
    end

    @tag bhv: "authbearer014"
    test "token provider is called for every request" do
      {:ok, counter} = Agent.start_link(fn -> 0 end)

      provider = fn ->
        "t" <> Integer.to_string(Agent.get_and_update(counter, fn n -> {n + 1, n + 1} end))
      end

      auth = BearerAuthenticator.new("https://api.example.com", provider)

      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer t1"
      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer t2"
      refute inspect(auth) =~ "#Function"
    end

    @tag bhv: "authbearer002"
    test "a provider result is validated like a fixed token" do
      auth = BearerAuthenticator.new("https://api.example.com", fn -> "" end)

      assert_raise ArgumentError, ~r/Bearer token must not be empty/, fn ->
        BearerAuthenticator.auth_headers(auth)
      end
    end

    # authenticator-secret-in-default-string-repr: the token must never
    # appear in the authenticator's default Inspect representation.
    @tag bhv: "authbearer013"
    test "the redacted repr shows the host and masks the token" do
      auth = BearerAuthenticator.new("https://api.example.com", "super-secret-token")

      assert inspect(auth) =~ ~s(host: "https://api.example.com")
      refute inspect(auth) =~ "super-secret-token"
    end

    @tag bhv: "authbearer001"
    test "the bearer authenticator names itself with the token masked" do
      auth = BearerAuthenticator.new("https://api.example.com", "super-secret-token")

      assert inspect(auth) =~ "PetstoreClient.Auth.BearerAuthenticator"
      refute inspect(auth) =~ "super-secret-token"
    end

    @tag bhv: "authbearer006"
    test "generated scheme wrapper emits a bearer header and masks the token" do
      wrapper =
        PetstoreClient.Auth.PetStoreBearerAuthenticator.new("https://api.example.com", "xyz")

      assert BearerAuthenticator.auth_headers(wrapper) == %{"Authorization" => "Bearer xyz"}
      refute inspect(wrapper) =~ "xyz"

      assert_raise ArgumentError, fn ->
        PetstoreClient.Auth.PetStoreBearerAuthenticator.new("https://api.example.com", "")
      end
    end

    @tag bhv: "authbearer019"
    test "an empty environment token counts as unset and construction fails naming the variable" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      System.put_env(name, "")
      on_exit(fn -> System.delete_env(name) end)

      assert_raise ArgumentError, ~r/#{name}/, fn ->
        BearerAuthenticator.new("https://api.example.com", nil)
      end
    end

    @tag bhv: "authbearer029"
    test "a bearer token with an inner space or tab is sent as it is" do
      auth = BearerAuthenticator.new("https://api.example.com", "abc def\tghi")

      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer abc def\tghi"
    end

    @tag bhv: "authbearer022"
    test "a bearer authenticator rejects a non ASCII token at construction" do
      error =
        assert_raise ArgumentError, fn ->
          BearerAuthenticator.new("https://api.example.com", "ñoño")
        end

      assert error.message ==
               "Bearer token must contain only printable ASCII characters (RFC 7230 §3.2.6)"
    end

    @tag bhv: "authbearer025"
    test "the environment variable is read once at construction" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      System.put_env(name, "first")
      on_exit(fn -> System.delete_env(name) end)

      auth = BearerAuthenticator.new("https://api.example.com", nil)
      System.put_env(name, "second")

      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer first"
    end

    @tag bhv: "authbearer011"
    test "the string form of the bearer authenticator masks the token" do
      auth = BearerAuthenticator.new("https://api.example.com", "super-secret-token")

      refute inspect(auth) =~ "super-secret-token"
      assert inspect(auth) =~ "api.example.com"
      assert inspect(auth) =~ ~s(token: "***")
    end

    @tag bhv: "auth003"
    test "an empty or unset environment variable counts as no value" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      on_exit(fn -> System.delete_env(name) end)
      System.put_env(name, "")

      auth = BearerAuthenticator.new("https://api.example.com", "explicit-token")
      assert BearerAuthenticator.auth_headers(auth)["Authorization"] == "Bearer explicit-token"

      assert_raise ArgumentError,
                   "Missing the credential 'token': pass it, or set the environment variable #{name}",
                   fn -> BearerAuthenticator.new("https://api.example.com", nil) end
    end

    @tag bhv: "auth007"
    test "an authenticator reads only the environment variables it is told to read" do
      own = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      other = "SWAGGER_PETSTORE_OPEN_API_3_0_UNRELATED_AUTH007"
      System.delete_env(own)
      System.put_env(other, "not-a-token")
      on_exit(fn -> System.delete_env(other) end)

      assert_raise ArgumentError, ~r/Missing the credential 'token'/, fn ->
        BearerAuthenticator.new("https://api.example.com", nil)
      end
    end

    @tag bhv: "auth018"
    test "a secret passed to an authenticator never appears in a stack trace error message or dump" do
      secret = "abc\r\nsecret-token-018"

      try do
        BearerAuthenticator.new("https://api.example.com", secret)
      rescue
        error in ArgumentError ->
          refute Exception.message(error) =~ "secret-token-018"
          refute Exception.format(:error, error, __STACKTRACE__) =~ "secret-token-018"
      else
        _ -> flunk("a token with a CR/LF must be rejected at construction")
      end
    end

    @tag bhv: "auth022"
    test "an explicit argument wins over the token provider which wins over the environment" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      on_exit(fn -> System.delete_env(name) end)
      System.put_env(name, "from-env")

      explicit = BearerAuthenticator.new("https://api.example.com", "explicit")
      assert BearerAuthenticator.auth_headers(explicit)["Authorization"] == "Bearer explicit"

      from_env = BearerAuthenticator.new("https://api.example.com", nil)
      assert BearerAuthenticator.auth_headers(from_env)["Authorization"] == "Bearer from-env"

      provider = BearerAuthenticator.new("https://api.example.com", fn -> "from-provider" end)
      assert BearerAuthenticator.auth_headers(provider)["Authorization"] == "Bearer from-provider"
    end

    @tag bhv: "config025"
    test "an empty base URL or token environment value counts as unset and fails naming it" do
      name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
      on_exit(fn -> System.delete_env(name) end)
      System.put_env(name, "")

      assert_raise ArgumentError,
                   "Missing the credential 'token': pass it, or set the environment variable #{name}",
                   fn -> BearerAuthenticator.new("https://api.example.com", nil) end
    end
  end
end
