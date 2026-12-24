# PHP

The PHP generator (`php-plus`, class `BetterPHPCodegen`) produces a Composer package whose sources live under `lib/`, one class per file, in the namespace set by `invokerPackage`. It sends requests with the Symfony HTTP client, or with any PSR-18 client you inject, and serializes with the Symfony Serializer. This page lists the supported versions, the type mapping, the dependencies, the generator options and the idioms. The shared pipeline is in [how-it-works.md](../how-it-works.md) and the cross-language type table is in [types.md](../types.md).

## Supported versions

| What | Version | Where it comes from |
|---|---|---|
| PHP | 8.3 or newer (`^8.3`) | `require.php` in the generated `composer.json` |
| Required extensions | `ext-curl`, `ext-json`, `ext-mbstring`, `ext-zlib` | `composer.json` |
| Composer | 2.x | the generated README |
| Symfony components | `^6.4` or `^7.4` | `composer.json` |

The floor is written once, in `composer.json`, and PHPStan is configured with `phpVersion: 80300` so that a function newer than the floor fails the build. The support policy is stated in the generated README: the minimum PHP version is the oldest release that still receives security fixes, and it moves up when that release reaches end of life.

## Type mapping

| OpenAPI | PHP type | Notes |
|---|---|---|
| `string`, `format: date` | `\DateTime` | mutable; read and written as the calendar day `YYYY-MM-DD` (midnight UTC when decoded) |
| `string`, `format: date-time` | `\DateTime` | mutable; parsed as RFC 3339 |
| `string`, `format: time` | `\DateTimeImmutable` | PHP has no time-of-day type, so the value carries a date part |
| `string`, `format: duration` | `\DateInterval` | the SDK returns a `PreciseDuration` subclass that keeps nanoseconds, which a plain `\DateInterval` truncates to microseconds; the wire form is a protobuf-JSON duration string such as `3600s` |
| `string`, `format: uuid` | `\Symfony\Component\Uid\Uuid` | from `symfony/uid`; only the 8-4-4-4-12 form is read |
| `string`, `format: byte` | `string` | the raw bytes after base64 decoding |
| `string`, `format: binary` | `BodySource` for a raw request body; `ByteStream` (a PSR-7 `StreamInterface`) for a response | the response body is read as you consume it and the request body is sent as it is read, see Streaming |
| `string`, `format: uri` | `string` | the native URI type needs PHP 8.5; decoding refuses a value that is not an absolute URI |
| `string`, `format: ipv4`, `ipv6` | `string` | no address class in PHP; decoding refuses a value with a leading zero, prefix length, zone, brackets, whitespace or the wrong family |
| `string`, `format: email`, `hostname`, and plain `string` | `string` | no dedicated type, no validation |
| `integer`, `format: int32` | `int` | |
| `integer`, `format: int64` | `int` | see Known limits |
| `integer`, no format | `int` | PHP integers are 64-bit on 64-bit builds |
| `number`, `format: decimal`, and `string`, `format: decimal` | `Brick\Math\BigDecimal` | from `brick/math`; read from the digits of the JSON text, never through a `float`, and written back in plain notation, as a JSON number or a JSON string as the schema says Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). The decimal library is always a dependency, whether or not the specification uses `format: decimal` (D204). A declared default of a decimal is not written, because a PHP parameter default cannot call a factory such as `BigDecimal::of`. |
| `number`, no format, `float` or `double` | `float` | a binary float, so money values lose exact decimal representation |
| `boolean` | `bool` | |
| `array` | `\Ds\Vector` | from `php-ds`, with element types in PHPDoc |
| `array` with `uniqueItems` | `\Ds\Set` | Strings are written in code point order and numbers in numeric order. |
| `object` with `additionalProperties` | `\Ds\Map` | `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form `object` | `?object` | |
| nullable property | `?T` | an absent key and an explicit `null` read the same; a required and nullable property keeps its key and is written as `null` |
| `enum` | backed enum | read the wire value with `->value`, map back with `::tryFrom()`; an unknown value fails with `SerializationException` |
| `oneOf`, `anyOf` | a wrapper class | see Idioms |
| file upload and download | `BodySource` upload (a multipart file part is one too), `ByteStream` download | same as `binary` |

Model properties are `readonly`.

A `prefixItems` tuple (a fixed-length array whose positions have their own types) becomes a `final readonly` class with one typed property per position, in order, such as `GeoPoint` with `float` and `string` properties. The class is written and read as a JSON array of exactly as many elements as it has positions: a shorter or longer array is refused with `SerializationException`, and each element is decoded as the type of its position. PHP has no tuple type that carries names and types, so the class stands in for it, and the generated `toArray()` and `fromArray()` methods hold the wire form.

## Dependencies

| Dependency | Why |
|---|---|
| `symfony/http-client` | the default HTTP client |
| `symfony/serializer`, `symfony/property-access`, `symfony/property-info`, `phpdocumentor/reflection-docblock` | JSON decoding into typed models |
| `symfony/uid` | the UUID type |
| `brick/math` | `BigDecimal`, the exact type of `format: decimal` |
| `php-ds/php-ds` | `\Ds\Vector`, `\Ds\Set` and `\Ds\Map`; installing the PECL `ext-ds` replaces the userland classes with native ones |
| `psr/http-client`, `psr/http-factory`, `psr/http-message` | the `Psr18ApiClient` adapter for your own HTTP client |
| `ext-brotli`, `ext-zstd` (suggested) | decoding `br` and `zstd` responses; without them only `gzip` and `deflate` are advertised |
| `open-telemetry/api` (suggested) | W3C trace context on outgoing requests, and the `OpenTelemetryCallHook` adapter (PHP 8.2 or newer, below the 8.3 floor) |

Development tooling is Pest, PHP-CS-Fixer (`@PSR12`), PHP_CodeSniffer, PHPStan at level 9 and Rector (`UP_TO_PHP_83`); none of it is a runtime dependency.

## Generator options

| Option | Default | Effect |
|---|---|---|
| `invokerPackage` | `OpenAPI\Client` | root namespace of the SDK |
| `packageName` | derived from the invoker package | Composer package name, such as `vendor/name` |
| `packageVersion` | `1.0.0` | package version; defaults to `info.version` when that is a valid version |
| `apiPackage`, `modelPackage` | `Api`, `Models` | sub-namespaces under the invoker package |
| `repositoryUrl` | none | written to `composer.json` under `support.source` |
| `homepageUrl` | none | written as `homepage` |
| `authors` | none | comma or semicolon separated `Name` or `Name <email>` entries |
| `documentationUrl` | none | written under `support.docs` |
| `issueTrackerUrl` | none | written under `support.issues` |
| `envVarPrefix` | the API title without a trailing `SDK`, in upper snake case | prefix of the credential environment variables; the same prefix in every language |
| `clientClassName` | `Client` | name of the client facade |
| `errorPrefix` | `OpenAPI` | prefix of the root error type; PHP appends `Exception` |
| `generateTests` | `false` | emit the full test suite, including the petstore-coupled tests (the golden only; a client never needs it) |
| `generateUnitTests` | `false` | emit only the spec-independent unit tests |

Only `invokerPackage` and `packageVersion` are declared as options in the generator; the others are read from the same configuration by name.

## Idioms

- **Sharing a client (D201).** Build one `Client` and reuse it for every call of a worker; each call gets the response to its own request and the Symfony client keeps its connections open between calls. PHP has no threads in its standard runtime and a call blocks until its response is read, so one client serves its calls one after another; there are no concurrent calls of one client to share.
- **Errors.** Failures derive from `OpenAPIException`. `ApiException` carries the status, headers, body, `getRequestMethod()` and `getRequestPath()` (without the query string), and its string form prints a `Request: GET /items/7` line. `NetworkException` and `NetworkTimeoutException` mean no response arrived; `TooManyRequestsException` is HTTP 429. Decoding problems raise `SerializationException`, whose text ends with the path of the value when it is nested in the body, such as `(at items[2].price)` (D407). A malformed request URL (not an absolute http or https URL with a usable host) raises `\InvalidArgumentException` before anything is sent.
- **Retries.** Two retries by default (`TransportOptions::builder()->maxRetries(n)`, `0` disables them), after a network error before any response and after 408, 409, 429 and 5xx except 501. The wait starts at 0.5 seconds, doubles up to 8 seconds, loses up to 25% to jitter and is replaced by `Retry-After` (at most 60 seconds). The default end-to-end timeout is 10 000 ms and `null` waits indefinitely.
- **Cancellation.** An SDK-owned `CancellationToken` (`cancel()`, `isCancelled()`) goes in the `cancellationToken` field of every operation's options object, and a client-level one in `TransportOptions::builder()->cancellationToken()` (stored on `TransportOptions::$cancellationToken`, not in the printable form); the two are linked and either one cancels the call. A cancelled call raises `CancelledException` (`The call was cancelled`), an `\Exception` outside the SDK error tree (not an `ApiException`, `NetworkException` or `OpenAPIException`), so it is never a timeout, never wrapped and never retried, refreshed or reconnected. A call whose token already fired is refused before anything is sent, a token request of its authenticator included. An authenticator receives the token of the call it authenticates as the argument of `getAuthHeaders(?CancellationToken $cancellationToken = null)`. The bundled Symfony transport checks it before each request and, through the client's `on_progress` callback (called at least about once a second while a request waits or reads), aborts a request in flight, a stream at its next read for as long as its body is open (a client-level token included), or the page request of a paged iteration, and a retry wait ends early. `Psr18ApiClient` checks it before each request only (every attempt, redirect hop and token request); PSR-18 cannot abort a request already handed to the client. PHP runs one call at a time, so a token is cancelled from a signal handler or from code that runs during the call (an authenticator, a hook, a fiber).
- **Authentication.** Basic, bearer and API key authenticators, plus OAuth 2 and OpenID Connect. The client takes one optional credential per distinct security scheme, a named parameter named after the scheme (`new Client(petStoreBearer: $credential)`); each operation uses the scheme its security requirement names (the first alternative whose schemes are all configured, several schemes of one alternative together through `CompositeAuthenticator`) and never sends the credential of another scheme. There is no per-call authenticator. The authenticator passed first (and `Client::withToken()`) serves a secured operation only when no scheme credential is configured; a client needs at least one of the two. After a 401 from an OAuth 2 or OpenID Connect call the cached access token is dropped and the request is sent once more. The generated authenticator of a basic, bearer or API key scheme takes its credential as an argument or, when you pass `null`, reads it from an environment variable named for that scheme and field (`{PREFIX}_{SCHEME}_{FIELD}`, for example `PETSTORE_SERVICE_TOKEN_TOKEN`; the scheme id is left out when no other scheme has a field of that name). The explicit argument or provider wins (a provider you pass outranks the variable), then the variable, read once when the authenticator is built (an empty variable counts as unset and an explicit empty value is refused); a credential found in neither place throws `InvalidArgumentException` when the authenticator is built, before any request. `BearerAuthenticator` and `ApiKeyAuthenticator` also take a `\Closure` that supplies the credential for every request. The base classes read no variable, and the OAuth 2 and OpenID Connect authenticators take their credentials as arguments. The generated README lists the variable of every scheme.
- The generated authenticator of an OpenID Connect scheme reads `clientId`, `clientSecret` and `redirectUri` from `<PREFIX>_<SCHEME>_CLIENT_ID`, `_CLIENT_SECRET` and `_REDIRECT_URI` when you pass `null`, like every other scheme authenticator (D211).
- PHP's `int` is 64-bit, so an `int32` property is range-checked when a response is decoded: a value outside the 32-bit range fails with `SerializationException`, as in the other SDKs (D210).
- **Security scheme metadata (D190).** A security scheme marked `deprecated: true` gets a sentence saying so in its generated authenticator's doc comment (no deprecation attribute), and a scheme that declares `oauth2MetadataUrl` exposes that URL on its authenticator as `public const string METADATA_URL`; it is not fetched.
- **Device authorization flow (D191).** A scheme with a `deviceAuthorization` flow gets an `OAuth2DeviceAuthorizationAuthenticator`: `requestDeviceAuthorization()` returns a `final readonly` `DeviceAuthorization` to show to the user, and `pollForToken()` blocks until the approval; until a token is polled `getAuthHeaders()` throws `LogicException('Must call pollForToken() before making API requests')`.
- **HTTP Digest (D192).** A `type: http, scheme: digest` scheme gets a `DigestAuthenticator` (`new DigestAuthenticator($host, $username, $password)`; the generated scheme class reads its variables like basic): the first request goes without credentials, `BaseApi` answers the 401 `WWW-Authenticate: Digest` challenge and replays the request once (buffered and streaming), and later requests carry the answer up front with the nonce count incremented. MD5 and SHA-256 come from `hash()`; no dependency was added. Negotiate is not supported.
- **Immutability.** Properties are `readonly`, and every property has a `withX()` method that returns a changed copy.
- **Cookie parameters.** A cookie parameter value is sent as given when every character is a legal RFC 6265 cookie-octet; any other character (space, comma, semicolon, double quote, backslash, a control or non-ASCII character) fails with `InvalidArgumentException` before the request is sent. Percent-encode the value yourself when it needs it; the SDK never encodes a cookie.
- **Object-valued query and header parameters.** A model, a `\Ds\Map` or an associative array passed as a query or header parameter is written by its wire names per its style (D139): `form` exploded as one `key=value` entry per property, `form` not exploded as `name=k1,v1,k2,v2`, `simple` as `k1,v1,k2,v2`. A `null` entry is left out and a nested object fails with `SerializationException`.
- **Number and boolean enums.** A number or boolean enum is a pure PHP enum with a `value()` method that returns its JSON number or boolean, and `from()` and `tryFrom()` take that wire value. The serializer reads and writes it through `ValueSerializer::pureEnumToWire()` and `ValueSerializer::pureEnumFromWire()`.
- **No validation at construction.** A model constructor never validates values (PHP's native types are the only check); the wrong type or an enum string that is not a case is reported when decoding, as a `SerializationException`.
- **Defaults beside a reference.** An optional property that is a `$ref` with a `default` written next to it starts at that default in the constructor (`?Availability $availability = Availability::ON_HOLD` for an enum, a literal for a referenced string, integer, number or boolean), so a decoded model without the key and `new Model(...)` agree; an explicit `null` is kept.
- **Required constants.** A required property with a constant (`const`) is a constructor parameter with that value as its default, written after the other required parameters, so the constructor takes the required arguments first (PHP reads a required parameter after a defaulted one as optional, which PHP 8 deprecates). Its position among the arguments follows the other required properties in spec order.
- **Container defaults.** An optional `Ds\Vector`, `Ds\Set` or `Ds\Map` with a schema default is a nullable constructor parameter with a `null` default (`?\Ds\Vector $swatches = null`), and the constructor fills it with the default when the argument is null, so `new Model()` and a decoded model without the key agree and the property itself is never null. Passing `null` explicitly also gets the default.
- **Unions.** A `oneOf` or `anyOf` model is a wrapper class with `fromX()`, `isX()` and `asX()` for each variant, plus `getActualInstance()`. An operation with several `2xx` responses returns a union decoded by the status that arrived.
- **Optional arguments.** Every operation takes an options object as its last argument, even one with no query, header, form or cookie parameter and no security scheme, and per-call `timeout`, `headers`, `maxRetries`, `rawQuery` and `cancellationToken` go in it (`new OperationOptions(timeout: 2000)`); `rawQuery` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused with `InvalidArgumentException` when the options object is built, before the request is sent (D208); no options object has an `auth` field. `timeout` and `maxRetries` need the bundled transport or a subclass of `AbstractApiClient`. The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- **Lifecycle.** `$client->close()` is graceful and idempotent: a request already sent finishes, every later request fails with a `\LogicException` whose message is `ApiClient has been closed and can no longer send requests`, and only a transport the SDK created is released, never a PSR-18 or `ApiClient` you supplied. `close()` cancels no request in flight; cancel one with its `CancellationToken`.
- **Raw responses.** Every operation has a `...WithHttpInfo` variant returning an `ApiResult` with public `statusCode`, `data`, `rawBody` and `headers` (a `ResponseHeaders`). An operation whose success response declares headers also gets a `final` `<Operation>ResponseHeaders` class next to its Options class in `Api\Options`, whose `from($result->headers)` reads each declared header in its declared type (D168). A 4xx, 5xx or default response that declares headers gets its own `<Operation><Status>ResponseHeaders` class read the same way from the error's headers (D295), and an operation whose success response declares several media types with different schemas gets one extra method per non-primary type, such as `getPetPhotoJpeg`, that sends only its own type in `Accept` (D294).
- **Response decoders.** `TransportOptions::builder()->contentDecoder(name, decoder)` registers a decoder (`callable(string): string`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205).
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `$requestContentType` argument takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes.
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`setPetAvatar`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`setPetAvatarJpeg` for `image/jpeg`, `setPetAvatarPng` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. An OAuth2 client-credentials or password authenticator requests and caches its token per scope set, so a call to such an operation is sent with a token for those scopes (D279).
- **Response size.** `TransportOptions::builder()->maxResponseBytes(n)` (off by default) caps a buffered response body: a body that passes it, raw or decompressed, fails with `ResponseTooLargeException`, a direct subclass of `ApiException` that carries the status, the headers and `limit` and is never retried (D138). Streamed responses are not capped, and neither is an injected PSR-18 client. gzip, deflate, br and zstd are decoded in small slices and stop at the limit.
- **Custom transport.** Wrap any PSR-18 client in `Psr18ApiClient`, or use `Client::withHttpClient(...)`. The SDK keeps its own redirect loop, so disable redirects on your client. `TransportOptions` settings for proxy, TLS and timeout do not apply to an injected client, and setting a proxy, CA bundle or `verifySsl(false)` together with one is rejected with `InvalidArgumentException`.
- **Request id.** `injectRequestId(true)` adds an `X-Request-ID` header to every request.
- **Idempotency key.** `TransportOptions::builder()->idempotencyHeader('Idempotency-Key')` (off by default) names a header that carries one generated UUID version 4 on every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call, before the call hook starts, and every retry, redirect hop (another origin included) and replay after a `401` sends the same value. A header of that name in the default or the per-call headers, in any case, is kept instead. A name that is not a valid header name is refused with `InvalidArgumentException` (D405). A transport written straight against `ApiClient` carries no options, so its calls get no key.
- Testing your code: `<Group>ApiInterface` and `ClientInterface` (one file each, PSR-4), with `get<Group>()` accessors beside the `readonly` properties because interface properties need PHP 8.4. `ClientInterface` is not the PSR-18 `Psr\Http\Client\ClientInterface`: `Client.php` imports the PSR one, so it names ours by its full name. The tests build fakes with `fakeGroup()` in `tests/bootstrap.php`, which generates a class from the interface with reflection and `eval`.
- **Call hook.** `CallHook::start(CallInfo $info, array &$headers): ?CallObserver` runs once per operation call, after the trace context is injected, and may edit the headers (the array is passed by reference, as `TraceContextUtil::injectTraceContext()` does). The returned `CallObserver::finish(CallOutcome $outcome)` runs exactly once on every exit path with the status (`0` when none arrived), the lower-cased headers (`null` when none arrived), the error the caller receives and the `duration`: the time on the client's clock from the moment `start` returns to the moment the outcome is known, read before `finish` runs, so the time the hook itself spends in `start` is not counted (the first attempt's authentication runs before `start`, so the hook sees the `Authorization` header; the duration covers the send, a re-authentication after a `401`, retries, backoff and reading the body). `CallInfo::$clock` is the clock the client was built with, so a hook that needs the start of a call reads it when `start` runs. Set it with `Configuration::builder()->callHook($hook)` (read with `getCallHook()`) or the trailing `callHook` argument of the client constructor and factories; `CallHookChain::chain($a, $b)` starts in order and finishes in reverse. It sits above the transport, so it also fires with a supplied PSR-18 or `ApiClient` transport. An exception from `start` reaches the caller and nothing is sent; one from `finish` is swallowed. A cancelled call's outcome carries its `CancelledException`, and `OpenTelemetryCallHook` records it as `error.type` `cancelled`.
- **Retry notification.** An observer that implements `RetryObserver`, which extends `CallObserver`, is also told of each retry: `retry(RetryInfo $info)` runs before the wait with the public `attempt` (1 for the first send), `delay` (a `\DateInterval`, as `CallOutcome::$duration`), `statusCode` (`0` when no response arrived) and `error` (`null` when a status caused the retry). A PHP interface cannot give a new method a default body, so the notification is a second interface and an observer written against `CallObserver` keeps working (D406).
- **OpenTelemetry.** `OpenTelemetryCallHook::create(?TracerProviderInterface, ?MeterProviderInterface, ?TextMapPropagatorInterface)` records a client span named with the operation id, `http.client.request.count` and `http.client.request.duration` per call, with the scope named after the Composer package and the SDK version. Its histogram records the `duration` of the outcome, measured on the client's clock, so the adapter takes no clock of its own. It uses only `open-telemetry/api` and does nothing when the package is absent. A PHP process runs one request at a time, so a metric reaches a backend only when the application flushes its meter provider.
- **Close and retries.** `close()` while a call runs lets that call finish, including its retries; only a new call is refused with the closed-client `LogicException`. A call whose time budget is already spent raises `NetworkTimeoutException` before anything is sent, and a response body with bytes that are not valid in its charset decodes with each bad byte replaced by U+FFFD.
- **Streaming.** An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream`, a `final` class that implements the PSR-7 `StreamInterface` (read-only and forward-only), from the one operation method (there is no second method), and `...WithHttpInfo` returns `ApiResult<ByteStream>` with an empty `rawBody`. A `ByteStream` has the public properties `statusCode` and `headers` (lower-cased), `read($length)`, `eof()`, an idempotent `close()` that aborts the connection instead of draining it, a `readAll()` that reads the rest and leaves the stream closed, and a string form that shows only the status and the bytes delivered (it does not read the body, unlike most PSR-7 streams); a stream that is dropped without being read to the end releases its connection. A transport that can stream implements the second interface `StreamingApiClient::sendStreaming($method, $url, $headers, $body, $timeoutMs, $maxRetries, $idleTimeoutMs)`, which returns a `ByteStream`; `ApiClient` is unchanged, so an injected transport that only implements `sendRequest` keeps working for buffered calls, and a binary operation on it fails with `\BadMethodCallException` naming the transport. `DefaultApiClient` and `Psr18ApiClient` both stream through `AbstractApiClient`, which runs the buffered call's header phase (retries, redirects, the end-to-end `timeout`, the header rules) and stops there: the `timeout` ends at the response headers, `TransportOptions::builder()->idleTimeout($millis)` (default 60 seconds, `0` or `null` disables) bounds the gap between two reads of the body and raises `NetworkTimeoutException` (the default transport only: PSR-18 carries no timeouts), and nothing is retried after the first body byte. A streaming call offers `Accept-Encoding: gzip, deflate` and decodes while the body is read. A non-2xx status raises the usual typed error with its body read up to 64 KiB. A reset, or a body shorter than its `Content-Length`, raises `StreamException` (a `NetworkException`, status 0). `$client->close()` cancels the streams still open; their next read raises the closed-client `\LogicException`. Uploads are unchanged.
- **Uploads.** An operation whose request body is raw binary takes a `BodySource` (`final`, in the SDK namespace) in every signature (the operation, `...WithHttpInfo`, the `...ApiInterface` and the client): `BodySource::of(string $bytes)`, `BodySource::ofFile(string $path)` and `BodySource::fromFactory(callable $factory[, ?int $length])` (a factory that returns a stream resource, a PSR-7 stream, an `\SplFileObject` or a string) are replayable, `BodySource::once($stream[, ?int $length])` (a stream resource, a PSR-7 stream or an `\SplFileObject`) is single use. The body is sent as it is read, never buffered: a known length sends `Content-Length`, an unknown one is chunked. A replayable body is opened again for a retry after a 5xx, a 429 or a network error, for a 307 or 308 redirect and for the replay after a token refresh. A single-use body is never retried (the original error is raised unchanged) and a 307 or 308 raises `ApiException` with `Refusing to replay a streamed request body`; it is never buffered. The SDK never closes a stream passed to `once` and closes every stream it opened itself from a file or a factory as soon as the last byte was read. A transport that is not the bundled one reads a body with `BodySource::chunks()`. The string form shows the kind and the length, never the content or the path. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.
- **Constraint validation.** `Configuration` takes `validateConstraints` (a constructor argument and `Configuration::builder()->validateConstraints(true)`), `false` by default (D189). When it is on, `BaseApi` checks the request body of every call before the call hook runs and before anything is serialized or sent, against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of every model it holds or lists, and the first violation throws `\InvalidArgumentException` with the message `Invalid request body: <path> <rule>` (for example `Invalid request body: parts[1].level must be greater than or equal to 0`). Lengths are `mb_strlen(..., 'UTF-8')` and a pattern is a `preg_match` search with the `u` modifier; a pattern PCRE cannot compile is not enforced. The check lives in the internal `ConstraintValidator` class.
- **Pagination.** A GET list that the shared detector finds paged (a token cursor query parameter with a next-cursor property of the same type, or a `Link` header declared on the response; D123, D124) has `<operation>Pages($pathParameters, $options)` beside its plain method, in the class and in the `...ApiInterface` (a client reaches it as `$client->pet->listPetCatalogPages()`). It returns `Paginator<T, C>` (`T` the item type, `C` the cursor type, `null` for a `Link` list), an `\IteratorAggregate` of the items over a `\Generator`, with `items()` (the same generator) and `pages()` (a `\Generator` of `Page<T, C>`); `Page` is a `final` class with the readonly `items` (a list), `nextCursor` (null on the last page, always null for `Link`) and `result` (the `ApiResult` of the page). The cursor is an optional query parameter, so it lives in the `<Operation>Options` object, whose `withPageCursor()` (generated for a token-paged operation only) returns a copy with another cursor and gives each page its own one. Nothing is sent until the first read, each page is read when the page before it was consumed, and a new `items()`, `pages()` or `foreach` starts again at the starting position. A page that repeats the cursor just sent, or a `Link` to another origin or to the page just read, is delivered and the next read raises `PaginationException` (a direct child of the root exception, `getRequestPath()`); a failed page raises its usual error and ends the iteration. A `Link` operation's `...WithHttpInfo` delegates to a private `...Page($options, ?string $pageUrl)` that sends the URL the header named. A cancellation token in the options (it is carried to every page by `withPageCursor()` and the `Link` path) aborts the page request in flight and raises `CancelledException` from the iteration. The other styles follow the same rules: an id list passes the `last_id` of each page as the starting cursor and ends when `has_more` is false, an offset list sends the offset past the items it received, a page-number list sends the next page number, and an operation whose body carries the next URL is followed within the origin of the client like a `Link` list (`ofNextUrl`), with `withPageCursor()` generated for every cursor style. PHP has no language constraint that changes any of these.
- **JSON Lines, JSON text sequences and server-sent events.** An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), `application/json-seq` (and its `+json-seq` types), a `multipart/mixed` that declares an item schema (one item per part) or `text/event-stream` has no buffered method and no `WithHttpInfo`; it has `<operation>Stream`, taking the operation's parameters, its `Options` object and a trailing `?StreamOptions`. JSON Lines returns a `\Generator` of the schema type (leaving the loop or dropping the generator releases the connection, and it carries no status or headers, because a generator has no place for them); server-sent events return `SseStream<T>`, an `\IteratorAggregate` of `ServerSentEvent<T>` (readonly `id`, `event`, `data`, `retry`, `raw`) with `close()`, `getStatusCode()` and `getHeaders()`. The first request is sent by the call itself. `StreamOptions` (named constructor arguments `idleTimeout`, `maxReconnects`, `reconnectDelay`, `lastEventId`, `maxEventBytes`) is immutable. The parser is `EventStream` (lines end with LF, CR or CRLF; the WHATWG event grammar). A line or event over `maxEventBytes` (1 MiB), or a JSON Lines line that does not decode, raises `SerializationException` and ends the stream; an event named `error` raises `ApiException`. An event stream reconnects after a clean end, a network error or an idle timeout with fresh headers (the authenticator is asked again) and `Last-Event-ID`, waits the server's `retry`, else `Retry-After` (429, 502, 503, 504), else `reconnectDelay` doubling to 30 seconds with up to 25% jitter, and raises the last failure (`StreamException` for a clean end) after `maxReconnects` failures in a row without an event.
- With `generateExamples` on, the project ships `examples/quickstart.php`, a script that requires `vendor/autoload.php`, builds a client with `Client::withToken` from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN`, calls the example operation and closes the client in a `finally` block. `make examples` lints it with `php -l` and analyses it with PHPStan at level 9, and `make examples-run` runs it.

Ordered multipart bodies (OpenAPI 3.2, D287). A multipart request body whose schema is an array, or that declares `itemSchema`, takes one ordered `array` argument typed by the item schema, with no wrapper type. Part `i` is sent with the Content-Type and headers of `prefixEncoding[i]`, and every later part with `itemEncoding`. A part has no `name` in its Content-Disposition. An encoding one level inside a part is supported: the part is sent as a multipart body of its own, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list, and a binary property of a named nested body is sent as base64 text in that JSON form.

Multipart part content types and headers (D297, D298). A part whose Encoding Object lists several content types or a range gets an optional `<part>ContentType` argument on its Options class, checked against that list and sent as the part's Content-Type when set, and a part header with no fixed value gets an optional `<part><Header>` argument, sent after the fixed headers when set.

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In PHP the clock is a PSR-20 `Psr\Clock\ClockInterface` and the wait is a `Sleeper`, set with `TransportOptions::builder()->clock(...)` and `->sleeper(...)`; the defaults are `SystemClock` and `SystemSleeper`, and `->jitter(false)` on the same builder turns jitter off. PSR-20 has no monotonic clock, so PHP reads call deadlines and the transport budget from the same injected clock as the wall-clock time. `CallInfo::$clock` carries the clock the client was built with, and `CallOutcome::$duration` is the time from the start of each call to its end on that clock; `CancellationScope::cancelAfter()` takes an optional clock as its last argument. With the system clock the idle timeout of a streamed body is the Symfony stream timeout, as before. An injected clock turns it into a watchdog on that clock: the body is polled and each wait between polls goes through the sleeper, so a fake clock with a fake sleeper times a stall without real time, and a real-time check is the outer safety net.

```php
use Psr\Clock\ClockInterface;

$options = TransportOptions::builder()->clock($clock)->sleeper($sleeper)->jitter(false)->build();
$client = new Client($authenticator, $options);
```

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/openapi-generator-plus/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`) and the final headers, which it can read and replace, and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the lower-cased response headers (none when no response arrived) and the error the caller receives (none on success). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `CallHook` is the name to look for in this SDK.

```php
final class TenantHook implements CallHook
{
    public function start(CallInfo $info, array &$headers): ?CallObserver
    {
        $headers['X-Tenant'] = 'a';

        return null;
    }
}

$client = Client::withToken('https://api.example.com', 'your-token', callHook: new TenantHook());
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options stay `timeout`, `headers`, `maxRetries` and `rawQuery` (D208).

```php
$eu = Client::withToken('https://eu.api.example.com', 'eu-token');
$us = Client::withToken('https://us.api.example.com', 'us-token');
```

Call `close()` on each when you are done.

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#renaming-with-a-script)). A schema renamed to `Animal` is generated as `lib/Models/Animal.php`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `...WithHttpInfo` variant that returns the status code, the response headers (a `ResponseHeaders` with lower-cased names, every repeated line kept), the raw body and the decoded data. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A live response object is not exposed, because that would need streaming (see [decisions](../decisions.md)); to see or change what goes over the wire, use the call hook above or the transport you supply.

```php
$result = $client->pet->addPetWithHttpInfo($body);
$status = $result->statusCode;
$etag = $result->headers->getFirstHeader('etag');
$cookies = $result->headers->getHeader('set-cookie');
$raw = $result->rawBody;

try {
    $client->pet->addPet($body);
} catch (\PetstoreClient\Errors\ApiException $e) {
    $failed = [$e->getStatusCode(), $e->getResponseHeaders(), $e->getResponseBody()];
}
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from Faker (`fakerphp/faker` ^1.24), a test-only dependency. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left empty and `contains` is not applied.

**Browser test.** The SDK has no browser target, so no browser test runs.

## Known limits

- Model names: a schema key is named by the shared rule in all twelve SDKs: the whole key in PascalCase, accents removed, `Model` and a hash when no letter or digit is left, and at most 128 characters (D296, [comparison](../comparisons/model-names.md)).
- `CancellationScope::cancelAfter()` measures its delay on the clock passed as its last argument, which defaults to the system clock, so pass the client's clock explicitly to follow it. A call's `CallOutcome::$duration`, which the OpenTelemetry hook records, is measured on the client's clock, and on the system clock when the client has none.
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- The generated README states that the Symfony serializer takes `int64` values through `float`, so values above 2^53 may lose precision on 64-bit PHP. See Under review.
- A bare `number` (and `format: float` or `double`) is a `float`, so `0.1 + 0.2` is not exact. `format: decimal` is an exact `BigDecimal`, also inside a `oneOf` or `anyOf` variant decoded from a response (#188); a decimal in a non-discriminated `oneOf` or an `anyOf` held in a model field is still read from its `float`.
- `date` and `date-time` are mutable `\DateTime` objects, which can be changed in place even inside a `readonly` model.
- A JSON, text or form request body and a JSON, text or form response body are read whole into memory; a raw binary request body is a `BodySource` and is sent as it is read, and a multipart body streams its file parts (see Uploads). A binary response is a `ByteStream`, and a JSON Lines or server-sent events response is a stream returned by a `...Stream` method; see Streaming.
- Schema constraints (`pattern`, `minLength`, `maxLength`, `minimum`, `maximum`, `multipleOf`, `minItems`, `maxItems`) are not checked by the SDK by default; the model layer checks only declared types, required properties and base64 for `format: byte`. The opt-in `validateConstraints` option checks request bodies (see the idiom note on constraint validation).
- `dependentRequired` and `dependentSchemas` are not enforced.
- Webhooks and callbacks, XML bodies, Link Objects and `mutualTLS` security schemes are not generated. For mutual TLS, configure the certificate on your own PSR-18 client.
- Only `http://` and `https://` proxies are accepted; SOCKS is rejected.
- A header repeated by the server keeps every line as its own value and is never joined: `getFirstHeader()` returns the first value and `getHeader()` returns every value (see Raw responses).
- The SDK does not log; wrap your own PSR-18 client with a PSR-3 logging decorator.
- No `LICENSE` file is generated.
- Operations are blocking only, as a plain method call, by decision D111. There is no asynchronous variant of an operation, because each SDK follows the style of its own language. Run the call on your own thread or task when you need concurrency.
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. A three-state type for PATCH-style APIs is declined for now.
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/openapi-generator-plus/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- The OpenID Connect authenticator sends a fresh nonce with each authorization URL and checks the `id_token` claims (nonce, issuer, audience, expiry with 60 seconds of clock skew) on the code exchange, but it does not verify the token's signature, by decision D140. Signature checking can be added later without changing the public API, because the discovery document already names the provider's `jwks_uri`.
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.

## Under review

These are proposals from a review of the type mapping against current PHP. None of them is decided, and none changes what the generator produces today.

- Map `date` and `date-time` to `\DateTimeImmutable` instead of `\DateTime`. The review says this needs no floor change, but it needs a golden regeneration and updates to the `withX()` methods and tests.
- Settle the `int64` caveat with a test: round-trip ids of 2^62 and 2^63-1 through the response decoder. If they survive, remove the README caveat; if not, fix the decoder so `int64` never goes through `float`.
- Map `format: uri` to `\Uri\Rfc3986\Uri` only once the floor reaches 8.5. Until then it stays `string`.
- Keep `\DateTimeImmutable` for `time` and `\DateInterval` for durations: the review found no newer PHP type for either.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. `Globals::propagator()->inject` uses the current context (`$span->activate()`); one request at a time, so no hand-off.

## Concurrency, cancellation and equality notes

- A call is cancelled through its `CancellationToken` (S7, D202; see Cancellation above): `CancelledException` reaches the caller unchanged, is never reported as a timeout, and the hook's `finish` receives it; a cancel during a retry wait stops the retrying. An exception thrown into a `Fiber` that runs a call (`Fiber::throw()`) also reaches the caller unchanged and unwrapped.
- `OAuth2TokenManager::stop()` drops the held tokens; a later token request throws `OAuth2TokenException` with a fixed message, and stopping again does nothing.
- Every model has `equals(mixed $other): bool`, a structural comparison of every property, nested models, `\Ds\Vector`, `\Ds\Set`, `\Ds\Map` and date-times included (D144); `null` or a value of another class is never equal and never throws. Use it instead of `==`, which compares loosely.
- Every model implements `\Ds\Hashable`, so a `\Ds\Set` or `\Ds\Map` stores equal models once.

- **Secrets (D288).** A `format: password` property is a `SecretString` (`__toString()` is `***`, `expose()` returns the value; `var_export` cannot be masked). `SecretStringNormalizer` reads and writes the plain JSON string, so the wire bytes do not change. `ApiKeyAuthenticator`, `BasicAuthenticator` and `BearerAuthenticator` accept `string|SecretString` and hold a `SecretString`.
