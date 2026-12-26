<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use PetstoreClient\Api\BaseApi;
use PetstoreClient\ResponseHeaders;
use PetstoreClient\Configuration;
use PetstoreClient\Client;
use PetstoreClient\DefaultApiClient;
use PetstoreClient\Servers;
use PetstoreClient\TransportOptions;
use PetstoreClient\TransportOptionsBuilder;
use PetstoreClient\Auth\AuthenticationChallenge;
use PetstoreClient\Auth\Authenticator;
use PetstoreClient\Auth\AuthServerClient;
use PetstoreClient\Auth\BearerAuthenticator;
use PetstoreClient\Auth\DigestAuthenticator;
use PetstoreClient\Auth\ApiKeyAuthenticator;
use PetstoreClient\Auth\ApiKeyLocation;
use PetstoreClient\Errors\ApiException;
use PetstoreClient\Errors\NetworkException;
use PetstoreClient\Errors\NetworkTimeoutException;
use PetstoreClient\Errors\OAuth2ServerException;
use PetstoreClient\Errors\SerializationException;
use PetstoreClient\CallHook;
use PetstoreClient\CallHookChain;
use PetstoreClient\CallInfo;
use PetstoreClient\CallObserver;
use PetstoreClient\CallOutcome;
use PetstoreClient\SystemClock;
use PetstoreClient\ValueSerializer;
use PetstoreClient\OpenTelemetryCallHook;
use PetstoreClient\Errors\ClientException;
use PetstoreClient\Errors\ServerException;
use PetstoreClient\Errors\BadRequestException;
use PetstoreClient\Errors\UnauthorizedException;
use PetstoreClient\Errors\ForbiddenException;
use PetstoreClient\Errors\NotFoundException;
use PetstoreClient\Errors\ConflictException;
use PetstoreClient\Errors\UnprocessableEntityException;
use PetstoreClient\Errors\TooManyRequestsException;
use PetstoreClient\Errors\BadGatewayException;
use PetstoreClient\Errors\InternalServerErrorException;
use PetstoreClient\ApiClient;
use PetstoreClient\ApiHttpResponse;
use PetstoreClient\BodySource;
use PetstoreClient\ByteStream;
use PetstoreClient\CancellationScope;
use PetstoreClient\CancellationToken;
use PetstoreClient\Errors\CancelledException;
use PetstoreClient\SseStream;
use PetstoreClient\StreamingApiClient;
use PetstoreClient\StreamOptions;
use Symfony\Component\HttpClient\MockHttpClient;
use Symfony\Component\HttpClient\Response\MockResponse;
use PetstoreClient\Api\PetApi;
use PetstoreClient\Api\StoreApi;
use PetstoreClient\Api\Options\FindPetsByStatusOptions;
use PetstoreClient\Api\Options\AddPetOptions;
use PetstoreClient\Api\Options\AttachPetFilesOptions;
use PetstoreClient\Api\Options\AttachPetImageOptions;
use PetstoreClient\Api\Options\DeletePetOptions;
use PetstoreClient\Api\Options\GetPetTagOptions;
use PetstoreClient\Api\Options\SetPetPreferencesOptions;
use PetstoreClient\Models\Allowance;
use PetstoreClient\Models\AllowanceBadge;
use PetstoreClient\Models\AllowanceTier;
use PetstoreClient\Models\Category;
use PetstoreClient\Models\Pet;

function makeBaseApiTestableApi(): TestableApi
{
    $url = getenv('CHASM_HTTP_URL') ?: '';
    $config = new Configuration($url);
    return new TestableApi(new DefaultApiClient(TransportOptions::builder()->maxRetries(0)->build()), $config);
}

test('the request path an error reports keeps the base URL path prefix and drops the query', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new ScriptedApiClient([new ApiHttpResponse(404, '{}', new ResponseHeaders(['Content-Type' => 'application/json']))]);
    $api = new TestableApi($client, new Configuration('https://example.test/v1'));

    try {
        $api->call('GET', '/items/1', ['q' => 'x'], [], null, ['application/json'], 'application/json');
        test()->fail('Expected exception not thrown');
    } catch (NotFoundException $e) {
        expect($e->getRequestPath())->toBe('/v1/items/1');
    }
})->group('misc021');

test('a typed operation call fails when the server answers with a client error status', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new ScriptedApiClient([new ApiHttpResponse(404, '{}', new ResponseHeaders(['Content-Type' => 'application/json']))]);
    $api = new TestableApi($client, new Configuration('http://localhost'));

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], 'application/json', 'object'))
        ->toThrow(NotFoundException::class);
})->group('misc025');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a response status raises the exception class declared for that status', function (int $status, string $expectedClass): void {
    try {
        makeBaseApiTestableApi()->call(
            'GET',
            "/test/status/$status",
            [],
            [],
            null,
            ['application/json'],
            'application/json'
        );
        test()->fail('Expected exception not thrown');
    } catch (ApiException $e) {
        expect($e::class)->toBe($expectedClass);
        expect($e->getCode())->toBe($status);
        expect($e->getResponseBody())->not->toBeEmpty();
        expect($e->getRequestMethod())->toBe('GET');
        expect($e->getRequestPath())->toBe("/test/status/$status");
    }
})->group('errors037')->with([
    [400, BadRequestException::class],
    [401, UnauthorizedException::class],
    [403, ForbiddenException::class],
    [404, NotFoundException::class],
    [409, ConflictException::class],
    [422, UnprocessableEntityException::class],
    [429, TooManyRequestsException::class],
    [418, ClientException::class],
    [500, InternalServerErrorException::class],
    [502, BadGatewayException::class],
]);

test('a 401 response surfaces as an unauthorized error', function (): void {
    expect(fn (): mixed => makeBaseApiTestableApi()->call(
        'GET',
        '/test/status/401',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    ))->toThrow(UnauthorizedException::class);
})->group('errors071');

test('the typed error body is the raw body deserialized into the requested type', function (): void {
    $ex = new ApiException(400, 'boom', new ResponseHeaders([]), '{"id":42,"name":"Dogs"}');
    $typed = $ex->getTypedErrorBody(Category::class);

    expect($typed)->toBeInstanceOf(Category::class);
    assert($typed instanceof Category);
    expect($typed->id)->toBe(42);
    expect($typed->name)->toBe('Dogs');
})->group('errors029');

test('the typed error body is null for an empty body', function (): void {
    $ex = new ApiException(400, 'boom', new ResponseHeaders([]), '');
    expect($ex->getTypedErrorBody(Category::class))->toBeNull();
})->group('errors028');

test('the typed error body accessor returns null without a response body', function (): void {
    $ex = new ApiException(400, 'boom', new ResponseHeaders([]), "   \n\t");
    expect($ex->getTypedErrorBody(Category::class))->toBeNull();
})->group('errors015');

test('a JSON error body is parsed and kept as structured data on the error', function (): void {
    try {
        makeBaseApiTestableApi()->call(
            'GET',
            '/test/status/400',
            [],
            [],
            null,
            ['application/json'],
            'application/json'
        );
        test()->fail('Expected exception not thrown');
    } catch (BadRequestException $e) {
        expect($e->getErrorBody())->not->toBeNull();
    }
})->group('errors034');

test('a not-found error is a client error and an API error', function (): void {
    try {
        makeBaseApiTestableApi()->call(
            'GET',
            '/test/status/404',
            [],
            [],
            null,
            ['application/json'],
            'application/json'
        );
        test()->fail('Expected exception not thrown');
    } catch (NotFoundException $e) {
        expect($e::class)->toBe(NotFoundException::class);
        expect($e)->toBeInstanceOf(ClientException::class);
        expect($e)->toBeInstanceOf(ApiException::class);
        expect($e)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
    }
})->group('errors033');

test('an internal server error is a server error', function (): void {
    try {
        makeBaseApiTestableApi()->call(
            'GET',
            '/test/status/500',
            [],
            [],
            null,
            ['application/json'],
            'application/json'
        );
        test()->fail('Expected exception not thrown');
    } catch (InternalServerErrorException $e) {
        expect($e::class)->toBe(InternalServerErrorException::class);
        expect($e)->toBeInstanceOf(ServerException::class);
        expect($e)->toBeInstanceOf(ApiException::class);
        expect($e)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
    }
})->group('errors031');

test('a JSON response body is deserialized into the declared return type', function (): void {
    $result = makeBaseApiTestableApi()->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json',
        'object'
    );
    expect($result)->toBeArray();
    /** @var array<string, mixed> $result */
    expect($result['method'])->toBe('GET');
})->group('serializationwire004');

test('returns raw string for non JSON response', function (): void {
    $result = makeBaseApiTestableApi()->call(
        'GET',
        '/test/text-plain',
        [],
        [],
        null,
        ['text/plain'],
        'application/json',
        'string'
    );
    expect($result)->toBeString();
    expect($result)->not->toBeEmpty();
})->group('serializationwire019');

test('an operation with no return type returns nothing', function (): void {
    $result = makeBaseApiTestableApi()->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($result)->toBeNull();
})->group('operations015');

test('query parameters are appended to the request URL', function (): void {
    $client = new CapturingApiClient();
    (new TestableApi($client, new Configuration('http://localhost')))->call(
        'GET',
        '/test/echo',
        ['foo' => 'bar'],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedUrl)->toBe('http://localhost/test/echo?foo=bar');
})->group('serializationwire002');

test('an operation sends its query parameters in the order the specification declares them', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));
    try {
        $api->getPetTag(7, 'x', new GetPetTagOptions(colors: ['red'], sizes: ['m'], filter: 'f'));
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured URL
    }
    expect($client->capturedUrl)->toBe('http://localhost/pet/;petId=7/tag/.x?colors=red&sizes=m&filter=f');
})->group('operations155');

test('an operation sends its form encoded body fields in the order the specification declares them', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));
    try {
        $api->setPetPreferences(7, new SetPetPreferencesOptions(nickname: 'Rex', tags: ['a'], note: 'n'));
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured body
    }
    expect($client->capturedBody)->toBe('nickname=Rex&tags=a&note=n');
})->group('operations156');

test('an operation accepts per call request options alongside its other arguments', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api->deletePet(7, new DeletePetOptions(apiKey: 'key', timeout: 5000, headers: ['X-Trace' => 'abc'], maxRetries: 0));

    $headers = array_change_key_case($client->capturedHeaders, CASE_LOWER);
    expect($client->capturedUrl)->toBe('http://localhost/pet/7');
    expect($headers['x-trace'] ?? null)->toBe('abc');
})->group('options054');

test('a per call max retries value overrides the client setting for that call', function (): void {
    /** @var \ArrayObject<int, string> $attempts */
    $attempts = new \ArrayObject();
    $mock = new \Symfony\Component\HttpClient\MockHttpClient(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        function (string $method, string $url, array $options) use ($attempts): \Symfony\Component\HttpClient\Response\MockResponse {
            $attempts[] = $url;
            $status = count($attempts) <= 2 ? 503 : 200;

            return new \Symfony\Component\HttpClient\Response\MockResponse(
                '{"ok":true}',
                ['http_code' => $status, 'response_headers' => ['Content-Type' => 'application/json']]
            );
        }
    );
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->maxRetries(0)->build());
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object', null, maxRetries: 2);

    expect(count($attempts))->toBe(3);
})->group('misc229');

test('the replay after a 401 is retried under the retries of the call', function (): void {
    /** @var \ArrayObject<int, string> $attempts */
    $attempts = new \ArrayObject();
    $mock = new \Symfony\Component\HttpClient\MockHttpClient(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        function (string $method, string $url, array $options) use ($attempts): \Symfony\Component\HttpClient\Response\MockResponse {
            if ($url === 'https://auth.example.com/token') {
                return new \Symfony\Component\HttpClient\Response\MockResponse(
                    (string) json_encode(['access_token' => 't' . (count($attempts) + 1), 'expires_in' => 3600]),
                    ['http_code' => 200, 'response_headers' => ['Content-Type' => 'application/json']]
                );
            }
            $attempts[] = $url;
            $status = [1 => 401, 2 => 503][count($attempts)] ?? 200;

            return new \Symfony\Component\HttpClient\Response\MockResponse(
                '{"ok":true}',
                ['http_code' => $status, 'response_headers' => ['Content-Type' => 'application/json']]
            );
        }
    );
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->maxRetries(0)->build());
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost'), $auth);

    $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object', null, maxRetries: 1);

    expect(count($attempts))->toBe(3);
})->group('langphp096');

test('the replay after a 401 has the retries that the first send left', function (): void {
    /** @var \ArrayObject<int, string> $attempts */
    $attempts = new \ArrayObject();
    $mock = new \Symfony\Component\HttpClient\MockHttpClient(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        function (string $method, string $url, array $options) use ($attempts): \Symfony\Component\HttpClient\Response\MockResponse {
            if ($url === 'https://auth.example.com/token') {
                return new \Symfony\Component\HttpClient\Response\MockResponse(
                    (string) json_encode(['access_token' => 't' . (count($attempts) + 1), 'expires_in' => 3600]),
                    ['http_code' => 200, 'response_headers' => ['Content-Type' => 'application/json']]
                );
            }
            $attempts[] = $url;
            $status = [1 => 503, 2 => 401, 3 => 503, 4 => 503][count($attempts)] ?? 200;

            return new \Symfony\Component\HttpClient\Response\MockResponse(
                '{"ok":true}',
                ['http_code' => $status, 'response_headers' => ['Content-Type' => 'application/json']]
            );
        }
    );
    $client = new StubbedDefaultApiClient($mock, TransportOptions::builder()->maxRetries(0)->build());
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost'), $auth);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $call = static fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object', null, maxRetries: 2);

    expect($call)->toThrow(\PetstoreClient\Errors\ServiceUnavailableException::class);
    expect(count($attempts))->toBe(4);
})->group('langphp861');

test('a query parameter whose value is empty or unset produces no query entry at all', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));
    $query = ['unset' => null, 'tags' => [], 'q' => ''];

    $api->call('GET', '/test/echo', $query, [], null, ['application/json'], null);

    expect($client->capturedUrl)->toBe('http://localhost/test/echo?q=');
})->group('serialization014');

test('an operations query parameter is serialized when no authenticator is configured', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/test/echo', ['q' => 'a b'], [], null, ['application/json'], null);

    expect($client->capturedUrl)->toBe('http://localhost/test/echo?q=a%20b');
})->group('misc239');

test('a per call timeout below one millisecond is refused', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));

    expect(function () use ($api): void {
        $api->deletePet(7, new DeletePetOptions(timeout: 0));
    })->toThrow(\InvalidArgumentException::class, 'Invalid timeout');
    expect($client->capturedUrl)->toBe('');
})->group('options057');

test('a per call timeout is refused with the message of the transport options', function (): void {
    foreach ([-1, 0] as $timeout) {
        $client = new CapturingApiClient();
        $api = new PetApi($client, new Configuration('http://localhost'));

        expect(function () use ($api, $timeout): void {
            $api->deletePet(7, new DeletePetOptions(timeout: $timeout));
        })->toThrow(
            \InvalidArgumentException::class,
            "Invalid timeout: must be a positive number of milliseconds (got $timeout)"
        );
        expect($client->capturedUrl)->toBe('');
    }
})->group('options070');

test('an unauthorized response is returned after one request when no authenticator can refresh', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = alwaysUnauthorizedApiClient($requests, 2);
    $api = new TestableApi($client, new Configuration('http://localhost'));

    expect(fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object'))
        ->toThrow(UnauthorizedException::class);
    expect($requests->count())->toBe(1);
})->group('retries043');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('query names and values percent encode reserved and space characters so a value cannot add a parameter', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/test/echo', ['a&b=c' => 'x&y=z d'], [], null, ['application/json'], 'application/json');

    expect($client->capturedUrl)->toBe('http://localhost/test/echo?a%26b%3Dc=x%26y%3Dz%20d');
})->group('serialization006');

test('a literal plus sign is sent as %2B and non-ASCII text as percent-encoded UTF-8 bytes', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/test/echo', ['q' => "a+b \u{00e9}"], [], null, ['application/json'], 'application/json');
    expect($client->capturedUrl)->toBe('http://localhost/test/echo?q=a%2Bb%20%C3%A9');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api->call('POST', '/test/echo', [], [], ['q' => "a+b \u{00e9}"], ['application/json'], 'application/x-www-form-urlencoded');
    expect($client->capturedBody)->toBe('q=a%2Bb+%C3%A9');
})->group('serialization007');

test('a content typed parameter is JSON encoded once then encoded by its location only as needed', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/test/echo', ['filter' => '{"a":"b c"}'], [], null, ['application/json'], 'application/json');

    expect($client->capturedUrl)->toBe('http://localhost/test/echo?filter=%7B%22a%22%3A%22b%20c%22%7D');
})->group('serialization008');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a value that cannot be serialized raises the serialization error before any output is produced', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    expect(fn (): mixed => $api->call('POST', '/test/echo', [], [], INF, ['application/json'], 'application/json'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect($client->capturedUrl)->toBe('');
})->group('serialization009');

test('a body is sent with exactly the content type the caller declared with no charset added', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('POST', '/test/echo', [], [], 'hello', ['text/plain'], 'text/plain');

    $headers = array_change_key_case($client->capturedHeaders, CASE_LOWER);
    expect($headers['content-type'] ?? null)->toBe('text/plain');
})->group('serialization010');

test('the headers an authenticator supplies are sent with the call', function (): void {
    $auth = new TestAuthenticator(headers: ['X-Custom' => 'auth-value']);
    $result = makeBaseApiTestableApi()->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json',
        'object',
        $auth
    );
    expect($result)->toBeArray();
    /** @var array{headers: array<string, string>} $result */
    expect($result['headers']['x-custom'])->toBe('auth-value');
})->group('authintegration010');

test('an invalid auth cookie fails the call before any request is sent', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));
    $auth = new TestAuthenticator(cookies: ['session' => 'a;b']);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => $api->call('GET', '/test/echo', [], [], null, ['application/json'], 'application/json', 'object', $auth))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, "Cookie value for 'session' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it");
    expect($client->capturedUrl)->toBe('');
})->group('authintegration019');

test('a query value keeps only unreserved characters literal and percent encodes sub delimiters', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/test/echo', ["k*'" => "a~b*c!d'e(f)g h"], [], null, ['application/json'], 'application/json');

    expect($client->capturedUrl)->toBe('http://localhost/test/echo?k%2A%27=a~b%2Ac%21d%27e%28f%29g%20h');
})->group('serializationparam107');

test('authentication cookies are sent in the Cookie header', function (): void {
    $auth = new TestAuthenticator(cookies: ['session' => 'abc123']);
    $result = makeBaseApiTestableApi()->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json',
        'object',
        $auth
    );
    expect($result)->toBeArray();
    /** @var array{headers: array<string, string>} $result */
    expect($result['headers']['cookie'])->toBe('session=abc123');
})->group('authintegration017');

/**
 * A transport that issues a new token (t1, t2, ...) at the token endpoint and
 * accepts only the bearer token t2 at every other URL, answering 401 otherwise.
 * Every request it receives is appended to $requests.
 *
 * @param \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests
 */
function tokenRotatingApiClient(\ArrayObject $requests): ApiClient
{
    return new class ($requests) implements ApiClient {
        private int $issued = 0;

        /** @param \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
        public function __construct(private readonly \ArrayObject $requests)
        {
        }

        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            $this->requests[] = ['url' => $url, 'headers' => $headers];
            if ($url === 'https://auth.example.com/token') {
                $this->issued++;
                return new ApiHttpResponse(
                    200,
                    (string) json_encode(['access_token' => 't' . $this->issued, 'expires_in' => 3600]),
                    new ResponseHeaders(['Content-Type' => 'application/json'])
                );
            }
            $status = ($headers['Authorization'] ?? '') === 'Bearer t2' ? 200 : 401;
            return new ApiHttpResponse($status, '{}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
}

test('a decode failure of a response carries the status the headers and the raw body', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new ApiHttpResponse(200, '[1, 2', new ResponseHeaders(['Content-Type' => 'application/json', 'x-request-id' => 'r1']));
        }
    };
    $api = new TestableApi($client, new Configuration('http://localhost'));

    try {
        $api->call('post', '/items?token=secret', [], [], null, ['application/json'], null, Category::class);
        test()->fail('Expected exception not thrown');
    } catch (\PetstoreClient\Errors\SerializationException $e) {
        expect($e->getStatusCode())->toBe(200);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect($e->getResponseHeaders()?->lines())->toBe(['content-type' => ['application/json'], 'x-request-id' => ['r1']]);
        expect($e->getResponseBody())->toBe('[1, 2');
        expect($e->getRequestMethod())->toBe('POST');
        expect($e->getRequestPath())->toBe('/items');
        expect($e->getPrevious())->not->toBeNull();
    }
})->group('errors205');

test('a 401 drops the token and replays the request once with fresh headers', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = tokenRotatingApiClient($requests);
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost'), $auth);

    $result = $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object');

    expect($result)->toBeArray();
    $apiCalls = array_values(array_filter(
        $requests->getArrayCopy(),
        static fn (array $r): bool => $r['url'] !== 'https://auth.example.com/token'
    ));
    expect($apiCalls)->toHaveCount(2);
    expect($apiCalls[0]['headers']['Authorization'])->toBe('Bearer t1');
    expect($apiCalls[1]['headers']['Authorization'])->toBe('Bearer t2');
})->group('retries001');

/**
 * A token authenticator whose cached token another call renews once t1 has been sent. The tokens
 * it is asked to drop are recorded in $refused, a null for a drop of whatever is cached.
 *
 * @param \ArrayObject<int, string|null> $refused
 */
function renewedElsewhereAuthenticator(\ArrayObject $refused): Authenticator
{
    return new class ($refused) implements Authenticator {
        private string $token = 't1';

        /** @param \ArrayObject<int, string|null> $refused */
        public function __construct(private readonly \ArrayObject $refused)
        {
        }

        public function getHost(): string
        {
            return '';
        }

        /** @return array<string, string> */
        public function getAuthHeaders(?\PetstoreClient\CancellationToken $cancellationToken = null): array
        {
            $sent = $this->token;
            $this->token = 't2';

            return ['Authorization' => 'Bearer ' . $sent];
        }

        /** @return array<string, string> */
        public function getQueryParams(): array
        {
            return [];
        }

        /** @return array<string, string> */
        public function getCookieParams(): array
        {
            return [];
        }

        public function invalidateAccessToken(): void
        {
            $this->refused[] = null;
        }

        public function invalidateRefusedToken(string $refusedToken): void
        {
            $this->refused[] = $refusedToken;
        }
    };
}

test('a 401 replays with the token another call has renewed and drops only the refused one', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    /** @var \ArrayObject<int, string|null> $refused */
    $refused = new \ArrayObject();
    $auth = renewedElsewhereAuthenticator($refused);
    $api = new TestableApi(tokenRotatingApiClient($requests), new Configuration('http://localhost'), $auth);

    $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object');

    expect($refused->getArrayCopy())->toBe(['t1']);
    expect(array_map(static fn (array $r): string => $r['headers']['Authorization'] ?? '', $requests->getArrayCopy()))
        ->toBe(['Bearer t1', 'Bearer t2']);
})->group('authintegration021');

test('a 401 to a request signed by two schemes renews the token and replays it', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    /** @var \ArrayObject<int, string|null> $refused */
    $refused = new \ArrayObject();
    $auth = renewedElsewhereAuthenticator($refused);
    $schemes = ['bearer' => $auth, 'key' => new TestAuthenticator(headers: ['X-Key' => 'k'])];
    $api = new TestableApi(tokenRotatingApiClient($requests), new Configuration('http://localhost'), null, $schemes);

    $api->callWithRequirements(['application/json'], [['key', 'bearer']]);

    expect($refused->getArrayCopy())->toBe(['t1']);
    expect($requests)->toHaveCount(2);
})->group('langphp080');

test('a per call HTTP aware authenticator is given the APIs client', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = tokenRotatingApiClient($requests);
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/items', [], [], null, ['application/json'], null, null, $auth);

    $first = $requests[0] ?? ['url' => ''];
    expect($first['url'])->toBe('https://auth.example.com/token');
})->group('authintegration002');

test('falls back to client level authenticator when no per call auth is supplied', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $clientAuth = new TestAuthenticator(headers: ['X-Client-Auth' => 'client-level-token']);
    $api = new TestableApi($client, $config, $clientAuth);
    $api->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedHeaders['X-Client-Auth'] ?? '')->toBe('client-level-token');
})->group('authintegration009');

test('a per call auth option overrides the client level authenticator', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $clientAuth = new TestAuthenticator(headers: ['X-Client-Auth' => 'client-level-token']);
    $perCallAuth = new TestAuthenticator(headers: ['X-Client-Auth' => 'per-call-token']);
    $api = new TestableApi($client, $config, $clientAuth);
    $api->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json',
        null,
        $perCallAuth
    );
    expect($client->capturedHeaders['X-Client-Auth'] ?? '')->toBe('per-call-token');
})->group('authintegration013');

// -- one credential per security scheme (F857) --

/**
 * Builds a TestableApi with the given scheme credentials and the default authenticator.
 *
 * @param array<string, Authenticator> $schemes
 * @return array{0: TestableApi, 1: CapturingApiClient}
 */
function newSchemeApi(array $schemes, ?Authenticator $default = null): array
{
    $client = new CapturingApiClient();

    return [new TestableApi($client, new Configuration('http://localhost'), $default, $schemes), $client];
}

test('a scheme credential wins over the client authenticator which is the fallback', function (): void {
    [$api, $client] = newSchemeApi([
        'bearer' => new TestAuthenticator(headers: ['Authorization' => 'Bearer b']),
        'key' => new TestAuthenticator(headers: ['X-Key' => 'k']),
    ]);

    $api->callWithRequirements(['application/json'], [['key']]);

    expect($client->capturedHeaders['X-Key'] ?? null)->toBe('k');
    expect($client->capturedHeaders)->not->toHaveKey('Authorization');
})->group('authintegration003');

test('resolves the credential of the first listed scheme the client holds', function (): void {
    [$api, $client] = newSchemeApi([
        'bearer' => new TestAuthenticator(headers: ['Authorization' => 'Bearer b']),
    ]);

    $api->callWithRequirements(['application/json'], [['key'], ['bearer']]);

    expect($client->capturedHeaders['Authorization'] ?? null)->toBe('Bearer b');
})->group('authintegration014');

test('an alternative whose requirement names two schemes sends the credentials of both', function (): void {
    [$api, $client] = newSchemeApi([
        'bearer' => new TestAuthenticator(headers: ['Authorization' => 'Bearer b']),
        'key' => new TestAuthenticator(headers: ['X-Key' => 'k']),
    ]);

    $api->callWithRequirements(['application/json'], [['key', 'bearer']]);

    expect($client->capturedHeaders['X-Key'] ?? null)->toBe('k');
    expect($client->capturedHeaders['Authorization'] ?? null)->toBe('Bearer b');
})->group('misc074');

test('each operation sends the credential of its own scheme', function (): void {
    [$api, $client] = newSchemeApi([
        'key' => new TestAuthenticator(headers: ['X-Key' => 'k']),
    ]);

    $api->callWithRequirements(['application/json'], [['key', 'bearer']]);

    expect($client->capturedHeaders)->not->toHaveKey('X-Key');
})->group('authintegration007');

test('an operation with empty security sends no scheme credential', function (): void {
    [$api, $client] = newSchemeApi(
        ['key' => new TestAuthenticator(headers: ['X-Key' => 'k'])],
        new TestAuthenticator(headers: ['X-Default' => 'd'])
    );

    $api->callWithRequirements(['application/json'], [['bearer']]);

    expect($client->capturedHeaders)->not->toHaveKey('X-Key');
    expect($client->capturedHeaders)->not->toHaveKey('X-Default');
})->group('authintegration016');

test('a call with no scheme credential falls back to the client level authenticator', function (): void {
    [$api, $client] = newSchemeApi([], new TestAuthenticator(headers: ['X-Default' => 'd']));

    $api->callWithRequirements(['application/json'], [['bearer']]);

    expect($client->capturedHeaders['X-Default'] ?? null)->toBe('d');
})->group('authintegration008');

// -- AUTH-APPLIED (Wave A1) --
//
// Regression guard for the Elixir bug where a CONFIGURED authenticator was
// silently dropped: a Bearer / apiKey authenticator handed to the client must
// actually appear on the OUTBOUND request to a SECURED operation. addPet is
// secured (apiKeyHeader / petStoreBearer). We drive the real generated PetApi
// through a CapturingApiClient and assert the credential is on the wire.

test('configured bearer authenticator is applied to a secured operation', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $auth = new BearerAuthenticator('http://localhost', 'secret-jwt-token');
    $api = new PetApi($client, $config, $auth);
    $pet = new Pet('Rex', new \Ds\Set(['http://example.com/rex.png']));
    try {
        $api->addPetWithHttpInfo($pet);
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders['Authorization'] ?? '')->toBe('Bearer secret-jwt-token');
})->group('authintegration006');

test('a configured client authenticator is applied to a secured operation', function (): void {
    // apiKeyHeader scheme defined by the spec sends X-API-Key as a header.
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $auth = new ApiKeyAuthenticator('http://localhost', 'X-API-Key', 'secret-api-key', ApiKeyLocation::HEADER);
    $api = new PetApi($client, $config, $auth);
    $pet = new Pet('Rex', new \Ds\Set(['http://example.com/rex.png']));
    try {
        $api->addPetWithHttpInfo($pet);
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders['X-API-Key'] ?? '')->toBe('secret-api-key');
})->group('authintegration018');

// -- AUTH-SUPPRESSED (Wave A2) — security:[] operations --
//
// An operation declared `security: []` in the spec is explicitly
// UNAUTHENTICATED. Even when the client is configured WITH an authenticator,
// the generated method passes the NoAuth sentinel, so BaseApi must NOT fall
// back to the client credential. getInventory is declared `security: []`. We
// configure the client with BOTH a bearer (Authorization header) and an
// api-key (X-API-Key header) authenticator, then drive getInventory through a
// CapturingApiClient and assert NONE of the credentials reach the wire.

test('the client authenticator is suppressed on an operation with empty security', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $auth = new BearerAuthenticator('http://localhost', 'secret-jwt-token');
    $api = new StoreApi($client, $config, $auth);
    try {
        $api->getInventoryWithHttpInfo();
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders)->not->toHaveKey('Authorization');
    expect($client->capturedUrl)->not->toContain('secret-jwt-token');
})->group('authintegration005');

test('an operation with empty security suppresses a configured API key authenticator', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $auth = new ApiKeyAuthenticator('http://localhost', 'X-API-Key', 'secret-api-key', ApiKeyLocation::HEADER);
    $api = new StoreApi($client, $config, $auth);
    try {
        $api->getInventoryWithHttpInfo();
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders)->not->toHaveKey('X-API-Key');
    expect($client->capturedUrl)->not->toContain('secret-api-key');
})->group('authintegration015');

test('an operation with no security sends no API key even when one is configured', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $auth = new ApiKeyAuthenticator('http://localhost', 'api_key', 'secret-api-key', ApiKeyLocation::QUERY);
    $api = new StoreApi($client, $config, $auth);
    try {
        $api->getInventoryWithHttpInfo();
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedUrl)->not->toContain('api_key=');
    expect($client->capturedUrl)->not->toContain('secret-api-key');
})->group('langphp052');

test('an operation that declares no security requirement sends no credential on the wire', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $auth = new ApiKeyAuthenticator('http://localhost', 'session', 'secret-session', ApiKeyLocation::COOKIE);
    $api = new StoreApi($client, $config, $auth);
    try {
        $api->getInventoryWithHttpInfo();
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders)->not->toHaveKey('Cookie');
})->group('auth044');

// -- AUTH-APPLIED on an INHERITED-security operation --
//
// getPetById declares no security of its own, so it inherits the global
// requirement. This generator strips the inherited auth methods off such an
// operation, so the generated method passes null (not the NoAuth sentinel) and
// BaseApi falls back to the client-level authenticator. A configured client
// credential MUST reach the wire — the regression that silently dropped auth on
// every inherited-security operation.
test('inherited security operation applies the configured client authenticator', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $auth = new BearerAuthenticator('http://localhost', 'secret-jwt-token');
    $api = new PetApi($client, $config, $auth);
    try {
        $api->getPetByIdWithHttpInfo(1);
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders)->toHaveKey('Authorization');
    expect($client->capturedHeaders['Authorization'])->toBe('Bearer secret-jwt-token');
})->group('authintegration012');

test('serializes JSON body for POST', function (): void {
    $result = makeBaseApiTestableApi()->call(
        'POST',
        '/test/echo',
        [],
        [],
        ['key' => 'value'],
        ['application/json'],
        'application/json',
        'object'
    );
    expect($result)->toBeArray();
    /** @var array{body: string} $result */
    /** @var array<string, mixed> $parsedBody */
    $parsedBody = (array) json_decode($result['body'], true);
    expect($parsedBody['key'])->toBe('value');
})->group('serializationwire022');

test('a null body sends no request body', function (): void {
    $client = new CapturingApiClient();
    (new TestableApi($client, new Configuration('http://localhost')))->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedUrl)->toBe('http://localhost/test/echo');
    expect($client->capturedBody)->toBeNull();
    $names = array_map(strtolower(...), array_keys($client->capturedHeaders));
    expect($names)->not->toContain('content-type');
    expect($names)->not->toContain('content-length');
})->group('operations016');

test('find pets by status omitting status sends no status key in query', function (): void {
    // findPetsByStatus has an optional `status` query param declared
    // allowEmptyValue:true. allowEmptyValue means the server tolerates an empty
    // value IF the client chooses to send the key — it does NOT mean the SDK
    // must always send the key. When the caller omits status (null), the built
    // request URL must carry no `status` key at all rather than a spurious
    // empty `status=` pair.
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $api = new PetApi($client, $config);
    try {
        $api->findPetsByStatus(new FindPetsByStatusOptions());
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured URL
    }
    expect($client->capturedUrl)->not->toContain('status=');
})->group('operations041');

test('options with no value leave out the allowEmptyValue parameter', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));
    try {
        $api->findPetsByStatus();
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured URL
    }
    expect($client->capturedUrl)->not->toContain('status=');
})->group('options002');

test('an allowEmptyValue query parameter is omitted when its value is null', function (): void {
    // Same wire contract as the serializationwire 010 test below: a null value in the options object
    // is omitted from the query, and the allowEmptyValue flag does not force an empty key.
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));
    try {
        $api->findPetsByStatus(new FindPetsByStatusOptions());
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured URL
    }
    expect($client->capturedUrl)->not->toContain('status=');
})->group('serializationwire001');

test('omitting an optional status array sends no status key in the query', function (): void {
    // findPetsByStatus has an optional `status` query param declared
    // allowEmptyValue:true. allowEmptyValue means the server tolerates an empty
    // value IF the client chooses to send the key — it does NOT mean the SDK
    // must always send the key. When the caller omits status (null), the built
    // request URL must carry no `status` key at all rather than a spurious
    // empty `status=` pair.
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $api = new PetApi($client, $config);
    try {
        $api->findPetsByStatus(new FindPetsByStatusOptions());
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured URL
    }
    expect($client->capturedUrl)->not->toContain('status=');
})->group('serializationwire010');

test('an allowEmptyValue query parameter is sent when its value is an empty string', function (): void {
    // When the caller explicitly supplies an empty value for the
    // allowEmptyValue param, the key IS present with an empty value: `status=`.
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $api = new PetApi($client, $config);
    try {
        $api->findPetsByStatus(new FindPetsByStatusOptions(''));
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured URL
    }
    expect($client->capturedUrl)->toContain('status=');
})->group('operations003');

test('find pets by status explicit empty status sends status key in query', function (): void {
    // When the caller explicitly supplies an empty value for the
    // allowEmptyValue param, the key IS present with an empty value: `status=`.
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $api = new PetApi($client, $config);
    try {
        $api->findPetsByStatus(new FindPetsByStatusOptions(''));
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured URL
    }
    expect($client->capturedUrl)->toContain('status=');
})->group('operations040');

test('includes empty value param in query string when value is empty string', function (): void {
    $client = new CapturingApiClient();
    (new TestableApi($client, new Configuration('http://localhost')))->call(
        'GET',
        '/test/echo',
        ['filter' => ''],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedUrl)->toBe('http://localhost/test/echo?filter=');
})->group('serializationwire016');

test('an array query parameter is expanded into one pair per element by default', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/test/echo',
        ['tags' => ['a', 'b']],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedUrl)->toContain('tags=a&tags=b');
})->group('serializationwire009');

test('serializes boolean query params', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/test/echo',
        ['active' => true],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedUrl)->toContain('active=true');
})->group('serializationwire020');

test('serializes number query params', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/test/echo',
        ['limit' => 10],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedUrl)->toContain('limit=10');
    expect($client->capturedUrl)->not->toContain('limit=10.0');
})->group('serializationwire023');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an exploded object field named like another query parameter leaves both pairs in declaration order', function (): void {
    $client = new CapturingApiClient();
    $testApi = new TestableApi($client, new Configuration('http://localhost'));
    $query = ValueSerializer::putQueryParam(
        [],
        'criteria',
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ValueSerializer::serializeStyled('criteria', ['breed' => 'pug', 'limit' => 1], 'query', 'object', null, 'form', true)
    );
    $query = ValueSerializer::putQueryParam(
        $query,
        'limit',
        ValueSerializer::serializeStyled('limit', 2, 'query', 'integer', null, 'form', true)
    );
    $testApi->call('GET', '/test/echo', $query, [], null, ['application/json'], 'application/json');
    expect($client->capturedUrl)->toBe('http://localhost/test/echo?breed=pug&limit=1&limit=2');
})->group('serializationwire514');

test('a call with no query parameters sends no query string', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedUrl)->not->toContain('?');
})->group('serializationwire015');

test('a base URL with a trailing slash does not produce a double slash in the request URL', function (): void {
    // baseUrl='http://host/' + path='/v1/thing' must produce
    // 'http://host/v1/thing', not 'http://host//v1/thing' which most
    // servers route to 404.
    $client = new CapturingApiClient();
    $config = new Configuration('http://host/');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/v1/thing',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedUrl)->toBe('http://host/v1/thing');
})->group('operations007');

// -- server variable overrides via Configuration --

test('server variable overrides resolve in base URL', function (): void {
    $config = Configuration::builder()
        ->server(Servers::server1(), ['environment' => 'staging'])
        ->build();
    expect($config->baseUrl)->toBe('https://staging.example.com/api/v3');
})->group('options003');

test('default server variables produce correct base URL', function (): void {
    $config = Configuration::builder()
        ->server(Servers::server1())
        ->build();
    expect($config->baseUrl)->toBe('https://api.example.com/api/v3');
})->group('operations009');

test('an invalid enum value raises an error', function (): void {
    expect(fn () => Configuration::builder()
        ->server(Servers::server1(), ['environment' => 'invalid'])
        ->build())->toThrow(\InvalidArgumentException::class);
})->group('errors032');

test('API request uses resolved server URL', function (): void {
    $config = Configuration::builder()
        ->server(Servers::server1(), ['environment' => 'staging'])
        ->build();
    expect($config->baseUrl)->toStartWith('https://staging.example.com/api/v3');
})->group('operations005');

// -- content-type deserialization --

test('skips deserialization for non json content type', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            return new ApiHttpResponse(200, 'hello', new ResponseHeaders(['Content-Type' => 'text/plain']));
        }
    };
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['text/plain'],
        'application/json',
        'string'
    );
    expect($result)->toBe('hello');
})->group('serializationwire025');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a text plain body for a model return is rejected naming the content type', function (string $returnType, string $contentType): void {
    $client = new readonly class ($contentType) implements ApiClient {
        public function __construct(private string $contentType)
        {
        }

        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            return new ApiHttpResponse(200, 'hello', new ResponseHeaders(['Content-Type' => $this->contentType]));
        }
    };
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);

    expect(fn () => $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json',
        $returnType
    ))
        ->toThrow(
            \PetstoreClient\Errors\SerializationException::class,
            "Content-Type '" . explode(';', $contentType)[0] . "'"
        );
})->group('errors035')
    ->with([\PetstoreClient\Models\Pet::class, 'int', 'array<string>'])
    ->with(['text/plain; charset=utf-8', 'application/octet-stream', 'image/png']);

test('an unexpected content type error names the operation rather than the HTTP verb', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            return new ApiHttpResponse(200, 'hello', new ResponseHeaders(['Content-Type' => 'text/plain']));
        }
    };
    $testApi = new TestableApi($client, new Configuration('http://localhost'));

    try {
        $testApi->callOperation('testOperation', '/test/echo', 'GET', '/test/echo', returnType: 'int');
        test()->fail('Expected exception not thrown');
    } catch (\PetstoreClient\Errors\SerializationException $e) {
        expect($e->getMessage())->toContain('for TestableApi.testOperation:');
        expect($e->getMessage())->not->toContain('GET');
    }
})->group('errors054');

test('a binary return type gets the raw bytes of a JSON body', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new ApiHttpResponse(200, '{"id":7,"name":"photo"}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['image/jpeg', 'application/json'],
        'application/json',
        'string'
    );
    expect($result)->toBe('{"id":7,"name":"photo"}');
})->group('serializationwire060');

test('vendor JSON media types such as application problem json are parsed as JSON', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new ApiHttpResponse(200, '{"title":"Not Found"}', new ResponseHeaders(['Content-Type' => 'application/problem+json']));
        }
    };
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json',
        'object'
    );
    expect($result)->toBeArray();
    /** @var array<string, mixed> $result */
    expect($result['title'])->toBe('Not Found');
})->group('serializationwire005');

// -- body serialization by content type --

test('a text plain body is serialized as text', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        'hello world',
        ['application/json'],
        'text/plain'
    );
    expect($client->capturedBody)->not->toBeNull();
    expect($client->capturedBody)->toBeString();
    expect($client->capturedBody)->toContain('hello world');
})->group('serializationwire024');

test('serializes form urlencoded body', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        ['name' => 'alice'],
        ['application/json'],
        'application/x-www-form-urlencoded'
    );
    expect($client->capturedBody)->not->toBeNull();
    expect($client->capturedBody)->toBeString();
    expect($client->capturedBody)->toContain('name=alice');
})->group('serializationwire021');

test('a form-urlencoded body encodes a space as a plus sign and never as %20', function (): void {
    // application/x-www-form-urlencoded bodies encode a space as '+'
    // (WHATWG form-encoding), matching the other 11 SDKs, not '%20'.
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        ['q' => 'a b c'],
        ['application/json'],
        'application/x-www-form-urlencoded'
    );
    expect($client->capturedBody)->toBe('q=a+b+c');
})->group('serializationwire012');

test('a form urlencoded body keeps only the unreserved set literal and escapes the rest', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        ['k~*' => "a~b*c!'()"],
        ['application/json'],
        'application/x-www-form-urlencoded'
    );
    expect($client->capturedBody)->toBe('k~%2A=a~b%2Ac%21%27%28%29');
})->group('serializationwire057');

test('a form encoded body writes date times durations numbers and booleans in canonical text', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call('POST', '/test/echo', [], [], [
        'at' => new \DateTime('2024-01-15T10:00:00+00:00'),
        'status' => \PetstoreClient\Models\PetStatusEnum::SOLD,
        'ratio' => 1.0,
        'flag' => true,
        'tags' => ['a', null, 'b'],
    ], ['application/json'], 'application/x-www-form-urlencoded');
    expect($client->capturedBody)->toBe(
        'at=2024-01-15T10%3A00%3A00.000%2B00%3A00&status=sold&ratio=1.0&flag=true&tags=a&tags=b'
    );
})->group('serialization040');

test('a form field whose encoding sets allow Reserved keeps reserved characters literal', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));
    try {
        $api->setPetPreferences(7, new SetPetPreferencesOptions(nickname: 'rex', route: 'v1.0/beta:rc1 a#b'));
    } catch (\Exception) {
        /* Response deserialization may fail; only the captured body matters. */
    }
    expect($client->capturedBody)->toBe('nickname=rex&route=v1.0/beta:rc1%20a%23b');
})->group('serializationwire501');

test('a form field whose encoding declares a style is written with that styles separator', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));
    try {
        $api->setPetPreferences(1, new SetPetPreferencesOptions(nickname: 'rex', aliases: ['a b', 'c']));
    } catch (\Exception) {
        /* Response deserialization may fail; only the captured body matters. */
    }
    expect($client->capturedBody)->toBe('nickname=rex&aliases=a+b%7Cc');
})->group('serializationwire502');

test('a multipart part whose encoding declares a content type sends it after its disposition', function (): void {
    $sent = '';
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$sent): MockResponse {
            $body = $options['body'] ?? '';
            if ($body instanceof \Closure) {
                while (is_string($chunk = $body(16384)) && $chunk !== '') {
                    $sent .= $chunk;
                }
            } elseif (is_iterable($body)) {
                foreach ($body as $chunk) {
                    $sent .= is_string($chunk) ? $chunk : '';
                }
            } elseif (is_string($body)) {
                $sent = $body;
            }
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('{"code":200}', ['http_code' => 200, 'response_headers' => ['Content-Type: application/json']]);
        }
    );
    $path = (string) tempnam(sys_get_temp_dir(), 'part_');
    file_put_contents($path, 'file-bytes');
    try {
        $api = new PetApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'));
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api->attachPetFiles(1, new AttachPetFilesOptions(file: \PetstoreClient\BodySource::ofFile($path), caption: 'hello'));
    } catch (\Exception) {
        /* Response deserialization may fail; only the sent body matters. */
    } finally {
        @unlink($path);
    }
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($sent)->toContain("Content-Disposition: form-data; name=\"caption\"\r\nContent-Type: text/markdown\r\nX-Caption-Format: commonmark\r\n\r\nhello\r\n");
    expect($sent)->toContain("name=\"file\"; filename=\"");
    expect($sent)->toContain("\r\n\r\nfile-bytes\r\n");
    expect(substr_count($sent, 'X-Caption-Format'))->toBe(1);
    expect(substr_count($sent, 'text/markdown'))->toBe(1);
})->group('serializationwire503');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a nested multipart part keeps the property order and ends with its delimiter and a blank line', function (): void {
    $sent = '';
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$sent): MockResponse {
            $body = $options['body'] ?? '';
            if ($body instanceof \Closure) {
                while (is_string($chunk = $body(16384)) && $chunk !== '') {
                    $sent .= $chunk;
                }
            } elseif (is_iterable($body)) {
                foreach ($body as $chunk) {
                    $sent .= is_string($chunk) ? $chunk : '';
                }
            } elseif (is_string($body)) {
                $sent = $body;
            }
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('{}', ['http_code' => 200, 'response_headers' => ['Content-Type: application/json']]);
        }
    );
    $part = new \PetstoreClient\EncodedPart(
        new \PetstoreClient\Models\Medication('1', '2'),
        'multipart/mixed',
        [],
        ['named' => [], 'prefix' => [], 'item' => null]
    );

    (new StubbedDefaultApiClient($mock))
        ->sendRequest('POST', 'http://localhost/items', ['Content-Type' => 'multipart/form-data'], ['outer' => $part]);

    expect(preg_match('~multipart/mixed; boundary="?([0-9a-f-]{36})~', $sent, $found))->toBe(1);
    $inner = $found[1] ?? '';
    expect($sent)->toContain(
        "\r\n\r\n--{$inner}\r\nContent-Disposition: form-data; name=\"drugName\"\r\n\r\n1\r\n"
        . "--{$inner}\r\nContent-Disposition: form-data; name=\"dosage\"\r\n\r\n2\r\n--{$inner}--\r\n\r\n--"
    );
})->group('langphp862');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a multipart part whose encoding lists several content types is sent with the one the caller picks', function (): void {
    $sent = '';
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$sent): MockResponse {
            $body = $options['body'] ?? '';
            if ($body instanceof \Closure) {
                while (is_string($chunk = $body(16384)) && $chunk !== '') {
                    $sent .= $chunk;
                }
            } elseif (is_iterable($body)) {
                foreach ($body as $chunk) {
                    $sent .= is_string($chunk) ? $chunk : '';
                }
            } elseif (is_string($body)) {
                $sent = $body;
            }
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('{"code":200}', ['http_code' => 200, 'response_headers' => ['Content-Type: application/json']]);
        }
    );
    $path = (string) tempnam(sys_get_temp_dir(), 'image_');
    file_put_contents($path, 'image-bytes');
    try {
        $api = new PetApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'));
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api->attachPetImage(1, new AttachPetImageOptions(image: \PetstoreClient\BodySource::ofFile($path), imageContentType: 'image/jpeg'));
    } catch (\Exception) {
        /* Response deserialization may fail; only the sent body matters. */
    } finally {
        @unlink($path);
    }
    expect($sent)->toContain("Content-Type: image/jpeg\r\n\r\nimage-bytes");
})->group('serializationwire504');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a multipart part whose encoding lists several content types sends the SDK default when none is picked', function (): void {
    $sent = '';
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$sent): MockResponse {
            $body = $options['body'] ?? '';
            if ($body instanceof \Closure) {
                while (is_string($chunk = $body(16384)) && $chunk !== '') {
                    $sent .= $chunk;
                }
            } elseif (is_iterable($body)) {
                foreach ($body as $chunk) {
                    $sent .= is_string($chunk) ? $chunk : '';
                }
            } elseif (is_string($body)) {
                $sent = $body;
            }
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('{"code":200}', ['http_code' => 200, 'response_headers' => ['Content-Type: application/json']]);
        }
    );
    $path = (string) tempnam(sys_get_temp_dir(), 'image_');
    file_put_contents($path, 'image-bytes');
    try {
        $api = new PetApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'));
        $api->attachPetImage(1, new AttachPetImageOptions(image: \PetstoreClient\BodySource::ofFile($path)));
    } catch (\Exception) {
        /* Response deserialization may fail; only the sent body matters. */
    } finally {
        @unlink($path);
    }
    expect($sent)->toContain("Content-Type: application/octet-stream\r\n\r\nimage-bytes");
})->group('serializationwire505');

test('a chosen content type outside the declared list is refused and nothing is sent', function (): void {
    $sent = '';
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$sent): MockResponse {
            $body = $options['body'] ?? '';
            if ($body instanceof \Closure) {
                while (is_string($chunk = $body(16384)) && $chunk !== '') {
                    $sent .= $chunk;
                }
            } elseif (is_iterable($body)) {
                foreach ($body as $chunk) {
                    $sent .= is_string($chunk) ? $chunk : '';
                }
            } elseif (is_string($body)) {
                $sent = $body;
            }
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('{"code":200}', ['http_code' => 200, 'response_headers' => ['Content-Type: application/json']]);
        }
    );
    $path = (string) tempnam(sys_get_temp_dir(), 'image_');
    file_put_contents($path, 'image-bytes');
    try {
        $api = new PetApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'));
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(fn (): mixed => $api->attachPetImage(1, new AttachPetImageOptions(image: \PetstoreClient\BodySource::ofFile($path), imageContentType: 'text/html')))
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            ->toThrow(SerializationException::class, "Part 'image' content type 'text/html' is not one of: image/png, image/jpeg");
    } finally {
        @unlink($path);
    }
    expect($sent)->toBe('');
})->group('serializationwire506');

test('a supplied part header with no fixed value is sent on its part after the fixed headers', function (): void {
    $sent = '';
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$sent): MockResponse {
            $body = $options['body'] ?? '';
            if ($body instanceof \Closure) {
                while (is_string($chunk = $body(16384)) && $chunk !== '') {
                    $sent .= $chunk;
                }
            } elseif (is_iterable($body)) {
                foreach ($body as $chunk) {
                    $sent .= is_string($chunk) ? $chunk : '';
                }
            } elseif (is_string($body)) {
                $sent = $body;
            }
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('{"code":200}', ['http_code' => 200, 'response_headers' => ['Content-Type: application/json']]);
        }
    );
    $path = (string) tempnam(sys_get_temp_dir(), 'image_');
    file_put_contents($path, 'image-bytes');
    try {
        $api = new PetApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'));
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api->attachPetImage(1, new AttachPetImageOptions(image: \PetstoreClient\BodySource::ofFile($path), note: 'hi', noteXNoteId: 'n-42'));
    } catch (\Exception) {
        /* Response deserialization may fail; only the sent body matters. */
    } finally {
        @unlink($path);
    }
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($sent)->toContain("Content-Disposition: form-data; name=\"note\"\r\nContent-Type: text/plain\r\nX-Note-Format: plain\r\nX-Note-Id: n-42\r\n\r\nhi\r\n");
})->group('serializationwire507');

test('a part header value holding a line break is refused and nothing is sent', function (): void {
    $sent = '';
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$sent): MockResponse {
            $body = $options['body'] ?? '';
            if ($body instanceof \Closure) {
                while (is_string($chunk = $body(16384)) && $chunk !== '') {
                    $sent .= $chunk;
                }
            } elseif (is_iterable($body)) {
                foreach ($body as $chunk) {
                    $sent .= is_string($chunk) ? $chunk : '';
                }
            } elseif (is_string($body)) {
                $sent = $body;
            }
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('{"code":200}', ['http_code' => 200, 'response_headers' => ['Content-Type: application/json']]);
        }
    );
    $path = (string) tempnam(sys_get_temp_dir(), 'image_');
    file_put_contents($path, 'image-bytes');
    try {
        $api = new PetApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'));
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(fn (): mixed => $api->attachPetImage(1, new AttachPetImageOptions(image: \PetstoreClient\BodySource::ofFile($path), note: 'hi', noteXNoteId: "a\r\nX-Evil: 1")))
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            ->toThrow(SerializationException::class, "Part header 'X-Note-Id' of part 'note' contains a line break or control character");
    } finally {
        @unlink($path);
    }
    expect($sent)->toBe('');
})->group('serializationwire508');

test('a part header the caller does not supply is not sent and the fixed one still is', function (): void {
    $sent = '';
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$sent): MockResponse {
            $body = $options['body'] ?? '';
            if ($body instanceof \Closure) {
                while (is_string($chunk = $body(16384)) && $chunk !== '') {
                    $sent .= $chunk;
                }
            } elseif (is_iterable($body)) {
                foreach ($body as $chunk) {
                    $sent .= is_string($chunk) ? $chunk : '';
                }
            } elseif (is_string($body)) {
                $sent = $body;
            }
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('{"code":200}', ['http_code' => 200, 'response_headers' => ['Content-Type: application/json']]);
        }
    );
    $path = (string) tempnam(sys_get_temp_dir(), 'image_');
    file_put_contents($path, 'image-bytes');
    try {
        $api = new PetApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'));
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api->attachPetImage(1, new AttachPetImageOptions(image: \PetstoreClient\BodySource::ofFile($path), note: 'hi'));
    } catch (\Exception) {
        /* Response deserialization may fail; only the sent body matters. */
    } finally {
        @unlink($path);
    }
    expect($sent)->toContain("Content-Type: text/plain\r\nX-Note-Format: plain\r\n\r\nhi\r\n");
})->group('serializationwire509');

test('form urlencoded body writes a nested object field as JSON', function (): void {
    $cases = [
        [['location' => ['lat' => 1.5]], 'location=%7B%22lat%22%3A1.5%7D'],
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        [['location' => [['lat' => 1.5], ['lat' => 2.5]]], 'location=%7B%22lat%22%3A1.5%7D&location=%7B%22lat%22%3A2.5%7D'],
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        [['labels' => new \PetstoreClient\EncodedPart(['a', 'b'], 'application/json', [])], 'labels=%5B%22a%22%2C%22b%22%5D'],
    ];
    foreach ($cases as [$form, $expected]) {
        $client = new CapturingApiClient();
        $testApi = new TestableApi($client, new Configuration('http://localhost'));
        $testApi->call(
            'POST',
            '/test/echo',
            [],
            [],
            $form,
            ['application/json'],
            'application/x-www-form-urlencoded'
        );
        expect($client->capturedBody)->toBe($expected);
    }
})->group('serializationwire014');

test('a binary request body is sent as is', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        "\x01\x02\x03",
        ['application/json'],
        'application/octet-stream'
    );
    expect($client->capturedBody)->toBe("\x01\x02\x03");
})->group('operations014');

// -- header flow-through --

test('an empty content type defaults to application json', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        [],
        ['application/json'],
        ''
    );
    expect($client->capturedHeaders['Content-Type'] ?? '')->toBe('application/json');
})->group('serializationwire007');

test('all headers from selector flow through', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        [],
        ['application/json'],
        'application/json'
    );
    expect($client->capturedHeaders)->toHaveKey('Accept');
    expect($client->capturedHeaders)->toHaveKey('Content-Type');
})->group('operations002');

// -- Default header merge order (Gap C / R5-1) --
//
// Canonical cross-SDK scenario: a caller's config default `Accept` must win
// over the operation-negotiated Accept. selectHeaders() runs first (negotiating
// Accept from $accepts), then config->defaultHeaders is merged OVER it
// (matching java putAll, python, elixir). RED in ruby before its merge-order
// fix; GREEN in PHP (base_api array_merge puts the config defaults last).

test('a default Accept header from the configuration wins over the operation negotiated Accept', function (): void {
    $client = new CapturingApiClient();
    $config = Configuration::builder()
        ->baseUrl('http://localhost')
        ->defaultHeader('Accept', 'application/xml')
        ->build();
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedHeaders['Accept'] ?? null)->toBe('application/xml');
})->group('operations008');

test('config default header overrides operation negotiated Accept', function (): void {
    $client = new CapturingApiClient();
    $config = Configuration::builder()
        ->baseUrl('http://localhost')
        ->defaultHeader('Accept', 'application/xml')
        ->build();
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedHeaders['Accept'] ?? null)->toBe('application/xml');
})->group('options001');

test('an explicit Accept header parameter beats the config default and the negotiated Accept', function (): void {
    $client = new CapturingApiClient();
    $config = Configuration::builder()
        ->baseUrl('http://localhost')
        ->defaultHeader('Accept', 'application/xml')
        ->build();
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/test/echo',
        [],
        ['Accept' => 'text/csv'],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedHeaders['Accept'] ?? null)->toBe('text/csv');
    expect(array_keys(array_change_key_case($client->capturedHeaders, CASE_LOWER)))
        ->toContain('accept');
})->group('operations004');

test('a default header in another case replaces the negotiated one instead of joining it', function (): void {
    $client = new CapturingApiClient();
    $config = Configuration::builder()
        ->baseUrl('http://localhost')
        ->defaultHeader('accept', 'application/vnd.x+json')
        ->build();
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    $names = array_filter(
        array_keys($client->capturedHeaders),
        static fn (string $name): bool => strtolower($name) === 'accept',
    );
    expect(array_values($names))->toBe(['accept']);
    expect($client->capturedHeaders['accept'] ?? null)->toBe('application/vnd.x+json');
})->group('headers030');

test('a per call header replaces a default header of the same name', function (): void {
    $client = new CapturingApiClient();
    $config = Configuration::builder()
        ->baseUrl('http://localhost')
        ->defaultHeader('X-Tenant', 'default-tenant')
        ->build();
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'GET',
        '/test/echo',
        [],
        ['X-Tenant' => 'per-call-tenant'],
        null,
        ['application/json'],
        'application/json'
    );
    $tenantValues = array_filter(
        $client->capturedHeaders,
        static fn (string $name): bool => strcasecmp($name, 'X-Tenant') === 0,
        ARRAY_FILTER_USE_KEY
    );
    expect(array_values($tenantValues))->toBe(['per-call-tenant']);
})->group('operations001');

test('form urlencoded body keeps a well formed surrogate pair', function (): void {
    // U+1F600 is a surrogate pair in UTF-16 and four UTF-8 bytes; the form body must carry
    // exactly those bytes percent-encoded, with no lone surrogate.
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        ['q' => "\u{1F600}"],
        ['application/json'],
        'application/x-www-form-urlencoded'
    );
    expect($client->capturedBody)->toBe('q=%F0%9F%98%80');
})->group('serializationwire013');

// -- BinaryResponseTests --

test('octet stream response decoded as base64 bytes', function (): void {
    $binaryData = "\x89\x50\x4E\x47\x0D\x0A\x1A\x0A";
    $encoded = base64_encode($binaryData);
    $client = new class implements ApiClient {
        public string $body = '';
        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new ApiHttpResponse(200, $this->body, new ResponseHeaders(['Content-Type' => 'application/octet-stream']));
        }
    };
    $client->body = $encoded;
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/octet-stream'],
        'application/octet-stream',
        'string'
    );
    expect($result)->toBe($binaryData);
})->group('serializationwire018');

test('image png response decoded as bytes', function (): void {
    $binaryData = "\x89\x50\x4E\x47\x0D\x0A\x1A\x0A\x00\x00\x00\x0D";
    $encoded = base64_encode($binaryData);
    $client = new class implements ApiClient {
        public string $body = '';
        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            return new ApiHttpResponse(200, $this->body, new ResponseHeaders(['Content-Type' => 'image/png']));
        }
    };
    $client->body = $encoded;
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/api/img',
        [],
        [],
        null,
        ['image/png'],
        'image/png',
        'string'
    );
    expect($result)->toBe($binaryData);
})->group('operations012');

test('octet stream binary response roundtrips exactly via base64 decode', function (): void {
    // Use a byte sequence containing NUL (0x00) and a high byte (0xFF)
    // that would be mangled by any naive UTF-8 string conversion.
    $binaryData = "\x00\xFF\x42";
    $encoded = base64_encode($binaryData);
    $client = new class implements ApiClient {
        public string $body = '';
        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new ApiHttpResponse(200, $this->body, new ResponseHeaders(['Content-Type' => 'application/octet-stream']));
        }
    };
    $client->body = $encoded;
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/api/bin',
        [],
        [],
        null,
        ['application/octet-stream'],
        'application/octet-stream',
        'string'
    );
    expect($result)->toBe($binaryData);
    assert(is_string($result));
    expect(strlen($result))->toBe(3);
})->group('serializationwire017');

test('an empty binary response body yields no value', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            return new ApiHttpResponse(200, '', new ResponseHeaders(['Content-Type' => 'application/octet-stream']));
        }
    };
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/api/bin',
        [],
        [],
        null,
        ['application/octet-stream'],
        'application/octet-stream'
    );
    expect($result)->toBeNull();
})->group('serializationwire006');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a success body of only white space is decoded and fails and only an empty body is no data', function (string $body): void {
    $client = new readonly class ($body) implements ApiClient {
        public function __construct(private string $body)
        {
        }

        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            return new ApiHttpResponse(200, $this->body, new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
    $testApi = new TestableApi($client, new Configuration('http://localhost'));
    $call = static fn (): mixed => $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        null,
        \PetstoreClient\Models\Pet::class
    );
    if ($body === '') {
        expect($call())->toBeNull();
    } else {
        expect($call)->toThrow(SerializationException::class);
    }
})->group('serializationwire515')->with(["\n", " \t\r\n", '']);

test('an application json response is parsed to an object', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new ApiHttpResponse(200, '{"id":42,"name":"test"}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        null,
        'object'
    );
    expect($result)->toBe(['id' => 42, 'name' => 'test']);
})->group('serializationwire003');

test('a text plain response returns a string', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            return new ApiHttpResponse(200, 'hello world', new ResponseHeaders(['Content-Type' => 'text/plain']));
        }
    };
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['text/plain'],
        null,
        'string'
    );
    expect($result)->toBeString();
    expect($result)->toBe('hello world');
})->group('operations017');

test('an empty response body yields a null result', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            return new ApiHttpResponse(200, '', new ResponseHeaders(['Content-Type' => 'application/octet-stream']));
        }
    };
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/octet-stream'],
        null
    );
    expect($result)->toBeNull();
})->group('operations010');

// -- NullBodyContentTypeTests --

test('a POST with a null body sends no Content-Type header', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedHeaders)->not->toHaveKey('Content-Type');
})->group('operations013');

test('a request with no body sends no Content-Type header', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'DELETE',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json'
    );
    expect($client->capturedBody)->toBeNull();
    expect($client->capturedHeaders)->not->toHaveKey('Content-Type');
})->group('operations131');

test('empty string body includes content type', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        '',
        ['application/json'],
        'application/json'
    );
    expect($client->capturedHeaders)->toHaveKey('Content-Type');
})->group('operations011');

test('empty json object body includes content type', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        '{}',
        ['application/json'],
        'application/json'
    );
    expect($client->capturedHeaders)->toHaveKey('Content-Type');
    expect($client->capturedHeaders['Content-Type'])->toBe('application/json');
})->group('serializationwire008');

/**
 * A transport that answers 503 for the first $failures requests and 200 after,
 * recording the Authorization header of every request it receives.
 *
 * @param \ArrayObject<int, string> $seen
 */
function flakyTransportApi(int $failures, \ArrayObject $seen, ?Authenticator $auth): TestableApi
{
    $mock = new \Symfony\Component\HttpClient\MockHttpClient(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        function (string $method, string $url, array $options) use ($failures, $seen): \Symfony\Component\HttpClient\Response\MockResponse {
            $authorization = '';
            /** @var array<int, string> $lines */
            $lines = $options['headers'] ?? [];
            foreach ($lines as $line) {
                if (stripos($line, 'authorization:') === 0) {
                    $authorization = trim(substr($line, strlen('authorization:')));
                }
            }
            $seen[] = $authorization;
            $status = count($seen) <= $failures ? 503 : 200;

            return new \Symfony\Component\HttpClient\Response\MockResponse(
                '{"ok":true}',
                ['http_code' => $status, 'response_headers' => ['Content-Type' => 'application/json']]
            );
        }
    );

    return new TestableApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'), $auth);
}

test('a retry asks the authenticator for the headers again', function (): void {
    $auth = new class implements Authenticator {
        private int $issued = 0;

        public function getHost(): string
        {
            return '';
        }

        public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
        {
            $this->issued++;

            return ['Authorization' => 'Bearer t' . $this->issued];
        }

        public function getQueryParams(): array
        {
            return [];
        }

        public function getCookieParams(): array
        {
            return [];
        }
    };
    /** @var \ArrayObject<int, string> $seen */
    $seen = new \ArrayObject();
    $api = flakyTransportApi(2, $seen, $auth);

    $result = $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object');

    expect($result)->toBeArray();
    expect($seen->getArrayCopy())->toBe(['Bearer t1', 'Bearer t2', 'Bearer t3']);
})->group('retries005');

test('a request still receiving a retryable status is attempted up to the limit then fails', function (): void {
    /** @var \ArrayObject<int, string> $seen */
    $seen = new \ArrayObject();
    $api = flakyTransportApi(99, $seen, null);

    expect(fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null))
        ->toThrow(ServerException::class);
    expect(count($seen))->toBe(3);
})->group('misc167');

/**
 * A transport that answers 401 to every API call. Its token endpoint issues a token for
 * the first $tokens requests and fails after that. Every request is appended to $requests.
 *
 * @param \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests
 */
function alwaysUnauthorizedApiClient(\ArrayObject $requests, int $tokens): ApiClient
{
    return new class ($requests, $tokens) implements ApiClient {
        private int $issued = 0;

        /** @param \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
        public function __construct(private readonly \ArrayObject $requests, private readonly int $tokens)
        {
        }

        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            $this->requests[] = ['url' => $url, 'headers' => $headers];
            if ($url === 'https://auth.example.com/token') {
                $this->issued++;
                if ($this->issued > $this->tokens) {
                    /* phpcs:ignore Generic.Files.LineLength.TooLong */
                    return new ApiHttpResponse(500, '{"error":"server_error"}', new ResponseHeaders(['Content-Type' => 'application/json']));
                }
                return new ApiHttpResponse(
                    200,
                    (string) json_encode(['access_token' => 't' . $this->issued, 'expires_in' => 3600]),
                    new ResponseHeaders(['Content-Type' => 'application/json'])
                );
            }
            return new ApiHttpResponse(401, '{}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
}

test('a failed re authentication leaves the 401 as it is', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = alwaysUnauthorizedApiClient($requests, 1);
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost'), $auth);

    expect(fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object'))
        ->toThrow(UnauthorizedException::class);
    $apiCalls = array_filter(
        $requests->getArrayCopy(),
        static fn (array $r): bool => $r['url'] !== 'https://auth.example.com/token'
    );
    expect($apiCalls)->toHaveCount(1);
})->group('authintegration001');

test('a 401 is replayed only for an authenticator that can drop its access token', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $dropping = new class extends \PetstoreClient\Auth\BaseAuthenticator {
        private int $generation = 1;

        public function getHost(): string
        {
            return 'http://localhost';
        }

        /** @return array<string, string> */
        public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
        {
            return ['Authorization' => 'Bearer t' . $this->generation];
        }

        public function invalidateAccessToken(): void
        {
            $this->generation++;
        }
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $holdingNone = new class extends \PetstoreClient\Auth\BaseAuthenticator implements \PetstoreClient\Auth\HttpAwareAuthenticator {
        public function getHost(): string
        {
            return 'http://localhost';
        }

        public function setApiClient(ApiClient $apiClient): void
        {
        }

        /** @return array<string, string> */
        public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
        {
            return ['Authorization' => 'Bearer fixed'];
        }
    };

    foreach ([$dropping, $holdingNone] as $auth) {
        $api = new TestableApi(alwaysUnauthorizedApiClient($requests, 2), new Configuration('http://localhost'), $auth);
        expect(fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object'))
            ->toThrow(UnauthorizedException::class);
    }

    expect(array_map(static fn (array $r): string => $r['headers']['Authorization'], $requests->getArrayCopy()))
        ->toBe(['Bearer t1', 'Bearer t2', 'Bearer fixed']);
})->group('langphp094');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('several cookie credentials keep the order of the requirement and an empty Cookie header counts as absent', function (): void {
    $cookie = static fn (string $name): ApiKeyAuthenticator =>
        new ApiKeyAuthenticator('http://localhost', $name, 'v', ApiKeyLocation::COOKIE);
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));
    $auth = new \PetstoreClient\Auth\CompositeAuthenticator([$cookie('zCookie'), $cookie('aCookie')]);

    $api->call('GET', '/items', [], ['Cookie' => ''], null, ['application/json'], null, 'object', $auth);

    expect($client->capturedHeaders['Cookie'])->toBe('zCookie=v; aCookie=v');
})->group('langphp095');

test('reports a second 401 as Unauthorized after exactly one replay', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = alwaysUnauthorizedApiClient($requests, 2);
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost'), $auth);

    expect(fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object'))
        ->toThrow(UnauthorizedException::class);
    $apiCalls = array_filter(
        $requests->getArrayCopy(),
        static fn (array $r): bool => $r['url'] !== 'https://auth.example.com/token'
    );
    expect($apiCalls)->toHaveCount(2);
})->group('retries008');

test('a per call authorization header replaces the authenticators and a 401 to it renews nothing', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = alwaysUnauthorizedApiClient($requests, 2);
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost'), $auth);

    expect(fn (): mixed => $api->callWithHeaders(['authorization' => 'Bearer mine']))
        ->toThrow(UnauthorizedException::class);
    $apiCalls = array_values(array_filter(
        $requests->getArrayCopy(),
        static fn (array $r): bool => $r['url'] !== 'https://auth.example.com/token'
    ));
    expect($apiCalls)->toHaveCount(1);
    $sent = array_filter(
        $apiCalls[0]['headers'],
        static fn (string $name): bool => strtolower($name) === 'authorization',
        ARRAY_FILTER_USE_KEY
    );
    expect(array_values($sent))->toBe(['Bearer mine']);
})->group('authintegration020');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a streamed request body is sent once so after a 401 that invalidates the token it is not replayed', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = alwaysUnauthorizedApiClient($requests, 2);
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost'), $auth);
    $stream = fopen('php://temp', 'w+');
    assert(is_resource($stream));
    fwrite($stream, 'payload');
    rewind($stream);

    try {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api->call('POST', '/items', [], [], \PetstoreClient\BodySource::once($stream), ['application/json'], 'application/octet-stream', 'object');
        test()->fail('Expected the 401 to be raised');
    } catch (UnauthorizedException $unauthorized) {
        expect($unauthorized->getStatusCode())->toBe(401);
    }
    $apiCalls = array_filter(
        $requests->getArrayCopy(),
        static fn (array $r): bool => $r['url'] !== 'https://auth.example.com/token'
    );
    expect($apiCalls)->toHaveCount(1);
})->group('retries045');

test('a 401 is not replayed when the authenticator cannot refresh its token', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = alwaysUnauthorizedApiClient($requests, 0);
    $api = new TestableApi(
        $client,
        new Configuration('http://localhost'),
        new BearerAuthenticator('https://api.example.com', 'static-token')
    );

    expect(fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object'))
        ->toThrow(UnauthorizedException::class);
    expect($requests)->toHaveCount(1);
})->group('retries002');

/**
 * A digest authenticator for Mufasa whose client nonce is fixed to `c`.
 */
function digestAuthenticator(): DigestAuthenticator
{
    $auth = new DigestAuthenticator('https://api.example.com', 'Mufasa', implode(' ', ['Circle', 'of', 'Life']));
    (new \ReflectionProperty(DigestAuthenticator::class, 'cnonceSource'))->setValue(
        $auth,
        static fn (): string => 'c'
    );

    return $auth;
}

/**
 * The 401 a server sends with its Digest challenge.
 */
function digestChallenge(): ApiHttpResponse
{
    return new ApiHttpResponse(401, '{}', new ResponseHeaders([
        'content-type' => 'application/json',
        'www-authenticate' => ['Basic realm="other"', 'Digest realm="r", nonce="n", qop="auth"'],
    ]));
}

/**
 * The pattern of the answer to that challenge for GET /items?q=a%20b with the nonce count.
 */
function digestAnswer(string $nc): string
{
    return '/\ADigest username="Mufasa", realm="r", nonce="n", uri="\/items\?q=a%20b", '
        . 'response="[0-9a-f]{32}", qop=auth, nc=' . $nc . ', cnonce="c"\z/';
}

test('a Digest 401 is answered once and a second 401 is returned as is', function (): void {
    $client = new ScriptedApiClient([digestChallenge()]);
    $api = new TestableApi($client, new Configuration('http://localhost'), digestAuthenticator());

    $api->call('GET', '/items', ['q' => 'a b'], [], null, ['application/json'], null);

    expect($client->requests)->toHaveCount(2);
    expect(sentHeader($client->requests[0]['headers'], 'Authorization'))->toBeNull();
    expect(sentHeader($client->requests[1]['headers'], 'Authorization'))->toMatch(digestAnswer('00000001'));

    $refusing = new ScriptedApiClient([digestChallenge(), digestChallenge()]);
    $refused = new TestableApi($refusing, new Configuration('http://localhost'), digestAuthenticator());
    expect(fn (): mixed => $refused->call('GET', '/items', ['q' => 'a b'], [], null, ['application/json'], null))
        ->toThrow(UnauthorizedException::class);
    expect($refusing->requests)->toHaveCount(2);
})->group('authdigest702');

test('a later request answers the remembered challenge up front with the nonce count incremented', function (): void {
    $client = new ScriptedApiClient([digestChallenge()]);
    $api = new TestableApi($client, new Configuration('http://localhost'), digestAuthenticator());

    $api->call('GET', '/items', ['q' => 'a b'], [], null, ['application/json'], null);
    $api->call('GET', '/items', ['q' => 'a b'], [], null, ['application/json'], null);

    expect($client->requests)->toHaveCount(3);
    expect(sentHeader($client->requests[2]['headers'], 'Authorization'))->toMatch(digestAnswer('00000002'));
})->group('authdigest703');

test('appends auth cookies to a Cookie header the operation already set', function (): void {
    $auth = new TestAuthenticator(cookies: ['session' => 'abc123']);
    $result = makeBaseApiTestableApi()->call(
        'GET',
        '/test/echo',
        [],
        ['Cookie' => 'theme=dark'],
        null,
        ['application/json'],
        'application/json',
        'object',
        $auth
    );
    expect($result)->toBeArray();
    /** @var array{headers: array<string, string>} $result */
    expect($result['headers']['cookie'])->toBe('theme=dark; session=abc123');
})->group('authintegration004');

test('has no per call authenticator on any Options object', function (string $class): void {
    expect(property_exists($class, 'authenticator'))->toBeFalse();
    expect(property_exists($class, 'auth'))->toBeFalse();
})->group('authintegration011')->with([
    'add pet' => [AddPetOptions::class],
    'find pets by status' => [FindPetsByStatusOptions::class],
]);

test('an absolute URL in a path bypasses the client base URL', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', 'https://other.example.com/v1/items', [], [], null, ['application/json'], null);

    expect($client->capturedUrl)->toBe('https://other.example.com/v1/items');
})->group('errors027');

/**
 * Runs $body with an OpenTelemetry SDK (W3C propagator, in-memory exporter) as the global instance.
 *
 * @param callable(\OpenTelemetry\SDK\Trace\TracerProvider): void $body
 */
function withBaseApiTestTracing(callable $body): void
{
    $tracerProvider = new \OpenTelemetry\SDK\Trace\TracerProvider(
        new \OpenTelemetry\SDK\Trace\SpanProcessor\SimpleSpanProcessor(
            new \OpenTelemetry\SDK\Trace\SpanExporter\InMemoryExporter()
        )
    );
    $scope = \OpenTelemetry\API\Instrumentation\Configurator::create()
        ->withTracerProvider($tracerProvider)
        ->withPropagator(\OpenTelemetry\API\Trace\Propagation\TraceContextPropagator::getInstance())
        ->activate();
    try {
        $body($tracerProvider);
    } finally {
        $scope->detach();
        $tracerProvider->shutdown();
    }
}

/** @return array<string, string> the headers the operation sent */
function baseApiCapturedHeaders(): array
{
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));
    $api->call('GET', '/test/echo', [], [], null, ['application/json'], 'application/json');

    return $client->capturedHeaders;
}

test('an operation sends the traceparent of the span active in the callers context', function (): void {
    withBaseApiTestTracing(function (\OpenTelemetry\SDK\Trace\TracerProvider $tracerProvider): void {
        $span = $tracerProvider->getTracer('base-api-test')->spanBuilder('caller')->startSpan();
        $scope = $span->activate();
        try {
            $headers = baseApiCapturedHeaders();
        } finally {
            $scope->detach();
            $span->end();
        }
        $context = $span->getContext();
        expect($headers['traceparent'] ?? null)->toBe(sprintf(
            '00-%s-%s-%02x',
            $context->getTraceId(),
            $context->getSpanId(),
            $context->getTraceFlags()
        ));
    });
})->group('tracing013');

test('an operation called with no active span sends no traceparent even with a propagator set', function (): void {
    withBaseApiTestTracing(function (\OpenTelemetry\SDK\Trace\TracerProvider $tracerProvider): void {
        $span = $tracerProvider->getTracer('base-api-test')->spanBuilder('earlier')->startSpan();
        $scope = $span->activate();
        try {
            expect(baseApiCapturedHeaders())->toHaveKey('traceparent');
        } finally {
            $scope->detach();
            $span->end();
        }

        expect(baseApiCapturedHeaders())->not->toHaveKey('traceparent');
    });
})->group('tracing016');

/**
 * A pet API over a scripted transport and a configuration that carries $hook.
 */
function hookedPetApi(ScriptedApiClient $client, ?CallHook $hook, ?Authenticator $auth = null): PetApi
{
    $config = Configuration::builder()->baseUrl('http://localhost:8080')->callHook($hook)->build();

    return new PetApi($client, $config, $auth);
}

/**
 * A transport that answers each request with the next entry of $answers (200 once they are
 * used up): a status, a status with its response headers, or a failure to throw. It records the
 * headers of every request, by lower-cased name.
 *
 * @param list<int|array{int, array<string, string>}|\Throwable> $answers
 * @param \ArrayObject<int, array<string, string>> $seen
 */
function hookedTransportApi(
    array $answers,
    \ArrayObject $seen,
    Configuration $config,
    ?Authenticator $auth = null,
    ?TransportOptions $options = null
): TestableApi {
    $mock = new \Symfony\Component\HttpClient\MockHttpClient(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        function (string $method, string $url, array $options) use ($answers, $seen): \Symfony\Component\HttpClient\Response\MockResponse {
            $headers = [];
            /** @var array<int, string> $lines */
            $lines = $options['headers'] ?? [];
            foreach ($lines as $line) {
                $position = strpos($line, ':');
                if ($position === false) {
                    continue;
                }
                $headers[strtolower(substr($line, 0, $position))] = trim(substr($line, $position + 1));
            }
            $index = count($seen);
            $seen[] = $headers;
            $answer = $answers[$index] ?? 200;
            if ($answer instanceof \Throwable) {
                throw $answer;
            }
            [$status, $extra] = is_int($answer) ? [$answer, []] : $answer;

            return new \Symfony\Component\HttpClient\Response\MockResponse(
                '{"ok":true}',
                ['http_code' => $status, 'response_headers' => ['Content-Type' => 'application/json'] + $extra]
            );
        }
    );

    return new TestableApi(new StubbedDefaultApiClient($mock, $options), $config, $auth);
}

test('without a hook set a call sends the same headers and returns the same result as before', function (): void {
    $plain = new ScriptedApiClient();
    $observing = new ScriptedApiClient();
    $hook = new RecordingCallHook();
    $auth = new TestAuthenticator(['Authorization' => 'Bearer abc']);

    hookedPetApi($plain, null, $auth)->deletePet(7);
    hookedPetApi($observing, $hook, $auth)->deletePet(7);

    expect(Configuration::builder()->build()->getCallHook())->toBeNull();
    expect($plain->requests)->toHaveCount(1);
    expect($plain->requests[0]['headers'])->toBe($observing->requests[0]['headers']);
    expect($plain->requests[0]['headers']['Authorization'])->toBe('Bearer abc');
})->group('hooks001');

test('start is called once per call with the operation id method and URL without its query', function (): void {
    $client = new ScriptedApiClient();
    $hook = new RecordingCallHook();

    hookedPetApi($client, $hook)->deletePet(7);

    expect($hook->infos)->toHaveCount(1);
    $info = $hook->infos[0];
    expect($info->operationId)->toBe('deletePet');
    expect($info->method)->toBe('DELETE');
    expect($info->urlTemplate)->toBe('/pet/{petId}');
    expect($info->url)->toBe('http://localhost:8080/pet/7');
    expect($info->serverAddress)->toBe('localhost');
    expect($info->clock)->toBeInstanceOf(SystemClock::class);
})->group('hooks002');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the server address is the host without the port and without the brackets of an IPv6 literal', function (string $base, string $host): void {
    $hook = new RecordingCallHook();
    $config = new Configuration($base, [], $hook);
    $api = new TestableApi(new ScriptedApiClient(), $config);

    $api->callOperation('listThings', '/things', 'GET', '/things');

    expect($hook->infos[0]->serverAddress)->toBe($host);
    expect($hook->infos[0]->url)->toBe($base . '/things');
})->group('hooks003')->with([
    'ipv6 literal' => ['http://[::1]:8080', '::1'],
    'upper case host and port' => ['https://API.Example.COM:8443', 'api.example.com'],
    'plain host' => ['http://example.org', 'example.org'],
]);

test('a header the hook sets reaches the server', function (): void {
    $client = new ScriptedApiClient();
    $hook = new RecordingCallHook(edit: static fn (array $headers): array => $headers + ['X-Hook' => 'yes']);

    hookedPetApi($client, $hook)->deletePet(7);

    expect($client->requests[0]['headers']['X-Hook'])->toBe('yes');
})->group('hooks004');

test('start sees the final header set and can replace one of its headers', function (): void {
    $client = new ScriptedApiClient();
    $hook = new RecordingCallHook(edit: static function (array $headers): array {
        $headers['Authorization'] = 'Bearer replaced';

        return $headers;
    });
    $config = Configuration::builder()
        ->baseUrl('http://localhost:8080')
        ->defaultHeader('X-Default', 'd')
        ->callHook($hook)
        ->build();
    $api = new PetApi($client, $config, new TestAuthenticator(['Authorization' => 'Bearer original']));

    $api->deletePet(7);

    expect($hook->headersSeen[0]['Authorization'])->toBe('Bearer original');
    expect($hook->headersSeen[0]['X-Default'])->toBe('d');
    expect($client->requests[0]['headers']['Authorization'])->toBe('Bearer replaced');
    expect($client->requests[0]['headers']['X-Default'])->toBe('d');
})->group('hooks005');

test('a header set by a hook is sent on every attempt of the call including retries and replays', function (): void {
    $hook = new RecordingCallHook(edit: static fn (array $headers): array => $headers + ['X-Hook' => 'yes']);
    /** @var \ArrayObject<int, array<string, string>> $seen */
    $seen = new \ArrayObject();
    $retried = hookedTransportApi([503, 503, 200], $seen, new Configuration('http://localhost', [], $hook));

    $retried->callOperation('listThings', '/things', 'GET', '/things');

    expect($seen)->toHaveCount(3);
    foreach ($seen as $headers) {
        expect($headers['x-hook'] ?? null)->toBe('yes');
    }

    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = tokenRotatingApiClient($requests);
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $replayed = new TestableApi($client, new Configuration('http://localhost', [], $hook), $auth);

    $replayed->call('GET', '/items', [], [], null, ['application/json'], null, 'object');

    $apiCalls = array_values(array_filter(
        $requests->getArrayCopy(),
        static fn (array $r): bool => $r['url'] !== 'https://auth.example.com/token'
    ));
    expect($apiCalls)->toHaveCount(2);
    expect($apiCalls[0]['headers']['X-Hook'])->toBe('yes');
    expect($apiCalls[1]['headers']['X-Hook'])->toBe('yes');
})->group('hooks006');

test('fresh authentication headers of a replay replace a hook header of the same name', function (): void {
    $hook = new RecordingCallHook(edit: static function (array $headers): array {
        $headers['Authorization'] = 'Bearer from-hook';

        return $headers;
    });
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = tokenRotatingApiClient($requests);
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost', [], $hook), $auth);

    $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object');

    $apiCalls = array_values(array_filter(
        $requests->getArrayCopy(),
        static fn (array $r): bool => $r['url'] !== 'https://auth.example.com/token'
    ));
    expect($apiCalls)->toHaveCount(2);
    expect($apiCalls[0]['headers']['Authorization'])->toBe('Bearer from-hook');
    expect($apiCalls[1]['headers']['Authorization'])->toBe('Bearer t2');
})->group('hooks007');

test('a call that is retried by the transport calls start once and finish once', function (): void {
    $hook = new RecordingCallHook();
    /** @var \ArrayObject<int, array<string, string>> $seen */
    $seen = new \ArrayObject();
    $api = hookedTransportApi([503, 503, 200], $seen, new Configuration('http://localhost', [], $hook));

    $api->callOperation('listThings', '/things', 'GET', '/things');

    expect($seen)->toHaveCount(3);
    expect($hook->events)->toBe(['start:hook', 'finish:hook']);
    expect($hook->outcomes[0]->statusCode)->toBe(200);
})->group('hooks008');

test('the plain and the WithHttpInfo variant of an operation call the hook once each', function (): void {
    $hook = new RecordingCallHook();
    $api = hookedPetApi(new ScriptedApiClient(), $hook);

    $api->deletePet(7);
    expect($hook->events)->toBe(['start:hook', 'finish:hook']);

    $api->deletePetWithHttpInfo(7);
    expect($hook->events)->toBe(['start:hook', 'finish:hook', 'start:hook', 'finish:hook']);
})->group('hooks009');

test('a hook set on the configuration still fires when the caller supplied the transport', function (): void {
    $hook = new RecordingCallHook();
    $transport = new ScriptedApiClient();
    $client = new \PetstoreClient\Client(
        new BearerAuthenticator('http://localhost:8080', 'test-token'),
        null,
        $transport,
        callHook: $hook
    );

    $client->pet->deletePet(7);

    expect($transport->requests)->toHaveCount(1);
    expect($hook->events)->toBe(['start:hook', 'finish:hook']);
    expect($hook->infos[0]->operationId)->toBe('deletePet');
})->group('hooks010');

test('finish gets the status and lower cased response headers with no error on a 2xx', function (): void {
    $hook = new RecordingCallHook();
    $client = new ScriptedApiClient([
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        new ApiHttpResponse(200, '', new ResponseHeaders(['Content-Type' => 'application/json', 'X-Request-Id' => 'r1'])),
    ]);

    hookedPetApi($client, $hook)->deletePet(7);

    $outcome = $hook->outcomes[0];
    expect($outcome->statusCode)->toBe(200);
    expect($outcome->headers?->lines())->toBe(['content-type' => ['application/json'], 'x-request-id' => ['r1']]);
    expect($outcome->error)->toBeNull();
})->group('hooks011');

test('finish gets the status headers and the same typed API error the caller receives', function (): void {
    $hook = new RecordingCallHook();
    $client = new ScriptedApiClient([new ApiHttpResponse(404, '{}', new ResponseHeaders(['X-Request-Id' => 'r2']))]);
    $caught = null;

    try {
        hookedPetApi($client, $hook)->deletePet(7);
    } catch (ApiException $e) {
        $caught = $e;
    }

    expect($caught)->toBeInstanceOf(NotFoundException::class);
    $outcome = $hook->outcomes[0];
    expect($outcome->statusCode)->toBe(404);
    expect($outcome->headers?->lines())->toBe(['x-request-id' => ['r2']]);
    expect($outcome->error)->toBe($caught);
})->group('hooks012');

test('the finish hook gets status 0, no headers and the network error when no response arrived', function (): void {
    $hook = new RecordingCallHook();
    $failure = new NetworkException('connection refused');
    $caught = null;

    try {
        hookedPetApi(new ScriptedApiClient([$failure]), $hook)->deletePet(7);
    } catch (NetworkException $e) {
        $caught = $e;
    }

    expect($caught)->toBe($failure);
    $outcome = $hook->outcomes[0];
    expect($outcome->statusCode)->toBe(0);
    expect($outcome->headers)->toBeNull();
    expect($outcome->error)->toBe($failure);
})->group('hooks013');

test('finish gets the timeout error when the end to end budget runs out', function (): void {
    $hook = new RecordingCallHook();
    $timeout = new NetworkTimeoutException('timed out');

    expect(function () use ($timeout, $hook): void {
        hookedPetApi(new ScriptedApiClient([$timeout]), $hook)->deletePet(7);
    })->toThrow(NetworkTimeoutException::class);

    expect($hook->outcomes[0]->error)->toBe($timeout);
    expect($hook->outcomes[0]->statusCode)->toBe(0);
})->group('hooks014');

test('finish gets the serialization error with the status that arrived when decoding fails', function (): void {
    $hook = new RecordingCallHook();
    $client = new ScriptedApiClient([
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        new ApiHttpResponse(200, '[1, 2', new ResponseHeaders(['Content-Type' => 'application/json', 'x-request-id' => 'r1'])),
    ]);
    $api = new TestableApi($client, new Configuration('http://localhost', [], $hook));
    $caught = null;

    try {
        $api->call('GET', '/items', [], [], null, ['application/json'], null, Category::class);
    } catch (SerializationException $e) {
        $caught = $e;
    }

    expect($caught)->toBeInstanceOf(SerializationException::class);
    $outcome = $hook->outcomes[0];
    expect($outcome->statusCode)->toBe(200);
    expect($outcome->headers?->lines())->toBe(['content-type' => ['application/json'], 'x-request-id' => ['r1']]);
    expect($outcome->error)->toBe($caught);
})->group('hooks016');

test('finish is called when the request body cannot be encoded and nothing is sent', function (): void {
    $hook = new RecordingCallHook();
    $client = new ScriptedApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost', [], $hook));

    expect(fn (): mixed => $api->callOperation(
        'createThing',
        '/things',
        'POST',
        '/things',
        body: ['nested' => ['not' => NAN]],
        contentType: 'application/x-www-form-urlencoded'
    ))->toThrow(SerializationException::class);

    expect($client->requests)->toBe([]);
    expect($hook->events)->toBe(['start:hook', 'finish:hook']);
    expect($hook->outcomes[0]->statusCode)->toBe(0);
    expect($hook->outcomes[0]->headers)->toBeNull();
    expect($hook->outcomes[0]->error)->toBeInstanceOf(SerializationException::class);
})->group('hooks017');

test('finish gets the size of the encoded request body in bytes', function (): void {
    $hook = new RecordingCallHook();
    $api = new TestableApi(new ScriptedApiClient(), new Configuration('http://localhost', [], $hook));

    $api->callOperation('createThing', '/things', 'POST', '/things', body: ['a' => "\u{e9}"]);

    expect($hook->outcomes[0]->requestBodySize)->toBe(10);
})->group('hooks029');

test('an error thrown by start reaches the caller unchanged with nothing sent', function (): void {
    $refusal = new \DomainException('refused by the hook');
    $hook = new RecordingCallHook(failOnStart: $refusal);
    $client = new ScriptedApiClient();
    $caught = null;

    try {
        hookedPetApi($client, $hook)->deletePet(7);
    } catch (\Throwable $e) {
        $caught = $e;
    }

    expect($caught)->toBe($refusal);
    expect($client->requests)->toBe([]);
    expect($hook->outcomes)->toBe([]);
})->group('hooks018');

test('an error thrown by finish is swallowed and the caller still gets its own result or error', function (): void {
    $hook = new RecordingCallHook(failOnFinish: new \RuntimeException('observer broke'));

    hookedPetApi(new ScriptedApiClient(), $hook)->deletePet(7);
    $result = hookedPetApi(new ScriptedApiClient(), $hook)->deletePetWithHttpInfo(7);
    expect($result->statusCode)->toBe(200);

    expect(function () use ($hook): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        hookedPetApi(new ScriptedApiClient([new ApiHttpResponse(404, '{}', new ResponseHeaders([]))]), $hook)->deletePet(7);
    })->toThrow(NotFoundException::class);
    expect(count($hook->outcomes))->toBe(3);
})->group('hooks019');

/** A duration in seconds. */
function baseApiSeconds(\DateInterval $duration): float
{
    return $duration->s + $duration->f;
}

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the observer is told of each retry before its wait with the attempt the wait the status and the error', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $hook = new RecordingCallHook(log: $log);
    /** @var \ArrayObject<int, array<string, string>> $seen */
    $seen = new \ArrayObject();
    $dropped = new \Symfony\Component\HttpClient\Exception\TransportException('connection reset');
    $mock = new MockHttpClient(function () use ($dropped, $log): MockResponse {
        $log->append('send');
        $sends = count(array_keys($log->getArrayCopy(), 'send', true));
        if ($sends === 2) {
            throw $dropped;
        }

        return new MockResponse('{"ok":true}', [
            'http_code' => $sends === 1 ? 503 : 200,
            'response_headers' => ['Content-Type' => 'application/json', 'Retry-After-Ms' => '250'],
        ]);
    });
    $client = new StubbedDefaultApiClient($mock);
    $client->onPause = static function () use ($log): void {
        $log->append('wait');
    };
    $api = new TestableApi($client, new Configuration('http://localhost', [], $hook));

    $api->callOperation('listThings', '/things', 'GET', '/things');

    expect($log->getArrayCopy())->toBe(
        ['start:hook', 'send', 'retry:hook', 'wait', 'send', 'retry:hook', 'wait', 'send', 'finish:hook']
    );
    [$first, $second] = $hook->retries;
    expect($first->attempt)->toBe(1);
    expect(baseApiSeconds($first->delay))->toBe(0.25);
    expect($first->statusCode)->toBe(503);
    expect($first->error)->toBeNull();
    expect($second->attempt)->toBe(2);
    expect(baseApiSeconds($second->delay))->toBe(1.0);
    expect($second->statusCode)->toBe(0);
    expect($second->error)->toBeInstanceOf(NetworkException::class);
    expect($client->pauses)->toBe([0.25, 1.0]);

    $streamHook = new RecordingCallHook();
    /** @var list<int> $statuses */
    $statuses = [503, 200];
    $mock = new MockHttpClient(function () use (&$statuses): MockResponse {
        return new MockResponse('bytes', ['http_code' => array_shift($statuses) ?? 200]);
    });
    $api = new TestableApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost', [], $streamHook));
    $stream = $api->stream('GET', '/download')->data;
    \assert($stream instanceof ByteStream);
    $stream->close();
    expect($streamHook->retries)->toHaveCount(1);
    expect($streamHook->retries[0]->statusCode)->toBe(503);
})->group('hooks026');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a call that is not retried a redirect a 401 replay and a retry the budget refuses give no notification', function (): void {
    $calls = [
        'success' => [[200], null, null, 1],
        'not retryable' => [[404], null, null, 1],
        'redirect' => [[[302, ['Location' => '/elsewhere']], 200], null, null, 2],
        'replay after a 401' => [[401, 200], renewedElsewhereAuthenticator(new \ArrayObject()), null, 2],
        'refused by the budget' => [[503, 200], null, TransportOptions::builder()->timeout(400)->build(), 1],
    ];
    foreach ($calls as $name => [$answers, $auth, $options, $sends]) {
        $hook = new RecordingCallHook();
        /** @var \ArrayObject<int, array<string, string>> $seen */
        $seen = new \ArrayObject();
        $api = hookedTransportApi($answers, $seen, new Configuration('http://localhost', [], $hook), $auth, $options);
        try {
            $api->callOperation('listThings', '/things', 'GET', '/things');
        } catch (ApiException) {
        }
        expect(count($seen))->toBe($sends, $name);
        expect($hook->retries)->toBe([], $name);
        expect($hook->events)->toBe(['start:hook', 'finish:hook'], $name);
    }

    $last = new RecordingCallHook();
    /** @var \ArrayObject<int, array<string, string>> $seen */
    $seen = new \ArrayObject();
    $api = hookedTransportApi([503, 503, 503], $seen, new Configuration('http://localhost', [], $last));
    expect(fn () => $api->callOperation('listThings', '/things', 'GET', '/things'))->toThrow(ServerException::class);
    expect($seen)->toHaveCount(3);
    expect(array_map(static fn (\PetstoreClient\RetryInfo $info): int => $info->attempt, $last->retries))->toBe([1, 2]);
})->group('hooks027');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an error thrown by the retry notification is swallowed and a chain tells its observers in the order of the hooks', function (): void {
    $broken = new \RuntimeException('observer broke');
    $single = new RecordingCallHook(failOnRetry: $broken);
    /** @var \ArrayObject<int, array<string, string>> $seen */
    $seen = new \ArrayObject();
    $api = hookedTransportApi([503, 503, 200], $seen, new Configuration('http://localhost', [], $single));

    expect($api->callOperation('listThings', '/things', 'GET', '/things')->statusCode)->toBe(200);
    expect($seen)->toHaveCount(3);
    expect($single->retries)->toHaveCount(2);
    expect($single->outcomes[0]->error)->toBeNull();

    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $first = new RecordingCallHook(name: 'a', log: $log, failOnRetry: $broken);
    /* An observer that takes no retry notification keeps working and is passed over. */
    $finishOnly = new readonly class ($log) implements CallHook, CallObserver {
        /** @param \ArrayObject<int, string> $log */
        public function __construct(private \ArrayObject $log)
        {
        }

        /** @param array<string, string> $headers */
        public function start(CallInfo $info, array &$headers): CallObserver
        {
            return $this;
        }

        public function finish(CallOutcome $outcome): void
        {
            $this->log->append('finish:plain');
        }
    };
    $last = new RecordingCallHook(name: 'z', log: $log);
    $chain = CallHookChain::chain($first, $finishOnly, $last);
    /** @var \ArrayObject<int, array<string, string>> $seen */
    $seen = new \ArrayObject();
    hookedTransportApi([503, 200], $seen, new Configuration('http://localhost', [], $chain))
        ->callOperation('listThings', '/things', 'GET', '/things');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($log->getArrayCopy())->toBe(['start:a', 'start:z', 'retry:a', 'retry:z', 'finish:z', 'finish:plain', 'finish:a']);
    expect($last->retries[0])->toBe($first->retries[0]);
})->group('hooks028');

/** Matches a random UUID version 4 in lower-case hyphenated form. */
const UUID_V4 = '/\A[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}\z/';

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a call gets one generated idempotency key and every retry redirect and 401 replay sends it again', function (): void {
    $options = TransportOptions::builder()->idempotencyHeader('Idempotency-Key')->injectRequestId(true)->build();
    $header = strtolower('Idempotency-Key');
    $sequences = [
        'retries' => [[503, 503, 201], null],
        'redirect to another origin' => [[[307, ['Location' => 'http://other.example/things']], 201], null],
        'replay after a 401' => [[401, 201], renewedElsewhereAuthenticator(new \ArrayObject())],
    ];
    foreach ($sequences as $name => [$answers, $auth]) {
        $hook = new RecordingCallHook();
        /** @var \ArrayObject<int, array<string, string>> $seen */
        $seen = new \ArrayObject();
        $api = hookedTransportApi($answers, $seen, new Configuration('http://localhost', [], $hook), $auth, $options);

        $api->callOperation('createThing', '/things', 'POST', '/things');

        $keys = array_column($seen->getArrayCopy(), $header);
        expect($keys)->toHaveCount(count($answers), $name);
        expect(array_unique($keys))->toHaveCount(1, $name);
        expect($keys[0])->toMatch(UUID_V4);
        expect($hook->headersSeen[0]['Idempotency-Key'])->toBe($keys[0]);
    }

    /** @var \ArrayObject<int, array<string, string>> $seen */
    $seen = new \ArrayObject();
    hookedTransportApi([503], $seen, new Configuration('http://localhost'), null, $options)
        ->callOperation('dropThing', '/things', 'DELETE', '/things');
    expect(array_unique(array_column($seen->getArrayCopy(), $header)))->toHaveCount(1);
    expect(array_unique(array_column($seen->getArrayCopy(), 'x-request-id')))->toHaveCount(2);

    /* The hook sees the key and may replace it, and its own value is then the one repeated. */
    $replacing = new RecordingCallHook(
        edit: static fn (array $headers): array => ['Idempotency-Key' => 'from-hook'] + $headers
    );
    /** @var \ArrayObject<int, array<string, string>> $seen */
    $seen = new \ArrayObject();
    hookedTransportApi([503], $seen, new Configuration('http://localhost', [], $replacing), null, $options)
        ->callOperation('createThing', '/things', 'POST', '/things');
    expect(array_column($seen->getArrayCopy(), $header))->toBe(['from-hook', 'from-hook']);

    /* A request to an undocumented endpoint and a call whose only body is rawBody are calls like any other. */
    $hook = new RecordingCallHook();
    /** @var list<string> $sent */
    $sent = [];
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $mock = new MockHttpClient(function (string $method, string $url, array $request) use (&$sent, $header): MockResponse {
        /** @var array<int, string> $lines */
        $lines = $request['headers'] ?? [];
        foreach ($lines as $line) {
            if (str_starts_with(strtolower($line), $header . ':')) {
                $sent[] = trim(substr($line, strlen($header) + 1));
            }
        }

        return new MockResponse('{}', [
            'http_code' => count($sent) % 2 === 1 ? 503 : 200,
            'response_headers' => ['Content-Type' => 'application/json'],
        ]);
    });
    $client = new \PetstoreClient\Client(
        new BearerAuthenticator('http://localhost', 'test-token'),
        null,
        new StubbedDefaultApiClient($mock, $options),
        callHook: $hook
    );
    $client->request('POST', '/preview/items', null, null, ['name' => 'sample']);
    $client->pet->deletePet(7, new DeletePetOptions(rawBody: ['reason' => 'moved']));
    expect($sent)->toHaveCount(4);
    expect($sent[1])->toBe($sent[0]);
    expect($sent[3])->toBe($sent[2]);
    expect($sent[2])->not->toBe($sent[0]);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(array_map(static fn (\PetstoreClient\RetryInfo $info): int => $info->statusCode, $hook->retries))->toBe([503, 503]);
})->group('retries066');

test('an idempotency key of the caller is kept in any case of its name and repeated on every retry', function (): void {
    $name = strtoupper('Idempotency-Key');
    $named = TransportOptions::builder()->idempotencyHeader('Idempotency-Key');
    $sources = [
        'transport default' => [TransportOptions::builder()->idempotencyHeader('Idempotency-Key')
            ->defaultHeader($name, 'mine')->build(), [], []],
        'configuration default' => [$named->build(), [$name => 'mine'], []],
        'per call' => [$named->build(), [], [$name => 'mine']],
    ];
    foreach ($sources as $source => [$options, $defaults, $callHeaders]) {
        $hook = new RecordingCallHook();
        /** @var \ArrayObject<int, array<string, string>> $seen */
        $seen = new \ArrayObject();
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api = hookedTransportApi([503, 503], $seen, new Configuration('http://localhost', $defaults, $hook), null, $options);

        $api->postWithHeaders($callHeaders);

        expect(array_column($seen->getArrayCopy(), strtolower($name)))->toBe(['mine', 'mine', 'mine'], $source);
        expect($hook->headersSeen[0])->not->toHaveKey('Idempotency-Key');
    }
})->group('retries067');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('no idempotency key is added without the option or to a safe method and each call gets a new one', function (): void {
    $header = strtolower('Idempotency-Key');
    $keysOf = static function (string $method, ?TransportOptions $options) use ($header): array {
        /** @var \ArrayObject<int, array<string, string>> $seen */
        $seen = new \ArrayObject();
        $api = hookedTransportApi([], $seen, new Configuration('http://localhost'), null, $options);
        $api->callOperation('anyThing', '/things', $method, '/things');
        $api->callOperation('anyThing', '/things', $method, '/things');
        expect($seen)->toHaveCount(2);

        return array_column($seen->getArrayCopy(), $header);
    };
    $options = TransportOptions::builder()->idempotencyHeader('Idempotency-Key')->build();

    expect($keysOf('POST', null))->toBe([]);
    foreach (['GET', 'HEAD', 'OPTIONS', 'TRACE', ] as $safe) {
        expect($keysOf($safe, $options))->toBe([], $safe);
    }
    foreach (['POST', 'PUT', 'PATCH', 'DELETE'] as $method) {
        expect(array_unique($keysOf($method, $options)))->toHaveCount(2, $method);
    }
})->group('retries068');

test('the url given to the hook never carries the query string or the fragment', function (): void {
    $hook = new RecordingCallHook();
    $api = new TestableApi(new ScriptedApiClient(), new Configuration('http://localhost', [], $hook));

    $api->callOperation('listThings', '/things', 'GET', '/things#frag', queryParams: ['a' => '1', 'token' => 'secret']);
    $api->callOperation('listThings', '/things', 'GET', '/things?b=2');

    expect($hook->infos[0]->url)->toBe('http://localhost/things');
    expect($hook->infos[1]->url)->toBe('http://localhost/things');
})->group('hooks021');

test('a call retried by the transport records one span and one count', function (): void {
    [$tracer, $spans, $meter, $reader, $metrics] = HookTelemetry::providers();
    /** @var \ArrayObject<int, array<string, string>> $seen */
    $seen = new \ArrayObject();
    $hook = OpenTelemetryCallHook::create($tracer, $meter);
    $api = hookedTransportApi([503, 503, 200], $seen, new Configuration('http://localhost', [], $hook));

    $api->callOperation('listThings', '/things', 'GET', '/things');

    expect($seen)->toHaveCount(3);
    expect($spans->getSpans())->toHaveCount(1);
    $count = HookTelemetry::number(HookTelemetry::metrics($reader, $metrics)['http.client.request.count']);
    expect($count->value)->toEqual(1);
})->group('telemetry007');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the duration a call hook reports is measured on the clock of the client, from the end of start', function (): void {
    [$tracer, $spans, $meter, $reader, $metrics] = HookTelemetry::providers();
    $clock = new FakeClock(1000.0);
    $step = 0.25;
    $status = 200;
    $http = new \Symfony\Component\HttpClient\MockHttpClient(
        static function () use ($clock, &$step, &$status): \Symfony\Component\HttpClient\Response\MockResponse {
            $clock->advance($step);

            return new \Symfony\Component\HttpClient\Response\MockResponse(
                '{"ok":true}',
                ['http_code' => $status, 'response_headers' => ['Content-Type' => 'application/json']]
            );
        }
    );
    $recorder = new RecordingCallHook();
    /* A hook whose start takes 100 ms on the clock: that time is before the start of the call and
     * must not count towards its duration. */
    $slowStart = new readonly class ($clock) implements \PetstoreClient\CallHook {
        public function __construct(private FakeClock $clock)
        {
        }

        public function start(\PetstoreClient\CallInfo $info, array &$headers): ?\PetstoreClient\CallObserver
        {
            $this->clock->advance(0.1);

            return null;
        }
    };
    $config = new Configuration(
        'http://localhost',
        [],
        CallHookChain::chain($slowStart, OpenTelemetryCallHook::create($tracer, $meter), $recorder)
    );
    $api = new TestableApi(
        new StubbedDefaultApiClient($http, TransportOptions::builder()->clock($clock)->build()),
        $config
    );

    $api->callOperation('listThings', '/things', 'GET', '/things');
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $firstDuration = HookTelemetry::histogram(HookTelemetry::metrics($reader, $metrics)['http.client.request.duration']);
    expect($firstDuration->sum)->toBe(0.25);
    $step = 5.0;
    $status = 404;
    try {
        $api->callOperation('listThings', '/things', 'GET', '/things');
    } catch (\Throwable) {
        // The 404 is the error the caller receives; the outcome below is what the hook saw.
    }

    expect($recorder->infos[0]->clock)->toBe($clock);
    expect($recorder->outcomes)->toHaveCount(2);
    expect($recorder->outcomes[0]->duration->s)->toBe(0);
    expect($recorder->outcomes[0]->duration->f)->toBe(0.25);
    expect($recorder->outcomes[1]->statusCode)->toBe(404);
    expect($recorder->outcomes[1]->duration->s)->toBe(5);
    expect($recorder->outcomes[1]->duration->f)->toBe(0.0);
})->group('clock001');

test('an operation that inherits document level security sends the clients authenticator', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $auth = new BearerAuthenticator('http://localhost', 'secret-jwt-token');
    $api = new PetApi($client, $config, $auth);
    try {
        $api->getPetByIdWithHttpInfo(1);
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders['Authorization'] ?? '')->toBe('Bearer secret-jwt-token');
})->group('auth046');

test('each operation sends only the credential of the scheme it names', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'), null, [
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        'apiKeyHeader' => new ApiKeyAuthenticator('http://localhost', 'X-API-Key', 'secret-api-key', ApiKeyLocation::HEADER),
        'petStoreBearer' => new BearerAuthenticator('http://localhost', 'secret-jwt-token'),
    ]);
    try {
        $api->addPetWithHttpInfo(new Pet('Rex', new \Ds\Set(['http://example.com/rex.png'])));
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders['X-API-Key'] ?? '')->toBe('secret-api-key');
    expect($client->capturedHeaders)->not->toHaveKey('Authorization');
})->group('auth043');

test('an operations scheme credential replaces the default Authorization header', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost', ['Authorization' => 'Basic default-credential']);
    $api = new PetApi($client, $config, null, [
        'petStoreBearer' => new BearerAuthenticator('http://localhost', 'secret-jwt-token'),
    ]);
    try {
        $api->addPetWithHttpInfo(new Pet('Rex', new \Ds\Set(['http://example.com/rex.png'])));
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders['Authorization'] ?? '')->toBe('Bearer secret-jwt-token');
})->group('auth045');

test('with several schemes the client uses the first it holds and sends none when it holds none', function (): void {
    $held = new CapturingApiClient();
    $firstHeld = new PetApi($held, new Configuration('http://localhost'), null, [
        'petStoreBearer' => new BearerAuthenticator('http://localhost', 'secret-jwt-token'),
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        'apiKeyHeader' => new ApiKeyAuthenticator('http://localhost', 'X-API-Key', 'secret-api-key', ApiKeyLocation::HEADER),
    ]);
    try {
        $firstHeld->addPetWithHttpInfo(new Pet('Rex', new \Ds\Set(['http://example.com/rex.png'])));
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($held->capturedHeaders['X-API-Key'] ?? '')->toBe('secret-api-key');
    expect($held->capturedHeaders)->not->toHaveKey('Authorization');

    $none = new CapturingApiClient();
    $noneHeld = new PetApi($none, new Configuration('http://localhost'), null, [
        'unrelatedScheme' => new BearerAuthenticator('http://localhost', 'secret-jwt-token'),
    ]);
    try {
        $noneHeld->addPetWithHttpInfo(new Pet('Rex', new \Ds\Set(['http://example.com/rex.png'])));
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($none->capturedHeaders)->not->toHaveKey('Authorization');
    expect($none->capturedHeaders)->not->toHaveKey('X-API-Key');
})->group('auth047');

test('a request with no body sends no Content-Type header whatever the default headers case', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost', ['content-type' => 'application/json']);
    $api = new PetApi($client, $config);
    try {
        $api->getPetByIdWithHttpInfo(1);
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect(array_change_key_case($client->capturedHeaders, CASE_LOWER))->not->toHaveKey('content-type');
})->group('operations163');

test('a call with a missing or null required parameter raises an argument error and sends nothing', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));

    expect(fn () => callUnchecked($api, 'getPetByIdWithHttpInfo', null))->toThrow(\TypeError::class);
    expect($client->capturedUrl)->toBe('');
})->group('operations164');

test('a text plain response is returned as raw text and never decoded even if it looks like base64', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            return new ApiHttpResponse(200, 'aGVsbG8=', new ResponseHeaders(['Content-Type' => 'text/plain']));
        }
    };
    $testApi = new TestableApi($client, new Configuration('http://localhost'));
    $result = $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['text/plain'],
        'application/json',
        'string'
    );
    expect($result)->toBe('aGVsbG8=');
})->group('operations161');

test('a per call retry budget of zero is accepted and a negative or fractional budget is refused', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));

    $api->deletePet(7, new DeletePetOptions(maxRetries: 0));

    expect($client->capturedUrl)->toBe('http://localhost/pet/7');

    $refused = new CapturingApiClient();
    $refusedApi = new PetApi($refused, new Configuration('http://localhost'));

    expect(function () use ($refusedApi): void {
        $refusedApi->deletePet(7, new DeletePetOptions(maxRetries: -1));
    })->toThrow(\InvalidArgumentException::class, 'Invalid maxRetries');
    expect($refused->capturedUrl)->toBe('');

    expect(fn () => newUnchecked(DeletePetOptions::class, ['maxRetries' => 1.5]))->toThrow(\TypeError::class);
})->group('misc053');

test('per call headers are a read only copy that later changes to the callers map do not reach', function (): void {
    $client = new CapturingApiClient();
    $api = new PetApi($client, new Configuration('http://localhost'));
    $headers = ['X-Trace' => 'before'];
    $options = new DeletePetOptions(headers: $headers);
    $headers['X-Trace'] = 'after';

    $api->deletePet(7, $options);

    $captured = array_change_key_case($client->capturedHeaders, CASE_LOWER);
    expect($captured['x-trace'] ?? null)->toBe('before');
})->group('misc054');

test('an operation that declares no security never sends the clients default credential', function (): void {
    $client = new CapturingApiClient();
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = new StoreApi($client, new Configuration('http://localhost'), new TestAuthenticator(headers: ['X-Default' => 'default']));
    try {
        $api->getInventoryWithHttpInfo();
    } catch (\Exception) {
        // Response deserialization may fail; we only care about the captured request
    }
    expect($client->capturedHeaders)->not->toHaveKey('X-Default');
})->group('misc064');

test('scheme credentials are copied when the API is built so later map changes do not reach it', function (): void {
    $schemes = ['bearer' => new TestAuthenticator(headers: ['Authorization' => 'Bearer first'])];
    [$api, $client] = newSchemeApi($schemes);
    $schemes['bearer'] = new TestAuthenticator(headers: ['Authorization' => 'Bearer second']);

    $api->callWithRequirements(['application/json'], [['bearer']]);

    expect($client->capturedHeaders['Authorization'] ?? null)->toBe('Bearer first');
})->group('misc065');

test('an auth cookie with a character RFC 6265 forbids raises an argument error not an API error', function (): void {
    $api = new TestableApi(new CapturingApiClient(), new Configuration('http://localhost'));
    $auth = new TestAuthenticator(cookies: ['session' => 'a"b']);
    try {
        $api->call('GET', '/test/echo', [], [], null, ['application/json'], 'application/json', 'object', $auth);
        test()->fail('Expected exception not thrown');
    } catch (\InvalidArgumentException $e) {
        expect($e)->not->toBeInstanceOf(ApiException::class);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect($e->getMessage())->toBe("Cookie value for 'session' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it");
    }
})->group('misc191');

test('an auth cookie made only of legal cookie octets is sent exactly as given', function (): void {
    $value = 'a!#$%&\'()*+-./0123:<=>?@[]^_`{|}~';
    $auth = new TestAuthenticator(cookies: ['session' => $value]);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $result = makeBaseApiTestableApi()->call('GET', '/test/echo', [], [], null, ['application/json'], 'application/json', 'object', $auth);
    /** @var array{headers: array<string, string>} $result */
    expect($result['headers']['cookie'])->toBe('session=' . $value);
})->group('misc192');

test('an operation whose schemes the client does not hold is served by the default authenticator', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));
    $auth = new BearerAuthenticator('http://localhost', 'default');
    $api->call('GET', '/test/echo', [], [], null, ['application/json'], 'application/json', 'object', $auth);
    expect($client->capturedHeaders['Authorization'])->toBe('Bearer default');
})->group('misc197');

test('a void operation ignores a success body of any kind and returns no data', function (): void {
    foreach (['text/plain' => 'plain words', 'application/json' => '42'] as $contentType => $body) {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api = new TestableApi(new ScriptedApiClient([new ApiHttpResponse(200, $body, new ResponseHeaders(['Content-Type' => $contentType]))]), new Configuration('https://example.test'));
        expect($api->call('GET', '/items', [], [], null, ['application/json'], 'application/json'))->toBeNull();
    }
})->group('misc209');

test('a date time form field is encoded in canonical form with colons and plus sign escaped', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api->call('POST', '/x', [], [], ['renewalDate' => '2024-01-01T13:45:30+02:00'], ['application/json'], 'application/x-www-form-urlencoded');
    expect($client->capturedBody)->toContain('renewalDate=2024-01-01T13%3A45%3A30%2B02%3A00');
})->group('misc210');

test('a 404 or 500 response raises the corresponding error through the API layer', function (): void {
    foreach ([[404, NotFoundException::class], [500, InternalServerErrorException::class]] as [$status, $class]) {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api = new TestableApi(new ScriptedApiClient([new ApiHttpResponse($status, '{"message":"failed"}', new ResponseHeaders(['Content-Type' => 'application/json']))]), new Configuration('https://example.test'));
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(fn () => $api->call('GET', '/items', [], [], null, ['application/json'], 'application/json', 'string'))->toThrow($class);
    }
})->group('misc212');

test('a binary response is returned as decoded bytes while the raw body keeps the encoded text', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = new TestableApi(new ScriptedApiClient([new ApiHttpResponse(200, 'aGVsbG8=', new ResponseHeaders(['Content-Type' => 'application/octet-stream']))]), new Configuration('https://example.test'));
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $result = $api->callOperation('getBytes', '/x', 'GET', '/x', [], [], null, ['application/octet-stream'], 'application/json', 'string');
    expect($result->data)->toBe('hello');
    expect($result->rawBody)->toBe('aGVsbG8=');
})->group('misc216');

test('a per call header is sent and takes precedence over a configured header of the same name', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost', ['X-Trace' => 'configured']));
    $api->call('GET', '/x', [], ['X-Trace' => 'per-call'], null, ['application/json'], 'application/json');
    expect($client->capturedHeaders['X-Trace'])->toBe('per-call');
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(array_filter(array_keys($client->capturedHeaders), fn (string $key): bool => strtolower($key) === 'x-trace'))->toHaveCount(1);
})->group('misc218');

test('a call returning the full response keeps the status code and decodes the bodys union type', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = new TestableApi(new ScriptedApiClient([new ApiHttpResponse(201, '{"drugName":"Amoxicillin","dosage":"250mg"}', new ResponseHeaders(['Content-Type' => 'application/json']))]), new Configuration('https://example.test'));
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $result = $api->callOperation('create', '/x', 'POST', '/x', [], [], null, ['application/json'], 'application/json', 'object');
    expect($result->statusCode)->toBe(201);
    expect($result->data)->toBe(['drugName' => 'Amoxicillin', 'dosage' => '250mg']);
})->group('misc220');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a credential is sent with the security scheme the operation declares such as an API key header', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api->call('GET', '/test/echo', [], [], null, ['application/json'], 'application/json', 'object', new ApiKeyAuthenticator('http://localhost', 'X-Api-Key', 'key', ApiKeyLocation::HEADER));
    expect($client->capturedHeaders['X-Api-Key'])->toBe('key');
    expect($client->capturedHeaders)->not->toHaveKey('Authorization');
})->group('misc221');

test('a success response with a 201 status and an empty body returns no data without an error', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = new TestableApi(new ScriptedApiClient([new ApiHttpResponse(201, '', new ResponseHeaders(['Content-Type' => 'application/json']))]), new Configuration('https://example.test'));
    expect($api->call('POST', '/x', [], [], null, ['application/json'], 'application/json', 'object'))->toBeNull();
})->group('misc222');

test('a text body sent with no declared content type goes out as JSON with no parameters', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));
    $api->call('POST', '/test/echo', [], [], 'hello', ['application/json'], '');
    expect($client->capturedHeaders['Content-Type'])->toBe('application/json');
})->group('misc202');
test('by default a failed request is retried twice with backoff so three requests reach the wire', function (): void {
    /** @var \ArrayObject<int, string> $seen */
    $seen = new \ArrayObject();
    $api = flakyTransportApi(99, $seen, null);

    expect(fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null))
        ->toThrow(ServerException::class);
    expect(count($seen))->toBe(3);
})->group('misc296');

test('a string result under a binary content type is the decoded body never base64 text', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new ApiHttpResponse(200, base64_encode("\x89PNG\r\n"), new ResponseHeaders(['Content-Type' => 'image/png']));
        }
    };
    $testApi = new TestableApi($client, new Configuration('http://localhost'));

    $result = $testApi->call('GET', '/test/echo', [], [], null, ['image/png'], 'application/json', 'string');

    expect($result)->toBe("\x89PNG\r\n");
})->group('misc081');

test('only RFC 3986 unreserved characters stay literal and every other character is encoded', function (): void {
    $client = new CapturingApiClient();
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $testApi->call(
        'POST',
        '/test/echo',
        [],
        [],
        ['k~*' => "a~b*c!'()"],
        ['application/json'],
        'application/x-www-form-urlencoded'
    );
    expect($client->capturedBody)->toBe('k~%2A=a~b%2Ac%21%27%28%29');
})->group('serialization111');

test('form keys and values percent encode reserved characters and a literal plus sign is encoded', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/test/echo', ['q' => "a+b \u{00e9}"], [], null, ['application/json'], 'application/json');
    expect($client->capturedUrl)->toBe('http://localhost/test/echo?q=a%2Bb%20%C3%A9');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api->call('POST', '/test/echo', [], [], ['q' => "a+b \u{00e9}"], ['application/json'], 'application/x-www-form-urlencoded');
    expect($client->capturedBody)->toBe('q=a%2Bb+%C3%A9');
})->group('serialization125');

test('a response declared as bytes or string is returned unchanged whatever its content type', function (): void {
    $client = new class implements ApiClient {
        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new ApiHttpResponse(200, '{"id":7,"name":"photo"}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
    $config = new Configuration('http://localhost');
    $testApi = new TestableApi($client, $config);
    $result = $testApi->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['image/jpeg', 'application/json'],
        'application/json',
        'string'
    );
    expect($result)->toBe('{"id":7,"name":"photo"}');
})->group('serialization128');

test('an unmarked query value percent encodes reserved characters such as slash and colon', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/test/echo', ['q' => 'a/b:c'], [], null, ['application/json'], null);

    expect($client->capturedUrl)->toBe('http://localhost/test/echo?q=a%2Fb%3Ac');
})->group('misc254');

test('separate query parameters encode a space as %20', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('GET', '/test/echo', ['a' => 'x y', 'b' => 'z'], [], null, ['application/json'], null);

    expect($client->capturedUrl)->toBe('http://localhost/test/echo?a=x%20y&b=z');
})->group('misc255');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('each listed error status from the server raises the SDK API error with that status', function (int $status, string $expectedClass): void {
    try {
        makeBaseApiTestableApi()->call(
            'GET',
            "/test/status/$status",
            [],
            [],
            null,
            ['application/json'],
            'application/json'
        );
        test()->fail('Expected exception not thrown');
    } catch (ApiException $e) {
        expect($e::class)->toBe($expectedClass);
        expect($e->getCode())->toBe($status);
    }
})->group('misc264')->with([
    [400, BadRequestException::class],
    [401, UnauthorizedException::class],
    [403, ForbiddenException::class],
    [404, NotFoundException::class],
    [409, ConflictException::class],
    [422, UnprocessableEntityException::class],
    [429, TooManyRequestsException::class],
    [500, InternalServerErrorException::class],
    [502, BadGatewayException::class],
]);

test('a 401 is replayed once even with retries off when an authenticator can refresh', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = tokenRotatingApiClient($requests);
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost'), $auth);

    $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object');

    $apiCalls = array_values(array_filter(
        $requests->getArrayCopy(),
        static fn (array $r): bool => $r['url'] !== 'https://auth.example.com/token'
    ));
    expect($apiCalls)->toHaveCount(2);
})->group('misc159');

test('a required cookie parameter is sent in the Cookie header with its value', function (): void {
    $auth = new TestAuthenticator(cookies: ['session' => 'abc']);
    $result = makeBaseApiTestableApi()->call(
        'GET',
        '/test/echo',
        [],
        [],
        null,
        ['application/json'],
        'application/json',
        'object',
        $auth
    );
    /** @var array{headers: array<string, string>} $result */
    expect($result['headers']['cookie'])->toBe('session=abc');
})->group('misc176');

/**
 * A transport that stays in flight until the caller resumes the fiber that runs the call or
 * throws into it (Fiber::throw), so a test can act while a request is in flight.
 *
 * @param \ArrayObject<int, string>                       $requests    the URL of every request the transport started
 * @param \ArrayObject<int, array<string, string>>|null $headersSeen the headers of every request, when given
 */
function inFlightTransport(
    \ArrayObject $requests,
    ?\Throwable $thenFail = null,
    ?\ArrayObject $headersSeen = null
): ApiClient {
    return new class ($requests, $thenFail, $headersSeen) implements ApiClient {
        /**
         * @param \ArrayObject<int, string>                       $requests
         * @param \ArrayObject<int, array<string, string>>|null $headersSeen
         */
        public function __construct(
            private \ArrayObject $requests,
            private ?\Throwable $thenFail,
            private ?\ArrayObject $headersSeen
        ) {
        }

        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            $this->requests->append($url);
            $this->headersSeen?->append($headers);
            \Fiber::suspend('in flight');
            if ($this->thenFail instanceof \Throwable) {
                throw $this->thenFail;
            }

            return new ApiHttpResponse(200, '{}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
}

/**
 * Starts $call in a fiber, lets it reach its in-flight request, then cancels it with $cancel.
 *
 * @param callable(): mixed $call
 */
function cancelWhileInFlight(callable $call, \Throwable $cancel): ?\Throwable
{
    $fiber = new \Fiber($call);
    $fiber->start();
    expect($fiber->isSuspended())->toBeTrue();
    $caught = null;
    try {
        $fiber->throw($cancel);
    } catch (\Throwable $e) {
        $caught = $e;
    }
    expect($fiber->isTerminated())->toBeTrue();

    return $caught;
}

test('a cancellation supplied at client level aborts a request that is already in flight', function (): void {
    /** @var \ArrayObject<int, string> $requests */
    $requests = new \ArrayObject();
    $api = new TestableApi(inFlightTransport($requests), new Configuration('http://localhost'));
    $cancel = new \RuntimeException('cancelled by the caller');

    $caught = cancelWhileInFlight(
        static fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object'),
        $cancel
    );

    expect($caught)->toBe($cancel);
    expect($requests)->toHaveCount(1);
})->group('transport083');

/** A raw server that takes every request and never answers it, until the client drops the connection. */
function cancellationSilentServer(): RawServer
{
    return RawServer::serve(<<<'PHP'
        holdUntilGone($socket);
        gone();
        PHP);
}

/** An API on the default transport with a long timeout and no retries, whose transport has $clientToken. */
function cancellableApi(RawServer $server, ?CancellationToken $clientToken = null): TestableApi
{
    return new TestableApi(
        new DefaultApiClient(
            TransportOptions::builder()->timeout(20000)->maxRetries(0)->cancellationToken($clientToken)->build()
        ),
        new Configuration($server->url(''))
    );
}

/** The error a call raises, or null when it succeeds. */
function cancellationOutcome(callable $call): ?\Throwable
{
    try {
        $call();
    } catch (\Throwable $e) {
        return $e;
    }

    return null;
}

test('an in-flight call that is cancelled through its token or dropped sends nothing more', function (): void {
    /** @var \ArrayObject<int, string> $requests */
    $requests = new \ArrayObject();
    $api = new TestableApi(inFlightTransport($requests), new Configuration('http://localhost'));
    $dropped = new \Fiber(
        static fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object')
    );
    $dropped->start();
    expect($dropped->isSuspended())->toBeTrue();
    unset($dropped);
    gc_collect_cycles();
    expect($requests)->toHaveCount(1);

    $server = cancellationSilentServer();
    $token = new CancellationToken();
    CancellationScope::cancelAfter($token, 300);
    $started = microtime(true);

    $caught = cancellationOutcome(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        static fn (): mixed => cancellableApi($server)->call('GET', '/items', [], [], null, ['application/json'], null, 'object', cancellationToken: $token)
    );

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect(microtime(true) - $started)->toBeLessThan(10.0);
    expect($server->awaitClientGone())->toBeTrue();
    expect($server->hits())->toBe(1);
})->group('transport084');

test('cancelling an in flight call aborts the request without reporting a timeout', function (): void {
    $server = cancellationSilentServer();
    $token = new CancellationToken();
    CancellationScope::cancelAfter($token, 300);

    $caught = cancellationOutcome(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        static fn (): mixed => cancellableApi($server)->call('GET', '/items', [], [], null, ['application/json'], null, 'object', cancellationToken: $token)
    );

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect($caught)->not->toBeInstanceOf(NetworkTimeoutException::class);
    expect($caught)->not->toBeInstanceOf(NetworkException::class);
    expect($server->awaitClientGone())->toBeTrue();
})->group('transport060');

test('a cancellation or deadline set by the caller surfaces as the callers own error', function (): void {
    /** @var \ArrayObject<int, string> $requests */
    $requests = new \ArrayObject();
    $api = new TestableApi(inFlightTransport($requests), new Configuration('http://localhost'));
    $cancel = new class ('cancelled') extends \Exception {
    };

    $caught = cancelWhileInFlight(
        static fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object'),
        $cancel
    );

    expect($caught)->toBe($cancel);
    expect($caught)->not->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
})->group('misc029');

test('cancelling requests on the underlying HTTP client surfaces the cancellation unwrapped', function (): void {
    $cancel = new CancelledException('request cancelled');
    $api = new TestableApi(new ScriptedApiClient([$cancel]), new Configuration('http://localhost'));

    $caught = cancellationOutcome(
        static fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object')
    );

    expect($caught)->toBe($cancel);
})->group('misc262');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a timeout still raises the network timeout error when an unused cancellation token is supplied', function (): void {
    $server = cancellationSilentServer();
    $api = new TestableApi(
        new DefaultApiClient(
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            TransportOptions::builder()->timeout(300)->maxRetries(0)->cancellationToken(new CancellationToken())->build()
        ),
        new Configuration($server->url(''))
    );
    $token = new CancellationToken();

    $caught = cancellationOutcome(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        static fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object', cancellationToken: $token)
    );

    expect($caught)->toBeInstanceOf(NetworkTimeoutException::class);
    expect($token->isCancelled())->toBeFalse();
})->group('transport085');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the finish hook gets the cancellation and the call raises it again, never as the timeout error', function (): void {
    $server = cancellationSilentServer();
    $hook = new RecordingCallHook();
    $config = Configuration::builder()->baseUrl($server->url(''))->callHook($hook)->build();
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = new PetApi(new DefaultApiClient(TransportOptions::builder()->timeout(20000)->maxRetries(0)->build()), $config);
    $token = new CancellationToken();
    CancellationScope::cancelAfter($token, 300);

    $caught = cancellationOutcome(static function () use ($api, $token): void {
        $api->deletePet(7, new DeletePetOptions(cancellationToken: $token));
    });

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect($hook->outcomes[0]->error)->toBe($caught);
    expect($hook->outcomes[0]->error)->not->toBeInstanceOf(NetworkTimeoutException::class);
})->group('hooks015');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a call whose cancellation has already happened raises the cancellation error and sends nothing', function (): void {
    $sent = 0;
    $mock = new MockHttpClient(function () use (&$sent): MockResponse {
        $sent++;

        return new MockResponse('{}', ['http_code' => 200]);
    });
    /** @var \ArrayObject<int, string> $asked */
    $asked = new \ArrayObject();
    $credentials = new class ($asked) implements Authenticator {
        /** @param \ArrayObject<int, string> $asked */
        public function __construct(private \ArrayObject $asked)
        {
        }

        public function getHost(): string
        {
            return '';
        }

        public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
        {
            $this->asked->append('token request');

            return ['Authorization' => 'Bearer fetched'];
        }

        public function getQueryParams(): array
        {
            return [];
        }

        public function getCookieParams(): array
        {
            return [];
        }
    };
    $api = new TestableApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'));
    $token = new CancellationToken();
    $token->cancel();

    $caught = cancellationOutcome(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        static fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object', $credentials, cancellationToken: $token)
    );

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect($sent)->toBe(0);
    expect($asked)->toHaveCount(0);
})->group('transport068');

test('a call whose signal is already aborted is rejected with an abort error not a timeout', function (): void {
    $sent = 0;
    $mock = new MockHttpClient(function () use (&$sent): MockResponse {
        $sent++;

        return new MockResponse('', ['http_code' => 200]);
    });
    $api = new PetApi(new StubbedDefaultApiClient($mock), new Configuration('http://localhost'));
    $token = new CancellationToken();
    $token->cancel();

    $caught = cancellationOutcome(static function () use ($api, $token): void {
        $api->deletePet(7, new DeletePetOptions(cancellationToken: $token));
    });

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect($caught)->not->toBeInstanceOf(NetworkTimeoutException::class);
    expect($sent)->toBe(0);
})->group('misc035');

test('a call whose cancel signal is already aborted rejects at once and sends nothing', function (): void {
    $sent = 0;
    $mock = new MockHttpClient(function () use (&$sent): MockResponse {
        $sent++;

        return new MockResponse('', ['http_code' => 200]);
    });
    $token = new CancellationToken();
    $transportOptions = TransportOptions::builder()->cancellationToken($token)->build();
    $client = new \PetstoreClient\Client(
        new BearerAuthenticator('http://localhost:8080', 'test-token'),
        $transportOptions,
        new StubbedDefaultApiClient($mock, $transportOptions)
    );
    $token->cancel();
    $started = microtime(true);

    $caught = cancellationOutcome(static function () use ($client): void {
        $client->pet->deletePet(7);
    });

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect(microtime(true) - $started)->toBeLessThan(1.0);
    expect($sent)->toBe(0);
})->group('misc152');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a cancel signal set on the client or on a call cancels the same in flight request', function (bool $onClient): void {
    $server = cancellationSilentServer();
    $token = new CancellationToken();
    $api = cancellableApi($server, $onClient ? $token : null);
    CancellationScope::cancelAfter($token, 300);

    $caught = cancellationOutcome(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        static fn (): mixed => $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object', cancellationToken: $onClient ? null : $token)
    );

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect($server->awaitClientGone())->toBeTrue();
})->group('misc153')->with([
    'the token of the transport' => [true],
    'the token of the call' => [false],
]);

/**
 * A transport that records the cancellation and the context value it sees, stays in flight until
 * the fiber that runs the call is resumed, and then honours the cancellation of the call.
 *
 * @param \ArrayObject<int, CancellationToken|null> $tokens       the cancellation each request saw
 * @param \ArrayObject<int, mixed>                  $values       the context value each request saw
 * @param \Closure(): mixed                          $contextValue reads the caller's context value
 */
function cancellationAwareTransport(\ArrayObject $tokens, \ArrayObject $values, \Closure $contextValue): ApiClient
{
    return new class ($tokens, $values, $contextValue) implements ApiClient {
        /**
         * @param \ArrayObject<int, CancellationToken|null> $tokens
         * @param \ArrayObject<int, mixed>                  $values
         * @param \Closure(): mixed                          $contextValue
         */
        public function __construct(
            private \ArrayObject $tokens,
            private \ArrayObject $values,
            private \Closure $contextValue
        ) {
        }

        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            $cancellation = CancellationScope::current();
            $this->tokens->append($cancellation);
            $this->values->append(($this->contextValue)());
            \Fiber::suspend('in flight');
            CancellationScope::throwIfCancelled($cancellation);

            return new ApiHttpResponse(200, '{}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
}

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('cancellation and context values given to a call reach the transport and cancelling cancels it', function (): void {
    /** @var \ArrayObject<int, CancellationToken|null> $tokens */
    $tokens = new \ArrayObject();
    /** @var \ArrayObject<int, mixed> $values */
    $values = new \ArrayObject();
    $key = \OpenTelemetry\Context\Context::createKey('caller');
    $contextValue = static fn (): mixed => \OpenTelemetry\Context\Context::getCurrent()->get($key);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = new TestableApi(cancellationAwareTransport($tokens, $values, $contextValue), new Configuration('http://localhost'));
    $token = new CancellationToken();
    $fiber = new \Fiber(static function () use ($api, $token, $key): mixed {
        $scope = \OpenTelemetry\Context\Context::getCurrent()->with($key, 'caller-value')->activate();
        try {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object', cancellationToken: $token);
        } finally {
            $scope->detach();
        }
    });
    $fiber->start();
    expect($fiber->isSuspended())->toBeTrue();
    expect($tokens[0] ?? null)->toBe($token);
    expect($values[0] ?? null)->toBe('caller-value');

    $token->cancel();
    $caught = cancellationOutcome(static fn (): mixed => $fiber->resume());

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect($fiber->isTerminated())->toBeTrue();
})->group('transport069');

test('an authenticator that makes a request receives the callers cancellation and context values', function (): void {
    $key = \OpenTelemetry\Context\Context::createKey('caller');
    $contextValue = static fn (): mixed => \OpenTelemetry\Context\Context::getCurrent()->get($key);
    /** @var \ArrayObject<int, mixed> $seen */
    $seen = new \ArrayObject();
    $credentials = new class ($seen, $contextValue) implements Authenticator {
        /**
         * @param \ArrayObject<int, mixed> $seen
         * @param \Closure(): mixed        $contextValue
         */
        public function __construct(
            private \ArrayObject $seen,
            private \Closure $contextValue
        ) {
        }

        public function getHost(): string
        {
            return '';
        }

        public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
        {
            $this->seen->append($cancellationToken);
            $this->seen->append(($this->contextValue)());

            return ['X-Context' => 'from-context'];
        }

        public function getQueryParams(): array
        {
            return [];
        }

        public function getCookieParams(): array
        {
            return [];
        }
    };
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));
    $token = new CancellationToken();
    $scope = \OpenTelemetry\Context\Context::getCurrent()->with($key, 'caller-value')->activate();
    try {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api->call('GET', '/test/echo', [], [], null, ['application/json'], 'application/json', null, $credentials, cancellationToken: $token);
    } finally {
        $scope->detach();
    }

    expect($seen[0] ?? null)->toBe($token);
    expect($seen[1] ?? null)->toBe('caller-value');
    expect($client->capturedHeaders['X-Context'] ?? null)->toBe('from-context');
    expect(CancellationScope::current())->toBeNull();
})->group('misc061');

test('cancelling the call aborts the stream and is never raised as a timeout', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Type: application/octet-stream', 'Transfer-Encoding: chunked');
        chunk($socket, 'tick');
        holdUntilGone($socket);
        gone();
        PHP);
    $api = new TestableApi(
        new DefaultApiClient(TransportOptions::builder()->idleTimeout(20000)->maxRetries(0)->build()),
        new Configuration($server->url(''))
    );
    $token = new CancellationToken();
    $stream = $api->stream('GET', '/items/blob', cancellationToken: $token)->data;
    assert($stream instanceof ByteStream);
    expect($stream->read(4))->toBe('tick');
    CancellationScope::cancelAfter($token, 300);
    $started = microtime(true);

    $caught = cancellationOutcome(static fn (): string => $stream->read(1));

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect($caught)->not->toBeInstanceOf(NetworkTimeoutException::class);
    expect(microtime(true) - $started)->toBeLessThan(10.0);
    expect($server->awaitClientGone())->toBeTrue();
})->group('streaming020');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('cancelling the client cancellation token mid stream aborts the next read with the cancellation error', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Content-Type: application/octet-stream', 'Transfer-Encoding: chunked');
        chunk($socket, 'tick');
        holdUntilGone($socket);
        gone();
        PHP);
    $token = new CancellationToken();
    $api = new TestableApi(
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        new DefaultApiClient(TransportOptions::builder()->idleTimeout(20000)->maxRetries(0)->cancellationToken($token)->build()),
        new Configuration($server->url(''))
    );
    $stream = $api->stream('GET', '/items/blob')->data;
    assert($stream instanceof ByteStream);
    expect($stream->read(4))->toBe('tick');
    $token->cancel();
    $started = microtime(true);

    $caught = cancellationOutcome(static fn (): string => $stream->read(1));

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect($caught)->not->toBeInstanceOf(NetworkTimeoutException::class);
    expect($caught?->getMessage())->toBe('The call was cancelled');
    expect(microtime(true) - $started)->toBeLessThan(10.0);
    expect($server->awaitClientGone())->toBeTrue();
})->group('streaming800');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the span still reaches the traceparent when headers are built before credentials are waited on', function (): void {
    withBaseApiTestTracing(function (\OpenTelemetry\SDK\Trace\TracerProvider $tracerProvider): void {
        $client = new CapturingApiClient();
        $api = new TestableApi($client, new Configuration('http://localhost'));
        $slowCredentials = new class implements Authenticator {
            public function getHost(): string
            {
                return '';
            }

            public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
            {
                \Fiber::suspend('waiting for the credentials');

                return ['x-credential' => 'secret'];
            }

            public function getQueryParams(): array
            {
                return [];
            }

            public function getCookieParams(): array
            {
                return [];
            }
        };
        $span = $tracerProvider->getTracer('base-api-test')->spanBuilder('caller')->startSpan();
        $fiber = new \Fiber(static function () use ($api, $slowCredentials, $span): void {
            $scope = $span->activate();
            try {
                /* phpcs:ignore Generic.Files.LineLength.TooLong */
                $api->call('GET', '/test/echo', [], [], null, ['application/json'], 'application/json', null, $slowCredentials);
            } finally {
                $scope->detach();
            }
        });
        $fiber->start();
        expect($fiber->isSuspended())->toBeTrue();
        $fiber->resume();
        $span->end();

        $context = $span->getContext();
        expect($client->capturedHeaders['x-credential'] ?? null)->toBe('secret');
        expect($client->capturedHeaders['traceparent'] ?? null)->toBe(sprintf(
            '00-%s-%s-%02x',
            $context->getTraceId(),
            $context->getSpanId(),
            $context->getTraceFlags()
        ));
    });
})->group('tracing014');

test('concurrent operations each send the traceparent of their own callers span', function (): void {
    withBaseApiTestTracing(function (\OpenTelemetry\SDK\Trace\TracerProvider $tracerProvider): void {
        /** @var \ArrayObject<int, string> $requests */
        $requests = new \ArrayObject();
        /** @var \ArrayObject<int, array<string, string>> $headersSeen */
        $headersSeen = new \ArrayObject();
        $api = new TestableApi(inFlightTransport($requests, null, $headersSeen), new Configuration('http://localhost'));
        $tracer = $tracerProvider->getTracer('base-api-test');
        $spans = [$tracer->spanBuilder('first')->startSpan(), $tracer->spanBuilder('second')->startSpan()];
        $fibers = [];
        foreach ($spans as $span) {
            $fibers[] = new \Fiber(static function () use ($api, $span): void {
                $scope = $span->activate();
                try {
                    $api->call('GET', '/items', [], [], null, ['application/json'], null, 'object');
                } finally {
                    $scope->detach();
                }
            });
        }
        foreach ($fibers as $fiber) {
            $fiber->start();
        }
        foreach ($fibers as $fiber) {
            $fiber->resume();
        }

        expect($headersSeen)->toHaveCount(2);
        foreach ($spans as $index => $span) {
            $span->end();
            $context = $span->getContext();
            expect($headersSeen[$index]['traceparent'] ?? null)->toBe(sprintf(
                '00-%s-%s-%02x',
                $context->getTraceId(),
                $context->getSpanId(),
                $context->getTraceFlags()
            ));
        }
        expect($headersSeen[0]['traceparent'] ?? '')->not->toBe($headersSeen[1]['traceparent'] ?? '');
    });
})->group('tracing015');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a non 2xx streaming call raises the typed error with the status and body never a stream', function (int $status, string $expected): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new ScriptedApiClient([new ApiHttpResponse($status, '{"error":"went wrong"}', new ResponseHeaders(['Content-Type' => 'application/json']))]);
    $api = new TestableApi($client, new Configuration('http://localhost'));

    try {
        $api->stream('GET', '/items/blob');
        test()->fail('Expected the error status to raise');
    } catch (ApiException $e) {
        expect($e::class)->toBe($expected);
        expect($e->getStatusCode())->toBe($status);
        expect($e->getResponseBody())->toBe('{"error":"went wrong"}');
        expect($e->getRequestPath())->toBe('/items/blob');
    }
})->group('streaming008')->with([
    'not found' => [404, NotFoundException::class],
    'teapot' => [418, ClientException::class],
    'internal error' => [500, InternalServerErrorException::class],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a stream call sends the same user agent, request id, trace context and authentication as a buffered call', function (): void {
    /** @var list<array<string, list<string>>> $seen */
    $seen = [];
    $mock = new MockHttpClient(
        function (string $method, string $url, array $options) use (&$seen): MockResponse {
            $seen[] = $options['normalized_headers'] ?? [];

            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new MockResponse('ok', ['http_code' => 200, 'response_headers' => ['Content-Type' => 'application/octet-stream']]);
        }
    );
    $transport = new StubbedDefaultApiClient(
        $mock,
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        TransportOptions::builder()->userAgent('MyApp/1.0')->injectRequestId(true)->defaultHeader('X-Tenant', 'acme')->build()
    );
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = new TestableApi($transport, new Configuration('http://localhost'), new TestAuthenticator(headers: ['X-Client-Auth' => 'token-1']));

    $api->call('GET', '/items/blob', [], [], null, ['application/octet-stream'], null);
    $result = $api->stream('GET', '/items/blob');
    $stream = $result->data;
    assert($stream instanceof ByteStream);
    expect($stream->readAll())->toBe('ok');

    [$buffered, $streamed] = $seen;
    foreach (['accept-encoding', 'x-request-id'] as $differs) {
        expect($streamed)->toHaveKey($differs);
        expect($buffered)->toHaveKey($differs);
        unset($buffered[$differs], $streamed[$differs]);
    }
    expect($streamed)->toEqual($buffered);
    expect($streamed['user-agent'])->toBe(['User-Agent: MyApp/1.0']);
    expect($streamed['x-client-auth'])->toBe(['X-Client-Auth: token-1']);
})->group('streaming017');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a 401 on a streaming call refreshes the OAuth2 token and replays once before the stream returns', function (): void {
    /** @var \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
    $requests = new \ArrayObject();
    $client = new class ($requests) implements ApiClient, StreamingApiClient {
        private int $issued = 0;

        /** @param \ArrayObject<int, array{url: string, headers: array<string, string>}> $requests */
        public function __construct(private readonly \ArrayObject $requests)
        {
        }

        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            $this->issued++;

            return new ApiHttpResponse(
                200,
                (string) json_encode(['access_token' => 't' . $this->issued, 'expires_in' => 3600]),
                new ResponseHeaders(['Content-Type' => 'application/json'])
            );
        }

        /** @param array<string, string> $headers */
        public function sendStreaming(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            ?int $timeoutMs = null,
            ?int $maxRetries = null,
            ?int $idleTimeoutMs = null,
        ): ByteStream {
            $this->requests[] = ['url' => $url, 'headers' => $headers];
            $status = ($headers['Authorization'] ?? '') === 'Bearer t2' ? 200 : 401;
            $pending = ['bytes'];

            return new ByteStream(
                $status,
                new ResponseHeaders(['content-type' => 'application/octet-stream']),
                static function () use (&$pending): ?string {
                    return array_shift($pending);
                },
                static function (): void {
                }
            );
        }
    };
    $auth = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'id',
        'secret',
        'https://auth.example.com/token',
        []
    );
    $auth->setApiClient($client);
    $api = new TestableApi($client, new Configuration('http://localhost'), $auth);

    $result = $api->stream('GET', '/items/blob');

    expect($result->statusCode)->toBe(200);
    $calls = $requests->getArrayCopy();
    expect($calls)->toHaveCount(2);
    expect($calls[0]['headers']['Authorization'])->toBe('Bearer t1');
    expect($calls[1]['headers']['Authorization'])->toBe('Bearer t2');
    $stream = $result->data;
    assert($stream instanceof ByteStream);
    expect($stream->readAll())->toBe('bytes');
})->group('streaming018');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a transport without a streaming method fails a stream call as unsupported buffered calls work', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    expect(fn (): mixed => $api->stream('GET', '/items/blob'))
        ->toThrow(\BadMethodCallException::class, CapturingApiClient::class . ' cannot stream');
    expect($client->capturedUrl)->toBe('');

    $api->call('GET', '/items/blob', [], [], null, ['application/json'], null);
    expect($client->capturedUrl)->toBe('http://localhost/items/blob');
})->group('streaming030');

/**
 * A transport that answers every connection of an event stream with the next scripted body (an empty
 * one is a 204), recording the headers it was sent.
 *
 * @param list<string> $bodies
 */
function eventStreamTransport(array $bodies): ScriptedApiClient
{
    return new ScriptedApiClient(array_map(
        static fn (string $text): ApiHttpResponse => $text === ''
            ? new ApiHttpResponse(204, '', new ResponseHeaders([]))
            : new ApiHttpResponse(200, $text, new ResponseHeaders(['Content-Type' => 'text/event-stream'])),
        $bodies
    ));
}

/**
 * The value of a header, whatever the casing of its name.
 *
 * @param array<string, string> $headers
 */
function sentHeader(array $headers, string $name): ?string
{
    foreach ($headers as $key => $value) {
        if (strcasecmp((string) $key, $name) === 0) {
            return $value;
        }
    }

    return null;
}

/**
 * How often a header is present, whatever the casing of its name.
 *
 * @param array<string, string> $headers
 */
function sentHeaderCount(array $headers, string $name): int
{
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    return count(array_filter(array_keys($headers), static fn (int|string $key): bool => strcasecmp((string) $key, $name) === 0));
}

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a streaming media type gets a stream method and a JSON Lines only operation gets no buffered one', function (): void {
    foreach (['exportOrders', 'watchOrders', 'watchNotices'] as $operation) {
        expect(method_exists(StoreApi::class, $operation . 'Stream'))->toBeTrue();
        expect(method_exists(StoreApi::class, $operation))->toBeFalse();
        expect(method_exists(StoreApi::class, $operation . 'WithHttpInfo'))->toBeFalse();
    }
    $exportType = (new \ReflectionMethod(StoreApi::class, 'exportOrdersStream'))->getReturnType();
    $watchType = (new \ReflectionMethod(StoreApi::class, 'watchNoticesStream'))->getReturnType();
    assert($exportType instanceof \ReflectionNamedType && $watchType instanceof \ReflectionNamedType);
    expect($exportType->getName())->toBe(\Generator::class);
    expect($watchType->getName())->toBe(SseStream::class);
})->group('streaming028');

test('an SSE request sends the event stream Accept header no cache and identity encoding', function (): void {
    $client = eventStreamTransport(["data: a\n\n", '']);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    foreach ((new TestableApi($client, new Configuration('http://localhost')))->events([], new StreamOptions(reconnectDelay: 1)) as $ignored) {
    }
    $sent = $client->requests[0]['headers'];
    expect(sentHeader($sent, 'Accept'))->toBe('text/event-stream');
    expect(sentHeader($sent, 'Cache-Control'))->toBe('no-cache');
    expect(sentHeader($sent, 'Accept-Encoding'))->toBe('identity');

    $own = eventStreamTransport(["data: a\n\n", '']);
    $api = new TestableApi($own, new Configuration('http://localhost', ['accept-encoding' => 'gzip']));
    foreach ($api->events(['cache-control' => 'max-age=0'], new StreamOptions(reconnectDelay: 1)) as $ignored) {
    }
    $chosen = $own->requests[0]['headers'];
    expect(sentHeader($chosen, 'Cache-Control'))->toBe('max-age=0');
    expect(sentHeaderCount($chosen, 'Cache-Control'))->toBe(1);
    expect(sentHeader($chosen, 'Accept-Encoding'))->toBe('gzip');
    expect(sentHeaderCount($chosen, 'Accept-Encoding'))->toBe(1);
})->group('sse006');

test('an SSE stream sends the initial last event id of the call on its first request', function (): void {
    $client = eventStreamTransport(["data: a\n\n", '']);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    foreach ((new TestableApi($client, new Configuration('http://localhost')))->events([], new StreamOptions(reconnectDelay: 1, lastEventId: '42')) as $ignored) {
    }

    expect(sentHeader($client->requests[0]['headers'], 'Last-Event-ID'))->toBe('42');
})->group('sse012');

test('an SSE reconnect rebuilds the headers so a refreshed token is the one sent', function (): void {
    $client = eventStreamTransport(["data: a\n\n", '']);
    $rotating = new class implements Authenticator {
        private int $issued = 0;

        public function getHost(): string
        {
            return '';
        }

        public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
        {
            $this->issued++;

            return ['Authorization' => 'Bearer t' . $this->issued];
        }

        public function getQueryParams(): array
        {
            return [];
        }

        public function getCookieParams(): array
        {
            return [];
        }
    };

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    foreach ((new TestableApi($client, new Configuration('http://localhost'), $rotating))->events([], new StreamOptions(reconnectDelay: 1)) as $ignored) {
    }

    expect($client->requests)->toHaveCount(2);
    expect(sentHeader($client->requests[0]['headers'], 'Authorization'))->toBe('Bearer t1');
    expect(sentHeader($client->requests[1]['headers'], 'Authorization'))->toBe('Bearer t2');
})->group('sse013');

test('an SSE reconnect sends Last-Event ID only when the last event id is not empty', function (): void {
    $client = eventStreamTransport(["data: a\n\n", "id: 5\ndata: b\n\n", '']);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    foreach ((new TestableApi($client, new Configuration('http://localhost')))->events([], new StreamOptions(reconnectDelay: 1)) as $ignored) {
    }

    expect($client->requests)->toHaveCount(3);
    expect(sentHeader($client->requests[0]['headers'], 'Last-Event-ID'))->toBeNull();
    expect(sentHeader($client->requests[1]['headers'], 'Last-Event-ID'))->toBeNull();
    expect(sentHeader($client->requests[2]['headers'], 'Last-Event-ID'))->toBe('5');
})->group('sse020');

/** An Allowance within every constraint of its schema. */
function validAllowance(): Allowance
{
    return new Allowance(
        label: 'abc',
        count: 5,
        ratio: 0.5,
        step: 10,
        codes: new \Ds\Vector(['a']),
        limits: new \Ds\Map(['a' => 1]),
        tier: new AllowanceTier(level: 1, name: 'ab'),
        parts: new \Ds\Vector([new AllowanceTier(level: 1, name: 'ab')]),
    );
}

/**
 * Submits a body with constraint validation on and returns what was raised and how many requests
 * reached the transport.
 *
 * @return array{0: \Throwable|null, 1: int}
 */
function constraintRefusal(Allowance $body): array
{
    $client = new ScriptedApiClient();
    $api = new StoreApi($client, new Configuration('http://localhost', validateConstraints: true));
    $error = null;
    try {
        $api->submitAllowance($body);
    } catch (\Throwable $e) {
        $error = $e;
    }

    return [$error, count($client->requests)];
}

test('constraint validation is off by default so a body breaking a keyword is sent unchanged', function (): void {
    $client = new ScriptedApiClient();
    $api = new StoreApi($client, new Configuration('http://localhost'));

    $api->submitAllowance(validAllowance()->withLabel('a')->withCount(0));

    expect($client->requests)->toHaveCount(1);
    $sent = $client->requests[0]['body'];
    expect(is_string($sent) && str_contains($sent, '"label":"a"') && str_contains($sent, '"count":0'))->toBeTrue();
})->group('models706');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a body that breaks one validation keyword is refused before it is sent', function (\Closure $change, string $rule): void {
    $body = $change(validAllowance());
    assert($body instanceof Allowance);

    [$error, $sends] = constraintRefusal($body);

    expect($error)->not->toBeNull();
    expect($error === null ? null : $error::class)->toBe(\InvalidArgumentException::class);
    expect($error?->getMessage())->toBe('Invalid request body: ' . $rule);
    expect($sends)->toBe(0);
})->group('models707')->with([
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'minLength' => [static fn (Allowance $a): Allowance => $a->withLabel('a'), 'label must be at least 2 characters long'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'maxLength' => [static fn (Allowance $a): Allowance => $a->withLabel('abcdef'), 'label must be at most 5 characters long'],
    'pattern' => [static fn (Allowance $a): Allowance => $a->withLabel('ab1'), 'label must match the pattern ^[a-z]+$'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'pattern on a second line' => [static fn (Allowance $a): Allowance => $a->withLabel("ab\nC"), 'label must match the pattern ^[a-z]+$'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'pattern before a last line feed' => [static fn (Allowance $a): Allowance => $a->withLabel("ab\n"), 'label must match the pattern ^[a-z]+$'],
    'minimum' => [static fn (Allowance $a): Allowance => $a->withCount(0), 'count must be greater than or equal to 1'],
    'maximum' => [static fn (Allowance $a): Allowance => $a->withCount(11), 'count must be less than or equal to 10'],
    'maximum above 2^53' => [
        static fn (Allowance $a): Allowance => $a->withTier(new AllowanceTier(serial: 18014398509481984)),
        'tier.serial must be less than or equal to 18014398509481983',
    ],
    'exclusiveMinimum' => [static fn (Allowance $a): Allowance => $a->withRatio(0.0), 'ratio must be greater than 0'],
    'exclusiveMaximum' => [static fn (Allowance $a): Allowance => $a->withRatio(1.0), 'ratio must be less than 1'],
    'multipleOf' => [static fn (Allowance $a): Allowance => $a->withStep(7), 'step must be a multiple of 5'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'minItems' => [static fn (Allowance $a): Allowance => $a->withCodes(new \Ds\Vector()), 'codes must have at least 1 items'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'maxItems' => [static fn (Allowance $a): Allowance => $a->withCodes(new \Ds\Vector(['a', 'b', 'c', 'd'])), 'codes must have at most 3 items'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'minProperties' => [static fn (Allowance $a): Allowance => $a->withLimits(new \Ds\Map()), 'limits must have at least 1 properties'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'maxProperties' => [static fn (Allowance $a): Allowance => $a->withLimits(new \Ds\Map(['a' => 1, 'b' => 2, 'c' => 3])), 'limits must have at most 2 properties'],
]);

test('a length counts code points, so three astral characters are within a maximum of 5', function (): void {
    [$error] = constraintRefusal(validAllowance()->withLabel("\u{1F600}\u{1F600}\u{1F600}"));

    expect($error?->getMessage())->toBe('Invalid request body: label must match the pattern ^[a-z]+$');
})->group('models707');

test('a violation inside a held model names its path', function (): void {
    [$error, $sends] = constraintRefusal(validAllowance()->withTier(new AllowanceTier(level: -1)));

    expect($error === null ? null : $error::class)->toBe(\InvalidArgumentException::class);
    expect($error?->getMessage())->toBe('Invalid request body: tier.level must be greater than or equal to 0');
    expect($sends)->toBe(0);
})->group('models708');

test('a violation inside a list of models names the item index', function (): void {
    [$error, $sends] = constraintRefusal(
        validAllowance()->withParts(new \Ds\Vector([new AllowanceTier(level: 1), new AllowanceTier(level: -1)]))
    );

    expect($error === null ? null : $error::class)->toBe(\InvalidArgumentException::class);
    expect($error?->getMessage())->toBe('Invalid request body: parts[1].level must be greater than or equal to 0');
    expect($sends)->toBe(0);

    [$error, $sends] = constraintRefusal(validAllowance()->withBadges(new \Ds\Set([new AllowanceBadge(code: 'bad')])));

    expect($error?->getMessage())->toBe('Invalid request body: badges[0].code must match the pattern ^[A-Z]+$');
    expect($sends)->toBe(0);
})->group('models708');

test('the first item of a list is index 0', function (): void {
    [$error] = constraintRefusal(validAllowance()->withParts(new \Ds\Vector([new AllowanceTier(name: 'abcd')])));

    expect($error?->getMessage())->toBe('Invalid request body: parts[0].name must be at most 3 characters long');
})->group('models708');

test('a body within every constraint is sent', function (): void {
    [$error, $sends] = constraintRefusal(validAllowance());

    expect($error)->toBeNull();
    expect($sends)->toBe(1);
})->group('models709');

test('null and absent values are not checked', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    [$error, $sends] = constraintRefusal(new Allowance(tier: new AllowanceTier(), parts: new \Ds\Vector([new AllowanceTier()])));

    expect($error)->toBeNull();
    expect($sends)->toBe(1);
})->group('models709');

test('a form urlencoded body repeats the key for each array element keeping the pairs order', function (): void {
    $client = new CapturingApiClient();
    $api = new TestableApi($client, new Configuration('http://localhost'));

    $api->call('POST', '/form', [], [], ['ids' => [1, 2]], ['application/json'], 'application/x-www-form-urlencoded');

    expect($client->capturedBody)->toBe('ids=1&ids=2');
})->group('serialization122');

/**
 * A raw server that keeps every request body and answers each request with the next status, 200 once they
 * are used up. A 303 points at another path.
 */
function attemptServer(int ...$statuses): RawServer
{
    return RawServer::serve(str_replace('STATUSES', implode(', ', $statuses), <<<'PHP'
        recordBody($socket, $head, $hit);
        $status = [STATUSES][$hit - 1] ?? 200;
        replyJson($socket, $status, '{"ok":true}', 'Retry-After: 0', ...($status === 303 ? ['Location: /other'] : []));
        PHP));
}

/**
 * The value of a header in every request that carried it.
 *
 * @return list<string>
 */
function sentValues(RawServer $server, string $name): array
{
    $values = [];
    foreach (array_keys($server->heads()) as $connection) {
        $value = $server->header($name, $connection);
        if ($value !== null) {
            $values[] = $value;
        }
    }

    return $values;
}

/**
 * An API on a raw server through a real transport.
 *
 * @param array<string, string> $defaults the default headers of the configuration
 */
function attemptApi(
    RawServer $server,
    ?TransportOptionsBuilder $options = null,
    array $defaults = [],
    ?CallHook $hook = null,
    ?Authenticator $auth = null
): TestableApi {
    return new TestableApi(
        new DefaultApiClient($options?->build()),
        new Configuration($server->url(''), $defaults, $hook),
        $auth
    );
}

function numbered(): TransportOptionsBuilder
{
    return TransportOptions::builder()->attemptHeader('X-Attempt-Number');
}

/** An authenticator whose token a 401 can renew. */
function renewableAuthenticator(): Authenticator
{
    return new class extends TestAuthenticator {
        private int $renewals = 0;

        public function invalidateAccessToken(): void
        {
            $this->renewals++;
        }

        public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
        {
            return ['Authorization' => 'Bearer t' . $this->renewals];
        }
    };
}

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('every send carries the number of its attempt which the retry notification reports', function (bool $stream): void {
    $name = 'X-Attempt-Number';
    $hook = new RecordingCallHook();
    $server = attemptServer(503, 503);
    $api = attemptApi($server, numbered(), hook: $hook);
    if ($stream) {
        $api->stream('GET', '/things')->data?->close();
    } else {
        $api->call('GET', '/things', [], [], null, ['application/json'], null);
    }

    expect(sentValues($server, $name))->toBe(['1', '2', '3']);
    expect(array_map(static fn (\PetstoreClient\RetryInfo $info): int => $info->attempt, $hook->retries))->toBe([1, 2]);
    expect($hook->headersSeen[0][$name])->toBe('1');

    /* The replay after a 401 starts at 1 again, as the notification does. */
    $refusing = attemptServer(503, 401);
    $renewed = attemptApi($refusing, numbered(), auth: renewableAuthenticator());
    if ($stream) {
        $renewed->stream('GET', '/things')->data?->close();
    } else {
        $renewed->call('GET', '/things', [], [], null, ['application/json'], null);
    }
    expect(sentValues($refusing, $name))->toBe(['1', '2', '1']);
    expect(sentValues($refusing, 'Authorization'))->toBe(['Bearer t0', 'Bearer t0', 'Bearer t1']);

    /* The number belongs on every hop, whatever the header is called. */
    $target = attemptServer();
    $origin = RawServer::serve(str_replace('TARGET', $target->url('/final'), <<<'PHP'
        reply($socket, 307, 'Location: TARGET', 'Content-Length: 0');
        PHP));
    attemptApi($origin, TransportOptions::builder()->attemptHeader('X-Attempt-Key')->defaultHeader('X-Other-Key', 's3'))
        ->call('GET', '/things', [], [], null, ['application/json'], null);

    expect($target->header('X-Attempt-Key'))->toBe('1');
    expect($target->header('X-Other-Key'))->toBeNull();
})->group('retries960')->with(['buffered' => [false], 'streamed' => [true]]);

test('no attempt number is sent by default and a header of the caller is kept on every attempt', function (): void {
    $name = 'X-Attempt-Number';
    $plain = attemptServer(503);
    attemptApi($plain)->call('GET', '/things', [], [], null, ['application/json'], null);
    expect($plain->hits())->toBe(2);
    expect(sentValues($plain, $name))->toBe([]);

    $mine = [strtoupper($name) => 'mine'];
    $sources = [
        'transport default' => [numbered()->defaultHeaders($mine), [], null],
        'configuration default' => [numbered(), $mine, null],
        'per call' => [numbered(), [], $mine],
    ];
    foreach ($sources as $source => [$options, $defaults, $callHeaders]) {
        $server = attemptServer(503);
        attemptApi($server, $options, $defaults)
            ->call('GET', '/things', [], [], null, ['application/json'], null, callHeaders: $callHeaders);
        expect(sentValues($server, $name))->toBe(['mine', 'mine'], $source);
    }
})->group('retries961');

function compressing(): TransportOptionsBuilder
{
    return TransportOptions::builder()->compressRequests(true);
}

test('a serialised body is sent gzipped only with the option and only when there is one', function (): void {
    $note = str_repeat('gzip ', 200);
    $factory = new \Nyholm\Psr7\Factory\Psr17Factory();
    $transports = [
        'the bundled transport' => new DefaultApiClient(compressing()->build()),
        'a PSR-18 client' => new \PetstoreClient\Psr18ApiClient(
            new \Symfony\Component\HttpClient\Psr18Client(null, $factory, $factory),
            $factory,
            $factory,
            compressing()->build()
        ),
    ];
    foreach ($transports as $name => $transport) {
        $server = attemptServer(503);
        $api = new TestableApi($transport, new Configuration($server->url('')));
        $api->call('PUT', '/things', [], [], ['note' => $note], ['application/json'], 'application/json');

        expect(sentValues($server, 'Content-Encoding'))->toBe(['gzip', 'gzip'], $name);
        expect(gzdecode($server->body(1)))->toBe('{"note":"' . $note . '"}', $name);
        expect($server->body(2))->toBe($server->body(1), $name);
        expect($server->header('Content-Length'))->toBe((string) strlen($server->body(1)), $name);
        expect(strlen($server->body(1)))->toBeLessThan(strlen($note), $name);
    }

    $plain = attemptServer();
    attemptApi($plain)->call('PUT', '/things', [], [], ['a' => 1], ['application/json'], 'application/json');
    expect(sentValues($plain, 'Content-Encoding'))->toBe([]);
    expect($plain->body(1))->toBe('{"a":1}');

    $bodiless = attemptServer();
    attemptApi($bodiless, compressing())->call('GET', '/things', [], [], null, ['application/json'], null);
    attemptApi($bodiless, compressing())->call('POST', '/things', [], [], '', ['application/json'], 'text/plain');
    expect(sentValues($bodiless, 'Content-Encoding'))->toBe([]);

    $texts = attemptServer();
    $api = attemptApi($texts, compressing());
    $api->call('POST', '/things', [], [], 'some text', ['application/json'], 'text/plain');
    $api->call('POST', '/things', [], [], ['a' => 'b c'], ['application/json'], 'application/x-www-form-urlencoded');
    expect([gzdecode($texts->body(1)), gzdecode($texts->body(2))])->toBe(['some text', 'a=b+c']);

    $request = attemptServer();
    (new \PetstoreClient\Client(new BearerAuthenticator($request->url(''), 't0'), compressing()->build()))
        ->request('POST', '/things', body: ['name' => 'x']);
    expect($request->header('Content-Encoding'))->toBe('gzip');
    expect(gzdecode($request->body(1)))->toBe('{"name":"x"}');

    /* The body does not cross a 303, so its encoding does not either. */
    $moved = attemptServer(303);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    attemptApi($moved, compressing())->call('POST', '/things', [], [], ['a' => 1], ['application/json'], 'application/json');
    expect($moved->hits())->toBe(2);
    expect(explode(' ', $moved->heads()[1])[0])->toBe('GET');
    expect($moved->header('Content-Encoding', 0))->toBe('gzip');
    expect($moved->header('Content-Encoding', 1))->toBeNull();
})->group('transport960');

test('a 415 on a compressed body is answered by one send of the plain body', function (bool $stream): void {
    $hook = new RecordingCallHook();
    $send = static function (RawServer $server) use ($hook, $stream): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api = attemptApi($server, numbered()->compressRequests(true)->maxRetries(0), hook: $hook, auth: renewableAuthenticator());
        if ($stream) {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            $api->stream('POST', '/things', [], [], ['name' => 'rex'], ['application/json'], 'application/json')->data?->close();
        } else {
            $api->call('POST', '/things', [], [], ['name' => 'rex'], ['application/json'], 'application/json');
        }
    };
    $server = attemptServer(415);
    $send($server);

    expect($server->hits())->toBe(2);
    expect(sentValues($server, 'Content-Encoding'))->toBe(['gzip']);
    expect($server->body(2))->toBe('{"name":"rex"}');
    expect(sentValues($server, 'X-Attempt-Number'))->toBe(['1', '1']);
    expect($hook->retries)->toBe([]);

    /* The answer holds for the rest of the call, the replay after a 401 included. */
    $renewing = attemptServer(415, 401);
    $send($renewing);
    expect($renewing->hits())->toBe(3);
    expect(sentValues($renewing, 'Content-Encoding'))->toBe(['gzip']);

    $refusing = attemptServer(415, 415);
    expect(fn () => $send($refusing))->toThrow(\PetstoreClient\Errors\UnsupportedMediaTypeException::class);
    expect($refusing->hits())->toBe(2);
})->group('transport961')->with(['buffered' => [false], 'streamed' => [true]]);

test('a body source, a multipart body and a call with its own content encoding are not compressed', function (): void {
    $text = str_repeat('plain ', 200);
    $server = attemptServer();
    $api = attemptApi($server, compressing());
    $api->call('PUT', '/things', [], [], BodySource::of($text), ['application/json'], 'application/octet-stream');
    $api->call('POST', '/things', [], [], ['note' => $text], ['application/json'], 'multipart/form-data');
    expect(sentValues($server, 'Content-Encoding'))->toBe([]);
    expect($server->body(1))->toBe($text);
    expect($server->body(2))->toContain($text);

    $mine = ['content-encoding' => 'x-mine'];
    $sources = [
        'transport default' => [compressing()->defaultHeaders($mine), [], null],
        'configuration default' => [compressing(), $mine, null],
        'per call' => [compressing(), [], $mine],
    ];
    foreach ($sources as $source => [$options, $defaults, $callHeaders]) {
        $own = attemptServer();
        attemptApi($own, $options, $defaults)
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            ->call('PUT', '/things', [], [], ['a' => 1], ['application/json'], 'application/json', callHeaders: $callHeaders);
        expect(sentValues($own, 'Content-Encoding'))->toBe(['x-mine'], $source);
        expect($own->body(1))->toBe('{"a":1}', $source);
    }
})->group('transport962');

/**
 * phpcs:ignore Generic.Files.LineLength.TooLong
 * @param \Closure(?string, ?int, ?string): string $signIn Your own sign-in: it sends the user to the authorization server and returns the new access token.
 */
function createStepUpClient(string $host, string $token, \Closure $signIn): Client
{
    $authenticator = new BearerAuthenticator($host, $token);
    $authenticator->setChallengeCallback(
        static function (AuthenticationChallenge $challenge) use ($host, $signIn): ?Authenticator {
            $error = $challenge->error;
            // Any other challenge keeps its error.
            if ($error !== 'insufficient_user_authentication' && $error !== 'insufficient_scope') {
                return null;
            }
            $newToken = $signIn($challenge->acrValues, $challenge->maxAge, $challenge->scope);

            return new BearerAuthenticator($host, $newToken);
        }
    );

    return Client::withAuthenticator($authenticator);
}

/** @return \Closure(AuthenticationChallenge, CallInfo, AuthServerClient): ?Authenticator */
function backchannelSignIn(
    string $host,
    string $backchannelUrl,
    string $tokenUrl,
    string $clientId,
    string $clientSecret,
    string $loginHint
): \Closure {
    return static function (
        AuthenticationChallenge $challenge,
        CallInfo $call,
        AuthServerClient $authServer
    ) use (
        $host,
        $backchannelUrl,
        $tokenUrl,
        $clientId,
        $clientSecret,
        $loginHint
    ): ?Authenticator {
        // Any other challenge keeps its error.
        if ($challenge->error !== 'insufficient_user_authentication') {
            return null;
        }

        // Ask the authorization server to contact the user.
        $request = [
            'client_id' => $clientId,
            'client_secret' => $clientSecret,
            'login_hint' => $loginHint,
            'scope' => 'openid',
            'binding_message' => 'Approve ' . $call->operationId,
        ];
        if ($challenge->acrValues !== null) {
            $request['acr_values'] = $challenge->acrValues;
        }
        /** @var array{auth_req_id: string, interval?: int} $started */
        $started = $authServer->postForm($backchannelUrl, $request);

        // Poll the token endpoint until the user has answered.
        $poll = [
            'grant_type' => 'urn:openid:params:grant-type:ciba',
            'auth_req_id' => $started['auth_req_id'],
            'client_id' => $clientId,
            'client_secret' => $clientSecret,
        ];
        $interval = $started['interval'] ?? 5;
        while (true) {
            $call->sleeper->sleep($interval);
            try {
                /** @var array{access_token: string} $token */
                $token = $authServer->postForm($tokenUrl, $poll);

                return new BearerAuthenticator($host, $token['access_token']);
            } catch (OAuth2ServerException $refusal) {
                $code = $refusal->errorCode;
                if ($code === 'slow_down') {
                    // The server asks for five more seconds between two polls.
                    $interval += 5;
                } elseif ($code === 'expired_token') {
                    // The user did not answer in time, so the caller gets the error of the API.
                    return null;
                } elseif ($code !== 'authorization_pending') {
                    // Any other refusal, such as access_denied, reaches the caller.
                    throw $refusal;
                }
            }
        }
    };
}

const STEP_UP_CHALLENGE = 'Bearer error="insufficient_user_authentication", acr_values="urn:mfa", max_age="300"';
const MORE_SCOPE_CHALLENGE = 'Bearer error="insufficient_scope", scope="items:read items:write"';

/**
 * A server that accepts one token and refuses every other one with a challenge.
 *
 * @param list<string> $challenges the lines of the `WWW-Authenticate` header of a refusal
 * @param string       $other      code that runs first: it answers another path and returns, or changes $token
 */
function challengingServer(string $token, int $status, array $challenges, string $other = ''): RawServer
{
    $lines = array_map(static fn (string $line): string => 'WWW-Authenticate: ' . $line, $challenges);

    return RawServer::serve(strtr(<<<'PHP'
        $body = recordBody($socket, $head, $hit);
        $path = explode(' ', $head)[1];
        $token = TOKEN;
        OTHER
        if (preg_match('/^authorization: (.*)$/im', $head, $match) === 1 && trim($match[1]) === 'Bearer ' . $token) {
            replyJson($socket, 200, '{"ok":true}');
        } else {
            replyJson($socket, STATUS, '{}', ...LINES);
        }
        PHP, [
        'TOKEN' => var_export($token, true),
        'OTHER' => $other,
        'STATUS' => (string) $status,
        'LINES' => var_export($lines, true),
    ]));
}

/**
 * The credentials of the requests to a path, in the order they arrived.
 *
 * @return list<string|null>
 */
function credentialsSentTo(RawServer $server, string $path): array
{
    $sent = [];
    foreach (array_keys($server->heads()) as $connection) {
        if ($server->path($connection) === $path) {
            $sent[] = $server->header('Authorization', $connection);
        }
    }

    return $sent;
}

/**
 * The form bodies posted to a path, in the order they arrived.
 *
 * @return list<string>
 */
function formsPostedTo(RawServer $server, string $path): array
{
    $forms = [];
    foreach (array_keys($server->heads()) as $connection) {
        if ($server->path($connection) === $path) {
            $forms[] = $server->body($connection + 1);
        }
    }

    return $forms;
}

/**
 * An authenticator with the token `old` whose callback counts its runs and gives a new token.
 *
 * @param \ArrayObject<int, string>|null $asked the error of the challenge of every run
 */
function answeringWith(RawServer $server, ?string $newToken, ?\ArrayObject $asked = null): BearerAuthenticator
{
    $host = $server->url('');
    $authenticator = new BearerAuthenticator($host, 'old');
    $authenticator->setChallengeCallback(
        static function (AuthenticationChallenge $challenge) use ($host, $newToken, $asked): ?Authenticator {
            $asked?->append((string) $challenge->error);

            return $newToken === null ? null : new BearerAuthenticator($host, $newToken);
        }
    );

    return $authenticator;
}

/** @return \PetstoreClient\ApiResult<mixed> */
function getChallengedItem(TestableApi $api): \PetstoreClient\ApiResult
{
    return $api->callOperation('echo_operation', '/items/{id}', 'GET', '/items/7');
}

test('a challenge header is read the same way by every SDK and a malformed one never fails', function (): void {
    $cases = [
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ["Bearer error=\"insufficient_user_authentication\", error_description=\"Sign in again\", acr_values=\"urn:mfa urn:hardware\", max_age=\"300\"", "Bearer|-|insufficient_user_authentication|Sign in again|-|urn:mfa urn:hardware|300"],
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ["Bearer realm=\"orders\", error=\"insufficient_scope\", scope=\"orders:read orders:write\"", "Bearer|orders|insufficient_scope|-|orders:read orders:write|-|-"],
        ["Bearer realm=orders, error=invalid_token, max_age=60", "Bearer|orders|invalid_token|-|-|-|60"],
        ["bEaReR ERROR=\"insufficient_scope\", Scope=\"a\"", "bEaReR|-|insufficient_scope|-|a|-|-"],
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ["Basic realm=\"files\", Bearer error=\"insufficient_scope\", scope=\"a\"", "Basic|files|-|-|-|-|-;Bearer|-|insufficient_scope|-|a|-|-"],
        ["Negotiate, Basic realm=\"files\"", "Negotiate|-|-|-|-|-|-;Basic|files|-|-|-|-|-"],
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ["Negotiate YIIB/a+b==, Bearer error=\"invalid_token\"", "Negotiate|-|-|-|-|-|-;Bearer|-|invalid_token|-|-|-|-"],
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ["Bearer realm=\"a \\\"quoted\\\" name, with a comma\", error=\"invalid_token\"", "Bearer|a \"quoted\" name, with a comma|invalid_token|-|-|-|-"],
        ["Bearer realm = \"spaced\" ,, error = invalid_token", "Bearer|spaced|invalid_token|-|-|-|-"],
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ["Bearer realm=\"no commas\" error=\"invalid_token\" scope=\"a b\"", "Bearer|no commas|invalid_token|-|a b|-|-"],
        ["Bearer error=\"first\", error=\"second\"", "Bearer|-|first|-|-|-|-"],
        ["Bearer error=\"\", scope=\"a\"", "Bearer|-||-|a|-|-"],
        ["Bearer max_age=\"soon\"", "Bearer|-|-|-|-|-|-"],
        ["Bearer max_age=\"-1\"", "Bearer|-|-|-|-|-|-"],
        ["Bearer max_age=\"4000000000\"", "Bearer|-|-|-|-|-|-"],
        ["Bearer error=\"never closed, scope=a", "Bearer|-|never closed, scope=a|-|-|-|-"],
        ["Bearer error=\"ends with a backslash\\", "Bearer|-|ends with a backslash\\|-|-|-|-"],
        ["Bearer @ error=\"invalid_token\"", "Bearer|-|invalid_token|-|-|-|-"],
        ["error=\"no scheme\", Bearer scope=\"a\"", "Bearer|-|-|-|a|-|-"],
        ["=\"stray\", Bearer scope=\"a\"", "Bearer|-|-|-|a|-|-"],
        ["Bearer", "Bearer|-|-|-|-|-|-"],
        [" , ,", ""],
        ["", ""],
    ];
    foreach ($cases as [$header, $expected]) {
        $read = [];
        foreach (AuthenticationChallenge::parse($header) as $challenge) {
            expect($challenge->rawHeader)->toBe($header);
            expect($challenge->parameters['error'] ?? null)->toBe($challenge->error);
            $read[] = implode('|', array_map(static fn (string|int|null $value): string => (string) ($value ?? '-'), [
                $challenge->scheme,
                $challenge->realm,
                $challenge->error,
                $challenge->errorDescription,
                $challenge->scope,
                $challenge->acrValues,
                $challenge->maxAge,
            ]));
        }
        expect(implode(';', $read))->toBe($expected, $header);
    }
})->group('challenge001');

test('new credentials from the callback are sent once more and kept for later calls', function (): void {
    $server = challengingServer('new', 401, ['Basic realm="items"', STEP_UP_CHALLENGE]);
    $host = $server->url('');
    /** @var \ArrayObject<int, list<string|int|null>> $asked */
    $asked = new \ArrayObject();
    $authenticator = new BearerAuthenticator($host, 'old');
    $authenticator->setChallengeCallback(
        static function (AuthenticationChallenge $challenge, CallInfo $call) use ($host, $asked): Authenticator {
            $asked->append([
                $challenge->scheme, $challenge->error, $challenge->acrValues, $challenge->maxAge,
                $call->operationId, $call->method, $call->urlTemplate, $call->url,
            ]);

            return new BearerAuthenticator($host, 'new');
        }
    );
    $api = attemptApi($server, auth: $authenticator);

    expect(getChallengedItem($api)->statusCode)->toBe(200);
    expect(getChallengedItem($api)->statusCode)->toBe(200);

    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer old', 'Bearer new', 'Bearer new']);
    expect($asked->getArrayCopy())->toBe([[
        'Bearer', 'insufficient_user_authentication', 'urn:mfa', 300,
        'echo_operation', 'GET', '/items/{id}', $host . '/items/7',
    ]]);
})->group('challenge002');

test('a callback that gives nothing leaves the error and sends nothing more', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    /** @var \ArrayObject<int, string> $asked */
    $asked = new \ArrayObject();
    $api = attemptApi($server, auth: answeringWith($server, null, $asked));

    try {
        getChallengedItem($api);
        test()->fail('Expected exception not thrown');
    } catch (UnauthorizedException $refused) {
        expect($refused->getResponseHeaders()?->getHeader('www-authenticate'))->toBe([STEP_UP_CHALLENGE]);
    }
    expect($asked)->toHaveCount(1);
    expect($server->hits())->toBe(1);
})->group('challenge003');

test('without a callback a challenge is the error it was before', function (): void {
    $server = challengingServer('new', 403, [MORE_SCOPE_CHALLENGE]);
    $api = attemptApi($server, auth: new BearerAuthenticator($server->url(''), 'old'));

    try {
        getChallengedItem($api);
        test()->fail('Expected exception not thrown');
    } catch (ForbiddenException $refused) {
        expect($refused->getResponseHeaders()?->getHeader('www-authenticate'))->toBe([MORE_SCOPE_CHALLENGE]);
    }
    expect($server->hits())->toBe(1);
})->group('challenge004');

test('a second refusal is reported and the callback is not asked again', function (): void {
    $server = challengingServer('other', 401, [STEP_UP_CHALLENGE]);
    /** @var \ArrayObject<int, string> $asked */
    $asked = new \ArrayObject();
    $api = attemptApi($server, auth: answeringWith($server, 'new', $asked));

    expect(fn () => getChallengedItem($api))->toThrow(UnauthorizedException::class);
    expect($asked)->toHaveCount(1);
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer old', 'Bearer new']);
})->group('challenge005');

test('a body that can be sent only once is not sent again and the callback is not asked', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    /** @var \ArrayObject<int, string> $asked */
    $asked = new \ArrayObject();
    $api = attemptApi($server, auth: answeringWith($server, 'new', $asked));
    $bytes = fopen('php://memory', 'r+b');
    assert($bytes !== false);
    fwrite($bytes, "\x01\x02\x03");
    rewind($bytes);

    expect(fn (): mixed => $api->call(
        'POST',
        '/items',
        [],
        [],
        BodySource::once($bytes),
        ['application/json'],
        'application/octet-stream'
    ))->toThrow(UnauthorizedException::class);
    expect($asked)->toHaveCount(0);
    expect($server->hits())->toBe(1);
})->group('challenge006');

test('concurrent calls that meet one challenge run the callback once and share its answer', function (): void {
    /* Every call has taken the old token before the first one is refused. */
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    /** @var \ArrayObject<int, string> $asked */
    $asked = new \ArrayObject();
    $hook = new RecordingCallHook(edit: static function (array $headers): array {
        \Fiber::suspend();

        return $headers;
    });
    $api = attemptApi($server, hook: $hook, auth: answeringWith($server, 'new', $asked));
    $fibers = [];
    for ($call = 0; $call < 8; $call++) {
        $fibers[$call] = new \Fiber(static fn (): int => getChallengedItem($api)->statusCode);
        $fibers[$call]->start();
    }
    foreach ($fibers as $fiber) {
        $fiber->resume();
        expect($fiber->getReturn())->toBe(200);
    }
    expect($asked)->toHaveCount(1);
    expect($server->hits())->toBe(16);

    /* PHP cannot wait for another fiber, so a call that is refused during a run gets the error, and so
     * does a call that the callback makes with the client it answers for. */
    $busy = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    $host = $busy->url('');
    $authenticator = new BearerAuthenticator($host, 'old');
    $meanwhile = attemptApi($busy, auth: $authenticator);
    $runs = 0;
    $authenticator->setChallengeCallback(static function () use ($host, $meanwhile, &$runs): Authenticator {
        $runs++;
        expect(fn () => getChallengedItem($meanwhile))->toThrow(UnauthorizedException::class);
        \Fiber::suspend();

        return new BearerAuthenticator($host, 'new');
    });
    $first = new \Fiber(static fn (): int => getChallengedItem($meanwhile)->statusCode);
    $first->start();
    expect($first->isSuspended())->toBeTrue();
    expect(fn () => getChallengedItem($meanwhile))->toThrow(UnauthorizedException::class);
    $first->resume();
    expect($first->getReturn())->toBe(200);
    expect($runs)->toBe(1);
    expect(credentialsSentTo($busy, '/items/7'))->toBe(['Bearer old', 'Bearer old', 'Bearer old', 'Bearer new']);
})->group('challenge007');

test('a 403 challenge is answered and a refusal without a challenge is not', function (): void {
    $server = challengingServer('new', 403, [MORE_SCOPE_CHALLENGE]);
    /** @var \ArrayObject<int, string> $asked */
    $asked = new \ArrayObject();
    expect(getChallengedItem(attemptApi($server, auth: answeringWith($server, 'new', $asked)))->statusCode)->toBe(200);
    expect($asked)->toHaveCount(1);

    foreach ([401, 403] as $status) {
        $silent = challengingServer('new', $status, []);
        $api = attemptApi($silent, auth: answeringWith($silent, 'new', $asked));
        expect(fn () => getChallengedItem($api))->toThrow(ClientException::class);
        expect($silent->hits())->toBe(1);
    }
    expect($asked)->toHaveCount(1);
})->group('challenge008');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the callback is asked before a token is renewed and the token is renewed when it gives nothing', function (): void {
    $server = challengingServer('t2', 401, ['Bearer error="invalid_token"'], <<<'PHP'
        global $issued;
        if ($path === '/token') {
            replyJson($socket, 200, '{"access_token":"t' . ++$issued . '"}');
            return;
        }
        PHP);
    $authenticator = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        $server->url(''),
        'id',
        'secret',
        $server->url('/token'),
        []
    );
    /** @var \ArrayObject<int, string> $asked */
    $asked = new \ArrayObject();
    $authenticator->setChallengeCallback(
        static function (AuthenticationChallenge $challenge) use ($server, $asked): ?Authenticator {
            $asked->append($challenge->error . ' ' . count(formsPostedTo($server, '/token')));

            return null;
        }
    );
    $transport = new DefaultApiClient();
    $authenticator->setApiClient($transport);
    $config = new Configuration($server->url(''));

    expect(getChallengedItem(new TestableApi($transport, $config, $authenticator))->statusCode)->toBe(200);
    expect($asked->getArrayCopy())->toBe(['invalid_token 1']);
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer t1', 'Bearer t2']);
})->group('challenge009');

test('a streamed call is answered like a buffered one', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    /** @var \ArrayObject<int, string> $asked */
    $asked = new \ArrayObject();
    $api = attemptApi($server, auth: answeringWith($server, 'new', $asked));

    expect($api->stream('GET', '/items/7')->data?->readAll())->toBe('{"ok":true}');
    expect($asked)->toHaveCount(1);
    expect($server->hits())->toBe(2);
})->group('challenge010');

test('an error of the callback ends the call and reaches the caller', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    $failure = new \DomainException('the user said no');
    $authenticator = new BearerAuthenticator($server->url(''), 'old');
    $authenticator->setChallengeCallback(static function () use ($failure): never {
        throw $failure;
    });
    $api = attemptApi($server, auth: $authenticator);

    try {
        getChallengedItem($api);
        test()->fail('Expected exception not thrown');
    } catch (\DomainException $thrown) {
        expect($thrown)->toBe($failure);
    }
    expect($server->hits())->toBe(1);

    /* A streamed call closes the refused response, which nobody else can. */
    $streaming = new class implements ApiClient, StreamingApiClient {
        public bool $closed = false;

        public function close(): void
        {
        }

        /** @param array<string, string> $headers */
        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            throw new \LogicException('only a streamed call is expected');
        }

        /** @param array<string, string> $headers */
        public function sendStreaming(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            ?int $timeoutMs = null,
            ?int $maxRetries = null,
            ?int $idleTimeoutMs = null,
        ): ByteStream {
            return new ByteStream(
                401,
                new ResponseHeaders(['WWW-Authenticate' => STEP_UP_CHALLENGE]),
                static fn (): ?string => null,
                function (): void {
                    $this->closed = true;
                }
            );
        }
    };
    $streamed = new TestableApi($streaming, new Configuration('http://api.invalid'), $authenticator);
    try {
        $streamed->stream('GET', '/items/7');
        test()->fail('Expected exception not thrown');
    } catch (\DomainException $thrown) {
        expect($thrown)->toBe($failure);
    }
    expect($streaming->closed)->toBeTrue();
})->group('challenge011');

test('the time of the callback does not count against the timeout of the call', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    $host = $server->url('');
    $authenticator = new BearerAuthenticator($host, 'old');
    $authenticator->setChallengeCallback(
        static function (AuthenticationChallenge $challenge, CallInfo $call) use ($host): Authenticator {
            $call->sleeper->sleep(600);

            return new BearerAuthenticator($host, 'new');
        }
    );
    $clock = new FakeClock();
    /** @var \ArrayObject<int, int> $slept */
    $slept = new \ArrayObject();
    $options = TransportOptions::builder()->timeout(30_000)->clock($clock)->sleeper(new FakeSleeper($clock, $slept));

    expect(getChallengedItem(attemptApi($server, $options, auth: $authenticator))->statusCode)->toBe(200);
    expect($slept->getArrayCopy())->toBe([600]);
    expect($server->hits())->toBe(2);
})->group('challenge012');

test('credentials of the callback that a 401 refuses later are dropped for the authenticators own', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE], <<<'PHP'
        $token = $hit > 2 ? 'old' : 'new';
        PHP);
    $host = $server->url('');
    $runs = 0;
    $authenticator = new BearerAuthenticator($host, 'old');
    $authenticator->setChallengeCallback(static function () use ($host, &$runs): ?Authenticator {
        return ++$runs === 1 ? new BearerAuthenticator($host, 'new') : null;
    });
    $api = attemptApi($server, auth: $authenticator);

    getChallengedItem($api);
    expect(fn () => getChallengedItem($api))->toThrow(UnauthorizedException::class);
    expect(getChallengedItem($api)->statusCode)->toBe(200);
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer old', 'Bearer new', 'Bearer new', 'Bearer old']);
})->group('challenge013');

test('the callback works on a credential of a security scheme that is sent together with another', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    $api = new TestableApi(
        new DefaultApiClient(),
        new Configuration($server->url('')),
        null,
        [
            'key' => new ApiKeyAuthenticator($server->url(''), 'X-Api-Key', 'k', ApiKeyLocation::HEADER),
            'token' => answeringWith($server, 'new'),
        ]
    );
    $api->callWithRequirements(['application/json'], [['key', 'token']]);

    expect(sentValues($server, 'Authorization'))->toBe(['Bearer old', 'Bearer new']);
    expect($server->header('X-Api-Key', 1))->toBe('k');
})->group('challenge014');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the client for the authorization server posts one form over the transport without its default headers', function (): void {
    $server = RawServer::serve(<<<'PHP'
        recordBody($socket, $head, $hit);
        match (explode(' ', $head)[1]) {
            '/ok' => replyJson($socket, 200, '{"interval":2,"id":"a"}'),
            '/list' => replyJson($socket, 200, '["secret-token"]'),
            default => replyJson($socket, 503, '{"error":"busy","error_description":"later"}'),
        };
        PHP);
    $authServer = new AuthServerClient(
        new DefaultApiClient(TransportOptions::builder()->defaultHeader('X-Internal', 'secret')->build())
    );

    expect($authServer->postForm($server->url('/ok'), ['scope' => 'a b', 'client_id' => 'c&d']))
        ->toBe(['interval' => 2, 'id' => 'a']);
    expect(explode(' ', $server->heads()[0])[0])->toBe('POST');
    expect($server->body())->toBe('client_id=c%26d&scope=a+b');
    expect($server->header('Content-Type'))->toBe('application/x-www-form-urlencoded');
    expect($server->header('X-Internal'))->toBeNull();

    try {
        $authServer->postForm($server->url('/busy'), []);
        test()->fail('Expected exception not thrown');
    } catch (OAuth2ServerException $busy) {
        expect([$busy->statusCode, $busy->errorCode, $busy->description])->toBe([503, 'busy', 'later']);
    }
    expect($server->hits())->toBe(2);

    try {
        $authServer->postForm($server->url('/list'), []);
        test()->fail('Expected exception not thrown');
    } catch (\PetstoreClient\Errors\OAuth2TokenException $list) {
        expect($list->getMessage())->toBe('The authorization server did not answer with a JSON object');
    }
})->group('challenge015');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the step up recipe of the README signs the user in again for more authentication and more scopes', function (): void {
    $wanted = [
        STEP_UP_CHALLENGE => [['urn:mfa', 300, null]],
        MORE_SCOPE_CHALLENGE => [[null, null, 'items:read items:write']],
        'Bearer error="invalid_token"' => [],
    ];
    foreach ($wanted as $challenge => $expected) {
        $server = challengingServer('stronger', $challenge === MORE_SCOPE_CHALLENGE ? 403 : 401, [$challenge]);
        /** @var \ArrayObject<int, list<string|int|null>> $signIns */
        $signIns = new \ArrayObject();
        $client = createStepUpClient(
            $server->url(''),
            'weak',
            static function (?string $acrValues, ?int $maxAge, ?string $scope) use ($signIns): string {
                $signIns->append([$acrValues, $maxAge, $scope]);

                return 'stronger';
            }
        );
        if ($expected === []) {
            expect(fn () => $client->request('GET', '/items/7'))->toThrow(UnauthorizedException::class);
        } else {
            expect($client->request('GET', '/items/7')->statusCode)->toBe(200);
            expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer weak', 'Bearer stronger']);
        }
        expect($signIns->getArrayCopy())->toBe($expected);
    }
})->group('challenge016');

/**
 * A server that gives the scripted answers to the polls of the CIBA recipe.
 */
function backchannelServer(string ...$pollAnswers): RawServer
{
    return challengingServer('approved', 401, [STEP_UP_CHALLENGE], str_replace(
        'ANSWERS',
        var_export($pollAnswers, true),
        <<<'PHP'
        global $polls;
        if ($path === '/bc-authorize') {
            replyJson($socket, 200, '{"auth_req_id":"req-1","expires_in":120,"interval":2}');
            return;
        }
        if ($path === '/token') {
            $answer = ANSWERS[(int) $polls++];
            if (str_starts_with($answer, 'token:')) {
                replyJson($socket, 200, '{"access_token":"' . substr($answer, 6) . '"}');
            } else {
                replyJson($socket, 400, '{"error":"' . $answer . '"}');
            }
            return;
        }
        PHP
    ));
}

/** @param \ArrayObject<int, int> $slept the waits of the client */
function backchannelClient(RawServer $server, \ArrayObject $slept): Client
{
    $authenticator = new BearerAuthenticator($server->url(''), 'old');
    $authenticator->setChallengeCallback(backchannelSignIn(
        $server->url(''),
        $server->url('/bc-authorize'),
        $server->url('/token'),
        'my-client',
        'my-secret',
        'ada@example.com'
    ));
    $clock = new FakeClock();

    return Client::withAuthenticator(
        $authenticator,
        TransportOptions::builder()->clock($clock)->sleeper(new FakeSleeper($clock, $slept))->build()
    );
}

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the CIBA recipe of the README polls at the pace of the server and sends the call with the new token', function (): void {
    $server = backchannelServer('authorization_pending', 'slow_down', 'token:approved');
    /** @var \ArrayObject<int, int> $slept */
    $slept = new \ArrayObject();
    expect(backchannelClient($server, $slept)->request('GET', '/items/7')->statusCode)->toBe(200);

    expect(formsPostedTo($server, '/bc-authorize'))->toBe([
        'client_id=my-client&client_secret=my-secret&scope=openid&acr_values=urn%3Amfa'
        . '&binding_message=Approve+request&login_hint=ada%40example.com',
    ]);
    $poll = 'grant_type=urn%3Aopenid%3Aparams%3Agrant-type%3Aciba&client_id=my-client'
        . '&client_secret=my-secret&auth_req_id=req-1';
    expect(formsPostedTo($server, '/token'))->toBe([$poll, $poll, $poll]);
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer old', 'Bearer approved']);
    expect($slept->getArrayCopy())->toBe([2, 2, 7]);
})->group('challenge017');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the CIBA recipe of the README leaves the error of the API when the user does not answer in time', function (): void {
    $server = backchannelServer('authorization_pending', 'expired_token', 'access_denied');
    /** @var \ArrayObject<int, int> $slept */
    $slept = new \ArrayObject();
    $client = backchannelClient($server, $slept);
    expect(fn () => $client->request('GET', '/items/7'))->toThrow(UnauthorizedException::class);
    expect(formsPostedTo($server, '/token'))->toHaveCount(2);

    try {
        $client->request('GET', '/items/7');
        test()->fail('Expected exception not thrown');
    } catch (OAuth2ServerException $denied) {
        expect($denied->errorCode)->toBe('access_denied');
    }
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer old', 'Bearer old']);
})->group('challenge018');

test('the string form of a challenge names its scheme and error and nothing else', function (): void {
    [$challenge] = AuthenticationChallenge::parse(STEP_UP_CHALLENGE);

    expect((string) $challenge)
        ->toBe('AuthenticationChallenge(scheme=Bearer, error=insufficient_user_authentication)');
    expect(print_r($challenge, true))->not->toContain('urn:mfa');
})->group('challenge019');

test('a header that the call hook changed stays when the call is sent with new credentials', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    /** @var \ArrayObject<int, string> $asked */
    $asked = new \ArrayObject();
    $hook = new RecordingCallHook(
        edit: static fn (array $headers): array => ['Authorization' => 'Bearer hooked'] + $headers
    );
    $api = attemptApi($server, hook: $hook, auth: answeringWith($server, 'new', $asked));

    expect(fn () => getChallengedItem($api))->toThrow(UnauthorizedException::class);
    expect($asked)->toHaveCount(1);
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer hooked', 'Bearer hooked']);
})->group('challenge020');

test('new credentials that cannot be read leave the error of the API', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE], <<<'PHP'
        if ($path === '/token') {
            replyJson($socket, 400, '{"error":"invalid_client"}');
            return;
        }
        PHP);
    $authenticator = new BearerAuthenticator($server->url(''), 'old');
    $authenticator->setChallengeCallback(
        static fn (): Authenticator => new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
            $server->url(''),
            'id',
            'secret',
            $server->url('/token'),
            []
        )
    );

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => getChallengedItem(attemptApi($server, auth: $authenticator)))->toThrow(UnauthorizedException::class);
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer old']);
    expect(formsPostedTo($server, '/token'))->toHaveCount(1);
})->group('challenge021');

test('new credentials replace the answer that a Digest authenticator sent up front', function (): void {
    $server = challengingServer('new', 401, ['Digest realm="items", nonce="n", qop="auth"'], str_replace(
        'STEP_UP',
        var_export('WWW-Authenticate: ' . STEP_UP_CHALLENGE, true),
        <<<'PHP'
        if (preg_match('/^authorization: digest .*nc=(\d+)/im', $head, $count) === 1) {
            if ($count[1] === '00000002') {
                replyJson($socket, 401, '{}', STEP_UP);
            } else {
                replyJson($socket, 200, '{}');
            }
            return;
        }
        PHP
    ));
    $host = $server->url('');
    $authenticator = new DigestAuthenticator($host, 'ada', 'secret');
    $authenticator->setChallengeCallback(
        static fn (AuthenticationChallenge $challenge): ?Authenticator => $challenge->error === null
            ? null
            : new BearerAuthenticator($host, 'new')
    );
    $api = attemptApi($server, auth: $authenticator);
    getChallengedItem($api);
    getChallengedItem($api);

    $schemes = array_map(
        static fn (?string $sent): ?string => str_starts_with((string) $sent, 'Digest') ? 'Digest' : $sent,
        credentialsSentTo($server, '/items/7')
    );
    expect($schemes)->toBe([null, 'Digest', 'Digest', 'Bearer new']);
})->group('challenge022');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a callback that returns the authenticator itself sends its own credentials with the scopes of the call', function (): void {
    $server = challengingServer('restored', 401, [STEP_UP_CHALLENGE], <<<'PHP'
        if ($path === '/token') {
            replyJson($socket, 200, '{"access_token":"issued"}');
            return;
        }
        PHP);
    $authenticator = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        $server->url(''),
        'id',
        'secret',
        $server->url('/token'),
        ['items:read']
    );
    $scopes = ['items:write'];
    $runs = 0;
    $authenticator->setChallengeCallback(
        static function () use ($authenticator, $scopes, &$runs): Authenticator {
            $runs++;
            $authenticator->restoreToken(new \PetstoreClient\Auth\OAuth\OAuth2Token(
                new \PetstoreClient\SecretString('restored'),
                scopes: $scopes
            ));

            return $authenticator;
        }
    );
    $api = attemptApi($server, auth: $authenticator);
    for ($call = 0; $call < 2; $call++) {
        $api->callOperation('getItem', '/items/{id}', 'GET', '/items/7', auth: $authenticator->withScopes($scopes));
    }

    expect($runs)->toBe(1);
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer issued', 'Bearer restored', 'Bearer restored']);
    expect(formsPostedTo($server, '/token'))->toHaveCount(1);
})->group('challenge023');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('new credentials replace a default header of the same name and remove the header of the old ones', function (): void {
    $step = var_export('WWW-Authenticate: ' . STEP_UP_CHALLENGE, true);
    $server = RawServer::serve(str_replace('STEP_UP', $step, <<<'PHP'
        if (preg_match('/^x-api-key: secret\s/im', $head) === 1) {
            replyJson($socket, 200, '{}');
        } else {
            replyJson($socket, 401, '{}', STEP_UP);
        }
        PHP));
    $host = $server->url('');
    $authenticator = new BearerAuthenticator($host, 'old');
    $authenticator->setChallengeCallback(
        static fn (): Authenticator => new ApiKeyAuthenticator($host, 'X-Api-Key', 'secret', ApiKeyLocation::HEADER)
    );
    $api = attemptApi($server, defaults: ['X-Api-Key' => 'public'], auth: $authenticator);

    expect(getChallengedItem($api)->statusCode)->toBe(200);
    expect(sentValues($server, 'X-Api-Key'))->toBe(['public', 'secret']);
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer old', null]);
})->group('challenge024');

test('the replay takes the headers of new credentials only and a later call their query as well', function (): void {
    $step = var_export('WWW-Authenticate: ' . STEP_UP_CHALLENGE, true);
    $server = RawServer::serve(str_replace('STEP_UP', $step, <<<'PHP'
        if ($hit === 1) {
            replyJson($socket, 401, '{}', STEP_UP);
        } else {
            replyJson($socket, 200, '{}');
        }
        PHP));
    $host = $server->url('');
    $authenticator = new ApiKeyAuthenticator($host, 'key', 'old', ApiKeyLocation::QUERY);
    $authenticator->setChallengeCallback(
        static fn (): Authenticator => new ApiKeyAuthenticator($host, 'key', 'new', ApiKeyLocation::QUERY)
    );
    $api = attemptApi($server, auth: $authenticator);
    getChallengedItem($api);
    getChallengedItem($api);

    expect(array_map($server->query(...), array_keys($server->heads())))
        ->toBe([['key' => 'old'], ['key' => 'old'], ['key' => 'new']]);
})->group('challenge025');

test('a callback that is replaced while it runs gives nothing', function (): void {
    $server = challengingServer('new', 401, [STEP_UP_CHALLENGE]);
    $host = $server->url('');
    $authenticator = new BearerAuthenticator($host, 'old');
    $authenticator->setChallengeCallback(static function () use ($authenticator, $host): Authenticator {
        $authenticator->setChallengeCallback(null);

        return new BearerAuthenticator($host, 'new');
    });
    $api = attemptApi($server, auth: $authenticator);

    expect(fn () => getChallengedItem($api))->toThrow(UnauthorizedException::class);
    expect(credentialsSentTo($server, '/items/7'))->toBe(['Bearer old']);
})->group('challenge026');
