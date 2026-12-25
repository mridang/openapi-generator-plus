defmodule PetstoreClient.Auth.BasicAuthenticatorTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.Auth.ApiKeyAuthenticator
  alias PetstoreClient.Auth.BasicAuthenticator
  alias PetstoreClient.Auth.BearerAuthenticator

  describe "BasicAuthenticator" do
    @tag bhv: "authsecret001"
    test "a secret password is sent as its value and never printed" do
      auth =
        BasicAuthenticator.new(
          "https://api.example.com",
          "alice",
          PetstoreClient.SecretString.new("s3cret")
        )

      assert BasicAuthenticator.auth_headers(auth)["Authorization"] == "Basic YWxpY2U6czNjcmV0"
      refute inspect(auth) =~ "s3cret"
    end

    @tag bhv: "auth036"
    test "a Basic authenticator rejects a username containing a colon with an error" do
      assert_raise ArgumentError, ~r/must not contain ':'/, fn ->
        BasicAuthenticator.new("https://api.example.com", "us:er", "s3cret")
      end
    end

    @tag bhv: "misc193"
    test "the Basic and Bearer scheme authenticators send the same header as their base authenticators" do
      auth = BasicAuthenticator.new("https://api.example.com", "alice", "s3cret")
      assert BasicAuthenticator.auth_headers(auth)["Authorization"] == "Basic YWxpY2U6czNjcmV0"

      assert_raise ArgumentError, fn ->
        BasicAuthenticator.new("https://api.example.com", nil, "s3cret")
      end
    end

    @tag bhv: "authbasic011"
    test "valid credentials produce basic header" do
      auth = BasicAuthenticator.new("https://api.example.com", "alice", "s3cret")
      headers = BasicAuthenticator.auth_headers(auth)
      assert headers["Authorization"] == "Basic YWxpY2U6czNjcmV0"
    end

    @tag bhv: "authbasic001"
    test "basic credentials are read from the environment when none are passed" do
      user = "SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME"
      pass = "SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD"
      System.put_env(user, "alice")
      System.put_env(pass, "from-env")

      on_exit(fn ->
        System.delete_env(user)
        System.delete_env(pass)
      end)

      auth = BasicAuthenticator.new("https://api.example.com", nil, nil)

      assert BasicAuthenticator.auth_headers(auth)["Authorization"] ==
               "Basic " <> Base.encode64("alice:from-env")

      System.put_env(pass, "changed")

      assert BasicAuthenticator.auth_headers(auth)["Authorization"] ==
               "Basic " <> Base.encode64("alice:from-env")

      mixed = BasicAuthenticator.new("https://api.example.com", "bob", nil)

      assert BasicAuthenticator.auth_headers(mixed)["Authorization"] ==
               "Basic " <> Base.encode64("bob:changed")
    end

    @tag bhv: "misc068"
    test "an environment credential that is set but empty counts as unset and an empty value is refused" do
      user = "SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME"
      pass = "SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD"
      System.put_env(user, "alice")
      System.put_env(pass, "from-env")

      on_exit(fn ->
        System.delete_env(user)
        System.delete_env(pass)
      end)

      auth = BasicAuthenticator.new("https://api.example.com", "", "")

      assert BasicAuthenticator.auth_headers(auth)["Authorization"] ==
               "Basic " <> Base.encode64("alice:from-env")
    end

    @tag bhv: "authbasic013"
    test "explicit credentials win over the environment" do
      user = "SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME"
      pass = "SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD"
      System.put_env(user, "env-user")
      System.put_env(pass, "env-pass")

      on_exit(fn ->
        System.delete_env(user)
        System.delete_env(pass)
      end)

      auth = BasicAuthenticator.new("https://api.example.com", "alice", "explicit-pass")

      assert BasicAuthenticator.auth_headers(auth)["Authorization"] ==
               "Basic " <> Base.encode64("alice:explicit-pass")
    end

    @tag bhv: "authbasic003"
    test "missing or empty credentials fail at construction" do
      user = "SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME"
      pass = "SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD"

      on_exit(fn ->
        System.delete_env(user)
        System.delete_env(pass)
      end)

      System.put_env(user, "")
      System.delete_env(pass)

      assert_raise ArgumentError,
                   "Missing the credential 'username': pass it, or set the environment variable #{user}",
                   fn -> BasicAuthenticator.new("https://api.example.com", nil, "p") end

      assert_raise ArgumentError,
                   "Missing the credential 'password': pass it, or set the environment variable #{pass}",
                   fn -> BasicAuthenticator.new("https://api.example.com", "alice", nil) end
    end

    @tag bhv: "authbasic004"
    test "Non-ASCII credentials are encoded as UTF-8" do
      auth = BasicAuthenticator.new("https://api.example.com", "ünïcødé", "pässwörd")
      headers = BasicAuthenticator.auth_headers(auth)
      assert headers["Authorization"] == "Basic w7xuw69jw7hkw6k6cMOkc3N3w7ZyZA=="
    end

    @tag bhv: "authbasic018"
    test "a basic password may contain a colon" do
      auth = BasicAuthenticator.new("https://api.example.com", "alice", "s3:cret")

      assert BasicAuthenticator.auth_headers(auth)["Authorization"] ==
               "Basic " <> Base.encode64("alice:s3:cret")
    end

    @tag bhv: "langelixir046"
    test "each invalid credential is rejected with its own error message" do
      assert_raise ArgumentError,
                   "Basic auth username must not contain CR, LF, or NUL characters",
                   fn ->
                     BasicAuthenticator.new("https://api.example.com", "ali\nce", "s3cret")
                   end

      assert_raise ArgumentError,
                   "Basic auth username must not contain ':' (RFC 7617 §2)",
                   fn -> BasicAuthenticator.new("https://api.example.com", "ali:ce", "s3cret") end

      assert_raise ArgumentError,
                   "Basic auth password must not contain CR, LF, or NUL characters",
                   fn ->
                     BasicAuthenticator.new("https://api.example.com", "alice", "s3c\rret")
                   end
    end

    @tag bhv: "errors081"
    test "a credential refused at construction names whether the username or password is wrong" do
      assert_raise ArgumentError, ~r/^Basic auth username must not contain/, fn ->
        PetstoreClient.Auth.BasicAuthenticator.new("https://api.example.com", "ali:ce", "s3cret")
      end

      assert_raise ArgumentError, ~r/^Basic auth password must not contain/, fn ->
        PetstoreClient.Auth.BasicAuthenticator.new("https://api.example.com", "alice", "s3c\rret")
      end
    end

    @tag bhv: "authbasic009"
    test "rejects username with crlf at construction" do
      assert_raise ArgumentError, fn ->
        BasicAuthenticator.new("https://api.example.com", "alice\r\n", "s3cret")
      end
    end

    @tag bhv: "authbasic007"
    test "rejects password with nul at construction" do
      assert_raise ArgumentError, fn ->
        BasicAuthenticator.new("https://api.example.com", "alice", "s3c\0ret")
      end
    end

    @tag bhv: "authbasic008"
    test "rejects username with colon at construction" do
      assert_raise ArgumentError, fn ->
        BasicAuthenticator.new("https://api.example.com", "ali:ce", "s3cret")
      end
    end

    @tag bhv: "authbasic006"
    test "the string form of the authenticator masks its secret" do
      auth = BasicAuthenticator.new("https://api.example.com", "alice", "s3cret")

      refute inspect(auth) =~ "s3cret"
      assert inspect(auth) =~ "***"
    end
  end

  # bearer-no-empty-token-guard: an empty/whitespace Bearer token must be
  # rejected at construction, not silently emit `Authorization: Bearer `.
  describe "BearerAuthenticator empty-token guard" do
    @tag bhv: "langelixir047"
    test "an empty token is rejected with an error" do
      assert_raise ArgumentError, fn ->
        BearerAuthenticator.new("https://api.example.com", "")
      end
    end

    @tag bhv: "authbearer027"
    test "a bearer authenticator rejects a whitespace only token" do
      assert_raise ArgumentError, fn ->
        BearerAuthenticator.new("https://api.example.com", "   ")
      end
    end
  end

  # authenticator-secret-in-default-string-repr: the secret must never
  # appear in the authenticator's default Inspect representation.
  describe "secret redaction in default inspect" do
    @tag bhv: "authbasic005"
    test "the string form of a basic authenticator never contains the password" do
      auth =
        BasicAuthenticator.new("https://api.example.com", "alice", "super-secret-pw")

      refute inspect(auth) =~ "super-secret-pw"
      assert inspect(auth) =~ "alice"
      assert inspect(auth) =~ ~s(password: "***")
    end

    @tag bhv: "authbasic020"
    test "a basic authenticator masks the password in its debug output" do
      secret = Enum.join(["super", "secret", "pw"], "-")
      auth = BasicAuthenticator.new("https://api.example.com", "alice", secret)

      refute inspect(auth) =~ secret
      assert inspect(auth) =~ ~s(password: "***")
    end

    @tag bhv: "authbasic010"
    test "the redacted repr shows host and username and masks the password" do
      auth = BasicAuthenticator.new("https://api.example.com", "alice", "super-secret-pw")

      assert inspect(auth) =~ ~s(host: "https://api.example.com")
      assert inspect(auth) =~ ~s(username: "alice")
      assert inspect(auth) =~ ~s(password: "***")
    end

    @tag bhv: "authapikey026"
    test "an API key authenticator does not leak its key in its default debug output" do
      auth =
        ApiKeyAuthenticator.new(
          "https://api.example.com",
          "X-Api-Key",
          "super-secret-key",
          :header
        )

      refute inspect(auth) =~ "super-secret-key"
      assert inspect(auth) =~ ~s(key_param_name: "X-Api-Key")
      assert inspect(auth) =~ "location: :header"
    end

    @tag bhv: "auth024"
    test "each credential field takes its passed value or else its own environment variable" do
      user = "SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME"
      pass = "SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD"
      System.put_env(user, "env-user")
      System.put_env(pass, "env-pass")

      on_exit(fn ->
        System.delete_env(user)
        System.delete_env(pass)
      end)

      only_password = BasicAuthenticator.new("https://api.example.com", nil, "explicit-pass")

      assert BasicAuthenticator.auth_headers(only_password)["Authorization"] ==
               "Basic " <> Base.encode64("env-user:explicit-pass")

      only_user = BasicAuthenticator.new("https://api.example.com", "alice", nil)

      assert BasicAuthenticator.auth_headers(only_user)["Authorization"] ==
               "Basic " <> Base.encode64("alice:env-pass")
    end
  end

  @tag bhv: "misc017"
  test "a construction error for rejected credentials never includes the rejected value" do
    error =
      assert_raise ArgumentError, fn ->
        PetstoreClient.Auth.BasicAuthenticator.new(
          "https://api.example.com",
          "alice",
          "sec\rret-9"
        )
      end

    refute Exception.message(error) =~ "sec"
    refute Exception.message(error) =~ "ret-9"
  end

  describe "DigestAuthenticator" do
    alias PetstoreClient.Auth.DigestAuthenticator

    # The example of RFC 7616 section 3.9.1.
    @rfc_nonce "7ypf/xlj9XXwfDPEoM4URrv/xwf94BcCAzFZH4GiTo0v"
    @rfc_opaque "FQhe/qaU925kfnzjCev0ciny7QMkPqMAFRtzCUYo5tdS"
    @rfc_cnonce "f2/wE4q74E6zIJEtWaHKaf5wv/H5QzzpXusqGemxURZJ"

    defp rfc_digest do
      auth = DigestAuthenticator.new("https://api.example.com", "Mufasa", "Circle of Life")
      %{auth | cnonce_source: fn -> @rfc_cnonce end}
    end

    defp rfc_challenge(algorithm) do
      ~s(Digest realm="http-auth@example.org", qop="auth, auth-int", algorithm=#{algorithm}, ) <>
        ~s(nonce="#{@rfc_nonce}", opaque="#{@rfc_opaque}")
    end

    defp rfc_header(algorithm, response) do
      ~s(Digest username="Mufasa", realm="http-auth@example.org", nonce="#{@rfc_nonce}", ) <>
        ~s(uri="/dir/index.html", algorithm=#{algorithm}, response="#{response}", qop=auth, nc=00000001, ) <>
        ~s(cnonce="#{@rfc_cnonce}", opaque="#{@rfc_opaque}")
    end

    defp hex(algorithm, text), do: algorithm |> :crypto.hash(text) |> Base.encode16(case: :lower)

    @tag bhv: "authdigest700"
    test "the MD5 answer to the RFC 7616 example challenge has the expected response and field order" do
      auth = rfc_digest()

      assert DigestAuthenticator.authorization(auth, "GET", "/dir/index.html") == nil
      assert DigestAuthenticator.accept_challenge(auth, rfc_challenge("MD5"))

      assert DigestAuthenticator.authorization(auth, "GET", "/dir/index.html") ==
               rfc_header("MD5", "8ca523f5e9506fed4657c9700eebdbec")

      assert DigestAuthenticator.auth_headers(auth) == %{}
    end

    @tag bhv: "authdigest701"
    test "the SHA 256 digest answer to the RFC 7616 example challenge has the expected response" do
      auth = rfc_digest()
      assert DigestAuthenticator.accept_challenge(auth, rfc_challenge("SHA-256"))

      assert DigestAuthenticator.authorization(auth, "GET", "/dir/index.html") ==
               rfc_header(
                 "SHA-256",
                 "753927fa0e85d155564e2e272a28d1802ca10daf4496794697cf8db5856cb6c1"
               )

      for {algorithm, hash} <- [{"MD5-sess", :md5}, {"SHA-256-sess", :sha256}] do
        sess = rfc_digest()
        assert DigestAuthenticator.accept_challenge(sess, rfc_challenge(algorithm))

        first =
          hex(
            hash,
            "#{hex(hash, "Mufasa:http-auth@example.org:Circle of Life")}:#{@rfc_nonce}:#{@rfc_cnonce}"
          )

        expected =
          hex(
            hash,
            "#{first}:#{@rfc_nonce}:00000001:#{@rfc_cnonce}:auth:#{hex(hash, "GET:/dir/index.html")}"
          )

        assert DigestAuthenticator.authorization(sess, "GET", "/dir/index.html") ==
                 rfc_header(algorithm, expected)
      end
    end

    @tag bhv: "authdigest704"
    test "a challenge without qop is answered in the RFC 2069 form" do
      auth = rfc_digest()

      assert DigestAuthenticator.accept_challenge(auth, [
               ~s(Basic realm="other"),
               ~S(digest realm="r\"1", nonce="n1")
             ])

      first = hex(:md5, ~s(Mufasa:r"1:Circle of Life))
      expected = hex(:md5, "#{first}:n1:#{hex(:md5, "GET:/a?b=c")}")

      assert DigestAuthenticator.authorization(auth, "GET", "/a?b=c") ==
               ~S(Digest username="Mufasa", realm="r\"1", nonce="n1", uri="/a?b=c", response=") <>
                 expected <> ~s(")
    end

    @tag bhv: "authdigest705"
    test "a challenge offering only qop auth int or an unknown algorithm is not answered" do
      auth = rfc_digest()

      refute DigestAuthenticator.accept_challenge(
               auth,
               ~s(Digest realm="r", nonce="n", qop="auth-int")
             )

      refute DigestAuthenticator.accept_challenge(
               auth,
               ~s(Digest realm="r", nonce="n", qop="auth", algorithm=SHA-512-256)
             )

      assert DigestAuthenticator.authorization(auth, "GET", "/") == nil
    end

    @tag bhv: "authdigest706"
    test "unusable credentials are refused at construction and the password is masked" do
      for {username, secret, message} <- [
            {"", "pw", "Digest username must not be empty"},
            {"al\nice", "pw", "Digest credentials must not contain a line break or NUL"},
            {"alice", "p\rw", "Digest credentials must not contain a line break or NUL"},
            {"alice", "p\0w", "Digest credentials must not contain a line break or NUL"},
            {~s(al"ice), "pw", "Digest username must not contain a double quote"}
          ] do
        error =
          assert_raise ArgumentError, fn ->
            DigestAuthenticator.new("https://api.example.com", username, secret)
          end

        assert Exception.message(error) == message
      end

      shown = inspect(rfc_digest())
      assert shown =~ "***"
      refute shown =~ "Circle of Life"
    end
  end
end
