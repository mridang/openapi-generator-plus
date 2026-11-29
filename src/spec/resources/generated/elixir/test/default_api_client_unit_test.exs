defmodule PetstoreClient.DefaultApiClientUnitTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.DefaultApiClient

  # ── Helpers ────────────────────────────────────────────────────────────────

  # Starts a TCP server that handles ONE request and returns the given response.
  # Returns the base URL.
  defp start_server(status, content_type, body, extra_headers \\ []) do
    {:ok, listen_socket} =
      :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])

    {:ok, port} = :inet.port(listen_socket)
    base_url = "http://127.0.0.1:#{port}"
    caller = self()

    spawn(fn ->
      case :gen_tcp.accept(listen_socket, 5000) do
        {:ok, socket} ->
          # Drain the incoming request
          :gen_tcp.recv(socket, 0, 2000)

          status_text = if status == 200, do: "OK", else: to_string(status)
          extra = Enum.map_join(extra_headers, "", fn {k, v} -> "#{k}: #{v}\r\n" end)

          response =
            "HTTP/1.1 #{status} #{status_text}\r\n" <>
              "Content-Type: #{content_type}\r\n" <>
              "Content-Length: #{byte_size(body)}\r\n" <>
              "Connection: close\r\n" <>
              extra <>
              "\r\n" <>
              body

          :gen_tcp.send(socket, response)
          :gen_tcp.close(socket)

        _ ->
          :ok
      end

      :gen_tcp.close(listen_socket)
      send(caller, :server_done)
    end)

    # Small delay to ensure socket is listening
    Process.sleep(20)
    base_url
  end

  # Starts a TCP server that captures request headers and sends them back as a
  # JSON object (lowercase keys). Returns {base_url, port}.
  defp start_header_capture_server do
    {:ok, listen_socket} =
      :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])

    {:ok, port} = :inet.port(listen_socket)
    caller = self()

    spawn(fn ->
      case :gen_tcp.accept(listen_socket, 5000) do
        {:ok, socket} ->
          {:ok, data} = :gen_tcp.recv(socket, 0, 5000)
          headers = parse_request_headers(data)
          send(caller, {:captured_headers, headers})

          body = Jason.encode!(headers)

          response =
            "HTTP/1.1 200 OK\r\n" <>
              "Content-Type: application/json\r\n" <>
              "Content-Length: #{byte_size(body)}\r\n" <>
              "Connection: close\r\n" <>
              "\r\n" <>
              body

          :gen_tcp.send(socket, response)
          :gen_tcp.close(socket)

        _ ->
          send(caller, {:captured_headers, %{}})
      end

      :gen_tcp.close(listen_socket)
    end)

    Process.sleep(20)
    {"http://127.0.0.1:#{port}", port}
  end

  # Parses the raw HTTP request text and returns headers as a lowercase map.
  defp parse_request_headers(request_text) do
    request_text
    |> String.split("\r\n")
    |> Enum.drop(1)
    |> Enum.take_while(fn line -> line != "" end)
    |> Enum.reduce(%{}, fn line, acc ->
      case String.split(line, ": ", parts: 2) do
        [key, value] -> Map.put(acc, String.downcase(key), value)
        _ -> acc
      end
    end)
  end

  # ── Basic HTTP tests ────────────────────────────────────────────────────────

  test "bhv transport 054 sends GET request and returns response" do
    base_url = start_server(200, "application/json", ~s({"method":"GET"}))
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/echo", %{}, nil)

    assert response.status_code == 200
    assert String.contains?(response.body, "GET")
  end

  test "bhv transport 081 a caller-supplied HTTP client carries every request with its URL and headers unchanged" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:sent, request})
      {request, Req.Response.new(status: 200, body: "")}
    end

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
      )

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "http://custom.invalid/one",
      %{"X-Caller" => "first"},
      nil
    )

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :post,
      "http://custom.invalid/two",
      %{"X-Caller" => "second"},
      "payload"
    )

    assert_receive {:sent, first}
    assert_receive {:sent, second}

    assert URI.to_string(first.url) == "http://custom.invalid/one"
    assert Req.Request.get_header(first, "x-caller") == ["first"]
    assert URI.to_string(second.url) == "http://custom.invalid/two"
    assert Req.Request.get_header(second, "x-caller") == ["second"]
  end

  test "bhv transport 040 a custom adapter in req_options receives the request with the SDK defaults on top" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:adapter_request, request})

      {request,
       Req.Response.new(
         status: 200,
         body: ~s({"ok":true}),
         headers: [{"content-type", "application/json"}]
       )}
    end

    transport =
      PetstoreClient.TransportOptions.new(
        req_options: [adapter: adapter, retry: :transient],
        user_agent: "Custom/1.0"
      )

    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "http://custom.invalid/echo",
        %{},
        nil
      )

    assert response.status_code == 200
    assert_receive {:adapter_request, request}
    assert request.url.host == "custom.invalid"
    assert Req.Request.get_header(request, "user-agent") == ["Custom/1.0"]
    assert request.options.retry == false
    assert request.options.redirect == false
  end

  # F1078: close is graceful. A request admitted before close finishes (and the
  # follow-up requests it makes, a token fetch or a retry, still go out); one
  # that starts after close raises the canonical error; the release of what the
  # SDK started is claimed by exactly one caller, once nothing is in flight.
  test "bhv lifecycle 020 close never closes a caller-supplied transport" do
    adapter = fn request -> {request, Req.Response.new(status: 200, body: "")} end
    transport = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
    first = PetstoreClient.DefaultApiClient.new(transport)

    assert PetstoreClient.DefaultApiClient.close(first) == :ok

    second = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        second,
        :get,
        "http://closing.invalid/supplied",
        %{},
        nil
      )

    assert response.status_code == 200
  end

  test "bhv lifecycle 019 close lets an admitted request finish, refuses a new one and lets one caller claim the release" do
    adapter = fn request -> {request, Req.Response.new(status: 200, body: "")} end
    transport = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
    client = PetstoreClient.DefaultApiClient.new(transport)

    refute PetstoreClient.DefaultApiClient.claim_release(client)

    assert PetstoreClient.DefaultApiClient.begin_request(client) == :ok
    assert PetstoreClient.DefaultApiClient.close(client) == :ok
    assert PetstoreClient.DefaultApiClient.close(client) == :ok
    refute PetstoreClient.DefaultApiClient.claim_release(client)

    assert %{status_code: 200} =
             PetstoreClient.DefaultApiClient.send_request(
               client,
               :get,
               "http://custom.invalid/follow-up",
               %{},
               nil
             )

    error =
      assert_raise RuntimeError, fn -> PetstoreClient.DefaultApiClient.begin_request(client) end

    assert error.message == "ApiClient has been closed and can no longer send requests"

    assert PetstoreClient.DefaultApiClient.finish_request(client) == :ok
    assert PetstoreClient.DefaultApiClient.claim_release(client)
    refute PetstoreClient.DefaultApiClient.claim_release(client)

    assert_raise RuntimeError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "http://custom.invalid/after",
        %{},
        nil
      )
    end
  end

  test "bhv lifecycle 022 the release is not claimable while any of several admitted requests is in flight" do
    client = PetstoreClient.DefaultApiClient.new()

    assert PetstoreClient.DefaultApiClient.begin_request(client) == :ok
    assert PetstoreClient.DefaultApiClient.begin_request(client) == :ok
    assert PetstoreClient.DefaultApiClient.close(client) == :ok

    assert PetstoreClient.DefaultApiClient.finish_request(client) == :ok
    refute PetstoreClient.DefaultApiClient.claim_release(client)

    assert PetstoreClient.DefaultApiClient.finish_request(client) == :ok
    assert PetstoreClient.DefaultApiClient.claim_release(client)
  end

  test "bhv transport 028 a deadline handed to send_request replaces the transport timeout for that call" do
    adapter = fn request ->
      Process.sleep(500)
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport =
      PetstoreClient.TransportOptions.new(req_options: [adapter: adapter], timeout: 60_000)

    client = PetstoreClient.DefaultApiClient.new(transport)
    deadline = System.monotonic_time(:millisecond) + 100

    assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "http://custom.invalid/echo",
        %{},
        nil,
        deadline: deadline
      )
    end
  end

  test "bhv transport 092 a caller-supplied HTTP client receives every request the SDK makes" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:seen, URI.to_string(request.url)})
      {request, Req.Response.new(status: 200, body: "")}
    end

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
      )

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "http://custom.invalid/seen",
      %{},
      nil
    )

    assert_receive {:seen, "http://custom.invalid/seen"}, 5000
  end

  test "bhv transport 087 a connection that cannot be established raises the SDK's network error" do
    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:1/refused",
          %{},
          nil
        )
      end

    assert err.status_code == 0
  end

  test "bhv transport 070 a per-call timeout bounds the request deadline, not the transport timeout" do
    adapter = fn request ->
      Process.sleep(2_000)
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport =
      PetstoreClient.TransportOptions.new(req_options: [adapter: adapter], timeout: 60_000)

    client = PetstoreClient.DefaultApiClient.new(transport)
    started = System.monotonic_time(:millisecond)

    assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "http://custom.invalid/echo",
        %{},
        nil,
        timeout: 100
      )
    end

    assert System.monotonic_time(:millisecond) - started < 1_500
  end

  test "bhv serializationwire 052 sends POST with JSON body" do
    base_url = start_server(200, "application/json", ~s({"method":"POST","body":"key"}))
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "#{base_url}/echo",
        %{"Content-Type" => "application/json"},
        ~s({"key":"value"})
      )

    assert response.status_code == 200
    assert String.contains?(response.body, "POST")
    assert String.contains?(response.body, "key")
  end

  test "bhv transport 051 response headers are returned with the response" do
    base_url = start_server(200, "application/json", "ok", [{"X-Test-Header", "test-value"}])
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/echo", %{}, nil)

    assert response.status_code == 200

    header_value =
      response.headers
      |> Enum.find(fn {k, _} -> String.downcase(k) == "x-test-header" end)
      |> case do
        {_, v} -> v
        nil -> nil
      end

    assert header_value == "test-value"
  end

  test "bhv transport 050 returns non-2xx status code" do
    base_url = start_server(404, "text/plain", "not found")
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{base_url}/not-found",
        %{},
        nil
      )

    assert response.status_code == 404
    assert response.body == "not found"
  end

  test "bhv transport 055 a PUT request is sent with the PUT method" do
    base_url = start_server(200, "application/json", ~s({"method":"PUT"}))
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :put,
        "#{base_url}/echo",
        %{},
        "update"
      )

    assert response.status_code == 200
    assert String.contains?(response.body, "PUT")
  end

  test "bhv transport 053 a DELETE request is sent with the DELETE method" do
    base_url = start_server(200, "application/json", ~s({"method":"DELETE"}))
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :delete, "#{base_url}/echo", %{}, nil)

    assert response.status_code == 200
    assert String.contains?(response.body, "DELETE")
  end

  test "bhv serializationwire 051 returns JSON body for vendor JSON content type" do
    base_url = start_server(200, "application/vnd.api+json", ~s({"format":"vendor"}))
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{base_url}/vendor-json",
        %{},
        nil
      )

    assert response.status_code == 200
    assert String.contains?(response.body, "vendor")
  end

  test "bhv transport 044 joins multi-value response headers" do
    # Manually build a TCP server that sends two X-Custom-Value headers
    {:ok, listen_socket} =
      :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])

    {:ok, port} = :inet.port(listen_socket)

    spawn(fn ->
      {:ok, socket} = :gen_tcp.accept(listen_socket, 5000)
      :gen_tcp.recv(socket, 0, 2000)

      response =
        "HTTP/1.1 200 OK\r\n" <>
          "X-Custom-Value: val1\r\n" <>
          "X-Custom-Value: val2\r\n" <>
          "Content-Length: 2\r\n" <>
          "Connection: close\r\n" <>
          "\r\n" <>
          "ok"

      :gen_tcp.send(socket, response)
      :gen_tcp.close(socket)
      :gen_tcp.close(listen_socket)
    end)

    Process.sleep(20)

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "http://127.0.0.1:#{port}/multi-header",
        %{},
        nil
      )

    assert response.status_code == 200

    header_value =
      response.headers
      |> Enum.find(fn {k, _} -> String.downcase(k) == "x-custom-value" end)
      |> case do
        {_, v} -> v
        nil -> nil
      end

    assert header_value != nil
    assert String.contains?(header_value, "val1") and String.contains?(header_value, "val2")
  end

  # ── Header injection tests ──────────────────────────────────────────────────

  test "bhv misc 100 a multipart body keeps its declared subtype and falls back to form-data when it is unsafe" do
    for {declared, expected} <- [
          {nil, "multipart/form-data; boundary="},
          {"multipart/related", "multipart/related; boundary="},
          {"multipart/bad subtype", "multipart/form-data; boundary="}
        ] do
      {base_url, _port} = start_header_capture_server()
      client = PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new())
      headers = if declared, do: %{"Content-Type" => declared}, else: %{}

      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        "#{base_url}/upload",
        headers,
        %{"field" => "value"}
      )

      assert_receive {:captured_headers, captured}, 5000
      assert String.starts_with?(captured["content-type"], expected)
    end
  end

  test "bhv transport 041 injects custom User-Agent header" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(user_agent: "MyApp/1.0")
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["user-agent"] == "MyApp/1.0"
  end

  test "bhv misc 299 a caller header overrides the transport default header of the same role" do
    {base_url, _port} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(
        user_agent: "MyApp/1.0",
        default_headers: %{"X-Probe" => "transport"}
      )

    client = PetstoreClient.DefaultApiClient.new(transport)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "#{base_url}/test",
      %{"User-Agent" => "Caller/2.0", "X-Probe" => "caller"},
      nil
    )

    assert_receive {:captured_headers, headers}, 5000
    assert headers["user-agent"] == "Caller/2.0"
    assert headers["x-probe"] == "caller"
  end

  test "bhv misc 273 the request-id header carries a UUID v4 when enabled and is omitted when disabled" do
    {enabled_url, _port} = start_header_capture_server()

    enabled =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(inject_request_id: true)
      )

    PetstoreClient.DefaultApiClient.send_request(enabled, :get, "#{enabled_url}/test", %{}, nil)
    assert_receive {:captured_headers, on_headers}, 5000

    assert Regex.match?(
             ~r/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/,
             on_headers["x-request-id"]
           )

    {disabled_url, _port} = start_header_capture_server()

    disabled =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(inject_request_id: false)
      )

    PetstoreClient.DefaultApiClient.send_request(disabled, :get, "#{disabled_url}/test", %{}, nil)
    assert_receive {:captured_headers, off_headers}, 5000
    refute Map.has_key?(off_headers, "x-request-id")
  end

  test "bhv misc 267 a caller-supplied HTTP client's own default headers are sent on the wire with each request" do
    {base_url, _port} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(req_options: [headers: [{"x-client-default", "kept"}]])

    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)

    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-client-default"] == "kept"
  end

  test "bhv misc 266 default headers supplied by the caller replace the SDK user agent and request id regardless of case" do
    {base_url, _port} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(
        inject_request_id: true,
        default_headers: %{"USER-AGENT" => "Caller/2.0", "x-request-id" => "caller-42"}
      )

    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)

    assert_receive {:captured_headers, headers}, 5000
    assert headers["user-agent"] == "Caller/2.0"
    assert headers["x-request-id"] == "caller-42"
  end

  test "bhv misc 298 a client cannot be constructed from a malformed proxy URL" do
    assert_raise ArgumentError, ~r/Invalid proxy URL/, fn ->
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(proxy: "http://[::1:3128")
      )
    end
  end

  test "bhv transport 042 injects default User-Agent when not explicitly set" do
    {base_url, _port} = start_header_capture_server()
    client = PetstoreClient.DefaultApiClient.new()
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["user-agent"] == "petstore_client/1.0.0 (elixir)"
  end

  test "bhv transport 043 injects X-Request-ID when enabled" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(inject_request_id: true)
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-request-id"] != nil
    assert String.length(headers["x-request-id"]) > 0
  end

  test "bhv transport 036 does not inject X-Request-ID when disabled" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(inject_request_id: false)
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    refute Map.has_key?(headers, "x-request-id")
  end

  test "bhv options 006 does not override caller-provided X-Request-ID" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(inject_request_id: true)
    client = PetstoreClient.DefaultApiClient.new(transport)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "#{base_url}/test",
      %{"X-Request-ID" => "caller-id"},
      nil
    )

    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-request-id"] == "caller-id"
  end

  test "bhv transport 047 a caller header replaces a default header of another casing" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(default_headers: %{"accept" => "text/plain"})
    client = PetstoreClient.DefaultApiClient.new(transport)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "#{base_url}/test",
      %{"Accept" => "application/json"},
      nil
    )

    assert_receive {:captured_headers, headers}, 5000
    assert headers["accept"] == "application/json"
  end

  test "bhv headers 030 a default header in another case replaces the negotiated one instead of being sent beside it" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:accept, Req.Request.get_header(request, "accept")})
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport =
      PetstoreClient.TransportOptions.new(
        req_options: [adapter: adapter],
        default_headers: %{"accept" => "text/plain"}
      )

    client = PetstoreClient.DefaultApiClient.new(transport)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "http://custom.invalid/echo",
      %{"Accept" => "application/json"},
      nil
    )

    assert_receive {:accept, ["application/json"]}
  end

  test "bhv transport 026 a caller's lower-case accept-encoding suppresses the SDK's own" do
    {base_url, _port} = start_header_capture_server()
    client = PetstoreClient.DefaultApiClient.new()

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "#{base_url}/test",
      %{"accept-encoding" => "identity"},
      nil
    )

    assert_receive {:captured_headers, headers}, 5000
    assert headers["accept-encoding"] == "identity"
  end

  test "bhv redirects 016 no_default_headers keeps the transport default headers off the call" do
    {base_url, _port} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(default_headers: %{"X-Api-Key" => "for-the-api"})

    client = PetstoreClient.DefaultApiClient.new(transport)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "#{base_url}/test",
      %{},
      nil,
      no_default_headers: true
    )

    assert_receive {:captured_headers, headers}, 5000
    refute Map.has_key?(headers, "x-api-key")
  end

  test "bhv redirects 056 no_default_headers sends no transport default header and the next normal request sends it again" do
    {opted_out_url, _} = start_header_capture_server()
    {normal_url, _} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(default_headers: %{"X-Api-Key" => "for-the-api"})

    client = PetstoreClient.DefaultApiClient.new(transport)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "#{opted_out_url}/test",
      %{},
      nil,
      no_default_headers: true
    )

    assert_receive {:captured_headers, opted_out}, 5000
    refute Map.has_key?(opted_out, "x-api-key")

    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{normal_url}/test", %{}, nil)

    assert_receive {:captured_headers, normal}, 5000
    assert normal["x-api-key"] == "for-the-api"
  end

  test "bhv transport 038 generates unique X-Request-ID per request" do
    # Need two separate header capture servers for two requests
    {base_url1, _} = start_header_capture_server()
    {base_url2, _} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(inject_request_id: true)
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url1}/test", %{}, nil)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url2}/test", %{}, nil)
    assert_receive {:captured_headers, headers1}, 5000
    assert_receive {:captured_headers, headers2}, 5000
    assert headers1["x-request-id"] != headers2["x-request-id"]
  end

  test "bhv transport 039 includes transport-level default headers" do
    {base_url, _port} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(default_headers: %{"X-Custom" => "custom-value"})

    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-custom"] == "custom-value"
  end

  test "bhv options 005 caller headers override transport default headers" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(default_headers: %{"Accept" => "text/plain"})
    client = PetstoreClient.DefaultApiClient.new(transport)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "#{base_url}/test",
      %{"Accept" => "application/json"},
      nil
    )

    assert_receive {:captured_headers, headers}, 5000
    assert headers["accept"] == "application/json"
  end

  test "bhv transport 008 generates unique X-Request-ID per request" do
    {base_url1, _} = start_header_capture_server()
    {base_url2, _} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(inject_request_id: true)
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url1}/test", %{}, nil)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url2}/test", %{}, nil)
    assert_receive {:captured_headers, headers1}, 5000
    assert_receive {:captured_headers, headers2}, 5000
    assert headers1["x-request-id"] != headers2["x-request-id"]
  end

  test "bhv transport 011 includes transport-level default headers" do
    {base_url, _port} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(default_headers: %{"X-Custom" => "custom-value"})

    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-custom"] == "custom-value"
  end

  test "bhv transport 014 injects X-Request-ID header with UUID format" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(inject_request_id: true)
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000

    assert headers["x-request-id"] =~
             ~r/\A[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[0-9a-f]{4}-[0-9a-f]{12}\z/
  end

  test "bhv transport 022 repeated response headers are joined in order" do
    base_url =
      start_server(200, "text/plain", "ok", [
        {"X-Custom-Value", "val1"},
        {"X-Custom-Value", "val2"}
      ])

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/multi", %{}, nil)

    assert response.headers["x-custom-value"] == "val1, val2"
  end

  test "bhv transport 027 a decoded body drops the Content-Encoding and Content-Length headers" do
    base_url =
      start_server(200, "text/plain", :zlib.gzip("decoded"), [{"Content-Encoding", "gzip"}])

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/gzip", %{}, nil)

    assert response.body == "decoded"
    refute Map.has_key?(response.headers, "content-encoding")
    refute Map.has_key?(response.headers, "content-length")
  end

  test "bhv transport 034 decompresses a valid gzip-encoded response body" do
    base_url =
      start_server(200, "text/plain", :zlib.gzip("gzipped body"), [{"Content-Encoding", "gzip"}])

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/gzip", %{}, nil)

    assert response.body == "gzipped body"
  end

  test "bhv transport 002 the timeout reaches the transport for this call only" do
    adapter = fn request ->
      Process.sleep(500)
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport =
      PetstoreClient.TransportOptions.new(req_options: [adapter: adapter], timeout: 60_000)

    client = PetstoreClient.DefaultApiClient.new(transport)
    deadline = System.monotonic_time(:millisecond) + 100

    assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "http://custom.invalid/echo",
        %{},
        nil,
        deadline: deadline
      )
    end

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "http://custom.invalid/echo",
        %{},
        nil
      )

    assert response.status_code == 200
  end

  test "bhv transport 076 percent-escapes in the proxy user information are decoded and a literal plus sign stays a plus sign" do
    transport =
      PetstoreClient.TransportOptions.new(proxy: "http://us%40er:p%2Bss+x@127.0.0.1:3128")

    client = PetstoreClient.DefaultApiClient.new(transport)

    assert PetstoreClient.DefaultApiClient.proxy_auth_header(client) ==
             "Basic " <> Base.encode64("us@er:p+ss+x")
  end

  test "bhv transport 046 leaves the proxy auth header null when no proxy is configured" do
    opts = PetstoreClient.DefaultApiClient.request_options(PetstoreClient.TransportOptions.new())
    connect_options = Keyword.get(opts, :connect_options, [])
    assert Keyword.get(connect_options, :proxy_headers) == nil
  end

  test "bhv transport 048 a nonexistent ca cert path fails even when verify ssl is false" do
    path = "/nonexistent/ca-#{System.unique_integer([:positive])}.pem"
    transport = PetstoreClient.TransportOptions.new(ca_cert_path: path, verify_ssl: false)
    assert_raise ArgumentError, fn -> PetstoreClient.DefaultApiClient.new(transport) end
  end

  test "bhv headers 031 a request header value containing a carriage return or line feed is refused before the request is sent" do
    {:ok, listen_socket} =
      :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])

    {:ok, port} = :inet.port(listen_socket)

    # Records what arrives on the connection: a refused request writes no bytes.
    receiver =
      Task.async(fn ->
        case :gen_tcp.accept(listen_socket, 3_000) do
          {:ok, socket} -> :gen_tcp.recv(socket, 0, 1_000)
          {:error, reason} -> {:error, reason}
        end
      end)

    client = PetstoreClient.DefaultApiClient.new()

    for value <- ["ok\r\nX-Injected: yes", "ok\nX-Injected: yes"] do
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:#{port}/items",
          %{"X-Probe" => value},
          nil
        )
      end
    end

    assert {:error, _reason} = Task.await(receiver, 10_000)
    :ok = :gen_tcp.close(listen_socket)
  end

  test "bhv options 061 a user agent set on transport options is kept as given, and none leaves it unset" do
    {base_url, _port} = start_header_capture_server()

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(user_agent: "MyApp/2.0")
      )

    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["user-agent"] == "MyApp/2.0"

    {base_url, _port} = start_header_capture_server()

    client =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(user_agent: nil))

    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    # Mint adds its own `mint/<version>` when a request carries no user-agent, and no
    # option turns that off, so the SDK's own default must not reach the wire.
    agent = Map.get(headers, "user-agent")
    assert is_nil(agent) or String.starts_with?(agent, "mint/")
    refute agent == "petstore_client/1.0.0 (elixir)"
  end

  test "bhv transport 052 sends an empty User-Agent header when the option is the empty string" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(user_agent: "")
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["user-agent"] == ""
  end

  test "bhv transport 056 sensitive header names include api key header names" do
    redacted = PetstoreClient.TransportOptions.redact_headers(%{"X-Api-Key" => "secret-value"})
    assert redacted == %{"X-Api-Key" => "***"}
  end

  test "bhv transport 057 sensitive header names include the static triple" do
    headers = %{
      "Authorization" => "a",
      "Proxy-Authorization" => "b",
      "Cookie" => "c",
      "Accept" => "d"
    }

    assert PetstoreClient.TransportOptions.redact_headers(headers) == %{
             "Authorization" => "***",
             "Proxy-Authorization" => "***",
             "Cookie" => "***",
             "Accept" => "d"
           }
  end

  # ── Redirect guard tests (3.1 / 3.2 / 3.3) ─────────────────────────────────

  # Issues a single 3xx with a Location: header then closes. Designed for one
  # connection only — callers that need to follow the redirect through must
  # start a second server for the target.
  defp start_redirect_server(status, location) do
    {:ok, listen_socket} =
      :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])

    {:ok, port} = :inet.port(listen_socket)
    caller = self()

    spawn(fn ->
      case :gen_tcp.accept(listen_socket, 5000) do
        {:ok, socket} ->
          {:ok, data} = :gen_tcp.recv(socket, 0, 5000)
          headers = parse_request_headers(data)
          send(caller, {:source_headers, headers})

          response =
            "HTTP/1.1 #{status} Found\r\n" <>
              "Location: #{location}\r\n" <>
              "Content-Length: 0\r\n" <>
              "Connection: close\r\n" <>
              "\r\n"

          :gen_tcp.send(socket, response)
          :gen_tcp.close(socket)

        _ ->
          :ok
      end

      :gen_tcp.close(listen_socket)
    end)

    Process.sleep(20)
    {"http://127.0.0.1:#{port}", port}
  end

  # 3.1: the static credential trio (Authorization / Cookie /
  # Proxy-Authorization) is ALWAYS stripped on a cross-origin hop,
  # regardless of whether the spec declared any apiKey-in-header schemes.
  # Non-sensitive headers must survive the hop.
  test "bhv redirects 012 strips Authorization / Cookie / Proxy-Authorization on cross-origin redirect (OpenAPI 3.1)" do
    # Target server records every header that arrived.
    {target_url, _} = start_header_capture_server()
    # Source server replies with a 302 pointing at the target (different port
    # — that counts as a different origin per scheme+host+port equality).
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      source_url,
      %{
        "Authorization" => "Bearer secret",
        "Cookie" => "session=abc",
        "Proxy-Authorization" => "Basic Zm9v",
        "X-Trace" => "keep"
      },
      nil
    )

    assert_receive {:source_headers, _src_headers}, 5000
    assert_receive {:captured_headers, target_headers}, 5000

    refute Map.has_key?(target_headers, "authorization"),
           "Authorization must be stripped on cross-origin redirect"

    refute Map.has_key?(target_headers, "cookie"),
           "Cookie must be stripped on cross-origin redirect"

    refute Map.has_key?(target_headers, "proxy-authorization"),
           "Proxy-Authorization must be stripped on cross-origin redirect"

    # Non-sensitive headers must survive the hop.
    assert target_headers["x-trace"] == "keep"
  end

  # Answers the first request with a 302 to a relative Location on the same
  # origin, then records the headers of the follow-up request it receives.
  defp start_same_origin_redirect_server do
    {:ok, listen_socket} =
      :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])

    {:ok, port} = :inet.port(listen_socket)
    caller = self()

    spawn(fn ->
      {:ok, first} = :gen_tcp.accept(listen_socket, 5000)
      {:ok, _data} = :gen_tcp.recv(first, 0, 5000)

      :gen_tcp.send(
        first,
        "HTTP/1.1 302 Found\r\nLocation: /second\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
      )

      :gen_tcp.close(first)

      {:ok, second} = :gen_tcp.accept(listen_socket, 5000)
      {:ok, data} = :gen_tcp.recv(second, 0, 5000)
      send(caller, {:second_headers, parse_request_headers(data)})

      :gen_tcp.send(
        second,
        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"
      )

      :gen_tcp.close(second)
      :gen_tcp.close(listen_socket)
    end)

    Process.sleep(20)
    "http://127.0.0.1:#{port}"
  end

  test "bhv redirects 013 keeps Authorization and Cookie on a same-origin redirect" do
    base_url = start_same_origin_redirect_server()
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{base_url}/first",
        %{"Authorization" => "Bearer secret", "Cookie" => "session=abc", "X-Trace" => "keep"},
        nil
      )

    assert response.status_code == 200
    assert_receive {:second_headers, headers}, 5000
    assert headers["authorization"] == "Bearer secret"
    assert headers["cookie"] == "session=abc"
    assert headers["x-trace"] == "keep"
  end

  test "bhv redirects 052 strips any header named like a credential on a cross-origin redirect" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      source_url,
      %{
        "X-Tenant-Token" => "t",
        "X-Custom-Auth-Key" => "k",
        "X-Gateway-Secret" => "s",
        "X-Trace" => "keep"
      },
      nil
    )

    assert_receive {:source_headers, _src_headers}, 5000
    assert_receive {:captured_headers, target_headers}, 5000
    refute Map.has_key?(target_headers, "x-tenant-token")
    refute Map.has_key?(target_headers, "x-custom-auth-key")
    refute Map.has_key?(target_headers, "x-gateway-secret")
    assert target_headers["x-trace"] == "keep"
  end

  # 3.1: spec-declared apiKey-in-header names are merged into the
  # cross-origin sensitive-header allowlist at codegen time, so an API key
  # sent in a custom header (e.g. X-API-Key) is stripped on the hop too.
  test "bhv redirects 011 strips spec-declared apiKey header on cross-origin redirect (OpenAPI 3.1)" do
    api_key_header_names = ["X-API-Key", "X-Internal-Key"]
    api_key_header = List.first(api_key_header_names)

    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      source_url,
      %{api_key_header => "secret-api-key-value"},
      nil
    )

    assert_receive {:source_headers, _src_headers}, 5000
    assert_receive {:captured_headers, target_headers}, 5000
    # The API-key header must be gone on the cross-origin follow-up.
    refute Map.has_key?(target_headers, String.downcase(api_key_header)),
           "API-key header #{api_key_header} leaked on cross-origin redirect"
  end

  test "bhv langelixir 049 the downgrade? predicate flags HTTPS to HTTP only" do
    # Direct unit test against the predicate. TLS endpoints aren't practical
    # to stand up in a hermetic unit test, so we drive the predicate that
    # the redirect loop uses to make the abort decision.
    assert PetstoreClient.DefaultApiClient.downgrade?(
             "https://api.example.com/x",
             "http://attacker.example/y"
           )

    refute PetstoreClient.DefaultApiClient.downgrade?(
             "https://api.example.com/x",
             "https://api.example.com/y"
           )

    refute PetstoreClient.DefaultApiClient.downgrade?(
             "http://api.example.com/x",
             "http://api.example.com/y"
           )

    refute PetstoreClient.DefaultApiClient.downgrade?(
             "http://api.example.com/x",
             "https://api.example.com/y"
           )

    # Case-insensitive scheme comparison.
    assert PetstoreClient.DefaultApiClient.downgrade?(
             "HTTPS://api.example.com/x",
             "HTTP://api.example.com/y"
           )
  end

  test "bhv retries 046 a 307 that keeps the scheme does not refuse the body replay" do
    https = "https://api.example.com/x"

    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             https,
             "https://api.example.com/y",
             ~s({"a":1})
           )
  end

  test "bhv retries 051 a request with a body is refused with status 307 when a redirect downgrades https to http" do
    assert PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             "https://api.example.com/x",
             "http://api.example.com/y",
             ~s({"a":1})
           )
  end

  test "bhv redirects 054 a redirect chain past the timeout budget fails with a timeout error shared across hops" do
    adapter = fn request ->
      Process.sleep(200)

      case URI.to_string(request.url) do
        "https://slow.invalid/one" ->
          {request,
           Req.Response.new(
             status: 302,
             headers: [{"location", "https://slow.invalid/two"}],
             body: ""
           )}

        "https://slow.invalid/two" ->
          {request,
           Req.Response.new(
             status: 302,
             headers: [{"location", "https://slow.invalid/three"}],
             body: ""
           )}

        _ ->
          {request,
           Req.Response.new(
             status: 200,
             headers: [{"content-type", "application/json"}],
             body: ~s({"ok":true})
           )}
      end
    end

    transport =
      PetstoreClient.TransportOptions.new(
        req_options: [adapter: adapter],
        timeout: 300,
        follow_redirects: true,
        max_redirects: 5
      )

    client = PetstoreClient.DefaultApiClient.new(transport)

    assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "https://slow.invalid/one",
        %{},
        nil
      )
    end
  end

  test "bhv redirects 055 a redirect whose target is not http or https is refused with an error" do
    client =
      routed_client(%{
        "https://scheme.invalid/start" => {302, [{"location", "ftp://files.invalid/x"}], ""}
      })

    assert_raise PetstoreClient.Errors.ApiError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "https://scheme.invalid/start",
        %{},
        nil
      )
    end
  end

  test "bhv misc 274 a non-2xx response is returned to the caller with its status code intact" do
    client = routed_client(%{"https://status.invalid/missing" => {404, [], "nope"}})

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "https://status.invalid/missing",
        %{},
        nil
      )

    assert response.status_code == 404
  end

  test "bhv misc 285 a response with a content encoding the SDK cannot decode is refused with the exact message" do
    client =
      routed_client(%{
        "https://encoding.invalid/x" => {200, [{"content-encoding", "compress"}], "data"}
      })

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "https://encoding.invalid/x",
          %{},
          nil
        )
      end

    assert err.message == "Unsupported Content-Encoding 'compress'"
  end

  test "bhv misc 282 a network failure raised after the connection drops keeps the transport error as its cause" do
    adapter = fn request -> {request, %Req.TransportError{reason: :closed}} end

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
      )

    err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://custom.invalid/drop",
          %{},
          nil
        )
      end

    assert %Req.TransportError{} = err.cause
  end

  test "bhv misc 265 a redirect to a non-HTTP scheme surfaces as an API error carrying the redirect status" do
    client =
      routed_client(%{
        "https://scheme.invalid/start" => {302, [{"location", "ftp://files.invalid/x"}], ""}
      })

    error =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "https://scheme.invalid/start",
          %{},
          nil
        )
      end

    assert error.status_code == 302
  end

  test "bhv retries 011 a 308 from HTTPS to HTTP refuses the replay of a real body" do
    https = "https://api.example.com/x"
    http = "http://api.example.com/y"

    assert PetstoreClient.DefaultApiClient.refuse_body_replay?(308, https, http, ~s({"a":1}))

    # No body to leak: the empty string is sent to force Content-Length: 0.
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(308, https, http, "")

    # A 303 turns the follow-up into a GET, so there is no body to leak.
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(303, https, http, "x")
  end

  test "bhv retries 017 a 307 from HTTPS to HTTP refuses the replay of a real body" do
    https = "https://api.example.com/x"
    http = "http://api.example.com/y"

    assert PetstoreClient.DefaultApiClient.refuse_body_replay?(307, https, http, ~s({"a":1}))

    # No body to leak: absent, or the empty string sent to force Content-Length: 0.
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(307, https, http, nil)
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(307, https, http, "")
  end

  test "bhv retries 016 HTTPS to HTTPS is no downgrade, so a 307 body is not refused" do
    https = "https://api.example.com/x"

    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             https,
             "https://api.example.com/y",
             ~s({"a":1})
           )
  end

  test "bhv serializationwire 054 decode_text_body honours a little-endian BOM on a bare utf-16 label" do
    body = <<0xFF, 0xFE, 0x41, 0x00, 0x42, 0x00>>

    assert PetstoreClient.DefaultApiClient.decode_text_body(body, "text/plain; charset=utf-16") ==
             "AB"
  end

  test "bhv serializationwire 031 decode_text_body honours a big-endian BOM on a bare utf-16 label" do
    body = <<0xFE, 0xFF, 0x00, 0x41, 0x00, 0x42>>

    assert PetstoreClient.DefaultApiClient.decode_text_body(body, "text/plain; charset=utf-16") ==
             "AB"
  end

  test "bhv serializationwire 030 decode_text_body reads a bare utf-16 body without a BOM as big-endian" do
    body = <<0x00, 0x41, 0x00, 0x42>>

    assert PetstoreClient.DefaultApiClient.decode_text_body(body, "text/plain; charset=utf-16") ==
             "AB"
  end

  test "bhv serializationwire 033 decode_text_body decodes windows-1252 including the C1 range" do
    body = <<0x80, 0x20, 0x93, 0x68, 0x69, 0x94, 0x20, 0xE9>>

    for label <- ["windows-1252", "cp1252", "Windows-1252"] do
      assert PetstoreClient.DefaultApiClient.decode_text_body(
               body,
               "text/plain; charset=#{label}"
             ) ==
               "\u20AC \u201Chi\u201D \u00E9"
    end
  end

  test "bhv redirects 038 a 307 over plain HTTP replays the body to the target" do
    # Sanity check: the guard is strictly HTTPS->HTTP. Pure-HTTP 307 chains
    # must continue to round-trip the body untouched.
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(307, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        source_url,
        %{"Content-Type" => "application/json"},
        ~s({"payload":"x"})
      )

    assert response.status_code == 200
  end

  # redirect-scheme-refusal-silent: a redirect whose Location points at a
  # non-http(s) scheme (file:, javascript:, data:) must raise a typed SDK
  # error rather than silently returning the 3xx response.
  test "bhv redirects 020 redirect to non-http(s) Location raises ApiError" do
    {source_url, _} = start_redirect_server(302, "file:///etc/passwd")

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil)
      end

    # The redirect response arrived, so the error keeps its real status.
    assert err.status_code == 302
    assert err.message == "Refusing to follow redirect to non-HTTP(S) URL: file:///etc/passwd"
    refute PetstoreClient.Errors.NetworkError.network_error?(err)
  end

  test "bhv retries 020 the refused body replay across an HTTPS to HTTP redirect names both URLs without credentials" do
    assert PetstoreClient.DefaultApiClient.replay_refusal_message(
             "https://user:pw@api.example.com/a?token=SECRET",
             "http://api.example.com/b?token=SECRET#frag"
           ) ==
             "Refusing to replay request body across HTTPS->HTTP redirect: " <>
               "https://api.example.com/a -> http://api.example.com/b"
  end

  test "bhv redirects 007 returns the redirect response when following is disabled" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(follow_redirects: false)
      )

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil).status_code ==
             302

    refute_receive {:captured_headers, _}, 200
  end

  test "bhv redirects 017 a redirect is followed when it is not suppressed" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil).status_code ==
             200

    assert_receive {:captured_headers, _}, 5000
  end

  test "bhv redirects 021 send_request/6 with no_redirect: true returns the raw 307 response" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(307, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :post, source_url, %{}, "body",
        no_redirect: true
      )

    assert response.status_code == 307
    refute_receive {:captured_headers, _}, 200
  end

  test "bhv redirects 023 returns the last 3xx without a Location when the redirect budget is used up" do
    last_hop = start_server(302, "text/plain", "")
    {source_url, _} = start_redirect_server(302, last_hop)

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 1)
    client = PetstoreClient.DefaultApiClient.new(transport)

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil).status_code ==
             302
  end

  test "bhv misc 225 a 3xx response with no Location header is returned as the final response instead of raising" do
    source = start_server(302, "text/plain", "")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true)
    client = PetstoreClient.DefaultApiClient.new(transport)

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, source, %{}, nil).status_code ==
             302
  end

  test "bhv misc 224 transport default headers are not sent on a request that goes to another origin after a redirect" do
    {target_url, _port} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, target_url)

    transport =
      PetstoreClient.TransportOptions.new(
        follow_redirects: true,
        default_headers: %{"X-Probe" => "transport"}
      )

    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil)

    assert_receive {:captured_headers, headers}, 5000
    refute Map.has_key?(headers, "x-probe")
  end

  test "bhv redirects 031 a 3xx without a Location header is returned unchanged instead of failing" do
    source = start_server(302, "text/plain", "")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 0)
    client = PetstoreClient.DefaultApiClient.new(transport)

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, source, %{}, nil).status_code ==
             302
  end

  test "bhv redirects 024 a same origin redirect keeps the proxy and authorization headers" do
    base_url = start_same_origin_redirect_server()
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{base_url}/first",
        %{"Authorization" => "Bearer secret", "Proxy-Authorization" => "Basic Zm9v"},
        nil
      )

    assert response.status_code == 200
    assert_receive {:second_headers, headers}, 5000
    assert headers["authorization"] == "Bearer secret"
    assert headers["proxy-authorization"] == "Basic Zm9v"
  end

  test "bhv redirects 025 strips default headers and credential-named headers on a cross-origin redirect" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    transport = PetstoreClient.TransportOptions.new(default_headers: %{"X-Default-Token" => "d"})
    client = PetstoreClient.DefaultApiClient.new(transport)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      source_url,
      %{"X-Trace" => "keep"},
      nil
    )

    assert_receive {:source_headers, source_headers}, 5000
    assert source_headers["x-default-token"] == "d"
    assert_receive {:captured_headers, target_headers}, 5000
    refute Map.has_key?(target_headers, "x-default-token")
    assert target_headers["x-trace"] == "keep"
  end

  # Answers each request from a table keyed by its full URL, so a redirect chain
  # runs through the SDK's own follower with no socket. Every request the
  # transport is handed is sent to this test as {:hop, request}.
  defp routed_client(routes, transport_opts \\ []) do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:hop, request})
      {status, headers, body} = Map.fetch!(routes, URI.to_string(request.url))
      {request, Req.Response.new(status: status, headers: headers, body: body)}
    end

    transport =
      PetstoreClient.TransportOptions.new([req_options: [adapter: adapter]] ++ transport_opts)

    PetstoreClient.DefaultApiClient.new(transport)
  end

  defp collect_hops(acc \\ []) do
    receive do
      {:hop, request} -> collect_hops(acc ++ [request])
    after
      0 -> acc
    end
  end

  test "bhv redirects 039 a request with no body keeps its method when a redirect goes from HTTPS to plain HTTP" do
    client =
      routed_client(%{
        "https://secure.invalid/start" => {307, [{"location", "http://plain.invalid/next"}], ""},
        "http://plain.invalid/next" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "https://secure.invalid/start",
        %{},
        nil
      )

    assert response.status_code == 200
    assert [_first, second] = collect_hops()
    assert second.method == :get
  end

  test "bhv redirects 046 a chain within the redirect limit is followed and one past it raises too many redirects" do
    routes = %{
      "https://limit.invalid/start" => {302, [{"location", "https://limit.invalid/next"}], ""},
      "https://limit.invalid/next" =>
        {200, [{"content-type", "application/json"}], ~s({"ok":true})}
    }

    followed = routed_client(routes, follow_redirects: true, max_redirects: 1)

    assert PetstoreClient.DefaultApiClient.send_request(
             followed,
             :get,
             "https://limit.invalid/start",
             %{},
             nil
           ).status_code == 200

    refused = routed_client(routes, follow_redirects: true, max_redirects: 0)

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          refused,
          :get,
          "https://limit.invalid/start",
          %{},
          nil
        )
      end

    assert err.status_code == 302
    assert err.message == "Too many redirects (exceeded 0)"
  end

  test "bhv redirects 047 a refused redirect in one request does not change a redirect followed at the same time" do
    routes = %{
      "https://race.invalid/start" => {302, [{"location", "https://race.invalid/next"}], ""},
      "https://race.invalid/next" =>
        {200, [{"content-type", "application/json"}], ~s({"ok":true})}
    }

    refused = routed_client(routes, follow_redirects: true, max_redirects: 0)
    followed = routed_client(routes, follow_redirects: true, max_redirects: 1)

    refusal =
      Task.async(fn ->
        assert_raise PetstoreClient.Errors.ApiError, fn ->
          PetstoreClient.DefaultApiClient.send_request(
            refused,
            :get,
            "https://race.invalid/start",
            %{},
            nil
          )
        end
      end)

    success =
      Task.async(fn ->
        PetstoreClient.DefaultApiClient.send_request(
          followed,
          :get,
          "https://race.invalid/start",
          %{},
          nil
        )
      end)

    assert Task.await(success).status_code == 200
    assert Task.await(refusal).status_code == 302
  end

  test "bhv redirects 050 the follow-up method matches the RFC 9110 table for 301, 302, 303, 307 and 308" do
    assert DefaultApiClient.redirect_method(301, :post) == :get
    assert DefaultApiClient.redirect_method(302, :post) == :get
    assert DefaultApiClient.redirect_method(303, :post) == :get
    assert DefaultApiClient.redirect_method(303, :head) == :head
    assert DefaultApiClient.redirect_method(307, :post) == :post
    assert DefaultApiClient.redirect_method(308, :post) == :post
  end

  test "bhv redirects 051 a 303 turns a follow-up into a GET except that a HEAD request stays HEAD" do
    assert DefaultApiClient.redirect_method(303, :post) == :get
    assert DefaultApiClient.redirect_method(303, :get) == :get
    assert DefaultApiClient.redirect_method(303, :head) == :head
  end

  test "bhv redirects 053 keeps Authorization on a same-origin redirect and drops it when the scheme changes" do
    same =
      routed_client(%{
        "https://same.invalid/start" => {302, [{"location", "https://same.invalid/next"}], ""},
        "https://same.invalid/next" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    PetstoreClient.DefaultApiClient.send_request(
      same,
      :get,
      "https://same.invalid/start",
      %{"Authorization" => "Bearer secret"},
      nil
    )

    assert [_first, kept] = collect_hops()
    assert kept.headers["authorization"] == ["Bearer secret"]

    for {from, to} <- [
          {"https://scheme.invalid/start", "http://scheme.invalid/next"},
          {"http://scheme.invalid/start", "https://scheme.invalid/next"}
        ] do
      client =
        routed_client(%{
          from => {302, [{"location", to}], ""},
          to => {200, [{"content-type", "application/json"}], ~s({"ok":true})}
        })

      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        from,
        %{"Authorization" => "Bearer secret"},
        nil
      )

      assert [_first, dropped] = collect_hops()
      refute Map.has_key?(dropped.headers, "authorization")
    end
  end

  test "bhv redirects 040 a 303 redirect from HTTPS to plain HTTP is followed rather than refused" do
    for status <- [303] do
      client =
        routed_client(%{
          "https://secure.invalid/start" =>
            {status, [{"location", "http://plain.invalid/next"}], ""},
          "http://plain.invalid/next" =>
            {200, [{"content-type", "application/json"}], ~s({"ok":true})}
        })

      response =
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :post,
          "https://secure.invalid/start",
          %{"Content-Type" => "application/json"},
          ~s({"x":1})
        )

      assert response.status_code == 200, "a #{status} from HTTPS to plain HTTP must be followed"
      assert [_first, second] = collect_hops()
      assert second.method == :get
    end
  end

  test "bhv redirects 041 a redirect that turns a POST into a GET sends the follow-up with no Content-Length or Content-Type" do
    client =
      routed_client(%{
        "https://api.invalid/start" => {302, [{"location", "https://api.invalid/landing"}], ""},
        "https://api.invalid/landing" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :post,
      "https://api.invalid/start",
      %{"Content-Type" => "application/json"},
      ~s({"x":1})
    )

    assert [_first, second] = collect_hops()
    assert second.method == :get
    assert Req.Request.get_header(second, "content-length") == []
    assert Req.Request.get_header(second, "content-type") == []
  end

  test "bhv redirects 042 a 307 redirect of a bodyless POST keeps the request a POST and sends Content-Length zero" do
    client =
      routed_client(%{
        "https://api.invalid/start" => {307, [{"location", "https://api.invalid/landing"}], ""},
        "https://api.invalid/landing" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :post,
      "https://api.invalid/start",
      %{},
      nil
    )

    assert [_first, second] = collect_hops()
    assert second.method == :post
    assert Req.Request.get_header(second, "content-length") == ["0"]
  end

  test "bhv redirects 043 a relative Location is resolved against the URL of the request that received the redirect" do
    client =
      routed_client(%{
        "https://api.invalid/a/b/c" => {302, [{"location", "d/e"}], ""},
        "https://api.invalid/a/b/d/e" => {302, [{"location", "../../f?x=1"}], ""},
        "https://api.invalid/a/f?x=1" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "https://api.invalid/a/b/c",
        %{},
        nil
      )

    assert response.status_code == 200

    assert Enum.map(collect_hops(), &URI.to_string(&1.url)) == [
             "https://api.invalid/a/b/c",
             "https://api.invalid/a/b/d/e",
             "https://api.invalid/a/f?x=1"
           ]
  end

  test "bhv redirects 044 a cross-origin redirect keeps the SDK's own proxy credential and drops the caller's authorization and token headers" do
    client =
      routed_client(
        %{
          "http://origin.invalid/a" => {302, [{"location", "http://other.invalid/b"}], ""},
          "http://other.invalid/b" =>
            {200, [{"content-type", "application/json"}], ~s({"ok":true})}
        },
        proxy: "http://proxy-user:proxy-pass@proxy.invalid:3128"
      )

    proxy_header = PetstoreClient.DefaultApiClient.proxy_auth_header(client)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "http://origin.invalid/a",
      %{"Authorization" => "Bearer caller-secret", "X-Auth-Token" => "caller-token"},
      nil
    )

    assert [_first, second] = collect_hops()
    connect_options = Map.get(second.options, :connect_options, [])
    assert Keyword.get(connect_options, :proxy_headers) == [{"proxy-authorization", proxy_header}]
    assert Req.Request.get_header(second, "authorization") == []
    assert Req.Request.get_header(second, "x-auth-token") == []
  end

  test "bhv misc 124 a request body is not replayed across a 301 redirect from HTTPS to plain HTTP, and the call fails instead" do
    client =
      routed_client(%{
        "https://secure.invalid/start" => {301, [{"location", "http://plain.invalid/next"}], ""},
        "http://plain.invalid/next" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    assert_raise PetstoreClient.Errors.ApiError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :put,
        "https://secure.invalid/start",
        %{"Content-Type" => "application/json"},
        ~s({"x":1})
      )
    end

    assert [_first] = collect_hops()
  end

  test "bhv misc 128 a cross-origin redirect never removes the proxy credential that the shared transport applies to every request" do
    client =
      routed_client(
        %{
          "https://origin.invalid/a" => {302, [{"location", "https://other.invalid/b"}], ""},
          "https://other.invalid/b" =>
            {200, [{"content-type", "application/json"}], ~s({"ok":true})}
        },
        proxy: "http://proxy-user:proxy-pass@proxy.invalid:3128"
      )

    proxy_header = PetstoreClient.DefaultApiClient.proxy_auth_header(client)
    assert is_binary(proxy_header)

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "https://origin.invalid/a",
      %{},
      nil
    )

    assert [_first, second] = collect_hops()
    connect_options = Map.get(second.options, :connect_options, [])
    assert Keyword.get(connect_options, :proxy_headers) == [{"proxy-authorization", proxy_header}]
  end

  test "bhv misc 129 a proxy credential the SDK adds is not sent again when a redirect moves an HTTPS request to a different origin" do
    client =
      routed_client(
        %{
          "https://origin.invalid/a" => {302, [{"location", "https://other.invalid/b"}], ""},
          "https://other.invalid/b" =>
            {200, [{"content-type", "application/json"}], ~s({"ok":true})}
        },
        proxy: "http://proxy-user:proxy-pass@proxy.invalid:3128"
      )

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "https://origin.invalid/a",
      %{},
      nil
    )

    assert [_first, second] = collect_hops()
    assert Req.Request.get_header(second, "proxy-authorization") == []
  end

  test "bhv redirects 033 a redirect to a different port is a different origin and drops the credentials" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()
    authorization = "Bearer " <> "secret-token"

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      source_url,
      %{"Authorization" => authorization},
      nil
    )

    assert_receive {:source_headers, source_headers}, 5000
    assert source_headers["authorization"] == authorization
    assert_receive {:captured_headers, target_headers}, 5000
    refute Map.has_key?(target_headers, "authorization")
  end

  test "bhv redirects 026 throws ApiError when maxRedirects is exceeded" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 0)
    client = PetstoreClient.DefaultApiClient.new(transport)

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil)
      end

    assert err.status_code == 302
  end

  test "bhv redirects 010 a 3xx whose Location is absent or unparseable comes back as the response, never an exception" do
    client = PetstoreClient.DefaultApiClient.new()

    no_location = start_server(302, "text/plain", "")

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, no_location, %{}, nil).status_code ==
             302

    for location <- ["http://[bad", "http:///nohost"] do
      {source_url, _} = start_redirect_server(302, location)

      assert PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil).status_code ==
               302
    end
  end

  test "bhv redirects 019 redirect refusal messages never carry a query-parameter credential" do
    {source_url, _} = start_redirect_server(302, "file:///etc/passwd?api_key=SECRET")

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil)
      end

    refute err.message =~ "SECRET"
  end

  test "bhv errors 077 redact_url drops the query, userinfo and fragment" do
    assert PetstoreClient.DefaultApiClient.redact_url(
             "https://user:secret@api.example.com:8443/v1/items?api_key=k#frag"
           ) == "https://api.example.com:8443/v1/items"

    assert PetstoreClient.DefaultApiClient.redact_url("http://h.example:8080/a/b") ==
             "http://h.example:8080/a/b"
  end

  # A malformed or non-HTTP request URL is a caller mistake: ArgumentError,
  # never a NetworkError.
  test "bhv errors 040 malformed request URL raises ArgumentError" do
    client = PetstoreClient.DefaultApiClient.new()

    for url <- ["http://[::1", "file:///etc/passwd", "not a url"] do
      err =
        assert_raise ArgumentError, fn ->
          PetstoreClient.DefaultApiClient.send_request(client, :get, url, %{}, nil)
        end

      refute PetstoreClient.Errors.OpenAPIError.open_api_error?(err)
    end
  end

  # ca-cert-fail-fast: an explicitly configured CA certificate path that cannot
  # be read or parsed must fail fast at construction rather than silently
  # falling back to the system trust store (security theater). It is a
  # configuration mistake, so it raises ArgumentError, not ApiError.
  test "bhv errors 041 non-existent caCertPath raises ArgumentError at construction" do
    transport = PetstoreClient.TransportOptions.new(ca_cert_path: "/nonexistent/ca.pem")

    err =
      assert_raise ArgumentError, fn ->
        PetstoreClient.DefaultApiClient.new(transport)
      end

    refute PetstoreClient.Errors.OpenAPIError.open_api_error?(err)
  end

  test "bhv transport 077 a ca certificate path that names a directory fails when the client is built, naming that path" do
    dir = Path.join(System.tmp_dir!(), "ca-dir-#{System.unique_integer([:positive])}")
    File.mkdir_p!(dir)
    on_exit(fn -> File.rm_rf(dir) end)

    err =
      assert_raise ArgumentError, fn ->
        PetstoreClient.DefaultApiClient.new(
          PetstoreClient.TransportOptions.new(ca_cert_path: dir)
        )
      end

    assert err.message =~ inspect(dir)
  end

  test "bhv errors 039 a caCertPath that is not PEM raises ArgumentError at construction" do
    path = Path.join(System.tmp_dir!(), "garbage-ca-#{System.unique_integer([:positive])}.pem")
    File.write!(path, "this is not a certificate")
    on_exit(fn -> File.rm(path) end)

    transport = PetstoreClient.TransportOptions.new(ca_cert_path: path)

    err =
      assert_raise ArgumentError, fn ->
        PetstoreClient.DefaultApiClient.new(transport)
      end

    assert err.message ==
             "failed to parse CA certificate from #{inspect(path)}: no PEM blocks found or unparseable"

    refute PetstoreClient.Errors.OpenAPIError.open_api_error?(err)
  end

  # A server that answers with a complete header block promising 100 body bytes,
  # sends 5 of them, then either closes the connection or stalls.
  defp start_partial_body_server(:close) do
    start_partial_body_server(fn socket -> :gen_tcp.close(socket) end)
  end

  defp start_partial_body_server(:stall) do
    start_partial_body_server(fn socket ->
      Process.sleep(3_000)
      :gen_tcp.close(socket)
    end)
  end

  defp start_partial_body_server(after_partial) when is_function(after_partial, 1) do
    {:ok, listen_socket} =
      :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])

    {:ok, port} = :inet.port(listen_socket)

    spawn(fn ->
      case :gen_tcp.accept(listen_socket, 5000) do
        {:ok, socket} ->
          :gen_tcp.recv(socket, 0, 2000)

          :gen_tcp.send(
            socket,
            "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: 100\r\n\r\nhello"
          )

          after_partial.(socket)

        _ ->
          :ok
      end

      :gen_tcp.close(listen_socket)
    end)

    Process.sleep(20)
    "http://127.0.0.1:#{port}"
  end

  # A connection that dies after the headers arrived is a NetworkError with no
  # status: the response never completed.
  test "bhv errors 038 a body truncated after the headers raises NetworkError with status 0" do
    base_url = start_partial_body_server(:close)
    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/cut", %{}, nil)
      end

    assert err.status_code == 0
  end

  test "bhv errors 043 a body-read failure after the headers keeps the transport error as the cause" do
    base_url = start_partial_body_server(:close)
    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/cut", %{}, nil)
      end

    assert err.cause != nil
  end

  test "bhv transport 029 a body that stalls after the headers raises NetworkTimeoutError with status 0" do
    base_url = start_partial_body_server(:stall)
    transport = PetstoreClient.TransportOptions.new(timeout: 300)
    client = PetstoreClient.DefaultApiClient.new(transport)

    err =
      assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/stall", %{}, nil)
      end

    assert err.status_code == 0
  end

  # network-error: a request that gets no HTTP response (connection refused)
  # raises NetworkError with status 0, keeping the Req exception as `cause`.
  # Req's default transient retry is off, so it fails once and fast.
  test "bhv transport 032 connection refused raises NetworkError" do
    {:ok, socket} = :gen_tcp.listen(0, [:binary, active: false])
    {:ok, port} = :inet.port(socket)
    :ok = :gen_tcp.close(socket)

    client = PetstoreClient.DefaultApiClient.new()
    started = System.monotonic_time(:millisecond)

    err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:#{port}/refused",
          %{},
          nil
        )
      end

    assert err.status_code == 0
    assert %Req.TransportError{} = err.cause
    assert PetstoreClient.Errors.OpenAPIError.open_api_error?(err)
    assert PetstoreClient.Errors.ApiError.api_error?(err)

    assert System.monotonic_time(:millisecond) - started < 2_000,
           "the request must not be retried"
  end

  # network-timeout-error: a request that exceeds the configured timeout
  # raises NetworkTimeoutError with status 0.
  test "bhv errors 078 a network failure message and its cause never show the query string" do
    {:ok, socket} = :gen_tcp.listen(0, [:binary, active: false])
    {:ok, port} = :inet.port(socket)
    :ok = :gen_tcp.close(socket)

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:#{port}/items?token=secretvalue",
          %{},
          nil
        )
      end

    refute Exception.message(err) =~ "secretvalue"
    refute inspect(err) =~ "secretvalue"
  end

  test "bhv transport 058 a timeout raises the network timeout error" do
    {:ok, socket} = :gen_tcp.listen(0, [:binary, active: false, reuseaddr: true])
    {:ok, port} = :inet.port(socket)

    # Accept and hold the connection without ever answering.
    spawn(fn ->
      {:ok, conn} = :gen_tcp.accept(socket)
      Process.sleep(5_000)
      :gen_tcp.close(conn)
    end)

    transport = PetstoreClient.TransportOptions.new(timeout: 200)
    client = PetstoreClient.DefaultApiClient.new(transport)

    err =
      assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:#{port}/slow",
          %{},
          nil
        )
      end

    assert err.status_code == 0
    assert PetstoreClient.Errors.OpenAPIError.open_api_error?(err)
    # A NetworkTimeoutError is a NetworkError, which is an ApiError.
    assert PetstoreClient.Errors.NetworkError.network_error?(err)
    assert PetstoreClient.Errors.ApiError.api_error?(err)
  end

  # Cancellation is the process exit that ends the call: a caller shut down
  # while its request is in flight ends with no reply, and the SDK never
  # surfaces an error of its own for it.
  test "bhv transport 060 cancelling an in-flight call aborts the request without reporting a timeout" do
    {:ok, socket} = :gen_tcp.listen(0, [:binary, active: false, reuseaddr: true])
    {:ok, port} = :inet.port(socket)
    test_pid = self()

    # Accept and hold the connection without ever answering.
    spawn(fn ->
      {:ok, conn} = :gen_tcp.accept(socket)
      send(test_pid, :request_accepted)
      Process.sleep(5_000)
      :gen_tcp.close(conn)
    end)

    client =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(timeout: 30_000))

    task =
      Task.async(fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:#{port}/slow",
          %{},
          nil
        )
      end)

    assert_receive :request_accepted, 5_000
    ref = task.ref
    assert Task.shutdown(task, :brutal_kill) == nil
    refute_receive {^ref, _reply}, 100
    :gen_tcp.close(socket)
  end

  # A server that reads the request, reports it and then reports whether the peer hung up.
  defp start_watching_server do
    {:ok, socket} = :gen_tcp.listen(0, [:binary, active: false, reuseaddr: true])
    {:ok, port} = :inet.port(socket)
    test_pid = self()

    spawn(fn ->
      {:ok, conn} = :gen_tcp.accept(socket)
      {:ok, _request} = :gen_tcp.recv(conn, 0, 5_000)
      send(test_pid, :request_received)
      send(test_pid, {:peer, :gen_tcp.recv(conn, 0, 5_000)})
    end)

    {socket, port}
  end

  defp start_caller(port, timeout) do
    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(timeout: timeout, max_retries: 0)
      )

    spawn(fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "http://127.0.0.1:#{port}/slow",
        %{},
        nil
      )
    end)
  end

  test "bhv transport 084 ending the calling process stops the in-flight request at once" do
    {socket, port} = start_watching_server()
    pid = start_caller(port, 30_000)
    ref = Process.monitor(pid)

    assert_receive :request_received, 5_000
    Process.exit(pid, :kill)
    assert_receive {:DOWN, ^ref, :process, ^pid, :killed}, 1_000
    assert_receive {:peer, {:error, :closed}}, 5_000
    :gen_tcp.close(socket)
  end

  test "bhv transport 083 a cancellation of the owning process aborts a request already in flight" do
    {socket, port} = start_watching_server()
    pid = start_caller(port, 30_000)

    assert_receive :request_received, 5_000
    Process.exit(pid, :shutdown)
    assert_receive {:peer, {:error, :closed}}, 5_000
    :gen_tcp.close(socket)
  end

  test "bhv misc 262 cancelling the pending request surfaces as the process exit and is never wrapped" do
    {socket, port} = start_watching_server()
    pid = start_caller(port, 30_000)
    ref = Process.monitor(pid)

    assert_receive :request_received, 5_000
    Process.exit(pid, :kill)
    assert_receive {:DOWN, ^ref, :process, ^pid, reason}, 1_000
    assert reason == :killed
    :gen_tcp.close(socket)
  end

  test "bhv transport 085 a timeout still raises the network timeout error when nothing ever cancels the call" do
    {socket, port} = start_watching_server()

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(timeout: 300, max_retries: 0)
      )

    task =
      Task.async(fn ->
        try do
          PetstoreClient.DefaultApiClient.send_request(
            client,
            :get,
            "http://127.0.0.1:#{port}/slow",
            %{},
            nil
          )
        rescue
          error -> error
        end
      end)

    assert %PetstoreClient.Errors.NetworkTimeoutError{} = Task.await(task, 5_000)
    :gen_tcp.close(socket)
  end

  test "bhv transport 068 a call made with a cancellation that has already happened raises the cancellation error and sends no request" do
    {:ok, socket} = :gen_tcp.listen(0, [:binary, active: false, reuseaddr: true])
    {:ok, port} = :inet.port(socket)

    client =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(max_retries: 0))

    token = PetstoreClient.CancellationToken.new()
    :ok = PetstoreClient.CancellationToken.cancel(token)

    assert_raise PetstoreClient.Errors.CancelledError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "http://127.0.0.1:#{port}/slow",
        %{},
        nil,
        cancellation_token: token
      )
    end

    assert :gen_tcp.accept(socket, 200) == {:error, :timeout}
    :gen_tcp.close(socket)
  end

  # The request runs in a task of the calling process: the call's token reaches
  # it, the caller is in its `$callers` (the caller context a task inherits),
  # and cancelling the token kills that task.
  test "bhv transport 069 the call's cancellation and its caller context reach the transport request, and cancelling the call cancels that request" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:in_flight, self(), Process.get(:"$callers")})
      Process.sleep(30_000)
      {request, Req.Response.new(status: 200)}
    end

    transport =
      PetstoreClient.TransportOptions.new(
        max_retries: 0,
        timeout: 60_000,
        req_options: [adapter: adapter]
      )

    client = PetstoreClient.DefaultApiClient.new(transport)
    token = PetstoreClient.CancellationToken.new()

    task =
      Task.async(fn ->
        try do
          PetstoreClient.DefaultApiClient.send_request(
            client,
            :get,
            "http://127.0.0.1:1/slow",
            %{},
            nil,
            cancellation_token: token
          )
        rescue
          error -> error
        end
      end)

    assert_receive {:in_flight, request_pid, callers}, 5_000
    assert task.pid in callers
    ref = Process.monitor(request_pid)
    :ok = PetstoreClient.CancellationToken.cancel(token)

    assert_receive {:DOWN, ^ref, :process, ^request_pid, :killed}, 1_000
    assert %PetstoreClient.Errors.CancelledError{} = Task.await(task, 1_000)
  end

  test "bhv misc 153 a cancellation set on the client or on the call cancels the same in-flight request" do
    for place <- [:client, :call] do
      {socket, port} = start_watching_server()
      token = PetstoreClient.CancellationToken.new()

      {transport, call} =
        if place == :client,
          do: {[cancellation_token: token], []},
          else: {[], [cancellation_token: token]}

      client =
        PetstoreClient.DefaultApiClient.new(
          PetstoreClient.TransportOptions.new([timeout: 30_000, max_retries: 0] ++ transport)
        )

      task =
        Task.async(fn ->
          try do
            PetstoreClient.DefaultApiClient.send_request(
              client,
              :get,
              "http://127.0.0.1:#{port}/slow",
              %{},
              nil,
              call
            )
          rescue
            error -> error
          end
        end)

      assert_receive :request_received, 5_000
      :ok = PetstoreClient.CancellationToken.cancel(token)

      assert %PetstoreClient.Errors.CancelledError{} = Task.await(task, 1_000),
             "cancelled through the #{place}"

      assert_receive {:peer, {:error, :closed}}, 5_000
      :gen_tcp.close(socket)
    end
  end

  test "bhv misc 029 a deadline the caller sets around the call is the caller's own timeout, never an SDK error" do
    {socket, port} = start_watching_server()

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(timeout: 30_000, max_retries: 0)
      )

    task =
      Task.async(fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:#{port}/slow",
          %{},
          nil
        )
      end)

    assert {:timeout, _} = catch_exit(Task.await(task, 200))
    Task.shutdown(task, :brutal_kill)
    :gen_tcp.close(socket)
  end

  # The one `:timeout` option arms four separate deadlines, and each of them
  # must classify as NetworkTimeoutError. Three are Mint/Req timeouts that
  # arrive as `%Req.TransportError{reason: :timeout}`; the pool checkout is a
  # `%Finch.Error{reason: :pool_timeout}`, which used to miss the transport
  # clause entirely and surface the same expired deadline as a NetworkError.
  test "bhv transport 031 connect deadline raises network timeout exception" do
    for cause <- [
          %Req.TransportError{reason: :timeout},
          %Finch.Error{reason: :pool_timeout}
        ] do
      err = PetstoreClient.DefaultApiClient.classify_transport_error(cause)

      assert %PetstoreClient.Errors.NetworkTimeoutError{} = err
      assert err.status_code == 0
      assert err.cause == cause
      assert PetstoreClient.Errors.NetworkError.network_error?(err)
    end
  end

  test "bhv errors 083 an unreadable CA certificate path fails at construction with an error that names the path" do
    path = "/nonexistent/ca-#{System.unique_integer([:positive])}.pem"
    transport = PetstoreClient.TransportOptions.new(ca_cert_path: path)

    err = assert_raise ArgumentError, fn -> PetstoreClient.DefaultApiClient.new(transport) end

    assert err.message ==
             "failed to read CA certificate from #{inspect(path)}: no such file or directory"
  end

  test "bhv misc 270 a missing CA certificate file is rejected even when certificate verification is disabled" do
    path = "/nonexistent/ca-#{System.unique_integer([:positive])}.pem"
    transport = PetstoreClient.TransportOptions.new(verify_ssl: false, ca_cert_path: path)

    err = assert_raise ArgumentError, fn -> PetstoreClient.DefaultApiClient.new(transport) end

    assert err.message =~ inspect(path)
  end

  test "bhv transport 072 a deadline that expires while sending the body raises the timeout error, a refused connection does not" do
    timeout_adapter = fn request -> {request, %Req.TransportError{reason: :timeout}} end

    timing_out =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(req_options: [adapter: timeout_adapter])
      )

    err =
      assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          timing_out,
          :post,
          "http://custom.invalid/upload",
          %{},
          "payload"
        )
      end

    assert err.status_code == 0

    refused_adapter = fn request -> {request, %Req.TransportError{reason: :econnrefused}} end

    refusing =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(req_options: [adapter: refused_adapter])
      )

    assert_raise PetstoreClient.Errors.NetworkError, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        refusing,
        :post,
        "http://custom.invalid/upload",
        %{},
        "payload"
      )
    end
  end

  test "bhv transport 065 a configured CA bundle replaces the system trust store instead of adding to it" do
    ca_cert_path = System.fetch_env!("CA_CERT_PATH")
    transport = PetstoreClient.TransportOptions.new(ca_cert_path: ca_cert_path)

    # Erlang's ssl trusts exactly the cacertfile when one is given and loads
    # no system roots, so the pinned bundle is the whole trust store.
    transport_opts =
      transport
      |> PetstoreClient.DefaultApiClient.request_options()
      |> Keyword.fetch!(:connect_options)
      |> Keyword.fetch!(:transport_opts)

    assert transport_opts[:verify] == :verify_peer
    assert transport_opts[:cacertfile] == String.to_charlist(ca_cert_path)
    refute Keyword.has_key?(transport_opts, :cacerts)
  end

  # Every deadline this client is allowed to set is armed from the single
  # `:timeout` option: the idle timer and the connect handshake. Leaving one of
  # them at the library's own default is what makes the same expired budget
  # surface under two different types.
  test "bhv transport 071 the timeout option arms every deadline the stack has" do
    transport = PetstoreClient.TransportOptions.new(timeout: 3_000)
    opts = PetstoreClient.DefaultApiClient.request_options(transport)

    assert Keyword.get(opts, :receive_timeout) == 3_000
    assert Keyword.get(Keyword.get(opts, :connect_options, []), :timeout) == 3_000
    # The pool checkout cannot be armed from here: Req keeps `:pool_timeout`
    # under `:finch` and refuses `:finch` alongside `:connect_options`. It is
    # covered by classification instead, above.
    refute Keyword.has_key?(opts, :finch)
  end

  test "bhv redirects 037 a redirect to the explicit default port of the same origin keeps the Authorization header" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:hop, request.url.path, Req.Request.get_header(request, "authorization")})

      case request.url.path do
        "/first" ->
          {request,
           Req.Response.new(
             status: 302,
             headers: [{"location", "https://custom.invalid:443/second"}],
             body: ""
           )}

        _ ->
          {request, Req.Response.new(status: 200, body: "")}
      end
    end

    transport = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
    client = PetstoreClient.DefaultApiClient.new(transport)

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "https://custom.invalid/first",
        %{"Authorization" => "Bearer secret"},
        nil
      )

    assert response.status_code == 200
    assert_receive {:hop, "/first", ["Bearer secret"]}
    assert_receive {:hop, "/second", ["Bearer secret"]}
  end

  test "bhv redirects 015 send_request/6 with no_redirect: true returns the raw 302 response" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        source_url,
        %{},
        nil,
        no_redirect: true
      )

    assert response.status_code == 302
    # And nothing should have hit the target server.
    refute_receive {:captured_headers, _}, 200
  end

  test "bhv redirects 022 send_request/6 with no_redirect: true returns the raw 308 response" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(308, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :post,
        source_url,
        %{},
        "grant_type=client_credentials",
        no_redirect: true
      )

    assert response.status_code == 308
    refute_receive {:captured_headers, _}, 200
  end

  test "bhv redirects 014 no_redirect: false follows the redirect to completion" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(307, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        source_url,
        %{},
        nil,
        no_redirect: false
      )

    assert response.status_code == 200
    assert_receive {:captured_headers, _}, 5000
  end

  # ── Redirect exhaustion raises loudly ──────────────────────────────────────

  # Always answers with a 302 pointing back at itself so the redirect budget is
  # exhausted while the response is still a 3xx. Handles up to `max_conns`
  # connections then stops.
  defp start_infinite_redirect_server(max_conns) do
    {:ok, listen_socket} =
      :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])

    {:ok, port} = :inet.port(listen_socket)
    loc = "http://127.0.0.1:#{port}/loop"

    spawn(fn ->
      # `_ =` because the fold's result is not used: the accept loop runs for
      # its side effects and Credo rejects a discarded `Enum` return value.
      _ =
        Enum.reduce_while(1..max_conns, :ok, fn _, _ ->
          case :gen_tcp.accept(listen_socket, 5000) do
            {:ok, socket} ->
              :gen_tcp.recv(socket, 0, 2000)

              response =
                "HTTP/1.1 302 Found\r\n" <>
                  "Location: #{loc}\r\n" <>
                  "Content-Length: 0\r\n" <>
                  "Connection: close\r\n" <>
                  "\r\n"

              :gen_tcp.send(socket, response)
              :gen_tcp.close(socket)
              {:cont, :ok}

            _ ->
              {:halt, :ok}
          end
        end)

      :gen_tcp.close(listen_socket)
    end)

    Process.sleep(20)
    "http://127.0.0.1:#{port}"
  end

  test "bhv redirects 018 raises ApiError when the redirect budget is exhausted" do
    base_url = start_infinite_redirect_server(10)

    transport =
      PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 2)

    client = PetstoreClient.DefaultApiClient.new(transport)

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/loop", %{}, nil)
      end

    assert err.status_code == 302
  end

  test "bhv transport 033 Content-Encoding: identity passes the body through undecoded" do
    base_url = start_server(200, "text/plain", "plain", [{"Content-Encoding", "identity"}])
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/plain", %{}, nil)

    assert response.body == "plain"
    assert response.headers["content-encoding"] == "identity"
    assert response.headers["content-length"] == "5"
  end

  # ── Gap AL — Content-Encoding lie (gzip header, non-gzip body) ─────────────
  #
  # Canonical cross-SDK scenario: a server advertises `Content-Encoding: gzip`
  # but sends a plain (non-gzip) body. The client MUST surface the SDK's typed
  # ApiError — no crash (dart) and no silent corrupt passthrough
  # (csharp/kotlin/node/swift/elixir). Buggy before the fix in those six;
  # java/python/ruby/go/php already wrap the decompression failure. Canonical =
  # wrap as ApiError. RED before the elixir fix (the non-magic-bytes gunzip
  # clause returned the corrupt bytes verbatim), GREEN after.
  test "bhv transport 030 Gap AL: surfaces ApiError when gzip header lies about a plain body" do
    base_url =
      start_server(
        200,
        "application/json",
        "this is not gzip-compressed data",
        [{"Content-Encoding", "gzip"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/gz", %{}, nil)
      end

    # The response arrived, so the error carries its real status code and is
    # never a NetworkError.
    assert err.status_code == 200
    # A response arrived, so the headers are kept: nil would mean that none did.
    assert err.response_headers["content-encoding"] == "gzip"
    refute PetstoreClient.Errors.NetworkError.network_error?(err)
  end

  # An unrecognised Content-Encoding the client cannot decode hits the
  # decompressor's default clause and must surface a typed ApiError carrying the
  # response status, never a NetworkError and never the body still encoded.
  test "bhv transport 074 a response compressed with a codec whose library is not installed raises an error, never the encoded body" do
    base_url =
      start_server(
        200,
        "application/octet-stream",
        <<0x0B, 0x02, 0x80, 0x03>>,
        [{"Content-Encoding", "br"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "#{base_url}/compressed",
          %{},
          nil
        )
      end

    assert err.status_code == 200
    assert err.message == "Received a br-encoded response but the br library is unavailable"
  end

  test "bhv errors 042 unsupported Content-Encoding surfaces ApiError with the real status" do
    base_url =
      start_server(
        200,
        "application/json",
        "payload",
        [{"Content-Encoding", "made-up-codec"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/enc", %{}, nil)
      end

    assert err.status_code == 200
    refute PetstoreClient.Errors.NetworkError.network_error?(err)
  end

  # Gap AL — empty body declared gzip passes through as empty.
  # A zero-byte body that still advertises `Content-Encoding: gzip` has nothing
  # to inflate. The client must return the empty body unchanged, never raise on
  # the absent gzip stream.
  test "bhv transport 037 empty body declared gzip passes through as empty" do
    base_url =
      start_server(
        200,
        "application/json",
        <<>>,
        [{"Content-Encoding", "gzip"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/gz", %{}, nil)

    assert response.status_code == 200
    assert response.body == ""
  end

  # A body that carries the gzip magic bytes but is truncated is also a
  # response that arrived but cannot be used.
  test "bhv transport 073 corrupt gzip body with the magic bytes raises ApiError with the real status" do
    base_url =
      start_server(
        503,
        "application/json",
        <<0x1F, 0x8B, 0x08, 0x00>> <> "truncated",
        [{"Content-Encoding", "gzip"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/gz", %{}, nil)
      end

    assert err.status_code == 503
  end

  # HTTP "deflate" is the zlib-wrapped format (RFC 1950).
  test "bhv transport 035 decompresses a zlib-wrapped deflate response" do
    base_url =
      start_server(
        200,
        "text/plain",
        :zlib.compress("deflated body"),
        [{"Content-Encoding", "deflate"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/df", %{}, nil)

    assert response.status_code == 200
    assert response.body == "deflated body"
  end

  test "bhv transport 049 a raw headerless deflate body raises ApiError with the real status" do
    base_url =
      start_server(
        200,
        "text/plain",
        :zlib.zip("deflated body"),
        [{"Content-Encoding", "deflate"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiError, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/df", %{}, nil)
      end

    assert err.status_code == 200
    assert err.message =~ "Failed to decompress deflate response body"
    refute PetstoreClient.Errors.NetworkError.network_error?(err)
  end

  # Without a caller-supplied Accept-Encoding the client advertises exactly the
  # codecs it can decode: gzip and deflate always, br only with the optional
  # :brotli NIF loaded, zstd only on an OTP that ships :zstd.
  test "bhv serializationwire 029 advertises the codecs it can decode in Accept-Encoding by default" do
    {base_url, _port} = start_header_capture_server()
    client = PetstoreClient.DefaultApiClient.new()
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000

    advertised = String.split(headers["accept-encoding"], ", ")

    assert Enum.take(advertised, 2) == ["gzip", "deflate"]
    assert "br" in advertised == Code.ensure_loaded?(:brotli)
    assert "zstd" in advertised == Code.ensure_loaded?(:zstd)
    assert length(advertised) == 2 + Enum.count(["br", "zstd"], &(&1 in advertised))
  end

  test "bhv transport 045 a caller-supplied Accept-Encoding is sent as given" do
    {base_url, _port} = start_header_capture_server()
    client = PetstoreClient.DefaultApiClient.new()

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "#{base_url}/test",
      %{"Accept-Encoding" => "identity"},
      nil
    )

    assert_receive {:captured_headers, headers}, 5000
    assert headers["accept-encoding"] == "identity"
  end

  # A redirect's origin is scheme + host + port, and an implicit default port is
  # the same origin as the explicit one: credentials must not be stripped on
  # https://h -> https://h:443.
  test "bhv redirects 030 same_origin? treats an implicit and an explicit default port as one origin" do
    assert PetstoreClient.DefaultApiClient.same_origin?(
             "https://h.example/a",
             "https://h.example:443/b"
           )

    assert PetstoreClient.DefaultApiClient.same_origin?(
             "https://h.example:443/a",
             "https://h.example/b"
           )

    assert PetstoreClient.DefaultApiClient.same_origin?(
             "http://h.example/a",
             "http://h.example:80/b"
           )

    assert PetstoreClient.DefaultApiClient.same_origin?(
             "https://H.Example/a",
             "https://h.example/b"
           )
  end

  test "bhv redirects 034 same_origin? separates a different scheme, host or port" do
    refute PetstoreClient.DefaultApiClient.same_origin?(
             "https://h.example/a",
             "http://h.example/b"
           )

    refute PetstoreClient.DefaultApiClient.same_origin?(
             "https://h.example/a",
             "https://other.example/b"
           )

    refute PetstoreClient.DefaultApiClient.same_origin?(
             "https://h.example/a",
             "https://h.example:8443/b"
           )

    refute PetstoreClient.DefaultApiClient.same_origin?(
             "https://h.example:443/a",
             "http://h.example:80/b"
           )

    refute PetstoreClient.DefaultApiClient.same_origin?("/relative", "https://h.example/b")
  end

  # ── Multipart filename directive (Gap BI / Gap F) ──────────────────────────

  test "bhv serializationwire 044 build_content_disposition emits RFC 5987 filename* for non-ASCII names" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "日本.pdf")
    assert String.contains?(cd, "filename*=UTF-8''")
    assert String.contains?(cd, "%E6%97%A5%E6%9C%AC")
    assert String.contains?(cd, "filename=\"")
  end

  test "bhv serialization 124 a non-ASCII multipart filename is sent with an ASCII fallback and an RFC 5987 encoded form" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "日本.pdf")
    assert String.contains?(cd, "filename=\"__.pdf\""), "Expected the ASCII fallback, got: #{cd}"

    assert String.contains?(cd, "filename*=UTF-8''%E6%97%A5%E6%9C%AC.pdf"),
           "Expected the RFC 5987 form, got: #{cd}"

    assert PetstoreClient.DefaultApiClient.build_content_disposition("doc", "résumé.pdf") =~
             "filename*=UTF-8''r%C3%A9sum%C3%A9.pdf"
  end

  test "bhv serializationwire 028 build_content_disposition falls back to one underscore per code point" do
    assert PetstoreClient.DefaultApiClient.build_content_disposition("file", "résumé*(1).pdf") ==
             ~s|Content-Disposition: form-data; name="file"; filename="r_sum_*(1).pdf"; | <>
               "filename*=UTF-8''r%C3%A9sum%C3%A9%2A%281%29.pdf"

    assert PetstoreClient.DefaultApiClient.build_content_disposition("file", "😀.png") ==
             ~s|Content-Disposition: form-data; name="file"; filename="_.png"; | <>
               "filename*=UTF-8''%F0%9F%98%80.png"
  end

  test "bhv serializationwire 041 build_content_disposition omits filename* for ASCII-only names" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "file.png")
    assert String.contains?(cd, "filename=\"file.png\"")
    refute String.contains?(cd, "filename*=")
  end

  test "bhv serializationwire 042 build_content_disposition backslash-escapes quotes in the filename" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "a\"b.txt")
    assert String.contains?(cd, "a\\\"b.txt")
  end

  test "bhv serializationwire 043 build_content_disposition rejects filenames containing CRLF" do
    for bad <- ["a\rb.pdf", "a\nb.pdf", "a\r\nb.pdf"] do
      assert_raise ArgumentError, fn ->
        PetstoreClient.DefaultApiClient.build_content_disposition("file", bad)
      end
    end

    # ASCII filename does not raise.
    PetstoreClient.DefaultApiClient.build_content_disposition("file", "file.png")
  end

  test "bhv serializationwire 050 build_content_disposition rejects filenames containing NUL" do
    assert_raise ArgumentError, fn ->
      PetstoreClient.DefaultApiClient.build_content_disposition("file", "a" <> <<0>> <> "b.pdf")
    end
  end

  # ── 4.8: format:time / format:duration round-trip ──────────────────────────

  describe "4.8 format: time" do
    test "bhv langelixir 050 stringify/1 emits ISO-8601 for Time.t()" do
      t = ~T[12:30:45]
      assert PetstoreClient.ObjectSerializer.stringify(t) == "12:30:45"
    end

    test "bhv serialization 041 convert_to_type parses ISO-8601 to Time.t() under typespec key" do
      result = PetstoreClient.ObjectSerializer.convert_to_type("12:30:45", "Time.t()")
      assert %Time{} = result
      assert result.hour == 12 and result.minute == 30 and result.second == 45
    end

    test "bhv langelixir 051 convert_to_type parses ISO-8601 to Time.t() under bare key" do
      result = PetstoreClient.ObjectSerializer.convert_to_type("12:30:45", "Time")
      assert %Time{} = result
    end

    test "bhv langelixir 052 a time value survives a round trip through sanitising and back" do
      t = ~T[09:00:00]
      sanitized = PetstoreClient.ObjectSerializer.sanitize_for_serialization(t)
      assert is_binary(sanitized)
      assert PetstoreClient.ObjectSerializer.convert_to_type(sanitized, "Time.t()") == t
    end
  end

  describe "4.8 format: duration" do
    test "bhv langelixir 053 convert_to_type parses protobuf duration to Duration.t() under typespec key" do
      result = PetstoreClient.ObjectSerializer.convert_to_type("5400s", "Duration.t()")
      assert %Duration{second: 5400} = result
    end

    test "bhv langelixir 054 a duration value survives a round trip through sanitising and back" do
      original = Duration.new!(hour: 2)
      sanitized = PetstoreClient.ObjectSerializer.sanitize_for_serialization(original)
      assert is_binary(sanitized)
      parsed = PetstoreClient.ObjectSerializer.convert_to_type(sanitized, "Duration.t()")
      assert %Duration{} = parsed
    end

    # A NEGATIVE duration must serialize with a leading minus and round-trip
    # back to the same signed total — the protobuf-JSON grammar allows `-?`.
    test "bhv serializationobject 105 negative duration carries the sign and round-trips" do
      d = Duration.new!(second: -90)
      pb = PetstoreClient.ObjectSerializer.stringify(d)
      assert pb == "-90s"
      parsed = PetstoreClient.ObjectSerializer.convert_to_type(pb, "Duration.t()")
      assert %Duration{} = parsed
      assert parsed.second == -90
    end

    # A sub-0.0001s magnitude must emit fixed-point fractional digits, never
    # scientific notation (e.g. "0.00005s", not "5.0e-5s"). 50 microseconds is
    # below 1e-4 seconds and exercises the fractional padding path.
    test "bhv langelixir 055 sub-0.0001s magnitude emits fixed-point digits, no scientific notation" do
      d = Duration.new!(microsecond: {50, 6})
      pb = PetstoreClient.ObjectSerializer.stringify(d)
      assert pb == "0.000050s"
      refute pb =~ ~r/[eE]/, "duration must not use scientific notation: #{pb}"
      parsed = PetstoreClient.ObjectSerializer.convert_to_type(pb, "Duration.t()")
      assert {micros, _precision} = parsed.microsecond
      assert micros == 50
    end
  end

  describe "multipart parts" do
    test "bhv serializationwire 048 primitives are plain text parts and only a map is an application/json part" do
      body =
        PetstoreClient.DefaultApiClient.build_multipart_body(
          [
            {"flag", true},
            {"count", 3},
            {"at", ~U[2024-01-15 10:30:00Z]},
            {"day", ~D[2024-01-15]},
            {"kind", :sample},
            {"item", %{"k" => "v"}}
          ],
          "b"
        )

      assert body ==
               ~s(--b\r\nContent-Disposition: form-data; name="flag"\r\n\r\ntrue\r\n) <>
                 ~s(--b\r\nContent-Disposition: form-data; name="count"\r\n\r\n3\r\n) <>
                 ~s(--b\r\nContent-Disposition: form-data; name="at"\r\n\r\n2024-01-15T10:30:00.000+00:00\r\n) <>
                 ~s(--b\r\nContent-Disposition: form-data; name="day"\r\n\r\n2024-01-15\r\n) <>
                 ~s(--b\r\nContent-Disposition: form-data; name="kind"\r\n\r\nsample\r\n) <>
                 ~s(--b\r\nContent-Disposition: form-data; name="item"\r\n) <>
                 ~s(Content-Type: application/json\r\n\r\n{"k":"v"}\r\n) <>
                 "--b--\r\n"
    end
  end

  describe "multipart raw bytes" do
    test "bhv serializationwire 056 a raw bytes part without an extension is application/octet-stream" do
      body =
        PetstoreClient.DefaultApiClient.build_multipart_body([{"blob", {:raw, <<1, 2, 3>>}}], "b")

      assert body ==
               ~s(--b\r\nContent-Disposition: form-data; name="blob"; filename="blob"\r\n) <>
                 "Content-Type: application/octet-stream\r\n\r\n" <>
                 <<1, 2, 3>> <> "\r\n--b--\r\n"
    end
  end

  describe "redirect_method/2 (RFC 9110 section 15.4)" do
    test "bhv redirects 029 a redirect rewrites the method only as RFC 9110 section 15.4 allows" do
      assert DefaultApiClient.redirect_method(301, :post) == :get
      assert DefaultApiClient.redirect_method(302, :post) == :get
      assert DefaultApiClient.redirect_method(303, :put) == :get
      assert DefaultApiClient.redirect_method(303, :head) == :head
      assert DefaultApiClient.redirect_method(307, :post) == :post
      assert DefaultApiClient.redirect_method(308, :delete) == :delete
    end

    test "bhv redirects 048 the 301 and 302 statuses turn only POST into GET" do
      for status <- [301, 302] do
        assert DefaultApiClient.redirect_method(status, :post) == :get
        assert DefaultApiClient.redirect_method(status, :put) == :put
        assert DefaultApiClient.redirect_method(status, :patch) == :patch
        assert DefaultApiClient.redirect_method(status, :delete) == :delete
        assert DefaultApiClient.redirect_method(status, :head) == :head
        assert DefaultApiClient.redirect_method(status, :get) == :get
      end
    end

    test "bhv redirects 036 a 303 redirect turns every method except HEAD into GET" do
      for method <- [:post, :put, :patch, :delete, :get] do
        assert DefaultApiClient.redirect_method(303, method) == :get
      end

      assert DefaultApiClient.redirect_method(303, :head) == :head
    end

    test "bhv redirects 049 a 307 or 308 keeps the method of the follow-up" do
      for status <- [307, 308], method <- [:post, :put, :patch, :delete, :get, :head] do
        assert DefaultApiClient.redirect_method(status, method) == method
      end
    end
  end

  describe "the ApiClient behaviour" do
    test "bhv lifecycle 038 close/1 is optional, so a minimal custom transport need not implement it" do
      optional = PetstoreClient.ApiClient.behaviour_info(:optional_callbacks)

      assert {:close, 1} in optional
      assert {:close, 1} in PetstoreClient.ApiClient.behaviour_info(:callbacks)
    end

    test "bhv langelixir 056 the default transport implements close/1" do
      assert Code.ensure_loaded?(PetstoreClient.DefaultApiClient)
      assert function_exported?(PetstoreClient.DefaultApiClient, :close, 1)
    end
  end

  test "bhv errors 098 a missing CA certificate path names the certificate and the not-found cause at construction" do
    path = "/nonexistent/ca-#{System.unique_integer([:positive])}.pem"
    transport = PetstoreClient.TransportOptions.new(ca_cert_path: path)

    error = assert_raise ArgumentError, fn -> PetstoreClient.DefaultApiClient.new(transport) end

    assert error.message =~ path
    assert error.message =~ "no such file or directory"
  end

  describe "misc multipart and charset" do
    test "bhv misc 095 a body with bytes invalid in its charset replaces each bad byte with U+FFFD" do
      assert PetstoreClient.DefaultApiClient.decode_text_body(
               <<"a", 0xFF, "b">>,
               "text/plain; charset=utf-8"
             ) == "a\uFFFDb"
    end

    test "bhv misc 096 a text part carries only its Content-Disposition header" do
      body = PetstoreClient.DefaultApiClient.build_multipart_body([{"note", "hi"}], "B")
      assert body =~ "Content-Disposition: form-data; name=\"note\""
      refute body =~ "Content-Transfer-Encoding"
    end

    test "bhv misc 097 each array element is sent as its own part in order, and a scalar field is sent as one part" do
      body = PetstoreClient.DefaultApiClient.build_multipart_body([{"tag", ["a", "b"]}], "B")
      assert length(Regex.scan(~r/name="tag"/, body)) == 2
      assert body =~ ~r/\r\n\r\na\r\n.*\r\n\r\nb\r\n/s

      scalar = PetstoreClient.DefaultApiClient.build_multipart_body([{"note", "x"}], "B")
      assert length(Regex.scan(~r/name="note"/, scalar)) == 1
    end
  end

  describe "multipart filename directive" do
    test "bhv misc 099 every multipart filename becomes one canonical content directive, with a quoted ASCII fallback and an extended form only when the name needs it" do
      directive = PetstoreClient.DefaultApiClient.build_content_disposition("file", "naïve.txt")
      assert directive =~ "filename*=UTF-8''na%C3%AFve.txt"
    end
  end

  test "bhv misc 125 a 307 redirect that upgrades HTTP to HTTPS keeps the body" do
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             "http://api.example.com/x",
             "https://api.example.com/y",
             ~s({"a":1})
           )
  end

  test "bhv misc 126 a HEAD request redirected by 303 is followed as HEAD" do
    assert PetstoreClient.DefaultApiClient.redirect_method(303, :head) == :head
  end

  test "bhv misc 127 a Location that holds only a query keeps the redirected path and replaces its query" do
    client =
      routed_client(%{
        "https://query.invalid/v1/items/1?page=1" => {302, [{"location", "?page=2"}], ""},
        "https://query.invalid/v1/items/1?page=2" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "https://query.invalid/v1/items/1?page=1",
      %{},
      nil
    )

    assert [_first, second] = collect_hops()
    assert URI.to_string(second.url) == "https://query.invalid/v1/items/1?page=2"
  end

  test "bhv misc 130 a credential removed by a cross-origin hop is not restored when a later hop returns to the original origin" do
    client =
      routed_client(%{
        "https://home.invalid/start" => {302, [{"location", "https://away.invalid/hop"}], ""},
        "https://away.invalid/hop" => {302, [{"location", "https://home.invalid/back"}], ""},
        "https://home.invalid/back" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "https://home.invalid/start",
      %{"Authorization" => "Bearer secret"},
      nil
    )

    assert [_first, _away, back] = collect_hops()
    refute Map.has_key?(back.headers, "authorization")
  end

  test "bhv misc 131 a supplied session follows a redirect under the SDK rules" do
    client =
      routed_client(%{
        "https://session.invalid/start" =>
          {302, [{"location", "https://session.invalid/landing"}], ""},
        "https://session.invalid/landing" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "https://session.invalid/start",
        %{},
        nil
      )

    assert response.status_code == 200
    assert [_first, _second] = collect_hops()
  end

  test "bhv misc 132 a per-call header with a credential word in its name is dropped on a cross-origin redirect" do
    client =
      routed_client(%{
        "https://call.invalid/start" => {302, [{"location", "https://other.invalid/end"}], ""},
        "https://other.invalid/end" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :get,
      "https://call.invalid/start",
      %{"X-Call-Token" => "abc"},
      nil
    )

    assert [_first, second] = collect_hops()
    refute Map.has_key?(second.headers, "x-call-token")
  end

  test "bhv misc 133 a 300 or 305 response with a Location is returned unfollowed" do
    for status <- [300, 305] do
      client =
        routed_client(%{
          "https://multi.invalid/start" =>
            {status, [{"location", "https://multi.invalid/elsewhere"}], ""}
        })

      assert PetstoreClient.DefaultApiClient.send_request(
               client,
               :get,
               "https://multi.invalid/start",
               %{},
               nil
             ).status_code ==
               status

      assert [_only] = collect_hops()
    end
  end

  test "bhv misc 165 a request body is replayed across a redirect that keeps the same plain-text scheme" do
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             "http://api.example.com/x",
             "http://api.example.com/y",
             ~s({"a":1})
           )
  end

  test "bhv misc 027 a transport failure with no HTTP response becomes a timeout or network error and keeps its cause" do
    closed = fn request -> {request, %Req.TransportError{reason: :closed}} end
    timed_out = fn request -> {request, %Req.TransportError{reason: :timeout}} end

    net_err =
      assert_raise PetstoreClient.Errors.NetworkError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          PetstoreClient.DefaultApiClient.new(
            PetstoreClient.TransportOptions.new(req_options: [adapter: closed])
          ),
          :get,
          "http://custom.invalid/drop",
          %{},
          nil
        )
      end

    assert %Req.TransportError{reason: :closed} = net_err.cause

    timeout_err =
      assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          PetstoreClient.DefaultApiClient.new(
            PetstoreClient.TransportOptions.new(req_options: [adapter: timed_out])
          ),
          :get,
          "http://custom.invalid/slow",
          %{},
          nil
        )
      end

    assert %Req.TransportError{reason: :timeout} = timeout_err.cause
  end

  test "bhv misc 030 a request whose deadline has already passed raises a timeout and never reaches the transport" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, :reached_transport)
      {request, Req.Response.new(status: 200, body: "")}
    end

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
      )

    past = System.monotonic_time(:millisecond) - 1

    error =
      assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://custom.invalid/echo",
          %{},
          nil,
          deadline: past
        )
      end

    assert error.message == "The call timed out before it was sent"

    refute_received :reached_transport
  end

  test "bhv misc 031 a proxy credential is sent to the proxy exactly when the proxy URL includes user information" do
    with_credentials =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(proxy: "http://user:pass@127.0.0.1:3128")
      )

    without_credentials =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(proxy: "http://127.0.0.1:3128")
      )

    assert PetstoreClient.DefaultApiClient.proxy_auth_header(with_credentials) ==
             "Basic " <> Base.encode64("user:pass")

    assert PetstoreClient.DefaultApiClient.proxy_auth_header(without_credentials) == nil
  end

  test "bhv misc 032 the raw response exposes its status code, body and headers under public names" do
    base_url =
      start_server(200, "application/json", ~s({"method":"GET"}), [
        {"X-Test-Header", "test-value"}
      ])

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/echo", %{}, nil)

    assert %PetstoreClient.ApiHttpResponse{} = response
    assert response.status_code == 200
    assert response.body == ~s({"method":"GET"})
    assert response.headers["x-test-header"] == "test-value"
  end

  test "bhv misc 037 a response body that is not decoded keeps its Content-Length header" do
    base_url = start_server(200, "text/plain", "", [{"Content-Encoding", "gzip"}])
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "#{base_url}/empty-gzip",
        %{},
        nil
      )

    assert response.headers["content-length"] == "0"
  end

  test "bhv misc 039 a well-formed gzip stream whose content is zero or empty is returned as that content" do
    client = PetstoreClient.DefaultApiClient.new()
    zero_url = start_server(200, "text/plain", :zlib.gzip("0"), [{"Content-Encoding", "gzip"}])
    blank_url = start_server(200, "text/plain", :zlib.gzip(""), [{"Content-Encoding", "gzip"}])

    assert PetstoreClient.DefaultApiClient.send_request(
             client,
             :get,
             "#{zero_url}/zero-gzip",
             %{},
             nil
           ).body == "0"

    assert PetstoreClient.DefaultApiClient.send_request(
             client,
             :get,
             "#{blank_url}/blank-gzip",
             %{},
             nil
           ).body == ""
  end

  test "bhv misc 040 response header names are returned in lower case" do
    base_url = start_server(200, "text/plain", "ok", [{"X-Test-Header", "test-value"}])
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/echo", %{}, nil)

    assert response.headers != %{}
    assert Enum.all?(Map.keys(response.headers), &(&1 == String.downcase(&1)))
  end

  test "bhv misc 041 a request with an HTTP method outside the standard set is sent with its body intact" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:sent, request})
      {request, Req.Response.new(status: 200, body: "")}
    end

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
      )

    PetstoreClient.DefaultApiClient.send_request(
      client,
      :propfind,
      "http://custom.invalid/echo",
      %{"Content-Type" => "application/json"},
      ~s({"key":"value"})
    )

    assert_receive {:sent, request}, 5000
    assert String.upcase(to_string(request.method)) == "PROPFIND"
    assert IO.iodata_to_binary(request.body) == ~s({"key":"value"})
  end

  # ── Streaming: binary responses read as they arrive ─────────────────────────

  # An in-process HTTP/1.1 server on a raw socket, so a test can stall a body,
  # cut it short or reset the connection, which neither the shared mock server
  # nor a plain HTTP server can do. `script` runs once per connection with the
  # server, the socket, the number of the connection (1 for the first) and the
  # request head.
  defmodule RawServer do
    @moduledoc false

    defstruct [:port, :state, :owner]

    def start(script) do
      owner = self()
      {:ok, state} = Agent.start_link(fn -> %{hits: 0, heads: [], handlers: []} end)

      pid =
        spawn_link(fn ->
          {:ok, listen} =
            :gen_tcp.listen(0, [
              :binary,
              packet: :raw,
              active: false,
              reuseaddr: true,
              backlog: 50
            ])

          {:ok, port} = :inet.port(listen)
          send(owner, {:listening, self(), port})
          accept_loop(listen, script, %__MODULE__{port: port, state: state, owner: owner})
        end)

      receive do
        {:listening, ^pid, port} -> %__MODULE__{port: port, state: state, owner: owner}
      end
    end

    defp accept_loop(listen, script, server) do
      case :gen_tcp.accept(listen) do
        {:ok, socket} ->
          handler = spawn(fn -> handle(socket, script, server) end)
          :ok = :gen_tcp.controlling_process(socket, handler)

          Agent.update(server.state, fn state ->
            %{state | handlers: [handler | state.handlers]}
          end)

          accept_loop(listen, script, server)

        {:error, _closed} ->
          :ok
      end
    end

    defp handle(socket, script, server) do
      head = read_head(socket, "")

      hit =
        Agent.get_and_update(server.state, fn state ->
          {state.hits + 1, %{state | hits: state.hits + 1, heads: state.heads ++ [head]}}
        end)

      script.(server, socket, hit, head)
      :gen_tcp.close(socket)
    end

    defp read_head(socket, acc) do
      if String.ends_with?(acc, "\r\n\r\n") do
        acc
      else
        case :gen_tcp.recv(socket, 0, 5_000) do
          {:ok, data} -> read_head(socket, acc <> data)
          {:error, _reason} -> acc
        end
      end
    end

    def url(%__MODULE__{port: port}, path), do: "http://127.0.0.1:#{port}#{path}"

    def hits(%__MODULE__{state: state}), do: Agent.get(state, & &1.hits)

    def heads(%__MODULE__{state: state}), do: Agent.get(state, & &1.heads)

    # Lets every script that is waiting in `hold/1` carry on.
    def release(%__MODULE__{state: state}) do
      for handler <- Agent.get(state, & &1.handlers), do: send(handler, :go)
      :ok
    end

    # Waits in a script until the test releases the server.
    def hold(_server) do
      receive do
        :go -> :ok
      after
        20_000 -> :ok
      end
    end

    # Waits in a script until the client drops the connection, and tells the test.
    def watch(%__MODULE__{owner: owner}, socket) do
      case :gen_tcp.recv(socket, 0, 20_000) do
        {:error, :closed} -> send(owner, :client_gone)
        _other -> :ok
      end
    end

    def head(socket, status, headers) do
      lines = Enum.map_join(headers, "", fn header -> header <> "\r\n" end)

      :ok =
        :gen_tcp.send(
          socket,
          "HTTP/1.1 #{status} Test\r\n" <> lines <> "Connection: close\r\n\r\n"
        )
    end

    def chunk(socket, data) do
      :ok = :gen_tcp.send(socket, [Integer.to_string(byte_size(data), 16), "\r\n", data, "\r\n"])
    end

    def finish(socket), do: :gen_tcp.send(socket, "0\r\n\r\n")

    def body(socket, data), do: :gen_tcp.send(socket, data)

    # The next close of the socket resets the connection instead of ending it cleanly.
    def reset(socket), do: :inet.setopts(socket, linger: {true, 0})

    # Sends chunks until the client drops the connection, and tells the test.
    def endless(%__MODULE__{owner: owner} = server, socket) do
      case :gen_tcp.send(socket, ["1000\r\n", String.duplicate("x", 4096), "\r\n"]) do
        :ok ->
          Process.sleep(5)
          endless(server, socket)

        {:error, _closed} ->
          send(owner, :client_gone)
      end
    end
  end

  defp stream_client(transport_options \\ []) do
    DefaultApiClient.new(
      PetstoreClient.TransportOptions.new(Keyword.merge([max_retries: 0], transport_options))
    )
  end

  defp stream_from(server, path, headers \\ %{}, opts \\ [], transport_options \\ []) do
    DefaultApiClient.send_streaming(
      stream_client(transport_options),
      :get,
      RawServer.url(server, path),
      headers,
      nil,
      opts
    )
  end

  defp byte_stream(response) do
    PetstoreClient.ByteStream.new(
      response.status_code,
      response.headers,
      response.body,
      response.close
    )
  end

  # Writes one byte of the body every 100 ms until the client hangs up or `left` runs out.
  defp trickle(_socket, 0), do: :ok

  defp trickle(socket, left) do
    case RawServer.body(socket, "x") do
      :ok ->
        Process.sleep(100)
        trickle(socket, left - 1)

      {:error, _closed} ->
        :ok
    end
  end

  test "bhv transport 094 a per-call timeout bounds the whole call, body included" do
    server =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, [
          "Content-Type: application/octet-stream",
          "Content-Length: 100000"
        ])

        trickle(socket, 100)
      end)

    client =
      DefaultApiClient.new(PetstoreClient.TransportOptions.new(timeout: 60_000, max_retries: 0))

    started = System.monotonic_time(:millisecond)

    assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
      DefaultApiClient.send_request(client, :get, RawServer.url(server, "/items/blob"), %{}, nil,
        timeout: 500
      )
    end

    assert System.monotonic_time(:millisecond) - started < 3_000
  end

  # Serves one request on a loopback port: a made-up encoding the SDK has no
  # codec for, the body bytes reversed, with the request's Accept-Encoding
  # echoed back in X-Seen-Accept-Encoding.
  defp start_content_encoding_reverse_server do
    {:ok, listen_socket} =
      :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])

    {:ok, port} = :inet.port(listen_socket)

    spawn(fn ->
      {:ok, socket} = :gen_tcp.accept(listen_socket, 5000)
      {:ok, request} = :gen_tcp.recv(socket, 0, 2000)

      accept_encoding =
        case Regex.run(~r/^accept-encoding:[ \t]*([^\r\n]*)/im, request) do
          [_line, value] -> String.trim(value)
          nil -> ""
        end

      body = "{\"ok\":true}" |> :binary.bin_to_list() |> Enum.reverse() |> :binary.list_to_bin()

      :gen_tcp.send(
        socket,
        "HTTP/1.1 200 OK\r\nContent-Encoding: x-reverse\r\nContent-Type: application/json\r\n" <>
          "X-Seen-Accept-Encoding: #{accept_encoding}\r\nContent-Length: #{byte_size(body)}\r\n" <>
          "Connection: close\r\n\r\n" <> body
      )

      :gen_tcp.close(socket)
      :gen_tcp.close(listen_socket)
    end)

    "http://127.0.0.1:#{port}"
  end

  test "bhv transport 801 a registered decoder is advertised and decodes its encoding" do
    base_url = start_content_encoding_reverse_server()

    reverse = fn encoded ->
      encoded |> :binary.bin_to_list() |> Enum.reverse() |> :binary.list_to_bin()
    end

    client =
      DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(content_decoders: [{"X-Reverse", reverse}])
      )

    response =
      DefaultApiClient.send_request(
        client,
        :get,
        "#{base_url}/content-encoding-reverse",
        %{},
        nil
      )

    assert response.status_code == 200
    assert response.body == "{\"ok\":true}"
    assert String.ends_with?(response.headers["x-seen-accept-encoding"], ", x-reverse")
    refute Map.has_key?(response.headers, "content-encoding")
  end

  test "bhv transport 075 a zstd body whose frame does not declare its size is decoded whatever the expansion ratio" do
    # A streaming compressor writes no content size in the frame header.
    {:ok, compressor} = :zstd.context(:compress)
    {:continue, head} = :zstd.stream(compressor, String.duplicate("a", 4_000_000))
    {:done, tail} = :zstd.finish(compressor, <<>>)

    base_url =
      start_server(200, "text/plain", IO.iodata_to_binary([head, tail]), [
        {"Content-Encoding", "zstd"}
      ])

    client = DefaultApiClient.new(PetstoreClient.TransportOptions.new(max_retries: 0))

    response = DefaultApiClient.send_request(client, :get, "#{base_url}/zstd", %{}, nil)

    assert response.status_code == 200
    assert byte_size(response.body) == 4_000_000
  end

  test "bhv transport 095 a buffered body past max_response_bytes raises ResponseTooLargeError and no limit reads it" do
    body = String.duplicate("a", 4096)
    limited_url = start_server(200, "text/plain", body)

    limited =
      DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(max_response_bytes: 1024, max_retries: 0)
      )

    error =
      assert_raise PetstoreClient.Errors.ResponseTooLargeError, fn ->
        DefaultApiClient.send_request(limited, :get, "#{limited_url}/items/blob", %{}, nil)
      end

    assert error.status_code == 200
    assert error.limit == 1024
    assert error.message == "Response body exceeds the limit of 1024 bytes"
    assert error.response_body == ""
    refute PetstoreClient.Errors.ApiError.retryable?(error)

    unlimited_url = start_server(200, "text/plain", body)
    unlimited = DefaultApiClient.new(PetstoreClient.TransportOptions.new(max_retries: 0))

    response =
      DefaultApiClient.send_request(unlimited, :get, "#{unlimited_url}/items/blob", %{}, nil)

    assert response.status_code == 200
    assert response.body == body
  end

  test "bhv transport 096 a gzip body that inflates past max_response_bytes raises ResponseTooLargeError" do
    encoded = :zlib.gzip(:binary.copy(<<0>>, 100_000))
    assert byte_size(encoded) < 1024

    base_url =
      start_server(200, "application/octet-stream", encoded, [{"Content-Encoding", "gzip"}])

    client =
      DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(max_response_bytes: 1024, max_retries: 0)
      )

    error =
      assert_raise PetstoreClient.Errors.ResponseTooLargeError, fn ->
        DefaultApiClient.send_request(client, :get, "#{base_url}/items/blob", %{}, nil)
      end

    assert error.status_code == 200
    assert error.limit == 1024
    assert error.message == "Response body exceeds the limit of 1024 bytes"

    # zstd is checked while it decodes: the 256 MiB it stands for would pass the
    # heap cap of this process if it were decoded whole first.
    {:ok, compressor} = :zstd.context(:compress)
    chunk = :binary.copy(<<0>>, 1_048_576)

    parts =
      for _ <- 1..255 do
        {:continue, part} = :zstd.stream(compressor, chunk)
        part
      end

    {:done, last} = :zstd.finish(compressor, chunk)

    zstd_url =
      start_server(200, "application/octet-stream", IO.iodata_to_binary([parts, last]), [
        {"Content-Encoding", "zstd"}
      ])

    capped =
      Task.async(fn ->
        Process.flag(:max_heap_size, %{
          size: 8_000_000,
          kill: true,
          error_logger: false,
          include_shared_binaries: true
        })

        assert_raise PetstoreClient.Errors.ResponseTooLargeError, fn ->
          DefaultApiClient.send_request(client, :get, "#{zstd_url}/items/blob", %{}, nil)
        end
      end)

    assert Task.await(capped, 30_000).limit == 1024

    # br is checked while it decodes too (issue #186). The optional :brotli NIF
    # is declared only: :prod (see bhv transport 004), so this part runs only
    # where a consumer has added it.
    if Code.ensure_loaded?(:brotli) do
      {:ok, br} = apply(:brotli, :encode, [:binary.copy(<<0>>, 64 * 1_048_576)])
      br_url = start_server(200, "application/octet-stream", br, [{"Content-Encoding", "br"}])

      br_capped =
        Task.async(fn ->
          Process.flag(:max_heap_size, %{
            size: 8_000_000,
            kill: true,
            error_logger: false,
            include_shared_binaries: true
          })

          assert_raise PetstoreClient.Errors.ResponseTooLargeError, fn ->
            DefaultApiClient.send_request(client, :get, "#{br_url}/items/blob", %{}, nil)
          end
        end)

      assert Task.await(br_capped, 30_000).limit == 1024
    end
  end

  test "bhv streaming 001 a binary stream delivers the bytes in order and returns before the body has ended" do
    server =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, [
          "Content-Type: application/octet-stream",
          "Transfer-Encoding: chunked"
        ])

        RawServer.chunk(socket, "first-")
        RawServer.hold(server)
        RawServer.chunk(socket, "second")
        RawServer.finish(socket)
      end)

    response = stream_from(server, "/items/blob")

    assert response.status_code == 200

    assert Enum.take(response.body, 1) == ["first-"],
           "the call returned while the body was unfinished"

    RawServer.release(server)

    assert Enum.to_list(response.body) == ["second"], "then the rest, in order"
  end

  test "bhv streaming 010 the call timeout bounds only the wait for the headers, not the body" do
    server =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.chunk(socket, "ab")
        Process.sleep(1_200)
        RawServer.chunk(socket, "cd")
        RawServer.finish(socket)
      end)

    response = stream_from(server, "/items/blob", %{}, timeout: 400, idle_timeout: nil)

    assert Enum.join(response.body) == "abcd", "the body outlived the 400 ms timeout"
  end

  test "bhv streaming 011 the idle timeout raises a network timeout error when the server stalls in the middle of the body" do
    assert PetstoreClient.TransportOptions.new().idle_timeout == 60_000,
           "the default is 60 seconds"

    assert PetstoreClient.TransportOptions.new(idle_timeout: 0).idle_timeout == nil,
           "0 disables it"

    assert PetstoreClient.TransportOptions.new(idle_timeout: nil).idle_timeout == nil,
           "nil disables it"

    error =
      assert_raise ArgumentError, fn -> PetstoreClient.TransportOptions.new(idle_timeout: -1) end

    assert error.message =~ "Invalid idle_timeout"

    server =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.chunk(socket, "ab")
        RawServer.hold(server)
      end)

    response = stream_from(server, "/items/blob", %{}, [], idle_timeout: 300)

    assert Enum.take(response.body, 1) == ["ab"]
    started = System.monotonic_time(:millisecond)

    error =
      assert_raise PetstoreClient.Errors.NetworkTimeoutError, fn ->
        Enum.to_list(response.body)
      end

    assert error.status_code == 0

    assert System.monotonic_time(:millisecond) - started < 5_000,
           "the stall ended by the idle timeout and not by the server"

    assert RawServer.hits(server) == 1, "a stalled body is not retried"
  end

  test "bhv streaming 013 a body shorter than its Content-Length raises a network error and is never a silent short success" do
    server =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Content-Length: 10"])
        RawServer.body(socket, "abcd")
      end)

    stream = server |> stream_from("/items/blob") |> byte_stream()

    assert {:error, error} = PetstoreClient.ByteStream.read_all(stream)
    assert PetstoreClient.Errors.NetworkError.network_error?(error)
    assert error.status_code == 0
  end

  test "bhv streaming 016 a streaming call follows a redirect before the body and strips credentials across origins" do
    target =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Content-Length: 6"])
        RawServer.body(socket, "landed")
      end)

    origin =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 302, [
          "Location: #{RawServer.url(target, "/items/final")}",
          "Content-Length: 0"
        ])
      end)

    headers = %{
      "Authorization" => "Bearer secret-token",
      "Cookie" => "session=abc",
      "X-Trace" => "kept"
    }

    response = stream_from(origin, "/items/blob", headers)

    assert Enum.join(response.body) == "landed"
    [sent_to_origin] = origin |> RawServer.heads() |> Enum.map(&String.downcase/1)
    [sent_to_target] = target |> RawServer.heads() |> Enum.map(&String.downcase/1)
    assert sent_to_origin =~ "authorization: bearer secret-token"
    refute sent_to_target =~ "authorization", "the credential stays on its origin"
    refute sent_to_target =~ "cookie", "the cookie stays on its origin"
    assert sent_to_target =~ "x-trace: kept", "other headers go with the redirect"
  end

  test "bhv streaming 019 closing a stream twice is safe and aborts the connection" do
    server =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.endless(server, socket)
      end)

    response = stream_from(server, "/items/blob")
    stream = byte_stream(response)

    assert [<<_::binary-size(4096)>>] = Enum.take(stream, 1)

    assert PetstoreClient.ByteStream.close(stream) == :ok
    assert PetstoreClient.ByteStream.close(stream) == :ok
    assert response.close.() == :ok

    assert_receive :client_gone,
                   10_000,
                   "the server saw the connection dropped and was not made to finish the body"

    assert_raise RuntimeError, fn -> Enum.to_list(stream) end
  end

  test "bhv streaming 020 cancelling the call aborts the stream and is never raised as a timeout" do
    silent =
      RawServer.start(fn server, socket, _hit, _head -> RawServer.watch(server, socket) end)

    stalled =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.chunk(socket, "ab")
        RawServer.watch(server, socket)
      end)

    before_headers =
      spawn_monitor(fn -> stream_from(silent, "/items/blob", %{}, [], idle_timeout: 60_000) end)

    wait_for_hits(silent)
    {pid, monitor} = before_headers
    Process.exit(pid, :shutdown)
    assert_receive {:DOWN, ^monitor, :process, ^pid, :shutdown}, 5_000
    assert_receive :client_gone, 10_000, "the request that waited for headers was dropped"

    reader =
      spawn_monitor(fn ->
        response = stream_from(stalled, "/items/blob")
        Enum.to_list(response.body)
      end)

    wait_for_hits(stalled)
    Process.sleep(300)
    {pid, monitor} = reader
    Process.exit(pid, :shutdown)
    assert_receive {:DOWN, ^monitor, :process, ^pid, :shutdown}, 5_000
    assert_receive :client_gone, 10_000, "the stalled body was dropped"
  end

  test "bhv streaming 800 cancelling the client-level cancellation token while a streamed body is open aborts the next read with the cancellation error, never a timeout" do
    stalled =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.chunk(socket, "ab")
        RawServer.watch(server, socket)
      end)

    token = PetstoreClient.CancellationToken.new()

    response =
      stream_from(stalled, "/items/blob", %{}, [],
        idle_timeout: 60_000,
        cancellation_token: token
      )

    assert PetstoreClient.StreamBody.read(response.body) == {:chunk, "ab"}

    :ok = PetstoreClient.CancellationToken.cancel(token)
    started = System.monotonic_time(:millisecond)

    error =
      assert_raise PetstoreClient.Errors.CancelledError, fn -> Enum.to_list(response.body) end

    assert error.message == "The call was cancelled"
    assert System.monotonic_time(:millisecond) - started < 10_000
    assert_receive :client_gone, 10_000, "the cancelled body was dropped"
  end

  defp wait_for_hits(server, tries \\ 200) do
    cond do
      RawServer.hits(server) > 0 ->
        :ok

      tries == 0 ->
        flunk("the server was never reached")

      true ->
        Process.sleep(10)
        wait_for_hits(server, tries - 1)
    end
  end

  test "bhv streaming 022 the string form of a stream hides credentials, the query and the data" do
    server =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Content-Length: 7", "Set-Cookie: sid=secret-cookie"])
        RawServer.body(socket, "payload")
      end)

    response =
      stream_from(server, "/items/blob?token=secret-query", %{
        "Authorization" => "Bearer secret-token"
      })

    stream = byte_stream(response)

    assert Enum.join(stream) == "payload"

    for shown <- [inspect(stream), inspect(response)] do
      refute shown =~ "secret", shown
      refute shown =~ "payload", shown
      refute shown =~ "token", shown
      refute shown =~ "items", shown
    end

    assert inspect(stream) == "#PetstoreClient.ByteStream<status_code: 200, bytes_delivered: 7>"
  end

  test "bhv streaming 029 the read-all helper of a byte stream returns every byte in order and leaves it closed" do
    payload = for i <- 0..99_999, into: <<>>, do: <<rem(i * 31, 256)>>

    server =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Content-Length: #{byte_size(payload)}"])
        RawServer.body(socket, payload)
      end)

    stream = server |> stream_from("/items/blob") |> byte_stream()

    assert {:ok, ^payload} = PetstoreClient.ByteStream.read_all(stream)

    assert inspect(stream) ==
             "#PetstoreClient.ByteStream<status_code: 200, bytes_delivered: 100000>"

    assert_raise RuntimeError, fn -> Enum.to_list(stream) end
  end

  test "bhv streaming 031 closing a live endless stream returns promptly and does not wait for the server" do
    server =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.chunk(socket, "tick")
        RawServer.hold(server)
      end)

    response = stream_from(server, "/items/events")

    assert Enum.take(response.body, 1) == ["tick"]
    started = System.monotonic_time(:millisecond)
    assert response.close.() == :ok

    assert System.monotonic_time(:millisecond) - started < 2_000,
           "close aborted the connection instead of waiting for the endless body"
  end

  test "bhv streaming 032 a reset or truncation after the headers raises a StreamError that is a network error" do
    reset =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.chunk(socket, "ab")
        Process.sleep(100)
        RawServer.reset(socket)
      end)

    cut =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Content-Length: 10"])
        RawServer.body(socket, "abcd")
      end)

    for server <- [reset, cut] do
      stream = server |> stream_from("/items/blob") |> byte_stream()

      failure =
        assert_raise PetstoreClient.Errors.StreamError, fn ->
          PetstoreClient.ByteStream.read_all!(stream)
        end

      assert PetstoreClient.Errors.NetworkError.network_error?(failure)
      assert failure.status_code == 0
    end
  end

  test "bhv streaming 033 stopping a stream early without reading it to the end releases the connection" do
    server =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.endless(server, socket)
      end)

    stream = server |> stream_from("/items/events") |> byte_stream()

    assert [_first] = Enum.take(stream, 1)
    assert_receive :client_gone, 10_000, "leaving the scope dropped the connection"
  end

  test "bhv streaming 006 a gzip encoded stream is decoded incrementally so the first item arrives before the body ends" do
    zstream = :zlib.open()
    :ok = :zlib.deflateInit(zstream, :default, :deflated, 31, 8, :default)
    first = zstream |> :zlib.deflate("line1\n", :sync) |> IO.iodata_to_binary()
    last = zstream |> :zlib.deflate("line2\n", :finish) |> IO.iodata_to_binary()
    :ok = :zlib.close(zstream)

    server =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Content-Encoding: gzip", "Transfer-Encoding: chunked"])
        RawServer.chunk(socket, first)
        RawServer.hold(server)
        RawServer.chunk(socket, last)
        RawServer.finish(socket)
      end)

    response = stream_from(server, "/items/export")

    refute Map.has_key?(response.headers, "content-encoding"),
           "the headers describe the decoded body"

    lines = response |> byte_stream() |> PetstoreClient.JsonLinesStream.from_source(& &1, 1024)

    assert Enum.take(lines, 1) == ["line1"],
           "the first item arrived while the server still held the body"

    RawServer.release(server)
  end

  test "bhv streaming 007 a corrupt compressed stream raises an API error with the real status and the decoder error as its cause, and is not retried" do
    server =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Content-Encoding: gzip", "Content-Length: 19"])
        RawServer.body(socket, "this is not gzip!!")
      end)

    lines =
      server
      |> stream_from("/items/export")
      |> byte_stream()
      |> PetstoreClient.JsonLinesStream.from_source(& &1, 1024)

    error = assert_raise PetstoreClient.Errors.ApiError, fn -> Enum.to_list(lines) end

    assert error.status_code == 200
    assert error.cause != nil
    Process.sleep(200)
    assert RawServer.hits(server) == 1
  end
end
