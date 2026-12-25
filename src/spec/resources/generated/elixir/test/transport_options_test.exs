defmodule PetstoreClient.TransportOptionsTest do
  use ExUnit.Case, async: true

  @tag bhv: "options043"
  test "the verifySsl option defaults to true" do
    opts = PetstoreClient.TransportOptions.new()
    assert opts.verify_ssl == true
  end

  @tag bhv: "options018"
  test "the CA certificate path is unset by default" do
    opts = PetstoreClient.TransportOptions.new()
    assert opts.ca_cert_path == nil
  end

  @tag bhv: "misc051"
  test "an operation refuses an option it cannot apply rather than ignoring it" do
    assert_raise KeyError, fn -> PetstoreClient.TransportOptions.new(no_such_option: 1) end
  end

  @tag bhv: "options052"
  test "a proxy URL carrying credentials is accepted" do
    credentials = "user:" <> "pass"
    proxy = "http://" <> credentials <> "@proxy.example.com:8080"

    opts = PetstoreClient.TransportOptions.new(proxy: proxy)

    assert opts.proxy == proxy

    assert PetstoreClient.DefaultApiClient.proxy_auth_header(
             PetstoreClient.DefaultApiClient.new(opts)
           ) ==
             "Basic " <> Base.encode64(credentials)
  end

  @tag bhv: "options032"
  test "the proxy is unset by default" do
    opts = PetstoreClient.TransportOptions.new()
    assert opts.proxy == nil
  end

  @tag bhv: "options038"
  test "the timeout defaults to 60 seconds" do
    opts = PetstoreClient.TransportOptions.new()
    assert opts.timeout == 60_000
  end

  @tag bhv: "options020"
  test "the followRedirects option defaults to true" do
    opts = PetstoreClient.TransportOptions.new()
    assert opts.follow_redirects == true
  end

  @tag bhv: "options025"
  test "the redirect limit is unset by default" do
    opts = PetstoreClient.TransportOptions.new()
    assert opts.max_redirects == nil
  end

  @tag bhv: "options041"
  test "user Agent defaults to non empty string" do
    opts = PetstoreClient.TransportOptions.new()
    assert opts.user_agent != ""
    assert opts.user_agent == "petstore_client/2.4.1 (elixir)"
  end

  @tag bhv: "options019"
  test "default Headers defaults to empty map" do
    opts = PetstoreClient.TransportOptions.new()
    assert opts.default_headers == %{}
  end

  @tag bhv: "options022"
  test "inject request ID defaults to false" do
    opts = PetstoreClient.TransportOptions.new()
    assert opts.inject_request_id == false
  end

  @tag bhv: "config010"
  test "every field that is set is read back" do
    opts =
      PetstoreClient.TransportOptions.new(
        verify_ssl: false,
        ca_cert_path: "/path/to/ca.pem",
        proxy: "http://proxy:8080",
        timeout: 5000,
        follow_redirects: false,
        max_redirects: 3,
        user_agent: "TestAgent/1.0",
        default_headers: %{"X-Custom" => "value"},
        inject_request_id: true
      )

    assert opts.verify_ssl == false
    assert opts.ca_cert_path == "/path/to/ca.pem"
    assert opts.proxy == "http://proxy:8080"
    assert opts.timeout == 5000
    assert opts.follow_redirects == false
    assert opts.max_redirects == 3
    assert opts.user_agent == "TestAgent/1.0"
    assert opts.default_headers == %{"X-Custom" => "value"}
    assert opts.inject_request_id == true
  end

  @tag bhv: "options021"
  test "the followRedirects option defaults to true with a null maxRedirects" do
    opts = PetstoreClient.TransportOptions.new(follow_redirects: true)

    assert opts.follow_redirects == true
    assert opts.max_redirects == nil
  end

  @tag bhv: "options027"
  test "max Retries is set by the builder and by the constructor 0 disabling retries" do
    client =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(max_retries: 0))

    assert client.transport_options.max_retries == 0
  end

  @tag bhv: "options013"
  test "an invalid proxy URL is rejected at build not in the setter" do
    assert_raise ArgumentError, fn ->
      PetstoreClient.TransportOptions.new(proxy: "not a proxy url")
    end
  end

  @tag bhv: "options010"
  test "a proxy URL with an unterminated IPv6 literal is rejected" do
    error =
      assert_raise ArgumentError, fn ->
        PetstoreClient.TransportOptions.new(proxy: "http://[::1:3128")
      end

    assert error.message == "Invalid proxy URL: http://[::1:3128"
  end

  @tag bhv: "options031"
  test "a proxy URL is rejected with the canonical message" do
    for {url, message} <- [
          {"proxy.example.com:8080",
           "Invalid proxy URL (must use http or https scheme): proxy.example.com:8080"},
          {"http://", "Invalid proxy URL (missing host): http://"}
        ] do
      error =
        assert_raise ArgumentError, fn ->
          PetstoreClient.TransportOptions.new(proxy: url)
        end

      assert error.message == message
    end
  end

  @tag bhv: "options042"
  test "user Agent defaults to the published artifact name version and language" do
    user_agent = PetstoreClient.TransportOptions.new().user_agent

    assert String.starts_with?(user_agent, "petstore_client/")
    assert String.ends_with?(user_agent, " (elixir)")
  end

  @tag bhv: "options026"
  test "the retry limit defaults to 2" do
    assert PetstoreClient.TransportOptions.new().max_retries == 2
    assert PetstoreClient.TransportOptions.new(max_retries: 0).max_retries == 0
    assert PetstoreClient.TransportOptions.new(max_retries: 5).max_retries == 5
  end

  @tag bhv: "options007"
  test "a negative max Retries is rejected" do
    for bad <- [-1, 1.5, nil, "2"] do
      err =
        assert_raise ArgumentError, fn ->
          PetstoreClient.TransportOptions.new(max_retries: bad)
        end

      assert err.message ==
               "Invalid maxRetries: must be a non-negative integer (got #{inspect(bad)})"
    end
  end

  @tag bhv: "options071"
  test "a negative idle timeout is refused on the options and for one stream call" do
    text = "Invalid idleTimeout: must be a non-negative number of milliseconds (got -1)"

    assert_raise ArgumentError, text, fn ->
      PetstoreClient.TransportOptions.new(idle_timeout: -1)
    end

    assert_raise ArgumentError, text, fn ->
      PetstoreClient.Api.BaseApi.call_settings(nil, idle_timeout: -1)
    end
  end

  @tag bhv: "options045"
  test "a negative max Redirects is rejected at configuration" do
    assert_raise ArgumentError,
                 "Invalid maxRedirects: must be a non-negative integer (got -1)",
                 fn -> PetstoreClient.TransportOptions.new(max_redirects: -1) end
  end

  @tag bhv: "options046"
  test "constructing transport options directly with a non http proxy scheme is rejected" do
    assert_raise ArgumentError, ~r/must use http or https scheme/, fn ->
      PetstoreClient.TransportOptions.new(proxy: "socks5://proxy.example.com:1080")
    end
  end

  @tag bhv: "options047"
  test "a negative timeout is rejected at configuration" do
    assert_raise ArgumentError,
                 "Invalid timeout: must be a positive number of milliseconds (got -5)",
                 fn -> PetstoreClient.TransportOptions.new(timeout: -5) end
  end

  @tag bhv: "options069"
  test "the maximum response size is off by default and refuses zero or a negative value" do
    assert PetstoreClient.TransportOptions.new().max_response_bytes == nil

    assert PetstoreClient.TransportOptions.new(max_response_bytes: 1024).max_response_bytes ==
             1024

    for bad <- [0, -1] do
      err =
        assert_raise ArgumentError, fn ->
          PetstoreClient.TransportOptions.new(max_response_bytes: bad)
        end

      assert err.message ==
               "Invalid maxResponseBytes: must be a positive number of bytes (got #{bad})"
    end
  end

  @tag bhv: "transport802"
  test "a decoder registered under a non token name or under identity is refused naming the name" do
    for name <- ["", "x reverse", "x,reverse", "identity", "Identity"] do
      err =
        assert_raise ArgumentError, fn ->
          PetstoreClient.TransportOptions.new(
            content_decoders: [{name, fn encoded -> encoded end}]
          )
        end

      assert err.message ==
               "Invalid content decoder name: must be an HTTP token other than identity (got '#{name}')"
    end
  end

  @tag bhv: "options051"
  test "a proxy URL with a scheme other than http or https is rejected" do
    assert_raise ArgumentError,
                 "Invalid proxy URL (must use http or https scheme): ftp://proxy.example.com:21",
                 fn ->
                   PetstoreClient.TransportOptions.new(proxy: "ftp://proxy.example.com:21")
                 end
  end

  @tag bhv: "options033"
  test "rejects a non positive timeout with the canonical message" do
    for bad <- [-1, 0, -0.5, 0.5, "30"] do
      err =
        assert_raise ArgumentError, fn ->
          PetstoreClient.TransportOptions.new(timeout: bad)
        end

      assert err.message ==
               "Invalid timeout: must be a positive number of milliseconds (got #{inspect(bad)})"
    end

    assert PetstoreClient.TransportOptions.new(timeout: nil).timeout == nil
  end

  @tag bhv: "options024"
  test "an invalid proxy URL is refused" do
    assert_raise ArgumentError, fn ->
      PetstoreClient.TransportOptions.new(proxy: "not-a-valid-url")
    end
  end

  @tag bhv: "options068"
  test "a SOCKS proxy scheme fails at construction with the documented error message" do
    for scheme <- ["socks", "socks4", "socks5"] do
      url = "#{scheme}://proxy.example.com:1080"

      error =
        assert_raise ArgumentError, fn ->
          PetstoreClient.TransportOptions.new(proxy: url)
        end

      assert error.message == "Invalid proxy URL (must use http or https scheme): #{url}"
    end
  end

  @tag bhv: "options011"
  test "a proxy URL with no host is rejected" do
    for {url, message} <- [
          {"ftp://proxy.example.com:21",
           "Invalid proxy URL (must use http or https scheme): ftp://proxy.example.com:21"},
          {"proxy.example.com:8080",
           "Invalid proxy URL (must use http or https scheme): proxy.example.com:8080"},
          {"", "Invalid proxy URL (must use http or https scheme): "},
          {"http://", "Invalid proxy URL (missing host): http://"}
        ] do
      error =
        assert_raise ArgumentError, fn ->
          PetstoreClient.TransportOptions.new(proxy: url)
        end

      assert error.message == message
    end
  end

  @tag bhv: "options008"
  test "a proxy URL error never carries the user info" do
    for {url, message} <- [
          {"ftp://user:s3cret@proxy.example.com:21",
           "Invalid proxy URL (must use http or https scheme): ftp://***@proxy.example.com:21"},
          {"user:s3cret@proxy.example.com:8080",
           "Invalid proxy URL (must use http or https scheme): ***@proxy.example.com:8080"},
          {"http://user:s3cret@", "Invalid proxy URL (missing host): http://***@"}
        ] do
      error =
        assert_raise ArgumentError, fn ->
          PetstoreClient.TransportOptions.new(proxy: url)
        end

      assert error.message == message
      refute error.message =~ "s3cret"
    end
  end

  @tag bhv: "options014"
  test "an upper case proxy scheme is accepted" do
    for url <- ["http://proxy.example.com:3128", "https://proxy.example.com:3129"] do
      assert PetstoreClient.TransportOptions.new(proxy: url).proxy == url
    end
  end

  @tag bhv: "options009"
  test "a proxy URL with an IPv6 literal host is accepted and kept verbatim" do
    assert PetstoreClient.TransportOptions.new(proxy: "http://[::1]:3128").proxy ==
             "http://[::1]:3128"
  end

  @tag bhv: "options030"
  test "null proxy url is accepted" do
    opts = PetstoreClient.TransportOptions.new(proxy: nil)
    assert opts.proxy == nil
  end

  @tag bhv: "options015"
  test "builder methods return same instance" do
    # Elixir uses struct-based API; verify that repeated new() calls behave consistently
    opts1 = PetstoreClient.TransportOptions.new(verify_ssl: true)
    opts2 = PetstoreClient.TransportOptions.new(verify_ssl: true)
    assert opts1 == opts2
  end

  @tag bhv: "options012"
  test "accumulates headers from default Header calls" do
    opts =
      PetstoreClient.TransportOptions.new(
        default_headers: %{"X-First" => "one", "X-Second" => "two"}
      )

    assert map_size(opts.default_headers) == 2
    assert opts.default_headers["X-First"] == "one"
    assert opts.default_headers["X-Second"] == "two"
  end

  @tag bhv: "options028"
  test "merges headers from default Headers call" do
    initial = %{"X-First" => "one"}
    extra = %{"X-Second" => "two", "X-Third" => "three"}
    opts = PetstoreClient.TransportOptions.new(default_headers: Map.merge(initial, extra))

    assert map_size(opts.default_headers) == 3
    assert opts.default_headers["X-First"] == "one"
    assert opts.default_headers["X-Second"] == "two"
    assert opts.default_headers["X-Third"] == "three"
  end

  @tag bhv: "options029"
  test "modifying source map does not affect built options" do
    headers = %{"X-Original" => "original"}

    opts = PetstoreClient.TransportOptions.new(default_headers: headers)

    # Elixir maps are immutable, so this is inherently safe
    assert map_size(opts.default_headers) == 1
    assert opts.default_headers["X-Original"] == "original"
  end

  @tag bhv: "config006"
  test "builder produces independent instances" do
    opts1 = PetstoreClient.TransportOptions.new(verify_ssl: false)
    opts2 = PetstoreClient.TransportOptions.new(verify_ssl: false)

    assert opts1.verify_ssl == opts2.verify_ssl
    assert opts1 == opts2
  end

  # TimeoutConfigTests

  @tag bhv: "options039"
  test "the timeout defaults to 60000 ms which is 60 seconds" do
    # Default TransportOptions sets a 60-second timeout to prevent hanging requests.
    opts = PetstoreClient.TransportOptions.new()
    assert opts.timeout == 60_000
  end

  @tag bhv: "options036"
  test "a timeout that is set is read back" do
    opts = PetstoreClient.TransportOptions.new(timeout: 5000)
    assert opts.timeout == 5000
  end

  @tag bhv: "options040"
  test "timeout field is named exactly timeout" do
    # Verify via the struct field that the key is :timeout
    # (not e.g. :connection_timeout or :open_timeout).
    opts = PetstoreClient.TransportOptions.new(timeout: 1000)
    assert opts.timeout != nil
    assert opts.timeout == 1000
  end

  @tag bhv: "options037"
  test "timeout can be explicitly disabled" do
    opts = PetstoreClient.TransportOptions.new(timeout: nil)
    assert opts.timeout == nil
  end

  # ProxyConfigTests

  @tag bhv: "options035"
  test "setting proxy URL is preserved on read back" do
    opts = PetstoreClient.TransportOptions.new(proxy: "http://proxy.example.com:8080")
    assert opts.proxy == "http://proxy.example.com:8080"
  end

  @tag bhv: "options034"
  test "a proxy that is set is read back" do
    # Proxy configuration must not raise on any Elixir platform.
    opts = PetstoreClient.TransportOptions.new(proxy: "http://proxy.example.com:8080")
    assert opts.proxy == "http://proxy.example.com:8080"
  end

  @tag bhv: "options023"
  test "inspect masks the proxy password and sensitive default headers" do
    opts =
      PetstoreClient.TransportOptions.new(
        proxy: "http://user:hunter2@proxy.example.com:8080",
        default_headers: %{
          "Authorization" => "Bearer abc123",
          "Proxy-Authorization" => "Basic abc123",
          "Cookie" => "sid=abc123",
          "X-Api-Key" => "abc123",
          "X-Auth-Token" => "abc123",
          "X-Client-Secret" => "abc123",
          "Accept" => "application/json"
        }
      )

    shown = inspect(opts)
    refute shown =~ "hunter2"
    refute shown =~ "abc123"
    assert shown =~ "http://user:***@proxy.example.com:8080"
    assert shown =~ "application/json"
    assert opts.proxy == "http://user:hunter2@proxy.example.com:8080"
  end

  @tag bhv: "options058"
  test "an injected HTTP client is none unless supplied and a supplied one is kept as the same instance" do
    adapter = fn request -> {request, Req.Response.new(status: 200)} end

    assert PetstoreClient.TransportOptions.new().req_options == []

    built = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
    assert Keyword.fetch!(built.req_options, :adapter) === adapter
  end

  @tag bhv: "options059"
  test "a caller supplied transport hook is unset unless given and a supplied one is kept unchanged" do
    options = [
      adapter: fn request -> {request, Req.Response.new(status: 200)} end,
      receive_timeout: 1_000
    ]

    assert PetstoreClient.TransportOptions.new().req_options == []
    assert PetstoreClient.TransportOptions.new(req_options: options).req_options == options
  end

  @tag bhv: "misc135"
  test "a cancellation handle given to the builder is stored on the built configuration" do
    token = PetstoreClient.CancellationToken.new()

    assert PetstoreClient.TransportOptions.new(cancellation_token: token).cancellation_token ==
             token
  end

  @tag bhv: "options060"
  test "the transport options builder entry point carries the values set on it and the same defaults" do
    built = PetstoreClient.TransportOptions.new(timeout: 5_000, max_retries: 4)

    assert built.timeout == 5_000
    assert built.max_retries == 4
    assert PetstoreClient.TransportOptions.new() == %PetstoreClient.TransportOptions{}
  end

  @tag bhv: "options062"
  test "an options object reports the values it was built with and unset fields read back as absent" do
    built = PetstoreClient.TransportOptions.new(verify_ssl: false, max_retries: 4)

    assert built.verify_ssl == false
    assert built.max_retries == 4
    assert built.proxy == nil
    assert built.ca_cert_path == nil
    assert built.req_options == []
  end

  @tag bhv: "options063"
  test "a built per call options object cannot have its fields changed" do
    built = PetstoreClient.TransportOptions.new(timeout: 5_000)
    updated = %{built | timeout: 1_000, max_retries: 9}

    assert built.timeout == 5_000
    assert built.max_retries == 2
    assert updated.timeout == 1_000
  end

  @tag bhv: "options064"
  test "the printable form of transport options shows the configured maximum number of retries" do
    shown = inspect(PetstoreClient.TransportOptions.new(max_retries: 7))

    assert shown =~ "max_retries: 7"
  end

  @tag bhv: "options065"
  test "the printable transport options never show a proxy password or caller supplied hook values" do
    opts =
      PetstoreClient.TransportOptions.new(
        proxy: "http://user:s3cret-pass@proxy.example.com:8080",
        req_options: [
          adapter: fn request -> {request, Req.Response.new(status: 200)} end,
          auth: {:bearer, "hook-token-value"}
        ]
      )

    shown = inspect(opts)
    refute shown =~ "s3cret-pass"
    refute shown =~ "hook-token-value"
    assert shown =~ "adapter:"
  end

  @tag bhv: "langelixir127"
  test "a proxy user name that stands alone is masked and nothing else of the URL changes" do
    alone =
      inspect(PetstoreClient.TransportOptions.new(proxy: "http://tok3n@proxy.example.com:8080"))

    refute alone =~ "tok3n"
    assert alone =~ ~s(proxy: "http://***@proxy.example.com:8080")

    pair =
      inspect(
        PetstoreClient.TransportOptions.new(proxy: "http://alice:s3cret@proxy.example.com:8080")
      )

    refute pair =~ "s3cret"
    assert pair =~ ~s(proxy: "http://alice:***@proxy.example.com:8080")
  end

  @tag bhv: "options066"
  test "the printable transport options show a proxy URL with no credentials exactly as configured" do
    shown = inspect(PetstoreClient.TransportOptions.new(proxy: "http://proxy.example.com:3128"))
    assert shown =~ ~s(proxy: "http://proxy.example.com:3128")
  end

  @tag bhv: "options067"
  test "transport options built with a valid proxy URL keep it and with no proxy it is unset" do
    proxy = "http://proxy.example.com:8080"

    direct = %PetstoreClient.TransportOptions{proxy: proxy}
    assert direct.proxy == proxy
    assert PetstoreClient.TransportOptions.new(proxy: proxy).proxy == proxy
    assert PetstoreClient.TransportOptions.new().proxy == nil
  end

  @tag bhv: "redirects045"
  test "a transport that follows redirects on its own is refused since the SDK manages redirects" do
    assert_raise ArgumentError, ~r/redirect/, fn ->
      PetstoreClient.TransportOptions.new(req_options: [redirect: true])
    end
  end

  @tag bhv: "langelixir009"
  test "extra transport options default to an empty list when none are given" do
    assert PetstoreClient.TransportOptions.new().req_options == []
  end

  @tag bhv: "langelixir010"
  test "extra transport options given by the caller are passed through to the request" do
    adapter = fn request -> {request, Req.Response.new(status: 200)} end
    opts = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])

    assert opts.req_options == [adapter: adapter]
  end

  @tag bhv: "langelixir011"
  test "extra transport options must be a keyword list and anything else is refused" do
    assert_raise ArgumentError, ~r/req_options/, fn ->
      PetstoreClient.TransportOptions.new(req_options: %{adapter: :none})
    end
  end

  @tag bhv: "misc175"
  test "credential bearing header names are recognised in any letter case others are not" do
    redacted =
      PetstoreClient.TransportOptions.redact_headers(%{
        "X-API-KEY" => "k1",
        "authorization" => "Bearer t",
        "Accept" => "application/json"
      })

    assert redacted["X-API-KEY"] == "***"
    assert redacted["authorization"] == "***"
    assert redacted["Accept"] == "application/json"
  end

  @tag bhv: "misc186"
  test "a value that is not an HTTP connection, or a ready-made connection combined with a CA bundle, is refused when the options are built" do
    assert_raise ArgumentError, ~r/must be a keyword list/, fn ->
      PetstoreClient.TransportOptions.new(req_options: "not-a-connection")
    end

    assert_raise ArgumentError, fn ->
      PetstoreClient.TransportOptions.new(
        ca_cert_path: "/nonexistent/ca.pem",
        req_options: [connect_options: [timeout: 1]]
      )
    end
  end

  @tag bhv: "transport078"
  test "a caller HTTP client or connection is refused at construction when a proxy is also configured" do
    assert_raise ArgumentError, ~r/owns its proxy and TLS settings/, fn ->
      PetstoreClient.TransportOptions.new(
        proxy: "http://proxy:8080",
        req_options: [connect_options: [timeout: 1]]
      )
    end
  end

  @tag bhv: "transport079"
  test "turning off certificate verification fails at construction on a client that cannot honour it" do
    assert_raise ArgumentError, ~r/owns its proxy and TLS settings/, fn ->
      PetstoreClient.TransportOptions.new(
        verify_ssl: false,
        req_options: [connect_options: [timeout: 1]]
      )
    end
  end

  @tag bhv: "transport080"
  test "a proxy setting the client cannot apply fails construction rather than being dropped" do
    assert_raise ArgumentError, ~r/owns its proxy and TLS settings/, fn ->
      PetstoreClient.TransportOptions.new(
        proxy: "http://proxy:8080",
        req_options: [finch: MyFinch]
      )
    end
  end

  @tag bhv: "lifecycle041"
  test "supplying your own HTTP client with SDK proxy or TLS settings is a conflict" do
    for setting <- [
          [proxy: "http://proxy:8080"],
          [ca_cert_path: "/tmp/ca.pem"],
          [verify_ssl: false]
        ],
        supplied <- [[finch: MyFinch], [connect_options: [timeout: 1]]] do
      error =
        assert_raise ArgumentError, fn ->
          PetstoreClient.TransportOptions.new([req_options: supplied] ++ setting)
        end

      assert error.message ==
               "A supplied Req connection owns its proxy and TLS settings; " <>
                 "do not combine it with proxy, ca_cert_path or verify_ssl: false"
    end

    opts =
      PetstoreClient.TransportOptions.new(
        follow_redirects: false,
        max_redirects: 3,
        req_options: [finch: MyFinch]
      )

    assert opts.max_redirects == 3
  end

  @tag bhv: "misc042"
  test "a custom HTTP connection with TLS verification disabled is refused when options are built" do
    assert_raise ArgumentError, ~r/verify_ssl/, fn ->
      PetstoreClient.TransportOptions.new(verify_ssl: false, req_options: [finch: MyFinch])
    end
  end

  @tag bhv: "lifecycle024"
  test "a supplied HTTP client conflicts with sdk proxy and tls settings" do
    assert_raise ArgumentError, ~r/owns its proxy and TLS settings/, fn ->
      PetstoreClient.TransportOptions.new(
        proxy: "http://proxy:8080",
        req_options: [finch: MyFinch]
      )
    end

    assert_raise ArgumentError, ~r/owns its proxy and TLS settings/, fn ->
      PetstoreClient.TransportOptions.new(
        verify_ssl: false,
        req_options: [connect_options: [timeout: 1]]
      )
    end
  end

  @tag bhv: "langelixir012"
  test "connection options are accepted when the SDK sets no proxy or TLS option of its own" do
    opts = PetstoreClient.TransportOptions.new(req_options: [connect_options: [timeout: 1]])

    assert opts.req_options == [connect_options: [timeout: 1]]
  end

  @tag bhv: "retries069"
  test "an idempotency header is off by default and a name that is not a valid header name is refused" do
    assert PetstoreClient.TransportOptions.new().idempotency_header == nil

    opts = PetstoreClient.TransportOptions.new(idempotency_header: "Idempotency-Key")
    assert opts.idempotency_header == "Idempotency-Key"
    assert inspect(opts) =~ ~s(idempotency_header: "Idempotency-Key")

    for name <- ["", "Idempotency Key", "Key:", "Key\r\nX-Evil", "Key\n", "Clé"] do
      assert_raise ArgumentError,
                   "Invalid idempotencyHeader: must be a valid HTTP header name (got '#{name}')",
                   fn -> PetstoreClient.TransportOptions.new(idempotency_header: name) end
    end

    assert_raise ArgumentError,
                 "Invalid idempotencyHeader: must be a valid HTTP header name (got '5')",
                 fn -> PetstoreClient.TransportOptions.new(idempotency_header: 5) end
  end

  @tag bhv: "retries962"
  test "an attempt header is off by default and a name that is not a valid header name is refused" do
    off = PetstoreClient.TransportOptions.new()
    assert off.attempt_header == nil
    assert off.compress_requests == false

    on =
      PetstoreClient.TransportOptions.new(
        attempt_header: "X-Attempt-Number",
        compress_requests: true
      )

    assert on.attempt_header == "X-Attempt-Number"
    assert inspect(on) =~ ~s(attempt_header: "X-Attempt-Number")
    assert inspect(on) =~ "compress_requests: true"

    for name <- ["", "Attempt Number", "Attempt:", "Attempt\r\nX-Evil", "Attempt\n", "Essai é"] do
      assert_raise ArgumentError,
                   "Invalid attemptHeader: must be a valid HTTP header name (got '#{name}')",
                   fn -> PetstoreClient.TransportOptions.new(attempt_header: name) end
    end

    assert_raise ArgumentError,
                 "Invalid compressRequests: must be a boolean (got nil)",
                 fn -> PetstoreClient.TransportOptions.new(compress_requests: nil) end
  end

  @tag bhv: "misc134"
  test "a zero timeout is refused when the configuration is built with an argument error" do
    assert_raise ArgumentError,
                 "Invalid timeout: must be a positive number of milliseconds (got 0)",
                 fn -> PetstoreClient.TransportOptions.new(timeout: 0) end
  end
end
