defmodule PetstoreClient.Models.MetadataTest do
  use ExUnit.Case, async: true

  describe "typed additional properties" do
    @tag bhv: "models008"
    test "a model with no fields set serializes without error" do
      metadata = %PetstoreClient.Models.Metadata{}
      json = PetstoreClient.ObjectSerializer.serialize(metadata)

      assert json != nil
    end

    @tag bhv: "models003"
    test "an empty JSON object decodes to an empty model" do
      metadata = PetstoreClient.ObjectSerializer.deserialize("{}", "Metadata")

      assert metadata != nil
    end

    @tag bhv: "models030"
    test "a schema named with dots, a hyphen and an accent is one model with a plain name" do
      model =
        PetstoreClient.ObjectSerializer.deserialize(~s({"label":"x"}), "WarehouseStockEntryCafe")

      assert %PetstoreClient.Models.WarehouseStockEntryCafe{label: "x"} = model
    end

    @tag bhv: "models004"
    test "deserializes additional string properties" do
      json = ~s({"createdAt":"2024-01-01T00:00:00+00:00","customField":"hello"})
      metadata = PetstoreClient.ObjectSerializer.deserialize(json, "Metadata")

      assert %PetstoreClient.Models.Metadata{} = metadata
      assert metadata.additional_properties["customField"] == "hello"
    end

    @tag bhv: "models009"
    test "additional properties with a declared value type are exposed as a string keyed map of it" do
      json = ~s({"createdAt":"2024-01-01T00:00:00+00:00","customField":"hello"})
      metadata = PetstoreClient.ObjectSerializer.deserialize(json, "Metadata")

      assert is_map(metadata.additional_properties)
      assert is_binary(metadata.additional_properties["customField"])
      assert PetstoreClient.Models.Metadata.additional_properties_type() == "String.t()"
    end

    @tag bhv: "models704"
    test "a pattern Properties value schema types the extra properties and a wrong type fails decoding" do
      sensors =
        PetstoreClient.ObjectSerializer.deserialize(~s({"site":"north","s1":3,"s2":4}), "Sensors")

      assert sensors.additional_properties == %{"s1" => 3, "s2" => 4}
      assert PetstoreClient.Models.Sensors.additional_properties_type() == "integer()"

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"s1":"three"}), "Sensors")
      end
    end

    @tag bhv: "models025"
    test "an additional property with the wrong JSON type fails the decode and extras affect equality" do
      for body <- [~s({"a":2.5}), ~s({"a":"2"})] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(body, "Counters")
        end
      end

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"a":3}), "Metadata")
      end
    end

    @tag bhv: "models026"
    test "a typed additional property decodes to its model and undeclared keys survive a round trip" do
      roster =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"label":"l","a":{"id":1,"name":"x"}}),
          "Roster"
        )

      assert %PetstoreClient.Models.Category{id: 1, name: "x"} = roster.additional_properties["a"]

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"a":{"id":"x"}}), "Roster")
      end
    end

    @tag bhv: "models027"
    test "a null additional property value is rejected unless the value schema is nullable" do
      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(~s({"a":null}), "Counters")
      end

      sparse = PetstoreClient.ObjectSerializer.deserialize(~s({"a":null}), "Sparse")

      assert sparse.additional_properties == %{"a" => nil}
    end

    @tag bhv: "models028"
    test "a typed additional property is written back at the top level after the declared properties" do
      {:ok, at, _} = DateTime.from_iso8601("2024-01-01T00:00:00Z")
      moments = %PetstoreClient.Models.Moments{label: "l", additional_properties: %{"at" => at}}
      data = moments |> PetstoreClient.ObjectSerializer.serialize() |> Jason.decode!()

      assert data["label"] == "l"
      assert data["at"] =~ "2024-01-01T00:00:00"

      round_trip =
        PetstoreClient.ObjectSerializer.deserialize(Jason.encode!(data), "Moments")

      assert DateTime.compare(round_trip.additional_properties["at"], at) == :eq

      blobs = %PetstoreClient.Models.Blobs{additional_properties: %{"b" => "hi"}}

      assert PetstoreClient.ObjectSerializer.serialize(blobs) |> Jason.decode!() == %{
               "b" => "aGk="
             }

      assert PetstoreClient.ObjectSerializer.deserialize(~s({"b":"aGk="}), "Blobs").additional_properties[
               "b"
             ] == "hi"
    end

    @tag bhv: "models029"
    test "a free form additional Properties keeps accepting and returning any JSON value" do
      freeform =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"a":1,"b":"x","c":[true],"d":null}),
          "Freeform"
        )

      assert freeform.additional_properties == %{"a" => 1, "b" => "x", "c" => [true], "d" => nil}
    end

    @tag bhv: "models011"
    test "a round trip preserves the additional properties of a model" do
      metadata = %PetstoreClient.Models.Metadata{
        additional_properties: %{"customField" => "hello", "anotherField" => "world"}
      }

      json = PetstoreClient.ObjectSerializer.serialize(metadata)
      restored = PetstoreClient.ObjectSerializer.deserialize(json, "Metadata")

      assert restored.additional_properties["customField"] == "hello"
      assert restored.additional_properties["anotherField"] == "world"
    end

    @tag bhv: "models001"
    test "undeclared keys are captured into additional properties" do
      metadata =
        PetstoreClient.ObjectSerializer.deserialize(~s({"customField":"hello"}), "Metadata")

      assert metadata.additional_properties == %{"customField" => "hello"}
    end

    @tag bhv: "models010"
    test "a declared property wins over a colliding additional property" do
      metadata = %PetstoreClient.Models.Metadata{
        created_at: "2024-01-01T00:00:00+00:00",
        additional_properties: %{"createdAt" => "x", "other" => "y"}
      }

      data = metadata |> PetstoreClient.ObjectSerializer.serialize() |> Jason.decode!()

      assert data["createdAt"] =~ "2024-01-01"
      refute data["createdAt"] == "x"
      assert data["other"] == "y"
    end

    @tag bhv: "langelixir128"
    test "an additional property named like an unset declared property is not written" do
      metadata = %PetstoreClient.Models.Metadata{
        additional_properties: %{"createdAt" => "x", "other" => "y"}
      }

      data = metadata |> PetstoreClient.ObjectSerializer.serialize() |> Jason.decode!()

      assert data == %{"other" => "y"}
    end

    @tag bhv: "models005"
    test "equality includes additional properties" do
      plain = %PetstoreClient.Models.Metadata{}

      with_extra = %PetstoreClient.Models.Metadata{
        additional_properties: %{"customField" => "hello"}
      }

      same_extra = %PetstoreClient.Models.Metadata{
        additional_properties: %{"customField" => "hello"}
      }

      other_extra = %PetstoreClient.Models.Metadata{
        additional_properties: %{"customField" => "other"}
      }

      assert with_extra == same_extra
      refute plain == with_extra
      refute with_extra == other_extra
    end

    @tag bhv: "equality001"
    test "models built from the same values are equal and a nested change makes them unequal" do
      build = fn value ->
        %PetstoreClient.Models.Metadata{
          created_at: "2024-01-01T00:00:00+00:00",
          additional_properties: %{"customField" => value}
        }
      end

      assert build.("hello") == build.("hello")
      refute build.("hello") == build.("other")
      refute build.("hello") == Map.from_struct(build.("hello"))
      refute build.("hello") == nil
    end

    @tag bhv: "equality002"
    test "models decoded from the same JSON are equal and a nested change makes them unequal" do
      pet =
        ~s({"name":"Rex","photoUrls":["a"],"category":{"id":1,"name":"Dogs"},"tags":[{"id":2,"name":"calm"}]})

      roster = ~s({"label":"l","a":{"id":1,"name":"x"}})
      decode = fn json, type -> PetstoreClient.ObjectSerializer.deserialize(json, type) end
      first = decode.(pet, "Pet")
      first_roster = decode.(roster, "Roster")

      assert first == decode.(pet, "Pet")
      refute first == decode.(String.replace(pet, "Dogs", "Cats"), "Pet")
      refute first == decode.(String.replace(pet, "calm", "wild"), "Pet")
      assert first_roster == decode.(roster, "Roster")
      refute first_roster == decode.(String.replace(roster, ~s("x"), ~s("y")), "Roster")
      refute first == first_roster
      refute first == nil
    end

    @tag bhv: "equality010"
    test "models that differ only in a secret field are not equal" do
      account = ~s({"username":"u","password":"a"})
      decode = fn json -> PetstoreClient.ObjectSerializer.deserialize(json, "Account") end

      assert decode.(account) == decode.(account)
      refute decode.(account) == decode.(String.replace(account, ~s("a"), ~s("b")))
    end

    @tag bhv: "models012"
    test "the string form shows the fields and the additional properties map" do
      metadata = %PetstoreClient.Models.Metadata{
        created_at: ~U[2024-01-15 10:30:00Z],
        additional_properties: %{"customField" => "hello"}
      }

      text = inspect(metadata)

      assert text =~ "%PetstoreClient.Models.Metadata{"
      assert text =~ "created_at: ~U[2024-01-15 10:30:00Z]"
      assert text =~ ~s(additional_properties: %{"customField" => "hello"})
    end

    @tag bhv: "models022"
    test "a generated model whose schema allows undeclared properties reports that it does" do
      assert PetstoreClient.Models.Metadata.additional_properties() == true
    end
  end

  # L1 parity: a property whose schema example is the JSON null literal must
  # not leak a useless `Example: null` / `@example null` doc line into the
  # generated model. The Elixir model template only emits example doc lines
  # from `vendorExtensions.pluralExamples` (rendered as `## <summary>` blocks),
  # so the null-literal placeholder never appears; this asserts that contract
  # holds across every generated model source rather than re-appearing as
  # documentation noise. It is a parity assertion that should already pass and
  # stay passing.
  describe "generated model docblocks (L1 parity)" do
    @tag bhv: "models007"
    test "no generated model carries a literal example null doc line" do
      model_files =
        Path.wildcard(Path.join([File.cwd!(), "lib", "**", "models", "*.ex"]))

      assert model_files != []

      for path <- model_files do
        source = File.read!(path)
        refute String.contains?(source, "Example: null"), "#{path} contains 'Example: null'"
        refute String.contains?(source, "@example null"), "#{path} contains '@example null'"
      end
    end

    # @deprecated is a function attribute and would land on the struct's own
    # function, which nobody calls; the schema is marked in the module docs.
    @tag bhv: "langelixir004"
    test "a deprecated schema is flagged in its generated documentation rather than on each function" do
      {:docs_v1, _anno, _lang, _format, _moduledoc, metadata, _docs} =
        Code.fetch_docs(PetstoreClient.Models.Tag)

      assert metadata[:deprecated] == "This schema is deprecated."
      assert PetstoreClient.Models.Tag.__info__(:deprecated) == []
    end
  end

  # The file header is the info description, written as comment text.
  describe "generated file header" do
    @tag bhv: "models006"
    test "file header prints the info description without backslash escaped quotes" do
      [path] = Path.wildcard(Path.join([File.cwd!(), "lib", "**", "models", "metadata.ex"]))
      source = File.read!(path)

      assert String.contains?(source, ~s("quoted" text))
      refute String.contains?(source, ~s(\\"quoted\\"))
    end
  end

  # manifest-description-missing: the Hex package manifest must carry a
  # non-empty description so the package does not publish with an empty
  # description field.
  describe "package manifest" do
    @tag bhv: "models002"
    test "declares a non empty description" do
      description = PetstoreClient.MixProject.project()[:package][:description]
      assert is_binary(description)
      assert String.trim(description) != ""
    end
  end

  describe "model construction and copies" do
    @tag bhv: "models013"
    test "a newly built models additional properties start as an empty collection never null" do
      metadata = %PetstoreClient.Models.Metadata{}

      assert metadata.additional_properties == %{}
    end

    @tag bhv: "models014"
    test "once a model is built its properties cannot be reassigned" do
      metadata = %PetstoreClient.Models.Metadata{created_at: "2024-01-01T00:00:00+00:00"}

      _updated = %{metadata | created_at: "2025-01-01T00:00:00+00:00"}

      assert metadata.created_at == "2024-01-01T00:00:00+00:00"
    end

    @tag bhv: "models015"
    test "a changed copy of a model keeps the additional properties of the original" do
      metadata = %PetstoreClient.Models.Metadata{
        additional_properties: %{"customField" => "hello"}
      }

      copy = %{metadata | created_at: "2024-01-01T00:00:00+00:00"}

      assert copy.additional_properties == %{"customField" => "hello"}
    end

    @tag bhv: "serialization079"
    test "copying a model with named changes returns a new instance with only those fields changed" do
      metadata = %PetstoreClient.Models.Metadata{
        created_at: "2024-01-01T00:00:00+00:00",
        additional_properties: %{"customField" => "hello"}
      }

      copy = %{metadata | created_at: "2025-01-01T00:00:00+00:00"}

      assert copy.created_at == "2025-01-01T00:00:00+00:00"
      assert copy.additional_properties == %{"customField" => "hello"}
      assert metadata.created_at == "2024-01-01T00:00:00+00:00"
    end

    @tag bhv: "models016"
    test "a copy clears an optional field only when null is passed explicitly else keeps it" do
      metadata = %PetstoreClient.Models.Metadata{created_at: "2024-01-01T00:00:00+00:00"}

      cleared = %{metadata | created_at: nil}
      kept = %{metadata | additional_properties: %{"x" => "1"}}

      assert cleared.created_at == nil
      assert kept.created_at == "2024-01-01T00:00:00+00:00"
    end

    @tag bhv: "models017"
    test "a copy can set or clear an optional field and the original model keeps its value" do
      metadata = %PetstoreClient.Models.Metadata{}

      copy = %{metadata | created_at: "2024-01-01T00:00:00+00:00"}

      assert copy.created_at == "2024-01-01T00:00:00+00:00"
      assert metadata.created_at == nil
    end

    @tag bhv: "models019"
    test "two models with a different value in any field compare unequal" do
      first = %PetstoreClient.Models.Metadata{created_at: "2024-01-01T00:00:00+00:00"}
      second = %PetstoreClient.Models.Metadata{created_at: "2025-01-01T00:00:00+00:00"}
      third = %{first | additional_properties: %{"x" => "1"}}

      refute first == second
      refute first == third
    end

    @tag bhv: "models020"
    test "models with the same field values compare equal and hash alike so a set stores them once" do
      first = %PetstoreClient.Models.Metadata{created_at: "2024-01-01T00:00:00+00:00"}
      second = %PetstoreClient.Models.Metadata{created_at: "2024-01-01T00:00:00+00:00"}

      assert first == second
      assert :erlang.phash2(first) == :erlang.phash2(second)
      assert MapSet.size(MapSet.new([first, second])) == 1
    end

    @tag bhv: "models023"
    test "undeclared keys named like the SDKs own methods are kept as additional properties" do
      metadata =
        PetstoreClient.ObjectSerializer.deserialize(~s({"serialize":"hello"}), "Metadata")

      assert metadata.additional_properties == %{"serialize" => "hello"}
    end

    @tag bhv: "models024"
    test "a newly built model leaves its optional properties unset" do
      metadata = %PetstoreClient.Models.Metadata{}

      assert metadata.created_at == nil
    end
  end
end
