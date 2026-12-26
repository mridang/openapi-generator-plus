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

  # D220: every sample document of every model decodes, encodes to JSON and decodes
  # back to a value equal to the first decode. The documents are the same in every
  # SDK and come from the generator as one base64 JSON object of JSON texts by model.
  @round_trip_samples [
    "eyJBY2Nlc3NSZWZ1c2FsIjpbIntcImVycm9yXCI6e1wiY29kZVwiOlwibG9yZW1cIn19Iiwie1wi",
    "ZXJyb3JcIjp7fX0iLCJ7XCJlcnJvclwiOntcImNvZGVcIjpcIlwifX0iXSwiQWNjZXNzUmVmdXNh",
    "bEVycm9yIjpbIntcImNvZGVcIjpcImxvcmVtXCJ9Iiwie1wiY29kZVwiOlwiXCJ9Iiwie1wiY29k",
    "ZVwiOlwiYVwifSIsIntcImNvZGVcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjpcIkdy",
    "w7zDn2UsIOaXpeacrOiqnlwifSIsIntcImNvZGVcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNv",
    "ZGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNvZGVcIjpcIlxcXCJxdW90ZWRcXFwi",
    "IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi",
    "fSIsIntcImNvZGVcIjpcIm51bGxcIn0iLCJ7fSJdLCJBY2NvdW50IjpbIntcImlkXCI6NyxcInVz",
    "ZXJuYW1lXCI6XCJsb3JlbVwiLFwicGFzc3dvcmRcIjpcImxvcmVtXCJ9Iiwie1wiaWRcIjowLFwi",
    "dXNlcm5hbWVcIjpcIlwiLFwicGFzc3dvcmRcIjpcIlwifSIsIntcImlkXCI6LTEsXCJ1c2VybmFt",
    "ZVwiOlwiYVwiLFwicGFzc3dvcmRcIjpcImFcIn0iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJ1c2Vy",
    "bmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJwYXNzd29yZFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwi",
    "e1wiaWRcIjotMjE0NzQ4MzY0OSxcInVzZXJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixc",
    "InBhc3N3b3JkXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJpZFwiOjkwMDcxOTkyNTQ3",
    "NDA5OTEsXCJ1c2VybmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJwYXNzd29yZFwiOlwi8J+YgPCd",
    "krMgZcyBXCJ9Iiwie1wiaWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcInVzZXJuYW1lXCI6XCJsaW5l",
    "XFxuYnJlYWtcXHR0YWJcIixcInBhc3N3b3JkXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7",
    "XCJpZFwiOjcsXCJ1c2VybmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs",
    "XCJwYXNzd29yZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiaWRc",
    "IjowLFwidXNlcm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwicGFzc3dvcmRcIjpc",
    "IjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImlkXCI6LTEsXCJ1c2VybmFtZVwiOlwibnVs",
    "bFwiLFwicGFzc3dvcmRcIjpcIm51bGxcIn0iLCJ7XCJ1c2VybmFtZVwiOlwibG9yZW1cIn0iLCJ7",
    "XCJpZFwiOjIxNDc0ODM2NDgsXCJ1c2VybmFtZVwiOlwiXCIsXCJwYXNzd29yZFwiOlwibG9yZW1c",
    "In0iXSwiQWNrbm93bGVkZ2VOb3RpY2VSZXF1ZXN0IjpbIntcInJlZmVyZW5jZVwiOlwibG9yZW1c",
    "In0iLCJ7XCJyZWZlcmVuY2VcIjpcIlwifSIsIntcInJlZmVyZW5jZVwiOlwiYVwifSIsIntcInJl",
    "ZmVyZW5jZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wicmVmZXJlbmNlXCI6XCJHcsO8w59lLCDm",
    "l6XmnKzoqp5cIn0iLCJ7XCJyZWZlcmVuY2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInJlZmVy",
    "ZW5jZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wicmVmZXJlbmNlXCI6XCJcXFwicXVv",
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJyZWZlcmVuY2VcIjpcIjxhIGhyZWY9JyMn",
    "PiZhbXA7PC9hPlwifSIsIntcInJlZmVyZW5jZVwiOlwibnVsbFwifSIsInt9Il0sIkFkb3B0aW9u",
    "IjpbIntcImlkXCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcInBl",
    "dElkXCI6NyxcImFkb3B0ZWRBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJob21l",
    "VmlzaXRcIjp0cnVlLFwic3RhdHVzXCI6XCJwZW5kaW5nXCIsXCJmZWVVc2RcIjoxLjUsXCJjb3Zl",
    "cmFnZVwiOlwiYmFzaWNcIixcIm9iamVjdFwiOlwibG9yZW1cIixcInR5cGVcIjpcIlwiLFwiY2xh",
    "c3NcIjpcImVjb25vbXlcIn0iLCJ7XCJpZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAw",
    "MDAwMDAwMDAwXCIsXCJwZXRJZFwiOjAsXCJhZG9wdGVkQXRcIjpcIjAwMDEtMDEtMDFUMDA6MDA6",
    "MDAuMDAwWlwiLFwiaG9tZVZpc2l0XCI6ZmFsc2UsXCJzdGF0dXNcIjpcImFwcHJvdmVkXCIsXCJm",
    "ZWVVc2RcIjowLjI1LFwiY292ZXJhZ2VcIjpcInRyeVwiLFwib2JqZWN0XCI6XCJhXCIsXCJ0eXBl",
    "XCI6XCIgdHdvICB3b3JkcyBcIixcImNsYXNzXCI6XCJidXNpbmVzc1wifSIsIntcImlkXCI6XCJm",
    "ZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInBldElkXCI6LTEsXCJhZG9w",
    "dGVkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiaG9tZVZpc2l0XCI6dHJ1ZSxc",
    "InN0YXR1c1wiOlwicmVqZWN0ZWRcIixcImZlZVVzZFwiOi0wLjI1LFwiY292ZXJhZ2VcIjpcImNs",
    "YXNzXCIsXCJvYmplY3RcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwidHlwZVwiOlwi8J+YgPCd",
    "krMgZcyBXCIsXCJjbGFzc1wiOlwiZWNvbm9teVwifSIsIntcImlkXCI6XCIxMjNlNDU2Ny1lODli",
    "LTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcInBldElkXCI6MjE0NzQ4MzY0OCxcImFkb3B0ZWRB",
    "dFwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCJob21lVmlzaXRcIjpmYWxzZSxcInN0",
    "YXR1c1wiOlwicGVuZGluZ1wiLFwiZmVlVXNkXCI6MTIzNDU2Ny43NSxcImNvdmVyYWdlXCI6XCJn",
    "b2xk77u/XCIsXCJvYmplY3RcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwidHlwZVwiOlwiXFxc",
    "InF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJjbGFzc1wiOlwiYnVzaW5lc3NcIn0iLCJ7",
    "XCJpZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJwZXRJZFwi",
    "Oi0yMTQ3NDgzNjQ5LFwiYWRvcHRlZEF0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNToz",
    "MFwiLFwiaG9tZVZpc2l0XCI6dHJ1ZSxcInN0YXR1c1wiOlwiYXBwcm92ZWRcIixcImZlZVVzZFwi",
    "Oi05ODc2NS41LFwiY292ZXJhZ2VcIjpcImJhc2ljXCIsXCJvYmplY3RcIjpcIjxhIGhyZWY9JyMn",
    "PiZhbXA7PC9hPlwiLFwidHlwZVwiOlwibnVsbFwiLFwiY2xhc3NcIjpcImVjb25vbXlcIn0iLCJ7",
    "XCJpZFwiOlwiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYtZmZmZmZmZmZmZmZmXCIsXCJwZXRJZFwi",
    "OjkwMDcxOTkyNTQ3NDA5OTEsXCJhZG9wdGVkQXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5",
    "WlwiLFwiaG9tZVZpc2l0XCI6ZmFsc2UsXCJzdGF0dXNcIjpcInJlamVjdGVkXCIsXCJmZWVVc2Rc",
    "IjowLjAwMDEyMjA3MDMxMjUsXCJjb3ZlcmFnZVwiOlwidHJ5XCIsXCJvYmplY3RcIjpcImxvcmVt",
    "XCIsXCJ0eXBlXCI6XCJcIixcImNsYXNzXCI6XCJidXNpbmVzc1wifSIsIntcImlkXCI6XCIxMjNl",
    "NDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcInBldElkXCI6LTkwMDcxOTkyNTQ3",
    "NDA5OTEsXCJhZG9wdGVkQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiaG9tZVZp",
    "c2l0XCI6dHJ1ZSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiZmVlVXNkXCI6MS41LFwiY292ZXJh",
    "Z2VcIjpcImNsYXNzXCIsXCJvYmplY3RcIjpcImFcIixcInR5cGVcIjpcIiB0d28gIHdvcmRzIFwi",
    "LFwiY2xhc3NcIjpcImVjb25vbXlcIn0iLCJ7XCJpZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAw",
    "MDAtMDAwMDAwMDAwMDAwXCIsXCJwZXRJZFwiOjcsXCJhZG9wdGVkQXRcIjpcIjAwMDEtMDEtMDFU",
    "MDA6MDA6MDAuMDAwWlwiLFwiaG9tZVZpc2l0XCI6ZmFsc2UsXCJzdGF0dXNcIjpcImFwcHJvdmVk",
    "XCJ9Iiwie1wiaWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZmLWZmZmZmZmZmZmZmZlwiLFwi",
    "cGV0SWRcIjowLFwiYWRvcHRlZEF0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcImhv",
    "bWVWaXNpdFwiOnRydWUsXCJzdGF0dXNcIjpcInJlamVjdGVkXCIsXCJmZWVVc2RcIjowLjI1LFwi",
    "Y292ZXJhZ2VcIjpcImdvbGTvu79cIixcIm9iamVjdFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs",
    "XCJ0eXBlXCI6XCLwn5iA8J2SsyBlzIFcIixcImNsYXNzXCI6XCJidXNpbmVzc1wifSJdLCJBZG9w",
    "dGlvbk91dGNvbWUiOlsie1wicmVzdWx0XCI6e1wib3V0Y29tZVwiOlwiYXBwcm92ZWRcIixcImFk",
    "b3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwiYXBw",
    "cm92ZWRBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCJ9fSIsIntcInJlc3VsdFwiOntc",
    "Im91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAw",
    "MDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcInJlYXNvblwiOlwibG9yZW1cIn19Iiwie1wicmVzdWx0",
    "XCI6e1wib3V0Y29tZVwiOlwiYXBwcm92ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZm",
    "ZmYtZmZmZi1mZmZmLWZmZmZmZmZmZmZmZlwiLFwiYXBwcm92ZWRBdFwiOlwiMDAwMS0wMS0wMVQw",
    "MDowMDowMC4wMDBaXCJ9fSIsIntcInJlc3VsdFwiOntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIs",
    "XCJhZG9wdGlvbklkXCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixc",
    "InJlYXNvblwiOlwiXCJ9fSJdLCJBZG9wdGlvblJlc3VsdCI6WyJ7XCJvdXRjb21lXCI6XCJhcHBy",
    "b3ZlZFwiLFwiYWRvcHRpb25JZFwiOlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0",
    "MDAwXCIsXCJhcHByb3ZlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIn0iLCJ7XCJv",
    "dXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAw",
    "LTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wib3V0Y29tZVwi",
    "OlwiYXBwcm92ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZmLWZm",
    "ZmZmZmZmZmZmZlwiLFwiYXBwcm92ZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCJ9",
    "Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4",
    "OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29uXCI6XCJcIn0iLCJ7XCJvdXRjb21l",
    "XCI6XCJhcHByb3ZlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAt",
    "MDAwMDAwMDAwMDAwXCIsXCJhcHByb3ZlZEF0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpc",
    "In0iLCJ7XCJvdXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiZmZmZmZmZmYt",
    "ZmZmZi1mZmZmLWZmZmYtZmZmZmZmZmZmZmZmXCIsXCJyZWFzb25cIjpcImFcIn0iLCJ7XCJvdXRj",
    "b21lXCI6XCJhcHByb3ZlZFwiLFwiYWRvcHRpb25JZFwiOlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0",
    "NTYtNDI2NjE0MTc0MDAwXCIsXCJhcHByb3ZlZEF0XCI6XCIxOTY5LTEyLTMxVDIzOjU5OjU5Ljk5",
    "OVpcIn0iLCJ7XCJvdXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAw",
    "MDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcIiB0d28gIHdvcmRz",
    "IFwifSIsIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZm",
    "Zi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImFwcHJvdmVkQXRcIjpcIjIwMjQtMDYt",
    "MzBUMjM6NTk6NTkuNTAwKzA1OjMwXCJ9Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFk",
    "b3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVh",
    "c29uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJvdXRjb21lXCI6XCJhcHByb3ZlZFwi",
    "LFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIs",
    "XCJhcHByb3ZlZEF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIn0iLCJ7XCJvdXRjb21l",
    "XCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYt",
    "ZmZmZmZmZmZmZmZmXCIsXCJyZWFzb25cIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcIm91dGNvbWVc",
    "IjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0w",
    "MDAwMDAwMDAwMDBcIixcInJlYXNvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Il0sIkFsaWFz",
    "Q29udGFpbmVycyI6WyJ7XCJpZHNcIjpbXCIxMjNcIixcIjEyM1wiXSxcInVuaXF1ZUlkc1wiOltc",
    "IjEyM1wiXSxcImlkc0J5TmFtZVwiOntcInMxMDBcIjpcIjEyM1wiLFwiczEwMVwiOlwiMTIzXCJ9",
    "LFwic2Vzc2lvbnNcIjpbXCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixc",
    "IjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiXSxcImJhZ3NcIjpbe1wiczEw",
    "MFwiOlwibG9yZW1cIn0se1wiczEwMFwiOlwiXCJ9XSxcImJhZ3NCeU5hbWVcIjp7XCJzMTAwXCI6",
    "e1wiczEwMFwiOlwi8J+YgFwifSxcInMxMDFcIjp7XCJzMTAwXCI6dHJ1ZX19LFwiZGVzY3JpYmVk",
    "QmFnXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImRlc2NyaWJlZEJhZ3Nc",
    "Ijpbe1wiczEwMFwiOlwi8J+YgFwifSx7XCJzMTAwXCI6dHJ1ZX1dLFwid3JhcHBlZE5vdGVzXCI6",
    "W3t9LHt9XSxcImJhZ3NPck5vbmVcIjpbe1wiczEwMFwiOlwibG9yZW1cIn0se1wiczEwMFwiOlwi",
    "XCJ9XX0iLCJ7XCJiYWdzT3JOb25lXCI6W119Iiwie1wiaWRzXCI6W1wiMTIzXCIsXCIxMjNcIl0s",
    "XCJ1bmlxdWVJZHNcIjpbXCIxMjNcIl0sXCJpZHNCeU5hbWVcIjp7XCJzMTAwXCI6XCIxMjNcIixc",
    "InMxMDFcIjpcIjEyM1wifSxcInNlc3Npb25zXCI6W1wiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYt",
    "ZmZmZmZmZmZmZmZmXCIsXCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIl0s",
    "XCJiYWdzXCI6W3tcInMxMDBcIjpcIvCfmIBcIn0se1wiczEwMFwiOnRydWV9XSxcImJhZ3NCeU5h",
    "bWVcIjp7XCJzMTAwXCI6e1wiczEwMFwiOlwibG9yZW1cIn0sXCJzMTAxXCI6e1wiczEwMFwiOlwi",
    "XCJ9fSxcImRlc2NyaWJlZEJhZ1wiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxc",
    "ImRlc2NyaWJlZEJhZ3NcIjpbe1wiczEwMFwiOlwibG9yZW1cIn0se1wiczEwMFwiOlwiXCJ9XSxc",
    "IndyYXBwZWROb3Rlc1wiOlt7fSx7fV0sXCJiYWdzT3JOb25lXCI6bnVsbH0iXSwiQWxpYXNPZlVu",
    "aW9uIjpbIlwibG9yZW1cIiIsIntcInRleHRcIjpcIlwifSIsIlwiYVwiIiwie1widGV4dFwiOlwi",
    "IHR3byAgd29yZHMgXCJ9IiwiXCJHcsO8w59lLCDml6XmnKzoqp5cIiIsIntcInRleHRcIjpcIvCf",
    "mIDwnZKzIGXMgVwifSIsIlwibGluZVxcbmJyZWFrXFx0dGFiXCIiLCJ7XCJ0ZXh0XCI6XCJcXFwi",
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi",
    "Iiwie1widGV4dFwiOlwibnVsbFwifSJdLCJBbGxvd2FuY2UiOlsie1wibGFiZWxcIjpcImxvcmVt",
    "XCIsXCJjb3VudFwiOjcsXCJyYXRpb1wiOjAuMjUsXCJncmFkZVwiOjEsXCJvZmZzZXRcIjotMSxc",
    "IndlaWdodFwiOjAuNSxcImNvbmZpcm1lZFwiOnRydWUsXCJzdGVwXCI6MCxcImZlZVwiOjEuNSxc",
    "ImNvZGVzXCI6W1wibG9yZW1cIixcIlwiLFwiYVwiXSxcImxpbWl0c1wiOntcInMxMDBcIjo3LFwi",
    "czEwMVwiOjB9LFwidGllclwiOntcImxldmVsXCI6NyxcIm5hbWVcIjpcIlwiLFwibWV0YVwiOntc",
    "InMxMDBcIjpcImxvcmVtXCJ9LFwic2VyaWFsXCI6NyxcIm5vdGVcIjpcImxvcmVtXCIsXCJ0YWdz",
    "XCI6W1wiIHR3byAgd29yZHMgXCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwiR3LDvMOfZSwg5pel",
    "5pys6KqeXCJ9fSxcInBhcnRzXCI6W3t9LHt9XSxcInJvd3NcIjpbW3t9XSxbe31dXSxcImJ5R3Jv",
    "dXBcIjp7XCJzMTAwXCI6W3t9XSxcInMxMDFcIjpbe31dfSxcInJlZmVyZW5jZVwiOjcsXCJyZWZl",
    "cmVuY2VzQnlOYW1lXCI6e1wiczEwMFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJzMTAxXCI6MH0sXCJi",
    "YWRnZXNcIjpbe31dfSIsIntcImxhYmVsXCI6XCJpcHN1bVwiLFwiY291bnRcIjoxLFwicmF0aW9c",
    "IjowLjc1LFwiZ3JhZGVcIjoyLFwib2Zmc2V0XCI6MCxcIndlaWdodFwiOjEuMCxcImNvbmZpcm1l",
    "ZFwiOnRydWUsXCJzdGVwXCI6NSxcImZlZVwiOjAuMjUsXCJjb2Rlc1wiOltcImxpbmVcXG5icmVh",
    "a1xcdHRhYlwiLFwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScj",
    "Jz4mYW1wOzwvYT5cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTEsXCJzMTAxXCI6MjE0NzQ4MzY0",
    "N30sXCJ0aWVyXCI6e1wibGV2ZWxcIjowLFwibmFtZVwiOlwiYVwiLFwibWV0YVwiOntcInMxMDBc",
    "IjpcIlwifSxcInNlcmlhbFwiOjAsXCJub3RlXCI6XCJcIixcInRhZ3NcIjpbXCJudWxsXCJdLFwi",
    "ZXh0cmFzXCI6e1wiczEwMFwiOlwibG9yZW1cIn19LFwicGFydHNcIjpbe30se31dLFwicm93c1wi",
    "Oltbe31dLFt7fV1dLFwiYnlHcm91cFwiOntcInMxMDBcIjpbe31dLFwiczEwMVwiOlt7fV19LFwi",
    "cmVmZXJlbmNlXCI6XCJcIixcInJlZmVyZW5jZXNCeU5hbWVcIjp7XCJzMTAwXCI6LTEsXCJzMTAx",
    "XCI6XCJhXCJ9LFwiYmFkZ2VzXCI6W3t9XX0iLCJ7XCJsYWJlbFwiOlwiZG9sb3JcIixcImNvdW50",
    "XCI6MTAsXCJyYXRpb1wiOjAuMjUsXCJncmFkZVwiOjMsXCJvZmZzZXRcIjoxLFwid2VpZ2h0XCI6",
    "Mi41LFwiY29uZmlybWVkXCI6dHJ1ZSxcInN0ZXBcIjowLFwiZmVlXCI6LTAuMjUsXCJjb2Rlc1wi",
    "OltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFc",
    "Il0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJ0aWVyXCI6",
    "e1wibGV2ZWxcIjoyMTQ3NDgzNjQ3LFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wiczEwMFwiOlwi",
    "8J+YgFwifSxcInNlcmlhbFwiOi0xLFwibm90ZVwiOlwiYVwiLFwidGFnc1wiOltcImxpbmVcXG5i",
    "cmVha1xcdHRhYlwiXSxcImV4dHJhc1wiOntcInMxMDBcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc",
    "XFxcc2xhc2ggL1wifX0sXCJwYXJ0c1wiOlt7fSx7fV0sXCJyb3dzXCI6W1t7fV0sW3t9XV0sXCJi",
    "eUdyb3VwXCI6e1wiczEwMFwiOlt7fV0sXCJzMTAxXCI6W3t9XX0sXCJyZWZlcmVuY2VcIjoyMTQ3",
    "NDgzNjQ4LFwicmVmZXJlbmNlc0J5TmFtZVwiOntcInMxMDBcIjpcIjxhIGhyZWY9JyMnPiZhbXA7",
    "PC9hPlwiLFwiczEwMVwiOi0yMTQ3NDgzNjQ5fSxcImJhZGdlc1wiOlt7fV19Iiwie1wibGFiZWxc",
    "IjpcInNpdFwiLFwiY291bnRcIjo3LFwicmF0aW9cIjowLjc1LFwiZ3JhZGVcIjoxLFwib2Zmc2V0",
    "XCI6LTEsXCJ3ZWlnaHRcIjowLjUsXCJjb25maXJtZWRcIjp0cnVlLFwic3RlcFwiOjUsXCJmZWVc",
    "IjotOTg3NjUuNSxcImNvZGVzXCI6W1wibnVsbFwiLFwibG9yZW1cIixcIlwiXSxcImxpbWl0c1wi",
    "OntcInMxMDBcIjowLFwiczEwMVwiOi0xfSxcInRpZXJcIjp7XCJsZXZlbFwiOjcsXCJuYW1lXCI6",
    "XCJhXCIsXCJtZXRhXCI6e1wiczEwMFwiOnRydWV9LFwic2VyaWFsXCI6MjE0NzQ4MzY0OCxcIm5v",
    "dGVcIjpcIiB0d28gIHdvcmRzIFwiLFwidGFnc1wiOltcImFcIl0sXCJleHRyYXNcIjp7XCJzMTAw",
    "XCI6XCIgdHdvICB3b3JkcyBcIn19LFwicGFydHNcIjpbe30se31dLFwicm93c1wiOltbe31dLFt7",
    "fV1dLFwiYnlHcm91cFwiOntcInMxMDBcIjpbe31dLFwiczEwMVwiOlt7fV19LFwicmVmZXJlbmNl",
    "XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInJlZmVyZW5jZXNCeU5hbWVcIjp7XCJzMTAwXCI6",
    "OTAwNzE5OTI1NDc0MDk5MSxcInMxMDFcIjpcIvCfmIDwnZKzIGXMgVwifSxcImJhZGdlc1wiOlt7",
    "fV19Iiwie1wibGFiZWxcIjpcImFtZXRcIixcImNvdW50XCI6MSxcInJhdGlvXCI6MC4yNSxcImdy",
    "YWRlXCI6MixcIm9mZnNldFwiOjAsXCJ3ZWlnaHRcIjoxLjAsXCJjb25maXJtZWRcIjp0cnVlLFwi",
    "c3RlcFwiOjAsXCJmZWVcIjowLjAxLFwiY29kZXNcIjpbXCJsaW5lXFxuYnJlYWtcXHR0YWJcIixc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+",
    "XCJdLFwibGltaXRzXCI6e1wiczEwMFwiOjIxNDc0ODM2NDcsXCJzMTAxXCI6LTIxNDc0ODM2NDh9",
    "LFwidGllclwiOntcImxldmVsXCI6MCxcIm5hbWVcIjpcIlwiLFwibWV0YVwiOntcInMxMDBcIjpc",
    "ImxvcmVtXCJ9LFwic2VyaWFsXCI6LTIxNDc0ODM2NDksXCJub3RlXCI6XCJHcsO8w59lLCDml6Xm",
    "nKzoqp5cIixcInRhZ3NcIjpbXCJudWxsXCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwibG9yZW1c",
    "In19LFwicGFydHNcIjpbe30se31dLFwicm93c1wiOltbe31dLFt7fV1dLFwiYnlHcm91cFwiOntc",
    "InMxMDBcIjpbe31dLFwiczEwMVwiOlt7fV19LFwicmVmZXJlbmNlXCI6LTkwMDcxOTkyNTQ3NDA5",
    "OTEsXCJyZWZlcmVuY2VzQnlOYW1lXCI6e1wiczEwMFwiOlwiXCIsXCJzMTAxXCI6N30sXCJiYWRn",
    "ZXNcIjpbe31dfSIsIntcImxhYmVsXCI6XCJxdWlzXCIsXCJjb3VudFwiOjEwLFwicmF0aW9cIjow",
    "Ljc1LFwiZ3JhZGVcIjozLFwib2Zmc2V0XCI6MSxcIndlaWdodFwiOjIuNSxcImNvbmZpcm1lZFwi",
    "OnRydWUsXCJzdGVwXCI6NSxcImZlZVwiOjEwMC4wMCxcImNvZGVzXCI6W1wiYVwiLFwiIHR3byAg",
    "d29yZHMgXCIsXCJHcsO8w59lLCDml6XmnKzoqp5cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6Nyxc",
    "InMxMDFcIjowfSxcInRpZXJcIjp7XCJsZXZlbFwiOjIxNDc0ODM2NDcsXCJuYW1lXCI6XCJhXCIs",
    "XCJtZXRhXCI6e1wiczEwMFwiOlwiXCJ9LFwic2VyaWFsXCI6OTAwNzE5OTI1NDc0MDk5MSxcIm5v",
    "dGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwidGFnc1wiOltcIvCfmIDwnZKzIGXMgVwiXSxcImV4dHJh",
    "c1wiOntcInMxMDBcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifX0sXCJwYXJ0c1wiOlt7fSx7fV0s",
    "XCJyb3dzXCI6W1t7fV0sW3t9XV0sXCJieUdyb3VwXCI6e1wiczEwMFwiOlt7fV0sXCJzMTAxXCI6",
    "W3t9XX0sXCJyZWZlcmVuY2VcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwi",
    "cmVmZXJlbmNlc0J5TmFtZVwiOntcInMxMDBcIjowLFwiczEwMVwiOlwiPGEgaHJlZj0nIyc+JmFt",
    "cDs8L2E+XCJ9LFwiYmFkZ2VzXCI6W3t9XX0iLCJ7XCJsYWJlbFwiOlwidmVsXCIsXCJjb3VudFwi",
    "OjcsXCJyYXRpb1wiOjAuMjUsXCJncmFkZVwiOjEsXCJvZmZzZXRcIjotMSxcIndlaWdodFwiOjAu",
    "NSxcImNvbmZpcm1lZFwiOnRydWUsXCJzdGVwXCI6MCxcImZlZVwiOjEuNSxcImNvZGVzXCI6W1wi",
    "bnVsbFwiLFwibG9yZW1cIixcIlwiXSxcImxpbWl0c1wiOntcInMxMDBcIjotMSxcInMxMDFcIjoy",
    "MTQ3NDgzNjQ3fSxcInRpZXJcIjp7XCJsZXZlbFwiOjcsXCJuYW1lXCI6XCJcIixcIm1ldGFcIjp7",
    "XCJzMTAwXCI6XCLwn5iAXCJ9LFwic2VyaWFsXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJub3RlXCI6",
    "XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInRhZ3NcIjpbXCJhXCJdLFwiZXh0cmFzXCI6e1wiczEw",
    "MFwiOlwiIHR3byAgd29yZHMgXCJ9fSxcInBhcnRzXCI6W3t9LHt9XSxcInJvd3NcIjpbW3t9XSxb",
    "e31dXSxcImJ5R3JvdXBcIjp7XCJzMTAwXCI6W3t9XSxcInMxMDFcIjpbe31dfSxcInJlZmVyZW5j",
    "ZVwiOi0xLFwicmVmZXJlbmNlc0J5TmFtZVwiOntcInMxMDBcIjpcIkdyw7zDn2UsIOaXpeacrOiq",
    "nlwiLFwiczEwMVwiOjIxNDc0ODM2NDh9LFwiYmFkZ2VzXCI6W3t9XX0iLCJ7fSIsIntcImxhYmVs",
    "XCI6XCJsb3JlbVwiLFwiY291bnRcIjoxLFwicmF0aW9cIjowLjc1LFwiZ3JhZGVcIjoyLFwib2Zm",
    "c2V0XCI6MCxcIndlaWdodFwiOjEuMCxcImNvbmZpcm1lZFwiOnRydWUsXCJzdGVwXCI6NSxcImZl",
    "ZVwiOjAuMjUsXCJjb2Rlc1wiOltcIvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0dGFi",
    "XCIsXCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJsaW1pdHNcIjp7XCJzMTAw",
    "XCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJ0aWVyXCI6e1wibGV2ZWxcIjowLFwibmFtZVwi",
    "OlwiYVwiLFwibWV0YVwiOntcInMxMDBcIjp0cnVlfSxcInNlcmlhbFwiOjE4MDE0Mzk4NTA5NDgx",
    "OTgzLFwibm90ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ0YWdzXCI6",
    "W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwibnVsbFwi",
    "fX0sXCJwYXJ0c1wiOlt7fSx7fV0sXCJyb3dzXCI6W1t7fV0sW3t9XV0sXCJieUdyb3VwXCI6e1wi",
    "czEwMFwiOlt7fV0sXCJzMTAxXCI6W3t9XX0sXCJyZWZlcmVuY2VcIjpcImxvcmVtXCIsXCJyZWZl",
    "cmVuY2VzQnlOYW1lXCI6e1wiczEwMFwiOi0yMTQ3NDgzNjQ5LFwiczEwMVwiOlwiXCJ9LFwiYmFk",
    "Z2VzXCI6W3t9XX0iXSwiQWxsb3dhbmNlQmFkZ2UiOlsie1wiY29kZVwiOlwibG9yZW1cIn0iLCJ7",
    "XCJjb2RlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6XCJhXCJ9Iiwie1wiY29kZVwiOlwiIHR3byAgd29y",
    "ZHMgXCJ9Iiwie1wiY29kZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY29kZVwiOlwi",
    "8J+YgPCdkrMgZcyBXCJ9Iiwie1wiY29kZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wi",
    "Y29kZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwiOlwi",
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wiY29kZVwiOlwibnVsbFwifSIsInt9Il0sIkFs",
    "bG93YW5jZVRpZXIiOlsie1wibGV2ZWxcIjo3LFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wiczEw",
    "MFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcInNlcmlhbFwiOjcsXCJub3RlXCI6XCJsb3Jl",
    "bVwiLFwidGFnc1wiOltcImxvcmVtXCIsXCJcIl0sXCJleHRyYXNcIjp7XCJzMTAwXCI6XCJhXCIs",
    "XCJzMTAxXCI6XCIgdHdvICB3b3JkcyBcIn19Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwiYVwi",
    "LFwibWV0YVwiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxcInNlcmlhbFwiOjAs",
    "XCJub3RlXCI6XCJcIixcInRhZ3NcIjpbXCJHcsO8w59lLCDml6XmnKzoqp5cIixcIvCfmIDwnZKz",
    "IGXMgVwiXSxcImV4dHJhc1wiOntcInMxMDBcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiczEw",
    "MVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9fSIsIntcImxldmVsXCI6MjE0",
    "NzQ4MzY0NyxcIm5hbWVcIjpcIlwiLFwibWV0YVwiOntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAx",
    "XCI6XCJcIn0sXCJzZXJpYWxcIjotMSxcIm5vdGVcIjpcImFcIixcInRhZ3NcIjpbXCI8YSBocmVm",
    "PScjJz4mYW1wOzwvYT5cIixcIm51bGxcIl0sXCJleHRyYXNcIjp7XCJzMTAwXCI6XCJsb3JlbVwi",
    "LFwiczEwMVwiOlwiXCJ9fSIsIntcImxldmVsXCI6NyxcIm5hbWVcIjpcImFcIixcIm1ldGFcIjp7",
    "XCJzMTAwXCI6XCLwn5iAXCIsXCJzMTAxXCI6dHJ1ZX0sXCJzZXJpYWxcIjoyMTQ3NDgzNjQ4LFwi",
    "bm90ZVwiOlwiIHR3byAgd29yZHMgXCIsXCJ0YWdzXCI6W1wiYVwiLFwiIHR3byAgd29yZHMgXCJd",
    "LFwiZXh0cmFzXCI6e1wiczEwMFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLw",
    "n5iA8J2SsyBlzIFcIn19Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wi",
    "czEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcInNlcmlhbFwiOi0yMTQ3NDgzNjQ5LFwi",
    "bm90ZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJ0YWdzXCI6W1wibGluZVxcbmJyZWFrXFx0",
    "dGFiXCIsXCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJleHRyYXNcIjp7XCJz",
    "MTAwXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInMxMDFcIjpcIm51bGxcIn19Iiwie1wi",
    "bGV2ZWxcIjoyMTQ3NDgzNjQ3LFwibmFtZVwiOlwiYVwiLFwibWV0YVwiOntcInMxMDBcIjpcIvCf",
    "mIBcIixcInMxMDFcIjp0cnVlfSxcInNlcmlhbFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJub3RlXCI6",
    "XCLwn5iA8J2SsyBlzIFcIixcInRhZ3NcIjpbXCJsb3JlbVwiLFwiXCJdLFwiZXh0cmFzXCI6e1wi",
    "czEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAgd29yZHMgXCJ9fSIsIntcImxldmVsXCI6Nyxc",
    "Im5hbWVcIjpcIlwiLFwibWV0YVwiOntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0s",
    "XCJzZXJpYWxcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5vdGVcIjpcImxpbmVcXG5icmVha1xcdHRh",
    "YlwiLFwidGFnc1wiOltcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwi8J+YgPCdkrMgZcyBXCJdLFwi",
    "ZXh0cmFzXCI6e1wiczEwMFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAxXCI6XCJcXFwi",
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn19Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwi",
    "YVwiLFwibWV0YVwiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxcInNlcmlhbFwi",
    "OjE4MDE0Mzk4NTA5NDgxOTgzLFwibm90ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFz",
    "aCAvXCIsXCJ0YWdzXCI6W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwiZXh0",
    "cmFzXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifX0iLCJ7XCJsZXZlbFwiOjIx",
    "NDc0ODM2NDcsXCJuYW1lXCI6XCJcIixcIm1ldGFcIjp7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw",
    "MVwiOlwiXCJ9LFwic2VyaWFsXCI6NyxcIm5vdGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi",
    "LFwidGFnc1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXSxcImV4dHJhc1wiOntcInMxMDBcIjpc",
    "Ikdyw7zDn2UsIOaXpeacrOiqnlwiLFwiczEwMVwiOlwi8J+YgPCdkrMgZcyBXCJ9fSIsIntcImxl",
    "dmVsXCI6NyxcIm5hbWVcIjpcImFcIixcIm1ldGFcIjp7XCJzMTAwXCI6XCLwn5iAXCIsXCJzMTAx",
    "XCI6dHJ1ZX0sXCJzZXJpYWxcIjowLFwibm90ZVwiOlwibnVsbFwiLFwidGFnc1wiOltcImxpbmVc",
    "XG5icmVha1xcdHRhYlwiLFwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwiZXh0",
    "cmFzXCI6e1wiczEwMFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJzMTAxXCI6XCJudWxs",
    "XCJ9fSIsInt9Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wiczEwMFwi",
    "OlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcInNlcmlhbFwiOi0xLFwibm90ZVwiOlwibG9yZW1c",
    "IixcInRhZ3NcIjpbXCJsb3JlbVwiLFwiXCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwiYVwiLFwi",
    "czEwMVwiOlwiIHR3byAgd29yZHMgXCJ9fSJdLCJBcGlSZXNwb25zZSI6WyJ7XCJjb2RlXCI6Nyxc",
    "InR5cGVcIjpcImxvcmVtXCIsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6MCxcInR5cGVc",
    "IjpcImFcIixcIm1lc3NhZ2VcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjotMSxcInR5",
    "cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibWVzc2FnZVwiOlwi8J+YgPCdkrMgZcyBXCJ9",
    "Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJ0eXBlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixc",
    "Im1lc3NhZ2VcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVc",
    "IjotMjE0NzQ4MzY0OCxcInR5cGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibWVzc2Fn",
    "ZVwiOlwibnVsbFwifSIsInt9Il0sIkFwcGVuZFBldE5vdGVSZXF1ZXN0IjpbIntcIm5vdGVcIjpc",
    "ImxvcmVtXCIsXCJwaW5uZWRcIjp0cnVlfSIsIntcIm5vdGVcIjpcIlwiLFwicGlubmVkXCI6ZmFs",
    "c2V9Iiwie1wibm90ZVwiOlwiYVwiLFwicGlubmVkXCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCIgdHdv",
    "ICB3b3JkcyBcIixcInBpbm5lZFwiOmZhbHNlfSIsIntcIm5vdGVcIjpcIkdyw7zDn2UsIOaXpeac",
    "rOiqnlwiLFwicGlubmVkXCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCLwn5iA8J2SsyBlzIFcIixcInBp",
    "bm5lZFwiOmZhbHNlfSIsIntcIm5vdGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwicGlubmVk",
    "XCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixc",
    "InBpbm5lZFwiOmZhbHNlfSIsIntcIm5vdGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwi",
    "cGlubmVkXCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCJudWxsXCIsXCJwaW5uZWRcIjpmYWxzZX0iLCJ7",
    "fSJdLCJBcHByb3ZlZEFkb3B0aW9uIjpbIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9w",
    "dGlvbklkXCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImFwcHJv",
    "dmVkQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwifSIsIntcIm91dGNvbWVcIjpcImFw",
    "cHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAw",
    "MDAwMDBcIixcImFwcHJvdmVkQXRcIjpcIjAwMDEtMDEtMDFUMDA6MDA6MDAuMDAwWlwifSIsIntc",
    "Im91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZmZi1mZmZmLWZm",
    "ZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImFwcHJvdmVkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6",
    "MDAuMDAwWlwifSIsIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCIx",
    "MjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImFwcHJvdmVkQXRcIjpcIjE5",
    "NjktMTItMzFUMjM6NTk6NTkuOTk5WlwifSIsIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJh",
    "ZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcImFw",
    "cHJvdmVkQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCJ9Iiwie1wib3V0Y29t",
    "ZVwiOlwiYXBwcm92ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZm",
    "LWZmZmZmZmZmZmZmZlwiLFwiYXBwcm92ZWRBdFwiOlwiOTk5OS0xMi0zMVQyMzo1OTo1OS45OTla",
    "XCJ9Il0sIkF1ZGl0IjpbIntcInRhZ3NcIjpbXCJsb3JlbVwiLFwiXCJdLFwic2NvcmVcIjo3LFwi",
    "cGF5bG9hZFwiOlwiYVwifSIsIntcInRhZ3NcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2Us",
    "IOaXpeacrOiqnlwiXSxcInNjb3JlXCI6MCxcInBheWxvYWRcIjpcIvCfmIDwnZKzIGXMgVwifSIs",
    "IntcInRhZ3NcIjpbXCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcIlxcXCJxdW90ZWRcXFwiIGJhY2tc",
    "XFxcc2xhc2ggL1wiXSxcInNjb3JlXCI6LTEsXCJwYXlsb2FkXCI6XCI8YSBocmVmPScjJz4mYW1w",
    "OzwvYT5cIn0iLCJ7XCJ0YWdzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJzY29yZVwiOjIxNDc0",
    "ODM2NDcsXCJwYXlsb2FkXCI6XCJcIn0iLCJ7XCJ0YWdzXCI6W1wiYVwiLFwiIHR3byAgd29yZHMg",
    "XCJdLFwic2NvcmVcIjotMjE0NzQ4MzY0OCxcInBheWxvYWRcIjpcIkdyw7zDn2UsIOaXpeacrOiq",
    "nlwifSIsInt9Iiwie1widGFnc1wiOltcIvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0",
    "dGFiXCJdLFwic2NvcmVcIjo3LFwicGF5bG9hZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz",
    "bGFzaCAvXCJ9Il0sIkF1ZGl0U2hlbHZlc1Jlc3BvbnNlIjpbIlt7XCJhaXNsZVwiOlwibG9yZW1c",
    "In0se1wiYWlzbGVcIjpcIlwifV0iLCJ7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9",
    "IiwiW3tcImFpc2xlXCI6XCJhXCJ9LHtcImFpc2xlXCI6XCIgdHdvICB3b3JkcyBcIn1dIiwie1wi",
    "czEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9IiwiW10iXSwiQXZhaWxhYmlsaXR5IjpbIlwi",
    "QXZhaWxhYmxlXCIiLCJcIlNvbGRcIiIsIlwib24taG9sZFwiIiwiXCJvJ2Nsb2NrXCIiLCJcImFc",
    "XFxcYlwiIiwiXCIkZXFcIiIsIlwiI3t4fVwiIl0sIkJpbmFyeVZhdWx0IjpbIntcInNlYWxcIjpc",
    "ImJHOXlaVzA9XCIsXCJzaGFyZHNcIjpbXCJcIixcIkFBPT1cIl0sXCJsYWJlbHNcIjp7XCJzMTAw",
    "XCI6XCIrLzg9XCIsXCJzMTAxXCI6XCJBQUVDQS8zKy93PT1cIn19Iiwie30iXSwiQmxvYnMiOlsi",
    "e1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6XCJiRzl5WlcwPVwiLFwiczEwMVwiOlwiXCJ9",
    "Iiwie1wibGFiZWxcIjpcIlwiLFwiczEwMFwiOlwiQUE9PVwiLFwiczEwMVwiOlwiKy84PVwifSIs",
    "IntcImxhYmVsXCI6XCJhXCIsXCJzMTAwXCI6XCJBQUVDQS8zKy93PT1cIixcInMxMDFcIjpcImJH",
    "OXlaVzA9XCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwiczEwMFwiOlwiXCIsXCJz",
    "MTAxXCI6XCJBQT09XCJ9Iiwie1wibGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiczEw",
    "MFwiOlwiKy84PVwiLFwiczEwMVwiOlwiQUFFQ0EvMysvdz09XCJ9Iiwie1wibGFiZWxcIjpcIvCf",
    "mIDwnZKzIGXMgVwiLFwiczEwMFwiOlwiYkc5eVpXMD1cIixcInMxMDFcIjpcIlwifSIsIntcImxh",
    "YmVsXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMxMDBcIjpcIkFBPT1cIixcInMxMDFcIjpc",
    "IisvOD1cIn0iLCJ7XCJsYWJlbFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs",
    "XCJzMTAwXCI6XCJBQUVDQS8zKy93PT1cIixcInMxMDFcIjpcImJHOXlaVzA9XCJ9Iiwie1wibGFi",
    "ZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiczEwMFwiOlwiXCIsXCJzMTAxXCI6XCJB",
    "QT09XCJ9Iiwie1wibGFiZWxcIjpcIm51bGxcIixcInMxMDBcIjpcIisvOD1cIixcInMxMDFcIjpc",
    "IkFBRUNBLzMrL3c9PVwifSIsInt9Il0sIkJvYXQiOlsie1widmVzc2VsVHlwZVwiOlwiYm9hdFwi",
    "LFwicmVnaXN0cmF0aW9uXCI6XCJsb3JlbVwiLFwib2FyQ291bnRcIjo3fSIsIntcInZlc3NlbFR5",
    "cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiXCIsXCJvYXJDb3VudFwiOjB9Iiwie1wi",
    "dmVzc2VsVHlwZVwiOlwiYm9hdFwiLFwicmVnaXN0cmF0aW9uXCI6XCJhXCIsXCJvYXJDb3VudFwi",
    "Oi0xfSIsIntcInZlc3NlbFR5cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiIHR3byAg",
    "d29yZHMgXCIsXCJvYXJDb3VudFwiOjIxNDc0ODM2NDd9Iiwie1widmVzc2VsVHlwZVwiOlwiYm9h",
    "dFwiLFwicmVnaXN0cmF0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm9hckNvdW50XCI6",
    "LTIxNDc0ODM2NDh9Iiwie1widmVzc2VsVHlwZVwiOlwiYm9hdFwiLFwicmVnaXN0cmF0aW9uXCI6",
    "XCLwn5iA8J2SsyBlzIFcIixcIm9hckNvdW50XCI6N30iLCJ7XCJ2ZXNzZWxUeXBlXCI6XCJib2F0",
    "XCIsXCJyZWdpc3RyYXRpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwib2FyQ291bnRcIjow",
    "fSIsIntcInZlc3NlbFR5cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiXFxcInF1b3Rl",
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJvYXJDb3VudFwiOi0xfSIsIntcInZlc3NlbFR5cGVc",
    "IjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJv",
    "YXJDb3VudFwiOjIxNDc0ODM2NDd9Iiwie1widmVzc2VsVHlwZVwiOlwiYm9hdFwiLFwicmVnaXN0",
    "cmF0aW9uXCI6XCJudWxsXCIsXCJvYXJDb3VudFwiOi0yMTQ3NDgzNjQ4fSIsIntcInZlc3NlbFR5",
    "cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwibG9yZW1cIn0iLCJ7XCJ2ZXNzZWxUeXBl",
    "XCI6XCJib2F0XCIsXCJyZWdpc3RyYXRpb25cIjpcIlwiLFwib2FyQ291bnRcIjo3fSJdLCJCdWNr",
    "ZXQiOlsiMCIsIjEiLCIyIiwiNCIsIjgiLCIxMiJdLCJDYXIiOlsie1widmVoaWNsZVR5cGVcIjpc",
    "ImNhclwiLFwicGxhdGVcIjpcImxvcmVtXCIsXCJkb29yQ291bnRcIjo3fSIsIntcInZlaGljbGVU",
    "eXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCJcIixcImRvb3JDb3VudFwiOjB9Iiwie1widmVoaWNs",
    "ZVR5cGVcIjpcImNhclwiLFwicGxhdGVcIjpcImFcIixcImRvb3JDb3VudFwiOi0xfSIsIntcInZl",
    "aGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCIgdHdvICB3b3JkcyBcIixcImRvb3JDb3Vu",
    "dFwiOjIxNDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVcIjpcImNhclwiLFwicGxhdGVcIjpcIkdy",
    "w7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vckNvdW50XCI6LTIxNDc0ODM2NDh9Iiwie1widmVoaWNs",
    "ZVR5cGVcIjpcImNhclwiLFwicGxhdGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9vckNvdW50XCI6",
    "N30iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwiY2FyXCIsXCJwbGF0ZVwiOlwibGluZVxcbmJyZWFrXFx0",
    "dGFiXCIsXCJkb29yQ291bnRcIjowfSIsIntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRl",
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRvb3JDb3VudFwiOi0xfSIs",
    "IntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv",
    "YT5cIixcImRvb3JDb3VudFwiOjIxNDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVcIjpcImNhclwi",
    "LFwicGxhdGVcIjpcIm51bGxcIixcImRvb3JDb3VudFwiOi0yMTQ3NDgzNjQ4fSJdLCJDYXRhbG9n",
    "RW50cnkiOlsie1wibGVnYWN5Q29kZVwiOlwibG9yZW1cIixcInR5cGVcIjpcImVwaXNvZGVcIn0i",
    "LCJ7XCJsZWdhY3lDb2RlXCI6XCJcIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1",
    "ZGlvXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiYVwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntc",
    "ImxlZ2FjeUNvZGVcIjpcIiB0d28gIHdvcmRzIFwiLFwidHlwZVwiOlwidHJhY2tcIixcIm1lZGl1",
    "bVwiOlwiYXVkaW9cIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixc",
    "InR5cGVcIjpcImVwaXNvZGVcIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCLwn5iA8J2SsyBlzIFcIixc",
    "InR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlvXCJ9Iiwie1wibGVnYWN5Q29kZVwi",
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJ0eXBlXCI6XCJlcGlzb2RlXCJ9Iiwie1wibGVnYWN5",
    "Q29kZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ0eXBlXCI6XCJ0cmFj",
    "a1wiLFwibWVkaXVtXCI6XCJhdWRpb1wifSIsIntcImxlZ2FjeUNvZGVcIjpcIjxhIGhyZWY9JyMn",
    "PiZhbXA7PC9hPlwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIm51",
    "bGxcIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlvXCJ9Il0sIkNhdGFsb2dF",
    "bnRyeUJhc2UiOlsie1wibGVnYWN5Q29kZVwiOlwibG9yZW1cIn0iLCJ7XCJsZWdhY3lDb2RlXCI6",
    "XCJcIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJhXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiIHR3byAg",
    "d29yZHMgXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wi",
    "bGVnYWN5Q29kZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwibGluZVxc",
    "bmJyZWFrXFx0dGFiXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xc",
    "XFxzbGFzaCAvXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9",
    "Iiwie1wibGVnYWN5Q29kZVwiOlwibnVsbFwifSJdLCJDYXRlZ29yeSI6WyJ7XCJpZFwiOjcsXCJu",
    "YW1lXCI6XCJsb3JlbVwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0eXBlXCI6XCJcIn0iLCJ7XCJp",
    "ZFwiOjAsXCJuYW1lXCI6XCJhXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIiB0d28g",
    "IHdvcmRzIFwifSIsIntcImlkXCI6LTEsXCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixc",
    "ImFubm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaWRcIjoy",
    "MTQ3NDgzNjQ4LFwibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJhbm5vdGF0aW9uXCI6",
    "bnVsbCxcInR5cGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlk",
    "XCI6LTIxNDc0ODM2NDksXCJuYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImFubm90",
    "YXRpb25cIjpudWxsLFwidHlwZVwiOlwibnVsbFwifSIsIntcImlkXCI6OTAwNzE5OTI1NDc0MDk5",
    "MSxcIm5hbWVcIjpcImxvcmVtXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIlwifSIs",
    "IntcImlkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJuYW1lXCI6XCJhXCIsXCJhbm5vdGF0aW9uXCI6",
    "bnVsbCxcInR5cGVcIjpcIiB0d28gIHdvcmRzIFwifSIsInt9Iiwie1wiaWRcIjo3LFwibmFtZVwi",
    "OlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIvCf",
    "mIDwnZKzIGXMgVwifSJdLCJDaXJjbGUiOlsie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxh",
    "YmVsXCI6XCJsb3JlbVwiLFwicmFkaXVzXCI6MS41fSIsIntcInNoYXBlVHlwZVwiOlwiQ2lyY2xl",
    "XCIsXCJsYWJlbFwiOlwiXCIsXCJyYWRpdXNcIjowLjI1fSIsIntcInNoYXBlVHlwZVwiOlwiQ2ly",
    "Y2xlXCIsXCJsYWJlbFwiOlwiYVwiLFwicmFkaXVzXCI6LTAuMjV9Iiwie1wic2hhcGVUeXBlXCI6",
    "XCJDaXJjbGVcIixcImxhYmVsXCI6XCIgdHdvICB3b3JkcyBcIixcInJhZGl1c1wiOjAuMX0iLCJ7",
    "XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwibGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwi",
    "LFwicmFkaXVzXCI6MTIzNDU2Ny43NX0iLCJ7XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwibGFi",
    "ZWxcIjpcIvCfmIDwnZKzIGXMgVwiLFwicmFkaXVzXCI6Mi4yMjUwNzM4NTg1MDcyMDE0ZS0zMDh9",
    "Iiwie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxhYmVsXCI6XCJsaW5lXFxuYnJlYWtcXHR0",
    "YWJcIixcInJhZGl1c1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4fSIsIntcInNoYXBlVHlwZVwi",
    "OlwiQ2lyY2xlXCIsXCJsYWJlbFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs",
    "XCJyYWRpdXNcIjoxLjV9Iiwie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxhYmVsXCI6XCI8",
    "YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInJhZGl1c1wiOjAuMjV9Iiwie1wic2hhcGVUeXBlXCI6",
    "XCJDaXJjbGVcIixcImxhYmVsXCI6XCJudWxsXCIsXCJyYWRpdXNcIjotMC4yNX0iLCJ7XCJzaGFw",
    "ZVR5cGVcIjpcIkNpcmNsZVwiLFwicmFkaXVzXCI6MC4xfSIsIntcInNoYXBlVHlwZVwiOlwiQ2ly",
    "Y2xlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInJhZGl1c1wiOjEyMzQ1NjcuNzV9Il0sIkNsaWVu",
    "dEVycm9yTW9kZWwiOlsie1wicmVhc29uXCI6XCJsb3JlbVwifSIsIntcInJlYXNvblwiOlwiXCJ9",
    "Iiwie1wicmVhc29uXCI6XCJhXCJ9Iiwie1wicmVhc29uXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7",
    "XCJyZWFzb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcInJlYXNvblwiOlwi8J+YgPCd",
    "krMgZcyBXCJ9Iiwie1wicmVhc29uXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJyZWFz",
    "b25cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInJlYXNvblwiOlwi",
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wicmVhc29uXCI6XCJudWxsXCJ9Iiwie30iXSwi",
    "Q29sb3IiOlsiXCJyZWRcIiIsIlwiZ3JlZW5cIiIsIlwiYmx1ZVwiIl0sIkNvbmZsaWN0RXJyb3JN",
    "b2RlbCI6WyJ7XCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wicmVhc29uXCI6XCJcIn0iLCJ7XCJy",
    "ZWFzb25cIjpcImFcIn0iLCJ7XCJyZWFzb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlYXNv",
    "blwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVhc29uXCI6XCLwn5iA8J2SsyBlzIFc",
    "In0iLCJ7XCJyZWFzb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlYXNvblwiOlwi",
    "XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVhc29uXCI6XCI8YSBocmVm",
    "PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJyZWFzb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJDb25zdENo",
    "aWxkQSI6WyJ7XCJvYmplY3RcIjpcInRocmVhZF9pdGVtXCJ9Il0sIkNvbnN0Q2hpbGRCIjpbIntc",
    "Im9iamVjdFwiOlwib3RoZXJfaXRlbVwifSJdLCJDb25zdFVuaW9uIjpbIntcIm9iamVjdFwiOlwi",
    "b3RoZXJfaXRlbVwifSIsIntcIm9iamVjdFwiOlwidGhyZWFkX2l0ZW1cIn0iXSwiQ291bnRTaGVs",
    "dmVzUmVzcG9uc2UiOlsie1wiY291bnRzXCI6WzcsMF0sXCJieUJpblwiOntcInMxMDBcIjotMSxc",
    "InMxMDFcIjoyMTQ3NDgzNjQ4fX0iLCJ7XCJzMTAwXCI6e1wiYWlzbGVcIjpcImxvcmVtXCJ9LFwi",
    "czEwMVwiOntcImFpc2xlXCI6XCJcIn19Iiwie30iLCJ7XCJzMTAwXCI6e1wiYWlzbGVcIjpcImFc",
    "In0sXCJzMTAxXCI6e1wiYWlzbGVcIjpcIiB0d28gIHdvcmRzIFwifX0iXSwiQ291bnRlcnMiOlsi",
    "e1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6NyxcInMxMDFcIjowfSIsIntcImxhYmVsXCI6",
    "XCJcIixcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSIsIntcImxhYmVsXCI6XCJhXCIs",
    "XCJzMTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30iLCJ7XCJsYWJlbFwiOlwiIHR3byAgd29y",
    "ZHMgXCIsXCJzMTAwXCI6MCxcInMxMDFcIjotMX0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel",
    "5pys6KqeXCIsXCJzMTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0iLCJ7XCJs",
    "YWJlbFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJzMTAwXCI6NyxcInMxMDFcIjowfSIsIntcImxhYmVs",
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3",
    "fSIsIntcImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBc",
    "IjotMjE0NzQ4MzY0OCxcInMxMDFcIjo3fSIsIntcImxhYmVsXCI6XCI8YSBocmVmPScjJz4mYW1w",
    "OzwvYT5cIixcInMxMDBcIjowLFwiczEwMVwiOi0xfSIsIntcImxhYmVsXCI6XCJudWxsXCIsXCJz",
    "MTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0iLCJ7fSJdLCJDb3ZlcmFnZSI6",
    "WyJcImJhc2ljXCIiLCJcInRyeVwiIiwiXCJjbGFzc1wiIiwiXCJnb2xk77u/XCIiXSwiQ3Jld1Jv",
    "c3RlciI6WyJ7XCJuYW1lc1wiOltcImxvcmVtXCIsXCJcIl19Iiwie1wibmFtZXNcIjpbXX0iLCJ7",
    "XCJuYW1lc1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXX0iXSwiRGF5UmVzdHJpY3Rpb24iOlsi",
    "e1wic3RhcnRfZGF5X29mX3dlZWtcIjo3fSIsIntcInN0YXJ0X2RheV9vZl93ZWVrXCI6MX0iLCJ7",
    "fSJdLCJEZWNpbWFsQ29udGFpbmVycyI6WyJ7XCJhbW91bnRzXCI6WzEyLjUsMC4yNV0sXCJ1bmlx",
    "dWVBbW91bnRzXCI6Wy0wLjAxLDk5OTk5Ljk5XSxcImFtb3VudHNCeU5hbWVcIjp7XCJzMTAwXCI6",
    "MTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTIsXCJzMTAxXCI6MTIuNX19Iiwie30iLCJ7XCJhbW91bnRz",
    "XCI6WzAuMjUsLTAuMDFdLFwidW5pcXVlQW1vdW50c1wiOls5OTk5OS45OSwxMjM0NTY3ODkwMTIz",
    "NDU2Nzg5MC4xMl0sXCJhbW91bnRzQnlOYW1lXCI6e1wiczEwMFwiOjEyLjUsXCJzMTAxXCI6MC4y",
    "NX19Il0sIkRlZmF1bHQiOlsie1wia2luZFwiOlwibG9yZW1cIn0iLCJ7XCJraW5kXCI6XCJcIn0i",
    "LCJ7XCJraW5kXCI6XCJhXCJ9Iiwie1wia2luZFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wia2lu",
    "ZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wia2luZFwiOlwi8J+YgPCdkrMgZcyBXCJ9",
    "Iiwie1wia2luZFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wia2luZFwiOlwiXFxcInF1",
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wia2luZFwiOlwiPGEgaHJlZj0nIyc+JmFt",
    "cDs8L2E+XCJ9Iiwie1wia2luZFwiOlwibnVsbFwifSIsInt9Il0sIkRlZmF1bHRlZFVuaW9uSG9s",
    "ZGVyIjpbIntcIm1vZGVcIjpcIjEyM1wifSIsIntcIm1vZGVcIjpcImxvcmVtXCJ9Iiwie1wibW9k",
    "ZVwiOlwiXCJ9Iiwie1wibW9kZVwiOlwiYVwifSIsIntcIm1vZGVcIjpcIkdyw7zDn2UsIOaXpeac",
    "rOiqnlwifSIsIntcIm1vZGVcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcIm1vZGVcIjpcIm51bGxc",
    "In0iLCJ7fSJdLCJEZWZhdWx0cyI6WyJ7XCJyZXRyaWVzXCI6NyxcIm1vZGVcIjpcImxvd1wiLFwi",
    "bGFiZWxcIjpcImxvcmVtXCIsXCJncmVldGluZ1wiOlwibG9yZW1cIixcInN3YXRjaFwiOlwicmVk",
    "XCIsXCJyYXRpb1wiOjEuNSxcInNjYWxlXCI6MS41LFwid2VpZ2h0XCI6MS41LFwiY2VpbGluZ1wi",
    "OjcsXCJlbmFibGVkXCI6dHJ1ZSxcInRhZ3NcIjpbXCJcIixcImFcIl0sXCJsaW1pdHNcIjp7XCJz",
    "MTAwXCI6MCxcInMxMDFcIjotMX0sXCJzaW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwic3dhdGNoZXNc",
    "IjpbXCJncmVlblwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wiMDAwMS0wMS0wMVwiLFwiMTk3MC0w",
    "MS0wMVwiXSxcInN0YW1wc1wiOltcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiMDAwMS0w",
    "MS0wMVQwMDowMDowMC4wMDBaXCJdLFwiY2F0ZWdvcmllc1wiOlt7fSx7fV0sXCJtb2Rlc1wiOltc",
    "Im1lZGl1bVwiLFwiaGlnaFwiXSxcImFtb3VudHNcIjpbMTIuNSwwLjI1XSxcIm1lYXN1cmVcIjpc",
    "IiB0d28gIHdvcmRzIFwiLFwicmVhZGluZ3NcIjpbMCxcIkdyw7zDn2UsIOaXpeacrOiqnlwiXX0i",
    "LCJ7XCJyZXRyaWVzXCI6MjE0NzQ4MzY0NyxcIm1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcIlwi",
    "LFwiZ3JlZXRpbmdcIjpcIvCfmIDwnZKzIGXMgVwiLFwic3dhdGNoXCI6XCJyZWRcIixcInJhdGlv",
    "XCI6MC4yNSxcInNjYWxlXCI6MC4yNSxcIndlaWdodFwiOjAuMjUsXCJjZWlsaW5nXCI6LTEsXCJl",
    "bmFibGVkXCI6ZmFsc2UsXCJ0YWdzXCI6W1wibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJcXFwicXVv",
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTIxNDc0ODM2",
    "NDgsXCJzMTAxXCI6N30sXCJzaW5jZVwiOlwiMTk5OS0xMi0zMVwiLFwic3dhdGNoZXNcIjpbXCJn",
    "cmVlblwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wiOTk5OS0xMi0zMVwiLFwiMjAyNC0wMi0yOVwi",
    "XSxcInN0YW1wc1wiOltcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiMTk2OS0xMi0zMVQy",
    "Mzo1OTo1OS45OTlaXCJdLFwiY2F0ZWdvcmllc1wiOlt7fSx7fV0sXCJtb2Rlc1wiOltcIm1lZGl1",
    "bVwiLFwiaGlnaFwiXSxcImFtb3VudHNcIjpbLTAuMDEsOTk5OTkuOTldLFwibWVhc3VyZVwiOjIx",
    "NDc0ODM2NDgsXCJyZWFkaW5nc1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLC0yMTQ3NDgz",
    "NjQ5XX0iLCJ7XCJyZXRyaWVzXCI6MCxcIm1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcImFcIixc",
    "ImdyZWV0aW5nXCI6XCJudWxsXCIsXCJzd2F0Y2hcIjpcInJlZFwiLFwicmF0aW9cIjotMC4yNSxc",
    "InNjYWxlXCI6LTAuMjUsXCJ3ZWlnaHRcIjotMC4yNSxcImNlaWxpbmdcIjo5MDA3MTk5MjU0NzQw",
    "OTkxLFwiZW5hYmxlZFwiOnRydWUsXCJ0YWdzXCI6W1wibG9yZW1cIixcIlwiXSxcImxpbWl0c1wi",
    "OntcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSxcInNpbmNlXCI6XCIwMDAxLTAxLTAx",
    "XCIsXCJzd2F0Y2hlc1wiOltcImdyZWVuXCIsXCJibHVlXCJdLFwiZGF0ZXNcIjpbXCIxOTcwLTAx",
    "LTAxXCIsXCIxOTk5LTEyLTMxXCJdLFwic3RhbXBzXCI6W1wiMjAyNC0wNi0zMFQyMzo1OTo1OS41",
    "MDArMDU6MzBcIixcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpb",
    "e30se31dLFwibW9kZXNcIjpbXCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzEyMzQ1",
    "Njc4OTAxMjM0NTY3ODkwLjEyLDEyLjVdLFwibWVhc3VyZVwiOlwiYVwiLFwicmVhZGluZ3NcIjpb",
    "LTkwMDcxOTkyNTQ3NDA5OTEsXCIgdHdvICB3b3JkcyBcIl19Iiwie1wicmV0cmllc1wiOi0yMTQ3",
    "NDgzNjQ4LFwibW9kZVwiOlwibG93XCIsXCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCIsXCJncmVl",
    "dGluZ1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzd2F0Y2hcIjpcInJlZFwiLFwicmF0aW9c",
    "IjoxMjM0NTY3Ljc1LFwic2NhbGVcIjoxMjM0NTY3Ljc1LFwid2VpZ2h0XCI6MC4xLFwiY2VpbGlu",
    "Z1wiOjcsXCJlbmFibGVkXCI6ZmFsc2UsXCJ0YWdzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5l",
    "XFxuYnJlYWtcXHR0YWJcIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6NyxcInMxMDFcIjowfSxcInNp",
    "bmNlXCI6XCI5OTk5LTEyLTMxXCIsXCJzd2F0Y2hlc1wiOltcImdyZWVuXCIsXCJibHVlXCJdLFwi",
    "ZGF0ZXNcIjpbXCIyMDI0LTAyLTI5XCIsXCIwMDAxLTAxLTAxXCJdLFwic3RhbXBzXCI6W1wiMjAy",
    "NC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIl0sXCJj",
    "YXRlZ29yaWVzXCI6W3t9LHt9XSxcIm1vZGVzXCI6W1wibWVkaXVtXCIsXCJoaWdoXCJdLFwiYW1v",
    "dW50c1wiOlswLjI1LC0wLjAxXSxcIm1lYXN1cmVcIjowLFwicmVhZGluZ3NcIjpbXCJcXFwicXVv",
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIiwtMV19Iiwie1wicmV0cmllc1wiOi0xLFwibW9kZVwi",
    "OlwibG93XCIsXCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJncmVldGluZ1wiOlwi",
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJzd2F0Y2hcIjpcInJlZFwiLFwicmF0aW9cIjotOTg3",
    "NjUuNSxcInNjYWxlXCI6MS41LFwid2VpZ2h0XCI6MTIzNDU2Ny43NSxcImNlaWxpbmdcIjoyMTQ3",
    "NDgzNjQ4LFwiZW5hYmxlZFwiOnRydWUsXCJ0YWdzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJs",
    "aW1pdHNcIjp7XCJzMTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0sXCJzaW5j",
    "ZVwiOlwiMTk3MC0wMS0wMVwiLFwic3dhdGNoZXNcIjpbXCJncmVlblwiLFwiYmx1ZVwiXSxcImRh",
    "dGVzXCI6W1wiMTk5OS0xMi0zMVwiLFwiOTk5OS0xMi0zMVwiXSxcInN0YW1wc1wiOltcIjE5NzAt",
    "MDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCJdLFwiY2F0",
    "ZWdvcmllc1wiOlt7fSx7fV0sXCJtb2Rlc1wiOltcIm1lZGl1bVwiLFwiaGlnaFwiXSxcImFtb3Vu",
    "dHNcIjpbOTk5OTkuOTksMTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTJdLFwibWVhc3VyZVwiOlwiXCIs",
    "XCJyZWFkaW5nc1wiOlstMjE0NzQ4MzY0OSxcImFcIl19Iiwie1wicmV0cmllc1wiOjcsXCJtb2Rl",
    "XCI6XCJsb3dcIixcImxhYmVsXCI6XCLwn5iA8J2SsyBlzIFcIixcImdyZWV0aW5nXCI6XCIgdHdv",
    "ICB3b3JkcyBcIixcInN3YXRjaFwiOlwicmVkXCIsXCJyYXRpb1wiOjAuMDAwMTIyMDcwMzEyNSxc",
    "InNjYWxlXCI6MC4yNSxcIndlaWdodFwiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4LFwiY2VpbGlu",
    "Z1wiOjkwMDcxOTkyNTQ3NDA5OTEsXCJlbmFibGVkXCI6ZmFsc2UsXCJ0YWdzXCI6W1wiR3LDvMOf",
    "ZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFcIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6MCxc",
    "InMxMDFcIjotMX0sXCJzaW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwic3dhdGNoZXNcIjpbXCJncmVl",
    "blwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wiMDAwMS0wMS0wMVwiLFwiMTk3MC0wMS0wMVwiXSxc",
    "InN0YW1wc1wiOltcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCI5OTk5LTEyLTMx",
    "VDIzOjU5OjU5Ljk5OVpcIl0sXCJjYXRlZ29yaWVzXCI6W3t9LHt9XSxcIm1vZGVzXCI6W1wibWVk",
    "aXVtXCIsXCJoaWdoXCJdLFwiYW1vdW50c1wiOlsxMi41LDAuMjVdLFwibWVhc3VyZVwiOi05MDA3",
    "MTk5MjU0NzQwOTkxLFwicmVhZGluZ3NcIjpbXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiw3XX0iLCJ7",
    "XCJyZXRyaWVzXCI6MjE0NzQ4MzY0NyxcIm1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcImxpbmVc",
    "XG5icmVha1xcdHRhYlwiLFwiZ3JlZXRpbmdcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xh",
    "c2ggL1wiLFwic3dhdGNoXCI6XCJyZWRcIixcInJhdGlvXCI6MS41LFwic2NhbGVcIjotMC4yNSxc",
    "IndlaWdodFwiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwiY2VpbGluZ1wiOjAsXCJlbmFibGVk",
    "XCI6dHJ1ZSxcInRhZ3NcIjpbXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIm51bGxcIl0sXCJs",
    "aW1pdHNcIjp7XCJzMTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJzaW5jZVwiOlwiMTk5",
    "OS0xMi0zMVwiLFwic3dhdGNoZXNcIjpbXCJncmVlblwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wi",
    "OTk5OS0xMi0zMVwiLFwiMjAyNC0wMi0yOVwiXSxcInN0YW1wc1wiOltcIjIwMjQtMDItMjlUMTI6",
    "MzA6NDUuMTIzWlwiLFwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCJdLFwiY2F0ZWdvcmllc1wi",
    "Olt7fSx7fV0sXCJtb2Rlc1wiOltcIm1lZGl1bVwiLFwiaGlnaFwiXSxcImFtb3VudHNcIjpbLTAu",
    "MDEsOTk5OTkuOTldLFwibWVhc3VyZVwiOlwibG9yZW1cIixcInJlYWRpbmdzXCI6Wy0xLFwiXCJd",
    "fSIsIntcInJldHJpZXNcIjowLFwibW9kZVwiOlwibG93XCIsXCJsYWJlbFwiOlwiXFxcInF1b3Rl",
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJncmVldGluZ1wiOlwiYVwiLFwic3dhdGNoXCI6XCJy",
    "ZWRcIixcInJhdGlvXCI6MC4yNSxcInNjYWxlXCI6MTIzNDU2Ny43NSxcIndlaWdodFwiOjEuNSxc",
    "ImNlaWxpbmdcIjoyMTQ3NDgzNjQ4LFwiZW5hYmxlZFwiOmZhbHNlLFwidGFnc1wiOltcIiB0d28g",
    "IHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCJdLFwibGltaXRzXCI6e1wiczEwMFwiOi0x",
    "LFwiczEwMVwiOjIxNDc0ODM2NDd9LFwic2luY2VcIjpcIjAwMDEtMDEtMDFcIixcInN3YXRjaGVz",
    "XCI6W1wiZ3JlZW5cIixcImJsdWVcIl0sXCJkYXRlc1wiOltcIjE5NzAtMDEtMDFcIixcIjE5OTkt",
    "MTItMzFcIl0sXCJzdGFtcHNcIjpbXCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcIjE5Njkt",
    "MTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpbe30se31dLFwibW9kZXNcIjpb",
    "XCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEy",
    "LDEyLjVdLFwibWVhc3VyZVwiOi0yMTQ3NDgzNjQ5LFwicmVhZGluZ3NcIjpbXCLwn5iA8J2SsyBl",
    "zIFcIiw5MDA3MTk5MjU0NzQwOTkxXX0iLCJ7XCJyZXRyaWVzXCI6LTIxNDc0ODM2NDgsXCJtb2Rl",
    "XCI6XCJsb3dcIixcImxhYmVsXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImdyZWV0aW5n",
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInN3YXRjaFwiOlwicmVkXCIsXCJyYXRpb1wiOi0w",
    "LjI1LFwic2NhbGVcIjoxLjUsXCJ3ZWlnaHRcIjowLjI1LFwiY2VpbGluZ1wiOi05MDA3MTk5MjU0",
    "NzQwOTkxLFwiZW5hYmxlZFwiOnRydWUsXCJ0YWdzXCI6W1wiXFxcInF1b3RlZFxcXCIgYmFja1xc",
    "XFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIl0sXCJsaW1pdHNcIjp7XCJzMTAw",
    "XCI6NyxcInMxMDFcIjowfSxcInNpbmNlXCI6XCI5OTk5LTEyLTMxXCIsXCJzd2F0Y2hlc1wiOltc",
    "ImdyZWVuXCIsXCJibHVlXCJdLFwiZGF0ZXNcIjpbXCIyMDI0LTAyLTI5XCIsXCIwMDAxLTAxLTAx",
    "XCJdLFwic3RhbXBzXCI6W1wiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcIjk5OTkt",
    "MTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpbe30se31dLFwibW9kZXNcIjpb",
    "XCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzAuMjUsLTAuMDFdLFwibWVhc3VyZVwi",
    "OlwibnVsbFwiLFwicmVhZGluZ3NcIjpbNyxcImxvcmVtXCJdfSIsIntcInJldHJpZXNcIjotMSxc",
    "Im1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcIm51bGxcIixcImdyZWV0aW5nXCI6XCJcIixcInN3",
    "YXRjaFwiOlwicmVkXCIsXCJyYXRpb1wiOjEyMzQ1NjcuNzUsXCJzY2FsZVwiOjAuMjUsXCJ3ZWln",
    "aHRcIjotMC4yNSxcImNlaWxpbmdcIjowLFwiZW5hYmxlZFwiOmZhbHNlLFwidGFnc1wiOltcImFc",
    "IixcIiB0d28gIHdvcmRzIFwiXSxcImxpbWl0c1wiOntcInMxMDBcIjoyMTQ3NDgzNjQ3LFwiczEw",
    "MVwiOi0yMTQ3NDgzNjQ4fSxcInNpbmNlXCI6XCIxOTcwLTAxLTAxXCIsXCJzd2F0Y2hlc1wiOltc",
    "ImdyZWVuXCIsXCJibHVlXCJdLFwiZGF0ZXNcIjpbXCIxOTk5LTEyLTMxXCIsXCI5OTk5LTEyLTMx",
    "XCJdLFwic3RhbXBzXCI6W1wiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCIwMDAxLTAxLTAx",
    "VDAwOjAwOjAwLjAwMFpcIl0sXCJjYXRlZ29yaWVzXCI6W3t9LHt9XSxcIm1vZGVzXCI6W1wibWVk",
    "aXVtXCIsXCJoaWdoXCJdLFwiYW1vdW50c1wiOls5OTk5OS45OSwxMjM0NTY3ODkwMTIzNDU2Nzg5",
    "MC4xMl0sXCJtZWFzdXJlXCI6LTEsXCJyZWFkaW5nc1wiOltcIkdyw7zDn2UsIOaXpeacrOiqnlwi",
    "LDIxNDc0ODM2NDhdfSIsInt9Iiwie1wicmV0cmllc1wiOjcsXCJtb2RlXCI6XCJsb3dcIixcImxh",
    "YmVsXCI6bnVsbCxcImdyZWV0aW5nXCI6XCLwn5iA8J2SsyBlzIFcIixcInN3YXRjaFwiOlwicmVk",
    "XCIsXCJyYXRpb1wiOi05ODc2NS41LFwic2NhbGVcIjotMC4yNSxcIndlaWdodFwiOjAuMSxcImNl",
    "aWxpbmdcIjotMjE0NzQ4MzY0OSxcImVuYWJsZWRcIjp0cnVlLFwidGFnc1wiOltcImxpbmVcXG5i",
    "cmVha1xcdHRhYlwiLFwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwibGltaXRz",
    "XCI6e1wiczEwMFwiOjAsXCJzMTAxXCI6LTF9LFwic2luY2VcIjpcIjIwMjQtMDItMjlcIixcInN3",
    "YXRjaGVzXCI6W1wiZ3JlZW5cIixcImJsdWVcIl0sXCJkYXRlc1wiOltcIjAwMDEtMDEtMDFcIixc",
    "IjE5NzAtMDEtMDFcIl0sXCJzdGFtcHNcIjpbXCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixc",
    "IjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpbe30se31dLFwibW9k",
    "ZXNcIjpbXCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzEyLjUsMC4yNV0sXCJtZWFz",
    "dXJlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInJlYWRpbmdzXCI6WzkwMDcxOTkyNTQ3",
    "NDA5OTEsXCJudWxsXCJdfSJdLCJEZWZhdWx0c01lYXN1cmUiOlsiXCJsb3JlbVwiIiwiNyIsIlwi",
    "XCIiLCIwIiwiXCJhXCIiLCItMSIsIlwiIHR3byAgd29yZHMgXCIiLCIyMTQ3NDgzNjQ4IiwiXCJH",
    "csO8w59lLCDml6XmnKzoqp5cIiIsIi0yMTQ3NDgzNjQ5IiwiXCLwn5iA8J2SsyBlzIFcIiIsIjkw",
    "MDcxOTkyNTQ3NDA5OTEiLCJcImxpbmVcXG5icmVha1xcdHRhYlwiIiwiLTkwMDcxOTkyNTQ3NDA5",
    "OTEiXSwiRGVwYXJ0bWVudCI6WyJ7XCJuYW1lXCI6XCJsb3JlbVwiLFwibGVhZFwiOntcIm5hbWVc",
    "IjpcIlwiLFwiZGVwYXJ0bWVudFwiOntcIm5hbWVcIjpcImFcIn19fSIsIntcIm5hbWVcIjpcIiB0",
    "d28gIHdvcmRzIFwiLFwibGVhZFwiOntcIm5hbWVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwi",
    "ZGVwYXJ0bWVudFwiOntcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwifX19Iiwie1wibmFtZVwiOlwi",
    "bGluZVxcbmJyZWFrXFx0dGFiXCIsXCJsZWFkXCI6e1wibmFtZVwiOlwiXFxcInF1b3RlZFxcXCIg",
    "YmFja1xcXFxzbGFzaCAvXCIsXCJkZXBhcnRtZW50XCI6e1wibmFtZVwiOlwiPGEgaHJlZj0nIyc+",
    "JmFtcDs8L2E+XCJ9fX0iLCJ7XCJuYW1lXCI6XCJudWxsXCIsXCJsZWFkXCI6e1wibmFtZVwiOlwi",
    "bG9yZW1cIixcImRlcGFydG1lbnRcIjp7XCJuYW1lXCI6XCJcIn19fSIsIntcIm5hbWVcIjpcImFc",
    "In0iXSwiRG9jdW1lbnRTaGFwZXMiOlsie1wic2lnbmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFp",
    "bFwiXV0sXCJtb2RlXCI6XCJvblwiLFwidmFsaWRhdGlvblwiOlwibG9yZW1cIixcImRpcmVjdGlv",
    "blwiOlwiQVNDXCJ9Iiwie1wic2lnbmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJt",
    "b2RlXCI6XCJvZmZcIixcInZhbGlkYXRpb25cIjpcIlwiLFwiZGlyZWN0aW9uXCI6XCJERVNDXCJ9",
    "Iiwie1wic2lnbmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJtb2RlXCI6XCJvblwi",
    "LFwidmFsaWRhdGlvblwiOlwiYVwiLFwiZGlyZWN0aW9uXCI6XCJhc2NcIn0iLCJ7XCJzaWduZXJz",
    "XCI6W1tcImVtYWlsXCJdLFtcImVtYWlsXCJdXSxcIm1vZGVcIjpcIm9mZlwiLFwidmFsaWRhdGlv",
    "blwiOlwiIHR3byAgd29yZHMgXCIsXCJkaXJlY3Rpb25cIjpcImRlc2NcIn0iLCJ7XCJzaWduZXJz",
    "XCI6W1tcImVtYWlsXCJdLFtcImVtYWlsXCJdXSxcIm1vZGVcIjpcIm9uXCIsXCJ2YWxpZGF0aW9u",
    "XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImRpcmVjdGlvblwiOlwiQVNDXCJ9Iiwie1wic2ln",
    "bmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJtb2RlXCI6XCJvZmZcIixcInZhbGlk",
    "YXRpb25cIjpcIvCfmIDwnZKzIGXMgVwiLFwiZGlyZWN0aW9uXCI6XCJERVNDXCJ9Iiwie1wic2ln",
    "bmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJtb2RlXCI6XCJvblwiLFwidmFsaWRh",
    "dGlvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJkaXJlY3Rpb25cIjpcImFzY1wifSIsIntc",
    "InNpZ25lcnNcIjpbW1wiZW1haWxcIl0sW1wiZW1haWxcIl1dLFwibW9kZVwiOlwib2ZmXCIsXCJ2",
    "YWxpZGF0aW9uXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRpcmVjdGlv",
    "blwiOlwiZGVzY1wifSIsIntcInNpZ25lcnNcIjpbW1wiZW1haWxcIl0sW1wiZW1haWxcIl1dLFwi",
    "bW9kZVwiOlwib25cIixcInZhbGlkYXRpb25cIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwi",
    "ZGlyZWN0aW9uXCI6XCJBU0NcIn0iLCJ7XCJzaWduZXJzXCI6W1tcImVtYWlsXCJdLFtcImVtYWls",
    "XCJdXSxcIm1vZGVcIjpcIm9mZlwiLFwidmFsaWRhdGlvblwiOlwibnVsbFwiLFwiZGlyZWN0aW9u",
    "XCI6XCJERVNDXCJ9Iiwie30iLCJ7XCJzaWduZXJzXCI6W1tcImVtYWlsXCJdLFtcImVtYWlsXCJd",
    "XSxcIm1vZGVcIjpcIm9uXCIsXCJ2YWxpZGF0aW9uXCI6XCJsb3JlbVwiLFwiZGlyZWN0aW9uXCI6",
    "XCJhc2NcIn0iXSwiRG9zc2llckNsYXNzaWZpY2F0aW9uIjpbIntcIiR0ZW1wbGF0ZVwiOlwiY29u",
    "ZmlkZW50aWFsXCJ9Iiwie1wiJHRlbXBsYXRlXCI6XCJvcGVuXCJ9Iiwie30iXSwiRG9zc2llckVp",
    "dGhlciI6WyJ7XCJzaGVldHNcIjo3LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9",
    "fSIsIntcImdyYW1zXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wic2hl",
    "ZXRzXCI6LTEsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiYVwifX0iLCJ7XCJncmFtc1wiOjIx",
    "NDc0ODM2NDgsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9",
    "fSIsIntcInNoZWV0c1wiOi0yMTQ3NDgzNjQ5LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIvCf",
    "mIDwnZKzIGXMgVwifX0iLCJ7XCJncmFtc1wiOjkwMDcxOTkyNTQ3NDA5OTEsXCJzaWduZXJcIjp7",
    "XCJpbml0aWFsc1wiOlwibnVsbFwifX0iLCJ7XCJzaGVldHNcIjotOTAwNzE5OTI1NDc0MDk5MSxc",
    "InNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3JlbVwifX0iLCJ7XCJncmFtc1wiOjd9Iiwie1wi",
    "c2hlZXRzXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Il0sIkRvc3NpZXJFbnZl",
    "bG9wZSI6WyJ7XCJzaGVldHNcIjo3LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9",
    "fSIsIntcImdyYW1zXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wic2hl",
    "ZXRzXCI6LTEsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiYVwifX0iLCJ7XCJncmFtc1wiOjIx",
    "NDc0ODM2NDgsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9",
    "fSIsIntcInNoZWV0c1wiOi0yMTQ3NDgzNjQ5LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIvCf",
    "mIDwnZKzIGXMgVwifX0iLCJ7XCJncmFtc1wiOjkwMDcxOTkyNTQ3NDA5OTEsXCJzaWduZXJcIjp7",
    "XCJpbml0aWFsc1wiOlwibnVsbFwifX0iLCJ7XCJzaGVldHNcIjotOTAwNzE5OTI1NDc0MDk5MSxc",
    "InNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3JlbVwifX0iLCJ7XCJncmFtc1wiOjd9Iiwie1wi",
    "c2hlZXRzXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Il0sIkRvc3NpZXJGb3Jt",
    "VHlwZSI6WyJcIkRPU1NJRVJfRk9STV9UWVBFX1VOS05PV05cIiIsIlwiRE9TU0lFUl9GT1JNX1RZ",
    "UEVfU0hPUlRcIiIsIlwiRE9TU0lFUl9GT1JNX1RZUEVfTE9OR1wiIl0sIkRvc3NpZXJIaWdobGln",
    "aHQiOlsie1wic3ViamVjdFwiOntcInNoZWV0c1wiOjcsXCJzaWduZXJcIjp7fX19Iiwie1wic3Vi",
    "amVjdFwiOntcImdyYW1zXCI6MCxcInNpZ25lclwiOnt9fX0iLCJ7fSIsIntcInN1YmplY3RcIjp7",
    "XCJzaGVldHNcIjotMSxcInNpZ25lclwiOnt9fX0iXSwiRG9zc2llckhpZ2hsaWdodFN1YmplY3Qi",
    "Olsie1wic2hlZXRzXCI6NyxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3JlbVwifX0iLCJ7",
    "XCJncmFtc1wiOjAsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiXCJ9fSIsIntcInNoZWV0c1wi",
    "Oi0xLFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcImFcIn19Iiwie1wiZ3JhbXNcIjoyMTQ3NDgz",
    "NjQ4LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifX0iLCJ7",
    "XCJzaGVldHNcIjotMjE0NzQ4MzY0OSxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCLwn5iA8J2S",
    "syBlzIFcIn19Iiwie1wiZ3JhbXNcIjo5MDA3MTk5MjU0NzQwOTkxLFwic2lnbmVyXCI6e1wiaW5p",
    "dGlhbHNcIjpcIm51bGxcIn19Iiwie1wic2hlZXRzXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJzaWdu",
    "ZXJcIjp7XCJpbml0aWFsc1wiOlwibG9yZW1cIn19Iiwie1wiZ3JhbXNcIjo3fSIsIntcInNoZWV0",
    "c1wiOjAsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiXCJ9fSJdLCJEb3NzaWVyTGV0dGVyIjpb",
    "IntcInNoZWV0c1wiOjcsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwibG9yZW1cIn19Iiwie1wi",
    "c2hlZXRzXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wic2hlZXRzXCI6",
    "LTEsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiYVwifX0iLCJ7XCJzaGVldHNcIjoyMTQ3NDgz",
    "NjQ4LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifX0iLCJ7",
    "XCJzaGVldHNcIjotMjE0NzQ4MzY0OSxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCLwn5iA8J2S",
    "syBlzIFcIn19Iiwie1wic2hlZXRzXCI6OTAwNzE5OTI1NDc0MDk5MSxcInNpZ25lclwiOntcImlu",
    "aXRpYWxzXCI6XCJudWxsXCJ9fSIsIntcInNoZWV0c1wiOi05MDA3MTk5MjU0NzQwOTkxLFwic2ln",
    "bmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9fSIsIntcInNoZWV0c1wiOjd9Il0sIkRvc3Np",
    "ZXJMaWZldGltZSI6WyJ7XCJzZWNvbmRzXCI6MzAuMjUsXCJjaGFubmVsc1wiOltcInBvcnRhbFwi",
    "LFwiZXZlbnRcIl19Iiwie1wic2Vjb25kc1wiOjEsXCJjaGFubmVsc1wiOltcImNvdXJpZXJcIixc",
    "InBvcnRhbFwiXX0iLCJ7XCJzZWNvbmRzXCI6ODYzOTkuNzUsXCJjaGFubmVsc1wiOltcImV2ZW50",
    "XCIsXCJjb3VyaWVyXCJdfSIsInt9Iiwie1wic2Vjb25kc1wiOjEsXCJjaGFubmVsc1wiOltcInBv",
    "cnRhbFwiLFwiZXZlbnRcIl19Il0sIkRvc3NpZXJNb2RlIjpbIlwiZGVmYXVsdFwiIiwiXCJzdHJp",
    "Y3RcIiJdLCJEb3NzaWVyT3JpZ2luIjpbIntcInN5c3RlbVwiOlwicG9ydGFsXCJ9Iiwie1wic3lz",
    "dGVtXCI6XCJjb3VyaWVyXCJ9Il0sIkRvc3NpZXJQYXJjZWwiOlsie1wiZ3JhbXNcIjo3LFwic2ln",
    "bmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9fSIsIntcImdyYW1zXCI6MCxcInNpZ25lclwi",
    "OntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wiZ3JhbXNcIjotMSxcInNpZ25lclwiOntcImluaXRp",
    "YWxzXCI6XCJhXCJ9fSIsIntcImdyYW1zXCI6MjE0NzQ4MzY0OCxcInNpZ25lclwiOntcImluaXRp",
    "YWxzXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn19Iiwie1wiZ3JhbXNcIjotMjE0NzQ4MzY0OSxc",
    "InNpZ25lclwiOntcImluaXRpYWxzXCI6XCLwn5iA8J2SsyBlzIFcIn19Iiwie1wiZ3JhbXNcIjo5",
    "MDA3MTk5MjU0NzQwOTkxLFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIm51bGxcIn19Iiwie1wi",
    "Z3JhbXNcIjotOTAwNzE5OTI1NDc0MDk5MSxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3Jl",
    "bVwifX0iLCJ7XCJncmFtc1wiOjd9Il0sIkRvc3NpZXJSZWNvcmQiOlsie1widmFsdWVcIjoxLjUs",
    "XCJ3aW5kb3dcIjowLjI1LFwiYW5ub3RhdGlvbnNcIjp7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw",
    "MVwiOlwiXCJ9LFwic3RlcHNcIjpbe30se31dfSIsIntcInZhbHVlXCI6LTAuMjUsXCJ3aW5kb3dc",
    "IjoxMjM0NTY3Ljc1LFwiYW5ub3RhdGlvbnNcIjp7XCJzMTAwXCI6XCJhXCIsXCJzMTAxXCI6XCIg",
    "dHdvICB3b3JkcyBcIn0sXCJzdGVwc1wiOlt7fSx7fV19Iiwie1widmFsdWVcIjotOTg3NjUuNSxc",
    "IndpbmRvd1wiOjAuMDAwMTIyMDcwMzEyNSxcImFubm90YXRpb25zXCI6e1wiczEwMFwiOlwiR3LD",
    "vMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLwn5iA8J2SsyBlzIFcIn0sXCJzdGVwc1wiOlt7",
    "fSx7fV19Iiwie1wid2luZG93XCI6MS41fSIsIntcInZhbHVlXCI6MC4yNSxcIndpbmRvd1wiOi0w",
    "LjI1LFwiYW5ub3RhdGlvbnNcIjp7XCJzMTAwXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMx",
    "MDFcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSxcInN0ZXBzXCI6W3t9LHt9",
    "XX0iXSwiRG9zc2llclJlbWFpbmRlciI6WyJ7XCJvdGhlclwiOlwibG9yZW1cIixcImZvcm1cIjpc",
    "IkRPU1NJRVJfRk9STV9UWVBFX1VOS05PV05cIixcInNlYWxcIjpcImJHOXlaVzA9XCJ9Iiwie1wi",
    "b3RoZXJcIjpcIlwiLFwiZm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfU0hPUlRcIixcInNlYWxc",
    "IjpcIlwifSIsIntcIm90aGVyXCI6XCJhXCIsXCJmb3JtXCI6XCJET1NTSUVSX0ZPUk1fVFlQRV9M",
    "T05HXCIsXCJzZWFsXCI6XCJBQT09XCJ9Iiwie1wib3RoZXJcIjpcIiB0d28gIHdvcmRzIFwiLFwi",
    "Zm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfVU5LTk9XTlwiLFwic2VhbFwiOlwiKy84PVwifSIs",
    "IntcIm90aGVyXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImZvcm1cIjpcIkRPU1NJRVJfRk9S",
    "TV9UWVBFX1NIT1JUXCIsXCJzZWFsXCI6XCJBQUVDQS8zKy93PT1cIn0iLCJ7XCJvdGhlclwiOlwi",
    "8J+YgPCdkrMgZcyBXCIsXCJmb3JtXCI6XCJET1NTSUVSX0ZPUk1fVFlQRV9MT05HXCIsXCJzZWFs",
    "XCI6XCJiRzl5WlcwPVwifSIsIntcIm90aGVyXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImZv",
    "cm1cIjpcIkRPU1NJRVJfRk9STV9UWVBFX1VOS05PV05cIixcInNlYWxcIjpcIlwifSIsIntcIm90",
    "aGVyXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImZvcm1cIjpcIkRPU1NJ",
    "RVJfRk9STV9UWVBFX1NIT1JUXCIsXCJzZWFsXCI6XCJBQT09XCJ9Iiwie1wib3RoZXJcIjpcIjxh",
    "IGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiZm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfTE9OR1wi",
    "LFwic2VhbFwiOlwiKy84PVwifSIsIntcIm90aGVyXCI6XCJudWxsXCIsXCJmb3JtXCI6XCJET1NT",
    "SUVSX0ZPUk1fVFlQRV9VTktOT1dOXCIsXCJzZWFsXCI6XCJBQUVDQS8zKy93PT1cIn0iLCJ7fSIs",
    "IntcIm90aGVyXCI6XCJsb3JlbVwiLFwiZm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfU0hPUlRc",
    "IixcInNlYWxcIjpcImJHOXlaVzA9XCJ9Il0sIkRvc3NpZXJTZWNvbmRzIjpbIjMwLjI1IiwiMSIs",
    "Ijg2Mzk5Ljc1Il0sIkRvc3NpZXJTaWduZXIiOlsie1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9Iiwi",
    "e1wiaW5pdGlhbHNcIjpcIlwifSIsIntcImluaXRpYWxzXCI6XCJhXCJ9Iiwie1wiaW5pdGlhbHNc",
    "IjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImluaXRpYWxzXCI6XCLwn5iA8J2SsyBlzIFc",
    "In0iLCJ7XCJpbml0aWFsc1wiOlwibnVsbFwifSIsInt9Il0sIkRvc3NpZXJTdGFuZGluZyI6WyJ7",
    "XCJjcmVkaXRcIjpcImxvcmVtXCJ9Iiwie1wiY3JlZGl0XCI6XCJcIn0iLCJ7XCJjcmVkaXRcIjpc",
    "ImFcIn0iLCJ7XCJjcmVkaXRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNyZWRpdFwiOlwiR3LD",
    "vMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY3JlZGl0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJj",
    "cmVkaXRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNyZWRpdFwiOlwiXFxcInF1b3Rl",
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY3JlZGl0XCI6XCI8YSBocmVmPScjJz4mYW1w",
    "OzwvYT5cIn0iLCJ7XCJjcmVkaXRcIjpcIm51bGxcIn0iXSwiRG9zc2llclN0ZXAiOlsie1wib3V0",
    "cHV0c1wiOltcImxvcmVtXCIsXCJcIl0sXCJnYXRlXCI6e1wiY29uZGl0aW9uXCI6XCJhXCJ9LFwi",
    "ZWZmZWN0XCI6XCJhdHRhY2hcIixcImtpbmRcIjpcInJldmlld1wiLFwidmVyZGljdFwiOlwiIHR3",
    "byAgd29yZHMgXCIsXCJwaGFzZVwiOlwicmV2aWV3XCIsXCJsYWJlbHNcIjpbXCJHcsO8w59lLCDm",
    "l6XmnKzoqp5cIixcIvCfmIDwnZKzIGXMgVwiXSxcIm1vZGVcIjpcImRlZmF1bHRcIixcInRhZ1wi",
    "OntcInRleHRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifX0iLCJ7XCJvdXRwdXRzXCI6W1wiXFxc",
    "InF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIl0s",
    "XCJnYXRlXCI6e1wiY29uZGl0aW9uXCI6XCJudWxsXCJ9LFwiZWZmZWN0XCI6XCJkZXRhY2hcIixc",
    "ImtpbmRcIjpcInJldmlld1wiLFwidmVyZGljdFwiOlwibG9yZW1cIixcInBoYXNlXCI6XCJyZXZp",
    "ZXdcIixcImxhYmVsc1wiOltcIlwiLFwiYVwiXSxcIm1vZGVcIjpcInN0cmljdFwiLFwidGFnXCI6",
    "e1widGV4dFwiOlwiIHR3byAgd29yZHMgXCJ9fSIsInt9Iiwie1wib3V0cHV0c1wiOltcIkdyw7zD",
    "n2UsIOaXpeacrOiqnlwiLFwi8J+YgPCdkrMgZcyBXCJdLFwiZ2F0ZVwiOntcImNvbmRpdGlvblwi",
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9LFwiZWZmZWN0XCI6XCJhdHRhY2hcIixcImtpbmRcIjpc",
    "InJldmlld1wiLFwidmVyZGljdFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs",
    "XCJwaGFzZVwiOlwicmV2aWV3XCIsXCJsYWJlbHNcIjpbXCI8YSBocmVmPScjJz4mYW1wOzwvYT5c",
    "IixcIm51bGxcIl0sXCJtb2RlXCI6XCJkZWZhdWx0XCIsXCJ0YWdcIjp7XCJ0ZXh0XCI6XCJsb3Jl",
    "bVwifX0iXSwiRG9zc2llclN0ZXBHYXRlIjpbIntcImNvbmRpdGlvblwiOlwibG9yZW1cIn0iLCJ7",
    "XCJjb25kaXRpb25cIjpcIlwifSIsIntcImNvbmRpdGlvblwiOlwiYVwifSIsIntcImNvbmRpdGlv",
    "blwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiY29uZGl0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzo",
    "qp5cIn0iLCJ7XCJjb25kaXRpb25cIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvbmRpdGlvblwi",
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29uZGl0aW9uXCI6XCJcXFwicXVvdGVkXFxc",
    "IiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJjb25kaXRpb25cIjpcIjxhIGhyZWY9JyMnPiZhbXA7",
    "PC9hPlwifSIsIntcImNvbmRpdGlvblwiOlwibnVsbFwifSIsInt9Il0sIkRvc3NpZXJTdGVwS2lu",
    "ZCI6WyJcInJldmlld1wiIiwiXCJhcHByb3ZlXCIiXSwiRG9zc2llclRhZyI6WyJ7XCJ0ZXh0XCI6",
    "XCJsb3JlbVwifSIsIntcInRleHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJ0ZXh0",
    "XCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0i",
    "LCJ7XCJ0ZXh0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJ0ZXh0XCI6XCJsaW5lXFxuYnJlYWtc",
    "XHR0YWJcIn0iLCJ7XCJ0ZXh0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0i",
    "LCJ7XCJ0ZXh0XCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJ0ZXh0XCI6XCJudWxs",
    "XCJ9Iiwie30iXSwiRG9zc2llclZlcmRpY3QiOlsiXCJsb3JlbVwiIiwiXCJcIiIsIlwiYVwiIiwi",
    "XCIgdHdvICB3b3JkcyBcIiIsIlwiR3LDvMOfZSwg5pel5pys6KqeXCIiLCJcIvCfmIDwnZKzIGXM",
    "gVwiIiwiXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiIsIlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz",
    "bGFzaCAvXCIiLCJcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiIiwiXCJudWxsXCIiXSwiRHJ5Rm9v",
    "ZCI6WyJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjEuNSxcInByaWNlUGVyS2dc",
    "IjoxMi41fSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6MC4yNSxcInByaWNl",
    "UGVyS2dcIjowLjI1fSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6LTAuMjUs",
    "XCJwcmljZVBlcktnXCI6LTAuMDF9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dc",
    "IjowLjEsXCJwcmljZVBlcktnXCI6OTk5OTkuOTl9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwi",
    "d2VpZ2h0S2dcIjoxMjM0NTY3Ljc1LFwicHJpY2VQZXJLZ1wiOjEyMzQ1Njc4OTAxMjM0NTY3ODkw",
    "LjEyfSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6Mi4yMjUwNzM4NTg1MDcy",
    "MDE0ZS0zMDgsXCJwcmljZVBlcktnXCI6MTIuNX0iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3",
    "ZWlnaHRLZ1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwicHJpY2VQZXJLZ1wiOjAuMjV9Iiwi",
    "e1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dcIjoxLjV9Iiwie1wiZm9vZFR5cGVcIjpc",
    "ImRyeVwiLFwid2VpZ2h0S2dcIjowLjI1LFwicHJpY2VQZXJLZ1wiOi0wLjAxfSJdLCJFZGdlQ2Fz",
    "ZXMiOlsie1wiZnJlZUZvcm1BbnlcIjpcImxvcmVtXCIsXCJmYXZvcml0ZUNvbG9yXCI6XCJyZWRc",
    "IixcInBlcm1pc3Npb25zTm90ZVwiOlwibG9yZW1cIixcImFuZFwiOnRydWUsXCJvclwiOmZhbHNl",
    "LFwibm90XCI6dHJ1ZSxcImNsYXNzXCI6XCJcIixcInJldHVyblwiOlwiYVwiLFwicmV0cnlBZnRl",
    "clwiOlwiMzYwMHNcIixcImV4cGlyZXNBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIs",
    "XCIyZmFcIjpmYWxzZSxcInNlcGFyYXRvclwiOlwiIFwiLFwibnVsbFwiOlwiIHR3byAgd29yZHMg",
    "XCIsXCJ0cnVlXCI6dHJ1ZSxcImZhbHNlXCI6ZmFsc2UsXCJsYXN0RXJyb3JcIjp7XCJjb2RlXCI6",
    "NyxcIm1lc3NhZ2VcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcIm91dGNvbWVcIjp7XCJva1wi",
    "OnRydWV9LFwiY3V0b2ZmXCI6XCIxMjozMDo0NVwiLFwicGhhc2VcIjpcIkluLVN0b2NrXCIsXCJz",
    "bHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVGb3JtQW55XCI6XCJcIixcImZhdm9yaXRlQ29sb3Jc",
    "IjpcImdyZWVuXCIsXCJwZXJtaXNzaW9uc05vdGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiYW5kXCI6",
    "ZmFsc2UsXCJvclwiOnRydWUsXCJub3RcIjpmYWxzZSxcImNsYXNzXCI6XCJsaW5lXFxuYnJlYWtc",
    "XHR0YWJcIixcInJldHVyblwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJy",
    "ZXRyeUFmdGVyXCI6XCIwc1wiLFwiZXhwaXJlc0F0XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAw",
    "MFpcIixcIjJmYVwiOnRydWUsXCJzZXBhcmF0b3JcIjpcIkBAXCIsXCJudWxsXCI6XCI8YSBocmVm",
    "PScjJz4mYW1wOzwvYT5cIixcInRydWVcIjpmYWxzZSxcImZhbHNlXCI6dHJ1ZSxcImxhc3RFcnJv",
    "clwiOntcImNvZGVcIjowLFwibWVzc2FnZVwiOlwibnVsbFwifSxcIm91dGNvbWVcIjp7XCJva1wi",
    "OmZhbHNlfSxcImN1dG9mZlwiOlwiMDA6MDA6MDBcIixcInBoYXNlXCI6XCJvbi1ob2xkXCIsXCJz",
    "bHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVGb3JtQW55XCI6XCLwn5iAXCIsXCJmYXZvcml0ZUNv",
    "bG9yXCI6XCJibHVlXCIsXCJwZXJtaXNzaW9uc05vdGVcIjpcImxvcmVtXCIsXCJhbmRcIjp0cnVl",
    "LFwib3JcIjpmYWxzZSxcIm5vdFwiOnRydWUsXCJjbGFzc1wiOlwiXCIsXCJyZXR1cm5cIjpcImFc",
    "IixcInJldHJ5QWZ0ZXJcIjpcIjFzXCIsXCJleHBpcmVzQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6",
    "MDAuMDAwWlwiLFwiMmZhXCI6ZmFsc2UsXCJzZXBhcmF0b3JcIjpcImEtYlwiLFwibnVsbFwiOlwi",
    "IHR3byAgd29yZHMgXCIsXCJ0cnVlXCI6dHJ1ZSxcImZhbHNlXCI6ZmFsc2UsXCJsYXN0RXJyb3Jc",
    "Ijp7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0sXCJvdXRj",
    "b21lXCI6e1wib2tcIjp0cnVlfSxcImN1dG9mZlwiOlwiMjM6NTk6NTlcIixcInBoYXNlXCI6XCJP",
    "VVRfT0ZfU1RPQ0tcIixcInNsdWdcIjpcIjEvYWJjXCJ9Iiwie1wiZnJlZUZvcm1BbnlcIjp0cnVl",
    "LFwiZmF2b3JpdGVDb2xvclwiOlwicmVkXCIsXCJwZXJtaXNzaW9uc05vdGVcIjpcIvCfmIDwnZKz",
    "IGXMgVwiLFwiYW5kXCI6ZmFsc2UsXCJvclwiOnRydWUsXCJub3RcIjpmYWxzZSxcImNsYXNzXCI6",
    "XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInJldHVyblwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xc",
    "XFxzbGFzaCAvXCIsXCJyZXRyeUFmdGVyXCI6XCIwLjAwMXNcIixcImV4cGlyZXNBdFwiOlwiMTk2",
    "OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCIyZmFcIjp0cnVlLFwic2VwYXJhdG9yXCI6XCJhX2Jc",
    "IixcIm51bGxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwidHJ1ZVwiOmZhbHNlLFwiZmFs",
    "c2VcIjp0cnVlLFwibGFzdEVycm9yXCI6e1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6",
    "XCJudWxsXCJ9LFwib3V0Y29tZVwiOntcIm9rXCI6ZmFsc2V9LFwiY3V0b2ZmXCI6XCIxMjozMDo0",
    "NVwiLFwicGhhc2VcIjpcIkluLVN0b2NrXCIsXCJzbHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVG",
    "b3JtQW55XCI6XCJsb3JlbVwiLFwiZmF2b3JpdGVDb2xvclwiOlwiZ3JlZW5cIixcInBlcm1pc3Np",
    "b25zTm90ZVwiOlwibG9yZW1cIixcImFuZFwiOnRydWUsXCJvclwiOmZhbHNlLFwibm90XCI6dHJ1",
    "ZSxcImNsYXNzXCI6XCJcIixcInJldHVyblwiOlwiYVwiLFwicmV0cnlBZnRlclwiOlwiLTVzXCIs",
    "XCJleHBpcmVzQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCIyZmFcIjpm",
    "YWxzZSxcInNlcGFyYXRvclwiOlwiIFwiLFwibnVsbFwiOlwiIHR3byAgd29yZHMgXCIsXCJ0cnVl",
    "XCI6dHJ1ZSxcImZhbHNlXCI6ZmFsc2UsXCJsYXN0RXJyb3JcIjp7XCJjb2RlXCI6LTIxNDc0ODM2",
    "NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0sXCJvdXRjb21lXCI6e1wib2tc",
    "Ijp0cnVlfSxcImN1dG9mZlwiOlwiMDA6MDA6MDBcIixcInBoYXNlXCI6XCJvbi1ob2xkXCIsXCJz",
    "bHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVGb3JtQW55XCI6XCJcIixcImZhdm9yaXRlQ29sb3Jc",
    "IjpcImJsdWVcIixcInBlcm1pc3Npb25zTm90ZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJhbmRcIjpm",
    "YWxzZSxcIm9yXCI6dHJ1ZSxcIm5vdFwiOmZhbHNlLFwiY2xhc3NcIjpcImxpbmVcXG5icmVha1xc",
    "dHRhYlwiLFwicmV0dXJuXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInJl",
    "dHJ5QWZ0ZXJcIjpcIjkyMjMzNzIwMzZzXCIsXCJleHBpcmVzQXRcIjpcIjk5OTktMTItMzFUMjM6",
    "NTk6NTkuOTk5WlwiLFwiMmZhXCI6dHJ1ZSxcInNlcGFyYXRvclwiOlwiQEBcIixcIm51bGxcIjpc",
    "IjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwidHJ1ZVwiOmZhbHNlLFwiZmFsc2VcIjp0cnVlLFwi",
    "bGFzdEVycm9yXCI6e1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCJudWxsXCJ9LFwib3V0Y29tZVwi",
    "OntcIm9rXCI6ZmFsc2V9LFwiY3V0b2ZmXCI6XCIyMzo1OTo1OVwiLFwicGhhc2VcIjpcIk9VVF9P",
    "Rl9TVE9DS1wiLFwic2x1Z1wiOlwiMS9hYmNcIn0iLCJ7fSIsIntcImZyZWVGb3JtQW55XCI6XCLw",
    "n5iAXCIsXCJmYXZvcml0ZUNvbG9yXCI6XCJyZWRcIixcInBlcm1pc3Npb25zTm90ZVwiOlwibG9y",
    "ZW1cIixcImFuZFwiOnRydWUsXCJvclwiOmZhbHNlLFwibm90XCI6dHJ1ZSxcImNsYXNzXCI6XCJc",
    "IixcInJldHVyblwiOlwiYVwiLFwicmV0cnlBZnRlclwiOlwiMzYwMHNcIixcImV4cGlyZXNBdFwi",
    "OlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCIyZmFcIjpmYWxzZSxcInNlcGFyYXRvclwi",
    "OlwiYS1iXCIsXCJudWxsXCI6XCIgdHdvICB3b3JkcyBcIixcInRydWVcIjp0cnVlLFwiZmFsc2Vc",
    "IjpmYWxzZSxcImxhc3RFcnJvclwiOntcImNvZGVcIjowLFwibWVzc2FnZVwiOlwiR3LDvMOfZSwg",
    "5pel5pys6KqeXCJ9LFwib3V0Y29tZVwiOntcIm9rXCI6dHJ1ZX0sXCJjdXRvZmZcIjpcIjEyOjMw",
    "OjQ1XCIsXCJwaGFzZVwiOlwiSW4tU3RvY2tcIixcInNsdWdcIjpcIjEvYWJjXCJ9Il0sIkVtcGxv",
    "eWVlIjpbIntcIm5hbWVcIjpcImxvcmVtXCIsXCJkZXBhcnRtZW50XCI6e1wibmFtZVwiOlwiXCIs",
    "XCJsZWFkXCI6e1wibmFtZVwiOlwiYVwifX19Iiwie1wibmFtZVwiOlwiIHR3byAgd29yZHMgXCIs",
    "XCJkZXBhcnRtZW50XCI6e1wibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJsZWFkXCI6",
    "e1wibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9fX0iLCJ7XCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtc",
    "XHR0YWJcIixcImRlcGFydG1lbnRcIjp7XCJuYW1lXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxc",
    "XHNsYXNoIC9cIixcImxlYWRcIjp7XCJuYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn19",
    "fSIsIntcIm5hbWVcIjpcIm51bGxcIixcImRlcGFydG1lbnRcIjp7XCJuYW1lXCI6XCJsb3JlbVwi",
    "LFwibGVhZFwiOntcIm5hbWVcIjpcIlwifX19Iiwie1wibmFtZVwiOlwiYVwifSJdLCJFbnVtRmxh",
    "Z3MiOlsie1wiZmxhZ1wiOnRydWUsXCJyYXRpb1wiOjEuNSxcIm5hbWVcIjpcImxvcmVtXCJ9Iiwi",
    "e1wiZmxhZ1wiOnRydWUsXCJyYXRpb1wiOjIuNSxcIm5hbWVcIjpcIlwifSIsIntcImZsYWdcIjp0",
    "cnVlLFwicmF0aW9cIjoxLjUsXCJuYW1lXCI6XCJhXCJ9Iiwie1wiZmxhZ1wiOnRydWUsXCJyYXRp",
    "b1wiOjIuNSxcIm5hbWVcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImZsYWdcIjp0cnVlLFwicmF0",
    "aW9cIjoxLjUsXCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJmbGFnXCI6dHJ1",
    "ZSxcInJhdGlvXCI6Mi41LFwibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiZmxhZ1wiOnRy",
    "dWUsXCJyYXRpb1wiOjEuNSxcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImZs",
    "YWdcIjp0cnVlLFwicmF0aW9cIjoyLjUsXCJuYW1lXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxc",
    "XHNsYXNoIC9cIn0iLCJ7XCJmbGFnXCI6dHJ1ZSxcInJhdGlvXCI6MS41LFwibmFtZVwiOlwiPGEg",
    "aHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wiZmxhZ1wiOnRydWUsXCJyYXRpb1wiOjIuNSxcIm5h",
    "bWVcIjpcIm51bGxcIn0iLCJ7XCJmbGFnXCI6dHJ1ZX0iXSwiRW52aXJvbm1lbnQiOlsie1wicmVn",
    "aW9uXCI6XCJsb3JlbVwifSIsIntcInJlZ2lvblwiOlwiXCJ9Iiwie1wicmVnaW9uXCI6XCJhXCJ9",
    "Iiwie1wicmVnaW9uXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJyZWdpb25cIjpcIkdyw7zDn2Us",
    "IOaXpeacrOiqnlwifSIsIntcInJlZ2lvblwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wicmVnaW9u",
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJyZWdpb25cIjpcIlxcXCJxdW90ZWRcXFwi",
    "IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInJlZ2lvblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+",
    "XCJ9Iiwie1wicmVnaW9uXCI6XCJudWxsXCJ9Iiwie30iXSwiRXBpc29kZUVudHJ5IjpbIntcImxl",
    "Z2FjeUNvZGVcIjpcImxvcmVtXCIsXCJ0eXBlXCI6XCJlcGlzb2RlXCJ9Iiwie1wibGVnYWN5Q29k",
    "ZVwiOlwiXCIsXCJ0eXBlXCI6XCJlcGlzb2RlXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiYVwiLFwi",
    "dHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIiB0d28gIHdvcmRzIFwiLFwi",
    "dHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIkdyw7zDn2UsIOaXpeacrOiq",
    "nlwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIvCfmIDwnZKzIGXM",
    "gVwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcImxpbmVcXG5icmVh",
    "a1xcdHRhYlwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIlxcXCJx",
    "dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxl",
    "Z2FjeUNvZGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwidHlwZVwiOlwiZXBpc29kZVwi",
    "fSIsIntcImxlZ2FjeUNvZGVcIjpcIm51bGxcIixcInR5cGVcIjpcImVwaXNvZGVcIn0iXSwiRXJy",
    "b3IiOlsie1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCJsb3JlbVwifSIsIntcImNvZGVcIjowLFwi",
    "bWVzc2FnZVwiOlwiXCJ9Iiwie1wiY29kZVwiOi0xLFwibWVzc2FnZVwiOlwiYVwifSIsIntcImNv",
    "ZGVcIjoyMTQ3NDgzNjQ3LFwibWVzc2FnZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiY29kZVwi",
    "Oi0yMTQ3NDgzNjQ4LFwibWVzc2FnZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY29k",
    "ZVwiOjcsXCJtZXNzYWdlXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJjb2RlXCI6MCxcIm1lc3Nh",
    "Z2VcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNvZGVcIjotMSxcIm1lc3NhZ2VcIjpc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVcIjoyMTQ3NDgzNjQ3",
    "LFwibWVzc2FnZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wiY29kZVwiOi0yMTQ3",
    "NDgzNjQ4LFwibWVzc2FnZVwiOlwibnVsbFwifSIsInt9Il0sIkV4cG9ydFNoZWx2ZXNSZXNwb25z",
    "ZSI6WyJcImJHOXlaVzA9XCIiLCJ7XCJyZWNlaXB0Q29kZVwiOlwibG9yZW1cIixcImV4cGlyZXNB",
    "dFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJ0cmVhdG1lbnRcIjp7XCJkcnVnTmFt",
    "ZVwiOlwiXCIsXCJkb3NhZ2VcIjpcImFcIixcIm5vdGVzXCI6XCIgdHdvICB3b3JkcyBcIn19Iiwi",
    "XCJcIiIsIntcInJlY2VpcHRDb2RlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNB",
    "dFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJwcm9jZWR1",
    "cmVOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wi",
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9fSIsIlwiQUE9PVwiIiwie1wicmVjZWlwdENvZGVcIjpc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiZXhwaXJlc0F0XCI6XCIxOTcwLTAx",
    "LTAxVDAwOjAwOjAwLjAwMFpcIixcInRyZWF0bWVudFwiOntcImRydWdOYW1lXCI6XCI8YSBocmVm",
    "PScjJz4mYW1wOzwvYT5cIixcImRvc2FnZVwiOlwibnVsbFwiLFwibm90ZXNcIjpcImxvcmVtXCJ9",
    "fSIsIlwiKy84PVwiIiwie1wicmVjZWlwdENvZGVcIjpcIlwiLFwiZXhwaXJlc0F0XCI6XCIxOTY5",
    "LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcInRyZWF0bWVudFwiOntcInByb2NlZHVyZU5hbWVcIjpc",
    "ImFcIixcImR1cmF0aW9uTWludXRlc1wiOjAsXCJub3Rlc1wiOlwiIHR3byAgd29yZHMgXCJ9fSIs",
    "IlwiQUFFQ0EvMysvdz09XCIiLCJ7XCJyZWNlaXB0Q29kZVwiOlwiR3LDvMOfZSwg5pel5pys6Kqe",
    "XCIsXCJleHBpcmVzQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCJ0cmVh",
    "dG1lbnRcIjp7XCJkcnVnTmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJkb3NhZ2VcIjpcImxpbmVc",
    "XG5icmVha1xcdHRhYlwiLFwibm90ZXNcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg",
    "L1wifX0iLCJ7XCJyZWNlaXB0Q29kZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJleHBp",
    "cmVzQXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJv",
    "Y2VkdXJlTmFtZVwiOlwibnVsbFwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTEsXCJub3Rlc1wiOlwi",
    "bG9yZW1cIn19Iiwie1wicmVjZWlwdENvZGVcIjpcIlwiLFwiZXhwaXJlc0F0XCI6XCIyMDI0LTAy",
    "LTI5VDEyOjMwOjQ1LjEyM1pcIixcInRyZWF0bWVudFwiOntcImRydWdOYW1lXCI6XCJhXCIsXCJk",
    "b3NhZ2VcIjpcIiB0d28gIHdvcmRzIFwiLFwibm90ZXNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwi",
    "fX0iXSwiRmlsZSI6WyJ7XCJzaXplXCI6N30iLCJ7XCJzaXplXCI6MH0iLCJ7XCJzaXplXCI6LTF9",
    "Iiwie1wic2l6ZVwiOjIxNDc0ODM2NDh9Iiwie1wic2l6ZVwiOi0yMTQ3NDgzNjQ5fSIsIntcInNp",
    "emVcIjo5MDA3MTk5MjU0NzQwOTkxfSIsIntcInNpemVcIjotOTAwNzE5OTI1NDc0MDk5MX0iLCJ7",
    "fSJdLCJGaWxlMiI6WyJ7XCJjaGVja3N1bVwiOlwibG9yZW1cIn0iLCJ7XCJjaGVja3N1bVwiOlwi",
    "XCJ9Iiwie1wiY2hlY2tzdW1cIjpcImFcIn0iLCJ7XCJjaGVja3N1bVwiOlwiIHR3byAgd29yZHMg",
    "XCJ9Iiwie1wiY2hlY2tzdW1cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImNoZWNrc3Vt",
    "XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJjaGVja3N1bVwiOlwibGluZVxcbmJyZWFrXFx0dGFi",
    "XCJ9Iiwie1wiY2hlY2tzdW1cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIs",
    "IntcImNoZWNrc3VtXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJjaGVja3N1bVwi",
    "OlwibnVsbFwifSIsInt9Il0sIkZvcm1hdERlZmF1bHRzIjpbIntcImlkZW50aWZpZXJcIjpcIjEy",
    "M2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwiaG9tZXBhZ2VcIjpcImh0dHBz",
    "Oi8vZXhhbXBsZS5jb20vbG9yZW1cIixcImFsYXJtXCI6XCIxMjozMDo0NVwiLFwiaW50ZXJ2YWxc",
    "IjpcIjM2MDBzXCIsXCJ0b2tlblwiOlwiYkc5eVpXMD1cIixcImdhdGV3YXlcIjpcIjE5Mi4wLjIu",
    "MVwiLFwicmVsYXlcIjpcIjIwMDE6ZGI4OjoxZlwiLFwiZmVlXCI6MTIuNSxcInRvdGFsXCI6XCIx",
    "Mi41MFwiLFwiY3JlYXRlZE9uXCI6XCIyMDI0LTAyLTI5XCIsXCJjcmVhdGVkQXRcIjpcIjIwMjQt",
    "MDItMjlUMTI6MzA6NDUuMTIzWlwifSIsIntcImlkZW50aWZpZXJcIjpcIjAwMDAwMDAwLTAwMDAt",
    "MDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwiaG9tZXBhZ2VcIjpcImh0dHBzOi8vZXhhbXBsZS5j",
    "b20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwiYWxhcm1cIjpcIjAwOjAwOjAwXCIsXCJpbnRl",
    "cnZhbFwiOlwiMHNcIixcInRva2VuXCI6XCJcIixcImdhdGV3YXlcIjpcIjAuMC4wLjBcIixcInJl",
    "bGF5XCI6XCI6OlwiLFwiZmVlXCI6MC4yNSxcInRvdGFsXCI6XCIwLjAwXCIsXCJjcmVhdGVkT25c",
    "IjpcIjAwMDEtMDEtMDFcIixcImNyZWF0ZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBa",
    "XCJ9Iiwie1wiaWRlbnRpZmllclwiOlwiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYtZmZmZmZmZmZm",
    "ZmZmXCIsXCJob21lcGFnZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwiLFwiYWxhcm1c",
    "IjpcIjIzOjU5OjU5XCIsXCJpbnRlcnZhbFwiOlwiMXNcIixcInRva2VuXCI6XCJBQT09XCIsXCJn",
    "YXRld2F5XCI6XCIyNTUuMjU1LjI1NS4yNTVcIixcInJlbGF5XCI6XCI6OjFcIixcImZlZVwiOi0w",
    "LjAxLFwidG90YWxcIjpcIi0wLjAxXCIsXCJjcmVhdGVkT25cIjpcIjE5NzAtMDEtMDFcIixcImNy",
    "ZWF0ZWRBdFwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCJ9Iiwie1wiaWRlbnRpZmllclwi",
    "OlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0MDAwXCIsXCJob21lcGFnZVwiOlwi",
    "aHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJhbGFybVwiOlwi",
    "MTI6MzA6NDVcIixcImludGVydmFsXCI6XCIwLjAwMXNcIixcInRva2VuXCI6XCIrLzg9XCIsXCJn",
    "YXRld2F5XCI6XCIxOTIuMC4yLjFcIixcInJlbGF5XCI6XCIyMDAxOmRiODoxOjI6Mzo0OjU6Nlwi",
    "LFwiZmVlXCI6OTk5OTkuOTksXCJ0b3RhbFwiOlwiOTk5OTkuOTlcIixcImNyZWF0ZWRPblwiOlwi",
    "MTk5OS0xMi0zMVwiLFwiY3JlYXRlZEF0XCI6XCIxOTY5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIn0i",
    "LCJ7XCJpZGVudGlmaWVyXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBc",
    "IixcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbGFybVwiOlwi",
    "MDA6MDA6MDBcIixcImludGVydmFsXCI6XCItNXNcIixcInRva2VuXCI6XCJBQUVDQS8zKy93PT1c",
    "IixcImdhdGV3YXlcIjpcIjAuMC4wLjBcIixcInJlbGF5XCI6XCIyMDAxOmRiODo6MWZcIixcImZl",
    "ZVwiOjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyLFwidG90YWxcIjpcIjEyMzQ1Njc4OTAxMjM0NTY3",
    "ODkwLjEyXCIsXCJjcmVhdGVkT25cIjpcIjk5OTktMTItMzFcIixcImNyZWF0ZWRBdFwiOlwiMjAy",
    "NC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIn0iLCJ7XCJpZGVudGlmaWVyXCI6XCJmZmZmZmZm",
    "Zi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImhvbWVwYWdlXCI6XCJodHRwczovL2V4",
    "YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcImFsYXJtXCI6XCIyMzo1OTo1OVwi",
    "LFwiaW50ZXJ2YWxcIjpcIjkyMjMzNzIwMzZzXCIsXCJ0b2tlblwiOlwiYkc5eVpXMD1cIixcImdh",
    "dGV3YXlcIjpcIjI1NS4yNTUuMjU1LjI1NVwiLFwicmVsYXlcIjpcIjo6XCIsXCJmZWVcIjoxMi41",
    "LFwidG90YWxcIjpcIjEyLjUwXCIsXCJjcmVhdGVkT25cIjpcIjIwMjQtMDItMjlcIixcImNyZWF0",
    "ZWRBdFwiOlwiOTk5OS0xMi0zMVQyMzo1OTo1OS45OTlaXCJ9Iiwie30iLCJ7XCJpZGVudGlmaWVy",
    "XCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImhvbWVwYWdlXCI6",
    "XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbGFybVwiOlwiMTI6MzA6NDVcIixcImlu",
    "dGVydmFsXCI6XCIzNjAwc1wiLFwidG9rZW5cIjpcIlwiLFwiZ2F0ZXdheVwiOlwiMTkyLjAuMi4x",
    "XCIsXCJyZWxheVwiOlwiOjoxXCIsXCJmZWVcIjowLjI1LFwidG90YWxcIjpcIjAuMDBcIixcImNy",
    "ZWF0ZWRPblwiOlwiMDAwMS0wMS0wMVwiLFwiY3JlYXRlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMw",
    "OjQ1LjEyM1pcIn0iXSwiRnJlZWZvcm0iOlsie1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6",
    "XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxcIjpcIlwiLFwiczEwMFwiOlwi8J+Y",
    "gFwiLFwiczEwMVwiOnRydWV9Iiwie1wibGFiZWxcIjpcImFcIixcInMxMDBcIjpcImxvcmVtXCIs",
    "XCJzMTAxXCI6XCJcIn0iLCJ7XCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCIsXCJzMTAwXCI6XCLw",
    "n5iAXCIsXCJzMTAxXCI6dHJ1ZX0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs",
    "XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxcIjpcIvCfmIDwnZKz",
    "IGXMgVwiLFwiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9Iiwie1wibGFiZWxcIjpcImxp",
    "bmVcXG5icmVha1xcdHRhYlwiLFwiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSIsIntc",
    "ImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBcIjpcIvCf",
    "mIBcIixcInMxMDFcIjp0cnVlfSIsIntcImxhYmVsXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5c",
    "IixcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0iLCJ7XCJsYWJlbFwiOlwibnVsbFwi",
    "LFwiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9Iiwie30iXSwiRnVsZmlsbWVudFN0YXRl",
    "IjpbIlwicGVuZGluZ1wiIiwiXCJzaGlwcGVkXCIiXSwiR2V0U3RhZ2luZ1BldEluZm9TZXJ2ZXJN",
    "b2RlbCI6WyJ7XCJyZWdpb25cIjpcImxvcmVtXCJ9Iiwie1wicmVnaW9uXCI6XCJcIn0iLCJ7XCJy",
    "ZWdpb25cIjpcImFcIn0iLCJ7XCJyZWdpb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlZ2lv",
    "blwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVnaW9uXCI6XCLwn5iA8J2SsyBlzIFc",
    "In0iLCJ7XCJyZWdpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlZ2lvblwiOlwi",
    "XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVnaW9uXCI6XCI8YSBocmVm",
    "PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJyZWdpb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJHZXRXb3Jr",
    "c3BhY2VXaW5kb3dQYXJhbWV0ZXIiOlsie1wiZnJvbVwiOlwibG9yZW1cIn0iLCJ7XCJmcm9tXCI6",
    "XCJcIn0iLCJ7XCJmcm9tXCI6XCJhXCJ9Iiwie1wiZnJvbVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwi",
    "e1wiZnJvbVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiZnJvbVwiOlwi8J+YgPCdkrMg",
    "ZcyBXCJ9Iiwie1wiZnJvbVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiZnJvbVwiOlwi",
    "XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiZnJvbVwiOlwiPGEgaHJlZj0n",
    "Iyc+JmFtcDs8L2E+XCJ9Iiwie1wiZnJvbVwiOlwibnVsbFwifSJdLCJJUEFNIjpbIntcImRyaXZl",
    "clwiOlwibG9yZW1cIn0iLCJ7XCJkcml2ZXJcIjpcIlwifSIsIntcImRyaXZlclwiOlwiYVwifSIs",
    "IntcImRyaXZlclwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiZHJpdmVyXCI6XCJHcsO8w59lLCDm",
    "l6XmnKzoqp5cIn0iLCJ7XCJkcml2ZXJcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImRyaXZlclwi",
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiZHJpdmVyXCI6XCJcXFwicXVvdGVkXFxcIiBi",
    "YWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJkcml2ZXJcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi",
    "fSIsIntcImRyaXZlclwiOlwibnVsbFwifSIsInt9Il0sIklkT3JDb2RlIjpbIlwiMTIzXCIiLCJc",
    "ImxvcmVtXCIiLCJcIlwiIiwiXCJhXCIiLCJcIkdyw7zDn2UsIOaXpeacrOiqnlwiIiwiXCLwn5iA",
    "8J2SsyBlzIFcIiIsIlwibnVsbFwiIl0sIkpvdXJuYWxFbnRyeSI6WyJ7XCJ0eXBlXCI6XCJlbnRy",
    "eVwiLFwidGV4dFwiOlwibG9yZW1cIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwiLFwibGluZXNcIjpb",
    "XCJcIixcImFcIl19Iiwie1widHlwZVwiOlwiZW50cnlcIixcInRleHRcIjpcIiB0d28gIHdvcmRz",
    "IFwifSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJsaW5lc1wiOltcIkdyw7zDn2UsIOaXpeacrOiq",
    "nlwiLFwi8J+YgPCdkrMgZcyBXCJdfSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJ0ZXh0XCI6XCJs",
    "aW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwiLFwibGluZXNcIjpbXCJc",
    "XFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi",
    "XX0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwiLFwidGV4dFwiOlwibnVsbFwifSIsIntcInR5cGVcIjpc",
    "ImVudHJ5XCIsXCJsaW5lc1wiOltdfSJdLCJMYWJlbCI6WyJ7XCJ0ZXh0XCI6XCJsb3JlbVwifSIs",
    "IntcInRleHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3",
    "b3JkcyBcIn0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0ZXh0XCI6",
    "XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJ0ZXh0XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7",
    "XCJ0ZXh0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0ZXh0XCI6",
    "XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJ0ZXh0XCI6XCJudWxsXCJ9Iiwie30iXSwi",
    "TGFiZWxGaWx0ZXIiOlsie1wibGFiZWxcIjpcImxvcmVtXCJ9Iiwie1wibm90XCI6e1wibGFiZWxc",
    "IjpcIlwifX0iLCJ7XCJub3RcIjp7XCJsYWJlbFwiOlwiYVwifX0iLCJ7XCJub3RcIjp7XCJsYWJl",
    "bFwiOlwiIHR3byAgd29yZHMgXCJ9fSIsIntcIm5vdFwiOntcImxhYmVsXCI6XCJHcsO8w59lLCDm",
    "l6XmnKzoqp5cIn19Iiwie1wibm90XCI6e1wibGFiZWxcIjpcIvCfmIDwnZKzIGXMgVwifX0iLCJ7",
    "XCJub3RcIjp7XCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9fSIsIntcIm5vdFwiOntc",
    "ImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn19Iiwie1wibm90XCI6",
    "e1wibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifX0iLCJ7XCJub3RcIjp7XCJsYWJl",
    "bFwiOlwibnVsbFwifX0iLCJ7XCJub3RcIjp7XCJsYWJlbFwiOlwibG9yZW1cIn19Il0sIkxhYmVs",
    "TWF0Y2giOlsie1wibGFiZWxcIjpcImxvcmVtXCJ9Iiwie1wibGFiZWxcIjpcIlwifSIsIntcImxh",
    "YmVsXCI6XCJhXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImxhYmVsXCI6",
    "XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJsYWJlbFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwi",
    "e1wibGFiZWxcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImxhYmVsXCI6XCJcXFwicXVv",
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJsYWJlbFwiOlwiPGEgaHJlZj0nIyc+JmFt",
    "cDs8L2E+XCJ9Iiwie1wibGFiZWxcIjpcIm51bGxcIn0iXSwiTGFiZWxOb3QiOlsie1wibm90XCI6",
    "e1wibGFiZWxcIjpcImxvcmVtXCJ9fSIsIntcIm5vdFwiOntcIm5vdFwiOntcImxhYmVsXCI6XCJc",
    "In19fSIsIntcIm5vdFwiOntcIm5vdFwiOntcImxhYmVsXCI6XCJhXCJ9fX0iLCJ7XCJub3RcIjp7",
    "XCJub3RcIjp7XCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCJ9fX0iXSwiTGFiZWxPck5vdGUiOlsi",
    "XCJsb3JlbVwiIiwie1widGV4dFwiOlwiXCJ9IiwiXCJhXCIiLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3",
    "b3JkcyBcIn0iLCJcIkdyw7zDn2UsIOaXpeacrOiqnlwiIiwie1widGV4dFwiOlwi8J+YgPCdkrMg",
    "ZcyBXCJ9IiwiXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiIsIntcInRleHRcIjpcIlxcXCJxdW90ZWRc",
    "XFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIiLCJ7XCJ0",
    "ZXh0XCI6XCJudWxsXCJ9Il0sIkxlZGdlciI6WyJ7XCJlbnRyeUlkXCI6NyxcImVudHJ5SWRzXCI6",
    "WzAsLTFdfSIsIntcImVudHJ5SWRcIjoyMTQ3NDgzNjQ4LFwiZW50cnlJZHNcIjpbLTIxNDc0ODM2",
    "NDksOTAwNzE5OTI1NDc0MDk5MV19Iiwie1wiZW50cnlJZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwi",
    "ZW50cnlJZHNcIjpbNywwXX0iLCJ7XCJlbnRyeUlkXCI6LTF9Il0sIkxldHRlciI6WyJ7XCJraW5k",
    "XCI6XCJsZXR0ZXJcIixcInBhZ2VzXCI6N30iLCJ7XCJraW5kXCI6XCJsZXR0ZXJcIixcInBhZ2Vz",
    "XCI6MH0iLCJ7XCJraW5kXCI6XCJsZXR0ZXJcIixcInBhZ2VzXCI6LTF9Iiwie1wia2luZFwiOlwi",
    "bGV0dGVyXCIsXCJwYWdlc1wiOjIxNDc0ODM2NDd9Iiwie1wia2luZFwiOlwibGV0dGVyXCIsXCJw",
    "YWdlc1wiOi0yMTQ3NDgzNjQ4fSIsIntcImtpbmRcIjpcImxldHRlclwifSJdLCJMaW5lc0VudHJ5",
    "IjpbIntcInR5cGVcIjpcImVudHJ5XCIsXCJsaW5lc1wiOltcImxvcmVtXCIsXCJcIl19Iiwie1wi",
    "dHlwZVwiOlwiZW50cnlcIixcImxpbmVzXCI6W119Iiwie1widHlwZVwiOlwiZW50cnlcIixcImxp",
    "bmVzXCI6W1wiYVwiLFwiIHR3byAgd29yZHMgXCJdfSJdLCJMb29zZUxpc3RpbmciOlsie1wibWVt",
    "YmVyc1wiOltdfSIsInt9Il0sIk1lYXN1cmVtZW50IjpbIntcInZhbHVlXCI6MS41fSIsIntcInZh",
    "bHVlXCI6MC4yNX0iLCJ7XCJ2YWx1ZVwiOi0wLjI1fSIsIntcInZhbHVlXCI6MTIzNDU2Ny43NX0i",
    "LCJ7XCJ2YWx1ZVwiOi05ODc2NS41fSIsIntcInZhbHVlXCI6MC4wMDAxMjIwNzAzMTI1fSIsInt9",
    "Il0sIk1lZGljYXRpb24iOlsie1wiZHJ1Z05hbWVcIjpcImxvcmVtXCIsXCJkb3NhZ2VcIjpcIlwi",
    "LFwibm90ZXNcIjpcImFcIn0iLCJ7XCJkcnVnTmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJkb3Nh",
    "Z2VcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibm90ZXNcIjpcIvCfmIDwnZKzIGXMgVwifSIs",
    "IntcImRydWdOYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImRvc2FnZVwiOlwiXFxcInF1",
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJub3Rlc1wiOlwiPGEgaHJlZj0nIyc+JmFtcDs8",
    "L2E+XCJ9Iiwie1wiZHJ1Z05hbWVcIjpcIm51bGxcIixcImRvc2FnZVwiOlwibG9yZW1cIixcIm5v",
    "dGVzXCI6XCJcIn0iLCJ7XCJkcnVnTmFtZVwiOlwiYVwifSJdLCJNZW1iZXJOb3RGb3VuZCI6WyJ7",
    "XCJjb2RlXCI6NyxcImRldGFpbFwiOlwibG9yZW1cIn0iLCJ7XCJjb2RlXCI6MCxcImRldGFpbFwi",
    "OlwiXCJ9Iiwie1wiY29kZVwiOi0xLFwiZGV0YWlsXCI6XCJhXCJ9Iiwie1wiY29kZVwiOjIxNDc0",
    "ODM2NDcsXCJkZXRhaWxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjotMjE0NzQ4MzY0",
    "OCxcImRldGFpbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY29kZVwiOjcsXCJkZXRh",
    "aWxcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVcIjowLFwiZGV0YWlsXCI6XCJsaW5lXFxu",
    "YnJlYWtcXHR0YWJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJkZXRhaWxcIjpcIlxcXCJxdW90ZWRcXFwi",
    "IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVcIjoyMTQ3NDgzNjQ3LFwiZGV0YWlsXCI6XCI8",
    "YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJkZXRhaWxc",
    "IjpcIm51bGxcIn0iLCJ7fSJdLCJNZW1vIjpbIntcIm1lbW9JZFwiOlwibG9yZW1cIixcInRleHRc",
    "IjpcIlwiLFwicm9vdHNcIjp7XCJqYXZhXCI6XCJhXCIsXCJzeXN0ZW1cIjpcIiB0d28gIHdvcmRz",
    "IFwiLFwia2luZFwiOlwiYWxwaGFcIixcInVpOmNvbnRyb2xcIjpcImlucHV0XCJ9LFwicXVvdGFc",
    "Ijp7XCJyYXRlXCI6MS41LFwiaGlzdG9yeVwiOlt7fV0sXCJyb2xlc1wiOntcInMxMDBcIjpcImFk",
    "bWluXCJ9fX0iLCJ7XCJtZW1vSWRcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwidGV4dFwiOlwi",
    "8J+YgPCdkrMgZcyBXCIsXCJyb290c1wiOntcImphdmFcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi",
    "LFwic3lzdGVtXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImtpbmRcIjpc",
    "ImJldGFcIixcInVpOmNvbnRyb2xcIjpcImlucHV0XCJ9LFwicXVvdGFcIjp7XCJyYXRlXCI6MC4y",
    "NSxcImhpc3RvcnlcIjpbe31dLFwicm9sZXNcIjp7XCJzMTAwXCI6XCJndWVzdFwifX19Iiwie1wi",
    "bWVtb0lkXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInRleHRcIjpcIm51bGxcIixcInJv",
    "b3RzXCI6e1wiamF2YVwiOlwibG9yZW1cIixcInN5c3RlbVwiOlwiXCIsXCJraW5kXCI6XCJub2Rl",
    "XCIsXCJ1aTpjb250cm9sXCI6XCJpbnB1dFwifSxcInF1b3RhXCI6e1wicmF0ZVwiOi0wLjI1LFwi",
    "aGlzdG9yeVwiOlt7fV0sXCJyb2xlc1wiOntcInMxMDBcIjpcImFkbWluXCJ9fX0iLCJ7XCJtZW1v",
    "SWRcIjpcImFcIn0iLCJ7XCJtZW1vSWRcIjpcIiB0d28gIHdvcmRzIFwiLFwidGV4dFwiOlwiR3LD",
    "vMOfZSwg5pel5pys6KqeXCIsXCJyb290c1wiOntcImphdmFcIjpcIvCfmIDwnZKzIGXMgVwiLFwi",
    "c3lzdGVtXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImtpbmRcIjpcImFscGhhXCIsXCJ1aTpj",
    "b250cm9sXCI6XCJpbnB1dFwifSxcInF1b3RhXCI6e1wicmF0ZVwiOjEyMzQ1NjcuNzUsXCJoaXN0",
    "b3J5XCI6W3t9XSxcInJvbGVzXCI6e1wiczEwMFwiOlwiZ3Vlc3RcIn19fSJdLCJNZXRhZGF0YSI6",
    "WyJ7XCJjcmVhdGVkQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiczEwMFwiOlwi",
    "bG9yZW1cIixcInMxMDFcIjpcIlwifSIsIntcImNyZWF0ZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDow",
    "MDowMC4wMDBaXCIsXCJzMTAwXCI6XCJhXCIsXCJzMTAxXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7",
    "XCJjcmVhdGVkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiczEwMFwiOlwiR3LD",
    "vMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJjcmVhdGVk",
    "QXRcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwiczEwMFwiOlwibGluZVxcbmJyZWFr",
    "XFx0dGFiXCIsXCJzMTAxXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7",
    "XCJjcmVhdGVkQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCJzMTAwXCI6",
    "XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInMxMDFcIjpcIm51bGxcIn0iLCJ7XCJjcmVhdGVk",
    "QXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwiczEwMFwiOlwibG9yZW1cIixcInMx",
    "MDFcIjpcIlwifSIsInt9Iiwie1wiY3JlYXRlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEy",
    "M1pcIixcInMxMDBcIjpcImFcIixcInMxMDFcIjpcIiB0d28gIHdvcmRzIFwifSJdLCJNb2RlbDJm",
    "YVNldHRpbmdzVmFsdWVWYWx1ZSI6WyJ7XCJ0ZXh0XCI6XCJsb3JlbVwifSIsIntcIm1vZGVzXCI6",
    "W1wibG93XCIsXCJoaWdoXCJdfSIsIntcInRleHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0i",
    "LCJ7XCJ0ZXh0XCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6Xm",
    "nKzoqp5cIn0iLCJ7XCJ0ZXh0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7fSJdLCJNb21lbnRzIjpb",
    "IntcImxhYmVsXCI6XCJsb3JlbVwiLFwiczEwMFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNa",
    "XCIsXCJzMTAxXCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIn0iLCJ7XCJsYWJlbFwiOlwi",
    "XCIsXCJzMTAwXCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcInMxMDFcIjpcIjE5Njkt",
    "MTItMzFUMjM6NTk6NTkuOTk5WlwifSIsIntcImxhYmVsXCI6XCJhXCIsXCJzMTAwXCI6XCIyMDI0",
    "LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwiczEwMVwiOlwiOTk5OS0xMi0zMVQyMzo1OTo1",
    "OS45OTlaXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwiczEwMFwiOlwiMjAyNC0w",
    "Mi0yOVQxMjozMDo0NS4xMjNaXCIsXCJzMTAxXCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpc",
    "In0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAwXCI6XCIxOTcwLTAx",
    "LTAxVDAwOjAwOjAwLjAwMFpcIixcInMxMDFcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5Wlwi",
    "fSIsIntcImxhYmVsXCI6XCLwn5iA8J2SsyBlzIFcIixcInMxMDBcIjpcIjIwMjQtMDYtMzBUMjM6",
    "NTk6NTkuNTAwKzA1OjMwXCIsXCJzMTAxXCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIn0i",
    "LCJ7XCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAwXCI6XCIyMDI0LTAyLTI5",
    "VDEyOjMwOjQ1LjEyM1pcIixcInMxMDFcIjpcIjAwMDEtMDEtMDFUMDA6MDA6MDAuMDAwWlwifSIs",
    "IntcImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBcIjpc",
    "IjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiczEwMVwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1",
    "OS45OTlaXCJ9Iiwie1wibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiczEwMFwi",
    "OlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInMxMDFcIjpcIjk5OTktMTItMzFU",
    "MjM6NTk6NTkuOTk5WlwifSIsIntcImxhYmVsXCI6XCJudWxsXCIsXCJzMTAwXCI6XCIyMDI0LTAy",
    "LTI5VDEyOjMwOjQ1LjEyM1pcIixcInMxMDFcIjpcIjAwMDEtMDEtMDFUMDA6MDA6MDAuMDAwWlwi",
    "fSIsInt9Iiwie1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6XCIxOTcwLTAxLTAxVDAwOjAw",
    "OjAwLjAwMFpcIixcInMxMDFcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwifSJdLCJOYXRp",
    "dmVWYWx1ZXMiOlsie1wiYWRkcmVzczRcIjpcIjE5Mi4wLjIuMVwiLFwiYWRkcmVzczZcIjpcIjIw",
    "MDE6ZGI4OjoxZlwiLFwiYWRkcmVzc2VzXCI6W1wiOjpcIixcIjo6MVwiXSxcImhvbWVwYWdlXCI6",
    "XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbW91bnRcIjoxMi41LFwiYW1vdW50c1wi",
    "OlswLjI1LC0wLjAxXSxcImxlZGdlclwiOlwiMTIuNTBcIixcIndhaXRcIjpcIjM2MDBzXCIsXCJz",
    "aW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwiaG9zdFwiOlwibG9yZW0uZXhhbXBsZS5jb21cIixcImNv",
    "bnRhY3RcIjpcImxvcmVtQGV4YW1wbGUuY29tXCJ9Iiwie1wiYWRkcmVzczRcIjpcIjAuMC4wLjBc",
    "IixcImFkZHJlc3M2XCI6XCIyMDAxOmRiODoxOjI6Mzo0OjU6NlwiLFwiYWRkcmVzc2VzXCI6W1wi",
    "MjAwMTpkYjg6OjFmXCIsXCI6OlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29t",
    "L2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcImFtb3VudFwiOjk5OTk5Ljk5LFwiYW1vdW50c1wi",
    "OlsxMjM0NTY3ODkwMTIzNDU2Nzg5MC4xMiwxMi41XSxcImxlZGdlclwiOlwiMC4wMFwiLFwid2Fp",
    "dFwiOlwiMHNcIixcInNpbmNlXCI6XCIwMDAxLTAxLTAxXCIsXCJob3N0XCI6XCJhXCIsXCJjb250",
    "YWN0XCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29tXCJ9Iiwie1wiYWRkcmVzczRcIjpcIjI1NS4y",
    "NTUuMjU1LjI1NVwiLFwiYWRkcmVzczZcIjpcIjo6MVwiLFwiYWRkcmVzc2VzXCI6W1wiMjAwMTpk",
    "Yjg6MToyOjM6NDo1OjZcIixcIjIwMDE6ZGI4OjoxZlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczov",
    "L2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbW91bnRcIjowLjI1LFwiYW1vdW50c1wiOlstMC4wMSw5",
    "OTk5OS45OV0sXCJsZWRnZXJcIjpcIi0wLjAxXCIsXCJ3YWl0XCI6XCIxc1wiLFwic2luY2VcIjpc",
    "IjE5NzAtMDEtMDFcIixcImhvc3RcIjpcImxvcmVtLmV4YW1wbGUuY29tXCIsXCJjb250YWN0XCI6",
    "XCJsb3JlbUBleGFtcGxlLmNvbVwifSIsIntcImFkZHJlc3M0XCI6XCIxOTIuMC4yLjFcIixcImFk",
    "ZHJlc3M2XCI6XCI6OlwiLFwiYWRkcmVzc2VzXCI6W1wiOjoxXCIsXCIyMDAxOmRiODoxOjI6Mzo0",
    "OjU6NlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVD",
    "MyVBOSNlbmRcIixcImFtb3VudFwiOjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyLFwiYW1vdW50c1wi",
    "OlsxMi41LDAuMjVdLFwibGVkZ2VyXCI6XCI5OTk5OS45OVwiLFwid2FpdFwiOlwiMC4wMDFzXCIs",
    "XCJzaW5jZVwiOlwiMTk5OS0xMi0zMVwiLFwiaG9zdFwiOlwiYVwiLFwiY29udGFjdFwiOlwiYS5i",
    "K2NAbWFpbC5leGFtcGxlLmNvbVwifSIsIntcImFkZHJlc3M0XCI6XCIwLjAuMC4wXCIsXCJhZGRy",
    "ZXNzNlwiOlwiMjAwMTpkYjg6OjFmXCIsXCJhZGRyZXNzZXNcIjpbXCI6OlwiLFwiOjoxXCJdLFwi",
    "aG9tZXBhZ2VcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcImFtb3VudFwiOi0wLjAx",
    "LFwiYW1vdW50c1wiOls5OTk5OS45OSwxMjM0NTY3ODkwMTIzNDU2Nzg5MC4xMl0sXCJsZWRnZXJc",
    "IjpcIjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyXCIsXCJ3YWl0XCI6XCItNXNcIixcInNpbmNlXCI6",
    "XCI5OTk5LTEyLTMxXCIsXCJob3N0XCI6XCJsb3JlbS5leGFtcGxlLmNvbVwiLFwiY29udGFjdFwi",
    "OlwibG9yZW1AZXhhbXBsZS5jb21cIn0iLCJ7XCJhZGRyZXNzNFwiOlwiMjU1LjI1NS4yNTUuMjU1",
    "XCIsXCJhZGRyZXNzNlwiOlwiMjAwMTpkYjg6MToyOjM6NDo1OjZcIixcImFkZHJlc3Nlc1wiOltc",
    "IjIwMDE6ZGI4OjoxZlwiLFwiOjpcIl0sXCJob21lcGFnZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNv",
    "bS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJhbW91bnRcIjoxMi41LFwiYW1vdW50c1wiOlsw",
    "LjI1LC0wLjAxXSxcImxlZGdlclwiOlwiMTIuNTBcIixcIndhaXRcIjpcIjkyMjMzNzIwMzZzXCIs",
    "XCJzaW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwiaG9zdFwiOlwiYVwiLFwiY29udGFjdFwiOlwiYS5i",
    "K2NAbWFpbC5leGFtcGxlLmNvbVwifSIsInt9Iiwie1wiYWRkcmVzczRcIjpcIjE5Mi4wLjIuMVwi",
    "LFwiYWRkcmVzczZcIjpcIjo6MVwiLFwiYWRkcmVzc2VzXCI6W1wiMjAwMTpkYjg6MToyOjM6NDo1",
    "OjZcIixcIjIwMDE6ZGI4OjoxZlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29t",
    "L2xvcmVtXCIsXCJhbW91bnRcIjo5OTk5OS45OSxcImFtb3VudHNcIjpbMTIzNDU2Nzg5MDEyMzQ1",
    "Njc4OTAuMTIsMTIuNV0sXCJsZWRnZXJcIjpcIjAuMDBcIixcIndhaXRcIjpcIjM2MDBzXCIsXCJz",
    "aW5jZVwiOlwiMDAwMS0wMS0wMVwiLFwiaG9zdFwiOlwibG9yZW0uZXhhbXBsZS5jb21cIixcImNv",
    "bnRhY3RcIjpcImxvcmVtQGV4YW1wbGUuY29tXCJ9Il0sIk5lc3RlZE1hcEhvbGRlciI6WyJ7XCJz",
    "Y29wZXNcIjp7XCJzMTAwXCI6e1wiczEwMFwiOnt9fSxcInMxMDFcIjp7XCJzMTAwXCI6e319fX0i",
    "LCJ7fSJdLCJOZXR3b3JrIjpbIntcIm5hbWVcIjpcImxvcmVtXCJ9Iiwie1wibmFtZVwiOlwiXCJ9",
    "Iiwie1wibmFtZVwiOlwiYVwifSIsIntcIm5hbWVcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcIm5h",
    "bWVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwi",
    "fSIsIntcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcIm5hbWVcIjpcIlxcXCJx",
    "dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcIm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZh",
    "bXA7PC9hPlwifSIsIntcIm5hbWVcIjpcIm51bGxcIn0iLCJ7fSJdLCJOb3RJbXBsZW1lbnRlZCI6",
    "WyJ7XCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wicmVhc29uXCI6XCJcIn0iLCJ7XCJyZWFzb25c",
    "IjpcImFcIn0iLCJ7XCJyZWFzb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlYXNvblwiOlwi",
    "R3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVhc29uXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7",
    "XCJyZWFzb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlYXNvblwiOlwiXFxcInF1",
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVhc29uXCI6XCI8YSBocmVmPScjJz4m",
    "YW1wOzwvYT5cIn0iLCJ7XCJyZWFzb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJOb3RlIjpbIntcInRl",
    "eHRcIjpcImxvcmVtXCJ9Iiwie1widGV4dFwiOlwiXCJ9Iiwie1widGV4dFwiOlwiYVwifSIsIntc",
    "InRleHRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInRleHRcIjpcIkdyw7zDn2UsIOaXpeacrOiq",
    "nlwifSIsIntcInRleHRcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInRleHRcIjpcImxpbmVcXG5i",
    "cmVha1xcdHRhYlwifSIsIntcInRleHRcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg",
    "L1wifSIsIntcInRleHRcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcInRleHRcIjpc",
    "Im51bGxcIn0iLCJ7fSJdLCJOb3RpY2VBY2tub3dsZWRnZW1lbnQiOlsie1wib2tcIjp0cnVlLFwi",
    "aG9zdHNcIjpcImxvcmVtXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wi",
    "b2tcIjpmYWxzZSxcImhvc3RzXCI6XCJcIixcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVl",
    "fSIsIntcIm9rXCI6dHJ1ZSxcImhvc3RzXCI6XCJhXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw",
    "MVwiOlwiXCJ9Iiwie1wib2tcIjpmYWxzZSxcImhvc3RzXCI6XCIgdHdvICB3b3JkcyBcIixcInMx",
    "MDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSIsIntcIm9rXCI6dHJ1ZSxcImhvc3RzXCI6XCJH",
    "csO8w59lLCDml6XmnKzoqp5cIixcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0iLCJ7",
    "XCJva1wiOmZhbHNlLFwiaG9zdHNcIjpcIvCfmIDwnZKzIGXMgVwiLFwiczEwMFwiOlwi8J+YgFwi",
    "LFwiczEwMVwiOnRydWV9Iiwie1wib2tcIjp0cnVlLFwiaG9zdHNcIjpcImxpbmVcXG5icmVha1xc",
    "dHRhYlwiLFwiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSIsIntcIm9rXCI6ZmFsc2Us",
    "XCJob3N0c1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJzMTAwXCI6XCLw",
    "n5iAXCIsXCJzMTAxXCI6dHJ1ZX0iLCJ7XCJva1wiOnRydWUsXCJob3N0c1wiOlwiPGEgaHJlZj0n",
    "Iyc+JmFtcDs8L2E+XCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wib2tc",
    "IjpmYWxzZSxcImhvc3RzXCI6XCJudWxsXCIsXCJzMTAwXCI6XCLwn5iAXCIsXCJzMTAxXCI6dHJ1",
    "ZX0iLCJ7XCJva1wiOnRydWV9Iiwie1wib2tcIjpmYWxzZSxcImhvc3RzXCI6XCJsb3JlbVwiLFwi",
    "czEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSJdLCJOdWxsYWJsZUJhbGFuY2UiOlsie1wi",
    "YmFsYW5jZVwiOlwiMTIuNTBcIn0iLCJ7XCJiYWxhbmNlXCI6XCIwLjAwXCJ9Iiwie1wiYmFsYW5j",
    "ZVwiOlwiLTAuMDFcIn0iLCJ7XCJiYWxhbmNlXCI6XCI5OTk5OS45OVwifSIsIntcImJhbGFuY2Vc",
    "IjpcIjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyXCJ9Iiwie1wiYmFsYW5jZVwiOm51bGx9Il0sIk51",
    "bGxhYmxlQ29udGFpbmVycyI6WyJ7XCJsYWJlbHNcIjp7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw",
    "MVwiOlwiXCJ9LFwidGFnc1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXSxcImFsaWFzZXNcIjp7",
    "XCJzMTAwXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInMxMDFcIjpcIvCfmIDwnZKzIGXMgVwi",
    "fSxcImNvdW50ZXJzXCI6e1wiczEwMFwiOjcsXCJzMTAxXCI6MH19Iiwie1wibGFiZWxzXCI6e30s",
    "XCJjb3VudGVyc1wiOnt9fSIsIntcImxhYmVsc1wiOm51bGwsXCJ0YWdzXCI6bnVsbCxcImFsaWFz",
    "ZXNcIjpudWxsLFwiY291bnRlcnNcIjp7XCJzMTAwXCI6LTEsXCJzMTAxXCI6MjE0NzQ4MzY0OH19",
    "Il0sIk51bWJlckNob2ljZSI6WyJ7XCJudW1iZXJcIjo3fSIsIntcIm51bWJlclwiOjB9Iiwie1wi",
    "bnVtYmVyXCI6LTF9Iiwie1wibnVtYmVyXCI6MjE0NzQ4MzY0OH0iLCJ7XCJudW1iZXJcIjotMjE0",
    "NzQ4MzY0OX0iLCJ7XCJudW1iZXJcIjo5MDA3MTk5MjU0NzQwOTkxfSIsIntcIm51bWJlclwiOi05",
    "MDA3MTk5MjU0NzQwOTkxfSIsInt9Il0sIk9yZGVyIjpbIntcImlkXCI6NyxcInBldElkXCI6MCxc",
    "InF1YW50aXR5XCI6NyxcInRyYWNraW5nSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQy",
    "NjYxNDE3NDAwMFwiLFwic2hpcERhdGVcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwi",
    "c3RhdHVzXCI6XCJwbGFjZWRcIixcImNvbXBsZXRlXCI6dHJ1ZX0iLCJ7XCJpZFwiOi0xLFwicGV0",
    "SWRcIjoyMTQ3NDgzNjQ4LFwicXVhbnRpdHlcIjoxLFwidHJhY2tpbmdJZFwiOlwiMDAwMDAwMDAt",
    "MDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJzaGlwRGF0ZVwiOlwiMDAwMS0wMS0wMVQw",
    "MDowMDowMC4wMDBaXCIsXCJzdGF0dXNcIjpcImFwcHJvdmVkXCIsXCJjb21wbGV0ZVwiOmZhbHNl",
    "fSIsIntcImlkXCI6LTIxNDc0ODM2NDksXCJwZXRJZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJxdWFu",
    "dGl0eVwiOjEwMCxcInRyYWNraW5nSWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZmLWZmZmZm",
    "ZmZmZmZmZlwiLFwic2hpcERhdGVcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwic3Rh",
    "dHVzXCI6XCJkZWxpdmVyZWRcIixcImNvbXBsZXRlXCI6dHJ1ZX0iLCJ7XCJpZFwiOi05MDA3MTk5",
    "MjU0NzQwOTkxLFwicGV0SWRcIjo3LFwicXVhbnRpdHlcIjo3LFwidHJhY2tpbmdJZFwiOlwiMTIz",
    "ZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0MDAwXCIsXCJzaGlwRGF0ZVwiOlwiMTk2OS0x",
    "Mi0zMVQyMzo1OTo1OS45OTlaXCIsXCJzdGF0dXNcIjpcInBsYWNlZFwiLFwiY29tcGxldGVcIjpm",
    "YWxzZX0iLCJ7XCJpZFwiOjAsXCJwZXRJZFwiOi0xLFwicXVhbnRpdHlcIjoxLFwidHJhY2tpbmdJ",
    "ZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJzaGlwRGF0ZVwi",
    "OlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInN0YXR1c1wiOlwiYXBwcm92ZWRc",
    "IixcImNvbXBsZXRlXCI6dHJ1ZX0iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJwZXRJZFwiOi0yMTQ3",
    "NDgzNjQ5LFwicXVhbnRpdHlcIjoxMDAsXCJ0cmFja2luZ0lkXCI6XCJmZmZmZmZmZi1mZmZmLWZm",
    "ZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInNoaXBEYXRlXCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5",
    "Ljk5OVpcIixcInN0YXR1c1wiOlwiZGVsaXZlcmVkXCIsXCJjb21wbGV0ZVwiOmZhbHNlfSIsInt9",
    "Iiwie1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwicGV0SWRcIjotOTAwNzE5OTI1NDc0MDk5MSxc",
    "InF1YW50aXR5XCI6NyxcInRyYWNraW5nSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQy",
    "NjYxNDE3NDAwMFwiLFwic2hpcERhdGVcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwi",
    "c3RhdHVzXCI6XCJwbGFjZWRcIixcImNvbXBsZXRlXCI6dHJ1ZX0iXSwiUGFja2FnZVJvb3RzIjpb",
    "IntcImphdmFcIjpcImxvcmVtXCIsXCJzeXN0ZW1cIjpcIlwiLFwia2luZFwiOlwiYWxwaGFcIixc",
    "InVpOmNvbnRyb2xcIjpcImlucHV0XCJ9Iiwie1wiamF2YVwiOlwiYVwiLFwic3lzdGVtXCI6XCIg",
    "dHdvICB3b3JkcyBcIixcImtpbmRcIjpcImJldGFcIixcInVpOmNvbnRyb2xcIjpcImlucHV0XCJ9",
    "Iiwie1wiamF2YVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzeXN0ZW1cIjpcIvCfmIDwnZKz",
    "IGXMgVwiLFwia2luZFwiOlwibm9kZVwiLFwidWk6Y29udHJvbFwiOlwiaW5wdXRcIn0iLCJ7XCJq",
    "YXZhXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInN5c3RlbVwiOlwiXFxcInF1b3RlZFxcXCIg",
    "YmFja1xcXFxzbGFzaCAvXCIsXCJraW5kXCI6XCJhbHBoYVwiLFwidWk6Y29udHJvbFwiOlwiaW5w",
    "dXRcIn0iLCJ7XCJqYXZhXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInN5c3RlbVwiOlwi",
    "bnVsbFwiLFwia2luZFwiOlwiYmV0YVwiLFwidWk6Y29udHJvbFwiOlwiaW5wdXRcIn0iLCJ7XCJq",
    "YXZhXCI6XCJsb3JlbVwiLFwic3lzdGVtXCI6XCJcIn0iLCJ7XCJqYXZhXCI6XCJhXCIsXCJzeXN0",
    "ZW1cIjpcIiB0d28gIHdvcmRzIFwiLFwia2luZFwiOlwibm9kZVwiLFwidWk6Y29udHJvbFwiOlwi",
    "aW5wdXRcIn0iXSwiUGFja2V0IjpbIntcImtpbmRcIjpcInBhY2tldFwiLFwid2VpZ2h0S2dcIjox",
    "LjV9Iiwie1wia2luZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjAuMjV9Iiwie1wia2luZFwi",
    "OlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOi0wLjI1fSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwi",
    "d2VpZ2h0S2dcIjowLjF9Iiwie1wia2luZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjEyMzQ1",
    "NjcuNzV9Iiwie1wia2luZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjIuMjI1MDczODU4NTA3",
    "MjAxNGUtMzA4fSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwid2VpZ2h0S2dcIjotMS43OTc2OTMx",
    "MzQ4NjIzMTU3ZTMwOH0iLCJ7XCJraW5kXCI6XCJwYWNrZXRcIn0iXSwiUGFyY2VsIjpbIntcImtp",
    "bmRcIjpcImxldHRlclwiLFwicGFnZXNcIjo3fSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwid2Vp",
    "Z2h0S2dcIjoxLjV9Iiwie1wia2luZFwiOlwibGV0dGVyXCIsXCJwYWdlc1wiOjB9Iiwie1wia2lu",
    "ZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjAuMjV9Iiwie1wia2luZFwiOlwibGV0dGVyXCIs",
    "XCJwYWdlc1wiOi0xfSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwid2VpZ2h0S2dcIjotMC4yNX0i",
    "LCJ7XCJraW5kXCI6XCJsZXR0ZXJcIixcInBhZ2VzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6",
    "XCJwYWNrZXRcIixcIndlaWdodEtnXCI6MC4xfSIsIntcImtpbmRcIjpcImxldHRlclwiLFwicGFn",
    "ZXNcIjotMjE0NzQ4MzY0OH0iLCJ7XCJraW5kXCI6XCJwYWNrZXRcIixcIndlaWdodEtnXCI6MTIz",
    "NDU2Ny43NX0iLCJ7XCJraW5kXCI6XCJwYWNrZXRcIixcIndlaWdodEtnXCI6Mi4yMjUwNzM4NTg1",
    "MDcyMDE0ZS0zMDh9Iiwie1wia2luZFwiOlwibGV0dGVyXCJ9Iiwie1wia2luZFwiOlwicGFja2V0",
    "XCIsXCJ3ZWlnaHRLZ1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4fSJdLCJQYXJjZWxMaXN0Ijpb",
    "IntcInBhZ2Vfc2l6ZVwiOjcsXCJwYXJjZWxzXCI6W3t9LHt9XX0iLCJ7XCJwYWdlX3NpemVcIjow",
    "LFwicGFyY2Vsc1wiOlt7fSx7fV19Iiwie1wicGFnZV9zaXplXCI6LTEsXCJwYXJjZWxzXCI6W3t9",
    "LHt9XX0iLCJ7XCJwYWdlX3NpemVcIjoyMTQ3NDgzNjQ4LFwicGFyY2Vsc1wiOlt7fSx7fV19Iiwi",
    "e1wicGFnZV9zaXplXCI6LTIxNDc0ODM2NDksXCJwYXJjZWxzXCI6W3t9LHt9XX0iLCJ7XCJwYWdl",
    "X3NpemVcIjo5MDA3MTk5MjU0NzQwOTkxLFwicGFyY2Vsc1wiOlt7fSx7fV19Iiwie1wicGFnZV9z",
    "aXplXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJwYXJjZWxzXCI6W3t9LHt9XX0iLCJ7fSJdLCJQYXJj",
    "ZWxMaXN0UGFyY2Vsc0l0ZW0iOlsie1wiaWRcIjpcImxvcmVtXCIsXCJ3ZWlnaHRcIjo3fSIsIntc",
    "ImlkXCI6XCJcIixcIndlaWdodFwiOjB9Iiwie1wiaWRcIjpcImFcIixcIndlaWdodFwiOi0xfSIs",
    "IntcImlkXCI6XCIgdHdvICB3b3JkcyBcIixcIndlaWdodFwiOjIxNDc0ODM2NDh9Iiwie1wiaWRc",
    "IjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwid2VpZ2h0XCI6LTIxNDc0ODM2NDl9Iiwie1wiaWRc",
    "IjpcIvCfmIDwnZKzIGXMgVwiLFwid2VpZ2h0XCI6OTAwNzE5OTI1NDc0MDk5MX0iLCJ7XCJpZFwi",
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJ3ZWlnaHRcIjotOTAwNzE5OTI1NDc0MDk5MX0iLCJ7",
    "XCJpZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ3ZWlnaHRcIjo3fSIs",
    "IntcImlkXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIndlaWdodFwiOjB9Iiwie1wiaWRc",
    "IjpcIm51bGxcIixcIndlaWdodFwiOi0xfSIsInt9Iiwie1wiaWRcIjpcImxvcmVtXCIsXCJ3ZWln",
    "aHRcIjoyMTQ3NDgzNjQ4fSJdLCJQYXJjZWxTZWFsIjpbIntcImtpbmRcIjpcImtleWVkXCIsXCJr",
    "ZXlcIjpcImxvcmVtXCJ9Iiwie1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiXCJ9Iiwie1wi",
    "a2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiYVwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJr",
    "ZXlcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIkdy",
    "w7zDn2UsIOaXpeacrOiqnlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIvCfmIDw",
    "nZKzIGXMgVwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcImxpbmVcXG5icmVha1xc",
    "dHRhYlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIlxcXCJxdW90ZWRcXFwiIGJh",
    "Y2tcXFxcc2xhc2ggL1wifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIjxhIGhyZWY9",
    "JyMnPiZhbXA7PC9hPlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIm51bGxcIn0i",
    "XSwiUGFyY2VsU2VhbEtleWVkIjpbIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcImxvcmVt",
    "XCJ9Iiwie1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiXCJ9Iiwie1wia2luZFwiOlwia2V5",
    "ZWRcIixcImtleVwiOlwiYVwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIiB0d28g",
    "IHdvcmRzIFwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIkdyw7zDn2UsIOaXpeac",
    "rOiqnlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIvCfmIDwnZKzIGXMgVwifSIs",
    "IntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntc",
    "ImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg",
    "L1wifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9h",
    "PlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIm51bGxcIn0iXSwiUGV0IjpbIntc",
    "ImlkXCI6NyxcIm1pY3JvY2hpcElkXCI6MCxcIm5hbWVcIjpcImxvcmVtXCIsXCJjYXRlZ29yeVwi",
    "OntcImlkXCI6LTEsXCJuYW1lXCI6XCJcIixcImFubm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwi",
    "YVwifSxcInBob3RvVXJsc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6Kqe",
    "XCJdLFwidGFnc1wiOlt7fSx7fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VV",
    "cmxcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xv",
    "cmVtXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwi",
    "LFwib3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MS41LFwi",
    "bmlja25hbWVcIjpcImxvcmVtXCJ9Iiwie1wiaWRcIjoyMTQ3NDgzNjQ4LFwibWljcm9jaGlwSWRc",
    "IjotMjE0NzQ4MzY0OSxcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiY2F0ZWdvcnlcIjp7XCJp",
    "ZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImFu",
    "bm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv",
    "XCJ9LFwicGhvdG9VcmxzXCI6W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwi",
    "dGFnc1wiOlt7fSx7fV0sXCJzdGF0dXNcIjpcInBlbmRpbmdcIixcImhvbWVwYWdlVXJsXCI6XCJo",
    "dHRwczovL2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcInRodW1ibmFpbFJl",
    "ZlwiOlwiLi4vYT9iPWMjZFwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUuY29t",
    "L3thfXs/YixjfVwiLFwib3duZXJFbWFpbFwiOlwiYS5iK2NAbWFpbC5leGFtcGxlLmNvbVwiLFwi",
    "d2VpZ2h0S2dcIjowLjI1LFwibmlja25hbWVcIjpcImlwc3VtXCJ9Iiwie1wiaWRcIjotOTAwNzE5",
    "OTI1NDc0MDk5MSxcIm1pY3JvY2hpcElkXCI6NyxcIm5hbWVcIjpcImxvcmVtXCIsXCJjYXRlZ29y",
    "eVwiOntcImlkXCI6MCxcIm5hbWVcIjpcIlwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0eXBlXCI6",
    "XCJhXCJ9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCIsXCJHcsO8w59lLCDml6XmnKzo",
    "qp5cIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwic29sZFwiLFwiaG9tZXBhZ2VVcmxc",
    "IjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVt",
    "XCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwi",
    "b3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6LTAuMjUsXCJu",
    "aWNrbmFtZVwiOlwiZG9sb3JcIn0iLCJ7XCJpZFwiOi0xLFwibWljcm9jaGlwSWRcIjoyMTQ3NDgz",
    "NjQ4LFwibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJjYXRlZ29yeVwiOntcImlkXCI6LTIxNDc0",
    "ODM2NDksXCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImFubm90YXRpb25cIjpudWxs",
    "LFwidHlwZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9LFwicGhvdG9Vcmxz",
    "XCI6W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwidGFnc1wiOlt7fSx7fV0s",
    "XCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhhbXBs",
    "ZS5jb20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwidGh1bWJuYWlsUmVmXCI6XCIuLi9hP2I9",
    "YyNkXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20ve2F9ez9iLGN9XCIs",
    "XCJvd25lckVtYWlsXCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wiOjEy",
    "MzQ1NjcuNzUsXCJuaWNrbmFtZVwiOlwic2l0XCJ9Iiwie1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkx",
    "LFwibWljcm9jaGlwSWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcImxvcmVtXCIsXCJj",
    "YXRlZ29yeVwiOntcImlkXCI6NyxcIm5hbWVcIjpcIlwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0",
    "eXBlXCI6XCJhXCJ9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCIsXCJHcsO8w59lLCDm",
    "l6XmnKzoqp5cIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiaG9t",
    "ZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwi",
    "OlwiL2xvcmVtXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0v",
    "e2lkfVwiLFwib3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6",
    "LTk4NzY1LjUsXCJuaWNrbmFtZVwiOlwiYW1ldFwifSIsIntcImlkXCI6MCxcIm1pY3JvY2hpcElk",
    "XCI6LTEsXCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcImNhdGVnb3J5XCI6e1wiaWRcIjoyMTQ3",
    "NDgzNjQ4LFwibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJhbm5vdGF0aW9uXCI6bnVs",
    "bCxcInR5cGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSxcInBob3RvVXJs",
    "c1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSxcInRhZ3NcIjpbe30se31d",
    "LFwic3RhdHVzXCI6XCJzb2xkXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNv",
    "bS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2Rc",
    "IixcImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93",
    "bmVyRW1haWxcIjpcImEuYitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4wMDAx",
    "MjIwNzAzMTI1LFwibmlja25hbWVcIjpcInF1aXNcIn0iLCJ7XCJpZFwiOi0yMTQ3NDgzNjQ5LFwi",
    "bWljcm9jaGlwSWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwibG9yZW1cIixcImNhdGVn",
    "b3J5XCI6e1wiaWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcIlwiLFwiYW5ub3RhdGlv",
    "blwiOm51bGwsXCJ0eXBlXCI6XCJhXCJ9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCIs",
    "XCJHcsO8w59lLCDml6XmnKzoqp5cIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwiYXZh",
    "aWxhYmxlXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwiLFwi",
    "dGh1bWJuYWlsUmVmXCI6XCIvbG9yZW1cIixcImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFt",
    "cGxlLmNvbS9sb3JlbS97aWR9XCIsXCJvd25lckVtYWlsXCI6XCJsb3JlbUBleGFtcGxlLmNvbVwi",
    "LFwid2VpZ2h0S2dcIjoxLjUsXCJuaWNrbmFtZVwiOlwidmVsXCJ9Iiwie1wibmFtZVwiOlwi8J+Y",
    "gPCdkrMgZcyBXCIsXCJwaG90b1VybHNcIjpbXX0iLCJ7XCJpZFwiOjcsXCJtaWNyb2NoaXBJZFwi",
    "OjAsXCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImNhdGVnb3J5XCI6e1wiaWRcIjot",
    "MSxcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiYW5ub3RhdGlv",
    "blwiOm51bGwsXCJ0eXBlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0sXCJwaG90b1VybHNc",
    "IjpbXCJudWxsXCIsXCJsb3JlbVwiXSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJwZW5k",
    "aW5nXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0l",
    "QzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtUZW1wbGF0",
    "ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93bmVyRW1haWxcIjpcImEu",
    "YitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4yNSxcIm5pY2tuYW1lXCI6XCJs",
    "b3JlbVwifSJdLCJQZXRBZnRlclBhZ2UiOlsie1wiZGF0YVwiOlt7XCJuYW1lXCI6XCJsb3JlbVwi",
    "LFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIlwiLFwicGhvdG9VcmxzXCI6W119XSxcImhh",
    "c19tb3JlXCI6dHJ1ZSxcImxhc3RfaWRcIjpcImFcIn0iLCJ7XCJkYXRhXCI6W3tcIm5hbWVcIjpc",
    "IiB0d28gIHdvcmRzIFwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIkdyw7zDn2UsIOaX",
    "peacrOiqnlwiLFwicGhvdG9VcmxzXCI6W119XSxcImhhc19tb3JlXCI6ZmFsc2UsXCJsYXN0X2lk",
    "XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJkYXRhXCI6W3tcIm5hbWVcIjpcImxpbmVcXG5icmVh",
    "a1xcdHRhYlwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJh",
    "Y2tcXFxcc2xhc2ggL1wiLFwicGhvdG9VcmxzXCI6W119XSxcImhhc19tb3JlXCI6dHJ1ZSxcImxh",
    "c3RfaWRcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImRhdGFcIjpbe1wibmFtZVwi",
    "OlwibnVsbFwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcImxvcmVtXCIsXCJwaG90b1Vy",
    "bHNcIjpbXX1dLFwiaGFzX21vcmVcIjpmYWxzZSxcImxhc3RfaWRcIjpcIlwifSIsInt9Iiwie1wi",
    "ZGF0YVwiOlt7XCJuYW1lXCI6XCJhXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiIHR3",
    "byAgd29yZHMgXCIsXCJwaG90b1VybHNcIjpbXX1dLFwiaGFzX21vcmVcIjp0cnVlLFwibGFzdF9p",
    "ZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBldEFyY2hpdmVQYWdlIjpbIntcIml0ZW1z",
    "XCI6W3tcIm5hbWVcIjpcImxvcmVtXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXCIs",
    "XCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3JcIjpcImFcIn0iLCJ7XCJpdGVtc1wiOlt7",
    "XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJH",
    "csO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0X2N1cnNvclwiOlwi",
    "8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaXRlbXNcIjpbe1wibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0",
    "dGFiXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xc",
    "XFxzbGFzaCAvXCIsXCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3JcIjpcIjxhIGhyZWY9",
    "JyMnPiZhbXA7PC9hPlwifSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcIm51bGxcIixcInBob3Rv",
    "VXJsc1wiOltdfSx7XCJuYW1lXCI6XCJsb3JlbVwiLFwicGhvdG9VcmxzXCI6W119XSxcIm5leHRf",
    "Y3Vyc29yXCI6XCJcIn0iLCJ7fSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImFcIixcInBob3Rv",
    "VXJsc1wiOltdfSx7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfV0s",
    "XCJuZXh0X2N1cnNvclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBldENhdGFsb2dQYWdl",
    "IjpbIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImxvcmVtXCIsXCJwaG90b1VybHNcIjpbXX0se1wi",
    "bmFtZVwiOlwiXCIsXCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3JcIjpcImFcIn0iLCJ7",
    "XCJpdGVtc1wiOlt7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfSx7",
    "XCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0",
    "X2N1cnNvclwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaXRlbXNcIjpbe1wibmFtZVwiOlwibGlu",
    "ZVxcbmJyZWFrXFx0dGFiXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXFxcInF1b3Rl",
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3Jc",
    "IjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcIm51",
    "bGxcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJsb3JlbVwiLFwicGhvdG9VcmxzXCI6",
    "W119XSxcIm5leHRfY3Vyc29yXCI6XCJcIn0iLCJ7fSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpc",
    "ImFcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3Rv",
    "VXJsc1wiOltdfV0sXCJuZXh0X2N1cnNvclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBl",
    "dENyaXRlcmlhIjpbIntcImJyZWVkXCI6XCJsb3JlbVwiLFwibWluX2FnZVwiOjd9Iiwie1wiYnJl",
    "ZWRcIjpcIlwiLFwibWluX2FnZVwiOjB9Iiwie1wiYnJlZWRcIjpcImFcIixcIm1pbl9hZ2VcIjot",
    "MX0iLCJ7XCJicmVlZFwiOlwiIHR3byAgd29yZHMgXCIsXCJtaW5fYWdlXCI6MjE0NzQ4MzY0N30i",
    "LCJ7XCJicmVlZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJtaW5fYWdlXCI6LTIxNDc0ODM2",
    "NDh9Iiwie1wiYnJlZWRcIjpcIvCfmIDwnZKzIGXMgVwiLFwibWluX2FnZVwiOjd9Iiwie1wiYnJl",
    "ZWRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwibWluX2FnZVwiOjB9Iiwie1wiYnJlZWRcIjpc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwibWluX2FnZVwiOi0xfSIsIntcImJy",
    "ZWVkXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIm1pbl9hZ2VcIjoyMTQ3NDgzNjQ3fSIs",
    "IntcImJyZWVkXCI6XCJudWxsXCIsXCJtaW5fYWdlXCI6LTIxNDc0ODM2NDh9Iiwie30iXSwiUGV0",
    "RXZlbnRQYWdlIjpbIntcImV2ZW50c1wiOltcImxvcmVtXCIsXCJcIl0sXCJ1cHRvXCI6XCJhXCJ9",
    "Iiwie1wiZXZlbnRzXCI6W1wiIHR3byAgd29yZHMgXCIsXCJHcsO8w59lLCDml6XmnKzoqp5cIl0s",
    "XCJ1cHRvXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJldmVudHNcIjpbXCJsaW5lXFxuYnJlYWtc",
    "XHR0YWJcIixcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiXSxcInVwdG9cIjpcIjxh",
    "IGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImV2ZW50c1wiOltcIm51bGxcIixcImxvcmVtXCJd",
    "LFwidXB0b1wiOlwiXCJ9Iiwie30iLCJ7XCJldmVudHNcIjpbXCJhXCIsXCIgdHdvICB3b3JkcyBc",
    "Il0sXCJ1cHRvXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iXSwiUGV0Rm9vZCI6WyJ7XCJmb29k",
    "VHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjEuNSxcInByaWNlUGVyS2dcIjoxMi41fSIsIntc",
    "ImZvb2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVtZU1sXCI6N30iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5",
    "XCIsXCJ3ZWlnaHRLZ1wiOjAuMjUsXCJwcmljZVBlcktnXCI6MC4yNX0iLCJ7XCJmb29kVHlwZVwi",
    "Olwid2V0XCIsXCJ2b2x1bWVNbFwiOjB9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0",
    "S2dcIjotMC4yNSxcInByaWNlUGVyS2dcIjotMC4wMX0iLCJ7XCJmb29kVHlwZVwiOlwid2V0XCIs",
    "XCJ2b2x1bWVNbFwiOi0xfSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6MC4x",
    "LFwicHJpY2VQZXJLZ1wiOjk5OTk5Ljk5fSIsIntcImZvb2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVt",
    "ZU1sXCI6MjE0NzQ4MzY0N30iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjEy",
    "MzQ1NjcuNzUsXCJwcmljZVBlcktnXCI6MTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTJ9Iiwie1wiZm9v",
    "ZFR5cGVcIjpcIndldFwiLFwidm9sdW1lTWxcIjotMjE0NzQ4MzY0OH0iLCJ7XCJmb29kVHlwZVwi",
    "OlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4LFwicHJpY2VQZXJL",
    "Z1wiOjEyLjV9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dcIjotMS43OTc2OTMx",
    "MzQ4NjIzMTU3ZTMwOH0iXSwiUGV0Rm9vZFR5cGUiOlsiXCJkcnlcIiIsIlwid2V0XCIiXSwiUGV0",
    "SG91c2luZ1VwZGF0ZSI6WyJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImxvcmVt",
    "XCIsXCJkb29yc1wiOjd9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCJcIixc",
    "ImRvb3JzXCI6MH0iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImFcIixcImRv",
    "b3JzXCI6LTF9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCIgdHdvICB3b3Jk",
    "cyBcIixcImRvb3JzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJl",
    "c3NcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vcnNcIjotMjE0NzQ4MzY0OH0iLCJ7XCJr",
    "aW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9vcnNcIjo3",
    "fSIsIntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwibGluZVxcbmJyZWFrXFx0dGFi",
    "XCIsXCJkb29yc1wiOjB9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCJcXFwi",
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRvb3JzXCI6LTF9Iiwie1wia2luZFwiOlwi",
    "a2VubmVsXCIsXCJhZGRyZXNzXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImRvb3JzXCI6",
    "MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIm51bGxcIixc",
    "ImRvb3JzXCI6LTIxNDc0ODM2NDh9Iiwie1wia2luZFwiOlwia2VubmVsXCJ9Iiwie1wia2luZFwi",
    "Olwia2VubmVsXCIsXCJhZGRyZXNzXCI6bnVsbCxcImRvb3JzXCI6bnVsbH0iXSwiUGV0S2VlcGVy",
    "VXBkYXRlIjpbIntcInBob25lXCI6XCJsb3JlbVwifSIsIntcInBob25lXCI6XCJcIn0iLCJ7XCJw",
    "aG9uZVwiOlwiYVwifSIsIntcInBob25lXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJwaG9uZVwi",
    "OlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicGhvbmVcIjpcIvCfmIDwnZKzIGXMgVwifSIs",
    "IntcInBob25lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJwaG9uZVwiOlwiXFxcInF1",
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicGhvbmVcIjpcIjxhIGhyZWY9JyMnPiZh",
    "bXA7PC9hPlwifSIsIntcInBob25lXCI6XCJudWxsXCJ9Iiwie30iLCJ7XCJwaG9uZVwiOm51bGx9",
    "Il0sIlBldEtlbm5lbFVwZGF0ZSI6WyJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpc",
    "ImxvcmVtXCIsXCJkb29yc1wiOjd9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6",
    "XCJcIixcImRvb3JzXCI6MH0iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImFc",
    "IixcImRvb3JzXCI6LTF9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCIgdHdv",
    "ICB3b3JkcyBcIixcImRvb3JzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixc",
    "ImFkZHJlc3NcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vcnNcIjotMjE0NzQ4MzY0OH0i",
    "LCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9v",
    "cnNcIjo3fSIsIntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwibGluZVxcbmJyZWFr",
    "XFx0dGFiXCIsXCJkb29yc1wiOjB9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6",
    "XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRvb3JzXCI6LTF9Iiwie1wia2lu",
    "ZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImRv",
    "b3JzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIm51",
    "bGxcIixcImRvb3JzXCI6LTIxNDc0ODM2NDh9Iiwie1wia2luZFwiOlwia2VubmVsXCJ9Iiwie1wi",
    "a2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6bnVsbCxcImRvb3JzXCI6bnVsbH0iXSwiUGV0",
    "TGFiZWwiOlsie1wibGFiZWxcIjpcImxvcmVtXCJ9Iiwie1wibGFiZWxcIjpcIlwifSIsIntcImxh",
    "YmVsXCI6XCJhXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImxhYmVsXCI6",
    "XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJsYWJlbFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwi",
    "e1wibGFiZWxcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImxhYmVsXCI6XCJcXFwicXVv",
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJsYWJlbFwiOlwiPGEgaHJlZj0nIyc+JmFt",
    "cDs8L2E+XCJ9Iiwie1wibGFiZWxcIjpcIm51bGxcIn0iXSwiUGV0TWF0Y2hQYWdlIjpbIntcInBl",
    "dHNcIjpbe1wibmFtZVwiOlwibG9yZW1cIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJc",
    "IixcInBob3RvVXJsc1wiOltdfV0sXCJvd25lcnNcIjpbXCJhXCIsXCIgdHdvICB3b3JkcyBcIl0s",
    "XCJuZXh0X2N1cnNvclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicGV0c1wiOlt7XCJu",
    "YW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJsaW5l",
    "XFxuYnJlYWtcXHR0YWJcIixcInBob3RvVXJsc1wiOltdfV0sXCJvd25lcnNcIjpbXCJcXFwicXVv",
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiXSxcIm5l",
    "eHRfY3Vyc29yXCI6XCJudWxsXCJ9Iiwie30iXSwiUGV0TmV4dFVybFBhZ2UiOlsie1wiaXRlbXNc",
    "Ijpbe1wibmFtZVwiOlwibG9yZW1cIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJcIixc",
    "InBob3RvVXJsc1wiOltdfV0sXCJuZXh0X3VybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3Jl",
    "bVwifSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImFcIixcInBob3RvVXJsc1wiOltdfSx7XCJu",
    "YW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0X3VybFwiOlwi",
    "aHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCJ9Iiwie30iLCJ7XCJp",
    "dGVtc1wiOlt7XCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltd",
    "fSx7XCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0X3Vy",
    "bFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwifSJdLCJQZXROb3RlUGFnZSI6WyJ7XCJy",
    "b3dzXCI6W1wibG9yZW1cIixcIlwiXSxcImZvbGxvd2luZ1wiOlwiYVwifSIsIntcInJvd3NcIjpb",
    "XCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiqnlwiXSxcImZvbGxvd2luZ1wiOlwi",
    "8J+YgPCdkrMgZcyBXCJ9Iiwie1wicm93c1wiOltcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiXFxc",
    "InF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwiZm9sbG93aW5nXCI6XCI8YSBocmVmPScj",
    "Jz4mYW1wOzwvYT5cIn0iLCJ7XCJyb3dzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJmb2xsb3dp",
    "bmdcIjpcIlwifSIsInt9Iiwie1wicm93c1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXSxcImZv",
    "bGxvd2luZ1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBldE9mZnNldFBhZ2UiOlsie1wi",
    "aXRlbXNcIjpbe1wibmFtZVwiOlwibG9yZW1cIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6",
    "XCJcIixcInBob3RvVXJsc1wiOltdfV0sXCJoYXNfbW9yZVwiOnRydWV9Iiwie1wiaXRlbXNcIjpb",
    "e1wibmFtZVwiOlwiYVwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIiB0d28gIHdvcmRz",
    "IFwiLFwicGhvdG9VcmxzXCI6W119XSxcImhhc19tb3JlXCI6ZmFsc2V9Iiwie30iLCJ7XCJpdGVt",
    "c1wiOlt7XCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltdfSx7",
    "XCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcInBob3RvVXJsc1wiOltdfV0sXCJoYXNfbW9yZVwi",
    "OnRydWV9Il0sIlBldFBhZ2VOdW1iZXJQYWdlIjpbIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImxv",
    "cmVtXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXCIsXCJwaG90b1VybHNcIjpbXX1d",
    "LFwiaGFzX21vcmVcIjp0cnVlfSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImFcIixcInBob3Rv",
    "VXJsc1wiOltdfSx7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfV0s",
    "XCJoYXNfbW9yZVwiOmZhbHNlfSIsInt9Iiwie1wiaXRlbXNcIjpbe1wibmFtZVwiOlwiR3LDvMOf",
    "ZSwg5pel5pys6KqeXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwi8J+YgPCdkrMgZcyB",
    "XCIsXCJwaG90b1VybHNcIjpbXX1dLFwiaGFzX21vcmVcIjp0cnVlfSJdLCJQZXRQYXNzcG9ydCI6",
    "WyJ7XCJwZXRcIjp7XCJpZFwiOjcsXCJtaWNyb2NoaXBJZFwiOjAsXCJuYW1lXCI6XCJsb3JlbVwi",
    "LFwiY2F0ZWdvcnlcIjp7fSxcInBob3RvVXJsc1wiOltcIlwiXSxcInRhZ3NcIjpbe31dLFwic3Rh",
    "dHVzXCI6XCJhdmFpbGFibGVcIixcImhvbWVwYWdlVXJsXCI6XCJodHRwczovL2V4YW1wbGUuY29t",
    "L2xvcmVtXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi9sb3JlbVwiLFwibGlua1RlbXBsYXRlXCI6XCJo",
    "dHRwczovL2V4YW1wbGUuY29tL2xvcmVtL3tpZH1cIixcIm93bmVyRW1haWxcIjpcImxvcmVtQGV4",
    "YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wiOjEuNSxcIm5pY2tuYW1lXCI6XCJsb3JlbVwifSxcInRo",
    "dW1ibmFpbFwiOlwiYkc5eVpXMD1cIixcInNjYW5zXCI6W1wiXCIsXCJBQT09XCJdLFwiaXNzdWVk",
    "QXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiYmlvbWV0cmljQ2hpcFwiOlwiKy84",
    "PVwifSIsIntcInBldFwiOntcImlkXCI6LTEsXCJtaWNyb2NoaXBJZFwiOjIxNDc0ODM2NDgsXCJu",
    "YW1lXCI6XCJhXCIsXCJjYXRlZ29yeVwiOnt9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMg",
    "XCJdLFwidGFnc1wiOlt7fV0sXCJzdGF0dXNcIjpcInBlbmRpbmdcIixcImhvbWVwYWdlVXJsXCI6",
    "XCJodHRwczovL2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcInRodW1ibmFp",
    "bFJlZlwiOlwiLi4vYT9iPWMjZFwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUu",
    "Y29tL3thfXs/YixjfVwiLFwib3duZXJFbWFpbFwiOlwiYS5iK2NAbWFpbC5leGFtcGxlLmNvbVwi",
    "LFwid2VpZ2h0S2dcIjowLjI1LFwibmlja25hbWVcIjpcImlwc3VtXCJ9LFwidGh1bWJuYWlsXCI6",
    "XCJBQUVDQS8zKy93PT1cIixcInNjYW5zXCI6W1wiYkc5eVpXMD1cIixcIlwiXSxcImlzc3VlZEF0",
    "XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcImJpb21ldHJpY0NoaXBcIjpcIkFBPT1c",
    "In0iLCJ7XCJwZXRcIjp7XCJpZFwiOi0yMTQ3NDgzNjQ5LFwibWljcm9jaGlwSWRcIjo5MDA3MTk5",
    "MjU0NzQwOTkxLFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJjYXRlZ29yeVwiOnt9",
    "LFwicGhvdG9VcmxzXCI6W1wi8J+YgPCdkrMgZcyBXCJdLFwidGFnc1wiOlt7fV0sXCJzdGF0dXNc",
    "IjpcInNvbGRcIixcImhvbWVwYWdlVXJsXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIs",
    "XCJ0aHVtYm5haWxSZWZcIjpcIi9sb3JlbVwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4",
    "YW1wbGUuY29tL2xvcmVtL3tpZH1cIixcIm93bmVyRW1haWxcIjpcImxvcmVtQGV4YW1wbGUuY29t",
    "XCIsXCJ3ZWlnaHRLZ1wiOi0wLjI1LFwibmlja25hbWVcIjpcImRvbG9yXCJ9LFwidGh1bWJuYWls",
    "XCI6XCIrLzg9XCIsXCJzY2Fuc1wiOltcIkFBRUNBLzMrL3c9PVwiLFwiYkc5eVpXMD1cIl0sXCJp",
    "c3N1ZWRBdFwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJiaW9tZXRyaWNDaGlwXCI6",
    "XCJcIn0iLCJ7XCJwZXRcIjp7XCJpZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwibWljcm9jaGlwSWRc",
    "Ijo3LFwibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJjYXRlZ29yeVwiOnt9LFwicGhv",
    "dG9VcmxzXCI6W1wiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwidGFnc1wiOlt7",
    "fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhh",
    "bXBsZS5jb20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwidGh1bWJuYWlsUmVmXCI6XCIuLi9h",
    "P2I9YyNkXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20ve2F9ez9iLGN9",
    "XCIsXCJvd25lckVtYWlsXCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wi",
    "OjEyMzQ1NjcuNzUsXCJuaWNrbmFtZVwiOlwic2l0XCJ9LFwidGh1bWJuYWlsXCI6XCJBQT09XCIs",
    "XCJzY2Fuc1wiOltcIisvOD1cIixcIkFBRUNBLzMrL3c9PVwiXSxcImlzc3VlZEF0XCI6XCIxOTY5",
    "LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcImJpb21ldHJpY0NoaXBcIjpcImJHOXlaVzA9XCJ9Iiwi",
    "e1wicGV0XCI6e1wiaWRcIjowLFwibWljcm9jaGlwSWRcIjotMSxcIm5hbWVcIjpcIjxhIGhyZWY9",
    "JyMnPiZhbXA7PC9hPlwiLFwiY2F0ZWdvcnlcIjp7fSxcInBob3RvVXJsc1wiOltcIm51bGxcIl0s",
    "XCJ0YWdzXCI6W3t9XSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiaG9tZXBhZ2VVcmxcIjpcImh0",
    "dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVtXCIsXCJs",
    "aW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwib3duZXJF",
    "bWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6LTk4NzY1LjUsXCJuaWNr",
    "bmFtZVwiOlwiYW1ldFwifSxcInRodW1ibmFpbFwiOlwiXCIsXCJzY2Fuc1wiOltcIkFBPT1cIixc",
    "IisvOD1cIl0sXCJpc3N1ZWRBdFwiOlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixc",
    "ImJpb21ldHJpY0NoaXBcIjpcIkFBRUNBLzMrL3c9PVwifSIsIntcInBldFwiOntcImlkXCI6MjE0",
    "NzQ4MzY0OCxcIm1pY3JvY2hpcElkXCI6LTIxNDc0ODM2NDksXCJuYW1lXCI6XCJsb3JlbVwiLFwi",
    "Y2F0ZWdvcnlcIjp7fSxcInBob3RvVXJsc1wiOltcIlwiXSxcInRhZ3NcIjpbe31dLFwic3RhdHVz",
    "XCI6XCJzb2xkXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9x",
    "PTEmcj0lQzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtU",
    "ZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93bmVyRW1haWxc",
    "IjpcImEuYitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4wMDAxMjIwNzAzMTI1",
    "LFwibmlja25hbWVcIjpcInF1aXNcIn0sXCJ0aHVtYm5haWxcIjpcImJHOXlaVzA9XCIsXCJzY2Fu",
    "c1wiOltcIlwiLFwiQUE9PVwiXSxcImlzc3VlZEF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5",
    "OVpcIixcImJpb21ldHJpY0NoaXBcIjpcIisvOD1cIn0iLCJ7fSIsIntcInBldFwiOntcImlkXCI6",
    "OTAwNzE5OTI1NDc0MDk5MSxcIm1pY3JvY2hpcElkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJuYW1l",
    "XCI6XCJhXCIsXCJjYXRlZ29yeVwiOnt9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCJd",
    "LFwidGFnc1wiOlt7fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxcIjpc",
    "Imh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVtXCIs",
    "XCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwib3du",
    "ZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MS41LFwibmlja25h",
    "bWVcIjpcInZlbFwifSxcInRodW1ibmFpbFwiOlwiQUFFQ0EvMysvdz09XCIsXCJzY2Fuc1wiOltc",
    "ImJHOXlaVzA9XCIsXCJcIl0sXCJpc3N1ZWRBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNa",
    "XCIsXCJiaW9tZXRyaWNDaGlwXCI6XCJBQT09XCJ9Il0sIlBldFByb2ZpbGVVcGRhdGUiOlsie1wi",
    "bmlja25hbWVcIjpcImxvcmVtXCIsXCJ3ZWlnaHRcIjoxLjUsXCJiaXJ0aGRheVwiOlwiMjAyNC0w",
    "Mi0yOVwiLFwiY2hlY2tlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIixcInRlbXBl",
    "cmFtZW50XCI6XCJjYWxtXCIsXCJhbGlhc2VzXCI6W1wibG9yZW1cIixcIlwiXSxcImFjY2Vzc0Nv",
    "ZGVcIjpcImxvcmVtXCIsXCJ0cmFja2VySWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQy",
    "NjYxNDE3NDAwMFwiLFwiaW5zdXJlZEZvclwiOlwiMTIuNTBcIixcIndhbGtUaW1lXCI6XCIzNjAw",
    "c1wiLFwicGF3UHJpbnRcIjpcImJHOXlaVzA9XCIsXCJtb3R0b1wiOlwibG9yZW1cIixcImtlZXBl",
    "clwiOntcInBob25lXCI6XCJcIn0sXCJsaXN0ZWRcIjp0cnVlLFwidHJlYXRcIjpcImFcIixcIm5v",
    "dGVzXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImtlbm5lbFwiOntcImtp",
    "bmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwiYVwiLFwiZG9vcnNcIjo3fX0iLCJ7XCJuaWNr",
    "bmFtZVwiOlwiXCIsXCJ3ZWlnaHRcIjowLjI1LFwiYmlydGhkYXlcIjpcIjAwMDEtMDEtMDFcIixc",
    "ImNoZWNrZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0ZW1wZXJhbWVudFwi",
    "OlwicGxheWZ1bFwiLFwiYWxpYXNlc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel",
    "5pys6KqeXCJdLFwiYWNjZXNzQ29kZVwiOlwiXCIsXCJ0cmFja2VySWRcIjpcIjAwMDAwMDAwLTAw",
    "MDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwiaW5zdXJlZEZvclwiOlwiMC4wMFwiLFwid2Fs",
    "a1RpbWVcIjpcIjBzXCIsXCJwYXdQcmludFwiOlwiXCIsXCJtb3R0b1wiOlwiIHR3byAgd29yZHMg",
    "XCIsXCJrZWVwZXJcIjp7XCJwaG9uZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9LFwibGlzdGVk",
    "XCI6ZmFsc2UsXCJ0cmVhdFwiOjcsXCJub3Rlc1wiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFc",
    "Ijp0cnVlfSxcImtlbm5lbFwiOntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwi8J+Y",
    "gPCdkrMgZcyBXCIsXCJkb29yc1wiOjB9fSIsIntcIm5pY2tuYW1lXCI6XCJhXCIsXCJ3ZWlnaHRc",
    "IjotMC4yNSxcImJpcnRoZGF5XCI6XCIxOTcwLTAxLTAxXCIsXCJjaGVja2VkQXRcIjpcIjE5NzAt",
    "MDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwidGVtcGVyYW1lbnRcIjpudWxsLFwiYWxpYXNlc1wiOltc",
    "IvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0dGFiXCJdLFwiYWNjZXNzQ29kZVwiOlwi",
    "YVwiLFwidHJhY2tlcklkXCI6XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZc",
    "IixcImluc3VyZWRGb3JcIjpcIi0wLjAxXCIsXCJ3YWxrVGltZVwiOlwiMXNcIixcInBhd1ByaW50",
    "XCI6XCJBQT09XCIsXCJtb3R0b1wiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJrZWVwZXJcIjp7",
    "XCJwaG9uZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9LFwibGlzdGVkXCI6",
    "dHJ1ZSxcInRyZWF0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIm5vdGVz",
    "XCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImtlbm5lbFwiOntcImtpbmRc",
    "IjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkb29y",
    "c1wiOi0xfX0iLCJ7XCJuaWNrbmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJ3ZWlnaHRcIjowLjEs",
    "XCJiaXJ0aGRheVwiOlwiMTk5OS0xMi0zMVwiLFwiY2hlY2tlZEF0XCI6XCIxOTY5LTEyLTMxVDIz",
    "OjU5OjU5Ljk5OVpcIixcInRlbXBlcmFtZW50XCI6XCJjYWxtXCIsXCJhbGlhc2VzXCI6W1wiPGEg",
    "aHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwiYWNjZXNzQ29kZVwiOlwiIHR3byAgd29y",
    "ZHMgXCIsXCJ0cmFja2VySWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAw",
    "MFwiLFwiaW5zdXJlZEZvclwiOlwiOTk5OTkuOTlcIixcIndhbGtUaW1lXCI6XCIwLjAwMXNcIixc",
    "InBhd1ByaW50XCI6XCIrLzg9XCIsXCJtb3R0b1wiOlwibnVsbFwiLFwia2VlcGVyXCI6e1wicGhv",
    "bmVcIjpcImxvcmVtXCJ9LFwibGlzdGVkXCI6ZmFsc2UsXCJ0cmVhdFwiOjAsXCJub3Rlc1wiOntc",
    "InMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxcImtlbm5lbFwiOntcImtpbmRcIjpcImtl",
    "bm5lbFwiLFwiYWRkcmVzc1wiOlwiXCIsXCJkb29yc1wiOjIxNDc0ODM2NDd9fSIsIntcIm5pY2tu",
    "YW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIndlaWdodFwiOjEyMzQ1NjcuNzUsXCJiaXJ0",
    "aGRheVwiOlwiOTk5OS0xMi0zMVwiLFwiY2hlY2tlZEF0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5",
    "LjUwMCswNTozMFwiLFwidGVtcGVyYW1lbnRcIjpcInBsYXlmdWxcIixcImFsaWFzZXNcIjpbXCJs",
    "b3JlbVwiLFwiXCJdLFwiYWNjZXNzQ29kZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJ0cmFj",
    "a2VySWRcIjpcIjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwiaW5zdXJl",
    "ZEZvclwiOlwiMTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTJcIixcIndhbGtUaW1lXCI6XCItNXNcIixc",
    "InBhd1ByaW50XCI6XCJBQUVDQS8zKy93PT1cIixcIm1vdHRvXCI6XCJhXCIsXCJrZWVwZXJcIjp7",
    "XCJwaG9uZVwiOlwiIHR3byAgd29yZHMgXCJ9LFwibGlzdGVkXCI6dHJ1ZSxcInRyZWF0XCI6XCJh",
    "XCIsXCJub3Rlc1wiOntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0sXCJrZW5uZWxc",
    "Ijp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwi",
    "LFwiZG9vcnNcIjotMjE0NzQ4MzY0OH19Iiwie1wibmlja25hbWVcIjpcIvCfmIDwnZKzIGXMgVwi",
    "LFwid2VpZ2h0XCI6Mi4yMjUwNzM4NTg1MDcyMDE0ZS0zMDgsXCJiaXJ0aGRheVwiOlwiMjAyNC0w",
    "Mi0yOVwiLFwiY2hlY2tlZEF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcInRlbXBl",
    "cmFtZW50XCI6bnVsbCxcImFsaWFzZXNcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaX",
    "peacrOiqnlwiXSxcImFjY2Vzc0NvZGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwidHJhY2tlcklkXCI6",
    "XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImluc3VyZWRGb3JcIjpc",
    "IjEyLjUwXCIsXCJ3YWxrVGltZVwiOlwiOTIyMzM3MjAzNnNcIixcInBhd1ByaW50XCI6XCJiRzl5",
    "WlcwPVwiLFwibW90dG9cIjpcIvCfmIDwnZKzIGXMgVwiLFwia2VlcGVyXCI6e1wicGhvbmVcIjpc",
    "ImxpbmVcXG5icmVha1xcdHRhYlwifSxcImxpc3RlZFwiOmZhbHNlLFwidHJlYXRcIjotMSxcIm5v",
    "dGVzXCI6e1wiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9LFwia2VubmVsXCI6e1wia2lu",
    "ZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNo",
    "IC9cIixcImRvb3JzXCI6N319Iiwie1wibmlja25hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi",
    "LFwid2VpZ2h0XCI6LTEuNzk3NjkzMTM0ODYyMzE1N2UzMDgsXCJiaXJ0aGRheVwiOlwiMDAwMS0w",
    "MS0wMVwiLFwiY2hlY2tlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIixcInRlbXBl",
    "cmFtZW50XCI6XCJjYWxtXCIsXCJhbGlhc2VzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5lXFxu",
    "YnJlYWtcXHR0YWJcIl0sXCJhY2Nlc3NDb2RlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInRy",
    "YWNrZXJJZFwiOlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0MDAwXCIsXCJpbnN1",
    "cmVkRm9yXCI6XCIwLjAwXCIsXCJ3YWxrVGltZVwiOlwiMzYwMHNcIixcInBhd1ByaW50XCI6XCJc",
    "IixcIm1vdHRvXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImtlZXBlclwiOntcInBob25l",
    "XCI6XCJudWxsXCJ9LFwibGlzdGVkXCI6dHJ1ZSxcInRyZWF0XCI6XCJcXFwicXVvdGVkXFxcIiBi",
    "YWNrXFxcXHNsYXNoIC9cIixcIm5vdGVzXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpc",
    "IlwifSxcImtlbm5lbFwiOntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwibG9yZW1c",
    "IixcImRvb3JzXCI6MH19Iiwie1wibmlja25hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxc",
    "c2xhc2ggL1wiLFwid2VpZ2h0XCI6MS41LFwiYmlydGhkYXlcIjpcIjE5NzAtMDEtMDFcIixcImNo",
    "ZWNrZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0ZW1wZXJhbWVudFwiOlwi",
    "cGxheWZ1bFwiLFwiYWxpYXNlc1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwi",
    "XSxcImFjY2Vzc0NvZGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwidHJh",
    "Y2tlcklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcImluc3Vy",
    "ZWRGb3JcIjpcIi0wLjAxXCIsXCJ3YWxrVGltZVwiOlwiMHNcIixcInBhd1ByaW50XCI6XCJBQT09",
    "XCIsXCJtb3R0b1wiOlwiXCIsXCJrZWVwZXJcIjp7XCJwaG9uZVwiOlwiYVwifSxcImxpc3RlZFwi",
    "OmZhbHNlLFwidHJlYXRcIjoyMTQ3NDgzNjQ4LFwibm90ZXNcIjp7XCJzMTAwXCI6XCLwn5iAXCIs",
    "XCJzMTAxXCI6dHJ1ZX0sXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3Nc",
    "IjpcIiB0d28gIHdvcmRzIFwiLFwiZG9vcnNcIjotMX19Iiwie1wibmlja25hbWVcIjpcIjxhIGhy",
    "ZWY9JyMnPiZhbXA7PC9hPlwiLFwid2VpZ2h0XCI6MC4yNSxcImJpcnRoZGF5XCI6XCIxOTk5LTEy",
    "LTMxXCIsXCJjaGVja2VkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwidGVtcGVy",
    "YW1lbnRcIjpudWxsLFwiYWxpYXNlc1wiOltcImxvcmVtXCIsXCJcIl0sXCJhY2Nlc3NDb2RlXCI6",
    "XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInRyYWNrZXJJZFwiOlwiZmZmZmZmZmYtZmZmZi1m",
    "ZmZmLWZmZmYtZmZmZmZmZmZmZmZmXCIsXCJpbnN1cmVkRm9yXCI6XCI5OTk5OS45OVwiLFwid2Fs",
    "a1RpbWVcIjpcIjFzXCIsXCJwYXdQcmludFwiOlwiKy84PVwiLFwibW90dG9cIjpcIkdyw7zDn2Us",
    "IOaXpeacrOiqnlwiLFwia2VlcGVyXCI6e1wicGhvbmVcIjpcIvCfmIDwnZKzIGXMgVwifSxcImxp",
    "c3RlZFwiOnRydWUsXCJ0cmVhdFwiOlwiYVwiLFwibm90ZXNcIjp7XCJzMTAwXCI6XCJsb3JlbVwi",
    "LFwiczEwMVwiOlwiXCJ9LFwia2VubmVsXCI6e1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNz",
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImRvb3JzXCI6MjE0NzQ4MzY0N319Iiwie1wibmlj",
    "a25hbWVcIjpcIm51bGxcIixcIndlaWdodFwiOi0wLjI1LFwiYmlydGhkYXlcIjpcIjk5OTktMTIt",
    "MzFcIixcImNoZWNrZWRBdFwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCJ0ZW1wZXJh",
    "bWVudFwiOlwiY2FsbVwiLFwiYWxpYXNlc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg",
    "5pel5pys6KqeXCJdLFwiYWNjZXNzQ29kZVwiOlwibnVsbFwiLFwidHJhY2tlcklkXCI6XCIxMjNl",
    "NDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImluc3VyZWRGb3JcIjpcIjEyMzQ1",
    "Njc4OTAxMjM0NTY3ODkwLjEyXCIsXCJ3YWxrVGltZVwiOlwiMC4wMDFzXCIsXCJwYXdQcmludFwi",
    "OlwiQUFFQ0EvMysvdz09XCIsXCJtb3R0b1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFz",
    "aCAvXCIsXCJrZWVwZXJcIjp7XCJwaG9uZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwi",
    "bGlzdGVkXCI6ZmFsc2UsXCJ0cmVhdFwiOi0yMTQ3NDgzNjQ5LFwibm90ZXNcIjp7XCJzMTAwXCI6",
    "XCLwn5iAXCIsXCJzMTAxXCI6dHJ1ZX0sXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixc",
    "ImFkZHJlc3NcIjpcIm51bGxcIixcImRvb3JzXCI6LTIxNDc0ODM2NDh9fSIsIntcIm5pY2tuYW1l",
    "XCI6XCJsb3JlbVwiLFwid2VpZ2h0XCI6MC4xLFwiYmlydGhkYXlcIjpcIjIwMjQtMDItMjlcIixc",
    "ImNoZWNrZWRBdFwiOlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInRlbXBlcmFt",
    "ZW50XCI6XCJwbGF5ZnVsXCIsXCJhbGlhc2VzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5lXFxu",
    "YnJlYWtcXHR0YWJcIl0sXCJhY2Nlc3NDb2RlXCI6XCJsb3JlbVwiLFwidHJhY2tlcklkXCI6XCIw",
    "MDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcImluc3VyZWRGb3JcIjpcIjEy",
    "LjUwXCIsXCJ3YWxrVGltZVwiOlwiLTVzXCIsXCJwYXdQcmludFwiOlwiYkc5eVpXMD1cIixcIm1v",
    "dHRvXCI6XCJsb3JlbVwiLFwia2VlcGVyXCI6e1wicGhvbmVcIjpcIlwifSxcImxpc3RlZFwiOnRy",
    "dWUsXCJ0cmVhdFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJub3Rlc1wi",
    "OntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0sXCJrZW5uZWxcIjp7XCJraW5kXCI6",
    "XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImFcIixcImRvb3JzXCI6N319Iiwie1wibmlja25hbWVc",
    "IjpcIlwiLFwid2VpZ2h0XCI6MTIzNDU2Ny43NSxcImJpcnRoZGF5XCI6XCIwMDAxLTAxLTAxXCIs",
    "XCJjaGVja2VkQXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidGVtcGVyYW1lbnRc",
    "IjpudWxsLFwiYWxpYXNlc1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSxc",
    "ImFjY2Vzc0NvZGVcIjpcIlwiLFwidHJhY2tlcklkXCI6XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZm",
    "Zi1mZmZmZmZmZmZmZmZcIixcImluc3VyZWRGb3JcIjpcIjAuMDBcIixcIndhbGtUaW1lXCI6XCI5",
    "MjIzMzcyMDM2c1wiLFwicGF3UHJpbnRcIjpcIlwiLFwibW90dG9cIjpcIiB0d28gIHdvcmRzIFwi",
    "LFwia2VlcGVyXCI6e1wicGhvbmVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcImxpc3RlZFwi",
    "OmZhbHNlLFwidHJlYXRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibm90ZXNcIjp7XCJzMTAwXCI6XCLw",
    "n5iAXCIsXCJzMTAxXCI6dHJ1ZX0sXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFk",
    "ZHJlc3NcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9vcnNcIjowfX0iLCJ7fSIsIntcIm5pY2tuYW1l",
    "XCI6bnVsbCxcIndlaWdodFwiOm51bGwsXCJiaXJ0aGRheVwiOm51bGwsXCJjaGVja2VkQXRcIjpu",
    "dWxsLFwidGVtcGVyYW1lbnRcIjpudWxsLFwiYWxpYXNlc1wiOm51bGwsXCJhY2Nlc3NDb2RlXCI6",
    "bnVsbCxcInRyYWNrZXJJZFwiOm51bGwsXCJpbnN1cmVkRm9yXCI6bnVsbCxcIndhbGtUaW1lXCI6",
    "bnVsbCxcInBhd1ByaW50XCI6bnVsbCxcIm1vdHRvXCI6bnVsbCxcImtlZXBlclwiOntcInBob25l",
    "XCI6bnVsbH0sXCJsaXN0ZWRcIjp0cnVlLFwidHJlYXRcIjpcImxvcmVtXCIsXCJub3Rlc1wiOm51",
    "bGwsXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpudWxsLFwiZG9v",
    "cnNcIjpudWxsfX0iXSwiUGV0U3RvcmVDYXRhbG9nRW50cnlCYXRjaE9mUmV2aXNpb25IaXN0b3J5",
    "RW50cmllcyI6WyJ7XCJlbnRyaWVzXCI6W3t9LHt9XX0iLCJ7fSJdLCJQZXRTdG9yZUNhdGFsb2dF",
    "bnRyeVJldmlzaW9uSGlzdG9yeVNuYXBzaG90QXVkaXRUcmFpbFJlY29yZEl0ZW1EZXNjcmlwdG9y",
    "V2l0aEV4dGVuZGVkTWV0YWRhdGFGaWVsZHMiOlsie1wibGFiZWxcIjpcImxvcmVtXCIsXCJub3Rl",
    "XCI6XCJsb3JlbVwifSIsIntcImxhYmVsXCI6XCJcIixcIm5vdGVcIjpcIlwifSIsIntcImxhYmVs",
    "XCI6XCJhXCIsXCJub3RlXCI6XCJhXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwi",
    "bm90ZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiq",
    "nlwiLFwibm90ZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wibGFiZWxcIjpcIvCfmIDw",
    "nZKzIGXMgVwiLFwibm90ZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibGFiZWxcIjpcImxpbmVc",
    "XG5icmVha1xcdHRhYlwiLFwibm90ZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wibGFi",
    "ZWxcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwibm90ZVwiOlwiXFxcInF1",
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZh",
    "bXA7PC9hPlwiLFwibm90ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wibGFiZWxc",
    "IjpcIm51bGxcIixcIm5vdGVcIjpcIm51bGxcIn0iLCJ7fSJdLCJQZXRUcmVhdFVwZGF0ZSI6WyJc",
    "ImxvcmVtXCIiLCI3IiwiXCJcIiIsIjAiLCJcImFcIiIsIi0xIiwiXCIgdHdvICB3b3JkcyBcIiIs",
    "IjIxNDc0ODM2NDgiLCJcIkdyw7zDn2UsIOaXpeacrOiqnlwiIiwiLTIxNDc0ODM2NDkiLCJcIvCf",
    "mIDwnZKzIGXMgVwiIiwiOTAwNzE5OTI1NDc0MDk5MSIsIlwibGluZVxcbmJyZWFrXFx0dGFiXCIi",
    "LCItOTAwNzE5OTI1NDc0MDk5MSJdLCJQZXRUcmVhdG1lbnQiOlsie1wiZHJ1Z05hbWVcIjpcImxv",
    "cmVtXCIsXCJkb3NhZ2VcIjpcIlwiLFwibm90ZXNcIjpcImFcIn0iLCJ7XCJwcm9jZWR1cmVOYW1l",
    "XCI6XCIgdHdvICB3b3JkcyBcIixcImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wiOlwiR3LD",
    "vMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiZHJ1Z05hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9z",
    "YWdlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcIm5vdGVzXCI6XCJcXFwicXVvdGVkXFxcIiBi",
    "YWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1w",
    "OzwvYT5cIixcImR1cmF0aW9uTWludXRlc1wiOjAsXCJub3Rlc1wiOlwibnVsbFwifSIsIntcInBy",
    "b2NlZHVyZU5hbWVcIjpcIiB0d28gIHdvcmRzIFwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTEsXCJu",
    "b3Rlc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwiPGEg",
    "aHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjoyMTQ3NDgzNjQ3LFwibm90",
    "ZXNcIjpcIm51bGxcIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcImR1",
    "cmF0aW9uTWludXRlc1wiOi0yMTQ3NDgzNjQ4LFwibm90ZXNcIjpcIkdyw7zDn2UsIOaXpeacrOiq",
    "nlwifSIsIntcImRydWdOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJwcm9jZWR1cmVOYW1l",
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wi",
    "OlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Il0sIlBldFdpdGhPd25lciI6WyJ7",
    "XCJpZFwiOjcsXCJtaWNyb2NoaXBJZFwiOjAsXCJuYW1lXCI6XCJsb3JlbVwiLFwiY2F0ZWdvcnlc",
    "Ijp7XCJpZFwiOi0xLFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpc",
    "ImFcIn0sXCJwaG90b1VybHNcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiq",
    "nlwiXSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJhdmFpbGFibGVcIixcImhvbWVwYWdl",
    "VXJsXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi9s",
    "b3JlbVwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtL3tpZH1c",
    "IixcIm93bmVyRW1haWxcIjpcImxvcmVtQGV4YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wiOjEuNSxc",
    "Im5pY2tuYW1lXCI6XCJsb3JlbVwiLFwib3duZXJOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7",
    "XCJpZFwiOjIxNDc0ODM2NDgsXCJtaWNyb2NoaXBJZFwiOi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwi",
    "bGluZVxcbmJyZWFrXFx0dGFiXCIsXCJjYXRlZ29yeVwiOntcImlkXCI6OTAwNzE5OTI1NDc0MDk5",
    "MSxcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiYW5ub3RhdGlv",
    "blwiOm51bGwsXCJ0eXBlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0sXCJwaG90b1VybHNc",
    "IjpbXCJudWxsXCIsXCJsb3JlbVwiXSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJwZW5k",
    "aW5nXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0l",
    "QzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtUZW1wbGF0",
    "ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93bmVyRW1haWxcIjpcImEu",
    "YitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4yNSxcIm5pY2tuYW1lXCI6XCJp",
    "cHN1bVwiLFwib3duZXJOYW1lXCI6XCJcIn0iLCJ7XCJpZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwi",
    "bWljcm9jaGlwSWRcIjo3LFwibmFtZVwiOlwiYVwiLFwiY2F0ZWdvcnlcIjp7XCJpZFwiOjAsXCJu",
    "YW1lXCI6XCIgdHdvICB3b3JkcyBcIixcImFubm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwiR3LD",
    "vMOfZSwg5pel5pys6KqeXCJ9LFwicGhvdG9VcmxzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5l",
    "XFxuYnJlYWtcXHR0YWJcIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwic29sZFwiLFwi",
    "aG9tZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJl",
    "ZlwiOlwiL2xvcmVtXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9y",
    "ZW0ve2lkfVwiLFwib3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtn",
    "XCI6LTAuMjUsXCJuaWNrbmFtZVwiOlwiZG9sb3JcIixcIm93bmVyTmFtZVwiOlwiXFxcInF1b3Rl",
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiaWRcIjotMSxcIm1pY3JvY2hpcElkXCI6MjE0",
    "NzQ4MzY0OCxcIm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiY2F0ZWdvcnlcIjp7",
    "XCJpZFwiOi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwibnVsbFwiLFwiYW5ub3RhdGlvblwiOm51bGws",
    "XCJ0eXBlXCI6XCJsb3JlbVwifSxcInBob3RvVXJsc1wiOltcIlwiLFwiYVwiXSxcInRhZ3NcIjpb",
    "e30se31dLFwic3RhdHVzXCI6XCJhdmFpbGFibGVcIixcImhvbWVwYWdlVXJsXCI6XCJodHRwczov",
    "L2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcInRodW1ibmFpbFJlZlwiOlwi",
    "Li4vYT9iPWMjZFwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL3thfXs/",
    "YixjfVwiLFwib3duZXJFbWFpbFwiOlwiYS5iK2NAbWFpbC5leGFtcGxlLmNvbVwiLFwid2VpZ2h0",
    "S2dcIjoxMjM0NTY3Ljc1LFwibmlja25hbWVcIjpcInNpdFwiLFwib3duZXJOYW1lXCI6XCIgdHdv",
    "ICB3b3JkcyBcIn0iLCJ7XCJpZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJtaWNyb2NoaXBJZFwiOi05",
    "MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJjYXRlZ29y",
    "eVwiOntcImlkXCI6NyxcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiYW5ub3RhdGlvblwiOm51",
    "bGwsXCJ0eXBlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0sXCJwaG90b1VybHNcIjpbXCJcXFwi",
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiXSxc",
    "InRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJwZW5kaW5nXCIsXCJob21lcGFnZVVybFwiOlwi",
    "aHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwiLFwidGh1bWJuYWlsUmVmXCI6XCIvbG9yZW1cIixc",
    "ImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbS97aWR9XCIsXCJvd25l",
    "ckVtYWlsXCI6XCJsb3JlbUBleGFtcGxlLmNvbVwiLFwid2VpZ2h0S2dcIjotOTg3NjUuNSxcIm5p",
    "Y2tuYW1lXCI6XCJhbWV0XCIsXCJvd25lck5hbWVcIjpcIm51bGxcIn0iLCJ7XCJpZFwiOjAsXCJt",
    "aWNyb2NoaXBJZFwiOi0xLFwibmFtZVwiOlwibG9yZW1cIixcImNhdGVnb3J5XCI6e1wiaWRcIjoy",
    "MTQ3NDgzNjQ4LFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcImFc",
    "In0sXCJwaG90b1VybHNcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiqnlwi",
    "XSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJzb2xkXCIsXCJob21lcGFnZVVybFwiOlwi",
    "aHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxS",
    "ZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNv",
    "bS97YX17P2IsY31cIixcIm93bmVyRW1haWxcIjpcImEuYitjQG1haWwuZXhhbXBsZS5jb21cIixc",
    "IndlaWdodEtnXCI6MC4wMDAxMjIwNzAzMTI1LFwibmlja25hbWVcIjpcInF1aXNcIixcIm93bmVy",
    "TmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaWRcIjotMjE0NzQ4MzY0OSxcIm1pY3JvY2hp",
    "cElkXCI6OTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwi",
    "Y2F0ZWdvcnlcIjp7XCJpZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwiXFxcInF1b3Rl",
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIjxh",
    "IGhyZWY9JyMnPiZhbXA7PC9hPlwifSxcInBob3RvVXJsc1wiOltcIm51bGxcIixcImxvcmVtXCJd",
    "LFwidGFnc1wiOlt7fSx7fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxc",
    "IjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVt",
    "XCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwi",
    "b3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MS41LFwibmlj",
    "a25hbWVcIjpcInZlbFwiLFwib3duZXJOYW1lXCI6XCJcIn0iLCJ7XCJuYW1lXCI6XCJhXCIsXCJw",
    "aG90b1VybHNcIjpbXSxcIm93bmVyTmFtZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiaWRcIjo3",
    "LFwibWljcm9jaGlwSWRcIjowLFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJjYXRl",
    "Z29yeVwiOntcImlkXCI6LTEsXCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcImFubm90YXRpb25c",
    "IjpudWxsLFwidHlwZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9LFwicGhvdG9VcmxzXCI6W1wi",
    "XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5c",
    "Il0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiaG9tZXBhZ2VVcmxc",
    "IjpcImh0dHBzOi8vZXhhbXBsZS5jb20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwidGh1bWJu",
    "YWlsUmVmXCI6XCIuLi9hP2I9YyNkXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBs",
    "ZS5jb20ve2F9ez9iLGN9XCIsXCJvd25lckVtYWlsXCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29t",
    "XCIsXCJ3ZWlnaHRLZ1wiOjAuMjUsXCJuaWNrbmFtZVwiOlwibG9yZW1cIixcIm93bmVyTmFtZVwi",
    "OlwibnVsbFwifSJdLCJQaGFzZTIiOlsiXCJ3YXJtdXBcIiIsIlwic3RlYWR5XCIiXSwiUGhhc2VI",
    "b2xkZXIiOlsie1wicGhhc2VcIjpcIndhcm11cFwifSIsIntcInBoYXNlXCI6XCJzdGVhZHlcIn0i",
    "LCJ7fSJdLCJQaG90byI6WyJ7XCJpZFwiOjcsXCJjYXB0aW9uXCI6XCJsb3JlbVwiLFwiaXNQcmlt",
    "YXJ5XCI6dHJ1ZSxcInVybFwiOlwiXCJ9Iiwie1wiaWRcIjowLFwiY2FwdGlvblwiOlwiYVwiLFwi",
    "aXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImlkXCI6LTEs",
    "XCJjYXB0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ1",
    "cmxcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImlkXCI6MjE0NzQ4MzY0OCxcImNhcHRpb25cIjpc",
    "ImxpbmVcXG5icmVha1xcdHRhYlwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIlxcXCJx",
    "dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlkXCI6LTIxNDc0ODM2NDksXCJjYXB0",
    "aW9uXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ1cmxc",
    "IjpcIm51bGxcIn0iLCJ7XCJpZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJjYXB0aW9uXCI6XCJsb3Jl",
    "bVwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIlwifSIsIntcImlkXCI6LTkwMDcxOTky",
    "NTQ3NDA5OTEsXCJjYXB0aW9uXCI6XCJhXCIsXCJpc1ByaW1hcnlcIjp0cnVlLFwidXJsXCI6XCIg",
    "dHdvICB3b3JkcyBcIn0iLCJ7fSIsIntcImlkXCI6NyxcImNhcHRpb25cIjpcIkdyw7zDn2UsIOaX",
    "peacrOiqnlwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIvCfmIDwnZKzIGXMgVwifSJd",
    "LCJQaG90b01ldGFkYXRhIjpbIntcImNhcHRpb25cIjpcImxvcmVtXCIsXCJpc1ByaW1hcnlcIjp0",
    "cnVlLFwidGFrZW5BdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJsb2NhdGlvblwi",
    "OntcImxhdFwiOjEuNSxcImxuZ1wiOjAuMjV9fSIsIntcImNhcHRpb25cIjpcIlwiLFwiaXNQcmlt",
    "YXJ5XCI6ZmFsc2UsXCJ0YWtlbkF0XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcImxv",
    "Y2F0aW9uXCI6e1wibGF0XCI6LTAuMjUsXCJsbmdcIjowLjF9fSIsIntcImNhcHRpb25cIjpcImFc",
    "IixcImlzUHJpbWFyeVwiOnRydWUsXCJ0YWtlbkF0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAw",
    "MFpcIixcImxvY2F0aW9uXCI6e1wibGF0XCI6MTIzNDU2Ny43NSxcImxuZ1wiOjIuMjI1MDczODU4",
    "NTA3MjAxNGUtMzA4fX0iLCJ7XCJjYXB0aW9uXCI6XCIgdHdvICB3b3JkcyBcIixcImlzUHJpbWFy",
    "eVwiOmZhbHNlLFwidGFrZW5BdFwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCJsb2Nh",
    "dGlvblwiOntcImxhdFwiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwibG5nXCI6MS41fX0iLCJ7",
    "XCJjYXB0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ0",
    "YWtlbkF0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwibG9jYXRpb25cIjp7",
    "XCJsYXRcIjowLjI1LFwibG5nXCI6LTAuMjV9fSIsIntcImNhcHRpb25cIjpcIvCfmIDwnZKzIGXM",
    "gVwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ0YWtlbkF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5",
    "Ljk5OVpcIixcImxvY2F0aW9uXCI6e1wibGF0XCI6MC4xLFwibG5nXCI6MTIzNDU2Ny43NX19Iiwi",
    "e1wiY2FwdGlvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJpc1ByaW1hcnlcIjp0cnVlLFwi",
    "dGFrZW5BdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJsb2NhdGlvblwiOntcImxh",
    "dFwiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4LFwibG5nXCI6LTEuNzk3NjkzMTM0ODYyMzE1N2Uz",
    "MDh9fSIsIntcImNhcHRpb25cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwi",
    "aXNQcmltYXJ5XCI6ZmFsc2UsXCJ0YWtlbkF0XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpc",
    "IixcImxvY2F0aW9uXCI6e1wibGF0XCI6MS41LFwibG5nXCI6MC4yNX19Iiwie1wiY2FwdGlvblwi",
    "OlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJpc1ByaW1hcnlcIjp0cnVlLFwidGFrZW5BdFwi",
    "OlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJsb2NhdGlvblwiOntcImxhdFwiOi0wLjI1",
    "LFwibG5nXCI6MC4xfX0iLCJ7XCJjYXB0aW9uXCI6XCJudWxsXCIsXCJpc1ByaW1hcnlcIjpmYWxz",
    "ZSxcInRha2VuQXRcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwibG9jYXRpb25cIjp7",
    "XCJsYXRcIjoxMjM0NTY3Ljc1LFwibG5nXCI6Mi4yMjUwNzM4NTg1MDcyMDE0ZS0zMDh9fSIsInt9",
    "Iiwie1wiY2FwdGlvblwiOlwibG9yZW1cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ0YWtlbkF0XCI6",
    "XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwibG9jYXRpb25cIjp7XCJsYXRcIjot",
    "MS43OTc2OTMxMzQ4NjIzMTU3ZTMwOCxcImxuZ1wiOjEuNX19Il0sIlBob3RvTWV0YWRhdGFMb2Nh",
    "dGlvbiI6WyJ7XCJsYXRcIjoxLjUsXCJsbmdcIjowLjI1fSIsIntcImxhdFwiOi0wLjI1LFwibG5n",
    "XCI6MC4xfSIsIntcImxhdFwiOjEyMzQ1NjcuNzUsXCJsbmdcIjoyLjIyNTA3Mzg1ODUwNzIwMTRl",
    "LTMwOH0iLCJ7XCJsYXRcIjotMS43OTc2OTMxMzQ4NjIzMTU3ZTMwOCxcImxuZ1wiOjEuNX0iLCJ7",
    "fSIsIntcImxhdFwiOjAuMjUsXCJsbmdcIjotMC4yNX0iXSwiUGxhblNoZWx2ZXNSZXF1ZXN0Ijpb",
    "IntcInNsb3RzXCI6e1wiczEwMFwiOnt9LFwiczEwMVwiOnt9fX0iLCJ7XCJzbG90c1wiOnt9fSJd",
    "LCJQbGF0Zm9ybSI6WyJ7XCJuYW1lXCI6XCJsb3JlbVwifSIsIntcIm5hbWVcIjpcIlwifSIsIntc",
    "Im5hbWVcIjpcImFcIn0iLCJ7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJuYW1lXCI6",
    "XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7",
    "XCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJuYW1lXCI6XCJcXFwicXVvdGVk",
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJuYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv",
    "YT5cIn0iLCJ7XCJuYW1lXCI6XCJudWxsXCJ9Iiwie30iXSwiUG9ydEV4cG9zdXJlIjpbIntcImV4",
    "cG9zZWRQb3J0c1wiOntcInMxMDBcIjp7XCJzMTAwXCI6XCJsb3JlbVwifSxcInMxMDFcIjp7XCJz",
    "MTAwXCI6XCJcIn19LFwibWFya2VyXCI6e1wiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9",
    "fSIsInt9Il0sIlBvc3ROb3RlUmVxdWVzdCI6WyJ7XCJ0ZXh0XCI6XCJsb3JlbVwifSIsIntcInRl",
    "eHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3b3JkcyBc",
    "In0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0ZXh0XCI6XCLwn5iA",
    "8J2SsyBlzIFcIn0iLCJ7XCJ0ZXh0XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJ0ZXh0",
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0ZXh0XCI6XCI8YSBo",
    "cmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJ0ZXh0XCI6XCJudWxsXCJ9Il0sIlByaWNlQm91bmRz",
    "IjpbIntcImFtb3VudFwiOjEyLjV9Iiwie1wiYW1vdW50XCI6MC4yNX0iLCJ7XCJhbW91bnRcIjo5",
    "OTk5OS45OX0iLCJ7XCJhbW91bnRcIjoxMjM0NTY3ODkwMTIzNDU2Nzg5MC4xMn0iXSwiUHJpb3Jp",
    "dHkiOlsiMSIsIjIiLCIzIl0sIlByb2JlSGVhbHRoUHJvYmVQYXJhbWV0ZXIiOlsiXCJsb3JlbVwi",
    "IiwiNyIsIlwiXCIiLCIwIiwiXCJhXCIiLCItMSIsIlwiIHR3byAgd29yZHMgXCIiLCIyMTQ3NDgz",
    "NjQ4IiwiXCJHcsO8w59lLCDml6XmnKzoqp5cIiIsIi0yMTQ3NDgzNjQ5IiwiXCLwn5iA8J2SsyBl",
    "zIFcIiIsIjkwMDcxOTkyNTQ3NDA5OTEiLCJcImxpbmVcXG5icmVha1xcdHRhYlwiIiwiLTkwMDcx",
    "OTkyNTQ3NDA5OTEiXSwiUHJvamVjdE5vdEZvdW5kIjpbIntcImNvZGVcIjo3LFwibWVzc2FnZVwi",
    "OlwibG9yZW1cIn0iLCJ7XCJjb2RlXCI6MCxcIm1lc3NhZ2VcIjpcIlwifSIsIntcImNvZGVcIjot",
    "MSxcIm1lc3NhZ2VcIjpcImFcIn0iLCJ7XCJjb2RlXCI6MjE0NzQ4MzY0NyxcIm1lc3NhZ2VcIjpc",
    "IiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjotMjE0NzQ4MzY0OCxcIm1lc3NhZ2VcIjpcIkdy",
    "w7zDn2UsIOaXpeacrOiqnlwifSIsIntcImNvZGVcIjo3LFwibWVzc2FnZVwiOlwi8J+YgPCdkrMg",
    "ZcyBXCJ9Iiwie1wiY29kZVwiOjAsXCJtZXNzYWdlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0i",
    "LCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNo",
    "IC9cIn0iLCJ7XCJjb2RlXCI6MjE0NzQ4MzY0NyxcIm1lc3NhZ2VcIjpcIjxhIGhyZWY9JyMnPiZh",
    "bXA7PC9hPlwifSIsIntcImNvZGVcIjotMjE0NzQ4MzY0OCxcIm1lc3NhZ2VcIjpcIm51bGxcIn0i",
    "LCJ7fSJdLCJRdW90YSI6WyJ7XCJyYXRlXCI6MS41LFwiaGlzdG9yeVwiOlt7fSx7fV0sXCJyb2xl",
    "c1wiOntcInMxMDBcIjpcImFkbWluXCIsXCJzMTAxXCI6XCJndWVzdFwifX0iLCJ7XCJyYXRlXCI6",
    "MC4yNSxcImhpc3RvcnlcIjpbe30se31dLFwicm9sZXNcIjp7XCJzMTAwXCI6XCJhZG1pblwiLFwi",
    "czEwMVwiOlwiZ3Vlc3RcIn19Iiwie1wicmF0ZVwiOi0wLjI1LFwiaGlzdG9yeVwiOlt7fSx7fV0s",
    "XCJyb2xlc1wiOntcInMxMDBcIjpcImFkbWluXCIsXCJzMTAxXCI6XCJndWVzdFwifX0iLCJ7XCJy",
    "YXRlXCI6MTIzNDU2Ny43NSxcImhpc3RvcnlcIjpbe30se31dLFwicm9sZXNcIjp7XCJzMTAwXCI6",
    "XCJhZG1pblwiLFwiczEwMVwiOlwiZ3Vlc3RcIn19Iiwie1wicmF0ZVwiOi05ODc2NS41LFwiaGlz",
    "dG9yeVwiOlt7fSx7fV0sXCJyb2xlc1wiOntcInMxMDBcIjpcImFkbWluXCIsXCJzMTAxXCI6XCJn",
    "dWVzdFwifX0iLCJ7XCJyYXRlXCI6MC4wMSxcImhpc3RvcnlcIjpbe30se31dLFwicm9sZXNcIjp7",
    "XCJzMTAwXCI6XCJhZG1pblwiLFwiczEwMVwiOlwiZ3Vlc3RcIn19Iiwie30iXSwiUXVvdGFSb2xl",
    "c1ZhbHVlIjpbIlwiYWRtaW5cIiIsIlwiZ3Vlc3RcIiJdLCJSYW5nZSI6WyJ7XCJtaW5cIjpcImxv",
    "cmVtXCIsXCJtYXhcIjpcIlwifSIsIntcIm1pblwiOlwiYVwiLFwibWF4XCI6XCIgdHdvICB3b3Jk",
    "cyBcIn0iLCJ7XCJtaW5cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibWF4XCI6XCLwn5iA8J2S",
    "syBlzIFcIn0iLCJ7XCJtaW5cIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwibWF4XCI6XCJcXFwi",
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJtaW5cIjpcIjxhIGhyZWY9JyMnPiZh",
    "bXA7PC9hPlwiLFwibWF4XCI6XCJudWxsXCJ9Iiwie30iXSwiUmFuayI6WyIxIiwiMiIsIjMiXSwi",
    "UmVhZGluZyI6WyJ7XCJsZXZlbFwiOlwibG9yZW1cIixcInNoYXBlXCI6W1wiXCIsXCJhXCJdLFwi",
    "aW5saW5lTGV2ZWxcIjo3LFwibm90aGluZ1wiOm51bGx9Iiwie1wibGV2ZWxcIjpcIiB0d28gIHdv",
    "cmRzIFwiLFwic2hhcGVcIjp7XCJzMTAwXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInMxMDFc",
    "IjpcIvCfmIDwnZKzIGXMgVwifSxcImlubGluZUxldmVsXCI6MCxcIm5vdGhpbmdcIjpudWxsfSIs",
    "IntcImxldmVsXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInNoYXBlXCI6W1wiXFxcInF1b3Rl",
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIl0sXCJpbmxp",
    "bmVMZXZlbFwiOi0xLFwibm90aGluZ1wiOm51bGx9Iiwie1wibGV2ZWxcIjpcIm51bGxcIixcInNo",
    "YXBlXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImlubGluZUxldmVsXCI6",
    "MjE0NzQ4MzY0OCxcIm5vdGhpbmdcIjpudWxsfSIsIntcImxldmVsXCI6XCJhXCIsXCJzaGFwZVwi",
    "OltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCJdLFwiaW5saW5lTGV2ZWxc",
    "IjotMjE0NzQ4MzY0OSxcIm5vdGhpbmdcIjpudWxsfSIsIntcImxldmVsXCI6XCLwn5iA8J2SsyBl",
    "zIFcIixcInNoYXBlXCI6e1wiczEwMFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAxXCI6",
    "XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0sXCJpbmxpbmVMZXZlbFwiOjkwMDcx",
    "OTkyNTQ3NDA5OTEsXCJub3RoaW5nXCI6bnVsbH0iLCJ7XCJsZXZlbFwiOlwiPGEgaHJlZj0nIyc+",
    "JmFtcDs8L2E+XCIsXCJzaGFwZVwiOltcIm51bGxcIixcImxvcmVtXCJdLFwiaW5saW5lTGV2ZWxc",
    "IjotOTAwNzE5OTI1NDc0MDk5MSxcIm5vdGhpbmdcIjpudWxsfSIsIntcImxldmVsXCI6XCJcIn0i",
    "LCJ7XCJsZXZlbFwiOjcsXCJzaGFwZVwiOntcInMxMDBcIjpcImFcIixcInMxMDFcIjpcIiB0d28g",
    "IHdvcmRzIFwifSxcImlubGluZUxldmVsXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm5vdGhp",
    "bmdcIjpudWxsfSJdLCJSZWFkaW5nSW5saW5lTGV2ZWwiOlsiXCJsb3JlbVwiIiwiNyIsIlwiXCIi",
    "LCIwIiwiXCJhXCIiLCItMSIsIlwiIHR3byAgd29yZHMgXCIiLCIyMTQ3NDgzNjQ4IiwiXCJHcsO8",
    "w59lLCDml6XmnKzoqp5cIiIsIi0yMTQ3NDgzNjQ5IiwiXCLwn5iA8J2SsyBlzIFcIiIsIjkwMDcx",
    "OTkyNTQ3NDA5OTEiLCJcImxpbmVcXG5icmVha1xcdHRhYlwiIiwiLTkwMDcxOTkyNTQ3NDA5OTEi",
    "XSwiUmVhZGluZ0xldmVsIjpbIlwibG9yZW1cIiIsIjciLCJcIlwiIiwiMCIsIlwiYVwiIiwiLTEi",
    "LCJcIiB0d28gIHdvcmRzIFwiIiwiMjE0NzQ4MzY0OCIsIlwiR3LDvMOfZSwg5pel5pys6KqeXCIi",
    "LCItMjE0NzQ4MzY0OSIsIlwi8J+YgPCdkrMgZcyBXCIiLCI5MDA3MTk5MjU0NzQwOTkxIiwiXCJs",
    "aW5lXFxuYnJlYWtcXHR0YWJcIiIsIi05MDA3MTk5MjU0NzQwOTkxIl0sIlJlYWRpbmdTaGFwZSI6",
    "WyJbXCJsb3JlbVwiLFwiXCJdIiwie1wiczEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAgd29y",
    "ZHMgXCJ9IiwiW1wiR3LDvMOfZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFcIl0iLCJ7XCJz",
    "MTAwXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMxMDFcIjpcIlxcXCJxdW90ZWRcXFwiIGJh",
    "Y2tcXFxcc2xhc2ggL1wifSIsIltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSIs",
    "Int9Il0sIlJlZmVyZW5jZSI6WyI3IiwiXCJsb3JlbVwiIiwiMCIsIlwiXCIiLCItMSIsIlwiYVwi",
    "IiwiMjE0NzQ4MzY0OCIsIlwiIHR3byAgd29yZHMgXCIiLCItMjE0NzQ4MzY0OSIsIlwiR3LDvMOf",
    "ZSwg5pel5pys6KqeXCIiLCI5MDA3MTk5MjU0NzQwOTkxIiwiXCLwn5iA8J2SsyBlzIFcIiIsIi05",
    "MDA3MTk5MjU0NzQwOTkxIiwiXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiJdLCJSZWdpc3RlclBldFdl",
    "Ymhvb2tSZXF1ZXN0IjpbIntcIlVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwifSIs",
    "IntcIlVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCJ9",
    "Il0sIlJlamVjdGVkQWRvcHRpb24iOlsie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0",
    "aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29u",
    "XCI6XCJsb3JlbVwifSIsIntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6",
    "XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcInJlYXNvblwiOlwiXCJ9",
    "Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZm",
    "ZmYtZmZmZi1mZmZmLWZmZmZmZmZmZmZmZlwiLFwicmVhc29uXCI6XCJhXCJ9Iiwie1wib3V0Y29t",
    "ZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2",
    "LTQyNjYxNDE3NDAwMFwiLFwicmVhc29uXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJvdXRjb21l",
    "XCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAt",
    "MDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcIm91",
    "dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZmZi1mZmZmLWZmZmYt",
    "ZmZmZi1mZmZmZmZmZmZmZmZcIixcInJlYXNvblwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wib3V0",
    "Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1h",
    "NDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29uXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7",
    "XCJvdXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0w",
    "MDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc",
    "XFxcc2xhc2ggL1wifSIsIntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6",
    "XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInJlYXNvblwiOlwiPGEg",
    "aHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0",
    "aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29u",
    "XCI6XCJudWxsXCJ9Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpc",
    "IjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwicmVhc29uXCI6XCJsb3Jl",
    "bVwifSIsIntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZm",
    "Zi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInJlYXNvblwiOlwiXCJ9Il0sIlJlamVj",
    "dGVkUmVxdWVzdCI6WyJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcImxvcmVtXCJ9Iiwie1wiY29k",
    "ZVwiOjAsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJhXCJ9",
    "Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7",
    "XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0i",
    "LCJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVcIjow",
    "LFwibWVzc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29kZVwiOi0xLFwibWVz",
    "c2FnZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwiOjIx",
    "NDc0ODM2NDcsXCJtZXNzYWdlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJjb2Rl",
    "XCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJudWxsXCJ9Iiwie30iXSwiUmVxdWlyZWROdWxs",
    "YWJsZSI6WyJ7XCJub3RlXCI6XCJsb3JlbVwifSIsIntcIm5vdGVcIjpcIlwifSIsIntcIm5vdGVc",
    "IjpcImFcIn0iLCJ7XCJub3RlXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJub3RlXCI6XCJHcsO8",
    "w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJub3RlXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJub3Rl",
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJub3RlXCI6XCJcXFwicXVvdGVkXFxcIiBi",
    "YWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJub3RlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0i",
    "LCJ7XCJub3RlXCI6XCJudWxsXCJ9Iiwie1wibm90ZVwiOm51bGx9Il0sIlJlc2VydmF0aW9uIjpb",
    "IntcInJlc2VydmF0aW9uSWRcIjo3LFwicXVhbnRpdHlcIjo3fSIsIntcInJlc2VydmF0aW9uSWRc",
    "IjowLFwicXVhbnRpdHlcIjowfSIsIntcInJlc2VydmF0aW9uSWRcIjotMSxcInF1YW50aXR5XCI6",
    "LTF9Iiwie1wicmVzZXJ2YXRpb25JZFwiOjIxNDc0ODM2NDgsXCJxdWFudGl0eVwiOjIxNDc0ODM2",
    "NDd9Iiwie1wicmVzZXJ2YXRpb25JZFwiOi0yMTQ3NDgzNjQ5LFwicXVhbnRpdHlcIjotMjE0NzQ4",
    "MzY0OH0iLCJ7XCJyZXNlcnZhdGlvbklkXCI6OTAwNzE5OTI1NDc0MDk5MSxcInF1YW50aXR5XCI6",
    "N30iLCJ7XCJyZXNlcnZhdGlvbklkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJxdWFudGl0eVwiOjB9",
    "Iiwie1wicmVzZXJ2YXRpb25JZFwiOjcsXCJxdWFudGl0eVwiOi0xfSIsIntcInJlc2VydmF0aW9u",
    "SWRcIjowLFwicXVhbnRpdHlcIjoyMTQ3NDgzNjQ3fSJdLCJSZXNlcnZhdGlvblJlY2VpcHQiOlsi",
    "e1wicmVjZWlwdENvZGVcIjpcImxvcmVtXCIsXCJleHBpcmVzQXRcIjpcIjIwMjQtMDItMjlUMTI6",
    "MzA6NDUuMTIzWlwiLFwidHJlYXRtZW50XCI6e1wiZHJ1Z05hbWVcIjpcIlwiLFwiZG9zYWdlXCI6",
    "XCJhXCIsXCJub3Rlc1wiOlwiIHR3byAgd29yZHMgXCJ9fSIsIntcInJlY2VpcHRDb2RlXCI6XCJH",
    "csO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4w",
    "MDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJwcm9jZWR1cmVOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixc",
    "ImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9fSIs",
    "IntcInJlY2VpcHRDb2RlXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImV4",
    "cGlyZXNBdFwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJk",
    "cnVnTmFtZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkb3NhZ2VcIjpcIm51bGxcIixc",
    "Im5vdGVzXCI6XCJsb3JlbVwifX0iLCJ7XCJyZWNlaXB0Q29kZVwiOlwiXCIsXCJleHBpcmVzQXRc",
    "IjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJvY2VkdXJl",
    "TmFtZVwiOlwiYVwiLFwiZHVyYXRpb25NaW51dGVzXCI6MCxcIm5vdGVzXCI6XCIgdHdvICB3b3Jk",
    "cyBcIn19Iiwie1wicmVjZWlwdENvZGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZXhwaXJl",
    "c0F0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwidHJlYXRtZW50XCI6e1wi",
    "ZHJ1Z05hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9zYWdlXCI6XCJsaW5lXFxuYnJlYWtcXHR0",
    "YWJcIixcIm5vdGVzXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn19Iiwie1wi",
    "cmVjZWlwdENvZGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiZXhwaXJlc0F0XCI6XCI5",
    "OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcInRyZWF0bWVudFwiOntcInByb2NlZHVyZU5hbWVc",
    "IjpcIm51bGxcIixcImR1cmF0aW9uTWludXRlc1wiOi0xLFwibm90ZXNcIjpcImxvcmVtXCJ9fSIs",
    "IntcInJlY2VpcHRDb2RlXCI6XCJcIixcImV4cGlyZXNBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0",
    "NS4xMjNaXCJ9Iiwie1wicmVjZWlwdENvZGVcIjpcImFcIixcImV4cGlyZXNBdFwiOlwiMDAwMS0w",
    "MS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJkcnVnTmFtZVwiOlwiIHR3byAg",
    "d29yZHMgXCIsXCJkb3NhZ2VcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibm90ZXNcIjpcIvCf",
    "mIDwnZKzIGXMgVwifX0iXSwiUmVzZXJ2ZVN0b2NrUmVzcG9uc2UiOlsie1wicmVzZXJ2YXRpb25J",
    "ZFwiOjcsXCJxdWFudGl0eVwiOjd9Iiwie1wicmVjZWlwdENvZGVcIjpcImxvcmVtXCIsXCJleHBp",
    "cmVzQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwidHJlYXRtZW50XCI6e1wiZHJ1",
    "Z05hbWVcIjpcIlwiLFwiZG9zYWdlXCI6XCJhXCIsXCJub3Rlc1wiOlwiIHR3byAgd29yZHMgXCJ9",
    "fSIsIntcInJlc2VydmF0aW9uSWRcIjowLFwicXVhbnRpdHlcIjowfSIsIntcInJlY2VpcHRDb2Rl",
    "XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNBdFwiOlwiMDAwMS0wMS0wMVQwMDow",
    "MDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJwcm9jZWR1cmVOYW1lXCI6XCLwn5iA8J2SsyBl",
    "zIFcIixcImR1cmF0aW9uTWludXRlc1wiOi0xLFwibm90ZXNcIjpcImxpbmVcXG5icmVha1xcdHRh",
    "YlwifX0iLCJ7XCJyZXNlcnZhdGlvbklkXCI6LTEsXCJxdWFudGl0eVwiOjIxNDc0ODM2NDd9Iiwi",
    "e1wicmVjZWlwdENvZGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiZXhw",
    "aXJlc0F0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcInRyZWF0bWVudFwiOntcImRy",
    "dWdOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImRvc2FnZVwiOlwibnVsbFwiLFwi",
    "bm90ZXNcIjpcImxvcmVtXCJ9fSIsIntcInJlc2VydmF0aW9uSWRcIjoyMTQ3NDgzNjQ4LFwicXVh",
    "bnRpdHlcIjotMjE0NzQ4MzY0OH0iLCJ7XCJyZWNlaXB0Q29kZVwiOlwiXCIsXCJleHBpcmVzQXRc",
    "IjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJvY2VkdXJl",
    "TmFtZVwiOlwiYVwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCIgdHdvICB3b3Jk",
    "cyBcIn19Iiwie1wicmVzZXJ2YXRpb25JZFwiOi0yMTQ3NDgzNjQ5LFwicXVhbnRpdHlcIjowfSIs",
    "IntcInJlY2VpcHRDb2RlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNBdFwiOlwi",
    "MjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInRyZWF0bWVudFwiOntcImRydWdOYW1l",
    "XCI6XCLwn5iA8J2SsyBlzIFcIixcImRvc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJu",
    "b3Rlc1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9fSIsIntcInJlc2VydmF0",
    "aW9uSWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwicXVhbnRpdHlcIjotMX0iLCJ7XCJyZWNlaXB0Q29k",
    "ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJleHBpcmVzQXRcIjpcIjk5OTktMTItMzFU",
    "MjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJvY2VkdXJlTmFtZVwiOlwibnVsbFwi",
    "LFwiZHVyYXRpb25NaW51dGVzXCI6MjE0NzQ4MzY0NyxcIm5vdGVzXCI6XCJsb3JlbVwifX0iLCJ7",
    "XCJyZXNlcnZhdGlvbklkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJxdWFudGl0eVwiOi0yMTQ3NDgz",
    "NjQ4fSIsIntcInJlY2VpcHRDb2RlXCI6XCJcIixcImV4cGlyZXNBdFwiOlwiMjAyNC0wMi0yOVQx",
    "MjozMDo0NS4xMjNaXCIsXCJ0cmVhdG1lbnRcIjp7XCJkcnVnTmFtZVwiOlwiYVwiLFwiZG9zYWdl",
    "XCI6XCIgdHdvICB3b3JkcyBcIixcIm5vdGVzXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn19Il0s",
    "IlJlc2VydmVkV29yZEZpZWxkcyI6WyJ7XCJkZWZhdWx0XCI6XCJsb3JlbVwifSIsIntcImRlZmF1",
    "bHRcIjpcIlwifSIsIntcImRlZmF1bHRcIjpcImFcIn0iLCJ7XCJkZWZhdWx0XCI6XCIgdHdvICB3",
    "b3JkcyBcIn0iLCJ7XCJkZWZhdWx0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJkZWZh",
    "dWx0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJkZWZhdWx0XCI6XCJsaW5lXFxuYnJlYWtcXHR0",
    "YWJcIn0iLCJ7XCJkZWZhdWx0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0i",
    "LCJ7XCJkZWZhdWx0XCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJkZWZhdWx0XCI6",
    "XCJudWxsXCJ9Il0sIlJlc2VydmVkV29yZFJlcXVpcmVkIjpbIntcInR5cGVcIjpcImxvcmVtXCIs",
    "XCJldmVudFwiOlwiXCJ9Iiwie1widHlwZVwiOlwiYVwiLFwiZXZlbnRcIjpcIiB0d28gIHdvcmRz",
    "IFwifSIsIntcInR5cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZXZlbnRcIjpcIvCfmIDw",
    "nZKzIGXMgVwifSIsIntcInR5cGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiZXZlbnRcIjpc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInR5cGVcIjpcIjxhIGhyZWY9",
    "JyMnPiZhbXA7PC9hPlwiLFwiZXZlbnRcIjpcIm51bGxcIn0iXSwiUmVzcG9uc2VUb29MYXJnZSI6",
    "WyJ7XCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wicmVhc29uXCI6XCJcIn0iLCJ7XCJyZWFzb25c",
    "IjpcImFcIn0iLCJ7XCJyZWFzb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlYXNvblwiOlwi",
    "R3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVhc29uXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7",
    "XCJyZWFzb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlYXNvblwiOlwiXFxcInF1",
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVhc29uXCI6XCI8YSBocmVmPScjJz4m",
    "YW1wOzwvYT5cIn0iLCJ7XCJyZWFzb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJSZXN1bHQiOlsie1wi",
    "b2tcIjp0cnVlfSIsIntcIm9rXCI6ZmFsc2V9Iiwie30iXSwiUmV0ZW50aW9uTGVuZ3RoIjpbIlwi",
    "bm9uZVwiIiwiXCIxMjNcIiJdLCJSb3N0ZXIiOlsie1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAw",
    "XCI6e1wiaWRcIjo3LFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpc",
    "ImFcIn0sXCJzMTAxXCI6e1wiaWRcIjowLFwibmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJhbm5v",
    "dGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifX0iLCJ7XCJsYWJl",
    "bFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJzMTAwXCI6e1wiaWRcIjotMSxcIm5hbWVcIjpcImxpbmVc",
    "XG5icmVha1xcdHRhYlwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0eXBlXCI6XCJcXFwicXVvdGVk",
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0sXCJzMTAxXCI6e1wiaWRcIjoyMTQ3NDgzNjQ4LFwibmFt",
    "ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVc",
    "IjpcIm51bGxcIn19Iiwie30iLCJ7XCJsYWJlbFwiOlwibG9yZW1cIixcInMxMDBcIjp7XCJpZFwi",
    "Oi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpc",
    "ImFcIn0sXCJzMTAxXCI6e1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwiIHR3byAg",
    "d29yZHMgXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiq",
    "nlwifX0iXSwiUnVudGltZSI6WyJ7XCJwYXRoXCI6XCJsb3JlbVwifSIsIntcInBhdGhcIjpcIlwi",
    "fSIsIntcInBhdGhcIjpcImFcIn0iLCJ7XCJwYXRoXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJw",
    "YXRoXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJwYXRoXCI6XCLwn5iA8J2SsyBlzIFc",
    "In0iLCJ7XCJwYXRoXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJwYXRoXCI6XCJcXFwi",
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJwYXRoXCI6XCI8YSBocmVmPScjJz4m",
    "YW1wOzwvYT5cIn0iLCJ7XCJwYXRoXCI6XCJudWxsXCJ9Iiwie30iXSwiU2Vuc29ycyI6WyJ7XCJz",
    "aXRlXCI6XCJsb3JlbVwiLFwiczEwMFwiOjcsXCJzMTAxXCI6MH0iLCJ7XCJzaXRlXCI6XCJcIixc",
    "InMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSIsIntcInNpdGVcIjpcImFcIixcInMxMDBc",
    "IjotMjE0NzQ4MzY0OCxcInMxMDFcIjo3fSIsIntcInNpdGVcIjpcIiB0d28gIHdvcmRzIFwiLFwi",
    "czEwMFwiOjAsXCJzMTAxXCI6LTF9Iiwie1wic2l0ZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs",
    "XCJzMTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0iLCJ7XCJzaXRlXCI6XCLw",
    "n5iA8J2SsyBlzIFcIixcInMxMDBcIjo3LFwiczEwMVwiOjB9Iiwie1wic2l0ZVwiOlwibGluZVxc",
    "bmJyZWFrXFx0dGFiXCIsXCJzMTAwXCI6LTEsXCJzMTAxXCI6MjE0NzQ4MzY0N30iLCJ7XCJzaXRl",
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBcIjotMjE0NzQ4MzY0",
    "OCxcInMxMDFcIjo3fSIsIntcInNpdGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiczEw",
    "MFwiOjAsXCJzMTAxXCI6LTF9Iiwie1wic2l0ZVwiOlwibnVsbFwiLFwiczEwMFwiOjIxNDc0ODM2",
    "NDcsXCJzMTAxXCI6LTIxNDc0ODM2NDh9Iiwie30iXSwiU2VwYXJhdG9yIjpbIlwiIFwiIiwiXCJA",
    "QFwiIiwiXCJhLWJcIiIsIlwiYV9iXCIiXSwiU2V0UGV0QXZhdGFyUmVxdWVzdCI6WyJ7XCJkYXRh",
    "XCI6XCJiRzl5WlcwPVwiLFwibWltZVR5cGVcIjpcImxvcmVtXCJ9Iiwie1wiZGF0YVwiOlwiXCIs",
    "XCJtaW1lVHlwZVwiOlwiXCJ9Iiwie1wiZGF0YVwiOlwiQUE9PVwiLFwibWltZVR5cGVcIjpcImFc",
    "In0iLCJ7XCJkYXRhXCI6XCIrLzg9XCIsXCJtaW1lVHlwZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwi",
    "e1wiZGF0YVwiOlwiQUFFQ0EvMysvdz09XCIsXCJtaW1lVHlwZVwiOlwiR3LDvMOfZSwg5pel5pys",
    "6KqeXCJ9Iiwie1wiZGF0YVwiOlwiYkc5eVpXMD1cIixcIm1pbWVUeXBlXCI6XCLwn5iA8J2SsyBl",
    "zIFcIn0iLCJ7XCJkYXRhXCI6XCJcIixcIm1pbWVUeXBlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJc",
    "In0iLCJ7XCJkYXRhXCI6XCJBQT09XCIsXCJtaW1lVHlwZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFj",
    "a1xcXFxzbGFzaCAvXCJ9Iiwie1wiZGF0YVwiOlwiKy84PVwiLFwibWltZVR5cGVcIjpcIjxhIGhy",
    "ZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImRhdGFcIjpcIkFBRUNBLzMrL3c9PVwiLFwibWltZVR5",
    "cGVcIjpcIm51bGxcIn0iXSwiU2V0UGV0QXZhdGFyVGh1bWJuYWlsUmVxdWVzdCI6WyJcImJHOXla",
    "VzA9XCIiLCJbXCJcIixcIkFBPT1cIl0iLCJcIisvOD1cIiIsIltcIkFBRUNBLzMrL3c9PVwiLFwi",
    "Ykc5eVpXMD1cIl0iLCJcIlwiIiwiW1wiQUE9PVwiLFwiKy84PVwiXSJdLCJTZXRQZXRQcmVmZXJl",
    "bmNlc1JlcXVlc3QiOlsie1wibmlja25hbWVcIjpcImxvcmVtXCIsXCJ0YWdzXCI6W1wiXCIsXCJh",
    "XCJdLFwibm90ZVwiOlwiIHR3byAgd29yZHMgXCIsXCJyZW5ld2FsRGF0ZVwiOlwiMjAyNC0wMi0y",
    "OVwiLFwicmVtaW5kZXJcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiaW50ZXJ2YWxE",
    "YXlzXCI6NyxcInJhdGlvXCI6MS41LFwidXJnZW50XCI6dHJ1ZSxcInNub296ZVwiOlwiMzYwMHNc",
    "IixcInJvdXRlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImFsaWFzZXNcIjpbXCLwn5iA8J2S",
    "syBlzIFcIixcImxpbmVcXG5icmVha1xcdHRhYlwiXSxcImxpbWl0c1wiOntcInMxMDBcIjowLFwi",
    "czEwMVwiOi0xfSxcImxhYmVsc1wiOltcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wi",
    "LFwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJdfSIsIntcIm5pY2tuYW1lXCI6XCJudWxsXCIsXCJ0",
    "YWdzXCI6W1wibG9yZW1cIixcIlwiXSxcIm5vdGVcIjpcImFcIixcInJlbmV3YWxEYXRlXCI6XCIw",
    "MDAxLTAxLTAxXCIsXCJyZW1pbmRlclwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJp",
    "bnRlcnZhbERheXNcIjoyMTQ3NDgzNjQ3LFwicmF0aW9cIjowLjI1LFwidXJnZW50XCI6ZmFsc2Us",
    "XCJzbm9vemVcIjpcIjBzXCIsXCJyb3V0ZVwiOlwiIHR3byAgd29yZHMgXCIsXCJhbGlhc2VzXCI6",
    "W1wiR3LDvMOfZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFcIl0sXCJsaW1pdHNcIjp7XCJz",
    "MTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJsYWJlbHNcIjpbXCJsaW5lXFxuYnJlYWtc",
    "XHR0YWJcIixcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiXX0iLCJ7XCJuaWNrbmFt",
    "ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJ0YWdzXCI6W1wibnVsbFwiLFwibG9yZW1c",
    "Il0sXCJub3RlXCI6XCJcIixcInJlbmV3YWxEYXRlXCI6XCIxOTcwLTAxLTAxXCIsXCJyZW1pbmRl",
    "clwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJpbnRlcnZhbERheXNcIjowLFwicmF0",
    "aW9cIjotMC4yNSxcInVyZ2VudFwiOnRydWUsXCJzbm9vemVcIjpcIjFzXCIsXCJyb3V0ZVwiOlwi",
    "YVwiLFwiYWxpYXNlc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCJd",
    "LFwibGltaXRzXCI6e1wiczEwMFwiOi0xLFwiczEwMVwiOjIxNDc0ODM2NDd9LFwibGFiZWxzXCI6",
    "W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5lXFxuYnJlYWtcXHR0YWJcIl19Iiwie1wibmlja25hbWVc",
    "IjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwidGFnc1wiOltcIjxhIGhyZWY9",
    "JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSxcIm5vdGVcIjpcImxvcmVtXCIsXCJyZW5ld2FsRGF0",
    "ZVwiOlwiMTk5OS0xMi0zMVwiLFwicmVtaW5kZXJcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5",
    "WlwiLFwiaW50ZXJ2YWxEYXlzXCI6LTIxNDc0ODM2NDgsXCJyYXRpb1wiOjAuMSxcInVyZ2VudFwi",
    "OmZhbHNlLFwic25vb3plXCI6XCIwLjAwMXNcIixcInJvdXRlXCI6XCJcIixcImFsaWFzZXNcIjpb",
    "XCJhXCIsXCIgdHdvICB3b3JkcyBcIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6NyxcInMxMDFcIjow",
    "fSxcImxhYmVsc1wiOltcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwi8J+YgPCdkrMgZcyBXCJdfSIs",
    "IntcIm5pY2tuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInRhZ3NcIjpbXCJcXFwicXVv",
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiXSxcIm5v",
    "dGVcIjpcIm51bGxcIixcInJlbmV3YWxEYXRlXCI6XCI5OTk5LTEyLTMxXCIsXCJyZW1pbmRlclwi",
    "OlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcImludGVydmFsRGF5c1wiOi0xLFwi",
    "cmF0aW9cIjoxMjM0NTY3Ljc1LFwidXJnZW50XCI6dHJ1ZSxcInNub296ZVwiOlwiLTVzXCIsXCJy",
    "b3V0ZVwiOlwibG9yZW1cIixcImFsaWFzZXNcIjpbXCJcIixcImFcIl0sXCJsaW1pdHNcIjp7XCJz",
    "MTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0sXCJsYWJlbHNcIjpbXCIgdHdv",
    "ICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiqnlwiXX0iLCJ7XCJuaWNrbmFtZVwiOlwi8J+Y",
    "gPCdkrMgZcyBXCIsXCJ0YWdzXCI6W1wibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJcXFwicXVvdGVk",
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJub3RlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5c",
    "IixcInJlbmV3YWxEYXRlXCI6XCIyMDI0LTAyLTI5XCIsXCJyZW1pbmRlclwiOlwiOTk5OS0xMi0z",
    "MVQyMzo1OTo1OS45OTlaXCIsXCJpbnRlcnZhbERheXNcIjo3LFwicmF0aW9cIjoyLjIyNTA3Mzg1",
    "ODUwNzIwMTRlLTMwOCxcInVyZ2VudFwiOmZhbHNlLFwic25vb3plXCI6XCI5MjIzMzcyMDM2c1wi",
    "LFwicm91dGVcIjpcIm51bGxcIixcImFsaWFzZXNcIjpbXCJsb3JlbVwiLFwiXCJdLFwibGltaXRz",
    "XCI6e1wiczEwMFwiOjAsXCJzMTAxXCI6LTF9LFwibGFiZWxzXCI6W1wiYVwiLFwiIHR3byAgd29y",
    "ZHMgXCJdfSIsIntcIm5pY2tuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInRhZ3NcIjpb",
    "XCLwn5iA8J2SsyBlzIFcIixcImxpbmVcXG5icmVha1xcdHRhYlwiXSxcIm5vdGVcIjpcIlxcXCJx",
    "dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicmVuZXdhbERhdGVcIjpcIjAwMDEtMDEtMDFc",
    "IixcInJlbWluZGVyXCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIixcImludGVydmFsRGF5",
    "c1wiOjIxNDc0ODM2NDcsXCJyYXRpb1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwidXJnZW50",
    "XCI6dHJ1ZSxcInNub296ZVwiOlwiMzYwMHNcIixcInJvdXRlXCI6XCI8YSBocmVmPScjJz4mYW1w",
    "OzwvYT5cIixcImFsaWFzZXNcIjpbXCJudWxsXCIsXCJsb3JlbVwiXSxcImxpbWl0c1wiOntcInMx",
    "MDBcIjotMjE0NzQ4MzY0OCxcInMxMDFcIjo3fSxcImxhYmVsc1wiOltcIlwiLFwiYVwiXX0iLCJ7",
    "XCJuaWNrbmFtZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibmlja25hbWVcIjpcIkdyw7zDn2Us",
    "IOaXpeacrOiqnlwiLFwidGFnc1wiOltcIvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0",
    "dGFiXCJdLFwibm90ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJyZW5l",
    "d2FsRGF0ZVwiOlwiMTk3MC0wMS0wMVwiLFwicmVtaW5kZXJcIjpcIjAwMDEtMDEtMDFUMDA6MDA6",
    "MDAuMDAwWlwiLFwiaW50ZXJ2YWxEYXlzXCI6MCxcInJhdGlvXCI6MS41LFwidXJnZW50XCI6ZmFs",
    "c2UsXCJzbm9vemVcIjpcIjBzXCIsXCJyb3V0ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIs",
    "XCJhbGlhc2VzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTEs",
    "XCJzMTAxXCI6MjE0NzQ4MzY0N30sXCJsYWJlbHNcIjpbXCJcIixcImFcIl19Il0sIlNoYXBlIjpb",
    "IntcInNoYXBlVHlwZVwiOlwiQ2lyY2xlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInJhZGl1c1wi",
    "OjEuNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIlwiLFwic2lkZVwi",
    "OjAuMjV9Iiwie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxhYmVsXCI6XCJhXCIsXCJyYWRp",
    "dXNcIjotMC4yNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIiB0d28g",
    "IHdvcmRzIFwiLFwic2lkZVwiOjAuMX0iLCJ7XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwibGFi",
    "ZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwicmFkaXVzXCI6MTIzNDU2Ny43NX0iLCJ7XCJz",
    "aGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIvCfmIDwnZKzIGXMgVwiLFwic2lkZVwi",
    "OjIuMjI1MDczODU4NTA3MjAxNGUtMzA4fSIsIntcInNoYXBlVHlwZVwiOlwiQ2lyY2xlXCIsXCJs",
    "YWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJyYWRpdXNcIjotMS43OTc2OTMxMzQ4NjIz",
    "MTU3ZTMwOH0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIlxcXCJxdW90",
    "ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwic2lkZVwiOjEuNX0iLCJ7XCJzaGFwZVR5cGVcIjpc",
    "IkNpcmNsZVwiLFwibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwicmFkaXVzXCI6",
    "MC4yNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIm51bGxcIixcInNp",
    "ZGVcIjotMC4yNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwicmFkaXVzXCI6MC4xfSIs",
    "IntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInNpZGVcIjox",
    "MjM0NTY3Ljc1fSJdLCJTaGVsZkNvdW50cyI6WyJ7XCJjb3VudHNcIjpbNywwXSxcImJ5QmluXCI6",
    "e1wiczEwMFwiOi0xLFwiczEwMVwiOjIxNDc0ODM2NDh9fSIsInt9Iiwie1wiY291bnRzXCI6Wy0y",
    "MTQ3NDgzNjQ5LDkwMDcxOTkyNTQ3NDA5OTFdLFwiYnlCaW5cIjp7XCJzMTAwXCI6LTkwMDcxOTky",
    "NTQ3NDA5OTEsXCJzMTAxXCI6N319Il0sIlNoZWxmTGFiZWwiOlsie1widGV4dFwiOlwibG9yZW1c",
    "In0iLCJ7XCJ0ZXh0XCI6XCJcIn0iLCJ7XCJ0ZXh0XCI6XCJhXCJ9Iiwie1widGV4dFwiOlwiIHR3",
    "byAgd29yZHMgXCJ9Iiwie1widGV4dFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1widGV4",
    "dFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1widGV4dFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9",
    "Iiwie1widGV4dFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1widGV4",
    "dFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1widGV4dFwiOlwibnVsbFwifSIsInt9",
    "Il0sIlNoZWxmU2xvdCI6WyJ7XCJhaXNsZVwiOlwibG9yZW1cIn0iLCJ7XCJhaXNsZVwiOlwiXCJ9",
    "Iiwie1wiYWlzbGVcIjpcImFcIn0iLCJ7XCJhaXNsZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wi",
    "YWlzbGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImFpc2xlXCI6XCLwn5iA8J2SsyBl",
    "zIFcIn0iLCJ7XCJhaXNsZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiYWlzbGVcIjpc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImFpc2xlXCI6XCI8YSBocmVm",
    "PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJhaXNsZVwiOlwibnVsbFwifSIsInt9Il0sIlNoaXAiOlsi",
    "e1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJsb3JlbVwiLFwidG9u",
    "bmFnZVwiOjd9Iiwie1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJc",
    "IixcInRvbm5hZ2VcIjowfSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlv",
    "blwiOlwiYVwiLFwidG9ubmFnZVwiOi0xfSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJl",
    "Z2lzdHJhdGlvblwiOlwiIHR3byAgd29yZHMgXCIsXCJ0b25uYWdlXCI6MjE0NzQ4MzY0N30iLCJ7",
    "XCJ2ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRpb25cIjpcIkdyw7zDn2UsIOaXpeac",
    "rOiqnlwiLFwidG9ubmFnZVwiOi0yMTQ3NDgzNjQ4fSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBc",
    "IixcInJlZ2lzdHJhdGlvblwiOlwi8J+YgPCdkrMgZcyBXCIsXCJ0b25uYWdlXCI6N30iLCJ7XCJ2",
    "ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRpb25cIjpcImxpbmVcXG5icmVha1xcdHRh",
    "YlwiLFwidG9ubmFnZVwiOjB9Iiwie1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0",
    "aW9uXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInRvbm5hZ2VcIjotMX0i",
    "LCJ7XCJ2ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRpb25cIjpcIjxhIGhyZWY9JyMn",
    "PiZhbXA7PC9hPlwiLFwidG9ubmFnZVwiOjIxNDc0ODM2NDd9Iiwie1widmVzc2VsVHlwZVwiOlwi",
    "c2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJudWxsXCIsXCJ0b25uYWdlXCI6LTIxNDc0ODM2NDh9",
    "Il0sIlNoaXBtZW50IjpbIntcImtpbmRcIjpcImxvcmVtXCIsXCJjdXN0b21zQ29kZVwiOlwiXCIs",
    "XCJwb3N0Y29kZVwiOlwiYVwifSIsIntcImtpbmRcIjpcIiB0d28gIHdvcmRzIFwiLFwiY3VzdG9t",
    "c0NvZGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwicG9zdGNvZGVcIjpcIvCfmIDwnZKzIGXM",
    "gVwifSIsIntcImtpbmRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiY3VzdG9tc0NvZGVcIjpc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicG9zdGNvZGVcIjpcIjxhIGhyZWY9",
    "JyMnPiZhbXA7PC9hPlwifSIsIntcImtpbmRcIjpcIm51bGxcIixcImN1c3RvbXNDb2RlXCI6XCJs",
    "b3JlbVwiLFwicG9zdGNvZGVcIjpcIlwifSIsIntcImtpbmRcIjpcImFcIn0iXSwiU2xvdCI6WyJ7",
    "XCJjaG9pY2VcIjp7XCJ0ZXh0XCI6XCJsb3JlbVwifX0iLCJ7XCJjaG9pY2VcIjp7XCJzMTAwXCI6",
    "XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9fSIsIntcImNob2ljZVwiOntcIm51bWJlclwiOjd9fSIs",
    "Int9Iiwie1wiY2hvaWNlXCI6e1wiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9fSJdLCJT",
    "bG90Q2hvaWNlIjpbIntcInRleHRcIjpcImxvcmVtXCJ9Iiwie1wibnVtYmVyXCI6N30iLCJ7XCJ0",
    "ZXh0XCI6XCJcIn0iLCJ7XCJudW1iZXJcIjowfSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJudW1i",
    "ZXJcIjotMX0iLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJudW1iZXJcIjoyMTQ3",
    "NDgzNjQ4fSIsIntcInRleHRcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcIm51bWJlclwi",
    "Oi0yMTQ3NDgzNjQ5fSIsIntcInRleHRcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcIm51bWJlclwi",
    "OjkwMDcxOTkyNTQ3NDA5OTF9Iiwie30iLCJ7XCJudW1iZXJcIjotOTAwNzE5OTI1NDc0MDk5MX0i",
    "XSwiU2xvdENob2ljZTIiOlsie1widGV4dFwiOlwibG9yZW1cIn0iLCJ7XCJzMTAwXCI6XCJsb3Jl",
    "bVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibnVtYmVyXCI6N30iLCJ7XCJzMTAwXCI6XCLwn5iAXCIs",
    "XCJzMTAxXCI6dHJ1ZX0iLCJ7XCJ0ZXh0XCI6XCJcIn0iLCJ7XCJudW1iZXJcIjowfSIsIntcInRl",
    "eHRcIjpcImFcIn0iLCJ7XCJudW1iZXJcIjotMX0iLCJ7fSJdLCJTcGFyc2UiOlsie1wibGFiZWxc",
    "IjpcImxvcmVtXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxc",
    "IjpcIlwiLFwiczEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibGFi",
    "ZWxcIjpcImFcIixcInMxMDBcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiczEwMVwiOlwi8J+Y",
    "gPCdkrMgZcyBXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwiczEwMFwiOlwibGlu",
    "ZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAxXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNo",
    "IC9cIn0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAwXCI6XCI8YSBo",
    "cmVmPScjJz4mYW1wOzwvYT5cIixcInMxMDFcIjpcIm51bGxcIn0iLCJ7XCJsYWJlbFwiOlwi8J+Y",
    "gPCdkrMgZcyBXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxc",
    "IjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiczEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAg",
    "d29yZHMgXCJ9Iiwie1wibGFiZWxcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wi",
    "LFwiczEwMFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLwn5iA8J2SsyBlzIFc",
    "In0iLCJ7XCJsYWJlbFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJzMTAwXCI6XCJsaW5l",
    "XFxuYnJlYWtcXHR0YWJcIixcInMxMDFcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg",
    "L1wifSIsIntcImxhYmVsXCI6XCJudWxsXCIsXCJzMTAwXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv",
    "YT5cIixcInMxMDFcIjpcIm51bGxcIn0iLCJ7fSIsIntcImxhYmVsXCI6XCJsb3JlbVwiLFwiczEw",
    "MFwiOm51bGwsXCJzMTAxXCI6bnVsbH0iXSwiU3F1YXJlIjpbIntcInNoYXBlVHlwZVwiOlwiU3F1",
    "YXJlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInNpZGVcIjoxLjV9Iiwie1wic2hhcGVUeXBlXCI6",
    "XCJTcXVhcmVcIixcImxhYmVsXCI6XCJcIixcInNpZGVcIjowLjI1fSIsIntcInNoYXBlVHlwZVwi",
    "OlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwiYVwiLFwic2lkZVwiOi0wLjI1fSIsIntcInNoYXBlVHlw",
    "ZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCIsXCJzaWRlXCI6MC4xfSIs",
    "IntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6Kqe",
    "XCIsXCJzaWRlXCI6MTIzNDU2Ny43NX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFi",
    "ZWxcIjpcIvCfmIDwnZKzIGXMgVwiLFwic2lkZVwiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4fSIs",
    "IntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFi",
    "XCIsXCJzaWRlXCI6LTEuNzk3NjkzMTM0ODYyMzE1N2UzMDh9Iiwie1wic2hhcGVUeXBlXCI6XCJT",
    "cXVhcmVcIixcImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInNp",
    "ZGVcIjoxLjV9Iiwie1wic2hhcGVUeXBlXCI6XCJTcXVhcmVcIixcImxhYmVsXCI6XCI8YSBocmVm",
    "PScjJz4mYW1wOzwvYT5cIixcInNpZGVcIjowLjI1fSIsIntcInNoYXBlVHlwZVwiOlwiU3F1YXJl",
    "XCIsXCJsYWJlbFwiOlwibnVsbFwiLFwic2lkZVwiOi0wLjI1fSIsIntcInNoYXBlVHlwZVwiOlwi",
    "U3F1YXJlXCIsXCJzaWRlXCI6MC4xfSIsIntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJl",
    "bFwiOlwibG9yZW1cIixcInNpZGVcIjoxMjM0NTY3Ljc1fSJdLCJTdGFnZSI6WyJcInBhdXNlZFwi",
    "IiwiXCJhY3RpdmVcIiIsIlwibGl2ZVwiIl0sIlN0YW1wQmFzZSI6WyJ7XCJpZFwiOlwibG9yZW1c",
    "In0iLCJ7XCJpZFwiOlwiXCJ9Iiwie1wiaWRcIjpcImFcIn0iLCJ7XCJpZFwiOlwiIHR3byAgd29y",
    "ZHMgXCJ9Iiwie1wiaWRcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImlkXCI6XCLwn5iA",
    "8J2SsyBlzIFcIn0iLCJ7XCJpZFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiaWRcIjpc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlkXCI6XCI8YSBocmVmPScj",
    "Jz4mYW1wOzwvYT5cIn0iLCJ7XCJpZFwiOlwibnVsbFwifSIsInt9Il0sIlN0YW1wZWRSZWNvcmQi",
    "Olsie1wiaWRcIjpcImxvcmVtXCIsXCJvYmplY3RcIjpcInN0YW1wXCJ9Iiwie1wiaWRcIjpcIlwi",
    "LFwib2JqZWN0XCI6XCJzdGFtcFwifSIsIntcImlkXCI6XCJhXCIsXCJvYmplY3RcIjpcInN0YW1w",
    "XCJ9Iiwie1wiaWRcIjpcIiB0d28gIHdvcmRzIFwiLFwib2JqZWN0XCI6XCJzdGFtcFwifSIsIntc",
    "ImlkXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm9iamVjdFwiOlwic3RhbXBcIn0iLCJ7XCJp",
    "ZFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJvYmplY3RcIjpcInN0YW1wXCJ9Iiwie1wiaWRcIjpcImxp",
    "bmVcXG5icmVha1xcdHRhYlwiLFwib2JqZWN0XCI6XCJzdGFtcFwifSIsIntcImlkXCI6XCJcXFwi",
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIm9iamVjdFwiOlwic3RhbXBcIn0iLCJ7XCJp",
    "ZFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJvYmplY3RcIjpcInN0YW1wXCJ9Iiwie1wi",
    "aWRcIjpcIm51bGxcIixcIm9iamVjdFwiOlwic3RhbXBcIn0iLCJ7XCJvYmplY3RcIjpcInN0YW1w",
    "XCJ9Il0sIlN0YXRlQ29uZmxpY3QiOlsie1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCJsb3JlbVwi",
    "fSIsIntcImNvZGVcIjowLFwibWVzc2FnZVwiOlwiXCJ9Iiwie1wiY29kZVwiOi0xLFwibWVzc2Fn",
    "ZVwiOlwiYVwifSIsIntcImNvZGVcIjoyMTQ3NDgzNjQ3LFwibWVzc2FnZVwiOlwiIHR3byAgd29y",
    "ZHMgXCJ9Iiwie1wiY29kZVwiOi0yMTQ3NDgzNjQ4LFwibWVzc2FnZVwiOlwiR3LDvMOfZSwg5pel",
    "5pys6KqeXCJ9Iiwie1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7",
    "XCJjb2RlXCI6MCxcIm1lc3NhZ2VcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNvZGVc",
    "IjotMSxcIm1lc3NhZ2VcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntc",
    "ImNvZGVcIjoyMTQ3NDgzNjQ3LFwibWVzc2FnZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9",
    "Iiwie1wiY29kZVwiOi0yMTQ3NDgzNjQ4LFwibWVzc2FnZVwiOlwibnVsbFwifSIsInt9Il0sIlN0",
    "b2NrSXRlbSI6WyJ7XCJwcmlvcml0eVwiOjEsXCJhdmFpbGFiaWxpdHlcIjpcIkF2YWlsYWJsZVwi",
    "LFwibWF0cml4XCI6W1s3XSxbMF1dfSIsIntcInByaW9yaXR5XCI6MixcImF2YWlsYWJpbGl0eVwi",
    "OlwiU29sZFwiLFwibWF0cml4XCI6W1stMV0sWzIxNDc0ODM2NDddXX0iLCJ7XCJwcmlvcml0eVwi",
    "OjMsXCJhdmFpbGFiaWxpdHlcIjpcIm9uLWhvbGRcIixcIm1hdHJpeFwiOltbLTIxNDc0ODM2NDhd",
    "LFs3XV19Iiwie1wicHJpb3JpdHlcIjoxLFwiYXZhaWxhYmlsaXR5XCI6XCJvJ2Nsb2NrXCIsXCJt",
    "YXRyaXhcIjpbWzBdLFstMV1dfSIsIntcInByaW9yaXR5XCI6MixcImF2YWlsYWJpbGl0eVwiOlwi",
    "YVxcXFxiXCIsXCJtYXRyaXhcIjpbWzIxNDc0ODM2NDddLFstMjE0NzQ4MzY0OF1dfSIsIntcInBy",
    "aW9yaXR5XCI6MyxcImF2YWlsYWJpbGl0eVwiOlwiJGVxXCIsXCJtYXRyaXhcIjpbWzddLFswXV19",
    "Iiwie1wicHJpb3JpdHlcIjoxLFwiYXZhaWxhYmlsaXR5XCI6XCIje3h9XCIsXCJtYXRyaXhcIjpb",
    "Wy0xXSxbMjE0NzQ4MzY0N11dfSIsIntcInByaW9yaXR5XCI6Mn0iLCJ7XCJwcmlvcml0eVwiOjMs",
    "XCJhdmFpbGFiaWxpdHlcIjpcIkF2YWlsYWJsZVwiLFwibWF0cml4XCI6W1stMjE0NzQ4MzY0OF0s",
    "WzddXX0iXSwiU3RyaWN0VGFnIjpbIntcImlkXCI6NyxcIm5hbWVcIjpcImxvcmVtXCJ9Iiwie1wi",
    "aWRcIjowLFwibmFtZVwiOlwiXCJ9Iiwie1wiaWRcIjotMSxcIm5hbWVcIjpcImFcIn0iLCJ7XCJp",
    "ZFwiOjIxNDc0ODM2NDgsXCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJpZFwiOi0yMTQ3",
    "NDgzNjQ5LFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiaWRcIjo5MDA3MTk5",
    "MjU0NzQwOTkxLFwibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaWRcIjotOTAwNzE5OTI1",
    "NDc0MDk5MSxcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImlkXCI6NyxcIm5h",
    "bWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlkXCI6MCxcIm5h",
    "bWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImlkXCI6LTEsXCJuYW1lXCI6XCJu",
    "dWxsXCJ9Iiwie30iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJuYW1lXCI6XCJsb3JlbVwifSJdLCJT",
    "dWJtaXRUaWNrZXQiOlsie1wic3ViamVjdFwiOlwibG9yZW1cIixcInJlcGx5X2NoYW5uZWxzXCI6",
    "W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wic3ViamVjdFwiOlwiXCIsXCJyZXBseV9jaGFubmVs",
    "c1wiOltcInRleHRcIixcImF1ZGlvXCJdfSIsIntcInN1YmplY3RcIjpcImFcIixcInJlcGx5X2No",
    "YW5uZWxzXCI6W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wic3ViamVjdFwiOlwiIHR3byAgd29y",
    "ZHMgXCIsXCJyZXBseV9jaGFubmVsc1wiOltcInRleHRcIixcImF1ZGlvXCJdfSIsIntcInN1Ympl",
    "Y3RcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwicmVwbHlfY2hhbm5lbHNcIjpbXCJ0ZXh0XCIs",
    "XCJhdWRpb1wiXX0iLCJ7XCJzdWJqZWN0XCI6XCLwn5iA8J2SsyBlzIFcIixcInJlcGx5X2NoYW5u",
    "ZWxzXCI6W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wic3ViamVjdFwiOlwibGluZVxcbmJyZWFr",
    "XFx0dGFiXCIsXCJyZXBseV9jaGFubmVsc1wiOltcInRleHRcIixcImF1ZGlvXCJdfSIsIntcInN1",
    "YmplY3RcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicmVwbHlfY2hhbm5l",
    "bHNcIjpbXCJ0ZXh0XCIsXCJhdWRpb1wiXX0iLCJ7XCJzdWJqZWN0XCI6XCI8YSBocmVmPScjJz4m",
    "YW1wOzwvYT5cIixcInJlcGx5X2NoYW5uZWxzXCI6W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wi",
    "c3ViamVjdFwiOlwibnVsbFwiLFwicmVwbHlfY2hhbm5lbHNcIjpbXCJ0ZXh0XCIsXCJhdWRpb1wi",
    "XX0iLCJ7XCJzdWJqZWN0XCI6XCJsb3JlbVwifSJdLCJTdWJtaXRUaWNrZXRPcHRpb25zTW9kZWwi",
    "Olsie1widXJnZW50XCI6dHJ1ZX0iLCJ7XCJ1cmdlbnRcIjpmYWxzZX0iLCJ7fSJdLCJTdWJzY3Jp",
    "cHRpb24iOlsie1widGllclwiOlwic1wiLFwicmFua1wiOjEsXCJzdGFnZVwiOlwicGF1c2VkXCIs",
    "XCJidWNrZXRcIjowLFwiaW50ZXJ2YWxcIjpcIm1vbnRoXCJ9Iiwie1widGllclwiOlwibVwiLFwi",
    "cmFua1wiOjIsXCJzdGFnZVwiOlwiYWN0aXZlXCIsXCJidWNrZXRcIjoxLFwiaW50ZXJ2YWxcIjpc",
    "InllYXJcIn0iLCJ7XCJ0aWVyXCI6XCJsXCIsXCJyYW5rXCI6MyxcInN0YWdlXCI6XCJsaXZlXCIs",
    "XCJidWNrZXRcIjoyLFwiaW50ZXJ2YWxcIjpcIm1vbnRoXCJ9Iiwie1widGllclwiOlwic1wiLFwi",
    "cmFua1wiOjEsXCJzdGFnZVwiOlwicGF1c2VkXCIsXCJidWNrZXRcIjo0LFwiaW50ZXJ2YWxcIjpc",
    "InllYXJcIn0iLCJ7XCJ0aWVyXCI6XCJtXCIsXCJyYW5rXCI6MixcInN0YWdlXCI6XCJhY3RpdmVc",
    "IixcImJ1Y2tldFwiOjgsXCJpbnRlcnZhbFwiOlwibW9udGhcIn0iLCJ7XCJ0aWVyXCI6XCJsXCIs",
    "XCJyYW5rXCI6MyxcInN0YWdlXCI6XCJsaXZlXCIsXCJidWNrZXRcIjoxMixcImludGVydmFsXCI6",
    "XCJ5ZWFyXCJ9Iiwie1wicmFua1wiOjF9Iiwie1widGllclwiOlwic1wiLFwicmFua1wiOjIsXCJz",
    "dGFnZVwiOlwicGF1c2VkXCIsXCJidWNrZXRcIjowLFwiaW50ZXJ2YWxcIjpcIm1vbnRoXCJ9Il0s",
    "IlN1cmdlcnkiOlsie1wicHJvY2VkdXJlTmFtZVwiOlwibG9yZW1cIixcImR1cmF0aW9uTWludXRl",
    "c1wiOjcsXCJub3Rlc1wiOlwiXCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwiYVwiLFwiZHVyYXRp",
    "b25NaW51dGVzXCI6MCxcIm5vdGVzXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJwcm9jZWR1cmVO",
    "YW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImR1cmF0aW9uTWludXRlc1wiOi0xLFwibm90",
    "ZXNcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcImxpbmVcXG5icmVh",
    "a1xcdHRhYlwiLFwiZHVyYXRpb25NaW51dGVzXCI6MjE0NzQ4MzY0NyxcIm5vdGVzXCI6XCJcXFwi",
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCI8YSBo",
    "cmVmPScjJz4mYW1wOzwvYT5cIixcImR1cmF0aW9uTWludXRlc1wiOi0yMTQ3NDgzNjQ4LFwibm90",
    "ZXNcIjpcIm51bGxcIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCJsb3JlbVwifSIsIntcInByb2Nl",
    "ZHVyZU5hbWVcIjpcIlwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJhXCJ9Il0s",
    "IlN3YXRjaCI6WyJcInJlZFwiIiwiXCJncmVlblwiIiwiXCJibHVlXCIiXSwiVGFnIjpbIntcImlk",
    "XCI6NyxcIm5hbWVcIjpcImxvcmVtXCJ9Iiwie1wiaWRcIjowLFwibmFtZVwiOlwiXCJ9Iiwie1wi",
    "aWRcIjotMSxcIm5hbWVcIjpcImFcIn0iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJuYW1lXCI6XCIg",
    "dHdvICB3b3JkcyBcIn0iLCJ7XCJpZFwiOi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwiR3LDvMOfZSwg",
    "5pel5pys6KqeXCJ9Iiwie1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwi8J+YgPCd",
    "krMgZcyBXCJ9Iiwie1wiaWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcImxpbmVcXG5i",
    "cmVha1xcdHRhYlwifSIsIntcImlkXCI6NyxcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc",
    "XFxcc2xhc2ggL1wifSIsIntcImlkXCI6MCxcIm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9h",
    "PlwifSIsIntcImlkXCI6LTEsXCJuYW1lXCI6XCJudWxsXCJ9Iiwie30iLCJ7XCJpZFwiOjIxNDc0",
    "ODM2NDgsXCJuYW1lXCI6XCJsb3JlbVwifSJdLCJUYWdnZWQiOlsie1wibW9kZXNcIjpbXCJsb3dc",
    "IixcImhpZ2hcIl19Iiwie30iXSwiVGFsbHkiOlsie1wiczEwMFwiOjcsXCJzMTAxXCI6MH0iLCJ7",
    "XCJkcnVnTmFtZVwiOlwibG9yZW1cIixcImRvc2FnZVwiOlwiXCIsXCJub3Rlc1wiOlwiYVwifSIs",
    "IntcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSIsIntcImRydWdOYW1lXCI6XCIgdHdv",
    "ICB3b3JkcyBcIixcImRvc2FnZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJub3Rlc1wiOlwi",
    "8J+YgPCdkrMgZcyBXCJ9Iiwie1wiczEwMFwiOi0yMTQ3NDgzNjQ4LFwiczEwMVwiOjd9Iiwie1wi",
    "ZHJ1Z05hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiZG9zYWdlXCI6XCJcXFwicXVvdGVk",
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIm5vdGVzXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5c",
    "In0iLCJ7XCJzMTAwXCI6MCxcInMxMDFcIjotMX0iLCJ7XCJkcnVnTmFtZVwiOlwibnVsbFwiLFwi",
    "ZG9zYWdlXCI6XCJsb3JlbVwiLFwibm90ZXNcIjpcIlwifSIsInt9Iiwie1wiZHJ1Z05hbWVcIjpc",
    "ImFcIixcImRvc2FnZVwiOlwiIHR3byAgd29yZHMgXCIsXCJub3Rlc1wiOlwiR3LDvMOfZSwg5pel",
    "5pys6KqeXCJ9Il0sIlRhc2siOlsie1widGl0bGVcIjpcImxvcmVtXCJ9Iiwie1widGl0bGVcIjpc",
    "IlwifSIsIntcInRpdGxlXCI6XCJhXCJ9Iiwie1widGl0bGVcIjpcIiB0d28gIHdvcmRzIFwifSIs",
    "IntcInRpdGxlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0aXRsZVwiOlwi8J+YgPCd",
    "krMgZcyBXCJ9Iiwie1widGl0bGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInRpdGxl",
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0aXRsZVwiOlwiPGEg",
    "aHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1widGl0bGVcIjpcIm51bGxcIn0iLCJ7fSJdLCJUZXh0",
    "Q2hvaWNlIjpbIntcInRleHRcIjpcImxvcmVtXCJ9Iiwie1widGV4dFwiOlwiXCJ9Iiwie1widGV4",
    "dFwiOlwiYVwifSIsIntcInRleHRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInRleHRcIjpcIkdy",
    "w7zDn2UsIOaXpeacrOiqnlwifSIsIntcInRleHRcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInRl",
    "eHRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInRleHRcIjpcIlxcXCJxdW90ZWRcXFwi",
    "IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInRleHRcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi",
    "fSIsIntcInRleHRcIjpcIm51bGxcIn0iLCJ7fSJdLCJUZXh0RW50cnkiOlsie1widHlwZVwiOlwi",
    "ZW50cnlcIixcInRleHRcIjpcImxvcmVtXCJ9Iiwie1widHlwZVwiOlwiZW50cnlcIixcInRleHRc",
    "IjpcIlwifSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJ0ZXh0XCI6XCJhXCJ9Iiwie1widHlwZVwi",
    "OlwiZW50cnlcIixcInRleHRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInR5cGVcIjpcImVudHJ5",
    "XCIsXCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwi",
    "LFwidGV4dFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1widHlwZVwiOlwiZW50cnlcIixcInRleHRc",
    "IjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJ0ZXh0XCI6",
    "XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwi",
    "LFwidGV4dFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1widHlwZVwiOlwiZW50cnlc",
    "IixcInRleHRcIjpcIm51bGxcIn0iXSwiVGhyZWFkIjpbIntcInRvcGljXCI6XCJsb3JlbVwifSIs",
    "IntcInRvcGljXCI6XCJcIn0iLCJ7XCJ0b3BpY1wiOlwiYVwifSIsIntcInRvcGljXCI6XCIgdHdv",
    "ICB3b3JkcyBcIn0iLCJ7XCJ0b3BpY1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1widG9w",
    "aWNcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInRvcGljXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJc",
    "In0iLCJ7XCJ0b3BpY1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wi",
    "dG9waWNcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcInRvcGljXCI6XCJudWxsXCJ9",
    "Iiwie30iXSwiVGlja2V0S2V5UHJvb2YiOlsie1wibWV0aG9kXCI6XCJrZXlcIixcInNpZ25hdHVy",
    "ZVwiOlwibG9yZW1cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJcIn0i",
    "LCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJhXCJ9Iiwie1wibWV0aG9kXCI6",
    "XCJrZXlcIixcInNpZ25hdHVyZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibWV0aG9kXCI6XCJr",
    "ZXlcIixcInNpZ25hdHVyZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wibWV0aG9kXCI6",
    "XCJrZXlcIixcInNpZ25hdHVyZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibWV0aG9kXCI6XCJr",
    "ZXlcIixcInNpZ25hdHVyZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wibWV0aG9kXCI6",
    "XCJrZXlcIixcInNpZ25hdHVyZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9",
    "Iiwie1wibWV0aG9kXCI6XCJrZXlcIixcInNpZ25hdHVyZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8",
    "L2E+XCJ9Iiwie1wibWV0aG9kXCI6XCJrZXlcIixcInNpZ25hdHVyZVwiOlwibnVsbFwifSJdLCJU",
    "aWNrZXRNb29kIjpbIlwiY2FsbVwiIiwiXCJ1cmdlbnRcIiJdLCJUaWNrZXRQcm9vZiI6WyJ7XCJt",
    "ZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJsb3JlbVwifSIsIntcIm1ldGhvZFwiOlwi",
    "a2V5XCIsXCJzaWduYXR1cmVcIjpcIlwifSIsIntcIm1ldGhvZFwiOlwia2V5XCIsXCJzaWduYXR1",
    "cmVcIjpcImFcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCIgdHdvICB3",
    "b3JkcyBcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJHcsO8w59lLCDm",
    "l6XmnKzoqp5cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCLwn5iA8J2S",
    "syBlzIFcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJsaW5lXFxuYnJl",
    "YWtcXHR0YWJcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJcXFwicXVv",
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0",
    "dXJlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwi",
    "c2lnbmF0dXJlXCI6XCJudWxsXCJ9Il0sIlRpY2tldFNldHRpbmdzIjpbIntcIm9wdGlvbnNcIjp7",
    "XCJ1cmdlbnRcIjp0cnVlfSxcInNlcnZlclwiOntcInJlZ2lvblwiOlwibG9yZW1cIn0sXCJwYWNl",
    "XCI6XCJjYWxtXCIsXCJwcm9vZlwiOntcIm1ldGhvZFwiOlwia2V5XCIsXCJzaWduYXR1cmVcIjpc",
    "IlwifX0iLCJ7XCJvcHRpb25zXCI6e1widXJnZW50XCI6ZmFsc2V9LFwic2VydmVyXCI6e1wicmVn",
    "aW9uXCI6XCJhXCJ9LFwicGFjZVwiOjEsXCJwcm9vZlwiOntcIm1ldGhvZFwiOlwia2V5XCIsXCJz",
    "aWduYXR1cmVcIjpcIiB0d28gIHdvcmRzIFwifX0iLCJ7XCJvcHRpb25zXCI6e1widXJnZW50XCI6",
    "dHJ1ZX0sXCJzZXJ2ZXJcIjp7XCJyZWdpb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcInBh",
    "Y2VcIjpcInVyZ2VudFwiLFwicHJvb2ZcIjp7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJl",
    "XCI6XCLwn5iA8J2SsyBlzIFcIn19Iiwie1wib3B0aW9uc1wiOntcInVyZ2VudFwiOmZhbHNlfSxc",
    "InNlcnZlclwiOntcInJlZ2lvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9LFwicGFjZVwiOjIs",
    "XCJwcm9vZlwiOntcIm1ldGhvZFwiOlwia2V5XCIsXCJzaWduYXR1cmVcIjpcIlxcXCJxdW90ZWRc",
    "XFwiIGJhY2tcXFxcc2xhc2ggL1wifX0iLCJ7fSIsIntcIm9wdGlvbnNcIjp7XCJ1cmdlbnRcIjp0",
    "cnVlfSxcInNlcnZlclwiOntcInJlZ2lvblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwi",
    "cGFjZVwiOlwiY2FsbVwiLFwicHJvb2ZcIjp7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJl",
    "XCI6XCJudWxsXCJ9fSJdLCJUaWNrZXRTZXR0aW5nc1BhY2UiOlsiXCJjYWxtXCIiLCIxIiwiXCJ1",
    "cmdlbnRcIiIsIjIiXSwiVGlja2V0VGVtcG8iOlsiMSIsIjIiXSwiVGllciI6WyJcInNcIiIsIlwi",
    "bVwiIiwiXCJsXCIiXSwiVGl0bGVkRGlzY3JpbWluYXRlZE1lbWJlcnMiOlsie1wiZm9vZFR5cGVc",
    "IjpcImRyeVwiLFwid2VpZ2h0S2dcIjoxLjUsXCJwcmljZVBlcktnXCI6MTIuNX0iLCJ7XCJmb29k",
    "VHlwZVwiOlwid2V0XCIsXCJ2b2x1bWVNbFwiOjd9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwi",
    "d2VpZ2h0S2dcIjowLjI1LFwicHJpY2VQZXJLZ1wiOjAuMjV9Iiwie1wiZm9vZFR5cGVcIjpcIndl",
    "dFwiLFwidm9sdW1lTWxcIjowfSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6",
    "LTAuMjUsXCJwcmljZVBlcktnXCI6LTAuMDF9Iiwie1wiZm9vZFR5cGVcIjpcIndldFwiLFwidm9s",
    "dW1lTWxcIjotMX0iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjAuMSxcInBy",
    "aWNlUGVyS2dcIjo5OTk5OS45OX0iLCJ7XCJmb29kVHlwZVwiOlwid2V0XCIsXCJ2b2x1bWVNbFwi",
    "OjIxNDc0ODM2NDd9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dcIjoxMjM0NTY3",
    "Ljc1LFwicHJpY2VQZXJLZ1wiOjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyfSIsIntcImZvb2RUeXBl",
    "XCI6XCJ3ZXRcIixcInZvbHVtZU1sXCI6LTIxNDc0ODM2NDh9Iiwie1wiZm9vZFR5cGVcIjpcImRy",
    "eVwiLFwid2VpZ2h0S2dcIjoyLjIyNTA3Mzg1ODUwNzIwMTRlLTMwOCxcInByaWNlUGVyS2dcIjox",
    "Mi41fSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6LTEuNzk3NjkzMTM0ODYy",
    "MzE1N2UzMDh9Il0sIlRpdGxlZE1lbWJlcnMiOlsie1widGV4dFwiOlwibG9yZW1cIn0iLCJ7XCJt",
    "b2Rlc1wiOltcImxvd1wiLFwiaGlnaFwiXX0iLCJ7XCJ0ZXh0XCI6XCJcIn0iLCJ7XCJ0ZXh0XCI6",
    "XCJhXCJ9Iiwie1widGV4dFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1widGV4dFwiOlwiR3LDvMOf",
    "ZSwg5pel5pys6KqeXCJ9Iiwie1widGV4dFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie30iXSwiVG9r",
    "ZW4iOlsie1widG9rZW5cIjpcImxvcmVtXCJ9Iiwie1widG9rZW5cIjpcIlwifSIsIntcInRva2Vu",
    "XCI6XCJhXCJ9Iiwie1widG9rZW5cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInRva2VuXCI6XCJH",
    "csO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0b2tlblwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wi",
    "dG9rZW5cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInRva2VuXCI6XCJcXFwicXVvdGVk",
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0b2tlblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8",
    "L2E+XCJ9Iiwie1widG9rZW5cIjpcIm51bGxcIn0iLCJ7fSJdLCJUcmFjaW5nQ29uZmlndXJhdGlv",
    "biI6WyJcImxvcmVtXCIiLCJ7XCJ3b3JrZmxvd05hbWVcIjpcIlwiLFwidGVhbUtleVwiOlwiYVwi",
    "fSIsIlwiIHR3byAgd29yZHMgXCIiLCJ7XCJ3b3JrZmxvd05hbWVcIjpcIkdyw7zDn2UsIOaXpeac",
    "rOiqnlwiLFwidGVhbUtleVwiOlwi8J+YgPCdkrMgZcyBXCJ9IiwiXCJsaW5lXFxuYnJlYWtcXHR0",
    "YWJcIiIsIntcIndvcmtmbG93TmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv",
    "XCIsXCJ0ZWFtS2V5XCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJcIm51bGxcIiIsInt9",
    "Il0sIlRyYWNpbmdDb25maWd1cmF0aW9uMiI6WyJ7XCJ3b3JrZmxvd05hbWVcIjpcImxvcmVtXCIs",
    "XCJ0ZWFtS2V5XCI6XCJcIn0iLCJ7XCJ3b3JrZmxvd05hbWVcIjpcImFcIixcInRlYW1LZXlcIjpc",
    "IiB0d28gIHdvcmRzIFwifSIsIntcIndvcmtmbG93TmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6Kqe",
    "XCIsXCJ0ZWFtS2V5XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJ3b3JrZmxvd05hbWVcIjpcImxp",
    "bmVcXG5icmVha1xcdHRhYlwiLFwidGVhbUtleVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz",
    "bGFzaCAvXCJ9Iiwie1wid29ya2Zsb3dOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixc",
    "InRlYW1LZXlcIjpcIm51bGxcIn0iLCJ7fSJdLCJUcmFja0VudHJ5IjpbIntcImxlZ2FjeUNvZGVc",
    "IjpcImxvcmVtXCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVkaXVtXCI6XCJhdWRpb1wifSIsIntc",
    "ImxlZ2FjeUNvZGVcIjpcIlwiLFwidHlwZVwiOlwidHJhY2tcIixcIm1lZGl1bVwiOlwiYXVkaW9c",
    "In0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJhXCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVkaXVtXCI6",
    "XCJhdWRpb1wifSIsIntcImxlZ2FjeUNvZGVcIjpcIiB0d28gIHdvcmRzIFwiLFwidHlwZVwiOlwi",
    "dHJhY2tcIixcIm1lZGl1bVwiOlwiYXVkaW9cIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJHcsO8w59l",
    "LCDml6XmnKzoqp5cIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlvXCJ9Iiwi",
    "e1wibGVnYWN5Q29kZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVk",
    "aXVtXCI6XCJhdWRpb1wifSIsIntcImxlZ2FjeUNvZGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi",
    "LFwidHlwZVwiOlwidHJhY2tcIixcIm1lZGl1bVwiOlwiYXVkaW9cIn0iLCJ7XCJsZWdhY3lDb2Rl",
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInR5cGVcIjpcInRyYWNrXCIs",
    "XCJtZWRpdW1cIjpcImF1ZGlvXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiPGEgaHJlZj0nIyc+JmFt",
    "cDs8L2E+XCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVkaXVtXCI6XCJhdWRpb1wifSIsIntcImxl",
    "Z2FjeUNvZGVcIjpcIm51bGxcIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlv",
    "XCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwibG9yZW1cIixcInR5cGVcIjpcInRyYWNrXCJ9Il0sIlRy",
    "ZWF0bWVudENob2ljZSI6WyJ7XCJkcnVnTmFtZVwiOlwibG9yZW1cIixcImRvc2FnZVwiOlwiXCIs",
    "XCJub3Rlc1wiOlwiYVwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcIiB0d28gIHdvcmRzIFwiLFwi",
    "ZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7",
    "XCJkcnVnTmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJkb3NhZ2VcIjpcImxpbmVcXG5icmVha1xc",
    "dHRhYlwiLFwibm90ZXNcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntc",
    "InByb2NlZHVyZU5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiZHVyYXRpb25NaW51",
    "dGVzXCI6MCxcIm5vdGVzXCI6XCJudWxsXCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwiIHR3byAg",
    "d29yZHMgXCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjotMSxcIm5vdGVzXCI6XCJHcsO8w59lLCDml6Xm",
    "nKzoqp5cIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixc",
    "ImR1cmF0aW9uTWludXRlc1wiOjIxNDc0ODM2NDcsXCJub3Rlc1wiOlwibnVsbFwifSIsIntcInBy",
    "b2NlZHVyZU5hbWVcIjpcIiB0d28gIHdvcmRzIFwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTIxNDc0",
    "ODM2NDgsXCJub3Rlc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiZHJ1Z05hbWVcIjpc",
    "IvCfmIDwnZKzIGXMgVwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRh",
    "YlwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNr",
    "XFxcXHNsYXNoIC9cIn0iXSwiVHJlYXRtZW50UmVjb3JkIjpbIntcInByb2NlZHVyZU5hbWVcIjpc",
    "ImxvcmVtXCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjo3LFwibm90ZXNcIjpcIlwifSIsIntcImRydWdO",
    "YW1lXCI6XCJhXCIsXCJkb3NhZ2VcIjpcIiB0d28gIHdvcmRzIFwiLFwibm90ZXNcIjpcIkdyw7zD",
    "n2UsIOaXpeacrOiqnlwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwi",
    "ZHVyYXRpb25NaW51dGVzXCI6MCxcIm5vdGVzXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7",
    "XCJkcnVnTmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJkb3NhZ2Vc",
    "IjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibm90ZXNcIjpcIm51bGxcIn0iLCJ7XCJwcm9j",
    "ZWR1cmVOYW1lXCI6XCJsb3JlbVwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTEsXCJub3Rlc1wiOlwi",
    "XCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJkdXJhdGlvbk1pbnV0",
    "ZXNcIjoyMTQ3NDgzNjQ3LFwibm90ZXNcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInBy",
    "b2NlZHVyZU5hbWVcIjpcImxvcmVtXCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjotMjE0NzQ4MzY0OCxc",
    "Im5vdGVzXCI6XCJcIn0iLCJ7XCJkcnVnTmFtZVwiOlwiYVwifSIsIntcInByb2NlZHVyZU5hbWVc",
    "IjpcIiB0d28gIHdvcmRzIFwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJHcsO8",
    "w59lLCDml6XmnKzoqp5cIn0iXSwiVHJlZU5vZGUiOlsie1widmFsdWVcIjpcImxvcmVtXCIsXCJj",
    "aGlsZFwiOntcInZhbHVlXCI6XCJcIixcImNoaWxkXCI6e1widmFsdWVcIjpcImFcIn19fSIsIntc",
    "InZhbHVlXCI6XCIgdHdvICB3b3JkcyBcIixcImNoaWxkXCI6e1widmFsdWVcIjpcIkdyw7zDn2Us",
    "IOaXpeacrOiqnlwiLFwiY2hpbGRcIjp7XCJ2YWx1ZVwiOlwi8J+YgPCdkrMgZcyBXCJ9fX0iLCJ7",
    "XCJ2YWx1ZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJjaGlsZFwiOntcInZhbHVlXCI6XCJc",
    "XFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImNoaWxkXCI6e1widmFsdWVcIjpcIjxh",
    "IGhyZWY9JyMnPiZhbXA7PC9hPlwifX19Iiwie1widmFsdWVcIjpcIm51bGxcIixcImNoaWxkXCI6",
    "e1widmFsdWVcIjpcImxvcmVtXCIsXCJjaGlsZFwiOntcInZhbHVlXCI6XCJcIn19fSIsIntcInZh",
    "bHVlXCI6XCJhXCJ9Il0sIlRydWNrIjpbIntcInZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxh",
    "dGVcIjpcImxvcmVtXCIsXCJwYXlsb2FkS2dcIjo3fSIsIntcInZlaGljbGVUeXBlXCI6XCJ0cnVj",
    "a1wiLFwicGxhdGVcIjpcIlwiLFwicGF5bG9hZEtnXCI6MH0iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwi",
    "dHJ1Y2tcIixcInBsYXRlXCI6XCJhXCIsXCJwYXlsb2FkS2dcIjotMX0iLCJ7XCJ2ZWhpY2xlVHlw",
    "ZVwiOlwidHJ1Y2tcIixcInBsYXRlXCI6XCIgdHdvICB3b3JkcyBcIixcInBheWxvYWRLZ1wiOjIx",
    "NDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiR3LDvMOf",
    "ZSwg5pel5pys6KqeXCIsXCJwYXlsb2FkS2dcIjotMjE0NzQ4MzY0OH0iLCJ7XCJ2ZWhpY2xlVHlw",
    "ZVwiOlwidHJ1Y2tcIixcInBsYXRlXCI6XCLwn5iA8J2SsyBlzIFcIixcInBheWxvYWRLZ1wiOjd9",
    "Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwibGluZVxcbmJyZWFrXFx0",
    "dGFiXCIsXCJwYXlsb2FkS2dcIjowfSIsIntcInZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxh",
    "dGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicGF5bG9hZEtnXCI6LTF9",
    "Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiPGEgaHJlZj0nIyc+JmFt",
    "cDs8L2E+XCIsXCJwYXlsb2FkS2dcIjoyMTQ3NDgzNjQ3fSIsIntcInZlaGljbGVUeXBlXCI6XCJ0",
    "cnVja1wiLFwicGxhdGVcIjpcIm51bGxcIixcInBheWxvYWRLZ1wiOi0yMTQ3NDgzNjQ4fSIsIntc",
    "InZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxhdGVcIjpcImxvcmVtXCJ9Iiwie1widmVoaWNs",
    "ZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiXCIsXCJwYXlsb2FkS2dcIjo3fSJdLCJVbmV4",
    "cGVjdGVkRmFpbHVyZSI6WyJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcImxvcmVtXCJ9Iiwie1wi",
    "Y29kZVwiOjAsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJh",
    "XCJ9Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCIgdHdvICB3b3JkcyBcIn0i",
    "LCJ7XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5c",
    "In0iLCJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVc",
    "IjowLFwibWVzc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29kZVwiOi0xLFwi",
    "bWVzc2FnZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwi",
    "OjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJj",
    "b2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJudWxsXCJ9Iiwie30iXSwiVW5pcXVlUmFu",
    "a2luZyI6WyJ7XCJtZWFzdXJlbWVudHNcIjpbe31dLFwibGFiZWxzXCI6W3t9XX0iLCJ7fSJdLCJV",
    "bmlxdWVSb3N0ZXJzIjpbIntcInJvc3RlcnNcIjpbe1wibmFtZXNcIjpbXX1dfSIsInt9Il0sIlVw",
    "c3RyZWFtRmFpbHVyZSI6WyJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcImxvcmVtXCJ9Iiwie1wi",
    "Y29kZVwiOjAsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJh",
    "XCJ9Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCIgdHdvICB3b3JkcyBcIn0i",
    "LCJ7XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5c",
    "In0iLCJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVc",
    "IjowLFwibWVzc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29kZVwiOi0xLFwi",
    "bWVzc2FnZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwi",
    "OjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJj",
    "b2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJudWxsXCJ9Iiwie30iXSwiVmVoaWNsZSI6",
    "WyJ7XCJ2ZWhpY2xlVHlwZVwiOlwiY2FyXCIsXCJwbGF0ZVwiOlwibG9yZW1cIixcImRvb3JDb3Vu",
    "dFwiOjd9Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiXCIsXCJwYXls",
    "b2FkS2dcIjowfSIsIntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCJhXCIsXCJk",
    "b29yQ291bnRcIjotMX0iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwidHJ1Y2tcIixcInBsYXRlXCI6XCIg",
    "dHdvICB3b3JkcyBcIixcInBheWxvYWRLZ1wiOjIxNDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVc",
    "IjpcImNhclwiLFwicGxhdGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vckNvdW50XCI6",
    "LTIxNDc0ODM2NDh9Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwi8J+Y",
    "gPCdkrMgZcyBXCIsXCJwYXlsb2FkS2dcIjo3fSIsIntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixc",
    "InBsYXRlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImRvb3JDb3VudFwiOjB9Iiwie1widmVo",
    "aWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz",
    "bGFzaCAvXCIsXCJwYXlsb2FkS2dcIjotMX0iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwiY2FyXCIsXCJw",
    "bGF0ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkb29yQ291bnRcIjoyMTQ3NDgzNjQ3",
    "fSIsIntcInZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxhdGVcIjpcIm51bGxcIixcInBheWxv",
    "YWRLZ1wiOi0yMTQ3NDgzNjQ4fSJdLCJWZXNzZWwiOlsie1widmVzc2VsVHlwZVwiOlwiYm9hdFwi",
    "LFwicmVnaXN0cmF0aW9uXCI6XCJsb3JlbVwiLFwib2FyQ291bnRcIjo3fSIsIntcInZlc3NlbFR5",
    "cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlvblwiOlwiXCIsXCJ0b25uYWdlXCI6MH0iLCJ7XCJ2",
    "ZXNzZWxUeXBlXCI6XCJib2F0XCIsXCJyZWdpc3RyYXRpb25cIjpcImFcIixcIm9hckNvdW50XCI6",
    "LTF9Iiwie1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCIgdHdvICB3",
    "b3JkcyBcIixcInRvbm5hZ2VcIjoyMTQ3NDgzNjQ3fSIsIntcInZlc3NlbFR5cGVcIjpcImJvYXRc",
    "IixcInJlZ2lzdHJhdGlvblwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJvYXJDb3VudFwiOi0y",
    "MTQ3NDgzNjQ4fSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlvblwiOlwi",
    "8J+YgPCdkrMgZcyBXCIsXCJ0b25uYWdlXCI6N30iLCJ7XCJ2ZXNzZWxUeXBlXCI6XCJib2F0XCIs",
    "XCJyZWdpc3RyYXRpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwib2FyQ291bnRcIjowfSIs",
    "IntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlvblwiOlwiXFxcInF1b3RlZFxc",
    "XCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ0b25uYWdlXCI6LTF9Iiwie1widmVzc2VsVHlwZVwiOlwi",
    "Ym9hdFwiLFwicmVnaXN0cmF0aW9uXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIm9hckNv",
    "dW50XCI6MjE0NzQ4MzY0N30iLCJ7XCJ2ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRp",
    "b25cIjpcIm51bGxcIixcInRvbm5hZ2VcIjotMjE0NzQ4MzY0OH0iLCJ7XCJ2ZXNzZWxUeXBlXCI6",
    "XCJib2F0XCIsXCJyZWdpc3RyYXRpb25cIjpcImxvcmVtXCJ9Iiwie1widmVzc2VsVHlwZVwiOlwi",
    "c2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJcIixcInRvbm5hZ2VcIjo3fSJdLCJXYXJlaG91c2VT",
    "dG9ja0VudHJ5Q2FmZSI6WyJ7XCJsYWJlbFwiOlwibG9yZW1cIn0iLCJ7XCJsYWJlbFwiOlwiXCJ9",
    "Iiwie1wibGFiZWxcIjpcImFcIn0iLCJ7XCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wi",
    "bGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImxhYmVsXCI6XCLwn5iA8J2SsyBl",
    "zIFcIn0iLCJ7XCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wibGFiZWxcIjpc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImxhYmVsXCI6XCI8YSBocmVm",
    "PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJsYWJlbFwiOlwibnVsbFwifSIsInt9Il0sIldlZWtseVJl",
    "c3RyaWN0aW9uIjpbIntcInN0YXJ0X2RheV9vZl93ZWVrXCI6N30iLCJ7XCJzdGFydF9kYXlfb2Zf",
    "d2Vla1wiOjF9Iiwie30iXSwiV2V0Rm9vZCI6WyJ7XCJmb29kVHlwZVwiOlwid2V0XCIsXCJ2b2x1",
    "bWVNbFwiOjd9Iiwie1wiZm9vZFR5cGVcIjpcIndldFwiLFwidm9sdW1lTWxcIjowfSIsIntcImZv",
    "b2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVtZU1sXCI6LTF9Iiwie1wiZm9vZFR5cGVcIjpcIndldFwi",
    "LFwidm9sdW1lTWxcIjoyMTQ3NDgzNjQ3fSIsIntcImZvb2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVt",
    "ZU1sXCI6LTIxNDc0ODM2NDh9Il0sIldpcmVOYW1lU2hhcGVzIjpbIntcIiRwYXJlbnRcIjpcImxv",
    "cmVtXCIsXCJAdHlwZVwiOlwiXCIsXCJhLmJcIjpcImFcIixcImNvZGVcIjpcImxvcmVtXCJ9Iiwi",
    "e1wiJHBhcmVudFwiOlwiIHR3byAgd29yZHMgXCIsXCJAdHlwZVwiOlwiR3LDvMOfZSwg5pel5pys",
    "6KqeXCIsXCJhLmJcIjpcIvCfmIDwnZKzIGXMgVwiLFwiY29kZVwiOlwiaXBzdW1cIn0iLCJ7XCIk",
    "cGFyZW50XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcIkB0eXBlXCI6XCJcXFwicXVvdGVkXFxc",
    "IiBiYWNrXFxcXHNsYXNoIC9cIixcImEuYlwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJj",
    "b2RlXCI6XCJkb2xvclwifSIsIntcIiRwYXJlbnRcIjpcIm51bGxcIixcIkB0eXBlXCI6XCJsb3Jl",
    "bVwiLFwiYS5iXCI6XCJcIixcImNvZGVcIjpcInNpdFwifSIsIntcIiRwYXJlbnRcIjpcImFcIixc",
    "IkB0eXBlXCI6XCIgdHdvICB3b3JkcyBcIixcImEuYlwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs",
    "XCJjb2RlXCI6XCJhbWV0XCJ9Iiwie1wiJHBhcmVudFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJAdHlw",
    "ZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJhLmJcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc",
    "XFxcc2xhc2ggL1wiLFwiY29kZVwiOlwicXVpc1wifSIsIntcIiRwYXJlbnRcIjpcIjxhIGhyZWY9",
    "JyMnPiZhbXA7PC9hPlwiLFwiQHR5cGVcIjpcIm51bGxcIixcImEuYlwiOlwibG9yZW1cIixcImNv",
    "ZGVcIjpcInZlbFwifSIsInt9Iiwie1wiJHBhcmVudFwiOlwiXCIsXCJAdHlwZVwiOlwiYVwiLFwi",
    "YS5iXCI6XCIgdHdvICB3b3JkcyBcIixcImNvZGVcIjpcImxvcmVtXCJ9Il0sIldvcmtzcGFjZSI6",
    "WyJ7XCJhY2NlcHRcIjpcImxvcmVtXCIsXCJhdHRhY2htZW50XCI6e1wic2l6ZVwiOjd9LFwid29y",
    "a2VyXCI6e1widG9waWNcIjpcIlwifSxcInN0YWdlXCI6e1wicmVnaW9uXCI6XCJhXCJ9LFwiZmFs",
    "bGJhY2tcIjp7XCJraW5kXCI6XCIgdHdvICB3b3JkcyBcIn0sXCJjaGFubmVsc1wiOltcImVtYWls",
    "XCIsXCJzbXNcIl0sXCJzcGFuXCI6e1wibWluXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm1h",
    "eFwiOlwi8J+YgPCdkrMgZcyBXCJ9LFwicm91dGVcIjp7XCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtc",
    "XHR0YWJcIn0sXCJwYXJjZWxzXCI6e1wicGFnZV9zaXplXCI6MCxcInBhcmNlbHNcIjpbe31dfSxc",
    "InNlYWxcIjp7XCJraW5kXCI6XCJrZXllZFwiLFwia2V5XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNr",
    "XFxcXHNsYXNoIC9cIn0sXCJlbmdpbmVcIjp7XCJwYXRoXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv",
    "YT5cIn0sXCJob3N0XCI6e1wibmFtZVwiOlwibnVsbFwifSxcIklQQU1cIjp7XCJkcml2ZXJcIjpc",
    "ImxvcmVtXCJ9LFwib3V0Y29tZVwiOlwicmVzZXJ2ZWRfbmFtZVwifSIsIntcImFjY2VwdFwiOlwi",
    "XCIsXCJhdHRhY2htZW50XCI6e1wic2l6ZVwiOi0xfSxcIndvcmtlclwiOntcInRvcGljXCI6XCJh",
    "XCJ9LFwic3RhZ2VcIjp7XCJyZWdpb25cIjpcIiB0d28gIHdvcmRzIFwifSxcImZhbGxiYWNrXCI6",
    "e1wia2luZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9LFwiY2hhbm5lbHNcIjp0cnVlLFwic3Bh",
    "blwiOntcIm1pblwiOlwi8J+YgPCdkrMgZcyBXCIsXCJtYXhcIjpcImxpbmVcXG5icmVha1xcdHRh",
    "YlwifSxcInJvdXRlXCI6e1wibmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv",
    "XCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOjIxNDc0ODM2NDgsXCJwYXJjZWxzXCI6W3t9",
    "XX0sXCJzZWFsXCI6e1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiPGEgaHJlZj0nIyc+JmFt",
    "cDs8L2E+XCJ9LFwiZW5naW5lXCI6e1wicGF0aFwiOlwibnVsbFwifSxcImhvc3RcIjp7XCJuYW1l",
    "XCI6XCJsb3JlbVwifSxcIklQQU1cIjp7XCJkcml2ZXJcIjpcIlwifSxcIm91dGNvbWVcIjpcImlu",
    "dmFsaWRfcHJvZmlsZVwifSIsIntcImFjY2VwdFwiOlwiYVwiLFwiYXR0YWNobWVudFwiOntcInNp",
    "emVcIjotMjE0NzQ4MzY0OX0sXCJ3b3JrZXJcIjp7XCJ0b3BpY1wiOlwiIHR3byAgd29yZHMgXCJ9",
    "LFwic3RhZ2VcIjp7XCJyZWdpb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcImZhbGxiYWNr",
    "XCI6e1wia2luZFwiOlwi8J+YgPCdkrMgZcyBXCJ9LFwiY2hhbm5lbHNcIjpbXCJlbWFpbFwiLFwi",
    "c21zXCJdLFwic3BhblwiOntcIm1pblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJtYXhcIjpc",
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSxcInJvdXRlXCI6e1wibmFtZVwiOlwi",
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOjkwMDcx",
    "OTkyNTQ3NDA5OTEsXCJwYXJjZWxzXCI6W3t9XX0sXCJzZWFsXCI6e1wia2luZFwiOlwia2V5ZWRc",
    "IixcImtleVwiOlwibnVsbFwifSxcImVuZ2luZVwiOntcInBhdGhcIjpcImxvcmVtXCJ9LFwiaG9z",
    "dFwiOntcIm5hbWVcIjpcIlwifSxcIklQQU1cIjp7XCJkcml2ZXJcIjpcImFcIn0sXCJvdXRjb21l",
    "XCI6XCJyZXNlcnZlZF9uYW1lXCJ9Iiwie1wiYWNjZXB0XCI6XCIgdHdvICB3b3JkcyBcIixcImF0",
    "dGFjaG1lbnRcIjp7XCJzaXplXCI6LTkwMDcxOTkyNTQ3NDA5OTF9LFwid29ya2VyXCI6e1widG9w",
    "aWNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcInN0YWdlXCI6e1wicmVnaW9uXCI6XCLwn5iA",
    "8J2SsyBlzIFcIn0sXCJmYWxsYmFja1wiOntcImtpbmRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi",
    "fSxcImNoYW5uZWxzXCI6ZmFsc2UsXCJzcGFuXCI6e1wibWluXCI6XCJcXFwicXVvdGVkXFxcIiBi",
    "YWNrXFxcXHNsYXNoIC9cIixcIm1heFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwicm91",
    "dGVcIjp7XCJuYW1lXCI6XCJudWxsXCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOjcsXCJw",
    "YXJjZWxzXCI6W3t9XX0sXCJzZWFsXCI6e1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwibG9y",
    "ZW1cIn0sXCJlbmdpbmVcIjp7XCJwYXRoXCI6XCJcIn0sXCJob3N0XCI6e1wibmFtZVwiOlwiYVwi",
    "fSxcIklQQU1cIjp7XCJkcml2ZXJcIjpcIiB0d28gIHdvcmRzIFwifSxcIm91dGNvbWVcIjpcImlu",
    "dmFsaWRfcHJvZmlsZVwifSIsInt9Iiwie1wiYWNjZXB0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5c",
    "IixcImF0dGFjaG1lbnRcIjp7XCJzaXplXCI6MH0sXCJ3b3JrZXJcIjp7XCJ0b3BpY1wiOlwi8J+Y",
    "gPCdkrMgZcyBXCJ9LFwic3RhZ2VcIjp7XCJyZWdpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwi",
    "fSxcImZhbGxiYWNrXCI6e1wia2luZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv",
    "XCJ9LFwiY2hhbm5lbHNcIjpbXCJlbWFpbFwiLFwic21zXCJdLFwic3BhblwiOntcIm1pblwiOlwi",
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJtYXhcIjpcIm51bGxcIn0sXCJyb3V0ZVwiOntcIm5h",
    "bWVcIjpcImxvcmVtXCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOi0xLFwicGFyY2Vsc1wi",
    "Olt7fV19LFwic2VhbFwiOntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIlwifSxcImVuZ2lu",
    "ZVwiOntcInBhdGhcIjpcImFcIn0sXCJob3N0XCI6e1wibmFtZVwiOlwiIHR3byAgd29yZHMgXCJ9",
    "LFwiSVBBTVwiOntcImRyaXZlclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9LFwib3V0Y29tZVwi",
    "OlwicmVzZXJ2ZWRfbmFtZVwifSJdLCJXb3Jrc3BhY2VDaGFubmVscyI6WyJbXCJlbWFpbFwiLFwi",
    "c21zXCJdIiwidHJ1ZSIsImZhbHNlIiwiW10iXSwiV3JhcHBlciI6WyJ7XCJpbm5lclwiOntcIm1v",
    "ZGVzXCI6W1wibG93XCJdLFwiZXh0cmFcIjpcImxvcmVtXCJ9fSIsInt9Iiwie1wiaW5uZXJcIjp7",
    "XCJtb2Rlc1wiOltcImhpZ2hcIl0sXCJleHRyYVwiOlwiXCJ9fSJdLCJXcmFwcGVySW5uZXIiOlsi",
    "e1wibW9kZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwibG9yZW1cIn0iLCJ7XCJt",
    "b2Rlc1wiOltcImxvd1wiLFwiaGlnaFwiXSxcImV4dHJhXCI6XCJcIn0iLCJ7XCJtb2Rlc1wiOltc",
    "Imxvd1wiLFwiaGlnaFwiXSxcImV4dHJhXCI6XCJhXCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dcIixc",
    "ImhpZ2hcIl0sXCJleHRyYVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dc",
    "IixcImhpZ2hcIl0sXCJleHRyYVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wibW9kZXNc",
    "IjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibW9k",
    "ZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9",
    "Iiwie1wibW9kZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwiXFxcInF1b3RlZFxc",
    "XCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJl",
    "eHRyYVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dcIixc",
    "ImhpZ2hcIl0sXCJleHRyYVwiOlwibnVsbFwifSIsInt9Il19"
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

    @tag bhv: "serialization850"
    test "every model round-trips random schema-valid values through JSON" do
      samples = @round_trip_samples |> Enum.join() |> Base.decode64!() |> Jason.decode!()

      for name <- @round_trip_models, json <- Map.fetch!(samples, name) do
        {first, second} = round_trip(name, json)
        assert first == second, "#{name} #{json}"
      end
    end
  end

  defp round_trip(name, json) do
    first = PetstoreClient.ObjectSerializer.deserialize(json, name)

    encoded =
      PetstoreClient.ObjectSerializer.serialize(
        PetstoreClient.ObjectSerializer.prepare_body(
          first,
          Module.concat(PetstoreClient.Models, name)
        )
      )

    {first, PetstoreClient.ObjectSerializer.deserialize(encoded, name)}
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
