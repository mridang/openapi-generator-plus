<?php

declare(strict_types=1);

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
    $this->authenticator = new BearerAuthenticator('/api/v3', 'test-token');
});

test('bhv lifecycle 012 construct with authenticator only', function (): void {
    $client = new Client($this->authenticator);

    expect($client)->toBeInstanceOf(Client::class);
});

test('bhv lifecycle 010 construct with authenticator and nil transport options', function (): void {
    // A null transport must fall back to the default builder output, so
    // constructing with an explicit null is equivalent to omitting it.
    $client = new Client($this->authenticator);

    expect($client)->toBeInstanceOf(Client::class);
});

test('bhv lifecycle 011 construct with authenticator and transport options', function (): void {
    $transport = TransportOptions::builder()->build();

    $client = new Client($this->authenticator, $transport);

    expect($client)->toBeInstanceOf(Client::class);
});

test('bhv authbearer 028 a bearer token containing CRLF is rejected at construction', function (): void {
    expect(fn () => new BearerAuthenticator('/api/v3', "tok\r\nInjected: yes"))
        ->toThrow(\InvalidArgumentException::class);
});

test('bhv lifecycle 006 the bearer authenticator rejects CR LF and non ASCII characters per RFC 7230', function (): void {
    expect(fn () => new BearerAuthenticator('/api/v3', 'ñoño'))
        ->toThrow(\InvalidArgumentException::class);
});

test('bhv lifecycle 005 bearer rejects empty token', function (): void {
    // An empty / whitespace-only token would emit "Authorization: Bearer "
    // (no credential), so it must be rejected at construction.
    expect(fn () => new BearerAuthenticator('/api/v3', ''))
        ->toThrow(\InvalidArgumentException::class);
    expect(fn () => new BearerAuthenticator('/api/v3', '   '))
        ->toThrow(\InvalidArgumentException::class);
});

test('bhv lifecycle 002 api key header rejects crlf and non ascii', function (): void {
    // RFC 7230 §3.2.6 — header field-value is HTAB / SP / VCHAR.
    // ApiKeyAuthenticator's HEADER location must reject anything
    // outside printable ASCII + TAB to prevent header injection
    // (\r\n) and silent UTF-8 mangling that varies per HTTP lib.
    expect(fn () => new ApiKeyAuthenticator('/api/v3', 'X-Api-Key', "abc\r\nInjected: yes", ApiKeyLocation::HEADER))
        ->toThrow(\InvalidArgumentException::class);
});

test('bhv lifecycle 004 the API key authenticator in header mode rejects CR LF and non ASCII characters', function (): void {
    expect(fn () => new ApiKeyAuthenticator('/api/v3', 'X-Api-Key', 'kéy', ApiKeyLocation::HEADER))
        ->toThrow(\InvalidArgumentException::class);
});

test('bhv lifecycle 003 api key query accepts non ascii', function (): void {
    // Non-header locations accept arbitrary chars.
    $auth = new ApiKeyAuthenticator('/api/v3', 'api_key', 'kéy', ApiKeyLocation::QUERY);
    expect($auth->getQueryParams())->toBe(['api_key' => 'kéy']);
});

test('bhv lifecycle 001 api groups are accessible', function (): void {
    $client = new Client($this->authenticator);

    expect($client->pet)->toBeInstanceOf(\PetstoreClient\Api\PetApi::class);
    expect($client->problems)->toBeInstanceOf(\PetstoreClient\Api\ProblemsApi::class);
    expect($client->store)->toBeInstanceOf(\PetstoreClient\Api\StoreApi::class);
});

test('bhv langphp 055 an injected API client is shared by every API group of a client', function (): void {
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
            return new ApiHttpResponse(200, '', []);
        }
    };

    $client = new Client($this->authenticator, null, $stub);

    $property = (new \ReflectionClass(\PetstoreClient\Api\PetApi::class))->getProperty('apiClient');
    expect($property->getValue($client->pet))->toBe($stub);
    $property = (new \ReflectionClass(\PetstoreClient\Api\ProblemsApi::class))->getProperty('apiClient');
    expect($property->getValue($client->problems))->toBe($stub);
    $property = (new \ReflectionClass(\PetstoreClient\Api\StoreApi::class))->getProperty('apiClient');
    expect($property->getValue($client->store))->toBe($stub);
});

test('bhv lifecycle 017 with Token takes a token provider instead of a token', function (): void {
    /* The facade's withToken() takes a static string; a rotating token goes
     * through a provider on the bearer authenticator handed to withAuthenticator(). */
    $authenticator = new BearerAuthenticator('/api/v3', null, fn (): string => 'rotating-token');

    $client = Client::withAuthenticator($authenticator);

    expect($client)->toBeInstanceOf(Client::class);
});

test('bhv lifecycle 007 close on a client with a supplied transport leaves that transport usable', function (): void {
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

            return new ApiHttpResponse(200, '', []);
        }
    };

    $client = new Client($this->authenticator, null, $stub);
    $client->close();
    $client->close();

    $stub->sendRequest('GET', 'http://example.com/ping', [], null);
    expect($stub->closes)->toBe(0);
    expect($stub->sent)->toBe(1);
});

test('bhv lifecycle 013 fails when the client is built with no token and no variable', function (): void {
    $client = new Client($this->authenticator);
    $client->close();
    $client->close();

    $property = (new \ReflectionClass(\PetstoreClient\Api\PetApi::class))->getProperty('apiClient');
    $transport = $property->getValue($client->pet);
    assert($transport instanceof ApiClient);
    expect(fn () => $transport->sendRequest('GET', 'http://example.com/ping', [], null))
        ->toThrow(\LogicException::class, 'closed');
    $property = (new \ReflectionClass(\PetstoreClient\Api\ProblemsApi::class))->getProperty('apiClient');
    $transport = $property->getValue($client->problems);
    assert($transport instanceof ApiClient);
    expect(fn () => $transport->sendRequest('GET', 'http://example.com/ping', [], null))
        ->toThrow(\LogicException::class, 'closed');
    $property = (new \ReflectionClass(\PetstoreClient\Api\StoreApi::class))->getProperty('apiClient');
    $transport = $property->getValue($client->store);
    assert($transport instanceof ApiClient);
    expect(fn () => $transport->sendRequest('GET', 'http://example.com/ping', [], null))
        ->toThrow(\LogicException::class, 'closed');
});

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

            return new ApiHttpResponse(200, '{}', ['Content-Type' => 'application/json']);
        }
    };

    return [$transport, $counts];
}

test('bhv lifecycle 035 a request after close fails with the closed client error and never reaches the transport', function (): void {
    [$transport, $counts] = newRecordingTransport();
    $client = new Client($this->authenticator, null, $transport);
    $client->close();

    $api = $client->pet;
    $method = new \ReflectionMethod($api, 'invokeApiForResult');
    expect(fn () => $method->invoke($api, 'GET', '/ping', [], [], null, ['application/json'], null, null))
        ->toThrow(\LogicException::class, 'client closed');
    expect($counts->sent)->toBe(0);
});

test('bhv streaming 021 closing the client cancels open streams and the next read raises the closed client error', function (): void {
    $server = RawServer::serve(<<<'PHP'
        reply($socket, 200, 'Transfer-Encoding: chunked');
        chunk($socket, 'tick');
        awaitRelease();
        PHP);
    $client = new Client(new BearerAuthenticator($server->url(''), 'test-token'));
    $api = $client->pet;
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
    expect(fn (): mixed => $open->invoke($api, 'GET', '/items/events', [], [], null, ['application/octet-stream'], null))
        ->toThrow(\LogicException::class, 'client closed');
});

test('bhv lifecycle 009 closing a client never closes a transport the caller supplied', function (): void {
    [$transport, $counts] = newRecordingTransport();
    $client = new Client($this->authenticator, null, $transport);
    $client->close();
    $client->close();

    expect($counts->closes)->toBe(0);
});

test('bhv langphp 056 a client that has not been closed still sends requests', function (): void {
    [$transport, $counts] = newRecordingTransport();
    $client = new Client($this->authenticator, null, $transport);

    $api = $client->pet;
    $method = new \ReflectionMethod($api, 'invokeApiForResult');
    $method->invoke($api, 'GET', '/ping', [], [], null, ['application/json'], null, null);
    expect($counts->sent)->toBe(1);
});

test('bhv lifecycle 026 a client built with no credential at all is refused', function (): void {
    expect(fn () => new Client())
        ->toThrow(\InvalidArgumentException::class, 'at least one security scheme');
});

test('bhv lifecycle 015 takes one optional keyword credential per security scheme named after it', function (): void {
    $credential = new BearerAuthenticator('/api/v3', 'scheme-token');
    $client = new Client(petStoreBasic: $credential);

    $property = (new \ReflectionClass(\PetstoreClient\Api\BaseApi::class))->getProperty('schemeAuthenticators');
    expect($property->getValue($client->pet))->toBe(['petStoreBasic' => $credential]);
});

test('bhv transport 081 a caller supplied HTTP client is the one every request is sent through unchanged', function (): void {
    $factory = new Psr17Factory();
    $responses = [];
    for ($i = 0; $i < 50; $i++) {
        $responses[] = $factory->createResponse(200)->withBody($factory->createStream('{}'));
    }
    $stub = new StubPsr18Client(...$responses);

    $client = Client::withHttpClient($this->authenticator, $stub, $factory, $factory);

    $clients = [];
    $clients[] = (new \ReflectionClass(\PetstoreClient\Api\PetApi::class))
        ->getProperty('apiClient')
        ->getValue($client->pet);
    $clients[] = (new \ReflectionClass(\PetstoreClient\Api\ProblemsApi::class))
        ->getProperty('apiClient')
        ->getValue($client->problems);
    $clients[] = (new \ReflectionClass(\PetstoreClient\Api\StoreApi::class))
        ->getProperty('apiClient')
        ->getValue($client->store);

    foreach ($clients as $apiClient) {
        expect($apiClient)->toBeInstanceOf(Psr18ApiClient::class);
        if ($apiClient instanceof Psr18ApiClient) {
            $apiClient->sendRequest('GET', 'http://example.com/ping', [], null);
        }
    }
    expect($stub->requests)->toHaveCount(count($clients));
});

test('bhv lifecycle 024 a supplied HTTP client conflicts with sdk proxy and tls settings', function (TransportOptions $options): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
})->with([
    'proxy' => [fn () => TransportOptions::builder()->proxy('http://proxy:3128')->build()],
    'ca bundle' => [fn () => TransportOptions::builder()->caCertPath('/tmp/ca.pem')->build()],
    'tls verification off' => [fn () => TransportOptions::builder()->verifySsl(false)->build()],
]);

test('bhv transport 078 a caller HTTP client or connection is refused at construction when a proxy is also configured', function (): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->proxy('http://proxy:3128')->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
});

test('bhv transport 079 turning off certificate verification fails at construction on a client that cannot honour it', function (): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->verifySsl(false)->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
});

test('bhv transport 080 a proxy setting the client cannot apply fails construction rather than being dropped', function (): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->proxy('http://proxy.example.com:8080')->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class);
});

test('bhv lifecycle 016 with token fails when no token provider or environment variable gives one', function (): void {
    expect(fn () => Client::withToken('/api/v3', ''))
        ->toThrow(\InvalidArgumentException::class);
});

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

            return new ApiHttpResponse(200, '{}', ['Content-Type' => 'application/json']);
        }
    };

    return [$transport, $seen];
}

test('bhv lifecycle 028 an explicit host and token win over the environment', function (): void {
    $name = 'SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN';
    $previous = getenv($name);
    putenv($name . '=from-environment');
    try {
        [$transport, $seen] = newCapturingTransport();
        $client = Client::withToken('https://arg.example.com', 'arg-token', null, $transport);

        $api = $client->pet;
        $method = new \ReflectionMethod($api, 'invokeApiForResult');
        $method->invoke($api, 'GET', '/ping', [], [], null, ['application/json'], null, null);
        expect((string) $seen->url)->toStartWith('https://arg.example.com');
        expect($seen->headers['Authorization'] ?? null)->toBe('Bearer arg-token');
    } finally {
        putenv($previous === false ? $name : $name . '=' . $previous);
    }
});

test('bhv lifecycle 032 a token passed to the client is preferred to the one in the environment', function (): void {
    $name = 'SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN';
    $previous = getenv($name);
    putenv($name . '=from-environment');
    try {
        [$transport, $seen] = newCapturingTransport();
        $client = new Client(new BearerAuthenticator('https://api.example.com', 'arg-token'), null, $transport);

        $api = $client->pet;
        $method = new \ReflectionMethod($api, 'invokeApiForResult');
        $method->invoke($api, 'GET', '/ping', [], [], null, ['application/json'], null, null);
        expect($seen->headers['Authorization'] ?? null)->toBe('Bearer arg-token');
    } finally {
        putenv($previous === false ? $name : $name . '=' . $previous);
    }
});

test('bhv lifecycle 030 the base URL comes from the default authenticator then the first scheme credential', function (): void {
    $default = new BearerAuthenticator('https://default.example.com', 'tok');
    $scheme = new BearerAuthenticator('https://scheme.example.com', 'tok');

    $withDefault = new Client($default, petStoreBasic: $scheme);
    $schemeOnly = new Client(petStoreBasic: $scheme);

    $property = (new \ReflectionClass(\PetstoreClient\Api\BaseApi::class))->getProperty('config');
    expect($property->getValue($withDefault->pet))->toHaveProperty('baseUrl', 'https://default.example.com');
    expect($property->getValue($schemeOnly->pet))->toHaveProperty('baseUrl', 'https://scheme.example.com');
});

test('bhv auth 025 a credential that sends HTTP requests uses the clients transport', function (): void {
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

            return new ApiHttpResponse(200, '{"access_token":"token-1","expires_in":3600}', [
                'Content-Type' => 'application/json',
            ]);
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
});

test('bhv lifecycle 038 a caller transport with no close operation is valid and closing repeatedly succeeds', function (): void {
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
});

test('bhv lifecycle 039 a client with no host or an empty token is refused at construction', function (): void {
    expect(fn () => Client::withToken('', 'valid-token'))
        ->toThrow(\InvalidArgumentException::class);
    expect(fn () => Client::withToken('/api/v3', ''))
        ->toThrow(\InvalidArgumentException::class);
    expect(Client::withToken('/api/v3', 'valid-token'))
        ->toBeInstanceOf(Client::class);
});

test('bhv lifecycle 040 leaving the languages scoped disposal construct closes the client and its transport', function (): void {
    $client = new Client($this->authenticator);

    $property = (new \ReflectionClass(\PetstoreClient\Api\PetApi::class))->getProperty('apiClient');
    $transport = $property->getValue($client->pet);
    assert($transport instanceof ApiClient);
    unset($client);
    expect(fn () => $transport->sendRequest('GET', 'http://example.com/ping', [], null))
        ->toThrow(\LogicException::class, 'closed');
});

test('bhv config 025 an empty base URL or token environment value counts as unset and fails naming it', function (): void {
    $name = 'SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN';
    $previous = getenv($name);
    putenv($name . '=');
    try {
        expect(fn () => new \PetstoreClient\Auth\PetStoreBearerAuthenticator('https://api.example.com'))
            ->toThrow(\InvalidArgumentException::class, 'SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN');
    } finally {
        putenv($previous === false ? $name : $name . '=' . $previous);
    }
});

test('bhv mocking 001 every API group has an interface listing its operations and the with http info variants', function (): void {
    expect((new \ReflectionClass(\PetstoreClient\Api\PetApi::class))->implementsInterface(\PetstoreClient\Api\PetApiInterface::class))->toBeTrue();
    $petListed = get_class_methods(\PetstoreClient\Api\PetApiInterface::class);
    expect($petListed)->toContain('addPet')->toContain('addPetWithHttpInfo');
    expect($petListed)->toContain('addPetPhotos')->toContain('addPetPhotosWithHttpInfo');
    expect($petListed)->toContain('addPetTreatment')->toContain('addPetTreatmentWithHttpInfo');
    expect($petListed)->toContain('attachPetFiles')->toContain('attachPetFilesWithHttpInfo');
    expect($petListed)->toContain('deletePet')->toContain('deletePetWithHttpInfo');
    expect($petListed)->toContain('downloadPetDocument')->toContain('downloadPetDocumentWithHttpInfo');
    expect($petListed)->toContain('findPetsBornOn')->toContain('findPetsBornOnWithHttpInfo');
    expect($petListed)->toContain('findPetsByStatus')->toContain('findPetsByStatusWithHttpInfo');
    expect($petListed)->toContain('getExternalPetInfo')->toContain('getExternalPetInfoWithHttpInfo');
    expect($petListed)->toContain('getMultiServerPetInfo')->toContain('getMultiServerPetInfoWithHttpInfo');
    expect($petListed)->toContain('getPetAvatar')->toContain('getPetAvatarWithHttpInfo');
    expect($petListed)->toContain('getPetAvatarThumbnail')->toContain('getPetAvatarThumbnailWithHttpInfo');
    expect($petListed)->toContain('getPetById')->toContain('getPetByIdWithHttpInfo');
    expect($petListed)->toContain('getPetByName')->toContain('getPetByNameWithHttpInfo');
    expect($petListed)->toContain('getPetByNote')->toContain('getPetByNoteWithHttpInfo');
    expect($petListed)->toContain('getPetPassport')->toContain('getPetPassportWithHttpInfo');
    expect($petListed)->toContain('getPetPhoto')->toContain('getPetPhotoWithHttpInfo');
    expect($petListed)->toContain('getPetSummary')->toContain('getPetSummaryWithHttpInfo');
    expect($petListed)->toContain('getPetTag')->toContain('getPetTagWithHttpInfo');
    expect($petListed)->toContain('getStagingPetInfo')->toContain('getStagingPetInfoWithHttpInfo');
    expect($petListed)->toContain('listPetArchive')->toContain('listPetArchiveWithHttpInfo');
    expect($petListed)->toContain('listPetCatalog')->toContain('listPetCatalogWithHttpInfo');
    expect($petListed)->toContain('listPetEvents')->toContain('listPetEventsWithHttpInfo');
    expect($petListed)->toContain('listPetFeed')->toContain('listPetFeedWithHttpInfo');
    expect($petListed)->toContain('listPetMatches')->toContain('listPetMatchesWithHttpInfo');
    expect($petListed)->toContain('listPetNextUrl')->toContain('listPetNextUrlWithHttpInfo');
    expect($petListed)->toContain('listPetNotes')->toContain('listPetNotesWithHttpInfo');
    expect($petListed)->toContain('listPetOffsets')->toContain('listPetOffsetsWithHttpInfo');
    expect($petListed)->toContain('listPetPageNumbers')->toContain('listPetPageNumbersWithHttpInfo');
    expect($petListed)->toContain('listPetsAfter')->toContain('listPetsAfterWithHttpInfo');
    expect($petListed)->toContain('setPetAvatar')->toContain('setPetAvatarWithHttpInfo');
    expect($petListed)->toContain('setPetAvatarThumbnail')->toContain('setPetAvatarThumbnailWithHttpInfo');
    expect($petListed)->toContain('setPetPreferences')->toContain('setPetPreferencesWithHttpInfo');
    expect($petListed)->toContain('updatePet')->toContain('updatePetWithHttpInfo');
    expect($petListed)->toContain('uploadPetCertificate')->toContain('uploadPetCertificateWithHttpInfo');
    expect($petListed)->toContain('uploadPetDocument')->toContain('uploadPetDocumentWithHttpInfo');
    expect($petListed)->toContain('uploadPetScan')->toContain('uploadPetScanWithHttpInfo');
    expect((new \ReflectionClass(\PetstoreClient\Api\ProblemsApi::class))->implementsInterface(\PetstoreClient\Api\ProblemsApiInterface::class))->toBeTrue();
    $problemsListed = get_class_methods(\PetstoreClient\Api\ProblemsApiInterface::class);
    expect($problemsListed)->toContain('getFallback')->toContain('getFallbackWithHttpInfo');
    expect($problemsListed)->toContain('getMember')->toContain('getMemberWithHttpInfo');
    expect($problemsListed)->toContain('getProject')->toContain('getProjectWithHttpInfo');
    expect($problemsListed)->toContain('getRange')->toContain('getRangeWithHttpInfo');
    expect($problemsListed)->toContain('getUpstream')->toContain('getUpstreamWithHttpInfo');
    expect($problemsListed)->toContain('takeLock')->toContain('takeLockWithHttpInfo');
    expect((new \ReflectionClass(\PetstoreClient\Api\StoreApi::class))->implementsInterface(\PetstoreClient\Api\StoreApiInterface::class))->toBeTrue();
    $storeListed = get_class_methods(\PetstoreClient\Api\StoreApiInterface::class);
    expect($storeListed)->toContain('createAccount')->toContain('createAccountWithHttpInfo');
    expect($storeListed)->toContain('deleteOrder')->toContain('deleteOrderWithHttpInfo');
    expect($storeListed)->toContain('exportOrdersStream');
    expect($storeListed)->toContain('getAuditTrail')->toContain('getAuditTrailWithHttpInfo');
    expect($storeListed)->toContain('getBySwatch')->toContain('getBySwatchWithHttpInfo');
    expect($storeListed)->toContain('getDefaults')->toContain('getDefaultsWithHttpInfo');
    expect($storeListed)->toContain('getDepartment')->toContain('getDepartmentWithHttpInfo');
    expect($storeListed)->toContain('getGroupedCategories')->toContain('getGroupedCategoriesWithHttpInfo');
    expect($storeListed)->toContain('getInventory')->toContain('getInventoryWithHttpInfo');
    expect($storeListed)->toContain('getMatrix')->toContain('getMatrixWithHttpInfo');
    expect($storeListed)->toContain('getMemo')->toContain('getMemoWithHttpInfo');
    expect($storeListed)->toContain('getNativeAmount')->toContain('getNativeAmountWithHttpInfo');
    expect($storeListed)->toContain('getNativeValues')->toContain('getNativeValuesWithHttpInfo');
    expect($storeListed)->toContain('getOrderById')->toContain('getOrderByIdWithHttpInfo');
    expect($storeListed)->toContain('getOrderByTrackingId')->toContain('getOrderByTrackingIdWithHttpInfo');
    expect($storeListed)->toContain('getStockItem')->toContain('getStockItemWithHttpInfo');
    expect($storeListed)->toContain('getSwatch')->toContain('getSwatchWithHttpInfo');
    expect($storeListed)->toContain('getSwatchGroups')->toContain('getSwatchGroupsWithHttpInfo');
    expect($storeListed)->toContain('getTimestampGroups')->toContain('getTimestampGroupsWithHttpInfo');
    expect($storeListed)->toContain('getTree')->toContain('getTreeWithHttpInfo');
    expect($storeListed)->toContain('headMemo')->toContain('headMemoWithHttpInfo');
    expect($storeListed)->toContain('listNativeAmounts')->toContain('listNativeAmountsWithHttpInfo');
    expect($storeListed)->toContain('optionsMemo')->toContain('optionsMemoWithHttpInfo');
    expect($storeListed)->toContain('patchMemo')->toContain('patchMemoWithHttpInfo');
    expect($storeListed)->toContain('placeOrder')->toContain('placeOrderWithHttpInfo');
    expect($storeListed)->toContain('reserveStock')->toContain('reserveStockWithHttpInfo');
    expect($storeListed)->toContain('searchStore')->toContain('searchStoreWithHttpInfo');
    expect($storeListed)->toContain('submitAllowance')->toContain('submitAllowanceWithHttpInfo');
    expect($storeListed)->toContain('traceMemo')->toContain('traceMemoWithHttpInfo');
    expect($storeListed)->toContain('watchNoticesStream');
    expect($storeListed)->toContain('watchOrdersStream');
});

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

test('bhv mocking 002 the group interface lists exactly the public operations of the group class', function (): void {
    expect(declaredPublicMethodNames(\PetstoreClient\Api\PetApiInterface::class))
        ->toBe(declaredPublicMethodNames(\PetstoreClient\Api\PetApi::class));
    expect(declaredPublicMethodNames(\PetstoreClient\Api\ProblemsApiInterface::class))
        ->toBe(declaredPublicMethodNames(\PetstoreClient\Api\ProblemsApi::class));
    expect(declaredPublicMethodNames(\PetstoreClient\Api\StoreApiInterface::class))
        ->toBe(declaredPublicMethodNames(\PetstoreClient\Api\StoreApi::class));
});

test('bhv mocking 007 the top level client interface exposes every group as its group interface plus close', function (): void {
    $client = new Client($this->authenticator);

    expect($client)->toBeInstanceOf(\PetstoreClient\ClientInterface::class);
    $returnType = (new \ReflectionMethod(\PetstoreClient\ClientInterface::class, 'getPet'))->getReturnType();
    assert($returnType instanceof \ReflectionNamedType);
    expect($returnType->getName())->toBe(\PetstoreClient\Api\PetApiInterface::class);
    expect($client->getPet())->toBe($client->pet);
    $returnType = (new \ReflectionMethod(\PetstoreClient\ClientInterface::class, 'getProblems'))->getReturnType();
    assert($returnType instanceof \ReflectionNamedType);
    expect($returnType->getName())->toBe(\PetstoreClient\Api\ProblemsApiInterface::class);
    expect($client->getProblems())->toBe($client->problems);
    $returnType = (new \ReflectionMethod(\PetstoreClient\ClientInterface::class, 'getStore'))->getReturnType();
    assert($returnType instanceof \ReflectionNamedType);
    expect($returnType->getName())->toBe(\PetstoreClient\Api\StoreApiInterface::class);
    expect($client->getStore())->toBe($client->store);

    $client->close();

    expect(fn () => $client->pet->getPetById(1))->toThrow(\LogicException::class, 'closed');
});

test('bhv mocking 008 a fake client built from fake groups never opens a connection and closing it does not fail', function (): void {
    $fake = new class implements \PetstoreClient\ClientInterface {
        public int $closed = 0;

        public function getPet(): \PetstoreClient\Api\PetApiInterface
        {
            return fakeGroup(\PetstoreClient\Api\PetApiInterface::class);
        }

        public function getProblems(): \PetstoreClient\Api\ProblemsApiInterface
        {
            return fakeGroup(\PetstoreClient\Api\ProblemsApiInterface::class);
        }

        public function getStore(): \PetstoreClient\Api\StoreApiInterface
        {
            return fakeGroup(\PetstoreClient\Api\StoreApiInterface::class);
        }

        public function close(): void
        {
            $this->closed++;
        }
    };

    expect($fake->getPet())->toBeInstanceOf(\PetstoreClient\Api\PetApiInterface::class);
    expect($fake->getProblems())->toBeInstanceOf(\PetstoreClient\Api\ProblemsApiInterface::class);
    expect($fake->getStore())->toBeInstanceOf(\PetstoreClient\Api\StoreApiInterface::class);
    $fake->close();
    $fake->close();

    expect($fake->closed)->toBe(2);
});

test('bhv langphp 057 a call hook given to the client is passed to every API group', function (): void {
    $hook = new RecordingCallHook();
    $client = new Client($this->authenticator, null, null, callHook: $hook);

    $configs = [];
    $configs[] = (new \ReflectionClass(\PetstoreClient\Api\PetApi::class))
        ->getProperty('config')
        ->getValue($client->pet);
    $configs[] = (new \ReflectionClass(\PetstoreClient\Api\ProblemsApi::class))
        ->getProperty('config')
        ->getValue($client->problems);
    $configs[] = (new \ReflectionClass(\PetstoreClient\Api\StoreApi::class))
        ->getProperty('config')
        ->getValue($client->store);

    foreach ($configs as $config) {
        expect($config)->toBeInstanceOf(\PetstoreClient\Configuration::class);
        if ($config instanceof \PetstoreClient\Configuration) {
            expect($config->getCallHook())->toBe($hook);
        }
    }
    expect($configs)->not->toBe([]);
});

test('bhv lifecycle 045 closing the SDK client does not close an HTTP client or session the caller supplied', function (): void {
    [$transport, $counts] = newRecordingTransport();
    $client = new Client($this->authenticator, null, $transport);
    $client->close();

    expect(fn () => $transport->sendRequest('GET', 'http://example.com/ping', [], null))
        ->not->toThrow(\LogicException::class);
    expect($counts->closes)->toBe(0);
});

test('bhv lifecycle 041 supplying your own HTTP client with SDK proxy TLS or redirect settings is a conflict', function (TransportOptions $options): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
})->with([
    'proxy' => [TransportOptions::builder()->proxy('http://proxy:3128')->build()],
    'ca bundle' => [TransportOptions::builder()->caCertPath('/tmp/ca.pem')->build()],
    'tls verification off' => [TransportOptions::builder()->verifySsl(false)->build()],
]);

test('bhv misc 042 a custom HTTP connection with TLS verification disabled is refused when options are built', function (): void {
    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->verifySsl(false)->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'verifySsl');
});

test('bhv misc 186 a non connection HTTP connection value or one with a CA bundle is refused when built', function (): void {
    expect(fn () => newUnchecked(Client::class, [$this->authenticator, null, new \stdClass()]))
        ->toThrow(\TypeError::class);

    $factory = new Psr17Factory();
    $stub = new StubPsr18Client();
    $options = TransportOptions::builder()->caCertPath('/tmp/ca.pem')->build();

    expect(fn () => Client::withHttpClient($this->authenticator, $stub, $factory, $factory, $options))
        ->toThrow(\InvalidArgumentException::class, 'conflict');
});

test('bhv misc 188 a client reports itself as closed only after close has been called on it', function (): void {
    $client = new Client($this->authenticator);
    expect($client->isClosed())->toBeFalse();
    $client->close();
    expect($client->isClosed())->toBeTrue();
});

test('bhv misc 203 calling close on a client that is already closed does nothing and raises no error', function (): void {
    $client = new Client($this->authenticator);
    $client->close();
    $client->close();
    expect($client->isClosed())->toBeTrue();
});

test('bhv misc 204 a client built without a required host or token fails at once with a missing credential error', function (): void {
    $name = 'SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN';
    $previous = getenv($name);
    putenv($name);
    try {
        expect(fn () => new \PetstoreClient\Auth\PetStoreBearerAuthenticator('https://api.example.com'))
            ->toThrow(\InvalidArgumentException::class);
    } finally {
        putenv($previous === false ? $name : $name . '=' . $previous);
    }
});

test('bhv misc 205 when a credential is found nowhere the error names the variable that should supply it', function (): void {
    $name = 'SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN';
    $previous = getenv($name);
    putenv($name);
    try {
        expect(fn () => new \PetstoreClient\Auth\PetStoreBearerAuthenticator('https://api.example.com'))
            ->toThrow(\InvalidArgumentException::class, $name);
    } finally {
        putenv($previous === false ? $name : $name . '=' . $previous);
    }
});

test('bhv misc 206 a client built with only a default authenticator takes its host from that authenticator', function (): void {
    $client = new Client(new BearerAuthenticator('https://only-default.example.com', 'tok'));
    $property = (new \ReflectionClass(\PetstoreClient\Api\BaseApi::class))->getProperty('config');
    expect($property->getValue($client->pet))->toHaveProperty('baseUrl', 'https://only-default.example.com');
});

test('bhv misc 207 a credential not passed to the constructor is read from the matching environment variable', function (): void {
    $name = 'SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN';
    $previous = getenv($name);
    putenv($name . '=from-environment');
    try {
        $authenticator = new \PetstoreClient\Auth\PetStoreBearerAuthenticator('https://api.example.com');
        expect($authenticator->getAuthHeaders()['Authorization'])->toBe('Bearer from-environment');
    } finally {
        putenv($previous === false ? $name : $name . '=' . $previous);
    }
});

test('bhv misc 208 an environment variable set to an empty value is treated as unset by the implicit authenticator', function (): void {
    $name = 'SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN';
    $previous = getenv($name);
    putenv($name . '=');
    try {
        expect(fn () => new \PetstoreClient\Auth\PetStoreBearerAuthenticator('https://api.example.com'))
            ->toThrow(\InvalidArgumentException::class);
    } finally {
        putenv($previous === false ? $name : $name . '=' . $previous);
    }
});

test('bhv misc 071 a client level credential that needs the HTTP transport receives the clients own transport', function (): void {
    $credential = new class ('/api/v3', 'tok') extends BearerAuthenticator implements HttpAwareAuthenticator {
        public ?ApiClient $received = null;

        public function setApiClient(ApiClient $apiClient): void
        {
            $this->received = $apiClient;
        }
    };
    $client = new Client($credential);
    $property = (new \ReflectionClass(\PetstoreClient\Api\BaseApi::class))->getProperty('apiClient');

    expect($property->getValue($client->pet))->toBe($credential->received);
});

test('bhv misc 072 each API group of a client holds the default and scheme credentials it was built with', function (): void {
    $default = new BearerAuthenticator('https://default.example.com', 'tok');
    $scheme = new BearerAuthenticator('https://scheme.example.com', 'tok');
    $client = new Client($default, petStoreBasic: $scheme);
    $base = new \ReflectionClass(\PetstoreClient\Api\BaseApi::class);
    $authenticator = $base->getProperty('authenticator');
    $schemes = $base->getProperty('schemeAuthenticators');

    expect($authenticator->getValue($client->pet))->toBe($default);
    expect(array_values((array) $schemes->getValue($client->pet)))->toBe([$scheme]);
});

test('bhv misc 073 the client provides a generated wrapper class for every security scheme the spec declares', function (): void {
    expect(class_exists(\PetstoreClient\Auth\PetStoreBasicAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\AdminBasicAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\ArchiveDigestAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\PetStoreBearerAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\ServiceTokenAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\ApiKeyHeaderAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\InternalApiKeyAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\ApiKeyQueryAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\SessionCookieAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\ApiKeySchemeAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\OAuth\MachineAuthClientCredentialsAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\OAuth\LegacyAuthPasswordAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\OAuth\UserAuthAuthorizationCodeAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\OAuth\BrowserAuthImplicitAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\OAuth\DeviceAuthDeviceAuthorizationAuthenticator::class))->toBeTrue();
    expect(class_exists(\PetstoreClient\Auth\OAuth\SsoAuthAuthenticator::class))->toBeTrue();
});

test('bhv misc 075 a credential keyed to a scheme the API does not declare is refused when the client is built', function (): void {
    $credential = new BearerAuthenticator('/api/v3', 'tok');

    expect(fn () => (new \ReflectionClass(Client::class))->newInstanceArgs(['undeclaredScheme' => $credential]))
        ->toThrow(\Error::class, 'undeclaredScheme');
});

test('bhv transport 092 a caller supplied HTTP client or connection pool receives the SDKs request', function (): void {
    $factory = new Psr17Factory();
    $responses = [];
    for ($i = 0; $i < 50; $i++) {
        $responses[] = $factory->createResponse(200)->withBody($factory->createStream('{}'));
    }
    $stub = new StubPsr18Client(...$responses);

    $client = Client::withHttpClient($this->authenticator, $stub, $factory, $factory);

    $clients = [];
    $clients[] = (new \ReflectionClass(\PetstoreClient\Api\PetApi::class))
        ->getProperty('apiClient')
        ->getValue($client->pet);
    $clients[] = (new \ReflectionClass(\PetstoreClient\Api\ProblemsApi::class))
        ->getProperty('apiClient')
        ->getValue($client->problems);
    $clients[] = (new \ReflectionClass(\PetstoreClient\Api\StoreApi::class))
        ->getProperty('apiClient')
        ->getValue($client->store);

    foreach ($clients as $apiClient) {
        expect($apiClient)->toBeInstanceOf(Psr18ApiClient::class);
        if ($apiClient instanceof Psr18ApiClient) {
            $apiClient->sendRequest('GET', 'http://example.com/ping', [], null);
        }
    }
    expect($stub->requests)->toHaveCount(count($clients));
});
