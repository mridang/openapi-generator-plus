defmodule PetstoreClient.SchemeAuthenticatorTest do
  use ExUnit.Case, async: false

  @host "https://api.example.com"

  # The authenticator of each security scheme and, for each credential it takes,
  # the argument name and the environment variable it falls back to.
  @schemes [
    {PetstoreClient.Auth.PetStoreBasicAuthenticator,
     [
       {"username", "SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME"},
       {"password", "SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD"}
     ]},
    {PetstoreClient.Auth.AdminBasicAuthenticator,
     [
       {"username", "SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME"},
       {"password", "SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD"}
     ]},
    {PetstoreClient.Auth.ArchiveDigestAuthenticator,
     [
       {"username", "SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME"},
       {"password", "SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD"}
     ]},
    {PetstoreClient.Auth.PetStoreBearerAuthenticator,
     [{"token", "SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN"}]},
    {PetstoreClient.Auth.ServiceTokenAuthenticator,
     [{"token", "SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN"}]},
    {PetstoreClient.Auth.ApiKeyHeaderAuthenticator,
     [{"api_key", "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY"}]},
    {PetstoreClient.Auth.InternalApiKeyAuthenticator,
     [{"api_key", "SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY"}]},
    {PetstoreClient.Auth.ApiKeyQueryAuthenticator,
     [{"api_key", "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY"}]},
    {PetstoreClient.Auth.SessionCookieAuthenticator,
     [{"api_key", "SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY"}]},
    {PetstoreClient.Auth.ApiKeySchemeAuthenticator,
     [{"api_key", "SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY"}]},
    {PetstoreClient.Auth.OAuth.MachineAuthClientCredentialsAuthenticator,
     [
       {"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID"},
       {"client_secret", "SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET"}
     ]},
    {PetstoreClient.Auth.OAuth.LegacyAuthPasswordAuthenticator,
     [
       {"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID"},
       {"client_secret", "SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET"},
       {"username", "SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME"},
       {"password", "SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD"}
     ]},
    {PetstoreClient.Auth.OAuth.UserAuthAuthorizationCodeAuthenticator,
     [
       {"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID"},
       {"client_secret", "SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET"},
       {"redirect_uri", "SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI"}
     ]},
    {PetstoreClient.Auth.OAuth.BrowserAuthImplicitAuthenticator,
     [{"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID"}]},
    {PetstoreClient.Auth.OAuth.DeviceAuthDeviceAuthorizationAuthenticator,
     [{"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID"}]},
    {PetstoreClient.Auth.OAuth.AdoptionAuthAuthorizationCodeAuthenticator,
     [
       {"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID"},
       {"client_secret", "SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET"},
       {"redirect_uri", "SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI"}
     ]},
    {PetstoreClient.Auth.OAuth.PkceAuthAuthorizationCodeAuthenticator,
     [
       {"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID"},
       {"client_secret", "SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET"},
       {"redirect_uri", "SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI"}
     ]},
    {PetstoreClient.Auth.OAuth.AdoptionClientAuthClientCredentialsAuthenticator,
     [
       {"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID"},
       {"client_secret", "SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET"}
     ]},
    {PetstoreClient.Auth.OAuth.SsoAuthAuthenticator,
     [
       {"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID"},
       {"client_secret", "SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET"},
       {"redirect_uri", "SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI"}
     ]},
    {PetstoreClient.Auth.OAuth.PartnerAuthClientCredentialsAuthenticator,
     [
       {"client_id", "SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID"},
       {"client_secret", "SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET"}
     ]}
  ]

  # The modules of the schemes that send HTTP Basic credentials; a Digest scheme also takes a
  # username and a password but answers a challenge instead.
  Module.register_attribute(__MODULE__, :basic_modules, accumulate: true)
  @basic_modules PetstoreClient.Auth.PetStoreBasicAuthenticator
  @basic_modules PetstoreClient.Auth.AdminBasicAuthenticator

  # The basic schemes are the Basic ones whose credentials are a username and a password.
  @basic_schemes for {module, [{"username", user_env}, {"password", pass_env}]} <- @schemes,
                     module in @basic_modules,
                     do: {module, user_env, pass_env}

  @bearer_schemes for {module, [{"token", env}]} <- @schemes, do: {module, env}

  setup do
    names = for {_module, vars} <- @schemes, {_arg, env} <- vars, do: env
    saved = Map.new(names, fn name -> {name, System.get_env(name)} end)
    Enum.each(names, &System.delete_env/1)

    on_exit(fn ->
      Enum.each(saved, fn
        {name, nil} -> System.delete_env(name)
        {name, value} -> System.put_env(name, value)
      end)
    end)

    :ok
  end

  defp build(module, args), do: apply(module, :new, args)

  # An empty variable counts as unset: building the authenticator fails and names each variable.
  defp assert_empty_variables_are_named(module) do
    {^module, vars} = List.keyfind!(@schemes, module, 0)

    for {arg, env} <- vars do
      Enum.each(vars, fn {other, other_env} -> System.put_env(other_env, "from-env-" <> other) end)

      System.put_env(env, "")

      assert_raise ArgumentError, ~r/'#{arg}'.*#{env}/, fn ->
        build(module, [@host])
      end
    end
  end

  # Records the URL a discovery request is sent to, and answers with a valid document.
  defmodule DiscoveryRecorder do
    defstruct []

    def send_request(%__MODULE__{}, :get, url, _headers, nil) do
      send(self(), {:discovered, url})

      %PetstoreClient.ApiHttpResponse{
        status_code: 200,
        body:
          Jason.encode!(%{
            "issuer" => "https://auth.example.com",
            "authorization_endpoint" => "https://auth.example.com/authorize",
            "token_endpoint" => "https://auth.example.com/token"
          })
      }
    end
  end

  @tag bhv: "authoidc012"
  test "generated scheme wrapper discovers from its spec url and sends the open id scope" do
    for {module, vars} <- @schemes do
      auth = build(module, [@host | Enum.map(vars, fn {arg, _env} -> "explicit-" <> arg end)])

      case auth do
        %{__struct__: PetstoreClient.Auth.OAuth.OpenIdConnectAuthenticator} ->
          authenticator =
            PetstoreClient.Auth.OAuth.OpenIdConnectAuthenticator.set_api_client(
              auth,
              %DiscoveryRecorder{}
            )

          url =
            PetstoreClient.Auth.OAuth.OpenIdConnectAuthenticator.build_authorization_url(
              authenticator
            )

          assert_received {:discovered, discovered_url}
          assert discovered_url == auth.openid_connect_url
          assert url =~ "scope=openid"

        _other ->
          :ok
      end
    end
  end

  defp field_text(auth, name) do
    case Map.fetch!(auth, String.to_atom(name)) do
      %{__struct__: PetstoreClient.SecretString} = secret ->
        PetstoreClient.SecretString.expose(secret)

      value ->
        value
    end
  end

  # Runs the body once per scheme with a clean environment; the scheme is named in any failure.
  defp each_scheme(fun) do
    for {module, vars} <- @schemes do
      Enum.each(@schemes, fn {_m, vs} ->
        Enum.each(vs, fn {_a, env} -> System.delete_env(env) end)
      end)

      try do
        fun.(module, vars)
      rescue
        error in [ExUnit.AssertionError] ->
          reraise %{error | message: "#{inspect(module)}: " <> error.message}, __STACKTRACE__
      end
    end
  end

  @tag bhv: "authscheme001"
  test "a scheme reads its own credential variables from the environment" do
    each_scheme(fn module, vars ->
      Enum.each(vars, fn {arg, env} -> System.put_env(env, "from-env-" <> arg) end)

      auth = build(module, [@host])

      for {arg, _env} <- vars do
        assert field_text(auth, arg) == "from-env-" <> arg
      end
    end)
  end

  @tag bhv: "authscheme009"
  test "a credential passed explicitly wins over its environment variable" do
    each_scheme(fn module, vars ->
      Enum.each(vars, fn {arg, env} -> System.put_env(env, "from-env-" <> arg) end)
      [{first, _env} | rest] = vars

      auth = build(module, [@host, "explicit-" <> first | Enum.map(rest, fn _ -> nil end)])

      assert field_text(auth, first) == "explicit-" <> first

      for {arg, _env} <- rest do
        assert field_text(auth, arg) == "from-env-" <> arg
      end
    end)
  end

  @tag bhv: "authscheme010"
  test "an empty bearer scheme environment variable counts as unset and fails naming it" do
    each_scheme(fn module, vars ->
      [{_arg, env} | _] = vars
      System.put_env(env, "")

      error = assert_raise ArgumentError, fn -> build(module, [@host]) end

      assert Exception.message(error) =~ env
    end)
  end

  @tag bhv: "authscheme002"
  test "explicit arguments need no environment" do
    each_scheme(fn module, vars ->
      args = Enum.map(vars, fn {arg, _env} -> "explicit-" <> arg end)

      auth = build(module, [@host | args])

      for {arg, _env} <- vars do
        assert field_text(auth, arg) == "explicit-" <> arg
      end
    end)
  end

  @tag bhv: "lifecycle025"
  test "reads the environment once when the authenticator is built" do
    each_scheme(fn module, vars ->
      Enum.each(vars, fn {arg, env} -> System.put_env(env, "first-" <> arg) end)

      auth = build(module, [@host])
      Enum.each(vars, fn {arg, env} -> System.put_env(env, "second-" <> arg) end)

      for {arg, _env} <- vars do
        assert field_text(auth, arg) == "first-" <> arg
      end
    end)
  end

  @tag bhv: "langelixir044"
  test "a credential found in no source raises an error that names its variable" do
    each_scheme(fn module, vars ->
      for {arg, env} <- vars do
        Enum.each(vars, fn {other, other_env} ->
          System.put_env(other_env, "from-env-" <> other)
        end)

        System.delete_env(env)

        assert_raise ArgumentError, ~r/'#{arg}'.*#{env}/, fn ->
          build(module, [@host])
        end
      end
    end)
  end

  @tag bhv: "authbasic012"
  test "an empty variable counts as unset" do
    each_scheme(fn module, vars ->
      for {arg, env} <- vars do
        Enum.each(vars, fn {other, other_env} ->
          System.put_env(other_env, "from-env-" <> other)
        end)

        System.put_env(env, "")

        assert_raise ArgumentError, ~r/'#{arg}'.*#{env}/, fn ->
          build(module, [@host])
        end
      end
    end)
  end

  @tag bhv: "misc073"
  test "the client provides a generated wrapper class for every security scheme the spec declares" do
    for module <- [
          PetstoreClient.Auth.PetStoreBasicAuthenticator,
          PetstoreClient.Auth.AdminBasicAuthenticator,
          PetstoreClient.Auth.ArchiveDigestAuthenticator,
          PetstoreClient.Auth.PetStoreBearerAuthenticator,
          PetstoreClient.Auth.ServiceTokenAuthenticator,
          PetstoreClient.Auth.ApiKeyHeaderAuthenticator,
          PetstoreClient.Auth.InternalApiKeyAuthenticator,
          PetstoreClient.Auth.ApiKeyQueryAuthenticator,
          PetstoreClient.Auth.SessionCookieAuthenticator,
          PetstoreClient.Auth.ApiKeySchemeAuthenticator,
          PetstoreClient.Auth.OAuth.MachineAuthClientCredentialsAuthenticator,
          PetstoreClient.Auth.OAuth.LegacyAuthPasswordAuthenticator,
          PetstoreClient.Auth.OAuth.UserAuthAuthorizationCodeAuthenticator,
          PetstoreClient.Auth.OAuth.BrowserAuthImplicitAuthenticator,
          PetstoreClient.Auth.OAuth.DeviceAuthDeviceAuthorizationAuthenticator,
          PetstoreClient.Auth.OAuth.AdoptionAuthAuthorizationCodeAuthenticator,
          PetstoreClient.Auth.OAuth.PkceAuthAuthorizationCodeAuthenticator,
          PetstoreClient.Auth.OAuth.AdoptionClientAuthClientCredentialsAuthenticator,
          PetstoreClient.Auth.OAuth.SsoAuthAuthenticator,
          PetstoreClient.Auth.OAuth.PartnerAuthClientCredentialsAuthenticator
        ] do
      assert Code.ensure_loaded?(module)
    end
  end

  @tag bhv: "authscheme003"
  test "a scheme authenticator fails at construction naming its variable when it is empty" do
    Enum.each(@schemes, fn {module, _vars} -> assert_empty_variables_are_named(module) end)
  end

  @tag bhv: "authscheme004"
  test "an empty environment variable for the admin basic scheme counts as unset" do
    assert_empty_variables_are_named(PetstoreClient.Auth.AdminBasicAuthenticator)
  end

  @tag bhv: "authscheme005"
  test "an empty environment variable for the API key header scheme counts as unset" do
    assert_empty_variables_are_named(PetstoreClient.Auth.ApiKeyHeaderAuthenticator)
  end

  @tag bhv: "authscheme006"
  test "an empty environment variable for the API key query scheme counts as unset" do
    assert_empty_variables_are_named(PetstoreClient.Auth.ApiKeyQueryAuthenticator)
  end

  @tag bhv: "authscheme007"
  test "an empty environment variable for the session cookie scheme counts as unset" do
    assert_empty_variables_are_named(PetstoreClient.Auth.SessionCookieAuthenticator)
  end

  @tag bhv: "authscheme008"
  test "an empty environment variable for the sso auth scheme counts as unset" do
    assert_empty_variables_are_named(PetstoreClient.Auth.OAuth.SsoAuthAuthenticator)
  end

  @tag bhv: "authscheme013"
  test "an empty client credentials environment variable counts as unset and fails naming it" do
    assert_empty_variables_are_named(
      PetstoreClient.Auth.OAuth.MachineAuthClientCredentialsAuthenticator
    )
  end

  @tag bhv: "authscheme014"
  test "an empty password scheme environment variable counts as unset and fails naming it" do
    assert_empty_variables_are_named(PetstoreClient.Auth.OAuth.LegacyAuthPasswordAuthenticator)
  end

  @tag bhv: "authscheme015"
  test "an empty authorization code environment variable counts as unset and fails naming it" do
    assert_empty_variables_are_named(
      PetstoreClient.Auth.OAuth.UserAuthAuthorizationCodeAuthenticator
    )
  end

  @tag bhv: "authscheme016"
  test "an empty implicit scheme environment variable counts as unset and fails naming it" do
    assert_empty_variables_are_named(PetstoreClient.Auth.OAuth.BrowserAuthImplicitAuthenticator)
  end

  # The variables a generic authenticator once fell back to are set, and are not read.
  @tag bhv: "langelixir130"
  test "a generic OAuth 2 authenticator requires its credentials and reads no environment variable" do
    names = [
      "SWAGGER_PETSTORE_OPEN_API_3_0_CLIENT_ID",
      "SWAGGER_PETSTORE_OPEN_API_3_0_CLIENT_SECRET",
      "SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME",
      "SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD"
    ]

    saved = Map.new(names, fn name -> {name, System.get_env(name)} end)

    on_exit(fn ->
      Enum.each(saved, fn
        {name, nil} -> System.delete_env(name)
        {name, value} -> System.put_env(name, value)
      end)
    end)

    Enum.each(names, &System.put_env(&1, "from-env"))
    url = "https://auth.example.com"

    calls = [
      {"client_id", PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator,
       [@host, nil, "secret", url, []]},
      {"client_secret", PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator,
       [@host, "id", nil, url, []]},
      {"username", PetstoreClient.Auth.OAuth.OAuth2PasswordAuthenticator,
       [@host, "id", "secret", url, nil, "pass", []]},
      {"password", PetstoreClient.Auth.OAuth.OAuth2PasswordAuthenticator,
       [@host, "id", "secret", url, "user", nil, []]},
      {"client_id", PetstoreClient.Auth.OAuth.OAuth2AuthorizationCodeAuthenticator,
       [@host, nil, "secret", url, url, url, []]},
      {"client_id", PetstoreClient.Auth.OAuth.OAuth2ImplicitAuthenticator, [@host, nil, url, []]},
      {"client_id", PetstoreClient.Auth.OAuth.OAuth2DeviceAuthorizationAuthenticator,
       [@host, nil, url, url, []]},
      {"client_id", PetstoreClient.Auth.OAuth.OpenIdConnectAuthenticator,
       [@host, url, nil, "secret", url, []]}
    ]

    for {field, module, args} <- calls do
      assert_raise ArgumentError,
                   "Missing the credential '#{field}': pass it as an argument",
                   fn ->
                     build(module, args)
                   end
    end
  end

  @tag bhv: "authscheme700"
  test "a scheme that declares a metadata URL exposes it as a constant on its wrapper" do
    assert PetstoreClient.Auth.OAuth.MachineAuthClientCredentialsAuthenticator.metadata_url() ==
             "https://auth.example.com/.well-known/oauth-authorization-server"
  end

  describe "generated basic scheme wrappers" do
    @tag bhv: "authbasic019"
    test "generated basic scheme wrappers emit the same Basic header as the base authenticator" do
      refute @basic_schemes == []

      for {module, user_env, pass_env} <- @basic_schemes do
        System.put_env(user_env, "from-env-user")
        System.put_env(pass_env, "from-env-pass")

        wrapper = apply(module, :new, [@host])
        base = PetstoreClient.Auth.BasicAuthenticator.new(@host, "from-env-user", "from-env-pass")

        assert PetstoreClient.Auth.BasicAuthenticator.auth_headers(wrapper) ==
                 PetstoreClient.Auth.BasicAuthenticator.auth_headers(base)
      end
    end

    @tag bhv: "authbasic002"
    test "generated scheme wrapper emits a basic header and masks the password" do
      refute @basic_schemes == []

      for {module, user_env, pass_env} <- @basic_schemes do
        System.put_env(user_env, "from-env-user")
        System.put_env(pass_env, "from-env-pass")

        auth = apply(module, :new, [@host])
        expected = "Basic " <> Base.encode64("from-env-user:from-env-pass")

        assert PetstoreClient.Auth.BasicAuthenticator.auth_headers(auth)["Authorization"] ==
                 expected

        refute inspect(auth) =~ "from-env-pass"
      end
    end
  end

  describe "generated bearer scheme wrappers" do
    @tag bhv: "authbearer023"
    test "generated bearer scheme wrappers emit a Bearer header and keep their own name" do
      refute @bearer_schemes == []

      for {module, env} <- @bearer_schemes do
        System.put_env(env, "from-env-token")

        wrapper = apply(module, :new, [@host])

        assert PetstoreClient.Auth.BearerAuthenticator.auth_headers(wrapper) ==
                 %{"Authorization" => "Bearer from-env-token"}
      end
    end
  end
end
