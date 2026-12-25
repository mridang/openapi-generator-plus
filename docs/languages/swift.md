# Swift

The `swift-plus` generator (`BetterSwiftCodegen`) produces a Swift package. Models are `Codable` structs, each API tag gets an `async throws` class, and `DefaultApiClient` runs on `URLSession`. There are no third-party runtime dependencies. For the rules shared by all twelve languages see [how it works](../how-it-works.md), for the type table across languages see [types](../types.md), and for settled cross-language choices see [decisions](../decisions.md).

## Versions and support policy

The generated `Package.swift` uses `swift-tools-version: 6.0` and declares these platform minimums: macOS 13, iOS 16, tvOS 16 and watchOS 9, the first releases with the standard library `Duration` that `format: duration` uses (D145). The package builds in the Swift 5 language mode (`swiftLanguageModes: [.v5]`), because the authenticator and `AnyCodable` classes are not yet clean under Swift 6 strict concurrency. The generated README says Swift 6.0 or newer.

Swift has no end-of-life policy for toolchains. Tools version 6.0 is the oldest the generated code and its Swift Testing based tests need, so it is the floor. A toolchain or platform that its vendor stops supporting is dropped in a major release. The generator builds and lints the golden package in a Swift 6.2 image.

On Linux the package uses `FoundationNetworking`. The transport is `URLSession` on every platform (D290).

## Type mapping

| OpenAPI type and format | Swift type | Notes |
|---|---|---|
| `string` | `String` | Also used for `email`, `hostname`, `ipv4`, `ipv6` and unknown formats; a `password` is a `SecretString`. |
| `string` / `date` | `DateComponents` | Foundation's calendar fields: year, month and day, written `yyyy-MM-dd`. A text of another shape or a day the Gregorian calendar does not have fails the decode (D215). |
| `string` / `date-time` | `Date` | An instant. The original UTC offset is not kept. |
| `string` / `time` | `DateComponents` | Foundation's calendar fields: hour, minute, second and nanosecond, written `HH:mm:ss` with `.SSS` only when the millisecond part is not zero (D81, D215). |
| `string` / `duration` | `Duration` | The standard library type, exact to the nanosecond. The wire form is the protobuf-JSON string such as `"3600s"`, converted by `parseProtobufDuration` and `formatProtobufDuration`. |
| `string` / `uuid` | `UUID` | |
| `string` / `byte` | `Data` | Base64 through the standard coder. |
| `string` / `binary`, file bodies | `BodySource` for a request body; `ByteStream` (an `AsyncSequence` of `Data`) for a response | the response body is read as you consume it, see Streaming |
| `string` / `uri` | `String` | |
| `integer` / `int32` | `Int` | Not narrowed to `Int32`, so range is not checked. |
| `integer` / `int64` | `Int64` | |
| `integer` with no format | `Int64` | The same as `int64`. |
| `number` / `float` | `Float` | |
| `number` / `double`, `number` with no format | `Double` | |
| `number` / `decimal`, `string` / `decimal` | `ExactDecimal`, the SDK's own type: a Foundation `Decimal` and the decimal places it was written with | Exact up to 38 significant digits (D135); a longer number fails to decode instead of being rounded. The digits are read from the JSON text, never through a `Double`, and `12.50` is written back as `12.50`. Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). |
| `boolean` | `Bool` | |
| `array` | `[T]` | |
| `array` with `uniqueItems` | `Set<T>` | Strings are written in code point order and numbers in numeric order. |
| `object` with `additionalProperties` | `[String: T]` | Key order is not kept.. `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form `object`, any type | `AnyCodable` | An SDK type, because `Codable` has no `Any`. |
| nullable | `Optional<T>` | |
| `enum` | `enum: String, Codable, Sendable, CaseIterable` | Integer enum members are named `number1`, `numberMinus1` and so on. A boolean enum has no Swift raw type, so it conforms to `Codable` by hand. |
| `oneOf`, `anyOf` | wrapper with `actualInstance` | Read the value with the generic `actualInstance(as:)`. |

Recursive models use an `@Indirect` wrapper. A cycle that runs through a `oneOf` or `anyOf` union is indirected the same way, as is a subtype property that holds its discriminated `allOf` base. Model names that would shadow Swift types become `ModelError` and `ModelResult`.

A `prefixItems` tuple (issue #85) is a Swift tuple, so `GeoPoint` with number, number and string items is `(Double, Double, String)`, and a property that names it is typed with that tuple. A tuple is not `Codable`, so the containing model reads and writes the property as a JSON array through `ObjectSerializer` helpers, and a JSON array of any other length is refused with a `DecodingError`. Tuples of two to eight elements are supported as property types. A tuple that is a whole response, a stream item or a union branch is read and written through an internal `<Name>TupleBox` type, so the public type stays the tuple. A tuple used as a request body or inside an array is not yet wired through the operation code.

## Dependencies

The library target has no package dependencies. It uses Foundation only. The manifest also lists packages that are used for tests and documentation:

| Package | Version | Used for |
|---|---|---|
| `testcontainers-swift` | from 1.0.5 | Test fixtures |
| `opentelemetry-swift` | from 1.13.0 | Test only: trace-context tests |
| `swift-nio` | from 2.65.0 | Test only: the HTTPS loopback server of the redirect tests (already built for testcontainers-swift) |
| `swift-nio-ssl` | from 2.27.0 | Test only: TLS for that loopback server (already built for testcontainers-swift) |
| `swift-docc-plugin` | from 1.3.0 | Building documentation |

Response bodies are decoded by `URLSession`, with a bundled inflater for gzip and deflate on Linux.

## Options

| Option | Default | What it does |
|---|---|---|
| `packageName` | `OpenApiClient` | Name of the generated package. |
| `packageVersion` | `1.0.0` | Version of the package. Defaults to `info.version` when that is a valid version |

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
| `generateExamples` | `false` | emit `examples/quickstart`, one complete program that calls an operation |
| `generateTests` | `false` | emit the full test suite, including the petstore-coupled tests (the golden only; a client never needs it) |
| `generateUnitTests` | `false` | emit only the spec-independent unit tests |
| `skipFormatter` | `false` | leave the files as the templates write them and start no formatter container |
| `generationThreads` | the number of processors | number of threads for the work that is independent per file |

## Idiom notes

- **Sharing a client (D201).** The client is `Sendable`: build it once and call it from any number of tasks at once (`async let`, a task group), and each call gets the response to its own request. Per-call state lives in the call and one `URLSession` carries the connections.
- Every operation takes an options struct (`<Operation>Options`) as its last argument, and the argument can be left out. An operation with no query, header, form or cookie parameter and no security requirement has one too, carrying only `timeout` (milliseconds), `headers`, `omitHeaders` (D961), `maxRetries`, `rawBody` (D405), `rawQuery` (D208) and `requestUrl` (D966), so each call can set them. `rawQuery` is appended verbatim after the encoded query (with `&`, or `?` when there is none) and is refused with `ConfigurationException.invalidRawQuery` before any request when it holds anything but URL query characters and complete percent-encodings. The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- An operation whose success responses declare headers also gets a `<Operation>ResponseHeaders` struct in `Api/Options`, next to its options struct, with one optional property per declared header in its declared type and `static func from(_ headers: ResponseHeaders) throws`, which reads them from `ApiResult.headers` whatever their casing and throws `SerializationException` for a value that does not parse (D168). A declared `Set-Cookie` field is a list of every line the response carried. A 4xx, 5xx or default response that declares headers gets its own `<Operation><Status>ResponseHeaders` struct, where the status is the code (`GetMemo404ResponseHeaders`), `Client` for 4XX, `Server` for 5XX or `Default`, read the same way from the error's response headers (D295).
- The client takes one optional credential per security scheme, named after the scheme: `Client(host:petStoreBearer:apiKeyHeader:...transportOptions:)`, each argument any `Authenticator`. An operation uses the credential of the first scheme its own spec lists that the client holds, and falls back to the single authenticator of `Client(authenticator:)` when it holds none of them; an operation declared with `security: []` carries no credential. There is no per-call authenticator, so an options struct never has an `auth` field.
- Undocumented fields and endpoints (D405). `rawBody: [String: AnyCodable]?` is on every `<Operation>Options` struct and is kept by `withCursor`; the base API merges it into the top level of the serialized JSON object body after the documented properties (a key equal to a documented property replaces that value where it stands, any other key is added at the end), and an operation with no body sends the map as its whole body with `Content-Type: application/json`. A Swift dictionary has no order, so the extra keys are added in key order, as every map the SDK serializes is written. Documented members keep their bytes: `JsonObjectScanner` splits the serialized text into its top-level members and only the replaced member is rewritten. A body that is a form, multipart, binary, array or scalar is refused before the hook or any send with `ConfigurationException.invalidRequest` (`rawBody can only be added to a JSON object body`). `request(method:path:query:headers:body:options:)` on the client takes `[String: AnyCodable]?` for `query`, `[String: String]?` for `headers`, `AnyCodable?` for `body` and a `RequestOptions?` (`timeout`, `maxRetries`, `credentialOrigins`, `omitHeaders`; cancel the `Task`, or the client's `CancellationToken`) and returns `ApiResult<AnyCodable>` whose `data` is the decoded JSON when the response is JSON with a body and `nil` otherwise. It sends through the client's own `BaseApi`, so the client authenticator, default headers, call hook (operation id `request`, the path as the URL template), retries, redirects, timeout and typed errors all apply. An absolute URL is sent as written. It carries the client's credential only when its scheme, host and port are those of the base URL or of an origin given with `RequestOptions(credentialOrigins: ["https://files.example.com"])`; to any other origin the request goes out without it (D950). An unknown method or a path that neither starts with `/` nor is an absolute URL throws `ConfigurationException.invalidRequest` with the canonical text. `request` is not part of `ClientProtocol`, so an existing fake client keeps compiling.
- `close()` on the client is graceful and idempotent: a request in flight finishes (retries included), the `URLSession` the SDK built is released when the last one ends, streams that are still open are cancelled, and a request made afterwards throws `ConfigurationException.invalidState` (`ApiClient has been closed and can no longer send requests`). A `URLSession` you supplied is never invalidated.
- Repeated response headers. `URLSession` joins a repeated header into one string before the SDK sees it, and Foundation exposes no separate lines for it. So `values(forName: "Set-Cookie")` and `cookies` are built with `HTTPCookie.cookies(withResponseHeaderFields:for:)`, which parses each cookie itself, and the rest of a repeated header arrives as the one string the platform gives. `value(forName:)` returns the first value of any header.
- Streaming. An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream`, a `final` class that is an `AsyncSequence` of `Data`, from the one operation method (there is no second method), and `...WithHTTPInfo` returns `ApiResult<ByteStream>` with an empty `rawBody`. When another success status of the operation answers with JSON, the method returns the union of the success bodies instead, read in full, and its binary member holds the bytes (D1067). A `ByteStream` has `statusCode`, the lower-cased `headers`, an idempotent `close()` that aborts the connection instead of draining it, a `readAll()` that reads the rest and leaves the stream closed, and a `description` that shows only the status and the bytes delivered. A stream that is dropped unread is aborted too. The transport gets `ApiClient.sendStreaming(method:url:headers:body:timeout:maxRetries:idleTimeout:)`, which returns an `ApiStreamResponse` (status, headers, an `AsyncThrowingStream<Data, Error>` body, `close()`); its default implementation in a protocol extension throws `ConfigurationException.unsupported` naming the transport, so an injected `ApiClient` that only implements `sendRequest` keeps working for buffered calls. `DefaultApiClient` feeds the body from a `URLSessionDataDelegate` (`URLSession.AsyncBytes` is not available on Linux) and holds the transfer back while more than 1 MiB of the body is unread. It runs the buffered call's header phase (retries, redirects, the end-to-end `timeout`, the header rules) and stops there: the `timeout` ends at the response headers, `TransportOptionsBuilder.idleTimeout(_:)` (default 60000 ms, `0` or `nil` disables) bounds the gap between two reads of the body and throws `NetworkTimeoutException`, and nothing is retried after the first body byte. A stream call asks for the identity encoding unless you set an `Accept-Encoding` of your own, so a body that ends short of its `Content-Length` is detected. A non-2xx status throws the usual typed error with its body read up to 64 KiB. A reset, or a body shorter than its `Content-Length`, throws `StreamException` (a `NetworkException`, status 0). `client.close()` cancels the streams still open; their next read throws the closed-client `ConfigurationException.invalidState`. An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of `Data`, in the operation, its `WithHTTPInfo` form, the protocol and the client facade; a multipart file part is a `BodySource` too, and a list of files is `[BodySource]`; every other body kind keeps its type. `BodySource` is a `final` class: `of(_ data:)`, `ofFile(_ url:)` and `fromFactory(length:_:)` (a closure that makes a fresh `AsyncSequence` of `Data`) are replayable, `once(_ stream: InputStream, length:)` and `once(_ sequence:, length:)` are single use. The body is sent as it is read, never buffered: a known length is the `Content-Length`, an unknown one is chunked. A replayable body is read again for a retry and for a 307 or 308; a single-use body is never retried, never replayed after a 401, and a 307 or 308 is refused with `Refusing to replay a streamed request body`. The SDK never closes an `InputStream` you pass to `once`. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.
- Pagination. A paged operation (D123, D124) gets `<operation>Pages(...)` with the parameters of the base method, in its group class, its `Protocol` and the client facade, returning `Paginator<T, C>`: an `AsyncSequence` of its items (`for try await item in paginator`, also `items()`) whose `pages()` is an `AsyncSequence` of `Page<T, C>` (`items`, `nextCursor` typed like the cursor parameter, and `result`, the `ApiResult` that `WithHTTPInfo` returns with the decoded body in `data`). `C` is the type of the request parameter that starts the next page (a cursor, an offset or a page number), and `Void` for a list whose next page is a URL, the `Link` header's or one in the body. The styles are the token cursor, the id cursor (which ends when a declared `has_more` is false), the offset (the next offset is the one past the items received), the page number (the next page is the one after the page just requested), the `Link` header and the next URL in the body (followed only within the client's origin); a cursor, offset or page that does not advance raises `PaginationException`. The iterators call the page request on demand from the reading task, so nothing is requested before the first read or ahead of it, cancelling the task aborts the request in flight with `CancellationError`, and each loop starts again from the starting position. A cursor, id, offset or page-number `Options` struct gets `withCursor(_:)` so every page is sent with its own value and everything else unchanged. A cursor equal to the one just sent, or a next URL (`Link` or body) to another origin, throws `PaginationException`, a struct that conforms to the root error protocol and is neither an `ApiException` nor a `NetworkException`.
- JSON Lines, JSON text sequences and server-sent events. An operation whose success response is JSON Lines, a JSON text sequence (`application/json-seq`), a `multipart/mixed` that declares an item schema (one item per part) or `text/event-stream` has no buffered method and no `...WithHTTPInfo` variant. It has `<operation>Stream`, an `async throws` method that takes the operation's parameters, its options struct and a trailing `streamOptions: StreamOptions?` (`idleTimeout` and `reconnectDelay` in milliseconds, `maxReconnects`, `lastEventId`, `maxEventBytes`), and returns a `JsonLinesStream<T>` or an `SseStream<T>`; both are `final` classes that are an `AsyncSequence` (`for try await`) with an idempotent `close()`, and the call returns when the first response headers arrive, a failure of that request being thrown there. Both can be read once, by one task at a time. An `SseStream<T>` yields `ServerSentEvent<T>` structs. The item decoder is the SDK's `ObjectSerializer` for a schema type (a payload that does not decode is a `SerializationException`) and the text itself for a string. An SSE stream reconnects with a fresh call (hook, headers and token again) and `Last-Event-ID`; the wait is the server's `retry`, then `Retry-After` on 429, 502, 503 and 504, then `reconnectDelay` doubling to 30 seconds with up to 25% jitter, and cancelling the reading task never reconnects. A JSON Lines call leaves `Accept-Encoding` to URLSession, which asks for a compressed body and decodes it as it arrives (a corrupt compressed body is an `ApiException` with the real status and the `URLError` as `underlyingError`); an SSE call asks for the identity encoding unless you set one, so a quiet feed is never buffered by a decoder. The transport is unchanged: both streams are built on `sendStreaming`.
- A cookie parameter is sent raw when every character is an RFC 6265 cookie-octet; any other character throws `ConfigurationException.invalidArgument` before the request, so the caller percent-encodes it. A `content:` cookie holds a typed value and is serialised to JSON and percent-encoded by the SDK.
- Building a model validates nothing and never throws; an unknown enum string builds no enum (`init(rawValue:)` returns `nil`). Wrong values fail when the SDK decodes a payload, with `SerializationException`.
- A `oneOf` or `anyOf` wrapper exposes typed `is<Variant>` and `as<Variant>` members beside `actualInstance`.
- Credentials come from an argument first and the environment second. Each security scheme authenticator takes its credentials as optional arguments and reads `{PREFIX}_{FIELD}` once, when it is built (`{PREFIX}` is `envVarPrefix`; where two schemes share a field the scheme id is part of the name, so `{PREFIX}_{SCHEME}_{FIELD}`); an empty variable counts as unset, and a credential found in neither place throws `ConfigurationException.invalidArgument` at that point. The generated README lists the exact names. A scheme authenticator initializer that cannot find a credential throws, so every one of them is called with `try`. `Client.fromEnvironment()` reads `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` for the bearer token, or takes a `tokenProvider` callback that runs before every request.
- A security scheme the API marks `deprecated: true` keeps its authenticator, and the authenticator's class comment says so (no `@available(*, deprecated)`, D190); a scheme that declares `oauth2MetadataUrl` exposes it as `public static let metadataUrl` on its authenticator (for example `MachineAuthClientCredentialsAuthenticator.metadataUrl`), which the SDK never fetches.
- The OAuth2 device authorization flow (D191) is `OAuth2DeviceAuthorizationAuthenticator`: `requestDeviceAuthorization()` returns a `DeviceAuthorization` with the user code and verification URI to show, and `pollForToken(_:)` waits with `Task.sleep` between polls until the user approves; before that, a request throws `OAuth2AuthorizationCodeException.deviceTokenNotPolled`.
- HTTP Digest (D192) is `DigestAuthenticator(host:username:password:)`, which throws `ConfigurationException.invalidArgument` for a bad credential; the per-scheme class reads `<PREFIX>_USERNAME` and `<PREFIX>_PASSWORD` like Basic. It sends nothing until the server's 401 challenge, which the SDK answers before replaying the request once. CryptoKit is not on Linux, so MD5 and SHA-256 are written in plain Swift inside the authenticator file, like the PKCE SHA-256, and no package is added.
- A property that is a `$ref` to a string enum with a `default` written beside the reference starts at that member in the initializer and takes it when the key is missing on decode; an explicit `null` stays `nil`.
- Operations are `async throws`. Cancel the Swift `Task` and the in-flight request is cancelled with it (per-call cancellation), and `TransportOptions.builder().cancellationToken(token)` sets a client-level `CancellationToken` (`cancel()`, `isCancelled`) that cancels every call of the client in flight, an open streamed body included, and refuses later ones before anything is sent; either one cancels the call (D202). The client runs the call in a child task that both cancel, so the caller's task-local values still reach the authenticator and the hook. A cancelled call throws the standard library's `CancellationError`, never the timeout error; that type carries no message, so the Swift SDK cannot give it the text `The call was cancelled` that the other SDKs use.
- Error types end in `Error`. Caller mistakes throw `ConfigurationException` and `OAuth2AuthorizationCodeException`. The underlying cause is available as `underlyingError`.
- The default configuration is `Configuration.default`.
- Pass your own `URLSession` with `TransportOptions.session(_:)`.
- **Response decoders.** `TransportOptionsBuilder.contentDecoder(_:_:)` registers a decoder (`TransportOptions.ContentDecoder`, `@Sendable (Data) throws -> Data`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205). A codec that `URLSession` decodes itself cannot be replaced, because the body reaches the SDK already decoded. On Linux libcurl decodes gzip, deflate, br and zstd itself and refuses any other encoding before the SDK sees the response, so there a registered decoder never takes effect.
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `requestContentType:` argument takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes. An operation whose success response declares several media types with different schemas also gets one extra method per non-primary type, named by the operation and a suffix from the type (`getPetPhotoJpeg`, `getPetPhotoPng`), that sends only that type in `Accept` (D294).
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`setPetAvatar`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`setPetAvatarJpeg` for `image/jpeg`, `setPetAvatarPng` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. An OAuth2 client-credentials or password authenticator requests and caches its token per scope set, so a call to such an operation is sent with a token for those scopes (D279).
- `TransportOptions` takes `maxResponseBytes` (off by default): a buffered response whose body, raw or decompressed, passes it fails with `ResponseTooLargeException` (D138); a zero or negative value throws `ConfigurationException.invalidMaxResponseBytes` at `build()`. The body is read through a delegate that counts each chunk URLSession delivers (decoded when it decoded gzip or deflate) and the task's received bytes, refuses a larger `Content-Length` up front, and cancels the task as soon as a count passes the limit; with the limit set, a session the SDK built is copied per call so the counting delegate can be its delegate.
- **Idempotency key.** `TransportOptionsBuilder().idempotencyHeader("Idempotency-Key")` (`nil`, off, by default) adds one random UUID under that header to every call whose method is not GET, HEAD, OPTIONS or TRACE and that carries no header of that name, whatever its case. The key is made once per call, before the call hook starts, and every retry, redirect hop (another origin included) and replay after a 401 sends the same value; each reconnect of an event stream is a new call with a new key. A name that is not a valid header name throws `ConfigurationException.invalidIdempotencyHeader` at `build()`. A transport of your own that conforms to `ApiClient` returns the name from the property `idempotencyHeader`, which is `nil` unless you implement it (D450).
- **SDK version (D409).** `Client.version` is the version of the SDK, the one the default `User-Agent` and the telemetry scope carry.
- **Request controls (D960 to D966).** `BodySource.withFilename` and `withContentType` name a multipart file part; the copies of a single-use source are read once together. The per-call options `omitHeaders` (a list of names) and `requestUrl` leave a default header out of one call and run an operation against a URL the server returned (`ConfigurationException.invalidRequest` for anything but an absolute http or https URL); `RequestOptions` of `request` takes `omitHeaders` and not `requestUrl`. `TransportOptionsBuilder().attemptHeader(name)` numbers every send and `compressRequests(true)` gzips the serialised bodies; both are off by default. Foundation has no gzip encoder and Linux has no importable zlib, so the SDK writes the format itself in plain Swift, the same bytes on every platform and with no dependency. An `ApiClient` of your own is neither numbered nor compressed, and `omitHeaders` leaves out the default headers of the configuration but not those your transport adds itself. Every operation has `<operation>AsRequest`, which returns a `BuiltRequest` and sends nothing, and an operation with a decoded body has `<operation>WithStreamingResponse`, which returns a `ByteStream`. Both are requirements of the group protocol, so a hand-written fake of a group implements them.
- **Path of a decode error.** When a body fails to decode inside a nested value, the `message` and the `errorDescription` of the `SerializationException` end with the path of the property, such as `(at items[2].price)`. The `cause` is still the error the decoder raised (D452).
- A buffered call advertises `gzip, deflate` and then each registered content decoder (D205); a stream call asks for the identity encoding. `URLSession` decodes.
- Initialisms are upper case (`URL`, `ID`, `HTTP`).
- Models have a `copy(...)` method instead of a builder. For an optional property the argument is double optional, so `.some(nil)` clears it and a bare `nil` keeps it.
- A property called `type` keeps that name.
- Testing your code: `<Group>ApiProtocol` (file `<Group>ApiProtocol.swift`) and `ClientProtocol` with an associated type per group, so `Client` keeps its concrete group classes. A requirement cannot carry default arguments, so the protocol lists the full form of each operation and an extension adds the form with only the required parameters (`vendorExtensions.op.signatureArgsRequired`); a call through the protocol that passes some but not all optional parameters must pass the others as `nil`.
- The call hook is `CallHook` with `start(info:headers:)`, which may throw and returns a `CallObserver?` whose `finish(_:)` is called once when the call has ended; `CallHooks.chain(...)` combines several. Set it with `ConfigurationBuilder.callHook(_:)` or with the `callHook:` argument of `Client`, `Client.withToken`, `Client.withAuthenticator` and `Client.fromEnvironment`. `start` and `finish` are `throws` because Swift has no other way to refuse a call or to show that an observer failed; an error from `start` reaches the caller and an error from `finish` is swallowed. `CallInfo` carries `operationId` (as written in the spec), `method`, `urlTemplate`, `url`, `serverAddress` and `clock` (the clock the client was built with); `CallOutcome` carries `statusCode` (0 when no response arrived), `headers` (lower-cased, `nil` when no response arrived), `error` and `duration` (the time from just after `start` returns to the moment the outcome is known, before `finish` runs, on the client's clock; the hook's own time is not counted). The protocols are `Sendable`.
- **Retry notification.** `CallObserver` also has `retry(_:)`, which does nothing unless you implement it. It is called before the wait of each retry with a `RetryInfo` of `attempt` (1 for the first send), `delay` (a `Duration`), `statusCode` (0 when no response arrived) and `error` (`nil` when a status caused the retry). The observers of a chain are told in the order of the hooks, and an error the notification throws is swallowed. The attempts of the replay after a 401 count from 1 again (D451).
- Constraint validation: `ConfigurationBuilder().validateConstraints(true)` checks every request body against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of the models it holds, before it is serialized and before anything is sent (D189). It is off by default. The first violation throws `ConfigurationException.invalidRequestBody`, whose message is `Invalid request body: <path> <rule>`. Lengths count Unicode scalars, a pattern runs in `NSRegularExpression` (ICU, so a look-ahead such as the one in a `^(?!admin)` pattern is enforced) and is skipped when it cannot be compiled, and responses are never checked.
- OpenTelemetry is a recipe, not a shipped adapter: a Swift package cannot declare an optional dependency, and the metrics API of opentelemetry-swift cannot name a unit. The generated README holds the recipe, `OpenTelemetryCallHook`, which records one span per call and hands the request count and the duration in seconds to two closures you supply; the generated test suite compiles and runs that same text.
- With `generateExamples` on, the package declares `examples/` as the executable target `Quickstart`: `examples/quickstart.swift` is an `@main` struct that reads `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` (a missing variable throws `ConfigurationException.invalidArgument`), builds a client with `Client.withToken`, calls the example operation and closes the client with `defer`. `make examples` builds that target under the strict flags and `make examples-run` runs it. `make format` and `make lint` run swift-format on `examples/` too.
- `setTokenParams([String: String])`, `setTokenListener(TokenListener?)`, `restoreToken(OAuth2Token)` and `revokeToken(revocationURL:)` are on every OAuth2 authenticator that asks for tokens and on the OpenID Connect one (D951 to D953). A `TokenListener` is a `@Sendable (OAuth2Token) async throws -> Void`; its error is thrown by the call that obtained the token. `restoreToken` does not wait: the answer of a token request in flight serves the call that asked for it and is not kept. `expiresAt` is `nil` when the server gave no lifetime.
- `OAuth2TokenManager.stop()` ends the manager: a later token request throws `OAuth2TokenException.stopped` ("The token manager has been stopped.") and sends nothing. Stopping twice does nothing.
- **Three states in a PATCH body (D460).** With `threeStateOptional` on, an optional nullable property of a JSON `PATCH` body is a `PatchValue<T>`: `.absent` (the default), `.null` or `.value(value)`. An absent one is not written, a null one is written as `null`, and no optional property of such a body takes its schema default.

Ordered multipart bodies (OpenAPI 3.2, D287). A multipart request body whose schema is an array, or that declares `itemSchema`, takes one ordered `Array` argument typed by the item schema, with no wrapper type. Part `i` is sent with the Content-Type and headers of `prefixEncoding[i]`, and every later part with `itemEncoding`. A part has no `name` in its Content-Disposition. An encoding one level inside a part is supported: the part is sent as a multipart body of its own, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list, and a binary property of a named nested body is sent as base64 text in that JSON form.

Multipart part choices (D297, D298). A part whose Encoding Object lists several content types takes an optional `<part>ContentType` field in its options struct, checked against the list and sent as the part's Content-Type, and a part header with no fixed value takes an optional `<part><Header>` field, sent after the fixed headers when set; a value holding a line break or control character throws `SerializationException`.

## Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In Swift a clock conforms to `SDKClock` (`now()`, `uptime()` and `sleep(for:)`) and is set with `TransportOptions.builder().clock(...)`; the default is `SystemClock`, and `jitter(false)` on the same builder turns jitter off. `CallOutcome` has a public `duration: Duration`, the time from just after the hook's `start` returns to the moment the outcome is known (before `finish` runs), on the client's clock, and `CallInfo` has a public `clock: any SDKClock`, the clock the client was built with, so a hook that needs the start of a call reads it when `start` runs. The call-budget watchdog that bounds real I/O (a `Task.sleep`) stays on real time.

```swift
let transport = try TransportOptions.builder()
    .clock(myClock)
    .jitter(false)
    .build()
```

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/openapi-generator-plus/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`) and the final headers, which it can read and replace, and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the lower-cased response headers (none when no response arrived) and the error the caller receives (none on success). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `CallHook` is the name to look for in this SDK.

```swift
struct SourceHook: CallHook {
    func start(info: CallInfo, headers: inout [String: String]) throws -> (any CallObserver)? {
        headers["X-Source"] = "nightly-job"
        return nil
    }
}

let client = try Client.withToken(
    host: "https://api.example.com",
    accessToken: "your-token",
    callHook: SourceHook()
)
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options are `timeout`, `headers`, `omitHeaders`, `maxRetries`, `rawBody`, `rawQuery` and `requestUrl` (D208, D405, D961, D966). `requestUrl` runs one call against a URL that a server returned; it is not a way to reach another region, because the credential stays at the origin of the base URL.

```swift
let eu = try Client(host: "https://eu.api.example.com", accessToken: "eu-token")
let us = try Client(host: "https://us.api.example.com", accessToken: "us-token")
```

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#renaming-with-a-script)). A schema renamed to `Animal` is generated as `Models/Animal.swift`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `...WithHTTPInfo` variant that returns the status code, the response headers (a `ResponseHeaders` with lower-cased names), the raw body and the decoded data. `headers.get(name)` returns the joined value of a header, or the first line for `Set-Cookie`, and nil when it is absent; `headers.getAll(name)` returns every line in order, so `getAll("set-cookie")` holds every cookie. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A buffered call hands back its whole body as the raw body, and a binary operation hands back a `ByteStream` (see Streaming under Idiom notes); to see or change what goes over the wire, use the call hook above or the transport you supply.

```swift
let result = try await client.pet.addPetWithHTTPInfo(pet: pet)
let status = result.statusCode
let etag = result.headers["etag"]
let raw = result.rawBody

do {
    _ = try await client.pet.addPet(pet: pet)
} catch let error as ApiException {
    print(error.statusCode, error.responseHeaders as Any, error.responseBody as Any)
}
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. Swift has no maintained faker library, so the values come from a small seeded generator (SplitMix64) in the test itself, and no dependency is added. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left empty and `contains` is not applied.

**Browser test.** The SDK has no browser target, so no browser test runs.

## Known limits

- Model names: a schema key is named by the shared rule in all twelve SDKs: the whole key in PascalCase, accents removed, `Model` and a hash when no letter or digit is left, and at most 128 characters (D296, [comparison](../comparisons/model-names.md)).
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- A request body and a JSON, text or form response body are read whole into memory. Only a binary, a JSON Lines or JSON text sequence and a server-sent events response is a stream. A stream call on a `URLSession` you supplied uses that session's own timeouts and delegate rules. Apple's `URLSession` does not fail on a compressed body it cannot decode but hands it over as it arrived, so a corrupt compressed JSON Lines body ends with a `SerializationException` at its first line there, and with an `ApiException` carrying the real status on Linux.
- On Linux there is no proxy support and no CA pinning (D290). A proxy, `caCertPath` or `verifySsl(false)` throws a `ConfigurationException` whose message names the way out: the `https_proxy` and `http_proxy` environment variables, which libcurl reads, the `URLSessionCertificateAuthorityInfoFile` environment variable for a process-wide CA bundle (the value `INSECURE_SSL_NO_VERIFY` turns verification off), or your own `ApiClient` on AsyncHTTPClient. SOCKS proxies are rejected on every platform.
- The redirect rules are the SDK's on every platform. On Linux, `URLSession` sends no body on a redirect it follows, so a 307 or 308 that keeps its method and has a body is sent again by the SDK itself.
- On Linux a repeated response header other than `Set-Cookie` arrives as one comma-joined string, which is what RFC 9110 5.3 makes equal to the separate lines. The SDK splits `Set-Cookie` itself.
- The library builds for macOS 13, iOS 16, tvOS 16 and watchOS 9 and on Linux. The generated tests need Docker through testcontainers-swift, which does not compile for iOS, tvOS or watchOS: the manifest adds that product to the test target on macOS, Linux and Windows only, and the suites that start containers carry `.enabled(if: containersSupported)`, so on the other platforms they are skipped (not removed) while every other test still builds and runs, and the library target builds on iOS. The tests build and run with the Swift 6.1 toolchain or newer (`#expect(throws:)` returning the error needs Swift Testing 6.1). A model named like an Objective-C runtime type (`Category`, `Protocol`, `Method`, `Selector`, `Ivar`) is aliased in the tests, because Foundation re-exports those types on the Apple platforms.
- `format: date` and `format: time` are plain strings, so they are not validated.
- `format: decimal` is `ExactDecimal`, which holds up to 38 significant digits; a bare `type: number` is `Double` and loses exactness.
- Query, form and multipart parameters are held in dictionaries, so their wire order is not the order in the spec.
- A body with a declared charset other than UTF-8 (such as `windows-1252` or `shift_jis`) can decode incorrectly.
- An unknown enum value throws when decoding.
- An optional nullable property cannot tell an absent key from an explicit `null`.
- `allOf` with a discriminator is not implemented yet.
- A `default` written beside a `$ref` is applied only when the reference points at a string enum; for any other referenced type the property stays `nil` until it is set.
- Schema constraints (`pattern`, `minLength`, `maximum` and so on) are not enforced by the client unless `validateConstraints` is on (D189, see Idiom notes).
- Callbacks and webhooks, XML bodies, Link Objects and mutual TLS are out of scope in every language.
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. The `threeStateOptional` option adds one for PATCH bodies (D460).
- Operations are asynchronous only, as `async throws` methods, by decision D111. There is no blocking variant of an operation, because each SDK follows the style of its own language. Call it from your language's async machinery.
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/openapi-generator-plus/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- A security requirement that names several schemes together (for example a bearer token and an API key) sends the credentials of all of them, by decision D116. The client must hold every credential of the requirement; an alternative the client holds only in part is used only when no other alternative is complete. A requirement that names one scheme works as before.
- The OpenID Connect authenticator sends a nonce and checks the claims of the `id_token` (nonce, issuer, audience, expiry), but it does not verify the token's signature, by decision D140. Signature checking can be added later without changing the public API, because the discovery document already names the provider's keys (`jwks_uri`).
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.
- A model named `Task` does not break the SDK's own code, which writes `_Concurrency.Task` (D254). Your own code that imports the models and writes `Task` gets the model, so write `_Concurrency.Task` there. `Data`, `URL` and `Date` are not yet written in a qualified form, so a model with one of those names would clash with Foundation in the SDK.
- A property named like its model, such as `AccessToken` in the model `AccessToken`, is generated as `AccessTokenValue` (D268). The JSON name is unchanged.

## Comparison

swift-openapi-generator, Apple's generator for Swift clients and servers, is a client and server generator built on a runtime with `ClientTransport` and `ClientMiddleware` protocols. It does not implement security schemes, so this SDK's authenticators have no upstream counterpart, and it ships retries and timeouts only as examples, where this SDK has them built in. Its generated output was not run in this comparison, so the rows about generated code shape, size and throughput are marked not verified. The feature-by-feature verdicts are in [the swift-openapi-generator comparison](../comparisons/swift-openapi-generator.md) (issue [#153](https://github.com/mridang/openapi-generator-plus/issues/153)).

## Under review

These are ideas from a type review in November 2026. None of them is decided, and none changes the generated SDK today.

- SDK-owned `LocalDate` and `LocalTime` types for `date` and `time`, so those values are validated. This needs no dependency and no floor change.
- `URL` for `uri`. The review recommends keeping `String`, because `URL` parsing differs between Apple platforms and Linux and rejects link templates.
- Renaming `ISO8601Duration.swift`, since the wire form it handles is protobuf-JSON and not ISO 8601.
- An unknown-case fallback on enums for forward compatibility.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. The hook runs in the operation's own task after the credential await, so a task-local context is intact; the base-api tests prove this with a test-owned `@TaskLocal`.

- **Secrets (D288).** A `format: password` property is a `SecretString` (`description` and `dump()` print `***`, `expose()` returns the value). Its `Codable` conformance reads and writes the plain string, so the wire bytes do not change, and it is `ExpressibleByStringLiteral`. The conformance is the codec of the models, so encoding a `SecretString` with `JSONEncoder` outside the SDK writes the value in clear too (D406). `ApiKeyAuthenticator`, `BasicAuthenticator` and `BearerAuthenticator` hold a `SecretString` and have an initializer for it beside the `String` one.
