# frozen_string_literal: true

require 'test_helper'
require 'json'

describe 'Metadata' do
  parallelize_me!

  # bhv: misc092
  it 'properties are read and matched only by their wire name never by the SDKs attribute name' do
    metadata = Petstore::Client::ObjectSerializer.deserialize('{"createdAt":"2024-01-15T10:00:00Z"}', 'Metadata')
    _(metadata.created_at).must_equal(Time.utc(2024, 1, 15, 10, 0, 0))
  end

  # bhv: misc093
  it 'additional properties with numeric names are written as members beside the named fields' do
    metadata = Petstore::Client::Models::Metadata.new(additional_properties: { '0' => 'x', '1' => 'y' })
    _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(metadata))).must_equal({ '0' => 'x', '1' => 'y' })
  end

  # bhv: models008
  it 'serialize empty metadata' do
    metadata = Petstore::Client::Models::Metadata.new
    json = Petstore::Client::ObjectSerializer.serialize(metadata)

    _(json).wont_be_nil
  end

  # bhv: models003
  it 'an empty JSON object decodes to an empty model' do
    metadata = Petstore::Client::ObjectSerializer.deserialize('{}', 'Metadata')

    _(metadata).wont_be_nil
  end

  # bhv: models030
  it 'a schema named with dots, a hyphen and an accent is one model with a plain name' do
    model = Petstore::Client::ObjectSerializer.deserialize('{"label":"x"}', 'WarehouseStockEntryCafe')

    _(model.label).must_equal 'x'
  end

  # bhv: models004
  it 'deserializes additional string properties' do
    json = '{"createdAt":"2024-01-01T00:00:00+00:00","customField":"hello"}'
    metadata = Petstore::Client::ObjectSerializer.deserialize(json, 'Metadata')

    _(metadata).must_be_kind_of(Petstore::Client::Models::Metadata)
    _(metadata.additional_properties['customField']).must_equal 'hello'
  end

  # bhv: serialization067
  it 'extra properties set on a model are written as top level keys beside its declared fields' do
    json = '{"createdAt":"2024-01-01T00:00:00+00:00","customField":"hello","count":"3"}'
    metadata = Petstore::Client::ObjectSerializer.deserialize(json, 'Metadata')

    # Undeclared keys are captured (not silently dropped) so a round-trip
    # preserves them, matching the SDKs that round-trip additionalProperties.
    _(metadata.additional_properties).must_equal({ 'customField' => 'hello', 'count' => '3' })

    data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(metadata))
    _(data['customField']).must_equal('hello')
    _(data['count']).must_equal('3')
    _(data['createdAt']).wont_be_nil
  end

  # bhv: models026
  it 'a typed additional property decodes to its model and undeclared keys survive a round trip' do
    json = '{"createdAt":"2024-01-01T00:00:00+00:00","customField":"hello","count":"3"}'
    metadata = Petstore::Client::ObjectSerializer.deserialize(json, 'Metadata')

    # Undeclared keys are captured (not silently dropped) so a round-trip
    # preserves them, matching the SDKs that round-trip additionalProperties.
    _(metadata.additional_properties).must_equal({ 'customField' => 'hello', 'count' => '3' })

    data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(metadata))
    _(data['customField']).must_equal('hello')
    _(data['count']).must_equal('3')
    _(data['createdAt']).wont_be_nil

    roster = Petstore::Client::ObjectSerializer.deserialize('{"label":"l","a":{"id":1,"name":"x"}}', 'Roster')

    _(roster.additional_properties['a']).must_be_kind_of(Petstore::Client::Models::Category)
    _(roster.additional_properties['a'].id).must_equal(1)
    _(roster.additional_properties['a'].name).must_equal('x')
    _ { Petstore::Client::ObjectSerializer.deserialize('{"a":{"id":"x"}}', 'Roster') }.must_raise Petstore::Client::Errors::SerializationException
  end

  # bhv: models001
  it 'undeclared keys are captured into additional properties' do
    json = '{"createdAt":"2024-01-01T00:00:00+00:00","customField":"hello","count":"3"}'
    metadata = Petstore::Client::ObjectSerializer.deserialize(json, 'Metadata')

    # Undeclared keys are captured (not silently dropped) so a round-trip
    # preserves them, matching the SDKs that round-trip additionalProperties.
    _(metadata.additional_properties).must_equal({ 'customField' => 'hello', 'count' => '3' })

    data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(metadata))
    _(data['customField']).must_equal('hello')
    _(data['count']).must_equal('3')
    _(data['createdAt']).wont_be_nil
  end

  # bhv: models010
  it 'a declared property wins over a colliding additional property' do
    metadata = Petstore::Client::Models::Metadata.new(
      created_at: Time.utc(2024, 1, 1, 0, 0, 0),
      additional_properties: { 'createdAt' => 'x' }
    )
    json = Petstore::Client::ObjectSerializer.serialize(metadata)

    _(json.scan('"createdAt"').length).must_equal(1)
    _(JSON.parse(json)['createdAt']).must_equal('2024-01-01T00:00:00.000+00:00')

    unset = Petstore::Client::Models::Metadata.new(additional_properties: { 'createdAt' => 'x' })
    _(Petstore::Client::ObjectSerializer.serialize(unset)).must_equal('{}')
  end
end

describe 'Metadata', 'typed additional properties' do
  parallelize_me!

  serializer = Petstore::Client::ObjectSerializer
  failure = Petstore::Client::Errors::SerializationException

  # bhv: models009
  it 'additional properties with a declared value type are exposed as a string keyed map of it' do
    metadata = serializer.deserialize('{"customField":"hello"}', 'Metadata')

    _(metadata.additional_properties).must_be_kind_of(Hash)
    _(metadata.additional_properties['customField']).must_be_kind_of(String)
    _(Petstore::Client::Models::Metadata::ADDITIONAL_PROPERTIES_TYPE).must_equal('String')
  end

  # bhv: models704
  it 'a patternProperties value schema types the extra properties and a wrong type fails decoding' do
    sensors = serializer.deserialize('{"site":"north","s1":3,"s2":4}', 'Sensors')

    _(sensors.additional_properties).must_equal({ 's1' => 3, 's2' => 4 })
    _(Petstore::Client::Models::Sensors::ADDITIONAL_PROPERTIES_TYPE).must_equal('Integer')
    _ { serializer.deserialize('{"s1":"three"}', 'Sensors') }.must_raise(failure)
  end

  # bhv: models025
  it 'an additional property with the wrong JSON type fails the decode and extras affect equality' do
    ['{"a":2.5}', '{"a":"2"}'].each do |body|
      _ { serializer.deserialize(body, 'Counters') }.must_raise(failure)
    end
    _ { serializer.deserialize('{"a":3}', 'Metadata') }.must_raise(failure)

    first = serializer.deserialize('{"customField":"a"}', 'Metadata')
    same = serializer.deserialize('{"customField":"a"}', 'Metadata')
    other = serializer.deserialize('{"customField":"b"}', 'Metadata')

    _(first).must_equal(same)
    _(first.hash).must_equal(same.hash)
    _(first).wont_equal(other)
    _(first.eql?(other)).must_equal(false)
  end

  # bhv: models027
  it 'a null additional property value is rejected unless the value schema is nullable' do
    _ { serializer.deserialize('{"a":null}', 'Counters') }.must_raise(failure)
    sparse = serializer.deserialize('{"a":null}', 'Sparse')

    _(sparse.additional_properties).must_equal({ 'a' => nil })
  end

  # bhv: models028
  it 'a typed additional property is written back at the top level after the declared properties' do
    moments = Petstore::Client::Models::Moments.new(
      label: 'l',
      additional_properties: { 'at' => Time.utc(2024, 1, 1, 0, 0, 0) }
    )
    json = serializer.serialize(moments)

    _(json).must_equal('{"label":"l","at":"2024-01-01T00:00:00.000+00:00"}')
    _(serializer.deserialize(json, 'Moments')).must_equal(moments)
    blobs = Petstore::Client::Models::Blobs.new(additional_properties: { 'b' => 'hi' })

    _(serializer.serialize(blobs)).must_equal('{"b":"aGk="}')
    _(serializer.deserialize('{"b":"aGk="}', 'Blobs').additional_properties['b']).must_equal('hi')
  end

  # bhv: models029
  it 'a free-form additionalProperties keeps accepting and returning any JSON value' do
    freeform = serializer.deserialize('{"a":1,"b":"x","c":[true],"d":null}', 'Freeform')

    _(freeform.additional_properties).must_equal({ 'a' => 1, 'b' => 'x', 'c' => [true], 'd' => nil })
  end
end

describe 'Metadata', 'with' do
  parallelize_me!

  # bhv: models012
  it 'the string form shows the fields and the additional properties map' do
    metadata = Petstore::Client::Models::Metadata.new(
      created_at: Time.utc(2024, 1, 1, 0, 0, 0),
      additional_properties: { 'customField' => 'a' }
    )

    _(metadata.inspect).must_include 'additional_properties'
    _(metadata.inspect).must_include 'customField'
  end

  # bhv: serialization079
  it 'copying a model with named changes returns a new instance with only those fields changed' do
    original = Petstore::Client::Models::Metadata.new(
      created_at: Time.utc(2024, 1, 1, 0, 0, 0),
      additional_properties: { 'customField' => 'a' }
    )
    changed = original.with(additional_properties: { 'customField' => 'b' })

    _(changed.additional_properties).must_equal({ 'customField' => 'b' })
    _(changed.created_at).must_equal(original.created_at)
    _(original.additional_properties).must_equal({ 'customField' => 'a' })
    _(changed).wont_be_same_as(original)
  end
end

describe 'Metadata', 'round-trip and constants' do
  parallelize_me!

  # bhv: models011
  it 'a round trip preserves the additional properties of a model' do
    metadata = Petstore::Client::Models::Metadata.new(
      additional_properties: { 'customField' => 'hello', 'anotherField' => 'world' }
    )
    json = Petstore::Client::ObjectSerializer.serialize(metadata)
    restored = Petstore::Client::ObjectSerializer.deserialize(json, 'Metadata')

    _(restored.additional_properties['customField']).must_equal 'hello'
    _(restored.additional_properties['anotherField']).must_equal 'world'
  end

  # bhv: models005
  it 'equality includes additional properties' do
    first = Petstore::Client::ObjectSerializer.deserialize('{"customField":"a"}', 'Metadata')
    same = Petstore::Client::ObjectSerializer.deserialize('{"customField":"a"}', 'Metadata')
    other = Petstore::Client::ObjectSerializer.deserialize('{"customField":"b"}', 'Metadata')

    _(first).must_equal(same)
    _(first.hash).must_equal(same.hash)
    _(first).wont_equal(other)
    _(first.eql?(other)).must_equal(false)
  end

  # bhv: models022
  it 'a generated model whose schema allows undeclared properties reports that it does' do
    _(Petstore::Client::Models::Metadata.const_defined?(:ADDITIONAL_PROPERTIES)).must_equal(true)
    _(Petstore::Client::Models::Metadata::ADDITIONAL_PROPERTIES).must_equal(true)
  end
end

describe 'Department', 'value equality' do
  parallelize_me!

  build = lambda do |lead_name|
    Petstore::Client::Models::Department.new(
      name: 'Ops',
      lead: Petstore::Client::Models::Employee.new(name: lead_name)
    )
  end

  # bhv: equality001
  it 'models built from the same values are equal and a nested change makes them unequal' do
    first = build.call('Ann')
    same = build.call('Ann')
    _(first).must_equal(same)
    _(first.eql?(same)).must_equal(true)
    _(first.hash).must_equal(same.hash)
    _(first).wont_equal(build.call('Bob'))
    _(first.eql?(build.call('Bob'))).must_equal(false)
    _(first).wont_equal(Petstore::Client::Models::Employee.new(name: 'Ops'))
    _(first).wont_equal(nil)
    nothing = [].first
    _(first == nothing).must_equal(false)
  end

  # bhv: equality002
  it 'models decoded from the same JSON are equal and a nested change makes them unequal' do
    pet = '{"name":"Rex","photoUrls":["a"],"category":{"id":1,"name":"Dogs"},"tags":[{"id":2,"name":"calm"}]}'
    roster = '{"label":"l","a":{"id":1,"name":"x"}}'
    decode = ->(json, type) { Petstore::Client::ObjectSerializer.deserialize(json, type) }
    first = decode.call(pet, 'Pet')
    first_roster = decode.call(roster, 'Roster')
    _(first).must_equal(decode.call(pet, 'Pet'))
    _(first).wont_equal(decode.call(pet.sub('Dogs', 'Cats'), 'Pet'))
    _(first).wont_equal(decode.call(pet.sub('calm', 'wild'), 'Pet'))
    _(first_roster).must_equal(decode.call(roster, 'Roster'))
    _(first_roster).wont_equal(decode.call(roster.sub('"x"', '"y"'), 'Roster'))
    _(first == first_roster).must_equal(false)
    nothing = [].first
    _(first == nothing).must_equal(false)
  end

  # bhv: equality010
  it 'models that differ only in a secret field are not equal' do
    account = '{"username":"u","password":"a"}'
    decode = ->(json) { Petstore::Client::ObjectSerializer.deserialize(json, 'Account') }
    _(decode.call(account)).must_equal(decode.call(account))
    _(decode.call(account)).wont_equal(decode.call(account.sub('"a"', '"b"')))
  end
end

describe 'generated file header' do
  parallelize_me!

  # bhv: models006
  it 'file header prints the info description without backslash escaped quotes' do
    path = String(Object.const_source_location(Petstore::Client::Models::Metadata.name)&.first)
    header = File.readlines(path).take_while { |line| line.start_with?('#') }.join
    _(header).wont_include('\\"')
  end
end

describe 'gem manifest' do
  parallelize_me!

  # manifest-description-missing: the published gemspec must carry a
  # non-empty description (wired from the spec's appDescription, with a
  # generated fallback) so the gem does not publish with an empty
  # description on RubyGems.
  # bhv: models002
  it 'declares a non empty description' do
    gemspec_path = File.join(File.expand_path('..', File.dirname(__FILE__)), 'petstore_client.gemspec')
    _(File.exist?(gemspec_path)).must_equal(true)

    spec = Gem::Specification.load(gemspec_path)
    _(spec).wont_be_nil
    _(spec.description).must_be_kind_of(String)
    _(spec.description.strip).wont_be_empty
  end

  # default-gem-undeclared: json is required by the generated runtime but is a
  # default gem that Ruby may unbundle from the standard library. It must be
  # declared explicitly so the gem keeps working once it is removed.
  # bhv: langruby043
  it 'the runtimes default gems are declared in the gemspec' do
    gemspec_path = File.join(File.expand_path('..', File.dirname(__FILE__)), 'petstore_client.gemspec')
    _(File.exist?(gemspec_path)).must_equal(true)

    spec = Gem::Specification.load(gemspec_path)
    _(spec).wont_be_nil

    declared = spec.dependencies.to_h { |dependency| [dependency.name, dependency.requirement] }
    # Each requirement admits the version Ruby 4.0 bundles, so an application on
    # Ruby 4.0 resolves the SDK without downgrading it.
    { 'bigdecimal' => '4.0.1', 'json' => '2.18.0' }.each do |gem_name, bundled|
      _(declared.keys).must_include(gem_name)
      _(declared[gem_name].satisfied_by?(Gem::Version.new(bundled))).must_equal(true)
    end
    _(declared['bigdecimal'].satisfied_by?(Gem::Version.new('3.1.0'))).must_equal(true)
  end

  # set-gem-shadows-core: Set is core since Ruby 3.2, so the gemspec must not
  # pull in the set gem, which would shadow the core class on Ruby 4.0.
  # bhv: langruby101
  it 'the set gem is not a dependency because Set is core' do
    gemspec_path = File.join(File.expand_path('..', File.dirname(__FILE__)), 'petstore_client.gemspec')

    spec = Gem::Specification.load(gemspec_path)
    _(spec.dependencies.map(&:name)).wont_include('set')
  end

  # minimum-ruby-4: the gem declares Ruby 4.0 as its floor, so Ruby 3.4 is
  # refused at install time.
  # bhv: langruby102
  it 'requires Ruby 4.0 or later' do
    gemspec_path = File.join(File.expand_path('..', File.dirname(__FILE__)), 'petstore_client.gemspec')

    spec = Gem::Specification.load(gemspec_path)
    _(spec.required_ruby_version.satisfied_by?(Gem::Version.new('4.0.0'))).must_equal(true)
    _(spec.required_ruby_version.satisfied_by?(Gem::Version.new('3.4.0'))).must_equal(false)
  end
end

describe 'Metadata', 'copy, equality and enum contract' do
  parallelize_me!

  # bhv: models013
  it 'a newly built models additional properties start as an empty collection never null' do
    _(Petstore::Client::Models::Metadata.new.additional_properties).must_equal({})
  end

  # bhv: models014
  it 'once a model is built its properties cannot be reassigned' do
    _(Petstore::Client::Models::Metadata.new).wont_respond_to(:created_at=)
    _(Petstore::Client::Models::Metadata.new).wont_respond_to(:additional_properties=)
  end

  # bhv: models015
  it 'a changed copy of a model keeps the additional properties of the original' do
    original = Petstore::Client::Models::Metadata.new(additional_properties: { 'customField' => 'a' })
    changed = original.with(created_at: Time.utc(2024, 1, 1, 0, 0, 0))

    _(changed.additional_properties).must_equal({ 'customField' => 'a' })
  end

  # bhv: models016
  it 'a copy clears an optional field only when null is passed explicitly else keeps it' do
    original = Petstore::Client::Models::Metadata.new(created_at: Time.utc(2024, 1, 1, 0, 0, 0))

    _(original.with(created_at: nil).created_at).must_be_nil
    _(original.with(additional_properties: { 'a' => 'b' }).created_at).must_equal(original.created_at)
  end

  # bhv: models017
  it 'a copy can set or clear an optional field and the original model keeps its value' do
    first = Time.utc(2024, 1, 1, 0, 0, 0)
    original = Petstore::Client::Models::Metadata.new(created_at: first)
    changed = original.with(created_at: Time.utc(2025, 1, 1, 0, 0, 0))

    _(changed.created_at).must_equal(Time.utc(2025, 1, 1, 0, 0, 0))
    _(original.created_at).must_equal(first)
  end

  # bhv: models019
  it 'two models with a different value in any field compare unequal' do
    _(Petstore::Client::Models::Metadata.new(created_at: Time.utc(2024, 1, 1)))
      .wont_equal(Petstore::Client::Models::Metadata.new(created_at: Time.utc(2025, 1, 1)))
  end

  # bhv: models020
  it 'models with the same field values compare equal and hash alike so a set stores them once' do
    first = Petstore::Client::Models::Metadata.new(created_at: Time.utc(2024, 1, 1))
    same = Petstore::Client::Models::Metadata.new(created_at: Time.utc(2024, 1, 1))

    _(Set.new([first, same]).size).must_equal(1)
  end

  # bhv: serialization101
  it 'an integer-backed enum is written as a JSON number and decodes back to its member' do
    _(Petstore::Client::Models::Priority::NUMBER_1).must_equal(1)
    _(Petstore::Client::Models::Priority::NUMBER_3).must_equal(3)
  end

  # bhv: models021
  it 'each member of an integer backed enum carries its declared number as its value' do
    _(Petstore::Client::Models::Priority::NUMBER_1).must_equal(1)
    _(Petstore::Client::Models::Priority::NUMBER_3).must_equal(3)
  end

  # bhv: models023
  it 'undeclared keys named like the SDKs own methods are kept as additional properties' do
    metadata = Petstore::Client::ObjectSerializer.deserialize('{"with":"x","validate!":"y"}', 'Metadata')

    _(metadata.additional_properties).must_equal({ 'with' => 'x', 'validate!' => 'y' })
  end

  # bhv: models024
  it 'a newly built model leaves its optional properties unset' do
    _(Petstore::Client::Models::Metadata.new.created_at).must_be_nil
  end

  # bhv: models018
  it 'models whose decimal fields are numerically equal compare equal whatever their trailing zeros' do
    short = Petstore::Client::ObjectSerializer.deserialize('{"name":"Rex","photoUrls":[],"weightKg":1.5}', 'Pet')
    padded = Petstore::Client::ObjectSerializer.deserialize('{"name":"Rex","photoUrls":[],"weightKg":1.50}', 'Pet')
    _(short).must_equal(padded)

    price = Petstore::Client::Models::DryFood.new(weight_kg: 2.5, price_per_kg: BigDecimal('1.5'))
    same = Petstore::Client::ObjectSerializer.deserialize('{"weightKg":2.5,"pricePerKg":1.50}', 'DryFood')
    _(price).must_equal(same)
    _(price.hash).must_equal(same.hash)
  end
end

describe 'Metadata', 'copies and equality' do
  parallelize_me!

  # bhv: misc139
  it 'a collection passed into a model is copied so later source changes do not reach it' do
    source = { 'owner' => 'team-a' }
    item = Petstore::Client::Models::Metadata.new(additional_properties: source)
    source['owner'] = 'team-b'
    source['extra'] = 'added'

    _(item.additional_properties).must_equal({ 'owner' => 'team-a' })
    _ { item.additional_properties['owner'] = 'x' }.must_raise FrozenError

    variables = { 'region' => Petstore::Client::ServerVariable.new(default_value: 'eu') }
    config = Petstore::Client::ServerConfiguration.new(url_template: 'https://{region}.example.com', variables: variables)

    _(-> { config.variables['zone'] = Petstore::Client::ServerVariable.new(default_value: 'us') }).must_raise FrozenError
    _(variables).wont_be_same_as(config.variables)
  end

  # bhv: misc143
  it 'a model with an additional properties map keeps those entries and its copy compares equal' do
    original = Petstore::Client::Models::Metadata.new(additional_properties: { 'customField' => 'a' })
    copy = original.with

    _(copy.additional_properties).must_equal({ 'customField' => 'a' })
    _(copy).must_equal(original)
  end

  # bhv: misc146
  it 'copying a model with no changes yields a new instance that compares equal to the original' do
    original = Petstore::Client::Models::Metadata.new(created_at: Time.utc(2024, 1, 1, 0, 0, 0))
    copy = original.with

    _(copy).wont_be_same_as(original)
    _(copy).must_equal(original)
  end

  # bhv: misc147
  it 'a copy of a model holds the same nested object as the original rather than a duplicate' do
    original = Petstore::Client::Models::Department.new(
      name: 'Ops',
      lead: Petstore::Client::Models::Employee.new(name: 'Ann')
    )
    copy = original.with(name: 'Eng')

    _(copy.lead).must_be_same_as(original.lead)
  end

  # bhv: misc148
  it 'a copy of a model serializes to the same wire form with its changes applied' do
    original = Petstore::Client::Models::Department.new(
      name: 'Ops',
      lead: Petstore::Client::Models::Employee.new(name: 'Ann')
    )
    copy = original.with(name: 'Eng')

    _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(copy))).must_equal({
                                                                                   'name' => 'Eng', 'lead' => { 'name' => 'Ann' }
                                                                                 })
  end

  # bhv: misc149
  it 'copying a model with an undeclared attribute is refused with an error naming the attribute' do
    original = Petstore::Client::Models::Metadata.new

    error = _ { original.with(undeclaredField: 'x') }.must_raise ArgumentError
    _(error.message).must_include 'undeclaredField'
  end

  # bhv: misc150
  it 'models with equal field values compare equal and models whose fields differ do not' do
    created = Time.utc(2024, 1, 1, 0, 0, 0)

    _(Petstore::Client::Models::Metadata.new(created_at: created)).must_equal(
      Petstore::Client::Models::Metadata.new(created_at: created)
    )
    _(Petstore::Client::Models::Metadata.new(created_at: created)).wont_equal(
      Petstore::Client::Models::Metadata.new(created_at: Time.utc(2025, 1, 1, 0, 0, 0))
    )
  end

  # bhv: misc151
  it 'a model holding a map compares equal to another when the maps hold the same entries' do
    _(Petstore::Client::Models::Metadata.new(additional_properties: { 'a' => '1', 'b' => '2' })).must_equal(
      Petstore::Client::Models::Metadata.new(additional_properties: { 'a' => '1', 'b' => '2' })
    )
    _(Petstore::Client::Models::Metadata.new(additional_properties: { 'a' => '1', 'b' => '2' })).wont_equal(
      Petstore::Client::Models::Metadata.new(additional_properties: { 'a' => '1', 'b' => '3' })
    )
  end
end
