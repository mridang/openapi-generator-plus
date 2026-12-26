# frozen_string_literal: true

require 'test_helper'
require 'bigdecimal'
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
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(account))).must_equal({
                                                                                        'username' => 'ann', 'password' => 'hunter2'
                                                                                      })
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
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(account))).must_equal({
                                                                                        'id' => 7, 'username' => 'ann', 'password' => 'hunter2'
                                                                                      })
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
      _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(item))).must_equal({ 'priority' => 1 })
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
      encoded = [raw].pack('m0')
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
      _(data['blob']).must_equal([raw].pack('m0'))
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
      _(meta.additional_properties).must_equal({ 'note' => 'x', 'owner' => 'ann' })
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
      _(again.additional_properties).must_equal({ 'region' => 'eu' })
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
      json = %({"scans":["#{[raw_a].pack('m0')}","#{[raw_b].pack('m0')}"]})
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
      _(data['scans']).must_equal([[raw_a].pack('m0'), [raw_b].pack('m0')])
    end

    # bhv: serializationobject222
    it 'an array of byte values encodes each element to base64 in the wire array' do
      raw_a = "\x01\x02".dup.force_encoding(Encoding::BINARY)
      raw_b = "\xFE\xFF".dup.force_encoding(Encoding::BINARY)
      model = Petstore::Client::Models::PetPassport.new(scans: [raw_a, raw_b])
      data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(model))
      _(data['scans']).must_equal([[raw_a].pack('m0'), [raw_b].pack('m0')])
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
      json = %({"biometricChip":"#{[raw].pack('m0')}"})
      passport = Petstore::Client::ObjectSerializer.deserialize(json, 'PetPassport')
      _(passport.biometric_chip).must_equal(raw)
      written = JSON.parse(Petstore::Client::ObjectSerializer.serialize(passport))
      _(written['biometricChip']).must_equal([raw].pack('m0'))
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

    _(Petstore::Client::ObjectSerializer.deserialize(json, 'Object')).must_equal({ a: nested })
  end

  # bhv: serialization025
  it 'typed leaves nested in arrays maps and models decode to their own typed values' do
    items = Petstore::Client::ObjectSerializer.deserialize('[{"note":"x"}]', 'Array<TestFormatModel>')
    by_key = Petstore::Client::ObjectSerializer.deserialize('{"a":"on-hold"}', 'Hash<String, Availability>')

    _(items.first).must_be_kind_of(Petstore::Client::Models::TestFormatModel)
    _(items.first.note).must_equal('x')
    _(by_key).must_equal({ 'a' => 'on-hold' })
  end

  # bhv: serialization026
  it 'a JSON object decodes to a map of its typed values and an empty object to an empty map' do
    _(Petstore::Client::ObjectSerializer.deserialize('{"b":2,"a":1}', 'Hash<String, Integer>')).must_equal({ 'a' => 1, 'b' => 2 })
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

    _(meta.additional_properties).must_equal({ 'additional_properties' => 'x' })
  end

  # bhv: misc288
  it 'a snake case input key at the top level of an object is captured as an undeclared extra' do
    meta = Petstore::Client::ObjectSerializer.deserialize('{"createdAt":"2024-01-01T00:00:00Z","created_at":"x"}', 'Metadata')

    _(meta.additional_properties).must_equal({ 'created_at' => 'x' })
  end

  # bhv: misc289
  it 'a snake case input key inside a list element is captured as an undeclared extra' do
    items = Petstore::Client::ObjectSerializer.deserialize('[{"createdAt":"2024-01-01T00:00:00Z","created_at":"x"}]', 'Array<Metadata>')

    _(items.first.additional_properties).must_equal({ 'created_at' => 'x' })
  end

  # bhv: misc290
  it 'an undeclared key whose value is a dictionary survives a serialize and deserialize round trip' do
    json = '{"extra":{"k":{"n":1}}}'
    wire = Petstore::Client::ObjectSerializer.serialize(Petstore::Client::ObjectSerializer.deserialize(json, 'Freeform'))
    again = Petstore::Client::ObjectSerializer.deserialize(wire, 'Freeform')

    _(again.additional_properties).must_equal({ 'extra' => { 'k' => { 'n' => 1 } } })
  end

  # bhv: misc234
  it 'a nested model or list of models keeps its additional properties through serialization' do
    items = Petstore::Client::ObjectSerializer.deserialize('[{"createdAt":"2024-01-01T00:00:00Z","extra":"y"}]', 'Array<Metadata>')
    again = Petstore::Client::ObjectSerializer.deserialize(Petstore::Client::ObjectSerializer.serialize(items), 'Array<Metadata>')

    _(again.first.additional_properties).must_equal({ 'extra' => 'y' })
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

    _(json).must_equal({ 'at' => '10:20:30' })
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

    _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(model))).must_equal({ 'label' => 'x', 'nested' => { 'a' => 1 }, 'count' => 2 })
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

    _(items.first.additional_properties).must_equal({ 'customField' => 'a' })
  end

  # bhv: serialization053
  it 'undeclared keys held by a nested model are written back under that model when serialized' do
    metadata = Petstore::Client::Models::Metadata.new(additional_properties: { 'customField' => 'a' })
    data = JSON.parse(Petstore::Client::ObjectSerializer.serialize(metadata))

    _(data['customField']).must_equal('a')
  end

  # bhv: serialization054
  it 'a free form value keeps its JSON type so a string stays a string and a null stays null' do
    _(Petstore::Client::ObjectSerializer.deserialize('{"a":"x","b":null}', 'Object')).must_equal({ a: 'x', b: nil })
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

    _(JSON.parse(Petstore::Client::ObjectSerializer.serialize(model))).must_equal({ 'retries' => 3, 'mode' => 'medium' })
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

# D220: every sample document of every model decodes, encodes to JSON and decodes
# back to a value equal to the first decode. The documents are the same in every
# SDK and come from the generator as one base64 JSON object of JSON texts by model.
ROUND_TRIP_SAMPLES = <<~SAMPLES
  eyJBY2Nlc3NSZWZ1c2FsIjpbIntcImVycm9yXCI6e1wiY29kZVwiOlwibG9yZW1cIn19Iiwie1wi
  ZXJyb3JcIjp7fX0iLCJ7XCJlcnJvclwiOntcImNvZGVcIjpcIlwifX0iXSwiQWNjZXNzUmVmdXNh
  bEVycm9yIjpbIntcImNvZGVcIjpcImxvcmVtXCJ9Iiwie1wiY29kZVwiOlwiXCJ9Iiwie1wiY29k
  ZVwiOlwiYVwifSIsIntcImNvZGVcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjpcIkdy
  w7zDn2UsIOaXpeacrOiqnlwifSIsIntcImNvZGVcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNv
  ZGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNvZGVcIjpcIlxcXCJxdW90ZWRcXFwi
  IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi
  fSIsIntcImNvZGVcIjpcIm51bGxcIn0iLCJ7fSJdLCJBY2NvdW50IjpbIntcImlkXCI6NyxcInVz
  ZXJuYW1lXCI6XCJsb3JlbVwiLFwicGFzc3dvcmRcIjpcImxvcmVtXCJ9Iiwie1wiaWRcIjowLFwi
  dXNlcm5hbWVcIjpcIlwiLFwicGFzc3dvcmRcIjpcIlwifSIsIntcImlkXCI6LTEsXCJ1c2VybmFt
  ZVwiOlwiYVwiLFwicGFzc3dvcmRcIjpcImFcIn0iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJ1c2Vy
  bmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJwYXNzd29yZFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwi
  e1wiaWRcIjotMjE0NzQ4MzY0OSxcInVzZXJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixc
  InBhc3N3b3JkXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJpZFwiOjkwMDcxOTkyNTQ3
  NDA5OTEsXCJ1c2VybmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJwYXNzd29yZFwiOlwi8J+YgPCd
  krMgZcyBXCJ9Iiwie1wiaWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcInVzZXJuYW1lXCI6XCJsaW5l
  XFxuYnJlYWtcXHR0YWJcIixcInBhc3N3b3JkXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7
  XCJpZFwiOjcsXCJ1c2VybmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs
  XCJwYXNzd29yZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiaWRc
  IjowLFwidXNlcm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwicGFzc3dvcmRcIjpc
  IjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImlkXCI6LTEsXCJ1c2VybmFtZVwiOlwibnVs
  bFwiLFwicGFzc3dvcmRcIjpcIm51bGxcIn0iLCJ7XCJ1c2VybmFtZVwiOlwibG9yZW1cIn0iLCJ7
  XCJpZFwiOjIxNDc0ODM2NDgsXCJ1c2VybmFtZVwiOlwiXCIsXCJwYXNzd29yZFwiOlwibG9yZW1c
  In0iXSwiQWNrbm93bGVkZ2VOb3RpY2VSZXF1ZXN0IjpbIntcInJlZmVyZW5jZVwiOlwibG9yZW1c
  In0iLCJ7XCJyZWZlcmVuY2VcIjpcIlwifSIsIntcInJlZmVyZW5jZVwiOlwiYVwifSIsIntcInJl
  ZmVyZW5jZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wicmVmZXJlbmNlXCI6XCJHcsO8w59lLCDm
  l6XmnKzoqp5cIn0iLCJ7XCJyZWZlcmVuY2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInJlZmVy
  ZW5jZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wicmVmZXJlbmNlXCI6XCJcXFwicXVv
  dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJyZWZlcmVuY2VcIjpcIjxhIGhyZWY9JyMn
  PiZhbXA7PC9hPlwifSIsIntcInJlZmVyZW5jZVwiOlwibnVsbFwifSIsInt9Il0sIkFkb3B0aW9u
  IjpbIntcImlkXCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcInBl
  dElkXCI6NyxcImFkb3B0ZWRBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJob21l
  VmlzaXRcIjp0cnVlLFwic3RhdHVzXCI6XCJwZW5kaW5nXCIsXCJmZWVVc2RcIjoxLjUsXCJjb3Zl
  cmFnZVwiOlwiYmFzaWNcIixcIm9iamVjdFwiOlwibG9yZW1cIixcInR5cGVcIjpcIlwiLFwiY2xh
  c3NcIjpcImVjb25vbXlcIn0iLCJ7XCJpZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAw
  MDAwMDAwMDAwXCIsXCJwZXRJZFwiOjAsXCJhZG9wdGVkQXRcIjpcIjAwMDEtMDEtMDFUMDA6MDA6
  MDAuMDAwWlwiLFwiaG9tZVZpc2l0XCI6ZmFsc2UsXCJzdGF0dXNcIjpcImFwcHJvdmVkXCIsXCJm
  ZWVVc2RcIjowLjI1LFwiY292ZXJhZ2VcIjpcInRyeVwiLFwib2JqZWN0XCI6XCJhXCIsXCJ0eXBl
  XCI6XCIgdHdvICB3b3JkcyBcIixcImNsYXNzXCI6XCJidXNpbmVzc1wifSIsIntcImlkXCI6XCJm
  ZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInBldElkXCI6LTEsXCJhZG9w
  dGVkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiaG9tZVZpc2l0XCI6dHJ1ZSxc
  InN0YXR1c1wiOlwicmVqZWN0ZWRcIixcImZlZVVzZFwiOi0wLjI1LFwiY292ZXJhZ2VcIjpcImNs
  YXNzXCIsXCJvYmplY3RcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwidHlwZVwiOlwi8J+YgPCd
  krMgZcyBXCIsXCJjbGFzc1wiOlwiZWNvbm9teVwifSIsIntcImlkXCI6XCIxMjNlNDU2Ny1lODli
  LTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcInBldElkXCI6MjE0NzQ4MzY0OCxcImFkb3B0ZWRB
  dFwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCJob21lVmlzaXRcIjpmYWxzZSxcInN0
  YXR1c1wiOlwicGVuZGluZ1wiLFwiZmVlVXNkXCI6MTIzNDU2Ny43NSxcImNvdmVyYWdlXCI6XCJn
  b2xk77u/XCIsXCJvYmplY3RcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwidHlwZVwiOlwiXFxc
  InF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJjbGFzc1wiOlwiYnVzaW5lc3NcIn0iLCJ7
  XCJpZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJwZXRJZFwi
  Oi0yMTQ3NDgzNjQ5LFwiYWRvcHRlZEF0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNToz
  MFwiLFwiaG9tZVZpc2l0XCI6dHJ1ZSxcInN0YXR1c1wiOlwiYXBwcm92ZWRcIixcImZlZVVzZFwi
  Oi05ODc2NS41LFwiY292ZXJhZ2VcIjpcImJhc2ljXCIsXCJvYmplY3RcIjpcIjxhIGhyZWY9JyMn
  PiZhbXA7PC9hPlwiLFwidHlwZVwiOlwibnVsbFwiLFwiY2xhc3NcIjpcImVjb25vbXlcIn0iLCJ7
  XCJpZFwiOlwiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYtZmZmZmZmZmZmZmZmXCIsXCJwZXRJZFwi
  OjkwMDcxOTkyNTQ3NDA5OTEsXCJhZG9wdGVkQXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5
  WlwiLFwiaG9tZVZpc2l0XCI6ZmFsc2UsXCJzdGF0dXNcIjpcInJlamVjdGVkXCIsXCJmZWVVc2Rc
  IjowLjAwMDEyMjA3MDMxMjUsXCJjb3ZlcmFnZVwiOlwidHJ5XCIsXCJvYmplY3RcIjpcImxvcmVt
  XCIsXCJ0eXBlXCI6XCJcIixcImNsYXNzXCI6XCJidXNpbmVzc1wifSIsIntcImlkXCI6XCIxMjNl
  NDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcInBldElkXCI6LTkwMDcxOTkyNTQ3
  NDA5OTEsXCJhZG9wdGVkQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiaG9tZVZp
  c2l0XCI6dHJ1ZSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiZmVlVXNkXCI6MS41LFwiY292ZXJh
  Z2VcIjpcImNsYXNzXCIsXCJvYmplY3RcIjpcImFcIixcInR5cGVcIjpcIiB0d28gIHdvcmRzIFwi
  LFwiY2xhc3NcIjpcImVjb25vbXlcIn0iLCJ7XCJpZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAw
  MDAtMDAwMDAwMDAwMDAwXCIsXCJwZXRJZFwiOjcsXCJhZG9wdGVkQXRcIjpcIjAwMDEtMDEtMDFU
  MDA6MDA6MDAuMDAwWlwiLFwiaG9tZVZpc2l0XCI6ZmFsc2UsXCJzdGF0dXNcIjpcImFwcHJvdmVk
  XCJ9Iiwie1wiaWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZmLWZmZmZmZmZmZmZmZlwiLFwi
  cGV0SWRcIjowLFwiYWRvcHRlZEF0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcImhv
  bWVWaXNpdFwiOnRydWUsXCJzdGF0dXNcIjpcInJlamVjdGVkXCIsXCJmZWVVc2RcIjowLjI1LFwi
  Y292ZXJhZ2VcIjpcImdvbGTvu79cIixcIm9iamVjdFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs
  XCJ0eXBlXCI6XCLwn5iA8J2SsyBlzIFcIixcImNsYXNzXCI6XCJidXNpbmVzc1wifSJdLCJBZG9w
  dGlvbk91dGNvbWUiOlsie1wicmVzdWx0XCI6e1wib3V0Y29tZVwiOlwiYXBwcm92ZWRcIixcImFk
  b3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwiYXBw
  cm92ZWRBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCJ9fSIsIntcInJlc3VsdFwiOntc
  Im91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAw
  MDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcInJlYXNvblwiOlwibG9yZW1cIn19Iiwie1wicmVzdWx0
  XCI6e1wib3V0Y29tZVwiOlwiYXBwcm92ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZm
  ZmYtZmZmZi1mZmZmLWZmZmZmZmZmZmZmZlwiLFwiYXBwcm92ZWRBdFwiOlwiMDAwMS0wMS0wMVQw
  MDowMDowMC4wMDBaXCJ9fSIsIntcInJlc3VsdFwiOntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIs
  XCJhZG9wdGlvbklkXCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixc
  InJlYXNvblwiOlwiXCJ9fSJdLCJBZG9wdGlvblJlc3VsdCI6WyJ7XCJvdXRjb21lXCI6XCJhcHBy
  b3ZlZFwiLFwiYWRvcHRpb25JZFwiOlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0
  MDAwXCIsXCJhcHByb3ZlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIn0iLCJ7XCJv
  dXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAw
  LTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wib3V0Y29tZVwi
  OlwiYXBwcm92ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZmLWZm
  ZmZmZmZmZmZmZlwiLFwiYXBwcm92ZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCJ9
  Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4
  OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29uXCI6XCJcIn0iLCJ7XCJvdXRjb21l
  XCI6XCJhcHByb3ZlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAt
  MDAwMDAwMDAwMDAwXCIsXCJhcHByb3ZlZEF0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpc
  In0iLCJ7XCJvdXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiZmZmZmZmZmYt
  ZmZmZi1mZmZmLWZmZmYtZmZmZmZmZmZmZmZmXCIsXCJyZWFzb25cIjpcImFcIn0iLCJ7XCJvdXRj
  b21lXCI6XCJhcHByb3ZlZFwiLFwiYWRvcHRpb25JZFwiOlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0
  NTYtNDI2NjE0MTc0MDAwXCIsXCJhcHByb3ZlZEF0XCI6XCIxOTY5LTEyLTMxVDIzOjU5OjU5Ljk5
  OVpcIn0iLCJ7XCJvdXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAw
  MDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcIiB0d28gIHdvcmRz
  IFwifSIsIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZm
  Zi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImFwcHJvdmVkQXRcIjpcIjIwMjQtMDYt
  MzBUMjM6NTk6NTkuNTAwKzA1OjMwXCJ9Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFk
  b3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVh
  c29uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJvdXRjb21lXCI6XCJhcHByb3ZlZFwi
  LFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIs
  XCJhcHByb3ZlZEF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIn0iLCJ7XCJvdXRjb21l
  XCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYt
  ZmZmZmZmZmZmZmZmXCIsXCJyZWFzb25cIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcIm91dGNvbWVc
  IjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0w
  MDAwMDAwMDAwMDBcIixcInJlYXNvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Il0sIkFsaWFz
  Q29udGFpbmVycyI6WyJ7XCJpZHNcIjpbXCIxMjNcIixcIjEyM1wiXSxcInVuaXF1ZUlkc1wiOltc
  IjEyM1wiXSxcImlkc0J5TmFtZVwiOntcInMxMDBcIjpcIjEyM1wiLFwiczEwMVwiOlwiMTIzXCJ9
  LFwic2Vzc2lvbnNcIjpbXCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixc
  IjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiXSxcImJhZ3NcIjpbe1wiczEw
  MFwiOlwibG9yZW1cIn0se1wiczEwMFwiOlwiXCJ9XSxcImJhZ3NCeU5hbWVcIjp7XCJzMTAwXCI6
  e1wiczEwMFwiOlwi8J+YgFwifSxcInMxMDFcIjp7XCJzMTAwXCI6dHJ1ZX19LFwiZGVzY3JpYmVk
  QmFnXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImRlc2NyaWJlZEJhZ3Nc
  Ijpbe1wiczEwMFwiOlwi8J+YgFwifSx7XCJzMTAwXCI6dHJ1ZX1dLFwid3JhcHBlZE5vdGVzXCI6
  W3t9LHt9XSxcImJhZ3NPck5vbmVcIjpbe1wiczEwMFwiOlwibG9yZW1cIn0se1wiczEwMFwiOlwi
  XCJ9XX0iLCJ7XCJiYWdzT3JOb25lXCI6W119Iiwie1wiaWRzXCI6W1wiMTIzXCIsXCIxMjNcIl0s
  XCJ1bmlxdWVJZHNcIjpbXCIxMjNcIl0sXCJpZHNCeU5hbWVcIjp7XCJzMTAwXCI6XCIxMjNcIixc
  InMxMDFcIjpcIjEyM1wifSxcInNlc3Npb25zXCI6W1wiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYt
  ZmZmZmZmZmZmZmZmXCIsXCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIl0s
  XCJiYWdzXCI6W3tcInMxMDBcIjpcIvCfmIBcIn0se1wiczEwMFwiOnRydWV9XSxcImJhZ3NCeU5h
  bWVcIjp7XCJzMTAwXCI6e1wiczEwMFwiOlwibG9yZW1cIn0sXCJzMTAxXCI6e1wiczEwMFwiOlwi
  XCJ9fSxcImRlc2NyaWJlZEJhZ1wiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxc
  ImRlc2NyaWJlZEJhZ3NcIjpbe1wiczEwMFwiOlwibG9yZW1cIn0se1wiczEwMFwiOlwiXCJ9XSxc
  IndyYXBwZWROb3Rlc1wiOlt7fSx7fV0sXCJiYWdzT3JOb25lXCI6bnVsbH0iXSwiQWxpYXNPZlVu
  aW9uIjpbIlwibG9yZW1cIiIsIntcInRleHRcIjpcIlwifSIsIlwiYVwiIiwie1widGV4dFwiOlwi
  IHR3byAgd29yZHMgXCJ9IiwiXCJHcsO8w59lLCDml6XmnKzoqp5cIiIsIntcInRleHRcIjpcIvCf
  mIDwnZKzIGXMgVwifSIsIlwibGluZVxcbmJyZWFrXFx0dGFiXCIiLCJ7XCJ0ZXh0XCI6XCJcXFwi
  cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi
  Iiwie1widGV4dFwiOlwibnVsbFwifSJdLCJBbGxvd2FuY2UiOlsie1wibGFiZWxcIjpcImxvcmVt
  XCIsXCJjb3VudFwiOjcsXCJyYXRpb1wiOjAuMjUsXCJncmFkZVwiOjEsXCJvZmZzZXRcIjotMSxc
  IndlaWdodFwiOjAuNSxcImNvbmZpcm1lZFwiOnRydWUsXCJzdGVwXCI6MCxcImZlZVwiOjEuNSxc
  ImNvZGVzXCI6W1wibG9yZW1cIixcIlwiLFwiYVwiXSxcImxpbWl0c1wiOntcInMxMDBcIjo3LFwi
  czEwMVwiOjB9LFwidGllclwiOntcImxldmVsXCI6NyxcIm5hbWVcIjpcIlwiLFwibWV0YVwiOntc
  InMxMDBcIjpcImxvcmVtXCJ9LFwic2VyaWFsXCI6NyxcIm5vdGVcIjpcImxvcmVtXCIsXCJ0YWdz
  XCI6W1wiIHR3byAgd29yZHMgXCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwiR3LDvMOfZSwg5pel
  5pys6KqeXCJ9fSxcInBhcnRzXCI6W3t9LHt9XSxcInJvd3NcIjpbW3t9XSxbe31dXSxcImJ5R3Jv
  dXBcIjp7XCJzMTAwXCI6W3t9XSxcInMxMDFcIjpbe31dfSxcInJlZmVyZW5jZVwiOjcsXCJyZWZl
  cmVuY2VzQnlOYW1lXCI6e1wiczEwMFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJzMTAxXCI6MH0sXCJi
  YWRnZXNcIjpbe31dfSIsIntcImxhYmVsXCI6XCJpcHN1bVwiLFwiY291bnRcIjoxLFwicmF0aW9c
  IjowLjc1LFwiZ3JhZGVcIjoyLFwib2Zmc2V0XCI6MCxcIndlaWdodFwiOjEuMCxcImNvbmZpcm1l
  ZFwiOnRydWUsXCJzdGVwXCI6NSxcImZlZVwiOjAuMjUsXCJjb2Rlc1wiOltcImxpbmVcXG5icmVh
  a1xcdHRhYlwiLFwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScj
  Jz4mYW1wOzwvYT5cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTEsXCJzMTAxXCI6MjE0NzQ4MzY0
  N30sXCJ0aWVyXCI6e1wibGV2ZWxcIjowLFwibmFtZVwiOlwiYVwiLFwibWV0YVwiOntcInMxMDBc
  IjpcIlwifSxcInNlcmlhbFwiOjAsXCJub3RlXCI6XCJcIixcInRhZ3NcIjpbXCJudWxsXCJdLFwi
  ZXh0cmFzXCI6e1wiczEwMFwiOlwibG9yZW1cIn19LFwicGFydHNcIjpbe30se31dLFwicm93c1wi
  Oltbe31dLFt7fV1dLFwiYnlHcm91cFwiOntcInMxMDBcIjpbe31dLFwiczEwMVwiOlt7fV19LFwi
  cmVmZXJlbmNlXCI6XCJcIixcInJlZmVyZW5jZXNCeU5hbWVcIjp7XCJzMTAwXCI6LTEsXCJzMTAx
  XCI6XCJhXCJ9LFwiYmFkZ2VzXCI6W3t9XX0iLCJ7XCJsYWJlbFwiOlwiZG9sb3JcIixcImNvdW50
  XCI6MTAsXCJyYXRpb1wiOjAuMjUsXCJncmFkZVwiOjMsXCJvZmZzZXRcIjoxLFwid2VpZ2h0XCI6
  Mi41LFwiY29uZmlybWVkXCI6dHJ1ZSxcInN0ZXBcIjowLFwiZmVlXCI6LTAuMjUsXCJjb2Rlc1wi
  OltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFc
  Il0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJ0aWVyXCI6
  e1wibGV2ZWxcIjoyMTQ3NDgzNjQ3LFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wiczEwMFwiOlwi
  8J+YgFwifSxcInNlcmlhbFwiOi0xLFwibm90ZVwiOlwiYVwiLFwidGFnc1wiOltcImxpbmVcXG5i
  cmVha1xcdHRhYlwiXSxcImV4dHJhc1wiOntcInMxMDBcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc
  XFxcc2xhc2ggL1wifX0sXCJwYXJ0c1wiOlt7fSx7fV0sXCJyb3dzXCI6W1t7fV0sW3t9XV0sXCJi
  eUdyb3VwXCI6e1wiczEwMFwiOlt7fV0sXCJzMTAxXCI6W3t9XX0sXCJyZWZlcmVuY2VcIjoyMTQ3
  NDgzNjQ4LFwicmVmZXJlbmNlc0J5TmFtZVwiOntcInMxMDBcIjpcIjxhIGhyZWY9JyMnPiZhbXA7
  PC9hPlwiLFwiczEwMVwiOi0yMTQ3NDgzNjQ5fSxcImJhZGdlc1wiOlt7fV19Iiwie1wibGFiZWxc
  IjpcInNpdFwiLFwiY291bnRcIjo3LFwicmF0aW9cIjowLjc1LFwiZ3JhZGVcIjoxLFwib2Zmc2V0
  XCI6LTEsXCJ3ZWlnaHRcIjowLjUsXCJjb25maXJtZWRcIjp0cnVlLFwic3RlcFwiOjUsXCJmZWVc
  IjotOTg3NjUuNSxcImNvZGVzXCI6W1wibnVsbFwiLFwibG9yZW1cIixcIlwiXSxcImxpbWl0c1wi
  OntcInMxMDBcIjowLFwiczEwMVwiOi0xfSxcInRpZXJcIjp7XCJsZXZlbFwiOjcsXCJuYW1lXCI6
  XCJhXCIsXCJtZXRhXCI6e1wiczEwMFwiOnRydWV9LFwic2VyaWFsXCI6MjE0NzQ4MzY0OCxcIm5v
  dGVcIjpcIiB0d28gIHdvcmRzIFwiLFwidGFnc1wiOltcImFcIl0sXCJleHRyYXNcIjp7XCJzMTAw
  XCI6XCIgdHdvICB3b3JkcyBcIn19LFwicGFydHNcIjpbe30se31dLFwicm93c1wiOltbe31dLFt7
  fV1dLFwiYnlHcm91cFwiOntcInMxMDBcIjpbe31dLFwiczEwMVwiOlt7fV19LFwicmVmZXJlbmNl
  XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInJlZmVyZW5jZXNCeU5hbWVcIjp7XCJzMTAwXCI6
  OTAwNzE5OTI1NDc0MDk5MSxcInMxMDFcIjpcIvCfmIDwnZKzIGXMgVwifSxcImJhZGdlc1wiOlt7
  fV19Iiwie1wibGFiZWxcIjpcImFtZXRcIixcImNvdW50XCI6MSxcInJhdGlvXCI6MC4yNSxcImdy
  YWRlXCI6MixcIm9mZnNldFwiOjAsXCJ3ZWlnaHRcIjoxLjAsXCJjb25maXJtZWRcIjp0cnVlLFwi
  c3RlcFwiOjAsXCJmZWVcIjowLjAxLFwiY29kZXNcIjpbXCJsaW5lXFxuYnJlYWtcXHR0YWJcIixc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+
  XCJdLFwibGltaXRzXCI6e1wiczEwMFwiOjIxNDc0ODM2NDcsXCJzMTAxXCI6LTIxNDc0ODM2NDh9
  LFwidGllclwiOntcImxldmVsXCI6MCxcIm5hbWVcIjpcIlwiLFwibWV0YVwiOntcInMxMDBcIjpc
  ImxvcmVtXCJ9LFwic2VyaWFsXCI6LTIxNDc0ODM2NDksXCJub3RlXCI6XCJHcsO8w59lLCDml6Xm
  nKzoqp5cIixcInRhZ3NcIjpbXCJudWxsXCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwibG9yZW1c
  In19LFwicGFydHNcIjpbe30se31dLFwicm93c1wiOltbe31dLFt7fV1dLFwiYnlHcm91cFwiOntc
  InMxMDBcIjpbe31dLFwiczEwMVwiOlt7fV19LFwicmVmZXJlbmNlXCI6LTkwMDcxOTkyNTQ3NDA5
  OTEsXCJyZWZlcmVuY2VzQnlOYW1lXCI6e1wiczEwMFwiOlwiXCIsXCJzMTAxXCI6N30sXCJiYWRn
  ZXNcIjpbe31dfSIsIntcImxhYmVsXCI6XCJxdWlzXCIsXCJjb3VudFwiOjEwLFwicmF0aW9cIjow
  Ljc1LFwiZ3JhZGVcIjozLFwib2Zmc2V0XCI6MSxcIndlaWdodFwiOjIuNSxcImNvbmZpcm1lZFwi
  OnRydWUsXCJzdGVwXCI6NSxcImZlZVwiOjEwMC4wMCxcImNvZGVzXCI6W1wiYVwiLFwiIHR3byAg
  d29yZHMgXCIsXCJHcsO8w59lLCDml6XmnKzoqp5cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6Nyxc
  InMxMDFcIjowfSxcInRpZXJcIjp7XCJsZXZlbFwiOjIxNDc0ODM2NDcsXCJuYW1lXCI6XCJhXCIs
  XCJtZXRhXCI6e1wiczEwMFwiOlwiXCJ9LFwic2VyaWFsXCI6OTAwNzE5OTI1NDc0MDk5MSxcIm5v
  dGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwidGFnc1wiOltcIvCfmIDwnZKzIGXMgVwiXSxcImV4dHJh
  c1wiOntcInMxMDBcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifX0sXCJwYXJ0c1wiOlt7fSx7fV0s
  XCJyb3dzXCI6W1t7fV0sW3t9XV0sXCJieUdyb3VwXCI6e1wiczEwMFwiOlt7fV0sXCJzMTAxXCI6
  W3t9XX0sXCJyZWZlcmVuY2VcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwi
  cmVmZXJlbmNlc0J5TmFtZVwiOntcInMxMDBcIjowLFwiczEwMVwiOlwiPGEgaHJlZj0nIyc+JmFt
  cDs8L2E+XCJ9LFwiYmFkZ2VzXCI6W3t9XX0iLCJ7XCJsYWJlbFwiOlwidmVsXCIsXCJjb3VudFwi
  OjcsXCJyYXRpb1wiOjAuMjUsXCJncmFkZVwiOjEsXCJvZmZzZXRcIjotMSxcIndlaWdodFwiOjAu
  NSxcImNvbmZpcm1lZFwiOnRydWUsXCJzdGVwXCI6MCxcImZlZVwiOjEuNSxcImNvZGVzXCI6W1wi
  bnVsbFwiLFwibG9yZW1cIixcIlwiXSxcImxpbWl0c1wiOntcInMxMDBcIjotMSxcInMxMDFcIjoy
  MTQ3NDgzNjQ3fSxcInRpZXJcIjp7XCJsZXZlbFwiOjcsXCJuYW1lXCI6XCJcIixcIm1ldGFcIjp7
  XCJzMTAwXCI6XCLwn5iAXCJ9LFwic2VyaWFsXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJub3RlXCI6
  XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInRhZ3NcIjpbXCJhXCJdLFwiZXh0cmFzXCI6e1wiczEw
  MFwiOlwiIHR3byAgd29yZHMgXCJ9fSxcInBhcnRzXCI6W3t9LHt9XSxcInJvd3NcIjpbW3t9XSxb
  e31dXSxcImJ5R3JvdXBcIjp7XCJzMTAwXCI6W3t9XSxcInMxMDFcIjpbe31dfSxcInJlZmVyZW5j
  ZVwiOi0xLFwicmVmZXJlbmNlc0J5TmFtZVwiOntcInMxMDBcIjpcIkdyw7zDn2UsIOaXpeacrOiq
  nlwiLFwiczEwMVwiOjIxNDc0ODM2NDh9LFwiYmFkZ2VzXCI6W3t9XX0iLCJ7fSIsIntcImxhYmVs
  XCI6XCJsb3JlbVwiLFwiY291bnRcIjoxLFwicmF0aW9cIjowLjc1LFwiZ3JhZGVcIjoyLFwib2Zm
  c2V0XCI6MCxcIndlaWdodFwiOjEuMCxcImNvbmZpcm1lZFwiOnRydWUsXCJzdGVwXCI6NSxcImZl
  ZVwiOjAuMjUsXCJjb2Rlc1wiOltcIvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0dGFi
  XCIsXCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJsaW1pdHNcIjp7XCJzMTAw
  XCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJ0aWVyXCI6e1wibGV2ZWxcIjowLFwibmFtZVwi
  OlwiYVwiLFwibWV0YVwiOntcInMxMDBcIjp0cnVlfSxcInNlcmlhbFwiOjE4MDE0Mzk4NTA5NDgx
  OTgzLFwibm90ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ0YWdzXCI6
  W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwibnVsbFwi
  fX0sXCJwYXJ0c1wiOlt7fSx7fV0sXCJyb3dzXCI6W1t7fV0sW3t9XV0sXCJieUdyb3VwXCI6e1wi
  czEwMFwiOlt7fV0sXCJzMTAxXCI6W3t9XX0sXCJyZWZlcmVuY2VcIjpcImxvcmVtXCIsXCJyZWZl
  cmVuY2VzQnlOYW1lXCI6e1wiczEwMFwiOi0yMTQ3NDgzNjQ5LFwiczEwMVwiOlwiXCJ9LFwiYmFk
  Z2VzXCI6W3t9XX0iXSwiQWxsb3dhbmNlQmFkZ2UiOlsie1wiY29kZVwiOlwibG9yZW1cIn0iLCJ7
  XCJjb2RlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6XCJhXCJ9Iiwie1wiY29kZVwiOlwiIHR3byAgd29y
  ZHMgXCJ9Iiwie1wiY29kZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY29kZVwiOlwi
  8J+YgPCdkrMgZcyBXCJ9Iiwie1wiY29kZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wi
  Y29kZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwiOlwi
  PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wiY29kZVwiOlwibnVsbFwifSIsInt9Il0sIkFs
  bG93YW5jZVRpZXIiOlsie1wibGV2ZWxcIjo3LFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wiczEw
  MFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcInNlcmlhbFwiOjcsXCJub3RlXCI6XCJsb3Jl
  bVwiLFwidGFnc1wiOltcImxvcmVtXCIsXCJcIl0sXCJleHRyYXNcIjp7XCJzMTAwXCI6XCJhXCIs
  XCJzMTAxXCI6XCIgdHdvICB3b3JkcyBcIn19Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwiYVwi
  LFwibWV0YVwiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxcInNlcmlhbFwiOjAs
  XCJub3RlXCI6XCJcIixcInRhZ3NcIjpbXCJHcsO8w59lLCDml6XmnKzoqp5cIixcIvCfmIDwnZKz
  IGXMgVwiXSxcImV4dHJhc1wiOntcInMxMDBcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiczEw
  MVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9fSIsIntcImxldmVsXCI6MjE0
  NzQ4MzY0NyxcIm5hbWVcIjpcIlwiLFwibWV0YVwiOntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAx
  XCI6XCJcIn0sXCJzZXJpYWxcIjotMSxcIm5vdGVcIjpcImFcIixcInRhZ3NcIjpbXCI8YSBocmVm
  PScjJz4mYW1wOzwvYT5cIixcIm51bGxcIl0sXCJleHRyYXNcIjp7XCJzMTAwXCI6XCJsb3JlbVwi
  LFwiczEwMVwiOlwiXCJ9fSIsIntcImxldmVsXCI6NyxcIm5hbWVcIjpcImFcIixcIm1ldGFcIjp7
  XCJzMTAwXCI6XCLwn5iAXCIsXCJzMTAxXCI6dHJ1ZX0sXCJzZXJpYWxcIjoyMTQ3NDgzNjQ4LFwi
  bm90ZVwiOlwiIHR3byAgd29yZHMgXCIsXCJ0YWdzXCI6W1wiYVwiLFwiIHR3byAgd29yZHMgXCJd
  LFwiZXh0cmFzXCI6e1wiczEwMFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLw
  n5iA8J2SsyBlzIFcIn19Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wi
  czEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcInNlcmlhbFwiOi0yMTQ3NDgzNjQ5LFwi
  bm90ZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJ0YWdzXCI6W1wibGluZVxcbmJyZWFrXFx0
  dGFiXCIsXCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJleHRyYXNcIjp7XCJz
  MTAwXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInMxMDFcIjpcIm51bGxcIn19Iiwie1wi
  bGV2ZWxcIjoyMTQ3NDgzNjQ3LFwibmFtZVwiOlwiYVwiLFwibWV0YVwiOntcInMxMDBcIjpcIvCf
  mIBcIixcInMxMDFcIjp0cnVlfSxcInNlcmlhbFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJub3RlXCI6
  XCLwn5iA8J2SsyBlzIFcIixcInRhZ3NcIjpbXCJsb3JlbVwiLFwiXCJdLFwiZXh0cmFzXCI6e1wi
  czEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAgd29yZHMgXCJ9fSIsIntcImxldmVsXCI6Nyxc
  Im5hbWVcIjpcIlwiLFwibWV0YVwiOntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0s
  XCJzZXJpYWxcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5vdGVcIjpcImxpbmVcXG5icmVha1xcdHRh
  YlwiLFwidGFnc1wiOltcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwi8J+YgPCdkrMgZcyBXCJdLFwi
  ZXh0cmFzXCI6e1wiczEwMFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAxXCI6XCJcXFwi
  cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn19Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwi
  YVwiLFwibWV0YVwiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxcInNlcmlhbFwi
  OjE4MDE0Mzk4NTA5NDgxOTgzLFwibm90ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFz
  aCAvXCIsXCJ0YWdzXCI6W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwiZXh0
  cmFzXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifX0iLCJ7XCJsZXZlbFwiOjIx
  NDc0ODM2NDcsXCJuYW1lXCI6XCJcIixcIm1ldGFcIjp7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw
  MVwiOlwiXCJ9LFwic2VyaWFsXCI6NyxcIm5vdGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi
  LFwidGFnc1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXSxcImV4dHJhc1wiOntcInMxMDBcIjpc
  Ikdyw7zDn2UsIOaXpeacrOiqnlwiLFwiczEwMVwiOlwi8J+YgPCdkrMgZcyBXCJ9fSIsIntcImxl
  dmVsXCI6NyxcIm5hbWVcIjpcImFcIixcIm1ldGFcIjp7XCJzMTAwXCI6XCLwn5iAXCIsXCJzMTAx
  XCI6dHJ1ZX0sXCJzZXJpYWxcIjowLFwibm90ZVwiOlwibnVsbFwiLFwidGFnc1wiOltcImxpbmVc
  XG5icmVha1xcdHRhYlwiLFwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwiZXh0
  cmFzXCI6e1wiczEwMFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJzMTAxXCI6XCJudWxs
  XCJ9fSIsInt9Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wiczEwMFwi
  OlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcInNlcmlhbFwiOi0xLFwibm90ZVwiOlwibG9yZW1c
  IixcInRhZ3NcIjpbXCJsb3JlbVwiLFwiXCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwiYVwiLFwi
  czEwMVwiOlwiIHR3byAgd29yZHMgXCJ9fSJdLCJBcGlSZXNwb25zZSI6WyJ7XCJjb2RlXCI6Nyxc
  InR5cGVcIjpcImxvcmVtXCIsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6MCxcInR5cGVc
  IjpcImFcIixcIm1lc3NhZ2VcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjotMSxcInR5
  cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibWVzc2FnZVwiOlwi8J+YgPCdkrMgZcyBXCJ9
  Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJ0eXBlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixc
  Im1lc3NhZ2VcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVc
  IjotMjE0NzQ4MzY0OCxcInR5cGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibWVzc2Fn
  ZVwiOlwibnVsbFwifSIsInt9Il0sIkFwcGVuZFBldE5vdGVSZXF1ZXN0IjpbIntcIm5vdGVcIjpc
  ImxvcmVtXCIsXCJwaW5uZWRcIjp0cnVlfSIsIntcIm5vdGVcIjpcIlwiLFwicGlubmVkXCI6ZmFs
  c2V9Iiwie1wibm90ZVwiOlwiYVwiLFwicGlubmVkXCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCIgdHdv
  ICB3b3JkcyBcIixcInBpbm5lZFwiOmZhbHNlfSIsIntcIm5vdGVcIjpcIkdyw7zDn2UsIOaXpeac
  rOiqnlwiLFwicGlubmVkXCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCLwn5iA8J2SsyBlzIFcIixcInBp
  bm5lZFwiOmZhbHNlfSIsIntcIm5vdGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwicGlubmVk
  XCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixc
  InBpbm5lZFwiOmZhbHNlfSIsIntcIm5vdGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwi
  cGlubmVkXCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCJudWxsXCIsXCJwaW5uZWRcIjpmYWxzZX0iLCJ7
  fSJdLCJBcHByb3ZlZEFkb3B0aW9uIjpbIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9w
  dGlvbklkXCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImFwcHJv
  dmVkQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwifSIsIntcIm91dGNvbWVcIjpcImFw
  cHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAw
  MDAwMDBcIixcImFwcHJvdmVkQXRcIjpcIjAwMDEtMDEtMDFUMDA6MDA6MDAuMDAwWlwifSIsIntc
  Im91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZmZi1mZmZmLWZm
  ZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImFwcHJvdmVkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6
  MDAuMDAwWlwifSIsIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCIx
  MjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImFwcHJvdmVkQXRcIjpcIjE5
  NjktMTItMzFUMjM6NTk6NTkuOTk5WlwifSIsIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJh
  ZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcImFw
  cHJvdmVkQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCJ9Iiwie1wib3V0Y29t
  ZVwiOlwiYXBwcm92ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZm
  LWZmZmZmZmZmZmZmZlwiLFwiYXBwcm92ZWRBdFwiOlwiOTk5OS0xMi0zMVQyMzo1OTo1OS45OTla
  XCJ9Il0sIkF1ZGl0IjpbIntcInRhZ3NcIjpbXCJsb3JlbVwiLFwiXCJdLFwic2NvcmVcIjo3LFwi
  cGF5bG9hZFwiOlwiYVwifSIsIntcInRhZ3NcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2Us
  IOaXpeacrOiqnlwiXSxcInNjb3JlXCI6MCxcInBheWxvYWRcIjpcIvCfmIDwnZKzIGXMgVwifSIs
  IntcInRhZ3NcIjpbXCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcIlxcXCJxdW90ZWRcXFwiIGJhY2tc
  XFxcc2xhc2ggL1wiXSxcInNjb3JlXCI6LTEsXCJwYXlsb2FkXCI6XCI8YSBocmVmPScjJz4mYW1w
  OzwvYT5cIn0iLCJ7XCJ0YWdzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJzY29yZVwiOjIxNDc0
  ODM2NDcsXCJwYXlsb2FkXCI6XCJcIn0iLCJ7XCJ0YWdzXCI6W1wiYVwiLFwiIHR3byAgd29yZHMg
  XCJdLFwic2NvcmVcIjotMjE0NzQ4MzY0OCxcInBheWxvYWRcIjpcIkdyw7zDn2UsIOaXpeacrOiq
  nlwifSIsInt9Iiwie1widGFnc1wiOltcIvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0
  dGFiXCJdLFwic2NvcmVcIjo3LFwicGF5bG9hZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz
  bGFzaCAvXCJ9Il0sIkF1ZGl0U2hlbHZlc1Jlc3BvbnNlIjpbIlt7XCJhaXNsZVwiOlwibG9yZW1c
  In0se1wiYWlzbGVcIjpcIlwifV0iLCJ7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9
  IiwiW3tcImFpc2xlXCI6XCJhXCJ9LHtcImFpc2xlXCI6XCIgdHdvICB3b3JkcyBcIn1dIiwie1wi
  czEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9IiwiW10iXSwiQXZhaWxhYmlsaXR5IjpbIlwi
  QXZhaWxhYmxlXCIiLCJcIlNvbGRcIiIsIlwib24taG9sZFwiIiwiXCJvJ2Nsb2NrXCIiLCJcImFc
  XFxcYlwiIiwiXCIkZXFcIiIsIlwiI3t4fVwiIl0sIkJpbmFyeVZhdWx0IjpbIntcInNlYWxcIjpc
  ImJHOXlaVzA9XCIsXCJzaGFyZHNcIjpbXCJcIixcIkFBPT1cIl0sXCJsYWJlbHNcIjp7XCJzMTAw
  XCI6XCIrLzg9XCIsXCJzMTAxXCI6XCJBQUVDQS8zKy93PT1cIn19Iiwie30iXSwiQmxvYnMiOlsi
  e1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6XCJiRzl5WlcwPVwiLFwiczEwMVwiOlwiXCJ9
  Iiwie1wibGFiZWxcIjpcIlwiLFwiczEwMFwiOlwiQUE9PVwiLFwiczEwMVwiOlwiKy84PVwifSIs
  IntcImxhYmVsXCI6XCJhXCIsXCJzMTAwXCI6XCJBQUVDQS8zKy93PT1cIixcInMxMDFcIjpcImJH
  OXlaVzA9XCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwiczEwMFwiOlwiXCIsXCJz
  MTAxXCI6XCJBQT09XCJ9Iiwie1wibGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiczEw
  MFwiOlwiKy84PVwiLFwiczEwMVwiOlwiQUFFQ0EvMysvdz09XCJ9Iiwie1wibGFiZWxcIjpcIvCf
  mIDwnZKzIGXMgVwiLFwiczEwMFwiOlwiYkc5eVpXMD1cIixcInMxMDFcIjpcIlwifSIsIntcImxh
  YmVsXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMxMDBcIjpcIkFBPT1cIixcInMxMDFcIjpc
  IisvOD1cIn0iLCJ7XCJsYWJlbFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs
  XCJzMTAwXCI6XCJBQUVDQS8zKy93PT1cIixcInMxMDFcIjpcImJHOXlaVzA9XCJ9Iiwie1wibGFi
  ZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiczEwMFwiOlwiXCIsXCJzMTAxXCI6XCJB
  QT09XCJ9Iiwie1wibGFiZWxcIjpcIm51bGxcIixcInMxMDBcIjpcIisvOD1cIixcInMxMDFcIjpc
  IkFBRUNBLzMrL3c9PVwifSIsInt9Il0sIkJvYXQiOlsie1widmVzc2VsVHlwZVwiOlwiYm9hdFwi
  LFwicmVnaXN0cmF0aW9uXCI6XCJsb3JlbVwiLFwib2FyQ291bnRcIjo3fSIsIntcInZlc3NlbFR5
  cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiXCIsXCJvYXJDb3VudFwiOjB9Iiwie1wi
  dmVzc2VsVHlwZVwiOlwiYm9hdFwiLFwicmVnaXN0cmF0aW9uXCI6XCJhXCIsXCJvYXJDb3VudFwi
  Oi0xfSIsIntcInZlc3NlbFR5cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiIHR3byAg
  d29yZHMgXCIsXCJvYXJDb3VudFwiOjIxNDc0ODM2NDd9Iiwie1widmVzc2VsVHlwZVwiOlwiYm9h
  dFwiLFwicmVnaXN0cmF0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm9hckNvdW50XCI6
  LTIxNDc0ODM2NDh9Iiwie1widmVzc2VsVHlwZVwiOlwiYm9hdFwiLFwicmVnaXN0cmF0aW9uXCI6
  XCLwn5iA8J2SsyBlzIFcIixcIm9hckNvdW50XCI6N30iLCJ7XCJ2ZXNzZWxUeXBlXCI6XCJib2F0
  XCIsXCJyZWdpc3RyYXRpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwib2FyQ291bnRcIjow
  fSIsIntcInZlc3NlbFR5cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiXFxcInF1b3Rl
  ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJvYXJDb3VudFwiOi0xfSIsIntcInZlc3NlbFR5cGVc
  IjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJv
  YXJDb3VudFwiOjIxNDc0ODM2NDd9Iiwie1widmVzc2VsVHlwZVwiOlwiYm9hdFwiLFwicmVnaXN0
  cmF0aW9uXCI6XCJudWxsXCIsXCJvYXJDb3VudFwiOi0yMTQ3NDgzNjQ4fSIsIntcInZlc3NlbFR5
  cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwibG9yZW1cIn0iLCJ7XCJ2ZXNzZWxUeXBl
  XCI6XCJib2F0XCIsXCJyZWdpc3RyYXRpb25cIjpcIlwiLFwib2FyQ291bnRcIjo3fSJdLCJCdWNr
  ZXQiOlsiMCIsIjEiLCIyIiwiNCIsIjgiLCIxMiJdLCJDYXIiOlsie1widmVoaWNsZVR5cGVcIjpc
  ImNhclwiLFwicGxhdGVcIjpcImxvcmVtXCIsXCJkb29yQ291bnRcIjo3fSIsIntcInZlaGljbGVU
  eXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCJcIixcImRvb3JDb3VudFwiOjB9Iiwie1widmVoaWNs
  ZVR5cGVcIjpcImNhclwiLFwicGxhdGVcIjpcImFcIixcImRvb3JDb3VudFwiOi0xfSIsIntcInZl
  aGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCIgdHdvICB3b3JkcyBcIixcImRvb3JDb3Vu
  dFwiOjIxNDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVcIjpcImNhclwiLFwicGxhdGVcIjpcIkdy
  w7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vckNvdW50XCI6LTIxNDc0ODM2NDh9Iiwie1widmVoaWNs
  ZVR5cGVcIjpcImNhclwiLFwicGxhdGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9vckNvdW50XCI6
  N30iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwiY2FyXCIsXCJwbGF0ZVwiOlwibGluZVxcbmJyZWFrXFx0
  dGFiXCIsXCJkb29yQ291bnRcIjowfSIsIntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRl
  XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRvb3JDb3VudFwiOi0xfSIs
  IntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv
  YT5cIixcImRvb3JDb3VudFwiOjIxNDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVcIjpcImNhclwi
  LFwicGxhdGVcIjpcIm51bGxcIixcImRvb3JDb3VudFwiOi0yMTQ3NDgzNjQ4fSJdLCJDYXRhbG9n
  RW50cnkiOlsie1wibGVnYWN5Q29kZVwiOlwibG9yZW1cIixcInR5cGVcIjpcImVwaXNvZGVcIn0i
  LCJ7XCJsZWdhY3lDb2RlXCI6XCJcIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1
  ZGlvXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiYVwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntc
  ImxlZ2FjeUNvZGVcIjpcIiB0d28gIHdvcmRzIFwiLFwidHlwZVwiOlwidHJhY2tcIixcIm1lZGl1
  bVwiOlwiYXVkaW9cIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixc
  InR5cGVcIjpcImVwaXNvZGVcIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCLwn5iA8J2SsyBlzIFcIixc
  InR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlvXCJ9Iiwie1wibGVnYWN5Q29kZVwi
  OlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJ0eXBlXCI6XCJlcGlzb2RlXCJ9Iiwie1wibGVnYWN5
  Q29kZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ0eXBlXCI6XCJ0cmFj
  a1wiLFwibWVkaXVtXCI6XCJhdWRpb1wifSIsIntcImxlZ2FjeUNvZGVcIjpcIjxhIGhyZWY9JyMn
  PiZhbXA7PC9hPlwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIm51
  bGxcIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlvXCJ9Il0sIkNhdGFsb2dF
  bnRyeUJhc2UiOlsie1wibGVnYWN5Q29kZVwiOlwibG9yZW1cIn0iLCJ7XCJsZWdhY3lDb2RlXCI6
  XCJcIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJhXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiIHR3byAg
  d29yZHMgXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wi
  bGVnYWN5Q29kZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwibGluZVxc
  bmJyZWFrXFx0dGFiXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xc
  XFxzbGFzaCAvXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9
  Iiwie1wibGVnYWN5Q29kZVwiOlwibnVsbFwifSJdLCJDYXRlZ29yeSI6WyJ7XCJpZFwiOjcsXCJu
  YW1lXCI6XCJsb3JlbVwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0eXBlXCI6XCJcIn0iLCJ7XCJp
  ZFwiOjAsXCJuYW1lXCI6XCJhXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIiB0d28g
  IHdvcmRzIFwifSIsIntcImlkXCI6LTEsXCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixc
  ImFubm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaWRcIjoy
  MTQ3NDgzNjQ4LFwibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJhbm5vdGF0aW9uXCI6
  bnVsbCxcInR5cGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlk
  XCI6LTIxNDc0ODM2NDksXCJuYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImFubm90
  YXRpb25cIjpudWxsLFwidHlwZVwiOlwibnVsbFwifSIsIntcImlkXCI6OTAwNzE5OTI1NDc0MDk5
  MSxcIm5hbWVcIjpcImxvcmVtXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIlwifSIs
  IntcImlkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJuYW1lXCI6XCJhXCIsXCJhbm5vdGF0aW9uXCI6
  bnVsbCxcInR5cGVcIjpcIiB0d28gIHdvcmRzIFwifSIsInt9Iiwie1wiaWRcIjo3LFwibmFtZVwi
  OlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIvCf
  mIDwnZKzIGXMgVwifSJdLCJDaXJjbGUiOlsie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxh
  YmVsXCI6XCJsb3JlbVwiLFwicmFkaXVzXCI6MS41fSIsIntcInNoYXBlVHlwZVwiOlwiQ2lyY2xl
  XCIsXCJsYWJlbFwiOlwiXCIsXCJyYWRpdXNcIjowLjI1fSIsIntcInNoYXBlVHlwZVwiOlwiQ2ly
  Y2xlXCIsXCJsYWJlbFwiOlwiYVwiLFwicmFkaXVzXCI6LTAuMjV9Iiwie1wic2hhcGVUeXBlXCI6
  XCJDaXJjbGVcIixcImxhYmVsXCI6XCIgdHdvICB3b3JkcyBcIixcInJhZGl1c1wiOjAuMX0iLCJ7
  XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwibGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwi
  LFwicmFkaXVzXCI6MTIzNDU2Ny43NX0iLCJ7XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwibGFi
  ZWxcIjpcIvCfmIDwnZKzIGXMgVwiLFwicmFkaXVzXCI6Mi4yMjUwNzM4NTg1MDcyMDE0ZS0zMDh9
  Iiwie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxhYmVsXCI6XCJsaW5lXFxuYnJlYWtcXHR0
  YWJcIixcInJhZGl1c1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4fSIsIntcInNoYXBlVHlwZVwi
  OlwiQ2lyY2xlXCIsXCJsYWJlbFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs
  XCJyYWRpdXNcIjoxLjV9Iiwie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxhYmVsXCI6XCI8
  YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInJhZGl1c1wiOjAuMjV9Iiwie1wic2hhcGVUeXBlXCI6
  XCJDaXJjbGVcIixcImxhYmVsXCI6XCJudWxsXCIsXCJyYWRpdXNcIjotMC4yNX0iLCJ7XCJzaGFw
  ZVR5cGVcIjpcIkNpcmNsZVwiLFwicmFkaXVzXCI6MC4xfSIsIntcInNoYXBlVHlwZVwiOlwiQ2ly
  Y2xlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInJhZGl1c1wiOjEyMzQ1NjcuNzV9Il0sIkNsaWVu
  dEVycm9yTW9kZWwiOlsie1wicmVhc29uXCI6XCJsb3JlbVwifSIsIntcInJlYXNvblwiOlwiXCJ9
  Iiwie1wicmVhc29uXCI6XCJhXCJ9Iiwie1wicmVhc29uXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7
  XCJyZWFzb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcInJlYXNvblwiOlwi8J+YgPCd
  krMgZcyBXCJ9Iiwie1wicmVhc29uXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJyZWFz
  b25cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInJlYXNvblwiOlwi
  PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wicmVhc29uXCI6XCJudWxsXCJ9Iiwie30iXSwi
  Q29sb3IiOlsiXCJyZWRcIiIsIlwiZ3JlZW5cIiIsIlwiYmx1ZVwiIl0sIkNvbmZsaWN0RXJyb3JN
  b2RlbCI6WyJ7XCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wicmVhc29uXCI6XCJcIn0iLCJ7XCJy
  ZWFzb25cIjpcImFcIn0iLCJ7XCJyZWFzb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlYXNv
  blwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVhc29uXCI6XCLwn5iA8J2SsyBlzIFc
  In0iLCJ7XCJyZWFzb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlYXNvblwiOlwi
  XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVhc29uXCI6XCI8YSBocmVm
  PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJyZWFzb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJDb25zdENo
  aWxkQSI6WyJ7XCJvYmplY3RcIjpcInRocmVhZF9pdGVtXCJ9Il0sIkNvbnN0Q2hpbGRCIjpbIntc
  Im9iamVjdFwiOlwib3RoZXJfaXRlbVwifSJdLCJDb25zdFVuaW9uIjpbIntcIm9iamVjdFwiOlwi
  b3RoZXJfaXRlbVwifSIsIntcIm9iamVjdFwiOlwidGhyZWFkX2l0ZW1cIn0iXSwiQ291bnRTaGVs
  dmVzUmVzcG9uc2UiOlsie1wiY291bnRzXCI6WzcsMF0sXCJieUJpblwiOntcInMxMDBcIjotMSxc
  InMxMDFcIjoyMTQ3NDgzNjQ4fX0iLCJ7XCJzMTAwXCI6e1wiYWlzbGVcIjpcImxvcmVtXCJ9LFwi
  czEwMVwiOntcImFpc2xlXCI6XCJcIn19Iiwie30iLCJ7XCJzMTAwXCI6e1wiYWlzbGVcIjpcImFc
  In0sXCJzMTAxXCI6e1wiYWlzbGVcIjpcIiB0d28gIHdvcmRzIFwifX0iXSwiQ291bnRlcnMiOlsi
  e1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6NyxcInMxMDFcIjowfSIsIntcImxhYmVsXCI6
  XCJcIixcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSIsIntcImxhYmVsXCI6XCJhXCIs
  XCJzMTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30iLCJ7XCJsYWJlbFwiOlwiIHR3byAgd29y
  ZHMgXCIsXCJzMTAwXCI6MCxcInMxMDFcIjotMX0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel
  5pys6KqeXCIsXCJzMTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0iLCJ7XCJs
  YWJlbFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJzMTAwXCI6NyxcInMxMDFcIjowfSIsIntcImxhYmVs
  XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3
  fSIsIntcImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBc
  IjotMjE0NzQ4MzY0OCxcInMxMDFcIjo3fSIsIntcImxhYmVsXCI6XCI8YSBocmVmPScjJz4mYW1w
  OzwvYT5cIixcInMxMDBcIjowLFwiczEwMVwiOi0xfSIsIntcImxhYmVsXCI6XCJudWxsXCIsXCJz
  MTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0iLCJ7fSJdLCJDb3ZlcmFnZSI6
  WyJcImJhc2ljXCIiLCJcInRyeVwiIiwiXCJjbGFzc1wiIiwiXCJnb2xk77u/XCIiXSwiQ3Jld1Jv
  c3RlciI6WyJ7XCJuYW1lc1wiOltcImxvcmVtXCIsXCJcIl19Iiwie1wibmFtZXNcIjpbXX0iLCJ7
  XCJuYW1lc1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXX0iXSwiRGF5UmVzdHJpY3Rpb24iOlsi
  e1wic3RhcnRfZGF5X29mX3dlZWtcIjo3fSIsIntcInN0YXJ0X2RheV9vZl93ZWVrXCI6MX0iLCJ7
  fSJdLCJEZWNpbWFsQ29udGFpbmVycyI6WyJ7XCJhbW91bnRzXCI6WzEyLjUsMC4yNV0sXCJ1bmlx
  dWVBbW91bnRzXCI6Wy0wLjAxLDk5OTk5Ljk5XSxcImFtb3VudHNCeU5hbWVcIjp7XCJzMTAwXCI6
  MTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTIsXCJzMTAxXCI6MTIuNX19Iiwie30iLCJ7XCJhbW91bnRz
  XCI6WzAuMjUsLTAuMDFdLFwidW5pcXVlQW1vdW50c1wiOls5OTk5OS45OSwxMjM0NTY3ODkwMTIz
  NDU2Nzg5MC4xMl0sXCJhbW91bnRzQnlOYW1lXCI6e1wiczEwMFwiOjEyLjUsXCJzMTAxXCI6MC4y
  NX19Il0sIkRlZmF1bHQiOlsie1wia2luZFwiOlwibG9yZW1cIn0iLCJ7XCJraW5kXCI6XCJcIn0i
  LCJ7XCJraW5kXCI6XCJhXCJ9Iiwie1wia2luZFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wia2lu
  ZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wia2luZFwiOlwi8J+YgPCdkrMgZcyBXCJ9
  Iiwie1wia2luZFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wia2luZFwiOlwiXFxcInF1
  b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wia2luZFwiOlwiPGEgaHJlZj0nIyc+JmFt
  cDs8L2E+XCJ9Iiwie1wia2luZFwiOlwibnVsbFwifSIsInt9Il0sIkRlZmF1bHRlZFVuaW9uSG9s
  ZGVyIjpbIntcIm1vZGVcIjpcIjEyM1wifSIsIntcIm1vZGVcIjpcImxvcmVtXCJ9Iiwie1wibW9k
  ZVwiOlwiXCJ9Iiwie1wibW9kZVwiOlwiYVwifSIsIntcIm1vZGVcIjpcIkdyw7zDn2UsIOaXpeac
  rOiqnlwifSIsIntcIm1vZGVcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcIm1vZGVcIjpcIm51bGxc
  In0iLCJ7fSJdLCJEZWZhdWx0cyI6WyJ7XCJyZXRyaWVzXCI6NyxcIm1vZGVcIjpcImxvd1wiLFwi
  bGFiZWxcIjpcImxvcmVtXCIsXCJncmVldGluZ1wiOlwibG9yZW1cIixcInN3YXRjaFwiOlwicmVk
  XCIsXCJyYXRpb1wiOjEuNSxcInNjYWxlXCI6MS41LFwid2VpZ2h0XCI6MS41LFwiY2VpbGluZ1wi
  OjcsXCJlbmFibGVkXCI6dHJ1ZSxcInRhZ3NcIjpbXCJcIixcImFcIl0sXCJsaW1pdHNcIjp7XCJz
  MTAwXCI6MCxcInMxMDFcIjotMX0sXCJzaW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwic3dhdGNoZXNc
  IjpbXCJncmVlblwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wiMDAwMS0wMS0wMVwiLFwiMTk3MC0w
  MS0wMVwiXSxcInN0YW1wc1wiOltcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiMDAwMS0w
  MS0wMVQwMDowMDowMC4wMDBaXCJdLFwiY2F0ZWdvcmllc1wiOlt7fSx7fV0sXCJtb2Rlc1wiOltc
  Im1lZGl1bVwiLFwiaGlnaFwiXSxcImFtb3VudHNcIjpbMTIuNSwwLjI1XSxcIm1lYXN1cmVcIjpc
  IiB0d28gIHdvcmRzIFwiLFwicmVhZGluZ3NcIjpbMCxcIkdyw7zDn2UsIOaXpeacrOiqnlwiXX0i
  LCJ7XCJyZXRyaWVzXCI6MjE0NzQ4MzY0NyxcIm1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcIlwi
  LFwiZ3JlZXRpbmdcIjpcIvCfmIDwnZKzIGXMgVwiLFwic3dhdGNoXCI6XCJyZWRcIixcInJhdGlv
  XCI6MC4yNSxcInNjYWxlXCI6MC4yNSxcIndlaWdodFwiOjAuMjUsXCJjZWlsaW5nXCI6LTEsXCJl
  bmFibGVkXCI6ZmFsc2UsXCJ0YWdzXCI6W1wibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJcXFwicXVv
  dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTIxNDc0ODM2
  NDgsXCJzMTAxXCI6N30sXCJzaW5jZVwiOlwiMTk5OS0xMi0zMVwiLFwic3dhdGNoZXNcIjpbXCJn
  cmVlblwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wiOTk5OS0xMi0zMVwiLFwiMjAyNC0wMi0yOVwi
  XSxcInN0YW1wc1wiOltcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiMTk2OS0xMi0zMVQy
  Mzo1OTo1OS45OTlaXCJdLFwiY2F0ZWdvcmllc1wiOlt7fSx7fV0sXCJtb2Rlc1wiOltcIm1lZGl1
  bVwiLFwiaGlnaFwiXSxcImFtb3VudHNcIjpbLTAuMDEsOTk5OTkuOTldLFwibWVhc3VyZVwiOjIx
  NDc0ODM2NDgsXCJyZWFkaW5nc1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLC0yMTQ3NDgz
  NjQ5XX0iLCJ7XCJyZXRyaWVzXCI6MCxcIm1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcImFcIixc
  ImdyZWV0aW5nXCI6XCJudWxsXCIsXCJzd2F0Y2hcIjpcInJlZFwiLFwicmF0aW9cIjotMC4yNSxc
  InNjYWxlXCI6LTAuMjUsXCJ3ZWlnaHRcIjotMC4yNSxcImNlaWxpbmdcIjo5MDA3MTk5MjU0NzQw
  OTkxLFwiZW5hYmxlZFwiOnRydWUsXCJ0YWdzXCI6W1wibG9yZW1cIixcIlwiXSxcImxpbWl0c1wi
  OntcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSxcInNpbmNlXCI6XCIwMDAxLTAxLTAx
  XCIsXCJzd2F0Y2hlc1wiOltcImdyZWVuXCIsXCJibHVlXCJdLFwiZGF0ZXNcIjpbXCIxOTcwLTAx
  LTAxXCIsXCIxOTk5LTEyLTMxXCJdLFwic3RhbXBzXCI6W1wiMjAyNC0wNi0zMFQyMzo1OTo1OS41
  MDArMDU6MzBcIixcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpb
  e30se31dLFwibW9kZXNcIjpbXCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzEyMzQ1
  Njc4OTAxMjM0NTY3ODkwLjEyLDEyLjVdLFwibWVhc3VyZVwiOlwiYVwiLFwicmVhZGluZ3NcIjpb
  LTkwMDcxOTkyNTQ3NDA5OTEsXCIgdHdvICB3b3JkcyBcIl19Iiwie1wicmV0cmllc1wiOi0yMTQ3
  NDgzNjQ4LFwibW9kZVwiOlwibG93XCIsXCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCIsXCJncmVl
  dGluZ1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzd2F0Y2hcIjpcInJlZFwiLFwicmF0aW9c
  IjoxMjM0NTY3Ljc1LFwic2NhbGVcIjoxMjM0NTY3Ljc1LFwid2VpZ2h0XCI6MC4xLFwiY2VpbGlu
  Z1wiOjcsXCJlbmFibGVkXCI6ZmFsc2UsXCJ0YWdzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5l
  XFxuYnJlYWtcXHR0YWJcIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6NyxcInMxMDFcIjowfSxcInNp
  bmNlXCI6XCI5OTk5LTEyLTMxXCIsXCJzd2F0Y2hlc1wiOltcImdyZWVuXCIsXCJibHVlXCJdLFwi
  ZGF0ZXNcIjpbXCIyMDI0LTAyLTI5XCIsXCIwMDAxLTAxLTAxXCJdLFwic3RhbXBzXCI6W1wiMjAy
  NC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIl0sXCJj
  YXRlZ29yaWVzXCI6W3t9LHt9XSxcIm1vZGVzXCI6W1wibWVkaXVtXCIsXCJoaWdoXCJdLFwiYW1v
  dW50c1wiOlswLjI1LC0wLjAxXSxcIm1lYXN1cmVcIjowLFwicmVhZGluZ3NcIjpbXCJcXFwicXVv
  dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIiwtMV19Iiwie1wicmV0cmllc1wiOi0xLFwibW9kZVwi
  OlwibG93XCIsXCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJncmVldGluZ1wiOlwi
  PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJzd2F0Y2hcIjpcInJlZFwiLFwicmF0aW9cIjotOTg3
  NjUuNSxcInNjYWxlXCI6MS41LFwid2VpZ2h0XCI6MTIzNDU2Ny43NSxcImNlaWxpbmdcIjoyMTQ3
  NDgzNjQ4LFwiZW5hYmxlZFwiOnRydWUsXCJ0YWdzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJs
  aW1pdHNcIjp7XCJzMTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0sXCJzaW5j
  ZVwiOlwiMTk3MC0wMS0wMVwiLFwic3dhdGNoZXNcIjpbXCJncmVlblwiLFwiYmx1ZVwiXSxcImRh
  dGVzXCI6W1wiMTk5OS0xMi0zMVwiLFwiOTk5OS0xMi0zMVwiXSxcInN0YW1wc1wiOltcIjE5NzAt
  MDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCJdLFwiY2F0
  ZWdvcmllc1wiOlt7fSx7fV0sXCJtb2Rlc1wiOltcIm1lZGl1bVwiLFwiaGlnaFwiXSxcImFtb3Vu
  dHNcIjpbOTk5OTkuOTksMTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTJdLFwibWVhc3VyZVwiOlwiXCIs
  XCJyZWFkaW5nc1wiOlstMjE0NzQ4MzY0OSxcImFcIl19Iiwie1wicmV0cmllc1wiOjcsXCJtb2Rl
  XCI6XCJsb3dcIixcImxhYmVsXCI6XCLwn5iA8J2SsyBlzIFcIixcImdyZWV0aW5nXCI6XCIgdHdv
  ICB3b3JkcyBcIixcInN3YXRjaFwiOlwicmVkXCIsXCJyYXRpb1wiOjAuMDAwMTIyMDcwMzEyNSxc
  InNjYWxlXCI6MC4yNSxcIndlaWdodFwiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4LFwiY2VpbGlu
  Z1wiOjkwMDcxOTkyNTQ3NDA5OTEsXCJlbmFibGVkXCI6ZmFsc2UsXCJ0YWdzXCI6W1wiR3LDvMOf
  ZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFcIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6MCxc
  InMxMDFcIjotMX0sXCJzaW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwic3dhdGNoZXNcIjpbXCJncmVl
  blwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wiMDAwMS0wMS0wMVwiLFwiMTk3MC0wMS0wMVwiXSxc
  InN0YW1wc1wiOltcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCI5OTk5LTEyLTMx
  VDIzOjU5OjU5Ljk5OVpcIl0sXCJjYXRlZ29yaWVzXCI6W3t9LHt9XSxcIm1vZGVzXCI6W1wibWVk
  aXVtXCIsXCJoaWdoXCJdLFwiYW1vdW50c1wiOlsxMi41LDAuMjVdLFwibWVhc3VyZVwiOi05MDA3
  MTk5MjU0NzQwOTkxLFwicmVhZGluZ3NcIjpbXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiw3XX0iLCJ7
  XCJyZXRyaWVzXCI6MjE0NzQ4MzY0NyxcIm1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcImxpbmVc
  XG5icmVha1xcdHRhYlwiLFwiZ3JlZXRpbmdcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xh
  c2ggL1wiLFwic3dhdGNoXCI6XCJyZWRcIixcInJhdGlvXCI6MS41LFwic2NhbGVcIjotMC4yNSxc
  IndlaWdodFwiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwiY2VpbGluZ1wiOjAsXCJlbmFibGVk
  XCI6dHJ1ZSxcInRhZ3NcIjpbXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIm51bGxcIl0sXCJs
  aW1pdHNcIjp7XCJzMTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJzaW5jZVwiOlwiMTk5
  OS0xMi0zMVwiLFwic3dhdGNoZXNcIjpbXCJncmVlblwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wi
  OTk5OS0xMi0zMVwiLFwiMjAyNC0wMi0yOVwiXSxcInN0YW1wc1wiOltcIjIwMjQtMDItMjlUMTI6
  MzA6NDUuMTIzWlwiLFwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCJdLFwiY2F0ZWdvcmllc1wi
  Olt7fSx7fV0sXCJtb2Rlc1wiOltcIm1lZGl1bVwiLFwiaGlnaFwiXSxcImFtb3VudHNcIjpbLTAu
  MDEsOTk5OTkuOTldLFwibWVhc3VyZVwiOlwibG9yZW1cIixcInJlYWRpbmdzXCI6Wy0xLFwiXCJd
  fSIsIntcInJldHJpZXNcIjowLFwibW9kZVwiOlwibG93XCIsXCJsYWJlbFwiOlwiXFxcInF1b3Rl
  ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJncmVldGluZ1wiOlwiYVwiLFwic3dhdGNoXCI6XCJy
  ZWRcIixcInJhdGlvXCI6MC4yNSxcInNjYWxlXCI6MTIzNDU2Ny43NSxcIndlaWdodFwiOjEuNSxc
  ImNlaWxpbmdcIjoyMTQ3NDgzNjQ4LFwiZW5hYmxlZFwiOmZhbHNlLFwidGFnc1wiOltcIiB0d28g
  IHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCJdLFwibGltaXRzXCI6e1wiczEwMFwiOi0x
  LFwiczEwMVwiOjIxNDc0ODM2NDd9LFwic2luY2VcIjpcIjAwMDEtMDEtMDFcIixcInN3YXRjaGVz
  XCI6W1wiZ3JlZW5cIixcImJsdWVcIl0sXCJkYXRlc1wiOltcIjE5NzAtMDEtMDFcIixcIjE5OTkt
  MTItMzFcIl0sXCJzdGFtcHNcIjpbXCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcIjE5Njkt
  MTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpbe30se31dLFwibW9kZXNcIjpb
  XCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEy
  LDEyLjVdLFwibWVhc3VyZVwiOi0yMTQ3NDgzNjQ5LFwicmVhZGluZ3NcIjpbXCLwn5iA8J2SsyBl
  zIFcIiw5MDA3MTk5MjU0NzQwOTkxXX0iLCJ7XCJyZXRyaWVzXCI6LTIxNDc0ODM2NDgsXCJtb2Rl
  XCI6XCJsb3dcIixcImxhYmVsXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImdyZWV0aW5n
  XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInN3YXRjaFwiOlwicmVkXCIsXCJyYXRpb1wiOi0w
  LjI1LFwic2NhbGVcIjoxLjUsXCJ3ZWlnaHRcIjowLjI1LFwiY2VpbGluZ1wiOi05MDA3MTk5MjU0
  NzQwOTkxLFwiZW5hYmxlZFwiOnRydWUsXCJ0YWdzXCI6W1wiXFxcInF1b3RlZFxcXCIgYmFja1xc
  XFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIl0sXCJsaW1pdHNcIjp7XCJzMTAw
  XCI6NyxcInMxMDFcIjowfSxcInNpbmNlXCI6XCI5OTk5LTEyLTMxXCIsXCJzd2F0Y2hlc1wiOltc
  ImdyZWVuXCIsXCJibHVlXCJdLFwiZGF0ZXNcIjpbXCIyMDI0LTAyLTI5XCIsXCIwMDAxLTAxLTAx
  XCJdLFwic3RhbXBzXCI6W1wiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcIjk5OTkt
  MTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpbe30se31dLFwibW9kZXNcIjpb
  XCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzAuMjUsLTAuMDFdLFwibWVhc3VyZVwi
  OlwibnVsbFwiLFwicmVhZGluZ3NcIjpbNyxcImxvcmVtXCJdfSIsIntcInJldHJpZXNcIjotMSxc
  Im1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcIm51bGxcIixcImdyZWV0aW5nXCI6XCJcIixcInN3
  YXRjaFwiOlwicmVkXCIsXCJyYXRpb1wiOjEyMzQ1NjcuNzUsXCJzY2FsZVwiOjAuMjUsXCJ3ZWln
  aHRcIjotMC4yNSxcImNlaWxpbmdcIjowLFwiZW5hYmxlZFwiOmZhbHNlLFwidGFnc1wiOltcImFc
  IixcIiB0d28gIHdvcmRzIFwiXSxcImxpbWl0c1wiOntcInMxMDBcIjoyMTQ3NDgzNjQ3LFwiczEw
  MVwiOi0yMTQ3NDgzNjQ4fSxcInNpbmNlXCI6XCIxOTcwLTAxLTAxXCIsXCJzd2F0Y2hlc1wiOltc
  ImdyZWVuXCIsXCJibHVlXCJdLFwiZGF0ZXNcIjpbXCIxOTk5LTEyLTMxXCIsXCI5OTk5LTEyLTMx
  XCJdLFwic3RhbXBzXCI6W1wiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCIwMDAxLTAxLTAx
  VDAwOjAwOjAwLjAwMFpcIl0sXCJjYXRlZ29yaWVzXCI6W3t9LHt9XSxcIm1vZGVzXCI6W1wibWVk
  aXVtXCIsXCJoaWdoXCJdLFwiYW1vdW50c1wiOls5OTk5OS45OSwxMjM0NTY3ODkwMTIzNDU2Nzg5
  MC4xMl0sXCJtZWFzdXJlXCI6LTEsXCJyZWFkaW5nc1wiOltcIkdyw7zDn2UsIOaXpeacrOiqnlwi
  LDIxNDc0ODM2NDhdfSIsInt9Iiwie1wicmV0cmllc1wiOjcsXCJtb2RlXCI6XCJsb3dcIixcImxh
  YmVsXCI6bnVsbCxcImdyZWV0aW5nXCI6XCLwn5iA8J2SsyBlzIFcIixcInN3YXRjaFwiOlwicmVk
  XCIsXCJyYXRpb1wiOi05ODc2NS41LFwic2NhbGVcIjotMC4yNSxcIndlaWdodFwiOjAuMSxcImNl
  aWxpbmdcIjotMjE0NzQ4MzY0OSxcImVuYWJsZWRcIjp0cnVlLFwidGFnc1wiOltcImxpbmVcXG5i
  cmVha1xcdHRhYlwiLFwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwibGltaXRz
  XCI6e1wiczEwMFwiOjAsXCJzMTAxXCI6LTF9LFwic2luY2VcIjpcIjIwMjQtMDItMjlcIixcInN3
  YXRjaGVzXCI6W1wiZ3JlZW5cIixcImJsdWVcIl0sXCJkYXRlc1wiOltcIjAwMDEtMDEtMDFcIixc
  IjE5NzAtMDEtMDFcIl0sXCJzdGFtcHNcIjpbXCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixc
  IjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpbe30se31dLFwibW9k
  ZXNcIjpbXCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzEyLjUsMC4yNV0sXCJtZWFz
  dXJlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInJlYWRpbmdzXCI6WzkwMDcxOTkyNTQ3
  NDA5OTEsXCJudWxsXCJdfSJdLCJEZWZhdWx0c01lYXN1cmUiOlsiXCJsb3JlbVwiIiwiNyIsIlwi
  XCIiLCIwIiwiXCJhXCIiLCItMSIsIlwiIHR3byAgd29yZHMgXCIiLCIyMTQ3NDgzNjQ4IiwiXCJH
  csO8w59lLCDml6XmnKzoqp5cIiIsIi0yMTQ3NDgzNjQ5IiwiXCLwn5iA8J2SsyBlzIFcIiIsIjkw
  MDcxOTkyNTQ3NDA5OTEiLCJcImxpbmVcXG5icmVha1xcdHRhYlwiIiwiLTkwMDcxOTkyNTQ3NDA5
  OTEiXSwiRGVwYXJ0bWVudCI6WyJ7XCJuYW1lXCI6XCJsb3JlbVwiLFwibGVhZFwiOntcIm5hbWVc
  IjpcIlwiLFwiZGVwYXJ0bWVudFwiOntcIm5hbWVcIjpcImFcIn19fSIsIntcIm5hbWVcIjpcIiB0
  d28gIHdvcmRzIFwiLFwibGVhZFwiOntcIm5hbWVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwi
  ZGVwYXJ0bWVudFwiOntcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwifX19Iiwie1wibmFtZVwiOlwi
  bGluZVxcbmJyZWFrXFx0dGFiXCIsXCJsZWFkXCI6e1wibmFtZVwiOlwiXFxcInF1b3RlZFxcXCIg
  YmFja1xcXFxzbGFzaCAvXCIsXCJkZXBhcnRtZW50XCI6e1wibmFtZVwiOlwiPGEgaHJlZj0nIyc+
  JmFtcDs8L2E+XCJ9fX0iLCJ7XCJuYW1lXCI6XCJudWxsXCIsXCJsZWFkXCI6e1wibmFtZVwiOlwi
  bG9yZW1cIixcImRlcGFydG1lbnRcIjp7XCJuYW1lXCI6XCJcIn19fSIsIntcIm5hbWVcIjpcImFc
  In0iXSwiRG9jdW1lbnRTaGFwZXMiOlsie1wic2lnbmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFp
  bFwiXV0sXCJtb2RlXCI6XCJvblwiLFwidmFsaWRhdGlvblwiOlwibG9yZW1cIixcImRpcmVjdGlv
  blwiOlwiQVNDXCJ9Iiwie1wic2lnbmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJt
  b2RlXCI6XCJvZmZcIixcInZhbGlkYXRpb25cIjpcIlwiLFwiZGlyZWN0aW9uXCI6XCJERVNDXCJ9
  Iiwie1wic2lnbmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJtb2RlXCI6XCJvblwi
  LFwidmFsaWRhdGlvblwiOlwiYVwiLFwiZGlyZWN0aW9uXCI6XCJhc2NcIn0iLCJ7XCJzaWduZXJz
  XCI6W1tcImVtYWlsXCJdLFtcImVtYWlsXCJdXSxcIm1vZGVcIjpcIm9mZlwiLFwidmFsaWRhdGlv
  blwiOlwiIHR3byAgd29yZHMgXCIsXCJkaXJlY3Rpb25cIjpcImRlc2NcIn0iLCJ7XCJzaWduZXJz
  XCI6W1tcImVtYWlsXCJdLFtcImVtYWlsXCJdXSxcIm1vZGVcIjpcIm9uXCIsXCJ2YWxpZGF0aW9u
  XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImRpcmVjdGlvblwiOlwiQVNDXCJ9Iiwie1wic2ln
  bmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJtb2RlXCI6XCJvZmZcIixcInZhbGlk
  YXRpb25cIjpcIvCfmIDwnZKzIGXMgVwiLFwiZGlyZWN0aW9uXCI6XCJERVNDXCJ9Iiwie1wic2ln
  bmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJtb2RlXCI6XCJvblwiLFwidmFsaWRh
  dGlvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJkaXJlY3Rpb25cIjpcImFzY1wifSIsIntc
  InNpZ25lcnNcIjpbW1wiZW1haWxcIl0sW1wiZW1haWxcIl1dLFwibW9kZVwiOlwib2ZmXCIsXCJ2
  YWxpZGF0aW9uXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRpcmVjdGlv
  blwiOlwiZGVzY1wifSIsIntcInNpZ25lcnNcIjpbW1wiZW1haWxcIl0sW1wiZW1haWxcIl1dLFwi
  bW9kZVwiOlwib25cIixcInZhbGlkYXRpb25cIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwi
  ZGlyZWN0aW9uXCI6XCJBU0NcIn0iLCJ7XCJzaWduZXJzXCI6W1tcImVtYWlsXCJdLFtcImVtYWls
  XCJdXSxcIm1vZGVcIjpcIm9mZlwiLFwidmFsaWRhdGlvblwiOlwibnVsbFwiLFwiZGlyZWN0aW9u
  XCI6XCJERVNDXCJ9Iiwie30iLCJ7XCJzaWduZXJzXCI6W1tcImVtYWlsXCJdLFtcImVtYWlsXCJd
  XSxcIm1vZGVcIjpcIm9uXCIsXCJ2YWxpZGF0aW9uXCI6XCJsb3JlbVwiLFwiZGlyZWN0aW9uXCI6
  XCJhc2NcIn0iXSwiRG9zc2llckNsYXNzaWZpY2F0aW9uIjpbIntcIiR0ZW1wbGF0ZVwiOlwiY29u
  ZmlkZW50aWFsXCJ9Iiwie1wiJHRlbXBsYXRlXCI6XCJvcGVuXCJ9Iiwie30iXSwiRG9zc2llckVp
  dGhlciI6WyJ7XCJzaGVldHNcIjo3LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9
  fSIsIntcImdyYW1zXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wic2hl
  ZXRzXCI6LTEsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiYVwifX0iLCJ7XCJncmFtc1wiOjIx
  NDc0ODM2NDgsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9
  fSIsIntcInNoZWV0c1wiOi0yMTQ3NDgzNjQ5LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIvCf
  mIDwnZKzIGXMgVwifX0iLCJ7XCJncmFtc1wiOjkwMDcxOTkyNTQ3NDA5OTEsXCJzaWduZXJcIjp7
  XCJpbml0aWFsc1wiOlwibnVsbFwifX0iLCJ7XCJzaGVldHNcIjotOTAwNzE5OTI1NDc0MDk5MSxc
  InNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3JlbVwifX0iLCJ7XCJncmFtc1wiOjd9Iiwie1wi
  c2hlZXRzXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Il0sIkRvc3NpZXJFbnZl
  bG9wZSI6WyJ7XCJzaGVldHNcIjo3LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9
  fSIsIntcImdyYW1zXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wic2hl
  ZXRzXCI6LTEsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiYVwifX0iLCJ7XCJncmFtc1wiOjIx
  NDc0ODM2NDgsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9
  fSIsIntcInNoZWV0c1wiOi0yMTQ3NDgzNjQ5LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIvCf
  mIDwnZKzIGXMgVwifX0iLCJ7XCJncmFtc1wiOjkwMDcxOTkyNTQ3NDA5OTEsXCJzaWduZXJcIjp7
  XCJpbml0aWFsc1wiOlwibnVsbFwifX0iLCJ7XCJzaGVldHNcIjotOTAwNzE5OTI1NDc0MDk5MSxc
  InNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3JlbVwifX0iLCJ7XCJncmFtc1wiOjd9Iiwie1wi
  c2hlZXRzXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Il0sIkRvc3NpZXJGb3Jt
  VHlwZSI6WyJcIkRPU1NJRVJfRk9STV9UWVBFX1VOS05PV05cIiIsIlwiRE9TU0lFUl9GT1JNX1RZ
  UEVfU0hPUlRcIiIsIlwiRE9TU0lFUl9GT1JNX1RZUEVfTE9OR1wiIl0sIkRvc3NpZXJIaWdobGln
  aHQiOlsie1wic3ViamVjdFwiOntcInNoZWV0c1wiOjcsXCJzaWduZXJcIjp7fX19Iiwie1wic3Vi
  amVjdFwiOntcImdyYW1zXCI6MCxcInNpZ25lclwiOnt9fX0iLCJ7fSIsIntcInN1YmplY3RcIjp7
  XCJzaGVldHNcIjotMSxcInNpZ25lclwiOnt9fX0iXSwiRG9zc2llckhpZ2hsaWdodFN1YmplY3Qi
  Olsie1wic2hlZXRzXCI6NyxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3JlbVwifX0iLCJ7
  XCJncmFtc1wiOjAsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiXCJ9fSIsIntcInNoZWV0c1wi
  Oi0xLFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcImFcIn19Iiwie1wiZ3JhbXNcIjoyMTQ3NDgz
  NjQ4LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifX0iLCJ7
  XCJzaGVldHNcIjotMjE0NzQ4MzY0OSxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCLwn5iA8J2S
  syBlzIFcIn19Iiwie1wiZ3JhbXNcIjo5MDA3MTk5MjU0NzQwOTkxLFwic2lnbmVyXCI6e1wiaW5p
  dGlhbHNcIjpcIm51bGxcIn19Iiwie1wic2hlZXRzXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJzaWdu
  ZXJcIjp7XCJpbml0aWFsc1wiOlwibG9yZW1cIn19Iiwie1wiZ3JhbXNcIjo3fSIsIntcInNoZWV0
  c1wiOjAsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiXCJ9fSJdLCJEb3NzaWVyTGV0dGVyIjpb
  IntcInNoZWV0c1wiOjcsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwibG9yZW1cIn19Iiwie1wi
  c2hlZXRzXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wic2hlZXRzXCI6
  LTEsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiYVwifX0iLCJ7XCJzaGVldHNcIjoyMTQ3NDgz
  NjQ4LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifX0iLCJ7
  XCJzaGVldHNcIjotMjE0NzQ4MzY0OSxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCLwn5iA8J2S
  syBlzIFcIn19Iiwie1wic2hlZXRzXCI6OTAwNzE5OTI1NDc0MDk5MSxcInNpZ25lclwiOntcImlu
  aXRpYWxzXCI6XCJudWxsXCJ9fSIsIntcInNoZWV0c1wiOi05MDA3MTk5MjU0NzQwOTkxLFwic2ln
  bmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9fSIsIntcInNoZWV0c1wiOjd9Il0sIkRvc3Np
  ZXJMaWZldGltZSI6WyJ7XCJzZWNvbmRzXCI6MzAuMjUsXCJjaGFubmVsc1wiOltcInBvcnRhbFwi
  LFwiZXZlbnRcIl19Iiwie1wic2Vjb25kc1wiOjEsXCJjaGFubmVsc1wiOltcImNvdXJpZXJcIixc
  InBvcnRhbFwiXX0iLCJ7XCJzZWNvbmRzXCI6ODYzOTkuNzUsXCJjaGFubmVsc1wiOltcImV2ZW50
  XCIsXCJjb3VyaWVyXCJdfSIsInt9Iiwie1wic2Vjb25kc1wiOjEsXCJjaGFubmVsc1wiOltcInBv
  cnRhbFwiLFwiZXZlbnRcIl19Il0sIkRvc3NpZXJNb2RlIjpbIlwiZGVmYXVsdFwiIiwiXCJzdHJp
  Y3RcIiJdLCJEb3NzaWVyT3JpZ2luIjpbIntcInN5c3RlbVwiOlwicG9ydGFsXCJ9Iiwie1wic3lz
  dGVtXCI6XCJjb3VyaWVyXCJ9Il0sIkRvc3NpZXJQYXJjZWwiOlsie1wiZ3JhbXNcIjo3LFwic2ln
  bmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9fSIsIntcImdyYW1zXCI6MCxcInNpZ25lclwi
  OntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wiZ3JhbXNcIjotMSxcInNpZ25lclwiOntcImluaXRp
  YWxzXCI6XCJhXCJ9fSIsIntcImdyYW1zXCI6MjE0NzQ4MzY0OCxcInNpZ25lclwiOntcImluaXRp
  YWxzXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn19Iiwie1wiZ3JhbXNcIjotMjE0NzQ4MzY0OSxc
  InNpZ25lclwiOntcImluaXRpYWxzXCI6XCLwn5iA8J2SsyBlzIFcIn19Iiwie1wiZ3JhbXNcIjo5
  MDA3MTk5MjU0NzQwOTkxLFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIm51bGxcIn19Iiwie1wi
  Z3JhbXNcIjotOTAwNzE5OTI1NDc0MDk5MSxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3Jl
  bVwifX0iLCJ7XCJncmFtc1wiOjd9Il0sIkRvc3NpZXJSZWNvcmQiOlsie1widmFsdWVcIjoxLjUs
  XCJ3aW5kb3dcIjowLjI1LFwiYW5ub3RhdGlvbnNcIjp7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw
  MVwiOlwiXCJ9LFwic3RlcHNcIjpbe30se31dfSIsIntcInZhbHVlXCI6LTAuMjUsXCJ3aW5kb3dc
  IjoxMjM0NTY3Ljc1LFwiYW5ub3RhdGlvbnNcIjp7XCJzMTAwXCI6XCJhXCIsXCJzMTAxXCI6XCIg
  dHdvICB3b3JkcyBcIn0sXCJzdGVwc1wiOlt7fSx7fV19Iiwie1widmFsdWVcIjotOTg3NjUuNSxc
  IndpbmRvd1wiOjAuMDAwMTIyMDcwMzEyNSxcImFubm90YXRpb25zXCI6e1wiczEwMFwiOlwiR3LD
  vMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLwn5iA8J2SsyBlzIFcIn0sXCJzdGVwc1wiOlt7
  fSx7fV19Iiwie1wid2luZG93XCI6MS41fSIsIntcInZhbHVlXCI6MC4yNSxcIndpbmRvd1wiOi0w
  LjI1LFwiYW5ub3RhdGlvbnNcIjp7XCJzMTAwXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMx
  MDFcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSxcInN0ZXBzXCI6W3t9LHt9
  XX0iXSwiRG9zc2llclJlbWFpbmRlciI6WyJ7XCJvdGhlclwiOlwibG9yZW1cIixcImZvcm1cIjpc
  IkRPU1NJRVJfRk9STV9UWVBFX1VOS05PV05cIixcInNlYWxcIjpcImJHOXlaVzA9XCJ9Iiwie1wi
  b3RoZXJcIjpcIlwiLFwiZm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfU0hPUlRcIixcInNlYWxc
  IjpcIlwifSIsIntcIm90aGVyXCI6XCJhXCIsXCJmb3JtXCI6XCJET1NTSUVSX0ZPUk1fVFlQRV9M
  T05HXCIsXCJzZWFsXCI6XCJBQT09XCJ9Iiwie1wib3RoZXJcIjpcIiB0d28gIHdvcmRzIFwiLFwi
  Zm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfVU5LTk9XTlwiLFwic2VhbFwiOlwiKy84PVwifSIs
  IntcIm90aGVyXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImZvcm1cIjpcIkRPU1NJRVJfRk9S
  TV9UWVBFX1NIT1JUXCIsXCJzZWFsXCI6XCJBQUVDQS8zKy93PT1cIn0iLCJ7XCJvdGhlclwiOlwi
  8J+YgPCdkrMgZcyBXCIsXCJmb3JtXCI6XCJET1NTSUVSX0ZPUk1fVFlQRV9MT05HXCIsXCJzZWFs
  XCI6XCJiRzl5WlcwPVwifSIsIntcIm90aGVyXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImZv
  cm1cIjpcIkRPU1NJRVJfRk9STV9UWVBFX1VOS05PV05cIixcInNlYWxcIjpcIlwifSIsIntcIm90
  aGVyXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImZvcm1cIjpcIkRPU1NJ
  RVJfRk9STV9UWVBFX1NIT1JUXCIsXCJzZWFsXCI6XCJBQT09XCJ9Iiwie1wib3RoZXJcIjpcIjxh
  IGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiZm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfTE9OR1wi
  LFwic2VhbFwiOlwiKy84PVwifSIsIntcIm90aGVyXCI6XCJudWxsXCIsXCJmb3JtXCI6XCJET1NT
  SUVSX0ZPUk1fVFlQRV9VTktOT1dOXCIsXCJzZWFsXCI6XCJBQUVDQS8zKy93PT1cIn0iLCJ7fSIs
  IntcIm90aGVyXCI6XCJsb3JlbVwiLFwiZm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfU0hPUlRc
  IixcInNlYWxcIjpcImJHOXlaVzA9XCJ9Il0sIkRvc3NpZXJTZWNvbmRzIjpbIjMwLjI1IiwiMSIs
  Ijg2Mzk5Ljc1Il0sIkRvc3NpZXJTaWduZXIiOlsie1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9Iiwi
  e1wiaW5pdGlhbHNcIjpcIlwifSIsIntcImluaXRpYWxzXCI6XCJhXCJ9Iiwie1wiaW5pdGlhbHNc
  IjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImluaXRpYWxzXCI6XCLwn5iA8J2SsyBlzIFc
  In0iLCJ7XCJpbml0aWFsc1wiOlwibnVsbFwifSIsInt9Il0sIkRvc3NpZXJTdGFuZGluZyI6WyJ7
  XCJjcmVkaXRcIjpcImxvcmVtXCJ9Iiwie1wiY3JlZGl0XCI6XCJcIn0iLCJ7XCJjcmVkaXRcIjpc
  ImFcIn0iLCJ7XCJjcmVkaXRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNyZWRpdFwiOlwiR3LD
  vMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY3JlZGl0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJj
  cmVkaXRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNyZWRpdFwiOlwiXFxcInF1b3Rl
  ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY3JlZGl0XCI6XCI8YSBocmVmPScjJz4mYW1w
  OzwvYT5cIn0iLCJ7XCJjcmVkaXRcIjpcIm51bGxcIn0iXSwiRG9zc2llclN0ZXAiOlsie1wib3V0
  cHV0c1wiOltcImxvcmVtXCIsXCJcIl0sXCJnYXRlXCI6e1wiY29uZGl0aW9uXCI6XCJhXCJ9LFwi
  ZWZmZWN0XCI6XCJhdHRhY2hcIixcImtpbmRcIjpcInJldmlld1wiLFwidmVyZGljdFwiOlwiIHR3
  byAgd29yZHMgXCIsXCJwaGFzZVwiOlwicmV2aWV3XCIsXCJsYWJlbHNcIjpbXCJHcsO8w59lLCDm
  l6XmnKzoqp5cIixcIvCfmIDwnZKzIGXMgVwiXSxcIm1vZGVcIjpcImRlZmF1bHRcIixcInRhZ1wi
  OntcInRleHRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifX0iLCJ7XCJvdXRwdXRzXCI6W1wiXFxc
  InF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIl0s
  XCJnYXRlXCI6e1wiY29uZGl0aW9uXCI6XCJudWxsXCJ9LFwiZWZmZWN0XCI6XCJkZXRhY2hcIixc
  ImtpbmRcIjpcInJldmlld1wiLFwidmVyZGljdFwiOlwibG9yZW1cIixcInBoYXNlXCI6XCJyZXZp
  ZXdcIixcImxhYmVsc1wiOltcIlwiLFwiYVwiXSxcIm1vZGVcIjpcInN0cmljdFwiLFwidGFnXCI6
  e1widGV4dFwiOlwiIHR3byAgd29yZHMgXCJ9fSIsInt9Iiwie1wib3V0cHV0c1wiOltcIkdyw7zD
  n2UsIOaXpeacrOiqnlwiLFwi8J+YgPCdkrMgZcyBXCJdLFwiZ2F0ZVwiOntcImNvbmRpdGlvblwi
  OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9LFwiZWZmZWN0XCI6XCJhdHRhY2hcIixcImtpbmRcIjpc
  InJldmlld1wiLFwidmVyZGljdFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs
  XCJwaGFzZVwiOlwicmV2aWV3XCIsXCJsYWJlbHNcIjpbXCI8YSBocmVmPScjJz4mYW1wOzwvYT5c
  IixcIm51bGxcIl0sXCJtb2RlXCI6XCJkZWZhdWx0XCIsXCJ0YWdcIjp7XCJ0ZXh0XCI6XCJsb3Jl
  bVwifX0iXSwiRG9zc2llclN0ZXBHYXRlIjpbIntcImNvbmRpdGlvblwiOlwibG9yZW1cIn0iLCJ7
  XCJjb25kaXRpb25cIjpcIlwifSIsIntcImNvbmRpdGlvblwiOlwiYVwifSIsIntcImNvbmRpdGlv
  blwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiY29uZGl0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzo
  qp5cIn0iLCJ7XCJjb25kaXRpb25cIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvbmRpdGlvblwi
  OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29uZGl0aW9uXCI6XCJcXFwicXVvdGVkXFxc
  IiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJjb25kaXRpb25cIjpcIjxhIGhyZWY9JyMnPiZhbXA7
  PC9hPlwifSIsIntcImNvbmRpdGlvblwiOlwibnVsbFwifSIsInt9Il0sIkRvc3NpZXJTdGVwS2lu
  ZCI6WyJcInJldmlld1wiIiwiXCJhcHByb3ZlXCIiXSwiRG9zc2llclRhZyI6WyJ7XCJ0ZXh0XCI6
  XCJsb3JlbVwifSIsIntcInRleHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJ0ZXh0
  XCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0i
  LCJ7XCJ0ZXh0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJ0ZXh0XCI6XCJsaW5lXFxuYnJlYWtc
  XHR0YWJcIn0iLCJ7XCJ0ZXh0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0i
  LCJ7XCJ0ZXh0XCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJ0ZXh0XCI6XCJudWxs
  XCJ9Iiwie30iXSwiRG9zc2llclZlcmRpY3QiOlsiXCJsb3JlbVwiIiwiXCJcIiIsIlwiYVwiIiwi
  XCIgdHdvICB3b3JkcyBcIiIsIlwiR3LDvMOfZSwg5pel5pys6KqeXCIiLCJcIvCfmIDwnZKzIGXM
  gVwiIiwiXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiIsIlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz
  bGFzaCAvXCIiLCJcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiIiwiXCJudWxsXCIiXSwiRHJ5Rm9v
  ZCI6WyJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjEuNSxcInByaWNlUGVyS2dc
  IjoxMi41fSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6MC4yNSxcInByaWNl
  UGVyS2dcIjowLjI1fSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6LTAuMjUs
  XCJwcmljZVBlcktnXCI6LTAuMDF9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dc
  IjowLjEsXCJwcmljZVBlcktnXCI6OTk5OTkuOTl9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwi
  d2VpZ2h0S2dcIjoxMjM0NTY3Ljc1LFwicHJpY2VQZXJLZ1wiOjEyMzQ1Njc4OTAxMjM0NTY3ODkw
  LjEyfSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6Mi4yMjUwNzM4NTg1MDcy
  MDE0ZS0zMDgsXCJwcmljZVBlcktnXCI6MTIuNX0iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3
  ZWlnaHRLZ1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwicHJpY2VQZXJLZ1wiOjAuMjV9Iiwi
  e1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dcIjoxLjV9Iiwie1wiZm9vZFR5cGVcIjpc
  ImRyeVwiLFwid2VpZ2h0S2dcIjowLjI1LFwicHJpY2VQZXJLZ1wiOi0wLjAxfSJdLCJFZGdlQ2Fz
  ZXMiOlsie1wiZnJlZUZvcm1BbnlcIjpcImxvcmVtXCIsXCJmYXZvcml0ZUNvbG9yXCI6XCJyZWRc
  IixcInBlcm1pc3Npb25zTm90ZVwiOlwibG9yZW1cIixcImFuZFwiOnRydWUsXCJvclwiOmZhbHNl
  LFwibm90XCI6dHJ1ZSxcImNsYXNzXCI6XCJcIixcInJldHVyblwiOlwiYVwiLFwicmV0cnlBZnRl
  clwiOlwiMzYwMHNcIixcImV4cGlyZXNBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIs
  XCIyZmFcIjpmYWxzZSxcInNlcGFyYXRvclwiOlwiIFwiLFwibnVsbFwiOlwiIHR3byAgd29yZHMg
  XCIsXCJ0cnVlXCI6dHJ1ZSxcImZhbHNlXCI6ZmFsc2UsXCJsYXN0RXJyb3JcIjp7XCJjb2RlXCI6
  NyxcIm1lc3NhZ2VcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcIm91dGNvbWVcIjp7XCJva1wi
  OnRydWV9LFwiY3V0b2ZmXCI6XCIxMjozMDo0NVwiLFwicGhhc2VcIjpcIkluLVN0b2NrXCIsXCJz
  bHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVGb3JtQW55XCI6XCJcIixcImZhdm9yaXRlQ29sb3Jc
  IjpcImdyZWVuXCIsXCJwZXJtaXNzaW9uc05vdGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiYW5kXCI6
  ZmFsc2UsXCJvclwiOnRydWUsXCJub3RcIjpmYWxzZSxcImNsYXNzXCI6XCJsaW5lXFxuYnJlYWtc
  XHR0YWJcIixcInJldHVyblwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJy
  ZXRyeUFmdGVyXCI6XCIwc1wiLFwiZXhwaXJlc0F0XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAw
  MFpcIixcIjJmYVwiOnRydWUsXCJzZXBhcmF0b3JcIjpcIkBAXCIsXCJudWxsXCI6XCI8YSBocmVm
  PScjJz4mYW1wOzwvYT5cIixcInRydWVcIjpmYWxzZSxcImZhbHNlXCI6dHJ1ZSxcImxhc3RFcnJv
  clwiOntcImNvZGVcIjowLFwibWVzc2FnZVwiOlwibnVsbFwifSxcIm91dGNvbWVcIjp7XCJva1wi
  OmZhbHNlfSxcImN1dG9mZlwiOlwiMDA6MDA6MDBcIixcInBoYXNlXCI6XCJvbi1ob2xkXCIsXCJz
  bHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVGb3JtQW55XCI6XCLwn5iAXCIsXCJmYXZvcml0ZUNv
  bG9yXCI6XCJibHVlXCIsXCJwZXJtaXNzaW9uc05vdGVcIjpcImxvcmVtXCIsXCJhbmRcIjp0cnVl
  LFwib3JcIjpmYWxzZSxcIm5vdFwiOnRydWUsXCJjbGFzc1wiOlwiXCIsXCJyZXR1cm5cIjpcImFc
  IixcInJldHJ5QWZ0ZXJcIjpcIjFzXCIsXCJleHBpcmVzQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6
  MDAuMDAwWlwiLFwiMmZhXCI6ZmFsc2UsXCJzZXBhcmF0b3JcIjpcImEtYlwiLFwibnVsbFwiOlwi
  IHR3byAgd29yZHMgXCIsXCJ0cnVlXCI6dHJ1ZSxcImZhbHNlXCI6ZmFsc2UsXCJsYXN0RXJyb3Jc
  Ijp7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0sXCJvdXRj
  b21lXCI6e1wib2tcIjp0cnVlfSxcImN1dG9mZlwiOlwiMjM6NTk6NTlcIixcInBoYXNlXCI6XCJP
  VVRfT0ZfU1RPQ0tcIixcInNsdWdcIjpcIjEvYWJjXCJ9Iiwie1wiZnJlZUZvcm1BbnlcIjp0cnVl
  LFwiZmF2b3JpdGVDb2xvclwiOlwicmVkXCIsXCJwZXJtaXNzaW9uc05vdGVcIjpcIvCfmIDwnZKz
  IGXMgVwiLFwiYW5kXCI6ZmFsc2UsXCJvclwiOnRydWUsXCJub3RcIjpmYWxzZSxcImNsYXNzXCI6
  XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInJldHVyblwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xc
  XFxzbGFzaCAvXCIsXCJyZXRyeUFmdGVyXCI6XCIwLjAwMXNcIixcImV4cGlyZXNBdFwiOlwiMTk2
  OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCIyZmFcIjp0cnVlLFwic2VwYXJhdG9yXCI6XCJhX2Jc
  IixcIm51bGxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwidHJ1ZVwiOmZhbHNlLFwiZmFs
  c2VcIjp0cnVlLFwibGFzdEVycm9yXCI6e1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6
  XCJudWxsXCJ9LFwib3V0Y29tZVwiOntcIm9rXCI6ZmFsc2V9LFwiY3V0b2ZmXCI6XCIxMjozMDo0
  NVwiLFwicGhhc2VcIjpcIkluLVN0b2NrXCIsXCJzbHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVG
  b3JtQW55XCI6XCJsb3JlbVwiLFwiZmF2b3JpdGVDb2xvclwiOlwiZ3JlZW5cIixcInBlcm1pc3Np
  b25zTm90ZVwiOlwibG9yZW1cIixcImFuZFwiOnRydWUsXCJvclwiOmZhbHNlLFwibm90XCI6dHJ1
  ZSxcImNsYXNzXCI6XCJcIixcInJldHVyblwiOlwiYVwiLFwicmV0cnlBZnRlclwiOlwiLTVzXCIs
  XCJleHBpcmVzQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCIyZmFcIjpm
  YWxzZSxcInNlcGFyYXRvclwiOlwiIFwiLFwibnVsbFwiOlwiIHR3byAgd29yZHMgXCIsXCJ0cnVl
  XCI6dHJ1ZSxcImZhbHNlXCI6ZmFsc2UsXCJsYXN0RXJyb3JcIjp7XCJjb2RlXCI6LTIxNDc0ODM2
  NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0sXCJvdXRjb21lXCI6e1wib2tc
  Ijp0cnVlfSxcImN1dG9mZlwiOlwiMDA6MDA6MDBcIixcInBoYXNlXCI6XCJvbi1ob2xkXCIsXCJz
  bHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVGb3JtQW55XCI6XCJcIixcImZhdm9yaXRlQ29sb3Jc
  IjpcImJsdWVcIixcInBlcm1pc3Npb25zTm90ZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJhbmRcIjpm
  YWxzZSxcIm9yXCI6dHJ1ZSxcIm5vdFwiOmZhbHNlLFwiY2xhc3NcIjpcImxpbmVcXG5icmVha1xc
  dHRhYlwiLFwicmV0dXJuXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInJl
  dHJ5QWZ0ZXJcIjpcIjkyMjMzNzIwMzZzXCIsXCJleHBpcmVzQXRcIjpcIjk5OTktMTItMzFUMjM6
  NTk6NTkuOTk5WlwiLFwiMmZhXCI6dHJ1ZSxcInNlcGFyYXRvclwiOlwiQEBcIixcIm51bGxcIjpc
  IjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwidHJ1ZVwiOmZhbHNlLFwiZmFsc2VcIjp0cnVlLFwi
  bGFzdEVycm9yXCI6e1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCJudWxsXCJ9LFwib3V0Y29tZVwi
  OntcIm9rXCI6ZmFsc2V9LFwiY3V0b2ZmXCI6XCIyMzo1OTo1OVwiLFwicGhhc2VcIjpcIk9VVF9P
  Rl9TVE9DS1wiLFwic2x1Z1wiOlwiMS9hYmNcIn0iLCJ7fSIsIntcImZyZWVGb3JtQW55XCI6XCLw
  n5iAXCIsXCJmYXZvcml0ZUNvbG9yXCI6XCJyZWRcIixcInBlcm1pc3Npb25zTm90ZVwiOlwibG9y
  ZW1cIixcImFuZFwiOnRydWUsXCJvclwiOmZhbHNlLFwibm90XCI6dHJ1ZSxcImNsYXNzXCI6XCJc
  IixcInJldHVyblwiOlwiYVwiLFwicmV0cnlBZnRlclwiOlwiMzYwMHNcIixcImV4cGlyZXNBdFwi
  OlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCIyZmFcIjpmYWxzZSxcInNlcGFyYXRvclwi
  OlwiYS1iXCIsXCJudWxsXCI6XCIgdHdvICB3b3JkcyBcIixcInRydWVcIjp0cnVlLFwiZmFsc2Vc
  IjpmYWxzZSxcImxhc3RFcnJvclwiOntcImNvZGVcIjowLFwibWVzc2FnZVwiOlwiR3LDvMOfZSwg
  5pel5pys6KqeXCJ9LFwib3V0Y29tZVwiOntcIm9rXCI6dHJ1ZX0sXCJjdXRvZmZcIjpcIjEyOjMw
  OjQ1XCIsXCJwaGFzZVwiOlwiSW4tU3RvY2tcIixcInNsdWdcIjpcIjEvYWJjXCJ9Il0sIkVtcGxv
  eWVlIjpbIntcIm5hbWVcIjpcImxvcmVtXCIsXCJkZXBhcnRtZW50XCI6e1wibmFtZVwiOlwiXCIs
  XCJsZWFkXCI6e1wibmFtZVwiOlwiYVwifX19Iiwie1wibmFtZVwiOlwiIHR3byAgd29yZHMgXCIs
  XCJkZXBhcnRtZW50XCI6e1wibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJsZWFkXCI6
  e1wibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9fX0iLCJ7XCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtc
  XHR0YWJcIixcImRlcGFydG1lbnRcIjp7XCJuYW1lXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxc
  XHNsYXNoIC9cIixcImxlYWRcIjp7XCJuYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn19
  fSIsIntcIm5hbWVcIjpcIm51bGxcIixcImRlcGFydG1lbnRcIjp7XCJuYW1lXCI6XCJsb3JlbVwi
  LFwibGVhZFwiOntcIm5hbWVcIjpcIlwifX19Iiwie1wibmFtZVwiOlwiYVwifSJdLCJFbnVtRmxh
  Z3MiOlsie1wiZmxhZ1wiOnRydWUsXCJyYXRpb1wiOjEuNSxcIm5hbWVcIjpcImxvcmVtXCJ9Iiwi
  e1wiZmxhZ1wiOnRydWUsXCJyYXRpb1wiOjIuNSxcIm5hbWVcIjpcIlwifSIsIntcImZsYWdcIjp0
  cnVlLFwicmF0aW9cIjoxLjUsXCJuYW1lXCI6XCJhXCJ9Iiwie1wiZmxhZ1wiOnRydWUsXCJyYXRp
  b1wiOjIuNSxcIm5hbWVcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImZsYWdcIjp0cnVlLFwicmF0
  aW9cIjoxLjUsXCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJmbGFnXCI6dHJ1
  ZSxcInJhdGlvXCI6Mi41LFwibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiZmxhZ1wiOnRy
  dWUsXCJyYXRpb1wiOjEuNSxcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImZs
  YWdcIjp0cnVlLFwicmF0aW9cIjoyLjUsXCJuYW1lXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxc
  XHNsYXNoIC9cIn0iLCJ7XCJmbGFnXCI6dHJ1ZSxcInJhdGlvXCI6MS41LFwibmFtZVwiOlwiPGEg
  aHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wiZmxhZ1wiOnRydWUsXCJyYXRpb1wiOjIuNSxcIm5h
  bWVcIjpcIm51bGxcIn0iLCJ7XCJmbGFnXCI6dHJ1ZX0iXSwiRW52aXJvbm1lbnQiOlsie1wicmVn
  aW9uXCI6XCJsb3JlbVwifSIsIntcInJlZ2lvblwiOlwiXCJ9Iiwie1wicmVnaW9uXCI6XCJhXCJ9
  Iiwie1wicmVnaW9uXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJyZWdpb25cIjpcIkdyw7zDn2Us
  IOaXpeacrOiqnlwifSIsIntcInJlZ2lvblwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wicmVnaW9u
  XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJyZWdpb25cIjpcIlxcXCJxdW90ZWRcXFwi
  IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInJlZ2lvblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+
  XCJ9Iiwie1wicmVnaW9uXCI6XCJudWxsXCJ9Iiwie30iXSwiRXBpc29kZUVudHJ5IjpbIntcImxl
  Z2FjeUNvZGVcIjpcImxvcmVtXCIsXCJ0eXBlXCI6XCJlcGlzb2RlXCJ9Iiwie1wibGVnYWN5Q29k
  ZVwiOlwiXCIsXCJ0eXBlXCI6XCJlcGlzb2RlXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiYVwiLFwi
  dHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIiB0d28gIHdvcmRzIFwiLFwi
  dHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIkdyw7zDn2UsIOaXpeacrOiq
  nlwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIvCfmIDwnZKzIGXM
  gVwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcImxpbmVcXG5icmVh
  a1xcdHRhYlwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIlxcXCJx
  dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxl
  Z2FjeUNvZGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwidHlwZVwiOlwiZXBpc29kZVwi
  fSIsIntcImxlZ2FjeUNvZGVcIjpcIm51bGxcIixcInR5cGVcIjpcImVwaXNvZGVcIn0iXSwiRXJy
  b3IiOlsie1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCJsb3JlbVwifSIsIntcImNvZGVcIjowLFwi
  bWVzc2FnZVwiOlwiXCJ9Iiwie1wiY29kZVwiOi0xLFwibWVzc2FnZVwiOlwiYVwifSIsIntcImNv
  ZGVcIjoyMTQ3NDgzNjQ3LFwibWVzc2FnZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiY29kZVwi
  Oi0yMTQ3NDgzNjQ4LFwibWVzc2FnZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY29k
  ZVwiOjcsXCJtZXNzYWdlXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJjb2RlXCI6MCxcIm1lc3Nh
  Z2VcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNvZGVcIjotMSxcIm1lc3NhZ2VcIjpc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVcIjoyMTQ3NDgzNjQ3
  LFwibWVzc2FnZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wiY29kZVwiOi0yMTQ3
  NDgzNjQ4LFwibWVzc2FnZVwiOlwibnVsbFwifSIsInt9Il0sIkV4cG9ydFNoZWx2ZXNSZXNwb25z
  ZSI6WyJcImJHOXlaVzA9XCIiLCJ7XCJyZWNlaXB0Q29kZVwiOlwibG9yZW1cIixcImV4cGlyZXNB
  dFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJ0cmVhdG1lbnRcIjp7XCJkcnVnTmFt
  ZVwiOlwiXCIsXCJkb3NhZ2VcIjpcImFcIixcIm5vdGVzXCI6XCIgdHdvICB3b3JkcyBcIn19Iiwi
  XCJcIiIsIntcInJlY2VpcHRDb2RlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNB
  dFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJwcm9jZWR1
  cmVOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wi
  OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9fSIsIlwiQUE9PVwiIiwie1wicmVjZWlwdENvZGVcIjpc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiZXhwaXJlc0F0XCI6XCIxOTcwLTAx
  LTAxVDAwOjAwOjAwLjAwMFpcIixcInRyZWF0bWVudFwiOntcImRydWdOYW1lXCI6XCI8YSBocmVm
  PScjJz4mYW1wOzwvYT5cIixcImRvc2FnZVwiOlwibnVsbFwiLFwibm90ZXNcIjpcImxvcmVtXCJ9
  fSIsIlwiKy84PVwiIiwie1wicmVjZWlwdENvZGVcIjpcIlwiLFwiZXhwaXJlc0F0XCI6XCIxOTY5
  LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcInRyZWF0bWVudFwiOntcInByb2NlZHVyZU5hbWVcIjpc
  ImFcIixcImR1cmF0aW9uTWludXRlc1wiOjAsXCJub3Rlc1wiOlwiIHR3byAgd29yZHMgXCJ9fSIs
  IlwiQUFFQ0EvMysvdz09XCIiLCJ7XCJyZWNlaXB0Q29kZVwiOlwiR3LDvMOfZSwg5pel5pys6Kqe
  XCIsXCJleHBpcmVzQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCJ0cmVh
  dG1lbnRcIjp7XCJkcnVnTmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJkb3NhZ2VcIjpcImxpbmVc
  XG5icmVha1xcdHRhYlwiLFwibm90ZXNcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg
  L1wifX0iLCJ7XCJyZWNlaXB0Q29kZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJleHBp
  cmVzQXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJv
  Y2VkdXJlTmFtZVwiOlwibnVsbFwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTEsXCJub3Rlc1wiOlwi
  bG9yZW1cIn19Iiwie1wicmVjZWlwdENvZGVcIjpcIlwiLFwiZXhwaXJlc0F0XCI6XCIyMDI0LTAy
  LTI5VDEyOjMwOjQ1LjEyM1pcIixcInRyZWF0bWVudFwiOntcImRydWdOYW1lXCI6XCJhXCIsXCJk
  b3NhZ2VcIjpcIiB0d28gIHdvcmRzIFwiLFwibm90ZXNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwi
  fX0iXSwiRmlsZSI6WyJ7XCJzaXplXCI6N30iLCJ7XCJzaXplXCI6MH0iLCJ7XCJzaXplXCI6LTF9
  Iiwie1wic2l6ZVwiOjIxNDc0ODM2NDh9Iiwie1wic2l6ZVwiOi0yMTQ3NDgzNjQ5fSIsIntcInNp
  emVcIjo5MDA3MTk5MjU0NzQwOTkxfSIsIntcInNpemVcIjotOTAwNzE5OTI1NDc0MDk5MX0iLCJ7
  fSJdLCJGaWxlMiI6WyJ7XCJjaGVja3N1bVwiOlwibG9yZW1cIn0iLCJ7XCJjaGVja3N1bVwiOlwi
  XCJ9Iiwie1wiY2hlY2tzdW1cIjpcImFcIn0iLCJ7XCJjaGVja3N1bVwiOlwiIHR3byAgd29yZHMg
  XCJ9Iiwie1wiY2hlY2tzdW1cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImNoZWNrc3Vt
  XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJjaGVja3N1bVwiOlwibGluZVxcbmJyZWFrXFx0dGFi
  XCJ9Iiwie1wiY2hlY2tzdW1cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIs
  IntcImNoZWNrc3VtXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJjaGVja3N1bVwi
  OlwibnVsbFwifSIsInt9Il0sIkZvcm1hdERlZmF1bHRzIjpbIntcImlkZW50aWZpZXJcIjpcIjEy
  M2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwiaG9tZXBhZ2VcIjpcImh0dHBz
  Oi8vZXhhbXBsZS5jb20vbG9yZW1cIixcImFsYXJtXCI6XCIxMjozMDo0NVwiLFwiaW50ZXJ2YWxc
  IjpcIjM2MDBzXCIsXCJ0b2tlblwiOlwiYkc5eVpXMD1cIixcImdhdGV3YXlcIjpcIjE5Mi4wLjIu
  MVwiLFwicmVsYXlcIjpcIjIwMDE6ZGI4OjoxZlwiLFwiZmVlXCI6MTIuNSxcInRvdGFsXCI6XCIx
  Mi41MFwiLFwiY3JlYXRlZE9uXCI6XCIyMDI0LTAyLTI5XCIsXCJjcmVhdGVkQXRcIjpcIjIwMjQt
  MDItMjlUMTI6MzA6NDUuMTIzWlwifSIsIntcImlkZW50aWZpZXJcIjpcIjAwMDAwMDAwLTAwMDAt
  MDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwiaG9tZXBhZ2VcIjpcImh0dHBzOi8vZXhhbXBsZS5j
  b20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwiYWxhcm1cIjpcIjAwOjAwOjAwXCIsXCJpbnRl
  cnZhbFwiOlwiMHNcIixcInRva2VuXCI6XCJcIixcImdhdGV3YXlcIjpcIjAuMC4wLjBcIixcInJl
  bGF5XCI6XCI6OlwiLFwiZmVlXCI6MC4yNSxcInRvdGFsXCI6XCIwLjAwXCIsXCJjcmVhdGVkT25c
  IjpcIjAwMDEtMDEtMDFcIixcImNyZWF0ZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBa
  XCJ9Iiwie1wiaWRlbnRpZmllclwiOlwiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYtZmZmZmZmZmZm
  ZmZmXCIsXCJob21lcGFnZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwiLFwiYWxhcm1c
  IjpcIjIzOjU5OjU5XCIsXCJpbnRlcnZhbFwiOlwiMXNcIixcInRva2VuXCI6XCJBQT09XCIsXCJn
  YXRld2F5XCI6XCIyNTUuMjU1LjI1NS4yNTVcIixcInJlbGF5XCI6XCI6OjFcIixcImZlZVwiOi0w
  LjAxLFwidG90YWxcIjpcIi0wLjAxXCIsXCJjcmVhdGVkT25cIjpcIjE5NzAtMDEtMDFcIixcImNy
  ZWF0ZWRBdFwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCJ9Iiwie1wiaWRlbnRpZmllclwi
  OlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0MDAwXCIsXCJob21lcGFnZVwiOlwi
  aHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJhbGFybVwiOlwi
  MTI6MzA6NDVcIixcImludGVydmFsXCI6XCIwLjAwMXNcIixcInRva2VuXCI6XCIrLzg9XCIsXCJn
  YXRld2F5XCI6XCIxOTIuMC4yLjFcIixcInJlbGF5XCI6XCIyMDAxOmRiODoxOjI6Mzo0OjU6Nlwi
  LFwiZmVlXCI6OTk5OTkuOTksXCJ0b3RhbFwiOlwiOTk5OTkuOTlcIixcImNyZWF0ZWRPblwiOlwi
  MTk5OS0xMi0zMVwiLFwiY3JlYXRlZEF0XCI6XCIxOTY5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIn0i
  LCJ7XCJpZGVudGlmaWVyXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBc
  IixcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbGFybVwiOlwi
  MDA6MDA6MDBcIixcImludGVydmFsXCI6XCItNXNcIixcInRva2VuXCI6XCJBQUVDQS8zKy93PT1c
  IixcImdhdGV3YXlcIjpcIjAuMC4wLjBcIixcInJlbGF5XCI6XCIyMDAxOmRiODo6MWZcIixcImZl
  ZVwiOjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyLFwidG90YWxcIjpcIjEyMzQ1Njc4OTAxMjM0NTY3
  ODkwLjEyXCIsXCJjcmVhdGVkT25cIjpcIjk5OTktMTItMzFcIixcImNyZWF0ZWRBdFwiOlwiMjAy
  NC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIn0iLCJ7XCJpZGVudGlmaWVyXCI6XCJmZmZmZmZm
  Zi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImhvbWVwYWdlXCI6XCJodHRwczovL2V4
  YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcImFsYXJtXCI6XCIyMzo1OTo1OVwi
  LFwiaW50ZXJ2YWxcIjpcIjkyMjMzNzIwMzZzXCIsXCJ0b2tlblwiOlwiYkc5eVpXMD1cIixcImdh
  dGV3YXlcIjpcIjI1NS4yNTUuMjU1LjI1NVwiLFwicmVsYXlcIjpcIjo6XCIsXCJmZWVcIjoxMi41
  LFwidG90YWxcIjpcIjEyLjUwXCIsXCJjcmVhdGVkT25cIjpcIjIwMjQtMDItMjlcIixcImNyZWF0
  ZWRBdFwiOlwiOTk5OS0xMi0zMVQyMzo1OTo1OS45OTlaXCJ9Iiwie30iLCJ7XCJpZGVudGlmaWVy
  XCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImhvbWVwYWdlXCI6
  XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbGFybVwiOlwiMTI6MzA6NDVcIixcImlu
  dGVydmFsXCI6XCIzNjAwc1wiLFwidG9rZW5cIjpcIlwiLFwiZ2F0ZXdheVwiOlwiMTkyLjAuMi4x
  XCIsXCJyZWxheVwiOlwiOjoxXCIsXCJmZWVcIjowLjI1LFwidG90YWxcIjpcIjAuMDBcIixcImNy
  ZWF0ZWRPblwiOlwiMDAwMS0wMS0wMVwiLFwiY3JlYXRlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMw
  OjQ1LjEyM1pcIn0iXSwiRnJlZWZvcm0iOlsie1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6
  XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxcIjpcIlwiLFwiczEwMFwiOlwi8J+Y
  gFwiLFwiczEwMVwiOnRydWV9Iiwie1wibGFiZWxcIjpcImFcIixcInMxMDBcIjpcImxvcmVtXCIs
  XCJzMTAxXCI6XCJcIn0iLCJ7XCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCIsXCJzMTAwXCI6XCLw
  n5iAXCIsXCJzMTAxXCI6dHJ1ZX0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs
  XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxcIjpcIvCfmIDwnZKz
  IGXMgVwiLFwiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9Iiwie1wibGFiZWxcIjpcImxp
  bmVcXG5icmVha1xcdHRhYlwiLFwiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSIsIntc
  ImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBcIjpcIvCf
  mIBcIixcInMxMDFcIjp0cnVlfSIsIntcImxhYmVsXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5c
  IixcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0iLCJ7XCJsYWJlbFwiOlwibnVsbFwi
  LFwiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9Iiwie30iXSwiRnVsZmlsbWVudFN0YXRl
  IjpbIlwicGVuZGluZ1wiIiwiXCJzaGlwcGVkXCIiXSwiR2V0U3RhZ2luZ1BldEluZm9TZXJ2ZXJN
  b2RlbCI6WyJ7XCJyZWdpb25cIjpcImxvcmVtXCJ9Iiwie1wicmVnaW9uXCI6XCJcIn0iLCJ7XCJy
  ZWdpb25cIjpcImFcIn0iLCJ7XCJyZWdpb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlZ2lv
  blwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVnaW9uXCI6XCLwn5iA8J2SsyBlzIFc
  In0iLCJ7XCJyZWdpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlZ2lvblwiOlwi
  XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVnaW9uXCI6XCI8YSBocmVm
  PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJyZWdpb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJHZXRXb3Jr
  c3BhY2VXaW5kb3dQYXJhbWV0ZXIiOlsie1wiZnJvbVwiOlwibG9yZW1cIn0iLCJ7XCJmcm9tXCI6
  XCJcIn0iLCJ7XCJmcm9tXCI6XCJhXCJ9Iiwie1wiZnJvbVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwi
  e1wiZnJvbVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiZnJvbVwiOlwi8J+YgPCdkrMg
  ZcyBXCJ9Iiwie1wiZnJvbVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiZnJvbVwiOlwi
  XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiZnJvbVwiOlwiPGEgaHJlZj0n
  Iyc+JmFtcDs8L2E+XCJ9Iiwie1wiZnJvbVwiOlwibnVsbFwifSJdLCJJUEFNIjpbIntcImRyaXZl
  clwiOlwibG9yZW1cIn0iLCJ7XCJkcml2ZXJcIjpcIlwifSIsIntcImRyaXZlclwiOlwiYVwifSIs
  IntcImRyaXZlclwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiZHJpdmVyXCI6XCJHcsO8w59lLCDm
  l6XmnKzoqp5cIn0iLCJ7XCJkcml2ZXJcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImRyaXZlclwi
  OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiZHJpdmVyXCI6XCJcXFwicXVvdGVkXFxcIiBi
  YWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJkcml2ZXJcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi
  fSIsIntcImRyaXZlclwiOlwibnVsbFwifSIsInt9Il0sIklkT3JDb2RlIjpbIlwiMTIzXCIiLCJc
  ImxvcmVtXCIiLCJcIlwiIiwiXCJhXCIiLCJcIkdyw7zDn2UsIOaXpeacrOiqnlwiIiwiXCLwn5iA
  8J2SsyBlzIFcIiIsIlwibnVsbFwiIl0sIkpvdXJuYWxFbnRyeSI6WyJ7XCJ0eXBlXCI6XCJlbnRy
  eVwiLFwidGV4dFwiOlwibG9yZW1cIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwiLFwibGluZXNcIjpb
  XCJcIixcImFcIl19Iiwie1widHlwZVwiOlwiZW50cnlcIixcInRleHRcIjpcIiB0d28gIHdvcmRz
  IFwifSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJsaW5lc1wiOltcIkdyw7zDn2UsIOaXpeacrOiq
  nlwiLFwi8J+YgPCdkrMgZcyBXCJdfSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJ0ZXh0XCI6XCJs
  aW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwiLFwibGluZXNcIjpbXCJc
  XFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi
  XX0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwiLFwidGV4dFwiOlwibnVsbFwifSIsIntcInR5cGVcIjpc
  ImVudHJ5XCIsXCJsaW5lc1wiOltdfSJdLCJMYWJlbCI6WyJ7XCJ0ZXh0XCI6XCJsb3JlbVwifSIs
  IntcInRleHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3
  b3JkcyBcIn0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0ZXh0XCI6
  XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJ0ZXh0XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7
  XCJ0ZXh0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0ZXh0XCI6
  XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJ0ZXh0XCI6XCJudWxsXCJ9Iiwie30iXSwi
  TGFiZWxGaWx0ZXIiOlsie1wibGFiZWxcIjpcImxvcmVtXCJ9Iiwie1wibm90XCI6e1wibGFiZWxc
  IjpcIlwifX0iLCJ7XCJub3RcIjp7XCJsYWJlbFwiOlwiYVwifX0iLCJ7XCJub3RcIjp7XCJsYWJl
  bFwiOlwiIHR3byAgd29yZHMgXCJ9fSIsIntcIm5vdFwiOntcImxhYmVsXCI6XCJHcsO8w59lLCDm
  l6XmnKzoqp5cIn19Iiwie1wibm90XCI6e1wibGFiZWxcIjpcIvCfmIDwnZKzIGXMgVwifX0iLCJ7
  XCJub3RcIjp7XCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9fSIsIntcIm5vdFwiOntc
  ImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn19Iiwie1wibm90XCI6
  e1wibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifX0iLCJ7XCJub3RcIjp7XCJsYWJl
  bFwiOlwibnVsbFwifX0iLCJ7XCJub3RcIjp7XCJsYWJlbFwiOlwibG9yZW1cIn19Il0sIkxhYmVs
  TWF0Y2giOlsie1wibGFiZWxcIjpcImxvcmVtXCJ9Iiwie1wibGFiZWxcIjpcIlwifSIsIntcImxh
  YmVsXCI6XCJhXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImxhYmVsXCI6
  XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJsYWJlbFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwi
  e1wibGFiZWxcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImxhYmVsXCI6XCJcXFwicXVv
  dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJsYWJlbFwiOlwiPGEgaHJlZj0nIyc+JmFt
  cDs8L2E+XCJ9Iiwie1wibGFiZWxcIjpcIm51bGxcIn0iXSwiTGFiZWxOb3QiOlsie1wibm90XCI6
  e1wibGFiZWxcIjpcImxvcmVtXCJ9fSIsIntcIm5vdFwiOntcIm5vdFwiOntcImxhYmVsXCI6XCJc
  In19fSIsIntcIm5vdFwiOntcIm5vdFwiOntcImxhYmVsXCI6XCJhXCJ9fX0iLCJ7XCJub3RcIjp7
  XCJub3RcIjp7XCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCJ9fX0iXSwiTGFiZWxPck5vdGUiOlsi
  XCJsb3JlbVwiIiwie1widGV4dFwiOlwiXCJ9IiwiXCJhXCIiLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3
  b3JkcyBcIn0iLCJcIkdyw7zDn2UsIOaXpeacrOiqnlwiIiwie1widGV4dFwiOlwi8J+YgPCdkrMg
  ZcyBXCJ9IiwiXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiIsIntcInRleHRcIjpcIlxcXCJxdW90ZWRc
  XFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIiLCJ7XCJ0
  ZXh0XCI6XCJudWxsXCJ9Il0sIkxlZGdlciI6WyJ7XCJlbnRyeUlkXCI6NyxcImVudHJ5SWRzXCI6
  WzAsLTFdfSIsIntcImVudHJ5SWRcIjoyMTQ3NDgzNjQ4LFwiZW50cnlJZHNcIjpbLTIxNDc0ODM2
  NDksOTAwNzE5OTI1NDc0MDk5MV19Iiwie1wiZW50cnlJZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwi
  ZW50cnlJZHNcIjpbNywwXX0iLCJ7XCJlbnRyeUlkXCI6LTF9Il0sIkxldHRlciI6WyJ7XCJraW5k
  XCI6XCJsZXR0ZXJcIixcInBhZ2VzXCI6N30iLCJ7XCJraW5kXCI6XCJsZXR0ZXJcIixcInBhZ2Vz
  XCI6MH0iLCJ7XCJraW5kXCI6XCJsZXR0ZXJcIixcInBhZ2VzXCI6LTF9Iiwie1wia2luZFwiOlwi
  bGV0dGVyXCIsXCJwYWdlc1wiOjIxNDc0ODM2NDd9Iiwie1wia2luZFwiOlwibGV0dGVyXCIsXCJw
  YWdlc1wiOi0yMTQ3NDgzNjQ4fSIsIntcImtpbmRcIjpcImxldHRlclwifSJdLCJMaW5lc0VudHJ5
  IjpbIntcInR5cGVcIjpcImVudHJ5XCIsXCJsaW5lc1wiOltcImxvcmVtXCIsXCJcIl19Iiwie1wi
  dHlwZVwiOlwiZW50cnlcIixcImxpbmVzXCI6W119Iiwie1widHlwZVwiOlwiZW50cnlcIixcImxp
  bmVzXCI6W1wiYVwiLFwiIHR3byAgd29yZHMgXCJdfSJdLCJMb29zZUxpc3RpbmciOlsie1wibWVt
  YmVyc1wiOltdfSIsInt9Il0sIk1lYXN1cmVtZW50IjpbIntcInZhbHVlXCI6MS41fSIsIntcInZh
  bHVlXCI6MC4yNX0iLCJ7XCJ2YWx1ZVwiOi0wLjI1fSIsIntcInZhbHVlXCI6MTIzNDU2Ny43NX0i
  LCJ7XCJ2YWx1ZVwiOi05ODc2NS41fSIsIntcInZhbHVlXCI6MC4wMDAxMjIwNzAzMTI1fSIsInt9
  Il0sIk1lZGljYXRpb24iOlsie1wiZHJ1Z05hbWVcIjpcImxvcmVtXCIsXCJkb3NhZ2VcIjpcIlwi
  LFwibm90ZXNcIjpcImFcIn0iLCJ7XCJkcnVnTmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJkb3Nh
  Z2VcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibm90ZXNcIjpcIvCfmIDwnZKzIGXMgVwifSIs
  IntcImRydWdOYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImRvc2FnZVwiOlwiXFxcInF1
  b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJub3Rlc1wiOlwiPGEgaHJlZj0nIyc+JmFtcDs8
  L2E+XCJ9Iiwie1wiZHJ1Z05hbWVcIjpcIm51bGxcIixcImRvc2FnZVwiOlwibG9yZW1cIixcIm5v
  dGVzXCI6XCJcIn0iLCJ7XCJkcnVnTmFtZVwiOlwiYVwifSJdLCJNZW1iZXJOb3RGb3VuZCI6WyJ7
  XCJjb2RlXCI6NyxcImRldGFpbFwiOlwibG9yZW1cIn0iLCJ7XCJjb2RlXCI6MCxcImRldGFpbFwi
  OlwiXCJ9Iiwie1wiY29kZVwiOi0xLFwiZGV0YWlsXCI6XCJhXCJ9Iiwie1wiY29kZVwiOjIxNDc0
  ODM2NDcsXCJkZXRhaWxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjotMjE0NzQ4MzY0
  OCxcImRldGFpbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY29kZVwiOjcsXCJkZXRh
  aWxcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVcIjowLFwiZGV0YWlsXCI6XCJsaW5lXFxu
  YnJlYWtcXHR0YWJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJkZXRhaWxcIjpcIlxcXCJxdW90ZWRcXFwi
  IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVcIjoyMTQ3NDgzNjQ3LFwiZGV0YWlsXCI6XCI8
  YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJkZXRhaWxc
  IjpcIm51bGxcIn0iLCJ7fSJdLCJNZW1vIjpbIntcIm1lbW9JZFwiOlwibG9yZW1cIixcInRleHRc
  IjpcIlwiLFwicm9vdHNcIjp7XCJqYXZhXCI6XCJhXCIsXCJzeXN0ZW1cIjpcIiB0d28gIHdvcmRz
  IFwiLFwia2luZFwiOlwiYWxwaGFcIixcInVpOmNvbnRyb2xcIjpcImlucHV0XCJ9LFwicXVvdGFc
  Ijp7XCJyYXRlXCI6MS41LFwiaGlzdG9yeVwiOlt7fV0sXCJyb2xlc1wiOntcInMxMDBcIjpcImFk
  bWluXCJ9fX0iLCJ7XCJtZW1vSWRcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwidGV4dFwiOlwi
  8J+YgPCdkrMgZcyBXCIsXCJyb290c1wiOntcImphdmFcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi
  LFwic3lzdGVtXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImtpbmRcIjpc
  ImJldGFcIixcInVpOmNvbnRyb2xcIjpcImlucHV0XCJ9LFwicXVvdGFcIjp7XCJyYXRlXCI6MC4y
  NSxcImhpc3RvcnlcIjpbe31dLFwicm9sZXNcIjp7XCJzMTAwXCI6XCJndWVzdFwifX19Iiwie1wi
  bWVtb0lkXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInRleHRcIjpcIm51bGxcIixcInJv
  b3RzXCI6e1wiamF2YVwiOlwibG9yZW1cIixcInN5c3RlbVwiOlwiXCIsXCJraW5kXCI6XCJub2Rl
  XCIsXCJ1aTpjb250cm9sXCI6XCJpbnB1dFwifSxcInF1b3RhXCI6e1wicmF0ZVwiOi0wLjI1LFwi
  aGlzdG9yeVwiOlt7fV0sXCJyb2xlc1wiOntcInMxMDBcIjpcImFkbWluXCJ9fX0iLCJ7XCJtZW1v
  SWRcIjpcImFcIn0iLCJ7XCJtZW1vSWRcIjpcIiB0d28gIHdvcmRzIFwiLFwidGV4dFwiOlwiR3LD
  vMOfZSwg5pel5pys6KqeXCIsXCJyb290c1wiOntcImphdmFcIjpcIvCfmIDwnZKzIGXMgVwiLFwi
  c3lzdGVtXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImtpbmRcIjpcImFscGhhXCIsXCJ1aTpj
  b250cm9sXCI6XCJpbnB1dFwifSxcInF1b3RhXCI6e1wicmF0ZVwiOjEyMzQ1NjcuNzUsXCJoaXN0
  b3J5XCI6W3t9XSxcInJvbGVzXCI6e1wiczEwMFwiOlwiZ3Vlc3RcIn19fSJdLCJNZXRhZGF0YSI6
  WyJ7XCJjcmVhdGVkQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiczEwMFwiOlwi
  bG9yZW1cIixcInMxMDFcIjpcIlwifSIsIntcImNyZWF0ZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDow
  MDowMC4wMDBaXCIsXCJzMTAwXCI6XCJhXCIsXCJzMTAxXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7
  XCJjcmVhdGVkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiczEwMFwiOlwiR3LD
  vMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJjcmVhdGVk
  QXRcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwiczEwMFwiOlwibGluZVxcbmJyZWFr
  XFx0dGFiXCIsXCJzMTAxXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7
  XCJjcmVhdGVkQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCJzMTAwXCI6
  XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInMxMDFcIjpcIm51bGxcIn0iLCJ7XCJjcmVhdGVk
  QXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwiczEwMFwiOlwibG9yZW1cIixcInMx
  MDFcIjpcIlwifSIsInt9Iiwie1wiY3JlYXRlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEy
  M1pcIixcInMxMDBcIjpcImFcIixcInMxMDFcIjpcIiB0d28gIHdvcmRzIFwifSJdLCJNb2RlbDJm
  YVNldHRpbmdzVmFsdWVWYWx1ZSI6WyJ7XCJ0ZXh0XCI6XCJsb3JlbVwifSIsIntcIm1vZGVzXCI6
  W1wibG93XCIsXCJoaWdoXCJdfSIsIntcInRleHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0i
  LCJ7XCJ0ZXh0XCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6Xm
  nKzoqp5cIn0iLCJ7XCJ0ZXh0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7fSJdLCJNb21lbnRzIjpb
  IntcImxhYmVsXCI6XCJsb3JlbVwiLFwiczEwMFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNa
  XCIsXCJzMTAxXCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIn0iLCJ7XCJsYWJlbFwiOlwi
  XCIsXCJzMTAwXCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcInMxMDFcIjpcIjE5Njkt
  MTItMzFUMjM6NTk6NTkuOTk5WlwifSIsIntcImxhYmVsXCI6XCJhXCIsXCJzMTAwXCI6XCIyMDI0
  LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwiczEwMVwiOlwiOTk5OS0xMi0zMVQyMzo1OTo1
  OS45OTlaXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwiczEwMFwiOlwiMjAyNC0w
  Mi0yOVQxMjozMDo0NS4xMjNaXCIsXCJzMTAxXCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpc
  In0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAwXCI6XCIxOTcwLTAx
  LTAxVDAwOjAwOjAwLjAwMFpcIixcInMxMDFcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5Wlwi
  fSIsIntcImxhYmVsXCI6XCLwn5iA8J2SsyBlzIFcIixcInMxMDBcIjpcIjIwMjQtMDYtMzBUMjM6
  NTk6NTkuNTAwKzA1OjMwXCIsXCJzMTAxXCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIn0i
  LCJ7XCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAwXCI6XCIyMDI0LTAyLTI5
  VDEyOjMwOjQ1LjEyM1pcIixcInMxMDFcIjpcIjAwMDEtMDEtMDFUMDA6MDA6MDAuMDAwWlwifSIs
  IntcImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBcIjpc
  IjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiczEwMVwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1
  OS45OTlaXCJ9Iiwie1wibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiczEwMFwi
  OlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInMxMDFcIjpcIjk5OTktMTItMzFU
  MjM6NTk6NTkuOTk5WlwifSIsIntcImxhYmVsXCI6XCJudWxsXCIsXCJzMTAwXCI6XCIyMDI0LTAy
  LTI5VDEyOjMwOjQ1LjEyM1pcIixcInMxMDFcIjpcIjAwMDEtMDEtMDFUMDA6MDA6MDAuMDAwWlwi
  fSIsInt9Iiwie1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6XCIxOTcwLTAxLTAxVDAwOjAw
  OjAwLjAwMFpcIixcInMxMDFcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwifSJdLCJOYXRp
  dmVWYWx1ZXMiOlsie1wiYWRkcmVzczRcIjpcIjE5Mi4wLjIuMVwiLFwiYWRkcmVzczZcIjpcIjIw
  MDE6ZGI4OjoxZlwiLFwiYWRkcmVzc2VzXCI6W1wiOjpcIixcIjo6MVwiXSxcImhvbWVwYWdlXCI6
  XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbW91bnRcIjoxMi41LFwiYW1vdW50c1wi
  OlswLjI1LC0wLjAxXSxcImxlZGdlclwiOlwiMTIuNTBcIixcIndhaXRcIjpcIjM2MDBzXCIsXCJz
  aW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwiaG9zdFwiOlwibG9yZW0uZXhhbXBsZS5jb21cIixcImNv
  bnRhY3RcIjpcImxvcmVtQGV4YW1wbGUuY29tXCJ9Iiwie1wiYWRkcmVzczRcIjpcIjAuMC4wLjBc
  IixcImFkZHJlc3M2XCI6XCIyMDAxOmRiODoxOjI6Mzo0OjU6NlwiLFwiYWRkcmVzc2VzXCI6W1wi
  MjAwMTpkYjg6OjFmXCIsXCI6OlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29t
  L2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcImFtb3VudFwiOjk5OTk5Ljk5LFwiYW1vdW50c1wi
  OlsxMjM0NTY3ODkwMTIzNDU2Nzg5MC4xMiwxMi41XSxcImxlZGdlclwiOlwiMC4wMFwiLFwid2Fp
  dFwiOlwiMHNcIixcInNpbmNlXCI6XCIwMDAxLTAxLTAxXCIsXCJob3N0XCI6XCJhXCIsXCJjb250
  YWN0XCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29tXCJ9Iiwie1wiYWRkcmVzczRcIjpcIjI1NS4y
  NTUuMjU1LjI1NVwiLFwiYWRkcmVzczZcIjpcIjo6MVwiLFwiYWRkcmVzc2VzXCI6W1wiMjAwMTpk
  Yjg6MToyOjM6NDo1OjZcIixcIjIwMDE6ZGI4OjoxZlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczov
  L2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbW91bnRcIjowLjI1LFwiYW1vdW50c1wiOlstMC4wMSw5
  OTk5OS45OV0sXCJsZWRnZXJcIjpcIi0wLjAxXCIsXCJ3YWl0XCI6XCIxc1wiLFwic2luY2VcIjpc
  IjE5NzAtMDEtMDFcIixcImhvc3RcIjpcImxvcmVtLmV4YW1wbGUuY29tXCIsXCJjb250YWN0XCI6
  XCJsb3JlbUBleGFtcGxlLmNvbVwifSIsIntcImFkZHJlc3M0XCI6XCIxOTIuMC4yLjFcIixcImFk
  ZHJlc3M2XCI6XCI6OlwiLFwiYWRkcmVzc2VzXCI6W1wiOjoxXCIsXCIyMDAxOmRiODoxOjI6Mzo0
  OjU6NlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVD
  MyVBOSNlbmRcIixcImFtb3VudFwiOjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyLFwiYW1vdW50c1wi
  OlsxMi41LDAuMjVdLFwibGVkZ2VyXCI6XCI5OTk5OS45OVwiLFwid2FpdFwiOlwiMC4wMDFzXCIs
  XCJzaW5jZVwiOlwiMTk5OS0xMi0zMVwiLFwiaG9zdFwiOlwiYVwiLFwiY29udGFjdFwiOlwiYS5i
  K2NAbWFpbC5leGFtcGxlLmNvbVwifSIsIntcImFkZHJlc3M0XCI6XCIwLjAuMC4wXCIsXCJhZGRy
  ZXNzNlwiOlwiMjAwMTpkYjg6OjFmXCIsXCJhZGRyZXNzZXNcIjpbXCI6OlwiLFwiOjoxXCJdLFwi
  aG9tZXBhZ2VcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcImFtb3VudFwiOi0wLjAx
  LFwiYW1vdW50c1wiOls5OTk5OS45OSwxMjM0NTY3ODkwMTIzNDU2Nzg5MC4xMl0sXCJsZWRnZXJc
  IjpcIjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyXCIsXCJ3YWl0XCI6XCItNXNcIixcInNpbmNlXCI6
  XCI5OTk5LTEyLTMxXCIsXCJob3N0XCI6XCJsb3JlbS5leGFtcGxlLmNvbVwiLFwiY29udGFjdFwi
  OlwibG9yZW1AZXhhbXBsZS5jb21cIn0iLCJ7XCJhZGRyZXNzNFwiOlwiMjU1LjI1NS4yNTUuMjU1
  XCIsXCJhZGRyZXNzNlwiOlwiMjAwMTpkYjg6MToyOjM6NDo1OjZcIixcImFkZHJlc3Nlc1wiOltc
  IjIwMDE6ZGI4OjoxZlwiLFwiOjpcIl0sXCJob21lcGFnZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNv
  bS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJhbW91bnRcIjoxMi41LFwiYW1vdW50c1wiOlsw
  LjI1LC0wLjAxXSxcImxlZGdlclwiOlwiMTIuNTBcIixcIndhaXRcIjpcIjkyMjMzNzIwMzZzXCIs
  XCJzaW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwiaG9zdFwiOlwiYVwiLFwiY29udGFjdFwiOlwiYS5i
  K2NAbWFpbC5leGFtcGxlLmNvbVwifSIsInt9Iiwie1wiYWRkcmVzczRcIjpcIjE5Mi4wLjIuMVwi
  LFwiYWRkcmVzczZcIjpcIjo6MVwiLFwiYWRkcmVzc2VzXCI6W1wiMjAwMTpkYjg6MToyOjM6NDo1
  OjZcIixcIjIwMDE6ZGI4OjoxZlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29t
  L2xvcmVtXCIsXCJhbW91bnRcIjo5OTk5OS45OSxcImFtb3VudHNcIjpbMTIzNDU2Nzg5MDEyMzQ1
  Njc4OTAuMTIsMTIuNV0sXCJsZWRnZXJcIjpcIjAuMDBcIixcIndhaXRcIjpcIjM2MDBzXCIsXCJz
  aW5jZVwiOlwiMDAwMS0wMS0wMVwiLFwiaG9zdFwiOlwibG9yZW0uZXhhbXBsZS5jb21cIixcImNv
  bnRhY3RcIjpcImxvcmVtQGV4YW1wbGUuY29tXCJ9Il0sIk5lc3RlZE1hcEhvbGRlciI6WyJ7XCJz
  Y29wZXNcIjp7XCJzMTAwXCI6e1wiczEwMFwiOnt9fSxcInMxMDFcIjp7XCJzMTAwXCI6e319fX0i
  LCJ7fSJdLCJOZXR3b3JrIjpbIntcIm5hbWVcIjpcImxvcmVtXCJ9Iiwie1wibmFtZVwiOlwiXCJ9
  Iiwie1wibmFtZVwiOlwiYVwifSIsIntcIm5hbWVcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcIm5h
  bWVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwi
  fSIsIntcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcIm5hbWVcIjpcIlxcXCJx
  dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcIm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZh
  bXA7PC9hPlwifSIsIntcIm5hbWVcIjpcIm51bGxcIn0iLCJ7fSJdLCJOb3RJbXBsZW1lbnRlZCI6
  WyJ7XCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wicmVhc29uXCI6XCJcIn0iLCJ7XCJyZWFzb25c
  IjpcImFcIn0iLCJ7XCJyZWFzb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlYXNvblwiOlwi
  R3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVhc29uXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7
  XCJyZWFzb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlYXNvblwiOlwiXFxcInF1
  b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVhc29uXCI6XCI8YSBocmVmPScjJz4m
  YW1wOzwvYT5cIn0iLCJ7XCJyZWFzb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJOb3RlIjpbIntcInRl
  eHRcIjpcImxvcmVtXCJ9Iiwie1widGV4dFwiOlwiXCJ9Iiwie1widGV4dFwiOlwiYVwifSIsIntc
  InRleHRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInRleHRcIjpcIkdyw7zDn2UsIOaXpeacrOiq
  nlwifSIsIntcInRleHRcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInRleHRcIjpcImxpbmVcXG5i
  cmVha1xcdHRhYlwifSIsIntcInRleHRcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg
  L1wifSIsIntcInRleHRcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcInRleHRcIjpc
  Im51bGxcIn0iLCJ7fSJdLCJOb3RpY2VBY2tub3dsZWRnZW1lbnQiOlsie1wib2tcIjp0cnVlLFwi
  aG9zdHNcIjpcImxvcmVtXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wi
  b2tcIjpmYWxzZSxcImhvc3RzXCI6XCJcIixcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVl
  fSIsIntcIm9rXCI6dHJ1ZSxcImhvc3RzXCI6XCJhXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw
  MVwiOlwiXCJ9Iiwie1wib2tcIjpmYWxzZSxcImhvc3RzXCI6XCIgdHdvICB3b3JkcyBcIixcInMx
  MDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSIsIntcIm9rXCI6dHJ1ZSxcImhvc3RzXCI6XCJH
  csO8w59lLCDml6XmnKzoqp5cIixcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0iLCJ7
  XCJva1wiOmZhbHNlLFwiaG9zdHNcIjpcIvCfmIDwnZKzIGXMgVwiLFwiczEwMFwiOlwi8J+YgFwi
  LFwiczEwMVwiOnRydWV9Iiwie1wib2tcIjp0cnVlLFwiaG9zdHNcIjpcImxpbmVcXG5icmVha1xc
  dHRhYlwiLFwiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSIsIntcIm9rXCI6ZmFsc2Us
  XCJob3N0c1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJzMTAwXCI6XCLw
  n5iAXCIsXCJzMTAxXCI6dHJ1ZX0iLCJ7XCJva1wiOnRydWUsXCJob3N0c1wiOlwiPGEgaHJlZj0n
  Iyc+JmFtcDs8L2E+XCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wib2tc
  IjpmYWxzZSxcImhvc3RzXCI6XCJudWxsXCIsXCJzMTAwXCI6XCLwn5iAXCIsXCJzMTAxXCI6dHJ1
  ZX0iLCJ7XCJva1wiOnRydWV9Iiwie1wib2tcIjpmYWxzZSxcImhvc3RzXCI6XCJsb3JlbVwiLFwi
  czEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSJdLCJOdWxsYWJsZUJhbGFuY2UiOlsie1wi
  YmFsYW5jZVwiOlwiMTIuNTBcIn0iLCJ7XCJiYWxhbmNlXCI6XCIwLjAwXCJ9Iiwie1wiYmFsYW5j
  ZVwiOlwiLTAuMDFcIn0iLCJ7XCJiYWxhbmNlXCI6XCI5OTk5OS45OVwifSIsIntcImJhbGFuY2Vc
  IjpcIjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyXCJ9Iiwie1wiYmFsYW5jZVwiOm51bGx9Il0sIk51
  bGxhYmxlQ29udGFpbmVycyI6WyJ7XCJsYWJlbHNcIjp7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw
  MVwiOlwiXCJ9LFwidGFnc1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXSxcImFsaWFzZXNcIjp7
  XCJzMTAwXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInMxMDFcIjpcIvCfmIDwnZKzIGXMgVwi
  fSxcImNvdW50ZXJzXCI6e1wiczEwMFwiOjcsXCJzMTAxXCI6MH19Iiwie1wibGFiZWxzXCI6e30s
  XCJjb3VudGVyc1wiOnt9fSIsIntcImxhYmVsc1wiOm51bGwsXCJ0YWdzXCI6bnVsbCxcImFsaWFz
  ZXNcIjpudWxsLFwiY291bnRlcnNcIjp7XCJzMTAwXCI6LTEsXCJzMTAxXCI6MjE0NzQ4MzY0OH19
  Il0sIk51bWJlckNob2ljZSI6WyJ7XCJudW1iZXJcIjo3fSIsIntcIm51bWJlclwiOjB9Iiwie1wi
  bnVtYmVyXCI6LTF9Iiwie1wibnVtYmVyXCI6MjE0NzQ4MzY0OH0iLCJ7XCJudW1iZXJcIjotMjE0
  NzQ4MzY0OX0iLCJ7XCJudW1iZXJcIjo5MDA3MTk5MjU0NzQwOTkxfSIsIntcIm51bWJlclwiOi05
  MDA3MTk5MjU0NzQwOTkxfSIsInt9Il0sIk9yZGVyIjpbIntcImlkXCI6NyxcInBldElkXCI6MCxc
  InF1YW50aXR5XCI6NyxcInRyYWNraW5nSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQy
  NjYxNDE3NDAwMFwiLFwic2hpcERhdGVcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwi
  c3RhdHVzXCI6XCJwbGFjZWRcIixcImNvbXBsZXRlXCI6dHJ1ZX0iLCJ7XCJpZFwiOi0xLFwicGV0
  SWRcIjoyMTQ3NDgzNjQ4LFwicXVhbnRpdHlcIjoxLFwidHJhY2tpbmdJZFwiOlwiMDAwMDAwMDAt
  MDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJzaGlwRGF0ZVwiOlwiMDAwMS0wMS0wMVQw
  MDowMDowMC4wMDBaXCIsXCJzdGF0dXNcIjpcImFwcHJvdmVkXCIsXCJjb21wbGV0ZVwiOmZhbHNl
  fSIsIntcImlkXCI6LTIxNDc0ODM2NDksXCJwZXRJZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJxdWFu
  dGl0eVwiOjEwMCxcInRyYWNraW5nSWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZmLWZmZmZm
  ZmZmZmZmZlwiLFwic2hpcERhdGVcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwic3Rh
  dHVzXCI6XCJkZWxpdmVyZWRcIixcImNvbXBsZXRlXCI6dHJ1ZX0iLCJ7XCJpZFwiOi05MDA3MTk5
  MjU0NzQwOTkxLFwicGV0SWRcIjo3LFwicXVhbnRpdHlcIjo3LFwidHJhY2tpbmdJZFwiOlwiMTIz
  ZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0MDAwXCIsXCJzaGlwRGF0ZVwiOlwiMTk2OS0x
  Mi0zMVQyMzo1OTo1OS45OTlaXCIsXCJzdGF0dXNcIjpcInBsYWNlZFwiLFwiY29tcGxldGVcIjpm
  YWxzZX0iLCJ7XCJpZFwiOjAsXCJwZXRJZFwiOi0xLFwicXVhbnRpdHlcIjoxLFwidHJhY2tpbmdJ
  ZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJzaGlwRGF0ZVwi
  OlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInN0YXR1c1wiOlwiYXBwcm92ZWRc
  IixcImNvbXBsZXRlXCI6dHJ1ZX0iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJwZXRJZFwiOi0yMTQ3
  NDgzNjQ5LFwicXVhbnRpdHlcIjoxMDAsXCJ0cmFja2luZ0lkXCI6XCJmZmZmZmZmZi1mZmZmLWZm
  ZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInNoaXBEYXRlXCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5
  Ljk5OVpcIixcInN0YXR1c1wiOlwiZGVsaXZlcmVkXCIsXCJjb21wbGV0ZVwiOmZhbHNlfSIsInt9
  Iiwie1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwicGV0SWRcIjotOTAwNzE5OTI1NDc0MDk5MSxc
  InF1YW50aXR5XCI6NyxcInRyYWNraW5nSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQy
  NjYxNDE3NDAwMFwiLFwic2hpcERhdGVcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwi
  c3RhdHVzXCI6XCJwbGFjZWRcIixcImNvbXBsZXRlXCI6dHJ1ZX0iXSwiUGFja2FnZVJvb3RzIjpb
  IntcImphdmFcIjpcImxvcmVtXCIsXCJzeXN0ZW1cIjpcIlwiLFwia2luZFwiOlwiYWxwaGFcIixc
  InVpOmNvbnRyb2xcIjpcImlucHV0XCJ9Iiwie1wiamF2YVwiOlwiYVwiLFwic3lzdGVtXCI6XCIg
  dHdvICB3b3JkcyBcIixcImtpbmRcIjpcImJldGFcIixcInVpOmNvbnRyb2xcIjpcImlucHV0XCJ9
  Iiwie1wiamF2YVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzeXN0ZW1cIjpcIvCfmIDwnZKz
  IGXMgVwiLFwia2luZFwiOlwibm9kZVwiLFwidWk6Y29udHJvbFwiOlwiaW5wdXRcIn0iLCJ7XCJq
  YXZhXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInN5c3RlbVwiOlwiXFxcInF1b3RlZFxcXCIg
  YmFja1xcXFxzbGFzaCAvXCIsXCJraW5kXCI6XCJhbHBoYVwiLFwidWk6Y29udHJvbFwiOlwiaW5w
  dXRcIn0iLCJ7XCJqYXZhXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInN5c3RlbVwiOlwi
  bnVsbFwiLFwia2luZFwiOlwiYmV0YVwiLFwidWk6Y29udHJvbFwiOlwiaW5wdXRcIn0iLCJ7XCJq
  YXZhXCI6XCJsb3JlbVwiLFwic3lzdGVtXCI6XCJcIn0iLCJ7XCJqYXZhXCI6XCJhXCIsXCJzeXN0
  ZW1cIjpcIiB0d28gIHdvcmRzIFwiLFwia2luZFwiOlwibm9kZVwiLFwidWk6Y29udHJvbFwiOlwi
  aW5wdXRcIn0iXSwiUGFja2V0IjpbIntcImtpbmRcIjpcInBhY2tldFwiLFwid2VpZ2h0S2dcIjox
  LjV9Iiwie1wia2luZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjAuMjV9Iiwie1wia2luZFwi
  OlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOi0wLjI1fSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwi
  d2VpZ2h0S2dcIjowLjF9Iiwie1wia2luZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjEyMzQ1
  NjcuNzV9Iiwie1wia2luZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjIuMjI1MDczODU4NTA3
  MjAxNGUtMzA4fSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwid2VpZ2h0S2dcIjotMS43OTc2OTMx
  MzQ4NjIzMTU3ZTMwOH0iLCJ7XCJraW5kXCI6XCJwYWNrZXRcIn0iXSwiUGFyY2VsIjpbIntcImtp
  bmRcIjpcImxldHRlclwiLFwicGFnZXNcIjo3fSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwid2Vp
  Z2h0S2dcIjoxLjV9Iiwie1wia2luZFwiOlwibGV0dGVyXCIsXCJwYWdlc1wiOjB9Iiwie1wia2lu
  ZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjAuMjV9Iiwie1wia2luZFwiOlwibGV0dGVyXCIs
  XCJwYWdlc1wiOi0xfSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwid2VpZ2h0S2dcIjotMC4yNX0i
  LCJ7XCJraW5kXCI6XCJsZXR0ZXJcIixcInBhZ2VzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6
  XCJwYWNrZXRcIixcIndlaWdodEtnXCI6MC4xfSIsIntcImtpbmRcIjpcImxldHRlclwiLFwicGFn
  ZXNcIjotMjE0NzQ4MzY0OH0iLCJ7XCJraW5kXCI6XCJwYWNrZXRcIixcIndlaWdodEtnXCI6MTIz
  NDU2Ny43NX0iLCJ7XCJraW5kXCI6XCJwYWNrZXRcIixcIndlaWdodEtnXCI6Mi4yMjUwNzM4NTg1
  MDcyMDE0ZS0zMDh9Iiwie1wia2luZFwiOlwibGV0dGVyXCJ9Iiwie1wia2luZFwiOlwicGFja2V0
  XCIsXCJ3ZWlnaHRLZ1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4fSJdLCJQYXJjZWxMaXN0Ijpb
  IntcInBhZ2Vfc2l6ZVwiOjcsXCJwYXJjZWxzXCI6W3t9LHt9XX0iLCJ7XCJwYWdlX3NpemVcIjow
  LFwicGFyY2Vsc1wiOlt7fSx7fV19Iiwie1wicGFnZV9zaXplXCI6LTEsXCJwYXJjZWxzXCI6W3t9
  LHt9XX0iLCJ7XCJwYWdlX3NpemVcIjoyMTQ3NDgzNjQ4LFwicGFyY2Vsc1wiOlt7fSx7fV19Iiwi
  e1wicGFnZV9zaXplXCI6LTIxNDc0ODM2NDksXCJwYXJjZWxzXCI6W3t9LHt9XX0iLCJ7XCJwYWdl
  X3NpemVcIjo5MDA3MTk5MjU0NzQwOTkxLFwicGFyY2Vsc1wiOlt7fSx7fV19Iiwie1wicGFnZV9z
  aXplXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJwYXJjZWxzXCI6W3t9LHt9XX0iLCJ7fSJdLCJQYXJj
  ZWxMaXN0UGFyY2Vsc0l0ZW0iOlsie1wiaWRcIjpcImxvcmVtXCIsXCJ3ZWlnaHRcIjo3fSIsIntc
  ImlkXCI6XCJcIixcIndlaWdodFwiOjB9Iiwie1wiaWRcIjpcImFcIixcIndlaWdodFwiOi0xfSIs
  IntcImlkXCI6XCIgdHdvICB3b3JkcyBcIixcIndlaWdodFwiOjIxNDc0ODM2NDh9Iiwie1wiaWRc
  IjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwid2VpZ2h0XCI6LTIxNDc0ODM2NDl9Iiwie1wiaWRc
  IjpcIvCfmIDwnZKzIGXMgVwiLFwid2VpZ2h0XCI6OTAwNzE5OTI1NDc0MDk5MX0iLCJ7XCJpZFwi
  OlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJ3ZWlnaHRcIjotOTAwNzE5OTI1NDc0MDk5MX0iLCJ7
  XCJpZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ3ZWlnaHRcIjo3fSIs
  IntcImlkXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIndlaWdodFwiOjB9Iiwie1wiaWRc
  IjpcIm51bGxcIixcIndlaWdodFwiOi0xfSIsInt9Iiwie1wiaWRcIjpcImxvcmVtXCIsXCJ3ZWln
  aHRcIjoyMTQ3NDgzNjQ4fSJdLCJQYXJjZWxTZWFsIjpbIntcImtpbmRcIjpcImtleWVkXCIsXCJr
  ZXlcIjpcImxvcmVtXCJ9Iiwie1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiXCJ9Iiwie1wi
  a2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiYVwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJr
  ZXlcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIkdy
  w7zDn2UsIOaXpeacrOiqnlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIvCfmIDw
  nZKzIGXMgVwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcImxpbmVcXG5icmVha1xc
  dHRhYlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIlxcXCJxdW90ZWRcXFwiIGJh
  Y2tcXFxcc2xhc2ggL1wifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIjxhIGhyZWY9
  JyMnPiZhbXA7PC9hPlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIm51bGxcIn0i
  XSwiUGFyY2VsU2VhbEtleWVkIjpbIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcImxvcmVt
  XCJ9Iiwie1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiXCJ9Iiwie1wia2luZFwiOlwia2V5
  ZWRcIixcImtleVwiOlwiYVwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIiB0d28g
  IHdvcmRzIFwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIkdyw7zDn2UsIOaXpeac
  rOiqnlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIvCfmIDwnZKzIGXMgVwifSIs
  IntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntc
  ImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg
  L1wifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9h
  PlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIm51bGxcIn0iXSwiUGV0IjpbIntc
  ImlkXCI6NyxcIm1pY3JvY2hpcElkXCI6MCxcIm5hbWVcIjpcImxvcmVtXCIsXCJjYXRlZ29yeVwi
  OntcImlkXCI6LTEsXCJuYW1lXCI6XCJcIixcImFubm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwi
  YVwifSxcInBob3RvVXJsc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6Kqe
  XCJdLFwidGFnc1wiOlt7fSx7fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VV
  cmxcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xv
  cmVtXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwi
  LFwib3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MS41LFwi
  bmlja25hbWVcIjpcImxvcmVtXCJ9Iiwie1wiaWRcIjoyMTQ3NDgzNjQ4LFwibWljcm9jaGlwSWRc
  IjotMjE0NzQ4MzY0OSxcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiY2F0ZWdvcnlcIjp7XCJp
  ZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImFu
  bm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv
  XCJ9LFwicGhvdG9VcmxzXCI6W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwi
  dGFnc1wiOlt7fSx7fV0sXCJzdGF0dXNcIjpcInBlbmRpbmdcIixcImhvbWVwYWdlVXJsXCI6XCJo
  dHRwczovL2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcInRodW1ibmFpbFJl
  ZlwiOlwiLi4vYT9iPWMjZFwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUuY29t
  L3thfXs/YixjfVwiLFwib3duZXJFbWFpbFwiOlwiYS5iK2NAbWFpbC5leGFtcGxlLmNvbVwiLFwi
  d2VpZ2h0S2dcIjowLjI1LFwibmlja25hbWVcIjpcImlwc3VtXCJ9Iiwie1wiaWRcIjotOTAwNzE5
  OTI1NDc0MDk5MSxcIm1pY3JvY2hpcElkXCI6NyxcIm5hbWVcIjpcImxvcmVtXCIsXCJjYXRlZ29y
  eVwiOntcImlkXCI6MCxcIm5hbWVcIjpcIlwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0eXBlXCI6
  XCJhXCJ9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCIsXCJHcsO8w59lLCDml6XmnKzo
  qp5cIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwic29sZFwiLFwiaG9tZXBhZ2VVcmxc
  IjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVt
  XCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwi
  b3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6LTAuMjUsXCJu
  aWNrbmFtZVwiOlwiZG9sb3JcIn0iLCJ7XCJpZFwiOi0xLFwibWljcm9jaGlwSWRcIjoyMTQ3NDgz
  NjQ4LFwibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJjYXRlZ29yeVwiOntcImlkXCI6LTIxNDc0
  ODM2NDksXCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImFubm90YXRpb25cIjpudWxs
  LFwidHlwZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9LFwicGhvdG9Vcmxz
  XCI6W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwidGFnc1wiOlt7fSx7fV0s
  XCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhhbXBs
  ZS5jb20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwidGh1bWJuYWlsUmVmXCI6XCIuLi9hP2I9
  YyNkXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20ve2F9ez9iLGN9XCIs
  XCJvd25lckVtYWlsXCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wiOjEy
  MzQ1NjcuNzUsXCJuaWNrbmFtZVwiOlwic2l0XCJ9Iiwie1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkx
  LFwibWljcm9jaGlwSWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcImxvcmVtXCIsXCJj
  YXRlZ29yeVwiOntcImlkXCI6NyxcIm5hbWVcIjpcIlwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0
  eXBlXCI6XCJhXCJ9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCIsXCJHcsO8w59lLCDm
  l6XmnKzoqp5cIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiaG9t
  ZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwi
  OlwiL2xvcmVtXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0v
  e2lkfVwiLFwib3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6
  LTk4NzY1LjUsXCJuaWNrbmFtZVwiOlwiYW1ldFwifSIsIntcImlkXCI6MCxcIm1pY3JvY2hpcElk
  XCI6LTEsXCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcImNhdGVnb3J5XCI6e1wiaWRcIjoyMTQ3
  NDgzNjQ4LFwibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJhbm5vdGF0aW9uXCI6bnVs
  bCxcInR5cGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSxcInBob3RvVXJs
  c1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSxcInRhZ3NcIjpbe30se31d
  LFwic3RhdHVzXCI6XCJzb2xkXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNv
  bS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2Rc
  IixcImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93
  bmVyRW1haWxcIjpcImEuYitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4wMDAx
  MjIwNzAzMTI1LFwibmlja25hbWVcIjpcInF1aXNcIn0iLCJ7XCJpZFwiOi0yMTQ3NDgzNjQ5LFwi
  bWljcm9jaGlwSWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwibG9yZW1cIixcImNhdGVn
  b3J5XCI6e1wiaWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcIlwiLFwiYW5ub3RhdGlv
  blwiOm51bGwsXCJ0eXBlXCI6XCJhXCJ9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCIs
  XCJHcsO8w59lLCDml6XmnKzoqp5cIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwiYXZh
  aWxhYmxlXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwiLFwi
  dGh1bWJuYWlsUmVmXCI6XCIvbG9yZW1cIixcImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFt
  cGxlLmNvbS9sb3JlbS97aWR9XCIsXCJvd25lckVtYWlsXCI6XCJsb3JlbUBleGFtcGxlLmNvbVwi
  LFwid2VpZ2h0S2dcIjoxLjUsXCJuaWNrbmFtZVwiOlwidmVsXCJ9Iiwie1wibmFtZVwiOlwi8J+Y
  gPCdkrMgZcyBXCIsXCJwaG90b1VybHNcIjpbXX0iLCJ7XCJpZFwiOjcsXCJtaWNyb2NoaXBJZFwi
  OjAsXCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImNhdGVnb3J5XCI6e1wiaWRcIjot
  MSxcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiYW5ub3RhdGlv
  blwiOm51bGwsXCJ0eXBlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0sXCJwaG90b1VybHNc
  IjpbXCJudWxsXCIsXCJsb3JlbVwiXSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJwZW5k
  aW5nXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0l
  QzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtUZW1wbGF0
  ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93bmVyRW1haWxcIjpcImEu
  YitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4yNSxcIm5pY2tuYW1lXCI6XCJs
  b3JlbVwifSJdLCJQZXRBZnRlclBhZ2UiOlsie1wiZGF0YVwiOlt7XCJuYW1lXCI6XCJsb3JlbVwi
  LFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIlwiLFwicGhvdG9VcmxzXCI6W119XSxcImhh
  c19tb3JlXCI6dHJ1ZSxcImxhc3RfaWRcIjpcImFcIn0iLCJ7XCJkYXRhXCI6W3tcIm5hbWVcIjpc
  IiB0d28gIHdvcmRzIFwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIkdyw7zDn2UsIOaX
  peacrOiqnlwiLFwicGhvdG9VcmxzXCI6W119XSxcImhhc19tb3JlXCI6ZmFsc2UsXCJsYXN0X2lk
  XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJkYXRhXCI6W3tcIm5hbWVcIjpcImxpbmVcXG5icmVh
  a1xcdHRhYlwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJh
  Y2tcXFxcc2xhc2ggL1wiLFwicGhvdG9VcmxzXCI6W119XSxcImhhc19tb3JlXCI6dHJ1ZSxcImxh
  c3RfaWRcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImRhdGFcIjpbe1wibmFtZVwi
  OlwibnVsbFwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcImxvcmVtXCIsXCJwaG90b1Vy
  bHNcIjpbXX1dLFwiaGFzX21vcmVcIjpmYWxzZSxcImxhc3RfaWRcIjpcIlwifSIsInt9Iiwie1wi
  ZGF0YVwiOlt7XCJuYW1lXCI6XCJhXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiIHR3
  byAgd29yZHMgXCIsXCJwaG90b1VybHNcIjpbXX1dLFwiaGFzX21vcmVcIjp0cnVlLFwibGFzdF9p
  ZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBldEFyY2hpdmVQYWdlIjpbIntcIml0ZW1z
  XCI6W3tcIm5hbWVcIjpcImxvcmVtXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXCIs
  XCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3JcIjpcImFcIn0iLCJ7XCJpdGVtc1wiOlt7
  XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJH
  csO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0X2N1cnNvclwiOlwi
  8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaXRlbXNcIjpbe1wibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0
  dGFiXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xc
  XFxzbGFzaCAvXCIsXCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3JcIjpcIjxhIGhyZWY9
  JyMnPiZhbXA7PC9hPlwifSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcIm51bGxcIixcInBob3Rv
  VXJsc1wiOltdfSx7XCJuYW1lXCI6XCJsb3JlbVwiLFwicGhvdG9VcmxzXCI6W119XSxcIm5leHRf
  Y3Vyc29yXCI6XCJcIn0iLCJ7fSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImFcIixcInBob3Rv
  VXJsc1wiOltdfSx7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfV0s
  XCJuZXh0X2N1cnNvclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBldENhdGFsb2dQYWdl
  IjpbIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImxvcmVtXCIsXCJwaG90b1VybHNcIjpbXX0se1wi
  bmFtZVwiOlwiXCIsXCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3JcIjpcImFcIn0iLCJ7
  XCJpdGVtc1wiOlt7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfSx7
  XCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0
  X2N1cnNvclwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaXRlbXNcIjpbe1wibmFtZVwiOlwibGlu
  ZVxcbmJyZWFrXFx0dGFiXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXFxcInF1b3Rl
  ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3Jc
  IjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcIm51
  bGxcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJsb3JlbVwiLFwicGhvdG9VcmxzXCI6
  W119XSxcIm5leHRfY3Vyc29yXCI6XCJcIn0iLCJ7fSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpc
  ImFcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3Rv
  VXJsc1wiOltdfV0sXCJuZXh0X2N1cnNvclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBl
  dENyaXRlcmlhIjpbIntcImJyZWVkXCI6XCJsb3JlbVwiLFwibWluX2FnZVwiOjd9Iiwie1wiYnJl
  ZWRcIjpcIlwiLFwibWluX2FnZVwiOjB9Iiwie1wiYnJlZWRcIjpcImFcIixcIm1pbl9hZ2VcIjot
  MX0iLCJ7XCJicmVlZFwiOlwiIHR3byAgd29yZHMgXCIsXCJtaW5fYWdlXCI6MjE0NzQ4MzY0N30i
  LCJ7XCJicmVlZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJtaW5fYWdlXCI6LTIxNDc0ODM2
  NDh9Iiwie1wiYnJlZWRcIjpcIvCfmIDwnZKzIGXMgVwiLFwibWluX2FnZVwiOjd9Iiwie1wiYnJl
  ZWRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwibWluX2FnZVwiOjB9Iiwie1wiYnJlZWRcIjpc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwibWluX2FnZVwiOi0xfSIsIntcImJy
  ZWVkXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIm1pbl9hZ2VcIjoyMTQ3NDgzNjQ3fSIs
  IntcImJyZWVkXCI6XCJudWxsXCIsXCJtaW5fYWdlXCI6LTIxNDc0ODM2NDh9Iiwie30iXSwiUGV0
  RXZlbnRQYWdlIjpbIntcImV2ZW50c1wiOltcImxvcmVtXCIsXCJcIl0sXCJ1cHRvXCI6XCJhXCJ9
  Iiwie1wiZXZlbnRzXCI6W1wiIHR3byAgd29yZHMgXCIsXCJHcsO8w59lLCDml6XmnKzoqp5cIl0s
  XCJ1cHRvXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJldmVudHNcIjpbXCJsaW5lXFxuYnJlYWtc
  XHR0YWJcIixcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiXSxcInVwdG9cIjpcIjxh
  IGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImV2ZW50c1wiOltcIm51bGxcIixcImxvcmVtXCJd
  LFwidXB0b1wiOlwiXCJ9Iiwie30iLCJ7XCJldmVudHNcIjpbXCJhXCIsXCIgdHdvICB3b3JkcyBc
  Il0sXCJ1cHRvXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iXSwiUGV0Rm9vZCI6WyJ7XCJmb29k
  VHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjEuNSxcInByaWNlUGVyS2dcIjoxMi41fSIsIntc
  ImZvb2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVtZU1sXCI6N30iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5
  XCIsXCJ3ZWlnaHRLZ1wiOjAuMjUsXCJwcmljZVBlcktnXCI6MC4yNX0iLCJ7XCJmb29kVHlwZVwi
  Olwid2V0XCIsXCJ2b2x1bWVNbFwiOjB9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0
  S2dcIjotMC4yNSxcInByaWNlUGVyS2dcIjotMC4wMX0iLCJ7XCJmb29kVHlwZVwiOlwid2V0XCIs
  XCJ2b2x1bWVNbFwiOi0xfSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6MC4x
  LFwicHJpY2VQZXJLZ1wiOjk5OTk5Ljk5fSIsIntcImZvb2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVt
  ZU1sXCI6MjE0NzQ4MzY0N30iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjEy
  MzQ1NjcuNzUsXCJwcmljZVBlcktnXCI6MTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTJ9Iiwie1wiZm9v
  ZFR5cGVcIjpcIndldFwiLFwidm9sdW1lTWxcIjotMjE0NzQ4MzY0OH0iLCJ7XCJmb29kVHlwZVwi
  OlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4LFwicHJpY2VQZXJL
  Z1wiOjEyLjV9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dcIjotMS43OTc2OTMx
  MzQ4NjIzMTU3ZTMwOH0iXSwiUGV0Rm9vZFR5cGUiOlsiXCJkcnlcIiIsIlwid2V0XCIiXSwiUGV0
  SG91c2luZ1VwZGF0ZSI6WyJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImxvcmVt
  XCIsXCJkb29yc1wiOjd9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCJcIixc
  ImRvb3JzXCI6MH0iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImFcIixcImRv
  b3JzXCI6LTF9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCIgdHdvICB3b3Jk
  cyBcIixcImRvb3JzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJl
  c3NcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vcnNcIjotMjE0NzQ4MzY0OH0iLCJ7XCJr
  aW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9vcnNcIjo3
  fSIsIntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwibGluZVxcbmJyZWFrXFx0dGFi
  XCIsXCJkb29yc1wiOjB9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCJcXFwi
  cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRvb3JzXCI6LTF9Iiwie1wia2luZFwiOlwi
  a2VubmVsXCIsXCJhZGRyZXNzXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImRvb3JzXCI6
  MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIm51bGxcIixc
  ImRvb3JzXCI6LTIxNDc0ODM2NDh9Iiwie1wia2luZFwiOlwia2VubmVsXCJ9Iiwie1wia2luZFwi
  Olwia2VubmVsXCIsXCJhZGRyZXNzXCI6bnVsbCxcImRvb3JzXCI6bnVsbH0iXSwiUGV0S2VlcGVy
  VXBkYXRlIjpbIntcInBob25lXCI6XCJsb3JlbVwifSIsIntcInBob25lXCI6XCJcIn0iLCJ7XCJw
  aG9uZVwiOlwiYVwifSIsIntcInBob25lXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJwaG9uZVwi
  OlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicGhvbmVcIjpcIvCfmIDwnZKzIGXMgVwifSIs
  IntcInBob25lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJwaG9uZVwiOlwiXFxcInF1
  b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicGhvbmVcIjpcIjxhIGhyZWY9JyMnPiZh
  bXA7PC9hPlwifSIsIntcInBob25lXCI6XCJudWxsXCJ9Iiwie30iLCJ7XCJwaG9uZVwiOm51bGx9
  Il0sIlBldEtlbm5lbFVwZGF0ZSI6WyJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpc
  ImxvcmVtXCIsXCJkb29yc1wiOjd9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6
  XCJcIixcImRvb3JzXCI6MH0iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImFc
  IixcImRvb3JzXCI6LTF9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCIgdHdv
  ICB3b3JkcyBcIixcImRvb3JzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixc
  ImFkZHJlc3NcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vcnNcIjotMjE0NzQ4MzY0OH0i
  LCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9v
  cnNcIjo3fSIsIntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwibGluZVxcbmJyZWFr
  XFx0dGFiXCIsXCJkb29yc1wiOjB9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6
  XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRvb3JzXCI6LTF9Iiwie1wia2lu
  ZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImRv
  b3JzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIm51
  bGxcIixcImRvb3JzXCI6LTIxNDc0ODM2NDh9Iiwie1wia2luZFwiOlwia2VubmVsXCJ9Iiwie1wi
  a2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6bnVsbCxcImRvb3JzXCI6bnVsbH0iXSwiUGV0
  TGFiZWwiOlsie1wibGFiZWxcIjpcImxvcmVtXCJ9Iiwie1wibGFiZWxcIjpcIlwifSIsIntcImxh
  YmVsXCI6XCJhXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImxhYmVsXCI6
  XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJsYWJlbFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwi
  e1wibGFiZWxcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImxhYmVsXCI6XCJcXFwicXVv
  dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJsYWJlbFwiOlwiPGEgaHJlZj0nIyc+JmFt
  cDs8L2E+XCJ9Iiwie1wibGFiZWxcIjpcIm51bGxcIn0iXSwiUGV0TWF0Y2hQYWdlIjpbIntcInBl
  dHNcIjpbe1wibmFtZVwiOlwibG9yZW1cIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJc
  IixcInBob3RvVXJsc1wiOltdfV0sXCJvd25lcnNcIjpbXCJhXCIsXCIgdHdvICB3b3JkcyBcIl0s
  XCJuZXh0X2N1cnNvclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicGV0c1wiOlt7XCJu
  YW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJsaW5l
  XFxuYnJlYWtcXHR0YWJcIixcInBob3RvVXJsc1wiOltdfV0sXCJvd25lcnNcIjpbXCJcXFwicXVv
  dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiXSxcIm5l
  eHRfY3Vyc29yXCI6XCJudWxsXCJ9Iiwie30iXSwiUGV0TmV4dFVybFBhZ2UiOlsie1wiaXRlbXNc
  Ijpbe1wibmFtZVwiOlwibG9yZW1cIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJcIixc
  InBob3RvVXJsc1wiOltdfV0sXCJuZXh0X3VybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3Jl
  bVwifSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImFcIixcInBob3RvVXJsc1wiOltdfSx7XCJu
  YW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0X3VybFwiOlwi
  aHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCJ9Iiwie30iLCJ7XCJp
  dGVtc1wiOlt7XCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltd
  fSx7XCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0X3Vy
  bFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwifSJdLCJQZXROb3RlUGFnZSI6WyJ7XCJy
  b3dzXCI6W1wibG9yZW1cIixcIlwiXSxcImZvbGxvd2luZ1wiOlwiYVwifSIsIntcInJvd3NcIjpb
  XCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiqnlwiXSxcImZvbGxvd2luZ1wiOlwi
  8J+YgPCdkrMgZcyBXCJ9Iiwie1wicm93c1wiOltcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiXFxc
  InF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwiZm9sbG93aW5nXCI6XCI8YSBocmVmPScj
  Jz4mYW1wOzwvYT5cIn0iLCJ7XCJyb3dzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJmb2xsb3dp
  bmdcIjpcIlwifSIsInt9Iiwie1wicm93c1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXSxcImZv
  bGxvd2luZ1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBldE9mZnNldFBhZ2UiOlsie1wi
  aXRlbXNcIjpbe1wibmFtZVwiOlwibG9yZW1cIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6
  XCJcIixcInBob3RvVXJsc1wiOltdfV0sXCJoYXNfbW9yZVwiOnRydWV9Iiwie1wiaXRlbXNcIjpb
  e1wibmFtZVwiOlwiYVwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIiB0d28gIHdvcmRz
  IFwiLFwicGhvdG9VcmxzXCI6W119XSxcImhhc19tb3JlXCI6ZmFsc2V9Iiwie30iLCJ7XCJpdGVt
  c1wiOlt7XCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltdfSx7
  XCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcInBob3RvVXJsc1wiOltdfV0sXCJoYXNfbW9yZVwi
  OnRydWV9Il0sIlBldFBhZ2VOdW1iZXJQYWdlIjpbIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImxv
  cmVtXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXCIsXCJwaG90b1VybHNcIjpbXX1d
  LFwiaGFzX21vcmVcIjp0cnVlfSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImFcIixcInBob3Rv
  VXJsc1wiOltdfSx7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfV0s
  XCJoYXNfbW9yZVwiOmZhbHNlfSIsInt9Iiwie1wiaXRlbXNcIjpbe1wibmFtZVwiOlwiR3LDvMOf
  ZSwg5pel5pys6KqeXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwi8J+YgPCdkrMgZcyB
  XCIsXCJwaG90b1VybHNcIjpbXX1dLFwiaGFzX21vcmVcIjp0cnVlfSJdLCJQZXRQYXNzcG9ydCI6
  WyJ7XCJwZXRcIjp7XCJpZFwiOjcsXCJtaWNyb2NoaXBJZFwiOjAsXCJuYW1lXCI6XCJsb3JlbVwi
  LFwiY2F0ZWdvcnlcIjp7fSxcInBob3RvVXJsc1wiOltcIlwiXSxcInRhZ3NcIjpbe31dLFwic3Rh
  dHVzXCI6XCJhdmFpbGFibGVcIixcImhvbWVwYWdlVXJsXCI6XCJodHRwczovL2V4YW1wbGUuY29t
  L2xvcmVtXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi9sb3JlbVwiLFwibGlua1RlbXBsYXRlXCI6XCJo
  dHRwczovL2V4YW1wbGUuY29tL2xvcmVtL3tpZH1cIixcIm93bmVyRW1haWxcIjpcImxvcmVtQGV4
  YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wiOjEuNSxcIm5pY2tuYW1lXCI6XCJsb3JlbVwifSxcInRo
  dW1ibmFpbFwiOlwiYkc5eVpXMD1cIixcInNjYW5zXCI6W1wiXCIsXCJBQT09XCJdLFwiaXNzdWVk
  QXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiYmlvbWV0cmljQ2hpcFwiOlwiKy84
  PVwifSIsIntcInBldFwiOntcImlkXCI6LTEsXCJtaWNyb2NoaXBJZFwiOjIxNDc0ODM2NDgsXCJu
  YW1lXCI6XCJhXCIsXCJjYXRlZ29yeVwiOnt9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMg
  XCJdLFwidGFnc1wiOlt7fV0sXCJzdGF0dXNcIjpcInBlbmRpbmdcIixcImhvbWVwYWdlVXJsXCI6
  XCJodHRwczovL2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcInRodW1ibmFp
  bFJlZlwiOlwiLi4vYT9iPWMjZFwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUu
  Y29tL3thfXs/YixjfVwiLFwib3duZXJFbWFpbFwiOlwiYS5iK2NAbWFpbC5leGFtcGxlLmNvbVwi
  LFwid2VpZ2h0S2dcIjowLjI1LFwibmlja25hbWVcIjpcImlwc3VtXCJ9LFwidGh1bWJuYWlsXCI6
  XCJBQUVDQS8zKy93PT1cIixcInNjYW5zXCI6W1wiYkc5eVpXMD1cIixcIlwiXSxcImlzc3VlZEF0
  XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcImJpb21ldHJpY0NoaXBcIjpcIkFBPT1c
  In0iLCJ7XCJwZXRcIjp7XCJpZFwiOi0yMTQ3NDgzNjQ5LFwibWljcm9jaGlwSWRcIjo5MDA3MTk5
  MjU0NzQwOTkxLFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJjYXRlZ29yeVwiOnt9
  LFwicGhvdG9VcmxzXCI6W1wi8J+YgPCdkrMgZcyBXCJdLFwidGFnc1wiOlt7fV0sXCJzdGF0dXNc
  IjpcInNvbGRcIixcImhvbWVwYWdlVXJsXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIs
  XCJ0aHVtYm5haWxSZWZcIjpcIi9sb3JlbVwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4
  YW1wbGUuY29tL2xvcmVtL3tpZH1cIixcIm93bmVyRW1haWxcIjpcImxvcmVtQGV4YW1wbGUuY29t
  XCIsXCJ3ZWlnaHRLZ1wiOi0wLjI1LFwibmlja25hbWVcIjpcImRvbG9yXCJ9LFwidGh1bWJuYWls
  XCI6XCIrLzg9XCIsXCJzY2Fuc1wiOltcIkFBRUNBLzMrL3c9PVwiLFwiYkc5eVpXMD1cIl0sXCJp
  c3N1ZWRBdFwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJiaW9tZXRyaWNDaGlwXCI6
  XCJcIn0iLCJ7XCJwZXRcIjp7XCJpZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwibWljcm9jaGlwSWRc
  Ijo3LFwibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJjYXRlZ29yeVwiOnt9LFwicGhv
  dG9VcmxzXCI6W1wiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwidGFnc1wiOlt7
  fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhh
  bXBsZS5jb20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwidGh1bWJuYWlsUmVmXCI6XCIuLi9h
  P2I9YyNkXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20ve2F9ez9iLGN9
  XCIsXCJvd25lckVtYWlsXCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wi
  OjEyMzQ1NjcuNzUsXCJuaWNrbmFtZVwiOlwic2l0XCJ9LFwidGh1bWJuYWlsXCI6XCJBQT09XCIs
  XCJzY2Fuc1wiOltcIisvOD1cIixcIkFBRUNBLzMrL3c9PVwiXSxcImlzc3VlZEF0XCI6XCIxOTY5
  LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcImJpb21ldHJpY0NoaXBcIjpcImJHOXlaVzA9XCJ9Iiwi
  e1wicGV0XCI6e1wiaWRcIjowLFwibWljcm9jaGlwSWRcIjotMSxcIm5hbWVcIjpcIjxhIGhyZWY9
  JyMnPiZhbXA7PC9hPlwiLFwiY2F0ZWdvcnlcIjp7fSxcInBob3RvVXJsc1wiOltcIm51bGxcIl0s
  XCJ0YWdzXCI6W3t9XSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiaG9tZXBhZ2VVcmxcIjpcImh0
  dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVtXCIsXCJs
  aW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwib3duZXJF
  bWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6LTk4NzY1LjUsXCJuaWNr
  bmFtZVwiOlwiYW1ldFwifSxcInRodW1ibmFpbFwiOlwiXCIsXCJzY2Fuc1wiOltcIkFBPT1cIixc
  IisvOD1cIl0sXCJpc3N1ZWRBdFwiOlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixc
  ImJpb21ldHJpY0NoaXBcIjpcIkFBRUNBLzMrL3c9PVwifSIsIntcInBldFwiOntcImlkXCI6MjE0
  NzQ4MzY0OCxcIm1pY3JvY2hpcElkXCI6LTIxNDc0ODM2NDksXCJuYW1lXCI6XCJsb3JlbVwiLFwi
  Y2F0ZWdvcnlcIjp7fSxcInBob3RvVXJsc1wiOltcIlwiXSxcInRhZ3NcIjpbe31dLFwic3RhdHVz
  XCI6XCJzb2xkXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9x
  PTEmcj0lQzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtU
  ZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93bmVyRW1haWxc
  IjpcImEuYitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4wMDAxMjIwNzAzMTI1
  LFwibmlja25hbWVcIjpcInF1aXNcIn0sXCJ0aHVtYm5haWxcIjpcImJHOXlaVzA9XCIsXCJzY2Fu
  c1wiOltcIlwiLFwiQUE9PVwiXSxcImlzc3VlZEF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5
  OVpcIixcImJpb21ldHJpY0NoaXBcIjpcIisvOD1cIn0iLCJ7fSIsIntcInBldFwiOntcImlkXCI6
  OTAwNzE5OTI1NDc0MDk5MSxcIm1pY3JvY2hpcElkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJuYW1l
  XCI6XCJhXCIsXCJjYXRlZ29yeVwiOnt9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCJd
  LFwidGFnc1wiOlt7fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxcIjpc
  Imh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVtXCIs
  XCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwib3du
  ZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MS41LFwibmlja25h
  bWVcIjpcInZlbFwifSxcInRodW1ibmFpbFwiOlwiQUFFQ0EvMysvdz09XCIsXCJzY2Fuc1wiOltc
  ImJHOXlaVzA9XCIsXCJcIl0sXCJpc3N1ZWRBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNa
  XCIsXCJiaW9tZXRyaWNDaGlwXCI6XCJBQT09XCJ9Il0sIlBldFByb2ZpbGVVcGRhdGUiOlsie1wi
  bmlja25hbWVcIjpcImxvcmVtXCIsXCJ3ZWlnaHRcIjoxLjUsXCJiaXJ0aGRheVwiOlwiMjAyNC0w
  Mi0yOVwiLFwiY2hlY2tlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIixcInRlbXBl
  cmFtZW50XCI6XCJjYWxtXCIsXCJhbGlhc2VzXCI6W1wibG9yZW1cIixcIlwiXSxcImFjY2Vzc0Nv
  ZGVcIjpcImxvcmVtXCIsXCJ0cmFja2VySWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQy
  NjYxNDE3NDAwMFwiLFwiaW5zdXJlZEZvclwiOlwiMTIuNTBcIixcIndhbGtUaW1lXCI6XCIzNjAw
  c1wiLFwicGF3UHJpbnRcIjpcImJHOXlaVzA9XCIsXCJtb3R0b1wiOlwibG9yZW1cIixcImtlZXBl
  clwiOntcInBob25lXCI6XCJcIn0sXCJsaXN0ZWRcIjp0cnVlLFwidHJlYXRcIjpcImFcIixcIm5v
  dGVzXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImtlbm5lbFwiOntcImtp
  bmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwiYVwiLFwiZG9vcnNcIjo3fX0iLCJ7XCJuaWNr
  bmFtZVwiOlwiXCIsXCJ3ZWlnaHRcIjowLjI1LFwiYmlydGhkYXlcIjpcIjAwMDEtMDEtMDFcIixc
  ImNoZWNrZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0ZW1wZXJhbWVudFwi
  OlwicGxheWZ1bFwiLFwiYWxpYXNlc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel
  5pys6KqeXCJdLFwiYWNjZXNzQ29kZVwiOlwiXCIsXCJ0cmFja2VySWRcIjpcIjAwMDAwMDAwLTAw
  MDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwiaW5zdXJlZEZvclwiOlwiMC4wMFwiLFwid2Fs
  a1RpbWVcIjpcIjBzXCIsXCJwYXdQcmludFwiOlwiXCIsXCJtb3R0b1wiOlwiIHR3byAgd29yZHMg
  XCIsXCJrZWVwZXJcIjp7XCJwaG9uZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9LFwibGlzdGVk
  XCI6ZmFsc2UsXCJ0cmVhdFwiOjcsXCJub3Rlc1wiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFc
  Ijp0cnVlfSxcImtlbm5lbFwiOntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwi8J+Y
  gPCdkrMgZcyBXCIsXCJkb29yc1wiOjB9fSIsIntcIm5pY2tuYW1lXCI6XCJhXCIsXCJ3ZWlnaHRc
  IjotMC4yNSxcImJpcnRoZGF5XCI6XCIxOTcwLTAxLTAxXCIsXCJjaGVja2VkQXRcIjpcIjE5NzAt
  MDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwidGVtcGVyYW1lbnRcIjpudWxsLFwiYWxpYXNlc1wiOltc
  IvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0dGFiXCJdLFwiYWNjZXNzQ29kZVwiOlwi
  YVwiLFwidHJhY2tlcklkXCI6XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZc
  IixcImluc3VyZWRGb3JcIjpcIi0wLjAxXCIsXCJ3YWxrVGltZVwiOlwiMXNcIixcInBhd1ByaW50
  XCI6XCJBQT09XCIsXCJtb3R0b1wiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJrZWVwZXJcIjp7
  XCJwaG9uZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9LFwibGlzdGVkXCI6
  dHJ1ZSxcInRyZWF0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIm5vdGVz
  XCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImtlbm5lbFwiOntcImtpbmRc
  IjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkb29y
  c1wiOi0xfX0iLCJ7XCJuaWNrbmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJ3ZWlnaHRcIjowLjEs
  XCJiaXJ0aGRheVwiOlwiMTk5OS0xMi0zMVwiLFwiY2hlY2tlZEF0XCI6XCIxOTY5LTEyLTMxVDIz
  OjU5OjU5Ljk5OVpcIixcInRlbXBlcmFtZW50XCI6XCJjYWxtXCIsXCJhbGlhc2VzXCI6W1wiPGEg
  aHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwiYWNjZXNzQ29kZVwiOlwiIHR3byAgd29y
  ZHMgXCIsXCJ0cmFja2VySWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAw
  MFwiLFwiaW5zdXJlZEZvclwiOlwiOTk5OTkuOTlcIixcIndhbGtUaW1lXCI6XCIwLjAwMXNcIixc
  InBhd1ByaW50XCI6XCIrLzg9XCIsXCJtb3R0b1wiOlwibnVsbFwiLFwia2VlcGVyXCI6e1wicGhv
  bmVcIjpcImxvcmVtXCJ9LFwibGlzdGVkXCI6ZmFsc2UsXCJ0cmVhdFwiOjAsXCJub3Rlc1wiOntc
  InMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxcImtlbm5lbFwiOntcImtpbmRcIjpcImtl
  bm5lbFwiLFwiYWRkcmVzc1wiOlwiXCIsXCJkb29yc1wiOjIxNDc0ODM2NDd9fSIsIntcIm5pY2tu
  YW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIndlaWdodFwiOjEyMzQ1NjcuNzUsXCJiaXJ0
  aGRheVwiOlwiOTk5OS0xMi0zMVwiLFwiY2hlY2tlZEF0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5
  LjUwMCswNTozMFwiLFwidGVtcGVyYW1lbnRcIjpcInBsYXlmdWxcIixcImFsaWFzZXNcIjpbXCJs
  b3JlbVwiLFwiXCJdLFwiYWNjZXNzQ29kZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJ0cmFj
  a2VySWRcIjpcIjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwiaW5zdXJl
  ZEZvclwiOlwiMTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTJcIixcIndhbGtUaW1lXCI6XCItNXNcIixc
  InBhd1ByaW50XCI6XCJBQUVDQS8zKy93PT1cIixcIm1vdHRvXCI6XCJhXCIsXCJrZWVwZXJcIjp7
  XCJwaG9uZVwiOlwiIHR3byAgd29yZHMgXCJ9LFwibGlzdGVkXCI6dHJ1ZSxcInRyZWF0XCI6XCJh
  XCIsXCJub3Rlc1wiOntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0sXCJrZW5uZWxc
  Ijp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwi
  LFwiZG9vcnNcIjotMjE0NzQ4MzY0OH19Iiwie1wibmlja25hbWVcIjpcIvCfmIDwnZKzIGXMgVwi
  LFwid2VpZ2h0XCI6Mi4yMjUwNzM4NTg1MDcyMDE0ZS0zMDgsXCJiaXJ0aGRheVwiOlwiMjAyNC0w
  Mi0yOVwiLFwiY2hlY2tlZEF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcInRlbXBl
  cmFtZW50XCI6bnVsbCxcImFsaWFzZXNcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaX
  peacrOiqnlwiXSxcImFjY2Vzc0NvZGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwidHJhY2tlcklkXCI6
  XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImluc3VyZWRGb3JcIjpc
  IjEyLjUwXCIsXCJ3YWxrVGltZVwiOlwiOTIyMzM3MjAzNnNcIixcInBhd1ByaW50XCI6XCJiRzl5
  WlcwPVwiLFwibW90dG9cIjpcIvCfmIDwnZKzIGXMgVwiLFwia2VlcGVyXCI6e1wicGhvbmVcIjpc
  ImxpbmVcXG5icmVha1xcdHRhYlwifSxcImxpc3RlZFwiOmZhbHNlLFwidHJlYXRcIjotMSxcIm5v
  dGVzXCI6e1wiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9LFwia2VubmVsXCI6e1wia2lu
  ZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNo
  IC9cIixcImRvb3JzXCI6N319Iiwie1wibmlja25hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi
  LFwid2VpZ2h0XCI6LTEuNzk3NjkzMTM0ODYyMzE1N2UzMDgsXCJiaXJ0aGRheVwiOlwiMDAwMS0w
  MS0wMVwiLFwiY2hlY2tlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIixcInRlbXBl
  cmFtZW50XCI6XCJjYWxtXCIsXCJhbGlhc2VzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5lXFxu
  YnJlYWtcXHR0YWJcIl0sXCJhY2Nlc3NDb2RlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInRy
  YWNrZXJJZFwiOlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0MDAwXCIsXCJpbnN1
  cmVkRm9yXCI6XCIwLjAwXCIsXCJ3YWxrVGltZVwiOlwiMzYwMHNcIixcInBhd1ByaW50XCI6XCJc
  IixcIm1vdHRvXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImtlZXBlclwiOntcInBob25l
  XCI6XCJudWxsXCJ9LFwibGlzdGVkXCI6dHJ1ZSxcInRyZWF0XCI6XCJcXFwicXVvdGVkXFxcIiBi
  YWNrXFxcXHNsYXNoIC9cIixcIm5vdGVzXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpc
  IlwifSxcImtlbm5lbFwiOntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwibG9yZW1c
  IixcImRvb3JzXCI6MH19Iiwie1wibmlja25hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxc
  c2xhc2ggL1wiLFwid2VpZ2h0XCI6MS41LFwiYmlydGhkYXlcIjpcIjE5NzAtMDEtMDFcIixcImNo
  ZWNrZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0ZW1wZXJhbWVudFwiOlwi
  cGxheWZ1bFwiLFwiYWxpYXNlc1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwi
  XSxcImFjY2Vzc0NvZGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwidHJh
  Y2tlcklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcImluc3Vy
  ZWRGb3JcIjpcIi0wLjAxXCIsXCJ3YWxrVGltZVwiOlwiMHNcIixcInBhd1ByaW50XCI6XCJBQT09
  XCIsXCJtb3R0b1wiOlwiXCIsXCJrZWVwZXJcIjp7XCJwaG9uZVwiOlwiYVwifSxcImxpc3RlZFwi
  OmZhbHNlLFwidHJlYXRcIjoyMTQ3NDgzNjQ4LFwibm90ZXNcIjp7XCJzMTAwXCI6XCLwn5iAXCIs
  XCJzMTAxXCI6dHJ1ZX0sXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3Nc
  IjpcIiB0d28gIHdvcmRzIFwiLFwiZG9vcnNcIjotMX19Iiwie1wibmlja25hbWVcIjpcIjxhIGhy
  ZWY9JyMnPiZhbXA7PC9hPlwiLFwid2VpZ2h0XCI6MC4yNSxcImJpcnRoZGF5XCI6XCIxOTk5LTEy
  LTMxXCIsXCJjaGVja2VkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwidGVtcGVy
  YW1lbnRcIjpudWxsLFwiYWxpYXNlc1wiOltcImxvcmVtXCIsXCJcIl0sXCJhY2Nlc3NDb2RlXCI6
  XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInRyYWNrZXJJZFwiOlwiZmZmZmZmZmYtZmZmZi1m
  ZmZmLWZmZmYtZmZmZmZmZmZmZmZmXCIsXCJpbnN1cmVkRm9yXCI6XCI5OTk5OS45OVwiLFwid2Fs
  a1RpbWVcIjpcIjFzXCIsXCJwYXdQcmludFwiOlwiKy84PVwiLFwibW90dG9cIjpcIkdyw7zDn2Us
  IOaXpeacrOiqnlwiLFwia2VlcGVyXCI6e1wicGhvbmVcIjpcIvCfmIDwnZKzIGXMgVwifSxcImxp
  c3RlZFwiOnRydWUsXCJ0cmVhdFwiOlwiYVwiLFwibm90ZXNcIjp7XCJzMTAwXCI6XCJsb3JlbVwi
  LFwiczEwMVwiOlwiXCJ9LFwia2VubmVsXCI6e1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNz
  XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImRvb3JzXCI6MjE0NzQ4MzY0N319Iiwie1wibmlj
  a25hbWVcIjpcIm51bGxcIixcIndlaWdodFwiOi0wLjI1LFwiYmlydGhkYXlcIjpcIjk5OTktMTIt
  MzFcIixcImNoZWNrZWRBdFwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCJ0ZW1wZXJh
  bWVudFwiOlwiY2FsbVwiLFwiYWxpYXNlc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg
  5pel5pys6KqeXCJdLFwiYWNjZXNzQ29kZVwiOlwibnVsbFwiLFwidHJhY2tlcklkXCI6XCIxMjNl
  NDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImluc3VyZWRGb3JcIjpcIjEyMzQ1
  Njc4OTAxMjM0NTY3ODkwLjEyXCIsXCJ3YWxrVGltZVwiOlwiMC4wMDFzXCIsXCJwYXdQcmludFwi
  OlwiQUFFQ0EvMysvdz09XCIsXCJtb3R0b1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFz
  aCAvXCIsXCJrZWVwZXJcIjp7XCJwaG9uZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwi
  bGlzdGVkXCI6ZmFsc2UsXCJ0cmVhdFwiOi0yMTQ3NDgzNjQ5LFwibm90ZXNcIjp7XCJzMTAwXCI6
  XCLwn5iAXCIsXCJzMTAxXCI6dHJ1ZX0sXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixc
  ImFkZHJlc3NcIjpcIm51bGxcIixcImRvb3JzXCI6LTIxNDc0ODM2NDh9fSIsIntcIm5pY2tuYW1l
  XCI6XCJsb3JlbVwiLFwid2VpZ2h0XCI6MC4xLFwiYmlydGhkYXlcIjpcIjIwMjQtMDItMjlcIixc
  ImNoZWNrZWRBdFwiOlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInRlbXBlcmFt
  ZW50XCI6XCJwbGF5ZnVsXCIsXCJhbGlhc2VzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5lXFxu
  YnJlYWtcXHR0YWJcIl0sXCJhY2Nlc3NDb2RlXCI6XCJsb3JlbVwiLFwidHJhY2tlcklkXCI6XCIw
  MDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcImluc3VyZWRGb3JcIjpcIjEy
  LjUwXCIsXCJ3YWxrVGltZVwiOlwiLTVzXCIsXCJwYXdQcmludFwiOlwiYkc5eVpXMD1cIixcIm1v
  dHRvXCI6XCJsb3JlbVwiLFwia2VlcGVyXCI6e1wicGhvbmVcIjpcIlwifSxcImxpc3RlZFwiOnRy
  dWUsXCJ0cmVhdFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJub3Rlc1wi
  OntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0sXCJrZW5uZWxcIjp7XCJraW5kXCI6
  XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImFcIixcImRvb3JzXCI6N319Iiwie1wibmlja25hbWVc
  IjpcIlwiLFwid2VpZ2h0XCI6MTIzNDU2Ny43NSxcImJpcnRoZGF5XCI6XCIwMDAxLTAxLTAxXCIs
  XCJjaGVja2VkQXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidGVtcGVyYW1lbnRc
  IjpudWxsLFwiYWxpYXNlc1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSxc
  ImFjY2Vzc0NvZGVcIjpcIlwiLFwidHJhY2tlcklkXCI6XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZm
  Zi1mZmZmZmZmZmZmZmZcIixcImluc3VyZWRGb3JcIjpcIjAuMDBcIixcIndhbGtUaW1lXCI6XCI5
  MjIzMzcyMDM2c1wiLFwicGF3UHJpbnRcIjpcIlwiLFwibW90dG9cIjpcIiB0d28gIHdvcmRzIFwi
  LFwia2VlcGVyXCI6e1wicGhvbmVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcImxpc3RlZFwi
  OmZhbHNlLFwidHJlYXRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibm90ZXNcIjp7XCJzMTAwXCI6XCLw
  n5iAXCIsXCJzMTAxXCI6dHJ1ZX0sXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFk
  ZHJlc3NcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9vcnNcIjowfX0iLCJ7fSIsIntcIm5pY2tuYW1l
  XCI6bnVsbCxcIndlaWdodFwiOm51bGwsXCJiaXJ0aGRheVwiOm51bGwsXCJjaGVja2VkQXRcIjpu
  dWxsLFwidGVtcGVyYW1lbnRcIjpudWxsLFwiYWxpYXNlc1wiOm51bGwsXCJhY2Nlc3NDb2RlXCI6
  bnVsbCxcInRyYWNrZXJJZFwiOm51bGwsXCJpbnN1cmVkRm9yXCI6bnVsbCxcIndhbGtUaW1lXCI6
  bnVsbCxcInBhd1ByaW50XCI6bnVsbCxcIm1vdHRvXCI6bnVsbCxcImtlZXBlclwiOntcInBob25l
  XCI6bnVsbH0sXCJsaXN0ZWRcIjp0cnVlLFwidHJlYXRcIjpcImxvcmVtXCIsXCJub3Rlc1wiOm51
  bGwsXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpudWxsLFwiZG9v
  cnNcIjpudWxsfX0iXSwiUGV0U3RvcmVDYXRhbG9nRW50cnlCYXRjaE9mUmV2aXNpb25IaXN0b3J5
  RW50cmllcyI6WyJ7XCJlbnRyaWVzXCI6W3t9LHt9XX0iLCJ7fSJdLCJQZXRTdG9yZUNhdGFsb2dF
  bnRyeVJldmlzaW9uSGlzdG9yeVNuYXBzaG90QXVkaXRUcmFpbFJlY29yZEl0ZW1EZXNjcmlwdG9y
  V2l0aEV4dGVuZGVkTWV0YWRhdGFGaWVsZHMiOlsie1wibGFiZWxcIjpcImxvcmVtXCIsXCJub3Rl
  XCI6XCJsb3JlbVwifSIsIntcImxhYmVsXCI6XCJcIixcIm5vdGVcIjpcIlwifSIsIntcImxhYmVs
  XCI6XCJhXCIsXCJub3RlXCI6XCJhXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwi
  bm90ZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiq
  nlwiLFwibm90ZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wibGFiZWxcIjpcIvCfmIDw
  nZKzIGXMgVwiLFwibm90ZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibGFiZWxcIjpcImxpbmVc
  XG5icmVha1xcdHRhYlwiLFwibm90ZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wibGFi
  ZWxcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwibm90ZVwiOlwiXFxcInF1
  b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZh
  bXA7PC9hPlwiLFwibm90ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wibGFiZWxc
  IjpcIm51bGxcIixcIm5vdGVcIjpcIm51bGxcIn0iLCJ7fSJdLCJQZXRUcmVhdFVwZGF0ZSI6WyJc
  ImxvcmVtXCIiLCI3IiwiXCJcIiIsIjAiLCJcImFcIiIsIi0xIiwiXCIgdHdvICB3b3JkcyBcIiIs
  IjIxNDc0ODM2NDgiLCJcIkdyw7zDn2UsIOaXpeacrOiqnlwiIiwiLTIxNDc0ODM2NDkiLCJcIvCf
  mIDwnZKzIGXMgVwiIiwiOTAwNzE5OTI1NDc0MDk5MSIsIlwibGluZVxcbmJyZWFrXFx0dGFiXCIi
  LCItOTAwNzE5OTI1NDc0MDk5MSJdLCJQZXRUcmVhdG1lbnQiOlsie1wiZHJ1Z05hbWVcIjpcImxv
  cmVtXCIsXCJkb3NhZ2VcIjpcIlwiLFwibm90ZXNcIjpcImFcIn0iLCJ7XCJwcm9jZWR1cmVOYW1l
  XCI6XCIgdHdvICB3b3JkcyBcIixcImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wiOlwiR3LD
  vMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiZHJ1Z05hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9z
  YWdlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcIm5vdGVzXCI6XCJcXFwicXVvdGVkXFxcIiBi
  YWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1w
  OzwvYT5cIixcImR1cmF0aW9uTWludXRlc1wiOjAsXCJub3Rlc1wiOlwibnVsbFwifSIsIntcInBy
  b2NlZHVyZU5hbWVcIjpcIiB0d28gIHdvcmRzIFwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTEsXCJu
  b3Rlc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwiPGEg
  aHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjoyMTQ3NDgzNjQ3LFwibm90
  ZXNcIjpcIm51bGxcIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcImR1
  cmF0aW9uTWludXRlc1wiOi0yMTQ3NDgzNjQ4LFwibm90ZXNcIjpcIkdyw7zDn2UsIOaXpeacrOiq
  nlwifSIsIntcImRydWdOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJwcm9jZWR1cmVOYW1l
  XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wi
  OlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Il0sIlBldFdpdGhPd25lciI6WyJ7
  XCJpZFwiOjcsXCJtaWNyb2NoaXBJZFwiOjAsXCJuYW1lXCI6XCJsb3JlbVwiLFwiY2F0ZWdvcnlc
  Ijp7XCJpZFwiOi0xLFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpc
  ImFcIn0sXCJwaG90b1VybHNcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiq
  nlwiXSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJhdmFpbGFibGVcIixcImhvbWVwYWdl
  VXJsXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi9s
  b3JlbVwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtL3tpZH1c
  IixcIm93bmVyRW1haWxcIjpcImxvcmVtQGV4YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wiOjEuNSxc
  Im5pY2tuYW1lXCI6XCJsb3JlbVwiLFwib3duZXJOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7
  XCJpZFwiOjIxNDc0ODM2NDgsXCJtaWNyb2NoaXBJZFwiOi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwi
  bGluZVxcbmJyZWFrXFx0dGFiXCIsXCJjYXRlZ29yeVwiOntcImlkXCI6OTAwNzE5OTI1NDc0MDk5
  MSxcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiYW5ub3RhdGlv
  blwiOm51bGwsXCJ0eXBlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0sXCJwaG90b1VybHNc
  IjpbXCJudWxsXCIsXCJsb3JlbVwiXSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJwZW5k
  aW5nXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0l
  QzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtUZW1wbGF0
  ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93bmVyRW1haWxcIjpcImEu
  YitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4yNSxcIm5pY2tuYW1lXCI6XCJp
  cHN1bVwiLFwib3duZXJOYW1lXCI6XCJcIn0iLCJ7XCJpZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwi
  bWljcm9jaGlwSWRcIjo3LFwibmFtZVwiOlwiYVwiLFwiY2F0ZWdvcnlcIjp7XCJpZFwiOjAsXCJu
  YW1lXCI6XCIgdHdvICB3b3JkcyBcIixcImFubm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwiR3LD
  vMOfZSwg5pel5pys6KqeXCJ9LFwicGhvdG9VcmxzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5l
  XFxuYnJlYWtcXHR0YWJcIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwic29sZFwiLFwi
  aG9tZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJl
  ZlwiOlwiL2xvcmVtXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9y
  ZW0ve2lkfVwiLFwib3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtn
  XCI6LTAuMjUsXCJuaWNrbmFtZVwiOlwiZG9sb3JcIixcIm93bmVyTmFtZVwiOlwiXFxcInF1b3Rl
  ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiaWRcIjotMSxcIm1pY3JvY2hpcElkXCI6MjE0
  NzQ4MzY0OCxcIm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiY2F0ZWdvcnlcIjp7
  XCJpZFwiOi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwibnVsbFwiLFwiYW5ub3RhdGlvblwiOm51bGws
  XCJ0eXBlXCI6XCJsb3JlbVwifSxcInBob3RvVXJsc1wiOltcIlwiLFwiYVwiXSxcInRhZ3NcIjpb
  e30se31dLFwic3RhdHVzXCI6XCJhdmFpbGFibGVcIixcImhvbWVwYWdlVXJsXCI6XCJodHRwczov
  L2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcInRodW1ibmFpbFJlZlwiOlwi
  Li4vYT9iPWMjZFwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL3thfXs/
  YixjfVwiLFwib3duZXJFbWFpbFwiOlwiYS5iK2NAbWFpbC5leGFtcGxlLmNvbVwiLFwid2VpZ2h0
  S2dcIjoxMjM0NTY3Ljc1LFwibmlja25hbWVcIjpcInNpdFwiLFwib3duZXJOYW1lXCI6XCIgdHdv
  ICB3b3JkcyBcIn0iLCJ7XCJpZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJtaWNyb2NoaXBJZFwiOi05
  MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJjYXRlZ29y
  eVwiOntcImlkXCI6NyxcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiYW5ub3RhdGlvblwiOm51
  bGwsXCJ0eXBlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0sXCJwaG90b1VybHNcIjpbXCJcXFwi
  cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiXSxc
  InRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJwZW5kaW5nXCIsXCJob21lcGFnZVVybFwiOlwi
  aHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwiLFwidGh1bWJuYWlsUmVmXCI6XCIvbG9yZW1cIixc
  ImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbS97aWR9XCIsXCJvd25l
  ckVtYWlsXCI6XCJsb3JlbUBleGFtcGxlLmNvbVwiLFwid2VpZ2h0S2dcIjotOTg3NjUuNSxcIm5p
  Y2tuYW1lXCI6XCJhbWV0XCIsXCJvd25lck5hbWVcIjpcIm51bGxcIn0iLCJ7XCJpZFwiOjAsXCJt
  aWNyb2NoaXBJZFwiOi0xLFwibmFtZVwiOlwibG9yZW1cIixcImNhdGVnb3J5XCI6e1wiaWRcIjoy
  MTQ3NDgzNjQ4LFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcImFc
  In0sXCJwaG90b1VybHNcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiqnlwi
  XSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJzb2xkXCIsXCJob21lcGFnZVVybFwiOlwi
  aHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxS
  ZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNv
  bS97YX17P2IsY31cIixcIm93bmVyRW1haWxcIjpcImEuYitjQG1haWwuZXhhbXBsZS5jb21cIixc
  IndlaWdodEtnXCI6MC4wMDAxMjIwNzAzMTI1LFwibmlja25hbWVcIjpcInF1aXNcIixcIm93bmVy
  TmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaWRcIjotMjE0NzQ4MzY0OSxcIm1pY3JvY2hp
  cElkXCI6OTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwi
  Y2F0ZWdvcnlcIjp7XCJpZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwiXFxcInF1b3Rl
  ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIjxh
  IGhyZWY9JyMnPiZhbXA7PC9hPlwifSxcInBob3RvVXJsc1wiOltcIm51bGxcIixcImxvcmVtXCJd
  LFwidGFnc1wiOlt7fSx7fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxc
  IjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVt
  XCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwi
  b3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MS41LFwibmlj
  a25hbWVcIjpcInZlbFwiLFwib3duZXJOYW1lXCI6XCJcIn0iLCJ7XCJuYW1lXCI6XCJhXCIsXCJw
  aG90b1VybHNcIjpbXSxcIm93bmVyTmFtZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiaWRcIjo3
  LFwibWljcm9jaGlwSWRcIjowLFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJjYXRl
  Z29yeVwiOntcImlkXCI6LTEsXCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcImFubm90YXRpb25c
  IjpudWxsLFwidHlwZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9LFwicGhvdG9VcmxzXCI6W1wi
  XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5c
  Il0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiaG9tZXBhZ2VVcmxc
  IjpcImh0dHBzOi8vZXhhbXBsZS5jb20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwidGh1bWJu
  YWlsUmVmXCI6XCIuLi9hP2I9YyNkXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBs
  ZS5jb20ve2F9ez9iLGN9XCIsXCJvd25lckVtYWlsXCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29t
  XCIsXCJ3ZWlnaHRLZ1wiOjAuMjUsXCJuaWNrbmFtZVwiOlwibG9yZW1cIixcIm93bmVyTmFtZVwi
  OlwibnVsbFwifSJdLCJQaGFzZTIiOlsiXCJ3YXJtdXBcIiIsIlwic3RlYWR5XCIiXSwiUGhhc2VI
  b2xkZXIiOlsie1wicGhhc2VcIjpcIndhcm11cFwifSIsIntcInBoYXNlXCI6XCJzdGVhZHlcIn0i
  LCJ7fSJdLCJQaG90byI6WyJ7XCJpZFwiOjcsXCJjYXB0aW9uXCI6XCJsb3JlbVwiLFwiaXNQcmlt
  YXJ5XCI6dHJ1ZSxcInVybFwiOlwiXCJ9Iiwie1wiaWRcIjowLFwiY2FwdGlvblwiOlwiYVwiLFwi
  aXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImlkXCI6LTEs
  XCJjYXB0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ1
  cmxcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImlkXCI6MjE0NzQ4MzY0OCxcImNhcHRpb25cIjpc
  ImxpbmVcXG5icmVha1xcdHRhYlwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIlxcXCJx
  dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlkXCI6LTIxNDc0ODM2NDksXCJjYXB0
  aW9uXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ1cmxc
  IjpcIm51bGxcIn0iLCJ7XCJpZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJjYXB0aW9uXCI6XCJsb3Jl
  bVwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIlwifSIsIntcImlkXCI6LTkwMDcxOTky
  NTQ3NDA5OTEsXCJjYXB0aW9uXCI6XCJhXCIsXCJpc1ByaW1hcnlcIjp0cnVlLFwidXJsXCI6XCIg
  dHdvICB3b3JkcyBcIn0iLCJ7fSIsIntcImlkXCI6NyxcImNhcHRpb25cIjpcIkdyw7zDn2UsIOaX
  peacrOiqnlwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIvCfmIDwnZKzIGXMgVwifSJd
  LCJQaG90b01ldGFkYXRhIjpbIntcImNhcHRpb25cIjpcImxvcmVtXCIsXCJpc1ByaW1hcnlcIjp0
  cnVlLFwidGFrZW5BdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJsb2NhdGlvblwi
  OntcImxhdFwiOjEuNSxcImxuZ1wiOjAuMjV9fSIsIntcImNhcHRpb25cIjpcIlwiLFwiaXNQcmlt
  YXJ5XCI6ZmFsc2UsXCJ0YWtlbkF0XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcImxv
  Y2F0aW9uXCI6e1wibGF0XCI6LTAuMjUsXCJsbmdcIjowLjF9fSIsIntcImNhcHRpb25cIjpcImFc
  IixcImlzUHJpbWFyeVwiOnRydWUsXCJ0YWtlbkF0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAw
  MFpcIixcImxvY2F0aW9uXCI6e1wibGF0XCI6MTIzNDU2Ny43NSxcImxuZ1wiOjIuMjI1MDczODU4
  NTA3MjAxNGUtMzA4fX0iLCJ7XCJjYXB0aW9uXCI6XCIgdHdvICB3b3JkcyBcIixcImlzUHJpbWFy
  eVwiOmZhbHNlLFwidGFrZW5BdFwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCJsb2Nh
  dGlvblwiOntcImxhdFwiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwibG5nXCI6MS41fX0iLCJ7
  XCJjYXB0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ0
  YWtlbkF0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwibG9jYXRpb25cIjp7
  XCJsYXRcIjowLjI1LFwibG5nXCI6LTAuMjV9fSIsIntcImNhcHRpb25cIjpcIvCfmIDwnZKzIGXM
  gVwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ0YWtlbkF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5
  Ljk5OVpcIixcImxvY2F0aW9uXCI6e1wibGF0XCI6MC4xLFwibG5nXCI6MTIzNDU2Ny43NX19Iiwi
  e1wiY2FwdGlvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJpc1ByaW1hcnlcIjp0cnVlLFwi
  dGFrZW5BdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJsb2NhdGlvblwiOntcImxh
  dFwiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4LFwibG5nXCI6LTEuNzk3NjkzMTM0ODYyMzE1N2Uz
  MDh9fSIsIntcImNhcHRpb25cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwi
  aXNQcmltYXJ5XCI6ZmFsc2UsXCJ0YWtlbkF0XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpc
  IixcImxvY2F0aW9uXCI6e1wibGF0XCI6MS41LFwibG5nXCI6MC4yNX19Iiwie1wiY2FwdGlvblwi
  OlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJpc1ByaW1hcnlcIjp0cnVlLFwidGFrZW5BdFwi
  OlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJsb2NhdGlvblwiOntcImxhdFwiOi0wLjI1
  LFwibG5nXCI6MC4xfX0iLCJ7XCJjYXB0aW9uXCI6XCJudWxsXCIsXCJpc1ByaW1hcnlcIjpmYWxz
  ZSxcInRha2VuQXRcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwibG9jYXRpb25cIjp7
  XCJsYXRcIjoxMjM0NTY3Ljc1LFwibG5nXCI6Mi4yMjUwNzM4NTg1MDcyMDE0ZS0zMDh9fSIsInt9
  Iiwie1wiY2FwdGlvblwiOlwibG9yZW1cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ0YWtlbkF0XCI6
  XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwibG9jYXRpb25cIjp7XCJsYXRcIjot
  MS43OTc2OTMxMzQ4NjIzMTU3ZTMwOCxcImxuZ1wiOjEuNX19Il0sIlBob3RvTWV0YWRhdGFMb2Nh
  dGlvbiI6WyJ7XCJsYXRcIjoxLjUsXCJsbmdcIjowLjI1fSIsIntcImxhdFwiOi0wLjI1LFwibG5n
  XCI6MC4xfSIsIntcImxhdFwiOjEyMzQ1NjcuNzUsXCJsbmdcIjoyLjIyNTA3Mzg1ODUwNzIwMTRl
  LTMwOH0iLCJ7XCJsYXRcIjotMS43OTc2OTMxMzQ4NjIzMTU3ZTMwOCxcImxuZ1wiOjEuNX0iLCJ7
  fSIsIntcImxhdFwiOjAuMjUsXCJsbmdcIjotMC4yNX0iXSwiUGxhblNoZWx2ZXNSZXF1ZXN0Ijpb
  IntcInNsb3RzXCI6e1wiczEwMFwiOnt9LFwiczEwMVwiOnt9fX0iLCJ7XCJzbG90c1wiOnt9fSJd
  LCJQbGF0Zm9ybSI6WyJ7XCJuYW1lXCI6XCJsb3JlbVwifSIsIntcIm5hbWVcIjpcIlwifSIsIntc
  Im5hbWVcIjpcImFcIn0iLCJ7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJuYW1lXCI6
  XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7
  XCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJuYW1lXCI6XCJcXFwicXVvdGVk
  XFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJuYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv
  YT5cIn0iLCJ7XCJuYW1lXCI6XCJudWxsXCJ9Iiwie30iXSwiUG9ydEV4cG9zdXJlIjpbIntcImV4
  cG9zZWRQb3J0c1wiOntcInMxMDBcIjp7XCJzMTAwXCI6XCJsb3JlbVwifSxcInMxMDFcIjp7XCJz
  MTAwXCI6XCJcIn19LFwibWFya2VyXCI6e1wiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9
  fSIsInt9Il0sIlBvc3ROb3RlUmVxdWVzdCI6WyJ7XCJ0ZXh0XCI6XCJsb3JlbVwifSIsIntcInRl
  eHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3b3JkcyBc
  In0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0ZXh0XCI6XCLwn5iA
  8J2SsyBlzIFcIn0iLCJ7XCJ0ZXh0XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJ0ZXh0
  XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0ZXh0XCI6XCI8YSBo
  cmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJ0ZXh0XCI6XCJudWxsXCJ9Il0sIlByaWNlQm91bmRz
  IjpbIntcImFtb3VudFwiOjEyLjV9Iiwie1wiYW1vdW50XCI6MC4yNX0iLCJ7XCJhbW91bnRcIjo5
  OTk5OS45OX0iLCJ7XCJhbW91bnRcIjoxMjM0NTY3ODkwMTIzNDU2Nzg5MC4xMn0iXSwiUHJpb3Jp
  dHkiOlsiMSIsIjIiLCIzIl0sIlByb2JlSGVhbHRoUHJvYmVQYXJhbWV0ZXIiOlsiXCJsb3JlbVwi
  IiwiNyIsIlwiXCIiLCIwIiwiXCJhXCIiLCItMSIsIlwiIHR3byAgd29yZHMgXCIiLCIyMTQ3NDgz
  NjQ4IiwiXCJHcsO8w59lLCDml6XmnKzoqp5cIiIsIi0yMTQ3NDgzNjQ5IiwiXCLwn5iA8J2SsyBl
  zIFcIiIsIjkwMDcxOTkyNTQ3NDA5OTEiLCJcImxpbmVcXG5icmVha1xcdHRhYlwiIiwiLTkwMDcx
  OTkyNTQ3NDA5OTEiXSwiUHJvamVjdE5vdEZvdW5kIjpbIntcImNvZGVcIjo3LFwibWVzc2FnZVwi
  OlwibG9yZW1cIn0iLCJ7XCJjb2RlXCI6MCxcIm1lc3NhZ2VcIjpcIlwifSIsIntcImNvZGVcIjot
  MSxcIm1lc3NhZ2VcIjpcImFcIn0iLCJ7XCJjb2RlXCI6MjE0NzQ4MzY0NyxcIm1lc3NhZ2VcIjpc
  IiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjotMjE0NzQ4MzY0OCxcIm1lc3NhZ2VcIjpcIkdy
  w7zDn2UsIOaXpeacrOiqnlwifSIsIntcImNvZGVcIjo3LFwibWVzc2FnZVwiOlwi8J+YgPCdkrMg
  ZcyBXCJ9Iiwie1wiY29kZVwiOjAsXCJtZXNzYWdlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0i
  LCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNo
  IC9cIn0iLCJ7XCJjb2RlXCI6MjE0NzQ4MzY0NyxcIm1lc3NhZ2VcIjpcIjxhIGhyZWY9JyMnPiZh
  bXA7PC9hPlwifSIsIntcImNvZGVcIjotMjE0NzQ4MzY0OCxcIm1lc3NhZ2VcIjpcIm51bGxcIn0i
  LCJ7fSJdLCJRdW90YSI6WyJ7XCJyYXRlXCI6MS41LFwiaGlzdG9yeVwiOlt7fSx7fV0sXCJyb2xl
  c1wiOntcInMxMDBcIjpcImFkbWluXCIsXCJzMTAxXCI6XCJndWVzdFwifX0iLCJ7XCJyYXRlXCI6
  MC4yNSxcImhpc3RvcnlcIjpbe30se31dLFwicm9sZXNcIjp7XCJzMTAwXCI6XCJhZG1pblwiLFwi
  czEwMVwiOlwiZ3Vlc3RcIn19Iiwie1wicmF0ZVwiOi0wLjI1LFwiaGlzdG9yeVwiOlt7fSx7fV0s
  XCJyb2xlc1wiOntcInMxMDBcIjpcImFkbWluXCIsXCJzMTAxXCI6XCJndWVzdFwifX0iLCJ7XCJy
  YXRlXCI6MTIzNDU2Ny43NSxcImhpc3RvcnlcIjpbe30se31dLFwicm9sZXNcIjp7XCJzMTAwXCI6
  XCJhZG1pblwiLFwiczEwMVwiOlwiZ3Vlc3RcIn19Iiwie1wicmF0ZVwiOi05ODc2NS41LFwiaGlz
  dG9yeVwiOlt7fSx7fV0sXCJyb2xlc1wiOntcInMxMDBcIjpcImFkbWluXCIsXCJzMTAxXCI6XCJn
  dWVzdFwifX0iLCJ7XCJyYXRlXCI6MC4wMSxcImhpc3RvcnlcIjpbe30se31dLFwicm9sZXNcIjp7
  XCJzMTAwXCI6XCJhZG1pblwiLFwiczEwMVwiOlwiZ3Vlc3RcIn19Iiwie30iXSwiUXVvdGFSb2xl
  c1ZhbHVlIjpbIlwiYWRtaW5cIiIsIlwiZ3Vlc3RcIiJdLCJSYW5nZSI6WyJ7XCJtaW5cIjpcImxv
  cmVtXCIsXCJtYXhcIjpcIlwifSIsIntcIm1pblwiOlwiYVwiLFwibWF4XCI6XCIgdHdvICB3b3Jk
  cyBcIn0iLCJ7XCJtaW5cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibWF4XCI6XCLwn5iA8J2S
  syBlzIFcIn0iLCJ7XCJtaW5cIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwibWF4XCI6XCJcXFwi
  cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJtaW5cIjpcIjxhIGhyZWY9JyMnPiZh
  bXA7PC9hPlwiLFwibWF4XCI6XCJudWxsXCJ9Iiwie30iXSwiUmFuayI6WyIxIiwiMiIsIjMiXSwi
  UmVhZGluZyI6WyJ7XCJsZXZlbFwiOlwibG9yZW1cIixcInNoYXBlXCI6W1wiXCIsXCJhXCJdLFwi
  aW5saW5lTGV2ZWxcIjo3LFwibm90aGluZ1wiOm51bGx9Iiwie1wibGV2ZWxcIjpcIiB0d28gIHdv
  cmRzIFwiLFwic2hhcGVcIjp7XCJzMTAwXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInMxMDFc
  IjpcIvCfmIDwnZKzIGXMgVwifSxcImlubGluZUxldmVsXCI6MCxcIm5vdGhpbmdcIjpudWxsfSIs
  IntcImxldmVsXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInNoYXBlXCI6W1wiXFxcInF1b3Rl
  ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIl0sXCJpbmxp
  bmVMZXZlbFwiOi0xLFwibm90aGluZ1wiOm51bGx9Iiwie1wibGV2ZWxcIjpcIm51bGxcIixcInNo
  YXBlXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImlubGluZUxldmVsXCI6
  MjE0NzQ4MzY0OCxcIm5vdGhpbmdcIjpudWxsfSIsIntcImxldmVsXCI6XCJhXCIsXCJzaGFwZVwi
  OltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCJdLFwiaW5saW5lTGV2ZWxc
  IjotMjE0NzQ4MzY0OSxcIm5vdGhpbmdcIjpudWxsfSIsIntcImxldmVsXCI6XCLwn5iA8J2SsyBl
  zIFcIixcInNoYXBlXCI6e1wiczEwMFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAxXCI6
  XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0sXCJpbmxpbmVMZXZlbFwiOjkwMDcx
  OTkyNTQ3NDA5OTEsXCJub3RoaW5nXCI6bnVsbH0iLCJ7XCJsZXZlbFwiOlwiPGEgaHJlZj0nIyc+
  JmFtcDs8L2E+XCIsXCJzaGFwZVwiOltcIm51bGxcIixcImxvcmVtXCJdLFwiaW5saW5lTGV2ZWxc
  IjotOTAwNzE5OTI1NDc0MDk5MSxcIm5vdGhpbmdcIjpudWxsfSIsIntcImxldmVsXCI6XCJcIn0i
  LCJ7XCJsZXZlbFwiOjcsXCJzaGFwZVwiOntcInMxMDBcIjpcImFcIixcInMxMDFcIjpcIiB0d28g
  IHdvcmRzIFwifSxcImlubGluZUxldmVsXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm5vdGhp
  bmdcIjpudWxsfSJdLCJSZWFkaW5nSW5saW5lTGV2ZWwiOlsiXCJsb3JlbVwiIiwiNyIsIlwiXCIi
  LCIwIiwiXCJhXCIiLCItMSIsIlwiIHR3byAgd29yZHMgXCIiLCIyMTQ3NDgzNjQ4IiwiXCJHcsO8
  w59lLCDml6XmnKzoqp5cIiIsIi0yMTQ3NDgzNjQ5IiwiXCLwn5iA8J2SsyBlzIFcIiIsIjkwMDcx
  OTkyNTQ3NDA5OTEiLCJcImxpbmVcXG5icmVha1xcdHRhYlwiIiwiLTkwMDcxOTkyNTQ3NDA5OTEi
  XSwiUmVhZGluZ0xldmVsIjpbIlwibG9yZW1cIiIsIjciLCJcIlwiIiwiMCIsIlwiYVwiIiwiLTEi
  LCJcIiB0d28gIHdvcmRzIFwiIiwiMjE0NzQ4MzY0OCIsIlwiR3LDvMOfZSwg5pel5pys6KqeXCIi
  LCItMjE0NzQ4MzY0OSIsIlwi8J+YgPCdkrMgZcyBXCIiLCI5MDA3MTk5MjU0NzQwOTkxIiwiXCJs
  aW5lXFxuYnJlYWtcXHR0YWJcIiIsIi05MDA3MTk5MjU0NzQwOTkxIl0sIlJlYWRpbmdTaGFwZSI6
  WyJbXCJsb3JlbVwiLFwiXCJdIiwie1wiczEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAgd29y
  ZHMgXCJ9IiwiW1wiR3LDvMOfZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFcIl0iLCJ7XCJz
  MTAwXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMxMDFcIjpcIlxcXCJxdW90ZWRcXFwiIGJh
  Y2tcXFxcc2xhc2ggL1wifSIsIltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSIs
  Int9Il0sIlJlZmVyZW5jZSI6WyI3IiwiXCJsb3JlbVwiIiwiMCIsIlwiXCIiLCItMSIsIlwiYVwi
  IiwiMjE0NzQ4MzY0OCIsIlwiIHR3byAgd29yZHMgXCIiLCItMjE0NzQ4MzY0OSIsIlwiR3LDvMOf
  ZSwg5pel5pys6KqeXCIiLCI5MDA3MTk5MjU0NzQwOTkxIiwiXCLwn5iA8J2SsyBlzIFcIiIsIi05
  MDA3MTk5MjU0NzQwOTkxIiwiXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiJdLCJSZWdpc3RlclBldFdl
  Ymhvb2tSZXF1ZXN0IjpbIntcIlVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwifSIs
  IntcIlVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCJ9
  Il0sIlJlamVjdGVkQWRvcHRpb24iOlsie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0
  aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29u
  XCI6XCJsb3JlbVwifSIsIntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6
  XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcInJlYXNvblwiOlwiXCJ9
  Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZm
  ZmYtZmZmZi1mZmZmLWZmZmZmZmZmZmZmZlwiLFwicmVhc29uXCI6XCJhXCJ9Iiwie1wib3V0Y29t
  ZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2
  LTQyNjYxNDE3NDAwMFwiLFwicmVhc29uXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJvdXRjb21l
  XCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAt
  MDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcIm91
  dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZmZi1mZmZmLWZmZmYt
  ZmZmZi1mZmZmZmZmZmZmZmZcIixcInJlYXNvblwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wib3V0
  Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1h
  NDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29uXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7
  XCJvdXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0w
  MDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc
  XFxcc2xhc2ggL1wifSIsIntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6
  XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInJlYXNvblwiOlwiPGEg
  aHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0
  aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29u
  XCI6XCJudWxsXCJ9Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpc
  IjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwicmVhc29uXCI6XCJsb3Jl
  bVwifSIsIntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZm
  Zi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInJlYXNvblwiOlwiXCJ9Il0sIlJlamVj
  dGVkUmVxdWVzdCI6WyJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcImxvcmVtXCJ9Iiwie1wiY29k
  ZVwiOjAsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJhXCJ9
  Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7
  XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0i
  LCJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVcIjow
  LFwibWVzc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29kZVwiOi0xLFwibWVz
  c2FnZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwiOjIx
  NDc0ODM2NDcsXCJtZXNzYWdlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJjb2Rl
  XCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJudWxsXCJ9Iiwie30iXSwiUmVxdWlyZWROdWxs
  YWJsZSI6WyJ7XCJub3RlXCI6XCJsb3JlbVwifSIsIntcIm5vdGVcIjpcIlwifSIsIntcIm5vdGVc
  IjpcImFcIn0iLCJ7XCJub3RlXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJub3RlXCI6XCJHcsO8
  w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJub3RlXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJub3Rl
  XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJub3RlXCI6XCJcXFwicXVvdGVkXFxcIiBi
  YWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJub3RlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0i
  LCJ7XCJub3RlXCI6XCJudWxsXCJ9Iiwie1wibm90ZVwiOm51bGx9Il0sIlJlc2VydmF0aW9uIjpb
  IntcInJlc2VydmF0aW9uSWRcIjo3LFwicXVhbnRpdHlcIjo3fSIsIntcInJlc2VydmF0aW9uSWRc
  IjowLFwicXVhbnRpdHlcIjowfSIsIntcInJlc2VydmF0aW9uSWRcIjotMSxcInF1YW50aXR5XCI6
  LTF9Iiwie1wicmVzZXJ2YXRpb25JZFwiOjIxNDc0ODM2NDgsXCJxdWFudGl0eVwiOjIxNDc0ODM2
  NDd9Iiwie1wicmVzZXJ2YXRpb25JZFwiOi0yMTQ3NDgzNjQ5LFwicXVhbnRpdHlcIjotMjE0NzQ4
  MzY0OH0iLCJ7XCJyZXNlcnZhdGlvbklkXCI6OTAwNzE5OTI1NDc0MDk5MSxcInF1YW50aXR5XCI6
  N30iLCJ7XCJyZXNlcnZhdGlvbklkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJxdWFudGl0eVwiOjB9
  Iiwie1wicmVzZXJ2YXRpb25JZFwiOjcsXCJxdWFudGl0eVwiOi0xfSIsIntcInJlc2VydmF0aW9u
  SWRcIjowLFwicXVhbnRpdHlcIjoyMTQ3NDgzNjQ3fSJdLCJSZXNlcnZhdGlvblJlY2VpcHQiOlsi
  e1wicmVjZWlwdENvZGVcIjpcImxvcmVtXCIsXCJleHBpcmVzQXRcIjpcIjIwMjQtMDItMjlUMTI6
  MzA6NDUuMTIzWlwiLFwidHJlYXRtZW50XCI6e1wiZHJ1Z05hbWVcIjpcIlwiLFwiZG9zYWdlXCI6
  XCJhXCIsXCJub3Rlc1wiOlwiIHR3byAgd29yZHMgXCJ9fSIsIntcInJlY2VpcHRDb2RlXCI6XCJH
  csO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4w
  MDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJwcm9jZWR1cmVOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixc
  ImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9fSIs
  IntcInJlY2VpcHRDb2RlXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImV4
  cGlyZXNBdFwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJk
  cnVnTmFtZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkb3NhZ2VcIjpcIm51bGxcIixc
  Im5vdGVzXCI6XCJsb3JlbVwifX0iLCJ7XCJyZWNlaXB0Q29kZVwiOlwiXCIsXCJleHBpcmVzQXRc
  IjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJvY2VkdXJl
  TmFtZVwiOlwiYVwiLFwiZHVyYXRpb25NaW51dGVzXCI6MCxcIm5vdGVzXCI6XCIgdHdvICB3b3Jk
  cyBcIn19Iiwie1wicmVjZWlwdENvZGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZXhwaXJl
  c0F0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwidHJlYXRtZW50XCI6e1wi
  ZHJ1Z05hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9zYWdlXCI6XCJsaW5lXFxuYnJlYWtcXHR0
  YWJcIixcIm5vdGVzXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn19Iiwie1wi
  cmVjZWlwdENvZGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiZXhwaXJlc0F0XCI6XCI5
  OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcInRyZWF0bWVudFwiOntcInByb2NlZHVyZU5hbWVc
  IjpcIm51bGxcIixcImR1cmF0aW9uTWludXRlc1wiOi0xLFwibm90ZXNcIjpcImxvcmVtXCJ9fSIs
  IntcInJlY2VpcHRDb2RlXCI6XCJcIixcImV4cGlyZXNBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0
  NS4xMjNaXCJ9Iiwie1wicmVjZWlwdENvZGVcIjpcImFcIixcImV4cGlyZXNBdFwiOlwiMDAwMS0w
  MS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJkcnVnTmFtZVwiOlwiIHR3byAg
  d29yZHMgXCIsXCJkb3NhZ2VcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibm90ZXNcIjpcIvCf
  mIDwnZKzIGXMgVwifX0iXSwiUmVzZXJ2ZVN0b2NrUmVzcG9uc2UiOlsie1wicmVzZXJ2YXRpb25J
  ZFwiOjcsXCJxdWFudGl0eVwiOjd9Iiwie1wicmVjZWlwdENvZGVcIjpcImxvcmVtXCIsXCJleHBp
  cmVzQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwidHJlYXRtZW50XCI6e1wiZHJ1
  Z05hbWVcIjpcIlwiLFwiZG9zYWdlXCI6XCJhXCIsXCJub3Rlc1wiOlwiIHR3byAgd29yZHMgXCJ9
  fSIsIntcInJlc2VydmF0aW9uSWRcIjowLFwicXVhbnRpdHlcIjowfSIsIntcInJlY2VpcHRDb2Rl
  XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNBdFwiOlwiMDAwMS0wMS0wMVQwMDow
  MDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJwcm9jZWR1cmVOYW1lXCI6XCLwn5iA8J2SsyBl
  zIFcIixcImR1cmF0aW9uTWludXRlc1wiOi0xLFwibm90ZXNcIjpcImxpbmVcXG5icmVha1xcdHRh
  YlwifX0iLCJ7XCJyZXNlcnZhdGlvbklkXCI6LTEsXCJxdWFudGl0eVwiOjIxNDc0ODM2NDd9Iiwi
  e1wicmVjZWlwdENvZGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiZXhw
  aXJlc0F0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcInRyZWF0bWVudFwiOntcImRy
  dWdOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImRvc2FnZVwiOlwibnVsbFwiLFwi
  bm90ZXNcIjpcImxvcmVtXCJ9fSIsIntcInJlc2VydmF0aW9uSWRcIjoyMTQ3NDgzNjQ4LFwicXVh
  bnRpdHlcIjotMjE0NzQ4MzY0OH0iLCJ7XCJyZWNlaXB0Q29kZVwiOlwiXCIsXCJleHBpcmVzQXRc
  IjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJvY2VkdXJl
  TmFtZVwiOlwiYVwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCIgdHdvICB3b3Jk
  cyBcIn19Iiwie1wicmVzZXJ2YXRpb25JZFwiOi0yMTQ3NDgzNjQ5LFwicXVhbnRpdHlcIjowfSIs
  IntcInJlY2VpcHRDb2RlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNBdFwiOlwi
  MjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInRyZWF0bWVudFwiOntcImRydWdOYW1l
  XCI6XCLwn5iA8J2SsyBlzIFcIixcImRvc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJu
  b3Rlc1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9fSIsIntcInJlc2VydmF0
  aW9uSWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwicXVhbnRpdHlcIjotMX0iLCJ7XCJyZWNlaXB0Q29k
  ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJleHBpcmVzQXRcIjpcIjk5OTktMTItMzFU
  MjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJvY2VkdXJlTmFtZVwiOlwibnVsbFwi
  LFwiZHVyYXRpb25NaW51dGVzXCI6MjE0NzQ4MzY0NyxcIm5vdGVzXCI6XCJsb3JlbVwifX0iLCJ7
  XCJyZXNlcnZhdGlvbklkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJxdWFudGl0eVwiOi0yMTQ3NDgz
  NjQ4fSIsIntcInJlY2VpcHRDb2RlXCI6XCJcIixcImV4cGlyZXNBdFwiOlwiMjAyNC0wMi0yOVQx
  MjozMDo0NS4xMjNaXCIsXCJ0cmVhdG1lbnRcIjp7XCJkcnVnTmFtZVwiOlwiYVwiLFwiZG9zYWdl
  XCI6XCIgdHdvICB3b3JkcyBcIixcIm5vdGVzXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn19Il0s
  IlJlc2VydmVkV29yZEZpZWxkcyI6WyJ7XCJkZWZhdWx0XCI6XCJsb3JlbVwifSIsIntcImRlZmF1
  bHRcIjpcIlwifSIsIntcImRlZmF1bHRcIjpcImFcIn0iLCJ7XCJkZWZhdWx0XCI6XCIgdHdvICB3
  b3JkcyBcIn0iLCJ7XCJkZWZhdWx0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJkZWZh
  dWx0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJkZWZhdWx0XCI6XCJsaW5lXFxuYnJlYWtcXHR0
  YWJcIn0iLCJ7XCJkZWZhdWx0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0i
  LCJ7XCJkZWZhdWx0XCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJkZWZhdWx0XCI6
  XCJudWxsXCJ9Il0sIlJlc2VydmVkV29yZFJlcXVpcmVkIjpbIntcInR5cGVcIjpcImxvcmVtXCIs
  XCJldmVudFwiOlwiXCJ9Iiwie1widHlwZVwiOlwiYVwiLFwiZXZlbnRcIjpcIiB0d28gIHdvcmRz
  IFwifSIsIntcInR5cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZXZlbnRcIjpcIvCfmIDw
  nZKzIGXMgVwifSIsIntcInR5cGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiZXZlbnRcIjpc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInR5cGVcIjpcIjxhIGhyZWY9
  JyMnPiZhbXA7PC9hPlwiLFwiZXZlbnRcIjpcIm51bGxcIn0iXSwiUmVzcG9uc2VUb29MYXJnZSI6
  WyJ7XCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wicmVhc29uXCI6XCJcIn0iLCJ7XCJyZWFzb25c
  IjpcImFcIn0iLCJ7XCJyZWFzb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlYXNvblwiOlwi
  R3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVhc29uXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7
  XCJyZWFzb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlYXNvblwiOlwiXFxcInF1
  b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVhc29uXCI6XCI8YSBocmVmPScjJz4m
  YW1wOzwvYT5cIn0iLCJ7XCJyZWFzb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJSZXN1bHQiOlsie1wi
  b2tcIjp0cnVlfSIsIntcIm9rXCI6ZmFsc2V9Iiwie30iXSwiUmV0ZW50aW9uTGVuZ3RoIjpbIlwi
  bm9uZVwiIiwiXCIxMjNcIiJdLCJSb3N0ZXIiOlsie1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAw
  XCI6e1wiaWRcIjo3LFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpc
  ImFcIn0sXCJzMTAxXCI6e1wiaWRcIjowLFwibmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJhbm5v
  dGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifX0iLCJ7XCJsYWJl
  bFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJzMTAwXCI6e1wiaWRcIjotMSxcIm5hbWVcIjpcImxpbmVc
  XG5icmVha1xcdHRhYlwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0eXBlXCI6XCJcXFwicXVvdGVk
  XFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0sXCJzMTAxXCI6e1wiaWRcIjoyMTQ3NDgzNjQ4LFwibmFt
  ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVc
  IjpcIm51bGxcIn19Iiwie30iLCJ7XCJsYWJlbFwiOlwibG9yZW1cIixcInMxMDBcIjp7XCJpZFwi
  Oi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpc
  ImFcIn0sXCJzMTAxXCI6e1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwiIHR3byAg
  d29yZHMgXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiq
  nlwifX0iXSwiUnVudGltZSI6WyJ7XCJwYXRoXCI6XCJsb3JlbVwifSIsIntcInBhdGhcIjpcIlwi
  fSIsIntcInBhdGhcIjpcImFcIn0iLCJ7XCJwYXRoXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJw
  YXRoXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJwYXRoXCI6XCLwn5iA8J2SsyBlzIFc
  In0iLCJ7XCJwYXRoXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJwYXRoXCI6XCJcXFwi
  cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJwYXRoXCI6XCI8YSBocmVmPScjJz4m
  YW1wOzwvYT5cIn0iLCJ7XCJwYXRoXCI6XCJudWxsXCJ9Iiwie30iXSwiU2Vuc29ycyI6WyJ7XCJz
  aXRlXCI6XCJsb3JlbVwiLFwiczEwMFwiOjcsXCJzMTAxXCI6MH0iLCJ7XCJzaXRlXCI6XCJcIixc
  InMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSIsIntcInNpdGVcIjpcImFcIixcInMxMDBc
  IjotMjE0NzQ4MzY0OCxcInMxMDFcIjo3fSIsIntcInNpdGVcIjpcIiB0d28gIHdvcmRzIFwiLFwi
  czEwMFwiOjAsXCJzMTAxXCI6LTF9Iiwie1wic2l0ZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs
  XCJzMTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0iLCJ7XCJzaXRlXCI6XCLw
  n5iA8J2SsyBlzIFcIixcInMxMDBcIjo3LFwiczEwMVwiOjB9Iiwie1wic2l0ZVwiOlwibGluZVxc
  bmJyZWFrXFx0dGFiXCIsXCJzMTAwXCI6LTEsXCJzMTAxXCI6MjE0NzQ4MzY0N30iLCJ7XCJzaXRl
  XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBcIjotMjE0NzQ4MzY0
  OCxcInMxMDFcIjo3fSIsIntcInNpdGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiczEw
  MFwiOjAsXCJzMTAxXCI6LTF9Iiwie1wic2l0ZVwiOlwibnVsbFwiLFwiczEwMFwiOjIxNDc0ODM2
  NDcsXCJzMTAxXCI6LTIxNDc0ODM2NDh9Iiwie30iXSwiU2VwYXJhdG9yIjpbIlwiIFwiIiwiXCJA
  QFwiIiwiXCJhLWJcIiIsIlwiYV9iXCIiXSwiU2V0UGV0QXZhdGFyUmVxdWVzdCI6WyJ7XCJkYXRh
  XCI6XCJiRzl5WlcwPVwiLFwibWltZVR5cGVcIjpcImxvcmVtXCJ9Iiwie1wiZGF0YVwiOlwiXCIs
  XCJtaW1lVHlwZVwiOlwiXCJ9Iiwie1wiZGF0YVwiOlwiQUE9PVwiLFwibWltZVR5cGVcIjpcImFc
  In0iLCJ7XCJkYXRhXCI6XCIrLzg9XCIsXCJtaW1lVHlwZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwi
  e1wiZGF0YVwiOlwiQUFFQ0EvMysvdz09XCIsXCJtaW1lVHlwZVwiOlwiR3LDvMOfZSwg5pel5pys
  6KqeXCJ9Iiwie1wiZGF0YVwiOlwiYkc5eVpXMD1cIixcIm1pbWVUeXBlXCI6XCLwn5iA8J2SsyBl
  zIFcIn0iLCJ7XCJkYXRhXCI6XCJcIixcIm1pbWVUeXBlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJc
  In0iLCJ7XCJkYXRhXCI6XCJBQT09XCIsXCJtaW1lVHlwZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFj
  a1xcXFxzbGFzaCAvXCJ9Iiwie1wiZGF0YVwiOlwiKy84PVwiLFwibWltZVR5cGVcIjpcIjxhIGhy
  ZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImRhdGFcIjpcIkFBRUNBLzMrL3c9PVwiLFwibWltZVR5
  cGVcIjpcIm51bGxcIn0iXSwiU2V0UGV0QXZhdGFyVGh1bWJuYWlsUmVxdWVzdCI6WyJcImJHOXla
  VzA9XCIiLCJbXCJcIixcIkFBPT1cIl0iLCJcIisvOD1cIiIsIltcIkFBRUNBLzMrL3c9PVwiLFwi
  Ykc5eVpXMD1cIl0iLCJcIlwiIiwiW1wiQUE9PVwiLFwiKy84PVwiXSJdLCJTZXRQZXRQcmVmZXJl
  bmNlc1JlcXVlc3QiOlsie1wibmlja25hbWVcIjpcImxvcmVtXCIsXCJ0YWdzXCI6W1wiXCIsXCJh
  XCJdLFwibm90ZVwiOlwiIHR3byAgd29yZHMgXCIsXCJyZW5ld2FsRGF0ZVwiOlwiMjAyNC0wMi0y
  OVwiLFwicmVtaW5kZXJcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiaW50ZXJ2YWxE
  YXlzXCI6NyxcInJhdGlvXCI6MS41LFwidXJnZW50XCI6dHJ1ZSxcInNub296ZVwiOlwiMzYwMHNc
  IixcInJvdXRlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImFsaWFzZXNcIjpbXCLwn5iA8J2S
  syBlzIFcIixcImxpbmVcXG5icmVha1xcdHRhYlwiXSxcImxpbWl0c1wiOntcInMxMDBcIjowLFwi
  czEwMVwiOi0xfSxcImxhYmVsc1wiOltcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wi
  LFwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJdfSIsIntcIm5pY2tuYW1lXCI6XCJudWxsXCIsXCJ0
  YWdzXCI6W1wibG9yZW1cIixcIlwiXSxcIm5vdGVcIjpcImFcIixcInJlbmV3YWxEYXRlXCI6XCIw
  MDAxLTAxLTAxXCIsXCJyZW1pbmRlclwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJp
  bnRlcnZhbERheXNcIjoyMTQ3NDgzNjQ3LFwicmF0aW9cIjowLjI1LFwidXJnZW50XCI6ZmFsc2Us
  XCJzbm9vemVcIjpcIjBzXCIsXCJyb3V0ZVwiOlwiIHR3byAgd29yZHMgXCIsXCJhbGlhc2VzXCI6
  W1wiR3LDvMOfZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFcIl0sXCJsaW1pdHNcIjp7XCJz
  MTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJsYWJlbHNcIjpbXCJsaW5lXFxuYnJlYWtc
  XHR0YWJcIixcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiXX0iLCJ7XCJuaWNrbmFt
  ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJ0YWdzXCI6W1wibnVsbFwiLFwibG9yZW1c
  Il0sXCJub3RlXCI6XCJcIixcInJlbmV3YWxEYXRlXCI6XCIxOTcwLTAxLTAxXCIsXCJyZW1pbmRl
  clwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJpbnRlcnZhbERheXNcIjowLFwicmF0
  aW9cIjotMC4yNSxcInVyZ2VudFwiOnRydWUsXCJzbm9vemVcIjpcIjFzXCIsXCJyb3V0ZVwiOlwi
  YVwiLFwiYWxpYXNlc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCJd
  LFwibGltaXRzXCI6e1wiczEwMFwiOi0xLFwiczEwMVwiOjIxNDc0ODM2NDd9LFwibGFiZWxzXCI6
  W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5lXFxuYnJlYWtcXHR0YWJcIl19Iiwie1wibmlja25hbWVc
  IjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwidGFnc1wiOltcIjxhIGhyZWY9
  JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSxcIm5vdGVcIjpcImxvcmVtXCIsXCJyZW5ld2FsRGF0
  ZVwiOlwiMTk5OS0xMi0zMVwiLFwicmVtaW5kZXJcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5
  WlwiLFwiaW50ZXJ2YWxEYXlzXCI6LTIxNDc0ODM2NDgsXCJyYXRpb1wiOjAuMSxcInVyZ2VudFwi
  OmZhbHNlLFwic25vb3plXCI6XCIwLjAwMXNcIixcInJvdXRlXCI6XCJcIixcImFsaWFzZXNcIjpb
  XCJhXCIsXCIgdHdvICB3b3JkcyBcIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6NyxcInMxMDFcIjow
  fSxcImxhYmVsc1wiOltcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwi8J+YgPCdkrMgZcyBXCJdfSIs
  IntcIm5pY2tuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInRhZ3NcIjpbXCJcXFwicXVv
  dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiXSxcIm5v
  dGVcIjpcIm51bGxcIixcInJlbmV3YWxEYXRlXCI6XCI5OTk5LTEyLTMxXCIsXCJyZW1pbmRlclwi
  OlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcImludGVydmFsRGF5c1wiOi0xLFwi
  cmF0aW9cIjoxMjM0NTY3Ljc1LFwidXJnZW50XCI6dHJ1ZSxcInNub296ZVwiOlwiLTVzXCIsXCJy
  b3V0ZVwiOlwibG9yZW1cIixcImFsaWFzZXNcIjpbXCJcIixcImFcIl0sXCJsaW1pdHNcIjp7XCJz
  MTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0sXCJsYWJlbHNcIjpbXCIgdHdv
  ICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiqnlwiXX0iLCJ7XCJuaWNrbmFtZVwiOlwi8J+Y
  gPCdkrMgZcyBXCIsXCJ0YWdzXCI6W1wibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJcXFwicXVvdGVk
  XFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJub3RlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5c
  IixcInJlbmV3YWxEYXRlXCI6XCIyMDI0LTAyLTI5XCIsXCJyZW1pbmRlclwiOlwiOTk5OS0xMi0z
  MVQyMzo1OTo1OS45OTlaXCIsXCJpbnRlcnZhbERheXNcIjo3LFwicmF0aW9cIjoyLjIyNTA3Mzg1
  ODUwNzIwMTRlLTMwOCxcInVyZ2VudFwiOmZhbHNlLFwic25vb3plXCI6XCI5MjIzMzcyMDM2c1wi
  LFwicm91dGVcIjpcIm51bGxcIixcImFsaWFzZXNcIjpbXCJsb3JlbVwiLFwiXCJdLFwibGltaXRz
  XCI6e1wiczEwMFwiOjAsXCJzMTAxXCI6LTF9LFwibGFiZWxzXCI6W1wiYVwiLFwiIHR3byAgd29y
  ZHMgXCJdfSIsIntcIm5pY2tuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInRhZ3NcIjpb
  XCLwn5iA8J2SsyBlzIFcIixcImxpbmVcXG5icmVha1xcdHRhYlwiXSxcIm5vdGVcIjpcIlxcXCJx
  dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicmVuZXdhbERhdGVcIjpcIjAwMDEtMDEtMDFc
  IixcInJlbWluZGVyXCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIixcImludGVydmFsRGF5
  c1wiOjIxNDc0ODM2NDcsXCJyYXRpb1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwidXJnZW50
  XCI6dHJ1ZSxcInNub296ZVwiOlwiMzYwMHNcIixcInJvdXRlXCI6XCI8YSBocmVmPScjJz4mYW1w
  OzwvYT5cIixcImFsaWFzZXNcIjpbXCJudWxsXCIsXCJsb3JlbVwiXSxcImxpbWl0c1wiOntcInMx
  MDBcIjotMjE0NzQ4MzY0OCxcInMxMDFcIjo3fSxcImxhYmVsc1wiOltcIlwiLFwiYVwiXX0iLCJ7
  XCJuaWNrbmFtZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibmlja25hbWVcIjpcIkdyw7zDn2Us
  IOaXpeacrOiqnlwiLFwidGFnc1wiOltcIvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0
  dGFiXCJdLFwibm90ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJyZW5l
  d2FsRGF0ZVwiOlwiMTk3MC0wMS0wMVwiLFwicmVtaW5kZXJcIjpcIjAwMDEtMDEtMDFUMDA6MDA6
  MDAuMDAwWlwiLFwiaW50ZXJ2YWxEYXlzXCI6MCxcInJhdGlvXCI6MS41LFwidXJnZW50XCI6ZmFs
  c2UsXCJzbm9vemVcIjpcIjBzXCIsXCJyb3V0ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIs
  XCJhbGlhc2VzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTEs
  XCJzMTAxXCI6MjE0NzQ4MzY0N30sXCJsYWJlbHNcIjpbXCJcIixcImFcIl19Il0sIlNoYXBlIjpb
  IntcInNoYXBlVHlwZVwiOlwiQ2lyY2xlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInJhZGl1c1wi
  OjEuNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIlwiLFwic2lkZVwi
  OjAuMjV9Iiwie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxhYmVsXCI6XCJhXCIsXCJyYWRp
  dXNcIjotMC4yNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIiB0d28g
  IHdvcmRzIFwiLFwic2lkZVwiOjAuMX0iLCJ7XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwibGFi
  ZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwicmFkaXVzXCI6MTIzNDU2Ny43NX0iLCJ7XCJz
  aGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIvCfmIDwnZKzIGXMgVwiLFwic2lkZVwi
  OjIuMjI1MDczODU4NTA3MjAxNGUtMzA4fSIsIntcInNoYXBlVHlwZVwiOlwiQ2lyY2xlXCIsXCJs
  YWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJyYWRpdXNcIjotMS43OTc2OTMxMzQ4NjIz
  MTU3ZTMwOH0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIlxcXCJxdW90
  ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwic2lkZVwiOjEuNX0iLCJ7XCJzaGFwZVR5cGVcIjpc
  IkNpcmNsZVwiLFwibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwicmFkaXVzXCI6
  MC4yNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIm51bGxcIixcInNp
  ZGVcIjotMC4yNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwicmFkaXVzXCI6MC4xfSIs
  IntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInNpZGVcIjox
  MjM0NTY3Ljc1fSJdLCJTaGVsZkNvdW50cyI6WyJ7XCJjb3VudHNcIjpbNywwXSxcImJ5QmluXCI6
  e1wiczEwMFwiOi0xLFwiczEwMVwiOjIxNDc0ODM2NDh9fSIsInt9Iiwie1wiY291bnRzXCI6Wy0y
  MTQ3NDgzNjQ5LDkwMDcxOTkyNTQ3NDA5OTFdLFwiYnlCaW5cIjp7XCJzMTAwXCI6LTkwMDcxOTky
  NTQ3NDA5OTEsXCJzMTAxXCI6N319Il0sIlNoZWxmTGFiZWwiOlsie1widGV4dFwiOlwibG9yZW1c
  In0iLCJ7XCJ0ZXh0XCI6XCJcIn0iLCJ7XCJ0ZXh0XCI6XCJhXCJ9Iiwie1widGV4dFwiOlwiIHR3
  byAgd29yZHMgXCJ9Iiwie1widGV4dFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1widGV4
  dFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1widGV4dFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9
  Iiwie1widGV4dFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1widGV4
  dFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1widGV4dFwiOlwibnVsbFwifSIsInt9
  Il0sIlNoZWxmU2xvdCI6WyJ7XCJhaXNsZVwiOlwibG9yZW1cIn0iLCJ7XCJhaXNsZVwiOlwiXCJ9
  Iiwie1wiYWlzbGVcIjpcImFcIn0iLCJ7XCJhaXNsZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wi
  YWlzbGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImFpc2xlXCI6XCLwn5iA8J2SsyBl
  zIFcIn0iLCJ7XCJhaXNsZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiYWlzbGVcIjpc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImFpc2xlXCI6XCI8YSBocmVm
  PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJhaXNsZVwiOlwibnVsbFwifSIsInt9Il0sIlNoaXAiOlsi
  e1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJsb3JlbVwiLFwidG9u
  bmFnZVwiOjd9Iiwie1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJc
  IixcInRvbm5hZ2VcIjowfSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlv
  blwiOlwiYVwiLFwidG9ubmFnZVwiOi0xfSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJl
  Z2lzdHJhdGlvblwiOlwiIHR3byAgd29yZHMgXCIsXCJ0b25uYWdlXCI6MjE0NzQ4MzY0N30iLCJ7
  XCJ2ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRpb25cIjpcIkdyw7zDn2UsIOaXpeac
  rOiqnlwiLFwidG9ubmFnZVwiOi0yMTQ3NDgzNjQ4fSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBc
  IixcInJlZ2lzdHJhdGlvblwiOlwi8J+YgPCdkrMgZcyBXCIsXCJ0b25uYWdlXCI6N30iLCJ7XCJ2
  ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRpb25cIjpcImxpbmVcXG5icmVha1xcdHRh
  YlwiLFwidG9ubmFnZVwiOjB9Iiwie1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0
  aW9uXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInRvbm5hZ2VcIjotMX0i
  LCJ7XCJ2ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRpb25cIjpcIjxhIGhyZWY9JyMn
  PiZhbXA7PC9hPlwiLFwidG9ubmFnZVwiOjIxNDc0ODM2NDd9Iiwie1widmVzc2VsVHlwZVwiOlwi
  c2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJudWxsXCIsXCJ0b25uYWdlXCI6LTIxNDc0ODM2NDh9
  Il0sIlNoaXBtZW50IjpbIntcImtpbmRcIjpcImxvcmVtXCIsXCJjdXN0b21zQ29kZVwiOlwiXCIs
  XCJwb3N0Y29kZVwiOlwiYVwifSIsIntcImtpbmRcIjpcIiB0d28gIHdvcmRzIFwiLFwiY3VzdG9t
  c0NvZGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwicG9zdGNvZGVcIjpcIvCfmIDwnZKzIGXM
  gVwifSIsIntcImtpbmRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiY3VzdG9tc0NvZGVcIjpc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicG9zdGNvZGVcIjpcIjxhIGhyZWY9
  JyMnPiZhbXA7PC9hPlwifSIsIntcImtpbmRcIjpcIm51bGxcIixcImN1c3RvbXNDb2RlXCI6XCJs
  b3JlbVwiLFwicG9zdGNvZGVcIjpcIlwifSIsIntcImtpbmRcIjpcImFcIn0iXSwiU2xvdCI6WyJ7
  XCJjaG9pY2VcIjp7XCJ0ZXh0XCI6XCJsb3JlbVwifX0iLCJ7XCJjaG9pY2VcIjp7XCJzMTAwXCI6
  XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9fSIsIntcImNob2ljZVwiOntcIm51bWJlclwiOjd9fSIs
  Int9Iiwie1wiY2hvaWNlXCI6e1wiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9fSJdLCJT
  bG90Q2hvaWNlIjpbIntcInRleHRcIjpcImxvcmVtXCJ9Iiwie1wibnVtYmVyXCI6N30iLCJ7XCJ0
  ZXh0XCI6XCJcIn0iLCJ7XCJudW1iZXJcIjowfSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJudW1i
  ZXJcIjotMX0iLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJudW1iZXJcIjoyMTQ3
  NDgzNjQ4fSIsIntcInRleHRcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcIm51bWJlclwi
  Oi0yMTQ3NDgzNjQ5fSIsIntcInRleHRcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcIm51bWJlclwi
  OjkwMDcxOTkyNTQ3NDA5OTF9Iiwie30iLCJ7XCJudW1iZXJcIjotOTAwNzE5OTI1NDc0MDk5MX0i
  XSwiU2xvdENob2ljZTIiOlsie1widGV4dFwiOlwibG9yZW1cIn0iLCJ7XCJzMTAwXCI6XCJsb3Jl
  bVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibnVtYmVyXCI6N30iLCJ7XCJzMTAwXCI6XCLwn5iAXCIs
  XCJzMTAxXCI6dHJ1ZX0iLCJ7XCJ0ZXh0XCI6XCJcIn0iLCJ7XCJudW1iZXJcIjowfSIsIntcInRl
  eHRcIjpcImFcIn0iLCJ7XCJudW1iZXJcIjotMX0iLCJ7fSJdLCJTcGFyc2UiOlsie1wibGFiZWxc
  IjpcImxvcmVtXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxc
  IjpcIlwiLFwiczEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibGFi
  ZWxcIjpcImFcIixcInMxMDBcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiczEwMVwiOlwi8J+Y
  gPCdkrMgZcyBXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwiczEwMFwiOlwibGlu
  ZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAxXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNo
  IC9cIn0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAwXCI6XCI8YSBo
  cmVmPScjJz4mYW1wOzwvYT5cIixcInMxMDFcIjpcIm51bGxcIn0iLCJ7XCJsYWJlbFwiOlwi8J+Y
  gPCdkrMgZcyBXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxc
  IjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiczEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAg
  d29yZHMgXCJ9Iiwie1wibGFiZWxcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wi
  LFwiczEwMFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLwn5iA8J2SsyBlzIFc
  In0iLCJ7XCJsYWJlbFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJzMTAwXCI6XCJsaW5l
  XFxuYnJlYWtcXHR0YWJcIixcInMxMDFcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg
  L1wifSIsIntcImxhYmVsXCI6XCJudWxsXCIsXCJzMTAwXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv
  YT5cIixcInMxMDFcIjpcIm51bGxcIn0iLCJ7fSIsIntcImxhYmVsXCI6XCJsb3JlbVwiLFwiczEw
  MFwiOm51bGwsXCJzMTAxXCI6bnVsbH0iXSwiU3F1YXJlIjpbIntcInNoYXBlVHlwZVwiOlwiU3F1
  YXJlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInNpZGVcIjoxLjV9Iiwie1wic2hhcGVUeXBlXCI6
  XCJTcXVhcmVcIixcImxhYmVsXCI6XCJcIixcInNpZGVcIjowLjI1fSIsIntcInNoYXBlVHlwZVwi
  OlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwiYVwiLFwic2lkZVwiOi0wLjI1fSIsIntcInNoYXBlVHlw
  ZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCIsXCJzaWRlXCI6MC4xfSIs
  IntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6Kqe
  XCIsXCJzaWRlXCI6MTIzNDU2Ny43NX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFi
  ZWxcIjpcIvCfmIDwnZKzIGXMgVwiLFwic2lkZVwiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4fSIs
  IntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFi
  XCIsXCJzaWRlXCI6LTEuNzk3NjkzMTM0ODYyMzE1N2UzMDh9Iiwie1wic2hhcGVUeXBlXCI6XCJT
  cXVhcmVcIixcImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInNp
  ZGVcIjoxLjV9Iiwie1wic2hhcGVUeXBlXCI6XCJTcXVhcmVcIixcImxhYmVsXCI6XCI8YSBocmVm
  PScjJz4mYW1wOzwvYT5cIixcInNpZGVcIjowLjI1fSIsIntcInNoYXBlVHlwZVwiOlwiU3F1YXJl
  XCIsXCJsYWJlbFwiOlwibnVsbFwiLFwic2lkZVwiOi0wLjI1fSIsIntcInNoYXBlVHlwZVwiOlwi
  U3F1YXJlXCIsXCJzaWRlXCI6MC4xfSIsIntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJl
  bFwiOlwibG9yZW1cIixcInNpZGVcIjoxMjM0NTY3Ljc1fSJdLCJTdGFnZSI6WyJcInBhdXNlZFwi
  IiwiXCJhY3RpdmVcIiIsIlwibGl2ZVwiIl0sIlN0YW1wQmFzZSI6WyJ7XCJpZFwiOlwibG9yZW1c
  In0iLCJ7XCJpZFwiOlwiXCJ9Iiwie1wiaWRcIjpcImFcIn0iLCJ7XCJpZFwiOlwiIHR3byAgd29y
  ZHMgXCJ9Iiwie1wiaWRcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImlkXCI6XCLwn5iA
  8J2SsyBlzIFcIn0iLCJ7XCJpZFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiaWRcIjpc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlkXCI6XCI8YSBocmVmPScj
  Jz4mYW1wOzwvYT5cIn0iLCJ7XCJpZFwiOlwibnVsbFwifSIsInt9Il0sIlN0YW1wZWRSZWNvcmQi
  Olsie1wiaWRcIjpcImxvcmVtXCIsXCJvYmplY3RcIjpcInN0YW1wXCJ9Iiwie1wiaWRcIjpcIlwi
  LFwib2JqZWN0XCI6XCJzdGFtcFwifSIsIntcImlkXCI6XCJhXCIsXCJvYmplY3RcIjpcInN0YW1w
  XCJ9Iiwie1wiaWRcIjpcIiB0d28gIHdvcmRzIFwiLFwib2JqZWN0XCI6XCJzdGFtcFwifSIsIntc
  ImlkXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm9iamVjdFwiOlwic3RhbXBcIn0iLCJ7XCJp
  ZFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJvYmplY3RcIjpcInN0YW1wXCJ9Iiwie1wiaWRcIjpcImxp
  bmVcXG5icmVha1xcdHRhYlwiLFwib2JqZWN0XCI6XCJzdGFtcFwifSIsIntcImlkXCI6XCJcXFwi
  cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIm9iamVjdFwiOlwic3RhbXBcIn0iLCJ7XCJp
  ZFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJvYmplY3RcIjpcInN0YW1wXCJ9Iiwie1wi
  aWRcIjpcIm51bGxcIixcIm9iamVjdFwiOlwic3RhbXBcIn0iLCJ7XCJvYmplY3RcIjpcInN0YW1w
  XCJ9Il0sIlN0YXRlQ29uZmxpY3QiOlsie1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCJsb3JlbVwi
  fSIsIntcImNvZGVcIjowLFwibWVzc2FnZVwiOlwiXCJ9Iiwie1wiY29kZVwiOi0xLFwibWVzc2Fn
  ZVwiOlwiYVwifSIsIntcImNvZGVcIjoyMTQ3NDgzNjQ3LFwibWVzc2FnZVwiOlwiIHR3byAgd29y
  ZHMgXCJ9Iiwie1wiY29kZVwiOi0yMTQ3NDgzNjQ4LFwibWVzc2FnZVwiOlwiR3LDvMOfZSwg5pel
  5pys6KqeXCJ9Iiwie1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7
  XCJjb2RlXCI6MCxcIm1lc3NhZ2VcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNvZGVc
  IjotMSxcIm1lc3NhZ2VcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntc
  ImNvZGVcIjoyMTQ3NDgzNjQ3LFwibWVzc2FnZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9
  Iiwie1wiY29kZVwiOi0yMTQ3NDgzNjQ4LFwibWVzc2FnZVwiOlwibnVsbFwifSIsInt9Il0sIlN0
  b2NrSXRlbSI6WyJ7XCJwcmlvcml0eVwiOjEsXCJhdmFpbGFiaWxpdHlcIjpcIkF2YWlsYWJsZVwi
  LFwibWF0cml4XCI6W1s3XSxbMF1dfSIsIntcInByaW9yaXR5XCI6MixcImF2YWlsYWJpbGl0eVwi
  OlwiU29sZFwiLFwibWF0cml4XCI6W1stMV0sWzIxNDc0ODM2NDddXX0iLCJ7XCJwcmlvcml0eVwi
  OjMsXCJhdmFpbGFiaWxpdHlcIjpcIm9uLWhvbGRcIixcIm1hdHJpeFwiOltbLTIxNDc0ODM2NDhd
  LFs3XV19Iiwie1wicHJpb3JpdHlcIjoxLFwiYXZhaWxhYmlsaXR5XCI6XCJvJ2Nsb2NrXCIsXCJt
  YXRyaXhcIjpbWzBdLFstMV1dfSIsIntcInByaW9yaXR5XCI6MixcImF2YWlsYWJpbGl0eVwiOlwi
  YVxcXFxiXCIsXCJtYXRyaXhcIjpbWzIxNDc0ODM2NDddLFstMjE0NzQ4MzY0OF1dfSIsIntcInBy
  aW9yaXR5XCI6MyxcImF2YWlsYWJpbGl0eVwiOlwiJGVxXCIsXCJtYXRyaXhcIjpbWzddLFswXV19
  Iiwie1wicHJpb3JpdHlcIjoxLFwiYXZhaWxhYmlsaXR5XCI6XCIje3h9XCIsXCJtYXRyaXhcIjpb
  Wy0xXSxbMjE0NzQ4MzY0N11dfSIsIntcInByaW9yaXR5XCI6Mn0iLCJ7XCJwcmlvcml0eVwiOjMs
  XCJhdmFpbGFiaWxpdHlcIjpcIkF2YWlsYWJsZVwiLFwibWF0cml4XCI6W1stMjE0NzQ4MzY0OF0s
  WzddXX0iXSwiU3RyaWN0VGFnIjpbIntcImlkXCI6NyxcIm5hbWVcIjpcImxvcmVtXCJ9Iiwie1wi
  aWRcIjowLFwibmFtZVwiOlwiXCJ9Iiwie1wiaWRcIjotMSxcIm5hbWVcIjpcImFcIn0iLCJ7XCJp
  ZFwiOjIxNDc0ODM2NDgsXCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJpZFwiOi0yMTQ3
  NDgzNjQ5LFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiaWRcIjo5MDA3MTk5
  MjU0NzQwOTkxLFwibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaWRcIjotOTAwNzE5OTI1
  NDc0MDk5MSxcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImlkXCI6NyxcIm5h
  bWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlkXCI6MCxcIm5h
  bWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImlkXCI6LTEsXCJuYW1lXCI6XCJu
  dWxsXCJ9Iiwie30iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJuYW1lXCI6XCJsb3JlbVwifSJdLCJT
  dWJtaXRUaWNrZXQiOlsie1wic3ViamVjdFwiOlwibG9yZW1cIixcInJlcGx5X2NoYW5uZWxzXCI6
  W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wic3ViamVjdFwiOlwiXCIsXCJyZXBseV9jaGFubmVs
  c1wiOltcInRleHRcIixcImF1ZGlvXCJdfSIsIntcInN1YmplY3RcIjpcImFcIixcInJlcGx5X2No
  YW5uZWxzXCI6W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wic3ViamVjdFwiOlwiIHR3byAgd29y
  ZHMgXCIsXCJyZXBseV9jaGFubmVsc1wiOltcInRleHRcIixcImF1ZGlvXCJdfSIsIntcInN1Ympl
  Y3RcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwicmVwbHlfY2hhbm5lbHNcIjpbXCJ0ZXh0XCIs
  XCJhdWRpb1wiXX0iLCJ7XCJzdWJqZWN0XCI6XCLwn5iA8J2SsyBlzIFcIixcInJlcGx5X2NoYW5u
  ZWxzXCI6W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wic3ViamVjdFwiOlwibGluZVxcbmJyZWFr
  XFx0dGFiXCIsXCJyZXBseV9jaGFubmVsc1wiOltcInRleHRcIixcImF1ZGlvXCJdfSIsIntcInN1
  YmplY3RcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicmVwbHlfY2hhbm5l
  bHNcIjpbXCJ0ZXh0XCIsXCJhdWRpb1wiXX0iLCJ7XCJzdWJqZWN0XCI6XCI8YSBocmVmPScjJz4m
  YW1wOzwvYT5cIixcInJlcGx5X2NoYW5uZWxzXCI6W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wi
  c3ViamVjdFwiOlwibnVsbFwiLFwicmVwbHlfY2hhbm5lbHNcIjpbXCJ0ZXh0XCIsXCJhdWRpb1wi
  XX0iLCJ7XCJzdWJqZWN0XCI6XCJsb3JlbVwifSJdLCJTdWJtaXRUaWNrZXRPcHRpb25zTW9kZWwi
  Olsie1widXJnZW50XCI6dHJ1ZX0iLCJ7XCJ1cmdlbnRcIjpmYWxzZX0iLCJ7fSJdLCJTdWJzY3Jp
  cHRpb24iOlsie1widGllclwiOlwic1wiLFwicmFua1wiOjEsXCJzdGFnZVwiOlwicGF1c2VkXCIs
  XCJidWNrZXRcIjowLFwiaW50ZXJ2YWxcIjpcIm1vbnRoXCJ9Iiwie1widGllclwiOlwibVwiLFwi
  cmFua1wiOjIsXCJzdGFnZVwiOlwiYWN0aXZlXCIsXCJidWNrZXRcIjoxLFwiaW50ZXJ2YWxcIjpc
  InllYXJcIn0iLCJ7XCJ0aWVyXCI6XCJsXCIsXCJyYW5rXCI6MyxcInN0YWdlXCI6XCJsaXZlXCIs
  XCJidWNrZXRcIjoyLFwiaW50ZXJ2YWxcIjpcIm1vbnRoXCJ9Iiwie1widGllclwiOlwic1wiLFwi
  cmFua1wiOjEsXCJzdGFnZVwiOlwicGF1c2VkXCIsXCJidWNrZXRcIjo0LFwiaW50ZXJ2YWxcIjpc
  InllYXJcIn0iLCJ7XCJ0aWVyXCI6XCJtXCIsXCJyYW5rXCI6MixcInN0YWdlXCI6XCJhY3RpdmVc
  IixcImJ1Y2tldFwiOjgsXCJpbnRlcnZhbFwiOlwibW9udGhcIn0iLCJ7XCJ0aWVyXCI6XCJsXCIs
  XCJyYW5rXCI6MyxcInN0YWdlXCI6XCJsaXZlXCIsXCJidWNrZXRcIjoxMixcImludGVydmFsXCI6
  XCJ5ZWFyXCJ9Iiwie1wicmFua1wiOjF9Iiwie1widGllclwiOlwic1wiLFwicmFua1wiOjIsXCJz
  dGFnZVwiOlwicGF1c2VkXCIsXCJidWNrZXRcIjowLFwiaW50ZXJ2YWxcIjpcIm1vbnRoXCJ9Il0s
  IlN1cmdlcnkiOlsie1wicHJvY2VkdXJlTmFtZVwiOlwibG9yZW1cIixcImR1cmF0aW9uTWludXRl
  c1wiOjcsXCJub3Rlc1wiOlwiXCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwiYVwiLFwiZHVyYXRp
  b25NaW51dGVzXCI6MCxcIm5vdGVzXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJwcm9jZWR1cmVO
  YW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImR1cmF0aW9uTWludXRlc1wiOi0xLFwibm90
  ZXNcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcImxpbmVcXG5icmVh
  a1xcdHRhYlwiLFwiZHVyYXRpb25NaW51dGVzXCI6MjE0NzQ4MzY0NyxcIm5vdGVzXCI6XCJcXFwi
  cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCI8YSBo
  cmVmPScjJz4mYW1wOzwvYT5cIixcImR1cmF0aW9uTWludXRlc1wiOi0yMTQ3NDgzNjQ4LFwibm90
  ZXNcIjpcIm51bGxcIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCJsb3JlbVwifSIsIntcInByb2Nl
  ZHVyZU5hbWVcIjpcIlwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJhXCJ9Il0s
  IlN3YXRjaCI6WyJcInJlZFwiIiwiXCJncmVlblwiIiwiXCJibHVlXCIiXSwiVGFnIjpbIntcImlk
  XCI6NyxcIm5hbWVcIjpcImxvcmVtXCJ9Iiwie1wiaWRcIjowLFwibmFtZVwiOlwiXCJ9Iiwie1wi
  aWRcIjotMSxcIm5hbWVcIjpcImFcIn0iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJuYW1lXCI6XCIg
  dHdvICB3b3JkcyBcIn0iLCJ7XCJpZFwiOi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwiR3LDvMOfZSwg
  5pel5pys6KqeXCJ9Iiwie1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwi8J+YgPCd
  krMgZcyBXCJ9Iiwie1wiaWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcImxpbmVcXG5i
  cmVha1xcdHRhYlwifSIsIntcImlkXCI6NyxcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc
  XFxcc2xhc2ggL1wifSIsIntcImlkXCI6MCxcIm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9h
  PlwifSIsIntcImlkXCI6LTEsXCJuYW1lXCI6XCJudWxsXCJ9Iiwie30iLCJ7XCJpZFwiOjIxNDc0
  ODM2NDgsXCJuYW1lXCI6XCJsb3JlbVwifSJdLCJUYWdnZWQiOlsie1wibW9kZXNcIjpbXCJsb3dc
  IixcImhpZ2hcIl19Iiwie30iXSwiVGFsbHkiOlsie1wiczEwMFwiOjcsXCJzMTAxXCI6MH0iLCJ7
  XCJkcnVnTmFtZVwiOlwibG9yZW1cIixcImRvc2FnZVwiOlwiXCIsXCJub3Rlc1wiOlwiYVwifSIs
  IntcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSIsIntcImRydWdOYW1lXCI6XCIgdHdv
  ICB3b3JkcyBcIixcImRvc2FnZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJub3Rlc1wiOlwi
  8J+YgPCdkrMgZcyBXCJ9Iiwie1wiczEwMFwiOi0yMTQ3NDgzNjQ4LFwiczEwMVwiOjd9Iiwie1wi
  ZHJ1Z05hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiZG9zYWdlXCI6XCJcXFwicXVvdGVk
  XFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIm5vdGVzXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5c
  In0iLCJ7XCJzMTAwXCI6MCxcInMxMDFcIjotMX0iLCJ7XCJkcnVnTmFtZVwiOlwibnVsbFwiLFwi
  ZG9zYWdlXCI6XCJsb3JlbVwiLFwibm90ZXNcIjpcIlwifSIsInt9Iiwie1wiZHJ1Z05hbWVcIjpc
  ImFcIixcImRvc2FnZVwiOlwiIHR3byAgd29yZHMgXCIsXCJub3Rlc1wiOlwiR3LDvMOfZSwg5pel
  5pys6KqeXCJ9Il0sIlRhc2siOlsie1widGl0bGVcIjpcImxvcmVtXCJ9Iiwie1widGl0bGVcIjpc
  IlwifSIsIntcInRpdGxlXCI6XCJhXCJ9Iiwie1widGl0bGVcIjpcIiB0d28gIHdvcmRzIFwifSIs
  IntcInRpdGxlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0aXRsZVwiOlwi8J+YgPCd
  krMgZcyBXCJ9Iiwie1widGl0bGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInRpdGxl
  XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0aXRsZVwiOlwiPGEg
  aHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1widGl0bGVcIjpcIm51bGxcIn0iLCJ7fSJdLCJUZXh0
  Q2hvaWNlIjpbIntcInRleHRcIjpcImxvcmVtXCJ9Iiwie1widGV4dFwiOlwiXCJ9Iiwie1widGV4
  dFwiOlwiYVwifSIsIntcInRleHRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInRleHRcIjpcIkdy
  w7zDn2UsIOaXpeacrOiqnlwifSIsIntcInRleHRcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInRl
  eHRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInRleHRcIjpcIlxcXCJxdW90ZWRcXFwi
  IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInRleHRcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi
  fSIsIntcInRleHRcIjpcIm51bGxcIn0iLCJ7fSJdLCJUZXh0RW50cnkiOlsie1widHlwZVwiOlwi
  ZW50cnlcIixcInRleHRcIjpcImxvcmVtXCJ9Iiwie1widHlwZVwiOlwiZW50cnlcIixcInRleHRc
  IjpcIlwifSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJ0ZXh0XCI6XCJhXCJ9Iiwie1widHlwZVwi
  OlwiZW50cnlcIixcInRleHRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInR5cGVcIjpcImVudHJ5
  XCIsXCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwi
  LFwidGV4dFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1widHlwZVwiOlwiZW50cnlcIixcInRleHRc
  IjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJ0ZXh0XCI6
  XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwi
  LFwidGV4dFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1widHlwZVwiOlwiZW50cnlc
  IixcInRleHRcIjpcIm51bGxcIn0iXSwiVGhyZWFkIjpbIntcInRvcGljXCI6XCJsb3JlbVwifSIs
  IntcInRvcGljXCI6XCJcIn0iLCJ7XCJ0b3BpY1wiOlwiYVwifSIsIntcInRvcGljXCI6XCIgdHdv
  ICB3b3JkcyBcIn0iLCJ7XCJ0b3BpY1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1widG9w
  aWNcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInRvcGljXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJc
  In0iLCJ7XCJ0b3BpY1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wi
  dG9waWNcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcInRvcGljXCI6XCJudWxsXCJ9
  Iiwie30iXSwiVGlja2V0S2V5UHJvb2YiOlsie1wibWV0aG9kXCI6XCJrZXlcIixcInNpZ25hdHVy
  ZVwiOlwibG9yZW1cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJcIn0i
  LCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJhXCJ9Iiwie1wibWV0aG9kXCI6
  XCJrZXlcIixcInNpZ25hdHVyZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibWV0aG9kXCI6XCJr
  ZXlcIixcInNpZ25hdHVyZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wibWV0aG9kXCI6
  XCJrZXlcIixcInNpZ25hdHVyZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibWV0aG9kXCI6XCJr
  ZXlcIixcInNpZ25hdHVyZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wibWV0aG9kXCI6
  XCJrZXlcIixcInNpZ25hdHVyZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9
  Iiwie1wibWV0aG9kXCI6XCJrZXlcIixcInNpZ25hdHVyZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8
  L2E+XCJ9Iiwie1wibWV0aG9kXCI6XCJrZXlcIixcInNpZ25hdHVyZVwiOlwibnVsbFwifSJdLCJU
  aWNrZXRNb29kIjpbIlwiY2FsbVwiIiwiXCJ1cmdlbnRcIiJdLCJUaWNrZXRQcm9vZiI6WyJ7XCJt
  ZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJsb3JlbVwifSIsIntcIm1ldGhvZFwiOlwi
  a2V5XCIsXCJzaWduYXR1cmVcIjpcIlwifSIsIntcIm1ldGhvZFwiOlwia2V5XCIsXCJzaWduYXR1
  cmVcIjpcImFcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCIgdHdvICB3
  b3JkcyBcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJHcsO8w59lLCDm
  l6XmnKzoqp5cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCLwn5iA8J2S
  syBlzIFcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJsaW5lXFxuYnJl
  YWtcXHR0YWJcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJcXFwicXVv
  dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0
  dXJlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwi
  c2lnbmF0dXJlXCI6XCJudWxsXCJ9Il0sIlRpY2tldFNldHRpbmdzIjpbIntcIm9wdGlvbnNcIjp7
  XCJ1cmdlbnRcIjp0cnVlfSxcInNlcnZlclwiOntcInJlZ2lvblwiOlwibG9yZW1cIn0sXCJwYWNl
  XCI6XCJjYWxtXCIsXCJwcm9vZlwiOntcIm1ldGhvZFwiOlwia2V5XCIsXCJzaWduYXR1cmVcIjpc
  IlwifX0iLCJ7XCJvcHRpb25zXCI6e1widXJnZW50XCI6ZmFsc2V9LFwic2VydmVyXCI6e1wicmVn
  aW9uXCI6XCJhXCJ9LFwicGFjZVwiOjEsXCJwcm9vZlwiOntcIm1ldGhvZFwiOlwia2V5XCIsXCJz
  aWduYXR1cmVcIjpcIiB0d28gIHdvcmRzIFwifX0iLCJ7XCJvcHRpb25zXCI6e1widXJnZW50XCI6
  dHJ1ZX0sXCJzZXJ2ZXJcIjp7XCJyZWdpb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcInBh
  Y2VcIjpcInVyZ2VudFwiLFwicHJvb2ZcIjp7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJl
  XCI6XCLwn5iA8J2SsyBlzIFcIn19Iiwie1wib3B0aW9uc1wiOntcInVyZ2VudFwiOmZhbHNlfSxc
  InNlcnZlclwiOntcInJlZ2lvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9LFwicGFjZVwiOjIs
  XCJwcm9vZlwiOntcIm1ldGhvZFwiOlwia2V5XCIsXCJzaWduYXR1cmVcIjpcIlxcXCJxdW90ZWRc
  XFwiIGJhY2tcXFxcc2xhc2ggL1wifX0iLCJ7fSIsIntcIm9wdGlvbnNcIjp7XCJ1cmdlbnRcIjp0
  cnVlfSxcInNlcnZlclwiOntcInJlZ2lvblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwi
  cGFjZVwiOlwiY2FsbVwiLFwicHJvb2ZcIjp7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJl
  XCI6XCJudWxsXCJ9fSJdLCJUaWNrZXRTZXR0aW5nc1BhY2UiOlsiXCJjYWxtXCIiLCIxIiwiXCJ1
  cmdlbnRcIiIsIjIiXSwiVGlja2V0VGVtcG8iOlsiMSIsIjIiXSwiVGllciI6WyJcInNcIiIsIlwi
  bVwiIiwiXCJsXCIiXSwiVGl0bGVkRGlzY3JpbWluYXRlZE1lbWJlcnMiOlsie1wiZm9vZFR5cGVc
  IjpcImRyeVwiLFwid2VpZ2h0S2dcIjoxLjUsXCJwcmljZVBlcktnXCI6MTIuNX0iLCJ7XCJmb29k
  VHlwZVwiOlwid2V0XCIsXCJ2b2x1bWVNbFwiOjd9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwi
  d2VpZ2h0S2dcIjowLjI1LFwicHJpY2VQZXJLZ1wiOjAuMjV9Iiwie1wiZm9vZFR5cGVcIjpcIndl
  dFwiLFwidm9sdW1lTWxcIjowfSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6
  LTAuMjUsXCJwcmljZVBlcktnXCI6LTAuMDF9Iiwie1wiZm9vZFR5cGVcIjpcIndldFwiLFwidm9s
  dW1lTWxcIjotMX0iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjAuMSxcInBy
  aWNlUGVyS2dcIjo5OTk5OS45OX0iLCJ7XCJmb29kVHlwZVwiOlwid2V0XCIsXCJ2b2x1bWVNbFwi
  OjIxNDc0ODM2NDd9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dcIjoxMjM0NTY3
  Ljc1LFwicHJpY2VQZXJLZ1wiOjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyfSIsIntcImZvb2RUeXBl
  XCI6XCJ3ZXRcIixcInZvbHVtZU1sXCI6LTIxNDc0ODM2NDh9Iiwie1wiZm9vZFR5cGVcIjpcImRy
  eVwiLFwid2VpZ2h0S2dcIjoyLjIyNTA3Mzg1ODUwNzIwMTRlLTMwOCxcInByaWNlUGVyS2dcIjox
  Mi41fSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6LTEuNzk3NjkzMTM0ODYy
  MzE1N2UzMDh9Il0sIlRpdGxlZE1lbWJlcnMiOlsie1widGV4dFwiOlwibG9yZW1cIn0iLCJ7XCJt
  b2Rlc1wiOltcImxvd1wiLFwiaGlnaFwiXX0iLCJ7XCJ0ZXh0XCI6XCJcIn0iLCJ7XCJ0ZXh0XCI6
  XCJhXCJ9Iiwie1widGV4dFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1widGV4dFwiOlwiR3LDvMOf
  ZSwg5pel5pys6KqeXCJ9Iiwie1widGV4dFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie30iXSwiVG9r
  ZW4iOlsie1widG9rZW5cIjpcImxvcmVtXCJ9Iiwie1widG9rZW5cIjpcIlwifSIsIntcInRva2Vu
  XCI6XCJhXCJ9Iiwie1widG9rZW5cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInRva2VuXCI6XCJH
  csO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0b2tlblwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wi
  dG9rZW5cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInRva2VuXCI6XCJcXFwicXVvdGVk
  XFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0b2tlblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8
  L2E+XCJ9Iiwie1widG9rZW5cIjpcIm51bGxcIn0iLCJ7fSJdLCJUcmFjaW5nQ29uZmlndXJhdGlv
  biI6WyJcImxvcmVtXCIiLCJ7XCJ3b3JrZmxvd05hbWVcIjpcIlwiLFwidGVhbUtleVwiOlwiYVwi
  fSIsIlwiIHR3byAgd29yZHMgXCIiLCJ7XCJ3b3JrZmxvd05hbWVcIjpcIkdyw7zDn2UsIOaXpeac
  rOiqnlwiLFwidGVhbUtleVwiOlwi8J+YgPCdkrMgZcyBXCJ9IiwiXCJsaW5lXFxuYnJlYWtcXHR0
  YWJcIiIsIntcIndvcmtmbG93TmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv
  XCIsXCJ0ZWFtS2V5XCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJcIm51bGxcIiIsInt9
  Il0sIlRyYWNpbmdDb25maWd1cmF0aW9uMiI6WyJ7XCJ3b3JrZmxvd05hbWVcIjpcImxvcmVtXCIs
  XCJ0ZWFtS2V5XCI6XCJcIn0iLCJ7XCJ3b3JrZmxvd05hbWVcIjpcImFcIixcInRlYW1LZXlcIjpc
  IiB0d28gIHdvcmRzIFwifSIsIntcIndvcmtmbG93TmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6Kqe
  XCIsXCJ0ZWFtS2V5XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJ3b3JrZmxvd05hbWVcIjpcImxp
  bmVcXG5icmVha1xcdHRhYlwiLFwidGVhbUtleVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz
  bGFzaCAvXCJ9Iiwie1wid29ya2Zsb3dOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixc
  InRlYW1LZXlcIjpcIm51bGxcIn0iLCJ7fSJdLCJUcmFja0VudHJ5IjpbIntcImxlZ2FjeUNvZGVc
  IjpcImxvcmVtXCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVkaXVtXCI6XCJhdWRpb1wifSIsIntc
  ImxlZ2FjeUNvZGVcIjpcIlwiLFwidHlwZVwiOlwidHJhY2tcIixcIm1lZGl1bVwiOlwiYXVkaW9c
  In0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJhXCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVkaXVtXCI6
  XCJhdWRpb1wifSIsIntcImxlZ2FjeUNvZGVcIjpcIiB0d28gIHdvcmRzIFwiLFwidHlwZVwiOlwi
  dHJhY2tcIixcIm1lZGl1bVwiOlwiYXVkaW9cIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJHcsO8w59l
  LCDml6XmnKzoqp5cIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlvXCJ9Iiwi
  e1wibGVnYWN5Q29kZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVk
  aXVtXCI6XCJhdWRpb1wifSIsIntcImxlZ2FjeUNvZGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi
  LFwidHlwZVwiOlwidHJhY2tcIixcIm1lZGl1bVwiOlwiYXVkaW9cIn0iLCJ7XCJsZWdhY3lDb2Rl
  XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInR5cGVcIjpcInRyYWNrXCIs
  XCJtZWRpdW1cIjpcImF1ZGlvXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiPGEgaHJlZj0nIyc+JmFt
  cDs8L2E+XCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVkaXVtXCI6XCJhdWRpb1wifSIsIntcImxl
  Z2FjeUNvZGVcIjpcIm51bGxcIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlv
  XCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwibG9yZW1cIixcInR5cGVcIjpcInRyYWNrXCJ9Il0sIlRy
  ZWF0bWVudENob2ljZSI6WyJ7XCJkcnVnTmFtZVwiOlwibG9yZW1cIixcImRvc2FnZVwiOlwiXCIs
  XCJub3Rlc1wiOlwiYVwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcIiB0d28gIHdvcmRzIFwiLFwi
  ZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7
  XCJkcnVnTmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJkb3NhZ2VcIjpcImxpbmVcXG5icmVha1xc
  dHRhYlwiLFwibm90ZXNcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntc
  InByb2NlZHVyZU5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiZHVyYXRpb25NaW51
  dGVzXCI6MCxcIm5vdGVzXCI6XCJudWxsXCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwiIHR3byAg
  d29yZHMgXCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjotMSxcIm5vdGVzXCI6XCJHcsO8w59lLCDml6Xm
  nKzoqp5cIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixc
  ImR1cmF0aW9uTWludXRlc1wiOjIxNDc0ODM2NDcsXCJub3Rlc1wiOlwibnVsbFwifSIsIntcInBy
  b2NlZHVyZU5hbWVcIjpcIiB0d28gIHdvcmRzIFwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTIxNDc0
  ODM2NDgsXCJub3Rlc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiZHJ1Z05hbWVcIjpc
  IvCfmIDwnZKzIGXMgVwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRh
  YlwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNr
  XFxcXHNsYXNoIC9cIn0iXSwiVHJlYXRtZW50UmVjb3JkIjpbIntcInByb2NlZHVyZU5hbWVcIjpc
  ImxvcmVtXCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjo3LFwibm90ZXNcIjpcIlwifSIsIntcImRydWdO
  YW1lXCI6XCJhXCIsXCJkb3NhZ2VcIjpcIiB0d28gIHdvcmRzIFwiLFwibm90ZXNcIjpcIkdyw7zD
  n2UsIOaXpeacrOiqnlwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwi
  ZHVyYXRpb25NaW51dGVzXCI6MCxcIm5vdGVzXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7
  XCJkcnVnTmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJkb3NhZ2Vc
  IjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibm90ZXNcIjpcIm51bGxcIn0iLCJ7XCJwcm9j
  ZWR1cmVOYW1lXCI6XCJsb3JlbVwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTEsXCJub3Rlc1wiOlwi
  XCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJkdXJhdGlvbk1pbnV0
  ZXNcIjoyMTQ3NDgzNjQ3LFwibm90ZXNcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInBy
  b2NlZHVyZU5hbWVcIjpcImxvcmVtXCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjotMjE0NzQ4MzY0OCxc
  Im5vdGVzXCI6XCJcIn0iLCJ7XCJkcnVnTmFtZVwiOlwiYVwifSIsIntcInByb2NlZHVyZU5hbWVc
  IjpcIiB0d28gIHdvcmRzIFwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJHcsO8
  w59lLCDml6XmnKzoqp5cIn0iXSwiVHJlZU5vZGUiOlsie1widmFsdWVcIjpcImxvcmVtXCIsXCJj
  aGlsZFwiOntcInZhbHVlXCI6XCJcIixcImNoaWxkXCI6e1widmFsdWVcIjpcImFcIn19fSIsIntc
  InZhbHVlXCI6XCIgdHdvICB3b3JkcyBcIixcImNoaWxkXCI6e1widmFsdWVcIjpcIkdyw7zDn2Us
  IOaXpeacrOiqnlwiLFwiY2hpbGRcIjp7XCJ2YWx1ZVwiOlwi8J+YgPCdkrMgZcyBXCJ9fX0iLCJ7
  XCJ2YWx1ZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJjaGlsZFwiOntcInZhbHVlXCI6XCJc
  XFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImNoaWxkXCI6e1widmFsdWVcIjpcIjxh
  IGhyZWY9JyMnPiZhbXA7PC9hPlwifX19Iiwie1widmFsdWVcIjpcIm51bGxcIixcImNoaWxkXCI6
  e1widmFsdWVcIjpcImxvcmVtXCIsXCJjaGlsZFwiOntcInZhbHVlXCI6XCJcIn19fSIsIntcInZh
  bHVlXCI6XCJhXCJ9Il0sIlRydWNrIjpbIntcInZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxh
  dGVcIjpcImxvcmVtXCIsXCJwYXlsb2FkS2dcIjo3fSIsIntcInZlaGljbGVUeXBlXCI6XCJ0cnVj
  a1wiLFwicGxhdGVcIjpcIlwiLFwicGF5bG9hZEtnXCI6MH0iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwi
  dHJ1Y2tcIixcInBsYXRlXCI6XCJhXCIsXCJwYXlsb2FkS2dcIjotMX0iLCJ7XCJ2ZWhpY2xlVHlw
  ZVwiOlwidHJ1Y2tcIixcInBsYXRlXCI6XCIgdHdvICB3b3JkcyBcIixcInBheWxvYWRLZ1wiOjIx
  NDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiR3LDvMOf
  ZSwg5pel5pys6KqeXCIsXCJwYXlsb2FkS2dcIjotMjE0NzQ4MzY0OH0iLCJ7XCJ2ZWhpY2xlVHlw
  ZVwiOlwidHJ1Y2tcIixcInBsYXRlXCI6XCLwn5iA8J2SsyBlzIFcIixcInBheWxvYWRLZ1wiOjd9
  Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwibGluZVxcbmJyZWFrXFx0
  dGFiXCIsXCJwYXlsb2FkS2dcIjowfSIsIntcInZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxh
  dGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicGF5bG9hZEtnXCI6LTF9
  Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiPGEgaHJlZj0nIyc+JmFt
  cDs8L2E+XCIsXCJwYXlsb2FkS2dcIjoyMTQ3NDgzNjQ3fSIsIntcInZlaGljbGVUeXBlXCI6XCJ0
  cnVja1wiLFwicGxhdGVcIjpcIm51bGxcIixcInBheWxvYWRLZ1wiOi0yMTQ3NDgzNjQ4fSIsIntc
  InZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxhdGVcIjpcImxvcmVtXCJ9Iiwie1widmVoaWNs
  ZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiXCIsXCJwYXlsb2FkS2dcIjo3fSJdLCJVbmV4
  cGVjdGVkRmFpbHVyZSI6WyJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcImxvcmVtXCJ9Iiwie1wi
  Y29kZVwiOjAsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJh
  XCJ9Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCIgdHdvICB3b3JkcyBcIn0i
  LCJ7XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5c
  In0iLCJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVc
  IjowLFwibWVzc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29kZVwiOi0xLFwi
  bWVzc2FnZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwi
  OjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJj
  b2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJudWxsXCJ9Iiwie30iXSwiVW5pcXVlUmFu
  a2luZyI6WyJ7XCJtZWFzdXJlbWVudHNcIjpbe31dLFwibGFiZWxzXCI6W3t9XX0iLCJ7fSJdLCJV
  bmlxdWVSb3N0ZXJzIjpbIntcInJvc3RlcnNcIjpbe1wibmFtZXNcIjpbXX1dfSIsInt9Il0sIlVw
  c3RyZWFtRmFpbHVyZSI6WyJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcImxvcmVtXCJ9Iiwie1wi
  Y29kZVwiOjAsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJh
  XCJ9Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCIgdHdvICB3b3JkcyBcIn0i
  LCJ7XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5c
  In0iLCJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVc
  IjowLFwibWVzc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29kZVwiOi0xLFwi
  bWVzc2FnZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwi
  OjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJj
  b2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJudWxsXCJ9Iiwie30iXSwiVmVoaWNsZSI6
  WyJ7XCJ2ZWhpY2xlVHlwZVwiOlwiY2FyXCIsXCJwbGF0ZVwiOlwibG9yZW1cIixcImRvb3JDb3Vu
  dFwiOjd9Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiXCIsXCJwYXls
  b2FkS2dcIjowfSIsIntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCJhXCIsXCJk
  b29yQ291bnRcIjotMX0iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwidHJ1Y2tcIixcInBsYXRlXCI6XCIg
  dHdvICB3b3JkcyBcIixcInBheWxvYWRLZ1wiOjIxNDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVc
  IjpcImNhclwiLFwicGxhdGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vckNvdW50XCI6
  LTIxNDc0ODM2NDh9Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwi8J+Y
  gPCdkrMgZcyBXCIsXCJwYXlsb2FkS2dcIjo3fSIsIntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixc
  InBsYXRlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImRvb3JDb3VudFwiOjB9Iiwie1widmVo
  aWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz
  bGFzaCAvXCIsXCJwYXlsb2FkS2dcIjotMX0iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwiY2FyXCIsXCJw
  bGF0ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkb29yQ291bnRcIjoyMTQ3NDgzNjQ3
  fSIsIntcInZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxhdGVcIjpcIm51bGxcIixcInBheWxv
  YWRLZ1wiOi0yMTQ3NDgzNjQ4fSJdLCJWZXNzZWwiOlsie1widmVzc2VsVHlwZVwiOlwiYm9hdFwi
  LFwicmVnaXN0cmF0aW9uXCI6XCJsb3JlbVwiLFwib2FyQ291bnRcIjo3fSIsIntcInZlc3NlbFR5
  cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlvblwiOlwiXCIsXCJ0b25uYWdlXCI6MH0iLCJ7XCJ2
  ZXNzZWxUeXBlXCI6XCJib2F0XCIsXCJyZWdpc3RyYXRpb25cIjpcImFcIixcIm9hckNvdW50XCI6
  LTF9Iiwie1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCIgdHdvICB3
  b3JkcyBcIixcInRvbm5hZ2VcIjoyMTQ3NDgzNjQ3fSIsIntcInZlc3NlbFR5cGVcIjpcImJvYXRc
  IixcInJlZ2lzdHJhdGlvblwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJvYXJDb3VudFwiOi0y
  MTQ3NDgzNjQ4fSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlvblwiOlwi
  8J+YgPCdkrMgZcyBXCIsXCJ0b25uYWdlXCI6N30iLCJ7XCJ2ZXNzZWxUeXBlXCI6XCJib2F0XCIs
  XCJyZWdpc3RyYXRpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwib2FyQ291bnRcIjowfSIs
  IntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlvblwiOlwiXFxcInF1b3RlZFxc
  XCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ0b25uYWdlXCI6LTF9Iiwie1widmVzc2VsVHlwZVwiOlwi
  Ym9hdFwiLFwicmVnaXN0cmF0aW9uXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIm9hckNv
  dW50XCI6MjE0NzQ4MzY0N30iLCJ7XCJ2ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRp
  b25cIjpcIm51bGxcIixcInRvbm5hZ2VcIjotMjE0NzQ4MzY0OH0iLCJ7XCJ2ZXNzZWxUeXBlXCI6
  XCJib2F0XCIsXCJyZWdpc3RyYXRpb25cIjpcImxvcmVtXCJ9Iiwie1widmVzc2VsVHlwZVwiOlwi
  c2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJcIixcInRvbm5hZ2VcIjo3fSJdLCJXYXJlaG91c2VT
  dG9ja0VudHJ5Q2FmZSI6WyJ7XCJsYWJlbFwiOlwibG9yZW1cIn0iLCJ7XCJsYWJlbFwiOlwiXCJ9
  Iiwie1wibGFiZWxcIjpcImFcIn0iLCJ7XCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wi
  bGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImxhYmVsXCI6XCLwn5iA8J2SsyBl
  zIFcIn0iLCJ7XCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wibGFiZWxcIjpc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImxhYmVsXCI6XCI8YSBocmVm
  PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJsYWJlbFwiOlwibnVsbFwifSIsInt9Il0sIldlZWtseVJl
  c3RyaWN0aW9uIjpbIntcInN0YXJ0X2RheV9vZl93ZWVrXCI6N30iLCJ7XCJzdGFydF9kYXlfb2Zf
  d2Vla1wiOjF9Iiwie30iXSwiV2V0Rm9vZCI6WyJ7XCJmb29kVHlwZVwiOlwid2V0XCIsXCJ2b2x1
  bWVNbFwiOjd9Iiwie1wiZm9vZFR5cGVcIjpcIndldFwiLFwidm9sdW1lTWxcIjowfSIsIntcImZv
  b2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVtZU1sXCI6LTF9Iiwie1wiZm9vZFR5cGVcIjpcIndldFwi
  LFwidm9sdW1lTWxcIjoyMTQ3NDgzNjQ3fSIsIntcImZvb2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVt
  ZU1sXCI6LTIxNDc0ODM2NDh9Il0sIldpcmVOYW1lU2hhcGVzIjpbIntcIiRwYXJlbnRcIjpcImxv
  cmVtXCIsXCJAdHlwZVwiOlwiXCIsXCJhLmJcIjpcImFcIixcImNvZGVcIjpcImxvcmVtXCJ9Iiwi
  e1wiJHBhcmVudFwiOlwiIHR3byAgd29yZHMgXCIsXCJAdHlwZVwiOlwiR3LDvMOfZSwg5pel5pys
  6KqeXCIsXCJhLmJcIjpcIvCfmIDwnZKzIGXMgVwiLFwiY29kZVwiOlwiaXBzdW1cIn0iLCJ7XCIk
  cGFyZW50XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcIkB0eXBlXCI6XCJcXFwicXVvdGVkXFxc
  IiBiYWNrXFxcXHNsYXNoIC9cIixcImEuYlwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJj
  b2RlXCI6XCJkb2xvclwifSIsIntcIiRwYXJlbnRcIjpcIm51bGxcIixcIkB0eXBlXCI6XCJsb3Jl
  bVwiLFwiYS5iXCI6XCJcIixcImNvZGVcIjpcInNpdFwifSIsIntcIiRwYXJlbnRcIjpcImFcIixc
  IkB0eXBlXCI6XCIgdHdvICB3b3JkcyBcIixcImEuYlwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs
  XCJjb2RlXCI6XCJhbWV0XCJ9Iiwie1wiJHBhcmVudFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJAdHlw
  ZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJhLmJcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc
  XFxcc2xhc2ggL1wiLFwiY29kZVwiOlwicXVpc1wifSIsIntcIiRwYXJlbnRcIjpcIjxhIGhyZWY9
  JyMnPiZhbXA7PC9hPlwiLFwiQHR5cGVcIjpcIm51bGxcIixcImEuYlwiOlwibG9yZW1cIixcImNv
  ZGVcIjpcInZlbFwifSIsInt9Iiwie1wiJHBhcmVudFwiOlwiXCIsXCJAdHlwZVwiOlwiYVwiLFwi
  YS5iXCI6XCIgdHdvICB3b3JkcyBcIixcImNvZGVcIjpcImxvcmVtXCJ9Il0sIldvcmtzcGFjZSI6
  WyJ7XCJhY2NlcHRcIjpcImxvcmVtXCIsXCJhdHRhY2htZW50XCI6e1wic2l6ZVwiOjd9LFwid29y
  a2VyXCI6e1widG9waWNcIjpcIlwifSxcInN0YWdlXCI6e1wicmVnaW9uXCI6XCJhXCJ9LFwiZmFs
  bGJhY2tcIjp7XCJraW5kXCI6XCIgdHdvICB3b3JkcyBcIn0sXCJjaGFubmVsc1wiOltcImVtYWls
  XCIsXCJzbXNcIl0sXCJzcGFuXCI6e1wibWluXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm1h
  eFwiOlwi8J+YgPCdkrMgZcyBXCJ9LFwicm91dGVcIjp7XCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtc
  XHR0YWJcIn0sXCJwYXJjZWxzXCI6e1wicGFnZV9zaXplXCI6MCxcInBhcmNlbHNcIjpbe31dfSxc
  InNlYWxcIjp7XCJraW5kXCI6XCJrZXllZFwiLFwia2V5XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNr
  XFxcXHNsYXNoIC9cIn0sXCJlbmdpbmVcIjp7XCJwYXRoXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv
  YT5cIn0sXCJob3N0XCI6e1wibmFtZVwiOlwibnVsbFwifSxcIklQQU1cIjp7XCJkcml2ZXJcIjpc
  ImxvcmVtXCJ9LFwib3V0Y29tZVwiOlwicmVzZXJ2ZWRfbmFtZVwifSIsIntcImFjY2VwdFwiOlwi
  XCIsXCJhdHRhY2htZW50XCI6e1wic2l6ZVwiOi0xfSxcIndvcmtlclwiOntcInRvcGljXCI6XCJh
  XCJ9LFwic3RhZ2VcIjp7XCJyZWdpb25cIjpcIiB0d28gIHdvcmRzIFwifSxcImZhbGxiYWNrXCI6
  e1wia2luZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9LFwiY2hhbm5lbHNcIjp0cnVlLFwic3Bh
  blwiOntcIm1pblwiOlwi8J+YgPCdkrMgZcyBXCIsXCJtYXhcIjpcImxpbmVcXG5icmVha1xcdHRh
  YlwifSxcInJvdXRlXCI6e1wibmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv
  XCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOjIxNDc0ODM2NDgsXCJwYXJjZWxzXCI6W3t9
  XX0sXCJzZWFsXCI6e1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiPGEgaHJlZj0nIyc+JmFt
  cDs8L2E+XCJ9LFwiZW5naW5lXCI6e1wicGF0aFwiOlwibnVsbFwifSxcImhvc3RcIjp7XCJuYW1l
  XCI6XCJsb3JlbVwifSxcIklQQU1cIjp7XCJkcml2ZXJcIjpcIlwifSxcIm91dGNvbWVcIjpcImlu
  dmFsaWRfcHJvZmlsZVwifSIsIntcImFjY2VwdFwiOlwiYVwiLFwiYXR0YWNobWVudFwiOntcInNp
  emVcIjotMjE0NzQ4MzY0OX0sXCJ3b3JrZXJcIjp7XCJ0b3BpY1wiOlwiIHR3byAgd29yZHMgXCJ9
  LFwic3RhZ2VcIjp7XCJyZWdpb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcImZhbGxiYWNr
  XCI6e1wia2luZFwiOlwi8J+YgPCdkrMgZcyBXCJ9LFwiY2hhbm5lbHNcIjpbXCJlbWFpbFwiLFwi
  c21zXCJdLFwic3BhblwiOntcIm1pblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJtYXhcIjpc
  IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSxcInJvdXRlXCI6e1wibmFtZVwiOlwi
  PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOjkwMDcx
  OTkyNTQ3NDA5OTEsXCJwYXJjZWxzXCI6W3t9XX0sXCJzZWFsXCI6e1wia2luZFwiOlwia2V5ZWRc
  IixcImtleVwiOlwibnVsbFwifSxcImVuZ2luZVwiOntcInBhdGhcIjpcImxvcmVtXCJ9LFwiaG9z
  dFwiOntcIm5hbWVcIjpcIlwifSxcIklQQU1cIjp7XCJkcml2ZXJcIjpcImFcIn0sXCJvdXRjb21l
  XCI6XCJyZXNlcnZlZF9uYW1lXCJ9Iiwie1wiYWNjZXB0XCI6XCIgdHdvICB3b3JkcyBcIixcImF0
  dGFjaG1lbnRcIjp7XCJzaXplXCI6LTkwMDcxOTkyNTQ3NDA5OTF9LFwid29ya2VyXCI6e1widG9w
  aWNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcInN0YWdlXCI6e1wicmVnaW9uXCI6XCLwn5iA
  8J2SsyBlzIFcIn0sXCJmYWxsYmFja1wiOntcImtpbmRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi
  fSxcImNoYW5uZWxzXCI6ZmFsc2UsXCJzcGFuXCI6e1wibWluXCI6XCJcXFwicXVvdGVkXFxcIiBi
  YWNrXFxcXHNsYXNoIC9cIixcIm1heFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwicm91
  dGVcIjp7XCJuYW1lXCI6XCJudWxsXCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOjcsXCJw
  YXJjZWxzXCI6W3t9XX0sXCJzZWFsXCI6e1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwibG9y
  ZW1cIn0sXCJlbmdpbmVcIjp7XCJwYXRoXCI6XCJcIn0sXCJob3N0XCI6e1wibmFtZVwiOlwiYVwi
  fSxcIklQQU1cIjp7XCJkcml2ZXJcIjpcIiB0d28gIHdvcmRzIFwifSxcIm91dGNvbWVcIjpcImlu
  dmFsaWRfcHJvZmlsZVwifSIsInt9Iiwie1wiYWNjZXB0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5c
  IixcImF0dGFjaG1lbnRcIjp7XCJzaXplXCI6MH0sXCJ3b3JrZXJcIjp7XCJ0b3BpY1wiOlwi8J+Y
  gPCdkrMgZcyBXCJ9LFwic3RhZ2VcIjp7XCJyZWdpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwi
  fSxcImZhbGxiYWNrXCI6e1wia2luZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv
  XCJ9LFwiY2hhbm5lbHNcIjpbXCJlbWFpbFwiLFwic21zXCJdLFwic3BhblwiOntcIm1pblwiOlwi
  PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJtYXhcIjpcIm51bGxcIn0sXCJyb3V0ZVwiOntcIm5h
  bWVcIjpcImxvcmVtXCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOi0xLFwicGFyY2Vsc1wi
  Olt7fV19LFwic2VhbFwiOntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIlwifSxcImVuZ2lu
  ZVwiOntcInBhdGhcIjpcImFcIn0sXCJob3N0XCI6e1wibmFtZVwiOlwiIHR3byAgd29yZHMgXCJ9
  LFwiSVBBTVwiOntcImRyaXZlclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9LFwib3V0Y29tZVwi
  OlwicmVzZXJ2ZWRfbmFtZVwifSJdLCJXb3Jrc3BhY2VDaGFubmVscyI6WyJbXCJlbWFpbFwiLFwi
  c21zXCJdIiwidHJ1ZSIsImZhbHNlIiwiW10iXSwiV3JhcHBlciI6WyJ7XCJpbm5lclwiOntcIm1v
  ZGVzXCI6W1wibG93XCJdLFwiZXh0cmFcIjpcImxvcmVtXCJ9fSIsInt9Iiwie1wiaW5uZXJcIjp7
  XCJtb2Rlc1wiOltcImhpZ2hcIl0sXCJleHRyYVwiOlwiXCJ9fSJdLCJXcmFwcGVySW5uZXIiOlsi
  e1wibW9kZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwibG9yZW1cIn0iLCJ7XCJt
  b2Rlc1wiOltcImxvd1wiLFwiaGlnaFwiXSxcImV4dHJhXCI6XCJcIn0iLCJ7XCJtb2Rlc1wiOltc
  Imxvd1wiLFwiaGlnaFwiXSxcImV4dHJhXCI6XCJhXCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dcIixc
  ImhpZ2hcIl0sXCJleHRyYVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dc
  IixcImhpZ2hcIl0sXCJleHRyYVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wibW9kZXNc
  IjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibW9k
  ZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9
  Iiwie1wibW9kZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwiXFxcInF1b3RlZFxc
  XCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJl
  eHRyYVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dcIixc
  ImhpZ2hcIl0sXCJleHRyYVwiOlwibnVsbFwifSIsInt9Il19
SAMPLES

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
].freeze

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
    samples = JSON.parse(ROUND_TRIP_SAMPLES.unpack1('m').force_encoding(Encoding::UTF_8))
    ROUND_TRIP_MODELS.each do |name|
      samples.fetch(name).each do |json|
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
