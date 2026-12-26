# Dart

The `dart-plus` generator produces a pure Dart package built on `package:http`, with plain model classes that have `fromJson` and `toJson`. This page covers what the generated package needs, how it maps OpenAPI types, the options the generator accepts, and where Dart differs from the other eleven languages. For the type table across all languages see [../types.md](../types.md); for the pipeline see [../how-it-works.md](../how-it-works.md).

## Versions and support policy

The generated `pubspec.yaml` sets `environment.sdk` to `'>=3.11.0 <4.0.0'`. The generator's tests and formatter run in a digest-pinned `dart:stable` image.

Dart has no long-term-support line: only the current stable release is supported. The floor is therefore a deliberate choice rather than "oldest supported", and the owner decision is to keep it at 3.11. A review of the type mapping (see "Under review") found nothing in the Dart releases since 3.10 that the SDK needs, so there is no reason to raise it.

The package compiles for the Dart VM, for Flutter, and for the web including WebAssembly. A conditional import selects `default_api_client_io.dart` (built on `dart:io`, with proxy, TLS and manual gzip and deflate) or `default_api_client_web.dart` (browser fetch).

## Type mapping

| OpenAPI | Dart type | Notes |
|---|---|---|
| `integer`, `int32`, `int64` | `int` | Exact on the Dart VM. On Flutter web and dart2js, `int` is a double, so integers above 2^53 lose precision. The generated README documents this. |
| `number` with no format, `float`, `double` | `double` | Money loses exact decimal representation: `0.1 + 0.2` is `0.30000000000000004`. The README advises `format: decimal` for money. |
| `decimal`, on a `type: number` or a `type: string` | `Decimal` from the `decimal` package, exported by the SDK | Exact. The digits are read from the source text of the response, never through a `double`, and a number is written back as a bare JSON number in plain notation. The string form is read only from a JSON string and written back as one. A decoded `Decimal` is written back with the decimal places it was read with, so `"12.50"` stays `"12.50"`. An element of an array or map of decimals and a response body that is one decimal or a list of them are read the same way (#187). Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). The decimal library is always a dependency, whether or not the specification uses `format: decimal` (D204). |
| `boolean` | `bool` | |
| `string` | `String` | |
| `string` with `format: date` | `DateTime` | Dart has no date-only type. The value is written as `YYYY-MM-DD` from the `DateTime`'s own year, month and day, so use a UTC value to be sure the day does not shift. |
| `string` with `format: date-time` | `DateTime` | Must be an RFC 3339 string with an offset. Written in a canonical offset form. |
| `string` with `format: time` | `String` | Validated as `HH:MM:SS` with optional fractional seconds. `dart:core` has no time-of-day type (`DateTime` is an instant and `Duration` a length of time), and Flutter's `TimeOfDay` is in `package:flutter`, which a pure Dart package cannot depend on (D215). |
| `string` with `format: duration` | `Duration` | The wire form is the protobuf-JSON form such as `3600s`, limited to +-315576000000 seconds (a value beyond that is refused). Helper functions in `iso8601_duration.dart` convert between the two, even though the file name says ISO 8601. |
| `string` with `format: uuid` | `UuidValue` | A class the SDK defines itself, which validates on construction. It deliberately shadows the type of the same name in `package:uuid`, whose `fromString` does not validate. |
| `string` with `format: uri` | `String` | Checked as an absolute RFC 3986 URI when decoded. Not `Uri`, because `dart:core` `Uri` rewrites `[`, `]` and the apostrophe, which would change the text on a round trip. |
| `string` with `format: email`, `hostname` | `String` | |
| `string` with `format: ipv4`, `ipv6` | `String` | `InternetAddress` is in `dart:io`, which the models cannot import when the SDK builds for the web. The text is kept as given and read strictly: a leading zero, a prefix length, a zone id, brackets, whitespace or the wrong family fails the decode (D146). |
| `string` with `format: byte` | `Uint8List` | Base64 on the wire. |
| a `format: binary` multipart file part | `BodySource` | A file part is streamed as it is sent, see Uploads. |
| `string` with `format: binary` as a raw request body | `BodySource` | The body is sent as it is read, see Streaming. |
| `string` with `format: binary` in a success response | `ByteStream`, a `Stream<List<int>>` | The body is read as you consume it, see Streaming. |
| `array` | `List<T>` | |
| `array` with `uniqueItems` | `Set<T>` | Strings are written in code point order and numbers in numeric order. |
| `additionalProperties` map | `Map<String, T>` | `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form object | `Object` | |
| nullable or optional | `T?` | |
| `oneOf`, `anyOf` | a wrapper class | The caller-facing accessor is `actualInstance`, typed `Object?`. |
| `prefixItems` (a tuple) | a Dart 3 record typedef, such as `typedef GeoPoint = (double, double, String);` | A record, not a class, so the codec is two top-level functions beside the typedef: one reads a JSON array of exactly that length and throws a `SerializationException` otherwise, and one writes the items in order. The public type is the record itself. See the tuple paragraph below. |

A tuple schema (`prefixItems`) maps to a Dart 3 record with one positional field per item, in order, so `[1.5, 2.25, "north"]` is typed as `(double, double, String)`. The record has no `fromJson` factory, so the generated model file holds the typedef and two top-level functions named after the tuple, `geoPointFromJson` and `geoPointToJson`, and the models that hold a tuple call them. The array must have exactly as many items as the schema declares: a shorter or longer array is refused with a `SerializationException`, and extra items beyond the prefix are not modelled. Records compare by value, so two tuples with the same items are equal.

## Dependencies

Runtime dependencies are `collection` (`^1.18.0`), `decimal` (`^2.3.3`, for `format: decimal`; held on 2.x so the dependency set resolves alongside the `junitreport` dev dependency), `http` (`^1.5.0`, the first version with abortable requests, which cancellation is built on), and `http_parser` (`^4.0.0`). JSON handling is `dart:convert`. The SDK keeps the dependency list this short on purpose, which is why `UuidValue` is its own class rather than a dependency on `package:uuid`.

`logging` (`^1.3.0`) holds the logger of `LoggingCallHook` (D1123); Pub has no optional dependency.

Development dependencies are `lints`, `test`, `coverage`, `junitreport`, `opentelemetry` and `testcontainers_core`.

The client's built-in codecs are only `gzip, deflate`; a caller adds others with a content decoder (D205). Dart has no standard-library brotli or zstd, and in the browser `fetch` owns content decoding, so the web transport does not decompress itself.

## Options

Pass options with `--additional-properties` or a config file. The options that every SDK takes are in the second table. The Dart generator adds these:

| Option | Meaning |
|---|---|
| `packageName` | The package name, which is also the barrel file `lib/<packageName>.dart` and the product token in the default `User-Agent`. |
| `packageVersion` | The version written to the pubspec. Defaults to `info.version`, else `1.0.0`. |

### Options every SDK takes

The twelve generators register these options once and read them the same way (D1064). An empty value counts as not given.

| Option | Default | Effect |
|---|---|---|
| `repositoryUrl` | none | URL of the source repository, written to the package manifest, where the manifest has a place for it, and to the README |
| `homepageUrl` | `repositoryUrl` | URL of the project home page, written to the same places |
| `documentationUrl` | none | URL of the documentation, written to the same places |
| `issueTrackerUrl` | none | URL of the issue tracker, written to the same places |
| `authors` | the contact of the document, where the manifest has an author | names of the authors, separated by commas |
| `licenseId` | the license of the document, else `MIT` | SPDX identifier of the package license; it is also read under the name `license` |
| `licenseUrl` | the one of the document, else derived from `licenseId` | URL of the license text |
| `clientClassName` | `Client` | name of the client facade |
| `errorPrefix` | `OpenAPI` | prefix of the root error type; `Exception` is appended |
| `envVarPrefix` | the API title in upper snake case without a trailing `SDK`, else `API` | prefix of the environment variables that the credentials default from |
| `sseTerminator` | none | the `data` value that ends an event stream and is not delivered, such as `[DONE]`; printable ASCII without quotes, backslashes, braces, `$` or `#` |
| `pagination` | `auto` | `auto` generates a pages method for each paged list operation, `off` generates none |
| `paginationOverrides` | none | a JSON object that maps an operation id to `none` or to its paging style and property names; it beats detection |
| `exposedExtensions` | none | comma-separated `x-` extension names of an operation that the SDK documents on it |
| `threeStateOptional` | `false` | keep an absent key, a null and a value apart in the optional nullable properties of a JSON PATCH body ([D460](../decisions.md)) |
| `codeSamples` | `false` | also write the calls of `REFERENCE.md` to `code-samples.overlay.yaml`, an OpenAPI Overlay of `x-codeSamples` ([D970](../decisions.md)) |
| `generateExamples` | `false` | emit `examples/quickstart`, one complete program that calls an operation |
| `generateTests` | `false` | emit the full test suite, including the petstore-coupled tests (the golden only; a client never needs it) |
| `generateUnitTests` | `false` | emit only the spec-independent unit tests |
| `skipFormatter` | `false` | leave the files as the templates write them and start no formatter container |
| `generationThreads` | the number of processors | number of threads for the work that is independent per file |

## Idiom notes

- **Sharing a client (D201).** One `Client` (and the `DefaultApiClient` under it) is meant to be shared: build it once and run as many calls at once as you like (`Future.wait`), and each call gets the response to its own request. An isolate has its own client; clients are not passed between isolates.
- Models are plain classes with a `fromJson` factory, `toJson`, `==` and `hashCode` through `DeepCollectionEquality`, and a `toString` that lists the fields.
- An `allOf` schema with a discriminator is inheritance: the base is an `abstract class` whose `fromJson` decodes the subtype its discriminator value names, and each subtype `extends` it and writes its discriminator value. An unknown or missing discriminator value throws `SerializationException`. A base has no `copyWith`, because each subtype's `copyWith` takes more arguments than the base's would.
- Every operation takes an explicit positional `options` argument with no default, so a call with nothing to set is written `findPetsByStatus(null)`. This holds for an operation with no parameters of its own too, such as `getInventory(null)`: its options class holds only the per-call fields below, and adding a parameter to the operation later does not change the signature.
- Every options class carries `timeout` (milliseconds, end to end), `headers` (a header already set is replaced, in any case), `maxRetries` (`0` turns retries off), `shouldRetry` (`bool Function(RetryInfo retry, bool byDefault)`, which decides for one call whether a failed attempt is sent again; D1101), `rawQuery` (query text appended after the encoded query parameters exactly as written, for a parameter the specification does not declare; only URL query characters and complete percent-encodings, else an `ArgumentError` before anything is sent; D208), `rawBody` (a `Map<String, Object?>` of fields the specification does not declare, merged into the top level of a JSON object body after the documented properties in the order of the map, where a key named like a documented property replaces its value in place; it is the whole `application/json` body of an operation with no body, an empty or null map adds nothing, and a body that is not a JSON object is refused with an `ArgumentError`; D405), `omitHeaders`, `requestUrl` (both under Request controls below) and `cancellationToken` for that call only. There is no per-call authenticator. The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- `client.request(method, path, {query, headers, body, options})` sends a request to an endpoint the document does not describe (D405). `method` is one of GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS or TRACE in any case, `path` starts with `/` or is an absolute http or https URL, `query` values are strings, numbers, booleans or lists of those, `headers` win over the default headers, and `body` is any JSON value sent as `application/json` (null sends none). An absolute URL is sent as written. It carries the client's credential only when its scheme, host and port are those of the base URL or of an origin given with `credentialOrigins: ['https://files.example.com']` in the options; to any other origin the request goes out without it (D950). The trailing `RequestOptions` holds `timeout`, `maxRetries`, `credentialOrigins`, `omitHeaders`, `shouldRetry` and `cancellationToken`. It goes through the same pipeline as a documented call (the client's authenticator, default headers, call hook with operation id `request`, retries, redirects, timeout, cancellation), returns an `ApiResult<Object?>` whose `data` is the decoded JSON when the response is JSON and not empty (else `null`), and raises the typed error of the status. A method or path that is not accepted is an `ArgumentError` before anything is sent. `request` is on `Client` only, not on `ClientInterface`, so a hand-written fake of the interface keeps compiling.
- **Response decoders.** `TransportOptions.builder().contentDecoder(name, decoder)` registers a decoder (`ContentDecoder`, `List<int> Function(List<int>)`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205). On the web, a codec that `fetch` decodes itself cannot be replaced, because the body reaches the SDK already decoded.
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `requestContentType` argument takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes.
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`setPetAvatar`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`setPetAvatarJpeg` for `image/jpeg`, `setPetAvatarPng` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. An OAuth2 client-credentials or password authenticator requests and caches its token per scope set, so a call to such an operation is sent with a token for those scopes (D279).
- `TransportOptions` takes `maxResponseBytes` (off by default): a buffered response whose body, raw or decompressed, passes it fails with `ResponseTooLargeException` (D138).
- **Retry switch (D1102).** An operation whose document sets `x-fern-retries: {disabled: true}` is sent once, whatever `maxRetries` and `shouldRetry` say.
- **Default query parameters (D1100).** `defaultQueryParams` on the client constructors, or `Configuration.builder().defaultQueryParams(map)`, adds query parameters to every request except the OAuth2 token and OpenID Connect discovery requests; one the call sends itself under the same name wins.
- **Match on a union (D1103).** `match(onA: ..., onB: ...)` takes one required function per variant, so a variant that is forgotten does not compile. A union with a typed list, a typed map or a bytes variant has none, because such a variant has no `isX`, and neither has one whose free-form object is not its last variant, because every value is an `Object`. A union built around a value that is no variant throws a `StateError` there.
- **Idempotency key.** `TransportOptions.builder().idempotencyHeader('Idempotency-Key')` (off by default) names a header that carries one generated UUID version 4 on every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call, before the call hook starts, and every retry, redirect hop (another origin included) and replay after a `401` sends the same value. A header of that name in the default or the per-call headers, in any case, is kept instead. A name that is not a valid header name is refused with `ArgumentError` (D450). A custom `ApiClient` that does not extend `AbstractApiClient` carries no transport options, so its calls get no key.
- **SDK version (D409).** The exported `sdkVersion` constant is the version of the SDK, the one the default `User-Agent` and the telemetry scope carry.
- **Request controls (D960 to D966).** `BodySource.withFilename` and `withContentType` name a multipart file part. The per-call options `omitHeaders` (a list of names) and `requestUrl` leave a default header out of one call and run an operation against a URL the server returned (an `ArgumentError` for anything but an absolute http or https URL). `client.request` takes `omitHeaders` in its `RequestOptions` and not `requestUrl`. The omitted names reach the client of the SDK (and one that wraps it) through the zone of the call; an `ApiClient` written from scratch has no parameter for them, so the default headers of the configuration are left out there and that client keeps its own. `TransportOptions.builder().attemptHeader(name)` numbers every send and `compressRequests(true)` gzips the serialised bodies, with the `dart:io` codec or the `CompressionStream` of the browser; both are off by default, and a transport of your own that implements `ApiClient` gets neither. Every operation has `<operation>AsRequest`, which returns a `BuiltRequest` and sends nothing, and an operation with a decoded body has `<operation>WithStreamingResponse`, which returns a `ByteStream`.
- **Cancellation (S7, D202).** `CancellationToken` is the SDK's own handle: `cancel()`, `isCancelled` and `whenCancelled`, a `Future` that completes on cancel. A call takes one in its options (`cancellationToken:`), and `TransportOptions.builder().cancellationToken(token)` sets a client-level one; the two are merged, so either cancels the call. It is built on `package:http`'s abortable requests (`AbortableRequest`, `AbortableMultipartRequest` and an abortable streamed body), which is why the floor is `http` 1.5.0: cancelling aborts the request in flight, the token request an authenticator started for the call (`authHeadersAsync({cancellationToken})` hands the call's token to the authenticator), a page of a paged list and the body of a stream, and a call whose token is already cancelled sends nothing. The error is the SDK's `CancelledException` (`implements Exception`, outside the `ApiException` tree, message and `toString()` `The call was cancelled`): never `NetworkException`, never `NetworkTimeoutException`, never retried, and the call hook's `finish` receives it with status 0. A request that the `http.Client` aborts itself (`package:http`'s `RequestAbortedException`) raises it too, with that abort as its `cause`. The client-level token covers a stream for its whole life: cancelling it while the body is open aborts the connection and the next read raises `CancelledException`. A cancelled token refresh is rethrown and the original grant is not run after it. `ApiClient.sendRequest`, `StreamingApiClient.sendStreaming` and the admitted variants take `cancellationToken` too, so a custom transport must accept it.
- `Configuration` takes `validateConstraints` (builder `validateConstraints(bool val)`, off by default, D189). When it is on, every request body is checked against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of the models it holds before anything is sent, and a body that breaks one throws `ArgumentError` (`Invalid request body: label must be at least 2 characters long`). Lengths count runes (code points), a pattern is searched with `RegExp` and one it cannot compile is not enforced, and responses are never checked.
- `setTokenParams(params)`, `setTokenListener(listener)` (null removes it), `restoreToken(token)` and `revokeToken(revocationUrl, {cancellationToken})` are on every OAuth2 authenticator that asks for tokens and on the OpenID Connect one (D951 to D953). A `TokenListener` is a `FutureOr<void> Function(OAuth2Token token)`; the call that obtained the token waits for it and throws its error. `OAuth2Token` has `accessToken` and `refreshToken` (each a `SecretString`; the refresh token is null when the server sent none), `expiresAt` (a UTC `DateTime`, null when the server gave no lifetime) and `scopes`.
- `setChallengeCallback(callback)` (null removes it) is on every authenticator that extends `BaseAuthenticator`, which all the generated ones do (D1124). A `ChallengeCallback` is a `FutureOr<Authenticator?> Function(AuthenticationChallenge challenge, CallInfo call, AuthServerClient authServer)`, so it may be `async`, and it returns `null` to leave the error. It waits with `await call.clock.sleep(...)`. A call whose `CancellationToken` is cancelled stops waiting for the callback, but the callback itself goes on, because a Dart future cannot be cancelled, and its answer serves the other calls. A callback that uses the client it answers for gets the error of the API for that call. To say that the authenticator's own credentials are good again, for example after `restoreToken`, return the authenticator itself. The fields of an `AuthenticationChallenge` that the server did not send are `null`, `AuthenticationChallenge.parse(header)` reads a header, and `AuthServerClient.postForm(url, fields)` returns a `Map<String, Object?>`.
- The basic, bearer and API key authenticators read a credential you do not pass from an environment variable, once, when they are built. An argument wins, a callback you pass (`tokenProvider`, `apiKeyProvider` or `credentialsProvider`) comes next and is used even when the variable is set, and only a credential you passed neither way is read from the variable (an empty value counts as unset); a credential found nowhere fails with `ArgumentError` when the authenticator is built. The names are `{PREFIX}_{FIELD}` in upper snake case, for example `PETSTORE_TOKEN`; when two schemes have a field of the same name each is qualified with its scheme id, for example `PETSTORE_SERVICE_TOKEN_TOKEN`. The generated README lists the exact names of the API. The OAuth 2 and OpenID Connect authenticators take their client id and secret as required arguments and read no environment variable. The browser has no environment: pass `environment:` a map.
- A security scheme the API marks `deprecated: true` keeps its authenticator, and the authenticator's class comment says so (no `@Deprecated` annotation, D190); a scheme that declares `oauth2MetadataUrl` exposes it as `static const String metadataUrl` on its authenticator (for example `MachineAuthClientCredentialsAuthenticator.metadataUrl`), which the SDK never fetches.
- The generic OAuth 2 and OpenID Connect authenticators take their credentials as required positional arguments and read no environment variable (D422, D1001); `refreshUrl` and `clientAuthMethod` are named and optional. The authenticator generated for a security scheme keeps its named arguments and reads the variables of its scheme.
- The OAuth2 device authorization flow (D191) is `OAuth2DeviceAuthorizationAuthenticator(host, clientId, deviceAuthorizationUrl, tokenUrl, scopes, {refreshUrl})`: `requestDeviceAuthorization()` returns a `DeviceAuthorization` value (in the same file) and `pollForToken()` waits through the overridable `sleepBeforePoll` and `monotonicMilliseconds`, the same seam style as `BaseApi.sleepBeforeRetry`, since Dart has no package-private members.
- HTTP Digest (D192) is `DigestAuthenticator(host:, username:, password:, usernameVariable:, passwordVariable:, environment:)`, reading `<PREFIX>_USERNAME` and `<PREFIX>_PASSWORD` like Basic; it sends nothing until the server's 401 challenge, which the SDK answers before replaying the request once. Dart's core libraries have no MD5 or SHA-256, so both are written in plain Dart inside the authenticator, like the PKCE SHA-256, and no package is added.
- The client takes one optional credential per distinct security scheme, named after the scheme (`Client(petStoreBearer: ..., adminBasic: ...)`), plus an optional default `authenticator` that serves an operation no scheme credential matches. Each operation uses the credential of the scheme its spec names (the first it lists that you configured); there is no per-call override. The base URL comes from the first credential given, and a client built with none is refused with `ArgumentError`.
- A cookie parameter is sent raw when every character is a legal RFC 6265 cookie-octet; otherwise the call fails with `ArgumentError` before anything is sent, and a `style: form` cookie is percent-encoded. Percent-encode a raw value yourself if you need to send one with other characters.
- `close()` is graceful and idempotent: requests already in flight finish, the HTTP client the SDK built is released when the last one completes, a request started afterwards raises `StateError`, and an `http.Client` you supplied is never closed. Cancelling a single call is the `CancellationToken` above.
- **Decode errors.** The text of the `SerializationException` ends with the path of the value when it is nested in the body, such as `(at items[2].price)` (D452). `Model.fromJson` called directly throws the plain error with no path, because only the decoding of a whole body knows where it started.
- Constructors never validate: a model builds with any value of the right Dart type. Validation and the unknown-enum `ArgumentError` happen only when a document is decoded.
- A property that is a `$ref` to an enum with a `default` written next to the reference (OpenAPI 3.1) starts at that member, decodes to it when the key is absent and encodes it. An explicit `null` stays `null`.
- Authenticators have a synchronous `authHeaders()` and a `authHeadersAsync({CancellationToken? cancellationToken})` that returns a `Future` and receives the token of the call it authenticates.
- Error classes end in `Exception`. Their `cause` is a plain field, for example `NetworkException(cause:)`, because Dart has no built-in exception chaining. The root exception class is sealed.
- `Client`, `DefaultApiClient` and `AbstractApiClient` take an extra trailing `http.Client`, which lets you supply your own.
- `BaseApi` and the serializers expose public helpers, because Dart has no visibility between libraries other than private-to-library.
- Server URLs are the top-level constants `server0`, `server1` and so on, with `allServers`; `serverByName(name)` returns the server an OpenAPI 3.2 document names (`ArgumentError` for an unknown name), and a server without a name has the empty string as its `name`.
- Builder setters name their parameter `val`.
- `TraceContextUtil.propagator` is a registration hook that you set if you want trace headers, because Dart cannot detect an optional OpenTelemetry dependency at run time.
- The call hook is `CallHook` with `start(CallInfo info, Map<String, String> headers)` returning a `CallObserver?`, whose `finish(CallOutcome outcome)` is called once when the call has ended; `chainCallHooks(List<CallHook>)` combines several. Set it with `ConfigurationBuilder.callHook(hook)` or with the `callHook:` argument of `Client` and `Client.withToken`. `CallInfo` carries `operationId` (as written in the spec), `method`, `urlTemplate`, `url`, `serverAddress` and `clock` (the clock the client was built with); `CallOutcome` carries `statusCode` (0 when no response arrived), `headers` (a `ResponseHeaders`, `null` when no response arrived), `error` and `duration` (on the client's clock, from the moment `start` returns to the moment the outcome is known, before `finish` runs; the time `start` itself takes is not counted).
- **Retry notification.** `RetryObserver` is a `CallObserver` with one more method, `retry(RetryInfo info)`; a hook that returns one is told of each retry before its wait. `RetryInfo` carries `attempt` (1 for the first send), `delay` (a `Duration`), `statusCode` (0 when no response arrived) and `error` (`null` when a status caused the retry). It is a second interface, so an observer that implements `CallObserver` keeps compiling (D451).
- OpenTelemetry is a recipe, not a shipped adapter: the `opentelemetry` package is pre-1.0, offers no histogram, its SDK counter records nothing and Dart cannot declare an optional dependency. The generated README holds the recipe, `OpenTelemetryCallHook`, which records one span per call and hands the request count and the duration in seconds to two functions you supply; the generated test suite compiles and runs that same text.
- An absent optional server description is an empty string, not `null`. It never goes on the wire.
- Testing your code: `abstract interface class <Group>ApiInterface` in the group file and `ClientInterface` in `client.dart`. `BaseApi` is public, so the implicit interface of the class would force a fake to implement its members; the explicit interface avoids that. A fake implements the interface and forwards `noSuchMethod`. The tests read the source files, because Dart has no run-time reflection.
- With `generateExamples` on, the package ships `examples/quickstart.dart`, an `async main` that imports the package by its own name, builds a client with `Client.withToken` from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` (a missing variable throws a `StateError`), calls the example operation and closes the client in a `finally` block. `make examples` runs `dart analyze --fatal-warnings --fatal-infos` over `examples/`, and `make examples-run` runs it with `dart run`. The README Usage fence is the quickstart's statements.
- `REFERENCE.md` lists every operation with an example that passes what the operation requires (D970). A value no example can make up, such as a file or a string with a pattern, is an argument of the example's function, and a deprecated operation has its deprecation text instead of a call. The examples are compiled with the fences of the README. With `codeSamples` on, the same calls are also written to `code-samples.overlay.yaml`, an OpenAPI Overlay that adds them to the document as `x-codeSamples`.
- The reason, the replacement, the version and the removal date of a deprecated operation, read from `x-speakeasy-deprecation-message`, `x-speakeasy-deprecation-replacement` and `x-ms-deprecation`, are in the message of `@Deprecated`, which the analyzer prints (D971).
- An operation marked `alpha`, `beta` or `preview` by `x-fern-availability` says in its documentation that it is a pre-release (D972). `@experimental` is not used, because it lives in `package:meta`, which the package does not depend on.
- **Three states in a PATCH body (D460).** With `threeStateOptional` on, an optional nullable property of a JSON `PATCH` body is a `PatchValue<T>`: `PatchValue.absent()` (the default), `PatchValue.ofNull()` or `PatchValue.of(value)`. An absent one is not written, a null one is written as `null`, and no optional property of such a body takes its schema default.
- **Operation metadata (D1140).** `CallInfo` also carries `tags`, `summary`, `deprecated`, `security` (a list of alternatives, each a list of `SecurityRequirement(scheme, scopes)`) and `extensions` (each value as JSON text). The doc comment of every operation method shows the tags, the deprecation, the security and the extensions. Dart has no annotation that is readable at run time, so there is none. A hook refuses a call by throwing from `start`.

### Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In Dart a clock extends `Clock` (`now()`, `elapsed()` and `sleep(duration)`) and is passed as the client parameter `clock`; the default is `SystemClock()`, and `jitter(false)` on the transport options builder turns jitter off. `Clock.schedule(duration, action)` runs `action` after `duration` and returns a function that cancels it, `CallOutcome` has a `duration` field, measured on the client's clock from the moment `start` returns to the moment the outcome is known, before `finish` runs, and `CallInfo` has a `clock` field, the clock the client was built with. The `connectionTimeout` of `HttpClient` stays on real time.

```dart
class FixedClock extends Clock {
  @override
  DateTime now() => fixedWallClock;

  @override
  Duration elapsed() => Duration.zero;

  @override
  Future<void> sleep(Duration duration) async {}
}

final client = Client.withToken(
  host: 'https://api.example.com',
  accessToken: 'your-token',
  transportOptions: TransportOptionsBuilder().jitter(false).build(),
  clock: FixedClock(),
);
```

Ordered multipart bodies (OpenAPI 3.2, D287). A multipart request body whose schema is an array, or that declares `itemSchema`, takes one ordered `List` argument typed by the item schema, with no wrapper type. Part `i` is sent with the Content-Type and headers of `prefixEncoding[i]`, and every later part with `itemEncoding`. A part has no `name` in its Content-Disposition. An encoding one level inside a part is supported: the part is sent as a multipart body of its own, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list, and a binary property of a named nested body is sent as base64 text in that JSON form.

A multipart part whose Encoding Object lists several content types, or a range, takes an optional `<part>ContentType` argument (for example `imageContentType`) that is checked against that list before it is sent as the part's Content-Type. A multipart part header that the document does not fix takes an optional `<part><Header>` argument (for example `noteXNoteId`) that is sent after the fixed headers when it is set, and refused when it holds a line break or control character.

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/kaminoid/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`) and the final headers, which it can read and replace, and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the response headers (none when no response arrived) and the error the caller receives (none on success). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `CallHook` is the name to look for in this SDK.

```dart
class SourceHook implements CallHook {
  @override
  CallObserver? start(CallInfo info, Map<String, String> headers) {
    headers['X-Source'] = 'nightly-job';
    return null;
  }
}

final client = Client.withToken(
  host: 'https://api.example.com',
  accessToken: 'your-token',
  callHook: SourceHook(),
);
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Logging every call

The SDK logs nothing unless you add the logging hook: `Client(authenticator: authenticator, callHook: LoggingCallHook())`. It writes to the logger `petstore_client` of `package:logging`, or to one of your own with `LoggingCallHook(logger)`; the fields are a map in the `object` of the record.

A call then writes one `FINE` record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one `WARNING` record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). At level `FINEST` it also writes the names of the headers, never their values. The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.requestBodySize`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `chainCallHooks`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect `package:logging` to OpenTelemetry in your application. The decision is D1123 in [decisions](../decisions.md).

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options are `timeout`, `headers`, `omitHeaders`, `maxRetries`, `rawBody`, `rawQuery`, `requestUrl`, `shouldRetry` and `cancellationToken` (D208, D405, D961, D966, D1101). `requestUrl` runs one call against a URL that a server returned; it is not a way to reach another region, because the credential stays at the origin of the base URL.

```dart
final eu = Client.withToken(host: 'https://eu.api.example.com', accessToken: 'eu-token');
final us = Client.withToken(host: 'https://us.api.example.com', accessToken: 'us-token');
```

Call `close()` on each when you are done.

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#normalising-the-specification)). A schema renamed to `Animal` is generated as `lib/src/models/animal.dart`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `...WithHttpInfo` variant that returns the status code, the response headers (a `ResponseHeaders` with lower-cased names), the raw body and the decoded data. `headers.value(name)` returns the first value of a header, or `null` when it is absent; `headers.values(name)` returns a list of every value in order, nothing is joined, so `values('set-cookie')` holds every cookie. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A live response object is exposed only for a binary response: its operation returns a `ByteStream` that carries the status code and the headers, and `...WithHttpInfo` returns it in `data` with an empty `rawBody`. To see or change what goes over the wire, use the call hook above or the transport you supply. An operation whose name is a reserved word, such as `enum_`, drops the underscore in the derived names (`enumWithHttpInfo`). A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type (D295), read the same way from the error's response headers, and an operation whose success response declares several media types with different schemas gets one extra method per non-primary type, named by the suffix table (`getPetPhotoJpeg` and `getPetPhotoPng` beside `getPetPhoto`, D294).

```dart
final result = await client.pet.addPetWithHttpInfo(pet);
final status = result.statusCode;
final etag = result.headers['etag'];
final raw = result.rawBody;

try {
  await client.pet.addPet(pet);
} on ApiException catch (e) {
  print('${e.statusCode} ${e.responseHeaders} ${e.responseBody}');
}
```

### Streaming

An operation whose success response is binary returns a `Future<ByteStream>` that completes when the response headers arrive; the body is read as the stream is consumed, so a large download never has to fit in memory. When another success status of the operation answers with JSON, the method returns the union of the success bodies instead, read in full, and its binary member holds the bytes (D1067). `ByteStream` is a single-subscription `Stream<List<int>>` with `statusCode`, the `headers`, `bytesDelivered`, an idempotent `close()` that aborts the connection instead of draining it (cancelling the subscription closes it too), and `readAll()`, which reads the rest into memory and leaves the stream closed. Its string form shows only the status code and the bytes delivered.
An operation whose success response is binary returns a `Future<ByteStream>` that completes when the response headers arrive; the body is read as the stream is consumed, so a large download never has to fit in memory. `ByteStream` is a single-subscription `Stream<List<int>>` with `statusCode`, the `headers`, an idempotent `close()` that aborts the connection instead of draining it (cancelling the subscription closes it too), and `readAll()`, which reads the rest into memory and leaves the stream closed. Its string form shows only the status code and the bytes delivered.

`package:http` exports a class named `ByteStream` too, so a file that imports `package:http/http.dart` without a prefix and this package meets an ambiguous name; import one of them with `as`.

The transport gains one optional capability, `StreamingApiClient.sendStreaming`, next to the buffered `sendRequest`. It is a second interface that the SDK checks at call time, as the capability interfaces `RetryingApiClient` and `AdmittingApiClient` already are, and not a default method on `ApiClient`: Dart does not inherit a default body into a class that `implements` the interface, so a default would stop every existing custom transport from compiling. A transport that does not implement it keeps serving buffered calls, and a stream call through it throws an `UnsupportedError` naming the transport. `DefaultApiClient` implements it on both the `dart:io` and the web transport. `TransportOptions.builder().idleTimeout(ms)` (default 60000, `0` or `null` disables it) bounds the gap between two chunks of the body and raises `NetworkTimeoutException`; the call `timeout` stops at the headers. A connection reset or a body shorter than its `Content-Length` raises `StreamException`, a `NetworkException` with status 0. `client.close()` cancels the open streams, and the next read of each raises the `StateError` of a closed client.

An operation whose request body is raw binary takes a `BodySource`, made with `BodySource.of(bytes)`, `BodySource.ofFile(path)`, `BodySource.fromFactory(factory)` or, for a stream that can be read once, `BodySource.once(stream)`. The body is read as it is sent and never buffered: a known length goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is opened again for a retry and for a 307 or 308; a single-use body is never retried and a 307 or 308 is refused with `Refusing to replay a streamed request body`. A Dart stream cannot be closed, so the SDK reads a stream you pass to `once` to its end and cancels it only when the request is abandoned. `BodySource.ofFile` takes a path and is not available in the browser, where the transport also has to collect the body before sending it. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

### JSON Lines, JSON text sequences and server-sent events

An operation whose success response is JSON Lines, a JSON text sequence (`application/json-seq`), a `multipart/mixed` that declares an item schema (one item per part) or `text/event-stream` has no buffered method and no `WithHttpInfo` variant. It has `<operation>Stream`, which takes the operation's parameters, its options object and an optional trailing `StreamOptions`, and returns a `Future<JsonLinesStream<T>>` or a `Future<SseStream<T>>` of `ServerSentEvent<T>`; the future completes when the first response headers arrive, and a failure of that request is raised there. Both streams are single-subscription `Stream`s: iterate them with `await for`, and call `close()` (or cancel the subscription) when you stop early. `StreamOptions` is a const class with named arguments (`idleTimeout`, `maxReconnects`, `reconnectDelay`, `lastEventId`, `maxEventBytes`, all in milliseconds or bytes). An SSE stream reconnects with a fresh call (hook, headers and token again) and `Last-Event-ID`; the wait is the server's `retry`, then `Retry-After` on 429, 502, 503 and 504, then `reconnectDelay` doubling to 30 seconds with up to 25% jitter. The item decoder is the model's `fromJson` for a model type and the raw JSON value cast to the type for a primitive; an array or map item type is decoded the same raw way and is not typed element by element. Gzip and deflate bodies are decoded as they arrive.

### Pagination

An operation that returns a list one page at a time has a `<operation>Pages` method beside its plain method, in the class and in the interface. It takes the same parameters in the same order and returns a `Paginator<T, C>` (`T` the item type, `C` the type of the cursor parameter: a string for a token or id cursor, an int for an offset or a page number, and `void` for a list whose next page is named by its `Link` header or by a next URL in its body). `items()` is a `Stream<T>` and `pages()` a `Stream<Page<T, C>>`; `Page` has `items`, `nextCursor` and `result`, the `ApiResult` of that page. Both streams are lazy and send one request per page, never ahead of the reader, so `await for`, `StreamIterator` and `take` read exactly what they need and stopping early leaves nothing to close. The cursor is an optional query parameter, so it lives in the operation's options class, which gains a `withCursor` method for a token, id, offset or page-number operation. A failed page raises its SDK error after the earlier items were delivered and ends the stream, and a repeated cursor or a `Link` or next URL to another origin raises `PaginationException`, a direct child of the root exception. Cancelling a subscription ends the iteration and sends nothing further; to abort the page request that is in flight, cancel the `cancellationToken` of the options, which every page carries, and the stream ends with `CancelledException`.

The styles are the token cursor, the id cursor, the offset, the page number, the `Link` header and the next URL in the body. How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from faker (`faker` ^2.2.0), a test-only dependency. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left empty and `contains` is not applied.

**Browser test.** The SDK has a browser target, and a browser test runs it in headless Chromium against the mock server: `DartBrowserSpec` runs the web client suite (`test/default_api_client_web_test.dart`) compiled to JavaScript and compiled to WebAssembly.

**WebAssembly compile check.** `DartWasmSpec` runs `dart compile wasm` on a probe that imports the package and resolves the web transport, so a clean build proves the web variant pulls in no `dart:io`. It is an instance of the shared WebAssembly spec that every language with a wasm target subclasses. The spec is opt-in and never runs in CI: run it with `-Dwasm.dart=true`.

## Known limits

- Model names: a schema key is named by the shared rule in all twelve SDKs: the whole key in PascalCase, accents removed, `Model` and a hash when no letter or digit is left, and at most 128 characters (D296, [comparison](../comparisons/model-names.md)).
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- A `date` or `date-time` default, alone or inside an array or object default, is applied when a payload leaves the key out but not by the constructor (D225): a Dart parameter default must be a compile-time constant, and `DateTime` has no const constructor.
- The OpenID Connect authenticator checks the nonce, issuer, audience and expiry of the `id_token` but does not verify its signature, by decision D140. Signature verification can be added later without changing the public API, because the discovery document already names the provider's keys (`jwks_uri`).
- Declared-charset decoding handles latin1, ascii, utf-16 and windows-1252 only. Other charsets such as `shift_jis` fall back to lenient UTF-8, because Dart has no multi-charset standard library.
- Bare `number` is a lossy `double` (`format: decimal` is an exact `Decimal`), and `int64` beyond 2^53 is lossy on the web.
- A raw binary upload is sent as it is read, except in the browser, where `fetch` cannot stream a request body and the transport collects the body first, and where a file path is not available.
- A union holding a value that is not one of its variants fails to serialize with a `SerializationException` naming the union. A string result under a binary content type is the decoded body. A deadline that passes while credentials are being obtained is a `NetworkTimeoutException` and the request is never sent.
- SOCKS proxies are rejected.
- Callbacks, webhooks, XML bodies, Link Objects and mutual TLS are out of scope; the generated README lists them under "Not supported". OpenAPI 3.1 support is tracked in epic #96, and 3.2 in epic #49.
- The warnings-fatal `make docs` target is in the generated Makefile but no test runs it.
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. The `threeStateOptional` option adds one for PATCH bodies (D460).
- Operations are asynchronous only, as `Future`s, by decision D111. There is no blocking variant of an operation, because each SDK follows the style of its own language. Call it from your language's async machinery.
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/kaminoid/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.
- A model named `File` does not break the SDK, which writes `io.File` (D254). Your own code that imports the models and `dart:io` unprefixed gets an ambiguous `File`; import `dart:io` with a prefix there. The quickstart, the examples and the tests write `io.Platform`, so a model named `Platform` does not break them. `Directory` is not yet written in a qualified form.
- A property named like its model, such as `AccessToken` in the model `AccessToken`, is generated as `AccessTokenValue` (D268). The JSON name is unchanged.

## Under review

These are ideas from a review of the type mapping against current Dart. None is decided, and none changes what the SDK does today.

- Keep the floor at 3.11. The review found that no Dart release from 3.10 to 3.14 added a date, time, UUID, decimal or duration type to `dart:core`. Using the 3.10 dot shorthands or the 3.13 primary constructors in generated code would need a higher floor and is not a type improvement, so the review recommends against it.
- Decide what `format: date` should be. One option is to keep `DateTime` and document that it is UTC midnight, with a test that a host in a non-UTC zone never shifts the day. Another is an SDK-owned `LocalDate` class, which would be a public API addition that has to match the other eleven SDKs.
- Move the `oneOf` wrappers to sealed classes with pattern matching, which Dart has had since 3.0. The current wrapper cannot be switched exhaustively. This is a public API change.
- The `iso8601_duration.dart` file name is misleading, since it holds protobuf-JSON helpers around `Duration`. The generator's AGENTS file also describes an SDK-owned duration class that does not exist.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. The hook runs in the operation's own zone, after the credential await, so a hook that reads the zone's context sees the caller's span; the base-api tests prove this with a zone value.

A security requirement that names two schemes together (for example a bearer token and an API key) sends the credentials of both; the client must hold both. `multipart/mixed` and other declared multipart subtypes keep their subtype and gain a boundary. `additionalProperties` returns a copy on every read, and `OAuth2TokenManager.stop()` makes later token requests fail with `OAuth2TokenException`.

- **Secrets (D288).** A `format: password` property is a `SecretString` (`lib/src/secret_string.dart`; `toString()` is `***`, `expose()` returns the value). The model codec wraps on decode and calls `expose()` on encode, so the wire bytes do not change. `ApiKeyAuthenticator`, `BasicAuthenticator` and `BearerAuthenticator` hold the credential as a `SecretString` and take a `String` or a `SecretString`.
