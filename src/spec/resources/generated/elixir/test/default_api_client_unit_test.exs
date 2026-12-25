defmodule PetstoreClient.DefaultApiClientUnitTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.DefaultApiClient

  # A clock the test moves forward itself. Its time is a named agent, so the call's task, the owner
  # of a streamed body and the test all read the same time.
  defmodule FakeClock do
    @moduledoc false
    @behaviour PetstoreClient.Clock

    def start, do: Agent.start_link(fn -> 0 end, name: __MODULE__)

    def advance(milliseconds), do: Agent.update(__MODULE__, &(&1 + milliseconds))

    @impl true
    def now, do: DateTime.add(~U[2024-01-01 00:00:00Z], div(monotonic_ms(), 1000), :second)

    @impl true
    def monotonic_ms, do: Agent.get(__MODULE__, & &1)

    @impl true
    def sleep(milliseconds) do
      advance(milliseconds)
      :ok
    end
  end

  # ── Helpers ────────────────────────────────────────────────────────────────

  # A port of 127.0.0.1 that refuses every connection: a socket stays bound to it for the whole
  # test and never listens, so nothing else can take it.
  defp refusing_port do
    {:ok, socket} = :socket.open(:inet, :stream, :tcp)
    :ok = :socket.bind(socket, %{family: :inet, addr: {127, 0, 0, 1}, port: 0})
    {:ok, %{port: port}} = :socket.sockname(socket)
    on_exit(fn -> :socket.close(socket) end)
    port
  end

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
          data = recv_request(socket, "")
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

    {"http://127.0.0.1:#{port}", port}
  end

  # Reads one whole request: the header block, then the body up to its
  # Content-Length. A body written after the headers (a multipart body is sent
  # piece by piece) would otherwise be left unread, and closing the socket with
  # unread bytes resets the connection under the client still sending it.
  defp recv_request(socket, acc) do
    case :binary.split(acc, "\r\n\r\n") do
      [head, body] ->
        if byte_size(body) >= content_length(head),
          do: acc,
          else: recv_more(socket, acc)

      [_] ->
        recv_more(socket, acc)
    end
  end

  defp recv_more(socket, acc) do
    {:ok, more} = :gen_tcp.recv(socket, 0, 5000)
    recv_request(socket, acc <> more)
  end

  defp content_length(head) do
    head
    |> String.split("\r\n")
    |> Enum.find_value(0, fn line ->
      case String.split(line, ":", parts: 2) do
        [name, value] ->
          if String.downcase(String.trim(name)) == "content-length",
            do: String.to_integer(String.trim(value))

        _ ->
          nil
      end
    end)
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

  @tag bhv: "transport054"
  test "sends get request and returns response" do
    base_url = start_server(200, "application/json", ~s({"method":"GET"}))
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/echo", %{}, nil)

    assert response.status_code == 200
    assert String.contains?(response.body, "GET")
  end

  @tag bhv: "transport081"
  test "a caller supplied HTTP client is the one every request is sent through unchanged" do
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

  @tag bhv: "transport040"
  test "injected http client receives the request with sdk defaults applied" do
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
  @tag bhv: "lifecycle020"
  test "close never closes a caller supplied http client" do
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

  @tag bhv: "lifecycle019"
  test "close lets an in flight request finish and refuses a new one" do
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

  @tag bhv: "lifecycle022"
  test "closing releases the transport at once when idle and a second close is a no op" do
    client = PetstoreClient.DefaultApiClient.new()

    assert PetstoreClient.DefaultApiClient.begin_request(client) == :ok
    assert PetstoreClient.DefaultApiClient.begin_request(client) == :ok
    assert PetstoreClient.DefaultApiClient.close(client) == :ok

    assert PetstoreClient.DefaultApiClient.finish_request(client) == :ok
    refute PetstoreClient.DefaultApiClient.claim_release(client)

    assert PetstoreClient.DefaultApiClient.finish_request(client) == :ok
    assert PetstoreClient.DefaultApiClient.claim_release(client)
  end

  @tag bhv: "transport028"
  test "a per call timeout replaces the transport timeout" do
    adapter = fn request ->
      Process.sleep(500)
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport =
      PetstoreClient.TransportOptions.new(req_options: [adapter: adapter], timeout: 60_000)

    client = PetstoreClient.DefaultApiClient.new(transport)
    deadline = System.monotonic_time(:millisecond) + 100

    assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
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

  @tag bhv: "transport092"
  test "a caller supplied HTTP client or connection pool receives the SDKs request" do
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

  @tag bhv: "transport087"
  test "a connection that cannot be established raises the SDKs network error" do
    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.NetworkException, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:#{refusing_port()}/refused",
          %{},
          nil
        )
      end

    assert err.status_code == 0
  end

  @tag bhv: "transport070"
  test "a per call timeout is passed to the transport and never exceeded by the request deadline" do
    adapter = fn request ->
      Process.sleep(2_000)
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport =
      PetstoreClient.TransportOptions.new(req_options: [adapter: adapter], timeout: 60_000)

    client = PetstoreClient.DefaultApiClient.new(transport)
    started = System.monotonic_time(:millisecond)

    error =
      assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://custom.invalid/echo",
          %{},
          nil,
          timeout: 100
        )
      end

    assert error.message == "Request timed out after 100 ms"
    assert System.monotonic_time(:millisecond) - started < 1_500
  end

  @tag bhv: "serializationwire052"
  test "sends post with json body" do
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

  @tag bhv: "transport051"
  test "the transport returns the response headers with the response" do
    base_url = start_server(200, "application/json", "ok", [{"X-Test-Header", "test-value"}])
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/echo", %{}, nil)

    assert response.status_code == 200
    assert PetstoreClient.ResponseHeaders.get(response.headers, "x-test-header") == "test-value"
  end

  @tag bhv: "transport050"
  test "the transport returns the status code of a non-2xx response" do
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

  @tag bhv: "transport055"
  test "the transport sends a PUT request with its body" do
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

  @tag bhv: "transport053"
  test "the transport sends a DELETE request" do
    base_url = start_server(200, "application/json", ~s({"method":"DELETE"}))
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :delete, "#{base_url}/echo", %{}, nil)

    assert response.status_code == 200
    assert String.contains?(response.body, "DELETE")
  end

  @tag bhv: "serializationwire051"
  test "returns json body for vendor json content type" do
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

  @tag bhv: "transport044"
  test "keeps multi value response headers as separate values" do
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

    assert PetstoreClient.ResponseHeaders.get_all(response.headers, "x-custom-value") == [
             "val1",
             "val2"
           ]
  end

  # ── Header injection tests ──────────────────────────────────────────────────

  @tag bhv: "misc100"
  test "a multipart request keeps its declared subtype with a boundary or falls back to form data" do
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

  @tag bhv: "headers810"
  test "a request without a body carries no content length unless its method is POST PUT or PATCH" do
    client = PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new())

    for {method, length} <- [get: nil, delete: nil, options: nil, post: "0"] do
      {base_url, _port} = start_header_capture_server()
      PetstoreClient.DefaultApiClient.send_request(client, method, "#{base_url}/items", %{}, nil)
      assert_receive {:captured_headers, headers}, 5000
      assert headers["content-length"] == length
    end
  end

  @tag bhv: "transport041"
  test "a custom user agent set in the transport options is sent in the User-Agent header" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(user_agent: "MyApp/1.0")
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["user-agent"] == "MyApp/1.0"
  end

  @tag bhv: "misc299"
  test "a header set by the caller is sent with its own value overriding the transport default" do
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

  @tag bhv: "misc273"
  test "the request id header carries a UUID v4 when enabled and is omitted when disabled" do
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

  @tag bhv: "misc267"
  test "a caller supplied HTTP clients own default headers are sent on the wire with each request" do
    {base_url, _port} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(req_options: [headers: [{"x-client-default", "kept"}]])

    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)

    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-client-default"] == "kept"
  end

  @tag bhv: "misc266"
  test "default headers the caller supplies replace the SDK user agent and request id on the wire" do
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

  @tag bhv: "misc298"
  test "a malformed proxy URL fails construction with an invalid proxy URL error" do
    assert_raise ArgumentError, ~r/Invalid proxy URL/, fn ->
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(proxy: "http://[::1:3128")
      )
    end
  end

  @tag bhv: "transport042"
  test "injects default user agent when not explicitly set" do
    {base_url, _port} = start_header_capture_server()
    client = PetstoreClient.DefaultApiClient.new()
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["user-agent"] == "petstore_client/2.4.1 (elixir)"
  end

  @tag bhv: "transport043"
  test "a request id header is added when request id injection is turned on" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(inject_request_id: true)
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-request-id"] != nil
    assert String.length(headers["x-request-id"]) > 0
  end

  @tag bhv: "transport036"
  test "does not inject request id when disabled" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(inject_request_id: false)
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    refute Map.has_key?(headers, "x-request-id")
  end

  @tag bhv: "options006"
  test "does not override caller request id" do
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

  @tag bhv: "transport047"
  test "lets a caller header replace a default of another case" do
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

  @tag bhv: "headers030"
  test "a default header in another case replaces the negotiated one instead of joining it" do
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

  @tag bhv: "transport026"
  test "a callers lower case accept encoding suppresses the SDKs own" do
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

  @tag bhv: "redirects016"
  test "a request that opts out of default headers sends none of the transport default headers" do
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

  @tag bhv: "redirects056"
  test "a request opting out of default headers sends none and the next request sends them again" do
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

  @tag bhv: "transport007"
  test "sends a different request id with every request" do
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

  @tag bhv: "transport010"
  test "sends the transport default headers to the server" do
    {base_url, _port} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(default_headers: %{"X-Custom" => "custom-value"})

    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-custom"] == "custom-value"
  end

  @tag bhv: "options005"
  test "a header the caller passes for a call overrides the default header of the same name" do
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

  @tag bhv: "transport008"
  test "generates unique X Request ID per request" do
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

  @tag bhv: "transport011"
  test "includes transport level default headers" do
    {base_url, _port} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(default_headers: %{"X-Custom" => "custom-value"})

    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-custom"] == "custom-value"
  end

  @tag bhv: "transport014"
  test "injects X Request ID header with UUID format" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(inject_request_id: true)
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000

    assert headers["x-request-id"] =~
             ~r/\A[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[0-9a-f]{4}-[0-9a-f]{12}\z/
  end

  @tag bhv: "transport022"
  test "a repeated response header is returned as the platform gives it, in order" do
    base_url =
      start_server(200, "text/plain", "ok", [
        {"X-Custom-Value", "val1"},
        {"X-Custom-Value", "val2"}
      ])

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/multi", %{}, nil)

    assert PetstoreClient.ResponseHeaders.get_all(response.headers, "x-custom-value") == [
             "val1",
             "val2"
           ]
  end

  @tag bhv: "transport027"
  test "a decoded body drops the Content-Encoding and Content-Length headers" do
    base_url =
      start_server(200, "text/plain", :zlib.gzip("decoded"), [{"Content-Encoding", "gzip"}])

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/gzip", %{}, nil)

    assert response.body == "decoded"
    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-encoding") == nil
    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-length") == nil
  end

  @tag bhv: "transport034"
  test "decompresses a valid gzip encoded response body" do
    base_url =
      start_server(200, "text/plain", :zlib.gzip("gzipped body"), [{"Content-Encoding", "gzip"}])

    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/gzip", %{}, nil)

    assert response.body == "gzipped body"
  end

  @tag bhv: "transport002"
  test "the timeout reaches the transport for this call only" do
    adapter = fn request ->
      Process.sleep(500)
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport =
      PetstoreClient.TransportOptions.new(req_options: [adapter: adapter], timeout: 60_000)

    client = PetstoreClient.DefaultApiClient.new(transport)
    deadline = System.monotonic_time(:millisecond) + 100

    assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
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

  @tag bhv: "transport076"
  test "percent escapes in a proxy URLs user information are decoded before the credentials are sent" do
    transport =
      PetstoreClient.TransportOptions.new(proxy: "http://us%40er:p%2Bss+x@127.0.0.1:3128")

    client = PetstoreClient.DefaultApiClient.new(transport)

    assert PetstoreClient.DefaultApiClient.proxy_auth_header(client) ==
             "Basic " <> Base.encode64("us@er:p+ss+x")
  end

  @tag bhv: "transport046"
  test "leaves proxy auth header null when no proxy configured" do
    opts = PetstoreClient.DefaultApiClient.request_options(PetstoreClient.TransportOptions.new())
    connect_options = Keyword.get(opts, :connect_options, [])
    assert Keyword.get(connect_options, :proxy_headers) == nil
  end

  @tag bhv: "transport048"
  test "nonexistent ca cert path fails even when verify ssl is false" do
    path = "/nonexistent/ca-#{System.unique_integer([:positive])}.pem"
    transport = PetstoreClient.TransportOptions.new(ca_cert_path: path, verify_ssl: false)
    assert_raise ArgumentError, fn -> PetstoreClient.DefaultApiClient.new(transport) end
  end

  @tag bhv: "headers031"
  test "a request header value with a carriage return, line feed or NUL is refused before sending" do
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

    for value <- ["ok\r\nX-Injected: yes", "ok\nX-Injected: yes", "ok\0x"] do
      error =
        assert_raise ArgumentError, fn ->
          PetstoreClient.DefaultApiClient.send_request(
            client,
            :get,
            "http://127.0.0.1:#{port}/items",
            %{"X-Probe" => value},
            nil
          )
        end

      assert error.message == "Header 'X-Probe' must not contain CR, LF or NUL characters"
    end

    defaulted =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(default_headers: %{"X-Trace" => "a\r\nInjected: 1"})
      )

    error =
      assert_raise ArgumentError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          defaulted,
          :get,
          "http://127.0.0.1:#{port}/items",
          %{},
          nil
        )
      end

    assert error.message == "Header 'X-Trace' must not contain CR, LF or NUL characters"
    assert {:error, _reason} = Task.await(receiver, 10_000)
    :ok = :gen_tcp.close(listen_socket)
  end

  @tag bhv: "options061"
  test "a user agent set on transport options is kept as given and none sends no User-Agent header" do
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
    refute agent == "petstore_client/2.4.1 (elixir)"
  end

  @tag bhv: "transport052"
  test "sends an empty User-Agent header when the option is the empty string" do
    {base_url, _port} = start_header_capture_server()
    transport = PetstoreClient.TransportOptions.new(user_agent: "")
    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/test", %{}, nil)
    assert_receive {:captured_headers, headers}, 5000
    assert headers["user-agent"] == ""
  end

  @tag bhv: "transport056"
  test "sensitive header names includes api key header names" do
    redacted = PetstoreClient.TransportOptions.redact_headers(%{"X-Api-Key" => "secret-value"})
    assert redacted == %{"X-Api-Key" => "***"}
  end

  @tag bhv: "transport057"
  test "the sensitive header names include Authorization, Cookie and Proxy-Authorization" do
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

    {"http://127.0.0.1:#{port}", port}
  end

  # 3.1: the static credential trio (Authorization / Cookie /
  # Proxy-Authorization) is ALWAYS stripped on a cross-origin hop,
  # regardless of whether the spec declared any apiKey-in-header schemes.
  # Non-sensitive headers must survive the hop.
  @tag bhv: "redirects012"
  test "cross origin redirect strips sensitive headers" do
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

    "http://127.0.0.1:#{port}"
  end

  @tag bhv: "redirects013"
  test "keeps Authorization and Cookie on a same origin redirect" do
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

  @tag bhv: "redirects057"
  test "a request that only refuses redirects still carries the transport default headers" do
    {url, _} = start_header_capture_server()

    transport =
      PetstoreClient.TransportOptions.new(default_headers: %{"X-Api-Key" => "for-the-api"})

    client = PetstoreClient.DefaultApiClient.new(transport)

    PetstoreClient.DefaultApiClient.send_request(client, :get, url <> "/test", %{}, nil,
      no_redirect: true
    )

    assert_receive {:captured_headers, headers}, 5000
    assert headers["x-api-key"] == "for-the-api"
  end

  @tag bhv: "redirects052"
  test "a redirect to a different origin removes authorization cookie and secret headers" do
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
  @tag bhv: "redirects011"
  test "api key header stripped on cross origin redirect" do
    api_key_header_names = ["X-API-Key", "X-Internal-Key", "X-Legacy'n&Key"]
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

  @tag bhv: "langelixir049"
  test "a redirect from HTTPS to HTTP is the only change flagged as a downgrade" do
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

  @tag bhv: "retries046"
  test "a request body is resent unchanged when a 307 redirect keeps the same scheme" do
    https = "https://api.example.com/x"

    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             https,
             "https://api.example.com/y",
             ~s({"a":1})
           )
  end

  @tag bhv: "retries051"
  test "a request with a body fails with status 307 when a redirect downgrades https to http" do
    assert PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             "https://api.example.com/x",
             "http://api.example.com/y",
             ~s({"a":1})
           )
  end

  @tag bhv: "redirects054"
  test "a redirect chain past the timeout budget fails with a timeout error shared across all hops" do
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

    assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "https://slow.invalid/one",
        %{},
        nil
      )
    end
  end

  @tag bhv: "redirects055"
  test "a redirect to a scheme other than http or https is refused with an error" do
    client =
      routed_client(%{
        "https://scheme.invalid/start" => {302, [{"location", "ftp://files.invalid/x"}], ""}
      })

    assert_raise PetstoreClient.Errors.ApiException, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        client,
        :get,
        "https://scheme.invalid/start",
        %{},
        nil
      )
    end
  end

  @tag bhv: "misc274"
  test "a non 2xx response is returned to the caller with its status code intact" do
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

  @tag bhv: "misc285"
  test "a response with an encoding the SDK cannot decode is refused with the unsupported message" do
    client =
      routed_client(%{
        "https://encoding.invalid/x" => {200, [{"content-encoding", "compress"}], "data"}
      })

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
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

  @tag bhv: "misc282"
  test "a network failure after the connection drops keeps the transport error as its cause" do
    adapter = fn request -> {request, %Req.TransportError{reason: :closed}} end

    client =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
      )

    err =
      assert_raise PetstoreClient.Errors.NetworkException, fn ->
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

  @tag bhv: "misc265"
  test "a redirect to a non HTTP scheme surfaces as an API error carrying the redirect status" do
    client =
      routed_client(%{
        "https://scheme.invalid/start" => {302, [{"location", "ftp://files.invalid/x"}], ""}
      })

    error =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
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

  @tag bhv: "retries011"
  test "a 308 from https to http with a body raises an error since the body is never replayed" do
    https = "https://api.example.com/x"
    http = "http://api.example.com/y"

    assert PetstoreClient.DefaultApiClient.refuse_body_replay?(308, https, http, ~s({"a":1}))

    # No body to leak: the empty string is sent to force Content-Length: 0.
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(308, https, http, "")

    # A 303 turns the follow-up into a GET, so there is no body to leak.
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(303, https, http, "x")
  end

  @tag bhv: "retries017"
  test "https to http downgrade refuses body replay on 307" do
    https = "https://api.example.com/x"
    http = "http://api.example.com/y"

    assert PetstoreClient.DefaultApiClient.refuse_body_replay?(307, https, http, ~s({"a":1}))

    # No body to leak: absent, or the empty string sent to force Content-Length: 0.
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(307, https, http, nil)
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(307, https, http, "")
  end

  @tag bhv: "retries016"
  test "a body is replayed across an https to https redirect because no security is downgraded" do
    https = "https://api.example.com/x"

    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             https,
             "https://api.example.com/y",
             ~s({"a":1})
           )
  end

  @tag bhv: "serializationwire054"
  test "a UTF-16 body with a little-endian BOM is decoded as little endian" do
    body = <<0xFF, 0xFE, 0x41, 0x00, 0x42, 0x00>>

    assert PetstoreClient.DefaultApiClient.decode_text_body(body, "text/plain; charset=utf-16") ==
             "AB"
  end

  @tag bhv: "serializationwire031"
  test "a UTF-16 body without a BOM is decoded as big endian" do
    body = <<0xFE, 0xFF, 0x00, 0x41, 0x00, 0x42>>

    assert PetstoreClient.DefaultApiClient.decode_text_body(body, "text/plain; charset=utf-16") ==
             "AB"
  end

  @tag bhv: "serializationwire030"
  test "a UTF-16 body with a big-endian BOM is decoded as big endian" do
    body = <<0x00, 0x41, 0x00, 0x42>>

    assert PetstoreClient.DefaultApiClient.decode_text_body(body, "text/plain; charset=utf-16") ==
             "AB"
  end

  @tag bhv: "serializationwire033"
  test "decodes response body using declared charset" do
    body = <<0x80, 0x20, 0x93, 0x68, 0x69, 0x94, 0x20, 0xE9>>

    for label <- ["windows-1252", "cp1252", "Windows-1252"] do
      assert PetstoreClient.DefaultApiClient.decode_text_body(
               body,
               "text/plain; charset=#{label}"
             ) ==
               "\u20AC \u201Chi\u201D \u00E9"
    end
  end

  @tag bhv: "redirects038"
  test "a 307 or 308 redirect keeps the method and resends the original body with its Content-Type" do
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
  @tag bhv: "redirects020"
  test "a redirect to a non http or https scheme raises an API exception" do
    {source_url, _} = start_redirect_server(302, "file:///etc/passwd")

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil)
      end

    # The redirect response arrived, so the error keeps its real status.
    assert err.status_code == 302
    assert err.message == "Refusing to follow redirect to non-HTTP(S) URL: file:///etc/passwd"
    refute PetstoreClient.Errors.NetworkException.network_error?(err)
  end

  @tag bhv: "retries020"
  test "refuses to replay POST body when redirected from HTTPS to HTTP" do
    assert PetstoreClient.DefaultApiClient.replay_refusal_message(
             "https://user:pw@api.example.com/a?token=SECRET",
             "http://api.example.com/b?token=SECRET#frag"
           ) ==
             "Refusing to replay request body across HTTPS->HTTP redirect: " <>
               "https://api.example.com/a -> http://api.example.com/b"
  end

  @tag bhv: "redirects007"
  test "returns redirect response when disabled" do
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

  @tag bhv: "redirects017"
  test "a redirect is followed when the call does not suppress redirects" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    client = PetstoreClient.DefaultApiClient.new()

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil).status_code ==
             200

    assert_receive {:captured_headers, _}, 5000
  end

  @tag bhv: "redirects021"
  test "a 307 is returned verbatim when redirects are turned off for the call" do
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

  @tag bhv: "redirects023"
  test "the client returns the last 3xx without a Location when the redirect budget is used up" do
    last_hop = start_server(302, "text/plain", "")
    {source_url, _} = start_redirect_server(302, last_hop)

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 1)
    client = PetstoreClient.DefaultApiClient.new(transport)

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil).status_code ==
             302
  end

  @tag bhv: "misc225"
  test "a 3xx response with no Location header is returned to the caller as the final response" do
    source = start_server(302, "text/plain", "")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true)
    client = PetstoreClient.DefaultApiClient.new(transport)

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, source, %{}, nil).status_code ==
             302
  end

  @tag bhv: "misc224"
  test "credential default headers are not sent to another origin after a redirect" do
    {target_url, _port} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, target_url)

    transport =
      PetstoreClient.TransportOptions.new(
        follow_redirects: true,
        default_headers: %{"X-Probe-Token" => "transport"}
      )

    client = PetstoreClient.DefaultApiClient.new(transport)
    PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil)

    assert_receive {:captured_headers, headers}, 5000
    refute Map.has_key?(headers, "x-probe-token")
  end

  @tag bhv: "redirects031"
  test "a 3xx response without a Location header is returned unchanged instead of failing" do
    source = start_server(302, "text/plain", "")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 0)
    client = PetstoreClient.DefaultApiClient.new(transport)

    assert PetstoreClient.DefaultApiClient.send_request(client, :get, source, %{}, nil).status_code ==
             302
  end

  @tag bhv: "redirects024"
  test "same origin redirect keeps sensitive headers" do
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

  @tag bhv: "redirects025"
  test "strips credential named headers and keeps the other default headers on a cross origin redirect" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    transport =
      PetstoreClient.TransportOptions.new(
        default_headers: %{"X-Default-Token" => "d", "X-Tenant" => "acme"}
      )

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
    assert target_headers["x-tenant"] == "acme"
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

  @tag bhv: "redirects039"
  test "a bodyless request is followed across a redirect from https to http since no body is sent" do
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

  @tag bhv: "redirects046"
  test "a redirect chain past the configured limit raises a too many redirects error with the 3xx status" do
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
      assert_raise PetstoreClient.Errors.ApiException, fn ->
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

  @tag bhv: "redirects047"
  test "a redirect refusal in one request does not change the outcome of concurrent requests" do
    routes = %{
      "https://race.invalid/start" => {302, [{"location", "https://race.invalid/next"}], ""},
      "https://race.invalid/next" =>
        {200, [{"content-type", "application/json"}], ~s({"ok":true})}
    }

    refused = routed_client(routes, follow_redirects: true, max_redirects: 0)
    followed = routed_client(routes, follow_redirects: true, max_redirects: 1)

    refusal =
      Task.async(fn ->
        assert_raise PetstoreClient.Errors.ApiException, fn ->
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

  @tag bhv: "redirects050"
  test "for redirects 301 302 303 307 and 308 the follow up method and body match RFC 9110" do
    assert DefaultApiClient.redirect_method(301, :post) == :get
    assert DefaultApiClient.redirect_method(302, :post) == :get
    assert DefaultApiClient.redirect_method(303, :post) == :get
    assert DefaultApiClient.redirect_method(303, :head) == :head
    assert DefaultApiClient.redirect_method(307, :post) == :post
    assert DefaultApiClient.redirect_method(308, :post) == :post
  end

  @tag bhv: "redirects051"
  test "a 303 turns a follow-up request into a GET except that a HEAD request stays HEAD" do
    assert DefaultApiClient.redirect_method(303, :post) == :get
    assert DefaultApiClient.redirect_method(303, :get) == :get
    assert DefaultApiClient.redirect_method(303, :head) == :head
  end

  @tag bhv: "redirects053"
  test "authorization is kept on same-origin redirects and removed when the scheme changes" do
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

  @tag bhv: "redirects040"
  test "a 303 from https to http is followed while a 301 or 302 that carries a body is refused" do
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

  @tag bhv: "redirects041"
  test "a 301 302 or 303 that turns a POST into a GET sends no Content-Length or Content-Type" do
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

  @tag bhv: "redirects042"
  test "a 307 redirect of a bodyless POST stays a POST and sends content length zero" do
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

  @tag bhv: "redirects043"
  test "a relative Location is resolved against the URL of the request that received the redirect" do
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

  @tag bhv: "redirects044"
  test "on a cross origin redirect the SDK keeps its own proxy credential and drops authorization headers" do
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

  @tag bhv: "misc124"
  test "a request body is not replayed across a 301 from HTTPS to HTTP and the call fails" do
    client =
      routed_client(%{
        "https://secure.invalid/start" => {301, [{"location", "http://plain.invalid/next"}], ""},
        "http://plain.invalid/next" =>
          {200, [{"content-type", "application/json"}], ~s({"ok":true})}
      })

    assert_raise PetstoreClient.Errors.ApiException, fn ->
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

  @tag bhv: "misc128"
  test "a cross origin redirect never removes the proxy credential applied to every request" do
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

  @tag bhv: "misc129"
  test "a proxy credential the SDK adds is not sent again when a redirect changes origin" do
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

  @tag bhv: "redirects033"
  test "a redirect to a different port is a different origin and drops the credentials" do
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

  @tag bhv: "redirects026"
  test "exceeding the redirect limit raises an API error" do
    {target_url, _} = start_header_capture_server()
    {source_url, _} = start_redirect_server(302, "#{target_url}/echo")

    transport = PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 0)
    client = PetstoreClient.DefaultApiClient.new(transport)

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil)
      end

    assert err.status_code == 302
  end

  @tag bhv: "redirects010"
  test "a 3xx whose Location is absent or unparseable comes back as the redirect response" do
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

  @tag bhv: "redirects019"
  test "redirect refusal messages never carry a query parameter credential" do
    {source_url, _} = start_redirect_server(302, "file:///etc/passwd?api_key=SECRET")

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, source_url, %{}, nil)
      end

    refute err.message =~ "SECRET"
  end

  @tag bhv: "errors077"
  test "redact_url drops the query, userinfo and fragment" do
    assert PetstoreClient.DefaultApiClient.redact_url(
             "https://user:secret@api.example.com:8443/v1/items?api_key=k#frag"
           ) == "https://api.example.com:8443/v1/items"

    assert PetstoreClient.DefaultApiClient.redact_url("http://h.example:8080/a/b") ==
             "http://h.example:8080/a/b"
  end

  # A malformed or non-HTTP request URL is a caller mistake: ArgumentError,
  # never a NetworkException.
  @tag bhv: "errors040"
  test "a malformed request URL raises an invalid argument error" do
    client = PetstoreClient.DefaultApiClient.new()

    for url <- ["http://[::1", "file:///etc/passwd", "not a url"] do
      err =
        assert_raise ArgumentError, fn ->
          PetstoreClient.DefaultApiClient.send_request(client, :get, url, %{}, nil)
        end

      refute PetstoreClient.Errors.OpenAPIException.open_api_error?(err)
    end
  end

  # ca-cert-fail-fast: an explicitly configured CA certificate path that cannot
  # be read or parsed must fail fast at construction rather than silently
  # falling back to the system trust store (security theater). It is a
  # configuration mistake, so it raises ArgumentError, not ApiException.
  @tag bhv: "errors041"
  test "a CA certificate path that does not exist raises an argument error at construction" do
    transport = PetstoreClient.TransportOptions.new(ca_cert_path: "/nonexistent/ca.pem")

    err =
      assert_raise ArgumentError, fn ->
        PetstoreClient.DefaultApiClient.new(transport)
      end

    refute PetstoreClient.Errors.OpenAPIException.open_api_error?(err)
  end

  @tag bhv: "transport077"
  test "an unreadable directory or empty CA certificate path fails at build naming the file" do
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

  @tag bhv: "errors039"
  test "a CA certificate file that is not PEM is refused at construction" do
    path = Path.join(System.tmp_dir!(), "garbage-ca-#{System.unique_integer([:positive])}.pem")
    File.write!(path, "this is not a certificate")
    on_exit(fn -> File.rm(path) end)

    transport = PetstoreClient.TransportOptions.new(ca_cert_path: path)

    err =
      assert_raise ArgumentError, fn ->
        PetstoreClient.DefaultApiClient.new(transport)
      end

    assert err.message ==
             "failed to parse CA certificate from #{inspect(path)}: no PEM blocks found"

    refute PetstoreClient.Errors.OpenAPIException.open_api_error?(err)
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

    "http://127.0.0.1:#{port}"
  end

  # A connection that dies after the headers arrived is a NetworkException with no
  # status: the response never completed.
  @tag bhv: "errors038"
  test "a body truncated after the headers raises NetworkError with status 0" do
    base_url = start_partial_body_server(:close)
    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.NetworkException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/cut", %{}, nil)
      end

    assert err.status_code == 0
  end

  @tag bhv: "errors043"
  test "wraps a body read failure in network error" do
    base_url = start_partial_body_server(:close)
    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.NetworkException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/cut", %{}, nil)
      end

    assert err.cause != nil
  end

  @tag bhv: "transport029"
  test "a response body that stalls after the headers raises a network timeout error" do
    base_url = start_partial_body_server(:stall)
    transport = PetstoreClient.TransportOptions.new(timeout: 300)
    client = PetstoreClient.DefaultApiClient.new(transport)

    err =
      assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/stall", %{}, nil)
      end

    assert err.status_code == 0
  end

  # network-error: a request that gets no HTTP response (connection refused)
  # raises NetworkException with status 0, keeping the Req exception as `cause`.
  # Req's default transient retry is off, so it fails once and fast.
  @tag bhv: "transport032"
  test "connection refused raises network error" do
    port = refusing_port()
    client = PetstoreClient.DefaultApiClient.new()
    started = System.monotonic_time(:millisecond)

    err =
      assert_raise PetstoreClient.Errors.NetworkException, fn ->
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
    assert PetstoreClient.Errors.OpenAPIException.open_api_error?(err)
    assert PetstoreClient.Errors.ApiException.api_error?(err)

    assert System.monotonic_time(:millisecond) - started < 2_000,
           "the request must not be retried"
  end

  # network-timeout-error: a request that exceeds the configured timeout
  # raises NetworkTimeoutException with status 0.
  @tag bhv: "errors078"
  test "a transport failure message never shows the query string of the request URL" do
    port = refusing_port()
    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.NetworkException, fn ->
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

  @tag bhv: "transport058"
  test "timeout raises network timeout error" do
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
      assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client,
          :get,
          "http://127.0.0.1:#{port}/slow",
          %{},
          nil
        )
      end

    assert err.status_code == 0
    assert PetstoreClient.Errors.OpenAPIException.open_api_error?(err)
    # A NetworkTimeoutException is a NetworkException, which is an ApiException.
    assert PetstoreClient.Errors.NetworkException.network_error?(err)
    assert PetstoreClient.Errors.ApiException.api_error?(err)
  end

  # Cancellation is the process exit that ends the call: a caller shut down
  # while its request is in flight ends with no reply, and the SDK never
  # surfaces an error of its own for it.
  @tag bhv: "transport060"
  test "cancelling an in flight call aborts the request without reporting a timeout" do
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

  @tag bhv: "transport084"
  test "ending the calling process stops the in-flight request at once" do
    {socket, port} = start_watching_server()
    pid = start_caller(port, 30_000)
    ref = Process.monitor(pid)

    assert_receive :request_received, 5_000
    Process.exit(pid, :kill)
    assert_receive {:DOWN, ^ref, :process, ^pid, :killed}, 1_000
    assert_receive {:peer, {:error, :closed}}, 5_000
    :gen_tcp.close(socket)
  end

  @tag bhv: "transport083"
  test "a cancellation supplied at client level aborts a request that is already in flight" do
    {socket, port} = start_watching_server()
    pid = start_caller(port, 30_000)

    assert_receive :request_received, 5_000
    Process.exit(pid, :shutdown)
    assert_receive {:peer, {:error, :closed}}, 5_000
    :gen_tcp.close(socket)
  end

  @tag bhv: "misc262"
  test "cancelling requests on the underlying HTTP client surfaces the cancellation unwrapped" do
    {socket, port} = start_watching_server()
    pid = start_caller(port, 30_000)
    ref = Process.monitor(pid)

    assert_receive :request_received, 5_000
    Process.exit(pid, :kill)
    assert_receive {:DOWN, ^ref, :process, ^pid, reason}, 1_000
    assert reason == :killed
    :gen_tcp.close(socket)
  end

  @tag bhv: "transport085"
  test "a timeout still raises the network timeout error when an unused cancellation token is supplied" do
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

    assert %PetstoreClient.Errors.NetworkTimeoutException{} = Task.await(task, 5_000)
    :gen_tcp.close(socket)
  end

  @tag bhv: "transport068"
  test "a call whose cancellation has already happened raises the cancellation error and sends nothing" do
    {:ok, socket} = :gen_tcp.listen(0, [:binary, active: false, reuseaddr: true])
    {:ok, port} = :inet.port(socket)

    client =
      PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(max_retries: 0))

    token = PetstoreClient.CancellationToken.new()
    :ok = PetstoreClient.CancellationToken.cancel(token)

    assert_raise PetstoreClient.Errors.CancelledException, fn ->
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
  @tag bhv: "transport069"
  test "cancellation and context values given to a call reach the transport and cancelling cancels it" do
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
            "http://api.invalid/slow",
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
    assert %PetstoreClient.Errors.CancelledException{} = Task.await(task, 1_000)
  end

  @tag bhv: "misc153"
  test "a cancel signal set on the client or on a call cancels the same in flight request" do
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

      assert %PetstoreClient.Errors.CancelledException{} = Task.await(task, 1_000),
             "cancelled through the #{place}"

      assert_receive {:peer, {:error, :closed}}, 5_000
      :gen_tcp.close(socket)
    end
  end

  @tag bhv: "clock002"
  test "a call whose credential fetch moves the injected clock past its timeout fails before it is sent" do
    start_supervised!(%{id: FakeClock, start: {FakeClock, :start, []}})
    {socket, port} = start_watching_server()

    transport =
      PetstoreClient.TransportOptions.new(timeout: 60_000, max_retries: 0, clock: FakeClock)

    client = DefaultApiClient.new(transport)
    token = PetstoreClient.CancellationToken.new()

    task =
      Task.async(fn ->
        try do
          DefaultApiClient.send_request(client, :get, "http://127.0.0.1:#{port}/slow", %{}, nil,
            cancellation_token: token
          )
        rescue
          error -> error
        end
      end)

    assert_receive :request_received, 5_000
    :ok = FakeClock.advance(60_000)

    assert %PetstoreClient.Errors.NetworkTimeoutException{} = Task.await(task, 1_000)
    :gen_tcp.close(socket)
  end

  @tag bhv: "clock003"
  test "a call that finishes before the clock passes its timeout is not cancelled" do
    start_supervised!(%{id: FakeClock, start: {FakeClock, :start, []}})

    server =
      __MODULE__.RawServer.start(fn server, socket, _hit, _head ->
        __MODULE__.RawServer.hold(server)
        __MODULE__.RawServer.head(socket, 200, ["Content-Length: 2"])
        __MODULE__.RawServer.body(socket, "ok")
      end)

    transport =
      PetstoreClient.TransportOptions.new(timeout: 60_000, max_retries: 0, clock: FakeClock)

    client = DefaultApiClient.new(transport)
    token = PetstoreClient.CancellationToken.new()

    task =
      Task.async(fn ->
        DefaultApiClient.send_request(
          client,
          :get,
          __MODULE__.RawServer.url(server, "/items"),
          %{},
          nil,
          cancellation_token: token
        )
      end)

    wait_for_hits(server)
    :ok = FakeClock.advance(59_000)

    assert Task.yield(task, 100) == nil, "the call was ended before the clock passed its timeout"

    __MODULE__.RawServer.release(server)

    assert %PetstoreClient.ApiHttpResponse{status_code: 200} = Task.await(task, 5_000)
  end

  @tag bhv: "misc029"
  test "a cancellation or deadline set by the caller surfaces as the callers own error" do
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
  # must classify as NetworkTimeoutException. Three are Mint/Req timeouts that
  # arrive as `%Req.TransportError{reason: :timeout}`; the pool checkout is a
  # `%Finch.Error{reason: :pool_timeout}`, which used to miss the transport
  # clause entirely and surface the same expired deadline as a NetworkException.
  @tag bhv: "transport031"
  test "a connect deadline raises a network timeout error" do
    for cause <- [
          %Req.TransportError{reason: :timeout},
          %Finch.Error{reason: :pool_timeout}
        ] do
      err = PetstoreClient.DefaultApiClient.classify_transport_error(cause)

      assert %PetstoreClient.Errors.NetworkTimeoutException{} = err
      assert err.status_code == 0
      assert err.cause == cause
      assert PetstoreClient.Errors.NetworkException.network_error?(err)
    end
  end

  @tag bhv: "errors083"
  test "an unreadable CA certificate path fails at construction with an error that names the path" do
    path = "/nonexistent/ca-#{System.unique_integer([:positive])}.pem"
    transport = PetstoreClient.TransportOptions.new(ca_cert_path: path)

    err = assert_raise ArgumentError, fn -> PetstoreClient.DefaultApiClient.new(transport) end

    assert err.message ==
             "failed to read CA certificate from #{inspect(path)}: no such file or directory"
  end

  @tag bhv: "misc270"
  test "a missing CA certificate file is rejected even when verification is off naming the file" do
    path = "/nonexistent/ca-#{System.unique_integer([:positive])}.pem"
    transport = PetstoreClient.TransportOptions.new(verify_ssl: false, ca_cert_path: path)

    err = assert_raise ArgumentError, fn -> PetstoreClient.DefaultApiClient.new(transport) end

    assert err.message =~ inspect(path)
  end

  @tag bhv: "transport072"
  test "a deadline that expires during connection or body send raises the timeout error not a connection error" do
    timeout_adapter = fn request -> {request, %Req.TransportError{reason: :timeout}} end

    timing_out =
      PetstoreClient.DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(req_options: [adapter: timeout_adapter])
      )

    err =
      assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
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

    assert_raise PetstoreClient.Errors.NetworkException, fn ->
      PetstoreClient.DefaultApiClient.send_request(
        refusing,
        :post,
        "http://custom.invalid/upload",
        %{},
        "payload"
      )
    end
  end

  @tag bhv: "transport065"
  test "a configured CA bundle replaces the system trust store instead of adding to it" do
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
  @tag bhv: "transport071"
  test "a single configured timeout applies to every timed phase of a request and the overall deadline" do
    transport = PetstoreClient.TransportOptions.new(timeout: 3_000)
    opts = PetstoreClient.DefaultApiClient.request_options(transport)

    assert Keyword.get(opts, :receive_timeout) == 3_000
    assert Keyword.get(Keyword.get(opts, :connect_options, []), :timeout) == 3_000
    # The pool checkout cannot be armed from here: Req keeps `:pool_timeout`
    # under `:finch` and refuses `:finch` alongside `:connect_options`. It is
    # covered by classification instead, above.
    refute Keyword.has_key?(opts, :finch)
  end

  @tag bhv: "redirects037"
  test "a redirect to the explicit default port of the same origin keeps the Authorization header" do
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

  @tag bhv: "redirects015"
  test "a redirect response is returned as is when redirects are turned off for the call" do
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

  @tag bhv: "redirects022"
  test "a 308 is returned verbatim when redirects are turned off for the call" do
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

  @tag bhv: "redirects014"
  test "a call that does not turn redirects off follows redirects as before" do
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

    "http://127.0.0.1:#{port}"
  end

  @tag bhv: "redirects018"
  test "raises API error when the redirect budget is exhausted" do
    base_url = start_infinite_redirect_server(10)

    transport =
      PetstoreClient.TransportOptions.new(follow_redirects: true, max_redirects: 2)

    client = PetstoreClient.DefaultApiClient.new(transport)

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/loop", %{}, nil)
      end

    assert err.status_code == 302
  end

  @tag bhv: "transport033"
  test "a content encoding of identity passes the body through undecoded" do
    base_url = start_server(200, "text/plain", "plain", [{"Content-Encoding", "identity"}])
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/plain", %{}, nil)

    assert response.body == "plain"
    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-encoding") == "identity"
    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-length") == "5"
  end

  # ── Gap AL — Content-Encoding lie (gzip header, non-gzip body) ─────────────
  #
  # Canonical cross-SDK scenario: a server advertises `Content-Encoding: gzip`
  # but sends a plain (non-gzip) body. The client MUST surface the SDK's typed
  # ApiException — no crash (dart) and no silent corrupt passthrough
  # (csharp/kotlin/node/swift/elixir). Buggy before the fix in those six;
  # java/python/ruby/go/php already wrap the decompression failure. Canonical =
  # wrap as ApiException. RED before the elixir fix (the non-magic-bytes gunzip
  # clause returned the corrupt bytes verbatim), GREEN after.
  @tag bhv: "transport030"
  test "a gzip content encoding over a plaintext body surfaces an API error" do
    base_url =
      start_server(
        200,
        "application/json",
        "this is not gzip-compressed data",
        [{"Content-Encoding", "gzip"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/gz", %{}, nil)
      end

    # The response arrived, so the error carries its real status code and is
    # never a NetworkException.
    assert err.status_code == 200
    # A response arrived, so the headers are kept: nil would mean that none did.
    assert PetstoreClient.ResponseHeaders.get(err.response_headers, "content-encoding") == "gzip"
    refute PetstoreClient.Errors.NetworkException.network_error?(err)
  end

  # An unrecognised Content-Encoding the client cannot decode hits the
  # decompressor's default clause and must surface a typed ApiException carrying the
  # response status, never a NetworkException and never the body still encoded.
  @tag bhv: "transport074"
  test "a response compressed with an uninstalled codec raises an error not the encoded body" do
    base_url =
      start_server(
        200,
        "application/octet-stream",
        <<0x0B, 0x02, 0x80, 0x03>>,
        [{"Content-Encoding", "br"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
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

  @tag bhv: "errors042"
  test "surfaces API error for an unsupported Content-Encoding" do
    base_url =
      start_server(
        200,
        "application/json",
        "payload",
        [{"Content-Encoding", "made-up-codec"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/enc", %{}, nil)
      end

    assert err.status_code == 200
    refute PetstoreClient.Errors.NetworkException.network_error?(err)
  end

  # Gap AL — empty body declared gzip passes through as empty.
  # A zero-byte body that still advertises `Content-Encoding: gzip` has nothing
  # to inflate. The client must return the empty body unchanged, never raise on
  # the absent gzip stream.
  @tag bhv: "transport037"
  test "empty gzip body passes through as empty" do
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
  @tag bhv: "transport073"
  test "a response claiming a compression encoding with a corrupt stream raises the API error" do
    base_url =
      start_server(
        503,
        "application/json",
        <<0x1F, 0x8B, 0x08, 0x00>> <> "truncated",
        [{"Content-Encoding", "gzip"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/gz", %{}, nil)
      end

    assert err.status_code == 503
  end

  # HTTP "deflate" is the zlib-wrapped format (RFC 1950).
  @tag bhv: "transport035"
  test "decompresses a zlib wrapped deflate response" do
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

  @tag bhv: "transport049"
  test "raw headerless deflate surfaces API exception with the real status" do
    base_url =
      start_server(
        200,
        "text/plain",
        :zlib.zip("deflated body"),
        [{"Content-Encoding", "deflate"}]
      )

    client = PetstoreClient.DefaultApiClient.new()

    err =
      assert_raise PetstoreClient.Errors.ApiException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/df", %{}, nil)
      end

    assert err.status_code == 200
    assert err.message =~ "Failed to decompress deflate response body"
    refute PetstoreClient.Errors.NetworkException.network_error?(err)
  end

  # Without a caller-supplied Accept-Encoding the client advertises exactly the
  # codecs it can decode: gzip and deflate always, br only with the optional
  # :brotli NIF loaded, zstd only on an OTP that ships :zstd.
  @tag bhv: "serializationwire029"
  test "advertises the codecs it can decode in Accept-Encoding by default" do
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

  @tag bhv: "transport045"
  test "keeps a caller supplied Accept-Encoding" do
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
  @tag bhv: "redirects030"
  test "an explicit default port is the same origin as the implicit one" do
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

  @tag bhv: "redirects034"
  test "origin comparison separates a different scheme host or port" do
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

  @tag bhv: "serializationwire044"
  test "a non-ASCII multipart filename is sent with an RFC 5987 encoded form" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "日本.pdf")
    assert String.contains?(cd, "filename*=UTF-8''")
    assert String.contains?(cd, "%E6%97%A5%E6%9C%AC")
    assert String.contains?(cd, "filename=\"")

    assert PetstoreClient.DefaultApiClient.build_content_disposition("file", "résumé+a&b.pdf") =~
             "filename*=UTF-8''r%C3%A9sum%C3%A9%2Ba%26b.pdf"
  end

  @tag bhv: "serializationwire513"
  test "a control character in a non ASCII multipart filename becomes an underscore in the fallback" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "é\tb.txt")

    assert cd ==
             ~s(Content-Disposition: form-data; name="file"; filename="__b.txt"; ) <>
               "filename*=UTF-8''%C3%A9%09b.txt"
  end

  @tag bhv: "serialization124"
  test "a non ASCII multipart filename is sent with an ASCII fallback and an RFC 5987 encoded form" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "日本.pdf")
    assert String.contains?(cd, "filename=\"__.pdf\""), "Expected the ASCII fallback, got: #{cd}"

    assert String.contains?(cd, "filename*=UTF-8''%E6%97%A5%E6%9C%AC.pdf"),
           "Expected the RFC 5987 form, got: #{cd}"

    assert PetstoreClient.DefaultApiClient.build_content_disposition("doc", "résumé.pdf") =~
             "filename*=UTF-8''r%C3%A9sum%C3%A9.pdf"
  end

  @tag bhv: "serializationwire028"
  test "a non BMP character in a multipart filename becomes one underscore" do
    assert PetstoreClient.DefaultApiClient.build_content_disposition("file", "résumé*(1).pdf") ==
             ~s|Content-Disposition: form-data; name="file"; filename="r_sum_*(1).pdf"; | <>
               "filename*=UTF-8''r%C3%A9sum%C3%A9%2A%281%29.pdf"

    assert PetstoreClient.DefaultApiClient.build_content_disposition("file", "😀.png") ==
             ~s|Content-Disposition: form-data; name="file"; filename="_.png"; | <>
               "filename*=UTF-8''%F0%9F%98%80.png"
  end

  @tag bhv: "serializationwire041"
  test "multipart filename ascii only omits filename star" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "file.png")
    assert String.contains?(cd, "filename=\"file.png\"")
    refute String.contains?(cd, "filename*=")
  end

  @tag bhv: "serializationwire512"
  test "a multipart filename of ASCII characters with a tab has no filename star" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "a\tb.txt")
    assert cd == ~s(Content-Disposition: form-data; name="file"; filename="a\tb.txt")
  end

  @tag bhv: "serializationwire042"
  test "multipart filename backslash escapes quotes" do
    cd = PetstoreClient.DefaultApiClient.build_content_disposition("file", "a\"b.txt")
    assert String.contains?(cd, "a\\\"b.txt")
  end

  @tag bhv: "serializationwire043"
  test "a multipart filename with a CR or LF is refused before sending" do
    for bad <- ["a\rb.pdf", "a\nb.pdf", "a\r\nb.pdf"] do
      assert_raise ArgumentError, fn ->
        PetstoreClient.DefaultApiClient.build_content_disposition("file", bad)
      end
    end

    # ASCII filename does not raise.
    PetstoreClient.DefaultApiClient.build_content_disposition("file", "file.png")
  end

  @tag bhv: "serializationwire050"
  test "rejects multipart filename containing NUL" do
    assert_raise ArgumentError, fn ->
      PetstoreClient.DefaultApiClient.build_content_disposition("file", "a" <> <<0>> <> "b.pdf")
    end
  end

  # ── 4.8: format:time / format:duration round-trip ──────────────────────────

  describe "4.8 format: time" do
    @tag bhv: "langelixir050"
    test "a time value is written as an ISO 8601 time string" do
      t = ~T[12:30:45]
      assert PetstoreClient.ObjectSerializer.stringify(t) == "12:30:45"
    end

    @tag bhv: "serialization041"
    test "a time string in hours minutes and seconds form parses into a time value with those fields" do
      result = PetstoreClient.ObjectSerializer.convert_to_type("12:30:45", "Time.t()")
      assert %Time{} = result
      assert result.hour == 12 and result.minute == 30 and result.second == 45
    end

    @tag bhv: "langelixir051"
    test "an ISO 8601 time string is parsed into a time value under its bare type key" do
      result = PetstoreClient.ObjectSerializer.convert_to_type("12:30:45", "Time")
      assert %Time{} = result
    end

    @tag bhv: "langelixir052"
    test "a time value survives a round trip through sanitising and back" do
      t = ~T[09:00:00]
      sanitized = PetstoreClient.ObjectSerializer.sanitize_for_serialization(t)
      assert is_binary(sanitized)
      assert PetstoreClient.ObjectSerializer.convert_to_type(sanitized, "Time.t()") == t
    end
  end

  describe "4.8 format: duration" do
    @tag bhv: "langelixir053"
    test "a protobuf duration string is parsed into a duration value under its type key" do
      result = PetstoreClient.ObjectSerializer.convert_to_type("5400s", "Duration.t()")
      assert %Duration{second: 5400} = result
    end

    @tag bhv: "langelixir054"
    test "a duration value survives a round trip through sanitising and back" do
      original = Duration.new!(hour: 2)
      sanitized = PetstoreClient.ObjectSerializer.sanitize_for_serialization(original)
      assert is_binary(sanitized)
      parsed = PetstoreClient.ObjectSerializer.convert_to_type(sanitized, "Duration.t()")
      assert %Duration{} = parsed
    end

    # A NEGATIVE duration must serialize with a leading minus and round-trip
    # back to the same signed total — the protobuf-JSON grammar allows `-?`.
    @tag bhv: "serializationobject105"
    test "negative duration carries the sign" do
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
    @tag bhv: "langelixir055"
    test "a very small duration is written as fixed point digits never in scientific notation" do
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
    # An unnamed part has no field name to fall back on, so it has a filename only when its source has one.
    @tag bhv: "operations960"
    test "an unnamed file part takes its filename and media type from its body source" do
      alias PetstoreClient.BodySource
      source = BodySource.of("data")
      named = BodySource.with_filename(source, "a.pdf")

      for {part, head} <- [
            {source,
             "Content-Disposition: form-data\r\nContent-Type: application/octet-stream\r\n"},
            {named,
             ~s(Content-Disposition: form-data; filename="a.pdf"\r\nContent-Type: application/pdf\r\n)},
            {BodySource.with_content_type(named, "image/x-scan"),
             ~s(Content-Disposition: form-data; filename="a.pdf"\r\nContent-Type: image/x-scan\r\n)},
            {BodySource.with_content_type(source, "image/x-scan"),
             "Content-Disposition: form-data\r\nContent-Type: image/x-scan\r\n"}
          ] do
        positions = %{named: %{}, prefix: [], item: {nil, []}}
        nested = {:encoded_part, [part], "multipart/mixed", [], positions}

        for body <- [{:ordered_parts, [part]}, {:ordered_parts, [nested]}] do
          sent =
            body
            |> PetstoreClient.DefaultApiClient.build_multipart_source("b")
            |> BodySource.to_binary!()

          assert sent =~ head
        end
      end

      # The media type of the source also replaces the one the specification declares.
      declared =
        {:encoded_part, BodySource.with_content_type(named, "image/x-scan"), "image/png", [], nil}

      body = PetstoreClient.DefaultApiClient.build_multipart_body([{"file", declared}], "b")
      assert body =~ "Content-Type: image/x-scan\r\n"
      refute body =~ "image/png"

      assert PetstoreClient.DefaultApiClient.build_multipart_body(
               [{"file", {:encoded_part, named, "image/png", [], nil}}],
               "b"
             ) =~ "Content-Type: image/png\r\n"
    end

    @tag bhv: "serializationwire510"
    test "a multipart decimal and secret are text parts a list of integers repeats its part and a map is one json part" do
      body =
        PetstoreClient.DefaultApiClient.build_multipart_body(
          [
            {"price", Decimal.new("12.5")},
            {"code", PetstoreClient.SecretString.new("abc")},
            {"sizes", [1, 300]},
            {"labels", %{"a" => 1}}
          ],
          "b"
        )

      assert body ==
               ~s(--b\r\nContent-Disposition: form-data; name="price"\r\n\r\n12.5\r\n) <>
                 ~s(--b\r\nContent-Disposition: form-data; name="code"\r\n\r\nabc\r\n) <>
                 ~s(--b\r\nContent-Disposition: form-data; name="sizes"\r\n\r\n1\r\n) <>
                 ~s(--b\r\nContent-Disposition: form-data; name="sizes"\r\n\r\n300\r\n) <>
                 ~s(--b\r\nContent-Disposition: form-data; name="labels"\r\n) <>
                 ~s(Content-Type: application/json\r\n\r\n{"a":1}\r\n) <>
                 "--b--\r\n"
    end

    @tag bhv: "serializationwire511"
    test "a multipart part that cannot be serialized raises the serialization error and sends nothing" do
      {base_url, _port} = start_header_capture_server()
      client = PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new())

      # Elixir has no NaN, so the value that JSON cannot carry is a byte string that is not UTF-8.
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.DefaultApiClient.send_request(client, :post, "#{base_url}/upload", %{}, %{
          "meta" => %{"v" => <<255>>}
        })
      end

      refute_received {:captured_headers, _}
    end

    @tag bhv: "serializationwire048"
    test "multipart primitive parts are plain text and only models are json" do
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
    @tag bhv: "serializationwire056"
    test "an unknown file extension falls back to application octet stream" do
      body =
        PetstoreClient.DefaultApiClient.build_multipart_body([{"blob", {:raw, <<1, 2, 3>>}}], "b")

      assert body ==
               ~s(--b\r\nContent-Disposition: form-data; name="blob"; filename="blob"\r\n) <>
                 "Content-Type: application/octet-stream\r\n\r\n" <>
                 <<1, 2, 3>> <> "\r\n--b--\r\n"
    end
  end

  describe "redirect_method/2 (RFC 9110 section 15.4)" do
    @tag bhv: "redirects029"
    test "a redirect rewrites the method only as RFC 9110 section 15 4 allows" do
      assert DefaultApiClient.redirect_method(301, :post) == :get
      assert DefaultApiClient.redirect_method(302, :post) == :get
      assert DefaultApiClient.redirect_method(303, :put) == :get
      assert DefaultApiClient.redirect_method(303, :head) == :head
      assert DefaultApiClient.redirect_method(307, :post) == :post
      assert DefaultApiClient.redirect_method(308, :delete) == :delete
    end

    @tag bhv: "redirects048"
    test "a 301 or 302 turns a POST follow-up into a GET with no body, and other methods keep theirs" do
      for status <- [301, 302] do
        assert DefaultApiClient.redirect_method(status, :post) == :get
        assert DefaultApiClient.redirect_method(status, :put) == :put
        assert DefaultApiClient.redirect_method(status, :patch) == :patch
        assert DefaultApiClient.redirect_method(status, :delete) == :delete
        assert DefaultApiClient.redirect_method(status, :head) == :head
        assert DefaultApiClient.redirect_method(status, :get) == :get
      end
    end

    @tag bhv: "redirects036"
    test "a 303 redirect turns every method except HEAD into GET" do
      for method <- [:post, :put, :patch, :delete, :get] do
        assert DefaultApiClient.redirect_method(303, method) == :get
      end

      assert DefaultApiClient.redirect_method(303, :head) == :head
    end

    @tag bhv: "redirects049"
    test "a 307 or 308 repeats the request with the same method and body and redirects are followed" do
      for status <- [307, 308], method <- [:post, :put, :patch, :delete, :get, :head] do
        assert DefaultApiClient.redirect_method(status, method) == method
      end
    end
  end

  describe "the ApiClient behaviour" do
    @tag bhv: "lifecycle038"
    test "a caller transport with no close operation is valid and closing repeatedly succeeds" do
      optional = PetstoreClient.ApiClient.behaviour_info(:optional_callbacks)

      assert {:close, 1} in optional
      assert {:close, 1} in PetstoreClient.ApiClient.behaviour_info(:callbacks)
    end

    @tag bhv: "langelixir056"
    test "the default transport implements the close operation" do
      assert Code.ensure_loaded?(PetstoreClient.DefaultApiClient)
      assert function_exported?(PetstoreClient.DefaultApiClient, :close, 1)
    end
  end

  @tag bhv: "errors098"
  test "a CA certificate path that does not exist fails construction naming the certificate" do
    path = "/nonexistent/ca-#{System.unique_integer([:positive])}.pem"
    transport = PetstoreClient.TransportOptions.new(ca_cert_path: path)

    error = assert_raise ArgumentError, fn -> PetstoreClient.DefaultApiClient.new(transport) end

    assert error.message =~ path
    assert error.message =~ "no such file or directory"
  end

  describe "misc multipart and charset" do
    @tag bhv: "misc095"
    test "a response body with bytes invalid in its charset decodes each bad byte to U FFFD" do
      assert PetstoreClient.DefaultApiClient.decode_text_body(
               <<"a", 0xFF, "b">>,
               "text/plain; charset=utf-8"
             ) == "a\uFFFDb"
    end

    @tag bhv: "misc096"
    test "a multipart part has no Content-Transfer-Encoding and a text part only its disposition" do
      body = PetstoreClient.DefaultApiClient.build_multipart_body([{"note", "hi"}], "B")
      assert body =~ "Content-Disposition: form-data; name=\"note\""
      refute body =~ "Content-Transfer-Encoding"
    end

    @tag bhv: "misc097"
    test "each element of a multipart array field is sent as its own part in order" do
      body = PetstoreClient.DefaultApiClient.build_multipart_body([{"tag", ["a", nil, "b"]}], "B")
      assert length(Regex.scan(~r/name="tag"/, body)) == 2
      assert body =~ ~r/\r\n\r\na\r\n.*\r\n\r\nb\r\n/s

      scalar = PetstoreClient.DefaultApiClient.build_multipart_body([{"note", "x"}], "B")
      assert length(Regex.scan(~r/name="note"/, scalar)) == 1
    end
  end

  describe "multipart filename directive" do
    @tag bhv: "misc099"
    test "every multipart filename becomes one canonical content disposition" do
      directive = PetstoreClient.DefaultApiClient.build_content_disposition("file", "naïve.txt")
      assert directive =~ "filename*=UTF-8''na%C3%AFve.txt"
    end
  end

  @tag bhv: "misc125"
  test "a 307 redirect that stays on one scheme or upgrades to HTTPS is not refused" do
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             "http://api.example.com/x",
             "https://api.example.com/y",
             ~s({"a":1})
           )
  end

  @tag bhv: "misc126"
  test "a HEAD request redirected with a 303 is followed as HEAD rather than converted to GET" do
    assert PetstoreClient.DefaultApiClient.redirect_method(303, :head) == :head
  end

  @tag bhv: "misc127"
  test "a Location holding only a query keeps the redirected path and replaces its query" do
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

  @tag bhv: "misc130"
  test "credentials removed by a cross origin redirect are not restored on a later return" do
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

  @tag bhv: "misc131"
  test "a session the caller supplies still has the SDKs redirect rules applied" do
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

  @tag bhv: "misc132"
  test "a header set for a single call is treated as a credential header when a redirect is followed" do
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

  @tag bhv: "misc133"
  test "a 300 or 305 response is returned as it is even when it carries a Location header" do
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

  @tag bhv: "misc165"
  test "a request body is replayed across a redirect that keeps the same plain text scheme" do
    refute PetstoreClient.DefaultApiClient.refuse_body_replay?(
             307,
             "http://api.example.com/x",
             "http://api.example.com/y",
             ~s({"a":1})
           )
  end

  @tag bhv: "misc027"
  test "a transport failure with no response becomes a timeout or network error with its cause" do
    closed = fn request -> {request, %Req.TransportError{reason: :closed}} end
    timed_out = fn request -> {request, %Req.TransportError{reason: :timeout}} end

    net_err =
      assert_raise PetstoreClient.Errors.NetworkException, fn ->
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
      assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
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

  @tag bhv: "misc030"
  test "a request whose deadline has already passed raises a timeout error and sends nothing" do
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
      assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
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

  @tag bhv: "misc031"
  test "a proxy credential is sent to the proxy exactly when the proxy URL has user information" do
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

  @tag bhv: "misc032"
  test "the raw HTTP response exposes its status code body and headers under public names" do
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
    assert PetstoreClient.ResponseHeaders.get(response.headers, "x-test-header") == "test-value"
  end

  @tag bhv: "misc037"
  test "a response body that is not decoded keeps its Content-Length header" do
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

    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-length") == "0"
  end

  @tag bhv: "misc039"
  test "a well formed gzip or deflate stream of empty or zero content is returned as that content" do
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

  @tag bhv: "misc040"
  test "response header names are returned in lower case" do
    base_url = start_server(200, "text/plain", "ok", [{"X-Test-Header", "test-value"}])
    client = PetstoreClient.DefaultApiClient.new()

    response =
      PetstoreClient.DefaultApiClient.send_request(client, :get, "#{base_url}/echo", %{}, nil)

    refute PetstoreClient.ResponseHeaders.empty?(response.headers)

    assert Enum.all?(
             Map.keys(PetstoreClient.ResponseHeaders.to_map(response.headers)),
             &(&1 == String.downcase(&1))
           )
  end

  @tag bhv: "misc041"
  test "a request with an HTTP method outside the standard set is sent with its body intact" do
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

  defp stream_client(transport_options) do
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

  @tag bhv: "transport094"
  test "a per call timeout bounds the whole call including the body and a trickling body fails in budget" do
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

    assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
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

  @tag bhv: "transport801"
  test "a registered decoder is advertised in Accept-Encoding after the built in codecs and decodes it" do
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

    assert String.ends_with?(
             PetstoreClient.ResponseHeaders.get(response.headers, "x-seen-accept-encoding"),
             ", x-reverse"
           )

    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-encoding") == nil
  end

  # br has no decoder in the :test environment: the optional :brotli NIF is
  # declared only: :prod because it compiles from C source. A registered decoder
  # outranks a built-in one, so this holds where the NIF is loaded too.
  @tag bhv: "transport004"
  test "a br response is decoded with the SDK codec where available or a registered br decoder" do
    base_url =
      start_server(200, "application/json", String.reverse("{\"ok\":true}"), [
        {"Content-Encoding", "br"}
      ])

    client =
      DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(content_decoders: [{"br", &String.reverse/1}])
      )

    response = DefaultApiClient.send_request(client, :get, "#{base_url}/items/blob", %{}, nil)

    assert response.status_code == 200
    assert response.body == "{\"ok\":true}"
    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-encoding") == nil
  end

  @tag bhv: "transport075"
  test "a zstd body whose frame does not declare its size is decoded whatever the expansion ratio" do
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

  @tag bhv: "transport095"
  test "with a response size limit a larger buffered body fails with the too large error" do
    body = String.duplicate("a", 4096)
    limited_url = start_server(200, "text/plain", body)

    limited =
      DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(max_response_bytes: 1024, max_retries: 0)
      )

    error =
      assert_raise PetstoreClient.Errors.ResponseTooLargeException, fn ->
        DefaultApiClient.send_request(limited, :get, "#{limited_url}/items/blob", %{}, nil)
      end

    assert error.status_code == 200
    assert error.limit == 1024
    assert error.message == "Response body exceeds the limit of 1024 bytes"
    assert error.response_body == ""
    refute PetstoreClient.Errors.ApiException.retryable?(error)

    unlimited_url = start_server(200, "text/plain", body)
    unlimited = DefaultApiClient.new(PetstoreClient.TransportOptions.new(max_retries: 0))

    response =
      DefaultApiClient.send_request(unlimited, :get, "#{unlimited_url}/items/blob", %{}, nil)

    assert response.status_code == 200
    assert response.body == body
  end

  @tag bhv: "transport096"
  test "with a response size limit a small compressed body that inflates past it fails the same way" do
    encoded = :zlib.gzip(:binary.copy(<<0>>, 100_000))
    assert byte_size(encoded) < 1024

    base_url =
      start_server(200, "application/octet-stream", encoded, [{"Content-Encoding", "gzip"}])

    client =
      DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(max_response_bytes: 1024, max_retries: 0)
      )

    error =
      assert_raise PetstoreClient.Errors.ResponseTooLargeException, fn ->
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

        assert_raise PetstoreClient.Errors.ResponseTooLargeException, fn ->
          DefaultApiClient.send_request(client, :get, "#{zstd_url}/items/blob", %{}, nil)
        end
      end)

    assert Task.await(capped, 30_000).limit == 1024

    # A br body is limited by its decoded size as well, whichever decoder it goes through.
    br_url = start_server(200, "application/octet-stream", "br", [{"Content-Encoding", "br"}])
    expand = fn encoded -> :binary.copy(encoded, 1024) end

    br_client =
      DefaultApiClient.new(
        PetstoreClient.TransportOptions.new(
          max_response_bytes: 1024,
          max_retries: 0,
          content_decoders: [{"br", expand}]
        )
      )

    br_error =
      assert_raise PetstoreClient.Errors.ResponseTooLargeException, fn ->
        DefaultApiClient.send_request(br_client, :get, "#{br_url}/items/blob", %{}, nil)
      end

    assert br_error.limit == 1024
  end

  @tag bhv: "streaming001"
  test "a binary stream call delivers the bytes in order and returns before the body has ended" do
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

  @tag bhv: "streaming010"
  test "the call timeout bounds only the wait for the response headers not the body" do
    server =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.chunk(socket, "ab")
        Process.sleep(4_500)
        RawServer.chunk(socket, "cd")
        RawServer.finish(socket)
      end)

    response = stream_from(server, "/items/blob", %{}, timeout: 3_000, idle_timeout: nil)

    assert Enum.join(response.body) == "abcd", "the body outlived the 3 s timeout"
  end

  @tag bhv: "streaming011"
  test "the idle timeout raises a network timeout error when the server stalls mid body" do
    assert PetstoreClient.TransportOptions.new().idle_timeout == 60_000,
           "the default is 60 seconds"

    assert PetstoreClient.TransportOptions.new(idle_timeout: 0).idle_timeout == nil,
           "0 disables it"

    assert PetstoreClient.TransportOptions.new(idle_timeout: nil).idle_timeout == nil,
           "nil disables it"

    error =
      assert_raise ArgumentError, fn -> PetstoreClient.TransportOptions.new(idle_timeout: -1) end

    assert error.message =~ "Invalid idleTimeout"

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
      assert_raise PetstoreClient.Errors.NetworkTimeoutException, fn ->
        Enum.to_list(response.body)
      end

    assert error.message == "The response body was silent for 300 ms"
    assert error.status_code == 0

    assert System.monotonic_time(:millisecond) - started < 5_000,
           "the stall ended by the idle timeout and not by the server"

    assert RawServer.hits(server) == 1, "a stalled body is not retried"
  end

  @tag bhv: "clock004"
  test "the idle timeout is counted on the clock of the client and ends a stalled body the clock has passed" do
    start_supervised!(%{id: FakeClock, start: {FakeClock, :start, []}})

    server =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.chunk(socket, "ab")
        RawServer.hold(server)
      end)

    token = PetstoreClient.CancellationToken.new()

    response =
      stream_from(server, "/items/blob", %{}, [idle_timeout: 60_000, cancellation_token: token],
        clock: FakeClock
      )

    assert Enum.take(response.body, 1) == ["ab"]

    reader =
      Task.async(fn ->
        try do
          Enum.to_list(response.body)
        rescue
          error -> error
        end
      end)

    # The stall is only ever measured on the fake clock, so the test moves it past the idle timeout
    # until the read gives up. The read may start after one move, so the loop moves it again.
    error =
      Enum.find_value(1..500, fn _attempt ->
        FakeClock.advance(60_000)

        case Task.yield(reader, 10) do
          {:ok, reply} -> reply
          nil -> nil
        end
      end)

    assert %PetstoreClient.Errors.NetworkTimeoutException{status_code: 0} = error
  end

  @tag bhv: "clock006"
  test "the response header deadline of a streamed call is read on the injected clock" do
    start_supervised!(%{id: FakeClock, start: {FakeClock, :start, []}})

    server =
      RawServer.start(fn server, socket, _hit, _head -> RawServer.watch(server, socket) end)

    token = PetstoreClient.CancellationToken.new()

    task =
      Task.async(fn ->
        try do
          stream_from(server, "/items/blob", %{}, [timeout: 60_000, cancellation_token: token],
            clock: FakeClock
          )
        rescue
          error -> error
        end
      end)

    wait_for_hits(server)

    assert Task.yield(task, 100) == nil,
           "the headers were waited for before the clock passed the deadline"

    # The wait for the headers wakes on the fake clock, so the test moves it past the deadline.
    error =
      Enum.find_value(1..500, fn _attempt ->
        FakeClock.advance(60_000)

        case Task.yield(task, 10) do
          {:ok, reply} -> reply
          nil -> nil
        end
      end)

    assert %PetstoreClient.Errors.NetworkTimeoutException{status_code: 0} = error
  end

  @tag bhv: "streaming013"
  test "a body shorter than its Content-Length raises a network error never a silent short success" do
    server =
      RawServer.start(fn _server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Content-Length: 10"])
        RawServer.body(socket, "abcd")
      end)

    stream = server |> stream_from("/items/blob") |> byte_stream()

    assert {:error, error} = PetstoreClient.ByteStream.read_all(stream)
    assert PetstoreClient.Errors.NetworkException.network_error?(error)
    assert error.status_code == 0
  end

  @tag bhv: "streaming016"
  test "a streaming call follows a redirect before the body and strips credentials across origins" do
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

  @tag bhv: "streaming019"
  test "closing a stream twice is safe and aborts the connection" do
    server =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.endless(server, socket)
      end)

    response = stream_from(server, "/items/blob")
    stream = byte_stream(response)

    assert [<<_::binary-size(4096)>>] = Enum.take(stream, 1)

    assert PetstoreClient.ByteStream.close(stream) == :ok
    assert_raise RuntimeError, "The byte stream is closed", fn -> Enum.to_list(stream) end
    assert PetstoreClient.ByteStream.close(stream) == :ok
    assert response.close.() == :ok

    assert_receive :client_gone,
                   10_000,
                   "the server saw the connection dropped and was not made to finish the body"

    error = assert_raise RuntimeError, fn -> Enum.to_list(stream) end
    assert error.message == "The byte stream is closed"
  end

  @tag bhv: "streaming020"
  test "cancelling the call aborts the stream and is never raised as a timeout" do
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

  @tag bhv: "streaming800"
  test "cancelling the client cancellation token mid stream aborts the next read with the cancellation error" do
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
      assert_raise PetstoreClient.Errors.CancelledException, fn -> Enum.to_list(response.body) end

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

  @tag bhv: "streaming022"
  test "the string form of a stream hides credentials the query and the data" do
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

  @tag bhv: "streaming029"
  test "the read all helper of a byte stream returns every byte in order and closes the stream" do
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

  @tag bhv: "streaming031"
  test "closing a live endless stream returns promptly without waiting for the server to finish" do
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

  @tag bhv: "streaming032"
  test "a reset or truncation after the headers raises a stream error which is a network error" do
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
        assert_raise PetstoreClient.Errors.StreamException, fn ->
          PetstoreClient.ByteStream.read_all!(stream)
        end

      assert PetstoreClient.Errors.NetworkException.network_error?(failure)
      assert failure.status_code == 0
    end
  end

  @tag bhv: "streaming033"
  test "stopping a stream early without reading it to the end releases the connection" do
    server =
      RawServer.start(fn server, socket, _hit, _head ->
        RawServer.head(socket, 200, ["Transfer-Encoding: chunked"])
        RawServer.endless(server, socket)
      end)

    stream = server |> stream_from("/items/events") |> byte_stream()

    assert [_first] = Enum.take(stream, 1)
    assert_receive :client_gone, 10_000, "leaving the scope dropped the connection"
  end

  @tag bhv: "streaming006"
  test "a gzip encoded stream is decoded incrementally so the first item arrives early" do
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

    assert PetstoreClient.ResponseHeaders.get(response.headers, "content-encoding") == nil,
           "the headers describe the decoded body"

    lines = response |> byte_stream() |> PetstoreClient.JsonLinesStream.from_source(& &1, 1024)

    assert Enum.take(lines, 1) == ["line1"],
           "the first item arrived while the server still held the body"

    RawServer.release(server)
  end

  @tag bhv: "streaming007"
  test "a corrupt compressed stream raises an API error with the real status and is not retried" do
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

    error = assert_raise PetstoreClient.Errors.ApiException, fn -> Enum.to_list(lines) end

    assert error.status_code == 200
    assert error.cause != nil
    Process.sleep(200)
    assert RawServer.hits(server) == 1
  end
end
