defmodule PetstoreClient.ApiExceptionTest do
  use ExUnit.Case, async: true

  @tag bhv: "errors004"
  test "exposes status code message body headers error body" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 404,
        message: "not found",
        response_headers:
          PetstoreClient.ResponseHeaders.new(%{"content-type" => "application/json"}),
        response_body: ~s({"id":7,"name":"missing"}),
        error_body: nil
      )

    assert err.status_code == 404
    assert err.response_body == ~s({"id":7,"name":"missing"})

    assert PetstoreClient.ResponseHeaders.get(err.response_headers, "content-type") ==
             "application/json"

    assert err.error_body == nil
  end

  @tag bhv: "misc284"
  test "a typed error status such as 400 404 409 422 or 500 raises that typed error" do
    for {status, name} <- [
          {400, :BadRequestException},
          {403, :ForbiddenException},
          {404, :NotFoundException},
          {409, :ConflictException},
          {422, :UnprocessableEntityException},
          {429, :TooManyRequestsException},
          {500, :InternalServerErrorException},
          {502, :BadGatewayException}
        ] do
      error = PetstoreClient.Errors.ApiException.from_response(status, %{}, "")
      assert error.__struct__ == Module.concat(PetstoreClient.Errors, name)
    end
  end

  @tag bhv: "misc283"
  test "the packages root module re exports every error type in the error tree" do
    assert PetstoreClient.errors() == PetstoreClient.Errors.OpenAPIException.exceptions()
    assert Enum.all?(PetstoreClient.errors(), &Code.ensure_loaded?/1)
  end

  @tag bhv: "misc281"
  test "headers from a received response are copied onto the error raised for that response" do
    error =
      PetstoreClient.Errors.ApiException.from_response(500, %{"x-trace-id" => "abc123"}, "boom")

    assert error.response_headers ==
             PetstoreClient.ResponseHeaders.new(%{"x-trace-id" => "abc123"})
  end

  @tag bhv: "misc264"
  test "each listed error status from the server raises the SDK API error with that status" do
    for status <- [400, 401, 403, 404, 409, 422, 429, 500, 502] do
      error = PetstoreClient.Errors.ApiException.from_response(status, %{}, "")

      assert Exception.exception?(error)
      assert PetstoreClient.Errors.ApiException.api_error?(error)
      assert error.status_code == status
    end
  end

  @tag bhv: "errors021"
  test "an error with no headers and no body marks a transport failure with no response" do
    # apierror-responsebody-headers-nullable-split: nil is distinct from an
    # empty header map / empty body so a pre-response transport failure can
    # be encoded.
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 0,
        message: "connection reset",
        response_headers: nil,
        response_body: nil
      )

    assert err.response_headers == nil
    assert err.response_body == nil
  end

  @tag bhv: "errors019"
  test "an API error carries its status in its string form" do
    err = PetstoreClient.Errors.ApiException.exception(status_code: 500, message: "boom")

    assert %PetstoreClient.Errors.ApiException{} = err
    assert PetstoreClient.Errors.ApiException.message(err) != ""
    assert Exception.message(err) =~ "500"
  end

  @tag bhv: "errors051"
  test "an empty error message falls back to the generic error line" do
    default = "Error message: the server returns an error"

    assert PetstoreClient.Errors.ApiException.message(
             PetstoreClient.Errors.ApiException.exception(message: "")
           ) == default

    assert PetstoreClient.Errors.ApiException.message(
             PetstoreClient.Errors.ApiException.exception(status_code: 500)
           ) == default <> "\nHTTP status code: 500"
  end

  @tag bhv: "errors064"
  test "an empty error message renders the default text like a missing one" do
    default = "Error message: the server returns an error"

    assert PetstoreClient.Errors.ApiException.message(
             PetstoreClient.Errors.ApiException.exception(message: "")
           ) == default

    assert PetstoreClient.Errors.ApiException.message(
             PetstoreClient.Errors.ApiException.exception(status_code: 500)
           ) == default <> "\nHTTP status code: 500"
  end

  @tag bhv: "errors024"
  test "renders the message status headers and body" do
    full =
      PetstoreClient.Errors.ApiException.exception(
        message: "boom",
        status_code: 502,
        response_headers: PetstoreClient.ResponseHeaders.new(%{"x-id" => "1"}),
        response_body: "upstream down"
      )

    assert PetstoreClient.Errors.ApiException.message(full) ==
             ~s(boom\nHTTP status code: 502\nResponse headers: {"x-id":"1"}\nResponse body: upstream down)

    sorted =
      PetstoreClient.Errors.ApiException.exception(
        message: "boom",
        response_headers: PetstoreClient.ResponseHeaders.new(%{"b" => "2", "a" => "1"})
      )

    assert PetstoreClient.Errors.ApiException.message(sorted) ==
             ~s(boom\nResponse headers: {"a":"1","b":"2"})
  end

  @tag bhv: "errors022"
  test "omits empty headers and an empty body" do
    bare =
      PetstoreClient.Errors.ApiException.exception(
        message: "boom",
        status_code: 0,
        response_headers: PetstoreClient.ResponseHeaders.new(%{}),
        response_body: ""
      )

    assert PetstoreClient.Errors.ApiException.message(bare) == "boom"
  end

  @tag bhv: "errors065"
  test "the error text cuts a long response body at 1 KiB and counts the bytes left out" do
    body = String.duplicate("a", 3_000)

    err =
      PetstoreClient.Errors.ApiException.exception(
        message: "bad gateway",
        status_code: 502,
        response_body: body
      )

    assert PetstoreClient.Errors.ApiException.message(err) ==
             "bad gateway\nHTTP status code: 502\nResponse body: " <>
               String.duplicate("a", 1_024) <> "... (1976 more bytes)"

    assert byte_size(err.response_body) == 3_000
  end

  @tag bhv: "misc280"
  test "when a rendered message truncates a response body it states how many bytes were left out" do
    body = String.duplicate("b", 1_100)

    err =
      PetstoreClient.Errors.ApiException.exception(
        message: "bad gateway",
        status_code: 502,
        response_body: body
      )

    assert PetstoreClient.Errors.ApiException.message(err) =~ "... (76 more bytes)"
  end

  @tag bhv: "errors086"
  test "a message truncates a body only above 1 KiB and the full body stays on the error" do
    body = String.duplicate("a", 1_024)
    err = PetstoreClient.Errors.ApiException.exception(message: "boom", response_body: body)

    assert PetstoreClient.Errors.ApiException.message(err) == "boom\nResponse body: " <> body
  end

  @tag bhv: "errors001"
  test "escapes control characters in the rendered body" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        message: "boom",
        response_body: "a\r\nb\tc" <> <<1>> <> "d" <> <<127>>
      )

    assert PetstoreClient.Errors.ApiException.message(err) ==
             "boom\nResponse body: a\\r\\nb\\tc\\x01d\\x7F"

    assert err.response_body == "a\r\nb\tc" <> <<1>> <> "d" <> <<127>>
  end

  @tag bhv: "errors023"
  test "rendered form masks credential headers" do
    headers = %{
      "authorization" => "Bearer s1",
      "proxy-authorization" => "Basic s2",
      "cookie" => "sid=s3",
      "Set-Cookie" => ["sid=s4", "pref=s4b"],
      "www-authenticate" => "Bearer realm=s5",
      "proxy-authenticate" => "Basic realm=s6",
      "x-api-key" => "s7",
      "x-auth-token" => "s8",
      "x-client-secret" => "s9",
      "x-id" => "1"
    }

    err =
      PetstoreClient.Errors.ApiException.exception(
        message: "boom",
        response_headers: PetstoreClient.ResponseHeaders.new(headers)
      )

    rendered = PetstoreClient.Errors.ApiException.message(err)

    for secret <- ["s1", "s2", "s3", "s4", "s5", "s6", "s7", "s8", "s9"] do
      refute rendered =~ secret
    end

    assert rendered =~ ~s("x-id":"1")
    assert rendered =~ ~s("authorization":"***")
    assert rendered =~ ~s("set-cookie":["***","***"])
    assert err.response_headers == PetstoreClient.ResponseHeaders.new(headers)
  end

  @tag bhv: "errors011"
  test "an error built from a response names the request in its message and fields" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        message: "boom",
        status_code: 502,
        request_method: "GET",
        request_path: "/items/7",
        response_body: "upstream down"
      )

    assert PetstoreClient.Errors.ApiException.message(err) ==
             "boom\nHTTP status code: 502\nRequest: GET /items/7\nResponse body: upstream down"

    for partial <- [[request_method: "GET"], [request_path: "/items/7"], []] do
      bare =
        PetstoreClient.Errors.ApiException.exception(
          [message: "boom", status_code: 502] ++ partial
        )

      assert PetstoreClient.Errors.ApiException.message(bare) == "boom\nHTTP status code: 502"
    end
  end

  @tag bhv: "errors007"
  test "from response records the request method and path without the query string" do
    err = PetstoreClient.Errors.ApiException.from_response(404, %{}, nil)

    from_url =
      PetstoreClient.Errors.ApiException.with_request(
        err,
        :get,
        "https://api.example.com/items/7?key=hunter2#top"
      )

    assert from_url.request_method == "GET"
    assert from_url.request_path == "/items/7"
    refute Exception.message(from_url) =~ "hunter2"

    from_path = PetstoreClient.Errors.ApiException.with_request(err, "post", "/items?page=2")
    assert from_path.request_method == "POST"
    assert from_path.request_path == "/items"

    assert PetstoreClient.Errors.ApiException.with_request(err, :get, "https://api.example.com").request_path ==
             "/"

    assert PetstoreClient.Errors.ApiException.with_request(from_url, :delete, "/other") ==
             from_url

    assert PetstoreClient.Errors.ApiException.with_request(:not_an_error, :get, "/items") ==
             :not_an_error
  end

  @tag bhv: "errors075"
  test "a rendered error body cut at its size limit never splits a multi byte character" do
    # 1023 ASCII bytes and then a four-byte character: the 1 KiB cut would fall inside it, so
    # it steps back to the start of the character, shows no half of it and counts the eight
    # bytes left out from there.
    body = String.duplicate("x", 1_023) <> "😀" <> "tail"

    err =
      PetstoreClient.Errors.ApiException.exception(
        message: "boom",
        status_code: 500,
        response_body: body
      )

    message = PetstoreClient.Errors.ApiException.message(err)

    assert String.valid?(message)

    assert message ==
             "boom\nHTTP status code: 500\nResponse body: " <>
               String.duplicate("x", 1_023) <> "... (8 more bytes)"
  end

  @tag bhv: "errors079"
  test "attaching request details keeps the first complete request and ignores later ones" do
    error = PetstoreClient.Errors.ApiException.exception(message: "boom")

    first =
      PetstoreClient.Errors.ApiException.with_request(
        error,
        :get,
        "https://api.example.com/items?key=1"
      )

    assert first.request_method == "GET"
    assert first.request_path == "/items"

    assert PetstoreClient.Errors.ApiException.with_request(first, :post, "/other") == first

    incomplete = %{error | request_method: "PUT"}

    assert PetstoreClient.Errors.ApiException.with_request(incomplete, :delete, "/later") ==
             incomplete
  end

  @tag bhv: "errors002"
  test "every status exception carries the request context" do
    modules = [
      PetstoreClient.Errors.ApiException,
      PetstoreClient.Errors.ClientException,
      PetstoreClient.Errors.BadRequestException,
      PetstoreClient.Errors.UnauthorizedException,
      PetstoreClient.Errors.ForbiddenException,
      PetstoreClient.Errors.NotFoundException,
      PetstoreClient.Errors.ConflictException,
      PetstoreClient.Errors.UnprocessableEntityException,
      PetstoreClient.Errors.TooManyRequestsException,
      PetstoreClient.Errors.PaymentRequiredException,
      PetstoreClient.Errors.MethodNotAllowedException,
      PetstoreClient.Errors.RequestTimeoutException,
      PetstoreClient.Errors.GoneException,
      PetstoreClient.Errors.PayloadTooLargeException,
      PetstoreClient.Errors.UnsupportedMediaTypeException,
      PetstoreClient.Errors.LockedException,
      PetstoreClient.Errors.NotImplementedException,
      PetstoreClient.Errors.BadGatewayException,
      PetstoreClient.Errors.ServiceUnavailableException,
      PetstoreClient.Errors.GatewayTimeoutException,
      PetstoreClient.Errors.ServerException,
      PetstoreClient.Errors.InternalServerErrorException,
      PetstoreClient.Errors.NetworkException,
      PetstoreClient.Errors.NetworkTimeoutException,
      PetstoreClient.Errors.ResponseTooLargeException
    ]

    for module <- modules do
      err =
        PetstoreClient.Errors.ApiException.with_request(
          module.exception(%{message: "boom"}),
          :put,
          "https://h.example/a/b?k=v"
        )

      assert err.__struct__ == module
      assert err.request_method == "PUT"
      assert err.request_path == "/a/b"
      assert Exception.message(err) =~ "\nRequest: PUT /a/b"
    end
  end

  @tag bhv: "errors010"
  test "an error built from a response keeps a scalar JSON body as its error body" do
    err = PetstoreClient.Errors.ApiException.from_response(500, %{}, ~s("overloaded"))

    assert err.error_body == "overloaded"
    assert err.response_body == ~s("overloaded")
  end

  @tag bhv: "errors005"
  test "from response leaves the error body null when the body is not json" do
    err = PetstoreClient.Errors.ApiException.from_response(500, %{}, "<html>oops</html>")

    assert err.error_body == nil
    assert err.response_body == "<html>oops</html>"
  end

  @tag bhv: "errors012"
  test "an error built from a response with no request keeps the plain message" do
    err = PetstoreClient.Errors.ApiException.from_response(500, %{}, ~s({"k":"v"}))

    assert err.request_method == nil
    refute Exception.message(err) =~ "Request:"
  end

  @tag bhv: "errors008"
  test "an error body that starts with a BOM is parsed" do
    body = <<0xEF, 0xBB, 0xBF>> <> ~s({"code":1})
    err = PetstoreClient.Errors.ApiException.from_response(404, %{}, body)

    assert err.error_body == %{"code" => 1}
    assert err.response_body == body
  end

  @tag bhv: "errors009"
  test "a deeply nested error body is refused" do
    body = String.duplicate("[", 1_500) <> String.duplicate("]", 1_500)
    err = PetstoreClient.Errors.ApiException.from_response(500, %{}, body)

    assert %PetstoreClient.Errors.InternalServerErrorException{} = err
    assert err.error_body == nil
    assert err.response_body == body
  end

  @tag bhv: "errors017"
  test "the typed error body of a malformed JSON body raises a serialization error" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 500,
        response_body: "<html>oops</html>",
        response_headers: PetstoreClient.ResponseHeaders.new(%{})
      )

    assert_raise PetstoreClient.Errors.SerializationException, fn ->
      PetstoreClient.Errors.ApiException.typed_error_body(err, "Category")
    end
  end

  @tag bhv: "langelixir005"
  test "a typed view of an error body is built from the bodys own fields" do
    err = PetstoreClient.Errors.ApiException.from_response(404, %{}, ~s({"id":42,"name":"Dogs"}))

    body = PetstoreClient.Errors.ApiException.typed_error_body(err, "Category")
    assert %PetstoreClient.Models.Category{} = body
    assert body.id == 42
  end

  describe "OAuth2ServerError message" do
    @tag bhv: "errors046"
    test "an OAuth2 server exception message takes one of three forms by which fields the response carries" do
      raw =
        PetstoreClient.Errors.OAuth2ServerException.exception(
          status_code: 502,
          raw_body: "<html>bad gateway</html>"
        )

      code =
        PetstoreClient.Errors.OAuth2ServerException.exception(
          status_code: 400,
          code: "invalid_grant"
        )

      described =
        PetstoreClient.Errors.OAuth2ServerException.exception(
          status_code: 400,
          code: "invalid_grant",
          description: "refresh token expired"
        )

      assert Exception.message(raw) == "API returned status code 502"
      assert Exception.message(code) == "invalid_grant"

      assert Exception.message(described) ==
               "refresh token expired"
    end

    @tag bhv: "authoauthtwotokenmgr047"
    test "an OAuth2 server error without an error code takes its message from the raw body" do
      err =
        PetstoreClient.Errors.OAuth2ServerException.exception(
          status_code: 502,
          raw_body: "Bad Gateway"
        )

      assert Exception.message(err) == "Bad Gateway"
    end

    @tag bhv: "errors049"
    test "an OAuth2 server error with no description takes the error code as its message" do
      err =
        PetstoreClient.Errors.OAuth2ServerException.exception(
          status_code: 400,
          code: "invalid_grant"
        )

      assert Exception.message(err) == "invalid_grant"
    end

    @tag bhv: "authoauthtwotokenmgr042"
    test "a token server error shows the words of the server as its message" do
      err =
        PetstoreClient.Errors.OAuth2ServerException.exception(
          status_code: 400,
          code: "invalid_grant",
          description: "refresh token expired"
        )

      assert Exception.message(err) ==
               "refresh token expired"
    end
  end

  @tag bhv: "errors013"
  test "get typed error body deserializes the body into the given class" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 400,
        response_body: ~s({"id":42,"name":"Dogs"}),
        response_headers: PetstoreClient.ResponseHeaders.new(%{})
      )

    body = PetstoreClient.Errors.ApiException.typed_error_body(err, "Category")
    assert %PetstoreClient.Models.Category{} = body
    assert body.id == 42
    assert body.name == "Dogs"
  end

  @tag bhv: "errors016"
  test "the typed error body is null for an empty response body" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 500,
        response_body: "",
        response_headers: PetstoreClient.ResponseHeaders.new(%{})
      )

    assert PetstoreClient.Errors.ApiException.typed_error_body(err, "Category") == nil
  end

  @tag bhv: "errors015"
  test "get typed error body returns null when there is no response body" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 500,
        response_body: nil,
        response_headers: PetstoreClient.ResponseHeaders.new(%{})
      )

    assert PetstoreClient.Errors.ApiException.typed_error_body(err, "Category") == nil
  end

  @tag bhv: "errors014"
  test "get typed error body ignores extraneous fields not on the model" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 422,
        response_body: ~s({"id":1,"name":"Cat","extra":"drop-me"}),
        response_headers: PetstoreClient.ResponseHeaders.new(%{})
      )

    body = PetstoreClient.Errors.ApiException.typed_error_body(err, "Category")
    assert %PetstoreClient.Models.Category{} = body
    assert body.id == 1
    assert body.name == "Cat"
  end

  @tag bhv: "errors201"
  test "an error is retryable exactly for the statuses the client retries" do
    for status <- [408, 409, 429, 500, 502, 503, 504, 599] do
      error = PetstoreClient.Errors.ApiException.from_response(status, %{}, nil)
      assert PetstoreClient.Errors.ApiException.retryable?(error), "status #{status}"
    end

    for status <- [400, 401, 403, 404, 422, 501, 302] do
      error = PetstoreClient.Errors.ApiException.from_response(status, %{}, nil)
      refute PetstoreClient.Errors.ApiException.retryable?(error), "status #{status}"
    end
  end

  @tag bhv: "errors202"
  test "an error exposes the x request id response header as its request id" do
    from = fn headers -> PetstoreClient.Errors.ApiException.from_response(500, headers, nil) end

    assert PetstoreClient.Errors.ApiException.request_id(from.(%{"X-Request-ID" => "abc"})) ==
             "abc"

    assert PetstoreClient.Errors.ApiException.request_id(from.(%{"x-request-id" => "abc"})) ==
             "abc"

    assert PetstoreClient.Errors.ApiException.request_id(from.(%{"other" => "abc"})) == nil

    assert PetstoreClient.Errors.ApiException.request_id(
             PetstoreClient.Errors.ApiException.exception(message: "no response")
           ) == nil
  end

  defmodule ExactFactory do
    def from_error_response(status, headers, body),
      do:
        PetstoreClient.Errors.ApiException.exception(
          message: "exact",
          status_code: status,
          response_headers: headers,
          response_body: body
        )
  end

  defmodule RangeFactory do
    def from_error_response(status, headers, body),
      do:
        PetstoreClient.Errors.ApiException.exception(
          message: "range",
          status_code: status,
          response_headers: headers,
          response_body: body
        )
  end

  defmodule DefaultFactory do
    def from_error_response(status, headers, body),
      do:
        PetstoreClient.Errors.ApiException.exception(
          message: "default",
          status_code: status,
          response_headers: headers,
          response_body: body
        )
  end

  @tag bhv: "errors203"
  test "the error factory of an operation is chosen by exact status then range then default" do
    errors = %{"404" => ExactFactory, "4XX" => RangeFactory, "default" => DefaultFactory}

    from = fn status, map ->
      PetstoreClient.Errors.ApiException.from_response(status, %{}, "{}", map)
    end

    assert from.(404, errors).message == "exact"
    assert from.(418, errors).message == "range"
    assert from.(502, errors).message == "default"
    assert %PetstoreClient.Errors.BadGatewayException{} = from.(502, %{})
    assert %PetstoreClient.Errors.NotFoundException{} = from.(404, %{"5XX" => RangeFactory})
  end

  @tag bhv: "errors209"
  test "the message of an API error is the words of the server read in one fixed order" do
    for {body, expected} <- [
          {~s({"message":"first","error_description":"second","error":"third","detail":"fourth","title":"fifth"}),
           "first"},
          {~s({"title":"fifth","detail":"fourth","error":"third","error_description":"second"}),
           "second"},
          {~s({"title":"fifth","detail":"fourth","error":"third"}), "third"},
          {~s({"error":{"code":"denied","message":"nested words"}}), "nested words"},
          {~s({"title":"fifth","detail":"fourth"}), "fourth"},
          {~s({"title":"fifth"}), "fifth"},
          {~s({"message":" ","title":"fifth"}), "fifth"},
          {~s({"message":7,"errors":[]}), "API returned status code 400"},
          {~s("just words"), "just words"},
          {~s(["words"]), "API returned status code 400"}
        ] do
      assert PetstoreClient.Errors.ApiException.from_response(400, %{}, body).message == expected,
             body
    end
  end

  @tag bhv: "errors210"
  test "a short line of plain text is the message of its error and markup is not" do
    for {body, expected} <- [
          {"gone\n", "gone"},
          {"<html>gone</html>", "API returned status code 400"},
          {~s({"message":), "API returned status code 400"},
          {"one\ntwo", "API returned status code 400"},
          {"null", "API returned status code 400"},
          {"", "API returned status code 400"}
        ] do
      assert PetstoreClient.Errors.ApiException.from_response(400, %{}, body).message == expected,
             body
    end

    long_text =
      PetstoreClient.Errors.ApiException.from_response(400, %{}, String.duplicate("a", 513))

    assert long_text.message == "API returned status code 400"
  end

  @tag bhv: "errors211"
  test "a message taken from a response is one line and is cut at a fixed size" do
    message_of = fn words ->
      PetstoreClient.Errors.ApiException.from_response(
        400,
        %{},
        ~s({"message":") <> words <> ~s("})
      ).message
    end

    assert message_of.("a\\n\\t b") == "a b"
    assert message_of.(String.duplicate("a", 512)) == String.duplicate("a", 512)
    assert message_of.(String.duplicate("a", 600)) == String.duplicate("a", 512) <> "..."

    assert message_of.(String.duplicate("a", 511) <> "\u00e9") ==
             String.duplicate("a", 511) <> "..."
  end

  @tag bhv: "errors213"
  test "an error with no words from the server takes the description of its response" do
    errors = %{"404" => {PetstoreClient.Errors.ApiException, "The thing does not exist"}}

    for body <- [nil, "", "{}", "<html></html>"] do
      error = PetstoreClient.Errors.ApiException.from_response(404, %{}, body, errors)
      assert error.message == "The thing does not exist"
      assert %PetstoreClient.Errors.NotFoundException{} = error
    end

    assert PetstoreClient.Errors.ApiException.from_response(
             404,
             %{},
             ~s({"message":"server words"}),
             errors
           ).message == "server words"
  end

  @tag bhv: "errors212"
  test "the member a declared error schema marks as its message is read first" do
    for title <- [~s("other"), "7"] do
      body = ~s({"title":) <> title <> ~s(,"reason":"marked words"})

      assert PetstoreClient.Errors.NotImplementedModelException.from_error_response(
               501,
               %{},
               body
             ).message == "marked words"
    end
  end

  @tag bhv: "errors204"
  test "a body that does not match its declared error schema keeps the raw body and a cause" do
    error =
      PetstoreClient.Errors.UnexpectedFailureException.from_error_response(400, %{}, "[1, 2")

    assert error.__struct__ ==
             PetstoreClient.Errors.ApiException.from_response(400, %{}, "[1, 2").__struct__

    assert error.response_body == "[1, 2"
    assert error.status_code == 400
    assert %PetstoreClient.Errors.SerializationException{} = error.cause
  end

  @tag bhv: "langelixir006"
  test "a declared error schema yields an error that is an API error and each ancestor kind" do
    error = PetstoreClient.Errors.UnexpectedFailureException.exception(%{})

    assert PetstoreClient.Errors.ApiException.api_error?(error)

    assert PetstoreClient.Errors.ApiException.specialises?(
             error,
             PetstoreClient.Errors.ApiException
           )

    assert PetstoreClient.Errors.UnexpectedFailureException.typed_error_body(error) == nil
    assert PetstoreClient.Errors.OpenAPIException.open_api_error?(error)
  end

  describe "SDK error grouping" do
    @tag bhv: "errors025"
    test "a serialization error is a root error of the SDK" do
      api_error = PetstoreClient.Errors.ApiException.exception(status_code: 500, message: "boom")
      typed_error = PetstoreClient.Errors.BadRequestException.exception(%{message: "nope"})
      serialization_error = %PetstoreClient.Errors.SerializationException{message: "bad json"}

      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(api_error)
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(typed_error)
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(serialization_error)
    end

    @tag bhv: "errors045"
    test "the OAuth2 errors are rooted at the branded base not at API error" do
      token = %PetstoreClient.Errors.OAuth2TokenException{message: "missing access_token"}

      server = %PetstoreClient.Errors.OAuth2ServerException{
        status_code: 400,
        message: "invalid_grant"
      }

      refute PetstoreClient.Errors.ApiException.api_error?(token)
      refute PetstoreClient.Errors.ApiException.api_error?(server)
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(token)
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(server)
    end

    @tag bhv: "errors047"
    test "a typed internal server error is an API error a server error and the branded root" do
      err = PetstoreClient.Errors.ApiException.from_response(500, %{}, "boom")

      assert %PetstoreClient.Errors.InternalServerErrorException{} = err
      assert PetstoreClient.Errors.ApiException.api_error?(err)
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(err)
    end

    @tag bhv: "errors018"
    test "a typed error is an API error and the branded root of the SDK error family" do
      modules = PetstoreClient.Errors.OpenAPIException.exceptions()

      assert PetstoreClient.Errors.ApiException in modules
      assert PetstoreClient.Errors.BadRequestException in modules
      assert PetstoreClient.Errors.SerializationException in modules
      assert PetstoreClient.Errors.ResponseTooLargeException in modules
    end

    @tag bhv: "errors044"
    test "every error lives in the errors package and the package root exports it" do
      errors = PetstoreClient.errors()

      assert PetstoreClient.Errors.ApiException in errors
      refute PetstoreClient.Errors.OpenAPIException in errors

      for error <- errors do
        assert Code.ensure_loaded?(error)
        assert ["PetstoreClient", "Errors", _name] = Module.split(error)
      end
    end

    @tag bhv: "errors094"
    test "every SDK error including serialization network and OAuth errors is the root error" do
      # Elixir's `rescue e in [...]` clause needs a compile-time literal list
      # of exception modules, so a runtime list cannot be spliced in. The
      # idiomatic equivalent is to rescue the error and assert membership in
      # the canonical `exceptions/0` list, which is the single source of truth.
      caught =
        try do
          raise PetstoreClient.Errors.BadRequestException, %{message: "nope"}
        rescue
          e -> e
        end

      assert caught.__struct__ in PetstoreClient.Errors.OpenAPIException.exceptions()
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(caught)
    end

    @tag bhv: "langelixir007"
    test "network and OAuth failures are recognised as SDK errors by the family checks" do
      for err <- [
            PetstoreClient.Errors.NetworkException.exception(message: "refused"),
            PetstoreClient.Errors.NetworkTimeoutException.exception(message: "timed out"),
            %PetstoreClient.Errors.OAuth2TokenException{message: "no access_token"},
            %PetstoreClient.Errors.OAuth2ServerException{
              status_code: 400,
              message: "invalid_grant"
            }
          ] do
        assert PetstoreClient.Errors.OpenAPIException.open_api_error?(err)
      end
    end

    @tag bhv: "errors003"
    test "every status specific error accepts an optional cause" do
      cause = %RuntimeError{message: "root cause"}

      for module <- [
            PetstoreClient.Errors.BadRequestException,
            PetstoreClient.Errors.UnauthorizedException,
            PetstoreClient.Errors.ForbiddenException,
            PetstoreClient.Errors.NotFoundException,
            PetstoreClient.Errors.ConflictException,
            PetstoreClient.Errors.UnprocessableEntityException,
            PetstoreClient.Errors.TooManyRequestsException,
            PetstoreClient.Errors.PaymentRequiredException,
            PetstoreClient.Errors.MethodNotAllowedException,
            PetstoreClient.Errors.RequestTimeoutException,
            PetstoreClient.Errors.GoneException,
            PetstoreClient.Errors.PayloadTooLargeException,
            PetstoreClient.Errors.UnsupportedMediaTypeException,
            PetstoreClient.Errors.LockedException,
            PetstoreClient.Errors.NotImplementedException,
            PetstoreClient.Errors.BadGatewayException,
            PetstoreClient.Errors.ServiceUnavailableException,
            PetstoreClient.Errors.GatewayTimeoutException,
            PetstoreClient.Errors.InternalServerErrorException,
            PetstoreClient.Errors.ClientException,
            PetstoreClient.Errors.ServerException
          ] do
        assert module.exception(%{message: "boom", cause: cause}).cause == cause
        assert module.exception(%{message: "boom"}).cause == nil
      end
    end

    # Elixir exceptions have no inheritance, so the family predicates express
    # the hierarchy: a 404 is a NotFoundException, a ClientException and an ApiException; a
    # 500 is an InternalServerErrorException, a ServerException and an ApiException; a
    # NetworkTimeoutException is a NetworkException and an ApiException.
    @tag bhv: "errors095"
    test "a typed error for a 4xx or 5xx status is found by its status class family check" do
      not_found =
        PetstoreClient.Errors.NotFoundException.exception(%{message: "missing", status_code: 404})

      assert PetstoreClient.Errors.ClientException.client_error?(not_found)
      refute PetstoreClient.Errors.ServerException.server_error?(not_found)
      refute PetstoreClient.Errors.NetworkException.network_error?(not_found)
      assert PetstoreClient.Errors.ApiException.api_error?(not_found)
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(not_found)

      internal =
        PetstoreClient.Errors.InternalServerErrorException.exception(%{
          message: "boom",
          status_code: 500
        })

      assert PetstoreClient.Errors.ServerException.server_error?(internal)
      refute PetstoreClient.Errors.ClientException.client_error?(internal)
      assert PetstoreClient.Errors.ApiException.api_error?(internal)
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(internal)

      timeout = PetstoreClient.Errors.NetworkTimeoutException.exception(message: "timed out")
      assert PetstoreClient.Errors.NetworkException.network_error?(timeout)
      assert PetstoreClient.Errors.ApiException.api_error?(timeout)

      refute PetstoreClient.Errors.NetworkException.network_error?(
               PetstoreClient.Errors.ApiException.exception(message: "x")
             )

      too_large =
        PetstoreClient.Errors.ResponseTooLargeException.exception(status_code: 200, limit: 1024)

      assert PetstoreClient.Errors.ApiException.api_error?(too_large)
      refute PetstoreClient.Errors.NetworkException.network_error?(too_large)
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(too_large)
      assert too_large.message == "Response body exceeds the limit of 1024 bytes"

      serialization = %PetstoreClient.Errors.SerializationException{message: "bad"}
      refute PetstoreClient.Errors.ApiException.api_error?(serialization)
      refute PetstoreClient.Errors.ApiException.api_error?(%ArgumentError{message: "unrelated"})
    end

    @tag bhv: "errors080"
    test "a typed HTTP error is caught by a handler for the SDK root error and keeps its status code" do
      typed = PetstoreClient.Errors.ApiException.from_response(404, %{}, "gone")

      caught =
        try do
          raise typed
        rescue
          error -> error
        end

      assert %PetstoreClient.Errors.NotFoundException{} = caught
      assert caught.status_code == 404
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(caught)
      assert PetstoreClient.Errors.ClientException.client_error?(caught)
    end

    @tag bhv: "errors033"
    test "a not-found error is a client error and an API error" do
      err = PetstoreClient.Errors.ApiException.from_response(404, %{}, nil)

      assert %PetstoreClient.Errors.NotFoundException{} = err
      assert PetstoreClient.Errors.ClientException.client_error?(err)
      assert PetstoreClient.Errors.ApiException.api_error?(err)
    end

    @tag bhv: "errors061"
    test "a bad request error is a client error an API error and an Open API error" do
      err = PetstoreClient.Errors.ApiException.from_response(400, %{}, nil)

      assert %PetstoreClient.Errors.BadRequestException{} = err
      assert PetstoreClient.Errors.ClientException.client_error?(err)
      assert PetstoreClient.Errors.ApiException.api_error?(err)
      assert PetstoreClient.Errors.OpenAPIException.open_api_error?(err)
    end

    @tag bhv: "errors066"
    test "a 429 response becomes a too many requests error that is a client error" do
      err = PetstoreClient.Errors.ApiException.from_response(429, %{"retry-after" => "3"}, nil)

      assert %PetstoreClient.Errors.TooManyRequestsException{status_code: 429} = err
      assert err.message == "API returned status code 429"

      assert PetstoreClient.Errors.TooManyRequestsException.exception("slow down").status_code ==
               429

      assert PetstoreClient.Errors.ClientException.client_error?(err)
      assert PetstoreClient.Errors.ApiException.api_error?(err)
    end

    # The public status factory every generated operation and the OpenID
    # Connect discovery request use: the most specific error for each status,
    # with the status, headers and body kept and a JSON body parsed.
    @tag bhv: "errors006"
    test "from response maps every status to its exception" do
      headers = %{"x-request-id" => "abc"}

      for {status, module} <- [
            {400, PetstoreClient.Errors.BadRequestException},
            {401, PetstoreClient.Errors.UnauthorizedException},
            {403, PetstoreClient.Errors.ForbiddenException},
            {404, PetstoreClient.Errors.NotFoundException},
            {409, PetstoreClient.Errors.ConflictException},
            {422, PetstoreClient.Errors.UnprocessableEntityException},
            {429, PetstoreClient.Errors.TooManyRequestsException},
            {402, PetstoreClient.Errors.PaymentRequiredException},
            {405, PetstoreClient.Errors.MethodNotAllowedException},
            {408, PetstoreClient.Errors.RequestTimeoutException},
            {410, PetstoreClient.Errors.GoneException},
            {413, PetstoreClient.Errors.PayloadTooLargeException},
            {415, PetstoreClient.Errors.UnsupportedMediaTypeException},
            {423, PetstoreClient.Errors.LockedException},
            {501, PetstoreClient.Errors.NotImplementedException},
            {502, PetstoreClient.Errors.BadGatewayException},
            {503, PetstoreClient.Errors.ServiceUnavailableException},
            {504, PetstoreClient.Errors.GatewayTimeoutException},
            {418, PetstoreClient.Errors.ClientException},
            {500, PetstoreClient.Errors.InternalServerErrorException},
            {599, PetstoreClient.Errors.ServerException},
            {302, PetstoreClient.Errors.ApiException},
            # A status outside 400-599 is neither a ClientException nor a
            # ServerException: the 5xx arm stops at 599, so 600 is an ApiException.
            {600, PetstoreClient.Errors.ApiException}
          ] do
        err = PetstoreClient.Errors.ApiException.from_response(status, headers, ~s({"k":"v"}))

        assert err.__struct__ == module
        assert err.status_code == status
        assert err.response_headers == PetstoreClient.ResponseHeaders.new(headers)
        assert err.response_body == ~s({"k":"v"})
        assert err.error_body == %{"k" => "v"}
        assert PetstoreClient.Errors.ApiException.api_error?(err)
        assert PetstoreClient.Errors.ClientException.client_error?(err) == status in 400..499
        assert PetstoreClient.Errors.ServerException.server_error?(err) == status in 500..599
      end
    end

    @tag bhv: "errors050"
    test "response headers render in the error text as compact sorted JSON" do
      error =
        PetstoreClient.Errors.ApiException.exception(
          message: "boom",
          response_headers:
            PetstoreClient.ResponseHeaders.new(%{
              "x-zeta" => "2",
              "x-alpha" => "https://example.com/a/b"
            })
        )

      assert PetstoreClient.Errors.ApiException.message(error) =~
               ~s(Response headers: {"x-alpha":"https://example.com/a/b","x-zeta":"2"})
    end

    @tag bhv: "errors053"
    test "each named error pins its own HTTP status code" do
      assert PetstoreClient.Errors.NotFoundException.exception(%{status_code: 500}).status_code ==
               404

      assert PetstoreClient.Errors.TooManyRequestsException.exception(%{status_code: 500}).status_code ==
               429

      assert PetstoreClient.Errors.InternalServerErrorException.exception(%{status_code: 404}).status_code ==
               500
    end

    @tag bhv: "errors055"
    test "status error constructors default the response context to null" do
      error = PetstoreClient.Errors.NotFoundException.exception("gone")

      assert error.response_headers == nil
      assert error.response_body == nil
      assert error.error_body == nil
    end

    @tag bhv: "errors056"
    test "a status at or above 600 yields the base error and not a server error" do
      for status <- [600, 700] do
        error = PetstoreClient.Errors.ApiException.from_response(status, nil, nil)

        assert error.__struct__ == PetstoreClient.Errors.ApiException
        refute PetstoreClient.Errors.ServerException.server_error?(error)
      end
    end

    @tag bhv: "errors020"
    test "a network error is an API error with status zero" do
      assert PetstoreClient.Errors.NetworkException.exception(message: "refused").status_code == 0

      assert PetstoreClient.Errors.NetworkTimeoutException.exception(message: "timed out").status_code ==
               0
    end

    @tag bhv: "langelixir008"
    test "an exception the SDK did not raise is not classified as an SDK error" do
      refute PetstoreClient.Errors.OpenAPIException.open_api_error?(%RuntimeError{
               message: "unrelated"
             })

      refute PetstoreClient.Errors.OpenAPIException.open_api_error?(%ArgumentError{
               message: "unrelated"
             })

      refute PetstoreClient.Errors.OpenAPIException.open_api_error?(:not_an_exception)
      refute PetstoreClient.Errors.OpenAPIException.open_api_error?(%{message: "plain map"})
    end
  end

  @tag bhv: "skills001"
  test "the skills guide names the root error and the error types that are siblings of the API error" do
    skills = File.read!("SKILLS.md")

    assert skills =~ "root grouping"
    assert skills =~ "`SerializationException` (a body could not be encoded or decoded)"
    assert skills =~ "`OAuth2ServerException` (token endpoint answered 4xx or 5xx)"
    assert skills =~ "`OAuth2TokenException` (token endpoint answered unusably)"
  end

  describe "errors without a response" do
    @tag bhv: "errors074"
    test "an error with no HTTP response renders its text as the message alone" do
      message =
        PetstoreClient.Errors.ApiException.message(
          PetstoreClient.Errors.ApiException.exception(
            status_code: 0,
            message: "connection reset"
          )
        )

      assert message =~ "connection reset"
      refute message =~ "HTTP status code"
    end

    @tag bhv: "errors084"
    test "an error built without an HTTP response reports a status code of zero by default" do
      assert PetstoreClient.Errors.ApiException.exception(message: "boom").status_code == 0
    end
  end

  @tag bhv: "errors072"
  test "a typed view of an error body with a byte order mark decodes the same as without it" do
    bom = <<0xEF, 0xBB, 0xBF>> <> ~s({"id":42,"name":"Dogs"})
    with_bom = PetstoreClient.Errors.ApiException.from_response(404, %{}, bom)

    without_bom =
      PetstoreClient.Errors.ApiException.from_response(404, %{}, ~s({"id":42,"name":"Dogs"}))

    typed = PetstoreClient.Errors.ApiException.typed_error_body(with_bom, "Category")

    assert typed == PetstoreClient.Errors.ApiException.typed_error_body(without_bom, "Category")
    assert typed.id == 42
  end

  @tag bhv: "errors073"
  test "an error body within the shared depth limit is parsed and kept as structured data" do
    depth = 200
    body = String.duplicate(~s({"a":), depth) <> "1" <> String.duplicate("}", depth)
    err = PetstoreClient.Errors.ApiException.from_response(500, %{}, body)

    assert %PetstoreClient.Errors.InternalServerErrorException{} = err
    assert Enum.reduce(1..depth, err.error_body, fn _, acc -> acc["a"] end) == 1
  end

  @tag bhv: "errors085"
  test "a control character in an error body appears escaped in the rendered message" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 500,
        message: "boom",
        response_body: "a\r\nb"
      )

    assert PetstoreClient.Errors.ApiException.message(err) ==
             "boom\nHTTP status code: 500\nResponse body: a\\r\\nb"
  end

  @tag bhv: "errors087"
  test "authorization cookie and challenge headers are masked in the rendered message" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 401,
        message: "denied",
        response_headers:
          PetstoreClient.ResponseHeaders.new(%{
            "authorization" => "Bearer abc",
            "www-authenticate" => "Basic realm=x"
          }),
        response_body: ""
      )

    message = PetstoreClient.Errors.ApiException.message(err)
    refute message =~ "Bearer abc"
    refute message =~ "realm=x"
  end

  @tag bhv: "errors088"
  test "the rendered message omits the status header and body sections that are absent or empty" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        status_code: 500,
        message: "down",
        response_headers: PetstoreClient.ResponseHeaders.new(%{}),
        response_body: ""
      )

    assert PetstoreClient.Errors.ApiException.message(err) == "down\nHTTP status code: 500"
  end

  @tag bhv: "errors089"
  test "an error with no message whether null or empty renders a default message text" do
    for message <- [nil, ""] do
      err = PetstoreClient.Errors.ApiException.exception(status_code: 0, message: message)

      assert PetstoreClient.Errors.ApiException.message(err) ==
               "Error message: the server returns an error"
    end
  end

  @tag bhv: "errors090"
  test "an error with no response data keeps its body and headers as null rather than empty values" do
    err =
      PetstoreClient.Errors.ApiException.exception(status_code: 0, message: "connection reset")

    assert err.response_body == nil
    assert err.response_headers == nil
  end

  @tag bhv: "errors091"
  test "the rendered error message includes the method and path with path parameters substituted" do
    err =
      PetstoreClient.Errors.ApiException.from_response(404, %{}, "missing")
      |> PetstoreClient.Errors.ApiException.with_request(:get, "/items/7")

    assert Exception.message(err) =~ "Request: GET /items/7"
  end

  @tag bhv: "errors093"
  test "an error built from a response exposes the decoded error body alongside the raw body" do
    bom = <<0xEF, 0xBB, 0xBF>> <> ~s({"a":1})
    err = PetstoreClient.Errors.ApiException.from_response(400, %{}, bom)

    assert %PetstoreClient.Errors.BadRequestException{} = err
    assert err.error_body == %{"a" => 1}
    assert err.response_body == bom
  end

  @tag bhv: "errors096"
  test "a status outside a class range is not classified into that class" do
    for status <- [399, 600] do
      assert %PetstoreClient.Errors.ApiException{} =
               PetstoreClient.Errors.ApiException.from_response(status, %{}, nil)
    end
  end

  @tag bhv: "errors097"
  test "an unrecognised 4xx status raises the generic client error" do
    assert %PetstoreClient.Errors.ClientException{} =
             PetstoreClient.Errors.ApiException.from_response(499, %{}, nil)
  end

  @tag bhv: "misc015"
  test "a typed error body that is valid JSON but not an object is refused with a serialization error" do
    err = PetstoreClient.Errors.ApiException.from_response(400, %{}, "[1, 2]")

    assert_raise PetstoreClient.Errors.SerializationException, fn ->
      PetstoreClient.Errors.ApiException.typed_error_body(err, "Category")
    end
  end

  @tag bhv: "misc016"
  test "a rendered error body shows a fixed number of characters and states how many were omitted" do
    err =
      PetstoreClient.Errors.ApiException.exception(
        message: "bad gateway",
        status_code: 502,
        response_body: String.duplicate("a", 3_000)
      )

    assert PetstoreClient.Errors.ApiException.message(err) ==
             "bad gateway\nHTTP status code: 502\nResponse body: " <>
               String.duplicate("a", 1_024) <> "... (1976 more bytes)"

    assert byte_size(err.response_body) == 3_000
  end

  @tag bhv: "misc018"
  test "a token endpoint error with a non JSON body keeps its status and the raw body text" do
    err =
      PetstoreClient.Errors.OAuth2ServerException.exception(
        status_code: 502,
        raw_body: "<html>bad gateway</html>"
      )

    assert err.status_code == 502
    assert err.code == nil
    assert err.raw_body == "<html>bad gateway</html>"
    assert Exception.message(err) == "API returned status code 502"
  end

  @tag bhv: "misc019"
  test "a request target shown in an error is reduced to its path without query or fragment" do
    err =
      PetstoreClient.Errors.ApiException.with_request(
        PetstoreClient.Errors.ApiException.from_response(404, %{}, nil),
        :get,
        "https://api.example.com/items/1?token=abc#frag"
      )

    assert err.request_method == "GET"
    assert err.request_path == "/items/1"
    refute Exception.message(err) =~ "api.example.com"
    refute Exception.message(err) =~ "token"
  end

  @tag bhv: "misc020"
  test "the rendered error text shows the request line only when the method and path are known" do
    err = PetstoreClient.Errors.ApiException.from_response(404, %{}, nil)

    refute Exception.message(%{err | request_method: "GET"}) =~ "Request:"

    assert Exception.message(PetstoreClient.Errors.ApiException.with_request(err, :get, "/items")) =~
             "Request: GET /items"
  end

  @tag bhv: "misc021"
  test "the request path an error reports keeps the base URL path prefix and drops the query" do
    err =
      PetstoreClient.Errors.ApiException.with_request(
        PetstoreClient.Errors.ApiException.from_response(404, %{}, nil),
        :delete,
        "https://api.example.com/api/v3/items/7?x=1"
      )

    assert err.request_method == "DELETE"
    assert err.request_path == "/api/v3/items/7"
    assert Exception.message(err) =~ "Request: DELETE /api/v3/items/7"
    refute Exception.message(err) =~ "x=1"
  end

  @tag bhv: "misc022"
  test "a server error is an SDK root error whose cause is the API error it wraps" do
    err = PetstoreClient.Errors.ApiException.from_response(500, %{}, nil)

    assert PetstoreClient.Errors.ServerException.server_error?(err)
    assert PetstoreClient.Errors.ApiException.api_error?(err)
    assert PetstoreClient.Errors.OpenAPIException.open_api_error?(err)
  end

  @tag bhv: "misc023"
  test "a 5xx status with no specific class is a generic server error and any other status is a generic error" do
    assert %PetstoreClient.Errors.ServerException{status_code: 599} =
             PetstoreClient.Errors.ApiException.from_response(599, %{}, nil)

    assert %PetstoreClient.Errors.ApiException{status_code: 302} =
             PetstoreClient.Errors.ApiException.from_response(302, %{}, nil)
  end

  @tag bhv: "misc024"
  test "a transport failure keeps the underlying transport error reachable as its cause" do
    transport = %RuntimeError{message: "econnrefused"}
    err = PetstoreClient.Errors.NetworkException.exception(message: "timed out", cause: transport)

    assert err.cause == transport
    assert err.status_code == 0
    assert PetstoreClient.Errors.ApiException.api_error?(err)
  end
end
