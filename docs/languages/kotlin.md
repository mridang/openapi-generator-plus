# Kotlin

The Kotlin generator (`kotlin-plus`, class `BetterKotlinCodegen`) produces a Gradle project that uses the Kotlin Multiplatform plugin with a single `jvm()` target. It sends requests with Ktor and serializes with kotlinx.serialization. This page lists the supported versions, the type mapping, the dependencies, the generator options and the idioms. The shared pipeline is in [how-it-works.md](../how-it-works.md) and the cross-language type table is in [types.md](../types.md).

## Supported versions

| What | Version | Where it comes from |
|---|---|---|
| Kotlin | 2.2.0 | `kotlin("multiplatform") version "2.2.0"` in `build.gradle.kts` |
| JVM | 17 or newer | the generated README; detekt's `jvmTarget` is `17` |
| Android | 8.0 (API level 26) or newer | `KotlinAndroidSpec` checks the JDK calls of the SDK's own jar against that level (D981) |
| Gradle | 8.10 or newer, or 9.x | the generated README; the SDK ships no Gradle wrapper |
| Ktor | 3.5.0 | `build.gradle.kts` |

The build does not pin a JVM toolchain: it uses whichever JDK is on the `PATH`, and only the static analysis targets 17. The floors are written once, in the manifest above. The support policy is the oldest non-EOL runtime, but the JVM 17 floor is an open owner decision: the generator's notes record that JDK 17 is not the oldest supported JDK, and that lowering it would change the toolchain and the pinned plugins, so nothing has been changed.

## Type mapping

| OpenAPI | Kotlin type | Notes |
|---|---|---|
| `string`, `format: date` | `java.time.LocalDate` | JVM only |
| `string`, `format: date-time` | `java.time.OffsetDateTime` | keeps the offset |
| `string`, `format: time` | `java.time.LocalTime` | |
| `string`, `format: duration` | `java.time.Duration` | sent and read as a protobuf-JSON duration string such as `3600s` |
| `string`, `format: uuid` | `kotlin.uuid.Uuid` | only the 8-4-4-4-12 form is read; experimental in Kotlin 2.2, so generated files opt in with `ExperimentalUuidApi` |
| `string`, `format: byte` | `ByteArray` | base64 on the wire |
| `string`, `format: binary` | `BodySource` for a raw request body; `ByteStream` for a response | the response body is read as you consume it and the request body is sent as it is read, see Streaming |
| `string`, `format: uri` | `java.net.URI` | Keeps the text it was built from, so a value is written back byte for byte; it rejects a square bracket in a path, as RFC 3986 does; `uri-reference` and `uri-template` stay `String` |
| `string`, `format: email`, `hostname`, and plain `string` | `String` | no dedicated type |
| `string`, `format: ipv4`, `ipv6` | `String` | the JVM has no address parser that accepts only a literal before Java 22, so the text is kept as given and read strictly: a leading zero, a prefix length, a zone id, brackets, whitespace or the wrong family fails the decode (D146) |
| `integer`, `format: int32` | `Int` | |
| `integer`, `format: int64` | `Long` | |
| `integer`, no format | `Long` | 64 bits, the same as `int64` |
| `number`, `format: float` | `Float` | |
| `number`, `format: double` | `Double` | binary floating point, so not for money |
| `number`, no format, or `format: decimal` | `java.math.BigDecimal` | exact; serialized through a precision-preserving serializer Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). |
| `boolean` | `Boolean` | |
| `array` | `List` | |
| `array` with `uniqueItems` | `Set` | Built as a `LinkedHashSet`. Strings are written in code point order and numbers in numeric order. |
| `object` with `additionalProperties` | `Map` | `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form `object` | `@Contextual Any?` | |
| nullable or optional property | `T?` | an absent key and an explicit `null` read the same; a required and nullable property keeps its key and is written as `null` when unset |
| `enum` | `enum class` | an unknown value fails with `SerializationException`; a `$ref` to an enum with a `default` next to it starts at that member, whether the model is built or decoded without the key |
| `oneOf`, `anyOf` | a wrapper class | see Idioms |
| file upload and download | `BodySource` upload (a multipart file part is one too), `ByteStream` download | same as `binary` |

A schema named `Error` is generated as `ModelError`.

A `prefixItems` tuple, such as `[number, number, string]`, is generated as a data class with one property per item, named `item0`, `item1` and so on, or by the item's title when that is a plain identifier unique in the tuple. It is read and written as a JSON array of exactly that many elements, in index order. A shorter or longer array is refused with a `SerializationException`, so the length is part of the contract. A data class is used rather than `Pair` or `Triple`, which stop at small arities and have no names.

## Dependencies

| Dependency | Why |
|---|---|
| `ktor-client-core`, `ktor-http` 3.5.0 | the HTTP client API and the `Url` type |
| `ktor-client-cio` 3.5.0 (JVM source set) | the default HTTP engine |
| `kotlinx-serialization-json` 1.11.0 | JSON encoding and decoding |
| `kotlinx-coroutines-core` 1.11.0 | every operation is a `suspend` function |
| `kotlinx-datetime` 0.7.0 | declared in the manifest but not imported by any generated source file today |
| `opentelemetry-api` 1.62.0 (compile only) | W3C trace context when OpenTelemetry is on the class path, and the `OpenTelemetryCallHook` adapter in the JVM source set |
| `org.brotli:dec` and `zstd-jni` (optional at run time) | decoding `br` and `zstd` responses; they are not declared in the main dependencies, so add them yourself to enable those encodings |

The generated project also configures ktlint, detekt, Kover and Dokka, and tests run on `kotlin-test-junit5` against a hand-written fake Ktor engine (no mock library); none of those are runtime dependencies.

## Generator options

| Option | Default | Effect |
|---|---|---|
| `invokerPackage` | `org.openapitools` | root Kotlin package |
| `apiPackage` | `<invokerPackage>.api` | package of the API classes, their options and `BaseApi` |
| `modelPackage` | `<invokerPackage>.model` | package of the model classes |
| `sourceFolder` | `src/main/kotlin` | source directory |
| `groupId` | the invoker package | Gradle group |
| `artifactId` | last segment of the invoker package plus `-client` | project and artifact name |
| `artifactVersion` | `1.0.0` | project version; defaults to `info.version` when that is a Maven version |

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

## Idioms

- **Sharing a client (D201).** One `Client` (and the `DefaultApiClient` under it) is safe to share across threads and coroutines: build it once and use it everywhere, and each call gets the response to its own request. Per-call state lives in the call and the Ktor client pools the connections.
- **Errors.** Failures derive from the root exception and, for HTTP failures, from `ApiException` with `statusCode`, the headers, the body, `requestMethod` and `requestPath` (without the query string). `NetworkException` and `NetworkTimeoutException` mean no response arrived. Caller mistakes raise `IllegalArgumentException`.
- **Retries.** Up to two retries by default (`TransportOptions.maxRetries`, `0` turns them off), after a network error before any response and after 408, 409, 429 and 5xx except 501. The wait starts at 0.5 seconds, doubles up to 8 seconds, loses up to 25% to jitter and is replaced by `Retry-After` (at most 60 seconds). Retries share the end-to-end timeout, which defaults to 10 000 ms, and a timeout itself is never retried.
- **Response decoders.** `TransportOptions.builder().contentDecoder(name, decoder)` registers a decoder (`(ByteArray) -> ByteArray`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205).
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `requestContentType` argument takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes. An operation whose success response declares several media types with different schemas also gets one extra method per non-primary type, named by the operation and the type suffix (`getPetPhotoJpeg` for `image/jpeg`), which sends only that type in `Accept` (D294).
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`setPetAvatar`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`setPetAvatarJpeg` for `image/jpeg`, `setPetAvatarPng` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. An OAuth2 client-credentials or password authenticator requests and caches its token per scope set, so a call to such an operation is sent with a token for those scopes (D279).
- **Response size.** `TransportOptions` takes `maxResponseBytes` (off by default): a buffered response whose body, raw or decompressed, passes it fails with `ResponseTooLargeException` (D138).
- **Idempotency key (D450).** `TransportOptions.builder().idempotencyHeader("Idempotency-Key")` (default `null`, no key) names the header that gets one generated UUID version 4 on every call whose method is not `GET`, `HEAD`, `OPTIONS` or `TRACE`, unless a default or per-call header of that name, in any letter case, is already there. The key is set before the call hook starts, and every retry, redirect hop (also to another origin) and replay after a `401` repeats it. A name that is not a valid HTTP header name fails in the setter with `IllegalArgumentException`. A custom `ApiClient` names the header through the interface property `idempotencyHeader`, which is `null` unless overridden.
- **SDK version (D409).** `Client.VERSION` is the version of the SDK, the one the default `User-Agent` and the telemetry scope carry.
- **Path of a decode error (D452).** The message of a `SerializationException` for a value inside a body ends with its path, for example `(at items[2].price)`. A required property that is missing is reported at the object it is missing from, whose path the message ends with after naming the property. A key that does not decode is a failure of its map.
- **Cancellation.** Every operation is a `suspend` function, so cancelling the coroutine (or using `withTimeout`) aborts the request and raises `kotlinx.coroutines.CancellationException`, never `NetworkTimeoutException`. `TransportOptions.builder().cancellationToken(job)` sets a client-level `kotlinx.coroutines.Job`: cancelling it cancels every call of the client in flight, and refuses later ones, with a `CancellationException` whose message is `The call was cancelled`; it is merged with the caller's coroutine, so either one cancels the call (D202). It covers a streamed body for its whole life: cancelling it while the body is open aborts the connection, and the next read raises the same error.
- **Line length.** Generated projects switch ktlint's `max-line-length` rule off, by owner decision, so a long generated line is not a lint failure. Only that rule is off. A schema named like a library type the generated code imports by name (`Duration`, `URI`, `LocalDate`, `Uuid` and so on) takes the `Model` prefix, so the import does not hide the model.
- **Secrets (D288).** A `format: password` property or parameter is a `SecretString` (its `toString` is `***`, `expose()` returns the value). A model constructor takes a `SecretString`, so a caller writes `SecretString("value")`; Kotlin has no setter to overload. The `@Contextual` serializer of `ObjectSerializer` writes and reads the plain JSON string, so the wire bytes do not change. `ApiKeyAuthenticator`, `BasicAuthenticator` and `BearerAuthenticator` hold a `SecretString` and have a secondary constructor for it beside the `String` one.
- **Authentication.** Basic, bearer and API key authenticators, plus OAuth 2 and OpenID Connect. Every credential is the first of three: the argument you pass, then an environment variable read once when the authenticator is built (an empty value counts as unset), then, for a bearer token or an API key, a `tokenProvider` or `apiKeyProvider` lambda that is called on every request. A credential found in none of them fails with `IllegalArgumentException` naming the variable, where the authenticator is built. `BearerAuthenticator`, `ApiKeyAuthenticator` and `BasicAuthenticator` read `{PREFIX}_TOKEN`, `{PREFIX}_API_KEY`, and `{PREFIX}_USERNAME` with `{PREFIX}_PASSWORD`. The authenticator generated for each security scheme reads the variable of its own scheme, `{PREFIX}_{FIELD}`, or `{PREFIX}_{SCHEME}_{FIELD}` when two schemes have a field of the same name, for every field including an OAuth 2 client id and secret; the generated README lists them. `{PREFIX}` is the `envVarPrefix` option. `Client.withToken(host, accessToken = null)` reads `{PREFIX}_TOKEN`. **Credentials per scheme.** `Client(host, <scheme> = ..., transportOptions)` takes one optional credential per distinct security scheme, named after the scheme in camel case (a Kotlin keyword is back-quoted) and typed as that scheme's authenticator. Each operation uses the credential of the first scheme its spec lists that you passed, and an operation none of whose schemes you passed falls back to the authenticator of `Client(authenticator)` when there is one and is otherwise sent without a credential; an operation declared `security: []` never sends one. There is no per-call scheme override, so the `<Operation>Options` classes carry no `auth`.
- **Security scheme metadata (D190).** A security scheme marked `deprecated: true` gets a sentence saying so in its generated authenticator's doc comment (no deprecation attribute), and a scheme that declares `oauth2MetadataUrl` exposes that URL on its authenticator as the companion `const val METADATA_URL`; it is not fetched.
- **Device authorization (D191).** A scheme with a `deviceAuthorization` flow gets an `OAuth2DeviceAuthorizationAuthenticator`: the suspending `requestDeviceAuthorization()` returns the nested data class `OAuth2DeviceAuthorizationAuthenticator.DeviceAuthorization` with the user code and verification URI to show, and the suspending `pollForToken(authorization)` delays the interval between polls until the user approves it.
- **HTTP Digest (D192).** A `type: http, scheme: digest` scheme gets a `DigestAuthenticator(host, username, password)`, reading `{PREFIX}_USERNAME` and `{PREFIX}_PASSWORD` like `BasicAuthenticator` (the per-scheme class reads its scheme's variables); a bad credential fails with `IllegalArgumentException`. The first request goes without credentials, `BaseApi` answers the 401 `WWW-Authenticate: Digest` challenge (through the `internal` `authorization` and `acceptChallenge` members) and replays the request once (buffered and streaming), and later requests carry the answer up front with the nonce count incremented. MD5 and SHA-256 come from the JDK's `MessageDigest`; no dependency was added. Negotiate is not supported.
- **Immutability.** Models are `data class`es with `val` properties; copy them with `copy(...)`.
- **Unions.** A `oneOf` or `anyOf` model is a wrapper class holding the decoded variant in `actualInstance`, with a hand-written serializer that dispatches on the discriminator when there is one. Equality compares the held variants. Each variant has a `from<Variant>(value)` factory on the companion object, an `is<Variant>` property and an `as<Variant>()` function that returns the variant or `null` (a variant that is a generic type, such as `List<String>`, has only the factory, because the type is erased at run time). An operation with several `2xx` responses returns a union decoded by the status that arrived.
- **Argument order.** The arguments follow the shared order in [how it works](../how-it-works.md): the path parameters, then the required arguments (a required body, a required Options object), then the optional ones, each group in spec order. A required Options object therefore comes before an optional body, so pass the body by name or in that position.
- **Optional arguments.** Optional parameters use Kotlin default arguments. Every operation takes an options object, also one with no parameters and no security, and per-call `timeout`, `headers`, `maxRetries`, `rawQuery` (D208) and `rawBody` (D405) go in it; an operation with nothing of its own gets an options object that holds only those five. The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- **Undocumented fields and endpoints (D405).** `rawBody: Map<String, Any?>? = null` on every options class (kept by `copy`) is merged into the top level of a JSON object body after the documented properties, in the order of the map; an equal key replaces the documented value in place, an operation with no request body sends the map as the whole body, and a body that is not a JSON object (form, multipart, binary, list or scalar) is refused before anything is sent with `IllegalArgumentException("rawBody can only be added to a JSON object body")`. `suspend fun Client.request(method, path, query = null, headers = null, body = null, options: RequestOptions? = null): ApiResult<Any?>` sends any request through the base API pipeline (the client's authenticator, default headers, call hook with the operation id `request`, retries, redirects, timeout, typed errors, coroutine cancellation) and returns the decoded JSON as `data`; `RequestOptions(timeout, maxRetries, credentialOrigins)` is the public type of its trailing argument. An unknown method or a path that neither starts with `/` nor is an absolute http or https URL is refused with `IllegalArgumentException`. An absolute URL is sent as written. It carries the client's credential only when its scheme, host and port are those of the base URL or of an origin given with `RequestOptions(credentialOrigins = listOf("https://files.example.com"))`; to any other origin the request goes out without it (D950). `request` is a member of the `Client` class and not of `ClientInterface`, because an interface member with default arguments would add a `DefaultImpls` class to the public API.
- **Typed response headers.** An operation whose success response declares headers also gets a `<Operation>ResponseHeaders` class next to its `<Operation>Options` class, with one nullable property per declared header, and `<Operation>ResponseHeaders.from(result.headers)` reads them from an `ApiResult` in their declared types, raising `SerializationException` for a value that does not parse (D168). A declared `Set-Cookie` header is a `List<String>` of every cookie line. A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type, read the same way from the error's response headers (D295).
- **Raw responses.** Every operation has a `*WithHttpInfo` variant returning an `ApiResult`.
- **Constraint validation (D189).** `Configuration.builder().validateConstraints(true)` (default off, read as the `validateConstraints` property) checks every request body that is a model or a list of models, and the models it holds, against `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` before anything is sent, and throws `IllegalArgumentException` with `Invalid request body: <path> <rule>` (for example `tier.level must be greater than or equal to 0`). Lengths count code points, a pattern is searched with `Regex` (the JVM engine) and skipped when it does not compile; the checks live in the `internal object ConstraintValidator`.
- **Call hook.** `CallHook` (a `fun interface` with `start(info, headers): CallObserver?`), `CallObserver` (`finish(outcome)`, and `retry(info)` with an empty default body, told before the wait of each retry with a `RetryInfo` data class of `attempt`, `delay` (`java.time.Duration`), `statusCode` and `error`, D451), `CallInfo` and `CallOutcome` (data classes; `CallOutcome.duration` is measured on the client's clock: the start is read right after the hook's `start` returns, so the hook's own time is excluded, and the end is read before the observer's `finish` runs; the duration includes building the request, authentication, retries, backoff and reading the body, and a call refused before the hook starts has no observer) and `CallHook.chain(...)` are in the common source set; set the hook with `Configuration.builder().callHook(hook)` or the `callHook` argument of the `Client` constructors and factories. Both functions are plain, not `suspend`, and run inline on the calling coroutine, so they must not block. The optional `OpenTelemetryCallHook.create()` and `create(openTelemetry)` live in the JVM source set and need `opentelemetry-api` on the class path; the SDK core imports no OpenTelemetry type except in `TraceContextUtil`.
- **Streaming.** An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream` from the one `suspend` operation method (there is no second method), and `...WithHttpInfo` returns `ApiResult<ByteStream>` with an empty `rawBody`. When another success status of the operation answers with JSON, the method returns the union of the success bodies instead, read in full, and its binary member holds the bytes (D1067). A `ByteStream` has `statusCode`, the lower-cased `headers`, `suspend fun read(buffer)`, a cold `chunks(): Flow<ByteArray>` that closes the stream when the collection ends, `suspend fun readAll()` that reads the rest and leaves the stream closed, an idempotent `close()` that aborts the connection instead of draining it, and a `toString()` that shows only the status and the bytes delivered. The transport gets `suspend fun ApiClient.sendStreaming(method, url, headers, body)`, which returns an `ApiStreamResponse` (status, headers, open `ApiStreamBody`); the per-call `timeout` and `maxRetries` reach it through the same coroutine context as `sendRequest`, and its default implementation throws `UnsupportedOperationException` naming the transport, so an injected `ApiClient` that only implements `sendRequest` keeps working for buffered calls. `DefaultApiClient` runs the buffered call's header phase (retries, redirects, the end-to-end `timeout`, the header rules) and stops there: the `timeout` ends at the response headers, `TransportOptions.builder().idleTimeout(millis)` (default 60 seconds, `0` or `null` disables) bounds the gap between two reads of the body and raises `NetworkTimeoutException`, and nothing is retried after the first body byte. A non-2xx status raises the usual typed error with its body read up to 64 KiB. A reset, or a body shorter than its `Content-Length`, raises `StreamException` (a `NetworkException`, status 0). Cancelling the calling coroutine aborts the stream and raises `CancellationException`. `client.close()` cancels the streams still open; their next read raises `IllegalStateException` ("ApiClient has been closed and can no longer send requests"). Uploads are unchanged.
- **JSON Lines, JSON text sequences and server-sent events.** An operation whose success response is `application/x-ndjson`, `application/jsonl`, `application/jsonlines`, `application/json-seq` (and its `+json-seq` types), a `multipart/mixed` that declares an item schema (one item per part) or `text/event-stream` has no buffered method and no `WithHttpInfo` variant. It has a `suspend fun <operation>Stream(...args, options, streamOptions: StreamOptions? = null)` returning `JsonLinesStream<T>` or `SseStream<T>`, each a class with `statusCode`, `headers`, a cold `items()` (`events()` for `SseStream`) that is a `Flow`, `suspend fun next()` that returns `null` at the end, an idempotent `close()` and a redacted `toString()`; the flow closes the stream when its collection ends. `ServerSentEvent<T>` is a data class (`id`, `event` defaulting to `message`, `data`, `retry`, `raw`). `StreamOptions` is a class with nullable named arguments (`idleTimeout`, `maxReconnects`, `reconnectDelay`, `lastEventId`, `maxEventBytes`; milliseconds and bytes). The parser follows the WHATWG grammar (`EventStream.kt`), a decode failure is a `SerializationException` naming the 1-based line (JSON Lines), and the generator option `sseTerminator` ends a feed on a named data value. An event stream reconnects after a clean end, a network error or an idle timeout with fresh headers and `Last-Event-ID`, up to `maxReconnects` times in a row (5; 0 for a request with a body; `-1` unlimited), waiting the server's `retry` value, else `Retry-After` on 429, 502, 503 and 504, else `reconnectDelay` doubling to 30 seconds with jitter (a coroutine `delay`, so cancelling the collector ends the wait); an event named `error` raises `ApiException`, and a 204, a 4xx, a response that is not `text/event-stream`, a cancellation or `client.close()` never reconnects. The per-call `idleTimeout` reaches `sendStreaming` through the `CallSettings` coroutine context, like `timeout` and `maxRetries`.
- **Uploads.** An operation whose request body is raw binary takes a `BodySource` (a class in the SDK package) in every signature (the operation, `...WithHttpInfo`, the `...ApiInterface` and the client): `BodySource.of(bytes)`, `BodySource.ofFile(path)`, `BodySource.fromSupplier(length) { stream }` and `BodySource.fromFlow(length) { flow }` are replayable (the `length` is optional), `BodySource.once(stream)`, `BodySource.once(channel)` (a Ktor `ByteReadChannel`) and `BodySource.once(flow)` (a `Flow<ByteArray>`) are single use, each with an optional `length`. The transport sends the body as a Ktor `WriteChannelContent` that is written as it is read, so a known length is `Content-Length` and an unknown length is chunked, and nothing is buffered. A replayable body is read again for a retry (a network error is retried only for an idempotent method, as for a buffered body) and for a 307 or 308 redirect; a single-use body is never retried and a 307 or 308 raises `ApiException` with `Refusing to replay a streamed request body`. The SDK never closes a stream or a channel you pass to `once` and closes what it opened itself from a file or a factory. `BodySource.chunks()` is the cold `Flow<ByteArray>` a custom `ApiClient` reads the body with. It is replayed for a retry, a 307 or 308 redirect or a 401 token refresh only when every file part is replayable; a single-use part is never retried, and a redirect that needs the body again raises `Refusing to replay a streamed request body`. `toString()` shows the kind and the length, never the content or the path. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable. A multipart part whose Encoding Object lists several content types takes an optional `<part>ContentType` option, which must be one of the listed types or the call raises `SerializationException` (D297). A multipart part header that its Encoding Object does not fix takes an optional `<part><Header>` option, sent after the fixed headers, and a value with a line break or control character raises `SerializationException` (D298).
- **Pagination.** A GET list that the shared detector finds paged (a token cursor or id cursor query parameter, an offset or page-number query parameter, a `Link` header declared on the response, or a next URL in the body; D123, D124) has `fun <operation>Pages(...args, options)` beside its plain method, in the class and in the `...ApiInterface`. It is a plain function, not `suspend`, and returns `Paginator<T, C>` (`T` the item type, `C` the cursor type, `Unit` for a list followed by a URL), a class that is not a `Flow` (a `Flow` is not stable for inheritance) with two cold flows: `items(): Flow<T>` and `pages(): Flow<Page<T, C>>`. `Page<T, C>` has `items`, `nextCursor` (null on the last page, always null for `Link`) and `result` (the `ApiResult` of the page). The cursor is an optional query parameter, so it lives in the `<Operation>Options` class, whose internal `copy(...)` (generated for a paged operation only) gives each page its own cursor and leaves the caller's options untouched. The function sends nothing; every collection builds its own state, so a second collection starts again, a page is an ordinary `...WithHttpInfo` call, and a failed page raises from the collection after the earlier items were delivered. An id list ends when a declared `has_more` is false, an offset list advances the offset by the items received and a page-number list counts pages, and both end on an empty page or a false `has_more`; a next URL list takes the URL in the body of each page and follows it only within the origin of the client, as a `Link` list does. A cursor equal to the one just sent, or a `Link` that points back at the page just read or leaves the origin of the client, delivers the page it came with and raises `PaginationException` (a direct child of the root exception, not an `ApiException`). A `Link` page is requested through a private `<operation>Page(...args, pageUrl)` that replaces the path with the absolute URL, so authentication, retries and the call hook apply; `LinkHeader` (internal) parses RFC 8288. Cancelling the collector (`take`, `first`, a cancelled coroutine) aborts the page request in flight and is never reported as a timeout.
- **Closing.** `Client.close()` is graceful and idempotent: a request already in flight finishes, the transport the SDK created is released after the last one, a later request fails with `IllegalStateException` ("ApiClient has been closed and can no longer send requests"), and a Ktor client you supplied is never closed.
- **Construction and decoding.** A model constructor never validates or raises, whatever the value (an out-of-range number, an out-of-pattern string, an empty collection). A payload is checked only when it is decoded: a required property that arrives as `null` or is missing, and an enum string outside the declared set, fail with `SerializationException`.
- **Cookie parameters.** A cookie value is sent as given when every character is a legal RFC 6265 cookie-octet, and otherwise the call fails with `IllegalArgumentException` before anything is sent. The message says to percent-encode the value first, which is yours to do: `%` is a legal cookie-octet, so a value you encoded goes out unchanged. A cookie carried as `content` is serialised by the SDK and percent-encoded, since you pass an object rather than text.
- **Custom transport.** `TransportOptions.builder().httpClient(myKtorClient)` sends requests through your own Ktor `HttpClient`; combining it with `proxy`, `caCertPath` or `verifySsl(false)` fails at `build()`.
- Testing your code: `<Group>ApiInterface` (`...Interface.kt` per group) and `ClientInterface : AutoCloseable` with `val` per group; `Client` keeps the concrete type through a covariant `override val`. The default values of the parameters live on the interface, so the class overrides drop `= null`, and the forms without the server live on the interface as methods with bodies, not on the class. The tests rely on Kotlin 2.2 compiling interface bodies as JVM default methods so a `Proxy` can run them.
- With `generateExamples` on, the project ships `src/examples/kotlin/<package>/examples/Quickstart.kt`, a `main` that builds a client from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN`, calls the example operation inside `runBlocking` and closes the client with `use`. `build.gradle.kts` adds `src/examples/kotlin` as a `jvmTest` source root and to the detekt sources, so `make examples` (`gradle compileTestKotlinJvm`) builds it, ktlint and detekt check it, and it never ships in the jar; `make examples-run` runs it with the `runQuickstart` task.
- `REFERENCE.md` lists every operation with an example that passes what the operation requires (D970). A value no example can make up, such as a file or a string with a pattern, is an argument of the example's function, and a deprecated operation has its deprecation text instead of a call. The examples are compiled with the fences of the README. With `codeSamples` on, the same calls are also written to `code-samples.overlay.yaml`, an OpenAPI Overlay that adds them to the document as `x-codeSamples`.
- The reason, the replacement, the version and the removal date of a deprecated operation, read from `x-speakeasy-deprecation-message`, `x-speakeasy-deprecation-replacement` and `x-ms-deprecation`, are in the message of `@Deprecated` and in the `@deprecated` tag of the KDoc (D971).
- An operation marked `alpha`, `beta` or `preview` by `x-fern-availability` says in its documentation that it is a pre-release (D972). `@RequiresOptIn` is not used, because it stops the build of every caller until they opt in.
- `setTokenParams(Map<String, String>)`, `setTokenListener((suspend (OAuth2Token) -> Unit)?)`, `restoreToken(OAuth2Token)` and `suspend revokeToken(revocationUrl)` are on every OAuth2 authenticator that asks for tokens and on the OpenID Connect one (D951 to D953). An exception the listener throws is thrown by the call that obtained the token. `expiresAt` is `null` when the server gave no lifetime.
- `OAuth2TokenManager.stop()` ends the manager: a later token request throws `OAuth2TokenException` with the message "The token manager has been stopped." and sends nothing. Stopping twice does nothing.
- **Operations named after a keyword.** An operation whose method name would be a Kotlin keyword takes the suffix `Value` (`for` becomes `forValue`), because ktlint refuses a function name that starts with an underscore. Only the method is renamed; its classes keep the operation's name (`ForOptions`), as in every SDK.
- **Three states in a PATCH body (D460).** With `threeStateOptional` on, an optional nullable property of a JSON `PATCH` body is a `PatchValue<T>`: `PatchValue.absent()` (the default), `PatchValue.ofNull()` or `PatchValue.of(value)`. An absent one is not written, a null one is written as `null`, and no optional property of such a body takes its schema default.

Ordered multipart bodies (OpenAPI 3.2, D287). A multipart request body whose schema is an array, or that declares `itemSchema`, takes one ordered `List` argument typed by the item schema, with no wrapper type. Part `i` is sent with the Content-Type and headers of `prefixEncoding[i]`, and every later part with `itemEncoding`. A part has no `name` in its Content-Disposition. An encoding one level inside a part is supported: the part is sent as a multipart body of its own, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list, and a binary property of a named nested body is sent as base64 text in that JSON form.

## Android

The SDK runs on Android 8.0 (API level 26) and newer ([D981](../decisions.md#d981-kotlin-supports-android-80-and-ships-its-shrinker-rules)). It is the jar of the `jvm()` target; there is no separate Android artifact. Below API level 26 the platform has no `java.time` and no `java.util.Base64`. An app needs the `INTERNET` permission, and nothing else for the SDK.

The jar holds the rules for R8 and ProGuard in `META-INF/proguard/<invokerPackage>.pro`, and the Android Gradle plugin applies them to a minified build by itself. They keep the members that `ObjectSerializer` reads by name, the constructors of the optional `br` and `zstd` decoders when the app has those libraries, and they silence the warnings about OpenTelemetry, which is optional. Without them R8 refuses the build because of the missing OpenTelemetry classes, and once those are silenced the app loses the additional properties of its models with no error. Another build tool that shrinks a jar has to be pointed at the file.

`KotlinAndroidSpec` tests this with a small app: it is shrunk with only the rules the jars ship, runs, and has to print what it prints unshrunk; the same app is built to DEX code for API level 26; and the jar is checked for calls that Android 8.0 lacks. The app does not run on a device or an emulator, so that Ktor and the coroutines library work on API level 26 is what those projects state and not something this test shows. In a shrunk app the name of an SDK class in a `toString` or an error message can be a short one.

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/openapi-generator-plus/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`) and the final headers, which it can read and replace, and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the lower-cased response headers (none when no response arrived) and the error the caller receives (none on success). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `CallHook` is the name to look for in this SDK.

```kotlin
val hook = CallHook { info, headers ->
    headers["X-Request-Source"] = "reports"
    CallObserver { outcome -> println("${info.operationId} ended with ${outcome.statusCode}") }
}
val client = Client.withToken("https://api.example.com", "token", callHook = hook)
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options stay `timeout`, `headers`, `maxRetries`, `rawQuery` (D208) and `rawBody` (D405).

```kotlin
val eu = Client.withToken("https://eu.api.example.com", "eu-token")
val us = Client.withToken("https://us.api.example.com", "us-token")
```

### Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In Kotlin a clock implements `Clock` (`now()`, `markNow()` and `suspend fun sleep(duration)`, on `kotlin.time`) and is set with `TransportOptions.builder().clock(...)`; the default is `SystemClock`, and `jitter(false)` on the same builder turns jitter off. Kotlin 2.2 still marks `kotlin.time.Instant` experimental, so code that implements a clock opts in with `@OptIn(ExperimentalTime::class)`. `CallInfo` has a `clock` property, the clock the client was built with (`SystemClock` by default); a hook that needs the start of a call takes its `markNow()` from `info.clock` when it starts, and a hook that reports a duration reads `CallOutcome.duration`. The idle timeout that `readWire` applies to a streamed body is read on the same clock: a clock that implements the internal `DeadlineClock` expires it on its own time, and any other clock in real time.

```kotlin
val clock = object : Clock {
    override fun now(): Instant = Instant.parse("2026-01-01T00:00:00Z")
    override fun markNow(): TimeMark = TimeSource.Monotonic.markNow()
    override suspend fun sleep(duration: Duration) {}
}
val options = TransportOptions.builder().clock(clock).jitter(false).build()
```

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#renaming-with-a-script)). A schema renamed to `Animal` is generated as `models/Animal.kt`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `...WithHttpInfo` variant that returns the status code, the response headers, the raw body and the decoded data. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A binary response is the one live body, a `ByteStream` (see Streaming); to see or change what goes over the wire, use the call hook above or the transport you supply.

```kotlin
val result = client.pet.addPetWithHttpInfo(pet)
val status = result.statusCode
val etag = result.headers["etag"]
val raw = result.rawBody

try {
    client.pet.addPet(pet)
} catch (e: ApiException) {
    println("${e.statusCode} ${e.responseHeaders} ${e.responseBody}")
}
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from kotest-property (`io.kotest:kotest-property` 5.9.1), a test-only dependency. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left empty and `contains` is not applied.

**Browser test.** The SDK has no browser target, so no browser test runs.

## Known limits

- Model names: a schema key is named by the shared rule in all twelve SDKs: the whole key in PascalCase, accents removed, `Model` and a hash when no letter or digit is left, and at most 128 characters (D296, [comparison](../comparisons/model-names.md)).
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- An array or object `default` is applied when the key is absent, its elements written as D225 describes (strings, numbers, booleans, enum members, dates, models); a union element is applied when its value matches exactly one branch (D235), and an element the generator cannot write leaves the property unset.
- A JSON, text or form request body and a JSON, text or form response body are held in memory. A multipart body streams its file parts (see Uploads). A raw binary request body (`BodySource`), a binary response (`ByteStream`), JSON Lines, JSON text sequences and server-sent events are streamed.
- Date, time and decimal types are `java.time` and `java.math` types, so the generated code compiles only for the JVM target even though the project uses the Multiplatform plugin.
- When no proxy is configured, the Ktor CIO engine asks the JVM's default `ProxySelector`, so `http.proxyHost` and the system proxy settings apply. Set your own `ProxySelector` to override this.
- Schema constraints are not checked on the client by default; the model layer checks only JSON types and required fields. `Configuration.builder().validateConstraints(true)` turns on the opt-in check of request bodies (D189).
- `dependentRequired` and `dependentSchemas` are not enforced.
- Webhooks and callbacks, XML bodies, Link Objects and `mutualTLS` security schemes are not generated.
- Only `http://` and `https://` proxies are accepted; SOCKS is rejected.
- `verifySsl(false)` does not skip the host name check on the Ktor CIO engine: a certificate whose host name does not match the address is still refused, because the engine checks it in its own TLS code and no trust manager can turn that off.
- A header sent on several lines is joined with `, `, except `Set-Cookie`: `get` returns its first line and `all` returns every line.
- The SDK writes no logs; install the Ktor `Logging` plugin on your own `HttpClient`.
- No `LICENSE` file is generated.
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. The `threeStateOptional` option adds one for PATCH bodies (D460).
- Operations are asynchronous only, as `suspend` functions, by decision D111. There is no blocking variant of an operation, because each SDK follows the style of its own language. Call it from your language's async machinery.
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/openapi-generator-plus/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- A security requirement that names several schemes together (for example a bearer token and an API key) sends the credentials of all of them, by decision D116. The client must hold every credential of the requirement; an alternative the client holds only in part is used only when no other alternative is complete. A requirement that names one scheme works as before.
- The OpenID Connect authenticator sends a fresh nonce with each authorization URL and checks the `id_token` claims (nonce, issuer, audience, expiry with 60 seconds of clock skew) on the code exchange, but it does not verify the token's signature, by decision D140. Signature checking can be added later without changing the public API, because the discovery document already names the provider's `jwks_uri`.
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.

## Under review

These are proposals from a review of the type mapping against current Kotlin. None of them is decided, and none changes what the generator produces today.

- Decide between staying JVM-only and becoming multiplatform. Today `kotlinx-datetime` is declared but unused while the code uses `java.time`. Staying JVM-only would mean dropping the dependency; going multiplatform would mean `kotlinx.datetime` types, `kotlin.time.Instant` and `kotlin.time.Duration`.
- Map `format: duration` to `kotlin.time.Duration`, keeping the protobuf-JSON string form.
- Map free-form objects to `kotlinx.serialization.json.JsonElement` instead of `@Contextual Any?`.
- Emit a sealed interface with data class variants for unions that have no discriminator, instead of the `actualInstance` wrapper.
- Raise the Kotlin floor from 2.2.0 to 2.4.0, which the review says would make `kotlin.uuid.Uuid` stable and remove the opt-in. This is not required, and it is the owner's decision.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. Reads the thread-local `Context.current()`; across a coroutine thread change the caller must install the span with a `ThreadContextElement` (`Context.asContextElement()`); the base-api test defines its own element, so no dependency is added.
