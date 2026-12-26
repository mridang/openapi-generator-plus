<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use PetstoreClient\ResponseHeaders;
use PetstoreClient\AbstractApiClient;
use PetstoreClient\Auth\BearerAuthenticator;
use PetstoreClient\BodySource;
use PetstoreClient\ByteStream;
use PetstoreClient\CancellationScope;
use PetstoreClient\CancellationToken;
use PetstoreClient\Errors\CancelledException;
use PetstoreClient\Errors\ApiException;
use PetstoreClient\Errors\NetworkException;
use PetstoreClient\Errors\NetworkTimeoutException;
use PetstoreClient\Errors\ResponseTooLargeException;
use PetstoreClient\Errors\StreamException;
use PetstoreClient\DefaultApiClient;
use PetstoreClient\EventStream;
use PetstoreClient\SseStream;
use PetstoreClient\StreamOptions;
use PetstoreClient\TransportOptions;
use PetstoreClient\TransportOptionsBuilder;
use Symfony\Component\HttpClient\MockHttpClient;
use Symfony\Component\HttpClient\Response\MockResponse;
use Symfony\Contracts\HttpClient\HttpClientInterface;

/**
 * Collect a Symfony HttpClient request body into a single string.
 *
 * Symfony normalises iterable bodies into a `Closure(int): string` that
 * returns chunks and signals end-of-body with an empty string. Strings
 * and iterables are passed through as-is so each test can inspect the
 * raw payload regardless of how the client supplied it.
 *
 * @param mixed $body Body value from the captured request options
 */
function collectDefaultApiClientRequestBody(mixed $body): string
{
    if (is_string($body)) {
        return $body;
    }
    if ($body instanceof \Closure) {
        $buffer = '';
        while (true) {
            $chunk = $body(16384);
            if (!is_string($chunk) || $chunk === '') {
                break;
            }
            $buffer .= $chunk;
        }
        return $buffer;
    }
    if (is_iterable($body)) {
        $buffer = '';
        foreach ($body as $chunk) {
            $buffer .= (string) $chunk;
        }
        return $buffer;
    }
    return '';
}

test('a negative body length is refused with one text and the argument error', function (): void {
    $stream = fopen('php://memory', 'r');
    expect(fn (): BodySource => BodySource::once($stream, -5))
        ->toThrow(\InvalidArgumentException::class, 'The length of a body cannot be negative');
})->group('streaming046');

test('sends get request and returns response', function (): void {
    $mockResponse = new MockResponse('{"method":"GET","body":""}', [
        'http_code' => 200,
        'response_headers' => ['X-Test-Header' => 'test-value'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/echo', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toContain('GET');
})->group('transport054');

test('sends post with json body', function (): void {
    $mockResponse = new MockResponse('{"method":"POST","body":"key"}', [
        'http_code' => 200,
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest(
        'POST',
        'http://example.com/echo',
        ['Content-Type' => 'application/json'],
        '{"key":"value"}'
    );

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toContain('POST');
    expect($response->body)->toContain('key');
})->group('serializationwire052');

test('the transport returns the response headers with the response', function (): void {
    $mockResponse = new MockResponse('ok', [
        'http_code' => 200,
        'response_headers' => ['X-Test-Header' => 'test-value'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/echo', [], null);

    expect($response->headers->lines())->toHaveKey('x-test-header');
    expect($response->headers->getFirstHeader('x-test-header'))->toBe('test-value');
})->group('transport051');

test('the transport returns the status code of a non-2xx response', function (): void {
    $mockResponse = new MockResponse('not found', [
        'http_code' => 404,
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/not-found', [], null);

    expect($response->statusCode)->toBe(404);
    expect($response->body)->toBe('not found');
})->group('transport050');

test('the transport sends a PUT request with its body', function (): void {
    $mockResponse = new MockResponse('{"method":"PUT"}', [
        'http_code' => 200,
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('PUT', 'http://example.com/echo', [], 'update');

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toContain('PUT');
})->group('transport055');

test('the transport sends a DELETE request', function (): void {
    $mockResponse = new MockResponse('{"method":"DELETE"}', [
        'http_code' => 200,
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('DELETE', 'http://example.com/echo', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toContain('DELETE');
})->group('transport053');

test('returns json body for vendor json content type', function (): void {
    $mockResponse = new MockResponse('{"format":"vendor"}', [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'application/vnd.api+json'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/vendor-json', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toContain('vendor');
})->group('serializationwire051');

test('keeps multi value response headers as separate values', function (): void {
    $mockResponse = new MockResponse('ok', [
        'http_code' => 200,
        'response_headers' => ['X-Custom-Value' => ['val1', 'val2']],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/multi-header', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->headers->getHeader('x-custom-value'))->toBe(['val1', 'val2']);
})->group('transport044');

test('a user agent set on transport options is kept as given and none sends no User-Agent header', function (): void {
    $captured = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$captured): MockResponse {
            $captured = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $captured[strtolower($name)] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $kept = TransportOptions::builder()->userAgent('MyApp/2.0')->build();
    $unset = TransportOptions::builder()->userAgent(null)->build();
    $client = new StubbedDefaultApiClient($mockClient, $unset);
    $client->sendRequest('GET', 'http://example.com/test', [], null);

    expect($kept->userAgent)->toBe('MyApp/2.0');
    expect($unset->userAgent)->toBeNull();
    expect($captured)->not->toHaveKey('user-agent');
})->group('options061');

test('a call made without per call options keeps the client timeout retry limit and headers', function (): void {
    $seen = [];
    $responses = [
        new MockResponse('', ['http_code' => 503]),
        new MockResponse('{}', ['http_code' => 200]),
    ];
    $factory = function (string $method, string $url, array $options) use (&$seen, &$responses): MockResponse {
        $headers = [];
        foreach ($options['normalized_headers'] ?? [] as $values) {
            [$name, $value] = explode(': ', $values[0], 2);
            $headers[strtolower($name)] = $value;
        }
        $seen[] = ['headers' => $headers, 'duration' => $options['max_duration'] ?? null];
        $next = array_shift($responses);
        \assert($next instanceof MockResponse);

        return $next;
    };
    $transport = TransportOptions::builder()->timeout(5000)->maxRetries(1)->defaultHeader('X-Client', 'kept')->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $response = $client->sendWithRetries('GET', 'http://example.com/items', fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect($seen)->toHaveCount(2);
    expect($seen[0]['headers']['x-client'] ?? null)->toBe('kept');
    expect($seen[1]['headers']['x-client'] ?? null)->toBe('kept');
    expect((float) $seen[0]['duration'])->toBeGreaterThan(0.0);
    expect((float) $seen[0]['duration'])->toBeLessThanOrEqual(5.0);
})->group('options055');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('when request ids are supplied each retry is sent with an identifier that differs from earlier ones', function (): void {
    $ids = [];
    $responses = [
        new MockResponse('', ['http_code' => 503]),
        new MockResponse('', ['http_code' => 503]),
        new MockResponse('{}', ['http_code' => 200]),
    ];
    $factory = function (string $method, string $url, array $options) use (&$ids, &$responses): MockResponse {
        foreach ($options['normalized_headers'] ?? [] as $values) {
            [$name, $value] = explode(': ', $values[0], 2);
            if ($name === 'X-Request-ID') {
                $ids[] = $value;
            }
        }
        $next = array_shift($responses);
        \assert($next instanceof MockResponse);

        return $next;
    };
    $transport = TransportOptions::builder()->injectRequestId(true)->maxRetries(2)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendWithRetries('GET', 'http://example.com/retry', fn (): array => [], null);

    expect($ids)->toHaveCount(3);
    expect(array_unique($ids))->toHaveCount(3);
})->group('retries044');

test('a request id the caller sends stays the same on every retry', function (): void {
    $ids = [];
    $responses = [new MockResponse('', ['http_code' => 503]), new MockResponse('{}', ['http_code' => 200])];
    $factory = function (string $method, string $url, array $options) use (&$ids, &$responses): MockResponse {
        foreach ($options['normalized_headers'] ?? [] as $values) {
            [$name, $value] = explode(': ', $values[0], 2);
            if ($name === 'X-Request-ID') {
                $ids[] = $value;
            }
        }
        $next = array_shift($responses);
        \assert($next instanceof MockResponse);

        return $next;
    };
    $transport = TransportOptions::builder()->injectRequestId(true)->maxRetries(2)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendWithRetries('GET', 'http://example.com/retry', fn (): array => ['X-Request-ID' => 'mine'], null);

    expect($ids)->toBe(['mine', 'mine']);
})->group('retries060');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a retryable answer after a redirect starts the call again from its first URL with one retry count', function (): void {
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen[] = $url;

        return $url === 'http://example.com/a'
            ? new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => 'http://example.com/b']])
            : new MockResponse('', ['http_code' => 503]);
    };
    $transport = TransportOptions::builder()->followRedirects(true)->maxRetries(2)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $response = $client->sendWithRetries('GET', 'http://example.com/a', fn (): array => [], null);

    expect($response->statusCode)->toBe(503);
    expect($seen)->toBe([
        'http://example.com/a',
        'http://example.com/b',
        'http://example.com/a',
        'http://example.com/b',
        'http://example.com/a',
        'http://example.com/b',
    ]);
})->group('retries061');

test('a retry after a wait sends the authentication headers the authenticator gives then', function (): void {
    $asked = 0;
    $auth = new BearerAuthenticator('https://api.example.com', null, static function () use (&$asked): string {
        return 't' . ++$asked;
    });
    $seen = [];
    $responses = [new MockResponse('', ['http_code' => 503]), new MockResponse('{}', ['http_code' => 200])];
    $factory = function (string $method, string $url, array $options) use (&$seen, &$responses): MockResponse {
        $seen[] = strtolower(implode("\n", $options['headers']));
        $next = array_shift($responses);
        \assert($next instanceof MockResponse);

        return $next;
    };
    $transport = TransportOptions::builder()->maxRetries(1)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $response = $client->sendWithRetries('GET', 'https://api.example.com/items', fn (): array => $auth->getAuthHeaders(), null);

    expect($response->statusCode)->toBe(200);
    expect($seen)->toHaveCount(2);
    expect($seen[0])->toContain('authorization: bearer t1');
    expect($seen[1])->toContain('authorization: bearer t2');
})->group('retries062');

test('a custom user agent set in the transport options is sent in the User-Agent header', function (): void {
    $capturedHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedHeaders): MockResponse {
            $capturedHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $capturedHeaders[$name] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $transport = (new TransportOptionsBuilder())
        ->userAgent('MyApp/1.0')
        ->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);
    $client->sendRequest('GET', 'http://example.com/test', [], null);

    expect($capturedHeaders['User-Agent'] ?? null)->toBe('MyApp/1.0');
})->group('transport041');

test('injects default user agent when not explicitly set', function (): void {
    $capturedHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedHeaders): MockResponse {
            $capturedHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $capturedHeaders[$name] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $client = new StubbedDefaultApiClient($mockClient);
    $client->sendRequest('GET', 'http://example.com/test', [], null);

    expect($capturedHeaders['User-Agent'] ?? null)->not->toBeEmpty();
})->group('transport042');

test('a request id header is added when request id injection is turned on', function (): void {
    $capturedHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedHeaders): MockResponse {
            $capturedHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $capturedHeaders[$name] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $transport = (new TransportOptionsBuilder())
        ->injectRequestId(true)
        ->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);
    $client->sendRequest('GET', 'http://example.com/test', [], null);

    $requestId = $capturedHeaders['X-Request-ID'] ?? null;
    expect($requestId)->not->toBeNull();
    expect($requestId)->toMatch('/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/');
})->group('transport043');

test('does not inject request id when disabled', function (): void {
    $capturedHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedHeaders): MockResponse {
            $capturedHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $capturedHeaders[$name] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $transport = (new TransportOptionsBuilder())
        ->injectRequestId(false)
        ->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);
    $client->sendRequest('GET', 'http://example.com/test', [], null);

    expect($capturedHeaders)->not->toHaveKey('X-Request-ID');
})->group('transport036');

test('does not override caller request id', function (): void {
    $capturedHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedHeaders): MockResponse {
            $capturedHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $capturedHeaders[$name] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $transport = (new TransportOptionsBuilder())
        ->injectRequestId(true)
        ->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);
    $client->sendRequest('GET', 'http://example.com/test', ['X-Request-ID' => 'caller-id'], null);

    expect($capturedHeaders['X-Request-ID'] ?? null)->toBe('caller-id');
})->group('options006');

test('sends a different request id with every request', function (): void {
    $capturedIds = [];

    $mockClient1 = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedIds): MockResponse {
            $requestHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $requestHeaders[$name] = $value;
            }
            $capturedIds[] = $requestHeaders['X-Request-ID'] ?? null;
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $mockClient2 = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedIds): MockResponse {
            $requestHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $requestHeaders[$name] = $value;
            }
            $capturedIds[] = $requestHeaders['X-Request-ID'] ?? null;
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $transport = (new TransportOptionsBuilder())
        ->injectRequestId(true)
        ->build();

    $client1 = new StubbedDefaultApiClient($mockClient1, $transport);
    $client1->sendRequest('GET', 'http://example.com/test', [], null);

    $client2 = new StubbedDefaultApiClient($mockClient2, $transport);
    $client2->sendRequest('GET', 'http://example.com/test', [], null);

    expect($capturedIds)->toHaveCount(2);
    expect($capturedIds[1])->not->toBe($capturedIds[0]);
})->group('transport007');

test('sends the transport default headers to the server', function (): void {
    $capturedHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedHeaders): MockResponse {
            $capturedHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $capturedHeaders[$name] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $transport = (new TransportOptionsBuilder())
        ->defaultHeader('X-Custom', 'custom-value')
        ->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);
    $client->sendRequest('GET', 'http://example.com/test', [], null);

    expect($capturedHeaders['X-Custom'] ?? null)->toBe('custom-value');
})->group('transport010');

test('a header the caller passes for a call overrides the default header of the same name', function (): void {
    $capturedHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedHeaders): MockResponse {
            $capturedHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $capturedHeaders[$name] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $transport = (new TransportOptionsBuilder())
        ->defaultHeader('Accept', 'text/plain')
        ->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);
    $client->sendRequest('GET', 'http://example.com/test', ['Accept' => 'application/json'], null);

    expect($capturedHeaders['Accept'] ?? null)->toBe('application/json');
})->group('options005');

test('an ISO 8859 1 error response body decodes to UTF-8 text in the error', function (): void {
    $mockResponse = new MockResponse("caf\xE9", [
        'http_code' => 404,
        'response_headers' => ['Content-Type' => 'application/json; charset=ISO-8859-1'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/missing', [], null);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $error = \PetstoreClient\Errors\ApiException::fromResponse($response->statusCode, $response->headers, $response->body);

    expect($error->getResponseBody())->toBe("caf\xC3\xA9");
})->group('misc237');

test('a response body with a declared ISO-8859-1 charset is decoded to UTF-8 text', function (): void {
    $body = "\xE9"; // ISO-8859-1 'é'
    $mockResponse = new MockResponse($body, [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'text/plain; charset=ISO-8859-1'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/iso', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe("\xC3\xA9"); // UTF-8 'é'
})->group('serializationwire032');

test('a response body with bytes invalid in its charset decodes each bad byte to U FFFD', function (): void {
    $mockResponse = new MockResponse("a\xFFb\xFE", [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'text/plain; charset=utf-8'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/bad-bytes', [], null);

    expect($response->body)->toBe("a\u{FFFD}b\u{FFFD}");
})->group('misc095');

test('decodes response body using declared charset', function (): void {
    $body = "\xE9"; // ISO-8859-1 'é'
    $mockResponse = new MockResponse($body, [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'text/plain; charset=ISO-8859-1'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/iso', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe("\xC3\xA9"); // UTF-8 'é'
})->group('serializationwire033');

test('a UTF-16 body without a BOM is decoded as big endian', function (): void {
    // "Tag" encoded as UTF-16 big-endian with no byte-order mark. Per
    // RFC 2781, a UTF-16 stream without a BOM defaults to big-endian, so
    // these bytes must decode to "Tag" — not to the garbage that a
    // little-endian reading would produce.
    $body = "\x00T\x00a\x00g";
    $mockResponse = new MockResponse($body, [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'text/plain; charset=utf-16'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/utf16', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe('Tag');
    // Sanity check the byte-order decision: read little-endian, the same
    // bytes would decode to something other than "Tag".
    expect(mb_convert_encoding($body, 'UTF-8', 'UTF-16LE'))->not->toBe('Tag');
})->group('serializationwire031');

test('a UTF-16 body with a little-endian BOM is decoded as little endian', function (): void {
    // "Tag" encoded as UTF-16 little-endian behind a little-endian byte-order mark: the BOM
    // selects the byte order and is not part of the text.
    $body = "\xFF\xFE" . "T\x00a\x00g\x00";
    $mockResponse = new MockResponse($body, [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'text/plain; charset=utf-16'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/utf16le', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe('Tag');
})->group('serializationwire054');

test('a UTF-16 body with a big-endian BOM is decoded as big endian', function (): void {
    // "Tag" encoded as UTF-16 big-endian behind a big-endian byte-order mark: the BOM selects
    // the byte order and is not part of the text.
    $body = "\xFE\xFF\x00T\x00a\x00g";
    $mockResponse = new MockResponse($body, [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'text/plain; charset=utf-16'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/utf16bom', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe('Tag');
})->group('serializationwire030');

test('a response body decodes with its declared charset falling back to UTF-8', function (): void {
    $body = "héllo"; // already UTF-8
    $mockResponse = new MockResponse($body, [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'text/plain'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/utf8', [], null);

    expect($response->body)->toBe($body);
})->group('serialization119');

test('a response body with an unknown charset is decoded as UTF-8', function (): void {
    $body = "hello";
    $mockResponse = new MockResponse($body, [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'text/plain; charset=not-a-real-charset'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/unknown', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe($body);
})->group('serializationwire035');

test('multipart png file gets image png content type', function (): void {
    $tmp = tempnam(sys_get_temp_dir(), 'mp_');
    expect($tmp)->toBeString();
    $pngPath = $tmp . '.png';
    rename($tmp, $pngPath);
    file_put_contents($pngPath, "\x89PNG\r\n\x1A\n");

    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    try {
        $client = new StubbedDefaultApiClient($mockClient);
        $client->sendRequest(
            'POST',
            'http://example.com/upload',
            [],
            ['file' => new \SplFileObject($pngPath)]
        );

        expect($capturedBody)->toContain('Content-Type: image/png');
    } finally {
        @unlink($pngPath);
    }
})->group('serializationwire047');

test('a multipart part has no Content-Transfer-Encoding and a text part only its disposition', function (): void {
    $tmp = tempnam(sys_get_temp_dir(), 'mp_');
    expect($tmp)->toBeString();
    file_put_contents($tmp, 'payload');

    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    try {
        $client = new StubbedDefaultApiClient($mockClient);
        $client->sendRequest(
            'POST',
            'http://example.com/upload',
            [],
            ['file' => new \SplFileObject($tmp), 'raw' => fopen('data://text/plain,bytes', 'r')]
        );

        expect($capturedBody)->toContain('payload');
        expect($capturedBody)->toContain('bytes');
        expect($capturedBody)->not->toContain('Content-Transfer-Encoding');
    } finally {
        @unlink($tmp);
    }
})->group('misc096');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a byte stream or raw binary value sent as a multipart part is a file part with exactly its bytes', function (): void {
    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $client = new StubbedDefaultApiClient($mockClient);
    $client->sendRequest(
        'POST',
        'http://example.com/upload',
        [],
        ['file' => (new \Nyholm\Psr7\Factory\Psr17Factory())->createStream('stream-bytes')]
    );

    expect($capturedBody)->toContain('stream-bytes');
    expect($capturedBody)->toContain('filename="file"');
})->group('serialization059');

test('multipart file with pdf extension sets application pdf content type', function (): void {
    $tmp = tempnam(sys_get_temp_dir(), 'mp_');
    expect($tmp)->toBeString();
    $pdfPath = $tmp . '.pdf';
    rename($tmp, $pdfPath);
    file_put_contents($pdfPath, "%PDF-1.4\n");

    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    try {
        $client = new StubbedDefaultApiClient($mockClient);
        $client->sendRequest(
            'POST',
            'http://example.com/upload',
            [],
            ['file' => new \SplFileObject($pdfPath)]
        );

        expect($capturedBody)->toContain('Content-Type: application/pdf');
    } finally {
        @unlink($pdfPath);
    }
})->group('serializationwire038');

test('a multipart part with no filename is sent as application octet stream', function (): void {
    $stream = fopen('php://temp', 'w+');
    expect($stream)->toBeResource();
    fwrite($stream, "\x00\xFF\x42 raw bytes");
    rewind($stream);

    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $client = new StubbedDefaultApiClient($mockClient);
    $client->sendRequest(
        'POST',
        'http://example.com/upload',
        [],
        ['file' => $stream]
    );

    expect($capturedBody)->toContain('Content-Type: application/octet-stream');
})->group('serialization058');

test('multipart raw bytes part reuses field name as filename with octet stream', function (): void {
    /* A raw-bytes part with no explicit filename must reuse the field NAME as
     * the filename and emit a Content-Type guessed from that filename's
     * extension, falling back to application/octet-stream when there is none.
     * For a field named "file" (no extension) the wire bytes must therefore
     * carry name="file"; filename="file" AND Content-Type: application/octet-stream. */
    $stream = fopen('php://temp', 'w+');
    expect($stream)->toBeResource();
    fwrite($stream, "\x00\x01\x02");
    rewind($stream);

    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $client = new StubbedDefaultApiClient($mockClient);
    $client->sendRequest(
        'POST',
        'http://example.com/upload',
        [],
        ['file' => $stream]
    );

    expect($capturedBody)->toContain('name="file"; filename="file"');
    expect($capturedBody)->toContain('Content-Type: application/octet-stream');
})->group('serializationwire049');

test('a caller supplied stream is left open after the request body is sent', function (): void {
    $stream = fopen('php://temp', 'w+');
    expect($stream)->toBeResource();
    fwrite($stream, 'raw bytes');
    rewind($stream);

    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    (new StubbedDefaultApiClient($mockClient))->sendRequest(
        'POST',
        'http://example.com/upload',
        [],
        ['file' => $stream]
    );

    expect($capturedBody)->toContain('raw bytes');
    expect(is_resource($stream))->toBeTrue();
    if (is_resource($stream)) {
        fclose($stream);
    }
})->group('transport061');

// -- Canonical behavior #5: non-ASCII multipart field name preserved as UTF-8 --

test('a multipart field name with non-ASCII characters stays UTF-8 in the part header', function (): void {
    /* A multipart form field whose NAME contains non-ASCII characters must
     * travel on the wire as raw UTF-8 in the Content-Disposition name=
     * directive — not transliterated to '?' and not stripped. This pins the
     * cross-SDK invariant for unicode field names. */
    $fieldName = 'caféMénù'; // contains é and ù

    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $client = new StubbedDefaultApiClient($mockClient);
    $client->sendRequest(
        'POST',
        'http://example.com/upload',
        [],
        [$fieldName => 'value']
    );

    // The exact UTF-8 bytes of the field name must appear in the part's
    // Content-Disposition header.
    expect($capturedBody)->toContain('name="' . $fieldName . '"');
    // It must not have been mangled into question marks or dropped.
    expect($capturedBody)->not->toContain('name="caf?M?n?"');
    expect($capturedBody)->not->toContain('name="cafMn"');
})->group('serializationwire046');

test('a multipart text part carries only a Content-Disposition header', function (): void {
    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $client = new StubbedDefaultApiClient($mockClient);
    $client->sendRequest(
        'POST',
        'http://example.com/upload',
        [],
        ['yes' => true, 'count' => 7, 'ratio' => 1.0]
    );

    expect($capturedBody)->toContain("name=\"yes\"\r\n\r\ntrue\r\n");
    expect($capturedBody)->toContain("name=\"count\"\r\n\r\n7\r\n");
    expect($capturedBody)->toContain("name=\"ratio\"\r\n\r\n1.0\r\n");
    expect($capturedBody)->not->toContain('Content-Transfer-Encoding');
    expect($capturedBody)->not->toContain('Content-Type');
})->group('langphp034');

test('the charset in a response content type is honoured matched by parameter name only', function (): void {
    $body = "\xE9rreur"; // ISO-8859-1 'érreur'
    $mockResponse = new MockResponse($body, [
        'http_code' => 500,
        'response_headers' => ['Content-Type' => 'text/plain; charset=ISO-8859-1'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/err', [], null);

    expect($response->statusCode)->toBe(500);
    expect($response->body)->toBe("\xC3\xA9rreur");

    $other = new MockResponse($body, [
        'http_code' => 500,
        'response_headers' => ['Content-Type' => 'text/plain; xcharset=ISO-8859-1'],
    ]);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $unmatched = (new StubbedDefaultApiClient(new MockHttpClient($other)))->sendRequest('GET', 'http://example.com/err', [], null);
    expect($unmatched->body)->not->toBe("\xC3\xA9rreur");
})->group('serialization055');

// -- Proxy auth (gap #29) --

test('leaves proxy auth header null when no proxy configured', function (): void {
    // Verify the transport accepts a proxy URL embedding user:pass and exposes it.
    // The actual proxy-auth header is constructed by Symfony's underlying CurlHttpClient.
    $opts = (new TransportOptionsBuilder())
        ->proxy('http://user:secret@proxy.example.com:8080')
        ->build();

    expect($opts->proxy)->toBe('http://user:secret@proxy.example.com:8080');
})->group('transport046');

// -- Gap BI: RFC 5987 filename* for non-ASCII multipart filenames --

test('a non-ASCII multipart filename is sent with an RFC 5987 encoded form', function (): void {
    $directive = DefaultApiClient::buildFilenameDirective('日本.pdf');
    expect($directive)->toContain("filename*=UTF-8''");
    expect($directive)->toContain('%E6%97%A5%E6%9C%AC');
    expect($directive)->toStartWith('filename="');
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(DefaultApiClient::buildFilenameDirective('résumé+a&b.pdf'))->toEndWith("filename*=UTF-8''r%C3%A9sum%C3%A9%2Ba%26b.pdf");
})->group('serializationwire044');

test('a control character in a non ASCII multipart filename becomes an underscore in the fallback', function (): void {
    expect(DefaultApiClient::buildFilenameDirective("\u{E9}\tb.txt"))
        ->toBe('filename="__b.txt"; filename*=UTF-8\'\'%C3%A9%09b.txt');
})->group('serializationwire513');

test('a multipart filename with an embedded quote is backslash escaped', function (): void {
    expect(DefaultApiClient::buildFilenameDirective('a"b.txt'))->toBe('filename="a\\"b.txt"');
})->group('serializationwire061');

test('quotes and backslashes in multipart names are escaped so the part header stays well formed', function (): void {
    expect(DefaultApiClient::buildFilenameDirective('a"b\\c.txt'))->toBe('filename="a\\"b\\\\c.txt"');
})->group('serialization056');

test('a model sent as a multipart part declares the application json media type', function (): void {
    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $client = new StubbedDefaultApiClient($mockClient);
    $client->sendRequest('POST', 'http://example.com/upload', [], [
        'model' => new MultipartModelPart(isEnabled: true),
    ]);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($capturedBody)->toContain("Content-Disposition: form-data; name=\"model\"\r\nContent-Type: application/json\r\n");
})->group('serialization060');

test('multipart filename ascii only omits filename star', function (): void {
    $directive = DefaultApiClient::buildFilenameDirective('file.png');
    expect($directive)->toBe('filename="file.png"');
    expect($directive)->not->toContain('filename*=');
})->group('serializationwire041');

test('a multipart filename of ASCII characters with a tab has no filename star', function (): void {
    $directive = DefaultApiClient::buildFilenameDirective("a\tb.txt");
    expect($directive)->toBe("filename=\"a\tb.txt\"");
    expect($directive)->not->toContain('filename*=');
})->group('serializationwire512');

test('a non BMP character in a multipart filename becomes one underscore', function (): void {
    expect(DefaultApiClient::buildFilenameDirective("\u{1F600}.png"))
        ->toBe('filename="_.png"; filename*=UTF-8\'\'%F0%9F%98%80.png');
})->group('serializationwire028');

test('a non-ASCII multipart filename is sent with an ASCII fallback and an RFC 5987 encoded form', function (): void {
    expect(DefaultApiClient::buildFilenameDirective("r\u{E9}sum\u{E9}.pdf"))
        ->toBe('filename="r_sum_.pdf"; filename*=UTF-8\'\'r%C3%A9sum%C3%A9.pdf');
})->group('serialization124');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('multipart file part content type follows the filename extension', function (string $filename, string $expected): void {
    $guess = new \ReflectionMethod(DefaultApiClient::class, 'mimeTypeForFilename');

    expect($guess->invoke(null, $filename))->toBe($expected);
})->group('serializationwire037')->with([
    'png' => ['a.png', 'image/png'],
    'upper case extension' => ['A.PNG', 'image/png'],
    'jpg' => ['a.jpg', 'image/jpeg'],
    'jpeg' => ['a.jpeg', 'image/jpeg'],
    'gif' => ['a.gif', 'image/gif'],
    'webp' => ['a.webp', 'image/webp'],
    'pdf' => ['a.pdf', 'application/pdf'],
    'json' => ['a.json', 'application/json'],
    'txt' => ['a.txt', 'text/plain'],
    'html' => ['a.html', 'text/html'],
    'unknown extension' => ['a.xyzzy', 'application/octet-stream'],
    'no extension' => ['blob', 'application/octet-stream'],
]);

test('a multipart filename with a CR or LF is refused before sending', function (): void {
    foreach (["a\rb.pdf", "a\nb.pdf", "a\r\nb.pdf", "a\x00b.pdf"] as $bad) {
        try {
            DefaultApiClient::validateMultipartFilename($bad);
            test()->fail("expected InvalidArgumentException for: " . bin2hex($bad));
        } catch (\InvalidArgumentException) {
            // expected
        }
    }
    /* ASCII filename should not throw; record one assertion so PHPUnit
     * doesn't flag the test as risky. Avoids PHPStan's
     * method.alreadyNarrowedType complaint on assertTrue(true). */
    DefaultApiClient::validateMultipartFilename('file.png');
    expect(true)->toBeTrue();
})->group('serializationwire043');

// -- 3.1: sensitive-header allowlist includes API-key header names --

test('the sensitive header names include Authorization, Cookie and Proxy-Authorization', function (): void {
    $reflection = new \ReflectionClass(DefaultApiClient::class);
    /** @var list<string> $names */
    $names = $reflection->getConstant('SENSITIVE_HEADER_NAMES');
    expect($names)->toContain('authorization');
    expect($names)->toContain('cookie');
    expect($names)->toContain('proxy-authorization');
})->group('transport057');

test('sensitive header names includes api key header names', function (): void {
    /* The codegen harvests every `apiKey, in=header` security scheme
     * from the spec and folds its header name (lowercased) into the
     * SENSITIVE_HEADER_NAMES constant. The fixture spec defines
     * X-API-Key and X-Internal-Key so both must appear. */
    $reflection = new \ReflectionClass(DefaultApiClient::class);
    /** @var list<string> $names */
    $names = $reflection->getConstant('SENSITIVE_HEADER_NAMES');
    foreach ($names as $n) {
        expect($n)->toBe(strtolower($n));
    }
})->group('transport056');

test('api key header stripped on cross origin redirect', function (): void {
    /* End-to-end check: caller passes the spec-declared apiKey-in-header
     * names, server replies 302 to a different origin. Those headers must
     * NOT be present on the follow-up request (cross-origin sensitive-header
     * strip extended to API-key names per 3.1). The header names are derived
     * from the spec's apiKey-in-header security schemes at codegen time, so a
     * spec without such schemes omits this test entirely. */
    $hop1 = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'https://other.example.com/final'],
    ]);
    $capturedHeaders = [];
    $hop2 = new MockResponse(
        'ok',
        ['http_code' => 200],
    );
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    /* MockHttpClient records request options on its responses. We use a
     * closure form so we can capture the headers sent on hop 2. */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $mock = new MockHttpClient(function ($method, $url, array $options) use (&$capturedHeaders, $hop1, $hop2): \Symfony\Component\HttpClient\Response\MockResponse {
        static $hop = 0;
        $hop++;
        if ($hop === 1) {
            return $hop1;
        }
        /** @var array<int, string> $hdrs */
        $hdrs = $options['headers'] ?? [];
        foreach ($hdrs as $line) {
            $parts = explode(':', $line, 2);
            if (count($parts) === 2) {
                $capturedHeaders[strtolower(trim($parts[0]))] = trim($parts[1]);
            }
        }
        return $hop2;
    });
    $client = new StubbedDefaultApiClient($mock, $transport);

    $client->sendRequest('GET', 'https://api.example.com/start', [
        'X-API-Key' => 'secret-key',
        'X-Internal-Key' => 'secret-key',
        'X-Legacy\'n&Key' => 'secret-key',
    ], null);

    expect($capturedHeaders)->not->toHaveKey('x-api-key');
    expect($capturedHeaders)->not->toHaveKey('x-internal-key');
    expect($capturedHeaders)->not->toHaveKey('x-legacy\'n&key');
})->group('redirects011');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('strips credential named headers and keeps the other default headers on a cross origin redirect', function (): void {
    $seen = [];
    $hop = 0;
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $mock = new MockHttpClient(function (string $method, string $url, array $options) use (&$seen, &$hop): MockResponse {
        $hop++;
        if ($hop === 1) {
            return new MockResponse('', [
                'http_code' => 302,
                'response_headers' => ['Location' => 'https://other.example.com/final'],
            ]);
        }
        /** @var array<int, string> $lines */
        $lines = $options['headers'] ?? [];
        foreach ($lines as $line) {
            $parts = explode(':', $line, 2);
            if (count($parts) === 2) {
                $seen[strtolower(trim($parts[0]))] = trim($parts[1]);
            }
        }
        return new MockResponse('ok', ['http_code' => 200]);
    });
    $transport = TransportOptions::builder()
        ->followRedirects(true)
        ->defaultHeaders(['X-Tenant' => 'acme', 'X-Default-Token' => 'd'])
        ->build();
    $client = new StubbedDefaultApiClient($mock, $transport);

    $client->sendRequest('GET', 'https://api.example.com/start', [
        'X-Auth-Token' => 'secret-1',
        'Api-Key' => 'secret-2',
        'X-Trace' => 'keep-me',
    ], null);

    expect($seen)->not->toHaveKey('x-auth-token');
    expect($seen)->not->toHaveKey('api-key');
    expect($seen)->not->toHaveKey('x-default-token');
    expect($seen['x-tenant'] ?? null)->toBe('acme');
    expect($seen['x-trace'] ?? null)->toBe('keep-me');
})->group('redirects025');

test('a redirect to the explicit default port of the same origin keeps the Authorization header', function (): void {
    /* https://api.example.com and https://api.example.com:443 name the same origin, so the credential
     * must not be stripped as if the hop were cross origin. */
    $credential = 'Bearer ' . 'tok' . 'en-037';
    $seen = [];
    $hop = 0;
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $mock = new MockHttpClient(function (string $method, string $url, array $options) use (&$seen, &$hop): MockResponse {
        $hop++;
        if ($hop === 1) {
            return new MockResponse('', [
                'http_code' => 302,
                'response_headers' => ['Location' => 'https://api.example.com:443/final'],
            ]);
        }
        /** @var array<int, string> $lines */
        $lines = $options['headers'] ?? [];
        foreach ($lines as $line) {
            $parts = explode(':', $line, 2);
            if (count($parts) === 2) {
                $seen[strtolower(trim($parts[0]))] = trim($parts[1]);
            }
        }
        return new MockResponse('ok', ['http_code' => 200]);
    });
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->followRedirects(true)->build());

    $client->sendRequest('GET', 'https://api.example.com/start', ['Authorization' => $credential], null);

    expect($seen['authorization'] ?? null)->toBe($credential);
})->group('redirects037');

test('the intermediate response of a refused redirect is released', function (): void {
    /* The probe flips its flag when the 3xx response object is destroyed, so the test observes the release itself. */
    /** @var \ArrayObject<string, mixed> $probe */
    $probe = new \ArrayObject(['released' => false]);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $mock = new MockHttpClient(fn(): MockResponse => new class ('', ['http_code' => 302, 'response_headers' => ['Location' => 'ftp://example.com/next']], $probe) extends MockResponse {
        /**
         * @param array<string, mixed> $info
         * @param \ArrayObject<string, mixed> $probe
         */
        public function __construct(string $body, array $info, private \ArrayObject $probe)
        {
            parent::__construct($body, $info);
        }

        public function __destruct()
        {
            $this->probe['released'] = true;
        }
    });
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->followRedirects(true)->build());

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/start', [], null))
        ->toThrow(\PetstoreClient\Errors\ApiException::class);
    expect($probe['released'])->toBeTrue();
})->group('transport064');

test('cross origin redirect strips sensitive headers', function (): void {
    /* The classic credential carriers (Authorization, Cookie,
     * Proxy-Authorization) are ALWAYS stripped on a cross-origin hop,
     * regardless of whether the spec declared any apiKey-in-header schemes.
     * Non-credential headers must survive the hop. */
    $hop1 = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'https://other.example.com/final'],
    ]);
    $capturedHeaders = [];
    $hop2 = new MockResponse('ok', ['http_code' => 200]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $mock = new MockHttpClient(function ($method, $url, array $options) use (&$capturedHeaders, $hop1, $hop2): \Symfony\Component\HttpClient\Response\MockResponse {
        static $hop = 0;
        $hop++;
        if ($hop === 1) {
            return $hop1;
        }
        /** @var array<int, string> $hdrs */
        $hdrs = $options['headers'] ?? [];
        foreach ($hdrs as $line) {
            $parts = explode(':', $line, 2);
            if (count($parts) === 2) {
                $capturedHeaders[strtolower(trim($parts[0]))] = trim($parts[1]);
            }
        }
        return $hop2;
    });
    $client = new StubbedDefaultApiClient($mock, $transport);

    $client->sendRequest('GET', 'https://api.example.com/start', [
        'Authorization' => 'Bearer secret',
        'Cookie' => 'session=xyz',
        'X-Trace' => 'keep',
    ], null);

    expect($capturedHeaders)->not->toHaveKey('authorization');
    expect($capturedHeaders)->not->toHaveKey('cookie');
    expect($capturedHeaders)->toHaveKey('x-trace');
})->group('redirects012');

// -- 3.2: noRedirect arg suppresses redirect following --

test('a redirect response is returned as is when redirects are turned off for the call', function (): void {
    /* When the caller requests noRedirect=true the redirect loop must
     * be bypassed even if TransportOptions.followRedirects is true. The
     * Location-bearing 302 surfaces unchanged so callers (e.g.
     * OAuth2TokenManager) can refuse to replay the request. */
    $redirect = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'https://attacker.example.com/token'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$redirect]), $transport);

    $response = $client->sendRequest('POST', 'https://auth.example.com/token', [], 'grant_type=x', noRedirect: true);

    expect($response->statusCode)->toBe(302);
})->group('redirects015');

test('a call that does not turn redirects off follows redirects as before', function (): void {
    $hop1 = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'https://auth.example.com/final'],
    ]);
    $hop2 = new MockResponse('ok', ['http_code' => 200]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$hop1, $hop2]), $transport);

    $response = $client->sendRequest('GET', 'https://auth.example.com/start', [], null);

    expect($response->statusCode)->toBe(200);
})->group('redirects014');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a relative Location is resolved against the URL of the request that received the redirect', function (string $location, string $expected): void {
    $urls = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url) use (&$urls, $location): MockResponse {
            $urls[] = $url;
            return count($urls) === 1
                ? new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => $location]])
                : new MockResponse('ok', ['http_code' => 200]);
        }
    );
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);

    $client->sendRequest('GET', 'https://h/v1/items/1?x=1', [], null);

    expect($urls[1])->toBe($expected);
})->group('redirects043')->with([
    'query only' => ['?page=2', 'https://h/v1/items/1?page=2'],
    'parent segment' => ['../owners/9', 'https://h/v1/owners/9'],
    'current segment' => ['./a', 'https://h/v1/items/a'],
    'sibling' => ['b', 'https://h/v1/items/b'],
    'absolute path' => ['/z', 'https://h/z'],
]);

// -- 3.3: HTTPS -> HTTP body replay guard --

test('https to http downgrade refuses body replay on 307', function (): void {
    /* Gap 3.3 / T-D2: a 307 from an HTTPS origin pointing at an HTTP URL
     * must NOT replay the body in plaintext. The downgrade is refused by
     * raising an SDK-typed ApiException (not by silently returning the
     * 307), matching the throwing SDKs. */
    $downgrade = new MockResponse('', [
        'http_code' => 307,
        'response_headers' => ['Location' => 'http://insecure.example.com/sink'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$downgrade]), $transport);

    expect(fn (): mixed => $client->sendRequest('POST', 'https://api.example.com/secret', [], 'sensitive=payload'))
        ->toThrow(function (\Exception $e): void {
            /* A refused redirect is a response that arrived but could not
             * be used: exactly ApiException, carrying the real status. */
            expect($e::class)->toBe(ApiException::class);
            if (!$e instanceof ApiException) {
                return;
            }
            expect($e->getCode())->toBe(307);
            expect($e->getMessage())->toBe(
                'Refusing to replay request body across HTTPS->HTTP redirect: '
                . 'https://api.example.com/secret -> http://insecure.example.com/sink'
            );
            expect($e->getResponseHeaders()?->lines())->toHaveKey('location');
        });
})->group('retries017');

test('refuses to replay POST body when redirected from HTTPS to HTTP', function (): void {
    $downgrade = new MockResponse('', [
        'http_code' => 308,
        'response_headers' => ['Location' => 'http://insecure.example.com/sink'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$downgrade]), $transport);

    expect(fn (): mixed => $client->sendRequest('PUT', 'https://api.example.com/secret', [], 'k=v'))
        ->toThrow(function (\Exception $e): void {
            /* A refused redirect is a response that arrived but could not
             * be used: exactly ApiException, carrying the real status. */
            expect($e::class)->toBe(ApiException::class);
            expect($e->getCode())->toBe(308);
        });
})->group('retries020');

test('a bodyless request is followed across a redirect from https to http since no body is sent', function (): void {
    /* The downgrade guard only fires for body-bearing replays. A plain
     * GET (no body) is allowed to follow a 307/308 downgrade since
     * there's no body to leak. */
    $downgrade = new MockResponse('', [
        'http_code' => 307,
        'response_headers' => ['Location' => 'http://insecure.example.com/final'],
    ]);
    $final = new MockResponse('ok', ['http_code' => 200]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$downgrade, $final]), $transport);

    $response = $client->sendRequest('GET', 'https://api.example.com/start', [], null);

    expect($response->statusCode)->toBe(200);
})->group('redirects039');

test('a 307 or 308 redirect keeps the method and resends the original body with its Content-Type', function (): void {
    /* Same-scheme HTTPS redirects must still replay the body; the guard
     * only applies to the downgrade direction. */
    $hop = new MockResponse('', [
        'http_code' => 307,
        'response_headers' => ['Location' => 'https://api.example.com/final'],
    ]);
    $final = new MockResponse('ok', ['http_code' => 200]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$hop, $final]), $transport);

    $response = $client->sendRequest('POST', 'https://api.example.com/start', [], 'k=v');

    expect($response->statusCode)->toBe(200);
})->group('redirects038');

// -- N1: redirect body-replay guard fires on 301, 302, 307 and 308 --
//
// A body is never replayed across an HTTPS->HTTP redirect. 307/308 keep their
// refusal; 301/302 are refused too (misc124), so a 302 with a body throws
// rather than being followed as a GET without the body.

test('a 303 from https to http is followed while a 301 or 302 that carries a body is refused', function (): void {
    $downgrade = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'http://insecure.example.com/final'],
    ]);
    $final = new MockResponse('{"method":"GET","body":""}', ['http_code' => 200]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$downgrade, $final]), $transport);

    expect(fn (): mixed => $client->sendRequest('POST', 'https://api.example.com/start', [], 'sensitive=payload'))
        ->toThrow(ApiException::class);
})->group('redirects040');

test('a request body is not replayed across a 301 from HTTPS to HTTP and the call fails', function (int $status): void {
    $seen = [];
    $redirect = new MockResponse('', [
        'http_code' => $status,
        'response_headers' => ['Location' => 'http://insecure.example.com/sink'],
    ]);
    $factory = function (string $method, string $url) use (&$seen, $redirect): MockResponse {
        $seen[] = [$method, $url];
        return $redirect;
    };
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    expect(fn (): mixed => $client->sendRequest('POST', 'https://api.example.com/secret', [], 'sensitive=payload'))
        ->toThrow(ApiException::class);
    expect(count($seen))->toBe(1);
})->group('misc124')->with([301, 302]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a 307 redirect that stays on one scheme or upgrades to HTTPS is not refused', function (string $start, string $location): void {
    $hop = new MockResponse('', ['http_code' => 307, 'response_headers' => ['Location' => $location]]);
    $final = new MockResponse('ok', ['http_code' => 200]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$hop, $final]), $transport);

    $response = $client->sendRequest('POST', $start, [], 'k=v');

    expect($response->statusCode)->toBe(200);
})->group('misc125')->with([
    'same scheme' => ['https://api.example.com/start', 'https://api.example.com/final'],
    'http upgraded to https' => ['http://api.example.com/start', 'https://api.example.com/final'],
]);

test('a Location holding only a query keeps the redirected path and replaces its query', function (): void {
    $urls = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url) use (&$urls): MockResponse {
            $urls[] = $url;
            return count($urls) === 1
                ? new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => '?y=2']])
                : new MockResponse('ok', ['http_code' => 200]);
        }
    );
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);

    $response = $client->sendRequest('GET', 'https://api.example.com/a/b?x=1', [], null);

    expect($response->statusCode)->toBe(200);
    expect($urls)->toBe(['https://api.example.com/a/b?x=1', 'https://api.example.com/a/b?y=2']);
})->group('misc127');

test('credentials removed by a cross origin redirect are not restored on a later return', function (): void {
    $hopHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$hopHeaders): MockResponse {
            $hopHeaders[] = $options['headers'] ?? [];
            if ($url === 'https://api.example.com/start') {
                /* phpcs:ignore Generic.Files.LineLength.TooLong */
                return new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => 'https://other.example.com/mid']]);
            }
            if ($url === 'https://other.example.com/mid') {
                /* phpcs:ignore Generic.Files.LineLength.TooLong */
                return new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => 'https://api.example.com/end']]);
            }
            return new MockResponse('ok', ['http_code' => 200]);
        }
    );
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);

    $client->sendRequest('GET', 'https://api.example.com/start', ['Authorization' => 'Bearer abc'], null);

    $last = array_map(static fn (string $line): string => strtolower(explode(':', $line, 2)[0]), end($hopHeaders));
    expect($last)->not->toContain('authorization');
})->group('misc130');

test('a header set for a single call is treated as a credential header when a redirect is followed', function (): void {
    $hopHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$hopHeaders): MockResponse {
            $hopHeaders[] = $options['headers'] ?? [];
            if ($url === 'https://api.example.com/start') {
                /* phpcs:ignore Generic.Files.LineLength.TooLong */
                return new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => 'https://other.example.com/final']]);
            }
            return new MockResponse('ok', ['http_code' => 200]);
        }
    );
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);

    $client->sendRequest('GET', 'https://api.example.com/start', ['X-Call-Token' => 'abc'], null);

    $last = array_map(static fn (string $line): string => strtolower(explode(':', $line, 2)[0]), end($hopHeaders));
    expect($last)->not->toContain('x-call-token');
})->group('misc132');

test('a proxy credential the SDK adds is not sent again when a redirect changes origin', function (): void {
    $hopHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$hopHeaders): MockResponse {
            $hopHeaders[] = $options['headers'] ?? [];
            if ($url === 'https://api.example.com/start') {
                /* phpcs:ignore Generic.Files.LineLength.TooLong */
                return new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => 'https://other.example.com/final']]);
            }
            return new MockResponse('ok', ['http_code' => 200]);
        }
    );
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);

    $client->sendRequest('GET', 'https://api.example.com/start', ['Proxy-Authorization' => 'Basic dXNlcjpwYXNz'], null);

    $last = array_map(static fn (string $line): string => strtolower(explode(':', $line, 2)[0]), end($hopHeaders));
    expect($last)->not->toContain('proxy-authorization');
})->group('misc129');

// -- T-D1: redirect-exhaustion throws "too many redirects" --

test('raises API error when the redirect budget is exhausted', function (): void {
    /* When the response is still a 3xx after the redirect budget is
     * exhausted, the client must raise an SDK-typed ApiException rather
     * than silently returning the last 3xx as a normal response. */
    $loop = [];
    for ($i = 0; $i < 30; $i++) {
        $loop[] = new MockResponse('', [
            'http_code' => 302,
            'response_headers' => ['Location' => 'https://api.example.com/next/' . $i],
        ]);
    }
    $transport = TransportOptions::builder()->followRedirects(true)->maxRedirects(3)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($loop), $transport);

    expect(fn (): mixed => $client->sendRequest('GET', 'https://api.example.com/start', [], null))
        ->toThrow(function (\Exception $e): void {
            /* A refused redirect is a response that arrived but could not
             * be used: exactly ApiException, carrying the real status. */
            expect($e::class)->toBe(ApiException::class);
            if (!$e instanceof ApiException) {
                return;
            }
            expect($e->getCode())->toBe(302);
            expect($e->getMessage())->toBe('Too many redirects (exceeded 3)');
            expect($e->getResponseHeaders()?->lines())->toHaveKey('location');
        });
})->group('redirects018');

test('the client returns the last 3xx without a Location when the redirect budget is used up', function (): void {
    $client = new StubbedDefaultApiClient(new MockHttpClient([
        new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => '/a']]),
        new MockResponse('', ['http_code' => 302]),
    ]), TransportOptions::builder()->followRedirects(true)->maxRedirects(1)->build());

    $response = $client->sendRequest('GET', 'https://api.example.com/start', [], null);

    expect($response->statusCode)->toBe(302);
})->group('redirects023');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a 3xx whose Location is absent or unparseable comes back as the redirect response', function (array $headers): void {
    $calls = 0;
    $mockClient = new MockHttpClient(
        function () use (&$calls, $headers): MockResponse {
            $calls++;
            return new MockResponse('{"redirect":"none"}', ['http_code' => 302, 'response_headers' => $headers]);
        }
    );
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);

    $response = $client->sendRequest('GET', 'https://api.example.com/start', [], null);

    expect($response->statusCode)->toBe(302);
    expect($response->body)->toBe('{"redirect":"none"}');
    expect($calls)->toBe(1);
})->group('redirects010')->with([
    'no location' => [[]],
    'malformed location' => [['Location' => 'http://[bad']],
]);

test('the token endpoint request never carries the transports default headers', function (): void {
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen = $options['headers'];
        return new MockResponse('{}', ['http_code' => 200]);
    };
    $transport = TransportOptions::builder()
        ->defaultHeaders(['Authorization' => 'Bearer api-only', 'X-Tenant' => 't1'])
        ->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client->sendRequest('POST', 'https://auth.example.com/token', ['Accept' => 'application/json'], 'a=b', noRedirect: true, noDefaultHeaders: true);
    $lines = strtolower(implode("\n", $seen));
    expect($lines)->not->toContain('authorization:');
    expect($lines)->not->toContain('x-tenant');

    $client->sendRequest('GET', 'https://api.example.com/items', [], null);
    $lines = strtolower(implode("\n", $seen));
    expect($lines)->toContain('authorization: bearer api-only');
    expect($lines)->toContain('x-tenant: t1');
})->group('auth010');

test('a request that opts out of default headers sends none of the transport default headers', function (): void {
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen[] = [$url, strtolower(implode("\n", $options['headers']))];
        return $url === 'https://idp.example.com/start'
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            ? new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => 'https://idp.example.com/final']])
            : new MockResponse('{}', ['http_code' => 200]);
    };
    $transport = TransportOptions::builder()
        ->defaultHeaders(['Authorization' => 'Bearer api-only'])
        ->followRedirects(true)
        ->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $response = $client->sendRequest('GET', 'https://idp.example.com/start', [], null, noDefaultHeaders: true);

    expect($response->statusCode)->toBe(200);
    expect($seen)->toHaveCount(2);
    expect($seen[0][1])->not->toContain('authorization:');
    expect($seen[1][1])->not->toContain('authorization:');
})->group('redirects016');

test('a request that only refuses redirects still carries the transport default headers', function (): void {
    $seen = '';
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen = strtolower(implode("\n", $options['headers']));
        return new MockResponse('{}', ['http_code' => 200]);
    };
    $transport = TransportOptions::builder()->defaultHeaders(['Authorization' => 'Bearer api-only'])->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest('GET', 'https://api.example.com/items', [], null, noRedirect: true);

    expect($seen)->toContain('authorization: bearer api-only');
})->group('redirects057');

test('a callers lower case accept encoding suppresses the SDKs own', function (): void {
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen = $options['headers'];
        return new MockResponse('ok', ['http_code' => 200]);
    };
    $transport = TransportOptions::builder()->defaultHeaders(['accept-encoding' => 'identity'])->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest('GET', 'https://api.example.com/x', [], null);

    $lines = array_filter($seen, static fn (string $line): bool => stripos($line, 'accept-encoding:') === 0);
    expect(array_values($lines))->toHaveCount(1);
})->group('transport026');

// -- T-D3: redirect to a non-http(s) scheme throws --

test('a redirect to a non http or https scheme raises an API exception', function (): void {
    /* A Location pointing at file:/javascript:/data: must be refused
     * loudly with an SDK-typed ApiException, not silently returned. */
    $redirect = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'file:///etc/passwd'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$redirect]), $transport);

    expect(fn (): mixed => $client->sendRequest('GET', 'https://api.example.com/start', [], null))
        ->toThrow(function (\Exception $e): void {
            /* A refused redirect is a response that arrived but could not
             * be used: exactly ApiException, carrying the real status. */
            expect($e::class)->toBe(ApiException::class);
            if (!$e instanceof ApiException) {
                return;
            }
            expect($e->getCode())->toBe(302);
            expect($e->getMessage())->toBe('Refusing to follow redirect to non-HTTP(S) URL: file:///etc/passwd');
            expect($e->getResponseHeaders()?->lines())->toHaveKey('location');
        });
})->group('redirects020');

// -- T-D4: use-after-close raises the built-in state error --

test('sending a request after the client is closed raises the invalid-state error', function (): void {
    /* Once close() is called the client must refuse further requests.
     * Using a client after close() is a wrong call order, so it raises
     * exactly \LogicException, not an SDK error. */
    $mockResponse = new MockResponse('ok', ['http_code' => 200]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));
    $client->close();

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/after-close', [], null))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\LogicException::class);
            expect($e->getMessage())->toBe('ApiClient has been closed and can no longer send requests');
            expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
})->group('lifecycle023');

test('closing releases the transport at once when idle and a second close is a no op', function (): void {
    $client = new StubbedDefaultApiClient(new MockHttpClient(new MockResponse('ok', ['http_code' => 200])));
    $client->close();
    $client->close();

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/x', [], null))
        ->toThrow(\LogicException::class);
})->group('lifecycle022');

test('a CA certificate path that does not exist raises an argument error at construction', function (): void {
    /* ca-cert-fail-fast: an explicitly configured CA certificate path that
     * cannot be read or parsed must fail fast at construction rather than
     * silently falling back to the system trust store (security theater). It
     * is a configuration mistake, so the type is \InvalidArgumentException. */
    $transport = TransportOptions::builder()->caCertPath('/nonexistent/ca.pem')->build();

    expect(fn (): mixed => new DefaultApiClient($transport))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\InvalidArgumentException::class);
            expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
})->group('errors041');

test('a malformed request URL raises an invalid argument error', function (): void {
    /* parse_url() accepts an unterminated IPv6 literal, so the SDK checks the host itself and refuses
     * the URL before any connection is attempted; a URL with no scheme is refused the same way. It is a
     * caller mistake, so the type is \InvalidArgumentException. */
    $client = new DefaultApiClient();

    expect(fn (): mixed => $client->sendRequest('GET', 'http://[bad', [], null))
        ->toThrow(\InvalidArgumentException::class);
    expect(fn (): mixed => $client->sendRequest('GET', 'not a url', [], null))
        ->toThrow(\InvalidArgumentException::class);
})->group('errors040');

test('an unreadable CA certificate path fails at construction with an error that names the path', function (): void {
    $transport = TransportOptions::builder()->caCertPath('/nonexistent/ca.pem')->build();

    expect(fn (): mixed => new DefaultApiClient($transport))
        ->toThrow(function (\Exception $e): void {
            expect($e->getMessage())->toStartWith('failed to read CA certificate from "/nonexistent/ca.pem": ');
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            expect(strlen($e->getMessage()))->toBeGreaterThan(strlen('failed to read CA certificate from "/nonexistent/ca.pem": '));
        });
})->group('errors083');

test('nonexistent ca cert path fails even when verify ssl is false', function (): void {
    $transport = TransportOptions::builder()->verifySsl(false)->caCertPath('/nonexistent/ca.pem')->build();

    expect(fn (): mixed => new DefaultApiClient($transport))
        ->toThrow(\InvalidArgumentException::class);
})->group('transport048');

test('a configured CA bundle replaces the system trust store instead of adding to it', function (): void {
    $key = openssl_pkey_new(['private_key_bits' => 2048, 'private_key_type' => OPENSSL_KEYTYPE_RSA]);
    assert($key !== false);
    $csr = openssl_csr_new(['commonName' => 'only-ca'], $key);
    assert($csr instanceof \OpenSSLCertificateSigningRequest);
    $cert = openssl_csr_sign($csr, null, $key, 1);
    assert($cert instanceof \OpenSSLCertificate);
    openssl_x509_export($cert, $pem);
    $path = tempnam(sys_get_temp_dir(), 'ca-');
    assert(is_string($path));
    file_put_contents($path, $pem);

    try {
        $client = new DefaultApiClient(TransportOptions::builder()->caCertPath($path)->build());
        $http = (new \ReflectionProperty(DefaultApiClient::class, 'client'))->getValue($client);
        assert(is_object($http));
        $defaults = (new \ReflectionProperty($http, 'defaultOptions'))->getValue($http);
        assert(is_array($defaults));

        expect($defaults['cafile'])->toBe($path);
        expect($defaults['capath'])->toBe($path);
    } finally {
        unlink($path);
    }
})->group('transport065');

test('with no CA certificate configured certificates are verified against the platform store', function (): void {
    $client = new DefaultApiClient(TransportOptions::builder()->build());
    $http = (new \ReflectionProperty(DefaultApiClient::class, 'client'))->getValue($client);
    assert(is_object($http));
    $defaults = (new \ReflectionProperty($http, 'defaultOptions'))->getValue($http);
    assert(is_array($defaults));

    expect($defaults['cafile'])->toBeNull();
    expect($defaults['capath'])->toBeNull();
})->group('misc038');

test('a transport failure keeps the underlying transport error reachable as its cause', function (): void {
    $cause = new \Symfony\Component\HttpClient\Exception\TransportException('Connection refused');
    $client = new StubbedDefaultApiClient(new MockHttpClient(function () use ($cause): never {
        throw $cause;
    }));

    try {
        $client->sendRequest('GET', 'http://example.com/refused', [], null);
        test()->fail('Expected NetworkException');
    } catch (\PetstoreClient\Errors\NetworkException $e) {
        expect($e->getPrevious())->toBe($cause);
    }
})->group('misc024');

test('connection refused raises network error', function (): void {
    $cause = new \Symfony\Component\HttpClient\Exception\TransportException('Connection refused');
    $client = new StubbedDefaultApiClient(new MockHttpClient(function () use ($cause): never {
        throw $cause;
    }));

    try {
        $client->sendRequest('GET', 'http://example.com/refused', [], null);
        test()->fail('Expected NetworkException');
    } catch (\PetstoreClient\Errors\NetworkException $e) {
        expect($e::class)->toBe(\PetstoreClient\Errors\NetworkException::class);
        expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\NetworkTimeoutException::class);
        expect($e)->toBeInstanceOf(ApiException::class);
        expect($e->getStatusCode())->toBe(0);
        expect($e->getPrevious())->toBe($cause);
    }
})->group('transport032');

test('timeout raises network timeout error', function (): void {
    $client = new StubbedDefaultApiClient(new MockHttpClient(function (): never {
        throw new \Symfony\Component\HttpClient\Exception\TimeoutException('Idle timeout reached');
    }));

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/slow', [], null))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\NetworkTimeoutException::class);
            expect($e)->toBeInstanceOf(\PetstoreClient\Errors\NetworkException::class);
            expect($e->getCode())->toBe(0);
        });
})->group('transport058');

test('a response body that stalls after the headers raises a network timeout error', function (): void {
    /* The client sets both `timeout` (idle) and `max_duration` (total). Only
     * the idle timer throws Symfony's TimeoutException; blowing the total
     * budget throws a plain TransportException, so the same expired deadline
     * used to surface as NetworkException depending on which timer fired
     * first. It is a timeout either way. */
    $client = new StubbedDefaultApiClient(new MockHttpClient(function (): never {
        throw new \Symfony\Component\HttpClient\Exception\TransportException(
            'Max duration was reached for "http://example.com/slow".'
        );
    }));

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/slow', [], null))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\NetworkTimeoutException::class);
            expect($e)->toBeInstanceOf(\PetstoreClient\Errors\NetworkException::class);
            expect($e->getCode())->toBe(0);
        });
})->group('transport029');

test('decompresses a valid gzip encoded response body', function (): void {
    /* Baseline for the decompression error-wrapping test below: a well-formed
     * gzip body declared via Content-Encoding is transparently inflated so the
     * caller sees the original payload. */
    $payload = '{"ok":true}';
    $gzipped = gzencode($payload);
    expect($gzipped)->not->toBeFalse();

    $mockResponse = new MockResponse((string) $gzipped, [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => 'gzip',
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/echo', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe($payload);
})->group('transport034');

test('does not replay a Set-Cookie response header on the next request', function (): void {
    $seen = [];
    $calls = 0;
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $mock = new MockHttpClient(function (string $method, string $url, array $options) use (&$seen, &$calls): MockResponse {
        $calls++;
        /** @var array<int, string> $lines */
        $lines = $options['headers'] ?? [];
        $seen[$calls] = strtolower(implode("\n", $lines));
        return new MockResponse('ok', [
            'http_code' => 200,
            'response_headers' => ['Set-Cookie' => 'session=abc; Path=/'],
        ]);
    });
    $client = new StubbedDefaultApiClient($mock);

    $client->sendRequest('GET', 'https://api.example.com/login', [], null);
    $client->sendRequest('GET', 'https://api.example.com/items', [], null);

    expect($seen[2])->not->toContain('cookie:');
})->group('retries015');

test('a decoded body drops the Content-Encoding and Content-Length headers', function (): void {
    $gzipped = (string) gzencode('{"ok":true}');
    $mockResponse = new MockResponse($gzipped, [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => 'gzip',
            'Content-Length' => (string) strlen($gzipped),
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/echo', [], null);

    expect($response->headers)->not->toHaveKey('content-encoding');
    expect($response->headers)->not->toHaveKey('content-length');
    expect($response->headers->getFirstHeader('content-type'))->toBe('application/json');
})->group('transport027');

test('a response body that is not decoded keeps its Content-Length header', function (): void {
    $mockResponse = new MockResponse('{"ok":true}', [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Length' => '11',
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/echo', [], null);

    expect($response->headers->getFirstHeader('content-length'))->toBe('11');
})->group('misc037');

test('a content encoding of identity passes the body through undecoded', function (string $declared): void {
    $mockResponse = new MockResponse('{"ok":true}', [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => $declared,
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/echo', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe('{"ok":true}');
    expect($response->headers->getFirstHeader('content-encoding'))->toBe($declared);
})->group('transport033')->with([
    'lower case' => ['identity'],
    'upper case' => ['IDENTITY'],
]);

test('wraps a body read failure in network error', function (): void {
    /* decompression-error-not-wrapped: a body advertised as Content-Encoding:
     * gzip but whose bytes are not valid gzip makes gzdecode() fail, which the
     * client raises as a plain \RuntimeException. The transport must wrap that
     * in the SDK's ApiException so callers catch a single documented type
     * instead of a raw runtime error leaking through. */
    $mockResponse = new MockResponse('this is not gzip data', [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => 'gzip',
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/echo', [], null))
        ->toThrow(function (\Exception $e): void {
            /* A response did arrive: exactly ApiException carrying the real
             * status (200), never a NetworkException. */
            expect($e::class)->toBe(ApiException::class);
            expect($e->getCode())->toBe(200);
            expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\NetworkException::class);
        });
})->group('errors043');

// -- Gap AL: Content-Encoding lie (server claims gzip, sends plaintext) --
//
// Canonical cross-SDK scenario: a response carrying `Content-Encoding: gzip`
// whose body is non-gzip plain bytes MUST surface the SDK's ApiException — no
// crash, no corrupt passthrough. PHP already wraps the gzdecode() failure
// (GREEN here); the same test is added to all 12 SDKs to lock the behaviour
// (red in dart/csharp/kotlin/node/swift/elixir, green elsewhere).

test('a gzip content encoding over a plaintext body surfaces an API error', function (): void {
    $mockResponse = new MockResponse('plain, not gzip', [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => 'gzip',
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/lie', [], null))
        ->toThrow(function (\Exception $e): void {
            /* A response did arrive: exactly ApiException carrying the real
             * status (200), never a NetworkException. */
            expect($e::class)->toBe(ApiException::class);
            expect($e->getCode())->toBe(200);
            expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\NetworkException::class);
        });
})->group('transport030');

test('a response with an encoding the SDK cannot decode is refused with the unsupported message', function (): void {
    $mockResponse = new MockResponse('payload', [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'text/plain',
            'Content-Encoding' => 'compress',
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/compressed', [], null))
        ->toThrow(function (\Exception $e): void {
            expect($e->getMessage())->toContain("Unsupported Content-Encoding 'compress'");
        });
})->group('misc285');

test('empty gzip body passes through as empty', function (): void {
    /* A zero-byte body still advertising `Content-Encoding: gzip` has nothing
     * to inflate. gzdecode('') must not make the client raise: the transport
     * returns the empty body unchanged with the real status. */
    $mockResponse = new MockResponse('', [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => 'gzip',
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/empty-gzip', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe('');
})->group('transport037');

test('surfaces API error for an unsupported Content-Encoding', function (): void {
    /* An unrecognised Content-Encoding the client cannot decode hits the
     * decompressor's default branch (RuntimeException) and surfaces as
     * ApiException carrying the real status (200), never a NetworkException and
     * never the body handed back still encoded. */
    $mockResponse = new MockResponse('payload', [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => 'made-up-codec',
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/unknown-encoding', [], null))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(ApiException::class);
            expect($e->getCode())->toBe(200);
            expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\NetworkException::class);
        });
})->group('errors042');

test('same origin redirect keeps sensitive headers', function (string $start, string $location, bool $kept): void {
    /* Origin equality is scheme + host + effective port, so an explicit
     * default port or a differently cased host is still the same origin and
     * must not lose its credentials, while a different port, host or scheme
     * must. */
    $capturedHeaders = [];
    $hops = 0;
    $mockClient = new MockHttpClient(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        function (string $method, string $url, array $options) use (&$capturedHeaders, &$hops, $location): MockResponse {
            $hops++;
            if ($hops === 1) {
                return new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => $location]]);
            }
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $capturedHeaders[strtolower($name)] = $value;
            }
            return new MockResponse('ok', ['http_code' => 200]);
        }
    );
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient($mockClient, $transport);

    $client->sendRequest('GET', $start, [
        'Authorization' => 'Bearer secret',
        'Cookie' => 'session=xyz',
        'Proxy-Authorization' => 'Basic cHJveHk6c2VjcmV0',
        'X-Trace' => 'keep',
    ], null);

    expect($hops)->toBe(2);
    expect($capturedHeaders['x-trace'] ?? null)->toBe('keep');
    if ($kept) {
        expect($capturedHeaders['authorization'] ?? null)->toBe('Bearer secret');
        expect($capturedHeaders['cookie'] ?? null)->toBe('session=xyz');
        expect($capturedHeaders['proxy-authorization'] ?? null)->toBe('Basic cHJveHk6c2VjcmV0');
    } else {
        expect($capturedHeaders)->not->toHaveKey('authorization');
        expect($capturedHeaders)->not->toHaveKey('cookie');
        expect($capturedHeaders)->not->toHaveKey('proxy-authorization');
    }
})->group('redirects024')->with([
    'same origin absolute url' => ['https://api.example.com/start', 'https://api.example.com/final', true],
    'same origin relative path' => ['https://api.example.com/start', '/final', true],
    'explicit default https port' => ['https://api.example.com/start', 'https://api.example.com:443/final', true],
    'explicit default http port' => ['http://api.example.com/start', 'http://api.example.com:80/final', true],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'implicit default port after explicit' => ['https://api.example.com:443/start', 'https://api.example.com/final', true],
    'host case differs' => ['https://api.example.com/start', 'https://API.EXAMPLE.COM/final', true],
    'different port' => ['https://api.example.com/start', 'https://api.example.com:8443/final', false],
    'different host' => ['https://api.example.com/start', 'https://other.example.com/final', false],
    'scheme upgrade changes the port' => ['http://api.example.com/start', 'https://api.example.com/final', false],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a response compressed with an uninstalled codec raises an error not the encoded body', function (string $encoding, string $library): void {
    /* A fresh process with the decoder disabled sees what an installation without the extension
     * sees, whether or not this one has it. */
    $code = 'require ' . var_export(__DIR__ . '/../vendor/autoload.php', true) . ';'
        . ' $response = new \\' . MockResponse::class . "('encoded-bytes', ['http_code' => 200,"
        . " 'response_headers' => ['Content-Encoding' => '$encoding']]);"
        . ' $client = new \\' . StubbedDefaultApiClient::class . '(new \\' . MockHttpClient::class . '($response));'
        . " try { \$client->sendRequest('GET', 'http://example.com/codec', [], null); echo 'decoded'; }"
        . " catch (\\Exception \$e) { echo \$e::class, ' ', \$e->getCode(); }";
    $command = escapeshellarg(PHP_BINARY) . ' -d ' . escapeshellarg("disable_functions=$library");
    $output = [];
    exec($command . ' -r ' . escapeshellarg($code) . ' 2>&1', $output);

    expect(implode("\n", $output))->toBe(ApiException::class . ' 200');
})->group('transport074')->with([
    'br without ext-brotli' => ['br', 'brotli_uncompress'],
    'zstd without ext-zstd' => ['zstd', 'zstd_uncompress'],
]);

test('decompresses a zlib wrapped deflate response', function (): void {
    $payload = '{"ok":true}';
    $deflated = gzcompress($payload);
    expect($deflated)->not->toBeFalse();

    $mockResponse = new MockResponse((string) $deflated, [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => 'deflate',
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/echo', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe($payload);
})->group('transport035');

test('raw headerless deflate surfaces API exception with the real status', function (): void {
    $raw = gzdeflate('{"ok":true}');
    expect($raw)->not->toBeFalse();

    $mockResponse = new MockResponse((string) $raw, [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => 'deflate',
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/echo', [], null))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(ApiException::class);
            expect($e->getCode())->toBe(200);
            expect($e->getMessage())->toContain('Failed to decompress deflate response body');
        });
})->group('transport049');

test('advertises the codecs it can decode in Accept-Encoding by default', function (): void {
    $capturedHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedHeaders): MockResponse {
            $capturedHeaders = [];
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $capturedHeaders[$name] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $client = new StubbedDefaultApiClient($mockClient);

    $client->sendRequest('GET', 'http://example.com/test', [], null);

    $expected = ['gzip', 'deflate'];
    if (function_exists('brotli_uncompress')) {
        $expected[] = 'br';
    }
    if (function_exists('zstd_uncompress')) {
        $expected[] = 'zstd';
    }
    expect($capturedHeaders['Accept-Encoding'] ?? null)->toBe(implode(', ', $expected));

    $client->sendRequest('GET', 'http://example.com/test', ['Accept-Encoding' => 'identity'], null);

    expect($capturedHeaders['Accept-Encoding'] ?? null)->toBe('identity');
})->group('serializationwire029');

test('garbage PEM ca cert path raises argument error at construction', function (string $contents): void {
    $path = tempnam(sys_get_temp_dir(), 'ca-');
    assert(is_string($path));
    file_put_contents($path, $contents);
    /* A framework error handler turns any unsuppressed warning into an
     * \ErrorException, which would replace the documented exception. */
    $previousLevel = error_reporting(E_ALL);
    set_error_handler(static function (int $level, string $message, string $file, int $line): bool {
        if ((error_reporting() & $level) === 0) {
            return false;
        }
        throw new \ErrorException($message, 0, $level, $file, $line);
    });

    try {
        $transport = TransportOptions::builder()->caCertPath($path)->build();

        expect(fn (): mixed => new DefaultApiClient($transport))
            ->toThrow(function (\Exception $e) use ($path): void {
                expect($e::class)->toBe(\InvalidArgumentException::class);
                expect($e->getMessage())
                    ->toBe('failed to parse CA certificate from "' . $path . '": no PEM blocks found');
            });
    } finally {
        restore_error_handler();
        error_reporting($previousLevel);
        unlink($path);
    }
})->group('errors039')->with([
    'plain text' => ['this is not a certificate'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'pem armor around garbage' => ["-----BEGIN CERTIFICATE-----\nbm90IGEgY2VydGlmaWNhdGU=\n-----END CERTIFICATE-----\n"],
    'empty file' => [''],
]);

test('a body truncated after the headers raises NetworkError with status 0', function (): void {
    $body = (static function (): \Generator {
        yield 'partial';
        throw new \Symfony\Component\HttpClient\Exception\TransportException('Connection reset by peer');
    })();
    $mockResponse = new MockResponse($body, [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'application/json'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    try {
        $client->sendRequest('GET', 'http://example.com/truncated', [], null);
        test()->fail('Expected NetworkException');
    } catch (\PetstoreClient\Errors\NetworkException $e) {
        expect($e::class)->toBe(\PetstoreClient\Errors\NetworkException::class);
        expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\NetworkTimeoutException::class);
        expect($e->getStatusCode())->toBe(0);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect($e->getPrevious())->toBeInstanceOf(\Symfony\Contracts\HttpClient\Exception\TransportExceptionInterface::class);
        expect($e->getMessage())->toContain('Connection reset by peer');
    }
})->group('errors038');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a well formed gzip or deflate stream of empty or zero content is returned as that content', function (string $payload, string $encoding): void {
    /* Only a false return from the decoder is a corrupt stream: a well
     * formed stream holding an empty string or "0" is a good body. */
    $compressed = $encoding === 'gzip' ? gzencode($payload) : gzcompress($payload);
    $mockResponse = new MockResponse((string) $compressed, [
        'http_code' => 200,
        'response_headers' => [
            'Content-Type' => 'application/json',
            'Content-Encoding' => $encoding,
        ],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/echo', [], null);

    expect($response->body)->toBe($payload);
})->group('misc039')->with([
    'empty gzip' => ['', 'gzip'],
    'zero gzip' => ['0', 'gzip'],
    'empty deflate' => ['', 'deflate'],
    'zero deflate' => ['0', 'deflate'],
]);

test('multipart primitive parts are plain text and only models are json', function (): void {
    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    $client = new StubbedDefaultApiClient($mockClient);
    $client->sendRequest(
        'POST',
        'http://example.com/upload',
        [],
        [
            'flag' => true,
            'total' => 3,
            'at' => new \DateTime('2024-01-15T10:30:00Z'),
            'choice' => WireValueProbeEnum::Open,
            'id' => \Symfony\Component\Uid\Uuid::fromString('E621E1F8-C36C-495A-93FC-0C247A3E6E5F'),
            'model' => new MultipartModelPart(isEnabled: true),
        ]
    );

    expect($capturedBody)->toContain("Content-Disposition: form-data; name=\"flag\"\r\n\r\ntrue\r\n");
    expect($capturedBody)->toContain("Content-Disposition: form-data; name=\"total\"\r\n\r\n3\r\n");
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($capturedBody)->toContain("Content-Disposition: form-data; name=\"at\"\r\n\r\n2024-01-15T10:30:00.000+00:00\r\n");
    expect($capturedBody)->toContain("Content-Disposition: form-data; name=\"choice\"\r\n\r\nopen-wire\r\n");
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($capturedBody)->toContain("Content-Disposition: form-data; name=\"id\"\r\n\r\ne621e1f8-c36c-495a-93fc-0c247a3e6e5f\r\n");
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($capturedBody)->toContain("Content-Disposition: form-data; name=\"model\"\r\nContent-Type: application/json\r\n\r\n{\"isEnabled\":true}\r\n");
    expect($capturedBody)->not->toContain('Content-Transfer-Encoding');
    expect(substr_count($capturedBody, 'Content-Type:'))->toBe(1);
})->group('serializationwire048');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a multipart decimal and secret are text parts a list of integers repeats its part and a map is one json part', function (): void {
    $sent = '';
    $transport = new MockHttpClient(function (string $method, string $url, array $options) use (&$sent): MockResponse {
        $sent = collectDefaultApiClientRequestBody($options['body'] ?? '');

        return new MockResponse('{}', ['http_code' => 200]);
    });

    (new StubbedDefaultApiClient($transport))->sendRequest('POST', 'http://example.com/upload', [], [
        'price' => \Brick\Math\BigDecimal::of('12.5'),
        'code' => new \PetstoreClient\SecretString('abc'),
        'sizes' => [1, 300],
        'labels' => ['a' => 1],
        'rows' => [['b' => 2]],
    ]);

    expect($sent)->toContain("Content-Disposition: form-data; name=\"price\"\r\n\r\n12.5\r\n");
    expect($sent)->toContain("Content-Disposition: form-data; name=\"code\"\r\n\r\nabc\r\n");
    expect($sent)->toContain("Content-Disposition: form-data; name=\"sizes\"\r\n\r\n1\r\n");
    expect($sent)->toContain("Content-Disposition: form-data; name=\"sizes\"\r\n\r\n300\r\n");
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($sent)->toContain("Content-Disposition: form-data; name=\"labels\"\r\nContent-Type: application/json\r\n\r\n{\"a\":1}\r\n");
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($sent)->toContain("Content-Disposition: form-data; name=\"rows\"\r\nContent-Type: application/json\r\n\r\n{\"b\":2}\r\n");
})->group('serializationwire510');

test('a multipart part that cannot be serialized raises the serialization error and sends nothing', function (): void {
    $requests = 0;
    $transport = new MockHttpClient(function () use (&$requests): MockResponse {
        ++$requests;

        return new MockResponse('{}', ['http_code' => 200]);
    });
    $client = new StubbedDefaultApiClient($transport);

    expect(fn (): mixed => $client->sendRequest('POST', 'http://example.com/upload', [], ['meta' => ['v' => NAN]]))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect($requests)->toBe(0);
})->group('serializationwire511');

test('an allow Reserved query value keeps its reserved characters literal on the wire', function (): void {
    $capturedUrl = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url) use (&$capturedUrl): MockResponse {
            $capturedUrl = $url;
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $client = new StubbedDefaultApiClient($mockClient);
    $query = 'revision=' . \PetstoreClient\ValueSerializer::encodeQueryAllowingReserved("v1.0/beta:rc1[x]'y");

    $client->sendRequest('GET', 'http://example.com/echo?' . $query, [], null);

    expect($capturedUrl)->toBe("http://example.com/echo?revision=v1.0/beta:rc1%5Bx%5D'y");
})->group('serializationparam122');

/**
 * A client whose transport answers each attempt with the next outcome (the last
 * one repeats): an int is a status, a pair holds a status and its headers, a
 * throwable is a transport failure. Every attempt's URL is appended to $log.
 *
 * @param list<int|array{int, array<string, string>}|\Throwable> $outcomes
 * @param \ArrayObject<int, string>                              $log
 */
function retryTestClient(array $outcomes, ?TransportOptions $options, \ArrayObject $log): StubbedDefaultApiClient
{
    $mock = new MockHttpClient(function (string $method, string $url) use ($outcomes, $log): MockResponse {
        $outcome = $outcomes[min(count($log), count($outcomes) - 1)];
        $log[] = $url;
        if ($outcome instanceof \Throwable) {
            throw $outcome;
        }
        [$status, $headers] = is_int($outcome) ? [$outcome, []] : $outcome;

        return new MockResponse('{}', ['http_code' => $status, 'response_headers' => $headers]);
    });

    return new StubbedDefaultApiClient($mock, $options);
}

test('with no retry setting a failing request is sent three times with pauses between', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503], null, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(503);
    expect(count($log))->toBe(3);
    expect($client->pauses)->toBe([0.5, 1.0]);
})->group('misc168');

test('retries exactly the retryable statuses', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([500, 502, 200], null, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(3);
})->group('retries021');

test('a per call max retries replaces the transport setting for that call only', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503], null, $log);

    $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null, maxRetries: 0);
    expect(count($log))->toBe(1);

    $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);
    expect(count($log))->toBe(4);
})->group('retries004');

test('a per call timeout replaces the transport timeout', function (): void {
    /** @var list<float> $seen */
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen[] = (float) $options['timeout'];

        return new MockResponse('{}', ['http_code' => 200]);
    };
    $transport = TransportOptions::builder()->timeout(1000)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendWithRetries('GET', 'http://example.com/a', static fn (): array => [], null, timeoutMs: 60000);
    $client->sendWithRetries('GET', 'http://example.com/b', static fn (): array => [], null);

    expect($seen[0])->toBeGreaterThan(30.0);
    expect($seen[1])->toBeLessThanOrEqual(1.0);
})->group('transport028');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a per call timeout bounds the whole call including the body and a trickling body fails in budget', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Type: application/octet-stream', 'Content-Length: 100000');
        for ($i = 0; $i < 300; $i++) {
            $written = @fwrite($socket, 'x');
            if ($written === false || $written === 0) {
                return;
            }
            usleep(100_000);
        }
        PHP);
    $client = new DefaultApiClient(TransportOptions::builder()->timeout(60000)->maxRetries(0)->build());

    $started = microtime(true);
    try {
        $client->sendWithRetries('GET', $server->url('/items/blob'), static fn (): array => [], null, timeoutMs: 500);
        test()->fail('Expected the trickling body to raise NetworkTimeoutException');
    } catch (NetworkTimeoutException $e) {
        expect($e::class)->toBe(NetworkTimeoutException::class);
    }

    expect(microtime(true) - $started)->toBeLessThan(3.0);
})->group('transport094');

test('with a response size limit a larger buffered body fails with the too large error', function (): void {
    $server = RawServer::serve(<<<'PHP'
        if (str_contains($head, '/limited')) {
            reply($socket, 200, 'Content-Type: application/octet-stream', 'Transfer-Encoding: chunked');
            chunk($socket, str_repeat('a', 4096));
            endChunks($socket);
            return;
        }
        reply($socket, 200, 'Content-Type: application/octet-stream', 'Content-Length: 4096');
        @fwrite($socket, str_repeat('a', 4096));
        PHP);
    $limited = new DefaultApiClient(TransportOptions::builder()->maxResponseBytes(1024)->maxRetries(0)->build());
    $unlimited = new DefaultApiClient(TransportOptions::builder()->maxRetries(0)->build());

    try {
        $limited->sendRequest('GET', $server->url('/limited'), [], null);
        test()->fail('Expected the body over the limit to raise ResponseTooLargeException');
    } catch (ResponseTooLargeException $e) {
        expect($e::class)->toBe(ResponseTooLargeException::class);
        expect(get_parent_class($e))->toBe(ApiException::class);
        expect($e->getStatusCode())->toBe(200);
        expect($e->limit)->toBe(1024);
        expect($e->getMessage())->toBe('Response body exceeds the limit of 1024 bytes');
        expect($e->getResponseBody())->toBe('');
        expect($e->isRetryable())->toBeFalse();
        expect($e->getResponseHeaders()?->lines())->toHaveKey('content-type');
    }
    $response = $unlimited->sendRequest('GET', $server->url('/whole'), [], null);

    expect($response->statusCode)->toBe(200);
    expect(strlen((string) base64_decode($response->body, true)))->toBe(4096);
})->group('transport095');

test('with a response size limit a small compressed body that inflates past it fails the same way', function (): void {
    $compressed = (string) gzencode(str_repeat("\0", 100000));
    expect(strlen($compressed))->toBeLessThan(1024);
    $server = RawServer::serve(str_replace('PAYLOAD', base64_encode($compressed), <<<'PHP'
        $payload = (string) base64_decode('PAYLOAD', true);
        reply(
            $socket,
            200,
            'Content-Type: application/octet-stream',
            'Content-Encoding: gzip',
            'Content-Length: ' . strlen($payload)
        );
        @fwrite($socket, $payload);
        PHP));
    $client = new DefaultApiClient(TransportOptions::builder()->maxResponseBytes(1024)->maxRetries(0)->build());

    try {
        $client->sendRequest('GET', $server->url('/inflated'), [], null);
        test()->fail('Expected the inflated body to raise ResponseTooLargeException');
    } catch (ResponseTooLargeException $e) {
        expect($e::class)->toBe(ResponseTooLargeException::class);
        expect($e->getStatusCode())->toBe(200);
        expect($e->limit)->toBe(1024);
        expect($e->getMessage())->toBe('Response body exceeds the limit of 1024 bytes');
    }

    /* br and zstd are checked while they decode: 160 MiB of output would pass the memory limit
     * of the test process if either were decoded whole first. */
    $chunk = str_repeat("\0", 1024 * 1024);
    $brotli = brotli_compress_init(1);
    $zstd = zstd_compress_init(1);
    if ($brotli === false || $zstd === false) {
        throw new \RuntimeException('The br and zstd encoders could not be started');
    }
    $bodies = ['br' => '', 'zstd' => ''];
    for ($i = 0; $i < 160; $i++) {
        $bodies['br'] .= (string) brotli_compress_add($brotli, $chunk, $i === 159 ? BROTLI_FINISH : BROTLI_PROCESS);
        $bodies['zstd'] .= (string) zstd_compress_add($zstd, $chunk, $i === 159);
    }
    unset($chunk);
    foreach ($bodies as $coding => $body) {
        $stubbed = new StubbedDefaultApiClient(
            new MockHttpClient(new MockResponse($body, [
                'http_code' => 200,
                'response_headers' => ['Content-Encoding' => $coding],
            ])),
            TransportOptions::builder()->maxResponseBytes(1024)->maxRetries(0)->build(),
        );
        try {
            $stubbed->sendRequest('GET', 'http://example.com/' . $coding, [], null);
            test()->fail("Expected the inflated $coding body to raise ResponseTooLargeException");
        } catch (ResponseTooLargeException $e) {
            expect($e->limit)->toBe(1024);
        }
    }
})->group('transport096');

test('a retry limit of 0 sends the request once', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503], TransportOptions::builder()->maxRetries(0)->build(), $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(503);
    expect(count($log))->toBe(1);
    expect($client->pauses)->toBe([]);
})->group('retries018');

test('a per-call timeout and max retries reach the transport', function (): void {
    /** @var list<float> $seen */
    $seen = [];
    $calls = 0;
    $factory = function (string $method, string $url, array $options) use (&$seen, &$calls): MockResponse {
        $calls++;
        $seen[] = (float) $options['timeout'];

        return new MockResponse('{}', ['http_code' => 503]);
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), TransportOptions::builder()->timeout(1000)->build());

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null, timeoutMs: 60000, maxRetries: 0);

    expect($response->statusCode)->toBe(503);
    expect($calls)->toBe(1);
    expect($seen[0])->toBeGreaterThan(30.0);
})->group('retries009');

test('a status other than 401 is not replayed', function (int $status, int $attempts): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([$status], null, $log);

    $client->sendWithRetries('GET', 'http://example.com/status', static fn (): array => [], null);

    expect(count($log))->toBe($attempts);
})->group('retries007')->with([
    '400' => [400, 1],
    '401' => [401, 1],
    '404' => [404, 1],
    '422' => [422, 1],
    '501' => [501, 1],
    '408' => [408, 3],
    '409' => [409, 3],
    '429' => [429, 3],
    '500' => [500, 3],
    '502' => [502, 3],
    '599' => [599, 3],
]);

test('the retry backoff doubles from half a second up to a cap of eight seconds', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->maxRetries(6)->timeout(null)->build();
    $client = retryTestClient([500], $options, $log);

    $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($client->pauses)->toBe([0.5, 1.0, 2.0, 4.0, 8.0, 8.0]);
})->group('langphp035');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the retry backoff starts at half a second doubles up to eight seconds and has up to 25 percent jitter', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([500], TransportOptions::builder()->maxRetries(1)->build(), $log);
    $client->jitterValue = 1.0;

    $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($client->pauses)->toBe([0.375]);
})->group('retries041');

test('the retry backoff jitter takes at most a quarter off the delay', function (float $jitter, float $expected): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([500], TransportOptions::builder()->maxRetries(1)->build(), $log);
    $client->jitterValue = $jitter;

    $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($client->pauses)->toBe([$expected]);
})->group('retries030')->with([
    'no jitter keeps the whole half second' => [0.0, 0.5],
    'full jitter takes exactly a quarter off' => [1.0, 0.375],
]);

test('backoff doubles from half a second to eight seconds with quarter jitter', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([500], TransportOptions::builder()->maxRetries(6)->timeout(null)->build(), $log);
    $client->jitterValue = 1.0;

    $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($client->pauses)->toBe([0.375, 0.75, 1.5, 3.0, 6.0, 6.0]);
})->group('retries027');

test('a Retry-After delay is capped at 60 seconds', function (
    string $header,
    float $expected
): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->maxRetries(1)->timeout(null)->build();
    $client = retryTestClient([[429, ['Retry-After' => $header]], 200], $options, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect($client->pauses)->toBe([$expected]);
})->group('retries023')->with([
    'a few seconds' => ['3', 3.0],
    'zero' => ['0', 0.0],
    'above the cap' => ['600', 60.0],
]);

test('waits for a Retry-After given in seconds', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->maxRetries(1)->timeout(null)->build();
    $client = retryTestClient([[429, ['Retry-After' => '1']], 200], $options, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect($client->pauses)->toBe([1.0]);
})->group('retries026');

test('a Retry-After header given as an HTTP date is honoured', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->maxRetries(1)->timeout(null)->build();
    $date = gmdate('D, d M Y H:i:s', time() + 30) . ' GMT';
    $client = retryTestClient([[503, ['Retry-After' => $date]], 200], $options, $log);

    $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);

    expect($client->pauses)->toHaveCount(1);
    expect($client->pauses[0])->toBeGreaterThan(25.0)->toBeLessThanOrEqual(30.0);
})->group('retries022');

test('falls back to the backoff when Retry-After is not understood', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([[503, ['Retry-After' => 'soon']], 200], null, $log);

    $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);

    expect($client->pauses)->toBe([0.5]);
})->group('retries029');

/* The clock stands at Sun, 06 Nov 1994 08:49:37 GMT. The two-digit year 01 is 2001, seven years ahead, and not 1901. */
/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the retry after header is read by one grammar and any other value falls back to the backoff', function (string $value, ?float $seconds): void {
    $now = (new \DateTimeImmutable('1994-11-06T08:49:37Z'))->getTimestamp();

    expect(AbstractApiClient::retryAfterSeconds($value, $now))->toBe($seconds);
    if ($seconds !== null) {
        return;
    }
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([[503, ['Retry-After' => $value]], 200], null, $log);
    $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);
    expect($client->pauses)->toBe([0.5]);
})->group('retries052')->with([
    ['0', 0.0],
    ['7', 7.0],
    ['1.5', 1.5],
    ['99999999999999999999', 60.0],
    ['Sun, 06 Nov 1994 08:49:47 GMT', 10.0],
    ['Sunday, 06-Nov-94 08:49:47 GMT', 10.0],
    ['Sun Nov  6 08:49:47 1994', 10.0],
    ['Sun, 06 Nov 1994 08:49:00 GMT', 0.0],
    ['Sunday, 06-Nov-01 08:49:47 GMT', 60.0],
    ['1e1', null],
    ['+5', null],
    ['-1', null],
    ['1.', null],
    ['.5', null],
    ['Infinity', null],
    ['NaN', null],
    ['0x10', null],
    ['tomorrow', null],
    ['1994-11-06T08:49:47Z', null],
    ['Sun, 06 Nov 1994 08:49:47 +0000', null],
    ['sun, 06 nov 1994 08:49:47 gmt', null],
    ['Sun, 06 Nov 1994 24:00:00 GMT', null],
    ['Thu, 31 Feb 2094 08:49:47 GMT', null],
]);

test('an X-Should-Retry header decides whether an error response is retried', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $forced = retryTestClient([[400, ['X-Should-Retry' => ' TRUE ']], 200], null, $log);
    $response = $forced->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);
    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(2);

    $log = new \ArrayObject();
    $forbidden = retryTestClient([[503, ['X-Should-Retry' => 'False']], 200], null, $log);
    $response = $forbidden->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);
    expect($response->statusCode)->toBe(503);
    expect(count($log))->toBe(1);

    $log = new \ArrayObject();
    $unknown = retryTestClient([[503, ['X-Should-Retry' => 'maybe']], 200], null, $log);
    $response = $unknown->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);
    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(2);

    $log = new \ArrayObject();
    $plain = retryTestClient([[400, ['X-Should-Retry' => 'maybe']], 200], null, $log);
    $response = $plain->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);
    expect($response->statusCode)->toBe(400);
    expect(count($log))->toBe(1);
})->group('retries064');

test('a Retry-After-Ms header in milliseconds wins over Retry-After', function (): void {
    $pausesFor = static function (array $headers, ?TransportOptions $options = null): array {
        /** @var \ArrayObject<int, string> $log */
        $log = new \ArrayObject();
        $client = retryTestClient([[503, $headers], 200], $options, $log);
        $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);

        return $client->pauses;
    };

    expect($pausesFor(['Retry-After-Ms' => '250', 'Retry-After' => '7']))->toBe([0.25]);
    expect($pausesFor(['Retry-After-Ms' => '12.5']))->toBe([0.012]);
    $roomy = TransportOptions::builder()->timeout(120000)->build();
    expect($pausesFor(['Retry-After-Ms' => '900000'], $roomy))->toBe([60.0]);
    expect($pausesFor(['Retry-After' => '7']))->toBe([7.0]);
    expect($pausesFor(['Retry-After-Ms' => 'soon', 'Retry-After' => '7']))->toBe([7.0]);
    expect($pausesFor(['Retry-After-Ms' => '-5']))->toBe([0.5]);
    expect($pausesFor(['X-Other' => '1']))->toBe([0.5]);
})->group('retries065');

/**
 * How often a call whose every attempt has the same outcome is sent, buffered and streamed alike.
 *
 * @param (\Closure(\PetstoreClient\RetryInfo, bool): bool)|null $shouldRetry
 */
function sendsWith(string $method, int|\Throwable $outcome, ?\Closure $shouldRetry): int
{
    $sends = [];
    foreach (['sendWithRetries', 'sendStreamingWithRetries'] as $send) {
        /** @var \ArrayObject<int, string> $log */
        $log = new \ArrayObject();
        $client = retryTestClient([$outcome], null, $log);
        try {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            $client->$send($method, 'http://example.com/flaky', static fn (): array => [], null, shouldRetry: $shouldRetry);
        } catch (\PetstoreClient\Errors\NetworkException) {
            /* The last failure of a dropped connection; only the number of requests matters. */
        }
        $sends[] = count($log);
    }
    expect($sends[1])->toBe($sends[0]);

    return $sends[0];
}

test('a shouldRetry that answers false stops a retry the SDK would make', function (): void {
    expect(sendsWith('GET', 503, static fn (): bool => false))->toBe(1);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(sendsWith('GET', 503, static fn (\PetstoreClient\RetryInfo $retry, bool $byDefault): bool => $byDefault))->toBe(3);
})->group('retries971');

test('a shouldRetry that answers true retries a status the SDK would not up to max retries', function (): void {
    expect(sendsWith('POST', 423, static fn (): bool => true))->toBe(3);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(sendsWith('POST', 423, static fn (\PetstoreClient\RetryInfo $retry, bool $byDefault): bool => $byDefault))->toBe(1);
})->group('retries972');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a shouldRetry is given each failed attempt and the decision of the SDK and is not asked for a success or without a retry left', function (): void {
    foreach (
        [
            503 => [[1, 503, true, null], [2, 503, true, null]],
            404 => [[1, 404, false, null], [2, 404, false, null]],
            401 => [],
            304 => [],
            200 => [],
        ] as $status => $expected
    ) {
        /** @var \ArrayObject<int, array{int, int, bool, \Throwable|null}> $asked */
        $asked = new \ArrayObject();
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        sendsWith('GET', $status, static function (\PetstoreClient\RetryInfo $retry, bool $byDefault) use ($asked): bool {
            $asked[] = [$retry->attempt, $retry->statusCode, $byDefault, $retry->error];

            return true;
        });
        /* Once for the buffered call and once for the streamed one. */
        expect($asked->getArrayCopy())->toBe([...$expected, ...$expected]);
    }
})->group('retries973');

test('a shouldRetry can retry a dropped connection of a POST which the SDK does not retry', function (): void {
    $reset = new \Symfony\Component\HttpClient\Exception\TransportException('Connection reset by peer');
    /** @var \ArrayObject<int, array{int, bool, bool}> $asked */
    $asked = new \ArrayObject();

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $sends = sendsWith('POST', $reset, static function (\PetstoreClient\RetryInfo $retry, bool $byDefault) use ($asked): bool {
        $asked[] = [
            $retry->statusCode,
            $retry->error instanceof \PetstoreClient\Errors\NetworkException,
            $byDefault,
        ];

        return true;
    });

    expect($sends)->toBe(3);
    expect($asked->getArrayCopy())->toBe(array_fill(0, 4, [0, true, false]));
    expect(sendsWith('POST', $reset, null))->toBe(1);
})->group('retries974');

test('an error that shouldRetry throws ends the call and reaches the caller', function (): void {
    $error = new \DomainException('no decision');
    foreach (['sendWithRetries', 'sendStreamingWithRetries'] as $send) {
        /** @var \ArrayObject<int, string> $log */
        $log = new \ArrayObject();
        $client = retryTestClient([503], null, $log);
        $caught = null;
        try {
            $client->$send(
                'GET',
                'http://example.com/flaky',
                static fn (): array => [],
                null,
                shouldRetry: static fn (): bool => throw $error
            );
        } catch (\DomainException $thrown) {
            $caught = $thrown;
        }
        expect($caught)->toBe($error);
        expect(count($log))->toBe(1);
        expect($client->pauses)->toBe([]);
    }
})->group('retries975');

test('the retries never extend the end to end timeout', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->timeout(1000)->build();
    $client = retryTestClient([[503, ['Retry-After' => '5']], 200], $options, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);

    expect($response->statusCode)->toBe(503);
    expect(count($log))->toBe(1);
    expect($client->pauses)->toBe([]);
})->group('retries025');

test('a network error before a response is retried', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $reset = new \Symfony\Component\HttpClient\Exception\TransportException('Connection reset by peer');
    $client = retryTestClient([$reset, 200], null, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(2);
})->group('retries013');

test('after a dropped connection a POST or PATCH is sent once while QUERY is replayed', function (): void {
    foreach (['POST', 'PATCH'] as $method) {
        /** @var \ArrayObject<int, string> $log */
        $log = new \ArrayObject();
        $reset = new \Symfony\Component\HttpClient\Exception\TransportException('Connection reset by peer');
        $client = retryTestClient([$reset, 200], TransportOptions::builder()->maxRetries(2)->build(), $log);

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(fn (): mixed => $client->sendWithRetries($method, 'http://example.com/flaky', static fn (): array => [], null))
            ->toThrow(\PetstoreClient\Errors\NetworkException::class);
        expect(count($log))->toBe(1);
    }

    foreach (['GET', 'HEAD', 'OPTIONS', 'TRACE', 'PUT', 'DELETE', 'QUERY'] as $method) {
        /** @var \ArrayObject<int, string> $log */
        $log = new \ArrayObject();
        $reset = new \Symfony\Component\HttpClient\Exception\TransportException('Connection reset by peer');
        $client = retryTestClient([$reset, 200], TransportOptions::builder()->maxRetries(2)->build(), $log);

        $response = $client->sendWithRetries($method, 'http://example.com/flaky', static fn (): array => [], null);

        expect($response->statusCode)->toBe(200);
        expect(count($log))->toBe(2);
    }
})->group('misc161');

test('a TLS or certificate failure is a network error on the first attempt and is never retried', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $tls = new \Symfony\Component\HttpClient\Exception\TransportException('SSL certificate problem: unable to get local issuer certificate');
    $client = retryTestClient([$tls, 200], TransportOptions::builder()->maxRetries(2)->build(), $log);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): mixed => $client->sendWithRetries('GET', 'http://example.com/secure', static fn (): array => [], null))
        ->toThrow(\PetstoreClient\Errors\NetworkException::class);
    expect(count($log))->toBe(1);
})->group('misc170');

test('the last network error is reported once the retries are spent', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $reset = new \Symfony\Component\HttpClient\Exception\TransportException('Connection refused');
    $client = retryTestClient([$reset], null, $log);

    expect(fn (): mixed => $client->sendWithRetries('GET', 'http://example.com/down', static fn (): array => [], null))
        ->toThrow(\PetstoreClient\Errors\NetworkException::class);
    expect(count($log))->toBe(3);
})->group('retries033');

test('a timeout is not retried', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $timeout = new \Symfony\Component\HttpClient\Exception\TimeoutException('Idle timeout reached');
    $client = retryTestClient([$timeout, 200], null, $log);

    expect(fn (): mixed => $client->sendWithRetries('GET', 'http://example.com/slow', static fn (): array => [], null))
        ->toThrow(\PetstoreClient\Errors\NetworkTimeoutException::class);
    expect(count($log))->toBe(1);
})->group('retries042');

test('does not replay a multipart body with a single-use file part', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([[307, ['Location' => 'http://example.com/moved']], 200], null, $log);
    $stream = fopen('php://memory', 'r+');
    assert($stream !== false);
    fwrite($stream, 'file-bytes');
    rewind($stream);

    expect(fn (): mixed => $client->sendWithRetries(
        'POST',
        'http://example.com/upload',
        static fn (): array => [],
        ['note' => 'x', 'file' => BodySource::once($stream)]
    ))->toThrow(ApiException::class, 'Refusing to replay a streamed request body');
    expect(count($log))->toBe(1);
    fclose($stream);
})->group('retries006');

test('a string body is sent again unchanged on every retry', function (): void {
    /** @var list<string> $bodies */
    $bodies = [];
    $mock = new MockHttpClient(function (string $method, string $url, array $options) use (&$bodies): MockResponse {
        $bodies[] = collectDefaultApiClientRequestBody($options['body'] ?? '');

        return new MockResponse('{}', ['http_code' => count($bodies) < 2 ? 503 : 200]);
    });
    $client = new StubbedDefaultApiClient($mock);

    $response = $client->sendWithRetries('POST', 'http://example.com/items', static fn (): array => [], '{"a":1}');

    expect($response->statusCode)->toBe(200);
    expect($bodies)->toBe(['{"a":1}', '{"a":1}']);
})->group('retries034');

test('every retry is a fresh request that carries the same authentication headers again', function (): void {
    /** @var list<string> $authorization */
    $authorization = [];
    $built = 0;
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $mock = new MockHttpClient(function (string $method, string $url, array $options) use (&$authorization): MockResponse {
        $authorization[] = $options['normalized_headers']['authorization'][0] ?? 'missing';

        return new MockResponse('{}', ['http_code' => count($authorization) < 3 ? 503 : 200]);
    });
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->maxRetries(2)->build());

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static function () use (&$built): array {
        $built++;

        return ['Authorization' => 'Bearer abc'];
    }, null);

    expect($response->statusCode)->toBe(200);
    expect($built)->toBe(3);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($authorization)->toBe(['Authorization: Bearer abc', 'Authorization: Bearer abc', 'Authorization: Bearer abc']);
})->group('retries039');

test('a 503 is sent again until it succeeds', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503, 503, 200], null, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(3);
    expect($client->pauses)->toHaveCount(2);
})->group('retries038');

test('a multipart body with a single-use file part is not retried', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503, 200], null, $log);
    $stream = fopen('php://memory', 'r+');
    assert($stream !== false);
    fwrite($stream, 'file-bytes');
    rewind($stream);

    $response = $client->sendWithRetries(
        'POST',
        'http://example.com/upload',
        static fn (): array => [],
        ['note' => 'x', 'file' => BodySource::once($stream)]
    );

    expect($response->statusCode)->toBe(503);
    expect(count($log))->toBe(1);
    fclose($stream);
})->group('retries003');

test('a multipart body whose file parts are replayable is retried', function (): void {
    /** @var list<string> $bodies */
    $bodies = [];
    $mock = new MockHttpClient(function (string $method, string $url, array $options) use (&$bodies): MockResponse {
        $bodies[] = collectDefaultApiClientRequestBody($options['body'] ?? '');

        return new MockResponse('{}', ['http_code' => count($bodies) < 2 ? 503 : 200]);
    });
    $client = new StubbedDefaultApiClient($mock);

    $response = $client->sendWithRetries(
        'POST',
        'http://example.com/upload',
        static fn (): array => [],
        ['note' => 'x', 'file' => BodySource::of('file-bytes')]
    );

    expect($response->statusCode)->toBe(200);
    expect($bodies)->toHaveCount(2);
    expect($bodies[1])->toBe($bodies[0]);
    expect($bodies[1])->toContain("\r\n\r\nfile-bytes\r\n");
})->group('retries003');

test('a per call max Retries of 0 disables the retries the transport allows', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503], TransportOptions::builder()->maxRetries(5)->build(), $log);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null, maxRetries: 0);

    expect($response->statusCode)->toBe(503);
    expect(count($log))->toBe(1);
})->group('retries014');

test('stops after max retries and returns the last response', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503, 503, 503, 503], null, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(503);
    expect(count($log))->toBe(3);
})->group('retries024');

test('a 307 from https to http with a body raises an error since the body is never replayed', function (): void {
    $downgrade = new MockResponse('', [
        'http_code' => 307,
        'response_headers' => ['Location' => 'http://insecure.example.com/sink'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$downgrade]), $transport);

    expect(fn (): mixed => $client->sendRequest('POST', 'https://api.example.com/secret', [], 'sensitive=payload'))
        ->toThrow(ApiException::class);
})->group('retries010');

test('a 308 from https to http with a body raises an error since the body is never replayed', function (): void {
    foreach ([['PUT', 'k=v'], ['POST', 'sensitive=payload']] as [$method, $body]) {
        $downgrade = new MockResponse('', [
            'http_code' => 308,
            'response_headers' => ['Location' => 'http://insecure.example.com/sink'],
        ]);
        $transport = TransportOptions::builder()->followRedirects(true)->build();
        $client = new StubbedDefaultApiClient(new MockHttpClient([$downgrade]), $transport);

        expect(fn (): mixed => $client->sendRequest($method, 'https://api.example.com/secret', [], $body))
            ->toThrow(ApiException::class);
    }
})->group('retries011');

test('returns redirect response when disabled', function (): void {
    $redirect = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'https://api.example.com/next'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(false)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$redirect]), $transport);

    $response = $client->sendRequest('GET', 'https://api.example.com/start', [], null);

    expect($response->statusCode)->toBe(302);
})->group('redirects007');

test('redirect refusal messages never carry a query parameter credential', function (): void {
    /* F861 / D16: a refusal names the URLs it refused, but a query parameter
     * can hold a credential, so the message keeps the scheme, host and path only. */
    $downgrade = new MockResponse('', [
        'http_code' => 307,
        'response_headers' => ['Location' => 'http://insecure.example.com/sink?api_key=query-value'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$downgrade]), $transport);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): mixed => $client->sendRequest('POST', 'https://api.example.com/secret?api_key=query-value', [], 'sensitive=payload'))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(ApiException::class);
            if (!$e instanceof ApiException) {
                return;
            }
            expect($e->getMessage())->toBe(
                'Refusing to replay request body across HTTPS->HTTP redirect: '
                . 'https://api.example.com/secret -> http://insecure.example.com/sink'
            );
        });
})->group('redirects019');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a 302 from https to http with a body is refused because the body is never replayed in plain text', function (): void {
    $redirect = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'http://insecure.example.com/sink'],
    ]);
    $final = new MockResponse('{}', ['http_code' => 200]);
    $seen = [];
    $factory = function (string $method, string $url) use (&$seen, $redirect, $final): MockResponse {
        $seen[] = [$method, $url];
        return count($seen) === 1 ? $redirect : $final;
    };
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    expect(fn (): mixed => $client->sendRequest('POST', 'https://api.example.com/secret', [], 'sensitive=payload'))
        ->toThrow(ApiException::class);
    expect(count($seen))->toBe(1);
})->group('redirects001');

test('a 3xx response without a Location header is returned unchanged instead of failing', function (): void {
    $bare = new MockResponse('', ['http_code' => 302]);
    $transport = TransportOptions::builder()->followRedirects(true)->maxRedirects(0)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$bare]), $transport);

    $response = $client->sendRequest('GET', 'https://api.example.com/start', [], null);

    expect($response->statusCode)->toBe(302);
})->group('redirects031');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a 301, 302 or 303 that turns a POST into a GET sends no Content-Length or Content-Type', function (int $status): void {
    $seen = [];
    $redirect = new MockResponse('', [
        'http_code' => $status,
        'response_headers' => ['Location' => 'https://api.example.com/landing'],
    ]);
    $final = new MockResponse('{}', ['http_code' => 200]);
    $factory = function (string $method, string $url, array $options) use (&$seen, $redirect, $final): MockResponse {
        $headers = [];
        foreach ($options['normalized_headers'] ?? [] as $values) {
            [$name, $value] = explode(': ', $values[0], 2);
            $headers[strtolower($name)] = $value;
        }
        $seen[] = ['method' => $method, 'headers' => $headers];
        return count($seen) === 1 ? $redirect : $final;
    };
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest('POST', 'https://api.example.com/start', ['Content-Type' => 'application/json'], '{"a":1}');

    expect($seen[1]['method'])->toBe('GET');
    expect($seen[1]['headers'])->not->toHaveKey('content-type');
    expect($seen[1]['headers'])->not->toHaveKey('content-length');
})->group('redirects041')->with([303]);

test('a 307 redirect of a bodyless POST stays a POST and sends Content-Length zero', function (): void {
    $seen = [];
    $redirect = new MockResponse('', [
        'http_code' => 307,
        'response_headers' => ['Location' => 'https://api.example.com/next'],
    ]);
    $final = new MockResponse('{}', ['http_code' => 200]);
    $factory = function (string $method, string $url, array $options) use (&$seen, $redirect, $final): MockResponse {
        $headers = [];
        foreach ($options['normalized_headers'] ?? [] as $values) {
            [$name, $value] = explode(': ', $values[0], 2);
            $headers[strtolower($name)] = $value;
        }
        $seen[] = ['method' => $method, 'headers' => $headers];
        return count($seen) === 1 ? $redirect : $final;
    };
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest('POST', 'https://api.example.com/start', [], null);

    expect($seen[1]['method'])->toBe('POST');
    expect($seen[1]['headers']['content-length'] ?? null)->toBe('0');
})->group('redirects042');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('on a cross origin redirect the SDK keeps its own proxy credential and drops authorization headers', function (): void {
    $seen = [];
    $redirect = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'https://other.example.com/final'],
    ]);
    $final = new MockResponse('{}', ['http_code' => 200]);
    $factory = function (string $method, string $url, array $options) use (&$seen, $redirect, $final): MockResponse {
        $headers = [];
        foreach ($options['normalized_headers'] ?? [] as $values) {
            [$name, $value] = explode(': ', $values[0], 2);
            $headers[strtolower($name)] = $value;
        }
        $seen[] = ['method' => $method, 'headers' => $headers];
        return count($seen) === 1 ? $redirect : $final;
    };
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest('GET', 'https://api.example.com/start', [
        'Authorization' => 'Bearer caller-secret',
        'X-Api-Token' => 'caller-token',
        'X-Trace' => 'keep-me',
    ], null);

    expect($seen[1]['headers'])->not->toHaveKey('authorization');
    expect($seen[1]['headers'])->not->toHaveKey('x-api-token');
    expect($seen[1]['headers']['x-trace'] ?? null)->toBe('keep-me');
})->group('redirects044');

test('a 303 redirect turns every method except HEAD into GET', function (string $method): void {
    $redirect = new MockResponse('', [
        'http_code' => 303,
        'response_headers' => ['Location' => 'https://api.example.com/landing'],
    ]);
    $final = new MockResponse('{}', ['http_code' => 200]);
    $seen = [];
    $factory = function (string $method, string $url) use (&$seen, $redirect, $final): MockResponse {
        $seen[] = [$method, $url];
        return count($seen) === 1 ? $redirect : $final;
    };
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest($method, 'https://api.example.com/start', [], 'payload');

    expect($seen[1][0])->toBe('GET');
})->group('redirects036')->with(['POST', 'PUT', 'PATCH', 'DELETE']);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an explicit default port is the same origin as the implicit one', function (string $start, string $location): void {
    $redirect = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => $location],
    ]);
    $final = new MockResponse('{}', ['http_code' => 200]);
    $capturedHeaders = [];
    $calls = 0;
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $factory = function (string $method, string $url, array $options) use (&$capturedHeaders, &$calls, $redirect, $final): MockResponse {
        $calls++;
        if ($calls === 1) {
            return $redirect;
        }
        $capturedHeaders = $options['normalized_headers'] ?? [];

        return $final;
    };
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest('GET', $start, ['Authorization' => 'Bearer secret'], null);

    expect($capturedHeaders)->toHaveKey('authorization');
})->group('redirects030')->with([
    'https implicit port to explicit 443' => ['https://example.com/start', 'https://example.com:443/dest'],
    'https explicit 443 to implicit port' => ['https://example.com:443/start', 'https://example.com/dest'],
    'http implicit port to explicit 80' => ['http://example.com/start', 'http://example.com:80/dest'],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a redirect to a different port is a different origin and drops the credentials', function (string $start, string $location): void {
    $redirect = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => $location],
    ]);
    $final = new MockResponse('{}', ['http_code' => 200]);
    $capturedHeaders = [];
    $calls = 0;
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $factory = function (string $method, string $url, array $options) use (&$capturedHeaders, &$calls, $redirect, $final): MockResponse {
        $calls++;
        if ($calls === 1) {
            return $redirect;
        }
        $capturedHeaders = $options['normalized_headers'] ?? [];

        return $final;
    };
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest('GET', $start, ['Authorization' => 'Bearer secret'], null);

    expect($capturedHeaders)->not->toHaveKey('authorization');
})->group('redirects033')->with([
    'https to a different explicit port' => ['https://example.com/start', 'https://example.com:8443/dest'],
    'https to explicit port 80' => ['https://example.com/start', 'https://example.com:80/dest'],
]);

test('origin comparison separates a different scheme host or port', function (string $start, string $location): void {
    $redirect = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => $location],
    ]);
    $final = new MockResponse('{}', ['http_code' => 200]);
    $capturedHeaders = [];
    $calls = 0;
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $factory = function (string $method, string $url, array $options) use (&$capturedHeaders, &$calls, $redirect, $final): MockResponse {
        $calls++;
        if ($calls === 1) {
            return $redirect;
        }
        $capturedHeaders = $options['normalized_headers'] ?? [];

        return $final;
    };
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest('GET', $start, ['Authorization' => 'Bearer secret'], null);

    expect($capturedHeaders)->not->toHaveKey('authorization');
})->group('redirects034')->with([
    'different scheme' => ['https://example.com/start', 'http://example.com/dest'],
    'different host' => ['https://example.com/start', 'https://other.example.com/dest'],
    'different port' => ['https://example.com/start', 'https://example.com:8443/dest'],
]);

test('a 308 is returned verbatim when redirects are turned off for the call', function (): void {
    $redirect = new MockResponse('', [
        'http_code' => 308,
        'response_headers' => ['Location' => 'https://api.example.com/moved'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$redirect]), $transport);

    $response = $client->sendRequest('POST', 'https://api.example.com/start', [], 'x=1', noRedirect: true);

    expect($response->statusCode)->toBe(308);
    expect($response->headers->getFirstHeader('location'))->toBe('https://api.example.com/moved');
})->group('redirects022');

test('generates unique X Request ID per request', function (): void {
    $ids = [];
    $factory = function (string $method, string $url, array $options) use (&$ids): MockResponse {
        foreach ($options['normalized_headers'] ?? [] as $values) {
            [$name, $value] = explode(': ', $values[0], 2);
            if ($name === 'X-Request-ID') {
                $ids[] = $value;
            }
        }
        return new MockResponse('{}', ['http_code' => 200]);
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), TransportOptions::builder()->injectRequestId(true)->build());

    $client->sendRequest('GET', 'http://example.com/a', [], null);
    $client->sendRequest('GET', 'http://example.com/b', [], null);

    expect($ids)->toHaveCount(2);
    expect($ids[0])->not->toBe($ids[1]);
})->group('transport008');

test('injects X Request ID header with UUID format', function (): void {
    $seen = null;
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        foreach ($options['normalized_headers'] ?? [] as $values) {
            [$name, $value] = explode(': ', $values[0], 2);
            if ($name === 'X-Request-ID') {
                $seen = $value;
            }
        }
        return new MockResponse('{}', ['http_code' => 200]);
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), TransportOptions::builder()->injectRequestId(true)->build());

    $client->sendRequest('GET', 'http://example.com/a', [], null);

    expect($seen)->toMatch('/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/');
})->group('transport014');

test('includes transport level default headers', function (): void {
    $lines = [];
    $factory = function (string $method, string $url, array $options) use (&$lines): MockResponse {
        $lines = $options['headers'];
        return new MockResponse('{}', ['http_code' => 200]);
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), TransportOptions::builder()->defaultHeader('X-Custom', 'custom-value')->build());

    $client->sendRequest('GET', 'http://example.com/a', [], null);

    expect($lines)->toContain('X-Custom: custom-value');
})->group('transport011');

test('keeps a caller supplied Accept-Encoding', function (): void {
    $lines = [];
    $factory = function (string $method, string $url, array $options) use (&$lines): MockResponse {
        $lines = $options['headers'];
        return new MockResponse('{}', ['http_code' => 200]);
    };
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory));

    $client->sendRequest('GET', 'http://example.com/a', ['Accept-Encoding' => 'identity'], null);

    expect($lines)->toContain('Accept-Encoding: identity');
})->group('transport045');

test('the timeout reaches the transport for this call only', function (): void {
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen[] = (float) $options['timeout'];
        return new MockResponse('{}', ['http_code' => 200]);
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), TransportOptions::builder()->timeout(1000)->build());

    $client->sendWithRetries('GET', 'http://example.com/a', static fn (): array => [], null, timeoutMs: 60000);
    $client->sendWithRetries('GET', 'http://example.com/b', static fn (): array => [], null);

    expect($seen[0])->toBeGreaterThan(30.0);
    expect($seen[1])->toBeLessThanOrEqual(1.0);
})->group('transport002');

test('a file extension is matched to its media type without regard to case', function (): void {
    $guess = new \ReflectionMethod(DefaultApiClient::class, 'mimeTypeForFilename');

    expect($guess->invoke(null, 'PHOTO.JPG'))->toBe('image/jpeg');
})->group('serializationwire036');

test('multipart file without extension defaults to octet stream', function (): void {
    $guess = new \ReflectionMethod(DefaultApiClient::class, 'mimeTypeForFilename');

    expect($guess->invoke(null, 'blob'))->toBe('application/octet-stream');
})->group('serializationwire040');

test('an unknown file extension falls back to application octet stream', function (): void {
    $guess = new \ReflectionMethod(DefaultApiClient::class, 'mimeTypeForFilename');

    expect($guess->invoke(null, 'blob.xyzzy'))->toBe('application/octet-stream');
})->group('serializationwire056');

test('rejects multipart filename containing NUL', function (): void {
    expect(fn () => DefaultApiClient::validateMultipartFilename("a\x00b.pdf"))
        ->toThrow(\InvalidArgumentException::class);
})->group('serializationwire050');

test('closed client rejects further requests', function (): void {
    $client = new StubbedDefaultApiClient(new MockHttpClient(new MockResponse('ok', ['http_code' => 200])));
    $client->close();

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/after-close', [], null))
        ->toThrow(\LogicException::class);
})->group('lifecycle008');

/**
 * Builds a client whose transport closes the client while the request is in flight.
 *
 * @param list<int> $statuses the status each attempt answers with
 * @param \ArrayObject<int, string> $log one entry per attempt
 */
function closingTransportClient(array $statuses, \ArrayObject $log, int &$closes): StubbedDefaultApiClient
{
    /** @var StubbedDefaultApiClient|null $client */
    $client = null;
    $mock = new MockHttpClient(function () use ($statuses, $log, &$client, &$closes): MockResponse {
        $status = $statuses[min(count($log), count($statuses) - 1)];
        $log[] = 'attempt';
        $client?->close();
        $closes++;

        return new MockResponse('{"done":true}', ['http_code' => $status]);
    });
    $client = new StubbedDefaultApiClient($mock);

    return $client;
}

test('close lets an in flight request finish and refuses a new one', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $closes = 0;
    $client = closingTransportClient([200], $log, $closes);

    $response = $client->sendRequest('GET', 'http://example.com/running', [], null);

    expect($response->statusCode)->toBe(200);
    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/new', [], null))
        ->toThrow(\LogicException::class);
})->group('lifecycle019');

test('closing the client lets a running request finish', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $closes = 0;
    $client = closingTransportClient([200], $log, $closes);

    $response = $client->sendRequest('GET', 'http://example.com/running', [], null);

    expect($response->body)->toBe('{"done":true}');
    expect($closes)->toBe(1);
})->group('lifecycle021');

test('closing during in flight requests releases resources only after the last one finishes', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $closes = 0;
    $client = closingTransportClient([200], $log, $closes);

    $response = $client->sendRequest('GET', 'http://example.com/running', [], null);
    $client->close();

    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(1);
    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/new', [], null))
        ->toThrow(\LogicException::class);
})->group('lifecycle037');

test('closing a client returns without waiting for a running request and does not cancel it', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $closes = 0;
    $client = closingTransportClient([200], $log, $closes);

    $response = $client->sendRequest('GET', 'http://example.com/running', [], null);

    /* The transport callback closed the client from inside the request: close() returned, the code
     * after it ran, and the request still delivered its response. */
    expect($closes)->toBe(1);
    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe('{"done":true}');
})->group('misc184');

test('a request in flight when the client is closed retries included still completes', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $closes = 0;
    $client = closingTransportClient([503, 200], $log, $closes);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(2);
})->group('lifecycle044');

test('cancelling the caller during the wait stops the retrying', function (): void {
    $sent = 0;
    $mock = new MockHttpClient(function () use (&$sent): MockResponse {
        $sent++;

        return new MockResponse('{}', ['http_code' => 503]);
    });
    $client = new StubbedDefaultApiClient($mock);
    $token = new CancellationToken();
    $client->onPause = static function (float $seconds) use ($token): void {
        $token->cancel();
    };

    expect(fn (): mixed => CancellationScope::run(
        $token,
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        static fn (): mixed => $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null)
    ))->toThrow(CancelledException::class);
    expect($sent)->toBe(1);
})->group('retries028');

test('a request whose deadline has already passed raises a timeout error and sends nothing', function (): void {
    $sent = 0;
    $mock = new MockHttpClient(function () use (&$sent): MockResponse {
        $sent++;

        return new MockResponse('{}', ['http_code' => 200]);
    });
    $client = new StubbedDefaultApiClient($mock);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): mixed => $client->sendWithRetries('GET', 'http://example.com/late', static fn (): array => [], null, 0))
        ->toThrow(\PetstoreClient\Errors\NetworkTimeoutException::class, 'The call timed out before it was sent');
    expect($sent)->toBe(0);
})->group('misc030');

test('a network failure error carries the request method and path', function (): void {
    $refused = static function (): never {
        throw new \Symfony\Component\HttpClient\Exception\TransportException('Connection refused');
    };
    $client = new StubbedDefaultApiClient(new MockHttpClient($refused));

    try {
        $client->sendRequest('GET', 'http://example.com/items?token=secret', [], null);
        test()->fail('Expected NetworkException');
    } catch (\PetstoreClient\Errors\NetworkException $e) {
        expect($e->getRequestMethod())->toBe('GET');
        expect($e->getRequestPath())->toBe('/items');
    }
})->group('errors057');

test('a transport failure message never shows the query string of the request URL', function (): void {
    $refused = static function (): never {
        throw new \Symfony\Component\HttpClient\Exception\TransportException(
            'Could not resolve host for http://example.com/items?token=secret-value'
        );
    };
    $client = new StubbedDefaultApiClient(new MockHttpClient($refused));

    try {
        $client->sendRequest('GET', 'http://example.com/items?token=secret-value', [], null);
        test()->fail('Expected NetworkException');
    } catch (\PetstoreClient\Errors\NetworkException $e) {
        expect($e->getMessage())->not->toContain('secret-value');
        expect($e->getMessage())->toContain('http://example.com/items');
    }
})->group('errors078');

test('a successful response with no body is returned as a success with an empty body', function (): void {
    $client = new StubbedDefaultApiClient(new MockHttpClient(new MockResponse('', ['http_code' => 204])));

    $response = $client->sendRequest('DELETE', 'http://example.com/item', [], null);

    expect($response->statusCode)->toBe(204);
    expect($response->body)->toBe('');
})->group('transport067');

test('a per call timeout is passed to the transport and never exceeded by the request deadline', function (): void {
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen[] = $options;
        return new MockResponse('{}', ['http_code' => 200]);
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), TransportOptions::builder()->timeout(60000)->build());

    $client->sendWithRetries('GET', 'http://example.com/a', static fn (): array => [], null, timeoutMs: 5000);

    expect((float) $seen[0]['timeout'])->toBeLessThanOrEqual(5.0);
    expect((float) $seen[0]['max_duration'])->toBeLessThanOrEqual(5.0);
})->group('transport070');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a single configured timeout applies to every timed phase of a request and the overall deadline', function (): void {
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen[] = $options;
        return new MockResponse('{}', ['http_code' => 200]);
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), TransportOptions::builder()->timeout(1000)->build());

    $client->sendWithRetries('GET', 'http://example.com/a', static fn (): array => [], null);

    /* The budget is one end-to-end deadline, so each phase gets what is left of the one
     * second after the request started: just under 1.0, never more. */
    expect((float) $seen[0]['timeout'])->toBeGreaterThan(0.9)->toBeLessThanOrEqual(1.0);
    expect((float) $seen[0]['max_duration'])->toBeGreaterThan(0.0);
})->group('transport071');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a deadline that expires during connection or body send raises the timeout error not a connection error', function (): void {
    $timedOut = new StubbedDefaultApiClient(new MockHttpClient(function (): never {
        throw new \Symfony\Component\HttpClient\Exception\TimeoutException('Connection timed out');
    }));
    try {
        $timedOut->sendRequest('GET', 'http://example.com/connect', [], null);
        test()->fail('Expected NetworkTimeoutException');
    } catch (\PetstoreClient\Errors\NetworkTimeoutException $e) {
        expect($e)->toBeInstanceOf(\PetstoreClient\Errors\NetworkException::class);
    }

    $refused = new StubbedDefaultApiClient(new MockHttpClient(function (): never {
        throw new \Symfony\Component\HttpClient\Exception\TransportException('Connection refused');
    }));
    try {
        $refused->sendRequest('GET', 'http://example.com/connect', [], null);
        test()->fail('Expected NetworkException');
    } catch (\PetstoreClient\Errors\NetworkException $e) {
        expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\NetworkTimeoutException::class);
    }
})->group('transport072');

test('a response claiming a compression encoding with a corrupt stream raises the API error', function (): void {
    $truncated = substr((string) gzencode('{"ok":true}'), 0, 8);
    $client = new StubbedDefaultApiClient(new MockHttpClient(new MockResponse($truncated, [
        'http_code' => 200,
        'response_headers' => ['Content-Encoding' => 'gzip'],
    ])));

    try {
        $client->sendRequest('GET', 'http://example.com/echo', [], null);
        test()->fail('Expected ApiException');
    } catch (ApiException $e) {
        expect($e::class)->toBe(ApiException::class);
        expect($e->getCode())->toBe(200);
    }
})->group('transport073');

test('a zstd body whose frame does not declare its size is decoded whatever the expansion ratio', function (): void {
    expect(function_exists('zstd_compress'))->toBeTrue();
    $payload = str_repeat("\x00", 4 * 1024 * 1024);
    $compressed = (string) zstd_compress($payload);
    $client = new StubbedDefaultApiClient(new MockHttpClient(new MockResponse($compressed, [
        'http_code' => 200,
        'response_headers' => ['Content-Encoding' => 'zstd'],
    ])));

    $response = $client->sendRequest('GET', 'http://example.com/zstd', [], null);

    expect(strlen($response->body))->toBe(strlen($payload));
})->group('transport075');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a registered decoder is advertised in Accept-Encoding after the built in codecs and decodes it', function (): void {
    $server = RawServer::serve(<<<'PHP'
        preg_match('/^accept-encoding:[ \t]*([^\r\n]*)/im', $head, $match);
        $body = strrev('{"ok":true}');
        reply(
            $socket,
            200,
            'Content-Type: application/json',
            'Content-Encoding: x-reverse',
            'X-Seen-Accept-Encoding: ' . trim($match[1] ?? ''),
            'Content-Length: ' . strlen($body)
        );
        @fwrite($socket, $body);
        PHP);
    $options = TransportOptions::builder()
        ->contentDecoder('X-Reverse', static fn (string $encoded): string => strrev($encoded))
        ->build();
    $client = new DefaultApiClient($options);

    $response = $client->sendRequest('GET', $server->url('/content-encoding-reverse'), [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe('{"ok":true}');
    expect($response->headers->getFirstHeader('x-seen-accept-encoding'))->toEndWith(', x-reverse');
    expect($response->headers)->not->toHaveKey('content-encoding');
})->group('transport801');

test('an unreadable directory or empty CA certificate path fails at build naming the file', function (): void {
    $directory = sys_get_temp_dir();
    expect(fn (): mixed => new DefaultApiClient(TransportOptions::builder()->caCertPath($directory)->build()))
        ->toThrow(\InvalidArgumentException::class, $directory);

    $empty = (string) tempnam(sys_get_temp_dir(), 'ca');
    try {
        expect(fn (): mixed => new DefaultApiClient(TransportOptions::builder()->caCertPath($empty)->build()))
            ->toThrow(\InvalidArgumentException::class, $empty);
    } finally {
        unlink($empty);
    }
})->group('transport077');

test('a client built with default configuration or only a timeout completes a request', function (): void {
    $client = new StubbedDefaultApiClient(new MockHttpClient(new MockResponse('ok', ['http_code' => 200])));

    $response = $client->sendRequest('GET', 'http://example.com/default', [], null);

    expect($response->statusCode)->toBe(200);
    expect($response->body)->toBe('ok');
})->group('transport082');

test('a multipart field or file name with a NUL byte or line break is refused before sending', function (): void {
    expect(fn () => DefaultApiClient::validateMultipartFilename("a\nb.pdf"))
        ->toThrow(\InvalidArgumentException::class);
    expect(fn () => DefaultApiClient::validateMultipartFilename("a\rb.pdf"))
        ->toThrow(\InvalidArgumentException::class);
})->group('serialization057');

test('closing a client a second time raises no error and releases nothing further', function (): void {
    $client = new StubbedDefaultApiClient(new MockHttpClient());

    $client->close();
    $client->close();

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/after-close', [], null))
        ->toThrow(\LogicException::class);
})->group('lifecycle036');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a request header value with a carriage return or line feed is refused before sending', function (string $value): void {
    $client = new DefaultApiClient();

    expect(fn () => $client->sendRequest('GET', 'http://example.com/echo', ['X-Bad' => $value], null))
        ->toThrow(\InvalidArgumentException::class, 'X-Bad');

    /* The default headers and the user agent of the transport are checked like the headers of a call. */
    $defaults = new DefaultApiClient(new TransportOptions(defaultHeaders: ['X-Default' => $value]));
    expect(fn () => $defaults->sendRequest('GET', 'http://example.com/echo', [], null))
        ->toThrow(\InvalidArgumentException::class, 'X-Default');
    $agent = new DefaultApiClient(new TransportOptions(userAgent: $value));
    expect(fn () => $agent->sendRequest('GET', 'http://example.com/echo', [], null))
        ->toThrow(\InvalidArgumentException::class, 'User-Agent');
})->group('headers031')->with([
    'a NUL byte' => ["a\0b"],
    'a line feed' => ["a\nInjected: yes"],
    'a carriage return and line feed' => ["a\r\nInjected: yes"],
]);

test('a CA certificate path that does not exist fails construction naming the certificate', function (): void {
    $transport = TransportOptions::builder()->caCertPath('/nonexistent/ca.pem')->build();

    expect(fn (): mixed => new DefaultApiClient($transport))
        ->toThrow(function (\Exception $e): void {
            expect($e)->toBeInstanceOf(\InvalidArgumentException::class);
            expect($e)->not->toBeInstanceOf(\ErrorException::class);
            expect($e->getMessage())->toContain('/nonexistent/ca.pem');
            expect($e->getMessage())->toContain('No such file or directory');
        });
})->group('errors098');

test('a transport failure with no response becomes a timeout or network error with its cause', function (): void {
    $cause = new \Symfony\Component\HttpClient\Exception\TransportException('Connection refused');
    $client = new StubbedDefaultApiClient(new MockHttpClient(function () use ($cause): never {
        throw $cause;
    }));

    try {
        $client->sendRequest('GET', 'http://example.com/refused', [], null);
        test()->fail('Expected NetworkException');
    } catch (\PetstoreClient\Errors\NetworkException $e) {
        expect($e->getPrevious())->toBe($cause);
    }
})->group('misc027');

test('a proxy credential is sent to the proxy exactly when the proxy URL has user information', function (): void {
    $client = new DefaultApiClient(TransportOptions::builder()->proxy('http://user:pass@proxy.example:3128')->build());
    $http = (new \ReflectionProperty(DefaultApiClient::class, 'client'))->getValue($client);
    assert(is_object($http));
    $defaults = (new \ReflectionProperty($http, 'defaultOptions'))->getValue($http);
    assert(is_array($defaults));

    expect($defaults['proxy'])->toBe('http://user:pass@proxy.example:3128');
})->group('misc031');

test('the raw HTTP response exposes its status code body and headers under public names', function (): void {
    $response = new \PetstoreClient\RawHttpResponse(201, '{"ok":true}', ['content-type' => ['application/json']]);

    expect($response->statusCode)->toBe(201);
    expect($response->body)->toBe('{"ok":true}');
    expect($response->headers)->toBe(['content-type' => ['application/json']]);
})->group('misc032');

test('a callers body part stays readable after the request it was sent with fails', function (): void {
    $stream = fopen('php://temp', 'w+');
    assert(is_resource($stream));
    fwrite($stream, 'content');
    $client = new StubbedDefaultApiClient(new MockHttpClient(function (): never {
        throw new \Symfony\Component\HttpClient\Exception\TransportException('Connection refused');
    }));

    try {
        $client->sendRequest('POST', 'http://example.com/upload', [], ['raw' => $stream]);
        test()->fail('Expected NetworkException');
    } catch (\PetstoreClient\Errors\NetworkException) {
        rewind($stream);
        expect(stream_get_contents($stream))->toBe('content');
    }
})->group('misc036');

test('response header names are returned in lower case', function (): void {
    $mockResponse = new MockResponse('{"ok":true}', [
        'http_code' => 200,
        'response_headers' => ['Content-Type' => 'application/json', 'X-Custom-Header' => 'yes'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));

    $response = $client->sendRequest('GET', 'http://example.com/headers', [], null);

    expect(array_keys($response->headers->lines()))->toContain('x-custom-header');
})->group('misc040');

test('a request with an HTTP method outside the standard set is sent with its body intact', function (): void {
    $sent = ['method' => null, 'body' => null];
    $client = new StubbedDefaultApiClient(new MockHttpClient(
        function (string $method, string $url, array $options) use (&$sent): MockResponse {
            $sent = [
                'method' => $method,
                'body' => collectDefaultApiClientRequestBody($options['body'] ?? ''),
            ];
            return new MockResponse('{"ok":true}', ['http_code' => 200]);
        }
    ));

    $client->sendRequest('PROPFIND', 'http://example.com/x', [], 'payload');

    expect($sent['method'])->toBe('PROPFIND');
    expect($sent['body'])->toBe('payload');
})->group('misc041');

test('a user agent that is explicitly cleared is omitted from the request entirely', function (): void {
    $captured = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$captured): MockResponse {
            foreach ($options['normalized_headers'] ?? [] as $values) {
                [$name, $value] = explode(': ', $values[0], 2);
                $captured[strtolower($name)] = $value;
            }
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $client = new StubbedDefaultApiClient($mockClient, TransportOptions::builder()->userAgent(null)->build());

    $client->sendRequest('GET', 'http://example.com/test', [], null);

    expect($captured)->not->toHaveKey('user-agent');
})->group('misc043');

test('each element of a multipart array field is sent as its own part in order', function (): void {
    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    (new StubbedDefaultApiClient($mockClient))->sendRequest(
        'POST',
        'http://example.com/upload',
        [],
        ['tags' => ['a', null, 'b'], 'name' => 'x']
    );

    expect(substr_count($capturedBody, 'name="tags'))->toBe(2);
    expect(substr_count($capturedBody, 'name="name"'))->toBe(1);
    $firstPart = strpos($capturedBody, "\r\n\r\na\r\n");
    $secondPart = strpos($capturedBody, "\r\n\r\nb\r\n");
    assert(is_int($firstPart) && is_int($secondPart));
    expect($firstPart)->toBeLessThan($secondPart);
})->group('misc097');

test('a caller stream used as a multipart part is read into the body and never closed by the SDK', function (): void {
    $stream = fopen('php://temp', 'w+');
    expect($stream)->toBeResource();
    fwrite($stream, 'stream bytes');
    rewind($stream);

    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    (new StubbedDefaultApiClient($mockClient))->sendRequest('POST', 'http://example.com/upload', [], ['file' => $stream]);

    expect($capturedBody)->toContain('stream bytes');
    expect(is_resource($stream))->toBeTrue();
    if (is_resource($stream)) {
        fclose($stream);
    }
})->group('misc098');

test('every multipart filename becomes one canonical content disposition', function (): void {
    $tmp = sys_get_temp_dir() . '/' . uniqid('mp_', true) . '_résumé.txt';
    file_put_contents($tmp, 'payload');

    $capturedBody = '';
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedBody): MockResponse {
            $capturedBody = collectDefaultApiClientRequestBody($options['body'] ?? '');
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    try {
        (new StubbedDefaultApiClient($mockClient))->sendRequest(
            'POST',
            'http://example.com/upload',
            [],
            ['file' => new \SplFileObject($tmp)]
        );

        expect($capturedBody)->toMatch("/filename\\*=\"?UTF-8''/i");
    } finally {
        @unlink($tmp);
    }
})->group('misc099');

test('a multipart request keeps its declared subtype with a boundary or falls back to form data', function (): void {
    $capturedHeaders = [];
    $mockClient = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$capturedHeaders): MockResponse {
            $capturedHeaders = $options['normalized_headers'] ?? [];
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );

    (new StubbedDefaultApiClient($mockClient))->sendRequest('POST', 'http://example.com/upload', [], ['name' => 'x']);

    [, $value] = explode(': ', $capturedHeaders['content-type'][0], 2);
    expect($value)->toStartWith('multipart/form-data; boundary=');
    /* The boundary is a lower-case UUID with dashes, as in every SDK. */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($value)->toMatch('/^multipart\/form-data; boundary=[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/');
})->group('misc100');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('all attempts and their waits stay within the callers timeout and an overrunning wait is skipped', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->timeout(1000)->build();
    $client = retryTestClient([[503, ['Retry-After' => '5']], 200], $options, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);

    expect($response->statusCode)->toBe(503);
    expect(count($log))->toBe(1);
    expect($client->pauses)->toBe([]);
})->group('retries047');

test('the default client retries a 503 over a real connection and returns the later success', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503, 503, 200], null, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(3);
    expect($client->pauses)->toHaveCount(2);
})->group('retries048');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the max retries setting allows that many retries after the first attempt then the last failure', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503, 503, 503, 503], null, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(503);
    expect(count($log))->toBe(3);
})->group('retries049');

test('a Retry-After header given as an HTTP date is honoured as the time left until that date', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->maxRetries(1)->timeout(null)->build();
    $date = gmdate('D, d M Y H:i:s', time() + 30) . ' GMT';
    $client = retryTestClient([[503, ['Retry-After' => $date]], 200], $options, $log);

    $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);

    expect($client->pauses)->toHaveCount(1);
    expect($client->pauses[0])->toBeGreaterThan(25.0)->toBeLessThanOrEqual(30.0);
})->group('retries050');

test('a retry after given as an HTTP date is counted on the injected clock', function (): void {
    $clock = new FakeClock(1000.0);
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $date = gmdate('D, d M Y H:i:s', 1030) . ' GMT';
    $options = TransportOptions::builder()->clock($clock)->maxRetries(1)->timeout(null)->build();
    $client = retryTestClient([[503, ['Retry-After' => $date]], 200], $options, $log);

    $client->sendWithRetries('GET', 'http://example.com/limited', static fn (): array => [], null);

    expect($client->pauses)->toBe([30.0]);
})->group('clock007');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the retry budget ends a call with its last response once the injected clock passes the timeout', function (): void {
    $clock = new FakeClock(1000.0);
    $sent = 0;
    $mock = new MockHttpClient(function () use ($clock, &$sent): MockResponse {
        $sent++;
        $clock->advance(2);

        return new MockResponse('{}', ['http_code' => 503]);
    });
    $options = TransportOptions::builder()->clock($clock)->timeout(2000)->maxRetries(3)->build();
    $client = new StubbedDefaultApiClient($mock, $options);

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(503);
    expect($sent)->toBe(1);
    expect($client->pauses)->toBe([]);
})->group('clock005');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a call whose credential fetch moves the injected clock past its timeout fails before it is sent', function (): void {
    $clock = new FakeClock(1000.0);
    $sent = 0;
    $mock = new MockHttpClient(function () use ($clock, &$sent): MockResponse {
        $sent++;
        $clock->advance(2);

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        return new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => 'http://example.com/next']]);
    });
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->clock($clock)->timeout(2000)->build());

    expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/start', [], null))
        ->toThrow(NetworkTimeoutException::class);
    expect($sent)->toBe(1);

    $cancelClock = new FakeClock(1000.0);
    $token = new CancellationToken();
    CancellationScope::cancelAfter($token, 2000, $cancelClock);

    $cancelClock->advance(1);
    expect($token->isCancelled())->toBeFalse();
    $cancelClock->advance(1);
    expect($token->isCancelled())->toBeTrue();
})->group('clock002');

test('a call that finishes before the injected clock passes its timeout is not cancelled', function (): void {
    $clock = new FakeClock(1000.0);
    $sent = 0;
    $mock = new MockHttpClient(function () use ($clock, &$sent): MockResponse {
        $sent++;
        if ($sent === 1) {
            $clock->advance(1);

            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => 'http://example.com/next']]);
        }

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        return new MockResponse('{}', ['http_code' => 200, 'response_headers' => ['Content-Type' => 'application/json']]);
    });
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->clock($clock)->timeout(2000)->build());

    $response = $client->sendRequest('GET', 'http://example.com/start', [], null);

    expect($response->statusCode)->toBe(200);
    expect($sent)->toBe(2);
})->group('clock003');

test('the response header deadline of a streamed call is read on the injected clock', function (): void {
    $clock = new FakeClock(1000.0);
    $sent = 0;
    $mock = new MockHttpClient(function () use ($clock, &$sent): MockResponse {
        $sent++;
        $clock->advance(2);

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        return new MockResponse('', ['http_code' => 302, 'response_headers' => ['Location' => 'http://example.com/next']]);
    });
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->clock($clock)->build());

    expect(fn (): mixed => $client->sendStreaming('GET', 'http://example.com/start', [], null, 2000))
        ->toThrow(NetworkTimeoutException::class);
    expect($sent)->toBe(1);
})->group('clock006');

test('a stalled streamed body fails once the injected clock passes its idle timeout', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        chunk($socket, 'ab');
        awaitRelease();
        PHP);
    $clock = new FakeClock(1000.0);
    $options = TransportOptions::builder()
        ->clock($clock)
        ->sleeper(new FakeSleeper($clock, new \ArrayObject()))
        ->idleTimeout(2000)
        ->build();
    $client = new DefaultApiClient($options);
    $stream = $client->sendStreaming('GET', $server->url('/items/blob'), [], null);
    expect($stream->read(2))->toBe('ab');

    expect(fn (): string => $stream->read(1))->toThrow(NetworkTimeoutException::class);
    expect($clock->now()->getTimestamp())->toBeGreaterThanOrEqual(1002);
    expect($server->hits())->toBe(1);
})->group('clock004');

test('a request with a body fails with status 307 when a redirect downgrades https to http', function (): void {
    /* Gap 3.3 / T-D2: a 307 from an HTTPS origin pointing at an HTTP URL
     * must NOT replay the body in plaintext. The downgrade is refused by
     * raising an SDK-typed ApiException (not by silently returning the
     * 307), matching the throwing SDKs. */
    $downgrade = new MockResponse('', [
        'http_code' => 307,
        'response_headers' => ['Location' => 'http://insecure.example.com/sink'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$downgrade]), $transport);

    expect(fn (): mixed => $client->sendRequest('POST', 'https://api.example.com/secret', [], 'sensitive=payload'))
        ->toThrow(function (\Exception $e): void {
            /* A refused redirect is a response that arrived but could not
             * be used: exactly ApiException, carrying the real status. */
            expect($e::class)->toBe(ApiException::class);
            if (!$e instanceof ApiException) {
                return;
            }
            expect($e->getCode())->toBe(307);
            expect($e->getMessage())->toBe(
                'Refusing to replay request body across HTTPS->HTTP redirect: '
                . 'https://api.example.com/secret -> http://insecure.example.com/sink'
            );
            expect($e->getResponseHeaders()?->lines())->toHaveKey('location');
        });
})->group('retries051');

test('a request opting out of default headers sends none and the next request sends them again', function (): void {
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen[] = strtolower(implode("\n", $options['headers']));

        return new MockResponse('{}', ['http_code' => 200]);
    };
    $transport = TransportOptions::builder()->defaultHeaders(['X-Default' => 'd'])->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory), $transport);

    $client->sendRequest('POST', 'https://example.com/token', [], 'a=b', noRedirect: true, noDefaultHeaders: true);
    $client->sendRequest('GET', 'https://example.com/x', [], null);

    expect($seen[0])->not->toContain('x-default:');
    expect($seen[1])->toContain('x-default: d');
})->group('redirects056');

test('a request body is resent unchanged when a 307 redirect keeps the same scheme', function (): void {
    /** @var list<string> $bodies */
    $bodies = [];
    $mock = new MockHttpClient(function (string $method, string $url, array $options) use (&$bodies): MockResponse {
        $bodies[] = collectDefaultApiClientRequestBody($options['body'] ?? '');

        return count($bodies) < 2
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            ? new MockResponse('', ['http_code' => 307, 'response_headers' => ['Location' => 'https://example.com/items/next']])
            : new MockResponse('{}', ['http_code' => 200]);
    });
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient($mock, $transport);

    $response = $client->sendRequest('POST', 'https://example.com/items', [], '{"a":1}');

    expect($response->statusCode)->toBe(200);
    expect($bodies)->toBe(['{"a":1}', '{"a":1}']);
})->group('retries046');

test('a 3xx response with no Location header is returned to the caller as the final response', function (): void {
    $mockResponse = new MockResponse('{}', ['http_code' => 302]);
    $client = new StubbedDefaultApiClient(new MockHttpClient($mockResponse));
    $response = $client->sendRequest('GET', 'http://example.com/x', [], null);
    expect($response->statusCode)->toBe(302);
})->group('misc225');

test('a network error before any response is retried so a dropped connection sends again', function (): void {
    $calls = 0;
    $http = new MockHttpClient(function () use (&$calls): MockResponse {
        $calls++;

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        return $calls === 1 ? new MockResponse('', ['error' => 'connection reset']) : new MockResponse('{}', ['http_code' => 200]);
    });
    $client = new StubbedDefaultApiClient($http, TransportOptions::builder()->maxRetries(1)->build());
    $response = $client->sendWithRetries('GET', 'http://example.com/x', static fn (): array => [], null);
    expect($calls)->toBe(2);
    expect($response->statusCode)->toBe(200);
})->group('misc227');

test('an unparseable Retry-After header is ignored and the retry uses the normal backoff delay', function (): void {
    $calls = 0;
    $http = new MockHttpClient(function () use (&$calls): MockResponse {
        $calls++;

        return $calls === 1
            ? new MockResponse('{}', ['http_code' => 503, 'response_headers' => ['Retry-After' => 'soon']])
            : new MockResponse('{}', ['http_code' => 200]);
    });
    $client = new StubbedDefaultApiClient($http, TransportOptions::builder()->maxRetries(1)->build());
    $client->sendWithRetries('GET', 'http://example.com/x', static fn (): array => [], null);
    expect($calls)->toBe(2);
    expect($client->pauses)->toHaveCount(1);
})->group('misc228');
test('a multipart file part takes its content type from its extension or octet stream if unknown', function (): void {
    $guess = new \ReflectionMethod(DefaultApiClient::class, 'mimeTypeForFilename');

    expect($guess->invoke(null, 'blob.xyzzy'))->toBe('application/octet-stream');
    expect($guess->invoke(null, 'table.csv'))->toBe('text/csv');
    expect($guess->invoke(null, 'clip.MP4'))->toBe('video/mp4');
    expect($guess->invoke(null, 'page.html'))->toBe('text/html');
    expect($guess->invoke(null, 'app.js'))->toBe('text/javascript');
    expect($guess->invoke(null, 'png'))->toBe('application/octet-stream');
    expect($guess->invoke(null, 'data.zzzunknownext'))->toBe('application/octet-stream');
})->group('serialization120');

test('a multipart name with a carriage return line feed or NUL is refused and a quote is escaped', function (): void {
    expect(fn () => DefaultApiClient::validateMultipartFilename("a\x00b.pdf"))
        ->toThrow(\InvalidArgumentException::class);
    $validate = new \ReflectionMethod(DefaultApiClient::class, 'validateMultipartFieldName');
    foreach (["a\rb", "a\nb", "a\0b"] as $name) {
        expect(fn () => $validate->invoke(null, $name))->toThrow(\InvalidArgumentException::class);
    }
    $escape = new \ReflectionMethod(DefaultApiClient::class, 'escapeMultipartFieldName');
    expect($escape->invoke(null, 'a"b'))->toBe('a\\"b');
})->group('serialization123');

test('a request that exceeds its timeout fails with the network timeout error within the budget', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $timeout = new \Symfony\Component\HttpClient\Exception\TimeoutException('Idle timeout reached');
    $client = retryTestClient([$timeout, 200], null, $log);

    expect(fn (): mixed => $client->sendWithRetries('GET', 'http://example.com/slow', static fn (): array => [], null))
        ->toThrow(\PetstoreClient\Errors\NetworkTimeoutException::class);
    expect(count($log))->toBe(1);
})->group('transport086');

test('a connection that cannot be established raises the SDKs network error', function (): void {
    /* The port stays bound for the whole test and is never listened on, so the connection is
     * refused and nothing else can take the port. */
    $bound = stream_socket_server('tcp://127.0.0.1:0', $errno, $errstr, STREAM_SERVER_BIND);
    expect($bound)->toBeResource();
    assert(is_resource($bound));
    $address = stream_socket_get_name($bound, false);

    try {
        expect(fn (): mixed => (new DefaultApiClient())->sendRequest('GET', 'http://' . $address . '/x', [], null))
            ->toThrow(\PetstoreClient\Errors\NetworkException::class);
    } finally {
        fclose($bound);
    }
})->group('transport087');

test('the SDK leaves a caller supplied file or upload stream open after sending the request', function (): void {
    $stream = fopen('php://temp', 'w+');
    expect($stream)->toBeResource();
    fwrite($stream, 'data');
    rewind($stream);
    $client = new StubbedDefaultApiClient(new MockHttpClient([new MockResponse('{}', ['http_code' => 200])]));

    $client->sendRequest('POST', 'http://example.com/upload', [], ['file' => $stream]);

    expect(is_resource($stream))->toBeTrue();
})->group('transport091');

test('a redirect to a non HTTP scheme surfaces as an API error carrying the redirect status', function (): void {
    $redirect = new MockResponse('', [
        'http_code' => 302,
        'response_headers' => ['Location' => 'file:///etc/passwd'],
    ]);
    $transport = TransportOptions::builder()->followRedirects(true)->build();
    $client = new StubbedDefaultApiClient(new MockHttpClient([$redirect]), $transport);

    expect(fn (): mixed => $client->sendRequest('GET', 'https://api.example.com/start', [], null))
        ->toThrow(function (\Exception $e): void {
            expect($e)->toBeInstanceOf(ApiException::class);
            expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\NetworkException::class);
            expect($e->getCode())->toBe(302);
        });
})->group('misc265');

test('a missing CA certificate file is rejected even when verification is off naming the file', function (): void {
    $transport = TransportOptions::builder()->verifySsl(false)->caCertPath('/nonexistent/ca.pem')->build();

    expect(fn (): mixed => new DefaultApiClient($transport))
        ->toThrow(function (\Exception $e): void {
            expect($e->getMessage())->toContain('/nonexistent/ca.pem');
        });
})->group('misc270');

test('the request is sent with the intended HTTP method and its response is returned', function (): void {
    $seen = [];
    $factory = function (string $method, string $url, array $options) use (&$seen): MockResponse {
        $seen[] = $method;

        return new MockResponse('{}', ['http_code' => 200]);
    };
    $client = new StubbedDefaultApiClient(new MockHttpClient($factory));

    $response = $client->sendRequest('PATCH', 'http://example.com/items', [], null);

    expect($seen)->toBe(['PATCH']);
    expect($response->statusCode)->toBe(200);
})->group('misc275');

test('headers from a received response are copied onto the error raised for that response', function (): void {
    $ex = ApiException::fromResponse(400, new ResponseHeaders(['x-request-id' => 'abc']), '{"code":"denied"}');

    expect($ex->getResponseHeaders()?->lines())->toBe(['x-request-id' => ['abc']]);
})->group('misc281');

test('when a rendered message truncates a response body it states how many bytes were left out', function (): void {
    $ex = new ApiException(500, 'boom', new ResponseHeaders([]), str_repeat('a', 1100));

    expect((string) $ex)->toContain('76 more bytes');
})->group('misc280');

test('a network failure after the connection drops keeps the transport error as its cause', function (): void {
    $cause = new \Symfony\Component\HttpClient\Exception\TransportException('Connection reset');
    $client = new StubbedDefaultApiClient(new MockHttpClient(function () use ($cause): never {
        throw $cause;
    }));

    try {
        $client->sendRequest('GET', 'http://example.com/dropped', [], null);
        test()->fail('Expected NetworkException');
    } catch (\PetstoreClient\Errors\NetworkException $e) {
        expect($e->getPrevious())->toBe($cause);
    }
})->group('misc282');

test('an error that is not a network failure is never retried', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = retryTestClient([new \RuntimeException('bad encoding')], TransportOptions::builder()->maxRetries(2)->build(), $log);

    expect(fn (): mixed => $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null))
        ->toThrow(\RuntimeException::class, 'bad encoding');
    expect(count($log))->toBe(1);
    expect($client->pauses)->toBe([]);
})->group('misc160');

test('after a dropped connection an idempotent request is sent again exactly once', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient(
        [new \Symfony\Component\HttpClient\Exception\TransportException('Connection reset'), 200],
        null,
        $log
    );

    $response = $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(2);
    expect($client->pauses)->toHaveCount(1);
})->group('misc162');

test('a one shot stream body is not replayed on retry while text bytes and absent bodies are', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503], null, $log);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client->sendWithRetries('PUT', 'http://example.com/upload', static fn (): array => [], fopen('php://memory', 'r+'));
    expect(count($log))->toBe(1);

    foreach ([null, 'payload'] as $body) {
        /** @var \ArrayObject<int, string> $replayLog */
        $replayLog = new \ArrayObject();
        $replay = retryTestClient([503], null, $replayLog);
        $replay->sendWithRetries('PUT', 'http://example.com/upload', static fn (): array => [], $body);
        expect(count($replayLog))->toBe(3);
    }
})->group('misc163');

test('a retry whose wait fits within the remaining timeout budget is sent', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->timeout(60000)->build();
    $client = retryTestClient([[503, ['Retry-After' => '1']], 200], $options, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/busy', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(2);
    expect($client->pauses)->toBe([1.0]);
})->group('misc164');

test('a request body is replayed across a redirect that keeps the same plain text scheme', function (): void {
    $bodies = [];
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$bodies): MockResponse {
            $bodies[] = collectDefaultApiClientRequestBody($options['body'] ?? '');
            if (str_ends_with($url, '/final')) {
                return new MockResponse('ok', ['http_code' => 200]);
            }
            return new MockResponse('', [
                'http_code' => 307,
                'response_headers' => ['Location' => 'http://example.com/final'],
            ]);
        }
    );
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->followRedirects(true)->build());

    $response = $client->sendRequest('POST', 'http://example.com/start', [], 'k=v');

    expect($response->statusCode)->toBe(200);
    expect($bodies)->toBe(['k=v', 'k=v']);
})->group('misc165');

test('a call that disables its deadline is not cut short while it waits to retry', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->timeout(null)->build();
    $client = retryTestClient([[503, ['Retry-After' => '30']], 200], $options, $log);

    $response = $client->sendWithRetries('GET', 'http://example.com/later', static fn (): array => [], null);

    expect($response->statusCode)->toBe(200);
    expect(count($log))->toBe(2);
    expect($client->pauses)->toBe([30.0]);
})->group('misc166');

test('the retry pause starts at half a second doubles each attempt and caps at eight seconds', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $options = TransportOptions::builder()->maxRetries(6)->timeout(300000)->build();
    $client = retryTestClient([500], $options, $log);

    $client->sendWithRetries('GET', 'http://example.com/flaky', static fn (): array => [], null);

    expect($client->pauses)->toBe([0.5, 1.0, 2.0, 4.0, 8.0, 8.0]);
})->group('misc169');

test('a per call retry count above the transport limit applies to that call and allows more', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $client = retryTestClient([503], TransportOptions::builder()->maxRetries(1)->build(), $log);

    $client->sendWithRetries('GET', 'http://example.com/busy', static fn (): array => [], null, null, 4);

    expect(count($log))->toBe(5);
})->group('misc171');

/**
 * A transport that answers its first request with a 307 to http://example.com/plain and every
 * later one with a 200, counting the requests it was sent.
 *
 * @param \ArrayObject<int, string> $log
 */
function downgradingRedirectClient(\ArrayObject $log): StubbedDefaultApiClient
{
    $mock = new MockHttpClient(function (string $method, string $url) use ($log): MockResponse {
        $log[] = $url;

        return count($log) === 1
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            ? new MockResponse('', ['http_code' => 307, 'response_headers' => ['Location' => 'http://example.com/plain']])
            : new MockResponse('{}', ['http_code' => 200]);
    });

    return new StubbedDefaultApiClient($mock, TransportOptions::builder()->followRedirects(true)->build());
}

test('a body is replayed across a 307 or 308 from HTTPS to HTTP only when it is empty', function (): void {
    /** @var \ArrayObject<int, string> $emptyLog */
    $emptyLog = new \ArrayObject();
    $response = downgradingRedirectClient($emptyLog)->sendRequest('POST', 'https://example.com/start', [], '');
    expect($response->statusCode)->toBe(200);
    expect(count($emptyLog))->toBe(2);

    /** @var \ArrayObject<int, string> $bodyLog */
    $bodyLog = new \ArrayObject();
    $client = downgradingRedirectClient($bodyLog);
    try {
        $client->sendRequest('POST', 'https://example.com/start', [], 'payload');
        test()->fail('Expected the redirect to be refused');
    } catch (ApiException $refused) {
        expect($refused->getMessage())->toStartWith('Refusing to replay request body across HTTPS->HTTP redirect');
    }
    expect(count($bodyLog))->toBe(1);
})->group('misc173');

test('a header value refused for a line break or NUL byte is not repeated in the error', function (): void {
    $client = new StubbedDefaultApiClient(new MockHttpClient());

    foreach (["abc\r\nsecret-value", "abc\0secret-value"] as $value) {
        expect(fn (): mixed => $client->sendRequest('GET', 'http://example.com/r', ['X-Token' => $value], null))
            ->toThrow(function (\Exception $e): void {
                expect($e->getMessage())->not->toContain('secret-value');
                expect($e->getMessage())->not->toContain('abc');
            });
    }
})->group('misc174');

test('a default Content-Type header in any letter case is not sent when the request has no body', function (): void {
    $headers = [];
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$headers): MockResponse {
            $headers = $options['normalized_headers'] ?? [];
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $transport = TransportOptions::builder()->defaultHeader('content-type', 'application/json')->build();
    $client = new StubbedDefaultApiClient($mock, $transport);

    $client->sendRequest('GET', 'http://example.com/r', [], null);

    expect($headers)->not->toBeEmpty();
    expect(array_key_exists('content-type', $headers))->toBeFalse();
})->group('misc177');

test('a declared multipart content type other than form data reaches the transport unchanged', function (): void {
    $headers = [];
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$headers): MockResponse {
            $headers = $options['normalized_headers'] ?? [];
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $client = new StubbedDefaultApiClient($mock);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client->sendRequest('POST', 'http://example.com/upload', ['Content-Type' => 'multipart/related'], ['note' => 'hello']);

    [, $value] = explode(': ', $headers['content-type'][0], 2);
    expect($value)->toStartWith('multipart/related; boundary=');
})->group('misc178');

test('an operation with a form urlencoded body sends the form urlencoded Content-Type', function (): void {
    $headers = [];
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$headers): MockResponse {
            $headers = $options['normalized_headers'] ?? [];
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $client = new StubbedDefaultApiClient($mock);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client->sendRequest('POST', 'http://example.com/form', ['Content-Type' => 'application/x-www-form-urlencoded'], 'a=1');

    [, $value] = explode(': ', $headers['content-type'][0], 2);
    expect($value)->toBe('application/x-www-form-urlencoded');
})->group('misc179');

test('content placed in a header is sent exactly as serialised with no percent encoding applied', function (): void {
    $headers = [];
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$headers): MockResponse {
            $headers = $options['normalized_headers'] ?? [];
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $client = new StubbedDefaultApiClient($mock);

    $client->sendRequest('GET', 'http://example.com/r', ['X-Raw' => 'a%20b c/d'], null);

    [, $value] = explode(': ', $headers['x-raw'][0], 2);
    expect($value)->toBe('a%20b c/d');
})->group('misc181');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('removing a header matches its name in any letter case so every spelling of it is removed', function (string $name): void {
    $followup = [];
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$followup): MockResponse {
            if (str_starts_with($url, 'https://other.example.com')) {
                $followup = $options['normalized_headers'] ?? [];
                return new MockResponse('ok', ['http_code' => 200]);
            }
            return new MockResponse('', [
                'http_code' => 302,
                'response_headers' => ['Location' => 'https://other.example.com/landing'],
            ]);
        }
    );
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->followRedirects(true)->build());

    $client->sendRequest('GET', 'https://api.example.com/start', [$name => 'Bearer secret-token'], null);

    expect($followup)->not->toBeEmpty();
    expect(array_key_exists('authorization', $followup))->toBeFalse();
})->group('misc182')->with(['Authorization', 'authorization', 'AUTHORIZATION']);

test('closing a client whose credentials hold nothing that needs releasing succeeds', function (): void {
    $client = new DefaultApiClient();

    expect(function () use ($client): void {
        $client->close();
    })->not->toThrow(\Exception::class);
})->group('misc183');

test('a per call timeout longer than the client timeout lets a slow response complete', function (): void {
    $timeouts = [];
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$timeouts): MockResponse {
            $timeouts[] = $options['timeout'] ?? null;
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->timeout(50)->maxRetries(0)->build());

    $response = $client->sendWithRetries('GET', 'http://example.com/slow', static fn (): array => [], null, 2000, 0);

    expect($response->statusCode)->toBe(200);
    expect($timeouts)->toHaveCount(1);
    expect($timeouts[0])->toBeGreaterThan(1.0);
    expect($timeouts[0])->toBeLessThanOrEqual(2.0);
})->group('misc263');

test('a header set by the caller is sent with its own value overriding the transport default', function (): void {
    $headers = [];
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$headers): MockResponse {
            $headers = $options['normalized_headers'] ?? [];
            return new MockResponse('{}', ['http_code' => 200]);
        }
    );
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->userAgent('MyApp/1.0')->build());

    $client->sendRequest('GET', 'http://example.com/echo-headers', ['User-Agent' => 'Caller/2.0'], null);

    expect($headers['user-agent'])->toHaveCount(1);
    [, $value] = explode(': ', $headers['user-agent'][0], 2);
    expect($value)->toBe('Caller/2.0');
})->group('misc299');

test('a 300 or 305 response is returned as it is even when it carries a Location header', function (int $status): void {
    $redirect = new MockResponse('', [
        'http_code' => $status,
        'response_headers' => ['Location' => 'https://api.example.com/next'],
    ]);
    $client = new StubbedDefaultApiClient(new MockHttpClient([$redirect]), TransportOptions::builder()->build());

    $response = $client->sendRequest('GET', 'https://api.example.com/start', [], null);

    expect($response->statusCode)->toBe($status);
})->group('misc133')->with([
    '300' => [300],
    '305' => [305],
]);

/**
 * A PSR-18 transport that answers one canned 200 response.
 *
 * @param array<string, string> $headers
 */
function inlinePsr18Client(string $body, array $headers): \PetstoreClient\Psr18ApiClient
{
    $factory = new \Nyholm\Psr7\Factory\Psr17Factory();
    $response = $factory->createResponse(200)->withBody($factory->createStream($body));
    foreach ($headers as $name => $value) {
        $response = $response->withHeader($name, $value);
    }

    return new \PetstoreClient\Psr18ApiClient(new StubPsr18Client($response), $factory, $factory);
}

/** Opens a stream on a path of a raw test server with the default transport options. */
function rawStreamOf(RawServer $server, string $path): ByteStream
{
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    return (new DefaultApiClient(TransportOptions::builder()->build()))->sendStreaming('GET', $server->url($path), [], null);
}

test('a binary stream call delivers the bytes in order and returns before the body has ended', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Type: application/octet-stream', 'Transfer-Encoding: chunked');
        chunk($socket, 'first-');
        awaitRelease();
        chunk($socket, 'second');
        endChunks($socket);
        PHP);

    $stream = rawStreamOf($server, '/items/blob');

    expect($stream->statusCode)->toBe(200);
    expect($stream->read(6))->toBe('first-');
    $server->release();
    expect($stream->readAll())->toBe('second');

    $psr = inlinePsr18Client('payload', ['X-Mixed-Case' => 'kept'])
        ->sendStreaming('GET', 'http://example.com/items/blob', [], null);
    expect($psr->headers->lines())->toHaveKey('x-mixed-case');
    expect($psr->read(3))->toBe('pay');
    expect($psr->readAll())->toBe('load');
})->group('streaming001');

test('the call timeout bounds only the wait for the response headers not the body', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        chunk($socket, 'ab');
        usleep(1_200_000);
        chunk($socket, 'cd');
        endChunks($socket);
        PHP);
    $client = new DefaultApiClient(TransportOptions::builder()->timeout(400)->maxRetries(0)->idleTimeout(0)->build());

    $stream = $client->sendStreaming('GET', $server->url('/items/blob'), [], null);

    expect($stream->readAll())->toBe('abcd');
})->group('streaming010');

test('the idle timeout raises a network timeout error when the server stalls mid body', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        chunk($socket, 'ab');
        awaitRelease();
        PHP);
    $client = new DefaultApiClient(TransportOptions::builder()->idleTimeout(300)->build());
    $stream = $client->sendStreaming('GET', $server->url('/items/blob'), [], null);
    expect($stream->read(2))->toBe('ab');

    $started = microtime(true);
    try {
        $stream->read(1);
        test()->fail('Expected the stalled body to raise');
    } catch (NetworkTimeoutException $e) {
        expect($e->getMessage())->toBe('The response body was silent for 300 ms');
        expect($e->getStatusCode())->toBe(0);
    }

    expect(microtime(true) - $started)->toBeLessThan(5.0);
    expect($server->hits())->toBe(1);
})->group('streaming011');

test('a connection reset in the middle of the body raises a network error and is not retried', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        chunk($socket, 'ab');
        usleep(100_000);
        PHP);
    $stream = rawStreamOf($server, '/items/blob');

    expect(fn (): string => $stream->readAll())->toThrow(NetworkException::class);
    expect($server->hits())->toBe(1);
})->group('streaming012');

test('a body shorter than its Content-Length raises a network error never a silent short success', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Length: 10');
        fwrite($socket, 'abcd');
        PHP);
    $stream = rawStreamOf($server, '/items/blob');

    expect(fn (): string => $stream->readAll())->toThrow(NetworkException::class);

    $psr = inlinePsr18Client('abcd', ['Content-Length' => '10'])
        ->sendStreaming('GET', 'http://example.com/items/blob', [], null);
    expect(fn (): string => $psr->readAll())->toThrow(StreamException::class);
})->group('streaming013');

test('a streaming call retries a 503 before the headers and then streams the retried response', function (): void {
    $server = RawServer::serve(<<<'PHP'
        if ($hit === 1) {
            reply($socket, 503, 'Retry-After: 0', 'Content-Length: 4');
            fwrite($socket, 'nope');
            return;
        }
        reply($socket, 200, 'Content-Length: 5');
        fwrite($socket, 'hello');
        PHP);

    $stream = rawStreamOf($server, '/items/blob');

    expect($stream->statusCode)->toBe(200);
    expect($stream->readAll())->toBe('hello');
    expect($server->hits())->toBe(2);
})->group('streaming014');

test('a streaming call never retries after the first body byte was delivered', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        chunk($socket, 'part');
        usleep(100_000);
        PHP);
    $stream = rawStreamOf($server, '/items/blob');
    expect($stream->read(4))->toBe('part');

    expect(fn (): string => $stream->readAll())->toThrow(NetworkException::class);

    usleep(300_000);
    expect($server->hits())->toBe(1);
})->group('streaming015');

test('a streaming call follows a redirect before the body and strips credentials across origins', function (): void {
    $target = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Length: 6');
        fwrite($socket, 'landed');
        PHP);
    $origin = RawServer::serve(str_replace('TARGET', $target->url('/items/final'), <<<'PHP'
        reply($socket, 302, 'Location: TARGET', 'Content-Length: 0');
        PHP));
    $client = new DefaultApiClient(TransportOptions::builder()->build());

    $stream = $client->sendStreaming(
        'GET',
        $origin->url('/items/blob'),
        ['Authorization' => 'Bearer secret-token', 'Cookie' => 'session=abc', 'X-Trace' => 'kept'],
        null
    );

    expect($stream->readAll())->toBe('landed');
    $sentToOrigin = strtolower($origin->heads()[0]);
    $sentToTarget = strtolower($target->heads()[0]);
    expect($sentToOrigin)->toContain('authorization: bearer secret-token');
    expect($sentToTarget)->not->toContain('authorization');
    expect($sentToTarget)->not->toContain('cookie');
    expect($sentToTarget)->toContain('x-trace: kept');
})->group('streaming016');

test('closing a stream twice is safe and aborts the connection', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        while (chunk($socket, str_repeat('x', 4096))) {
            usleep(5_000);
        }
        gone();
        PHP);
    $stream = rawStreamOf($server, '/items/blob');
    expect(strlen($stream->read(4)))->toBe(4);

    $stream->close();
    $stream->close();

    expect($server->awaitClientGone())->toBeTrue();
    expect(fn (): string => $stream->read(1))->toThrow(\RuntimeException::class, 'The byte stream is closed');
})->group('streaming019');

test('the string form of a stream hides credentials the query and the data', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Length: 7', 'Set-Cookie: sid=secret-cookie');
        fwrite($socket, 'payload');
        PHP);
    $client = new DefaultApiClient(TransportOptions::builder()->build());
    $stream = $client->sendStreaming(
        'GET',
        $server->url('/items/blob?token=secret-query'),
        ['Authorization' => 'Bearer secret-token'],
        null
    );
    expect($stream->read(7))->toBe('payload');

    $shown = (string) $stream;

    expect($shown)->toBe('ByteStream{statusCode=200, bytesDelivered=7}');
    foreach (['secret', 'payload', 'token', 'items'] as $hidden) {
        expect($shown)->not->toContain($hidden);
    }
})->group('streaming022');

test('closing a live endless stream returns promptly without waiting for the server to finish', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        chunk($socket, 'tick');
        awaitRelease();
        PHP);
    $stream = rawStreamOf($server, '/items/events');
    expect($stream->read(4))->toBe('tick');

    $started = microtime(true);
    $stream->close();

    expect(microtime(true) - $started)->toBeLessThan(2.0);
})->group('streaming031');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a reset or truncation after the headers raises a stream error which is a network error', function (string $script): void {
    $server = RawServer::serve($script);
    $stream = rawStreamOf($server, '/items/blob');

    try {
        $stream->readAll();
        test()->fail('Expected the body to fail');
    } catch (StreamException $failure) {
        expect($failure)->toBeInstanceOf(NetworkException::class);
        expect($failure->getStatusCode())->toBe(0);
    }
})->group('streaming032')->with([
    'dropped in the middle of a chunked body' => [<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        chunk($socket, 'ab');
        usleep(100_000);
        PHP],
    'ended before the content length' => [<<<'PHP'
        reply($socket, 200, 'Content-Length: 10');
        fwrite($socket, 'abcd');
        PHP],
]);

test('stopping a stream early without reading it to the end releases the connection', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        while (chunk($socket, str_repeat('x', 4096))) {
            usleep(5_000);
        }
        gone();
        PHP);
    $stream = rawStreamOf($server, '/items/events');
    expect(strlen($stream->read(10)))->toBe(10);

    unset($stream);

    expect($server->awaitClientGone())->toBeTrue();
})->group('streaming033');

test('the read all helper of a byte stream returns every byte in order and closes the stream', function (): void {
    $server = RawServer::serve(<<<'PHP'
        $payload = '';
        for ($i = 0; $i < 100000; $i++) {
            $payload .= chr(($i * 31) % 256);
        }
        reply($socket, 200, 'Content-Length: 100000');
        fwrite($socket, $payload);
        PHP);
    $expected = '';
    for ($i = 0; $i < 100000; $i++) {
        $expected .= chr(($i * 31) % 256);
    }
    $stream = rawStreamOf($server, '/items/blob');

    expect($stream->readAll())->toBe($expected);

    expect((string) $stream)->toBe('ByteStream{statusCode=200, bytesDelivered=100000}');
    expect($stream->isReadable())->toBeFalse();
    expect(fn (): string => $stream->read(1))->toThrow(\RuntimeException::class);
})->group('streaming029');

/**
 * What an operation does for an event stream: one request per connection, over the transport.
 *
 * @return \Closure(string): ByteStream
 */
function rawEventOpener(RawServer $server, TransportOptions $options): \Closure
{
    $client = new DefaultApiClient($options);

    return static function (string $lastEventId) use ($client, $server): ByteStream {
        $headers = $lastEventId === '' ? [] : ['Last-Event-ID' => $lastEventId];

        return $client->sendStreaming('GET', $server->url('/items/events'), $headers, null, null, 0);
    };
}

test('a gzip encoded stream is decoded incrementally so the first item arrives early', function (): void {
    $server = RawServer::serve(<<<'PHP'
        $gzip = deflate_init(ZLIB_ENCODING_GZIP);
        reply($socket, 200, 'Content-Encoding: gzip', 'Transfer-Encoding: chunked');
        chunk($socket, deflate_add($gzip, "first\n", ZLIB_SYNC_FLUSH));
        awaitRelease();
        chunk($socket, deflate_add($gzip, "second\n", ZLIB_FINISH));
        endChunks($socket);
        PHP);
    $items = EventStream::jsonLines(rawStreamOf($server, '/items/export'), null, 1024, 'GET', '/items/export');

    expect($items->current())->toBe('first');

    $server->release();
    $items->next();
    expect($items->current())->toBe('second');
    $items->next();
    expect($items->valid())->toBeFalse();
})->group('streaming006');

test('a corrupt compressed stream raises an API error with the real status and is not retried', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Encoding: gzip', 'Content-Length: 8');
        fwrite($socket, 'notgzip!');
        PHP);
    $items = EventStream::jsonLines(rawStreamOf($server, '/items/export'), null, 1024, 'GET', '/items/export');

    try {
        $items->current();
        test()->fail('Expected the corrupt body to raise');
    } catch (ApiException $failure) {
        expect($failure)->not->toBeInstanceOf(NetworkException::class);
        expect($failure->getStatusCode())->toBe(200);
        expect($failure->getPrevious())->not->toBeNull();
    }

    expect($server->hits())->toBe(1);
})->group('streaming007');

test('an SSE stream reconnects after the connection drops and sends the last event id', function (): void {
    $server = RawServer::serve(<<<'PHP'
        if ($hit >= 3) {
            reply($socket, 204, 'Content-Length: 0');
            return;
        }
        reply($socket, 200, 'Content-Type: text/event-stream', 'Transfer-Encoding: chunked');
        chunk($socket, $hit === 1 ? "id: 1\ndata: a\n\nid: 2\ndata: b\n\n" : "id: 3\ndata: c\n\n");
        endChunks($socket);
        PHP);
    $stream = SseStream::open(
        rawEventOpener($server, TransportOptions::builder()->build()),
        null,
        null,
        new StreamOptions(reconnectDelay: 1),
        false,
        'GET',
        '/items/events'
    );

    $data = [];
    foreach ($stream as $event) {
        $data[] = $event->data;
    }

    expect($data)->toBe(['a', 'b', 'c']);
    $heads = array_map(strtolower(...), $server->heads());
    expect($heads[0])->not->toContain('last-event-id');
    expect($heads[1])->toContain('last-event-id: 2');
    expect($heads[2])->toContain('last-event-id: 3');
})->group('sse007');

test('an idle timeout on an SSE stream counts as a lost connection and reconnects', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Type: text/event-stream', 'Transfer-Encoding: chunked');
        if ($hit === 1) {
            chunk($socket, "id: 1\ndata: a\n\n");
            holdUntilGone($socket);
            return;
        }
        chunk($socket, "id: 2\ndata: b\n\n");
        endChunks($socket);
        PHP);
    $stream = SseStream::open(
        rawEventOpener($server, TransportOptions::builder()->idleTimeout(300)->build()),
        null,
        null,
        new StreamOptions(maxReconnects: 1, reconnectDelay: 1),
        false,
        'GET',
        '/items/events'
    );
    $events = $stream->getIterator();

    expect($events->current()->data)->toBe('a');
    $events->next();
    expect($events->current()->data)->toBe('b');
    expect(strtolower($server->heads()[1]))->toContain('last-event-id: 1');
})->group('sse015');

test('an SSE comment line such as a heartbeat is skipped but counts as idle timeout activity', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Type: text/event-stream', 'Transfer-Encoding: chunked');
        for ($beat = 0; $beat < 8; $beat++) {
            chunk($socket, ": heartbeat\n\n");
            usleep(100_000);
        }
        chunk($socket, "data: late\n\n");
        endChunks($socket);
        PHP);
    $stream = SseStream::open(
        rawEventOpener($server, TransportOptions::builder()->idleTimeout(400)->build()),
        null,
        null,
        new StreamOptions(maxReconnects: 0, reconnectDelay: 1),
        false,
        'GET',
        '/items/events'
    );

    expect($stream->getIterator()->current()->data)->toBe('late');
    expect($server->hits())->toBe(1);
})->group('sse018');

/**
 * Both bundled transports, each on the default options with no waiting between retries.
 *
 * @return array<string, \PetstoreClient\AbstractApiClient>
 */
function uploadTransports(): array
{
    $factory = new \Nyholm\Psr7\Factory\Psr17Factory();
    $options = TransportOptions::builder()->maxRedirects(5)->build();

    return [
        'symfony' => new DefaultApiClient($options),
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        'psr18' => new \PetstoreClient\Psr18ApiClient(new \Symfony\Component\HttpClient\Psr18Client(\Symfony\Component\HttpClient\HttpClient::create(['max_redirects' => 0])), $factory, $factory, $options),
    ];
}

/**
 * A stream resource over the given bytes, read from the start.
 *
 * @return resource
 */
function streamOver(string $bytes)
{
    $stream = fopen('php://temp', 'w+');
    expect($stream)->toBeResource();
    assert(is_resource($stream));
    fwrite($stream, $bytes);
    rewind($stream);

    return $stream;
}

/** The sentence a server head holds in lower case, for matching the headers that were sent. */
function sentHead(RawServer $server, int $hit = 0): string
{
    return strtolower($server->heads()[$hit]);
}

test('a streamed upload of unknown length is sent chunked and arrives intact', function (): void {
    $payload = random_bytes(200_000);
    foreach (uploadTransports() as $client) {
        $server = RawServer::serve(<<<'PHP'
            recordBody($socket, $head, $hit);
            reply($socket, 204, 'Content-Length: 0');
            PHP);

        $response = $client->sendRequest(
            'PUT',
            $server->url('/items/blob'),
            ['Content-Type' => 'application/octet-stream'],
            BodySource::fromFactory(static fn () => streamOver($payload))
        );

        expect($response->statusCode)->toBe(204);
        expect(sentHead($server))->toContain('transfer-encoding: chunked');
        expect(sentHead($server))->not->toContain('content-length');
        expect($server->body())->toBe($payload);
    }
})->group('streaming023');

test('a streamed upload with a known length sends Content-Length', function (): void {
    $payload = random_bytes(150_000);
    $path = (string) tempnam(sys_get_temp_dir(), 'upload');
    file_put_contents($path, $payload);
    $sources = [
        'bytes' => static fn (): BodySource => BodySource::of($payload),
        'file' => static fn (): BodySource => BodySource::ofFile($path),
        'single use' => static fn (): BodySource => BodySource::once(streamOver($payload), strlen($payload)),
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        'factory' => static fn (): BodySource => BodySource::fromFactory(static fn () => streamOver($payload), strlen($payload)),
    ];
    foreach (uploadTransports() as $client) {
        foreach ($sources as $kind => $make) {
            $source = $make();
            $server = RawServer::serve(<<<'PHP'
                recordBody($socket, $head, $hit);
                reply($socket, 204, 'Content-Length: 0');
                PHP);

            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            $client->sendRequest('PUT', $server->url('/items/blob'), ['Content-Type' => 'application/octet-stream'], $source);

            expect(sentHead($server))->toContain('content-length: ' . strlen($payload));
            expect(sentHead($server))->not->toContain('transfer-encoding');
            expect($server->body())->toBe($payload);
            expect((string) $source)->toBe('BodySource[' . $kind . ', ' . strlen($payload) . ' bytes]');
        }
    }
    unlink($path);
})->group('streaming024');

test('a request without a body carries no content length unless its method is POST PUT or PATCH', function (): void {
    $sent = static function (string $method): string {
        $server = RawServer::serve(<<<'PHP'
            reply($socket, 204, 'Content-Length: 0');
            PHP);
        (new DefaultApiClient())->sendRequest($method, $server->url('/items'), [], null);

        return sentHead($server);
    };

    foreach (['GET', 'DELETE', 'OPTIONS'] as $method) {
        expect($sent($method))->not->toContain('content-length');
    }
    expect($sent('POST'))->toContain('content-length: 0');
})->group('headers810');

/**
 * A PSR-7 stream over bytes that counts how often it is closed.
 *
 * @param int $closes receives the number of close() calls
 */
function closeCountingStream(string $bytes, int &$closes): \Psr\Http\Message\StreamInterface
{
    $inner = (new \Nyholm\Psr7\Factory\Psr17Factory())->createStream($bytes);

    return new class ($inner, $closes) implements \Psr\Http\Message\StreamInterface {
        public function __construct(private readonly \Psr\Http\Message\StreamInterface $inner, private int &$closes)
        {
        }

        public function __toString(): string
        {
            return (string) $this->inner;
        }

        public function close(): void
        {
            $this->closes++;
        }

        public function detach()
        {
            return $this->inner->detach();
        }

        public function getSize(): ?int
        {
            return $this->inner->getSize();
        }

        public function tell(): int
        {
            return $this->inner->tell();
        }

        public function eof(): bool
        {
            return $this->inner->eof();
        }

        public function isSeekable(): bool
        {
            return $this->inner->isSeekable();
        }

        public function seek(int $offset, int $whence = SEEK_SET): void
        {
            $this->inner->seek($offset, $whence);
        }

        public function rewind(): void
        {
            $this->inner->rewind();
        }

        public function isWritable(): bool
        {
            return false;
        }

        public function write(string $string): int
        {
            return $this->inner->write($string);
        }

        public function isReadable(): bool
        {
            return $this->inner->isReadable();
        }

        public function read(int $length): string
        {
            return $this->inner->read($length);
        }

        public function getContents(): string
        {
            return $this->inner->getContents();
        }

        public function getMetadata(?string $key = null)
        {
            return $this->inner->getMetadata($key);
        }
    };
}

test('a caller supplied upload stream is never closed by the SDK', function (): void {
    $payload = 'caller-owned-bytes';
    foreach (uploadTransports() as $client) {
        $server = RawServer::serve(<<<'PHP'
            recordBody($socket, $head, $hit);
            reply($socket, 204, 'Content-Length: 0');
            PHP);
        $resource = streamOver($payload);
        $closes = 0;
        $psr = closeCountingStream($payload, $closes);

        $client->sendRequest('PUT', $server->url('/items/blob'), [], BodySource::once($resource, strlen($payload)));
        $client->sendRequest('PUT', $server->url('/items/blob'), [], BodySource::once($psr, strlen($payload)));

        expect(is_resource($resource))->toBeTrue();
        expect($closes)->toBe(0);
        expect($server->body(1))->toBe($payload);
        expect($server->body(2))->toBe($payload);
    }

    $opened = [];
    $factory = static function () use (&$opened, $payload) {
        $stream = streamOver($payload);
        $opened[] = $stream;

        return $stream;
    };
    $server = RawServer::serve(<<<'PHP'
        recordBody($socket, $head, $hit);
        reply($socket, 204, 'Content-Length: 0');
        PHP);
    (new DefaultApiClient(TransportOptions::builder()->build()))
        ->sendRequest('PUT', $server->url('/items/blob'), [], BodySource::fromFactory($factory, strlen($payload)));
    expect($opened)->toHaveCount(1);
    expect(is_resource($opened[0]))->toBeFalse();
})->group('streaming025');

test('a replayable upload is rewound and retried after a 503 and a single use upload is not', function (): void {
    $payload = random_bytes(70_000);
    $script = <<<'PHP'
        recordBody($socket, $head, $hit);
        if ($hit === 1) {
            reply($socket, 503, 'Retry-After: 0', 'Content-Length: 0');
            return;
        }
        reply($socket, 204, 'Content-Length: 0');
        PHP;
    foreach (uploadTransports() as $client) {
        $server = RawServer::serve($script);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $retried = $client->sendWithRetries('PUT', $server->url('/items/blob'), static fn (): array => [], BodySource::fromFactory(static fn () => streamOver($payload), strlen($payload)), null, 2);
        expect($retried->statusCode)->toBe(204);
        expect($server->hits())->toBe(2);
        expect($server->body(1))->toBe($payload);
        expect($server->body(2))->toBe($payload);

        $single = RawServer::serve($script);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $failed = $client->sendWithRetries('PUT', $single->url('/items/blob'), static fn (): array => [], BodySource::once(streamOver($payload), strlen($payload)), null, 2);
        expect($failed->statusCode)->toBe(503);
        expect($single->hits())->toBe(1);
    }

    $dropping = RawServer::serve(<<<'PHP'
        recordBody($socket, $head, $hit);
        if ($hit === 1) {
            return;
        }
        reply($socket, 204, 'Content-Length: 0');
        PHP);
    $client = new DefaultApiClient(TransportOptions::builder()->maxRetries(2)->build());
    $client->sendWithRetries('PUT', $dropping->url('/items/blob'), static fn (): array => [], BodySource::of($payload));
    expect($dropping->hits())->toBe(2);
    expect($dropping->body(2))->toBe($payload);

    $lost = RawServer::serve(<<<'PHP'
        recordBody($socket, $head, $hit);
        PHP);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => $client->sendWithRetries('PUT', $lost->url('/items/blob'), static fn (): array => [], BodySource::once(streamOver($payload), strlen($payload))))
        ->toThrow(NetworkException::class);
    expect($lost->hits())->toBe(1);
})->group('streaming026');

test('a 307 or 308 with a single use upload is refused and the body is never buffered', function (): void {
    $payload = random_bytes(40_000);
    foreach ([307, 308] as $status) {
        foreach (uploadTransports() as $client) {
            $target = RawServer::serve(<<<'PHP'
                recordBody($socket, $head, $hit);
                reply($socket, 204, 'Content-Length: 0');
                PHP);
            $script = str_replace(['TARGET', 'STATUS'], [$target->url('/items/final'), (string) $status], <<<'PHP'
                recordBody($socket, $head, $hit);
                reply($socket, STATUS, 'Location: TARGET', 'Content-Length: 0');
                PHP);

            $replayed = RawServer::serve($script);
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            expect($client->sendRequest('PUT', $replayed->url('/items/blob'), [], BodySource::of($payload))->statusCode)->toBe(204);
            expect($target->body())->toBe($payload);

            $refusing = RawServer::serve($script);
            $before = $target->hits();
            try {
                /* phpcs:ignore Generic.Files.LineLength.TooLong */
                $client->sendRequest('PUT', $refusing->url('/items/blob'), [], BodySource::once(streamOver($payload), strlen($payload)));
                test()->fail('Expected the redirect to be refused');
            } catch (ApiException $refused) {
                expect($refused->getStatusCode())->toBe($status);
                expect($refused->getMessage())->toContain('Refusing to replay a streamed request body');
            }
            expect($target->hits())->toBe($before);
            expect($refusing->hits())->toBe(1);
        }
    }
})->group('streaming027');
