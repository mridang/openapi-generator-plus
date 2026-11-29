# enum-unknown-value-silent-vs-throw test helper. Defined at the top level
# (NOT inside the test module) so it lives at its real
# PetstoreClient.Models.TestEnumStatus address that ObjectSerializer.
# convert_to_type/2 resolves. Defining it inside the test module would
# register a PetstoreClient.Models namespace local to the test and shadow
# real PetstoreClient.Models.* struct references elsewhere in the file.
defmodule PetstoreClient.Models.TestEnumStatus do
  def available, do: :available
  def pending, do: :pending
  def sold, do: :sold
  def all_values, do: [available(), pending(), sold()]

  # Mirror a generated enum's wire->atom inverse (used by ObjectSerializer's
  # atomize_enum). Wire values here equal the atom names, so the match is a
  # case-sensitive 1:1; an unknown/mis-cased value returns {:error, value}.
  def from_value("available"), do: :available
  def from_value("pending"), do: :pending
  def from_value("sold"), do: :sold
  def from_value(value), do: {:error, value}
end

# Fixture for bhv serialization 097: a field whose schema default is an enum value.
defmodule PetstoreClient.Models.TestDefaultedStatus do
  defstruct status: "available"
end

# Fixture for bhv serialization 101: an integer-backed enum mapping its numbers to members.
defmodule PetstoreClient.Models.TestPriority do
  def all_values, do: [1, 2]
  def from_value(1), do: :low
  def from_value(2), do: :high
  def from_value(value), do: {:error, value}
end

defmodule PetstoreClient.ObjectSerializerTest do
  use ExUnit.Case, async: true

  describe "wire rules for models and values" do
    test "bhv misc 215 an input object with no fields is filled with every declared default value" do
      assert PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults") ==
               %PetstoreClient.Models.Defaults{}
    end

    test "bhv misc 230 a model with no extra properties writes exactly its declared keys, with no nested data key" do
      json =
        PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Account{
          id: 7,
          username: "u"
        })

      assert json |> Jason.decode!() |> Map.keys() |> Enum.sort() == ["id", "username"]
    end

    test "bhv misc 231 a model built in code keeps a value of the wrong type, while decoding that value from JSON raises" do
      assert %PetstoreClient.Models.Account{id: "seven", username: "u"}.id == "seven"

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"id":"seven"}), "Account")
      end
    end

    test "bhv misc 234 a model inside a list keeps its additional properties through serialize and deserialize" do
      [meta] =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s([{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}]),
          "[Metadata]"
        )

      assert meta.additional_properties["region"] == "eu"

      [back] =
        PetstoreClient.ObjectSerializer.deserialize(
          PetstoreClient.ObjectSerializer.serialize([meta]),
          "[Metadata]"
        )

      assert back.additional_properties["region"] == "eu"
    end

    test "bhv misc 235 a duration with fractional seconds keeps its fraction when serialized" do
      assert PetstoreClient.ObjectSerializer.stringify(
               Duration.new!(second: 1, microsecond: {500_000, 6})
             ) == "1.500s"
    end

    test "bhv misc 243 an absent optional array field decodes to nil, not to an empty list" do
      assert native_values(~s({})).addresses == nil
    end

    test "bhv misc 244 a body with a leading byte-order mark decodes into the model" do
      category =
        PetstoreClient.ObjectSerializer.deserialize(
          <<0xEF, 0xBB, 0xBF>> <> ~s({"id":1,"name":"Dogs"}),
          "Category"
        )

      assert %PetstoreClient.Models.Category{} = category
      assert category.id == 1
    end
  end

  describe "model documentation" do
    test "bhv serializationobject 227 a model externalDocs description is documented verbatim without HTML entities" do
      {:docs_v1, _, _, _, %{"en" => moduledoc}, _, _} =
        Code.fetch_docs(PetstoreClient.Models.Account)

      assert moduledoc =~ ~s(Account <docs> & "notes" it's here)
      refute moduledoc =~ "&lt;"
    end
  end

  describe "DateTimeOffsetPreservation" do
    test "bhv serializationobject 174 UTC datetime serializes containing date-time and UTC offset" do
      dt = ~U[2024-01-01 12:30:45Z]
      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2024-01-01T12:30:45.000+00:00"
    end

    test "bhv serializationobject 116 positive timezone offset is preserved in serialized string" do
      # DateTime.from_iso8601/1 normalizes to UTC, so we construct the struct
      # directly to preserve the +05:30 offset in the serialized output.
      dt = %DateTime{
        year: 2024,
        month: 1,
        day: 1,
        hour: 12,
        minute: 30,
        second: 45,
        microsecond: {0, 0},
        utc_offset: 19_800,
        std_offset: 0,
        zone_abbr: "+05:30",
        time_zone: "Etc/UTC+5",
        calendar: Calendar.ISO
      }

      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2024-01-01T12:30:45.000+05:30"
    end

    test "bhv serializationobject 107 negative timezone offset is preserved in serialized string" do
      # DateTime.from_iso8601/1 normalizes to UTC, so we construct the struct
      # directly to preserve the -08:00 offset in the serialized output.
      dt = %DateTime{
        year: 2024,
        month: 1,
        day: 1,
        hour: 12,
        minute: 30,
        second: 45,
        microsecond: {0, 0},
        utc_offset: -28_800,
        std_offset: 0,
        zone_abbr: "-08:00",
        time_zone: "Etc/UTC-8",
        calendar: Calendar.ISO
      }

      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2024-01-01T12:30:45.000-08:00"
    end

    test "bhv serializationobject 046 date-time serialization preserves sub-second precision" do
      # 2020-01-02T03:04:05.123Z carries millisecond precision (the cross-SDK
      # common denominator). The encoder must keep the ".123" so the wire form
      # round-trips losslessly with the decoder, which accepts fractions.
      {:ok, dt, _} = DateTime.from_iso8601("2020-01-02T03:04:05.123Z")
      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2020-01-02T03:04:05.123+00:00"

      {:ok, parsed, _} = DateTime.from_iso8601(result)
      assert DateTime.compare(parsed, dt) == :eq
    end

    test "bhv serializationobject 179 whole-second datetime serializes with a fixed three-digit fraction" do
      {:ok, dt, _} = DateTime.from_iso8601("2024-01-01T12:30:45+00:00")
      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2024-01-01T12:30:45.000+00:00"
    end

    test "bhv misc 245 a time of day in a plain object is serialized as a JSON string" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:11:12]) == "10:11:12"
    end

    test "bhv serializationobject 044 date-only serializes as ISO 8601 date without time component" do
      d = ~D[2024-01-01]
      result = PetstoreClient.ObjectSerializer.stringify(d)
      assert result == "2024-01-01"
    end

    test "bhv serializationobject 149 serialized datetime string contains an offset marker" do
      dt = ~U[2024-01-01 12:30:45Z]
      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2024-01-01T12:30:45.000+00:00"
      refute String.ends_with?(result, "Z")
    end

    test "bhv serializationobject 144 round-trip: serialize then deserialize yields equivalent datetime" do
      {:ok, original, _} = DateTime.from_iso8601("2024-01-01T12:30:45+05:30")
      serialized = PetstoreClient.ObjectSerializer.stringify(original)
      {:ok, parsed, _} = DateTime.from_iso8601(serialized)
      assert DateTime.to_unix(original) == DateTime.to_unix(parsed)
    end

    test "bhv serializationobject 045 model date-time field serialization preserves sub-second precision" do
      # Canonical cross-SDK regression: a model carrying a format:date-time
      # field (PhotoMetadata.takenAt) must keep millisecond precision through
      # a full JSON-body serialize, and deserialize back to the same instant.
      {:ok, instant, _} = DateTime.from_iso8601("2020-01-02T03:04:05.123Z")
      model = %PetstoreClient.Models.PhotoMetadata{taken_at: instant}

      json = PetstoreClient.ObjectSerializer.serialize(model)

      assert String.contains?(json, "\"takenAt\":\"2020-01-02T03:04:05.123+00:00\""),
             "milliseconds must survive in body: #{json}"

      decoded = PetstoreClient.ObjectSerializer.deserialize(json, "PhotoMetadata")
      assert DateTime.compare(decoded.taken_at, instant) == :eq
    end

    test "bhv serializationobject 014 a readOnly property is populated on decode" do
      decoded =
        PetstoreClient.ObjectSerializer.deserialize(~s({"id":7,"username":"u"}), "Account")

      assert decoded.id == 7
    end

    test "bhv serializationobject 018 a writeOnly property is written on encode" do
      json =
        PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Account{
          username: "u",
          password: "p"
        })

      assert Jason.decode!(json)["password"] == "p"
    end

    test "bhv serializationobject 017 a writeOnly property is kept on decode" do
      decoded =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"id":7,"username":"u","password":"p"}),
          "Account"
        )

      assert decoded.password == "p"
    end

    test "bhv langelixir 058 prepare_body passes a model without its own serialize/1 through unchanged" do
      account = %PetstoreClient.Models.Account{username: "u", password: "p"}

      assert PetstoreClient.ObjectSerializer.prepare_body(account, PetstoreClient.Models.Account) ==
               account
    end

    test "bhv serializationobject 007 a format: password property is left out of inspect" do
      account = %PetstoreClient.Models.Account{username: "u", password: "hunter2"}

      refute inspect(account) =~ "hunter2"
      assert inspect(account) =~ "username"
    end

    test "bhv langelixir 059 multipart model part is serialized through the configured serializer with wire names" do
      # Cross-SDK parity regression: addPetPhotos sends a multipart/form-data
      # body whose `metadata` part is a PhotoMetadata MODEL. That part must go
      # through the SDK's configured ObjectSerializer so it carries WIRE
      # property names (isPrimary / takenAt), NOT the snake_case struct field
      # names (is_primary / taken_at), and the date-time uses the SDK's
      # ISO-8601 format with sub-second precision preserved. We drive the
      # lowest-level multipart-building path (DefaultApiClient.build_multipart_body,
      # the exact function prepare_body/2 uses for multipart bodies) so the
      # assertion captures the genuine outgoing wire body.
      {:ok, instant, _} = DateTime.from_iso8601("2020-01-02T03:04:05.123Z")
      metadata = %PetstoreClient.Models.PhotoMetadata{is_primary: true, taken_at: instant}

      body =
        PetstoreClient.DefaultApiClient.build_multipart_body(
          %{"metadata" => metadata},
          "boundary123"
        )

      # The model part is emitted as an application/json part.
      assert String.contains?(body, "Content-Type: application/json")

      # WIRE property names appear; snake_case struct field names do NOT.
      assert String.contains?(body, "\"isPrimary\":true")
      assert String.contains?(body, "\"takenAt\":")
      refute String.contains?(body, "is_primary"), "must use wire name isPrimary: #{body}"
      refute String.contains?(body, "taken_at"), "must use wire name takenAt: #{body}"

      # The date-time carries the proper ISO-8601 string with milliseconds.
      assert String.contains?(body, "\"takenAt\":\"2020-01-02T03:04:05.123+00:00\""),
             "takenAt must be the wire date-time string: #{body}"
    end
  end

  describe "NonAsciiSerialization" do
    test "bhv serializationobject 019 accented character serializes without unicode escape" do
      result = PetstoreClient.ObjectSerializer.serialize("café")
      assert String.contains?(result, "é"), "should contain literal é: #{result}"
    end

    test "bhv serializationobject 031 CJK characters serialize without unicode escape" do
      result = PetstoreClient.ObjectSerializer.serialize("日本")
      assert String.contains?(result, "日本"), "should contain literal CJK chars: #{result}"
    end

    test "bhv serializationobject 186 request JSON escapes only the quote, the backslash and controls" do
      assert PetstoreClient.ObjectSerializer.serialize("\"\\\u0001") == ~S("\"\\\u0001")
    end

    test "bhv serializationobject 160 tab character is properly escaped in JSON" do
      result = PetstoreClient.ObjectSerializer.serialize("a\tb")
      assert String.contains?(result, "\\t"), "tab should be escaped: #{result}"
    end
  end

  describe "deserialize wraps decode failures" do
    test "bhv serializationobject 170 truncated JSON raises SerializationError" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{", "Category")
      end
    end

    test "bhv serializationobject 089 incomplete JSON object raises SerializationError" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{\"name\":", "Category")
      end
    end

    # Every wire-shape failure is a SerializationError and part of the
    # OpenAPIError hierarchy: malformed JSON, a wrong primitive type, a
    # missing required field, an unknown enum value and a malformed date-time
    # or duration.
    test "bhv serializationobject 077 every wire-shape failure is a SerializationError" do
      for {json, model} <- [
            {"{", "Pet"},
            {~s({"name":7,"photoUrls":[]}), "Pet"},
            {~s({"photoUrls":[]}), "Pet"},
            {~s({"status":"lost"}), "Order"},
            {~s({"shipDate":"not-a-date"}), "Order"},
            {~s({"retryAfter":"PT1H"}), "EdgeCases"}
          ] do
        err =
          assert_raise PetstoreClient.Errors.SerializationError, fn ->
            PetstoreClient.ObjectSerializer.deserialize(json, model)
          end

        assert PetstoreClient.Errors.OpenAPIError.open_api_error?(err),
               "#{model} #{json} must raise an SDK error"
      end
    end

    # A payload the converter does not check for fails inside a stdlib call (a
    # JSON object cannot be turned into a date-time string); it still surfaces
    # as a SerializationError that carries the original exception as its cause.
    test "bhv langelixir 060 an object where a date-time string is expected raises SerializationError with the cause" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"shipDate":{"a":1}}), "Order")
        end

      assert %Protocol.UndefinedError{protocol: String.Chars} = err.cause

      assert err.message ==
               "Failed to convert to Order: " <> Exception.message(err.cause)
    end

    test "bhv serializationobject 080 a bare object where a date-time string is expected raises SerializationError" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"a":1}), "DateTime")
        end

      assert %Protocol.UndefinedError{protocol: String.Chars} = err.cause
      assert err.message == "Failed to convert to DateTime: " <> Exception.message(err.cause)
    end

    test "bhv serialization 028 a string where an object model is expected raises, naming the model" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s("oops"), "Category")
        end

      assert err.message ==
               "Expected a JSON object for PetstoreClient.Models.Category, got \"oops\""
    end

    test "bhv serializationobject 095 invalid JSON structure raises, naming the model" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize("[1,2]", "Category")
        end

      assert err.message ==
               "Expected a JSON object for PetstoreClient.Models.Category, got [1, 2]"
    end

    test "bhv serializationobject 118 a scalar where a nested model is expected raises instead of dropping the field" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            ~s({"name":"x","photoUrls":[],"category":5}),
            "Pet"
          )
        end

      assert err.message == "Expected a JSON object for PetstoreClient.Models.Category, got 5"
    end

    test "bhv langelixir 061 a string where a set is expected raises instead of passing the raw string" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            ~s({"name":"x","photoUrls":"abc"}),
            "Pet"
          )
        end

      assert err.message == "Expected a list for array type, got \"abc\""
    end

    test "bhv langelixir 062 a list where a string-keyed map is expected raises" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type([1], "%{String.t() => integer()}")
        end

      assert err.message == "Expected a JSON object for map type, got [1]"
    end

    test "bhv serializationobject 122 a fractional, quoted or boolean element of a map of integers raises" do
      for {json, shown} <- [
            {~s({"a":1.5}), "1.5"},
            {~s({"a":"1"}), "\"1\""},
            {~s({"a":true}), "true"}
          ] do
        err =
          assert_raise PetstoreClient.Errors.SerializationError, fn ->
            PetstoreClient.ObjectSerializer.deserialize(json, "%{String.t() => integer()}")
          end

        assert err.message == "Expected Integer, got " <> shown
      end
    end

    test "bhv serialization 033 a fractional, quoted or boolean leaf of a grid of integers raises" do
      for {json, shown} <- [
            {"[[1,2],[3,2.5]]", "2.5"},
            {"[[1],[\"7\"]]", "\"7\""},
            {"[[false]]", "false"}
          ] do
        err =
          assert_raise PetstoreClient.Errors.SerializationError, fn ->
            PetstoreClient.ObjectSerializer.deserialize(json, "[[integer()]]")
          end

        assert err.message == "Expected Integer, got " <> shown
      end
    end

    test "bhv langelixir 063 every integer element of a map and of a grid decodes" do
      assert PetstoreClient.ObjectSerializer.deserialize(
               ~s({"a":1,"b":-2}),
               "%{String.t() => integer()}"
             ) ==
               %{"a" => 1, "b" => -2}

      assert PetstoreClient.ObjectSerializer.deserialize("[[1,2],[3]]", "[[integer()]]") == [
               [1, 2],
               [3]
             ]
    end

    test "bhv serializationobject 162 thrown SerializationError has a message referencing the failure" do
      try do
        PetstoreClient.ObjectSerializer.deserialize("{", "Category")
        flunk("Expected SerializationError to be raised")
      rescue
        e in PetstoreClient.Errors.SerializationError ->
          assert e.message != nil and e.message != ""
      end
    end
  end

  # enum-unknown-value-silent-vs-throw: an out-of-spec enum wire value must
  # raise on deserialize, not be silently retained. The TestEnumStatus
  # helper module is defined at the top of this file (see note there).
  describe "enum unknown value" do
    test "bhv serializationobject 069 known enum value coerces to its atom" do
      assert PetstoreClient.ObjectSerializer.convert_to_type("available", "TestEnumStatus") ==
               :available
    end

    test "bhv serializationobject 172 unknown enum value raises SerializationError" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("banana", "TestEnumStatus")
      end
    end

    test "bhv langelixir 091 mis-cased enum value raises (case-sensitive match)" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("AVAILABLE", "TestEnumStatus")
      end
    end
  end

  describe "stringify/1" do
    test "bhv serialization 012 keys of a map are written in ascending order, so equal data gives identical output" do
      first = PetstoreClient.ObjectSerializer.serialize(%{"zeta" => 1, "alpha" => 2, "mid" => 3})
      second = PetstoreClient.ObjectSerializer.serialize(%{"mid" => 3, "zeta" => 1, "alpha" => 2})

      assert first == ~s({"alpha":2,"mid":3,"zeta":1})
      assert first == second
    end

    test "bhv serializationobject 190 a long is stringified to its exact decimal digits" do
      assert PetstoreClient.ObjectSerializer.stringify(9_223_372_036_854_775_807) ==
               "9223372036854775807"
    end

    test "bhv serializationobject 199 a datetime keeps its subseconds when stringified" do
      dt = ~U[2024-01-01 12:30:45.123Z]
      assert PetstoreClient.ObjectSerializer.stringify(dt) =~ ".123"
    end

    test "bhv serializationobject 211 an int64 is stringified to its decimal digits" do
      assert PetstoreClient.ObjectSerializer.stringify(9_999_999_999) == "9999999999"
    end

    test "bhv serializationobject 110 returns empty string for nil" do
      assert PetstoreClient.ObjectSerializer.stringify(nil) == ""
    end

    test "bhv serializationobject 028 returns 'true' for boolean true" do
      assert PetstoreClient.ObjectSerializer.stringify(true) == "true"
    end

    test "bhv serializationobject 027 returns 'false' for boolean false" do
      assert PetstoreClient.ObjectSerializer.stringify(false) == "false"
    end

    test "bhv serializationobject 091 returns string representation of integer" do
      assert PetstoreClient.ObjectSerializer.stringify(42) == "42"
    end

    test "bhv serializationobject 114 passes through plain string unchanged" do
      assert PetstoreClient.ObjectSerializer.stringify("hello") == "hello"
    end

    test "bhv serializationobject 078 returns string representation of float" do
      assert PetstoreClient.ObjectSerializer.stringify(3.14) == "3.14"
    end

    test "bhv serializationobject 134 returns ISO 8601 date string for Date" do
      assert PetstoreClient.ObjectSerializer.stringify(~D[2024-01-15]) == "2024-01-15"
    end

    test "bhv serializationobject 155 stringify writes a boolean as its lowercase word" do
      assert PetstoreClient.ObjectSerializer.stringify(true) == "true"
      assert PetstoreClient.ObjectSerializer.stringify(false) == "false"
    end

    test "bhv serializationobject 159 stringify returns a plain string unchanged" do
      assert PetstoreClient.ObjectSerializer.stringify("a b") == "a b"
      assert PetstoreClient.ObjectSerializer.stringify("") == ""
    end

    test "bhv serializationobject 157 stringify writes a DateTime as an ISO 8601 string" do
      dt = ~U[2024-01-01 12:30:45Z]
      assert PetstoreClient.ObjectSerializer.stringify(dt) == "2024-01-01T12:30:45.000+00:00"
    end
  end

  describe "to_path_value/1" do
    test "bhv serializationobject 130 returns empty string for nil" do
      assert PetstoreClient.ObjectSerializer.to_path_value(nil) == ""
    end

    test "bhv serializationobject 141 returns the string for a string value" do
      assert PetstoreClient.ObjectSerializer.to_path_value("hello") == "hello"
    end

    test "bhv serializationobject 036 converts integer to string" do
      assert PetstoreClient.ObjectSerializer.to_path_value(42) == "42"
    end

    test "bhv serializationobject 043 converts true to 'true'" do
      assert PetstoreClient.ObjectSerializer.to_path_value(true) == "true"
    end

    test "bhv serializationobject 033 converts false to 'false'" do
      assert PetstoreClient.ObjectSerializer.to_path_value(false) == "false"
    end
  end

  describe "to_query_value/2" do
    test "bhv serializationobject 137 returns nil for nil" do
      assert PetstoreClient.ObjectSerializer.to_query_value(nil) == nil
    end

    test "bhv serializationobject 139 returns the string for a string value" do
      assert PetstoreClient.ObjectSerializer.to_query_value("hello") == "hello"
    end

    test "bhv serializationobject 037 converts integer to string" do
      assert PetstoreClient.ObjectSerializer.to_query_value(42) == "42"
    end

    test "bhv serializationobject 041 converts true to 'true'" do
      assert PetstoreClient.ObjectSerializer.to_query_value(true) == "true"
    end

    test "bhv serializationobject 034 converts false to 'false'" do
      assert PetstoreClient.ObjectSerializer.to_query_value(false) == "false"
    end

    test "bhv serializationobject 168 keeps an empty slot for a nil element in csv" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", nil, "c"], :csv) == "a,,c"
    end

    test "bhv serializationobject 169 keeps an empty slot for a nil element in ssv" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", nil, "c"], :ssv) == "a  c"
    end

    test "bhv serializationobject 097 joins array with comma by default" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"]) == "a,b,c"
    end

    test "bhv serializationobject 098 joins array with comma for csv" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :csv) == "a,b,c"
    end

    test "bhv serializationobject 100 joins array with space for ssv" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :ssv) == "a b c"
    end

    test "bhv serializationobject 101 joins array with tab for tsv" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :tsv) == "a\tb\tc"
    end

    test "bhv serializationobject 099 joins array with pipe for pipes" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :pipes) == "a|b|c"
    end

    test "bhv serializationobject 135 returns array as-is for multi" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :multi) == [
               "a",
               "b",
               "c"
             ]
    end
  end

  describe "to_header_value/1" do
    test "bhv serializationobject 131 returns empty string for nil" do
      assert PetstoreClient.ObjectSerializer.to_header_value(nil) == ""
    end

    test "bhv serializationobject 142 returns the string for a string value" do
      assert PetstoreClient.ObjectSerializer.to_header_value("hello") == "hello"
    end

    test "bhv serializationobject 038 converts integer to string" do
      assert PetstoreClient.ObjectSerializer.to_header_value(42) == "42"
    end

    test "bhv serializationobject 210 a header value for a list of strings is joined with commas" do
      assert PetstoreClient.ObjectSerializer.to_header_value(["alpha", "beta"]) == "alpha,beta"
    end

    test "bhv serializationobject 096 joins array with comma" do
      assert PetstoreClient.ObjectSerializer.to_header_value(["a", "b", "c"]) == "a,b,c"
    end
  end

  describe "to_form_value/1" do
    test "bhv serializationobject 132 returns empty string for nil" do
      assert PetstoreClient.ObjectSerializer.to_form_value(nil) == ""
    end

    test "bhv serializationobject 140 returns the string for a string value" do
      assert PetstoreClient.ObjectSerializer.to_form_value("hello") == "hello"
    end

    test "bhv serializationobject 039 converts integer to string" do
      assert PetstoreClient.ObjectSerializer.to_form_value(42) == "42"
    end

    test "bhv serializationobject 042 converts true to 'true'" do
      assert PetstoreClient.ObjectSerializer.to_form_value(true) == "true"
    end

    test "bhv serializationobject 035 converts false to 'false'" do
      assert PetstoreClient.ObjectSerializer.to_form_value(false) == "false"
    end
  end

  describe "to_cookie_value/1" do
    test "bhv serializationobject 224 a content cookie value is the serializer JSON percent encoded keeping only the unreserved set" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"k" => "a b~*\u00E9"})
      assert URI.encode(json, &URI.char_unreserved?/1) == "%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D"
    end

    test "bhv serializationobject 133 returns empty string for nil" do
      assert PetstoreClient.ObjectSerializer.to_cookie_value(nil) == ""
    end

    test "bhv serializationobject 143 returns the string for a string value" do
      assert PetstoreClient.ObjectSerializer.to_cookie_value("hello") == "hello"
    end

    test "bhv serializationobject 040 converts integer to string" do
      assert PetstoreClient.ObjectSerializer.to_cookie_value(42) == "42"
    end
  end

  describe "serialize/1" do
    test "bhv serializationobject 188 an empty object serializes to an empty JSON object" do
      assert PetstoreClient.ObjectSerializer.serialize(%{}) == "{}"
    end

    test "bhv serializationobject 152 serializes a model to valid JSON" do
      category = %PetstoreClient.Models.Category{id: 1, name: "Dogs"}
      json = PetstoreClient.ObjectSerializer.serialize(category)
      data = Jason.decode!(json)
      assert data["id"] == 1
      assert data["name"] == "Dogs"
    end

    test "bhv serializationobject 024 an inline enum atom outside the declared values raises instead of being sent" do
      pet = %PetstoreClient.Models.Pet{name: "x", photo_urls: [], status: :bogus}

      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.serialize(pet)
        end

      assert err.message ==
               ~s(Unknown enum value "bogus"; allowed values: ["available", "pending", "sold"])
    end

    test "bhv errors 076 a standalone enum atom outside the declared values raises a SerializationError" do
      item = %PetstoreClient.Models.StockItem{priority: :bogus}

      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.serialize(item)
        end

      assert err.message ==
               "Unknown enum value :bogus for PetstoreClient.Models.Priority"
    end

    test "bhv langelixir 064 a declared inline enum atom serializes to its name" do
      pet = %PetstoreClient.Models.Pet{name: "x", photo_urls: [], status: :sold}

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(pet))["status"] == "sold"
    end

    test "bhv serializationobject 015 a model's keys are written in schema declaration order" do
      order = %PetstoreClient.Models.Order{
        id: 1,
        pet_id: 2,
        quantity: 3,
        ship_date: ~U[2024-01-15 10:30:00.000Z],
        status: :approved,
        complete: true
      }

      assert PetstoreClient.ObjectSerializer.serialize(order) ==
               ~s({"id":1,"petId":2,"quantity":3,"shipDate":"2024-01-15T10:30:00.000+00:00","status":"approved","complete":true})
    end

    test "bhv langelixir 065 nested models and list elements keep declaration order" do
      order = %PetstoreClient.Models.Order{id: 1, quantity: 3, complete: true}

      assert PetstoreClient.ObjectSerializer.serialize([order]) ==
               ~s([{"id":1,"quantity":3,"status":"placed","complete":true}])

      pet = %PetstoreClient.Models.Pet{
        id: 4,
        name: "n",
        category: %PetstoreClient.Models.Category{id: 1, name: "c"},
        photo_urls: ["u"]
      }

      assert PetstoreClient.ObjectSerializer.serialize(pet) ==
               ~s({"id":4,"name":"n","category":{"id":1,"name":"c"},"photoUrls":["u"]})

      assert PetstoreClient.Models.Order.json_key_order() ==
               ["id", "petId", "quantity", "trackingId", "shipDate", "status", "complete"]
    end

    test "bhv serializationobject 087 handles nil" do
      json = PetstoreClient.ObjectSerializer.serialize(nil)
      assert json == "null"
    end

    test "bhv serializationobject 088 includes fields explicitly set to default values" do
      category = %PetstoreClient.Models.Category{id: 0, name: ""}
      json = PetstoreClient.ObjectSerializer.serialize(category)
      data = Jason.decode!(json)
      assert Map.has_key?(data, "id"), "serialized JSON should include id field"
      assert data["id"] == 0
      assert Map.has_key?(data, "name"), "serialized JSON should include name field"
      assert data["name"] == ""
    end
  end

  describe "inline enum with non-identifier wire values (EdgeCases.phase)" do
    test "bhv serializationobject 161 each wire value decodes to a distinct member atom and re-encodes unchanged" do
      for {wire, member} <- [
            {"In-Stock", :in_stock},
            {"on-hold", :on_hold},
            {"OUT_OF_STOCK", :out_of_stock}
          ] do
        decoded =
          PetstoreClient.ObjectSerializer.deserialize(
            Jason.encode!(%{"phase" => wire}),
            "EdgeCases"
          )

        assert decoded.phase == member
        assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(decoded))["phase"] == wire
      end
    end

    test "bhv serializationobject 076 the member name is not accepted as a wire value" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"phase":"on_hold"}), "EdgeCases")
        end

      assert err.message ==
               ~s(Unknown enum value "on_hold"; allowed values: ["In-Stock", "on-hold", "OUT_OF_STOCK"])
    end
  end

  describe "format: byte (ByteArray)" do
    test "bhv serialization 062 decodes base64 wire value to raw bytes" do
      bytes = PetstoreClient.ObjectSerializer.convert_to_type("aGVsbG8=", "ByteArray")
      assert bytes == "hello"
    end

    test "bhv serializationobject 185 deserialize: canonical padded base64 is accepted" do
      decoded = PetstoreClient.ObjectSerializer.convert_to_type("dGVzdA==", "ByteArray")
      assert decoded == "test"
    end

    test "bhv serializationobject 102 rejects malformed base64 with SerializationError" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("not-base64!!!", "ByteArray")
      end
    end

    test "bhv serializationobject 207 a non-standard base64 value is rejected on decode" do
      for text <- ["dGVzdA", "dGVz dA==", "-_8=", "!!!!"] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(text, "ByteArray")
        end
      end
    end

    test "bhv serializationobject 153 rejects non-string payload with SerializationError" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(123, "ByteArray")
      end
    end

    test "bhv langelixir 092 round-trip via base64 encoding" do
      original = <<1, 2, 3, 255, 0, 128>>
      encoded = Base.encode64(original)
      decoded = PetstoreClient.ObjectSerializer.convert_to_type(encoded, "ByteArray")
      assert decoded == original
    end
  end

  describe "BinaryVault byte-array equality" do
    defp decode_vault(seal, shards, labels) do
      json = Jason.encode!(%{"seal" => seal, "shards" => shards, "labels" => labels})
      PetstoreClient.ObjectSerializer.deserialize(json, "BinaryVault")
    end

    test "bhv serializationobject 090 two vaults decoded from equal bytes are equal, whatever the shape" do
      left = decode_vault("c2VhbA==", ["YQ==", "Yg=="], %{"k" => "YQ=="})
      right = decode_vault("c2VhbA==", ["YQ==", "Yg=="], %{"k" => "YQ=="})

      assert left.seal == "seal"
      assert left.shards == ["a", "b"]
      assert left.labels == %{"k" => "a"}
      assert left == right
    end

    test "bhv serializationobject 075 a different byte in the bare array, the list or the map makes the vaults differ" do
      base = decode_vault("c2VhbA==", ["YQ==", "Yg=="], %{"k" => "YQ=="})

      refute base == decode_vault("eA==", ["YQ==", "Yg=="], %{"k" => "YQ=="})
      refute base == decode_vault("c2VhbA==", ["YQ==", "eA=="], %{"k" => "YQ=="})
      refute base == decode_vault("c2VhbA==", ["YQ==", "Yg=="], %{"k" => "eA=="})
    end

    test "bhv serializationobject 094 invalid base64 in a byte field raises SerializationError" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        decode_vault("not base64!!", [], %{})
      end
    end

    test "bhv serializationobject 206 vaults whose only difference is a map key are unequal" do
      left = decode_vault("c2VhbA==", ["YQ=="], %{"k" => "YQ=="})
      right = decode_vault("c2VhbA==", ["YQ=="], %{"second" => "YQ=="})

      refute left == right
    end

    test "bhv serializationobject 009 a list of byte arrays is distinct from a map of them" do
      listed = decode_vault("c2VhbA==", ["YQ=="], %{})
      mapped = decode_vault("c2VhbA==", [], %{"0" => "YQ=="})

      refute listed == mapped
    end
  end

  describe "encode_base64_param/1" do
    test "bhv serializationobject 156 encodes bytes as padded standard-alphabet base64" do
      assert PetstoreClient.ObjectSerializer.encode_base64_param("hi") == "aGk="
      assert PetstoreClient.ObjectSerializer.encode_base64_param(<<0xFB, 0xFF>>) == "+/8="
    end

    test "bhv serialization 063 raw bytes are written as padded standard base64 in a property and a list element" do
      vault = %PetstoreClient.Models.BinaryVault{seal: <<1, 2>>, shards: [<<3>>]}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(vault))

      assert data["seal"] == "AQI="
      assert data["shards"] == ["Aw=="]
    end

    test "bhv langelixir 066 encodes each element of a list or set and keeps nil as nil" do
      assert PetstoreClient.ObjectSerializer.encode_base64_param(["hi", "yo"]) == ["aGk=", "eW8="]
      assert PetstoreClient.ObjectSerializer.encode_base64_param(MapSet.new(["hi"])) == ["aGk="]
      assert PetstoreClient.ObjectSerializer.encode_base64_param(nil) == nil
    end
  end

  describe "format: uuid (UUID)" do
    test "bhv serializationobject 175 accepts canonical lower-case UUID" do
      uuid = "550e8400-e29b-41d4-a716-446655440000"
      assert PetstoreClient.ObjectSerializer.convert_to_type(uuid, "UUID") == uuid
    end

    test "bhv serializationobject 176 UUID round-trip preserves identity" do
      uuid = "550e8400-e29b-41d4-a716-446655440000"
      decoded = PetstoreClient.ObjectSerializer.convert_to_type(uuid, "UUID")
      assert PetstoreClient.ObjectSerializer.encode_uuid_param(decoded) == uuid
    end

    test "bhv serializationobject 148 encode_uuid_param writes lowercase and rejects malformed values" do
      assert PetstoreClient.ObjectSerializer.encode_uuid_param(
               "550E8400-E29B-41D4-A716-446655440000"
             ) ==
               "550e8400-e29b-41d4-a716-446655440000"

      assert PetstoreClient.ObjectSerializer.encode_uuid_param(nil) == nil

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.encode_uuid_param("not-a-uuid")
      end
    end

    test "bhv serializationobject 048 decode rejects a malformed uuid" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("not-a-uuid", "UUID")
      end
    end

    test "bhv serializationobject 065 deserialize reads a UUID from a JSON string" do
      json = ~s("550E8400-E29B-41D4-A716-446655440000")

      assert PetstoreClient.ObjectSerializer.deserialize(json, "UUID") ==
               "550e8400-e29b-41d4-a716-446655440000"
    end

    test "bhv langelixir 093 rejects UUID with wrong segment lengths" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(
          "550e8400-e29b-41d4-a716-44665544",
          "UUID"
        )
      end
    end

    test "bhv misc 247 a UUID string with the wrong segment lengths is rejected" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(
          "550e840-e29b-41d4-a716-446655440000",
          "UUID"
        )
      end
    end

    test "bhv langelixir 067 a non-string payload is rejected with an error" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(42, "UUID")
      end
    end
  end

  describe "format: uri (URI)" do
    test "bhv serializationobject 173 uri-reference field still accepts a relative reference" do
      ref = "../docs/intro.html?lang=en"
      assert PetstoreClient.ObjectSerializer.convert_to_type(ref, "String") == ref
    end

    test "bhv serializationobject 021 accepts absolute URIs of any scheme and returns the original string" do
      for uri <- [
            "https://example.com/a?b=c",
            "ftp://x.org/f",
            "mailto:a@b.com",
            "urn:isbn:0451450523"
          ] do
        assert PetstoreClient.ObjectSerializer.convert_to_type(uri, "URI") == uri
      end
    end

    test "bhv serializationobject 008 rejects relative references, blanks and whitespace" do
      for bad <- ["/relative", "", " ", "http://a b", "http://a\nb", "no scheme"] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(bad, "URI")
        end
      end
    end

    test "bhv serialization 049 a URI-format value must be absolute, and a relative, empty or non-URI string is refused" do
      for bad <- ["/relative/path", "", "not a uri"] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(bad, "URI")
        end
      end
    end

    test "bhv langelixir 068 rejects a non-string payload" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(42, "URI")
      end
    end
  end

  describe "deserialize/2" do
    test "bhv serializationobject 189 decodes mutually recursive Department and Employee models from nested JSON" do
      body = ~s({"name":"eng","lead":{"name":"ann","department":{"name":"eng"}}})

      assert %PetstoreClient.Models.Department{
               name: "eng",
               lead: %PetstoreClient.Models.Employee{
                 name: "ann",
                 department: %PetstoreClient.Models.Department{name: "eng"}
               }
             } = PetstoreClient.ObjectSerializer.deserialize(body, "Department")
    end

    test "bhv serializationobject 057 deserialize raises on a double literal that overflows to Infinity" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"lat":1e400,"lng":0}),
          "PhotoMetadataLocation"
        )
      end
    end

    test "bhv serializationobject 064 deserialize time as DateTime preserves the time portion" do
      dt =
        PetstoreClient.ObjectSerializer.convert_to_type("2024-03-05T14:45:30+02:00", "DateTime")

      assert dt.day == 5
      assert dt.hour == 14
      assert dt.minute == 45
      assert dt.second == 30
    end

    test "bhv serializationobject 066 deserialize raises on a body that is not JSON" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"id": ), "Category")
        end

      assert err.message =~ "Failed to deserialize JSON: "
    end

    test "bhv serializationobject 083 FromJson throws when a required field is absent" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"name":"Rex"}), "Pet")
      end
    end

    test "bhv serializationobject 120 rejects a fractional number for an int32 field" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"id":1.5,"name":"Dogs"}), "Category")
      end
    end

    test "bhv serializationobject 070 deserializes JSON to typed model" do
      json_str = ~s({"id":1,"name":"Dogs"})
      category = PetstoreClient.ObjectSerializer.deserialize(json_str, "Category")
      assert %PetstoreClient.Models.Category{} = category
      assert category.id == 1
      assert category.name == "Dogs"
    end

    # P2 (BOM tolerance): RFC 8259 §8.1 forbids a leading UTF-8 BOM in JSON
    # text and Jason rejects it, but Windows-generated payloads often include
    # one. deserialize/2 strips it transparently (parity with Java Jackson /
    # C# System.Text.Json), so a BOM-prefixed body still yields a typed model.
    test "bhv serializationobject 060 strips a leading UTF-8 BOM before deserializing" do
      json_str = <<0xEF, 0xBB, 0xBF>> <> ~s({"id":1,"name":"Dogs"})
      category = PetstoreClient.ObjectSerializer.deserialize(json_str, "Category")
      assert %PetstoreClient.Models.Category{} = category
      assert category.id == 1
      assert category.name == "Dogs"
    end

    test "bhv serializationobject 121 rejects a null element in an array of models" do
      for type <- ["[Category]", "Array<Category>"] do
        error =
          assert_raise PetstoreClient.Errors.SerializationError, fn ->
            PetstoreClient.ObjectSerializer.deserialize(~s([null,{"id":1,"name":"Dogs"}]), type)
          end

        assert error.message == "Expected an object for Category, got null"
      end
    end

    test "bhv serializationobject 229 deserializing a map of models returns a model instance for each value" do
      json = ~s({"dogs":{"id":1,"name":"Dogs"},"cats":{"id":2,"name":"Cats"}})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "%{String.t() => Category}")
      assert %PetstoreClient.Models.Category{id: 1, name: "Dogs"} = result["dogs"]
      assert %PetstoreClient.Models.Category{id: 2, name: "Cats"} = result["cats"]
    end

    test "bhv serializationobject 123 rejects a null value in a map of models" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"a":null}), "%{String.t() => Category}")
      end
    end

    test "bhv serialization 065 keeps a null element in an array of primitives" do
      assert PetstoreClient.ObjectSerializer.deserialize(~s(["a",null]), "[String.t()]") == [
               "a",
               nil
             ]
    end

    test "bhv serializationobject 136 returns nil for empty input" do
      assert PetstoreClient.ObjectSerializer.deserialize("", "Category") == nil
    end

    test "bhv serializationobject 138 returns nil for nil input" do
      assert PetstoreClient.ObjectSerializer.deserialize(nil, "Category") == nil
    end

    # Defaults contract (canonical across all 12 SDKs): a schema `default`
    # applies ONLY when the property is absent from the payload. An explicit
    # JSON null is a provided value and is preserved (the field stays nil),
    # never replaced by the default. The Defaults model declares
    # retries (int, default 3), mode (enum, default medium — not the first
    # variant), and label (nullable string, default "untitled").
    test "bhv serializationobject 025 deserialize applies defaults for an empty object" do
      defaults = PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults")
      assert %PetstoreClient.Models.Defaults{} = defaults
      assert defaults.retries == 3
      assert defaults.mode == :medium
      assert defaults.label == "untitled"
      assert defaults.greeting == "it's \"quoted\" \\ back\tslash\nnext $USD \#{x} a*/b"
    end

    test "bhv serializationobject 111 deserialize renders the numeric defaults as their exact typed values" do
      defaults = PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults")
      assert defaults.ratio === 1.5
      assert defaults.scale === 0.25
      assert defaults.ceiling === 9_000_000_000
    end

    test "bhv serializationobject 056 deserialize preserves an explicit null over the default" do
      json_str = ~s({"label":null,"retries":7})
      defaults = PetstoreClient.ObjectSerializer.deserialize(json_str, "Defaults")
      assert %PetstoreClient.Models.Defaults{} = defaults
      # label is present-but-null on the wire: the null is preserved, NOT
      # replaced by the "untitled" default (absent-vs-null distinction).
      assert defaults.label == nil
      assert defaults.retries == 7
    end

    # Recursive self-referential model: TreeNode.child is a $ref back to
    # TreeNode. Deserialization must decode the nested child into a typed
    # TreeNode struct (not a raw map) at every level, with the absent
    # grandchild left nil.
    test "bhv serializationobject 068 deserializes a self-referential TreeNode and decodes the nesting" do
      json_str = ~s({"value":"root","child":{"value":"leaf"}})
      top = PetstoreClient.ObjectSerializer.deserialize(json_str, "TreeNode")
      assert %PetstoreClient.Models.TreeNode{} = top
      assert top.value == "root"
      assert %PetstoreClient.Models.TreeNode{} = top.child
      assert top.child.value == "leaf"
      assert top.child.child == nil
    end
  end

  # default-on-deserialize: Order.status carries a schema `default: placed`.
  # When the wire payload omits "status", deserialize must fall back to that
  # default rather than leaving the field nil — the struct's `status: :placed`
  # default survives because the reducer skips absent keys. status is an enum,
  # so the default is the atom `:placed`, identical to the value the
  # deserializer produces for a present "status" wire string. Canonical across
  # the product; the asserted value is the schema default placed.
  test "bhv serializationobject 053 deserialize applies schema default for absent field" do
    json_str = ~s({"id":10,"petId":198772})
    order = PetstoreClient.ObjectSerializer.deserialize(json_str, "Order")
    assert %PetstoreClient.Models.Order{} = order
    assert order.status == :placed
  end

  # Divergence #10: deserialization must hard-fail when a required,
  # non-nullable field is missing or explicitly null, instead of silently
  # building a partial struct. Pet declares `name` and `photoUrls` as
  # required non-nullable fields. Optional fields (id, status, ...) stay
  # untouched. Canonical across the product; parity with Go/PHP/Kotlin/
  # Swift/Rust which all reject a missing/null required field.
  describe "required field strictness (Divergence #10)" do
    test "bhv serializationobject 061 deserializing a complete object still succeeds" do
      json = ~s({"name":"Rex","photoUrls":["http://example.com/rex.jpg"]})
      pet = PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      assert %PetstoreClient.Models.Pet{} = pet
      assert pet.name == "Rex"
      assert pet.photo_urls == MapSet.new(["http://example.com/rex.jpg"])
    end

    test "bhv serializationobject 063 missing required field raises SerializationError" do
      # photoUrls (required, non-nullable) is absent.
      json = ~s({"name":"Rex"})

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end

    test "bhv serializationobject 084 explicitly-null required field raises SerializationError" do
      json = ~s({"name":"Rex","photoUrls":null})

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end

    test "bhv serializationobject 062 null on a required field other than the first also raises" do
      # Guard against only the first required field being checked: here
      # `name` is null while `photoUrls` is present and valid.
      json = ~s({"name":null,"photoUrls":["http://example.com/rex.jpg"]})

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end

    test "bhv serializationobject 231 omitting an optional field does not raise" do
      # `status` is optional; its absence must not trip the required check.
      json = ~s({"name":"Rex","photoUrls":["http://example.com/rex.jpg"]})
      pet = PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      assert pet.status == nil
    end

    # Gap AJ: JSON null on a required, non-nullable field. The canonical
    # cross-SDK payload `{"name":null,"photoUrls":["u"]}` (name required +
    # non-nullable, present-but-null) MUST raise the SDK's deserialization
    # error. go zero-inits (""), python (pydantic) accepts, kotlin
    # (explicitNulls=false) accepts → silent contract violation; the other 9
    # (elixir among them) throw. Canonical = throw. GREEN in elixir — the
    # assert_required_present guard rejects an explicitly-null required field.
    test "bhv serializationobject 086 Gap AJ: null on required non-nullable name raises SerializationError" do
      json = ~s({"name":null,"photoUrls":["u"]})

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end
  end

  describe "required and nullable property" do
    test "bhv serializationobject 049 an explicit null decodes to nil" do
      model = PetstoreClient.ObjectSerializer.deserialize(~s({"note":null}), "RequiredNullable")
      assert model.note == nil
    end

    test "bhv serialization 066 a value decodes as given" do
      model = PetstoreClient.ObjectSerializer.deserialize(~s({"note":"x"}), "RequiredNullable")
      assert model.note == "x"
    end

    test "bhv serializationobject 126 an absent key raises SerializationError" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{}", "RequiredNullable")
      end
    end

    test "bhv serializationobject 125 a nil value is written as an explicit null" do
      model = %PetstoreClient.Models.RequiredNullable{note: nil}
      assert PetstoreClient.ObjectSerializer.serialize(model) == ~s({"note":null})
    end

    test "bhv serializationobject 218 a value is written as given" do
      model = %PetstoreClient.Models.RequiredNullable{note: "x"}
      assert PetstoreClient.ObjectSerializer.serialize(model) == ~s({"note":"x"})
    end
  end

  describe "date-time text, serialized form and scalar path, query and form values" do
    test "bhv serializationobject 011 a non RFC 3339 date-time text is rejected" do
      for text <- ["not-a-date-time", "2024-01-01", "01/02/2024 10:00"] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(text, "DateTime")
        end
      end
    end

    test "bhv serializationobject 150 a serialized datetime string ends with a numeric offset, never Z" do
      {:ok, dt, _} = DateTime.from_iso8601("2024-01-01T12:30:45+02:00")
      text = PetstoreClient.ObjectSerializer.stringify(dt)
      assert String.ends_with?(text, "+00:00")
      refute String.ends_with?(text, "Z")
    end

    test "bhv serializationobject 151 a DateTime serializes in the canonical date-time form" do
      dt = ~U[2024-01-15 10:30:00.250Z]
      assert PetstoreClient.ObjectSerializer.stringify(dt) == "2024-01-15T10:30:00.250+00:00"
    end

    test "bhv serializationobject 082 FromJson silently ignores unknown extra fields" do
      category =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"id":3,"name":"Cats","extra":{"deep":true}}),
          "Category"
        )

      assert category.id == 3
      assert category.name == "Cats"
    end

    test "bhv serializationobject 147 serialize writes a map as a JSON object" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"alpha" => "x", "beta" => 2})
      assert Jason.decode!(json) == %{"alpha" => "x", "beta" => 2}
    end

    test "bhv serializationobject 165 ToFormValue of nil is an empty string" do
      assert PetstoreClient.ObjectSerializer.to_form_value(nil) == ""
    end

    test "bhv serializationobject 166 ToPathValue writes a boolean as its lowercase word" do
      assert PetstoreClient.ObjectSerializer.to_path_value(true) == "true"
      assert PetstoreClient.ObjectSerializer.to_path_value(false) == "false"
    end

    test "bhv serializationobject 167 ToQueryValue returns a string unchanged" do
      assert PetstoreClient.ObjectSerializer.to_query_value("a b&c") == "a b&c"
    end
  end

  describe "format: time round-tripping" do
    test "bhv serializationobject 230 a time value survives a stringify and parse round trip" do
      original = ~T[07:30:15]

      restored =
        PetstoreClient.ObjectSerializer.convert_to_type(
          PetstoreClient.ObjectSerializer.stringify(original),
          "Time"
        )

      assert restored == original
    end

    test "bhv langelixir 069 stringify emits HH:MM:SS for a Time" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[13:45:30]) == "13:45:30"
    end

    test "bhv serializationobject 164 stringify keeps a non-zero millisecond part and truncates finer precision" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:30:00.123456]) == "10:30:00.123"
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:30:00.9996]) == "10:30:00.999"
    end

    test "bhv langelixir 070 stringify drops a zero fractional part" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:30:00.000000]) == "10:30:00"
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:30:00.000999]) == "10:30:00"
    end

    test "bhv misc 092 a property is read only by its wire name, never by the SDK attribute name" do
      model =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"taken_at":"2024-01-02T03:04:05.000+00:00"}),
          "PhotoMetadata"
        )

      assert model.taken_at == nil
    end

    test "bhv misc 256 a duration fraction is never trimmed below three digits" do
      assert PetstoreClient.ObjectSerializer.stringify(
               Duration.new!(second: 1, microsecond: {500_000, 6})
             ) == "1.500s"

      assert PetstoreClient.ObjectSerializer.stringify(
               Duration.new!(second: 1, microsecond: {100_000, 6})
             ) == "1.100s"
    end

    test "bhv misc 241 a time of day keeps non-zero milliseconds and drops finer precision" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:20:30.999999]) == "10:20:30.999"
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:20:30.000000]) == "10:20:30"
    end

    test "bhv misc 242 a readOnly and a writeOnly property have no wire effect" do
      json =
        PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Account{
          id: 7,
          username: "u",
          password: "p"
        })

      decoded = Jason.decode!(json)

      assert decoded["id"] == 7
      assert decoded["password"] == "p"

      round = PetstoreClient.ObjectSerializer.deserialize(json, "Account")
      assert round.id == 7
      assert round.password == "p"
    end

    test "bhv serializationobject 219 serialize keeps the millisecond part of a Time inside a map" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"opens_at" => ~T[09:00:00.250]})
      assert Jason.decode!(json)["opens_at"] == "09:00:00.250"
    end

    test "bhv misc 252 an enum wire value containing separators round-trips unchanged" do
      json = Jason.encode!("a,b;c d/e:f")
      assert PetstoreClient.ObjectSerializer.deserialize(json, "String") == "a,b;c d/e:f"
    end

    test "bhv misc 249 a free-form object field keeps its object and integer entries through a JSON round trip" do
      json =
        PetstoreClient.ObjectSerializer.serialize(%{"props" => %{"count" => 3, "tag" => "x"}})

      assert Jason.decode!(json) == %{"props" => %{"count" => 3, "tag" => "x"}}
    end

    test "bhv serializationobject 005 serialize emits HH:MM:SS for a Time inside a map" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"opens_at" => ~T[09:00:00]})
      assert Jason.decode!(json)["opens_at"] == "09:00:00"
    end
  end

  describe "format: duration round-tripping" do
    test "bhv serializationobject 181 zero Duration stringifies as 0s" do
      assert PetstoreClient.ObjectSerializer.stringify(Duration.new!(second: 0)) == "0s"
    end

    test "bhv serializationobject 158 stringify emits canonical protobuf duration for a Duration" do
      d = Duration.new!(hour: 1, minute: 30)
      assert PetstoreClient.ObjectSerializer.stringify(d) == "5400s"
    end

    test "bhv serializationobject 146 serialize emits the canonical duration string inside a map" do
      d = Duration.new!(minute: 5)
      json = PetstoreClient.ObjectSerializer.serialize(%{"ttl" => d})
      assert Jason.decode!(json)["ttl"] == "300s"
    end
  end

  describe "format: duration parsing and round-trips" do
    test "bhv serializationobject 212 a sub-0.0001s or negative duration is written without scientific notation" do
      tiny = PetstoreClient.ObjectSerializer.convert_to_type("0.000050s", "Duration")
      negative = PetstoreClient.ObjectSerializer.convert_to_type("-0.000050s", "Duration")

      assert PetstoreClient.ObjectSerializer.stringify(tiny) == "0.000050s"
      assert PetstoreClient.ObjectSerializer.stringify(negative) == "-0.000050s"
    end

    test "bhv serializationobject 184 an ISO 8601 duration string is rejected" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("PT1H", "Duration")
      end
    end

    test "bhv misc 251 a duration string with a day designator is rejected" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("1d", "Duration")
      end
    end

    test "bhv serializationobject 081 format_protobuf_duration emits whole seconds" do
      d = Duration.new!(second: 90)
      assert PetstoreClient.ObjectSerializer.format_protobuf_duration(d) == "90s"
    end

    test "bhv misc 248 a duration with days is formatted as a duration string" do
      assert PetstoreClient.ObjectSerializer.stringify(Duration.new!(day: 2)) == "172800s"
    end

    test "bhv serializationobject 054 deserialize duration parses fractional protobuf seconds" do
      d = PetstoreClient.ObjectSerializer.convert_to_type("1.5s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "1.500s"
    end

    test "bhv serializationobject 013 a protobuf-JSON duration decodes, encodes back and keeps its sign" do
      d = PetstoreClient.ObjectSerializer.convert_to_type("-90s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "-90s"

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(%{"ttl" => d}))["ttl"] ==
               "-90s"
    end

    test "bhv serializationobject 106 a negative fractional duration keeps its sign and fraction" do
      d = PetstoreClient.ObjectSerializer.convert_to_type("-1.5s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "-1.500s"
    end

    test "bhv serializationobject 112 parse_protobuf_duration parses whole seconds" do
      assert {:ok, d} = PetstoreClient.ObjectSerializer.parse_protobuf_duration("90s")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "90s"
    end

    test "bhv serializationobject 113 parse_protobuf_duration parses negative durations" do
      assert {:ok, d} = PetstoreClient.ObjectSerializer.parse_protobuf_duration("-90s")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "-90s"
    end

    test "bhv misc 246 a negative whole-second protobuf duration string parses to a negative duration" do
      assert {:ok, d} = PetstoreClient.ObjectSerializer.parse_protobuf_duration("-90s")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "-90s"
    end

    test "bhv serializationobject 145 a duration round-trips to an equivalent value" do
      original = Duration.new!(hour: 2, minute: 30)
      text = PetstoreClient.ObjectSerializer.stringify(original)
      assert text == "9000s"
      parsed = PetstoreClient.ObjectSerializer.convert_to_type(text, "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(parsed) == text
    end

    test "bhv serializationobject 073 a Duration round-trips through a model body" do
      edge = %PetstoreClient.Models.EdgeCases{retry_after: Duration.new!(minute: 1)}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(edge))
      assert data["retryAfter"] == "60s"
      decoded = PetstoreClient.ObjectSerializer.deserialize(Jason.encode!(data), "EdgeCases")
      assert PetstoreClient.ObjectSerializer.stringify(decoded.retry_after) == "60s"
    end
  end

  # Integer-backed enum (Priority) must round-trip as a JSON NUMBER, not a
  # quoted string. Priority is `type: integer` with enum [1, 2, 3]; the
  # generated module maps atom -> int via value/1 and int -> atom via
  # from_value/1. Serialize must emit the bare integer (2, never "2") and
  # deserialize must invert it back to the member atom.
  describe "integer-backed enum (Priority) round-trips as a JSON number" do
    test "bhv serializationobject 002 serialize emits the bare integer wire value" do
      # StockItem.priority is typed "Priority", so sanitize routes the atom
      # through Priority.value/1 and emits the int. matrix is omitted (nil)
      # so only the required priority field surfaces.
      item = %PetstoreClient.Models.StockItem{priority: :number_2}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
      assert data["priority"] == 2
      assert is_integer(data["priority"])
      refute data["priority"] == "2"
    end

    test "bhv serializationobject 092 deserialize maps the JSON number back to the member atom" do
      json = ~s({"priority":2})
      item = PetstoreClient.ObjectSerializer.deserialize(json, "StockItem")
      assert %PetstoreClient.Models.StockItem{} = item
      assert item.priority == :number_2
    end

    test "bhv serializationobject 193 an integer outside the declared members is rejected on decode" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(99, "Priority")
      end
    end
  end

  # Non-lowercase string enum (Availability) must round-trip with its wire
  # casing preserved: "Available", "Sold", and the hyphenated "on-hold".
  # The atom names are sanitized (:available / :sold / :on_hold) but value/1
  # restores the exact wire string and from_value/1 inverts it. An unknown
  # wire value is spec drift and must raise.
  describe "non-lowercase string enum (Availability) round-trips with wire casing" do
    test "bhv serializationobject 109 non-lowercase string enum keeps its wire casing on serialize" do
      item = %PetstoreClient.Models.StockItem{priority: :number_1, availability: :available}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
      assert data["availability"] == "Available"
    end

    test "bhv serializationobject 194 serialize restores the hyphenated wire string" do
      item = %PetstoreClient.Models.StockItem{priority: :number_1, availability: :on_hold}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
      assert data["availability"] == "on-hold"
    end

    test "bhv langelixir 071 deserialize maps the wire casing back to the member atom" do
      item =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"priority":1,"availability":"Available"}),
          "StockItem"
        )

      assert item.availability == :available
    end

    test "bhv langelixir 072 convert_to_type inverts each wire value via from_value" do
      assert PetstoreClient.ObjectSerializer.convert_to_type("Available", "Availability") ==
               :available

      assert PetstoreClient.ObjectSerializer.convert_to_type("Sold", "Availability") == :sold

      assert PetstoreClient.ObjectSerializer.convert_to_type("on-hold", "Availability") ==
               :on_hold
    end
  end

  # Scenario 10: a model field typed as a REFERENCED enum component must reject
  # an unknown wire value on deserialize rather than mint an arbitrary atom.
  # StockItem.availability is a $ref to the Availability enum; an out-of-spec
  # value reaches atomize_enum via the field's declared type and raises.
  describe "referenced enum field rejects unknown wire value" do
    test "bhv serializationobject 059 unknown Availability wire value on a model field raises SerializationError" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"priority":1,"availability":"Discontinued"}),
          "StockItem"
        )
      end
    end

    test "bhv models 018 models whose decimal fields hold numerically equal values compare equal" do
      first = PetstoreClient.ObjectSerializer.deserialize(~s({"weightKg":2.5}), "DryFood")
      second = PetstoreClient.ObjectSerializer.deserialize(~s({"weightKg":2.50}), "DryFood")

      assert first == second
      assert %PetstoreClient.Models.DryFood{weight_kg: 2.5} = second
    end

    test "bhv models 021 each member of an integer-backed enum carries its declared number as its value" do
      for {member, number} <- [number_1: 1, number_2: 2, number_3: 3] do
        assert PetstoreClient.Models.Priority.value(member) == number
      end

      assert Enum.map(
               PetstoreClient.Models.Priority.all_values(),
               &PetstoreClient.Models.Priority.value/1
             ) == [1, 2, 3]
    end

    test "bhv serializationobject 093 an integer-backed enum never serializes as a JSON string" do
      item = %PetstoreClient.Models.StockItem{priority: :number_3}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
      assert data["priority"] == 3
      refute is_binary(data["priority"])
    end

    test "bhv serializationobject 119 unknown Priority wire value on a referenced enum field raises" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"priority":99}), "StockItem")
      end
    end
  end

  # StockItem.availability is a $ref to the Availability enum with a default
  # written beside it (an OpenAPI 3.1 sibling keyword): the property starts at
  # that default when the struct is built and when the key is absent on decode,
  # and an explicit value on the wire replaces it.
  describe "a $ref property with a sibling default starts at that default" do
    test "bhv serializationobject 001 building the struct without the property gives the default" do
      item = %PetstoreClient.Models.StockItem{priority: :number_1}
      assert item.availability == :on_hold
    end

    test "bhv serializationobject 050 decoding a payload without the property gives the default" do
      item = PetstoreClient.ObjectSerializer.deserialize(~s({"priority":1}), "StockItem")
      assert item.availability == :on_hold
    end

    test "bhv serializationobject 196 decoding an explicit value replaces the default" do
      item =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"priority":1,"availability":"Sold"}),
          "StockItem"
        )

      assert item.availability == :sold
    end
  end

  # Scenario 7: a nested container property (array-of-array<int>) must
  # deep-round-trip to typed integer leaves, not stop at the outer list.
  # StockItem.matrix is typed "[[integer()]]"; convert_to_type peels each
  # container level so every leaf is a strict integer.
  describe "nested container (array-of-array int) deep round-trips" do
    test "bhv serializationobject 108 deserialize decodes every leaf to a typed integer" do
      json = ~s({"priority":1,"matrix":[[1,2],[3,4,5]]})
      item = PetstoreClient.ObjectSerializer.deserialize(json, "StockItem")
      assert item.matrix == [[1, 2], [3, 4, 5]]
      assert Enum.all?(List.flatten(item.matrix), &is_integer/1)
    end

    test "bhv langelixir 073 serialize re-emits the nested integer grid" do
      item = %PetstoreClient.Models.StockItem{priority: :number_1, matrix: [[7, 8], [9]]}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
      assert data["matrix"] == [[7, 8], [9]]
    end
  end

  # Scenario 4: a double/number-typed field must deserialize from an INTEGRAL
  # JSON value (e.g. {"lat":5}, not 5.0) without crashing. PhotoMetadataLocation
  # lat/lng are typed "float()"; convert_to_type's int->float clause coerces a
  # JSON integer into a float so a server emitting a whole number does not trip
  # the strict primitive guard.
  describe "double field deserializes from an integral JSON value" do
    test "bhv serializationobject 071 an integral JSON value deserializes into a double field" do
      json = ~s({"lat":5,"lng":-8})
      loc = PetstoreClient.ObjectSerializer.deserialize(json, "PhotoMetadataLocation")
      assert %PetstoreClient.Models.PhotoMetadataLocation{} = loc
      assert loc.lat == 5.0
      assert is_float(loc.lat)
      assert loc.lng == -8.0
      assert is_float(loc.lng)
    end
  end

  # Scenario 5: additionalProperties round-trip. An undeclared wire key is
  # captured on deserialize into the struct's additional_properties map and
  # re-emitted at the TOP level on serialize (never nested under an
  # "additionalProperties"/"additional_properties" key). Metadata declares
  # additional_properties/0 == true with a single declared field createdAt.
  describe "additionalProperties round-trip at the top level" do
    test "bhv serializationobject 058 deserialize captures an undeclared key into additional_properties" do
      json = ~s({"createdAt":"2024-01-01T00:00:00Z","region":"eu","weight":"42"})
      meta = PetstoreClient.ObjectSerializer.deserialize(json, "Metadata")
      assert %PetstoreClient.Models.Metadata{} = meta
      assert meta.additional_properties["region"] == "eu"
      assert meta.additional_properties["weight"] == "42"
    end

    test "bhv serialization 112 a password property is masked in the inspect form and sent unchanged on the wire" do
      account = %PetstoreClient.Models.Account{username: "ann", password: "hunter2"}
      refute inspect(account) =~ "hunter2"

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(account))["password"] ==
               "hunter2"
    end

    test "bhv serialization 116 a wire key named after a language keyword is kept exactly on deserialize and serialize" do
      meta = PetstoreClient.ObjectSerializer.deserialize(~s({"end":"x"}), "Metadata")
      assert meta.additional_properties["end"] == "x"
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(meta))["end"] == "x"
    end

    test "bhv misc 290 an undeclared key whose value is a dictionary survives a full serialize and deserialize round trip" do
      meta =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"label":"x","extra_map":{"a":1}}),
          "Freeform"
        )

      back =
        PetstoreClient.ObjectSerializer.deserialize(
          PetstoreClient.ObjectSerializer.serialize(meta),
          "Freeform"
        )

      assert back.additional_properties["extra_map"] == %{"a" => 1}
    end

    test "bhv misc 288 a snake_case input key at the top level of an object is captured as an undeclared extra" do
      meta =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"createdAt":"2024-01-01T00:00:00Z","home_region":"eu"}),
          "Metadata"
        )

      assert meta.additional_properties == %{"home_region" => "eu"}
    end

    test "bhv misc 287 a wire key literally named additional_properties is kept as an undeclared extra" do
      meta =
        PetstoreClient.ObjectSerializer.deserialize(~s({"additional_properties":"x"}), "Metadata")

      assert meta.additional_properties["additional_properties"] == "x"
    end

    test "bhv serializationobject 020 serialize re-emits the extra key at the top level" do
      meta = %PetstoreClient.Models.Metadata{additional_properties: %{"region" => "eu"}}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(meta))
      assert data["region"] == "eu"
      refute Map.has_key?(data, "additionalProperties")
      refute Map.has_key?(data, "additional_properties")
    end

    test "bhv serialization 052 undeclared keys are kept on every element of a list read from the wire" do
      json =
        ~s([{"createdAt":"2024-01-01T00:00:00Z","region":"eu"},{"createdAt":"2024-01-02T00:00:00Z","weight":"heavy"}])

      [first, second] = PetstoreClient.ObjectSerializer.deserialize(json, "[Metadata]")

      assert first.additional_properties == %{"region" => "eu"}
      assert second.additional_properties == %{"weight" => "heavy"}
    end

    test "bhv misc 289 a snake_case input key inside a list element is captured as an undeclared extra" do
      json = ~s([{"createdAt":"2024-01-01T00:00:00Z"},{"home_region":"eu"}])
      [_first, second] = PetstoreClient.ObjectSerializer.deserialize(json, "[Metadata]")
      assert second.additional_properties == %{"home_region" => "eu"}
    end

    test "bhv serialization 053 undeclared keys held by a nested model are written back as keys of that model" do
      meta = %PetstoreClient.Models.Metadata{additional_properties: %{"region" => "eu"}}
      sanitized = PetstoreClient.ObjectSerializer.sanitize_for_serialization(%{"meta" => meta})

      assert sanitized["meta"]["region"] == "eu"
      refute Map.has_key?(sanitized["meta"], "additional_properties")
    end

    test "bhv serializationobject 205 an extra key survives a full deserialize -> serialize round-trip" do
      json = ~s({"region":"eu"})
      meta = PetstoreClient.ObjectSerializer.deserialize(json, "Metadata")
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(meta))
      assert data["region"] == "eu"
      refute Map.has_key?(data, "additional_properties")
    end
  end

  # Scenario 3 (array-of-byte): a format:byte ARRAY field must round-trip
  # through base64 just like a scalar byte field. PetPassport.scans is typed
  # "[binary()]"; each element decodes from base64 on deserialize and re-encodes
  # on serialize, symmetric with the scalar ByteArray path tested above.
  describe "format: byte array field round-trips through base64" do
    test "bhv serializationobject 221 deserialize decodes each base64 scan element to raw bytes" do
      raw_a = <<1, 2, 3>>
      raw_b = <<255, 0, 128>>

      json =
        Jason.encode!(%{"scans" => [Base.encode64(raw_a), Base.encode64(raw_b)]})

      passport = PetstoreClient.ObjectSerializer.deserialize(json, "PetPassport")
      assert %PetstoreClient.Models.PetPassport{} = passport
      assert passport.scans == [raw_a, raw_b]
    end

    test "bhv serializationobject 222 serialize re-encodes each raw scan element to base64" do
      raw = <<10, 20, 30>>
      passport = %PetstoreClient.Models.PetPassport{scans: [raw]}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(passport))
      assert data["scans"] == [Base.encode64(raw)]
    end

    test "bhv serializationobject 026 an array-of-byte field round-trips through base64" do
      raw_a = <<1, 2, 3>>
      raw_b = <<255, 0, 128>>
      passport = %PetstoreClient.Models.PetPassport{scans: [raw_a, raw_b]}
      json = PetstoreClient.ObjectSerializer.serialize(passport)
      assert Jason.decode!(json)["scans"] == [Base.encode64(raw_a), Base.encode64(raw_b)]
      decoded = PetstoreClient.ObjectSerializer.deserialize(json, "PetPassport")
      assert decoded.scans == [raw_a, raw_b]
    end

    test "bhv serializationobject 079 scalar and array byte fields round-trip together" do
      thumb = <<0, 1, 2>>
      scan = <<3, 4, 5>>
      passport = %PetstoreClient.Models.PetPassport{thumbnail: thumb, scans: [scan]}
      json = PetstoreClient.ObjectSerializer.serialize(passport)
      decoded = PetstoreClient.ObjectSerializer.deserialize(json, "PetPassport")
      assert decoded.thumbnail == thumb
      assert decoded.scans == [scan]
    end
  end

  # ── Gap K — discriminator auto-injection on subtype serialize ──

  describe "discriminator auto-injection" do
    test "bhv serializationobject 072 dry subtype serialize auto-emits the discriminator" do
      # The discriminator is an enforced key, so the caller always supplies it
      # and it is the value that reaches the wire.
      dry = %PetstoreClient.Models.DryFood{weight_kg: 2.5, food_type: "dry"}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(dry))
      assert data["foodType"] == "dry"
      assert data["weightKg"] == 2.5
    end

    test "bhv serializationobject 178 wet subtype serialize auto-emits the discriminator" do
      wet = %PetstoreClient.Models.WetFood{volume_ml: 350, food_type: "wet"}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(wet))
      assert data["foodType"] == "wet"
    end

    test "bhv serializationobject 055 deserializing the oneOf parent routes to the subtype by discriminator" do
      # A discriminator-tagged payload deserialized against the parent
      # PetFood oneOf must come back as the concrete DryFood subtype, not
      # the raw map — PetFood.build resolves foodType="dry" to DryFood.
      json = ~s({"foodType":"dry","weightKg":2.5})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
      assert %PetstoreClient.Models.DryFood{} = result
      assert result.weight_kg == 2.5
    end

    # Gap AU-residual: a PetFood payload missing the `foodType` discriminator
    # property MUST raise rather than wrap the raw map in a union container.
    # python/php wrap (silent contract violation); the other 10 (elixir among
    # them) throw. Canonical = throw. GREEN in elixir — PetFood.build raises
    # SerializationError ("Missing discriminator 'foodType' for PetFood") when
    # the discriminator value is absent, before any subtype can be resolved.
    test "bhv serializationobject 085 Gap AU-resid: missing discriminator on PetFood raises" do
      json = ~s({"weightKg":5.0})

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
      end
    end
  end

  # ── Gap #13 — null fields omitted on serialize ──

  describe "model copy and null omission" do
    test "bhv serializationobject 209 a copy replaces the given fields and leaves the original unchanged" do
      original = %PetstoreClient.Models.Category{id: 1, name: "Dogs"}
      renamed = %{original | name: "Cats"}

      assert renamed.id == 1
      assert renamed.name == "Cats"
      assert original.name == "Dogs"
    end

    test "bhv serializationobject 202 a null field is omitted on serialize while the non-null fields are kept" do
      category = %PetstoreClient.Models.Category{id: nil, name: "Dogs"}
      assert PetstoreClient.ObjectSerializer.serialize(category) == ~s({"name":"Dogs"})
    end
  end

  describe "nil discard on serialize" do
    test "bhv serializationobject 023 omits model fields that are nil" do
      # Category's id is optional; left nil it must be dropped from the
      # payload rather than emitted as "id": null.
      category = %PetstoreClient.Models.Category{id: nil, name: "Dogs"}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(category))
      refute Map.has_key?(data, "id")
      assert data["name"] == "Dogs"
    end
  end

  # type:number (no format) field must serialize as an UNQUOTED JSON number,
  # never a quoted string. Pet.weightKg is `type: number` with no `format`;
  # the Elixir model types it as a native `float()`, so sanitize emits the bare
  # value and Jason encodes `1.5` (not "1.5"). Cross-SDK parity regression: the
  # python/node SDKs modelled this as an arbitrary-precision Decimal and emitted
  # a quoted string, diverging from the spec's `type: number`. This SDK is
  # correct because it carries the value as a plain float through the wire.
  describe "type:number field serializes as an unquoted JSON number" do
    test "bhv serializationobject 171 weightKg set to 1.5 emits a bare JSON number, not a quoted string" do
      pet = %PetstoreClient.Models.Pet{
        name: "Rex",
        photo_urls: ["http://example.com/rex.jpg"],
        weight_kg: 1.5
      }

      json = PetstoreClient.ObjectSerializer.serialize(pet)

      # Raw wire form: unquoted number, never the quoted-string spelling.
      assert String.contains?(json, "\"weightKg\":1.5"),
             "weightKg must be an unquoted number: #{json}"

      refute String.contains?(json, "\"weightKg\":\"1.5\""),
             "weightKg must NOT be a quoted string: #{json}"

      # Decoded back, the value is a JSON number (float), not a string.
      data = Jason.decode!(json)
      assert data["weightKg"] == 1.5
      assert is_float(data["weightKg"])
    end

    test "bhv serializationobject 177 weightKg survives a serialize -> deserialize round-trip as a number" do
      pet = %PetstoreClient.Models.Pet{
        name: "Rex",
        photo_urls: ["http://example.com/rex.jpg"],
        weight_kg: 1.5
      }

      json = PetstoreClient.ObjectSerializer.serialize(pet)
      decoded = PetstoreClient.ObjectSerializer.deserialize(json, "Pet")

      assert %PetstoreClient.Models.Pet{} = decoded
      assert decoded.weight_kg == 1.5
      assert is_float(decoded.weight_kg)
    end
  end

  describe "oneOf/anyOf no-match" do
    test "bhv serializationobject 128 resolve_one_of returns the first matching variant" do
      candidates = [
        fn _ -> raise "variant A does not match" end,
        fn data -> {:matched, data} end
      ]

      result = PetstoreClient.ObjectSerializer.resolve_one_of(%{"k" => "v"}, candidates)
      assert result == {:matched, %{"k" => "v"}}
    end

    test "bhv unions 046 when a payload matches several anyOf variants each matched value is kept and a non-matching one is absent" do
      data = %{"k" => "v"}

      candidates = [
        fn d -> Map.put(d, "a", true) end,
        fn _ -> raise "variant B does not match" end,
        fn d -> Map.put(d, "c", true) end
      ]

      assert {:ok, %PetstoreClient.AnyOfComposite{instances: instances}} =
               PetstoreClient.ObjectSerializer.match_any_of(data, candidates)

      assert instances == [%{"k" => "v", "a" => true}, %{"k" => "v", "c" => true}]
    end

    test "bhv misc 291 when a payload matches more than one variant the first variant declared is resolved" do
      candidates = [
        fn data -> {:first, data} end,
        fn data -> {:second, data} end
      ]

      assert PetstoreClient.ObjectSerializer.resolve_one_of(%{"k" => "v"}, candidates) ==
               {:first, %{"k" => "v"}}
    end

    test "bhv serializationobject 129 resolve_one_of raises when no variant matches" do
      # A payload matching none of the declared variants is a contract violation
      # and must fail loudly rather than be silently returned as nil.
      candidates = [
        fn _ -> raise "variant A does not match" end,
        fn _ -> raise "variant B does not match" end
      ]

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.resolve_one_of(%{"unexpected" => true}, candidates)
      end
    end

    test "bhv serializationobject 127 resolve_any_of raises when no variant matches" do
      candidates = [fn _ -> raise "no match" end]

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.resolve_any_of(%{}, candidates)
      end
    end

    test "bhv langelixir 074 match_any_of reports no match without raising" do
      candidates = [fn _ -> raise "no match" end]
      assert PetstoreClient.ObjectSerializer.match_any_of(%{}, candidates) == :no_match
    end
  end

  # A wrong primitive type, and a malformed date, date-time, time or duration,
  # is a SerializationError. None of them is passed through as the raw value.
  describe "wire-shape failures raise SerializationError" do
    test "bhv serializationobject 180 wrong primitive type throws SerializationException" do
      for {value, type} <- [
            {42, "String"},
            {"42", "Integer"},
            {"4.2", "Float"},
            {"true", "Boolean"},
            {"not-a-list", "[String]"}
          ] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(value, type)
        end
      end
    end

    test "bhv serialization 045 a malformed time or duration string is refused with a serialization error" do
      for {value, type} <- [
            {"not-a-date", "Date"},
            {"2024-13-45", "Date.t()"},
            {"not-a-date-time", "DateTime"},
            {"2024-01-01", "DateTime.t()"},
            {"25:99:00", "Time"},
            {"PT1H", "Duration"},
            {"3600", "Duration.t()"}
          ] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(value, type)
        end
      end
    end
  end

  # ── canonical serde behaviours (cross-SDK) ──
  #
  # A bare JSON null body decodes to nil, and the 1000-deep JSON nesting cap
  # rejects an over-deep payload. Invalid base64 on a format:byte field is
  # covered above; a non-finite float is not representable on the BEAM (Elixir
  # floats are always finite), so NaN/Infinity-on-encode does not apply here.
  describe "canonical serde behaviours" do
    test "bhv serializationobject 067 deserializes a literal null body to nil" do
      assert PetstoreClient.ObjectSerializer.deserialize("null", "Category") == nil
    end

    test "bhv serializationobject 051 decodes a payload within the depth cap but rejects one past it" do
      within = String.duplicate("[", 600) <> String.duplicate("]", 600)
      assert PetstoreClient.ObjectSerializer.deserialize(within, "Object") != nil

      beyond = String.duplicate("[", 1500) <> String.duplicate("]", 1500)

      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(beyond, "Object")
        end

      assert err.message ==
               "Failed to deserialize JSON: JSON nesting depth 1500 exceeds limit 1000"
    end

    test "bhv serializationobject 004 a payload that is not JSON raises with the parser's detail" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize("{not json", "Object")
        end

      assert err.message =~ "Failed to deserialize JSON: "
    end

    test "bhv serializationobject 200 a serialize failure carries the canonical prefix and names the detail" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.serialize(%{"bytes" => <<255>>})
        end

      assert "Failed to serialize object to JSON: " <> detail = err.message
      assert detail != ""
    end

    test "bhv serialization 130 a failed serialize reports its detail under the canonical serialize message prefix" do
      err =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.serialize(%{"bytes" => <<255>>})
        end

      assert "Failed to serialize object to JSON: " <> detail = err.message
      assert detail != ""

      assert_raise PetstoreClient.Errors.SerializationError,
                   ~r/^Failed to serialize object to JSON/,
                   fn ->
                     PetstoreClient.ObjectSerializer.serialize(self())
                   end
    end
  end

  describe "fixture rows every SDK pins (EdgeCases, Order, Availability, Pet)" do
    test "bhv serializationobject 208 hostile Availability member wire strings are kept exactly through serialize and decode" do
      for {atom, wire} <- [oclock: "o'clock", a_b: "a\\b", eq: "$eq", x: "\#{x}"] do
        item = %PetstoreClient.Models.StockItem{priority: :number_1, availability: atom}
        data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
        assert data["availability"] == wire

        decoded =
          PetstoreClient.ObjectSerializer.deserialize(
            Jason.encode!(%{"priority" => 1, "availability" => wire}),
            "StockItem"
          )

        assert decoded.availability == atom
      end
    end

    test "bhv serializationobject 163 EdgeCases.cutoff (format: time) keeps its milliseconds on the wire and decodes back" do
      edge = %PetstoreClient.Models.EdgeCases{cutoff: ~T[10:30:00.123456]}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(edge))
      assert data["cutoff"] == "10:30:00.123"

      whole = %PetstoreClient.Models.EdgeCases{cutoff: ~T[10:30:00]}

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(whole))["cutoff"] ==
               "10:30:00"

      decoded =
        PetstoreClient.ObjectSerializer.deserialize(~s({"cutoff":"10:30:00.123"}), "EdgeCases")

      assert Time.compare(decoded.cutoff, ~T[10:30:00.123]) == :eq
    end

    test "bhv serializationobject 052 an undeclared key on a non-strict model is ignored and the declared fields survive" do
      category =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"id":7,"name":"cats","unexpected":"x"}),
          "Category"
        )

      assert %PetstoreClient.Models.Category{id: 7, name: "cats"} = category

      pet =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"name":"Rex","photoUrls":[],"unexpected":{"a":1}}),
          "Pet"
        )

      assert pet.name == "Rex"
    end

    test "bhv serializationobject 016 a uuid property is written lowercase and decoded from uppercase" do
      upper = "E621E1F8-C36C-495A-93FC-0C247A3E6E5F"
      lower = String.downcase(upper)

      order = %PetstoreClient.Models.Order{tracking_id: upper}

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(order))["trackingId"] ==
               lower

      decoded =
        PetstoreClient.ObjectSerializer.deserialize(
          Jason.encode!(%{"trackingId" => upper}),
          "Order"
        )

      assert decoded.tracking_id == lower

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"trackingId":"not-a-uuid"}), "Order")
      end
    end

    test "bhv serializationobject 103 malformed UUID string raises SerializationError on decode" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"trackingId":"not-a-uuid"}), "Order")
      end
    end

    test "bhv serialization 064 a collection of unique values is written as a JSON array of its members" do
      pet = %PetstoreClient.Models.Pet{
        name: "Rex",
        photo_urls: MapSet.new(["http://example.com/rex.jpg"])
      }

      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(pet))

      assert data["photoUrls"] == ["http://example.com/rex.jpg"]
    end

    test "bhv serializationobject 012 the prefixItems array Pet.location keeps its mixed items in order" do
      pet = %PetstoreClient.Models.Pet{
        name: "Rex",
        photo_urls: MapSet.new(),
        location: [1.5, 2.5, "label"]
      }

      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(pet))
      assert data["location"] == [1.5, 2.5, "label"]

      decoded =
        PetstoreClient.ObjectSerializer.deserialize(
          Jason.encode!(%{"name" => "Rex", "photoUrls" => [], "location" => [1.5, 2.5, "label"]}),
          "Pet"
        )

      assert decoded.location == [1.5, 2.5, "label"]
    end

    test "bhv models 700 a type array of scalars decodes each type into its union and writes it back" do
      text =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"level":"high","inlineLevel":3}),
          "Reading"
        )

      assert PetstoreClient.Models.ReadingLevel.actual_instance(text.level) == "high"
      assert PetstoreClient.Models.ReadingInlineLevel.actual_instance(text.inline_level) == 3
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(text))["level"] == "high"

      number = PetstoreClient.ObjectSerializer.deserialize(~s({"level":7}), "Reading")
      assert PetstoreClient.Models.ReadingLevel.actual_instance(number.level) == 7
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(number))["level"] == 7
    end

    test "bhv models 701 a type array of array and object decodes both shapes and writes them back" do
      list =
        PetstoreClient.ObjectSerializer.deserialize(~s({"level":1,"shape":["a","b"]}), "Reading")

      assert PetstoreClient.Models.ReadingShape.actual_instance(list.shape) == ["a", "b"]
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(list))["shape"] == ["a", "b"]

      map =
        PetstoreClient.ObjectSerializer.deserialize(~s({"level":1,"shape":{"k":"v"}}), "Reading")

      assert PetstoreClient.Models.ReadingShape.actual_instance(map.shape) == %{"k" => "v"}

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(map))["shape"] == %{
               "k" => "v"
             }
    end

    test "bhv unions 700 a missing or unlisted discriminator value decodes as the defaultMapping variant" do
      unlisted =
        PetstoreClient.ObjectSerializer.deserialize(~s({"kind":"postcard","pages":2}), "Parcel")

      assert %PetstoreClient.Models.Letter{pages: 2} = unlisted

      assert %PetstoreClient.Models.Letter{} =
               PetstoreClient.ObjectSerializer.deserialize(~s({"pages":3}), "Parcel")

      assert %PetstoreClient.Models.Packet{} =
               PetstoreClient.ObjectSerializer.deserialize(
                 ~s({"kind":"packet","weightKg":1.5}),
                 "Parcel"
               )
    end

    test "bhv models 705 the properties of then and else are optional properties and the condition is not enforced" do
      shipment =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"kind":"domestic","customsCode":"C2","postcode":"2000"}),
          "Shipment"
        )

      assert shipment.customs_code == "C2"
      assert shipment.postcode == "2000"

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(shipment))["customsCode"] ==
               "C2"
    end

    test "bhv models 703 the validation-only JSON Schema keywords are not enforced" do
      audit =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"tags":["a","b"],"score":-5,"payload":"not json"}),
          "Audit"
        )

      assert audit.tags == ["a", "b"]
      assert audit.score == -5
      assert audit.payload == "not json"
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(audit))["score"] == -5
    end

    test "bhv models 702 a property of type null accepts null" do
      reading =
        PetstoreClient.ObjectSerializer.deserialize(~s({"level":1,"nothing":null}), "Reading")

      assert reading.nothing == nil
    end

    test "bhv serializationobject 117 a digit-leading and a keyword-named property keep their wire keys" do
      edge = %PetstoreClient.Models.EdgeCases{
        n2fa: true,
        class: "c",
        return: "r",
        _and: true,
        _or: false,
        _not: true
      }

      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(edge))

      assert data["2fa"] == true
      assert data["class"] == "c"
      assert data["return"] == "r"
      assert data["and"] == true
      assert data["or"] == false
      assert data["not"] == true

      decoded =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"2fa":true,"class":"c","return":"r","and":true,"or":false,"not":true,"null":"n","true":true,"false":false}),
          "EdgeCases"
        )

      assert decoded.n2fa == true
      assert decoded.class == "c"
      assert decoded.return == "r"
      assert decoded._and == true
      assert decoded._or == false
      assert decoded._not == true
      assert decoded.null == "n"
      assert decoded._true == true
      assert decoded._false == false
    end

    test "bhv serialization 050 a property whose name begins with a digit reads and writes under its exact wire name" do
      edge = PetstoreClient.ObjectSerializer.deserialize(~s({"2fa":true}), "EdgeCases")
      assert edge.n2fa == true

      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(edge))
      assert data["2fa"] == true
      refute Map.has_key?(data, "n2fa")
    end

    test "bhv serialization 054 a value in a free-form field keeps its JSON type" do
      kept = PetstoreClient.ObjectSerializer.deserialize(~s({"freeFormAny":"42"}), "EdgeCases")
      assert kept.free_form_any == "42"

      cleared = PetstoreClient.ObjectSerializer.deserialize(~s({"freeFormAny":null}), "EdgeCases")
      assert cleared.free_form_any == nil
    end

    test "bhv serializationobject 104 the Error and Result schemas round-trip through their models" do
      error = PetstoreClient.ObjectSerializer.deserialize(~s({"code":1,"message":"m"}), "Error")
      assert %PetstoreClient.Models.Error{code: 1, message: "m"} = error

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(error)) == %{
               "code" => 1,
               "message" => "m"
             }

      result = PetstoreClient.ObjectSerializer.deserialize(~s({"ok":true}), "Result")
      assert %PetstoreClient.Models.Result{ok: true} = result
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(result)) == %{"ok" => true}
    end

    test "bhv serializationobject 115 PetPassport.biometricChip (contentEncoding base64) round-trips as bytes" do
      chip = <<1, 2, 3, 255>>
      passport = %PetstoreClient.Models.PetPassport{biometric_chip: chip}

      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(passport))
      assert data["biometricChip"] == Base.encode64(chip)

      decoded =
        PetstoreClient.ObjectSerializer.deserialize(
          Jason.encode!(%{"biometricChip" => Base.encode64(chip)}),
          "PetPassport"
        )

      assert decoded.biometric_chip == chip
    end

    test "bhv serializationobject 006 a duplicate object key resolves to the last value, even when the first has the wrong type" do
      pet =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"name":"a","name":"b","photoUrls":[]}),
          "Pet"
        )

      assert pet.name == "b"

      retyped =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"name":5,"name":"b","photoUrls":[]}),
          "Pet"
        )

      assert retyped.name == "b"
    end

    test "bhv serializationobject 074 EdgeCases.slug accepts a value matching its pattern" do
      edge = PetstoreClient.ObjectSerializer.deserialize(~s({"slug":"12/ab"}), "EdgeCases")
      assert edge.slug == "12/ab"
    end

    test "bhv serializationobject 010 a nickname longer than its declared maximum still decodes and round-trips" do
      json = ~s({"name":"n","photoUrls":[],"nickname":"ZZZZZZZZZZ"})
      decoded = PetstoreClient.ObjectSerializer.deserialize(json, "Pet")

      assert decoded.nickname == "ZZZZZZZZZZ"

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(decoded))["nickname"] ==
               "ZZZZZZZZZZ"
    end

    test "bhv serializationobject 032 slug, nickname and quantity decode as given" do
      edge = PetstoreClient.ObjectSerializer.deserialize(~s({"slug":"NOT a slug!"}), "EdgeCases")
      assert edge.slug == "NOT a slug!"

      pet =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"name":"n","photoUrls":[],"nickname":"ZZZZZZZZZZ"}),
          "Pet"
        )

      assert pet.nickname == "ZZZZZZZZZZ"

      order = PetstoreClient.ObjectSerializer.deserialize(~s({"quantity":500}), "Order")
      assert order.quantity == 500
    end

    test "bhv serializationobject 003 a date-time without an offset is rejected whatever the host zone" do
      for value <- ["2024-01-01T10:00:00", "2024-01-01T10:00:00.123", "2024-01-01T10:00"] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(value, "DateTime")
        end

        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            Jason.encode!(%{"expiresAt" => value}),
            "EdgeCases"
          )
        end
      end
    end

    test "bhv serializationobject 124 U+2028 and U+2029 are written literally and only quote, backslash and controls are escaped" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"k" => "a\u2028b\u2029c\"d\\e\nf"})

      assert json =~ "a\u2028b\u2029c"
      refute json =~ "\\u2028"
      refute json =~ "\\u2029"
      assert json =~ ~S(c\"d\\e\nf)
    end

    test "bhv serializationobject 223 a protobuf duration decodes within its bound and is rejected beyond it" do
      one_hour = PetstoreClient.ObjectSerializer.convert_to_type("3600s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(one_hour) == "3600s"

      for ok <- ["315576000000s", "-315576000000s"] do
        assert %Duration{} = PetstoreClient.ObjectSerializer.convert_to_type(ok, "Duration")
      end

      for bad <- ["315576000001s", "-315576000001s"] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(bad, "Duration")
        end
      end
    end

    test "bhv serialization 002 the Separator enum members round-trip through their wire strings" do
      for {atom, wire} <- [space_1: " ", value_0040_0040: "@@", a_b: "a-b", a_b_2: "a_b"] do
        assert PetstoreClient.Models.Separator.value(atom) == wire
        assert PetstoreClient.Models.Separator.from_value(wire) == atom

        edge = %PetstoreClient.Models.EdgeCases{separator: atom}
        data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(edge))
        assert data["separator"] == wire

        decoded =
          PetstoreClient.ObjectSerializer.deserialize(
            Jason.encode!(%{"separator" => wire}),
            "EdgeCases"
          )

        assert decoded.separator == atom
      end
    end
  end

  describe "inline enum modules" do
    test "bhv serialization 001 the text form of an enum member is exactly its declared wire value" do
      phase = PetstoreClient.Models.EdgeCases.PhaseEnum
      assert phase.value(:on_hold) == "on-hold"
      assert phase.value(:out_of_stock) == "OUT_OF_STOCK"
    end

    test "bhv langelixir 075 Defaults.ModeEnum exposes its members" do
      mode = PetstoreClient.Models.Defaults.ModeEnum
      assert mode.all_values() == [:low, :medium, :high]
      assert mode.value(:high) == "high"
      assert mode.from_value("nope") == {:error, "nope"}
    end

    test "bhv serializationobject 022 EdgeCases.PhaseEnum maps non-identifier wire values" do
      phase = PetstoreClient.Models.EdgeCases.PhaseEnum
      assert phase.value(:on_hold) == "on-hold"
      assert phase.from_value("OUT_OF_STOCK") == :out_of_stock
      assert phase.from_value("x") == {:error, "x"}

      decoded =
        PetstoreClient.ObjectSerializer.deserialize(~s({"phase":"on-hold"}), "EdgeCases")

      assert decoded.phase == :on_hold
    end

    test "bhv serialization 004 Order.StatusEnum exposes its members and still decodes the field" do
      status = PetstoreClient.Models.Order.StatusEnum
      assert status.all_values() == [:placed, :approved, :delivered]
      assert status.value(:placed) == "placed"
      assert status.from_value("approved") == :approved
      assert status.from_value("bogus") == {:error, "bogus"}

      decoded = PetstoreClient.ObjectSerializer.deserialize(~s({"status":"delivered"}), "Order")
      assert decoded.status == :delivered
    end

    test "bhv langelixir 076 Pet.StatusEnum and PetWithOwner.StatusEnum expose their members" do
      for mod <- [
            PetstoreClient.Models.Pet.StatusEnum,
            PetstoreClient.Models.PetWithOwner.StatusEnum
          ] do
        assert mod.all_values() == [:available, :pending, :sold]
        assert mod.value(:pending) == "pending"
        assert mod.from_value("sold") == :sold
        assert mod.from_value("banana") == {:error, "banana"}
      end
    end
  end

  # F316: building a model never validates. A value the schema would refuse (a
  # wrong type, an atom outside an enum) builds fine; the unknown enum string
  # fails loudly, and only when it is decoded.
  describe "constructing a model does not validate, decoding does" do
    test "bhv serializationobject 030 wrong-typed and out-of-range values build without raising" do
      assert %PetstoreClient.Models.Order{
               id: "not a number",
               quantity: :many,
               status: :no_such_member
             } =
               %PetstoreClient.Models.Order{
                 id: "not a number",
                 quantity: :many,
                 status: :no_such_member
               }

      assert %PetstoreClient.Models.StockItem{priority: 99, availability: "no-such-member"} =
               %PetstoreClient.Models.StockItem{priority: 99, availability: "no-such-member"}

      assert %PetstoreClient.Models.Pet{name: 7, photo_urls: "not a list"} =
               %PetstoreClient.Models.Pet{name: 7, photo_urls: "not a list"}
    end

    test "bhv serializationobject 029 building a model never validates the values it is given" do
      category = %PetstoreClient.Models.Category{id: "not a number", name: 42}
      assert category.id == "not a number"
      assert category.name == 42
    end

    test "bhv serializationobject 191 an int64 above 2^53 keeps every digit when decoded" do
      assert PetstoreClient.ObjectSerializer.deserialize("9007199254740993", "Integer") ==
               9_007_199_254_740_993
    end

    test "bhv serializationobject 192 an unknown enum string fails when it is decoded" do
      error =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"status":"no-such-member"}), "Order")
        end

      assert Exception.message(error) =~ "no-such-member"
    end

    test "bhv langelixir 077 a wrong-typed property fails when it is decoded" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"id":"not a number"}), "Order")
      end
    end
  end

  describe "discriminator is an enforced key" do
    test "bhv langelixir 078 building a subtype without the discriminator raises" do
      error =
        assert_raise ArgumentError, fn ->
          Code.eval_string("%PetstoreClient.Models.DryFood{weight_kg: 1.0}")
        end

      assert Exception.message(error) =~ ":food_type"
    end
  end

  describe "strict models (unevaluatedProperties:false)" do
    test "bhv serializationobject 154 an undeclared key raises SerializationError naming the key" do
      error =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"id":1,"extra":true}), "StrictTag")
        end

      assert Exception.message(error) =~ "extra"
    end

    test "bhv serializationobject 047 declared keys decode into the fields of the model" do
      decoded = PetstoreClient.ObjectSerializer.deserialize(~s({"id":1,"name":"a"}), "StrictTag")
      assert decoded.id == 1
      assert decoded.name == "a"
    end

    test "bhv misc 116 an int32 value accepts its bounds and refuses overflow and fractions" do
      decoded =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"a":2147483647,"b":-2147483648}),
          "Counters"
        )

      assert decoded.additional_properties == %{"a" => 2_147_483_647, "b" => -2_147_483_648}

      for wire <- [~s({"a":2147483648}), ~s({"a":-2147483649}), ~s({"a":1.5})] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(wire, "Counters")
        end
      end
    end

    test "bhv misc 103 rejecting undeclared keys on one strict model leaves other models ignoring them" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"rogue":"x"}), "StrictTag")
      end

      assert %PetstoreClient.Models.Category{} =
               PetstoreClient.ObjectSerializer.deserialize(~s({"rogue":"x"}), "Category")
    end

    test "bhv serialization 051 the model exposes no public from_map_strict" do
      refute function_exported?(PetstoreClient.Models.StrictTag, :from_map_strict, 1)
      assert PetstoreClient.Models.StrictTag.strict_properties?()
    end
  end

  describe "wire values of scalars, collections and temporal fields" do
    test "bhv serialization 020 a field the caller leaves unset is written with its schema default" do
      data =
        Jason.decode!(
          PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Defaults{})
        )

      assert data["retries"] == 3
      assert data["label"] == "untitled"
      assert data["ceiling"] == 9_000_000_000
    end

    test "bhv serialization 022 a top-level JSON scalar decodes to a value of its own type" do
      assert PetstoreClient.ObjectSerializer.deserialize("5", "Integer") == 5
      assert PetstoreClient.ObjectSerializer.deserialize("2.5", "Float") == 2.5
      assert PetstoreClient.ObjectSerializer.deserialize("true", "Boolean") == true
      assert PetstoreClient.ObjectSerializer.deserialize(~s("abc"), "String.t()") == "abc"
    end

    test "bhv serialization 024 brackets inside JSON strings never count toward the nesting depth limit" do
      text = String.duplicate("[", 1500)

      decoded =
        PetstoreClient.ObjectSerializer.deserialize(Jason.encode!(%{"note" => text}), "Object")

      assert decoded["note"] == text
    end

    test "bhv serialization 025 typed leaves nested in a list of models decode to their typed values" do
      [order] =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s([{"status":"approved","quantity":2}]),
          "[Order]"
        )

      assert %PetstoreClient.Models.Order{status: :approved, quantity: 2} = order
    end

    test "bhv serialization 026 a JSON object decodes to a map of typed values and an empty object to an empty map" do
      assert PetstoreClient.ObjectSerializer.deserialize("{}", "%{String.t() => integer()}") ==
               %{}

      assert PetstoreClient.ObjectSerializer.deserialize(
               ~s({"a":1}),
               "%{String.t() => integer()}"
             ) == %{"a" => 1}
    end

    test "bhv serialization 027 an empty JSON array decodes to an empty collection, distinct from an absent value" do
      assert PetstoreClient.ObjectSerializer.deserialize("[]", "[integer()]") == []

      pet = PetstoreClient.ObjectSerializer.deserialize(~s({"name":"n","photoUrls":[]}), "Pet")
      assert Enum.to_list(pet.photo_urls) == []

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"name":"n"}), "Pet")
      end
    end

    test "bhv serialization 029 a JSON string or boolean where an integer or boolean field is due is refused" do
      for json <- [~s({"quantity":"7"}), ~s({"complete":"true"})] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "Order")
        end
      end
    end

    test "bhv serialization 030 a date-time field refuses a JSON number, boolean or array" do
      for value <- [5, true, ["2024-01-01T00:00:00Z"]] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            Jason.encode!(%{"createdAt" => value}),
            "Metadata"
          )
        end
      end
    end

    test "bhv serialization 131 an integer with no format is 64-bit" do
      ledger =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"entryId":3000000000,"entryIds":[4000000000]}),
          "Ledger"
        )

      assert ledger.entry_id == 3_000_000_000
      assert ledger.entry_ids == [4_000_000_000]
    end

    test "bhv serialization 031 a whole number at the top of each integer range decodes exactly" do
      order =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"quantity":2147483647,"id":9223372036854775807}),
          "Order"
        )

      assert order.quantity == 2_147_483_647
      assert order.id == 9_223_372_036_854_775_807

      low = PetstoreClient.ObjectSerializer.deserialize(~s({"quantity":-2147483648}), "Order")
      assert low.quantity == -2_147_483_648
    end

    test "bhv serialization 032 an integer field refuses a number with a fraction or an exponent even when whole" do
      for number <- ["1.0", "1e2"] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"quantity":#{number}}), "Order")
        end
      end
    end

    test "bhv serialization 034 a floating-point field decodes whole and fractional JSON numbers to their values" do
      assert PetstoreClient.ObjectSerializer.deserialize("[-1.5, 3, 0.25]", "[float()]") == [
               -1.5,
               3.0,
               0.25
             ]
    end

    test "bhv serialization 035 the NaN and Infinity literals are refused when a payload is decoded" do
      for literal <- ["NaN", "Infinity", "-Infinity"] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(literal, "float()")
        end
      end
    end

    test "bhv serialization 038 a date-time finer than a millisecond is truncated and never rounded up" do
      assert PetstoreClient.ObjectSerializer.stringify(~U[2020-01-02 03:04:05.9999Z]) ==
               "2020-01-02T03:04:05.999+00:00"
    end

    test "bhv serialization 039 date-times in any RFC 3339 spelling are read to the same instant" do
      texts = ["2024-01-01T12:30:45Z", "2024-01-01T13:30:45+01:00", "2024-01-01T12:30:45.000000Z"]

      instants =
        Enum.map(
          texts,
          &DateTime.to_unix(PetstoreClient.ObjectSerializer.convert_to_type(&1, "DateTime.t()"))
        )

      assert length(Enum.uniq(instants)) == 1
    end

    test "bhv serialization 042 a date-only or time string is passed through exactly as it was given" do
      for text <- ["2024-01-02", "10:30:00.5", "2024-1-2"] do
        assert PetstoreClient.ObjectSerializer.stringify(text) == text
      end
    end

    test "bhv serialization 043 a time of day is written as its clock time and never as a date-time" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[09:00:00]) == "09:00:00"

      assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(~T[09:00:00]) ==
               "09:00:00"
    end

    test "bhv serialization 046 a duration's fraction is written in the shortest group of digits that holds it" do
      assert PetstoreClient.ObjectSerializer.stringify(Duration.new!(microsecond: {500_000, 6})) ==
               "0.500s"

      assert PetstoreClient.ObjectSerializer.stringify(Duration.new!(microsecond: {1, 6})) ==
               "0.000001s"
    end

    test "bhv serialization 047 a duration beyond a 64-bit nanosecond count is written and read back without overflow" do
      max = Duration.new!(second: 315_576_000_000)
      assert PetstoreClient.ObjectSerializer.stringify(max) == "315576000000s"

      parsed = PetstoreClient.ObjectSerializer.convert_to_type("315576000000s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(parsed) == "315576000000s"

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("315576000001s", "Duration")
      end
    end

    test "bhv serialization 048 a duration written as a header or on its own is its protobuf-JSON seconds string" do
      minute = Duration.new!(minute: 1)
      assert PetstoreClient.ObjectSerializer.stringify(minute) == "60s"
      assert PetstoreClient.ObjectSerializer.to_header_value(minute) == "60s"
      assert PetstoreClient.ObjectSerializer.to_query_value(minute) == "60s"
    end
  end

  describe "numbers" do
    test "bhv serialization 036 a whole-number float is written with a decimal point" do
      assert PetstoreClient.ObjectSerializer.serialize(1.0) == "1.0"
    end
  end

  describe "serialized text" do
    test "bhv serialization 021 values with equal content compare equal and hash alike" do
      first = %PetstoreClient.Models.Metadata{created_at: "2024-01-01T00:00:00+00:00"}
      second = %PetstoreClient.Models.Metadata{created_at: "2024-01-01T00:00:00+00:00"}
      other = %PetstoreClient.Models.Metadata{created_at: "2025-01-01T00:00:00+00:00"}

      assert first == second
      assert :erlang.phash2(first) == :erlang.phash2(second)
      refute first == other
    end

    test "bhv serialization 023 a payload that is not well-formed JSON fails with the SerializationError" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{\"id\": 1} trailing", "Category")
      end
    end

    test "bhv serialization 061 slash, angle brackets and ampersand are written literally" do
      assert PetstoreClient.ObjectSerializer.serialize("a/b<c>&d") == ~s("a/b<c>&d")
    end
  end

  describe "native value formats" do
    defp native_values(json),
      do: PetstoreClient.ObjectSerializer.deserialize(json, "NativeValues")

    test "bhv serializationobject 403 a duration field is the native Duration" do
      assert %Duration{} = native_values(~s({"wait":"3600s"})).wait
      assert native_values(~s({"wait":"3600s"})).wait.second == 3600
    end

    test "bhv serializationobject 404 a duration keeps every microsecond and truncates the rest toward zero" do
      assert native_values(~s({"wait":"1.123456789s"})).wait.microsecond == {123_456, 6}
      assert native_values(~s({"wait":"-1.123456789s"})).wait.microsecond == {-123_456, 6}
    end

    test "bhv serializationobject 405 an ipv4 field is the native address tuple and round-trips" do
      values = native_values(~s({"address4":"192.0.2.1"}))

      assert values.address4 == {192, 0, 2, 1}
      assert PetstoreClient.ObjectSerializer.serialize(values) == ~s({"address4":"192.0.2.1"})
    end

    test "bhv serializationobject 406 an ipv6 field is written in the canonical form" do
      for {given, expected} <- [
            {"2001:0DB8:0:0:0:0:0:1", "2001:db8::1"},
            {"2001:db8::1", "2001:db8::1"},
            {"::1", "::1"},
            {"2001:db8:0:1:1:1:1:1", "2001:db8:0:1:1:1:1:1"}
          ] do
        values = native_values(~s({"address6":"#{given}"}))

        assert tuple_size(values.address6) == 8
        assert PetstoreClient.ObjectSerializer.serialize(values) == ~s({"address6":"#{expected}"})
      end
    end

    test "bhv serializationobject 407 a malformed address fails with the serialization error" do
      for {field, text} <- [
            {"address4", "01.2.3.4"},
            {"address4", "192.0.2.1/24"},
            {"address4", " 192.0.2.1"},
            {"address4", "[::1]"},
            {"address4", "2001:db8::1"},
            {"address6", "fe80::1%eth0"},
            {"address6", "[::1]"},
            {"address6", "2001:db8::/64"},
            {"address6", " ::1"},
            {"address6", "192.0.2.1"}
          ] do
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          native_values(~s({"#{field}":"#{text}"}))
        end
      end
    end

    test "bhv serializationobject 408 every absolute URI of the corpus round-trips byte for byte" do
      for text <- [
            "https://example.com",
            "HTTP://EXAMPLE.com:80/a%2fb?x=1&x=2#frag",
            "mailto:a@b.c",
            "urn:isbn:0451450523",
            "https://example.com/[x]?q='a'",
            "https://example.com?",
            "https://example.com/%7euser",
            "https://[2001:db8::1]:8443/"
          ] do
        json = Jason.encode!(%{"homepage" => text})

        assert PetstoreClient.ObjectSerializer.serialize(native_values(json)) == json
      end
    end

    test "bhv serializationobject 409 a hostname and an email are kept as given" do
      json = ~s({"host":"not a host!","contact":"x@"})

      assert PetstoreClient.ObjectSerializer.serialize(native_values(json)) == json
    end

    test "bhv serializationobject 410 a number keeps every digit and is written in plain notation" do
      json = ~s({"amount":12.345678901234567890123})
      values = native_values(json)

      assert Decimal.equal?(values.amount, Decimal.new("12.345678901234567890123"))
      assert PetstoreClient.ObjectSerializer.serialize(values) == json
    end

    test "bhv serialization 037 a decimal number is written with every significant digit" do
      json = ~s({"amount":0.1000000000000000055511151231})
      values = native_values(json)

      assert Decimal.equal?(values.amount, Decimal.new("0.1000000000000000055511151231"))
      assert PetstoreClient.ObjectSerializer.serialize(values) == json
    end

    test "bhv serialization 114 numeric values in a list keep every digit when serialized" do
      json = ~s({"amounts":[12.345678901234567890123,0.1]})
      values = native_values(json)

      assert Decimal.equal?(hd(values.amounts), Decimal.new("12.345678901234567890123"))
      assert PetstoreClient.ObjectSerializer.serialize(values) == json
    end

    test "bhv serializationobject 411 a string decimal is written as a JSON string and rejects a bare number" do
      values = native_values(~s({"ledger":"12.50"}))

      assert Decimal.to_string(values.ledger, :normal) == "12.50"
      assert PetstoreClient.ObjectSerializer.serialize(values) == ~s({"ledger":"12.50"})

      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        native_values(~s({"ledger":12.50}))
      end
    end

    test "bhv serializationobject 412 a forty digit number is exact and never rounded" do
      digits = "1234567890123456789012345678901234567890"
      values = native_values(~s({"amount":#{digits}}))

      assert Decimal.equal?(values.amount, digits |> String.to_integer() |> Decimal.new())
      assert PetstoreClient.ObjectSerializer.serialize(values) == ~s({"amount":#{digits}})
    end

    test "bhv serializationobject 413 a decimal field of either shape is the exact Decimal and never a float" do
      values = native_values(~s({"amount":0.1,"ledger":"0.1"}))

      assert %Decimal{} = values.amount
      assert %Decimal{} = values.ledger
      assert Decimal.to_string(values.amount, :normal) == "0.1"
      assert Decimal.to_string(values.ledger, :normal) == "0.1"
    end

    test "bhv misc 087 a decimal in a loosely built body is written as a bare JSON number" do
      assert PetstoreClient.ObjectSerializer.serialize(%{"amount" => Decimal.new("12.5")}) ==
               ~s({"amount":12.5})
    end

    test "bhv misc 088 a decimal decoded from text keeps the decimal places it was written with" do
      json = ~s({"amount":12.50,"ledger":"12.50"})
      values = native_values(json)

      assert Decimal.equal?(values.amount, Decimal.new("12.5"))
      assert PetstoreClient.ObjectSerializer.serialize(values) == json
    end
  end

  describe "enum member names and descriptions" do
    defp member_doc(module, function) do
      {:docs_v1, _, _, _, _, _, docs} = Code.fetch_docs(module)

      Enum.find_value(docs, fn
        {{:function, ^function, 0}, _, _, %{"en" => text}, _} -> String.trim(text)
        _ -> nil
      end)
    end

    test "bhv enums 001 a string member named by an array exposes the given name and its wire value" do
      assert PetstoreClient.Models.Tier.value(:small) == "s"
      assert PetstoreClient.Models.Tier.value(:medium) == "m"
      assert PetstoreClient.Models.Tier.value(:large) == "l"

      item =
        PetstoreClient.ObjectSerializer.deserialize(~s({"rank":1,"tier":"m"}), "Subscription")

      assert item.tier == :medium
    end

    test "bhv enums 002 an integer member named by an array exposes the given name and its number" do
      assert Enum.map([:low, :medium, :high], &PetstoreClient.Models.Rank.value/1) == [1, 2, 3]
      item = PetstoreClient.ObjectSerializer.deserialize(~s({"rank":3}), "Subscription")
      assert item.rank == :high
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))["rank"] == 3
    end

    test "bhv enums 003 an object keyed by wire value names the members it lists" do
      paused =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"rank":1,"stage":"paused"}),
          "Subscription"
        )

      active =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"rank":1,"stage":"active"}),
          "Subscription"
        )

      assert paused.stage == :on_hold
      assert active.stage == :active
    end

    test "bhv enums 004 a supplied name that is not a legal identifier is cleaned and cased" do
      assert PetstoreClient.Models.Stage.value(:on_hold) == "paused"
    end

    test "bhv enums 005 two supplied names that collide after casing keep distinct names and wires" do
      assert PetstoreClient.Models.Stage.value(:active) == "active"
      assert PetstoreClient.Models.Stage.value(:active2) == "live"

      item =
        PetstoreClient.ObjectSerializer.deserialize(~s({"rank":1,"stage":"live"}), "Subscription")

      assert item.stage == :active2
    end

    test "bhv enums 006 an inline property enum takes its member names from its own keys" do
      assert PetstoreClient.Models.Subscription.IntervalEnum.value(:monthly) == "month"
      assert PetstoreClient.Models.Subscription.IntervalEnum.value(:yearly) == "year"
    end

    test "bhv enums 007 a default on a referenced enum property starts at the supplied member" do
      assert %PetstoreClient.Models.Subscription{rank: :low}.tier == :medium
      item = PetstoreClient.ObjectSerializer.deserialize(~s({"rank":1}), "Subscription")
      assert item.tier == :medium
    end

    test "bhv enums 013 a referenced enum property whose enum declares a default starts at that member when absent" do
      assert %PetstoreClient.Models.Defaults{}.swatch == :green
      item = PetstoreClient.ObjectSerializer.deserialize("{}", "Defaults")
      assert item.swatch == :green
    end

    test "bhv enums 008 encoding writes the wire value and decoding rejects a supplied name" do
      item = %PetstoreClient.Models.Subscription{rank: :low, tier: :medium}
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))["tier"] == "m"

      error =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            ~s({"rank":1,"tier":"Medium"}),
            "Subscription"
          )
        end

      assert Exception.message(error) =~ "Medium"
    end

    test "bhv enums 012 an unknown enum value fails the decode and the error names the enum and the value" do
      error =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"rank":1,"tier":"xl"}), "Subscription")
        end

      message = Exception.message(error)
      assert message =~ "xl"
      assert message =~ "Tier"
    end

    test "bhv enums 009 a description is the doc directly above the member" do
      assert member_doc(PetstoreClient.Models.Tier, :small) == "The smallest tier."
      assert member_doc(PetstoreClient.Models.Tier, :medium) == "The medium tier."
    end

    test "bhv enums 010 a member without a description keeps the doc it has today" do
      assert member_doc(PetstoreClient.Models.Rank, :medium) == "Enum value `medium`"
    end

    test "bhv enums 011 a description with terminators and sigils still yields a doc" do
      assert member_doc(PetstoreClient.Models.Tier, :large) ==
               "The largest tier. Ends with */ and \#{x} and $x."
    end
  end

  test "bhv serialization 067 extra properties are written as top-level keys beside the declared fields" do
    metadata = %PetstoreClient.Models.Metadata{additional_properties: %{"customField" => "hello"}}

    assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(metadata)) == %{
             "customField" => "hello"
           }
  end

  test "bhv serialization 068 a model built in code is not validated and keeps wrong types and unknown values" do
    pet = %PetstoreClient.Models.Pet{name: 123, photo_urls: [], status: "not-a-status"}

    assert pet.name == 123
    assert pet.status == "not-a-status"
  end

  test "bhv serialization 069 a value outside a declared bound is decoded and kept rather than rejected" do
    order = PetstoreClient.ObjectSerializer.deserialize(~s({"quantity":-5}), "Order")

    assert order.quantity == -5
  end

  test "bhv serialization 070 a JSON null for an optional field decodes to nil instead of failing" do
    pet =
      PetstoreClient.ObjectSerializer.deserialize(
        ~s({"name":"Rex","photoUrls":[],"category":null}),
        "Pet"
      )

    assert pet.category == nil
  end

  test "bhv serialization 071 JSON nested deeper than the allowed depth is refused with a fixed error before parsing" do
    deep = String.duplicate("[", 1001) <> String.duplicate("]", 1001)

    assert {:error, "JSON nesting depth 1001 exceeds limit 1000"} =
             PetstoreClient.ObjectSerializer.parse_json(deep)
  end

  test "bhv serialization 072 keys the model does not declare are skipped without error, scalar and nested alike" do
    pet =
      PetstoreClient.ObjectSerializer.deserialize(
        ~s({"name":"Rex","photoUrls":[],"extraOne":1,"extraTwo":{"deep":[1,2]}}),
        "Pet"
      )

    assert pet.name == "Rex"
  end

  test "bhv serialization 073 a missing required field fails decoding with an error naming that field" do
    error =
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"name":"Rex"}), "Pet")
      end

    assert error.message =~ "photoUrls"
  end

  test "bhv serialization 074 nested arrays serialize back to the same nested shape they were decoded from" do
    nested = [[1, 2], [], [3, [4, 5]]]

    assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(nested) == nested
  end

  test "bhv serialization 075 a known enum value decodes from its wire casing to the matching member" do
    assert PetstoreClient.ObjectSerializer.convert_to_type("pending", "TestEnumStatus") ==
             :pending
  end

  test "bhv serialization 076 a union value that matches none of its candidates raises a serialization error" do
    json = ~s({"unrelatedKey":"value","anotherUnknown":123})

    assert_raise PetstoreClient.Errors.SerializationError, fn ->
      PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")
    end
  end

  test "bhv serialization 077 a duration written to its wire string and decoded back is the same" do
    for duration <- [
          %Duration{second: 0, microsecond: {0, 6}},
          %Duration{second: -90, microsecond: {0, 6}},
          %Duration{second: 1, microsecond: {500_000, 6}},
          %Duration{second: 3 * 86_400, microsecond: {0, 6}},
          %Duration{second: 315_576_000_000, microsecond: {0, 6}}
        ] do
      wire = PetstoreClient.ObjectSerializer.stringify(duration)
      decoded = PetstoreClient.ObjectSerializer.convert_to_type(wire, "Duration")

      assert decoded.second == duration.second
      assert decoded.microsecond == duration.microsecond
    end
  end

  test "bhv serialization 078 a time of day is written as zero-padded HH:MM:SS with a fraction only when sub-second" do
    assert PetstoreClient.ObjectSerializer.stringify(~T[09:05:03]) == "09:05:03"
    assert PetstoreClient.ObjectSerializer.stringify(~T[09:05:03.250]) == "09:05:03.250"
  end

  test "bhv serialization 080 a protobuf duration accepts the largest protobuf second count and rejects one past it" do
    assert %Duration{second: 315_576_000_000} =
             PetstoreClient.ObjectSerializer.convert_to_type("315576000000s", "Duration")

    assert_raise PetstoreClient.Errors.SerializationError, fn ->
      PetstoreClient.ObjectSerializer.convert_to_type("315576000001s", "Duration")
    end
  end

  test "bhv serialization 081 a quoted number where an integer is expected raises and is never coerced" do
    assert_raise PetstoreClient.Errors.SerializationError, fn ->
      PetstoreClient.ObjectSerializer.convert_to_type("5", "integer()")
    end
  end

  test "bhv serialization 083 a serialization error is the library's error type and carries a non-empty message" do
    error =
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("banana", "TestEnumStatus")
      end

    assert error.message != ""
  end

  test "bhv serialization 084 the fraction of a protobuf duration string parses to its exact value, padding short fractions" do
    assert %Duration{second: 1, microsecond: {500_000, 6}} =
             PetstoreClient.ObjectSerializer.convert_to_type("1.5s", "Duration")

    assert %Duration{second: 1, microsecond: {50_000, 6}} =
             PetstoreClient.ObjectSerializer.convert_to_type("1.05s", "Duration")
  end

  test "bhv serialization 085 a date-time field decodes from its ISO-8601 string into a date-time value" do
    assert %DateTime{} =
             PetstoreClient.ObjectSerializer.convert_to_type("2024-03-05T14:45:30Z", "DateTime")
  end

  test "bhv serialization 086 a duration is written as a protobuf seconds string with days folded into the total" do
    assert PetstoreClient.ObjectSerializer.stringify(%Duration{
             second: 90_061,
             microsecond: {0, 6}
           }) == "90061s"
  end

  test "bhv serialization 087 a very small or precise duration is written as fixed-point digits, never scientific notation" do
    wire = PetstoreClient.ObjectSerializer.stringify(%Duration{second: 0, microsecond: {1, 6}})

    assert wire =~ ~r/\A\d+(\.\d+)?s\z/
    refute wire =~ ~r/[eE]/
  end

  test "bhv serialization 088 byte values are written as base64 strings, including each element of a list" do
    assert PetstoreClient.ObjectSerializer.encode_base64_param([<<"hi">>, <<"ok">>]) == [
             "aGk=",
             "b2s="
           ]
  end

  test "bhv serialization 089 a base64 string on the wire decodes into a byte value" do
    assert PetstoreClient.ObjectSerializer.convert_to_type("aGk=", "ByteArray") == "hi"
  end

  test "bhv serialization 090 base64 decodes only as strict RFC 4648 text, rejecting non-strict input inside an array" do
    assert_raise PetstoreClient.Errors.SerializationError, fn ->
      PetstoreClient.ObjectSerializer.convert_to_type(["dGVzdA"], "Array<ByteArray>")
    end
  end

  test "bhv serialization 091 byte values with the high bit set survive an encode and decode round trip" do
    bytes = <<0xFF, 0x80>>
    wire = PetstoreClient.ObjectSerializer.encode_base64_param(bytes)

    assert PetstoreClient.ObjectSerializer.convert_to_type(wire, "ByteArray") == bytes
  end

  test "bhv serialization 092 a time of day round-trips through its string form back to the same time" do
    time = ~T[09:05:03.250]
    wire = PetstoreClient.ObjectSerializer.stringify(time)

    assert PetstoreClient.ObjectSerializer.convert_to_type(wire, "Time") == time
  end

  test "bhv serialization 093 a date-time is written with a numeric UTC offset, never Z, and keeps its sub-second digits" do
    dt = PetstoreClient.ObjectSerializer.convert_to_type("2024-01-01T12:30:45.123Z", "DateTime")
    wire = PetstoreClient.ObjectSerializer.stringify(dt)

    refute wire =~ ~r/Z\z/
    assert wire =~ ~r/[+-]\d{2}:\d{2}\z/
    assert wire =~ ".123"
  end

  test "bhv serialization 094 strings are written verbatim, with HTML characters, ampersands and slashes left unescaped" do
    metadata = %PetstoreClient.Models.Metadata{additional_properties: %{"html" => "<a&b/>"}}

    assert PetstoreClient.ObjectSerializer.serialize(metadata) =~ "<a&b/>"
  end

  test "bhv serialization 095 a value on the wire, including an explicit null, replaces the schema default when decoding" do
    defaults = PetstoreClient.ObjectSerializer.deserialize(~s({"label":null}), "Defaults")

    assert defaults.label == nil
  end

  test "bhv serialization 096 an absent field decodes to its declared schema default" do
    defaults = PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults")

    assert defaults.label == "untitled"
  end

  test "bhv serialization 098 an unset optional field is left out of the serialized JSON" do
    pet = %PetstoreClient.Models.Pet{name: "Rex", photo_urls: []}
    decoded = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(pet))

    refute Map.has_key?(decoded, "category")
  end

  test "bhv serialization 099 a plain model discards an undeclared key without raising" do
    pet =
      PetstoreClient.ObjectSerializer.deserialize(
        ~s({"name":"Rex","photoUrls":[],"extra":true}),
        "Pet"
      )

    assert pet.name == "Rex"
  end

  test "bhv serialization 100 a valid payload with several declared fields decodes every field through the typed decoder" do
    pet =
      PetstoreClient.ObjectSerializer.deserialize(
        ~s({"id":7,"name":"Rex","photoUrls":["u"],"status":"available"}),
        "Pet"
      )

    assert pet.id == 7
    assert pet.name == "Rex"
    assert pet.photo_urls == MapSet.new(["u"])
  end

  test "bhv serialization 102 a date-time keeps a non-UTC offset on the wire and a Z timestamp decodes to offset zero" do
    offset =
      PetstoreClient.ObjectSerializer.convert_to_type("2024-01-01T12:30:45+05:30", "DateTime")

    zulu = PetstoreClient.ObjectSerializer.convert_to_type("2024-01-01T12:30:45Z", "DateTime")

    assert PetstoreClient.ObjectSerializer.stringify(offset) =~ "+05:30"
    assert zulu.utc_offset == 0
  end

  test "bhv serialization 103 a body that is not well-formed JSON is rejected with a malformed-document error" do
    assert {:error, _} = PetstoreClient.ObjectSerializer.parse_json("{")
  end

  test "bhv serialization 104 a UUID is written in lowercase and an uppercase UUID from the wire is returned in lowercase" do
    upper = "ABCDEF01-2345-4678-9ABC-DEF012345678"
    lower = "abcdef01-2345-4678-9abc-def012345678"

    assert PetstoreClient.ObjectSerializer.encode_uuid_param(upper) == lower
    assert PetstoreClient.ObjectSerializer.convert_to_type(upper, "UUID") == lower
  end

  test "bhv serialization 105 a wrong-case match of a declared enum member raises a serialization error" do
    assert_raise PetstoreClient.Errors.SerializationError, fn ->
      PetstoreClient.ObjectSerializer.convert_to_type("Available", "TestEnumStatus")
    end
  end

  test "bhv serialization 106 a non-exploded array query parameter joins its values with commas" do
    assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b"]) == "a,b"
  end

  test "bhv serialization 082 a missing or null discriminator property fails decoding with an error naming that key" do
    for json <- [~s({"weightKg":2.5}), ~s({"foodType":null,"weightKg":2.5})] do
      error =
        assert_raise PetstoreClient.Errors.SerializationError, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
        end

      assert error.message =~ "foodType"
    end
  end

  test "bhv serialization 097 an enum field with a schema default is written with that default when serialized" do
    decoded =
      Jason.decode!(
        PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.TestDefaultedStatus{})
      )

    assert decoded == %{"status" => "available"}
  end

  test "bhv serialization 101 an integer-backed enum decodes from its JSON number back to its member" do
    assert PetstoreClient.ObjectSerializer.convert_to_type(2, "TestPriority") == :high
    assert PetstoreClient.ObjectSerializer.convert_to_type(1, "TestPriority") == :low
  end

  test "bhv serialization 115 an integral JSON number decoded into a floating-point field becomes a float" do
    assert PetstoreClient.ObjectSerializer.convert_to_type(3, "Float") === 3.0
  end

  test "bhv serialization 117 a protobuf duration string decodes into a duration value as a standalone value" do
    assert %Duration{second: 90} =
             PetstoreClient.ObjectSerializer.convert_to_type("90s", "Duration")
  end

  test "bhv serialization 118 a date-time keeps its full time and offset rather than being cut to the date" do
    dt = PetstoreClient.ObjectSerializer.convert_to_type("2024-01-02T03:04:05+02:00", "DateTime")

    assert PetstoreClient.ObjectSerializer.stringify(dt) =~ "T03:04:05"
    assert PetstoreClient.ObjectSerializer.stringify(dt) =~ "+02:00"
  end

  describe "misc wire behaviours" do
    test "bhv misc 085 a non-canonical UUID is refused with a serialization error" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(
          "{550e8400-e29b-41d4-a716-446655440000}",
          "UUID"
        )
      end
    end

    test "bhv misc 086 a container element holding JSON text is not decoded a second time" do
      assert PetstoreClient.ObjectSerializer.deserialize("{\"a\":1}", "String") == "{\"a\":1}"
    end

    test "bhv misc 089 a date-time inside a list is written in canonical form" do
      json = PetstoreClient.ObjectSerializer.serialize([~U[2024-01-01 12:30:45Z]])
      assert Jason.decode!(json) == ["2024-01-01T12:30:45.000+00:00"]
    end

    test "bhv misc 093 additional properties with numeric names are written as object members" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"42" => "x", "name" => "a"})
      assert Jason.decode!(json) == %{"42" => "x", "name" => "a"}
    end

    test "bhv misc 094 a free-form object is written with its members unchanged" do
      value = %{"a" => %{"b" => [1, "x", nil]}}
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(value)) == value
    end

    test "bhv misc 090 a duration field of a record writes its fractional seconds in the wire form" do
      ttl = Duration.new!(second: 1, microsecond: {500_000, 6})
      json = PetstoreClient.ObjectSerializer.serialize(%{"ttl" => ttl})
      assert Jason.decode!(json)["ttl"] == "1.500s"
    end
  end

  describe "misc parity" do
    test "bhv misc 102 a binary value keeps exactly the bytes it was given" do
      assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(<<0, 255, 16>>) ==
               <<0, 255, 16>>
    end

    test "bhv misc 104 a string declared with the email format decodes to a plain string without validation" do
      assert PetstoreClient.ObjectSerializer.deserialize("\"not an email\"", "String") ==
               "not an email"
    end

    test "bhv misc 106 a null element in an array body keeps its position when serialized" do
      assert PetstoreClient.ObjectSerializer.serialize([nil, "a"]) == ~s([null,"a"])
    end

    test "bhv misc 107 a scalar query parameter is emitted as its string value" do
      assert PetstoreClient.ObjectSerializer.to_query_value(3) == "3"
    end

    test "bhv misc 111 a collection of unique strings is written in code point order" do
      assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(MapSet.new(["b", "a"])) ==
               ["a", "b"]
    end

    test "bhv misc 115 serializing a bare string value yields a quoted JSON string" do
      assert PetstoreClient.ObjectSerializer.serialize("abc") == ~s("abc")
    end
  end

  describe "misc parity two" do
    test "bhv misc 105 copying a model with an updated field never validates the value given" do
      category = %PetstoreClient.Models.Category{id: 1}
      updated = %{category | id: "one"}
      assert updated.id == "one"
    end

    test "bhv misc 108 a model built with a valid integer enum member keeps its wire value" do
      assert PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Subscription{
               rank: :low
             }) =~ ~s("rank":1)
    end

    test "bhv misc 109 a nested object is validated with the outer rules at decode" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"lastError":{"code":"three"}}),
          "EdgeCases"
        )
      end
    end

    test "bhv misc 110 a list of dates with a non-date element is refused with a type error" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s(["2024-01-01","not-a-date"]), "[Date.t()]")
      end
    end

    test "bhv misc 112 a repeated element of a unique array keeps one copy of each" do
      assert PetstoreClient.ObjectSerializer.deserialize(
               ~s(["a","a","b"]),
               "MapSet.t(String.t())"
             ) == MapSet.new(["a", "b"])
    end

    test "bhv misc 113 a model's string form shows the contents of its list, map and byte fields" do
      text =
        inspect(%PetstoreClient.Models.BinaryVault{
          seal: "seal",
          shards: ["one"],
          labels: %{"k" => "v"}
        })

      assert text =~ ~s("seal")
      assert text =~ ~s(["one"])
      assert text =~ ~s(%{"k" => "v"})
    end
  end

  describe "misc parity three" do
    test "bhv misc 117 an absent value writes the JSON null literal" do
      assert PetstoreClient.ObjectSerializer.serialize(nil) == "null"
    end

    test "bhv misc 118 when a payload carries a name and a differently cased duplicate, the exact-case value is decoded" do
      assert PetstoreClient.ObjectSerializer.deserialize(
               ~s({"NAME":"Other","name":"Exact"}),
               "Category"
             ).name == "Exact"
    end

    test "bhv misc 119 two object keys that differ only by an escape sequence are one key and the last value wins" do
      assert PetstoreClient.ObjectSerializer.deserialize(
               ~S({"name":"First","\u006eame":"Last"}),
               "Category"
             ).name == "Last"
    end

    test "bhv misc 121 an object with no declared schema is written as a JSON object of its properties" do
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(%{"a" => 1, "b" => "x"})) ==
               %{"a" => 1, "b" => "x"}
    end

    test "bhv misc 122 a string default from the schema is applied as the exact literal" do
      assert PetstoreClient.ObjectSerializer.deserialize("{}", "Defaults").greeting ==
               "it's \"quoted\" \\ back\tslash\nnext $USD \#{x} a*/b"
    end

    test "bhv misc 123 a cookie value the caller has already percent-encoded reaches the wire unchanged" do
      assert PetstoreClient.ObjectSerializer.to_cookie_value("a%20b") == "a%20b"
    end
  end

  describe "misc parity four" do
    test "bhv misc 137 a generated enum lists its declared values and reports a value outside them as an error" do
      assert PetstoreClient.Models.Rank.all_values() == [:low, :medium, :high]
      assert PetstoreClient.Models.Rank.from_value(4) == {:error, 4}
    end

    test "bhv misc 138 converting an enum member to its wire value yields the declared wire value" do
      assert PetstoreClient.Models.Rank.value(:low) == 1
    end

    test "bhv misc 139 a collection passed into a model is held as copied, and the model cannot change it" do
      source = [<<4, 5>>]
      vault = %PetstoreClient.Models.BinaryVault{seal: <<1>>, shards: source}
      assert vault.shards == [<<4, 5>>]
    end

    test "bhv misc 140 building a model without one of its required properties fails and names the property" do
      assert_raise ArgumentError, ~r/username/, fn ->
        struct!(PetstoreClient.Models.Account, [])
      end
    end

    test "bhv misc 141 a model built without a value for a defaulted property holds the default" do
      defaults = %PetstoreClient.Models.Defaults{}
      assert defaults.retries == 3
      assert defaults.mode == :medium
    end

    test "bhv misc 142 additional properties are returned unchanged by key and the map holds exactly the stored entries" do
      meta =
        PetstoreClient.ObjectSerializer.deserialize(~s({"note":"x","owner":"ann"}), "Metadata")

      assert meta.additional_properties["note"] == "x"
      assert Enum.sort(Map.keys(meta.additional_properties)) == ["note", "owner"]
    end

    test "bhv misc 143 a copy keeps the additional-properties entries and compares equal to the original" do
      original = %PetstoreClient.Models.Metadata{additional_properties: %{"customField" => "a"}}
      copy = struct(PetstoreClient.Models.Metadata, Map.from_struct(original))
      assert copy.additional_properties == %{"customField" => "a"}
      assert copy == original
    end

    test "bhv misc 144 validating a model refuses a string given for a numeric field" do
      assert_raise PetstoreClient.Errors.SerializationError, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"retries":"3"}), "Defaults")
      end
    end

    test "bhv misc 145 changing the undeclared keys read back from a model leaves the instance unchanged" do
      metadata = %PetstoreClient.Models.Metadata{additional_properties: %{"a" => 1}}
      _ = Map.put(metadata.additional_properties, "b", 2)
      assert metadata.additional_properties == %{"a" => 1}
    end

    test "bhv misc 146 a copy of a model with no changes is a new instance that compares equal to the original" do
      category = %PetstoreClient.Models.Category{id: 1, name: "Dogs"}
      copy = struct(PetstoreClient.Models.Category, Map.from_struct(category))
      assert copy == category
    end

    test "bhv misc 147 a copy of a model holds the same nested object as the original" do
      edge = %PetstoreClient.Models.EdgeCases{last_error: %PetstoreClient.Models.Error{code: 1}}
      copy = struct(PetstoreClient.Models.EdgeCases, Map.from_struct(edge))
      assert copy.last_error === edge.last_error
    end

    test "bhv misc 148 a copy of a model serializes to the same wire form as the original with its changes applied" do
      updated = %{%PetstoreClient.Models.Category{id: 1, name: "Dogs"} | name: "Cats"}

      assert PetstoreClient.ObjectSerializer.serialize(updated) ==
               PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Category{
                 id: 1,
                 name: "Cats"
               })
    end

    test "bhv misc 149 copying a model with an attribute it does not declare is refused with an error naming the attribute" do
      assert_raise KeyError, ~r/bogus/, fn ->
        struct!(PetstoreClient.Models.Category, bogus: 1)
      end
    end

    test "bhv misc 150 two models whose fields hold equal values compare equal, and unequal values compare unequal" do
      assert %PetstoreClient.Models.Category{id: 1, name: "Dogs"} ==
               %PetstoreClient.Models.Category{id: 1, name: "Dogs"}

      refute %PetstoreClient.Models.Category{id: 1, name: "Dogs"} ==
               %PetstoreClient.Models.Category{id: 2, name: "Dogs"}
    end

    test "bhv misc 151 a model holding a map compares equal when the entries match and unequal when any entry differs" do
      held = %PetstoreClient.Models.Metadata{additional_properties: %{"k" => "v"}}
      assert held == %PetstoreClient.Models.Metadata{additional_properties: %{"k" => "v"}}
      refute held == %PetstoreClient.Models.Metadata{additional_properties: %{"k" => "w"}}
    end
  end

  # D220: every model, filled with random schema-valid values from a seeded
  # property generator (StreamData), encodes to JSON and decodes back to a value
  # equal to the first decode. The schemas come from the generator as one base64
  # JSON document.
  @round_trip_seed 20_261_129
  @round_trip_cases 5
  @round_trip_schemas [
    "eyJBY2NvdW50Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7",
    "InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6InVzZXJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi",
    "OnRydWV9LHsibmFtZSI6InBhc3N3b3JkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJwYXNz",
    "d29yZCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkFsbG93YW5jZSI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjoyLCJtYXhM",
    "ZW4iOjV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvdW50Iiwic2NoZW1hIjp7InQiOiJp",
    "bnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MSwibWF4IjoxMH0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoicmF0aW8iLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MSwi",
    "bWF4IjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGVwIiwic2NoZW1hIjp7InQiOiJp",
    "bnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDAsIm11bHQiOjV9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6ImNvZGVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7",
    "InQiOiJzdHIifSwibWluSXRlbXMiOjEsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJsaW1pdHMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiaW50Iiwi",
    "Zm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwibWluUHJvcHMiOjEsIm1heFByb3Bz",
    "IjoyfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0aWVyIiwic2NoZW1hIjp7InQiOiJyZWYi",
    "LCJuYW1lIjoiQWxsb3dhbmNlVGllciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBhcnRz",
    "Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiQWxsb3dh",
    "bmNlVGllciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s",
    "IkFsbG93YW5jZVRpZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGV2ZWwiLCJz",
    "Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWF4TGVu",
    "IjozfSwicmVxdWlyZWQiOmZhbHNlfV19LCJBcGlSZXNwb25zZSI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p",
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InR5cGUiLCJzY2hl",
    "bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hl",
    "bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkF1ZGl0Ijp7InQiOiJvYmplY3Qi",
    "LCJwcm9wcyI6W3sibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi",
    "dCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6InNjb3JlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwi",
    "bWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBheWxvYWQiLCJzY2hlbWEi",
    "OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkF2YWlsYWJpbGl0eSI6eyJ0IjoiZW51",
    "bSIsInZhbHVlcyI6WyJBdmFpbGFibGUiLCJTb2xkIiwib24taG9sZCIsIm8nY2xvY2siLCJhXFxi",
    "IiwiJGVxIiwiI3t4fSJdfSwiQmluYXJ5VmF1bHQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoic2VhbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6InNoYXJkcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0",
    "Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6ImxhYmVscyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7",
    "InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVp",
    "cmVkIjpmYWxzZX1dfSwiQmxvYnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFi",
    "ZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6",
    "InN0ciIsImZtdCI6ImJ5dGUifX0sIkNhciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi",
    "OiJ2ZWhpY2xlVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJjYXIiXX0sInJl",
    "cXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJwbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp",
    "cmVkIjp0cnVlfSx7Im5hbWUiOiJkb29yQ291bnQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6",
    "ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfV19LCJDYXRlZ29y",
    "eSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0IjoiaW50",
    "IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJD",
    "aXJjbGUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic2hhcGVUeXBlIiwic2NoZW1h",
    "Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkNpcmNsZSJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFt",
    "ZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJyYWRpdXMiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4",
    "Ijo0MDAwfSwicmVxdWlyZWQiOnRydWV9XX0sIkNvbG9yIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb",
    "InJlZCIsImdyZWVuIiwiYmx1ZSJdfSwiQ291bnRlcnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpb",
    "eyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XSwi",
    "ZXh0cmEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH19LCJE",
    "ZWZhdWx0cyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyZXRyaWVzIiwic2NoZW1h",
    "Ijp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsi",
    "bG93IiwibWVkaXVtIiwiaGlnaCJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsYWJlbCIs",
    "InNjaGVtYSI6eyJ0Ijoic3RyIiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6ImdyZWV0aW5nIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJzd2F0Y2giLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJTd2F0Y2gifSwicmVx",
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6eyJ0IjoibnVtIiwibWluIjow",
    "LCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNjYWxlIiwic2NoZW1hIjp7",
    "InQiOiJudW0iLCJmbXQiOiJmbG9hdCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIs",
    "Im1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjZWlsaW5nIiwi",
    "c2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9XX0sIkRlcGFydG1lbnQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUi",
    "OiJsZWFkIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRW1wbG95ZWUifSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJEcnlGb29kIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImZvb2RU",
    "eXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImRyeSJdfSwicmVxdWlyZWQiOnRy",
    "dWV9LHsibmFtZSI6IndlaWdodEtnIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUi",
    "LCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJwcmljZVBlcktn",
    "Iiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQwMDB9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkVkZ2VDYXNlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7",
    "Im5hbWUiOiJmcmVlRm9ybUFueSIsInNjaGVtYSI6eyJ0IjoiYW55In0sInJlcXVpcmVkIjpmYWxz",
    "ZX0seyJuYW1lIjoiZmF2b3JpdGVDb2xvciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNv",
    "bG9yIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGVybWlzc2lvbnNOb3RlIiwic2NoZW1h",
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbmQiLCJzY2hlbWEiOnsi",
    "dCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJvciIsInNjaGVtYSI6eyJ0Ijoi",
    "Ym9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdCIsInNjaGVtYSI6eyJ0IjoiYm9v",
    "bCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNsYXNzIiwic2NoZW1hIjp7InQiOiJzdHIi",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyZXR1cm4iLCJzY2hlbWEiOnsidCI6InN0ciJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJldHJ5QWZ0ZXIiLCJzY2hlbWEiOnsidCI6InN0",
    "ciIsImZtdCI6ImR1cmF0aW9uIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZXhwaXJlc0F0",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiIyZmEiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJzZXBhcmF0b3IiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJTZXBhcmF0b3Ii",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJudWxsIiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0cnVlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZmFsc2UiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVx",
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsYXN0RXJyb3IiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5h",
    "bWUiOiJFcnJvciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im91dGNvbWUiLCJzY2hlbWEi",
    "OnsidCI6InJlZiIsIm5hbWUiOiJSZXN1bHQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJj",
    "dXRvZmYiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InRpbWUifSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJwaGFzZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJJbi1TdG9j",
    "ayIsIm9uLWhvbGQiLCJPVVRfT0ZfU1RPQ0siXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "c2x1ZyIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiY2hvaWNlcyI6WyIxL2FiYyJdfSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJFbXBsb3llZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJuYW1l",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImRlcGFydG1l",
    "bnQiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEZXBhcnRtZW50In0sInJlcXVpcmVkIjpm",
    "YWxzZX1dfSwiRXJyb3IiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNj",
    "aGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVx",
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx",
    "dWlyZWQiOmZhbHNlfV19LCJGcmVlZm9ybSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi",
    "OiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6",
    "eyJ0IjoiYW55In19LCJMZWRnZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZW50",
    "cnlJZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAw",
    "MDAwfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImVudHJ5SWRzIiwic2NoZW1hIjp7InQiOiJh",
    "cnJheSIsIml0ZW1zIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAw",
    "MDB9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkxldHRl",
    "ciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJl",
    "bnVtIiwidmFsdWVzIjpbImxldHRlciJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InBhZ2Vz",
    "Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk1lZGljYXRpb24iOnsidCI6Im9iamVjdCIsInByb3BzIjpb",
    "eyJuYW1lIjoiZHJ1Z05hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0s",
    "eyJuYW1lIjoiZG9zYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJub3RlcyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwi",
    "TWVtYmVyTm90Rm91bmQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNj",
    "aGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVx",
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJkZXRhaWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9XX0sIk1lbW8iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibWVt",
    "b0lkIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRleHQi",
    "LCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk1ldGFkYXRhIjp7InQi",
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNyZWF0ZWRBdCIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "IiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3Ry",
    "In19LCJNb21lbnRzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2No",
    "ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJzdHIiLCJm",
    "bXQiOiJkYXRlLXRpbWUifX0sIk5hdGl2ZVZhbHVlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7",
    "Im5hbWUiOiJhZGRyZXNzNCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NCJ9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFkZHJlc3M2Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQi",
    "OiJpcHY2In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYWRkcmVzc2VzIiwic2NoZW1hIjp7",
    "InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJpcHY2In0sIm1pbkl0ZW1zIjow",
    "LCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaG9tZXBhZ2UiLCJzY2hl",
    "bWEiOnsidCI6InN0ciIsImZtdCI6InVyaSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFt",
    "b3VudCIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0",
    "MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbW91bnRzIiwic2NoZW1hIjp7InQiOiJh",
    "cnJheSIsIml0ZW1zIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQw",
    "MDB9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6",
    "ImxlZGdlciIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGVjaW1hbCJ9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6IndhaXQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImR1cmF0aW9u",
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2luY2UiLCJzY2hlbWEiOnsidCI6InN0ciIs",
    "ImZtdCI6ImRhdGUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob3N0Iiwic2NoZW1hIjp7",
    "InQiOiJzdHIiLCJmbXQiOiJob3N0bmFtZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNv",
    "bnRhY3QiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImVtYWlsIn0sInJlcXVpcmVkIjpmYWxz",
    "ZX1dfSwiT3JkZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEi",
    "OnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVk",
    "IjpmYWxzZX0seyJuYW1lIjoicGV0SWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0",
    "IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicXVhbnRp",
    "dHkiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjoxLCJtYXgiOjEwMH0s",
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidHJhY2tpbmdJZCIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "IiwiZm10IjoidXVpZCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNoaXBEYXRlIiwic2No",
    "ZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGxhY2VkIiwiYXBw",
    "cm92ZWQiLCJkZWxpdmVyZWQiXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY29tcGxldGUi",
    "LCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQYWNrZXQiOnsidCI6",
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh",
    "bHVlcyI6WyJwYWNrZXQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ3ZWlnaHRLZyIsInNj",
    "aGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9XX0sIlBhcmNlbCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJl",
    "ZiIsIm5hbWUiOiJMZXR0ZXIifSx7InQiOiJyZWYiLCJuYW1lIjoiUGFja2V0In1dfSwiUGV0Ijp7",
    "InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJm",
    "bXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoi",
    "Y2F0ZWdvcnkiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6InBob3RvVXJscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVt",
    "cyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6MywidW5pcXVlIjp0cnVlfSwi",
    "cmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRl",
    "bXMiOnsidCI6InJlZiIsIm5hbWUiOiJUYWcifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2",
    "YWx1ZXMiOlsiYXZhaWxhYmxlIiwicGVuZGluZyIsInNvbGQiXX0sInJlcXVpcmVkIjpmYWxzZX0s",
    "eyJuYW1lIjoibG9jYXRpb24iLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFu",
    "eSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6",
    "ImhvbWVwYWdlVXJsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJ0aHVtYm5haWxSZWYiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6",
    "InVyaS1yZWZlcmVuY2UifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsaW5rVGVtcGxhdGUi",
    "LCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVyaS10ZW1wbGF0ZSJ9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9LHsibmFtZSI6Im93bmVyRW1haWwiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImVtYWls",
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid2VpZ2h0S2ciLCJzY2hlbWEiOnsidCI6Im51",
    "bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuaWNrbmFt",
    "ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjoyLCJtYXhMZW4iOjh9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9XX0sIlBldEFmdGVyUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJk",
    "YXRhIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0",
    "In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "aGFzX21vcmUiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJsYXN0X2lkIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRB",
    "cmNoaXZlUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNjaGVt",
    "YSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVt",
    "cyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5leHRfY3Vyc29y",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRDYXRhbG9nUGFn",
    "ZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNjaGVtYSI6eyJ0Ijoi",
    "YXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4",
    "SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5leHRfY3Vyc29yIiwic2NoZW1h",
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRDcml0ZXJpYSI6eyJ0Ijoib2Jq",
    "ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJicmVlZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoibWluX2FnZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10Ijoi",
    "aW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRFdmVu",
    "dFBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZXZlbnRzIiwic2NoZW1hIjp7",
    "InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjoz",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1cHRvIiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJQZXRGb29kIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0",
    "IjoicmVmIiwibmFtZSI6IkRyeUZvb2QifSx7InQiOiJyZWYiLCJuYW1lIjoiV2V0Rm9vZCJ9XX0s",
    "IlBldE1hdGNoUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwZXRzIiwic2No",
    "ZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1pbkl0",
    "ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJzIiwi",
    "c2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1h",
    "eEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuZXh0X2N1cnNvciIsInNjaGVt",
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0TmV4dFVybFBhZ2UiOnsidCI6",
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaXRlbXMiLCJzY2hlbWEiOnsidCI6ImFycmF5Iiwi",
    "aXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJQZXQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjoz",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuZXh0X3VybCIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "IiwiZm10IjoidXJpIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0Tm90ZVBhZ2UiOnsidCI6Im9i",
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoicm93cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVt",
    "cyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxz",
    "ZX0seyJuYW1lIjoiZm9sbG93aW5nIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZh",
    "bHNlfV19LCJQZXRPZmZzZXRQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Iml0",
    "ZW1zIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0",
    "In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "aGFzX21vcmUiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRQ",
    "YWdlTnVtYmVyUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNj",
    "aGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5J",
    "dGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imhhc19tb3Jl",
    "Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0UGFzc3BvcnQi",
    "OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicGV0Iiwic2NoZW1hIjp7InQiOiJyZWYi",
    "LCJuYW1lIjoiUGV0In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGh1bWJuYWlsIiwic2No",
    "ZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "c2NhbnMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImJ5",
    "dGUifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJpc3N1ZWRBdCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoiYmlvbWV0cmljQ2hpcCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi",
    "Zm10IjoiYnl0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldFRyZWF0bWVudCI6eyJ0IjoidW5p",
    "b24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJNZWRpY2F0aW9uIn0seyJ0IjoicmVm",
    "IiwibmFtZSI6IlN1cmdlcnkifV19LCJQZXRXaXRoT3duZXIiOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjow",
    "LCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJjYXRlZ29yeSIsInNjaGVtYSI6",
    "eyJ0IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "cGhvdG9VcmxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWlu",
    "SXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu",
    "YW1lIjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFt",
    "ZSI6IlRhZyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6InN0YXR1cyIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJhdmFpbGFibGUi",
    "LCJwZW5kaW5nIiwic29sZCJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsb2NhdGlvbiIs",
    "InNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiYW55In0sIm1pbkl0ZW1zIjowLCJt",
    "YXhJdGVtcyI6MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaG9tZXBhZ2VVcmwiLCJzY2hl",
    "bWEiOnsidCI6InN0ciIsImZtdCI6InVyaSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRo",
    "dW1ibmFpbFJlZiIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpLXJlZmVyZW5jZSJ9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbmtUZW1wbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "IiwiZm10IjoidXJpLXRlbXBsYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJF",
    "bWFpbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZW1haWwifSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJ3ZWlnaHRLZyIsInNjaGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQw",
    "MDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5pY2tuYW1lIiwic2NoZW1hIjp7InQiOiJz",
    "dHIiLCJtaW5MZW4iOjIsIm1heExlbiI6OH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3du",
    "ZXJOYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlBob3RvIjp7",
    "InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJm",
    "bXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6ImNhcHRpb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6ImlzUHJpbWFyeSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6InVybCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGhv",
    "dG9NZXRhZGF0YSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjYXB0aW9uIiwic2No",
    "ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpc1ByaW1hcnkiLCJz",
    "Y2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWtlbkF0Iiwi",
    "c2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJsb2NhdGlvbiIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlBob3RvTWV0YWRh",
    "dGFMb2NhdGlvbiJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBob3RvTWV0YWRhdGFMb2NhdGlvbiI6",
    "eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYXQiLCJzY2hlbWEiOnsidCI6Im51bSIs",
    "ImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJsbmciLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4",
    "Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQcmlvcml0eSI6eyJ0IjoiZW51bSIsInZhbHVl",
    "cyI6WzEsMiwzXX0sIlByb2plY3ROb3RGb3VuZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4",
    "IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsi",
    "dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJhbmsiOnsidCI6ImVudW0iLCJ2YWx1ZXMi",
    "OlsxLDIsM119LCJSZWFkaW5nIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxldmVs",
    "Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVhZGluZ0xldmVsIn0sInJlcXVpcmVkIjp0",
    "cnVlfSx7Im5hbWUiOiJzaGFwZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJlYWRpbmdT",
    "aGFwZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImlubGluZUxldmVsIiwic2NoZW1hIjp7",
    "InQiOiJyZWYiLCJuYW1lIjoiUmVhZGluZ0lubGluZUxldmVsIn0sInJlcXVpcmVkIjpmYWxzZX0s",
    "eyJuYW1lIjoibm90aGluZyIsInNjaGVtYSI6eyJ0IjoibnVsbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "XX0sIlJlYWRpbmdJbmxpbmVMZXZlbCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0",
    "ciJ9LHsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH1dfSwiUmVh",
    "ZGluZ0xldmVsIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoiaW50",
    "IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfV19LCJSZWFkaW5nU2hhcGUiOnsi",
    "dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwi",
    "bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSx7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InN0ciJ9",
    "LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9XX0sIlJlamVjdGVkUmVxdWVzdCI6eyJ0Ijoib2Jq",
    "ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJp",
    "bnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1l",
    "c3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJlcXVpcmVk",
    "TnVsbGFibGUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibm90ZSIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUmVzZXJ2YXRp",
    "b24iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVzZXJ2YXRpb25JZCIsInNjaGVt",
    "YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly",
    "ZWQiOnRydWV9LHsibmFtZSI6InF1YW50aXR5Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJp",
    "bnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUmVzZXJ2YXRp",
    "b25SZWNlaXB0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlY2VpcHRDb2RlIiwi",
    "c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImV4cGlyZXNBdCIs",
    "InNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjp0cnVlfV19",
    "LCJSZXNlcnZlU3RvY2tSZXNwb25zZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJl",
    "ZiIsIm5hbWUiOiJSZXNlcnZhdGlvbiJ9LHsidCI6InJlZiIsIm5hbWUiOiJSZXNlcnZhdGlvblJl",
    "Y2VpcHQifV19LCJSZXN1bHQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib2siLCJz",
    "Y2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJSb3N0ZXIiOnsidCI6Im9i",
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9fSwiU2Vu",
    "c29ycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaXRlIiwic2NoZW1hIjp7InQi",
    "OiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQz",
    "MiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9fSwiU2VwYXJhdG9yIjp7InQiOiJlbnVtIiwidmFsdWVz",
    "IjpbIiAiLCJAQCIsImEtYiIsImFfYiJdfSwiU2V0UGV0QXZhdGFyUmVxdWVzdCI6eyJ0Ijoib2Jq",
    "ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJkYXRhIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJi",
    "eXRlIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJtaW1lVHlwZSIsInNjaGVtYSI6eyJ0Ijoi",
    "c3RyIn0sInJlcXVpcmVkIjp0cnVlfV19LCJTZXRQZXRBdmF0YXJUaHVtYm5haWxSZXF1ZXN0Ijp7",
    "InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LHsidCI6ImFy",
    "cmF5IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluSXRlbXMiOjAsIm1heEl0",
    "ZW1zIjozfV19LCJTaGFwZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5h",
    "bWUiOiJDaXJjbGUifSx7InQiOiJyZWYiLCJuYW1lIjoiU3F1YXJlIn1dfSwiU2hpcG1lbnQiOnsi",
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s",
    "InJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJjdXN0b21zQ29kZSIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicG9zdGNvZGUiLCJzY2hlbWEiOnsidCI6InN0",
    "ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNwYXJzZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7",
    "Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJl",
    "eHRyYSI6eyJ0Ijoic3RyIiwibnVsbGFibGUiOnRydWV9fSwiU3F1YXJlIjp7InQiOiJvYmplY3Qi",
    "LCJwcm9wcyI6W3sibmFtZSI6InNoYXBlVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVl",
    "cyI6WyJTcXVhcmUiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2lkZSIsInNjaGVtYSI6eyJ0",
    "IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6dHJ1",
    "ZX1dfSwiU3RhZ2UiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGF1c2VkIiwiYWN0aXZlIiwibGl2",
    "ZSJdfSwiU3RhdGVDb25mbGljdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2Rl",
    "Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlN0b2NrSXRlbSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7",
    "Im5hbWUiOiJwcmlvcml0eSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlByaW9yaXR5In0s",
    "InJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhdmFpbGFiaWxpdHkiLCJzY2hlbWEiOnsidCI6InJl",
    "ZiIsIm5hbWUiOiJBdmFpbGFiaWxpdHkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtYXRy",
    "aXgiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi",
    "dCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1pbkl0ZW1zIjow",
    "LCJtYXhJdGVtcyI6M30sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxz",
    "ZX1dfSwiU3RyaWN0VGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2No",
    "ZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9XX0sIlN1YnNjcmlwdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi",
    "OiJ0aWVyIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiVGllciJ9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9LHsibmFtZSI6InJhbmsiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJSYW5rIn0sInJl",
    "cXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJzdGFnZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6",
    "IlN0YWdlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaW50ZXJ2YWwiLCJzY2hlbWEiOnsi",
    "dCI6ImVudW0iLCJ2YWx1ZXMiOlsibW9udGgiLCJ5ZWFyIl19LCJyZXF1aXJlZCI6ZmFsc2V9XX0s",
    "IlN1cmdlcnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicHJvY2VkdXJlTmFtZSIs",
    "InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJkdXJhdGlvbk1p",
    "bnV0ZXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEw",
    "MDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZXMiLCJzY2hlbWEiOnsidCI6InN0",
    "ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlN3YXRjaCI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJy",
    "ZWQiLCJncmVlbiIsImJsdWUiXX0sIlRhZyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi",
    "OiJpZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAw",
    "MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIi",
    "fSwicmVxdWlyZWQiOmZhbHNlfV19LCJUaWVyIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInMiLCJt",
    "IiwibCJdfSwiVHJlYXRtZW50UmVjb3JkIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoi",
    "cmVmIiwibmFtZSI6IlN1cmdlcnkifSx7InQiOiJyZWYiLCJuYW1lIjoiTWVkaWNhdGlvbiJ9XX0s",
    "IlRyZWVOb2RlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InZhbHVlIiwic2NoZW1h",
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImNoaWxkIiwic2NoZW1hIjp7",
    "InQiOiJyZWYiLCJuYW1lIjoiVHJlZU5vZGUifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUcnVjayI6",
    "eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZWhpY2xlVHlwZSIsInNjaGVtYSI6eyJ0",
    "IjoiZW51bSIsInZhbHVlcyI6WyJ0cnVjayJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InBs",
    "YXRlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InBheWxv",
    "YWRLZyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAw",
    "MDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVbmV4cGVjdGVkRmFpbHVyZSI6eyJ0Ijoib2JqZWN0",
    "IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQz",
    "MiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3Nh",
    "Z2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlVwc3RyZWFtRmFp",
    "bHVyZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQi",
    "OiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9XX0sIlZlaGljbGUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1l",
    "IjoiQ2FyIn0seyJ0IjoicmVmIiwibmFtZSI6IlRydWNrIn1dfSwiV2V0Rm9vZCI6eyJ0Ijoib2Jq",
    "ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJmb29kVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh",
    "bHVlcyI6WyJ3ZXQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ2b2x1bWVNbCIsInNjaGVt",
    "YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly",
    "ZWQiOnRydWV9XX19"
  ]
  @round_trip_models ~w(
    Account
    Allowance
    AllowanceTier
    ApiResponse
    Audit
    Availability
    BinaryVault
    Blobs
    Car
    Category
    Circle
    Color
    Counters
    Defaults
    Department
    DryFood
    EdgeCases
    Employee
    Error
    Freeform
    Ledger
    Letter
    Medication
    MemberNotFound
    Memo
    Metadata
    Moments
    NativeValues
    Order
    Packet
    Parcel
    Pet
    PetAfterPage
    PetArchivePage
    PetCatalogPage
    PetCriteria
    PetEventPage
    PetFood
    PetMatchPage
    PetNextUrlPage
    PetNotePage
    PetOffsetPage
    PetPageNumberPage
    PetPassport
    PetTreatment
    PetWithOwner
    Photo
    PhotoMetadata
    PhotoMetadataLocation
    Priority
    ProjectNotFound
    Rank
    Reading
    ReadingInlineLevel
    ReadingLevel
    ReadingShape
    RejectedRequest
    RequiredNullable
    Reservation
    ReservationReceipt
    ReserveStockResponse
    Result
    Roster
    Sensors
    Separator
    SetPetAvatarRequest
    SetPetAvatarThumbnailRequest
    Shape
    Shipment
    Sparse
    Square
    Stage
    StateConflict
    StockItem
    StrictTag
    Subscription
    Surgery
    Swatch
    Tag
    Tier
    TreatmentRecord
    TreeNode
    Truck
    UnexpectedFailure
    UpstreamFailure
    Vehicle
    WetFood
  )

  describe "round trip of every model" do
    test "bhv serialization 851 a nullable property with a default that is null is written as null and reads back as null" do
      decoded = PetstoreClient.ObjectSerializer.deserialize(~s({"label":null}), "Defaults")
      json = PetstoreClient.ObjectSerializer.serialize(decoded)
      wire = Jason.decode!(json)
      assert Map.has_key?(wire, "label")
      assert wire["label"] == nil
      assert PetstoreClient.ObjectSerializer.deserialize(json, "Defaults").label == nil
    end

    test "bhv serialization 850 every model round-trips random schema-valid values through JSON" do
      schemas = @round_trip_schemas |> Enum.join() |> Base.decode64!() |> Jason.decode!()

      for name <- @round_trip_models do
        result =
          StreamData.check_all(
            round_trip_generator(schemas, %{"t" => "ref", "name" => name}, 0),
            [initial_seed: {0, 0, @round_trip_seed}, max_runs: @round_trip_cases],
            fn value -> round_trip_check(name, value) end
          )

        assert {:ok, _} = result
      end
    end
  end

  defp round_trip_check(name, value) do
    json = Jason.encode!(value)
    first = PetstoreClient.ObjectSerializer.deserialize(json, name)

    second =
      PetstoreClient.ObjectSerializer.deserialize(
        PetstoreClient.ObjectSerializer.serialize(first),
        name
      )

    if first == second, do: {:ok, json}, else: {:error, "#{name} #{json}"}
  end

  # Draws a JSON value for a round-trip schema from StreamData.
  defp round_trip_generator(schemas, schema, depth) do
    generator = round_trip_base(schemas, schema, depth)

    if schema["nullable"] == true do
      StreamData.frequency([{1, StreamData.constant(nil)}, {3, generator}])
    else
      generator
    end
  end

  defp round_trip_base(schemas, %{"t" => "ref", "name" => name}, depth),
    do: round_trip_generator(schemas, Map.fetch!(schemas, name), depth)

  defp round_trip_base(_schemas, %{"t" => "null"}, _depth), do: StreamData.constant(nil)
  defp round_trip_base(_schemas, %{"t" => "bool"}, _depth), do: StreamData.boolean()

  defp round_trip_base(_schemas, %{"t" => "enum", "values" => values}, _depth),
    do: StreamData.member_of(values)

  defp round_trip_base(_schemas, %{"t" => "int"} = schema, _depth), do: round_trip_integer(schema)
  defp round_trip_base(_schemas, %{"t" => "num"} = schema, _depth), do: round_trip_number(schema)
  defp round_trip_base(_schemas, %{"t" => "str"} = schema, _depth), do: round_trip_string(schema)

  defp round_trip_base(schemas, %{"t" => "array"} = schema, depth),
    do: round_trip_array(schemas, schema, depth)

  defp round_trip_base(schemas, %{"t" => "map"} = schema, depth),
    do: round_trip_map(schemas, schema, depth)

  defp round_trip_base(schemas, %{"t" => "union", "variants" => variants}, depth),
    do: StreamData.one_of(Enum.map(variants, &round_trip_generator(schemas, &1, depth)))

  defp round_trip_base(schemas, %{"t" => "object"} = schema, depth),
    do: round_trip_object(schemas, schema, depth)

  defp round_trip_base(_schemas, _schema, _depth), do: round_trip_word()

  defp round_trip_word, do: StreamData.string(?a..?z, min_length: 3, max_length: 8)

  defp round_trip_pad(value, width),
    do: value |> Integer.to_string() |> String.pad_leading(width, "0")

  defp round_trip_key, do: StreamData.map(StreamData.integer(100..999), &"s#{&1}")

  defp round_trip_integer(%{"min" => low, "max" => high, "mult" => step}) do
    first = -Integer.floor_div(-low, step)
    last = Integer.floor_div(high, step)
    StreamData.map(StreamData.integer(first..last), &(&1 * step))
  end

  defp round_trip_integer(%{"min" => low, "max" => high}), do: StreamData.integer(low..high)

  defp round_trip_number(%{"min" => low, "max" => high}) do
    StreamData.map(StreamData.integer(low..high), fn quarters ->
      quarters =
        cond do
          rem(quarters, 4) != 0 -> quarters
          quarters + 1 <= high -> quarters + 1
          quarters - 1 >= low -> quarters - 1
          true -> quarters
        end

      quarters / 4
    end)
  end

  defp round_trip_date do
    StreamData.map(
      StreamData.tuple(
        {StreamData.integer(2000..2030), StreamData.integer(1..12), StreamData.integer(1..28)}
      ),
      fn {year, month, day} ->
        "#{round_trip_pad(year, 4)}-#{round_trip_pad(month, 2)}-#{round_trip_pad(day, 2)}"
      end
    )
  end

  defp round_trip_time do
    StreamData.map(
      StreamData.tuple(
        {StreamData.integer(0..23), StreamData.integer(0..59), StreamData.integer(0..59)}
      ),
      fn {hour, minute, second} ->
        "#{round_trip_pad(hour, 2)}:#{round_trip_pad(minute, 2)}:#{round_trip_pad(second, 2)}"
      end
    )
  end

  defp round_trip_uuid do
    StreamData.map(StreamData.list_of(StreamData.integer(0..15), length: 32), fn digits ->
      digits
      |> Enum.with_index()
      |> Enum.map_join(fn {digit, index} ->
        digit =
          case index do
            12 -> 4
            16 -> 8 + rem(digit, 4)
            _ -> digit
          end

        text = digit |> Integer.to_string(16) |> String.downcase()
        if index in [7, 11, 15, 19], do: text <> "-", else: text
      end)
    end)
  end

  defp round_trip_string(%{"choices" => [_ | _] = choices}), do: StreamData.member_of(choices)

  defp round_trip_string(schema) do
    case schema["fmt"] do
      "date" ->
        round_trip_date()

      "date-time" ->
        StreamData.map(
          StreamData.tuple({round_trip_date(), round_trip_time(), StreamData.integer(0..999)}),
          fn {date, time, millis} -> "#{date}T#{time}.#{round_trip_pad(millis, 3)}Z" end
        )

      "time" ->
        round_trip_time()

      "duration" ->
        StreamData.map(StreamData.integer(1..86_400), &"#{&1}s")

      "uuid" ->
        round_trip_uuid()

      "uri" ->
        StreamData.map(round_trip_word(), &"https://example.com/#{&1}")

      "uri-reference" ->
        StreamData.map(round_trip_word(), &"/#{&1}")

      "uri-template" ->
        StreamData.map(round_trip_word(), &"https://example.com/#{&1}/{id}")

      "email" ->
        StreamData.map(round_trip_word(), &"#{&1}@example.com")

      "hostname" ->
        StreamData.map(round_trip_word(), &"#{&1}.example.com")

      "ipv4" ->
        StreamData.map(
          StreamData.tuple({
            StreamData.integer(1..254),
            StreamData.integer(0..255),
            StreamData.integer(0..255),
            StreamData.integer(1..254)
          }),
          fn {a, b, c, d} -> "#{a}.#{b}.#{c}.#{d}" end
        )

      "ipv6" ->
        StreamData.map(
          StreamData.integer(1..65_535),
          &("2001:db8::" <> String.downcase(Integer.to_string(&1, 16)))
        )

      "byte" ->
        StreamData.map(StreamData.binary(min_length: 1, max_length: 12), &Base.encode64/1)

      "decimal" ->
        StreamData.map(
          StreamData.tuple({StreamData.integer(0..99_999), StreamData.integer(0..99)}),
          fn {whole, fraction} -> "#{whole}.#{round_trip_pad(fraction, 2)}" end
        )

      _ ->
        StreamData.map(round_trip_word(), &round_trip_fit(&1, schema))
    end
  end

  defp round_trip_fit(word, schema) do
    text = String.pad_trailing(word, Map.get(schema, "minLen", 0), "a")

    case schema do
      %{"maxLen" => max} -> String.slice(text, 0, max)
      _ -> text
    end
  end

  defp round_trip_array(schemas, schema, depth) do
    low = schema["minItems"]
    high = if depth >= 3, do: low, else: schema["maxItems"]
    item = round_trip_generator(schemas, schema["items"], depth + 1)

    if schema["unique"] == true do
      StreamData.uniq_list_of(item, min_length: low, max_length: high)
    else
      StreamData.list_of(item, min_length: low, max_length: high)
    end
  end

  defp round_trip_map(schemas, schema, depth) do
    low = schema["minProps"]
    high = if depth >= 3, do: low, else: schema["maxProps"]
    value = round_trip_generator(schemas, schema["values"], depth + 1)
    StreamData.map_of(round_trip_key(), value, min_length: low, max_length: high)
  end

  defp round_trip_object(schemas, schema, depth) do
    props = schema["props"]
    names = Enum.map(props, & &1["name"])

    required =
      for %{"required" => true} = prop <- props,
          into: %{},
          do: {prop["name"], round_trip_generator(schemas, prop["schema"], depth + 1)}

    optional =
      if depth < 3 do
        for %{"required" => false} = prop <- props,
            into: %{},
            do: {prop["name"], round_trip_generator(schemas, prop["schema"], depth + 1)}
      else
        %{}
      end

    extra =
      if Map.has_key?(schema, "extra") and depth < 3 do
        StreamData.map_of(
          round_trip_key(),
          round_trip_generator(schemas, schema["extra"], depth + 1),
          max_length: 2
        )
      else
        StreamData.constant(%{})
      end

    StreamData.map(
      StreamData.tuple(
        {StreamData.fixed_map(required), StreamData.optional_map(optional), extra}
      ),
      fn {fixed, chosen, extras} ->
        extras |> Map.drop(names) |> Map.merge(chosen) |> Map.merge(fixed)
      end
    )
  end
end
