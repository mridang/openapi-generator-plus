defmodule PetstoreClient.ClientTest do
  # Not async: some tests set the credential variable of the whole VM.
  use ExUnit.Case, async: false

  alias PetstoreClient.ServerConfiguration

  setup do
    saved =
      Map.new(["SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"], fn name -> {name, System.get_env(name)} end)

    on_exit(fn -> System.put_env(saved) end)
  end

  @tag bhv: "lifecycle012"
  test "a client can be built with an authenticator alone" do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "test-token")

    client = PetstoreClient.Client.new(authenticator)

    assert %PetstoreClient.Client{} = client
  end

  @tag bhv: "lifecycle010"
  test "a client can be built with an authenticator and null transport options" do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "test-token")

    client = PetstoreClient.Client.new(authenticator, nil)

    assert %PetstoreClient.Client{} = client
  end

  @tag bhv: "lifecycle011"
  test "construct with authenticator and transport options" do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "test-token")
    transport = PetstoreClient.TransportOptions.new()

    client = PetstoreClient.Client.new(authenticator, transport)

    assert %PetstoreClient.Client{} = client
  end

  @tag bhv: "lifecycle042"
  test "a client built with a caller supplied HTTP transport sends its requests through it" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, :through_adapter)
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "test-token")
    client = PetstoreClient.Client.new(authenticator, transport)

    assert {:ok, _result} = call_through(client).()
    assert_received :through_adapter
  end

  @tag bhv: "langelixir020"
  test "closing a client releases its transport and its authenticators token manager" do
    authenticator =
      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
        "/api/v3",
        "id",
        "secret",
        "https://auth.example.com/token",
        []
      )

    client = PetstoreClient.Client.new(authenticator)
    manager = authenticator.token_manager
    assert Process.alive?(manager)

    assert PetstoreClient.Client.close(client) == :ok
    refute Process.alive?(manager)
    assert PetstoreClient.Client.close(client) == :ok

    err =
      assert_raise RuntimeError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client.api_client,
          :get,
          "http://api.invalid/never",
          %{},
          nil
        )
      end

    assert err.message == "ApiClient has been closed and can no longer send requests"
  end

  @tag bhv: "streaming021"
  test "closing the client cancels open streams and the next read raises the closed client error" do
    {:ok, listen} = :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true])
    {:ok, port} = :inet.port(listen)

    spawn_link(fn ->
      {:ok, socket} = :gen_tcp.accept(listen, 10_000)
      {:ok, _head} = :gen_tcp.recv(socket, 0, 5_000)

      :gen_tcp.send(
        socket,
        "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n4\r\ntick\r\n"
      )

      Process.sleep(20_000)
    end)

    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "test-token")
    client = PetstoreClient.Client.new(authenticator)
    url = "http://127.0.0.1:#{port}/items/events"
    open = PetstoreClient.DefaultApiClient.send_streaming(client.api_client, :get, url, %{}, nil)
    assert Enum.take(open.body, 1) == ["tick"]

    started = System.monotonic_time(:millisecond)
    assert PetstoreClient.Client.close(client) == :ok

    assert System.monotonic_time(:millisecond) - started < 5_000,
           "closing did not wait for the endless stream"

    cancelled = assert_raise RuntimeError, fn -> Enum.to_list(open.body) end
    assert cancelled.message == "ApiClient has been closed and can no longer send requests"

    assert_raise RuntimeError, fn ->
      PetstoreClient.DefaultApiClient.send_streaming(client.api_client, :get, url, %{}, nil)
    end
  end

  @tag bhv: "langelixir021"
  test "closing a client works when its authenticator holds no resources to release" do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "test-token")
    client = PetstoreClient.Client.new(authenticator)

    assert PetstoreClient.Client.close(client) == :ok
  end

  # A fake of the whole client, built from fake groups: it holds no transport
  # and tells the test process each time it is closed.
  defmodule FakeClient do
    @behaviour PetstoreClient.ClientBehaviour

    defstruct [
      :notify,
      :adoptions,
      :documents,
      :health,
      :notices,
      :pet,
      :problems,
      :store,
      :tasks
    ]

    @impl true
    def adoptions(%__MODULE__{} = client), do: client.adoptions

    @impl true
    def documents(%__MODULE__{} = client), do: client.documents

    @impl true
    def health(%__MODULE__{} = client), do: client.health

    @impl true
    def notices(%__MODULE__{} = client), do: client.notices

    @impl true
    def pet(%__MODULE__{} = client), do: client.pet

    @impl true
    def problems(%__MODULE__{} = client), do: client.problems

    @impl true
    def store(%__MODULE__{} = client), do: client.store

    @impl true
    def tasks(%__MODULE__{} = client), do: client.tasks

    @impl true
    def close(%__MODULE__{notify: notify}) do
      send(notify, :fake_client_closed)
      :ok
    end
  end

  @tag bhv: "mocking008"
  test "a fake client built from fake groups never opens a connection and closing it does not fail" do
    fake =
      struct!(FakeClient,
        notify: self(),
        adoptions: :fake_adoptions,
        documents: :fake_documents,
        health: :fake_health,
        notices: :fake_notices,
        pet: :fake_pet,
        problems: :fake_problems,
        store: :fake_store,
        tasks: :fake_tasks
      )

    assert FakeClient.adoptions(fake) == :fake_adoptions
    assert FakeClient.documents(fake) == :fake_documents
    assert FakeClient.health(fake) == :fake_health
    assert FakeClient.notices(fake) == :fake_notices
    assert FakeClient.pet(fake) == :fake_pet
    assert FakeClient.problems(fake) == :fake_problems
    assert FakeClient.store(fake) == :fake_store
    assert FakeClient.tasks(fake) == :fake_tasks

    assert FakeClient.close(fake) == :ok
    assert FakeClient.close(fake) == :ok

    assert_received :fake_client_closed
    assert_received :fake_client_closed
  end

  # An authenticator that tells the test process each time the client releases it.
  defmodule ClosingAuthenticator do
    use PetstoreClient.Auth.BaseAuthenticator

    defstruct [:notify, :label]

    @impl true
    def host(%__MODULE__{}), do: "http://closing.invalid"

    @impl true
    def auth_headers(%__MODULE__{}), do: %{}

    def close(%__MODULE__{notify: notify, label: label}), do: send(notify, {:released, label})
  end

  # Answers every request with an empty 200 once the test sends it `:proceed`,
  # and tells the test process when a request is waiting.
  defp blocked_transport do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:waiting, self()})

      receive do
        :proceed -> :ok
      end

      {request, Req.Response.new(status: 200, body: "")}
    end

    {adapter,
     PetstoreClient.TransportOptions.new(req_options: [adapter: adapter], max_retries: 0)}
  end

  defp call_through(client) do
    state = %{
      api_client: client.api_client,
      authenticator: client.authenticator,
      scheme_authenticators: client.schemes,
      config: PetstoreClient.Configuration.new(base_url: "http://closing.invalid")
    }

    fn ->
      PetstoreClient.Api.BaseApi.invoke_api_for_result(
        state,
        :get,
        "/slow",
        %{},
        %{},
        nil,
        ["application/json"],
        "application/json",
        nil,
        PetstoreClient.Api.BaseApi.no_auth()
      )
    end
  end

  @tag bhv: "lifecycle021"
  test "closing the client lets a running request finish" do
    {_adapter, transport} = blocked_transport()
    authenticator = %ClosingAuthenticator{notify: self()}
    client = PetstoreClient.Client.new(authenticator, transport)
    call = call_through(client)

    task = Task.async(call)
    assert_receive {:waiting, in_flight}, 5_000

    assert PetstoreClient.Client.close(client) == :ok
    refute_received {:released, _label}

    send(in_flight, :proceed)
    assert {:ok, %{status_code: 200}} = Task.await(task)
    assert_received {:released, nil}
  end

  @tag bhv: "lifecycle028"
  test "an explicit host and token win over the environment" do
    name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
    System.put_env(name, "env-token")

    authenticator =
      PetstoreClient.Auth.BearerAuthenticator.new("https://arg.example.com", "arg-token")

    client = PetstoreClient.Client.new(authenticator)

    assert PetstoreClient.Auth.BearerAuthenticator.host(client.authenticator) ==
             "https://arg.example.com"

    assert PetstoreClient.Auth.BearerAuthenticator.auth_headers(client.authenticator)[
             "Authorization"
           ] == "Bearer arg-token"
  end

  @tag bhv: "lifecycle032"
  test "a token passed to the client is preferred to the one in the environment" do
    name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
    System.put_env(name, "env-token")

    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "passed-token")
    client = PetstoreClient.Client.new(authenticator)

    assert PetstoreClient.Auth.BearerAuthenticator.auth_headers(client.authenticator)[
             "Authorization"
           ] == "Bearer passed-token"
  end

  @tag bhv: "lifecycle008"
  test "closed client rejects further requests" do
    authenticator = %ClosingAuthenticator{notify: self()}
    {_adapter, transport} = blocked_transport()
    client = PetstoreClient.Client.new(authenticator, transport)
    call = call_through(client)

    assert PetstoreClient.Client.close(client) == :ok

    error = assert_raise RuntimeError, call
    assert error.message == "ApiClient has been closed and can no longer send requests"
    refute_received {:waiting, _pid}
  end

  @tag bhv: "lifecycle035"
  test "a request after close fails with the closed client error and never reaches the transport" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, :reached_transport)
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport =
      PetstoreClient.TransportOptions.new(req_options: [adapter: adapter], max_retries: 0)

    client = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)

    assert PetstoreClient.Client.close(client) == :ok

    error = assert_raise RuntimeError, call_through(client)
    assert error.message == "ApiClient has been closed and can no longer send requests"
    refute_received :reached_transport
  end

  @tag bhv: "lifecycle043"
  test "after close a new request fails with a closed client error and never reaches the network" do
    client = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()})
    assert PetstoreClient.Client.close(client) == :ok

    error = assert_raise RuntimeError, call_through(client)
    assert error.message == "ApiClient has been closed and can no longer send requests"
  end

  @tag bhv: "lifecycle044"
  test "a request in flight when the client is closed retries included still completes" do
    {_adapter, transport} = blocked_transport()
    client = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)

    task = Task.async(call_through(client))
    assert_receive {:waiting, in_flight}, 5_000
    assert PetstoreClient.Client.close(client) == :ok

    send(in_flight, :proceed)
    assert {:ok, _result} = Task.await(task)
  end

  @tag bhv: "lifecycle045"
  test "closing the SDK client does not close an HTTP client or session the caller supplied" do
    adapter = fn request -> {request, Req.Response.new(status: 200, body: "")} end
    transport = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])

    first = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)
    assert PetstoreClient.Client.close(first) == :ok

    second = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)
    assert {:ok, _result} = call_through(second).()
  end

  @tag bhv: "lifecycle036"
  test "closing a client a second time raises no error and releases nothing further" do
    client = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()})

    assert PetstoreClient.Client.close(client) == :ok
    assert_received {:released, nil}
    assert PetstoreClient.Client.close(client) == :ok
    refute_received {:released, _label}
  end

  @tag bhv: "lifecycle037"
  test "closing during in flight requests releases resources only after the last one finishes" do
    {_adapter, transport} = blocked_transport()
    client = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)
    call = call_through(client)

    task = Task.async(call)
    assert_receive {:waiting, in_flight}, 5_000
    assert PetstoreClient.Client.close(client) == :ok
    send(in_flight, :proceed)
    assert {:ok, _result} = Task.await(task)
    assert_received {:released, nil}

    assert PetstoreClient.Client.close(client) == :ok
    refute_received {:released, _label}
  end

  @tag bhv: "lifecycle009"
  test "closing a client never closes a transport the caller supplied" do
    {adapter, transport} = blocked_transport()
    first = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)
    second = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)

    assert PetstoreClient.Client.close(first) == :ok
    refute_received {:waiting, _pid}
    assert first.api_client.transport_options.req_options[:adapter] == adapter

    task = Task.async(call_through(second))
    assert_receive {:waiting, in_flight}, 5_000
    send(in_flight, :proceed)
    assert {:ok, %{status_code: 200}} = Task.await(task)
  end

  @tag bhv: "lifecycle015"
  test "takes one optional keyword credential per security scheme named after it" do
    credential = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "scheme-token")

    client = PetstoreClient.Client.new(nil, nil, pet_store_basic: credential)

    assert client.authenticator == nil
    assert client.schemes == %{"petStoreBasic" => credential}
    assert client.adoptions.scheme_authenticators == client.schemes
    assert client.adoptions.authenticator == nil
  end

  @tag bhv: "lifecycle030"
  test "the base URL comes from the default authenticator then the first scheme credential" do
    default = PetstoreClient.Auth.BearerAuthenticator.new("https://default.example.com", "t")
    credential = PetstoreClient.Auth.BearerAuthenticator.new("https://scheme.example.com", "t")

    with_default = PetstoreClient.Client.new(default, nil, pet_store_basic: credential)
    assert with_default.adoptions.config.base_url == "https://default.example.com"

    schemes_only = PetstoreClient.Client.new(nil, nil, pet_store_basic: credential)
    assert schemes_only.adoptions.config.base_url == "https://scheme.example.com"
  end

  @tag bhv: "langelixir022"
  test "a credential keyed to a name that is not a declared security scheme is refused" do
    credential = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "scheme-token")

    assert_raise ArgumentError, ~r/unknown keys \[:no_such_scheme\]/, fn ->
      PetstoreClient.Client.new(credential, nil, no_such_scheme: credential)
    end
  end

  @tag bhv: "lifecycle039"
  test "a client with no host or an empty token is refused at construction" do
    assert_raise ArgumentError, fn ->
      PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", "")
    end

    assert_raise ArgumentError, ~r/A base URL is required/, fn ->
      PetstoreClient.Client.new(PetstoreClient.Auth.BearerAuthenticator.new("", "valid-token"))
    end

    client =
      PetstoreClient.Client.new(
        PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", "valid-token")
      )

    assert %PetstoreClient.Client{} = client
    assert PetstoreClient.Client.close(client) == :ok
  end

  @tag bhv: "lifecycle040"
  test "leaving the languages scoped disposal construct closes the client and its transport" do
    authenticator =
      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
        "/api/v3",
        "id",
        "secret",
        "https://auth.example.com/token",
        []
      )

    client = PetstoreClient.Client.new(authenticator)
    manager = authenticator.token_manager

    try do
      assert Process.alive?(manager)
    after
      assert PetstoreClient.Client.close(client) == :ok
    end

    refute Process.alive?(manager)

    err =
      assert_raise RuntimeError, fn ->
        PetstoreClient.DefaultApiClient.send_request(
          client.api_client,
          :get,
          "http://api.invalid/never",
          %{},
          nil
        )
      end

    assert err.message == "ApiClient has been closed and can no longer send requests"
  end

  @tag bhv: "lifecycle026"
  test "a client built with no credential at all is refused" do
    assert_raise ArgumentError, ~r/At least one credential is required/, fn ->
      PetstoreClient.Client.new(nil)
    end

    assert_raise ArgumentError, ~r/At least one credential is required/, fn ->
      PetstoreClient.Client.new(nil, nil, pet_store_basic: nil)
    end
  end

  @tag bhv: "langelixir023"
  test "closing a client releases the authenticator and each scheme credential exactly once" do
    default = %ClosingAuthenticator{notify: self(), label: :default}
    credential = %ClosingAuthenticator{notify: self(), label: :scheme}
    client = PetstoreClient.Client.new(default, nil, pet_store_basic: credential)

    assert PetstoreClient.Client.close(client) == :ok
    assert PetstoreClient.Client.close(client) == :ok

    assert_received {:released, :default}
    assert_received {:released, :scheme}
    refute_received {:released, _label}
  end

  @tag bhv: "lifecycle002"
  test "an API key in header mode rejects CRLF and non-ASCII characters" do
    for key <- ["abc\r", "abc\n", "kéy"] do
      assert_raise ArgumentError, fn ->
        PetstoreClient.Auth.ApiKeyAuthenticator.new("/api/v3", "X-Api-Key", key, :header)
      end
    end
  end

  @tag bhv: "lifecycle003"
  test "the API key authenticator in query mode accepts non-ASCII characters" do
    authenticator =
      PetstoreClient.Auth.ApiKeyAuthenticator.new("/api/v3", "api_key", "kéy ñ", :query)

    assert PetstoreClient.Auth.ApiKeyAuthenticator.query_params(authenticator) == %{
             "api_key" => "kéy ñ"
           }
  end

  @tag bhv: "lifecycle007"
  test "close on a client with a supplied transport leaves that transport usable" do
    adapter = fn request -> {request, Req.Response.new(status: 200, body: "")} end

    transport =
      PetstoreClient.TransportOptions.new(req_options: [adapter: adapter], max_retries: 0)

    first = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)
    second = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)

    assert PetstoreClient.Client.close(first) == :ok

    assert {:ok, %{status_code: 200}} = call_through(second).()
  end

  @tag bhv: "lifecycle017"
  test "a client built with a token provider asks it for the token" do
    {:ok, counter} = Agent.start_link(fn -> 0 end)

    provider = fn ->
      "t" <> Integer.to_string(Agent.get_and_update(counter, fn n -> {n + 1, n + 1} end))
    end

    client =
      PetstoreClient.Client.new(PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", provider))

    assert PetstoreClient.Auth.BearerAuthenticator.auth_headers(client.authenticator)[
             "Authorization"
           ] == "Bearer t1"

    assert PetstoreClient.Auth.BearerAuthenticator.auth_headers(client.authenticator)[
             "Authorization"
           ] == "Bearer t2"
  end

  @tag bhv: "lifecycle006"
  test "the bearer authenticator rejects CRLF and non ASCII characters per RFC 7230" do
    assert_raise ArgumentError, fn ->
      PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "tok\r\nInjected: yes")
    end

    assert_raise ArgumentError, fn ->
      PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "ñoño")
    end
  end

  @tag bhv: "lifecycle005"
  test "a bearer authenticator refuses an empty token" do
    # bearer-no-empty-token-guard: an empty/whitespace token would emit a
    # bare "Authorization: Bearer " header, sending the request
    # unauthenticated, so new/2 must reject it.
    assert_raise ArgumentError, fn ->
      PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "")
    end

    assert_raise ArgumentError, fn ->
      PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "   ")
    end
  end

  @tag bhv: "lifecycle004"
  test "the API key authenticator in header mode rejects CR LF and non ASCII characters" do
    # HEADER location must reject anything outside printable ASCII + TAB
    # to prevent header injection (\r\n) and silent UTF-8 mangling that
    # varies per HTTP lib.
    assert_raise ArgumentError, fn ->
      PetstoreClient.Auth.ApiKeyAuthenticator.new(
        "/api/v3",
        "X-Api-Key",
        "abc\r\nInjected: yes",
        :header
      )
    end

    assert_raise ArgumentError, fn ->
      PetstoreClient.Auth.ApiKeyAuthenticator.new("/api/v3", "X-Api-Key", "kéy", :header)
    end

    # Non-header locations accept arbitrary chars.
    query_auth = PetstoreClient.Auth.ApiKeyAuthenticator.new("/api/v3", "api_key", "kéy", :query)

    assert PetstoreClient.Auth.ApiKeyAuthenticator.query_params(query_auth) == %{
             "api_key" => "kéy"
           }
  end

  @tag bhv: "misc203"
  test "calling close on a client that is already closed does nothing and raises no error" do
    client =
      PetstoreClient.Client.new(
        PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", "test-token")
      )

    assert PetstoreClient.Client.close(client) == :ok
    assert PetstoreClient.Client.close(client) == :ok
  end

  @tag bhv: "misc204"
  test "a client built without a required host or token fails at once with a missing credential error" do
    assert_raise ArgumentError, ~r/At least one credential is required/, fn ->
      PetstoreClient.Client.new(nil)
    end
  end

  @tag bhv: "misc206"
  test "a client built with only a default authenticator takes its host from that authenticator" do
    authenticator =
      PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", "test-token")

    client = PetstoreClient.Client.new(authenticator)

    assert PetstoreClient.Auth.BearerAuthenticator.host(client.authenticator) ==
             "https://api.example.com"

    assert PetstoreClient.Client.close(client) == :ok
  end

  @tag bhv: "misc207"
  test "a credential not passed to the constructor is read from the matching environment variable" do
    name = "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"
    System.put_env(name, "from-env")

    client =
      PetstoreClient.Client.new(
        PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", nil)
      )

    assert PetstoreClient.Auth.BearerAuthenticator.auth_headers(client.authenticator)[
             "Authorization"
           ] == "Bearer from-env"

    assert PetstoreClient.Client.close(client) == :ok
  end

  @tag bhv: "misc183"
  test "closing a client whose credentials hold nothing that needs releasing succeeds" do
    client =
      PetstoreClient.Client.new(
        PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", "test-token")
      )

    assert PetstoreClient.Client.close(client) == :ok
  end

  @tag bhv: "misc184"
  test "closing a client returns without waiting for a running request and does not cancel it" do
    {_adapter, transport} = blocked_transport()
    client = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()}, transport)

    task = Task.async(call_through(client))
    assert_receive {:waiting, in_flight}, 5_000

    assert PetstoreClient.Client.close(client) == :ok
    assert Task.yield(task, 0) == nil

    send(in_flight, :proceed)
    assert {:ok, _result} = Task.await(task)
  end

  @tag bhv: "misc188"
  test "a client reports itself as closed only after close has been called on it" do
    client = PetstoreClient.Client.new(%ClosingAuthenticator{notify: self()})
    refute_received {:released, _label}

    assert PetstoreClient.Client.close(client) == :ok
    error = assert_raise RuntimeError, call_through(client)
    assert error.message == "ApiClient has been closed and can no longer send requests"
  end

  @tag bhv: "lifecycle001"
  test "the client exposes every API group" do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "test-token")

    client = PetstoreClient.Client.new(authenticator)

    assert client.adoptions != nil
    assert client.documents != nil
    assert client.health != nil
    assert client.notices != nil
    assert client.pet != nil
    assert client.problems != nil
    assert client.store != nil
    assert client.tasks != nil
  end

  @tag bhv: "auth025"
  test "a credential that sends HTTP requests uses the clients transport" do
    authenticator =
      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
        "/api/v3",
        "id",
        "secret",
        "https://auth.example.com/token",
        []
      )

    client = PetstoreClient.Client.new(authenticator)

    assert Agent.get(authenticator.token_manager, & &1.api_client) == client.api_client
  end

  @tag bhv: "misc064"
  test "an operation that declares no security never sends the clients default credential" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:authorization, Req.Request.get_header(request, "authorization")})
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "default-token")
    client = PetstoreClient.Client.new(authenticator, transport)

    state = %{
      api_client: client.api_client,
      authenticator: client.authenticator,
      scheme_authenticators: client.schemes,
      config: PetstoreClient.Configuration.new(base_url: "http://closing.invalid")
    }

    assert {:ok, _result} =
             PetstoreClient.Api.BaseApi.invoke_api_for_result(
               state,
               :get,
               "/slow",
               %{},
               %{},
               nil,
               ["application/json"],
               "application/json",
               nil,
               PetstoreClient.Api.BaseApi.no_auth()
             )

    assert_received {:authorization, []}
  end

  @tag bhv: "misc066"
  test "a token providers value is sent as the bearer credential on the authenticated request" do
    test_pid = self()

    adapter = fn request ->
      send(test_pid, {:authorization, Req.Request.get_header(request, "authorization")})
      {request, Req.Response.new(status: 200, body: "")}
    end

    transport = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])

    authenticator =
      PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", fn -> "provider-token" end)

    client = PetstoreClient.Client.new(authenticator, transport)

    state = %{
      api_client: client.api_client,
      authenticator: client.authenticator,
      scheme_authenticators: client.schemes,
      config: PetstoreClient.Configuration.new(base_url: "http://closing.invalid")
    }

    assert {:ok, _result} =
             PetstoreClient.Api.BaseApi.invoke_api_for_result(
               state,
               :get,
               "/slow",
               %{},
               %{},
               nil,
               ["application/json"],
               "application/json",
               nil,
               PetstoreClient.Api.BaseApi.scheme_auth(state, [])
             )

    assert_received {:authorization, ["Bearer provider-token"]}
  end

  @tag bhv: "misc067"
  test "when a token provider raises an error the request fails with that same error" do
    authenticator =
      PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", fn ->
        raise RuntimeError, "vault unavailable"
      end)

    assert_raise RuntimeError, "vault unavailable", fn ->
      PetstoreClient.Auth.BearerAuthenticator.auth_headers(authenticator)
    end
  end

  @tag bhv: "misc065"
  test "scheme credentials are copied when the API is built so later map changes do not reach it" do
    credential = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "first-token")

    client =
      PetstoreClient.Client.new(nil, nil, pet_store_basic: credential)

    credential = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "second-token")

    assert PetstoreClient.Auth.BearerAuthenticator.auth_headers(client.schemes["petStoreBasic"])[
             "Authorization"
           ] == "Bearer first-token"

    assert credential != client.schemes["petStoreBasic"]
  end

  @tag bhv: "misc071"
  test "a client level credential that needs the HTTP transport receives the clients own transport" do
    authenticator =
      PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
        "/api/v3",
        "id",
        "secret",
        "https://auth.example.com/token",
        []
      )

    client = PetstoreClient.Client.new(authenticator)

    assert Agent.get(authenticator.token_manager, & &1.api_client) == client.api_client
  end

  @tag bhv: "misc072"
  test "each API group of a client holds the default and scheme credentials it was built with" do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "default-token")
    credential = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "scheme-token")

    client =
      PetstoreClient.Client.new(authenticator, nil, pet_store_basic: credential)

    assert client.adoptions.authenticator == authenticator
    assert client.adoptions.scheme_authenticators == client.schemes
  end

  @tag bhv: "misc075"
  test "a credential keyed to a scheme the API does not declare is refused when the client is built" do
    credential = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "scheme-token")

    assert_raise ArgumentError, ~r/unknown keys \[:undeclared_scheme\]/, fn ->
      PetstoreClient.Client.new(credential, nil, undeclared_scheme: credential)
    end
  end

  @tag bhv: "mocking001"
  test "every API group has an interface listing its operations and the with http info variants" do
    adoptions_behaviours =
      PetstoreClient.Api.AdoptionsApi.module_info(:attributes)
      |> Keyword.get_values(:behaviour)
      |> List.flatten()

    assert PetstoreClient.Api.AdoptionsApiBehaviour in adoptions_behaviours

    adoptions_listed =
      PetstoreClient.Api.AdoptionsApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))

    assert :create_adoption in adoptions_listed
    assert :create_adoption! in adoptions_listed
    assert :create_adoption_with_http_info in adoptions_listed
    assert :find_pets_by_status in adoptions_listed
    assert :find_pets_by_status! in adoptions_listed
    assert :find_pets_by_status_with_http_info in adoptions_listed
    assert :get_adoption in adoptions_listed
    assert :get_adoption! in adoptions_listed
    assert :get_adoption_with_http_info in adoptions_listed
    assert :upload_adoption_contract in adoptions_listed
    assert :upload_adoption_contract! in adoptions_listed
    assert :upload_adoption_contract_with_http_info in adoptions_listed

    documents_behaviours =
      PetstoreClient.Api.DocumentsApi.module_info(:attributes)
      |> Keyword.get_values(:behaviour)
      |> List.flatten()

    assert PetstoreClient.Api.DocumentsApiBehaviour in documents_behaviours

    documents_listed =
      PetstoreClient.Api.DocumentsApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))

    assert :search_documents in documents_listed
    assert :search_documents! in documents_listed
    assert :search_documents_with_http_info in documents_listed

    health_behaviours =
      PetstoreClient.Api.HealthApi.module_info(:attributes)
      |> Keyword.get_values(:behaviour)
      |> List.flatten()

    assert PetstoreClient.Api.HealthApiBehaviour in health_behaviours

    health_listed =
      PetstoreClient.Api.HealthApiBehaviour.behaviour_info(:callbacks) |> Enum.map(&elem(&1, 0))

    assert :ping_health in health_listed
    assert :ping_health! in health_listed
    assert :ping_health_with_http_info in health_listed
    assert :probe_health in health_listed
    assert :probe_health! in health_listed
    assert :probe_health_with_http_info in health_listed

    notices_behaviours =
      PetstoreClient.Api.NoticesApi.module_info(:attributes)
      |> Keyword.get_values(:behaviour)
      |> List.flatten()

    assert PetstoreClient.Api.NoticesApiBehaviour in notices_behaviours

    notices_listed =
      PetstoreClient.Api.NoticesApiBehaviour.behaviour_info(:callbacks) |> Enum.map(&elem(&1, 0))

    assert :acknowledge_notice in notices_listed
    assert :acknowledge_notice! in notices_listed
    assert :acknowledge_notice_with_http_info in notices_listed
    assert :attach_notice_image in notices_listed
    assert :attach_notice_image! in notices_listed
    assert :attach_notice_image_with_http_info in notices_listed

    pet_behaviours =
      PetstoreClient.Api.PetApi.module_info(:attributes)
      |> Keyword.get_values(:behaviour)
      |> List.flatten()

    assert PetstoreClient.Api.PetApiBehaviour in pet_behaviours

    pet_listed =
      PetstoreClient.Api.PetApiBehaviour.behaviour_info(:callbacks) |> Enum.map(&elem(&1, 0))

    assert :add_pet in pet_listed
    assert :add_pet! in pet_listed
    assert :add_pet_with_http_info in pet_listed
    assert :add_pet_label in pet_listed
    assert :add_pet_label! in pet_listed
    assert :add_pet_label_with_http_info in pet_listed
    assert :add_pet_label_form in pet_listed
    assert :add_pet_label_form! in pet_listed
    assert :add_pet_label_form_with_http_info in pet_listed
    assert :add_pet_photos in pet_listed
    assert :add_pet_photos! in pet_listed
    assert :add_pet_photos_with_http_info in pet_listed
    assert :add_pet_treatment in pet_listed
    assert :add_pet_treatment! in pet_listed
    assert :add_pet_treatment_with_http_info in pet_listed
    assert :append_pet_note in pet_listed
    assert :append_pet_note! in pet_listed
    assert :append_pet_note_with_http_info in pet_listed
    assert :attach_pet_files in pet_listed
    assert :attach_pet_files! in pet_listed
    assert :attach_pet_files_with_http_info in pet_listed
    assert :attach_pet_image in pet_listed
    assert :attach_pet_image! in pet_listed
    assert :attach_pet_image_with_http_info in pet_listed
    assert :create_adoption in pet_listed
    assert :create_adoption! in pet_listed
    assert :create_adoption_with_http_info in pet_listed
    assert :delete_pet in pet_listed
    assert :delete_pet! in pet_listed
    assert :delete_pet_with_http_info in pet_listed
    assert :download_pet_document in pet_listed
    assert :download_pet_document! in pet_listed
    assert :download_pet_document_with_http_info in pet_listed
    assert :find_pets_born_on in pet_listed
    assert :find_pets_born_on! in pet_listed
    assert :find_pets_born_on_with_http_info in pet_listed
    assert :find_pets_by_status in pet_listed
    assert :find_pets_by_status! in pet_listed
    assert :find_pets_by_status_with_http_info in pet_listed
    assert :get_external_pet_info in pet_listed
    assert :get_external_pet_info! in pet_listed
    assert :get_external_pet_info_with_http_info in pet_listed
    assert :get_multi_server_pet_info in pet_listed
    assert :get_multi_server_pet_info! in pet_listed
    assert :get_multi_server_pet_info_with_http_info in pet_listed
    assert :get_pet_avatar in pet_listed
    assert :get_pet_avatar! in pet_listed
    assert :get_pet_avatar_with_http_info in pet_listed
    assert :get_pet_avatar_thumbnail in pet_listed
    assert :get_pet_avatar_thumbnail! in pet_listed
    assert :get_pet_avatar_thumbnail_with_http_info in pet_listed
    assert :get_pet_by_id in pet_listed
    assert :get_pet_by_id! in pet_listed
    assert :get_pet_by_id_with_http_info in pet_listed
    assert :get_pet_by_name in pet_listed
    assert :get_pet_by_name! in pet_listed
    assert :get_pet_by_name_with_http_info in pet_listed
    assert :get_pet_by_note in pet_listed
    assert :get_pet_by_note! in pet_listed
    assert :get_pet_by_note_with_http_info in pet_listed
    assert :get_pet_passport in pet_listed
    assert :get_pet_passport! in pet_listed
    assert :get_pet_passport_with_http_info in pet_listed
    assert :get_pet_photo in pet_listed
    assert :get_pet_photo! in pet_listed
    assert :get_pet_photo_with_http_info in pet_listed
    assert :get_pet_photo_jpeg in pet_listed
    assert :get_pet_photo_jpeg! in pet_listed
    assert :get_pet_photo_jpeg_with_http_info in pet_listed
    assert :get_pet_photo_png in pet_listed
    assert :get_pet_photo_png! in pet_listed
    assert :get_pet_photo_png_with_http_info in pet_listed
    assert :get_pet_summary in pet_listed
    assert :get_pet_summary! in pet_listed
    assert :get_pet_summary_with_http_info in pet_listed
    assert :get_pet_tag in pet_listed
    assert :get_pet_tag! in pet_listed
    assert :get_pet_tag_with_http_info in pet_listed
    assert :get_staging_pet_info in pet_listed
    assert :get_staging_pet_info! in pet_listed
    assert :get_staging_pet_info_with_http_info in pet_listed
    assert :list_pet_archive in pet_listed
    assert :list_pet_archive! in pet_listed
    assert :list_pet_archive_with_http_info in pet_listed
    assert :list_pet_catalog in pet_listed
    assert :list_pet_catalog! in pet_listed
    assert :list_pet_catalog_with_http_info in pet_listed
    assert :list_pet_events in pet_listed
    assert :list_pet_events! in pet_listed
    assert :list_pet_events_with_http_info in pet_listed
    assert :list_pet_feed in pet_listed
    assert :list_pet_feed! in pet_listed
    assert :list_pet_feed_with_http_info in pet_listed
    assert :list_pet_matches in pet_listed
    assert :list_pet_matches! in pet_listed
    assert :list_pet_matches_with_http_info in pet_listed
    assert :list_pet_next_url in pet_listed
    assert :list_pet_next_url! in pet_listed
    assert :list_pet_next_url_with_http_info in pet_listed
    assert :list_pet_notes in pet_listed
    assert :list_pet_notes! in pet_listed
    assert :list_pet_notes_with_http_info in pet_listed
    assert :list_pet_offsets in pet_listed
    assert :list_pet_offsets! in pet_listed
    assert :list_pet_offsets_with_http_info in pet_listed
    assert :list_pet_page_numbers in pet_listed
    assert :list_pet_page_numbers! in pet_listed
    assert :list_pet_page_numbers_with_http_info in pet_listed
    assert :list_pets_after in pet_listed
    assert :list_pets_after! in pet_listed
    assert :list_pets_after_with_http_info in pet_listed
    assert :post_note in pet_listed
    assert :post_note! in pet_listed
    assert :post_note_with_http_info in pet_listed
    assert :post_note_xml in pet_listed
    assert :post_note_xml! in pet_listed
    assert :post_note_xml_with_http_info in pet_listed
    assert :read_pet_as_machine in pet_listed
    assert :read_pet_as_machine! in pet_listed
    assert :read_pet_as_machine_with_http_info in pet_listed
    assert :record_pet_catalog_entry in pet_listed
    assert :record_pet_catalog_entry! in pet_listed
    assert :record_pet_catalog_entry_with_http_info in pet_listed
    assert :register_pet_webhook in pet_listed
    assert :register_pet_webhook! in pet_listed
    assert :register_pet_webhook_with_http_info in pet_listed
    assert :schedule_pet_reminder in pet_listed
    assert :schedule_pet_reminder! in pet_listed
    assert :schedule_pet_reminder_with_http_info in pet_listed
    assert :search_pets_by_owner in pet_listed
    assert :search_pets_by_owner! in pet_listed
    assert :search_pets_by_owner_with_http_info in pet_listed
    assert :set_pet_avatar in pet_listed
    assert :set_pet_avatar! in pet_listed
    assert :set_pet_avatar_with_http_info in pet_listed
    assert :set_pet_avatar_jpeg in pet_listed
    assert :set_pet_avatar_jpeg! in pet_listed
    assert :set_pet_avatar_jpeg_with_http_info in pet_listed
    assert :set_pet_avatar_png in pet_listed
    assert :set_pet_avatar_png! in pet_listed
    assert :set_pet_avatar_png_with_http_info in pet_listed
    assert :set_pet_avatar_thumbnail in pet_listed
    assert :set_pet_avatar_thumbnail! in pet_listed
    assert :set_pet_avatar_thumbnail_with_http_info in pet_listed
    assert :set_pet_preferences in pet_listed
    assert :set_pet_preferences! in pet_listed
    assert :set_pet_preferences_with_http_info in pet_listed
    assert :update_pet in pet_listed
    assert :update_pet! in pet_listed
    assert :update_pet_with_http_info in pet_listed
    assert :update_pet_profile in pet_listed
    assert :update_pet_profile! in pet_listed
    assert :update_pet_profile_with_http_info in pet_listed
    assert :upload_pet_certificate in pet_listed
    assert :upload_pet_certificate! in pet_listed
    assert :upload_pet_certificate_with_http_info in pet_listed
    assert :upload_pet_document in pet_listed
    assert :upload_pet_document! in pet_listed
    assert :upload_pet_document_with_http_info in pet_listed
    assert :upload_pet_document_octet in pet_listed
    assert :upload_pet_document_octet! in pet_listed
    assert :upload_pet_document_octet_with_http_info in pet_listed
    assert :upload_pet_scan in pet_listed
    assert :upload_pet_scan! in pet_listed
    assert :upload_pet_scan_with_http_info in pet_listed

    problems_behaviours =
      PetstoreClient.Api.ProblemsApi.module_info(:attributes)
      |> Keyword.get_values(:behaviour)
      |> List.flatten()

    assert PetstoreClient.Api.ProblemsApiBehaviour in problems_behaviours

    problems_listed =
      PetstoreClient.Api.ProblemsApiBehaviour.behaviour_info(:callbacks) |> Enum.map(&elem(&1, 0))

    assert :get_fallback in problems_listed
    assert :get_fallback! in problems_listed
    assert :get_fallback_with_http_info in problems_listed
    assert :get_member in problems_listed
    assert :get_member! in problems_listed
    assert :get_member_with_http_info in problems_listed
    assert :get_project in problems_listed
    assert :get_project! in problems_listed
    assert :get_project_with_http_info in problems_listed
    assert :get_range in problems_listed
    assert :get_range! in problems_listed
    assert :get_range_with_http_info in problems_listed
    assert :get_upstream in problems_listed
    assert :get_upstream! in problems_listed
    assert :get_upstream_with_http_info in problems_listed
    assert :take_lock in problems_listed
    assert :take_lock! in problems_listed
    assert :take_lock_with_http_info in problems_listed

    store_behaviours =
      PetstoreClient.Api.StoreApi.module_info(:attributes)
      |> Keyword.get_values(:behaviour)
      |> List.flatten()

    assert PetstoreClient.Api.StoreApiBehaviour in store_behaviours

    store_listed =
      PetstoreClient.Api.StoreApiBehaviour.behaviour_info(:callbacks) |> Enum.map(&elem(&1, 0))

    assert :audit_shelves in store_listed
    assert :audit_shelves! in store_listed
    assert :audit_shelves_with_http_info in store_listed
    assert :auditr153 in store_listed
    assert :auditr153! in store_listed
    assert :auditr153_with_http_info in store_listed
    assert :count_shelves in store_listed
    assert :count_shelves! in store_listed
    assert :count_shelves_with_http_info in store_listed
    assert :create_account in store_listed
    assert :create_account! in store_listed
    assert :create_account_with_http_info in store_listed
    assert :delete_order in store_listed
    assert :delete_order! in store_listed
    assert :delete_order_with_http_info in store_listed
    assert :export_order_lines_stream in store_listed
    assert :export_order_lines_stream! in store_listed
    assert :export_order_parts_stream in store_listed
    assert :export_order_parts_stream! in store_listed
    assert :export_orders_stream in store_listed
    assert :export_orders_stream! in store_listed
    assert :export_orders_sequence_stream in store_listed
    assert :export_orders_sequence_stream! in store_listed
    assert :export_shelves in store_listed
    assert :export_shelves! in store_listed
    assert :export_shelves_with_http_info in store_listed
    assert :follow_orders in store_listed
    assert :follow_orders! in store_listed
    assert :follow_orders_with_http_info in store_listed
    assert :follow_orders_stream in store_listed
    assert :follow_orders_stream! in store_listed
    assert :get_audit_trail in store_listed
    assert :get_audit_trail! in store_listed
    assert :get_audit_trail_with_http_info in store_listed
    assert :get_by_swatch in store_listed
    assert :get_by_swatch! in store_listed
    assert :get_by_swatch_with_http_info in store_listed
    assert :get_defaults in store_listed
    assert :get_defaults! in store_listed
    assert :get_defaults_with_http_info in store_listed
    assert :get_department in store_listed
    assert :get_department! in store_listed
    assert :get_department_with_http_info in store_listed
    assert :get_grouped_categories in store_listed
    assert :get_grouped_categories! in store_listed
    assert :get_grouped_categories_with_http_info in store_listed
    assert :get_inventory in store_listed
    assert :get_inventory! in store_listed
    assert :get_inventory_with_http_info in store_listed
    assert :get_ledger_entry in store_listed
    assert :get_ledger_entry! in store_listed
    assert :get_ledger_entry_with_http_info in store_listed
    assert :get_matrix in store_listed
    assert :get_matrix! in store_listed
    assert :get_matrix_with_http_info in store_listed
    assert :get_memo in store_listed
    assert :get_memo! in store_listed
    assert :get_memo_with_http_info in store_listed
    assert :get_native_amount in store_listed
    assert :get_native_amount! in store_listed
    assert :get_native_amount_with_http_info in store_listed
    assert :get_native_values in store_listed
    assert :get_native_values! in store_listed
    assert :get_native_values_with_http_info in store_listed
    assert :get_order_by_id in store_listed
    assert :get_order_by_id! in store_listed
    assert :get_order_by_id_with_http_info in store_listed
    assert :get_order_by_tracking_id in store_listed
    assert :get_order_by_tracking_id! in store_listed
    assert :get_order_by_tracking_id_with_http_info in store_listed
    assert :get_stock_item in store_listed
    assert :get_stock_item! in store_listed
    assert :get_stock_item_with_http_info in store_listed
    assert :get_swatch in store_listed
    assert :get_swatch! in store_listed
    assert :get_swatch_with_http_info in store_listed
    assert :get_swatch_groups in store_listed
    assert :get_swatch_groups! in store_listed
    assert :get_swatch_groups_with_http_info in store_listed
    assert :get_timestamp_groups in store_listed
    assert :get_timestamp_groups! in store_listed
    assert :get_timestamp_groups_with_http_info in store_listed
    assert :get_tree in store_listed
    assert :get_tree! in store_listed
    assert :get_tree_with_http_info in store_listed
    assert :get_workspace in store_listed
    assert :get_workspace! in store_listed
    assert :get_workspace_with_http_info in store_listed
    assert :head_memo in store_listed
    assert :head_memo! in store_listed
    assert :head_memo_with_http_info in store_listed
    assert :list_native_amounts in store_listed
    assert :list_native_amounts! in store_listed
    assert :list_native_amounts_with_http_info in store_listed
    assert :lookup_account in store_listed
    assert :lookup_account! in store_listed
    assert :lookup_account_with_http_info in store_listed
    assert :options_memo in store_listed
    assert :options_memo! in store_listed
    assert :options_memo_with_http_info in store_listed
    assert :patch_memo in store_listed
    assert :patch_memo! in store_listed
    assert :patch_memo_with_http_info in store_listed
    assert :place_order in store_listed
    assert :place_order! in store_listed
    assert :place_order_with_http_info in store_listed
    assert :plan_shelves in store_listed
    assert :plan_shelves! in store_listed
    assert :plan_shelves_with_http_info in store_listed
    assert :reserve_stock in store_listed
    assert :reserve_stock! in store_listed
    assert :reserve_stock_with_http_info in store_listed
    assert :search_store in store_listed
    assert :search_store! in store_listed
    assert :search_store_with_http_info in store_listed
    assert :submit_allowance in store_listed
    assert :submit_allowance! in store_listed
    assert :submit_allowance_with_http_info in store_listed
    assert :submit_ticket in store_listed
    assert :submit_ticket! in store_listed
    assert :submit_ticket_with_http_info in store_listed
    assert :submit_ticket_0 in store_listed
    assert :submit_ticket_0! in store_listed
    assert :submit_ticket_0_with_http_info in store_listed
    assert :tickets_settings in store_listed
    assert :tickets_settings! in store_listed
    assert :tickets_settings_with_http_info in store_listed
    assert :trace_memo in store_listed
    assert :trace_memo! in store_listed
    assert :trace_memo_with_http_info in store_listed
    assert :watch_notices_stream in store_listed
    assert :watch_notices_stream! in store_listed
    assert :watch_order_envelopes_stream in store_listed
    assert :watch_order_envelopes_stream! in store_listed
    assert :watch_orders_stream in store_listed
    assert :watch_orders_stream! in store_listed

    tasks_behaviours =
      PetstoreClient.Api.TasksApi.module_info(:attributes)
      |> Keyword.get_values(:behaviour)
      |> List.flatten()

    assert PetstoreClient.Api.TasksApiBehaviour in tasks_behaviours

    tasks_listed =
      PetstoreClient.Api.TasksApiBehaviour.behaviour_info(:callbacks) |> Enum.map(&elem(&1, 0))

    assert :get_current_task in tasks_listed
    assert :get_current_task! in tasks_listed
    assert :get_current_task_with_http_info in tasks_listed
  end

  @tag bhv: "mocking002"
  test "the group interface lists exactly the public operations of the group class" do
    listed =
      PetstoreClient.Api.AdoptionsApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))
      |> Enum.uniq()
      |> Enum.sort()

    declared =
      PetstoreClient.Api.AdoptionsApi.__info__(:functions)
      |> Enum.map(&elem(&1, 0))
      |> Enum.reject(&(&1 == :new or String.starts_with?(Atom.to_string(&1), "__")))
      |> Enum.uniq()
      |> Enum.sort()

    assert listed == declared

    listed =
      PetstoreClient.Api.DocumentsApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))
      |> Enum.uniq()
      |> Enum.sort()

    declared =
      PetstoreClient.Api.DocumentsApi.__info__(:functions)
      |> Enum.map(&elem(&1, 0))
      |> Enum.reject(&(&1 == :new or String.starts_with?(Atom.to_string(&1), "__")))
      |> Enum.uniq()
      |> Enum.sort()

    assert listed == declared

    listed =
      PetstoreClient.Api.HealthApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))
      |> Enum.uniq()
      |> Enum.sort()

    declared =
      PetstoreClient.Api.HealthApi.__info__(:functions)
      |> Enum.map(&elem(&1, 0))
      |> Enum.reject(&(&1 == :new or String.starts_with?(Atom.to_string(&1), "__")))
      |> Enum.uniq()
      |> Enum.sort()

    assert listed == declared

    listed =
      PetstoreClient.Api.NoticesApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))
      |> Enum.uniq()
      |> Enum.sort()

    declared =
      PetstoreClient.Api.NoticesApi.__info__(:functions)
      |> Enum.map(&elem(&1, 0))
      |> Enum.reject(&(&1 == :new or String.starts_with?(Atom.to_string(&1), "__")))
      |> Enum.uniq()
      |> Enum.sort()

    assert listed == declared

    listed =
      PetstoreClient.Api.PetApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))
      |> Enum.uniq()
      |> Enum.sort()

    declared =
      PetstoreClient.Api.PetApi.__info__(:functions)
      |> Enum.map(&elem(&1, 0))
      |> Enum.reject(&(&1 == :new or String.starts_with?(Atom.to_string(&1), "__")))
      |> Enum.uniq()
      |> Enum.sort()

    assert listed == declared

    listed =
      PetstoreClient.Api.ProblemsApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))
      |> Enum.uniq()
      |> Enum.sort()

    declared =
      PetstoreClient.Api.ProblemsApi.__info__(:functions)
      |> Enum.map(&elem(&1, 0))
      |> Enum.reject(&(&1 == :new or String.starts_with?(Atom.to_string(&1), "__")))
      |> Enum.uniq()
      |> Enum.sort()

    assert listed == declared

    listed =
      PetstoreClient.Api.StoreApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))
      |> Enum.uniq()
      |> Enum.sort()

    declared =
      PetstoreClient.Api.StoreApi.__info__(:functions)
      |> Enum.map(&elem(&1, 0))
      |> Enum.reject(&(&1 == :new or String.starts_with?(Atom.to_string(&1), "__")))
      |> Enum.uniq()
      |> Enum.sort()

    assert listed == declared

    listed =
      PetstoreClient.Api.TasksApiBehaviour.behaviour_info(:callbacks)
      |> Enum.map(&elem(&1, 0))
      |> Enum.uniq()
      |> Enum.sort()

    declared =
      PetstoreClient.Api.TasksApi.__info__(:functions)
      |> Enum.map(&elem(&1, 0))
      |> Enum.reject(&(&1 == :new or String.starts_with?(Atom.to_string(&1), "__")))
      |> Enum.uniq()
      |> Enum.sort()

    assert listed == declared
  end

  @tag bhv: "mocking007"
  test "the top level client interface exposes every group as its group interface plus close" do
    behaviours = Keyword.get_values(PetstoreClient.Client.module_info(:attributes), :behaviour)
    keys = Map.keys(struct(PetstoreClient.Client))

    assert PetstoreClient.ClientBehaviour in List.flatten(behaviours)

    assert :adoptions in keys
    assert :documents in keys
    assert :health in keys
    assert :notices in keys
    assert :pet in keys
    assert :problems in keys
    assert :store in keys
    assert :tasks in keys
    assert function_exported?(PetstoreClient.Client, :close, 1)
  end

  @tag bhv: "hooks023"
  test "the call hook reaches every API group of the client" do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("/api/v3", "test-token")
    hook = PetstoreClient.CallHook.chain([])

    client = PetstoreClient.Client.new(authenticator, nil, [], call_hook: hook)

    assert client.adoptions.config.call_hook == hook
    assert client.documents.config.call_hook == hook
    assert client.health.config.call_hook == hook
    assert client.notices.config.call_hook == hook
    assert client.pet.config.call_hook == hook
    assert client.problems.config.call_hook == hook
    assert client.store.config.call_hook == hook
    assert client.tasks.config.call_hook == hook

    assert_raise ArgumentError, fn ->
      PetstoreClient.Client.new(authenticator, nil, [], unknown: 1)
    end
  end

  describe "the hostile third global server" do
    @tag bhv: "servers021"
    test "a server URL with special characters in its defaults and enum values resolves them raw" do
      server = PetstoreClient.Servers.server_2()
      assert ServerConfiguration.url(server) == "https://o'neil.example.com/api"

      assert ServerConfiguration.url(server, %{"tenant" => "a&b"}) ==
               "https://a&b.example.com/api"
    end

    @tag bhv: "servers013"
    test "the third global server keeps its hostile text unchanged" do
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

  defmodule HookProbe do
    @behaviour PetstoreClient.CallHook

    @impl true
    def start(info, _headers) do
      send(self(), {:hook_info, info})
      nil
    end

    @impl true
    def finish(_state, _outcome), do: :ok
  end

  # A client whose transport answers each request from `script`, a list of `{status, headers, body}`
  # triples or `{:transport_error, reason}` entries (the last one repeats), and sends every request
  # it receives to the test process as `{:attempt, request}`.
  defp request_client(
         script,
         transport_options \\ [],
         call_hook \\ nil,
         default_query_params \\ nil
       ) do
    test_pid = self()
    {:ok, steps} = Agent.start_link(fn -> script end)

    adapter = fn request ->
      send(test_pid, {:attempt, request})

      step =
        Agent.get_and_update(steps, fn
          [only] -> {only, [only]}
          [first | rest] -> {first, rest}
        end)

      {request, request_answer(step)}
    end

    transport =
      PetstoreClient.TransportOptions.new([req_options: [adapter: adapter]] ++ transport_options)

    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("http://request.invalid", "token")

    PetstoreClient.Client.new(authenticator, transport, [],
      call_hook: call_hook,
      default_query_params: default_query_params
    )
  end

  defp request_answer({:transport_error, reason}), do: %Req.TransportError{reason: reason}

  defp request_answer({status, headers, body}),
    do: Req.Response.new(status: status, headers: headers, body: body)

  # A client whose transport is the given Req adapter, with no retries.
  defp adapter_client(adapter) do
    options = [req_options: [adapter: adapter], max_retries: 0]
    transport = PetstoreClient.TransportOptions.new(options)
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("http://request.invalid", "token")
    PetstoreClient.Client.new(authenticator, transport)
  end

  defp slow_request(client, options) do
    PetstoreClient.Client.request(client, :get, "/slow", nil, nil, nil, options)
  end

  defp attempts(acc \\ []) do
    receive do
      {:attempt, request} -> attempts(acc ++ [request])
    after
      0 -> acc
    end
  end

  @tag bhv: "options806"
  test "the request method sends the method, the path under the base URL and the headers it was given, and returns the status, the headers, the raw body and the decoded JSON of the response" do
    json = [{"content-type", "application/json"}, {"x-answer", "yes"}]
    client = request_client([{201, json, ~s({"id":7,"tags":["a"]})}])

    headers = %{"X-Custom" => "mine"}
    answer = PetstoreClient.Client.request(client, "Get", "/things/7", nil, headers)

    assert {:ok, %PetstoreClient.ApiResult{} = result} = answer
    assert [request] = attempts()
    assert request.method == :get
    assert to_string(request.url) == "http://request.invalid/things/7"
    assert Req.Request.get_header(request, "x-custom") == ["mine"]

    assert result.status_code == 201
    assert PetstoreClient.ResponseHeaders.get(result.headers, "x-answer") == "yes"
    assert result.raw_body == ~s({"id":7,"tags":["a"]})
    assert result.data == %{"id" => 7, "tags" => ["a"]}

    plain = request_client([{200, [{"content-type", "text/plain"}], "pong"}])
    answer = PetstoreClient.Client.request(plain, :get, "/ping")
    assert {:ok, %{data: nil, raw_body: "pong"}} = answer
  end

  @tag bhv: "options807"
  test "the request method sends a body as JSON with the content type application/json, repeats the key of a list query value, leaves out a null query value and sends no body for a null body" do
    client = request_client([{200, [], ""}])
    query = %{"tag" => ["a", "b"], "skip" => nil, "page" => 2, "on" => true}
    body = %{"name" => "x", "n" => [1, 2]}

    result = PetstoreClient.Client.request(client, :post, "/things", query, nil, body)

    assert {:ok, _result} = result
    assert [request] = attempts()
    assert request.url.query == "on=true&page=2&tag=a&tag=b"
    assert IO.iodata_to_binary(request.body) == ~s({"n":[1,2],"name":"x"})
    assert Req.Request.get_header(request, "content-type") == ["application/json"]

    result = PetstoreClient.Client.request(client, :post, "/things", nil, nil, nil)

    assert {:ok, _result} = result
    assert [bodiless] = attempts()
    assert bodiless.body == ""
    assert Req.Request.get_header(bodiless, "content-type") == []
  end

  @tag bhv: "options808"
  test "the request method applies the authenticator, the default headers and the retries of the client as a documented call does, and a header it is given wins over a default header" do
    unavailable = {503, [{"retry-after", "0"}], ""}
    defaults = %{"X-Default" => "d", "X-Both" => "default"}
    client = request_client([unavailable, {200, [], ""}], default_headers: defaults)

    result = PetstoreClient.Client.request(client, :get, "/things", nil, %{"X-Both" => "mine"})

    assert {:ok, %{status_code: 200}} = result
    assert [first, second] = attempts()

    for request <- [first, second] do
      assert Req.Request.get_header(request, "authorization") == ["Bearer token"]
      assert Req.Request.get_header(request, "x-default") == ["d"]
      assert Req.Request.get_header(request, "x-both") == ["mine"]
    end
  end

  @tag bhv: "options809"
  test "the request method raises the typed error of the status for a non-2xx answer, the same type a documented call raises" do
    json = [{"content-type", "application/json"}]
    missing = request_client([{404, json, ~s({"message":"nope"})}])
    result = PetstoreClient.Client.request(missing, :get, "/things/1")
    assert {:error, %PetstoreClient.Errors.NotFoundException{status_code: 404}} = result

    refused = request_client([{403, [], ""}])
    result = PetstoreClient.Client.request(refused, :delete, "/things/1")
    assert {:error, %PetstoreClient.Errors.ForbiddenException{status_code: 403}} = result
  end

  @tag bhv: "options810"
  test "the request method refuses an unknown HTTP method and a path that neither starts with a slash nor is an absolute URL before any request with the canonical message" do
    client = request_client([{200, [], ""}])

    assert_raise ArgumentError, "Unsupported HTTP method 'CONNECT'", fn ->
      PetstoreClient.Client.request(client, "CONNECT", "/things")
    end

    for path <- ["things", "ftp://example.com/things", ""] do
      assert_raise ArgumentError, "The path must start with '/' or be an absolute URL", fn ->
        PetstoreClient.Client.request(client, :get, path)
      end
    end

    assert attempts() == []
  end

  @tag bhv: "options972"
  test "the request method sends the default query parameters and lets its own query win" do
    client = request_client([{200, [], ""}], [], nil, %{"tenant" => "one", "version" => 2})
    sent = fn -> Enum.map(attempts(), &URI.to_string(&1.url)) end

    assert {:ok, _result} = PetstoreClient.Client.request(client, :get, "/x", %{"version" => 3})
    assert sent.() == ["http://request.invalid/x?version=3&tenant=one"]

    assert {:ok, _result} = PetstoreClient.Client.request(client, :get, "http://other.invalid/y")
    assert sent.() == ["http://other.invalid/y?tenant=one&version=2"]
  end

  @tag bhv: "options811"
  test "the request method reports the call to the call hook with the operation id request and the path as the URL template" do
    client = request_client([{200, [], ""}], [], PetstoreClient.ClientTest.HookProbe)

    result = PetstoreClient.Client.request(client, :post, "/things/7", %{"a" => "1"})

    assert {:ok, _result} = result
    assert_received {:hook_info, info}
    assert info.operation_id == "request"
    assert info.url_template == "/things/7"
    assert info.method == "POST"
    assert info.url == "http://request.invalid/things/7"
  end

  @tag bhv: "options812"
  test "the request method ends a call that was cancelled before or during the request with the cancellation error of the language, and a per-call timeout shorter than the answer raises the network timeout error" do
    cancelled = PetstoreClient.CancellationToken.new()
    :ok = PetstoreClient.CancellationToken.cancel(cancelled)
    client = request_client([{200, [], ""}])
    options = %PetstoreClient.RequestOptions{cancellation_token: cancelled}

    result = PetstoreClient.Client.request(client, :get, "/things", nil, nil, nil, options)

    assert {:error, %PetstoreClient.Errors.CancelledException{}} = result
    assert attempts() == []

    test_pid = self()

    waiting = fn request ->
      send(test_pid, {:waiting, self()})

      receive do
        :proceed -> {request, Req.Response.new(status: 200, body: "")}
      end
    end

    token = PetstoreClient.CancellationToken.new()
    pending = adapter_client(waiting)
    options = [cancellation_token: token]

    task = Task.async(fn -> slow_request(pending, options) end)

    assert_receive {:waiting, _pid}, 5_000
    :ok = PetstoreClient.CancellationToken.cancel(token)
    assert {:error, %PetstoreClient.Errors.CancelledException{}} = Task.await(task, 5_000)

    slow = fn request ->
      Process.sleep(5_000)
      {request, Req.Response.new(status: 200, body: "")}
    end

    options = %PetstoreClient.RequestOptions{timeout: 100}
    result = slow_request(adapter_client(slow), options)

    assert {:error, %PetstoreClient.Errors.NetworkTimeoutException{}} = result
  end

  @tag bhv: "options813"
  test "the request method sends an absolute URL as it is, and a path with a query keeps it and appends the query it was given with an ampersand" do
    client = request_client([{200, [], ""}])
    absolute = "https://other.example.com/v2/x?a=1"

    first = PetstoreClient.Client.request(client, :get, absolute, %{"b" => "2"})
    second = PetstoreClient.Client.request(client, :get, "/things?x=1", %{"y" => "2"})

    assert {:ok, _result} = first
    assert {:ok, _result} = second

    assert [absolute_request, relative_request] = attempts()
    assert to_string(absolute_request.url) == "https://other.example.com/v2/x?a=1&b=2"
    assert to_string(relative_request.url) == "http://request.invalid/things?x=1&y=2"
  end

  @tag bhv: "options950"
  test "the request method sends an absolute URL on another origin without the credential of the client and never trusts a URL that hides its host behind user information" do
    client = request_client([{200, [], ""}], max_retries: 0)

    {:ok, _result} =
      PetstoreClient.Client.request(client, :get, "https://other.example.com/elsewhere", nil, %{
        "X-Probe" => "1"
      })

    # A transport may refuse such a URL, so only what was sent is checked.
    _hidden = PetstoreClient.Client.request(client, :get, "http://user@request.invalid/hidden")

    assert [other | hidden] = attempts()
    assert Req.Request.get_header(other, "x-probe") == ["1"]
    assert Req.Request.get_header(other, "authorization") == []

    for request <- hidden,
        do: refute("Bearer token" in Req.Request.get_header(request, "authorization"))
  end

  @tag bhv: "options951"
  test "the request method sends the credential of the client to an absolute URL on the origin of the base URL and to the origins the call allows and to no other" do
    client = request_client([{200, [], ""}])
    other = "https://other.example.com/elsewhere"

    {:ok, _result} =
      PetstoreClient.Client.request(client, :get, "http://request.invalid/v1/things")

    for origin <- ["https://other.example.com", "https://files.example.com"] do
      options = %PetstoreClient.RequestOptions{credential_origins: [origin]}
      {:ok, _result} = PetstoreClient.Client.request(client, :get, other, nil, nil, nil, options)
    end

    sent = Enum.map(attempts(), &Req.Request.get_header(&1, "authorization"))
    assert sent == [["Bearer token"], ["Bearer token"], []]

    assert_raise ArgumentError, ~r/Invalid credential_origins/, fn ->
      PetstoreClient.Client.request(client, :get, other, nil, nil, nil,
        credential_origins: "https://other.example.com"
      )
    end
  end

  describe "Servers.all/0" do
    @tag bhv: "misc156"
    test "the list of all generated servers keeps the order in which they are declared" do
      assert PetstoreClient.Servers.all() == [
               PetstoreClient.Servers.server_0(),
               PetstoreClient.Servers.server_1(),
               PetstoreClient.Servers.server_2()
             ]

      assert File.read!("SKILLS.md") =~
               "returning a `ServerConfiguration`, plus a `PetstoreClient.Servers.all/0` list."
    end
  end
end
