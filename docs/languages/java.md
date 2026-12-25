# Java

The Java generator (`java-plus`, class `BetterJavaCodegen`) produces a Maven project. This page lists the Java versions it supports, how OpenAPI types map to Java types, what the generated project depends on, which generator options it reads, and where it differs from the other eleven SDKs. The shared pipeline is in [how-it-works.md](../how-it-works.md) and the cross-language type table is in [types.md](../types.md).

## Supported versions

| What | Version | Where it comes from |
|---|---|---|
| Minimum Java | 21 | `<release>21</release>` in the generated `pom.xml` |
| Build tool | Maven 3.9 or newer | the generated README |
| JDK the generator's own checks run on | Temurin 25 | the spec container image |

Java 21 is a long-term-support release, and it is the floor because the generated code is compiled with `-Xlint:all`, `failOnWarning`, Error Prone and NullAway, and is written for the language features of 21. The floor is written once, in the pom. The support policy is to keep the floor at the oldest Java release that still receives updates and to move it up when that release reaches end of life; the floor only moves together with a regenerated golden and an update of this page.

## Type mapping

| OpenAPI | Java type | Notes |
|---|---|---|
| `string`, `format: date` | `java.time.LocalDate` | |
| `string`, `format: date-time` | `java.time.OffsetDateTime` | keeps the offset |
| `string`, `format: time` | `java.time.LocalTime` | no offset |
| `string`, `format: duration` | `java.time.Duration` | sent and read as a protobuf-JSON duration string such as `3600s`, the same as the other SDKs; calendar durations (months, years) cannot be held |
| `string`, `format: uuid` | `java.util.UUID` | written in lower case; only the 8-4-4-4-12 form is read |
| `string`, `format: byte` | `byte[]` | base64 on the wire |
| `string`, `format: binary` | `BodySource` for a raw request body; `ByteStream` (an `InputStream`) for a response | the response body is read as you consume it and the request body is sent as it is read, see Streaming |
| `string`, `format: uri` | `java.net.URI` | `uri-reference` and `uri-template` stay `String` |
| `string`, `format: email`, `hostname`, and plain `string` | `String` | no dedicated type |
| `string`, `format: ipv4`, `ipv6` | `String` | the JDK has no address parser that accepts only a literal before Java 22, so the text is kept as given and read strictly: a leading zero, a prefix length, a zone id, brackets, whitespace or the wrong family fails the decode (D146) |
| `string`, `format: decimal` | `BigDecimal` | read from a JSON string only and written as a JSON string |
| `integer`, `format: int32` | `Integer` | |
| `integer`, `format: int64` | `Long` | |
| `integer`, no format | `Long` | 64 bits, the same as `int64` |
| `number`, `format: float` | `Float` | |
| `number`, `format: double` | `Double` | binary floating point, so not for money |
| `number`, no format, or `format: decimal` | `java.math.BigDecimal` | exact; the serializer round-trips the JSON number so no precision is lost Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). |
| `boolean` | `Boolean` | |
| `array` | `java.util.List` | built as an `ArrayList`, copied into an unmodifiable list when the model is built |
| `array` with `uniqueItems` | `java.util.Set` | Built as a `LinkedHashSet`. Strings are written in code point order and numbers in numeric order. |
| `object` with `additionalProperties` | `java.util.Map` | built as a `HashMap`. `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form `object` | `Object` | whatever Jackson decodes: maps, lists and scalars |
| nullable property | the boxed type | no separate "absent" state; a required and nullable property must be present when decoding and is always written, `null` included |
| `enum` | nested Java `enum` | an unknown value fails with `SerializationException` |
| `oneOf`, `anyOf` | a wrapper class | see Idioms |
| file upload and download | `BodySource` upload (a multipart file part is one too), `ByteStream` download | same as `binary` |

A schema named like a public `java.lang` type is generated with a `Model` prefix (`ModelError`, `ModelRuntime`), because it would shadow that type; `Module` keeps its name. A property named exactly like its type (`IPAM IPAM`) keeps its name, and the pom turns off Error Prone's `VariableNameSameAsType` while the Checkstyle suppressions allow its builder method and parameter. `true`, `false`, `null` and `_` are escaped when used as identifiers.

A positional `prefixItems` tuple is a Java `record` named after its schema, such as `GeoPoint`, with one component per position, typed by each item's own mapping. It reads and writes a JSON array of exactly that many elements in position order: a shorter or longer array, or one that is not an array, fails with `SerializationException`, and items after the positional prefix are not modelled. Because a record has no builder, construct it with its canonical constructor.

## Dependencies

| Dependency | Why |
|---|---|
| `jackson-core`, `jackson-annotations`, `jackson-databind` 2.19.4 | JSON encoding and decoding |
| `jackson-datatype-jsr310` 2.19.4 | `java.time` support in Jackson |
| `jsr305` 3.0.2 | `@Nullable` annotations, checked by NullAway at build time |
| `opentelemetry-api` 1.62.0 (optional) | W3C trace context on outgoing requests, and the `OpenTelemetryCallHook` adapter, when OpenTelemetry is on the class path |
| `org.brotli:dec` 0.1.2 and `zstd-jni` 1.5.6-4 (optional) | decoding `br` and `zstd` responses; without them only `gzip` and `deflate` are advertised |
| `spotbugs-annotations` (provided scope) | compile-time annotations only |

HTTP is the JDK's own `java.net.http.HttpClient`, so there is no HTTP library to depend on. The generated project also wires Spotless (google-java-format), Checkstyle, SpotBugs, JaCoCo, Error Prone and NullAway, and tests run on JUnit with AssertJ and Testcontainers; none of those are runtime dependencies. The generator only accepts dependencies that are pure JVM libraries: `zstd-jni` is the one native-code exception and is optional.

## Generator options

| Option | Default | Effect |
|---|---|---|
| `invokerPackage` | `org.openapitools` | root Java package of the SDK |
| `apiPackage` | `<invokerPackage>.api` | package of the API classes, their options and the classes only they use (`BaseApi`, `ValueSerializer`, `HeaderSelector`, `ConstraintValidator`) |
| `modelPackage` | `<invokerPackage>.model` | package of the model classes |
| `sourceFolder` | `src/main/java` | source directory inside the project |
| `groupId` | the invoker package | Maven group |
| `artifactId` | last segment of the invoker package plus `-client` | Maven artifact |
| `artifactVersion` | `1.0.0` | Maven version; defaults to `info.version` when that is a Maven version |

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

- **Sharing a client (D201).** One `Client` (and the `DefaultApiClient` under it) is safe to share across threads: build it once and use it from every thread, and each call gets the response to its own request. Per-call state lives in the call and `java.net.http.HttpClient` pools the connections.
- **Errors.** Every failure derives from the root `...Exception` and, for HTTP failures, from `ApiException`, which carries the status, the lower-cased response headers, the body, the request method and the request path without its query string; every error constructor, from `ApiException` down to each status exception, takes the method and path as its last two arguments. `NetworkException` and `NetworkTimeoutException` mean no response arrived; `TooManyRequestsException` is HTTP 429. A response body that does not decode raises `SerializationException`, which carries the status code, the headers, the raw body and the request method and path without its query string, so you can log the response that could not be read. `SerializationException` raised with no response behind it, such as a bad request body, has status `0` and none of those fields. Mistakes by the caller raise `IllegalArgumentException` or `IllegalStateException`. When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.
- **Retries.** Two retries by default (`TransportOptions.builder().maxRetries(n)`, `0` turns them off), after a network error before any response and after 408, 409, 429 and 5xx except 501. The wait starts at 0.5 seconds, doubles up to 8 seconds, loses up to 25% to jitter and is replaced by `Retry-After` (at most 60 seconds). Retries share the one end-to-end timeout, and a request with a stream body is never retried.
- **Idempotency key.** `TransportOptions.builder().idempotencyHeader(name)` (`null`, off, by default) adds one random UUID under that header to every call whose method is not GET, HEAD, OPTIONS or TRACE and that carries no header of that name. The key is made once per call, before the call hook starts, and every retry, redirect and re-authentication sends the same value. A name that is not a valid header name raises `IllegalArgumentException`. A transport of your own that implements `ApiClient` returns the name from `idempotencyHeader()`. It returns its own timeout and retry count from `timeoutMillis()` and `maxRetries()` too, so that the replay after a 401 runs in what the first send left of the call (D1061); the default of both, `null`, leaves the replay to the per-call values.
- **Idempotency key.** `TransportOptions.builder().idempotencyHeader(name)` (`null`, off, by default) adds one random UUID under that header to every call whose method is not GET, HEAD, OPTIONS or TRACE and that carries no header of that name. The key is made once per call, before the call hook starts, and every retry, redirect and re-authentication sends the same value. A name that is not a valid header name raises `IllegalArgumentException`. A transport of your own that implements `ApiClient` returns the name from `idempotencyHeader()`.
- **SDK version (D409).** `Client.VERSION` is the version of the SDK, the one the default `User-Agent` and the telemetry scope carry.
- **Timeouts and cancellation.** `timeout` is one end-to-end budget in milliseconds, 60 seconds by default. A thread interrupt cancels a call (per-call cancellation), and `TransportOptions.builder().cancellationToken(token)` sets a client-level `CancellationToken` (`cancel()`, `isCancelled()`) that cancels every call of the client in flight, and refuses later ones, by interrupting the thread that makes it; either one cancels the call (D202). It covers a streamed body for its whole life: cancelling it while the body is open aborts the connection, and the next read raises the same error. A cancelled call raises `java.util.concurrent.CancellationException` with the message `The call was cancelled`, never the timeout error.
- **Response decoders.** `TransportOptions.builder().contentDecoder(name, decoder)` registers a decoder (`TransportOptions.ContentDecoder`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205).
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `requestContentType` argument takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes.
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`setPetAvatar`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`setPetAvatarJpeg` for `image/jpeg`, `setPetAvatarPng` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. An OAuth2 client-credentials or password authenticator requests and caches its token per scope set, so a call to such an operation is sent with a token for those scopes (D279).
- **Response size.** `TransportOptions` takes `maxResponseBytes` (off by default): a buffered response whose body, raw or decompressed, passes it fails with `ResponseTooLargeException` (D138).
- **Secrets (D288).** A `format: password` property or parameter is a `SecretString` (`com.example.petstore.SecretString`; its `toString` is `***`, `expose()` returns the value). The model field is a `SecretString`, the builder has a setter for it and a plain-`String` overload, and the SDK's `ObjectSerializer` writes and reads the plain JSON string, so the wire bytes do not change. `ApiKeyAuthenticator`, `BasicAuthenticator`, `BearerAuthenticator` and `OAuth2ImplicitAuthenticator` hold their credential as a `SecretString` and have a constructor or setter for it beside the `String` one. The other OAuth 2 authenticators still hold plain strings.
- **Authentication.** Basic, bearer and API key authenticators, plus OAuth 2 (client credentials, password, authorization code, implicit) and OpenID Connect. After a 401 from an OAuth 2 or OpenID Connect call the cached access token is dropped and the request is sent once more. The authenticator generated for each security scheme reads a credential that is left out (`null` or empty) from an environment variable, read once when the authenticator is built: `{PREFIX}_{FIELD}` in upper snake case, such as `PETSTORE_TOKEN`, where the prefix is the `envVarPrefix` option or the API title, and the scheme id is added to the name when two schemes share a field name. A value you pass wins, an empty variable counts as unset, and a credential found nowhere fails the constructor with `IllegalArgumentException`. `BearerAuthenticator(host, tokenProvider)` takes a `Supplier<String>` instead of a token, which runs before every request, and `BearerAuthenticator(host, token, tokenProvider)` takes exactly one of the two; passing both is refused. `ApiKeyAuthenticator(host, name, keyProvider, location)` takes a `Supplier<String>` the same way, whichever location the key is sent in. `BasicAuthenticator` refuses a missing user name or password at construction. The three general authenticators never read the environment, and the generated README lists the variable of every scheme. **Credentials per scheme.** `Client.builder(host)` takes one optional credential per distinct security scheme, a setter named after the scheme in camel case (`petStoreBasic`, `apiKeyHeader`) typed as that scheme's authenticator, and `transportOptions(...)`. Each operation uses the credential of the first scheme in its own security list that the client holds; an operation none of whose schemes the client holds falls back to the single authenticator of `new Client(authenticator)` when there is one and is sent without a credential otherwise, and an operation that declares `security: []` never sends one. There is no per-call scheme override, so a `<Operation>Options` object carries no authenticator.
- A URL written into an error message (a refused redirect) keeps its scheme, host, port and path and drops its query string, user information and fragment entirely, as in every SDK (D212).
- **Security scheme metadata (D190).** A security scheme marked `deprecated: true` gets a sentence saying so in its generated authenticator's doc comment (no deprecation attribute), and a scheme that declares `oauth2MetadataUrl` exposes that URL on its authenticator as `public static final String METADATA_URL`; it is not fetched.
- **Device authorization (D191).** A scheme with a `deviceAuthorization` flow gets an `OAuth2DeviceAuthorizationAuthenticator`: `requestDeviceAuthorization()` returns the nested record `OAuth2DeviceAuthorizationAuthenticator.DeviceAuthorization` with the user code and verification URI to show, and `pollForToken(authorization)` blocks, sleeping the interval between polls, until the user approves it; `pollForToken(authorization, cancellationToken)` ends with the same `CancellationException` as a cancelled call within a second of the cancel.
- **HTTP Digest (D192).** A `type: http, scheme: digest` scheme gets a `DigestAuthenticator(host, username, password)`, which throws `IllegalArgumentException` for a bad credential and, like `BasicAuthenticator`, never reads the environment; the per-scheme class reads its scheme's variables. The first request goes without credentials, `BaseApi` answers the 401 `WWW-Authenticate: Digest` challenge (through the `ChallengeAuthenticator` interface, public only because `BaseApi` is in another package) and replays the request once (buffered and streaming), and later requests carry the answer up front with the nonce count incremented. MD5 and SHA-256 come from the JDK's `MessageDigest`; no dependency was added. Negotiate is not supported.
- **Immutability.** Model fields are `final`, built with `Model.builder()` and copied with `toBuilder()`. Collections are copied into unmodifiable ones. A property that is a `$ref` to a string enum with a `default` written next to the `$ref` starts at that default, so a model built without it and a payload that omits it both carry it; a `$ref` to anything other than an enum with a sibling default is not initialised.
- **Unions.** A `oneOf` or `anyOf` model is a wrapper with a typed factory per variant (`Union.ofVariant(v)`), `isVariant()`, and `asVariant()` returning an `Optional`; the wrapper also exposes `getActualInstance()`. A discriminated parent is an abstract base class with Jackson subtype annotations. An operation with several `2xx` responses returns a union decoded by the status that arrived.
- **Optional arguments.** Java has no default arguments, so optional parameters are `@Nullable` and per-operation settings go in a generated `<Operation>Options` object passed last. Every operation has one, even an operation with no query, header, form or cookie parameter and no security. Per-call `timeout`, `maxRetries`, `headers`, `rawQuery` (D208) and `rawBody` (D405) live there, and omitting the object (or passing `null`) uses the transport's settings. The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- **Undocumented fields and endpoints (D405).** `rawBody(Map<String, Object>)` on an operation's options is merged into the top level of a JSON object body after the documented properties (an equal key replaces its value in place; an operation with no body sends the map as the whole body; a form, multipart, binary, array or scalar body is refused with an `IllegalArgumentException` reading `rawBody can only be added to a JSON object body`). `Client.request(String method, String path, Map<String, Object> query, Map<String, String> headers, Object body, RequestOptions options)` sends any request through the pipeline of a documented call (the client's authenticator, default headers, call hook with the operation id `request`, retries, redirects, timeout, typed errors) and returns an `ApiResult<Object>` whose `data()` is the decoded JSON of a JSON answer. `RequestOptions` holds `timeout` and `maxRetries`; a call is cancelled by interrupting the thread or by the client's `CancellationToken`, as for a documented call. A method outside `GET`, `HEAD`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS` and `TRACE`, or a path that neither starts with `/` nor is an absolute URL, is an `IllegalArgumentException` too. An absolute URL carries the client's credential only when its scheme, host and port are those of the base URL or of an origin given with `new RequestOptions().credentialOrigins(List.of("https://files.example.com"))`; to any other origin the request goes out without it (D950).
- **Lifecycle.** The client is `AutoCloseable`, and `close()` is graceful and idempotent. The first call marks the client closed and returns at once; requests already in flight finish, and the transport the SDK created is released when the last of them completes (immediately when none is in flight). A later `close()` does nothing. A request issued after closing throws `IllegalStateException` with the message `ApiClient has been closed and can no longer send requests`. A `java.net.http.HttpClient` you passed in through `TransportOptions` is never closed.
- **Streaming.** An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream`, a `final` class that extends `InputStream`, from the one operation method (there is no second method), and `...WithHttpInfo` returns `ApiResult<ByteStream>` with an empty `rawBody()`. When another success status of the operation answers with JSON, the method returns the union of the success bodies instead, read in full, and its binary member holds the bytes (D1067). A `ByteStream` has `getStatusCode()`, the lower-cased `getHeaders()`, an idempotent `close()` that aborts the connection instead of draining it, a `readAllBytes()` that reads the rest and leaves the stream closed, and a `toString()` that shows only the status and the bytes delivered. The transport gets `ApiClient.sendStreaming(method, url, headers, body, timeoutMillis, maxRetries, idleTimeoutMillis)`, which returns an `ApiStreamResponse` (status, headers, open body); its default implementation throws `UnsupportedOperationException` naming the transport, so an injected `ApiClient` that only implements `sendRequest` keeps working for buffered calls. `DefaultApiClient` runs the buffered call's header phase (retries, redirects, the end-to-end `timeout`, the header rules) and stops there: the `timeout` ends at the response headers, `TransportOptions.builder().idleTimeout(millis)` (default 60 seconds, `0` or `null` disables) bounds the gap between two reads of the body and raises `NetworkTimeoutException`, and nothing is retried after the first body byte. A non-2xx status raises the usual typed error with its body read up to 64 KiB. A reset, or a body shorter than its `Content-Length`, raises `StreamException` (a `NetworkException`, status 0). `client.close()` cancels the streams still open; their next read raises `IllegalStateException` ("ApiClient has been closed and can no longer send requests").
- **JSON Lines, JSON text sequences and server-sent events.** An operation whose success response is `application/x-ndjson`, `application/jsonl`, `application/jsonlines`, `application/json-seq` (and its `+json-seq` types), a `multipart/mixed` that declares an item schema (one item per part) or `text/event-stream` has no buffered method and no `WithHttpInfo` variant. It has `<operation>Stream(...args, options, @Nullable StreamOptions)` (and an overload without the `StreamOptions`) returning `JsonLinesStream<T>` (an `Iterator<T>` and `AutoCloseable`, with `stream()`) or `SseStream<T>` (an `Iterator<ServerSentEvent<T>>` and `AutoCloseable`, with `asPublisher()` for a `Flow.Publisher`), both with `getStatusCode()`, `getHeaders()`, an idempotent `close()` and a redacted `toString()`; `SseStream` also has `getLastEventId()`, the id a reconnect sends. `ServerSentEvent<T>` is a record (`id`, `event` defaulting to `message`, `data`, `retry`, `raw`). `StreamOptions` is a fluent class (`idleTimeout`, `maxReconnects`, `reconnectDelay`, `lastEventId`, `maxEventBytes`; milliseconds and bytes). The parser follows the WHATWG grammar (`EventStream`), a decode failure is a `SerializationException` naming the 1-based line (JSON Lines), and the generator option `sseTerminator` ends a feed on a named data value. An event stream reconnects after a clean end, a network error or an idle timeout with fresh headers and `Last-Event-ID`, up to `maxReconnects` times in a row (5; 0 for a request with a body; `-1` unlimited), waiting the server's `retry` value, else `Retry-After` on 429, 502, 503 and 504, else `reconnectDelay` doubling to 30 seconds with jitter; an event named `error` raises `ApiException`, and a 204, a 4xx, a response that is not `text/event-stream`, a cancellation or `client.close()` never reconnects.
- **Uploads.** An operation whose request body is raw binary takes a `BodySource` (`final`, in the SDK package) in every signature (the operation, `...WithHttpInfo`, the `...Api` interface and the client): `BodySource.of(byte[])`, `BodySource.ofFile(Path)` and `BodySource.fromSupplier(Supplier<? extends InputStream>)` (optionally with a length) are replayable, `BodySource.once(InputStream)` (optionally with a length) is single use. The body is sent as it is read, never buffered: a known length sends `Content-Length`, an unknown one is chunked. A replayable body is opened again for a retry after a 5xx, a 429 or a network error and for a 307 or 308; a single-use body is never retried (the original error is raised unchanged), a redirect that would need it again raises `ApiException` with `Refusing to replay a streamed request body`, and a 401 token refresh and an SSE reconnect follow the same rule. The SDK never closes a stream passed to `once`, and closes the streams it opened from a file or a factory when the call ends. `toString()` shows the kind and the length, never the content. A custom `ApiClient` receives the `BodySource` as the `body` and reads it with `open()`. It is replayed for a retry, a 307 or 308 redirect or a 401 token refresh only when every file part is replayable; a single-use part is never retried, and a redirect that needs the body again raises `Refusing to replay a streamed request body`. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable. A multipart part that declares several content types takes an optional field named after the part and the suffix `ContentType` (such as `imageContentType`), which must be one of the declared types and is sent as the part's Content-Type (D297). A part header with no fixed value takes an optional field named after the part and the header (such as `noteXNoteId`), which is sent after the fixed headers (D298).
- **Pagination.** A GET list that the shared detector finds paged (a token cursor query parameter with a next-cursor property of the same type, or a `Link` header declared on the response; D123, D124) has `<operation>Pages(...args, options)` (and an overload without the options) beside its plain method, in the class and in the `...Api` interface. It returns `Paginator<T, C>` (`T` the item type, `C` the cursor type, `Void` for a `Link` list), an interface that is an `Iterable<T>` with `stream()` and `pages()` (an `Iterable<Page<T, C>>`); `Page<T, C>` is a record of `items`, `nextCursor` (null on the last page, always null for `Link`) and `result` (the `ApiResult` of the page). The cursor is an optional query parameter, so it lives in the `<Operation>Options` object, whose `copy()` (generated for a paged operation only) gives each page its own cursor and leaves the caller's options untouched. The method sends nothing; each iteration builds a fresh page iterator, so a second loop starts again, a page is an ordinary `...WithHttpInfo` call, and a failed page raises from the read that needed it. A cursor equal to the one just sent, or a `Link` that points back at the page just read or leaves the origin of the client, delivers the page it came with and raises `PaginationException` (a direct child of the root exception, not an `ApiException`) from the next read. A `Link` page is requested through a private `<operation>Page(...args, pageUrl)` that replaces the path with the absolute URL, so authentication, retries and the call hook apply, and `RFC 8288` parsing is `LinkHeader`. Cancel by interrupting the reading thread.
- **Cookie parameters.** A cookie parameter is sent exactly as given when every character is a legal RFC 6265 cookie-octet (that includes `%`, so a value you percent-encoded yourself goes out unchanged). A value with a space, double quote, comma, semicolon, backslash, control character or non-ASCII character throws `IllegalArgumentException` before any request, and you percent-encode it first. The SDK never encodes a cookie value for you.
- **Models are not validated when built.** The builder and the constructors never check a value against a schema constraint, and the type system already stops a wrong type or an enum string that is not a constant from reaching them. A payload is checked only when it is decoded: a wrong-typed value, an enum string outside the declared set and a missing or `null` required property fail with `SerializationException`. A model built without a required property still fails in `build()` (the required-argument constructor and the builder are the way to make one).
- **Raw responses.** Every operation has a `...WithHttpInfo` variant returning `ApiResult<T>`. An operation whose success response declares headers also gets a generated `<Operation>ResponseHeaders` class beside its Options class, whose `from(result.headers())` reads each declared header, matched without regard to case, in its declared type and throws `SerializationException` on a value that does not parse. An operation whose success response declares several media types with different schemas gets one extra method per non-primary type, named by the suffix table and sending only that type in `Accept` (D294), and a 4xx, 5xx or default response that declares headers gets its own `<Operation><Status>ResponseHeaders` class, read the same way from the error's response headers (D295).
- **Custom transport.** `TransportOptions.builder().httpClient(client)` sends requests through your own `java.net.http.HttpClient`; combining it with `proxy`, `caCertPath` or `verifySsl(false)` fails at `build()`.
- **Constraint validation (D189).** `Configuration.builder().validateConstraints(true)` (default off, read with `isValidateConstraints()`) checks every request body that is a model or a list of models, and the models it holds, against `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` before anything is sent, and throws `IllegalArgumentException` with `Invalid request body: <path> <rule>` (for example `tier.level must be greater than or equal to 0`). Lengths count code points, a pattern is searched with `java.util.regex` and skipped when it does not compile; the checks live in the package-private `api/ConstraintValidator.java`.
- **Call hook.** `CallHook` is one small hook around every operation call: `start(CallInfo, Map<String, String> headers)` runs once per call after the headers are final and may edit them, and returns a `CallObserver` (or `null`) whose `finish(CallOutcome)` runs exactly once on every way the call can end. Set it with `Configuration.builder().callHook(hook)` or `Client.builder(host).callHook(hook)`; `CallHook.chain(a, b)` combines hooks. `CallInfo` is a record of `operationId` (as written in the spec), `method`, `urlTemplate`, `url` (no query string or fragment), `serverAddress` and `clock` (the clock the client was built with); `CallOutcome` is a record of `statusCode` (`0` when no response arrived), the lower-cased `headers` (`null` when none arrived), the `error` the caller receives and `duration` (the time from the moment `start` returns to the moment the outcome is known, on the client's clock, so the first attempt's authentication and the hook's own start are excluded). The hook runs on the calling thread, above the transport, so it also fires when you supply an `HttpClient`. An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed. The observer can override `retry(RetryInfo)`, a `default` method that does nothing: it is called before the wait of each retry with a record of `attempt` (1 for the first send), `delay` (a `Duration`), `statusCode` (`0` when no response arrived) and `error` (`null` when a status caused the retry), in the order of the hooks of a chain, and an error it throws is swallowed.
- **OpenTelemetry adapter.** `OpenTelemetryCallHook.create()` (the global instance) or `create(openTelemetry)` is a `CallHook` that records one span (named with the operation id, kind client), the counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`) per call, with `http.request.method`, `url.template`, `server.address`, `http.response.status_code` and `error.type`; the histogram's value is `CallOutcome.duration` in seconds. It uses the OpenTelemetry API only, writes `traceparent` itself and needs `opentelemetry-api` on the class path; the rest of the SDK does not.
- **GraalVM.** The SDK ships reflection metadata for every model, its nested builder, the codecs of its tuples and unions and its inline enums, so it works in a `native-image` build (checked by `JavaGraalWasmSpec`, opt-in with `-Dwasm.graal=true`). The zstd decoder needs a native library a native image cannot load, so `zstd` is not advertised there; brotli is pure Java and is found when its jar is present.
- Testing your code: `<Group>ApiInterface` (a `...Interface.java` file per group, registered in `BetterJavaCodegen` with the suffix `Interface.java`) and `ClientInterface extends AutoCloseable` with `get<Group>()` accessors beside the public fields. The convenience overloads are `default` methods that delegate to the full form, so a fake implements one form per operation; every class method carries `@Override` because Error Prone's `MissingOverride` is an error at `failOnWarning`.
- With `generateExamples` on, the project ships `src/examples/java/<package>/examples/Quickstart.java`, a `main` that builds a client from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN`, calls the example operation in a try-with-resources block and closes the client. The pom adds `src/examples/java` as a test source root, so `make examples` (`mvn test-compile`) builds it with Error Prone and NullAway, Checkstyle and Spotless cover it, and it never ships in the jar; `make examples-run` runs it with `mvn exec:java`.
- `REFERENCE.md` lists every operation with an example that passes what the operation requires (D970). A value no example can make up, such as a file or a string with a pattern, is an argument of the example's function, and a deprecated operation has its deprecation text instead of a call. The examples are compiled with the fences of the README. With `codeSamples` on, the same calls are also written to `code-samples.overlay.yaml`, an OpenAPI Overlay that adds them to the document as `x-codeSamples`.
- The reason, the replacement, the version and the removal date of a deprecated operation, read from `x-speakeasy-deprecation-message`, `x-speakeasy-deprecation-replacement` and `x-ms-deprecation`, are in the `@deprecated` tag of the method, beside the bare `@Deprecated` annotation, which holds no text (D971).
- An operation marked `alpha`, `beta` or `preview` by `x-fern-availability` says in its documentation that it is a pre-release (D972). The language has no marker for it that leaves a caller's build alone, so the documentation is all there is.
- `setTokenParams(Map)`, `setTokenListener(Consumer<OAuth2Token>)`, `restoreToken(OAuth2Token)` and `revokeToken(revocationUrl)` are on every OAuth2 authenticator that asks for tokens and on the OpenID Connect one (D951 to D953). An exception the listener throws reaches the caller of the call that obtained the token. `OAuth2Token` is a record; `refreshToken` and `expiresAt` are `null` when the server gave none.
- `OAuth2TokenManager.stop()` ends the manager: a later token request throws `OAuth2TokenException` with the message "The token manager has been stopped." and sends nothing. Stopping twice does nothing.
- **Three states in a PATCH body (D460).** With `threeStateOptional` on, an optional nullable property of a JSON `PATCH` body is a `PatchValue<T>` on the model; its builder method takes the value or `null`, and one that is not called leaves the property absent. An absent one is not written, a null one is written as `null`, and no optional property of such a body takes its schema default. A three-state secret is set with `new SecretString("...")`, since a plain-text overload would make `null` ambiguous.

Ordered multipart bodies (OpenAPI 3.2, D287). A multipart request body whose schema is an array, or that declares `itemSchema`, takes one ordered `List` argument typed by the item schema, with no wrapper type. Part `i` is sent with the Content-Type and headers of `prefixEncoding[i]`, and every later part with `itemEncoding`. A part has no `name` in its Content-Disposition. An encoding one level inside a part is supported: the part is sent as a multipart body of its own, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list, and a binary property of a named nested body is sent as base64 text in that JSON form.

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/openapi-generator-plus/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`) and the final headers, which it can read and replace. The first attempt's authentication runs before `start`, so the headers it receives already carry the `Authorization` header (or the api key) of a configured credential, and the replay after a `401` is not seen by `start` again. It returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the lower-cased response headers (none when no response arrived) and the error the caller receives (none on success). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `CallHook` is the name to look for in this SDK.

```java
CallHook hook = (info, headers) -> {
    headers.put("X-Caller", "billing");
    long started = System.nanoTime();
    return outcome -> System.out.println(
            info.operationId() + " " + outcome.statusCode() + " "
                    + (System.nanoTime() - started) / 1_000_000 + " ms");
};
Client client = Client.builder("https://api.example.com")
        .callHook(hook)
        .build();
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options stay `timeout`, `headers`, `maxRetries` and `rawQuery` (D208).

```java
try (Client eu = Client.withToken("https://eu.api.example.com", "eu-token");
     Client us = Client.withToken("https://us.api.example.com", "us-token")) {
    eu.pet.addPet(new Pet());
    us.pet.addPet(new Pet());
}
```

Closing one client does not affect the other.

### Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In Java a clock implements `Clock` (`instant()`, `nanoTime()` and `sleep(Duration)`) and is set with `TransportOptions.builder().clock(...)`; the default is `SystemClock`, and `jitter(false)` on the same builder turns jitter off. `CallInfo` has a `clock` component, the clock the client was built with, which a hook reads at the start of a call if it needs the start time; the five-argument constructor still exists and uses `SystemClock`. A call's `CallOutcome.duration` is measured on the same clock, and `OpenTelemetryCallHook` takes its duration from there, so it has no clock of its own. The idle watchdog of a streamed body stays on real time.

```java
Clock clock = new Clock() {
    public Instant instant() { return Instant.parse("2026-01-01T00:00:00Z"); }
    public long nanoTime() { return 0L; }
    public void sleep(Duration duration) { }
};
TransportOptions options = TransportOptions.builder().clock(clock).jitter(false).build();
```

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#renaming-with-a-script)). A schema renamed to `Animal` is generated as `models/Animal.java`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `...WithHttpInfo` variant that returns the status code, the lower-cased response headers, the raw body and the decoded data. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A live response object is not exposed, because that would need streaming (see [decisions](../decisions.md)); to see or change what goes over the wire, use the call hook above or the transport you supply.

```java
ApiResult<Pet> result = client.pet.addPetWithHttpInfo(new Pet());
int status = result.statusCode();
String etag = result.headers().firstValue("etag").orElse(null);
String raw = result.rawBody();

try {
    client.pet.addPet(new Pet());
} catch (ApiException e) {
    int failed = e.getStatusCode();
    Map<String, String> headers = e.getResponseHeaders();
    String body = e.getResponseBody();
}
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from Datafaker (`net.datafaker:datafaker` 2.4.2), a test-only dependency. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left empty and `contains` is not applied.

**Browser test.** The SDK has no browser target, so no browser test runs.

## Known limits

- The SDK does not run on Android: it sends with `java.net.http.HttpClient`, which Android does not have, and it needs Java 21. Generate the [Kotlin SDK](kotlin.md#android) for an Android app; Java code can use its models, and its operations are `suspend` functions (D981).
- Model names: a schema key is named by the shared rule in all twelve SDKs: the whole key in PascalCase, accents removed, `Model` and a hash when no letter or digit is left, and at most 128 characters (D296, [comparison](../comparisons/model-names.md)).
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- A request body and a JSON, text or form response body are read whole into memory. A binary response, a JSON Lines or JSON text sequence response and a server-sent events response are streams (see above).
- Schema constraints (`pattern`, `minLength`, `maxLength`, `minimum`, `maximum`, `multipleOf`, `minItems`, `maxItems`) are not checked on the client by default; the server validates them. `Configuration.builder().validateConstraints(true)` turns on the opt-in check of request bodies (D189).
- `dependentRequired` and `dependentSchemas` are not enforced.
- Webhooks and callbacks, XML bodies, Link Objects and `mutualTLS` security schemes are not generated. For mutual TLS, configure the certificate on the `HttpClient` you pass in.
- Only `http://` and `https://` proxies are accepted; SOCKS is rejected.
- A property that is optional and one that is nullable both read as `null`.
- A header sent on several lines keeps every line as its own value: `firstValue(name)` returns the first and `allValues(name)` returns every one; nothing is joined.
- The SDK writes no logs and has no logging hook.
- No `LICENSE` file is generated next to the pom.
- Operations are blocking only, as a plain method call that blocks the calling thread, by decisions D111 and D303. There is no asynchronous variant of an operation, because each SDK follows the style of its own language. Run the call on your own thread or task when you need concurrency.
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. The `threeStateOptional` option adds one for PATCH bodies (D460).
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/openapi-generator-plus/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- A security requirement that names several schemes together (for example a bearer token and an API key) sends the credentials of all of them, by decision D116. The client must hold every credential of the requirement; an alternative the client holds only in part is used only when no other alternative is complete. A requirement that names one scheme works as before.
- The OpenID Connect authenticator sends a fresh nonce with each authorization URL and checks the `id_token` claims (nonce, issuer, audience, expiry with 60 seconds of clock skew) on the code exchange, but it does not verify the token's signature, by decision D140. Signature checking can be added later without changing the public API, because the discovery document already names the provider's `jwks_uri`.
- A schema named like a type the generated code imports by simple name (`List`, `Duration`, `URI`, `UUID` and so on) is generated as `Model<Name>` (`ModelDuration`), because a single-type import would otherwise hide the model in every file that uses it. A blank property description is not printed as an empty Javadoc block.
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.
- A model named `File` is generated as `File`, and the SDK writes `java.io.File` in full (D254). Your own code that imports both `java.io.File` and the models must name one of them in full.

## Blocking calls and WebAssembly

Every operation blocks the calling thread, and it stays that way (D111, D303). To run calls in parallel, use virtual threads (Java 21 and later). The SDK has no `CompletableFuture` variant of an operation.

The Java client does not run on a WebAssembly JS host yet. The full client does not build with GraalVM Web Image (D302). A JS host reaches the network through `fetch`, which is asynchronous. The planned route (#525) keeps the blocking API. The wasm build would wait for `fetch` with JSPI (JavaScript Promise Integration), so a blocking call suspends the wasm code until the response arrives. A spike showed this works for a small program with a loader that wraps one import and the `main` export. Threads do not exist on that target. `Thread.start`, thread pools, virtual threads and `future.get()` do not work there. The facts, the tests that are still to write and the open items are in [the WebAssembly design note](../design/wasm-and-wasi-support.md).
## Under review

These are proposals from a review of the type mapping against current Java. None of them is decided, and none changes what the generator produces today.

- Model unions as a sealed interface with record variants. The floor of 21 already allows `sealed` types and pattern-matching `switch`, so the floor would not change, but the public shape of every union would.
- Build maps as `LinkedHashMap` instead of `HashMap` so that `additionalProperties` keep their wire order. This is an implementation detail, not a type change.
- Keep `java.time` types as they are. The review found nothing in newer JDKs that replaces `LocalDate`, `OffsetDateTime`, `LocalTime` or `Duration`. Adding `java.time.Period` for calendar durations would need a format decision, not a newer JDK.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. Reads `Context.current()` on the caller's thread (`span.makeCurrent()`); the call is blocking, so no hand-off precedes the read.

## Behaviour notes

- A bearer scheme wrapper also takes a token provider, `new <Scheme>Authenticator(host, supplier)`, which never reads the environment variable.
- An explicitly passed empty credential is refused; an empty environment variable counts as unset.
- A string result under a binary content type is the decoded body, and a time of day in a query keeps non-zero milliseconds.
- Serializing an anyOf union that holds a value which is not one of its variants fails with the serialization error naming the union.
- Concurrent callers of one OAuth2 or OpenID Connect authenticator share one token request. The token state is guarded by a `ReentrantLock`, not a monitor, so a virtual thread that waits for the token parks instead of pinning its carrier thread on JDK 21 to 23.
