# Swagger Petstore - OpenAPI 3.0 SDK

Auto-generated PHP SDK client for the Swagger Petstore - OpenAPI 3.0 API.

## API information

Pets, owners and orders for integration tests

- **Contact:** Petstore API support
- **Contact email:** support@example.com
- **Contact URL:** https://example.com/support
- **License:** Apache 2.0 (https://spdx.org/licenses/Apache-2.0.html)
- **Terms of service:** https://example.com/terms

## Requirements

- PHP 8.3 or newer
- Composer 2.x
- PHP extensions: `ext-curl`, `ext-json`, `ext-mbstring`, `ext-zlib`
- Optional: PECL `ext-ds` (auto-replaces the `php-ds/php-ds` userland
  `\Ds\Vector` / `\Ds\Set` / `\Ds\Map` classes with their native C
  implementations for ~5–10x throughput on container-heavy payloads)

## Installation

```bash
composer require openapi/petstoreclient
```

## Usage

```php statements
use PetstoreClient\Client;

$host = getenv('SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL') ?: throw new \RuntimeException('SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL is not set');
$token = getenv('SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN') ?: throw new \RuntimeException('SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN is not set');
$client = Client::withToken($host, $token);
try {
    $result = $client->documents->searchDocuments();
    print_r($result);
} finally {
    $client->close();
}
```

Errors derive from `OpenAPIException`; `NetworkException` and `NetworkTimeoutException` mean no HTTP response arrived, and `TooManyRequestsException` is HTTP 429. See [SKILLS.md](SKILLS.md) for authentication, servers and error handling.

### Raw responses

Every operation has a `...WithHttpInfo` variant returning an `ApiResult` with the public properties `statusCode`, `data`, `rawBody` and `headers`, a `ResponseHeaders` whose names are lower-cased. It is the way to read a response header: `$result->headers->getFirstHeader('x-revision')` returns the first line of the header, or `null` when it is absent, and `$result->headers->getHeader('set-cookie')` returns every `Set-Cookie` line in order. An operation whose success response declares headers also has a `<Operation>ResponseHeaders` class in `Api\Options`; `<Operation>ResponseHeaders::from($result->headers)` reads them in their declared types. A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type, where the status is the code (404), `Client` for 4XX, `Server` for 5XX or `Default`, read the same way from the error's response headers.

### Timeouts

`TransportOptions::builder()->timeout(5000)` sets one end-to-end budget in milliseconds for the whole call: the connection, every redirect, every retry and the response body. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms, and `null` waits indefinitely.

`TransportOptions::builder()->maxResponseBytes(n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Automatic retries

A request that fails with a transient error is retried by the SDK. `TransportOptions::builder()->maxRetries()` sets how many times (default 2, so up to three attempts); `maxRetries(0)` disables retrying.

```php statements
use PetstoreClient\TransportOptions;

$transport = TransportOptions::builder()->maxRetries(4)->build();
```

A request is retried after a network error that happened before a response arrived, and after a 408, 409, 429 or 5xx response (not 501). The wait starts at 0.5 s, doubles up to 8 s and is shortened by up to 25% at random; a `Retry-After` header (seconds or an HTTP date, at most 60 s) replaces it. A `Retry-After-Ms` header (milliseconds, at most 60 seconds) is read before it, and an `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. Retries never extend the request timeout: when the next wait would outlast what is left of it, the last failure is reported. A single-use `BodySource`, or a multipart body with a single-use file part, is never retried, and every retry is a new request with freshly built authentication headers.

`shouldRetry` in the per-call options decides for one call. It is given the failed attempt (a `RetryInfo`) and whether the SDK would send it again, and its answer replaces that decision: `false` stops, `true` retries a status or a dropped connection the SDK would not retry. It is asked only while a retry is still possible, so `maxRetries`, the timeout and a single-use body keep their limits, and it is not asked after a timeout or for a 401, which the credential renewal answers. An error it throws ends the call. An operation whose document turns retries off (`x-fern-retries` with `disabled: true`) is sent once, whatever the options say.

`TransportOptions::builder()->clock($clock)` injects the clock the SDK reads time from: a PSR-20 `ClockInterface` (by default `null`, which uses `SystemClock`) that supplies the time for token expiry, `Retry-After` dates and call deadlines. A test passes a clock whose time it controls. `TransportOptions::builder()->jitter(false)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Idempotency key

Name an idempotency header in the transport options and the SDK adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call and every retry sends the same value. A key you send yourself, in the default or the per-call headers, is kept and repeated the same way.

```php statements
use PetstoreClient\TransportOptions;

$transport = TransportOptions::builder()->idempotencyHeader('Idempotency-Key')->build();
```

### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again unless a challenge callback gives new credentials, and a call that carries its own `Authorization` header is never sent again.

### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `setTokenListener` hands you after every grant and refresh, and give it to `restoreToken` before the first call. `setTokenParams` adds parameters such as `audience` to every token request. `revokeToken` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out.

### Step-up authentication

An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks the user to sign in again, with a stronger method or more recently (RFC 9470), and `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the description of the call and a client for the authorization server. When it returns an authenticator, the SDK sends the call once more with those credentials and keeps them for later calls. When it returns nothing, the caller gets the error of the API.

```php file
use PetstoreClient\Auth\AuthenticationChallenge;
use PetstoreClient\Auth\Authenticator;
use PetstoreClient\Auth\BearerAuthenticator;
use PetstoreClient\Client;

/**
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
```

Calls that meet the same challenge at the same time wait for one run of the callback and share its answer, and the time it takes does not count against the timeout of the call. An error it raises reaches the caller. A call is sent again once at most, and never when its body can be sent only once or when it carries its own `Authorization` header. When the API later refuses the new credentials with 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not use the client it answers for.

### Client-initiated backchannel authentication (CIBA)

With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback is enough to build one. The callback below asks the authorization server to contact the user, then polls the token endpoint at the pace the server sets and returns the new token. Set it on the authenticator as in the section above. The client it is given posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test can replace the wait.

```php file
use PetstoreClient\Auth\AuthenticationChallenge;
use PetstoreClient\Auth\Authenticator;
use PetstoreClient\Auth\AuthServerClient;
use PetstoreClient\Auth\BearerAuthenticator;
use PetstoreClient\CallInfo;
use PetstoreClient\Errors\OAuth2ServerException;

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
```

### Request id

The SDK sends no request id by default. `TransportOptions::builder()->injectRequestId(true)` adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

### Cancellation

Every operation's options object takes a `cancellationToken` (a `CancellationToken`, with `cancel()` and `isCancelled()`). A client-level token goes in `TransportOptions::builder()->cancellationToken($token)` and is linked with the per-call one; either one cancels the call. A cancelled call raises `CancelledException` (message `The call was cancelled`), never `NetworkTimeoutException`, and it is not an `OpenAPIException`, so a catch of SDK errors never swallows it. A call whose token is already cancelled is refused before any request is sent, a token request included. With the bundled Symfony transport a request in flight is aborted (the token is checked while the client waits and reads, at least about once a second), which also ends a stream at its next read, for as long as its body is open, or a paged iteration; with a PSR-18 client the token is checked before each request is sent, with a custom `ApiClient` when the call starts, and a request already handed to either runs to its end. An authenticator receives the token of the call it authenticates as the argument of `getAuthHeaders()`. PHP runs one call at a time, so a token is cancelled from a signal handler or from code that runs during the call (an authenticator, a hook, a fiber).

```php file
use PetstoreClient\Client;
use PetstoreClient\CancellationToken;
use PetstoreClient\Errors\CancelledException;
use PetstoreClient\Api\Options\SearchDocumentsOptions;

function searchDocumentsCancelled(Client $client): bool
{
    $token = new CancellationToken();
    $token->cancel();
    try {
        $client->documents->searchDocuments(new SearchDocumentsOptions(cancellationToken: $token));
    } catch (CancelledException) {
        return false;
    }

    return true;
}
```

### Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns a `ByteStream` instead of the whole body in memory, so a large download never has to fit in memory. The call returns as soon as the response headers arrive, and the body is read as you consume it. A `ByteStream` has the status code, the lower-cased headers and an idempotent `close()` that aborts the connection instead of draining it, so close it when you stop early (try/finally). `readAll()` reads the rest into memory and leaves the stream closed.

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\DownloadPetDocumentOptions;

function saveTo(Client $client, int $petId, int $documentId, ?DownloadPetDocumentOptions $options, string $target): void
{
    $stream = $client->pet->downloadPetDocument($petId, $documentId, $options);
    try {
        $file = new \SplFileObject($target, 'wb');
        echo $stream->statusCode . "\n";
        while (!$stream->eof()) {
            $file->fwrite($stream->read(8192));
        }
    } finally {
        $stream->close();
    }
}
```

The call `timeout` covers the wait for the response headers and stops there. `idleTimeout` (in `TransportOptions`, default 60 seconds, `0` or `null` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. Retries, redirects, token refresh and the error contract apply up to the headers exactly as for a buffered call; a request is never retried after the first body byte, and a non-2xx status raises the usual typed error with its body read up to 64 KiB and never returns a stream. A connection reset, or a body that ends before its declared `Content-Length`, raises `StreamException`, a `NetworkException` with status 0. `client.close()` cancels the streams that are still open, and their next read raises the closed-client error. A custom transport that does not implement `sendStreaming` (the `StreamingApiClient` interface) fails a stream call with `BadMethodCallException` naming it, and its buffered calls keep working.

An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of buffering the bytes, so a large upload never has to fit in memory. A `BodySource` is replayable, made with `BodySource::of($bytes)`, `BodySource::ofFile($path)` or `BodySource::fromFactory($factory)` (a factory that opens a fresh stream each time), or single use, made with `BodySource::once($stream)`. The body is sent as it is read: a known length (bytes, a file, or a length you pass) goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is read again for a retry after a 5xx, a 429 or a network error and for a 307 or 308 redirect. A single-use body is never retried, so the original error is raised unchanged, and a 307 or 308 is refused with `Refusing to replay a streamed request body`; it is never buffered to make a replay possible. The SDK never closes a stream you pass to `BodySource::once` and closes the streams it opens itself from a file or a factory. A 401 that refreshes the token follows the same rule, and an event stream request with a single-use body is never reconnected. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered method. It has a `<operation>Stream` method that takes the operation's parameters, its options object and a trailing `StreamOptions`, and returns a `\Generator` of the schema type or an `SseStream<T>` of `ServerSentEvent<T>` (`id`, `event`, `data`, `retry` and the raw `data` text; `T` is the schema of the `data`, or a string). Iterate it, and close it when you stop early (leave the `foreach`; an `SseStream` also has `close()`, and a stream that is dropped releases its connection). A JSON Lines line or JSON sequence record that does not decode or is `null`, and a line or event longer than `maxEventBytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\ExportOrderLinesOptions;

function readFeed(Client $client, ?ExportOrderLinesOptions $options): void
{
    foreach ($client->store->exportOrderLinesStream($options) as $item) {
        print_r($item);
    }
}
```

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\FollowOrdersOptions;

function followEvents(Client $client, ?FollowOrdersOptions $options): void
{
    $feed = $client->store->followOrdersStream($options);
    try {
        foreach ($feed as $event) {
            echo $event->raw . "\n";
        }
    } finally {
        $feed->close();
    }
}
```

An event stream reconnects when the connection ends, fails or stays silent for the idle timeout: it asks again with fresh headers and `Last-Event-ID`, waits the server's `retry` value or `reconnectDelay` (1 second, doubling to 30 seconds with jitter), and raises the last failure after `maxReconnects` failures in a row without an event (5; 0 for a request with a body; `-1` is unlimited). It never reconnects after a 204, a status other than 408, 429 and 5xx, a response that is not `text/event-stream`, a cancellation or `client.close()`. An event named `error` raises `ApiException` with the response status and the data as its body, and a comment line such as a heartbeat counts as activity for the idle timeout. The generator option `sseTerminator` names a data value (such as `[DONE]`) that ends the stream and is not delivered. `StreamOptions` also takes `idleTimeout` and `lastEventId`.

### Pagination

An operation that returns a list one page at a time has a `<operation>Pages` method next to its plain method. It takes the same parameters in the same order and returns a `Paginator<T, C>`, where `T` is the item type and `C` is the type of the cursor parameter. The method sends no request: the first request goes out when you first read an item or a page, and each next request goes out only when you ask for more, so stopping early sends nothing further and leaves nothing to close. Iterate the paginator for the items, call `items()` for the same items as a generator, or call `pages()` for `Page<T, C>` values with `items`, `nextCursor` and `result`, the same `ApiResult` that the `WithHttpInfo` variant returns, so the status and headers stay reachable. Iterating again starts again from the starting position.

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\ListPetCatalogOptions;

function listEverything(Client $client, ?ListPetCatalogOptions $options): void
{
    $list = $client->pet->listPetCatalogPages($options);
    foreach ($list as $item) {
        print_r($item);
    }
    foreach ($list->pages() as $page) {
        echo count($page->items) . ' items, status ' . $page->result->statusCode . "\n";
    }
}
```

The cursor you pass to the method is the starting position, and the next cursor of a page resumes the list: pass it as the starting cursor of a new call. The page size and every other parameter, option and header are repeated unchanged on each page request, and each page is an ordinary call with its own retries, timeout, redirects, authentication and redaction. An error on a later page is raised from the read that needed it, after the items of the earlier pages were delivered, and ends the iteration; the SDK never skips a page. A list ends when the next cursor is absent, `null` or empty, and an empty page with a next cursor continues. A page that returns the cursor that was just sent raises `PaginationException`, a direct child of `OpenAPIException`, after its items were delivered, instead of looping. There is no total limit and no collect-all: stop the loop when you have enough.

How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list that is followed by a `Link` header (`rel="next"`, RFC 8288) takes the next URL from the header of each response. A next URL that leaves the scheme, host or port of the client is refused with `PaginationException` and nothing, no credentials either, is sent to it; such a method has no starting cursor, so it cannot resume.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

By default the SDK sends requests through `DefaultApiClient`, which is backed by
the Symfony HTTP client and needs no configuration. To drive the SDK with your
own framework-managed HTTP stack instead — Guzzle, Symfony's PSR-18 adapter,
Laravel's client, or a test double — wrap any [PSR-18](https://www.php-fig.org/psr/psr-18/)
`ClientInterface` in `Psr18ApiClient` and pass it to the client facade:

```php file
use PetstoreClient\Client;
use PetstoreClient\Psr18ApiClient;
use Psr\Http\Client\ClientInterface;
use Psr\Http\Message\RequestFactoryInterface;
use Psr\Http\Message\StreamFactoryInterface;

/* $httpClient is any PSR-18 client; $psr17 is any PSR-17 request/stream factory. */
function clientWithHttpClient(
    ClientInterface $httpClient,
    RequestFactoryInterface&StreamFactoryInterface $psr17,
    string $token
): Client {
    $apiClient = new Psr18ApiClient($httpClient, $psr17, $psr17);

    return Client::withToken('https://api.example.com', $token, null, $apiClient);
}
```

The facade also offers a shortcut that builds the adapter for you:
`Client::withHttpClient($authenticator, $httpClient, $psr17, $psr17, $transportOptions)`.
The SDK never closes or manages your client; you own its lifecycle. Setting a
proxy, a CA bundle or `verifySsl(false)` on `TransportOptions` together with a
supplied client is rejected with an `InvalidArgumentException`, because those
settings belong on your client.

Redirect handling, response decompression, charset decoding, and User-Agent /
X-Request-ID injection are applied uniformly regardless of the transport, so the
injected client gets the same behaviour as the bundled one. Two consequences
follow from PSR-18 being a deliberately minimal, send-only contract:

- **Disable redirects on your client.** The SDK runs its own security-aware
  redirect loop (cross-origin header stripping, HTTPS→HTTP body-replay refusal).
  A transport that also auto-follows would double-follow and defeat those
  protections — e.g. configure Guzzle with `['allow_redirects' => false]`.
- **Transport settings live on your client.** PSR-18 carries no transport
  configuration, so `TransportOptions`' TLS-verification, custom-CA, proxy, and
  timeout settings are not applied to an injected client; configure those when
  you build it. The options still honoured are the request-data ones: default
  headers, User-Agent, and X-Request-ID.

### Testing your code

Every API group has an interface (`AdoptionsApiInterface`) and the client has one (`ClientInterface`), so a test can replace the SDK with a hand-written fake: no mocking library, no network.

```php file
use PetstoreClient\Api\AdoptionsApiInterface;
use PetstoreClient\ClientInterface;

// Code under test takes the group interface, never the generated class.
function useGroup(AdoptionsApiInterface $api): void
{
}

// A fake is any class that implements the interface; this one is generated once for every
// group and records each call it receives.
/**
 * @template T of object
 * @param class-string<T> $interface
 * @return T
 */
function fake(string $interface): object
{
    $methods = '';
    foreach ((new \ReflectionClass($interface))->getMethods() as $method) {
        $params = [];
        foreach ($method->getParameters() as $param) {
            $default = $param->isDefaultValueAvailable() ? ' = ' . var_export($param->getDefaultValue(), true) : '';
            $params[] = ($param->getType() === null ? '' : $param->getType() . ' ') . '$' . $param->getName() . $default;
        }
        $returnType = $method->hasReturnType() ? ': ' . $method->getReturnType() : '';
        $stub = (string) $method->getReturnType() === 'void' ? '$this->calls[] = __FUNCTION__;' : 'throw new \\LogicException();';
        $methods .= 'public function ' . $method->getName() . '(' . implode(', ', $params) . ')' . $returnType . ' { ' . $stub . ' }';
    }

    return eval('return new class implements \\' . ltrim($interface, '\\') . ' { public array $calls = []; ' . $methods . ' };');
}

useGroup(fake(AdoptionsApiInterface::class));
```

A new operation in the API adds a method to the interface, so a fake that implements the whole interface stops compiling after you regenerate; generate the fake from the interface as above, or extend a base fake, so only the operation you fake is written.

### Per-call options

Every operation takes an options object as its last argument, even one with no query, header, form or cookie parameter and no security scheme (`$api->operation()` with no argument still works). It accepts these fields for that one call: `timeout` (milliseconds, positive), `headers` (a name to value map that wins over a configured header of the same name), `maxRetries` (0 or more), `rawQuery`, `rawBody`, `cancellationToken`, `omitHeaders` and `requestUrl` (see Request controls), and `shouldRetry`. They replace the transport settings for that call only. `rawQuery` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent.

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\SearchDocumentsOptions;

function searchDocumentsWithinTwoSeconds(Client $client): void
{
    $client->documents->searchDocuments(new SearchDocumentsOptions(timeout: 2000, headers: ['X-Tenant' => 'acme'], maxRetries: 0));
}
```

`timeout`, `maxRetries` and `shouldRetry` need the bundled transport or a subclass of `AbstractApiClient`; a transport you wrote yourself against `ApiClient` sends the headers and ignores those three.

### Undocumented fields and endpoints

Send a field the document does not declare with `rawBody` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `credentialOrigins` allows other origins for one call.

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\SearchDocumentsOptions;

function searchDocumentsWithAnExtraField(Client $client): void
{
    $client->documents->searchDocuments(new SearchDocumentsOptions(rawBody: ['experimental' => true]));
}
```

```php file
use PetstoreClient\Client;
use PetstoreClient\RequestOptions;

function sendUndocumentedRequest(Client $client): mixed
{
    $result = $client->request('POST', '/preview/items', ['dryRun' => true], null, ['name' => 'sample'], new RequestOptions(timeout: 2000));

    return $result->data;
}
```

### Request controls

- **Leave out a default header.** `omitHeaders: ['X-Team']` in the per-call options sends one call as if neither the configuration nor the transport options held a default header of that name, in any case. A header you set on the call itself, and the credential, are still sent.
- **Call a URL the server returned.** `requestUrl: $url` in the per-call options runs an operation against an absolute `http` or `https` URL, such as a saved link or a delta link, and still returns its typed result. The URL takes the place of the base URL, the path and the documented query, so the path and query arguments of that call are not sent. The credential is sent only to the origin (scheme, host and port) of the base URL; your default headers are sent wherever the call goes. On a `...Pages` method the URL is the first page.
- **Build a request without sending it.** Every operation has an `...AsRequest` variant that returns a `BuiltRequest` with `method`, `url`, `headers` and `body`, for a batch or a sender of your own. It holds the credential, so do not log its headers. Nothing is sent, and the call hook is not called.
- **Read any response as a stream.** Every operation that returns a decoded body has a `...WithStreamingResponse` variant that returns a `ByteStream` as soon as the headers arrive, with the body unread and undecoded. Close it when you are done.
- **Name an uploaded file.** `BodySource::ofFile('scan.pdf')->withFilename('invoice.pdf')->withContentType('application/pdf')` sets the filename and the media type of a multipart file part. Without them the part is sent under the name of its field.
- **Number the attempts.** `TransportOptions::builder()->attemptHeader('X-Attempt-Number')` sends the number of the attempt on every send, `1` for the first, so a server can tell a retry from a first attempt. It is off by default.
- **Compress request bodies.** `TransportOptions::builder()->compressRequests(true)` sends JSON, form and text bodies gzipped. Streamed and multipart bodies are sent as they are, and a body that a server refuses with 415 is sent once more uncompressed. It is off by default.

### Hooks and telemetry

One optional hook runs around every operation call. It can edit the request headers before the send and observe the status or the error afterwards, and it does nothing when none is set. It runs once per call, however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport.

```php file
use PetstoreClient\CallHook;
use PetstoreClient\CallInfo;
use PetstoreClient\CallObserver;
use PetstoreClient\CallOutcome;
use PetstoreClient\Client;

final class TimingHook implements CallHook
{
    public function start(CallInfo $info, array &$headers): CallObserver
    {
        $headers['X-Caller'] = 'billing';

        return new class ($info) implements CallObserver {
            public function __construct(private CallInfo $info)
            {
            }

            public function finish(CallOutcome $outcome): void
            {
                $seconds = $outcome->duration->s + $outcome->duration->f;
                printf("%s %d %.1f ms\n", $this->info->operationId, $outcome->statusCode, $seconds * 1000);
            }
        };
    }
}

$client = Client::withToken('https://api.example.com', 'your-token', callHook: new TimingHook());
```

`start($info, $headers)` runs after the headers are final (defaults, operation headers, per-call headers, authentication, cookies and the propagated trace context), so it can read and replace any of them; reuse the spelling a header already has. A header it sets is on every send of the call. `$info` carries `operationId` (as written in the spec), `method`, `urlTemplate`, `url` (without query string and fragment), `serverAddress` and `clock` (the clock the client was built with). It returns the observer to call when the call ends, or `null`. `finish($outcome)` runs exactly once on every way the call can end, with `statusCode` (`0` when no response arrived), the lower-cased response `headers` (`null` when no response arrived), the `error` the caller receives (`null` on success) and `duration` (the time from the start of the call to its end, on the client's clock). An error thrown by `start` reaches the caller unchanged, nothing is sent and `finish` is not called; an error thrown by `finish` is swallowed. The hook never changes the result or the error of the call. Combine several hooks with `CallHookChain::chain($first, $second)`: they start in the order given and finish in the reverse order. `start` and `finish` run inline and must not block.

`OpenTelemetryCallHook` is the hook that records one span, one request count and one duration histogram per call with the OpenTelemetry API. The histogram records the `duration` of the call's outcome, measured on the client's clock, so the hook has no clock of its own. Add `open-telemetry/api` to your `composer.json` (the SDK itself does not need it) and configure the OpenTelemetry SDK in your application, then pass `OpenTelemetryCallHook::create()` for the global providers or `OpenTelemetryCallHook::create($tracerProvider, $meterProvider)` for your own. A PHP process runs one request at a time, so a metric only reaches a backend when your application flushes its meter provider.

```php statements
use PetstoreClient\Client;
use PetstoreClient\OpenTelemetryCallHook;

$client = Client::withToken('https://api.example.com', 'your-token', callHook: OpenTelemetryCallHook::create());
```

The span is named with the operation id, has kind client and carries `http.request.method`, `url.template`, `server.address`, `http.response.status_code` (only when a response arrived) and `error.type` (only on failure: the status code for a status of 400 or more, otherwise `timeout`, `network_error`, `serialization_error`, `cancelled` or `_OTHER`). The counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`) carry the same attributes; the histogram's own count equals the request count. The instrumentation scope is the published package name and the SDK version. The hook writes `traceparent` itself, so it names the client span as its parent. No attribute carries a query string, a header value or a credential.

#### Retry notifications

The observer a hook returns can also take a retry notification. It is called before each wait with the number of the attempt that failed, the wait, the status code (0 when no response arrived) and the error. The number of attempts of a call is one more than the number of notifications.

```php file
use PetstoreClient\CallHook;
use PetstoreClient\CallInfo;
use PetstoreClient\CallOutcome;
use PetstoreClient\RetryInfo;
use PetstoreClient\RetryObserver;

final class RetryLoggingHook implements CallHook
{
    public function start(CallInfo $info, array &$headers): RetryObserver
    {
        return new class () implements RetryObserver {
            public function retry(RetryInfo $info): void
            {
                $seconds = $info->delay->s + $info->delay->f;
                printf("attempt %d failed with %d, next in %.1f s\n", $info->attempt, $info->statusCode, $seconds);
            }

            public function finish(CallOutcome $outcome): void
            {
            }
        };
    }
}
```

### Operation metadata

Every operation carries what the specification says about it: the operation id, the HTTP method, the path template, the tags, the summary, the deprecated flag, the security requirements (the schemes and scopes of each alternative) and the vendor extensions (`x-...`), each value as JSON text.

- **Call hook.** The call information that a hook is told holds these values: `operationId`, `method`, `urlTemplate`, `tags`, `summary`, `deprecated`, `security` and `extensions`.
- **Documentation.** The documentation comment of every operation method shows its tags, deprecation, security and extensions.
- **Annotation.** Every operation method carries `#[OperationDetails]` with the same values, readable with reflection.

To refuse the calls of operations with a tag such as `unsafe`, add a hook that throws when the call starts. Nothing is sent, and the caller receives the error.

```php file
use PetstoreClient\CallHook;
use PetstoreClient\CallInfo;
use PetstoreClient\CallObserver;
use PetstoreClient\Client;

final class RefuseUnsafe implements CallHook
{
    public function start(CallInfo $info, array &$headers): ?CallObserver
    {
        if (in_array('unsafe', $info->tags, true)) {
            throw new \RuntimeException($info->operationId . ' is tagged unsafe');
        }

        return null;
    }
}

$client = Client::withToken('https://api.example.com', 'your-token', callHook: new RefuseUnsafe());
```

To read the annotation:

```php statements
use PetstoreClient\Client;
use PetstoreClient\OperationDetails;

$client = Client::withToken('https://api.example.com', 'your-token');
foreach ((new \ReflectionObject($client->documents))->getMethods() as $method) {
    foreach ($method->getAttributes(OperationDetails::class) as $attribute) {
        $operation = $attribute->newInstance()->operation;
        echo $operation->operationId, ' ', implode(',', $operation->tags), PHP_EOL;
    }
}
```

### Operations and OAuth scopes

Each operation is listed with the OAuth scopes its security requirement declares. An operation whose accepted schemes name no scope lists none, and sends the scopes the authenticator is configured with.

`REFERENCE.md` has an example of every operation.

| Operation | Method and path | OAuth scopes |
| --- | --- | --- |
| `createAdoption` | `POST /adoptions` | `adoptions:write` of `adoptionAuth` |
| `findPetsByStatus` | `GET /pet/findByStatus` | none |
| `getAdoption` | `GET /adoptions/{adoptionId}` | `adoptions:read` of `adoptionClientAuth` |
| `uploadAdoptionContract` | `PUT /adoptions/{adoptionId}/contract` | none |
| `searchDocuments` | `GET /search/documents` | none |
| `pingHealth` | `GET /health/ping` | none |
| `probeHealth` | `GET /health/probe/{probe}` | none |
| `acknowledgeNotice` | `POST /notices/acknowledgement` | none |
| `attachNoticeImage` | `PUT /notices/attachment` | none |
| `addPet` | `POST /pet` | none |
| `addPetLabel` | `POST /pet/{petId}/label` | none |
| `addPetLabelForm` | `POST /pet/{petId}/label` | none |
| `addPetPhotos` | `POST /pet/{petId}/photos` | none |
| `addPetTreatment` | `POST /pet/{petId}/treatment` | none |
| `appendPetNote` | `POST /pet/{petId}/notes/append` | none |
| `attachPetFiles` | `POST /pet/{petId}/attachments` | none |
| `attachPetImage` | `POST /pet/{petId}/images` | none |
| `createAdoption` | `POST /adoptions` | `adoptions:write` of `adoptionAuth` |
| `deletePet` | `DELETE /pet/{petId}` | `pets:write` of `machineAuth` |
| `downloadPetDocument` | `GET /pet/{petId}/documents/{documentId}` | none |
| `findPetsBornOn` | `GET /pet/born-on/{bornOn}` | none |
| `findPetsByStatus` | `GET /pet/findByStatus` | none |
| `getExternalPetInfo` | `GET /pet/{petId}/external` | none |
| `getMultiServerPetInfo` | `GET /pet/{petId}/multi` | none |
| `getPetAvatar` | `GET /pet/{petId}/avatar` | none |
| `getPetAvatarThumbnail` | `GET /pet/{petId}/avatar/thumbnail` | none |
| `getPetById` | `GET /pet/{petId}` | none |
| `getPetByName` | `GET /pet/byName/{name}` | none |
| `getPetByNote` | `GET /pet/byNote` | none |
| `getPetPassport` | `GET /pet/{petId}/passport` | none |
| `getPetPhoto` | `GET /pet/{petId}/photos/{photoId}` | none |
| `getPetPhotoJpeg` | `GET /pet/{petId}/photos/{photoId}` | none |
| `getPetPhotoPng` | `GET /pet/{petId}/photos/{photoId}` | none |
| `getPetSummary` | `GET /pet/{petId}/summary/{asOf}` | none |
| `getPetTag` | `GET /pet/{petId}/tag/{tagName}` | none |
| `getStagingPetInfo` | `GET /pet/{petId}/staging` | none |
| `listPetArchive` | `GET /pet/archive` | none |
| `listPetCatalog` | `GET /pet/catalog` | none |
| `listPetEvents` | `GET /pet/events` | none |
| `listPetFeed` | `GET /pet/feed` | none |
| `listPetMatches` | `GET /pet/matches` | none |
| `listPetNextUrl` | `GET /pet/next` | none |
| `listPetNotes` | `GET /pet/notes` | none |
| `listPetOffsets` | `GET /pet/offsets` | none |
| `listPetPageNumbers` | `GET /pet/pages` | none |
| `listPetsAfter` | `GET /pet/after` | none |
| `postNote` | `POST /notes` | none |
| `postNoteXml` | `POST /notes` | none |
| `readPetAsMachine` | `GET /pet/{petId}/machine-read` | `pets:read` of `machineAuth` |
| `recordPetCatalogEntry` | `POST /pet/{petId}/catalog-entries` | none |
| `registerPetWebhook` | `POST /pet/{petId}/webhooks` | none |
| `schedulePetReminder` | `POST /pet/{petId}/reminder` | none |
| `searchPetsByOwner` | `GET /pet/search` | none |
| `setPetAvatar` | `PUT /pet/{petId}/avatar` | none |
| `setPetAvatarJpeg` | `PUT /pet/{petId}/avatar` | none |
| `setPetAvatarPng` | `PUT /pet/{petId}/avatar` | none |
| `setPetAvatarThumbnail` | `PUT /pet/{petId}/avatar/thumbnail` | none |
| `setPetPreferences` | `POST /pet/{petId}/preferences` | none |
| `updatePet` | `PUT /pet/{petId}` | none |
| `updatePetProfile` | `PATCH /pet/{petId}/profile` | none |
| `uploadPetCertificate` | `POST /pet/{petId}/certificate` | none |
| `uploadPetDocument` | `POST /pet/{petId}/documents` | none |
| `uploadPetDocumentOctet` | `POST /pet/{petId}/documents` | none |
| `uploadPetScan` | `PUT /pet/{petId}/scan` | none |
| `getFallback` | `GET /fallbacks/{fallbackId}` | none |
| `getMember` | `GET /members/{memberId}` | none |
| `getProject` | `GET /projects/{projectId}` | none |
| `getRange` | `GET /ranges/{rangeId}` | none |
| `getUpstream` | `GET /upstreams/{upstreamId}` | none |
| `takeLock` | `PUT /locks/{lockId}` | none |
| `auditShelves` | `GET /store/shelf-audit` | none |
| `auditr153` | `GET /store/tickets/audits` | none |
| `countShelves` | `GET /store/shelf-count` | none |
| `createAccount` | `POST /store/account` | none |
| `deleteOrder` | `DELETE /store/order/{orderId}` | none |
| `exportOrderLines` | `GET /store/orders/lines` | none |
| `exportOrderParts` | `GET /store/orders/parts` | none |
| `exportOrders` | `GET /store/orders/export` | none |
| `exportOrdersSequence` | `GET /store/orders/sequence` | none |
| `exportShelves` | `GET /store/shelf-export` | none |
| `followOrders` | `GET /store/orders/feed` | none |
| `followOrders` | `GET /store/orders/feed` | none |
| `getAuditTrail` | `GET /store/audit` | none |
| `getBySwatch` | `GET /store/by-swatch/{pathSwatch}` | none |
| `getDefaults` | `GET /store/defaults` | none |
| `getDepartment` | `GET /store/department` | none |
| `getGroupedCategories` | `GET /store/grouped-categories` | none |
| `getInventory` | `GET /store/inventory` | none |
| `getLedgerEntry` | `GET /store/ledgers/{accountId}/{path}` | none |
| `getMatrix` | `GET /store/matrix` | none |
| `getMemo` | `GET /store/memos/{memoId}` | none |
| `getNativeAmount` | `GET /store/native-values/amount` | none |
| `getNativeValues` | `GET /store/native-values` | none |
| `getOrderById` | `GET /store/order/{orderId}` | none |
| `getOrderByTrackingId` | `GET /store/order/by-tracking/{trackingId}` | none |
| `getStockItem` | `GET /store/stock-item` | none |
| `getSwatch` | `GET /store/swatch` | none |
| `getSwatchGroups` | `GET /store/swatch-groups` | none |
| `getTimestampGroups` | `GET /store/timestamp-groups` | none |
| `getTree` | `GET /store/tree` | none |
| `getWorkspace` | `GET /store/workspaces/{quote}` | none |
| `headMemo` | `HEAD /store/memos/{memoId}/revisions` | none |
| `listNativeAmounts` | `GET /store/native-values/amounts` | none |
| `lookupAccount` | `GET /store/account/lookup` | none |
| `optionsMemo` | `OPTIONS /store/memos/{memoId}/revisions` | none |
| `patchMemo` | `PATCH /store/memos/{memoId}/revisions` | none |
| `placeOrder` | `POST /store/order` | none |
| `planShelves` | `POST /store/shelf-plan` | none |
| `reserveStock` | `POST /store/reservation` | none |
| `searchStore` | `GET /store/search` | none |
| `submitAllowance` | `POST /store/allowance` | none |
| `submitTicket` | `POST /store/tickets` | none |
| `submitTicket_0` | `POST /store/tickets/resubmissions` | none |
| `ticketsSettings` | `GET /store/tickets/settings/{ticketCode}` | none |
| `traceMemo` | `TRACE /store/memos/{memoId}/revisions` | none |
| `watchNotices` | `GET /store/notices` | none |
| `watchOrderEnvelopes` | `GET /store/orders/envelopes` | none |
| `watchOrders` | `GET /store/orders/events` | none |
| `getCurrentTask` | `GET /tasks/current` | none |

### Security schemes

- `petStoreBearer`: A bearer token from the sign-in flow, sent in the Authorization header. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes */ early, and one that holds """ triple quotes.

### Credentials

The authenticator of a basic, bearer, API key, OAuth 2 or OpenID Connect security scheme takes its credentials as arguments, or reads each one from an environment variable when you pass `null`. Every variable is named `SWAGGER_PETSTORE_OPEN_API_3_0_` followed by the field (`TOKEN`, `USERNAME`, `PASSWORD`, `API_KEY`, `CLIENT_ID`, `CLIENT_SECRET`, `REDIRECT_URI`); when two schemes have a field of the same name, the scheme id sits between the two so that no scheme reads another's secret. Set the prefix with the `envVarPrefix` generator option.

- `PetStoreBasicAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME` for `username`.
- `PetStoreBasicAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD` for `password`.
- `AdminBasicAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME` for `username`.
- `AdminBasicAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD` for `password`.
- `ArchiveDigestAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME` for `username`.
- `ArchiveDigestAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD` for `password`.
- `PetStoreBearerAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN` for `token`.
- `ServiceTokenAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN` for `token`.
- `ApiKeyHeaderAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY` for `apiKey`.
- `InternalApiKeyAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY` for `apiKey`.
- `ApiKeyQueryAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY` for `apiKey`.
- `SessionCookieAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY` for `apiKey`.
- `ApiKeySchemeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY` for `apiKey`.
- `MachineAuthClientCredentialsAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID` for `clientId`.
- `MachineAuthClientCredentialsAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET` for `clientSecret`.
- `LegacyAuthPasswordAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID` for `clientId`.
- `LegacyAuthPasswordAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET` for `clientSecret`.
- `LegacyAuthPasswordAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME` for `username`.
- `LegacyAuthPasswordAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD` for `password`.
- `UserAuthAuthorizationCodeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID` for `clientId`.
- `UserAuthAuthorizationCodeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET` for `clientSecret`.
- `UserAuthAuthorizationCodeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI` for `redirectUri`.
- `BrowserAuthImplicitAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID` for `clientId`.
- `DeviceAuthDeviceAuthorizationAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID` for `clientId`.
- `AdoptionAuthAuthorizationCodeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID` for `clientId`.
- `AdoptionAuthAuthorizationCodeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET` for `clientSecret`.
- `AdoptionAuthAuthorizationCodeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI` for `redirectUri`.
- `PkceAuthAuthorizationCodeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID` for `clientId`.
- `PkceAuthAuthorizationCodeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET` for `clientSecret`.
- `PkceAuthAuthorizationCodeAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI` for `redirectUri`.
- `AdoptionClientAuthClientCredentialsAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID` for `clientId`.
- `AdoptionClientAuthClientCredentialsAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET` for `clientSecret`.
- `SsoAuthAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID` for `clientId`.
- `SsoAuthAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET` for `clientSecret`.
- `SsoAuthAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI` for `redirectUri`.
- `PartnerAuthClientCredentialsAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID` for `clientId`.
- `PartnerAuthClientCredentialsAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET` for `clientSecret`.

An argument always wins over the environment, an empty variable counts as unset, and the variable is read once, when the authenticator is built. A credential that is neither passed nor in the environment throws `InvalidArgumentException` at that point, so a missing credential never waits for the first request. Pass a `\Closure` token provider (`new BearerAuthenticator($host, null, fn (): string => $vault->token())`) to supply a rotating credential; it is called for every request. The base classes `BearerAuthenticator`, `BasicAuthenticator`, `ApiKeyAuthenticator`, the OAuth 2 authenticators and `OpenIdConnectAuthenticator` read no variable: only the generated authenticator of a scheme knows its name.

The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call requestDeviceAuthorization() to get the user code and verification URI to show to the user, then pollForToken() to wait for the approval.

HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.

### Credentials per security scheme

The client takes one optional credential per security scheme, named after the scheme (`new Client(petStoreBasic: $credential)`): `petStoreBasic`, `adminBasic`, `archiveDigest`, `petStoreBearer`, `serviceToken`, `apiKeyHeader`, `internalApiKey`, `apiKeyQuery`, `sessionCookie`, `apiKey`, `machineAuth`, `legacyAuth`, `userAuth`, `browserAuth`, `deviceAuth`, `adoptionAuth`, `pkceAuth`, `adoptionClientAuth`, `ssoAuth`, `partnerAuth`. Each operation uses the scheme its security requirement names (the first alternative whose schemes are all configured; the schemes of one alternative are sent together) and sends no credential of another scheme. An operation has no per-call authenticator. The authenticator given first (`Client::withToken()`) is used for a secured operation only when no scheme credential is configured.

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `\InvalidArgumentException` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you.

### Errors

An `ApiException` and each of its subclasses carries the request that failed: `getRequestMethod()` and `getRequestPath()` (the path without its query string, so a secret in a query parameter never reaches a log). The string form prints them as `Request: GET /items/7` after the status code.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

### Operations with several success responses

When an operation declares several 2xx responses with different schemas, it returns a union, and the body is decoded as the schema of the status code the server answered with, never by guessing from its shape. `isVariant()` tells which schema it holds and `asVariant()` reads it.

### Models

Models are immutable: every property is `readonly`, and each has a `withX()` method that returns a changed copy (`$model->withName('example')`), leaving the original as it was. A model with `additionalProperties` also has `withAdditionalProperties()`. A `oneOf` or `anyOf` wrapper has `fromX()`, `isX()` and `asX()` for each variant (`Result::fromVariant($variant)`, `$union->asVariant()`), where `asX()` returns `null` for another variant. An operation with several 2xx responses of different schemas returns such a wrapper, decoded by the status code that arrived, never by trial.

### Closing the client

`$client->close()` closes the client, and closing it twice does nothing more. The client is marked closed at once, so a call that starts afterwards fails with `\LogicException`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes a PSR-18 client you supplied.

### Response compression

The SDK sends `Accept-Encoding` for the encodings it can decode and decompresses the body before it reaches you: `gzip` and `deflate` always, `br` with `ext-brotli` and `zstd` with `ext-zstd`. A response in an encoding whose extension is missing fails with a clear error instead of returning compressed bytes.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `TransportOptions::builder()->contentDecoder('zstd', fn (string $encoded): string => zstd_uncompress($encoded))`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Logging

The SDK logs nothing unless you add the logging hook: `Client::withToken($host, $token, callHook: new LoggingCallHook($logger))`. It writes to the PSR-3 logger you hand it: add `psr/log` (`composer require psr/log`).

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warning record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `$outcome->requestBodySize`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `CallHookChain::chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect your PSR-3 logger to OpenTelemetry in your application.

### Configuration and transport options

`Configuration` holds what belongs to the API (the base URL and the default headers) and `TransportOptions` holds how bytes travel (proxy, TLS, timeout, retries and redirects). They stay two objects on purpose: one transport can serve several APIs, and one API can be reached through different transports.

### Default query parameters

`new Client(..., defaultQueryParams: $map)` (or `Configuration::builder()->defaultQueryParams($map)`) sets query parameters once for every request, for example a tenant or an API version. A value is a string, a number, a boolean or a list of them, and a parameter the call sends itself under the same name wins. Like a default header it goes to every URL the client calls, and never to the OAuth2 token endpoint or the OpenID Connect discovery document.

### Versioning

The version of this package is `2.4.1`. It is the version the generator was given and is not derived from the API document, so raise it when you generate from a changed document. The package follows semantic versioning: the clients, the options, the models and the errors are its public API. The oldest supported runtime is under Requirements, and it moves up when that release reaches its end of life.

## Development

The package has a `Makefile` with a target for each step below.

### Build

```bash
composer install
```

### Test

```bash
vendor/bin/pest
```

### Format and lint

The generated project ships with a complete formatter, linter, static
analyser, and Rector configuration. Run any of them via Composer's
`vendor/bin`:

```bash
# Formatter — PHP-CS-Fixer (@PSR12 ruleset)
vendor/bin/php-cs-fixer fix

# Linter — PHP_CodeSniffer (PSR-12)
vendor/bin/phpcs

# Static analyser — PHPStan at level 9 (max)
vendor/bin/phpstan analyse

# Automated upgrades — Rector (UP_TO_PHP_83 + DEAD_CODE + CODE_QUALITY + EARLY_RETURN + TYPE_DECLARATION)
vendor/bin/rector
```

### Dependency audit

```bash
composer audit
```

Fails when a locked dependency has a known vulnerability.

### Package

- Name: `openapi/petstoreclient`
- Namespace: `PetstoreClient`
- Version: `2.4.1`
- License: Apache-2.0

## Platform notes

**URI formats are strings.** A property or parameter of `format: uri` is a PHP `string`: the native URI type needs PHP 8.5 and the SDK supports PHP 8.3.

**Enum string form.** A generated enum is a PHP enum, which cannot be interpolated into a string. Read the wire value of a string or integer enum with `->value` (`$case->value`), and of a number or boolean enum with `->value()`. Use `::tryFrom($value)` to map a wire value back to a case.

## Caveats

### Decimal precision

Symfony's serializer (used internally for JSON deserialization)
downgrades `format: int64` values through PHP `float` before assigning
them to model fields. On 64-bit PHP this means values larger than
2^53 silently lose precision — the same IEEE-754 ceiling that bites
JavaScript and Dart. Snowflake / Twitter / Discord-style IDs above
9 007 199 254 740 991 are rounded.

`format: decimal` fields are `Brick\Math\BigDecimal` from
`brick/math`, an exact decimal. The digits of a decimal are read from
the JSON text itself, never through a PHP `float`, so
`12.345678901234567890123` keeps every digit, and the decimal is
written back with the same digits in plain notation, never with an
exponent. A `type: number` decimal travels as a bare JSON number and a
`type: string` decimal as a JSON string; a string decimal is read only
from a JSON string. `BigDecimal` keeps the scale it was written with,
so `12.50` is written back as `12.50`, and two decimals compare equal
by value (`1.5` equals `1.50`).

A bare `type: number` with no format is still a PHP `float`, so
`0.1 + 0.2` is `0.30000000000000004` there. Do not do arithmetic on
prices, balances, or other money-typed fields that the spec types as a
plain number or as `format: float` or `double`; type them as
`format: decimal` instead.

### Optional and nullable

A property that is optional and a property that is nullable are both `null`, so a missing key and an explicit `null` read the same once decoded, and neither is written back. A property that is required and nullable must be present when decoding and is always written, as `null` when it has no value. A required nullable query parameter is kept the same way: when its value is `null` the key is still sent, with an empty value (`?key=`).

A JSON `PATCH` body keeps an absent key, a null and a value apart, so a partial update can leave a property as it is or clear it. A property that is optional and nullable is left out of such a body until it is set, and a null one is written as `null`. No schema default is sent for the caller. Such a property is a constructor argument: `PatchValue::Absent` is its default, `null` clears it and a value sets it, and `isAbsent()` tells an absent one from `null`.

### Unknown enum values and discriminators

An enum value the document does not list, and a discriminator value that maps to no schema, fail loudly with `SerializationException` when a response is decoded. They are never replaced by a default or kept as a raw value, so generate the SDK again when the API adds a value.

### Response headers

Every line of a header the server repeats is kept as its own value, in the order received, and nothing is joined. Names match without regard to case. `getFirstHeader($name)` returns the first value and `getHeader($name)` returns every value, so a `Set-Cookie` whose `Expires` contains a comma comes back intact.

### Schema constraints

The constraint keywords `pattern`, `minLength`, `maxLength`, `minimum`,
`maximum`, `multipleOf`, `minItems` and `maxItems` are validated by the server.
The generated PHP models do not enforce them: the model layer only checks the
declared types, required properties and `format: byte` base64 on decode, so a
value that violates a constraint is sent as given and a response that violates
one is decoded as given.

A `uniqueItems` array is held in a `\Ds\Set` and written in a defined order,
whatever order its members were added in: strings in code point order and
numbers in numeric order, so equal sets always give the same bytes. Do not
rely on the order of any other kind of member.

Constraint validation can be turned on with the `validateConstraints` configuration option, which is off by default. The SDK then checks every request body against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of the models it holds before the request is sent, and refuses a body that breaks one with an argument error such as `Invalid request body: label must be at least 2 characters long`. Responses are never checked, and a pattern the regular expression engine cannot compile is not enforced.

## Not supported

### Webhooks and callbacks

This SDK is **client → server** only. Spec entries describing
server-initiated calls — OAS 3.1 top-level `webhooks` and OAS 3.0
per-operation `callbacks` — are intentionally skipped during code
generation. If you need to receive webhook deliveries, write the
handler yourself and use this SDK only to deserialize the incoming
payload (e.g. by reusing the relevant request-body model).

### XML bodies and `nodeType`

Request and response bodies in `application/xml` and the `xml` keywords of a schema (`name`, `attribute`, `wrapped`, `nodeType`) are not generated. An operation that declares only XML has no usable body in this SDK, so encode and decode the XML yourself.

### Link Objects

OpenAPI Link Objects are ignored. Make the follow-up call yourself.

### Mutual TLS security schemes

`mutualTLS` security schemes produce no authenticator. Configure the client certificate on your own PSR-18 client and pass it as described under Custom HTTP client.

### Conditional-required validation (`dependentRequired` / `dependentSchemas`)

JSON Schema 2019-09 keywords for "if field X is present, field Y is
also required" are **not enforced** by this SDK. No mainstream
OpenAPI client codegen implements them. The server is the authoritative
validator; if you want client-side checking, plug in a JSON Schema
validator library for your language.

### SOCKS proxies

`TransportOptions::builder()->proxy()` accepts only `http://` and `https://` URLs.
Passing a `socks://`, `socks4://`, or `socks5://` scheme is rejected
at construction time with a clear error. SOCKS support would
require enabling extra dependencies / feature flags on the underlying
HTTP library in every one of the 12 SDKs we generate, with non-trivial
API divergence; we explicitly chose not to. If you need SOCKS, route
through a local HTTP-CONNECT bridge or configure it at the OS level.

### `LICENSE` file is not auto-emitted

The package manifest declares Apache-2.0, but no `LICENSE` / `LICENSE.md` file
is generated alongside the sources. Drop the appropriate license text
into the generated tree as part of your release pipeline before
publishing to a registry — most registries warn or block on a missing
file, and the GitHub license auto-detect cannot pick up a manifest-only
declaration.
