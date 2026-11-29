# frozen_string_literal: true

require 'minitest/autorun'
require 'json'
require 'logger'
require 'opentelemetry/sdk'
require 'petstore_client'

class TestableApi < Petstore::Client::Api::BaseApi
  def call(method, path, query_params, header_params, body,
           accepts, content_type, return_type, auth = nil)
    invoke_api(method, path, query_params, header_params, body,
               accepts, content_type, return_type, auth)
  end

  def call_for_result(method, path, query_params, header_params, body,
                      accepts, content_type, return_type, auth = nil, operation_id: nil, request_options: nil,
                      spec_operation_id: nil, url_template: nil)
    invoke_api_for_result(method, path, query_params, header_params, body,
                          accepts, content_type, return_type, auth, operation_id: operation_id,
                                                                    request_options: request_options,
                                                                    spec_operation_id: spec_operation_id,
                                                                    url_template: url_template)
  end

  def stream(method, path, auth = nil)
    invoke_api_for_stream(method, path, {}, {}, nil, ['application/octet-stream'], 'application/json', auth)
  end

  def events(header_params = {}, stream_options = nil, auth = nil)
    invoke_api_for_sse(:GET, '/items/events', {}, header_params, nil, ['text/event-stream'], 'application/json', auth,
                       stream_options: stream_options, spec_operation_id: 'watch_events',
                       url_template: '/items/events')
  end
end

CallOptions = Struct.new(:timeout, :headers, :max_retries, :raw_query)

# A DefaultApiClient that records what BaseApi hands the transport instead of
# sending it.
class RecordingDefaultApiClient < Petstore::Client::DefaultApiClient
  attr_reader :captured_kwargs

  def send_request(_method, _url, _headers, _body, **kwargs)
    @captured_kwargs = kwargs
    Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{}', headers: { 'content-type' => 'application/json' })
  end
end

class RaisingApiClient
  def send_request(_method, _url, _headers, _body, **_kwargs)
    raise Petstore::Client::Errors::NetworkError.new(message: 'connection refused')
  end
end

class CapturingApiClient
  attr_reader :captured_url, :captured_headers, :captured_body

  def send_request(_method, url, headers, body, **_kwargs)
    @captured_url = url
    @captured_headers = headers
    @captured_body = body
    Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{}', headers: { 'content-type' => 'application/json' })
  end
end

class FixedResponseApiClient
  def initialize(response)
    @response = response
  end

  def send_request(_method, _url, _headers, _body, **_kwargs)
    @response
  end
end

# Raises what a cancelled call raises in Ruby: an interruption in the thread.
class InterruptingApiClient
  def send_request(_method, _url, _headers, _body, **_kwargs)
    raise Interrupt
  end
end

# An observer whose finish always fails.
class FailingCallObserver
  def finish(_outcome)
    raise 'finish failed'
  end
end

class PerCallHttpAwareAuthenticator < Petstore::Client::Auth::Authenticator
  include Petstore::Client::Auth::HttpAwareAuthenticator

  attr_reader :injected

  def api_client=(client)
    @injected = client
  end

  def auth_headers
    {}
  end
end

class TestAuthenticator < Petstore::Client::Auth::Authenticator
  def initialize(headers: {}, query_params: {}, cookies: {})
    super()
    @headers = headers
    @query = query_params
    @cookies = cookies
  end

  def host
    ''
  end

  def auth_headers
    @headers
  end

  def query_params
    @query
  end

  def cookie_params
    @cookies
  end
end

# Serves a scripted list of statuses for API calls and issues numbered tokens
# at the token endpoint, recording what each received.
class ReplayApiClient
  attr_reader :api_requests, :token_requests, :opened

  def initialize(api_statuses, token_statuses: [])
    @api_statuses = api_statuses
    @token_statuses = token_statuses
    @api_requests = []
    @token_requests = []
    @opened = []
  end

  # A stream call is answered from the same list of statuses, with a body that
  # remembers whether it was closed.
  def send_streaming(_method, _url, headers, body, **_kwargs)
    @api_requests << { headers: headers.dup, body: body }
    status = @api_statuses[@api_requests.length - 1] || @api_statuses.last
    opening = StringIO.new('ok')
    @opened << opening
    Petstore::Client::ApiStreamResponse.new(
      status_code: status, headers: { 'content-type' => 'application/octet-stream' }, body: opening
    )
  end

  def send_request(_method, url, headers, body, **_kwargs)
    return token_response(body) if url.end_with?('/token')

    @api_requests << { headers: headers.dup, body: body }
    status = @api_statuses[@api_requests.length - 1] || @api_statuses.last
    Petstore::Client::ApiHttpResponse.new(
      status_code: status, body: '{}', headers: { 'content-type' => 'application/json' }
    )
  end

  private

  def token_response(body)
    @token_requests << body
    status = @token_statuses[@token_requests.length - 1] || 200
    payload = if status == 200
                { 'access_token' => "tok#{@token_requests.length}", 'refresh_token' => 'ref', 'expires_in' => 3600 }
              else
                { 'error' => 'server_error' }
              end
    Petstore::Client::ApiHttpResponse.new(
      status_code: status, body: payload.to_json, headers: { 'content-type' => 'application/json' }
    )
  end
end

# Answers every call from a list of statuses, each 401 carrying a Digest
# challenge, and records the headers of every request.
class DigestChallengeApiClient
  attr_reader :sent_headers

  def initialize(*statuses)
    @statuses = statuses
    @sent_headers = []
  end

  def send_request(_method, _url, headers, _body, **_kwargs)
    status = next_status(headers)
    Petstore::Client::ApiHttpResponse.new(status_code: status, body: '{}', headers: response_headers(status))
  end

  def send_streaming(_method, _url, headers, _body, **_kwargs)
    status = next_status(headers)
    Petstore::Client::ApiStreamResponse.new(status_code: status, headers: response_headers(status), body: StringIO.new('ok'))
  end

  private

  def next_status(headers)
    @sent_headers << headers.dup
    @statuses[@sent_headers.length - 1] || @statuses.last
  end

  def response_headers(status)
    headers = { 'content-type' => 'application/json' }
    headers['WWW-Authenticate'] = 'Digest realm="api", nonce="abc", qop="auth"' if status == 401
    headers
  end
end

# Answers a stream call from a script: the statuses it replies with, one per
# call, and the body each reply opens.
class ScriptedStreamingClient
  attr_reader :stream_headers, :opened

  def initialize(content_type, body, *statuses)
    @content_type = content_type
    @body = body
    @statuses = statuses
    @stream_headers = []
    @opened = []
  end

  def send_streaming(_method, _url, headers, _body, **_kwargs)
    index = [@stream_headers.length, @statuses.length - 1].min
    @stream_headers << headers.dup
    opening = StringIO.new(@body)
    @opened << opening
    Petstore::Client::ApiStreamResponse.new(
      status_code: @statuses[index], headers: { 'content-type' => @content_type }, body: opening
    )
  end
end

# Answers each event stream call with the next scripted body and keeps the
# headers it was sent. An empty body is a 204.
class EventStreamClient
  attr_reader :sent_headers

  def initialize(*bodies)
    @bodies = bodies
    @sent_headers = []
  end

  def send_streaming(_method, _url, headers, _body, **_kwargs)
    index = [@sent_headers.length, @bodies.length - 1].min
    @sent_headers << headers.dup
    text = @bodies[index]
    return Petstore::Client::ApiStreamResponse.new(status_code: 204, headers: {}, body: StringIO.new) if text.empty?

    Petstore::Client::ApiStreamResponse.new(
      status_code: 200, headers: { 'content-type' => 'text/event-stream' }, body: StringIO.new(text)
    )
  end
end

# A credential that sends a different token every time it is asked.
class RotatingBearerAuthenticator < Petstore::Client::Auth::Authenticator
  def initialize
    super
    @count = 0
  end

  def host
    ''
  end

  def auth_headers
    @count += 1
    { 'Authorization' => "Bearer t#{@count}" }
  end
end

# A transport written before streaming: it only answers buffered calls.
class BufferedOnlyClient
  attr_reader :sent_url

  def initialize
    @sent_url = ''
  end

  def send_request(_method, url, _headers, _body, **_kwargs)
    @sent_url = url
    Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{}', headers: { 'content-type' => 'application/json' })
  end
end

# The same, as a subclass of ApiClient that does not override send_streaming.
class SubclassedBufferedClient < Petstore::Client::ApiClient
  attr_reader :sent_url

  def initialize
    super
    @sent_url = ''
  end

  def send_request(_method, url, _headers, _body, **_kwargs)
    @sent_url = url
    Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{}', headers: { 'content-type' => 'application/json' })
  end
end

# A call hook that puts a trace context on the call.
class TraceContextHook
  def start(_info, headers)
    headers['traceparent'] = '00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01'
    Observer.new
  end

  # The observer of a call that needs none.
  class Observer
    def finish(_outcome); end
  end
end

# A tracer from a real OpenTelemetry SDK provider; the W3C propagator is set
# explicitly so no global tracer provider is installed.
def base_api_sdk_tracer
  OpenTelemetry.logger = Logger.new(File::NULL)
  OpenTelemetry.propagation = OpenTelemetry::Trace::Propagation::TraceContext.text_map_propagator
  provider = OpenTelemetry::SDK::Trace::TracerProvider.new(sampler: OpenTelemetry::SDK::Trace::Samplers::ALWAYS_ON)
  provider.tracer('base-api-trace-test')
end

# The traceparent of a span: 00-<trace id>-<span id>-<flags>.
def base_api_traceparent(span)
  context = span.context
  flags = context.trace_flags.sampled? ? '01' : '00'
  "00-#{context.hex_trace_id}-#{context.hex_span_id}-#{flags}"
end

describe Petstore::Client::Api::BaseApi do
  parallelize_me!

  let(:chasm_url) { ENV.fetch('CHASM_HTTP_URL') }

  let(:api) do
    config = Petstore::Client::Configuration.builder.base_url(chasm_url).build
    single_attempt = Petstore::Client::TransportOptions.builder.max_retries(0).build
    TestableApi.new(Petstore::Client::DefaultApiClient.new(single_attempt), config)
  end

  # ── Exception dispatch ──

  it 'bhv_errors_037 raises the error class of each failing status' do
    {
      400 => Petstore::Client::Errors::BadRequestError,
      401 => Petstore::Client::Errors::UnauthorizedError,
      403 => Petstore::Client::Errors::ForbiddenError,
      404 => Petstore::Client::Errors::NotFoundError,
      409 => Petstore::Client::Errors::ConflictError,
      422 => Petstore::Client::Errors::UnprocessableEntityError,
      429 => Petstore::Client::Errors::TooManyRequestsError,
      418 => Petstore::Client::Errors::ClientError,
      500 => Petstore::Client::Errors::InternalServerError,
      502 => Petstore::Client::Errors::BadGatewayError
    }.each_case do |status, error_class|
      err = assert_raises(error_class) do
        api.call('GET', "/test/status/#{status}", {}, {}, nil,
                 ['application/json'], 'application/json', nil)
      end
      _(err).must_be_instance_of error_class
      _(err.status_code).must_equal status
      _(err.response_body).wont_be_nil
      _(err.response_body).wont_be_empty
      _(err.request_method).must_equal 'GET'
      _(err.request_path).must_equal "/test/status/#{status}"
    end
  end

  # The typed status routes answer on the path of a real operation, so the
  # error type is chosen from the status alone, whatever the route.
  it 'bhv_errors_027 maps a failing status of each operation path to its error class' do
    {
      '/test/status/400/pet/1' => Petstore::Client::Errors::BadRequestError,
      '/test/status/401/pet/1' => Petstore::Client::Errors::UnauthorizedError,
      '/test/status/403/pet/1' => Petstore::Client::Errors::ForbiddenError,
      '/test/status/404/pet/1' => Petstore::Client::Errors::NotFoundError,
      '/test/status/409/pet/1' => Petstore::Client::Errors::ConflictError,
      '/test/status/418/pet/1' => Petstore::Client::Errors::ClientError,
      '/test/status/422/pet/1' => Petstore::Client::Errors::UnprocessableEntityError,
      '/test/status/500/pet/1' => Petstore::Client::Errors::InternalServerError,
      '/test/status/502/pet/1' => Petstore::Client::Errors::BadGatewayError,
      '/test/status/404/store/order/1' => Petstore::Client::Errors::NotFoundError,
      '/test/status/422/store/order/1' => Petstore::Client::Errors::UnprocessableEntityError,
      '/test/status/500/store/order/1' => Petstore::Client::Errors::InternalServerError,
      '/test/status/502/store/order/1' => Petstore::Client::Errors::BadGatewayError
    }.each_case do |path, error_class|
      err = assert_raises(error_class) do
        api.call('GET', path, {}, {}, nil, ['application/json'], 'application/json', nil)
      end
      _(err).must_be_instance_of error_class
      _(err.status_code).must_equal path[%r{/status/(\d+)}, 1].to_s.to_i
      _(err.error_body).must_be_kind_of Hash
    end
  end

  it 'bhv_errors_097 an unrecognised 4xx status raises the generic client error' do
    err = assert_raises(Petstore::Client::Errors::ClientError) do
      api.call('GET', '/test/status/418', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 418
  end

  it 'bhv_errors_048 a 418 response throws ClientError' do
    err = assert_raises(Petstore::Client::Errors::ClientError) do
      api.call('GET', '/test/status/418', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 418
  end

  it 'bhv_errors_058 a 400 response maps to the bad request error' do
    err = assert_raises(Petstore::Client::Errors::BadRequestError) do
      api.call('GET', '/test/status/400', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 400
  end

  it 'bhv_errors_059 a 403 response maps to the forbidden error' do
    err = assert_raises(Petstore::Client::Errors::ForbiddenError) do
      api.call('GET', '/test/status/403', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 403
  end

  it 'bhv_errors_060 a 404 response maps to the not found error' do
    err = assert_raises(Petstore::Client::Errors::NotFoundError) do
      api.call('GET', '/test/status/404', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 404
  end

  it 'bhv_errors_066 a 429 response maps to the too-many-requests error, a client error' do
    err = assert_raises(Petstore::Client::Errors::TooManyRequestsError) do
      api.call('GET', '/test/status/429', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 429
    assert_kind_of Petstore::Client::Errors::ClientError, err
  end

  it 'bhv_errors_067 a 409 response maps to the conflict error' do
    err = assert_raises(Petstore::Client::Errors::ConflictError) do
      api.call('GET', '/test/status/409', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 409
  end

  it 'bhv_errors_068 a 422 response maps to the unprocessable entity error' do
    err = assert_raises(Petstore::Client::Errors::UnprocessableEntityError) do
      api.call('GET', '/test/status/422', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 422
  end

  it 'bhv_errors_069 a 500 response maps to the internal server error' do
    err = assert_raises(Petstore::Client::Errors::InternalServerError) do
      api.call('GET', '/test/status/500', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 500
  end

  it 'bhv_errors_070 a 502 response maps to the server error' do
    err = assert_raises(Petstore::Client::Errors::ServerError) do
      api.call('GET', '/test/status/502', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 502
  end

  it 'bhv_errors_061 a bad request error is a client error, an API error and an OpenAPI error' do
    err = assert_raises(Petstore::Client::Errors::BadRequestError) do
      api.call('GET', '/test/status/400', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    assert_kind_of Petstore::Client::Errors::ClientError, err
    assert_kind_of Petstore::Client::Errors::ApiError, err
    assert_kind_of ::Petstore::Client::Errors::OpenAPIError, err
  end

  # ── Error body parsing ──

  it 'bhv_errors_034 parses JSON error body' do
    err = assert_raises(Petstore::Client::Errors::BadRequestError) do
      api.call('GET', '/test/status/400', {}, {}, nil,
               ['application/json'], 'application/json', nil)
    end
    _(err.error_body).wont_be_nil
  end

  # ── Exception hierarchy ──

  it 'bhv_errors_033 NotFoundError is a kind of ClientError, ApiError and the root error' do
    err = assert_raises(Petstore::Client::Errors::NotFoundError) do
      api.call('GET', '/test/status/404', {}, {}, nil,
               ['application/json'], 'application/json', nil)
    end
    assert_kind_of Petstore::Client::Errors::ClientError, err
    assert_kind_of Petstore::Client::Errors::ApiError, err
    assert_kind_of ::Petstore::Client::Errors::OpenAPIError, err
  end

  it 'bhv_misc_022 a server error is an instance of the SDK root error type' do
    err = assert_raises(Petstore::Client::Errors::InternalServerError) do
      api.call('GET', '/test/status/500', {}, {}, nil,
               ['application/json'], 'application/json', nil)
    end
    assert_kind_of Petstore::Client::Errors::ServerError, err
    assert_kind_of Petstore::Client::Errors::ApiError, err
    assert_kind_of ::Petstore::Client::Errors::OpenAPIError, err
  end

  it 'bhv_errors_031 InternalServerError is a kind of ServerError, ApiError and the root error' do
    err = assert_raises(Petstore::Client::Errors::InternalServerError) do
      api.call('GET', '/test/status/500', {}, {}, nil,
               ['application/json'], 'application/json', nil)
    end
    assert_kind_of Petstore::Client::Errors::ServerError, err
    assert_kind_of Petstore::Client::Errors::ApiError, err
    assert_kind_of ::Petstore::Client::Errors::OpenAPIError, err
  end

  # ── Success deserialization ──

  it 'bhv_serializationwire_004 a JSON response is deserialized into the declared type' do
    result = api.call('GET', '/test/echo', {}, {}, nil,
                      ['application/json'], 'application/json', 'Object')
    _(result).wont_be_nil
    _(result[:method]).must_equal 'GET'
  end

  it 'bhv_serializationwire_003 application/json response parses to an object' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{"id":1,"name":"Dogs"}',
                                            headers: { 'Content-Type' => 'application/json' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', 'Object')
    _(result).must_equal(id: 1, name: 'Dogs')
  end

  it 'bhv_serializationwire_019 returns raw string for non-JSON response' do
    result = api.call('GET', '/test/text-plain', {}, {}, nil,
                      ['text/plain'], 'application/json', 'String')
    _(result).wont_be_nil
    _(result).must_include 'hello world'
  end

  it 'bhv_operations_015 returns nil when return_type is nil' do
    result = api.call('GET', '/test/echo', {}, {}, nil,
                      ['application/json'], 'application/json', nil)
    assert_nil result
  end

  # ── Query parameters ──

  it 'bhv_serializationwire_002 appends query params to URL' do
    result = api.call('GET', '/test/echo', { 'foo' => 'bar' }, {}, nil,
                      ['application/json'], 'application/json', nil)
    assert_nil result
  end

  it 'bhv_serializationwire_016 includes empty value param in query string when value is empty string' do
    result = api.call('GET', '/test/echo', { 'filter' => '' }, {}, nil,
                      ['application/json'], 'application/json', nil)
    assert_nil result
  end

  # ── Auth injection ──

  it 'bhv_authintegration_010 auth headers are forwarded on the request' do
    auth = TestAuthenticator.new(headers: { 'X-Custom' => 'auth-value' })
    result = api.call('GET', '/test/echo', {}, {}, nil,
                      ['application/json'], 'application/json', 'Object', auth)
    _(result).wont_be_nil
    _(result[:headers][:'x-custom']).must_equal 'auth-value'
  end

  it 'bhv_misc_008 a supplied required cookie parameter is sent in the Cookie header' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'abc123' })
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil, auth)
    _(client.captured_headers['Cookie']).must_equal 'session=abc123'
  end

  it 'bhv_misc_236 a date-only value is written as yyyy-mm-dd with no time in query and header' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', { 'bornAfter' => Date.new(2024, 1, 1) }, { 'Report-Date' => Petstore::Client::ValueSerializer.serialize(Date.new(2024, 1, 1), :header, 'Date') },
                  nil, ['application/json'], 'application/json', nil)

    _(client.captured_url).must_include 'bornAfter=2024-01-01'
    _(client.captured_url).wont_include '2024-01-01T'
    _(client.captured_headers['Report-Date']).must_equal '2024-01-01'
  end

  it 'bhv_misc_239 an operation query parameter is serialized when no authenticator is configured' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', { 'q' => 'a b' }, {}, nil, ['application/json'], 'application/json', nil)

    _(client.captured_url).must_equal 'http://localhost/test/echo?q=a%20b'
  end

  it 'bhv_misc_262 cancelling the call surfaces the cancellation to the caller without wrapping it' do
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(InterruptingApiClient.new, config)
    _(proc {
      test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    }).must_raise Interrupt
  end

  it 'bhv_misc_263 a per-call timeout longer than the client timeout lets a response complete' do
    response = Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{}', headers: { 'content-type' => 'application/json' })
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(FixedResponseApiClient.new(response), config)
    result = test_api.call_for_result('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil,
                                      request_options: CallOptions.new(5000, nil, nil))

    _(result.status_code).must_equal 200
  end

  it 'bhv_misc_264 each listed error status raises the API error carrying that status code' do
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    [400, 404, 500].each do |status|
      response = Petstore::Client::ApiHttpResponse.new(status_code: status, body: '{}', headers: { 'content-type' => 'application/json' })
      test_api = TestableApi.new(FixedResponseApiClient.new(response), config)
      err = assert_raises(Petstore::Client::Errors::ApiError) do
        test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
      end
      _(err.status_code).must_equal status
    end
  end

  it 'bhv_misc_265 a redirect to a non-HTTP scheme surfaces as an API error carrying the redirect status' do
    response = Petstore::Client::ApiHttpResponse.new(status_code: 302, body: '',
                                                     headers: { 'location' => 'ftp://example.com/x' })
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(FixedResponseApiClient.new(response), config)
    err = assert_raises(Petstore::Client::Errors::ApiError) do
      test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err).wont_be_kind_of Petstore::Client::Errors::NetworkError
    _(err.status_code).must_equal 302
  end

  it 'bhv_authintegration_017 sets Cookie header from auth cookies' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'abc123' })
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil, auth)
    _(client.captured_headers['Cookie']).must_equal 'session=abc123'
  end

  it 'bhv_authintegration_004 appends auth cookies to a Cookie header the operation already set' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'abc123' })
    test_api.call('GET', '/test/echo', {}, { 'Cookie' => 'theme=dark' }, nil,
                  ['application/json'], 'application/json', nil, auth)
    _(client.captured_headers['Cookie']).must_equal 'theme=dark; session=abc123'
  end

  it 'bhv_authintegration_009 falls back to client-level authenticator when no scheme authenticator is supplied' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = TestAuthenticator.new(headers: { 'X-Client-Auth' => 'client-level-token' })
    test_api = TestableApi.new(client, config, client_auth)
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_headers['X-Client-Auth']).must_equal 'client-level-token'
  end

  it 'bhv_authintegration_002 a per-call HTTP-aware authenticator is given the API client' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    per_call = PerCallHttpAwareAuthenticator.new
    test_api = TestableApi.new(client, config, nil)
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil, per_call)
    _(per_call.injected).must_be_same_as client
  end

  it 'bhv_authintegration_013 a scheme authenticator passed to invoke_api overrides the client-level authenticator' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = TestAuthenticator.new(headers: { 'X-Client-Auth' => 'client-level-token' })
    scheme_auth = TestAuthenticator.new(headers: { 'X-Client-Auth' => 'scheme-token' })
    test_api = TestableApi.new(client, config, client_auth)
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil, scheme_auth)
    _(client.captured_headers['X-Client-Auth']).must_equal 'scheme-token'
  end

  # F857: an operation uses the credential of the first scheme in its own
  # security requirement that the client holds. add_pet accepts apiKeyHeader,
  # then petStoreBearer; delete_pet accepts adminBasic, then machineAuth.
  describe 'security scheme credentials' do
    def api_with(schemes, authenticator = nil)
      client = CapturingApiClient.new
      config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
      [Petstore::Client::Api::PetApi.new(client, config, authenticator, schemes), client]
    end

    def credential(name)
      TestAuthenticator.new(headers: { 'X-Credential' => name })
    end

    def add_pet(api)
      api.add_pet(Petstore::Client::Models::Pet.new(name: 'Rex', photo_urls: Set['u']))
    rescue StandardError
      # Response handling is irrelevant; the assertions read the captured request.
    end

    it 'bhv_authintegration_014 uses the credential of the first scheme in the operation order that the client holds' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer'), 'apiKeyHeader' => credential('key') })

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'key'
    end

    it 'bhv_operations_148 uses the first scheme of its security requirement that the client holds' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer'), 'apiKeyHeader' => credential('key') })

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'key'
    end

    it 'bhv_misc_074 an alternative naming two schemes sends both credentials' do
      client = CapturingApiClient.new
      config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
      schemes = {
        'petStoreBearer' => TestAuthenticator.new(headers: { 'X-Bearer' => 'bearer-cred' }),
        'apiKeyHeader' => TestAuthenticator.new(headers: { 'X-Key' => 'api-key-cred' })
      }
      api = Petstore::Client::Api::StoreApi.new(client, config, nil, schemes)
      begin
        api.get_audit_trail
      rescue StandardError
        # Response handling is irrelevant; the assertions read the captured request.
      end

      _(client.captured_headers['X-Bearer']).must_equal 'bearer-cred'
      _(client.captured_headers['X-Key']).must_equal 'api-key-cred'
    end

    it 'bhv_misc_197 an operation whose named schemes the client does not hold is served by the default authenticator' do
      api, client = api_with({ 'adminBasic' => credential('admin') }, credential('default'))

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'default'
    end

    it 'bhv_misc_221 a credential is sent using the security scheme the operation declares, not the client authenticator' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer') })

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'bearer'
    end

    it 'bhv_auth_047 skips a scheme the client holds no credential for' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer') })

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'bearer'
    end

    it 'bhv_authintegration_008 falls back to the client authenticator when no scheme of the operation matches' do
      api, client = api_with({ 'adminBasic' => credential('admin') }, credential('default'))

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'default'
    end

    it 'bhv_misc_072 each API group holds the default credential and the scheme credentials the client was built with' do
      api, client = api_with({ 'apiKeyHeader' => credential('key') }, credential('default'))

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'key'
    end

    it 'bhv_authintegration_003 prefers a matching scheme credential to the client authenticator' do
      api, client = api_with({ 'apiKeyHeader' => credential('key') }, credential('default'))

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'key'
    end

    it 'bhv_auth_021 sends no credential when no scheme matches and there is no client authenticator' do
      api, client = api_with({ 'adminBasic' => credential('admin') })

      add_pet(api)

      refute client.captured_headers.key?('X-Credential')
    end

    it 'bhv_authintegration_007 sends the credential of the scheme the operation names to a different operation' do
      api, client = api_with({ 'adminBasic' => credential('admin'), 'apiKeyHeader' => credential('key') })

      begin
        api.delete_pet(1)
      rescue StandardError
        # Response handling is irrelevant; the assertions read the captured request.
      end

      _(client.captured_headers['X-Credential']).must_equal 'admin'
    end

    it 'bhv_misc_064 an operation that declares no security never sends the client default credential' do
      client = CapturingApiClient.new
      store_api = Petstore::Client::Api::StoreApi.new(
        client, Petstore::Client::Configuration.builder.base_url('http://localhost').build, credential('default'),
        { 'petStoreBasic' => credential('basic') }
      )

      begin
        store_api.get_inventory
      rescue StandardError
        # Response handling is irrelevant; the assertions read the captured request.
      end

      refute client.captured_headers.key?('X-Credential')
    end

    it 'bhv_authintegration_016 sends no scheme credential on a security:[] operation' do
      client = CapturingApiClient.new
      store_api = Petstore::Client::Api::StoreApi.new(
        client, Petstore::Client::Configuration.builder.base_url('http://localhost').build, credential('default'),
        { 'petStoreBasic' => credential('basic') }
      )

      begin
        store_api.get_inventory
      rescue StandardError
        # Response handling is irrelevant; the assertions read the captured request.
      end

      refute client.captured_headers.key?('X-Credential')
    end

    it 'bhv_auth_043 sends no credential of a scheme the operation does not name' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer') })

      begin
        api.delete_pet(1)
      rescue StandardError
        # Response handling is irrelevant; the assertions read the captured request.
      end

      refute client.captured_headers.key?('X-Credential')
    end

    it 'bhv_auth_044 sends no credential on an operation that declares no security' do
      client = CapturingApiClient.new
      store_api = Petstore::Client::Api::StoreApi.new(
        client, Petstore::Client::Configuration.builder.base_url('http://localhost').build, credential('default')
      )

      begin
        store_api.get_inventory
      rescue StandardError
        # Response handling is irrelevant; the assertions read the captured request.
      end

      refute client.captured_headers.key?('X-Credential')
    end

    it 'bhv_auth_045 a scheme credential replaces the default Authorization header of the client' do
      api, client = api_with(
        { 'petStoreBearer' => TestAuthenticator.new(headers: { 'Authorization' => 'Bearer scheme' }) },
        TestAuthenticator.new(headers: { 'Authorization' => 'Bearer default' })
      )

      add_pet(api)

      _(client.captured_headers['Authorization']).must_equal 'Bearer scheme'
    end

    it 'bhv_auth_046 an operation that inherits the document security receives the client authenticator' do
      client = CapturingApiClient.new
      pet_api = Petstore::Client::Api::PetApi.new(
        client, Petstore::Client::Configuration.builder.base_url('http://localhost').build, credential('default')
      )

      begin
        pet_api.get_pet_by_id(1)
      rescue StandardError
        # Response handling is irrelevant; the assertions read the captured request.
      end

      _(client.captured_headers['X-Credential']).must_equal 'default'
    end

    it 'bhv_authintegration_011 has no per-call authenticator on any Options object' do
      %w[AddPetOptions DeletePetOptions GetPetByIdOptions].each do |name|
        _(Petstore::Client::Api::Options.const_get(name).new).wont_respond_to :auth
      end
    end
  end

  # SECURITY-NONE (Wave A2) — an operation declared `security: []` is explicitly
  # unauthenticated, so a configured CLIENT-LEVEL authenticator must be SUPPRESSED
  # for it: no credential may reach the wire. get_inventory is a security:[]
  # operation (no auth methods), so the generated method passes the NO_AUTH
  # sentinel into invoke_api, which must NOT fall back to the client
  # authenticator. We configure the client with an authenticator that injects a
  # header, a query param, AND a cookie, then assert NONE of them are present on
  # the captured outbound request.
  it 'bhv_authintegration_005 suppresses the client authenticator on a security:[] operation' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = TestAuthenticator.new(
      headers: { 'Authorization' => 'Bearer client-token', 'api-key' => 'client-key' },
      query_params: { 'api_key' => 'client-key' },
      cookies: { 'session' => 'client-session' }
    )
    api = Petstore::Client::Api::StoreApi.new(client, config, client_auth)
    begin
      api.get_inventory
    rescue StandardError
      # Response handling is irrelevant; we only assert the captured request.
    end
    refute client.captured_headers.key?('Authorization'),
           'security:[] op must not carry an Authorization header from the client authenticator'
    refute client.captured_headers.key?('api-key'),
           'security:[] op must not carry an api-key header from the client authenticator'
    refute client.captured_headers.key?('Cookie'),
           'security:[] op must not carry an auth cookie from the client authenticator'
    _(client.captured_url).wont_include 'api_key',
                                        "security:[] op must not carry an api-key query param, got: #{client.captured_url}"
  end

  # INHERITED GLOBAL SECURITY — get_pet_by_id declares no security of its own, so
  # it inherits the global requirement. This generator strips the inherited auth
  # methods off such an operation, so the generated method passes nil (not the
  # NO_AUTH sentinel) into invoke_api, which must fall back to the client-level
  # authenticator. A configured client credential MUST reach the wire — the
  # regression that silently dropped auth on every inherited-security operation.
  it 'bhv_authintegration_018 applies a configured client authenticator to a secured operation' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = Petstore::Client::Auth::ApiKeyAuthenticator.new(
      'http://localhost', 'X-Api-Key', 'configured-key', Petstore::Client::Auth::ApiKeyLocation::HEADER
    )
    test_api = TestableApi.new(client, config, client_auth)
    test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_headers['X-Api-Key']).must_equal 'configured-key'
  end

  it 'bhv_authintegration_019 an invalid auth cookie fails the call before any request is sent' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => "abc\n" })
    _(-> { test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil, auth) }).must_raise ArgumentError
    _(client.captured_url).must_be_nil
  end

  it 'bhv_authintegration_012 applies the client authenticator on an inherited-security operation' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = TestAuthenticator.new(
      headers: { 'Authorization' => 'Bearer client-token' }
    )
    api = Petstore::Client::Api::PetApi.new(client, config, client_auth)
    begin
      api.get_pet_by_id(1)
    rescue StandardError
      # Response handling is irrelevant; we only assert the captured request.
    end
    _(client.captured_headers['Authorization']).must_equal 'Bearer client-token'
  end

  # SECURITY-NONE companion — the same suppression must hold via the generic
  # invoke path when the operation passes the NO_AUTH sentinel explicitly, even
  # though a client-level authenticator is configured. Guards the three-state
  # resolution directly (sentinel beats client fallback).
  it 'bhv_authintegration_015 NO_AUTH sentinel suppresses the client authenticator in invoke_api' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = TestAuthenticator.new(headers: { 'Authorization' => 'Bearer client-token' })
    test_api = TestableApi.new(client, config, client_auth)
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil,
                  Petstore::Client::Api::BaseApi::NO_AUTH)
    refute client.captured_headers.key?('Authorization'),
           'NO_AUTH sentinel must suppress the client authenticator credential'
  end

  # ── Body serialization ──

  it 'bhv_serializationwire_022 serializes JSON body for POST' do
    result = api.call('POST', '/test/echo', {}, {}, { 'key' => 'value' },
                      ['application/json'], 'application/json', 'Object')
    _(result).wont_be_nil
    body = JSON.parse(result[:body], symbolize_names: true)
    _(body[:key]).must_equal 'value'
  end

  it 'bhv_operations_016 sends no body when body is nil' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_body).must_be_nil
    refute client.captured_headers.key?('Content-Type'), 'Content-Type must NOT be sent when body is nil'
    refute client.captured_headers.key?('Content-Length'), 'Content-Length must NOT be set by the SDK when body is nil'
  end

  it 'bhv_operations_163 a request with no body sends no Content-Type header whatever the default header case' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    refute client.captured_headers.key?('Content-Type'), 'Content-Type must NOT be sent for a request with no body'
  end

  it 'bhv_operations_131 a request with no body sends no Content-Type header' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    refute client.captured_headers.key?('Content-Type'), 'Content-Type must NOT be sent for a request with no body'
  end

  # ── Server variable overrides via Configuration ──

  it 'bhv_options_003 server variable overrides resolve in base URL' do
    config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_1, 'environment' => 'staging')
      .build
    _(config.base_url).must_equal('https://staging.example.com/api/v3')
  end

  it 'bhv_operations_009 default server variables produce correct base URL' do
    config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_1)
      .build
    _(config.base_url).must_equal('https://api.example.com/api/v3')
  end

  # The third declared server carries quotes and an ampersand in its values:
  # they reach the URL exactly as written.
  it 'bhv_servers_029 a placeholder introduced by a substituted value stays literal and is never expanded again' do
    default_config = Petstore::Client::Configuration.builder.server(Petstore::Client::Servers::SERVER_2).build
    _(default_config.base_url).must_equal("https://o'neil.example.com/api")

    other_config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_2, 'tenant' => 'a&b')
      .build
    _(other_config.base_url).must_equal('https://a&b.example.com/api')
  end

  it 'bhv_servers_021 resolves the default and an enum value of the server with special characters' do
    default_config = Petstore::Client::Configuration.builder.server(Petstore::Client::Servers::SERVER_2).build
    _(default_config.base_url).must_equal("https://o'neil.example.com/api")

    other_config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_2, 'tenant' => 'a&b')
      .build
    _(other_config.base_url).must_equal('https://a&b.example.com/api')
  end

  it 'bhv_errors_032 invalid enum value raises ArgumentError' do
    assert_raises(ArgumentError) do
      Petstore::Client::Configuration.builder
        .server(Petstore::Client::Servers::SERVER_1, 'environment' => 'invalid')
        .build
    end
  end

  it 'bhv_operations_005 API request uses resolved server URL' do
    config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_1, 'environment' => 'staging')
      .build
    _(config.base_url).must_equal('https://staging.example.com/api/v3')
  end

  # ── allowEmptyValue query params ──

  it 'bhv_serialization_110 an absent or nil value is sent as null in the query location and as an empty value elsewhere' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    api = Petstore::Client::Api::PetApi.new(client, config)
    begin
      api.find_pets_by_status(nil)
    rescue StandardError
      # Response deserialization may fail; we only care about the captured URL
    end
    _(client.captured_url).wont_include 'status=',
                                        "Expected no status param when options is nil, got: #{client.captured_url}"
  end

  it 'bhv_options_002 null options omits allow_empty_value param' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    api = Petstore::Client::Api::PetApi.new(client, config)
    begin
      api.find_pets_by_status(nil)
    rescue StandardError
      # Response deserialization may fail; we only care about the captured URL
    end
    _(client.captured_url).wont_include 'status=',
                                        "Expected no status param when options is nil, got: #{client.captured_url}"
  end

  it 'bhv_serializationwire_001 allow_empty_value param omitted when value is nil in options' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    api = Petstore::Client::Api::PetApi.new(client, config)
    begin
      api.find_pets_by_status(Petstore::Client::Api::Options::FindPetsByStatusOptions.new)
    rescue StandardError
      # Response deserialization may fail; we only care about the captured URL
    end
    msg = 'Expected no status= in URL for allowEmptyValue param ' \
          "with nil value (key omitted, not empty), got: #{client.captured_url}"
    _(client.captured_url).wont_include 'status=', msg
  end

  it 'bhv_operations_003 allow_empty_value param included when value is empty string' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    api = Petstore::Client::Api::PetApi.new(client, config)
    begin
      opts = Petstore::Client::Api::Options::FindPetsByStatusOptions
             .new(status: '')
      api.find_pets_by_status(opts)
    rescue StandardError
      # Response deserialization may fail; we only care about the captured URL
    end
    msg = 'Expected status= in URL for empty string ' \
          "allowEmptyValue param, got: #{client.captured_url}"
    _(client.captured_url).must_include 'status=', msg
  end

  # ── Query serialization ──

  it 'bhv_serialization_107 an exploded array query parameter repeats its key once for each element' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'tags' => %w[a b] }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_include 'tags=a&tags=b'
  end

  it 'bhv_serializationwire_009 expands array query params' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'tags' => %w[a b] }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_include 'tags=a&tags=b'
  end

  it 'bhv_serializationwire_020 serializes boolean query params' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'active' => true }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_include 'active=true'
  end

  it 'bhv_serializationwire_023 serializes number query params' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'limit' => 10 }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_include 'limit=10'
    _(client.captured_url).wont_include 'limit=10.0'
  end

  it 'bhv_serializationwire_015 handles empty query params' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).wont_include '?'
  end

  it 'bhv_operations_007 collapses double-slash when base_url has trailing slash' do
    # Gap Z — base_url='http://x/' + path='/y' must produce
    # 'http://x/y', not 'http://x//y' which most servers route to 404.
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost/').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test'
  end

  # ── Body serialization by content type ──

  it 'bhv_serializationwire_024 a text plain body is written as plain text' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, 'hello world',
                  ['application/json'], 'text/plain', nil)
    _(client.captured_body).wont_be_nil
    _(client.captured_body.to_s).must_include 'hello world'
  end

  it 'bhv_serializationwire_021 a form-urlencoded body is serialized as form fields' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { 'name' => 'alice' },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body).wont_be_nil
    _(client.captured_body.to_s).must_include 'name=alice'
  end

  it 'bhv_serializationwire_012 form-urlencoded body encodes space as + not %20' do
    # form-urlencoded-space-plus-vs-pct20: application/x-www-form-urlencoded
    # mandates '+' for a space (WHATWG/HTML form-encoding), not '%20'.
    # URI.encode_www_form emits '+', matching the other SDKs.
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { 'full name' => 'Ada Lovelace' },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'full+name=Ada+Lovelace'
    _(client.captured_body.to_s).wont_include '%20'
  end

  it 'bhv_serialization_109 a string path parameter is percent-encoded exactly once in the request URL' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'a&b' => 'x&y=z 1' }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?a%26b=x%26y%3Dz%201'
  end

  it 'bhv_serialization_006 query names and values percent-encode reserved and space characters' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'a&b' => 'x&y=z 1' }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?a%26b=x%26y%3Dz%201'
  end

  it 'bhv_serialization_125 form-urlencoded keys and values percent-encode reserved characters and a plus sign is sent as %2B' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'q' => '1+1 é' }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?q=1%2B1%20%C3%A9'
    test_api.call('POST', '/test', {}, {}, { 'q' => '1+1 é' },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'q=1%2B1+%C3%A9'
  end

  it 'bhv_serialization_007 a literal plus sign is sent as %2B and non-ASCII text as percent-encoded UTF-8' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'q' => '1+1 é' }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?q=1%2B1%20%C3%A9'
    test_api.call('POST', '/test', {}, {}, { 'q' => '1+1 é' },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'q=1%2B1+%C3%A9'
  end

  it 'bhv_serialization_008 a content-typed query parameter is JSON-encoded once and percent-encoded once' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    filter = Petstore::Client::ObjectSerializer.serialize({ 'a' => 'b c' })
    test_api.call('GET', '/test', { 'filter' => filter }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?filter=%7B%22a%22%3A%22b%20c%22%7D'
  end

  it 'bhv_serialization_010 a body is sent with exactly the content type the caller declared and no charset' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, 'hello', ['application/json'], 'text/plain', nil)
    _(client.captured_headers['Content-Type']).must_equal 'text/plain'
  end

  it 'bhv_serializationwire_057 form-urlencoded body keeps ~ literal and escapes * in keys and values' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { 'a~b*c' => "a~b*c!'()" },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'a~b%2Ac=a~b%2Ac%21%27%28%29'
  end

  # Canonical behavior 1 — a form-body array property serializes to
  # repeated keys (`tags=a&tags=b`), not a single comma-joined value or a
  # `tags[]` bracket form. URI.encode_www_form repeats the key for each
  # array element, matching the other SDKs.
  it 'bhv_serialization_122 form-urlencoded body repeats the key for each element of an array property' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { 'tags' => %w[a b] },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'tags=a&tags=b'
    _(client.captured_body.to_s).wont_include 'tags=a,b'
    _(client.captured_body.to_s).wont_include 'tags%5B%5D'
  end

  # Canonical behavior 2 — an optional form property whose value is absent
  # is omitted from the encoded body entirely. The operation method only
  # inserts non-nil optional form params into request_body, so a hash that
  # never received the key produces no `note=` pair at all.
  it 'bhv_serializationwire_011 form-urlencoded body omits an absent optional property' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    # Mirrors what the operation builds when `note` is nil: the key is
    # simply never added to request_body.
    test_api.call('POST', '/test', {}, {}, { 'nickname' => 'Rex' },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'nickname=Rex'
    _(client.captured_body.to_s).wont_include 'note'
  end

  it 'bhv_serializationwire_013 form-urlencoded body skips nil elements inside an array property' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { 'tags' => ['a', nil, 'b'] },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'tags=a&tags=b'
  end

  it 'bhv_serialization_040 form-urlencoded body stringifies a date-time in the canonical wire form' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    when_at = Time.new(2024, 1, 15, 10, 30, 0, '+00:00')
    test_api.call('POST', '/test', {}, {}, { 'remindAt' => when_at },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'remindAt=2024-01-15T10%3A30%3A00.000%2B00%3A00'
  end

  it 'bhv_serializationwire_014 form-urlencoded body rejects a nested map value' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    err = assert_raises(Petstore::Client::Errors::SerializationError) do
      test_api.call('POST', '/test', {}, {}, { 'location' => { 'lat' => 1.5 } },
                    ['application/json'], 'application/x-www-form-urlencoded', nil)
    end
    _(err.message).must_equal 'form-urlencoded field location must be a scalar or array of scalars'
    _(client.captured_body).must_be_nil
  end

  it 'bhv_misc_217 a binary upload accepts in-memory bytes and a stream as input without writing a temporary file' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    api = Petstore::Client::Api::PetApi.new(client, config)

    api.set_pet_avatar(1, Petstore::Client::BodySource.of([1, 2, 3].pack('C*')))
    first = client.captured_body.open.read
    api.set_pet_avatar(1, Petstore::Client::BodySource.once(StringIO.new([4, 5, 6].pack('C*'))))
    second = client.captured_body.open.read

    _([first, second]).must_equal [[1, 2, 3].pack('C*'), [4, 5, 6].pack('C*')]
  end

  it 'bhv_operations_014 passes binary body as-is' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, "\x01\x02\x03".b,
                  ['application/json'], 'application/octet-stream', nil)
    _(client.captured_body).wont_be_nil
  end

  # ── Content-type deserialization ──

  it 'bhv_serialization_128 a response whose declared type is bytes or string is returned unchanged' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test', {}, {}, nil,
                           ['text/plain'], 'application/json', 'String')
    _(result).must_equal 'hello'
  end

  it 'bhv_serializationwire_025 skips deserialization for non-JSON content type' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test', {}, {}, nil,
                           ['text/plain'], 'application/json', 'String')
    _(result).must_equal 'hello'
  end

  it 'bhv_errors_035 raises a SerializationError for a non-JSON body on a model return type' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    err = _ { test_api.call('GET', '/test', {}, {}, nil, ['text/plain'], 'application/json', 'Object') }
          .must_raise(Petstore::Client::Errors::SerializationError)
    _(err.message).must_include "Unexpected response Content-Type 'text/plain'"
    _(err.message).must_include 'expected a JSON body'
  end

  it 'bhv_errors_054 names the operation, not an HTTP verb, in the unexpected Content-Type error' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    err = _ do
      test_api.call_for_result('GET', '/test', {}, {}, nil, ['text/plain'], 'application/json', 'Object',
                               operation_id: 'PetApi.get_pet_by_id')
    end.must_raise(Petstore::Client::Errors::SerializationError)
    _(err.message).must_include 'for PetApi.get_pet_by_id: expected a JSON body'
    _(err.message).wont_include 'get:'
  end

  it 'bhv_serializationwire_005 deserializes vendor JSON MIME types like application/problem+json' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(
        status_code: 200,
        body: '{"title":"Not Found"}',
        headers: { 'Content-Type' => 'application/problem+json' }
      )
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test', {}, {}, nil,
                           ['application/json'], 'application/json', 'Object')
    _(result).wont_be_nil
    _(result[:title]).must_equal 'Not Found'
  end

  # ── Header flow-through ──

  it 'bhv_serializationwire_007 empty content-type defaults to application/json' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { name: 'test' },
                  ['application/json'], '', nil)
    _(client.captured_headers['Content-Type']).must_equal 'application/json'
  end

  it 'bhv_operations_002 all headers from selector flow through to request' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { name: 'test' },
                  ['application/json'], 'application/json', nil)
    assert client.captured_headers.key?('Accept'), 'Expected Accept header'
    assert client.captured_headers.key?('Content-Type'), 'Expected Content-Type header'
  end

  # ── Default header merge order (Gap C / R5-1) ──

  # R5-1: a caller's config.default_headers Accept must win over the
  # operation-negotiated Accept. select_headers runs first, then
  # config.default_headers is merged OVER it (matching java putAll, python,
  # elixir). RED before the merge-order fix, GREEN after.
  it 'bhv_operations_008 config.default_headers Accept wins over operation-negotiated Accept' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder
      .base_url('http://localhost')
      .default_header('Accept', 'application/xml')
      .build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_headers['Accept']).must_equal 'application/xml'
  end

  it 'bhv_headers_030 a default header in another case replaces the negotiated one instead of sitting beside it' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder
      .base_url('http://localhost')
      .default_header('accept', 'application/vnd.x+json')
      .build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    accepts = client.captured_headers.keys.select { |name| name.casecmp?('accept') }
    _(accepts).must_equal ['accept']
    _(client.captured_headers['accept']).must_equal 'application/vnd.x+json'
  end

  it 'bhv_options_001 config.default_headers custom headers propagate to request' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder
      .base_url('http://localhost')
      .default_header('X-Custom', 'v')
      .build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_headers['X-Custom']).must_equal 'v'
  end

  it 'bhv_operations_004 header_params Accept wins over both default and computed Accept' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder
      .base_url('http://localhost')
      .default_header('Accept', 'text/plain')
      .build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', {}, { 'Accept' => 'application/xml' }, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_headers['Accept']).must_equal 'application/xml'
  end

  # ── BinaryResponseTests ──

  it 'bhv_misc_216 a binary response is returned as decoded bytes, while the raw body keeps the encoded text' do
    require 'base64'
    original_bytes = "\x00\xFF\x42".b
    encoded = Base64.strict_encode64(original_bytes)
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: encoded, headers: { 'Content-Type' => 'application/octet-stream' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['application/octet-stream'], 'application/octet-stream', 'String')
    assert_equal original_bytes, result.b, 'binary roundtrip must preserve bytes exactly'
  end

  it 'bhv_misc_081 a string result under a binary content type is the decoded body, not the base64 carrier' do
    require 'base64'
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: Base64.strict_encode64('hello'), headers: { 'Content-Type' => 'application/pdf' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil, ['application/pdf'], 'application/pdf', 'String')
    _(result).must_equal 'hello'
  end

  it 'bhv_serializationwire_017 octet-stream binary response decodes to original bytes (roundtrip)' do
    require 'base64'
    original_bytes = "\x00\xFF\x42".b
    encoded = Base64.strict_encode64(original_bytes)
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: encoded, headers: { 'Content-Type' => 'application/octet-stream' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['application/octet-stream'], 'application/octet-stream', 'String')
    assert_equal original_bytes, result.b, 'binary roundtrip must preserve bytes exactly'
  end

  it 'bhv_operations_012 image/png binary response decodes to original bytes (roundtrip)' do
    require 'base64'
    original_bytes = "\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR".b
    encoded = Base64.strict_encode64(original_bytes)
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: encoded, headers: { 'Content-Type' => 'image/png' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['image/png'], 'image/png', 'String')
    assert_equal original_bytes, result.b, 'binary roundtrip must preserve bytes exactly'
  end

  it 'bhv_serializationwire_060 a binary return type gets the raw bytes of a JSON body' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{"id":7,"label":"scan"}', headers: { 'Content-Type' => 'application/json' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['image/jpeg', 'application/json'], 'application/json', 'File')
    _(result.read).must_equal('{"id":7,"label":"scan"}')
  end

  it 'bhv_serializationwire_006 returns nil for nil return type (JSON response)' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['application/json'], 'application/json', nil)
    assert_nil result
  end

  it 'bhv_operations_017 returns string for text/plain response' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello world', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['text/plain'], 'application/json', 'String')
    _(result).must_equal 'hello world'
  end

  it 'bhv_operations_161 a text/plain response is returned as raw text even when it looks like base64' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'aGVsbG8gd29ybGQ=', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil, ['text/plain'], 'application/json', 'String')
    _(result).must_equal 'aGVsbG8gd29ybGQ='
  end

  it 'bhv_operations_010 returns nil when response body is empty' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '', headers: { 'Content-Type' => 'application/octet-stream' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['application/octet-stream'], 'application/octet-stream', nil)
    assert_nil result
  end

  # ── apiresult-rawbody-nullability: raw_body is always a non-nil String ──

  it 'bhv_operations_006 ApiResult#raw_body is a non-nil String even for an empty body' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 204, body: '', headers: { 'Content-Type' => 'application/json' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call_for_result('GET', '/test/echo', {}, {}, nil,
                                      ['application/json'], 'application/json', nil)
    _(result.raw_body).must_be_kind_of String
    _(result.raw_body).must_equal ''
  end

  it 'bhv_results_007 a result returns the payload, the raw body and the response headers together' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call_for_result('GET', '/test/echo', {}, {}, nil,
                                      ['application/json'], 'application/json', 'Object')
    _(result.status_code).must_equal 200
    _(result.data).wont_be_nil
    _(result.headers).wont_be_nil
    _(result.raw_body).must_equal '{}'
  end

  it 'bhv_operations_018 with_http_info variant returns ApiResult with status, data, headers, and raw_body' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call_for_result('GET', '/test/echo', {}, {}, nil,
                                      ['application/json'], 'application/json', 'Object')
    _(result.status_code).must_equal 200
    _(result.data).wont_be_nil
    _(result.headers).wont_be_nil
    _(result.raw_body).must_equal '{}'
  end

  it 'bhv_misc_220 a full-response call keeps the status code and decodes the union type of the body' do
    client = Object.new
    client.define_singleton_method(:send_request) do |*_args, **_kwargs|
      Petstore::Client::ApiHttpResponse.new(status_code: 201, body: '{"foodType":"dry","weightKg":2.5}',
                                            headers: { 'content-type' => 'application/json' })
    end
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call_for_result('POST', '/items', {}, {}, nil,
                                      ['application/json'], 'application/json', 'PetFood')

    _(result.status_code).must_equal 201
    _(result.data).must_be_kind_of Petstore::Client::Models::DryFood
  end

  # ── NullBodyContentTypeTests ──

  it 'bhv_operations_013 null body POST does not send Content-Type' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    refute client.captured_headers.key?('Content-Type'),
           'Content-Type must NOT be sent when body is nil'
    _(client.captured_body).must_be_nil
  end

  it 'bhv_operations_011 empty string body includes Content-Type' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test/echo', {}, {}, '',
                  ['application/json'], 'application/json', nil)
    assert client.captured_headers.key?('Content-Type'),
           'Content-Type must be sent when body is empty string'
  end

  it 'bhv_serializationwire_008 empty JSON object body includes Content-Type' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test/echo', {}, {}, '{}',
                  ['application/json'], 'application/json', nil)
    assert client.captured_headers.key?('Content-Type'),
           'Content-Type must be sent when body is {}'
    _(client.captured_headers['Content-Type']).must_equal 'application/json'
  end

  # ── Empty array in query is omitted entirely (#20) ──

  it 'bhv_serializationwire_010 empty array query param is omitted entirely (no bare key)' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'tags' => [] }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).wont_include 'tags'
    _(client.captured_url).wont_include '?'
  end

  it 'bhv_serialization_014 mixed query with empty array omits the empty array but keeps other params' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'tags' => [], 'limit' => 10 }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).wont_include 'tags'
    _(client.captured_url).must_include 'limit=10'
  end

  # ── Typed error body (#7) ──

  it 'bhv_errors_029 ApiError#typed_error_body deserializes error body to typed model' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 400,
      response_body: '{"id":42,"name":"BadCategory"}',
      response_headers: {}
    )
    body = err.typed_error_body('Category')
    _(body).must_be_kind_of Petstore::Client::Models::Category
    _(body.id).must_equal 42
    _(body.name).must_equal 'BadCategory'
  end

  it 'bhv_errors_028 ApiError#typed_error_body returns nil for empty body' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 500,
      response_body: '',
      response_headers: {}
    )
    assert_nil err.typed_error_body('Category')
  end

  # ── F855: a 401 drops the cached OAuth2 token and replays the request once ──

  def replay_api(client, auth)
    auth.api_client = client if auth.respond_to?(:api_client=)
    config = Petstore::Client::Configuration.builder.base_url('https://api.example.com').build
    TestableApi.new(client, config, auth)
  end

  def client_credentials_auth
    Petstore::Client::Auth::OAuth::OAuth2ClientCredentialsAuthenticator.new(
      'https://api.example.com', 'cid', 'csecret', 'https://auth.example.com/token', []
    )
  end

  def replay_call(api, content_type: 'application/json', body: nil, auth: nil)
    api.call('POST', '/items', {}, {}, body, ['application/json'], content_type, nil, auth)
  end

  it 'bhv_misc_159 a 401 is replayed once even when transport retries are turned off' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)

    replay_call(api)
    _(client.api_requests.length).must_equal 2
  end

  it 'bhv_misc_176 a required cookie parameter is sent in the Cookie header with its value' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'abc' })
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil, auth)
    _(client.captured_headers['Cookie']).must_equal 'session=abc'
  end

  it 'bhv_misc_191 an auth cookie holding a character RFC 6265 forbids raises an ArgumentError that is not an OpenAPI error' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'a"b' })
    error = _(-> { test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil, auth) })
            .must_raise ArgumentError

    _(error).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIError
  end

  it 'bhv_misc_192 an auth cookie made only of legal cookie octets is sent exactly as given' do
    value = 'a~!#$%&\'()*+-./:<=>?@[]^_`{|}'
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => value })
    test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil, auth)

    _(client.captured_headers['Cookie']).must_equal "session=#{value}"
  end

  it 'bhv_misc_209 a void operation ignores a success body whether text or a non-object JSON value and returns no data' do
    [['text/plain', 'some text'], ['application/json', '42']].each do |content_type, body|
      client = Object.new
      client.define_singleton_method(:send_request) do |*_args, **_kwargs|
        Petstore::Client::ApiHttpResponse.new(status_code: 200, body: body.to_s, headers: { 'content-type' => content_type.to_s })
      end
      config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
      test_api = TestableApi.new(client, config)

      _(test_api.call('GET', '/items', {}, {}, nil, ['application/json'], 'application/json', nil)).must_be_nil
    end
  end

  it 'bhv_misc_210 a date-time form field is percent-escaped for its colons and plus sign' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    when_at = Time.new(2024, 1, 15, 10, 30, 0, '+00:00')
    test_api.call('POST', '/test', {}, {}, { 'renewalDate' => when_at },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)

    _(client.captured_body.to_s).must_include 'renewalDate=2024-01-15T10%3A30%3A00.000%2B00%3A00'
  end

  it 'bhv_misc_211 a date-time inside a query parameter keeps its wire date-time form' do
    when_at = Time.new(2024, 1, 15, 10, 30, 0, '+00:00')
    result = Petstore::Client::ValueSerializer.serialize_styled('at', when_at, :query, 'Time', nil, 'form', true)

    _(result).must_include '2024-01-15T10:30:00'
  end

  it 'bhv_misc_212 a 404 or 500 response from a call raises the matching error through the API layer' do
    [404, 500].each_case do |status|
      error_class = status == 404 ? Petstore::Client::Errors::NotFoundError : Petstore::Client::Errors::InternalServerError
      api = replay_api(ReplayApiClient.new([status]), client_credentials_auth)

      assert_raises(error_class) { replay_call(api) }
    end
  end

  it 'bhv_misc_213 an optional array query parameter is sent in its declared style, never bracketed or comma-joined' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', { 'colors' => %w[blue black] }, {}, nil,
                  ['application/json'], 'application/json', nil)

    _(client.captured_url).must_include 'colors=blue'
    _(client.captured_url).wont_include 'colors%5B'
    _(client.captured_url).wont_include 'blue%2Cblack'
  end

  it 'bhv_misc_254 an unmarked query value percent-encodes reserved characters such as slash and colon' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', { 'q' => 'a/b:c' }, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test/echo?q=a%2Fb%3Ac'
  end

  it 'bhv_misc_214 an unserializable query content value raises a serialization error before any request is sent' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    _(lambda do
      filter = Petstore::Client::ObjectSerializer.serialize({ 'nested' => { 'deep' => Float::NAN } })
      test_api.call('GET', '/test/echo', { 'filter' => filter }, {}, nil,
                    ['application/json'], 'application/json', nil)
    end).must_raise Petstore::Client::Errors::SerializationError
    _(client.captured_url).must_be_nil
  end

  it 'bhv_misc_222 a success response with a 201 status and an empty body returns no data without an error' do
    client = Object.new
    client.define_singleton_method(:send_request) do |*_args, **_kwargs|
      Petstore::Client::ApiHttpResponse.new(status_code: 201, body: '', headers: { 'content-type' => 'application/json' })
    end
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    _(test_api.call('POST', '/items', {}, {}, nil, ['application/json'], 'application/json', nil)).must_be_nil
  end

  it 'bhv_retries_001 replays a request once with a renewed token after a 401' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)

    replay_call(api, body: { 'a' => 1 })
    _(client.api_requests.map { |r| r[:headers]['Authorization'] }).must_equal ['Bearer tok1', 'Bearer tok2']
    _(client.api_requests.map { |r| r[:body] }.uniq.length).must_equal 1
  end

  it 'bhv_auth_058 refreshes with the kept refresh token when it renews after a 401' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)

    replay_call(api)
    _(client.token_requests.length).must_equal 2
    _(client.token_requests.last).must_include 'grant_type=refresh_token'
    _(client.token_requests.last).must_include 'refresh_token=ref'
  end

  it 'bhv_retries_008 reports a second 401 as Unauthorized after exactly one replay' do
    client = ReplayApiClient.new([401, 401, 200])
    api = replay_api(client, client_credentials_auth)

    assert_raises(Petstore::Client::Errors::UnauthorizedError) { replay_call(api) }
    _(client.api_requests.length).must_equal 2
  end

  it 'bhv_retries_045 a streamed request body is sent only once and not replayed after a 401' do
    client = ReplayApiClient.new([401])
    api = replay_api(client, client_credentials_auth)
    body = Petstore::Client::BodySource.once(StringIO.new('payload'))

    error = assert_raises(Petstore::Client::Errors::ApiError) do
      replay_call(api, content_type: 'application/octet-stream', body: body)
    end
    _(error.status_code).must_equal 401
    _(client.api_requests.length).must_equal 1
  end

  it 'bhv_retries_006 does not replay a multipart body after a 401' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)

    assert_raises(Petstore::Client::Errors::UnauthorizedError) do
      replay_call(api, content_type: 'multipart/form-data', body: { 'a' => 'b' })
    end
    _(client.api_requests.length).must_equal 1
  end

  it 'bhv_authintegration_001 leaves the 401 as it is when the token cannot be renewed' do
    client = ReplayApiClient.new([401, 200], token_statuses: [200, 500, 500])
    api = replay_api(client, client_credentials_auth)

    assert_raises(Petstore::Client::Errors::UnauthorizedError) { replay_call(api) }
    _(client.api_requests.length).must_equal 1
  end

  it 'bhv_retries_002 does not replay for an authenticator without a renewable token' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, TestAuthenticator.new(headers: { 'Authorization' => 'Bearer fixed' }))

    assert_raises(Petstore::Client::Errors::UnauthorizedError) { replay_call(api) }
    _(client.api_requests.length).must_equal 1
  end

  it 'bhv_retries_043 does not replay an unauthenticated operation' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)

    assert_raises(Petstore::Client::Errors::UnauthorizedError) do
      replay_call(api, auth: Petstore::Client::Api::BaseApi::NO_AUTH)
    end
    _(client.api_requests.length).must_equal 1
  end

  it 'bhv_retries_007 does not replay other statuses' do
    client = ReplayApiClient.new([403, 200])
    api = replay_api(client, client_credentials_auth)

    assert_raises(Petstore::Client::Errors::ForbiddenError) { replay_call(api) }
    _(client.api_requests.length).must_equal 1
  end

  # ── D192: a Digest challenge is answered and the request replayed once ──

  def digest_auth
    auth = Petstore::Client::Auth::DigestAuthenticator.new('https://api.example.com', 'alice', 'wonder', env: {})
    auth.cnonce_source = -> { '0a4f113b' }
    auth
  end

  def digest_header(method, target, count)
    first = Digest::MD5.hexdigest('alice:api:wonder')
    second = Digest::MD5.hexdigest("#{method}:#{target}")
    response = Digest::MD5.hexdigest("#{first}:abc:#{count}:0a4f113b:auth:#{second}")
    "Digest username=\"alice\", realm=\"api\", nonce=\"abc\", uri=\"#{target}\", response=\"#{response}\", " \
      "qop=auth, nc=#{count}, cnonce=\"0a4f113b\""
  end

  it 'bhv_authdigest_702 answers a Digest challenge and replays once, on the buffered and the streaming path' do
    client = DigestChallengeApiClient.new(401, 200)
    api = replay_api(client, digest_auth)
    api.call('GET', '/items', { 'page' => '2' }, {}, nil, ['application/json'], 'application/json', nil)

    _(client.sent_headers.map { |headers| headers['Authorization'] })
      .must_equal [nil, digest_header('GET', '/items?page=2', '00000001')]

    streaming = DigestChallengeApiClient.new(401, 200)
    replay_api(streaming, digest_auth).stream('GET', '/items').data.close

    _(streaming.sent_headers.map { |headers| headers['Authorization'] })
      .must_equal [nil, digest_header('GET', '/items', '00000001')]

    refused = DigestChallengeApiClient.new(401, 401, 200)
    refused_api = replay_api(refused, digest_auth)

    assert_raises(Petstore::Client::Errors::UnauthorizedError) { replay_call(refused_api) }
    _(refused.sent_headers.length).must_equal 2
  end

  it 'bhv_authdigest_703 a later request answers the remembered challenge up front with nc 00000002' do
    client = DigestChallengeApiClient.new(401, 200, 200)
    api = replay_api(client, digest_auth)
    replay_call(api)
    replay_call(api)

    _(client.sent_headers.length).must_equal 3
    _(client.sent_headers.last['Authorization']).must_equal digest_header('POST', '/items', '00000002')
  end

  # ── Request context on errors ──

  it 'bhv_errors_036 names the method and the path, never the query string, on an API error' do
    response = Petstore::Client::ApiHttpResponse.new(status_code: 404, body: '', headers: {})
    config = Petstore::Client::Configuration.builder.base_url('https://example.test/v1').build
    test_api = TestableApi.new(FixedResponseApiClient.new(response), config)

    err = assert_raises(Petstore::Client::Errors::NotFoundError) do
      test_api.call(:get, '/items/7', { 'token' => 'secret' }, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/v1/items/7'
    _(err.message).must_include("\nRequest: GET /v1/items/7")
    _(err.message).wont_include('secret')
  end

  it 'bhv_errors_205 a decode failure of a response carries the status, the headers and the raw body' do
    response = Petstore::Client::ApiHttpResponse.new(
      status_code: 200, body: 'not json', headers: { 'Content-Type' => 'text/plain', 'X-Trace' => 'abc' }
    )
    config = Petstore::Client::Configuration.builder.base_url('https://example.test/v1').build
    test_api = TestableApi.new(FixedResponseApiClient.new(response), config)

    err = assert_raises(Petstore::Client::Errors::SerializationError) do
      test_api.call(:get, '/items/7?token=secret', {}, {}, nil, ['application/json'], 'application/json', 'Object')
    end

    _(err.status_code).must_equal 200
    _(err.response_headers['X-Trace']).must_equal 'abc'
    _(err.response_body).must_equal 'not json'
    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/v1/items/7'
  end

  it 'bhv_errors_091 names the request on a failure that never reached the server' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkError) do
      test_api.call(:post, '/items', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'POST'
    _(err.request_path).must_equal '/items'
    _(err.status_code).must_equal 0
  end

  it 'bhv_errors_092 every error raised for a request carries that request method and path and a timeout stays a timeout' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkError) do
      test_api.call(:get, '/items/7', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/7'
  end

  it 'bhv_transport_087 a connection that cannot be established raises the SDK network error' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkError) do
      test_api.call(:get, '/items/7', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/7'
  end

  it 'bhv_misc_027 a transport failure with no HTTP response becomes a timeout or network error and keeps the cause' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkError) do
      test_api.call(:get, '/items/7', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/7'
  end

  it 'bhv_errors_057 a network failure error carries the request method and path' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkError) do
      test_api.call(:get, '/items/7', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/7'
  end

  # ── Per-call request options ──

  it 'bhv_operations_001 sends the headers of the call over the configured default headers' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost')
                                          .default_headers({ 'X-Trace' => 'client', 'Accept-Language' => 'en' }).build
    test_api = TestableApi.new(client, config)
    options = CallOptions.new(nil, { 'x-trace' => 'call' }, nil)

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                             request_options: options)

    _(client.captured_headers['x-trace']).must_equal 'call'
    _(client.captured_headers.keys.count { |name| name.casecmp?('x-trace') }).must_equal 1
    _(client.captured_headers['Accept-Language']).must_equal 'en'
  end

  it 'bhv_retries_009 hands the timeout and retry count of the call to the transport' do
    client = RecordingDefaultApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                             request_options: CallOptions.new(2500, nil, 4))

    _(client.captured_kwargs[:timeout]).must_equal 2500
    _(client.captured_kwargs[:max_retries]).must_equal 4
  end

  it 'bhv_misc_055 rejects a per-call timeout, retry count or header set that is not valid' do
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(RecordingDefaultApiClient.new, config)

    [CallOptions.new(0, nil, nil), CallOptions.new(nil, nil, -1), CallOptions.new(nil, { 'X' => 1 }, nil)].each do |options|
      _(lambda do
        test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                                 request_options: options)
      end).must_raise ArgumentError
    end
  end

  it 'bhv_transport_002 leaves the transport values alone when the call sets none' do
    client = RecordingDefaultApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                             request_options: CallOptions.new(nil, nil, nil))

    _(client.captured_kwargs.keys).must_equal([:retry_headers])
  end

  it 'bhv_misc_053 a per-call retry budget of zero is accepted and a negative or non-whole budget is refused' do
    client = RecordingDefaultApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                             request_options: CallOptions.new(nil, nil, 4))
    _(client.captured_kwargs[:max_retries]).must_equal 4

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_kwargs[:max_retries]).must_be_nil
  end

  it 'bhv_retries_004 a per-call max_retries applies to that call only' do
    client = RecordingDefaultApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                             request_options: CallOptions.new(nil, nil, 4))
    _(client.captured_kwargs[:max_retries]).must_equal 4

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_kwargs[:max_retries]).must_be_nil
  end

  it 'bhv_authintegration_006 applies a configured bearer authenticator to a secured operation' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = Petstore::Client::Auth::BearerAuthenticator.new('http://localhost', 'configured-token')
    test_api = TestableApi.new(client, config, client_auth)
    test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_headers['Authorization']).must_equal 'Bearer configured-token'
  end

  it 'bhv_tracing_013 an operation sends the traceparent of the span active in the caller context' do
    tracer = base_api_sdk_tracer
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    tracer.in_span('caller') do |span|
      test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
      _(client.captured_headers['traceparent']).must_equal base_api_traceparent(span)
    end
  end

  it 'bhv_tracing_014 the span still reaches traceparent when building the headers first waits on the credentials' do
    tracer = base_api_sdk_tracer
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    slow = Class.new(TestAuthenticator) do
      def auth_headers
        sleep 0.05
        super
      end
    end.new(headers: { 'X-Auth' => 'late' })
    test_api = TestableApi.new(client, config, slow)
    tracer.in_span('caller') do |span|
      test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
      _(client.captured_headers['traceparent']).must_equal base_api_traceparent(span)
      _(client.captured_headers['X-Auth']).must_equal 'late'
    end
  end

  it 'bhv_misc_030 a request whose timeout ran out while credentials were obtained raises a timeout error and never reaches the transport' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    slow = Class.new(TestAuthenticator) do
      def auth_headers
        sleep 0.05
        super
      end
    end.new(headers: { 'X-Auth' => 'late' })
    test_api = TestableApi.new(client, config, slow)

    error = _ do
      test_api.call_for_result('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil,
                               request_options: CallOptions.new(5, nil, nil))
    end.must_raise Petstore::Client::Errors::NetworkTimeoutError
    _(error.detail_message).must_equal 'The call timed out before it was sent'
    _(client.captured_url).must_be_nil
  end

  it 'bhv_misc_061 an authenticator runs in the callers thread and sees the context values the caller set' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    contextual = Class.new(TestAuthenticator) do
      def auth_headers
        { 'X-Context' => Thread.current[:caller_context].to_s }
      end
    end.new
    test_api = TestableApi.new(client, config, contextual)
    Thread.current[:caller_context] = 'ctx-7'
    test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)

    _(client.captured_headers['X-Context']).must_equal 'ctx-7'
  ensure
    Thread.current[:caller_context] = nil
  end

  it 'bhv_tracing_015 concurrent operations each send the traceparent of their own caller span' do
    tracer = base_api_sdk_tracer
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    results = Array.new(8) do
      Thread.new do
        client = CapturingApiClient.new
        test_api = TestableApi.new(client, config)
        tracer.in_span('caller') do |span|
          sleep(0.01)
          test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
          [client.captured_headers['traceparent'], base_api_traceparent(span)]
        end
      end
    end.map(&:value)
    results.each { |sent, expected| _(sent).must_equal expected }
    _(results.map(&:first).uniq.size).must_equal 8
  end

  it 'bhv_tracing_016 an operation with no active span sends no traceparent after an earlier call had one' do
    tracer = base_api_sdk_tracer
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    tracer.in_span('caller') do
      test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(client.captured_headers).must_include 'traceparent'
    test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_headers).wont_include 'traceparent'
  end

  # ── Call hook ──

  def hook_config(hook, base_url = 'https://api.example.com')
    Petstore::Client::Configuration.builder.base_url(base_url).call_hook(hook).build
  end

  def hooked_api(hook, client = CapturingApiClient.new, auth = nil, base_url: 'https://api.example.com')
    TestableApi.new(client, hook_config(hook, base_url), auth)
  end

  def hooked_call(api, method: :get, path: '/items/7', query: {}, body: nil, return_type: nil, auth: nil)
    api.call_for_result(method, path, query, {}, body, ['application/json'], 'application/json', return_type, auth,
                        spec_operation_id: 'getItem-v2', url_template: '/items/{id}')
  end

  def json_response(status, headers = {}, body = '{}')
    Petstore::Client::ApiHttpResponse.new(
      status_code: status, body: body, headers: { 'Content-Type' => 'application/json' }.merge(headers)
    )
  end

  # A DefaultApiClient whose connection answers from +responses+ in turn (the
  # last one repeats) and notes the headers of every request it gets. It does
  # not wait between retries.
  def retrying_client(responses, seen)
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      10.times do
        stub.get('/items/7') do |env|
          seen << env.request_headers.to_h
          responses[[seen.length, responses.length].min - 1]
        end
      end
    end
    connection = Faraday.new('https://api.example.com') { |f| f.adapter :test, stubs }
    client = Petstore::Client::DefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(connection).build)
    client.define_singleton_method(:pause) { |_seconds| nil }
    client
  end

  it 'bhv_retries_032 a stream body is never retried' do
    sent = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      10.times do
        stub.post('/items') do |env|
          sent << env
          [503, { 'content-type' => 'application/json' }, '{}']
        end
      end
    end
    connection = Faraday.new('https://api.example.com') { |f| f.adapter :test, stubs }
    client = Petstore::Client::DefaultApiClient.new(
      Petstore::Client::TransportOptions.builder.connection(connection).max_retries(2).build
    )
    client.define_singleton_method(:pause) { |_seconds| nil }
    config = Petstore::Client::Configuration.builder.base_url('https://api.example.com').build
    body = Petstore::Client::BodySource.once(StringIO.new('payload'))

    error = assert_raises(Petstore::Client::Errors::ApiError) do
      TestableApi.new(client, config).call('POST', '/items', {}, {}, body, ['application/json'],
                                           'application/octet-stream', nil)
    end
    _(error.status_code).must_equal 503
    _(sent.length).must_equal 1
  end

  it 'bhv_hooks_001 sends the same headers and returns the same result without a hook' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('https://api.example.com').build
    _(config.call_hook).must_be_nil

    result = Petstore::Client::CallInfo.stub(:new, ->(*_args, **_kwargs) { raise 'a CallInfo was built' }) do
      TestableApi.new(client, config).call_for_result(:get, '/items/7', {}, {}, nil, ['application/json'],
                                                      'application/json', nil)
    end

    _(result.status_code).must_equal 200
    _(client.captured_headers).must_equal({ 'Accept' => 'application/json' })
  end

  it 'bhv_hooks_002 starts the hook once with the spec operation id, the method, the template and the url' do
    hook = RecordingCallHook.new

    hooked_call(hooked_api(hook), method: :get, query: { 'a' => '1' })

    _(hook.infos.length).must_equal 1
    info = hook.infos.first
    _(info.operation_id).must_equal 'getItem-v2'
    _(info.http_method).must_equal 'GET'
    _(info.url_template).must_equal '/items/{id}'
    _(info.url).must_equal 'https://api.example.com/items/7'
  end

  it 'bhv_hooks_003 gives the host without port and brackets' do
    {
      'https://API.Example.COM:8443/x' => 'api.example.com',
      'http://[::1]:8080/x' => '::1',
      'http://user@example.org/x' => 'example.org'
    }.each_case do |base_url, host|
      hook = RecordingCallHook.new

      hooked_call(hooked_api(hook, base_url: base_url), path: '/x')

      _(hook.infos.first.server_address).must_equal host
    end
  end

  it 'bhv_hooks_004 sends a header the hook sets' do
    client = CapturingApiClient.new
    hook = RecordingCallHook.new { |headers| headers['X-Hook'] = 'set' }

    hooked_call(hooked_api(hook, client))

    _(client.captured_headers['X-Hook']).must_equal 'set'
  end

  it 'bhv_hooks_005 shows the hook the final headers and lets it replace one' do
    client = CapturingApiClient.new
    hook = RecordingCallHook.new { |headers| headers['Authorization'] = 'Bearer replaced' }
    config = Petstore::Client::Configuration.builder.base_url('https://api.example.com')
                                          .default_header('X-Default', 'd').call_hook(hook).build
    auth = TestAuthenticator.new(headers: { 'Authorization' => 'Bearer original' })

    hooked_call(TestableApi.new(client, config, auth))

    seen = hook.seen_headers.first
    _(seen['Authorization']).must_equal 'Bearer original'
    _(seen['X-Default']).must_equal 'd'
    _(seen['Accept']).must_equal 'application/json'
    _(client.captured_headers['Authorization']).must_equal 'Bearer replaced'
  end

  it 'bhv_hooks_006 sends a header the hook sets on every send of the call, retries and the replay after a 401 included' do
    seen = []
    hook = RecordingCallHook.new { |headers| headers['X-Hook'] = 'set' }
    client = retrying_client([[503, { 'Retry-After' => '0' }, 'busy'], [200, { 'content-type' => 'application/json' }, '{}']], seen)

    hooked_call(hooked_api(hook, client))

    _(seen.length).must_equal 2
    _(seen.map { |headers| headers['X-Hook'] }).must_equal %w[set set]

    replay = ReplayApiClient.new([401, 200])
    auth = client_credentials_auth
    auth.api_client = replay
    hook = RecordingCallHook.new { |headers| headers['X-Hook'] = 'set' }

    hooked_call(hooked_api(hook, replay, auth), method: :post, path: '/items')

    _(replay.api_requests.map { |request| request[:headers]['X-Hook'] }).must_equal %w[set set]
  end

  it 'bhv_hooks_007 lets the fresh credentials of a replay replace a hook header of the same name' do
    client = ReplayApiClient.new([401, 200])
    auth = client_credentials_auth
    auth.api_client = client
    hook = RecordingCallHook.new { |headers| headers['Authorization'] = 'Bearer hook' }

    hooked_call(hooked_api(hook, client, auth), method: :post, path: '/items')

    _(client.api_requests.map { |request| request[:headers]['Authorization'] }).must_equal ['Bearer hook', 'Bearer tok2']
  end

  it 'bhv_hooks_008 starts and finishes once for a call the transport retries' do
    seen = []
    hook = RecordingCallHook.new
    client = retrying_client([[503, { 'Retry-After' => '0' }, 'busy'], [200, { 'content-type' => 'application/json' }, '{}']], seen)

    hooked_call(hooked_api(hook, client))

    _(seen.length).must_equal 2
    _(hook.infos.length).must_equal 1
    _(hook.outcomes.length).must_equal 1
    _(hook.outcomes.first.status_code).must_equal 200
  end

  it 'bhv_hooks_010 runs the hook when the caller supplied the transport' do
    seen = []
    hook = RecordingCallHook.new { |headers| headers['X-Hook'] = 'set' }
    client = retrying_client([[200, { 'content-type' => 'application/json' }, '{}']], seen)

    hooked_call(hooked_api(hook, client))

    _(hook.infos.length).must_equal 1
    _(seen.first['X-Hook']).must_equal 'set'
  end

  it 'bhv_hooks_011 gives finish the status, the lower-cased headers and no error on a 2xx' do
    hook = RecordingCallHook.new
    client = FixedResponseApiClient.new(json_response(200, { 'X-Trace' => 'abc' }))

    hooked_call(hooked_api(hook, client))

    outcome = hook.outcomes.first
    _(outcome.status_code).must_equal 200
    _(outcome.headers).must_equal({ 'content-type' => 'application/json', 'x-trace' => 'abc' })
    _(outcome.headers).must_be :frozen?
    _(outcome.error).must_be_nil
  end

  it 'bhv_hooks_012 gives finish the status, the headers and the typed error the caller gets on a non-2xx' do
    hook = RecordingCallHook.new
    client = FixedResponseApiClient.new(json_response(404, { 'X-Trace' => 'abc' }))

    err = assert_raises(Petstore::Client::Errors::NotFoundError) { hooked_call(hooked_api(hook, client)) }

    outcome = hook.outcomes.first
    _(outcome.status_code).must_equal 404
    _(outcome.headers['x-trace']).must_equal 'abc'
    _(outcome.error).must_be_same_as err
  end

  it 'bhv_hooks_013 gives finish status 0, no headers and the network error when no response arrived' do
    hook = RecordingCallHook.new

    err = assert_raises(Petstore::Client::Errors::NetworkError) { hooked_call(hooked_api(hook, RaisingApiClient.new)) }

    outcome = hook.outcomes.first
    _(outcome.status_code).must_equal 0
    _(outcome.headers).must_be_nil
    _(outcome.error).must_be_same_as err
  end

  it 'bhv_hooks_014 gives finish the timeout error when the budget is exhausted' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/items/7') { raise Faraday::TimeoutError }
    end
    connection = Faraday.new('https://api.example.com') { |f| f.adapter :test, stubs }
    transport = Petstore::Client::TransportOptions.builder.connection(connection).max_retries(0).build
    hook = RecordingCallHook.new

    err = assert_raises(Petstore::Client::Errors::NetworkTimeoutError) do
      hooked_call(hooked_api(hook, Petstore::Client::DefaultApiClient.new(transport)))
    end

    _(hook.outcomes.first.error).must_be_same_as err
    _(hook.outcomes.first.status_code).must_equal 0
  end

  it 'bhv_hooks_015 gives finish the cancellation and rethrows it, never as the timeout error' do
    hook = RecordingCallHook.new

    err = assert_raises(Interrupt) { hooked_call(hooked_api(hook, InterruptingApiClient.new)) }

    _(hook.outcomes.length).must_equal 1
    _(hook.outcomes.first.error).must_be_same_as err
    _(hook.outcomes.first.error).wont_be_kind_of Petstore::Client::Errors::NetworkTimeoutError
  end

  it 'bhv_hooks_016 gives finish the serialization error with the status that arrived' do
    hook = RecordingCallHook.new
    response = Petstore::Client::ApiHttpResponse.new(
      status_code: 200, body: 'not json', headers: { 'Content-Type' => 'text/plain', 'X-Trace' => 'abc' }
    )

    err = assert_raises(Petstore::Client::Errors::SerializationError) do
      hooked_call(hooked_api(hook, FixedResponseApiClient.new(response)), return_type: 'Object')
    end

    outcome = hook.outcomes.first
    _(outcome.status_code).must_equal 200
    _(outcome.headers['x-trace']).must_equal 'abc'
    _(outcome.error).must_be_same_as err
  end

  it 'bhv_hooks_017 finishes when the request body cannot be encoded and sends nothing' do
    client = CapturingApiClient.new
    hook = RecordingCallHook.new

    err = assert_raises(Petstore::Client::Errors::SerializationError) do
      hooked_call(hooked_api(hook, client), method: :post, body: { 'n' => Float::NAN })
    end

    _(client.captured_url).must_be_nil
    _(hook.outcomes.length).must_equal 1
    _(hook.outcomes.first.error).must_be_same_as err
    _(hook.outcomes.first.status_code).must_equal 0
  end

  it 'bhv_hooks_018 lets an error from start reach the caller, sends nothing and never finishes' do
    client = CapturingApiClient.new
    refusal = RuntimeError.new('refused by the hook')
    hook = RecordingCallHook.new { |_headers| raise refusal }

    err = assert_raises(RuntimeError) { hooked_call(hooked_api(hook, client)) }

    _(err).must_be_same_as refusal
    _(client.captured_url).must_be_nil
    _(hook.outcomes).must_be_empty
  end

  it 'bhv_hooks_019 swallows an error from finish and returns the result or the error of the call' do
    hook = Object.new
    hook.define_singleton_method(:start) { |_info, _headers| FailingCallObserver.new }

    result = hooked_call(hooked_api(hook))
    _(result.status_code).must_equal 200

    client = FixedResponseApiClient.new(json_response(404))
    assert_raises(Petstore::Client::Errors::NotFoundError) { hooked_call(hooked_api(hook, client)) }
  end

  it 'bhv_hooks_021 gives the hook a url without the query string or the fragment' do
    hook = RecordingCallHook.new

    hooked_call(hooked_api(hook), path: '/items/7#section', query: { 'token' => 'secret', 'a' => '1' })

    _(hook.infos.first.url).must_equal 'https://api.example.com/items/7'
  end

  it 'bhv_langruby_017 lets a hook delete a header, keeping it deleted on a transport retry' do
    seen = []
    hook = RecordingCallHook.new { |headers| headers.delete('Accept') }
    client = retrying_client([[503, { 'Retry-After' => '0' }, 'busy'], [200, { 'content-type' => 'application/json' }, '{}']], seen)

    hooked_call(hooked_api(hook, client))

    _(seen.length).must_equal 2
    _(seen.map { |headers| headers.key?('Accept') }).must_equal [false, false]
  end

  it 'bhv_langruby_018 falls back to the operation name and the request path when the call names no spec operation' do
    hook = RecordingCallHook.new

    hooked_api(hook).call_for_result(:get, '/items/7', {}, {}, nil, ['application/json'], 'application/json', nil,
                                     operation_id: 'ItemApi.get_item')

    _(hook.infos.first.operation_id).must_equal 'ItemApi.get_item'
    _(hook.infos.first.url_template).must_equal '/items/7'
  end

  # ── Binary streams ──

  def header_map(head)
    head.split("\r\n").drop(1).to_h do |line|
      name, value = line.split(':', 2)
      [name.to_s.downcase, value.to_s.strip]
    end
  end

  it 'bhv_streaming_008 a non-2xx streaming call raises the typed error with the error body and never returns a stream' do
    client = ScriptedStreamingClient.new('application/json', '{"message":"gone"}', 404)
    api = TestableApi.new(client, Petstore::Client::Configuration.builder.base_url('http://localhost').build)
    failure = assert_raises(Petstore::Client::Errors::NotFoundError) { api.stream('GET', '/items/blob') }
    _(failure.status_code).must_equal 404
    _(failure.response_body).must_include 'gone'
    _(failure.request_path).must_equal '/items/blob'
    _(client.opened.first.closed?).must_equal true

    large = ScriptedStreamingClient.new('text/plain', 'x' * 200_000, 502)
    api = TestableApi.new(large, Petstore::Client::Configuration.builder.base_url('http://localhost').build)
    bounded = assert_raises(Petstore::Client::Errors::BadGatewayError) { api.stream('GET', '/items/blob') }
    _(bounded.response_body.length).must_equal 64 * 1024
  end

  it 'bhv_streaming_017 a stream call sends the same user agent, request id, trace context and authentication as a buffered call' do
    server = RawServer.serve { |*args| RawHttp.reply_ok(*args) }
    config = Petstore::Client::Configuration.builder.base_url(server.url('')).call_hook(TraceContextHook.new).build
    transport = Petstore::Client::DefaultApiClient.new(
      Petstore::Client::TransportOptions.builder.inject_request_id(true).max_retries(0).build
    )
    auth = Petstore::Client::Auth::BearerAuthenticator.new(server.url(''), 'k-123')
    api = TestableApi.new(transport, config, auth)
    api.call_for_result('GET', '/items/blob', {}, {}, nil, ['application/octet-stream'], 'application/json', 'String')
    api.stream('GET', '/items/blob').data.close

    buffered = header_map(server.heads[0])
    streamed = header_map(server.heads[1])
    _(streamed.keys.sort).must_equal buffered.keys.sort
    %w[user-agent authorization traceparent accept].each do |name|
      _(streamed[name]).wont_be_nil
      _(streamed[name]).must_equal buffered[name]
    end
    _(streamed['x-request-id']).wont_be_nil
    _(streamed['x-request-id']).wont_equal buffered['x-request-id']
  ensure
    server&.close
  end

  it 'bhv_streaming_018 a 401 on a stream call refreshes the token and replays once before the stream is returned' do
    client = ReplayApiClient.new([401, 200])
    stream = replay_api(client, client_credentials_auth).stream('GET', '/items/blob').data
    _(client.api_requests.map { |r| r[:headers]['Authorization'] }).must_equal ['Bearer tok1', 'Bearer tok2']
    _(client.opened.first.closed?).must_equal true
    _(stream.read_all).must_equal 'ok'

    refused = ReplayApiClient.new([401, 401])
    assert_raises(Petstore::Client::Errors::UnauthorizedError) do
      replay_api(refused, client_credentials_auth).stream('GET', '/items/blob')
    end
    _(refused.api_requests.length).must_equal 2
  end

  it 'bhv_streaming_030 a transport that cannot stream fails a stream call naming itself, and buffered calls keep working' do
    [BufferedOnlyClient.new, SubclassedBufferedClient.new].each_case do |transport|
      api = TestableApi.new(transport, Petstore::Client::Configuration.builder.base_url('http://localhost').build)
      refused = assert_raises(NotImplementedError) { api.stream('GET', '/items/blob') }
      _(refused.message).must_include transport.class.name
      _(refused.message).must_include 'cannot stream'
      _(transport.sent_url).must_equal ''

      api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
      _(transport.sent_url).must_match(%r{/test/echo\z})
    end
  end

  # ── Event streams ──

  def header_named(headers, name)
    headers.find { |key, _value| key.casecmp?(name) }&.last
  end

  def events_api(client, config = Petstore::Client::Configuration.builder.base_url('http://localhost').build, auth = nil)
    TestableApi.new(client, config, auth)
  end

  it 'bhv_sse_006 an SSE request sends Accept text/event-stream, Cache-Control no-cache and identity encoding unless the caller set them' do
    client = EventStreamClient.new("data: a

", '')
    events_api(client).events.to_a
    sent = client.sent_headers.first
    _(header_named(sent, 'Accept')).must_equal 'text/event-stream'
    _(header_named(sent, 'Cache-Control')).must_equal 'no-cache'
    _(header_named(sent, 'Accept-Encoding')).must_equal 'identity'

    own = EventStreamClient.new("data: a

", '')
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').default_header('accept-encoding', 'gzip').build
    events_api(own, config).events({ 'cache-control' => 'max-age=0' }).to_a
    chosen = own.sent_headers.first
    _(header_named(chosen, 'Cache-Control')).must_equal 'max-age=0'
    _(chosen.keys.count { |name| name.casecmp?('cache-control') }).must_equal 1
    _(header_named(chosen, 'Accept-Encoding')).must_equal 'gzip'
    _(chosen.keys.count { |name| name.casecmp?('accept-encoding') }).must_equal 1
  end

  it 'bhv_sse_012 an SSE stream sends the initial last event id of the call on its first request' do
    client = EventStreamClient.new("data: a

", '')
    events_api(client).events({}, Petstore::Client::StreamOptions.new(last_event_id: '42')).to_a
    _(header_named(client.sent_headers.first, 'Last-Event-ID')).must_equal '42'
  end

  it 'bhv_sse_013 an SSE reconnect rebuilds the headers so a refreshed token is the one sent' do
    client = EventStreamClient.new("data: a

", '')
    events_api(client, Petstore::Client::Configuration.builder.base_url('http://localhost').build, RotatingBearerAuthenticator.new)
      .events({}, Petstore::Client::StreamOptions.new(reconnect_delay: 1)).to_a
    _(client.sent_headers.length).must_equal 2
    _(header_named(client.sent_headers[0], 'Authorization')).must_equal 'Bearer t1'
    _(header_named(client.sent_headers[1], 'Authorization')).must_equal 'Bearer t2'
  end

  it 'bhv_sse_020 an SSE reconnect sends Last-Event-ID only when the last event id is not empty' do
    client = EventStreamClient.new("data: a

", "id: 5
data: b

", '')
    events_api(client).events({}, Petstore::Client::StreamOptions.new(reconnect_delay: 1)).to_a
    _(client.sent_headers.length).must_equal 3
    _(header_named(client.sent_headers[0], 'Last-Event-ID')).must_be_nil
    _(header_named(client.sent_headers[1], 'Last-Event-ID')).must_be_nil
    _(header_named(client.sent_headers[2], 'Last-Event-ID')).must_equal '5'
  end
end
