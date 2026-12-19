defmodule PetstoreClient.SecretStringTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.SecretString

  test "every print form shows the placeholder" do
    value = SecretString.new("hunter2")

    assert to_string(value) == "***"
    refute inspect(value) =~ "hunter2"
    refute "#{value}" =~ "hunter2"
  end

  test "only the accessor reveals the value" do
    assert SecretString.expose(SecretString.new("hunter2")) == "hunter2"
  end

  test "equality compares the values" do
    assert SecretString.equal?(SecretString.new("abc"), SecretString.new("abc"))
    refute SecretString.equal?(SecretString.new("abc"), SecretString.new("abd"))
  end

  test "the serializer writes the plain string and reads it back as a secret" do
    assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(SecretString.new("abc")) ==
             "abc"

    assert %SecretString{} =
             PetstoreClient.ObjectSerializer.convert_to_type("abc", "SecretString")
  end
end
