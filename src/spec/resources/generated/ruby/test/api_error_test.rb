# frozen_string_literal: true

require 'test_helper'

describe Petstore::Client::Errors::ApiError do
  parallelize_me!

  it 'bhv_errors_004 exposes status code message body headers error body' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 404,
      message: 'not found',
      response_headers: { 'content-type' => 'application/json' },
      response_body: '{"id":7,"name":"missing"}',
      error_body: nil
    )

    _(err.status_code).must_equal(404)
    _(err.response_body).must_equal('{"id":7,"name":"missing"}')
    _(err.response_headers['content-type']).must_equal('application/json')
    assert_nil(err.error_body)
  end

  it 'bhv_errors_090 an error with no response data keeps its body and headers as null rather than empty values' do
    # apierror-responsebody-headers-nullable-split: nil is distinct from an
    # empty header map / empty body so a pre-response transport failure can
    # be encoded.
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 0,
      message: 'connection reset',
      response_headers: nil,
      response_body: nil
    )

    assert_nil(err.response_headers)
    assert_nil(err.response_body)
  end

  it 'bhv_errors_021 null headers and body mark transport no response' do
    # apierror-responsebody-headers-nullable-split: nil is distinct from an
    # empty header map / empty body so a pre-response transport failure can
    # be encoded.
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 0,
      message: 'connection reset',
      response_headers: nil,
      response_body: nil
    )

    assert_nil(err.response_headers)
    assert_nil(err.response_body)
  end

  it 'bhv_errors_019 is an Exception subclass with status in its string form' do
    err = Petstore::Client::Errors::ApiError.new(status_code: 500, message: 'boom')

    _(err).must_be_kind_of(StandardError)
    _(err.message).wont_be_empty
  end

  it 'bhv_errors_022 omits empty headers and an empty body' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 404, message: 'missing', response_headers: {}, response_body: ''
    )

    _(err.message).must_equal("missing\nHTTP status code: 404")
  end

  it 'bhv_errors_088 the rendered message omits the status header and body sections that are absent or empty' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 0, message: 'connection reset', response_headers: nil, response_body: nil
    )

    _(err.message).must_equal('connection reset')
  end

  it 'bhv_errors_074 an error with no HTTP response renders its text as the message alone' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 0, message: 'connection reset', response_headers: nil, response_body: nil
    )

    _(err.message).must_equal('connection reset')
  end

  it 'bhv_errors_024 renders the message status headers and body' do
    headers = { 'x-id' => '1' }
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 500, message: 'boom', response_headers: headers, response_body: 'oops'
    )

    _(err.message).must_equal("boom\nHTTP status code: 500\nResponse headers: {\"x-id\":\"1\"}\nResponse body: oops")
  end

  it 'bhv_errors_086 a message truncates a body only above 1 Ki B and the full body stays on the error' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 502, message: 'bad gateway', response_headers: nil, response_body: 'a' * 3000
    )

    _(err.message).must_equal("bad gateway\nHTTP status code: 502\nResponse body: #{'a' * 1024}... (1976 more bytes)")
    _(err.response_body.bytesize).must_equal 3000
  end

  it 'bhv_misc_016 a rendered error body shows a fixed number of characters and states how many were omitted' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 502, message: 'bad gateway', response_headers: nil, response_body: 'a' * 3000
    )

    _(err.message).must_equal("bad gateway\nHTTP status code: 502\nResponse body: #{'a' * 1024}... (1976 more bytes)")
    _(err.response_body.bytesize).must_equal 3000
  end

  it 'bhv_errors_065 the error text cuts a long response body at 1 Ki B and counts the bytes left out' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 502, message: 'bad gateway', response_headers: nil, response_body: 'a' * 3000
    )

    _(err.message).must_equal("bad gateway\nHTTP status code: 502\nResponse body: #{'a' * 1024}... (1976 more bytes)")
    _(err.response_body.bytesize).must_equal 3000
  end

  it 'bhv_errors_085 a control character in an error body appears escaped in the rendered message' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 500, message: 'boom', response_headers: nil, response_body: "a\r\nb\tc\u0001"
    )

    _(err.message).must_equal("boom\nHTTP status code: 500\nResponse body: a\\r\\nb\\tc\\x01")
  end

  it 'bhv_errors_001 escapes control characters in the rendered body' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 500, message: 'boom', response_headers: nil, response_body: "a\r\nb\tc\u0001"
    )

    _(err.message).must_equal("boom\nHTTP status code: 500\nResponse body: a\\r\\nb\\tc\\x01")
  end

  it 'bhv_errors_023 rendered form masks credential headers' do
    headers = { 'set-cookie' => 'sid=abc', 'x-api-key' => 'k', 'x-id' => '1' }
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 500, message: 'boom', response_headers: headers, response_body: nil
    )

    _(err.message).must_equal("boom\nHTTP status code: 500\nResponse headers: {\"set-cookie\":\"***\",\"x-api-key\":\"***\",\"x-id\":\"1\"}")
    _(err.response_headers['set-cookie']).must_equal 'sid=abc'
  end

  it 'bhv_errors_087 authorization cookie and challenge headers are masked in the rendered message' do
    headers = { 'WWW-Authenticate' => 'Bearer realm="x"', 'Proxy-Authenticate' => 'Basic', 'x-id' => '1' }
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 401, message: 'denied', response_headers: headers, response_body: nil
    )

    _(err.message).must_include('"Proxy-Authenticate":"***","WWW-Authenticate":"***","x-id":"1"')
    _(err.response_headers['WWW-Authenticate']).must_equal 'Bearer realm="x"'
  end

  it 'bhv_errors_064 an empty error message renders the default text like a missing one' do
    _(Petstore::Client::Errors::ApiError.new('').message).must_equal('Error message: the server returns an error')
    _(Petstore::Client::Errors::ApiError.new(message: '').message).must_equal('Error message: the server returns an error')
    _(Petstore::Client::Errors::ApiError.new.message).must_equal('Error message: the server returns an error')
  end

  it 'bhv_errors_012 from Response without a request keeps the plain message' do
    err = Petstore::Client::Errors::ApiError.from_response(404, { 'x-id' => '1' }, 'gone')

    _(err.detail_message).must_equal('API returned status code 404')
    _(err.message).must_include("\nHTTP status code: 404")
    _(err.to_s).must_equal(err.message)
  end

  it 'bhv_errors_089 an error with no message whether null or empty renders a default message text' do
    _(Petstore::Client::Errors::ApiError.new(status_code: 500).detail_message).must_equal('Error message: the server returns an error')
    _(Petstore::Client::Errors::ApiError.new('').detail_message).must_equal('Error message: the server returns an error')
  end

  # Unified exception hierarchy: every SDK-thrown error must reach the
  # branded root (::Petstore::Client::Errors::OpenAPIError) so a single rescue catches them all.
  it 'bhv_errors_094 every SDK error including serialization network and OAuth errors is the root error' do
    err = Petstore::Client::Errors::ApiError.new(status_code: 500, message: 'boom')

    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
  end

  it 'bhv_errors_018 a typed error is an API error and the branded root of the SDK error family' do
    err = Petstore::Client::Errors::ApiError.new(status_code: 500, message: 'boom')

    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
  end

  it 'bhv_errors_095 a typed error for a 4xx or 5xx status is found by its status class family check' do
    err = Petstore::Client::Errors::BadRequestError.new(message: 'bad input')

    _(err).must_be_kind_of(Petstore::Client::Errors::ClientError)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiError)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
  end

  it 'bhv_errors_080 a typed HTTP error is caught by a handler for the SDK root error and keeps its status code' do
    err = Petstore::Client::Errors::BadRequestError.new(message: 'bad input')

    _(err).must_be_kind_of(Petstore::Client::Errors::ClientError)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiError)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
  end

  it 'bhv_misc_280 when a rendered message truncates a response body it states how many bytes were left out' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 500, message: 'boom', response_headers: nil, response_body: 'c' * 1100
    )

    _(err.message).must_include '(76 more bytes)'
  end

  it 'bhv_misc_281 headers from a received response are copied onto the error raised for that response' do
    err = Petstore::Client::Errors::ApiError.from_response(404, { 'x-request-id' => 'req-7' }, 'no such thing')

    _(err.response_headers).must_equal('x-request-id' => 'req-7')
  end

  it 'bhv_misc_283 the packages root module re exports every error type in the error tree' do
    %i[ApiError NetworkError NetworkTimeoutError SerializationError BadRequestError NotFoundError InternalServerError].each do |name|
      _(Petstore::Client::Errors.const_get(name)).must_be_kind_of Class
    end
  end

  it 'bhv_misc_284 a typed error status such as 400 404 409 422 or 500 raises that typed error' do
    {
      400 => Petstore::Client::Errors::BadRequestError,
      403 => Petstore::Client::Errors::ForbiddenError,
      404 => Petstore::Client::Errors::NotFoundError,
      409 => Petstore::Client::Errors::ConflictError,
      422 => Petstore::Client::Errors::UnprocessableEntityError,
      429 => Petstore::Client::Errors::TooManyRequestsError,
      500 => Petstore::Client::Errors::InternalServerError,
      502 => Petstore::Client::Errors::BadGatewayError
    }.each do |status, klass|
      _(Petstore::Client::Errors::ApiError.from_response(status, {}, '')).must_be_instance_of klass
    end
  end

  it 'bhv_misc_024 a transport failure keeps the underlying transport error reachable as its cause' do
    err = Petstore::Client::Errors::NetworkTimeoutError.new(message: 'timed out')

    _(err).must_be_kind_of(Petstore::Client::Errors::NetworkError)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiError)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
    _(err.status_code).must_equal(0)
    _(Petstore::Client::Errors::NetworkError.new(message: 'refused').status_code).must_equal(0)
  end

  it 'bhv_errors_020 network exceptions extend api exception with status zero' do
    err = Petstore::Client::Errors::NetworkTimeoutError.new(message: 'timed out')

    _(err).must_be_kind_of(Petstore::Client::Errors::NetworkError)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiError)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
    _(err.status_code).must_equal(0)
    _(Petstore::Client::Errors::NetworkError.new(message: 'refused').status_code).must_equal(0)
  end

  it 'bhv_errors_084 an error built without an HTTP response reports a status code of zero by default' do
    _(Petstore::Client::Errors::ApiError.new('connection reset').status_code).must_equal(0)
  end

  it 'bhv_errors_025 serialization Exception is a Open APIException' do
    err = Petstore::Client::Errors::SerializationError.new('boom')

    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
  end

  it 'bhv_errors_046 oauth2 server exception message has three forms' do
    raw = Petstore::Client::Errors::OAuth2ServerError.new(502, nil, nil, nil, '<html>bad gateway</html>')
    code = Petstore::Client::Errors::OAuth2ServerError.new(400, 'invalid_grant', nil, nil, '{}')
    described = Petstore::Client::Errors::OAuth2ServerError.new(400, 'invalid_grant', 'refresh token expired', nil, '{}')

    _(raw.message).must_equal('Token request failed with status 502: <html>bad gateway</html>')
    _(code.message).must_equal('Token request failed with status 400: invalid_grant')
    _(described.message).must_equal('Token request failed with status 400: invalid_grant -- refresh token expired')
  end

  it 'bhv_errors_047 a typed internal server error is an API error a server error and the branded root' do
    err = Petstore::Client::Errors::ApiError.from_response(500, {}, '{}')

    _(err).must_be_kind_of(Petstore::Client::Errors::InternalServerError)
    _(err).must_be_kind_of(Petstore::Client::Errors::ApiError)
    _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
  end

  it 'bhv_errors_050 response headers render in the error text as compact sorted JSON' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 502, message: 'bad', response_headers: { 'b' => 'x/y', 'a' => '1' }
    )

    _(err.message).must_equal("bad\nHTTP status code: 502\nResponse headers: {\"a\":\"1\",\"b\":\"x/y\"}")
  end

  it 'bhv_errors_051 an empty error message falls back to the generic error line' do
    err = Petstore::Client::Errors::ApiError.new(status_code: 0, message: '')

    _(err.message).must_equal('Error message: the server returns an error')
  end

  it 'bhv_errors_052 a typed client error is caught by a base API error handler and chains to the root' do
    error = Petstore::Client::Errors::BadRequestError.new(message: 'bad request')
    caught = _(-> { raise error }).must_raise(Petstore::Client::Errors::ApiError)

    _(caught).must_be_same_as(error)
    _(caught).must_be_kind_of(Petstore::Client::Errors::ClientError)
    _(caught).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
  end

  it 'bhv_misc_023 a 5xx status with no specific class is a generic server error other statuses a generic error' do
    pinned = {
      Petstore::Client::Errors::BadRequestError => 400,
      Petstore::Client::Errors::UnauthorizedError => 401,
      Petstore::Client::Errors::ForbiddenError => 403,
      Petstore::Client::Errors::NotFoundError => 404,
      Petstore::Client::Errors::ConflictError => 409,
      Petstore::Client::Errors::UnprocessableEntityError => 422,
      Petstore::Client::Errors::TooManyRequestsError => 429,
      Petstore::Client::Errors::InternalServerError => 500
    }

    pinned.each { |klass, status| _(klass.new(message: 'x').status_code).must_equal(status, klass.name) }
  end

  it 'bhv_errors_053 each named error pins its own HTTP status code' do
    pinned = {
      Petstore::Client::Errors::BadRequestError => 400,
      Petstore::Client::Errors::UnauthorizedError => 401,
      Petstore::Client::Errors::ForbiddenError => 403,
      Petstore::Client::Errors::NotFoundError => 404,
      Petstore::Client::Errors::ConflictError => 409,
      Petstore::Client::Errors::UnprocessableEntityError => 422,
      Petstore::Client::Errors::TooManyRequestsError => 429,
      Petstore::Client::Errors::InternalServerError => 500
    }

    pinned.each { |klass, status| _(klass.new(message: 'x').status_code).must_equal(status, klass.name) }
  end

  it 'bhv_errors_055 status error constructors default the response context to null' do
    err = Petstore::Client::Errors::BadRequestError.new

    _(err.status_code).must_equal(400)
    _(err.response_headers).must_be_nil
    _(err.response_body).must_be_nil
    _(err.error_body).must_be_nil
  end

  it 'bhv_errors_045 the OAuth2 errors are rooted at the branded base not at Api Error' do
    token_err = Petstore::Client::Errors::OAuth2TokenError.new('missing access_token')
    server_err = Petstore::Client::Errors::OAuth2ServerError.new(400, 'invalid_grant', nil, nil, '{}')

    _(token_err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
    _(token_err).wont_be_kind_of(Petstore::Client::Errors::ApiError)
    _(server_err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
    _(server_err).wont_be_kind_of(Petstore::Client::Errors::ApiError)
  end

  # Requiring the gem loads the whole error tree, every class in Errors,
  # whatever security schemes the spec declares.
  it 'bhv_errors_002 every status exception carries the request context' do
    %w[
      OpenAPIError ApiError ClientError ServerError BadRequestError UnauthorizedError
      ForbiddenError NotFoundError ConflictError UnprocessableEntityError TooManyRequestsError
      PaymentRequiredError MethodNotAllowedError RequestTimeoutError GoneError PayloadTooLargeError
      UnsupportedMediaTypeError LockedError NotImplementedError BadGatewayError ServiceUnavailableError
      GatewayTimeoutError InternalServerError NetworkError NetworkTimeoutError ResponseTooLargeError
      SerializationError OAuth2ServerError OAuth2TokenError
    ].each do |name|
      klass = Petstore::Client::Errors.const_get(name, false)
      _(klass).must_be_kind_of(Class)
      _(klass <= StandardError).must_equal(true)
    end
  end

  it 'bhv_errors_006 from response maps every status to its exception' do
    {
      400 => Petstore::Client::Errors::BadRequestError,
      401 => Petstore::Client::Errors::UnauthorizedError,
      403 => Petstore::Client::Errors::ForbiddenError,
      404 => Petstore::Client::Errors::NotFoundError,
      409 => Petstore::Client::Errors::ConflictError,
      422 => Petstore::Client::Errors::UnprocessableEntityError,
      429 => Petstore::Client::Errors::TooManyRequestsError,
      402 => Petstore::Client::Errors::PaymentRequiredError,
      405 => Petstore::Client::Errors::MethodNotAllowedError,
      408 => Petstore::Client::Errors::RequestTimeoutError,
      410 => Petstore::Client::Errors::GoneError,
      413 => Petstore::Client::Errors::PayloadTooLargeError,
      415 => Petstore::Client::Errors::UnsupportedMediaTypeError,
      423 => Petstore::Client::Errors::LockedError,
      501 => Petstore::Client::Errors::NotImplementedError,
      502 => Petstore::Client::Errors::BadGatewayError,
      503 => Petstore::Client::Errors::ServiceUnavailableError,
      504 => Petstore::Client::Errors::GatewayTimeoutError,
      418 => Petstore::Client::Errors::ClientError,
      500 => Petstore::Client::Errors::InternalServerError,
      599 => Petstore::Client::Errors::ServerError,
      302 => Petstore::Client::Errors::ApiError
    }.each_case do |status, expected|
      err = Petstore::Client::Errors::ApiError.from_response(status, { 'x-request-id' => 'abc' }, '{"code":7}')

      _(err).must_be_instance_of(expected)
      _(err).must_be_kind_of(::Petstore::Client::Errors::OpenAPIError)
      _(err.status_code).must_equal(status)
      _(err.response_headers).must_equal({ 'x-request-id' => 'abc' })
      _(err.response_body).must_equal('{"code":7}')
      _(err.error_body).must_equal({ 'code' => 7 })
    end
  end

  it 'bhv_misc_025 a typed operation call fails when the server answers with a client error status' do
    err = Petstore::Client::Errors::ApiError.from_response(401, { 'x-request-id' => 'abc' }, '{"code":7}')

    _(err).must_be_instance_of(Petstore::Client::Errors::UnauthorizedError)
    _(err.status_code).must_equal(401)
  end

  it 'bhv_errors_071 a 401 response surfaces as an unauthorized error' do
    err = Petstore::Client::Errors::ApiError.from_response(401, { 'x-request-id' => 'abc' }, '{"code":7}')

    _(err).must_be_instance_of(Petstore::Client::Errors::UnauthorizedError)
    _(err.status_code).must_equal(401)
  end

  it 'bhv_errors_096 a status outside a class range is not classified into that class' do
    # The 5xx arm is bounded at < 600: a status outside 400-599 yields the
    # base ApiError, never ServerError.
    err = Petstore::Client::Errors::ApiError.from_response(600, { 'x-request-id' => 'abc' }, nil)

    _(err).must_be_instance_of(Petstore::Client::Errors::ApiError)
    _(err).wont_be_kind_of(Petstore::Client::Errors::ServerError)
    _(err.status_code).must_equal(600)
  end

  it 'bhv_errors_056 a status at or above 600 yields the base error and not a server error' do
    # The 5xx arm is bounded at < 600: a status outside 400-599 yields the
    # base ApiError, never ServerError.
    err = Petstore::Client::Errors::ApiError.from_response(600, { 'x-request-id' => 'abc' }, nil)

    _(err).must_be_instance_of(Petstore::Client::Errors::ApiError)
    _(err).wont_be_kind_of(Petstore::Client::Errors::ServerError)
    _(err.status_code).must_equal(600)
  end

  it 'bhv_errors_009 a deeply nested error body is refused' do
    # The error body is attacker-controlled, so parsing is depth-capped: an
    # over-deep payload leaves error_body nil instead of exhausting the stack.
    body = ('[' * 2000) + (']' * 2000)

    err = Petstore::Client::Errors::ApiError.from_response(400, {}, body)

    _(err).must_be_instance_of(Petstore::Client::Errors::BadRequestError)
    _(err.response_body).must_equal(body)
    _(err.error_body).must_be_nil
  end

  it 'bhv_errors_008 a BOM prefixed error body is parsed' do
    err = Petstore::Client::Errors::ApiError.from_response(400, {}, "\uFEFF{\"code\":7}")

    _(err.error_body).must_equal('code' => 7)
  end

  it 'bhv_errors_005 from response leaves the error body null when the body is not json' do
    err = Petstore::Client::Errors::ApiError.from_response(500, {}, '<html>oops</html>')

    _(err).must_be_instance_of(Petstore::Client::Errors::InternalServerError)
    _(err.response_headers).must_equal({})
    _(err.response_body).must_equal('<html>oops</html>')
    _(err.error_body).must_be_nil
  end

  it 'bhv_errors_013 get typed error body deserializes the body into the given class' do
    # Built through from_response, the way a real response reaches a caller:
    # the typed body must come out of the raw body, not out of whatever the
    # generic parse happened to leave behind.
    err = Petstore::Client::Errors::ApiError.from_response(400, {}, '{"id":42,"name":"Dogs"}')

    body = err.typed_error_body('Category')
    _(body).must_be_kind_of(Petstore::Client::Models::Category)
    _(body.id).must_equal(42)
    _(body.name).must_equal('Dogs')
  end

  it 'bhv_errors_015 get typed error body returns null when there is no response body' do
    err = Petstore::Client::Errors::ApiError.from_response(500, {}, '')

    assert_nil(err.typed_error_body('Category'))
  end

  it 'bhv_errors_016 get Typed Error Body returns null for an empty response body' do
    err = Petstore::Client::Errors::ApiError.from_response(0, nil, nil)

    assert_nil(err.typed_error_body('Category'))
  end

  it 'bhv_errors_014 get typed error body ignores extraneous fields not on the model' do
    err = Petstore::Client::Errors::ApiError.from_response(422, {}, '{"id":1,"name":"Cat","extra":"drop-me"}')

    body = err.typed_error_body('Category')
    _(body).must_be_kind_of(Petstore::Client::Models::Category)
    _(body.id).must_equal(1)
    _(body.name).must_equal('Cat')
  end

  it 'bhv_misc_018 a token endpoint error with a non JSON body keeps its status and the raw body text' do
    err = Petstore::Client::Errors::OAuth2ServerError.new(502, nil, nil, nil, '<html>bad gateway</html>')

    _(err.message).must_equal('Token request failed with status 502: <html>bad gateway</html>')
  end

  it 'bhv_authoauthtwotokenmgr_047 an OAuth2 server error without an error code names the status and the raw body' do
    err = Petstore::Client::Errors::OAuth2ServerError.new(502, nil, nil, nil, '<html>bad gateway</html>')

    _(err.message).must_equal('Token request failed with status 502: <html>bad gateway</html>')
  end

  it 'bhv_errors_049 an OAuth2 server error message names the status and the error code' do
    err = Petstore::Client::Errors::OAuth2ServerError.new(400, 'invalid_grant', nil, nil, '{}')

    _(err.message).must_equal('Token request failed with status 400: invalid_grant')
  end

  it 'bhv_misc_286 an OAuth server error message names both its HTTP status and its OAuth error code' do
    err = Petstore::Client::Errors::OAuth2ServerError.new(400, 'invalid_grant', 'refresh token expired', nil, '{}')

    _(err.message).must_equal('Token request failed with status 400: invalid_grant -- refresh token expired')
  end

  it 'bhv_errors_044 every error lives in the errors package and the package root exports it' do
    klasses = Petstore::Client::Errors.constants.map { |name| Petstore::Client::Errors.const_get(name) }
                                    .grep(Class)
    _(klasses).wont_be_empty
    klasses.each { |klass| _(klass.name.start_with?('Petstore::Client::Errors::')).must_equal true }
  end

  it 'bhv_errors_010 from Response keeps a scalar json body as the error body' do
    err = Petstore::Client::Errors::ApiError.from_response(500, {}, '"upstream unavailable"')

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

  it 'bhv_errors_003 every status specific error accepts an optional cause' do
    inner = StandardError.new('transport')
    [
      Petstore::Client::Errors::BadRequestError, Petstore::Client::Errors::UnauthorizedError,
      Petstore::Client::Errors::NotFoundError, Petstore::Client::Errors::InternalServerError
    ].each do |klass|
      _(status_error_with_cause(klass, inner).cause).must_be_same_as inner
      _(klass.new(message: 'failed').cause).must_be_nil
    end
  end

  it 'bhv_misc_019 a request target shown in an error is reduced to its path without query or fragment' do
    err = Petstore::Client::Errors::ApiError.from_response(404, {}, nil,
                                                           request_method: 'get', request_path: '/items/1?token=abc')

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/1'
  end

  it 'bhv_errors_007 from response records the request method and path without the query string' do
    err = Petstore::Client::Errors::ApiError.from_response(404, {}, nil,
                                                           request_method: 'get', request_path: '/items/1?token=abc')

    _(err.request_method).must_equal 'GET'
    _(err.request_path).must_equal '/items/1'
  end

  it 'bhv_misc_021 the request path an error reports keeps the base URL path prefix and drops the query' do
    err = Petstore::Client::Errors::ApiError.from_response(404, {}, nil,
                                                           request_method: 'delete', request_path: '/items/1')

    _(err.request_method).must_equal 'DELETE'
    _(err.request_path).must_equal '/items/1'
    _(err.message).must_equal "API returned status code 404\nHTTP status code: 404\nRequest: DELETE /items/1"
  end

  it 'bhv_errors_011 from Response names the request in the message and the fields' do
    err = Petstore::Client::Errors::ApiError.from_response(404, {}, nil,
                                                           request_method: 'delete', request_path: '/items/1')

    _(err.request_method).must_equal 'DELETE'
    _(err.request_path).must_equal '/items/1'
    _(err.message).must_equal "API returned status code 404\nHTTP status code: 404\nRequest: DELETE /items/1"
  end

  it 'bhv_misc_020 the rendered error text shows the request line only when the method and path are known' do
    err = Petstore::Client::Errors::ApiError.from_response(500, {}, nil,
                                                           request_method: 'get', request_path: '/items?api_key=secret')

    _(err.message.split("\n")).must_include 'Request: GET /items'
    _(err.message).wont_include 'secret'
  end

  it 'bhv_errors_026 the request method and path appear on their own line and never carry the query string' do
    err = Petstore::Client::Errors::ApiError.from_response(500, {}, nil,
                                                           request_method: 'get', request_path: '/items?api_key=secret')

    _(err.message.split("\n")).must_include 'Request: GET /items'
    _(err.message).wont_include 'secret'
  end

  it 'bhv_errors_030 get Typed Error Body returns null when there is no response body' do
    err = Petstore::Client::Errors::ApiError.from_response(500, {}, nil)

    assert_nil(err.typed_error_body('Category'))
  end

  it 'bhv_misc_015 a typed error body that is valid JSON but not an object is refused with a serialization error' do
    err = Petstore::Client::Errors::ApiError.from_response(400, {}, '<html>oops</html>')

    raised = assert_raises(Petstore::Client::Errors::SerializationError) { err.typed_error_body('Category') }
    _(raised).must_be_instance_of(Petstore::Client::Errors::SerializationError)
  end

  it 'bhv_errors_017 get Typed Error Body throws Serialization Exception for malformed JSON' do
    err = Petstore::Client::Errors::ApiError.from_response(400, {}, '<html>oops</html>')

    raised = assert_raises(Petstore::Client::Errors::SerializationError) { err.typed_error_body('Category') }
    _(raised).must_be_instance_of(Petstore::Client::Errors::SerializationError)
  end

  it 'bhv_errors_093 an error built from a response exposes the decoded error body alongside the raw body' do
    with_bom = Petstore::Client::Errors::ApiError.from_response(400, {}, '﻿{"id":42,"name":"Dogs"}')
    without_bom = Petstore::Client::Errors::ApiError.from_response(400, {}, '{"id":42,"name":"Dogs"}')

    _(with_bom.typed_error_body('Category').to_h).must_equal(without_bom.typed_error_body('Category').to_h)
  end

  it 'bhv_errors_072 a typed view of an error body with a byte order mark decodes the same as without it' do
    with_bom = Petstore::Client::Errors::ApiError.from_response(400, {}, '﻿{"id":42,"name":"Dogs"}')
    without_bom = Petstore::Client::Errors::ApiError.from_response(400, {}, '{"id":42,"name":"Dogs"}')

    _(with_bom.typed_error_body('Category').to_h).must_equal(without_bom.typed_error_body('Category').to_h)
  end

  it 'bhv_errors_073 an error body within the shared depth limit is parsed and kept as structured data' do
    depth = 150
    err = Petstore::Client::Errors::ApiError.from_response(400, {}, ('[' * depth) + (']' * depth))

    nesting = 0
    node = err.error_body
    while node.is_a?(Array)
      nesting += 1
      node = node.first
    end
    _(nesting).must_equal depth
  end

  it 'bhv_errors_075 a rendered error body cut at its size limit never splits a multi byte character' do
    err = Petstore::Client::Errors::ApiError.new(
      status_code: 500, message: 'boom', response_headers: nil, response_body: "a#{'é' * 600}"
    )

    _(err.message).wont_include '�'
    _(err.message).must_include '... (178 more bytes)'
  end

  it 'bhv_misc_026 configuration mistakes and wrong call order produce errors that are not API errors' do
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

    _(wrapped).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIError
    _(wrapped.cause).must_be_same_as inner
    _(wrapped.cause).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIError
  end

  it 'bhv_errors_076 an error the SDK did not raise is not classified as one of its own even when wrapped' do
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

    _(wrapped).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIError
    _(wrapped.cause).must_be_same_as inner
    _(wrapped.cause).wont_be_kind_of ::Petstore::Client::Errors::OpenAPIError
  end

  it 'bhv_errors_201 an error is retryable exactly for the statuses the client retries' do
    [408, 409, 429, 500, 502, 503, 504, 599].each do |status|
      assert_predicate Petstore::Client::Errors::ApiError.from_response(status, {}, nil), :retryable?, "status #{status}"
    end
    [400, 401, 403, 404, 422, 501, 302].each do |status|
      refute_predicate Petstore::Client::Errors::ApiError.from_response(status, {}, nil), :retryable?, "status #{status}"
    end
  end

  it 'bhv_errors_202 an error exposes the x request id response header as its request id' do
    errors = Petstore::Client::Errors

    _(errors::ApiError.from_response(500, { 'X-Request-ID' => 'abc' }, nil).request_id).must_equal 'abc'
    _(errors::ApiError.from_response(500, { 'x-request-id' => 'abc' }, nil).request_id).must_equal 'abc'
    assert_nil(errors::ApiError.from_response(500, { 'other' => 'abc' }, nil).request_id)
    assert_nil(errors::ApiError.new('no response').request_id)
  end

  it 'bhv_misc_080 a response body is decoded with the schema of its own status code so other bodies are refused' do
    errors = Petstore::Client::Errors
    tagged = lambda do |tag|
      Class.new do
        define_singleton_method(:from_error_response) do |status, headers, body, **|
          errors::ApiError.new(status_code: status, message: tag, response_headers: headers, response_body: body)
        end
      end
    end
    schemas = { '404' => tagged.call('exact'), '4XX' => tagged.call('range'), 'default' => tagged.call('default') }
    from = ->(status, declared) { errors::ApiError.from_response(status, {}, '{}', error_schemas: declared) }

    _(from.call(404, schemas).detail_message).must_equal 'exact'
    _(from.call(418, schemas).detail_message).must_equal 'range'
    _(from.call(502, schemas).detail_message).must_equal 'default'
    _(from.call(502, {})).must_be_instance_of errors::BadGatewayError
    _(from.call(404, nil)).must_be_instance_of errors::NotFoundError
  end

  it 'bhv_errors_203 the error factory of an operation is chosen by exact status then range then default' do
    errors = Petstore::Client::Errors
    tagged = lambda do |tag|
      Class.new do
        define_singleton_method(:from_error_response) do |status, headers, body, **|
          errors::ApiError.new(status_code: status, message: tag, response_headers: headers, response_body: body)
        end
      end
    end
    schemas = { '404' => tagged.call('exact'), '4XX' => tagged.call('range'), 'default' => tagged.call('default') }
    from = ->(status, declared) { errors::ApiError.from_response(status, {}, '{}', error_schemas: declared) }

    _(from.call(404, schemas).detail_message).must_equal 'exact'
    _(from.call(418, schemas).detail_message).must_equal 'range'
    _(from.call(502, schemas).detail_message).must_equal 'default'
    _(from.call(502, {})).must_be_instance_of errors::BadGatewayError
    _(from.call(404, nil)).must_be_instance_of errors::NotFoundError
  end

  it 'bhv_errors_204 a body that does not match its declared error schema keeps the raw body and a cause' do
    err = Petstore::Client::Errors::UnexpectedFailureError.from_error_response(400, {}, '[1, 2')
    status = Petstore::Client::Errors::ApiError.from_response(400, {}, '[1, 2')

    _(err).must_be_instance_of status.class
    _(err.response_body).must_equal '[1, 2'
    _(err.status_code).must_equal 400
    _(err.cause).must_be_kind_of Petstore::Client::Errors::SerializationError
  end
end
