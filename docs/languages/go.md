# Go

The `go-plus` generator (`BetterGoCodegen`) produces a Go module with one file per API tag, one struct per model, an `ApiClient` interface with a `DefaultApiClient`, authenticators, typed errors and a `_test.go` suite. It uses the standard library `net/http`. For the rules shared by all twelve languages see [how it works](../how-it-works.md), for the type table across languages see [types](../types.md), and for settled cross-language choices see [decisions](../decisions.md).

## Versions and support policy

The generated `go.mod` declares `go 1.26.0`, and the generated README says Go 1.26 or newer. The floor follows one rule: it is never newer than the oldest Go release that has not reached end of life. When that release reaches end of life the floor moves up. The generator itself builds and checks the golden module in a Go 1.26 toolchain image.

The module also builds for `GOOS=js GOARCH=wasm` (the browser, where Go runs `net/http` on top of `fetch`), `GOOS=wasip1 GOARCH=wasm` and, with TinyGo 0.42 or later, for TinyGo's `wasm` and `wasip1` targets. Retry classification is the same on every target: a TLS or certificate failure is never retried. TinyGo's `crypto/tls` does not declare `CertificateVerificationError`, `RecordHeaderError` or `AlertError`, so on TinyGo the check recognises those failures by the `tls: ` prefix of the error text, and the x509 errors by type. Runtime HTTP from a WASI host is not checked.

## Type mapping

| OpenAPI type and format | Go type | Notes |
|---|---|---|
| `string` | `string` | Also used for `email`, `hostname` and unknown formats; a `password` is a `SecretString`. |
| `string` / `ipv4`, `ipv6` | `netip.Addr` | A leading zero, a prefix length, a zone id, brackets, whitespace and the wrong family fail the decode with a `*SerializationException`; an address is written in canonical text. |
| `string` / `date` | `civil.Date` | A calendar date from `cloud.google.com/go/civil`. The text form is `YYYY-MM-DD`, and a value that is not a real date (`2024-02-30`) fails the decode. |
| `string` / `date-time` | `models.DateTime` | A `time.Time` wrapper. The wire form has a numeric offset (never `Z`) and a fixed three-digit millisecond fraction. |
| `string` / `time` | `string` | No standard library type. `iso8601.go` ships `FormatTimeOfDay` and `ParseTimeOfDay` for callers who want a `time.Time`. |
| `string` / `duration` | `time.Duration` | The standard library type (D145). The models and the serializer write it as the protobuf-JSON string such as `"3600s"`, not ISO 8601 and not `encoding/json`'s nanosecond count. |
| `string` / `uuid` | `uuid.UUID` | From `github.com/google/uuid`. Written in lower case. |
| `string` / `byte` | `[]byte` | Written as padded standard base64; anything else, a line break included, fails the decode. |
| `string` / `binary`, file bodies | `*ByteStream` (an `io.ReadCloser`) for downloads, `*BodySource` for a raw upload and for a multipart file part | The response body is read as you consume it and the request body is sent as it is read, see Streaming. |
| `string` / `uri` | `string` | Checked as an absolute URI on decode. Not `url.URL`, because `url.Parse` lowercases the scheme, so the text would not round-trip (D146). |
| `integer` / `int32` | `int32` | |
| `integer` / `int64` | `int64` | |
| `integer` with no format | `int64` | |
| `number` / `float` | `float32` | |
| `number` / `double`, `number` with no format | `float64` | |
| `number` / `decimal`, `string` / `decimal` | `decimal.Decimal` (`github.com/shopspring/decimal`) | Exact (D135). The digits are read from the JSON text, never through a `float64`. A `number` decimal is written as a bare JSON number in plain notation with every digit and trailing zero it holds; a `string` decimal is read only from a JSON string and written back as one. A bare `number` with no format stays a lossy `float64`. Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). The decimal library is always a dependency, whether or not the specification uses `format: decimal` (D204). |
| `boolean` | `bool` | |
| `array` | `[]T` | |
| `array` with `uniqueItems` | `models.Set[T]` | Slice-backed, so `T` may be any type, including a slice or a model that holds one. Repeated values are dropped on decode. Strings are written in code point order and numbers in numeric order. |
| `object` with `additionalProperties` | `map[string]T` | `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form `object`, any type | `any` | |
| nullable | `*T` | A required nullable property keeps its key in the output. An optional nullable property with a schema default is `models.Nullable[T]` (D289): unset it writes the default, null writes `null`, and a value writes the value. |
| `enum` | named string type with constants | Marshalling and unmarshalling reject values outside the enum. A `$ref` to an enum with a `default` next to it starts at that member, whether the model is built with its `New` function or decoded without the key. A constant is the name of its type followed by the member (`StatusActive`); when a model or another constant already has that name, the constant takes the suffix `Value` (`StatusActiveValue`). |
| `oneOf`, `anyOf` | struct holding an `any` value | Has `MarshalJSON` and `UnmarshalJSON`. Variants are tried in declaration order, or chosen by the discriminator when there is one. A schema that only refers to a union is that union. A union has no `match` method, because Go has no exhaustive switch and a method cannot take a type parameter (D1103). |

A `prefixItems` tuple of two to eight items is a type alias of a generic Go tuple, `tuple.Tuple2` to `tuple.Tuple8` from the public package `pkg/tuple`, so a schema with `number, number, string` items becomes `type GeoPoint = tuple.Tuple3[float64, float64, string]`, with fields `V0` to `V2`. The value is written and read as a JSON array of exactly that many elements: a shorter or longer array fails the decode with an error and writes nothing partial. A tuple of one item or of more than eight items is a generated struct with the same array encoding instead. The alias is the public name of the type, and its fields are the way in.

## Dependencies

Runtime modules, from the generated `go.mod`:

| Module | Version | Used for |
|---|---|---|
| `github.com/andybalholm/brotli` | v1.2.1 | Decoding `br` responses |
| `github.com/klauspost/compress` | v1.18.6 | Decoding `zstd` responses |
| `github.com/google/uuid` | v1.6.0 | The `uuid` type |
| `github.com/shopspring/decimal` | v1.6.0 | The `decimal.Decimal` type for `format: decimal` (pure Go, arbitrary precision) |
| `cloud.google.com/go` | v0.121.4 | The `civil.Date` type for `format: date` (the `civil` package imports only the standard library) |
| `go.opentelemetry.io/otel`, `otel/metric` and `otel/trace` | v1.47.0 | Trace-context propagation, and the `pkg/otelhook` adapter (the core package imports none of them) |

HTTP is the standard library. Other requirements in the manifest are for the generated tests and tooling (`testcontainers-go`, the OpenTelemetry SDK, and a `tool` block with `gotestsum`, `staticcheck`, `gofumpt` and `gocover-cobertura`). `make audit` runs `govulncheck` at a pinned version through `go run`, so it is not in the manifest (D181). Dependencies that need cgo are not accepted.

## Options

| Option | Default | What it does |
|---|---|---|
| `packageName` | `openapiclient` | Name of the generated module. |
| `packageVersion` | `1.0.0` | Version written to the README. Defaults to `info.version` when that is a valid version |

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

- **Sharing a client (D201).** One client (and the `DefaultApiClient` under it) is safe for concurrent use by many goroutines, like `http.Client`: build it once and share it, and each call gets the response to its own request. The test suite runs under the race detector.
- Every operation takes `ctx context.Context` as its first parameter. Cancelling it cancels the call. `NewTransportOptionsBuilder().Context(ctx)` sets a client-level context, merged with the call context: cancelling either one cancels the call in flight, and a call that starts after it is cancelled sends nothing (D202). It covers a streamed body for its whole life: cancelling it while the body is open aborts the connection, and the next read returns the same error. The error wraps `context.Canceled` (`the call was cancelled: context canceled`) and is never a `*NetworkTimeoutException`. `Close()` on the client is graceful and idempotent: it marks the client closed and releases the connections the SDK created, a request already in flight finishes, a later request returns `ErrClientClosed`, and a transport you supplied is never closed.
- Errors are values. Caller mistakes are exported sentinels you match with `errors.Is` (for example `ErrMissingRequiredParameter`, `ErrInvalidTimeout`, `ErrTransportConflict`, `ErrClientClosed`). SDK errors implement `Unwrap` and `As`. Error strings start in lower case, as `staticcheck` requires.
- An operation whose success response declares headers has an `options.<Operation>ResponseHeaders` struct beside its Options struct, with one getter per declared header in its declared type (a pointer, or a slice for an array, nil when absent) and `options.New<Operation>ResponseHeadersFrom(result.Headers)`, which returns a `*SerializationException` naming a header whose value does not parse (D168). A 4xx, 5xx or default error response that declares headers has its own `options.<Operation><Status>ResponseHeaders` type, read the same way from the error's response headers (D295), and an operation whose success response declares several media types with different schemas has one extra method per non-primary type, named by the type suffix (`GetPetPhotoJpeg`, `GetPetPhotoPng`), which sends only that type in Accept (D294).
- Optional operation parameters live in an `opts.<Operation>Options` struct. Per-call settings (`WithTimeout`, `WithHeaders`, `WithMaxRetries`, `WithShouldRetry`, `WithRawBody`, `WithRawQuery`, `WithRequestContentType`) are trailing variadic `RequestOption` values. Every operation takes them, including one with no parameters and no security, which has no options struct at all; Go does not generate an empty one, because the variadic tail already carries `timeout`, `headers`, `maxRetries` and `rawQuery`. `WithRawQuery(string)` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else returns `ErrInvalidRawQuery` before the request is sent (D208). The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- **Schema defaults in a struct literal (D225, D289).** A model written as a struct literal does not go through its `New` function, so `MarshalJSON` writes the schema default of an optional property that is unset. An optional nullable property with a default is a `models.Nullable[T]` whose zero value is unset, so a struct literal that leaves it unset writes the default, and a field set to `models.NewNull[T]()` writes `null`. A required nullable property is the exception: its nil pointer is its null (D222). Build the model with its `New` function to start from the defaults.
- Credentials come from an argument, then the environment. The constructor of each per-scheme authenticator (for example `auth.NewPetStoreBasicAuthenticator`) takes its credentials as strings; an empty string is read once, when the authenticator is built, from the variable of that scheme, and an empty variable counts as unset. A credential found in neither place returns an error that matches `auth.ErrMissingCredential` (the root package re-exports it as `ErrMissingCredential`) and names the variable, so every per-scheme constructor returns `(T, error)`. A Bearer scheme also has `New<Scheme>AuthenticatorWithProvider(host, provider)`, which calls a `func(ctx) (string, error)` for every request and reads no variable, so a provider you pass always outranks the environment (D108); `auth.NewApiKeyAuthenticatorWithProvider(host, name, provider, location)` does the same for an API key in a header, a query parameter or a cookie. The variable is `{PREFIX}_{FIELD}` in upper snake case (`ACME_TOKEN`, `ACME_CLIENT_SECRET`), or `{PREFIX}_{SCHEME}_{FIELD}` when two schemes have a field of the same name; the generated README lists them. The host is not read from a per-scheme variable. `New<Client>WithToken(host, accessToken, ...)` reads `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` the same way.
- A security scheme the API marks `deprecated: true` keeps its authenticator, and the authenticator's type comment says so in the middle of its first paragraph, so it is not a `Deprecated:` paragraph that staticcheck reports (D190); a scheme that declares `oauth2MetadataUrl` exposes it as the package-level constant `<Authenticator>MetadataURL` (for example `oauth.MachineAuthClientCredentialsAuthenticatorMetadataURL`), which the SDK never fetches.
- The OAuth2 device authorization flow (D191) is `oauth.OAuth2DeviceAuthorizationAuthenticator`: `RequestDeviceAuthorization()` returns a `DeviceAuthorization` with the user code and verification URI to show, and `PollForToken(authorization)` blocks, sleeping the interval between polls, until the user approves; before that, `AuthHeadersOrError` returns `ErrDeviceTokenNotPolled` (`must call PollForToken() before making API requests`).
- HTTP Digest (D192) is `auth.NewDigestAuthenticator(host, username, password)`, which returns `ErrDigestUsernameEmpty`, `ErrDigestCredentialsControlChar` or `ErrDigestUsernameQuote` for a bad credential; the per-scheme constructor reads `<PREFIX>_USERNAME` and `<PREFIX>_PASSWORD` like Basic. It sends nothing until the server's 401 challenge, which the SDK answers (through the `auth.ChallengeAuthenticator` interface) before replaying the request once; MD5 and SHA-256 come from the standard library, and no dependency was added.
- One client can hold a credential for every security scheme: `New<Client>WithCredentials(host, Credentials{...}, transport)` takes a `Credentials` struct with one optional `Authenticator` field per scheme, named after the scheme (`PetStoreBearer`, `ApiKeyHeader`). Each operation uses the scheme its spec requires: the first scheme it accepts, in spec order, that has a credential, so a credential is never sent to an operation that does not accept its scheme. An operation declared without security sends none. There is no per-call override of the scheme, so an Options struct has no auth field. `New<Client>(authenticator, transport)` keeps a single authenticator for every secured operation.
- A cookie parameter is sent as you give it when every character is a legal RFC 6265 cookie-octet, so percent-encode a value yourself first; a value with an illegal character (space, `;`, `,`, `"`, `\`, a control character or non-ASCII) fails with `ErrInvalidCookie` before anything is sent.
- Building a model never validates: `New<Model>` and the `With` methods accept any value, including an unknown enum member. Validation, and the loud failure on an unknown enum value, happen only when a payload is decoded.
- Configuration is built with `NewConfigurationBuilder()` and `NewTransportOptionsBuilder()`.
- **Retry decision.** `WithShouldRetry(func(retry RetryInfo, byDefault bool) bool)` decides for one call whether a failed attempt is sent again (D1101), and an operation whose document sets `x-fern-retries: {disabled: true}` is sent once (D1102). The function has no error to return, and a panic in it is not recovered.
- **Default query parameters (D1100).** The client option `WithDefaultQueryParams(map)`, or `NewConfigurationBuilder().DefaultQueryParams(map)`, adds query parameters to every request except the OAuth2 token and OpenID Connect discovery requests; one the call sends itself under the same name wins. A Go map has no order, so they are sent in name order.
- **Idempotency key.** `NewTransportOptionsBuilder().IdempotencyHeader("Idempotency-Key")` (off by default) names a header that carries one generated UUID version 4 on every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call, before the call hook starts, and every retry, redirect hop (another origin included) and replay after a `401` sends the same value. A header of that name in the default or the per-call headers, in any case, is kept instead. `Build()` refuses a name that is not a valid header name with `ErrInvalidIdempotencyHeader` (D450). A custom `ApiClient` carries no transport options, so its calls get no key.
- **Request controls (D960 to D966).** `BodySource.WithFilename` and `WithContentType` name a multipart file part. The options `WithOmitHeaders(names...)` and `WithRequestURL(url)` leave a default header out of one call and run an operation against a URL the server returned (`ErrInvalidRequestURL` for anything but an absolute http or https URL). `NewTransportOptionsBuilder().AttemptHeader(name)` numbers every send and `CompressRequests(true)` gzips the serialised bodies with `compress/gzip`; both are off by default. Every operation has `<Operation>AsRequest`, which returns a `*BuiltRequest` and sends nothing, and an operation with a decoded body has `<Operation>WithStreamingResponse`, which returns a `*ByteStream`.
- **SDK version (D409).** The `Version` constant of the package is the version of the SDK, the one the default `User-Agent` and the telemetry scope carry.
- **Decode errors.** The text of a `*SerializationException` ends with the path of the value when it is nested in the body, such as `(at items[2].price)` (D452). The error below it is still reached with `errors.As`, for example a `*json.UnmarshalTypeError`.
- **Response decoders.** `NewTransportOptionsBuilder().ContentDecoder(name, decoder)` registers a decoder (`ContentDecoder`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205).
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `WithRequestContentType` call option takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `unsupported request content-type "<type>" for <Operation>; declared types are [...]` (Go starts an error with a lower-case letter and quotes with `%q`). The Accept header is the declared list, and a binary body goes out and comes back as raw bytes.
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`SetPetAvatar`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`SetPetAvatarJpeg` for `image/jpeg`, `SetPetAvatarPng` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. An OAuth2 client-credentials or password authenticator requests and caches its token per scope set, so a call to such an operation is sent with a token for those scopes (D279).
- `TransportOptionsBuilder.MaxResponseBytes(*int64)` is off by default: a buffered response whose body, raw or decompressed, passes it fails with `*ResponseTooLargeException` (an `*ApiException` with the real status, never retried); zero or a negative value fails `Build()` with `ErrInvalidMaxResponseBytes` (D138).
- You can supply your own HTTP stack with `TransportOptionsBuilder.HttpClient` (anything with `Do(*http.Request)`) or `RoundTripper`. Combining that with the SDK's own proxy, TLS or pool settings fails `Build()` with `ErrTransportConflict`, and the SDK never closes a client you supplied.
- Testing your code: every group has `<Group>ApiInterface` and the `Client` group fields are typed as those interfaces, so `&pkg.Client{Pet: fake}` is a client of fakes whose `Close()` returns nil. `ClientInterface` is the top-level client: one accessor method per group named after the group type (`PetApi()` returns `PetApiInterface`, the `Pet` field), plus `Close()`, and `*Client` implements it, so code that depends on it can be handed a fake. A fake embeds the group interface so only the operations it fakes are written.
- **Call hook.** `CallHook` is one small hook around every operation call: `Start(ctx, CallInfo, headers map[string]string) (CallObserver, error)` runs once per call after the headers are final and may edit them, and returns a `CallObserver` (or `nil`) whose `Finish(CallOutcome)` runs exactly once on every way the call can end. Go returns the error `Start` would throw: it reaches the caller unchanged, nothing is sent and `Finish` is not called; a panic in `Finish` is recovered. Set it with `NewConfigurationBuilder().CallHook(hook)` or, on a client, the trailing `WithCallHook(hook)` option of the `New<Client>` constructors; `CallHookFunc` adapts a function and `ChainCallHooks(a, b)` combines hooks. `CallInfo` has `OperationID` (as written in the spec), `Method`, `URLTemplate`, `URL` (no query string or fragment), `ServerAddress` and `Clock` (the clock the client was built with); `CallOutcome` has `StatusCode` (`0` when no response arrived), the lower-cased `Headers` (`nil` when none arrived), the `Error` the caller receives and `Duration`, the time the call took on the client's clock: the clock is read just after `Start` returns (so the hook's own time is excluded) and again when the outcome is known, before `Finish` runs, so the duration covers the send, a re-authentication after a `401`, retries, backoff and reading the body, and excludes the first attempt's authentication, which runs before `Start` so that the hook sees the `Authorization` header. The hook runs above the transport, so it also fires with your own `HttpClient`.
- **Retry notification.** An observer that also has a `Retry(RetryInfo)` method, the `RetryObserver` interface, is told of each retry before its wait: `RetryInfo` has `Attempt` (1 for the first send), `Delay` (a `time.Duration`, as `CallOutcome.Duration`), `StatusCode` (`0` when no response arrived) and `Error` (`nil` when a status caused the retry). It is a second interface, so an observer written against `CallObserver` keeps compiling; `ChainCallHooks` tells its observers in the order of the hooks, and a panic in `Retry` is recovered (D451).
- **Operation metadata (D1140).** `CallInfo` also carries `Tags`, `Summary`, `Deprecated`, `Security` (one entry per alternative, each a `[]SecurityRequirement` of `Scheme` and `Scopes`) and `Extensions` (name to JSON text, a `map`, so without an order), copied for each call, so a hook may change them. Because of the slices and the map, two `CallInfo` values can no longer be compared with `==`. The doc comment of every operation method shows the tags, the deprecation, the security and the extensions. Go cannot carry an annotation on a method, so there is none. A hook refuses a call by returning an error from `Start`.
- **Constraint validation.** `NewConfigurationBuilder().ValidateConstraints(true)` checks every request body against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of the models it holds, before anything is sent (D189). It is off by default. The first violation is returned as an error that matches `ErrInvalidRequestBody` with `errors.Is`, with the message `Invalid request body: <path> <rule>` (the capital letter is kept so the text is the same in every SDK). Lengths count runes, a pattern runs in the RE2 engine of `regexp` and is skipped when RE2 cannot compile it (a look-ahead, for example), and responses are never checked.
- **OpenTelemetry adapter.** `otelhook.New(opts...)` in `pkg/otelhook` (options `WithTracerProvider`, `WithMeterProvider`, `WithPropagator`) is a `CallHook` that records one span (named with the operation id, kind client), the counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`) per call, with `http.request.method`, `url.template`, `server.address`, `http.response.status_code` and `error.type`. It uses the OpenTelemetry API only and writes `traceparent` itself.
- Initialisms are upper case (`URL`, `ID`, `HTTP`).
- A model struct can be created without its required properties. Decoding enforces them.
- A property named like a method every model declares (`String`, `Equal`, `MarshalJSON`, `UnmarshalJSON`, `ActualInstance`, `MatchedInstances`, `GetAdditionalProperties`, `WithAdditionalProperties`) is the field `String_`, with a trailing underscore: Go refuses a field and a method of the same name, and the trailing underscore keeps the field exported. The wire name stays `String`.
- Every model has `Equal(other *<Model>) bool`, a structural comparison of every field, nested models, slices, maps and additional properties included (D144). It never panics, a nil receiver equals only a nil argument, and there is no hash method, because a model with a slice or map field cannot be a Go map key.
- With `generateExamples` on, the module ships `examples/quickstart/main.go`, a `package main` that builds a client from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN`, calls the example operation and closes the client; `make examples` vets and builds everything under `examples/` and `make examples-run` runs the quickstart. `go vet ./...` and `staticcheck ./...` cover it, and `make docs` skips it.
- `REFERENCE.md` lists every operation with an example that passes what the operation requires (D970). A value no example can make up, such as a file or a string with a pattern, is an argument of the example's function, and a deprecated operation has its deprecation text instead of a call. The examples are compiled with the fences of the README. With `codeSamples` on, the same calls are also written to `code-samples.overlay.yaml`, an OpenAPI Overlay that adds them to the document as `x-codeSamples`.
- The reason, the replacement, the version and the removal date of a deprecated operation, read from `x-speakeasy-deprecation-message`, `x-speakeasy-deprecation-replacement` and `x-ms-deprecation`, are in the `Deprecated:` paragraph of the method and of the interface member, which staticcheck and gopls print (D971).
- An operation marked `alpha`, `beta` or `preview` by `x-fern-availability` says in its documentation that it is a pre-release (D972). The language has no marker for it that leaves a caller's build alone, so the documentation is all there is.
- **Three states in a PATCH body (D460).** With `threeStateOptional` on, an optional nullable property of a JSON `PATCH` body is a `models.Nullable[T]`: its zero value is absent, `models.NewNull[T]()` is null and `models.NewNullable(value)` is a value. An absent one is not written, a null one is written as `null`, and no optional property of such a body takes its schema default.

### Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In Go a clock is any value with `Now() time.Time`, `Since(t time.Time) time.Duration` and `Sleep(ctx context.Context, d time.Duration) error` (`petstore.Clock` names that interface), passed with the `WithClock` client option; the default is the system clock, and `Jitter(false)` on the transport options builder turns jitter off. `CallOutcome.Duration` is set on every outcome, measured from just after the hook's `Start` returns, and a call hook reads the same clock from `CallInfo.Clock` instead of keeping its own. An observer that a chain started before a later hook refused the call is finished with no duration, because the chain never returned. The socket timeouts that the HTTP engine enforces itself stay on real time.

```go
transport, err := petstore.NewTransportOptionsBuilder().Jitter(false).Build()
if err != nil {
	return err
}
client, err := petstore.NewClientWithToken("https://api.example.com", "your-token", transport, petstore.WithClock(fixedClock))
```

Ordered multipart bodies (OpenAPI 3.2, D287). A multipart request body whose schema is an array, or that declares `itemSchema`, takes one ordered slice argument typed by the item schema, with no wrapper type. Part `i` is sent with the Content-Type and headers of `prefixEncoding[i]`, and every later part with `itemEncoding`. A part has no `name` in its Content-Disposition. An encoding one level inside a part is supported: the part is sent as a multipart body of its own, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list, and a binary property of a named nested body is sent as base64 text in that JSON form.

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/kaminoid/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`) and the final headers, which it can read and replace, and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the lower-cased response headers (none when no response arrived) and the error the caller receives (none on success). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `CallHook` is the name to look for in this SDK.

```go
hook := petstore.CallHookFunc(func(ctx context.Context, info petstore.CallInfo, headers map[string]string) (petstore.CallObserver, error) {
    headers["X-Caller"] = "billing"
    return nil, nil
})
client, err := petstore.NewClientWithToken("https://api.example.com", "your-token", nil, petstore.WithCallHook(hook))
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Logging every call

The SDK logs nothing unless you add the logging hook: `petstore.WithCallHook(petstore.NewLoggingCallHook(nil))`. It writes to `slog.Default()`, or to a `*slog.Logger` of your own with `NewLoggingCallHook(logger)`.

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warn record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). At level -8, below debug, it also writes the names of the headers, never their values. The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.RequestBodySize`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `ChainCallHooks`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect `log/slog` to OpenTelemetry in your application. The decision is D1123 in [decisions](../decisions.md).

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options are `timeout`, `headers`, `omitHeaders`, `maxRetries`, `rawBody`, `rawQuery`, `requestUrl` and `shouldRetry` (D208, D405, D961, D966, D1101). `requestUrl` runs one call against a URL that a server returned; it is not a way to reach another region, because the credential stays at the origin of the base URL.

```go
eu, err := petstore.NewClientWithToken("https://eu.api.example.com", "eu-token", nil)
if err != nil {
    return err
}
defer eu.Close()
us, err := petstore.NewClientWithToken("https://us.api.example.com", "us-token", nil)
if err != nil {
    return err
}
defer us.Close()
```

Closing one client does not affect the other.

### Undocumented fields and endpoints (D405)

`WithRawBody(map[string]any)` is a per-call option like `WithRawQuery`. It is merged into the top level of a JSON object body after the documented properties; a key with the wire name of a documented property replaces its value where it stands, and any other key is added at the end. A Go map has no order, so those other keys are added in sorted order. An operation with no request body sends the map as the whole body with `Content-Type: application/json`, and an empty map adds nothing. A body that is not a JSON object (a form, multipart, binary, array or scalar body) makes the call return `ErrInvalidRawBody` (`rawBody can only be added to a JSON object body`) before anything is sent.

`client.Request(ctx, method, path, query, headers, body, opts...)` sends a request to an endpoint the document does not describe through the same pipeline as a documented call (the client's authenticator, default headers, call hook with the operation id `request`, retries, redirects, timeout, typed errors) and returns an `*ApiResult[any]`. `Data` holds the decoded JSON when the response is JSON and not empty. `opts` are the usual `RequestOption` values (`WithTimeout`, `WithMaxRetries`, `WithHeaders`, `WithShouldRetry`); there is no separate `RequestOptions` type, because that name is the transport struct. A method outside `GET`, `HEAD`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS` and `TRACE` returns `ErrUnsupportedMethod`, and a path that neither starts with `/` nor is an absolute `http` or `https` URL returns `ErrInvalidRequestPath`. An absolute URL is sent as written. It carries the client's credential only when its scheme, host and port are those of the base URL or of an origin given with `WithCredentialOrigins("https://files.example.com")`; to any other origin the request goes out without it (D950).

```go
result, err := client.Request(ctx, "POST", "/v1/experimental", map[string]any{"verbose": true}, nil, map[string]any{"name": "rex"})
```

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#normalising-the-specification)). A schema renamed to `Animal` is generated as `pkg/models/animal.go`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `...WithHTTPInfo` variant that returns the status code, the lower-cased response headers, the raw body and the decoded data. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A live response object is not exposed; to see or change what goes over the wire, use the call hook above or the transport you supply. A binary response is the exception in one respect: it is a `*ByteStream` whose body is read as you consume it (see Streaming).

```go
result, err := client.Pet.AddPetWithHTTPInfo(ctx, pet, nil)
if err == nil {
    status, etag, raw := result.StatusCode, result.Headers["etag"], result.RawBody
    _, _, _ = status, etag, raw
}

var apiErr *petstore.ApiException
if errors.As(err, &apiErr) {
    fmt.Println(apiErr.StatusCode(), apiErr.ResponseHeaders(), apiErr.ResponseBody())
}
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `*ByteStream`, an `io.ReadCloser`, from the one operation method (there is no second method), and `...WithHTTPInfo` returns `*ApiResult[ByteStream]` with an empty `RawBody`. When another success status of the operation answers with JSON, the method returns the union of the success bodies instead, read in full, and its binary member holds the bytes (D1067). A `ByteStream` has `StatusCode()`, the lower-cased `Headers()`, an idempotent `Close()` that aborts the connection instead of draining it, a `ReadAll()` that reads the rest and leaves the stream closed, and a `String()` that shows only the status and the bytes delivered.

```go
stream, err := client.Pet.GetPetAvatar(ctx, petID)
if err != nil {
    return err
}
defer func() { _ = stream.Close() }()
_, err = io.Copy(file, stream)
```

The transport gets a second interface, `StreamingApiClient`, with `SendStreaming(method, url, headers, body, opts)`, which returns an `*ApiStreamResponse` (status, headers, open body). Go interfaces carry no default method, so it is separate from `ApiClient` and the SDK checks for it at call time (D118): an injected `ApiClient` that only implements the buffered calls keeps working, and a stream call on it fails with `ErrStreamingUnsupported` naming the transport. `DefaultApiClient` implements it. Retries, the 401 replay, the headers and the call hook stay in `baseApi` (one loop for both paths), and redirects stay in the policy client, so the stream call is the buffered call up to the response headers. The call timeout (`WithTimeout`, else `TransportOptionsBuilder.Timeout`) ends at the headers: the policy client is copied without a timeout and a timer cancels the request context unless the headers arrive first. `TransportOptionsBuilder.IdleTimeout(*int)` (default 60 seconds, `nil` or `0` disables) bounds the gap between two reads of the body and returns `*NetworkTimeoutException`. Nothing is retried after the first body byte. A non-2xx status returns the usual typed error with its body read up to 64 KiB, and never a stream. A reset, or a body shorter than its `Content-Length`, returns `*StreamException` (a `*NetworkException`, status 0). Cancelling the call context returns the cancellation error, never a timeout. `Close()` of a stream cancels the request context first and then closes the body, because Go 1.27 reads the rest of an HTTP/1 body on `Close()` and an endless feed would block; `client.Close()` cancels the streams still open, and their next read returns `ErrClientClosed`.

- **Uploads.** An operation whose request body is raw binary takes a `*BodySource` (a struct in the SDK package) in every signature (the operation, `...WithHTTPInfo`, the `...ApiInterface` and the client): `BodyFromBytes([]byte)`, `BodyFromFile(path)`, `BodyFromReadSeeker(io.ReadSeeker)` and `BodyFromFactory(func() (io.ReadCloser, error))` are replayable, and `BodyFromReader(io.Reader)` is single use unless the reader can seek (an `*os.File`, a `*bytes.Reader` and a `*strings.Reader` are then replayable and rewound to where they started). `WithLength(n)` declares a length. The body is sent as it is read, never buffered: a known length sends `Content-Length`, an unknown one is chunked. A replayable body is opened again for a retry after a 5xx, a 429 or a network error and for a 307 or 308; a single-use body is never retried (the original error is returned unchanged), a redirect that would need it again returns an `*ApiException` with the redirect status and `Refusing to replay a streamed request body`, and a 401 token refresh and an SSE reconnect follow the same rule. The SDK never closes a reader you pass in and closes what it opens from a file or a factory. `String()` shows the kind and the length, never the content. A custom `ApiClient` receives the `*BodySource` as the `body` argument and calls `Open()`. A multipart file part is a `*BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

### JSON Lines, JSON text sequences and server-sent events

An operation whose success response is `application/x-ndjson`, `application/jsonl`, `application/jsonlines`, `application/json-seq` (and its `+json-seq` types), a `multipart/mixed` that declares an item schema (one item per part) or `text/event-stream` has no buffered method and no `...WithHTTPInfo` variant. It has `<Operation>Stream(ctx, ...args, options, callOptions ...RequestOption)` returning `*JsonLinesStream[T]` or `*SseStream[T]`, or the error of the first request (a non-2xx status is the usual typed error). Both have `StatusCode()`, `Headers()`, an idempotent `Close()`, a redacted `String()` and `All()`, an `iter.Seq2[T, error]` (`iter.Seq2[ServerSentEvent[T], error]` for events): range over it, and the error of a failed stream is the last value. Leaving the loop, early or at the end, closes the stream and releases the connection, so a `break` is enough. `ServerSentEvent[T]` has `ID`, `Event` (default `message`), `Data`, `Retry` and `Raw`. The stream settings are call options, in the style of `WithTimeout`: `WithIdleTimeout(d)`, `WithMaxReconnects(n)`, `WithReconnectDelay(d)`, `WithLastEventID(id)` and `WithMaxEventBytes(n)`; an out-of-range value returns `ErrInvalidStreamOption` (or `ErrInvalidTimeout` for the idle timeout) before any request. The parser follows the WHATWG grammar (`event_stream.go`: a line reader with a skip-LF flag, then `sseParser`), a decode failure is a `*SerializationException` naming the 1-based line (JSON Lines) and ends the stream, and the generator option `sseTerminator` ends a feed on a named data value. An event stream reconnects after a clean end, a network error or an idle timeout, each time through the whole call pipeline (the call hook, the headers, the authentication, the retries) with `Last-Event-ID`, up to `WithMaxReconnects` times in a row (5; 0 for a request with a body; `-1` unlimited), waiting the server's `retry` value, else `Retry-After` on 429, 502, 503 and 504, else the reconnect delay doubling to 30 seconds with up to 25% jitter; an event named `error` returns an `*ApiException` with the response status and the data as its body, and is not reconnected. A gzip, deflate, br or zstd JSON Lines body is decoded as it arrives, and a corrupt one is an `*ApiException` with the real status. An SSE request sends `Accept: text/event-stream`, `Cache-Control: no-cache` and `Accept-Encoding: identity` unless the caller set them.

- **Pagination.** A GET list that the shared detector finds paged (a token cursor, id cursor, offset, page number, `Link` header or next URL in the body; D123, D124) has `<Operation>Pages(ctx, ...args, options, callOptions...)` beside its plain method, in the struct and in the `...ApiInterface`. It returns `*Paginator[T, C]` (`T` the item type, `C` the cursor type, `NoCursor` for a list whose next page is a URL) whose `Items()` is an `iter.Seq2[T, error]` and whose `Pages()` is an `iter.Seq2[*Page[T, C], error]`; `Page[T, C]` is a struct of `Items`, `NextCursor` (a `*C`, nil on the last page and always nil for `Link`) and `Result` (an `*ApiResult[any]` of the page whose `Data` points to the decoded body). The cursor is an optional query parameter, so it lives in the `<Operation>Options` struct, which the method copies by value so that each page carries its own cursor and the caller's options stay untouched. The method sends nothing; each range builds fresh state, so a second loop starts again, a page is an ordinary `...WithHTTPInfo` call, and a failed page is yielded as its error after the earlier items and ends the loop. A cursor equal to the one just sent, or a `Link` that points back at the page just read or leaves the origin of the client, is yielded as a `*PaginationException` (a direct child of the root error) after the items of that page; its path never holds the query. A `Link` page is fetched by a private `fetch<Operation>Page` that takes the URL instead of the path. `pagination=off` and `paginationOverrides` are generator options, and an operation that is ambiguous or streamed keeps only its plain method. How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does. A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from gofakeit (`github.com/brianvoe/gofakeit/v7` v7.2.1), a test-only dependency. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left empty and `contains` is not applied.

**Browser test.** The SDK has no browser target, so no browser test runs.

## Known limits

- Model names: a schema key is named by the shared rule in all twelve SDKs: the whole key in PascalCase, accents removed, `Model` and a hash when no letter or digit is left, and at most 128 characters (D296, [comparison](../comparisons/model-names.md)).
- A model file that would be named `json_marshal.go` (a schema `JsonMarshal`) is named `json_marshal_.go`, because the generator writes that file itself. The type name is unchanged.
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- The OpenID Connect authenticator checks the nonce, issuer, audience and expiry of the `id_token` but does not verify its signature, by decision D140. Signature verification can be added later without changing the public API, because the discovery document already names the provider's keys (`jwks_uri`).
- `format: time` is a plain string, so it is not validated. `format: date` is a `civil.Date` and is validated when it is decoded.
- A bare `type: number` (no format) is `float64` and loses exactness; `format: decimal` is the exact `decimal.Decimal`.
- Schema constraints (`pattern`, `minLength`, `maximum` and so on) are not enforced by the client unless `ValidateConstraints` is on (D189, see Idiom notes). The server owns validation.
- `allOf` with a discriminator is not implemented yet. Only `oneOf` with a discriminator is.
- A JSON, text or form request body and a JSON, text or form response body are read whole into memory. A raw binary or multipart request body and a binary, JSON Lines, JSON text sequence or server-sent events response are streams.
- A model file whose name would end in `_test`, a `GOOS` or a `GOARCH` (a schema `LoadTest` or `ServiceLinux`) takes a trailing underscore (`load_test_.go`, `service_linux_.go`), because the go tool would otherwise leave the file out of the build. The type name is unchanged.
- SOCKS proxies are not supported.
- Callbacks and webhooks, XML bodies, Link Objects and mutual TLS are out of scope in every language.
- Operations are blocking only, as a plain function call that blocks until the call finishes or the context ends, by decision D111. There is no asynchronous variant of an operation, because each SDK follows the style of its own language. Run the call on your own thread or task when you need concurrency.
- An optional and nullable property has no third state unless it has a schema default: an absent value and an explicit `null` are the same, by decision D112. The one exception is the Go `models.Nullable[T]` of an optional nullable property with a default, which tells unset, null and a value apart (D289). With `threeStateOptional` on, a PATCH body keeps the three apart in every SDK (D460). A three-state type for PATCH-style APIs beyond that is declined for now.
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/kaminoid/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.

## Comparison with ogen

ogen is a Go OpenAPI v3 generator that produces a typed client and a typed server. This project generates client SDKs only, so it has no server, no router and no webhook support, because a client SDK does not need them.

We differ from ogen on purpose in three ways. A declared error response is returned as a typed error, never as a value with a nil error, so one `err != nil` check sees every failed call. Names come from the generator's fixed rules, so an operation has the same name in all twelve SDKs. Go has no generator options of its own, so every option is the same in all twelve SDKs.

The full feature-by-feature comparison, with the evidence from running ogen, is in [the ogen comparison](../comparisons/ogen.md).

## Under review

These are ideas from a type review in November 2026. None of them is decided, and none changes the generated SDK today.

- Add an SDK-owned `models.TimeOfDay` type so `time` is validated. This needs agreement with the other SDKs because it adds public API.
- Replace `google/uuid` with the `uuid` package the review says Go 1.27 adds. The review could not confirm its API, and using it would raise the floor to 1.27, so it is not before Go 1.26 reaches end of life.
- Run the full golden suite on Go 1.27 before moving the floor or the toolchain. The review notes that `encoding/json` is backed by json/v2 in that release, which is stricter and may change error text the SDK's tests assert on. The SDK reads JSON with the standard `encoding/json` (D214); `encoding/json/v2` needs `GOEXPERIMENT=jsonv2` on Go 1.25 and 1.26, so it is considered only once the floor reaches a release where it is stable.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. `InjectTraceContext(ctx, headers)` hands the call context to the propagator; Go has no ambient context. The `otelhook` adapter records the request count and duration in the same call context, so a metric exemplar names the caller's span.

## Behaviour notes

- A model reads its JSON object with the standard `encoding/json` (D214): a key matches its declared name exactly, so `"NAME"` is not `name`, a repeated key keeps its last value, and a required key that is missing or null fails once the object is read. `json.Unmarshal` on a model gives the same result and the same error as the SDK's own deserializer.
- A security requirement that names several schemes together (`security: [{bearer: [], apiKey: []}]`) sends the credential of every scheme in it, chosen from the `Credentials` struct; an operation whose alternatives are single schemes still uses the first scheme you hold a credential for.
- A multipart request body keeps the subtype the spec declares (`multipart/mixed`) with a generated boundary; a declared value that is not a plain `multipart/<token>` is sent as `multipart/form-data`.
- A form-urlencoded field whose Encoding Object sets `style` or `explode` is styled like a query parameter and then form-encoded, so a `pipeDelimited` list is sent as `aliases=a+b%7Cc` (D165).
- A multipart part whose Encoding Object declares a `contentType` or part headers with a fixed value is sent with that Content-Type and then those headers, in declaration order, on every part of the field (D166). A part whose Encoding Object lists several content types, or a range such as `image/*`, takes an optional `<part>ContentType` field in its Options type; a chosen type is checked against the list and refused with a `SerializationException` when it is not listed (D297). A part header with no fixed value takes an optional `<part><Header>` field in its Options type; a supplied value is sent after the fixed headers and refused with a `SerializationException` when it holds a line break or other control character (D298).
- `SetTokenParams(map[string]string)`, `SetTokenListener(oauth.TokenListener)`, `RestoreToken(oauth.OAuth2Token)` and `RevokeToken(revocationURL)` (`RevokeTokenContext` with a context) are on every OAuth2 authenticator that asks for tokens and on the OpenID Connect one (D951 to D953). A `TokenListener` is a `func(ctx, token) error`; its error is returned by the call that obtained the token. `ExpiresAt` is the zero `time.Time` when the server gave no lifetime.
- `SetChallengeCallback(auth.ChallengeCallback)` is on every authenticator that embeds `auth.BaseAuthenticator`, which all the generated ones do (D1124). The callback is a `func(ctx, challenge auth.AuthenticationChallenge, call CallInfo, authServer *auth.AuthServerClient) (auth.Authenticator, error)` and returns `nil, nil` to leave the error. `ctx` is the context of the call without its timeout, so it can wait with `call.Clock.Sleep(ctx, ...)`. Hand it on to everything the callback starts: a call that the callback makes with it through the client it answers for gets the error of the API, and with another context that call waits for ever. A field of `AuthenticationChallenge` that the server did not send is an empty string, and `MaxAge` is a `*int`; `Parameters` tells an absent parameter from an empty one. `auth.ParseAuthenticationChallenges(header)` reads a header, and `AuthServerClient.PostForm(ctx, url, fields)` returns a `map[string]any` whose numbers are `float64`. An authenticator you write embeds `auth.NewBaseAuthenticator()` when its callback may be set while calls run.
- `OAuth2TokenManager.Stop()` ends the manager; later token requests fail with an `*OAuth2TokenException` and send nothing. Stopping twice does nothing.
- `Model.GetAdditionalProperties()` returns a copy of the undeclared keys of a model that allows them; the exported `AdditionalProperties` field is still the live map.
- A styled object-valued parameter with a property that is itself an object fails with a `*SerializationException` before the request is built.
- `RequestOptions.NoDefaultHeaders` on `ApiClient.SendRequestWithOptions` leaves the transport default headers off one request.

- **Secrets (D288).** A `format: password` property is a `secret.SecretString` (package `pkg/secret`, aliased as `SecretString` in the root package; every print form is `***`, `Expose()` returns the value). Each model rewrites the secret fields to their plain value in `MarshalJSON` (`encodeSecretFields`) and `SecretString.UnmarshalJSON` reads the plain string, so the wire bytes do not change. The authenticators hold a `SecretString`; `NewBasicAuthenticatorFromSecret`, `NewBearerAuthenticatorFromSecret` and `NewApiKeyAuthenticatorFromSecret` take one beside the `string` constructors.
