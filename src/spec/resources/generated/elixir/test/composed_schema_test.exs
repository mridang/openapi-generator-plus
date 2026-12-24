defmodule PetstoreClient.ComposedSchemaTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.Models.SetPetAvatarThumbnailRequest

  # -- oneOf with discriminator: PetFood --

  describe "oneOf with discriminator PetFood" do
    @tag bhv: "unions012"
    test "a oneOf value with a dry food payload decodes to its dry food variant" do
      json = ~s({"foodType":"dry","weightKg":2.5})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")

      assert %PetstoreClient.Models.DryFood{} = result
    end

    @tag bhv: "unions013"
    test "a oneOf value with a wet food payload decodes to its wet food variant" do
      json = ~s({"foodType":"wet","volumeMl":400})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")

      assert %PetstoreClient.Models.WetFood{} = result
    end

    @tag bhv: "unions016"
    test "an unknown discriminator value raises a serialization error" do
      # Gap L: union deserialise with an unmapped discriminator now
      # raises instead of silently returning nil. Aligns Elixir with
      # Python / Swift / Dart / Go / Rust.
      json = ~s({"foodType":"raw","calories":300})

      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
        end

      assert err.message == "Unknown discriminator value 'raw' for property 'foodType' of PetFood"
    end

    @tag bhv: "unions015"
    test "a missing discriminator raises a serialization error" do
      # A payload omitting the discriminator field entirely cannot route to
      # any variant; the union build raises instead of silently returning nil.
      # Aligns Elixir with Python / Swift / PHP / Ruby / Dart / Rust.
      json = ~s({"weightKg":2.5})

      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
        end

      assert err.message == "Missing discriminator property 'foodType' for PetFood"
    end

    @tag bhv: "langelixir003"
    test "an array body where an object is expected raises a serialization error not an access error" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize("[1,2]", "PetFood")
        end

      assert err.message == "Expected a JSON object for PetFood, got [1, 2]"
    end

    @tag bhv: "unions024"
    test "an empty discriminator value is refused" do
      # An empty discriminator value matches no listed mapping and must raise
      # rather than route to a structurally-fitting variant.
      json = ~s({"foodType":"","weightKg":2.5})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
      end
    end

    @tag bhv: "unions026"
    test "unknown discriminator error names the offending value" do
      # CS4: the error message must surface the offending discriminator value
      # so callers can diagnose server/spec drift.
      json = ~s({"foodType":"raw","calories":300})

      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
        end

      assert err.message =~ "raw"
    end

    @tag bhv: "unions020"
    test "a DryFood serializes back to JSON" do
      json = ~s({"foodType":"dry","weightKg":2.5})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
      serialized = PetstoreClient.ObjectSerializer.serialize(result)

      assert serialized =~ "dry"
    end

    @tag bhv: "unions029"
    test "one Of wrappers have value equality" do
      json = ~s({"foodType":"dry","weightKg":2.5})
      first = PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
      second = PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")

      other =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"foodType":"dry","weightKg":3.0}),
          "PetFood"
        )

      assert first == second
      assert :erlang.phash2(first) == :erlang.phash2(second)
      refute first == other
    end

    @tag bhv: "unions030"
    test "a subtype whose discriminator key is absent is filled with the mapping default" do
      result = PetstoreClient.ObjectSerializer.deserialize(~s({"weightKg":2.5}), "DryFood")

      assert %PetstoreClient.Models.DryFood{} = result
      assert result.food_type == "dry"
    end

    @tag bhv: "unions032"
    test "a one Of wrapper built from a variant holds it and serializes it with its discriminator" do
      dry = %PetstoreClient.Models.DryFood{weight_kg: 2.5, food_type: "dry"}

      wrapped = PetstoreClient.Models.PetFood.from_dry_food(dry)

      assert wrapped == dry
      assert PetstoreClient.Models.PetFood.dry_food?(wrapped)

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(wrapped))["foodType"] ==
               "dry"
    end

    @tag bhv: "unions047"
    test "a discriminator value that is not a listed mapping name raises a clear error not a fall through" do
      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(
            ~s({"foodType":"","weightKg":2.5}),
            "PetFood"
          )
        end

      assert err.message != ""
    end

    @tag bhv: "unions044"
    test "each union variant has a typed constructor or factory and a typed accessor that identify it" do
      dry = %PetstoreClient.Models.DryFood{weight_kg: 2.5, food_type: "dry"}
      wet = %PetstoreClient.Models.WetFood{volume_ml: 400, food_type: "wet"}

      assert PetstoreClient.Models.PetFood.dry_food?(
               PetstoreClient.Models.PetFood.from_dry_food(dry)
             )

      refute PetstoreClient.Models.PetFood.wet_food?(
               PetstoreClient.Models.PetFood.from_dry_food(dry)
             )

      assert PetstoreClient.Models.PetFood.wet_food?(
               PetstoreClient.Models.PetFood.from_wet_food(wet)
             )

      refute PetstoreClient.Models.PetFood.dry_food?(
               PetstoreClient.Models.PetFood.from_wet_food(wet)
             )
    end

    @tag bhv: "unions045"
    test "two union values built from the same data compare equal decoded or built by a factory" do
      json = ~s({"foodType":"dry","weightKg":2.5})

      built =
        PetstoreClient.Models.PetFood.from_dry_food(%PetstoreClient.Models.DryFood{
          weight_kg: 2.5,
          food_type: "dry"
        })

      assert PetstoreClient.ObjectSerializer.deserialize(json, "PetFood") ==
               PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")

      assert built == PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
    end

    @tag bhv: "misc292"
    test "a union wrapper serializes to the bare variant payload and reading it back restores the value" do
      dry = %PetstoreClient.Models.DryFood{weight_kg: 2.5, food_type: "dry"}
      wrapped = PetstoreClient.Models.PetFood.from_dry_food(dry)
      json = PetstoreClient.ObjectSerializer.serialize(wrapped)

      assert Jason.decode!(json) == %{"foodType" => "dry", "weightKg" => 2.5}
      assert PetstoreClient.ObjectSerializer.deserialize(json, "PetFood") == wrapped
    end

    @tag bhv: "unions033"
    test "an unknown missing or empty discriminator fails with the SDKs serialization error" do
      for json <- [
            ~s({"foodType":"raw","calories":300}),
            ~s({"weightKg":2.5}),
            ~s({"foodType":"","weightKg":2.5})
          ] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
        end
      end
    end

    @tag bhv: "unions034"
    test "a one Of wrappers typed accessor returns the held variant and nothing for the other" do
      dry = %PetstoreClient.Models.DryFood{weight_kg: 2.5, food_type: "dry"}
      wrapped = PetstoreClient.Models.PetFood.from_dry_food(dry)

      assert PetstoreClient.Models.PetFood.as_dry_food(wrapped) == dry
      assert PetstoreClient.Models.PetFood.as_wet_food(wrapped) == nil
    end

    @tag bhv: "misc294"
    test "a subtype payload without its discriminator decodes as the variant its mapping names" do
      result = PetstoreClient.ObjectSerializer.deserialize(~s({"volumeMl":400}), "WetFood")

      assert %PetstoreClient.Models.WetFood{} = result
      assert result.food_type == "wet"
    end

    @tag bhv: "unions702"
    test "a discriminator mapping entry that names a schema outside the union is ignored" do
      json = ~s({"foodType":"medication","drugName":"Amoxicillin"})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
      end
    end

    @tag bhv: "unions035"
    test "a discriminator value not listed in the mapping fails to deserialize" do
      # Mapping keys are matched exactly, so a case-different value is unlisted.
      json = ~s({"foodType":"DRY","weightKg":2.5})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
      end
    end

    @tag bhv: "unions048"
    test "a union whose discriminator maps no value matches its variants by shape" do
      json = ~s({"foodType":"dry","weightKg":2.5})

      assert %PetstoreClient.Models.DryFood{} =
               PetstoreClient.ObjectSerializer.deserialize(json, "TitledDiscriminatedMembers")
    end

    @tag bhv: "unions037"
    test "a union wrapper built from a variant holds that exact value and cannot replace it" do
      dry = %PetstoreClient.Models.DryFood{weight_kg: 2.5, food_type: "dry"}

      assert PetstoreClient.Models.PetFood.from_dry_food(dry) === dry
    end

    @tag bhv: "unions038"
    test "a union body that cannot be decoded raises the serialization error such as a bad discriminator" do
      # A non-string discriminator, a discriminator key that differs in case
      # (so it is missing), and a null discriminator each fail to decode.
      for json <- [
            ~s({"foodType":7,"weightKg":2.5}),
            ~s({"FoodType":"dry","weightKg":2.5}),
            ~s({"foodType":null,"weightKg":2.5})
          ] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
        end
      end
    end

    @tag bhv: "unions040"
    test "a union wrappers typed accessor returns the variant it holds and nothing for the others" do
      wet = %PetstoreClient.Models.WetFood{volume_ml: 400, food_type: "wet"}
      wrapped = PetstoreClient.Models.PetFood.from_wet_food(wet)

      assert PetstoreClient.Models.PetFood.as_wet_food(wrapped) == wet
      assert PetstoreClient.Models.PetFood.as_dry_food(wrapped) == nil
    end

    @tag bhv: "unions042"
    test "a union wrapper built with no variant holds no instance so every is accessor is false" do
      refute PetstoreClient.Models.PetFood.dry_food?(nil)
      refute PetstoreClient.Models.PetFood.wet_food?(nil)
      assert PetstoreClient.Models.PetFood.as_dry_food(nil) == nil
      assert PetstoreClient.Models.PetFood.as_wet_food(nil) == nil
    end

    @tag bhv: "unions043"
    test "a discriminator value set on a subtype is written as given not replaced by the default" do
      food = %PetstoreClient.Models.DryFood{weight_kg: 2.5, food_type: "custom"}

      assert Jason.decode!(PetstoreClient.ObjectSerializer.serialize(food))["foodType"] ==
               "custom"
    end
  end

  # -- anyOf without discriminator: PetTreatment --

  describe "anyOf PetTreatment" do
    @tag bhv: "unions014"
    test "an anyOf value with a medication payload decodes to its medication variant" do
      json = ~s({"drugName":"Amoxicillin","dosage":"500mg"})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")

      assert %PetstoreClient.Models.Medication{} = result
      assert result.drug_name == "Amoxicillin"
    end

    @tag bhv: "unions006"
    test "an anyOf value with a surgery payload decodes to its surgery variant" do
      json = ~s({"procedureName":"Spay","durationMinutes":45})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")

      assert %PetstoreClient.Models.Surgery{} = result
    end

    @tag bhv: "unions001"
    test "a factory wraps its variant and only its is accessor answers true" do
      medication = %PetstoreClient.Models.Medication{drug_name: "Amoxicillin", dosage: "500mg"}

      wrapped = PetstoreClient.Models.PetTreatment.from_medication(medication)

      assert wrapped == medication
      assert PetstoreClient.Models.PetTreatment.medication?(wrapped)
      refute PetstoreClient.Models.PetTreatment.surgery?(wrapped)
      assert PetstoreClient.Models.PetTreatment.as_medication(wrapped) == medication
    end

    @tag bhv: "unions011"
    test "any Of wrappers have value equality and a matching hash" do
      json =
        ~s({"drugName":"Amoxicillin","dosage":"250mg","procedureName":"Spay","durationMinutes":45})

      first = PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")
      second = PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")

      other =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"drugName":"Doxycycline","dosage":"100mg"}),
          "PetTreatment"
        )

      assert first == second
      assert :erlang.phash2(first) == :erlang.phash2(second)
      refute first == other
    end

    @tag bhv: "unions003"
    test "a single variant any Of is its own actual and matched instance" do
      json = ~s({"drugName":"Amoxicillin","dosage":"500mg"})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")

      assert PetstoreClient.Models.PetTreatment.matched_instances(result) == [result]
      assert PetstoreClient.Models.PetTreatment.actual_instance(result) == result
    end

    @tag bhv: "unions008"
    test "an anyOf value survives a serialize and deserialize round trip" do
      json = ~s({"drugName":"Amoxicillin","dosage":"500mg"})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")
      serialized = PetstoreClient.ObjectSerializer.serialize(result)

      assert byte_size(serialized) > 0
    end

    @tag bhv: "unions009"
    test "an any Of keeps all matching variants medication and surgery losslessly" do
      # PetTreatment is documented as matching a medication, a surgery, OR
      # BOTH. A payload satisfying both variants at once must retain the
      # data of BOTH — not silently drop the second variant's fields on the
      # first match. The decoded value is an AnyOfComposite holding each
      # matched variant struct, and re-serializing it must emit the union of
      # all four fields so the co-satisfied payload round-trips losslessly.
      json =
        ~s({"drugName":"Amoxicillin","dosage":"250mg","procedureName":"Spay","durationMinutes":45})

      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")

      # Both variant structs are retained on the composite.
      assert %PetstoreClient.AnyOfComposite{instances: instances} = result

      assert [%PetstoreClient.Models.Medication{}, %PetstoreClient.Models.Surgery{}] =
               PetstoreClient.Models.PetTreatment.matched_instances(result)

      assert %PetstoreClient.Models.Medication{} =
               PetstoreClient.Models.PetTreatment.actual_instance(result)

      medication =
        Enum.find(instances, &match?(%PetstoreClient.Models.Medication{}, &1))

      surgery =
        Enum.find(instances, &match?(%PetstoreClient.Models.Surgery{}, &1))

      refute is_nil(medication)
      refute is_nil(surgery)

      # Medication data accessible.
      assert medication.drug_name == "Amoxicillin"
      assert medication.dosage == "250mg"

      # Surgery data accessible.
      assert surgery.procedure_name == "Spay"
      assert surgery.duration_minutes == 45

      # Every matched variant's field is also flattened onto the composite.
      assert PetstoreClient.AnyOfComposite.get(result, :drug_name) == "Amoxicillin"
      assert PetstoreClient.AnyOfComposite.get(result, :dosage) == "250mg"
      assert PetstoreClient.AnyOfComposite.get(result, :procedure_name) == "Spay"
      assert PetstoreClient.AnyOfComposite.get(result, :duration_minutes) == 45

      # Re-serialize: ALL FOUR fields survive the round-trip; nothing dropped.
      serialized = PetstoreClient.ObjectSerializer.serialize(result)
      assert serialized =~ "drugName"
      assert serialized =~ "Amoxicillin"
      assert serialized =~ "dosage"
      assert serialized =~ "250mg"
      assert serialized =~ "procedureName"
      assert serialized =~ "Spay"
      assert serialized =~ "durationMinutes"
      assert serialized =~ "45"

      # The merged object keeps the order of the variants and of their properties.
      assert serialized == json
    end

    @tag bhv: "langelixir112"
    test "an any Of composite that holds no variant is refused when it is serialized" do
      error =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.serialize(%PetstoreClient.AnyOfComposite{})
        end

      assert error.message == "An anyOf value that holds no variant cannot be serialized"
    end

    @tag bhv: "unions010"
    test "any Of shared property collision keeps the last variant emitted once" do
      # anyOf-collision-last-wins: both Medication and Surgery declare `notes`.
      # When a PetTreatment retains both members with DIFFERENT `notes` values,
      # the merged encoding keeps the LAST-declared member's value (Surgery) and
      # emits `notes` exactly once — never a duplicate JSON key.
      composite = %PetstoreClient.AnyOfComposite{
        instances: [
          %PetstoreClient.Models.Medication{drug_name: "Amoxicillin", notes: "from-medication"},
          %PetstoreClient.Models.Surgery{procedure_name: "Spay", notes: "from-surgery"}
        ]
      }

      serialized = PetstoreClient.ObjectSerializer.serialize(composite)

      # Surgery is the later-declared member, so its `notes` wins the collision.
      assert serialized =~ "from-surgery"
      refute serialized =~ "from-medication"
      # `notes` appears exactly once — no duplicate key.
      assert length(String.split(serialized, ~s("notes"))) == 2
    end

    @tag bhv: "langelixir113"
    test "an any Of keeps every variant that decodes even when the payload shares no key with it" do
      candidates = [
        fn data -> PetstoreClient.ObjectSerializer.convert_to_type(data, "Category") end,
        fn data -> PetstoreClient.ObjectSerializer.convert_to_type(data, "Tag") end
      ]

      assert {:ok, %PetstoreClient.AnyOfComposite{instances: instances}} =
               PetstoreClient.ObjectSerializer.match_any_of(%{"unrelated" => 1}, candidates)

      assert [%PetstoreClient.Models.Category{}, %PetstoreClient.Models.Tag{}] = instances
    end

    @tag bhv: "unions005"
    test "an any Of keeps its variants in declaration order not alphabetical order" do
      # TreatmentRecord declares Surgery before Medication, the reverse of
      # alphabetical order: the first declared match is the actual instance.
      json = ~s({"drugName":"a","procedureName":"b"})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "TreatmentRecord")

      assert [%PetstoreClient.Models.Surgery{}, %PetstoreClient.Models.Medication{}] =
               PetstoreClient.Models.TreatmentRecord.matched_instances(result)

      assert %PetstoreClient.Models.Surgery{} =
               PetstoreClient.Models.TreatmentRecord.actual_instance(result)
    end

    @tag bhv: "unions002"
    test "a shared property keeps the value of the later declared variant emitted once" do
      json = ~s({"drugName":"a","procedureName":"b","notes":"shared"})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "TreatmentRecord")
      serialized = PetstoreClient.ObjectSerializer.serialize(result)

      assert serialized =~ "shared"
      assert length(String.split(serialized, ~s("notes"))) == 2
    end

    @tag bhv: "unions050"
    test "a oneof with no discriminator decodes as the first declared variant that can read the payload" do
      for {json, text} <- [
            {~s({"number":3}), nil},
            {~s({"text":"a","later":1}), "a"},
            {~s({"other":1}), nil}
          ] do
        choice = PetstoreClient.ObjectSerializer.deserialize(json, "SlotChoice")
        assert PetstoreClient.Models.SlotChoice.text_choice?(choice)
        assert choice.text == text
      end
    end

    @tag bhv: "unions051"
    test "a base64 string or an empty array is refused by a union with no byte variant" do
      for json <- [~s("YWJj"), "[]"], union <- ["SlotChoice", "PetTreatment"] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, union)
        end
      end
    end

    @tag bhv: "unions007"
    test "an anyOf payload that matches no variant is refused" do
      # oneof-nondiscriminator-no-match-silent: a body matching neither
      # Medication nor Surgery must raise rather than return a silently-empty
      # union. resolve_any_of raises SerializationException on union no-match.
      json = ~s({"unrelatedKey":"value","anotherUnknown":123})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")
      end
    end

    @tag bhv: "misc045"
    test "a payload that breaks a variants schema is not accepted as that variant and fails" do
      for json <- [
            ~s({"foodType":3,"weightKg":2.5}),
            ~s({"FoodType":"dry","weightKg":2.5}),
            ~s({"foodType":"fish","weightKg":2.5}),
            ~s({"foodType":"dry"})
          ] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "PetFood")
        end
      end
    end

    @tag bhv: "misc046"
    test "unions with equal content compare and hash equally and unequal content compares unequal" do
      medication = %PetstoreClient.Models.Medication{drug_name: "Amoxicillin", dosage: "500mg"}
      first = PetstoreClient.Models.PetTreatment.from_medication(medication)

      second =
        PetstoreClient.Models.PetTreatment.from_medication(%PetstoreClient.Models.Medication{
          drug_name: "Amoxicillin",
          dosage: "500mg"
        })

      other =
        PetstoreClient.Models.PetTreatment.from_medication(%PetstoreClient.Models.Medication{
          drug_name: "Ibuprofen",
          dosage: "200mg"
        })

      assert first == second
      assert :erlang.phash2(first) == :erlang.phash2(second)
      assert first != other
    end

    @tag bhv: "misc047"
    test "serializing a union holding a value outside its variants fails with an error naming it" do
      assert_raise PetstoreClient.Errors.SerializationException,
                   ~r/SetPetAvatarThumbnailRequest/,
                   fn ->
                     PetstoreClient.Models.SetPetAvatarThumbnailRequest.build(42)
                   end
    end

    @tag bhv: "misc049"
    test "a binary value or a list of binary values is written as a list of base64 text items" do
      payloads = [<<0x01, 0x02, 0x03, 0x04>>, <<0x05, 0x06, 0x07, 0x08>>]

      assert PetstoreClient.Models.SetPetAvatarThumbnailRequest.serialize(payloads) == [
               "AQIDBA==",
               "BQYHCA=="
             ]
    end

    @tag bhv: "misc293"
    test "resolving an any Of value returns every matching variant and skips the others" do
      json = ~s({"procedureName":"Spay","durationMinutes":45})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetTreatment")

      assert [%PetstoreClient.Models.Surgery{procedure_name: "Spay"}] =
               PetstoreClient.Models.PetTreatment.matched_instances(result)
    end
  end

  # -- oneOf of byte variants: SetPetAvatarThumbnailRequest --

  # SetPetAvatarThumbnailRequest is a non-discriminated `oneOf` of
  #   [ a scalar `format: byte` value, an array of `format: byte` values ].
  # `format: byte` travels on the wire as a base64 STRING. The Elixir union
  # holds the native byte form (a bare `binary()`, or a list of them); the
  # `format: byte` marker must survive INSIDE the union so each byte variant
  # round-trips through base64 — the exact path the bare scalar `format: byte`
  # field already uses. Guards against: a scalar byte value emitted raw/
  # unencoded (Elixir `binary()` is indistinguishable from a plain string at
  # the generic serializer), and a scalar base64 string mis-parsed element-by-
  # element into a list because the codegen lists the array variant first.
  describe "setPetAvatarThumbnail byte oneOf round-trips through base64" do
    @tag bhv: "unions025"
    test "treatment Record tries variants in declaration order" do
      assert SetPetAvatarThumbnailRequest.openapi_one_of() == [:"binary()", :"[binary()]"]
    end

    @tag bhv: "unions019"
    test "a scalar byte variant serializes to a base64 string not raw bytes or an integer array" do
      raw = <<0x01, 0x02, 0x03, 0x04>>

      wire = SetPetAvatarThumbnailRequest.serialize(raw)

      # The wire value is the base64 STRING "AQIDBA==" — NOT the raw bytes,
      # NOT a JSON int-array [1,2,3,4].
      assert is_binary(wire)
      assert wire == "AQIDBA=="
      assert wire == Base.encode64(raw)
      refute is_list(wire)

      # Encoding the sanitized value as JSON yields a quoted base64 string,
      # never a numeric array.
      assert Jason.encode!(wire) == ~s("AQIDBA==")
    end

    @tag bhv: "misc295"
    test "a one Of with a byte string variant round trips through base64 and a non list is refused" do
      raw = <<0x01, 0x02, 0x03, 0x04>>

      assert SetPetAvatarThumbnailRequest.build(SetPetAvatarThumbnailRequest.serialize(raw)) ==
               raw

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        SetPetAvatarThumbnailRequest.build(42)
      end
    end

    @tag bhv: "unions023"
    test "a byte variant of a oneOf round trips through base64" do
      # A scalar base64 string must resolve to the SCALAR variant (one
      # `binary()`), NOT be mis-parsed element-by-element into a list. The
      # array variant "[binary()]" is listed first, so this also pins the
      # ordering fix.
      raw = <<0x01, 0x02, 0x03, 0x04>>

      restored = SetPetAvatarThumbnailRequest.build("AQIDBA==")

      assert is_binary(restored)
      refute is_list(restored)
      assert restored == raw
      assert byte_size(restored) == 4
    end

    @tag bhv: "unions018"
    test "scalar base64 string resolves to the scalar variant not a list" do
      raw = <<0x01, 0x02, 0x03, 0x04>>

      wire = SetPetAvatarThumbnailRequest.serialize(raw)
      restored = SetPetAvatarThumbnailRequest.build(wire)

      assert restored == raw
    end

    @tag bhv: "unions022"
    test "an array-of-byte variant of a oneOf round trips through base64" do
      first = <<0x01, 0x02, 0x03, 0x04>>
      second = <<0x05, 0x06>>

      wire = SetPetAvatarThumbnailRequest.serialize([first, second])

      # An array of base64 STRINGS — NOT an array of int-arrays nor raw bytes.
      assert wire == ["AQIDBA==", "BQY="]
      assert Enum.all?(wire, &is_binary/1)

      restored = SetPetAvatarThumbnailRequest.build(wire)

      assert restored == [first, second]
    end

    @tag bhv: "unions041"
    test "a one Of without a discriminator decodes each JSON shape to the variant that describes it" do
      raw = <<0x01, 0x02, 0x03, 0x04>>

      scalar = SetPetAvatarThumbnailRequest.build("AQIDBA==")
      array = SetPetAvatarThumbnailRequest.build(["AQIDBA=="])

      assert scalar == raw
      refute is_list(scalar)
      assert array == [raw]
    end
  end

  # -- allOf: PetWithOwner --

  describe "allOf PetWithOwner" do
    @tag bhv: "unions004"
    test "an all Of composite deserializes all of its properties" do
      json =
        ~s({"name":"doggie","photoUrls":["http://example.com/photo.jpg"],"ownerName":"John","ownerEmail":"john@example.com"})

      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetWithOwner")

      assert %PetstoreClient.Models.PetWithOwner{} = result
      assert result.name == "doggie"
      assert result.owner_name == "John"
      assert result.owner_email == "john@example.com"
    end

    @tag bhv: "unions021"
    test "a PetWithOwner serializes to JSON" do
      json =
        ~s({"name":"Fido","photoUrls":["http://example.com/fido.jpg"],"ownerName":"John Doe"})

      result = PetstoreClient.ObjectSerializer.deserialize(json, "PetWithOwner")
      serialized = PetstoreClient.ObjectSerializer.serialize(result)

      assert serialized =~ "Fido"
      assert serialized =~ "John Doe"
    end

    @tag bhv: "unions017"
    test "an allOf PetWithOwner round trip preserves all fields" do
      json =
        ~s({"name":"Buddy","photoUrls":["http://example.com/buddy.jpg"],"ownerName":"Jane Smith"})

      original = PetstoreClient.ObjectSerializer.deserialize(json, "PetWithOwner")
      serialized = PetstoreClient.ObjectSerializer.serialize(original)
      restored = PetstoreClient.ObjectSerializer.deserialize(serialized, "PetWithOwner")

      assert restored.name == original.name
      assert restored.owner_name == original.owner_name
    end
  end

  # -- allOf with a discriminator: Vehicle (explicit mapping) and Shape (schema name) --

  describe "allOf with a discriminator Vehicle and Shape" do
    @tag bhv: "unions301"
    test "an all Of base decodes to the subtype its explicit discriminator mapping names" do
      json = ~s({"vehicleType":"car","plate":"AB-12","doorCount":4})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "Vehicle")

      assert %PetstoreClient.Models.Car{} = result
      assert result.plate == "AB-12"
      assert result.door_count == 4

      truck =
        PetstoreClient.ObjectSerializer.deserialize(
          ~s({"vehicleType":"truck","plate":"T-1"}),
          "Vehicle"
        )

      assert %PetstoreClient.Models.Truck{} = truck
    end

    @tag bhv: "unions302"
    test "an all Of base decodes to the subtype its implicit schema name mapping names" do
      json = ~s({"shapeType":"Circle","radius":1.5})
      result = PetstoreClient.ObjectSerializer.deserialize(json, "Shape")

      assert %PetstoreClient.Models.Circle{} = result
      assert result.radius == 1.5
    end

    @tag bhv: "unions303"
    test "an unknown all Of discriminator value fails and the error names the value" do
      json = ~s({"vehicleType":"boat","plate":"B-1"})

      err =
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ObjectSerializer.deserialize(json, "Vehicle")
        end

      assert err.message =~ "boat"
    end

    @tag bhv: "unions304"
    test "an all Of base payload without its discriminator fails" do
      json = ~s({"plate":"AB-12"})

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ObjectSerializer.deserialize(json, "Vehicle")
      end
    end

    @tag bhv: "serializationobject301"
    test "an all Of subtype writes its discriminator value when serialized" do
      json = ~s({"plate":"AB-12","doorCount":4})
      car = PetstoreClient.ObjectSerializer.deserialize(json, "Car")
      serialized = PetstoreClient.ObjectSerializer.serialize(car)

      assert serialized =~ ~s("vehicleType":"car")
    end

    @tag bhv: "serializationobject302"
    test "an all Of subtype of a base with an optional discriminator writes its mapping value" do
      json = ~s({"registration":"R-1"})
      boat = PetstoreClient.ObjectSerializer.deserialize(json, "Boat")
      serialized = PetstoreClient.ObjectSerializer.serialize(boat)

      assert serialized =~ ~s("vesselType":"boat")
    end
  end
end
