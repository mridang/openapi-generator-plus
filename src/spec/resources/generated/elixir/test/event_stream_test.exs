defmodule PetstoreClient.EventStreamTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.ByteStream
  alias PetstoreClient.Errors.ApiException
  alias PetstoreClient.Errors.SerializationException
  alias PetstoreClient.Errors.StreamException
  alias PetstoreClient.EventStream
  alias PetstoreClient.JsonLinesStream
  alias PetstoreClient.ServerSentEvent
  alias PetstoreClient.SseStream

  # The line splitter, the server-sent events parser and the two stream types over canned bytes.

  defp bytes(text, type \\ "text/event-stream", status \\ 200) do
    ByteStream.new(status, %{"content-type" => type}, [text])
  end

  defp parse(text) do
    {_parser, events} = EventStream.parse(EventStream.new_parser(1024), text)
    events
  end

  defp lines(text) do
    text |> bytes() |> JsonLinesStream.from_source(& &1, 1024) |> Enum.to_list()
  end

  defp records(text) do
    text |> bytes() |> JsonLinesStream.from_source(& &1, 1024, true) |> Enum.to_list()
  end

  defp parts(text, type \\ "multipart/mixed; boundary=XYZ") do
    text |> bytes(type) |> JsonLinesStream.from_source(& &1, 1024) |> Enum.to_list()
  end

  # An opener whose n-th connection (from 1) is the n-th entry of the script: a text, a
  # `ByteStream`, or an exception that the request fails with. It records the last event id of
  # each request in `ids/1`.
  defp script(connections) do
    {:ok, agent} = Agent.start_link(fn -> [] end)

    opener = fn request_opts ->
      headers = Keyword.get(request_opts, :headers, %{})

      number =
        Agent.get_and_update(agent, fn ids ->
          {length(ids) + 1, ids ++ [Map.get(headers, "Last-Event-ID", "")]}
        end)

      connections |> Enum.at(min(number, length(connections)) - 1) |> answer()
    end

    {opener, agent}
  end

  defp ids(agent), do: Agent.get(agent, & &1)

  defp answer(%ByteStream{} = stream), do: {:ok, %{data: stream}}
  defp answer(text) when is_binary(text), do: {:ok, %{data: bytes(text)}}
  defp answer(%{__exception__: true} = exception), do: {:error, exception}

  defp no_content, do: ByteStream.new(204, %{}, [])

  defp sse(connections, opts \\ [reconnect_delay: 1], settings \\ []) do
    {opener, agent} = script(connections)
    {:ok, stream} = SseStream.open(opener, opts, settings)
    {stream, agent}
  end

  defp data_of(stream), do: Enum.map(stream, & &1.data)

  @tag bhv: "streaming002"
  test "a JSON Lines stream yields one decoded item per line and skips blank lines" do
    assert lines("a\n\n  \nb\nc\n") == ["a", "b", "c"]
  end

  @tag bhv: "streaming003"
  test "a JSON Lines stream accepts CRLF line ends and a last line without a newline" do
    assert lines("a\r\nb\r\nc") == ["a", "b", "c"]
  end

  @tag bhv: "streaming004"
  test "a JSON Lines line that does not decode raises a serialization error naming its line" do
    decoder = fn line ->
      case Integer.parse(line) do
        {number, ""} -> number
        _ -> raise SerializationException, message: "not a number"
      end
    end

    stream = "1\n2\nnope\n4\n" |> bytes() |> JsonLinesStream.from_source(decoder, 1024)
    parent = self()

    error =
      assert_raise SerializationException, fn ->
        Enum.each(stream, fn item -> send(parent, {:item, item}) end)
      end

    assert error.message =~ "Line 3 of the JSON Lines response does not decode: "
    assert_received {:item, 1}
    assert_received {:item, 2}
    refute_received {:item, 4}
  end

  @tag bhv: "streaming034"
  test "a JSON sequence stream yields one decoded item per record" do
    assert records(~s(\x1e{"a":1}\n\x1e{"b":2}\n)) == [~s({"a":1}), ~s({"b":2})]
  end

  @tag bhv: "streaming035"
  test "a JSON sequence record may span several lines" do
    assert records(~s(\x1e{"a":\n1}\n\x1e[2,\n3]\n)) == [~s({"a":\n1}), "[2,\n3]"]
  end

  @tag bhv: "streaming036"
  test "an empty JSON sequence record is skipped" do
    assert records(~s(\x1e\n\x1e{"a":1}\n\x1e  \n)) == [~s({"a":1})]
  end

  @tag bhv: "streaming037"
  test "a JSON sequence record that does not decode names its record number and ends the stream" do
    decoder = fn record ->
      case Integer.parse(record) do
        {number, ""} -> number
        _ -> raise SerializationException, message: "not a number"
      end
    end

    stream =
      "\x1e1\n\x1e2\n\x1enope\n\x1e4\n"
      |> bytes()
      |> JsonLinesStream.from_source(decoder, 1024, true)

    parent = self()

    error =
      assert_raise SerializationException, fn ->
        Enum.each(stream, fn item -> send(parent, {:item, item}) end)
      end

    assert error.message =~ "Record 3 of the JSON sequence response does not decode: "
    assert_received {:item, 1}
    assert_received {:item, 2}
    refute_received {:item, 4}
  end

  @tag bhv: "streaming038"
  test "a JSON sequence body with no record separator is a serialization error naming record 1" do
    error = assert_raise SerializationException, fn -> records(~s({"a":1}\n)) end
    assert error.message =~ "Record 1"
  end

  @tag bhv: "streaming039"
  test "a multipart/mixed stream yields one decoded item per part and ignores the preamble and the epilogue" do
    body =
      "preamble\r\n--XYZ\r\nContent-Type: application/json\r\n\r\na\r\n--XYZ\r\n\r\nb\r\n--XYZ--\r\nepilogue\r\n"

    assert parts(body) == ["a", "b"]
  end

  @tag bhv: "streaming040"
  test "a multipart part may span several lines" do
    assert parts(~s(--XYZ\n\n{"a":\n1}\n--XYZ--\n)) == [~s({"a":\n1})]
  end

  @tag bhv: "streaming041"
  test "an empty multipart part is skipped" do
    assert parts("--XYZ\n\n\n--XYZ\n\na\n--XYZ\n\n  \n--XYZ--\n") == ["a"]
  end

  @tag bhv: "streaming042"
  test "a multipart part that does not decode names its part number and ends the stream" do
    decoder = fn part ->
      case Integer.parse(part) do
        {number, ""} -> number
        _ -> raise SerializationException, message: "not a number"
      end
    end

    body = "--XYZ\n\n1\n--XYZ\n\n2\n--XYZ\n\nnope\n--XYZ\n\n4\n--XYZ--\n"

    stream =
      body |> bytes("multipart/mixed; boundary=XYZ") |> JsonLinesStream.from_source(decoder, 1024)

    parent = self()

    error =
      assert_raise SerializationException, fn ->
        Enum.each(stream, fn item -> send(parent, {:item, item}) end)
      end

    assert error.message =~ "Part 3"
    assert_received {:item, 1}
    assert_received {:item, 2}
    refute_received {:item, 4}
  end

  @tag bhv: "streaming043"
  test "a multipart body whose last part has no closing delimiter is still decoded" do
    assert parts("--XYZ\n\na\n--XYZ\n\nb\n") == ["a", "b"]
  end

  @tag bhv: "streaming044"
  test "a multipart/mixed response with no boundary is a serialization error" do
    error =
      assert_raise SerializationException, fn ->
        parts("--XYZ\n\na\n--XYZ--\n", "multipart/mixed")
      end

    assert error.message =~ "no boundary"
  end

  @tag bhv: "streaming045"
  test "a JSON stream is read in the framing of its response content type" do
    lines =
      "1\n2\n" |> bytes("application/jsonl") |> JsonLinesStream.from_source(& &1, 1024, true)

    assert Enum.to_list(lines) == ["1", "2"]
    assert parts("\x1e1\n\x1e2\n", "application/json-seq; charset=utf-8") == ["1", "2"]
  end

  @tag bhv: "streaming801"
  test "a null item of a JSON Lines or JSON sequence stream raises the serialization error naming its line or record" do
    decoder = fn line ->
      PetstoreClient.ObjectSerializer.deserialize(line, "%{String.t() => integer()}")
    end

    parent = self()
    line_stream = ~s({"a":1}\nnull\n) |> bytes() |> JsonLinesStream.from_source(decoder, 1024)

    error =
      assert_raise SerializationException, fn ->
        Enum.each(line_stream, fn item -> send(parent, {:line, item}) end)
      end

    assert_received {:line, %{"a" => 1}}
    refute_received {:line, _}
    assert error.message == "Line 2 of the JSON Lines response does not decode: the item is null"

    record_stream =
      "\x1e{\"a\":1}\n\x1enull\n" |> bytes() |> JsonLinesStream.from_source(decoder, 1024, true)

    error =
      assert_raise SerializationException, fn ->
        Enum.each(record_stream, fn item -> send(parent, {:record, item}) end)
      end

    assert_received {:record, %{"a" => 1}}
    refute_received {:record, _}

    assert error.message ==
             "Record 2 of the JSON sequence response does not decode: the item is null"
  end

  @tag bhv: "langelixir097"
  test "the debug text of a JSON Lines stream names its lines read and its status code" do
    stream = "1\n2\n" |> bytes() |> JsonLinesStream.from_source(& &1, 1024)
    assert Enum.count(stream, fn _item -> true end) == 2
    assert inspect(stream) =~ "JsonLinesStream<status_code: 200, lines_read: 2>"
  end

  @tag bhv: "streaming005"
  test "a line or event longer than the limit raises a serialization error and ends the stream" do
    lines =
      ("ok\n" <> String.duplicate("x", 50) <> "\nlater\n")
      |> bytes()
      |> JsonLinesStream.from_source(& &1, 10)

    parent = self()

    too_long =
      assert_raise SerializationException, fn ->
        Enum.each(lines, fn item -> send(parent, {:line, item}) end)
      end

    assert Exception.message(too_long) =~
             "Line 2 of the JSON Lines response is too long: A line is longer than 10 bytes"

    assert_received {:line, "ok"}
    refute_received {:line, "later"}

    {events, _agent} =
      sse(["data: " <> String.duplicate("y", 50) <> "\n\n"],
        reconnect_delay: 1,
        max_event_bytes: 10
      )

    too_long = assert_raise SerializationException, fn -> Enum.to_list(events) end

    assert Exception.message(too_long) =~
             "An event of the stream is too long: A line is longer than 10 bytes"
  end

  @tag bhv: "sse001"
  test "an SSE stream yields the id event data and retry of each event with message as default" do
    assert [first, second] = parse("id: 7\nevent: tick\nretry: 250\ndata: one\n\ndata: two\n\n")
    assert first == %{id: "7", event: "tick", data: "one", retry: 250}
    assert second.event == "message"
    assert second.data == "two"
    assert second.id == "7", "the id persists until another arrives"

    {stream, _agent} = sse(["id: 7\nevent: tick\nretry: 250\ndata: one\n\n"])

    assert [%ServerSentEvent{id: "7", event: "tick", data: "one", retry: 250, raw: "one"}] =
             Enum.take(stream, 1)

    # An event prints its name and id, never its data.
    shown = inspect(%ServerSentEvent{id: "7", event: "tick", data: "secret", raw: "secret"})
    assert shown == ~s(#PetstoreClient.ServerSentEvent<event: "tick", id: "7">)
  end

  @tag bhv: "langelixir099"
  test "the text form of an event shows its name and id and never its data" do
    event = %ServerSentEvent{
      id: "7",
      event: "tick",
      data: "secret-payload",
      raw: "secret-payload"
    }

    text = inspect(event)

    assert text == "#PetstoreClient.ServerSentEvent<event: \"tick\", id: \"7\">"
    refute text =~ "secret-payload"
  end

  @tag bhv: "sse002"
  test "an SSE stream joins consecutive data lines with a newline and skips comment lines" do
    assert [%{data: "one\ntwo"}] = parse(": a comment\ndata: one\n: another\ndata: two\n\n")
  end

  @tag bhv: "sse003"
  test "an SSE stream drops a leading byte order mark and accepts CR LF and CRLF line ends" do
    for end_of_line <- ["\n", "\r", "\r\n"] do
      text = "﻿data: a" <> end_of_line <> "data:  b" <> end_of_line <> end_of_line
      assert [%{data: "a\n b"}] = parse(text), inspect(end_of_line)
    end

    assert [%{data: "x"}] = parse("data:x\n\n"), "no space to remove"

    {parser, events} = EventStream.parse(EventStream.new_parser(1024), "data: a\r")
    {_parser, more} = EventStream.parse(parser, "\ndata: b\r\n\r\n")

    assert events ++ more == [%{id: nil, event: "message", data: "a\nb", retry: nil}],
           "a CRLF split across two chunks is one line end"
  end

  @tag bhv: "sse004"
  test "an SSE event with an empty data buffer is not delivered but its id is kept" do
    {parser, events} = EventStream.parse(EventStream.new_parser(1024), "id: 9\n\n")

    assert events == []
    assert EventStream.last_event_id(parser) == "9"
  end

  @tag bhv: "sse005"
  test "an SSE data payload that does not decode raises a serialization error and ends the stream" do
    decoder = fn data ->
      case Integer.parse(data) do
        {number, ""} -> number
        _ -> raise SerializationException, message: "not a number"
      end
    end

    {stream, _agent} =
      sse(["data: 1\n\ndata: oops\n\ndata: 3\n\n"], [reconnect_delay: 1], decoder: decoder)

    parent = self()

    assert_raise SerializationException, fn ->
      Enum.each(stream, fn event -> send(parent, {:data, event.data}) end)
    end

    assert_received {:data, 1}
    refute_received {:data, 3}
  end

  @tag bhv: "sse008"
  test "an SSE reconnect waits the server retry value else a delay that doubles up to a cap" do
    assert EventStream.reconnect_wait(3, 1000, 250, nil, 0.0) == 250
    assert EventStream.reconnect_wait(1, 1000, nil, nil, 0.0) == 1000
    assert EventStream.reconnect_wait(2, 1000, nil, nil, 0.0) == 2000
    assert EventStream.reconnect_wait(3, 1000, nil, nil, 0.0) == 4000
    assert EventStream.reconnect_wait(10, 1000, nil, nil, 0.0) == 30_000
    assert EventStream.reconnect_wait(1, 1000, nil, nil, 1.0) == 750, "jitter takes up to 25%"
    assert EventStream.reconnect_wait(1, 1000, nil, 5000, 0.0) == 5000, "Retry-After replaces it"
  end

  @tag bhv: "sse009"
  test "an SSE GET stream stops after five consecutive failed reconnects by default and raises the last failure" do
    {stream, agent} = sse([""])

    assert_raise StreamException, fn -> Enum.to_list(stream) end
    assert length(ids(agent)) == 6, "one request and five reconnects"
  end

  @tag bhv: "sse010"
  test "an SSE reconnect counter resets after an event is received" do
    {stream, _agent} =
      sse(["data: a\n\n", "data: b\n\n", "data: c\n\n", ""],
        reconnect_delay: 1,
        max_reconnects: 1
      )

    parent = self()

    assert_raise StreamException, fn ->
      Enum.each(stream, fn event -> send(parent, {:data, event.data}) end)
    end

    assert_received {:data, "a"}
    assert_received {:data, "b"}
    assert_received {:data, "c"}
  end

  @tag bhv: "sse011"
  test "an SSE stream does not reconnect after a 204, a 4xx status or a response that is not text/event-stream" do
    {none, agent} = sse([no_content()])
    assert data_of(none) == []
    assert length(ids(agent)) == 1

    missing = ApiException.exception(message: "missing", status_code: 404, response_body: "{}")
    {refused, _agent} = sse(["data: a\n\n", missing])
    assert %{status_code: 404} = assert_raise(ApiException, fn -> Enum.to_list(refused) end)

    html = ByteStream.new(200, %{"content-type" => "text/html"}, [])
    html = %{html | request_path: "/items/events"}
    {wrong, agent} = sse(["data: a\n\n", html])

    assert_raise SerializationException,
                 "Unexpected response Content-Type 'text/html' for /items/events: expected text/event-stream",
                 fn -> Enum.to_list(wrong) end

    assert length(ids(agent)) == 2, "asked once more, then refused the answer"
  end

  @tag bhv: "sse012"
  test "an SSE stream sends the initial last event id of the call on its first request" do
    {stream, agent} = sse(["data: a\n\n", no_content()], reconnect_delay: 1, last_event_id: "42")

    assert data_of(stream) == ["a"]
    assert hd(ids(agent)) == "42"
  end

  @tag bhv: "langelixir118"
  test "an SSE stream exposes the last event id, the events delivered and whether it is closed" do
    {stream, _agent} = sse(["id: 7\ndata: a\n\nid: 8\ndata: b\n\n", no_content()])
    parent = self()

    Enum.each(stream, fn event ->
      send(
        parent,
        {:state, event.data, SseStream.last_event_id(stream), SseStream.events_delivered(stream),
         SseStream.closed?(stream)}
      )
    end)

    assert_received {:state, "a", "8", 1, false}
    assert_received {:state, "b", "8", 2, false}
    assert SseStream.events_delivered(stream) == 2
    assert SseStream.closed?(stream)
  end

  @tag bhv: "langelixir119"
  test "a JSON Lines stream exposes the lines read and whether it is closed" do
    stream = "1\n2\n" |> bytes() |> JsonLinesStream.from_source(& &1, 1024)

    refute JsonLinesStream.closed?(stream)
    assert Enum.to_list(stream) == ["1", "2"]
    assert JsonLinesStream.lines_read(stream) == 2
    assert JsonLinesStream.closed?(stream)
  end

  @tag bhv: "sse030"
  test "a max reconnects below minus one is refused before any request is sent" do
    for value <- [-2, -5, 1.5] do
      {opener, agent} = script(["data: a\n\n"])

      refusal =
        assert_raise ArgumentError, fn -> SseStream.open(opener, [max_reconnects: value], []) end

      assert refusal.message ==
               "Invalid maxReconnects: must be -1 or more (got #{inspect(value)})"

      assert ids(agent) == []

      refusal =
        assert_raise ArgumentError, fn ->
          JsonLinesStream.open(opener, [max_reconnects: value], [])
        end

      assert refusal.message ==
               "Invalid maxReconnects: must be -1 or more (got #{inspect(value)})"

      assert ids(agent) == []
    end
  end

  @tag bhv: "sse031"
  test "a negative reconnect delay is refused before any request is sent" do
    for value <- [-1, 1.5] do
      {opener, agent} = script(["data: a\n\n"])

      refusal =
        assert_raise ArgumentError, fn -> SseStream.open(opener, [reconnect_delay: value], []) end

      assert refusal.message ==
               "Invalid reconnectDelay: must not be negative (got #{inspect(value)})"

      assert ids(agent) == []

      refusal =
        assert_raise ArgumentError, fn ->
          JsonLinesStream.open(opener, [reconnect_delay: value], [])
        end

      assert refusal.message ==
               "Invalid reconnectDelay: must not be negative (got #{inspect(value)})"

      assert ids(agent) == []
    end
  end

  @tag bhv: "sse032"
  test "a max event bytes of zero or below is refused before any request is sent" do
    for value <- [0, -1, 1.5] do
      {opener, agent} = script(["data: a\n\n"])

      refusal =
        assert_raise ArgumentError, fn -> SseStream.open(opener, [max_event_bytes: value], []) end

      assert refusal.message == "Invalid maxEventBytes: must be positive (got #{inspect(value)})"
      assert ids(agent) == []

      refusal =
        assert_raise ArgumentError, fn ->
          JsonLinesStream.open(opener, [max_event_bytes: value], [])
        end

      assert refusal.message == "Invalid maxEventBytes: must be positive (got #{inspect(value)})"
      assert ids(agent) == []
    end
  end

  defmodule WaitCountingClock do
    @moduledoc false
    # A clock that never waits: it adds up, in the calling process, the waits it is asked for.
    @behaviour PetstoreClient.Clock

    def waited, do: Process.get(__MODULE__, 0)

    @impl true
    def now, do: ~U[2024-01-01 00:00:00Z]

    @impl true
    def monotonic_ms, do: waited()

    @impl true
    def sleep(milliseconds) do
      Process.put(__MODULE__, waited() + milliseconds)
      :ok
    end
  end

  @tag bhv: "sse033"
  test "an event stream reconnect reads the retry after header by the same grammar" do
    client = %{
      transport_options:
        PetstoreClient.TransportOptions.new(clock: WaitCountingClock, jitter: false)
    }

    for {value, millis} <- [{"1.5", 1501}, {"Sunday, 06-Nov-94 08:49:47 GMT", 1}, {"1e1", 3}] do
      Process.delete(WaitCountingClock)

      busy =
        ApiException.exception(
          message: "busy",
          status_code: 503,
          response_headers: %{"retry-after" => value},
          response_body: "{}"
        )

      {stream, _agent} =
        sse(["data: a\n\n", busy, no_content()], [reconnect_delay: 1], api_client: client)

      assert data_of(stream) == ["a"]
      assert {value, WaitCountingClock.waited()} == {value, millis}
    end
  end

  @tag bhv: "sse014"
  test "an SSE retry field that is not digits and an id containing NUL are ignored" do
    {parser, [event]} =
      EventStream.parse(EventStream.new_parser(1024), "retry: 12x\nid: a\0b\ndata: x\n\n")

    assert event.data == "x"
    assert event.id == nil
    assert EventStream.retry(parser) == nil
  end

  @tag bhv: "sse016"
  test "an SSE request with a body is reconnected only when reconnect is on never a single use body" do
    {off, agent} = sse(["data: a\n\n", "data: b\n\n"], [reconnect_delay: 1], has_body: true)
    assert data_of(off) == ["a"]
    assert length(ids(agent)) == 1

    {on, _agent} =
      sse(["data: a\n\n", "data: b\n\n", no_content()], [reconnect_delay: 1, max_reconnects: 2],
        has_body: true
      )

    assert data_of(on) == ["a", "b"]

    {single_use, once_agent} =
      sse(["data: a\n\n", "data: b\n\n", no_content()], [reconnect_delay: 1, max_reconnects: 5],
        has_body: true,
        single_use_body: true
      )

    assert data_of(single_use) == ["a"]
    assert length(ids(once_agent)) == 1, "a single use body is never sent again"
  end

  @tag bhv: "sse017"
  test "an SSE event with an id and no data is not dispatched but updates the last event id" do
    {stream, agent} = sse(["data: a\nid: 1\n\nid: 2\n\n", "data: b\nid: 3\n\n", no_content()])

    assert data_of(stream) == ["a", "b"]
    assert Enum.take(ids(agent), 2) == ["", "2"]
  end

  @tag bhv: "sse019"
  test "an SSE event cut off by the end of the connection is discarded" do
    assert [%{data: "whole"}] = parse("data: whole\n\ndata: cut off\n")
    assert parse("data: no newline at all") == []
  end

  @tag bhv: "sse020"
  test "an SSE reconnect sends Last-Event ID only when the last event id is not empty" do
    {stream, agent} = sse(["data: a\n\n", "data: b\nid: 5\n\n", no_content()])

    assert data_of(stream) == ["a", "b"]
    assert Enum.take(ids(agent), 2) == ["", ""], "no id yet, so no header on the reconnect"

    {resumed, agent} = sse(["data: a\nid: 5\n\n", no_content()])
    assert data_of(resumed) == ["a"]
    assert ids(agent) == ["", "5"]
  end

  @tag bhv: "sse021"
  test "the configured SSE terminator ends the stream and is not delivered" do
    {stream, _agent} =
      sse(["data: a\n\ndata: [DONE]\n\ndata: b\n\n"], [reconnect_delay: 1], terminator: "[DONE]")

    assert data_of(stream) == ["a"]
  end

  @tag bhv: "sse022"
  test "an SSE error event raises the API error with the status and data and is not reconnected" do
    {stream, agent} =
      sse([
        "event: update\ndata: fine\n\nevent: error\ndata: {\"why\":\"bad\"}\n\n",
        "data: again\n\n"
      ])

    parent = self()

    failure =
      assert_raise ApiException, fn ->
        Enum.each(stream, fn event -> send(parent, {:event, event.event}) end)
      end

    assert failure.status_code == 200
    assert failure.response_body == ~s({"why":"bad"})
    assert_received {:event, "update"}
    assert length(ids(agent)) == 1, "an error event is not reconnected"
  end

  @tag bhv: "langelixir101"
  test "an SSE stream read after it was closed ends with no items" do
    {stream, _agent} = sse(["data: a\n\n", no_content()])
    assert SseStream.close(stream) == :ok

    assert Enum.to_list(stream) == []
  end

  @tag bhv: "langelixir095"
  test "closing an SSE stream frees its table and ends a read that is in progress" do
    {read, _agent} = sse(["data: a\n\n", no_content()])
    assert data_of(read) == ["a"]
    assert :ets.info(read.cell) == :undefined
    assert SseStream.close(read) == :ok

    {stream, _agent} = sse(["data: a\n\ndata: b\n\n"])
    parent = self()

    seen =
      Enum.map(stream, fn event ->
        spawn(fn -> send(parent, {:closed, SseStream.close(stream)}) end)
        assert_receive {:closed, :ok}
        event.data
      end)

    assert seen == ["a"]
    assert :ets.info(stream.cell) == :undefined

    {:ok, holder} = Agent.start_link(fn -> nil end)

    # The stream is closed while the reader is asking for a new connection.
    opener = fn _request_opts ->
      if opened = Agent.get(holder, & &1), do: SseStream.close(opened)
      {:ok, %{data: bytes("data: c\n\n")}}
    end

    {:ok, reconnecting} = SseStream.open(opener, [reconnect_delay: 1], [])
    Agent.update(holder, fn _ -> reconnecting end)
    assert data_of(reconnecting) == ["c"]
    assert :ets.info(reconnecting.cell) == :undefined
  end

  @tag bhv: "sse023"
  test "an unknown SSE field is ignored" do
    assert [%{data: "x"}] = parse("mystery: 1\ndata: x\nanother\n\n")
  end
end
