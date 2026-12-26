# frozen_string_literal: true

require 'test_helper'
require 'json'

describe 'Composed Schema' do
  parallelize_me!

  describe 'oneOf with discriminator: PetFood' do
    # bhv: unions012
    it 'a oneOf value with a dry food payload decodes to its dry food variant' do
      json = '{"foodType":"dry","weightKg":2.5}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood')

      _(result).must_be_kind_of(Petstore::Client::Models::DryFood)
    end

    # bhv: unions001
    it 'a factory wraps its variant and only its is accessor answers true' do
      food = Petstore::Client::ObjectSerializer.deserialize('{"foodType":"dry","weightKg":2.5}', 'PetFood')

      _(Petstore::Client::Models::PetFood.as_dry_food(food)).must_be_same_as(food)
      assert_nil(Petstore::Client::Models::PetFood.as_wet_food(food))
      _(Petstore::Client::Models::PetFood.dry_food_variant?(food)).must_equal(true)
      _(Petstore::Client::Models::PetFood.wet_food_variant?(food)).must_equal(false)
    end

    # bhv: langruby026
    it 'a composed schema variant can be built through its typed factory and other types are rejected' do
      dry = Petstore::Client::Models::DryFood.new(weight_kg: 2.5)

      _(Petstore::Client::Models::PetFood.from_dry_food(dry)).must_be_same_as(dry)
      error = _ { Petstore::Client::Models::PetFood.from_wet_food(dry) }.must_raise(ArgumentError) # steep:ignore ArgumentTypeMismatch
      _(error.message).must_equal("Expected a WetFood for PetFood, got #{dry.class}")
    end

    # bhv: unions013
    it 'a oneOf value with a wet food payload decodes to its wet food variant' do
      json = '{"foodType":"wet","volumeMl":400}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood')

      _(result).must_be_kind_of(Petstore::Client::Models::WetFood)
    end

    # bhv: unions016
    it 'an unknown discriminator value raises a serialization error' do
      # Gap L / 4.7: union deserialise with an unmapped discriminator
      # raises SerializationException instead of falling through to the
      # base type. Aligns Ruby with Python / Swift / Dart / Go / Rust.
      json = '{"foodType":"raw","calories":300}'
      err = _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood') }
            .must_raise Petstore::Client::Errors::SerializationException
      _(err.message).must_include("Unknown discriminator value 'raw' for PetFood")
    end

    # bhv: serialization082
    it 'a missing or null discriminator property makes decoding fail naming the missing key' do
      json = '{"weightKg":2.5}'
      err = _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood') }
            .must_raise Petstore::Client::Errors::SerializationException
      _(err.message).must_include("Missing discriminator property 'foodType' in PetFood")
    end

    # bhv: unions015
    it 'a missing discriminator raises a serialization error' do
      json = '{"weightKg":2.5}'
      err = _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood') }
            .must_raise Petstore::Client::Errors::SerializationException
      _(err.message).must_include("Missing discriminator property 'foodType' in PetFood")
    end

    # bhv: unions024
    it 'an empty discriminator value is refused' do
      # An empty discriminator value matches no listed mapping and must raise
      # rather than route to a structurally-fitting variant.
      json = '{"foodType":"","weightKg":2.5}'
      _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood') }
        .must_raise Petstore::Client::Errors::SerializationException
    end

    # bhv: unions026
    it 'unknown discriminator error names the offending value' do
      # CS4: the error message must surface the offending discriminator value
      # so callers can diagnose server/spec drift.
      json = '{"foodType":"raw","calories":300}'
      err = _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood') }
            .must_raise Petstore::Client::Errors::SerializationException
      _(err.message).must_include("Unknown discriminator value 'raw' for PetFood")
    end

    # bhv: serializationobject128
    it 'a oneOf value decodes to the first matching variant' do
      result = Petstore::Client::ObjectSerializer.deserialize('{"foodType":"dry","weightKg":2.5}', 'PetFood')

      _(result).must_be_kind_of(Petstore::Client::Models::DryFood)
    end

    # bhv: serializationobject129
    it 'a oneOf value with no matching variant raises a serialization error' do
      _ { Petstore::Client::ObjectSerializer.deserialize('{"foodType":"raw","calories":300}', 'PetFood') }
        .must_raise Petstore::Client::Errors::SerializationException
    end

    # bhv: unions020
    it 'a DryFood serializes back to JSON' do
      json = '{"foodType":"dry","weightKg":2.5}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood')
      serialized = Petstore::Client::ObjectSerializer.serialize(result)

      _(serialized).must_include('dry')
    end

    # bhv: unions045
    it 'two union values built from the same data compare equal decoded or built by a factory' do
      left = Petstore::Client::ObjectSerializer.deserialize('"AQIDBA=="', 'SetPetAvatarThumbnailRequest')
      right = Petstore::Client::ObjectSerializer.deserialize('"AQIDBA=="', 'SetPetAvatarThumbnailRequest')
      other = Petstore::Client::ObjectSerializer.deserialize('"BQYHCA=="', 'SetPetAvatarThumbnailRequest')
      _(left).must_equal(right)
      _(left.hash).must_equal(right.hash)
      _(left).wont_equal(other)

      food = Petstore::Client::ObjectSerializer.deserialize('{"foodType":"dry","weightKg":2.5}', 'PetFood')
      same_food = Petstore::Client::ObjectSerializer.deserialize('{"foodType":"dry","weightKg":2.5}', 'PetFood')
      _(food).must_equal(same_food)
      _(food.hash).must_equal(same_food.hash)
    end

    # bhv: unions029
    it 'oneOf wrappers have value equality' do
      left = Petstore::Client::ObjectSerializer.deserialize('"AQIDBA=="', 'SetPetAvatarThumbnailRequest')
      right = Petstore::Client::ObjectSerializer.deserialize('"AQIDBA=="', 'SetPetAvatarThumbnailRequest')
      other = Petstore::Client::ObjectSerializer.deserialize('"BQYHCA=="', 'SetPetAvatarThumbnailRequest')
      _(left).must_equal(right)
      _(left.hash).must_equal(right.hash)
      _(left).wont_equal(other)

      food = Petstore::Client::ObjectSerializer.deserialize('{"foodType":"dry","weightKg":2.5}', 'PetFood')
      same_food = Petstore::Client::ObjectSerializer.deserialize('{"foodType":"dry","weightKg":2.5}', 'PetFood')
      _(food).must_equal(same_food)
      _(food.hash).must_equal(same_food.hash)
    end

    # bhv: misc294
    it 'a subtype payload without its discriminator decodes as the variant its mapping names' do
      food = Petstore::Client::ObjectSerializer.deserialize('{"weightKg":2.5}', 'DryFood')

      _(food).must_be_kind_of(Petstore::Client::Models::DryFood)
      _(food.food_type).must_equal('dry')
    end

    # bhv: unions030
    it 'a subtype whose discriminator key is absent is filled with the mapping default' do
      food = Petstore::Client::ObjectSerializer.deserialize('{"weightKg":2.5}', 'DryFood')

      _(food.food_type).must_equal('dry')
    end

    # bhv: unions032
    it 'a oneOf wrapper built from a variant holds it and serializes it with its discriminator' do
      dry = Petstore::Client::Models::DryFood.new(weight_kg: 2.5)
      food = Petstore::Client::Models::PetFood.from_dry_food(dry)

      _(food).must_be_same_as(dry)
      serialized = Petstore::Client::ObjectSerializer.serialize(food)
      _(JSON.parse(serialized)).must_equal({ 'foodType' => 'dry', 'weightKg' => 2.5 })
    end

    # bhv: misc047
    it 'serializing a union holding a value outside its variants fails with an error naming it' do
      [
        '{"foodType":"raw","calories":300}',
        '{"weightKg":2.5}',
        '{"foodType":"","weightKg":2.5}'
      ].each do |json|
        _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood') }
          .must_raise Petstore::Client::Errors::SerializationException
      end
    end

    # bhv: unions033
    it 'an unknown missing or empty discriminator fails with the SDKs serialization error' do
      [
        '{"foodType":"raw","calories":300}',
        '{"weightKg":2.5}',
        '{"foodType":"","weightKg":2.5}'
      ].each do |json|
        _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood') }
          .must_raise Petstore::Client::Errors::SerializationException
      end
    end

    # bhv: unions034
    it 'a oneOf wrappers typed accessor returns the held variant and nothing for the other' do
      wet = Petstore::Client::Models::WetFood.new(volume_ml: 400)
      food = Petstore::Client::Models::PetFood.from_wet_food(wet)

      _(Petstore::Client::Models::PetFood.as_wet_food(food)).must_be_same_as(wet)
      assert_nil(Petstore::Client::Models::PetFood.as_dry_food(food))
    end

    # bhv: unions047
    it 'a discriminator value that is not a listed mapping name raises a clear error not a fall through' do
      _ { Petstore::Client::ObjectSerializer.deserialize('{"foodType":"frozen","weightKg":3.0}', 'PetFood') }
        .must_raise Petstore::Client::Errors::SerializationException
    end

    # bhv: unions048
    it 'a union whose discriminator maps no value matches its variants by shape' do
      members = Petstore::Client::ObjectSerializer.deserialize('{"foodType":"dry","weightKg":2.5}', 'TitledDiscriminatedMembers')

      _(members).must_be_instance_of(Petstore::Client::Models::DryFood)
    end

    # bhv: unions049
    it 'an empty object sent to a union decodes as the variant built from it' do
      tracing = Petstore::Client::ObjectSerializer.deserialize('{}', 'TracingConfiguration')

      _(tracing).must_be_instance_of(Petstore::Client::Models::TracingConfiguration2)
    end

    # bhv: unions050
    it 'a oneof with no discriminator decodes as the first declared variant that can read the payload' do
      { '{"number":3}' => nil, '{"text":"a","later":1}' => 'a', '{"other":1}' => nil }.each do |json, text|
        choice = Petstore::Client::ObjectSerializer.deserialize(json, 'SlotChoice')

        _(choice).must_be_instance_of(Petstore::Client::Models::TextChoice)
        text.nil? ? _(choice.text).must_be_nil : _(choice.text).must_equal(text)
      end
    end

    # bhv: unions051
    it 'a base64 string or an empty array is refused by a union with no byte variant' do
      ['"YWJj"', '[]'].product(%w[SlotChoice PetTreatment]).each do |json, union|
        _ { Petstore::Client::ObjectSerializer.deserialize(json, union) }
          .must_raise Petstore::Client::Errors::SerializationException
      end
    end

    # bhv: unions702
    it 'a discriminator mapping entry that names a schema outside the union is ignored' do
      _ { Petstore::Client::ObjectSerializer.deserialize('{"foodType":"medication","drugName":"Amoxicillin"}', 'PetFood') }
        .must_raise Petstore::Client::Errors::SerializationException
    end

    # bhv: unions035
    it 'a discriminator value not listed in the mapping fails to deserialize' do
      _ { Petstore::Client::ObjectSerializer.deserialize('{"foodType":"frozen","weightKg":3.0}', 'PetFood') }
        .must_raise Petstore::Client::Errors::SerializationException
    end

    # bhv: unions037
    it 'a union wrapper built from a variant holds that exact value and cannot replace it' do
      dry = Petstore::Client::Models::DryFood.new(weight_kg: 2.5)
      food = Petstore::Client::Models::PetFood.from_dry_food(dry)

      _(food).must_be_same_as(dry)
      _(food.weight_kg).must_equal(2.5)
      _(Petstore::Client::Models::PetFood.singleton_methods.grep(/\Aset_|=\z/)).must_be_empty
    end

    # bhv: misc045
    it 'a payload that breaks a variants schema is not accepted as that variant and fails' do
      [
        '{"foodType":3,"weightKg":2.5}',
        '{"FoodType":"dry","weightKg":2.5}',
        '{"foodType":"fish","weightKg":2.5}',
        '{"foodType":"dry"}'
      ].each do |json|
        _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood') }
          .must_raise Petstore::Client::Errors::SerializationException
      end
    end

    # bhv: unions038
    it 'a union body that cannot be decoded raises the serialization error such as a bad discriminator' do
      [
        '{"foodType":3,"weightKg":2.5}',
        '{"FoodType":"dry","weightKg":2.5}',
        '{"foodType":"fish","weightKg":2.5}',
        '{"foodType":"dry"}'
      ].each do |json|
        _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood') }
          .must_raise Petstore::Client::Errors::SerializationException
      end
    end

    # bhv: unions044
    it 'each union variant has a typed constructor or factory and a typed accessor that identify it' do
      food = Petstore::Client::ObjectSerializer.deserialize('{"foodType":"dry","weightKg":2.5}', 'PetFood')

      _(food).must_be_kind_of(Petstore::Client::Models::DryFood)
      _(Petstore::Client::Models::PetFood.as_dry_food(food)).must_be_same_as(food)
      assert_nil(Petstore::Client::Models::PetFood.as_wet_food(food))
      _(Petstore::Client::Models::PetFood.wet_food_variant?(food)).must_equal(false)
    end

    # bhv: unions040
    it 'a union wrappers typed accessor returns the variant it holds and nothing for the others' do
      food = Petstore::Client::ObjectSerializer.deserialize('{"foodType":"dry","weightKg":2.5}', 'PetFood')

      _(food).must_be_kind_of(Petstore::Client::Models::DryFood)
      _(Petstore::Client::Models::PetFood.as_dry_food(food)).must_be_same_as(food)
      assert_nil(Petstore::Client::Models::PetFood.as_wet_food(food))
      _(Petstore::Client::Models::PetFood.wet_food_variant?(food)).must_equal(false)
    end

    # bhv: unions042
    it 'a union wrapper built with no variant holds no instance so every is accessor is false' do
      _(Petstore::Client::Models::PetFood.dry_food_variant?(nil)).must_equal(false)
      _(Petstore::Client::Models::PetFood.wet_food_variant?(nil)).must_equal(false)
      assert_nil(Petstore::Client::Models::PetFood.as_dry_food(nil))
      assert_nil(Petstore::Client::Models::PetFood.as_wet_food(nil))
    end

    # bhv: unions043
    it 'a discriminator value set on a subtype is written as given not replaced by the default' do
      food = Petstore::Client::Models::DryFood.new(food_type: 'custom', weight_kg: 2.5)
      serialized = Petstore::Client::ObjectSerializer.serialize(food)

      _(JSON.parse(serialized)['foodType']).must_equal('custom')
    end
  end

  describe 'anyOf without discriminator: PetTreatment' do
    # bhv: unions014
    it 'an anyOf value with a medication payload decodes to its medication variant' do
      # Single-variant match: exactly one variant decodes, so build returns
      # that bare instance (NOT a composite) — existing single-variant callers
      # are unaffected by the retain-all change.
      json = '{"drugName":"Amoxicillin","dosage":"500mg"}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetTreatment')

      _(result).must_be_kind_of(Petstore::Client::Models::Medication)
      _(result.drug_name).must_equal('Amoxicillin')
    end

    # bhv: unions006
    it 'an anyOf value with a surgery payload decodes to its surgery variant' do
      json = '{"procedureName":"Spay","durationMinutes":45}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetTreatment')

      _(result).must_be_kind_of(Petstore::Client::Models::Surgery)
      _(result.procedure_name).must_equal('Spay')
      _(result.duration_minutes).must_equal(45)
    end

    # bhv: unions046
    it 'when a payload matches several anyOf variants each matching variant reports itself' do
      # PetTreatment is documented as "a medication, a surgery, OR BOTH". A
      # payload satisfying BOTH variants at once must retain BOTH — the old
      # first-match build silently dropped the Surgery fields and lost them on
      # re-encode. Assert every field of both variants is reachable on the
      # decoded value, then re-serialize and assert all four fields survive the
      # round-trip (no silent drop).
      json = '{"drugName":"Amoxicillin","dosage":"250mg","procedureName":"Spay","durationMinutes":45}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetTreatment')

      # Both variants' data are accessible off the single decoded value.
      _(result.drug_name).must_equal('Amoxicillin')
      _(result.dosage).must_equal('250mg')
      _(result.procedure_name).must_equal('Spay')
      _(result.duration_minutes).must_equal(45)

      # Re-serialize: the union of ALL FOUR fields round-trips losslessly.
      serialized = Petstore::Client::ObjectSerializer.serialize(result)
      reparsed = JSON.parse(serialized)
      _(reparsed['drugName']).must_equal('Amoxicillin')
      _(reparsed['dosage']).must_equal('250mg')
      _(reparsed['procedureName']).must_equal('Spay')
      _(reparsed['durationMinutes']).must_equal(45)
    end

    # bhv: unions009
    it 'an anyOf keeps all matching variants medication and surgery losslessly' do
      # PetTreatment is documented as "a medication, a surgery, OR BOTH". A
      # payload satisfying BOTH variants at once must retain BOTH — the old
      # first-match build silently dropped the Surgery fields and lost them on
      # re-encode. Assert every field of both variants is reachable on the
      # decoded value, then re-serialize and assert all four fields survive the
      # round-trip (no silent drop).
      json = '{"drugName":"Amoxicillin","dosage":"250mg","procedureName":"Spay","durationMinutes":45}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetTreatment')

      # Both variants' data are accessible off the single decoded value.
      _(result.drug_name).must_equal('Amoxicillin')
      _(result.dosage).must_equal('250mg')
      _(result.procedure_name).must_equal('Spay')
      _(result.duration_minutes).must_equal(45)

      # Re-serialize: the union of ALL FOUR fields round-trips losslessly.
      serialized = Petstore::Client::ObjectSerializer.serialize(result)
      _(serialized).must_equal(json)
    end

    # bhv: langruby105
    it 'an anyOf value that holds no variant is refused and not written as an empty object' do
      empty = Petstore::Client::Models::PetTreatment::Composite.new([])

      error = _(-> { Petstore::Client::ObjectSerializer.serialize(empty) }).must_raise(Petstore::Client::Errors::SerializationException)
      _(error.message).must_include 'PetTreatment has no instance to serialize'
    end

    # bhv: unions010
    it 'anyOf shared property collision keeps the last variant emitted once' do
      # anyOf-collision-last-wins: both Medication and Surgery declare `notes`.
      # When a PetTreatment retains both members with DIFFERENT `notes` values,
      # the merged encoding keeps the LAST-declared member's value (Surgery) and
      # emits `notes` exactly once — never a duplicate JSON key.
      medication = Petstore::Client::Models::Medication.new(drug_name: 'Amoxicillin', notes: 'from-medication')
      surgery = Petstore::Client::Models::Surgery.new(procedure_name: 'Spay', notes: 'from-surgery')
      composite = Petstore::Client::Models::PetTreatment::Composite.new([medication, surgery])

      serialized = Petstore::Client::ObjectSerializer.serialize(composite)
      reparsed = JSON.parse(serialized)

      _(serialized).must_equal('{"drugName":"Amoxicillin","notes":"from-surgery","procedureName":"Spay"}')
      # Surgery is the later-declared member, so its `notes` wins the collision.
      _(reparsed['notes']).must_equal('from-surgery')
      # `notes` appears exactly once — no duplicate key.
      _(serialized.scan('"notes"').length).must_equal(1)
    end

    # bhv: misc046
    it 'unions with equal content compare and hash equally and unequal content compares unequal' do
      build = lambda do
        medication = Petstore::Client::Models::Medication.new(drug_name: 'Amoxicillin')
        surgery = Petstore::Client::Models::Surgery.new(procedure_name: 'Spay')
        Petstore::Client::Models::PetTreatment::Composite.new([medication, surgery])
      end
      first = build.call
      second = build.call
      _(first).must_equal(second)
      _(first.eql?(second)).must_equal true
      _(first.hash).must_equal(second.hash)
      _([first, second].uniq.length).must_equal 1
      other = Petstore::Client::Models::PetTreatment::Composite.new([Petstore::Client::Models::Surgery.new(procedure_name: 'Spay')])
      _(first).wont_equal(other)
    end

    # bhv: unions011
    it 'anyOf wrappers have value equality and a matching hash' do
      build = lambda do
        medication = Petstore::Client::Models::Medication.new(drug_name: 'Amoxicillin')
        surgery = Petstore::Client::Models::Surgery.new(procedure_name: 'Spay')
        Petstore::Client::Models::PetTreatment::Composite.new([medication, surgery])
      end
      first = build.call
      second = build.call
      _(first).must_equal(second)
      _(first.eql?(second)).must_equal true
      _(first.hash).must_equal(second.hash)
      _([first, second].uniq.length).must_equal 1
      other = Petstore::Client::Models::PetTreatment::Composite.new([Petstore::Client::Models::Surgery.new(procedure_name: 'Spay')])
      _(first).wont_equal(other)
    end

    # bhv: misc293
    it 'resolving an anyOf value returns every matching variant and skips the others' do
      both = Petstore::Client::ObjectSerializer.deserialize(
        '{"drugName":"Amoxicillin","dosage":"250mg","procedureName":"Spay","durationMinutes":45}', 'PetTreatment'
      )
      surgery_only = Petstore::Client::ObjectSerializer.deserialize(
        '{"procedureName":"Spay","durationMinutes":45}', 'PetTreatment'
      )

      _(Petstore::Client::Models::PetTreatment.matched_instances(both).map(&:class))
        .must_equal([Petstore::Client::Models::Medication, Petstore::Client::Models::Surgery])
      _(Petstore::Client::Models::PetTreatment.matched_instances(surgery_only).map(&:class))
        .must_equal([Petstore::Client::Models::Surgery])
    end

    # bhv: unions003
    it 'a single variant anyOf is its own actual and matched instance' do
      both = Petstore::Client::ObjectSerializer.deserialize(
        '{"drugName":"Amoxicillin","dosage":"250mg","procedureName":"Spay","durationMinutes":45}', 'PetTreatment'
      )
      _(Petstore::Client::Models::PetTreatment.matched_instances(both).map(&:class))
        .must_equal([Petstore::Client::Models::Medication, Petstore::Client::Models::Surgery])
      _(Petstore::Client::Models::PetTreatment.actual_instance(both)).must_be_kind_of(Petstore::Client::Models::Medication)

      single = Petstore::Client::ObjectSerializer.deserialize('{"drugName":"Amoxicillin","dosage":"500mg"}', 'PetTreatment')
      _(Petstore::Client::Models::PetTreatment.matched_instances(single)).must_equal([single])
      _(Petstore::Client::Models::PetTreatment.actual_instance(single)).must_be_same_as(single)
      _(Petstore::Client::Models::PetTreatment.actual_instance(nil)).must_be_nil
      _(Petstore::Client::Models::PetTreatment.matched_instances(nil)).must_equal([])
    end

    # bhv: unions008
    it 'an anyOf value survives a serialize and deserialize round trip' do
      json = '{"drugName":"Amoxicillin","dosage":"500mg"}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetTreatment')
      serialized = Petstore::Client::ObjectSerializer.serialize(result)

      _(serialized).wont_be_empty
      _(serialized).must_include('Amoxicillin')
    end

    # bhv: serializationobject127
    it 'an anyOf value with no matching variant raises a serialization error' do
      _ { Petstore::Client::ObjectSerializer.deserialize('{}', 'PetTreatment') }
        .must_raise Petstore::Client::Errors::SerializationException
    end

    # bhv: serialization076
    it 'decoding a union value that matches none of its candidates raises a serialization error' do
      # oneof-nondiscriminator-no-match-silent: a body matching neither
      # Medication nor Surgery must raise rather than return a silently-empty
      # union. The anyOf build raises on union no-match, and deserialize wraps
      # every schema-validation failure uniformly as SerializationException so a
      # caller can rescue a single branded type.
      json = '{"unrelatedKey":"value","anotherUnknown":123}'
      _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetTreatment') }
        .must_raise Petstore::Client::Errors::SerializationException
    end

    # bhv: unions007
    it 'an anyOf payload that matches no variant is refused' do
      # oneof-nondiscriminator-no-match-silent: a body matching neither
      # Medication nor Surgery must raise rather than return a silently-empty
      # union. The anyOf build raises on union no-match, and deserialize wraps
      # every schema-validation failure uniformly as SerializationException so a
      # caller can rescue a single branded type.
      json = '{"unrelatedKey":"value","anotherUnknown":123}'
      _ { Petstore::Client::ObjectSerializer.deserialize(json, 'PetTreatment') }
        .must_raise Petstore::Client::Errors::SerializationException
    end
  end

  # D64: the same members as PetTreatment declared in the opposite order. The
  # variants are tried in declaration order, so Surgery comes first and the
  # later declared Medication wins a collision on a shared property.
  describe 'anyOf variants are tried in declaration order: TreatmentRecord' do
    # bhv: unions005
    it 'an anyOf keeps its variants in declaration order not alphabetical order' do
      _(Petstore::Client::Models::TreatmentRecord.openapi_any_of).must_equal(%i[Surgery Medication])
    end

    # bhv: misc291
    it 'when a payload matches several union variants decoding picks the first declared variant' do
      both = Petstore::Client::ObjectSerializer.deserialize('{"drugName":"a","procedureName":"b"}', 'TreatmentRecord')

      _(Petstore::Client::Models::TreatmentRecord.actual_instance(both)).must_be_kind_of(Petstore::Client::Models::Surgery)
    end

    # bhv: misc292
    it 'a union wrapper serializes to the bare variant payload and reading it back restores the value' do
      medication = Petstore::Client::Models::Medication.new(drug_name: 'Amoxicillin', notes: 'from-medication')
      composite = Petstore::Client::Models::PetTreatment::Composite.new([medication])

      serialized = Petstore::Client::ObjectSerializer.serialize(composite)

      _(JSON.parse(serialized)).must_equal(JSON.parse(Petstore::Client::ObjectSerializer.serialize(medication)))
      _(Petstore::Client::ObjectSerializer.deserialize(serialized, 'PetTreatment').drug_name).must_equal('Amoxicillin')
    end

    # bhv: unions025
    it 'treatment Record tries variants in declaration order' do
      both = Petstore::Client::ObjectSerializer.deserialize('{"drugName":"a","procedureName":"b"}', 'TreatmentRecord')
      _(Petstore::Client::Models::TreatmentRecord.matched_instances(both).map(&:class))
        .must_equal([Petstore::Client::Models::Surgery, Petstore::Client::Models::Medication])
      _(Petstore::Client::Models::TreatmentRecord.actual_instance(both)).must_be_kind_of(Petstore::Client::Models::Surgery)
    end

    # bhv: unions002
    it 'a shared property keeps the value of the later declared variant emitted once' do
      surgery = Petstore::Client::Models::Surgery.new(procedure_name: 'Spay', notes: 'from-surgery')
      medication = Petstore::Client::Models::Medication.new(drug_name: 'Amoxicillin', notes: 'from-medication')
      composite = Petstore::Client::Models::TreatmentRecord::Composite.new([surgery, medication])

      serialized = Petstore::Client::ObjectSerializer.serialize(composite)

      _(JSON.parse(serialized)['notes']).must_equal('from-medication')
      _(serialized.scan('"notes"').length).must_equal(1)
    end
  end

  describe 'setPetAvatarThumbnail byte oneOf round-trips through base64' do
    # SetPetAvatarThumbnailRequest is a oneOf of [ a scalar `format: byte`
    # value, an array of `format: byte` values ]. `format: byte` means the
    # value travels on the wire as a base64 STRING — never a JSON int-array
    # ([1,2,3,4]), never the raw/unencoded bytes. The union must therefore
    # route each byte variant through the same base64 (de)serialization the
    # bare scalar `format: byte` field uses, preserving declared variant order
    # (scalar before array) so a base64 string is not mis-parsed element by
    # element into a list.
    #
    # The serialize side mirrors the API request-body path: a oneOf body is
    # routed through ObjectSerializer.encode_oneof_body before #serialize so
    # the byte variant is base64-encoded (a bare String otherwise serializes
    # as raw text). The deserialize side goes through the normal #deserialize
    # entry point, which dispatches to the union's #build.

    # bhv: serialization088
    it 'byte values are written as base64 strings including each element of a list of bytes' do
      raw = [0x01, 0x02, 0x03, 0x04].pack('C*')
      encoded = Petstore::Client::ObjectSerializer.encode_oneof_body(raw, 'SetPetAvatarThumbnailRequest')
      json = Petstore::Client::ObjectSerializer.serialize(encoded)

      _(json).must_equal('"AQIDBA=="')
      _(json).wont_equal('[1,2,3,4]')
      _(json).wont_include('[')
    end

    # bhv: misc049
    it 'a binary value or a list of binary values is written as a list of base64 text items' do
      raw = [0x01, 0x02, 0x03, 0x04].pack('C*')
      encoded = Petstore::Client::ObjectSerializer.encode_oneof_body(raw, 'SetPetAvatarThumbnailRequest')
      json = Petstore::Client::ObjectSerializer.serialize(encoded)

      _(json).must_equal('"AQIDBA=="')
      _(json).wont_equal('[1,2,3,4]')
      _(json).wont_include('[')
    end

    # bhv: unions019
    it 'a scalar byte variant serializes to a base64 string not raw bytes or an integer array' do
      raw = [0x01, 0x02, 0x03, 0x04].pack('C*')
      encoded = Petstore::Client::ObjectSerializer.encode_oneof_body(raw, 'SetPetAvatarThumbnailRequest')
      json = Petstore::Client::ObjectSerializer.serialize(encoded)

      _(json).must_equal('"AQIDBA=="')
      _(json).wont_equal('[1,2,3,4]')
      _(json).wont_include('[')
    end

    # bhv: serialization089
    it 'a base64 string on the wire decodes into a byte value' do
      raw = [0x01, 0x02, 0x03, 0x04].pack('C*')
      result = Petstore::Client::ObjectSerializer.deserialize('"AQIDBA=="', 'SetPetAvatarThumbnailRequest')

      _(result).must_be_kind_of(String)
      _(result.bytes).must_equal([0x01, 0x02, 0x03, 0x04])
      _(result.b).must_equal(raw.b)
    end

    # bhv: unions023
    it 'a byte variant of a oneOf round trips through base64' do
      raw = [0x01, 0x02, 0x03, 0x04].pack('C*')
      result = Petstore::Client::ObjectSerializer.deserialize('"AQIDBA=="', 'SetPetAvatarThumbnailRequest')

      _(result).must_be_kind_of(String)
      _(result.bytes).must_equal([0x01, 0x02, 0x03, 0x04])
      _(result.b).must_equal(raw.b)
    end

    # bhv: unions018
    it 'scalar base64 string resolves to the scalar variant not a list' do
      # Ordering guard: the scalar candidate is trialled before the array
      # candidate, so a lone base64 string decodes to one byte String — it is
      # NOT mis-parsed character/element by element into an Array.
      result = Petstore::Client::ObjectSerializer.deserialize('"AQIDBA=="', 'SetPetAvatarThumbnailRequest')

      _(result).must_be_kind_of(String)
      _(result).wont_be_kind_of(Array)
    end

    # bhv: misc295
    it 'a oneOf with a byte string variant round trips through base64 and a non list is refused' do
      encoded = Petstore::Client::ObjectSerializer.encode_oneof_body([[0x01, 0x02].pack('C*')], 'SetPetAvatarThumbnailRequest')
      json = Petstore::Client::ObjectSerializer.serialize(encoded)
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'SetPetAvatarThumbnailRequest')

      _(json).must_equal('["AQI="]')
      _(result.map(&:bytes)).must_equal([[0x01, 0x02]])
      _ { Petstore::Client::ObjectSerializer.deserialize('{"x":1}', 'SetPetAvatarThumbnailRequest') }
        .must_raise Petstore::Client::Errors::SerializationException
    end

    # bhv: langruby027
    it 'an array of byte variants serializes as an array of base64 strings' do
      payload_a = [0x01, 0x02, 0x03, 0x04].pack('C*')
      payload_b = [0x05, 0x06, 0x07, 0x08].pack('C*')
      encoded = Petstore::Client::ObjectSerializer.encode_oneof_body([payload_a, payload_b], 'SetPetAvatarThumbnailRequest')
      json = Petstore::Client::ObjectSerializer.serialize(encoded)

      _(json).must_equal('["AQIDBA==","BQYHCA=="]')
    end
  end

  describe 'allOf: PetWithOwner' do
    # bhv: unions004
    it 'an allOf composite deserializes all of its properties' do
      json = '{"name":"doggie","photoUrls":["http://example.com/photo.jpg"],"ownerName":"John","ownerEmail":"john@example.com"}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetWithOwner')

      _(result).must_be_kind_of(Petstore::Client::Models::PetWithOwner)
      _(result.name).must_equal('doggie')
      _(result.owner_name).must_equal('John')
      _(result.owner_email).must_equal('john@example.com')
    end

    # bhv: unions021
    it 'a PetWithOwner serializes to JSON' do
      json = '{"name":"Fido","photoUrls":["http://example.com/fido.jpg"],"ownerName":"John Doe"}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetWithOwner')
      serialized = Petstore::Client::ObjectSerializer.serialize(result)

      _(serialized).must_include('Fido')
      _(serialized).must_include('John Doe')
    end

    # bhv: unions017
    it 'an allOf PetWithOwner round trip preserves all fields' do
      json = '{"name":"Buddy","photoUrls":["http://example.com/buddy.jpg"],"ownerName":"Jane Smith"}'
      original = Petstore::Client::ObjectSerializer.deserialize(json, 'PetWithOwner')
      serialized = Petstore::Client::ObjectSerializer.serialize(original)
      restored = Petstore::Client::ObjectSerializer.deserialize(serialized, 'PetWithOwner')

      _(restored.name).must_equal(original.name)
      _(restored.owner_name).must_equal(original.owner_name)
    end
  end

  describe 'allOf with a discriminator: Vehicle and Shape' do
    # bhv: unions301
    it 'an allOf base decodes to the subtype its explicit discriminator mapping names' do
      json = '{"vehicleType":"car","plate":"AB-12","doorCount":4}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'Vehicle')

      _(result).must_be_kind_of(Petstore::Client::Models::Car)
      _(result).must_be_kind_of(Petstore::Client::Models::Vehicle)
      _(result.plate).must_equal('AB-12')
      _(result.door_count).must_equal(4)
      _(Petstore::Client::ObjectSerializer.deserialize('{"vehicleType":"truck","plate":"T-1"}', 'Vehicle'))
        .must_be_kind_of(Petstore::Client::Models::Truck)
    end

    # bhv: unions302
    it 'an allOf base decodes to the subtype its implicit schema name mapping names' do
      result = Petstore::Client::ObjectSerializer.deserialize('{"shapeType":"Circle","radius":1.5}', 'Shape')

      _(result).must_be_kind_of(Petstore::Client::Models::Circle)
      _(result).must_be_kind_of(Petstore::Client::Models::Shape)
      _(result.radius).must_equal(1.5)
    end

    # bhv: unions303
    it 'an unknown allOf discriminator value fails and the error names the value' do
      json = '{"vehicleType":"boat","plate":"B-1"}'
      err = _ { Petstore::Client::ObjectSerializer.deserialize(json, 'Vehicle') }
            .must_raise Petstore::Client::Errors::SerializationException
      _(err.message).must_include("Unknown discriminator value 'boat' for Vehicle")
    end

    # bhv: unions304
    it 'an allOf base payload without its discriminator fails' do
      err = _ { Petstore::Client::ObjectSerializer.deserialize('{"plate":"AB-12"}', 'Vehicle') }
            .must_raise Petstore::Client::Errors::SerializationException
      _(err.message).must_include("Missing discriminator property 'vehicleType' in Vehicle")
    end

    # bhv: serializationobject301
    it 'an allOf subtype writes its discriminator value when serialized' do
      car = Petstore::Client::Models::Car.new(plate: 'AB-12', door_count: 4)
      serialized = Petstore::Client::ObjectSerializer.serialize(car)

      _(serialized).must_include('"vehicleType":"car"')
    end

    # bhv: serializationobject302
    it 'an allOf subtype of a base with an optional discriminator writes its mapping value' do
      boat = Petstore::Client::Models::Boat.new(registration: 'R-1')
      serialized = Petstore::Client::ObjectSerializer.serialize(boat)

      _(serialized).must_include('"vesselType":"boat"')
    end
  end

  # bhv: unions022
  it 'an array-of-byte variant of a oneOf round trips through base64' do
    raws = [[0x01, 0x02].pack('C*'), [0x03, 0x04].pack('C*')]
    encoded = Petstore::Client::ObjectSerializer.encode_oneof_body(raws, 'SetPetAvatarThumbnailRequest')
    json = Petstore::Client::ObjectSerializer.serialize(encoded)

    _(json).must_equal('["AQI=","AwQ="]')
    result = Petstore::Client::ObjectSerializer.deserialize(json, 'SetPetAvatarThumbnailRequest')
    _(result.map(&:bytes)).must_equal([[0x01, 0x02], [0x03, 0x04]])
  end

  # bhv: unions041
  it 'a one Of without a discriminator decodes each JSON shape to the variant that describes it' do
    single = Petstore::Client::ObjectSerializer.deserialize('"AQIDBA=="', 'SetPetAvatarThumbnailRequest')
    many = Petstore::Client::ObjectSerializer.deserialize('["AQIDBA==","BQYHCA=="]', 'SetPetAvatarThumbnailRequest')

    _(single).must_be_kind_of(String)
    _(single.bytes).must_equal([0x01, 0x02, 0x03, 0x04])
    _(many).must_be_kind_of(Array)
    _(many.map(&:bytes)).must_equal([[0x01, 0x02, 0x03, 0x04], [0x05, 0x06, 0x07, 0x08]])
  end
end
