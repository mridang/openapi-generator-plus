defmodule PetstoreClient.BodySourceTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.BodySource

  @tag bhv: "langelixir121"
  test "the factory of a multipart body is not part of the documented surface" do
    {:docs_v1, _, _, _, _, _, docs} = Code.fetch_docs(BodySource)

    assert {_key, _, _, :hidden, _} = List.keyfind(docs, {:function, :multipart, 1}, 0)
    assert {_key, _, _, %{}, _} = List.keyfind(docs, {:function, :of, 1}, 0)
  end
end
