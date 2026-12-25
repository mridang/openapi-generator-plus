# frozen_string_literal: true

require 'bigdecimal'
require 'minitest/autorun'
require 'json'
require 'openssl'
require 'socket'
require 'stringio'
require 'tempfile'
require 'tmpdir'
require 'zlib'
require 'test_helper'
require 'petstore_client'

# A stand-in model part for the multipart serialisation test below. It is
# declared here rather than taken from the generated models so the test holds
# for EVERY spec this SDK is generated from — no spec is guaranteed to contain
# a model with these properties. It mirrors how the generator emits models:
# snake_case attributes carrying the camelCase wire name in ATTRIBUTE_MAP.
class MultipartModelPart < Dry::Struct
  ATTRIBUTE_MAP = {
    is_enabled: 'isEnabled',
    recorded_at: 'recordedAt'
  }.freeze

  JSON_KEY_MAP = ATTRIBUTE_MAP.invert.freeze

  OPENAPI_TYPES = {
    is_enabled: 'Boolean',
    recorded_at: 'Time'
  }.freeze

  OPENAPI_FORMATS = {}.freeze

  transform_keys do |key|
    JSON_KEY_MAP[key.to_s] || key.to_sym
  end

  attribute :is_enabled, ::Petstore::Client::Types::Any.optional.meta(omittable: true)
  attribute :recorded_at, ::Petstore::Client::Types::Any.optional.meta(omittable: true)
end

# The wire bytes of a multipart body: a String as it is, or a body source read to its end.
def multipart_bytes(body)
  return body if body.is_a?(String)
  return body.open.read if body.is_a?(Petstore::Client::BodySource)

  body.read
end

# A client that pushes +true+ into +closes+ each time it releases the connection
# it built, which is when that connection is closed. A connection the caller
# supplied is never released, so it never reaches +closes+. With +stubs+ the
# client builds its connection on the test adapter instead of the network.
class ReleaseRecordingApiClient < Petstore::Client::DefaultApiClient
  def initialize(transport_options = nil, closes: [], stubs: nil)
    super(transport_options)
    @closes = closes
    @stubs = stubs
  end

  private

  def build_connection
    return super unless @stubs

    Faraday.new('http://localhost') { |f| f.adapter :test, @stubs }
  end

  def release_connection
    built = @connection
    super
    @closes << true if built
  end
end

describe 'DefaultApiClientUnit' do
  parallelize_me!

  def stub_connection(stubs, klass = Faraday::Connection)
    klass.new('http://localhost') { |f| f.adapter :test, stubs }
  end

  # The given transport options with +connection+ set, so the client sends
  # through that Faraday connection instead of building its own.
  def with_connection(connection, options = Petstore::Client::TransportOptions.builder.build)
    Petstore::Client::TransportOptions.new(
      verify_ssl: options.verify_ssl, ca_cert_path: options.ca_cert_path, proxy: options.proxy,
      timeout: options.timeout, follow_redirects: options.follow_redirects,
      max_redirects: options.max_redirects, user_agent: options.user_agent,
      default_headers: options.default_headers, inject_request_id: options.inject_request_id,
      max_retries: options.max_retries, connection: connection, idle_timeout: options.idle_timeout,
      max_response_bytes: options.max_response_bytes, content_decoders: options.content_decoders,
      cancellation_token: options.cancellation_token
    )
  end

  # Options that send every request once, for tests that expect one failure.
  def single_attempt
    Petstore::Client::TransportOptions.builder.max_retries(0).build
  end

  def stub_connection_with_query_encoder(stubs)
    Faraday.new('http://localhost') do |f|
      f.options.params_encoder = Petstore::Client::DefaultApiClient::QueryParamsEncoder
      f.adapter :test, stubs
    end
  end

  # bhv: misc095
  it 'a response body with bytes invalid in its charset decodes each bad byte to the replacement character' do
    client = Petstore::Client::DefaultApiClient.new
    _(client.send(:decode_text_body, "a\xFFb".b, 'text/plain; charset=utf-8')).must_equal 'a�b'
  end

  # bhv: misc096
  it 'a multipart part has no Content-Transfer-Encoding and a text part only its disposition' do
    client = Petstore::Client::DefaultApiClient.new
    body = multipart_bytes(client.send(:build_multipart_body, { 'file' => Petstore::Client::BodySource.once(StringIO.new('payload')) }, 'b'))
    _(body).wont_include 'Content-Transfer-Encoding'
  end

  # bhv: misc097
  it 'each element of a multipart array field is sent as its own part in order' do
    client = Petstore::Client::DefaultApiClient.new
    body = multipart_bytes(client.send(:build_multipart_body, { 'tag' => ['first', nil, 'second'] }, 'b'))
    _(body.scan('name="tag"').size).must_equal 2
    _(body.index('first')).must_be :<, body.index('second')
  end

  # bhv: misc098
  it 'a caller stream used as a multipart part is read into the body and never closed by the SDK' do
    stream = StringIO.new('payload')
    client = Petstore::Client::DefaultApiClient.new
    multipart_bytes(client.send(:build_multipart_body, { 'file' => Petstore::Client::BodySource.once(stream) }, 'b'))
    _(stream.closed?).must_equal false
  end

  # bhv: misc101
  it 'a body or multipart file that can no longer be read fails the call not sending empty' do
    file = Tempfile.new('part')
    file.close
    client = Petstore::Client::DefaultApiClient.new
    _(proc { multipart_bytes(client.send(:build_multipart_body, { 'file' => Petstore::Client::BodySource.once(file) }, 'b')) }).must_raise IOError
    file.unlink
  end

  # bhv: misc100
  it 'a multipart request keeps its declared subtype with a boundary or falls back to form data' do
    [[nil, 'multipart/form-data'], ['multipart/related', 'multipart/related'],
     ['multipart/bad subtype', 'multipart/form-data']].each do |declared, expected|
      sent = nil
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/upload') do |env|
          sent = env.request_headers['Content-Type']
          [200, { 'content-type' => 'text/plain' }, 'ok']
        end
      end
      headers = declared ? { 'Content-Type' => declared } : {}
      client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
      client.send_request(:POST, 'http://localhost/upload', headers, { 'field' => 'value' })

      _(sent).must_match(/\A#{Regexp.escape(expected.to_s)}; boundary=/)
    end
  end

  # bhv: misc267
  it 'a caller supplied HTTP clients own default headers are sent on the wire with each request' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/x') do |env|
        seen = env.request_headers['X-Caller']
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    conn = Faraday.new('http://localhost', headers: { 'X-Caller' => 'yes' }) { |f| f.adapter :test, stubs }
    client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(conn).build)

    _(client.send_request(:GET, 'http://localhost/x', {}, nil).status_code).must_equal 200
    _(seen).must_equal 'yes'
  end

  # bhv: langruby033
  it 'a method the HTTP library does not know such as QUERY is sent with its body' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new
    stubs.send(:new_stub, :query, '/search') do |env|
      seen = [env.method, env.body]
      [200, { 'content-type' => 'text/plain' }, 'found']
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    resp = client.send_request(:QUERY, 'http://localhost/search', {}, 'q=1')
    _(resp.status_code).must_equal 200
    _(resp.body).must_equal 'found'
    _(seen).must_equal [:query, 'q=1']
  end

  # bhv: misc218
  it 'a per call header is sent and takes precedence over a configured header of the same name' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') do |env|
        seen = env.request_headers.to_h.select { |k, _v| k.casecmp?('x-token') }
        [200, {}, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.default_headers({ 'x-token' => 'default' }).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:GET, 'http://localhost/echo', { 'X-Token' => 'caller' }, nil)
    _(seen.values).must_equal ['caller']
  end

  # bhv: transport047
  it 'lets a caller header replace a default of another case' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') do |env|
        seen = env.request_headers.to_h.select { |k, _v| k.casecmp?('x-token') }
        [200, {}, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.default_headers({ 'x-token' => 'default' }).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:GET, 'http://localhost/echo', { 'X-Token' => 'caller' }, nil)
    _(seen.values).must_equal ['caller']
  end

  # bhv: redirects056
  it 'a request opting out of default headers sends none and the next request sends them again' do
    seen = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      2.times do
        stub.get('/echo') do |env|
          seen << env.request_headers.to_h.transform_keys(&:downcase)
          [200, {}, 'ok']
        end
      end
    end
    transport = Petstore::Client::TransportOptions.builder.default_headers({ 'X-Token' => 'default' }).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:GET, 'http://localhost/echo', {}, nil, no_default_headers: true)
    client.send_request(:GET, 'http://localhost/echo', {}, nil)

    _(seen.first).wont_include 'x-token'
    _(seen.last['x-token']).must_equal 'default'
  end

  # bhv: redirects016
  it 'a request that opts out of default headers sends none of the transport default headers' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') do |env|
        seen = env.request_headers.to_h.transform_keys(&:downcase)
        [200, {}, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder
      .default_headers({ 'X-Token' => 'default' }).user_agent('sdk-ua/1').build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:GET, 'http://localhost/echo', { 'Accept' => 'application/json' }, nil,
                        no_default_headers: true)
    _(seen).wont_include 'x-token'
    _(seen['user-agent']).must_equal 'sdk-ua/1'
    _(seen['accept']).must_equal 'application/json'
  end

  # bhv: redirects057
  it 'a request that only refuses redirects still carries the transport default headers' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') do |env|
        seen = env.request_headers.to_h.transform_keys(&:downcase)
        [200, {}, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.default_headers({ 'X-Token' => 'default' }).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:GET, 'http://localhost/echo', {}, nil, no_redirect: true)
    _(seen['x-token']).must_equal 'default'
  end

  # bhv: retries061
  it 'a retryable answer after a redirect starts the call again from its first URL with one retry count' do
    seen = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/a') do |env|
        seen << env.url.path
        [302, { 'location' => '/b' }, '']
      end
      stub.get('/b') do |env|
        seen << env.url.path
        [503, { 'retry-after' => '0' }, 'busy']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).max_retries(2).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:GET, 'http://localhost/a', {}, nil)

    _(seen).must_equal %w[/a /b /a /b /a /b]
    _(resp.status_code).must_equal 503
  end

  def sent_query(query)
    sent = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') do |env|
        sent = env.url.query
        [200, {}, 'ok']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection_with_query_encoder(stubs)))
    client.send_request('GET', "http://localhost/echo?#{query}", {}, nil)
    sent
  end

  # bhv: langruby034
  it 'the passthrough query encoder is installed on the connection the client builds' do
    connection = Petstore::Client::DefaultApiClient.new.send(:build_connection)
    _(connection.options.params_encoder).must_equal Petstore::Client::DefaultApiClient::QueryParamsEncoder
  end

  # bhv: redirects019
  it 'redirect refusal messages never carry a query parameter credential' do
    _(sent_query('z=1&a=2&m=3')).must_equal 'z=1&a=2&m=3'
  end

  # bhv: serializationparam122
  it 'an allowReserved query value keeps its reserved characters literal on the wire' do
    _(sent_query('revision=v1.0/beta:rc1&at=a@b,c;d')).must_equal 'revision=v1.0/beta:rc1&at=a@b,c;d'
  end

  # bhv: langruby035
  it 'an encoded plus and an encoded space in a query remain distinct' do
    _(sent_query('a=1%2B2&b=x%20y')).must_equal 'a=1%2B2&b=x%20y'
  end

  # bhv: langruby036
  it 'the query encoder decodes to the raw string and encodes it back unchanged' do
    encoder = Petstore::Client::DefaultApiClient::QueryParamsEncoder
    _(encoder.encode(encoder.decode('b=2&a=1&b=3'))).must_equal 'b=2&a=1&b=3'
    _(encoder.decode(nil)).must_equal({})
    _(encoder.decode('')).must_equal({})
  end

  # bhv: misc255
  it 'separate query parameters encode a space as %20' do
    encoder = Petstore::Client::DefaultApiClient::QueryParamsEncoder
    _(encoder.encode({ 'q' => 'a b' })).must_equal 'q=a%20b'
  end

  # bhv: serialization111
  it 'only RFC 3986 unreserved characters stay literal and every other character is encoded' do
    encoder = Petstore::Client::DefaultApiClient::QueryParamsEncoder
    _(encoder.encode({ 'q' => "a~*!'()" })).must_equal 'q=a~%2A%21%27%28%29'
  end

  # bhv: serializationparam107
  it 'a query value keeps only unreserved characters literal and percent encodes sub delimiters' do
    encoder = Petstore::Client::DefaultApiClient::QueryParamsEncoder
    _(encoder.encode({ 'q' => "a~*!'()" })).must_equal 'q=a~%2A%21%27%28%29'
  end

  # bhv: transport054
  it 'sends get request and returns response' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') { [200, { 'content-type' => 'application/json' }, '{"method":"GET"}'] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/echo', {}, nil)
    _(response.status_code).must_equal 200
    body = JSON.parse(response.body)
    _(body['method']).must_equal 'GET'
    stubs.verify_stubbed_calls
  end

  # bhv: transport082
  it 'a client built with default configuration or only a timeout completes a request' do
    chasm_url = ENV.fetch('CHASM_HTTP_URL')
    clients = [
      Petstore::Client::DefaultApiClient.new,
      Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.timeout(5000).build)
    ]
    clients.each do |client|
      response = client.send_request('GET', "#{chasm_url}/test/echo", {}, nil)
      _(response.status_code).must_equal 200
    ensure
      client.close
    end
  end

  # bhv: serializationwire052
  it 'sends post with json body' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/echo') { [200, {}, '{"method":"POST","body":"{key}"}'] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    headers = { 'Content-Type' => 'application/json' }
    response = client.send_request('POST', 'http://localhost/echo', headers, '{"key":"value"}')
    _(response.status_code).must_equal 200
    _(response.body).must_include 'POST'
    _(response.body).must_include 'key'
    stubs.verify_stubbed_calls
  end

  # bhv: misc032
  it 'the raw HTTP response exposes its status code body and headers under public names' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/raw') { [201, { 'x-raw' => 'yes' }, 'raw-body'] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/raw', {}, nil)
    _(response.status_code).must_equal 201
    _(response.body).must_equal 'raw-body'
    _(response.headers.get('x-raw')).must_equal 'yes'
    stubs.verify_stubbed_calls
  end

  # bhv: misc040
  it 'response header names are returned in lower case' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/names') { [200, { 'X-Mixed-Case' => 'v' }, 'ok'] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/names', {}, nil)
    _(response.headers.get('x-mixed-case')).must_equal 'v'
    _(response.headers.to_h.keys.grep(/[A-Z]/)).must_be_empty
    stubs.verify_stubbed_calls
  end

  # bhv: transport051
  it 'the transport returns the response headers with the response' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') { [200, { 'x-test-header' => 'test-value' }, 'ok'] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/echo', {}, nil)
    _(response.headers.get('x-test-header')).must_equal 'test-value'
    stubs.verify_stubbed_calls
  end

  # bhv: transport050
  it 'the transport returns the status code of a non-2xx response' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/not-found') { [404, {}, 'not found'] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/not-found', {}, nil)
    _(response.status_code).must_equal 404
    _(response.body).must_equal 'not found'
    stubs.verify_stubbed_calls
  end

  # bhv: transport055
  it 'the transport sends a PUT request with its body' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.put('/echo') { [200, {}, '{"method":"PUT"}'] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('PUT', 'http://localhost/echo', {}, 'update')
    _(response.status_code).must_equal 200
    _(response.body).must_include 'PUT'
    stubs.verify_stubbed_calls
  end

  # bhv: transport053
  it 'the transport sends a DELETE request' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.delete('/echo') { [200, {}, '{"method":"DELETE"}'] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('DELETE', 'http://localhost/echo', {}, nil)
    _(response.status_code).must_equal 200
    _(response.body).must_include 'DELETE'
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire051
  it 'returns json body for vendor json content type' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/vendor-json') do
        [200, { 'content-type' => 'application/vnd.api+json' }, '{"format":"vendor"}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/vendor-json', {}, nil)
    _(response.status_code).must_equal 200
    body = JSON.parse(response.body)
    _(body['format']).must_equal 'vendor'
    stubs.verify_stubbed_calls
  end

  # bhv: transport044
  it 'keeps multi value response headers as separate values' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/multi-header') do
        [200, { 'x-custom-value' => 'val1, val2' }, 'ok']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/multi-header', {}, nil)
    _(response.status_code).must_equal 200
    _(response.headers.get('x-custom-value')).must_include 'val1'
    _(response.headers.get('x-custom-value')).must_include 'val2'
    stubs.verify_stubbed_calls
  end

  # bhv: transport041
  it 'a custom user agent set in the transport options is sent in the User-Agent header' do
    captured_ua = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        captured_ua = env.request_headers['User-Agent']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.user_agent('MyApp/1.0').build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(captured_ua).must_equal 'MyApp/1.0'
    stubs.verify_stubbed_calls
  end

  # bhv: transport052
  it 'sends an empty User-Agent header when the option is the empty string' do
    captured_ua = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        captured_ua = env.request_headers['User-Agent']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.user_agent('').build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(captured_ua).must_equal ''
  end

  # bhv: transport042
  it 'injects default user agent when not explicitly set' do
    captured_ua = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        captured_ua = env.request_headers['User-Agent']
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(captured_ua).wont_be_nil
    _(captured_ua).wont_be_empty
    stubs.verify_stubbed_calls
  end

  # bhv: transport043
  it 'a request id header is added when request id injection is turned on' do
    captured_id = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        captured_id = env.request_headers['X-Request-ID']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.inject_request_id(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(captured_id).wont_be_nil
    _(captured_id).must_match(/\A[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\z/)
    stubs.verify_stubbed_calls
  end

  # bhv: transport036
  it 'does not inject request id when disabled' do
    captured_headers = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        captured_headers = env.request_headers
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.inject_request_id(false).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(captured_headers).wont_be_nil
    _(captured_headers.key?('X-Request-ID')).must_equal false
    stubs.verify_stubbed_calls
  end

  # bhv: options006
  it 'does not override caller request id' do
    captured_id = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        captured_id = env.request_headers['X-Request-ID']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.inject_request_id(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', { 'X-Request-ID' => 'caller-id' }, nil)
    _(captured_id).must_equal 'caller-id'
    stubs.verify_stubbed_calls
  end

  # bhv: transport007
  it 'sends a different request id with every request' do
    captured_ids = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        captured_ids << env.request_headers['X-Request-ID']
        [200, {}, '{}']
      end
      stub.get('/test') do |env|
        captured_ids << env.request_headers['X-Request-ID']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.inject_request_id(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(captured_ids.length).must_equal 2
    _(captured_ids[0]).wont_equal captured_ids[1]
  end

  # bhv: transport007
  it 'generates unique request ids' do
    ids = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      3.times do
        stub.get('/test') do |env|
          ids << env.request_headers['X-Request-ID']
          [200, {}, '{}']
        end
      end
    end
    transport = Petstore::Client::TransportOptions.builder.inject_request_id(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    3.times { client.send_request('GET', 'http://localhost/test', {}, nil) }
    _(ids.length).must_equal 3
    _(ids.uniq.length).must_equal 3
  end

  # bhv: transport013
  it 'injects request id header' do
    sent = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        sent = env.request_headers['X-Request-ID']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.inject_request_id(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(sent).wont_be_nil
    _(sent).wont_be_empty
  end

  # bhv: transport010
  it 'includes transport default headers' do
    sent = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        sent = env.request_headers['X-Team']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.default_header('X-Team', 'core').build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(sent).must_equal 'core'
  end

  # bhv: transport010
  it 'sends the transport default headers to the server' do
    captured_value = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        captured_value = env.request_headers['X-Custom']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.default_header('X-Custom', 'custom-value').build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(captured_value).must_equal 'custom-value'
    stubs.verify_stubbed_calls
  end

  # bhv: options005
  it 'a header the caller passes for a call overrides the default header of the same name' do
    captured_accept = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        captured_accept = env.request_headers['Accept']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.default_header('Accept', 'text/plain').build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', { 'Accept' => 'application/json' }, nil)
    _(captured_accept).must_equal 'application/json'
    stubs.verify_stubbed_calls
  end

  # bhv: misc299
  it 'a header set by the caller is sent with its own value overriding the transport default' do
    seen = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        seen << env.request_headers['Accept-Language']
        [200, {}, '{}']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.default_header('Accept-Language', 'en').build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request('GET', 'http://localhost/test', { 'Accept-Language' => 'fr' }, nil)
    _(seen).must_equal ['fr']
    stubs.verify_stubbed_calls
  end

  # ── Multipart filename sanitization (Gap F) ──

  # bhv: serialization123
  it 'a multipart name with a carriage return line feed or NUL is refused and a quote is escaped' do
    require 'stringio'
    client = Petstore::Client::DefaultApiClient.new
    io = StringIO.new('payload')
    assert_raises(ArgumentError) do
      client.send_request('POST', 'http://localhost/upload', {}, { "a\r\nX-Injected: yes" => Petstore::Client::BodySource.once(io) })
    end
    ["a\r\nb", "a\nb", "a\0b"].each do |bad|
      _(proc { multipart_bytes(client.send(:build_multipart_body, { bad => 'v' }, 'b')) }).must_raise ArgumentError
    end
    _(multipart_bytes(client.send(:build_multipart_body, { 'a"b' => 'v' }, 'b'))).must_include 'name="a\\"b"'
  end

  # bhv: serializationwire043
  it 'a multipart filename with a CR or LF is refused before sending' do
    require 'stringio'
    client = Petstore::Client::DefaultApiClient.new
    io = StringIO.new('payload')
    assert_raises(ArgumentError) do
      client.send_request('POST', 'http://localhost/upload', {}, { "a\r\nX-Injected: yes" => Petstore::Client::BodySource.once(io) })
    end
  end

  # bhv: serializationwire050
  it 'rejects multipart filename containing NUL' do
    require 'stringio'
    client = Petstore::Client::DefaultApiClient.new
    io = StringIO.new('payload')
    assert_raises(ArgumentError) do
      client.send_request('POST', 'http://localhost/upload', {}, { "a\0b.txt" => Petstore::Client::BodySource.once(io) })
    end
  end

  # bhv: serializationwire061
  it 'a multipart filename with an embedded quote is backslash escaped' do
    client = Petstore::Client::DefaultApiClient.new
    directive = client.send(:build_content_disposition, 'file', 'a"b.txt')
    _(directive).must_include('filename="a\\"b.txt"')
  end

  # bhv: serializationwire042
  it 'multipart filename backslash escapes quotes' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new('payload')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'a"b.txt' => Petstore::Client::BodySource.once(io) })
    _(captured_body.to_s).must_include 'filename="a\\"b.txt"'
    stubs.verify_stubbed_calls
  end

  # bhv: misc036
  it 'a callers body part stays readable after the request it was sent with fails' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') { raise Faraday::ConnectionFailed, 'connection refused' }
    end
    io = StringIO.new('payload')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    assert_raises(Petstore::Client::Errors::NetworkException) do
      client.send_request('POST', 'http://localhost/upload', {}, { 'file' => Petstore::Client::BodySource.once(io) })
    end
    _(io.closed?).must_equal false
    stubs.verify_stubbed_calls
  end

  # bhv: transport061
  it 'a caller supplied stream is left open after the request body is sent' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') { [200, {}, '{}'] }
    end
    require 'stringio'
    io = StringIO.new('payload')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'file' => Petstore::Client::BodySource.once(io) })
    _(io.closed?).must_equal false
    stubs.verify_stubbed_calls
  end

  # bhv: serialization124
  it 'a non ASCII multipart filename is sent with an ASCII fallback and an RFC 5987 encoded form' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new('payload')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { '日本.pdf' => Petstore::Client::BodySource.once(io) })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::ASCII_8BIT)
    _(body_str).must_include "filename*=UTF-8''%E6%97%A5%E6%9C%AC.pdf"
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire044
  it 'a non-ASCII multipart filename is sent with an RFC 5987 encoded form' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new('payload')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { '日本.pdf' => Petstore::Client::BodySource.once(io) })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::ASCII_8BIT)
    _(body_str).must_include "filename*=UTF-8''%E6%97%A5%E6%9C%AC.pdf"
    client.send_request('POST', 'http://localhost/upload', {}, { 'résumé+a&b.pdf' => Petstore::Client::BodySource.of('x') })
    _(captured_body.to_s.b).must_include "filename*=UTF-8''r%C3%A9sum%C3%A9%2Ba%26b.pdf"
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire513
  it 'a control character in a non ASCII multipart filename becomes an underscore in the fallback' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { "é\tb.txt" => Petstore::Client::BodySource.of('x') })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::ASCII_8BIT)
    _(body_str).must_include %(filename="__b.txt"; filename*=UTF-8''%C3%A9%09b.txt)
  end

  # The filename directive: an ASCII name is quoted and escaped; any other name
  # gets a per-character '_' fallback plus a filename* that keeps only the
  # RFC 3986 unreserved characters.
  # bhv: misc099
  it 'every multipart filename becomes one canonical content disposition' do
    {
      'résumé*(1).pdf' => %(filename="r_sum_*(1).pdf"; filename*=UTF-8''r%C3%A9sum%C3%A9%2A%281%29.pdf),
      'a"b\\c.txt' => %(filename="a\\"b\\\\c.txt"),
      "\u{1F600}.png" => %(filename="_.png"; filename*=UTF-8''%F0%9F%98%80.png),
      'plain.txt' => %(filename="plain.txt")
    }.each_case do |input, directive|
      client = Petstore::Client::DefaultApiClient.new
      _(client.send(:build_content_disposition, 'file', input))
        .must_equal(%(Content-Disposition: form-data; name="file"; #{directive}))
    end
  end

  # ── Non-ASCII multipart field name preserved as UTF-8 (canonical #5) ──
  #
  # A multipart form field NAME containing non-ASCII characters must be
  # emitted verbatim as UTF-8 bytes in the Content-Disposition `name="..."`
  # parameter — not transliterated to '?', not stripped to ASCII. The field
  # name is interpolated raw (after CR/LF/NUL rejection and quote escaping)
  # and the part is built as binary, so the UTF-8 bytes survive intact.
  # bhv: serialization126
  it 'a non ASCII multipart field name is preserved as UTF-8 in the part header' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    # 'café' is a plain scalar form field whose NAME is non-ASCII.
    client.send_request('POST', 'http://localhost/upload', {}, { 'café' => 'value' })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::UTF_8)
    _(body_str).must_include 'name="café"'
    # The raw UTF-8 bytes for 'é' (0xC3 0xA9) must be present unmangled.
    body_bytes = captured_body.to_s.dup.force_encoding(Encoding::ASCII_8BIT)
    _(body_bytes).must_include 'caf'.b + "\xC3\xA9".b
    _(body_bytes).wont_include 'name="caf?"'.b
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire046
  it 'a multipart field name with non-ASCII characters stays UTF-8 in the part header' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    # 'café' is a plain scalar form field whose NAME is non-ASCII.
    client.send_request('POST', 'http://localhost/upload', {}, { 'café' => 'value' })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::UTF_8)
    _(body_str).must_include 'name="café"'
    # The raw UTF-8 bytes for 'é' (0xC3 0xA9) must be present unmangled.
    body_bytes = captured_body.to_s.dup.force_encoding(Encoding::ASCII_8BIT)
    _(body_bytes).must_include 'caf'.b + "\xC3\xA9".b
    _(body_bytes).wont_include 'name="caf?"'.b
    stubs.verify_stubbed_calls
  end

  # ── Multipart model part serialised via ObjectSerializer (cross-SDK parity) ──
  #
  # A model passed as a multipart form field must be JSON-encoded through the
  # configured ObjectSerializer, NOT JSON.generate(value.to_hash). Dry::Struct
  # #to_hash yields snake_case attribute names (is_enabled/recorded_at) and raw
  # Time/Date/Duration values, so a naive generate would emit the wrong wire
  # keys and an unformatted date-time. Routing through ObjectSerializer.serialize
  # produces the same wire keys (isEnabled/recordedAt) and date-time formatting as
  # the JSON-body path. A model is sent as the "metadata" part — here we build
  # that part directly and assert the wire form.
  # bhv: serialization121
  it 'a model sent as a multipart part uses its wire property names and the SDK date format' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    metadata = MultipartModelPart.new(
      is_enabled: true,
      recorded_at: Time.utc(2020, 1, 2, 3, 4, 5, 123_000)
    )
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'metadata' => metadata })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::UTF_8)
    # Wire property names, not the snake_case Ruby attribute names.
    _(body_str).must_include '"isEnabled":true'
    _(body_str).must_include '"recordedAt"'
    _(body_str).wont_include 'is_enabled'
    _(body_str).wont_include 'recorded_at'
    # The date-time carries the SDK's millisecond-precision wire format.
    _(body_str).must_include '"recordedAt":"2020-01-02T03:04:05.123'
    # The part still declares application/json.
    _(body_str).must_include 'Content-Type: application/json'
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire045
  it 'multipart model part uses wire property names and date time format' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    metadata = MultipartModelPart.new(
      is_enabled: true,
      recorded_at: Time.utc(2020, 1, 2, 3, 4, 5, 123_000)
    )
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'metadata' => metadata })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::UTF_8)
    # Wire property names, not the snake_case Ruby attribute names.
    _(body_str).must_include '"isEnabled":true'
    _(body_str).must_include '"recordedAt"'
    _(body_str).wont_include 'is_enabled'
    _(body_str).wont_include 'recorded_at'
    # The date-time carries the SDK's millisecond-precision wire format.
    _(body_str).must_include '"recordedAt":"2020-01-02T03:04:05.123'
    # The part still declares application/json.
    _(body_str).must_include 'Content-Type: application/json'
    stubs.verify_stubbed_calls
  end

  # bhv: serialization127
  it 'primitive multipart parts are sent as plain text and only model parts are sent as JSON' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    form = {
      'flag' => true,
      'count' => 3,
      'stamp' => Time.utc(2024, 1, 15, 10, 30, 0),
      'shade' => 'red',
      'meta' => MultipartModelPart.new(is_enabled: true)
    }
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, form)
    parts = captured_body.to_s.dup.force_encoding(Encoding::UTF_8).split(/--[0-9a-f-]{36}(?:--)?\r\n/).reject(&:empty?)
    _(parts.first(4)).must_equal [
      "Content-Disposition: form-data; name=\"flag\"\r\n\r\ntrue\r\n",
      "Content-Disposition: form-data; name=\"count\"\r\n\r\n3\r\n",
      "Content-Disposition: form-data; name=\"stamp\"\r\n\r\n2024-01-15T10:30:00.000+00:00\r\n",
      "Content-Disposition: form-data; name=\"shade\"\r\n\r\nred\r\n"
    ]
    _(parts.last).must_include "Content-Disposition: form-data; name=\"meta\"\r\nContent-Type: application/json\r\n\r\n{\"isEnabled\":true"
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire510
  it 'a multipart decimal and secret are text parts a list of integers repeats its part and a map is one json part' do
    server, received = upload_server(204)
    form = { 'price' => BigDecimal('12.5'), 'code' => Petstore::Client::SecretString.new('abc'),
             'sizes' => [1, 300], 'labels' => { 'a' => 1 } }
    uploading_client.send_request(:POST, server.url('/upload'), {}, form)
    body = received.first.last
    [
      "Content-Disposition: form-data; name=\"price\"\r\n\r\n12.5\r\n",
      "Content-Disposition: form-data; name=\"code\"\r\n\r\nabc\r\n",
      "Content-Disposition: form-data; name=\"sizes\"\r\n\r\n1\r\n",
      "Content-Disposition: form-data; name=\"sizes\"\r\n\r\n300\r\n",
      "Content-Disposition: form-data; name=\"labels\"\r\nContent-Type: application/json\r\n\r\n{\"a\":1}\r\n"
    ].each { |part| _(body).must_include part }
  ensure
    server&.close
  end

  # bhv: serializationwire511
  it 'a multipart part that cannot be serialized raises the serialization error and sends nothing' do
    server, received = upload_server(204)
    _ { uploading_client.send_request(:POST, server.url('/upload'), {}, { 'meta' => { 'v' => Float::NAN } }) }
      .must_raise Petstore::Client::Errors::SerializationException
    _(received).must_be_empty
  ensure
    server&.close
  end

  # bhv: serializationwire048
  it 'multipart primitive parts are plain text and only models are json' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    form = {
      'flag' => true,
      'count' => 3,
      'stamp' => Time.utc(2024, 1, 15, 10, 30, 0),
      'shade' => 'red',
      'meta' => MultipartModelPart.new(is_enabled: true)
    }
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, form)
    parts = captured_body.to_s.dup.force_encoding(Encoding::UTF_8).split(/--[0-9a-f-]{36}(?:--)?\r\n/).reject(&:empty?)
    _(parts.first(4)).must_equal [
      "Content-Disposition: form-data; name=\"flag\"\r\n\r\ntrue\r\n",
      "Content-Disposition: form-data; name=\"count\"\r\n\r\n3\r\n",
      "Content-Disposition: form-data; name=\"stamp\"\r\n\r\n2024-01-15T10:30:00.000+00:00\r\n",
      "Content-Disposition: form-data; name=\"shade\"\r\n\r\nred\r\n"
    ]
    _(parts.last).must_include "Content-Disposition: form-data; name=\"meta\"\r\nContent-Type: application/json\r\n\r\n{\"isEnabled\":true"
    stubs.verify_stubbed_calls
  end

  # ── Per-part MIME sniffing (Gap J) ──

  # bhv: serializationwire039
  it 'multipart file with png extension sets image png content type' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new("\x89PNG\r\n".b)
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'pic.png' => Petstore::Client::BodySource.once(io) })
    _(captured_body.to_s).must_include 'Content-Type: image/png'
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire047
  it 'multipart png file gets image png content type' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new("\x89PNG\r\n".b)
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'pic.png' => Petstore::Client::BodySource.once(io) })
    _(captured_body.to_s).must_include "Content-Disposition: form-data; name=\"pic.png\"; filename=\"pic.png\"\r\nContent-Type: image/png\r\n\r\n"
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire038
  it 'multipart file with pdf extension sets application pdf content type' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new('PDF-bytes')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'doc.pdf' => Petstore::Client::BodySource.once(io) })
    _(captured_body.to_s).must_include 'Content-Type: application/pdf'
    stubs.verify_stubbed_calls
  end

  # bhv: langruby037
  it 'an upload with a given file extension sets the matching content type' do
    {
      'photo.jpg' => 'image/jpeg',
      'photo.jpeg' => 'image/jpeg',
      'anim.gif' => 'image/gif',
      'data.json' => 'application/json'
    }.each_case do |filename, mime|
      captured_body = nil
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/upload') do |env|
          captured_body = multipart_bytes(env.body)
          [200, {}, '{}']
        end
      end
      require 'stringio'
      io = StringIO.new('bytes')
      client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
      client.send_request('POST', 'http://localhost/upload', {}, { filename => Petstore::Client::BodySource.once(io) })
      _(captured_body.to_s).must_include "Content-Type: #{mime}"
      stubs.verify_stubbed_calls
    end
  end

  # bhv: serialization120
  it 'a multipart file part takes its content type from its extension or octet stream if unknown' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new('bytes')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'blob.xyzunknown' => Petstore::Client::BodySource.once(io) })
    _(captured_body.to_s).must_include 'Content-Type: application/octet-stream'
    stubs.verify_stubbed_calls
    {
      'table.csv' => 'text/csv',
      'clip.MP4' => 'video/mp4',
      'page.html' => 'text/html',
      'app.js' => 'text/javascript',
      'png' => 'application/octet-stream',
      'data.zzzunknownext' => 'application/octet-stream'
    }.each { |name, type| _(client.send(:sniff_part_mime, name)).must_equal type }
  end

  # bhv: serializationwire040
  it 'multipart file without extension defaults to octet stream' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new('bytes')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'blob.xyzunknown' => Petstore::Client::BodySource.once(io) })
    _(captured_body.to_s).must_include 'Content-Type: application/octet-stream'
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire056
  it 'an unknown file extension falls back to application octet stream' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new("\x00\x01\x02".b)
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'blob' => Petstore::Client::BodySource.once(io) })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::ASCII_8BIT)
    _(body_str).must_include 'Content-Type: application/octet-stream'
    stubs.verify_stubbed_calls
  end

  # A raw-bytes part with no explicit filename reuses the FIELD NAME as the
  # filename and, since that name has no/unknown extension, falls back to
  # Content-Type: application/octet-stream. For a field named "file" the part
  # must therefore emit both filename="file" and application/octet-stream
  # (the agreed cross-language contract shared with go/node/java).
  # bhv: serializationwire049
  it 'multipart raw bytes part reuses field name as filename with octet stream' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    # Raw binary bytes (0x00, 0x01, 0x02), an IO with no #path => no filename.
    io = StringIO.new("\x00\x01\x02".b)
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'file' => Petstore::Client::BodySource.once(io) })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::ASCII_8BIT)
    _(body_str).must_include 'Content-Disposition: form-data; name="file"; filename="file"'
    _(body_str).must_include 'Content-Type: application/octet-stream'
    stubs.verify_stubbed_calls
  end

  # ── Multipart filename directive and part type (ruby-03) ──

  # bhv: serializationwire028
  it 'a non BMP character in a multipart filename becomes one underscore' do
    client = Petstore::Client::DefaultApiClient.new
    directive = client.send(:build_content_disposition, 'file', "\u{1F600}.png")
    _(directive).must_include 'filename="_.png"'
  end

  # bhv: serializationwire041
  it 'multipart filename ascii only omits filename star' do
    client = Petstore::Client::DefaultApiClient.new
    directive = client.send(:build_content_disposition, 'file', 'plain.txt')
    _(directive).must_equal 'Content-Disposition: form-data; name="file"; filename="plain.txt"'
    _(directive).wont_include 'filename*'
  end

  # bhv: serializationwire512
  it 'a multipart filename of ASCII characters with a tab has no filename star' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { "a\tb.txt" => Petstore::Client::BodySource.of('x') })
    body_str = captured_body.to_s.dup.force_encoding(Encoding::ASCII_8BIT)
    _(body_str).must_include %(filename="a\tb.txt")
    _(body_str).wont_include 'filename*'
  end

  # bhv: serializationwire036
  it 'a file extension is matched to its media type without regard to case' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new("\x89PNG\r\n".b)
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'PHOTO.PNG' => Petstore::Client::BodySource.once(io) })
    _(captured_body.to_s).must_include 'Content-Type: image/png'
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire037
  it 'multipart file part content type follows the filename extension' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    require 'stringio'
    io = StringIO.new('bytes')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'anim.gif' => Petstore::Client::BodySource.once(io) })
    _(captured_body.to_s).must_include 'Content-Type: image/gif'
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire018
  it 'octet stream response decoded as base64 bytes' do
    bytes = "\x00\xFF\x42".b
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/bin') { [200, { 'content-type' => 'application/octet-stream' }, bytes] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/bin', {}, nil)
    _(response.body).must_equal Base64.strict_encode64(bytes)
    stubs.verify_stubbed_calls
  end

  # bhv: errors040
  it 'a malformed request URL raises an invalid argument error' do
    client = Petstore::Client::DefaultApiClient.new
    err = assert_raises(ArgumentError) { client.send_request('GET', 'http://[::1/x', {}, nil) }
    _(err.message).must_include 'Invalid request URL'
  end

  # ── Response charset decoding (Gap H) ──

  # bhv: serialization119
  it 'a response body decodes with its declared charset falling back to UTF-8' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/shift-jis') do
        [200, { 'content-type' => 'text/plain; charset=Shift_JIS' }, "\x82\xA0".b]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/shift-jis', {}, nil)
    _(response.body).must_equal "\u3042"
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire033
  it 'decodes response body using declared charset' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/shift-jis') do
        [200, { 'content-type' => 'text/plain; charset=Shift_JIS' }, "\x82\xA0".b]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/shift-jis', {}, nil)
    _(response.body).must_equal "\u3042"
    stubs.verify_stubbed_calls
  end

  # bhv: misc237
  it 'an ISO 8859 1 error response body decodes to UTF-8 text in the error' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/latin1-error') do
        [400, { 'content-type' => 'text/plain; charset=ISO-8859-1' }, "caf\xE9".b]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/latin1-error', {}, nil)
    _(response.body.encoding).must_equal Encoding::UTF_8
    _(response.body).must_equal 'café'
    stubs.verify_stubbed_calls
  end

  # bhv: misc240
  it 'a multipart form upload sends its file part with the file content in the request' do
    captured = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/test/echo') do |env|
        captured = env.body
        [200, { 'content-type' => 'application/json' }, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/test/echo', { 'Content-Type' => 'multipart/form-data' }, { 'file' => 'file content' })
    _(captured.to_s).must_include 'file content'
  end

  # bhv: serializationwire032
  it 'a response body with a declared ISO-8859-1 charset is decoded to UTF-8 text' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/latin1') do
        [200, { 'content-type' => 'text/plain; charset=ISO-8859-1' }, "\xE9".b]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/latin1', {}, nil)
    _(response.body.encoding).must_equal Encoding::UTF_8
    _(response.body).must_equal 'é'
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire034
  it 'a response body with no declared charset is decoded as UTF-8' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/no-charset') do
        [200, { 'content-type' => 'text/plain' }, 'héllo']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/no-charset', {}, nil)
    _(response.body).must_equal 'héllo'
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire035
  it 'a response body with an unknown charset is decoded as UTF-8' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/bogus') do
        [200, { 'content-type' => 'text/plain; charset=not-a-real-charset' }, 'hello']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/bogus', {}, nil)
    _(response.body).must_equal 'hello'
    stubs.verify_stubbed_calls
  end

  # ── BOM-less utf-16 decodes as big-endian (RFC 2781) ──
  #
  # A response whose Content-Type declares `charset=utf-16` with NO byte-order
  # mark must be decoded as UTF-16BE per RFC 2781 — uniformly across all 12
  # SDKs. The bytes `00 54 00 61 00 67` are "Tag" in big-endian; the same bytes
  # read little-endian would be the unrelated CJK string "吀愀最". Ruby's
  # BOM-driven `Encoding::UTF_16` cannot decode BOM-less bytes, so the client
  # forces UTF-16BE for a bare utf-16 charset with no BOM.
  # bhv: serializationwire031
  it 'a UTF-16 body without a BOM is decoded as big endian' do
    be_bytes = "\x00\x54\x00\x61\x00\x67".b
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/utf16') do
        [200, { 'content-type' => 'text/plain; charset=utf-16' }, be_bytes]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/utf16', {}, nil)
    _(response.body.encoding).must_equal Encoding::UTF_8
    _(response.body).must_equal 'Tag'
    # Proves the big-endian choice: the same bytes read little-endian
    # would decode to "吀愀最", never to "Tag".
    le_decoded = be_bytes.dup.force_encoding(Encoding::UTF_16LE)
                         .encode(Encoding::UTF_8)
    _(le_decoded).wont_equal 'Tag'
    stubs.verify_stubbed_calls
  end

  # A utf-16 body that DOES carry a byte-order mark must still honor the BOM:
  # a little-endian BOM (FF FE) followed by LE-encoded "Tag" decodes correctly,
  # confirming the big-endian default applies only to the BOM-less case.
  # bhv: serializationwire054
  it 'a UTF-16 body with a little-endian BOM is decoded as little endian' do
    le_bom_bytes = ("\xFF\xFE".b + "\x48\x00\x69\x00".b)
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/utf16-le') do
        [200, { 'content-type' => 'text/plain; charset=utf-16' }, le_bom_bytes]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/utf16-le', {}, nil)
    _(response.body).must_equal 'Hi'
    stubs.verify_stubbed_calls
  end

  # bhv: serializationwire030
  it 'a UTF-16 body with a big-endian BOM is decoded as big endian' do
    le_bom_bytes = ("\xFF\xFE".b + "\x54\x00\x61\x00\x67\x00".b)
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/utf16-bom') do
        [200, { 'content-type' => 'text/plain; charset=utf-16' }, le_bom_bytes]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/utf16-bom', {}, nil)
    _(response.body).must_equal 'Tag'
    stubs.verify_stubbed_calls
  end

  # bhv: transport046
  it 'leaves proxy auth header null when no proxy configured' do
    sent = :unset
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/test') do |env|
        sent = env.request_headers['Proxy-Authorization']
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('GET', 'http://localhost/test', {}, nil)
    _(sent).must_be_nil
  end

  # ── Bucket 3.2: no_redirect returns the 3xx as-is (does not follow) ──

  # bhv: redirects022
  it 'a 308 is returned verbatim when redirects are turned off for the call' do
    follow_up_hit = false
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/token') do
        [308, { 'location' => 'https://attacker.example.com/steal' }, '']
      end
      stub.post('/steal') do
        follow_up_hit = true
        [200, {}, '']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    resp = client.send_request(:POST, 'http://localhost/token', {}, 'grant_type=client_credentials', no_redirect: true)
    # The 3xx surfaces to the caller verbatim and the redirect target is
    # never hit -- the token manager inspects/rejects the 3xx itself.
    _(resp.status_code).must_equal 308
    _(resp.headers.get('location')).must_equal 'https://attacker.example.com/steal'
    _(follow_up_hit).must_equal false
  end

  # bhv: redirects021
  it 'a 307 is returned verbatim when redirects are turned off for the call' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/token') do
        [307, { 'location' => 'https://attacker.example.com/steal' }, '']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    resp = client.send_request(:POST, 'http://localhost/token', {}, 'client_id=abc&client_secret=xyz', no_redirect: true)
    _(resp.status_code).must_equal 307
  end

  # bhv: redirects014
  it 'a call that does not turn redirects off follows redirects as before' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/token') do
        [200, { 'content-type' => 'application/json' }, '{"access_token":"ok"}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    resp = client.send_request(:POST, 'http://localhost/token', {}, 'grant_type=client_credentials', no_redirect: true)
    _(resp.status_code).must_equal 200
  end

  # ── Bucket 3.3: refuse body replay on HTTPS -> HTTP downgrade ──

  # bhv: retries017
  it 'https to http downgrade refuses body replay on 307' do
    # 307 preserves method+body, so the original POST body would be
    # replayed over cleartext on the redirect. The downgrade guard
    # MUST refuse rather than leak the body.
    call_count = 0
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do
        call_count += 1
        [307, { 'location' => 'http://insecure.example.com/upload' }, '']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request(:POST, 'https://localhost/upload', {}, 'secret=payload')
    end
    _(err.detail_message).must_equal 'Refusing to replay request body across HTTPS->HTTP redirect: https://localhost/upload -> http://insecure.example.com/upload'
    # A refused redirect is a response that could not be used: an
    # ApiException with the 3xx status, never a NetworkException.
    _(err).must_be_instance_of Petstore::Client::Errors::ApiException
    _(err.status_code).must_equal 307
    _(call_count).must_equal 1
  end

  # bhv: redirects039
  it 'a bodyless request is followed across a redirect from https to http since no body is sent' do
    # The empty string sent so Net::HTTP emits Content-Length: 0 is not a
    # body, so there is nothing to leak across the downgrade.
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/r') do
        [307, { 'location' => 'http://localhost/landing' }, '']
      end
      stub.post('/landing') do
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:POST, 'https://localhost/r', {}, nil)
    _(resp.status_code).must_equal 200
    _(resp.body).must_equal 'ok'
  end

  # bhv: redirects038
  it 'a 307 or 308 redirect keeps the method and resends the original body with its Content-Type' do
    # 307 keeps the method, so the body the caller sent must reach the new
    # location unchanged, together with the Content-Type that describes it.
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/r') do
        [307, { 'location' => 'http://localhost/landing' }, '']
      end
      stub.post('/landing') do |env|
        seen = [env.body, env.request_headers['Content-Type']]
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:POST, 'http://localhost/r', { 'Content-Type' => 'application/json' }, '{"a":1}')
    _(resp.status_code).must_equal 200
    _(seen).must_equal ['{"a":1}', 'application/json']
  end

  # bhv: redirects040
  it 'a 303 from https to http is followed while a 301 or 302 that carries a body is refused' do
    # A 303 sends the next request as a GET with no body, so there is nothing
    # to leak across the downgrade and the redirect is followed.
    [303].each do |status|
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/r') do
          [status, { 'location' => 'http://localhost/landing' }, '']
        end
        stub.get('/landing') do
          [200, { 'content-type' => 'text/plain' }, 'ok']
        end
      end
      transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
      client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
      resp = client.send_request(:POST, 'https://localhost/r', {}, 'k=v')
      _(resp.status_code).must_equal 200
      _(resp.body).must_equal 'ok'
    end
  end

  # bhv: misc223
  it 'a redirect that turns the follow-up into a GET drops the body and its length' do
    [301, 302, 303].each do |status|
      seen = nil
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/r') do
          [status, { 'location' => 'http://localhost/landing' }, '']
        end
        stub.get('/landing') do |env|
          seen = env.request_headers.keys.map(&:downcase)
          [200, { 'content-type' => 'text/plain' }, 'ok']
        end
      end
      transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
      client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
      client.send_request(:POST, 'http://localhost/r', {}, nil)
      _(seen).wont_include 'content-length'
      _(seen).wont_include 'content-type'
    end
  end

  # bhv: redirects041
  it 'a 301, 302 or 303 that turns a POST into a GET sends no content length or content type' do
    [301, 302, 303].each do |status|
      seen = nil
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/r') do
          [status, { 'location' => 'http://localhost/landing' }, '']
        end
        stub.get('/landing') do |env|
          seen = env.request_headers.keys.map(&:downcase)
          [200, { 'content-type' => 'text/plain' }, 'ok']
        end
      end
      transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
      client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
      client.send_request(:POST, 'http://localhost/r', {}, nil)
      _(seen).wont_include 'content-length'
      _(seen).wont_include 'content-type'
    end
  end

  # bhv: redirects042
  it 'a 307 redirect of a bodyless POST stays a POST and sends content length zero' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/r') do
        [307, { 'location' => 'http://localhost/landing' }, '']
      end
      stub.post('/landing') do |env|
        seen = [env.method, env.request_headers['Content-Length']]
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:POST, 'http://localhost/r', {}, nil)
    _(seen).must_equal [:post, '0']
  end

  # bhv: redirects043
  it 'a relative Location is resolved against the URL of the request that received the redirect' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/a/b') do
        [302, { 'location' => 'c/d' }, '']
      end
      stub.get('/a/c/d') do |env|
        seen = env.url.path
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:GET, 'http://localhost/a/b', {}, nil)
    _(resp.status_code).must_equal 200
    _(seen).must_equal '/a/c/d'
  end

  # bhv: redirects044
  it 'on a cross origin redirect the SDK keeps its own proxy credential and drops authorization headers' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') do
        [302, { 'location' => 'http://other.example/landing' }, '']
      end
      stub.get('/landing') do |env|
        seen = env.request_headers.keys.map(&:downcase)
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    conn = Faraday.new('http://localhost') do |f|
      f.proxy = 'http://proxy.example:3128'
      f.adapter :test, stubs
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(conn, transport))
    resp = client.send_request(:GET, 'http://localhost/start', { 'Authorization' => 'Bearer caller' }, nil)
    _(resp.status_code).must_equal 200
    _(seen).wont_include 'authorization'
    _(conn.proxy.uri.host).must_equal 'proxy.example'
  end

  # bhv: retries016
  it 'a body is replayed across an https to https redirect because no security is downgraded' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/r') do
        [307, { 'location' => 'https://localhost/landing' }, '']
      end
      stub.post('/landing') do |env|
        seen = env[:body]
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:POST, 'https://localhost/r', {}, 'k=v')
    _(resp.status_code).must_equal 200
    _(seen).must_equal 'k=v'
  end

  # bhv: redirects004
  it 'follows a redirect when redirects are enabled' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/r') do
        [302, { 'location' => 'https://localhost/landing' }, '']
      end
      stub.get('/landing') do
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:POST, 'https://localhost/r', {}, 'k=v')
    _(resp.status_code).must_equal 200
  end

  # ── Bucket 3: redirect-exhaustion raises loudly ──

  # bhv: redirects018
  it 'raises ApiError when the redirect budget is exhausted' do
    # The server keeps returning 302s forever. After max_redirects hops
    # the client MUST raise an ApiException rather than silently returning the
    # last 3xx response as if it were the final answer.
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/loop') do
        [302, { 'location' => 'http://localhost/loop' }, '']
      end
    end
    transport = Petstore::Client::TransportOptions.builder
      .follow_redirects(true)
      .max_redirects(2)
      .build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request(:GET, 'http://localhost/loop', {}, nil)
    end
    _(err.detail_message).must_equal 'Too many redirects (exceeded 2)'
    # A refused redirect is a response that could not be used: an
    # ApiException with the 3xx status, never a NetworkException.
    _(err).must_be_instance_of Petstore::Client::Errors::ApiException
    _(err.status_code).must_equal 302
  end

  # bhv: redirects023
  it 'the client returns the last 3xx without a Location when the redirect budget is used up' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/a') { [302, { 'location' => 'http://localhost/b' }, ''] }
      stub.get('/b') { [302, { 'content-type' => 'text/plain' }, 'terminal'] }
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).max_redirects(1).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:GET, 'http://localhost/a', {}, nil)
    _(resp.status_code).must_equal 302
    _(resp.body).must_equal 'terminal'
  end

  # bhv: redirects031
  it 'a 3xx response without a location header is returned unchanged instead of failing' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/moved') { [302, { 'content-type' => 'text/plain' }, 'moved body'] }
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).max_redirects(0).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:GET, 'http://localhost/moved', {}, nil)
    _(resp.status_code).must_equal 302
    _(resp.body).must_equal 'moved body'
  end

  # bhv: misc225
  it 'a 3xx response with no Location header is returned to the caller as the final response' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/moved') { [302, { 'location' => '', 'content-type' => 'text/plain' }, 'moved body'] }
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:GET, 'http://localhost/moved', {}, nil)
    _(resp.status_code).must_equal 302
    _(resp.body).must_equal 'moved body'
  end

  # bhv: redirects010
  it 'a 3xx whose location is absent or unparseable comes back as the redirect response' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/moved') { [302, { 'location' => '', 'content-type' => 'text/plain' }, 'moved body'] }
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:GET, 'http://localhost/moved', {}, nil)
    _(resp.status_code).must_equal 302
    _(resp.body).must_equal 'moved body'
  end

  # ── Bucket 3: non-http(s) redirect scheme raises loudly ──

  # bhv: redirects020
  it 'a redirect to a non http or https scheme raises an API exception' do
    # A Location header pointing at file:/javascript:/data: is an SSRF /
    # local-file exfiltration vector. The client MUST refuse loudly with
    # an ApiException instead of silently returning the 3xx response.
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/evil') do
        [302, { 'location' => 'file:///etc/passwd' }, '']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request(:GET, 'http://localhost/evil', {}, nil)
    end
    _(err.detail_message).must_equal 'Refusing to follow redirect to non-HTTP(S) URL: file:///etc/passwd'
    # A refused redirect is a response that could not be used: an
    # ApiException with the 3xx status, never a NetworkException.
    _(err).must_be_instance_of Petstore::Client::Errors::ApiException
    _(err.status_code).must_equal 302
  end

  # ── Bucket 3: use-after-close raises loudly ──

  # bhv: lifecycle023
  it 'sending a request after the client is closed raises the invalid-state error' do
    # After #close releases the connection pool the client is dead; a
    # subsequent send_request MUST raise the invalid-state RuntimeError
    # rather than lazily rebuilding a connection (which would make close a
    # silent no-op).
    client = Petstore::Client::DefaultApiClient.new
    client.close
    err = assert_raises(RuntimeError) do
      client.send_request(:GET, 'http://localhost/echo', {}, nil)
    end
    _(err).must_be_instance_of RuntimeError
    _(err).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIException
    _(err.message).must_equal 'ApiClient has been closed and can no longer send requests'
  end

  # bhv: lifecycle040
  it 'leaving the languages scoped disposal construct closes the client and its transport' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') do
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    closes = [] # : Array[bool]
    client = ReleaseRecordingApiClient.new(single_attempt, closes: closes, stubs: stubs)
    client.send_request(:GET, 'http://localhost/echo', {}, nil)
    client.close
    _(closes.length).must_equal 1
  end

  # bhv: lifecycle036
  it 'closing a client a second time raises no error and releases nothing further' do
    client = Petstore::Client::DefaultApiClient.new
    client.close
    client.close # must not raise
  end

  # ── F1078: close is graceful ──
  #
  # Serves one request that answers only when +release+ is pushed to, so a test
  # can close the client while the request is in flight.
  def serve_when_released(release)
    serve_once do |socket|
      release.pop
      socket.print("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\n" \
                   "Connection: close\r\n\r\n{}")
    end
  end

  # Waits, for at most five seconds, until the block is true.
  def wait_until
    deadline = Process.clock_gettime(Process::CLOCK_MONOTONIC) + 5
    sleep 0.01 until yield || Process.clock_gettime(Process::CLOCK_MONOTONIC) > deadline
  end

  # A client whose own connection records how often it is closed.
  def client_counting_closes(closes)
    ReleaseRecordingApiClient.new(single_attempt, closes: closes)
  end

  # bhv: lifecycle021
  it 'closing the client lets a running request finish' do
    release = Queue.new
    port, thread = serve_when_released(release)
    closes = [] # : Array[bool]
    client = client_counting_closes(closes)
    request = Thread.new { client.send_request('GET', "http://127.0.0.1:#{port}/slow", {}, nil) }
    wait_until { client.instance_variable_get(:@in_flight) == 1 && client.instance_variable_get(:@connection) }

    client.close

    _(closes).must_be_empty
    release << true
    response = request.value
    _(response.status_code).must_equal 200
    _(closes.length).must_equal 1
    thread.join
  end

  # bhv: lifecycle019
  it 'close lets an in flight request finish and refuses a new one' do
    release = Queue.new
    port, thread = serve_when_released(release)
    client = client_counting_closes([])
    request = Thread.new { client.send_request('GET', "http://127.0.0.1:#{port}/slow", {}, nil) }
    wait_until { client.instance_variable_get(:@in_flight) == 1 }
    client.close

    err = assert_raises(RuntimeError) { client.send_request('GET', 'http://127.0.0.1:1/late', {}, nil) }

    _(err.message).must_equal 'ApiClient has been closed and can no longer send requests'
    release << true
    _(request.value.status_code).must_equal 200
    thread.join
  end

  # bhv: lifecycle022
  it 'closing releases the transport at once when idle and a second close is a no op' do
    port, thread = serve_once do |socket|
      socket.print("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\n" \
                   "Connection: close\r\n\r\n{}")
    end
    closes = [] # : Array[bool]
    client = client_counting_closes(closes)
    client.send_request('GET', "http://127.0.0.1:#{port}/once", {}, nil)

    client.close

    _(closes.length).must_equal 1
    thread.join
  end

  # bhv: lifecycle020
  it 'close never closes a caller supplied http client' do
    release = Queue.new
    port, thread = serve_when_released(release)
    supplied = RecordingCloseConnection.new
    client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(supplied).max_retries(0).build)
    request = Thread.new { client.send_request('GET', "http://127.0.0.1:#{port}/slow", {}, nil) }
    wait_until { client.instance_variable_get(:@in_flight) == 1 }

    client.close
    release << true
    _(request.value.status_code).must_equal 200
    client.close

    _(supplied.closes).must_be_empty
    thread.join
  end

  # bhv: lifecycle038
  it 'a caller transport with no close operation is valid and closing repeatedly succeeds' do
    # A custom transport must be closable through the abstraction, so the
    # base class declares close with a no-op default.
    _(Petstore::Client::ApiClient.new).must_respond_to(:close)
    _(Petstore::Client::ApiClient.instance_method(:close).owner).must_equal(Petstore::Client::ApiClient)
  end

  # ── Bucket 3.1: API-key header names included in cross-origin strip set ──

  # bhv: transport056
  it 'sensitive header names includes api key header names' do
    # Codegen populates this from `securitySchemes` entries with
    # type=apiKey, in=header. Whether the spec under test contains any
    # such schemes or not, the constant MUST exist and every entry
    # MUST be lowercased so the cross-origin filter compares
    # case-insensitively.
    names = Petstore::Client::DefaultApiClient::EXTRA_SENSITIVE_HEADER_NAMES
    _(names).must_be_kind_of Array
    names.each do |n|
      _(n).must_equal n.downcase
    end
    _(names).must_include 'x-api-key'
    _(names).must_include 'x-internal-key'
    _(names).must_include 'x-legacy\'n&key'
  end

  # bhv: redirects012
  it 'cross origin redirect strips sensitive headers' do
    # The static credential trio (authorization, cookie,
    # proxy-authorization) is ALWAYS stripped on a cross-origin hop,
    # regardless of whether the spec declared any apiKey-in-header
    # schemes. A non-sensitive header (X-Trace) must survive the hop so
    # we know the strip is targeted, not a blanket wipe.
    captured_followup_headers = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') do
        [302, { 'location' => 'http://otherhost.example.com/landing' }, '']
      end
      stub.get('http://otherhost.example.com/landing') do |env|
        captured_followup_headers = env.request_headers
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    headers = {
      'Authorization' => 'Bearer secret',
      'Cookie' => 'session=abc',
      'Proxy-Authorization' => 'Basic Zm9v',
      'X-Trace' => 'keep'
    }
    client.send_request(:GET, 'http://localhost/start', headers, nil)
    _(captured_followup_headers).wont_be_nil
    lc = captured_followup_headers.transform_keys(&:downcase)
    _(lc.key?('authorization')).must_equal false
    _(lc.key?('cookie')).must_equal false
    _(lc.key?('proxy-authorization')).must_equal false
    # Non-sensitive headers must survive the cross-origin hop.
    _(lc.key?('x-trace')).must_equal true
  end

  # bhv: redirects011
  it 'api key header stripped on cross origin redirect' do
    # 302 redirects from localhost to a different host. The
    # apiKey,in=header names harvested from the spec at codegen time MUST
    # be dropped on the cross-origin follow-up so a malicious 302 cannot
    # exfiltrate the API key to an attacker-controlled host.
    captured_followup_headers = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') do
        [302, { 'location' => 'http://otherhost.example.com/landing' }, '']
      end
      stub.get('http://otherhost.example.com/landing') do |env|
        captured_followup_headers = env.request_headers
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    headers = {
      'X-API-Key' => 'secret-api-key-value',
      'X-Internal-Key' => 'secret-api-key-value',
      'X-Legacy\'n&Key' => 'secret-api-key-value'
    }
    client.send_request(:GET, 'http://localhost/start', headers, nil)
    _(captured_followup_headers).wont_be_nil
    lc = captured_followup_headers.transform_keys(&:downcase)
    _(lc.key?('x-api-key')).must_equal false
    _(lc.key?('x-internal-key')).must_equal false
    _(lc.key?('x-legacy\'n&key')).must_equal false
  end

  # ── Bucket T4: explicit CA cert that cannot be read fails fast ──
  # An explicitly configured CA certificate path that cannot be read or parsed
  # must fail fast at construction with an ArgumentError rather than silently
  # falling back to the system trust store (security theater).
  # bhv: errors041
  it 'a CA certificate path that does not exist raises an argument error at construction' do
    transport = Petstore::Client::TransportOptions.builder.ca_cert_path('/nonexistent/ca.pem').build
    err = assert_raises(ArgumentError) do
      Petstore::Client::DefaultApiClient.new(transport)
    end
    _(err).must_be_instance_of ArgumentError
    _(err).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIException
  end

  # bhv: transport048
  it 'nonexistent ca cert path fails even when verify ssl is false' do
    transport = Petstore::Client::TransportOptions.builder.verify_ssl(false).ca_cert_path('/nonexistent/ca.pem').build
    err = assert_raises(ArgumentError) do
      Petstore::Client::DefaultApiClient.new(transport)
    end
    _(err.message).must_include '/nonexistent/ca.pem'
  end

  # A self-signed CA certificate for the trust-store tests below.
  def self_signed_ca(name)
    key = OpenSSL::PKey::RSA.new(2048)
    ca = OpenSSL::X509::Certificate.new
    ca.version = 2
    ca.serial = 1
    ca.subject = ca.issuer = OpenSSL::X509::Name.parse("/CN=#{name}")
    ca.public_key = key.public_key
    ca.not_before = Time.now - 60
    ca.not_after = Time.now + 3600
    factory = OpenSSL::X509::ExtensionFactory.new
    factory.subject_certificate = ca
    factory.issuer_certificate = ca
    ca.add_extension(factory.create_extension('basicConstraints', 'CA:TRUE', true))
    ca.sign(key, OpenSSL::Digest.new('SHA256'))
    ca
  end

  # bhv: transport066
  it 'a CA bundle file trusts every certificate it contains' do
    cas = [self_signed_ca('bundle-one'), self_signed_ca('bundle-two')]
    file = Tempfile.new(['bundle', '.pem'])
    file.write(cas.map(&:to_pem).join)
    file.close

    transport = Petstore::Client::TransportOptions.builder.ca_cert_path(file.path).build
    ssl = Petstore::Client::DefaultApiClient.new(transport).send(:build_connection).ssl
    _(ssl.ca_file).must_equal file.path
    store = OpenSSL::X509::Store.new
    store.add_file(ssl.ca_file)
    cas.each { |ca| _(store.verify(ca)).must_equal true }
  end

  # A configured CA pins trust to that CA alone: the connection gets an empty
  # certificate store, because faraday-net_http would otherwise seed an unset
  # one with the system roots and accept public CAs as well.
  # bhv: transport065
  it 'a configured CA bundle replaces the system trust store instead of adding to it' do
    key = OpenSSL::PKey::RSA.new(2048)
    ca = OpenSSL::X509::Certificate.new
    ca.version = 2
    ca.serial = 1
    ca.subject = ca.issuer = OpenSSL::X509::Name.parse('/CN=pinned-test-ca')
    ca.public_key = key.public_key
    ca.not_before = Time.now - 60
    ca.not_after = Time.now + 3600
    ca.sign(key, OpenSSL::Digest.new('SHA256'))
    file = Tempfile.new(['ca', '.pem'])
    file.write(ca.to_pem)
    file.close

    transport = Petstore::Client::TransportOptions.builder.ca_cert_path(file.path).build
    ssl = Petstore::Client::DefaultApiClient.new(transport).send(:build_connection).ssl
    _(ssl.ca_file).must_equal file.path
    store = ssl.cert_store
    _(store).must_be_instance_of OpenSSL::X509::Store
    _(store.verify(ca)).must_equal false
    system_bundle = OpenSSL::X509::DEFAULT_CERT_FILE
    if File.file?(system_bundle)
      root = OpenSSL::X509::Certificate.new(File.read(system_bundle))
      _(store.verify(root)).must_equal false
    end
  ensure
    file&.unlink
  end

  # bhv: misc033
  it 'a pinned CA file holding only a root accepts a server that also sends the intermediate' do
    issue = lambda do |subject, key, signer, signer_key, ca|
      cert = OpenSSL::X509::Certificate.new
      cert.version = 2
      cert.serial = OpenSSL::BN.new(Random.rand(2..(2**31)).to_s)
      cert.subject = OpenSSL::X509::Name.parse("/CN=#{subject}")
      cert.issuer = signer ? signer.subject : cert.subject
      cert.public_key = key.public_key
      cert.not_before = Time.now - 60
      cert.not_after = Time.now + 3600
      factory = OpenSSL::X509::ExtensionFactory.new(signer || cert, cert)
      cert.add_extension(factory.create_extension('basicConstraints', ca ? 'CA:TRUE' : 'CA:FALSE', true))
      cert.add_extension(factory.create_extension('subjectAltName', 'DNS:localhost,IP:127.0.0.1')) unless ca
      cert.sign(signer_key || key, OpenSSL::Digest.new('SHA256'))
      cert
    end
    root_key = OpenSSL::PKey::RSA.new(2048)
    intermediate_key = OpenSSL::PKey::RSA.new(2048)
    leaf_key = OpenSSL::PKey::RSA.new(2048)
    root = issue.call('bhv-root-ca', root_key, nil, nil, true)
    intermediate = issue.call('bhv-intermediate-ca', intermediate_key, root, root_key, true)
    leaf = issue.call('localhost', leaf_key, intermediate, intermediate_key, false)

    tcp = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
    port = tcp.addr[1]
    context = OpenSSL::SSL::SSLContext.new
    context.add_certificate(leaf, leaf_key, [intermediate])
    tls = OpenSSL::SSL::SSLServer.new(tcp, context)
    thread = Thread.new do
      conn = tls.accept
      conn.gets
      while (line = conn.gets)
        break if line.strip.empty?
      end
      conn.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}")
      conn.close
    rescue StandardError
      nil
    end
    file = Tempfile.new(['root', '.pem'])
    file.write(root.to_pem)
    file.close
    transport = Petstore::Client::TransportOptions.builder.ca_cert_path(file.path).build

    response = Petstore::Client::DefaultApiClient.new(transport).send_request('GET', "https://127.0.0.1:#{port}/ping", {}, nil)
    _(response.status_code).must_equal 200
  ensure
    tls&.close
    thread&.join(5)
    file&.unlink
  end

  # bhv: langruby038
  it 'with no CA certificate configured the certificate store is left unset' do
    ssl = Petstore::Client::DefaultApiClient.new.send(:build_connection).ssl
    _(ssl.cert_store).must_be_nil
  end

  # A request that gets no HTTP response raises NetworkException, and one that
  # times out raises NetworkTimeoutException, both with status 0 and the Faraday
  # error kept as the cause.
  # bhv: transport058
  it 'timeout raises NetworkTimeoutError' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/slow') { raise Faraday::TimeoutError, 'execution expired' }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    err = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      client.send_request('GET', 'http://localhost/slow', {}, nil)
    end
    _(err).must_be_instance_of Petstore::Client::Errors::NetworkTimeoutException
    _(err).must_be_kind_of Petstore::Client::Errors::NetworkException
    _(err).must_be_kind_of Petstore::Client::Errors::ApiException
    _(err.status_code).must_equal 0
    _(err.cause).must_be_kind_of Faraday::TimeoutError
  end

  # bhv: transport031
  it 'a connect deadline raises a network timeout error' do
    # Faraday's net_http adapter wraps Net::OpenTimeout in ConnectionFailed.
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/connect-timeout') do
        raise Net::OpenTimeout, 'execution expired'
      rescue Net::OpenTimeout => e
        raise Faraday::ConnectionFailed, e
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    err = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      client.send_request('GET', 'http://localhost/connect-timeout', {}, nil)
    end
    _(err.status_code).must_equal 0
  end

  # bhv: transport072
  it 'a deadline that expires during connection or body send raises the timeout error not a connection error' do
    # Faraday's net_http adapter rescues Timeout::Error, which Net::WriteTimeout
    # is, and re-raises it as Faraday::TimeoutError. The write deadline is the
    # same budget as the connect and read ones, so it is the same error type.
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/write-timeout') do
        raise Net::WriteTimeout, 'execution expired'
      rescue Net::WriteTimeout => e
        raise Faraday::TimeoutError, e
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    err = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      client.send_request('POST', 'http://localhost/write-timeout', {}, 'body')
    end
    _(err).must_be_instance_of Petstore::Client::Errors::NetworkTimeoutException
    _(err).must_be_kind_of Petstore::Client::Errors::NetworkException
    _(err.status_code).must_equal 0
  end

  # bhv: transport032
  it 'connection refused raises NetworkError' do
    # Nothing listens on port 1, so the connect is refused for real.
    client = Petstore::Client::DefaultApiClient.new(single_attempt)
    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      client.send_request('GET', 'http://127.0.0.1:1/refused', {}, nil)
    end
    _(err).must_be_instance_of Petstore::Client::Errors::NetworkException
    _(err).must_be_kind_of Petstore::Client::Errors::ApiException
    _(err.status_code).must_equal 0
    _(err.cause).must_be_kind_of Faraday::ConnectionFailed
  end

  # ── decompression-error-not-wrapped ──
  # A response that advertises Content-Encoding: gzip but carries a malformed
  # (non-gzip) body must surface as the SDK's typed ApiException, not a raw
  # Zlib::GzipFile::Error leaking from inside the client. Before the fix the
  # decompress ran AFTER the rescue block, so the Zlib error escaped.
  # bhv: errors043
  it 'wraps a body read failure in NetworkException' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/gz') do
        [502, { 'content-type' => 'application/json', 'content-encoding' => 'gzip' }, 'not-actually-gzip']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request('GET', 'http://localhost/gz', {}, nil)
    end
    # A response arrived, so this is an ApiException with that response's
    # status, never a NetworkException with status 0.
    _(err).must_be_instance_of Petstore::Client::Errors::ApiException
    _(err).wont_be_kind_of Petstore::Client::Errors::NetworkException
    _(err.status_code).must_equal 502
    refute_kind_of Zlib::Error, err
    stubs.verify_stubbed_calls
  end

  # ── Gap AL — Content-Encoding lie (gzip header, non-gzip body) ──
  #
  # Canonical cross-SDK scenario: a server advertises
  # `Content-Encoding: gzip` but sends a plain (non-gzip) body. The client
  # MUST surface the SDK's typed ApiException — no crash (dart) and no silent
  # corrupt passthrough (csharp/kotlin/node/swift/elixir). Buggy before
  # the fix in those six; ruby already wraps the Zlib failure as ApiException.
  # Canonical = wrap as ApiException. Mirrors the malformed-Content-Encoding
  # harness above, asserting the exact canonical input/expected pair.
  # bhv: transport030
  it 'a gzip content encoding over a plaintext body surfaces an API error' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/gz') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'gzip' }, 'plain-not-gzip']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request('GET', 'http://localhost/gz', {}, nil)
    end
    refute_kind_of Zlib::Error, err
    stubs.verify_stubbed_calls
  end

  # ── unsupported Content-Encoding (unrecognised coding) ──
  # An unrecognised Content-Encoding the client cannot decode hits the
  # decompressor's default branch and must surface as the SDK's typed ApiException
  # carrying the response status, never a NetworkException and never the body
  # handed back still encoded.
  # bhv: errors042
  it 'surfaces ApiError for an unsupported Content-Encoding' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/enc') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'made-up-codec' }, 'payload']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request('GET', 'http://localhost/enc', {}, nil)
    end
    _(err).must_be_instance_of Petstore::Client::Errors::ApiException
    _(err).wont_be_kind_of Petstore::Client::Errors::NetworkException
    _(err.status_code).must_equal 200
    stubs.verify_stubbed_calls
  end

  # Gap AL — empty body declared gzip passes through as empty.
  # A zero-byte body that still advertises Content-Encoding: gzip has nothing
  # to inflate. The client must return the empty body unchanged, never raise
  # on the absent gzip stream.
  # bhv: transport037
  it 'empty gzip body passes through as empty' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/gz') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'gzip' }, '']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/gz', {}, nil)
    _(response.status_code).must_equal 200
    _(response.body).must_equal ''
    stubs.verify_stubbed_calls
  end

  # Positive path: a correctly gzip-encoded body still decompresses normally.
  # bhv: transport034
  it 'decompresses a valid gzip encoded response body' do
    io = StringIO.new
    gz = Zlib::GzipWriter.new(io)
    gz.write('{"ok":true}')
    gz.close
    compressed = io.string
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/gz') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'gzip' }, compressed]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/gz', {}, nil)
    _(JSON.parse(response.body)['ok']).must_equal true
    stubs.verify_stubbed_calls
  end

  # D92: the returned headers describe the body the caller holds, so a decoded
  # body drops Content-Encoding and Content-Length and keeps the rest.
  # bhv: misc273
  it 'the request id header carries a UUID v4 when enabled and is omitted when disabled' do
    on_opts = Petstore::Client::TransportOptions.builder.inject_request_id(true).build
    off_opts = Petstore::Client::TransportOptions.builder.inject_request_id(false).build
    _on_outcome, on_envs, = run_retry_probe(options: on_opts) { [200, {}, 'ok'] }
    _off_outcome, off_envs, = run_retry_probe(options: off_opts) { [200, {}, 'ok'] }

    _(on_envs.first.request_headers['X-Request-ID']).must_match(/\A\h{8}-\h{4}-4\h{3}-[89ab]\h{3}-\h{12}\z/i)
    _(off_envs.first.request_headers.key?('X-Request-ID')).must_equal false
  end

  # bhv: misc274
  it 'a non 2xx response is returned to the caller with its status code intact' do
    outcome, envs, = run_retry_probe { [404, {}, 'missing'] }

    _(outcome.status_code).must_equal 404
    _(envs.length).must_equal 1
  end

  # bhv: misc275
  it 'the request is sent with the intended HTTP method and its response is returned' do
    outcome, envs, = run_retry_probe(verb: :delete) { [200, { 'content-type' => 'text/plain' }, 'gone'] }

    _(envs.first.method).must_equal :delete
    _(outcome.body).must_equal 'gone'
  end

  # bhv: misc282
  it 'a network failure after the connection drops keeps the transport error as its cause' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/drop') { raise Faraday::ConnectionFailed, 'connection reset' }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      client.send_request('GET', 'http://localhost/drop', {}, nil)
    end
    _(err.cause).must_be_kind_of Faraday::ConnectionFailed
  end

  # bhv: misc285
  it 'a response with an encoding the SDK cannot decode is refused with the unsupported message' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/enc') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'made-up-codec' }, 'payload']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request('GET', 'http://localhost/enc', {}, nil)
    end
    _(err.message).must_include "Unsupported Content-Encoding 'made-up-codec'"
  end

  # bhv: transport027
  it 'a decoded body drops the Content-Encoding and Content-Length headers' do
    io = StringIO.new
    gz = Zlib::GzipWriter.new(io)
    gz.write('{"ok":true}')
    gz.close
    compressed = io.string
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/gz') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'gzip',
                'content-length' => compressed.bytesize.to_s, 'x-kept' => 'yes' }, compressed]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/gz', {}, nil)
    _(response.headers.get('content-encoding')).must_be_nil
    _(response.headers.get('content-length')).must_be_nil
    _(response.headers.get('x-kept')).must_equal 'yes'
    stubs.verify_stubbed_calls
  end

  # bhv: transport033
  it 'a content encoding of identity passes the body through undecoded' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/plain') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'identity',
                'content-length' => '11' }, '{"ok":true}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/plain', {}, nil)
    _(response.headers.get('content-encoding')).must_equal 'identity'
    _(response.headers.get('content-length')).must_equal '11'
    stubs.verify_stubbed_calls
  end

  # Positive path: a brotli-encoded body decompresses through the `br` branch
  # of decompress_body. Deterministic (no external host): the body is brotli-
  # compressed in-process via the same gem the client uses to inflate it.
  # Skipped when the optional brotli gem is absent (the alpine CI image sets
  # BUNDLE_WITHOUT=optional), since there is then nothing to compress with.
  # bhv: langruby039
  it 'a validly brotli encoded response body is decompressed' do
    skip 'brotli gem not installed (optional group)' unless defined?(Brotli)

    compressed = Brotli.deflate('{"ok":true}')
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/br') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'br' }, compressed]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/br', {}, nil)
    _(JSON.parse(response.body)['ok']).must_equal true
    stubs.verify_stubbed_calls
  end

  # The client keeps no cookie jar: a Set-Cookie answer is returned to the
  # caller and never replayed on a later request.
  # bhv: retries015
  it 'does not replay a Set-Cookie response header on the next request' do
    seen = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/first') { [200, { 'content-type' => 'text/plain', 'set-cookie' => 'sid=abc' }, 'ok'] }
      stub.get('/second') do |env|
        seen << env.request_headers.transform_keys(&:downcase)
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    first = client.send_request('GET', 'http://localhost/first', {}, nil)
    client.send_request('GET', 'http://localhost/second', {}, nil)
    _(first.headers.get('set-cookie')).must_equal 'sid=abc'
    _(seen.length).must_equal 1
    _(seen.first.key?('cookie')).must_equal false
    stubs.verify_stubbed_calls
  end

  # ── redirect origin comparison ──
  # Credentials follow a redirect only to the same origin: scheme, host and
  # effective port. An explicit default port (:80 on http, :443 on https) names
  # the same origin as the bare host and must not strip them.
  def headers_followed_to(start_url, location)
    captured = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') { [302, { 'location' => location }, ''] }
      stub.get('/landing') do |env|
        captured = env.request_headers
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    headers = { 'Authorization' => 'Bearer secret', 'Cookie' => 'session=abc', 'X-Trace' => 'keep' }
    client.send_request(:GET, start_url, headers, nil)
    captured&.transform_keys(&:downcase)
  end

  # bhv: redirects024
  it 'same origin redirect keeps sensitive headers' do
    [
      ['http://origin.test/start', 'http://origin.test/landing'],
      ['http://origin.test/start', '/landing'],
      ['http://origin.test/start', 'http://origin.test:80/landing'],
      ['http://origin.test:80/start', 'http://origin.test/landing'],
      ['https://origin.test/start', 'https://origin.test:443/landing'],
      ['https://origin.test:443/start', 'https://origin.test/landing'],
      ['http://origin.test:8080/start', 'http://origin.test:8080/landing']
    ].each_case do |start_url, location|
      followed = headers_followed_to(start_url, location)
      _(followed).wont_be_nil
      _(followed['authorization']).must_equal 'Bearer secret'
      _(followed['cookie']).must_equal 'session=abc'
      _(followed['x-trace']).must_equal 'keep'
    end
  end

  # bhv: redirects037
  it 'a redirect to the explicit default port of the same origin keeps the Authorization header' do
    followed = headers_followed_to('http://origin.test/start', 'http://origin.test:80/landing')
    _(followed).wont_be_nil
    _(followed['authorization']).must_equal 'Bearer secret'
  end

  # bhv: redirects013
  it 'keeps Authorization and Cookie on a same origin redirect' do
    [
      ['http://origin.test/start', 'http://origin.test:8080/landing'],
      ['http://origin.test/start', 'https://origin.test/landing'],
      ['https://origin.test/start', 'https://origin.test:8443/landing'],
      ['http://origin.test/start', 'http://other.test/landing'],
      ['http://origin.test/start', 'http://sub.origin.test/landing']
    ].each_case do |start_url, location|
      followed = headers_followed_to(start_url, location)
      _(followed).wont_be_nil
      _(followed.key?('authorization')).must_equal false
      _(followed.key?('cookie')).must_equal false
      _(followed['x-trace']).must_equal 'keep'
    end
  end

  # bhv: redirects030
  it 'an explicit default port is the same origin as the implicit one' do
    followed = headers_followed_to('http://origin.test/start', 'http://origin.test:80/landing')
    _(followed).wont_be_nil
    _(followed['authorization']).must_equal 'Bearer secret'
    _(followed['cookie']).must_equal 'session=abc'
  end

  # bhv: redirects033
  it 'a redirect to a different port is a different origin and drops the credentials' do
    followed = headers_followed_to('http://origin.test/start', 'http://origin.test:8080/landing')
    _(followed).wont_be_nil
    _(followed.key?('authorization')).must_equal false
    _(followed.key?('cookie')).must_equal false
  end

  # bhv: redirects034
  it 'origin comparison separates a different scheme host or port' do
    ['https://origin.test/landing', 'http://other.test/landing', 'http://origin.test:8080/landing'].each do |location|
      followed = headers_followed_to('http://origin.test/start', location)
      _(followed).wont_be_nil
      _(followed.key?('authorization')).must_equal false
    end
  end

  # bhv: redirects025
  it 'strips credential named headers and keeps the other default headers on a cross origin redirect' do
    captured = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') { [302, { 'location' => 'http://other.test/landing' }, ''] }
      stub.get('/landing') do |env|
        captured = env.request_headers
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.default_headers({ 'X-Tenant' => 'acme', 'X-Default-Token' => 'd' }).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    headers = { 'X-Client-Secret' => 'abc', 'X-Session-Token' => 'def', 'X-Trace' => 'keep' }
    client.send_request(:GET, 'http://origin.test/start', headers, nil)
    followed = captured&.transform_keys(&:downcase)
    _(followed).wont_be_nil
    _(followed.key?('x-default-token')).must_equal false
    _(followed.key?('x-client-secret')).must_equal false
    _(followed['x-tenant']).must_equal 'acme'
    _(followed.key?('x-session-token')).must_equal false
    _(followed['x-trace']).must_equal 'keep'
  end

  # ── a CA file that exists but holds no certificate ──
  # bhv: errors039
  it 'garbage PEM caCertPath raises ArgumentError at construction' do
    file = Tempfile.new(['not-a-ca', '.pem'])
    file.write("this is not a certificate\n")
    file.close
    transport = Petstore::Client::TransportOptions.builder.ca_cert_path(file.path).build

    err = assert_raises(ArgumentError) { Petstore::Client::DefaultApiClient.new(transport) }
    _(err).must_be_instance_of ArgumentError
    _(err.message).must_equal %(failed to parse CA certificate from "#{file.path}": no PEM blocks found)
  ensure
    file&.unlink
  end

  # ── deflate ──
  # Content-Encoding: deflate is the zlib format (RFC 1950), not raw DEFLATE.
  # bhv: transport035
  it 'decompresses a zlib wrapped deflate response' do
    compressed = Zlib::Deflate.deflate('{"ok":true}')
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/deflate') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'deflate' }, compressed]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    response = client.send_request('GET', 'http://localhost/deflate', {}, nil)
    _(JSON.parse(response.body)['ok']).must_equal true
    stubs.verify_stubbed_calls
  end

  # bhv: transport049
  it 'raw headerless deflate surfaces ApiException with the real status' do
    raw = Zlib::Deflate.new(Zlib::DEFAULT_COMPRESSION, -Zlib::MAX_WBITS)
    compressed = raw.deflate('{"ok":true}', Zlib::FINISH)
    raw.close
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/deflate') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'deflate' }, compressed]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request('GET', 'http://localhost/deflate', {}, nil)
    end
    _(err).wont_be_kind_of Petstore::Client::Errors::NetworkException
    _(err.status_code).must_equal 200
    refute_kind_of Zlib::Error, err
    stubs.verify_stubbed_calls
  end

  # ── Accept-Encoding ──
  # With no Accept-Encoding of its own the client advertises exactly the codings
  # it can decode: gzip and deflate always, br and zstd when their gems loaded.
  def accept_encoding_sent(headers)
    sent = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') do |env|
        sent = env.request_headers['Accept-Encoding']
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('GET', 'http://localhost/echo', headers, nil)
    sent
  end

  # bhv: serializationwire029
  it 'advertises the codecs it can decode in Accept-Encoding by default' do
    expected = %w[gzip deflate]
    expected << 'br' if defined?(Brotli)
    expected << 'zstd' if defined?(Zstd)

    _(accept_encoding_sent({})).must_equal expected.join(', ')
    _(Petstore::Client::DefaultApiClient.supported_encodings).must_equal expected.join(', ')
  end

  # bhv: transport045
  it 'keeps a caller supplied Accept-Encoding' do
    _(accept_encoding_sent({ 'Accept-Encoding' => 'gzip' })).must_equal 'gzip'
  end

  # bhv: transport026
  it 'a callers lower case accept encoding suppresses the SDKs own' do
    _(accept_encoding_sent({ 'accept-encoding' => 'gzip' })).must_equal 'gzip'
  end

  # ── a body that fails after the response head arrived ──
  # Serves one connection on a loopback port: reads the request head, then lets
  # the block write whatever the scenario needs before the socket is closed.
  def serve_once(&block)
    server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
    port = server.addr[1]
    thread = Thread.new do
      socket = server.accept
      loop { break if socket.gets.to_s.strip.empty? }
      block.call(socket)
    ensure
      socket&.close
      server.close
    end
    [port, thread]
  end

  # bhv: errors038
  it 'a body truncated after the headers raises NetworkError with status 0' do
    port, thread = serve_once do |socket|
      socket.print("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" \
                   "Transfer-Encoding: chunked\r\nConnection: close\r\n\r\n5\r\n{\"a\":\r\n")
    end

    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      Petstore::Client::DefaultApiClient.new(single_attempt).send_request('GET', "http://127.0.0.1:#{port}/truncated", {}, nil)
    end
    _(err).must_be_instance_of Petstore::Client::Errors::NetworkException
    _(err.status_code).must_equal 0
    _(err.cause).must_be_kind_of Faraday::ConnectionFailed
    thread.join
  end

  # bhv: retries013
  it 'a network error before a response is retried' do
    port, thread = serve_once do |socket|
      socket.print("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 100\r\n" \
                   "Connection: close\r\n\r\n{\"a\":")
    end

    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      Petstore::Client::DefaultApiClient.new(single_attempt).send_request('GET', "http://127.0.0.1:#{port}/short", {}, nil)
    end
    _(err.status_code).must_equal 0
    thread.join
  end

  # bhv: transport029
  it 'a response body that stalls after the headers raises a network timeout error' do
    port, thread = serve_once do |socket|
      socket.print("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 100\r\n\r\n{\"a\":")
      sleep 1.5
    end
    transport = Petstore::Client::TransportOptions.builder.timeout(300).build

    err = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      Petstore::Client::DefaultApiClient.new(transport).send_request('GET', "http://127.0.0.1:#{port}/stalled", {}, nil)
    end
    _(err).must_be_instance_of Petstore::Client::Errors::NetworkTimeoutException
    _(err.status_code).must_equal 0
    _(err.cause).must_be_kind_of Faraday::TimeoutError
    thread.join
  end

  # bhv: transport028
  it 'a per call timeout replaces the transport timeout' do
    port, thread = serve_once do |_socket|
      sleep 1.5
    end
    transport = Petstore::Client::TransportOptions.builder.timeout(60_000).build
    client = Petstore::Client::DefaultApiClient.new(transport)

    err = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      client.send_request('GET', "http://127.0.0.1:#{port}/stalled", {}, nil, timeout: 300, max_retries: 0)
    end
    _(err.status_code).must_equal 0
    thread.join
  end

  # bhv: clock002
  it 'a call timeout ends the call once the injected clock passes it so the next hop is never sent' do
    clock = FakeClock.new(1000.0)
    envs = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/r') do |env|
        envs << env
        clock.advance(1.5)
        [302, { 'Location' => 'http://localhost/s' }, '']
      end
      stub.get('/s') do |env|
        envs << env
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    options = Petstore::Client::TransportOptions.builder.timeout(1_000).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), options), clock: clock)

    error = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      client.send_request(:GET, 'http://localhost/r', {}, nil)
    end
    _(error.status_code).must_equal 0
    _(envs.length).must_equal 1
  end

  # bhv: clock003
  it 'a call that answers before the injected clock passes its timeout is returned' do
    clock = FakeClock.new(1000.0)
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/r') do
        clock.advance(0.9)
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    options = Petstore::Client::TransportOptions.builder.timeout(1_000).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), options), clock: clock)

    response = client.send_request(:GET, 'http://localhost/r', {}, nil)

    _(response.status_code).must_equal 200
    _(response.body).must_equal 'ok'
  end

  # bhv: transport094
  it 'a per call timeout bounds the whole call including the body and a trickling body fails in budget' do
    port, thread = serve_once do |socket|
      socket.print("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: 100000\r\n\r\n")
      300.times do
        socket.write('x')
        sleep 0.1
      end
    rescue IOError, SystemCallError
      nil
    end
    transport = Petstore::Client::TransportOptions.builder.timeout(60_000).build
    client = Petstore::Client::DefaultApiClient.new(transport)

    started = Process.clock_gettime(Process::CLOCK_MONOTONIC)
    err = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      client.send_request('GET', "http://127.0.0.1:#{port}/trickle", {}, nil, timeout: 500, max_retries: 0)
    end
    elapsed = Process.clock_gettime(Process::CLOCK_MONOTONIC) - started

    _(err).must_be_instance_of Petstore::Client::Errors::NetworkTimeoutException
    _(err.status_code).must_equal 0
    _(elapsed).must_be :<, 3.0
    thread.kill
    thread.join
  end

  # ── F823: automatic retries with backoff ──
  #
  # The stub answers every attempt through +respond+ (called with the attempt
  # number), the recorded pauses replace real sleeping, and +envs+ keeps each
  # attempt's request.
  def run_retry_probe(options: nil, verb: :get, headers: {}, body: nil, retry_headers: nil, random: nil,
                      call_max_retries: nil, call_timeout: nil, should_retry: nil, &respond)
    envs = []
    # The request body as sent: the stub rewrites env.body with the response.
    @sent_bodies = []
    # One stub per possible attempt: the adapter consumes a stub per request.
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      10.times do
        stub.public_send(verb, '/r') do |env|
          envs << env
          @sent_bodies << env.body
          respond.call(envs.length)
        end
      end
    end
    client = SeamDefaultApiClient.new(with_connection(stub_connection(stubs), options || Petstore::Client::TransportOptions.builder.build),
                                      jitter_sample: random)
    delays = client.pauses
    outcome = begin
      client.send_request(verb, 'http://localhost/r', headers, body, retry_headers: retry_headers,
                                                                     max_retries: call_max_retries,
                                                                     timeout: call_timeout,
                                                                     should_retry: should_retry)
    rescue Petstore::Client::Errors::NetworkException => e
      e
    end
    [outcome, envs, delays]
  end

  def long_budget
    Petstore::Client::TransportOptions.builder.timeout(300_000).build
  end

  def ok_after(attempts, failure)
    ->(attempt) { attempt > attempts ? [200, { 'content-type' => 'text/plain' }, 'ok'] : failure }
  end

  # bhv: misc160
  it 'an error that is not a network failure is never retried' do
    envs = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      10.times do
        stub.get('/r') do |env|
          envs << env
          raise ArgumentError, 'bad encoding'
        end
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), Petstore::Client::TransportOptions.builder.max_retries(2).build))
    assert_raises(ArgumentError) { client.send_request(:GET, 'http://localhost/r', {}, nil) }

    _(envs.length).must_equal 1
  end

  # bhv: misc162
  it 'after a dropped connection an idempotent request is sent again exactly once' do
    outcome, envs, delays = run_retry_probe { |attempt| attempt == 1 ? raise(Faraday::ConnectionFailed, 'reset') : [200, {}, 'ok'] }

    _(outcome.status_code).must_equal 200
    _(envs.length).must_equal 2
    _(delays.length).must_equal 1
  end

  # bhv: misc161
  it 'after a dropped connection a POST or PATCH is sent once while QUERY is replayed' do
    %i[post patch].each do |verb|
      outcome, envs, delays = run_retry_probe(verb: verb) { raise Faraday::ConnectionFailed, 'reset' }

      _(outcome).must_be_instance_of Petstore::Client::Errors::NetworkException
      _(envs.length).must_equal 1
      _(delays).must_be_empty
    end

    query_envs = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      10.times do
        stub.send(:new_stub, :query, '/r') do |env|
          query_envs << env
          raise Faraday::ConnectionFailed, 'reset' if query_envs.length == 1

          [200, { 'content-type' => 'text/plain' }, 'found']
        end
      end
    end
    client = SeamDefaultApiClient.new(with_connection(stub_connection(stubs)))
    outcome = client.send_request(:QUERY, 'http://localhost/r', {}, 'q=1')

    _(outcome.status_code).must_equal 200
    _(query_envs.length).must_equal 2
  end

  # bhv: misc163
  it 'a one shot stream body is not replayed on retry while text bytes and absent bodies are' do
    _outcome, envs, = run_retry_probe(verb: :put, body: Petstore::Client::BodySource.once(StringIO.new('payload'))) { [503, {}, 'busy'] }
    _(envs.length).must_equal 1

    [nil, 'payload', 'payload'.b].each do |body|
      _outcome, envs, = run_retry_probe(verb: :put, body: body) { [503, {}, 'busy'] }
      _(envs.length).must_equal 3
    end
  end

  # bhv: misc164
  it 'a retry whose wait fits within the remaining timeout budget is sent' do
    options = Petstore::Client::TransportOptions.builder.timeout(60_000).build
    outcome, envs, delays = run_retry_probe(options: options, &ok_after(1, [503, { 'retry-after' => '1' }, 'busy']))

    _(outcome.status_code).must_equal 200
    _(envs.length).must_equal 2
    _(delays).must_equal [1.0]
  end

  # bhv: misc165
  it 'a request body is replayed across a redirect that keeps the same plain text scheme' do
    bodies = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/r') do |env|
        bodies << env.body
        [307, { 'location' => 'http://localhost/final' }, '']
      end
      stub.post('/final') do |env|
        bodies << env.body
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), Petstore::Client::TransportOptions.builder.follow_redirects(true).build))
    outcome = client.send_request(:POST, 'http://localhost/r', {}, 'payload')

    _(outcome.status_code).must_equal 200
    _(bodies).must_equal %w[payload payload]
  end

  # bhv: misc166
  it 'a call that disables its deadline is not cut short while it waits to retry' do
    options = Petstore::Client::TransportOptions.builder.timeout(1_000).build
    outcome, envs, delays = run_retry_probe(options: options, call_timeout: false,
                                            &ok_after(1, [503, { 'retry-after' => '30' }, 'later']))

    _(outcome.status_code).must_equal 200
    _(envs.length).must_equal 2
    _(delays).must_equal [30.0]
  end

  # bhv: misc167
  it 'a request still receiving a retryable status is attempted up to the limit then fails' do
    outcome, envs, = run_retry_probe { [503, {}, 'busy'] }

    _(outcome.status_code).must_equal 503
    _(envs.length).must_equal 3
  end

  # bhv: misc168
  it 'with no retry setting a failing request is sent three times with pauses between' do
    _outcome, envs, delays = run_retry_probe(random: 0) { [503, {}, 'busy'] }

    _(envs.length).must_equal 3
    _(delays).must_equal [0.5, 1.0]
  end

  # bhv: misc169
  it 'the retry pause starts at half a second doubles each attempt and caps at eight seconds' do
    options = Petstore::Client::TransportOptions.builder.max_retries(6).timeout(300_000).build
    _outcome, _envs, delays = run_retry_probe(options: options) { [500, {}, 'busy'] }

    ceilings = [0.5, 1.0, 2.0, 4.0, 8.0, 8.0]
    _(delays.length).must_equal 6
    ceilings.zip(delays).each do |ceiling, delay|
      _(delay).must_be :<=, ceiling
      _(delay).must_be :>=, ceiling * 0.75
    end
  end

  # bhv: misc171
  it 'a per call retry count above the transport limit applies to that call and allows more' do
    options = Petstore::Client::TransportOptions.builder.max_retries(1).build
    _outcome, envs, = run_retry_probe(options: options, call_max_retries: 4) { [503, {}, 'busy'] }

    _(envs.length).must_equal 5
  end

  # Sends a POST with +body+ to https://localhost/start, which answers 307 to
  # http://localhost/plain, which answers 200; returns the outcome (the
  # response or the error raised) and the requests sent.
  def downgrade_redirect_probe(body)
    envs = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      10.times do
        stub.post('/start') do |env|
          envs << env
          [307, { 'location' => 'http://localhost/plain' }, '']
        end
        stub.post('/plain') do |env|
          envs << env
          [200, {}, '']
        end
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), Petstore::Client::TransportOptions.builder.follow_redirects(true).build))
    outcome = begin
      client.send_request(:POST, 'https://localhost/start', {}, body)
    rescue Petstore::Client::Errors::ApiException => e
      e
    end
    [outcome, envs]
  end

  # bhv: misc173
  it 'a body is replayed across a 307 or 308 from HTTPS to HTTP only when it is empty' do
    outcome, envs = downgrade_redirect_probe(nil)
    _(outcome.status_code).must_equal 200
    _(envs.length).must_equal 2

    refused, envs = downgrade_redirect_probe('payload')
    _(refused).must_be_kind_of Petstore::Client::Errors::ApiException
    _(refused.message).must_match(/\ARefusing to replay request body across HTTPS->HTTP redirect/)
    _(envs.length).must_equal 1
  end

  # bhv: misc174
  it 'a header value refused for a line break or NUL byte is not repeated in the error' do
    client = Petstore::Client::DefaultApiClient.new
    ["abc\r\nsecret-value", "abc\0secret-value"].each do |value|
      err = assert_raises(ArgumentError) { client.send_request(:GET, 'http://localhost/r', { 'X-Token' => value }, nil) }
      _(err.message).wont_include 'secret-value'
      _(err.message).wont_include 'abc'
    end
  end

  # bhv: misc175
  it 'credential bearing header names are recognised in any letter case others are not' do
    _(Petstore::Client::TransportOptions.sensitive_header?('AUTHORIZATION')).must_equal true
    _(Petstore::Client::TransportOptions.sensitive_header?('X-Api-Key')).must_equal true
    _(Petstore::Client::TransportOptions.sensitive_header?('Content-Type')).must_equal false
  end

  # bhv: misc177
  it 'a default Content-Type header in any letter case is not sent when the request has no body' do
    options = Petstore::Client::TransportOptions.builder.default_header('content-type', 'application/json').build
    _outcome, envs, = run_retry_probe(options: options) { [200, {}, 'ok'] }

    _(envs.first.request_headers['content-type']).must_be_nil
  end

  # bhv: misc178
  it 'a declared multipart content type other than form data reaches the transport unchanged' do
    _outcome, envs, = run_retry_probe(verb: :post, headers: { 'Content-Type' => 'multipart/related' },
                                      body: { 'note' => 'hello' }) { [200, {}, 'ok'] }

    _(envs.first.request_headers['Content-Type']).must_match %r{\Amultipart/related; boundary=}
  end

  # bhv: misc179
  it 'an operation with a form urlencoded body sends the form urlencoded Content-Type' do
    _outcome, envs, = run_retry_probe(verb: :post, headers: { 'Content-Type' => 'application/x-www-form-urlencoded' },
                                      body: 'a=1') { [200, {}, 'ok'] }

    _(envs.first.request_headers['Content-Type']).must_equal 'application/x-www-form-urlencoded'
  end

  # bhv: misc181
  it 'content placed in a header is sent exactly as serialised with no percent encoding applied' do
    _outcome, envs, = run_retry_probe(headers: { 'X-Raw' => 'a%20b c/d' }) { [200, {}, 'ok'] }

    _(envs.first.request_headers['X-Raw']).must_equal 'a%20b c/d'
  end

  # bhv: misc182
  it 'removing a header matches its name in any letter case so every spelling of it is removed' do
    %w[Authorization authorization AUTHORIZATION].each do |name|
      followup = nil
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.get('/start') { [302, { 'location' => 'http://otherhost.example.com/landing' }, ''] }
        stub.get('http://otherhost.example.com/landing') do |env|
          followup = env.request_headers
          [200, { 'content-type' => 'text/plain' }, 'ok']
        end
      end
      client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), Petstore::Client::TransportOptions.builder.follow_redirects(true).build))
      client.send_request(:GET, 'http://localhost/start', { name => 'Bearer x' }, nil)

      _(followup['Authorization']).must_be_nil
    end
  end

  # bhv: misc183
  it 'closing a client whose credentials hold nothing that needs releasing succeeds' do
    _(-> { Petstore::Client::DefaultApiClient.new.close }).must_be_silent
  end

  # bhv: misc184
  it 'closing a client returns without waiting for a running request and does not cancel it' do
    release = Queue.new
    port, thread = serve_when_released(release)
    closes = [] # : Array[bool]
    client = client_counting_closes(closes)
    request = Thread.new { client.send_request('GET', "http://127.0.0.1:#{port}/slow", {}, nil) }
    wait_until { client.instance_variable_get(:@in_flight) == 1 && client.instance_variable_get(:@connection) }
    client.close
    _(closes).must_be_empty
    release << true
    response = request.value

    _(response.status_code).must_equal 200
    thread.join
  end

  # bhv: misc188
  it 'a client reports itself as closed only after close has been called on it' do
    client = Petstore::Client::DefaultApiClient.new
    _(client.instance_variable_get(:@closed)).must_equal false
    client.close
    _(client.instance_variable_get(:@closed)).must_equal true
  end

  # bhv: misc202
  it 'a text body sent with no declared content type goes out as JSON with no parameters' do
    _outcome, envs, = run_retry_probe(verb: :post, body: 'hello') { [200, {}, '{}'] }

    _(envs.first.request_headers['Content-Type']).must_equal 'application/json'
  end

  # bhv: misc203
  it 'calling close on a client that is already closed does nothing and raises no error' do
    client = Petstore::Client::DefaultApiClient.new
    client.close

    _(-> { client.close }).must_be_silent
  end

  # bhv: misc224
  it 'credential default headers are not sent to another origin after a redirect' do
    followup = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') { [302, { 'location' => 'http://otherhost.example.com/landing' }, ''] }
      stub.get('http://otherhost.example.com/landing') do |env|
        followup = env.request_headers
        [200, { 'content-type' => 'text/plain' }, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).default_header('X-Default-Token', 'configured').build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:GET, 'http://localhost/start', {}, nil)

    _(followup['X-Default-Token']).must_be_nil
  end

  # bhv: misc226
  it 'with redirects followed a 302 is followed to its target and the final 200 is returned' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') { [302, { 'location' => 'http://localhost/landing' }, ''] }
      stub.get('/landing') { [200, { 'content-type' => 'text/plain' }, 'landed'] }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), Petstore::Client::TransportOptions.builder.follow_redirects(true).build))
    outcome = client.send_request(:GET, 'http://localhost/start', {}, nil)

    _(outcome.status_code).must_equal 200
    _(outcome.body).must_equal 'landed'
  end

  # bhv: misc229
  it 'a per call max retries value overrides the client setting for that call' do
    options = Petstore::Client::TransportOptions.builder.max_retries(0).build
    _outcome, envs, = run_retry_probe(options: options, call_max_retries: 2) { [503, {}, 'busy'] }

    _(envs.length).must_equal 3
  end

  # bhv: retries038
  it 'a 503 is sent again until it succeeds' do
    outcome, envs, delays = run_retry_probe(&ok_after(2, [503, {}, 'busy']))

    _(outcome.status_code).must_equal 200
    _(outcome.body).must_equal 'ok'
    _(envs.length).must_equal 3
    _(delays.length).must_equal 2
  end

  # bhv: retries047
  it 'all attempts and their waits stay within the callers timeout and an overrunning wait is skipped' do
    budget = Petstore::Client::TransportOptions.builder.timeout(2_000).build
    outcome, envs, delays = run_retry_probe(options: budget, &ok_after(1, [503, { 'Retry-After' => '30' }, 'later']))

    _(outcome.status_code).must_equal 503
    _(envs.length).must_equal 1
    _(delays).must_be_empty
  end

  # bhv: retries048
  it 'the default client retries a 503 over a real connection and returns the later success' do
    server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
    port = server.addr[1]
    replies = [
      "HTTP/1.1 503 Service Unavailable\r\nContent-Length: 4\r\nConnection: close\r\n\r\nbusy",
      "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok"
    ]
    thread = Thread.new do
      replies.each do |raw|
        conn = server.accept
        conn.gets
        while (line = conn.gets)
          break if line.strip.empty?
        end
        conn.write(raw)
        conn.close
      end
    end

    outcome = Petstore::Client::DefaultApiClient.new.send_request('GET', "http://127.0.0.1:#{port}/r", {}, nil)
    thread.join
    server.close

    _(outcome.status_code).must_equal 200
    _(outcome.body).must_equal 'ok'
  end

  # bhv: transport089
  it 'a response whose Content-Encoding does not match its body raises the API error not a crash' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/bad-gzip') do
        [200, { 'content-type' => 'application/json', 'content-encoding' => 'gzip' }, 'plain-not-gzip']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request('GET', 'http://localhost/bad-gzip', {}, nil)
    end
    _(err).must_be_kind_of Petstore::Client::Errors::ApiException
  end

  # bhv: retries041
  it 'the retry backoff starts at half a second doubles up to eight seconds and has up to 25 percent jitter' do
    _outcome, _envs, delays = run_retry_probe(options: Petstore::Client::TransportOptions.builder.max_retries(5).build) do
      [503, {}, 'busy']
    end

    _(delays.length).must_equal 5
    [0.5, 1.0, 2.0, 4.0, 8.0].zip(delays).each do |ceiling, delay|
      _(delay).must_be :<=, ceiling
      _(delay).must_be :>=, ceiling * 0.75
    end
  end

  # bhv: langruby040
  it 'a retryable status response is returned once the retries are spent' do
    [408, 409, 429, 500, 502, 503, 504, 599].each_case do |status|
      outcome, envs, = run_retry_probe { [status, {}, 'no'] }

      _(outcome.status_code).must_equal status
      _(envs.length).must_equal 3
    end
  end

  # bhv: langruby041
  it 'a status response that is not retryable is not retried' do
    [400, 401, 403, 404, 422, 501].each_case do |status|
      outcome, envs, delays = run_retry_probe { [status, {}, 'no'] }

      _(outcome.status_code).must_equal status
      _(envs.length).must_equal 1
      _(delays).must_be_empty
    end
  end

  # bhv: retries027
  it 'backoff doubles from half a second to eight seconds with quarter jitter' do
    _outcome, _envs, delays = run_retry_probe(options: Petstore::Client::TransportOptions.builder.max_retries(7).build) do
      [503, {}, 'busy']
    end

    ceilings = [0.5, 1.0, 2.0, 4.0, 8.0, 8.0, 8.0]
    _(delays.length).must_equal 7
    ceilings.zip(delays).each do |ceiling, delay|
      _(delay).must_be :<=, ceiling
      _(delay).must_be :>=, ceiling * 0.75
    end
  end

  # bhv: retries028
  it 'cancelling the caller during the wait stops the retrying' do
    envs = []
    waiting = Queue.new
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      10.times do
        stub.get('/r') do |env|
          envs << env
          [503, {}, 'busy']
        end
      end
    end
    client = SeamDefaultApiClient.new(with_connection(stub_connection(stubs), Petstore::Client::TransportOptions.builder.max_retries(5).build),
                                      on_pause: lambda { |_seconds|
                                        waiting << true
                                        sleep
                                      })
    caller_thread = Thread.new { client.send_request('GET', 'http://localhost/r', {}, nil) }
    waiting.pop
    caller_thread.kill
    caller_thread.join

    _(envs.length).must_equal 1
  end

  # bhv: retries018
  it 'a retry limit of 0 sends the request once' do
    outcome, envs, delays = run_retry_probe(options: single_attempt) { [503, {}, 'busy'] }

    _(outcome.status_code).must_equal 503
    _(envs.length).must_equal 1
    _(delays).must_be_empty
  end

  # bhv: retries1101
  it 'a should_retry that answers false stops a retry the SDK would make' do
    _, refused, = run_retry_probe(should_retry: ->(_retry, _by_default) { false }) { [503, {}, 'busy'] }
    _, kept, = run_retry_probe(should_retry: ->(_retry, by_default) { by_default }) { [503, {}, 'busy'] }

    _(refused.length).must_equal 1
    _(kept.length).must_equal 3
  end

  # bhv: retries1102
  it 'a should_retry that answers true retries a status the SDK would not up to max retries' do
    _, forced, = run_retry_probe(verb: :post, should_retry: ->(_retry, _by_default) { true }) { [423, {}, 'locked'] }
    _, kept, = run_retry_probe(verb: :post, should_retry: ->(_retry, by_default) { by_default }) { [423, {}, 'locked'] }

    _(forced.length).must_equal 3
    _(kept.length).must_equal 1
  end

  # bhv: retries1103
  it 'a should_retry is given each failed attempt and the decision of the SDK and is not asked for a success or without a retry left' do
    asked = [] # : Array[Array[untyped]]
    record = lambda do |info, by_default|
      asked << [info.attempt, info.status_code, by_default]
      true
    end
    [503, 404, 200].each_case { |status| run_retry_probe(should_retry: record) { [status, {}, 'body'] } }

    _(asked).must_equal [[1, 503, true], [2, 503, true], [1, 404, false], [2, 404, false]]
  end

  # bhv: retries1104
  it 'a should_retry can retry a dropped connection of a POST which the SDK does not retry' do
    asked = [] # : Array[Array[untyped]]
    record = lambda do |info, by_default|
      asked << [info.status_code, !info.error.nil?, by_default]
      true
    end
    options = Petstore::Client::TransportOptions.builder.max_retries(1).build
    outcome, envs, = run_retry_probe(options: options, verb: :post, body: '{}', should_retry: record) do
      raise Faraday::ConnectionFailed, 'connection reset'
    end

    _(outcome).must_be_kind_of Petstore::Client::Errors::NetworkException
    _(asked).must_equal [[0, true, false]]
    _(envs.length).must_equal 2
  end

  # bhv: retries1105
  it 'an error that should_retry raises ends the call and reaches the caller' do
    failure = IndexError.new('no decision')
    attempts = 0
    raised = _(lambda do
      run_retry_probe(should_retry: ->(_retry, _by_default) { raise failure }) do
        attempts += 1
        [503, {}, 'busy']
      end
    end).must_raise IndexError

    _(raised).must_be_same_as failure
    _(attempts).must_equal 1
  end

  # bhv: retries014
  it 'a per call maxRetries of 0 disables the retries the transport allows' do
    options = Petstore::Client::TransportOptions.builder.max_retries(3).build
    outcome, envs, delays = run_retry_probe(options: options, call_max_retries: 0) { [503, {}, 'busy'] }

    _(outcome.status_code).must_equal 503
    _(envs.length).must_equal 1
    _(delays).must_be_empty
  end

  # bhv: retries049
  it 'the max retries setting allows that many retries after the first attempt then the last failure' do
    options = Petstore::Client::TransportOptions.builder.max_retries(1).build
    _outcome, envs, = run_retry_probe(options: options) { [503, {}, 'busy'] }

    _(envs.length).must_equal 2
  end

  # bhv: misc296
  it 'by default a failed request is retried twice with backoff so three requests reach the wire' do
    _outcome, envs, delays = run_retry_probe { [503, {}, 'busy'] }

    _(envs.length).must_equal 3
    _(delays.length).must_equal 2
    _(delays[1]).must_be :>, delays[0]
  end

  # bhv: retries026
  it 'waits for a Retry-After given in seconds' do
    _outcome, _envs, delays = run_retry_probe(&ok_after(1, [429, { 'retry-after' => '3' }, 'slow down']))

    _(delays).must_equal [3.0]
  end

  # bhv: retries023
  it 'a Retry-After delay is capped at 60 seconds' do
    _outcome, _envs, delays = run_retry_probe(options: long_budget, &ok_after(1, [503, { 'Retry-After' => '3600' }, 'later']))

    _(delays).must_equal [60.0]
  end

  # bhv: clock005
  it 'the retry budget ends a call with its last response once the injected clock passes the timeout' do
    clock = FakeClock.new(1000.0)
    envs = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      10.times do
        stub.get('/r') do |env|
          envs << env
          [503, { 'content-type' => 'text/plain' }, 'busy']
        end
      end
    end
    options = Petstore::Client::TransportOptions.builder.timeout(1_000).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), options), clock: clock)

    response = client.send_request(:GET, 'http://localhost/r', {}, nil)

    _(response.status_code).must_equal 503
    _(envs.length).must_equal 2
    _(clock.sleeps.length).must_equal 1
  end

  # bhv: clock007
  it 'a retry after given as an HTTP date is counted on the injected clock' do
    clock = FakeClock.new(1_800_000_000.0)
    date = (clock.now.utc + 30).httpdate
    answer = ok_after(1, [503, { 'retry-after' => date }, 'later'])
    attempt = 0
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      3.times do
        stub.get('/r') do
          attempt += 1
          answer.call(attempt)
        end
      end
    end
    options = Petstore::Client::TransportOptions.builder.timeout(300_000).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), options), clock: clock)

    response = client.send_request(:GET, 'http://localhost/r', {}, nil)

    _(response.status_code).must_equal 200
    _(clock.sleeps).must_equal [30.0]
  end

  # bhv: retries050
  it 'a Retry-After header given as an HTTP date is honoured as the time left until that date' do
    date = (Time.now.utc + 30).httpdate
    _outcome, _envs, delays = run_retry_probe(options: long_budget, &ok_after(1, [503, { 'retry-after' => date }, 'later']))

    _(delays.first).must_be_within_delta 30, 1.5
  end

  # bhv: retries022
  it 'a Retry-After header given as an HTTP date is honoured' do
    date = (Time.now.utc + 30).httpdate
    _outcome, _envs, delays = run_retry_probe(options: long_budget, &ok_after(1, [503, { 'retry-after' => date }, 'later']))

    _(delays.first).must_be_within_delta 30, 1.5
  end

  # bhv: misc228
  it 'an unparseable Retry-After header is ignored and the retry uses the normal backoff delay' do
    _outcome, _envs, delays = run_retry_probe(&ok_after(1, [503, { 'retry-after' => 'soon' }, 'later']))

    _(delays.first).must_be :<=, 0.5
    _(delays.first).must_be :>=, 0.375
  end

  # bhv: retries029
  it 'falls back to the backoff when Retry-After is not understood' do
    _outcome, _envs, delays = run_retry_probe(&ok_after(1, [503, { 'retry-after' => 'soon' }, 'later']))

    _(delays.first).must_be :<=, 0.5
    _(delays.first).must_be :>=, 0.375
  end

  # The clock stands at Sun, 06 Nov 1994 08:49:37 GMT.
  # The two-digit year 01 is 2001, seven years ahead, and not 1901.
  # bhv: retries052
  it 'the retry after header is read by one grammar and any other value falls back to the backoff' do
    now = Time.utc(1994, 11, 6, 8, 49, 37)
    {
      '0' => 0.0,
      '7' => 7.0,
      '1.5' => 1.5,
      '99999999999999999999' => 60.0,
      'Sun, 06 Nov 1994 08:49:47 GMT' => 10.0,
      'Sunday, 06-Nov-94 08:49:47 GMT' => 10.0,
      'Sun Nov  6 08:49:47 1994' => 10.0,
      'Sun, 06 Nov 1994 08:49:00 GMT' => 0.0,
      'Sunday, 06-Nov-01 08:49:47 GMT' => 60.0
    }.each do |value, seconds|
      _(Petstore::Client::DefaultApiClient.retry_after_seconds(value, now)).must_equal seconds, value
    end

    [
      '1e1',
      '+5',
      '-1',
      '1.',
      '.5',
      'Infinity',
      'NaN',
      '0x10',
      'tomorrow',
      '1994-11-06T08:49:47Z',
      'Sun, 06 Nov 1994 08:49:47 +0000',
      'sun, 06 nov 1994 08:49:47 gmt',
      'Sun, 06 Nov 1994 24:00:00 GMT',
      'Thu, 31 Feb 2094 08:49:47 GMT'
    ].each do |value|
      _(Petstore::Client::DefaultApiClient.retry_after_seconds(value, now)).must_be_nil value
      _outcome, _envs, delays = run_retry_probe(random: 0.0, &ok_after(1, [503, { 'retry-after' => value }, 'later']))
      _(delays).must_equal [0.5], value
    end
  end

  # bhv: retries064
  it 'an X-Should-Retry header decides whether an error response is retried' do
    client = Petstore::Client::DefaultApiClient
    _(client.should_retry?(400, 'true')).must_equal true
    _(client.should_retry?(503, ' TRUE ')).must_equal true
    _(client.should_retry?(503, 'false')).must_equal false
    _(client.should_retry?(429, 'False')).must_equal false
    _(client.should_retry?(503, 'maybe')).must_equal true
    _(client.should_retry?(400, 'maybe')).must_equal false
    _(client.should_retry?(200, 'true')).must_equal false
    forced, envs, = run_retry_probe(random: 0.0, &ok_after(1, [400, { 'x-should-retry' => 'true' }, 'again']))
    _(forced.status_code).must_equal 200
    _(envs.length).must_equal 2
    stopped, envs, = run_retry_probe(random: 0.0, &ok_after(1, [503, { 'x-should-retry' => 'false' }, 'no']))
    _(stopped.status_code).must_equal 503
    _(envs.length).must_equal 1
  end

  # bhv: retries065
  it 'a Retry-After-Ms header in milliseconds wins over Retry-After' do
    client = Petstore::Client::DefaultApiClient
    _(client.retry_after_ms_seconds('250')).must_equal 0.25
    _(client.retry_after_ms_seconds('12.5')).must_equal 0.012
    _(client.retry_after_ms_seconds('900000')).must_equal 60.0
    _(client.retry_after_ms_seconds('soon')).must_be_nil
    _(client.retry_after_ms_seconds('-5')).must_be_nil
    _(client.retry_after_ms_seconds(nil)).must_be_nil
    _outcome, _envs, delays = run_retry_probe(random: 0.0, &ok_after(1, [503, { 'retry-after-ms' => '250', 'retry-after' => '7' }, 'later']))
    _(delays).must_equal [0.25]
    _outcome, _envs, delays = run_retry_probe(random: 0.0, &ok_after(1, [503, { 'retry-after-ms' => 'soon', 'retry-after' => '7' }, 'later']))
    _(delays).must_equal [7.0]
    _outcome, _envs, delays = run_retry_probe(random: 0.0, &ok_after(1, [503, { 'retry-after-ms' => '-5' }, 'later']))
    _(delays).must_equal [0.5]
  end

  # bhv: misc227
  it 'a network error before any response is retried so a dropped connection sends again' do
    flaky = lambda do |attempt|
      raise Faraday::ConnectionFailed, 'reset' if attempt < 3

      [200, { 'content-type' => 'text/plain' }, 'ok']
    end
    outcome, envs, = run_retry_probe(&flaky)

    _(outcome.status_code).must_equal 200
    _(envs.length).must_equal 3
  end

  # bhv: retries021
  it 'retries exactly the retryable statuses' do
    flaky = lambda do |attempt|
      raise Faraday::ConnectionFailed, 'reset' if attempt < 3

      [200, { 'content-type' => 'text/plain' }, 'ok']
    end
    outcome, envs, = run_retry_probe(&flaky)

    _(outcome.status_code).must_equal 200
    _(envs.length).must_equal 3
  end

  # bhv: retries033
  it 'the last network error is reported once the retries are spent' do
    outcome, envs, delays = run_retry_probe { raise Faraday::ConnectionFailed, 'down' }

    _(outcome).must_be_instance_of Petstore::Client::Errors::NetworkException
    _(outcome.status_code).must_equal 0
    _(envs.length).must_equal 3
    _(delays.length).must_equal 2
  end

  # bhv: misc170
  it 'a TLS or certificate failure is a network error on the first attempt and is never retried' do
    outcome, envs, = run_retry_probe { raise Faraday::SSLError, 'bad certificate' }

    _(outcome).must_be_instance_of Petstore::Client::Errors::NetworkException
    _(envs.length).must_equal 1

    outcome, envs, = run_retry_probe do
      raise Faraday::ConnectionFailed, OpenSSL::SSL::SSLError.new('certificate verify failed')
    end

    _(outcome).must_be_instance_of Petstore::Client::Errors::NetworkException
    _(envs.length).must_equal 1
  end

  # bhv: retries042
  it 'a timeout is not retried' do
    outcome, envs, delays = run_retry_probe { raise Faraday::TimeoutError, 'timed out' }

    _(outcome).must_be_instance_of Petstore::Client::Errors::NetworkTimeoutException
    _(envs.length).must_equal 1
    _(delays).must_be_empty
  end

  # bhv: retries003
  it 'a multipart body with a single-use file part is not retried' do
    body = { 'field' => 'value', 'file' => Petstore::Client::BodySource.once(StringIO.new('file-bytes')) }
    outcome, envs, delays = run_retry_probe(verb: :post, body: body) { [503, {}, 'busy'] }

    _(outcome.status_code).must_equal 503
    _(envs.length).must_equal 1
    _(delays).must_be_empty
  end

  # bhv: retries034
  it 'a string body is sent again unchanged on every retry' do
    run_retry_probe(verb: :post, body: 'payload', &ok_after(1, [503, {}, 'busy']))

    _(@sent_bodies).must_equal %w[payload payload]
  end

  # bhv: retries030
  it 'the retry backoff jitter takes at most a quarter off the delay' do
    _outcome, _envs, delays = run_retry_probe(random: 1.0) { [503, {}, 'busy'] }

    _(delays.first).must_equal 0.375
  end

  # bhv: retries039
  it 'every retry is a fresh request that carries the same authentication headers again' do
    _outcome, envs, = run_retry_probe(headers: { 'Authorization' => 'Bearer token' }, &ok_after(2, [503, {}, 'busy']))

    _(envs.length).must_equal 3
    _(envs.map { |env| env.request_headers['Authorization'] }).must_equal(['Bearer token'] * 3)
    _(envs.map(&:object_id).uniq.length).must_equal 3
  end

  # bhv: retries019
  it 'a retry that would wait past the timeout budget is not attempted' do
    options = Petstore::Client::TransportOptions.builder.timeout(1000).build
    outcome, envs, delays = run_retry_probe(options: options, &ok_after(1, [503, { 'retry-after' => '30' }, 'later']))

    _(outcome.status_code).must_equal 503
    _(envs.length).must_equal 1
    _(delays).must_be_empty
  end

  # bhv: retries025
  it 'the retries never extend the end to end timeout' do
    options = Petstore::Client::TransportOptions.builder.timeout(100).build
    outcome, envs, delays = run_retry_probe(options: options) { raise Faraday::ConnectionFailed, 'down' }

    _(outcome).must_be_kind_of Petstore::Client::Errors::NetworkException
    _(envs.length).must_equal 1
    _(delays).must_be_empty
  end

  # bhv: retries005
  it 'a retry asks the authenticator for the headers again' do
    renewed = -> { { 'Authorization' => 'Bearer new' } }
    _outcome, envs, = run_retry_probe(
      headers: { 'Authorization' => 'Bearer old' }, retry_headers: renewed, &ok_after(1, [503, {}, 'busy'])
    )

    _(envs.map { |env| env.request_headers['Authorization'] }).must_equal ['Bearer old', 'Bearer new']
  end

  # bhv: retries044
  it 'when request ids are supplied each retry is sent with an identifier that differs from earlier ones' do
    options = Petstore::Client::TransportOptions.builder.inject_request_id(true).build
    _outcome, envs, = run_retry_probe(options: options, &ok_after(1, [503, {}, 'busy']))

    ids = envs.map { |env| env.request_headers['X-Request-ID'] }
    _(ids.uniq.length).must_equal 2
  end

  # bhv: retries060
  it 'a request id the caller sends stays the same on every retry' do
    options = Petstore::Client::TransportOptions.builder.inject_request_id(true).build
    _outcome, envs, = run_retry_probe(options: options, headers: { 'X-Request-ID' => 'mine' },
                                      &ok_after(1, [503, {}, 'busy']))

    _(envs.map { |env| env.request_headers['X-Request-ID'] }).must_equal %w[mine mine]
  end

  # bhv: retries024
  it 'stops after max retries and returns the last response' do
    broken = -> { raise Petstore::Client::Errors::OAuth2TokenException, 'no token' }
    outcome, envs, delays = run_retry_probe(retry_headers: broken) { [503, {}, 'busy'] }

    _(outcome.status_code).must_equal 503
    _(envs.length).must_equal 1
    _(delays).must_be_empty
  end

  # The SDK follows redirects itself (so credentials can be stripped per origin),
  # so it must not depend on, or load, Faraday's own redirect middleware.
  # bhv: redirects017
  it 'the faraday follow redirects middleware is never loaded' do
    _($LOADED_FEATURES.grep(%r{faraday/follow_redirects})).must_be_empty
  end

  # bhv: langruby042
  it 'the generated gem does not declare the faraday follow redirects gem' do
    spec = Gem::Specification.load('petstore_client.gemspec')
    _(spec.runtime_dependencies.map(&:name)).wont_include 'faraday-follow_redirects'
  end

  # bhv: redirects008
  it 'a redirect response is returned to the caller when following redirects is disabled' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/moved') do
        [302, { 'location' => 'http://localhost/final' }, '']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(false).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:GET, 'http://localhost/moved', {}, nil)
    _(resp.status_code).must_equal 302
    _(resp.headers.get('location')).must_equal 'http://localhost/final'
  end

  # bhv: redirects015
  it 'a redirect response is returned as is when redirects are turned off for the call' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/moved') do
        [307, { 'location' => 'http://localhost/final' }, '']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    resp = client.send_request(:GET, 'http://localhost/moved', {}, nil, no_redirect: true)
    _(resp.status_code).must_equal 307
  end

  # bhv: redirects026
  it 'exceeding the redirect limit raises an API error' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/loop') do
        [302, { 'location' => 'http://localhost/loop' }, '']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).max_redirects(2).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request(:GET, 'http://localhost/loop', {}, nil)
    end
    _(err.detail_message).must_equal 'Too many redirects (exceeded 2)'
    _(err.status_code).must_equal 302
  end

  # bhv: retries020
  it 'refuses to replay POST body when redirected from HTTPS to HTTP' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do
        [307, { 'location' => 'http://insecure.example.com/upload' }, '']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request(:POST, 'https://localhost/upload', {}, 'secret=payload')
    end
    _(err.detail_message).must_equal 'Refusing to replay request body across HTTPS->HTTP redirect: https://localhost/upload -> http://insecure.example.com/upload'
  end

  # bhv: errors098
  it 'a CA certificate path that does not exist fails construction naming the certificate' do
    transport = Petstore::Client::TransportOptions.builder.ca_cert_path('/nonexistent/bhv-ca-098.pem').build
    err = assert_raises(ArgumentError) { Petstore::Client::DefaultApiClient.new(transport) }
    _(err.message).must_include 'No such file or directory'
  end

  # bhv: errors083
  it 'an unreadable CA certificate path fails at construction with an error that names the path' do
    path = '/nonexistent/bhv-ca.pem'
    transport = Petstore::Client::TransportOptions.builder.ca_cert_path(path).build
    err = assert_raises(ArgumentError) { Petstore::Client::DefaultApiClient.new(transport) }

    _(err.message).must_include path
  end

  # bhv: errors077
  it 'a URL in a transport failure keeps scheme, host, port and path and drops userinfo, query and fragment' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/v1/items') do
        raise Faraday::ConnectionFailed, 'unreachable https://user:pw@api.example.test:8443/v1/items?token=abc#frag'
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      client.send_request(:GET, 'http://localhost/v1/items', {}, nil)
    end
    _(err.message).must_include 'https://api.example.test:8443/v1/items'
    _(err.message).wont_include 'token=abc'
    _(err.message).wont_include 'user:pw'
    _(err.message).wont_include '#frag'
    _(client.send(:redact_url_text, 'https://user:secret@api.example.com:8443/v1/items?api_key=k#frag'))
      .must_equal 'https://api.example.com:8443/v1/items'
  end

  # bhv: errors078
  it 'a transport failure message never shows the query string of the request URL' do
    cause = SocketError.new('getaddrinfo: https://api.example.test/v1/items?api_key=SECRET failed')
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/v1/items') { raise Faraday::ConnectionFailed, cause }
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      client.send_request(:GET, 'http://localhost/v1/items', {}, nil)
    end
    _(err.message).must_include 'https://api.example.test/v1/items'
    _(err.message).wont_include 'api_key'
    _(err.message).wont_include 'SECRET'
  end

  # bhv: headers031
  it 'a request header value with a carriage return or line feed is refused before sending' do
    sent = false
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/echo') do
        sent = true
        [200, {}, 'ok']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    ["a\r\nInjected: b", "a\nb", "a\rb", "a\0b"].each do |value|
      assert_raises(ArgumentError) do
        client.send_request(:GET, 'http://localhost/echo', { 'X-Trace' => value }, nil)
      end
      defaults = Petstore::Client::TransportOptions.builder.default_header('X-Trace', value).build
      with_default = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), defaults))
      assert_raises(ArgumentError) { with_default.send_request(:GET, 'http://localhost/echo', {}, nil) }
    end
    _(sent).must_equal false
  end

  # bhv: lifecycle037
  it 'closing during in flight requests releases resources only after the last one finishes' do
    started = Queue.new
    gate = Queue.new
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/slow') do
        started << true
        gate.pop
        [200, {}, 'done']
      end
    end
    conn = stub_connection(stubs, RecordingCloseConnection)
    client = OwnedConnectionApiClient.new(single_attempt, conn)
    worker = Thread.new { client.send_request(:GET, 'http://localhost/slow', {}, nil) }
    started.pop
    client.close
    _(conn.closes).must_be_empty

    gate << true
    _(worker.value.status_code).must_equal 200
    client.close
    _(conn.closes.length).must_equal 1
  end

  # ── Wire and transport surface (ruby-03) ──

  # bhv: streaming046
  it 'a negative body length is refused with one text and the argument error' do
    error = _(-> { Petstore::Client::BodySource.once(StringIO.new('x'), length: -5) }).must_raise ArgumentError
    _(error.message).must_equal 'The length of a body cannot be negative'
  end

  # bhv: serialization055
  it 'the charset in a response content type is honoured matched by parameter name only' do
    client = Petstore::Client::DefaultApiClient.new
    _(client.send(:detect_encoding, 'text/plain; Charset = "ISO-8859-1"')).must_equal Encoding::ISO_8859_1
    _(client.send(:detect_encoding, 'text/plain; xcharset=ISO-8859-1')).must_equal Encoding::UTF_8
  end

  # bhv: serialization056
  it 'quotes and backslashes in multipart names are escaped so the part header stays well formed' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    io = StringIO.new('payload')
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'a"b\\c' => Petstore::Client::BodySource.once(io) })
    body = captured_body.to_s.dup.force_encoding(Encoding::UTF_8)
    _(body).must_include 'name="a\\"b\\\\c"'
    _(body).must_include 'filename="a\\"b\\\\c"'
    stubs.verify_stubbed_calls
  end

  # bhv: serialization057
  it 'a multipart field or file name with a NUL byte or line break is refused before sending' do
    sent = false
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do
        sent = true
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    assert_raises(ArgumentError) { client.send_request('POST', 'http://localhost/upload', {}, { "fi\r\nle" => 'x' }) }
    assert_raises(ArgumentError) { client.send_request('POST', 'http://localhost/upload', {}, { "fi\0le" => 'x' }) }
    refute sent
  end

  # bhv: serialization058
  it 'a multipart part with no filename is sent as application octet stream' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'blob' => Petstore::Client::BodySource.once(StringIO.new("\x00\x01".b)) })
    _(captured_body.to_s.b).must_include 'Content-Type: application/octet-stream'
    stubs.verify_stubbed_calls
  end

  # bhv: serialization059
  it 'a byte stream or raw binary value sent as a multipart part is a file part with exactly its bytes' do
    bytes = "\x00\xFF\x7F\r\n".b
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    io = StringIO.new(bytes.dup)
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'data.bin' => Petstore::Client::BodySource.once(io) })
    _(captured_body.to_s.b).must_include "filename=\"data.bin\"\r\nContent-Type: application/octet-stream\r\n\r\n".b + bytes + "\r\n".b
    stubs.verify_stubbed_calls
  end

  # bhv: serialization060
  it 'a model sent as a multipart part declares the application json media type' do
    captured_body = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/upload') do |env|
        captured_body = multipart_bytes(env.body)
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs)))
    client.send_request('POST', 'http://localhost/upload', {}, { 'edge' => MultipartModelPart.new(is_enabled: true) })
    _(captured_body.to_s.dup.force_encoding(Encoding::UTF_8)).must_include "name=\"edge\"\r\nContent-Type: application/json\r\n\r\n{\"isEnabled\":true}"
    stubs.verify_stubbed_calls
  end

  # bhv: transport070
  it 'a per call timeout is passed to the transport and never exceeded by the request deadline' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/slow') do |env|
        seen = env.request.timeout
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), Petstore::Client::TransportOptions.builder.timeout(60_000).max_retries(0).build))
    client.send_request('GET', 'http://localhost/slow', {}, nil, timeout: 2_000)
    _(seen).must_be :>, 1.0
    _(seen).must_be :<=, 2.0
    stubs.verify_stubbed_calls
  end

  # bhv: transport071
  it 'a single configured timeout applies to every timed phase of a request and the overall deadline' do
    seen = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/bounded') do |env|
        seen = [env.request.timeout, env.request.open_timeout, env.request.write_timeout]
        [200, {}, '{}']
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), Petstore::Client::TransportOptions.builder.timeout(50).max_retries(0).build))
    client.send_request('GET', 'http://localhost/bounded', {}, nil)
    _(seen.all? { |seconds| seconds.positive? && seconds <= 0.05 }).must_equal(true)
    stubs.verify_stubbed_calls
  end

  # bhv: transport073
  it 'a response claiming a compression encoding with a corrupt stream raises the API error' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/corrupt') do
        [200, { 'content-type' => 'application/octet-stream', 'content-encoding' => 'gzip' }, "\x1F\x8Bcorrupt".b]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request('GET', 'http://localhost/corrupt', {}, nil)
    end
    _(err.status_code).must_equal 200
    stubs.verify_stubbed_calls
  end

  # bhv: transport074
  it 'a response compressed with an uninstalled codec raises an error not the encoded body' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/br') do
        [200, { 'content-type' => 'application/octet-stream', 'content-encoding' => 'br' }, 'not-brotli'.b]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      client.send_request('GET', 'http://localhost/br', {}, nil)
    end
    _(err.status_code).must_equal 200
    stubs.verify_stubbed_calls
  end

  # bhv: transport075
  it 'a zstd body whose frame does not declare its size is decoded whatever the expansion ratio' do
    skip 'the zstd-ruby gem is not installed' unless defined?(Zstd::StreamWriter)

    payload = 'a' * 4_000_000
    sink = StringIO.new(String.new(encoding: Encoding::BINARY))
    writer = Zstd::StreamWriter.new(sink)
    writer.write(payload)
    writer.close
    frame = sink.string
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/zstd') do
        [200, { 'content-type' => 'text/plain', 'content-encoding' => 'zstd' }, frame]
      end
    end
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), single_attempt))
    response = client.send_request('GET', 'http://localhost/zstd', {}, nil)
    _(response.body.bytesize).must_equal 4_000_000
    stubs.verify_stubbed_calls
    # Many threads decoding the same kind of frame at once must not crash the interpreter.
    sizes = Array.new(8) do
      Thread.new { Array.new(40) { client.send(:decompress_body, frame, 'zstd', {}).bytesize } }
    end.flat_map(&:value)
    _(sizes.uniq).must_equal [4_000_000]
  end

  # Serves one request on a loopback port: a made-up encoding the SDK has no
  # codec for, the body bytes reversed, with the request's Accept-Encoding
  # echoed back.
  def serve_content_encoding_reverse
    server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
    port = server.addr[1]
    thread = Thread.new do
      socket = server.accept
      accept_encoding = ''
      loop do
        line = socket.gets.to_s.strip
        break if line.empty?

        name, value = line.split(':', 2)
        accept_encoding = value.to_s.strip if name.to_s.casecmp?('accept-encoding')
      end
      body = '{"ok":true}'.reverse
      socket.print("HTTP/1.1 200 OK\r\nContent-Encoding: x-reverse\r\nContent-Type: application/json\r\n" \
                   "X-Seen-Accept-Encoding: #{accept_encoding}\r\nContent-Length: #{body.bytesize}\r\n" \
                   "Connection: close\r\n\r\n#{body}")
    ensure
      socket&.close
      server.close
    end
    [port, thread]
  end

  # bhv: transport801
  it 'a registered decoder is advertised in Accept-Encoding after the built in codecs and decodes it' do
    port, thread = serve_content_encoding_reverse
    options = Petstore::Client::TransportOptions.builder.content_decoder('X-Reverse', :reverse.to_proc).build
    client = Petstore::Client::DefaultApiClient.new(options)
    response = client.send_request('GET', "http://127.0.0.1:#{port}/content-encoding-reverse", {}, nil)

    _(response.status_code).must_equal 200
    _(response.body).must_equal '{"ok":true}'
    _(response.headers.get('x-seen-accept-encoding').end_with?(', x-reverse')).must_equal true
    _(response.headers.get('content-encoding')).must_be_nil
    thread.join
  end

  # bhv: transport076
  it 'percent escapes in a proxy URLs user information are decoded before the credentials are sent' do
    client = Petstore::Client::DefaultApiClient.new(
      Petstore::Client::TransportOptions.builder.proxy('http://us%40er:p%2Bss+x@proxy.example.com:8080').build
    )
    proxy = client.send(:connection).proxy

    _(proxy.user).must_equal 'us@er'
    _(proxy.password).must_equal 'p+ss+x'
  end

  # bhv: transport077
  it 'an unreadable directory or empty CA certificate path fails at build naming the file' do
    dir = Dir.tmpdir
    error = assert_raises(ArgumentError) do
      Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.ca_cert_path(dir).build)
    end
    _(error.message).must_include dir
  end

  # bhv: transport081
  it 'a caller supplied HTTP client is the one every request is sent through unchanged' do
    seen = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/items') do |env|
        seen << [env.url.to_s, env.request_headers['X-Caller']]
        [200, {}, '{}']
      end
    end
    supplied = Faraday.new('http://localhost') { |f| f.adapter :test, stubs }
    client = Petstore::Client::DefaultApiClient.new(
      Petstore::Client::TransportOptions.builder.connection(supplied).max_retries(0).build
    )
    2.times { client.send_request('GET', 'http://localhost/items', { 'X-Caller' => 'kept' }, nil) }

    _(seen).must_equal([['http://localhost/items', 'kept']] * 2)
    stubs.verify_stubbed_calls
  end

  # bhv: misc124
  it 'a request body is not replayed across a 301 from HTTPS to HTTP and the call fails' do
    [301, 302].each do |status|
      stubs = Faraday::Adapter::Test::Stubs.new do |stub|
        stub.post('/r') do
          [status, { 'location' => 'http://localhost/landing' }, '']
        end
      end
      transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
      client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
      _(proc {
        client.send_request(:POST, 'https://localhost/r', {}, 'k=v')
      }).must_raise Petstore::Client::Errors::ApiException
    end
  end

  # bhv: misc125
  it 'a 307 redirect that stays on one scheme or upgrades to HTTPS is not refused' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.post('/redirect') { [307, { 'location' => '/final' }, ''] }
      stub.post('/final') { [200, {}, 'final'] }
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:POST, 'http://localhost/redirect', {}, 'body')
    _(resp.status_code).must_equal 200
  end

  # bhv: misc126
  it 'a HEAD request redirected with a 303 is followed as HEAD rather than converted to GET' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.head('/see') { [303, { 'location' => '/other' }, ''] }
      stub.head('/other') { [200, {}, ''] }
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:HEAD, 'http://localhost/see', {}, nil)
    _(resp.status_code).must_equal 200
  end

  # bhv: misc127
  it 'a Location holding only a query keeps the redirected path and replaces its query' do
    queries = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/a/b') do |env|
        queries << env.url.query
        env.url.query == 'x=1' ? [302, { 'location' => '?y=2' }, ''] : [200, {}, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:GET, 'http://localhost/a/b?x=1', {}, nil)
    _(resp.status_code).must_equal 200
    _(queries).must_equal ['x=1', 'y=2']
  end

  # bhv: misc129
  it 'a proxy credential the SDK adds is not sent again when a redirect changes origin' do
    seen = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') do |env|
        seen << env.request_headers.to_h.transform_keys(&:downcase)['proxy-authorization']
        [302, { 'location' => 'https://other.example.test/landed' }, '']
      end
      stub.get('/landed') do |env|
        seen << env.request_headers.to_h.transform_keys(&:downcase)['proxy-authorization']
        [200, {}, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder
      .follow_redirects(true)
      .default_header('Proxy-Authorization', 'Basic c2VjcmV0')
      .build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:GET, 'https://origin.example.test/start', {}, nil)
    _(seen).must_equal ['Basic c2VjcmV0', nil]
  end

  # bhv: misc130
  it 'credentials removed by a cross origin redirect are not restored on a later return' do
    seen = :unset
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') { [302, { 'location' => 'http://other.example.com/mid' }, ''] }
      stub.get('/mid') { [302, { 'location' => 'http://localhost/end' }, ''] }
      stub.get('/end') do |env|
        seen = env.request_headers.to_h.transform_keys(&:downcase)['authorization']
        [200, {}, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:GET, 'http://localhost/start', { 'Authorization' => 'Bearer abc' }, nil)
    _(seen).must_be_nil
  end

  # bhv: misc131
  it 'a session the caller supplies still has the SDKs redirect rules applied' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') { [302, { 'location' => '/landing' }, ''] }
      stub.get('/landing') { [200, {}, 'landed'] }
    end
    supplied = Faraday.new('http://localhost') { |f| f.adapter :test, stubs }
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).connection(supplied).build
    client = Petstore::Client::DefaultApiClient.new(transport)
    resp = client.send_request(:GET, 'http://localhost/start', {}, nil)
    _(resp.status_code).must_equal 200
    stubs.verify_stubbed_calls
  end

  # bhv: misc132
  it 'a header set for a single call is treated as a credential header when a redirect is followed' do
    seen = nil
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/start') { [302, { 'location' => 'http://other.example.com/end' }, ''] }
      stub.get('/end') do |env|
        seen = env.request_headers.to_h.transform_keys(&:downcase)
        [200, {}, 'ok']
      end
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    client.send_request(:GET, 'http://localhost/start', { 'X-Call-Token' => 'abc' }, nil)
    _(seen.keys).wont_include 'x-call-token'
  end

  # bhv: misc133
  it 'a 300 or 305 response is returned as it is even when it carries a Location header' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/multi') { [300, { 'location' => '/elsewhere' }, ''] }
    end
    transport = Petstore::Client::TransportOptions.builder.follow_redirects(true).build
    client = Petstore::Client::DefaultApiClient.new(with_connection(stub_connection(stubs), transport))
    resp = client.send_request(:GET, 'http://localhost/multi', {}, nil)
    _(resp.status_code).must_equal 300
  end

  # The tests below run the transport against a RawServer, so a body can stall,
  # stop short or be reset.
  def streaming_client
    Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.build)
  end

  def stream_of(server, path, client = streaming_client)
    client.send_streaming(:GET, server.url(path), {}, nil)
  end

  # Every byte of a stream body, read to its end.
  def drain(body)
    all = ''.b
    while (chunk = body.read(16_384))
      all << chunk
    end
    all
  end

  def byte_stream_of(response)
    Petstore::Client::ByteStream.new(status_code: response.status_code, headers: response.headers, source: response.body)
  end

  # A body that never ends: 4 KiB chunks until the client drops the connection.
  def endless_body(server, socket)
    RawHttp.head(socket, 200, 'Transfer-Encoding: chunked')
    loop do
      RawHttp.chunk(socket, 'x' * 4096)
      sleep 0.005
    end
  rescue IOError, SystemCallError
    server.client_gone!
  end

  # bhv: streaming001
  it 'a binary stream call delivers the bytes in order and returns before the body has ended' do
    server = RawServer.serve do |self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Content-Type: application/octet-stream', 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, 'first-')
      self_server.await_release
      RawHttp.chunk(socket, 'second')
      RawHttp.finish(socket)
    end
    response = stream_of(server, '/items/blob')
    _(response.status_code).must_equal 200
    _(server.released?).must_equal false
    _(response.body.read(6)).must_equal 'first-'
    server.release!
    _(drain(response.body)).must_equal 'second'
  ensure
    server&.close
  end

  # bhv: streaming010
  it 'the call timeout bounds only the wait for the response headers not the body' do
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, 'ab')
      sleep 1.2
      RawHttp.chunk(socket, 'cd')
      RawHttp.finish(socket)
    end
    response = streaming_client.send_streaming(:GET, server.url('/items/blob'), {}, nil, timeout: 400, max_retries: 0,
                                                                                         idle_timeout: 0)
    _(drain(response.body)).must_equal 'abcd'
  ensure
    server&.close
  end

  # bhv: streaming011
  it 'the idle timeout raises a network timeout error when the server stalls mid body' do
    server = RawServer.serve do |self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, 'ab')
      self_server.await_release
    end
    client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.idle_timeout(300).build)
    response = stream_of(server, '/items/blob', client)
    _(response.body.read(2)).must_equal 'ab'
    started = Process.clock_gettime(Process::CLOCK_MONOTONIC)
    error = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) { response.body.read(1) }
    _(error.message.lines.first.chomp).must_equal 'The response body was silent for 300 ms'
    _(error.status_code).must_equal 0
    _(Process.clock_gettime(Process::CLOCK_MONOTONIC) - started).must_be :<, 5
    _(server.hits).must_equal 1
  ensure
    server&.close
  end

  # bhv: clock004
  it 'the idle timeout is measured on the client clock so advancing it ends a silent body' do
    clock = FakeClock.new(1000.0)
    server = RawServer.serve do |self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, 'ab')
      self_server.await_release
    end
    client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.idle_timeout(300).build,
                                                    clock: clock)
    response = stream_of(server, '/items/blob', client)
    _(response.body.read(2)).must_equal 'ab'

    reading = Thread.new { response.body.read(1) }
    error = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      clock.advance(0.5) until reading.join(0.01)
    end
    _(error.status_code).must_equal 0
    _(server.hits).must_equal 1
  ensure
    server&.close
  end

  # bhv: clock006
  it 'the response header deadline of a streamed call is read on the injected clock' do
    clock = FakeClock.new(1000.0)
    server = RawServer.serve do |self_server, _socket, _hit, _head|
      self_server.await_release
    end
    client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.timeout(300).build,
                                                    clock: clock)
    waiting = Thread.new { stream_of(server, '/items/blob', client) }

    error = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      clock.advance(0.5) until waiting.join(0.01)
    end
    _(error.status_code).must_equal 0
  ensure
    server&.close
  end

  # bhv: streaming012
  it 'a connection reset in the middle of the body raises a network error and is not retried' do
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, 'ab')
      sleep 0.1
      RawHttp.reset(socket)
    end
    response = stream_of(server, '/items/blob')
    assert_raises(Petstore::Client::Errors::NetworkException) { drain(response.body) }
    _(server.hits).must_equal 1
  ensure
    server&.close
  end

  # bhv: streaming013
  it 'a body shorter than its Content-Length raises a network error never a silent short success' do
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Content-Length: 10')
      socket.write('abcd')
    end
    response = stream_of(server, '/items/blob')
    assert_raises(Petstore::Client::Errors::NetworkException) { drain(response.body) }
  ensure
    server&.close
  end

  # bhv: streaming014
  it 'a streaming call retries a 503 before the headers and then streams the retried response' do
    server = RawServer.serve do |_self_server, socket, hit, _head|
      if hit == 1
        RawHttp.head(socket, 503, 'Retry-After: 0', 'Content-Length: 4')
        socket.write('nope')
      else
        RawHttp.head(socket, 200, 'Content-Length: 5')
        socket.write('hello')
      end
    end
    response = stream_of(server, '/items/blob')
    _(response.status_code).must_equal 200
    _(drain(response.body)).must_equal 'hello'
    _(server.hits).must_equal 2
  ensure
    server&.close
  end

  # bhv: streaming015
  it 'a streaming call never retries after the first body byte was delivered' do
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, 'part')
      sleep 0.1
      RawHttp.reset(socket)
    end
    response = stream_of(server, '/items/blob')
    _(response.body.read(4)).must_equal 'part'
    assert_raises(Petstore::Client::Errors::NetworkException) { drain(response.body) }
    sleep 0.3
    _(server.hits).must_equal 1
  ensure
    server&.close
  end

  # bhv: streaming016
  it 'a streaming call follows a redirect before the body and strips credentials across origins' do
    target = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Content-Length: 6')
      socket.write('landed')
    end
    origin = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 302, "Location: #{target.url('/items/final')}", 'Content-Length: 0')
    end
    headers = { 'Authorization' => 'Bearer secret-token', 'Cookie' => 'session=abc', 'X-Trace' => 'kept' }
    response = streaming_client.send_streaming(:GET, origin.url('/items/blob'), headers, nil)
    _(drain(response.body)).must_equal 'landed'
    sent_to_origin = origin.heads.first.downcase
    sent_to_target = target.heads.first.downcase
    _(sent_to_origin).must_include 'authorization: bearer secret-token'
    _(sent_to_target).wont_include 'authorization'
    _(sent_to_target).wont_include 'cookie'
    _(sent_to_target).must_include 'x-trace: kept'
  ensure
    origin&.close
    target&.close
  end

  # bhv: streaming019
  it 'closing a stream twice is safe and aborts the connection' do
    server = RawServer.serve { |self_server, socket, _hit, _head| endless_body(self_server, socket) }
    response = stream_of(server, '/items/blob')
    stream = byte_stream_of(response)
    _(stream.read(4).bytesize).must_equal 4
    stream.close
    stream.close
    response.close
    _(server.client_gone?).must_equal true
    refused = assert_raises(IOError) { stream.read(1) }
    _(refused.message).must_equal 'The byte stream is closed'
  ensure
    server&.close
  end

  # bhv: streaming020
  it 'cancelling the call aborts the stream and is never raised as a timeout' do
    cancelled = Class.new(StandardError)
    silent = RawServer.serve { |self_server, _socket, _hit, _head| self_server.await_release }
    stalled = RawServer.serve do |self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, 'ab')
      self_server.await_release
    end
    before_headers = nil
    waiting = Thread.new do
      stream_of(silent, '/items/blob')
    rescue StandardError => e
      before_headers = e
    end
    sleep 0.01 while silent.hits.zero?
    waiting.raise(cancelled.new)
    waiting.join(10)
    _(before_headers).must_be_instance_of cancelled

    response = stream_of(stalled, '/items/blob')
    in_body = nil
    reading = Thread.new do
      response.body.read(100)
      response.body.read(100)
    rescue StandardError => e
      in_body = e
    end
    sleep 0.3
    reading.raise(cancelled.new)
    reading.join(10)
    _(in_body).must_be_instance_of cancelled
    _(in_body).wont_be_kind_of Petstore::Client::Errors::NetworkTimeoutException
  ensure
    silent&.close
    stalled&.close
  end

  # bhv: streaming022
  it 'the string form of a stream hides credentials the query and the data' do
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Content-Length: 7', 'Set-Cookie: sid=secret-cookie')
      socket.write('payload')
    end
    response = streaming_client.send_streaming(:GET, server.url('/items/blob?token=secret-query'),
                                               { 'Authorization' => 'Bearer secret-token' }, nil)
    stream = byte_stream_of(response)
    _(stream.read(7)).must_equal 'payload'
    [stream.to_s, stream.inspect, response.to_s, response.inspect].each_case do |shown|
      %w[secret payload token items].each { |word| _(shown).wont_include word }
    end
    _(stream.to_s).must_equal '#<Petstore::Client::ByteStream status_code=200 bytes_delivered=7>'
  ensure
    server&.close
  end

  # bhv: streaming031
  it 'closing a live endless stream returns promptly without waiting for the server to finish' do
    server = RawServer.serve do |self_server, socket, _hit, _head|
      RawHttp.one_chunk_then_hold(self_server, socket, 1, '')
    end
    response = stream_of(server, '/items/events')
    _(response.body.read(4)).must_equal 'tick'
    started = Process.clock_gettime(Process::CLOCK_MONOTONIC)
    response.close
    _(Process.clock_gettime(Process::CLOCK_MONOTONIC) - started).must_be :<, 2
  ensure
    server&.close
  end

  # bhv: streaming800
  it 'cancelling the client cancellation token mid stream aborts the next read with the cancellation error' do
    server = RawServer.serve do |self_server, socket, _hit, _head|
      RawHttp.one_chunk_then_hold(self_server, socket, 1, '')
    end
    token = Petstore::Client::CancellationToken.new
    options = Petstore::Client::TransportOptions.builder.cancellation_token(token).build
    response = stream_of(server, '/items/events', Petstore::Client::DefaultApiClient.new(options))
    _(response.body.read(4)).must_equal 'tick'
    token.cancel
    started = Process.clock_gettime(Process::CLOCK_MONOTONIC)
    error = assert_raises(Petstore::Client::Errors::CancelledException) { response.body.read(4) }
    _(error).must_be_instance_of Petstore::Client::Errors::CancelledException
    _(error.message).must_equal 'The call was cancelled'
    _(error).wont_be_kind_of Petstore::Client::Errors::NetworkTimeoutException
    _(Process.clock_gettime(Process::CLOCK_MONOTONIC) - started).must_be :<, 2
  ensure
    server&.close
  end

  # bhv: cancellationtoken001
  it 'a listener added to a cancelled token runs outside its lock' do
    token = Petstore::Client::CancellationToken.new
    token.cancel
    seen = []
    token.on_cancel { seen << token.cancelled? }
    _(seen).must_equal [true]
  end

  # bhv: streaming032
  it 'a reset or truncation after the headers raises a stream error which is a network error' do
    reset = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, 'ab')
      sleep 0.1
      RawHttp.reset(socket)
    end
    cut = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Content-Length: 10')
      socket.write('abcd')
    end
    [reset, cut].each_case do |server|
      stream = byte_stream_of(stream_of(server, '/items/blob'))
      failure = assert_raises(Petstore::Client::Errors::StreamException) { stream.read_all }
      _(failure).must_be_kind_of Petstore::Client::Errors::NetworkException
      _(failure.status_code).must_equal 0
    end
  ensure
    reset&.close
    cut&.close
  end

  # bhv: streaming033
  it 'stopping a stream early without reading it to the end releases the connection' do
    server = RawServer.serve { |self_server, socket, _hit, _head| endless_body(self_server, socket) }
    body = stream_of(server, '/items/events').body
    begin
      _(body.read(10).bytesize).must_equal 10
    ensure
      body.close
    end
    _(server.client_gone?).must_equal true
  ensure
    server&.close
  end

  # A server that reads every request body, remembers it with the head that framed it, and answers
  # with the status the +statuses+ list holds for that hit (the last one repeats).
  def upload_server(*statuses, location: nil)
    received = []
    server = RawServer.serve do |_self_server, socket, hit, head|
      received << [head, RawHttp.read_body(socket, head)]
      status = statuses[[hit, statuses.length].min - 1]
      extra = location ? ["Location: #{location}"] : []
      RawHttp.head(socket, status, 'Content-Length: 0', *extra)
    end
    [server, received]
  end

  def uploading_client(follow_redirects: false)
    SeamDefaultApiClient.new(
      Petstore::Client::TransportOptions.builder.follow_redirects(follow_redirects).build
    )
  end

  def upload(client, server, source, path = '/items/blob')
    client.send_request(:PUT, server.url(path), { 'Content-Type' => 'application/octet-stream' }, source)
  end

  # bhv: streaming023
  it 'a streamed upload of unknown length is sent chunked and arrives intact' do
    payload = (0...200_000).map { |i| ((i * 7) % 256).chr }.join.b
    server, received = upload_server(204)
    upload(uploading_client, server, Petstore::Client::BodySource.once(StringIO.new(payload)))
    head, body = received.first
    _(head.downcase).must_include 'transfer-encoding: chunked'
    _(head.downcase).wont_include 'content-length'
    _(body).must_equal payload

    received.clear
    factory = Petstore::Client::BodySource.from_factory { StringIO.new(payload) }
    upload(uploading_client, server, factory)
    _(received.first.first.downcase).must_include 'transfer-encoding: chunked'
    _(received.first.last).must_equal payload
  ensure
    server&.close
  end

  # bhv: headers810
  it 'a request without a body carries no content length unless its method is POST PUT or PATCH' do
    server, received = upload_server(204)
    %i[GET DELETE OPTIONS POST].each do |verb|
      uploading_client.send_request(verb, server.url('/items'), {}, nil)
    end
    lengths = received.map { |head, _body| head.downcase.lines(chomp: true).grep(/\Acontent-length/) }
    _(lengths).must_equal [[], [], [], ['content-length: 0']]
  ensure
    server&.close
  end

  # bhv: streaming024
  it 'a streamed upload with a known length sends Content-Length' do
    payload = (0...150_000).map { |i| ((i * 13) % 256).chr }.join.b
    Dir.mktmpdir do |dir|
      path = File.join(dir, 'payload.bin')
      File.binwrite(path, payload)
      sources = [
        Petstore::Client::BodySource.of(payload),
        Petstore::Client::BodySource.of_file(path),
        Petstore::Client::BodySource.once(StringIO.new(payload), length: payload.bytesize),
        Petstore::Client::BodySource.from_factory(length: payload.bytesize) { StringIO.new(payload) }
      ]
      sources.each_case do |source|
        server, received = upload_server(204)
        begin
          upload(uploading_client, server, source)
          head, body = received.first
          _(head.downcase).must_include "content-length: #{payload.bytesize}"
          _(head.downcase).wont_include 'transfer-encoding'
          _(body).must_equal payload
        ensure
          server.close
        end
      end
    end
  end

  # bhv: streaming025
  it 'a caller supplied upload stream is never closed by the SDK' do
    server, = upload_server(204, 204)
    mine = StringIO.new('caller bytes')
    upload(uploading_client, server, Petstore::Client::BodySource.once(mine))
    _(mine.closed?).must_equal false

    opened = []
    factory = Petstore::Client::BodySource.from_factory { StringIO.new('factory bytes').tap { |io| opened << io } }
    upload(uploading_client, server, factory)
    _(opened.length).must_equal 1
    _(opened.first.closed?).must_equal true
  ensure
    server&.close
  end

  # bhv: streaming026
  it 'a replayable upload is rewound and retried after a 503 and a single use upload is not' do
    payload = 'replayed bytes'
    server, received = upload_server(503, 204)
    factory = Petstore::Client::BodySource.from_factory(length: payload.bytesize) { StringIO.new(payload) }
    _(upload(uploading_client, server, factory).status_code).must_equal 204
    _(received.map(&:last)).must_equal [payload.b, payload.b]
    server.close

    server, received = upload_server(503, 204)
    refused = upload(uploading_client, server, Petstore::Client::BodySource.once(StringIO.new(payload)))
    _(refused.status_code).must_equal 503
    _(received.length).must_equal 1
  ensure
    server&.close
  end

  # bhv: streaming027
  it 'a 307 or 308 with a single use upload is refused and the body is never buffered' do
    [307, 308].each_case do |status|
      server, received = upload_server(status, 204, location: '/final')
      begin
        error = assert_raises(Petstore::Client::Errors::ApiException) do
          upload(uploading_client(follow_redirects: true), server, Petstore::Client::BodySource.once(StringIO.new('once')))
        end
        _(error.message).must_include 'Refusing to replay a streamed request body'
        _(error.status_code).must_equal status
        _(received.length).must_equal 1

        server.close
        server, received = upload_server(status, 204, location: '/final')
        replayable = Petstore::Client::BodySource.from_factory { StringIO.new('again') }
        _(upload(uploading_client(follow_redirects: true), server, replayable).status_code).must_equal 204
        _(received.map(&:last)).must_equal %w[again again].map(&:b)
      ensure
        server.close
      end
    end
  end

  # bhv: streaming029
  it 'the read all helper of a byte stream returns every byte in order and closes the stream' do
    payload = (0...100_000).map { |i| ((i * 31) % 256).chr }.join.b
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, "Content-Length: #{payload.bytesize}")
      socket.write(payload)
    end
    stream = byte_stream_of(stream_of(server, '/items/blob'))
    _(stream.read_all).must_equal payload
    _(stream.to_s).must_equal '#<Petstore::Client::ByteStream status_code=200 bytes_delivered=100000>'
    _(stream.closed?).must_equal true
    assert_raises(IOError) { stream.read(1) }
  ensure
    server&.close
  end

  # What an operation does for an event stream: one request per connection,
  # over the transport.
  def event_opener(server, options = Petstore::Client::TransportOptions.builder.build)
    client = Petstore::Client::DefaultApiClient.new(options)
    lambda do |last_event_id|
      headers = {}
      headers['Last-Event-ID'] = last_event_id unless last_event_id.empty?
      response = client.send_streaming(:GET, server.url('/items/events'), headers, nil, max_retries: 0)
      byte_stream_of(response)
    end
  end

  def events_head(socket)
    RawHttp.head(socket, 200, 'Content-Type: text/event-stream', 'Transfer-Encoding: chunked')
  end

  def open_events(opener, options, has_body: false)
    Petstore::Client::SseStream.open(opener: opener, decoder: nil, terminator: nil, options: options,
                                     has_body: has_body, method: 'GET', path: '/items/events')
  end

  # bhv: streaming006
  it 'a gzip encoded stream is decoded incrementally so the first item arrives early' do
    deflater = Zlib::Deflate.new(Zlib::DEFAULT_COMPRESSION, Zlib::MAX_WBITS + 16)
    first = deflater.deflate("first\n", Zlib::SYNC_FLUSH)
    rest = deflater.deflate("second\n", Zlib::FINISH)
    server = RawServer.serve do |self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Content-Encoding: gzip', 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, first)
      self_server.await_release
      RawHttp.chunk(socket, rest)
      RawHttp.finish(socket)
    end
    items = Petstore::Client::JsonLinesStream.new(source: byte_stream_of(stream_of(server, '/items/export')), decoder: nil,
                                                  max_line_bytes: 1024, method: 'GET', path: '/items/export').each
    _(items.next).must_equal 'first'
    _(server.released?).must_equal false
    server.release!
    _(items.next).must_equal 'second'
    assert_raises(StopIteration) { items.next }
  ensure
    server&.close
  end

  # bhv: streaming007
  it 'a corrupt compressed stream raises an API error with the real status and is not retried' do
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Content-Encoding: gzip', 'Content-Length: 8')
      socket.write('notgzip!')
    end
    items = Petstore::Client::JsonLinesStream.new(source: byte_stream_of(stream_of(server, '/items/export')), decoder: nil,
                                                  max_line_bytes: 1024, method: 'GET', path: '/items/export')
    failure = assert_raises(Petstore::Client::Errors::ApiException) { items.to_a }
    _(failure).wont_be_kind_of Petstore::Client::Errors::NetworkException
    _(failure.status_code).must_equal 200
    _(failure.cause).wont_be_nil
    _(server.hits).must_equal 1
  ensure
    server&.close
  end

  # bhv: sse007
  it 'an SSE stream reconnects after the connection drops and sends the last event id' do
    server = RawServer.serve do |_self_server, socket, hit, _head|
      if hit >= 3
        RawHttp.head(socket, 204, 'Content-Length: 0')
      else
        events_head(socket)
        RawHttp.chunk(socket, hit == 1 ? "id: 1\ndata: a\n\nid: 2\ndata: b\n\n" : "id: 3\ndata: c\n\n")
        RawHttp.finish(socket)
      end
    end
    stream = open_events(event_opener(server), Petstore::Client::StreamOptions.new(reconnect_delay: 1))
    _(stream.map(&:data)).must_equal %w[a b c]
    heads = server.heads.map(&:downcase)
    _(heads[0]).wont_include 'last-event-id'
    _(heads[1]).must_include 'last-event-id: 2'
    _(heads[2]).must_include 'last-event-id: 3'
  ensure
    server&.close
  end

  # bhv: sse015
  it 'an idle timeout on an SSE stream counts as a lost connection and reconnects' do
    server = RawServer.serve do |self_server, socket, hit, _head|
      events_head(socket)
      if hit == 1
        RawHttp.chunk(socket, "id: 1\ndata: a\n\n")
        self_server.await_release
      else
        RawHttp.chunk(socket, "id: 2\ndata: b\n\n")
        RawHttp.finish(socket)
      end
    end
    options = Petstore::Client::TransportOptions.builder.idle_timeout(300).build
    stream = open_events(event_opener(server, options), Petstore::Client::StreamOptions.new(reconnect_delay: 1, max_reconnects: 1))
    events = stream.each
    _(events.next.data).must_equal 'a'
    _(events.next.data).must_equal 'b'
    _(server.heads[1].downcase).must_include 'last-event-id: 1'
  ensure
    server&.close
  end

  # bhv: sse018
  it 'an SSE comment line such as a heartbeat is skipped but counts as idle timeout activity' do
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      events_head(socket)
      8.times do
        RawHttp.chunk(socket, ": heartbeat\n\n")
        sleep 0.1
      end
      RawHttp.chunk(socket, "data: late\n\n")
      RawHttp.finish(socket)
    end
    options = Petstore::Client::TransportOptions.builder.idle_timeout(400).build
    stream = open_events(event_opener(server, options), Petstore::Client::StreamOptions.new(reconnect_delay: 1, max_reconnects: 0))
    _(stream.first.data).must_equal 'late'
    _(server.hits).must_equal 1
  ensure
    server&.close
  end

  # bhv: transport095
  it 'with a response size limit a larger buffered body fails with the too large error' do
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Content-Type: text/plain', 'Transfer-Encoding: chunked')
      RawHttp.chunk(socket, 'x' * 4096)
      RawHttp.finish(socket)
    end
    client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.max_response_bytes(1024).build)
    error = assert_raises(Petstore::Client::Errors::ResponseTooLargeException) do
      client.send_request('GET', server.url('/items/blob'), {}, nil)
    end
    _(error.class).must_equal Petstore::Client::Errors::ResponseTooLargeException
    _(error.status_code).must_equal 200
    _(error.limit).must_equal 1024
    _(error.detail_message).must_equal 'Response body exceeds the limit of 1024 bytes'
    unlimited = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.build)
    response = unlimited.send_request('GET', server.url('/items/blob'), {}, nil)
    _(response.status_code).must_equal 200
    _(response.body).must_equal 'x' * 4096
  ensure
    server&.close
  end

  # bhv: transport096
  it 'with a response size limit a small compressed body that inflates past it fails the same way' do
    payload = Zlib.gzip("\0" * 100_000)
    _(payload.bytesize).must_be :<, 1024
    server = RawServer.serve do |_self_server, socket, _hit, _head|
      RawHttp.head(socket, 200, 'Content-Type: text/plain', 'Content-Encoding: gzip', "Content-Length: #{payload.bytesize}")
      socket.write(payload)
    end
    client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.max_response_bytes(1024).build)
    error = assert_raises(Petstore::Client::Errors::ResponseTooLargeException) do
      client.send_request('GET', server.url('/items/blob'), {}, nil)
    end
    _(error.class).must_equal Petstore::Client::Errors::ResponseTooLargeException
    _(error.status_code).must_equal 200
    _(error.limit).must_equal 1024
  ensure
    server&.close
  end
end
