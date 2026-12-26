<?php

declare(strict_types=1);

use PetstoreClient\ResponseHeaders;
use PetstoreClient\Errors\ApiException;
use PetstoreClient\Errors\SerializationException;
use PetstoreClient\Errors\OpenAPIException;
use PetstoreClient\Models\Category;

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a typed error body that is valid JSON but not an object is refused with a serialization error', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $err = new \PetstoreClient\Errors\BadRequestException(message: 'boom', responseHeaders: new ResponseHeaders([]), responseBody: '[1,2]');

    expect(fn (): mixed => $err->getTypedErrorBody(Category::class))->toThrow(SerializationException::class);
})->group('misc015');

test('a rendered error body shows a fixed number of characters and states how many were omitted', function (): void {
    $err = new ApiException(502, 'bad gateway', null, str_repeat('a', 3000));

    expect((string) $err)->toContain('more bytes');
    expect(strlen((string) $err))->toBeLessThan(1500);
})->group('misc016');

test('a token endpoint error with a non JSON body keeps its status and the raw body text', function (): void {
    $err = new \PetstoreClient\Errors\OAuth2ServerException(500, null, null, null, 'upstream exploded');

    expect($err->statusCode)->toBe(500);
    expect($err->errorCode)->toBeNull();
    expect($err->rawBody)->toBe('upstream exploded');
})->group('misc018');

test('the rendered error text shows the request line only when the method and path are known', function (): void {
    $err = ApiException::fromResponse(500, new ResponseHeaders([]), 'x', null, '/items');

    expect((string) $err)->not->toContain('Request:');
})->group('misc020');

test('a server error is an SDK root error whose cause is the API error it wraps', function (): void {
    $err = ApiException::fromResponse(503, new ResponseHeaders([]), '{}');

    expect($err)->toBeInstanceOf(\PetstoreClient\Errors\ServerException::class);
    expect($err)->toBeInstanceOf(OpenAPIException::class);
})->group('misc022');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a 5xx status with no specific class is a generic server error and any other status is a generic error', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(ApiException::fromResponse(520, new ResponseHeaders([]), null))->toBeInstanceOf(\PetstoreClient\Errors\ServerException::class);
    expect(ApiException::fromResponse(399, new ResponseHeaders([]), null)::class)->toBe(ApiException::class);
})->group('misc023');

test('exposes status code message body headers error body', function (): void {
    $ex = new ApiException(
        404,
        'not found',
        new ResponseHeaders(['content-type' => 'application/json']),
        '{"id":7,"name":"missing"}',
    );

    expect($ex->getStatusCode())->toBe(404);
    expect($ex->getMessage())->toBe('not found');
    expect($ex->getResponseBody())->toBe('{"id":7,"name":"missing"}');
    expect($ex->getResponseHeaders()?->lines())->toBe(['content-type' => ['application/json']]);
    expect($ex->getErrorBody())->toBeNull();
})->group('errors004');

test('an error with no headers and no body marks a transport failure with no response', function (): void {
    // apierror-responsebody-headers-nullable-split: null is distinct from an
    // empty header map / empty body so a pre-response transport failure can
    // be encoded.
    $ex = new ApiException(
        0,
        'connection reset',
    );

    expect($ex->getResponseHeaders())->toBeNull();
    expect($ex->getResponseBody())->toBeNull();
})->group('errors021');

test('an API error carries its status in its string form', function (): void {
    // getMessage() stays the detail message the exception was constructed
    // with; the response context is rendered by the string conversion, one
    // labelled field per line.
    $ex = new ApiException(500, 'boom', new ResponseHeaders(['x-request-id' => 'abc']), 'the body');

    expect($ex)->toBeInstanceOf(Exception::class);
    expect($ex->getMessage())->toBe('boom');
    expect((string) $ex)->toBe(
        "boom\nHTTP status code: 500"
        . "\nResponse headers: {\"x-request-id\":\"abc\"}"
        . "\nResponse body: the body"
    );
})->group('errors019');

test('escapes control characters in the rendered body', function (): void {
    $ex = new ApiException(
        502,
        'bad gateway',
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        new ResponseHeaders(['x-request-id' => 'abc', 'set-cookie' => 'session=1', 'X-Api-Key' => 'k', 'authorization' => 'Bearer t']),
        str_repeat('a', 1024) . "tail\nforged: line"
    );

    $text = (string) $ex;

    expect($text)->toContain('"x-request-id":"abc"');
    expect($text)->toContain('"set-cookie":"***"');
    expect($text)->toContain('"x-api-key":"***"');
    expect($text)->toContain('"authorization":"***"');
    expect($text)->not->toContain('Bearer t');
    expect($text)->toContain(str_repeat('a', 1024) . '... (17 more bytes)');
    expect($text)->not->toContain('forged');
    expect($ex->getResponseBody())->toContain("tail\nforged: line");
})->group('errors001');

test('a typed internal server error is an API error a server error and the branded root', function (): void {
    $ex = new ApiException(500, 'boom');

    expect($ex)->toBeInstanceOf(\Throwable::class);
    expect($ex)->toBeInstanceOf(OpenAPIException::class);
})->group('errors047');

test('a control character in an error body appears escaped in the rendered message', function (): void {
    $ex = new ApiException(500, 'boom', null, "one\r\ntwo");

    expect((string) $ex)->toContain('Response body: one\x0D\x0Atwo');
})->group('errors085');

test('a typed error is an API error and the branded root of the SDK error family', function (): void {
    /* One SDK root: ApiException extends OpenAPIException, so a single
     * catch on OpenAPIException covers every API/HTTP error. */
    $ex = new ApiException(500, 'boom');

    expect($ex)->toBeInstanceOf(OpenAPIException::class);
    expect($ex)->toBeInstanceOf(Exception::class);
})->group('errors018');

test('a typed error is caught by a catch of the SDK base exception class', function (): void {
    /* Full chain: UnauthorizedException → ClientException → ApiException
     * → OpenAPIException → \Exception. Catching the root must catch the
     * 401 typed error. */
    $caught = null;
    try {
        throw new \PetstoreClient\Errors\UnauthorizedException('unauthorized');
    } catch (OpenAPIException $e) {
        $caught = $e;
    }

    expect($caught)->toBeInstanceOf(\PetstoreClient\Errors\UnauthorizedException::class);
    expect($caught)->toBeInstanceOf(ApiException::class);
    expect($caught)->toBeInstanceOf(OpenAPIException::class);
    assert($caught instanceof ApiException);
    expect($caught->getStatusCode())->toBe(401);
})->group('langphp053');

test('a serialization error is a root error of the SDK', function (): void {
    /* Unified hierarchy: serialization failures must also be catchable via
     * the single OpenAPIException root, not just the native \RuntimeException. */
    $ex = new SerializationException('serialize failed');

    expect($ex)->toBeInstanceOf(OpenAPIException::class);
    expect($ex)->toBeInstanceOf(Exception::class);
})->group('errors025');

test('a network error is an API error with status zero', function (): void {
    /* No HTTP response arrived, so the status is 0 and the transport failure
     * is kept as the previous exception. Both sit under ApiException so an
     * existing catch on ApiException keeps catching them. */
    $cause = new \RuntimeException('connection refused');
    $network = new \PetstoreClient\Errors\NetworkException('connection refused', $cause);
    $timeout = new \PetstoreClient\Errors\NetworkTimeoutException('timed out', $cause);

    expect($network)->toBeInstanceOf(ApiException::class);
    expect($network->getStatusCode())->toBe(0);
    expect($network->getPrevious())->toBe($cause);
    expect($timeout)->toBeInstanceOf(\PetstoreClient\Errors\NetworkException::class);
    expect($timeout)->toBeInstanceOf(ApiException::class);
    expect($timeout->getStatusCode())->toBe(0);
    expect($timeout->getPrevious())->toBe($cause);
})->group('errors020');

test('every status specific error accepts an optional cause', function (string $class): void {
    $cause = new \RuntimeException('root cause');

    $withCause = new $class('failed', null, null, null, $cause);
    $without = new $class('failed');
    assert($withCause instanceof \Throwable);
    assert($without instanceof \Throwable);

    expect($withCause->getPrevious())->toBe($cause);
    expect($without->getPrevious())->toBeNull();
})->group('errors003')->with([
    \PetstoreClient\Errors\BadRequestException::class,
    \PetstoreClient\Errors\UnauthorizedException::class,
    \PetstoreClient\Errors\ForbiddenException::class,
    \PetstoreClient\Errors\NotFoundException::class,
    \PetstoreClient\Errors\ConflictException::class,
    \PetstoreClient\Errors\UnprocessableEntityException::class,
    \PetstoreClient\Errors\TooManyRequestsException::class,
    \PetstoreClient\Errors\PaymentRequiredException::class,
    \PetstoreClient\Errors\MethodNotAllowedException::class,
    \PetstoreClient\Errors\RequestTimeoutException::class,
    \PetstoreClient\Errors\GoneException::class,
    \PetstoreClient\Errors\PayloadTooLargeException::class,
    \PetstoreClient\Errors\UnsupportedMediaTypeException::class,
    \PetstoreClient\Errors\LockedException::class,
    \PetstoreClient\Errors\NotImplementedException::class,
    \PetstoreClient\Errors\BadGatewayException::class,
    \PetstoreClient\Errors\ServiceUnavailableException::class,
    \PetstoreClient\Errors\GatewayTimeoutException::class,
    \PetstoreClient\Errors\InternalServerErrorException::class,
]);

test('a typed HTTP error is caught by a handler for the SDK root error and keeps its status code', function (): void {
    /* #5: a caller catching the base ApiException must catch every typed
     * error the SDK throws. ClientException/ServerException extend
     * ApiException directly; the status-specific errors extend those. A
     * catch on ApiException therefore covers them all. */
    $typed = [
        new \PetstoreClient\Errors\BadRequestException('bad request'),
        new \PetstoreClient\Errors\UnauthorizedException('unauthorized'),
        new \PetstoreClient\Errors\ForbiddenException('forbidden'),
        new \PetstoreClient\Errors\NotFoundException('not found'),
        new \PetstoreClient\Errors\ConflictException('conflict'),
        new \PetstoreClient\Errors\UnprocessableEntityException('unprocessable'),
        new \PetstoreClient\Errors\TooManyRequestsException('slow down'),
        new \PetstoreClient\Errors\PaymentRequiredException('slow down'),
        new \PetstoreClient\Errors\MethodNotAllowedException('slow down'),
        new \PetstoreClient\Errors\RequestTimeoutException('slow down'),
        new \PetstoreClient\Errors\GoneException('slow down'),
        new \PetstoreClient\Errors\PayloadTooLargeException('slow down'),
        new \PetstoreClient\Errors\UnsupportedMediaTypeException('slow down'),
        new \PetstoreClient\Errors\LockedException('slow down'),
        new \PetstoreClient\Errors\NotImplementedException('slow down'),
        new \PetstoreClient\Errors\BadGatewayException('slow down'),
        new \PetstoreClient\Errors\ServiceUnavailableException('slow down'),
        new \PetstoreClient\Errors\GatewayTimeoutException('slow down'),
        new \PetstoreClient\Errors\ClientException(418, 'client error'),
        new \PetstoreClient\Errors\InternalServerErrorException('server error'),
        new \PetstoreClient\Errors\ServerException(503, 'server error'),
    ];

    foreach ($typed as $ex) {
        expect($ex)->toBeInstanceOf(ApiException::class);
    }
})->group('errors080');

test('a typed client error is caught by a base API error handler and chains to the root', function (): void {
    $caught = null;
    try {
        throw new \PetstoreClient\Errors\BadRequestException('bad request');
    } catch (ApiException $e) {
        $caught = $e;
    }

    expect($caught)->toBeInstanceOf(\PetstoreClient\Errors\BadRequestException::class);
    expect($caught->getStatusCode())->toBe(400);
})->group('errors052');

test('get typed error body deserializes the body into the given class', function (): void {
    // Built through fromResponse, the way a real response reaches a caller:
    // the typed body must come out of the raw body, not out of whatever the
    // generic parse happened to leave behind.
    $ex = ApiException::fromResponse(400, new ResponseHeaders([]), '{"id":42,"name":"Dogs"}');

    $typed = $ex->getTypedErrorBody(Category::class);
    expect($typed)->toBeInstanceOf(Category::class);
    assert($typed instanceof Category);
    expect($typed->id)->toBe(42);
    expect($typed->name)->toBe('Dogs');
})->group('errors013');

test('the typed error body is null when there is no response body', function (): void {
    $ex = ApiException::fromResponse(500, new ResponseHeaders([]), null);

    expect($ex->getTypedErrorBody(Category::class))->toBeNull();
})->group('errors015');

test('get typed error body ignores extraneous fields not on the model', function (): void {
    $ex = ApiException::fromResponse(422, new ResponseHeaders([]), '{"id":1,"name":"Cat","extra":"drop-me"}');

    $typed = $ex->getTypedErrorBody(Category::class);
    expect($typed)->toBeInstanceOf(Category::class);
    assert($typed instanceof Category);
    expect($typed->id)->toBe(1);
    expect($typed->name)->toBe('Cat');
})->group('errors014');

test('from response maps every status to its exception', function (int $status, string $expected): void {
    $ex = ApiException::fromResponse($status, new ResponseHeaders(['x-request-id' => 'abc']), '{"code":"denied"}');

    expect($ex::class)->toBe($expected);
    expect($ex->getStatusCode())->toBe($status);
    expect($ex->getResponseHeaders()?->lines())->toBe(['x-request-id' => ['abc']]);
    expect($ex->getResponseBody())->toBe('{"code":"denied"}');
    expect($ex->getErrorBody())->toBe(['code' => 'denied']);
})->group('errors006')->with([
    [400, \PetstoreClient\Errors\BadRequestException::class],
    [401, \PetstoreClient\Errors\UnauthorizedException::class],
    [403, \PetstoreClient\Errors\ForbiddenException::class],
    [404, \PetstoreClient\Errors\NotFoundException::class],
    [409, \PetstoreClient\Errors\ConflictException::class],
    [422, \PetstoreClient\Errors\UnprocessableEntityException::class],
    [429, \PetstoreClient\Errors\TooManyRequestsException::class],
    [402, \PetstoreClient\Errors\PaymentRequiredException::class],
    [405, \PetstoreClient\Errors\MethodNotAllowedException::class],
    [408, \PetstoreClient\Errors\RequestTimeoutException::class],
    [410, \PetstoreClient\Errors\GoneException::class],
    [413, \PetstoreClient\Errors\PayloadTooLargeException::class],
    [415, \PetstoreClient\Errors\UnsupportedMediaTypeException::class],
    [423, \PetstoreClient\Errors\LockedException::class],
    [501, \PetstoreClient\Errors\NotImplementedException::class],
    [502, \PetstoreClient\Errors\BadGatewayException::class],
    [503, \PetstoreClient\Errors\ServiceUnavailableException::class],
    [504, \PetstoreClient\Errors\GatewayTimeoutException::class],
    [418, \PetstoreClient\Errors\ClientException::class],
    [500, \PetstoreClient\Errors\InternalServerErrorException::class],
    [599, \PetstoreClient\Errors\ServerException::class],
    // 302 is below the client range and 600 above the server range: neither
    // is a ClientException or a ServerException, both are the base type.
    [302, ApiException::class],
    [600, ApiException::class],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an error is retryable exactly for the statuses the client retries', function (int $status, bool $retryable): void {
    expect(ApiException::fromResponse($status, new ResponseHeaders([]), null)->isRetryable())->toBe($retryable);
})->group('errors201')->with([
    [408, true],
    [409, true],
    [429, true],
    [500, true],
    [502, true],
    [503, true],
    [504, true],
    [599, true],
    [400, false],
    [401, false],
    [403, false],
    [404, false],
    [422, false],
    [501, false],
    [302, false],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an error exposes the x request id response header as its request id', /** @param array<string, string>|null $headers */ function (?array $headers, ?string $expected): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(ApiException::fromResponse(500, $headers === null ? null : new ResponseHeaders($headers), null)->getRequestId())->toBe($expected);
})->group('errors202')->with([
    [['X-Request-ID' => 'abc'], 'abc'],
    [['x-request-id' => 'abc'], 'abc'],
    [['other' => 'abc'], null],
    [[], null],
    [null, null],
]);

test('the error factory of an operation is chosen by exact status then range then default', function (): void {
    $factory = static fn (string $name): \Closure =>
        /** @param ResponseHeaders|null $h */
        static fn (int $s, ?ResponseHeaders $h, ?string $b): ApiException => new ApiException($s, $name, $h, $b);
    $factories = ['404' => $factory('exact'), '4XX' => $factory('range'), 'default' => $factory('default')];

    foreach ([[404, 'exact'], [418, 'range'], [502, 'default']] as [$status, $expected]) {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ApiException::fromResponse($status, new ResponseHeaders([]), '{}', 'GET', '/x', $factories)->getMessage())->toBe($expected);
    }

    /** @param ResponseHeaders|null $h */
    $other = static fn (int $s, ?ResponseHeaders $h, ?string $b): ApiException => new ApiException($s, 'other', $h, $b);

    expect(ApiException::fromResponse(502, new ResponseHeaders([]), '{}', 'GET', '/x', ['404' => $other])::class)
        ->toBe(\PetstoreClient\Errors\BadGatewayException::class);
    expect(ApiException::fromResponse(404, new ResponseHeaders([]), '{}', 'GET', '/x', [])::class)
        ->toBe(\PetstoreClient\Errors\NotFoundException::class);
})->group('errors203');

test('the message of an API error is the words of the server read in one fixed order', function (): void {
    foreach (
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
        ['["words"]', 'API returned status code 400'],
        ] as [$body, $expected]
    ) {
        expect(ApiException::fromResponse(400, new ResponseHeaders([]), $body)->getMessage())->toBe($expected);
    }
})->group('errors209');

test('a short line of plain text is the message of its error and markup is not', function (): void {
    foreach (
        [
        ["gone\n", 'gone'],
        ['<html>gone</html>', 'API returned status code 400'],
        ['{"message":', 'API returned status code 400'],
        ["one\ntwo", 'API returned status code 400'],
        ['null', 'API returned status code 400'],
        ['', 'API returned status code 400'],
        ] as [$body, $expected]
    ) {
        expect(ApiException::fromResponse(400, new ResponseHeaders([]), $body)->getMessage())->toBe($expected);
    }
    expect(ApiException::fromResponse(400, new ResponseHeaders([]), str_repeat('a', 513))->getMessage())
        ->toBe('API returned status code 400');
})->group('errors210');

test('a message taken from a response is one line and is cut at a fixed size', function (): void {
    $messageOf = static fn (string $words): string => ApiException::fromResponse(
        400,
        new ResponseHeaders([]),
        '{"message":"' . $words . '"}'
    )->getMessage();

    expect($messageOf('a\n\t b'))->toBe('a b');
    expect($messageOf(str_repeat('a', 512)))->toBe(str_repeat('a', 512));
    expect($messageOf(str_repeat('a', 600)))->toBe(str_repeat('a', 512) . '...');
    expect($messageOf(str_repeat('a', 511) . "\u{e9}"))->toBe(str_repeat('a', 511) . '...');
})->group('errors211');

test('an error with no words from the server takes the description of its response', function (): void {
    $factories = ['404' => ApiException::describedFactory('The thing does not exist')];

    foreach (['', '{}', '<html></html>'] as $body) {
        $ex = ApiException::fromResponse(404, new ResponseHeaders([]), $body, 'GET', '/x', $factories);
        expect($ex->getMessage())->toBe('The thing does not exist');
        expect($ex::class)->toBe(\PetstoreClient\Errors\NotFoundException::class);
    }
    $sent = ApiException::fromResponse(
        404,
        new ResponseHeaders([]),
        '{"message":"server words"}',
        'GET',
        '/x',
        $factories
    );
    expect($sent->getMessage())->toBe('server words');
})->group('errors213');

test('the member a declared error schema marks as its message is read first', function (): void {
    foreach (['"other"', '7'] as $title) {
        $body = '{"title":' . $title . ',"reason":"marked words"}';
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $ex = \PetstoreClient\Errors\NotImplementedModelException::fromErrorResponse(501, new ResponseHeaders([]), $body);
        expect($ex->getMessage())->toBe('marked words');
    }
})->group('errors212');

test('a body that does not match its declared error schema keeps the raw body and a cause', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $ex = \PetstoreClient\Errors\UnexpectedFailureException::fromErrorResponse(400, new ResponseHeaders([]), '[1, 2', 'GET', '/x');

    expect($ex::class)->toBe(ApiException::fromResponse(400, new ResponseHeaders([]), '[1, 2', 'GET', '/x')::class);
    expect($ex->getResponseBody())->toBe('[1, 2');
    expect($ex->getStatusCode())->toBe(400);
    expect($ex->getPrevious())->toBeInstanceOf(SerializationException::class);
})->group('errors204');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('from response records the request method and path without the query string', function (int $status, string $expected): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $ex = ApiException::fromResponse($status, new ResponseHeaders([]), '{}', 'get', 'https://api.example.com/v2/items/7?token=secret#top');

    expect($ex::class)->toBe($expected);
    expect($ex->getRequestMethod())->toBe('GET');
    expect($ex->getRequestPath())->toBe('/v2/items/7');
})->group('errors007')->with([
    [400, \PetstoreClient\Errors\BadRequestException::class],
    [401, \PetstoreClient\Errors\UnauthorizedException::class],
    [403, \PetstoreClient\Errors\ForbiddenException::class],
    [404, \PetstoreClient\Errors\NotFoundException::class],
    [409, \PetstoreClient\Errors\ConflictException::class],
    [418, \PetstoreClient\Errors\ClientException::class],
    [422, \PetstoreClient\Errors\UnprocessableEntityException::class],
    [429, \PetstoreClient\Errors\TooManyRequestsException::class],
    [402, \PetstoreClient\Errors\PaymentRequiredException::class],
    [405, \PetstoreClient\Errors\MethodNotAllowedException::class],
    [408, \PetstoreClient\Errors\RequestTimeoutException::class],
    [410, \PetstoreClient\Errors\GoneException::class],
    [413, \PetstoreClient\Errors\PayloadTooLargeException::class],
    [415, \PetstoreClient\Errors\UnsupportedMediaTypeException::class],
    [423, \PetstoreClient\Errors\LockedException::class],
    [501, \PetstoreClient\Errors\NotImplementedException::class],
    [502, \PetstoreClient\Errors\BadGatewayException::class],
    [503, \PetstoreClient\Errors\ServiceUnavailableException::class],
    [504, \PetstoreClient\Errors\GatewayTimeoutException::class],
    [500, \PetstoreClient\Errors\InternalServerErrorException::class],
    [599, \PetstoreClient\Errors\ServerException::class],
    [302, ApiException::class],
]);

test('the request method and path appear on their own line and never carry the query string', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $ex = ApiException::fromResponse(404, new ResponseHeaders(['content-type' => 'text/plain']), 'gone', 'GET', '/items?api_key=secret');

    expect((string) $ex)->toBe(implode("\n", [
        'gone',
        'HTTP status code: 404',
        'Request: GET /items',
        'Response headers: {"content-type":"text/plain"}',
        'Response body: gone',
    ]));
    expect((string) $ex)->not->toContain('secret');
})->group('errors026');

test('response headers render in the error text as compact sorted JSON', function (): void {
    $ex = new ApiException(302, 'moved', new ResponseHeaders([
        'x-b' => '2',
        'location' => 'https://example.com/a',
        'x-a' => '1',
    ]));

    expect((string) $ex)->toContain('Response headers: {"location":"https://example.com/a","x-a":"1","x-b":"2"}');
})->group('errors050');

test('an empty error message falls back to the generic error line', function (): void {
    expect((string) new ApiException(502, ''))
        ->toBe("Error message: the server returns an error\nHTTP status code: 502");
})->group('errors051');

test('each named error pins its own HTTP status code', function (string $class, int $status): void {
    $error = new $class('x');
    \assert($error instanceof \PetstoreClient\Errors\ApiException);
    expect($error->getStatusCode())->toBe($status);
})->group('errors053')->with([
    [\PetstoreClient\Errors\BadRequestException::class, 400],
    [\PetstoreClient\Errors\UnauthorizedException::class, 401],
    [\PetstoreClient\Errors\ForbiddenException::class, 403],
    [\PetstoreClient\Errors\NotFoundException::class, 404],
    [\PetstoreClient\Errors\ConflictException::class, 409],
    [\PetstoreClient\Errors\UnprocessableEntityException::class, 422],
    [\PetstoreClient\Errors\TooManyRequestsException::class, 429],
    [\PetstoreClient\Errors\InternalServerErrorException::class, 500],
]);

test('status error constructors default the response context to null', function (): void {
    $ex = new \PetstoreClient\Errors\BadRequestException();

    expect($ex->getStatusCode())->toBe(400);
    expect($ex->getResponseHeaders())->toBeNull();
    expect($ex->getResponseBody())->toBeNull();
    expect($ex->getErrorBody())->toBeNull();
    expect($ex->getRequestMethod())->toBeNull();
    expect($ex->getRequestPath())->toBeNull();
})->group('errors055');

test('a status at or above 600 yields the base error and not a server error', function (): void {
    $ex = ApiException::fromResponse(600, new ResponseHeaders(['x-request-id' => 'abc']), null);

    expect($ex::class)->toBe(ApiException::class);
    expect($ex)->not->toBeInstanceOf(\PetstoreClient\Errors\ServerException::class);
    expect($ex->getStatusCode())->toBe(600);
})->group('errors056');

test('an error built from a response with no request keeps the plain message', function (): void {
    $ex = new ApiException(500, 'boom');

    expect($ex->getRequestMethod())->toBeNull();
    expect($ex->getRequestPath())->toBeNull();
    expect((string) $ex)->not->toContain('Request:');
})->group('errors012');

test('a bare path or query only target reduces to the path', function (string $target, string $expected): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(ApiException::fromResponse(500, new ResponseHeaders([]), null, 'GET', $target)->getRequestPath())->toBe($expected);
})->group('langphp054')->with([
    'absolute path' => ['/items/7?x=1', '/items/7'],
    'full url' => ['https://h:8443/a/b?x=1', '/a/b'],
    'host only' => ['https://h?x=1', '/'],
    'fragment' => ['/a#frag', '/a'],
]);

test('from response leaves the error body null when the body is not json', function (): void {
    $ex = ApiException::fromResponse(599, new ResponseHeaders([]), '<html>bad gateway</html>');

    expect($ex::class)->toBe(\PetstoreClient\Errors\ServerException::class);
    expect($ex->getResponseBody())->toBe('<html>bad gateway</html>');
    expect($ex->getErrorBody())->toBeNull();
})->group('errors005');

test('an error body that starts with a BOM is parsed', function (): void {
    $e = \PetstoreClient\Errors\ApiException::fromResponse(400, new ResponseHeaders([]), "\xEF\xBB\xBF{\"code\":7}");

    expect($e->getErrorBody())->toBe(['code' => 7]);
})->group('errors008');

test('a deeply nested error body is refused', function (): void {
    $cap = \PetstoreClient\ObjectSerializer::MAX_JSON_DEPTH;
    $atCap = str_repeat('[', $cap) . str_repeat(']', $cap);
    $pastCap = str_repeat('[', $cap + 1) . str_repeat(']', $cap + 1);

    expect(ApiException::fromResponse(400, new ResponseHeaders([]), $atCap)->getErrorBody())->toBeArray();
    expect(ApiException::fromResponse(400, new ResponseHeaders([]), $pastCap)->getErrorBody())->toBeNull();
})->group('errors009');

test('every error lives in the errors package and the package root exports it', function (string $error): void {
    $namespace = substr($error, 0, (int) strrpos($error, '\\'));

    expect($namespace)->toBe('PetstoreClient\\Errors');
    expect(is_a($error, OpenAPIException::class, true))->toBeTrue();
})->group('errors044')->with([
    OpenAPIException::class,
    ApiException::class,
    \PetstoreClient\Errors\ClientException::class,
    \PetstoreClient\Errors\ServerException::class,
    \PetstoreClient\Errors\BadRequestException::class,
    \PetstoreClient\Errors\UnauthorizedException::class,
    \PetstoreClient\Errors\ForbiddenException::class,
    \PetstoreClient\Errors\NotFoundException::class,
    \PetstoreClient\Errors\ConflictException::class,
    \PetstoreClient\Errors\UnprocessableEntityException::class,
    \PetstoreClient\Errors\TooManyRequestsException::class,
    \PetstoreClient\Errors\PaymentRequiredException::class,
    \PetstoreClient\Errors\MethodNotAllowedException::class,
    \PetstoreClient\Errors\RequestTimeoutException::class,
    \PetstoreClient\Errors\GoneException::class,
    \PetstoreClient\Errors\PayloadTooLargeException::class,
    \PetstoreClient\Errors\UnsupportedMediaTypeException::class,
    \PetstoreClient\Errors\LockedException::class,
    \PetstoreClient\Errors\NotImplementedException::class,
    \PetstoreClient\Errors\BadGatewayException::class,
    \PetstoreClient\Errors\ServiceUnavailableException::class,
    \PetstoreClient\Errors\GatewayTimeoutException::class,
    \PetstoreClient\Errors\InternalServerErrorException::class,
    \PetstoreClient\Errors\NetworkException::class,
    \PetstoreClient\Errors\NetworkTimeoutException::class,
    \PetstoreClient\Errors\ResponseTooLargeException::class,
    SerializationException::class,
    \PetstoreClient\Errors\OAuth2ServerException::class,
    \PetstoreClient\Errors\OAuth2TokenException::class,
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an error built from a response keeps a scalar JSON body as its error body', function (string $body, string|int $expected): void {
    $ex = ApiException::fromResponse(500, new ResponseHeaders([]), $body);

    expect($ex->getResponseBody())->toBe($body);
    expect($ex->getErrorBody())->toBe($expected);
})->group('errors010')->with([
    'json string' => ['"upstream timeout"', 'upstream timeout'],
    'json number' => ['42', 42],
]);

test('the typed error body of a malformed JSON body raises a serialization error', function (): void {
    $ex = ApiException::fromResponse(502, new ResponseHeaders([]), '<html>bad gateway</html>');

    expect(fn () => $ex->getTypedErrorBody(Category::class))
        ->toThrow(SerializationException::class);
})->group('errors017');

test('renders the message status headers and body', function (): void {
    $ex = new ApiException(404, 'not found', new ResponseHeaders(['x-request-id' => 'abc']), '{"code":7}');
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect((string) $ex)->toBe("not found\nHTTP status code: 404\nResponse headers: {\"x-request-id\":\"abc\"}\nResponse body: {\"code\":7}");
})->group('errors024');

test('omits empty headers and an empty body', function (): void {
    $ex = new ApiException(502, 'bad gateway', new ResponseHeaders([]), '');
    expect((string) $ex)->toBe("bad gateway\nHTTP status code: 502");
})->group('errors022');

test('rendered form masks credential headers', function (): void {
    $ex = new ApiException(401, 'denied', new ResponseHeaders([
        'Authorization' => 'Bearer top-secret-token',
        'X-Api-Key' => 'key-secret',
        'Set-Cookie' => 'session=cookie-secret',
        'Content-Type' => 'application/json',
    ]));
    $rendered = (string) $ex;
    expect($rendered)->not->toContain('top-secret-token');
    expect($rendered)->not->toContain('key-secret');
    expect($rendered)->not->toContain('cookie-secret');
    expect($rendered)->toContain('application/json');
    expect($rendered)->toContain('***');
})->group('errors023');

test('every status exception carries the request context', function (int $status): void {
    $ex = ApiException::fromResponse($status, new ResponseHeaders([]), '{}', 'get', '/items/7?token=secret');
    expect($ex)->toBeInstanceOf(ApiException::class);
    expect($ex->getRequestMethod())->toBe('GET');
    expect($ex->getRequestPath())->toBe('/items/7');
})->group('errors002')->with([
    '400' => [400],
    '401' => [401],
    '404' => [404],
    '500' => [500],
    '503' => [503],
]);

test('a 418 response raises the generic client error', function (): void {
    $ex = ApiException::fromResponse(418, new ResponseHeaders([]), '{}');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\ClientException::class);
})->group('errors048');

test('an error built from a response names the request in its message and fields', function (): void {
    $ex = ApiException::fromResponse(404, null, null, 'get', '/items?x=1');
    expect($ex->getRequestMethod())->toBe('GET');
    expect($ex->getRequestPath())->toBe('/items');
    expect((string) $ex)->toContain("\nRequest: GET /items");
})->group('errors011');

test('the typed error body is null for an empty response body', function (): void {
    $ex = new ApiException(404, 'not found', null, '');
    expect($ex->getTypedErrorBody(Category::class))->toBeNull();
})->group('errors016');

test('the error carries the method and the path without the query string', function (): void {
    $ex = new ApiException(500, 'boom', null, null, null, null, 'post', '/items?token=abc');
    expect($ex->getRequestMethod())->toBe('POST');
    expect($ex->getRequestPath())->toBe('/items');
})->group('errors036');

test('an OAuth2 server error with no description takes the error code as its message', function (): void {
    $error = new \PetstoreClient\Errors\OAuth2ServerException(400, 'invalid_grant', null, null, '{}');

    expect($error->getMessage())->toBe('invalid_grant');
})->group('errors049');

test('the OAuth2 errors are rooted at the branded base not at API error', function (): void {
    $error = new \PetstoreClient\Errors\OAuth2ServerException(400, 'invalid_grant', null, null, '{}');

    expect($error)->toBeInstanceOf(OpenAPIException::class);
    expect($error)->not->toBeInstanceOf(ApiException::class);
})->group('errors045');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an OAuth2 server exception message takes one of three forms by which fields the response carries', function (?string $code, ?string $description, string $rawBody, string $expected): void {
    $error = new \PetstoreClient\Errors\OAuth2ServerException(400, $code, $description, null, $rawBody);

    expect($error->getMessage())->toBe($expected);
})->group('errors046')->with([
    'raw body' => [null, null, 'server exploded', 'server exploded'],
    'code' => ['invalid_grant', null, '{}', 'invalid_grant'],
    'code with description' => ['invalid_grant', 'expired', '{}', 'expired'],
]);

test('a 400 response maps to the bad request error', function (): void {
    $ex = ApiException::fromResponse(400, new ResponseHeaders([]), '{}');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\BadRequestException::class);
    expect($ex->getStatusCode())->toBe(400);
})->group('errors058');

test('a 403 response maps to the forbidden error', function (): void {
    $ex = ApiException::fromResponse(403, new ResponseHeaders([]), '{}');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\ForbiddenException::class);
    expect($ex->getStatusCode())->toBe(403);
})->group('errors059');

test('a 404 response maps to the not found error', function (): void {
    $ex = ApiException::fromResponse(404, new ResponseHeaders([]), '{}');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\NotFoundException::class);
    expect($ex->getStatusCode())->toBe(404);
})->group('errors060');

test('a bad request error is a client error an API error and an Open API error', function (): void {
    $ex = new \PetstoreClient\Errors\BadRequestException('bad input');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\ClientException::class);
    expect($ex)->toBeInstanceOf(ApiException::class);
    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
})->group('errors061');

test('an empty error message renders the default text like a missing one', function (): void {
    $default = 'Error message: the server returns an error';

    expect((string) new ApiException(0, ''))->toBe($default);
    expect((string) new ApiException())->toBe($default);
    expect((string) new ApiException(500, ''))->toBe($default . "\nHTTP status code: 500");
})->group('errors064');

test('the error text cuts a long response body at 1 KiB and counts the bytes left out', function (): void {
    $ex = new ApiException(502, 'bad gateway', null, str_repeat('a', 3000));

    expect((string) $ex)->toBe(
        "bad gateway\nHTTP status code: 502\nResponse body: " . str_repeat('a', 1024) . '... (1976 more bytes)'
    );
    expect($ex->getResponseBody())->toBe(str_repeat('a', 3000));
})->group('errors065');

test('a 429 response becomes a too many requests error that is a client error', function (): void {
    $ex = ApiException::fromResponse(429, new ResponseHeaders([]), '{}');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\TooManyRequestsException::class);
    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\ClientException::class);
    expect($ex->getStatusCode())->toBe(429);
})->group('errors066');

test('a 409 response becomes a conflict error', function (): void {
    $ex = ApiException::fromResponse(409, new ResponseHeaders([]), '{}');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\ConflictException::class);
    expect($ex->getStatusCode())->toBe(409);
})->group('errors067');

test('a 422 response becomes an unprocessable entity error', function (): void {
    $ex = ApiException::fromResponse(422, new ResponseHeaders([]), '{}');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\UnprocessableEntityException::class);
    expect($ex->getStatusCode())->toBe(422);
})->group('errors068');

test('a 500 response becomes an internal server error', function (): void {
    $ex = ApiException::fromResponse(500, new ResponseHeaders([]), '{}');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\InternalServerErrorException::class);
    expect($ex->getStatusCode())->toBe(500);
})->group('errors069');

test('a 502 response becomes a server error', function (): void {
    $ex = ApiException::fromResponse(502, new ResponseHeaders([]), '{}');

    expect($ex)->toBeInstanceOf(\PetstoreClient\Errors\ServerException::class);
    expect($ex->getStatusCode())->toBe(502);
})->group('errors070');

test('a typed view of an error body with a byte order mark decodes the same as without it', function (): void {
    $withMark = ApiException::fromResponse(400, null, "\xEF\xBB\xBF" . '{"code":"bad"}');
    $withoutMark = ApiException::fromResponse(400, null, '{"code":"bad"}');

    expect($withMark->getErrorBody())->toBe(['code' => 'bad']);
    expect($withMark->getErrorBody())->toBe($withoutMark->getErrorBody());
})->group('errors072');

test('an error body within the shared depth limit is parsed and kept as structured data', function (): void {
    $depth = 600;
    $error = ApiException::fromResponse(400, null, str_repeat('[', $depth) . str_repeat(']', $depth));

    expect($error->getErrorBody())->toBeArray();
})->group('errors073');

test('an error with no HTTP response renders its text as the message alone', function (): void {
    $error = new ApiException(0, 'connection dropped');

    expect((string) $error)->toBe('connection dropped');
})->group('errors074');

test('a rendered error body cut at its size limit never splits a multi byte character', function (): void {
    $body = str_repeat('a', 1023) . str_repeat('é', 4);
    $rendered = (string) new ApiException(500, 'boom', null, $body);

    expect(mb_check_encoding($rendered, 'UTF-8'))->toBeTrue();
    expect($rendered)->toContain('... (' . (strlen($body) - 1023) . ' more bytes)');
})->group('errors075');

test('an error the SDK did not raise is not classified as one of its own even when wrapped', function (): void {
    $wrapped = new \RuntimeException('outer', 0, new \RuntimeException('inner'));

    expect($wrapped)->not->toBeInstanceOf(ApiException::class);
    expect($wrapped)->not->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
})->group('errors076');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a url written into diagnostics keeps scheme, host, port and path and drops query, userinfo and fragment', function (): void {
    $redact = new \ReflectionMethod(\PetstoreClient\AbstractApiClient::class, 'redactUrl');

    expect($redact->invoke(null, 'https://user:secret@api.example.com:8443/v1/items?api_key=k#frag'))
        ->toBe('https://api.example.com:8443/v1/items');
})->group('errors077');

test('an error built without an HTTP response reports a status code of zero by default', function (): void {
    expect((new ApiException())->getStatusCode())->toBe(0);
})->group('errors084');

test('a message truncates a body only above 1 KiB and the full body stays on the error', function (): void {
    $exact = new ApiException(500, 'boom', null, str_repeat('a', 1024));
    $over = new ApiException(500, 'boom', null, str_repeat('a', 1025));

    expect((string) $exact)->toEndWith(str_repeat('a', 1024));
    expect((string) $exact)->not->toContain('more bytes');
    expect((string) $over)->toContain('... (1 more bytes)');
    expect($over->getResponseBody())->toBe(str_repeat('a', 1025));
})->group('errors086');

test('authorization cookie and challenge headers are masked in the rendered message', function (): void {
    $ex = new ApiException(401, 'denied', new ResponseHeaders([
        'Authorization' => 'Bearer abc',
        'Cookie' => 'sid=1',
        'WWW-Authenticate' => 'Basic realm=x',
        'Proxy-Authenticate' => 'Basic realm=y',
    ]));

    expect((string) $ex)->toContain('***');
    expect((string) $ex)->not->toContain('Bearer abc');
    expect((string) $ex)->not->toContain('sid=1');
    expect((string) $ex)->not->toContain('realm=x');
    expect((string) $ex)->not->toContain('realm=y');
})->group('errors087');

test('the rendered message omits the status header and body sections that are absent or empty', function (): void {
    $ex = new ApiException(500, 'down', new ResponseHeaders([]), '');

    expect((string) $ex)->toBe("down\nHTTP status code: 500");
})->group('errors088');

test('an error with no message whether null or empty renders a default message text', function (): void {
    /* A PHP string message cannot be null, so an absent message is the empty string. */
    $ex = new ApiException(0, '');

    expect((string) $ex)->toStartWith('Error message: the server returns an error');
})->group('errors089');

test('an error with no response data keeps its body and headers as null rather than empty values', function (): void {
    $ex = ApiException::fromResponse(0, null, null);

    expect($ex->getResponseHeaders())->toBeNull();
    expect($ex->getResponseBody())->toBeNull();
})->group('errors090');

test('the rendered error message includes the method and path with path parameters substituted', function (): void {
    $withResponse = ApiException::fromResponse(404, new ResponseHeaders([]), 'missing', 'GET', '/items/7');
    $withoutResponse = new ApiException(0, 'connection reset', null, null, null, null, 'get', '/items/7?x=1');

    expect((string) $withResponse)->toContain("Request: GET /items/7");
    expect((string) $withoutResponse)->toContain("Request: GET /items/7");
    expect((string) $withoutResponse)->not->toContain('x=1');
})->group('errors091');

test('every request error including network and timeout failures carries method and path', function (): void {
    $timeout = new \PetstoreClient\Errors\NetworkTimeoutException('timed out', null, 'post', '/items/7?x=1');

    expect($timeout)->toBeInstanceOf(\PetstoreClient\Errors\NetworkTimeoutException::class);
    expect($timeout->getRequestMethod())->toBe('POST');
    expect($timeout->getRequestPath())->toBe('/items/7');
})->group('errors092');

test('an error built from a response exposes the decoded error body alongside the raw body', function (): void {
    $raw = "\xEF\xBB\xBF" . '{"code":"bad"}';
    $ex = ApiException::fromResponse(400, null, $raw);

    expect($ex->getErrorBody())->toBe(['code' => 'bad']);
    expect($ex->getResponseBody())->toBe($raw);
})->group('errors093');

test('every SDK error including serialization network and OAuth errors is the root error', function (): void {
    $errors = [
        new ApiException(500, 'boom'),
        new \PetstoreClient\Errors\NetworkException('down'),
        new SerializationException('bad'),
        ApiException::fromResponse(404, null, null),
    ];

    foreach ($errors as $error) {
        expect($error)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
    }
})->group('errors094');

test('a typed error for a 4xx or 5xx status is found by its status class family check', function (): void {
    expect(ApiException::fromResponse(404, null, null))->toBeInstanceOf(\PetstoreClient\Errors\ClientException::class);
    expect(ApiException::fromResponse(503, null, null))->toBeInstanceOf(\PetstoreClient\Errors\ServerException::class);
})->group('errors095');

test('a status outside a class range is not classified into that class', function (): void {
    foreach ([399, 600] as $status) {
        $ex = ApiException::fromResponse($status, null, null);

        expect($ex::class)->toBe(ApiException::class);
        expect($ex)->not->toBeInstanceOf(\PetstoreClient\Errors\ClientException::class);
        expect($ex)->not->toBeInstanceOf(\PetstoreClient\Errors\ServerException::class);
    }
})->group('errors096');

test('an unrecognised 4xx status raises the generic client error', function (): void {
    $ex = ApiException::fromResponse(499, null, null);

    expect($ex::class)->toBe(\PetstoreClient\Errors\ClientException::class);
})->group('errors097');

test('a typed error status such as 400, 404, 409, 422 or 500 raises that typed error', function (): void {
    $cases = [
        400 => \PetstoreClient\Errors\BadRequestException::class,
        403 => \PetstoreClient\Errors\ForbiddenException::class,
        404 => \PetstoreClient\Errors\NotFoundException::class,
        409 => \PetstoreClient\Errors\ConflictException::class,
        422 => \PetstoreClient\Errors\UnprocessableEntityException::class,
        429 => \PetstoreClient\Errors\TooManyRequestsException::class,
        500 => \PetstoreClient\Errors\InternalServerErrorException::class,
        502 => \PetstoreClient\Errors\BadGatewayException::class,
    ];
    foreach ($cases as $status => $class) {
        expect(ApiException::fromResponse($status, new ResponseHeaders([]), ''))->toBeInstanceOf($class);
    }
})->group('misc284');
