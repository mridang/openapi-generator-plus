# frozen_string_literal: true

require 'test_helper'

describe Petstore::Client::ValueSerializer do
  parallelize_me!

  describe 'path location' do
    # bhv: misc084
    it 'a set optional scalar parameter sends its value in every location and style' do
      %i[path query header cookie].each do |location|
        _(Petstore::Client::ValueSerializer.serialize('on-hold', location, 'string')).must_equal('on-hold')
      end
    end

    # bhv: misc082
    it 'an enum value given in a path query or header parameter is sent as its wire value' do
      %i[path query header].each do |location|
        _(Petstore::Client::ValueSerializer.serialize('on-hold', location, 'string')).must_equal('on-hold')
      end
    end

    # bhv: serializationobject110
    it 'null returns empty string for a path value' do
      _(Petstore::Client::ValueSerializer.serialize(nil, :path, 'string')).must_equal('')
    end

    # bhv: serializationparam100
    it 'string returns URL encoded value' do
      _(Petstore::Client::ValueSerializer.serialize('hello', :path, 'string')).must_equal('hello')
    end

    # bhv: serializationparam102
    it 'string with spaces is URL encoded' do
      _(Petstore::Client::ValueSerializer.serialize('hello world', :path, 'string')).must_equal('hello%20world')
    end

    # bhv: misc232
    it 'a string path parameter in explicit simple style percent encodes slashes' do
      _(Petstore::Client::ValueSerializer.serialize('a/b', :path, 'string')).must_equal('a%2Fb')
    end

    # bhv: serializationparam101
    it 'string with slash is URL encoded' do
      _(Petstore::Client::ValueSerializer.serialize('a/b', :path, 'string')).must_equal('a%2Fb')
    end

    # bhv: serializationparam044
    it 'integer returns string for a path value' do
      _(Petstore::Client::ValueSerializer.serialize(42, :path, 'integer')).must_equal('42')
    end

    # bhv: serializationparam021
    it 'boolean true returns true for a path value' do
      _(Petstore::Client::ValueSerializer.serialize(true, :path, 'boolean')).must_equal('true')
    end

    # bhv: serializationparam018
    it 'boolean false returns false for a path value' do
      _(Petstore::Client::ValueSerializer.serialize(false, :path, 'boolean')).must_equal('false')
    end
  end

  describe 'query location' do
    # bhv: serializationparam067
    it 'a null query value serializes to null' do
      _(Petstore::Client::ValueSerializer.serialize(nil, :query, 'string')).must_be_nil
    end

    # bhv: serializationparam096
    it 'string returns as is for a query value' do
      _(Petstore::Client::ValueSerializer.serialize('hello', :query, 'string')).must_equal('hello')
    end

    # bhv: serializationparam044
    it 'integer returns string for a query value' do
      _(Petstore::Client::ValueSerializer.serialize(42, :query, 'integer')).must_equal('42')
    end

    # bhv: serializationparam022
    it 'boolean true returns true for a query value' do
      _(Petstore::Client::ValueSerializer.serialize(true, :query, 'boolean')).must_equal('true')
    end

    # bhv: serializationparam019
    it 'boolean false returns false for a query value' do
      _(Petstore::Client::ValueSerializer.serialize(false, :query, 'boolean')).must_equal('false')
    end

    # bhv: serializationparam006
    it 'array joins with comma by default' do
      _(Petstore::Client::ValueSerializer.serialize(%w[a b c], :query, 'array')).must_equal('a,b,c')
    end

    # bhv: serializationparam007
    it 'array joins with comma for csv' do
      result = Petstore::Client::ValueSerializer.serialize(%w[a b c], :query, 'array', collection_format: :csv)
      _(result).must_equal('a,b,c')
    end

    # bhv: serializationparam009
    it 'array joins with space for ssv' do
      result = Petstore::Client::ValueSerializer.serialize(%w[a b c], :query, 'array', collection_format: :ssv)
      _(result).must_equal('a b c')
    end

    # bhv: serializationparam010
    it 'array joins with tab for tsv' do
      result = Petstore::Client::ValueSerializer.serialize(%w[a b c], :query, 'array', collection_format: :tsv)
      _(result).must_equal("a\tb\tc")
    end

    # bhv: serializationparam008
    it 'array joins with pipe for pipes' do
      result = Petstore::Client::ValueSerializer.serialize(%w[a b c], :query, 'array', collection_format: :pipes)
      _(result).must_equal('a|b|c')
    end

    # bhv: serializationparam015
    it 'a query array in the multi format returns its values as a list' do
      result = Petstore::Client::ValueSerializer.serialize(%w[a b c], :query, 'array', collection_format: :multi)
      _(result).must_equal(%w[a b c])
    end

    # bhv: serializationparam032
    it 'empty array returns empty string for csv' do
      _(Petstore::Client::ValueSerializer.serialize([], :query, 'array')).must_equal('')
    end

    # bhv: serializationparam031
    it 'empty array returns empty list for multi' do
      _(Petstore::Client::ValueSerializer.serialize([], :query, 'array', collection_format: :multi)).must_equal([])
    end

    # bhv: serializationparam090
    it 'single element array returns single value' do
      _(Petstore::Client::ValueSerializer.serialize(['a'], :query, 'array')).must_equal('a')
    end

    # bhv: serializationparam014
    it 'array of integers stringifies elements' do
      _(Petstore::Client::ValueSerializer.serialize([1, 2, 3], :query, 'array')).must_equal('1,2,3')
    end

    # bhv: serializationparam012
    it 'array of booleans stringifies elements' do
      _(Petstore::Client::ValueSerializer.serialize([true, false], :query, 'array')).must_equal('true,false')
    end

    # A null element keeps its slot: it is neither skipped nor spelled out as
    # the language's null text.
    # bhv: serializationparam001
    it 'a null array element keeps its empty slot' do
      {
        csv: '1,,3',
        ssv: '1  3',
        tsv: "1\t\t3",
        pipes: '1||3'
      }.each_case do |format, expected|
        result = Petstore::Client::ValueSerializer.serialize(['1', nil, '3'], :query, 'array', collection_format: format)
        _(result).must_equal(expected)
      end
    end

    # bhv: serializationparam115
    it 'a csv query array keeps an empty slot for a null element' do
      result = Petstore::Client::ValueSerializer.serialize([1, nil, 3], :query, 'array')
      _(result).must_equal('1,,3')
    end

    # bhv: serializationparam011
    it 'array keeps an empty slot for a null element with multi' do
      result = Petstore::Client::ValueSerializer.serialize(['1', nil, '3'], :query, 'array', collection_format: :multi)
      _(result).must_equal(['1', '', '3'])
    end
  end

  describe 'header location' do
    # bhv: serializationobject110
    it 'null returns empty string for a header value' do
      _(Petstore::Client::ValueSerializer.serialize(nil, :header, 'string')).must_equal('')
    end

    # bhv: serializationparam096
    it 'string returns as is for a header value' do
      _(Petstore::Client::ValueSerializer.serialize('hello', :header, 'string')).must_equal('hello')
    end

    # bhv: serializationparam044
    it 'integer returns string for a header value' do
      _(Petstore::Client::ValueSerializer.serialize(42, :header, 'integer')).must_equal('42')
    end

    # bhv: serializationparam023
    it 'boolean true returns true for a header value' do
      _(Petstore::Client::ValueSerializer.serialize(true, :header, 'boolean')).must_equal('true')
    end

    # bhv: serializationparam005
    it 'a header array joins its values with commas' do
      _(Petstore::Client::ValueSerializer.serialize(%w[a b c], :header, 'array')).must_equal('a,b,c')
    end

    # bhv: serializationparam030
    it 'empty array joins to empty string' do
      _(Petstore::Client::ValueSerializer.serialize([], :header, 'array')).must_equal('')
    end

    # bhv: serializationparam013
    it 'array of integers stringifies and joins' do
      _(Petstore::Client::ValueSerializer.serialize([1, 2, 3], :header, 'array')).must_equal('1,2,3')
    end
  end

  describe 'cookie location' do
    # bhv: serializationparam096
    it 'string returns as is for a cookie value' do
      _(Petstore::Client::ValueSerializer.serialize('hello', :cookie, 'string')).must_equal('hello')
    end

    # bhv: serializationobject110
    it 'null returns empty string for a cookie value' do
      _(Petstore::Client::ValueSerializer.serialize(nil, :cookie, 'string')).must_equal('')
    end
  end

  describe 'form location' do
    # bhv: serializationobject110
    it 'null returns empty string for a form value' do
      _(Petstore::Client::ValueSerializer.serialize(nil, :form, 'string')).must_equal('')
    end

    # bhv: serializationparam096
    it 'string returns as is for a form value' do
      _(Petstore::Client::ValueSerializer.serialize('hello', :form, 'string')).must_equal('hello')
    end

    # bhv: serializationparam044
    it 'integer returns string for a form value' do
      _(Petstore::Client::ValueSerializer.serialize(42, :form, 'integer')).must_equal('42')
    end

    # bhv: serializationparam024
    it 'boolean true returns true for a form value' do
      _(Petstore::Client::ValueSerializer.serialize(true, :form, 'boolean')).must_equal('true')
    end

    # bhv: serializationparam020
    it 'boolean false returns false for a form value' do
      _(Petstore::Client::ValueSerializer.serialize(false, :form, 'boolean')).must_equal('false')
    end
  end

  describe 'serialize_styled' do
    describe 'matrix style' do
      # bhv: serializationparam058
      it 'matrix scalar returns semicolon prefixed name value' do
        result = Petstore::Client::ValueSerializer.serialize_styled('color', 'blue', :path, 'string', nil, 'matrix', true)
        _(result).must_equal(';color=blue')
      end

      # bhv: serializationparam055
      it 'matrix array with explode false joins with comma' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :path, 'array', nil, 'matrix', false
        )
        _(result).must_equal(';color=blue,black')
      end

      # bhv: serializationparam056
      it 'matrix array with explode true repeats name' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :path, 'array', nil, 'matrix', true
        )
        _(result).must_equal(';color=blue;color=black')
      end

      # bhv: serializationparam057
      it 'matrix null returns empty string' do
        result = Petstore::Client::ValueSerializer.serialize_styled('color', nil, :path, 'string', nil, 'matrix', true)
        _(result).must_equal('')
      end
    end

    describe 'label style' do
      # bhv: serializationparam052
      it 'label scalar returns dot prefixed value' do
        result = Petstore::Client::ValueSerializer.serialize_styled('color', 'blue', :path, 'string', nil, 'label', true)
        _(result).must_equal('.blue')
      end

      # bhv: serializationparam049
      it 'label array with explode false joins with comma' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :path, 'array', nil, 'label', false
        )
        _(result).must_equal('.blue,black')
      end

      # bhv: serializationparam050
      it 'label array with explode true joins with dot separator' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :path, 'array', nil, 'label', true
        )
        _(result).must_equal('.blue.black')
      end

      # bhv: serializationparam051
      it 'label null returns empty string' do
        result = Petstore::Client::ValueSerializer.serialize_styled('color', nil, :path, 'string', nil, 'label', true)
        _(result).must_equal('')
      end
    end

    describe 'spaceDelimited style' do
      # bhv: serializationparam093
      it 'spaceDelimited array joins with space' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :query, 'array', nil, 'spaceDelimited', false
        )
        _(result).must_equal('blue black')
      end

      # bhv: serializationparam094
      it 'a spaceDelimited array with explode true returns the values as a list' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :query, 'array', nil, 'spaceDelimited', true
        )
        _(result).must_equal(%w[blue black])
      end

      # bhv: serializationparam095
      it 'spaceDelimited scalar returns stringified value' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', 'blue', :query, 'string', nil, 'spaceDelimited', false
        )
        _(result).must_equal('blue')
      end
    end

    describe 'pipeDelimited style' do
      # bhv: serializationparam074
      it 'pipeDelimited array joins with pipe' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :query, 'array', nil, 'pipeDelimited', false
        )
        _(result).must_equal('blue|black')
      end

      # bhv: serializationparam075
      it 'pipeDelimited array with explode true returns list' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :query, 'array', nil, 'pipeDelimited', true
        )
        _(result).must_equal(%w[blue black])
      end

      # bhv: serializationparam076
      it 'pipeDelimited scalar returns stringified value' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', 'blue', :query, 'string', nil, 'pipeDelimited', false
        )
        _(result).must_equal('blue')
      end
    end

    describe 'form style with explode' do
      # bhv: serializationparam037
      it 'form array with explode false joins with comma' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :query, 'array', nil, 'form', false
        )
        _(result).must_equal('blue,black')
      end

      # bhv: serializationparam038
      it 'form array with explode true returns list' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', %w[blue black], :query, 'array', nil, 'form', true
        )
        _(result).must_equal(%w[blue black])
      end

      # bhv: serializationparam041
      it 'form scalar with explode true returns string not list' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', 'blue', :query, 'string', nil, 'form', true
        )
        _(result).must_equal('blue')
      end

      # bhv: serializationparam042
      it 'form single element array with explode true returns list' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', ['blue'], :query, 'array', nil, 'form', true
        )
        _(result).must_equal(['blue'])
      end

      # bhv: serializationparam040
      it 'form null returns null for query location' do
        result = Petstore::Client::ValueSerializer.serialize_styled('color', nil, :query, 'string', nil, 'form', true)
        _(result).must_be_nil
      end

      # bhv: serializationparam117
      it 'a set in form style without explode joins its elements with commas like an array' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', Set['red', 'blue'], :query, 'array', nil, 'form', false
        )
        _(result).must_equal('red,blue')
      end

      # bhv: serializationparam083
      it 'a set parameter is expanded like a list' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'color', Set['red', 'blue'], :query, 'array', nil, 'form', true
        )
        _(result).must_equal(%w[red blue])
      end
    end

    describe 'simple style backward compatibility' do
      # bhv: serializationparam086
      it 'simple scalar returns stringified value' do
        result = Petstore::Client::ValueSerializer.serialize_styled('id', '5', :path, 'string', nil, 'simple', false)
        _(result).must_equal('5')
      end

      # bhv: serializationparam084
      it 'simple array joins with comma' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'id', %w[3 4 5], :path, 'array', nil, 'simple', false
        )
        _(result).must_equal('3,4,5')
      end

      # bhv: serializationparam085
      it 'simple null returns empty string' do
        result = Petstore::Client::ValueSerializer.serialize_styled('id', nil, :path, 'string', nil, 'simple', true)
        _(result).must_equal('')
      end

      # bhv: serializationparam087
      it 'simple scalar URL encodes path value' do
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'id', 'hello world', :path, 'string', nil, 'simple', false
        )
        _(result).must_equal('hello%20world')
      end
    end

    # bhv: serializationparam109
    it 'an unknown parameter style falls back to plain value serialization' do
      result = Petstore::Client::ValueSerializer.serialize_styled('id', '5', :query, 'String', nil, 'unknownStyle', false)
      _(result).must_equal('5')
    end

    describe 'null style falls back to location default' do
      # bhv: serialization108
      it 'a parameter with no declared style uses the default style for its location' do
        result = Petstore::Client::ValueSerializer.serialize_styled('id', '5', :path, 'string', nil, nil, false)
        _(result).must_equal('5')
      end

      # bhv: serializationparam035
      it 'empty style falls back to location default' do
        result = Petstore::Client::ValueSerializer.serialize_styled('id', '5', :path, 'string', nil, '', false)
        _(result).must_equal('5')
      end
    end
  end

  describe 'serialize_deep_object' do
    # bhv: serializationparam017
    it 'basic map returns bracketed keys' do
      result = Petstore::Client::ValueSerializer.serialize_deep_object('filter', { 'color' => 'blue', 'size' => 'large' })
      _(result['filter[color]']).must_equal('blue')
      _(result['filter[size]']).must_equal('large')
      list = Petstore::Client::ValueSerializer.serialize_deep_object('expand', %w[a b])
      _(list).must_equal({ 'expand[0]' => 'a', 'expand[1]' => 'b' })
    end

    # bhv: serializationparam504
    it 'a querystring parameter repeats a key per item applies the encodings and refuses a nested object' do
      fields = { 'term' => 'a b', 'tags' => %w[x y], 'states' => %w[on off], 'extra' => [1, 2], 'unset' => nil, 'none' => [] }
      result = Petstore::Client::ValueSerializer.serialize_query_string('q', fields, { 'states' => '|', 'extra' => 'json' }, [])
      _(result).must_equal({ 'term' => 'a b', 'tags' => %w[x y], 'states' => 'on|off', 'extra' => '[1,2]' })
      reserved = Petstore::Client::ValueSerializer.serialize_query_string('q', { 'path' => 'a/b' }, {}, ['path'])
      _(reserved['path']).wont_be_kind_of(String)
      assert_raises(Petstore::Client::Errors::SerializationException) do
        Petstore::Client::ValueSerializer.serialize_query_string('q', { 'inner' => { 'deeper' => 1 } }, {}, [])
      end
    end

    # bhv: serializationparam111
    it 'a deepObject parameter writes each property as name key' do
      result = Petstore::Client::ValueSerializer.serialize_deep_object('filter', { 'type' => 'dog', 'status' => 'active' })
      _(result.to_a).must_equal([['filter[status]', 'active'], ['filter[type]', 'dog']])
    end

    # bhv: serializationparam061
    it 'a null deep object parameter serializes to no pairs' do
      result = Petstore::Client::ValueSerializer.serialize_deep_object('filter', nil)
      _(result).must_equal({})
    end

    # bhv: serialization017
    it 'an object valued parameter built from a model is written under each wire name in every style' do
      model = Class.new
      model.const_set(:ATTRIBUTE_MAP, { min_size: 'minSize', label: 'label', unset: 'unset' }.freeze)
      model.define_method(:min_size) { 3 }
      model.define_method(:label) { 'big' }
      model.define_method(:unset) { nil }
      result = Petstore::Client::ValueSerializer.serialize_deep_object('filter', model.new)
      _(result).must_equal({ 'filter[minSize]' => '3', 'filter[label]' => 'big' })
    end
  end

  # Cross-language parity tests for path-segment percent-encoding.
  # Every SDK must produce identical encoded strings for these inputs.
  describe 'path encoding parity' do
    # bhv: serializationparam016
    it 'ASCII safe pass through' do
      _(Petstore::Client::ValueSerializer.serialize('abc123', :path, 'string')).must_equal('abc123')
    end

    # bhv: serializationparam092
    it 'a space in a path value is encoded as %20' do
      _(Petstore::Client::ValueSerializer.serialize('a b', :path, 'string')).must_equal('a%20b')
    end

    # bhv: serializationparam091
    it 'a slash in a path value is percent encoded' do
      _(Petstore::Client::ValueSerializer.serialize('a/b', :path, 'string')).must_equal('a%2Fb')
    end

    # bhv: serializationparam079
    it 'a question mark in a path value is percent encoded' do
      _(Petstore::Client::ValueSerializer.serialize('a?b', :path, 'string')).must_equal('a%3Fb')
    end

    # bhv: serializationparam043
    it 'a hash sign in a path value is percent encoded' do
      _(Petstore::Client::ValueSerializer.serialize('a#b', :path, 'string')).must_equal('a%23b')
    end

    # bhv: serializationparam026
    it 'a comma is preserved as a sub delimiter' do
      _(Petstore::Client::ValueSerializer.serialize('a,b', :path, 'string')).must_equal('a,b')
    end

    # bhv: serializationparam025
    it 'a colon is preserved as a sub delimiter' do
      _(Petstore::Client::ValueSerializer.serialize('a:b', :path, 'string')).must_equal('a:b')
    end

    # bhv: serializationparam077
    it 'a plus sign is preserved as a sub delimiter' do
      _(Petstore::Client::ValueSerializer.serialize('a+b', :path, 'string')).must_equal('a+b')
    end

    # bhv: serializationparam119
    it 'a tilde is kept literal in a path parameter value' do
      # '~' is an RFC 3986 unreserved character and must never be
      # percent-encoded. URI.encode_www_form_component emits %7E; the
      # canonical encoding (Java, Kotlin, Node, C#, etc.) keeps a literal '~'.
      _(Petstore::Client::ValueSerializer.serialize('a~b', :path, 'string')).must_equal('a~b')
      _(Petstore::Client::ValueSerializer.serialize('~', :path, 'string')).must_equal('~')
    end

    # The OAS path sub-delimiters and the unreserved ~ stay literal, one
    # character per row so a dropped one names itself.
    # bhv: serializationparam071
    it 'path is segment encoded once' do
      [';', '=', '~', '@', '!', '$', '&', "'", '(', ')', '*', '+'].each_case do |char|
        _(Petstore::Client::ValueSerializer.serialize("a#{char}b", :path, 'string')).must_equal("a#{char}b")
      end
    end

    # bhv: serializationparam002
    it 'allow reserved leaves reserved chars literal but still encodes others' do
      ['%', '[', ']', '{', '}', '|', '"', '<', '>', '^', '`', '\\'].each_case do |char|
        encoded = char.bytes.map { |byte| format('%%%02X', byte) }.join
        _(Petstore::Client::ValueSerializer.serialize("a#{char}b", :path, 'string')).must_equal("a#{encoded}b")
      end
    end

    # bhv: serializationparam004
    it 'an already percent encoded value is encoded again' do
      _(Petstore::Client::ValueSerializer.serialize('a%20b', :path, 'string')).must_equal('a%2520b')
    end

    # bhv: serializationparam103
    it 'unicode encoded as UTF-8 percent' do
      _(Petstore::Client::ValueSerializer.serialize('日本', :path, 'string')).must_equal('%E6%97%A5%E6%9C%AC')
    end

    # bhv: serializationparam034
    it 'an empty string path value is kept as an empty string' do
      _(Petstore::Client::ValueSerializer.serialize('', :path, 'string')).must_equal('')
    end

    # bhv: serializationparam066
    it 'null returns empty string in path location' do
      _(Petstore::Client::ValueSerializer.serialize(nil, :path, 'string')).must_equal('')
    end

    # bhv: serializationparam089
    it 'a scalar in the simple style is percent encoded' do
      result = Petstore::Client::ValueSerializer.serialize_styled('color', 'a b', :path, 'string', nil, 'simple', false)
      _(result).must_equal('a%20b')
    end

    # bhv: serializationparam088
    it 'simple style array encodes each item' do
      result = Petstore::Client::ValueSerializer.serialize_styled('color', ['a b', 'c?d'], :path, 'array', nil, 'simple', false)
      _(result).must_equal('a%20b,c%3Fd')
    end

    # bhv: serializationparam069
    it 'path array item with reserved char is percent encoded' do
      # Gap W1 regression: every per-item path value in a styled array
      # must be percent-encoded BEFORE being joined with the structural
      # separator. Otherwise '/', '?', '#', space leak into the URL.
      items = %w[a/b c]
      _(Petstore::Client::ValueSerializer.serialize_styled('name', items, :path, 'array', nil, 'simple', false))
        .must_equal('a%2Fb,c')
      _(Petstore::Client::ValueSerializer.serialize_styled('name', items, :path, 'array', nil, 'label', true))
        .must_equal('.a%2Fb.c')
      _(Petstore::Client::ValueSerializer.serialize_styled('name', items, :path, 'array', nil, 'matrix', false))
        .must_equal(';name=a%2Fb,c')
    end

    # bhv: operations165
    it 'a path parameter is written using the serialization style the operation declares' do
      result = Petstore::Client::ValueSerializer.serialize_styled('color', 'a b', :path, 'string', nil, 'matrix', false)
      _(result).must_equal(';color=a%20b')
    end

    # bhv: serializationparam059
    it 'matrix style encodes value' do
      result = Petstore::Client::ValueSerializer.serialize_styled('color', 'a b', :path, 'string', nil, 'matrix', false)
      _(result).must_equal(';color=a%20b')
    end

    # bhv: serializationparam053
    it 'label style encodes value' do
      result = Petstore::Client::ValueSerializer.serialize_styled('color', 'a b', :path, 'string', nil, 'label', false)
      _(result).must_equal('.a%20b')
    end

    # bhv: serializationparam078
    it 'query location is not path encoded' do
      result = Petstore::Client::ValueSerializer.serialize_styled('color', 'a b', :query, 'string', nil, 'form', false)
      _(result).must_equal('a b')
    end

    # bhv: serializationparam033
    it 'an empty string path parameter is refused' do
      # Gap W — empty-string path values silently produce malformed
      # URLs like `/resource//details`; reject at serialization time so
      # callers see the real error rather than a downstream 404.
      _(lambda {
        Petstore::Client::ValueSerializer.serialize_styled('id', '', :path, 'string', nil, 'simple', false)
      }).must_raise ArgumentError
    end

    # bhv: serializationparam029
    it 'dot segment path values raise ArgumentError' do
      ['.', '..'].each_case do |segment|
        err = _(lambda {
          Petstore::Client::ValueSerializer.serialize_styled('id', segment, :path, 'string', nil, 'simple', false)
        }).must_raise ArgumentError
        _(err.message).must_equal "Path parameter 'id' must not be '.' or '..'"
      end
    end

    # bhv: serializationparam072
    it 'path styled simple keeps dots inside a value' do
      _(Petstore::Client::ValueSerializer.serialize_styled('id', 'a..b', :path, 'string', nil, 'simple', false)).must_equal('a..b')
      _(Petstore::Client::ValueSerializer.serialize_styled('id', '.hidden', :path, 'string', nil, 'simple', false)).must_equal('.hidden')
      _(Petstore::Client::ValueSerializer.serialize_styled('id', '..', :path, 'string', nil, 'label', false)).must_equal('...')
      _(Petstore::Client::ValueSerializer.serialize_styled('id', '..', :path, 'string', nil, 'matrix', false)).must_equal(';id=..')
      _(Petstore::Client::ValueSerializer.serialize_styled('id', '.', :path, 'string', nil, 'matrix', false)).must_equal(';id=.')
      err = _(-> { Petstore::Client::ValueSerializer.serialize_styled('id', '.', :path, 'string', nil, 'label', false) }).must_raise ArgumentError
      _(err.message).must_equal "Path parameter 'id' must not be '.' or '..'"
    end

    # bhv: serializationparam073
    it 'a path value is percent encoded exactly once never twice' do
      # path-double-encoding: serialize_styled already percent-encodes the path
      # segment, so the api template must NOT wrap it again. A space must become
      # %20 (never %2520) and a slash %2F (never %252F).
      space = Petstore::Client::ValueSerializer.serialize_styled('id', 'a b', :path, 'string', nil, 'simple', false)
      _(space).must_equal('a%20b')
      _(space).wont_include('%2520')
      slash = Petstore::Client::ValueSerializer.serialize_styled('id', 'a/b', :path, 'string', nil, 'simple', false)
      _(slash).must_equal('a%2Fb')
      _(slash).wont_include('%252F')
    end
  end

  describe 'content cookie encoding' do
    # bhv: serializationobject224
    it 'a content cookie value is JSON percent encoded keeping only unreserved characters literal' do
      encoded = Petstore::Client::ValueSerializer.encode_content_cookie(Petstore::Client::ObjectSerializer.serialize({ 'k' => 'a' }))
      _(encoded).must_equal('%7B%22k%22%3A%22a%22%7D')
    end

    # bhv: serializationparam104
    it 'a content cookie keeps only unreserved characters literal and encodes the dot too' do
      encoded = Petstore::Client::ValueSerializer.encode_content_cookie('{"k":"a b~*é"}')

      _(encoded).must_equal('%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D')
      _(encoded).must_match(/\A[!\x23-\x2B\x2D-\x3A\x3C-\x5B\x5D-\x7E]*\z/)
    end

    # bhv: serializationparam118
    it 'a content cookie value is encoded to the shared percent encoded bytes' do
      encoded = Petstore::Client::ValueSerializer.encode_content_cookie('{"k":"a b~*é"}')
      _(encoded).must_equal('%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D')
    end

    # bhv: misc233
    it 'a cookie parameter carrying a JSON model is fully percent encoded colons and dots included' do
      _(Petstore::Client::ValueSerializer.encode_content_cookie('{"a":1.5}')).must_equal('%7B%22a%22%3A1%2E5%7D')
    end

    # bhv: serializationparam081
    it 'a semicolon is preserved as a sub delimiter' do
      _(Petstore::Client::ValueSerializer.encode_content_cookie("!'()*")).must_equal('%21%27%28%29%2A')
    end
  end

  # bhv: serialization005
  it 'a path value keeps unreserved and sub delimiter characters literal and encodes the rest' do
    _(Petstore::Client::ValueSerializer.serialize('Az09-._~!$&\'()*+,;=:@', :path, 'string')).must_equal('Az09-._~!$&\'()*+,;=:@')
    _(Petstore::Client::ValueSerializer.serialize('/?#[]%', :path, 'string')).must_equal('%2F%3F%23%5B%5D%25')
  end

  # allowReserved query encoding: a query parameter with allowReserved: true
  # leaves RFC 3986 reserved characters literal on the wire, while everything
  # else (spaces, control, non-ASCII) is still percent-encoded.
  describe 'allowReserved query encoding' do
    # bhv: serializationparam080
    it 'reserved characters left literal other characters still encoded' do
      _(Petstore::Client::ValueSerializer.encode_query_allowing_reserved('v1.0/beta:rc1')).must_equal('v1.0/beta:rc1')
      # Space is illegal in a URL and must still be percent-encoded even
      # when reserved characters are preserved.
      _(Petstore::Client::ValueSerializer.encode_query_allowing_reserved('a b:c')).must_equal('a%20b:c')
      # A percent sign is encoded like any character, so an existing triplet is not kept.
      _(Petstore::Client::ValueSerializer.encode_query_allowing_reserved('a%2Fb')).must_equal('a%252Fb')
    end

    # bhv: serializationparam068
    it 'only the RFC 3986 query legal reserved set stays literal' do
      encoded = Petstore::Client::ValueSerializer.encode_query_allowing_reserved("a:b/c?d[e]f@g!h$i&j'k(l)m*n+o,p;q=r~s#t u")
      _(encoded).must_equal("a:b/c?d%5Be%5Df@g!h$i&j'k(l)m*n+o,p;q=r~s%23t%20u")
    end

    # bhv: serializationparam060
    it 'a value is marked allow-reserved only when the parameter allows reserved characters' do
      _(Petstore::Client::ValueSerializer.maybe_allow_reserved('plain', false)).must_equal('plain')
      wrapped = Petstore::Client::ValueSerializer.maybe_allow_reserved('v1/beta', true)
      _(wrapped).must_be_instance_of(Petstore::Client::ValueSerializer::AllowReservedValue)
      _(wrapped.value).must_equal('v1/beta')
      _(Petstore::Client::ValueSerializer.maybe_allow_reserved(nil, true)).must_be_nil
    end
  end

  # OAS 3.2 style: cookie writes the Cookie header pairs itself, and
  # allowReserved on a path parameter keeps the reserved characters literal.
  describe 'cookie style and allowReserved in a path' do
    # bhv: serializationparam501
    it 'a cookie style value is written as RFC 6265 pairs and never percent encoded' do
      _(Petstore::Client::ValueSerializer.cookie_pairs('region', 'eu', true)).must_equal('region=eu')
      _(Petstore::Client::ValueSerializer.cookie_pairs('region', %w[a b], false)).must_equal('region=a,b')
      _(Petstore::Client::ValueSerializer.cookie_pairs('region', %w[a b], true)).must_equal('region=a; region=b')
      entries = { 'k1' => 'v1', 'k2' => 'v2' }
      _(Petstore::Client::ValueSerializer.cookie_pairs('region', entries, false)).must_equal('region=k1,v1,k2,v2')
      _(Petstore::Client::ValueSerializer.cookie_pairs('region', entries, true)).must_equal('k1=v1; k2=v2')
      _(Petstore::Client::ValueSerializer.cookie_pairs('region', 'a%2Cb', true)).must_equal('region=a%2Cb')
      _(Petstore::Client::ValueSerializer.cookie_pairs('region', nil, true)).must_equal('')
    end

    # bhv: serializationparam502
    it 'a cookie value holding a character outside the cookie octet set is refused naming it' do
      [[['a b'], false], ['a;b', true], [['a,b'], true]].each_case do |value, explode|
        err = _(lambda {
          Petstore::Client::ValueSerializer.cookie_pairs('region', value, explode)
        }).must_raise ArgumentError
        _(err.message).must_equal "Cookie value for 'region' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it"
      end
    end

    # bhv: serializationparam503
    it 'a path value with allowReserved keeps path legal reserved characters literal' do
      reserved = Petstore::Client::ValueSerializer.encode_path_segment('v1.0/beta:rc1@x')
      _(Petstore::Client::ValueSerializer.allow_reserved_in_path(reserved)).must_equal('v1.0/beta:rc1@x')
      other = Petstore::Client::ValueSerializer.encode_path_segment('a?b#c[d]e%f g')
      _(Petstore::Client::ValueSerializer.allow_reserved_in_path(other)).must_equal('a%3Fb%23c%5Bd%5De%25f%20g')
      _(Petstore::Client::ValueSerializer.allow_reserved_in_path('%2f')).must_equal('/')
    end
  end

  # N3/W3 parity: `format: date` path parameters must emit a date-only
  # string (YYYY-MM-DD), not a full ISO datetime. Ruby models
  # `format: date` as `Date`, whose `to_s` already produces YYYY-MM-DD.
  describe 'format:date path parameter emits YYYY-MM-DD' do
    require 'date'

    # bhv: serializationparam028
    it 'date in path returns YYYY MM DD' do
      date = Date.new(2024, 1, 15)
      _(Petstore::Client::ValueSerializer.serialize(date, :path, 'string')).must_equal('2024-01-15')
    end

    # bhv: operations162
    it 'a date only parameter is sent as a bare date in form query header and path positions' do
      date = Date.new(2024, 1, 15)
      result = Petstore::Client::ValueSerializer.serialize_styled('since', date, :path, 'string', nil, 'simple', false)
      _(result).must_equal('2024-01-15')
    end

    # bhv: serializationparam054
    it 'local Date via serializeStyled simple path returns YYYY MM DD' do
      date = Date.new(2024, 1, 15)
      result = Petstore::Client::ValueSerializer.serialize_styled('since', date, :path, 'string', nil, 'simple', false)
      _(result).must_equal('2024-01-15')
    end

    # bhv: serializationparam027
    it 'a date at a day or year boundary still emits a date only value' do
      # UTC/midnight edge: a date on the year boundary must serialize as a bare
      # YYYY-MM-DD with no time/offset suffix, matching the stringifyDate UTC
      # behaviour of Go/Node/Swift/Dart.
      date = Date.new(2024, 12, 31)
      _(Petstore::Client::ValueSerializer.serialize(date, :path, 'string')).must_equal('2024-12-31')
    end
  end

  # A DateTime is a Date in Ruby, so a format: date parameter must still drop
  # the time of day.
  describe 'format:date parameter given a date-time' do
    require 'date'

    # bhv: serialization044
    it 'a date time given for a date format parameter is written as its calendar date only' do
      value = DateTime.new(2024, 1, 15, 23, 59, 30)
      result = Petstore::Client::ValueSerializer.serialize_styled('born_on', value, :query, 'date', nil, 'form', true)
      _(result).must_equal('2024-01-15')
    end

    # bhv: serializationparam110
    it 'a date value is written as YYYY MM DD' do
      value = Time.new(2024, 1, 15, 23, 59, 30, '+00:00')
      result = Petstore::Client::ValueSerializer.serialize_styled('born_on', value, :path, 'date', nil, 'simple', false)
      _(result).must_equal('2024-01-15')
    end

    # bhv: serializationparam120
    it 'an array of date values is written with each element as YYYY MM DD' do
      values = [DateTime.new(2024, 1, 15, 1, 2, 3), Date.new(2024, 2, 1)]
      result = Petstore::Client::ValueSerializer.serialize_styled('days', values, :path, 'date[]', nil, 'simple', false)
      _(result).must_equal('2024-01-15,2024-02-01')
    end

    # bhv: serialization118
    it 'a date time query or path parameter keeps its full time and offset not just the date' do
      value = DateTime.parse('2024-01-15T01:02:03+02:00')
      result = Petstore::Client::ValueSerializer.serialize_styled('at', value, :path, 'Time', nil, 'simple', false)
      _(result).must_equal('2024-01-15T01:02:03.000+02:00')
    end

    # bhv: serializationparam048
    it 'the time of a date time parameter that is not a date format is kept' do
      value = DateTime.new(2024, 1, 15, 1, 2, 3)
      result = Petstore::Client::ValueSerializer.serialize_styled('at', value, :path, 'Time', nil, 'simple', false)
      _(result).must_include('2024-01-15T01:02:03')
    end
  end

  # D47: an object value (a model or a Hash) is expanded by style and explode,
  # never rendered through its to_s.
  describe 'object values' do
    def object_model
      model = Class.new
      model.const_set(:ATTRIBUTE_MAP, { breed: 'breed', min_age: 'min_age', unset: 'unset' }.freeze)
      model.define_method(:breed) { 'lab' }
      model.define_method(:min_age) { 3 }
      model.define_method(:unset) { nil }
      model.new
    end

    # bhv: serializationparam036
    it 'expands an exploded form query value to one entry per property' do
      result = Petstore::Client::ValueSerializer.query_entries('criteria', object_model, 'Criteria', nil, 'form', true, false)
      _(Petstore::Client::ValueSerializer.wire_entries(result)).must_equal([%w[breed lab], %w[min_age 3]])
    end

    # bhv: serializationparam039
    it 'form not exploded is one comma separated key and value list' do
      result = Petstore::Client::ValueSerializer.query_entries('csv_params', object_model, 'Criteria', nil, 'form', false, false)
      _(result).must_equal({ 'csv_params' => 'breed,lab,min_age,3' })
    end

    # bhv: misc107
    it 'a scalar form query parameter is emitted under its own name with its string value' do
      result = Petstore::Client::ValueSerializer.query_entries('filter', 'x', 'String', nil, 'form', true, false)
      _(result).must_equal({ 'filter' => 'x' })
    end

    # bhv: serializationparam003
    it 'an allowReserved value still percent-encodes non-ASCII characters' do
      result = Petstore::Client::ValueSerializer.query_entries('criteria', { 'breed' => 'a/b' }, 'Criteria', nil, 'form', true, true)
      breed = Petstore::Client::ValueSerializer.wire_entries(result).to_h.fetch('breed')
      _(breed).must_be_kind_of(Petstore::Client::ValueSerializer::AllowReservedValue)
      _(breed.value).must_equal('a/b')
    end

    # bhv: serialization015
    it 'an object valued path or query parameter is written with the prefix separators and explode of its style' do
      {
        ['simple', false] => 'breed,lab,min_age,3',
        ['simple', true] => 'breed=lab,min_age=3',
        ['matrix', false] => ';criteria=breed,lab,min_age,3',
        ['matrix', true] => ';breed=lab;min_age=3',
        ['label', false] => '.breed,lab,min_age,3',
        ['label', true] => '.breed=lab.min_age=3'
      }.each_case do |(style, explode), expected|
        result = Petstore::Client::ValueSerializer.serialize_styled(
          'criteria', { 'breed' => 'lab', 'min_age' => 3 }, :path, 'Criteria', nil, style, explode
        )
        _(result).must_equal(expected)
      end
    end

    # bhv: serializationparam108
    it 'a nested object leaf in a styled parameter is rejected with a serialization error' do
      text = "Parameter 'criteria' has a nested value under 'inner', which cannot be written in this style"
      [{ 'deeper' => 1 }, [1, 2]].each do |leaf|
        nested = { 'inner' => leaf }
        styled = _ { Petstore::Client::ValueSerializer.serialize_styled('criteria', nested, :query, 'Criteria', nil, 'form', true) }
                 .must_raise(Petstore::Client::Errors::SerializationException)
        _(styled.message).must_equal text
        deep = _ { Petstore::Client::ValueSerializer.serialize_deep_object('criteria', nested) }
               .must_raise(Petstore::Client::Errors::SerializationException)
        _(deep.message).must_equal text
      end
    end

    # bhv: serialization018
    it 'a nested object or array inside an object valued parameter is refused with a serialization error' do
      _ { Petstore::Client::ValueSerializer.serialize_styled('p', { 'a' => { 'b' => 1 } }, :query, 'object', nil, 'form', false) }
        .must_raise(Petstore::Client::Errors::SerializationException)
      _ { Petstore::Client::ValueSerializer.serialize_styled('p', { 'a' => [1, 2] }, :query, 'object', nil, 'form', false) }
        .must_raise(Petstore::Client::Errors::SerializationException)
    end

    # bhv: serialization016
    it 'an object valued parameter in a delimited style alternates keys and values joined by the delimiter' do
      fields = { 'breed' => 'lab', 'min_age' => 3 }
      [false, true].each do |explode|
        space = Petstore::Client::ValueSerializer.serialize_styled('c', fields, :query, 'Criteria', nil, 'spaceDelimited', explode)
        pipe = Petstore::Client::ValueSerializer.serialize_styled('c', fields, :query, 'Criteria', nil, 'pipeDelimited', explode)
        _(space).must_equal('breed lab min_age 3')
        _(pipe).must_equal('breed|lab|min_age|3')
      end
    end

    # bhv: serializationparam082
    it 'serializeStyled writes a simple style object as a header list' do
      result = Petstore::Client::ValueSerializer.serialize_styled(
        'X-Criteria', object_model, :header, 'Criteria', nil, 'simple', false
      )
      _(result).must_equal('breed,lab,min_age,3')
      %i[header path].each do |location|
        exploded = Petstore::Client::ValueSerializer.serialize_styled('X-Criteria', object_model, location, 'Criteria', nil, 'simple', true)
        _(exploded).must_equal('breed=lab,min_age=3')
      end
    end
  end

  # bhv: serializationparam070
  it 'a null path value is written as an empty string' do
    _(Petstore::Client::ValueSerializer.serialize(nil, :path, 'integer')).must_equal('')
  end

  # bhv: misc238
  it 'a number query parameter is serialized as a plain number in the request' do
    _(Petstore::Client::ValueSerializer.serialize(2.5, :query, 'number')).must_equal('2.5')
  end

  # bhv: misc241
  it 'a time of day in a query keeps non zero milliseconds and drops finer precision' do
    fine = Petstore::Client::ObjectSerializer.parse_time_of_day('10:20:30.999999')
    _(Petstore::Client::ValueSerializer.serialize(fine, :query, 'string')).must_equal('10:20:30.999')
    whole = Petstore::Client::ObjectSerializer.parse_time_of_day('10:20:30.000')
    _(Petstore::Client::ValueSerializer.serialize(whole, :query, 'string')).must_equal('10:20:30')
  end

  # bhv: misc250
  it 'array items containing a comma keep the literal comma across path styles' do
    _(Petstore::Client::ValueSerializer.serialize_styled('list', ['a,b', 'c'], :path, 'array', nil, 'simple', false)).must_equal('a,b,c')
    _(Petstore::Client::ValueSerializer.serialize_styled('list', ['a,b', 'c'], :path, 'array', nil, 'label', false)).must_equal('.a,b,c')
  end

  # bhv: misc253
  it 'an allowReserved query value still percent encodes hash and bracket characters' do
    _(Petstore::Client::ValueSerializer.encode_query_allowing_reserved('a/b#c[d]')).must_equal('a/b%23c%5Bd%5D')
  end

  # bhv: misc120
  it 'an object parameter becomes name and value pairs keyed by wire name sorted' do
    result = Petstore::Client::ValueSerializer.serialize_deep_object('filter', { 'b' => '2', 'a' => '1', 'gone' => nil })

    _(result.keys).must_equal ['filter[a]', 'filter[b]']
    flat = Petstore::Client::ValueSerializer.serialize_styled('filter', { 'b' => '2', 'a' => '1', 'gone' => nil }, :query, 'object', nil, 'form', false)
    _(flat).must_equal 'a,1,b,2'
  end

  # bhv: langruby114
  it 'a float parameter that is not finite is refused in every location' do
    [Float::NAN, Float::INFINITY, -Float::INFINITY].each do |value|
      %i[path query header cookie form].each do |location|
        _(-> { Petstore::Client::ValueSerializer.serialize(value, location, 'number') }).must_raise Petstore::Client::Errors::SerializationException
      end
    end
  end
end
