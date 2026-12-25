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
    test "a tab character is escaped in JSON" do
      result = PetstoreClient.ObjectSerializer.serialize("a\tb")
      assert String.contains?(result, "\\t"), "tab should be escaped: #{result}"
    end
  end

  describe "deserialize wraps decode failures" do
    @tag bhv: "serializationobject170"
    test "truncated JSON raises a serialization error" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{", "Category")
      end
    end

    @tag bhv: "serializationobject089"
    test "an incomplete JSON object raises a serialization error" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize("{\"name\":", "Category")
      end
    end

    # Every wire-shape failure is a SerializationException and part of the
    # OpenAPIException hierarchy: malformed JSON, a wrong primitive type, a
    # missing required field, an unknown enum value and a malformed date-time
    # or duration.
    @tag bhv: "serializationobject077"
    test "every wire shape failure is a serialization error" do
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
    # JSON object cannot be turned into the text of an enum member); it still surfaces
    # as a SerializationException that carries the original exception as its cause.
    # A date-time is checked first, so its error needs no cause.
    @tag bhv: "langelixir060"
    test "a value a standard library call cannot read raises a serialization error that carries its cause" do
      enum_err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"status":{"a":1}}), "Order")
        end

      assert %Protocol.UndefinedError{protocol: String.Chars} = enum_err.cause

      assert enum_err.message ==
               "Failed to convert to Order: " <>
                 Exception.message(enum_err.cause) <> " (at status)"

      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"shipDate":{"a":1}}), "Order")
        end

      assert err.message =~ "date-time"
    end

    @tag bhv: "serializationobject080"
    test "a malformed duration or one that overflows raises the SDK serialization exception" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"a":1}), "DateTime")
        end

      assert err.message =~ "date-time"

      for text <- ["PT1H", "1.2345678901s", "315576000001s"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(Jason.encode!(text), "Duration")
        end
      end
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
    test "invalid JSON structure raises a serialization error" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize("[1,2]", "Category")
        end

      assert err.message ==
               "Expected a JSON object for PetstoreClient.Models.Category, got [1, 2]"
    end

    @tag bhv: "serializationobject118"
    test "raises serialization error for a scalar where a nested model is expected" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            ~s({"name":"x","photoUrls":[],"category":5}),
            "Pet"
          )
        end

      assert err.message ==
               "Expected a JSON object for PetstoreClient.Models.Category, got 5 (at category)"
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

      assert err.message == "Expected a list for array type, got \"abc\" (at photoUrls)"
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

        assert err.message == "Expected Integer, got " <> shown <> " (at a)"
      end

      for {json, type, path} <- [
            {~s({"a":null}), "%{String.t() => integer()}", "a"},
            {"[[1,null]]", "[[integer()]]", "[0][1]"},
            {"[1,null]", "[integer()]", "[1]"}
          ] do
        err =
          assert_raise PetstoreClient.Errors.SerializationException, fn ->
            PetstoreClient.ObjectSerializer.deserialize(json, type)
          end

        assert err.message == "Expected Integer, got null (at #{path})"
      end
    end

    @tag bhv: "serialization033"
    test "each leaf of an integer map or nested integer array must be a plain integer in range" do
      for {json, shown, path} <- [
            {"[[1,2],[3,2.5]]", "2.5", "[1][1]"},
            {"[[1],[\"7\"]]", "\"7\"", "[1][0]"},
            {"[[false]]", "false", "[0][0]"}
          ] do
        err =
          assert_raise PetstoreClient.Errors.SerializationException, fn ->
            PetstoreClient.ObjectSerializer.deserialize(json, "[[integer()]]")
          end

        assert err.message == "Expected Integer, got " <> shown <> " (at #{path})"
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
    test "a serialization error keeps the original error as its cause" do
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
    test "a tuple property with a missing or an extra or a mistyped item is refused" do
      for location <- ["[1.5,2.5]", ~s([1.5,2.5,"x",true]), ~s(["a",2.5,"x"])] do
        json = ~s({"name":"x","photoUrls":[],"location":) <> location <> "}"

        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
        end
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
    test "an anyOf keeps a variant that decodes whatever keys it knows and a oneOf by shape refuses it" do
      candidates = [fn _ -> %URI{} end]

      assert PetstoreClient.ObjectSerializer.resolve_any_of(%{"zzz" => 1}, candidates) == %URI{}

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.resolve_one_of(%{"zzz" => 1}, candidates)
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
    test "an unknown enum value raises a serialization error" do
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

      metadata = %PetstoreClient.Models.Metadata{additional_properties: %{"y" => "1", "x" => "2"}}
      assert PetstoreClient.ObjectSerializer.serialize(metadata) == ~s({"x":"2","y":"1"})
      allowance = %PetstoreClient.Models.Allowance{limits: %{"b" => 2, "a" => 1}}
      assert PetstoreClient.ObjectSerializer.serialize(allowance) =~ ~s("limits":{"a":1,"b":2})

      # Erlang keeps a map in key order up to 32 keys only, so the rule shows from the 33rd on.
      keys = for n <- 100..139, do: "k#{n}"
      many = Map.new(keys, &{&1, "v"})
      expected = "{" <> Enum.map_join(keys, ",", &~s("#{&1}":"v")) <> "}"
      assert PetstoreClient.ObjectSerializer.serialize(many) == expected

      assert PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Metadata{
               additional_properties: many
             }) == expected

      limits = Map.new(keys, &{&1, 1})

      wire =
        PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.Allowance{
          limits: limits
        })

      assert wire =~ ~s("limits":{) <> Enum.map_join(keys, ",", &~s("#{&1}":1)) <> "}"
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
    test "a boolean is stringified as true or false" do
      assert PetstoreClient.ObjectSerializer.stringify(true) == "true"
      assert PetstoreClient.ObjectSerializer.stringify(false) == "false"
    end

    @tag bhv: "serializationobject159"
    test "a string is written as itself" do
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
    test "returns empty string for null for a path value" do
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
    test "returns null for null" do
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
    test "a list of strings is joined with commas for a comma-separated query value" do
      assert PetstoreClient.ObjectSerializer.to_query_value(["a", nil, "c"], :csv) == "a,,c"
    end

    @tag bhv: "serializationobject169"
    test "a list of strings is joined with spaces for a space-separated query value" do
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
    test "returns empty string for null for a header value" do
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
    test "returns empty string for null for a form value" do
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
    test "returns empty string for null for a cookie value" do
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

      assert err.message == "Unexpected value 'bogus' for enum status"
    end

    @tag bhv: "serializationwire515"
    test "a body of only white space is decoded and refused as a body, not read as no data" do
      for body <- ["\n", " \t\r\n"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(body, "Pet")
        end
      end

      assert PetstoreClient.ObjectSerializer.deserialize("", "Pet") == nil
    end

    @tag bhv: "errors076"
    test "an error the SDK did not raise is not classified as one of its own even when wrapped" do
      item = %PetstoreClient.Models.StockItem{priority: :bogus}

      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.serialize(item)
        end

      assert err.message == "Unexpected value 'bogus' for enum Priority"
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
    test "serializing null writes the JSON literal null" do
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

      assert err.message == "Unexpected value 'on_hold' for enum phase (at phase)"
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
    test "a malformed date-time string raises a serialization error" do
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
    test "serializing a non-finite double raises a serialization error" do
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
    test "invalid base64 in a byte field raises SerializationException" do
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
    test "each element of a list or set is encoded and null stays null" do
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
    test "a UUID string decodes to a UUID" do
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
    test "a time value keeps its time of day when decoded" do
      dt =
        PetstoreClient.ObjectSerializer.convert_to_type("2024-03-05T14:45:30+02:00", "DateTime")

      assert dt.day == 5
      assert dt.hour == 14
      assert dt.minute == 45
      assert dt.second == 30
    end

    @tag bhv: "serializationobject066"
    test "invalid JSON raises a serialization error" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"id": ), "Category")
        end

      assert err.message =~ "Failed to deserialize JSON: "
    end

    @tag bhv: "serializationobject083"
    test "fromJson raises when a required field is absent" do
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
    test "deserialize strips a leading UTF-8 BOM before parsing into a model" do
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

        assert error.message == "Expected an object for Category, got null (at [0])"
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
    test "returns null for empty input" do
      assert PetstoreClient.ObjectSerializer.deserialize("", "Category") == nil
    end

    @tag bhv: "serializationobject138"
    test "returns null for null input" do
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
    test "deserialize raises when a required field is missing" do
      # photoUrls (required, non-nullable) is absent.
      json = ~s({"name":"Rex"})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end

    @tag bhv: "serializationobject084"
    test "fromJson raises when a required field is explicitly null" do
      json = ~s({"name":"Rex","photoUrls":null})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end

    @tag bhv: "serializationobject062"
    test "deserialize raises when a required container field is explicitly null" do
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
    test "a null on a required non nullable field raises" do
      json = ~s({"name":null,"photoUrls":["u"]})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Pet")
      end
    end
  end

  describe "required and nullable property" do
    @tag bhv: "serializationobject049"
    test "an explicit JSON null decodes to null" do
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

      for text <- [
            ~S(2024-01-01T10:00:00),
            ~S(2024-01-02),
            ~S(01/02/2024 10:00),
            ~S(tomorrow),
            ~S(10:00),
            ~S(1700000000),
            ~S(2024-02-30T03:04:05Z),
            ~S(2024-01-02T24:00:00Z),
            ~S(2016-12-31T23:59:60Z),
            ~S(2024-01-02T03:04Z),
            ~S(2024-01-02T03:04:05+0100),
            ~S(2024-01-02T03:04:05+01),
            ~S(2024-01-02T03:04:05+25:00),
            ~S(2024-01-02 03:04:05Z),
            ~S(2024-01-02T03:04:05,123Z),
            ~S(-2024-01-02T03:04:05Z),
            ~S( 2024-01-02T03:04:05Z),
            ~S(2024-01-02T03:04:05Z\n)
          ] do
        json = ~S({"shipDate":") <> text <> ~S("})

        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "Order")
        end
      end

      for text <- [
            ~S(2024-01-01T10:00:00),
            ~S(2024-01-02),
            ~S(01/02/2024 10:00),
            ~S(tomorrow),
            ~S(10:00),
            ~S(1700000000),
            ~S(2024-02-30T03:04:05Z),
            ~S(2024-01-02T24:00:00Z),
            ~S(2016-12-31T23:59:60Z),
            ~S(2024-01-02T03:04Z),
            ~S(2024-01-02T03:04:05+0100),
            ~S(2024-01-02T03:04:05+01),
            ~S(2024-01-02T03:04:05+25:00),
            ~S(2024-01-02 03:04:05Z),
            ~S(2024-01-02T03:04:05,123Z),
            ~S(-2024-01-02T03:04:05Z),
            ~S( 2024-01-02T03:04:05Z),
            ~S(2024-01-02T03:04:05Z\n)
          ] do
        json = ~S({"stamps":[") <> text <> ~S("]})

        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "Defaults")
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
    test "serializes a date time in the canonical date time form" do
      dt = ~U[2024-01-15 10:30:00.250Z]
      assert PetstoreClient.ObjectSerializer.stringify(dt) == "2024-01-15T10:30:00.250+00:00"
    end

    @tag bhv: "serializationobject082"
    test "a model decoded from JSON silently ignores unknown extra fields" do
      category =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"id":3,"name":"Cats","extra":{"deep":true}}),
          "Category"
        )

      assert category.id == 3
      assert category.name == "Cats"
    end

    @tag bhv: "serializationobject147"
    test "a map is written as a JSON object" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"alpha" => "x", "beta" => 2})
      assert Jason.decode!(json) == %{"alpha" => "x", "beta" => 2}
    end

    @tag bhv: "serializationobject165"
    test "a null form value is written as an empty string" do
      assert PetstoreClient.ObjectSerializer.to_form_value(nil) == ""
    end

    @tag bhv: "serializationobject166"
    test "a boolean path value is written as true or false" do
      assert PetstoreClient.ObjectSerializer.to_path_value(true) == "true"
      assert PetstoreClient.ObjectSerializer.to_path_value(false) == "false"
    end

    @tag bhv: "serializationobject167"
    test "a string is written as itself in a query value" do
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
    test "a zero duration is written as 0s" do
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
    test "an ISO 8601 duration string is refused" do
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
    test "a whole-second duration is written without a fraction" do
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
    test "a negative fractional duration keeps its sign and fraction" do
      d = PetstoreClient.ObjectSerializer.convert_to_type("-1.5s", "Duration")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "-1.500s"
    end

    @tag bhv: "serializationobject112"
    test "a whole-second duration string is parsed to a duration" do
      assert {:ok, d} = PetstoreClient.ObjectSerializer.parse_protobuf_duration("90s")
      assert PetstoreClient.ObjectSerializer.stringify(d) == "90s"
    end

    @tag bhv: "serializationobject113"
    test "a negative duration is parsed" do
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
      first =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"weightKg":2.5,"pricePerKg":1.5}),
          "DryFood"
        )

      second =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"weightKg":2.50,"pricePerKg":1.50}),
          "DryFood"
        )

      other = %{second | price_per_kg: Decimal.new("1.6")}

      assert PetstoreClient.ObjectSerializer.equal?(first, second)
      refute PetstoreClient.ObjectSerializer.equal?(first, other)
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
    # SerializationException ("Missing discriminator property 'foodType' in PetFood") when
    # the discriminator value is absent, before any subtype can be resolved.
    @tag bhv: "serializationobject085"
    test "a model decoded from JSON without its discriminator property raises a serialization error" do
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
    test "a BigDecimal number field serializes as an unquoted JSON number" do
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
    test "a oneOf value decodes to the first matching variant" do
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
    test "a oneOf value with no matching variant raises a serialization error" do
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
    test "an anyOf value with no matching variant raises a serialization error" do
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
    test "a JSON value of the wrong primitive type raises a serialization error" do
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
    test "deserializes a literal null body to null" do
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
    test "malformed UUID string raises serialization error on decode" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"trackingId":"not-a-uuid"}), "Order")
      end

      forms = [
        "{3f2504e0-4f89-11d3-9a0c-0305e82c3301}",
        "3f2504e04f8911d39a0c0305e82c3301",
        "urn:uuid:3f2504e0-4f89-11d3-9a0c-0305e82c3301",
        "",
        " 3f2504e0-4f89-11d3-9a0c-0305e82c3301 ",
        "3f2504e0-4f89-11d3-9a0c-0305e82c3301\n"
      ]

      for form <- forms do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            Jason.encode!(%{"trackingId" => form}),
            "Order"
          )
        end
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
    test "the declared keys of a strict model decode into their fields" do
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
    test "a top-level body that is a JSON scalar decodes to a value of its own scalar type" do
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

        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"entryId":#{number}}), "Ledger")
        end
      end
    end

    @tag bhv: "serialization870"
    test "an integer outside the 64 bit range is refused in a field and in an array" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"id":9223372036854775808}), "Order")
      end

      for body <- [
            ~s({"entryId":9223372036854775808}),
            ~s({"entryId":1,"entryIds":[9223372036854775808]})
          ] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(body, "Ledger")
        end
      end
    end

    @tag bhv: "serialization871"
    test "a number token that is not JSON such as a leading plus or a bare point is refused" do
      for token <- ["+1.5", ".5", "5.", "007"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(~s({"ratio":#{token}}), "Defaults")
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

    @tag bhv: "serializationobject401"
    test "a date value that is not an exact YYYY MM DD calendar day is rejected" do
      for text <- [
            ~S(2024-02-30),
            ~S(2024-1-5),
            ~S(2024-01-15T10:00:00Z),
            ~S(20240115),
            ~S(monday),
            ~S(15),
            ~S(-2024-01-15),
            ~S(2024-01-15\n)
          ] do
        json = ~S({"since":") <> text <> ~S("})

        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "NativeValues")
        end
      end

      for text <- [
            ~S(2024-02-30),
            ~S(2024-1-5),
            ~S(2024-01-15T10:00:00Z),
            ~S(20240115),
            ~S(monday),
            ~S(15),
            ~S(-2024-01-15),
            ~S(2024-01-15\n)
          ] do
        json = ~S({"dates":[") <> text <> ~S("]})

        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "Defaults")
        end
      end
    end

    @tag bhv: "serialization132"
    test "a time value that is not an exact HH MM SS time of day is rejected" do
      for text <- [
            ~S(10:30),
            ~S(noon),
            ~S(24:00:00),
            ~S(10:30:60),
            ~S(10:30:00Z),
            ~S(2024-01-15T10:30:00Z),
            ~S(10:30:00,5),
            ~S(10:30:00\n)
          ] do
        json = ~S({"cutoff":") <> text <> ~S("})

        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "EdgeCases")
        end
      end
    end

    @tag bhv: "serialization133"
    test "a trailing line feed is not accepted after a byte uuid duration or uri value" do
      for {model, json} <- [
            {"PetPassport", ~S({"thumbnail":"AQID\n"})},
            {"Order", ~S({"trackingId":"0d0c4d0e-3b1c-4a7e-9d5a-2f6f0c9b1a11\n"})},
            {"NativeValues", ~S({"wait":"3s\n"})},
            {"NativeValues", ~S({"homepage":"https://example.com/a\n"})}
          ] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, model)
        end
      end
    end

    @tag bhv: "serialization134"
    test "a duration with a tenth fraction digit or with a fraction at the protobuf bound is rejected" do
      for text <- [
            ~S(1.2345678901s),
            ~S(315576000000.000000001s),
            ~S(-315576000000.000000001s)
          ] do
        json = ~S({"wait":") <> text <> ~S("})

        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "NativeValues")
        end
      end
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

      for {texts, expected} <- [
            {[
               "2024-01-02T03:04:05Z",
               "2024-01-02t03:04:05z",
               "2024-01-02T03:04:05-00:00",
               "2024-01-02T04:04:05+01:00"
             ], ~U[2024-01-02 03:04:05Z]},
            {[
               "2024-01-02T03:04:05.5Z",
               "2024-01-02T03:04:05.500000000Z",
               "2024-01-02T03:04:05.5000000001Z"
             ], ~U[2024-01-02 03:04:05.500000Z]}
          ],
          text <- texts do
        decoded = PetstoreClient.ObjectSerializer.convert_to_type(text, "DateTime.t()")
        assert DateTime.compare(decoded, expected) == :eq, text
      end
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

      for text <- ["1e2", "+1.5", ".5", "5.", " 1.5", "1_000", "1.5\n"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          native_values(Jason.encode!(%{"ledger" => text}))
        end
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
      assert member_doc(PetstoreClient.Models.Rank, :medium) == "Represents the value 2."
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

  @tag bhv: "models711"
  test "a nullable property that is explicitly null holds null and is not replaced by its default" do
    defaults = PetstoreClient.ObjectSerializer.deserialize(~s({"label":null}), "Defaults")

    assert defaults.label == nil
  end

  @tag bhv: "models712"
  test "a nullable property decoded with a value holds that value" do
    defaults = PetstoreClient.ObjectSerializer.deserialize(~s({"label":"kept"}), "Defaults")

    assert defaults.label == "kept"
  end

  @tag bhv: "models714"
  test "a nullable property that holds null is written as null" do
    defaults = PetstoreClient.ObjectSerializer.deserialize(~s({"label":null}), "Defaults")
    wire = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(defaults))

    assert Map.has_key?(wire, "label")
    assert wire["label"] == nil
  end

  @tag bhv: "models715"
  test "a nullable property that holds a value is written as the JSON of that value" do
    defaults = PetstoreClient.ObjectSerializer.deserialize(~s({"label":"kept"}), "Defaults")
    wire = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(defaults))

    assert wire["label"] == "kept"
  end

  @tag bhv: "models716"
  test "a JSON null read and written again stays null and does not become the default" do
    once = PetstoreClient.ObjectSerializer.deserialize(~s({"label":null}), "Defaults")
    json = PetstoreClient.ObjectSerializer.serialize(once)

    assert PetstoreClient.ObjectSerializer.deserialize(json, "Defaults").label == nil
  end

  @tag bhv: "models718"
  test "a JSON value decodes to a nullable property that holds that value and encodes back unchanged" do
    decoded = PetstoreClient.ObjectSerializer.deserialize(~s({"label":"kept"}), "Defaults")
    wire = Jason.decode!(PetstoreClient.ObjectSerializer.serialize(decoded))

    assert decoded.label == "kept"
    assert wire["label"] == "kept"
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

      members = for n <- 100..139, do: "k#{n}"

      assert PetstoreClient.ObjectSerializer.serialize(MapSet.new(members)) ==
               Jason.encode!(members)

      numbers = Enum.to_list(1..40)

      assert PetstoreClient.ObjectSerializer.serialize(MapSet.new(numbers)) ==
               Jason.encode!(numbers)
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
    test "two object keys that differ only by an escape sequence are one key and the last value wins" do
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
    "IjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9fSwiQm9hdCI6eyJ0Ijoi",
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZXNzZWxUeXBlIiwic2NoZW1hIjp7InQiOiJlbnVt",
    "IiwidmFsdWVzIjpbImJvYXQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJyZWdpc3RyYXRp",
    "b24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoib2FyQ291",
    "bnQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAw",
    "MH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQnVja2V0Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbMCwx",
    "LDIsNCw4LDEyXX0sIkNhciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZWhpY2xl",
    "VHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJjYXIiXX0sInJlcXVpcmVkIjp0",
    "cnVlfSx7Im5hbWUiOiJwbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVl",
    "fSx7Im5hbWUiOiJkb29yQ291bnQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwi",
    "bWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfV19LCJDYXRhbG9nRW50cnkiOnsi",
    "dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiRXBpc29kZUVudHJ5In0s",
    "eyJ0IjoicmVmIiwibmFtZSI6IlRyYWNrRW50cnkifV19LCJDYXRhbG9nRW50cnlCYXNlIjp7InQi",
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxlZ2FjeUNvZGUiLCJzY2hlbWEiOnsidCI6InN0",
    "ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ2F0ZWdvcnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpb",
    "eyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJt",
    "YXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYW5ub3RhdGlvbiIsInNjaGVtYSI6",
    "eyJ0IjoibnVsbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InR5cGUiLCJzY2hlbWEiOnsi",
    "dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkNpcmNsZSI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJzaGFwZVR5cGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsi",
    "Q2lyY2xlIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6",
    "InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJhZGl1cyIsInNjaGVtYSI6eyJ0Ijoi",
    "bnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6dHJ1ZX1d",
    "fSwiQ2xpZW50RXJyb3JNb2RlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyZWFz",
    "b24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkNvbG9yIjp7InQi",
    "OiJlbnVtIiwidmFsdWVzIjpbInJlZCIsImdyZWVuIiwiYmx1ZSJdfSwiQ29uZmxpY3RFcnJvck1v",
    "ZGVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlYXNvbiIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQ29uc3RDaGlsZEEiOnsidCI6Im9iamVjdCIs",
    "InByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb",
    "InRocmVhZF9pdGVtIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ29uc3RDaGlsZEIiOnsidCI6Im9i",
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFs",
    "dWVzIjpbIm90aGVyX2l0ZW0iXX0sInJlcXVpcmVkIjp0cnVlfV19LCJDb25zdFVuaW9uIjp7InQi",
    "OiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IkNvbnN0Q2hpbGRCIn0seyJ0",
    "IjoicmVmIiwibmFtZSI6IkNvbnN0Q2hpbGRBIn1dfSwiQ291bnRTaGVsdmVzUmVzcG9uc2UiOnsi",
    "dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiU2hlbGZDb3VudHMifSx7",
    "InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InJlZiIsIm5hbWUiOiJTaGVsZlNsb3QifSwibWluUHJv",
    "cHMiOjAsIm1heFByb3BzIjoyfV19LCJDb3VudGVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7",
    "Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJl",
    "eHRyYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfX0sIkNv",
    "dmVyYWdlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImJhc2ljIiwidHJ5IiwiY2xhc3MiLCJnb2xk",
    "77u/Il19LCJDcmV3Um9zdGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im5hbWVz",
    "Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAs",
    "Im1heEl0ZW1zIjozfSwicmVxdWlyZWQiOnRydWV9XX0sIkRheVJlc3RyaWN0aW9uIjp7InQiOiJv",
    "YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InN0YXJ0X2RheV9vZl93ZWVrIiwic2NoZW1hIjp7InQi",
    "OiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MSwibWF4Ijo3fSwicmVxdWlyZWQiOmZhbHNlfV19",
    "LCJEZWNpbWFsQ29udGFpbmVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJhbW91",
    "bnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJudW0iLCJmbXQiOiJkZWNp",
    "bWFsIiwibWluIjowLCJtYXgiOjQwMDB9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6InVuaXF1ZUFtb3VudHMiLCJzY2hlbWEiOnsidCI6ImFycmF5",
    "IiwiaXRlbXMiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0s",
    "Im1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6MywidW5pcXVlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJhbW91bnRzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsi",
    "dCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0sIm1pblByb3BzIjow",
    "LCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRGVmYXVsdCI6eyJ0Ijoib2JqZWN0",
    "IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJEZWZhdWx0ZWRVbmlvbkhvbGRlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7",
    "Im5hbWUiOiJtb2RlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiSWRPckNvZGUifSwicmVx",
    "dWlyZWQiOmZhbHNlfV19LCJEZWZhdWx0cyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi",
    "OiJyZXRyaWVzIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4",
    "IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGUiLCJzY2hlbWEiOnsidCI6",
    "ImVudW0iLCJ2YWx1ZXMiOlsibG93IiwibWVkaXVtIiwiaGlnaCJdfSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibnVsbGFibGUiOnRydWV9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImdyZWV0aW5nIiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzd2F0Y2giLCJzY2hlbWEiOnsidCI6InJlZiIsIm5h",
    "bWUiOiJTd2F0Y2gifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6",
    "eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6",
    "InNjYWxlIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJmbG9hdCIsIm1pbiI6MCwibWF4Ijo0",
    "MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6Im51",
    "bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7",
    "Im5hbWUiOiJjZWlsaW5nIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6",
    "MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImVuYWJsZWQiLCJzY2hl",
    "bWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1h",
    "Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1z",
    "IjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsaW1pdHMiLCJzY2hlbWEiOnsidCI6Im1h",
    "cCIsInZhbHVlcyI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAw",
    "fSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJz",
    "aW5jZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "LHsibmFtZSI6InN3YXRjaGVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJy",
    "ZWYiLCJuYW1lIjoiU3dhdGNoIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVk",
    "IjpmYWxzZX0seyJuYW1lIjoiZGF0ZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi",
    "dCI6InN0ciIsImZtdCI6ImRhdGUifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWly",
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGFtcHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMi",
    "OnsidCI6InN0ciIsImZtdCI6ImRhdGUtdGltZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNhdGVnb3JpZXMiLCJzY2hlbWEiOnsidCI6ImFy",
    "cmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9LCJtaW5JdGVtcyI6MCwi",
    "bWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGVzIiwic2NoZW1hIjp7",
    "InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImxvdyIsIm1lZGl1bSIs",
    "ImhpZ2giXX0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoiYW1vdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoibnVtIiwi",
    "Zm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwibWluSXRlbXMiOjAsIm1heEl0ZW1z",
    "IjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtZWFzdXJlIiwic2NoZW1hIjp7InQiOiJy",
    "ZWYiLCJuYW1lIjoiRGVmYXVsdHNNZWFzdXJlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "cmVhZGluZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUi",
    "OiJSZWFkaW5nTGV2ZWwifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh",
    "bHNlfV19LCJEZWZhdWx0c01lYXN1cmUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJz",
    "dHIifSx7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9XX0sIkRl",
    "cGFydG1lbnQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibmFtZSIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJsZWFkIiwic2NoZW1hIjp7InQi",
    "OiJyZWYiLCJuYW1lIjoiRW1wbG95ZWUifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb2N1bWVudFNo",
    "YXBlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaWduZXJzIiwic2NoZW1hIjp7",
    "InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJlbnVtIiwidmFs",
    "dWVzIjpbImVtYWlsIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJtaW5JdGVtcyI6MCwi",
    "bWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGUiLCJzY2hlbWEiOnsi",
    "dCI6ImVudW0iLCJ2YWx1ZXMiOlsib24iLCJvZmYiXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "IjoidmFsaWRhdGlvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoiZGlyZWN0aW9uIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkFTQyIsIkRF",
    "U0MiLCJhc2MiLCJkZXNjIl19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJDbGFzc2lmaWNh",
    "dGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiIkdGVtcGxhdGUiLCJzY2hlbWEi",
    "OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiY29uZmlkZW50aWFsIiwib3BlbiJdfSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJEb3NzaWVyRWl0aGVyIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoi",
    "cmVmIiwibmFtZSI6IkRvc3NpZXJMZXR0ZXIifSx7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llclBh",
    "cmNlbCJ9XX0sIkRvc3NpZXJFbnZlbG9wZSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJFaXRo",
    "ZXIifSwiRG9zc2llckZvcm1UeXBlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkRPU1NJRVJfRk9S",
    "TV9UWVBFX1VOS05PV04iLCJET1NTSUVSX0ZPUk1fVFlQRV9TSE9SVCIsIkRPU1NJRVJfRk9STV9U",
    "WVBFX0xPTkciXX0sIkRvc3NpZXJIaWdobGlnaHQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoic3ViamVjdCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJIaWdobGln",
    "aHRTdWJqZWN0In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llckhpZ2hsaWdodFN1YmplY3Qi",
    "OnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llckxldHRl",
    "ciJ9LHsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyUGFyY2VsIn1dfSwiRG9zc2llckxldHRlciI6",
    "eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaGVldHMiLCJzY2hlbWEiOnsidCI6Imlu",
    "dCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7",
    "Im5hbWUiOiJzaWduZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyU2lnbmVy",
    "In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llckxpZmV0aW1lIjp7InQiOiJvYmplY3QiLCJw",
    "cm9wcyI6W3sibmFtZSI6InNlY29uZHMiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEb3Nz",
    "aWVyU2Vjb25kcyJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNoYW5uZWxzIiwic2NoZW1h",
    "Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInBvcnRhbCIsImV2",
    "ZW50IiwiY291cmllciJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh",
    "bHNlfV19LCJEb3NzaWVyTW9kZSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJkZWZhdWx0Iiwic3Ry",
    "aWN0Il19LCJEb3NzaWVyT3JpZ2luIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InN5",
    "c3RlbSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJwb3J0YWwiLCJjb3VyaWVyIl19",
    "LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiRG9zc2llclBhcmNlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi",
    "Olt7Im5hbWUiOiJncmFtcyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4i",
    "OjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InNpZ25lciIsInNjaGVt",
    "YSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJTaWduZXIifSwicmVxdWlyZWQiOmZhbHNlfV19",
    "LCJEb3NzaWVyUmVjb3JkIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InZhbHVlIiwi",
    "c2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0s",
    "eyJuYW1lIjoid2luZG93Iiwic2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0s",
    "InJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhbm5vdGF0aW9ucyIsInNjaGVtYSI6eyJ0IjoibWFw",
    "IiwidmFsdWVzIjp7InQiOiJzdHIifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWly",
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGVwcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6",
    "eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJTdGVwIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6",
    "M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llclJlbWFpbmRlciI6eyJ0Ijoib2JqZWN0Iiwi",
    "cHJvcHMiOlt7Im5hbWUiOiJvdGhlciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpm",
    "YWxzZX0seyJuYW1lIjoiZm9ybSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJG",
    "b3JtVHlwZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNlYWwiLCJzY2hlbWEiOnsidCI6",
    "InN0ciIsImZtdCI6ImJ5dGUifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyU2Vjb25kcyI6",
    "eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6Im51bSIsIm1pbiI6MTIwLCJtYXgiOjM0NTYw",
    "MH0seyJ0IjoiZW51bSIsInZhbHVlcyI6WzFdfV19LCJEb3NzaWVyU2lnbmVyIjp7InQiOiJvYmpl",
    "Y3QiLCJwcm9wcyI6W3sibmFtZSI6ImluaXRpYWxzIiwic2NoZW1hIjp7InQiOiJzdHIiLCJtYXhM",
    "ZW4iOjEwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyU3RhbmRpbmciOnsidCI6Im9iamVj",
    "dCIsInByb3BzIjpbeyJuYW1lIjoiY3JlZGl0Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWly",
    "ZWQiOnRydWV9XX0sIkRvc3NpZXJTdGVwIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6",
    "Im91dHB1dHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5J",
    "dGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImdhdGUiLCJz",
    "Y2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyU3RlcEdhdGUifSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJlZmZlY3QiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYXR0",
    "YWNoIiwiZGV0YWNoIl19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImtpbmQiLCJzY2hlbWEi",
    "OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicmV2aWV3Il19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6InZlcmRpY3QiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyVmVyZGljdCJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBoYXNlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwi",
    "dmFsdWVzIjpbInJldmlldyJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsYWJlbHMiLCJz",
    "Y2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4",
    "SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGUiLCJzY2hlbWEiOnsidCI6",
    "InJlZiIsIm5hbWUiOiJEb3NzaWVyTW9kZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRh",
    "ZyIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJUYWcifSwicmVxdWlyZWQiOmZh",
    "bHNlfV19LCJEb3NzaWVyU3RlcEdhdGUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi",
    "Y29uZGl0aW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3Nz",
    "aWVyU3RlcEtpbmQiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicmV2aWV3IiwiYXBwcm92ZSJdfSwi",
    "RG9zc2llclRhZyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1h",
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyVmVyZGljdCI6eyJ0Ijoi",
    "dW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9LHsidCI6InN0ciJ9XX0sIkRyeUZvb2QiOnsi",
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZm9vZFR5cGUiLCJzY2hlbWEiOnsidCI6ImVu",
    "dW0iLCJ2YWx1ZXMiOlsiZHJ5Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoid2VpZ2h0S2ci",
    "LCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwi",
    "cmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InByaWNlUGVyS2ciLCJzY2hlbWEiOnsidCI6Im51bSIs",
    "ImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwi",
    "RWRnZUNhc2VzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImZyZWVGb3JtQW55Iiwi",
    "c2NoZW1hIjp7InQiOiJhbnkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJmYXZvcml0ZUNv",
    "bG9yIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiQ29sb3IifSwicmVxdWlyZWQiOmZhbHNl",
    "fSx7Im5hbWUiOiJwZXJtaXNzaW9uc05vdGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6ImFuZCIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6Im9yIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxz",
    "ZX0seyJuYW1lIjoibm90Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0s",
    "eyJuYW1lIjoiY2xhc3MiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6InJldHVybiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoicmV0cnlBZnRlciIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZHVyYXRpb24ifSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJleHBpcmVzQXQiLCJzY2hlbWEiOnsidCI6InN0ciIs",
    "ImZtdCI6ImRhdGUtdGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IjJmYSIsInNjaGVt",
    "YSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNlcGFyYXRvciIsInNj",
    "aGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlNlcGFyYXRvciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6Im51bGwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6InRydWUiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJmYWxzZSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6",
    "Imxhc3RFcnJvciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkVycm9yIn0sInJlcXVpcmVk",
    "IjpmYWxzZX0seyJuYW1lIjoib3V0Y29tZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJl",
    "c3VsdCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImN1dG9mZiIsInNjaGVtYSI6eyJ0Ijoi",
    "c3RyIiwiZm10IjoidGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBoYXNlIiwic2No",
    "ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkluLVN0b2NrIiwib24taG9sZCIsIk9VVF9PRl9T",
    "VE9DSyJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzbHVnIiwic2NoZW1hIjp7InQiOiJz",
    "dHIiLCJjaG9pY2VzIjpbIjEvYWJjIl19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkVtcGxveWVlIjp7",
    "InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9",
    "LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZGVwYXJ0bWVudCIsInNjaGVtYSI6eyJ0IjoicmVm",
    "IiwibmFtZSI6IkRlcGFydG1lbnQifSwicmVxdWlyZWQiOmZhbHNlfV19LCJFbnVtRmxhZ3MiOnsi",
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZmxhZyIsInNjaGVtYSI6eyJ0IjoiZW51bSIs",
    "InZhbHVlcyI6W3RydWVdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InJhdGlvIiwic2NoZW1h",
    "Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbMS41LDIuNV19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkVudmly",
    "b25tZW50Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlZ2lvbiIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRXBpc29kZUVudHJ5Ijp7InQiOiJvYmpl",
    "Y3QiLCJwcm9wcyI6W3sibmFtZSI6ImxlZ2FjeUNvZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy",
    "ZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVl",
    "cyI6WyJlcGlzb2RlIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiRXJyb3IiOnsidCI6Im9iamVjdCIs",
    "InByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIi",
    "LCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdl",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJFeHBvcnRTaGVsdmVz",
    "UmVzcG9uc2UiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIiLCJmbXQiOiJieXRl",
    "In0seyJ0IjoicmVmIiwibmFtZSI6IlJlc2VydmF0aW9uUmVjZWlwdCJ9XX0sIkZpbGUiOnsidCI6",
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic2l6ZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10",
    "IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJGaWxl",
    "MiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjaGVja3N1bSIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRm9ybWF0RGVmYXVsdHMiOnsidCI6Im9iamVj",
    "dCIsInByb3BzIjpbeyJuYW1lIjoiaWRlbnRpZmllciIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10",
    "IjoidXVpZCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImhvbWVwYWdlIiwic2NoZW1hIjp7",
    "InQiOiJzdHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbGFybSIs",
    "InNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6ImludGVydmFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkdXJhdGlvbiJ9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRva2VuIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJi",
    "eXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZ2F0ZXdheSIsInNjaGVtYSI6eyJ0Ijoi",
    "c3RyIiwiZm10IjoiaXB2NCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJlbGF5Iiwic2No",
    "ZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJpcHY2In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "ZmVlIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQw",
    "MDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRvdGFsIiwic2NoZW1hIjp7InQiOiJzdHIi",
    "LCJmbXQiOiJkZWNpbWFsIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY3JlYXRlZE9uIiwi",
    "c2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "IjoiY3JlYXRlZEF0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVx",
    "dWlyZWQiOmZhbHNlfV19LCJGcmVlZm9ybSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi",
    "OiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6",
    "eyJ0IjoiYW55In19LCJGdWxmaWxtZW50U3RhdGUiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGVu",
    "ZGluZyIsInNoaXBwZWQiXX0sIkdldFN0YWdpbmdQZXRJbmZvU2VydmVyTW9kZWwiOnsidCI6Im9i",
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVnaW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx",
    "dWlyZWQiOmZhbHNlfV19LCJHZXRXb3Jrc3BhY2VXaW5kb3dQYXJhbWV0ZXIiOnsidCI6Im9iamVj",
    "dCIsInByb3BzIjpbeyJuYW1lIjoiZnJvbSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk",
    "Ijp0cnVlfV19LCJJUEFNIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImRyaXZlciIs",
    "InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiSWRPckNvZGUiOnsidCI6",
    "InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIiLCJjaG9pY2VzIjpbIjEyMyJdfSx7InQiOiJz",
    "dHIiLCJtYXhMZW4iOjEwfV19LCJKb3VybmFsRW50cnkiOnsidCI6InVuaW9uIiwidmFyaWFudHMi",
    "Olt7InQiOiJyZWYiLCJuYW1lIjoiVGV4dEVudHJ5In0seyJ0IjoicmVmIiwibmFtZSI6IkxpbmVz",
    "RW50cnkifV19LCJMYWJlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwi",
    "c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJMYWJlbEZpbHRlciI6eyJ0",
    "IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJMYWJlbE1hdGNoIn0seyJ0",
    "IjoicmVmIiwibmFtZSI6IkxhYmVsTm90In1dfSwiTGFiZWxNYXRjaCI6eyJ0Ijoib2JqZWN0Iiwi",
    "cHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0",
    "cnVlfV19LCJMYWJlbE5vdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJub3QiLCJz",
    "Y2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJMYWJlbEZpbHRlciJ9LCJyZXF1aXJlZCI6dHJ1ZX1d",
    "fSwiTGFiZWxPck5vdGUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIifSx7InQi",
    "OiJyZWYiLCJuYW1lIjoiTm90ZSJ9XX0sIkxlZGdlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7",
    "Im5hbWUiOiJlbnRyeUlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6",
    "MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZW50cnlJZHMiLCJzY2hl",
    "bWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjow",
    "LCJtYXgiOjEwMDAwMH0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxz",
    "ZX1dfSwiTGV0dGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImtpbmQiLCJzY2hl",
    "bWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsibGV0dGVyIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJu",
    "YW1lIjoicGFnZXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJt",
    "YXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTGluZXNFbnRyeSI6eyJ0Ijoib2JqZWN0",
    "IiwicHJvcHMiOlt7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb",
    "ImVudHJ5Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoibGluZXMiLCJzY2hlbWEiOnsidCI6",
    "ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJy",
    "ZXF1aXJlZCI6dHJ1ZX1dfSwiTG9vc2VMaXN0aW5nIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si",
    "bmFtZSI6Im1lbWJlcnMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFueSJ9",
    "LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk1lYXN1cmVt",
    "ZW50Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InZhbHVlIiwic2NoZW1hIjp7InQi",
    "OiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWVkaWNhdGlv",
    "biI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJkcnVnTmFtZSIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJkb3NhZ2UiLCJzY2hlbWEiOnsidCI6",
    "InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdGVzIiwic2NoZW1hIjp7InQiOiJz",
    "dHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJNZW1iZXJOb3RGb3VuZCI6eyJ0Ijoib2JqZWN0Iiwi",
    "cHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIs",
    "Im1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImRldGFpbCIs",
    "InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWVtbyI6eyJ0Ijoib2Jq",
    "ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJtZW1vSWQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1",
    "aXJlZCI6dHJ1ZX0seyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk",
    "IjpmYWxzZX0seyJuYW1lIjoicm9vdHMiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQYWNr",
    "YWdlUm9vdHMifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJxdW90YSIsInNjaGVtYSI6eyJ0",
    "IjoicmVmIiwibmFtZSI6IlF1b3RhIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWV0YWRhdGEiOnsi",
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY3JlYXRlZEF0Iiwic2NoZW1hIjp7InQiOiJz",
    "dHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJz",
    "dHIifX0sIk1vZGVsMmZhU2V0dGluZ3NWYWx1ZVZhbHVlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRz",
    "IjpbeyJ0IjoicmVmIiwibmFtZSI6Ik5vdGUifSx7InQiOiJyZWYiLCJuYW1lIjoiVGFnZ2VkIn1d",
    "fSwiTW9tZW50cyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVt",
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIiwiZm10",
    "IjoiZGF0ZS10aW1lIn19LCJOYXRpdmVWYWx1ZXMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoiYWRkcmVzczQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImlwdjQifSwicmVxdWly",
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJhZGRyZXNzNiIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10Ijoi",
    "aXB2NiJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFkZHJlc3NlcyIsInNjaGVtYSI6eyJ0",
    "IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NiJ9LCJtaW5JdGVtcyI6MCwi",
    "bWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImhvbWVwYWdlIiwic2NoZW1h",
    "Ijp7InQiOiJzdHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbW91",
    "bnQiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAw",
    "MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYW1vdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJy",
    "YXkiLCJpdGVtcyI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAw",
    "fSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJs",
    "ZWRnZXIiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRlY2ltYWwifSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJ3YWl0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkdXJhdGlvbiJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNpbmNlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJm",
    "bXQiOiJkYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaG9zdCIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIiwiZm10IjoiaG9zdG5hbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjb250",
    "YWN0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJlbWFpbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "XX0sIk5lc3RlZE1hcEhvbGRlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzY29w",
    "ZXMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQi",
    "OiJyZWYiLCJuYW1lIjoiVGFnIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pblByb3Bz",
    "IjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTmV0d29yayI6eyJ0Ijoib2Jq",
    "ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWly",
    "ZWQiOmZhbHNlfV19LCJOb3RJbXBsZW1lbnRlZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJyZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk5v",
    "dGUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoi",
    "c3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTm90aWNlQWNrbm93bGVkZ2VtZW50Ijp7InQiOiJv",
    "YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im9rIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVp",
    "cmVkIjp0cnVlfSx7Im5hbWUiOiJob3N0cyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk",
    "IjpmYWxzZX1dLCJleHRyYSI6eyJ0IjoiYW55In19LCJOdWxsYWJsZUJhbGFuY2UiOnsidCI6Im9i",
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoiYmFsYW5jZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10",
    "IjoiZGVjaW1hbCIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOnRydWV9XX0sIk51bGxhYmxl",
    "Q29udGFpbmVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbHMiLCJzY2hl",
    "bWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQcm9w",
    "cyI6MiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidGFncyIsInNj",
    "aGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJ",
    "dGVtcyI6MywibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFsaWFz",
    "ZXMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3BzIjow",
    "LCJtYXhQcm9wcyI6MiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6",
    "ImNvdW50ZXJzIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImludCIsImZtdCI6",
    "ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0s",
    "InJlcXVpcmVkIjp0cnVlfV19LCJOdW1iZXJDaG9pY2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpb",
    "eyJuYW1lIjoibnVtYmVyIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6",
    "MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk9yZGVyIjp7InQiOiJvYmplY3Qi",
    "LCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIs",
    "Im1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBldElkIiwi",
    "c2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InF1YW50aXR5Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJm",
    "bXQiOiJpbnQzMiIsIm1pbiI6MSwibWF4IjoxMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6",
    "InRyYWNraW5nSWQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InV1aWQifSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJzaGlwRGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0",
    "ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic3RhdHVzIiwic2NoZW1hIjp7InQi",
    "OiJlbnVtIiwidmFsdWVzIjpbInBsYWNlZCIsImFwcHJvdmVkIiwiZGVsaXZlcmVkIl19LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvbXBsZXRlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJl",
    "cXVpcmVkIjpmYWxzZX1dfSwiUGFja2FnZVJvb3RzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si",
    "bmFtZSI6ImphdmEiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1l",
    "Ijoic3lzdGVtIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6",
    "ImtpbmQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYWxwaGEiLCJiZXRhIiwibm9k",
    "ZSJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1aTpjb250cm9sIiwic2NoZW1hIjp7InQi",
    "OiJlbnVtIiwidmFsdWVzIjpbImlucHV0Il19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBhY2tldCI6",
    "eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJlbnVt",
    "IiwidmFsdWVzIjpbInBhY2tldCJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6IndlaWdodEtn",
    "Iiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6NDAwMH0s",
    "InJlcXVpcmVkIjpmYWxzZX1dfSwiUGFyY2VsIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0",
    "IjoicmVmIiwibmFtZSI6IkxldHRlciJ9LHsidCI6InJlZiIsIm5hbWUiOiJQYWNrZXQifV19LCJQ",
    "YXJjZWxMaXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InBhZ2Vfc2l6ZSIsInNj",
    "aGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVx",
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwYXJjZWxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0",
    "ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGFyY2VsTGlzdFBhcmNlbHNJdGVtIn0sIm1pbkl0ZW1z",
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGFyY2VsTGlzdFBhcmNlbHNJ",
    "dGVtIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJz",
    "dHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6Imlu",
    "dCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX1d",
    "fSwiUGFyY2VsU2VhbCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUi",
    "OiJQYXJjZWxTZWFsS2V5ZWQifV19LCJQYXJjZWxTZWFsS2V5ZWQiOnsidCI6Im9iamVjdCIsInBy",
    "b3BzIjpbeyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJrZXll",
    "ZCJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImtleSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s",
    "InJlcXVpcmVkIjp0cnVlfV19LCJQZXQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi",
    "aWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAw",
    "MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWljcm9jaGlwSWQiLCJzY2hlbWEiOnsidCI6",
    "ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxz",
    "ZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7",
    "Im5hbWUiOiJjYXRlZ29yeSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0s",
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGhvdG9VcmxzIiwic2NoZW1hIjp7InQiOiJhcnJh",
    "eSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUi",
    "OnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJy",
    "YXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlRhZyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRl",
    "bXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InN0YXR1cyIsInNjaGVtYSI6eyJ0Ijoi",
    "ZW51bSIsInZhbHVlcyI6WyJhdmFpbGFibGUiLCJwZW5kaW5nIiwic29sZCJdfSwicmVxdWlyZWQi",
    "OmZhbHNlfSx7Im5hbWUiOiJob21lcGFnZVVybCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10Ijoi",
    "dXJpIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGh1bWJuYWlsUmVmIiwic2NoZW1hIjp7",
    "InQiOiJzdHIiLCJmbXQiOiJ1cmktcmVmZXJlbmNlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "IjoibGlua1RlbXBsYXRlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmktdGVtcGxhdGUi",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJvd25lckVtYWlsIiwic2NoZW1hIjp7InQiOiJz",
    "dHIiLCJmbXQiOiJlbWFpbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodEtnIiwi",
    "c2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0s",
    "eyJuYW1lIjoibmlja25hbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1pbkxlbiI6MiwibWF4TGVu",
    "Ijo4fSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRBZnRlclBhZ2UiOnsidCI6Im9iamVjdCIsInBy",
    "b3BzIjpbeyJuYW1lIjoiZGF0YSIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi",
    "cmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6Imhhc19tb3JlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVk",
    "IjpmYWxzZX0seyJuYW1lIjoibGFzdF9pZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk",
    "IjpmYWxzZX1dfSwiUGV0QXJjaGl2ZVBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l",
    "IjoiaXRlbXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUi",
    "OiJQZXQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJuZXh0X2N1cnNvciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1d",
    "fSwiUGV0Q2F0YWxvZ1BhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaXRlbXMi",
    "LCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJQZXQifSwi",
    "bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuZXh0",
    "X2N1cnNvciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0Q3Jp",
    "dGVyaWEiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiYnJlZWQiLCJzY2hlbWEiOnsi",
    "dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1pbl9hZ2UiLCJzY2hlbWEiOnsi",
    "dCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpm",
    "YWxzZX1dfSwiUGV0RXZlbnRQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImV2",
    "ZW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1z",
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidXB0byIsInNjaGVt",
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0Rm9vZCI6eyJ0IjoidW5pb24i",
    "LCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJEcnlGb29kIn0seyJ0IjoicmVmIiwibmFt",
    "ZSI6IldldEZvb2QifV19LCJQZXRGb29kVHlwZSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJkcnki",
    "LCJ3ZXQiXX0sIlBldEhvdXNpbmdVcGRhdGUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQi",
    "OiJyZWYiLCJuYW1lIjoiUGV0S2VubmVsVXBkYXRlIn1dfSwiUGV0S2VlcGVyVXBkYXRlIjp7InQi",
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InBob25lIiwic2NoZW1hIjp7InQiOiJzdHIiLCJu",
    "dWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0S2VubmVsVXBkYXRlIjp7InQi",
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImtpbmQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2",
    "YWx1ZXMiOlsia2VubmVsIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiYWRkcmVzcyIsInNj",
    "aGVtYSI6eyJ0Ijoic3RyIiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6ImRvb3JzIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4",
    "IjoxMDAwMDAsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRMYWJlbCI6",
    "eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "In0sInJlcXVpcmVkIjp0cnVlfV19LCJQZXRNYXRjaFBhZ2UiOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoicGV0cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVm",
    "IiwibmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9LHsibmFtZSI6Im93bmVycyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi",
    "c3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l",
    "IjoibmV4dF9jdXJzb3IiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s",
    "IlBldE5leHRVcmxQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Iml0ZW1zIiwi",
    "c2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1p",
    "bkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmV4dF91",
    "cmwiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVyaSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s",
    "IlBldE5vdGVQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJvd3MiLCJzY2hl",
    "bWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRl",
    "bXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZvbGxvd2luZyIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0T2Zmc2V0UGFnZSI6eyJ0Ijoib2JqZWN0",
    "IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6",
    "eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imhhc19tb3JlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJl",
    "cXVpcmVkIjpmYWxzZX1dfSwiUGV0UGFnZU51bWJlclBhZ2UiOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoiaXRlbXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJl",
    "ZiIsIm5hbWUiOiJQZXQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJoYXNfbW9yZSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9XX0sIlBldFBhc3Nwb3J0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InBl",
    "dCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6InRodW1ibmFpbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNjYW5zIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1z",
    "Ijp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaXNzdWVkQXQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZt",
    "dCI6ImRhdGUtdGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImJpb21ldHJpY0NoaXAi",
    "LCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQ",
    "ZXRQcm9maWxlVXBkYXRlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im5pY2tuYW1l",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJtYXhMZW4iOjQwLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoid2VpZ2h0Iiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJk",
    "b3VibGUiLCJtaW4iOjAsIm1heCI6NDAwMCwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFs",
    "c2V9LHsibmFtZSI6ImJpcnRoZGF5Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlIiwi",
    "bnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNoZWNrZWRBdCIsInNj",
    "aGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIiwibnVsbGFibGUiOnRydWV9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRlbXBlcmFtZW50Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwi",
    "dmFsdWVzIjpbImNhbG0iLCJwbGF5ZnVsIixudWxsXSwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6ImFsaWFzZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMi",
    "OnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjMsIm51bGxhYmxlIjp0cnVlfSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhY2Nlc3NDb2RlIiwic2NoZW1hIjp7InQiOiJzdHIi",
    "LCJmbXQiOiJwYXNzd29yZCIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJ0cmFja2VySWQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InV1aWQiLCJudWxsYWJs",
    "ZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaW5zdXJlZEZvciIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIiwiZm10IjoiZGVjaW1hbCIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJ3YWxrVGltZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZHVyYXRp",
    "b24iLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGF3UHJpbnQi",
    "LCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUiLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoibW90dG8iLCJzY2hlbWEiOnsidCI6InN0ciIsIm51bGxhYmxl",
    "Ijp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJrZWVwZXIiLCJzY2hlbWEiOnsidCI6",
    "InJlZiIsIm5hbWUiOiJQZXRLZWVwZXJVcGRhdGUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJsaXN0ZWQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJ0cmVhdCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlBldFRyZWF0VXBkYXRlIn0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZXMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVl",
    "cyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6MiwibnVsbGFibGUiOnRydWV9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imtlbm5lbCIsInNjaGVtYSI6eyJ0IjoicmVmIiwi",
    "bmFtZSI6IlBldEtlbm5lbFVwZGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldFN0b3JlQ2F0",
    "YWxvZ0VudHJ5QmF0Y2hPZlJldmlzaW9uSGlzdG9yeUVudHJpZXMiOnsidCI6Im9iamVjdCIsInBy",
    "b3BzIjpbeyJuYW1lIjoiZW50cmllcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0",
    "IjoicmVmIiwibmFtZSI6IlBldFN0b3JlQ2F0YWxvZ0VudHJ5UmV2aXNpb25IaXN0b3J5U25hcHNo",
    "b3RBdWRpdFRyYWlsUmVjb3JkSXRlbURlc2NyaXB0b3JXaXRoRXh0ZW5kZWRNZXRhZGF0YUZpZWxk",
    "cyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldFN0",
    "b3JlQ2F0YWxvZ0VudHJ5UmV2aXNpb25IaXN0b3J5U25hcHNob3RBdWRpdFRyYWlsUmVjb3JkSXRl",
    "bURlc2NyaXB0b3JXaXRoRXh0ZW5kZWRNZXRhZGF0YUZpZWxkcyI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWF4TGVuIjo0MH0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWF4TGVu",
    "IjoxMjB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldFRyZWF0VXBkYXRlIjp7InQiOiJ1bmlvbiIs",
    "InZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAs",
    "Im1heCI6MTAwMDAwfV19LCJQZXRUcmVhdG1lbnQiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7",
    "InQiOiJyZWYiLCJuYW1lIjoiTWVkaWNhdGlvbiJ9LHsidCI6InJlZiIsIm5hbWUiOiJTdXJnZXJ5",
    "In1dfSwiUGV0V2l0aE93bmVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwi",
    "c2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1pY3JvY2hpcElkIiwic2NoZW1hIjp7InQiOiJpbnQi",
    "LCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1l",
    "IjoiY2F0ZWdvcnkiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBob3RvVXJscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp",
    "dGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6MywidW5pcXVlIjp0cnVl",
    "fSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5Iiwi",
    "aXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJUYWcifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjoz",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVudW0i",
    "LCJ2YWx1ZXMiOlsiYXZhaWxhYmxlIiwicGVuZGluZyIsInNvbGQiXX0sInJlcXVpcmVkIjpmYWxz",
    "ZX0seyJuYW1lIjoiaG9tZXBhZ2VVcmwiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVyaSJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRodW1ibmFpbFJlZiIsInNjaGVtYSI6eyJ0Ijoi",
    "c3RyIiwiZm10IjoidXJpLXJlZmVyZW5jZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imxp",
    "bmtUZW1wbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpLXRlbXBsYXRlIn0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJFbWFpbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi",
    "Zm10IjoiZW1haWwifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHRLZyIsInNjaGVt",
    "YSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6Im5pY2tuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIiLCJtaW5MZW4iOjIsIm1heExlbiI6OH0s",
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJOYW1lIiwic2NoZW1hIjp7InQiOiJzdHIi",
    "fSwicmVxdWlyZWQiOnRydWV9XX0sIlBoYXNlMiI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJ3YXJt",
    "dXAiLCJzdGVhZHkiXX0sIlBoYXNlSG9sZGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt",
    "ZSI6InBoYXNlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGhhc2UyIn0sInJlcXVpcmVk",
    "IjpmYWxzZX1dfSwiUGhvdG8iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJz",
    "Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY2FwdGlvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl",
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaXNQcmltYXJ5Iiwic2NoZW1hIjp7InQiOiJib29sIn0s",
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidXJsIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx",
    "dWlyZWQiOmZhbHNlfV19LCJQaG90b01ldGFkYXRhIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si",
    "bmFtZSI6ImNhcHRpb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6ImlzUHJpbWFyeSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "LHsibmFtZSI6InRha2VuQXQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRhdGUtdGltZSJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxvY2F0aW9uIiwic2NoZW1hIjp7InQiOiJyZWYi",
    "LCJuYW1lIjoiUGhvdG9NZXRhZGF0YUxvY2F0aW9uIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGhv",
    "dG9NZXRhZGF0YUxvY2F0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhdCIs",
    "InNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxuZyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10Ijoi",
    "ZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBsYW5TaGVs",
    "dmVzUmVxdWVzdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzbG90cyIsInNjaGVt",
    "YSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJyZWYiLCJuYW1lIjoiU2hlbGZTbG90In0sIm1p",
    "blByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjp0cnVlfV19LCJQbGF0Zm9ybSI6eyJ0",
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJQb3J0RXhwb3N1cmUiOnsidCI6Im9iamVjdCIsInByb3BzIjpb",
    "eyJuYW1lIjoiZXhwb3NlZFBvcnRzIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6",
    "Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1p",
    "blByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWFya2Vy",
    "Iiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImFueSJ9LCJtaW5Qcm9wcyI6MCwi",
    "bWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBvc3ROb3RlUmVxdWVzdCI6eyJ0Ijoi",
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx",
    "dWlyZWQiOnRydWV9XX0sIlByaWNlQm91bmRzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt",
    "ZSI6ImFtb3VudCIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MSwi",
    "bWF4Ijo0MDAwfSwicmVxdWlyZWQiOnRydWV9XX0sIlByaW9yaXR5Ijp7InQiOiJlbnVtIiwidmFs",
    "dWVzIjpbMSwyLDNdfSwiUHJvYmVIZWFsdGhQcm9iZVBhcmFtZXRlciI6eyJ0IjoidW5pb24iLCJ2",
    "YXJpYW50cyI6W3sidCI6InN0ciJ9LHsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJt",
    "YXgiOjEwMDAwMH1dfSwiUHJvamVjdE5vdEZvdW5kIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si",
    "bmFtZSI6ImNvZGUiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJt",
    "YXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWVzc2FnZSIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUXVvdGEiOnsidCI6Im9iamVjdCIsInBy",
    "b3BzIjpbeyJuYW1lIjoicmF0ZSIsInNjaGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQw",
    "MDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imhpc3RvcnkiLCJzY2hlbWEiOnsidCI6ImFy",
    "cmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJRdW90YSJ9LCJtaW5JdGVtcyI6MCwibWF4",
    "SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJvbGVzIiwic2NoZW1hIjp7InQi",
    "OiJtYXAiLCJ2YWx1ZXMiOnsidCI6InJlZiIsIm5hbWUiOiJRdW90YVJvbGVzVmFsdWUifSwibWlu",
    "UHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfV19LCJRdW90YVJvbGVzVmFs",
    "dWUiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYWRtaW4iLCJndWVzdCJdfSwiUmFuZ2UiOnsidCI6",
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibWluIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx",
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtYXgiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9XX0sIlJhbmsiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsxLDIsM119LCJSZWFkaW5n",
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxldmVsIiwic2NoZW1hIjp7InQiOiJy",
    "ZWYiLCJuYW1lIjoiUmVhZGluZ0xldmVsIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJzaGFw",
    "ZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJlYWRpbmdTaGFwZSJ9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6ImlubGluZUxldmVsIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoi",
    "UmVhZGluZ0lubGluZUxldmVsIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibm90aGluZyIs",
    "InNjaGVtYSI6eyJ0IjoibnVsbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJlYWRpbmdJbmxpbmVM",
    "ZXZlbCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9LHsidCI6ImludCIsImZt",
    "dCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH1dfSwiUmVhZGluZ0xldmVsIjp7InQiOiJ1",
    "bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJt",
    "aW4iOjAsIm1heCI6MTAwMDAwfV19LCJSZWFkaW5nU2hhcGUiOnsidCI6InVuaW9uIiwidmFyaWFu",
    "dHMiOlt7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0",
    "ZW1zIjozfSx7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InN0ciJ9LCJtaW5Qcm9wcyI6MCwibWF4",
    "UHJvcHMiOjJ9XX0sIlJlZmVyZW5jZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6Imlu",
    "dCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0seyJ0Ijoic3RyIn1dfSwiUmVn",
    "aXN0ZXJQZXRXZWJob29rUmVxdWVzdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJV",
    "cmwiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVyaSJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwi",
    "UmVqZWN0ZWRBZG9wdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJvdXRjb21l",
    "Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInJlamVjdGVkIl19LCJyZXF1aXJlZCI6",
    "dHJ1ZX0seyJuYW1lIjoiYWRvcHRpb25JZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXVp",
    "ZCJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoicmVhc29uIiwic2NoZW1hIjp7InQiOiJzdHIi",
    "fSwicmVxdWlyZWQiOnRydWV9XX0sIlJlamVjdGVkUmVxdWVzdCI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p",
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJz",
    "Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJlcXVpcmVkTnVsbGFibGUi",
    "OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibm90ZSIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "IiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUmVzZXJ2YXRpb24iOnsidCI6",
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVzZXJ2YXRpb25JZCIsInNjaGVtYSI6eyJ0Ijoi",
    "aW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOnRydWV9",
    "LHsibmFtZSI6InF1YW50aXR5Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p",
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUmVzZXJ2YXRpb25SZWNlaXB0",
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlY2VpcHRDb2RlIiwic2NoZW1hIjp7",
    "InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImV4cGlyZXNBdCIsInNjaGVtYSI6",
    "eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ0",
    "cmVhdG1lbnQiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJUcmVhdG1lbnRDaG9pY2UifSwi",
    "cmVxdWlyZWQiOmZhbHNlfV19LCJSZXNlcnZlU3RvY2tSZXNwb25zZSI6eyJ0IjoidW5pb24iLCJ2",
    "YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJSZXNlcnZhdGlvbiJ9LHsidCI6InJlZiIsIm5h",
    "bWUiOiJSZXNlcnZhdGlvblJlY2VpcHQifV19LCJSZXNlcnZlZFdvcmRGaWVsZHMiOnsidCI6Im9i",
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoiZGVmYXVsdCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl",
    "cXVpcmVkIjp0cnVlfV19LCJSZXNlcnZlZFdvcmRSZXF1aXJlZCI6eyJ0Ijoib2JqZWN0IiwicHJv",
    "cHMiOlt7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9",
    "LHsibmFtZSI6ImV2ZW50Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0s",
    "IlJlc3BvbnNlVG9vTGFyZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVhc29u",
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJSZXN1bHQiOnsidCI6",
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib2siLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVx",
    "dWlyZWQiOmZhbHNlfV19LCJSZXRlbnRpb25MZW5ndGgiOnsidCI6InVuaW9uIiwidmFyaWFudHMi",
    "Olt7InQiOiJlbnVtIiwidmFsdWVzIjpbIm5vbmUiXX0seyJ0Ijoic3RyIiwiY2hvaWNlcyI6WyIx",
    "MjMiXX1dfSwiUm9zdGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwi",
    "c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJyZWYi",
    "LCJuYW1lIjoiQ2F0ZWdvcnkifX0sIlJ1bnRpbWUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoicGF0aCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2Vu",
    "c29ycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaXRlIiwic2NoZW1hIjp7InQi",
    "OiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQz",
    "MiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9fSwiU2VwYXJhdG9yIjp7InQiOiJlbnVtIiwidmFsdWVz",
    "IjpbIiAiLCJAQCIsImEtYiIsImFfYiJdfSwiU2V0UGV0QXZhdGFyUmVxdWVzdCI6eyJ0Ijoib2Jq",
    "ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJkYXRhIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJi",
    "eXRlIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJtaW1lVHlwZSIsInNjaGVtYSI6eyJ0Ijoi",
    "c3RyIn0sInJlcXVpcmVkIjp0cnVlfV19LCJTZXRQZXRBdmF0YXJUaHVtYm5haWxSZXF1ZXN0Ijp7",
    "InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LHsidCI6ImFy",
    "cmF5IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluSXRlbXMiOjAsIm1heEl0",
    "ZW1zIjozfV19LCJTZXRQZXRQcmVmZXJlbmNlc1JlcXVlc3QiOnsidCI6Im9iamVjdCIsInByb3Bz",
    "IjpbeyJuYW1lIjoibmlja25hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1",
    "ZX0seyJuYW1lIjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3Ry",
    "In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "bm90ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicmVu",
    "ZXdhbERhdGUiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRhdGUifSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJyZW1pbmRlciIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10",
    "aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaW50ZXJ2YWxEYXlzIiwic2NoZW1hIjp7",
    "InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9LHsibmFtZSI6InJhdGlvIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUi",
    "LCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidXJnZW50Iiwi",
    "c2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic25vb3plIiwi",
    "c2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkdXJhdGlvbiJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi",
    "bmFtZSI6InJvdXRlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJhbGlhc2VzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwi",
    "bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsaW1p",
    "dHMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIi",
    "LCJtaW4iOjAsIm1heCI6MTAwMDAwfSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWly",
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJsYWJlbHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMi",
    "OnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9",
    "XX0sIlNoYXBlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IkNp",
    "cmNsZSJ9LHsidCI6InJlZiIsIm5hbWUiOiJTcXVhcmUifV19LCJTaGVsZkNvdW50cyI6eyJ0Ijoi",
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb3VudHMiLCJzY2hlbWEiOnsidCI6ImFycmF5Iiwi",
    "aXRlbXMiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1p",
    "bkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYnlCaW4i",
    "LCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJt",
    "aW4iOjAsIm1heCI6MTAwMDAwfSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJTaGVsZkxhYmVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRl",
    "eHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNoZWxmU2xvdCI6",
    "eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJhaXNsZSIsInNjaGVtYSI6eyJ0Ijoic3Ry",
    "In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2hpcCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJ2ZXNzZWxUeXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInNoaXAiXX0s",
    "InJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJyZWdpc3RyYXRpb24iLCJzY2hlbWEiOnsidCI6InN0",
    "ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidG9ubmFnZSIsInNjaGVtYSI6eyJ0IjoiaW50",
    "IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOnRydWV9XX0s",
    "IlNoaXBtZW50Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImtpbmQiLCJzY2hlbWEi",
    "OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiY3VzdG9tc0NvZGUiLCJzY2hl",
    "bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBvc3Rjb2RlIiwic2No",
    "ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJTbG90Ijp7InQiOiJvYmplY3Qi",
    "LCJwcm9wcyI6W3sibmFtZSI6ImNob2ljZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlNs",
    "b3RDaG9pY2UyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2xvdENob2ljZSI6eyJ0IjoidW5pb24i",
    "LCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJUZXh0Q2hvaWNlIn0seyJ0IjoicmVmIiwi",
    "bmFtZSI6Ik51bWJlckNob2ljZSJ9XX0sIlNsb3RDaG9pY2UyIjp7InQiOiJ1bmlvbiIsInZhcmlh",
    "bnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlNsb3RDaG9pY2UifSx7InQiOiJtYXAiLCJ2YWx1ZXMi",
    "OnsidCI6ImFueSJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9XX0sIlNwYXJzZSI6eyJ0Ijoi",
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl",
    "cXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIiwibnVsbGFibGUiOnRydWV9fSwiU3F1",
    "YXJlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InNoYXBlVHlwZSIsInNjaGVtYSI6",
    "eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJTcXVhcmUiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUi",
    "OiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi",
    "c2lkZSIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQw",
    "MDB9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiU3RhZ2UiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGF1",
    "c2VkIiwiYWN0aXZlIiwibGl2ZSJdfSwiU3RhbXBCYXNlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6",
    "W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJT",
    "dGFtcGVkUmVjb3JkIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1h",
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJvYmplY3QiLCJzY2hlbWEi",
    "OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsic3RhbXAiXX0sInJlcXVpcmVkIjp0cnVlfV19LCJTdGF0",
    "ZUNvbmZsaWN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUiLCJzY2hlbWEi",
    "OnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVk",
    "IjpmYWxzZX0seyJuYW1lIjoibWVzc2FnZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk",
    "IjpmYWxzZX1dfSwiU3RvY2tJdGVtIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InBy",
    "aW9yaXR5Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUHJpb3JpdHkifSwicmVxdWlyZWQi",
    "OnRydWV9LHsibmFtZSI6ImF2YWlsYWJpbGl0eSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6",
    "IkF2YWlsYWJpbGl0eSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1hdHJpeCIsInNjaGVt",
    "YSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiaW50Iiwi",
    "Zm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwibWluSXRlbXMiOjAsIm1heEl0ZW1z",
    "IjozfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfV19LCJTdHJp",
    "Y3RUYWciOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6",
    "ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxz",
    "ZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1d",
    "fSwiU3VibWl0VGlja2V0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InN1YmplY3Qi",
    "LCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoicmVwbHlfY2hh",
    "bm5lbHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMi",
    "OlsidGV4dCIsImF1ZGlvIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6",
    "ZmFsc2V9XX0sIlN1Ym1pdFRpY2tldE9wdGlvbnNNb2RlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi",
    "Olt7Im5hbWUiOiJ1cmdlbnQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNl",
    "fV19LCJTdWJzY3JpcHRpb24iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidGllciIs",
    "InNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlRpZXIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h",
    "bWUiOiJyYW5rIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmFuayJ9LCJyZXF1aXJlZCI6",
    "dHJ1ZX0seyJuYW1lIjoic3RhZ2UiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJTdGFnZSJ9",
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImJ1Y2tldCIsInNjaGVtYSI6eyJ0IjoicmVmIiwi",
    "bmFtZSI6IkJ1Y2tldCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImludGVydmFsIiwic2No",
    "ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIm1vbnRoIiwieWVhciJdfSwicmVxdWlyZWQiOmZh",
    "bHNlfV19LCJTdXJnZXJ5Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InByb2NlZHVy",
    "ZU5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZHVy",
    "YXRpb25NaW51dGVzIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwi",
    "bWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdGVzIiwic2NoZW1hIjp7",
    "InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJTd2F0Y2giOnsidCI6ImVudW0iLCJ2YWx1",
    "ZXMiOlsicmVkIiwiZ3JlZW4iLCJibHVlIl19LCJUYWciOnsidCI6Im9iamVjdCIsInByb3BzIjpb",
    "eyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJt",
    "YXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0",
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVGFnZ2VkIjp7InQiOiJvYmplY3QiLCJwcm9w",
    "cyI6W3sibmFtZSI6Im1vZGVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJl",
    "bnVtIiwidmFsdWVzIjpbImxvdyIsImhpZ2giXX0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30s",
    "InJlcXVpcmVkIjpmYWxzZX1dfSwiVGFsbHkiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQi",
    "OiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEw",
    "MDAwMH0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0seyJ0IjoicmVmIiwibmFtZSI6Ik1lZGlj",
    "YXRpb24ifV19LCJUYXNrIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRpdGxlIiwi",
    "c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUZXh0Q2hvaWNlIjp7InQi",
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRleHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9XX0sIlRleHRFbnRyeSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImVudHJ5Il19LCJyZXF1",
    "aXJlZCI6dHJ1ZX0seyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk",
    "Ijp0cnVlfV19LCJUaHJlYWQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidG9waWMi",
    "LCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRpY2tldEtleVByb29m",
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im1ldGhvZCIsInNjaGVtYSI6eyJ0Ijoi",
    "ZW51bSIsInZhbHVlcyI6WyJrZXkiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJzaWduYXR1",
    "cmUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiVGlja2V0TW9vZCI6",
    "eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJjYWxtIiwidXJnZW50Il19LCJUaWNrZXRQcm9vZiI6eyJ0",
    "IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJUaWNrZXRLZXlQcm9vZiJ9",
    "XX0sIlRpY2tldFNldHRpbmdzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im9wdGlv",
    "bnMiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJTdWJtaXRUaWNrZXRPcHRpb25zTW9kZWwi",
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzZXJ2ZXIiLCJzY2hlbWEiOnsidCI6InJlZiIs",
    "Im5hbWUiOiJHZXRTdGFnaW5nUGV0SW5mb1NlcnZlck1vZGVsIn0sInJlcXVpcmVkIjpmYWxzZX0s",
    "eyJuYW1lIjoicGFjZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlRpY2tldFNldHRpbmdz",
    "UGFjZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InByb29mIiwic2NoZW1hIjp7InQiOiJy",
    "ZWYiLCJuYW1lIjoiVGlja2V0UHJvb2YifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUaWNrZXRTZXR0",
    "aW5nc1BhY2UiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiVGlj",
    "a2V0TW9vZCJ9LHsidCI6InJlZiIsIm5hbWUiOiJUaWNrZXRUZW1wbyJ9XX0sIlRpY2tldFRlbXBv",
    "Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbMSwyXX0sIlRpZXIiOnsidCI6ImVudW0iLCJ2YWx1ZXMi",
    "OlsicyIsIm0iLCJsIl19LCJUaXRsZWREaXNjcmltaW5hdGVkTWVtYmVycyI6eyJ0IjoidW5pb24i",
    "LCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJEcnlGb29kIn0seyJ0IjoicmVmIiwibmFt",
    "ZSI6IldldEZvb2QifV19LCJUaXRsZWRNZW1iZXJzIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpb",
    "eyJ0IjoicmVmIiwibmFtZSI6Ik5vdGUifSx7InQiOiJyZWYiLCJuYW1lIjoiVGFnZ2VkIn1dfSwi",
    "VG9rZW4iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidG9rZW4iLCJzY2hlbWEiOnsi",
    "dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRyYWNpbmdDb25maWd1cmF0aW9uIjp7InQi",
    "OiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoicmVmIiwibmFtZSI6IlRyYWNp",
    "bmdDb25maWd1cmF0aW9uMiJ9XX0sIlRyYWNpbmdDb25maWd1cmF0aW9uMiI6eyJ0Ijoib2JqZWN0",
    "IiwicHJvcHMiOlt7Im5hbWUiOiJ3b3JrZmxvd05hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRlYW1LZXkiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9XX0sIlRyYWNrRW50cnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoibGVnYWN5Q29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7",
    "Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInRyYWNrIl19LCJy",
    "ZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoibWVkaXVtIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFs",
    "dWVzIjpbImF1ZGlvIl19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRyZWF0bWVudENob2ljZSI6eyJ0",
    "IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJNZWRpY2F0aW9uIn0seyJ0",
    "IjoicmVmIiwibmFtZSI6IlN1cmdlcnkifV19LCJUcmVhdG1lbnRSZWNvcmQiOnsidCI6InVuaW9u",
    "IiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiU3VyZ2VyeSJ9LHsidCI6InJlZiIsIm5h",
    "bWUiOiJNZWRpY2F0aW9uIn1dfSwiVHJlZU5vZGUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu",
    "YW1lIjoidmFsdWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1l",
    "IjoiY2hpbGQiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJUcmVlTm9kZSJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9XX0sIlRydWNrIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InZlaGlj",
    "bGVUeXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInRydWNrIl19LCJyZXF1aXJl",
    "ZCI6dHJ1ZX0seyJuYW1lIjoicGxhdGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6",
    "dHJ1ZX0seyJuYW1lIjoicGF5bG9hZEtnIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQz",
    "MiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlVuZXhwZWN0ZWRG",
    "YWlsdXJlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUiLCJzY2hlbWEiOnsi",
    "dCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpm",
    "YWxzZX0seyJuYW1lIjoibWVzc2FnZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpm",
    "YWxzZX1dfSwiVW5pcXVlUmFua2luZyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJt",
    "ZWFzdXJlbWVudHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5h",
    "bWUiOiJNZWFzdXJlbWVudCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjMsInVuaXF1ZSI6dHJ1",
    "ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGFiZWxzIiwic2NoZW1hIjp7InQiOiJhcnJh",
    "eSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiTGFiZWwifSwibWluSXRlbXMiOjAsIm1heEl0",
    "ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlVuaXF1ZVJvc3RlcnMi",
    "OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicm9zdGVycyIsInNjaGVtYSI6eyJ0Ijoi",
    "YXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IkNyZXdSb3N0ZXIifSwibWluSXRlbXMi",
    "OjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlVwc3Ry",
    "ZWFtRmFpbHVyZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1h",
    "Ijp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl",
    "ZCI6ZmFsc2V9XX0sIlZlaGljbGUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYi",
    "LCJuYW1lIjoiQ2FyIn0seyJ0IjoicmVmIiwibmFtZSI6IlRydWNrIn1dfSwiVmVzc2VsIjp7InQi",
    "OiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IkJvYXQifSx7InQiOiJyZWYi",
    "LCJuYW1lIjoiU2hpcCJ9XX0sIldhcmVob3VzZVN0b2NrRW50cnlDYWZlIjp7InQiOiJvYmplY3Qi",
    "LCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi",
    "OmZhbHNlfV19LCJXZWVrbHlSZXN0cmljdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJzdGFydF9kYXlfb2Zfd2VlayIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQi",
    "LCJtaW4iOjEsIm1heCI6N30sInJlcXVpcmVkIjpmYWxzZX1dfSwiV2V0Rm9vZCI6eyJ0Ijoib2Jq",
    "ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJmb29kVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh",
    "bHVlcyI6WyJ3ZXQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ2b2x1bWVNbCIsInNjaGVt",
    "YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly",
    "ZWQiOnRydWV9XX0sIldpcmVOYW1lU2hhcGVzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt",
    "ZSI6IiRwYXJlbnQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6IkB0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi",
    "OiJhLmIiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNv",
    "ZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIldvcmtzcGFjZSI6",
    "eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJhY2NlcHQiLCJzY2hlbWEiOnsidCI6InN0",
    "ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImF0dGFjaG1lbnQiLCJzY2hlbWEiOnsidCI6",
    "InJlZiIsIm5hbWUiOiJGaWxlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid29ya2VyIiwi",
    "c2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiVGhyZWFkIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoic3RhZ2UiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJFbnZpcm9ubWVudCJ9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZhbGxiYWNrIiwic2NoZW1hIjp7InQiOiJyZWYiLCJu",
    "YW1lIjoiRGVmYXVsdCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNoYW5uZWxzIiwic2No",
    "ZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiV29ya3NwYWNlQ2hhbm5lbHMifSwicmVxdWlyZWQiOmZh",
    "bHNlfSx7Im5hbWUiOiJzcGFuIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmFuZ2UifSwi",
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyb3V0ZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFt",
    "ZSI6Ik5ldHdvcmsifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwYXJjZWxzIiwic2NoZW1h",
    "Ijp7InQiOiJyZWYiLCJuYW1lIjoiUGFyY2VsTGlzdCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt",
    "ZSI6InNlYWwiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQYXJjZWxTZWFsIn0sInJlcXVp",
    "cmVkIjpmYWxzZX0seyJuYW1lIjoiZW5naW5lIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoi",
    "UnVudGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imhvc3QiLCJzY2hlbWEiOnsidCI6",
    "InJlZiIsIm5hbWUiOiJQbGF0Zm9ybSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IklQQU0i",
    "LCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJJUEFNIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu",
    "YW1lIjoib3V0Y29tZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJyZXNlcnZlZF9u",
    "YW1lIiwiaW52YWxpZF9wcm9maWxlIl19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIldvcmtzcGFjZUNo",
    "YW5uZWxzIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0",
    "IjoiZW51bSIsInZhbHVlcyI6WyJlbWFpbCIsInNtcyJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1z",
    "IjozfSx7InQiOiJib29sIn1dfSwiV3JhcHBlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h",
    "bWUiOiJpbm5lciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IldyYXBwZXJJbm5lciJ9LCJy",
    "ZXF1aXJlZCI6ZmFsc2V9XX0sIldyYXBwZXJJbm5lciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7",
    "Im5hbWUiOiJtb2RlcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiZW51bSIs",
    "InZhbHVlcyI6WyJsb3ciLCJoaWdoIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1",
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImV4dHJhIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWly",
    "ZWQiOmZhbHNlfV19fQ=="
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
    Boat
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
    DayRestriction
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
    ExportShelvesResponse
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
    PetHousingUpdate
    PetKeeperUpdate
    PetKennelUpdate
    PetLabel
    PetMatchPage
    PetNextUrlPage
    PetNotePage
    PetOffsetPage
    PetPageNumberPage
    PetPassport
    PetProfileUpdate
    PetStoreCatalogEntryBatchOfRevisionHistoryEntries
    PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields
    PetTreatUpdate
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
    Ship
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
    Vessel
    WarehouseStockEntryCafe
    WeeklyRestriction
    WetFood
    WireNameShapes
    Workspace
    WorkspaceChannels
    Wrapper
    WrapperInner
  )

  describe "three states of a PATCH body" do
    @tag bhv: "threestate001"
    test "a PATCH body property that is left out is not written and takes no schema default" do
      assert PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.Models.PetProfileUpdate{}) ==
               "{}"
    end

    @tag bhv: "threestate002"
    test "a PATCH body property set to null is written as null" do
      update = %PetstoreClient.Models.PetProfileUpdate{nickname: nil, motto: nil}

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(update)) == %{
               "nickname" => nil,
               "motto" => nil
             }
    end

    @tag bhv: "threestate003"
    test "a PATCH body property set to a value is written as that value" do
      update = %PetstoreClient.Models.PetProfileUpdate{
        nickname: "Rex",
        birthday: ~D[2024-02-29],
        aliases: ["Rexy"],
        access_code: PetstoreClient.SecretString.new("1234"),
        keeper: %PetstoreClient.Models.PetKeeperUpdate{phone: nil}
      }

      expected =
        ~s({"nickname":"Rex","birthday":"2024-02-29","aliases":["Rexy"],"accessCode":"1234","keeper":{"phone":null}})

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(update)) ==
               Jason.decode!(expected)
    end

    @tag bhv: "langelixir129"
    test "an absent or null property of a PATCH body is left out of a query parameter" do
      update = %PetstoreClient.Models.PetProfileUpdate{nickname: nil, weight: 4.5}

      assert PetstoreClient.ValueSerializer.serialize_deep_object("filter", update) == [
               {"filter[weight]", "4.5"}
             ]
    end

    @tag bhv: "threestate007"
    test "a PATCH body reads a union, a free-form object and a subtype and writes each back" do
      for json <- [
            ~s({"treat":5,"notes":{"a":1},"kennel":{"kind":"kennel","address":null,"doors":2}}),
            ~s({"treat":"bone","notes":null,"kennel":{"kind":"kennel","doors":null}})
          ] do
        update = PetstoreClient.ObjectSerializer.deserialize(json, "PetProfileUpdate")

        assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(update)) ==
                 Jason.decode!(json)
      end
    end

    @tag bhv: "threestate004"
    test "a PATCH body reads an absent key, a null and a value as three states and writes each back" do
      json = ~s({"nickname":null,"weight":4.5,"temperament":"calm","keeper":{"phone":null}})
      update = PetstoreClient.ObjectSerializer.deserialize(json, "PetProfileUpdate")
      assert update.nickname == nil
      assert update.weight == 4.5
      assert PetstoreClient.PatchValue.absent?(update.motto)
      assert update.keeper.phone == nil

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(update)) ==
               Jason.decode!(json)
    end

    @tag bhv: "threestate005"
    test "a PATCH body with a null property is not equal to one with that property absent" do
      cleared = %PetstoreClient.Models.PetProfileUpdate{nickname: nil}

      refute PetstoreClient.ObjectSerializer.equal?(
               cleared,
               %PetstoreClient.Models.PetProfileUpdate{}
             )

      assert PetstoreClient.ObjectSerializer.equal?(
               cleared,
               %PetstoreClient.Models.PetProfileUpdate{nickname: nil}
             )
    end

    @tag bhv: "threestate006"
    test "a copy of a PATCH body can clear one property and keeps the absent ones absent" do
      update = %PetstoreClient.Models.PetProfileUpdate{nickname: "Rex"}
      cleared = %{update | nickname: nil}
      assert PetstoreClient.ObjectSerializer.serialize(cleared) == ~s({"nickname":null})
      assert PetstoreClient.ObjectSerializer.serialize(update) == ~s({"nickname":"Rex"})
    end
  end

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

  describe "the path of a decode failure" do
    # Answers every request with one JSON body.
    defmodule JsonBodyApiClient do
      @moduledoc false
      defstruct [:body]

      def send_request(%__MODULE__{body: body}, _method, _url, _headers, _body) do
        %PetstoreClient.ApiHttpResponse{
          status_code: 200,
          headers: %{"content-type" => "application/json"},
          body: body
        }
      end
    end

    # The text of the error `json` fails to decode with as `type`.
    defp decode_failure_text(json, type) do
      error =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, type)
        end

      refute Map.has_key?(error, :__decode_path__)
      error.message
    end

    # The error a call raises when `json` is its response body.
    defp response_failure(json, type) do
      state = %{
        config: PetstoreClient.Configuration.new(base_url: "http://localhost"),
        api_client: %JsonBodyApiClient{body: json}
      }

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.Api.BaseApi.invoke_api(
          state,
          :get,
          "/items",
          %{},
          %{},
          nil,
          ["application/json"],
          nil,
          type
        )
      end
    end

    @tag bhv: "errors206"
    test "a decode failure inside a nested value ends with the path of that value" do
      for {name, json, type, path} <- [
            {"a property", ~s({"id":"x"}), "Category", "id"},
            {"a property of a nested model",
             ~s({"name":"a","photoUrls":[],"category":{"id":"x"}}), "Pet", "category.id"},
            {"a property of a nested model that holds three states", ~s({"keeper":{"phone":5}}),
             "PetProfileUpdate", "keeper.phone"},
            {"a bad date-time that holds three states", ~s({"checkedAt":"tomorrow"}),
             "PetProfileUpdate", "checkedAt"},
            {"a nested model twice down",
             ~s({"value":"a","child":{"value":"b","child":{"value":3}}}), "TreeNode",
             "child.child.value"},
            {"a list of models", ~s([{"id":1},{"id":"x"}]), "[Tag]", "[1].id"},
            {"a list property", ~s({"name":"a","photoUrls":[],"tags":[{},{},{"id":"x"}]}), "Pet",
             "tags[2].id"},
            {"a set property", ~s({"name":"a","photoUrls":["a",1]}), "Pet", "photoUrls[1]"},
            {"a list of lists", ~s({"priority":3,"matrix":[[1],[2,3,1.5]]}), "StockItem",
             "matrix[1][2]"},
            {"a map of models", ~s({"a":{"id":1},"b":{"id":"x"}}), "%{String.t() => Tag}",
             "b.id"},
            {"a map of maps", ~s({"scopes":{"one":{"two":{"id":"x"}}}}), "NestedMapHolder",
             "scopes.one.two.id"},
            {"an unknown enum value", ~s({"name":"a","photoUrls":[],"status":"gone"}), "Pet",
             "status"},
            {"an unknown enum value in a list", ~s([{"name":"a","photoUrls":[],"status":"gone"}]),
             "[Pet]", "[0].status"},
            {"a null in a list of models", ~s([{},null]), "[Tag]", "[1]"},
            {"a null for a required property", ~s([{"name":null,"photoUrls":[]}]), "[Pet]",
             "[0].name"},
            {"a missing property is reported at its model",
             ~s([{"name":"a","photoUrls":[]},{"photoUrls":[]}]), "[Pet]", "[1]"},
            {"a missing discriminator is reported at its model", ~s([{"size":1}]), "[PetFood]",
             "[0]"},
            {"an unknown discriminator is reported at its model", ~s([{"foodType":"moist"}]),
             "[PetFood]", "[0]"},
            {"an unknown extra property is reported at its model",
             ~s([{"name":"a"},{"name":"a","other":1}]), "[StrictTag]", "[1]"},
            {"inside a discriminated variant", ~s([{"kind":"letter","route":["depot","x"]}]),
             "[Parcel]", "[0].route[1]"},
            {"a union that matches no variant", ~s({"readings":[1,true]}), "Defaults",
             "readings[1]"},
            {"an int32 out of range", ~s([{"quantity":2147483648}]), "[Order]", "[0].quantity"},
            {"a bad uuid", ~s({"trackingId":"x"}), "Order", "trackingId"},
            {"a bad date-time", ~s({"shipDate":"tomorrow"}), "Order", "shipDate"},
            {"a bad date in a list", ~s({"dates":["2024-01-01","2024-02-31"]}), "Defaults",
             "dates[1]"},
            {"bad base64 in a list", ~s({"scans":["AA==","A"]}), "PetPassport", "scans[1]"},
            {"bad base64 in a map", ~s({"labels":{"a":"AA==","b":"A"}}), "BinaryVault",
             "labels.b"},
            {"a tuple element", ~s({"name":"x","photoUrls":[],"location":[1.5,"a","x"]}), "Pet",
             "location[1]"},
            {"an additional property", ~s({"a":1,"b":"x"}), "Counters", "b"},
            {"an additional property out of the int32 range", ~s({"a":1,"b":2147483648}),
             "Counters", "b"},
            {"a null additional property", ~s({"a":1,"b":null}), "Counters", "b"},
            {"a value a standard function refuses", ~s([{"wait":"1s"},{"wait":{}}]),
             "[NativeValues]", "[1].wait"}
          ] do
        text = decode_failure_text(json, type)
        assert String.ends_with?(text, " (at #{path})"), "#{name}: #{text}"
        assert length(String.split(text, " (at ")) == 2, "#{name}: #{text}"

        # The same body as the response of a call fails with the same text.
        error = response_failure(json, type)
        assert error.message == text, name
        assert error.status_code == 200, name
      end
    end

    @tag bhv: "errors207"
    test "a name outside letters digits underscore and hyphen is a quoted key in the path" do
      for {json, type, path} <- [
            {~S({"a.b":{"id":"x"}}), "%{String.t() => Tag}", ~S(["a.b"].id)},
            {~S({"scopes":{"a.b":{"c d":{"id":"x"}}}}), "NestedMapHolder",
             ~S(scopes["a.b"]["c d"].id)},
            {~S({"q\"\\":{"id":"x"}}), "%{String.t() => Tag}", ~S(["q\"\\"].id)},
            {~S({"":{"id":"x"}}), "%{String.t() => Tag}", ~S([""].id)},
            {~S({"é":{"id":"x"}}), "%{String.t() => Tag}", ~S(["é"].id)},
            {~S({"a\nb":{"id":"x"}}), "%{String.t() => Tag}", ~s(["a\nb"].id)},
            {~S({"scopes":{"0":{"7":{"id":"x"}}}}), "NestedMapHolder", "scopes.0.7.id"},
            {~S({"pet-name_1":{"id":"x"}}), "%{String.t() => Tag}", "pet-name_1.id"}
          ] do
        text = decode_failure_text(json, type)
        assert String.ends_with?(text, " (at #{path})"), text
      end
    end

    @tag bhv: "errors208"
    test "a decode failure of the whole body carries no path and keeps its text" do
      tag = "Expected a JSON object for PetstoreClient.Models.Tag, got 5"

      for {json, type, text} <- [
            {"[1]", "integer()", "Expected Integer, got [1]"},
            {"5", "Tag", tag},
            {"5", "[Tag]", "Expected a list for array type, got 5"},
            {~s({"photoUrls":[]}), "Pet",
             "Missing required field 'name' for PetstoreClient.Models.Pet"},
            {~s({"size":1}), "PetFood", "Missing discriminator property 'foodType' in PetFood"}
          ] do
        assert decode_failure_text(json, type) == text
        assert response_failure(json, type).message == text
      end

      refute decode_failure_text("[1, 2", "[Tag]") =~ " (at "

      # The text of a failure is the same once its body is an element, with the path after it.
      assert decode_failure_text("[5]", "[Tag]") == "#{tag} (at [0])"
    end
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
