defmodule PetstoreClient.SecretStringTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.SecretString

  @tag bhv: "secretstring001"
  test "every default text form prints the placeholder and never the value" do
    value = SecretString.new("hunter2")

    assert to_string(value) == "***"
    refute inspect(value) =~ "hunter2"
    refute "#{value}" =~ "hunter2"
  end

  @tag bhv: "langelixir114"
  test "a secret held by a nested struct prints as the placeholder at any depth" do
    inner = %{password: SecretString.new("hunter2")}
    outer = %{account: inner, accounts: [inner]}

    refute inspect(outer) =~ "hunter2"
    assert inspect(outer) =~ "***"
  end

  @tag bhv: "secretstring002"
  test "only the accessor reveals the value" do
    assert SecretString.expose(SecretString.new("hunter2")) == "hunter2"
  end

  @tag bhv: "secretstring003"
  test "equality compares the values" do
    assert SecretString.equal?(SecretString.new("abc"), SecretString.new("abc"))
    refute SecretString.equal?(SecretString.new("abc"), SecretString.new("abd"))
  end

  @tag bhv: "secretstring003"
  test "the serializer writes the plain string and reads it back as a secret" do
    assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(SecretString.new("abc")) ==
             "abc"

    assert %SecretString{} =
             PetstoreClient.ObjectSerializer.convert_to_type("abc", "SecretString")
  end
end
