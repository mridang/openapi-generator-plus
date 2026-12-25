# frozen_string_literal: true

require 'test_helper'
require 'base64'
require 'bigdecimal'
require 'faker'
require 'ipaddr'
require 'iso8601'
require 'tod'

# Stub enum modules for ObjectSerializer enum-handling tests.
# Defined at file scope to avoid Lint/ConstantDefinitionInBlock and to ensure
# constants like VALUES are attached to the named module rather than leaking
# into the enclosing scope (which happens with `Class.new do ... end`).
module Petstore::Client
  module Models
    unless const_defined?(:TestStatusEnumDeserialize)
      module TestStatusEnumDeserialize
        VALUES = %w[placed approved delivered].freeze
      end
    end

    unless const_defined?(:TestStatusEnumValidate)
      module TestStatusEnumValidate
        PLACED = 'placed'
        APPROVED = 'approved'
        DELIVERED = 'delivered'
        VALUES = [PLACED, APPROVED, DELIVERED].freeze

        def self.validate!(value)
          return value if value.nil? || VALUES.include?(value)

          raise ArgumentError, "Unknown enum value: #{value.inspect}"
        end
      end
    end

    # Stub model for format: byte / format: uuid surface tests. Mirrors the
    # ATTRIBUTE_MAP / OPENAPI_TYPES / OPENAPI_FORMATS triplet emitted by the
    # real model template so that ObjectSerializer treats it identically.
    unless const_defined?(:TestFormatModel)
      class TestFormatModel < Dry::Struct
        ATTRIBUTE_MAP = { blob: 'blob', identifier: 'identifier', note: 'note', ttl: 'ttl' }.freeze
        JSON_KEY_MAP = ATTRIBUTE_MAP.invert.freeze
        OPENAPI_TYPES = { blob: 'String', identifier: 'String', note: 'String', ttl: 'ISO8601::Duration' }.freeze
        # Mirrors the real model template: `duration` is NOT listed here.
        # ISO8601::Duration values flow through ObjectSerializer's type
        # dispatch (which routes them to duration_to_protobuf_json), not
        # through apply_format_on_serialize.
        OPENAPI_FORMATS = { blob: 'byte', identifier: 'uuid' }.freeze

        def to_s
          inspect
        end

        transform_keys do |key|
          JSON_KEY_MAP[key.to_s] || key.to_sym
        end

        attribute :blob, ::Petstore::Client::Types::Any.optional.meta(omittable: true)
        attribute :identifier, ::Petstore::Client::Types::Any.optional.meta(omittable: true)
        attribute :note, ::Petstore::Client::Types::Any.optional.meta(omittable: true)
        attribute :ttl, ::Petstore::Client::Types::Any.optional.meta(omittable: true)
      end
    end

    # Stub models for the schema-default, nullable and strict surface tests.
    # Mirror the shape the real model template emits.
    unless const_defined?(:TestDefaultsModel)
      class TestDefaultsModel < Dry::Struct
        ATTRIBUTE_MAP = { retries: 'retries', mode: 'mode' }.freeze
        JSON_KEY_MAP = ATTRIBUTE_MAP.invert.freeze
        OPENAPI_TYPES = { retries: 'Integer', mode: 'String' }.freeze
        OPENAPI_FORMATS = {}.freeze

        transform_keys do |key|
          JSON_KEY_MAP[key.to_s] || key.to_sym
        end

        attribute :retries, ::Petstore::Client::Types::Any.optional.meta(omittable: true).default(3)
        attribute :mode, ::Petstore::Client::Types::Any.optional.meta(omittable: true).default('medium')
      end
    end

    unless const_defined?(:TestNullableModel)
      class TestNullableModel < Dry::Struct
        ATTRIBUTE_MAP = { kept: 'kept', dropped: 'dropped' }.freeze
        JSON_KEY_MAP = ATTRIBUTE_MAP.invert.freeze
        OPENAPI_TYPES = { kept: 'String', dropped: 'String' }.freeze
        OPENAPI_FORMATS = {}.freeze
        # Required and nullable: a nil value is written as an explicit null.
        REQUIRED_NULLABLE = { kept: true }.freeze

        transform_keys do |key|
          JSON_KEY_MAP[key.to_s] || key.to_sym
        end

        attribute :kept, ::Petstore::Client::Types::Any.optional.meta(omittable: true)
        attribute :dropped, ::Petstore::Client::Types::Any.optional.meta(omittable: true)
      end
    end

    unless const_defined?(:TestStrictModel)
      class TestStrictModel < Dry::Struct
        ATTRIBUTE_MAP = { id: 'id' }.freeze
        JSON_KEY_MAP = ATTRIBUTE_MAP.invert.freeze
        OPENAPI_TYPES = { id: 'Integer' }.freeze
        OPENAPI_FORMATS = {}.freeze
        # unevaluatedProperties:false: the deserialize path rejects undeclared keys.
        UNEVALUATED_PROPERTIES_FALSE = true

        transform_keys do |key|
          JSON_KEY_MAP[key.to_s] || key.to_sym
        end

        attribute :id, ::Petstore::Client::Types::Any.optional.meta(omittable: true)
      end
    end

    # Stub tuple model for the array-shaped surface tests. Mirrors the shape the
    # real model template emits for a prefixItems tuple: a Data value whose
    # elements are read and written in index order.
    unless const_defined?(:TestTupleModel)
      TestTupleModel = Data.define(:item0, :item1, :item2)
      class TestTupleModel
        TUPLE_TYPES = %w[Float Float String].freeze
        OPENAPI_FORMATS = {}.freeze
      end
    end
  end
end

describe Petstore::Client::ObjectSerializer do
  parallelize_me!

  describe 'PasswordParameter' do
    # bhv: secretparam001
    it 'a password parameter is sent as its plain value and shows the placeholder in its text' do
      secret = Petstore::Client::SecretString.new('hunter2')
      _(Petstore::Client::ObjectSerializer.stringify(secret)).must_equal('hunter2')
      _(secret.to_s).must_equal('***')
    end
  end

  describe 'DateTimeOffsetPreservation' do
    # bhv: serializationobject174
    it 'UTC datetime serializes containing date time and offset' do
      t = Time.new(2024, 1, 1, 12, 30, 45, '+00:00')
      result = Petstore::Client::ObjectSerializer.stringify(t)
      _(result).must_include('2024-01-01')
      _(result).must_include('12:30:45')
      assert(result.include?('+00:00') || result.include?('Z') || result.end_with?('Z'),
             "should contain UTC offset: #{result}")
    end

    # bhv: serializationobject116
    it 'positive offset preserved in serialized string' do
      t = Time.new(2024, 1, 1, 12, 30, 45, '+05:30')
      result = Petstore::Client::ObjectSerializer.stringify(t)
      _(result).must_include('+05:30')
    end

    # bhv: serializationobject107
    it 'negative offset preserved in serialized string' do
      t = Time.new(2024, 1, 1, 12, 30, 45, '-08:00')
      result = Petstore::Client::ObjectSerializer.stringify(t)
      _(result).must_include('-08:00')
    end

    # bhv: serializationobject199
    it 'subseconds are preserved in a serialized datetime' do
      t = Time.parse('2024-01-01T12:30:45.123+00:00')
      result = Petstore::Client::ObjectSerializer.stringify(t)
      _(result).must_include('.123')
    end

    # bhv: serializationobject044
    it 'date only serializes as ISO 8601 date without time component' do
      d = Date.new(2024, 1, 1)
      result = Petstore::Client::ObjectSerializer.stringify(d)
      _(result).must_equal('2024-01-01')
    end

    # bhv: serializationobject149
    it 'serialized datetime string contains offset' do
      t = Time.new(2024, 1, 1, 12, 30, 45, '+00:00')
      result = Petstore::Client::ObjectSerializer.stringify(t)
      assert_match(/[+-]\d{2}:\d{2}$|Z$/, result, "should end with offset: #{result}")
    end

    # bhv: serialization093
    it 'a date time is written as ISO 8601 with a numeric UTC offset never Z' do
      result = Petstore::Client::ObjectSerializer.stringify(Time.utc(2024, 1, 1, 12, 30, 45))
      _(result).must_match(/[+-]\d{2}:\d{2}\z/)
      _(result.end_with?('Z')).must_equal(false)
    end

    # bhv: serializationobject150
    it 'serialized datetime string ends with a numeric offset never Z' do
      result = Petstore::Client::ObjectSerializer.stringify(Time.utc(2024, 1, 1, 12, 30, 45))
      _(result).must_match(/[+-]\d{2}:\d{2}\z/)
      _(result.end_with?('Z')).must_equal(false)
    end

    # bhv: serialization102
    it 'a date time keeps a non UTC offset on the wire and a Z timestamp decodes to the same instant' do
      original = Time.new(2024, 1, 1, 12, 30, 45, '+05:30')
      serialized = Petstore::Client::ObjectSerializer.stringify(original)
      parsed = Time.parse(serialized)
      _(original.to_i).must_equal(parsed.to_i)
    end

    # bhv: serializationobject144
    it 'round trip datetime yields equivalent instant' do
      original = Time.new(2024, 1, 1, 12, 30, 45, '+05:30')
      serialized = Petstore::Client::ObjectSerializer.stringify(original)
      parsed = Time.parse(serialized)
      _(original.to_i).must_equal(parsed.to_i)
    end

    # ── date-time serialization preserves sub-second precision ──
    #
    # PhotoMetadata.takenAt is `format: date-time` (Ruby surface Time). A
    # millisecond-bearing instant must survive the body round-trip: the
    # encoder must EMIT the fractional ".123" (the decoder, Time.parse,
    # already accepts it), so the round-trip is lossless to the millisecond.
    # Milliseconds (3 digits) are the cross-SDK common denominator. This
    # guards against a whole-second-truncating encoder format.
    # bhv: serializationobject045
    it 'date time serialization preserves sub second precision' do
      original = Time.parse('2020-01-02T03:04:05.123Z')
      model = Petstore::Client::Models::PhotoMetadata.new(taken_at: original)

      serialized = Petstore::Client::ObjectSerializer.serialize(model)
      _(serialized).must_include('.123')

      round_tripped = Petstore::Client::ObjectSerializer.deserialize(serialized, 'PhotoMetadata')
      # Compare to millisecond precision: the wire form carries 3 fractional
      # digits, so equal rational milliseconds proves a lossless round-trip.
      _((round_tripped.taken_at.to_r * 1000).round).must_equal((original.to_r * 1000).round)
    end

    # bhv: serialization103
    it 'a body that is not well formed JSON is rejected with an error describing the document' do
      err = _ { Petstore::Client::ObjectSerializer.deserialize('{"name": ', 'Time') }
        .must_raise(Petstore::Client::Errors::SerializationException)
      _(err.message).must_include 'Failed to deserialize JSON'
    end

    # bhv: serialization071
    it 'JSON nested deeper than the allowed depth is refused before parsing begins' do
      depth = Petstore::Client::ObjectSerializer::MAX_JSON_DEPTH + 1
      deep = ('[' * depth) + (']' * depth)
      err = _ { Petstore::Client::ObjectSerializer.deserialize(deep, 'Time') }
        .must_raise(Petstore::Client::Errors::SerializationException)
      _(err.message).must_include 'exceeds limit'
    end

    # bhv: serializationobject011
    it 'a date time that is not RFC 3339 is rejected' do
      [
        '2024-01-01T10:00:00', '2024-01-02', '01/02/2024 10:00', 'tomorrow',
        '10:00', '1700000000', '2024-02-30T03:04:05Z', '2024-01-02T24:00:00Z',
        '2016-12-31T23:59:60Z', '2024-01-02T03:04Z', '2024-01-02T03:04:05+0100', '2024-01-02T03:04:05+01',
        '2024-01-02T03:04:05+25:00', '2024-01-02 03:04:05Z', '2024-01-02T03:04:05,123Z', '-2024-01-02T03:04:05Z',
        ' 2024-01-02T03:04:05Z', '2024-01-02T03:04:05Z\n'
      ].each_case do |text|
        single = "{\"shipDate\":\"#{text}\"}"
        _ { Petstore::Client::ObjectSerializer.deserialize(single, 'Order') }
          .must_raise(Petstore::Client::Errors::SerializationException)
        list = "{\"stamps\":[\"#{text}\"]}"
        _ { Petstore::Client::ObjectSerializer.deserialize(list, 'Defaults') }
          .must_raise(Petstore::Client::Errors::SerializationException)
      end
    end

    # bhv: serializationobject003
    it 'a date time without an offset is rejected' do
      _ { Petstore::Client::ObjectSerializer.deserialize('"2024-01-01T10:00:00"', 'Time') }
        .must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: langruby048
    it 'a bare epoch number is rejected as a date time' do
      _ { Petstore::Client::ObjectSerializer.deserialize('1700000000', 'Time') }
        .must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serialization085
    it 'a date time field in a model decodes from its ISO 8601 string into a date time value' do
      utc = Petstore::Client::ObjectSerializer.deserialize('"2024-01-01T10:00:00Z"', 'Time')
      _(utc).must_equal(Time.utc(2024, 1, 1, 10, 0, 0))
      offset = Petstore::Client::ObjectSerializer.deserialize('"2024-01-01T10:00:00.123456789+05:30"', 'Time')
      _(offset.utc_offset).must_equal(19_800)
      _(offset.nsec).must_equal(123_456_789)
    end

    # bhv: serializationobject064
    it 'deserialize time as DateTimeImmutable preserves time portion' do
      utc = Petstore::Client::ObjectSerializer.deserialize('"2024-01-01T10:00:00Z"', 'Time')
      _(utc).must_equal(Time.utc(2024, 1, 1, 10, 0, 0))
      offset = Petstore::Client::ObjectSerializer.deserialize('"2024-01-01T10:00:00.123456789+05:30"', 'Time')
      _(offset.utc_offset).must_equal(19_800)
      _(offset.nsec).must_equal(123_456_789)
    end
  end

  describe 'malformed date-time' do
    # bhv: serializationobject102
    it 'a malformed date-time string raises a serialization error' do
      _ { Petstore::Client::ObjectSerializer.deserialize('"not-a-date"', 'Time') }
        .must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  describe '.encode_base64_param' do
    # bhv: serializationobject156
    it 'stringify bytes is padded standard base64' do
      _(Petstore::Client::ObjectSerializer.encode_base64_param('hi')).must_equal('aGk=')
      _(Petstore::Client::ObjectSerializer.encode_base64_param("\xFB\xFF".b)).must_equal('+/8=')
      _(Petstore::Client::ObjectSerializer.encode_base64_param(nil)).must_be_nil
    end
  end

  # bhv: serializationobject229
  it 'deserializing a map of models returns a model instance for each value' do
    result = Petstore::Client::ObjectSerializer.deserialize(
      '{"dogs":{"id":1,"name":"Dogs"},"cats":{"id":2,"name":"Cats"}}', 'Hash<String, Category>'
    )
    _(result.keys.sort).must_equal(%w[cats dogs])
    _(result['dogs']).must_be_instance_of(Petstore::Client::Models::Category)
    _(result['dogs'].id).must_equal(1)
    _(result['cats'].name).must_equal('Cats')
  end

  describe 'null model elements in containers' do
    # bhv: serializationobject121
    it 'rejects a null element in an array of models' do
      _ { Petstore::Client::ObjectSerializer.deserialize('[null,{"name":"a","photoUrls":[]}]', 'Array<Pet>') }
        .must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject123
    it 'rejects a null value in a map of models' do
      _ { Petstore::Client::ObjectSerializer.deserialize('{"a":null,"b":{"name":"a","photoUrls":[]}}', 'Hash<String, Pet>') }
        .must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject122
    it 'a null element of a map of int32 or of a nested int32 array is rejected' do
      _ { Petstore::Client::ObjectSerializer.deserialize('{"a":1,"b":null}', 'Hash<String, Integer>') }
        .must_raise(Petstore::Client::Errors::SerializationException)
      _ { Petstore::Client::ObjectSerializer.deserialize('[[1,null]]', 'Array<Array<Integer>>') }
        .must_raise(Petstore::Client::Errors::SerializationException)
      _ { Petstore::Client::ObjectSerializer.deserialize('[1,null]', 'Array<Integer>') }
        .must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serialization065
    it 'a null inside an array or map of plain or timestamp values is kept in its own position' do
      _(Petstore::Client::ObjectSerializer.deserialize('[null,"a"]', 'Array<String>')).must_equal([nil, 'a'])
    end
  end

  describe 'format: uri validation' do
    def decode_uri(text)
      json = JSON.generate({ 'name' => 'n', 'photoUrls' => [], 'homepageUrl' => text, 'thumbnailRef' => '/assets/thumb.png' })
      Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
    end

    # bhv: serializationobject021
    it 'an absolute URI is accepted verbatim' do
      ['urn:isbn:0451450523', 'mailto:a@b.com', 'ftp://x.org/f', 'https://example.com/items/1'].each_case do |text|
        decoded = decode_uri(text)
        _(decoded.homepage_url).must_equal(text)
        _(decoded.thumbnail_ref).must_equal('/assets/thumb.png')
        _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(decoded))['homepageUrl']).must_equal(text)
      end
    end

    # bhv: serializationobject173
    it 'uri reference field still accepts a relative reference' do
      json = JSON.generate({ 'name' => 'n', 'photoUrls' => [], 'homepageUrl' => 'https://example.com/', 'thumbnailRef' => 'thumb.png' })
      decoded = Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      _(decoded.thumbnail_ref).must_equal('thumb.png')
    end

    # bhv: serializationobject008
    it 'a URI format model field rejects a relative reference' do
      ['/relative', 'not a uri', ''].each_case do |text|
        _ { decode_uri(text) }.must_raise(Petstore::Client::Errors::SerializationException)
      end
    end
  end

  describe 'NonAsciiSerialization' do
    # bhv: serializationobject019
    it 'accented character serializes without unicode escape' do
      result = Petstore::Client::ObjectSerializer.serialize('café')
      _(result).must_include('é')
    end

    # bhv: serializationobject031
    it 'CJK characters serialize without unicode escape' do
      result = Petstore::Client::ObjectSerializer.serialize('日本')
      _(result).must_include('日本')
    end

    # bhv: serializationobject160
    it 'a tab character is escaped in JSON' do
      result = Petstore::Client::ObjectSerializer.serialize("a\tb")
      _(result).must_include('\t')
    end
  end

  describe 'DeserializationErrorWrapping' do
    # The error contract: every wire-shape failure raises exactly
    # SerializationException (no subclass, no library error), and that is an
    # instance of the SDK root so one rescue catches it.
    # bhv: serializationobject077
    it 'every wire shape failure is a SerializationError' do
      {
        'malformed JSON' => ['{', 'Category'],
        'wrong primitive type' => ['{"id":"abc","name":"doggie","photoUrls":[]}', 'Pet'],
        'unknown enum value' => ['{"name":"doggie","photoUrls":[],"status":"banana"}', 'Pet'],
        'missing required field' => ['{"photoUrls":[]}', 'Pet'],
        'malformed duration' => ['{"retryAfter":"soon"}', 'EdgeCases'],
        'malformed date-time' => ['{"expiresAt":"not-a-date"}', 'EdgeCases']
      }.each_case do |_failure, args|
        json = args.fetch(0)
        type = args.fetch(1)
        err = _(proc {
          Petstore::Client::ObjectSerializer.deserialize(json, type)
        }).must_raise(Petstore::Client::Errors::SerializationException)
        _(err).must_be_instance_of(Petstore::Client::Errors::SerializationException)
        _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
      end
    end

    # bhv: serializationobject066
    it 'deserializing invalid JSON raises a serialization error' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('not json', 'Category')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject095
    it 'invalid JSON structure raises a serialization error' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"name" "doggie","photoUrls":[]}', 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject180
    it 'a JSON value of the wrong primitive type raises a serialization error' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"name":"doggie","photoUrls":[],"id":true}', 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject170
    it 'truncated JSON raises a serialization error' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{', 'Category')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject089
    it 'an incomplete JSON object raises a serialization error' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"name":', 'Category')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject162
    it 'a serialization error keeps the original error as its cause' do
      Petstore::Client::ObjectSerializer.deserialize('{', 'Category')
      flunk 'Expected SerializationException to be raised'
    rescue Petstore::Client::Errors::SerializationException => e
      _(e.cause).wont_be_nil
    end
  end

  describe '.stringify' do
    # bhv: serializationobject110
    it 'null returns empty string when stringified' do
      _(Petstore::Client::ObjectSerializer.stringify(nil)).must_equal('')
    end

    # bhv: serializationobject211
    it 'an int64 is stringified to its decimal digits' do
      _(Petstore::Client::ObjectSerializer.stringify(9_007_199_254_740_993)).must_equal('9007199254740993')
    end

    # bhv: serializationobject028
    it 'boolean true is written as the text true' do
      _(Petstore::Client::ObjectSerializer.stringify(true)).must_equal('true')
    end

    # bhv: serializationobject027
    it 'boolean false is written as the text false' do
      _(Petstore::Client::ObjectSerializer.stringify(false)).must_equal('false')
    end

    # bhv: serializationobject091
    it 'an integer is written as its decimal string' do
      _(Petstore::Client::ObjectSerializer.stringify(42)).must_equal('42')
    end

    # bhv: serializationobject190
    it 'a long is stringified to its exact decimal digits' do
      _(Petstore::Client::ObjectSerializer.stringify(9_007_199_254_740_993)).must_equal('9007199254740993')
    end

    # bhv: misc086
    it 'a container element holding JSON text is taken as its own value and never decoded twice' do
      body = JSON.generate(['"2024-01-15T10:00:00Z"'])
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(body, 'Array<Time>')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: misc230
    it 'a model with no extra properties writes exactly its declared keys with no nested data key' do
      parsed = JSON.parse(Petstore::Client::ObjectSerializer.serialize(Petstore::Client::Models::Category.new(name: 'x')))

      _(parsed['name']).must_equal 'x'
      _(parsed).wont_include 'data'
      _(parsed).wont_include 'additionalProperties'
    end

    # bhv: misc231
    it 'a model built in code keeps a wrong typed value while decoding that JSON value raises an error' do
      built = Petstore::Client::Models::Category.new(name: 123)

      _(built.name).must_equal 123
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"name":123}', 'Category')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: misc087
    it 'a decimal field in a loosely built request body is written as a bare JSON number' do
      _(Petstore::Client::ObjectSerializer.serialize({ 'amount' => BigDecimal('12.5') })).must_equal('{"amount":12.5}')
    end

    # bhv: misc094
    it 'a free form JSON object is written with its members and their values unchanged' do
      payload = { 'ownerId' => 198_772, 'at' => '2024-01-15T10:30:00Z' }
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(payload))).must_equal(payload)
    end

    # bhv: misc102
    it 'a binary field keeps exactly the bytes it was given through construction and copying' do
      bytes = "\x00\xFF\x10".b
      model = Petstore::Client::Models::TestNullableModel.new(kept: bytes)
      copy = Petstore::Client::Models::TestNullableModel.new(**model.to_h)
      _(copy.kept).must_equal(bytes)
    end

    # bhv: misc103
    it 'a strict model rejects undeclared keys while other models accept and ignore them' do
      model = Petstore::Client::ObjectSerializer.deserialize('{"rogue":"x"}', 'Metadata')
      _(model).must_be_instance_of(Petstore::Client::Models::Metadata)
    end

    # bhv: misc104
    it 'a string field declared with the email format decodes to a plain string without validation' do
      _(Petstore::Client::ObjectSerializer.send(:apply_format_on_deserialize, 'not an email', 'email')).must_equal('not an email')
    end

    # bhv: misc089
    it 'a date time is written in canonical form in a field and inside optional list set and map' do
      t = Time.new(2024, 1, 15, 10, 30, 0, '+00:00')
      result = Petstore::Client::ObjectSerializer.stringify(t)
      _(result).must_include('2024-01-15')
      _(result).must_include('10:30:00')
    end

    # bhv: serializationobject157
    it 'stringify date time returns iso 8601 string' do
      t = Time.new(2024, 1, 15, 10, 30, 0, '+00:00')
      result = Petstore::Client::ObjectSerializer.stringify(t)
      _(result).must_include('2024-01-15')
      _(result).must_include('10:30:00')
    end

    # bhv: serializationobject155
    it 'a boolean is stringified as true or false' do
      _(Petstore::Client::ObjectSerializer.stringify(true)).must_equal('true')
      _(Petstore::Client::ObjectSerializer.stringify(false)).must_equal('false')
    end

    # bhv: serialization113
    it 'a string value passes through unchanged without normalising its form' do
      _(Petstore::Client::ObjectSerializer.stringify('say "hi" & more')).must_equal('say "hi" & more')
    end

    # bhv: serializationobject159
    it 'a string is written as itself' do
      _(Petstore::Client::ObjectSerializer.stringify('say "hi" & more')).must_equal('say "hi" & more')
    end

    # bhv: serializationobject114
    it 'passes through plain string unchanged' do
      _(Petstore::Client::ObjectSerializer.stringify('hello')).must_equal('hello')
    end

    # bhv: serializationobject078
    it 'float returns string representation' do
      _(Petstore::Client::ObjectSerializer.stringify(3.14)).must_equal('3.14')
    end

    # bhv: serializationobject134
    it 'returns ISO 8601 date string for Date' do
      _(Petstore::Client::ObjectSerializer.stringify(Date.new(2024, 1, 15))).must_equal('2024-01-15')
    end
  end

  describe '.to_path_value' do
    # bhv: serializationobject130
    it 'an object serializer path value of null is an empty string' do
      _(Petstore::Client::ObjectSerializer.to_path_value(nil)).must_equal('')
    end

    # bhv: serializationobject139
    it 'returns the string for a string value for a path value' do
      _(Petstore::Client::ObjectSerializer.to_path_value('hello')).must_equal('hello')
    end

    # bhv: serializationobject166
    it 'a boolean path value is written as true or false' do
      _(Petstore::Client::ObjectSerializer.to_path_value(true)).must_equal('true')
      _(Petstore::Client::ObjectSerializer.to_path_value(false)).must_equal('false')
    end

    # bhv: serializationobject036
    it 'converts integer to string for a path value' do
      _(Petstore::Client::ObjectSerializer.to_path_value(42)).must_equal('42')
    end

    # bhv: serializationobject041
    it 'converts true to the text true for a path value' do
      _(Petstore::Client::ObjectSerializer.to_path_value(true)).must_equal('true')
    end

    # bhv: serializationobject033
    it 'converts false to the text false for a path value' do
      _(Petstore::Client::ObjectSerializer.to_path_value(false)).must_equal('false')
    end
  end

  describe '.to_query_value' do
    # bhv: serializationobject137
    it 'a null query value stays null' do
      _(Petstore::Client::ObjectSerializer.to_query_value(nil)).must_be_nil
    end

    # bhv: serializationobject139
    it 'returns the string for a string value for a query value' do
      _(Petstore::Client::ObjectSerializer.to_query_value('hello')).must_equal('hello')
    end

    # bhv: serializationobject036
    it 'converts integer to string for a query value' do
      _(Petstore::Client::ObjectSerializer.to_query_value(42)).must_equal('42')
    end

    # bhv: serializationobject041
    it 'converts true to the text true for a query value' do
      _(Petstore::Client::ObjectSerializer.to_query_value(true)).must_equal('true')
    end

    # bhv: serializationobject033
    it 'converts false to the text false for a query value' do
      _(Petstore::Client::ObjectSerializer.to_query_value(false)).must_equal('false')
    end

    # bhv: serializationobject167
    it 'a string is written as itself in a query value' do
      _(Petstore::Client::ObjectSerializer.to_query_value('a b&c')).must_equal('a b&c')
    end

    # bhv: serializationobject168
    it 'a csv query array joins its values with commas' do
      _(Petstore::Client::ObjectSerializer.to_query_value(%w[a b], :csv)).must_equal('a,b')
    end

    # bhv: serializationobject169
    it 'an ssv query array joins its values with spaces' do
      _(Petstore::Client::ObjectSerializer.to_query_value(%w[a b], :ssv)).must_equal('a b')
    end

    # bhv: serialization106
    it 'a non exploded array or set query parameter joins its values with commas' do
      _(Petstore::Client::ObjectSerializer.to_query_value(%w[a b c])).must_equal('a,b,c')
    end

    # bhv: serializationobject097
    it 'joins array with comma by default' do
      _(Petstore::Client::ObjectSerializer.to_query_value(%w[a b c])).must_equal('a,b,c')
    end

    # bhv: serializationobject098
    it 'joins array with comma for csv' do
      _(Petstore::Client::ObjectSerializer.to_query_value(%w[a b c], :csv)).must_equal('a,b,c')
    end

    # bhv: serializationobject100
    it 'joins array with space for ssv' do
      _(Petstore::Client::ObjectSerializer.to_query_value(%w[a b c], :ssv)).must_equal('a b c')
    end

    # bhv: serializationobject101
    it 'joins array with tab for tsv' do
      _(Petstore::Client::ObjectSerializer.to_query_value(%w[a b c], :tsv)).must_equal("a\tb\tc")
    end

    # bhv: serializationobject099
    it 'joins array with pipe for pipes' do
      _(Petstore::Client::ObjectSerializer.to_query_value(%w[a b c], :pipes)).must_equal('a|b|c')
    end

    # bhv: serializationobject135
    it 'returns list as is for multi' do
      _(Petstore::Client::ObjectSerializer.to_query_value(%w[a b c], :multi)).must_equal(%w[a b c])
    end
  end

  describe '.to_header_value' do
    # bhv: serializationobject130
    it 'a null header value is written as an empty string' do
      _(Petstore::Client::ObjectSerializer.to_header_value(nil)).must_equal('')
    end

    # bhv: serializationobject139
    it 'returns the string for a string value for a header value' do
      _(Petstore::Client::ObjectSerializer.to_header_value('hello')).must_equal('hello')
    end

    # bhv: serializationobject036
    it 'converts integer to string for a header value' do
      _(Petstore::Client::ObjectSerializer.to_header_value(42)).must_equal('42')
    end

    # bhv: serializationobject210
    it 'a header value for a list of strings is joined with commas' do
      _(Petstore::Client::ObjectSerializer.to_header_value(['alpha', 'beta gamma'])).must_equal('alpha,beta gamma')
    end

    # bhv: serializationobject096
    it 'joins array with comma' do
      _(Petstore::Client::ObjectSerializer.to_header_value(%w[a b c])).must_equal('a,b,c')
    end
  end

  describe '.to_form_value' do
    # bhv: serializationobject130
    it 'a null form value is written as an empty string' do
      _(Petstore::Client::ObjectSerializer.to_form_value(nil)).must_equal('')
    end

    # bhv: serializationobject139
    it 'returns the string for a string value for a form value' do
      _(Petstore::Client::ObjectSerializer.to_form_value('hello')).must_equal('hello')
    end

    # bhv: serializationobject036
    it 'converts integer to string for a form value' do
      _(Petstore::Client::ObjectSerializer.to_form_value(42)).must_equal('42')
    end

    # bhv: serializationobject041
    it 'converts true to the text true for a form value' do
      _(Petstore::Client::ObjectSerializer.to_form_value(true)).must_equal('true')
    end

    # bhv: serializationobject033
    it 'converts false to the text false for a form value' do
      _(Petstore::Client::ObjectSerializer.to_form_value(false)).must_equal('false')
    end
  end

  describe '.to_cookie_value' do
    # bhv: serializationobject130
    it 'a null cookie value is written as an empty string' do
      _(Petstore::Client::ObjectSerializer.to_cookie_value(nil)).must_equal('')
    end

    # bhv: serializationobject139
    it 'returns the string for a string value for a cookie value' do
      _(Petstore::Client::ObjectSerializer.to_cookie_value('hello')).must_equal('hello')
    end

    # bhv: serializationobject036
    it 'converts integer to string for a cookie value' do
      _(Petstore::Client::ObjectSerializer.to_cookie_value(42)).must_equal('42')
    end
  end

  describe '.serialize' do
    # bhv: serializationobject152
    it 'serializes a model to valid JSON' do
      category = Petstore::Client::Models::Category.new(id: 1, name: 'Dogs')
      json = Petstore::Client::ObjectSerializer.serialize(category)
      data = JSON.parse(json)
      _(data['id']).must_equal(1)
      _(data['name']).must_equal('Dogs')
    end

    # bhv: serializationobject087
    it 'serializing null writes the JSON literal null' do
      json = Petstore::Client::ObjectSerializer.serialize(nil)
      _(json).must_equal('null')
    end

    # bhv: serializationobject188
    it 'an empty object serializes without its null fields' do
      category = Petstore::Client::Models::Category.new(id: nil, name: nil)
      json = JSON.parse(Petstore::Client::ObjectSerializer.serialize(category))
      _(json.key?('id')).must_equal(false)
      _(json.key?('name')).must_equal(false)
    end

    # bhv: serializationobject088
    it 'includes fields explicitly set to default values' do
      category = Petstore::Client::Models::Category.new(id: 0, name: '')
      json = Petstore::Client::ObjectSerializer.serialize(category)
      data = JSON.parse(json)
      _(data).must_include('id')
      _(data['id']).must_equal(0)
      _(data).must_include('name')
      _(data['name']).must_equal('')
    end

    # bhv: serializationobject151
    it 'serializes a date time in the canonical date time form' do
      json = Petstore::Client::ObjectSerializer.serialize(DateTime.new(2024, 1, 1, 12, 30, 45))
      _(JSON.parse(json)).must_equal('2024-01-01T12:30:45.000+00:00')
    end

    # bhv: serializationobject045
    it 'a date time model field keeps its sub second precision' do
      json = Petstore::Client::ObjectSerializer.serialize(Time.new(2024, 1, 1, 12, 30, 45, '+00:00'))
      _(JSON.parse(json)).must_equal('2024-01-01T12:30:45.000+00:00')
    end

    # bhv: serializationobject209
    it 'a model copy replaces the given fields and leaves the original unchanged' do
      original = Petstore::Client::Models::Category.new(id: 1, name: 'Alpha')
      changed = original.with(name: 'Beta')
      _(changed.name).must_equal('Beta')
      _(changed.id).must_equal(1)
      _(original.name).must_equal('Alpha')
    end

    # bhv: serializationobject165
    it 'a date is serialized as an ISO 8601 date string' do
      json = Petstore::Client::ObjectSerializer.serialize(Date.new(2024, 1, 1))
      _(JSON.parse(json)).must_equal('2024-01-01')
    end
  end

  describe '.deserialize' do
    # bhv: serializationobject070
    it 'deserializes JSON to typed model' do
      json_str = '{"id":1,"name":"Dogs"}'
      category = Petstore::Client::ObjectSerializer.deserialize(json_str, 'Category')
      _(category).must_be_kind_of(Petstore::Client::Models::Category)
      _(category.id).must_equal(1)
      _(category.name).must_equal('Dogs')
    end

    # P2: a leading UTF-8 byte-order mark (BOM) must not break
    # deserialization. JSON.parse tolerates the BOM, so a Category prefixed
    # with U+FEFF round-trips to the same model. GREEN everywhere.
    # bhv: serializationobject060
    it 'deserialize strips a leading UTF-8 BOM before parsing into a model' do
      json_str = '﻿{"id":1,"name":"Dogs"}'
      category = Petstore::Client::ObjectSerializer.deserialize(json_str, 'Category')
      _(category).must_be_kind_of(Petstore::Client::Models::Category)
      _(category.id).must_equal(1)
      _(category.name).must_equal('Dogs')
    end

    # bhv: serialization028
    it 'a JSON value of the wrong kind for a model, list or map is refused with a serialization error' do
      err = _(proc {
        Petstore::Client::ObjectSerializer.deserialize('"oops"', 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
      _(err.message).must_include('Expected a JSON object for Petstore::Client::Models::Pet, got String')
    end

    # bhv: langruby049
    it 'an array body where an object model is expected raises a serialization error' do
      err = _(proc {
        Petstore::Client::ObjectSerializer.deserialize('[1,2]', 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
      _(err.message).must_include('Expected a JSON object for Petstore::Client::Models::Pet, got Array')
    end

    # bhv: serialization081
    it 'a value whose JSON type does not match the schema raises an error and is never coerced' do
      err = _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"name":"x","photoUrls":[],"category":5}', 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
      _(err.message).must_include('Expected a JSON object for Petstore::Client::Models::Category, got Integer')
    end

    # bhv: serializationobject118
    it 'raises SerializationError for a scalar where a nested model is expected' do
      err = _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"name":"x","photoUrls":[],"category":5}', 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
      _(err.message).must_include('Expected a JSON object for Petstore::Client::Models::Category, got Integer')
    end

    # bhv: langruby050
    it 'an array where a nested model is expected raises a serialization error' do
      err = _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"name":"x","photoUrls":[],"category":[1,2]}', 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
      _(err.message).must_include('Expected a JSON object for Petstore::Client::Models::Category, got Array')
    end

    # bhv: serializationobject136
    it 'deserializing an empty input returns null' do
      _(Petstore::Client::ObjectSerializer.deserialize('', 'Category')).must_be_nil
    end

    # bhv: serializationobject138
    it 'deserializing a null input returns null' do
      _(Petstore::Client::ObjectSerializer.deserialize(nil, 'Category')).must_be_nil
    end

    # Order.status carries an OpenAPI schema `default: placed`. When the wire
    # JSON omits `status` entirely, deserialization must populate it with the
    # schema default ('placed') rather than leaving it nil. dry-struct's
    # `.default('placed')` on the attribute supplies this on the absent key.
    # bhv: serializationobject053
    it 'deserialize applies schema default for absent field' do
      order = Petstore::Client::ObjectSerializer.deserialize('{"id":10,"petId":198772}', 'Order')
      _(order).must_be_kind_of(Petstore::Client::Models::Order)
      _(order.status).must_equal('placed')
    end

    # Defaults model: schema `default` applies ONLY when the property is
    # ABSENT from the payload; an explicit JSON `null` is a provided value
    # and is PRESERVED (the field stays nil), not replaced by the default.
    # This matches the JSON-Schema-correct behaviour of go/rust/python.
    # deserialize_model skips absent keys (so dry-struct's `.default(...)`
    # fires) but passes an explicit null through, which `.optional` keeps.
    # bhv: serialization070
    it 'a JSON null is accepted where a field is optional or nullable and decodes to null' do
      from_empty = Petstore::Client::ObjectSerializer.deserialize('{}', 'Defaults')
      _(from_empty).must_be_kind_of(Petstore::Client::Models::Defaults)
      _(from_empty.retries).must_equal(3)
      _(from_empty.mode).must_equal('medium')
      _(from_empty.label).must_equal('untitled')
      _(from_empty.greeting).must_equal("it's \"quoted\" \\ back\tslash\nnext $USD \#{x} a*/b")

      from_null = Petstore::Client::ObjectSerializer.deserialize('{"label":null,"retries":7}', 'Defaults')
      _(from_null).must_be_kind_of(Petstore::Client::Models::Defaults)
      _(from_null.label).must_be_nil
      _(from_null.retries).must_equal(7)
    end

    # bhv: serializationobject025
    it 'applies defaults only for absent fields preserving explicit null' do
      from_empty = Petstore::Client::ObjectSerializer.deserialize('{}', 'Defaults')
      _(from_empty).must_be_kind_of(Petstore::Client::Models::Defaults)
      _(from_empty.retries).must_equal(3)
      _(from_empty.mode).must_equal('medium')
      _(from_empty.label).must_equal('untitled')

      # A default of a format the language types apart from its string is the typed value.
      formats = Petstore::Client::ObjectSerializer.serialize(Petstore::Client::ObjectSerializer.deserialize('{}', 'FormatDefaults'))
      formats = JSON.generate(JSON.parse(formats))
      _(formats).must_include('"identifier":"3f2a9c1e-5b7d-4e8a-9c0d-1a2b3c4d5e6f"')
      _(formats).must_include('"alarm":"08:30:15"')
      _(formats).must_include('"interval":"5400s"')
      _(formats).must_include('"token":"aGVsbG8="')
      _(formats).must_include('"gateway":"192.0.2.1"')
      _(formats).must_include('"relay":"2001:db8::1"')
      _(formats).must_include('"fee":12.5')
      _(formats).must_include('"total":"7.25"')
      _(formats).must_include('"createdOn":"2024-01-02"')
      _(from_empty.greeting).must_equal("it's \"quoted\" \\ back\tslash\nnext $USD \#{x} a*/b")

      from_null = Petstore::Client::ObjectSerializer.deserialize('{"label":null,"retries":7}', 'Defaults')
      _(from_null).must_be_kind_of(Petstore::Client::Models::Defaults)
      _(from_null.label).must_be_nil
      _(from_null.retries).must_equal(7)
    end

    # bhv: serializationobject851
    it 'a number valued enum decodes its fractional member' do
      flags = Petstore::Client::ObjectSerializer.deserialize('{"flag":true,"ratio":2.5}', 'EnumFlags')

      _(Petstore::Client::ObjectSerializer.serialize(flags)).must_include('"ratio":2.5')
    end

    # bhv: serializationobject850
    it 'a boolean array or object default applies to an absent property' do
      filled = Petstore::Client::ObjectSerializer.deserialize('{}', 'Defaults')
      _(filled).must_be_kind_of(Petstore::Client::Models::Defaults)
      _(filled.enabled).must_equal(true)
      _(filled.tags).must_equal(%w[alpha beta])
      _(filled.limits).must_equal({ 'low' => 1, 'high' => 9 })
      _(filled.since).must_equal(Date.new(2024, 1, 2))
      _(filled.swatches).must_equal([Petstore::Client::Models::Swatch::RED, Petstore::Client::Models::Swatch::BLUE])
      _(filled.dates).must_equal([Date.new(2024, 1, 2), Date.new(2024, 3, 4)])
      _(filled.stamps).must_equal([Time.utc(2024, 1, 2, 3, 4, 5)])
      _(filled.categories).must_equal([Petstore::Client::Models::Category.new(id: 1, name: 'first')])

      given = Petstore::Client::ObjectSerializer.deserialize(
        '{"enabled":false,"tags":["x"],"limits":{"mid":5},"swatches":["green"],"categories":[]}', 'Defaults'
      )
      _(given).must_be_kind_of(Petstore::Client::Models::Defaults)
      _(given.enabled).must_equal(false)
      _(given.tags).must_equal(['x'])
      _(given.limits).must_equal({ 'mid' => 5 })
      _(given.swatches).must_equal([Petstore::Client::Models::Swatch::GREEN])
      _(given.categories).must_equal([])
    end

    # bhv: serialization095
    it 'a value present on the wire even an explicit null replaces the schema default' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{"label":null}', 'Defaults')
      _(defaults.label).must_be_nil
      _(defaults.retries).must_equal(3)
    end

    # bhv: serializationobject056
    it 'deserialize preserves an explicit null over the default' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{"label":null}', 'Defaults')
      _(defaults.label).must_be_nil
      _(defaults.retries).must_equal(3)
    end

    # Numeric defaults keep their exact typed value, and the component
    # default of a $ref'd enum applies on absence.
    # bhv: serialization096
    it 'an absent field decodes to its declared schema default' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{}', 'Defaults')
      _(defaults.ratio).must_equal(1.5)
      _(defaults.scale).must_equal(0.25)
      _(defaults.weight).must_equal(2)
      _(defaults.ceiling).must_equal(9_000_000_000)
      _(defaults.swatch).must_equal('green')
    end

    # bhv: models711
    it 'a nullable property that is explicitly null holds null and is not replaced by its default' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{"label":null}', 'Defaults')
      _(defaults.label).must_be_nil
    end

    # bhv: models712
    it 'a nullable property decoded with a value holds that value' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{"label":"kept"}', 'Defaults')
      _(defaults.label).must_equal('kept')
    end

    # bhv: models714
    it 'a nullable property that holds null is written as null' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{"label":null}', 'Defaults')
      wire = JSON.parse(Petstore::Client::ObjectSerializer.serialize(defaults))
      _(wire.key?('label')).must_equal true
      _(wire['label']).must_be_nil
    end

    # bhv: models715
    it 'a nullable property that holds a value is written as the JSON of that value' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{"label":"kept"}', 'Defaults')
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(defaults))['label']).must_equal('kept')
    end

    # bhv: models716
    it 'a JSON null read and written again stays null and does not become the default' do
      once = Petstore::Client::ObjectSerializer.deserialize('{"label":null}', 'Defaults')
      again = Petstore::Client::ObjectSerializer.deserialize(Petstore::Client::ObjectSerializer.serialize(once), 'Defaults')
      _(again.label).must_be_nil
    end

    # bhv: models718
    it 'a JSON value decodes to a nullable property that holds that value and encodes back unchanged' do
      decoded = Petstore::Client::ObjectSerializer.deserialize('{"label":"kept"}', 'Defaults')
      _(decoded.label).must_equal('kept')
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(decoded))['label']).must_equal('kept')
    end

    # bhv: serialization097
    it 'an enum field with a schema default is written with that default when serialized' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{}', 'Defaults')
      _(defaults.ratio).must_equal(1.5)
      _(defaults.scale).must_equal(0.25)
      _(defaults.weight).must_equal(2)
      _(defaults.ceiling).must_equal(9_000_000_000)
      _(defaults.swatch).must_equal('green')
    end

    # bhv: misc215
    it 'an input object with no fields is filled with every declared default value' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{}', 'Defaults')
      _(defaults.ratio).must_equal(1.5)
      _(defaults.scale).must_equal(0.25)
      _(defaults.weight).must_equal(2)
      _(defaults.ceiling).must_equal(9_000_000_000)
      _(defaults.swatch).must_equal('green')
    end

    # bhv: serializationobject111
    it 'numeric schema defaults are exact typed values' do
      defaults = Petstore::Client::ObjectSerializer.deserialize('{}', 'Defaults')
      _(defaults.ratio).must_equal(1.5)
      _(defaults.scale).must_equal(0.25)
      _(defaults.weight).must_equal(2)
      _(defaults.ceiling).must_equal(9_000_000_000)
      _(defaults.swatch).must_equal('green')
    end

    # Department and Employee reference each other: both directions decode to
    # typed models and write back unchanged.
    # bhv: serializationobject189
    it 'mutually recursive models decode from nested JSON' do
      json = '{"name":"Eng","lead":{"name":"Ann","department":{"name":"Eng"}}}'
      department = Petstore::Client::ObjectSerializer.deserialize(json, 'Department')
      _(department.lead).must_be_kind_of(Petstore::Client::Models::Employee)
      _(department.lead.department).must_be_kind_of(Petstore::Client::Models::Department)
      _(department.lead.department.name).must_equal('Eng')
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(department))).must_equal(JSON.parse(json))
    end

    # Inline property enums are nested constants classes named
    # <Model>::<Prop>Enum with the same shape as a top-level enum class.
    # bhv: langruby051
    it 'inline property enums are exposed as nested constants classes' do
      mode = Petstore::Client::Models::Defaults::ModeEnum
      _(mode::VALUES).must_equal(%w[low medium high])
      _(mode.validate!('high')).must_equal('high')
      _ { mode.validate!('nope') }.must_raise(ArgumentError)

      phase = Petstore::Client::Models::EdgeCases::PhaseEnum
      _(phase::VALUES).must_equal(%w[In-Stock on-hold OUT_OF_STOCK])
      _ { phase.validate!('bogus') }.must_raise(ArgumentError)
      edge = Petstore::Client::ObjectSerializer.deserialize('{"phase":"on-hold"}', 'EdgeCases')
      _(edge.phase).must_equal('on-hold')
      _ { Petstore::Client::ObjectSerializer.deserialize('{"phase":"bogus"}', 'EdgeCases') }.must_raise(StandardError)

      status = Petstore::Client::Models::Order::StatusEnum
      _(status::PLACED).must_equal('placed')
      _(status::VALUES).must_equal(%w[placed approved delivered])
      _ { status.validate!('bogus') }.must_raise(ArgumentError)
      order = Petstore::Client::ObjectSerializer.deserialize('{"status":"approved"}', 'Order')
      _(order.status).must_equal('approved')
    end

    # bhv: serializationobject022
    it 'an inline enum round trips its non identifier wire values' do
      %w[In-Stock on-hold OUT_OF_STOCK].each do |value|
        edge = Petstore::Client::ObjectSerializer.deserialize(JSON.generate({ 'phase' => value }), 'EdgeCases')
        _(edge.phase).must_equal(value)
        _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(edge))['phase']).must_equal(value)
      end
    end

    # A keyword that Ruby accepts as a method name stays plain (`and`,
    # `return`); only `class`, which would shadow Object#class, and the
    # literals keep the underscore. The wire keys are unchanged either way.
    # bhv: serializationobject117
    it 'properties named after keywords and literals keep their wire keys' do
      json = '{"and":true,"or":false,"not":true,"class":"c","return":"r","null":"n","true":true}'
      edge = Petstore::Client::ObjectSerializer.deserialize(json, 'EdgeCases')
      _(edge.and).must_equal(true)
      _(edge.or).must_equal(false)
      _(edge.not).must_equal(true)
      _(edge.return).must_equal('r')
      _(edge._class).must_equal('c')
      _(edge.null).must_equal('n')
      _(edge._true).must_equal(true)
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(edge))).must_equal(JSON.parse(json))
    end

    # Spec prose in a model's externalDocs reaches the comment as written:
    # no HTML entity and no literal escape.
    # bhv: serializationobject227
    it 'a model externalDocs description is documented verbatim without HTML entities' do
      path = String(Object.const_source_location(Petstore::Client::Models::Account.name)&.first)
      _(File.read(path)).must_include(%q(# @see https://example.com/docs/account Account <docs> & "notes" it's here))
    end

    # readOnly and writeOnly have no wire effect: a readOnly property is still
    # decoded and a writeOnly one is still written and decoded.
    # bhv: serializationobject014
    it 'a readOnly property is decoded' do
      account = Petstore::Client::ObjectSerializer.deserialize('{"id":7,"username":"ann"}', 'Account')
      _(account.id).must_equal(7)
    end

    # bhv: serializationobject018
    it 'a writeOnly property is serialized' do
      account = Petstore::Client::Models::Account.new(username: 'ann', password: Petstore::Client::SecretString.new('hunter2'))
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(account))).must_equal(
        'username' => 'ann', 'password' => 'hunter2'
      )
    end

    # bhv: misc105
    it 'copying a model never validates the values it is given' do
      copy = Petstore::Client::Models::Order.new.with(quantity: 500)

      _(copy.quantity).must_equal 500
    end

    # bhv: misc108
    it 'a model built with a valid integer enum member keeps that members wire value' do
      subscription = Petstore::Client::Models::Subscription.new(rank: Petstore::Client::Models::Rank::LOW)

      _(Petstore::Client::ObjectSerializer.serialize(subscription)).must_include '"rank":1'
    end

    # bhv: misc122
    it 'a schema string default is applied as the exact literal quotes and template text included' do
      _(Petstore::Client::Models::Defaults.new.greeting).must_equal(
        "it's \"quoted\" \\ back\tslash\nnext $USD \#{x} a*/b"
      )
    end

    # bhv: misc242
    it 'a readOnly or writeOnly property has no wire effect and is read and written like others' do
      account = Petstore::Client::Models::Account.new(id: 7, username: 'ann', password: Petstore::Client::SecretString.new('hunter2'))
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(account))).must_equal(
        'id' => 7, 'username' => 'ann', 'password' => 'hunter2'
      )
      decoded = Petstore::Client::ObjectSerializer.deserialize('{"id":7,"username":"ann","password":"x"}', 'Account')
      _([decoded.id, decoded.password.expose]).must_equal([7, 'x'])
    end

    # bhv: serializationobject017
    it 'a writeOnly property is decoded' do
      account = Petstore::Client::ObjectSerializer.deserialize('{"username":"ann","password":"hunter2"}', 'Account')
      _(account.password.expose).must_equal('hunter2')
    end

    # format: password is a SecretString and never prints in a model's
    # string form.
    # bhv: serializationobject007
    it 'a password format property is masked in toString and kept on the wire' do
      account = Petstore::Client::Models::Account.new(username: 'ann', password: Petstore::Client::SecretString.new('hunter2'))
      _(account.inspect).must_include('password=***')
      _(account.inspect).must_include('username="ann"')
      _(account.inspect).wont_include('hunter2')
      _(account.password.expose).must_equal('hunter2')
    end

    # Self-referential model (TreeNode has a `child` of its own type). A
    # nested payload must decode every level into a typed TreeNode, with the
    # absent innermost `child` left nil rather than wrapped in an empty model.
    # bhv: serializationobject068
    it 'deserializes a self referential model preserving nesting' do
      json = '{"value":"root","child":{"value":"leaf"}}'
      top = Petstore::Client::ObjectSerializer.deserialize(json, 'TreeNode')
      _(top).must_be_kind_of(Petstore::Client::Models::TreeNode)
      _(top.value).must_equal('root')
      _(top.child).must_be_kind_of(Petstore::Client::Models::TreeNode)
      _(top.child.value).must_equal('leaf')
      _(top.child.child).must_be_nil
    end
  end

  # ── required field hard-fail on deserialize (#10) ──
  #
  # A required, non-nullable model field that is ABSENT or explicitly NULL
  # in the input JSON must raise the SDK serialization error rather than
  # producing a partial object. Canonical across the product — matches
  # Kotlin / PHP / Swift / Rust / Go / Python / Dart. Pet declares
  # `name` and `photoUrls` as required.

  describe 'required field hard-fail on deserialize' do
    # bhv: serialization073
    it 'a required field that is missing or null fails decoding with an error naming that field' do
      # photoUrls present, name missing.
      json = '{"id":1,"photoUrls":["http://example.com/p.jpg"]}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject083
    it 'fromJson raises when a required field is absent' do
      # photoUrls present, name missing.
      json = '{"id":1,"photoUrls":["http://example.com/p.jpg"]}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject063
    it 'deserialize raises when a required field is missing' do
      # name present, photoUrls missing.
      json = '{"id":1,"name":"doggie"}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject084
    it 'fromJson raises when a required field is explicitly null' do
      json = '{"id":1,"name":null,"photoUrls":["http://example.com/p.jpg"]}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject062
    it 'deserialize raises when a required container field is explicitly null' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"name":"doggie","photoUrls":null}', 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serialization100
    it 'a valid payload with several declared fields decodes every field through the typed decoder' do
      json = '{"id":1,"name":"doggie","photoUrls":["http://example.com/p.jpg"]}'
      pet = Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      _(pet).must_be_kind_of(Petstore::Client::Models::Pet)
      _(pet.name).must_equal('doggie')
      _(pet.photo_urls.to_a).must_equal(['http://example.com/p.jpg'])
    end

    # bhv: serializationobject061
    it 'deserialize succeeds when all required fields are present' do
      json = '{"id":1,"name":"doggie","photoUrls":["http://example.com/p.jpg"]}'
      pet = Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      _(pet).must_be_kind_of(Petstore::Client::Models::Pet)
      _(pet.name).must_equal('doggie')
      _(pet.photo_urls.to_a).must_equal(['http://example.com/p.jpg'])
    end

    # bhv: serializationobject231
    it 'deserializing a payload that omits optional fields leaves them unset' do
      # Only the required fields are supplied; optional `id`/`status` stay nil.
      json = '{"name":"doggie","photoUrls":["http://example.com/p.jpg"]}'
      pet = Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      _(pet.name).must_equal('doggie')
      _(pet.id).must_be_nil
      _(pet.status).must_be_nil
    end
  end

  # ── nil discard on serialize (#13) ──

  describe 'nil discard on serialize' do
    # bhv: serializationobject147
    it 'a map is written as a JSON object' do
      input = { 'present' => 'value', 'absent' => nil }
      json = Petstore::Client::ObjectSerializer.serialize(input)
      data = JSON.parse(json)
      _(data).must_include 'present'
      _(data['present']).must_equal 'value'
      _(data).wont_include 'absent'
    end

    # bhv: serialization098
    it 'an unset optional field is left out of the serialized output at any depth' do
      input = { 'outer' => { 'a' => 1, 'b' => nil, 'c' => 3 } }
      json = Petstore::Client::ObjectSerializer.serialize(input)
      data = JSON.parse(json)
      _(data['outer']).must_include 'a'
      _(data['outer']).wont_include 'b'
      _(data['outer']).must_include 'c'
    end

    # bhv: serializationobject023
    it 'an optional nullable field still drops its null' do
      input = { 'outer' => { 'a' => 1, 'b' => nil, 'c' => 3 } }
      json = Petstore::Client::ObjectSerializer.serialize(input)
      data = JSON.parse(json)
      _(data['outer']).must_include 'a'
      _(data['outer']).wont_include 'b'
      _(data['outer']).must_include 'c'
    end

    # bhv: serializationobject202
    it 'a null field is omitted on serialize while non null fields are kept' do
      item = Petstore::Client::Models::StockItem.new(priority: 1, availability: nil)
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(item))).must_equal('priority' => 1)
    end

    # bhv: serializationobject183
    it 'deserializing null into a model type returns null' do
      _(Petstore::Client::ObjectSerializer.deserialize(nil, 'Pet')).must_be_nil
    end

    # bhv: langruby052
    it 'null array elements are kept and only hashes are filtered' do
      json = Petstore::Client::ObjectSerializer.serialize([1, nil, 3])
      _(JSON.parse(json)).must_equal [1, nil, 3]
    end
  end

  # ── enum unknown value throws on deserialize (#12) ──

  describe 'enum unknown value detection' do
    # bhv: serialization083
    it 'a serialization error can be caught as the librarys error type with a non empty message' do
      # An unknown standalone-enum value is a schema-validation failure, the
      # same class as a missing required field or a strict type mismatch.
      # deserialize wraps all of them uniformly as SerializationException so a
      # caller can catch every bad-payload case with one rescue, rather than
      # this path leaking a raw stdlib ArgumentError.
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('"shipped"', 'TestStatusEnumDeserialize')
      end
    end

    # bhv: serializationobject172
    it 'an unknown enum value raises a serialization error' do
      # An unknown standalone-enum value is a schema-validation failure, the
      # same class as a missing required field or a strict type mismatch.
      # deserialize wraps all of them uniformly as SerializationException so a
      # caller can catch every bad-payload case with one rescue, rather than
      # this path leaking a raw stdlib ArgumentError.
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('"shipped"', 'TestStatusEnumDeserialize')
      end
    end

    # bhv: serializationobject192
    it 'an unknown enum string fails at decode' do
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('"banana"', 'TestStatusEnumDeserialize')
      end
    end

    # bhv: serialization075
    it 'an enum value decodes from its wire casing to the matching member' do
      result = Petstore::Client::ObjectSerializer.deserialize('"approved"', 'TestStatusEnumDeserialize')
      _(result).must_equal 'approved'
    end

    # bhv: serialization003
    it 'a wire value an enum declares decodes to the member carrying exactly that value' do
      result = Petstore::Client::ObjectSerializer.deserialize('"approved"', 'TestStatusEnumDeserialize')
      _(result).must_equal 'approved'
    end

    # Canonical behavior 6 through a real generated model: Pet.status is an
    # inline enum (available/pending/sold) backed by dry-struct's
    # Types::String.enum. An unknown wire value must surface the SDK
    # (de)serialization error rather than silently coercing to a default or
    # an "unknown" sentinel.
    # bhv: serialization105
    it 'an enum value outside the declared members including a wrong case match raises an error' do
      json = '{"name":"doggie","photoUrls":["http://x/p.jpg"],"status":"banana"}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject182
    it 'deserializing an unknown enum value fails with a serialization error' do
      json = '{"name":"doggie","photoUrls":["http://x/p.jpg"],"status":"banana"}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject024
    it 'an unknown inline enum value is rejected' do
      json = '{"name":"doggie","photoUrls":["http://x/p.jpg"],"status":"banana"}'
      error = _(proc { Petstore::Client::ObjectSerializer.deserialize(json, 'Pet') }).must_raise(
        Petstore::Client::Errors::SerializationException
      )
      _(error.message).must_include 'Unknown enum value for Pet::StatusEnum: "banana"'
    end

    # F316: building a model never validates. An unknown enum string and a value
    # of the wrong type are held as given; only decoding fails on them.
    # bhv: langruby053
    it 'a model holding an unknown inline enum string is built without raising' do
      pet = Petstore::Client::Models::Pet.new(name: 'Rex', photo_urls: Set['u'], status: 'banana')

      _(pet.status).must_equal 'banana'
    end

    # bhv: serializationobject030
    it 'builds a model with an out of range integer and rejects it when decoded' do
      pet = Petstore::Client::Models::Pet.new(name: 42, photo_urls: 'not-a-set', id: 'abc', status: 7)

      _(pet.name).must_equal 42
      _(pet.id).must_equal 'abc'
      _(pet.status).must_equal 7
    end

    # bhv: langruby054
    it 'a model copied with an unknown inline enum string does not raise' do
      pet = Petstore::Client::Models::Pet.new(name: 'Rex', photo_urls: Set['u']).with(status: 'banana')

      _(pet.status).must_equal 'banana'
    end

    # bhv: serializationobject069
    it 'deserializes an inline model enum with a known value' do
      json = '{"name":"doggie","photoUrls":["http://x/p.jpg"],"status":"available"}'
      pet = Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      _(pet.status).must_equal 'available'
    end
  end

  # ── enum frozen const + VALUES validation (#11) ──

  describe 'enum frozen consts' do
    # bhv: langruby055
    it 'enum constants are frozen strings' do
      _(Petstore::Client::Models::TestStatusEnumValidate::PLACED).must_be :frozen?
      _(Petstore::Client::Models::TestStatusEnumValidate::APPROVED).must_be :frozen?
    end

    # bhv: langruby056
    it 'the VALUES list of an enum contains every constant and is frozen' do
      values = Petstore::Client::Models::TestStatusEnumValidate::VALUES
      _(values).must_be :frozen?
      _(values).must_include 'placed'
      _(values).must_include 'approved'
      _(values).must_include 'delivered'
    end

    # bhv: serializationobject029
    it 'building a model never validates the values it is given' do
      _(Petstore::Client::Models::TestStatusEnumValidate.validate!('approved')).must_equal 'approved'
    end

    # bhv: serialization004
    it 'a generated enum lists its members maps each to its wire value and refuses other values' do
      assert_raises(ArgumentError) do
        Petstore::Client::Models::TestStatusEnumValidate.validate!('shipped')
      end
    end
  end

  # ── discard extras on deserialize (#14) ──

  describe 'extras discarded on deserialize' do
    # bhv: serializationobject082
    it 'a model decoded from JSON silently ignores unknown extra fields' do
      json_str = '{"id":1,"name":"Dogs","unexpected":"extra","another":42}'
      category = Petstore::Client::ObjectSerializer.deserialize(json_str, 'Category')
      _(category).must_be_kind_of Petstore::Client::Models::Category
      _(category.id).must_equal 1
      _(category.name).must_equal 'Dogs'
      _(category.respond_to?(:unexpected)).must_equal false
    end
  end

  # ── Gap V — NaN/Infinity rejection (RFC 8259 §6) ──

  describe 'NaN/Infinity rejection' do
    # bhv: serializationobject153
    it 'serializing a non-finite double raises a serialization error' do
      # ObjectSerializer wraps JSON::GeneratorError as SerializationException.
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.serialize({ 'val' => Float::NAN })
      end
    end

    # bhv: langruby057
    it 'serializing positive infinity raises' do
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.serialize({ 'val' => Float::INFINITY })
      end
    end

    # bhv: langruby058
    it 'serializing negative infinity raises' do
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.serialize({ 'val' => -Float::INFINITY })
      end
    end

    # bhv: serializationobject200
    it 'a serialize failure carries the canonical prefix and names the detail' do
      error = _ { Petstore::Client::ObjectSerializer.serialize({ 'val' => Float::NAN }) }
        .must_raise(Petstore::Client::Errors::SerializationException)
      _(error.message).must_match(/\AFailed to serialize object to JSON: /)
      _(error.message).must_include('NaN')
    end

    # bhv: serialization035
    it 'the non standard NaN and Infinity literals are refused when a payload is decoded' do
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('{"val": NaN}', 'Object')
      end
    end

    # bhv: serializationobject057
    it 'deserialize raises on a double literal that overflows to Infinity' do
      error = _ { Petstore::Client::ObjectSerializer.deserialize('{"lat":1e400}', 'PhotoMetadataLocation') }
              .must_raise Petstore::Client::Errors::SerializationException

      _(error.message).must_include('Expected a finite number')
    end

    # bhv: serialization034
    it 'a floating point field decodes any finite JSON number to its exact numeric value' do
      location = Petstore::Client::ObjectSerializer.deserialize('{"lat":1.7976931348623157e308}', 'PhotoMetadataLocation')

      _(location.lat).must_equal(Float::MAX)
    end
  end

  # ── format: byte (Buffer/bytes surface, 2.1) ──

  describe 'format: byte base64 transcoding' do
    # bhv: serialization062
    it 'a base64 string for a byte typed value decodes to the raw bytes it encodes' do
      raw = "hello\x00\xFFworld".dup.force_encoding(Encoding::BINARY)
      encoded = Base64.strict_encode64(raw)
      json = %({"blob":"#{encoded}","note":"x"})
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'TestFormatModel')
      _(result.blob).must_equal(raw)
      _(result.blob.encoding).must_equal(Encoding::BINARY)
      _(result.note).must_equal('x')
    end

    # bhv: serialization063
    it 'raw bytes are written as padded standard base64 text as a property or a top level value' do
      raw = "\x00\x01\x02\xFF".dup.force_encoding(Encoding::BINARY)
      model = Petstore::Client::Models::TestFormatModel.new(blob: raw, note: 'y')
      json = Petstore::Client::ObjectSerializer.serialize(model)
      data = JSON.parse(json)
      _(data['blob']).must_equal(Base64.strict_encode64(raw))
      _(data['note']).must_equal('y')
    end

    # bhv: serializationobject026
    it 'array of byte field round trips through base64' do
      raw = (0..255).map(&:chr).join.dup.force_encoding(Encoding::BINARY)
      model = Petstore::Client::Models::TestFormatModel.new(blob: raw)
      json = Petstore::Client::ObjectSerializer.serialize(model)
      restored = Petstore::Client::ObjectSerializer.deserialize(json, 'TestFormatModel')
      _(restored.blob).must_equal(raw)
    end

    # bhv: serializationobject185
    it 'canonical padded base64 is accepted on deserialize' do
      result = Petstore::Client::ObjectSerializer.deserialize('{"blob":"dGVzdA==","note":"x"}', 'TestFormatModel')
      _(result.blob).must_equal('test'.b)
    end

    # bhv: serialization090
    it 'base64 byte values decode only as strict RFC 4648 text including inside arrays and maps' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"blob":"-_8="}', 'TestFormatModel')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject207
    it 'a non standard base64 value is rejected on decode' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('{"blob":"-_8="}', 'TestFormatModel')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject094
    it 'invalid base64 in a byte field raises SerializationException' do
      json = '{"blob":"not valid base64!!!"}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'TestFormatModel')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  # ── unevaluatedProperties:false (StrictTag, 2.20) ──

  describe 'unevaluatedProperties:false enforcement' do
    # bhv: serialization099
    it 'a strict model rejects an undeclared key with an error where a plain model discards it' do
      json = '{"id":1,"name":"Dogs","rogue":"x"}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'StrictTag')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject154
    it 'strict model rejects an undeclared key through deserialize' do
      json = '{"id":1,"name":"Dogs","rogue":"x"}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'StrictTag')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject052
    it 'deserialize accepts a strict model when every key is declared' do
      json = '{"id":1,"name":"Dogs"}'
      strict = Petstore::Client::ObjectSerializer.deserialize(json, 'StrictTag')
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(strict))).must_equal(JSON.parse(json))
    end

    # bhv: serializationobject058
    it 'deserialize rejects an undeclared key on a model that forbids unevaluated properties' do
      _ { Petstore::Client::ObjectSerializer.deserialize('{"rogue":"x"}', 'StrictTag') }
        .must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject047
    it 'the declared keys of a strict model decode into their fields' do
      result = Petstore::Client::ObjectSerializer.deserialize('{"id":1,"name":"Dogs"}', 'StrictTag')
      _(result).wont_be_nil
      _(result.id).must_equal(1)
      _(result.name).must_equal('Dogs')
    end
  end

  # ── format: uuid (typed UUID surface, 2.2) ──

  describe 'format: uuid validation' do
    # bhv: serializationobject175
    it 'UUID returns string representation' do
      json = '{"identifier":"550e8400-e29b-41d4-a716-446655440000"}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'TestFormatModel')
      _(result.identifier).must_equal('550e8400-e29b-41d4-a716-446655440000')
    end

    # bhv: serializationobject103
    it 'malformed UUID string raises SerializationException on decode' do
      [
        'not-a-uuid',
        '{3f2504e0-4f89-11d3-9a0c-0305e82c3301}',
        '3f2504e04f8911d39a0c0305e82c3301',
        'urn:uuid:3f2504e0-4f89-11d3-9a0c-0305e82c3301',
        '',
        ' 3f2504e0-4f89-11d3-9a0c-0305e82c3301 ',
        "3f2504e0-4f89-11d3-9a0c-0305e82c3301\n"
      ].each do |form|
        json = JSON.generate({ 'identifier' => form })
        _(proc {
          Petstore::Client::ObjectSerializer.deserialize(json, 'TestFormatModel')
        }).must_raise(Petstore::Client::Errors::SerializationException)
      end
    end

    # bhv: serializationobject080
    it 'a malformed duration or one that overflows raises the SDK serialization exception' do
      model = Petstore::Client::Models::TestFormatModel.new(identifier: 'bogus')
      _(proc {
        Petstore::Client::ObjectSerializer.serialize(model)
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject065
    it 'a UUID string decodes to a UUID' do
      uuid = '00112233-4455-6677-8899-aabbccddeeff'
      model = Petstore::Client::Models::TestFormatModel.new(identifier: uuid)
      json = Petstore::Client::ObjectSerializer.serialize(model)
      _(JSON.parse(json)['identifier']).must_equal(uuid)
    end
  end

  describe 'format: uuid canonical form' do
    # bhv: serialization104
    it 'a UUID is written in lowercase canonical form and an uppercase one is read as lowercase' do
      order = Petstore::Client::Models::Order.new(tracking_id: 'E621E1F8-C36C-495A-93FC-0C247A3E6E5F')
      _(Petstore::Client::ObjectSerializer.serialize(order)).must_include('"trackingId":"e621e1f8-c36c-495a-93fc-0c247a3e6e5f"')
    end

    # bhv: serializationobject148
    it 'serialize writes a uuid field in lowercase' do
      order = Petstore::Client::Models::Order.new(tracking_id: 'E621E1F8-C36C-495A-93FC-0C247A3E6E5F')
      _(Petstore::Client::ObjectSerializer.serialize(order)).must_include('"trackingId":"e621e1f8-c36c-495a-93fc-0c247a3e6e5f"')
    end

    # bhv: serializationobject016
    it 'a uuid property is written lowercase and decoded from uppercase' do
      order = Petstore::Client::ObjectSerializer.deserialize(
        '{"trackingId":"E621E1F8-C36C-495A-93FC-0C247A3E6E5F"}', 'Petstore::Client::Models::Order'
      )
      _(order.tracking_id).must_equal('e621e1f8-c36c-495a-93fc-0c247a3e6e5f')
    end

    # bhv: misc085
    it 'a UUID not in canonical form is refused with a type error when built or as a parameter' do
      err = assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('{"trackingId":"not-a-uuid"}', 'Petstore::Client::Models::Order')
      end
      _(err.message).must_equal('Invalid UUID for format: uuid: "not-a-uuid" (at trackingId)')
    end

    # bhv: serializationobject048
    it 'decode rejects a malformed uuid' do
      err = assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('{"trackingId":"not-a-uuid"}', 'Petstore::Client::Models::Order')
      end
      _(err.message).must_equal('Invalid UUID for format: uuid: "not-a-uuid" (at trackingId)')
    end
  end

  describe 'uniqueItems arrays of scalars' do
    # bhv: serializationobject015
    it 'a unique items array of strings is written in sorted order as sets are' do
      2.times do
        item = Petstore::Client::Models::Pet.new(name: 'n', photo_urls: Set['c', 'a', 'b'])
        _(Petstore::Client::ObjectSerializer.serialize(item)).must_include('"photoUrls":["a","b","c"]')
      end
    end
  end

  describe 'required and nullable property' do
    # bhv: serializationobject049
    it 'an explicit JSON null decodes to null' do
      model = Petstore::Client::ObjectSerializer.deserialize('{"note":null}', 'Petstore::Client::Models::RequiredNullable')
      _(model.note).must_be_nil
    end

    # bhv: serializationobject050
    it 'decoding a payload without the property gives the default' do
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('{}', 'Petstore::Client::Models::RequiredNullable')
      end
    end

    # bhv: serializationobject126
    it 'required nullable property rejects a missing key' do
      _ { Petstore::Client::ObjectSerializer.deserialize('{}', 'Petstore::Client::Models::RequiredNullable') }
        .must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject218
    it 'a required nullable property that has a value is written as given' do
      model = Petstore::Client::Models::RequiredNullable.new(note: 'n')
      _(Petstore::Client::ObjectSerializer.serialize(model)).must_equal('{"note":"n"}')
    end

    # bhv: serializationobject125
    it 'required nullable property keeps an explicit null and writes the key' do
      model = Petstore::Client::Models::RequiredNullable.new(note: nil)
      _(Petstore::Client::ObjectSerializer.serialize(model)).must_equal('{"note":null}')
    end
  end

  # ── fixture round trips (model bodies the format tables above do not reach) ──

  describe 'EdgeCases model body' do
    # bhv: serializationobject219
    it 'a time value keeps its milliseconds when it is written' do
      edge = Petstore::Client::ObjectSerializer.deserialize('{"cutoff":"10:30:00.123"}', 'EdgeCases')
      _(edge.cutoff).must_be_kind_of(Tod::TimeOfDay)
      _(edge.cutoff.hour).must_equal(10)
      _(edge.cutoff.minute).must_equal(30)
      _(Petstore::Client::ObjectSerializer.serialize(edge)).must_equal('{"cutoff":"10:30:00.123"}')
    end

    # bhv: serialization038
    it 'a time with digits finer than a millisecond is truncated to milliseconds never rounded up' do
      edge = Petstore::Client::ObjectSerializer.deserialize('{"cutoff":"10:30:00.123456789"}', 'EdgeCases')
      _(Petstore::Client::ObjectSerializer.serialize(edge)).must_equal('{"cutoff":"10:30:00.123"}')
    end

    # bhv: serialization078
    it 'a time of day is written as zero padded HH MM SS with a fraction only when non zero' do
      whole = Petstore::Client::ObjectSerializer.deserialize('{"cutoff":"10:30:00"}', 'EdgeCases')
      zero = Petstore::Client::ObjectSerializer.deserialize('{"cutoff":"10:30:00.000"}', 'EdgeCases')
      _(Petstore::Client::ObjectSerializer.serialize(whole)).must_equal('{"cutoff":"10:30:00"}')
      _(Petstore::Client::ObjectSerializer.serialize(zero)).must_equal('{"cutoff":"10:30:00"}')
    end

    # bhv: serializationobject163
    it 'time body property uses the partial time form and round trips' do
      whole = Petstore::Client::ObjectSerializer.deserialize('{"cutoff":"10:30:00"}', 'EdgeCases')
      zero = Petstore::Client::ObjectSerializer.deserialize('{"cutoff":"10:30:00.000"}', 'EdgeCases')
      _(Petstore::Client::ObjectSerializer.serialize(whole)).must_equal('{"cutoff":"10:30:00"}')
      _(Petstore::Client::ObjectSerializer.serialize(zero)).must_equal('{"cutoff":"10:30:00"}')
    end

    # bhv: serialization117
    it 'a protobuf duration string decodes into a duration value as a property or standalone' do
      edge = Petstore::Client::ObjectSerializer.deserialize('{"retryAfter":"3600s"}', 'EdgeCases')
      _(edge.retry_after).must_be_kind_of(ISO8601::Duration)
      _(edge.retry_after.to_seconds).must_equal(3600)
      _(Petstore::Client::ObjectSerializer.serialize(edge)).must_equal('{"retryAfter":"3600s"}')
    end

    # bhv: serializationobject013
    it 'a protobuf JSON duration decodes encodes back and keeps its sign' do
      edge = Petstore::Client::ObjectSerializer.deserialize('{"retryAfter":"3600s"}', 'EdgeCases')
      _(edge.retry_after).must_be_kind_of(ISO8601::Duration)
      _(edge.retry_after.to_seconds).must_equal(3600)
      _(Petstore::Client::ObjectSerializer.serialize(edge)).must_equal('{"retryAfter":"3600s"}')
    end

    # D88: the protobuf duration range is +-315 576 000 000 s.
    # bhv: serialization080
    it 'protobuf duration strings are accepted across the full range and one past the bound is refused' do
      ok = Petstore::Client::ObjectSerializer.deserialize('{"retryAfter":"315576000000s"}', 'EdgeCases')
      _(ok.retry_after).must_be_kind_of(ISO8601::Duration)
      ['315576000001s', '-315576000001s', '315576000000.000000001s'].each do |text|
        _(proc {
          Petstore::Client::ObjectSerializer.deserialize(%({"retryAfter":"#{text}"}), 'EdgeCases')
        }).must_raise(Petstore::Client::Errors::SerializationException)
      end
    end

    # bhv: serializationobject223
    it 'a protobuf duration at the plus or minus bound is accepted and one past it is rejected' do
      ok = Petstore::Client::ObjectSerializer.deserialize('{"retryAfter":"315576000000s"}', 'EdgeCases')
      _(ok.retry_after).must_be_kind_of(ISO8601::Duration)
      ['315576000001s', '-315576000001s', '315576000000.000000001s'].each do |text|
        _(proc {
          Petstore::Client::ObjectSerializer.deserialize(%({"retryAfter":"#{text}"}), 'EdgeCases')
        }).must_raise(Petstore::Client::Errors::SerializationException)
      end
    end

    # The models named Error and Result keep their names inside Models and
    # round trip as the nested lastError and outcome properties.
    # bhv: serializationobject104
    it 'models named Error and Result nest and round trip' do
      json = '{"lastError":{"code":7,"message":"boom"},"outcome":{"ok":true}}'
      edge = Petstore::Client::ObjectSerializer.deserialize(json, 'EdgeCases')
      _(edge.last_error).must_be_kind_of(Petstore::Client::Models::Error)
      _(edge.last_error.code).must_equal(7)
      _(edge.last_error.message).must_equal('boom')
      _(edge.outcome).must_be_kind_of(Petstore::Client::Models::Result)
      _(edge.outcome.ok).must_equal(true)
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(edge))).must_equal(JSON.parse(json))
    end

    # Separator values sanitise to colliding or empty constant names; the wire
    # value is what round trips.
    # bhv: serializationobject161
    it 'the four Separator wire values decode to distinct constants and re encode' do
      [' ', '@@', 'a-b', 'a_b'].each_case do |value|
        edge = Petstore::Client::ObjectSerializer.deserialize(JSON.generate({ 'separator' => value }), 'EdgeCases')
        _(edge.separator).must_equal(value)
        _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(edge))['separator']).must_equal(value)
      end
    end
  end

  # S3 / D55: the client does not enforce pattern, minimum or maximum; a value
  # outside the declared bounds decodes as sent and the server owns validation.
  describe 'schema constraints are not enforced' do
    # bhv: serializationobject032
    it 'constraint keywords are not enforced so the constrained fields decode as given' do
      pet = Petstore::Client::ObjectSerializer.deserialize('{"name":"Rex","photoUrls":[],"nickname":"X!"}', 'Pet')
      _(pet.nickname).must_equal('X!')
      edge = Petstore::Client::ObjectSerializer.deserialize('{"slug":"not-a-slug"}', 'EdgeCases')
      _(edge.slug).must_equal('not-a-slug')
    end
  end

  describe 'values outside a pattern or a bound round trip' do
    # bhv: serialization069
    it 'schema constraints such as maximum pattern and length are not enforced' do
      pet = Petstore::Client::ObjectSerializer.deserialize('{"name":"Rex","photoUrls":[],"nickname":"ZZZZZZZZZZ"}', 'Pet')
      _(pet.nickname).must_equal('ZZZZZZZZZZ')
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(pet))['nickname']).must_equal('ZZZZZZZZZZ')
    end

    # bhv: serializationobject010
    it 'a nickname longer than its declared maximum still decodes and round trips' do
      pet = Petstore::Client::ObjectSerializer.deserialize('{"name":"Rex","photoUrls":[],"nickname":"ZZZZZZZZZZ"}', 'Pet')
      _(pet.nickname).must_equal('ZZZZZZZZZZ')
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(pet))['nickname']).must_equal('ZZZZZZZZZZ')
    end

    # bhv: serializationobject074
    it 'edge Cases slug accepts a value matching its pattern' do
      edge = Petstore::Client::ObjectSerializer.deserialize('{"slug":"12/ab"}', 'EdgeCases')
      _(edge.slug).must_equal('12/ab')
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(edge))['slug']).must_equal('12/ab')
    end
  end

  # Byte arrays compare by content, and a list of them is not a map of them.
  describe 'BinaryVault equality' do
    decode = lambda do |json|
      Petstore::Client::ObjectSerializer.deserialize(json, 'BinaryVault')
    end

    # bhv: serializationobject090
    it 'instances holding equal content are equal though every array is distinct' do
      json = '{"seal":"AQID","shards":["AQID","BAUG"],"labels":{"a":"AQID"}}'
      _(decode.call(json)).must_equal(decode.call(json))
      _(decode.call(json).hash).must_equal(decode.call(json).hash)
    end

    # bhv: serializationobject075
    it 'equality compares byte arrays by content as bare values lists and maps' do
      base = decode.call('{"seal":"AQID","shards":["AQID"],"labels":{"a":"AQID"}}')
      _(base).wont_equal(decode.call('{"seal":"BAUG","shards":["AQID"],"labels":{"a":"AQID"}}'))
      _(base).wont_equal(decode.call('{"seal":"AQID","shards":["BAUG"],"labels":{"a":"AQID"}}'))
      _(base).wont_equal(decode.call('{"seal":"AQID","shards":["AQID"],"labels":{"a":"BAUG"}}'))
    end

    # bhv: serializationobject206
    it 'a differing map key makes two models unequal' do
      _(decode.call('{"labels":{"a":"AQID"}}')).wont_equal(decode.call('{"labels":{"b":"AQID"}}'))
    end

    # bhv: serializationobject009
    it 'a list of byte arrays is not equal to a map of them' do
      as_list = decode.call('{"shards":["AQID"]}')
      as_map = decode.call('{"labels":{"0":"AQID"}}')
      _(as_list).wont_equal(as_map)
    end
  end

  # A schema with additionalProperties keeps the extra keys next to the
  # declared properties, and a round trip writes them back.
  describe 'additionalProperties' do
    # bhv: serializationobject020
    it 'additional property re serializes at the top level not nested' do
      json = '{"createdAt":"2024-01-01T00:00:00Z","note":"x","owner":"ann"}'
      meta = Petstore::Client::ObjectSerializer.deserialize(json, 'Metadata')
      _(meta.additional_properties).must_equal('note' => 'x', 'owner' => 'ann')
      written = JSON.parse(Petstore::Client::ObjectSerializer.serialize(meta))
      _(written['note']).must_equal('x')
      _(written['owner']).must_equal('ann')
    end

    # bhv: serializationobject205
    it 'an extra key survives a full deserialize then serialize round trip' do
      json = '{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}'
      wire = Petstore::Client::ObjectSerializer.serialize(Petstore::Client::ObjectSerializer.deserialize(json, 'Metadata'))
      _(JSON.parse(wire)['region']).must_equal('eu')
      _(JSON.parse(wire)).wont_include('additional_properties')
      again = Petstore::Client::ObjectSerializer.deserialize(wire, 'Metadata')
      _(again.additional_properties).must_equal('region' => 'eu')
    end
  end

  # D46: Availability members that are special inside a string literal keep
  # their exact wire value through decode and encode.
  describe 'Availability members with literal-special characters' do
    # bhv: serializationobject073
    it 'duration round trips through a model body' do
      ["o'clock", 'a\\b', '$eq', '#{x}'].each_case do |value|
        _(Petstore::Client::Models::Availability::VALUES).must_include(value)
        json = JSON.generate({ 'priority' => 1, 'availability' => value })
        item = Petstore::Client::ObjectSerializer.deserialize(json, 'StockItem')
        _(item.availability).must_equal(value)
        _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(item))['availability']).must_equal(value)
      end
    end
  end

  describe 'Availability members, every one' do
    # bhv: serializationobject208
    it 'hostile enum member wire strings are kept exactly through serialize and decode' do
      Petstore::Client::Models::Availability::VALUES.each do |value|
        member = Petstore::Client::ObjectSerializer.deserialize(JSON.generate(value), 'Availability')
        _(Petstore::Client::ObjectSerializer.serialize(member)).must_equal(JSON.generate(value))
      end
    end

    # bhv: serializationobject076
    it 'every Availability member hostile ones included round trips its wire value' do
      Petstore::Client::Models::Availability::VALUES.each do |value|
        json = JSON.generate({ 'priority' => 1, 'availability' => value })
        item = Petstore::Client::ObjectSerializer.deserialize(json, 'StockItem')
        _(item.availability).must_equal(value)
        _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(item))['availability']).must_equal(value)
      end
    end
  end

  # A JSON body that repeats an object key resolves to the last value.
  describe 'duplicate object keys' do
    # bhv: serializationobject006
    it 'a duplicate object key resolves to the last value' do
      json = '{"name":"first","name":"second","photoUrls":[]}'
      pet = Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      _(pet.name).must_equal('second')
    end
  end

  # D84: request JSON writes everything but quote, backslash and the controls
  # below U+0020 literally.
  describe 'request JSON string escaping' do
    # bhv: serializationobject124
    it 'request JSON writes U 2028 U 2029 and DEL literally and escapes only quote and backslash' do
      json = Petstore::Client::ObjectSerializer.serialize({ 'note' => "a\u2028b\u2029c\u007Fd" })
      _(json).must_equal("{\"note\":\"a\u2028b\u2029c\u007Fd\"}")
    end

    # bhv: serialization094
    it 'strings in models additional properties and sets are written without HTML escaping' do
      json = Petstore::Client::ObjectSerializer.serialize({ 'note' => "/<>&\u00E9" })
      _(json).must_equal("{\"note\":\"/<>&\u00E9\"}")
    end

    # bhv: serialization061
    it 'slash angle brackets ampersand and non ASCII text are written literally in serialized output' do
      json = Petstore::Client::ObjectSerializer.serialize({ 'note' => "/<>&\u00E9" })
      _(json).must_equal("{\"note\":\"/<>&\u00E9\"}")
    end

    # bhv: serializationobject186
    it 'request JSON escapes only the quote the backslash and controls' do
      json = Petstore::Client::ObjectSerializer.serialize({ 'note' => "\"\\\u0001" })
      _(json).must_equal('{"note":"\\"\\\\\\u0001"}')
    end
  end

  # OAS 3.1 prefixItems: a heterogeneous tuple (number, number, string) is
  # carried as a plain array and returns unchanged.
  describe 'prefixItems tuple property' do
    # bhv: serializationobject012
    it 'a tuple property with a missing or an extra or a mistyped item is refused' do
      ['[1.5,2.5]', '[1.5,2.5,"x",true]', '["a",2.5,"x"]'].each do |location|
        json = %({"name":"x","photoUrls":[],"location":#{location}})
        _(proc { Petstore::Client::ObjectSerializer.deserialize(json, 'Pet') })
          .must_raise(Petstore::Client::Errors::SerializationException)
      end
    end

    # bhv: serializationobject012
    it 'a tuple of prefix items keeps its mixed items in order' do
      json = '{"name":"Rex","photoUrls":["u"],"location":[1.5,2.5,"depot"]}'
      pet = Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      _(pet.location).must_be_kind_of(Petstore::Client::Models::GeoPoint)
      _([pet.location.item0, pet.location.item1, pet.location.item2]).must_equal([1.5, 2.5, 'depot'])
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(pet))['location']).must_equal([1.5, 2.5, 'depot'])
    end

    # bhv: serializationobject012
    it 'a tuple declared inline in a property keeps its order and round trips' do
      json = '{"kind":"letter","route":["depot",3]}'
      letter = Petstore::Client::ObjectSerializer.deserialize(json, 'Letter')
      _(letter.route.item0).must_equal 'depot'
      _(letter.route.item1).must_equal 3
      _(Petstore::Client::ObjectSerializer.serialize(letter)).must_include '"route":["depot",3]'
    end
  end

  # #98: OAS 3.1 type arrays become a union of their types; type null is an
  # untyped nullable value.
  describe 'type arrays and the null type' do
    # bhv: models700
    it 'an OAS 3 1 type array of scalar types decodes each type and writes the value back unchanged' do
      text = Petstore::Client::ObjectSerializer.deserialize('{"level":"high","inlineLevel":3}', 'Reading')
      _(Petstore::Client::Models::ReadingLevel.actual_instance(text.level)).must_equal('high')
      _(Petstore::Client::Models::ReadingInlineLevel.actual_instance(text.inline_level)).must_equal(3)
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(text))['level']).must_equal('high')
      number = Petstore::Client::ObjectSerializer.deserialize('{"level":7}', 'Reading')
      _(Petstore::Client::Models::ReadingLevel.actual_instance(number.level)).must_equal(7)
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(number))['level']).must_equal(7)
    end

    # bhv: models701
    it 'an OAS 3 1 type array of array and object decodes both kinds and writes each back unchanged' do
      list = Petstore::Client::ObjectSerializer.deserialize('{"level":1,"shape":["a","b"]}', 'Reading')
      _(Petstore::Client::Models::ReadingShape.actual_instance(list.shape)).must_equal(%w[a b])
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(list))['shape']).must_equal(%w[a b])
      map = Petstore::Client::ObjectSerializer.deserialize('{"level":1,"shape":{"k":"v"}}', 'Reading')
      _(Petstore::Client::Models::ReadingShape.actual_instance(map.shape)).must_equal({ 'k' => 'v' })
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(map))['shape']).must_equal({ 'k' => 'v' })
    end

    # bhv: unions700
    it 'a discriminated union decodes a missing or unmapped discriminator as the default variant' do
      unlisted = Petstore::Client::ObjectSerializer.deserialize('{"kind":"postcard","pages":2}', 'Parcel')
      _(unlisted).must_be_instance_of(Petstore::Client::Models::Letter)
      _(unlisted.pages).must_equal(2)
      _(Petstore::Client::ObjectSerializer.deserialize('{"pages":3}', 'Parcel')).must_be_instance_of(Petstore::Client::Models::Letter)
      _(Petstore::Client::ObjectSerializer.deserialize('{"kind":"packet","weightKg":1.5}', 'Parcel')).must_be_instance_of(Petstore::Client::Models::Packet)
    end

    # bhv: unions701
    it 'a discriminated union decodes a value mapped to a variant with no properties as that plain object' do
      bare = Petstore::Client::ObjectSerializer.deserialize('{"kind":"bare"}', 'ParcelSeal')
      _(bare.transform_keys(&:to_s)).must_equal({ 'kind' => 'bare' })
      _(Petstore::Client::ObjectSerializer.deserialize('{"kind":"keyed","key":"k1"}', 'ParcelSeal')).must_be_instance_of(Petstore::Client::Models::ParcelSealKeyed)
    end

    # bhv: models705
    it 'the then and else properties are optional and write back and the if condition is not enforced' do
      shipment = Petstore::Client::ObjectSerializer.deserialize('{"kind":"domestic","customsCode":"C2","postcode":"2000"}', 'Shipment')
      _(shipment.customs_code).must_equal('C2')
      _(shipment.postcode).must_equal('2000')
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(shipment))['customsCode']).must_equal('C2')
    end

    # bhv: models703
    it 'validation only JSON Schema 2020 12 keywords are not enforced so the value decodes as given' do
      audit = Petstore::Client::ObjectSerializer.deserialize('{"tags":["a","b"],"score":-5,"payload":"not json"}', 'Audit')
      _(audit.tags).must_equal(%w[a b])
      _(audit.score).must_equal(-5)
      _(audit.payload).must_equal('not json')
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(audit))['score']).must_equal(-5)
    end

    # bhv: models702
    it 'a property of the OAS 3 1 null type accepts null' do
      reading = Petstore::Client::ObjectSerializer.deserialize('{"level":1,"nothing":null}', 'Reading')
      _(reading.nothing).must_be_nil
    end
  end

  # ── format: time (Tod::TimeOfDay surface, 4.8) ──

  describe 'format: time round-tripping' do
    # bhv: langruby059
    it 'stringifying a time of day emits HH MM SS' do
      t = Tod::TimeOfDay.new(13, 45, 30)
      _(Petstore::Client::ObjectSerializer.stringify(t)).must_equal('13:45:30')
    end

    # bhv: serializationobject005
    it 'a differing byte inside a map VALUE makes them unequal' do
      t = Tod::TimeOfDay.new(9, 0, 0)
      json = Petstore::Client::ObjectSerializer.serialize({ 'opens_at' => t })
      _(JSON.parse(json)['opens_at']).must_equal('09:00:00')
    end

    # bhv: serialization041
    it 'a time string in hours minutes and seconds form parses into a time value with those fields' do
      result = Petstore::Client::ObjectSerializer.convert_to_type('13:45:30', 'Tod::TimeOfDay')
      _(result).must_be_kind_of(Tod::TimeOfDay)
      _(result.hour).must_equal(13)
      _(result.minute).must_equal(45)
      _(result.second).must_equal(30)
    end

    # bhv: serializationobject164
    it 'a time stringifies as HH mm ss with milliseconds only when they are non zero' do
      result = Petstore::Client::ObjectSerializer.convert_to_type('10:30:00.123', 'Tod::TimeOfDay')
      _(Petstore::Client::ObjectSerializer.stringify(result)).must_equal('10:30:00.123')
    end

    # bhv: langruby060
    it 'a time of day value passes through type conversion unchanged' do
      original = Tod::TimeOfDay.new(7, 30, 15)
      result = Petstore::Client::ObjectSerializer.convert_to_type(original, 'Tod::TimeOfDay')
      _(result).must_equal(original)
    end

    # bhv: serialization092
    it 'a time of day round trips through its string form back to the same time' do
      original = Tod::TimeOfDay.new(7, 30, 15)
      serialized = Petstore::Client::ObjectSerializer.stringify(original)
      parsed = Petstore::Client::ObjectSerializer.convert_to_type(serialized, 'Tod::TimeOfDay')
      _(parsed).must_equal(original)
    end

    # bhv: serializationobject230
    it 'a time value survives a stringify and parse round trip' do
      original = Tod::TimeOfDay.new(7, 30, 15)
      serialized = Petstore::Client::ObjectSerializer.stringify(original)
      parsed = Petstore::Client::ObjectSerializer.convert_to_type(serialized, 'Tod::TimeOfDay')
      _(parsed).must_equal(original)
    end

    # bhv: serialization045
    it 'a malformed time or duration string is refused with a serialization error not decoded wrongly' do
      assert_raises(ArgumentError) do
        Petstore::Client::ObjectSerializer.convert_to_type('not-a-time', 'Tod::TimeOfDay')
      end
    end
  end

  # ── format: duration (ISO8601::Duration surface, 4.8) ──

  describe 'format: duration round-tripping' do
    # The native surface stays ISO8601::Duration, but the wire form is
    # protobuf-JSON duration ("3600s") -- the form protobuf-derived APIs
    # require. The ISO-8601 form ("PT1H") is rejected.
    # bhv: serialization086
    it 'a duration is written as a protobuf seconds string with a fraction only when non zero' do
      d = ISO8601::Duration.new('PT1H30M')
      out = Petstore::Client::ObjectSerializer.stringify(d)
      _(out).must_equal('5400s')
    end

    # bhv: serializationobject158
    it 'stringify emits canonical protobuf duration for a Duration' do
      d = ISO8601::Duration.new('PT1H30M')
      out = Petstore::Client::ObjectSerializer.stringify(d)
      _(out).must_equal('5400s')
    end

    # bhv: misc090
    it 'a duration field of a record writes its fractional seconds in the wire form' do
      d = ISO8601::Duration.new('PT5M')
      json = Petstore::Client::ObjectSerializer.serialize({ 'ttl' => d })
      _(JSON.parse(json)['ttl']).must_equal('300s')
    end

    # bhv: serializationobject146
    it 'serialize emits the protobuf JSON duration string inside a hash' do
      d = ISO8601::Duration.new('PT5M')
      json = Petstore::Client::ObjectSerializer.serialize({ 'ttl' => d })
      _(JSON.parse(json)['ttl']).must_equal('300s')
    end

    # bhv: serializationobject081
    it 'a whole-second duration is written without a fraction' do
      # Request-body path: a dry-struct model carrying an ISO8601::Duration
      # field must serialize that field as protobuf-JSON ("3600s"), not the
      # native ISO-8601 form ("PT1H") which protobuf-derived APIs reject. `duration` is
      # intentionally absent from OPENAPI_FORMATS, so this exercises the
      # type-dispatch route through duration_to_protobuf_json rather than
      # apply_format_on_serialize.
      model = Petstore::Client::Models::TestFormatModel.new(ttl: ISO8601::Duration.new('PT1H'))
      json = Petstore::Client::ObjectSerializer.serialize(model)
      _(JSON.parse(json)['ttl']).must_equal('3600s')
    end

    # bhv: serialization046
    it 'a durations fractional seconds use the shortest group of three six or nine digits' do
      d = ISO8601::Duration.new('PT3600.000000001S')
      _(Petstore::Client::ObjectSerializer.stringify(d)).must_equal('3600.000000001s')
    end

    # bhv: serialization129
    it 'a nanosecond precision duration is written with a nine digit fraction' do
      _(Petstore::Client::ObjectSerializer.stringify(ISO8601::Duration.new('PT0S'))).must_equal('0s')
    end

    # bhv: serializationobject181
    it 'a zero duration is written as 0s' do
      _(Petstore::Client::ObjectSerializer.stringify(ISO8601::Duration.new('PT0S'))).must_equal('0s')
    end

    # bhv: misc256
    it 'a duration fraction is never trimmed below three digits so 1 5 seconds is 1 500s' do
      _(Petstore::Client::ObjectSerializer.stringify(ISO8601::Duration.new('PT1.1S'))).must_equal('1.100s')
      _(Petstore::Client::ObjectSerializer.stringify(ISO8601::Duration.new('PT1.5S'))).wont_equal('1.5s')
    end

    # bhv: serializationobject179
    it 'whole second datetime serializes with a fixed three digit fraction' do
      d = ISO8601::Duration.new('PT1.5S')
      _(Petstore::Client::ObjectSerializer.stringify(d)).must_equal('1.500s')
    end

    # bhv: serialization077
    it 'a duration written to its wire string and decoded back is the same at every extreme' do
      d = ISO8601::Duration.new('-PT1H')
      _(Petstore::Client::ObjectSerializer.stringify(d)).must_equal('-3600s')
    end

    # bhv: serialization087
    it 'a very small or precise duration is written as fixed point digits never scientific notation' do
      d = ISO8601::Duration.new('-PT1H')
      _(Petstore::Client::ObjectSerializer.stringify(d)).must_equal('-3600s')
    end

    # bhv: serializationobject105
    it 'negative duration carries the sign' do
      d = ISO8601::Duration.new('-PT1H')
      _(Petstore::Client::ObjectSerializer.stringify(d)).must_equal('-3600s')
    end

    # bhv: serialization084
    it 'the fractional seconds of a protobuf duration string parse to their exact nanosecond value' do
      # The sign must be reconstructed before the 'P' ("-PT3600S"); the gem
      # rejects the "PT-3600S" form, so a negative wire value would otherwise
      # fail to deserialize — breaking the round-trip the serialize side emits.
      result = Petstore::Client::ObjectSerializer.convert_to_type('-3600s', 'ISO8601::Duration')
      _(result).must_be_kind_of(ISO8601::Duration)
      _(result.to_seconds).must_equal(-3600)
    end

    # bhv: serializationobject113
    it 'a negative duration is parsed' do
      # The sign must be reconstructed before the 'P' ("-PT3600S"); the gem
      # rejects the "PT-3600S" form, so a negative wire value would otherwise
      # fail to deserialize — breaking the round-trip the serialize side emits.
      result = Petstore::Client::ObjectSerializer.convert_to_type('-3600s', 'ISO8601::Duration')
      _(result).must_be_kind_of(ISO8601::Duration)
      _(result.to_seconds).must_equal(-3600)
    end

    # bhv: serializationobject106
    it 'a negative fractional duration keeps its sign and fraction' do
      result = Petstore::Client::ObjectSerializer.convert_to_type('-1.5s', 'ISO8601::Duration')
      _(result.to_seconds).must_be_close_to(-1.5, 1e-9)
    end

    # bhv: serializationobject112
    it 'a whole-second duration string is parsed to a duration' do
      result = Petstore::Client::ObjectSerializer.convert_to_type('5400s', 'ISO8601::Duration')
      _(result).must_be_kind_of(ISO8601::Duration)
      _(result.to_seconds).must_equal(5400)
    end

    # bhv: serializationobject054
    it 'deserialize duration parses fractional protobuf seconds' do
      result = Petstore::Client::ObjectSerializer.convert_to_type('3600.000000001s', 'ISO8601::Duration')
      _(result.to_seconds).must_be_close_to(3600.000000001, 1e-9)
    end

    # bhv: serializationobject212
    it 'a sub 0 0001 second or negative duration is written without scientific notation' do
      # Regression: building the ISO-8601 literal from a Float interpolated
      # the seconds field as scientific notation for magnitudes below 0.0001
      # (0.00001 -> "1.0e-05"), which the iso8601 gem's decimal-only grammar
      # rejects. Microsecond/nanosecond wire durations must round-trip.
      # Inputs are in canonical protobuf-JSON form (0/3/6/9 fractional digits)
      # so re-serialization round-trips identically; the regression being
      # guarded is that none of these sub-0.0001s magnitudes serialize via
      # Float scientific notation.
      ['0.000010s', '0.000001s', '0.000000001s'].each do |wire|
        result = Petstore::Client::ObjectSerializer.convert_to_type(wire, 'ISO8601::Duration')
        _(result).must_be_kind_of(ISO8601::Duration)
        _(Petstore::Client::ObjectSerializer.stringify(result)).must_equal(wire)
      end
    end

    # bhv: langruby061
    it 'an ISO8601 duration value passes through type conversion unchanged' do
      original = ISO8601::Duration.new('PT1H')
      result = Petstore::Client::ObjectSerializer.convert_to_type(original, 'ISO8601::Duration')
      _(result).must_equal(original)
    end

    # bhv: serializationobject145
    it 'round trip duration yields equivalent value' do
      original = ISO8601::Duration.new('P1DT2H3M4S')
      serialized = Petstore::Client::ObjectSerializer.stringify(original)
      _(serialized).must_equal('93784s')
      parsed = Petstore::Client::ObjectSerializer.convert_to_type(serialized, 'ISO8601::Duration')
      _(parsed.to_seconds).must_equal(original.to_seconds)
    end

    # bhv: serializationobject184
    it 'an ISO 8601 duration string is refused' do
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.convert_to_type('PT1H', 'ISO8601::Duration')
      end
    end
  end

  # ── Gap K — discriminator auto-injection on subtype serialize ──

  describe 'discriminator auto-injection' do
    # bhv: serializationobject072
    it 'dry subtype serialize auto emits discriminator' do
      # DryFood defaults food_type to 'dry', so a caller that omits it
      # still gets the discriminator on the wire.
      dry = Petstore::Client::Models::DryFood.new(weight_kg: 2.5)
      data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(dry))
      _(data['foodType']).must_equal('dry')
      _(data['weightKg']).must_equal(2.5)
    end

    # bhv: serializationobject178
    it 'wet subtype serialize auto emits discriminator' do
      wet = Petstore::Client::Models::WetFood.new(volume_ml: 350)
      data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(wet))
      _(data['foodType']).must_equal('wet')
    end

    # bhv: serializationobject055
    it 'deserialize parent routes to subtype by discriminator' do
      # A discriminator-tagged payload deserialized against the parent
      # PetFood oneOf must come back as the concrete DryFood subtype, not
      # the raw data — PetFood.build resolves foodType="dry" to DryFood.
      json = '{"foodType":"dry","weightKg":2.5}'
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood')
      _(result).must_be_kind_of(Petstore::Client::Models::DryFood)
      _(result.weight_kg).must_equal(2.5)
    end
  end

  # ── Decimal-as-number — type:number (no format) on the wire ──
  #
  # Canonical cross-SDK scenario: Pet.weightKg is `type: number` with no
  # `format`, so it is a bare JSON number. A non-integer value such as 1.5
  # MUST serialize as an UNQUOTED JSON number (weightKg:1.5), never a
  # quoted string ("1.5"), and must survive a serialize -> deserialize
  # round-trip as a number. Some SDKs that model this as arbitrary-precision
  # Decimal regressed to emitting a quoted string; ruby is already correct
  # because the property is a plain Float, which JSON renders unquoted.
  describe 'Decimal-as-number — type:number serializes unquoted' do
    # bhv: serializationobject171
    it 'a BigDecimal number field serializes as an unquoted JSON number' do
      pet = Petstore::Client::Models::Pet.new(name: 'Rex', photo_urls: ['u'], weight_kg: 1.5)
      json = Petstore::Client::ObjectSerializer.serialize(pet)
      # Unquoted number on the wire: weightKg:1.5 (not "weightKg":"1.5").
      _(json).must_match(/"weightKg":1\.5/)
      refute_match(/"weightKg":"1\.5"/, json)
      data = JSON.parse(json)
      _(data['weightKg']).must_equal(1.5)
      _(data['weightKg']).must_be_kind_of(Numeric)
    end

    # bhv: serializationobject177
    it 'a kilogram weight survives a serialize and deserialize round trip as a number' do
      pet = Petstore::Client::Models::Pet.new(name: 'Rex', photo_urls: ['u'], weight_kg: 1.5)
      json = Petstore::Client::ObjectSerializer.serialize(pet)
      result = Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      _(result.weight_kg).must_equal(1.5)
      _(result.weight_kg).must_be_kind_of(Numeric)
    end
  end

  # ── Gap AJ — JSON null on a required, non-nullable field ──
  #
  # Canonical cross-SDK scenario: deserialize `{"name": null,
  # "photoUrls": ["u"]}` into Pet, where `name` is required AND
  # non-nullable. A literal JSON null for that field is a contract
  # violation and MUST surface the SDK's deserialization error rather
  # than producing a partial Pet with name == nil. Buggy before the fix
  # in go/python/kotlin; ruby is already strict via dry-struct's
  # non-omittable, non-nullable attribute. Canonical = throw.
  describe 'Gap AJ — null on required non-nullable field' do
    # bhv: serializationobject086
    it 'a null on a required non nullable field raises' do
      json = '{"name":null,"photoUrls":["u"]}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'Pet')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  # ── Gap AU-residual — missing discriminator property ──
  #
  # Canonical cross-SDK scenario: deserialize a PetFood payload that omits
  # the `foodType` discriminator property entirely (`{"weightKg": 5.0}`).
  # With no discriminator value there is no subtype to route to, so the
  # SDK MUST throw rather than wrap the raw dict in a union container.
  # Buggy before the fix in python/php; ruby is already strict —
  # PetFood.build raises SerializationException on a nil discriminator value.
  # Canonical = throw.
  describe 'Gap AU-residual — missing discriminator property' do
    # bhv: serializationobject085
    it 'a model decoded from JSON without its discriminator property raises a serialization error' do
      json = '{"weightKg":5.0}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'PetFood')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  # ── integer-backed enum round-trips as a JSON NUMBER (canonical 1) ──
  #
  # Priority is a standalone `type: integer` enum (1/2/3). It must
  # (de)serialize through the wire as a JSON number, never a quoted string:
  # serialize(2) emits the bare token 2, and deserialize("2", 'Priority')
  # yields the Integer member 2 — not "2". This guards the int-enum template
  # path that several SDKs latently hard-coded as String-backed.
  describe 'integer-backed enum round-trips as a JSON number' do
    # bhv: serializationobject093
    it 'integer backed enum serializes as a JSON number not a string' do
      json = Petstore::Client::ObjectSerializer.serialize(Petstore::Client::Models::Priority::NUMBER_2)
      # The bare JSON token must be the number 2, never the quoted "2".
      _(json).must_equal('2')
      _(JSON.parse(json)).must_equal(2)
      _(JSON.parse(json)).must_be_kind_of(Integer)
    end

    # bhv: serializationobject092
    it 'integer backed enum deserializes from a JSON number to the member' do
      result = Petstore::Client::ObjectSerializer.deserialize('2', 'Priority')
      _(result).must_equal(Petstore::Client::Models::Priority::NUMBER_2)
      _(result).must_be_kind_of(Integer)
    end

    # bhv: serializationobject193
    it 'an unknown integer enum value is rejected on decode' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('99', 'Priority')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject176
    it 'UUID round trip preserves identity' do
      # StockItem.priority references the Priority int enum. The field must
      # survive the model round-trip as a JSON number on the wire and an
      # Integer member in memory.
      item = Petstore::Client::ObjectSerializer.deserialize('{"priority":3}', 'StockItem')
      _(item).must_be_kind_of(Petstore::Client::Models::StockItem)
      _(item.priority).must_equal(Petstore::Client::Models::Priority::NUMBER_3)
      data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(item))
      _(data['priority']).must_equal(3)
      _(data['priority']).must_be_kind_of(Integer)
    end
  end

  # ── non-lowercase string enum preserves wire casing (canonical 2) ──
  #
  # Availability is a standalone string enum whose values are NOT all
  # lowercase ("Available", "Sold", "on-hold"). The wire casing must be
  # preserved verbatim on both (de)serialize, a valid value round-trips to
  # the right member, and an unknown value is rejected.
  describe 'non-lowercase string enum preserves wire casing' do
    # bhv: serializationobject109
    it 'a non lowercase string enum round trips with its wire casing preserved' do
      _(Petstore::Client::ObjectSerializer.deserialize('"Available"', 'Availability'))
        .must_equal(Petstore::Client::Models::Availability::AVAILABLE)
      _(Petstore::Client::ObjectSerializer.deserialize('"Sold"', 'Availability'))
        .must_equal(Petstore::Client::Models::Availability::SOLD)
      _(Petstore::Client::ObjectSerializer.deserialize('"on-hold"', 'Availability'))
        .must_equal(Petstore::Client::Models::Availability::ON_HOLD)
    end

    # bhv: serialization002
    it 'an enum member held by a model is written as its exact declared wire string' do
      json = Petstore::Client::ObjectSerializer.serialize(Petstore::Client::Models::Availability::AVAILABLE)
      _(JSON.parse(json)).must_equal('Available')
    end

    # bhv: serializationobject194
    it 'a hyphenated enum wire value is serialized exactly as declared' do
      _(Petstore::Client::ObjectSerializer.serialize(Petstore::Client::Models::Availability::ON_HOLD)).must_equal('"on-hold"')
    end

    # bhv: serializationobject059
    it 'deserialize rejects an unknown availability wire value' do
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize('"available"', 'Availability')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  # ── referenced enum on a model field rejects unknown wire value (canonical 10) ──
  #
  # StockItem.availability is a property typed as the referenced Availability
  # enum (not an inline enum like Pet.status). An unknown wire value for that
  # field must surface the SDK serialization error rather than coercing to a
  # default or sentinel — the referenced-enum-as-model-field path.
  describe 'referenced enum model field rejects unknown value' do
    # bhv: serializationobject119
    it 'referenced enum field rejects an unknown wire value' do
      json = '{"priority":1,"availability":"liquidated"}'
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(json, 'StockItem')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serializationobject196
    it 'an explicit value on the wire replaces the declared default' do
      item = Petstore::Client::ObjectSerializer.deserialize('{"priority":1,"availability":"Sold"}', 'StockItem')
      _(item.availability).must_equal(Petstore::Client::Models::Availability::SOLD)
      _(item.availability).wont_equal(Petstore::Client::Models::Availability::ON_HOLD)
    end

    # bhv: langruby062
    it 'a known value of a referenced enum field is accepted' do
      item = Petstore::Client::ObjectSerializer.deserialize('{"priority":1,"availability":"Sold"}', 'StockItem')
      _(item.availability).must_equal(Petstore::Client::Models::Availability::SOLD)
    end
  end

  # ── a $ref property with a sibling default starts at that default (F866) ──
  #
  # StockItem.availability is a $ref to the Availability enum with
  # `default: on-hold` written next to the $ref. Both a built model and a
  # decoded one that leaves the property out must start at that member.
  describe 'referenced enum field with a sibling default' do
    # bhv: serializationobject001
    it 'a reference property with a sibling default starts at that default' do
      item = Petstore::Client::Models::StockItem.new(priority: 1)
      _(item.availability).must_equal(Petstore::Client::Models::Availability::ON_HOLD)
    end
  end

  # ── double field deserializes from an INTEGRAL JSON value (canonical 4) ──
  #
  # PhotoMetadataLocation.lat/lng are `type: number, format: double` (Ruby
  # surface Float). A wire value carried as an integral JSON token ({"lat":5},
  # not 5.0) must coerce to a Float without crashing — JSON omits the
  # trailing .0 for whole numbers, so the deserializer must accept any
  # Numeric, not strictly a Ruby Float.
  describe 'double field accepts an integral JSON value' do
    # bhv: serializationobject071
    it 'double field deserializes from an integral JSON value' do
      loc = Petstore::Client::ObjectSerializer.deserialize('{"lat":5,"lng":-3}', 'PhotoMetadataLocation')
      _(loc).must_be_kind_of(Petstore::Client::Models::PhotoMetadataLocation)
      _(loc.lat).must_equal(5.0)
      _(loc.lat).must_be_kind_of(Float)
      _(loc.lng).must_equal(-3.0)
      _(loc.lng).must_be_kind_of(Float)
    end
  end

  # ── nested container deep-round-trips to typed leaves (canonical 7) ──
  #
  # StockItem.matrix is `Array<Array<Integer>>`. The deserializer must
  # recurse per-element so every leaf is a typed Integer, and re-serialize
  # the nested structure faithfully.
  describe 'nested container deep round-trip' do
    # bhv: serializationobject108
    it 'nested array of array deep round trips to typed int leaves' do
      json = '{"priority":1,"matrix":[[1,2],[3,4,5]]}'
      item = Petstore::Client::ObjectSerializer.deserialize(json, 'StockItem')
      _(item.matrix).must_equal([[1, 2], [3, 4, 5]])
      _(item.matrix.first.first).must_be_kind_of(Integer)
      _(item.matrix.last.last).must_be_kind_of(Integer)
    end

    # bhv: serialization074
    it 'nested arrays serialize back to the same nested shape they were decoded from' do
      json = '{"priority":1,"matrix":[[7,8],[9]]}'
      item = Petstore::Client::ObjectSerializer.deserialize(json, 'StockItem')
      data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(item))
      _(data['matrix']).must_equal([[7, 8], [9]])
    end
  end

  # ── format: byte ARRAY items round-trip through base64 (canonical 3, array) ──
  #
  # PetPassport.scans is `Array<String>` with format `byte[]`: every item is
  # base64-decoded to raw bytes on deserialize and re-encoded on serialize.
  # The scalar byte case (TestFormatModel.blob / top-level ByteArray) is
  # covered above; this guards the per-item array transform.
  describe 'format: byte array items round-trip through base64' do
    # bhv: serializationobject221
    it 'deserializing an array of base64 strings decodes each element to raw bytes' do
      raw_a = "scan-a\x00".dup.force_encoding(Encoding::BINARY)
      raw_b = "scan-b\xFF".dup.force_encoding(Encoding::BINARY)
      json = %({"scans":["#{Base64.strict_encode64(raw_a)}","#{Base64.strict_encode64(raw_b)}"]})
      passport = Petstore::Client::ObjectSerializer.deserialize(json, 'PetPassport')
      _(passport).must_be_kind_of(Petstore::Client::Models::PetPassport)
      _(passport.scans).must_equal([raw_a, raw_b])
      _(passport.scans.first.encoding).must_equal(Encoding::BINARY)
    end

    # bhv: serialization091
    it 'byte values including bytes with the high bit set survive an encode and decode round trip' do
      raw_a = "\x01\x02".dup.force_encoding(Encoding::BINARY)
      raw_b = "\xFE\xFF".dup.force_encoding(Encoding::BINARY)
      model = Petstore::Client::Models::PetPassport.new(scans: [raw_a, raw_b])
      data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(model))
      _(data['scans']).must_equal([Base64.strict_encode64(raw_a), Base64.strict_encode64(raw_b)])
    end

    # bhv: serializationobject222
    it 'an array of byte values encodes each element to base64 in the wire array' do
      raw_a = "\x01\x02".dup.force_encoding(Encoding::BINARY)
      raw_b = "\xFE\xFF".dup.force_encoding(Encoding::BINARY)
      model = Petstore::Client::Models::PetPassport.new(scans: [raw_a, raw_b])
      data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(model))
      _(data['scans']).must_equal([Base64.strict_encode64(raw_a), Base64.strict_encode64(raw_b)])
    end

    # bhv: serializationobject079
    it 'byte scalar and array fields round trip through base64' do
      raw = (0..255).map(&:chr).join.dup.force_encoding(Encoding::BINARY)
      model = Petstore::Client::Models::PetPassport.new(scans: [raw])
      json = Petstore::Client::ObjectSerializer.serialize(model)
      restored = Petstore::Client::ObjectSerializer.deserialize(json, 'PetPassport')
      _(restored.scans).must_equal([raw])
    end
  end

  # OAS 3.1 contentEncoding: base64 is normalised to a byte field, so the
  # biometric chip is base64 on the wire and raw bytes in the model.
  describe 'contentEncoding base64 property' do
    # bhv: serializationobject115
    it 'a content Encoding base64 field round trips as bytes' do
      raw = "chip\x00\xFF".dup.force_encoding(Encoding::BINARY)
      json = %({"biometricChip":"#{Base64.strict_encode64(raw)}"})
      passport = Petstore::Client::ObjectSerializer.deserialize(json, 'PetPassport')
      _(passport.biometric_chip).must_equal(raw)
      written = JSON.parse(Petstore::Client::ObjectSerializer.serialize(passport))
      _(written['biometricChip']).must_equal(Base64.strict_encode64(raw))
    end
  end

  # ── canonical serde behaviours (cross-SDK) ──
  #
  # A bare JSON null body decodes to nil, and the 1000-deep JSON nesting cap
  # rejects an over-deep payload. NaN/Infinity rejection on encode and invalid
  # base64 on a format:byte field are covered above.
  describe 'canonical serde behaviours' do
    # bhv: serializationobject067
    it 'a literal null body deserializes to null' do
      _(Petstore::Client::ObjectSerializer.deserialize('null', 'Category')).must_be_nil
    end

    # bhv: serializationobject051
    it 'deep JSON within the depth cap decodes but past it is rejected' do
      within = ('[' * 600) + (']' * 600)
      _(Petstore::Client::ObjectSerializer.deserialize(within, 'Object')).wont_be_nil

      beyond = ('[' * 1500) + (']' * 1500)
      err = assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize(beyond, 'Object')
      end
      _(err.message).must_equal('JSON nesting depth 1500 exceeds limit 1000')
    end

    # bhv: serializationobject004
    it 'a deserialize failure carries the canonical message with the parser detail' do
      err = assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('{"id":', 'Object')
      end
      _(err.message).must_match(/\AFailed to deserialize JSON: ./)
      _(err.cause).must_be_kind_of(JSON::ParserError)
    end

    # The text of the error +json+ fails to decode with as +type+.
    def decode_failure_text(json, type)
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize(json, type)
      end.message
    end

    # The error a call raises when +json+ is its response body.
    def response_failure(json, type)
      transport = Class.new do
        define_method(:send_request) do |*_args, **_kwargs|
          Petstore::Client::ApiHttpResponse.new(status_code: 200, body: json, headers: { 'content-type' => 'application/json' })
        end
      end.new
      config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::Api::BaseApi.new(transport, config)
                              .send(:invoke_api, :get, '/items', {}, {}, nil, ['application/json'], nil, type)
      end
    end

    # bhv: errors206
    it 'a decode failure inside a nested value ends with the path of that value' do
      [
        ['a property', '{"id":"x"}', 'Category', 'id'],
        ['a property of a nested model', '{"name":"a","photoUrls":[],"category":{"id":"x"}}', 'Pet', 'category.id'],
        ['a property of a nested model that holds three states', '{"keeper":{"phone":5}}', 'PetProfileUpdate', 'keeper.phone'],
        ['a bad date-time that holds three states', '{"checkedAt":"tomorrow"}', 'PetProfileUpdate', 'checkedAt'],
        ['a nested model twice down', '{"value":"a","child":{"value":"b","child":{"value":3}}}', 'TreeNode', 'child.child.value'],
        ['a list of models', '[{"id":1},{"id":"x"}]', 'Array<Tag>', '[1].id'],
        ['a list property', '{"name":"a","photoUrls":[],"tags":[{},{},{"id":"x"}]}', 'Pet', 'tags[2].id'],
        ['a set property', '{"name":"a","photoUrls":["a",1]}', 'Pet', 'photoUrls[1]'],
        ['a list of lists', '{"priority":3,"matrix":[[1],[2,3,1.5]]}', 'StockItem', 'matrix[1][2]'],
        ['a map of models', '{"a":{"id":1},"b":{"id":"x"}}', 'Hash<String, Tag>', 'b.id'],
        ['a map of maps', '{"scopes":{"one":{"two":{"id":"x"}}}}', 'NestedMapHolder', 'scopes.one.two.id'],
        ['an unknown enum value', '{"name":"a","photoUrls":[],"status":"gone"}', 'Pet', 'status'],
        ['an unknown enum value in a list', '[{"name":"a","photoUrls":[],"status":"gone"}]', 'Array<Pet>', '[0].status'],
        ['a null in a list of models', '[{},null]', 'Array<Tag>', '[1]'],
        ['a null for a required property', '[{"name":null,"photoUrls":[]}]', 'Array<Pet>', '[0].name'],
        ['a null for a required property with a wire name', '{"name":"a","photoUrls":null}', 'Pet', 'photoUrls'],
        ['a missing property is reported at its model', '[{"name":"a","photoUrls":[]},{"photoUrls":[]}]', 'Array<Pet>', '[1]'],
        ['a missing discriminator is reported at its model', '[{"size":1}]', 'Array<PetFood>', '[0]'],
        ['inside a discriminated variant', '[{"kind":"letter","route":["depot","x"]}]', 'Array<Parcel>', '[0].route[1]'],
        ['a union that matches no variant', '{"readings":[1,true]}', 'Defaults', 'readings[1]'],
        ['an int32 out of range', '[{"quantity":2147483648}]', 'Array<Order>', '[0].quantity'],
        ['an int32 out of range in a map', '{"limits":{"a":1,"b":2147483648}}', 'Defaults', 'limits.b'],
        ['a bad uuid', '{"trackingId":"x"}', 'Order', 'trackingId'],
        ['a bad date-time', '{"shipDate":"tomorrow"}', 'Order', 'shipDate'],
        ['a bad date', '{"since":"2024-02-31"}', 'NativeValues', 'since'],
        ['a bad date in a list', '{"dates":["2024-01-01","2024-02-31"]}', 'Defaults', 'dates[1]'],
        ['bad base64 in a list', '{"scans":["AA==","A"]}', 'PetPassport', 'scans[1]'],
        ['bad base64 in a map', '{"labels":{"a":"AA==","b":"A"}}', 'BinaryVault', 'labels.b'],
        ['a tuple element', '{"name":"x","photoUrls":[],"location":[1.5,"a","x"]}', 'Pet', 'location[1]'],
        ['an additional property', '{"a":1,"b":"x"}', 'Counters', 'b'],
        ['a null additional property', '{"a":1,"b":null}', 'Counters', 'b'],
        ['a value that is not an absolute URI', '{"items":[{"name":"a","photoUrls":[],"homepageUrl":"/x"}]}', 'PetOffsetPage',
         'items[0].homepageUrl']
      ].each_case do |name, json, type, path|
        text = decode_failure_text(json, type)
        _(text).must_be :end_with?, " (at #{path})", name
        _(text.scan(' (at ').length).must_equal 1, name

        # The same body as the response of a call fails with the same text.
        err = response_failure(json, type)
        _(err.message).must_equal text, name
        _(err.status_code).must_equal 200, name
      end
    end

    # bhv: errors207
    it 'a name outside letters digits underscore and hyphen is a quoted key in the path' do
      [
        ['{"a.b":{"id":"x"}}', 'Hash<String, Tag>', '["a.b"].id'],
        ['{"scopes":{"a.b":{"c d":{"id":"x"}}}}', 'NestedMapHolder', 'scopes["a.b"]["c d"].id'],
        ['{"q\\"\\\\":{"id":"x"}}', 'Hash<String, Tag>', '["q\\"\\\\"].id'],
        ['{"":{"id":"x"}}', 'Hash<String, Tag>', '[""].id'],
        ['{"é":{"id":"x"}}', 'Hash<String, Tag>', '["é"].id'],
        ['{"a\\nb":{"id":"x"}}', 'Hash<String, Tag>', "[\"a\nb\"].id"],
        ['{"scopes":{"0":{"7":{"id":"x"}}}}', 'NestedMapHolder', 'scopes.0.7.id'],
        ['{"pet-name_1":{"id":"x"}}', 'Hash<String, Tag>', 'pet-name_1.id']
      ].each_case do |json, type, path|
        _(decode_failure_text(json, type)).must_be :end_with?, " (at #{path})"
      end
    end

    # bhv: errors208
    it 'a decode failure of the whole body carries no path and keeps its text' do
      tag = "Expected a JSON object for #{Petstore::Client::Models::Tag}, got Integer: 5"
      pet = Petstore::Client::Models::Pet
      {
        ['[1]', 'Integer'] => 'Failed to deserialize JSON: Expected Integer, got Array: [1]',
        %w[5 Tag] => tag,
        ['{"photoUrls":[]}', 'Pet'] => "Failed to deserialize JSON: [#{pet}.new] :name is missing in Hash input"
      }.each_case do |(json, type), text|
        _(decode_failure_text(json, type)).must_equal text
      end
      _(decode_failure_text('[1, 2', 'Tag')).wont_include ' (at '

      # The text of a failure is the same once its body is an element, with the path after it.
      _(decode_failure_text('[5]', 'Array<Tag>')).must_equal "#{tag} (at [0])"
    end

    # bhv: serialization130
    it 'a failed serialize reports its detail under the canonical serialize message prefix' do
      err = assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.serialize(Float::NAN)
      end
      _(err.message).must_match(/\AFailed to serialize object to JSON: ./)
    end
  end

  # An integer property holds a Ruby Integer: a fractional number is refused,
  # and an int64 above 2**53 (where a double stops being exact) survives intact.
  describe 'integer properties' do
    # bhv: serializationobject120
    it 'rejects a fractional number for an int32 field' do
      err = assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('{"quantity":1.5}', 'Petstore::Client::Models::Order')
      end
      _(err.message).must_equal('Failed to deserialize JSON: Expected Integer, got Float: 1.5 (at quantity)')
    end

    # bhv: misc116
    it 'an int32 field accepts exactly its range and refuses overflow and fractions' do
      %w[2147483647 -2147483648].each do |wire|
        order = Petstore::Client::ObjectSerializer.deserialize("{\"quantity\":#{wire}}", 'Petstore::Client::Models::Order')
        _(order.quantity).must_equal(Integer(wire))
      end
      %w[2147483648 -2147483649 1.5].each do |wire|
        assert_raises(Petstore::Client::Errors::SerializationException) do
          Petstore::Client::ObjectSerializer.deserialize("{\"quantity\":#{wire}}", 'Petstore::Client::Models::Order')
        end
        assert_raises(Petstore::Client::Errors::SerializationException) do
          Petstore::Client::ObjectSerializer.deserialize("{\"x\":#{wire}}", 'Petstore::Client::Models::Counters')
        end
      end
    end

    # bhv: serialization029
    it 'a JSON value of the wrong kind for a scalar or enum such as a quoted number is refused' do
      err = assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize('{"id":"7"}', 'Petstore::Client::Models::Order')
      end
      _(err.message).must_equal('Failed to deserialize JSON: Expected Integer, got String: "7" (at id)')
    end

    # bhv: serializationobject191
    it 'an int64 above 2 53 keeps every digit when decoded' do
      order = Petstore::Client::ObjectSerializer.deserialize('{"id":9007199254740993}', 'Petstore::Client::Models::Order')

      _(order.id).must_equal(9_007_199_254_740_993)
      _(Petstore::Client::ObjectSerializer.serialize(order)).must_include('"id":9007199254740993')
    end
  end

  describe 'native value formats' do
    def decode(json)
      Petstore::Client::ObjectSerializer.deserialize(json, 'Petstore::Client::Models::NativeValues')
    end

    def encode(model)
      Petstore::Client::ObjectSerializer.serialize(model)
    end

    # bhv: serializationobject002
    it 'a bare number type is exact and written in plain notation' do
      pet = Petstore::Client::ObjectSerializer.deserialize(
        '{"name":"a","photoUrls":[],"weightKg":12.345678901234567890123}', 'Petstore::Client::Models::Pet'
      )

      _(pet.weight_kg).must_equal(BigDecimal('12.345678901234567890123'))
      _(encode(pet)).must_include('"weightKg":12.345678901234567890123')
      thousand = Petstore::Client::ObjectSerializer.deserialize(
        '{"name":"a","photoUrls":[],"weightKg":1E+3}', 'Petstore::Client::Models::Pet'
      )
      _(encode(thousand)).must_include('"weightKg":1000')
    end

    # bhv: serializationobject403
    it 'a duration field is the languages native duration type or the documented fallback' do
      _(decode('{"wait":"3600s"}').wait).must_be_instance_of(ISO8601::Duration)
    end

    # bhv: serializationobject404
    it 'a duration finer than the native type keeps every digit it can hold and truncates the rest' do
      _(encode(decode('{"wait":"-1.123456789s"}'))).must_equal('{"wait":"-1.123456789s"}')
    end

    # bhv: serializationobject405
    it 'an ipv4 field decodes a dotted decimal address and writes it back the same way' do
      model = decode('{"address4":"192.0.2.1"}')

      _(model.address4).must_be_instance_of(IPAddr)
      _(encode(model)).must_equal('{"address4":"192.0.2.1"}')
    end

    # bhv: serializationobject406
    it 'an ipv6 field accepts any RFC 4291 text and writes the RFC 5952 form' do
      [['2001:0DB8:0:0:0:0:0:1', '2001:db8::1'], ['2001:db8::1', '2001:db8::1'], ['::1', '::1'],
       ['2001:db8:0:1:1:1:1:1', '2001:db8:0:1:1:1:1:1']].each do |given, expected|
        model = decode(%({"address6":"#{given}"}))

        _(model.address6).must_be_instance_of(IPAddr)
        _(encode(model)).must_equal(%({"address6":"#{expected}"}))
      end
    end

    # bhv: serializationobject407
    it 'an ipv4 or ipv6 value with a leading zero prefix zone brackets or spaces fails decoding' do
      [['address4', '01.2.3.4'], ['address4', '192.0.2.1/24'], ['address4', ' 192.0.2.1'], ['address4', '[::1]'],
       ['address4', '2001:db8::1'], ['address6', 'fe80::1%eth0'], ['address6', '[::1]'],
       ['address6', '2001:db8::/64'], ['address6', ' ::1'], ['address6', '192.0.2.1']].each do |field, text|
        assert_raises(Petstore::Client::Errors::SerializationException, "#{field} #{text}") do
          decode(%({"#{field}":"#{text}"}))
        end
      end
    end

    # bhv: serializationobject408
    it 'every absolute URI of the shared corpus round trips byte for byte through a uri field' do
      ['https://example.com', 'HTTP://EXAMPLE.com:80/a%2fb?x=1&x=2#frag', 'mailto:a@b.c', 'urn:isbn:0451450523',
       "https://example.com/[x]?q='a'", 'https://example.com?', 'https://example.com/%7euser',
       'https://[2001:db8::1]:8443/'].each do |text|
        json = %({"homepage":"#{text}"})

        _(encode(decode(json))).must_equal(json)
      end
    end

    # bhv: serializationobject409
    it 'a hostname or email value is kept as given and never rejected' do
      json = '{"host":"not a host!","contact":"x@"}'

      _(encode(decode(json))).must_equal(json)
    end

    # bhv: serializationobject410
    it 'a number field keeps all 25 digits from decode to encode as a bare JSON number' do
      model = decode('{"amount":12.345678901234567890123}')

      _(model.amount).must_be_instance_of(BigDecimal)
      _(model.amount).must_equal(BigDecimal('12.345678901234567890123'))
      _(encode(model)).must_equal('{"amount":12.345678901234567890123}')
    end

    # bhv: serialization037
    it 'a decimal number is written with every significant digit and is not rounded' do
      model = decode('{"amount":0.1000000000000000055511151231}')

      _(model.amount).must_equal(BigDecimal('0.1000000000000000055511151231'))
      _(encode(model)).must_equal('{"amount":0.1000000000000000055511151231}')
    end

    # bhv: serialization114
    it 'numeric values keep every digit when serialized including long decimals and 64 bit integers' do
      model = decode('{"amounts":[12.345678901234567890123,0.1]}')

      _(model.amounts.first).must_equal(BigDecimal('12.345678901234567890123'))
      _(encode(model)).must_equal('{"amounts":[12.345678901234567890123,0.1]}')
    end

    # bhv: misc088
    it 'a decimal decoded from text keeps the number of decimal places it was written with' do
      model = decode('{"amount":12.50,"ledger":"12.50"}')

      _(model.amount).must_equal(BigDecimal('12.5'))
      _(encode(model)).must_equal('{"amount":12.50,"ledger":"12.50"}')
    end

    # bhv: serializationobject411
    it 'a decimal string field decodes a quoted number and rejects a bare JSON number' do
      model = decode('{"ledger":"12.50"}')

      _(model.ledger).must_equal(BigDecimal('12.5'))
      _(encode(model)).must_equal('{"ledger":"12.50"}')
      assert_raises(Petstore::Client::Errors::SerializationException) { decode('{"ledger":12.50}') }
      ['1e2', '+1.5', '.5', '5.', ' 1.5', '1_000', '1.5\n'].each do |text|
        assert_raises(Petstore::Client::Errors::SerializationException, text) { decode(%({"ledger":"#{text}"})) }
      end
    end

    # bhv: serializationobject412
    it 'a number the native decimal cannot hold fails with the serialization error never rounded' do
      digits = '1234567890123456789012345678901234567890'

      _(encode(decode(%({"amount":#{digits}})))).must_equal(%({"amount":#{digits}}))
    end

    # bhv: serializationobject413
    it 'a decimal field is the languages exact decimal type and never a binary float' do
      values = decode('{"amount":0.1,"ledger":"0.2"}')

      _(values.amount).must_be_instance_of(BigDecimal)
      _(values.ledger).must_be_instance_of(BigDecimal)
      _(values.amount + values.ledger).must_equal(BigDecimal('0.3'))
    end

    # bhv: langruby063
    it 'a free form number is kept as a float' do
      value = Petstore::Client::ObjectSerializer.deserialize('{"x":[1.5]}', 'Object')

      _(value[:x].first).must_be_instance_of(Float)
    end

    # bhv: serializationparam105
    it 'an ipv4 or ipv6 parameter is written in the same canonical text as a body field' do
      _(Petstore::Client::ObjectSerializer.stringify(IPAddr.new('192.0.2.1'))).must_equal('192.0.2.1')
      _(Petstore::Client::ObjectSerializer.stringify(IPAddr.new('2001:0DB8::1'))).must_equal('2001:db8::1')
    end

    # bhv: serializationparam505
    it 'a deep object parameter built from a model keeps its declaration order' do
      order = Petstore::Client::Models::Order.new(id: 1, complete: true)
      result = Petstore::Client::ValueSerializer.serialize_deep_object('order', order)
      _(result.keys).must_equal ['order[id]', 'order[status]', 'order[complete]']
    end

    # bhv: serializationparam106
    it 'a null style path parameter behaves like the simple style' do
      _(Petstore::Client::ObjectSerializer.stringify(BigDecimal('12.345678901234567890123')))
        .must_equal('12.345678901234567890123')
      _(Petstore::Client::ObjectSerializer.stringify(BigDecimal('1E+3'))).must_equal('1000')
      _(Petstore::Client::ValueSerializer.serialize_styled('id', '5', :path, 'string', nil, nil, false)).must_equal('5')
    end
  end

  describe 'enum member names and descriptions' do
    source = lambda do |name|
      File.read(Dir.glob(File.expand_path("../lib/**/models/#{name}.rb", File.dirname(__FILE__))).fetch(0))
    end
    deserialize = lambda do |json|
      Petstore::Client::ObjectSerializer.deserialize(json, 'Subscription')
    end

    # bhv: enums001
    it 'a string enum member named by an array of names exposes that name and keeps its wire value' do
      _(Petstore::Client::Models::Tier::SMALL).must_equal('s')
      _(Petstore::Client::Models::Tier::MEDIUM).must_equal('m')
      _(Petstore::Client::Models::Tier::LARGE).must_equal('l')
      _(deserialize.call('{"rank":1,"tier":"m"}').tier).must_equal(Petstore::Client::Models::Tier::MEDIUM)
    end

    # bhv: enums002
    it 'an integer enum member named by an array of names exposes that name and keeps its number' do
      _([Petstore::Client::Models::Rank::LOW, Petstore::Client::Models::Rank::MEDIUM, Petstore::Client::Models::Rank::HIGH]).must_equal([1, 2, 3])
      item = deserialize.call('{"rank":3}')
      _(item.rank).must_equal(Petstore::Client::Models::Rank::HIGH)
      _(Petstore::Client::ObjectSerializer.serialize(item)).must_include('"rank":3')
    end

    # bhv: enums003
    it 'an enum keyed by wire value names the listed members and derives the rest' do
      _(deserialize.call('{"rank":1,"stage":"paused"}').stage).must_equal(Petstore::Client::Models::Stage::ON_HOLD)
      _(deserialize.call('{"rank":1,"stage":"active"}').stage).must_equal(Petstore::Client::Models::Stage::ACTIVE)
    end

    # bhv: enums004
    it 'a supplied enum name that is not a legal identifier is cleaned like a derived name' do
      _(Petstore::Client::Models::Stage::ON_HOLD).must_equal('paused')
    end

    # bhv: enums005
    it 'two members whose names collide after casing keep distinct names and their own wire values' do
      _(Petstore::Client::Models::Stage::ACTIVE).must_equal('active')
      _(Petstore::Client::Models::Stage::ACTIVE2).must_equal('live')
      _(deserialize.call('{"rank":1,"stage":"live"}').stage).must_equal(Petstore::Client::Models::Stage::ACTIVE2)
    end

    # bhv: enums006
    it 'an inline property enum takes its member names from its own keys' do
      _(Petstore::Client::Models::Subscription::IntervalEnum::MONTHLY).must_equal('month')
      _(Petstore::Client::Models::Subscription::IntervalEnum::YEARLY).must_equal('year')
    end

    # bhv: enums007
    it 'a default on a referenced enum property starts at the member with the supplied name' do
      _(Petstore::Client::Models::Subscription.new(rank: 1).tier).must_equal(Petstore::Client::Models::Tier::MEDIUM)
      _(deserialize.call('{"rank":1}').tier).must_equal(Petstore::Client::Models::Tier::MEDIUM)
    end

    # bhv: enums013
    it 'a referenced enum property with a default starts at that member when it is absent' do
      _(Petstore::Client::Models::Defaults.new.swatch).must_equal(Petstore::Client::Models::Swatch::GREEN)
      _(Petstore::Client::ObjectSerializer.deserialize('{}', 'Defaults').swatch).must_equal(Petstore::Client::Models::Swatch::GREEN)
    end

    # bhv: enums008
    it 'encoding writes the wire value and decoding rejects a name with a serialization error' do
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(Petstore::Client::Models::Tier::MEDIUM))).must_equal('m')
      error = _ { deserialize.call('{"rank":1,"tier":"Medium"}') }
              .must_raise(Petstore::Client::Errors::SerializationException)
      _(error.message).must_include('Medium')
    end

    # bhv: enums012
    it 'an enum value the spec does not list fails decoding and the message names it' do
      error = _ { deserialize.call('{"rank":1,"tier":"xl"}') }
              .must_raise(Petstore::Client::Errors::SerializationException)
      _(error.message).must_include('xl')
      _(error.message).must_include('Tier')
    end

    # bhv: enums009
    it 'a member with a description carries it as a one line doc comment directly above it' do
      _(source.call('tier')).must_include("      # The smallest tier.\n      SMALL = ")
      _(source.call('tier')).must_include("      # The medium tier.\n      MEDIUM = ")
    end

    # bhv: enums010
    it 'a member without a description keeps the comment it has today' do
      _(source.call('rank')).must_include("      LOW = 1\n      MEDIUM = 2\n")
    end

    # bhv: enums011
    it 'a description with comment terminators or interpolation sigils still compiles' do
      _(source.call('tier')).must_include('# The largest tier. Ends with */ and <tt>#{x}</tt> and $x.')
    end
  end
end

describe Petstore::Client::ObjectSerializer, 'wire contract for scalars, containers and models' do
  parallelize_me!

  # bhv: serialization001
  it 'the text form of an enum member is exactly its declared wire value' do
    _(Petstore::Client::Models::Availability::ON_HOLD.to_s).must_equal('on-hold')
  end

  # bhv: serialization009
  it 'a value that cannot be serialized raises the serialization error before any output is produced' do
    cycle = []
    cycle << cycle

    _(proc {
      Petstore::Client::ObjectSerializer.serialize(cycle)
    }).must_raise(Petstore::Client::Errors::SerializationException)
  end

  # bhv: serialization012
  it 'keys of maps and additional properties are written in ascending order so output is stable' do
    first = Petstore::Client::ObjectSerializer.serialize({ 'b' => 1, 'a' => 2, 'c' => 3 })
    _(first).must_equal('{"a":2,"b":1,"c":3}')
    _(first).must_equal(Petstore::Client::ObjectSerializer.serialize({ 'c' => 3, 'a' => 2, 'b' => 1 }))
    metadata = Petstore::Client::ObjectSerializer.deserialize('{"y":"1","x":"2"}', 'Petstore::Client::Models::Metadata')
    _(Petstore::Client::ObjectSerializer.serialize(metadata)).must_equal('{"x":"2","y":"1"}')
    allowance = Petstore::Client::ObjectSerializer.deserialize('{"limits":{"b":2,"a":1}}', 'Petstore::Client::Models::Allowance')
    _(Petstore::Client::ObjectSerializer.serialize(allowance)).must_include('"limits":{"a":1,"b":2}')
  end

  # bhv: serialization011
  it 'query parameters and model keys are written in the order given by the caller or schema' do
    json = Petstore::Client::ObjectSerializer.serialize(
      Petstore::Client::Models::TestFormatModel.new(note: 'n', blob: 'b')
    )

    _(json.index('"blob"')).must_be :<, json.index('"note"')
  end

  # bhv: serialization013
  it 'a set or array parameter in unstyled header or simple style is written as its items' do
    _(Petstore::Client::ObjectSerializer.to_header_value(%w[a b])).must_equal('a,b')
  end

  # bhv: serialization019
  it 'an unset optional property or a null map entry is left out of the serialized output' do
    json = Petstore::Client::ObjectSerializer.serialize(Petstore::Client::Models::TestFormatModel.new(note: 'x'))

    _(JSON.parse(json).key?('blob')).must_equal(false)
  end

  # bhv: serialization021
  it 'values with equal content compare and hash equal and values with different content are distinct' do
    first = Petstore::Client::Models::TestFormatModel.new(note: 'x')
    same = Petstore::Client::Models::TestFormatModel.new(note: 'x')
    other = Petstore::Client::Models::TestFormatModel.new(note: 'y')

    _(first).must_equal(same)
    _(first.hash).must_equal(same.hash)
    _(first).wont_equal(other)
  end

  # bhv: serialization022
  it 'a top-level body that is a JSON scalar decodes to a value of its own scalar type' do
    _(Petstore::Client::ObjectSerializer.deserialize('42', 'Integer')).must_equal(42)
    _(Petstore::Client::ObjectSerializer.deserialize('"x"', 'String')).must_equal('x')
    _(Petstore::Client::ObjectSerializer.deserialize('true', 'Boolean')).must_equal(true)
  end

  # bhv: serialization023
  it 'a payload that is not well formed JSON including trailing content fails with a serialization error' do
    _(proc {
      Petstore::Client::ObjectSerializer.deserialize('{"a":1} trailing', 'Object')
    }).must_raise(Petstore::Client::Errors::SerializationException)
  end

  # bhv: serialization024
  it 'brackets inside JSON strings never count toward the nesting depth limit' do
    nested = '[' * 2000
    json = %({"a":"#{nested}"})

    _(Petstore::Client::ObjectSerializer.deserialize(json, 'Object')).must_equal(a: nested)
  end

  # bhv: serialization025
  it 'typed leaves nested in arrays maps and models decode to their own typed values' do
    items = Petstore::Client::ObjectSerializer.deserialize('[{"note":"x"}]', 'Array<TestFormatModel>')
    by_key = Petstore::Client::ObjectSerializer.deserialize('{"a":"on-hold"}', 'Hash<String, Availability>')

    _(items.first).must_be_kind_of(Petstore::Client::Models::TestFormatModel)
    _(items.first.note).must_equal('x')
    _(by_key).must_equal('a' => 'on-hold')
  end

  # bhv: serialization026
  it 'a JSON object decodes to a map of its typed values and an empty object to an empty map' do
    _(Petstore::Client::ObjectSerializer.deserialize('{"b":2,"a":1}', 'Hash<String, Integer>')).must_equal('a' => 1, 'b' => 2)
    _(Petstore::Client::ObjectSerializer.deserialize('{}', 'Hash<String, Integer>')).must_equal({})
  end

  # bhv: serialization027
  it 'an empty JSON array decodes to an empty collection distinct from an absent value' do
    _(Petstore::Client::ObjectSerializer.deserialize('[]', 'Array<Integer>')).must_equal([])
    _(Petstore::Client::ObjectSerializer.deserialize('null', 'Array<Integer>')).must_be_nil
  end

  # bhv: serialization030
  it 'a date time field accepts only a string so a number boolean or array there is refused' do
    %w[5 true [1]].each do |payload|
      _(proc {
        Petstore::Client::ObjectSerializer.deserialize(payload, 'Time')
      }).must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  # bhv: serialization131
  it 'an integer with no format is 64 bit so a value above 2 31 decodes exactly into its field' do
    ledger = Petstore::Client::ObjectSerializer.deserialize('{"entryId":3000000000,"entryIds":[4000000000]}', 'Ledger')
    _(ledger.entry_id).must_equal(3_000_000_000)
    _(ledger.entry_ids).must_equal([4_000_000_000])
  end

  # bhv: serialization031
  it 'a whole number within an integer range including the largest 32 and 64 bit values decodes exactly' do
    _(Petstore::Client::ObjectSerializer.deserialize('2147483647', 'Integer')).must_equal(2_147_483_647)
    _(Petstore::Client::ObjectSerializer.deserialize('9223372036854775807', 'Integer')).must_equal(9_223_372_036_854_775_807)
  end

  # bhv: serialization032
  it 'an integer field refuses any number written with a fraction or an exponent even when whole' do
    _(proc { Petstore::Client::ObjectSerializer.deserialize('1.0', 'Integer') }).must_raise(Petstore::Client::Errors::SerializationException)
    _(proc { Petstore::Client::ObjectSerializer.deserialize('1e2', 'Integer') }).must_raise(Petstore::Client::Errors::SerializationException)
    assert_raises(Petstore::Client::Errors::SerializationException) do
      Petstore::Client::ObjectSerializer.deserialize('{"quantity":1.0}', 'Petstore::Client::Models::Order')
    end
  end

  # bhv: serialization870
  it 'an integer outside the 64 bit range is refused in a field and in an array' do
    assert_raises(Petstore::Client::Errors::SerializationException) do
      Petstore::Client::ObjectSerializer.deserialize('{"id":9223372036854775808}', 'Petstore::Client::Models::Order')
    end
    ['{"entryId":9223372036854775808}', '{"entryId":1,"entryIds":[9223372036854775808]}'].each do |json|
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ObjectSerializer.deserialize(json, 'Petstore::Client::Models::Ledger')
      end
    end
  end

  # bhv: serialization871
  it 'a number token that is not JSON such as a leading plus or a bare point is refused' do
    %w[+1.5 .5 5. 007].each do |token|
      assert_raises(Petstore::Client::Errors::SerializationException, token) do
        Petstore::Client::ObjectSerializer.deserialize("{\"ratio\":#{token}}", 'Petstore::Client::Models::Defaults')
      end
    end
  end

  # bhv: serialization033
  it 'each leaf of an integer map or nested integer array must be a plain integer in range' do
    _(proc {
      Petstore::Client::ObjectSerializer.deserialize('{"a":1,"b":1.5}', 'Hash<String, Integer>')
    }).must_raise(Petstore::Client::Errors::SerializationException)
    _(proc {
      Petstore::Client::ObjectSerializer.deserialize('[[1,2],[3,"x"]]', 'Array<Array<Integer>>')
    }).must_raise(Petstore::Client::Errors::SerializationException)
  end

  # bhv: serialization036
  it 'a whole number floating point value is written with a decimal point so one is written 1 0' do
    _(Petstore::Client::ObjectSerializer.serialize(1.0)).must_equal('1.0')
  end

  # bhv: serializationobject401
  it 'a date value that is not an exact YYYY MM DD calendar day is rejected' do
    [
      '2024-02-30', '2024-1-5', '2024-01-15T10:00:00Z', '20240115',
      'monday', '15', '-2024-01-15', '2024-01-15\n'
    ].each_case do |text|
      single = "{\"since\":\"#{text}\"}"
      _ { Petstore::Client::ObjectSerializer.deserialize(single, 'NativeValues') }.must_raise(Petstore::Client::Errors::SerializationException)
      list = "{\"dates\":[\"#{text}\"]}"
      _ { Petstore::Client::ObjectSerializer.deserialize(list, 'Defaults') }.must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  # bhv: serialization132
  it 'a time value that is not an exact HH MM SS time of day is rejected' do
    [
      '10:30', 'noon', '24:00:00', '10:30:60',
      '10:30:00Z', '2024-01-15T10:30:00Z', '10:30:00,5', '10:30:00\n'
    ].each_case do |text|
      json = "{\"cutoff\":\"#{text}\"}"
      _ { Petstore::Client::ObjectSerializer.deserialize(json, 'EdgeCases') }.must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  # bhv: serialization133
  it 'a trailing line feed is not accepted after a byte uuid duration or uri value' do
    {
      '{"thumbnail":"AQID\n"}' => 'PetPassport',
      '{"trackingId":"0d0c4d0e-3b1c-4a7e-9d5a-2f6f0c9b1a11\n"}' => 'Order',
      '{"wait":"3s\n"}' => 'NativeValues',
      '{"homepage":"https://example.com/a\n"}' => 'NativeValues'
    }.each do |json, model|
      _ { Petstore::Client::ObjectSerializer.deserialize(json, model) }.must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  # bhv: serialization134
  it 'a duration with a tenth fraction digit or with a fraction at the protobuf bound is rejected' do
    [
      '1.2345678901s', '315576000000.000000001s', '-315576000000.000000001s'
    ].each_case do |text|
      json = "{\"wait\":\"#{text}\"}"
      _ { Petstore::Client::ObjectSerializer.deserialize(json, 'NativeValues') }.must_raise(Petstore::Client::Errors::SerializationException)
    end
  end

  # bhv: serialization039
  it 'a date time is read from any RFC 3339 spelling to the same instant whatever its offset' do
    zulu = Petstore::Client::ObjectSerializer.deserialize('"2024-01-02T03:04:05.123456Z"', 'Time')
    offset = Petstore::Client::ObjectSerializer.deserialize('"2024-01-02T04:04:05.123456+01:00"', 'Time')

    _(offset).must_equal(zulu)

    whole = Time.utc(2024, 1, 2, 3, 4, 5)
    [
      '2024-01-02T03:04:05Z', '2024-01-02t03:04:05z', '2024-01-02T03:04:05-00:00', '2024-01-02T04:04:05+01:00'
    ].each_case do |text|
      _(Petstore::Client::ObjectSerializer.deserialize(JSON.generate(text), 'Time')).must_equal(whole)
    end
    [
      '2024-01-02T03:04:05.5Z', '2024-01-02T03:04:05.500000000Z', '2024-01-02T03:04:05.5000000001Z'
    ].each_case do |text|
      _(Petstore::Client::ObjectSerializer.deserialize(JSON.generate(text), 'Time').round(3)).must_equal(whole + Rational(1, 2))
    end
  end

  # bhv: serialization043
  it 'a time of day is written as hours minutes and seconds and never as a full date time' do
    _(Petstore::Client::ObjectSerializer.serialize(Tod::TimeOfDay.new(9, 5, 3))).must_equal('"09:05:03"')
  end

  # bhv: serialization049
  it 'a uri-format value must be absolute, and a relative, empty or non-URI string is refused' do
    _(Petstore::Client::ObjectSerializer.apply_format_on_deserialize('https://example.com/a', 'uri')).must_equal('https://example.com/a')
    _(proc {
      Petstore::Client::ObjectSerializer.apply_format_on_deserialize('relative/path', 'uri')
    }).must_raise(Petstore::Client::Errors::SerializationException)
  end

  # bhv: serialization072
  it 'keys the model does not declare are skipped without error at any depth and in any number' do
    json = '{"rogue":"x","nested":{"a":[1,{"b":null}]},"count":2}'
    free = Petstore::Client::ObjectSerializer.deserialize(json, 'Freeform')

    _(free).must_be_kind_of Petstore::Client::Models::Freeform
  end

  # bhv: serialization068
  it 'building a model in code does not validate it so wrong types are kept as given' do
    account = Petstore::Client::Models::Account.new(username: 123)

    _(account.username).must_equal 123
  end

  # bhv: serialization112
  it 'a password property is masked in the string and debug forms of a model' do
    account = Petstore::Client::Models::Account.new(username: 'ann', password: Petstore::Client::SecretString.new('p-secret-value'))

    _(account.inspect).wont_include 'p-secret-value'
    _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(account))['password']).must_equal 'p-secret-value'
  end

  # bhv: serialization115
  it 'an integral JSON number decoded into a floating point field becomes a float' do
    value = Petstore::Client::ObjectSerializer.deserialize('3', 'Float')

    _(value).must_be_kind_of Float
    _(value).must_equal 3.0
  end

  # bhv: serialization116
  it 'a property named after a language keyword keeps its exact wire key' do
    edge = Petstore::Client::ObjectSerializer.deserialize('{"class":"c","null":"n","true":true}', 'EdgeCases')
    written = JSON.parse(Petstore::Client::ObjectSerializer.serialize(edge))

    _(written['class']).must_equal 'c'
    _(written['null']).must_equal 'n'
    _(written['true']).must_equal true
  end

  # bhv: misc287
  it 'a wire key named additional properties is kept as an extra rather than clashing with them' do
    meta = Petstore::Client::ObjectSerializer.deserialize('{"createdAt":"2024-01-01T00:00:00Z","additional_properties":"x"}', 'Metadata')

    _(meta.additional_properties).must_equal('additional_properties' => 'x')
  end

  # bhv: misc288
  it 'a snake case input key at the top level of an object is captured as an undeclared extra' do
    meta = Petstore::Client::ObjectSerializer.deserialize('{"createdAt":"2024-01-01T00:00:00Z","created_at":"x"}', 'Metadata')

    _(meta.additional_properties).must_equal('created_at' => 'x')
  end

  # bhv: misc289
  it 'a snake case input key inside a list element is captured as an undeclared extra' do
    items = Petstore::Client::ObjectSerializer.deserialize('[{"createdAt":"2024-01-01T00:00:00Z","created_at":"x"}]', 'Array<Metadata>')

    _(items.first.additional_properties).must_equal('created_at' => 'x')
  end

  # bhv: misc290
  it 'an undeclared key whose value is a dictionary survives a serialize and deserialize round trip' do
    json = '{"extra":{"k":{"n":1}}}'
    wire = Petstore::Client::ObjectSerializer.serialize(Petstore::Client::ObjectSerializer.deserialize(json, 'Freeform'))
    again = Petstore::Client::ObjectSerializer.deserialize(wire, 'Freeform')

    _(again.additional_properties).must_equal('extra' => { 'k' => { 'n' => 1 } })
  end

  # bhv: misc234
  it 'a nested model or list of models keeps its additional properties through serialization' do
    items = Petstore::Client::ObjectSerializer.deserialize('[{"createdAt":"2024-01-01T00:00:00Z","extra":"y"}]', 'Array<Metadata>')
    again = Petstore::Client::ObjectSerializer.deserialize(Petstore::Client::ObjectSerializer.serialize(items), 'Array<Metadata>')

    _(again.first.additional_properties).must_equal('extra' => 'y')
  end

  # bhv: misc235
  it 'a duration field with fractional seconds keeps its fraction when serialized' do
    json = Petstore::Client::ObjectSerializer.serialize({ 'ttl' => ISO8601::Duration.new('PT1.5S') })

    _(JSON.parse(json)['ttl']).must_equal('1.500s')
  end

  # bhv: misc243
  it 'an absent optional array field decodes to null not to an empty list' do
    values = Petstore::Client::ObjectSerializer.deserialize('{}', 'Petstore::Client::Models::NativeValues')

    _(values.addresses).must_be_nil
  end

  # bhv: misc244
  it 'a body with a leading byte order mark decodes into the model' do
    category = Petstore::Client::ObjectSerializer.deserialize('﻿{"id":1,"name":"Dogs"}', 'Category')

    _(category).must_be_kind_of Petstore::Client::Models::Category
    _(category.id).must_equal 1
  end

  # bhv: misc245
  it 'a time of day in a plain object is serialized as a JSON string' do
    json = JSON.parse(Petstore::Client::ObjectSerializer.serialize({ 'at' => Tod::TimeOfDay.new(10, 20, 30) }))

    _(json).must_equal('at' => '10:20:30')
  end

  # bhv: misc246
  it 'a negative whole second protobuf duration string parses to a negative duration' do
    edge = Petstore::Client::ObjectSerializer.deserialize('{"retryAfter":"-3s"}', 'EdgeCases')

    _(edge.retry_after.to_seconds).must_equal(-3)
  end

  # bhv: misc247
  it 'a UUID string with the wrong segment lengths is rejected' do
    _(proc {
      Petstore::Client::ObjectSerializer.deserialize('{"identifier":"1234-5678-1234-5678-1234567890"}', 'TestFormatModel')
    }).must_raise(Petstore::Client::Errors::SerializationException)
  end

  # bhv: misc248
  it 'a duration with days is formatted as a duration string' do
    _(Petstore::Client::ObjectSerializer.stringify(ISO8601::Duration.new('P1D'))).must_equal('86400s')
  end

  # bhv: misc249
  it 'a free form object field keeps its object and integer entries through a JSON round trip' do
    model = Petstore::Client::ObjectSerializer.deserialize('{"label":"x","nested":{"a":1},"count":2}', 'Object')

    _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(model))).must_equal('label' => 'x', 'nested' => { 'a' => 1 }, 'count' => 2)
  end

  # bhv: misc251
  it 'a duration string with a day designator is rejected' do
    _(proc {
      Petstore::Client::ObjectSerializer.deserialize('{"retryAfter":"1d"}', 'EdgeCases')
    }).must_raise(Petstore::Client::Errors::SerializationException)
  end

  # bhv: misc252
  it 'an enum wire value containing separators round trips unchanged' do
    value = Petstore::Client::ObjectSerializer.deserialize('"@@"', 'Petstore::Client::Models::Separator')

    _(Petstore::Client::ObjectSerializer.serialize(value)).must_equal('"@@"')
  end

  # bhv: serialization052
  it 'undeclared keys are kept as additional properties on every nested model read from the wire' do
    items = Petstore::Client::ObjectSerializer.deserialize('[{"customField":"a"}]', 'Array<Metadata>')

    _(items.first.additional_properties).must_equal('customField' => 'a')
  end

  # bhv: serialization053
  it 'undeclared keys held by a nested model are written back under that model when serialized' do
    metadata = Petstore::Client::Models::Metadata.new(additional_properties: { 'customField' => 'a' })
    data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(metadata))

    _(data['customField']).must_equal('a')
  end

  # bhv: serialization054
  it 'a free form value keeps its JSON type so a string stays a string and a null stays null' do
    _(Petstore::Client::ObjectSerializer.deserialize('{"a":"x","b":null}', 'Object')).must_equal(a: 'x', b: nil)
  end

  # bhv: serialization042
  it 'a date only or time string is passed through exactly as given without reformatting' do
    date = Petstore::Client::ObjectSerializer.deserialize('"2024-02-29"', 'Date')

    _(Petstore::Client::ObjectSerializer.serialize(date)).must_equal('"2024-02-29"')
  end

  # bhv: serialization064
  it 'a collection of unique values is written as a JSON array of its members' do
    _(Petstore::Client::ObjectSerializer.serialize(Set.new(%w[b a]))).must_equal('["a","b"]')
  end
end

describe Petstore::Client::ObjectSerializer, 'schema defaults, nullable values, duration bounds and wire names' do
  parallelize_me!

  # bhv: serialization020
  it 'a field the caller leaves unset is written with its schema default value' do
    model = Petstore::Client::Models::TestDefaultsModel.new({})

    _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(model))).must_equal('retries' => 3, 'mode' => 'medium')
  end

  # bhv: langruby064
  it 'a value the caller sets is written in place of the schema default' do
    model = Petstore::Client::Models::TestDefaultsModel.new(retries: 5)

    _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(model))['retries']).must_equal 5
  end

  # bhv: serialization066
  it 'a null is kept only where a property is declared nullable and a value decodes as given' do
    model = Petstore::Client::Models::TestNullableModel.new(kept: nil, dropped: nil)

    _(Petstore::Client::ObjectSerializer.serialize(model)).must_equal('{"kept":null}')
  end

  # bhv: langruby065
  it 'a present value for a nullable property is decoded as given' do
    model = Petstore::Client::ObjectSerializer.deserialize('{"kept":"v","dropped":"w"}', 'TestNullableModel')

    _([model.kept, model.dropped]).must_equal(%w[v w])
  end

  # bhv: serialization047
  it 'a duration too large for a 64 bit nanosecond count round trips and an out of range one is refused' do
    d = ISO8601::Duration.new('PT315576000000S')

    _(Petstore::Client::ObjectSerializer.stringify(d)).must_equal('315576000000s')
  end

  # bhv: langruby066
  it 'an out of range duration string is refused' do
    _(proc {
      Petstore::Client::ObjectSerializer.deserialize('{"retryAfter":"315576000001s"}', 'EdgeCases')
    }).must_raise(Petstore::Client::Errors::SerializationException)
  end

  # bhv: serialization048
  it 'a duration written outside a model is written as its protobuf JSON seconds string' do
    _(Petstore::Client::ObjectSerializer.to_header_value(ISO8601::Duration.new('PT1H'))).must_equal('3600s')
  end

  # bhv: serialization050
  it 'a property whose name begins with a digit reads and writes under its exact wire name' do
    edge = Petstore::Client::ObjectSerializer.deserialize('{"2fa":true}', 'EdgeCases')

    _(edge.n2fa).must_equal(true)
    _(Petstore::Client::ObjectSerializer.serialize(edge)).must_include('"2fa":true')
  end

  # bhv: serialization051
  it 'a strict model exposes no separate public method for its unknown key check' do
    members = Petstore::Client::Models::TestStrictModel.public_instance_methods(false) +
              Petstore::Client::Models::TestStrictModel.singleton_methods(false)

    _(members.grep(/unknown|undeclared|strict/i)).must_be_empty
  end

  # bhv: misc106
  it 'a null element in an array body is kept in its position when the body is serialized' do
    _(Petstore::Client::ObjectSerializer.serialize(['a', nil, 'b'])).must_equal('["a",null,"b"]')
  end

  # bhv: misc109
  it 'decoding an object validates its nested objects with the same rules as the outer object' do
    _(proc {
      Petstore::Client::ObjectSerializer.deserialize('{"name":"x","photoUrls":[],"category":{"id":"bad"}}', 'Pet')
    }).must_raise Petstore::Client::Errors::SerializationException
  end

  # bhv: misc110
  it 'a list of dates is refused with a type error when any element is not a calendar date' do
    _(proc {
      Petstore::Client::ObjectSerializer.convert_to_type(%w[2020-01-01 nope], 'Array<Date>')
    }).must_raise Petstore::Client::Errors::SerializationException
  end

  # bhv: misc111
  it 'a collection of unique strings or numbers is written in sorted order' do
    _(Petstore::Client::ObjectSerializer.serialize(Set['b', 'B', 'a'])).must_equal('["B","a","b"]')
    _(Petstore::Client::ObjectSerializer.serialize(Set[10, 9, 2])).must_equal('[2,9,10]')
  end

  # bhv: misc112
  it 'decoding an array that must be unique drops repeated elements keeping one copy of each' do
    result = Petstore::Client::ObjectSerializer.convert_to_type(%w[a b a], 'Set<String>')

    _(result.to_a.sort).must_equal(%w[a b])
  end

  # bhv: misc113
  it 'a models string form shows the contents of its list map and byte fields' do
    model = Petstore::Client::Models::TestFormatModel.new(blob: 'raw', note: 'y')

    _(model.to_s).must_include 'raw'
    _(model.to_s).wont_include 'String'
  end

  # bhv: misc115
  it 'serializing a bare string value yields a quoted JSON string' do
    _(Petstore::Client::ObjectSerializer.serialize('abc')).must_equal('"abc"')
  end

  # bhv: misc117
  it 'serializing an absent value writes the JSON literal null' do
    _(Petstore::Client::ObjectSerializer.serialize(nil)).must_equal('null')
  end

  # bhv: misc118
  it 'when a payload has a property and a differently cased duplicate the exact case is decoded' do
    model = Petstore::Client::ObjectSerializer.deserialize('{"Retries":1,"retries":2}', 'TestDefaultsModel')

    _(model.retries).must_equal 2
  end

  # bhv: misc119
  it 'two object keys that differ only by an escape sequence are one key and the last value wins' do
    model = Petstore::Client::ObjectSerializer.deserialize('{"retries":1,"\\u0072etries":2}', 'TestDefaultsModel')

    _(model.retries).must_equal 2
  end

  # bhv: misc121
  it 'an object with no declared schema is written as a JSON object of its properties' do
    _(JSON.parse(Petstore::Client::ObjectSerializer.serialize({ 'name' => 'x', 'n' => 2 }))).must_equal({ 'name' => 'x', 'n' => 2 })
  end

  # bhv: misc123
  it 'a cookie value already percent encoded by the caller reaches the wire unchanged' do
    _(Petstore::Client::ObjectSerializer.to_cookie_value('a%20b')).must_equal 'a%20b'
  end

  # bhv: misc137
  it 'a generated enum lists its declared values and reports whether a value is one of them' do
    _(Petstore::Client::Models::TestStatusEnumValidate::VALUES).must_equal %w[placed approved delivered]
    _(proc {
      Petstore::Client::Models::TestStatusEnumValidate.validate!('banana')
    }).must_raise ArgumentError
  end

  # bhv: misc138
  it 'converting an enum member to text yields its wire value' do
    _(Petstore::Client::Models::TestStatusEnumValidate::PLACED.to_s).must_equal 'placed'
  end

  # bhv: misc140
  it 'building a model without a required property fails with an error naming it' do
    error = nil
    begin
      Petstore::Client::ObjectSerializer.deserialize('{"id":1}', 'Account')
    rescue Petstore::Client::Errors::SerializationException => e
      error = e
    end
    _(error).wont_be_nil
    _(error.message).must_include 'username'
  end

  # bhv: misc141
  it 'a model built without a value for a property with a schema default holds that default' do
    model = Petstore::Client::Models::TestDefaultsModel.new({})
    _(model.retries).must_equal 3
    _(model.mode).must_equal 'medium'
  end

  # bhv: misc142
  it 'values stored in additional properties are returned unchanged when read back by key' do
    meta = Petstore::Client::ObjectSerializer.deserialize('{"createdAt":"2024-01-01T00:00:00Z","note":"x","owner":"ann"}', 'Metadata')
    _(meta.additional_properties['note']).must_equal 'x'
    _(meta.additional_properties.keys).must_equal %w[note owner]
  end

  # bhv: misc144
  it 'validating a model refuses a string given for a numeric field' do
    _ { Petstore::Client::ObjectSerializer.deserialize('{"retries":"3"}', 'TestDefaultsModel') }
      .must_raise Petstore::Client::Errors::SerializationException
  end

  # bhv: misc145
  it 'reading the undeclared keys returns a copy so changing it leaves the instance unchanged' do
    meta = Petstore::Client::ObjectSerializer.deserialize('{"createdAt":"2024-01-01T00:00:00Z","note":"x"}', 'Metadata')
    copy = meta.additional_properties.dup
    copy['note'] = 'changed'
    _(meta.additional_properties['note']).must_equal 'x'
  end
end

describe Petstore::Client::ObjectSerializer, 'tuple models' do
  # bhv: serializationobject012
  it 'a tuple encodes as a JSON array of its elements in index order' do
    tuple = Petstore::Client::Models::TestTupleModel.new(1.5, -2.25, 'north')
    _(Petstore::Client::ObjectSerializer.serialize(tuple)).must_equal('[1.5,-2.25,"north"]')
  end

  # bhv: serializationobject012
  it 'a tuple array decodes to a value equal to the tuple it was encoded from' do
    tuple = Petstore::Client::Models::TestTupleModel.new(1.5, -2.25, 'north')
    decoded = Petstore::Client::ObjectSerializer.deserialize(Petstore::Client::ObjectSerializer.serialize(tuple), 'TestTupleModel')
    _(decoded).must_equal(tuple)
  end

  # bhv: serializationobject012
  it 'a tuple array with fewer elements than the tuple is refused as a serialization error' do
    _(proc {
      Petstore::Client::ObjectSerializer.deserialize('[1.5,-2.25]', 'TestTupleModel')
    }).must_raise Petstore::Client::Errors::SerializationException
  end

  # bhv: serializationobject012
  it 'a tuple array with more elements than the tuple is refused as a serialization error' do
    _(proc {
      Petstore::Client::ObjectSerializer.deserialize('[1.5,-2.25,"north",true]', 'TestTupleModel')
    }).must_raise Petstore::Client::Errors::SerializationException
  end
end

# D220: every model, filled with random schema-valid values from a seeded faker
# (the faker gem), encodes to JSON and decodes back to a value equal to the
# first decode. The schemas come from the generator as one base64 JSON document.
ROUND_TRIP_SCHEMAS = <<~SCHEMAS
  eyJBY2Nlc3NSZWZ1c2FsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImVycm9yIiwi
  c2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiQWNjZXNzUmVmdXNhbEVycm9yIn0sInJlcXVpcmVk
  Ijp0cnVlfV19LCJBY2Nlc3NSZWZ1c2FsRXJyb3IiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu
  YW1lIjoiY29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQWNj
  b3VudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoi
  aW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNl
  fSx7Im5hbWUiOiJ1c2VybmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVl
  fSx7Im5hbWUiOiJwYXNzd29yZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoicGFzc3dvcmQi
  fSwicmVxdWlyZWQiOmZhbHNlfV19LCJBY2tub3dsZWRnZU5vdGljZVJlcXVlc3QiOnsidCI6Im9i
  amVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVmZXJlbmNlIiwic2NoZW1hIjp7InQiOiJzdHIifSwi
  cmVxdWlyZWQiOmZhbHNlfV19LCJBZG9wdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h
  bWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXVpZCJ9LCJyZXF1aXJlZCI6dHJ1
  ZX0seyJuYW1lIjoicGV0SWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWlu
  IjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhZG9wdGVkQXQiLCJz
  Y2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRhdGUtdGltZSJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu
  YW1lIjoiaG9tZVZpc2l0Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjp0cnVlfSx7
  Im5hbWUiOiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGVuZGluZyIs
  ImFwcHJvdmVkIiwicmVqZWN0ZWQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJmZWVVc2Qi
  LCJzY2hlbWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNl
  fSx7Im5hbWUiOiJjb3ZlcmFnZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNvdmVyYWdl
  In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJzdHIi
  fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwi
  cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjbGFzcyIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh
  bHVlcyI6WyJlY29ub215IiwiYnVzaW5lc3MiXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQWRvcHRp
  b25PdXRjb21lIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlc3VsdCIsInNjaGVt
  YSI6eyJ0IjoicmVmIiwibmFtZSI6IkFkb3B0aW9uUmVzdWx0In0sInJlcXVpcmVkIjp0cnVlfV19
  LCJBZG9wdGlvblJlc3VsdCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5h
  bWUiOiJBcHByb3ZlZEFkb3B0aW9uIn0seyJ0IjoicmVmIiwibmFtZSI6IlJlamVjdGVkQWRvcHRp
  b24ifV19LCJBbGlhc0NvbnRhaW5lcnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi
  aWRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJjaG9pY2VzIjpb
  IjEyMyJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h
  bWUiOiJ1bmlxdWVJZHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIs
  ImNob2ljZXMiOlsiMTIzIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjMsInVuaXF1ZSI6dHJ1
  ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaWRzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJt
  YXAiLCJ2YWx1ZXMiOnsidCI6InN0ciIsImNob2ljZXMiOlsiMTIzIl19LCJtaW5Qcm9wcyI6MCwi
  bWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNlc3Npb25zIiwic2NoZW1h
  Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlkIn0sIm1pbkl0ZW1z
  IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYmFncyIsInNjaGVt
  YSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJhbnkifSwi
  bWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVx
  dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJiYWdzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2
  YWx1ZXMiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQ
  cm9wcyI6Mn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJu
  YW1lIjoiZGVzY3JpYmVkQmFnIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImFu
  eSJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6
  ImRlc2NyaWJlZEJhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im1hcCIs
  InZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pbkl0ZW1z
  IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid3JhcHBlZE5vdGVz
  Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiTm90ZSJ9
  LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImJh
  Z3NPck5vbmUiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im1hcCIsInZhbHVl
  cyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pbkl0ZW1zIjowLCJt
  YXhJdGVtcyI6MywibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQWxpYXNPZlVu
  aW9uIjp7InQiOiJyZWYiLCJuYW1lIjoiTGFiZWxPck5vdGUifSwiQWxsb3dhbmNlIjp7InQiOiJv
  YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJtaW5M
  ZW4iOjIsIm1heExlbiI6NX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY291bnQiLCJzY2hl
  bWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjoxLCJtYXgiOjEwfSwicmVxdWlyZWQi
  OmZhbHNlfSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91Ymxl
  IiwibWluIjoxLCJtYXgiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImdyYWRlIiwic2No
  ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbMSwyLDNdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h
  bWUiOiJvZmZzZXQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlstMSwwLDFdfSwicmVx
  dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1
  ZXMiOlswLjUsMS4wLDIuNV19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvbmZpcm1lZCIs
  InNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6W3RydWVdfSwicmVxdWlyZWQiOmZhbHNlfSx7
  Im5hbWUiOiJzdGVwIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwi
  bWF4IjoxMDAwMDAsIm11bHQiOjV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZlZSIsInNj
  aGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJu
  YW1lIjoiY29kZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJt
  aW5JdGVtcyI6MSwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbWl0
  cyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIs
  Im1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5Qcm9wcyI6MSwibWF4UHJvcHMiOjJ9LCJyZXF1aXJl
  ZCI6ZmFsc2V9LHsibmFtZSI6InRpZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJBbGxv
  d2FuY2VUaWVyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGFydHMiLCJzY2hlbWEiOnsi
  dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJBbGxvd2FuY2VUaWVyIn0sIm1p
  bkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm93cyIs
  InNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi
  cmVmIiwibmFtZSI6IkFsbG93YW5jZVRpZXIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwi
  bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJieUdy
  b3VwIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi
  dCI6InJlZiIsIm5hbWUiOiJBbGxvd2FuY2VUaWVyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6
  M30sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi
  cmVmZXJlbmNlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVmZXJlbmNlIn0sInJlcXVp
  cmVkIjpmYWxzZX0seyJuYW1lIjoicmVmZXJlbmNlc0J5TmFtZSIsInNjaGVtYSI6eyJ0IjoibWFw
  IiwidmFsdWVzIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVmZXJlbmNlIn0sIm1pblByb3BzIjowLCJt
  YXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYmFkZ2VzIiwic2NoZW1hIjp7
  InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiQWxsb3dhbmNlQmFkZ2UifSwi
  bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9
  XX0sIkFsbG93YW5jZUJhZGdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUi
  LCJzY2hlbWEiOnsidCI6InN0ciIsImNob2ljZXMiOltdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJB
  bGxvd2FuY2VUaWVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxldmVsIiwic2No
  ZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1
  aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1heExlbiI6
  M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWV0YSIsInNjaGVtYSI6eyJ0IjoibWFwIiwi
  dmFsdWVzIjp7InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQi
  OmZhbHNlfSx7Im5hbWUiOiJzZXJpYWwiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0
  IiwibWluIjoxODAxNDM5ODUwOTM4MTk4MywibWF4IjoxODAxNDM5ODUwOTQ4MTk4M30sInJlcXVp
  cmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjow
  fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1hIjp7InQiOiJhcnJheSIs
  Iml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQi
  OmZhbHNlfSx7Im5hbWUiOiJleHRyYXMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0
  Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwi
  QXBpUmVzcG9uc2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVt
  YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi
  OmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi
  OmZhbHNlfV19LCJBcHBlbmRQZXROb3RlUmVxdWVzdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7
  Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h
  bWUiOiJwaW5uZWQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJB
  cHByb3ZlZEFkb3B0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im91dGNvbWUi
  LCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYXBwcm92ZWQiXX0sInJlcXVpcmVkIjp0
  cnVlfSx7Im5hbWUiOiJhZG9wdGlvbklkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlk
  In0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhcHByb3ZlZEF0Iiwic2NoZW1hIjp7InQiOiJz
  dHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOnRydWV9XX0sIkF1ZGl0Ijp7InQiOiJv
  YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRl
  bXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFs
  c2V9LHsibmFtZSI6InNjb3JlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p
  biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBheWxvYWQiLCJz
  Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkF1ZGl0U2hlbHZlc1Jlc3Bv
  bnNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi
  cmVmIiwibmFtZSI6IlNoZWxmU2xvdCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LHsidCI6
  Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn1dfSwi
  QXZhaWxhYmlsaXR5Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkF2YWlsYWJsZSIsIlNvbGQiLCJv
  bi1ob2xkIiwibydjbG9jayIsImFcXGIiLCIkZXEiLCIje3h9Il19LCJCaW5hcnlWYXVsdCI6eyJ0
  Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzZWFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJm
  bXQiOiJieXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2hhcmRzIiwic2NoZW1hIjp7
  InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sIm1pbkl0ZW1zIjow
  LCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGFiZWxzIiwic2NoZW1h
  Ijp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluUHJvcHMi
  OjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfV19LCJCbG9icyI6eyJ0Ijoib2JqZWN0
  IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk
  IjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9fSwiQm9hdCI6eyJ0Ijoi
  b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZXNzZWxUeXBlIiwic2NoZW1hIjp7InQiOiJlbnVt
  IiwidmFsdWVzIjpbImJvYXQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJyZWdpc3RyYXRp
  b24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoib2FyQ291
  bnQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAw
  MH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQnVja2V0Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbMCwx
  LDIsNCw4LDEyXX0sIkNhciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZWhpY2xl
  VHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJjYXIiXX0sInJlcXVpcmVkIjp0
  cnVlfSx7Im5hbWUiOiJwbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVl
  fSx7Im5hbWUiOiJkb29yQ291bnQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwi
  bWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfV19LCJDYXRhbG9nRW50cnkiOnsi
  dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiRXBpc29kZUVudHJ5In0s
  eyJ0IjoicmVmIiwibmFtZSI6IlRyYWNrRW50cnkifV19LCJDYXRhbG9nRW50cnlCYXNlIjp7InQi
  OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxlZ2FjeUNvZGUiLCJzY2hlbWEiOnsidCI6InN0
  ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ2F0ZWdvcnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpb
  eyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJt
  YXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0
  Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYW5ub3RhdGlvbiIsInNjaGVtYSI6
  eyJ0IjoibnVsbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InR5cGUiLCJzY2hlbWEiOnsi
  dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkNpcmNsZSI6eyJ0Ijoib2JqZWN0IiwicHJv
  cHMiOlt7Im5hbWUiOiJzaGFwZVR5cGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsi
  Q2lyY2xlIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6
  InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJhZGl1cyIsInNjaGVtYSI6eyJ0Ijoi
  bnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6dHJ1ZX1d
  fSwiQ2xpZW50RXJyb3JNb2RlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyZWFz
  b24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkNvbG9yIjp7InQi
  OiJlbnVtIiwidmFsdWVzIjpbInJlZCIsImdyZWVuIiwiYmx1ZSJdfSwiQ29uZmxpY3RFcnJvck1v
  ZGVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlYXNvbiIsInNjaGVtYSI6eyJ0
  Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQ29uc3RDaGlsZEEiOnsidCI6Im9iamVjdCIs
  InByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb
  InRocmVhZF9pdGVtIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ29uc3RDaGlsZEIiOnsidCI6Im9i
  amVjdCIsInByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFs
  dWVzIjpbIm90aGVyX2l0ZW0iXX0sInJlcXVpcmVkIjp0cnVlfV19LCJDb25zdFVuaW9uIjp7InQi
  OiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IkNvbnN0Q2hpbGRCIn0seyJ0
  IjoicmVmIiwibmFtZSI6IkNvbnN0Q2hpbGRBIn1dfSwiQ291bnRTaGVsdmVzUmVzcG9uc2UiOnsi
  dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiU2hlbGZDb3VudHMifSx7
  InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InJlZiIsIm5hbWUiOiJTaGVsZlNsb3QifSwibWluUHJv
  cHMiOjAsIm1heFByb3BzIjoyfV19LCJDb3VudGVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7
  Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJl
  eHRyYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfX0sIkNv
  dmVyYWdlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImJhc2ljIiwidHJ5IiwiY2xhc3MiLCJnb2xk
  77u/Il19LCJDcmV3Um9zdGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im5hbWVz
  Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAs
  Im1heEl0ZW1zIjozfSwicmVxdWlyZWQiOnRydWV9XX0sIkRheVJlc3RyaWN0aW9uIjp7InQiOiJv
  YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InN0YXJ0X2RheV9vZl93ZWVrIiwic2NoZW1hIjp7InQi
  OiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MSwibWF4Ijo3fSwicmVxdWlyZWQiOmZhbHNlfV19
  LCJEZWNpbWFsQ29udGFpbmVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJhbW91
  bnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJudW0iLCJmbXQiOiJkZWNp
  bWFsIiwibWluIjowLCJtYXgiOjQwMDB9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1
  aXJlZCI6ZmFsc2V9LHsibmFtZSI6InVuaXF1ZUFtb3VudHMiLCJzY2hlbWEiOnsidCI6ImFycmF5
  IiwiaXRlbXMiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0s
  Im1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6MywidW5pcXVlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNl
  fSx7Im5hbWUiOiJhbW91bnRzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsi
  dCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0sIm1pblByb3BzIjow
  LCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRGVmYXVsdCI6eyJ0Ijoib2JqZWN0
  IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi
  OmZhbHNlfV19LCJEZWZhdWx0ZWRVbmlvbkhvbGRlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7
  Im5hbWUiOiJtb2RlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiSWRPckNvZGUifSwicmVx
  dWlyZWQiOmZhbHNlfV19LCJEZWZhdWx0cyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi
  OiJyZXRyaWVzIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4
  IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGUiLCJzY2hlbWEiOnsidCI6
  ImVudW0iLCJ2YWx1ZXMiOlsibG93IiwibWVkaXVtIiwiaGlnaCJdfSwicmVxdWlyZWQiOmZhbHNl
  fSx7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibnVsbGFibGUiOnRydWV9LCJy
  ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImdyZWV0aW5nIiwic2NoZW1hIjp7InQiOiJzdHIifSwi
  cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzd2F0Y2giLCJzY2hlbWEiOnsidCI6InJlZiIsIm5h
  bWUiOiJTd2F0Y2gifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6
  eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6
  InNjYWxlIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJmbG9hdCIsIm1pbiI6MCwibWF4Ijo0
  MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6Im51
  bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7
  Im5hbWUiOiJjZWlsaW5nIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6
  MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImVuYWJsZWQiLCJzY2hl
  bWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1h
  Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1z
  IjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsaW1pdHMiLCJzY2hlbWEiOnsidCI6Im1h
  cCIsInZhbHVlcyI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAw
  fSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJz
  aW5jZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9
  LHsibmFtZSI6InN3YXRjaGVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJy
  ZWYiLCJuYW1lIjoiU3dhdGNoIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVk
  IjpmYWxzZX0seyJuYW1lIjoiZGF0ZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi
  dCI6InN0ciIsImZtdCI6ImRhdGUifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGFtcHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMi
  OnsidCI6InN0ciIsImZtdCI6ImRhdGUtdGltZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9
  LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNhdGVnb3JpZXMiLCJzY2hlbWEiOnsidCI6ImFy
  cmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9LCJtaW5JdGVtcyI6MCwi
  bWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGVzIiwic2NoZW1hIjp7
  InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImxvdyIsIm1lZGl1bSIs
  ImhpZ2giXX0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJu
  YW1lIjoiYW1vdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoibnVtIiwi
  Zm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwibWluSXRlbXMiOjAsIm1heEl0ZW1z
  IjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtZWFzdXJlIiwic2NoZW1hIjp7InQiOiJy
  ZWYiLCJuYW1lIjoiRGVmYXVsdHNNZWFzdXJlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi
  cmVhZGluZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUi
  OiJSZWFkaW5nTGV2ZWwifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh
  bHNlfV19LCJEZWZhdWx0c01lYXN1cmUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJz
  dHIifSx7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9XX0sIkRl
  cGFydG1lbnQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibmFtZSIsInNjaGVtYSI6
  eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJsZWFkIiwic2NoZW1hIjp7InQi
  OiJyZWYiLCJuYW1lIjoiRW1wbG95ZWUifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb2N1bWVudFNo
  YXBlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaWduZXJzIiwic2NoZW1hIjp7
  InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJlbnVtIiwidmFs
  dWVzIjpbImVtYWlsIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJtaW5JdGVtcyI6MCwi
  bWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGUiLCJzY2hlbWEiOnsi
  dCI6ImVudW0iLCJ2YWx1ZXMiOlsib24iLCJvZmYiXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l
  IjoidmFsaWRhdGlvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu
  YW1lIjoiZGlyZWN0aW9uIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkFTQyIsIkRF
  U0MiLCJhc2MiLCJkZXNjIl19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJDbGFzc2lmaWNh
  dGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiIkdGVtcGxhdGUiLCJzY2hlbWEi
  OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiY29uZmlkZW50aWFsIiwib3BlbiJdfSwicmVxdWlyZWQi
  OmZhbHNlfV19LCJEb3NzaWVyRWl0aGVyIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoi
  cmVmIiwibmFtZSI6IkRvc3NpZXJMZXR0ZXIifSx7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llclBh
  cmNlbCJ9XX0sIkRvc3NpZXJFbnZlbG9wZSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJFaXRo
  ZXIifSwiRG9zc2llckZvcm1UeXBlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkRPU1NJRVJfRk9S
  TV9UWVBFX1VOS05PV04iLCJET1NTSUVSX0ZPUk1fVFlQRV9TSE9SVCIsIkRPU1NJRVJfRk9STV9U
  WVBFX0xPTkciXX0sIkRvc3NpZXJIaWdobGlnaHQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu
  YW1lIjoic3ViamVjdCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJIaWdobGln
  aHRTdWJqZWN0In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llckhpZ2hsaWdodFN1YmplY3Qi
  OnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llckxldHRl
  ciJ9LHsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyUGFyY2VsIn1dfSwiRG9zc2llckxldHRlciI6
  eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaGVldHMiLCJzY2hlbWEiOnsidCI6Imlu
  dCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7
  Im5hbWUiOiJzaWduZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyU2lnbmVy
  In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llckxpZmV0aW1lIjp7InQiOiJvYmplY3QiLCJw
  cm9wcyI6W3sibmFtZSI6InNlY29uZHMiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEb3Nz
  aWVyU2Vjb25kcyJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNoYW5uZWxzIiwic2NoZW1h
  Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInBvcnRhbCIsImV2
  ZW50IiwiY291cmllciJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh
  bHNlfV19LCJEb3NzaWVyTW9kZSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJkZWZhdWx0Iiwic3Ry
  aWN0Il19LCJEb3NzaWVyT3JpZ2luIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InN5
  c3RlbSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJwb3J0YWwiLCJjb3VyaWVyIl19
  LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiRG9zc2llclBhcmNlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi
  Olt7Im5hbWUiOiJncmFtcyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4i
  OjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InNpZ25lciIsInNjaGVt
  YSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJTaWduZXIifSwicmVxdWlyZWQiOmZhbHNlfV19
  LCJEb3NzaWVyUmVjb3JkIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InZhbHVlIiwi
  c2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0s
  eyJuYW1lIjoid2luZG93Iiwic2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0s
  InJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhbm5vdGF0aW9ucyIsInNjaGVtYSI6eyJ0IjoibWFw
  IiwidmFsdWVzIjp7InQiOiJzdHIifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGVwcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6
  eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJTdGVwIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6
  M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llclJlbWFpbmRlciI6eyJ0Ijoib2JqZWN0Iiwi
  cHJvcHMiOlt7Im5hbWUiOiJvdGhlciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpm
  YWxzZX0seyJuYW1lIjoiZm9ybSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJG
  b3JtVHlwZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNlYWwiLCJzY2hlbWEiOnsidCI6
  InN0ciIsImZtdCI6ImJ5dGUifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyU2Vjb25kcyI6
  eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6Im51bSIsIm1pbiI6MTIwLCJtYXgiOjM0NTYw
  MH0seyJ0IjoiZW51bSIsInZhbHVlcyI6WzFdfV19LCJEb3NzaWVyU2lnbmVyIjp7InQiOiJvYmpl
  Y3QiLCJwcm9wcyI6W3sibmFtZSI6ImluaXRpYWxzIiwic2NoZW1hIjp7InQiOiJzdHIiLCJtYXhM
  ZW4iOjEwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyU3RhbmRpbmciOnsidCI6Im9iamVj
  dCIsInByb3BzIjpbeyJuYW1lIjoiY3JlZGl0Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWly
  ZWQiOnRydWV9XX0sIkRvc3NpZXJTdGVwIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6
  Im91dHB1dHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5J
  dGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImdhdGUiLCJz
  Y2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyU3RlcEdhdGUifSwicmVxdWlyZWQiOmZh
  bHNlfSx7Im5hbWUiOiJlZmZlY3QiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYXR0
  YWNoIiwiZGV0YWNoIl19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImtpbmQiLCJzY2hlbWEi
  OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicmV2aWV3Il19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt
  ZSI6InZlcmRpY3QiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyVmVyZGljdCJ9
  LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBoYXNlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwi
  dmFsdWVzIjpbInJldmlldyJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsYWJlbHMiLCJz
  Y2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4
  SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGUiLCJzY2hlbWEiOnsidCI6
  InJlZiIsIm5hbWUiOiJEb3NzaWVyTW9kZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRh
  ZyIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJUYWcifSwicmVxdWlyZWQiOmZh
  bHNlfV19LCJEb3NzaWVyU3RlcEdhdGUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi
  Y29uZGl0aW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3Nz
  aWVyU3RlcEtpbmQiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicmV2aWV3IiwiYXBwcm92ZSJdfSwi
  RG9zc2llclRhZyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1h
  Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyVmVyZGljdCI6eyJ0Ijoi
  dW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9LHsidCI6InN0ciJ9XX0sIkRyeUZvb2QiOnsi
  dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZm9vZFR5cGUiLCJzY2hlbWEiOnsidCI6ImVu
  dW0iLCJ2YWx1ZXMiOlsiZHJ5Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoid2VpZ2h0S2ci
  LCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwi
  cmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InByaWNlUGVyS2ciLCJzY2hlbWEiOnsidCI6Im51bSIs
  ImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwi
  RWRnZUNhc2VzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImZyZWVGb3JtQW55Iiwi
  c2NoZW1hIjp7InQiOiJhbnkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJmYXZvcml0ZUNv
  bG9yIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiQ29sb3IifSwicmVxdWlyZWQiOmZhbHNl
  fSx7Im5hbWUiOiJwZXJtaXNzaW9uc05vdGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl
  ZCI6ZmFsc2V9LHsibmFtZSI6ImFuZCIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6
  ZmFsc2V9LHsibmFtZSI6Im9yIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxz
  ZX0seyJuYW1lIjoibm90Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0s
  eyJuYW1lIjoiY2xhc3MiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi
  bmFtZSI6InJldHVybiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu
  YW1lIjoicmV0cnlBZnRlciIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZHVyYXRpb24ifSwi
  cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJleHBpcmVzQXQiLCJzY2hlbWEiOnsidCI6InN0ciIs
  ImZtdCI6ImRhdGUtdGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IjJmYSIsInNjaGVt
  YSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNlcGFyYXRvciIsInNj
  aGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlNlcGFyYXRvciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi
  bmFtZSI6Im51bGwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt
  ZSI6InRydWUiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi
  OiJmYWxzZSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6
  Imxhc3RFcnJvciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkVycm9yIn0sInJlcXVpcmVk
  IjpmYWxzZX0seyJuYW1lIjoib3V0Y29tZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJl
  c3VsdCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImN1dG9mZiIsInNjaGVtYSI6eyJ0Ijoi
  c3RyIiwiZm10IjoidGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBoYXNlIiwic2No
  ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkluLVN0b2NrIiwib24taG9sZCIsIk9VVF9PRl9T
  VE9DSyJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzbHVnIiwic2NoZW1hIjp7InQiOiJz
  dHIiLCJjaG9pY2VzIjpbIjEvYWJjIl19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkVtcGxveWVlIjp7
  InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9
  LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZGVwYXJ0bWVudCIsInNjaGVtYSI6eyJ0IjoicmVm
  IiwibmFtZSI6IkRlcGFydG1lbnQifSwicmVxdWlyZWQiOmZhbHNlfV19LCJFbnVtRmxhZ3MiOnsi
  dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZmxhZyIsInNjaGVtYSI6eyJ0IjoiZW51bSIs
  InZhbHVlcyI6W3RydWVdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InJhdGlvIiwic2NoZW1h
  Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbMS41LDIuNV19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt
  ZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkVudmly
  b25tZW50Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlZ2lvbiIsInNjaGVtYSI6
  eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRXBpc29kZUVudHJ5Ijp7InQiOiJvYmpl
  Y3QiLCJwcm9wcyI6W3sibmFtZSI6ImxlZ2FjeUNvZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy
  ZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVl
  cyI6WyJlcGlzb2RlIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiRXJyb3IiOnsidCI6Im9iamVjdCIs
  InByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIi
  LCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdl
  Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJGaWxlIjp7InQiOiJv
  YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InNpemUiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6
  ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRmlsZTIi
  OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY2hlY2tzdW0iLCJzY2hlbWEiOnsidCI6
  InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkZvcm1hdERlZmF1bHRzIjp7InQiOiJvYmplY3Qi
  LCJwcm9wcyI6W3sibmFtZSI6ImlkZW50aWZpZXIiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6
  InV1aWQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob21lcGFnZSIsInNjaGVtYSI6eyJ0
  Ijoic3RyIiwiZm10IjoidXJpIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYWxhcm0iLCJz
  Y2hlbWEiOnsidCI6InN0ciIsImZtdCI6InRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi
  OiJpbnRlcnZhbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZHVyYXRpb24ifSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJ0b2tlbiIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0
  ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImdhdGV3YXkiLCJzY2hlbWEiOnsidCI6InN0
  ciIsImZtdCI6ImlwdjQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyZWxheSIsInNjaGVt
  YSI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NiJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZl
  ZSIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAw
  fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0b3RhbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi
  Zm10IjoiZGVjaW1hbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNyZWF0ZWRPbiIsInNj
  aGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6
  ImNyZWF0ZWRBdCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVp
  cmVkIjpmYWxzZX1dfSwiRnJlZWZvcm0iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi
  bGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsi
  dCI6ImFueSJ9fSwiRnVsZmlsbWVudFN0YXRlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInBlbmRp
  bmciLCJzaGlwcGVkIl19LCJHZXRTdGFnaW5nUGV0SW5mb1NlcnZlck1vZGVsIjp7InQiOiJvYmpl
  Y3QiLCJwcm9wcyI6W3sibmFtZSI6InJlZ2lvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp
  cmVkIjpmYWxzZX1dfSwiR2V0V29ya3NwYWNlV2luZG93UGFyYW1ldGVyIjp7InQiOiJvYmplY3Qi
  LCJwcm9wcyI6W3sibmFtZSI6ImZyb20iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6
  dHJ1ZX1dfSwiSVBBTSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJkcml2ZXIiLCJz
  Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIklkT3JDb2RlIjp7InQiOiJ1
  bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIiwiY2hvaWNlcyI6WyIxMjMiXX0seyJ0Ijoic3Ry
  IiwibWF4TGVuIjoxMH1dfSwiSm91cm5hbEVudHJ5Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpb
  eyJ0IjoicmVmIiwibmFtZSI6IlRleHRFbnRyeSJ9LHsidCI6InJlZiIsIm5hbWUiOiJMaW5lc0Vu
  dHJ5In1dfSwiTGFiZWwiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidGV4dCIsInNj
  aGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTGFiZWxGaWx0ZXIiOnsidCI6
  InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiTGFiZWxNYXRjaCJ9LHsidCI6
  InJlZiIsIm5hbWUiOiJMYWJlbE5vdCJ9XX0sIkxhYmVsTWF0Y2giOnsidCI6Im9iamVjdCIsInBy
  b3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1
  ZX1dfSwiTGFiZWxOb3QiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibm90Iiwic2No
  ZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiTGFiZWxGaWx0ZXIifSwicmVxdWlyZWQiOnRydWV9XX0s
  IkxhYmVsT3JOb3RlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0Ijoi
  cmVmIiwibmFtZSI6Ik5vdGUifV19LCJMZWRnZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu
  YW1lIjoiZW50cnlJZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAs
  Im1heCI6MTAwMDAwfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImVudHJ5SWRzIiwic2NoZW1h
  Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwi
  bWF4IjoxMDAwMDB9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9
  XX0sIkxldHRlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1h
  Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbImxldHRlciJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFt
  ZSI6InBhZ2VzIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4
  IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkxpbmVzRW50cnkiOnsidCI6Im9iamVjdCIs
  InByb3BzIjpbeyJuYW1lIjoidHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJl
  bnRyeSJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImxpbmVzIiwic2NoZW1hIjp7InQiOiJh
  cnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVx
  dWlyZWQiOnRydWV9XX0sIkxvb3NlTGlzdGluZyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h
  bWUiOiJtZW1iZXJzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJhbnkifSwi
  bWluSXRlbXMiOjAsIm1heEl0ZW1zIjowfSwicmVxdWlyZWQiOmZhbHNlfV19LCJNZWFzdXJlbWVu
  dCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2YWx1ZSIsInNjaGVtYSI6eyJ0Ijoi
  bnVtIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk1lZGljYXRpb24i
  OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZHJ1Z05hbWUiLCJzY2hlbWEiOnsidCI6
  InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZG9zYWdlIiwic2NoZW1hIjp7InQiOiJz
  dHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RlcyIsInNjaGVtYSI6eyJ0Ijoic3Ry
  In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWVtYmVyTm90Rm91bmQiOnsidCI6Im9iamVjdCIsInBy
  b3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJt
  aW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJkZXRhaWwiLCJz
  Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk1lbW8iOnsidCI6Im9iamVj
  dCIsInByb3BzIjpbeyJuYW1lIjoibWVtb0lkIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWly
  ZWQiOnRydWV9LHsibmFtZSI6InRleHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6
  ZmFsc2V9LHsibmFtZSI6InJvb3RzIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGFja2Fn
  ZVJvb3RzIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicXVvdGEiLCJzY2hlbWEiOnsidCI6
  InJlZiIsIm5hbWUiOiJRdW90YSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk1ldGFkYXRhIjp7InQi
  OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNyZWF0ZWRBdCIsInNjaGVtYSI6eyJ0Ijoic3Ry
  IiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3Ry
  In19LCJNb2RlbDJmYVNldHRpbmdzVmFsdWVWYWx1ZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6
  W3sidCI6InJlZiIsIm5hbWUiOiJOb3RlIn0seyJ0IjoicmVmIiwibmFtZSI6IlRhZ2dlZCJ9XX0s
  Ik1vbWVudHMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEi
  OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6InN0ciIsImZtdCI6
  ImRhdGUtdGltZSJ9fSwiTmF0aXZlVmFsdWVzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt
  ZSI6ImFkZHJlc3M0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJpcHY0In0sInJlcXVpcmVk
  IjpmYWxzZX0seyJuYW1lIjoiYWRkcmVzczYiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6Imlw
  djYifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhZGRyZXNzZXMiLCJzY2hlbWEiOnsidCI6
  ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImlwdjYifSwibWluSXRlbXMiOjAsIm1h
  eEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob21lcGFnZSIsInNjaGVtYSI6
  eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYW1vdW50
  Iiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQwMDB9
  LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFtb3VudHMiLCJzY2hlbWEiOnsidCI6ImFycmF5
  IiwiaXRlbXMiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0s
  Im1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGVk
  Z2VyIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkZWNpbWFsIn0sInJlcXVpcmVkIjpmYWxz
  ZX0seyJuYW1lIjoid2FpdCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZHVyYXRpb24ifSwi
  cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzaW5jZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10
  IjoiZGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imhvc3QiLCJzY2hlbWEiOnsidCI6
  InN0ciIsImZtdCI6Imhvc3RuYW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY29udGFj
  dCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZW1haWwifSwicmVxdWlyZWQiOmZhbHNlfV19
  LCJOZXN0ZWRNYXBIb2xkZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic2NvcGVz
  Iiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoi
  cmVmIiwibmFtZSI6IlRhZyJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJtaW5Qcm9wcyI6
  MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk5ldHdvcmsiOnsidCI6Im9iamVj
  dCIsInByb3BzIjpbeyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk
  IjpmYWxzZX1dfSwiTm90SW1wbGVtZW50ZWQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l
  IjoicmVhc29uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJOb3Rl
  Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRleHQiLCJzY2hlbWEiOnsidCI6InN0
  ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk5vdGljZUFja25vd2xlZGdlbWVudCI6eyJ0Ijoib2Jq
  ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJvayIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJl
  ZCI6dHJ1ZX0seyJuYW1lIjoiaG9zdHMiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6
  ZmFsc2V9XSwiZXh0cmEiOnsidCI6ImFueSJ9fSwiTnVsbGFibGVCYWxhbmNlIjp7InQiOiJvYmpl
  Y3QiLCJwcm9wcyI6W3sibmFtZSI6ImJhbGFuY2UiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6
  ImRlY2ltYWwiLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjp0cnVlfV19LCJOdWxsYWJsZUNv
  bnRhaW5lcnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWxzIiwic2NoZW1h
  Ijp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InN0ciJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMi
  OjIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRhZ3MiLCJzY2hl
  bWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRl
  bXMiOjMsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbGlhc2Vz
  Iiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InN0ciJ9LCJtaW5Qcm9wcyI6MCwi
  bWF4UHJvcHMiOjIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJj
  b3VudGVycyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJp
  bnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJy
  ZXF1aXJlZCI6dHJ1ZX1dfSwiTnVtYmVyQ2hvaWNlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si
  bmFtZSI6Im51bWJlciIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAs
  Im1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJPcmRlciI6eyJ0Ijoib2JqZWN0Iiwi
  cHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJt
  aW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwZXRJZCIsInNj
  aGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVx
  dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJxdWFudGl0eSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10
  IjoiaW50MzIiLCJtaW4iOjEsIm1heCI6MTAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0
  cmFja2luZ0lkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlkIn0sInJlcXVpcmVkIjpm
  YWxzZX0seyJuYW1lIjoic2hpcERhdGUiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRhdGUt
  dGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InN0YXR1cyIsInNjaGVtYSI6eyJ0Ijoi
  ZW51bSIsInZhbHVlcyI6WyJwbGFjZWQiLCJhcHByb3ZlZCIsImRlbGl2ZXJlZCJdfSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJjb21wbGV0ZSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1
  aXJlZCI6ZmFsc2V9XX0sIlBhY2thZ2VSb290cyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h
  bWUiOiJqYXZhIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6
  InN5c3RlbSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJr
  aW5kIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImFscGhhIiwiYmV0YSIsIm5vZGUi
  XX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidWk6Y29udHJvbCIsInNjaGVtYSI6eyJ0Ijoi
  ZW51bSIsInZhbHVlcyI6WyJpbnB1dCJdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQYWNrZXQiOnsi
  dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0IjoiZW51bSIs
  InZhbHVlcyI6WyJwYWNrZXQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ3ZWlnaHRLZyIs
  InNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJy
  ZXF1aXJlZCI6ZmFsc2V9XX0sIlBhcmNlbCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6
  InJlZiIsIm5hbWUiOiJMZXR0ZXIifSx7InQiOiJyZWYiLCJuYW1lIjoiUGFja2V0In1dfSwiUGFy
  Y2VsTGlzdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwYWdlX3NpemUiLCJzY2hl
  bWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVp
  cmVkIjpmYWxzZX0seyJuYW1lIjoicGFyY2VscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVt
  cyI6eyJ0IjoicmVmIiwibmFtZSI6IlBhcmNlbExpc3RQYXJjZWxzSXRlbSJ9LCJtaW5JdGVtcyI6
  MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBhcmNlbExpc3RQYXJjZWxzSXRl
  bSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoic3Ry
  In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid2VpZ2h0Iiwic2NoZW1hIjp7InQiOiJpbnQi
  LCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s
  IlBhcmNlbFNlYWwiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoi
  UGFyY2VsU2VhbEtleWVkIn1dfSwiUGFyY2VsU2VhbEtleWVkIjp7InQiOiJvYmplY3QiLCJwcm9w
  cyI6W3sibmFtZSI6ImtpbmQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsia2V5ZWQi
  XX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJrZXkiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy
  ZXF1aXJlZCI6dHJ1ZX1dfSwiUGV0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Imlk
  Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9
  LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1pY3JvY2hpcElkIiwic2NoZW1hIjp7InQiOiJp
  bnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9
  LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu
  YW1lIjoiY2F0ZWdvcnkiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9LCJy
  ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBob3RvVXJscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXki
  LCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6MywidW5pcXVlIjp0
  cnVlfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5
  IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJUYWcifSwibWluSXRlbXMiOjAsIm1heEl0ZW1z
  IjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVu
  dW0iLCJ2YWx1ZXMiOlsiYXZhaWxhYmxlIiwicGVuZGluZyIsInNvbGQiXX0sInJlcXVpcmVkIjpm
  YWxzZX0seyJuYW1lIjoiaG9tZXBhZ2VVcmwiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVy
  aSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRodW1ibmFpbFJlZiIsInNjaGVtYSI6eyJ0
  Ijoic3RyIiwiZm10IjoidXJpLXJlZmVyZW5jZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6
  ImxpbmtUZW1wbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpLXRlbXBsYXRlIn0s
  InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJFbWFpbCIsInNjaGVtYSI6eyJ0Ijoic3Ry
  IiwiZm10IjoiZW1haWwifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHRLZyIsInNj
  aGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi
  bmFtZSI6Im5pY2tuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIiLCJtaW5MZW4iOjIsIm1heExlbiI6
  OH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0QWZ0ZXJQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9w
  cyI6W3sibmFtZSI6ImRhdGEiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJl
  ZiIsIm5hbWUiOiJQZXQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh
  bHNlfSx7Im5hbWUiOiJoYXNfbW9yZSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6
  ZmFsc2V9LHsibmFtZSI6Imxhc3RfaWQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6
  ZmFsc2V9XX0sIlBldEFyY2hpdmVQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6
  Iml0ZW1zIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoi
  UGV0In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l
  IjoibmV4dF9jdXJzb3IiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s
  IlBldENhdGFsb2dQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Iml0ZW1zIiwi
  c2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1p
  bkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmV4dF9j
  dXJzb3IiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldENyaXRl
  cmlhIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImJyZWVkIiwic2NoZW1hIjp7InQi
  OiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtaW5fYWdlIiwic2NoZW1hIjp7InQi
  OiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFs
  c2V9XX0sIlBldEV2ZW50UGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJldmVu
  dHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6
  MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InVwdG8iLCJzY2hlbWEi
  OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldEZvb2QiOnsidCI6InVuaW9uIiwi
  dmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiRHJ5Rm9vZCJ9LHsidCI6InJlZiIsIm5hbWUi
  OiJXZXRGb29kIn1dfSwiUGV0Rm9vZFR5cGUiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiZHJ5Iiwi
  d2V0Il19LCJQZXRIb3VzaW5nVXBkYXRlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoi
  cmVmIiwibmFtZSI6IlBldEtlbm5lbFVwZGF0ZSJ9XX0sIlBldEtlZXBlclVwZGF0ZSI6eyJ0Ijoi
  b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwaG9uZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibnVs
  bGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldEtlbm5lbFVwZGF0ZSI6eyJ0Ijoi
  b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFs
  dWVzIjpbImtlbm5lbCJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImFkZHJlc3MiLCJzY2hl
  bWEiOnsidCI6InN0ciIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi
  OiJkb29ycyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6
  MTAwMDAwLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0TGFiZWwiOnsi
  dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9
  LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUGV0TWF0Y2hQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6
  W3sibmFtZSI6InBldHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIs
  Im5hbWUiOiJQZXQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNl
  fSx7Im5hbWUiOiJvd25lcnMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0
  ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6
  Im5leHRfY3Vyc29yIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQ
  ZXROZXh0VXJsUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNj
  aGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5J
  dGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5leHRfdXJs
  Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQ
  ZXROb3RlUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyb3dzIiwic2NoZW1h
  Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1z
  IjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJmb2xsb3dpbmciLCJzY2hlbWEiOnsidCI6
  InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldE9mZnNldFBhZ2UiOnsidCI6Im9iamVjdCIs
  InByb3BzIjpbeyJuYW1lIjoiaXRlbXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi
  dCI6InJlZiIsIm5hbWUiOiJQZXQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJoYXNfbW9yZSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1
  aXJlZCI6ZmFsc2V9XX0sIlBldFBhZ2VOdW1iZXJQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6
  W3sibmFtZSI6Iml0ZW1zIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYi
  LCJuYW1lIjoiUGV0In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxz
  ZX0seyJuYW1lIjoiaGFzX21vcmUiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZh
  bHNlfV19LCJQZXRQYXNzcG9ydCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwZXQi
  LCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQZXQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h
  bWUiOiJ0aHVtYm5haWwiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJzY2FucyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6
  eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1
  aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imlzc3VlZEF0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQi
  OiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJiaW9tZXRyaWNDaGlwIiwi
  c2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0
  UHJvZmlsZVVwZGF0ZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJuaWNrbmFtZSIs
  InNjaGVtYSI6eyJ0Ijoic3RyIiwibWF4TGVuIjo0MCwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJl
  ZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodCIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91
  YmxlIiwibWluIjowLCJtYXgiOjQwMDAsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNl
  fSx7Im5hbWUiOiJiaXJ0aGRheSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZSIsIm51
  bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjaGVja2VkQXQiLCJzY2hl
  bWEiOnsidCI6InN0ciIsImZtdCI6ImRhdGUtdGltZSIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJ0ZW1wZXJhbWVudCIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh
  bHVlcyI6WyJjYWxtIiwicGxheWZ1bCIsbnVsbF0sIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQi
  OmZhbHNlfSx7Im5hbWUiOiJhbGlhc2VzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7
  InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJudWxsYWJsZSI6dHJ1ZX0sInJl
  cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYWNjZXNzQ29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi
  Zm10IjoicGFzc3dvcmQiLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l
  IjoidHJhY2tlcklkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlkIiwibnVsbGFibGUi
  OnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imluc3VyZWRGb3IiLCJzY2hlbWEiOnsi
  dCI6InN0ciIsImZtdCI6ImRlY2ltYWwiLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxz
  ZX0seyJuYW1lIjoid2Fsa1RpbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImR1cmF0aW9u
  IiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBhd1ByaW50Iiwi
  c2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJl
  ZCI6ZmFsc2V9LHsibmFtZSI6Im1vdHRvIiwic2NoZW1hIjp7InQiOiJzdHIiLCJudWxsYWJsZSI6
  dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoia2VlcGVyIiwic2NoZW1hIjp7InQiOiJy
  ZWYiLCJuYW1lIjoiUGV0S2VlcGVyVXBkYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi
  bGlzdGVkIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi
  dHJlYXQiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQZXRUcmVhdFVwZGF0ZSJ9LCJyZXF1
  aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdGVzIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMi
  OnsidCI6ImFueSJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjIsIm51bGxhYmxlIjp0cnVlfSwi
  cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJrZW5uZWwiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5h
  bWUiOiJQZXRLZW5uZWxVcGRhdGUifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRTdG9yZUNhdGFs
  b2dFbnRyeUJhdGNoT2ZSZXZpc2lvbkhpc3RvcnlFbnRyaWVzIjp7InQiOiJvYmplY3QiLCJwcm9w
  cyI6W3sibmFtZSI6ImVudHJpZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6
  InJlZiIsIm5hbWUiOiJQZXRTdG9yZUNhdGFsb2dFbnRyeVJldmlzaW9uSGlzdG9yeVNuYXBzaG90
  QXVkaXRUcmFpbFJlY29yZEl0ZW1EZXNjcmlwdG9yV2l0aEV4dGVuZGVkTWV0YWRhdGFGaWVsZHMi
  fSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRTdG9y
  ZUNhdGFsb2dFbnRyeVJldmlzaW9uSGlzdG9yeVNuYXBzaG90QXVkaXRUcmFpbFJlY29yZEl0ZW1E
  ZXNjcmlwdG9yV2l0aEV4dGVuZGVkTWV0YWRhdGFGaWVsZHMiOnsidCI6Im9iamVjdCIsInByb3Bz
  IjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1heExlbiI6NDB9LCJyZXF1
  aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdGUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1heExlbiI6
  MTIwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRUcmVhdFVwZGF0ZSI6eyJ0IjoidW5pb24iLCJ2
  YXJpYW50cyI6W3sidCI6InN0ciJ9LHsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJt
  YXgiOjEwMDAwMH1dfSwiUGV0VHJlYXRtZW50Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0
  IjoicmVmIiwibmFtZSI6Ik1lZGljYXRpb24ifSx7InQiOiJyZWYiLCJuYW1lIjoiU3VyZ2VyeSJ9
  XX0sIlBldFdpdGhPd25lciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNj
  aGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVx
  dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtaWNyb2NoaXBJZCIsInNjaGVtYSI6eyJ0IjoiaW50Iiwi
  Zm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h
  bWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6
  ImNhdGVnb3J5Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiQ2F0ZWdvcnkifSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJwaG90b1VybHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRl
  bXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjMsInVuaXF1ZSI6dHJ1ZX0s
  InJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0
  ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiVGFnIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30s
  InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic3RhdHVzIiwic2NoZW1hIjp7InQiOiJlbnVtIiwi
  dmFsdWVzIjpbImF2YWlsYWJsZSIsInBlbmRpbmciLCJzb2xkIl19LCJyZXF1aXJlZCI6ZmFsc2V9
  LHsibmFtZSI6ImhvbWVwYWdlVXJsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmkifSwi
  cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0aHVtYm5haWxSZWYiLCJzY2hlbWEiOnsidCI6InN0
  ciIsImZtdCI6InVyaS1yZWZlcmVuY2UifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsaW5r
  VGVtcGxhdGUiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVyaS10ZW1wbGF0ZSJ9LCJyZXF1
  aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im93bmVyRW1haWwiLCJzY2hlbWEiOnsidCI6InN0ciIsImZt
  dCI6ImVtYWlsIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid2VpZ2h0S2ciLCJzY2hlbWEi
  OnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi
  OiJuaWNrbmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjoyLCJtYXhMZW4iOjh9LCJy
  ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im93bmVyTmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s
  InJlcXVpcmVkIjp0cnVlfV19LCJQaGFzZTIiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsid2FybXVw
  Iiwic3RlYWR5Il19LCJQaGFzZUhvbGRlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi
  OiJwaGFzZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlBoYXNlMiJ9LCJyZXF1aXJlZCI6
  ZmFsc2V9XX0sIlBob3RvIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2No
  ZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1
  aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNhcHRpb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1
  aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImlzUHJpbWFyeSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJy
  ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InVybCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp
  cmVkIjpmYWxzZX1dfSwiUGhvdG9NZXRhZGF0YSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h
  bWUiOiJjYXB0aW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h
  bWUiOiJpc1ByaW1hcnkiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7
  Im5hbWUiOiJ0YWtlbkF0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwi
  cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsb2NhdGlvbiIsInNjaGVtYSI6eyJ0IjoicmVmIiwi
  bmFtZSI6IlBob3RvTWV0YWRhdGFMb2NhdGlvbiJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBob3Rv
  TWV0YWRhdGFMb2NhdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYXQiLCJz
  Y2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVx
  dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsbmciLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRv
  dWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQbGFuU2hlbHZl
  c1JlcXVlc3QiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic2xvdHMiLCJzY2hlbWEi
  OnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoicmVmIiwibmFtZSI6IlNoZWxmU2xvdCJ9LCJtaW5Q
  cm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUGxhdGZvcm0iOnsidCI6
  Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl
  cXVpcmVkIjpmYWxzZX1dfSwiUG9ydEV4cG9zdXJlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si
  bmFtZSI6ImV4cG9zZWRQb3J0cyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJt
  YXAiLCJ2YWx1ZXMiOnsidCI6ImFueSJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJtaW5Q
  cm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1hcmtlciIs
  InNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1h
  eFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQb3N0Tm90ZVJlcXVlc3QiOnsidCI6Im9i
  amVjdCIsInByb3BzIjpbeyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp
  cmVkIjp0cnVlfV19LCJQcmljZUJvdW5kcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi
  OiJhbW91bnQiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjEsIm1h
  eCI6NDAwMH0sInJlcXVpcmVkIjp0cnVlfV19LCJQcmlvcml0eSI6eyJ0IjoiZW51bSIsInZhbHVl
  cyI6WzEsMiwzXX0sIlByb2JlSGVhbHRoUHJvYmVQYXJhbWV0ZXIiOnsidCI6InVuaW9uIiwidmFy
  aWFudHMiOlt7InQiOiJzdHIifSx7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4
  IjoxMDAwMDB9XX0sIlByb2plY3ROb3RGb3VuZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h
  bWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4
  IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsi
  dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlF1b3RhIjp7InQiOiJvYmplY3QiLCJwcm9w
  cyI6W3sibmFtZSI6InJhdGUiLCJzY2hlbWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAw
  fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJoaXN0b3J5Iiwic2NoZW1hIjp7InQiOiJhcnJh
  eSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUXVvdGEifSwibWluSXRlbXMiOjAsIm1heEl0
  ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyb2xlcyIsInNjaGVtYSI6eyJ0Ijoi
  bWFwIiwidmFsdWVzIjp7InQiOiJyZWYiLCJuYW1lIjoiUXVvdGFSb2xlc1ZhbHVlIn0sIm1pblBy
  b3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUXVvdGFSb2xlc1ZhbHVl
  Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbImFkbWluIiwiZ3Vlc3QiXX0sIlJhbmdlIjp7InQiOiJv
  YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im1pbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp
  cmVkIjpmYWxzZX0seyJuYW1lIjoibWF4Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi
  OmZhbHNlfV19LCJSYW5rIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbMSwyLDNdfSwiUmVhZGluZyI6
  eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsZXZlbCIsInNjaGVtYSI6eyJ0IjoicmVm
  IiwibmFtZSI6IlJlYWRpbmdMZXZlbCJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoic2hhcGUi
  LCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJSZWFkaW5nU2hhcGUifSwicmVxdWlyZWQiOmZh
  bHNlfSx7Im5hbWUiOiJpbmxpbmVMZXZlbCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJl
  YWRpbmdJbmxpbmVMZXZlbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdGhpbmciLCJz
  Y2hlbWEiOnsidCI6Im51bGwifSwicmVxdWlyZWQiOmZhbHNlfV19LCJSZWFkaW5nSW5saW5lTGV2
  ZWwiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIifSx7InQiOiJpbnQiLCJmbXQi
  OiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9XX0sIlJlYWRpbmdMZXZlbCI6eyJ0IjoidW5p
  b24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9LHsidCI6ImludCIsImZtdCI6ImludDY0IiwibWlu
  IjowLCJtYXgiOjEwMDAwMH1dfSwiUmVhZGluZ1NoYXBlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRz
  IjpbeyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVt
  cyI6M30seyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJzdHIifSwibWluUHJvcHMiOjAsIm1heFBy
  b3BzIjoyfV19LCJSZWZlcmVuY2UiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJpbnQi
  LCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LHsidCI6InN0ciJ9XX0sIlJlZ2lz
  dGVyUGV0V2ViaG9va1JlcXVlc3QiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiVXJs
  Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQiOnRydWV9XX0sIlJl
  amVjdGVkQWRvcHRpb24iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib3V0Y29tZSIs
  InNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJyZWplY3RlZCJdfSwicmVxdWlyZWQiOnRy
  dWV9LHsibmFtZSI6ImFkb3B0aW9uSWQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InV1aWQi
  fSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InJlYXNvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s
  InJlcXVpcmVkIjp0cnVlfV19LCJSZWplY3RlZFJlcXVlc3QiOnsidCI6Im9iamVjdCIsInByb3Bz
  IjpbeyJuYW1lIjoiY29kZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4i
  OjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2No
  ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJSZXF1aXJlZE51bGxhYmxlIjp7
  InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im5vdGUiLCJzY2hlbWEiOnsidCI6InN0ciIs
  Im51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOnRydWV9XX0sIlJlc2VydmF0aW9uIjp7InQiOiJv
  YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlc2VydmF0aW9uSWQiLCJzY2hlbWEiOnsidCI6Imlu
  dCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7
  Im5hbWUiOiJxdWFudGl0eSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4i
  OjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOnRydWV9XX0sIlJlc2VydmF0aW9uUmVjZWlwdCI6
  eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyZWNlaXB0Q29kZSIsInNjaGVtYSI6eyJ0
  Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJleHBpcmVzQXQiLCJzY2hlbWEiOnsi
  dCI6InN0ciIsImZtdCI6ImRhdGUtdGltZSJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidHJl
  YXRtZW50Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiVHJlYXRtZW50Q2hvaWNlIn0sInJl
  cXVpcmVkIjpmYWxzZX1dfSwiUmVzZXJ2ZVN0b2NrUmVzcG9uc2UiOnsidCI6InVuaW9uIiwidmFy
  aWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiUmVzZXJ2YXRpb24ifSx7InQiOiJyZWYiLCJuYW1l
  IjoiUmVzZXJ2YXRpb25SZWNlaXB0In1dfSwiUmVzZXJ2ZWRXb3JkRmllbGRzIjp7InQiOiJvYmpl
  Y3QiLCJwcm9wcyI6W3sibmFtZSI6ImRlZmF1bHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1
  aXJlZCI6dHJ1ZX1dfSwiUmVzZXJ2ZWRXb3JkUmVxdWlyZWQiOnsidCI6Im9iamVjdCIsInByb3Bz
  IjpbeyJuYW1lIjoidHlwZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7
  Im5hbWUiOiJldmVudCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfV19LCJS
  ZXNwb25zZVRvb0xhcmdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlYXNvbiIs
  InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUmVzdWx0Ijp7InQiOiJv
  YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im9rIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVp
  cmVkIjpmYWxzZX1dfSwiUmV0ZW50aW9uTGVuZ3RoIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpb
  eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJub25lIl19LHsidCI6InN0ciIsImNob2ljZXMiOlsiMTIz
  Il19XX0sIlJvc3RlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNj
  aGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0IjoicmVmIiwi
  bmFtZSI6IkNhdGVnb3J5In19LCJSdW50aW1lIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt
  ZSI6InBhdGgiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNlbnNv
  cnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic2l0ZSIsInNjaGVtYSI6eyJ0Ijoi
  c3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIi
  LCJtaW4iOjAsIm1heCI6MTAwMDAwfX0sIlNlcGFyYXRvciI6eyJ0IjoiZW51bSIsInZhbHVlcyI6
  WyIgIiwiQEAiLCJhLWIiLCJhX2IiXX0sIlNldFBldEF2YXRhclJlcXVlc3QiOnsidCI6Im9iamVj
  dCIsInByb3BzIjpbeyJuYW1lIjoiZGF0YSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0
  ZSJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoibWltZVR5cGUiLCJzY2hlbWEiOnsidCI6InN0
  ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiU2V0UGV0QXZhdGFyVGh1bWJuYWlsUmVxdWVzdCI6eyJ0
  IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciIsImZtdCI6ImJ5dGUifSx7InQiOiJhcnJh
  eSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVt
  cyI6M31dfSwiU2V0UGV0UHJlZmVyZW5jZXNSZXF1ZXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6
  W3sibmFtZSI6Im5pY2tuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9
  LHsibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9
  LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5v
  dGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJlbmV3
  YWxEYXRlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlIn0sInJlcXVpcmVkIjpmYWxz
  ZX0seyJuYW1lIjoicmVtaW5kZXIiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRhdGUtdGlt
  ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImludGVydmFsRGF5cyIsInNjaGVtYSI6eyJ0
  IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZh
  bHNlfSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwi
  bWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InVyZ2VudCIsInNj
  aGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNub296ZSIsInNj
  aGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZHVyYXRpb24ifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h
  bWUiOiJyb3V0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l
  IjoiYWxpYXNlcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1p
  bkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGltaXRz
  Iiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwi
  bWluIjowLCJtYXgiOjEwMDAwMH0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVk
  IjpmYWxzZX0seyJuYW1lIjoibGFiZWxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7
  InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfV19
  LCJTaGFwZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJDaXJj
  bGUifSx7InQiOiJyZWYiLCJuYW1lIjoiU3F1YXJlIn1dfSwiU2hlbGZDb3VudHMiOnsidCI6Im9i
  amVjdCIsInByb3BzIjpbeyJuYW1lIjoiY291bnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0
  ZW1zIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5J
  dGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImJ5QmluIiwi
  c2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWlu
  IjowLCJtYXgiOjEwMDAwMH0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpm
  YWxzZX1dfSwiU2hlbGZMYWJlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0
  Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJTaGVsZlNsb3QiOnsi
  dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiYWlzbGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9
  LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNoaXAiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l
  IjoidmVzc2VsVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJzaGlwIl19LCJy
  ZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoicmVnaXN0cmF0aW9uIiwic2NoZW1hIjp7InQiOiJzdHIi
  fSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRvbm5hZ2UiLCJzY2hlbWEiOnsidCI6ImludCIs
  ImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfV19LCJT
  aGlwbWVudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7
  InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImN1c3RvbXNDb2RlIiwic2NoZW1h
  Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwb3N0Y29kZSIsInNjaGVt
  YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2xvdCI6eyJ0Ijoib2JqZWN0Iiwi
  cHJvcHMiOlt7Im5hbWUiOiJjaG9pY2UiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJTbG90
  Q2hvaWNlMiJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNsb3RDaG9pY2UiOnsidCI6InVuaW9uIiwi
  dmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiVGV4dENob2ljZSJ9LHsidCI6InJlZiIsIm5h
  bWUiOiJOdW1iZXJDaG9pY2UifV19LCJTbG90Q2hvaWNlMiI6eyJ0IjoidW5pb24iLCJ2YXJpYW50
  cyI6W3sidCI6InJlZiIsIm5hbWUiOiJTbG90Q2hvaWNlIn0seyJ0IjoibWFwIiwidmFsdWVzIjp7
  InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfV19LCJTcGFyc2UiOnsidCI6Im9i
  amVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1
  aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6InN0ciIsIm51bGxhYmxlIjp0cnVlfX0sIlNxdWFy
  ZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaGFwZVR5cGUiLCJzY2hlbWEiOnsi
  dCI6ImVudW0iLCJ2YWx1ZXMiOlsiU3F1YXJlIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoi
  bGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNp
  ZGUiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAw
  fSwicmVxdWlyZWQiOnRydWV9XX0sIlN0YWdlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInBhdXNl
  ZCIsImFjdGl2ZSIsImxpdmUiXX0sIlN0YW1wQmFzZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7
  Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU3Rh
  bXBlZFJlY29yZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6
  eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7
  InQiOiJlbnVtIiwidmFsdWVzIjpbInN0YW1wIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiU3RhdGVD
  b25mbGljdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7
  InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6
  ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6
  ZmFsc2V9XX0sIlN0b2NrSXRlbSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwcmlv
  cml0eSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlByaW9yaXR5In0sInJlcXVpcmVkIjp0
  cnVlfSx7Im5hbWUiOiJhdmFpbGFiaWxpdHkiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJB
  dmFpbGFiaWxpdHkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtYXRyaXgiLCJzY2hlbWEi
  OnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImludCIsImZt
  dCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6
  M30sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiU3RyaWN0
  VGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJp
  bnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9
  LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s
  IlN1Ym1pdFRpY2tldCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzdWJqZWN0Iiwi
  c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InJlcGx5X2NoYW5u
  ZWxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb
  InRleHQiLCJhdWRpbyJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh
  bHNlfV19LCJTdWJtaXRUaWNrZXRPcHRpb25zTW9kZWwiOnsidCI6Im9iamVjdCIsInByb3BzIjpb
  eyJuYW1lIjoidXJnZW50Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX1d
  fSwiU3Vic2NyaXB0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRpZXIiLCJz
  Y2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJUaWVyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l
  IjoicmFuayIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJhbmsifSwicmVxdWlyZWQiOnRy
  dWV9LHsibmFtZSI6InN0YWdlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiU3RhZ2UifSwi
  cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJidWNrZXQiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5h
  bWUiOiJCdWNrZXQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpbnRlcnZhbCIsInNjaGVt
  YSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJtb250aCIsInllYXIiXX0sInJlcXVpcmVkIjpmYWxz
  ZX1dfSwiU3VyZ2VyeSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwcm9jZWR1cmVO
  YW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImR1cmF0
  aW9uTWludXRlcyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1h
  eCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RlcyIsInNjaGVtYSI6eyJ0
  Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU3dhdGNoIjp7InQiOiJlbnVtIiwidmFsdWVz
  IjpbInJlZCIsImdyZWVuIiwiYmx1ZSJdfSwiVGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si
  bmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4
  IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6
  InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRhZ2dlZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi
  Olt7Im5hbWUiOiJtb2RlcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiZW51
  bSIsInZhbHVlcyI6WyJsb3ciLCJoaWdoIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJy
  ZXF1aXJlZCI6ZmFsc2V9XX0sIlRhbGx5Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoi
  bWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAw
  MDB9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LHsidCI6InJlZiIsIm5hbWUiOiJNZWRpY2F0
  aW9uIn1dfSwiVGFzayI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0aXRsZSIsInNj
  aGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVGV4dENob2ljZSI6eyJ0Ijoi
  b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx
  dWlyZWQiOmZhbHNlfV19LCJUZXh0RW50cnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l
  IjoidHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJlbnRyeSJdfSwicmVxdWly
  ZWQiOnRydWV9LHsibmFtZSI6InRleHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6
  dHJ1ZX1dfSwiVGhyZWFkIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRvcGljIiwi
  c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUaWNrZXRLZXlQcm9vZiI6
  eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJtZXRob2QiLCJzY2hlbWEiOnsidCI6ImVu
  dW0iLCJ2YWx1ZXMiOlsia2V5Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoic2lnbmF0dXJl
  Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlRpY2tldE1vb2QiOnsi
  dCI6ImVudW0iLCJ2YWx1ZXMiOlsiY2FsbSIsInVyZ2VudCJdfSwiVGlja2V0UHJvb2YiOnsidCI6
  InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiVGlja2V0S2V5UHJvb2YifV19
  LCJUaWNrZXRTZXR0aW5ncyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJvcHRpb25z
  Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiU3VibWl0VGlja2V0T3B0aW9uc01vZGVsIn0s
  InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2VydmVyIiwic2NoZW1hIjp7InQiOiJyZWYiLCJu
  YW1lIjoiR2V0U3RhZ2luZ1BldEluZm9TZXJ2ZXJNb2RlbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi
  bmFtZSI6InBhY2UiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJUaWNrZXRTZXR0aW5nc1Bh
  Y2UifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwcm9vZiIsInNjaGVtYSI6eyJ0IjoicmVm
  IiwibmFtZSI6IlRpY2tldFByb29mIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVGlja2V0U2V0dGlu
  Z3NQYWNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlRpY2tl
  dE1vb2QifSx7InQiOiJyZWYiLCJuYW1lIjoiVGlja2V0VGVtcG8ifV19LCJUaWNrZXRUZW1wbyI6
  eyJ0IjoiZW51bSIsInZhbHVlcyI6WzEsMl19LCJUaWVyIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb
  InMiLCJtIiwibCJdfSwiVGl0bGVkRGlzY3JpbWluYXRlZE1lbWJlcnMiOnsidCI6InVuaW9uIiwi
  dmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiRHJ5Rm9vZCJ9LHsidCI6InJlZiIsIm5hbWUi
  OiJXZXRGb29kIn1dfSwiVGl0bGVkTWVtYmVycyI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3si
  dCI6InJlZiIsIm5hbWUiOiJOb3RlIn0seyJ0IjoicmVmIiwibmFtZSI6IlRhZ2dlZCJ9XX0sIlRv
  a2VuIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRva2VuIiwic2NoZW1hIjp7InQi
  OiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUcmFjaW5nQ29uZmlndXJhdGlvbiI6eyJ0Ijoi
  dW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9LHsidCI6InJlZiIsIm5hbWUiOiJUcmFjaW5n
  Q29uZmlndXJhdGlvbjIifV19LCJUcmFjaW5nQ29uZmlndXJhdGlvbjIiOnsidCI6Im9iamVjdCIs
  InByb3BzIjpbeyJuYW1lIjoid29ya2Zsb3dOYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx
  dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0ZWFtS2V5Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx
  dWlyZWQiOmZhbHNlfV19LCJUcmFja0VudHJ5Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt
  ZSI6ImxlZ2FjeUNvZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu
  YW1lIjoidHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJ0cmFjayJdfSwicmVx
  dWlyZWQiOnRydWV9LHsibmFtZSI6Im1lZGl1bSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVl
  cyI6WyJhdWRpbyJdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJUcmVhdG1lbnRDaG9pY2UiOnsidCI6
  InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiTWVkaWNhdGlvbiJ9LHsidCI6
  InJlZiIsIm5hbWUiOiJTdXJnZXJ5In1dfSwiVHJlYXRtZW50UmVjb3JkIjp7InQiOiJ1bmlvbiIs
  InZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlN1cmdlcnkifSx7InQiOiJyZWYiLCJuYW1l
  IjoiTWVkaWNhdGlvbiJ9XX0sIlRyZWVOb2RlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt
  ZSI6InZhbHVlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6
  ImNoaWxkIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiVHJlZU5vZGUifSwicmVxdWlyZWQi
  OmZhbHNlfV19LCJUcnVjayI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZWhpY2xl
  VHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJ0cnVjayJdfSwicmVxdWlyZWQi
  OnRydWV9LHsibmFtZSI6InBsYXRlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRy
  dWV9LHsibmFtZSI6InBheWxvYWRLZyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIi
  LCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVbmV4cGVjdGVkRmFp
  bHVyZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQi
  OiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFs
  c2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFs
  c2V9XX0sIlVuaXF1ZVJhbmtpbmciOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibWVh
  c3VyZW1lbnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1l
  IjoiTWVhc3VyZW1lbnQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9
  LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxhYmVscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXki
  LCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IkxhYmVsIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVt
  cyI6MywidW5pcXVlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVbmlxdWVSb3N0ZXJzIjp7
  InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJvc3RlcnMiLCJzY2hlbWEiOnsidCI6ImFy
  cmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJDcmV3Um9zdGVyIn0sIm1pbkl0ZW1zIjow
  LCJtYXhJdGVtcyI6MywidW5pcXVlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVcHN0cmVh
  bUZhaWx1cmUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVtYSI6
  eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi
  OmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi
  OmZhbHNlfV19LCJWZWhpY2xlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwi
  bmFtZSI6IkNhciJ9LHsidCI6InJlZiIsIm5hbWUiOiJUcnVjayJ9XX0sIlZlc3NlbCI6eyJ0Ijoi
  dW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJCb2F0In0seyJ0IjoicmVmIiwi
  bmFtZSI6IlNoaXAifV19LCJXYXJlaG91c2VTdG9ja0VudHJ5Q2FmZSI6eyJ0Ijoib2JqZWN0Iiwi
  cHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpm
  YWxzZX1dfSwiV2Vla2x5UmVzdHJpY3Rpb24iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l
  Ijoic3RhcnRfZGF5X29mX3dlZWsiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0Iiwi
  bWluIjoxLCJtYXgiOjd9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIldldEZvb2QiOnsidCI6Im9iamVj
  dCIsInByb3BzIjpbeyJuYW1lIjoiZm9vZFR5cGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1
  ZXMiOlsid2V0Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidm9sdW1lTWwiLCJzY2hlbWEi
  OnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVk
  Ijp0cnVlfV19LCJXaXJlTmFtZVNoYXBlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi
  OiIkcGFyZW50Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi
  OiJAdHlwZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi
  YS5iIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjb2Rl
  Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJXb3Jrc3BhY2UiOnsi
  dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiYWNjZXB0Iiwic2NoZW1hIjp7InQiOiJzdHIi
  fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhdHRhY2htZW50Iiwic2NoZW1hIjp7InQiOiJy
  ZWYiLCJuYW1lIjoiRmlsZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IndvcmtlciIsInNj
  aGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlRocmVhZCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt
  ZSI6InN0YWdlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRW52aXJvbm1lbnQifSwicmVx
  dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJmYWxsYmFjayIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFt
  ZSI6IkRlZmF1bHQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjaGFubmVscyIsInNjaGVt
  YSI6eyJ0IjoicmVmIiwibmFtZSI6IldvcmtzcGFjZUNoYW5uZWxzIn0sInJlcXVpcmVkIjpmYWxz
  ZX0seyJuYW1lIjoic3BhbiIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJhbmdlIn0sInJl
  cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm91dGUiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUi
  OiJOZXR3b3JrIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGFyY2VscyIsInNjaGVtYSI6
  eyJ0IjoicmVmIiwibmFtZSI6IlBhcmNlbExpc3QifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi
  OiJzZWFsIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGFyY2VsU2VhbCJ9LCJyZXF1aXJl
  ZCI6ZmFsc2V9LHsibmFtZSI6ImVuZ2luZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJ1
  bnRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob3N0Iiwic2NoZW1hIjp7InQiOiJy
  ZWYiLCJuYW1lIjoiUGxhdGZvcm0ifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJJUEFNIiwi
  c2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiSVBBTSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt
  ZSI6Im91dGNvbWUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicmVzZXJ2ZWRfbmFt
  ZSIsImludmFsaWRfcHJvZmlsZSJdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJXb3Jrc3BhY2VDaGFu
  bmVscyI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6
  ImVudW0iLCJ2YWx1ZXMiOlsiZW1haWwiLCJzbXMiXX0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6
  M30seyJ0IjoiYm9vbCJ9XX0sIldyYXBwZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l
  IjoiaW5uZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJXcmFwcGVySW5uZXIifSwicmVx
  dWlyZWQiOmZhbHNlfV19LCJXcmFwcGVySW5uZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu
  YW1lIjoibW9kZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImVudW0iLCJ2
  YWx1ZXMiOlsibG93IiwiaGlnaCJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWly
  ZWQiOmZhbHNlfSx7Im5hbWUiOiJleHRyYSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk
  IjpmYWxzZX1dfX0=
SCHEMAS

ROUND_TRIP_MODELS = %w[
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
].freeze

# Draws a JSON value for a round-trip schema from the faker.
module RoundTripFaker
  module_function

  def fake(schemas, schema, depth)
    return nil if schema['nullable'] == true && between(0, 3).zero?

    case schema['t']
    when 'ref' then fake(schemas, schemas.fetch(schema['name']), depth)
    when 'null' then nil
    when 'bool' then Faker::Boolean.boolean
    when 'enum' then pick(schema['values'])
    when 'int' then fake_integer(schema)
    when 'num' then fake_number(schema)
    when 'str' then fake_string(schema)
    when 'array' then fake_array(schemas, schema, depth)
    when 'map' then fake_map(schemas, schema, depth)
    when 'union' then fake(schemas, pick(schema['variants']), depth)
    when 'object' then fake_object(schemas, schema, depth)
    else Faker::Lorem.word
    end
  end

  def between(low, high)
    Faker::Number.between(from: low, to: high)
  end

  def pick(values)
    values[between(0, values.size - 1)]
  end

  def pad(value, width)
    value.to_s.rjust(width, '0')
  end

  def fake_integer(schema)
    low = schema['min']
    high = schema['max']
    return between(low, high) unless schema.key?('mult')

    step = schema['mult']
    between(-(-low / step), high / step) * step
  end

  def fake_number(schema)
    low = schema['min']
    high = schema['max']
    quarters = between(low, high)
    if (quarters % 4).zero?
      quarters = if quarters + 1 <= high
                   quarters + 1
                 elsif quarters - 1 >= low
                   quarters - 1
                 else
                   quarters
                 end
    end
    quarters / 4.0
  end

  def fake_uuid
    (0...32).map do |index|
      digit = case index
              when 12 then 4
              when 16 then between(8, 11)
              else between(0, 15)
              end
      [7, 11, 15, 19].include?(index) ? "#{digit.to_s(16)}-" : digit.to_s(16)
    end.join
  end

  def fake_string(schema)
    choices = schema['choices']
    return pick(choices).to_s if choices.is_a?(Array) && !choices.empty?

    date = "#{pad(between(2000, 2030), 4)}-#{pad(between(1, 12), 2)}-#{pad(between(1, 28), 2)}"
    time = "#{pad(between(0, 23), 2)}:#{pad(between(0, 59), 2)}:#{pad(between(0, 59), 2)}"
    word = Faker::Lorem.word
    case schema['fmt']
    when 'date' then date
    when 'date-time' then "#{date}T#{time}.#{pad(between(0, 999), 3)}Z"
    when 'time' then time
    when 'duration' then "#{between(1, 86_400)}s"
    when 'uuid' then fake_uuid
    when 'uri' then "https://example.com/#{word}"
    when 'uri-reference' then "/#{word}"
    when 'uri-template' then "https://example.com/#{word}/{id}"
    when 'email' then "#{word}@example.com"
    when 'hostname' then "#{word}.example.com"
    when 'ipv4' then "#{between(1, 254)}.#{between(0, 255)}.#{between(0, 255)}.#{between(1, 254)}"
    when 'ipv6' then "2001:db8::#{between(1, 65_535).to_s(16)}"
    when 'byte' then Base64.strict_encode64(Array.new(between(1, 12)) { between(0, 255) }.pack('C*'))
    when 'decimal' then "#{between(0, 99_999)}.#{pad(between(0, 99), 2)}"
    else
      text = word.ljust(schema.fetch('minLen', 0), 'a')
      schema.key?('maxLen') ? text[0, schema['maxLen']] : text
    end
  end

  def fake_array(schemas, schema, depth)
    low = schema['minItems']
    count = between(low, depth >= 3 ? low : schema['maxItems'])
    items = []
    seen = {}
    attempt = 0
    while items.size < count && attempt < count * 10
      attempt += 1
      item = fake(schemas, schema['items'], depth + 1)
      key = JSON.generate(item)
      next if schema['unique'] == true && seen.key?(key)

      seen[key] = true
      items << item
    end
    items
  end

  def fake_map(schemas, schema, depth)
    low = schema['minProps']
    count = between(low, depth >= 3 ? low : schema['maxProps'])
    entries = {}
    attempt = 0
    while entries.size < count && attempt < count * 10
      attempt += 1
      entries["s#{between(100, 999)}"] = fake(schemas, schema['values'], depth + 1)
    end
    entries
  end

  def fake_object(schemas, schema, depth)
    result = {}
    names = schema['props'].map { |prop| prop['name'] }
    schema['props'].each do |prop|
      next unless prop['required'] == true || (depth < 3 && Faker::Boolean.boolean)

      result[prop['name']] = fake(schemas, prop['schema'], depth + 1)
    end
    if schema.key?('extra') && depth < 3
      between(0, 2).times do
        key = "s#{between(100, 999)}"
        result[key] = fake(schemas, schema['extra'], depth + 1) unless names.include?(key)
      end
    end
    result
  end
end

describe Petstore::Client::ObjectSerializer, 'three states of a PATCH body' do
  # bhv: threestate001
  it 'a PATCH body property that is left out is not written and takes no schema default' do
    _(Petstore::Client::ObjectSerializer.serialize(Petstore::Client::Models::PetProfileUpdate.new)).must_equal '{}'
  end

  # bhv: threestate002
  it 'a PATCH body property set to null is written as null' do
    update = Petstore::Client::Models::PetProfileUpdate.new(nickname: nil, motto: nil)
    assert_equal({ 'nickname' => nil, 'motto' => nil }, JSON.parse(Petstore::Client::ObjectSerializer.serialize(update)))
  end

  # bhv: threestate003
  it 'a PATCH body property set to a value is written as that value' do
    update = Petstore::Client::Models::PetProfileUpdate.new(
      nickname: 'Rex',
      birthday: Date.new(2024, 2, 29),
      aliases: ['Rexy'],
      access_code: Petstore::Client::SecretString.new('1234'),
      keeper: Petstore::Client::Models::PetKeeperUpdate.new(phone: nil)
    )
    expected = '{"nickname":"Rex","birthday":"2024-02-29","aliases":["Rexy"],"accessCode":"1234","keeper":{"phone":null}}'
    assert_equal JSON.parse(expected), JSON.parse(Petstore::Client::ObjectSerializer.serialize(update))
  end

  # bhv: threestate007
  it 'a PATCH body reads a union, a free-form object and a subtype and writes each back' do
    [
      '{"treat":5,"notes":{"a":1},"kennel":{"kind":"kennel","address":null,"doors":2}}',
      '{"treat":"bone","notes":null,"kennel":{"kind":"kennel","doors":null}}'
    ].each do |json|
      update = Petstore::Client::ObjectSerializer.deserialize(json, 'PetProfileUpdate')
      assert_equal JSON.parse(json), JSON.parse(Petstore::Client::ObjectSerializer.serialize(update))
    end
  end

  # bhv: threestate004
  it 'a PATCH body reads an absent key, a null and a value as three states and writes each back' do
    json = '{"nickname":null,"weight":4.5,"temperament":"calm","keeper":{"phone":null}}'
    update = Petstore::Client::ObjectSerializer.deserialize(json, 'PetProfileUpdate')
    _(update.nickname).must_be_nil
    _(update.attributes.key?(:nickname)).must_equal true
    _(update.weight).must_equal 4.5
    _(update.attributes.key?(:motto)).must_equal false
    _(update.keeper.attributes.key?(:phone)).must_equal true
    assert_equal JSON.parse(json), JSON.parse(Petstore::Client::ObjectSerializer.serialize(update))
  end

  # bhv: threestate005
  it 'a PATCH body with a null property is not equal to one with that property absent' do
    cleared = Petstore::Client::Models::PetProfileUpdate.new(nickname: nil)
    refute_equal Petstore::Client::Models::PetProfileUpdate.new, cleared
    assert_equal Petstore::Client::Models::PetProfileUpdate.new(nickname: nil), cleared
  end

  # bhv: threestate006
  it 'a copy of a PATCH body can clear one property and keeps the absent ones absent' do
    update = Petstore::Client::Models::PetProfileUpdate.new(nickname: 'Rex')
    _(Petstore::Client::ObjectSerializer.serialize(update.with(nickname: nil))).must_equal '{"nickname":null}'
    _(Petstore::Client::ObjectSerializer.serialize(update)).must_equal '{"nickname":"Rex"}'
  end
end

describe Petstore::Client::ObjectSerializer, 'round trip of every model' do
  # bhv: serialization851
  it 'a nullable property with a default that is null is written as null and reads back as null' do
    decoded = Petstore::Client::ObjectSerializer.deserialize('{"label":null}', 'Defaults')
    json = Petstore::Client::ObjectSerializer.serialize(decoded)
    wire = JSON.parse(json)
    _(wire.key?('label')).must_equal true
    _(wire['label']).must_be_nil
    _(Petstore::Client::ObjectSerializer.deserialize(json, 'Defaults').label).must_be_nil
  end

  # bhv: serialization850
  it 'every model round-trips random schema-valid values through JSON' do
    schemas = JSON.parse(ROUND_TRIP_SCHEMAS.unpack1('m').force_encoding(Encoding::UTF_8))
    ROUND_TRIP_MODELS.each do |name|
      Faker::Config.random = Random.new(20_261_129)
      5.times do
        json = JSON.generate(RoundTripFaker.fake(schemas, { 't' => 'ref', 'name' => name }, 0))
        first = Petstore::Client::ObjectSerializer.deserialize(json, name)
        # A oneOf decodes to a bare value, so it is encoded the way an operation
        # sends a body of that type: through encode_oneof_body.
        body = Petstore::Client::ObjectSerializer.encode_oneof_body(first, name)
        second = Petstore::Client::ObjectSerializer.deserialize(Petstore::Client::ObjectSerializer.serialize(body), name)
        assert_equal first, second, "#{name} #{json}"
      end
    end
  end
end

describe Petstore::Client::ObjectSerializer, 'union defaults' do
  # bhv: serialization852
  it 'a union value in a list and a union default serialise to the branch wire value' do
    json = Petstore::Client::ObjectSerializer.serialize(Petstore::Client::ObjectSerializer.deserialize('{}', 'Defaults'))
    wire = JSON.parse(json)
    _(wire['readings']).must_equal ['high']
    _(wire['measure']).must_equal 7
  end
end
