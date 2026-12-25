# C#

The C# generator (`csharp-plus`, class `BetterCSharpCodegen`) produces a NuGet package. It sends requests with `System.Net.Http.HttpClient` and serializes with `System.Text.Json`, and its generated project has no third-party runtime package dependencies. This page lists the supported versions, the type mapping, the dependencies, the generator options and the idioms. The shared pipeline is in [how-it-works.md](../how-it-works.md) and the cross-language type table is in [types.md](../types.md).

## Supported versions

| What | Version | Where it comes from |
|---|---|---|
| Target framework | `net10.0` | `<TargetFramework>` in the generated `.csproj` |
| C# language version | 14 | `<LangVersion>14</LangVersion>` |
| .NET SDK for building | 10.0 or newer | the generated README |

The floor is written once, in the project file above. The support policy is that the floor is the oldest .NET runtime still in security support, and a runtime that reaches end of support is dropped in a major release. .NET 10 is a long-term-support release, supported until November 2028; .NET 8 left support on 2026-11-10. The enum converters stay hand-written so wire values are explicit and unknown values throw.

## Type mapping

| OpenAPI | C# type | Notes |
|---|---|---|
| `string`, `format: date` | `DateOnly` | |
| `string`, `format: date-time` | `DateTimeOffset` | keeps the offset |
| `string`, `format: time` | `TimeOnly` | |
| `string`, `format: duration` | `TimeSpan` | sent and read as a protobuf-JSON duration string such as `3600s` through a custom converter; ISO-8601 calendar durations such as `P1Y2M` are not supported |
| `string`, `format: uuid` | `Guid` | |
| `string`, `format: byte` | `byte[]` | base64 on the wire |
| `string`, `format: binary` | `BodySource` for a raw request body; `ByteStream` (a `Stream`) for a response | the response body is read as you consume it and the request body is sent as it is read, see Streaming |
| `string`, `format: uri` | `Uri` | |
| `string`, `format: email`, `hostname`, and plain `string` | `string` | no dedicated type |
| `string`, `format: ipv4`, `ipv6` | `System.Net.IPAddress` | read from the plain address text only (a leading zero, a prefix length, a zone id, brackets, whitespace, shorthand such as `1` and the wrong family fail with `SerializationException`) and written in canonical text; a `decimal` holds about 28 digits, and a larger number fails instead of being rounded |
| `integer`, `format: int32` | `int` | |
| `integer`, `format: int64` | `long` | |
| `integer`, no format | `long` | 64 bits, the same as `int64` |
| `number`, `format: float` | `float` | |
| `number`, `format: double` | `double` | binary floating point, so not for money |
| `number`, no format, or `format: decimal` | `decimal` | exact base-10 arithmetic Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). |
| `boolean` | `bool` | |
| `array` | `List<T>` | |
| `array` with `uniqueItems` | `HashSet<T>` | Strings are written in code point order and numbers in numeric order. |
| `object` with `additionalProperties` | `Dictionary<string, T>` | `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form `object` | `object?` | `System.Text.Json` decodes it as a `JsonElement` |
| optional or nullable property | `T?` | an absent key and an explicit `null` read the same and neither is written back; a required and nullable property keeps its key and is written as `null` |
| `enum` | C# `enum` | each enum has its own JSON converter; an unknown value fails with `SerializationException`; `ToString()` gives the member name, not the wire value |
| `oneOf`, `anyOf` | a wrapper: a `record` for `anyOf` and for a discriminated `oneOf` base, a class for a plain `oneOf` | see Idioms |
| file upload and download | `BodySource` upload (a multipart file part is one too), `ByteStream` download | same as `binary` |

Models are `record`s with `init`-only properties and `required` members.

A tuple (`prefixItems`) has no class of its own: its public type is the language's positional `ValueTuple`, such as `(decimal, decimal, string)`, with one element per declared item in order (`ValueTuple<T>` for a single item). Every property, parameter and response that names the tuple takes that type. It is written and read as a JSON array of exactly that many elements, and a shorter or longer array fails with `SerializationException`.

## Dependencies

The packed library has no runtime package references. Everything it uses ships in the .NET base class library: `HttpClient`, `System.Text.Json`, `System.Net`.

| Reference | Why |
|---|---|
| `Microsoft.CodeAnalysis.NetAnalyzers` 10.0.100 (private, analyzer only) | static analysis at build time with warnings as errors; it does not flow to consumers |
| `ModelJsonContext.cs` | the `JsonSerializerContext` that names every type the SDK reads or writes, so JSON needs no reflection (D470) |
| `ModelShapes.cs` | the constructor and the `init` accessors the decoder builds each model with (D471) |

The project also builds with documentation file and symbol package (`.snupkg`) output, and its tests run on xunit; those are not consumer dependencies.

## Generator options

| Option | Default | Effect |
|---|---|---|
| `packageName` | `OpenApi` | NuGet package id, root namespace and source folder name |
| `packageVersion` | `1.0.0` | NuGet package version; defaults to `info.version` when that is a valid version |
| `sourceFolder` | `src` | directory that holds the project |
| `targetFramework` | `net10.0` | target framework moniker of the library project; only `net10.0` is accepted until a Docker spec builds the SDK on another one (#904) |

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

The model namespace is always `Models` and the API namespace is always `Api`; they are not options.

## Idioms

- **Sharing a client (D201).** One `Client` (and the `DefaultApiClient` under it) is safe to share across threads and tasks: build it once, keep it for the life of the program like an `HttpClient`, and each call gets the response to its own request.
- **Errors.** Failures derive from `OpenAPIException`. `ApiException` carries an HTTP response or a transport failure with `StatusCode`, `ResponseBody`, `ResponseHeaders`, `RequestMethod` and `RequestPath` (without the query string), and its text has a `Request: GET /items/7` line after the status line. `NetworkException` and `NetworkTimeoutException` mean no response arrived; `TooManyRequestsException` is HTTP 429.
- **Retries.** Two retries by default (`TransportOptionsBuilder.MaxRetries(n)`, `0` turns them off), after a network error before any response and after 408, 409, 429 and 5xx except 501. The wait starts at 0.5 seconds, doubles up to 8 seconds, loses up to 25% to jitter and is replaced by `Retry-After` (at most 60 seconds). Retries share the end-to-end timeout, which defaults to 10 000 ms, headers are rebuilt on every retry, and a single-use `BodySource`, or a multipart body with a single-use file part, is never retried.
- **Idempotency key.** `TransportOptionsBuilder.IdempotencyHeader("Idempotency-Key")` (off by default) adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE; every retry, redirect and replay of the call sends the same value, a key you send yourself is kept, and an invalid header name is an `ArgumentException` (D450).
- **SDK version (D409).** `Client.SdkVersion` is the version of the SDK, the one the default `User-Agent` and the telemetry scope carry.
- **Request controls (D960 to D966).** `BodySource.WithFilename` and `WithContentType` name a multipart file part. The per-call options `OmitHeaders` (a list of names) and `RequestUrl` leave a default header out of one call and run an operation against a URL the server returned (an `ArgumentException` for anything but an absolute http or https URL). `RequestAsync` takes `OmitHeaders` and not `RequestUrl`. `TransportOptions.Builder().AttemptHeader(name)` numbers every send and `CompressRequests(true)` gzips the serialised bodies with `GZipStream`, in Blazor WebAssembly too; both are off by default, and an `IApiClient` of your own gets neither until it implements `AttemptHeaderFor` and `CompressesRequestsFor`. A transport written before these options still compiles and works; `OmitHeaders` then leaves out the default headers of the configuration, and the default headers of the transport itself stay until it implements the overload with `omitDefaultHeaders`. Every operation has `<Operation>AsRequestAsync`, which returns a `BuiltRequest` and sends nothing, and an operation with a decoded body has `<Operation>WithStreamingResponseAsync`, which returns a `ByteStream`.
- **Response decoders.** `TransportOptionsBuilder.ContentDecoder(name, decoder)` registers a decoder (`Func<byte[], byte[]>`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205).
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `requestContentType` argument takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes.
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`SetPetAvatarAsync`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`SetPetAvatarJpegAsync` for `image/jpeg`, `SetPetAvatarPngAsync` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. An OAuth2 client-credentials or password authenticator requests and caches its token per scope set, so a call to such an operation is sent with a token for those scopes (D279).
- **Response size.** `TransportOptionsBuilder.MaxResponseBytes(n)` (off by default) caps a buffered response body: a body that passes it, raw or decompressed, fails with `ResponseTooLargeException`, a direct subclass of `ApiException` that carries the status, the headers and `Limit` and is never retried (D138). Streamed responses are not capped.
- **Cancellation.** Every operation ends with `CancellationToken cancellationToken = default`. Cancelling raises `OperationCanceledException`, distinct from `NetworkTimeoutException`. `TransportOptionsBuilder.CancellationToken(...)` sets a client-level token that is linked with each call's token. It covers a streamed body for its whole life: cancelling it while the body is open aborts the connection, and the next read raises the same error.
- **Secrets (D288).** A `format: password` property or parameter is a `SecretString` (its `ToString()` is `***`, `Expose()` returns the value). A plain `string` converts to it implicitly (`FromString` is the named form), so `Password = "value"` still compiles. `SecretStringConverter` in `ObjectSerializer` writes and reads the plain JSON string, so the wire bytes do not change. `ApiKeyAuthenticator`, `BasicAuthenticator` and `BearerAuthenticator` hold a `SecretString` and take either form.
- **Authentication.** Basic, bearer and API key authenticators, plus OAuth 2 and OpenID Connect. After a 401 from an OAuth 2 or OpenID Connect call the cached access token is dropped and the request is sent once more. Each per-scheme authenticator (for example `PetStoreBasicAuthenticator`) takes its credentials as optional arguments. A value you pass wins; otherwise the constructor reads the scheme's environment variable once, and an empty variable counts as unset. A credential that is neither passed nor set fails the constructor with `InvalidOperationException` that names the variable. The variable is `{PREFIX}_{FIELD}` in upper snake case (`ACME_TOKEN`, `ACME_CLIENT_SECRET`); when two schemes have a field of the same name, each is qualified with its scheme id (`ACME_SERVICE_TOKEN_TOKEN`). The host is never read from a per-scheme variable. A bearer authenticator also accepts a `tokenProvider` callback in place of a token, called before every request, and it wins over the environment. **Credentials per scheme.** `new Client(host, <scheme>: ..., transportOptions)` takes one optional argument per distinct security scheme, named after the scheme in camel case (`petStoreBasic`, `apiKeyHeader`), typed as that scheme's authenticator. Each operation uses the credential of the scheme its spec requires; when it lists several schemes the first one you passed wins, and an operation whose schemes you passed none for is sent without a credential. There is no per-call scheme override, so the `<Operation>Options` records carry no authenticator. `Client(IAuthenticator)` remains for one credential that applies to every operation. `Client.FromEnvironment()` reads the host and bearer token from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` once when the client is built; arguments win over the environment.
- **Security scheme metadata (D190).** A security scheme marked `deprecated: true` gets a sentence saying so in its generated authenticator's doc comment (no deprecation attribute), and a scheme that declares `oauth2MetadataUrl` exposes that URL on its authenticator as `public const string MetadataUrl`; it is not fetched.
- **Device authorization (D191).** A scheme with a `deviceAuthorization` flow gets an `OAuth2DeviceAuthorizationAuthenticator`: `RequestDeviceAuthorizationAsync()` returns the `DeviceAuthorization` record (in the `Auth.OAuth` namespace) with the user code and verification URI to show, and `PollForTokenAsync(authorization)` awaits the interval between polls until the user approves it.
- **HTTP Digest (D192).** A `type: http, scheme: digest` scheme gets a `DigestAuthenticator(host, username, password)`, which throws `ArgumentException` for a bad credential; the per-scheme class reads its scheme's variables like basic. The first request goes without credentials, `BaseApi` answers the 401 `WWW-Authenticate: Digest` challenge (through the `internal` `IChallengeAuthenticator` interface) and replays the request once (buffered and streaming), and later requests carry the answer up front with the nonce count incremented. MD5 and SHA-256 come from `System.Security.Cryptography`; no dependency was added, and CA5351 is turned off for that one file in `.editorconfig` because RFC 7616 makes MD5 the default. Negotiate is not supported.
- **Models are never validated when built.** Constructors and `init` accessors accept any value, including `null` for a required property, and the union factories accept `null`; nothing throws when you build a model in code. A payload is checked only when it is decoded: a required property that arrives as `null` and an enum string outside the declared set fail with `SerializationException` (wrapping the `JsonException` that names the property or the value).
- **Cookie parameters.** A cookie parameter is sent exactly as given when every character is a legal RFC 6265 cookie-octet (that includes `%`, so a value you percent-encoded yourself goes out unchanged). A value with a space, quote, comma, semicolon, backslash, control character or non-ASCII character fails with `ArgumentException` before any request, and you percent-encode it first. The SDK does not encode cookie values for you.
- **Object-valued query and header parameters.** A model or any `IDictionary` passed as a query or header parameter is written by its wire names per its style (D139): `form` exploded as one `key=value` entry per property, `form` not exploded as `name=k1,v1,k2,v2`, `simple` as `k1,v1,k2,v2`. A `null` entry is left out and a nested object fails with `SerializationException`.
- **Immutability.** Models are records with `init`-only properties; copy one with a `with` expression. The copy is shallow, so a list or dictionary property still refers to the same collection.
- **Unions.** A `oneOf` or `anyOf` model is an immutable wrapper built with a typed factory (`Wrapper.FromVariant(value)`) and read with `IsVariant()` and `AsVariant()`; it also exposes `ActualInstance` and `MatchedInstances`, and it has a custom JSON converter. An `anyOf` wrapper is a `record` because a discriminated variant can only inherit from a record (CS8864), so `==` compares its retained variants by value, and its `ToString()` still returns the class name. A plain `oneOf` wrapper is a class (nothing extends it), so `==` compares references as before. An operation with several `2xx` responses returns a union decoded by the status that arrived.
- **Optional arguments.** Optional parameters are C# optional arguments, and per-call `Timeout`, `MaxRetries`, `Headers`, `OmitHeaders`, `RawQuery`, `RawBody` and `RequestUrl` go in the generated `<Operation>Options` record. Every operation has one, including an operation with no parameters and no security requirement, whose record holds only those seven settings and has no `Auth` property. `RawQuery` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused with `ArgumentOutOfRangeException` before the request is sent (D208). `RawBody` is an `IReadOnlyDictionary<string, object?>` that is merged into the top level of a JSON object body after the documented properties, in the order of the map; a key named like a documented property replaces its value where it stands, a call with no request body sends the map as its whole `application/json` body, and a body that is not a JSON object (a form, multipart, binary, array or scalar body) is refused with `ArgumentException` (`rawBody can only be added to a JSON object body`) before anything is sent (D405). The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- **Undocumented endpoints (D405).** `client.RequestAsync(method, path, query, headers, body, options, cancellationToken)` sends a request to an endpoint the document does not describe through the same pipeline as a documented call (the client's authenticator, the default headers, the call hook with the operation id `request` and the path as the URL template, retries, redirects, the timeout and the typed errors) and returns an `ApiResult<object?>` whose `Data` is the decoded JSON (`Dictionary<string, object?>`, `List<object?>`, `string`, `long` or `double`, `bool`, `null`) when the response is JSON and not empty. `query` is an `IReadOnlyDictionary<string, object?>` (a list value repeats the key, `null` is left out), `headers` an `IReadOnlyDictionary<string, string>` that wins over the default headers, and `body` any JSON value (`null` sends none). `RequestOptions` holds `Timeout`, `MaxRetries`, `CredentialOrigins` and `OmitHeaders`; the cancellation is the `CancellationToken`. An unknown method or a path that neither starts with `/` nor is an absolute http or https URL is refused with `ArgumentException` before anything is sent. An absolute URL is sent as written. It carries the client's credential only when its scheme, host and port are those of the base URL or of an origin given with `new RequestOptions { CredentialOrigins = ["https://files.example.com"] }`; to any other origin the request goes out without it (D950). The method is on the `Client` class and not on `IClient`, so a hand-written fake of the interface keeps compiling.
- **Lifecycle.** The client is `IDisposable`, and `Dispose()` is graceful and idempotent. The first call marks the client closed and returns; requests that already started finish, and the last one releases the transport. A request issued after that fails with one error, `InvalidOperationException` with the message `ApiClient has been closed and can no longer send requests`. Only a transport the SDK created is released: an `HttpClient` or `HttpMessageHandler` you passed in through `TransportOptions` is never disposed. Cancellation stays per request, through the `CancellationToken` argument.
- **Streaming.** An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream`, a `sealed` class that extends `Stream`, from the one operation method (there is no second method), and `...WithHttpInfoAsync` returns `ApiResult<ByteStream>` with an empty `RawBody`. When another success status of the operation answers with JSON, the method returns the union of the success bodies instead, read in full, and its binary member holds the bytes (D1067). A `ByteStream` has `StatusCode`, the lower-cased `Headers`, an idempotent `Dispose()` that aborts the connection instead of draining it, a `ReadAllAsync()` that reads the rest and leaves the stream disposed, and a `ToString()` that shows only the status and the bytes delivered; dispose it with `await using`. The transport gets `IApiClient.SendStreamingAsync(method, url, headers, body, refreshHeaders, timeout, maxRetries, idleTimeout, cancellationToken)`, a default interface method that fails with `NotSupportedException` naming the transport, so an injected `IApiClient` keeps working for buffered calls. `timeout` stops at the response headers, and `TransportOptionsBuilder.IdleTimeout(ms)` (default `60000`, `0` or `null` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. A reset or a body shorter than its `Content-Length` raises `StreamException`, a `NetworkException` with status 0; a non-2xx status raises the usual typed error with up to 64 KiB of its body and never returns a stream. `Dispose()` on the client cancels the streams that are still open, and their next read raises the `InvalidOperationException` of a closed client. An operation whose success response is JSON Lines, a JSON text sequence, a `multipart/mixed` that declares an item schema (one item per part) or server-sent events has no buffered method and no `WithHttpInfoAsync` variant: it has `<Operation>StreamAsync(args, options, StreamOptions? streamOptions = null, cancellationToken)` returning `Task<JsonLinesStream<T>>` or `Task<SseStream<T>>`, both `IAsyncEnumerable<T>` and `IAsyncDisposable` (`await foreach`; leaving the loop early disposes the stream and aborts the connection). `SseStream<T>` yields `ServerSentEvent<T>` (`Id`, `Event` defaulting to `message`, `Data`, `Retry`, `Raw`), reconnects after a clean end, a network error or an idle timeout through the whole call pipeline (fresh headers and authentication, `Last-Event-ID` when it is not empty), and `StreamOptions` (`IdleTimeout`, `MaxReconnects`, `ReconnectDelay`, `LastEventId`, `MaxEventBytes`) tunes both. The generator option `sseTerminator` names a data value that ends the stream.
- **Uploads.** An operation whose request body is raw binary takes a `BodySource` (`sealed`, in the SDK namespace) in every signature (the operation, `...WithHttpInfoAsync`, the `I<Group>Api` interface): `BodySource.Of(byte[])`, `BodySource.OfFile(string)` and `BodySource.FromFactory(Func<Stream>)` (optionally with a length) are replayable, `BodySource.Once(Stream)` (optionally with a length) is single use. The body is sent as it is read, never buffered: a known length sends `Content-Length`, an unknown one is chunked. A replayable body is opened again for a retry after a 5xx, a 429 or a network error and for a 307 or 308; a single-use body is never retried (the original error is raised unchanged), a redirect that would need it again raises `ApiException` with `Refusing to replay a streamed request body`, and a 401 token refresh and an SSE reconnect follow the same rule. The SDK never disposes a stream passed to `Once`, and disposes the streams it opened from a file or a factory when each send ends. `ToString()` shows the kind and the length, never the content. A custom `IApiClient` receives the `BodySource` as the `body` and reads it with `Open()`. It is replayed for a retry, a 307 or 308 redirect or a 401 token refresh only when every file part is replayable; a single-use part is never retried, and a redirect that needs the body again raises `Refusing to replay a streamed request body`. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable. A multipart part that declares several content types takes an optional property named after the part and the suffix `ContentType` (such as `ImageContentType`), which must be one of the declared types and is sent as the part's Content-Type (D297). A part header with no fixed value takes an optional property named after the part and the header (such as `NoteXNoteId`), which is sent after the fixed headers (D298).
- **Pagination.** A GET list that the shared detector finds paged (a token or id cursor query parameter, an offset or page-number query parameter, a `Link` header declared on the response, or a next URL in the body; D123, D124) has `<Operation>PagesAsync(args, options, cancellationToken)` beside its plain method, in the class and in the `I<Group>Api` interface. It is a synchronous method that returns `Paginator<T, TCursor>` (`T` the item type, `TCursor` the nullable type of the cursor parameter such as `string?`, `int?` for an offset or page number, `string?` for a `Link` or next URL list), an `IAsyncEnumerable<T>` with `Items()` and `Pages()` (an `IAsyncEnumerable<Page<T, TCursor>>`); `Page<T, TCursor>` has `Items` (read-only), `NextCursor` (null on the last page, always null for `Link` and next URL lists) and `Result`, an `IApiResult` (status code, headers, raw body, `Data` as an object; cast it to `ApiResult<T>` of the page type for the typed body). The cursor is an optional query parameter, so it lives in the `<Operation>Options` object, whose internal `WithCursor(cursor)` (generated for a paged operation only) gives each page its own cursor and leaves the caller's options untouched. The method sends nothing; each iteration builds a fresh page sequence (an async iterator, so nothing runs before the first `MoveNextAsync`), so a second loop starts again, a page is an ordinary `...WithHttpInfoAsync` call, and a failed page raises from the read that needed it. The token the method takes cancels every page request, and the token given to `WithCancellation` is linked with it. A cursor equal to the one just sent, or a `Link` that points back at the page just read or leaves the origin of the client, delivers the page it came with and raises `PaginationException` (a direct child of the root exception, not an `ApiException`) from the next read. A `Link` page is requested through a private `<Operation>PageAsync(args, pageUrl, cancellationToken)` that replaces the path with the absolute URL, so authentication, headers and the options apply to it as to any call, and `BaseApi` joins an authentication query to a URL that already has one with `&`. How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does. A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.
- **Raw responses.** Every operation has a `...WithHttpInfoAsync` variant returning `ApiResult<T>`. An operation whose success responses declare headers also gets a sealed `<Operation>ResponseHeaders` class in `Api/Options/`, beside its Options record, whose `From(result.Headers)` reads each declared header case-insensitively into a nullable property of its declared type and raises `SerializationException` for a value that does not parse (D168). A declared `Set-Cookie` header is a list of its lines, read through `GetValues`. A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type, read the same way from the error's response headers (D295). An operation whose success response declares several media types with different schemas also gets one extra method per non-primary type, named by the suffix table, such as `GetPetPhotoJpegAsync`, that sends only that type in `Accept` (D294).
- **Custom transport.** `TransportOptionsBuilder.HttpClient(...)` and `HttpMessageHandler(...)` carry requests on your own client or handler; combining them with `Proxy`, `CaCertPath` or `VerifySsl(false)` fails in `Build()` with `ArgumentException`. You can also implement `IApiClient` and inject it.
- **Constraint validation (D189).** `Configuration.Builder().ValidateConstraints(true)` (or the `validateConstraints` constructor argument; default off, read as the `ValidateConstraints` property) checks every request body that is a model or a list of models, and the models it holds, against `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` before anything is sent, and throws `ArgumentException` with `Invalid request body: <path> <rule>` (for example `tier.level must be greater than or equal to 0`). Lengths count runes, a pattern is searched with `System.Text.RegularExpressions` and skipped when it does not compile; the checks live in the `internal static class ConstraintValidator`.
- **Hooks and telemetry.** `ICallHook.Start(info, headers)` runs once per operation call, after the headers are final, and may edit them; the `ICallObserver` it returns is finished exactly once with a `CallOutcome` (`StatusCode`, lower-cased `Headers`, `Error`, `Duration`), and `CallInfo` carries `Clock`, the clock the client was built with. `Duration` is the time from the moment `Start` returns to the moment the outcome is known, on the client's clock, so the hook's own time is excluded and the duration covers building the request, authentication, retries, backoff and reading the body. Set it with `ConfigurationBuilder.CallHook(hook)` or the trailing `callHook` argument of the `Client` constructors and `WithToken`, `WithAuthenticator` and `FromEnvironment`; `ICallHook.Chain(...)` combines several. The observer may also implement `Retry(RetryInfo info)`, called before each wait with `Attempt`, `Delay`, `StatusCode` (0 when no response arrived) and `Error`; the default implementation does nothing (D451). A transport of your own reports retries when it implements the `SendRequestAsync` and `SendStreamingAsync` overloads that take `onRetry`. It runs above the transport, so it also fires with a transport you supplied. `OpenTelemetryCallHook` records one span, `http.client.request.count` and `http.client.request.duration` per call with the base class library `ActivitySource` and `Meter` (named after the package), so it needs no package: add the source and the meter to your OpenTelemetry setup. The duration histogram records `CallOutcome.Duration`, so it follows the client's clock; an `IMeterFactory` may be passed to its constructor. The trace headers are written with `DistributedContextPropagator.Current`, or with the propagator given as the second argument of `OpenTelemetryCallHook(meterFactory, propagator)`.
- **Trimming and Native AOT.** The SDK works with `PublishTrimmed` and `PublishAot` and adds no trim or AOT warning: the project sets `IsAotCompatible`, which runs the analysers in every build, and JSON goes through the source-generated `ModelJsonContext` (D470). In an application published this way a type the document does not name, such as an anonymous object or a list of a type no operation uses in a free-form value, has no metadata and fails with `SerializationException`; use a `Dictionary<string, object>`, a `List<object>` or a `JsonNode`. On the JIT such a type is read by reflection.
- Testing your code: `I<Group>Api` (file `I<Group>Api.cs`, named by an `apiFilename` override in `BetterCSharpCodegen`) and `IClient : IDisposable`. `Client` implements `IClient` and each group property through an explicit implementation, so `client.Pet` keeps its concrete type. The interface repeats the default parameter values of the class.
- With `generateExamples` on, the project ships `examples/Quickstart/` (`Quickstart.csproj` and a top-level `Program.cs`) that builds a client with `Client.WithToken` from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN`, awaits the example operation and disposes the client with `using var`. It is a project of its own with the same analyzer settings as the SDK, the test project leaves `examples/**` out of its compile items, `make examples` builds it and `make examples-run` runs it.
- `REFERENCE.md` lists every operation with an example that passes what the operation requires (D970). A value no example can make up, such as a file or a string with a pattern, is an argument of the example's function, and a deprecated operation has its deprecation text instead of a call. The examples are compiled with the fences of the README. With `codeSamples` on, the same calls are also written to `code-samples.overlay.yaml`, an OpenAPI Overlay that adds them to the document as `x-codeSamples`.
- The reason, the replacement, the version and the removal date of a deprecated operation, read from `x-speakeasy-deprecation-message`, `x-speakeasy-deprecation-replacement` and `x-ms-deprecation`, are in the message of `[Obsolete]`, which the compiler prints (D971).
- An operation marked `alpha`, `beta` or `preview` by `x-fern-availability` says in its documentation that it is a pre-release (D972). `[Experimental]` is not used, because it stops the build of every caller until they silence it.
- `SetTokenParams(IReadOnlyDictionary<string, string>)`, `SetTokenListener(Func<OAuth2Token, CancellationToken, Task>?)`, `RestoreToken(OAuth2Token)` and `RevokeTokenAsync(revocationUrl, cancellationToken)` are on every OAuth2 authenticator that asks for tokens and on the OpenID Connect one (D951 to D953). An exception the listener throws is thrown by the call that obtained the token. `ExpiresAt` is `null` when the server gave no lifetime.
- `OAuth2TokenManager.Stop()` ends the manager: a later token request faults with `OAuth2TokenException` and the message "The token manager has been stopped." and sends nothing. Stopping twice does nothing.
- **Three states in a PATCH body (D460).** With `threeStateOptional` on, an optional nullable property of a JSON `PATCH` body is a `PatchValue<T>`; an initializer assigns the value or `null`, and one that does not name it leaves the property absent. An absent one is not written, a null one is written as `null`, and no optional property of such a body takes its schema default.

Ordered multipart bodies (OpenAPI 3.2, D287). A multipart request body whose schema is an array, or that declares `itemSchema`, takes one ordered `List` argument typed by the item schema, with no wrapper type. Part `i` is sent with the Content-Type and headers of `prefixEncoding[i]`, and every later part with `itemEncoding`. A part has no `name` in its Content-Disposition. An encoding one level inside a part is supported: the part is sent as a multipart body of its own, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list, and a binary property of a named nested body is sent as base64 text in that JSON form.

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/openapi-generator-plus/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`, `clock`, the clock the client was built with) and the final headers, which it can read and replace (the first attempt's authentication runs before `start`, so the headers include `Authorization`), and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the lower-cased response headers (none when no response arrived), the error the caller receives (none on success) and the duration, the time from the moment `start` returns to the end of the call, on the client's clock (the hook's own time is excluded). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `ICallHook` is the name to look for in this SDK.

```csharp
using var client = Client.WithToken("https://api.example.com", "your-token", callHook: new TimingHook());

internal sealed class TimingObserver(CallInfo info) : ICallObserver
{
    public void Finish(CallOutcome outcome) =>
        Console.WriteLine(
            $"{info.OperationId} {outcome.StatusCode} {outcome.Duration.TotalMilliseconds} ms");
}

internal sealed class TimingHook : ICallHook
{
    public ICallObserver? Start(CallInfo info, IDictionary<string, string> headers)
    {
        headers["X-Caller"] = "billing";
        return new TimingObserver(info);
    }
}
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options are `timeout`, `headers`, `omitHeaders`, `maxRetries`, `rawBody`, `rawQuery` and `requestUrl` (D208, D405, D961, D966). `requestUrl` runs one call against a URL that a server returned; it is not a way to reach another region, because the credential stays at the origin of the base URL.

```csharp
using var eu = Client.WithToken("https://eu.api.example.com", "eu-token");
using var us = Client.WithToken("https://us.api.example.com", "us-token");
```

Disposing one client does not affect the other.

### Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines, the transport budget and the call duration in `CallOutcome.Duration`; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In C# the clock is a `System.TimeProvider` (`GetUtcNow()`, `GetTimestamp()` and `CreateTimer(...)`, which `Task.Delay` uses for its waits) and is set with `TransportOptions.Builder().TimeProvider(...)`; the default is `TimeProvider.System`, and `Jitter(false)` on the same builder turns jitter off. `OpenTelemetryCallHook` takes no clock of its own: its duration is `CallOutcome.Duration`, which the SDK measures on the clock you inject, and a hook that needs the start of a call reads `CallInfo.Clock`. The C# SDK keeps no watchdog on real time.

```csharp
sealed class FixedClock : TimeProvider
{
    public override DateTimeOffset GetUtcNow() => DateTimeOffset.Parse("2026-01-01T00:00:00Z");
}

var options = TransportOptions.Builder().TimeProvider(new FixedClock()).Jitter(false).Build();
```

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#renaming-with-a-script)). A schema renamed to `Animal` is generated as `Models/Animal.cs`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `...WithHttpInfoAsync` variant that returns the status code, the lower-cased response headers (a `ResponseHeaders` container with `GetValues(name)` and `TryGetValues(name, out values)`, see the readme), the raw body and the decoded data. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A live response object is not exposed, because that would need streaming (see [decisions](../decisions.md)); to see or change what goes over the wire, use the call hook above or the transport you supply.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

```csharp
ApiResult<Pet> result = await client.Pet.AddPetWithHttpInfoAsync(pet);
int status = result.StatusCode;
string? etag = result.Headers.GetValueOrDefault("etag");
string raw = result.RawBody;

try
{
    await client.Pet.AddPetAsync(pet);
}
catch (ApiException e)
{
    Console.WriteLine($"{e.StatusCode} {e.ResponseHeaders} {e.ResponseBody}");
}
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from Bogus (`Bogus` 35.6.1), a test-only dependency. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left empty and `contains` is not applied.

**WebAssembly.** The generated SDK builds for `browser-wasm` (checked with the browser platform analyzer, CA1416, and by a Blazor WebAssembly app that references it) and for `wasi-wasm` (a console app that references it). `CSharpWasmSpec` runs these builds and is opt-in with `-Dwasm.csharp=true`, so it never runs in CI. On the browser the SDK uses the browser's `fetch` (D301, D299): a proxy, a custom CA bundle or disabled TLS verification is refused when the options are built, the browser decodes the body and negotiates the content encoding, the browser follows redirects, and digest authentication computes MD5 in managed code. No browser run is tested. The WASI build is compile-only: the analyzer reports `BrotliStream` and `System.Net.Mime.ContentType` as unsupported on WASI, so the HTTP transport is not supported there.

## Known limits

- Model names: a schema key is named by the shared rule in all twelve SDKs: the whole key in PascalCase, accents removed, `Model` and a hash when no letter or digit is left, and at most 128 characters (D296, [comparison](../comparisons/model-names.md)).
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- In an application published trimmed or with Native AOT, the serializer handles only the types the document names and the free-form values listed under "Trimming and Native AOT" (D472).
- A JSON, text or form request body and a JSON, text or form response body are read and sent whole. A binary response, a JSON Lines or JSON text sequence response and a server-sent events response are streams, and a raw binary request body is a `BodySource` that is sent as it is read; a multipart body streams its file parts (see Uploads).
- A multipart request body keeps the subtype the spec declares (`multipart/mixed`) with a generated boundary; a declared value that is not a plain `multipart/<token>` is sent as `multipart/form-data`.
- Schema constraints (`pattern`, `minLength`, `maxLength`, `minimum`, `maximum`, `multipleOf`, `minItems`, `maxItems`) are not checked by the SDK by default. `System.Text.Json` enforces required members, integer ranges and wire types, and nothing else. `Configuration.Builder().ValidateConstraints(true)` turns on the opt-in check of request bodies (D189).
- `dependentRequired` and `dependentSchemas` are not enforced.
- Webhooks and callbacks, XML bodies, Link Objects and `mutualTLS` security schemes are not generated. For mutual TLS, configure the certificate on your own `HttpClientHandler`.
- Only `http://` and `https://` proxies are accepted; SOCKS is rejected with `ArgumentException`.
- A header repeated by the server keeps every line as its own value and is never joined: `GetValues(name)` returns every value and `TryGetValues(name, out values)` reports presence; take the first with `GetValues(name).FirstOrDefault()`.
- The SDK writes no logs; wrap the transport with a `DelegatingHandler` to log.
- An API group whose name is a Visual Basic keyword (a tag such as `me`, `error` or `module`) is reached through a property with the `Api` suffix, `client.MeApi`, because the .NET analyzer rule CA1716 rejects such a name on the `IClient` interface.
- No `LICENSE` file is generated.
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. The `threeStateOptional` option adds one for PATCH bodies (D460).
- Operations are asynchronous only, as `Task`-returning `...Async` methods, by decision D111. There is no blocking variant of an operation, because each SDK follows the style of its own language. Call it from your language's async machinery.
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/openapi-generator-plus/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- A security requirement that names several schemes together (for example a bearer token and an API key) sends the credentials of all of them, by decision D116. The client must hold every credential of the requirement; an alternative the client holds only in part is used only when no other alternative is complete. A requirement that names one scheme works as before.
- The OpenID Connect authenticator sends a fresh nonce with each authorization URL and checks the `id_token` claims (nonce, issuer, audience, expiry with 60 seconds of clock skew) on the code exchange, but it does not verify the token's signature, by decision D140. Signature checking can be added later without changing the public API, because the discovery document already names the provider's `jwks_uri`.
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.
- A model named `Task`, `Stream` or `Uri` does not break the SDK's own code, which writes `global::System.Threading.Tasks.Task` and the other built-in names in full (D254). Your own code that imports the models and writes `Task` unqualified still gets `CS0104`, so write `global::System.Threading.Tasks.Task` there too.
- A property named like its model, such as `AccessToken` in the model `AccessToken`, is generated as `AccessTokenValue` (D268). The JSON name is unchanged.

## Under review

These are proposals from a review of the type mapping against current .NET. None of them is decided, and none changes what the generator produces today.

- Map free-form objects to `System.Text.Json.Nodes.JsonNode` or `JsonElement` instead of `object`.
- Do not adopt the union types of C# 15 now: they need .NET 11, a short-support release, and would push the floor well above the oldest supported runtime.
- Keep `TimeSpan` with the protobuf-JSON converter for durations, and document that ISO-8601 calendar durations are unsupported.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. Reads `Activity.Current` through `DistributedContextPropagator.Current`; the header path has no thread hand-off.
