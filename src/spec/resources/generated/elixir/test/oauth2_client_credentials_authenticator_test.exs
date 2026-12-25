defmodule PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticatorTest do
  use ExUnit.Case, async: true

  defmodule FakeApiClient do
    defstruct [:agent]

    def new(responses) do
      {:ok, agent} =
        Agent.start_link(fn ->
          %{responses: responses, last_url: nil, last_body: nil, last_headers: nil}
        end)

      %__MODULE__{agent: agent}
    end

    def send_request(%__MODULE__{agent: agent}, _method, url, headers, body) do
      Agent.get_and_update(agent, fn state ->
        [response | rest] = state.responses

        new_state = %{
          state
          | responses: rest,
            last_url: url,
            last_body: body,
            last_headers: headers
        }

        {response, new_state}
      end)
    end

    def last_url(%__MODULE__{agent: agent}), do: Agent.get(agent, & &1.last_url)
    def last_body(%__MODULE__{agent: agent}), do: Agent.get(agent, & &1.last_body)
    def last_headers(%__MODULE__{agent: agent}), do: Agent.get(agent, & &1.last_headers)
  end

  defp create_authenticator do
    PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
      "https://api.example.com",
      "my-client-id",
      "my-client-secret",
      "https://auth.example.com/token",
      ["read", "write"]
    )
  end

  describe "OAuth2ClientCredentialsAuthenticator" do
    @tag bhv: "auth004"
    test "an authenticator with no credential source is refused at construction" do
      id = "SWAGGER_PETSTORE_OPEN_API_3_0_CLIENT_ID"
      secret = "SWAGGER_PETSTORE_OPEN_API_3_0_CLIENT_SECRET"

      on_exit(fn ->
        System.delete_env(id)
        System.delete_env(secret)
      end)

      System.put_env(id, "env-client")
      System.put_env(secret, "env-secret")

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
          "https://api.example.com",
          nil,
          nil,
          "https://auth.example.com/token",
          []
        )

      assert auth.client_id == "env-client"
      assert auth.client_secret == "env-secret"

      explicit =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
          "https://api.example.com",
          "my-client-id",
          nil,
          "https://auth.example.com/token",
          []
        )

      assert explicit.client_id == "my-client-id"

      System.put_env(secret, "")

      assert_raise ArgumentError,
                   "Missing the credential 'client_secret': pass it, or set the environment variable #{secret}",
                   fn ->
                     PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
                       "https://api.example.com",
                       "my-client-id",
                       nil,
                       "https://auth.example.com/token",
                       []
                     )
                   end
    end

    # The authenticator generated for the spec's client credentials scheme
    # carries the scopes the spec declares for that flow.
    @tag bhv: "authscheme013"
    test "an empty client credentials environment variable counts as unset and fails naming it" do
      id = "SWAGGER_PETSTORE_OPEN_API_3_0_CLIENT_ID"
      secret = "SWAGGER_PETSTORE_OPEN_API_3_0_CLIENT_SECRET"

      on_exit(fn ->
        System.delete_env(id)
        System.delete_env(secret)
      end)

      System.put_env(id, "env-client")
      System.put_env(secret, "")

      assert_raise ArgumentError,
                   "Missing the credential 'client_secret': pass it, or set the environment variable #{secret}",
                   fn ->
                     PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
                       "https://api.example.com",
                       nil,
                       nil,
                       "https://auth.example.com/token",
                       []
                     )
                   end
    end

    @tag bhv: "langelixir017"
    test "a scheme authenticator keeps the scopes the spec declares" do
      auth =
        PetstoreClient.Auth.OAuth.MachineAuthClientCredentialsAuthenticator.new(
          "https://api.example.com",
          "my-client-id",
          "my-client-secret"
        )

      assert auth.scopes |> Enum.map(&(&1 |> String.split(":") |> List.last())) |> Enum.sort() ==
               ["read", "write"]
    end

    @tag bhv: "authoauthtwoclientcred009"
    test "scheme wrapper sends the spec scopes to the spec token url" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 3600})
          }
        ])

      auth =
        PetstoreClient.Auth.OAuth.MachineAuthClientCredentialsAuthenticator.new(
          "https://api.example.com",
          "my-client-id",
          "my-client-secret"
        )

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      assert auth.scopes != []

      assert URI.decode_query(FakeApiClient.last_body(fake_client))["scope"] ==
               Enum.join(auth.scopes, " ")
    end

    @tag bhv: "authoauthtwoclientcred010"
    test "sends client credentials grant type" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 3600})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      last_body = FakeApiClient.last_body(fake_client)
      assert String.contains?(last_body, "grant_type=client_credentials")
    end

    @tag bhv: "authoauthtwoclientcred011"
    test "the token request carries the client id and client secret" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 3600})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      last_body = FakeApiClient.last_body(fake_client)
      assert String.contains?(last_body, "client_id=my-client-id")
      assert String.contains?(last_body, "client_secret=my-client-secret")
    end

    @tag bhv: "authoauthtwoclientcred016"
    test "the client credentials token request body uses a fixed parameter order" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 3600})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      assert FakeApiClient.last_body(fake_client) ==
               "grant_type=client_credentials&client_id=my-client-id&client_secret=my-client-secret&scope=read+write"
    end

    @tag bhv: "authoauthtwoclientcred013"
    test "the token request sends the configured scopes" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 3600})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      last_body = FakeApiClient.last_body(fake_client)
      assert String.contains?(last_body, "scope=read+write")
    end

    @tag bhv: "misc198"
    test "a new client credentials grant without expires in clears the expiry of the previous token" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 0})
          },
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok2"})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)
      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)
      headers = PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      assert headers["Authorization"] == "Bearer tok2"
    end

    @tag bhv: "authoauthtwoclientcred008"
    test "the access token is returned as a bearer authorization header" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok-abc", "expires_in" => 3600})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      headers = PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      assert headers["Authorization"] == "Bearer tok-abc"
    end

    @tag bhv: "authoauthtwoclientcred012"
    test "sends request to token url" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 3600})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      assert FakeApiClient.last_url(fake_client) == "https://auth.example.com/token"
    end

    @tag bhv: "authoauthtwoauthcode014"
    test "the authenticator reports the host it was configured with" do
      auth = create_authenticator()

      assert PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.host(auth) ==
               "https://api.example.com"
    end

    @tag bhv: "authoauthtwoclientcred015"
    test "token fetch error is surfaced not swallowed" do
      # oauth-cc-authheaders-error-swallow: a failed client-credentials token
      # exchange must surface to the caller as a raised error — NOT be
      # swallowed into an empty header map that would send the API request
      # unauthenticated and produce a confusing downstream 401.
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 401,
            body: Jason.encode!(%{"error" => "invalid_client"})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      assert_raise PetstoreClient.Errors.OAuth2ServerException, fn ->
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)
      end
    end

    @tag bhv: "authoauthtwoclientcred003"
    test "a fetched token is reused across calls" do
      # The token manager caches the access token until expiry, so two
      # consecutive header requests reuse the same token and issue only a
      # single token request. Only one response is queued; a second token
      # fetch would fail to match `[response | rest]` on an empty list and
      # raise, proving single-flight.
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "cached-cc-token", "expires_in" => 3600})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      headers1 = PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)
      headers2 = PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      assert headers1["Authorization"] == "Bearer cached-cc-token"
      assert headers2["Authorization"] == "Bearer cached-cc-token"
    end

    @tag bhv: "authscopes001"
    test "one token is requested and cached per scope set" do
      # Three responses are queued: a fourth token request would raise.
      fake_client =
        FakeApiClient.new(
          for token <- ["read", "write-read", "base"] do
            %PetstoreClient.ApiHttpResponse{
              status_code: 200,
              body: Jason.encode!(%{"access_token" => token, "expires_in" => 3600})
            }
          end
        )

      module = PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator

      auth =
        module.new(
          "https://api.example.com",
          "my-client",
          "cs",
          "https://auth.example.com/token",
          ["base"]
        )

      auth = module.set_api_client(auth, fake_client)

      tokens =
        for scopes <- [["read"], ["write", "read"], ["read"], ["read", "write"], ["base"], []] do
          auth
          |> module.with_scopes(scopes)
          |> module.auth_headers()
          |> Map.fetch!("Authorization")
        end

      assert tokens == [
               "Bearer read",
               "Bearer write-read",
               "Bearer read",
               "Bearer write-read",
               "Bearer base",
               "Bearer base"
             ]
    end

    @tag bhv: "authoauthtwoclientcred002"
    test "basic auth url encodes client id and secret" do
      # Gap R: RFC 6749 §2.3.1 — when using client_secret_basic, both
      # client_id and client_secret MUST be application/x-www-form-
      # urlencoded BEFORE being joined with ':' and base64-encoded.
      # Verifies a client_id with `+` and a secret with `&` are encoded
      # (not raw) before the colon-join + base64.
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "at", "expires_in" => 3600})
          }
        ])

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
          "https://api.example.com",
          "id+with/special",
          "secret&with=stuff",
          "https://auth.example.com/token",
          ["read"],
          client_auth_method: :basic
        )

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      headers = FakeApiClient.last_headers(fake_client)
      auth_header = headers["Authorization"]
      assert auth_header != nil
      assert String.starts_with?(auth_header, "Basic ")
      encoded = String.slice(auth_header, String.length("Basic ")..-1//1)
      decoded = Base.decode64!(encoded)
      # Expected: form-urlencoded id ':' form-urlencoded secret
      assert decoded == "id%2Bwith%2Fspecial:secret%26with%3Dstuff"
    end

    # RFC 3986 unreserved characters (including ~) stay literal; the others in
    # the sub-delimiter set that URL encoders often miss are percent-encoded.
    @tag bhv: "authoauthtwoclientcred006"
    test "the token request body keeps tilde literal and percent encodes reserved punctuation" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "at", "expires_in" => 3600})
          }
        ])

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
          "https://api.example.com",
          "id~*!'()",
          "secret~*!'()",
          "https://auth.example.com/token",
          ["read"]
        )

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      last_body = FakeApiClient.last_body(fake_client)
      assert String.contains?(last_body, "client_id=id~%2A%21%27%28%29")
      assert String.contains?(last_body, "client_secret=secret~%2A%21%27%28%29")
    end

    @tag bhv: "authoauthtwoclientcred001"
    test "basic auth keeps the unreserved tilde literal and percent encodes reserved punctuation" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "at", "expires_in" => 3600})
          }
        ])

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
          "https://api.example.com",
          "id~*!'()",
          "secret~*!'()",
          "https://auth.example.com/token",
          ["read"],
          client_auth_method: :basic
        )

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      "Basic " <> encoded = FakeApiClient.last_headers(fake_client)["Authorization"]
      assert Base.decode64!(encoded) == "id~%2A%21%27%28%29:secret~%2A%21%27%28%29"
    end

    @tag bhv: "authoauthtwoclientcred005"
    test "invalidate access token drops the cached token so the next call fetches a new one" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 3600})
          },
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok2", "expires_in" => 3600})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      assert PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)[
               "Authorization"
             ] ==
               "Bearer tok1"

      assert PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)[
               "Authorization"
             ] ==
               "Bearer tok1"

      assert PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.invalidate_access_token(
               auth
             ) == :ok

      assert PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)[
               "Authorization"
             ] ==
               "Bearer tok2"
    end

    @tag bhv: "authbasic006"
    test "the string form of the authenticator masks its secret" do
      auth = create_authenticator()

      refute inspect(auth) =~ "my-client-secret"
      assert inspect(auth) =~ ~s(client_secret: "***")

      saved = %PetstoreClient.Auth.OAuth.OAuth2Token{
        access_token: PetstoreClient.SecretString.new("access-secret"),
        refresh_token: PetstoreClient.SecretString.new("refresh-secret")
      }

      auth
      |> PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_token_params(%{
        "assertion" => "param-secret"
      })
      |> PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.restore_token(saved)

      state = :sys.get_state(auth.token_manager)
      assert state.access_token == "access-secret"
      assert inspect(state) =~ "OAuth2TokenManager"
      refute inspect(state) =~ "-secret"
    end

    @tag bhv: "authoauthtwoauthcode025"
    test "the redacted repr shows the non secret fields" do
      shown = create_authenticator() |> inspect()

      assert shown =~ ~s(host: "https://api.example.com")
      assert shown =~ ~s(client_id: "my-client-id")
      assert shown =~ ~s(token_url: "https://auth.example.com/token")
    end

    @tag bhv: "misc063"
    test "a per scheme wrapper sends its token request to the token URL its security scheme declares" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 3600})
          }
        ])

      auth =
        PetstoreClient.Auth.OAuth.MachineAuthClientCredentialsAuthenticator.new(
          "https://api.example.com",
          "my-client-id",
          "my-client-secret"
        )

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      assert FakeApiClient.last_url(fake_client) == "https://auth.example.com/oauth/token"
    end

    @tag bhv: "auth001"
    test "a synchronous header call on a credential that needs an async step raises an error" do
      auth = create_authenticator()

      assert_raise RuntimeError, ~r/ApiClient has not been injected/, fn ->
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)
      end
    end

    @tag bhv: "auth050"
    test "the client credentials grant posts the declared scopes joined by a plus to the token URL" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: Jason.encode!(%{"access_token" => "tok1", "expires_in" => 3600})
          }
        ])

      auth = create_authenticator()

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          auth,
          fake_client
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)

      assert FakeApiClient.last_url(fake_client) == "https://auth.example.com/token"

      assert String.contains?(
               FakeApiClient.last_body(fake_client),
               "grant_type=client_credentials"
             )

      assert String.contains?(FakeApiClient.last_body(fake_client), "scope=read+write")
    end

    @tag bhv: "authoauthtwoclientcred950"
    test "the client credentials authenticator sends its token parameters hands its token to the listener and revokes it with its own client authentication" do
      fake_client =
        FakeApiClient.new([
          %PetstoreClient.ApiHttpResponse{
            status_code: 200,
            body: ~s({"access_token":"tok1","expires_in":3600})
          },
          %PetstoreClient.ApiHttpResponse{status_code: 200, body: ""}
        ])

      test_pid = self()

      auth =
        %{create_authenticator() | client_auth_method: :basic}
        |> PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_api_client(
          fake_client
        )
        |> PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_token_params(%{
          "audience" => "a"
        })
        |> PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_token_listener(
          &send(test_pid, {:saved, PetstoreClient.SecretString.expose(&1.access_token)})
        )

      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.auth_headers(auth)
      assert_received {:saved, "tok1"}
      assert String.ends_with?(FakeApiClient.last_body(fake_client), "&audience=a")

      assert PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.revoke_token(
               auth,
               "https://auth.example.com/revoke"
             ) == :ok

      assert FakeApiClient.last_url(fake_client) == "https://auth.example.com/revoke"
      assert FakeApiClient.last_body(fake_client) == "token=tok1&token_type_hint=access_token"

      assert FakeApiClient.last_headers(fake_client)["Authorization"] ==
               "Basic " <> Base.encode64("my-client-id:my-client-secret")
    end

    @tag bhv: "authintegration950"
    test "an error of the token listener on the renewal after a 401 reaches the caller" do
      {:ok, tokens} = Agent.start_link(fn -> 0 end)

      adapter = fn request ->
        response =
          if request.url.path == "/token" do
            number = Agent.get_and_update(tokens, &{&1 + 1, &1 + 1})
            Req.Response.new(status: 200, body: ~s({"access_token":"tok#{number}"}))
          else
            Req.Response.new(status: 401, body: "")
          end

        {request, response}
      end

      auth =
        PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
          "http://request.invalid",
          "id",
          "sec",
          "http://request.invalid/token",
          []
        )
        |> PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.set_token_listener(
          fn token ->
            if PetstoreClient.SecretString.expose(token.access_token) == "tok2",
              do: raise("the disk is full")
          end
        )

      transport = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
      client = PetstoreClient.Client.new(auth, transport)

      assert_raise RuntimeError, "the disk is full", fn ->
        PetstoreClient.Client.request(client, :get, "/v1/things")
      end
    end
  end
end
