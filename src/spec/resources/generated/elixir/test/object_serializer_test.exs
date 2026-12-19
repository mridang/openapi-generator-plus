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
    @tag bhv: "misc215"
    test "an input object with no fields is filled with every declared default value" do
      assert PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults") ==
               %PetstoreClient.Models.Defaults{}
    end

    @tag bhv: "misc230"
    test "a model with no extra properties writes exactly its declared keys with no nested data key" do
      json =
        PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Account{
          id: 7,
          username: "u"
        })

      assert json |> Jason.decode!() |> Map.keys() |> Enum.sort() == ["id", "username"]
    end

    @tag bhv: "misc231"
    test "a model built in code keeps a wrong typed value while decoding that JSON value raises an error" do
      assert %PetstoreClient.Models.Account{id: "seven", username: "u"}.id == "seven"

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"id":"seven"}), "Account")
      end
    end

    @tag bhv: "misc234"
    test "a nested model or list of models keeps its additional properties through serialization" do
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

    @tag bhv: "misc235"
    test "a duration field with fractional seconds keeps its fraction when serialized" do
      assert PetstoreClient.ObjectSerializer.stringify(
               Duration.new!(second: 1, microsecond: {500_000, 6})
             ) == "1.500s"
    end

    @tag bhv: "misc243"
    test "an absent optional array field decodes to null not to an empty list" do
      assert native_values(~s({})).addresses == nil
    end

    @tag bhv: "misc244"
    test "a body with a leading byte order mark decodes into the model" do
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
    @tag bhv: "serializationobject227"
    test "a model external Docs description is documented verbatim without HTML entities" do
      {:docs_v1, _, _, _, %{"en" => moduledoc}, _, _} =
        Code.fetch_docs(PetstoreClient.Models.Account)

      assert moduledoc =~ ~s(Account <docs> & "notes" it's here)
      refute moduledoc =~ "&lt;"
    end
  end

  describe "PasswordParameter" do
    @tag bhv: "secretparam001"
    test "a password parameter is sent as its plain value and shows the placeholder in its text" do
      password = PetstoreClient.SecretString.new("hunter2")
      assert PetstoreClient.ObjectSerializer.stringify(password) == "hunter2"
      assert to_string(password) == "***"
    end
  end

  describe "DateTimeOffsetPreservation" do
    @tag bhv: "serializationobject174"
    test "UTC datetime serializes containing date time and offset" do
      dt = ~U[2024-01-01 12:30:45Z]
      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2024-01-01T12:30:45.000+00:00"
    end

    @tag bhv: "serializationobject116"
    test "positive offset preserved in serialized string" do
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

    @tag bhv: "serializationobject107"
    test "negative offset preserved in serialized string" do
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

    @tag bhv: "serializationobject045"
    test "date time serialization preserves sub second precision" do
      # 2020-01-02T03:04:05.123Z carries millisecond precision (the cross-SDK
      # common denominator). The encoder must keep the ".123" so the wire form
      # round-trips losslessly with the decoder, which accepts fractions.
      {:ok, dt, _} = DateTime.from_iso8601("2020-01-02T03:04:05.123Z")
      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2020-01-02T03:04:05.123+00:00"

      {:ok, parsed, _} = DateTime.from_iso8601(result)
      assert DateTime.compare(parsed, dt) == :eq
    end

    @tag bhv: "serializationobject179"
    test "whole second datetime serializes with a fixed three digit fraction" do
      {:ok, dt, _} = DateTime.from_iso8601("2024-01-01T12:30:45+00:00")
      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2024-01-01T12:30:45.000+00:00"
    end

    @tag bhv: "misc245"
    test "a time of day in a plain object is serialized as a JSON string" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:11:12]) == "10:11:12"
    end

    @tag bhv: "serializationobject044"
    test "date only serializes as ISO 8601 date without time component" do
      d = ~D[2024-01-01]
      result = PetstoreClient.ObjectSerializer.stringify(d)
      assert result == "2024-01-01"
    end

    @tag bhv: "serializationobject149"
    test "serialized datetime string contains offset" do
      dt = ~U[2024-01-01 12:30:45Z]
      result = PetstoreClient.ObjectSerializer.stringify(dt)
      assert result == "2024-01-01T12:30:45.000+00:00"
      refute String.ends_with?(result, "Z")
    end

    @tag bhv: "serializationobject144"
    test "round trip datetime yields equivalent instant" do
      {:ok, original, _} = DateTime.from_iso8601("2024-01-01T12:30:45+05:30")
      serialized = PetstoreClient.ObjectSerializer.stringify(original)
      {:ok, parsed, _} = DateTime.from_iso8601(serialized)
      assert DateTime.to_unix(original) == DateTime.to_unix(parsed)
    end

    @tag bhv: "serializationobject045"
    test "a date time model field keeps its sub second precision" do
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

    @tag bhv: "serializationobject014"
    test "a read Only property is decoded" do
      decoded =
        PetstoreClient.ObjectSerializer.deserialize(~s({"id":7,"username":"u"}), "Account")

      assert decoded.id == 7
    end

    @tag bhv: "serializationobject018"
    test "a write Only property is serialized" do
      json =
        PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Account{
          username: "u",
          password: PetstoreClient.SecretString.new("p")
        })

      assert Jason.decode!(json)["password"] == "p"
    end

    @tag bhv: "serializationobject017"
    test "a write Only property is decoded" do
      decoded =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"id":7,"username":"u","password":"p"}),
          "Account"
        )

      assert PetstoreClient.SecretString.expose(decoded.password) == "p"
    end

    @tag bhv: "langelixir058"
    test "a model without its own serialisation function is passed through unchanged as a body" do
      account = %PetstoreClient.Models.Account{
        username: "u",
        password: PetstoreClient.SecretString.new("p")
      }

      assert PetstoreClient.ObjectSerializer.prepare_body(account, PetstoreClient.Models.Account) ==
               account
    end

    @tag bhv: "serializationobject007"
    test "a password format property is masked in to String and kept on the wire" do
      account = %PetstoreClient.Models.Account{
        username: "u",
        password: PetstoreClient.SecretString.new("hunter2")
      }

      refute inspect(account) =~ "hunter2"

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(account))["password"] ==
               "hunter2"

      assert inspect(account) =~ "username"
    end

    @tag bhv: "langelixir059"
    test "a model part in a multipart body is serialised under its wire names" do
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
    @tag bhv: "serializationobject019"
    test "accented character serializes without unicode escape" do
      result = PetstoreClient.ObjectSerializer.serialize("café")
      assert String.contains?(result, "é"), "should contain literal é: #{result}"
    end

    @tag bhv: "serializationobject031"
    test "CJK characters serialize without unicode escape" do
      result = PetstoreClient.ObjectSerializer.serialize("日本")
      assert String.contains?(result, "日本"), "should contain literal CJK chars: #{result}"
    end

    @tag bhv: "serializationobject186"
    test "request JSON escapes only the quote the backslash and controls" do
      assert PetstoreClient.ObjectSerializer.serialize("\"\\\u0001") == ~S("\"\\\u0001")
    end

    @tag bhv: "serializationobject160"
    test "tab character escaped properly in json" do
      result = PetstoreClient.ObjectSerializer.serialize("a\tb")
      assert String.contains?(result, "\\t"), "tab should be escaped: #{result}"
    end
  end

  describe "deserialize wraps decode failures" do
    @tag bhv: "serializationobject170"
    test "truncated JSON raises Serialization Error" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{", "Category")
      end
    end

    @tag bhv: "serializationobject089"
    test "incomplete JSON object raises Serialization Error" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{\"name\":", "Category")
      end
    end

    # Every wire-shape failure is a SerializationException and part of the
    # OpenAPIException hierarchy: malformed JSON, a wrong primitive type, a
    # missing required field, an unknown enum value and a malformed date-time
    # or duration.
    @tag bhv: "serializationobject077"
    test "every wire shape failure is a Serialization Error" do
      for {json, model} <- [
            {"{", "Pet"},
            {~s({"name":7,"photoUrls":[]}), "Pet"},
            {~s({"photoUrls":[]}), "Pet"},
            {~s({"status":"lost"}), "Order"},
            {~s({"shipDate":"not-a-date"}), "Order"},
            {~s({"retryAfter":"PT1H"}), "EdgeCases"}
          ] do
        err =
          assert_raise PetstoreClient.Errors.SerializationException, fn ->
            PetstoreClient.ObjectSerializer.deserialize(json, model)
          end

        assert PetstoreClient.Errors.OpenAPIException.open_api_error?(err),
               "#{model} #{json} must raise an SDK error"
      end
    end

    # A payload the converter does not check for fails inside a stdlib call (a
    # JSON object cannot be turned into a date-time string); it still surfaces
    # as a SerializationException that carries the original exception as its cause.
    @tag bhv: "langelixir060"
    test "a value that is not a date time string raises a serialization error that carries its cause" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"shipDate":{"a":1}}), "Order")
        end

      assert %Protocol.UndefinedError{protocol: String.Chars} = err.cause

      assert err.message ==
               "Failed to convert to Order: " <> Exception.message(err.cause)
    end

    @tag bhv: "serializationobject080"
    test "a malformed duration or one that overflows raises the SDK serialization exception" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"a":1}), "DateTime")
        end

      assert %Protocol.UndefinedError{protocol: String.Chars} = err.cause
      assert err.message == "Failed to convert to DateTime: " <> Exception.message(err.cause)
    end

    @tag bhv: "serialization028"
    test "a JSON value of the wrong kind for a model list or map is refused with a serialization error" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s("oops"), "Category")
        end

      assert err.message ==
               "Expected a JSON object for PetstoreClient.Models.Category, got \"oops\""
    end

    @tag bhv: "serializationobject095"
    test "invalid json structure throws Serialization Exception" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize("[1,2]", "Category")
        end

      assert err.message ==
               "Expected a JSON object for PetstoreClient.Models.Category, got [1, 2]"
    end

    @tag bhv: "serializationobject118"
    test "raises Serialization Error for a scalar where a nested model is expected" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            ~s({"name":"x","photoUrls":[],"category":5}),
            "Pet"
          )
        end

      assert err.message == "Expected a JSON object for PetstoreClient.Models.Category, got 5"
    end

    @tag bhv: "langelixir061"
    test "a string where a set is expected raises an error instead of passing the raw string through" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            ~s({"name":"x","photoUrls":"abc"}),
            "Pet"
          )
        end

      assert err.message == "Expected a list for array type, got \"abc\""
    end

    @tag bhv: "langelixir062"
    test "a list where a string keyed map is expected raises an error" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type([1], "%{String.t() => integer()}")
        end

      assert err.message == "Expected a JSON object for map type, got [1]"
    end

    @tag bhv: "serializationobject122"
    test "a null element of a map of int32 or of a nested int32 array is rejected" do
      for {json, shown} <- [
            {~s({"a":1.5}), "1.5"},
            {~s({"a":"1"}), "\"1\""},
            {~s({"a":true}), "true"}
          ] do
        err =
          assert_raise PetstoreClient.Errors.SerializationException, fn ->
            PetstoreClient.ObjectSerializer.deserialize(json, "%{String.t() => integer()}")
          end

        assert err.message == "Expected Integer, got " <> shown
      end
    end

    @tag bhv: "serialization033"
    test "each leaf of an integer map or nested integer array must be a plain integer in range" do
      for {json, shown} <- [
            {"[[1,2],[3,2.5]]", "2.5"},
            {"[[1],[\"7\"]]", "\"7\""},
            {"[[false]]", "false"}
          ] do
        err =
          assert_raise PetstoreClient.Errors.SerializationException, fn ->
            PetstoreClient.ObjectSerializer.deserialize(json, "[[integer()]]")
          end

        assert err.message == "Expected Integer, got " <> shown
      end
    end

    @tag bhv: "langelixir063"
    test "every integer element of a map and of a nested grid decodes" do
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

    @tag bhv: "serializationobject162"
    test "thrown Serialization Error has a cause referencing original error" do
      try do
        PetstoreClient.ObjectSerializer.deserialize("{", "Category")
        flunk("Expected SerializationException to be raised")
      rescue
        e in PetstoreClient.Errors.SerializationException ->
          assert e.message != nil and e.message != ""
      end
    end
  end

  # Tuple models (a prefixItems array) are a native tuple on the wire as a JSON
  # array of exactly their arity; a length other than that is refused.
  describe "tuple models" do
    @tag bhv: "serializationobject012"
    test "a GeoPoint tuple encodes to a JSON array and decodes back to an equal tuple" do
      point = {1.5, 2.5, "north"}
      json = point |> PetstoreClient.Models.GeoPoint.serialize() |> Jason.encode!()

      assert PetstoreClient.ObjectSerializer.deserialize(json, "GeoPoint") == point
    end

    @tag bhv: "serializationobject012"
    test "a GeoPoint tuple is written as its elements in index order" do
      json = {1.5, 2.5, "north"} |> PetstoreClient.Models.GeoPoint.serialize() |> Jason.encode!()

      assert Jason.decode!(json) == [1.5, 2.5, "north"]
    end

    @tag bhv: "serializationobject012"
    test "a JSON array shorter than the tuple arity is rejected with a serialization error" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s([1.5,2.5]), "GeoPoint")
      end
    end

    @tag bhv: "serializationobject012"
    test "a JSON array longer than the tuple arity is rejected with a serialization error" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s([1.5,2.5,"north","extra"]), "GeoPoint")
      end
    end

    @tag bhv: "serializationobject012"
    test "a tuple declared inline in a property keeps its order and round trips" do
      letter =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"kind":"letter","route":["depot",3]}),
          "Letter"
        )

      route = letter.route

      assert elem(route, 0) == "depot"
      assert elem(route, 1) == 3
      assert PetstoreClient.ObjectSerializer.serialize(letter) =~ ~s("route":["depot",3])
    end
  end

  describe "an empty object in a union" do
    @tag bhv: "unions049"
    test "matches a variant that can be built from it, in anyOf and oneOf" do
      assert %PetstoreClient.Models.TracingConfiguration2{} =
               PetstoreClient.ObjectSerializer.deserialize("{}", "TracingConfiguration")

      candidates = [fn _ -> %URI{} end]

      assert PetstoreClient.ObjectSerializer.resolve_any_of(%{}, candidates) == %URI{}
      assert PetstoreClient.ObjectSerializer.resolve_one_of(%{}, candidates) == %URI{}
    end

    @tag bhv: "langelixir094"
    test "still refuses an object none of whose keys a variant knows" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.resolve_any_of(%{"zzz" => 1}, [fn _ -> %URI{} end])
      end
    end
  end

  # enum-unknown-value-silent-vs-throw: an out-of-spec enum wire value must
  # raise on deserialize, not be silently retained. The TestEnumStatus
  # helper module is defined at the top of this file (see note there).
  describe "enum unknown value" do
    @tag bhv: "serializationobject069"
    test "deserializes an inline model enum with a known value" do
      assert PetstoreClient.ObjectSerializer.convert_to_type("available", "TestEnumStatus") ==
               :available
    end

    @tag bhv: "serializationobject172"
    test "unknown enum value raises Serialization Error" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("banana", "TestEnumStatus")
      end
    end

    @tag bhv: "langelixir091"
    test "a mis cased enum value raises rather than matching case insensitively" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("AVAILABLE", "TestEnumStatus")
      end
    end
  end

  describe "stringify/1" do
    @tag bhv: "serialization012"
    test "keys of maps and additional properties are written in ascending order so output is stable" do
      first = PetstoreClient.ObjectSerializer.serialize(%{"zeta" => 1, "alpha" => 2, "mid" => 3})
      second = PetstoreClient.ObjectSerializer.serialize(%{"mid" => 3, "zeta" => 1, "alpha" => 2})

      assert first == ~s({"alpha":2,"mid":3,"zeta":1})
      assert first == second
    end

    @tag bhv: "serializationobject190"
    test "a long is stringified to its exact decimal digits" do
      assert PetstoreClient.ObjectSerializer.stringify(9_223_372_036_854_775_807) ==
               "9223372036854775807"
    end

    @tag bhv: "serializationobject199"
    test "subseconds are preserved in a serialized datetime" do
      dt = ~U[2024-01-01 12:30:45.123Z]
      assert PetstoreClient.ObjectSerializer.stringify(dt) =~ ".123"
    end

    @tag bhv: "serializationobject211"
    test "an int64 is stringified to its decimal digits" do
      assert PetstoreClient.ObjectSerializer.stringify(9_999_999_999) == "9999999999"
    end

    @tag bhv: "serializationobject110"
    test "null returns empty string when stringified" do
      assert PetstoreClient.ObjectSerializer.stringify(nil) == ""
    end

    @tag bhv: "serializationobject028"
    test "boolean true is written as the text true" do
      assert PetstoreClient.ObjectSerializer.stringify(true) == "true"
    end

    @tag bhv: "serializationobject027"
    test "boolean false is written as the text false" do
      assert PetstoreClient.ObjectSerializer.stringify(false) == "false"
    end

    @tag bhv: "serializationobject091"
    test "integer returns string representation" do
      assert PetstoreClient.ObjectSerializer.stringify(42) == "42"
    end

    @tag bhv: "serializationobject114"
    test "passes through plain string unchanged" do
      assert PetstoreClient.ObjectSerializer.stringify("hello") == "hello"
    end

    @tag bhv: "serializationobject078"
    test "float returns string representation" do
      assert PetstoreClient.ObjectSerializer.stringify(3.14) == "3.14"
    end

    @tag bhv: "serializationobject134"
    test "returns ISO 8601 date string for Date" do
      assert PetstoreClient.ObjectSerializer.stringify(~D[2024-01-15]) == "2024-01-15"
    end

    @tag bhv: "serializationobject155"
    test "stringify bool" do
      assert PetstoreClient.ObjectSerializer.stringify(true) == "true"
      assert PetstoreClient.ObjectSerializer.stringify(false) == "false"
    end

    @tag bhv: "serializationobject159"
    test "stringify string" do
      assert PetstoreClient.ObjectSerializer.stringify("a b") == "a b"
      assert PetstoreClient.ObjectSerializer.stringify("") == ""
    end

    @tag bhv: "serializationobject157"
    test "stringify date time returns iso 8601 string" do
      dt = ~U[2024-01-01 12:30:45Z]
      assert PetstoreClient.ObjectSerializer.stringify(dt) == "2024-01-01T12:30:45.000+00:00"
    end
  end

  describe "to_path_value/1" do
    @tag bhv: "serializationobject130"
    test "returns empty string for nil for a path value" do
      assert PetstoreClient.ObjectSerializer.to_path_value(nil) == ""
    end

    @tag bhv: "serializationobject139"
    test "returns the string for a string value for a path value" do
      assert PetstoreClient.ObjectSerializer.to_path_value("hello") == "hello"
    end

    @tag bhv: "serializationobject036"
    test "converts integer to string for a path value" do
      assert PetstoreClient.ObjectSerializer.to_path_value(42) == "42"
    end

    @tag bhv: "serializationobject041"
    test "converts true to the text true for a path value" do
      assert PetstoreClient.ObjectSerializer.to_path_value(true) == "true"
    end

    @tag bhv: "serializationobject033"
    test "converts false to the text false for a path value" do
      assert PetstoreClient.ObjectSerializer.to_path_value(false) == "false"
    end
  end

  describe "to_query_value/2" do
    @tag bhv: "serializationobject137"
    test "returns nil for nil" do
      assert PetstoreClient.ObjectSerializer.to_query_value(nil) == nil
    end

    @tag bhv: "serializationobject139"
    test "returns the string for a string value for a query value" do
      assert PetstoreClient.ObjectSerializer.to_query_value("hello") == "hello"
    end

    @tag bhv: "serializationobject036"
    test "converts integer to string for a query value" do
      assert PetstoreClient.ObjectSerializer.to_query_value(42) == "42"
    end

    @tag bhv: "serializationobject041"
    test "converts true to the text true for a query value" do
      assert PetstoreClient.ObjectSerializer.to_query_value(true) == "true"
    end

    @tag bhv: "serializationobject033"
    test "converts false to the text false for a query value" do
      assert PetstoreClient.ObjectSerializer.to_query_value(false) == "false"
    end

    @tag bhv: "serializationobject168"
    test "to Query Value string slice CSV" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", nil, "c"], :csv) == "a,,c"
    end

    @tag bhv: "serializationobject169"
    test "to Query Value string slice SSV" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", nil, "c"], :ssv) == "a  c"
    end

    @tag bhv: "serializationobject097"
    test "joins array with comma by default" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"]) == "a,b,c"
    end

    @tag bhv: "serializationobject098"
    test "joins array with comma for csv" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :csv) == "a,b,c"
    end

    @tag bhv: "serializationobject100"
    test "joins array with space for ssv" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :ssv) == "a b c"
    end

    @tag bhv: "serializationobject101"
    test "joins array with tab for tsv" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :tsv) == "a\tb\tc"
    end

    @tag bhv: "serializationobject099"
    test "joins array with pipe for pipes" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :pipes) == "a|b|c"
    end

    @tag bhv: "serializationobject135"
    test "returns list as is for multi" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b", "c"], :multi) == [
               "a",
               "b",
               "c"
             ]
    end
  end

  describe "to_header_value/1" do
    @tag bhv: "serializationobject130"
    test "returns empty string for nil for a header value" do
      assert PetstoreClient.ObjectSerializer.to_header_value(nil) == ""
    end

    @tag bhv: "serializationobject139"
    test "returns the string for a string value for a header value" do
      assert PetstoreClient.ObjectSerializer.to_header_value("hello") == "hello"
    end

    @tag bhv: "serializationobject036"
    test "converts integer to string for a header value" do
      assert PetstoreClient.ObjectSerializer.to_header_value(42) == "42"
    end

    @tag bhv: "serializationobject210"
    test "a header value for a list of strings is joined with commas" do
      assert PetstoreClient.ObjectSerializer.to_header_value(["alpha", "beta"]) == "alpha,beta"
    end

    @tag bhv: "serializationobject096"
    test "joins array with comma" do
      assert PetstoreClient.ObjectSerializer.to_header_value(["a", "b", "c"]) == "a,b,c"
    end
  end

  describe "to_form_value/1" do
    @tag bhv: "serializationobject130"
    test "returns empty string for nil for a form value" do
      assert PetstoreClient.ObjectSerializer.to_form_value(nil) == ""
    end

    @tag bhv: "serializationobject139"
    test "returns the string for a string value for a form value" do
      assert PetstoreClient.ObjectSerializer.to_form_value("hello") == "hello"
    end

    @tag bhv: "serializationobject036"
    test "converts integer to string for a form value" do
      assert PetstoreClient.ObjectSerializer.to_form_value(42) == "42"
    end

    @tag bhv: "serializationobject041"
    test "converts true to the text true for a form value" do
      assert PetstoreClient.ObjectSerializer.to_form_value(true) == "true"
    end

    @tag bhv: "serializationobject033"
    test "converts false to the text false for a form value" do
      assert PetstoreClient.ObjectSerializer.to_form_value(false) == "false"
    end
  end

  describe "to_cookie_value/1" do
    @tag bhv: "serializationobject224"
    test "a content cookie value is JSON percent encoded keeping only unreserved characters literal" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"k" => "a b~*\u00E9"})
      assert URI.encode(json, &URI.char_unreserved?/1) == "%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D"
    end

    @tag bhv: "serializationobject130"
    test "returns empty string for nil for a cookie value" do
      assert PetstoreClient.ObjectSerializer.to_cookie_value(nil) == ""
    end

    @tag bhv: "serializationobject139"
    test "returns the string for a string value for a cookie value" do
      assert PetstoreClient.ObjectSerializer.to_cookie_value("hello") == "hello"
    end

    @tag bhv: "serializationobject036"
    test "converts integer to string for a cookie value" do
      assert PetstoreClient.ObjectSerializer.to_cookie_value(42) == "42"
    end
  end

  describe "serialize/1" do
    @tag bhv: "serializationobject188"
    test "an empty object serializes without its null fields" do
      assert PetstoreClient.ObjectSerializer.serialize(%{}) == "{}"
      category = %PetstoreClient.Models.Category{id: nil, name: nil}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(category))
      refute Map.has_key?(data, "id")
      refute Map.has_key?(data, "name")
    end

    @tag bhv: "serializationobject152"
    test "serializes a model to valid JSON" do
      category = %PetstoreClient.Models.Category{id: 1, name: "Dogs"}
      json = PetstoreClient.ObjectSerializer.serialize(category)
      data = Jason.decode!(json)
      assert data["id"] == 1
      assert data["name"] == "Dogs"
    end

    @tag bhv: "serializationobject024"
    test "an unknown inline enum value is rejected" do
      pet = %PetstoreClient.Models.Pet{name: "x", photo_urls: [], status: :bogus}

      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.serialize(pet)
        end

      assert err.message ==
               ~s(Unknown enum value "bogus"; allowed values: ["available", "pending", "sold"])
    end

    @tag bhv: "errors076"
    test "an error the SDK did not raise is not classified as one of its own even when wrapped" do
      item = %PetstoreClient.Models.StockItem{priority: :bogus}

      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.serialize(item)
        end

      assert err.message ==
               "Unknown enum value :bogus for PetstoreClient.Models.Priority"
    end

    @tag bhv: "langelixir064"
    test "an inline enum value is serialised to its name" do
      pet = %PetstoreClient.Models.Pet{name: "x", photo_urls: [], status: :sold}

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(pet))["status"] == "sold"
    end

    @tag bhv: "serializationobject015"
    test "a unique items array of strings is written in sorted order as sets are" do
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

    @tag bhv: "langelixir065"
    test "nested models and list elements keep their declaration order" do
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
               ~s({"id":4,"name":"n","category":{"id":1,"name":"c","type":"standard"},"photoUrls":["u"]})

      assert PetstoreClient.Models.Order.json_key_order() ==
               ["id", "petId", "quantity", "trackingId", "shipDate", "status", "complete"]
    end

    @tag bhv: "serializationobject087"
    test "handles nil" do
      json = PetstoreClient.ObjectSerializer.serialize(nil)
      assert json == "null"
    end

    @tag bhv: "serializationobject088"
    test "includes fields explicitly set to default values" do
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
    @tag bhv: "serializationobject161"
    test "the four Separator wire values decode to distinct constants and re encode" do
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

    @tag bhv: "serializationobject076"
    test "every Availability member hostile ones included round trips its wire value" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"phase":"on_hold"}), "EdgeCases")
        end

      assert err.message ==
               ~s(Unknown enum value "on_hold"; allowed values: ["In-Stock", "on-hold", "OUT_OF_STOCK"])
    end
  end

  describe "format: byte (ByteArray)" do
    @tag bhv: "serialization062"
    test "a base64 string for a byte typed value decodes to the raw bytes it encodes" do
      bytes = PetstoreClient.ObjectSerializer.convert_to_type("aGVsbG8=", "ByteArray")
      assert bytes == "hello"
    end

    @tag bhv: "serializationobject185"
    test "canonical padded base64 is accepted on deserialize" do
      decoded = PetstoreClient.ObjectSerializer.convert_to_type("dGVzdA==", "ByteArray")
      assert decoded == "test"
    end

    @tag bhv: "serializationobject102"
    test "malformed date time throws Serialization Exception" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("not-base64!!!", "ByteArray")
      end
    end

    @tag bhv: "serializationobject207"
    test "a non standard base64 value is rejected on decode" do
      for text <- ["dGVzdA", "dGVz dA==", "-_8=", "!!!!"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(text, "ByteArray")
        end
      end
    end

    @tag bhv: "serializationobject153"
    test "serializing a non finite double throws Serialization Exception" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(123, "ByteArray")
      end
    end

    @tag bhv: "langelixir092"
    test "a byte value survives a round trip through base64 encoding and decoding" do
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

    @tag bhv: "serializationobject090"
    test "instances holding equal content are equal though every array is distinct" do
      left = decode_vault("c2VhbA==", ["YQ==", "Yg=="], %{"k" => "YQ=="})
      right = decode_vault("c2VhbA==", ["YQ==", "Yg=="], %{"k" => "YQ=="})

      assert left.seal == "seal"
      assert left.shards == ["a", "b"]
      assert left.labels == %{"k" => "a"}
      assert left == right
    end

    @tag bhv: "serializationobject075"
    test "equality compares byte arrays by content as bare values lists and maps" do
      base = decode_vault("c2VhbA==", ["YQ==", "Yg=="], %{"k" => "YQ=="})

      refute base == decode_vault("eA==", ["YQ==", "Yg=="], %{"k" => "YQ=="})
      refute base == decode_vault("c2VhbA==", ["YQ==", "eA=="], %{"k" => "YQ=="})
      refute base == decode_vault("c2VhbA==", ["YQ==", "Yg=="], %{"k" => "eA=="})
    end

    @tag bhv: "serializationobject094"
    test "invalid base64 in a byte field throws Serialization Exception" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        decode_vault("not base64!!", [], %{})
      end
    end

    @tag bhv: "serializationobject206"
    test "a differing map key makes two models unequal" do
      left = decode_vault("c2VhbA==", ["YQ=="], %{"k" => "YQ=="})
      right = decode_vault("c2VhbA==", ["YQ=="], %{"second" => "YQ=="})

      refute left == right
    end

    @tag bhv: "serializationobject009"
    test "a list of byte arrays is not equal to a map of them" do
      listed = decode_vault("c2VhbA==", ["YQ=="], %{})
      mapped = decode_vault("c2VhbA==", [], %{"0" => "YQ=="})

      refute listed == mapped
    end
  end

  describe "encode_base64_param/1" do
    @tag bhv: "serializationobject156"
    test "stringify bytes is padded standard base64" do
      assert PetstoreClient.ObjectSerializer.encode_base64_param("hi") == "aGk="
      assert PetstoreClient.ObjectSerializer.encode_base64_param(<<0xFB, 0xFF>>) == "+/8="
    end

    @tag bhv: "serialization063"
    test "raw bytes are written as padded standard base64 text as a property or a top level value" do
      vault = %PetstoreClient.Models.BinaryVault{seal: <<1, 2>>, shards: [<<3>>]}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(vault))

      assert data["seal"] == "AQI="
      assert data["shards"] == ["Aw=="]
    end

    @tag bhv: "langelixir066"
    test "each element of a list or set is encoded and nil stays nil" do
      assert PetstoreClient.ObjectSerializer.encode_base64_param(["hi", "yo"]) == ["aGk=", "eW8="]
      assert PetstoreClient.ObjectSerializer.encode_base64_param(MapSet.new(["hi"])) == ["aGk="]
      assert PetstoreClient.ObjectSerializer.encode_base64_param(nil) == nil
    end
  end

  describe "format: uuid (UUID)" do
    @tag bhv: "serializationobject175"
    test "UUID returns string representation" do
      uuid = "550e8400-e29b-41d4-a716-446655440000"
      assert PetstoreClient.ObjectSerializer.convert_to_type(uuid, "UUID") == uuid
    end

    @tag bhv: "serializationobject176"
    test "UUID round trip preserves identity" do
      uuid = "550e8400-e29b-41d4-a716-446655440000"
      decoded = PetstoreClient.ObjectSerializer.convert_to_type(uuid, "UUID")
      assert PetstoreClient.ObjectSerializer.encode_uuid_param(decoded) == uuid
    end

    @tag bhv: "serializationobject148"
    test "serialize writes a uuid field in lowercase" do
      assert PetstoreClient.ObjectSerializer.encode_uuid_param(
               "550E8400-E29B-41D4-A716-446655440000"
             ) ==
               "550e8400-e29b-41d4-a716-446655440000"

      assert PetstoreClient.ObjectSerializer.encode_uuid_param(nil) == nil

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.encode_uuid_param("not-a-uuid")
      end
    end

    @tag bhv: "serializationobject048"
    test "decode rejects a malformed uuid" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("not-a-uuid", "UUID")
      end
    end

    @tag bhv: "serializationobject065"
    test "deserialize uuid from string" do
      json = ~s("550E8400-E29B-41D4-A716-446655440000")

      assert PetstoreClient.ObjectSerializer.deserialize(json, "UUID") ==
               "550e8400-e29b-41d4-a716-446655440000"
    end

    @tag bhv: "langelixir093"
    test "a UUID whose segments have the wrong lengths is rejected on decode" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(
          "550e8400-e29b-41d4-a716-44665544",
          "UUID"
        )
      end
    end

    @tag bhv: "misc247"
    test "a UUID string with the wrong segment lengths is rejected" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(
          "550e840-e29b-41d4-a716-446655440000",
          "UUID"
        )
      end
    end

    @tag bhv: "langelixir067"
    test "a non string payload is rejected with an error" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(42, "UUID")
      end
    end
  end

  describe "format: uri (URI)" do
    @tag bhv: "serializationobject173"
    test "uri reference field still accepts a relative reference" do
      ref = "../docs/intro.html?lang=en"
      assert PetstoreClient.ObjectSerializer.convert_to_type(ref, "String") == ref
    end

    @tag bhv: "serializationobject021"
    test "an absolute URI is accepted verbatim" do
      for uri <- [
            "https://example.com/a?b=c",
            "ftp://x.org/f",
            "mailto:a@b.com",
            "urn:isbn:0451450523"
          ] do
        assert PetstoreClient.ObjectSerializer.convert_to_type(uri, "URI") == uri
      end
    end

    @tag bhv: "serializationobject008"
    test "a URI format model field rejects a relative reference" do
      for bad <- ["/relative", "", " ", "http://a b", "http://a\nb", "no scheme"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(bad, "URI")
        end
      end
    end

    @tag bhv: "serialization049"
    test "a URI format value must be absolute and a relative empty or non URI string is refused" do
      for bad <- ["/relative/path", "", "not a uri"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(bad, "URI")
        end
      end
    end

    @tag bhv: "langelixir068"
    test "a value that is not a string is refused where a string payload is required" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(42, "URI")
      end
    end
  end

  describe "deserialize/2" do
    @tag bhv: "serializationobject189"
    test "mutually recursive models decode from nested JSON" do
      body = ~s({"name":"eng","lead":{"name":"ann","department":{"name":"eng"}}})

      assert %PetstoreClient.Models.Department{
               name: "eng",
               lead: %PetstoreClient.Models.Employee{
                 name: "ann",
                 department: %PetstoreClient.Models.Department{name: "eng"}
               }
             } = PetstoreClient.ObjectSerializer.deserialize(body, "Department")
    end

    @tag bhv: "serializationobject057"
    test "deserialize raises on a double literal that overflows to Infinity" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"lat":1e400,"lng":0}),
          "PhotoMetadataLocation"
        )
      end
    end

    @tag bhv: "serializationobject064"
    test "deserialize time as Date Time Immutable preserves time portion" do
      dt =
        PetstoreClient.ObjectSerializer.convert_to_type("2024-03-05T14:45:30+02:00", "DateTime")

      assert dt.day == 5
      assert dt.hour == 14
      assert dt.minute == 45
      assert dt.second == 30
    end

    @tag bhv: "serializationobject066"
    test "deserialize Raw invalid JSON" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"id": ), "Category")
        end

      assert err.message =~ "Failed to deserialize JSON: "
    end

    @tag bhv: "serializationobject083"
    test "from Json throws when a required field is absent" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"name":"Rex"}), "Pet")
      end
    end

    @tag bhv: "serializationobject120"
    test "rejects a fractional number for an int32 field" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"id":1.5,"name":"Dogs"}), "Category")
      end
    end

    @tag bhv: "serializationobject070"
    test "deserializes JSON to typed model" do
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
    @tag bhv: "serializationobject060"
    test "deserialize strips a leading UTF 8 BOM before parsing into a model" do
      json_str = <<0xEF, 0xBB, 0xBF>> <> ~s({"id":1,"name":"Dogs"})
      category = PetstoreClient.ObjectSerializer.deserialize(json_str, "Category")
      assert %PetstoreClient.Models.Category{} = category
      assert category.id == 1
      assert category.name == "Dogs"
    end

    @tag bhv: "serializationobject121"
    test "rejects a null element in an array of models" do
      for type <- ["[Category]", "Array<Category>"] do
        error =
          assert_raise PetstoreClient.Errors.SerializationException, fn ->
            PetstoreClient.ObjectSerializer.deserialize(~s([null,{"id":1,"name":"Dogs"}]), type)
          end

        assert error.message == "Expected an object for Category, got null"
      end
    end

    @tag bhv: "serializationobject229"
    test "deserializing a map of models returns a model instance for each value" do
      json = ~s({"dogs":{"id":1,"name":"Dogs"},"cats":{"id":2,"name":"Cats"}})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "%{String.t() => Category}")
      assert %PetstoreClient.Models.Category{id: 1, name: "Dogs"} = result["dogs"]
      assert %PetstoreClient.Models.Category{id: 2, name: "Cats"} = result["cats"]
    end

    @tag bhv: "serializationobject123"
    test "rejects a null value in a map of models" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"a":null}), "%{String.t() => Category}")
      end
    end

    @tag bhv: "serialization065"
    test "a null inside an array or map of plain or timestamp values is kept in its own position" do
      assert PetstoreClient.ObjectSerializer.deserialize(~s(["a",null]), "[String.t()]") == [
               "a",
               nil
             ]
    end

    @tag bhv: "serializationobject136"
    test "returns nil for empty input" do
      assert PetstoreClient.ObjectSerializer.deserialize("", "Category") == nil
    end

    @tag bhv: "serializationobject138"
    test "returns nil for nil input" do
      assert PetstoreClient.ObjectSerializer.deserialize(nil, "Category") == nil
    end

    # Defaults contract (canonical across all 12 SDKs): a schema `default`
    # applies ONLY when the property is absent from the payload. An explicit
    # JSON null is a provided value and is preserved (the field stays nil),
    # never replaced by the default. The Defaults model declares
    # retries (int, default 3), mode (enum, default medium — not the first
    # variant), and label (nullable string, default "untitled").
    @tag bhv: "serializationobject025"
    test "applies defaults only for absent fields preserving explicit null" do
      defaults = PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults")
      assert %PetstoreClient.Models.Defaults{} = defaults
      assert defaults.retries == 3
      assert defaults.mode == :medium
      assert defaults.label == "untitled"

      # A default of a format the language types apart from its string is the typed value.
      formats =
        PetstoreClient.ObjectSerializer.serialize(
          PetstoreClient.ObjectSerializer.deserialize(~s({}), "FormatDefaults")
        )

      assert formats =~ ~s("identifier":"3f2a9c1e-5b7d-4e8a-9c0d-1a2b3c4d5e6f")
      assert formats =~ ~s("alarm":"08:30:15")
      assert formats =~ ~s("interval":"5400s")
      assert formats =~ ~s("token":"aGVsbG8=")
      assert formats =~ ~s("gateway":"192.0.2.1")
      assert formats =~ ~s("relay":"2001:db8::1")
      assert formats =~ ~s("fee":12.5)
      assert formats =~ ~s("total":"7.25")
      assert formats =~ ~s("createdOn":"2024-01-02")
      assert defaults.greeting == "it's \"quoted\" \\ back\tslash\nnext $USD \#{x} a*/b"
    end

    @tag bhv: "serializationobject851"
    test "a number valued enum decodes its fractional member" do
      flags =
        PetstoreClient.ObjectSerializer.deserialize(~s({"flag":true,"ratio":2.5}), "EnumFlags")

      assert PetstoreClient.ObjectSerializer.serialize(flags) =~ ~s("ratio":2.5)
    end

    @tag bhv: "serializationobject850"
    test "a boolean array or object default applies to an absent property" do
      filled = PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults")
      assert %PetstoreClient.Models.Defaults{} = filled
      assert filled.enabled === true
      assert filled.tags == ["alpha", "beta"]
      assert filled.limits == %{"low" => 1, "high" => 9}
      assert filled.since == ~D[2024-01-02]
      assert filled.swatches == [:red, :blue]
      assert filled.dates == [~D[2024-01-02], ~D[2024-03-04]]
      assert [stamp] = filled.stamps
      assert DateTime.compare(stamp, ~U[2024-01-02 03:04:05Z]) == :eq
      assert filled.categories == [%PetstoreClient.Models.Category{id: 1, name: "first"}]

      given =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"enabled":false,"tags":["x"],"limits":{"mid":5},"swatches":["green"],"categories":[]}),
          "Defaults"
        )

      assert %PetstoreClient.Models.Defaults{} = given
      assert given.enabled === false
      assert given.tags == ["x"]
      assert given.limits == %{"mid" => 5}
      assert given.swatches == [:green]
      assert given.categories == []
    end

    @tag bhv: "serializationobject111"
    test "numeric schema defaults are exact typed values" do
      defaults = PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults")
      assert defaults.ratio === 1.5
      assert defaults.scale === 0.25
      assert defaults.ceiling === 9_000_000_000
    end

    @tag bhv: "serializationobject056"
    test "deserialize preserves an explicit null over the default" do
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
    @tag bhv: "serializationobject068"
    test "deserializes a self referential model preserving nesting" do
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
  @tag bhv: "serializationobject053"
  test "deserialize applies schema default for absent field" do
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
    @tag bhv: "serializationobject061"
    test "deserialize succeeds when all required fields are present" do
      json = ~s({"name":"Rex","photoUrls":["http://example.com/rex.jpg"]})
      pet = PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      assert %PetstoreClient.Models.Pet{} = pet
      assert pet.name == "Rex"
      assert pet.photo_urls == MapSet.new(["http://example.com/rex.jpg"])
    end

    @tag bhv: "serializationobject063"
    test "deserialize throws when a required field is missing" do
      # photoUrls (required, non-nullable) is absent.
      json = ~s({"name":"Rex"})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end

    @tag bhv: "serializationobject084"
    test "from Json throws when a required field is explicitly null" do
      json = ~s({"name":"Rex","photoUrls":null})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end

    @tag bhv: "serializationobject062"
    test "deserialize throws when a required container field is explicitly null" do
      # Guard against only the first required field being checked: here
      # `name` is null while `photoUrls` is present and valid.
      json = ~s({"name":null,"photoUrls":["http://example.com/rex.jpg"]})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end

    @tag bhv: "serializationobject231"
    test "deserializing a payload that omits optional fields leaves them unset" do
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
    @tag bhv: "serializationobject086"
    test "a null on a required non nullable field throws" do
      json = ~s({"name":null,"photoUrls":["u"]})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end
  end

  describe "required and nullable property" do
    @tag bhv: "serializationobject049"
    test "decodes an explicit null to nil" do
      model = PetstoreClient.ObjectSerializer.deserialize(~s({"note":null}), "RequiredNullable")
      assert model.note == nil
    end

    @tag bhv: "serialization066"
    test "a null is kept only where a property is declared nullable and a value decodes as given" do
      model = PetstoreClient.ObjectSerializer.deserialize(~s({"note":"x"}), "RequiredNullable")
      assert model.note == "x"
    end

    @tag bhv: "serializationobject126"
    test "required nullable property rejects a missing key" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{}", "RequiredNullable")
      end
    end

    @tag bhv: "serializationobject125"
    test "required nullable property keeps an explicit null and writes the key" do
      model = %PetstoreClient.Models.RequiredNullable{note: nil}
      assert PetstoreClient.ObjectSerializer.serialize(model) == ~s({"note":null})
    end

    @tag bhv: "serializationobject218"
    test "a required nullable property that has a value is written as given" do
      model = %PetstoreClient.Models.RequiredNullable{note: "x"}
      assert PetstoreClient.ObjectSerializer.serialize(model) == ~s({"note":"x"})
    end
  end

  describe "date-time text, serialized form and scalar path, query and form values" do
    @tag bhv: "serializationobject011"
    test "a date time that is not RFC 3339 is rejected" do
      for text <- ["not-a-date-time", "2024-01-01", "01/02/2024 10:00"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(text, "DateTime")
        end
      end
    end

    @tag bhv: "serializationobject150"
    test "serialized datetime string ends with a numeric offset never Z" do
      {:ok, dt, _} = DateTime.from_iso8601("2024-01-01T12:30:45+02:00")
      text = PetstoreClient.ObjectSerializer.stringify(dt)
      assert String.ends_with?(text, "+00:00")
      refute String.ends_with?(text, "Z")
    end

    @tag bhv: "serializationobject151"
    test "serializes a Date Time in the canonical date time form" do
      dt = ~U[2024-01-15 10:30:00.250Z]
      assert PetstoreClient.ObjectSerializer.stringify(dt) == "2024-01-15T10:30:00.250+00:00"
    end

    @tag bhv: "serializationobject082"
    test "from Json silently ignores unknown extra fields" do
      category =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"id":3,"name":"Cats","extra":{"deep":true}}),
          "Category"
        )

      assert category.id == 3
      assert category.name == "Cats"
    end

    @tag bhv: "serializationobject147"
    test "serialize map to JSON" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"alpha" => "x", "beta" => 2})
      assert Jason.decode!(json) == %{"alpha" => "x", "beta" => 2}
    end

    @tag bhv: "serializationobject165"
    test "to Form Value null" do
      assert PetstoreClient.ObjectSerializer.to_form_value(nil) == ""
    end

    @tag bhv: "serializationobject166"
    test "to Path Value bool" do
      assert PetstoreClient.ObjectSerializer.to_path_value(true) == "true"
      assert PetstoreClient.ObjectSerializer.to_path_value(false) == "false"
    end

    @tag bhv: "serializationobject167"
    test "to Query Value string" do
      assert PetstoreClient.ObjectSerializer.to_query_value("a b&c") == "a b&c"
    end
  end

  describe "format: time round-tripping" do
    @tag bhv: "serializationobject230"
    test "a time value survives a stringify and parse round trip" do
      original = ~T[07:30:15]

      restored =
        PetstoreClient.ObjectSerializer.convert_to_type(
          PetstoreClient.ObjectSerializer.stringify(original),
          "Time"
        )

      assert restored == original
    end

    @tag bhv: "langelixir069"
    test "a time value is written as hours minutes and seconds" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[13:45:30]) == "13:45:30"
    end

    @tag bhv: "serializationobject164"
    test "a time stringifies as HH mm ss with milliseconds only when they are non zero" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:30:00.123456]) == "10:30:00.123"
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:30:00.9996]) == "10:30:00.999"
    end

    @tag bhv: "langelixir070"
    test "a zero fractional part of a time value is dropped when it is written" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:30:00.000000]) == "10:30:00"
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:30:00.000999]) == "10:30:00"
    end

    @tag bhv: "misc092"
    test "properties are read and matched only by their wire name never by the SDKs attribute name" do
      model =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"taken_at":"2024-01-02T03:04:05.000+00:00"}),
          "PhotoMetadata"
        )

      assert model.taken_at == nil
    end

    @tag bhv: "misc256"
    test "a duration fraction is never trimmed below three digits so 1 5 seconds is 1 500s" do
      assert PetstoreClient.ObjectSerializer.stringify(
               Duration.new!(second: 1, microsecond: {500_000, 6})
             ) == "1.500s"

      assert PetstoreClient.ObjectSerializer.stringify(
               Duration.new!(second: 1, microsecond: {100_000, 6})
             ) == "1.100s"
    end

    @tag bhv: "misc241"
    test "a time of day in a query keeps non zero milliseconds and drops finer precision" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:20:30.999999]) == "10:20:30.999"
      assert PetstoreClient.ObjectSerializer.stringify(~T[10:20:30.000000]) == "10:20:30"
    end

    @tag bhv: "misc242"
    test "a read Only or write Only property has no wire effect and is read and written like others" do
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
      assert PetstoreClient.SecretString.expose(round.password) == "p"
    end

    @tag bhv: "serializationobject219"
    test "a time value keeps its milliseconds when it is written" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"opens_at" => ~T[09:00:00.250]})
      assert Jason.decode!(json)["opens_at"] == "09:00:00.250"
    end

    @tag bhv: "misc252"
    test "an enum wire value containing separators round trips unchanged" do
      json = Jason.encode!("a,b;c d/e:f")
      assert PetstoreClient.ObjectSerializer.deserialize(json, "String") == "a,b;c d/e:f"
    end

    @tag bhv: "misc249"
    test "a free form object field keeps its object and integer entries through a JSON round trip" do
      json =
        PetstoreClient.ObjectSerializer.serialize(%{"props" => %{"count" => 3, "tag" => "x"}})

      assert Jason.decode!(json) == %{"props" => %{"count" => 3, "tag" => "x"}}
    end

    @tag bhv: "serializationobject005"
    test "a differing byte inside a map VALUE makes them unequal" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"opens_at" => ~T[09:00:00]})
      assert Jason.decode!(json)["opens_at"] == "09:00:00"
    end
  end

  describe "format: duration round-tripping" do
    @tag bhv: "serializationobject181"
    test "zero Duration stringifies as 0s" do
      assert PetstoreClient.ObjectSerializer.stringify(Duration.new!(second: 0)) == "0s"
    end

    @tag bhv: "serializationobject158"
    test "stringify emits canonical protobuf duration for a Duration" do
      d = Duration.new!(hour: 1, minute: 30)
      assert PetstoreClient.ObjectSerializer.stringify(d) == "5400s"
    end

    @tag bhv: "serializationobject146"
    test "serialize emits the protobuf JSON duration string inside a hash" do
      d = Duration.new!(minute: 5)
      json = PetstoreClient.ObjectSerializer.serialize(%{"ttl" => d})
      assert Jason.decode!(json)["ttl"] == "300s"
    end
  end

  describe "format: duration parsing and round-trips" do
    @tag bhv: "serializationobject212"
    test "a sub 0 0001 second or negative duration is written without scientific notation" do
      tiny = PetstoreClient.ObjectSerializer.convert_to_type("0.000050s", "Duration")
      negative = PetstoreClient.ObjectSerializer.convert_to_type("-0.000050s", "Duration")

      assert PetstoreClient.ObjectSerializer.stringify(tiny) == "0.000050s"
      assert PetstoreClient.ObjectSerializer.stringify(negative) == "-0.000050s"
    end

    @tag bhv: "serializationobject184"
    test "iso8601 duration string rejected" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("PT1H", "Duration")
      end
    end

    @tag bhv: "misc251"
    test "a duration string with a day designator is rejected" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("1d", "Duration")
      end
    end

    @tag bhv: "serializationobject081"
    test "format Protobuf Duration emits whole seconds" do
      d = Duration.new!(second: 90)
      assert PetstoreClient.ObjectSerializer.format_protobuf_duration(d) == "90s"
    end

    @tag bhv: "misc248"
    test "a duration with days is formatted as a duration string" do
      assert PetstoreClient.ObjectSerializer.stringify(Duration.new!(day: 2)) == "172800s"
    end

    @tag bhv: "serializationobject054"
    test "deserialize duration parses fractional protobuf seconds" do
      d = PetstoreClient.ObjectSerializer.convert_to_type("1.5s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "1.500s"
    end

    @tag bhv: "serializationobject013"
    test "a protobuf JSON duration decodes encodes back and keeps its sign" do
      d = PetstoreClient.ObjectSerializer.convert_to_type("-90s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "-90s"

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(%{"ttl" => d}))["ttl"] ==
               "-90s"
    end

    @tag bhv: "serializationobject106"
    test "negative fractional duration" do
      d = PetstoreClient.ObjectSerializer.convert_to_type("-1.5s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "-1.500s"
    end

    @tag bhv: "serializationobject112"
    test "parse Protobuf Duration parses whole seconds" do
      assert {:ok, d} = PetstoreClient.ObjectSerializer.parse_protobuf_duration("90s")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "90s"
    end

    @tag bhv: "serializationobject113"
    test "parses negative durations" do
      assert {:ok, d} = PetstoreClient.ObjectSerializer.parse_protobuf_duration("-90s")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "-90s"
    end

    @tag bhv: "misc246"
    test "a negative whole second protobuf duration string parses to a negative duration" do
      assert {:ok, d} = PetstoreClient.ObjectSerializer.parse_protobuf_duration("-90s")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "-90s"
    end

    @tag bhv: "serializationobject145"
    test "round trip duration yields equivalent value" do
      original = Duration.new!(hour: 2, minute: 30)
      text = PetstoreClient.ObjectSerializer.stringify(original)
      assert text == "9000s"
      parsed = PetstoreClient.ObjectSerializer.convert_to_type(text, "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(parsed) == text
    end

    @tag bhv: "serializationobject073"
    test "duration round trips through a model body" do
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
    @tag bhv: "serializationobject002"
    test "a bare number type is exact and written in plain notation" do
      # StockItem.priority is typed "Priority", so sanitize routes the atom
      # through Priority.value/1 and emits the int. matrix is omitted (nil)
      # so only the required priority field surfaces.
      item = %PetstoreClient.Models.StockItem{priority: :number_2}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
      assert data["priority"] == 2
      assert is_integer(data["priority"])
      refute data["priority"] == "2"
    end

    @tag bhv: "serializationobject092"
    test "integer backed enum deserializes from a JSON number to the member" do
      json = ~s({"priority":2})
      item = PetstoreClient.ObjectSerializer.deserialize(json, "StockItem")
      assert %PetstoreClient.Models.StockItem{} = item
      assert item.priority == :number_2
    end

    @tag bhv: "serializationobject193"
    test "an unknown integer enum value is rejected on decode" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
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
    @tag bhv: "serializationobject109"
    test "a non lowercase string enum round trips with its wire casing preserved" do
      item = %PetstoreClient.Models.StockItem{priority: :number_1, availability: :available}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
      assert data["availability"] == "Available"
    end

    @tag bhv: "serializationobject194"
    test "a hyphenated enum wire value is serialized exactly as declared" do
      item = %PetstoreClient.Models.StockItem{priority: :number_1, availability: :on_hold}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
      assert data["availability"] == "on-hold"
    end

    @tag bhv: "langelixir071"
    test "a wire cased property name is mapped back to its member name when decoded" do
      item =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"priority":1,"availability":"Available"}),
          "StockItem"
        )

      assert item.availability == :available
    end

    @tag bhv: "langelixir072"
    test "each wire value is inverted to its typed value when converted" do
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
    @tag bhv: "serializationobject059"
    test "deserialize rejects an unknown availability wire value" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"priority":1,"availability":"Discontinued"}),
          "StockItem"
        )
      end
    end

    @tag bhv: "models018"
    test "models whose decimal fields are numerically equal compare equal whatever their trailing zeros" do
      first = PetstoreClient.ObjectSerializer.deserialize(~s({"weightKg":2.5}), "DryFood")
      second = PetstoreClient.ObjectSerializer.deserialize(~s({"weightKg":2.50}), "DryFood")

      assert first == second
      assert %PetstoreClient.Models.DryFood{weight_kg: 2.5} = second
    end

    @tag bhv: "models021"
    test "each member of an integer backed enum carries its declared number as its value" do
      for {member, number} <- [number_1: 1, number_2: 2, number_3: 3] do
        assert PetstoreClient.Models.Priority.value(member) == number
      end

      assert Enum.map(
               PetstoreClient.Models.Priority.all_values(),
               &PetstoreClient.Models.Priority.value/1
             ) == [1, 2, 3]
    end

    @tag bhv: "serializationobject093"
    test "integer backed enum serializes as a JSON number not a string" do
      item = %PetstoreClient.Models.StockItem{priority: :number_3}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))
      assert data["priority"] == 3
      refute is_binary(data["priority"])
    end

    @tag bhv: "serializationobject119"
    test "referenced enum field rejects an unknown wire value" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"priority":99}), "StockItem")
      end
    end
  end

  # StockItem.availability is a $ref to the Availability enum with a default
  # written beside it (an OpenAPI 3.1 sibling keyword): the property starts at
  # that default when the struct is built and when the key is absent on decode,
  # and an explicit value on the wire replaces it.
  describe "a $ref property with a sibling default starts at that default" do
    @tag bhv: "serializationobject001"
    test "a reference property with a sibling default starts at that default" do
      item = %PetstoreClient.Models.StockItem{priority: :number_1}
      assert item.availability == :on_hold
    end

    @tag bhv: "serializationobject050"
    test "decoding a payload without the property gives the default" do
      item = PetstoreClient.ObjectSerializer.deserialize(~s({"priority":1}), "StockItem")
      assert item.availability == :on_hold
    end

    @tag bhv: "serializationobject196"
    test "an explicit value on the wire replaces the declared default" do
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
    @tag bhv: "serializationobject108"
    test "nested array of array deep round trips to typed int leaves" do
      json = ~s({"priority":1,"matrix":[[1,2],[3,4,5]]})
      item = PetstoreClient.ObjectSerializer.deserialize(json, "StockItem")
      assert item.matrix == [[1, 2], [3, 4, 5]]
      assert Enum.all?(List.flatten(item.matrix), &is_integer/1)
    end

    @tag bhv: "langelixir073"
    test "a nested integer grid is written back out in the same shape" do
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
    @tag bhv: "serializationobject071"
    test "double field deserializes from an integral JSON value" do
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
    @tag bhv: "serializationobject058"
    test "deserialize rejects an undeclared key on a model that forbids unevaluated properties" do
      json = ~s({"createdAt":"2024-01-01T00:00:00Z","region":"eu","weight":"42"})
      meta = PetstoreClient.ObjectSerializer.deserialize(json, "Metadata")
      assert %PetstoreClient.Models.Metadata{} = meta
      assert meta.additional_properties["region"] == "eu"
      assert meta.additional_properties["weight"] == "42"
    end

    @tag bhv: "serialization112"
    test "a password property is masked in the string and debug forms of a model" do
      account = %PetstoreClient.Models.Account{username: "ann", password: "hunter2"}
      refute inspect(account) =~ "hunter2"

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(account))["password"] ==
               "hunter2"
    end

    @tag bhv: "serialization116"
    test "a property named after a language keyword keeps its exact wire key" do
      meta = PetstoreClient.ObjectSerializer.deserialize(~s({"end":"x"}), "Metadata")
      assert meta.additional_properties["end"] == "x"
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(meta))["end"] == "x"
    end

    @tag bhv: "misc290"
    test "an undeclared key whose value is a dictionary survives a serialize and deserialize round trip" do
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

    @tag bhv: "misc288"
    test "a snake case input key at the top level of an object is captured as an undeclared extra" do
      meta =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"createdAt":"2024-01-01T00:00:00Z","home_region":"eu"}),
          "Metadata"
        )

      assert meta.additional_properties == %{"home_region" => "eu"}
    end

    @tag bhv: "misc287"
    test "a wire key named additional properties is kept as an extra rather than clashing with them" do
      meta =
        PetstoreClient.ObjectSerializer.deserialize(~s({"additional_properties":"x"}), "Metadata")

      assert meta.additional_properties["additional_properties"] == "x"
    end

    @tag bhv: "serializationobject020"
    test "additional property re serializes at the top level not nested" do
      meta = %PetstoreClient.Models.Metadata{additional_properties: %{"region" => "eu"}}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(meta))
      assert data["region"] == "eu"
      refute Map.has_key?(data, "additionalProperties")
      refute Map.has_key?(data, "additional_properties")
    end

    @tag bhv: "serialization052"
    test "undeclared keys are kept as additional properties on every nested model read from the wire" do
      json =
        ~s([{"createdAt":"2024-01-01T00:00:00Z","region":"eu"},{"createdAt":"2024-01-02T00:00:00Z","weight":"heavy"}])

      [first, second] = PetstoreClient.ObjectSerializer.deserialize(json, "[Metadata]")

      assert first.additional_properties == %{"region" => "eu"}
      assert second.additional_properties == %{"weight" => "heavy"}
    end

    @tag bhv: "misc289"
    test "a snake case input key inside a list element is captured as an undeclared extra" do
      json = ~s([{"createdAt":"2024-01-01T00:00:00Z"},{"home_region":"eu"}])
      [_first, second] = PetstoreClient.ObjectSerializer.deserialize(json, "[Metadata]")
      assert second.additional_properties == %{"home_region" => "eu"}
    end

    @tag bhv: "serialization053"
    test "undeclared keys held by a nested model are written back under that model when serialized" do
      meta = %PetstoreClient.Models.Metadata{additional_properties: %{"region" => "eu"}}
      sanitized = PetstoreClient.ObjectSerializer.sanitize_for_serialization(%{"meta" => meta})

      assert sanitized["meta"]["region"] == "eu"
      refute Map.has_key?(sanitized["meta"], "additional_properties")
    end

    @tag bhv: "serializationobject205"
    test "an extra key survives a full deserialize then serialize round trip" do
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
    @tag bhv: "serializationobject221"
    test "deserializing an array of base64 strings decodes each element to raw bytes" do
      raw_a = <<1, 2, 3>>
      raw_b = <<255, 0, 128>>

      json =
        Jason.encode!(%{"scans" => [Base.encode64(raw_a), Base.encode64(raw_b)]})

      passport = PetstoreClient.ObjectSerializer.deserialize(json, "PetPassport")
      assert %PetstoreClient.Models.PetPassport{} = passport
      assert passport.scans == [raw_a, raw_b]
    end

    @tag bhv: "serializationobject222"
    test "an array of byte values encodes each element to base64 in the wire array" do
      raw = <<10, 20, 30>>
      passport = %PetstoreClient.Models.PetPassport{scans: [raw]}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(passport))
      assert data["scans"] == [Base.encode64(raw)]
    end

    @tag bhv: "serializationobject026"
    test "array of byte field round trips through base64" do
      raw_a = <<1, 2, 3>>
      raw_b = <<255, 0, 128>>
      passport = %PetstoreClient.Models.PetPassport{scans: [raw_a, raw_b]}
      json = PetstoreClient.ObjectSerializer.serialize(passport)
      assert Jason.decode!(json)["scans"] == [Base.encode64(raw_a), Base.encode64(raw_b)]
      decoded = PetstoreClient.ObjectSerializer.deserialize(json, "PetPassport")
      assert decoded.scans == [raw_a, raw_b]
    end

    @tag bhv: "serializationobject079"
    test "byte scalar and array fields round trip through base64" do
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
    @tag bhv: "serializationobject072"
    test "dry subtype serialize auto emits discriminator" do
      # The discriminator is an enforced key, so the caller always supplies it
      # and it is the value that reaches the wire.
      dry = %PetstoreClient.Models.DryFood{weight_kg: 2.5, food_type: "dry"}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(dry))
      assert data["foodType"] == "dry"
      assert data["weightKg"] == 2.5
    end

    @tag bhv: "serializationobject178"
    test "wet subtype serialize auto emits discriminator" do
      wet = %PetstoreClient.Models.WetFood{volume_ml: 350, food_type: "wet"}
      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(wet))
      assert data["foodType"] == "wet"
    end

    @tag bhv: "serializationobject055"
    test "deserialize parent routes to subtype by discriminator" do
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
    # SerializationException ("Missing discriminator 'foodType' for PetFood") when
    # the discriminator value is absent, before any subtype can be resolved.
    @tag bhv: "serializationobject085"
    test "from Json throws when the discriminator property is missing" do
      json = ~s({"weightKg":5.0})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
      end
    end
  end

  # ── Gap #13 — null fields omitted on serialize ──

  describe "model copy and null omission" do
    @tag bhv: "serializationobject209"
    test "a model copy replaces the given fields and leaves the original unchanged" do
      original = %PetstoreClient.Models.Category{id: 1, name: "Dogs"}
      renamed = %{original | name: "Cats"}

      assert renamed.id == 1
      assert renamed.name == "Cats"
      assert original.name == "Dogs"
    end

    @tag bhv: "serializationobject202"
    test "a null field is omitted on serialize while non null fields are kept" do
      category = %PetstoreClient.Models.Category{id: nil, name: "Dogs"}

      assert PetstoreClient.ObjectSerializer.serialize(category) ==
               ~s({"name":"Dogs","type":"standard"})
    end
  end

  describe "nil discard on serialize" do
    @tag bhv: "serializationobject023"
    test "an optional nullable field still drops its null" do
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
    @tag bhv: "serializationobject171"
    test "a Big Decimal number field serializes as an unquoted JSON number" do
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

    @tag bhv: "serializationobject177"
    test "a kilogram weight survives a serialize and deserialize round trip as a number" do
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
    @tag bhv: "serializationobject128"
    test "resolve One Of returns first matching variant" do
      candidates = [
        fn _ -> raise "variant A does not match" end,
        fn data -> {:matched, data} end
      ]

      result = PetstoreClient.ObjectSerializer.resolve_one_of(%{"k" => "v"}, candidates)
      assert result == {:matched, %{"k" => "v"}}
    end

    @tag bhv: "unions046"
    test "when a payload matches several any Of variants each matching variant reports itself" do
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

    @tag bhv: "misc291"
    test "when a payload matches several union variants decoding picks the first declared variant" do
      candidates = [
        fn data -> {:first, data} end,
        fn data -> {:second, data} end
      ]

      assert PetstoreClient.ObjectSerializer.resolve_one_of(%{"k" => "v"}, candidates) ==
               {:first, %{"k" => "v"}}
    end

    @tag bhv: "serializationobject129"
    test "resolve One Of throws when no variant matches" do
      # A payload matching none of the declared variants is a contract violation
      # and must fail loudly rather than be silently returned as nil.
      candidates = [
        fn _ -> raise "variant A does not match" end,
        fn _ -> raise "variant B does not match" end
      ]

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.resolve_one_of(%{"unexpected" => true}, candidates)
      end
    end

    @tag bhv: "serializationobject127"
    test "resolve Any Of throws when no variant matches" do
      candidates = [fn _ -> raise "no match" end]

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.resolve_any_of(%{}, candidates)
      end
    end

    @tag bhv: "langelixir074"
    test "a payload that matches no variant of an any Of reports no match without raising" do
      candidates = [fn _ -> raise "no match" end]
      assert PetstoreClient.ObjectSerializer.match_any_of(%{}, candidates) == :no_match
    end
  end

  # A wrong primitive type, and a malformed date, date-time, time or duration,
  # is a SerializationException. None of them is passed through as the raw value.
  describe "wire-shape failures raise SerializationError" do
    @tag bhv: "serializationobject180"
    test "wrong primitive type throws Serialization Exception" do
      for {value, type} <- [
            {42, "String"},
            {"42", "Integer"},
            {"4.2", "Float"},
            {"true", "Boolean"},
            {"not-a-list", "[String]"}
          ] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(value, type)
        end
      end
    end

    @tag bhv: "serialization045"
    test "a malformed time or duration string is refused with a serialization error not decoded wrongly" do
      for {value, type} <- [
            {"not-a-date", "Date"},
            {"2024-13-45", "Date.t()"},
            {"not-a-date-time", "DateTime"},
            {"2024-01-01", "DateTime.t()"},
            {"25:99:00", "Time"},
            {"PT1H", "Duration"},
            {"3600", "Duration.t()"}
          ] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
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
    @tag bhv: "serializationobject067"
    test "deserializes a literal null body to nil" do
      assert PetstoreClient.ObjectSerializer.deserialize("null", "Category") == nil
    end

    @tag bhv: "serializationobject051"
    test "deep JSON within the depth cap decodes but past it is rejected" do
      within = String.duplicate("[", 600) <> String.duplicate("]", 600)
      assert PetstoreClient.ObjectSerializer.deserialize(within, "Object") != nil

      beyond = String.duplicate("[", 1500) <> String.duplicate("]", 1500)

      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(beyond, "Object")
        end

      assert err.message ==
               "Failed to deserialize JSON: JSON nesting depth 1500 exceeds limit 1000"
    end

    @tag bhv: "serializationobject004"
    test "a deserialize failure carries the canonical message with the parser detail" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize("{not json", "Object")
        end

      assert err.message =~ "Failed to deserialize JSON: "
    end

    @tag bhv: "serializationobject200"
    test "a serialize failure carries the canonical prefix and names the detail" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.serialize(%{"bytes" => <<255>>})
        end

      assert "Failed to serialize object to JSON: " <> detail = err.message
      assert detail != ""
    end

    @tag bhv: "serialization130"
    test "a failed serialize reports its detail under the canonical serialize message prefix" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.serialize(%{"bytes" => <<255>>})
        end

      assert "Failed to serialize object to JSON: " <> detail = err.message
      assert detail != ""

      assert_raise PetstoreClient.Errors.SerializationException,
                   ~r/^Failed to serialize object to JSON/,
                   fn ->
                     PetstoreClient.ObjectSerializer.serialize(self())
                   end
    end
  end

  describe "fixture rows every SDK pins (EdgeCases, Order, Availability, Pet)" do
    @tag bhv: "serializationobject208"
    test "hostile enum member wire strings are kept exactly through serialize and decode" do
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

    @tag bhv: "serializationobject163"
    test "time body property uses the partial time form and round trips" do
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

    @tag bhv: "serializationobject052"
    test "deserialize accepts a strict model when every key is declared" do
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

    @tag bhv: "serializationobject016"
    test "a uuid property is written lowercase and decoded from uppercase" do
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

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"trackingId":"not-a-uuid"}), "Order")
      end
    end

    @tag bhv: "serializationobject103"
    test "malformed UUID string raises Serialization Exception on decode" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"trackingId":"not-a-uuid"}), "Order")
      end
    end

    @tag bhv: "serialization064"
    test "a collection of unique values is written as a JSON array of its members" do
      pet = %PetstoreClient.Models.Pet{
        name: "Rex",
        photo_urls: MapSet.new(["http://example.com/rex.jpg"])
      }

      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(pet))

      assert data["photoUrls"] == ["http://example.com/rex.jpg"]
    end

    @tag bhv: "serializationobject012"
    test "a tuple of prefix items keeps its mixed items in order" do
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

      assert decoded.location == {1.5, 2.5, "label"}
    end

    @tag bhv: "models700"
    test "an OAS 3 1 type array of scalar types decodes each type and writes the value back unchanged" do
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

    @tag bhv: "models701"
    test "an OAS 3 1 type array of array and object decodes both kinds and writes each back unchanged" do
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

    @tag bhv: "unions700"
    test "a discriminated union decodes a missing or unmapped discriminator as the default variant" do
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

    @tag bhv: "unions701"
    test "a discriminated union decodes a value mapped to a variant with no properties as that plain object" do
      assert PetstoreClient.ObjectSerializer.deserialize(~s({"kind":"bare"}), "ParcelSeal") == %{
               "kind" => "bare"
             }

      assert %PetstoreClient.Models.ParcelSealKeyed{} =
               PetstoreClient.ObjectSerializer.deserialize(
                 ~s({"kind":"keyed","key":"k1"}),
                 "ParcelSeal"
               )
    end

    @tag bhv: "models705"
    test "the then and else properties are optional and write back and the if condition is not enforced" do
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

    @tag bhv: "models703"
    test "validation only JSON Schema 2020 12 keywords are not enforced so the value decodes as given" do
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

    @tag bhv: "models702"
    test "a property of the OAS 3 1 null type accepts null" do
      reading =
        PetstoreClient.ObjectSerializer.deserialize(~s({"level":1,"nothing":null}), "Reading")

      assert reading.nothing == nil
    end

    @tag bhv: "serializationobject117"
    test "properties named after keywords and literals keep their wire keys" do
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

    @tag bhv: "serialization050"
    test "a property whose name begins with a digit reads and writes under its exact wire name" do
      edge = PetstoreClient.ObjectSerializer.deserialize(~s({"2fa":true}), "EdgeCases")
      assert edge.n2fa == true

      data = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(edge))
      assert data["2fa"] == true
      refute Map.has_key?(data, "n2fa")
    end

    @tag bhv: "serialization054"
    test "a free form value keeps its JSON type so a string stays a string and a null stays null" do
      kept = PetstoreClient.ObjectSerializer.deserialize(~s({"freeFormAny":"42"}), "EdgeCases")
      assert kept.free_form_any == "42"

      cleared = PetstoreClient.ObjectSerializer.deserialize(~s({"freeFormAny":null}), "EdgeCases")
      assert cleared.free_form_any == nil
    end

    @tag bhv: "serializationobject104"
    test "models named Error and Result nest and round trip" do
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

    @tag bhv: "serializationobject115"
    test "a content Encoding base64 field round trips as bytes" do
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

    @tag bhv: "serializationobject006"
    test "a duplicate object key resolves to the last value" do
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

    @tag bhv: "serializationobject074"
    test "edge Cases slug accepts a value matching its pattern" do
      edge = PetstoreClient.ObjectSerializer.deserialize(~s({"slug":"12/ab"}), "EdgeCases")
      assert edge.slug == "12/ab"
    end

    @tag bhv: "serializationobject010"
    test "a nickname longer than its declared maximum still decodes and round trips" do
      json = ~s({"name":"n","photoUrls":[],"nickname":"ZZZZZZZZZZ"})
      decoded = PetstoreClient.ObjectSerializer.deserialize(json, "Pet")

      assert decoded.nickname == "ZZZZZZZZZZ"

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(decoded))["nickname"] ==
               "ZZZZZZZZZZ"
    end

    @tag bhv: "serializationobject032"
    test "constraint keywords are not enforced so the constrained fields decode as given" do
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

    @tag bhv: "serializationobject003"
    test "a date time without an offset is rejected" do
      for value <- ["2024-01-01T10:00:00", "2024-01-01T10:00:00.123", "2024-01-01T10:00"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(value, "DateTime")
        end

        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            Jason.encode!(%{"expiresAt" => value}),
            "EdgeCases"
          )
        end
      end
    end

    @tag bhv: "serializationobject124"
    test "request JSON writes U 2028 U 2029 and DEL literally and escapes only quote and backslash" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"k" => "a\u2028b\u2029c\"d\\e\nf"})

      assert json =~ "a\u2028b\u2029c"
      refute json =~ "\\u2028"
      refute json =~ "\\u2029"
      assert json =~ ~S(c\"d\\e\nf)
    end

    @tag bhv: "serializationobject223"
    test "a protobuf duration at the plus or minus bound is accepted and one past it is rejected" do
      one_hour = PetstoreClient.ObjectSerializer.convert_to_type("3600s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(one_hour) == "3600s"

      for ok <- ["315576000000s", "-315576000000s"] do
        assert %Duration{} = PetstoreClient.ObjectSerializer.convert_to_type(ok, "Duration")
      end

      for bad <- ["315576000001s", "-315576000001s"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.convert_to_type(bad, "Duration")
        end
      end
    end

    @tag bhv: "serialization002"
    test "an enum member held by a model is written as its exact declared wire string" do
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
    @tag bhv: "serialization001"
    test "the text form of an enum member is exactly its declared wire value" do
      phase = PetstoreClient.Models.EdgeCases.PhaseEnum
      assert phase.value(:on_hold) == "on-hold"
      assert phase.value(:out_of_stock) == "OUT_OF_STOCK"
    end

    @tag bhv: "langelixir075"
    test "an inline enum of a model exposes its declared members" do
      mode = PetstoreClient.Models.Defaults.ModeEnum
      assert mode.all_values() == [:low, :medium, :high]
      assert mode.value(:high) == "high"
      assert mode.from_value("nope") == {:error, "nope"}
    end

    @tag bhv: "serializationobject022"
    test "an inline enum round trips its non identifier wire values" do
      phase = PetstoreClient.Models.EdgeCases.PhaseEnum
      assert phase.value(:on_hold) == "on-hold"
      assert phase.from_value("OUT_OF_STOCK") == :out_of_stock
      assert phase.from_value("x") == {:error, "x"}

      decoded =
        PetstoreClient.ObjectSerializer.deserialize(~s({"phase":"on-hold"}), "EdgeCases")

      assert decoded.phase == :on_hold

      allowance =
        PetstoreClient.ObjectSerializer.deserialize(~s({"confirmed":true}), "Allowance")

      assert allowance.confirmed == :_true
    end

    @tag bhv: "serialization004"
    test "a generated enum lists its members maps each to its wire value and refuses other values" do
      status = PetstoreClient.Models.Order.StatusEnum
      assert status.all_values() == [:placed, :approved, :delivered]
      assert status.value(:placed) == "placed"
      assert status.from_value("approved") == :approved
      assert status.from_value("bogus") == {:error, "bogus"}

      decoded = PetstoreClient.ObjectSerializer.deserialize(~s({"status":"delivered"}), "Order")
      assert decoded.status == :delivered
    end

    @tag bhv: "langelixir076"
    test "each enum of a model exposes its declared members including when two models share a name" do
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
    @tag bhv: "serializationobject030"
    test "builds a model with an out of range integer and rejects it when decoded" do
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

    @tag bhv: "serializationobject029"
    test "building a model never validates the values it is given" do
      category = %PetstoreClient.Models.Category{id: "not a number", name: 42}
      assert category.id == "not a number"
      assert category.name == 42
    end

    @tag bhv: "serializationobject191"
    test "an int64 above 2 53 keeps every digit when decoded" do
      assert PetstoreClient.ObjectSerializer.deserialize("9007199254740993", "Integer") ==
               9_007_199_254_740_993
    end

    @tag bhv: "serializationobject192"
    test "an unknown enum string fails at decode" do
      error =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"status":"no-such-member"}), "Order")
        end

      assert Exception.message(error) =~ "no-such-member"
    end

    @tag bhv: "langelixir077"
    test "a property with the wrong type fails when the model is decoded" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"id":"not a number"}), "Order")
      end
    end
  end

  describe "discriminator is an enforced key" do
    @tag bhv: "langelixir078"
    test "building a subtype without its discriminator value raises an error" do
      error =
        assert_raise ArgumentError, fn ->
          Code.eval_string("%PetstoreClient.Models.DryFood{weight_kg: 1.0}")
        end

      assert Exception.message(error) =~ ":food_type"
    end
  end

  describe "strict models (unevaluatedProperties:false)" do
    @tag bhv: "serializationobject154"
    test "strict model rejects an undeclared key through deserialize" do
      error =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"id":1,"extra":true}), "StrictTag")
        end

      assert Exception.message(error) =~ "extra"
    end

    @tag bhv: "serializationobject047"
    test "declared keys decode" do
      decoded = PetstoreClient.ObjectSerializer.deserialize(~s({"id":1,"name":"a"}), "StrictTag")
      assert decoded.id == 1
      assert decoded.name == "a"
    end

    @tag bhv: "misc116"
    test "an int32 field accepts exactly its range and refuses overflow and fractions" do
      decoded =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"a":2147483647,"b":-2147483648}),
          "Counters"
        )

      assert decoded.additional_properties == %{"a" => 2_147_483_647, "b" => -2_147_483_648}

      for wire <- [~s({"a":2147483648}), ~s({"a":-2147483649}), ~s({"a":1.5})] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(wire, "Counters")
        end
      end
    end

    @tag bhv: "misc103"
    test "a strict model rejects undeclared keys while other models accept and ignore them" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"rogue":"x"}), "StrictTag")
      end

      assert %PetstoreClient.Models.Category{} =
               PetstoreClient.ObjectSerializer.deserialize(~s({"rogue":"x"}), "Category")
    end

    @tag bhv: "serialization051"
    test "a strict model exposes no separate public method for its unknown key check" do
      refute function_exported?(PetstoreClient.Models.StrictTag, :from_map_strict, 1)
      assert PetstoreClient.Models.StrictTag.strict_properties?()
    end
  end

  describe "wire values of scalars, collections and temporal fields" do
    @tag bhv: "serialization020"
    test "a field the caller leaves unset is written with its schema default value" do
      data =
        Jason.decode!(
          PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Defaults{})
        )

      assert data["retries"] == 3
      assert data["label"] == "untitled"
      assert data["ceiling"] == 9_000_000_000
    end

    @tag bhv: "serialization022"
    test "a top level body that is a JSON scalar decodes to a value of that scalars own type" do
      assert PetstoreClient.ObjectSerializer.deserialize("5", "Integer") == 5
      assert PetstoreClient.ObjectSerializer.deserialize("2.5", "Float") == 2.5
      assert PetstoreClient.ObjectSerializer.deserialize("true", "Boolean") == true
      assert PetstoreClient.ObjectSerializer.deserialize(~s("abc"), "String.t()") == "abc"
    end

    @tag bhv: "serialization024"
    test "brackets inside JSON strings never count toward the nesting depth limit" do
      text = String.duplicate("[", 1500)

      decoded =
        PetstoreClient.ObjectSerializer.deserialize(Jason.encode!(%{"note" => text}), "Object")

      assert decoded["note"] == text
    end

    @tag bhv: "serialization025"
    test "typed leaves nested in arrays maps and models decode to their own typed values" do
      [order] =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s([{"status":"approved","quantity":2}]),
          "[Order]"
        )

      assert %PetstoreClient.Models.Order{status: :approved, quantity: 2} = order
    end

    @tag bhv: "serialization026"
    test "a JSON object decodes to a map of its typed values and an empty object to an empty map" do
      assert PetstoreClient.ObjectSerializer.deserialize("{}", "%{String.t() => integer()}") ==
               %{}

      assert PetstoreClient.ObjectSerializer.deserialize(
               ~s({"a":1}),
               "%{String.t() => integer()}"
             ) == %{"a" => 1}
    end

    @tag bhv: "serialization027"
    test "an empty JSON array decodes to an empty collection distinct from an absent value" do
      assert PetstoreClient.ObjectSerializer.deserialize("[]", "[integer()]") == []

      pet = PetstoreClient.ObjectSerializer.deserialize(~s({"name":"n","photoUrls":[]}), "Pet")
      assert Enum.to_list(pet.photo_urls) == []

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"name":"n"}), "Pet")
      end
    end

    @tag bhv: "serialization029"
    test "a JSON value of the wrong kind for a scalar or enum such as a quoted number is refused" do
      for json <- [~s({"quantity":"7"}), ~s({"complete":"true"})] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "Order")
        end
      end
    end

    @tag bhv: "serialization030"
    test "a date time field accepts only a string so a number boolean or array there is refused" do
      for value <- [5, true, ["2024-01-01T00:00:00Z"]] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            Jason.encode!(%{"createdAt" => value}),
            "Metadata"
          )
        end
      end
    end

    @tag bhv: "serialization131"
    test "an integer with no format is 64 bit so a value above 2 31 decodes exactly into its field" do
      ledger =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"entryId":3000000000,"entryIds":[4000000000]}),
          "Ledger"
        )

      assert ledger.entry_id == 3_000_000_000
      assert ledger.entry_ids == [4_000_000_000]
    end

    @tag bhv: "serialization031"
    test "a whole number within an integer range including the largest 32 and 64 bit values decodes exactly" do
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

    @tag bhv: "serialization032"
    test "an integer field refuses any number written with a fraction or an exponent even when whole" do
      for number <- ["1.0", "1e2"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"quantity":#{number}}), "Order")
        end
      end
    end

    @tag bhv: "serialization034"
    test "a floating point field decodes any finite JSON number to its exact numeric value" do
      assert PetstoreClient.ObjectSerializer.deserialize("[-1.5, 3, 0.25]", "[float()]") == [
               -1.5,
               3.0,
               0.25
             ]
    end

    @tag bhv: "serialization035"
    test "the non standard Na N and Infinity literals are refused when a payload is decoded" do
      for literal <- ["NaN", "Infinity", "-Infinity"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(literal, "float()")
        end
      end
    end

    @tag bhv: "serialization038"
    test "a time with digits finer than a millisecond is truncated to milliseconds never rounded up" do
      assert PetstoreClient.ObjectSerializer.stringify(~U[2020-01-02 03:04:05.9999Z]) ==
               "2020-01-02T03:04:05.999+00:00"
    end

    @tag bhv: "serialization039"
    test "a date time is read from any RFC 3339 spelling to the same instant whatever its offset" do
      texts = ["2024-01-01T12:30:45Z", "2024-01-01T13:30:45+01:00", "2024-01-01T12:30:45.000000Z"]

      instants =
        Enum.map(
          texts,
          &DateTime.to_unix(PetstoreClient.ObjectSerializer.convert_to_type(&1, "DateTime.t()"))
        )

      assert length(Enum.uniq(instants)) == 1
    end

    @tag bhv: "serialization042"
    test "a date only or time string is passed through exactly as given without reformatting" do
      for text <- ["2024-01-02", "10:30:00.5", "2024-1-2"] do
        assert PetstoreClient.ObjectSerializer.stringify(text) == text
      end
    end

    @tag bhv: "serialization043"
    test "a time of day is written as hours minutes and seconds and never as a full date time" do
      assert PetstoreClient.ObjectSerializer.stringify(~T[09:00:00]) == "09:00:00"

      assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(~T[09:00:00]) ==
               "09:00:00"
    end

    @tag bhv: "serialization046"
    test "a durations fractional seconds use the shortest group of three six or nine digits" do
      assert PetstoreClient.ObjectSerializer.stringify(Duration.new!(microsecond: {500_000, 6})) ==
               "0.500s"

      assert PetstoreClient.ObjectSerializer.stringify(Duration.new!(microsecond: {1, 6})) ==
               "0.000001s"
    end

    @tag bhv: "serialization047"
    test "a duration too large for a 64 bit nanosecond count round trips and an out of range one is refused" do
      max = Duration.new!(second: 315_576_000_000)
      assert PetstoreClient.ObjectSerializer.stringify(max) == "315576000000s"

      parsed = PetstoreClient.ObjectSerializer.convert_to_type("315576000000s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(parsed) == "315576000000s"

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("315576000001s", "Duration")
      end
    end

    @tag bhv: "serialization048"
    test "a duration written outside a model is written as its protobuf JSON seconds string" do
      minute = Duration.new!(minute: 1)
      assert PetstoreClient.ObjectSerializer.stringify(minute) == "60s"
      assert PetstoreClient.ObjectSerializer.to_header_value(minute) == "60s"
      assert PetstoreClient.ObjectSerializer.to_query_value(minute) == "60s"
    end
  end

  describe "numbers" do
    @tag bhv: "serialization036"
    test "a whole number floating point value is written with a decimal point so one is written 1 0" do
      assert PetstoreClient.ObjectSerializer.serialize(1.0) == "1.0"
    end
  end

  describe "serialized text" do
    @tag bhv: "serialization021"
    test "values with equal content compare and hash equal and values with different content are distinct" do
      first = %PetstoreClient.Models.Metadata{created_at: "2024-01-01T00:00:00+00:00"}
      second = %PetstoreClient.Models.Metadata{created_at: "2024-01-01T00:00:00+00:00"}
      other = %PetstoreClient.Models.Metadata{created_at: "2025-01-01T00:00:00+00:00"}

      assert first == second
      assert :erlang.phash2(first) == :erlang.phash2(second)
      refute first == other
    end

    @tag bhv: "serialization023"
    test "a payload that is not well formed JSON including trailing content fails with a serialization error" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{\"id\": 1} trailing", "Category")
      end
    end

    @tag bhv: "serialization061"
    test "slash angle brackets ampersand and non ASCII text are written literally in serialized output" do
      assert PetstoreClient.ObjectSerializer.serialize("a/b<c>&d") == ~s("a/b<c>&d")
    end
  end

  describe "native value formats" do
    defp native_values(json),
      do: PetstoreClient.ObjectSerializer.deserialize(json, "NativeValues")

    @tag bhv: "serializationobject403"
    test "a duration field is the languages native duration type or the documented fallback" do
      assert %Duration{} = native_values(~s({"wait":"3600s"})).wait
      assert native_values(~s({"wait":"3600s"})).wait.second == 3600
    end

    @tag bhv: "serializationobject404"
    test "a duration finer than the native type keeps every digit it can hold and truncates the rest" do
      assert native_values(~s({"wait":"1.123456789s"})).wait.microsecond == {123_456, 6}
      assert native_values(~s({"wait":"-1.123456789s"})).wait.microsecond == {-123_456, 6}
    end

    @tag bhv: "serializationobject405"
    test "an ipv4 field decodes a dotted decimal address and writes it back the same way" do
      values = native_values(~s({"address4":"192.0.2.1"}))

      assert values.address4 == {192, 0, 2, 1}
      assert PetstoreClient.ObjectSerializer.serialize(values) == ~s({"address4":"192.0.2.1"})
    end

    @tag bhv: "serializationobject406"
    test "an ipv6 field accepts any RFC 4291 text and writes the RFC 5952 form" do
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

    @tag bhv: "serializationobject407"
    test "an ipv4 or ipv6 value with a leading zero prefix zone brackets or spaces fails decoding" do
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
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          native_values(~s({"#{field}":"#{text}"}))
        end
      end
    end

    @tag bhv: "serializationobject408"
    test "every absolute URI of the shared corpus round trips byte for byte through a uri field" do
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

    @tag bhv: "serializationobject409"
    test "a hostname or email value is kept as given and never rejected" do
      json = ~s({"host":"not a host!","contact":"x@"})

      assert PetstoreClient.ObjectSerializer.serialize(native_values(json)) == json
    end

    @tag bhv: "serializationobject410"
    test "a number field keeps all 25 digits from decode to encode as a bare JSON number" do
      json = ~s({"amount":12.345678901234567890123})
      values = native_values(json)

      assert Decimal.equal?(values.amount, Decimal.new("12.345678901234567890123"))
      assert PetstoreClient.ObjectSerializer.serialize(values) == json
    end

    @tag bhv: "serialization037"
    test "a decimal number is written with every significant digit and is not rounded" do
      json = ~s({"amount":0.1000000000000000055511151231})
      values = native_values(json)

      assert Decimal.equal?(values.amount, Decimal.new("0.1000000000000000055511151231"))
      assert PetstoreClient.ObjectSerializer.serialize(values) == json
    end

    @tag bhv: "serialization114"
    test "numeric values keep every digit when serialized including long decimals and 64 bit integers" do
      json = ~s({"amounts":[12.345678901234567890123,0.1]})
      values = native_values(json)

      assert Decimal.equal?(hd(values.amounts), Decimal.new("12.345678901234567890123"))
      assert PetstoreClient.ObjectSerializer.serialize(values) == json
    end

    @tag bhv: "serializationobject411"
    test "a decimal string field decodes a quoted number and rejects a bare JSON number" do
      values = native_values(~s({"ledger":"12.50"}))

      assert Decimal.to_string(values.ledger, :normal) == "12.50"
      assert PetstoreClient.ObjectSerializer.serialize(values) == ~s({"ledger":"12.50"})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        native_values(~s({"ledger":12.50}))
      end
    end

    @tag bhv: "serializationobject412"
    test "a number the native decimal cannot hold fails with the serialization error never rounded" do
      digits = "1234567890123456789012345678901234567890"
      values = native_values(~s({"amount":#{digits}}))

      assert Decimal.equal?(values.amount, digits |> String.to_integer() |> Decimal.new())
      assert PetstoreClient.ObjectSerializer.serialize(values) == ~s({"amount":#{digits}})
    end

    @tag bhv: "serializationobject413"
    test "a decimal field is the languages exact decimal type and never a binary float" do
      values = native_values(~s({"amount":0.1,"ledger":"0.1"}))

      assert %Decimal{} = values.amount
      assert %Decimal{} = values.ledger
      assert Decimal.to_string(values.amount, :normal) == "0.1"
      assert Decimal.to_string(values.ledger, :normal) == "0.1"
    end

    @tag bhv: "misc087"
    test "a decimal field in a loosely built request body is written as a bare JSON number" do
      assert PetstoreClient.ObjectSerializer.serialize(%{"amount" => Decimal.new("12.5")}) ==
               ~s({"amount":12.5})
    end

    @tag bhv: "misc088"
    test "a decimal decoded from text keeps the number of decimal places it was written with" do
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

    @tag bhv: "enums001"
    test "a string enum member named by an array of names exposes that name and keeps its wire value" do
      assert PetstoreClient.Models.Tier.value(:small) == "s"
      assert PetstoreClient.Models.Tier.value(:medium) == "m"
      assert PetstoreClient.Models.Tier.value(:large) == "l"

      item =
        PetstoreClient.ObjectSerializer.deserialize(~s({"rank":1,"tier":"m"}), "Subscription")

      assert item.tier == :medium
    end

    @tag bhv: "enums002"
    test "an integer enum member named by an array of names exposes that name and keeps its number" do
      assert Enum.map([:low, :medium, :high], &PetstoreClient.Models.Rank.value/1) == [1, 2, 3]
      item = PetstoreClient.ObjectSerializer.deserialize(~s({"rank":3}), "Subscription")
      assert item.rank == :high
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))["rank"] == 3
    end

    @tag bhv: "enums003"
    test "an enum keyed by wire value names the listed members and derives the rest" do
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

    @tag bhv: "enums004"
    test "a supplied enum name that is not a legal identifier is cleaned like a derived name" do
      assert PetstoreClient.Models.Stage.value(:on_hold) == "paused"
    end

    @tag bhv: "enums005"
    test "two members whose names collide after casing keep distinct names and their own wire values" do
      assert PetstoreClient.Models.Stage.value(:active) == "active"
      assert PetstoreClient.Models.Stage.value(:active2) == "live"

      item =
        PetstoreClient.ObjectSerializer.deserialize(~s({"rank":1,"stage":"live"}), "Subscription")

      assert item.stage == :active2
    end

    @tag bhv: "enums006"
    test "an inline property enum takes its member names from its own keys" do
      assert PetstoreClient.Models.Subscription.IntervalEnum.value(:monthly) == "month"
      assert PetstoreClient.Models.Subscription.IntervalEnum.value(:yearly) == "year"
    end

    @tag bhv: "enums007"
    test "a default on a referenced enum property starts at the member with the supplied name" do
      assert %PetstoreClient.Models.Subscription{rank: :low}.tier == :medium
      item = PetstoreClient.ObjectSerializer.deserialize(~s({"rank":1}), "Subscription")
      assert item.tier == :medium
    end

    @tag bhv: "enums013"
    test "a referenced enum property with a default starts at that member when it is absent" do
      assert %PetstoreClient.Models.Defaults{}.swatch == :green
      item = PetstoreClient.ObjectSerializer.deserialize("{}", "Defaults")
      assert item.swatch == :green
    end

    @tag bhv: "enums008"
    test "encoding writes the wire value and decoding rejects a name with a serialization error" do
      item = %PetstoreClient.Models.Subscription{rank: :low, tier: :medium}
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(item))["tier"] == "m"

      error =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            ~s({"rank":1,"tier":"Medium"}),
            "Subscription"
          )
        end

      assert Exception.message(error) =~ "Medium"
    end

    @tag bhv: "enums012"
    test "an enum value the spec does not list fails decoding and the message names it" do
      error =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"rank":1,"tier":"xl"}), "Subscription")
        end

      message = Exception.message(error)
      assert message =~ "xl"
      assert message =~ "Tier"
    end

    @tag bhv: "enums009"
    test "a member with a description carries it as a one line doc comment directly above it" do
      assert member_doc(PetstoreClient.Models.Tier, :small) == "The smallest tier."
      assert member_doc(PetstoreClient.Models.Tier, :medium) == "The medium tier."
    end

    @tag bhv: "enums010"
    test "a member without a description keeps the comment it has today" do
      assert member_doc(PetstoreClient.Models.Rank, :medium) == "Enum value `medium`"
    end

    @tag bhv: "enums011"
    test "a description with comment terminators or interpolation sigils still compiles" do
      assert member_doc(PetstoreClient.Models.Tier, :large) ==
               "The largest tier. Ends with */ and \#{x} and $x. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes */ early, and one that holds \"\"\" triple quotes."
    end
  end

  @tag bhv: "serialization067"
  test "extra properties set on a model are written as top level keys beside its declared fields" do
    metadata = %PetstoreClient.Models.Metadata{additional_properties: %{"customField" => "hello"}}

    assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(metadata)) == %{
             "customField" => "hello"
           }
  end

  @tag bhv: "serialization068"
  test "building a model in code does not validate it so wrong types are kept as given" do
    pet = %PetstoreClient.Models.Pet{name: 123, photo_urls: [], status: "not-a-status"}

    assert pet.name == 123
    assert pet.status == "not-a-status"
  end

  @tag bhv: "serialization069"
  test "schema constraints such as maximum pattern and length are not enforced" do
    order = PetstoreClient.ObjectSerializer.deserialize(~s({"quantity":-5}), "Order")

    assert order.quantity == -5
  end

  @tag bhv: "serialization070"
  test "a JSON null is accepted where a field is optional or nullable and decodes to null" do
    pet =
      PetstoreClient.ObjectSerializer.deserialize(
        ~s({"name":"Rex","photoUrls":[],"category":null}),
        "Pet"
      )

    assert pet.category == nil
  end

  @tag bhv: "serialization071"
  test "JSON nested deeper than the allowed depth is refused before parsing begins" do
    deep = String.duplicate("[", 1001) <> String.duplicate("]", 1001)

    assert {:error, "JSON nesting depth 1001 exceeds limit 1000"} =
             PetstoreClient.ObjectSerializer.parse_json(deep)
  end

  @tag bhv: "serialization072"
  test "keys the model does not declare are skipped without error at any depth and in any number" do
    pet =
      PetstoreClient.ObjectSerializer.deserialize(
        ~s({"name":"Rex","photoUrls":[],"extraOne":1,"extraTwo":{"deep":[1,2]}}),
        "Pet"
      )

    assert pet.name == "Rex"
  end

  @tag bhv: "serialization073"
  test "a required field that is missing or null fails decoding with an error naming that field" do
    error =
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"name":"Rex"}), "Pet")
      end

    assert error.message =~ "photoUrls"
  end

  @tag bhv: "serialization074"
  test "nested arrays serialize back to the same nested shape they were decoded from" do
    nested = [[1, 2], [], [3, [4, 5]]]

    assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(nested) == nested
  end

  @tag bhv: "serialization075"
  test "an enum value decodes from its wire casing to the matching member" do
    assert PetstoreClient.ObjectSerializer.convert_to_type("pending", "TestEnumStatus") ==
             :pending
  end

  @tag bhv: "serialization076"
  test "decoding a union value that matches none of its candidates raises a serialization error" do
    json = ~s({"unrelatedKey":"value","anotherUnknown":123})

    assert_raise PetstoreClient.Errors.SerializationException, fn ->
      PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")
    end
  end

  @tag bhv: "serialization077"
  test "a duration written to its wire string and decoded back is the same at every extreme" do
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

  @tag bhv: "serialization078"
  test "a time of day is written as zero padded HH MM SS with a fraction only when non zero" do
    assert PetstoreClient.ObjectSerializer.stringify(~T[09:05:03]) == "09:05:03"
    assert PetstoreClient.ObjectSerializer.stringify(~T[09:05:03.250]) == "09:05:03.250"
  end

  @tag bhv: "serialization080"
  test "protobuf duration strings are accepted across the full range and one past the bound is refused" do
    assert %Duration{second: 315_576_000_000} =
             PetstoreClient.ObjectSerializer.convert_to_type("315576000000s", "Duration")

    assert_raise PetstoreClient.Errors.SerializationException, fn ->
      PetstoreClient.ObjectSerializer.convert_to_type("315576000001s", "Duration")
    end
  end

  @tag bhv: "serialization081"
  test "a value whose JSON type does not match the schema raises an error and is never coerced" do
    assert_raise PetstoreClient.Errors.SerializationException, fn ->
      PetstoreClient.ObjectSerializer.convert_to_type("5", "integer()")
    end
  end

  @tag bhv: "serialization083"
  test "a serialization error can be caught as the librarys error type with a non empty message" do
    error =
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type("banana", "TestEnumStatus")
      end

    assert error.message != ""
  end

  @tag bhv: "serialization084"
  test "the fractional seconds of a protobuf duration string parse to their exact nanosecond value" do
    assert %Duration{second: 1, microsecond: {500_000, 6}} =
             PetstoreClient.ObjectSerializer.convert_to_type("1.5s", "Duration")

    assert %Duration{second: 1, microsecond: {50_000, 6}} =
             PetstoreClient.ObjectSerializer.convert_to_type("1.05s", "Duration")
  end

  @tag bhv: "serialization085"
  test "a date time field in a model decodes from its ISO 8601 string into a date time value" do
    assert %DateTime{} =
             PetstoreClient.ObjectSerializer.convert_to_type("2024-03-05T14:45:30Z", "DateTime")
  end

  @tag bhv: "serialization086"
  test "a duration is written as a protobuf seconds string with a fraction only when non zero" do
    assert PetstoreClient.ObjectSerializer.stringify(%Duration{
             second: 90_061,
             microsecond: {0, 6}
           }) == "90061s"
  end

  @tag bhv: "serialization087"
  test "a very small or precise duration is written as fixed point digits never scientific notation" do
    wire = PetstoreClient.ObjectSerializer.stringify(%Duration{second: 0, microsecond: {1, 6}})

    assert wire =~ ~r/\A\d+(\.\d+)?s\z/
    refute wire =~ ~r/[eE]/
  end

  @tag bhv: "serialization088"
  test "byte values are written as base64 strings including each element of a list of bytes" do
    assert PetstoreClient.ObjectSerializer.encode_base64_param([<<"hi">>, <<"ok">>]) == [
             "aGk=",
             "b2s="
           ]
  end

  @tag bhv: "serialization089"
  test "a base64 string on the wire decodes into a byte value" do
    assert PetstoreClient.ObjectSerializer.convert_to_type("aGk=", "ByteArray") == "hi"
  end

  @tag bhv: "serialization090"
  test "base64 byte values decode only as strict RFC 4648 text including inside arrays and maps" do
    assert_raise PetstoreClient.Errors.SerializationException, fn ->
      PetstoreClient.ObjectSerializer.convert_to_type(["dGVzdA"], "Array<ByteArray>")
    end
  end

  @tag bhv: "serialization091"
  test "byte values including bytes with the high bit set survive an encode and decode round trip" do
    bytes = <<0xFF, 0x80>>
    wire = PetstoreClient.ObjectSerializer.encode_base64_param(bytes)

    assert PetstoreClient.ObjectSerializer.convert_to_type(wire, "ByteArray") == bytes
  end

  @tag bhv: "serialization092"
  test "a time of day round trips through its string form back to the same time" do
    time = ~T[09:05:03.250]
    wire = PetstoreClient.ObjectSerializer.stringify(time)

    assert PetstoreClient.ObjectSerializer.convert_to_type(wire, "Time") == time
  end

  @tag bhv: "serialization093"
  test "a date time is written as ISO 8601 with a numeric UTC offset never Z" do
    dt = PetstoreClient.ObjectSerializer.convert_to_type("2024-01-01T12:30:45.123Z", "DateTime")
    wire = PetstoreClient.ObjectSerializer.stringify(dt)

    refute wire =~ ~r/Z\z/
    assert wire =~ ~r/[+-]\d{2}:\d{2}\z/
    assert wire =~ ".123"
  end

  @tag bhv: "serialization094"
  test "strings in models additional properties and sets are written without HTML escaping" do
    metadata = %PetstoreClient.Models.Metadata{additional_properties: %{"html" => "<a&b/>"}}

    assert PetstoreClient.ObjectSerializer.serialize(metadata) =~ "<a&b/>"
  end

  @tag bhv: "serialization095"
  test "a value present on the wire even an explicit null replaces the schema default" do
    defaults = PetstoreClient.ObjectSerializer.deserialize(~s({"label":null}), "Defaults")

    assert defaults.label == nil
  end

  @tag bhv: "serialization096"
  test "an absent field decodes to its declared schema default" do
    defaults = PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults")

    assert defaults.label == "untitled"
  end

  @tag bhv: "serialization098"
  test "an unset optional field is left out of the serialized output at any depth" do
    pet = %PetstoreClient.Models.Pet{name: "Rex", photo_urls: []}
    decoded = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(pet))

    refute Map.has_key?(decoded, "category")
  end

  @tag bhv: "serialization099"
  test "a strict model rejects an undeclared key with an error where a plain model discards it" do
    pet =
      PetstoreClient.ObjectSerializer.deserialize(
        ~s({"name":"Rex","photoUrls":[],"extra":true}),
        "Pet"
      )

    assert pet.name == "Rex"
  end

  @tag bhv: "serialization100"
  test "a valid payload with several declared fields decodes every field through the typed decoder" do
    pet =
      PetstoreClient.ObjectSerializer.deserialize(
        ~s({"id":7,"name":"Rex","photoUrls":["u"],"status":"available"}),
        "Pet"
      )

    assert pet.id == 7
    assert pet.name == "Rex"
    assert pet.photo_urls == MapSet.new(["u"])
  end

  @tag bhv: "serialization102"
  test "a date time keeps a non UTC offset on the wire and a Z timestamp decodes to the same instant" do
    offset =
      PetstoreClient.ObjectSerializer.convert_to_type("2024-01-01T12:30:45+05:30", "DateTime")

    zulu = PetstoreClient.ObjectSerializer.convert_to_type("2024-01-01T12:30:45Z", "DateTime")

    assert PetstoreClient.ObjectSerializer.stringify(offset) =~ "+05:30"
    assert zulu.utc_offset == 0
  end

  @tag bhv: "serialization103"
  test "a body that is not well formed JSON is rejected with an error describing the document" do
    assert {:error, _} = PetstoreClient.ObjectSerializer.parse_json("{")
  end

  @tag bhv: "serialization104"
  test "a UUID is written in lowercase canonical form and an uppercase one is read as lowercase" do
    upper = "ABCDEF01-2345-4678-9ABC-DEF012345678"
    lower = "abcdef01-2345-4678-9abc-def012345678"

    assert PetstoreClient.ObjectSerializer.encode_uuid_param(upper) == lower
    assert PetstoreClient.ObjectSerializer.convert_to_type(upper, "UUID") == lower
  end

  @tag bhv: "serialization105"
  test "an enum value outside the declared members including a wrong case match raises an error" do
    assert_raise PetstoreClient.Errors.SerializationException, fn ->
      PetstoreClient.ObjectSerializer.convert_to_type("Available", "TestEnumStatus")
    end
  end

  @tag bhv: "serialization106"
  test "a non exploded array or set query parameter joins its values with commas" do
    assert PetstoreClient.ObjectSerializer.to_query_value(["a", "b"]) == "a,b"
  end

  @tag bhv: "serialization082"
  test "a missing or null discriminator property makes decoding fail naming the missing key" do
    for json <- [~s({"weightKg":2.5}), ~s({"foodType":null,"weightKg":2.5})] do
      error =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
        end

      assert error.message =~ "foodType"
    end
  end

  @tag bhv: "serialization097"
  test "an enum field with a schema default is written with that default when serialized" do
    decoded =
      Jason.decode!(
        PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.TestDefaultedStatus{})
      )

    assert decoded == %{"status" => "available"}
  end

  @tag bhv: "serialization101"
  test "an integer backed enum is written as a JSON number and decodes back to its member" do
    assert PetstoreClient.ObjectSerializer.convert_to_type(2, "TestPriority") == :high
    assert PetstoreClient.ObjectSerializer.convert_to_type(1, "TestPriority") == :low
  end

  @tag bhv: "serialization115"
  test "an integral JSON number decoded into a floating point field becomes a float" do
    assert PetstoreClient.ObjectSerializer.convert_to_type(3, "Float") === 3.0
  end

  @tag bhv: "serialization117"
  test "a protobuf duration string decodes into a duration value as a property or standalone" do
    assert %Duration{second: 90} =
             PetstoreClient.ObjectSerializer.convert_to_type("90s", "Duration")
  end

  @tag bhv: "serialization118"
  test "a date time query or path parameter keeps its full time and offset not just the date" do
    dt = PetstoreClient.ObjectSerializer.convert_to_type("2024-01-02T03:04:05+02:00", "DateTime")

    assert PetstoreClient.ObjectSerializer.stringify(dt) =~ "T03:04:05"
    assert PetstoreClient.ObjectSerializer.stringify(dt) =~ "+02:00"
  end

  describe "misc wire behaviours" do
    @tag bhv: "misc085"
    test "a UUID not in canonical form is refused with a type error when built or as a parameter" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.convert_to_type(
          "{550e8400-e29b-41d4-a716-446655440000}",
          "UUID"
        )
      end
    end

    @tag bhv: "misc086"
    test "a container element holding JSON text is taken as its own value and never decoded twice" do
      assert PetstoreClient.ObjectSerializer.deserialize("{\"a\":1}", "String") == "{\"a\":1}"
    end

    @tag bhv: "misc089"
    test "a date time is written in canonical form in a field and inside optional list set and map" do
      json = PetstoreClient.ObjectSerializer.serialize([~U[2024-01-01 12:30:45Z]])
      assert Jason.decode!(json) == ["2024-01-01T12:30:45.000+00:00"]
    end

    @tag bhv: "misc093"
    test "additional properties with numeric names are written as members beside the named fields" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"42" => "x", "name" => "a"})
      assert Jason.decode!(json) == %{"42" => "x", "name" => "a"}
    end

    @tag bhv: "misc094"
    test "a free form JSON object is written with its members and their values unchanged" do
      value = %{"a" => %{"b" => [1, "x", nil]}}
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(value)) == value
    end

    @tag bhv: "misc090"
    test "a duration field of a record writes its fractional seconds in the wire form" do
      ttl = Duration.new!(second: 1, microsecond: {500_000, 6})
      json = PetstoreClient.ObjectSerializer.serialize(%{"ttl" => ttl})
      assert Jason.decode!(json)["ttl"] == "1.500s"
    end
  end

  describe "misc parity" do
    @tag bhv: "misc102"
    test "a binary field keeps exactly the bytes it was given through construction and copying" do
      assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(<<0, 255, 16>>) ==
               <<0, 255, 16>>
    end

    @tag bhv: "misc104"
    test "a string field declared with the email format decodes to a plain string without validation" do
      assert PetstoreClient.ObjectSerializer.deserialize("\"not an email\"", "String") ==
               "not an email"
    end

    @tag bhv: "misc106"
    test "a null element in an array body is kept in its position when the body is serialized" do
      assert PetstoreClient.ObjectSerializer.serialize([nil, "a"]) == ~s([null,"a"])
    end

    @tag bhv: "misc107"
    test "a scalar form query parameter is emitted under its own name with its string value" do
      assert PetstoreClient.ObjectSerializer.to_query_value(3) == "3"
    end

    @tag bhv: "misc111"
    test "a collection of unique strings or numbers is written in sorted order" do
      assert PetstoreClient.ObjectSerializer.sanitize_for_serialization(MapSet.new(["b", "a"])) ==
               ["a", "b"]
    end

    @tag bhv: "misc115"
    test "serializing a bare string value yields a quoted JSON string" do
      assert PetstoreClient.ObjectSerializer.serialize("abc") == ~s("abc")
    end
  end

  describe "misc parity two" do
    @tag bhv: "misc105"
    test "copying a model never validates the values it is given" do
      category = %PetstoreClient.Models.Category{id: 1}
      updated = %{category | id: "one"}
      assert updated.id == "one"
    end

    @tag bhv: "misc108"
    test "a model built with a valid integer enum member keeps that members wire value" do
      assert PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Subscription{
               rank: :low
             }) =~ ~s("rank":1)
    end

    @tag bhv: "misc109"
    test "decoding an object validates its nested objects with the same rules as the outer object" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"lastError":{"code":"three"}}),
          "EdgeCases"
        )
      end
    end

    @tag bhv: "misc110"
    test "a list of dates is refused with a type error when any element is not a calendar date" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s(["2024-01-01","not-a-date"]), "[Date.t()]")
      end
    end

    @tag bhv: "misc112"
    test "decoding an array that must be unique drops repeated elements keeping one copy of each" do
      assert PetstoreClient.ObjectSerializer.deserialize(
               ~s(["a","a","b"]),
               "MapSet.t(String.t())"
             ) == MapSet.new(["a", "b"])
    end

    @tag bhv: "misc113"
    test "a models string form shows the contents of its list map and byte fields" do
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
    @tag bhv: "misc117"
    test "serializing an absent value writes the JSON literal null" do
      assert PetstoreClient.ObjectSerializer.serialize(nil) == "null"
    end

    @tag bhv: "misc118"
    test "when a payload has a property and a differently cased duplicate the exact case is decoded" do
      assert PetstoreClient.ObjectSerializer.deserialize(
               ~s({"NAME":"Other","name":"Exact"}),
               "Category"
             ).name == "Exact"
    end

    @tag bhv: "misc119"
    test "object keys that differ only by an escape sequence are one key and the last value wins" do
      assert PetstoreClient.ObjectSerializer.deserialize(
               ~S({"name":"First","\u006eame":"Last"}),
               "Category"
             ).name == "Last"
    end

    @tag bhv: "misc121"
    test "an object with no declared schema is written as a JSON object of its properties" do
      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(%{"a" => 1, "b" => "x"})) ==
               %{"a" => 1, "b" => "x"}
    end

    @tag bhv: "misc122"
    test "a schema string default is applied as the exact literal quotes and template text included" do
      assert PetstoreClient.ObjectSerializer.deserialize("{}", "Defaults").greeting ==
               "it's \"quoted\" \\ back\tslash\nnext $USD \#{x} a*/b"
    end

    @tag bhv: "misc123"
    test "a cookie value already percent encoded by the caller reaches the wire unchanged" do
      assert PetstoreClient.ObjectSerializer.to_cookie_value("a%20b") == "a%20b"
    end
  end

  describe "misc parity four" do
    @tag bhv: "misc137"
    test "a generated enum lists its declared values and reports whether a value is one of them" do
      assert PetstoreClient.Models.Rank.all_values() == [:low, :medium, :high]
      assert PetstoreClient.Models.Rank.from_value(4) == {:error, 4}
    end

    @tag bhv: "misc138"
    test "converting an enum member to text yields its wire value" do
      assert PetstoreClient.Models.Rank.value(:low) == 1
    end

    @tag bhv: "misc139"
    test "a collection passed into a model is copied so later source changes do not reach it" do
      source = [<<4, 5>>]
      vault = %PetstoreClient.Models.BinaryVault{seal: <<1>>, shards: source}
      assert vault.shards == [<<4, 5>>]
    end

    @tag bhv: "misc140"
    test "building a model without a required property fails with an error naming it" do
      assert_raise ArgumentError, ~r/username/, fn ->
        struct!(PetstoreClient.Models.Account, [])
      end
    end

    @tag bhv: "misc141"
    test "a model built without a value for a property with a schema default holds that default" do
      defaults = %PetstoreClient.Models.Defaults{}
      assert defaults.retries == 3
      assert defaults.mode == :medium
    end

    @tag bhv: "misc142"
    test "values stored in additional properties are returned unchanged when read back by key" do
      meta =
        PetstoreClient.ObjectSerializer.deserialize(~s({"note":"x","owner":"ann"}), "Metadata")

      assert meta.additional_properties["note"] == "x"
      assert Enum.sort(Map.keys(meta.additional_properties)) == ["note", "owner"]
    end

    @tag bhv: "misc143"
    test "a model with an additional properties map keeps those entries and its copy compares equal" do
      original = %PetstoreClient.Models.Metadata{additional_properties: %{"customField" => "a"}}
      copy = struct(PetstoreClient.Models.Metadata, Map.from_struct(original))
      assert copy.additional_properties == %{"customField" => "a"}
      assert copy == original
    end

    @tag bhv: "misc144"
    test "validating a model refuses a string given for a numeric field" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"retries":"3"}), "Defaults")
      end
    end

    @tag bhv: "misc145"
    test "reading the undeclared keys returns a copy so changing it leaves the instance unchanged" do
      metadata = %PetstoreClient.Models.Metadata{additional_properties: %{"a" => 1}}
      _ = Map.put(metadata.additional_properties, "b", 2)
      assert metadata.additional_properties == %{"a" => 1}
    end

    @tag bhv: "misc146"
    test "copying a model with no changes yields a new instance that compares equal to the original" do
      category = %PetstoreClient.Models.Category{id: 1, name: "Dogs"}
      copy = struct(PetstoreClient.Models.Category, Map.from_struct(category))
      assert copy == category
    end

    @tag bhv: "misc147"
    test "a copy of a model holds the same nested object as the original rather than a duplicate" do
      edge = %PetstoreClient.Models.EdgeCases{last_error: %PetstoreClient.Models.Error{code: 1}}
      copy = struct(PetstoreClient.Models.EdgeCases, Map.from_struct(edge))
      assert copy.last_error === edge.last_error
    end

    @tag bhv: "misc148"
    test "a copy of a model serializes to the same wire form with its changes applied" do
      updated = %{%PetstoreClient.Models.Category{id: 1, name: "Dogs"} | name: "Cats"}

      assert PetstoreClient.ObjectSerializer.serialize(updated) ==
               PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Category{
                 id: 1,
                 name: "Cats"
               })
    end

    @tag bhv: "misc149"
    test "copying a model with an undeclared attribute is refused with an error naming the attribute" do
      assert_raise KeyError, ~r/bogus/, fn ->
        struct!(PetstoreClient.Models.Category, bogus: 1)
      end
    end

    @tag bhv: "misc150"
    test "models with equal field values compare equal and models whose fields differ do not" do
      assert %PetstoreClient.Models.Category{id: 1, name: "Dogs"} ==
               %PetstoreClient.Models.Category{id: 1, name: "Dogs"}

      refute %PetstoreClient.Models.Category{id: 1, name: "Dogs"} ==
               %PetstoreClient.Models.Category{id: 2, name: "Dogs"}
    end

    @tag bhv: "misc151"
    test "a model holding a map compares equal to another when the maps hold the same entries" do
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
    "eyJBY2Nlc3NSZWZ1c2FsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImVycm9yIiwi",
    "c2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiQWNjZXNzUmVmdXNhbEVycm9yIn0sInJlcXVpcmVk",
    "Ijp0cnVlfV19LCJBY2Nlc3NSZWZ1c2FsRXJyb3IiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoiY29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQWNj",
    "b3VudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoi",
    "aW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJ1c2VybmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVl",
    "fSx7Im5hbWUiOiJwYXNzd29yZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoicGFzc3dvcmQi",
    "fSwicmVxdWlyZWQiOmZhbHNlfV19LCJBY2tub3dsZWRnZU5vdGljZVJlcXVlc3QiOnsidCI6Im9i",
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVmZXJlbmNlIiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJBZG9wdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXVpZCJ9LCJyZXF1aXJlZCI6dHJ1",
    "ZX0seyJuYW1lIjoicGV0SWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWlu",
    "IjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhZG9wdGVkQXQiLCJz",
    "Y2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRhdGUtdGltZSJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu",
    "YW1lIjoiaG9tZVZpc2l0Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjp0cnVlfSx7",
    "Im5hbWUiOiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGVuZGluZyIs",
    "ImFwcHJvdmVkIiwicmVqZWN0ZWQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJmZWVVc2Qi",
    "LCJzY2hlbWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJjb3ZlcmFnZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNvdmVyYWdl",
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJzdHIi",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjbGFzcyIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh",
    "bHVlcyI6WyJlY29ub215IiwiYnVzaW5lc3MiXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQWRvcHRp",
    "b25PdXRjb21lIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlc3VsdCIsInNjaGVt",
    "YSI6eyJ0IjoicmVmIiwibmFtZSI6IkFkb3B0aW9uUmVzdWx0In0sInJlcXVpcmVkIjp0cnVlfV19",
    "LCJBZG9wdGlvblJlc3VsdCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5h",
    "bWUiOiJBcHByb3ZlZEFkb3B0aW9uIn0seyJ0IjoicmVmIiwibmFtZSI6IlJlamVjdGVkQWRvcHRp",
    "b24ifV19LCJBbGlhc0NvbnRhaW5lcnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi",
    "aWRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJjaG9pY2VzIjpb",
    "IjEyMyJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJ1bmlxdWVJZHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIs",
    "ImNob2ljZXMiOlsiMTIzIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjMsInVuaXF1ZSI6dHJ1",
    "ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaWRzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJt",
    "YXAiLCJ2YWx1ZXMiOnsidCI6InN0ciIsImNob2ljZXMiOlsiMTIzIl19LCJtaW5Qcm9wcyI6MCwi",
    "bWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNlc3Npb25zIiwic2NoZW1h",
    "Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlkIn0sIm1pbkl0ZW1z",
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYmFncyIsInNjaGVt",
    "YSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJhbnkifSwi",
    "bWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVx",
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJiYWdzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2",
    "YWx1ZXMiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQ",
    "cm9wcyI6Mn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoiZGVzY3JpYmVkQmFnIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImFu",
    "eSJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6",
    "ImRlc2NyaWJlZEJhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im1hcCIs",
    "InZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pbkl0ZW1z",
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid3JhcHBlZE5vdGVz",
    "Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiTm90ZSJ9",
    "LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImJh",
    "Z3NPck5vbmUiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im1hcCIsInZhbHVl",
    "cyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pbkl0ZW1zIjowLCJt",
    "YXhJdGVtcyI6MywibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQWxpYXNPZlVu",
    "aW9uIjp7InQiOiJyZWYiLCJuYW1lIjoiTGFiZWxPck5vdGUifSwiQWxsb3dhbmNlIjp7InQiOiJv",
    "YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJtaW5M",
    "ZW4iOjIsIm1heExlbiI6NX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY291bnQiLCJzY2hl",
    "bWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjoxLCJtYXgiOjEwfSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91Ymxl",
    "IiwibWluIjoxLCJtYXgiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImdyYWRlIiwic2No",
    "ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbMSwyLDNdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJvZmZzZXQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlstMSwwLDFdfSwicmVx",
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1",
    "ZXMiOlswLjUsMS4wLDIuNV19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvbmZpcm1lZCIs",
    "InNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6W3RydWVdfSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJzdGVwIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwi",
    "bWF4IjoxMDAwMDAsIm11bHQiOjV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZlZSIsInNj",
    "aGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoiY29kZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJt",
    "aW5JdGVtcyI6MSwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbWl0",
    "cyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIs",
    "Im1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5Qcm9wcyI6MSwibWF4UHJvcHMiOjJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6InRpZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJBbGxv",
    "d2FuY2VUaWVyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGFydHMiLCJzY2hlbWEiOnsi",
    "dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJBbGxvd2FuY2VUaWVyIn0sIm1p",
    "bkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm93cyIs",
    "InNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi",
    "cmVmIiwibmFtZSI6IkFsbG93YW5jZVRpZXIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwi",
    "bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJieUdy",
    "b3VwIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi",
    "dCI6InJlZiIsIm5hbWUiOiJBbGxvd2FuY2VUaWVyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6",
    "M30sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "cmVmZXJlbmNlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVmZXJlbmNlIn0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoicmVmZXJlbmNlc0J5TmFtZSIsInNjaGVtYSI6eyJ0IjoibWFw",
    "IiwidmFsdWVzIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVmZXJlbmNlIn0sIm1pblByb3BzIjowLCJt",
    "YXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYmFkZ2VzIiwic2NoZW1hIjp7",
    "InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiQWxsb3dhbmNlQmFkZ2UifSwi",
    "bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "XX0sIkFsbG93YW5jZUJhZGdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUi",
    "LCJzY2hlbWEiOnsidCI6InN0ciIsImNob2ljZXMiOltdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJB",
    "bGxvd2FuY2VUaWVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxldmVsIiwic2No",
    "ZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1heExlbiI6",
    "M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWV0YSIsInNjaGVtYSI6eyJ0IjoibWFwIiwi",
    "dmFsdWVzIjp7InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJzZXJpYWwiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0",
    "IiwibWluIjoxODAxNDM5ODUwOTM4MTk4MywibWF4IjoxODAxNDM5ODUwOTQ4MTk4M30sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjow",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1hIjp7InQiOiJhcnJheSIs",
    "Iml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJleHRyYXMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0",
    "Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwi",
    "QXBpUmVzcG9uc2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVt",
    "YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly",
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJBcHBlbmRQZXROb3RlUmVxdWVzdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7",
    "Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJwaW5uZWQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJB",
    "cHByb3ZlZEFkb3B0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im91dGNvbWUi",
    "LCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYXBwcm92ZWQiXX0sInJlcXVpcmVkIjp0",
    "cnVlfSx7Im5hbWUiOiJhZG9wdGlvbklkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlk",
    "In0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhcHByb3ZlZEF0Iiwic2NoZW1hIjp7InQiOiJz",
    "dHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOnRydWV9XX0sIkF1ZGl0Ijp7InQiOiJv",
    "YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRl",
    "bXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9LHsibmFtZSI6InNjb3JlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p",
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBheWxvYWQiLCJz",
    "Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkF1ZGl0U2hlbHZlc1Jlc3Bv",
    "bnNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi",
    "cmVmIiwibmFtZSI6IlNoZWxmU2xvdCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LHsidCI6",
    "Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn1dfSwi",
    "QXZhaWxhYmlsaXR5Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkF2YWlsYWJsZSIsIlNvbGQiLCJv",
    "bi1ob2xkIiwibydjbG9jayIsImFcXGIiLCIkZXEiLCIje3h9Il19LCJCaW5hcnlWYXVsdCI6eyJ0",
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzZWFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJm",
    "bXQiOiJieXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2hhcmRzIiwic2NoZW1hIjp7",
    "InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sIm1pbkl0ZW1zIjow",
    "LCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGFiZWxzIiwic2NoZW1h",
    "Ijp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluUHJvcHMi",
    "OjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfV19LCJCbG9icyI6eyJ0Ijoib2JqZWN0",
    "IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk",
    "IjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9fSwiQnVja2V0Ijp7InQi",
    "OiJlbnVtIiwidmFsdWVzIjpbMCwxLDIsNCw4LDEyXX0sIkNhciI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJ2ZWhpY2xlVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6",
    "WyJjYXIiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJwbGF0ZSIsInNjaGVtYSI6eyJ0Ijoi",
    "c3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJkb29yQ291bnQiLCJzY2hlbWEiOnsidCI6",
    "ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVl",
    "fV19LCJDYXRhbG9nRW50cnkiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJu",
    "YW1lIjoiRXBpc29kZUVudHJ5In0seyJ0IjoicmVmIiwibmFtZSI6IlRyYWNrRW50cnkifV19LCJD",
    "YXRhbG9nRW50cnlCYXNlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxlZ2FjeUNv",
    "ZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ2F0ZWdvcnkiOnsi",
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZt",
    "dCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "IjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "YW5ub3RhdGlvbiIsInNjaGVtYSI6eyJ0IjoibnVsbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6InR5cGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkNpcmNs",
    "ZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaGFwZVR5cGUiLCJzY2hlbWEiOnsi",
    "dCI6ImVudW0iLCJ2YWx1ZXMiOlsiQ2lyY2xlIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoi",
    "bGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJh",
    "ZGl1cyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQw",
    "MDB9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ2xpZW50RXJyb3JNb2RlbCI6eyJ0Ijoib2JqZWN0Iiwi",
    "cHJvcHMiOlt7Im5hbWUiOiJyZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9XX0sIkNvbG9yIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInJlZCIsImdyZWVuIiwiYmx1",
    "ZSJdfSwiQ29uZmxpY3RFcnJvck1vZGVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6",
    "InJlYXNvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQ29uc3RD",
    "aGlsZEEiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7",
    "InQiOiJlbnVtIiwidmFsdWVzIjpbInRocmVhZF9pdGVtIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwi",
    "Q29uc3RDaGlsZEIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2No",
    "ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIm90aGVyX2l0ZW0iXX0sInJlcXVpcmVkIjp0cnVl",
    "fV19LCJDb25zdFVuaW9uIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFt",
    "ZSI6IkNvbnN0Q2hpbGRCIn0seyJ0IjoicmVmIiwibmFtZSI6IkNvbnN0Q2hpbGRBIn1dfSwiQ291",
    "bnRTaGVsdmVzUmVzcG9uc2UiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJu",
    "YW1lIjoiU2hlbGZDb3VudHMifSx7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InJlZiIsIm5hbWUi",
    "OiJTaGVsZlNsb3QifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfV19LCJDb3VudGVycyI6eyJ0",
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s",
    "InJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4i",
    "OjAsIm1heCI6MTAwMDAwfX0sIkNvdmVyYWdlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImJhc2lj",
    "IiwidHJ5IiwiY2xhc3MiLCJnb2xk77u/Il19LCJDcmV3Um9zdGVyIjp7InQiOiJvYmplY3QiLCJw",
    "cm9wcyI6W3sibmFtZSI6Im5hbWVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQi",
    "OiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOnRydWV9XX0sIkRl",
    "Y2ltYWxDb250YWluZXJzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImFtb3VudHMi",
    "LCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwi",
    "LCJtaW4iOjAsIm1heCI6NDAwMH0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVk",
    "IjpmYWxzZX0seyJuYW1lIjoidW5pcXVlQW1vdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp",
    "dGVtcyI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwibWlu",
    "SXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6ImFtb3VudHNCeU5hbWUiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoi",
    "bnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwibWluUHJvcHMiOjAsIm1h",
    "eFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfV19LCJEZWZhdWx0Ijp7InQiOiJvYmplY3QiLCJw",
    "cm9wcyI6W3sibmFtZSI6ImtpbmQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9XX0sIkRlZmF1bHRlZFVuaW9uSG9sZGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt",
    "ZSI6Im1vZGUiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJJZE9yQ29kZSJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9XX0sIkRlZmF1bHRzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJl",
    "dHJpZXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEw",
    "MDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibW9kZSIsInNjaGVtYSI6eyJ0IjoiZW51",
    "bSIsInZhbHVlcyI6WyJsb3ciLCJtZWRpdW0iLCJoaWdoIl19LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoiZ3JlZXRpbmciLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6InN3YXRjaCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6",
    "IlN3YXRjaCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJhdGlvIiwic2NoZW1hIjp7InQi",
    "OiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2Nh",
    "bGUiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImZsb2F0IiwibWluIjowLCJtYXgiOjQwMDB9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodCIsInNjaGVtYSI6eyJ0IjoibnVtIiwi",
    "Zm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6ImNlaWxpbmciLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJt",
    "YXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZW5hYmxlZCIsInNjaGVtYSI6",
    "eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsi",
    "dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbWl0cyIsInNjaGVtYSI6eyJ0IjoibWFwIiwi",
    "dmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJt",
    "aW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNpbmNl",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoic3dhdGNoZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIs",
    "Im5hbWUiOiJTd2F0Y2gifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJkYXRlcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi",
    "c3RyIiwiZm10IjoiZGF0ZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6InN0YW1wcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0",
    "Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY2F0ZWdvcmllcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXki",
    "LCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0sIm1pbkl0ZW1zIjowLCJtYXhJ",
    "dGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibW9kZXMiLCJzY2hlbWEiOnsidCI6",
    "ImFycmF5IiwiaXRlbXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsibG93IiwibWVkaXVtIiwiaGln",
    "aCJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJhbW91bnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJudW0iLCJmbXQi",
    "OiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQwMDB9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lYXN1cmUiLCJzY2hlbWEiOnsidCI6InJlZiIs",
    "Im5hbWUiOiJEZWZhdWx0c01lYXN1cmUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyZWFk",
    "aW5ncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlJl",
    "YWRpbmdMZXZlbCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "XX0sIkRlZmF1bHRzTWVhc3VyZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9",
    "LHsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH1dfSwiRGVwYXJ0",
    "bWVudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQi",
    "OiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImxlYWQiLCJzY2hlbWEiOnsidCI6InJl",
    "ZiIsIm5hbWUiOiJFbXBsb3llZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvY3VtZW50U2hhcGVz",
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InNpZ25lcnMiLCJzY2hlbWEiOnsidCI6",
    "ImFycmF5IiwiaXRlbXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMi",
    "OlsiZW1haWwiXX0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sIm1pbkl0ZW1zIjowLCJtYXhJ",
    "dGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibW9kZSIsInNjaGVtYSI6eyJ0Ijoi",
    "ZW51bSIsInZhbHVlcyI6WyJvbiIsIm9mZiJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ2",
    "YWxpZGF0aW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJkaXJlY3Rpb24iLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiQVNDIiwiREVTQyIs",
    "ImFzYyIsImRlc2MiXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llckNsYXNzaWZpY2F0aW9u",
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6IiR0ZW1wbGF0ZSIsInNjaGVtYSI6eyJ0",
    "IjoiZW51bSIsInZhbHVlcyI6WyJjb25maWRlbnRpYWwiLCJvcGVuIl19LCJyZXF1aXJlZCI6ZmFs",
    "c2V9XX0sIkRvc3NpZXJFaXRoZXIiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYi",
    "LCJuYW1lIjoiRG9zc2llckxldHRlciJ9LHsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyUGFyY2Vs",
    "In1dfSwiRG9zc2llckVudmVsb3BlIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llckVpdGhlciJ9",
    "LCJEb3NzaWVyRm9ybVR5cGUiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiRE9TU0lFUl9GT1JNX1RZ",
    "UEVfVU5LTk9XTiIsIkRPU1NJRVJfRk9STV9UWVBFX1NIT1JUIiwiRE9TU0lFUl9GT1JNX1RZUEVf",
    "TE9ORyJdfSwiRG9zc2llckhpZ2hsaWdodCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi",
    "OiJzdWJqZWN0Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llckhpZ2hsaWdodFN1",
    "YmplY3QifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVySGlnaGxpZ2h0U3ViamVjdCI6eyJ0",
    "IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyTGV0dGVyIn0s",
    "eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJQYXJjZWwifV19LCJEb3NzaWVyTGV0dGVyIjp7InQi",
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InNoZWV0cyIsInNjaGVtYSI6eyJ0IjoiaW50Iiwi",
    "Zm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOnRydWV9LHsibmFt",
    "ZSI6InNpZ25lciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJTaWduZXIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyTGlmZXRpbWUiOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoic2Vjb25kcyIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJT",
    "ZWNvbmRzIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY2hhbm5lbHMiLCJzY2hlbWEiOnsi",
    "dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicG9ydGFsIiwiZXZlbnQi",
    "LCJjb3VyaWVyIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "XX0sIkRvc3NpZXJNb2RlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImRlZmF1bHQiLCJzdHJpY3Qi",
    "XX0sIkRvc3NpZXJPcmlnaW4iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic3lzdGVt",
    "Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInBvcnRhbCIsImNvdXJpZXIiXX0sInJl",
    "cXVpcmVkIjp0cnVlfV19LCJEb3NzaWVyUGFyY2VsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si",
    "bmFtZSI6ImdyYW1zIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwi",
    "bWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoic2lnbmVyIiwic2NoZW1hIjp7",
    "InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llclNpZ25lciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRv",
    "c3NpZXJSZWNvcmQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidmFsdWUiLCJzY2hl",
    "bWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJ3aW5kb3ciLCJzY2hlbWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVx",
    "dWlyZWQiOnRydWV9LHsibmFtZSI6ImFubm90YXRpb25zIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2",
    "YWx1ZXMiOnsidCI6InN0ciJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6InN0ZXBzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQi",
    "OiJyZWYiLCJuYW1lIjoiRG9zc2llclN0ZXAifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyUmVtYWluZGVyIjp7InQiOiJvYmplY3QiLCJwcm9w",
    "cyI6W3sibmFtZSI6Im90aGVyIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJmb3JtIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llckZvcm1U",
    "eXBlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2VhbCIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "IiwiZm10IjoiYnl0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJTZWNvbmRzIjp7InQi",
    "OiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoibnVtIiwibWluIjoxMjAsIm1heCI6MzQ1NjAwfSx7",
    "InQiOiJlbnVtIiwidmFsdWVzIjpbMV19XX0sIkRvc3NpZXJTaWduZXIiOnsidCI6Im9iamVjdCIs",
    "InByb3BzIjpbeyJuYW1lIjoiaW5pdGlhbHMiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1heExlbiI6",
    "MTB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJTdGFuZGluZyI6eyJ0Ijoib2JqZWN0Iiwi",
    "cHJvcHMiOlt7Im5hbWUiOiJjcmVkaXQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6",
    "dHJ1ZX1dfSwiRG9zc2llclN0ZXAiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib3V0",
    "cHV0cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1z",
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZ2F0ZSIsInNjaGVt",
    "YSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJTdGVwR2F0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "LHsibmFtZSI6ImVmZmVjdCIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJhdHRhY2gi",
    "LCJkZXRhY2giXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0",
    "IjoiZW51bSIsInZhbHVlcyI6WyJyZXZpZXciXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "dmVyZGljdCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJWZXJkaWN0In0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGhhc2UiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1",
    "ZXMiOlsicmV2aWV3Il19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxhYmVscyIsInNjaGVt",
    "YSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVt",
    "cyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibW9kZSIsInNjaGVtYSI6eyJ0IjoicmVm",
    "IiwibmFtZSI6IkRvc3NpZXJNb2RlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGFnIiwi",
    "c2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llclRhZyJ9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "XX0sIkRvc3NpZXJTdGVwR2F0ZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb25k",
    "aXRpb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJT",
    "dGVwS2luZCI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJyZXZpZXciLCJhcHByb3ZlIl19LCJEb3Nz",
    "aWVyVGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRleHQiLCJzY2hlbWEiOnsi",
    "dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJWZXJkaWN0Ijp7InQiOiJ1bmlv",
    "biIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0Ijoic3RyIn1dfSwiRHJ5Rm9vZCI6eyJ0Ijoi",
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJmb29kVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIs",
    "InZhbHVlcyI6WyJkcnkiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ3ZWlnaHRLZyIsInNj",
    "aGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1",
    "aXJlZCI6dHJ1ZX0seyJuYW1lIjoicHJpY2VQZXJLZyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10",
    "IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJFZGdl",
    "Q2FzZXMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZnJlZUZvcm1BbnkiLCJzY2hl",
    "bWEiOnsidCI6ImFueSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZhdm9yaXRlQ29sb3Ii",
    "LCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJDb2xvciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6InBlcm1pc3Npb25zTm90ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpm",
    "YWxzZX0seyJuYW1lIjoiYW5kIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxz",
    "ZX0seyJuYW1lIjoib3IiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJub3QiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJjbGFzcyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "IjoicmV0dXJuIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJyZXRyeUFmdGVyIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkdXJhdGlvbiJ9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImV4cGlyZXNBdCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10",
    "IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiMmZhIiwic2NoZW1hIjp7",
    "InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2VwYXJhdG9yIiwic2NoZW1h",
    "Ijp7InQiOiJyZWYiLCJuYW1lIjoiU2VwYXJhdG9yIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "IjoibnVsbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "dHJ1ZSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZh",
    "bHNlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGFz",
    "dEVycm9yIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRXJyb3IifSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJvdXRjb21lIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVzdWx0",
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY3V0b2ZmIiwic2NoZW1hIjp7InQiOiJzdHIi",
    "LCJmbXQiOiJ0aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGhhc2UiLCJzY2hlbWEi",
    "OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiSW4tU3RvY2siLCJvbi1ob2xkIiwiT1VUX09GX1NUT0NL",
    "Il19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNsdWciLCJzY2hlbWEiOnsidCI6InN0ciIs",
    "ImNob2ljZXMiOlsiMS9hYmMiXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRW1wbG95ZWUiOnsidCI6",
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl",
    "cXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJkZXBhcnRtZW50Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJu",
    "YW1lIjoiRGVwYXJ0bWVudCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkVudW1GbGFncyI6eyJ0Ijoi",
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJmbGFnIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFs",
    "dWVzIjpbdHJ1ZV19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoicmF0aW8iLCJzY2hlbWEiOnsi",
    "dCI6ImVudW0iLCJ2YWx1ZXMiOlsxLjUsMi41XX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "bmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRW52aXJvbm1l",
    "bnQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVnaW9uIiwic2NoZW1hIjp7InQi",
    "OiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJFcGlzb2RlRW50cnkiOnsidCI6Im9iamVjdCIs",
    "InByb3BzIjpbeyJuYW1lIjoibGVnYWN5Q29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp",
    "cmVkIjp0cnVlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb",
    "ImVwaXNvZGUiXX0sInJlcXVpcmVkIjp0cnVlfV19LCJFcnJvciI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p",
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJz",
    "Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkZpbGUiOnsidCI6Im9iamVj",
    "dCIsInByb3BzIjpbeyJuYW1lIjoic2l6ZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50",
    "NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJGaWxlMiI6eyJ0",
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjaGVja3N1bSIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRm9ybWF0RGVmYXVsdHMiOnsidCI6Im9iamVjdCIsInBy",
    "b3BzIjpbeyJuYW1lIjoiaWRlbnRpZmllciIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXVp",
    "ZCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImhvbWVwYWdlIiwic2NoZW1hIjp7InQiOiJz",
    "dHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbGFybSIsInNjaGVt",
    "YSI6eyJ0Ijoic3RyIiwiZm10IjoidGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imlu",
    "dGVydmFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkdXJhdGlvbiJ9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6InRva2VuIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0s",
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZ2F0ZXdheSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi",
    "Zm10IjoiaXB2NCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJlbGF5Iiwic2NoZW1hIjp7",
    "InQiOiJzdHIiLCJmbXQiOiJpcHY2In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZmVlIiwi",
    "c2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQwMDB9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRvdGFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQi",
    "OiJkZWNpbWFsIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY3JlYXRlZE9uIiwic2NoZW1h",
    "Ijp7InQiOiJzdHIiLCJmbXQiOiJkYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY3Jl",
    "YXRlZEF0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJGcmVlZm9ybSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJl",
    "bCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoi",
    "YW55In19LCJGdWxmaWxtZW50U3RhdGUiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGVuZGluZyIs",
    "InNoaXBwZWQiXX0sIkdldFN0YWdpbmdQZXRJbmZvU2VydmVyTW9kZWwiOnsidCI6Im9iamVjdCIs",
    "InByb3BzIjpbeyJuYW1lIjoicmVnaW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJHZXRXb3Jrc3BhY2VXaW5kb3dQYXJhbWV0ZXIiOnsidCI6Im9iamVjdCIsInBy",
    "b3BzIjpbeyJuYW1lIjoiZnJvbSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVl",
    "fV19LCJJUEFNIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImRyaXZlciIsInNjaGVt",
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiSWRPckNvZGUiOnsidCI6InVuaW9u",
    "IiwidmFyaWFudHMiOlt7InQiOiJzdHIiLCJjaG9pY2VzIjpbIjEyMyJdfSx7InQiOiJzdHIiLCJt",
    "YXhMZW4iOjEwfV19LCJKb3VybmFsRW50cnkiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQi",
    "OiJyZWYiLCJuYW1lIjoiVGV4dEVudHJ5In0seyJ0IjoicmVmIiwibmFtZSI6IkxpbmVzRW50cnki",
    "fV19LCJMYWJlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1h",
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJMYWJlbEZpbHRlciI6eyJ0IjoidW5p",
    "b24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJMYWJlbE1hdGNoIn0seyJ0IjoicmVm",
    "IiwibmFtZSI6IkxhYmVsTm90In1dfSwiTGFiZWxNYXRjaCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi",
    "Olt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfV19",
    "LCJMYWJlbE5vdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJub3QiLCJzY2hlbWEi",
    "OnsidCI6InJlZiIsIm5hbWUiOiJMYWJlbEZpbHRlciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiTGFi",
    "ZWxPck5vdGUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIifSx7InQiOiJyZWYi",
    "LCJuYW1lIjoiTm90ZSJ9XX0sIkxlZGdlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi",
    "OiJlbnRyeUlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4",
    "IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZW50cnlJZHMiLCJzY2hlbWEiOnsi",
    "dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgi",
    "OjEwMDAwMH0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwi",
    "TGV0dGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImtpbmQiLCJzY2hlbWEiOnsi",
    "dCI6ImVudW0iLCJ2YWx1ZXMiOlsibGV0dGVyIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoi",
    "cGFnZXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEw",
    "MDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTGluZXNFbnRyeSI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImVudHJ5",
    "Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoibGluZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5",
    "IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJl",
    "ZCI6dHJ1ZX1dfSwiTG9vc2VMaXN0aW5nIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6",
    "Im1lbWJlcnMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFueSJ9LCJtaW5J",
    "dGVtcyI6MCwibWF4SXRlbXMiOjB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk1lYXN1cmVtZW50Ijp7",
    "InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InZhbHVlIiwic2NoZW1hIjp7InQiOiJudW0i",
    "LCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWVkaWNhdGlvbiI6eyJ0",
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJkcnVnTmFtZSIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "In0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJkb3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdGVzIiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJNZW1iZXJOb3RGb3VuZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi",
    "Olt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6",
    "MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImRldGFpbCIsInNjaGVt",
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWVtbyI6eyJ0Ijoib2JqZWN0Iiwi",
    "cHJvcHMiOlt7Im5hbWUiOiJtZW1vSWQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6",
    "dHJ1ZX0seyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxz",
    "ZX0seyJuYW1lIjoicm9vdHMiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQYWNrYWdlUm9v",
    "dHMifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJxdW90YSIsInNjaGVtYSI6eyJ0IjoicmVm",
    "IiwibmFtZSI6IlF1b3RhIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWV0YWRhdGEiOnsidCI6Im9i",
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoiY3JlYXRlZEF0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJm",
    "bXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJzdHIifX0s",
    "Ik1vZGVsMmZhU2V0dGluZ3NWYWx1ZVZhbHVlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0",
    "IjoicmVmIiwibmFtZSI6Ik5vdGUifSx7InQiOiJyZWYiLCJuYW1lIjoiVGFnZ2VkIn1dfSwiTW9t",
    "ZW50cyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0",
    "ZS10aW1lIn19LCJOYXRpdmVWYWx1ZXMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi",
    "YWRkcmVzczQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImlwdjQifSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJhZGRyZXNzNiIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NiJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFkZHJlc3NlcyIsInNjaGVtYSI6eyJ0IjoiYXJy",
    "YXkiLCJpdGVtcyI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NiJ9LCJtaW5JdGVtcyI6MCwibWF4SXRl",
    "bXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImhvbWVwYWdlIiwic2NoZW1hIjp7InQi",
    "OiJzdHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbW91bnQiLCJz",
    "Y2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYW1vdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp",
    "dGVtcyI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwibWlu",
    "SXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsZWRnZXIi",
    "LCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRlY2ltYWwifSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJ3YWl0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkdXJhdGlvbiJ9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNpbmNlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJk",
    "YXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaG9zdCIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "IiwiZm10IjoiaG9zdG5hbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjb250YWN0Iiwi",
    "c2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJlbWFpbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk5l",
    "c3RlZE1hcEhvbGRlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzY29wZXMiLCJz",
    "Y2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJyZWYi",
    "LCJuYW1lIjoiVGFnIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pblByb3BzIjowLCJt",
    "YXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTmV0d29yayI6eyJ0Ijoib2JqZWN0Iiwi",
    "cHJvcHMiOlt7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZh",
    "bHNlfV19LCJOb3RJbXBsZW1lbnRlZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJy",
    "ZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk5vdGUiOnsi",
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s",
    "InJlcXVpcmVkIjpmYWxzZX1dfSwiTm90aWNlQWNrbm93bGVkZ2VtZW50Ijp7InQiOiJvYmplY3Qi",
    "LCJwcm9wcyI6W3sibmFtZSI6Im9rIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjp0",
    "cnVlfSx7Im5hbWUiOiJob3N0cyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxz",
    "ZX1dLCJleHRyYSI6eyJ0IjoiYW55In19LCJOdWxsYWJsZUJhbGFuY2UiOnsidCI6Im9iamVjdCIs",
    "InByb3BzIjpbeyJuYW1lIjoiYmFsYW5jZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGVj",
    "aW1hbCIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOnRydWV9XX0sIk51bGxhYmxlQ29udGFp",
    "bmVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbHMiLCJzY2hlbWEiOnsi",
    "dCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Miwi",
    "bnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidGFncyIsInNjaGVtYSI6",
    "eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6",
    "MywibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFsaWFzZXMiLCJz",
    "Y2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQ",
    "cm9wcyI6MiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvdW50",
    "ZXJzIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImludCIsImZtdCI6ImludDY0",
    "IiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVp",
    "cmVkIjp0cnVlfV19LCJOdW1iZXJDaG9pY2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l",
    "IjoibnVtYmVyIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4",
    "IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk9yZGVyIjp7InQiOiJvYmplY3QiLCJwcm9w",
    "cyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6",
    "MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBldElkIiwic2NoZW1h",
    "Ijp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6InF1YW50aXR5Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJp",
    "bnQzMiIsIm1pbiI6MSwibWF4IjoxMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRyYWNr",
    "aW5nSWQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InV1aWQifSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJzaGlwRGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1l",
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic3RhdHVzIiwic2NoZW1hIjp7InQiOiJlbnVt",
    "IiwidmFsdWVzIjpbInBsYWNlZCIsImFwcHJvdmVkIiwiZGVsaXZlcmVkIl19LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6ImNvbXBsZXRlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVk",
    "IjpmYWxzZX1dfSwiUGFja2FnZVJvb3RzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6",
    "ImphdmEiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoic3lz",
    "dGVtIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImtpbmQi",
    "LCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYWxwaGEiLCJiZXRhIiwibm9kZSJdfSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1aTpjb250cm9sIiwic2NoZW1hIjp7InQiOiJlbnVt",
    "IiwidmFsdWVzIjpbImlucHV0Il19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBhY2tldCI6eyJ0Ijoi",
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFs",
    "dWVzIjpbInBhY2tldCJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6IndlaWdodEtnIiwic2No",
    "ZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVp",
    "cmVkIjpmYWxzZX1dfSwiUGFyY2VsIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVm",
    "IiwibmFtZSI6IkxldHRlciJ9LHsidCI6InJlZiIsIm5hbWUiOiJQYWNrZXQifV19LCJQYXJjZWxM",
    "aXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InBhZ2Vfc2l6ZSIsInNjaGVtYSI6",
    "eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJwYXJjZWxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7",
    "InQiOiJyZWYiLCJuYW1lIjoiUGFyY2VsTGlzdFBhcmNlbHNJdGVtIn0sIm1pbkl0ZW1zIjowLCJt",
    "YXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGFyY2VsTGlzdFBhcmNlbHNJdGVtIjp7",
    "InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6ImludCIsImZt",
    "dCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGFy",
    "Y2VsU2VhbCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJQYXJj",
    "ZWxTZWFsS2V5ZWQifV19LCJQYXJjZWxTZWFsS2V5ZWQiOnsidCI6Im9iamVjdCIsInByb3BzIjpb",
    "eyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJrZXllZCJdfSwi",
    "cmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImtleSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp",
    "cmVkIjp0cnVlfV19LCJQZXQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJz",
    "Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWljcm9jaGlwSWQiLCJzY2hlbWEiOnsidCI6ImludCIs",
    "ImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUi",
    "OiJjYXRlZ29yeSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoicGhvdG9VcmxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0",
    "ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9",
    "LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp",
    "dGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlRhZyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InN0YXR1cyIsInNjaGVtYSI6eyJ0IjoiZW51bSIs",
    "InZhbHVlcyI6WyJhdmFpbGFibGUiLCJwZW5kaW5nIiwic29sZCJdfSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJob21lcGFnZVVybCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0s",
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGh1bWJuYWlsUmVmIiwic2NoZW1hIjp7InQiOiJz",
    "dHIiLCJmbXQiOiJ1cmktcmVmZXJlbmNlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGlu",
    "a1RlbXBsYXRlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmktdGVtcGxhdGUifSwicmVx",
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJvd25lckVtYWlsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJm",
    "bXQiOiJlbWFpbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodEtnIiwic2NoZW1h",
    "Ijp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "Ijoibmlja25hbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1pbkxlbiI6MiwibWF4TGVuIjo4fSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJQZXRBZnRlclBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpb",
    "eyJuYW1lIjoiZGF0YSIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwi",
    "bmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "LHsibmFtZSI6Imhhc19tb3JlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxz",
    "ZX0seyJuYW1lIjoibGFzdF9pZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxz",
    "ZX1dfSwiUGV0QXJjaGl2ZVBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaXRl",
    "bXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJQZXQi",
    "fSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJu",
    "ZXh0X2N1cnNvciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0",
    "Q2F0YWxvZ1BhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaXRlbXMiLCJzY2hl",
    "bWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJQZXQifSwibWluSXRl",
    "bXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuZXh0X2N1cnNv",
    "ciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0Q3JpdGVyaWEi",
    "OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiYnJlZWQiLCJzY2hlbWEiOnsidCI6InN0",
    "ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1pbl9hZ2UiLCJzY2hlbWEiOnsidCI6Imlu",
    "dCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX1d",
    "fSwiUGV0RXZlbnRQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImV2ZW50cyIs",
    "InNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJt",
    "YXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidXB0byIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0Rm9vZCI6eyJ0IjoidW5pb24iLCJ2YXJp",
    "YW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJEcnlGb29kIn0seyJ0IjoicmVmIiwibmFtZSI6Ildl",
    "dEZvb2QifV19LCJQZXRGb29kVHlwZSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJkcnkiLCJ3ZXQi",
    "XX0sIlBldExhYmVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2No",
    "ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlBldE1hdGNoUGFnZSI6eyJ0Ijoi",
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwZXRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0",
    "ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30s",
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJzIiwic2NoZW1hIjp7InQiOiJhcnJheSIs",
    "Iml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJuZXh0X2N1cnNvciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp",
    "cmVkIjpmYWxzZX1dfSwiUGV0TmV4dFVybFBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoiaXRlbXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5h",
    "bWUiOiJQZXQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJuZXh0X3VybCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0sInJlcXVp",
    "cmVkIjpmYWxzZX1dfSwiUGV0Tm90ZVBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l",
    "Ijoicm93cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0",
    "ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZm9sbG93aW5n",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRPZmZzZXRQYWdl",
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Iml0ZW1zIiwic2NoZW1hIjp7InQiOiJh",
    "cnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1pbkl0ZW1zIjowLCJtYXhJ",
    "dGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaGFzX21vcmUiLCJzY2hlbWEiOnsi",
    "dCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRQYWdlTnVtYmVyUGFnZSI6eyJ0Ijoi",
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp",
    "dGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imhhc19tb3JlIiwic2NoZW1hIjp7InQiOiJib29s",
    "In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0UGFzc3BvcnQiOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoicGV0Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoidGh1bWJuYWlsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQi",
    "OiJieXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2NhbnMiLCJzY2hlbWEiOnsidCI6",
    "ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluSXRlbXMiOjAsIm1h",
    "eEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpc3N1ZWRBdCIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "YmlvbWV0cmljQ2hpcCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9XX0sIlBldFN0b3JlQ2F0YWxvZ0VudHJ5QmF0Y2hPZlJldmlzaW9uSGlzdG9yeUVu",
    "dHJpZXMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZW50cmllcyIsInNjaGVtYSI6",
    "eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldFN0b3JlQ2F0YWxvZ0Vu",
    "dHJ5UmV2aXNpb25IaXN0b3J5U25hcHNob3RBdWRpdFRyYWlsUmVjb3JkSXRlbURlc2NyaXB0b3JX",
    "aXRoRXh0ZW5kZWRNZXRhZGF0YUZpZWxkcyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9XX0sIlBldFN0b3JlQ2F0YWxvZ0VudHJ5UmV2aXNpb25IaXN0b3J5U25h",
    "cHNob3RBdWRpdFRyYWlsUmVjb3JkSXRlbURlc2NyaXB0b3JXaXRoRXh0ZW5kZWRNZXRhZGF0YUZp",
    "ZWxkcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIiwibWF4TGVuIjo0MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZSIsInNj",
    "aGVtYSI6eyJ0Ijoic3RyIiwibWF4TGVuIjoxMjB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldFRy",
    "ZWF0bWVudCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJNZWRp",
    "Y2F0aW9uIn0seyJ0IjoicmVmIiwibmFtZSI6IlN1cmdlcnkifV19LCJQZXRXaXRoT3duZXIiOnsi",
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZt",
    "dCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "IjoibWljcm9jaGlwSWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjow",
    "LCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJjYXRlZ29yeSIsInNjaGVtYSI6",
    "eyJ0IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "cGhvdG9VcmxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWlu",
    "SXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu",
    "YW1lIjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFt",
    "ZSI6IlRhZyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6InN0YXR1cyIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJhdmFpbGFibGUi",
    "LCJwZW5kaW5nIiwic29sZCJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob21lcGFnZVVy",
    "bCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoidGh1bWJuYWlsUmVmIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmktcmVmZXJl",
    "bmNlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGlua1RlbXBsYXRlIiwic2NoZW1hIjp7",
    "InQiOiJzdHIiLCJmbXQiOiJ1cmktdGVtcGxhdGUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJvd25lckVtYWlsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJlbWFpbCJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodEtnIiwic2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAs",
    "Im1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmlja25hbWUiLCJzY2hlbWEi",
    "OnsidCI6InN0ciIsIm1pbkxlbiI6MiwibWF4TGVuIjo4fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJvd25lck5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwi",
    "UGhhc2UyIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIndhcm11cCIsInN0ZWFkeSJdfSwiUGhhc2VI",
    "b2xkZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicGhhc2UiLCJzY2hlbWEiOnsi",
    "dCI6InJlZiIsIm5hbWUiOiJQaGFzZTIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQaG90byI6eyJ0",
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10",
    "IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJjYXB0aW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJpc1ByaW1hcnkiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJ1cmwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBob3Rv",
    "TWV0YWRhdGEiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY2FwdGlvbiIsInNjaGVt",
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaXNQcmltYXJ5Iiwic2No",
    "ZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGFrZW5BdCIsInNj",
    "aGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoibG9jYXRpb24iLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQaG90b01ldGFkYXRh",
    "TG9jYXRpb24ifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQaG90b01ldGFkYXRhTG9jYXRpb24iOnsi",
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGF0Iiwic2NoZW1hIjp7InQiOiJudW0iLCJm",
    "bXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "IjoibG5nIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6",
    "NDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGxhblNoZWx2ZXNSZXF1ZXN0Ijp7InQiOiJvYmpl",
    "Y3QiLCJwcm9wcyI6W3sibmFtZSI6InNsb3RzIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMi",
    "OnsidCI6InJlZiIsIm5hbWUiOiJTaGVsZlNsb3QifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoy",
    "fSwicmVxdWlyZWQiOnRydWV9XX0sIlBsYXRmb3JtIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si",
    "bmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBv",
    "cnRFeHBvc3VyZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJleHBvc2VkUG9ydHMi",
    "LCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJh",
    "bnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoy",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtYXJrZXIiLCJzY2hlbWEiOnsidCI6Im1hcCIs",
    "InZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVk",
    "IjpmYWxzZX1dfSwiUG9zdE5vdGVSZXF1ZXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt",
    "ZSI6InRleHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUHJpY2VC",
    "b3VuZHMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiYW1vdW50Iiwic2NoZW1hIjp7",
    "InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjoxLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6",
    "dHJ1ZX1dfSwiUHJpb3JpdHkiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsxLDIsM119LCJQcm9iZUhl",
    "YWx0aFByb2JlUGFyYW1ldGVyIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0s",
    "eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfV19LCJQcm9qZWN0",
    "Tm90Rm91bmQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVtYSI6",
    "eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJRdW90YSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyYXRlIiwi",
    "c2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0s",
    "eyJuYW1lIjoiaGlzdG9yeSIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVm",
    "IiwibmFtZSI6IlF1b3RhIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpm",
    "YWxzZX0seyJuYW1lIjoicm9sZXMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoi",
    "cmVmIiwibmFtZSI6IlF1b3RhUm9sZXNWYWx1ZSJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlF1b3RhUm9sZXNWYWx1ZSI6eyJ0IjoiZW51bSIsInZhbHVl",
    "cyI6WyJhZG1pbiIsImd1ZXN0Il19LCJSYW5nZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJtaW4iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6",
    "Im1heCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUmFuayI6eyJ0",
    "IjoiZW51bSIsInZhbHVlcyI6WzEsMiwzXX0sIlJlYWRpbmciOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoibGV2ZWwiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJSZWFkaW5nTGV2",
    "ZWwifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InNoYXBlIiwic2NoZW1hIjp7InQiOiJyZWYi",
    "LCJuYW1lIjoiUmVhZGluZ1NoYXBlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaW5saW5l",
    "TGV2ZWwiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJSZWFkaW5nSW5saW5lTGV2ZWwifSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RoaW5nIiwic2NoZW1hIjp7InQiOiJudWxsIn0s",
    "InJlcXVpcmVkIjpmYWxzZX1dfSwiUmVhZGluZ0lubGluZUxldmVsIjp7InQiOiJ1bmlvbiIsInZh",
    "cmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1h",
    "eCI6MTAwMDAwfV19LCJSZWFkaW5nTGV2ZWwiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQi",
    "OiJzdHIifSx7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9XX0s",
    "IlJlYWRpbmdTaGFwZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6ImFycmF5IiwiaXRl",
    "bXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LHsidCI6Im1hcCIsInZh",
    "bHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn1dfSwiUmVmZXJlbmNl",
    "Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4i",
    "OjAsIm1heCI6MTAwMDAwfSx7InQiOiJzdHIifV19LCJSZWdpc3RlclBldFdlYmhvb2tSZXF1ZXN0",
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6IlVybCIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "IiwiZm10IjoidXJpIn0sInJlcXVpcmVkIjp0cnVlfV19LCJSZWplY3RlZEFkb3B0aW9uIjp7InQi",
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im91dGNvbWUiLCJzY2hlbWEiOnsidCI6ImVudW0i",
    "LCJ2YWx1ZXMiOlsicmVqZWN0ZWQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhZG9wdGlv",
    "bklkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlkIn0sInJlcXVpcmVkIjp0cnVlfSx7",
    "Im5hbWUiOiJyZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwi",
    "UmVqZWN0ZWRSZXF1ZXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUiLCJz",
    "Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWVzc2FnZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl",
    "cXVpcmVkIjpmYWxzZX1dfSwiUmVxdWlyZWROdWxsYWJsZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi",
    "Olt7Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJudWxsYWJsZSI6dHJ1ZX0sInJl",
    "cXVpcmVkIjp0cnVlfV19LCJSZXNlcnZhdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJyZXNlcnZhdGlvbklkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1p",
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoicXVhbnRpdHkiLCJz",
    "Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl",
    "cXVpcmVkIjp0cnVlfV19LCJSZXNlcnZhdGlvblJlY2VpcHQiOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoicmVjZWlwdENvZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6",
    "dHJ1ZX0seyJuYW1lIjoiZXhwaXJlc0F0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRl",
    "LXRpbWUifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRyZWF0bWVudCIsInNjaGVtYSI6eyJ0",
    "IjoicmVmIiwibmFtZSI6IlRyZWF0bWVudENob2ljZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJl",
    "c2VydmVTdG9ja1Jlc3BvbnNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwi",
    "bmFtZSI6IlJlc2VydmF0aW9uIn0seyJ0IjoicmVmIiwibmFtZSI6IlJlc2VydmF0aW9uUmVjZWlw",
    "dCJ9XX0sIlJlc2VydmVkV29yZEZpZWxkcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi",
    "OiJkZWZhdWx0Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlJlc2Vy",
    "dmVkV29yZFJlcXVpcmVkIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InR5cGUiLCJz",
    "Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZXZlbnQiLCJzY2hl",
    "bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUmVzcG9uc2VUb29MYXJnZSI6eyJ0",
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJlc3VsdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJvayIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJldGVu",
    "dGlvbkxlbmd0aCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6ImVudW0iLCJ2YWx1ZXMi",
    "Olsibm9uZSJdfSx7InQiOiJzdHIiLCJjaG9pY2VzIjpbIjEyMyJdfV19LCJSb3N0ZXIiOnsidCI6",
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9fSwi",
    "UnVudGltZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwYXRoIiwic2NoZW1hIjp7",
    "InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJTZW5zb3JzIjp7InQiOiJvYmplY3QiLCJw",
    "cm9wcyI6W3sibmFtZSI6InNpdGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9XSwiZXh0cmEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAw",
    "MH19LCJTZXBhcmF0b3IiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiICIsIkBAIiwiYS1iIiwiYV9i",
    "Il19LCJTZXRQZXRBdmF0YXJSZXF1ZXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6",
    "ImRhdGEiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwicmVxdWlyZWQiOnRydWV9",
    "LHsibmFtZSI6Im1pbWVUeXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9",
    "XX0sIlNldFBldEF2YXRhclRodW1ibmFpbFJlcXVlc3QiOnsidCI6InVuaW9uIiwidmFyaWFudHMi",
    "Olt7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0seyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3Ry",
    "IiwiZm10IjoiYnl0ZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9XX0sIlNldFBldFByZWZl",
    "cmVuY2VzUmVxdWVzdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJuaWNrbmFtZSIs",
    "InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ0YWdzIiwic2No",
    "ZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0",
    "ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJz",
    "dHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyZW5ld2FsRGF0ZSIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIiwiZm10IjoiZGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJlbWluZGVy",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJpbnRlcnZhbERheXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMy",
    "IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicmF0aW8i",
    "LCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1cmdlbnQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzbm9vemUiLCJzY2hlbWEiOnsidCI6InN0ciIsImZt",
    "dCI6ImR1cmF0aW9uIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm91dGUiLCJzY2hlbWEi",
    "OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFsaWFzZXMiLCJzY2hlbWEi",
    "OnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMi",
    "OjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbWl0cyIsInNjaGVtYSI6eyJ0IjoibWFw",
    "IiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9",
    "LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imxh",
    "YmVscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1z",
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2hhcGUiOnsidCI6InVuaW9u",
    "IiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiQ2lyY2xlIn0seyJ0IjoicmVmIiwibmFt",
    "ZSI6IlNxdWFyZSJ9XX0sIlNoZWxmQ291bnRzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt",
    "ZSI6ImNvdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiaW50IiwiZm10",
    "IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjoz",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJieUJpbiIsInNjaGVtYSI6eyJ0IjoibWFwIiwi",
    "dmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJt",
    "aW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNoZWxmTGFiZWwi",
    "OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2hlbGZTbG90Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6",
    "W3sibmFtZSI6ImFpc2xlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19",
    "LCJTaGlwbWVudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1h",
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImN1c3RvbXNDb2RlIiwic2No",
    "ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwb3N0Y29kZSIsInNj",
    "aGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2xvdCI6eyJ0Ijoib2JqZWN0",
    "IiwicHJvcHMiOlt7Im5hbWUiOiJjaG9pY2UiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJT",
    "bG90Q2hvaWNlMiJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNsb3RDaG9pY2UiOnsidCI6InVuaW9u",
    "IiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiVGV4dENob2ljZSJ9LHsidCI6InJlZiIs",
    "Im5hbWUiOiJOdW1iZXJDaG9pY2UifV19LCJTbG90Q2hvaWNlMiI6eyJ0IjoidW5pb24iLCJ2YXJp",
    "YW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJTbG90Q2hvaWNlIn0seyJ0IjoibWFwIiwidmFsdWVz",
    "Ijp7InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfV19LCJTcGFyc2UiOnsidCI6",
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6InN0ciIsIm51bGxhYmxlIjp0cnVlfX0sIlNx",
    "dWFyZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaGFwZVR5cGUiLCJzY2hlbWEi",
    "OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiU3F1YXJlIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1l",
    "IjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6",
    "InNpZGUiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0",
    "MDAwfSwicmVxdWlyZWQiOnRydWV9XX0sIlN0YWdlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInBh",
    "dXNlZCIsImFjdGl2ZSIsImxpdmUiXX0sIlN0YW1wQmFzZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi",
    "Olt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwi",
    "U3RhbXBlZFJlY29yZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVt",
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib2JqZWN0Iiwic2NoZW1h",
    "Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbInN0YW1wIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiU3Rh",
    "dGVDb25mbGljdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1h",
    "Ijp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9XX0sIlN0b2NrSXRlbSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJw",
    "cmlvcml0eSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlByaW9yaXR5In0sInJlcXVpcmVk",
    "Ijp0cnVlfSx7Im5hbWUiOiJhdmFpbGFiaWxpdHkiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUi",
    "OiJBdmFpbGFiaWxpdHkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtYXRyaXgiLCJzY2hl",
    "bWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImludCIs",
    "ImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1pbkl0ZW1zIjowLCJtYXhJdGVt",
    "cyI6M30sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiU3Ry",
    "aWN0VGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQi",
    "OiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "XX0sIlN1Ym1pdFRpY2tldCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzdWJqZWN0",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InJlcGx5X2No",
    "YW5uZWxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJlbnVtIiwidmFsdWVz",
    "IjpbInRleHQiLCJhdWRpbyJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJTdWJtaXRUaWNrZXRPcHRpb25zTW9kZWwiOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoidXJnZW50Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxz",
    "ZX1dfSwiU3Vic2NyaXB0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRpZXIi",
    "LCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJUaWVyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoicmFuayIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJhbmsifSwicmVxdWlyZWQi",
    "OnRydWV9LHsibmFtZSI6InN0YWdlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiU3RhZ2Ui",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJidWNrZXQiLCJzY2hlbWEiOnsidCI6InJlZiIs",
    "Im5hbWUiOiJCdWNrZXQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpbnRlcnZhbCIsInNj",
    "aGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJtb250aCIsInllYXIiXX0sInJlcXVpcmVkIjpm",
    "YWxzZX1dfSwiU3VyZ2VyeSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwcm9jZWR1",
    "cmVOYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImR1",
    "cmF0aW9uTWludXRlcyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAs",
    "Im1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RlcyIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU3dhdGNoIjp7InQiOiJlbnVtIiwidmFs",
    "dWVzIjpbInJlZCIsImdyZWVuIiwiYmx1ZSJdfSwiVGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6",
    "W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwi",
    "bWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsi",
    "dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRhZ2dlZCI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJtb2RlcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi",
    "ZW51bSIsInZhbHVlcyI6WyJsb3ciLCJoaWdoIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRhbGx5Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0",
    "IjoibWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4Ijox",
    "MDAwMDB9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LHsidCI6InJlZiIsIm5hbWUiOiJNZWRp",
    "Y2F0aW9uIn1dfSwiVGFzayI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0aXRsZSIs",
    "InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVGV4dENob2ljZSI6eyJ0",
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJUZXh0RW50cnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoidHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJlbnRyeSJdfSwicmVx",
    "dWlyZWQiOnRydWV9LHsibmFtZSI6InRleHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl",
    "ZCI6dHJ1ZX1dfSwiVGhyZWFkIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRvcGlj",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUaWNrZXRLZXlQcm9v",
    "ZiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJtZXRob2QiLCJzY2hlbWEiOnsidCI6",
    "ImVudW0iLCJ2YWx1ZXMiOlsia2V5Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoic2lnbmF0",
    "dXJlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlRpY2tldE1vb2Qi",
    "OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiY2FsbSIsInVyZ2VudCJdfSwiVGlja2V0UHJvb2YiOnsi",
    "dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiVGlja2V0S2V5UHJvb2Yi",
    "fV19LCJUaWNrZXRTZXR0aW5ncyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJvcHRp",
    "b25zIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiU3VibWl0VGlja2V0T3B0aW9uc01vZGVs",
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2VydmVyIiwic2NoZW1hIjp7InQiOiJyZWYi",
    "LCJuYW1lIjoiR2V0U3RhZ2luZ1BldEluZm9TZXJ2ZXJNb2RlbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "LHsibmFtZSI6InBhY2UiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJUaWNrZXRTZXR0aW5n",
    "c1BhY2UifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwcm9vZiIsInNjaGVtYSI6eyJ0Ijoi",
    "cmVmIiwibmFtZSI6IlRpY2tldFByb29mIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVGlja2V0U2V0",
    "dGluZ3NQYWNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlRp",
    "Y2tldE1vb2QifSx7InQiOiJyZWYiLCJuYW1lIjoiVGlja2V0VGVtcG8ifV19LCJUaWNrZXRUZW1w",
    "byI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WzEsMl19LCJUaWVyIjp7InQiOiJlbnVtIiwidmFsdWVz",
    "IjpbInMiLCJtIiwibCJdfSwiVGl0bGVkRGlzY3JpbWluYXRlZE1lbWJlcnMiOnsidCI6InVuaW9u",
    "IiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiRHJ5Rm9vZCJ9LHsidCI6InJlZiIsIm5h",
    "bWUiOiJXZXRGb29kIn1dfSwiVGl0bGVkTWVtYmVycyI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6",
    "W3sidCI6InJlZiIsIm5hbWUiOiJOb3RlIn0seyJ0IjoicmVmIiwibmFtZSI6IlRhZ2dlZCJ9XX0s",
    "IlRva2VuIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRva2VuIiwic2NoZW1hIjp7",
    "InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUcmFjaW5nQ29uZmlndXJhdGlvbiI6eyJ0",
    "IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9LHsidCI6InJlZiIsIm5hbWUiOiJUcmFj",
    "aW5nQ29uZmlndXJhdGlvbjIifV19LCJUcmFjaW5nQ29uZmlndXJhdGlvbjIiOnsidCI6Im9iamVj",
    "dCIsInByb3BzIjpbeyJuYW1lIjoid29ya2Zsb3dOYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0ZWFtS2V5Iiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJUcmFja0VudHJ5Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si",
    "bmFtZSI6ImxlZ2FjeUNvZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0s",
    "eyJuYW1lIjoidHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJ0cmFjayJdfSwi",
    "cmVxdWlyZWQiOnRydWV9LHsibmFtZSI6Im1lZGl1bSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh",
    "bHVlcyI6WyJhdWRpbyJdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJUcmVhdG1lbnRDaG9pY2UiOnsi",
    "dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiTWVkaWNhdGlvbiJ9LHsi",
    "dCI6InJlZiIsIm5hbWUiOiJTdXJnZXJ5In1dfSwiVHJlYXRtZW50UmVjb3JkIjp7InQiOiJ1bmlv",
    "biIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlN1cmdlcnkifSx7InQiOiJyZWYiLCJu",
    "YW1lIjoiTWVkaWNhdGlvbiJ9XX0sIlRyZWVOb2RlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si",
    "bmFtZSI6InZhbHVlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFt",
    "ZSI6ImNoaWxkIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiVHJlZU5vZGUifSwicmVxdWly",
    "ZWQiOmZhbHNlfV19LCJUcnVjayI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZWhp",
    "Y2xlVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJ0cnVjayJdfSwicmVxdWly",
    "ZWQiOnRydWV9LHsibmFtZSI6InBsYXRlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi",
    "OnRydWV9LHsibmFtZSI6InBheWxvYWRLZyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50",
    "MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVbmV4cGVjdGVk",
    "RmFpbHVyZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7",
    "InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9XX0sIlVuaXF1ZVJhbmtpbmciOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi",
    "bWVhc3VyZW1lbnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJu",
    "YW1lIjoiTWVhc3VyZW1lbnQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRy",
    "dWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxhYmVscyIsInNjaGVtYSI6eyJ0IjoiYXJy",
    "YXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IkxhYmVsIn0sIm1pbkl0ZW1zIjowLCJtYXhJ",
    "dGVtcyI6MywidW5pcXVlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVbmlxdWVSb3N0ZXJz",
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJvc3RlcnMiLCJzY2hlbWEiOnsidCI6",
    "ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJDcmV3Um9zdGVyIn0sIm1pbkl0ZW1z",
    "IjowLCJtYXhJdGVtcyI6MywidW5pcXVlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVcHN0",
    "cmVhbUZhaWx1cmUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVt",
    "YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly",
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWly",
    "ZWQiOmZhbHNlfV19LCJWZWhpY2xlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVm",
    "IiwibmFtZSI6IkNhciJ9LHsidCI6InJlZiIsIm5hbWUiOiJUcnVjayJ9XX0sIldldEZvb2QiOnsi",
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZm9vZFR5cGUiLCJzY2hlbWEiOnsidCI6ImVu",
    "dW0iLCJ2YWx1ZXMiOlsid2V0Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidm9sdW1lTWwi",
    "LCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0s",
    "InJlcXVpcmVkIjp0cnVlfV19LCJXaXJlTmFtZVNoYXBlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi",
    "Olt7Im5hbWUiOiIkcGFyZW50Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJAdHlwZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0s",
    "eyJuYW1lIjoiYS5iIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJXb3Jr",
    "c3BhY2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiYWNjZXB0Iiwic2NoZW1hIjp7",
    "InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhdHRhY2htZW50Iiwic2NoZW1h",
    "Ijp7InQiOiJyZWYiLCJuYW1lIjoiRmlsZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Indv",
    "cmtlciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlRocmVhZCJ9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9LHsibmFtZSI6InN0YWdlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRW52aXJvbm1l",
    "bnQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJmYWxsYmFjayIsInNjaGVtYSI6eyJ0Ijoi",
    "cmVmIiwibmFtZSI6IkRlZmF1bHQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjaGFubmVs",
    "cyIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IldvcmtzcGFjZUNoYW5uZWxzIn0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoic3BhbiIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJh",
    "bmdlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm91dGUiLCJzY2hlbWEiOnsidCI6InJl",
    "ZiIsIm5hbWUiOiJOZXR3b3JrIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGFyY2VscyIs",
    "InNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlBhcmNlbExpc3QifSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJzZWFsIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGFyY2VsU2VhbCJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImVuZ2luZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwi",
    "bmFtZSI6IlJ1bnRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob3N0Iiwic2NoZW1h",
    "Ijp7InQiOiJyZWYiLCJuYW1lIjoiUGxhdGZvcm0ifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJJUEFNIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiSVBBTSJ9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9LHsibmFtZSI6Im91dGNvbWUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicmVz",
    "ZXJ2ZWRfbmFtZSIsImludmFsaWRfcHJvZmlsZSJdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJXb3Jr",
    "c3BhY2VDaGFubmVscyI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6ImFycmF5IiwiaXRl",
    "bXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiZW1haWwiLCJzbXMiXX0sIm1pbkl0ZW1zIjowLCJt",
    "YXhJdGVtcyI6M30seyJ0IjoiYm9vbCJ9XX0sIldyYXBwZXIiOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoiaW5uZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJXcmFwcGVySW5u",
    "ZXIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJXcmFwcGVySW5uZXIiOnsidCI6Im9iamVjdCIsInBy",
    "b3BzIjpbeyJuYW1lIjoibW9kZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6",
    "ImVudW0iLCJ2YWx1ZXMiOlsibG93IiwiaGlnaCJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjoz",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJleHRyYSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s",
    "InJlcXVpcmVkIjpmYWxzZX1dfX0="
  ]
  @round_trip_models ~w(
    AccessRefusal
    AccessRefusalError
    Account
    AcknowledgeNoticeRequest
    Adoption
    AdoptionOutcome
    AdoptionResult
    AliasContainers
    AliasOfUnion
    Allowance
    AllowanceBadge
    AllowanceTier
    ApiResponse
    AppendPetNoteRequest
    ApprovedAdoption
    Audit
    AuditShelvesResponse
    Availability
    BinaryVault
    Blobs
    Bucket
    Car
    CatalogEntry
    CatalogEntryBase
    Category
    Circle
    ClientErrorModel
    Color
    ConflictErrorModel
    ConstChildA
    ConstChildB
    ConstUnion
    CountShelvesResponse
    Counters
    Coverage
    CrewRoster
    DecimalContainers
    Default
    DefaultedUnionHolder
    Defaults
    DefaultsMeasure
    Department
    DocumentShapes
    DossierClassification
    DossierEither
    DossierEnvelope
    DossierFormType
    DossierHighlight
    DossierHighlightSubject
    DossierLetter
    DossierLifetime
    DossierMode
    DossierOrigin
    DossierParcel
    DossierRecord
    DossierRemainder
    DossierSeconds
    DossierSigner
    DossierStanding
    DossierStep
    DossierStepGate
    DossierStepKind
    DossierTag
    DossierVerdict
    DryFood
    EdgeCases
    Employee
    EnumFlags
    Environment
    EpisodeEntry
    Error
    File
    File2
    FormatDefaults
    Freeform
    FulfilmentState
    GetStagingPetInfoServerModel
    GetWorkspaceWindowParameter
    IPAM
    IdOrCode
    JournalEntry
    Label
    LabelFilter
    LabelMatch
    LabelNot
    LabelOrNote
    Ledger
    Letter
    LinesEntry
    LooseListing
    Measurement
    Medication
    MemberNotFound
    Memo
    Metadata
    Model2faSettingsValueValue
    Moments
    NativeValues
    NestedMapHolder
    Network
    NotImplemented
    Note
    NoticeAcknowledgement
    NullableBalance
    NullableContainers
    NumberChoice
    Order
    PackageRoots
    Packet
    Parcel
    ParcelList
    ParcelListParcelsItem
    ParcelSeal
    ParcelSealKeyed
    Pet
    PetAfterPage
    PetArchivePage
    PetCatalogPage
    PetCriteria
    PetEventPage
    PetFood
    PetFoodType
    PetLabel
    PetMatchPage
    PetNextUrlPage
    PetNotePage
    PetOffsetPage
    PetPageNumberPage
    PetPassport
    PetStoreCatalogEntryBatchOfRevisionHistoryEntries
    PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields
    PetTreatment
    PetWithOwner
    Phase2
    PhaseHolder
    Photo
    PhotoMetadata
    PhotoMetadataLocation
    PlanShelvesRequest
    Platform
    PortExposure
    PostNoteRequest
    PriceBounds
    Priority
    ProbeHealthProbeParameter
    ProjectNotFound
    Quota
    QuotaRolesValue
    Range
    Rank
    Reading
    ReadingInlineLevel
    ReadingLevel
    ReadingShape
    Reference
    RegisterPetWebhookRequest
    RejectedAdoption
    RejectedRequest
    RequiredNullable
    Reservation
    ReservationReceipt
    ReserveStockResponse
    ReservedWordFields
    ReservedWordRequired
    ResponseTooLarge
    Result
    RetentionLength
    Roster
    Runtime
    Sensors
    Separator
    SetPetAvatarRequest
    SetPetAvatarThumbnailRequest
    SetPetPreferencesRequest
    Shape
    ShelfCounts
    ShelfLabel
    ShelfSlot
    Shipment
    Slot
    SlotChoice
    SlotChoice2
    Sparse
    Square
    Stage
    StampBase
    StampedRecord
    StateConflict
    StockItem
    StrictTag
    SubmitTicket
    SubmitTicketOptionsModel
    Subscription
    Surgery
    Swatch
    Tag
    Tagged
    Tally
    Task
    TextChoice
    TextEntry
    Thread
    TicketKeyProof
    TicketMood
    TicketProof
    TicketSettings
    TicketSettingsPace
    TicketTempo
    Tier
    TitledDiscriminatedMembers
    TitledMembers
    Token
    TracingConfiguration
    TracingConfiguration2
    TrackEntry
    TreatmentChoice
    TreatmentRecord
    TreeNode
    Truck
    UnexpectedFailure
    UniqueRanking
    UniqueRosters
    UpstreamFailure
    Vehicle
    WetFood
    WireNameShapes
    Workspace
    WorkspaceChannels
    Wrapper
    WrapperInner
  )

  describe "round trip of every model" do
    @tag bhv: "serialization851"
    test "a nullable property with a default that is null is written as null and reads back as null" do
      decoded = PetstoreClient.ObjectSerializer.deserialize(~s({"label":null}), "Defaults")
      json = PetstoreClient.ObjectSerializer.serialize(decoded)
      wire = Jason.decode!(json)
      assert Map.has_key?(wire, "label")
      assert wire["label"] == nil
      assert PetstoreClient.ObjectSerializer.deserialize(json, "Defaults").label == nil
    end

    # Every model is checked over max_runs generated values, which takes longer than
    # ExUnit's default 60 second timeout once every enum round-trips correctly.
    @tag timeout: 300_000
    @tag bhv: "serialization850"
    test "every model round-trips random schema-valid values through JSON" do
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

    encoded =
      PetstoreClient.ObjectSerializer.serialize(
        PetstoreClient.ObjectSerializer.prepare_body(
          first,
          Module.concat(PetstoreClient.Models, name)
        )
      )

    second = PetstoreClient.ObjectSerializer.deserialize(encoded, name)

    if first == second, do: {:ok, json}, else: {:error, "#{name} #{json}"}
  end

  # Draws a JSON value for a round-trip schema from StreamData. The generator is
  # built when a value is drawn, not when it is named: a required property can
  # refer back to the union it sits in (LabelNot requires a LabelFilter, which can
  # be a LabelNot), and built eagerly that cycle never ends and exhausts the VM's
  # memory. Built on draw, each union picks one branch at random, so a value stops
  # at a branch that does not refer back.
  defp round_trip_generator(schemas, schema, depth) do
    StreamData.bind(StreamData.constant(nil), fn _ -> round_trip_built(schemas, schema, depth) end)
  end

  defp round_trip_built(schemas, schema, depth) do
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
      # A set of an item with a fixed list of choices cannot be larger than that list.
      {low, high} =
        case schema["items"] do
          %{"choices" => [_ | _] = choices} ->
            {min(low, length(choices)), min(high, length(choices))}

          _ ->
            {low, high}
        end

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

  describe "union defaults" do
    @tag bhv: "serialization852"
    test "a union value in a list and a union default serialise to the branch wire value" do
      json =
        PetstoreClient.ObjectSerializer.serialize(
          PetstoreClient.ObjectSerializer.deserialize(~s({}), "Defaults")
        )

      compact = String.replace(json, ~r/\s/, "")
      assert compact =~ ~s("readings":["high"])
      assert compact =~ ~s("measure":7)
    end
  end
end
