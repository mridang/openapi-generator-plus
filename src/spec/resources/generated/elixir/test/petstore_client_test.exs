defmodule PetstoreClientTest do
  use ExUnit.Case, async: true

  @tag bhv: "langelixir120"
  test "the SDK exposes its version and the default user agent carries it" do
    version = PetstoreClient.version()

    assert version =~ ~r/\A\d+\.\d+\.\d+/
    assert PetstoreClient.TransportOptions.new().user_agent =~ "/#{version} "
  end
end
