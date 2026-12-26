defmodule PetstoreClient.CallHookTest do
  use ExUnit.Case, async: true

  # A hook that reports its start and finish, tagged with its name, and can be
  # told to return nothing or to fail in `finish`.
  defmodule NamedHook do
    @behaviour PetstoreClient.CallHook

    @impl true
    def start(_info, headers), do: {headers, nil}

    @impl true
    def start(_info, headers, opts) do
      send(opts.pid, {:started, opts.name})
      if opts[:report_headers], do: send(opts.pid, {:seen, headers})

      if opts[:start_raises], do: raise(opts.start_raises)
      if opts[:start_exits], do: exit(opts.start_exits)
      if opts[:start_throws], do: throw(opts.start_throws)

      if opts[:nothing] do
        nil
      else
        {Map.put(
           headers,
           "X-Order",
           Map.get(headers, "X-Order", "") <> Atom.to_string(opts.name)
         ), opts}
      end
    end

    @impl true
    def finish(opts, outcome) do
      send(opts.pid, {:finished, opts.name})
      if opts[:watch], do: send(opts.pid, {:outcome, outcome})

      if opts[:finish_raises], do: raise("finish failed")
    end
  end

  defp info do
    %PetstoreClient.CallInfo{
      operation_id: "op",
      method: "GET",
      url_template: "/things",
      url: "https://api.example.com/things",
      server_address: "api.example.com"
    }
  end

  defp hook(name, extra \\ %{}), do: {NamedHook, Map.merge(%{pid: self(), name: name}, extra)}

  defp events(acc \\ []) do
    receive do
      {kind, name} -> events(acc ++ [{kind, name}])
    after
      0 -> acc
    end
  end

  @tag bhv: "hooks020"
  test "chained hooks start in order finish their observers in reverse and skip a no op hook" do
    chained =
      PetstoreClient.CallHook.chain([hook(:a), hook(:skipped, %{nothing: true}), hook(:b)])

    {headers, observer} = PetstoreClient.CallHook.start_one(chained, info(), %{})

    assert headers == %{"X-Order" => "ab"}
    assert events() == [started: :a, started: :skipped, started: :b]

    :ok =
      PetstoreClient.CallHook.finish_one(chained, observer, %PetstoreClient.CallOutcome{
        status_code: 200,
        headers: %{},
        duration: %Duration{}
      })

    assert events() == [finished: :b, finished: :a]
  end

  @tag bhv: "hooks025"
  test "a later hook that refuses the call finishes the observers already started and the caller gets its error" do
    refusal = RuntimeError.exception("refused")

    chained =
      PetstoreClient.CallHook.chain([
        hook(:a),
        hook(:b, %{watch: true}),
        hook(:refusing, %{start_raises: refusal}),
        hook(:c)
      ])

    assert_raise RuntimeError, "refused", fn ->
      PetstoreClient.CallHook.start_one(chained, info(), %{})
    end

    assert_received {:outcome,
                     %PetstoreClient.CallOutcome{
                       status_code: 0,
                       headers: nil,
                       error: ^refusal,
                       duration: %Duration{second: 0}
                     }}

    assert events() == [started: :a, started: :b, started: :refusing, finished: :b, finished: :a]
  end

  @tag bhv: "langelixir098"
  test "a later hook that exits or throws from start is reported to the observers as a tagged tuple" do
    chained =
      PetstoreClient.CallHook.chain([
        hook(:a, %{watch: true}),
        hook(:exiting, %{start_exits: :shutdown})
      ])

    assert catch_exit(PetstoreClient.CallHook.start_one(chained, info(), %{})) == :shutdown

    assert_received {:outcome,
                     %PetstoreClient.CallOutcome{status_code: 0, error: {:exit, :shutdown}}}

    chained =
      PetstoreClient.CallHook.chain([
        hook(:a, %{watch: true}),
        hook(:throwing, %{start_throws: :boom})
      ])

    assert catch_throw(PetstoreClient.CallHook.start_one(chained, info(), %{})) == :boom

    assert_received {:outcome,
                     %PetstoreClient.CallOutcome{status_code: 0, error: {:throw, :boom}}}
  end

  @tag bhv: "hooks024"
  test "a hook sees the headers as edited by the hooks before it" do
    chained = PetstoreClient.CallHook.chain([hook(:a), hook(:b, %{report_headers: true})])

    PetstoreClient.CallHook.start_one(chained, info(), %{})

    assert_received {:seen, %{"X-Order" => "a"}}
  end

  @tag bhv: "langelixir042"
  test "every call hook observer is finished even when one of them fails" do
    chained =
      PetstoreClient.CallHook.chain([hook(:a), hook(:b, %{finish_raises: true}), hook(:c)])

    {_headers, observer} = PetstoreClient.CallHook.start_one(chained, info(), %{})
    events()

    assert :ok =
             PetstoreClient.CallHook.finish_one(chained, observer, %PetstoreClient.CallOutcome{
               duration: %Duration{}
             })

    assert events() == [finished: :c, finished: :b, finished: :a]
  end

  @tag bhv: "langelixir043"
  test "a chain of hooks that return nothing produces no observer state" do
    chained = PetstoreClient.CallHook.chain([hook(:a, %{nothing: true})])

    assert {%{}, nil} = PetstoreClient.CallHook.start_one(chained, info(), %{})
  end

  # A :logger handler that sends each report to the test that names itself in its config.
  def log(%{level: level, msg: {:report, report}}, %{config: %{pid: pid}}) do
    send(pid, {:logged, level, report})
  end

  def log(_event, _config), do: :ok

  # The reports this process writes while `fun` runs; the handler takes those of no other process.
  defp reports(fun) do
    id = :"recording_#{System.unique_integer([:positive])}"
    test = self()
    only_mine = {fn event, _extra -> if event.meta.pid == test, do: event, else: :stop end, nil}

    :ok =
      :logger.add_handler(id, __MODULE__, %{config: %{pid: test}, filters: [only_mine: only_mine]})

    fun.()
    :ok = :logger.remove_handler(id)
    collected([])
  end

  defp collected(reports) do
    receive do
      {:logged, level, report} -> collected(reports ++ [{level, report}])
    after
      0 -> reports
    end
  end

  # The reports of the logging hook around a failed call with a query string, a credential and a cookie.
  defp logged_call do
    reports(fn ->
      headers = %{
        "Authorization" => "Bearer hidden-value",
        "traceparent" => "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"
      }

      call = %{info() | url: "https://api.example.com/things?key=hidden-value", tags: ["things"]}
      {^headers, state} = PetstoreClient.LoggingCallHook.start(call, headers)

      PetstoreClient.LoggingCallHook.finish(state, %PetstoreClient.CallOutcome{
        status_code: 404,
        headers:
          PetstoreClient.ResponseHeaders.new(%{
            "Content-Type" => "application/json; charset=utf-8",
            "Content-Length" => "12",
            "X-Request-Id" => "req-1",
            "Set-Cookie" => "session=hidden-value"
          }),
        error: RuntimeError.exception("hidden-value"),
        duration: %Duration{microsecond: {250_000, 6}},
        request_body_size: 9
      })
    end)
  end

  @tag :capture_log
  @tag bhv: "logging001"
  test "the logging hook writes one debug record with the agreed fields" do
    assert [{:debug, report}] = logged_call()

    assert Enum.map_join(report, ",", fn {name, _value} -> name end) ==
             "message,operation.name,operation.tags,http.request.method,server.address,url.template,http.response.status_code,http.client.request.duration,http.request.attempts,http.request.body.size,http.response.body.size,http.response.content_type,error.type,http.response.request_id,trace_id"
  end

  @tag :capture_log
  @tag bhv: "logging002"
  test "no record of the logging hook holds a query string a header value or a credential" do
    refute inspect(logged_call()) =~ "hidden-value"
  end

  @tag :capture_log
  @tag bhv: "logging003"
  test "the logging hook writes one warning record for a retry" do
    [{level, report}] =
      reports(fn ->
        {_headers, state} = PetstoreClient.LoggingCallHook.start(info(), %{})

        PetstoreClient.LoggingCallHook.retry(state, %PetstoreClient.RetryInfo{
          attempt: 1,
          delay: %Duration{microsecond: {500_000, 6}},
          status_code: 429,
          error: nil
        })
      end)

    assert level == :warning

    assert [report[:"retry.reason"], report[:"retry.attempt"], report[:"retry.delay"]] ==
             ["rate_limit", 1, 0.5]
  end
end
