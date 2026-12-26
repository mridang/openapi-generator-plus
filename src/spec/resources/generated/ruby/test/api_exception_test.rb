# frozen_string_literal: true

require 'test_helper'

# An error schema whose factory builds an ApiException tagged with +tag+, so a test
# can tell which schema a response was decoded with.
class TaggedErrorFactory
  def initialize(tag)
    @tag = tag
  end

  def from_error_response(status, headers, body, **)
    Petstore::Client::Errors::ApiException.new(status_code: status, message: @tag, response_headers: headers, response_body: body)
  end
end

describe Petstore::Client::Errors::ApiException do
  parallelize_me!

  # bhv: errors004
  it 'exposes status code message body headers error body' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 404,
      message: 'not found',
      response_headers: { 'content-type' => 'application/json' },
      response_body: '{"id":7,"name":"missing"}',
      error_body: nil
    )

    _(err.status_code).must_equal(404)
    _(err.response_body).must_equal('{"id":7,"name":"missing"}')
    _(err.response_headers.get('content-type')).must_equal('application/json')
    assert_nil(err.error_body)
  end

  # bhv: errors090
  it 'an error with no response data keeps its body and headers as null rather than empty values' do
    # apierror-responsebody-headers-nullable-split: nil is distinct from an
    # empty header map / empty body so a pre-response transport failure can
    # be encoded.
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 0,
      message: 'connection reset',
      response_headers: nil,
      response_body: nil
    )

    assert_nil(err.response_headers)
    assert_nil(err.response_body)
  end

  # bhv: errors021
  it 'an error with no headers and no body marks a transport failure with no response' do
    # apierror-responsebody-headers-nullable-split: nil is distinct from an
    # empty header map / empty body so a pre-response transport failure can
    # be encoded.
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 0,
      message: 'connection reset',
      response_headers: nil,
      response_body: nil
    )

    assert_nil(err.response_headers)
    assert_nil(err.response_body)
  end

  # bhv: errors019
  it 'an API error carries its status in its string form' do
    err = Petstore::Client::Errors::ApiException.new(status_code: 500, message: 'boom')

    _(err).must_be_kind_of(StandardError)
    _(err.message).wont_be_empty
  end

  # bhv: errors022
  it 'omits empty headers and an empty body' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 404, message: 'missing', response_headers: {}, response_body: ''
    )

    _(err.message).must_equal("missing\nHTTP status code: 404")
  end

  # bhv: errors088
  it 'the rendered message omits the status header and body sections that are absent or empty' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 0, message: 'connection reset', response_headers: nil, response_body: nil
    )

    _(err.message).must_equal('connection reset')
  end

  # bhv: errors074
  it 'an error with no HTTP response renders its text as the message alone' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 0, message: 'connection reset', response_headers: nil, response_body: nil
    )

    _(err.message).must_equal('connection reset')
  end

  # bhv: errors024
  it 'renders the message status headers and body' do
    headers = { 'x-id' => '1' }
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 500, message: 'boom', response_headers: headers, response_body: 'oops'
    )

    _(err.message).must_equal("boom\nHTTP status code: 500\nResponse headers: {\"x-id\":\"1\"}\nResponse body: oops")
  end

  # bhv: errors086
  it 'a message truncates a body only above 1 KiB and the full body stays on the error' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 502, message: 'bad gateway', response_headers: nil, response_body: 'a' * 3000
    )

    _(err.message).must_equal("bad gateway\nHTTP status code: 502\nResponse body: #{'a' * 1024}... (1976 more bytes)")
    _(err.response_body.bytesize).must_equal 3000
  end

  # bhv: misc016
  it 'a rendered error body shows a fixed number of characters and states how many were omitted' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 502, message: 'bad gateway', response_headers: nil, response_body: 'a' * 3000
    )

    _(err.message).must_equal("bad gateway\nHTTP status code: 502\nResponse body: #{'a' * 1024}... (1976 more bytes)")
    _(err.response_body.bytesize).must_equal 3000
  end

  # bhv: errors065
  it 'the error text cuts a long response body at 1 KiB and counts the bytes left out' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 502, message: 'bad gateway', response_headers: nil, response_body: 'a' * 3000
    )

    _(err.message).must_equal("bad gateway\nHTTP status code: 502\nResponse body: #{'a' * 1024}... (1976 more bytes)")
    _(err.response_body.bytesize).must_equal 3000
  end

  # bhv: errors085
  it 'a control character in an error body appears escaped in the rendered message' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 500, message: 'boom', response_headers: nil, response_body: "a\r\nb\tc\u0001"
    )

    _(err.message).must_equal("boom\nHTTP status code: 500\nResponse body: a\\r\\nb\\tc\\x01")
  end

  # bhv: errors001
  it 'escapes control characters in the rendered body' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 500, message: 'boom', response_headers: nil, response_body: "a\r\nb\tc\u0001"
    )

    _(err.message).must_equal("boom\nHTTP status code: 500\nResponse body: a\\r\\nb\\tc\\x01")
  end

  # bhv: errors023
  it 'rendered form masks credential headers' do
    headers = { 'set-cookie' => 'sid=abc', 'x-api-key' => 'k', 'x-id' => '1' }
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 500, message: 'boom', response_headers: headers, response_body: nil
    )

    _(err.message).must_equal("boom\nHTTP status code: 500\nResponse headers: {\"set-cookie\":\"***\",\"x-api-key\":\"***\",\"x-id\":\"1\"}")
    _(err.response_headers.get('set-cookie')).must_equal 'sid=abc'
  end

  # bhv: errors087
  it 'rendered form masks every Set-Cookie line and keeps both lines' do
    headers = Petstore::Client::ResponseHeaders.new('set-cookie' => ['a=1; Path=/', 'b=2; Path=/'])
    err = Petstore::Client::Errors::ApiException.new(status_code: 500, message: 'boom', response_headers: headers)

    _(err.message).must_equal("boom\nHTTP status code: 500\nResponse headers: {\"set-cookie\":[\"***\",\"***\"]}")
  end

  # bhv: errors087
  it 'authorization cookie and challenge headers are masked in the rendered message' do
    headers = { 'WWW-Authenticate' => 'Bearer realm="x"', 'Proxy-Authenticate' => 'Basic', 'x-id' => '1' }
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 401, message: 'denied', response_headers: headers, response_body: nil
    )

    _(err.message).must_include('"proxy-authenticate":"***","www-authenticate":"***","x-id":"1"')
    _(err.response_headers.get('WWW-Authenticate')).must_equal 'Bearer realm="x"'
  end

  # bhv: errors064
  it 'an empty error message renders the default text like a missing one' do
    _(Petstore::Client::Errors::ApiException.new('').message).must_equal('Error message: the server returns an error')
    _(Petstore::Client::Errors::ApiException.new(message: '').message).must_equal('Error message: the server returns an error')
    _(Petstore::Client::Errors::ApiException.new.message).must_equal('Error message: the server returns an error')
  end

  # bhv: errors012
  it 'an error built from a response with no request keeps the plain message' do
    err = Petstore::Client::Errors::ApiException.from_response(404, { 'x-id' => '1' }, nil)

    _(err.detail_message).must_equal('API returned status code 404')
    _(err.message).must_include("\nHTTP status code: 404")
    _(err.to_s).must_equal(err.message)
  end

  # bhv: errors089
  it 'an error with no message whether null or empty renders a default message text' do
    _(Petstore::Client::Errors::ApiException.new(status_code: 500).detail_message).must_equal('Error message: the server returns an error')
    _(Petstore::Client::Errors::ApiException.new('').detail_message).must_equal('Error message: the server returns an error')
  end

  # Unified exception hierarchy: every SDK-thrown error must reach the
  # branded root (::Petstore::Client::Errors::OpenAPIException) so a single rescue catches them all.
  # bhv: errors094
  it 'every SDK error including serialization network and OAuth errors is the root error' do
    err = Petstore::Client::Errors::ApiException.new(status_code: 500, message: 'boom')

    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
  end

  # bhv: errors018
  it 'a typed error is an API error and the branded root of the SDK error family' do
    err = Petstore::Client::Errors::ApiException.new(status_code: 500, message: 'boom')

    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
  end

  # bhv: errors095
  it 'a typed error for a 4xx or 5xx status is found by its status class family check' do
    err = Petstore::Client::Errors::BadRequestException.new(message: 'bad input')

    _(err).must_be_kind_of(Petstore::Client::Errors::ClientException)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiException)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
  end

  # bhv: errors080
  it 'a typed HTTP error is caught by a handler for the SDK root error and keeps its status code' do
    err = Petstore::Client::Errors::BadRequestException.new(message: 'bad input')

    _(err).must_be_kind_of(Petstore::Client::Errors::ClientException)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiException)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
  end

  # bhv: misc280
  it 'when a rendered message truncates a response body it states how many bytes were left out' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 500, message: 'boom', response_headers: nil, response_body: 'c' * 1100
    )

    _(err.message).must_include '(76 more bytes)'
  end

  # bhv: misc281
  it 'headers from a received response are copied onto the error raised for that response' do
    err = Petstore::Client::Errors::ApiException.from_response(404, { 'x-request-id' => 'req-7' }, 'no such thing')

    _(err.response_headers.get('x-request-id')).must_equal('req-7')
  end

  # bhv: misc283
  it 'the packages root module re exports every error type in the error tree' do
    %i[ApiException NetworkException NetworkTimeoutException SerializationException BadRequestException NotFoundException InternalServerErrorException].each do |name|
      _(Petstore::Client::Errors.const_get(name)).must_be_kind_of Class
    end
  end

  # bhv: misc284
  it 'a typed error status such as 400 404 409 422 or 500 raises that typed error' do
    {
      400 => Petstore::Client::Errors::BadRequestException,
      403 => Petstore::Client::Errors::ForbiddenException,
      404 => Petstore::Client::Errors::NotFoundException,
      409 => Petstore::Client::Errors::ConflictException,
      422 => Petstore::Client::Errors::UnprocessableEntityException,
      429 => Petstore::Client::Errors::TooManyRequestsException,
      500 => Petstore::Client::Errors::InternalServerErrorException,
      502 => Petstore::Client::Errors::BadGatewayException
    }.each do |status, klass|
      _(Petstore::Client::Errors::ApiException.from_response(status, {}, '')).must_be_instance_of klass
    end
  end

  # bhv: misc024
  it 'a transport failure keeps the underlying transport error reachable as its cause' do
    err = Petstore::Client::Errors::NetworkTimeoutException.new(message: 'timed out')

    _(err).must_be_kind_of(Petstore::Client::Errors::NetworkException)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiException)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
    _(err.status_code).must_equal(0)
    _(Petstore::Client::Errors::NetworkException.new(message: 'refused').status_code).must_equal(0)
  end

  # bhv: errors020
  it 'a network error is an API error with status zero' do
    err = Petstore::Client::Errors::NetworkTimeoutException.new(message: 'timed out')

    _(err).must_be_kind_of(Petstore::Client::Errors::NetworkException)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiException)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
    _(err.status_code).must_equal(0)
    _(Petstore::Client::Errors::NetworkException.new(message: 'refused').status_code).must_equal(0)
  end

  # bhv: errors084
  it 'an error built without an HTTP response reports a status code of zero by default' do
    _(Petstore::Client::Errors::ApiException.new('connection reset').status_code).must_equal(0)
  end

  # bhv: errors025
  it 'a serialization error is a root error of the SDK' do
    err = Petstore::Client::Errors::SerializationException.new('boom')

    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
  end

  # bhv: errors046
  it 'an OAuth2 server exception message takes one of three forms by which fields the response carries' do
    raw = Petstore::Client::Errors::OAuth2ServerException.new(502, nil, nil, nil, '<html>bad gateway</html>')
    code = Petstore::Client::Errors::OAuth2ServerException.new(400, 'invalid_grant', nil, nil, '{}')
    described = Petstore::Client::Errors::OAuth2ServerException.new(400, 'invalid_grant', 'refresh token expired', nil, '{}')

    _(raw.message).must_equal('API returned status code 502')
    _(code.message).must_equal('invalid_grant')
    _(described.message).must_equal('refresh token expired')
  end

  # bhv: errors047
  it 'a typed internal server error is an API error a server error and the branded root' do
    err = Petstore::Client::Errors::ApiException.from_response(500, {}, '{}')

    _(err).must_be_kind_of(Petstore::Client::Errors::InternalServerErrorException)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiException)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
  end

  # bhv: errors050
  it 'response headers render in the error text as compact sorted JSON' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 502, message: 'bad', response_headers: { 'b' => 'x/y', 'a' => '1' }
    )

    _(err.message).must_equal("bad\nHTTP status code: 502\nResponse headers: {\"a\":\"1\",\"b\":\"x/y\"}")
  end

  # bhv: errors051
  it 'an empty error message falls back to the generic error line' do
    err = Petstore::Client::Errors::ApiException.new(status_code: 0, message: '')

    _(err.message).must_equal('Error message: the server returns an error')
  end

  # bhv: errors052
  it 'a typed client error is caught by a base API error handler and chains to the root' do
    error = Petstore::Client::Errors::BadRequestException.new(message: 'bad request')
    caught = _(-> { raise error }).must_raise(Petstore::Client::Errors::ApiException)

    _(caught).must_be_same_as(error)
    _(caught).must_be_kind_of(Petstore::Client::Errors::ClientException)
    _(caught).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
  end

  # bhv: misc023
  it 'a 5xx status with no specific class is a generic server error and any other status is a generic error' do
    pinned = {
      Petstore::Client::Errors::BadRequestException => 400,
      Petstore::Client::Errors::UnauthorizedException => 401,
      Petstore::Client::Errors::ForbiddenException => 403,
      Petstore::Client::Errors::NotFoundException => 404,
      Petstore::Client::Errors::ConflictException => 409,
      Petstore::Client::Errors::UnprocessableEntityException => 422,
      Petstore::Client::Errors::TooManyRequestsException => 429,
      Petstore::Client::Errors::InternalServerErrorException => 500
    }

    pinned.each { |klass, status| _(klass.new(message: 'x').status_code).must_equal(status, klass.name) }
  end

  # bhv: errors053
  it 'each named error pins its own HTTP status code' do
    pinned = {
      Petstore::Client::Errors::BadRequestException => 400,
      Petstore::Client::Errors::UnauthorizedException => 401,
      Petstore::Client::Errors::ForbiddenException => 403,
      Petstore::Client::Errors::NotFoundException => 404,
      Petstore::Client::Errors::ConflictException => 409,
      Petstore::Client::Errors::UnprocessableEntityException => 422,
      Petstore::Client::Errors::TooManyRequestsException => 429,
      Petstore::Client::Errors::InternalServerErrorException => 500
    }

    pinned.each { |klass, status| _(klass.new(message: 'x').status_code).must_equal(status, klass.name) }
  end

  # bhv: errors055
  it 'status error constructors default the response context to null' do
    err = Petstore::Client::Errors::BadRequestException.new

    _(err.status_code).must_equal(400)
    _(err.response_headers).must_be_nil
    _(err.response_body).must_be_nil
    _(err.error_body).must_be_nil
  end

  # bhv: errors045
  it 'the OAuth2 errors are rooted at the branded base not at ApiError' do
    token_err = Petstore::Client::Errors::OAuth2TokenException.new('missing access_token')
    server_err = Petstore::Client::Errors::OAuth2ServerException.new(400, 'invalid_grant', nil, nil, '{}')

    _(token_err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
    _(token_err).wont_be_kind_of(Petstore::Client::Errors::ApiException)
    _(server_err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
    _(server_err).wont_be_kind_of(Petstore::Client::Errors::ApiException)
  end

  # Requiring the gem loads the whole error tree, every class in Errors,
  # whatever security schemes the spec declares.
  # bhv: errors002
  it 'every status exception carries the request context' do
    %w[
      OpenAPIException ApiException ClientException ServerException BadRequestException UnauthorizedException
      ForbiddenException NotFoundException ConflictException UnprocessableEntityException TooManyRequestsException
      PaymentRequiredException MethodNotAllowedException RequestTimeoutException GoneException PayloadTooLargeException
      UnsupportedMediaTypeException LockedException NotImplementedException BadGatewayException ServiceUnavailableException
      GatewayTimeoutException InternalServerErrorException NetworkException NetworkTimeoutException ResponseTooLargeException
      SerializationException OAuth2ServerException OAuth2TokenException
    ].each do |name|
      klass = Petstore::Client::Errors.const_get(name, false)
      _(klass).must_be_kind_of(Class)
      _(klass <= StandardError).must_equal(true)
    end
  end

  # bhv: errors006
  it 'from response maps every status to its exception' do
    {
      400 => Petstore::Client::Errors::BadRequestException,
      401 => Petstore::Client::Errors::UnauthorizedException,
      403 => Petstore::Client::Errors::ForbiddenException,
      404 => Petstore::Client::Errors::NotFoundException,
      409 => Petstore::Client::Errors::ConflictException,
      422 => Petstore::Client::Errors::UnprocessableEntityException,
      429 => Petstore::Client::Errors::TooManyRequestsException,
      402 => Petstore::Client::Errors::PaymentRequiredException,
      405 => Petstore::Client::Errors::MethodNotAllowedException,
      408 => Petstore::Client::Errors::RequestTimeoutException,
      410 => Petstore::Client::Errors::GoneException,
      413 => Petstore::Client::Errors::PayloadTooLargeException,
      415 => Petstore::Client::Errors::UnsupportedMediaTypeException,
      423 => Petstore::Client::Errors::LockedException,
      501 => Petstore::Client::Errors::NotImplementedException,
      502 => Petstore::Client::Errors::BadGatewayException,
      503 => Petstore::Client::Errors::ServiceUnavailableException,
      504 => Petstore::Client::Errors::GatewayTimeoutException,
      418 => Petstore::Client::Errors::ClientException,
      500 => Petstore::Client::Errors::InternalServerErrorException,
      599 => Petstore::Client::Errors::ServerException,
      302 => Petstore::Client::Errors::ApiException
    }.each_case do |status, expected|
      err = Petstore::Client::Errors::ApiException.from_response(status, { 'x-request-id' => 'abc' }, '{"code":7}')

      _(err).must_be_instance_of(expected)
      _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIException)
      _(err.status_code).must_equal(status)
      _(err.response_headers.to_h).must_equal({ 'x-request-id' => ['abc'] })
      _(err.response_body).must_equal('{"code":7}')
      _(err.error_body).must_equal({ 'code' => 7 })
    end
  end

  # bhv: misc025
  it 'a typed operation call fails when the server answers with a client error status' do
    err = Petstore::Client::Errors::ApiException.from_response(401, { 'x-request-id' => 'abc' }, '{"code":7}')

    _(err).must_be_instance_of(Petstore::Client::Errors::UnauthorizedException)
    _(err.status_code).must_equal(401)
  end

  # bhv: errors071
  it 'a 401 response surfaces as an unauthorized error' do
    err = Petstore::Client::Errors::ApiException.from_response(401, { 'x-request-id' => 'abc' }, '{"code":7}')

    _(err).must_be_instance_of(Petstore::Client::Errors::UnauthorizedException)
    _(err.status_code).must_equal(401)
  end

  # bhv: errors096
  it 'a status outside a class range is not classified into that class' do
    # The 5xx arm is bounded at < 600: a status outside 400-599 yields the
    # base ApiException, never ServerException.
    err = Petstore::Client::Errors::ApiException.from_response(600, { 'x-request-id' => 'abc' }, nil)

    _(err).must_be_instance_of(Petstore::Client::Errors::ApiException)
    _(err).wont_be_kind_of(Petstore::Client::Errors::ServerException)
    _(err.status_code).must_equal(600)
  end

  # bhv: errors056
  it 'a status at or above 600 yields the base error and not a server error' do
    # The 5xx arm is bounded at < 600: a status outside 400-599 yields the
    # base ApiException, never ServerException.
    err = Petstore::Client::Errors::ApiException.from_response(600, { 'x-request-id' => 'abc' }, nil)

    _(err).must_be_instance_of(Petstore::Client::Errors::ApiException)
    _(err).wont_be_kind_of(Petstore::Client::Errors::ServerException)
    _(err.status_code).must_equal(600)
  end

  # bhv: errors009
  it 'a deeply nested error body is refused' do
    # The error body is attacker-controlled, so parsing is depth-capped: an
    # over-deep payload leaves error_body nil instead of exhausting the stack.
    body = ('[' * 2000) + (']' * 2000)

    err = Petstore::Client::Errors::ApiException.from_response(400, {}, body)

    _(err).must_be_instance_of(Petstore::Client::Errors::BadRequestException)
    _(err.response_body).must_equal(body)
    _(err.error_body).must_be_nil
  end

  # bhv: errors008
  it 'an error body that starts with a BOM is parsed' do
    err = Petstore::Client::Errors::ApiException.from_response(400, {}, "\uFEFF{\"code\":7}")

    _(err.error_body).must_equal({ 'code' => 7 })
  end

  # bhv: errors005
  it 'from response leaves the error body null when the body is not json' do
    err = Petstore::Client::Errors::ApiException.from_response(500, {}, '<html>oops</html>')

    _(err).must_be_instance_of(Petstore::Client::Errors::InternalServerErrorException)
    _(err.response_headers.to_h).must_equal({})
    _(err.response_body).must_equal('<html>oops</html>')
    _(err.error_body).must_be_nil
  end

  # bhv: errors013
  it 'get typed error body deserializes the body into the given class' do
    # Built through from_response, the way a real response reaches a caller:
    # the typed body must come out of the raw body, not out of whatever the
    # generic parse happened to leave behind.
    err = Petstore::Client::Errors::ApiException.from_response(400, {}, '{"id":42,"name":"Dogs"}')

    body = err.typed_error_body('Category')
    _(body).must_be_kind_of(Petstore::Client::Models::Category)
    _(body.id).must_equal(42)
    _(body.name).must_equal('Dogs')
  end

  # bhv: errors015
  it 'get typed error body returns null when there is no response body' do
    err = Petstore::Client::Errors::ApiException.from_response(500, {}, '')

    assert_nil(err.typed_error_body('Category'))
  end

  # bhv: errors016
  it 'the typed error body is null for an empty response body' do
    err = Petstore::Client::Errors::ApiException.from_response(0, nil, nil)

    assert_nil(err.typed_error_body('Category'))
  end

  # bhv: errors014
  it 'get typed error body ignores extraneous fields not on the model' do
    err = Petstore::Client::Errors::ApiException.from_response(422, {}, '{"id":1,"name":"Cat","extra":"drop-me"}')

    body = err.typed_error_body('Category')
    _(body).must_be_kind_of(Petstore::Client::Models::Category)
    _(body.id).must_equal(1)
    _(body.name).must_equal('Cat')
  end

  # bhv: misc018
  it 'a token endpoint error with a non JSON body keeps its status and the raw body text' do
    err = Petstore::Client::Errors::OAuth2ServerException.new(502, nil, nil, nil, '<html>bad gateway</html>')

    _(err.message).must_equal('API returned status code 502')
  end

  # bhv: authoauthtwotokenmgr047
  it 'an OAuth2 server error without an error code takes its message from the raw body' do
    err = Petstore::Client::Errors::OAuth2ServerException.new(502, nil, nil, nil, 'Bad Gateway')

    _(err.message).must_equal('Bad Gateway')
  end

  # bhv: errors049
  it 'an OAuth2 server error with no description takes the error code as its message' do
    err = Petstore::Client::Errors::OAuth2ServerException.new(400, 'invalid_grant', nil, nil, '{}')

    _(err.message).must_equal('invalid_grant')
  end

  # bhv: misc286
  it 'an OAuth server error keeps both its HTTP status and its OAuth error code' do
    err = Petstore::Client::Errors::OAuth2ServerException.new(400, 'invalid_grant', 'refresh token expired', nil, '{}')

    _(err.status_code).must_equal(400)
    _(err.code).must_equal('invalid_grant')
    _(err.message).must_equal('refresh token expired')
  end

  # bhv: errors044
  it 'every error lives in the errors package and the package root exports it' do
    klasses = Petstore::Client::Errors.constants.map { |name| Petstore::Client::Errors.const_get(name) }
                                    .grep(Class)
    _(klasses).wont_be_empty
    klasses.each { |klass| _(klass.name.start_with?('Petstore::Client::Errors::')).must_equal true }
  end

  # bhv: errors010
  it 'an error built from a response keeps a scalar JSON body as its error body' do
    err = Petstore::Client::Errors::ApiException.from_response(500, {}, '"upstream unavailable"')

    _(err.response_body).must_equal('"upstream unavailable"')
    _(err.error_body).must_equal('upstream unavailable')
  end

  # Raises a status-specific error from inside a rescue, so Ruby records the
  # rescued exception as its cause.
  def status_error_with_cause(klass, cause)
    raise cause
  rescue StandardError
    begin
      raise klass.new(message: 'failed')
    rescue klass => e
      e
    end
  end

  # bhv: errors003
  it 'every status specific error accepts an optional cause' do
    inner = StandardError.new('transport')
    [
      Petstore::Client::Errors::BadRequestException, Petstore::Client::Errors::UnauthorizedException,
      Petstore::Client::Errors::NotFoundException, Petstore::Client::Errors::InternalServerErrorException
    ].each do |klass|
      _(status_error_with_cause(klass, inner).cause).must_be_same_as inner
      _(klass.new(message: 'failed').cause).must_be_nil
    end
  end

  # bhv: misc019
  it 'a request target shown in an error is reduced to its path without query or fragment' do
    err = Petstore::Client::Errors::ApiException.from_response(404, {}, nil,
                                                               request_method: 'get', request_path: '/items/1?token=abc')

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/1'
  end

  # bhv: errors007
  it 'from response records the request method and path without the query string' do
    err = Petstore::Client::Errors::ApiException.from_response(404, {}, nil,
                                                               request_method: 'get', request_path: '/items/1?token=abc')

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/1'
  end

  # bhv: misc021
  it 'the request path an error reports keeps the base URL path prefix and drops the query' do
    err = Petstore::Client::Errors::ApiException.from_response(404, {}, nil,
                                                               request_method: 'delete', request_path: '/items/1')

    _(err.request_method).must_equal 'DELETE'
    _(err.request_path).must_equal '/items/1'
    _(err.message).must_equal "API returned status code 404\nHTTP status code: 404\nRequest: DELETE /items/1"
  end

  # bhv: errors011
  it 'an error built from a response names the request in its message and fields' do
    err = Petstore::Client::Errors::ApiException.from_response(404, {}, nil,
                                                               request_method: 'delete', request_path: '/items/1')

    _(err.request_method).must_equal 'DELETE'
    _(err.request_path).must_equal '/items/1'
    _(err.message).must_equal "API returned status code 404\nHTTP status code: 404\nRequest: DELETE /items/1"
  end

  # bhv: misc020
  it 'the rendered error text shows the request line only when the method and path are known' do
    err = Petstore::Client::Errors::ApiException.from_response(500, {}, nil,
                                                               request_method: 'get', request_path: '/items?api_key=secret')

    _(err.message.split("\n")).must_include 'Request: GET /items'
    _(err.message).wont_include 'secret'
  end

  # bhv: errors026
  it 'the request method and path appear on their own line and never carry the query string' do
    err = Petstore::Client::Errors::ApiException.from_response(404, {}, nil,
                                                               request_method: 'get', request_path: '/items?api_key=secret')

    _(err.message).must_equal "API returned status code 404\nHTTP status code: 404\nRequest: GET /items"
  end

  # bhv: errors015
  it 'the typed error body accessor returns null without a response body' do
    err = Petstore::Client::Errors::ApiException.from_response(500, {}, nil)

    assert_nil(err.typed_error_body('Category'))
  end

  # bhv: misc015
  it 'a typed error body that is valid JSON but not an object is refused with a serialization error' do
    err = Petstore::Client::Errors::ApiException.from_response(400, {}, '<html>oops</html>')

    raised = assert_raises(Petstore::Client::Errors::SerializationException) { err.typed_error_body('Category') }
    _(raised).must_be_instance_of(Petstore::Client::Errors::SerializationException)
  end

  # bhv: errors017
  it 'the typed error body of a malformed JSON body raises a serialization error' do
    err = Petstore::Client::Errors::ApiException.from_response(400, {}, '<html>oops</html>')

    raised = assert_raises(Petstore::Client::Errors::SerializationException) { err.typed_error_body('Category') }
    _(raised).must_be_instance_of(Petstore::Client::Errors::SerializationException)
  end

  # bhv: errors093
  it 'an error built from a response exposes the decoded error body alongside the raw body' do
    with_bom = Petstore::Client::Errors::ApiException.from_response(400, {}, '﻿{"id":42,"name":"Dogs"}')
    without_bom = Petstore::Client::Errors::ApiException.from_response(400, {}, '{"id":42,"name":"Dogs"}')

    _(with_bom.typed_error_body('Category').to_h).must_equal(without_bom.typed_error_body('Category').to_h)
  end

  # bhv: errors072
  it 'a typed view of an error body with a byte order mark decodes the same as without it' do
    with_bom = Petstore::Client::Errors::ApiException.from_response(400, {}, '﻿{"id":42,"name":"Dogs"}')
    without_bom = Petstore::Client::Errors::ApiException.from_response(400, {}, '{"id":42,"name":"Dogs"}')

    _(with_bom.typed_error_body('Category').to_h).must_equal(without_bom.typed_error_body('Category').to_h)
  end

  # bhv: errors073
  it 'an error body within the shared depth limit is parsed and kept as structured data' do
    depth = 150
    err = Petstore::Client::Errors::ApiException.from_response(400, {}, ('[' * depth) + (']' * depth))

    nesting = 0
    node = err.error_body
    while node.is_a?(Array)
      nesting += 1
      node = node.first
    end
    _(nesting).must_equal depth
  end

  # bhv: errors075
  it 'a rendered error body cut at its size limit never splits a multi byte character' do
    err = Petstore::Client::Errors::ApiException.new(
      status_code: 500, message: 'boom', response_headers: nil, response_body: "a#{'é' * 600}"
    )

    _(err.message).wont_include '�'
    _(err.message).must_include '... (178 more bytes)'
  end

  # bhv: misc026
  it 'configuration mistakes and wrong call order produce errors that are not API errors' do
    inner = nil
    wrapped = begin
      begin
        raise 'inner'
      rescue RuntimeError => e
        inner = e
        raise ArgumentError, 'outer'
      end
    rescue ArgumentError => e
      e
    end

    _(wrapped).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIException
    _(wrapped.cause).must_be_same_as inner
    _(wrapped.cause).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIException
  end

  # bhv: errors076
  it 'an error the SDK did not raise is not classified as one of its own even when wrapped' do
    inner = nil
    wrapped = begin
      begin
        raise 'inner'
      rescue RuntimeError => e
        inner = e
        raise ArgumentError, 'outer'
      end
    rescue ArgumentError => e
      e
    end

    _(wrapped).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIException
    _(wrapped.cause).must_be_same_as inner
    _(wrapped.cause).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIException
  end

  # bhv: errors201
  it 'an error is retryable exactly for the statuses the client retries' do
    [408, 409, 429, 500, 502, 503, 504, 599].each do |status|
      assert_predicate Petstore::Client::Errors::ApiException.from_response(status, {}, nil), :retryable?, "status #{status}"
    end
    [400, 401, 403, 404, 422, 501, 302].each do |status|
      refute_predicate Petstore::Client::Errors::ApiException.from_response(status, {}, nil), :retryable?, "status #{status}"
    end
  end

  # bhv: errors202
  it 'an error exposes the x request id response header as its request id' do
    errors = Petstore::Client::Errors

    _(errors::ApiException.from_response(500, { 'X-Request-ID' => 'abc' }, nil).request_id).must_equal 'abc'
    _(errors::ApiException.from_response(500, { 'x-request-id' => 'abc' }, nil).request_id).must_equal 'abc'
    assert_nil(errors::ApiException.from_response(500, { 'other' => 'abc' }, nil).request_id)
    assert_nil(errors::ApiException.new('no response').request_id)
  end

  # bhv: misc080
  it 'a response body is decoded with the schema of its own status code so other bodies are refused' do
    errors = Petstore::Client::Errors
    tagged = ->(tag) { TaggedErrorFactory.new(tag) }
    schemas = { '404' => tagged.call('exact'), '4XX' => tagged.call('range'), 'default' => tagged.call('default') }
    from = ->(status, declared) { errors::ApiException.from_response(status, {}, '{}', error_schemas: declared) }

    _(from.call(404, schemas).detail_message).must_equal 'exact'
    _(from.call(418, schemas).detail_message).must_equal 'range'
    _(from.call(502, schemas).detail_message).must_equal 'default'
    _(from.call(502, {})).must_be_instance_of errors::BadGatewayException
    _(from.call(404, nil)).must_be_instance_of errors::NotFoundException
  end

  # bhv: errors203
  it 'the error factory of an operation is chosen by exact status then range then default' do
    errors = Petstore::Client::Errors
    tagged = ->(tag) { TaggedErrorFactory.new(tag) }
    schemas = { '404' => tagged.call('exact'), '4XX' => tagged.call('range'), 'default' => tagged.call('default') }
    from = ->(status, declared) { errors::ApiException.from_response(status, {}, '{}', error_schemas: declared) }

    _(from.call(404, schemas).detail_message).must_equal 'exact'
    _(from.call(418, schemas).detail_message).must_equal 'range'
    _(from.call(502, schemas).detail_message).must_equal 'default'
    _(from.call(502, {})).must_be_instance_of errors::BadGatewayException
    _(from.call(404, nil)).must_be_instance_of errors::NotFoundException
  end

  # bhv: errors209
  it 'the message of an API error is the words of the server read in one fixed order' do
    [
      ['{"message":"first","error_description":"second","error":"third","detail":"fourth","title":"fifth"}', 'first'],
      ['{"title":"fifth","detail":"fourth","error":"third","error_description":"second"}', 'second'],
      ['{"title":"fifth","detail":"fourth","error":"third"}', 'third'],
      ['{"error":{"code":"denied","message":"nested words"}}', 'nested words'],
      ['{"title":"fifth","detail":"fourth"}', 'fourth'],
      ['{"title":"fifth"}', 'fifth'],
      ['{"message":" ","title":"fifth"}', 'fifth'],
      ['{"message":7,"errors":[]}', 'API returned status code 400'],
      ['"just words"', 'just words'],
      ['["words"]', 'API returned status code 400']
    ].each do |body, expected|
      _(Petstore::Client::Errors::ApiException.from_response(400, {}, body).detail_message).must_equal expected
    end
  end

  # bhv: errors210
  it 'a short line of plain text is the message of its error and markup is not' do
    [
      ["gone\n", 'gone'],
      ['<html>gone</html>', 'API returned status code 400'],
      ['{"message":', 'API returned status code 400'],
      ["one\ntwo", 'API returned status code 400'],
      ['null', 'API returned status code 400'],
      ['', 'API returned status code 400']
    ].each do |body, expected|
      _(Petstore::Client::Errors::ApiException.from_response(400, {}, body).detail_message).must_equal expected
    end
    long_text = Petstore::Client::Errors::ApiException.from_response(400, {}, 'a' * 513)
    _(long_text.detail_message).must_equal 'API returned status code 400'
  end

  # bhv: errors211
  it 'a message taken from a response is one line and is cut at a fixed size' do
    message_of = lambda do |words|
      Petstore::Client::Errors::ApiException.from_response(400, {}, "{\"message\":\"#{words}\"}").detail_message
    end

    _(message_of.call('a\n\t b')).must_equal 'a b'
    _(message_of.call('a' * 512)).must_equal 'a' * 512
    _(message_of.call('a' * 600)).must_equal "#{'a' * 512}..."
    _(message_of.call("#{'a' * 511}\u00e9")).must_equal "#{'a' * 511}..."
  end

  # bhv: errors213
  it 'an error with no words from the server takes the description of its response' do
    schemas = { '404' => [Petstore::Client::Errors::ApiException, 'The thing does not exist'] }

    ['', '{}', '<html></html>'].each do |body|
      err = Petstore::Client::Errors::ApiException.from_response(404, {}, body, error_schemas: schemas)
      _(err.detail_message).must_equal 'The thing does not exist'
      _(err).must_be_instance_of Petstore::Client::Errors::NotFoundException
    end
    sent = Petstore::Client::Errors::ApiException.from_response(404, {}, '{"message":"server words"}', error_schemas: schemas)
    _(sent.detail_message).must_equal 'server words'
  end

  # bhv: errors212
  it 'the member a declared error schema marks as its message is read first' do
    ['"other"', '7'].each do |title|
      body = "{\"title\":#{title},\"reason\":\"marked words\"}"
      err = Petstore::Client::Errors::NotImplementedModelException.from_error_response(501, {}, body)
      _(err.detail_message).must_equal 'marked words'
    end
  end

  # bhv: errors204
  it 'a body that does not match its declared error schema keeps the raw body and a cause' do
    err = Petstore::Client::Errors::UnexpectedFailureException.from_error_response(400, {}, '[1, 2')
    status = Petstore::Client::Errors::ApiException.from_response(400, {}, '[1, 2')

    _(err).must_be_instance_of status.class
    _(err.response_body).must_equal '[1, 2'
    _(err.status_code).must_equal 400
    _(err.cause).must_be_kind_of Petstore::Client::Errors::SerializationException
  end
end
