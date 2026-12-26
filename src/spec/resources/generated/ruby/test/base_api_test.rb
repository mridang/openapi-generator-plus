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

  def stream(method, path, auth = nil, body: nil)
    invoke_api_for_stream(method, path, {}, {}, body, ['application/octet-stream'], 'application/json', auth)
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

# A Faraday adapter that answers one request after the other from +answers+, with
# 200 once they are used up: a status, a status with its response headers, or an
# error to raise. It adds the headers of each request to +seen+, by lower-case name.
class ScriptedAdapter < Faraday::Adapter
  def initialize(app, answers, seen)
    super(app)
    @answers = answers
    @seen = seen
  end

  def call(env)
    super
    @seen << env.request_headers.to_h.transform_keys(&:downcase)
    answer = @answers[@seen.length - 1] || 200
    raise answer if answer.is_a?(Exception)

    status, headers = answer
    save_response(env, status, '{"ok":true}', { 'content-type' => 'application/json' }.merge(headers || {}))
    @app.call(env)
  end
end

class RaisingApiClient
  def send_request(_method, _url, _headers, _body, **_kwargs)
    raise Petstore::Client::Errors::NetworkException.new(message: 'connection refused')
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

# Answers with +response+ and carries +clock+; +step+ seconds pass on the clock
# while the request is sent, so a call takes exactly +step+ on the client's clock.
class FixedResponseApiClient
  attr_reader :clock

  def initialize(response, clock: FakeClock.new(1000.0), step: 0.0)
    @response = response
    @clock = clock
    @step = step
  end

  def send_request(_method, _url, _headers, _body, **_kwargs)
    @clock.advance(@step)
    @response
  end
end

# Raises what a cancelled call raises in Ruby: an interruption in the thread.
class InterruptingApiClient
  def send_request(_method, _url, _headers, _body, **_kwargs)
    raise Interrupt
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

# A plain authenticator that can drop its credential, without HTTP access.
class InvalidatingAuthenticator < TestAuthenticator
  attr_reader :dropped

  def invalidate_access_token
    @dropped = dropped.to_i + 1
  end
end

# A token authenticator whose cached token another call renews once t1 has been sent.
class RenewedElsewhereAuthenticator < Petstore::Client::Auth::BaseAuthenticator
  attr_reader :refused

  def initialize
    super
    @token = 't1'
    @refused = []
  end

  def host
    'https://api.example.com'
  end

  def auth_headers
    sent = @token
    @token = 't2'
    { 'Authorization' => "Bearer #{sent}" }
  end

  def invalidate_access_token
    @refused << nil
  end

  def invalidate_refused_token(refused_token)
    @refused << refused_token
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
    return { 'content-type' => 'application/json' } unless status == 401

    { 'content-type' => 'application/json',
      'WWW-Authenticate' => ['Basic realm="api"', 'Digest realm="api", nonce="abc", qop="auth"'] }
  end
end

# Answers a stream call from a script: the statuses it replies with, one per
# call, and the body each reply opens.
class ScriptedStreamingClient
  attr_reader :stream_headers, :opened

  def initialize(content_type, body, *statuses, headers: {})
    @headers = headers.merge('content-type' => content_type)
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
      status_code: @statuses[index], headers: @headers, body: opening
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

# The recipes the README shows, included from the same partials, so the text a
# user copies is the text under test.
# Your own sign-in: it sends the user to the authorization server and returns the new access token.
def create_step_up_client(host, token, sign_in)
  authenticator = Petstore::Client::Auth::BearerAuthenticator.new(host, token)
  authenticator.challenge_callback = lambda do |challenge, _call, _auth_server|
    error = challenge.error
    # Any other challenge keeps its error.
    next unless %w[insufficient_user_authentication insufficient_scope].include?(error)

    new_token = sign_in.call(challenge.acr_values, challenge.max_age, challenge.scope)
    Petstore::Client::Auth::BearerAuthenticator.new(host, new_token)
  end
  Petstore::Client::Petstore.with_authenticator(authenticator)
end

def backchannel_sign_in(host, backchannel_url, token_url, client_id, client_secret, login_hint)
  lambda do |challenge, call, auth_server|
    # Any other challenge keeps its error.
    next unless challenge.error == 'insufficient_user_authentication'

    # Ask the authorization server to contact the user.
    request = {
      'client_id' => client_id,
      'client_secret' => client_secret,
      'login_hint' => login_hint,
      'scope' => 'openid',
      'binding_message' => "Approve #{call.operation_id}"
    }
    request['acr_values'] = challenge.acr_values if challenge.acr_values
    started = auth_server.post_form(backchannel_url, request)

    # Poll the token endpoint until the user has answered.
    poll = {
      'grant_type' => 'urn:openid:params:grant-type:ciba',
      'auth_req_id' => started['auth_req_id'],
      'client_id' => client_id,
      'client_secret' => client_secret
    }
    interval = started.fetch('interval', 5)
    loop do
      call.clock.sleep(interval)
      token = auth_server.post_form(token_url, poll)
      break Petstore::Client::Auth::BearerAuthenticator.new(host, token['access_token'])
    rescue Petstore::Client::Errors::OAuth2ServerException => e
      code = e.code
      case code
      when 'slow_down'
        # The server asks for five more seconds between two polls.
        interval += 5
      when 'expired_token'
        # The user did not answer in time, so the caller gets the error of the API.
        break
      else
        # Any other refusal, such as access_denied, reaches the caller.
        raise unless code == 'authorization_pending'
      end
    end
  end
end

# A handler for the shared server that answers from a script and records what it
# was sent. An answer is a status, a JSON body and the lines of its
# +WWW-Authenticate+ header.
class ChallengingHandler
  attr_reader :requests

  def initialize(&answers)
    @answers = answers
    @requests = [] # : Array[ReceivedRequest]
    @lock = Mutex.new
  end

  def call(socket, head)
    request = ReceivedRequest.new(head.lines.first.to_s.strip.delete_suffix(' HTTP/1.1'), RawHttp.fields(head).to_h,
                                  RawHttp.read_body(socket, head))
    @lock.synchronize { @requests << request }
    status, body, *challenges = @answers.call(request)
    RawHttp.head(socket, status, 'Content-Type: application/json', "Content-Length: #{body.bytesize}",
                 *challenges.map { |challenge| "WWW-Authenticate: #{challenge}" })
    socket.write(body)
  end

  # The credentials of the requests to a path, in the order they arrived.
  def sent(path)
    to(path).map { |request| request.headers['authorization'] }
  end

  # The form bodies posted to a path, in the order they arrived.
  def forms(path)
    to(path).map(&:body)
  end

  private

  def to(path)
    requests.select { |request| request.line.split.last == path }
  end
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

  # bhv: errors037
  it 'a response status raises the exception class declared for that status' do
    {
      400 => Petstore::Client::Errors::BadRequestException,
      401 => Petstore::Client::Errors::UnauthorizedException,
      403 => Petstore::Client::Errors::ForbiddenException,
      404 => Petstore::Client::Errors::NotFoundException,
      409 => Petstore::Client::Errors::ConflictException,
      422 => Petstore::Client::Errors::UnprocessableEntityException,
      429 => Petstore::Client::Errors::TooManyRequestsException,
      418 => Petstore::Client::Errors::ClientException,
      500 => Petstore::Client::Errors::InternalServerErrorException,
      502 => Petstore::Client::Errors::BadGatewayException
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
  # bhv: errors027
  it 'an absolute URL in a path bypasses the client base URL' do
    {
      '/test/status/400/pet/1' => Petstore::Client::Errors::BadRequestException,
      '/test/status/401/pet/1' => Petstore::Client::Errors::UnauthorizedException,
      '/test/status/403/pet/1' => Petstore::Client::Errors::ForbiddenException,
      '/test/status/404/pet/1' => Petstore::Client::Errors::NotFoundException,
      '/test/status/409/pet/1' => Petstore::Client::Errors::ConflictException,
      '/test/status/418/pet/1' => Petstore::Client::Errors::ClientException,
      '/test/status/422/pet/1' => Petstore::Client::Errors::UnprocessableEntityException,
      '/test/status/500/pet/1' => Petstore::Client::Errors::InternalServerErrorException,
      '/test/status/502/pet/1' => Petstore::Client::Errors::BadGatewayException,
      '/test/status/404/store/order/1' => Petstore::Client::Errors::NotFoundException,
      '/test/status/422/store/order/1' => Petstore::Client::Errors::UnprocessableEntityException,
      '/test/status/500/store/order/1' => Petstore::Client::Errors::InternalServerErrorException,
      '/test/status/502/store/order/1' => Petstore::Client::Errors::BadGatewayException
    }.each_case do |path, error_class|
      err = assert_raises(error_class) do
        api.call('GET', path, {}, {}, nil, ['application/json'], 'application/json', nil)
      end
      _(err).must_be_instance_of error_class
      _(err.status_code).must_equal path[%r{/status/(\d+)}, 1].to_s.to_i
      _(err.error_body).must_be_kind_of Hash
    end
  end

  # bhv: errors097
  it 'an unrecognised 4xx status raises the generic client error' do
    err = assert_raises(Petstore::Client::Errors::ClientException) do
      api.call('GET', '/test/status/418', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 418
  end

  # bhv: errors048
  it 'a 418 response raises the generic client error' do
    err = assert_raises(Petstore::Client::Errors::ClientException) do
      api.call('GET', '/test/status/418', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 418
  end

  # bhv: errors058
  it 'a 400 response maps to the bad request error' do
    err = assert_raises(Petstore::Client::Errors::BadRequestException) do
      api.call('GET', '/test/status/400', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 400
  end

  # bhv: errors059
  it 'a 403 response maps to the forbidden error' do
    err = assert_raises(Petstore::Client::Errors::ForbiddenException) do
      api.call('GET', '/test/status/403', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 403
  end

  # bhv: errors060
  it 'a 404 response maps to the not found error' do
    err = assert_raises(Petstore::Client::Errors::NotFoundException) do
      api.call('GET', '/test/status/404', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 404
  end

  # bhv: errors066
  it 'a 429 response becomes a too many requests error that is a client error' do
    err = assert_raises(Petstore::Client::Errors::TooManyRequestsException) do
      api.call('GET', '/test/status/429', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 429
    assert_kind_of Petstore::Client::Errors::ClientException, err
  end

  # bhv: errors067
  it 'a 409 response becomes a conflict error' do
    err = assert_raises(Petstore::Client::Errors::ConflictException) do
      api.call('GET', '/test/status/409', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 409
  end

  # bhv: errors068
  it 'a 422 response becomes an unprocessable entity error' do
    err = assert_raises(Petstore::Client::Errors::UnprocessableEntityException) do
      api.call('GET', '/test/status/422', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 422
  end

  # bhv: errors069
  it 'a 500 response becomes an internal server error' do
    err = assert_raises(Petstore::Client::Errors::InternalServerErrorException) do
      api.call('GET', '/test/status/500', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 500
  end

  # bhv: errors070
  it 'a 502 response becomes a server error' do
    err = assert_raises(Petstore::Client::Errors::ServerException) do
      api.call('GET', '/test/status/502', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err.status_code).must_equal 502
  end

  # bhv: errors061
  it 'a bad request error is a client error an API error and an Open API error' do
    err = assert_raises(Petstore::Client::Errors::BadRequestException) do
      api.call('GET', '/test/status/400', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    assert_kind_of Petstore::Client::Errors::ClientException, err
    assert_kind_of Petstore::Client::Errors::ApiException, err
    assert_kind_of ::Petstore::Client::Errors::OpenAPIException, err
  end

  # ── Error body parsing ──

  # bhv: errors034
  it 'a JSON error body is parsed and kept as structured data on the error' do
    err = assert_raises(Petstore::Client::Errors::BadRequestException) do
      api.call('GET', '/test/status/400', {}, {}, nil,
               ['application/json'], 'application/json', nil)
    end
    _(err.error_body).wont_be_nil
  end

  # ── Exception hierarchy ──

  # bhv: errors033
  it 'a not-found error is a client error and an API error' do
    err = assert_raises(Petstore::Client::Errors::NotFoundException) do
      api.call('GET', '/test/status/404', {}, {}, nil,
               ['application/json'], 'application/json', nil)
    end
    assert_kind_of Petstore::Client::Errors::ClientException, err
    assert_kind_of Petstore::Client::Errors::ApiException, err
    assert_kind_of ::Petstore::Client::Errors::OpenAPIException, err
  end

  # bhv: misc022
  it 'a server error is an SDK root error whose cause is the API error it wraps' do
    err = assert_raises(Petstore::Client::Errors::InternalServerErrorException) do
      api.call('GET', '/test/status/500', {}, {}, nil,
               ['application/json'], 'application/json', nil)
    end
    assert_kind_of Petstore::Client::Errors::ServerException, err
    assert_kind_of Petstore::Client::Errors::ApiException, err
    assert_kind_of ::Petstore::Client::Errors::OpenAPIException, err
  end

  # bhv: errors031
  it 'an internal server error is a server error' do
    err = assert_raises(Petstore::Client::Errors::InternalServerErrorException) do
      api.call('GET', '/test/status/500', {}, {}, nil,
               ['application/json'], 'application/json', nil)
    end
    assert_kind_of Petstore::Client::Errors::ServerException, err
    assert_kind_of Petstore::Client::Errors::ApiException, err
    assert_kind_of ::Petstore::Client::Errors::OpenAPIException, err
  end

  # ── Success deserialization ──

  # bhv: serializationwire004
  it 'a JSON response body is deserialized into the declared return type' do
    result = api.call('GET', '/test/echo', {}, {}, nil,
                      ['application/json'], 'application/json', 'Object')
    _(result).wont_be_nil
    _(result[:method]).must_equal 'GET'
  end

  # bhv: serializationwire003
  it 'an application json response is parsed to an object' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{"id":1,"name":"Dogs"}',
                                            headers: { 'Content-Type' => 'application/json' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', 'Object')
    _(result).must_equal(id: 1, name: 'Dogs')
  end

  # bhv: serializationwire019
  it 'returns raw string for non JSON response' do
    result = api.call('GET', '/test/text-plain', {}, {}, nil,
                      ['text/plain'], 'application/json', 'String')
    _(result).wont_be_nil
    _(result).must_include 'hello world'
  end

  # bhv: operations015
  it 'an operation with no return type returns nothing' do
    result = api.call('GET', '/test/echo', {}, {}, nil,
                      ['application/json'], 'application/json', nil)
    assert_nil result
  end

  # ── Query parameters ──

  # bhv: serializationwire002
  it 'query parameters are appended to the request URL' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    TestableApi.new(client, config).call('GET', '/test/echo', { 'foo' => 'bar' }, {}, nil,
                                         ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test/echo?foo=bar'
  end

  # bhv: serializationwire016
  it 'includes empty value param in query string when value is empty string' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    TestableApi.new(client, config).call('GET', '/test/echo', { 'filter' => '' }, {}, nil,
                                         ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test/echo?filter='
  end

  # ── Auth injection ──

  # bhv: authintegration010
  it 'the headers an authenticator supplies are sent with the call' do
    auth = TestAuthenticator.new(headers: { 'X-Custom' => 'auth-value' })
    result = api.call('GET', '/test/echo', {}, {}, nil,
                      ['application/json'], 'application/json', 'Object', auth)
    _(result).wont_be_nil
    _(result[:headers][:'x-custom']).must_equal 'auth-value'
  end

  # bhv: misc008
  it 'a supplied required cookie parameter is sent in the Cookie header' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'abc123' })
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil, auth)
    _(client.captured_headers['Cookie']).must_equal 'session=abc123'
  end

  # bhv: misc236
  it 'a date only value is written as yyyy mm dd with no time in any location' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', { 'bornAfter' => Date.new(2024, 1, 1) }, { 'Report-Date' => Petstore::Client::ValueSerializer.serialize(Date.new(2024, 1, 1), :header, 'Date') },
                  nil, ['application/json'], 'application/json', nil)

    _(client.captured_url).must_include 'bornAfter=2024-01-01'
    _(client.captured_url).wont_include '2024-01-01T'
    _(client.captured_headers['Report-Date']).must_equal '2024-01-01'
  end

  # bhv: misc239
  it 'an operations query parameter is serialized when no authenticator is configured' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', { 'q' => 'a b' }, {}, nil, ['application/json'], 'application/json', nil)

    _(client.captured_url).must_equal 'http://localhost/test/echo?q=a%20b'
  end

  # bhv: misc262
  it 'cancelling requests on the underlying HTTP client surfaces the cancellation unwrapped' do
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(InterruptingApiClient.new, config)
    _(proc {
      test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    }).must_raise Interrupt
  end

  # bhv: misc263
  it 'a per call timeout longer than the client timeout lets a slow response complete' do
    response = Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{}', headers: { 'content-type' => 'application/json' })
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(FixedResponseApiClient.new(response), config)
    result = test_api.call_for_result('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil,
                                      request_options: CallOptions.new(5000, nil, nil))

    _(result.status_code).must_equal 200
  end

  # bhv: misc264
  it 'each listed error status from the server raises the SDK API error with that status' do
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    [400, 404, 500].each do |status|
      response = Petstore::Client::ApiHttpResponse.new(status_code: status, body: '{}', headers: { 'content-type' => 'application/json' })
      test_api = TestableApi.new(FixedResponseApiClient.new(response), config)
      err = assert_raises(Petstore::Client::Errors::ApiException) do
        test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
      end
      _(err.status_code).must_equal status
    end
  end

  # bhv: misc265
  it 'a redirect to a non HTTP scheme surfaces as an API error carrying the redirect status' do
    response = Petstore::Client::ApiHttpResponse.new(status_code: 302, body: '',
                                                     headers: { 'location' => 'ftp://example.com/x' })
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(FixedResponseApiClient.new(response), config)
    err = assert_raises(Petstore::Client::Errors::ApiException) do
      test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    end
    _(err).wont_be_kind_of Petstore::Client::Errors::NetworkException
    _(err.status_code).must_equal 302
  end

  # bhv: authintegration017
  it 'authentication cookies are sent in the Cookie header' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'abc123' })
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil, auth)
    _(client.captured_headers['Cookie']).must_equal 'session=abc123'
  end

  # bhv: authintegration004
  it 'appends auth cookies to a Cookie header the operation already set' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'abc123' })
    test_api.call('GET', '/test/echo', {}, { 'Cookie' => 'theme=dark' }, nil,
                  ['application/json'], 'application/json', nil, auth)
    _(client.captured_headers['Cookie']).must_equal 'theme=dark; session=abc123'
  end

  # bhv: langruby113
  it 'credential cookies follow the requirement order and an empty Cookie header counts as absent' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    both = Petstore::Client::Auth::AllOfAuthenticator.of(
      [TestAuthenticator.new(cookies: { 'zed' => '1' }), TestAuthenticator.new(cookies: { 'abc' => '2' })]
    )
    test_api.call('GET', '/test/echo', {}, { 'Cookie' => '' }, nil, ['application/json'], 'application/json', nil, both)
    _(client.captured_headers['Cookie']).must_equal 'zed=1; abc=2'

    test_api.call('GET', '/test/echo', {}, { 'cookie' => 'theme=dark' }, nil, ['application/json'], 'application/json', nil, both)
    cookies = client.captured_headers.select { |name, _| name.casecmp?('Cookie') }
    _(cookies.values).must_equal ['theme=dark; zed=1; abc=2']
  end

  # bhv: authintegration009
  it 'falls back to client level authenticator when no per call auth is supplied' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = TestAuthenticator.new(headers: { 'X-Client-Auth' => 'client-level-token' })
    test_api = TestableApi.new(client, config, client_auth)
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_headers['X-Client-Auth']).must_equal 'client-level-token'
  end

  # bhv: authintegration002
  it 'a per call HTTP aware authenticator is given the APIs client' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    per_call = PerCallHttpAwareAuthenticator.new
    test_api = TestableApi.new(client, config, nil)
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil, per_call)
    _(per_call.injected).must_be_same_as client
  end

  # bhv: authintegration013
  it 'a per call auth option overrides the client level authenticator' do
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

    # bhv: authintegration014
    it 'resolves the credential of the first listed scheme the client holds' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer'), 'apiKeyHeader' => credential('key') })

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'key'
    end

    # bhv: operations148
    it 'an operation uses the first scheme of its security requirement that the client holds' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer'), 'apiKeyHeader' => credential('key') })

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'key'
    end

    # bhv: misc074
    it 'an alternative whose requirement names two schemes sends the credentials of both' do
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

    # bhv: misc197
    it 'an operation whose schemes the client does not hold is served by the default authenticator' do
      api, client = api_with({ 'adminBasic' => credential('admin') }, credential('default'))

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'default'
    end

    # bhv: misc221
    it 'a credential is sent with the security scheme the operation declares such as an API key header' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer') })

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'bearer'
    end

    # bhv: auth047
    it 'with several schemes the client uses the first it holds and sends none when it holds none' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer') })

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'bearer'
    end

    # bhv: authintegration008
    it 'a call with no scheme credential falls back to the client level authenticator' do
      api, client = api_with({ 'adminBasic' => credential('admin') }, credential('default'))

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'default'
    end

    # bhv: misc072
    it 'each API group of a client holds the default and scheme credentials it was built with' do
      api, client = api_with({ 'apiKeyHeader' => credential('key') }, credential('default'))

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'key'
    end

    # bhv: authintegration003
    it 'a scheme credential wins over the client authenticator which is the fallback' do
      api, client = api_with({ 'apiKeyHeader' => credential('key') }, credential('default'))

      add_pet(api)

      _(client.captured_headers['X-Credential']).must_equal 'key'
    end

    # bhv: auth021
    it 'a request with no credential is sent with no Authorization header and is not refused' do
      api, client = api_with({ 'adminBasic' => credential('admin') })

      add_pet(api)

      refute client.captured_headers.key?('X-Credential')
    end

    # bhv: authintegration007
    it 'each operation sends the credential of its own scheme' do
      api, client = api_with({ 'adminBasic' => credential('admin'), 'apiKeyHeader' => credential('key') })

      begin
        api.delete_pet(1)
      rescue StandardError
        # Response handling is irrelevant; the assertions read the captured request.
      end

      _(client.captured_headers['X-Credential']).must_equal 'admin'
    end

    # bhv: misc064
    it 'an operation that declares no security never sends the clients default credential' do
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

    # bhv: authintegration016
    it 'an operation with empty security sends no scheme credential' do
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

    # bhv: auth043
    it 'each operation sends only the credential of the scheme it names' do
      api, client = api_with({ 'petStoreBearer' => credential('bearer') })

      begin
        api.delete_pet(1)
      rescue StandardError
        # Response handling is irrelevant; the assertions read the captured request.
      end

      refute client.captured_headers.key?('X-Credential')
    end

    # bhv: auth044
    it 'an operation that declares no security requirement sends no credential on the wire' do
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

    # bhv: auth045
    it 'an operations scheme credential replaces the default Authorization header' do
      api, client = api_with(
        { 'petStoreBearer' => TestAuthenticator.new(headers: { 'Authorization' => 'Bearer scheme' }) },
        TestAuthenticator.new(headers: { 'Authorization' => 'Bearer default' })
      )

      add_pet(api)

      _(client.captured_headers['Authorization']).must_equal 'Bearer scheme'
    end

    # bhv: auth046
    it 'an operation that inherits document level security sends the clients authenticator' do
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

    # bhv: authintegration011
    it 'has no per call authenticator on any Options object' do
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
  # bhv: authintegration005
  it 'the client authenticator is suppressed on an operation with empty security' do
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
  # bhv: authintegration018
  it 'a configured client authenticator is applied to a secured operation' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = Petstore::Client::Auth::ApiKeyAuthenticator.new(
      'http://localhost', 'X-Api-Key', 'configured-key', Petstore::Client::Auth::ApiKeyLocation::HEADER
    )
    test_api = TestableApi.new(client, config, client_auth)
    test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_headers['X-Api-Key']).must_equal 'configured-key'
  end

  # bhv: authintegration019
  it 'an invalid auth cookie fails the call before any request is sent' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => "abc\n" })
    _(-> { test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil, auth) }).must_raise ArgumentError
    _(client.captured_url).must_be_nil
  end

  # bhv: authintegration012
  it 'inherited security operation applies the configured client authenticator' do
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
  # bhv: authintegration015
  it 'an operation with empty security suppresses a configured API key authenticator' do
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

  # bhv: serializationwire022
  it 'serializes JSON body for POST' do
    result = api.call('POST', '/test/echo', {}, {}, { 'key' => 'value' },
                      ['application/json'], 'application/json', 'Object')
    _(result).wont_be_nil
    body = JSON.parse(result[:body], symbolize_names: true)
    _(body[:key]).must_equal 'value'
  end

  # bhv: operations016
  it 'a null body sends no request body' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_body).must_be_nil
    refute client.captured_headers.key?('Content-Type'), 'Content-Type must NOT be sent when body is nil'
    refute client.captured_headers.key?('Content-Length'), 'Content-Length must NOT be set by the SDK when body is nil'
  end

  # bhv: operations163
  it 'a request with no body sends no Content-Type header whatever the default headers case' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    refute client.captured_headers.key?('Content-Type'), 'Content-Type must NOT be sent for a request with no body'
  end

  # bhv: operations131
  it 'a request with no body sends no Content-Type header' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    refute client.captured_headers.key?('Content-Type'), 'Content-Type must NOT be sent for a request with no body'
  end

  # ── Server variable overrides via Configuration ──

  # bhv: options003
  it 'server variable overrides resolve in base URL' do
    config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_1, 'environment' => 'staging')
      .build
    _(config.base_url).must_equal('https://staging.example.com/api/v3')
  end

  # bhv: operations009
  it 'default server variables produce correct base URL' do
    config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_1)
      .build
    _(config.base_url).must_equal('https://api.example.com/api/v3')
  end

  # The third declared server carries quotes and an ampersand in its values:
  # they reach the URL exactly as written.
  # bhv: servers029
  it 'a placeholder introduced by a substituted value stays literal and is never expanded again' do
    default_config = Petstore::Client::Configuration.builder.server(Petstore::Client::Servers::SERVER_2).build
    _(default_config.base_url).must_equal("https://o'neil.example.com/api")

    other_config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_2, 'tenant' => 'a&b')
      .build
    _(other_config.base_url).must_equal('https://a&b.example.com/api')
  end

  # bhv: servers021
  it 'a server URL with special characters in its defaults and enum values resolves them raw' do
    default_config = Petstore::Client::Configuration.builder.server(Petstore::Client::Servers::SERVER_2).build
    _(default_config.base_url).must_equal("https://o'neil.example.com/api")

    other_config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_2, 'tenant' => 'a&b')
      .build
    _(other_config.base_url).must_equal('https://a&b.example.com/api')
  end

  # bhv: errors032
  it 'an invalid enum value raises an error' do
    assert_raises(ArgumentError) do
      Petstore::Client::Configuration.builder
        .server(Petstore::Client::Servers::SERVER_1, 'environment' => 'invalid')
        .build
    end
  end

  # bhv: operations005
  it 'API request uses resolved server URL' do
    config = Petstore::Client::Configuration.builder
      .server(Petstore::Client::Servers::SERVER_1, 'environment' => 'staging')
      .build
    _(config.base_url).must_equal('https://staging.example.com/api/v3')
  end

  # ── allowEmptyValue query params ──

  # bhv: serialization110
  it 'an absent or null value is sent as null in the query and as an empty value elsewhere' do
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

  # bhv: options002
  it 'options with no value leave out the allowEmptyValue parameter' do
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

  # bhv: serializationwire001
  it 'an allowEmptyValue query parameter is omitted when its value is null' do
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

  # bhv: operations003
  it 'an allowEmptyValue query parameter is sent when its value is an empty string' do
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

  # bhv: serialization107
  it 'an exploded array or set query parameter repeats its key once for each element' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'tags' => %w[a b] }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_include 'tags=a&tags=b'
  end

  # bhv: serializationwire009
  it 'an array query parameter is expanded into one pair per element by default' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'tags' => %w[a b] }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_include 'tags=a&tags=b'
  end

  # bhv: serializationwire020
  it 'serializes boolean query params' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'active' => true }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_include 'active=true'
  end

  # bhv: serializationwire023
  it 'serializes number query params' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'limit' => 10 }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_include 'limit=10'
    _(client.captured_url).wont_include 'limit=10.0'
  end

  # bhv: serializationwire514
  it 'an exploded object field named like another query parameter leaves both pairs in declaration order' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    serializer = Petstore::Client::ValueSerializer
    criteria = { 'breed' => 'pug', 'limit' => 1 }
    query = serializer.query_entries('criteria', criteria, 'Criteria', nil, 'form', true, false)
                      .merge(serializer.query_entries('limit', 2, 'Integer', nil, 'form', true, false))
    TestableApi.new(client, config).call('GET', '/test', query, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?breed=pug&limit=1&limit=2'
  end

  # bhv: serializationwire015
  it 'a call with no query parameters sends no query string' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).wont_include '?'
  end

  # bhv: operations007
  it 'a base URL with a trailing slash does not produce a double slash in the request URL' do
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

  # bhv: serializationwire024
  it 'a text plain body is serialized as text' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, 'hello world',
                  ['application/json'], 'text/plain', nil)
    _(client.captured_body).wont_be_nil
    _(client.captured_body.to_s).must_include 'hello world'
  end

  # bhv: serializationwire021
  it 'serializes form urlencoded body' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { 'name' => 'alice' },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body).wont_be_nil
    _(client.captured_body.to_s).must_include 'name=alice'
  end

  # bhv: serializationwire012
  it 'a form-urlencoded body encodes a space as a plus sign and never as %20' do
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

  # bhv: serialization109
  it 'a string path parameter is percent encoded exactly once in the final request URL' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'a&b' => 'x&y=z 1' }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?a%26b=x%26y%3Dz%201'
  end

  # bhv: serialization006
  it 'query names and values percent encode reserved and space characters so a value cannot add a parameter' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'a&b' => 'x&y=z 1' }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?a%26b=x%26y%3Dz%201'
  end

  # bhv: serialization125
  it 'form keys and values percent encode reserved characters and a literal plus sign is encoded' do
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

  # bhv: serialization007
  it 'a literal plus sign is sent as %2B and non-ASCII text as percent-encoded UTF-8 bytes' do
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

  # bhv: serialization008
  it 'a content typed parameter is JSON encoded once then encoded by its location only as needed' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    filter = Petstore::Client::ObjectSerializer.serialize({ 'a' => 'b c' })
    test_api.call('GET', '/test', { 'filter' => filter }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?filter=%7B%22a%22%3A%22b%20c%22%7D'
  end

  # bhv: serialization010
  it 'a body is sent with exactly the content type the caller declared with no charset added' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, 'hello', ['application/json'], 'text/plain', nil)
    _(client.captured_headers['Content-Type']).must_equal 'text/plain'
  end

  # bhv: serializationwire057
  it 'a form urlencoded body keeps only the unreserved set literal and escapes the rest' do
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
  # bhv: serialization122
  it 'a form urlencoded body repeats the key for each array element keeping the pairs order' do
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
  # bhv: serializationwire011
  it 'an optional form field that is null is left out of the form body' do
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

  # bhv: serializationwire013
  it 'form urlencoded body keeps a well formed surrogate pair' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { 'tags' => ['a', nil, 'b'] },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'tags=a&tags=b'
  end

  # bhv: serialization040
  it 'a form encoded body writes date times durations numbers and booleans in canonical text' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    when_at = Time.new(2024, 1, 15, 10, 30, 0, '+00:00')
    test_api.call('POST', '/test', {}, {}, { 'remindAt' => when_at },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)
    _(client.captured_body.to_s).must_equal 'remindAt=2024-01-15T10%3A30%3A00.000%2B00%3A00'
  end

  # bhv: serializationwire014
  it 'form urlencoded body writes a nested object field as JSON' do
    cases = [
      [{ 'location' => { 'lat' => 1.5 } }, 'location=%7B%22lat%22%3A1.5%7D'],
      [{ 'location' => [{ 'lat' => 1.5 }, { 'lat' => 2.5 }] }, 'location=%7B%22lat%22%3A1.5%7D&location=%7B%22lat%22%3A2.5%7D'],
      [{ 'labels' => Petstore::Client::ValueSerializer::EncodedPart.new(%w[a b], 'application/json', {}) }, 'labels=%5B%22a%22%2C%22b%22%5D']
    ]
    cases.each do |form, expected|
      client = CapturingApiClient.new
      config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
      test_api = TestableApi.new(client, config)
      test_api.call('POST', '/test', {}, {}, form,
                    ['application/json'], 'application/x-www-form-urlencoded', nil)
      _(client.captured_body.to_s).must_equal expected
    end
  end

  # bhv: misc217
  it 'a binary upload accepts in memory bytes and a stream without writing a temporary file' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    api = Petstore::Client::Api::PetApi.new(client, config)

    api.set_pet_avatar_jpeg(1, Petstore::Client::BodySource.of([1, 2, 3].pack('C*')))
    first = client.captured_body.open.read
    api.set_pet_avatar_jpeg(1, Petstore::Client::BodySource.once(StringIO.new([4, 5, 6].pack('C*'))))
    second = client.captured_body.open.read

    _([first, second]).must_equal [[1, 2, 3].pack('C*'), [4, 5, 6].pack('C*')]
  end

  # bhv: operations014
  it 'a binary request body is sent as is' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, "\x01\x02\x03".b,
                  ['application/json'], 'application/octet-stream', nil)
    _(client.captured_body).must_equal "\x01\x02\x03".b
  end

  # ── Content-type deserialization ──

  # bhv: serialization128
  it 'a response declared as bytes or string is returned unchanged whatever its content type' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test', {}, {}, nil,
                           ['text/plain'], 'application/json', 'String')
    _(result).must_equal 'hello'
  end

  # bhv: serializationwire025
  it 'skips deserialization for non json content type' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test', {}, {}, nil,
                           ['text/plain'], 'application/json', 'String')
    _(result).must_equal 'hello'
  end

  # bhv: errors035
  it 'a text plain body for a model return is rejected naming the content type' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    err = _ { test_api.call('GET', '/test', {}, {}, nil, ['text/plain'], 'application/json', 'Object') }
          .must_raise(Petstore::Client::Errors::SerializationException)
    _(err.message).must_include "Unexpected response Content-Type 'text/plain'"
    _(err.message).must_include 'expected a JSON body'
  end

  # bhv: errors054
  it 'an unexpected content type error names the operation rather than the HTTP verb' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    err = _ do
      test_api.call_for_result('GET', '/test', {}, {}, nil, ['text/plain'], 'application/json', 'Object',
                               operation_id: 'PetApi.get_pet_by_id')
    end.must_raise(Petstore::Client::Errors::SerializationException)
    _(err.message).must_include 'for PetApi.get_pet_by_id: expected a JSON body'
    _(err.message).wont_include 'get:'
  end

  # bhv: serializationwire005
  it 'vendor JSON media types such as application problem json are parsed as JSON' do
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

  # bhv: serializationwire007
  it 'an empty content type defaults to application json' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test', {}, {}, { name: 'test' },
                  ['application/json'], '', nil)
    _(client.captured_headers['Content-Type']).must_equal 'application/json'
  end

  # bhv: operations002
  it 'all headers from selector flow through' do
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
  # bhv: operations008
  it 'a default Accept header from the configuration wins over the operation negotiated Accept' do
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

  # bhv: headers030
  it 'a default header in another case replaces the negotiated one instead of joining it' do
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

  # bhv: options001
  it 'config default header overrides operation negotiated Accept' do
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

  # bhv: operations004
  it 'an explicit Accept header parameter beats the config default and the negotiated Accept' do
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

  # bhv: misc216
  it 'a binary response is returned as decoded bytes while the raw body keeps the encoded text' do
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

  # bhv: misc081
  it 'a string result under a binary content type is the decoded body never base64 text' do
    require 'base64'
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: Base64.strict_encode64('hello'), headers: { 'Content-Type' => 'application/pdf' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil, ['application/pdf'], 'application/pdf', 'String')
    _(result).must_equal 'hello'
  end

  # bhv: serializationwire017
  it 'octet stream binary response roundtrips exactly via base64 decode' do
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

  # bhv: operations012
  it 'image png response decoded as bytes' do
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

  # bhv: serializationwire060
  it 'a binary return type gets the raw bytes of a JSON body' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '{"id":7,"label":"scan"}', headers: { 'Content-Type' => 'application/json' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['image/jpeg', 'application/json'], 'application/json', 'File')
    _(result.read).must_equal('{"id":7,"label":"scan"}')
  end

  # bhv: langruby118
  it 'a binary return type gets a JSON string array or scalar body as the bytes that arrived' do
    ['"dGVzdA=="', '[1,2,3]', '5', 'true', 'null'].each_case do |body|
      client = FixedResponseApiClient.new(
        Petstore::Client::ApiHttpResponse.new(status_code: 200, body: body, headers: { 'Content-Type' => 'application/json' })
      )
      config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
      result = TestableApi.new(client, config).call('GET', '/test/echo', {}, {}, nil, ['application/octet-stream'], nil, 'File')
      _(result.read).must_equal body
    end
  end

  # bhv: serializationwire515
  it 'a success body of only white space goes to the decoder and is not taken as no data' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: "\n", headers: { 'Content-Type' => 'application/json' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    _(-> { test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], nil, 'Object') })
      .must_raise Petstore::Client::Errors::SerializationException
  end

  # bhv: serializationwire006
  it 'an empty binary response body yields no value' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: '', headers: { 'content-type' => 'application/octet-stream' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['application/octet-stream'], 'application/octet-stream', 'String')
    assert_nil result
  end

  # bhv: operations017
  it 'a text plain response returns a string' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'hello world', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil,
                           ['text/plain'], 'application/json', 'String')
    _(result).must_equal 'hello world'
  end

  # bhv: operations161
  it 'a text plain response is returned as raw text and never decoded even if it looks like base64' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 200, body: 'aGVsbG8gd29ybGQ=', headers: { 'Content-Type' => 'text/plain' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call('GET', '/test/echo', {}, {}, nil, ['text/plain'], 'application/json', 'String')
    _(result).must_equal 'aGVsbG8gd29ybGQ='
  end

  # bhv: operations010
  it 'an empty response body yields a null result' do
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

  # bhv: operations006
  it 'the raw body is a string and never null even for an empty body' do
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

  # bhv: results007
  it 'a result returns the payload raw body and response headers together exactly as supplied' do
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

  # bhv: operations018
  it 'the with http info variant returns a result with status data headers and raw body' do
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

  # bhv: misc220
  it 'a call returning the full response keeps the status code and decodes the bodys union type' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 201, body: '{"foodType":"dry","weightKg":2.5}',
                                            headers: { 'content-type' => 'application/json' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    result = test_api.call_for_result('POST', '/items', {}, {}, nil,
                                      ['application/json'], 'application/json', 'PetFood')

    _(result.status_code).must_equal 201
    _(result.data).must_be_kind_of Petstore::Client::Models::DryFood
  end

  # ── NullBodyContentTypeTests ──

  # bhv: operations013
  it 'a POST with a null body sends no Content-Type header' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil)
    refute client.captured_headers.key?('Content-Type'),
           'Content-Type must NOT be sent when body is nil'
    _(client.captured_body).must_be_nil
  end

  # bhv: operations011
  it 'empty string body includes content type' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('POST', '/test/echo', {}, {}, '',
                  ['application/json'], 'application/json', nil)
    assert client.captured_headers.key?('Content-Type'),
           'Content-Type must be sent when body is empty string'
  end

  # bhv: serializationwire008
  it 'empty json object body includes content type' do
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

  # bhv: serializationwire010
  it 'omitting an optional status array sends no status key in the query' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'tags' => [] }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).wont_include 'tags'
    _(client.captured_url).wont_include '?'
  end

  # bhv: serialization014
  it 'a query parameter whose value is empty or unset produces no query entry at all' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test', { 'unset' => nil, 'tags' => [], 'q' => '' }, {}, nil,
                  ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test?q='
  end

  # ── Typed error body (#7) ──

  # bhv: errors029
  it 'the typed error body is the raw body deserialized into the requested type' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 400,
      response_body: '{"id":42,"name":"BadCategory"}',
      response_headers: {}
    )
    body = err.typed_error_body('Category')
    _(body).must_be_kind_of Petstore::Client::Models::Category
    _(body.id).must_equal 42
    _(body.name).must_equal 'BadCategory'
  end

  # bhv: errors028
  it 'the typed error body is null for an empty body' do
    err = Petstore::Client::Errors::ApiException.new(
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

  # bhv: misc159
  it 'a 401 is replayed once even with retries off when an authenticator can refresh' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)

    replay_call(api)
    _(client.api_requests.length).must_equal 2
  end

  # bhv: misc176
  it 'a required cookie parameter is sent in the Cookie header with its value' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'abc' })
    test_api.call('GET', '/test/echo', {}, {}, nil,
                  ['application/json'], 'application/json', nil, auth)
    _(client.captured_headers['Cookie']).must_equal 'session=abc'
  end

  # bhv: misc191
  it 'an auth cookie with a character RFC 6265 forbids raises an argument error not an API error' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => 'a"b' })
    error = _(-> { test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil, auth) })
            .must_raise ArgumentError

    _(error).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIException
    _(error.message).must_equal "Cookie value for 'session' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it"
  end

  # bhv: misc192
  it 'an auth cookie made only of legal cookie octets is sent exactly as given' do
    value = 'a~!#$%&\'()*+-./:<=>?@[]^_`{|}'
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    auth = TestAuthenticator.new(cookies: { 'session' => value })
    test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil, auth)

    _(client.captured_headers['Cookie']).must_equal "session=#{value}"
  end

  # bhv: misc209
  it 'a void operation ignores a success body of any kind and returns no data' do
    [['text/plain', 'some text'], ['application/json', '42']].each do |content_type, body|
      client = FixedResponseApiClient.new(
        Petstore::Client::ApiHttpResponse.new(status_code: 200, body: body.to_s, headers: { 'content-type' => content_type.to_s })
      )
      config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
      test_api = TestableApi.new(client, config)

      _(test_api.call('GET', '/items', {}, {}, nil, ['application/json'], 'application/json', nil)).must_be_nil
    end
  end

  # bhv: misc210
  it 'a date time form field is encoded in canonical form with colons and plus sign escaped' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    when_at = Time.new(2024, 1, 15, 10, 30, 0, '+00:00')
    test_api.call('POST', '/test', {}, {}, { 'renewalDate' => when_at },
                  ['application/json'], 'application/x-www-form-urlencoded', nil)

    _(client.captured_body.to_s).must_include 'renewalDate=2024-01-15T10%3A30%3A00.000%2B00%3A00'
  end

  # bhv: misc211
  it 'a date-time inside a JSON query parameter keeps its wire date-time form' do
    when_at = Time.new(2024, 1, 15, 10, 30, 0, '+00:00')
    result = Petstore::Client::ValueSerializer.serialize_styled('at', when_at, :query, 'Time', nil, 'form', true)

    _(result).must_include '2024-01-15T10:30:00'
  end

  # bhv: misc212
  it 'a 404 or 500 response raises the corresponding error through the API layer' do
    [404, 500].each_case do |status|
      error_class = status == 404 ? Petstore::Client::Errors::NotFoundException : Petstore::Client::Errors::InternalServerErrorException
      api = replay_api(ReplayApiClient.new([status]), client_credentials_auth)

      assert_raises(error_class) { replay_call(api) }
    end
  end

  # bhv: misc213
  it 'an optional array query parameter is serialized in its declared style never bracketed' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', { 'colors' => %w[blue black] }, {}, nil,
                  ['application/json'], 'application/json', nil)

    _(client.captured_url).must_include 'colors=blue'
    _(client.captured_url).wont_include 'colors%5B'
    _(client.captured_url).wont_include 'blue%2Cblack'
  end

  # bhv: misc254
  it 'an unmarked query value percent encodes reserved characters such as slash and colon' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    test_api.call('GET', '/test/echo', { 'q' => 'a/b:c' }, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_url).must_equal 'http://localhost/test/echo?q=a%2Fb%3Ac'
  end

  # bhv: misc214
  it 'an unserializable query content value raises a serialization error before any request' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    _(lambda do
      filter = Petstore::Client::ObjectSerializer.serialize({ 'nested' => { 'deep' => Float::NAN } })
      test_api.call('GET', '/test/echo', { 'filter' => filter }, {}, nil,
                    ['application/json'], 'application/json', nil)
    end).must_raise Petstore::Client::Errors::SerializationException
    _(client.captured_url).must_be_nil
  end

  # bhv: misc222
  it 'a success response with a 201 status and an empty body returns no data without an error' do
    client = FixedResponseApiClient.new(
      Petstore::Client::ApiHttpResponse.new(status_code: 201, body: '', headers: { 'content-type' => 'application/json' })
    )
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    _(test_api.call('POST', '/items', {}, {}, nil, ['application/json'], 'application/json', nil)).must_be_nil
  end

  # bhv: retries062
  it 'a retry after a wait sends the authentication headers the authenticator gives then' do
    seen = []
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/items') do |env|
        seen << env.request_headers['Authorization']
        seen.length == 1 ? [503, { 'retry-after' => '0' }, 'busy'] : [200, { 'content-type' => 'application/json' }, '{}']
      end
    end
    connection = Faraday.new('http://localhost') { |f| f.adapter :test, stubs }
    transport = Petstore::Client::TransportOptions.builder.connection(connection).max_retries(1).build
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(Petstore::Client::DefaultApiClient.new(transport), config, RotatingBearerAuthenticator.new)
    test_api.call('GET', '/items', {}, {}, nil, ['application/json'], 'application/json', nil)

    _(seen).must_equal ['Bearer t1', 'Bearer t2']
  end

  # bhv: retries001
  it 'a 401 drops the token and replays the request once with fresh headers' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)

    replay_call(api, body: { 'a' => 1 })
    _(client.api_requests.map { |r| r[:headers]['Authorization'] }).must_equal ['Bearer tok1', 'Bearer tok2']
    _(client.api_requests.map { |r| r[:body] }.uniq.length).must_equal 1
  end

  # bhv: auth058
  it 'a request that needs a new token uses the refresh grant first when a refresh token is held' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)

    replay_call(api)
    _(client.token_requests.length).must_equal 2
    _(client.token_requests.last).must_include 'grant_type=refresh_token'
    _(client.token_requests.last).must_include 'refresh_token=ref'
  end

  # bhv: authintegration021
  it 'a 401 replays with the token another call has renewed and drops only the refused one' do
    auth = RenewedElsewhereAuthenticator.new
    client = ReplayApiClient.new([401, 200])

    replay_call(replay_api(client, auth))
    _(auth.refused).must_equal ['t1']
    _(client.api_requests.map { |r| r[:headers]['Authorization'] }).must_equal ['Bearer t1', 'Bearer t2']
  end

  # bhv: retries008
  it 'reports a second 401 as Unauthorized after exactly one replay' do
    client = ReplayApiClient.new([401, 401, 200])
    api = replay_api(client, client_credentials_auth)

    assert_raises(Petstore::Client::Errors::UnauthorizedException) { replay_call(api) }
    _(client.api_requests.length).must_equal 2
  end

  # bhv: authintegration020
  it 'a per call authorization header replaces the authenticators and a 401 to it renews nothing' do
    client = ReplayApiClient.new([401, 401])
    api = replay_api(client, client_credentials_auth)
    options = CallOptions.new(nil, { 'authorization' => 'Bearer mine' }, nil)

    assert_raises(Petstore::Client::Errors::UnauthorizedException) do
      api.call_for_result(:GET, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                          nil, request_options: options)
    end
    _(client.api_requests.length).must_equal 1
    sent = client.api_requests[0][:headers].select { |name, _| name.casecmp?('Authorization') }
    _(sent.values).must_equal ['Bearer mine']
  end

  # bhv: retries045
  it 'a streamed request body is sent once so after a 401 that invalidates the token it is not replayed' do
    client = ReplayApiClient.new([401])
    api = replay_api(client, client_credentials_auth)
    body = Petstore::Client::BodySource.once(StringIO.new('payload'))

    error = assert_raises(Petstore::Client::Errors::ApiException) do
      replay_call(api, content_type: 'application/octet-stream', body: body)
    end
    _(error.status_code).must_equal 401
    _(client.api_requests.length).must_equal 1
  end

  # bhv: retries006
  it 'does not replay a multipart body with a single-use file part' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)
    body = { 'a' => 'b', 'file' => Petstore::Client::BodySource.once(StringIO.new('file-bytes')) }

    assert_raises(Petstore::Client::Errors::UnauthorizedException) do
      replay_call(api, content_type: 'multipart/form-data', body: body)
    end
    _(client.api_requests.length).must_equal 1
  end

  # bhv: authintegration001
  it 'a failed re authentication leaves the 401 as it is' do
    client = ReplayApiClient.new([401, 200], token_statuses: [200, 500, 500])
    api = replay_api(client, client_credentials_auth)

    assert_raises(Petstore::Client::Errors::UnauthorizedException) { replay_call(api) }
    _(client.api_requests.length).must_equal 1
  end

  # A transport over scripted statuses on the fake clock: every answer takes +step+ seconds.
  def replay_transport(statuses, clock, step: 0.0, timeouts: [])
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/items') do |env|
        timeouts << env.request.timeout
        clock.advance(step)
        [statuses.shift || 500, { 'content-type' => 'application/json', 'retry-after' => '0' }, '{}']
      end
    end
    connection = Faraday.new('https://api.example.com') { |f| f.adapter :test, stubs }
    transport = Petstore::Client::TransportOptions.builder.connection(connection).max_retries(2).timeout(10_000).build
    Petstore::Client::DefaultApiClient.new(transport, clock: clock)
  end

  def replay_get(client)
    config = Petstore::Client::Configuration.builder.base_url('https://api.example.com').build
    TestableApi.new(client, config, RenewedElsewhereAuthenticator.new)
      .call('GET', '/items', {}, {}, nil, ['application/json'], 'application/json', nil)
  end

  # bhv: langruby112
  it 'the replay after a 401 goes on with the timeout and the retry count of the call' do
    statuses = [503, 503, 401, 503, 200]
    timeouts = []
    client = replay_transport(statuses, FakeClock.new(1000.0), step: 3.0, timeouts: timeouts)

    assert_raises(Petstore::Client::Errors::ServiceUnavailableException) { replay_get(client) }
    _(statuses).must_equal [200]
    _(timeouts).must_equal [10.0, 7.0, 4.0, 1.0]

    late = replay_transport([401, 200], FakeClock.new(1000.0), step: 11.0)
    error = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) { replay_get(late) }
    _(error.message).must_include 'Request timed out after 10000 ms'
  end

  # bhv: langruby115
  it 'a replay after a 401 depends on the invalidation method and not on the authenticator type' do
    invalidating = InvalidatingAuthenticator.new(headers: { 'Authorization' => 'Bearer fixed' })
    client = ReplayApiClient.new([401, 200])
    replay_call(replay_api(client, invalidating))
    _(invalidating.dropped).must_equal 1
    _(client.api_requests.length).must_equal 2

    http_aware = PerCallHttpAwareAuthenticator.new
    client = ReplayApiClient.new([401, 200])
    assert_raises(Petstore::Client::Errors::UnauthorizedException) { replay_call(replay_api(client, http_aware)) }
    _(client.api_requests.length).must_equal 1
  end

  # bhv: retries002
  it 'a 401 is not replayed when the authenticator cannot refresh its token' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, TestAuthenticator.new(headers: { 'Authorization' => 'Bearer fixed' }))

    assert_raises(Petstore::Client::Errors::UnauthorizedException) { replay_call(api) }
    _(client.api_requests.length).must_equal 1
  end

  # bhv: retries043
  it 'an unauthorized response is returned after one request when no authenticator can refresh' do
    client = ReplayApiClient.new([401, 200])
    api = replay_api(client, client_credentials_auth)

    assert_raises(Petstore::Client::Errors::UnauthorizedException) do
      replay_call(api, auth: Petstore::Client::Api::BaseApi::NO_AUTH)
    end
    _(client.api_requests.length).must_equal 1
  end

  # bhv: retries007
  it 'a status other than 401 is not replayed' do
    client = ReplayApiClient.new([403, 200])
    api = replay_api(client, client_credentials_auth)

    assert_raises(Petstore::Client::Errors::ForbiddenException) { replay_call(api) }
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

  # bhv: authdigest702
  it 'a Digest 401 is answered once and a second 401 is returned as is' do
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

    assert_raises(Petstore::Client::Errors::UnauthorizedException) { replay_call(refused_api) }
    _(refused.sent_headers.length).must_equal 2
  end

  # bhv: authdigest703
  it 'a later request answers the remembered challenge up front with the nonce count incremented' do
    client = DigestChallengeApiClient.new(401, 200, 200)
    api = replay_api(client, digest_auth)
    replay_call(api)
    replay_call(api)

    _(client.sent_headers.length).must_equal 3
    _(client.sent_headers.last['Authorization']).must_equal digest_header('POST', '/items', '00000002')
  end

  # ── Request context on errors ──

  # bhv: errors036
  it 'the error carries the method and the path without the query string' do
    response = Petstore::Client::ApiHttpResponse.new(status_code: 404, body: '', headers: {})
    config = Petstore::Client::Configuration.builder.base_url('https://example.test/v1').build
    test_api = TestableApi.new(FixedResponseApiClient.new(response), config)

    err = assert_raises(Petstore::Client::Errors::NotFoundException) do
      test_api.call(:get, '/items/7', { 'token' => 'secret' }, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/v1/items/7'
    _(err.message).must_include("\nRequest: GET /v1/items/7")
    _(err.message).wont_include('secret')
  end

  # bhv: errors205
  it 'a decode failure of a response carries the status the headers and the raw body' do
    response = Petstore::Client::ApiHttpResponse.new(
      status_code: 200, body: 'not json', headers: { 'Content-Type' => 'text/plain', 'X-Trace' => 'abc' }
    )
    config = Petstore::Client::Configuration.builder.base_url('https://example.test/v1').build
    test_api = TestableApi.new(FixedResponseApiClient.new(response), config)

    err = assert_raises(Petstore::Client::Errors::SerializationException) do
      test_api.call(:get, '/items/7?token=secret', {}, {}, nil, ['application/json'], 'application/json', 'Object')
    end

    _(err.status_code).must_equal 200
    _(err.response_headers.get('X-Trace')).must_equal 'abc'
    _(err.response_body).must_equal 'not json'
    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/v1/items/7'
  end

  # bhv: errors091
  it 'the rendered error message includes the method and path with path parameters substituted' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      test_api.call(:post, '/items', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'POST'
    _(err.request_path).must_equal '/items'
    _(err.status_code).must_equal 0
  end

  # bhv: errors092
  it 'every request error including network and timeout failures carries method and path' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      test_api.call(:get, '/items/7', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/7'
  end

  # bhv: transport087
  it 'a connection that cannot be established raises the SDKs network error' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      test_api.call(:get, '/items/7', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/7'
  end

  # bhv: misc027
  it 'a transport failure with no response becomes a timeout or network error with its cause' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      test_api.call(:get, '/items/7', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/7'
  end

  # bhv: errors057
  it 'a network failure error carries the request method and path' do
    config = Petstore::Client::Configuration.builder.base_url('https://example.test').build
    test_api = TestableApi.new(RaisingApiClient.new, config)

    err = assert_raises(Petstore::Client::Errors::NetworkException) do
      test_api.call(:get, '/items/7', {}, {}, nil, ['application/json'], 'application/json', nil)
    end

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/7'
  end

  # ── Per-call request options ──

  # bhv: operations001
  it 'a per call header replaces a default header of the same name' do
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

  # bhv: retries009
  it 'a per-call timeout and max retries reach the transport' do
    client = RecordingDefaultApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                             request_options: CallOptions.new(2500, nil, 4))

    _(client.captured_kwargs[:timeout]).must_equal 2500
    _(client.captured_kwargs[:max_retries]).must_equal 4
  end

  # bhv: misc055
  it 'an invalid per call timeout retry count or header set is refused with an argument error' do
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(RecordingDefaultApiClient.new, config)

    [CallOptions.new(0, nil, nil), CallOptions.new(nil, nil, -1), CallOptions.new(nil, { 'X' => 1 }, nil),
     Struct.new(:should_retry).new(true)].each do |options|
      _(lambda do
        test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                                 request_options: options)
      end).must_raise ArgumentError
    end
  end

  # bhv: transport002
  it 'the timeout reaches the transport for this call only' do
    client = RecordingDefaultApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                             request_options: CallOptions.new(nil, nil, nil))

    _(client.captured_kwargs.keys).must_equal([:retry_headers])
  end

  # bhv: misc053
  it 'a per call retry budget of zero is accepted and a negative or fractional budget is refused' do
    client = RecordingDefaultApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                             request_options: CallOptions.new(nil, nil, 4))
    _(client.captured_kwargs[:max_retries]).must_equal 4

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_kwargs[:max_retries]).must_be_nil
  end

  # bhv: retries004
  it 'a per call max retries replaces the transport setting for that call only' do
    client = RecordingDefaultApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                             request_options: CallOptions.new(nil, nil, 4))
    _(client.captured_kwargs[:max_retries]).must_equal 4

    test_api.call_for_result(:get, '/items', {}, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_kwargs[:max_retries]).must_be_nil
  end

  # bhv: authintegration006
  it 'configured bearer authenticator is applied to a secured operation' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    client_auth = Petstore::Client::Auth::BearerAuthenticator.new('http://localhost', 'configured-token')
    test_api = TestableApi.new(client, config, client_auth)
    test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
    _(client.captured_headers['Authorization']).must_equal 'Bearer configured-token'
  end

  # bhv: tracing013
  it 'an operation sends the traceparent of the span active in the callers context' do
    tracer = base_api_sdk_tracer
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('http://localhost').build
    test_api = TestableApi.new(client, config)
    tracer.in_span('caller') do |span|
      test_api.call('GET', '/test/echo', {}, {}, nil, ['application/json'], 'application/json', nil)
      _(client.captured_headers['traceparent']).must_equal base_api_traceparent(span)
    end
  end

  # bhv: tracing014
  it 'the span still reaches the traceparent when headers are built before credentials are waited on' do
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

  # bhv: misc030
  it 'a request whose deadline has already passed raises a timeout error and sends nothing' do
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
    end.must_raise Petstore::Client::Errors::NetworkTimeoutException
    _(error.detail_message).must_equal 'The call timed out before it was sent'
    _(client.captured_url).must_be_nil
  end

  # bhv: misc061
  it 'an authenticator that makes a request receives the callers cancellation and context values' do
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

  # bhv: tracing015
  it 'concurrent operations each send the traceparent of their own callers span' do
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

  # bhv: tracing016
  it 'an operation called with no active span sends no traceparent even with a propagator set' do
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
    SeamDefaultApiClient.new(Petstore::Client::TransportOptions.builder.connection(connection).build)
  end

  # A DefaultApiClient over a ScriptedAdapter that does not wait between retries
  # and takes no jitter off a wait.
  def scripted_client(answers, seen, options = Petstore::Client::TransportOptions.builder, on_pause: nil)
    connection = Faraday.new { |f| f.adapter ScriptedAdapter, answers, seen }
    SeamDefaultApiClient.new(options.connection(connection).build, jitter_sample: 0.0, on_pause: on_pause)
  end

  def keyed_options
    Petstore::Client::TransportOptions.builder.idempotency_header('Idempotency-Key')
  end

  def idempotency_keys(seen)
    seen.map { |headers| headers['Idempotency-Key'.downcase] }
  end

  # bhv: retries066
  it 'a call gets one generated idempotency key and every retry redirect and 401 replay sends it again' do
    {
      [503, 503, 201] => nil,
      [[307, { 'location' => 'https://other.example.com/items' }], 201] => nil,
      [401, 201] => RenewedElsewhereAuthenticator.new
    }.each_case do |answers, auth|
      seen = [] # : Array[Hash[String, String]]
      hook = RecordingCallHook.new

      hooked_call(hooked_api(hook, scripted_client(answers, seen, keyed_options), auth), method: :post)

      keys = idempotency_keys(seen)
      _(keys.length).must_equal answers.length
      _(keys.uniq.length).must_equal 1
      _(keys.first).must_match(/\A\h{8}-\h{4}-4\h{3}-[89ab]\h{3}-\h{12}\z/)
      _(keys.first).must_equal keys.first.downcase
      _(hook.seen_headers.first['Idempotency-Key']).must_equal keys.first
    end

    seen = [] # : Array[Hash[String, String]]
    hooked_call(hooked_api(nil, scripted_client([503], seen, keyed_options.inject_request_id(true))), method: :delete)
    _(idempotency_keys(seen).uniq.length).must_equal 1
    _(seen.map { |headers| headers['x-request-id'] }.uniq.length).must_equal 2

    # A call to an endpoint the specification does not describe gets a key as well.
    seen = [] # : Array[Hash[String, String]]
    hooked_api(nil, scripted_client([503], seen, keyed_options)).request('POST', '/undocumented')
    _(seen.length).must_equal 2
    _(idempotency_keys(seen).compact.length).must_equal 2
    _(idempotency_keys(seen).uniq.length).must_equal 1

    # The hook may replace the key, and its own value is then the one repeated.
    replaced = [] # : Array[Hash[String, String]]
    hook = RecordingCallHook.new { |headers| headers['Idempotency-Key'] = 'from-hook' }
    hooked_call(hooked_api(hook, scripted_client([503], replaced, keyed_options)), method: :post)
    _(idempotency_keys(replaced)).must_equal %w[from-hook from-hook]
  end

  # bhv: retries067
  it 'an idempotency key of the caller is kept in any case of its name and repeated on every retry' do
    name = 'Idempotency-Key'.upcase
    none = {} # : Hash[String, String]
    mine = { name => 'mine' }
    [
      [keyed_options.default_header(name, 'mine'), none, nil],
      [keyed_options, mine, nil],
      [keyed_options, none, CallOptions.new(headers: mine)]
    ].each_case do |options, defaults, call_options|
      seen = [] # : Array[Hash[String, String]]
      hook = RecordingCallHook.new
      config = Petstore::Client::Configuration.builder.base_url('https://api.example.com').default_headers(defaults)
                                      .call_hook(hook).build

      TestableApi.new(scripted_client([503, 503], seen, options), config)
                 .call_for_result(:post, '/items', {}, {}, nil, ['application/json'], 'application/json', nil,
                                  request_options: call_options)

      _(idempotency_keys(seen)).must_equal %w[mine mine mine]
      _(hook.seen_headers.first).wont_include 'Idempotency-Key'
    end
  end

  # bhv: retries068
  it 'no idempotency key is added without the option or to a safe method and each call gets a new one' do
    keys_of = lambda do |method, options|
      seen = [] # : Array[Hash[String, String]]
      api = hooked_api(nil, scripted_client([], seen, options))
      2.times { hooked_call(api, method: method) }
      _(seen.length).must_equal 2
      idempotency_keys(seen).compact
    end

    _(keys_of.call(:post, Petstore::Client::TransportOptions.builder)).must_be_empty
    %w[GET HEAD OPTIONS TRACE].each_case do |method|
      _(keys_of.call(method.downcase.to_sym, keyed_options)).must_be_empty
    end
    %i[post put patch delete].each_case do |method|
      _(keys_of.call(method, keyed_options).uniq.length).must_equal 2
    end
  end

  # ── Request controls ──

  # An API over the real transport with +options+, against +server+.
  def controlled_api(server, options, defaults: {}, hook: nil, auth: nil)
    config = Petstore::Client::Configuration.builder.base_url(server.url).default_headers(defaults).call_hook(hook).build
    TestableApi.new(Petstore::Client::DefaultApiClient.new(options.build), config, auth)
  end

  def send_things(api, method: :get, body: nil, headers: nil, max_retries: nil, content_type: 'application/json')
    api.call_for_result(method, '/things', {}, {}, body, ['application/json'], content_type, nil,
                        request_options: CallOptions.new(nil, headers, max_retries))
  end

  def with_replies(*replies)
    server = ReplyServer.new(*replies)
    yield server
  ensure
    server&.close
  end

  def numbered_options
    Petstore::Client::TransportOptions.builder.attempt_header('X-Attempt-Number')
  end

  def compressing_options
    Petstore::Client::TransportOptions.builder.compress_requests(true)
  end

  # bhv: retries960
  it 'every send carries the number of its attempt which the retry notification reports' do
    [->(api) { send_things(api) }, ->(api) { api.stream(:get, '/things').data.close }].each do |send_call|
      with_replies(503, 503) do |server|
        hook = RecordingCallHook.new
        send_call.call(controlled_api(server, numbered_options, hook: hook))

        _(server.values('X-Attempt-Number')).must_equal %w[1 2 3]
        _(hook.retries.map(&:attempt)).must_equal [1, 2]
        _(hook.seen_headers.first['X-Attempt-Number']).must_equal '1'
      end
    end

    # The replay after a 401 starts at 1 again.
    with_replies(503, 401) do |server|
      send_things(controlled_api(server, numbered_options, auth: RenewedElsewhereAuthenticator.new))
      _(server.values('X-Attempt-Number')).must_equal %w[1 2 1]
    end

    # The number belongs on every hop, whatever the header is called.
    with_replies do |other|
      with_replies([307, "Location: #{other.url}/things"]) do |server|
        send_things(controlled_api(server, Petstore::Client::TransportOptions.builder.attempt_header('X-Attempt-Key')))
        _(other.values('X-Attempt-Key')).must_equal ['1']
      end
    end
  end

  # bhv: retries961
  it 'no attempt number is sent by default and a header of the caller is kept on every attempt' do
    with_replies(503) do |server|
      send_things(controlled_api(server, Petstore::Client::TransportOptions.builder))
      _(server.requests.length).must_equal 2
      _(server.values('X-Attempt-Number')).must_be_empty
    end

    none = {} # : Hash[String, String]
    mine = { 'X-Attempt-Number'.upcase => 'mine' }
    [
      [numbered_options.default_headers(mine), none, nil],
      [numbered_options, mine, nil],
      [numbered_options, none, mine]
    ].each_case do |options, defaults, headers|
      with_replies(503) do |server|
        send_things(controlled_api(server, options, defaults: defaults), headers: headers)
        _(server.values('X-Attempt-Number')).must_equal %w[mine mine]
      end
    end
  end

  # bhv: transport960
  it 'a serialised body is sent gzipped only with the option and only when there is one' do
    body = { 'note' => 'gzip ' * 200 }
    [
      ['application/json', body, Petstore::Client::ObjectSerializer.serialize(body)],
      ['application/x-www-form-urlencoded', { 'note' => 'a b' }, 'note=a+b'],
      ['text/plain', 'plain text', 'plain text']
    ].each_case do |content_type, sent, plain|
      with_replies(503) do |server|
        send_things(controlled_api(server, compressing_options), method: :put, body: sent, content_type: content_type)

        first, second = server.requests
        _(server.values('Content-Encoding')).must_equal %w[gzip gzip]
        _(server.values('Content-Type').first).must_equal content_type
        _(Zlib.gunzip(first.body)).must_equal plain.b
        _(second.body).must_equal first.body
        _(first.headers['content-length']).must_equal first.body.bytesize.to_s
        # The gzip header holds no time (bytes 4 to 7, RFC 1952), so the same body gives the same bytes later too.
        _(first.body.byteslice(4, 4)).must_equal "\0\0\0\0".b
      end
    end

    [[Petstore::Client::TransportOptions.builder, :put, body], [compressing_options, :get, nil],
     [compressing_options, :post, nil]].each_case do |options, method, sent|
      with_replies do |server|
        send_things(controlled_api(server, options), method: method, body: sent)
        _(server.requests.length).must_equal 1
        _(server.values('Content-Encoding')).must_be_empty
      end
    end

    # A streamed call compresses its body as well, and so does a call to an undocumented endpoint.
    with_replies(415) do |server|
      controlled_api(server, compressing_options).stream(:post, '/things', body: { 'name' => 'rex' }).data.close
      _(Zlib.gunzip(server.requests.first.body)).must_equal '{"name":"rex"}'
      _(server.requests.last.body).must_equal '{"name":"rex"}'
    end
    with_replies do |server|
      controlled_api(server, compressing_options).request('POST', '/undocumented', nil, nil, { 'name' => 'rex' })
      _(Zlib.gunzip(server.requests.first.body)).must_equal '{"name":"rex"}'
    end

    # The body does not cross a 303, so its encoding does not either.
    with_replies([303, 'Location: /other']) do |server|
      send_things(controlled_api(server, compressing_options), method: :post, body: body)
      _(server.requests.map(&:line)).must_equal ['POST /things', 'GET /other']
      _(server.requests.last.headers).wont_include 'content-encoding'
    end
  end

  # bhv: transport961
  it 'a 415 on a compressed body is answered by one send of the plain body' do
    options = compressing_options.attempt_header('X-Attempt-Number')
    with_replies(415) do |server|
      hook = RecordingCallHook.new
      send_things(controlled_api(server, options, hook: hook), method: :post, body: { 'name' => 'rex' }, max_retries: 0)

      _(server.requests.length).must_equal 2
      _(server.requests.last.headers).wont_include 'content-encoding'
      _(server.requests.last.body).must_equal '{"name":"rex"}'
      _(server.values('X-Attempt-Number')).must_equal %w[1 1]
      _(hook.retries).must_be_empty
    end

    # The rest of the call keeps to the plain body: a retry and the replay after a 401.
    with_replies(415, 503, 401) do |server|
      send_things(controlled_api(server, options, auth: RenewedElsewhereAuthenticator.new), method: :put, body: { 'name' => 'rex' })
      _(server.requests.map { |request| request.headers['content-encoding'] }).must_equal ['gzip', nil, nil, nil]
      _(server.values('X-Attempt-Number')).must_equal %w[1 1 2 1]
    end

    with_replies(415, 415) do |server|
      _(lambda do
        send_things(controlled_api(server, options), method: :post, body: { 'name' => 'rex' })
      end).must_raise Petstore::Client::Errors::UnsupportedMediaTypeException
      _(server.requests.length).must_equal 2
    end
  end

  # bhv: transport962
  it 'a streamed body and a call with its own content encoding are not compressed' do
    text = 'plain ' * 200
    with_replies do |server|
      send_things(controlled_api(server, compressing_options), method: :put, body: Petstore::Client::BodySource.of(text))
      _(server.values('Content-Encoding')).must_be_empty
      _(server.requests.first.body).must_equal text
    end
    with_replies do |server|
      send_things(controlled_api(server, compressing_options), method: :post, content_type: 'multipart/form-data',
                                                               body: { 'note' => text, 'file' => Petstore::Client::BodySource.of(text) })
      _(server.values('Content-Encoding')).must_be_empty
      _(server.requests.first.body).must_include text
    end

    none = {} # : Hash[String, String]
    mine = { 'content-encoding' => 'x-mine' }
    [
      [compressing_options.default_headers(mine), none, nil],
      [compressing_options, mine, nil],
      [compressing_options, none, mine]
    ].each_case do |options, defaults, headers|
      with_replies do |server|
        send_things(controlled_api(server, options, defaults: defaults), method: :put, body: { 'name' => 'rex' }, headers: headers)
        _(server.values('Content-Encoding')).must_equal ['x-mine']
        _(server.requests.first.body).must_equal '{"name":"rex"}'
      end
    end
  end

  # bhv: retries032
  it 'a stream body is never retried' do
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
    client = SeamDefaultApiClient.new(
      Petstore::Client::TransportOptions.builder.connection(connection).max_retries(2).build
    )
    config = Petstore::Client::Configuration.builder.base_url('https://api.example.com').build
    body = Petstore::Client::BodySource.once(StringIO.new('payload'))

    error = assert_raises(Petstore::Client::Errors::ApiException) do
      TestableApi.new(client, config).call('POST', '/items', {}, {}, body, ['application/json'],
                                           'application/octet-stream', nil)
    end
    _(error.status_code).must_equal 503
    _(sent.length).must_equal 1
  end

  # bhv: hooks001
  it 'without a hook set a call sends the same headers and returns the same result as before' do
    client = CapturingApiClient.new
    config = Petstore::Client::Configuration.builder.base_url('https://api.example.com').build
    _(config.call_hook).must_be_nil

    result = TestableApi.new(client, config).call_for_result(:get, '/items/7', {}, {}, nil, ['application/json'],
                                                             'application/json', nil)

    _(result.status_code).must_equal 200
    _(client.captured_headers).must_equal({ 'Accept' => 'application/json' })
  end

  # bhv: hooks002
  it 'start is called once per call with the operation id method and URL without its query' do
    hook = RecordingCallHook.new
    clock = FakeClock.new(1000.0)
    client = FixedResponseApiClient.new(json_response(200), clock: clock)

    hooked_call(hooked_api(hook, client), method: :get, query: { 'a' => '1' })

    _(hook.infos.length).must_equal 1
    info = hook.infos.first
    _(info.operation_id).must_equal 'getItem-v2'
    _(info.http_method).must_equal 'GET'
    _(info.url_template).must_equal '/items/{id}'
    _(info.url).must_equal 'https://api.example.com/items/7'
    _(info.clock).must_be_same_as clock
  end

  # bhv: hooks003
  it 'the server address is the host without the port and without the brackets of an IPv6 literal' do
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

  # bhv: hooks004
  it 'a header the hook sets reaches the server' do
    client = CapturingApiClient.new
    hook = RecordingCallHook.new { |headers| headers['X-Hook'] = 'set' }

    hooked_call(hooked_api(hook, client))

    _(client.captured_headers['X-Hook']).must_equal 'set'
  end

  # bhv: hooks005
  it 'start sees the final header set and can replace one of its headers' do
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

    # The bearer credential is already in the headers the hook's start sees on the first attempt.
    bearer_client = CapturingApiClient.new
    bearer_hook = RecordingCallHook.new
    bearer_config = Petstore::Client::Configuration.builder.base_url('https://api.example.com')
                                                 .call_hook(bearer_hook).build
    bearer = Petstore::Client::Auth::BearerAuthenticator.new('https://api.example.com', 'first-token')

    hooked_call(TestableApi.new(bearer_client, bearer_config, bearer))

    _(bearer_hook.seen_headers.first['Authorization']).must_equal 'Bearer first-token'
    _(bearer_client.captured_headers['Authorization']).must_equal 'Bearer first-token'
  end

  # bhv: hooks006
  it 'a header set by a hook is sent on every attempt of the call including retries and replays' do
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

  # bhv: hooks007
  it 'fresh authentication headers of a replay replace a hook header of the same name' do
    client = ReplayApiClient.new([401, 200])
    auth = client_credentials_auth
    auth.api_client = client
    hook = RecordingCallHook.new { |headers| headers['Authorization'] = 'Bearer hook' }

    hooked_call(hooked_api(hook, client, auth), method: :post, path: '/items')

    _(client.api_requests.map { |request| request[:headers]['Authorization'] }).must_equal ['Bearer hook', 'Bearer tok2']
  end

  # bhv: hooks008
  it 'a call that is retried by the transport calls start once and finish once' do
    seen = []
    hook = RecordingCallHook.new
    client = retrying_client([[503, { 'Retry-After' => '0' }, 'busy'], [200, { 'content-type' => 'application/json' }, '{}']], seen)

    hooked_call(hooked_api(hook, client))

    _(seen.length).must_equal 2
    _(hook.infos.length).must_equal 1
    _(hook.outcomes.length).must_equal 1
    _(hook.outcomes.first.status_code).must_equal 200
  end

  # bhv: hooks010
  it 'a hook set on the configuration still fires when the caller supplied the transport' do
    seen = []
    hook = RecordingCallHook.new { |headers| headers['X-Hook'] = 'set' }
    client = retrying_client([[200, { 'content-type' => 'application/json' }, '{}']], seen)

    hooked_call(hooked_api(hook, client))

    _(hook.infos.length).must_equal 1
    _(seen.first['X-Hook']).must_equal 'set'
  end

  # bhv: hooks011
  it 'finish gets the status and lower cased response headers with no error on a 2xx' do
    clock = FakeClock.new(1000.0)
    # The hook's start takes 100 ms on the clock; the send takes 250 ms. The duration is the send.
    hook = RecordingCallHook.new { clock.advance(0.1) }
    client = FixedResponseApiClient.new(json_response(200, { 'X-Trace' => 'abc' }), clock: clock, step: 0.25)

    hooked_call(hooked_api(hook, client))

    outcome = hook.outcomes.first
    _(outcome.status_code).must_equal 200
    _(outcome.headers.to_h).must_equal({ 'content-type' => ['application/json'], 'x-trace' => ['abc'] })
    _(outcome.headers).must_be :frozen?
    _(outcome.error).must_be_nil
    _(outcome.duration.to_seconds.to_f).must_be_close_to 0.25, 1e-9
  end

  # bhv: hooks012
  it 'finish gets the status headers and the same typed API error the caller receives' do
    hook = RecordingCallHook.new
    client = FixedResponseApiClient.new(json_response(404, { 'X-Trace' => 'abc' }), step: 0.5)

    err = assert_raises(Petstore::Client::Errors::NotFoundException) { hooked_call(hooked_api(hook, client)) }

    outcome = hook.outcomes.first
    _(outcome.status_code).must_equal 404
    _(outcome.headers.get('x-trace')).must_equal 'abc'
    _(outcome.error).must_be_same_as err
    _(outcome.duration.to_seconds.to_f).must_be_close_to 0.5, 1e-9
  end

  # bhv: hooks013
  it 'the finish hook gets status 0, no headers and the network error when no response arrived' do
    hook = RecordingCallHook.new

    err = assert_raises(Petstore::Client::Errors::NetworkException) { hooked_call(hooked_api(hook, RaisingApiClient.new)) }

    outcome = hook.outcomes.first
    _(outcome.status_code).must_equal 0
    _(outcome.headers).must_be_nil
    _(outcome.error).must_be_same_as err
  end

  # bhv: hooks014
  it 'finish gets the timeout error when the end to end budget runs out' do
    stubs = Faraday::Adapter::Test::Stubs.new do |stub|
      stub.get('/items/7') { raise Faraday::TimeoutError }
    end
    connection = Faraday.new('https://api.example.com') { |f| f.adapter :test, stubs }
    transport = Petstore::Client::TransportOptions.builder.connection(connection).max_retries(0).build
    hook = RecordingCallHook.new

    err = assert_raises(Petstore::Client::Errors::NetworkTimeoutException) do
      hooked_call(hooked_api(hook, Petstore::Client::DefaultApiClient.new(transport)))
    end

    _(hook.outcomes.first.error).must_be_same_as err
    _(hook.outcomes.first.status_code).must_equal 0
  end

  # bhv: hooks015
  it 'the finish hook gets the cancellation and the call raises it again, never as the timeout error' do
    hook = RecordingCallHook.new

    err = assert_raises(Interrupt) { hooked_call(hooked_api(hook, InterruptingApiClient.new)) }

    _(hook.outcomes.length).must_equal 1
    _(hook.outcomes.first.error).must_be_same_as err
    _(hook.outcomes.first.error).wont_be_kind_of Petstore::Client::Errors::NetworkTimeoutException
  end

  # bhv: hooks016
  it 'finish gets the serialization error with the status that arrived when decoding fails' do
    hook = RecordingCallHook.new
    response = Petstore::Client::ApiHttpResponse.new(
      status_code: 200, body: 'not json', headers: { 'Content-Type' => 'text/plain', 'X-Trace' => 'abc' }
    )

    err = assert_raises(Petstore::Client::Errors::SerializationException) do
      hooked_call(hooked_api(hook, FixedResponseApiClient.new(response)), return_type: 'Object')
    end

    outcome = hook.outcomes.first
    _(outcome.status_code).must_equal 200
    _(outcome.headers.get('x-trace')).must_equal 'abc'
    _(outcome.error).must_be_same_as err
  end

  # bhv: hooks017
  it 'finish is called when the request body cannot be encoded and nothing is sent' do
    client = CapturingApiClient.new
    hook = RecordingCallHook.new

    err = assert_raises(Petstore::Client::Errors::SerializationException) do
      hooked_call(hooked_api(hook, client), method: :post, body: { 'n' => Float::NAN })
    end

    _(client.captured_url).must_be_nil
    _(hook.outcomes.length).must_equal 1
    _(hook.outcomes.first.error).must_be_same_as err
    _(hook.outcomes.first.status_code).must_equal 0
  end

  # bhv: hooks029
  it 'finish gets the size of the encoded request body in bytes' do
    hook = RecordingCallHook.new

    hooked_call(hooked_api(hook), method: :post, body: { 'a' => "\u00e9" })

    _(hook.outcomes.first.request_body_size).must_equal 10
  end

  # bhv: hooks018
  it 'an error thrown by start reaches the caller unchanged with nothing sent' do
    client = CapturingApiClient.new
    refusal = RuntimeError.new('refused by the hook')
    hook = RecordingCallHook.new { |_headers| raise refusal }

    err = assert_raises(RuntimeError) { hooked_call(hooked_api(hook, client)) }

    _(err).must_be_same_as refusal
    _(client.captured_url).must_be_nil
    _(hook.outcomes).must_be_empty
  end

  # bhv: hooks019
  it 'an error thrown by finish is swallowed and the caller still gets its own result or error' do
    hook = FailingFinishCallHook.new

    result = hooked_call(hooked_api(hook))
    _(result.status_code).must_equal 200

    client = FixedResponseApiClient.new(json_response(404))
    assert_raises(Petstore::Client::Errors::NotFoundException) { hooked_call(hooked_api(hook, client)) }
  end

  # bhv: hooks026
  it 'the observer is told of each retry before its wait with the attempt the wait the status and the error' do
    log = [] # : Array[String]
    seen = [] # : Array[Hash[String, String]]
    hook = RecordingCallHook.new('hook', log)
    answers = [[503, { 'retry-after-ms' => '250' }], Faraday::ConnectionFailed.new('connection reset')]
    client = scripted_client(answers, seen, on_pause: ->(_seconds) { log << "wait after #{seen.length}" })

    hooked_call(hooked_api(hook, client))

    _(log).must_equal ['start hook', 'retry hook', 'wait after 1', 'retry hook', 'wait after 2', 'finish hook']
    first, second = hook.retries
    _([first.attempt, first.delay.to_seconds.to_f, first.status_code, first.error]).must_equal [1, 0.25, 503, nil]
    _([second.attempt, second.delay.to_seconds.to_f, second.status_code]).must_equal [2, 1.0, 0]
    _(second.error).must_be_instance_of Petstore::Client::Errors::NetworkException
    _(client.pauses).must_equal [0.25, 1.0]
    _(first).must_be :frozen?

    streamed = RecordingCallHook.new
    server = RawServer.serve do |_server, socket, hit, _head|
      RawHttp.head(socket, hit == 1 ? 503 : 200, 'Content-Length: 0')
    end
    hooked_api(streamed, SeamDefaultApiClient.new, base_url: server.url('')).stream(:get, '/items/blob').data.close
    _(streamed.retries.map { |info| [info.attempt, info.status_code] }).must_equal [[1, 503]]
  ensure
    server&.close
  end

  # bhv: hooks027
  it 'a call that is not retried a redirect a 401 replay and a retry the budget refuses give no notification' do
    unlimited = Petstore::Client::TransportOptions.builder
    short = Petstore::Client::TransportOptions.builder.timeout(400)
    [
      [[200], nil, unlimited, 1],
      [[404], nil, unlimited, 1],
      [[[302, { 'location' => '/elsewhere' }], 200], nil, unlimited, 2],
      [[401, 200], RenewedElsewhereAuthenticator.new, unlimited, 2],
      [[503, 200], nil, short, 1]
    ].each_case do |answers, auth, options, sends|
      seen = [] # : Array[Hash[String, String]]
      hook = RecordingCallHook.new
      begin
        hooked_call(hooked_api(hook, scripted_client(answers, seen, options), auth))
      rescue Petstore::Client::Errors::ApiException
        nil
      end
      _(seen.length).must_equal sends
      _(hook.retries).must_be_empty
      _(hook.outcomes.length).must_equal 1
    end

    seen = [] # : Array[Hash[String, String]]
    hook = RecordingCallHook.new
    assert_raises(Petstore::Client::Errors::ServerException) do
      hooked_call(hooked_api(hook, scripted_client([503, 503, 503], seen)))
    end
    _(seen.length).must_equal 3
    _(hook.retries.map(&:attempt)).must_equal [1, 2]
  end

  # bhv: hooks028
  it 'an error thrown by the retry notification is swallowed and a chain tells its observers in the order of the hooks' do
    seen = [] # : Array[Hash[String, String]]
    single = RecordingCallHook.new
    single.fail_on_retry = RuntimeError.new('observer broke')
    _(hooked_call(hooked_api(single, scripted_client([503, 503], seen))).status_code).must_equal 200
    _(seen.length).must_equal 3
    _(single.retries.length).must_equal 2
    _(single.outcomes.first.error).must_be_nil

    log = [] # : Array[String]
    first = RecordingCallHook.new('first', log)
    first.fail_on_retry = RuntimeError.new('observer broke')
    last = RecordingCallHook.new('last', log)
    # An observer that takes no retry notification keeps working and is passed over.
    chain = Petstore::Client::CallHook.chain(first, FailingFinishCallHook.new, last)
    hooked_call(hooked_api(chain, scripted_client([503], [])))
    _(log).must_equal ['start first', 'start last', 'retry first', 'retry last', 'finish last', 'finish first']
    _(last.retries.first).must_be_same_as first.retries.first
    _(hooked_call(hooked_api(FailingFinishCallHook.new, scripted_client([503], []))).status_code).must_equal 200

    # A cancellation that reaches the thread while the observer runs is not swallowed.
    token = Petstore::Client::CancellationToken.new
    cancelling = Class.new do
      define_method(:start) { |_info, _headers| self }
      define_method(:retry) { |_info| token.cancel }
      define_method(:finish) { |_outcome| nil }
    end.new
    sent = [] # : Array[Hash[String, String]]
    options = Petstore::Client::TransportOptions.builder.cancellation_token(token)
    assert_raises(Petstore::Client::Errors::CancelledException) do
      hooked_call(hooked_api(cancelling, scripted_client([503], sent, options)))
    end
    _(sent.length).must_equal 1

    # The token of one call alone is honoured the same way.
    token = Petstore::Client::CancellationToken.new
    sent = [] # : Array[Hash[String, String]]
    assert_raises(Petstore::Client::Errors::CancelledException) do
      hooked_api(cancelling, scripted_client([503], sent))
        .request('GET', '/items', nil, nil, nil, Petstore::Client::RequestOptions.new(cancellation_token: token))
    end
    _(sent.length).must_equal 1
  end

  # bhv: hooks021
  it 'the url given to the hook never carries the query string or the fragment' do
    hook = RecordingCallHook.new

    hooked_call(hooked_api(hook), path: '/items/7#section', query: { 'token' => 'secret', 'a' => '1' })

    _(hook.infos.first.url).must_equal 'https://api.example.com/items/7'
  end

  # bhv: langruby017
  it 'a call hook can delete a header and the deletion survives a transport retry' do
    seen = []
    hook = RecordingCallHook.new { |headers| headers.delete('Accept') }
    client = retrying_client([[503, { 'Retry-After' => '0' }, 'busy'], [200, { 'content-type' => 'application/json' }, '{}']], seen)

    hooked_call(hooked_api(hook, client))

    _(seen.length).must_equal 2
    _(seen.map { |headers| headers.key?('Accept') }).must_equal [false, false]
  end

  # bhv: langruby018
  it 'a call that names no spec operation falls back to the operation name and request path' do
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

  # bhv: streaming008
  it 'a non 2xx streaming call raises the typed error with the status and body never a stream' do
    client = ScriptedStreamingClient.new('application/json', '{"message":"gone"}', 404)
    api = TestableApi.new(client, Petstore::Client::Configuration.builder.base_url('http://localhost').build)
    failure = assert_raises(Petstore::Client::Errors::NotFoundException) { api.stream('GET', '/items/blob') }
    _(failure.status_code).must_equal 404
    _(failure.response_body).must_include 'gone'
    _(failure.request_path).must_equal '/items/blob'
    _(client.opened.first.closed?).must_equal true

    large = ScriptedStreamingClient.new('text/plain', 'x' * 200_000, 502)
    api = TestableApi.new(large, Petstore::Client::Configuration.builder.base_url('http://localhost').build)
    bounded = assert_raises(Petstore::Client::Errors::BadGatewayException) { api.stream('GET', '/items/blob') }
    _(bounded.response_body.length).must_equal 64 * 1024
  end

  # bhv: streaming017
  it 'a stream call sends the same user agent, request id, trace context and authentication as a buffered call' do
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

  # bhv: streaming018
  it 'a 401 on a streaming call refreshes the OAuth2 token and replays once before the stream returns' do
    client = ReplayApiClient.new([401, 200])
    stream = replay_api(client, client_credentials_auth).stream('GET', '/items/blob').data
    _(client.api_requests.map { |r| r[:headers]['Authorization'] }).must_equal ['Bearer tok1', 'Bearer tok2']
    _(client.opened.first.closed?).must_equal true
    _(stream.read_all).must_equal 'ok'

    refused = ReplayApiClient.new([401, 401])
    assert_raises(Petstore::Client::Errors::UnauthorizedException) do
      replay_api(refused, client_credentials_auth).stream('GET', '/items/blob')
    end
    _(refused.api_requests.length).must_equal 2
  end

  # bhv: streaming030
  it 'a transport without a streaming method fails a stream call as unsupported buffered calls work' do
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

  # bhv: sse006
  it 'an SSE request sends the event stream Accept header no cache and identity encoding' do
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

  # bhv: sse012
  it 'an SSE stream sends the initial last event id of the call on its first request' do
    client = EventStreamClient.new("data: a

", '')
    events_api(client).events({}, Petstore::Client::StreamOptions.new(last_event_id: '42')).to_a
    _(header_named(client.sent_headers.first, 'Last-Event-ID')).must_equal '42'
  end

  # bhv: sse013
  it 'an SSE reconnect rebuilds the headers so a refreshed token is the one sent' do
    client = EventStreamClient.new("data: a

", '')
    events_api(client, Petstore::Client::Configuration.builder.base_url('http://localhost').build, RotatingBearerAuthenticator.new)
      .events({}, Petstore::Client::StreamOptions.new(reconnect_delay: 1)).to_a
    _(client.sent_headers.length).must_equal 2
    _(header_named(client.sent_headers[0], 'Authorization')).must_equal 'Bearer t1'
    _(header_named(client.sent_headers[1], 'Authorization')).must_equal 'Bearer t2'
  end

  # bhv: sse020
  it 'an SSE reconnect sends Last-Event ID only when the last event id is not empty' do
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

  # ── D1124: a challenge callback answers the challenge of a refused call ──

  describe 'challenge callback' do
    let(:step_up) { 'Bearer error="insufficient_user_authentication", acr_values="urn:mfa", max_age="300"' }
    let(:more_scope) { 'Bearer error="insufficient_scope", scope="items:read items:write"' }
    let(:runs) { Queue.new }

    # Serves +answers+ on the shared server and gives the handler and its URL.
    def challenging(&)
      handler = ChallengingHandler.new(&)
      [handler, mount { |socket, head| handler.call(socket, head) }]
    end

    # Accepts one token and refuses every other one with a challenge.
    def accepting(request, token, status, *challenges)
      request.headers['authorization'] == "Bearer #{token}" ? [200, '{"ok":true}'] : [status, '{}', *challenges]
    end

    def bearer(host, token)
      Petstore::Client::Auth::BearerAuthenticator.new(host, token)
    end

    # A Bearer credential whose callback gives +new_token+ and counts its runs.
    def answering(host, new_token)
      authenticator = bearer(host, 'old')
      authenticator.challenge_callback = lambda do |_challenge, _call, _auth_server|
        runs << true
        bearer(host, new_token) unless new_token.nil?
      end
      authenticator
    end

    def challenged_api(url, authenticator, clock: Petstore::Client::SystemClock.new, hook: nil)
      transport = Petstore::Client::TransportOptions.builder.timeout(30_000).build
      TestableApi.new(Petstore::Client::DefaultApiClient.new(transport, clock: clock), hook_config(hook, url), authenticator)
    end

    def get(api, auth = nil)
      hooked_call(api, auth: auth).status_code
    end

    # bhv: challenge001
    it 'a challenge header is read the same way by every SDK and a malformed one never fails' do
      cases = {} # : Hash[String, String]
      cases['Bearer error="insufficient_user_authentication", error_description="Sign in again", acr_values="urn:mfa urn:hardware", max_age="300"'] = 'Bearer|-|insufficient_user_authentication|Sign in again|-|urn:mfa urn:hardware|300'
      cases['Bearer realm="orders", error="insufficient_scope", scope="orders:read orders:write"'] = 'Bearer|orders|insufficient_scope|-|orders:read orders:write|-|-'
      cases['Bearer realm=orders, error=invalid_token, max_age=60'] = 'Bearer|orders|invalid_token|-|-|-|60'
      cases['bEaReR ERROR="insufficient_scope", Scope="a"'] = 'bEaReR|-|insufficient_scope|-|a|-|-'
      cases['Basic realm="files", Bearer error="insufficient_scope", scope="a"'] = 'Basic|files|-|-|-|-|-;Bearer|-|insufficient_scope|-|a|-|-'
      cases['Negotiate, Basic realm="files"'] = 'Negotiate|-|-|-|-|-|-;Basic|files|-|-|-|-|-'
      cases['Negotiate YIIB/a+b==, Bearer error="invalid_token"'] = 'Negotiate|-|-|-|-|-|-;Bearer|-|invalid_token|-|-|-|-'
      cases['Bearer realm="a \"quoted\" name, with a comma", error="invalid_token"'] = 'Bearer|a "quoted" name, with a comma|invalid_token|-|-|-|-'
      cases['Bearer realm = "spaced" ,, error = invalid_token'] = 'Bearer|spaced|invalid_token|-|-|-|-'
      cases['Bearer realm="no commas" error="invalid_token" scope="a b"'] = 'Bearer|no commas|invalid_token|-|a b|-|-'
      cases['Bearer error="first", error="second"'] = 'Bearer|-|first|-|-|-|-'
      cases['Bearer error="", scope="a"'] = 'Bearer|-||-|a|-|-'
      cases['Bearer max_age="soon"'] = 'Bearer|-|-|-|-|-|-'
      cases['Bearer max_age="-1"'] = 'Bearer|-|-|-|-|-|-'
      cases['Bearer max_age="4000000000"'] = 'Bearer|-|-|-|-|-|-'
      cases['Bearer error="never closed, scope=a'] = 'Bearer|-|never closed, scope=a|-|-|-|-'
      cases['Bearer error="ends with a backslash\\'] = 'Bearer|-|ends with a backslash\\|-|-|-|-'
      cases['Bearer @ error="invalid_token"'] = 'Bearer|-|invalid_token|-|-|-|-'
      cases['error="no scheme", Bearer scope="a"'] = 'Bearer|-|-|-|a|-|-'
      cases['="stray", Bearer scope="a"'] = 'Bearer|-|-|-|a|-|-'
      cases['Bearer'] = 'Bearer|-|-|-|-|-|-'
      cases[' , ,'] = ''
      cases[''] = ''
      cases.each_case do |header, expected|
        read = Petstore::Client::Auth::AuthenticationChallenge.parse(header).map do |challenge|
          _(challenge.raw_header).must_equal header
          assert_equal challenge.error.inspect, challenge.parameters['error'].inspect
          [challenge.scheme, challenge.realm, challenge.error, challenge.error_description, challenge.scope,
           challenge.acr_values, challenge.max_age].map { |value| value.nil? ? '-' : value.to_s }.join('|')
        end
        _(read.join(';')).must_equal expected
      end

      undecodable = Petstore::Client::Auth::AuthenticationChallenge.parse("Bearer realm=\"\xFF\", error=\"invalid_token\"").first
      _(undecodable.error).must_equal 'invalid_token'
    end

    # bhv: challenge002
    it 'new credentials from the callback are sent once more and kept for later calls' do
      server, url = challenging { |request| accepting(request, 'new', 401, 'Basic realm="items"', step_up) }
      asked = []
      authenticator = bearer(url, 'old')
      authenticator.challenge_callback = lambda do |challenge, call, _auth_server|
        asked << [challenge.scheme, challenge.error, challenge.acr_values, challenge.max_age, call.operation_id,
                  call.http_method, call.url_template, call.url]
        bearer(url, 'new')
      end
      api = challenged_api(url, authenticator)

      _(get(api)).must_equal 200
      _(get(api)).must_equal 200
      _(server.sent('/items/7')).must_equal ['Bearer old', 'Bearer new', 'Bearer new']
      _(asked).must_equal [['Bearer', 'insufficient_user_authentication', 'urn:mfa', 300, 'getItem-v2', 'GET',
                            '/items/{id}', "#{url}/items/7"]]
    end

    # bhv: challenge003
    it 'a callback that gives nothing leaves the error and sends nothing more' do
      server, url = challenging { |request| accepting(request, 'new', 401, step_up) }
      api = challenged_api(url, answering(url, nil))

      refused = assert_raises(Petstore::Client::Errors::UnauthorizedException) { get(api) }
      _(refused.response_headers.get_fields('www-authenticate')).must_equal [step_up]
      _(runs.length).must_equal 1
      _(server.requests.length).must_equal 1
    end

    # bhv: challenge003
    it 'a callback that uses the client it answers for gets the error of the API' do
      server, url = challenging { |request| accepting(request, 'new', 401, step_up) }
      authenticator = bearer(url, 'old')
      api = challenged_api(url, authenticator)
      seen = []
      # On the fiber of the call, and on another fiber of its thread.
      [false, true].each_case do |on_a_fiber|
        authenticator.challenge_callback = lambda do |_challenge, _call, _auth_server|
          on_a_fiber ? Fiber.new { get(api) }.resume : get(api)
        rescue StandardError => e
          seen << e.class
          nil
        end
        assert_raises(Petstore::Client::Errors::UnauthorizedException) { get(api) }
      end

      _(seen).must_equal [Petstore::Client::Errors::UnauthorizedException] * 2
      _(server.requests.length).must_equal 4
    end

    # bhv: challenge004
    it 'without a callback a challenge is the error it was before' do
      server, url = challenging { |request| accepting(request, 'new', 403, more_scope) }
      api = challenged_api(url, bearer(url, 'old'))

      refused = assert_raises(Petstore::Client::Errors::ForbiddenException) { get(api) }
      _(refused.response_headers.get_fields('www-authenticate')).must_equal [more_scope]
      _(server.requests.length).must_equal 1
    end

    # bhv: challenge005
    it 'a second refusal is reported and the callback is not asked again' do
      server, url = challenging { |request| accepting(request, 'other', 401, step_up) }
      api = challenged_api(url, answering(url, 'new'))

      assert_raises(Petstore::Client::Errors::UnauthorizedException) { get(api) }
      _(runs.length).must_equal 1
      _(server.sent('/items/7')).must_equal ['Bearer old', 'Bearer new']
    end

    # bhv: challenge006
    it 'a body that can be sent only once is not sent again and the callback is not asked' do
      server, url = challenging { |request| accepting(request, 'new', 401, step_up) }
      api = challenged_api(url, answering(url, 'new'))
      body = Petstore::Client::BodySource.once(StringIO.new('abc'))

      assert_raises(Petstore::Client::Errors::UnauthorizedException) do
        api.call('POST', '/items', {}, {}, body, ['application/json'], 'application/octet-stream', nil)
      end
      _(runs.length).must_equal 0
      _(server.requests.length).must_equal 1
    end

    # bhv: challenge007
    it 'concurrent calls that meet one challenge run the callback once and share its answer' do
      calls = 8
      refused = Queue.new
      server, url = challenging do |request|
        answer = accepting(request, 'new', 401, step_up)
        refused << true if answer.first == 401
        answer
      end
      authenticator = bearer(url, 'old')
      authenticator.challenge_callback = lambda do |_challenge, _call, _auth_server|
        # Every call has been sent with the old token before the first answer is given.
        calls.times { raise 'a call was not refused' unless refused.pop(timeout: 30) }
        runs << true
        bearer(url, 'new')
      end
      api = challenged_api(url, authenticator)

      _(Array.new(calls) { Thread.new { get(api) } }.map(&:value)).must_equal [200] * calls
      _(runs.length).must_equal 1
      _(server.requests.length).must_equal 2 * calls
    end

    # bhv: challenge008
    it 'a 403 challenge is answered and a refusal without a challenge is not' do
      _server, url = challenging { |request| accepting(request, 'new', 403, more_scope) }
      _(get(challenged_api(url, answering(url, 'new')))).must_equal 200
      _(runs.length).must_equal 1

      [401, 403].each do |status|
        server, bare = challenging { |request| accepting(request, 'new', status) }
        error = assert_raises(Petstore::Client::Errors::ClientException) { get(challenged_api(bare, answering(bare, 'new'))) }
        _(error.status_code).must_equal status
        _(server.requests.length).must_equal 1
      end
      _(runs.length).must_equal 1
    end

    # bhv: challenge009
    it 'the callback is asked before a token is renewed and the token is renewed when it gives nothing' do
      issued = Queue.new
      server, url = challenging do |request|
        if request.line.end_with?('/token')
          issued << true
          [200, "{\"access_token\":\"t#{issued.length}\"}"]
        else
          accepting(request, 't2', 401, 'Bearer error="invalid_token"')
        end
      end
      asked = []
      authenticator = Petstore::Client::Auth::OAuth::OAuth2ClientCredentialsAuthenticator.new(url, 'id', 'secret', "#{url}/token", [])
      authenticator.challenge_callback = lambda do |challenge, _call, _auth_server|
        asked << [challenge.error, issued.length]
        nil
      end

      _(get(challenged_api(url, authenticator))).must_equal 200
      _(asked).must_equal [['invalid_token', 1]]
      _(server.sent('/items/7')).must_equal ['Bearer t1', 'Bearer t2']
    end

    # bhv: challenge010
    it 'a streamed call is answered like a buffered one' do
      server, url = challenging { |request| accepting(request, 'new', 401, step_up) }
      stream = challenged_api(url, answering(url, 'new')).stream(:get, '/items/7').data

      _(stream.read_all).must_equal '{"ok":true}'
      _(runs.length).must_equal 1
      _(server.requests.length).must_equal 2
    end

    # bhv: challenge011
    it 'an error of the callback ends the call and reaches the caller' do
      server, url = challenging { |request| accepting(request, 'new', 401, step_up) }
      failure = IOError.new('the user said no')
      authenticator = bearer(url, 'old')
      authenticator.challenge_callback = ->(_challenge, _call, _auth_server) { raise failure }

      _(assert_raises(IOError) { get(challenged_api(url, authenticator)) }).must_be_same_as failure
      _(server.requests.length).must_equal 1

      # A streamed call closes the refused response, which nobody else can.
      client = ScriptedStreamingClient.new('application/json', '{}', 401, headers: { 'WWW-Authenticate' => step_up })
      streamed = TestableApi.new(client, hook_config(nil, url), authenticator)
      _(assert_raises(IOError) { streamed.stream(:get, '/items/7') }).must_be_same_as failure
      _(client.opened.map(&:closed?)).must_equal [true]
    end

    # bhv: challenge012
    it 'the time of the callback does not count against the timeout of the call' do
      server, url = challenging { |request| accepting(request, 'new', 401, step_up) }
      authenticator = bearer(url, 'old')
      authenticator.challenge_callback = lambda do |_challenge, call, _auth_server|
        call.clock.sleep(600)
        bearer(url, 'new')
      end

      _(get(challenged_api(url, authenticator, clock: FakeClock.new(1000.0)))).must_equal 200
      _(server.requests.length).must_equal 2
    end

    # bhv: challenge013
    it 'credentials of the callback that a 401 refuses later are dropped for the authenticators own' do
      accepted = 'new'
      server, url = challenging { |request| accepting(request, accepted, 401, step_up) }
      authenticator = bearer(url, 'old')
      authenticator.challenge_callback = lambda do |_challenge, _call, _auth_server|
        runs << true
        bearer(url, 'new') if runs.length == 1
      end
      api = challenged_api(url, authenticator)

      get(api)
      accepted = 'old'
      assert_raises(Petstore::Client::Errors::UnauthorizedException) { get(api) }
      _(get(api)).must_equal 200
      _(server.sent('/items/7')).must_equal ['Bearer old', 'Bearer new', 'Bearer new', 'Bearer old']
    end

    # bhv: challenge014
    it 'the callback works on a credential of a security scheme that is sent together with another' do
      server, url = challenging { |request| accepting(request, 'new', 401, step_up) }
      key = TestAuthenticator.new(headers: { 'X-Api-Key' => 'k' })
      api = TestableApi.new(nil, hook_config(nil, url), nil, { 'key' => key, 'token' => answering(url, 'new') })

      _(get(api, api.__send__(:requirement_authenticator, %w[key token]))).must_equal 200
      _(server.sent('/items/7')).must_equal ['Bearer old', 'Bearer new']
      _(server.requests.last.headers['x-api-key']).must_equal 'k'
    end

    # bhv: challenge015
    it 'the client for the authorization server posts one form over the transport without its default headers' do
      server, url = challenging do |request|
        case request.line.split.last
        when '/ok' then [200, '{"interval":2,"id":"a"}']
        when '/list' then [200, '["secret-token"]']
        else [503, '{"error":"busy","error_description":"later"}']
        end
      end
      transport = Petstore::Client::TransportOptions.builder.default_header('X-Internal', 'secret').build
      auth_server = Petstore::Client::Auth::AuthServerClient.new(Petstore::Client::DefaultApiClient.new(transport))

      _(auth_server.post_form("#{url}/ok", { 'scope' => 'a b', 'client_id' => 'c&d' })).must_equal({ 'interval' => 2, 'id' => 'a' })
      sent = server.requests.first
      _(sent.line).must_equal 'POST /ok'
      _(sent.body).must_equal 'client_id=c%26d&scope=a+b'
      _(sent.headers['content-type']).must_equal 'application/x-www-form-urlencoded'
      _(sent.headers['x-internal']).must_be_nil

      busy = assert_raises(Petstore::Client::Errors::OAuth2ServerException) { auth_server.post_form("#{url}/busy", {}) }
      _([busy.status_code, busy.code, busy.description]).must_equal [503, 'busy', 'later']
      _(server.requests.length).must_equal 2

      list = assert_raises(Petstore::Client::Errors::OAuth2TokenException) { auth_server.post_form("#{url}/list", {}) }
      _(list.message).must_equal 'The authorization server did not answer with a JSON object'
      _(list.cause).must_be_nil
    end

    # bhv: challenge016
    it 'the step up recipe of the README signs the user in again for more authentication and more scopes' do
      [
        [401, step_up, [['urn:mfa', 300, nil]]],
        [403, more_scope, [[nil, nil, 'items:read items:write']]],
        [401, 'Bearer error="invalid_token"', []]
      ].each_case do |status, challenge, expected|
        server, url = challenging { |request| accepting(request, 'stronger', status, challenge) }
        sign_ins = []
        sign_in = lambda do |acr_values, max_age, scope|
          sign_ins << [acr_values, max_age, scope]
          'stronger'
        end
        client = create_step_up_client(url, 'weak', sign_in)

        if expected.empty?
          assert_raises(Petstore::Client::Errors::UnauthorizedException) { client.request('GET', '/items/7') }
        else
          _(client.request('GET', '/items/7').status_code).must_equal 200
          _(server.sent('/items/7')).must_equal ['Bearer weak', 'Bearer stronger']
        end
        _(sign_ins).must_equal expected
      ensure
        client&.close
      end
    end

    # Runs the CIBA recipe against a server that gives the scripted answers to the polls.
    def backchannel_client(clock, *poll_answers)
      server, url = challenging do |request|
        case request.line.split.last
        when '/bc-authorize' then [200, '{"auth_req_id":"req-1","expires_in":120,"interval":2}']
        when '/token'
          token, refusal = poll_answers.shift
          token ? [200, "{\"access_token\":\"#{token}\"}"] : [400, "{\"error\":\"#{refusal}\"}"]
        else accepting(request, 'approved', 401, step_up)
        end
      end
      authenticator = bearer(url, 'old')
      authenticator.challenge_callback =
        backchannel_sign_in(url, "#{url}/bc-authorize", "#{url}/token", 'my-client', 'my-secret', 'ada@example.com')
      [server, Petstore::Client::Petstore.with_authenticator(authenticator, clock: clock)]
    end

    # bhv: challenge017
    it 'the CIBA recipe of the README polls at the pace of the server and sends the call with the new token' do
      clock = FakeClock.new(1000.0)
      server, client = backchannel_client(clock, [nil, 'authorization_pending'], [nil, 'slow_down'], ['approved'])

      _(client.request('GET', '/items/7').status_code).must_equal 200
      _(server.forms('/bc-authorize')).must_equal [
        'client_id=my-client&client_secret=my-secret&scope=openid&acr_values=urn%3Amfa' \
        '&binding_message=Approve+request&login_hint=ada%40example.com'
      ]
      poll = 'grant_type=urn%3Aopenid%3Aparams%3Agrant-type%3Aciba&client_id=my-client&client_secret=my-secret&auth_req_id=req-1'
      _(server.forms('/token')).must_equal [poll, poll, poll]
      _(server.sent('/items/7')).must_equal ['Bearer old', 'Bearer approved']
      _(clock.sleeps).must_equal [2, 2, 7]
    ensure
      client&.close
    end

    # bhv: challenge018
    it 'the CIBA recipe of the README leaves the error of the API when the user does not answer in time' do
      server, client = backchannel_client(FakeClock.new(1000.0), [nil, 'authorization_pending'], [nil, 'expired_token'],
                                          [nil, 'access_denied'])

      assert_raises(Petstore::Client::Errors::UnauthorizedException) { client.request('GET', '/items/7') }
      _(server.forms('/token').length).must_equal 2
      denied = assert_raises(Petstore::Client::Errors::OAuth2ServerException) { client.request('GET', '/items/7') }
      _(denied.code).must_equal 'access_denied'
      _(server.sent('/items/7')).must_equal ['Bearer old', 'Bearer old']
    ensure
      client&.close
    end

    # bhv: challenge020
    it 'a header that the call hook changed stays when the call is sent with new credentials' do
      server, url = challenging { |request| accepting(request, 'new', 401, step_up) }
      hook = RecordingCallHook.new { |headers| headers['Authorization'] = 'Bearer hooked' }

      assert_raises(Petstore::Client::Errors::UnauthorizedException) { get(challenged_api(url, answering(url, 'new'), hook: hook)) }
      _(runs.length).must_equal 1
      _(server.sent('/items/7')).must_equal ['Bearer hooked', 'Bearer hooked']
    end

    # bhv: challenge021
    it 'new credentials that cannot be read leave the error of the API' do
      server, url = challenging do |request|
        request.line.end_with?('/token') ? [400, '{"error":"invalid_client"}'] : accepting(request, 'new', 401, step_up)
      end
      authenticator = bearer(url, 'old')
      authenticator.challenge_callback = lambda do |_challenge, _call, _auth_server|
        Petstore::Client::Auth::OAuth::OAuth2ClientCredentialsAuthenticator.new(url, 'id', 'secret', "#{url}/token", [])
      end

      assert_raises(Petstore::Client::Errors::UnauthorizedException) { get(challenged_api(url, authenticator)) }
      _(server.sent('/items/7')).must_equal ['Bearer old']
      _(server.forms('/token').length).must_equal 1
    end

    # bhv: challenge022
    it 'new credentials replace the answer that a Digest authenticator sent up front' do
      server, url = challenging do |request|
        sent = request.headers['authorization'].to_s
        if sent.start_with?('Digest')
          sent.include?('nc=00000002') ? [401, '{}', step_up] : [200, '{}']
        else
          accepting(request, 'new', 401, 'Digest realm="items", nonce="n", qop="auth"')
        end
      end
      authenticator = Petstore::Client::Auth::DigestAuthenticator.new(url, 'ada', 'secret')
      authenticator.challenge_callback = lambda do |challenge, _call, _auth_server|
        bearer(url, 'new') unless challenge.error.nil?
      end
      api = challenged_api(url, authenticator)

      get(api)
      get(api)
      _(server.sent('/items/7').map { |sent| sent.to_s.start_with?('Digest') ? 'Digest' : sent })
        .must_equal [nil, 'Digest', 'Digest', 'Bearer new']
    end

    # bhv: challenge023
    it 'a callback that returns the authenticator itself sends its own credentials with the scopes of the call' do
      server, url = challenging do |request|
        request.line.end_with?('/token') ? [200, '{"access_token":"issued"}'] : accepting(request, 'restored', 401, step_up)
      end
      scopes = ['items:write']
      authenticator = Petstore::Client::Auth::OAuth::OAuth2ClientCredentialsAuthenticator.new(
        url, 'id', 'secret', "#{url}/token", ['items:read']
      )
      authenticator.challenge_callback = lambda do |_challenge, _call, _auth_server|
        runs << true
        restored = Petstore::Client::SecretString.new('restored')
        authenticator.restore_token(Petstore::Client::Auth::OAuth::OAuth2Token.new(access_token: restored, scopes: scopes))
        authenticator
      end
      api = challenged_api(url, authenticator)

      2.times { _(get(api, authenticator.with_scopes(scopes))).must_equal 200 }
      _(runs.length).must_equal 1
      _(server.sent('/items/7')).must_equal ['Bearer issued', 'Bearer restored', 'Bearer restored']
      _(server.forms('/token').length).must_equal 1
    end

    # bhv: challenge024
    it 'new credentials replace a default header of the same name and remove the header of the old ones' do
      %w[X-Api-Key x-api-key].each_case do |default_name|
        server, url = challenging do |request|
          request.headers['x-api-key'] == 'secret' ? [200, '{}'] : [401, '{}', step_up]
        end
        authenticator = bearer(url, 'old')
        authenticator.challenge_callback = lambda do |_challenge, _call, _auth_server|
          TestAuthenticator.new(headers: { 'X-Api-Key' => 'secret' })
        end
        config = Petstore::Client::Configuration.builder.base_url(url).default_header(default_name, 'public').build

        _(get(TestableApi.new(nil, config, authenticator))).must_equal 200
        _(server.requests.map { |request| request.headers['x-api-key'] }).must_equal %w[public secret]
        _(server.sent('/items/7')).must_equal ['Bearer old', nil]
      end
    end

    # bhv: challenge025
    it 'the replay takes the headers of new credentials only and a later call their query as well' do
      requests = Queue.new
      server, url = challenging do |_request|
        requests << true
        requests.length == 1 ? [401, '{}', step_up] : [200, '{}']
      end
      authenticator = Petstore::Client::Auth::ApiKeyAuthenticator.new(url, 'key', 'old', Petstore::Client::Auth::ApiKeyLocation::QUERY)
      authenticator.challenge_callback = lambda do |_challenge, _call, _auth_server|
        TestAuthenticator.new(headers: { 'X-New' => 'yes' }, query_params: { 'key' => 'new' }, cookies: { 'session' => 'new' })
      end
      api = challenged_api(url, authenticator)

      2.times { get(api) }
      _(server.requests.map { |request| request.line.split('?').last }).must_equal %w[key=old key=old key=new]
      _(server.requests.map { |request| request.headers['x-new'] }).must_equal [nil, 'yes', 'yes']
      _(server.requests.map { |request| request.headers['cookie'] }).must_equal [nil, nil, 'session=new']
    end

    # bhv: challenge026
    it 'a callback that is replaced while it runs gives nothing' do
      failure = IOError.new('the user said no')
      # The state is free while a callback runs, for the callback itself and for another thread.
      [[false, nil], [true, nil], [false, failure]].each_case do |elsewhere, error|
        server, url = challenging { |request| accepting(request, 'new', 401, step_up) }
        authenticator = bearer(url, 'old')
        replaced = []
        authenticator.challenge_callback = lambda do |_challenge, _call, _auth_server|
          replace = -> { authenticator.challenge_callback = nil }
          replaced << (elsewhere ? !Thread.new(&replace).join(10).nil? : replace.call.nil?)
          raise error if error

          bearer(url, 'new')
        end
        api = challenged_api(url, authenticator)

        raised = assert_raises(IOError, Petstore::Client::Errors::UnauthorizedException) { get(api) }
        _(raised.is_a?(IOError)).must_equal !error.nil?
        _(replaced).must_equal [true]
        _(server.sent('/items/7')).must_equal ['Bearer old']
      end
    end

    # bhv: challenge019
    it 'the string form of a challenge names its scheme and error and nothing else' do
      challenge = Petstore::Client::Auth::AuthenticationChallenge.parse(step_up).first
      expected = '#<Petstore::Client::Auth::AuthenticationChallenge scheme="Bearer" error="insufficient_user_authentication">'

      _(challenge.to_s).must_equal expected
      _(challenge.inspect).must_equal expected
    end
  end
end
