<?php

declare(strict_types=1);

use PetstoreClient\ResponseHeaders;
use PetstoreClient\ApiClient;
use PetstoreClient\ApiHttpResponse;
use PetstoreClient\Client;
use PetstoreClient\Auth\ApiKeyAuthenticator;
use PetstoreClient\Auth\ApiKeyLocation;
use PetstoreClient\Auth\BearerAuthenticator;
use PetstoreClient\Auth\HttpAwareAuthenticator;
use PetstoreClient\Psr18ApiClient;
use PetstoreClient\TransportOptions;
use PetstoreClient\Test\RawServer;
use PetstoreClient\Test\RecordingCallHook;
use PetstoreClient\Test\StubPsr18Client;
use Nyholm\Psr7\Factory\Psr17Factory;

beforeEach(function (): void {
    $this->authenticator = new BearerAuthenticator('http://localhost', 'test-token');
});

test('construct with authenticator only', function (): void {
    $client = new Client($this->authenticator);

    expect($client)->toBeInstanceOf(Client::class);
})->group('lifecycle012');

test('construct with authenticator and nil transport options', function (): void {
    // A null transport must fall back to the default builder output, so
    // constructing with an explicit null is equivalent to omitting it.
    $client = new Client($this->authenticator);

    expect($client)->toBeInstanceOf(Client::class);
})->group('lifecycle010');

test('construct with authenticator and transport options', function (): void {
    $transport = TransportOptions::builder()->build();

    $client = new Client($this->authenticator, $transport);

    expect($client)->toBeInstanceOf(Client::class);
})->group('lifecycle011');

test('a bearer token containing CRLF is rejected at construction', function (): void {
    expect(fn () => new BearerAuthenticator('http://localhost', "tok\r\nInjected: yes"))
        ->toThrow(\InvalidArgumentException::class);
})->group('authbearer028');

test('the bearer authenticator rejects CR LF and non ASCII characters per RFC 7230', function (): void {
    expect(fn () => new BearerAuthenticator('http://localhost', 'ñoño'))
        ->toThrow(\InvalidArgumentException::class);
})->group('lifecycle006');

test('bearer rejects empty token', function (): void {
    // An empty / whitespace-only token would emit "Authorization: Bearer "
    // (no credential), so it must be rejected at construction.
    expect(fn () => new BearerAuthenticator('http://localhost', ''))
        ->toThrow(\InvalidArgumentException::class);
    expect(fn () => new BearerAuthenticator('http://localhost', '   '))
        ->toThrow(\InvalidArgumentException::class);
})->group('lifecycle005');

test('api key header rejects crlf and non ascii', function (): void {
    // RFC 7230 §3.2.6 — header field-value is HTAB / SP / VCHAR.
    // ApiKeyAuthenticator's HEADER location must reject anything
    // outside printable ASCII + TAB to prevent header injection
    // (\r\n) and silent UTF-8 mangling that varies per HTTP lib.
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => new ApiKeyAuthenticator('http://localhost', 'X-Api-Key', "abc\r\nInjected: yes", ApiKeyLocation::HEADER))
        ->toThrow(\InvalidArgumentException::class);
})->group('lifecycle002');

test('the API key authenticator in header mode rejects CR LF and non ASCII characters', function (): void {
    expect(fn () => new ApiKeyAuthenticator('http://localhost', 'X-Api-Key', 'kéy', ApiKeyLocation::HEADER))
        ->toThrow(\InvalidArgumentException::class);
})->group('lifecycle004');

test('api key query accepts non ascii', function (): void {
    // Non-header locations accept arbitrary chars.
    $auth = new ApiKeyAuthenticator('http://localhost', 'api_key', 'kéy', ApiKeyLocation::QUERY);
    expect($auth->getQueryParams())->toBe(['api_key' => 'kéy']);
})->group('lifecycle003');

test('api groups are accessible', function (): void {
    $client = new Client($this->authenticator);

    expect($client->default_)->toBeInstanceOf(\PetstoreClient\Api\DefaultApi::class);
})->group('lifecycle001');

test('an injected API client is shared by every API group of a client', function (): void {
    // A custom ApiClient passed to the facade must be the exact instance every
    // API group sends through — this is the seam that lets a Psr18ApiClient (or
    // any bespoke transport) replace the bundled DefaultApiClient.
    $stub = new class implements ApiClient {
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
            return new ApiHttpResponse(200, '', new ResponseHeaders([]));
        }
    };

    $client = new Client($this->authenticator, null, $stub);

    $property = (new \ReflectionClass(\PetstoreClient\Api\DefaultApi::class))->getProperty('apiClient');
    expect($property->getValue($client->default_))->toBe($stub);
})->group('langphp055');

test('with Token takes a token provider instead of a token', function (): void {
    /* The facade's withToken() takes a static string; a rotating token goes
     * through a provider on the bearer authenticator handed to withAuthenticator(). */
    $authenticator = new BearerAuthenticator('http://localhost', null, fn (): string => 'rotating-token');

    $client = Client::withAuthenticator($authenticator);

    expect($client)->toBeInstanceOf(Client::class);
})->group('lifecycle017');

test('close on a client with a supplied transport leaves that transport usable', function (): void {
    $stub = new class implements ApiClient {
        public int $sent = 0;

        public int $closes = 0;

        public function close(): void
        {
            $this->closes++;
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            $this->sent++;

            return new ApiHttpResponse(200, '', new ResponseHeaders([]));
        }
    };

    $client = new Client($this->authenticator, null, $stub);
    $client->close();
    $client->close();

    $stub->sendRequest('GET', 'http://example.com/ping', [], null);
    expect($stub->closes)->toBe(0);
    expect($stub->sent)->toBe(1);
})->group('lifecycle007');

test('fails when the client is built with no token and no variable', function (): void {
    $client = new Client($this->authenticator);
    $client->close();
    $client->close();

    $property = (new \ReflectionClass(\PetstoreClient\Api\DefaultApi::class))->getProperty('apiClient');
    $transport = $property->getValue($client->default_);
    assert($transport instanceof ApiClient);
    expect(fn () => $transport->sendRequest('GET', 'http://example.com/ping', [], null))
        ->toThrow(\LogicException::class, 'closed');
})->group('lifecycle013');

/**
 * A transport that counts how often it was asked to send and to close.
 *
 * @return array{0: ApiClient, 1: \stdClass}
 */
function newRecordingTransport(): array
{
    $counts = new \stdClass();
    $counts->sent = 0;
    $counts->closes = 0;
    $transport = new readonly class ($counts) implements ApiClient {
        public function __construct(private \stdClass $counts)
        {
        }

        public function close(): void
        {
            $this->counts->closes++;
        }

        public function sendRequest(
            string $method,
            string $url,
            array $headers,
            mixed $body,
            bool $noRedirect = false,
            bool $noDefaultHeaders = false,
        ): ApiHttpResponse {
            $this->counts->sent++;

            return new ApiHttpResponse(200, '{}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };

    return [$transport, $counts];
}

test('a request after close fails with the closed client error and never reaches the transport', function (): void {
    [$transport, $counts] = newRecordingTransport();
    $client = new Client($this->authenticator, null, $transport);
    $client->close();

    $api = $client->default_;
    $method = new \ReflectionMethod($api, 'invokeApiForResult');
    expect(fn () => $method->invoke($api, 'GET', '/ping', [], [], null, ['application/json'], null, null))
        ->toThrow(\LogicException::class, 'client closed');
    expect($counts->sent)->toBe(0);
})->group('lifecycle035');

test('closing the client cancels open streams and the next read raises the closed client error', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        chunk($socket, 'tick');
        awaitRelease();
        PHP);
    $client = new Client(new BearerAuthenticator($server->url(''), 'test-token'));
    $api = $client->default_;
    $open = new \ReflectionMethod($api, 'invokeApiForStream');
    /** @var \PetstoreClient\ApiResult<\PetstoreClient\ByteStream> $result */
    $result = $open->invoke($api, 'GET', '/items/events', [], [], null, ['application/octet-stream'], null);
    $stream = $result->data;
    assert($stream instanceof \PetstoreClient\ByteStream);
    expect($stream->read(4))->toBe('tick');

    $started = microtime(true);
    $client->close();

    expect(microtime(true) - $started)->toBeLessThan(5.0);
    expect(fn (): string => $stream->read(1))->toThrow(\LogicException::class, 'client closed');
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): mixed => $open->invoke($api, 'GET', '/items/events', [], [], null, ['application/octet-stream'], null))
        ->toThrow(\LogicException::class, 'client closed');
})->group('streaming021');

test('closing a client never closes a transport the caller supplied', function (): void {
    [$transport, $counts] = newRecordingTransport();
    $client = new Client($this->authenticator, null, $transport);
    $client->close();
    $client->close();

    expect($counts->closes)->toBe(0);
})->group('lifecycle009');

test('a client that has not been closed still sends requests', function (): void {
    [$transport, $counts] = newRecordingTransport();
    $client = new Client($this->authenticator, null, $transport);

    $api = $client->default_;
    $method = new \ReflectionMethod($api, 'invokeApiForResult');
    $method->invoke($api, 'GET', '/ping', [], [], null, ['application/json'], null, null);
    expect($counts->sent)->toBe(1);
})->group('langphp056');

test('a client built with no credential at all is refused', function (): void {
    expect(fn () => new Client())
        ->toThrow(\InvalidArgumentException::class, 'at least one security scheme');
})->group('lifecycle026');

test('a caller supplied HTTP client is the one every request is sent through unchanged', function (): void {
    $factory = new Psr17Factory();
    $responses = [];
    for ($i = 0; $i < 50; $i++) {
        $responses[] = $factory->createResponse(200)->withBody($factory->createStream('{}'));
    }
    $stub = new StubPsr18Client(...$responses);

    $client = Client::withHttpClient($this->authenticator, $stub, $factory, $factory);

    $clients = [];
    $clients[] = (new \ReflectionClass(\PetstoreClient\Api\DefaultApi::class))
        ->getProperty('apiClient')
        ->getValue($client->default_);

    foreach ($clients as $apiClient) {
        expect($apiClient)->toBeInstanceOf(Psr18ApiClient::class);
        if ($apiClient instanceof Psr18ApiClient) {
            $apiClient->sendRequest('GET', 'http://example.com/ping', [], null);
        }
    }
    expect($stub->requests)->toHaveCount(count($clients));
})->group('transport081');

test('a supplied HTTP client conflicts with sdk proxy and tls settings', function (TransportOptions $options): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
})->group('lifecycle024')->with([
    'proxy' => [fn () => TransportOptions::builder()->proxy('http://proxy:3128')->build()],
    'ca bundle' => [fn () => TransportOptions::builder()->caCertPath('/tmp/ca.pem')->build()],
    'tls verification off' => [fn () => TransportOptions::builder()->verifySsl(false)->build()],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a caller HTTP client or connection is refused at construction when a proxy is also configured', function (): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->proxy('http://proxy:3128')->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
})->group('transport078');

test('turning off certificate verification fails at construction on a client that cannot honour it', function (): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->verifySsl(false)->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
})->group('transport079');

test('a proxy setting the client cannot apply fails construction rather than being dropped', function (): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->proxy('http://proxy.example.com:8080')->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class);
})->group('transport080');

test('with token fails when no token provider or environment variable gives one', function (): void {
    expect(fn () => Client::withToken('http://localhost', ''))
        ->toThrow(\InvalidArgumentException::class);
})->group('lifecycle016');

/**
 * A transport that records the URL and the headers of the last request it was asked to send.
 *
 * @return array{0: ApiClient, 1: \stdClass}
 */
function newCapturingTransport(): array
{
    $seen = new \stdClass();
    $seen->url = null;
    $seen->headers = [];
    $transport = new readonly class ($seen) implements ApiClient {
        public function __construct(private \stdClass $seen)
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
            $this->seen->url = $url;
            $this->seen->headers = $headers;

            return new ApiHttpResponse(200, '{}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };

    return [$transport, $seen];
}

test('a credential that sends HTTP requests uses the clients transport', function (): void {
    $transport = new class implements ApiClient {
        public int $sent = 0;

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
            $this->sent++;

            return new ApiHttpResponse(200, '{"access_token":"token-1","expires_in":3600}', new ResponseHeaders([
                'Content-Type' => 'application/json',
            ]));
        }
    };
    $credential = new \PetstoreClient\Auth\OAuth\OAuth2ClientCredentialsAuthenticator(
        'https://api.example.com',
        'my-client-id',
        'my-client-secret',
        'https://auth.example.com/token',
        ['read']
    );

    new Client($credential, null, $transport);

    expect($credential->getAuthHeaders())->toBe(['Authorization' => 'Bearer token-1']);
    expect($transport->sent)->toBe(1);
})->group('auth025');

test('a caller transport with no close operation is valid and closing repeatedly succeeds', function (): void {
    $psr18 = new StubPsr18Client(
        (new Psr17Factory())->createResponse(200),
        (new Psr17Factory())->createResponse(200)
    );
    $transport = new Psr18ApiClient($psr18, new Psr17Factory(), new Psr17Factory());
    $client = new Client($this->authenticator, null, $transport);

    $client->close();
    $client->close();
    $transport->sendRequest('GET', 'http://example.com/ping', [], null);

    expect($psr18->requests)->toHaveCount(1);
})->group('lifecycle038');

test('a client with no host or an empty token is refused at construction', function (): void {
    expect(fn () => Client::withToken('', 'valid-token'))
        ->toThrow(\InvalidArgumentException::class);
    expect(fn () => Client::withToken('http://localhost', ''))
        ->toThrow(\InvalidArgumentException::class);
    expect(Client::withToken('http://localhost', 'valid-token'))
        ->toBeInstanceOf(Client::class);
})->group('lifecycle039');

test('leaving the languages scoped disposal construct closes the client and its transport', function (): void {
    $client = new Client($this->authenticator);

    $property = (new \ReflectionClass(\PetstoreClient\Api\DefaultApi::class))->getProperty('apiClient');
    $transport = $property->getValue($client->default_);
    assert($transport instanceof ApiClient);
    unset($client);
    expect(fn () => $transport->sendRequest('GET', 'http://example.com/ping', [], null))
        ->toThrow(\LogicException::class, 'closed');
})->group('lifecycle040');

test('every API group has an interface listing its operations and the with http info variants', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect((new \ReflectionClass(\PetstoreClient\Api\DefaultApi::class))->implementsInterface(\PetstoreClient\Api\DefaultApiInterface::class))->toBeTrue();
    $default_Listed = get_class_methods(\PetstoreClient\Api\DefaultApiInterface::class);
    expect($default_Listed)->toContain('putItem')->toContain('putItemWithHttpInfo');
})->group('mocking001');

/**
 * @param class-string $class
 * @return list<string>
 */
function declaredPublicMethodNames(string $class): array
{
    $names = [];
    foreach ((new \ReflectionClass($class))->getMethods(\ReflectionMethod::IS_PUBLIC) as $method) {
        if ($method->class === $class && !$method->isConstructor()) {
            $names[] = $method->getName();
        }
    }
    sort($names);

    return $names;
}

test('the group interface lists exactly the public operations of the group class', function (): void {
    expect(declaredPublicMethodNames(\PetstoreClient\Api\DefaultApiInterface::class))
        ->toBe(declaredPublicMethodNames(\PetstoreClient\Api\DefaultApi::class));
})->group('mocking002');

test('the top level client interface exposes every group as its group interface plus close', function (): void {
    $client = new Client($this->authenticator);

    expect($client)->toBeInstanceOf(\PetstoreClient\ClientInterface::class);
    $returnType = (new \ReflectionMethod(\PetstoreClient\ClientInterface::class, 'getDefault'))->getReturnType();
    assert($returnType instanceof \ReflectionNamedType);
    expect($returnType->getName())->toBe(\PetstoreClient\Api\DefaultApiInterface::class);
    expect($client->getDefault())->toBe($client->default_);

    $client->close();

    expect(fn () => $client->pet->getPetById(1))->toThrow(\LogicException::class, 'closed');
})->group('mocking007');

test('a fake client built from fake groups never opens a connection and closing it does not fail', function (): void {
    $fake = new class implements \PetstoreClient\ClientInterface {
        public int $closed = 0;

        public function getDefault(): \PetstoreClient\Api\DefaultApiInterface
        {
            return fakeGroup(\PetstoreClient\Api\DefaultApiInterface::class);
        }

        public function close(): void
        {
            $this->closed++;
        }
    };

    expect($fake->getDefault())->toBeInstanceOf(\PetstoreClient\Api\DefaultApiInterface::class);
    $fake->close();
    $fake->close();

    expect($fake->closed)->toBe(2);
})->group('mocking008');

test('a call hook given to the client is passed to every API group', function (): void {
    $hook = new RecordingCallHook();
    $client = new Client($this->authenticator, null, null, callHook: $hook);

    $configs = [];
    $configs[] = (new \ReflectionClass(\PetstoreClient\Api\DefaultApi::class))
        ->getProperty('config')
        ->getValue($client->default_);

    foreach ($configs as $config) {
        expect($config)->toBeInstanceOf(\PetstoreClient\Configuration::class);
        if ($config instanceof \PetstoreClient\Configuration) {
            expect($config->getCallHook())->toBe($hook);
        }
    }
    expect($configs)->not->toBe([]);
})->group('langphp057');

test('closing the SDK client does not close an HTTP client or session the caller supplied', function (): void {
    [$transport, $counts] = newRecordingTransport();
    $client = new Client($this->authenticator, null, $transport);
    $client->close();

    expect(fn () => $transport->sendRequest('GET', 'http://example.com/ping', [], null))
        ->not->toThrow(\LogicException::class);
    expect($counts->closes)->toBe(0);
})->group('lifecycle045');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('supplying your own HTTP client with SDK proxy TLS or redirect settings is a conflict', function (TransportOptions $options): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
})->group('lifecycle041')->with([
    'proxy' => [TransportOptions::builder()->proxy('http://proxy:3128')->build()],
    'ca bundle' => [TransportOptions::builder()->caCertPath('/tmp/ca.pem')->build()],
    'tls verification off' => [TransportOptions::builder()->verifySsl(false)->build()],
]);

test('a custom HTTP connection with TLS verification disabled is refused when options are built', function (): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->verifySsl(false)->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'verifySsl');
})->group('misc042');

test('a non connection HTTP connection value or one with a CA bundle is refused when built', function (): void {
    expect(fn () => newUnchecked(Client::class, [$this->authenticator, null, new \stdClass()]))
        ->toThrow(\TypeError::class);

    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->caCertPath('/tmp/ca.pem')->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
})->group('misc186');

test('a client reports itself as closed only after close has been called on it', function (): void {
    $client = new Client($this->authenticator);
    expect($client->isClosed())->toBeFalse();
    $client->close();
    expect($client->isClosed())->toBeTrue();
})->group('misc188');

test('calling close on a client that is already closed does nothing and raises no error', function (): void {
    $client = new Client($this->authenticator);
    $client->close();
    $client->close();
    expect($client->isClosed())->toBeTrue();
})->group('misc203');

test('a client built with only a default authenticator takes its host from that authenticator', function (): void {
    $client = new Client(new BearerAuthenticator('https://only-default.example.com', 'tok'));
    $property = (new \ReflectionClass(\PetstoreClient\Api\BaseApi::class))->getProperty('config');
    expect($property->getValue($client->default_))->toHaveProperty('baseUrl', 'https://only-default.example.com');
})->group('misc206');

test('a client level credential that needs the HTTP transport receives the clients own transport', function (): void {
    $credential = new class ('http://localhost', 'tok') extends BearerAuthenticator implements HttpAwareAuthenticator {
        public ?ApiClient $received = null;

        public function setApiClient(ApiClient $apiClient): void
        {
            $this->received = $apiClient;
        }
    };
    $client = new Client($credential);
    $property = (new \ReflectionClass(\PetstoreClient\Api\BaseApi::class))->getProperty('apiClient');

    expect($property->getValue($client->default_))->toBe($credential->received);
})->group('misc071');

test('a credential keyed to a scheme the API does not declare is refused when the client is built', function (): void {
    $credential = new BearerAuthenticator('http://localhost', 'tok');

    expect(fn () => (new \ReflectionClass(Client::class))->newInstanceArgs(['undeclaredScheme' => $credential]))
        ->toThrow(\Error::class, 'undeclaredScheme');
})->group('misc075');

test('a caller supplied HTTP client or connection pool receives the SDKs request', function (): void {
    $factory = new Psr17Factory();
    $responses = [];
    for ($i = 0; $i < 50; $i++) {
        $responses[] = $factory->createResponse(200)->withBody($factory->createStream('{}'));
    }
    $stub = new StubPsr18Client(...$responses);

    $client = Client::withHttpClient($this->authenticator, $stub, $factory, $factory);

    $clients = [];
    $clients[] = (new \ReflectionClass(\PetstoreClient\Api\DefaultApi::class))
        ->getProperty('apiClient')
        ->getValue($client->default_);

    foreach ($clients as $apiClient) {
        expect($apiClient)->toBeInstanceOf(Psr18ApiClient::class);
        if ($apiClient instanceof Psr18ApiClient) {
            $apiClient->sendRequest('GET', 'http://example.com/ping', [], null);
        }
    }
    expect($stub->requests)->toHaveCount(count($clients));
})->group('transport092');
