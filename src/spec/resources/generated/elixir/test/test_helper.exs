ExUnit.start(formatters: [ExUnit.CLIFormatter, JUnitFormatter])

Application.put_env(:junit_formatter, :report_dir, ".out/reports")
Application.put_env(:junit_formatter, :report_file, "junit.xml")

# .openapi-generator/DEV-DEPENDENCIES lists every dependency the generated
# tests import. It is generator-owned; mix.exs is not, because it carries the
# project's own metadata and every real client keep-lists it. Reading both here
# turns a drift between them into a message naming the file instead of an
# opaque build failure.
dev_dependencies =
  [File.cwd!(), ".openapi-generator", "DEV-DEPENDENCIES"]
  |> Path.join()
  |> File.read!()
  |> String.split("\n", trim: true)
  |> Enum.reject(&String.starts_with?(&1, "#"))
  |> Enum.map(fn line -> line |> String.split() |> hd() |> String.to_atom() end)

missing_dependencies =
  Enum.reject(dev_dependencies, fn app ->
    match?({:error, {:already_loaded, ^app}}, Application.load(app)) or
      Application.spec(app, :vsn) != nil
  end)

if missing_dependencies != [] do
  raise "#{Enum.map_join(missing_dependencies, ", ", &inspect/1)} " <>
          "required by the generated tests but not declared in mix.exs; every entry " <>
          "in .openapi-generator/DEV-DEPENDENCIES must be declared there"
end

# An in-process HTTP/1.1 server on a raw socket, so a test can stall a body,
# cut it short or reset the connection, which neither the shared mock server
# nor a plain HTTP server can do. `script` runs once per connection with the
# server, the socket, the number of the connection (1 for the first) and the
# request head.
defmodule PetstoreClient.RawServer do
  @moduledoc false

  defstruct [:port, :state, :owner]

  def start(script) do
    owner = self()
    {:ok, state} = Agent.start_link(fn -> %{hits: 0, heads: [], handlers: []} end)

    pid =
      spawn_link(fn ->
        {:ok, listen} =
          :gen_tcp.listen(0, [:binary, packet: :raw, active: false, reuseaddr: true, backlog: 50])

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
        handler =
          spawn(fn ->
            receive do
              {:socket, socket} -> handle(socket, script, server)
            end
          end)

        :ok = :gen_tcp.controlling_process(socket, handler)
        send(handler, {:socket, socket})

        Agent.update(server.state, fn state -> %{state | handlers: [handler | state.handlers]} end)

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

  # The head ends at the first blank line; what was read past it belongs to the body and is kept
  # in the process of the script for `read_body/2`.
  defp read_head(socket, acc) do
    case String.split(acc, "\r\n\r\n", parts: 2) do
      [head, rest] ->
        Process.put(:raw_rest, rest)
        head <> "\r\n\r\n"

      [_incomplete] ->
        case :gen_tcp.recv(socket, 0, 5_000) do
          {:ok, data} -> read_head(socket, acc <> data)
          {:error, _reason} -> acc
        end
    end
  end

  # Reads the request body that follows the head, whether it has a Content-Length or is chunked.
  def read_body(socket, head) do
    rest = Process.get(:raw_rest, "")
    lowered = String.downcase(head)

    case Regex.run(~r/content-length: (\d+)/, lowered) do
      [_, length] ->
        read_exact(socket, rest, String.to_integer(length))

      nil ->
        if lowered =~ "transfer-encoding: chunked", do: read_chunked(socket, rest, ""), else: ""
    end
  end

  defp read_exact(_socket, buffer, length) when byte_size(buffer) >= length,
    do: binary_part(buffer, 0, length)

  defp read_exact(socket, buffer, length) do
    case :gen_tcp.recv(socket, 0, 5_000) do
      {:ok, data} -> read_exact(socket, buffer <> data, length)
      {:error, _reason} -> buffer
    end
  end

  defp read_chunked(socket, buffer, decoded) do
    case String.split(buffer, "\r\n", parts: 2) do
      [size_line, after_size] ->
        size = size_line |> String.split(";") |> hd() |> String.to_integer(16)

        if size == 0 do
          decoded
        else
          need = size + 2

          if byte_size(after_size) >= need do
            read_chunked(
              socket,
              binary_part(after_size, need, byte_size(after_size) - need),
              decoded <> binary_part(after_size, 0, size)
            )
          else
            more(socket, buffer, decoded)
          end
        end

      [_incomplete] ->
        more(socket, buffer, decoded)
    end
  end

  defp more(socket, buffer, decoded) do
    case :gen_tcp.recv(socket, 0, 5_000) do
      {:ok, data} -> read_chunked(socket, buffer <> data, decoded)
      {:error, _reason} -> decoded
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
      :gen_tcp.send(socket, "HTTP/1.1 #{status} Test\r\n" <> lines <> "Connection: close\r\n\r\n")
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

System.put_env("TESTCONTAINERS_RYUK_DISABLED", "true")
Process.flag(:trap_exit, true)
{:ok, _} = Testcontainers.start_link()

host_app_path = System.get_env("HOST_APP_PATH", File.cwd!())
spec_path = Path.join([host_app_path, "test", "fixtures", "openapi.yaml"])
chasm_cert_path = Path.join([host_app_path, "test", "fixtures", "certs", "server.pem"])
chasm_key_path = Path.join([host_app_path, "test", "fixtures", "certs", "server-key.pem"])
squid_conf_path = Path.join([host_app_path, "test", "fixtures", "proxy", "squid.conf"])

System.put_env("CA_CERT_PATH", Path.join([File.cwd!(), "test", "fixtures", "certs", "ca.pem"]))

# CHASM_HTTP_URL and PROXY_URL point at instances that are already running,
# with the other variables the tests read already set beside them; nothing is
# started.
unless System.get_env("CHASM_HTTP_URL") && System.get_env("PROXY_URL") do
  # Create shared network for Squid → Chasm communication
  network_name = "proxy-network-elixir"
  {:ok, _} = Testcontainers.create_network(network_name)

  # Start Chasm mock server
  chasm_config =
    Testcontainers.Container.new("mridang/chasm:1.3.0")
    |> Testcontainers.Container.with_exposed_port(4010)
    |> Testcontainers.Container.with_exposed_port(8443)
    |> Testcontainers.Container.with_bind_mount(spec_path, "/tmp/openapi.yaml")
    |> Testcontainers.Container.with_bind_mount(chasm_cert_path, "/certs/cert.pem", "ro")
    |> Testcontainers.Container.with_bind_mount(chasm_key_path, "/certs/key.pem", "ro")
    |> Testcontainers.Container.with_cmd([
      "mock",
      "/tmp/openapi.yaml",
      "--host",
      "0.0.0.0",
      "--tls-cert",
      "/certs/cert.pem",
      "--tls-key",
      "/certs/key.pem",
      "--tls-port",
      "8443"
    ])
    |> Testcontainers.Container.with_waiting_strategy(
      Testcontainers.LogWaitStrategy.new(~r/Listening on/, 120_000)
    )

  {:ok, chasm} = Testcontainers.start_container(chasm_config)

  # Connect Chasm to the shared proxy network with an alias so other containers
  # can reach it by hostname via Docker's embedded DNS.
  {docker_api_conn, _, _} = Testcontainers.Connection.get_connection()

  {:ok, _} =
    DockerEngineAPI.Api.Network.network_connect(
      docker_api_conn,
      network_name,
      %DockerEngineAPI.Model.NetworkConnectRequest{
        Container: chasm.container_id,
        EndpointConfig: %DockerEngineAPI.Model.EndpointSettings{
          Aliases: ["chasm"]
        }
      }
    )

  chasm_host = System.get_env("TESTCONTAINERS_HOST_OVERRIDE") || Testcontainers.get_host()
  chasm_port = Testcontainers.Container.mapped_port(chasm, 4010)
  chasm_https_port = Testcontainers.Container.mapped_port(chasm, 8443)
  chasm_url = "http://#{chasm_host}:#{chasm_port}"
  System.put_env("API_BASE_URL", chasm_url)
  System.put_env("CHASM_HTTP_URL", "http://#{chasm_host}:#{chasm_port}")
  System.put_env("CHASM_HTTPS_URL", "https://#{chasm_host}:#{chasm_https_port}")
  System.put_env("CHASM_INTERNAL_HTTP_URL", "http://chasm:4010")
  System.put_env("CHASM_INTERNAL_HTTPS_URL", "https://chasm:8443")

  # Start Squid proxy on the same network as Chasm
  squid_config =
    Testcontainers.Container.new("ubuntu/squid:6.10-24.10_beta")
    |> Testcontainers.Container.with_exposed_port(3128)
    |> Testcontainers.Container.with_exposed_port(3129)
    |> Testcontainers.Container.with_bind_mount(squid_conf_path, "/etc/squid/squid.conf")
    # ubuntu/squid declares VOLUME /var/log/squid and /var/spool/squid, so every
    # proxy container would otherwise leave two anonymous volumes behind. The
    # other SDKs mount both as tmpfs; `testcontainers` for Elixir has no tmpfs
    # mount (its Docker request hard-codes `Type: "volume"`), so both paths get a
    # named volume instead: two volumes exist in total and are reused by every
    # run, rather than two more being created and stranded each time.
    |> Testcontainers.Container.with_bind_volume(
      "openapi-generator-squid-log",
      "/var/log/squid"
    )
    |> Testcontainers.Container.with_bind_volume(
      "openapi-generator-squid-spool",
      "/var/spool/squid"
    )
    |> Testcontainers.Container.with_network(network_name)

  {:ok, squid} = Testcontainers.start_container(squid_config)

  squid_host = System.get_env("TESTCONTAINERS_HOST_OVERRIDE") || Testcontainers.get_host()
  squid_port = Testcontainers.Container.mapped_port(squid, 3128)
  System.put_env("PROXY_URL", "http://#{squid_host}:#{squid_port}")
  # 3129 is the same proxy but answers 407 unless the request carries
  # Proxy-Authorization credentials.
  squid_auth_port = Testcontainers.Container.mapped_port(squid, 3129)
  System.put_env("PROXY_AUTH_URL", "http://#{squid_host}:#{squid_auth_port}")

  # The ports are open before Squid serves, so readiness is an answer from the proxy itself: 400
  # for a request that names no target.
  deadline = System.monotonic_time(:millisecond) + 60_000

  for port <- [squid_port, squid_auth_port] do
    url = "http://#{squid_host}:#{port}/"

    fn -> Req.get(url, retry: false) end
    |> Stream.repeatedly()
    |> Enum.find(fn
      {:ok, %{status: 400}} ->
        true

      answer ->
        if System.monotonic_time(:millisecond) > deadline do
          raise "Squid did not answer #{url} with status 400 within 60 seconds: #{inspect(answer)}"
        end

        Process.sleep(200)
        false
    end)
  end

  # Ryuk (the testcontainers reaper) is disabled above, so nothing tears the
  # chasm/squid containers or the shared network down when the suite ends.
  # Without this they leak as running containers that keep holding their host
  # ports, so the next `mix test` run hangs waiting to bind. Stop them
  # explicitly after the suite finishes (runs on pass or failure).
  ExUnit.after_suite(fn _results ->
    Testcontainers.stop_container(squid.container_id)
    Testcontainers.stop_container(chasm.container_id)

    DockerEngineAPI.Api.Network.network_delete(docker_api_conn, network_name)

    :ok
  end)
end
