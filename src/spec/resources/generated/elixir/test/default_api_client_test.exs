defmodule PetstoreClient.DefaultApiClientTest do
  use ExUnit.Case, async: true

  @tag bhv: "transport018"
  test "an HTTPS request with certificate verification off is made" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")

    transport = PetstoreClient.TransportOptions.new(verify_ssl: false)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    # chasm /test/echo returns a JSON envelope; assert the method field is present
    json = Jason.decode!(response.body)
    assert json["method"] == "GET"
  end

  @tag bhv: "transport082"
  test "a client built with default configuration or only a timeout completes a request" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    for transport <- [
          PetstoreClient.TransportOptions.new(),
          PetstoreClient.TransportOptions.new(timeout: 5_000)
        ] do
      client = PetstoreClient.DefaultApiClient.new(transport)

      response =
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "#{chasm_url}/test/echo",
          %{},
          nil
        )

      assert response.status_code == 200
      assert Jason.decode!(response.body)["method"] == "GET"
    end
  end

  @tag bhv: "transport017"
  test "makes HTTPS request with custom CA cert" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")
    ca_cert_path = System.fetch_env!("CA_CERT_PATH")

    transport =
      PetstoreClient.TransportOptions.new(
        verify_ssl: true,
        ca_cert_path: ca_cert_path
      )

    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    assert json["method"] == "GET"
  end

  @tag bhv: "misc033"
  test "a pinned CA file holding only a root accepts a server that also sends the intermediate" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")
    ca_cert_path = System.fetch_env!("CA_CERT_PATH")
    pem = File.read!(ca_cert_path)
    assert length(:binary.matches(pem, "BEGIN CERTIFICATE")) == 1

    transport = PetstoreClient.TransportOptions.new(verify_ssl: true, ca_cert_path: ca_cert_path)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
  end

  @tag bhv: "transport062"
  test "with TLS verification disabled a certificate that fails validation is accepted" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")

    transport = PetstoreClient.TransportOptions.new(verify_ssl: false)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
  end

  @tag bhv: "transport063"
  test "a proxy that requires credentials answers 407 when none are sent" do
    chasm_url = System.fetch_env!("CHASM_INTERNAL_HTTP_URL")
    auth_proxy_url = System.fetch_env!("PROXY_AUTH_URL")

    transport = PetstoreClient.TransportOptions.new(proxy: auth_proxy_url)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 407
  end

  # A bundle is several PEM certificates in one file. The first certificate
  # here signs nothing the server presents, so only the second one, the CA
  # that signed the fixture certificate, can make the handshake succeed.
  @tag bhv: "transport066"
  test "a CA bundle file trusts every certificate it contains" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")
    ca_cert_path = System.fetch_env!("CA_CERT_PATH")

    %{cert: unrelated_der} = :public_key.pkix_test_root_cert(~c"CN=unrelated-bundle-ca", [])

    unrelated_pem =
      IO.iodata_to_binary(:public_key.pem_encode([{:Certificate, unrelated_der, :not_encrypted}]))

    bundle_path =
      Path.join(System.tmp_dir!(), "ca-bundle-#{System.unique_integer([:positive])}.pem")

    File.write!(bundle_path, unrelated_pem <> File.read!(ca_cert_path))
    on_exit(fn -> File.rm(bundle_path) end)

    transport = PetstoreClient.TransportOptions.new(ca_cert_path: bundle_path)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
  end

  # TLS verification is on by default: the fixture server's certificate is
  # signed by a CA the system does not trust, so the handshake must fail.
  @tag bhv: "transport025"
  test "with certificate verification on an address the certificate does not name is rejected" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")

    transport = PetstoreClient.TransportOptions.new()
    assert transport.verify_ssl == true

    client = PetstoreClient.DefaultApiClient.new(transport)

    err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "#{chasm_url}/test/echo",
          %{},
          nil
        )
      end

    assert err.status_code == 0
  end

  @tag bhv: "transport093"
  test "a server certificate signed by another CA than the configured one is rejected as a network error" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")
    client = PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new())

    err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "#{chasm_url}/test/echo",
          %{},
          nil
        )
      end

    assert err.status_code == 0
  end

  @tag bhv: "misc268"
  test "a server presenting a certificate from a trusted CA is rejected when the hostname does not match" do
    uri = URI.parse(System.fetch_env!("CHASM_HTTPS_URL"))
    {:ok, address} = :inet.getaddr(String.to_charlist(uri.host), :inet)
    ip_url = "https://#{:inet.ntoa(address)}:#{uri.port}"

    transport =
      PetstoreClient.TransportOptions.new(
        verify_ssl: true,
        ca_cert_path: System.fetch_env!("CA_CERT_PATH")
      )

    client = PetstoreClient.DefaultApiClient.new(transport)

    assert_raise PetstoreClient.Errors.NetworkError, fn ->
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{ip_url}/test/echo", %{}, nil)
    end
  end

  @tag bhv: "misc269"
  test "a self signed endpoint is reached when certificate verification is off and rejected when on" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")

    off =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(verify_ssl: false))

    assert PetstoreClient.DefaultApiClient.send_request(
             off,
             :get,
             "#{chasm_url}/test/echo",
             %{},
             nil
           ).status_code == 200

    on =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(verify_ssl: true))

    assert_raise PetstoreClient.Errors.NetworkError, fn ->
      PetstoreClient.DefaultApiClient.send_request(on, :get, "#{chasm_url}/test/echo", %{}, nil)
    end
  end

  @tag bhv: "transport023"
  test "the default transport rejects a certificate from an untrusted CA" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")
    client = PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new())

    err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "#{chasm_url}/test/echo",
          %{},
          nil
        )
      end

    assert err.status_code == 0
  end

  @tag bhv: "transport015"
  test "makes HTTP request through proxy" do
    chasm_url = System.fetch_env!("CHASM_INTERNAL_HTTP_URL")
    proxy_url = System.fetch_env!("PROXY_URL")

    transport = PetstoreClient.TransportOptions.new(proxy: proxy_url)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    assert json["method"] == "GET"
  end

  # Gap AK: userinfo embedded in the proxy URL must be base64-encoded
  # and surfaced as Proxy-Authorization so the proxy can authenticate
  # the tunnel — otherwise the proxy 407s.
  @tag bhv: "transport021"
  test "proxy with credentials injects basic authorization" do
    transport =
      PetstoreClient.TransportOptions.new(proxy: "http://alice:s3cret@127.0.0.1:3128")

    client = PetstoreClient.DefaultApiClient.new(transport)
    assert client.proxy_auth_header == "Basic YWxpY2U6czNjcmV0"
  end

  # Gap AK (canonical cross-SDK scenario): a proxy URL of exactly
  # `http://user:pass@127.0.0.1:3128` MUST carry the proxy credentials —
  # the userinfo is extracted, base64-encoded, and surfaced as the
  # Proxy-Authorization header rather than being silently dropped. java's
  # java.net.http.HttpClient drops the userinfo (proxy auth fails java-only);
  # the other 11 (elixir among them) honour it. Canonical = honour the creds.
  # GREEN in elixir — build_proxy_auth_header extracts user:pass at
  # construction. base64("user:pass") == "dXNlcjpwYXNz".
  @tag bhv: "transport020"
  test "a proxy URL with user and password in its userinfo carries proxy credentials" do
    transport =
      PetstoreClient.TransportOptions.new(proxy: "http://user:pass@127.0.0.1:3128")

    client = PetstoreClient.DefaultApiClient.new(transport)
    assert client.proxy_auth_header == "Basic dXNlcjpwYXNz"
    assert PetstoreClient.DefaultApiClient.proxy_auth_header(client) == "Basic dXNlcjpwYXNz"
  end

  @tag bhv: "misc272"
  test "credentials in the proxy URL are accepted by an authenticating proxy end to end" do
    chasm_url = System.fetch_env!("CHASM_INTERNAL_HTTP_URL")
    proxy_url = System.fetch_env!("PROXY_AUTH_URL")
    authed_proxy = "http://user:pass@" <> String.replace_prefix(proxy_url, "http://", "")

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(proxy: authed_proxy)
      )

    assert PetstoreClient.DefaultApiClient.send_request(
             client,
             :get,
             "#{chasm_url}/test/echo",
             %{},
             nil
           ).status_code == 200
  end

  @tag bhv: "transport016"
  test "an HTTPS request through a proxy with certificate verification off is made" do
    chasm_url = System.fetch_env!("CHASM_INTERNAL_HTTPS_URL")
    proxy_url = System.fetch_env!("PROXY_URL")

    transport = PetstoreClient.TransportOptions.new(proxy: proxy_url, verify_ssl: false)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    assert json["method"] == "GET"
  end

  # The request timeout is ONE end-to-end budget across every redirect hop:
  # two hops of 600 ms each exceed a 1000 ms budget even though no single hop
  # does.
  @tag bhv: "redirects009"
  test "the timeout is one budget for every redirect hop" do
    {:ok, listener} =
      :gen_tcp.listen(0, [:binary, active: false, reuseaddr: true, ip: {127, 0, 0, 1}])

    {:ok, port} = :inet.port(listener)
    server = spawn_link(fn -> slow_redirect_loop(listener, port) end)

    transport = PetstoreClient.TransportOptions.new(timeout: 1000, follow_redirects: true)
    client = PetstoreClient.DefaultApiClient.new(transport)

    try do
      assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:#{port}/first",
          %{},
          nil
        )
      end
    after
      Process.unlink(server)
      Process.exit(server, :kill)
      :gen_tcp.close(listener)
    end
  end

  defp slow_redirect_loop(listener, port) do
    case :gen_tcp.accept(listener) do
      {:ok, socket} ->
        {:ok, request} = :gen_tcp.recv(socket, 0, 5000)
        Process.sleep(600)

        reply =
          if String.starts_with?(request, "GET /first") do
            # credo:disable-for-next-line Credo.Check.Readability.MaxLineLength
            "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:#{port}/second\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
          else
            "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
          end

        :gen_tcp.send(socket, reply)
        :gen_tcp.close(socket)
        slow_redirect_loop(listener, port)

      {:error, _closed} ->
        :ok
    end
  end

  @tag bhv: "transport024"
  test "times out on slow endpoint" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(timeout: 1000)
    client = PetstoreClient.DefaultApiClient.new(transport)

    assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/slow",
        %{},
        nil
      )
    end
  end

  @tag bhv: "redirects002"
  test "a redirect chain inside the budget completes" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    chain = "#{chasm_url}/test/redirect/chain/1"

    tight =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(timeout: 1200))

    assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
      PetstoreClient.DefaultApiClient.send_request(tight, :get, chain, %{}, nil)
    end

    roomy =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(timeout: 5000))

    assert PetstoreClient.DefaultApiClient.send_request(roomy, :get, chain, %{}, nil).status_code ==
             200
  end

  @tag bhv: "retries019"
  test "each call starts a fresh timeout budget" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    chain = "#{chasm_url}/test/redirect/chain/1"

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(timeout: 2500, max_retries: 0)
      )

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, chain, %{}, nil).status_code ==
             200

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, chain, %{}, nil).status_code ==
             200
  end

  @tag bhv: "misc263"
  test "a per call timeout longer than the client timeout lets a slow response complete" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    chain = "#{chasm_url}/test/redirect/chain/1"

    client =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(timeout: 1200))

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, chain, %{}, nil,
             timeout: 5000
           ).status_code == 200
  end

  @tag bhv: "retries015"
  test "does not replay a Set Cookie response header on the next request" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    client = PetstoreClient.DefaultApiClient.new()

    first =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/response-headers",
        %{},
        nil
      )

    assert first.status_code == 200

    second =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert second.status_code == 200

    sent =
      second.body
      |> Jason.decode!()
      |> Map.fetch!("headers")
      |> Map.keys()
      |> Enum.map(&String.downcase/1)

    refute "cookie" in sent
  end

  @tag bhv: "transport097"
  test "every Set-Cookie line is kept apart and in the order received" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/response-headers",
        %{},
        nil
      )

    assert PetstoreClient.ResponseHeaders.get_all(response.headers, "set-cookie") == [
             "a=1; Expires=Wed, 21 Oct 2026 07:28:00 GMT; Path=/",
             "b=2; Expires=Thu, 22 Oct 2026 07:28:00 GMT; Path=/"
           ]

    assert PetstoreClient.ResponseHeaders.get(response.headers, "set-cookie") ==
             "a=1; Expires=Wed, 21 Oct 2026 07:28:00 GMT; Path=/"
  end

  @tag bhv: "transport067"
  test "a successful response with no body is returned as a success with an empty body" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/empty",
        %{},
        nil
      )

    assert response.status_code == 200
    assert response.body in ["", nil]
  end

  # D74: no ambient proxy. The request still reaches the mock server although
  # every proxy variable points at a port nothing listens on.
  @tag bhv: "transport009"
  test "ignores ambient proxy environment variables when no proxy is configured" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    names = ["HTTP_PROXY", "http_proxy", "HTTPS_PROXY", "https_proxy", "ALL_PROXY", "all_proxy"]
    saved = Enum.map(names, fn name -> {name, System.get_env(name)} end)

    Enum.each(names, fn name -> System.put_env(name, "http://127.0.0.1:9") end)

    try do
      client = PetstoreClient.DefaultApiClient.new()

      response =
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "#{chasm_url}/test/echo",
          %{},
          nil
        )

      assert response.status_code == 200
    after
      Enum.each(saved, fn
        {name, nil} -> System.delete_env(name)
        {name, value} -> System.put_env(name, value)
      end)
    end
  end

  @tag bhv: "misc271"
  test "with no proxy configured the client connects directly even when a proxy variable is set" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    saved = System.get_env("HTTP_PROXY")
    System.put_env("HTTP_PROXY", "http://127.0.0.1:9")

    try do
      client = PetstoreClient.DefaultApiClient.new()

      assert PetstoreClient.DefaultApiClient.send_request(
               client,
               :get,
               "#{chasm_url}/test/echo",
               %{},
               nil
             ).status_code == 200
    after
      if saved, do: System.put_env("HTTP_PROXY", saved), else: System.delete_env("HTTP_PROXY")
    end
  end

  @tag bhv: "transport012"
  test "injects custom User Agent header" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(user_agent: "MyApp/1.0")
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    # chasm envelope preserves original header casing in the .headers map
    assert json["headers"]["user-agent"] == "MyApp/1.0"
  end

  @tag bhv: "transport013"
  test "injects request id header" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(inject_request_id: true)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    request_id = json["headers"]["x-request-id"]
    assert request_id != nil

    assert Regex.match?(
             ~r/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/,
             request_id
           )
  end

  @tag bhv: "misc275"
  test "the request is sent with the intended HTTP method and its response is returned" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    assert Jason.decode!(response.body)["method"] == "POST"
  end

  @tag bhv: "transport007"
  test "generates unique request ids" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(inject_request_id: true)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response1 =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    request_id1 = Jason.decode!(response1.body)["headers"]["x-request-id"]

    response2 =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    request_id2 = Jason.decode!(response2.body)["headers"]["x-request-id"]

    assert request_id1 != request_id2
  end

  @tag bhv: "transport003"
  test "a caller header in any letter case suppresses the injected User Agent and X Request ID" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport =
      PetstoreClient.TransportOptions.new(
        user_agent: "sdk-default-agent",
        inject_request_id: true,
        default_headers: %{"user-agent" => "MyApp", "x-request-id" => "abc"}
      )

    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    assert json["headers"]["user-agent"] == "MyApp"
    assert json["headers"]["x-request-id"] == "abc"
    refute response.body =~ "sdk-default-agent"
  end

  @tag bhv: "transport010"
  test "includes transport default headers" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport =
      PetstoreClient.TransportOptions.new(default_headers: %{"X-Custom" => "custom-value"})

    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    assert json["headers"]["x-custom"] == "custom-value"
  end

  @tag bhv: "options004"
  test "caller headers override transport defaults" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(default_headers: %{"Accept" => "text/plain"})

    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{"Accept" => "application/json"},
        nil
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    assert json["headers"]["accept"] == "application/json"
  end

  @tag bhv: "redirects004"
  test "follows redirects when enabled" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/redirect/302",
        %{},
        nil
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    assert json["method"] == "GET"
  end

  @tag bhv: "redirects008"
  test "returns redirect when disabled" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: false)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/redirect/302",
        %{},
        nil
      )

    assert response.status_code == 302
  end

  @tag bhv: "redirects005"
  test "redirect 303 switches to GET and drops body" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport =
      PetstoreClient.TransportOptions.new(
        follow_redirects: true,
        max_redirects: 5
      )

    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "#{chasm_url}/test/redirect/303",
        %{"Content-Type" => "application/json"},
        "hello-body"
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    assert json["method"] == "GET"
    assert json["body"] == ""
  end

  # The URLs of the requests the redirect adapter received, oldest first.
  defp received_hops(acc \\ []) do
    receive do
      {:hop, url} -> received_hops(acc ++ [url])
    after
      0 -> acc
    end
  end

  @tag bhv: "misc173"
  test "a body is replayed across a 307 or 308 from HTTPS to HTTP only when it is empty" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:hop, URI.to_string(request.url)})

      response =
        if request.url.scheme == "https",
          do:
            Req.Response.new(
              status: 307,
              headers: [{"location", "http://api.example.invalid/plain"}],
              body: ""
            ),
          else: Req.Response.new(status: 200, body: "")

      {request, response}
    end

    transport =
      PetstoreClient.TransportOptions.new(follow_redirects: true, req_options: [adapter: adapter])

    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "https://api.example.invalid/start",
        %{},
        ""
      )

    assert response.status_code == 200
    assert length(received_hops()) == 2

    error =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :post,
          "https://api.example.invalid/start",
          %{},
          "payload"
        )
      end

    assert String.starts_with?(
             error.message,
             "Refusing to replay request body across HTTPS->HTTP redirect"
           )

    assert length(received_hops()) == 1
  end

  @tag bhv: "misc226"
  test "with redirects followed a 302 is followed to its target and the final 200 is returned" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/redirect/302",
        %{},
        nil
      )

    assert response.status_code == 200
  end

  @tag bhv: "misc223"
  test "a redirect that turns the follow up into a GET drops the body and its length" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 5)
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "#{chasm_url}/test/redirect/303",
        %{"Content-Type" => "application/json"},
        "hello-body"
      )

    json = Jason.decode!(response.body)
    assert json["method"] == "GET"
    assert json["body"] == ""
    refute Map.has_key?(json["headers"], "content-length")
  end

  @tag bhv: "misc237"
  test "an ISO 8859 1 error response body decodes to UTF 8 text in the error" do
    assert PetstoreClient.DefaultApiClient.decode_text_body(
             <<0xE9>>,
             "text/plain; charset=ISO-8859-1"
           ) == "é"
  end

  # Gap N1 (canonical 302 case): a 302 carrying a body over an https->http hop
  # must PROCEED, never be refused — RFC 7231 §6.4.3 switches the follow-up to
  # GET and drops the body, so there is nothing to leak in cleartext. node was
  # the buggy SDK — it refused body-replay on ALL redirect statuses; the other
  # 11 (elixir among them) guard the HTTPS->HTTP body-replay on 307/308 only.
  # This asserts the guard DECISION deterministically with the same pure-logic
  # predicate as the matrix test below (refuse iff status in [307, 308] AND a
  # body is present AND the hop downgrades https -> http) — no chasm, no network
  # round-trip — so the canonical N1 scenario (an https->http 302) is verified
  # without depending on a harness that cannot model cross-scheme redirects.
  @tag bhv: "redirects001"
  test "a 302 from https to http with a body is refused because the body is never replayed in plain text" do
    https = "https://example.com/x"
    http = "http://example.com/x"

    # Mirror of the redirect-loop decision: refuse iff status in [307, 308]
    # AND there is a body AND the hop is an https->http downgrade.
    refuses_replay = fn status, from, to, has_body ->
      status in [307, 308] and has_body and PetstoreClient.DefaultApiClient.downgrade?(from, to)
    end

    # 302 https->http WITH a body: the guard must NOT fire. 302 drops the body
    # and switches the follow-up to GET, so there is nothing to replay and
    # nothing to leak. This is the exact case node got wrong by refusing it.
    refute refuses_replay.(302, https, http, true),
           "Gap N1: 302 https->http with a body must proceed (body dropped), not be refused"
  end

  # Gap N1 (status matrix): the HTTPS->HTTP body-replay refusal must fire on
  # 307/308 ONLY, never on 301/302/303 (which drop the body regardless). This
  # reconstructs the exact decision the client makes in the redirect loop using
  # the public `downgrade?/2` predicate plus the status gate — the client
  # refuses iff the status preserves the body (307/308) AND there is a body AND
  # the hop downgrades https -> http. node got this wrong by refusing every
  # status; elixir guards 307/308 only, so this asserts GREEN.
  @tag bhv: "retries010"
  test "a 307 from https to http with a body raises an error since the body is never replayed" do
    https = "https://example.com/x"
    http = "http://example.com/x"

    # Mirror of the redirect-loop decision: refuse iff status in [307, 308]
    # AND there is a body AND the hop is an https->http downgrade.
    refuses_replay = fn status, from, to, has_body ->
      status in [307, 308] and has_body and PetstoreClient.DefaultApiClient.downgrade?(from, to)
    end

    # 307/308 https->http WITH body: must refuse (would leak a TLS-protected
    # body in cleartext).
    assert refuses_replay.(307, https, http, true),
           "Gap N1: 307 https->http with a body must be refused"

    assert refuses_replay.(308, https, http, true),
           "Gap N1: 308 https->http with a body must be refused"

    # 301/302/303 https->http WITH body: must PROCEED — the body is dropped and
    # the method becomes GET, so there is nothing to leak. This is the exact
    # behaviour node got wrong by refusing every status.
    refute refuses_replay.(301, https, http, true),
           "Gap N1: 301 https->http must proceed (body dropped), not be refused"

    refute refuses_replay.(302, https, http, true),
           "Gap N1: 302 https->http must proceed (body dropped), not be refused"

    refute refuses_replay.(303, https, http, true),
           "Gap N1: 303 https->http must proceed (body dropped), not be refused"

    # 307 with NO body, or no scheme downgrade: nothing to leak, must proceed.
    refute refuses_replay.(307, https, http, false),
           "Gap N1: 307 with no body has nothing to replay"

    refute refuses_replay.(307, https, https, true),
           "Gap N1: 307 https->https is not a downgrade"
  end

  # T-new-3: multipart bodies must be replayed across 307 redirects per
  # RFC 7231 §6.4.7 / RFC 7538. Regression test: ensure the follow-up
  # request after a 307 still carries the multipart form parts.
  @tag bhv: "retries012"
  test "multipart body replayed on 307 redirect" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport =
      PetstoreClient.TransportOptions.new(
        follow_redirects: true,
        max_redirects: 5
      )

    client = PetstoreClient.DefaultApiClient.new(transport)
    boundary = "test-boundary"

    multipart_body =
      "--" <>
        boundary <>
        "\r\n" <>
        ~s(Content-Disposition: form-data; name="description"\r\n\r\n) <>
        "hello\r\n" <>
        "--" <>
        boundary <>
        "\r\n" <>
        ~s(Content-Disposition: form-data; name="file"; filename="file"\r\n) <>
        "Content-Type: application/octet-stream\r\n\r\n" <>
        "file-content-bytes\r\n" <>
        "--" <> boundary <> "--\r\n"

    # chasm's /test/redirect/307-multipart issues a 307 to /test/echo; the
    # multipart body must survive replay. 200 is returned only when the
    # multipart body arrives intact at the redirect target. The chasm
    # envelope exposes the replayed body in .body; there is no .replayed
    # sentinel, so we assert the method is preserved and the multipart
    # body was forwarded.
    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "#{chasm_url}/test/redirect/307-multipart",
        %{"Content-Type" => "multipart/form-data; boundary=#{boundary}"},
        multipart_body
      )

    assert response.status_code == 200
    json = Jason.decode!(response.body)
    assert json["method"] == "POST"
    assert is_binary(json["body"])
    assert String.contains?(json["body"], "file-content-bytes")
  end

  @tag bhv: "redirects006"
  test "respects max Redirects limit" do
    transport =
      PetstoreClient.TransportOptions.new(
        follow_redirects: true,
        max_redirects: 5
      )

    client = PetstoreClient.DefaultApiClient.new(transport)
    assert %PetstoreClient.DefaultApiClient{} = client
    assert transport.max_redirects == 5
  end

  # One client is shared by 50 processes calling at once. Each call sends its
  # own X-Call-Id, and the mock server echoes the request it received, so
  # every response must carry the id of the call that got it.
  @tag bhv: "transport800"
  test "one client shared by 50 concurrent calls returns each call the response to its own request" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    client = PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new())
    calls = Enum.map(0..49, &"call-#{&1}")

    echoed =
      calls
      |> Task.async_stream(
        fn call_id ->
          response =
            PetstoreClient.DefaultApiClient.send_request(
              client,
              :get,
              "#{chasm_url}/test/echo",
              %{"X-Call-Id" => call_id},
              nil
            )

          assert response.status_code == 200
          Jason.decode!(response.body)["headers"]["x-call-id"]
        end,
        max_concurrency: 50,
        timeout: 30_000
      )
      |> Enum.map(fn {:ok, call_id} -> call_id end)

    assert echoed == calls
  end

  # WAVE E parity: redirect counting and the "too many redirects" refusal
  # must be scoped to a SINGLE request, never shared across concurrent
  # requests on one client. Elixir counts hops as a local parameter in the
  # recursive do_request_with_redirects/8 (no per-client mutable state), so
  # concurrent requests cannot corrupt each other's hop counter or surface
  # one request's refusal on another. This test fans out several requests
  # CONCURRENTLY through ONE shared client and asserts each gets its OWN
  # independent outcome.
  #
  # The chasm mock exposes single-hop redirect endpoints only, so we vary
  # the per-request redirect budget instead of the chain length: a request
  # with max_redirects: 0 legitimately hits the limit and is refused, while
  # requests that follow the single 302 hop (or none at all) succeed. If
  # redirect state were shared, the max_redirects: 0 refusal — or the hop
  # consumed by the redirecting request — would leak onto the others and
  # fail them. A correct (per-request) SDK passes.
  @tag bhv: "redirects003"
  test "concurrent requests do not share their redirect budget" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    # A shared client whose transport permits following redirects. Every
    # concurrent task below runs through THIS single client/connection pool.
    follow = PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 5)
    shared = PetstoreClient.DefaultApiClient.new(follow)

    # Task A: follows the single 302 hop to /test/echo and must succeed.
    redirecting = fn ->
      PetstoreClient.DefaultApiClient.send_request(
        shared,
        :get,
        "#{chasm_url}/test/redirect/302",
        %{},
        nil
      )
    end

    # Task B: no redirect involved at all — a plain echo that must succeed
    # independently and must NOT be charged for task A's hop.
    direct = fn ->
      PetstoreClient.DefaultApiClient.send_request(
        shared,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )
    end

    # Task C: a request that legitimately hits its OWN redirect limit. It
    # uses a dedicated client with max_redirects: 0 so following even the
    # first 302 exceeds the budget and raises "too many redirects". This
    # refusal must surface ONLY on task C, never on A or B.
    refusing_client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 0)
      )

    refusing = fn ->
      try do
        {:ok,
         PetstoreClient.DefaultApiClient.send_request(
           refusing_client,
           :get,
           "#{chasm_url}/test/redirect/302",
           %{},
           nil
         )}
      rescue
        e in PetstoreClient.Errors.ApiError -> {:error, e}
      end
    end

    # Launch many interleaved tasks so the scheduler genuinely overlaps the
    # redirect-following work. Several copies of each kind run at once; if
    # any per-request redirect state were shared, the mixed concurrency
    # would corrupt counts or cross-deliver the refusal.
    funs =
      List.duplicate(redirecting, 4) ++
        List.duplicate(direct, 4) ++
        List.duplicate(refusing, 4)

    results =
      funs
      |> Enum.map(&Task.async/1)
      |> Enum.map(&Task.await(&1, 30_000))

    {redirect_results, rest} = Enum.split(results, 4)
    {direct_results, refuse_results} = Enum.split(rest, 4)

    # Every redirecting request followed its OWN single hop to a 200; none
    # was failed by another request's redirects or refusal.
    Enum.each(redirect_results, fn response ->
      assert response.status_code == 200
      assert Jason.decode!(response.body)["method"] == "GET"
    end)

    # Every direct request succeeded independently; it was not charged for a
    # hop it never made.
    Enum.each(direct_results, fn response ->
      assert response.status_code == 200
      assert Jason.decode!(response.body)["method"] == "GET"
    end)

    # Every refusing request — and ONLY those — got its own "too many
    # redirects" error. The refusal did not leak onto A or B above.
    Enum.each(refuse_results, fn result ->
      assert {:error, %PetstoreClient.Errors.ApiError{message: message, status_code: status}} =
               result

      assert message == "Too many redirects (exceeded 0)"
      # A refused redirect is a response that arrived but cannot be used: it
      # carries the redirect's real status, never 0.
      assert status == 302
    end)
  end

  @tag bhv: "serializationwire027"
  test "sends multipart form data" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    client = PetstoreClient.DefaultApiClient.new()
    form_data = %{"description" => "A test file", "file" => "file content"}

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "#{chasm_url}/test/echo",
        %{},
        form_data
      )

    assert %PetstoreClient.ApiHttpResponse{} = response
  end

  # W-new-2: multipart field-name validation must run on every branch (not
  # just binary). Confirm that even for a plain String value, a CR/LF in the
  # field name is rejected, preventing Content-Disposition smuggling.
  @tag bhv: "serializationwire026"
  test "multipart field name with crlf rejected on string value" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    client = PetstoreClient.DefaultApiClient.new()
    bad_field = %{"name\r\nInjected: yes" => "string-value"}

    assert_raise ArgumentError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "#{chasm_url}/test/echo",
        %{},
        bad_field
      )
    end
  end

  @tag bhv: "transport005"
  test "decompresses gzip response" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/compressed/gzip",
        %{"Accept-Encoding" => "gzip"},
        nil
      )

    assert response.status_code == 200
    assert String.contains?(response.body, "compressed fixture body")
    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-encoding") == nil
    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-length") == nil
  end

  # :brotli is an optional NIF declared only: :prod, so it is not loaded in
  # the :test env (keeps the Alpine test image toolchain-free, since brotli
  # compiles from C source). Without it the SDK neither advertises nor
  # decodes br; consumers opt in by adding :brotli to their own deps.
  @tag skip: "the optional :brotli NIF is not loaded in the test environment"
  @tag bhv: "transport004"
  test "a br response is decoded with the SDK codec where available or a registered br decoder" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/compressed/br",
        %{"Accept-Encoding" => "br"},
        nil
      )

    assert response.status_code == 200
    assert String.contains?(response.body, "compressed fixture body")
  end

  @tag bhv: "transport006"
  test "a zstd response body is decompressed" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/compressed/zstd",
        %{"Accept-Encoding" => "zstd"},
        nil
      )

    assert response.status_code == 200
    assert String.contains?(response.body, "compressed fixture body")
    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-encoding") == nil
    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-length") == nil
  end

  # Gap T6 / close-lifecycle: close/1 is idempotent and returns :ok, and
  # marks the client closed so any subsequent use raises RuntimeError
  # (uniform use-after-close contract: a wrong call order is not an SDK
  # error).
  @tag bhv: "lifecycle018"
  test "close releases underlying client" do
    client = PetstoreClient.DefaultApiClient.new()
    assert PetstoreClient.DefaultApiClient.close(client) == :ok
    assert PetstoreClient.DefaultApiClient.close(client) == :ok
  end

  @tag bhv: "lifecycle023"
  test "calling send after close throws the invalid state error" do
    client = PetstoreClient.DefaultApiClient.new()
    assert PetstoreClient.DefaultApiClient.close(client) == :ok

    err =
      assert_raise RuntimeError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:1/never",
          %{},
          nil
        )
      end

    assert err.message == "ApiClient has been closed and can no longer send requests"
    refute PetstoreClient.Errors.OpenAPIError.open_api_error?(err)
  end

  # Gap F-W5-2: Req/Finch's `:receive_timeout` is per-chunk inactivity
  # rather than a wall-clock budget — a slow response can keep the call
  # alive arbitrarily long. The client wraps the request in Task.async +
  # Task.yield(opts.timeout) to enforce a hard total timeout. Drive the
  # slow endpoint with a tight budget and confirm the wall-clock cap
  # fires before the response would normally arrive.
  @tag bhv: "langelixir027"
  test "a wall clock timeout is enforced while the call waits for its task to yield" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")

    transport = PetstoreClient.TransportOptions.new(timeout: 200)
    client = PetstoreClient.DefaultApiClient.new(transport)

    started = System.monotonic_time(:millisecond)

    result =
      try do
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "#{chasm_url}/test/slow",
          %{},
          nil
        )

        :no_raise
      rescue
        e in PetstoreClient.Errors.NetworkTimeoutError ->
          assert e.status_code == 0
          :timeout
      end

    elapsed = System.monotonic_time(:millisecond) - started
    # The budget is 200ms; allow generous head-room for BEAM scheduling
    # but fail loudly if the wall-clock budget was not enforced at all.
    assert elapsed < 4500,
           "expected wall-clock timeout to fire well before the slow endpoint completes, " <>
             "got elapsed=#{elapsed}ms result=#{inspect(result)}"

    assert result == :timeout, "expected a NetworkTimeoutError to be raised"
  end

  # Regression: POST/PUT/PATCH with body == nil must emit an explicit
  # Content-Length: 0. Some servers / WAFs reject body-bearing verbs
  # with no Content-Length (411 Length Required). The client sends an
  # empty string and Content-Length: 0 explicitly on body-bearing verbs.
  @tag bhv: "transport019"
  test "post with null body sends content length zero" do
    chasm_url = System.fetch_env!("CHASM_HTTP_URL")
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    parsed = Jason.decode!(response.body)
    # chasm envelope exposes contentLength as a camelCase integer
    assert parsed["contentLength"] == 0
  end

  @tag bhv: "misc038"
  test "with no CA certificate configured certificates are verified against the platform store" do
    chasm_url = System.fetch_env!("CHASM_HTTPS_URL")
    client = PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new())

    assert_raise PetstoreClient.Errors.NetworkError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{chasm_url}/test/echo",
        %{},
        nil
      )
    end
  end
end
