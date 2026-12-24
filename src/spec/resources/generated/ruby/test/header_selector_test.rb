# frozen_string_literal: true

require 'test_helper'
require 'petstore/client/header_selector'

describe Petstore::Client::HeaderSelector do
  parallelize_me!

  before do
    @header_selector = Petstore::Client::HeaderSelector.new
  end

  describe '#json_mime?' do
    # bhv: headers019
    it 'returns true for application json' do
      _(@header_selector.json_mime?('application/json')).must_equal(true)
    end

    # bhv: headers020
    it 'returns true for application json with a charset' do
      _(@header_selector.json_mime?('application/json; charset=UTF-8')).must_equal(true)
    end

    # bhv: headers021
    it 'returns true for APPLICATION JSON in any case' do
      _(@header_selector.json_mime?('APPLICATION/JSON')).must_equal(true)
    end

    # bhv: headers022
    it 'returns true for vendor JSON types' do
      _(@header_selector.json_mime?('application/vnd.api+json')).must_equal(true)
      _(@header_selector.json_mime?('application/vnd.company+json')).must_equal(true)
      _(@header_selector.json_mime?('application/hal+json')).must_equal(true)
    end

    # bhv: headers016
    it 'returns false for text html' do
      _(@header_selector.json_mime?('text/html')).must_equal(false)
    end

    # bhv: headers013
    it 'returns false for application xml' do
      _(@header_selector.json_mime?('application/xml')).must_equal(false)
    end

    # bhv: headers012
    it 'returns false for application octet stream' do
      _(@header_selector.json_mime?('application/octet-stream')).must_equal(false)
    end

    # bhv: headers015
    it 'a null media type is not a JSON media type' do
      _(@header_selector.json_mime?(nil)).must_equal(false)
    end

    # bhv: headers014
    it 'an empty media type is not a JSON media type' do
      _(@header_selector.json_mime?('')).must_equal(false)
    end
  end

  describe '#select_headers' do
    # bhv: headers024
    it 'sets Accept header when accepts provided' do
      headers = @header_selector.select_headers(
        ['application/json'],
        'application/json',
        false
      )
      _(headers['Accept']).must_equal('application/json')
    end

    # bhv: headers006
    it 'does not set Accept header when all entries are blank' do
      headers = @header_selector.select_headers(
        ['', '   ', nil],
        'application/json',
        false
      )
      _(headers['Accept']).must_be_nil
    end

    # bhv: headers009
    it 'filters out empty and blank entries' do
      headers = @header_selector.select_headers(
        ['', '   ', 'application/json'],
        'application/json',
        false
      )
      _(headers['Accept']).must_equal('application/json')
    end

    # bhv: headers004
    it 'does not set Accept header for empty accepts' do
      headers = @header_selector.select_headers(
        [],
        'application/json',
        false
      )
      _(headers['Accept']).must_be_nil
    end

    # bhv: headers025
    it 'sets Content-Type header when not multipart' do
      headers = @header_selector.select_headers(
        ['application/json'],
        'application/json',
        false
      )
      _(headers['Content-Type']).must_equal('application/json')
    end

    # bhv: headers007
    it 'does not set Content-Type header when multipart' do
      headers = @header_selector.select_headers(
        ['application/json'],
        'application/json',
        true
      )
      _(headers['Content-Type']).must_be_nil
    end

    # bhv: headers001
    it 'defaults Content-Type to application json when empty' do
      headers = @header_selector.select_headers(
        ['application/json'],
        '',
        false
      )
      _(headers['Content-Type']).must_equal('application/json')
    end

    # bhv: headers002
    it 'the Content-Type defaults to application/json when none is given' do
      headers = @header_selector.select_headers(
        ['application/json'],
        nil,
        false
      )
      _(headers['Content-Type']).must_equal('application/json')
    end

    # bhv: headers017
    it 'returns single accept as is' do
      headers = @header_selector.select_headers(
        ['application/json'],
        'application/json',
        false
      )
      _(headers['Accept']).must_equal('application/json')
    end

    # bhv: headers018
    it 'returns single non JSON accept as is' do
      headers = @header_selector.select_headers(
        ['text/html'],
        'application/json',
        false
      )
      _(headers['Accept']).must_equal('text/html')
    end

    # bhv: headers026
    it 'should join non JSON types in declaration order' do
      headers = @header_selector.select_headers(
        %w[image/jpeg image/png application/json],
        'application/json',
        false
      )
      _(headers['Accept']).must_equal('image/jpeg, image/png, application/json')
    end

    # bhv: headers003
    it 'does not reorder or prioritize JSON types' do
      headers = @header_selector.select_headers(
        %w[text/html application/vnd.api+json application/json],
        'application/json',
        false
      )
      _(headers['Accept']).must_equal('text/html, application/vnd.api+json, application/json')
    end

    # bhv: headers010
    it 'filters out empty entries' do
      headers = @header_selector.select_headers(
        ['', 'application/json', nil],
        'application/json',
        false
      )
      _(headers['Accept']).must_equal('application/json')
    end

    # bhv: headers008
    it 'drops whitespace only entries' do
      headers = @header_selector.select_headers(
        ['   ', 'application/json'],
        'application/json',
        false
      )
      _(headers['Accept']).must_equal('application/json')
    end
  end

  describe '#select_accept_header (private)' do
    # bhv: headers005
    it 'does not set Accept header for null accepts' do
      _(@header_selector.send(:select_accept_header, nil)).must_be_nil
    end

    # bhv: headers029
    it 'the Accept header is empty when every entry is blank' do
      _(@header_selector.send(:select_accept_header, ['', nil])).must_equal('')
    end

    # bhv: headers027
    it 'returns empty string for empty accept array' do
      _(@header_selector.send(:select_accept_header, [])).must_equal('')
    end

    # bhv: headers023
    it 'a single accept value is used as the Accept header' do
      _(@header_selector.send(:select_accept_header, ['application/json'])).must_equal('application/json')
    end

    # bhv: headers011
    it 'joins media types in declaration order with a comma' do
      result = @header_selector.send(:select_accept_header, %w[image/jpeg image/png application/json])
      _(result).must_equal('image/jpeg, image/png, application/json')
    end

    # bhv: headers032
    it 'the Accept header lists media types without quality weights' do
      result = @header_selector.send(:select_accept_header, %w[text/html text/plain])
      _(result).must_equal('text/html, text/plain')
      _(result).wont_include('q=')
    end
  end
end
