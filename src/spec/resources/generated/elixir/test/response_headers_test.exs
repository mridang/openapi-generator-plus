defmodule PetstoreClient.ResponseHeadersTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.ResponseHeaders

  @tag bhv: "langelixir106"
  test "the collection reads the first value, lists the names, tests for none and copies without some" do
    headers = ResponseHeaders.new(%{"X-First" => ["one", "two"], "x-second" => "three"})

    assert ResponseHeaders.get(headers, "x-first") == "one"
    assert ResponseHeaders.get_all(headers, "X-FIRST") == ["one", "two"]
    assert ResponseHeaders.names(headers) == ["x-first", "x-second"]
    refute ResponseHeaders.empty?(headers)

    reduced = ResponseHeaders.drop(headers, ["X-First"])

    assert ResponseHeaders.names(reduced) == ["x-second"]
    assert ResponseHeaders.names(headers) == ["x-first", "x-second"]
    assert ResponseHeaders.empty?(ResponseHeaders.drop(reduced, ["x-second"]))
    assert ResponseHeaders.names(nil) == []
  end
end
