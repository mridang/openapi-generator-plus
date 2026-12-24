# Go SDK generator

`BetterGoCodegen` (generator name `go-plus`) generates a Go module: one file per API tag, one struct per model, a generic `Set[T]`, an `ApiClient` interface with a `DefaultApiClient`, authenticators, sentinel and typed errors, and a `_test.go` suite. The HTTP stack is the standard library `net/http`; the SDK adds `brotli` and `klauspost/compress` for response decoding and `google/uuid`, and the transport accepts a caller-supplied `HttpDoer` or `http.RoundTripper`. JSON is written and read with the standard `encoding/json` (HTML escaping off on write; D214). Generated tests run with `go test` through `gotestsum` (JUnit XML, `-race`), with `testcontainers-go` for the Squid and Chasm fixtures. The floor is `go 1.25` in `go.mod` (the README states it), the Docker toolchain is `golang:1.26-alpine`, formatting is `gofmt -s` plus `gofumpt`, and `go vet` and `staticcheck` gate the code. The module also builds for `GOOS=wasip1 GOARCH=wasm` (`GoWasmSpec`).

## Read first

- Shared cross-language contract and decisions: `../AGENTS.md` (`src/main/java/io/github/mridang/codegen/generators/AGENTS.md`)
- Repository root: `/AGENTS.md` (workflow, commands, guardrails)
- Codegen class: `BetterGoCodegen.java` (this folder)
- Templates: `src/main/resources/templates/go/`
- Specs: `src/spec/java/io/github/mridang/codegen/spec/go/` (`GoSpec`, `GoBuildSpec`, `GoClientSpec`, `GoExamplesSpec`, `GoFormattingSpec`, `GoLintingSpec`, `GoReservedWordsSpec`, `GoWasmSpec`, `GoTinyGoWasmSpec`)
- Golden: `src/spec/resources/generated/go/`

## Layout

| Path | What lives there | Edit this to change |
|---|---|---|
| `BetterGoCodegen.java` | type mappings, PascalCase naming with upper-case initialisms, per-scheme authenticator rendering, server enums, `go.mod` and file list | a type mapping, an identifier rule, a default-value literal, the file list |
| `templates/go/errors/*.mustache`, `errors_exports.mustache`, `api_exception.mustache` | the `pkg/errors` package (`ApiException` and the status-specific errors, `NetworkException`, `NetworkTimeoutException`, `StreamException`, `SerializationException`, `OAuth2ServerException`, `OAuth2TokenException`) and the re-exports | error classes and their rendering |
| `templates/go/auth/` and `auth/oauth/` | `Authenticator` interface, API key, basic, bearer, per-scheme wrappers, OAuth2 token manager and flows, OpenID Connect | authentication |
| `default_api_client.mustache`, `transport_options.mustache` | `net/http` client build, redirect policy, timeout budget, proxy, TLS, decompression, `Close`, injected `HttpDoer` and `RoundTripper` | transport options and their validation |
| `byte_stream.mustache`, `api_stream_response.mustache`, `api_client.mustache` (`StreamingApiClient`) | `ByteStream` (the binary response carrier), `ApiStreamResponse` (the transport result with an unread body), the second transport interface | streaming types |
| `event_stream.mustache`, `sse_stream.mustache`, `json_lines_stream.mustache`, `server_sent_event.mustache`, `request_option.mustache` (the stream options), `api/operation_prelude.mustache` | the line reader and SSE parser, `SseStream[T]` and `JsonLinesStream[T]` (both with `All() iter.Seq2`), `ServerSentEvent[T]`, the stream call options, and the request preparation shared by a buffered and a stream operation method | `<Op>Stream` methods |
| `base_api.mustache`, `api/api.mustache`, `api/options.mustache` | request assembly, response decoding, per-operation methods and `opts.*Options` structs | an operation signature or request/response handling |
| `object_serializer.mustache`, `value_serializer.mustache`, `header_selector.mustache`, `path_utils.mustache`, `models/`, `internal/protoduration.mustache`, `internal/exactdecimal.mustache`, `internal/decodepath.mustache` | JSON and parameter encoding, models, `Set`, `DateTime`, the protobuf-JSON duration codec, the exact-decimal codec, the decoder that names the value that failed | models and wire encoding |
| `configuration.mustache`, `client.mustache`, `servers.mustache`, `server_configuration.mustache` | `Configuration` and builder, `Client` facade, server tables | client construction |
| `call_hook.mustache`, `otelhook.mustache` | the call hook types (`pkg/call_hook.go`) and the OpenTelemetry adapter (`pkg/otelhook`); `base_api.mustache` calls the hook, `configuration.mustache` and `client.mustache` carry it | hook and telemetry behaviour |
| `readme.mustache`, `skills.mustache`, `go_mod.mustache`, `makefile.mustache`, `golangci.mustache`, `dev_dependencies.mustache` | README, SKILLS.md, module manifest, tool block and lint config | README sections, dependencies, lint |
| `templates/go/test/` and `test/api/` | generated `_test.go` files | generated tests |

## Idioms (deliberate differences from the other eleven)

| Topic | What go does | Why |
|---|---|---|
| Errors | caller mistakes are exported sentinels matched with `errors.Is` (`ErrMissingRequiredParameter`, `ErrInvalidPathParameter`, `ErrInvalidProxyURL`, `ErrInvalidTimeout`, `ErrInvalidCACertificate`, `ErrTransportConflict`, `ErrInvalidServerVariable`, `ErrClientClosed`, ...); SDK errors implement `Error`, `Unwrap` and `As` | no exceptions; the error protocol is the unwrap chain |
| Typed errors | one struct per declared error schema in `pkg/errors` (`<Model>Error`) embedding the status struct it subclasses; `Unwrap` returns that embedded struct so `errors.As` matches at every level; `Body()` returns the decoded model; operations pass a `map[string]errorFactory` to `FromResponseWith`; `IsRetryable()` and `RequestID()` are on `ApiException` | no generics on the base error and no covariant returns; embedding with `Unwrap` is the Go form of subclassing |
| Messages | error strings made with `errors.New` or `fmt.Errorf` start lower case (`missing the required parameter`, `too many redirects`) | staticcheck ST1005 reads only those literal calls; a message built with `fmt.Sprintf` and handed to `SerializationException` keeps the capital the other SDKs use (`Line 2 of the JSON Lines response ...`) |
| Cancellation | `ctx context.Context` is the first parameter of every operation (S7) | Go convention, the one deliberate shape difference |
| Builders | package-level `NewConfigurationBuilder()` and `NewTransportOptionsBuilder()`, setters named `val` | no static methods |
| Overloads and defaults | `*WithHTTPInfo` result variants, `GetAccessTokenWithRefresh`, `WithClientAuthMethod`, a trailing variadic `RequestOption` (`WithTimeout`, `WithHeaders`, `WithMaxRetries`, `WithRawQuery`, `WithRequestContentType`) on every operation | no default arguments or overloads |
| Optional parameters | an `opts.<Op>Options` struct per operation; required file or reader fields are pointers or interfaces checked for nil at call time | struct fields cannot be required |
| Inheritance | `BaseAuthenticator` is an embedded empty struct; no implementation inheritance for models | embedding, not subclassing |
| Unions | oneOf is a struct holding an `any` value with `MarshalJSON` and `UnmarshalJSON` that tries each variant in declaration order or dispatches on the discriminator | no sum types |
| Support types | generic `Set[T]`, `DateTime`, `civil.Date` (`format: date`, D130), plain `time.Duration` for `format: duration` (D145: on encode each model rewrites its duration keys and `serialize` rewrites a bare duration, list or map through the internal `protoduration` package, because `encoding/json` writes nanoseconds; on decode `protoduration.DecodeJSON` rewrites the string to nanoseconds before `encoding/json` reads it), `iso8601` helpers, a `TraceContextPropagatorFunc` hook | stdlib gaps; no optional import to detect OpenTelemetry |
| Zero values | a model struct can be built without its required properties; decode enforces them | the zero-value struct is forced |
| Immutability | `ApiResult.headers` is a `maps.Clone` and documented "do not mutate" | Go has no immutable map |
| Numbers | a bare `type: number` is `float64`, documented lossy; `format: decimal` (number or string) is `decimal.Decimal` from `github.com/shopspring/decimal` (D135) | no stdlib decimal |
| Optional description | `ServerConfiguration`/`ServerVariable` description is an empty string when absent | empty-string sentinel shared with rust, swift and dart; metadata only |
| Naming | initialisms in upper case (`URL`, `ID`, `HTTP`) | Effective Go |
| Field and local names | a field named like a model method takes a trailing underscore (`String_`); a union branch local named like an imported package takes `Value` (`decimalValue`) | Go refuses a field and method of one name, and a local hides the package it names |

## Settled decisions (do not re-open in review)

Each cross-language decision is stated once in the shared file; here only how go realises it. Where the Rule line says "intended" the rule is the canonical behaviour for go and the templates were not confirmed to implement it when this file was written; check the template before relying on it. Decisions on which go needs no go-specific rule are listed at the end of this section.

### Strict containers (S1, 2026-11-16)
Rule (intended): a container-of-primitives response (`map[string]int32`, `[][]int32`) is checked element by element like a single primitive, so a fractional, quoted or out-of-range leaf is a `*SerializationException`. A single primitive already behaves this way (recorded as conformant in the ledger).
Why: the container path bypassed the primitive check in seven languages; all twelve now behave alike.
Where: `object_serializer.mustache`, `base_api.mustache`.
Test: `test/object_serializer_test.mustache` and the `getInventory`/`getMatrix` rows in `test/api/store_api_test.mustache`.

### Content parameters use the SDK serializer (S2, D50, D80)
Rule: a `content: application/json` parameter is encoded by the package `serialize()` (an `Encoder` with HTML escaping off) and its `*SerializationException` is returned from the operation before any request. The query, options and required arms are landed; header and path arms are intended. A `content:` cookie is serialised by `serialize()` and then percent-encoded by `encodeContentCookieValue`, keeping only A-Z a-z 0-9 - . _ ~ literal (D52), and still passes `isValidCookieValue`.
Why: `json.Marshal` escaped `<`, `>`, `&` and its error was discarded, so the bytes differed from the other eleven.
Where: `api/api.mustache`, `object_serializer.mustache`.
Test: `searchStore.q` rows in `test/api/store_api_test.mustache`.

### Schema constraints are not enforced (S3, D55)
Rule: the client does not enforce `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`, `multipleOf`, `minItems`, `maxItems`; go has no native enforcement, so the server owns validation. The README must carry a "Schema constraints" section (intended; confirm the heading in `readme.mustache`).
Why: only python gets it natively and cheaply through pydantic; hand-written enforcement would differ per language.
Where: `readme.mustache`.
Test: none: asserting absence is not worth a test; the README text is the contract (`test/readme_test.mustache` pins its sections).
Opt-in validation (D189, #83): `ConfigurationBuilder.ValidateConstraints(bool)` turns on the request body check. The validator is `constraint_validator.mustache` (`pkg/constraint_validator.go`): a type switch over `constraintModels` (value, pointer, slice and pointer-to-slice of each model), one check table per property and a reflect-based `checkConstraints`; `invokeCall` in `base_api.mustache` runs it first, before the stream check, serialization and the call hook. The error is the unexported `*constraintViolationError`, which unwraps to the sentinel `ErrInvalidRequestBody` and keeps the capital `Invalid request body:` text (a method, so ST1005 does not apply). Patterns compile once into a `sync.Map`; RE2 cannot compile `Pet.nickname`'s look-ahead, so it is skipped. Tests: `TestBhvModels706`-`709` in `test/base_api_test.mustache`.

### allOf with a discriminator (S4)
Rule (revised in #104): a classic allOf base is realised as a union of its subtypes: the descriptor (`parentForm(UNION)`) makes the shared generator treat the marked base (`x-allof-base`) as a union of its mapped subtypes, so `Vehicle` is a wrapper with `ActualInstance`, `AsCar`, `IsCar` and a discriminator-dispatching `UnmarshalJSON`, and each subtype stays a flat struct with its discriminator defaulted by `NewCar`. The common fields are not exposed on the wrapper (a flat base struct could not hold the subtype, and embedding would promote the embedded `UnmarshalJSON`). A model reused in two unions is never re-parented. The oneOf path: `models/model.mustache` generates an `UnmarshalJSON` that reads the discriminator, dispatches on `mappedModels`, and returns `unknown discriminator value %q for <Class>` for an unmapped value (the other eleven also reject it).
Why: structs cannot subclass; embedding keeps the shared fields once and the interface gives callers the common surface. Classic allOf with a discriminator is #104.
Where: `models/model.mustache`, `GoModelDescriptor.java`.
Test: `test/composed_schema_test.mustache` (oneOf cases only).

### Required and nullable (S5, D66)
Rule (intended): a required nullable property is a pointer with a JSON tag without `omitempty`; decode requires the key (absent is an error), an explicit `null` is kept as `nil`, and encode always writes the key (`null` when `nil`). A required non-nullable property already fails on a missing key or `null` in the generated `UnmarshalJSON`, and a required property with a default (a synthetic discriminator default) is filled when absent (intended).
Why: the canonical behaviour is shared by all twelve.
Where: `models/model.mustache`, `models/json_marshal.mustache`.
Test: `test/model_test.mustache`, `test/composed_schema_test.mustache` nullable `label` case.

### Optional nullable with a default (D289)
Rule: an optional nullable property with a schema default is `models.Nullable[T]` (`models/nullable.mustache`, in `pkg/models` beside `Set`). Its zero value is unset, `NewNullable(v)` holds a value, `NewNull[T]()` holds null, and `IsUnset()`, `IsNull()`, `Get()` and `Ptr()` read it. The model writes the default of an unset field (`fieldText.seed` in `MarshalJSON`), decodes an absent key to `NewNullable(default)` (`fieldText.holds`), `New` presets it (`fieldText.preset`), `With` sets it (`fieldText.with`), and `Without` makes it unset (`fieldText.without`, `Nullable[T]{}`). The constraint checks and the exact decimal encoder read the value through `Ptr()` (`fieldText.access`). Every form comes from `BetterGoCodegen.fieldSyntax`, keyed by `PresenceSyntax.DEFAULTED_OPTIONAL_NULLABLE`, and the cell `Nullable[{0}]` from `GoModelDescriptor`. Why: a nil pointer is both null and unset, so an unset field could not send its default (D289). Test: `test/model_test.mustache` (`TestNullable_*`), `GoModelViewTest` (`anOptionalNullableFieldWithADefault...`), `BetterGoCodegenTest.fieldSyntaxFollowsTheNullableWithADefault`.

Query side (D98): a required nullable query parameter is a pointer field on the Options struct (`*T`); the api template tests `options.X == nil` before calling `serializeStyled` (a typed nil pointer in an `any` is a non-nil interface) and writes `""` for nil.

### uniqueItems arrays are written sorted (S6)
Rule: a set of strings is written in code point order and a set of numbers in numeric order, whatever order the members were added in; the README says so and promises nothing for other members.
Why: equal sets must give equal bytes in all twelve; the rule and its history are in S6 of the shared file.
Where: `models/set.mustache`, `readme.mustache`.
Test: catalogue ids `misc111` and `serializationobject015`.

### Cancellation (S7)
Rule: every operation takes `ctx context.Context` as its FIRST parameter, before the path parameters, body, options and server. Cancelling that context cancels the call and returns `the call was cancelled: context.Canceled`, never `*NetworkTimeoutException`. The client owns no base context any more: `Close()` is graceful and cancels nothing. Landed in batch 4. D202: `NewTransportOptionsBuilder().Context(ctx)` is the client-level cancellation; `DefaultApiClient.withClientContext` merges it into the call context (`context.AfterFunc`), so either one cancels the call; a stream's request context derives from the merged one, so cancelling it aborts an open body too.
Why: `ctx` first is the Go convention and what every go caller already passes; a wrapper handle would be less natural. F228 was open for go before batch 4.
Where: `api/api.mustache`, `default_api_client.mustache`, `client.mustache`.
Test: `test/default_api_client_test.mustache`, `test/default_api_client_unit_test.mustache`, `test/api/pet_api_test.mustache`.

### Parameter order (S8, owner confirmation pending)
Rule (intended): required parameters, then `server`, then the options struct, then the trailing `requestContentType ...string` on multi-consumes operations; `ctx` stays first. Adding security never moves an argument.
Why: callers must not break when a spec gains security on an operation.
Where: `api/api.mustache` (the `signatureArgs` loop), `api/options.mustache`.
Test: server-override rows in `test/api/pet_api_test.mustache`.

### Injected transport (S9)
Rule: `TransportOptionsBuilder.HttpClient(HttpDoer)` accepts any value with `Do(*http.Request) (*http.Response, error)` (an `*http.Client` is wrapped), and `TransportOptionsBuilder.RoundTripper(http.RoundTripper)` wraps the caller's round tripper with the SDK defaults. Supplying both, or combining one with the SDK's own proxy, TLS or pool settings, fails `Build()` with `ErrTransportConflict`; the SDK never closes a caller-supplied client. Landed.
Why: OpenAI, Stainless, Speakeasy, Fern, Azure and Stripe SDKs all accept the standard client. Go is done.
Where: `transport_options.mustache`, `default_api_client.mustache` (`newPolicyClient`, `locationGuardTransport`), `client.mustache`, `readme.mustache`.
Test: `test/transport_options_test.mustache`, `test/default_api_client_test.mustache`.

### The call hook and the OpenTelemetry adapter (#158, #108)
Rule: `Start` returns `(CallObserver, error)` because go returns errors instead of throwing them; `baseApi.invokeApiForResult` calls it on the first attempt only, after that attempt's authentication and `InjectTraceContext` (so `Start` sees the `Authorization` header), and keeps the hook's edits as a delta (`callState.begin`) that is put on the rebuilt headers of every later attempt, except the names the fresh authentication of that attempt set (the replay after a 401 keeps its new token). The generated `<Op>WithHTTPInfo` method holds the `callState`, names its error result and defers `callState.end`, so `Finish` runs exactly once on every exit after `Start`, the decoding included; a panic in `Finish` is recovered. The hook lives on `Configuration` (`CallHook()`, builder `CallHook`) and clients take the trailing `WithCallHook` `ClientOption`. The adapter is the package `pkg/otelhook` of the same module (no nested module): the core package imports none of OpenTelemetry for it; `hasOpenTelemetryAdapter()` is true. The adapter's observer keeps the `ctx` handed to `Start` and records the count and the duration in it, never in `context.Background()` (D114), so the exemplar names the caller's span. `CallInfo.Clock` is the client's clock and `CallOutcome.Duration` is measured on it on every outcome: `callState.begin` reads the start just after the hook's `Start` returns (so the hook's own time is excluded), and `callState.end` reads the end before `Finish` runs. `ChainCallHooks` has no clock of its own: an observer that a later hook's refusal finishes gets no duration, since the chain never returned.
Why: one seam for editing, observing and tracing; a nested module would need a version tag and a `replace` for the golden.
Where: `base_api.mustache`, `api/api.mustache`, `call_hook.mustache`, `configuration.mustache`, `client.mustache`, `otelhook.mustache`, `go_mod.mustache`.
Test: `test/base_api_test.mustache` (hooks), `test/client_test.mustache`, `test/configuration_test.mustache`, `test/call_hook_test.mustache`, `test/otelhook_test.mustache`.

### Exact decimals (D135, #157)
Rule: `format: decimal` is `decimal.Decimal` from `github.com/shopspring/decimal` in every model field, list, map, parameter and options field; a bare `type: number` stays `float64`. shopspring reads a decimal from its JSON text (never through a `float64`) but accepts a number and a string alike and writes a quoted string without its trailing zeros, so each model checks the JSON shape of each decimal value as it reads it (`checkDecimalNumber`/`checkDecimalString` over `exactdecimal.CheckValue`: a `number` decimal must be a bare JSON number, a `string` decimal a JSON string holding a plain decimal) and rewrites them on encode (`exactdecimal.EncodeFields`) with `exactdecimal.Text`: plain notation, every digit and trailing zero kept. Never set the global `decimal.MarshalJSONWithoutQuotes`, which would change the caller's own decimals. `stringify` writes a decimal parameter with the same `Text`, and `isTemporalScalar` treats a decimal as a scalar. A decimal outside a model (a bare body) is written as shopspring writes it.
Why: issue #157, owner decision: exact decimals in all twelve SDKs, Go through shopspring.
Where: `internal/exactdecimal.mustache`, `models/model.mustache`, `object_serializer.mustache`, `go_mod.mustache`, `GoModelDescriptor` (the decimal type and check).
Test: `test/object_serializer_test.mustache` (serializationobject410 to 413).

### Dependencies (S10)
Rule: a small pure module or a version bump is acceptable when it standardises behaviour; never a module that needs a native binary (cgo). `brotli`, `klauspost/compress`, `google/uuid` and `shopspring/decimal` are accepted; the tool block pins `gotestsum`, `staticcheck`, `gofumpt` and `gocover-cobertura`.
Why: a native-binary dependency makes the client harder to install and test.
Where: `go_mod.mustache`, `dev_dependencies.mustache`.
Test: `GoBuildSpec`, `GoWasmSpec`.

### Scope order, UUID case, ASCII blank keys, error cause (S14, D04, D19, D67)
Rule: OAuth scopes keep the spec's declared order (`formatGoScopes`, `scope=pets%3Aread+pets%3Awrite`); `uuid` is written lowercase; an API key or bearer token is blank only when `strings.Trim(s, " \t\n\v\f\r") == ""`, not `TrimSpace`, and a leading `Bearer ` is stripped in the constructor (the ASCII set and prefix strip are intended); a space or tab inside a token is not refused and is sent as it is; every status-specific error accepts an optional cause through the `Unwrap` chain.
Why: `TrimSpace` strips Unicode whitespace the other eleven keep.
Where: `BetterGoCodegen.formatGoScopes`, `auth/bearer_authenticator.mustache`, `auth/api_key_authenticator.mustache`, `errors/*.mustache`.
Test: `test/oauth2_client_credentials_authenticator_test.mustache`, `test/bearer_authenticator_test.mustache`, `test/api_key_authenticator_test.mustache`, `test/api_exception_test.mustache`.

### Secrets are redacted in string forms (S15)
Rule (intended): the `String()` forms of `Configuration` and `TransportOptions` mask the proxy password and any default header named `Authorization`, `Proxy-Authorization`, `Cookie`, or containing key, token or secret, as `***`.
Why: a logged client must not leak credentials.
Where: `configuration.mustache`, `transport_options.mustache`.
Test: `test/configuration_test.mustache`, `test/transport_options_test.mustache`.

### Idempotency key (D405)
Rule: `TransportOptionsBuilder.IdempotencyHeader(string)` (getter `TransportOptions.IdempotencyHeader()`, empty when off) is an RFC 9110 token or `Build()` returns `ErrInvalidIdempotencyHeader` (`invalid idempotencyHeader: must be a valid HTTP header name (got '...')`); an empty name is refused too, so the builder keeps a pointer. `baseApi.invokeCall` asks the transport for the name through the unexported `idempotencyProvider` and makes the key once, before the first attempt; `buildAttempt` adds it to every rebuilt header set that has no header of that name, before the hook starts and before the hook's edits are put on again, so the hook sees the key and its edits win. `DefaultApiClient.idempotencyHeaderFor` returns no name for a safe method and when the default headers of the transport, which are merged below the hook, carry the name. X-Request-ID is still made per attempt in `prepareRequest`. The redirect policy strips a header whose name contains `key` on a cross-origin hop, so the named header is exempt from that word rule (not from the fixed list of credential headers).
Where: `transport_options.mustache`, `default_api_client.mustache`, `base_api.mustache`.
Test: `test/base_api_unit_test.mustache` (retries066 to 068), `test/transport_options_test.mustache` (retries069).

### Retry notification (D406)
Rule: `RetryObserver` embeds `CallObserver` and adds `Retry(info RetryInfo)`, with `RetryInfo` a struct of `Attempt`, `Delay` (`time.Duration`), `StatusCode` and `Error`. `waitBeforeRetry` calls its `notify` function after the budget check and before the sleep; `invokeCall` passes one that hands the `RetryInfo` to the observer when it is a `RetryObserver`, and a panic is recovered. The attempts of the replay after a 401 count from 1 again, although the retry count of the call goes on. `ChainCallHooks` tells the observers of a retry in hook order and skips a plain `CallObserver`. The retries of a direct transport call (discovery) are not reported.
Why: a new method on the `CallObserver` interface would stop every observer already written from compiling.
Where: `call_hook.mustache`, `base_api.mustache`.
Test: `test/base_api_unit_test.mustache` (hooks026 to 028).

### Path of a decode failure (D407)
Rule: `decodepath.Failure` wraps the error of the decoder with the path, and `AtName` and `AtIndex` put a step in front of it on the way out. `encoding/json` names no list index or map key, so `decodepath.Decode` decodes the elements of a list, a map or a pointer one at a time when their type has its own `UnmarshalJSON` or `UnmarshalText`; a container of plain values is read in one go and walked only to find the element that failed. Never decode a container of models a second time after a failure: that doubles the work on every level of a nested body. Everything that goes into a value adds its step: `decodeProperty` and `decodeChecked` (a property, an additional property), `decodeElement` (a tuple), the null, base64, decimal and duration checks. A missing required property, a missing or unknown discriminator and an unknown property are reported at the model that should hold them, a union with no matching variant at the union, an explicit null for a required property at the property. When several map entries fail, the first in sorted key order is reported. `SerializationException.Error()` writes the message and then its cause, as before, so the path is in it twice, the last time at its end; `Message()` carries it once.
Where: `internal/decodepath.mustache`, `internal/tuple.mustache`, `internal/protoduration.mustache`, `internal/exactdecimal.mustache`, `models/json_marshal.mustache`, `models/unmarshal_json.mustache`, `models/unmarshal_json_open.mustache`, `object_serializer.mustache`, `api_exception.mustache`.
Test: `test/object_serializer_test.mustache` (errors206 to 208).

### Timeouts, redirects, validation timing (S16, D76, D77, D79, D72, D73)
Rule: one end-to-end timeout budget; a caller-supplied stream or file handle is never closed; proxy URL validation happens in `Build()`, not in the builder setter (the setter stores `proxyErr`); `caCertPath` is validated even when `verifySsl` is false. `Build()` rejects a zero or negative timeout with `ErrInvalidTimeout` and the canonical text `invalid timeout: must be a positive number of milliseconds (got N)` (D77, batch 6); `nil` is the only way to ask for no timeout.
Why: the budget used to apply per hop; redirects could multiply it.
Where: `default_api_client.mustache`, `transport_options.mustache`.
Test: `test/transport_options_test.mustache`, `test/default_api_client_test.mustache`.

### Model decode on the standard encoding/json (D214, replaces D143)
Rule: a struct model's `UnmarshalJSON` comes from the one partial `models/unmarshal_json.mustache`. `readObject` reads the object with `encoding/json` into its members by exact key (`map[string]json.RawMessage`, so a repeated key keeps its last value, a mis-cased key is a different key, and a null reads as `{}`); a non-object is refused naming the model. Each declared key is decoded with `decodeProperty` (`unmarshalValue` and the name of the property on a failure: `encoding/json` through `decodepath.Decode`, with a `time.Duration` read from its protobuf-JSON string through `protoduration.DecodeJSON`), or with `decodeChecked` when it has a check (`checkAbsoluteURI`, `checkIPv4`, `checkIPv6`, `checkUuid`, `checkDecimalNumber`, `checkDecimalString`, `checkBase64`, chosen by `BetterGoCodegen.decodeCheck`). The other keys, in sorted order, go to `AdditionalProperties`, are refused (`unevaluatedProperties: false`) or are skipped. The missing-key errors and the defaults run after the values are decoded. `BetterGoCodegen.markDecodeFields` combines the required, nullable and default flags into `decodeRejectsNull`, `decodeRequiresKey`, `decodeRequiredDefault`, `decodeOptionalDefault` (only on a model that neither keeps nor refuses extra keys) and `decodeTracksPresence`. `deserialize` and `unmarshalErrorBody` use `decodepath.Decode` (D407), with the strict base64 and duration rewrites for a bare byte or duration target. A union reads its discriminator with `readDiscriminator` (exact key) and then decodes the variant through `unmarshalValue`.
Why: owner decision of 2026-11-29 (D214): no SDK ships a generated JSON codec. `encoding/json/v2` needs `GOEXPERIMENT=jsonv2` at the Go 1.25 floor and on the Go 1.26 toolchain, so the module `github.com/go-json-experiment/json` and the exported `UnmarshalJSONFrom` of D143 are gone and the standard `encoding/json` is used.
Where: `models/unmarshal_json.mustache`, `models/model.mustache`, `models/json_marshal.mustache`, `object_serializer.mustache`, `api_exception.mustache`, `internal/protoduration.mustache`, `internal/exactdecimal.mustache`, `go_mod.mustache`, `BetterGoCodegen.markDecodeFields`.
Test: every existing decode test, unchanged; `TestBhvLanggo133_*` and `TestBhvLanggo134_*` in `test/model_test.mustache` decode through `encoding/json` directly.

### Response size cap (D138)
Rule: `TransportOptionsBuilder.MaxResponseBytes(*int64)` (nil, the default, is no limit; `Build()` refuses zero or a negative value with `ErrInvalidMaxResponseBytes`, text `invalid maxResponseBytes: must be a positive number of bytes (got N)`, lower-cased like `ErrInvalidTimeout`). `DefaultApiClient` fails a buffered response whose `Content-Length` passes it before reading, reads the body through `io.LimitReader(limit+1)` (`readBounded`) and decodes it through the same bound (`decompressBody`), so neither the wire bytes nor the inflated bytes go past limit+1; the deferred `Body.Close()` drops the unread rest. The error is `*ResponseTooLargeException` (an `*ApiException`, status and lower-cased headers, empty body, `Limit()`, `IsRetryable()` false), never retried (`isRetryableTransportError`). Streams are not capped.
Where: `transport_options.mustache`, `default_api_client.mustache`, `base_api.mustache`, `errors/response_too_large_error.mustache`.
Test: `TestBhvOptions069_*` in `test/transport_options_test.mustache`, `TestBhvTransport095_*`/`096_*` in `test/default_api_client_unit_test.mustache`.

### OIDC rediscovery keeps the session (D01)
Rule (intended): the token manager owns the exchanged flag (an `atomic.Bool`), and `resolveDelegate` builds the replacement authenticator around the previous delegate's `*OAuth2TokenManager`; a lock of one slot (`discovering`), not the mutex, is held across the discovery fetch, so a waiting call leaves when its context ends and the session is read without waiting for the endpoint (D331, test `TestOpenIdConnectAuthenticator_AWaitingCallLeavesWhenItsContextEndsAndTheSessionIsNotHeldByTheDiscoveryRequest`).
Why: replacing the delegate reset the session, so every call after the discovery max-age failed with "Must call ExchangeCode()".
Where: `auth/oauth/openid_connect_authenticator.mustache`, `oauth2_auth_code_authenticator.mustache`, `oauth2_token_manager.mustache`.
Test: `test/openid_connect_authenticator_test.mustache`.

### Refresh grant and exchange (D02, D03)
Rule: `GetAccessTokenWithRefresh(tokenURL, refreshURL, params, headers)` posts a held refresh token to `refreshURL` with `client_id`/`client_secret` copied from the params and the same extra headers, and falls back to the original grant at `tokenURL`; `Exchange(tokenURL, params)` posts verbatim and replaces the session only when the answer is accepted; `ExchangeCode` calls only it. One token request runs at a time under `requesting`, a channel of one slot that is taken with a `select` on `ctx.Done()`, so a waiting call leaves with its own context; `m.mu` guards the fields only and is never held across a request, so `Stop` never waits, and an answer that arrives after `Stop` is discarded (test `langgo138`). `ExchangeContext` and `ExchangeCodeContext` take the context of the caller. The refresh method is landed (batch 6); the exchange is landed with the flag still on the authenticator.
Why: RFC 6749 sec 6 and 3.2.1; go has no default arguments, hence the separate method.
Where: `auth/oauth/oauth2_token_manager.mustache`, `oauth2_password_authenticator.mustache`, `oauth2_auth_code_authenticator.mustache`.
Test: `test/oauth2_token_manager_test.mustache`, `test/oauth2_auth_code_authenticator_test.mustache`.

### OAuth wording, grammar and request order (D05, D07, D08, D09, D10)
Rule: the token body and the authorize URL are emitted in the fixed order grant_type, code, refresh_token, username, password, client_id, client_secret, redirect_uri, scope, then the rest sorted (`encodeTokenForm`, landed in batch 6), escaped with `url.QueryEscape` and never `url.Values.Encode`. Intended: OIDC always requests `openid`; token and discovery errors use the shared wording ("token response is not valid JSON", "is not a JSON object", "missing or empty access_token field") with no parser detail; `expires_in` and `max-age` use one digits-plus-fraction grammar with a one-year ceiling applied before the `int64` conversion; precondition texts are "authorization code must not be empty" and "must call ExchangeCode() before making API requests" (today the not-exchanged sentinel carries an `oauth2 authorization code:` prefix).
Why: map order and per-language wording made bytes and messages differ.
Where: `auth/oauth/*.mustache`, `errors/oauth2_token_error.mustache`.
Test: the `test/oauth2_*_test.mustache` and `test/openid_connect_authenticator_test.mustache` files.

### Implicit flow, empty state, sync auth accessor (D06, D11, D12)
Rule: an empty implicit access token counts as unset (already conformant) and an empty `state` is absent in authorize URLs (already conformant). The infallible `AuthHeaders()` stays on the `Authenticator` interface and returns an empty map when the token cannot be obtained; `AuthHeadersOrError()` is the loud path and is the one the transport calls. Removing the `log.Printf` from the password and auth-code variants so all four are silent is intended.
Why: the interface method cannot return an error. F290 is an open API-shape question, not a settled rule: failing loudly would change the interface signature in every authenticator and in every caller of the interface, and no decision has been taken.
Where: `authenticator.mustache`, `auth/oauth/oauth2_implicit_authenticator.mustache`, `base_api.mustache`.
Test: `test/oauth2_implicit_authenticator_test.mustache`.

### Query, form and multipart order
Rule: query parameters, `application/x-www-form-urlencoded` pairs and multipart parts are emitted in the spec's declaration order, never in map iteration order: `orderedKeys(m, order)` in `base_api.mustache` sorts the keys by the order the operation passes, array members expand in place, and the form body is joined in order with the same `QueryEscape` rules. Landed.
Why: Go maps iterate in random order, so the wire bytes differed per run. Go is done.
Where: `base_api.mustache`, `api/api.mustache`.
Test: `test/base_api_test.mustache`, `searchStore` and `setPetPreferences` rows in the pet and store API tests.

### Unusable responses carry the real headers (D13)
Rule: a response that arrived and could not be used (decompress failure, redirect refusals) is an `ApiException` carrying the real status and the real lower-cased headers; go already passes the response headers on both paths.
Why: a response that arrived is not a "no response" error.
Where: `default_api_client.mustache`.
Test: `test/default_api_client_test.mustache`.

### Error text matrix (D14, D15, D16, D17, D20, D28, D29)
Rule: serializer messages are "failed to serialize object to JSON: ..." and "failed to deserialize JSON: ..." (lower case forced); redirect refusals read "refusing to follow redirect to non-HTTP(S) URL: <next>", "refusing to replay request body across HTTPS->HTTP redirect: <cur> -> <next>" and "too many redirects (exceeded N)" with the `*url.Error` unwrapped by `redirectRefusalMessage` and no `redirect refused:` prefix (landed, batch 6); the "Response headers:" line is compact JSON with sorted keys written by a `json.Encoder` with `SetEscapeHTML(false)` (`compactHeadersJSON`, landed, batch 6); list values render `[a, b, c]` through `strings.Join` (intended); the missing-parameter message names the caller-facing identifier; use-after-close wraps `ErrClientClosed`, whose text is "API client has been closed and can no longer send requests" (the forced "API client" wording).
Why: one message grammar across all twelve; the lower-case first letter is the only forced difference (ST1005).
Where: `api_exception.mustache`, `errors/*.mustache`, `object_serializer.mustache`, `default_api_client.mustache`, `server_configuration.mustache`, `api/api.mustache`.
Test: `test/api_exception_test.mustache`, `test/default_api_client_test.mustache`, `test/server_configuration_test.mustache`.

### Error bodies are depth-capped and HTML-unescaped
Rule: `pkg/errors` carries its own `errorBodyJSONDepth` and `unmarshalErrorBody`, duplicated because the errors package cannot import the root package; `FromResponse` and `GetTypedErrorBody` never call a raw `json.Unmarshal`. The serializer uses `json.Encoder` with `SetEscapeHTML(false)`, so `<`, `>` and `&` go on the wire literally. A leading BOM is stripped in both the error path and the success path (conformant).
Why: a non-2xx body must not be a stack-overflow vector, and the bytes must match the other eleven.
Where: `errors/*.mustache`, `object_serializer.mustache`.
Test: `test/api_exception_test.mustache`, `test/object_serializer_test.mustache`.

### Header injection checks are case-insensitive (D21)
Rule: `hasHeader` compares names with `strings.EqualFold`; if the caller supplied any case variant of `User-Agent` or `X-Request-ID`, even empty, nothing is injected and the caller's key and value stay as written. Landed (batch 5).
Why: RFC 9110 sec 5.1.
Where: `default_api_client.mustache`.
Test: `test/default_api_client_test.mustache`.

### Response body decoding (D30, D31, D32, D33)
Rule (intended, partly): a binary success response is a `*ByteStream` handed over unread and never JSON-parsed (see "Streaming: binary responses"; a `[]byte` return is the `format: byte` case, with the `*[]byte` branch before the JSON test in `api/api.mustache`); a `format: byte` return is JSON by default with one strict base64 decoder and every failure a `*SerializationException` (already conformant); a text-class content type on a `*string` return gives the text (branch exists); any other non-JSON content type on a non-binary return is a `*SerializationException` naming the content type (intended;  is open); a binary request body is sent unchanged under any selected content type through `invokeApiParams.rawBody` (landed, batch 6).
Why: five different outcomes across the twelve SDKs.
Where: `base_api.mustache`, `api/api.mustache`.
Test: `test/base_api_test.mustache`.

### Form values and multipart scalars (D39, D53)
Rule: a map or struct in a form-urlencoded body, and each composite item of an array, is written as compact JSON (D39), values with a `String` method (time, `DateTime`, uuid) count as scalars; in multipart a scalar (including date-time through `isTemporalScalar`) is a plain text part written with `stringify(v)` and only maps and model structs become `application/json` parts. Landed (batches 5 and 6).
D165: a form field with `formStyled` goes through `serializeStyledChecked(..., "query", ...)` in the prelude and the form encoder writes the result (`TestBhvSerializationwire502...`). D166: a `partEncoded` field is wrapped with `newEncodedPart(value, contentType, [2]string{name, value}...)`; `unwrapFormValue` sees through it and `allowReservedValue`, and `createOrderedPart` writes Content-Type and the declared headers in order, because `multipart.Writer.CreatePart` sorts header names (`TestBhvSerializationwire503...`). D297: a part whose encoding lists several types or a range gets an optional `<part>ContentType` field in its Options type, which `partContentType` checks against the list before `checkedPart` writes it (`TestBhvSerializationwire504...506`). D298: a part header with no fixed value gets an optional `<part><Header>` field, which `partHeaders` appends after the fixed headers and refuses when it holds a control character (`TestBhvSerializationwire507...509`).
Why: `%v` emitted go-specific repr text.
Where: `base_api.mustache`.
Test: `test/base_api_test.mustache`, pet API tests for `setPetPreferences` and `uploadPetDocument`.

### Parameter encoding (D49, D50)
Rule: `format: byte` parameters (and each element of an array of them) are standard base64 with padding (`stringify` and `toStringSlice` treat `[]byte` as a scalar); `allowReserved` keeps only the RFC 3986 query-legal reserved set literal and always encodes `#`, `[` and `]` (`encodeQueryAllowingReserved`); query and form encoding keep exactly `A-Za-z0-9-._~` literal (already conformant, lock test intended).
Why: the same bytes in all twelve.
Where: `value_serializer.mustache`, `base_api.mustache`.
Test: `test/value_serializer_test.mustache`, `test/base_api_test.mustache`.

### Path parameter dot segments (D48)
Rule: a path segment written as exactly `.` or `..` returns `ErrInvalidPathParameter` ("path parameter '<name>' must not be '.' or '..'") from `serializeStyledChecked` before any request (`.` and `..` in simple style, `.` in label style, never a matrix value); `a..b` and `.hidden` are accepted. Landed (batch 5).
Why: a dot segment would be normalised away from the intended resource.
Where: `value_serializer.mustache`, `path_utils.mustache`.
Test: `test/value_serializer_test.mustache`.

### Models: field remarks, additionalProperties, uri, byte (D56, D58)
Rule: `readOnly` and `writeOnly` properties carry only a doc remark and have no wire effect; `MarshalJSON` passes `AdditionalProperties` through `withoutDeclaredKeys` so a declared property wins and the key is written once; each `isUri` field is checked by `checkAbsoluteURI` as it is read and stays a `string`; a `[]byte` value is checked by `checkBase64` before `encoding/json` decodes it, so anything but padded standard RFC 4648 base64 (no `\r`/`\n`) is refused (D214). Landed (batches 5 and 6).
Why: one wire rule per feature in all twelve.
Where: `models/model.mustache`, `models/json_marshal.mustache`, `BetterGoCodegen.java`.
Test: `test/model_test.mustache`.

### Per-operation server types (D42)
Rule: a server variable gets one type per operation; a name occurring in two or more variants of the operation becomes `<VariantName><Var>`, a variable used once keeps its plain name (`enrichOperationServers`, computed once), so petstore gets `RegionalRegion`, `MirrorRegion` and `Channel`.
Why: duplicate type names failed to compile.
Where: `BetterGoCodegen.java`, `api/api.mustache`.
Test: `getMultiServerPetInfo` rows in `test/api/pet_api_test.mustache`.

### Identifiers, enums and literals (D40, D43, D44, D45, D46)
Rule: a digit-leading or empty sanitised name gets a deterministic letter `n` before casing and never goes through the reserved-word escape; go escapes nothing for variables because PascalCase fields never collide with keywords (conformant); a model named like a keyword or predeclared identifier in any letter case takes the `Model` prefix (`string` becomes `ModelString`), except `Error`, which keeps its name because the exported `Error` shadows nothing (the type-kind reserved words of `GoModelDescriptor` leave out `error`); enum string values are escaped in order (backslash, CR/LF/TAB, then the enum escape table) and the quote is escaped, never stripped, and the value sits inside a `/* */` comment that must stay comment-safe; every spec string written into a code literal goes through one value-preserving escaper (`formatGoScopes`, `toDefaultValue`; routing control characters through the shared escaper is intended).
Why: stripping or double-escaping changed values; the escape prefix made digit names illegal.
Where: `GoModelDescriptor` (names), the shared `toModelName` and `toVarName`, `formatGoScopes`, `models/model.mustache`, `servers.mustache`.
Test: `GoReservedWordsSpec`, the enum golden and `EdgeCases` rows.

### Multi-consumes content type selector rejects unknown values
Rule: operations with more than one request content type end in `requestContentType ...string`; an unrecognised value returns an error (`ErrInvalidRequest`-style, message "unsupported request content-type '<ct>' for <op>; declared types are [a, b, c]") and no value selects the first declared type.
Why: a typo must not ride the wire as an undeclared Content-Type.
Where: `api/api.mustache`.
Test: `test/api/pet_api_test.mustache` (`uploadPetDocument`, `setPetAvatar`).

### Required-parameter messages
Rule: the sentinel is `missing the required parameter` (lower case, with "the") and the operation layer wraps it with the parameter and `<Class>.<operation>`; an empty required path parameter comes from `requirePathParam` in `value_serializer` and is wrapped the same way (the clause shape `: path parameter '<x>' must not be empty` is the one accepted difference); a nil options struct is the distinct go-only message `options are required when calling <Class>.<op>` (forced).
Why: ST1005 forces the lower case, and the other SDKs cannot receive a null options object.
Where: `base_api.mustache`, `value_serializer.mustache`, `api/api.mustache`.
Test: `test/base_api_test.mustache`, `test/value_serializer_test.mustache`.

### Compression, empty bodies and decompression
Rule: an unsupported or chained `Content-Encoding` raises from the manual decompressor and the caller wraps it in an `ApiException` with the real status; an empty body (`len(raw) == 0`) passes through for any declared encoding; `deflate` is zlib-wrapped (`zlib.NewReader`). A decoder registered with `NewTransportOptionsBuilder().ContentDecoder(name, decoder)` (D205) is looked up first, by lower-case name, on a buffered call only (`[]byte` in, `[]byte` out), and its name is appended to the `Accept-Encoding` of a buffered call; a streamed call advertises only the built-in codecs.
Why: still-encoded bytes must never be returned; a 204 may carry a stale header.
Where: `default_api_client.mustache`.
Test: `test/default_api_client_unit_test.mustache`.

### Redirects, proxy, trust and Location
Rule: the HTTPS to HTTP body-replay guard anchors on the current hop (`via[len(via)-1]`); a `Location` that `req.URL.Parse` rejects is treated as missing by `locationGuardTransport`, so the 3xx is returned with its body; ambient proxy variables are ignored (the transport sets no `Proxy` function unless `TransportOptions` has a proxy, and the comment says so); `caCertPath` replaces the system trust store; the SDK's own `Proxy-Authorization` survives hops.
Why: replaying a TLS-protected body in cleartext or following an unparseable `Location` is wrong; one proxy source is predictable.
Where: `default_api_client.mustache`, `transport_options.mustache`.
Test: `test/default_api_client_test.mustache`, `test/transport_options_test.mustache`.

### ApiResult.headers is a copy
Rule: `NewApiResult` stores `maps.Clone(headers)` (conformant); the field is documented "do not mutate"; read-only is impossible in go.
Why: a caller mutating the result must not alter the transport's map.
Where: `api_result.mustache`.
Test: `test/api_result_test.mustache`.

### Deprecation markers
Rule: a deprecated operation carries a `// Deprecated:` doc paragraph on every public variant (`<Op>` and `<Op>WithHTTPInfo`).
Why: that is the marker `go vet` and `staticcheck` recognise.
Where: `api/api.mustache`.
Test: the golden.

### README floor
Rule: the README "Requirements" version states the `go.mod` `go` directive (1.25); the toolchain is bumped at regeneration.
Why: go enforces its floor as a hard build gate, so an understated README advertises a version the build rejects.
Where: `readme.mustache`, `go_mod.mustache`.
Test: `test/readme_test.mustache`.

### Tuples (prefixItems, #85)
Rule: a tuple of two to eight elements is an alias of `tuple.TupleN[...]` from the public runtime package `pkg/tuple` (`internal/tuple.mustache`, fields `V0` to `V(N-1)`, `MarshalJSON` and `UnmarshalJSON` through a JSON array of exactly N elements); a tuple of one element or of more than eight is a generated struct with the same array encoding. Arity is `vendorExtensions.goTupleArity`, the alias flags are `goTupleAlias`, `goTupleGeneric` and the file flag `hasTupleAlias`, set by `GoModelDescriptor.genericTuples`. The package is public because applications name the type through the alias, and it imports nothing from `pkg`, so `pkg/models` can import it without a cycle.
Why: the native Go tuple is the public type and a generated struct per tuple would add a name for no benefit; the generic types carry the length check once for every schema. A struct is needed for lengths the generic types do not cover.
Where: `internal/tuple.mustache` (written to `pkg/tuple`), `models/model.mustache`, `test/object_serializer_test.mustache` (the round-trip loop and the GeoPoint rows), `GoModelDescriptor.genericTuples`.
Test: `test/tuple_test.mustache` (mirror of `tuple.go`: the round trip for Tuple2 to Tuple8, the exact wire text, the wrong-length refusal and the unchanged receiver), `object_serializer_test.mustache` (GeoPoint round trip and wrong-length refusal).

### Decisions where go already conforms
Rule: no go-specific rule beyond the shared one for D18 and F268 (BOM stripped in the shared helper), D22 and F300 (`User-Agent` token is the module name), D26 and F324 (no default arguments: an optional body is passed as `nil`, forced), F080 (date-time decode is RFC 3339), F174 (numeric default literals), F206, F217 (uuid), F071 and F072, F090, F091, F094, F295, F020 (the `CACertPath` comment is reworded), F155 and F153, F391 (no `*/` in a `/* */` comment).
Why: confirmed already canonical.
Where: see the named templates in Layout.

## Shared model generator

Go's models come from the shared model generator (the shared `AGENTS.md`, section "Shared model generator"). `GoModelDescriptor` holds Go's model rules as data, and the model templates read every model decision from the decided view (`vendorExtensions.decided`, `vendorExtensions.decidedEnum` on a property). Only names and documentation text still come from the codegen model. `BetterGoCodegen` decides nothing about a model.

What `BetterGoCodegen` keeps that touches a model is a runtime or configuration fact:

- `modelFileFolder` (`pkg/models`): where the model files go.
- The descriptor leaves the FIELD kind unescaped: an exported Go field is PascalCase and never clashes with a keyword.
- `escapeStringDefault`: the escaping of a Go string literal. The byte order mark of an enum literal (a compile error in a source file) is the descriptor's `stringReplacement`.
- A union decode reads a variant into the local variable `localName` of the decided variant, which `goVarName` names so that it never shadows a predeclared type.

### Differences from before the shared generator

Each is an intended difference.

- A schema that only refers to a union (`AliasOfUnion`) is that union struct, not a struct with one `Text` field. This changes the public API. Bug fixed.
- A list or map of a `$ref` to a free-form object (`AliasContainers.Bags`) is `[]map[string]any`. Before, it named `MapStringany`, a type that does not exist, so the package did not compile. Bug fixed.
- A boolean inline enum member is `AllowanceConfirmedEnumTrue`, not `AllowanceConfirmedEnum_True`. This changes the public API.
- The generator runs `gofmt -s` after `goimports`, so a repeated element type in a composite literal is dropped.
- A `oneOf` with a discriminator that lists no value (no mapping and no subtype that carries one) tries its variants by shape. Before, its `UnmarshalJSON` had an empty switch and rejected every payload. Bug fixed.

## Known limitations and out of scope

Out of scope in every SDK, and the README says so (S11, closed backlog issues #53, #70, #78, #88, #90): callbacks and webhooks, XML bodies and `xml.nodeType`, Link Objects and mutual TLS. OpenAPI 3.2 and 3.1 are tracked by epics #49 and #96, and 3.2 documents load through the shared parser extension (D150).

Open or deferred items that touch go: F290 (the infallible `AuthHeaders()` returns an empty map on failure, forced by the interface, see Settled); F316 (a go model struct can be built with zero values and without validation, forced); classic allOf with a discriminator is #104.

Harmonised: a multipart file part is a `*BodySource` and is sent under its field name with the MIME type sniffed from that name, as the other eleven SDKs do; the `*os.File` filename path was removed with the switch to `BodySource`.
Not harmonised on purpose: the OAuth2 token decode is typed, so a numeric `access_token` or `refresh_token` fails the exchange where ten SDKs ignore the bad field (borderline-forced); `ClientAuthMethod` has no `String()` and the OAuth2 `String` forms differ; go model `%v` prints pointer addresses for optional fields (no decision); a oneOf or anyOf wrapper with no match returns `data does not match any oneOf schemas for <X>` while the central helper says `No oneOf/anyOf variant matched the JSON`. `format: number` is `float64` and lossy by design. SOCKS proxies are not supported.

## Build-breaking rules

- Generated files carry the `Code generated ... DO NOT EDIT.` marker. The root AGENTS.md says golangci-lint skips marked files and is not a live gate; `templates/go/golangci.mustache` now sets `linters.exclusions.generated: disable`, so check which is current before relying on either and never claim golangci-lint adds errcheck coverage until `GoLintingSpec` shows it.
- `go vet ./...` and `go tool staticcheck ./...` must pass (`GoLintingSpec`), so an error string must start lower case and a deprecated call must be marked.
- `gofmt -s` and `gofumpt` must produce no diff (`GoFormattingSpec`); the generator formats in the pinned `golang:1.26-alpine` image.
- Comments in templates are `/* */` blocks; a `//` inline comment inside a function is banned by the shared comment rule. A mustache `{{! }}` comment must not contain a literal `{{tag}}`.
- The module must build for `GOOS=js GOARCH=wasm` and `GOOS=wasip1 GOARCH=wasm` (`GoWasmSpec`) and for TinyGo `wasm` and `wasip1` (`GoTinyGoWasmSpec`, opt-in with `-Dwasm.tinygo=true` because the TinyGo image is about 2.4 GB), so no cgo and no OS-specific dependency. TinyGo's `crypto/tls` lacks `CertificateVerificationError`, `RecordHeaderError` and `AlertError`, so `isTLSFailure` is declared twice: `tls_failure.go` (`!tinygo`, by type) and `tls_failure_tinygo.go` (`tinygo`, x509 by type and the `tls: ` error prefix). Both answer the same question for `isRetryableTransportError`; change them together. `go test -tags tinygo` runs the tinygo file's unit test on the standard toolchain.
- Tests run with `-race` and CPU is bounded; golangci-lint and the Go build cache live under `/root/.cache/go`.
- The generator and the golden must be regenerated together; the golden formatters run in Docker and can be flaky (see the root AGENTS.md).

## Decisions taken in batch 6

The audit's own proposal was the default wherever no owner decision existed.

- Header merge: every layer (transport defaults, configuration defaults, header selector, operation headers, auth headers) is merged by `mergeHeaders` in `default_api_client.mustache`: a key that differs only in case replaces the earlier one, the later layer keeps its spelling, and the keys of one layer are visited in sorted order so the result never depends on map iteration. `removeHeader` and `hasHeader` are case-insensitive, so a caller's `accept-encoding` suppresses the injected one and `Content-Type` is dropped on a bodyless request whatever its spelling. Test: `TestDefaultApiClient_HeaderSpellingsAreMergedCaseInsensitively` and `TestMergeHeaders_...` in `test/default_api_client_unit_test.mustache`.
- Token expiry: one margin, applied when the token is stored: `expiry = now + expires_in - min(60 s, expires_in / 2)`, so a 60 s token is reused for 30 s and a 120 s token for 60 s. A grant response without `expires_in` (first fetch, refresh or exchange) leaves no expiry and the token is cached until invalidated; `expires_in <= 0` or unparseable still means stale on arrival. Tests that need a stale token use `"expires_in":0`. Test: `TestOAuth2TokenManager_ShortLivedTokensAreStillReused`, `..._RefreshWithoutExpiresInCachesTheNewToken`.
- OIDC rediscovery: when the discovery max-age lapses and the refetch fails, the previous delegate keeps serving (stale-if-error) and discovery is retried after 30 s; the first discovery still fails. `max-age=0` still refetches on every call (pinned by `TestOpenIdConnect_DiscoveryIsReusedForTheCacheControlMaxAge`; the floor the audit suggested was not taken). Test: `TestOpenIdConnect_FailedRediscoveryKeepsUsingThePreviousDelegate`.
- Query secrets in errors: `redactURL` replaces the query of a URL with `***` in transport-error messages (`request failed: ...`) and in the redirect refusal messages; the original `*url.Error` stays the cause. Test: `TestDefaultApiClient_NetworkErrorMessageRedactsTheQuery`.
- Trace propagator (race part): `traceContextPropagator` is an `atomic.Pointer`, so `SetTraceContextPropagator` may run while requests are in flight. Per-operation spans and metrics are not added. `InjectTraceContext(ctx, headers)` takes the call context and hands it to the propagator, so a span carried by the operation's `ctx` reaches `traceparent` and `tracestate` (F06, #131); the other eleven read the ambient context (D101). Tests: the span cases of `trace_context_util_test` pass the span through the call context, and `TestBhvTracing013`, `015` and `016` in `base_api_test` drive an operation under a real span. Test: `TestSetTraceContextPropagator_ConcurrentSetAndInjectIsRaceFree` (the suite runs with `-race`).
- F844 is already conforming: this file exists.

Deferred from batch 6 and not landed since: single-pass model decode (#107) (the response size limit, #112, landed as D138). The rest of that list, a per-call content type, the context-aware auth method, named inline parameter enums, values instead of pointers, typed union constructors and accessors, the per-group interface, exported enum value lists and the operation doc comment layout, landed in the later batches described below.

## Decisions taken in batch 7

The audit's own proposal was the default wherever no owner decision existed.

- Decoded responses (D92): when the body was decompressed, the returned headers drop `content-encoding` and `content-length`; an empty body or `identity` leaves them. Tests: `assertDecompresses` in `test/default_api_client_test.mustache`, `TestDefaultApiClient_DecodesZlibWrappedDeflateResponse`.
- Proxy URL in errors (D79): a rejected proxy value is shown with its `user:password@` part replaced by `***@` (`redactProxyUserinfo`, on the raw text because the value may not parse), and a `*url.Error` is unwrapped so the raw URL is not repeated. Test: `TestTransportOptions_ProxyRejectionMessages`.
- Cross-origin redirects: besides the fixed allowlist and the spec's apiKey header names, every request header that `isSecretHeaderName` treats as a secret (S15: key, token, secret, Authorization, Cookie, Proxy-Authorization) is removed on a cross-origin hop, except the named idempotency header (D405). Test: `TestDefaultApiClient_StripsSecretNamedHeadersAcrossCrossOriginRedirect`.
- Per-call authenticators: `invokeApiForResult` injects the API's own client into a per-call override that implements `auth.HttpAwareAuthenticator`, so a per-call OAuth2 or OIDC authenticator no longer fails with `ErrApiClientNotInjected`. Test: `TestBaseApi_PerCallHttpAwareAuthenticatorIsInjected`.
- Auth requests carry no caller default headers: every request that goes through `authApiClientAdapter` (token endpoint, OIDC discovery) is marked with `authRequestContextKey` and `SendRequestWithOptions` then skips `TransportOptions.DefaultHeaders`; User-Agent, X-Request-ID and the SDK's own headers stay. No exported API changed. Test: `TestDefaultApiClient_AuthRequestsOmitTheCallersDefaultHeaders`.
- File header: the info description in `api_info.mustache` goes through `unescapeDocComment`. Test: `TestMetadata_FileHeaderCarriesNoBackslashEscapedQuotes`.
- Tests only: F1169 (cookie from auth now asserts the header), F1063 (Set-Cookie is not replayed), F1067 (duplicate key keeps the last value), F1111 (StrictTag), F1144 (hostile Availability members), F1145, F1146, F1114, F1115, F1116, F1124 (slug), F1127 (required header and cookie guards), F1128 (createAccount), F1130 (trackingId), F1163 (offset-less date-time), F1075 (token request headers), F1159 (openid scope), F1151 (caller-owned handles stay open).
- Already conforming in go: F054 (the query, header, path and cookie content arms all use `serialize()`), F833, F854, F1044, F1045, F861, F922, F924, F925, F927, F931, F1142, F1079 (`Build()` rejects zero).
- Object-valued parameters (D47): `serializeStyled` and `serializeDeepObject` encode a model or string-keyed map property by property (`objectEntries`): exploded form query is `queryPairs` (one `name=value` per property in declaration order), comma form, simple header, label, matrix and the delimited styles are flat strings, deepObject is `name[prop]`. A null property is left out, and a nested object or array is the D47 `SerializationException` (`serializeStyledChecked`, `serializeDeepObject`). `serializeDeepObject` returns `queryPairs`, so the pairs keep their order in the query (#657). Tests: `TestSerializeStyled_ObjectValuedParameterFollowsItsStyle`, `TestPetApi_GetPetTagSendsObjectValuedAndStyledParameters`.
- apiKey names: the redirect allowlist and its tests render a spec apiKey header name through `goStringLiteral`, so a quote or backslash cannot break the file. Test: `BetterGoCodegenTest.escapesQuoteBackslashAndControlCharactersInAnApiKeyName`.
- More tests only: F1133 (redirect chain budget, chasm), F1161 (multi-value response headers and the typed status routes), F1069 (lowercase uuid path), F1158 (deepObject filter and matrix/label path), F1175 (prefixItems).
- Already conforming or settled in go: F824 (`Client.Close`, batch 5), F826 (`io.Reader`, batch 5), F229 (done), F803 (S8), F056 (S3), F090 (ambient proxy ignored by design), F149 (`TestBinaryResponse_TextPlainBodyForModelReturnIsASerializationError`), F1150 (go sets no `Proxy-Authorization` header itself; the transport proxy authenticates every hop).
- Not done in go: 401 replay (F855, since landed for the OAuth authenticators in batch 9), the response size limit option (#112, since landed as D138), a `String`/`GoString` on every model with a password field (F867: it needs a template flag for the field type, pointer or not, that cannot be verified without the gate), and more charsets (they need `golang.org/x/text`).

## Decisions taken in batch 9

- A 401 replays once. `auth.AccessTokenInvalidator` (public interface in `http_aware_authenticator.mustache`) has `InvalidateAccessToken()` and `InvalidateRefusedToken(refusedToken)`, implemented by the OAuth2 client credentials, password, authorization code and OpenID Connect authenticators (the token manager already had it; it drops the access token and keeps the refresh token, so the next token call is a refresh grant first). `invokeApiForResult` calls `InvalidateRefusedToken` with the Bearer token of the refused request on a 401 (D331; a requirement that names several schemes gets an `allOfInvalidatingAuthenticator`, so it replays too) and replays the request once with headers built again; a second 401 is the usual `*UnauthorizedException`, and a failed re-authentication leaves the original 401. API key, basic and bearer authenticators do not implement the interface and never replay. Go buffers every body (multipart and `io.Reader` bodies are read into a `[]byte` before the first send), so, like C#, no body is non-replayable and a multipart request is replayed too. Test: `TestBaseApi_A401OnOAuthRequestRenewsTheTokenAndReplaysOnce`, `TestBaseApi_ASecond401IsReportedAfterOneReplay`, `TestBaseApi_AFailedReauthenticationLeavesTheOriginal401`, `TestBaseApi_ABearerRequestIsNeverReplayedOnA401` and one `InvalidateAccessToken` test per authenticator.
- PKCE S256. `BuildAuthorizationURL` makes a 43-character verifier (32 `crypto/rand` bytes, base64url), keeps it in the authenticator and appends `code_challenge` (SHA-256, base64url) and `code_challenge_method=S256` after `state`; `ExchangeCode` sends `code_verifier` (after `redirect_uri` in the form order) once and forgets it, success or not. The OIDC delegate rebuilt by rediscovery inherits the verifier. OIDC (D140): `BuildAuthorizationURL` appends a fresh 43-character `nonce` last, held in the OIDC authenticator; `ExchangeCode` consumes it and validates the response's `id_token` through the unexported `exchangeCode`/`OAuth2TokenManager.exchange` check (nonce, discovered issuer, client id in `aud`, `exp` with 60 s skew; no signature check), returning `*OAuth2TokenException` and restoring the previous session on failure. Test: `TestBhvAuthoidc034` to `041`. Standard library only. Test: `TestOAuth2AuthCode_AuthorizeUrlCarriesAPkceChallengeThatTheExchangeProves`, `TestOAuth2AuthCode_EachAuthorizeUrlStartsANewChallengeAndTheVerifierIsSingleUse`, `TestOpenIdConnect_PkceVerifierSurvivesRediscovery`.
- Retries. `TransportOptionsBuilder.MaxRetries(n)` (default `DefaultMaxRetries` = 2, `0` disables, a negative value is `ErrInvalidMaxRetries` from `Build()`) and `TransportOptions.MaxRetries()`. The loop is in `baseApi.invokeApiForResult`, not in the transport, because every attempt must rebuild the headers and ask the authenticator again; `DefaultApiClient.retryPolicy()` hands it the limit and the timeout, so a custom `ApiClient` is never retried (its transport is the caller's). It retries a `*NetworkException` or `*NetworkTimeoutException` (not a cancellation or `ErrClientClosed`) and the statuses 408, 409, 429 and 500-599 except 501. The wait is 0.5 s doubling to 8 s minus up to 25% jitter, or the `Retry-After` header (seconds or HTTP date by the one grammar of D307) capped at 60 s. With a timeout the whole loop runs under one `context.WithTimeout`, and a wait that would outlast the deadline ends the retries with the last failure; cancelling the context during the wait returns the cancellation error. A replayed 401 does not count as a retry. The README and SKILLS describe it. The 60 s cap of `Retry-After` is tested on `retryAfterDelay` in `default_api_client_unit_test.mustache` (the internal-package test file). Test: `TestBaseApi_RetriesTwiceByDefaultWithBackoff`, `TestBaseApi_StopsAfterMaxRetriesAndReturnsTheLastFailure`, `TestBaseApi_MaxRetriesZeroSendsOneRequest`, `TestBaseApi_RetriesOnlyTheTransientStatuses`, `TestBaseApi_RetryAfterSecondsReplacesTheBackoff`, `TestBaseApi_RetryAfterHttpDateReplacesTheBackoff`, `TestBaseApi_RetriesNeverExtendTheEndToEndTimeout`, `TestBaseApi_ARetryAfterBeyondTheTimeoutEndsTheRetries`, `TestBaseApi_CancellingDuringTheBackoffStopsTheRetries`, `TestBaseApi_ARetryAppliesTheAuthenticationHeadersAgain`, `TestBaseApi_RetriesANetworkErrorThatHappenedBeforeAResponse`, `TestTransportOptions_MaxRetriesDefaultsToTwoAndZeroDisablesThem`. The mock-server tests that expect one failing request build their client with `MaxRetries(0)`.
- Error text cap. `ApiException.Error()` shows at most 1024 body bytes (cut on a character boundary) then `... (N more bytes)`, every control character (below 0x20 and 0x7f) as `\xNN`, and `***` for the value of authorization, proxy-authorization, cookie, set-cookie, www-authenticate, proxy-authenticate and any header name containing key, token or secret; `ResponseBody()` and `ResponseHeaders()` keep the real values. Test: `TestApiException_ErrorCapsTheBodyEscapesControlsAndMasksSecretHeaders`.
- F825 is rust only and skipped in go, where a caller already matches SDK errors with `errors.As` against the exported types.

## Decisions taken in batch 10

- Token response errors: the three 2xx token failures are the fixed texts `Token response is not valid JSON` (malformed body, no parser detail), `Token response is not a JSON object` and `Token response missing or empty access_token field`. Test: `TestOAuth2TokenManager_UnusableTokenResponsesUseTheFixedMessages`.
- `token_type`: a missing, null or case-insensitive `bearer` type is accepted; anything else is an `*OAuth2TokenException` `Unsupported token_type in token response` without the value. Test: `TestOAuth2TokenManager_ATokenTypeThatIsNotBearerIsRefusedWithoutEchoingIt`, `..._ABearerOrMissingTokenTypeIsAccepted`.
- OIDC discovery: an `issuer` that differs from the discovery URL minus `/.well-known/openid-configuration` (trailing slash ignored), a document with no issuer, and an authorization or token endpoint that is not https (http on `localhost`, `127.0.0.0/8` and `::1` is allowed) are a `*SerializationException`; a discovery URL that is neither is `ErrInsecureDiscoveryURL` before any request (D305). Test: `TestOpenIdConnect_DiscoveryIssuerMustMatchTheDiscoveryUrl`, `TestOpenIdConnect_DiscoveryRefusesClearTextEndpointsExceptLoopback`.
- CA messages: `failed to read CA certificate from "<path>": <cause>` and `failed to parse CA certificate from "<path>": no PEM blocks found`, carried by an unexported `caCertificateError` that still matches `ErrInvalidCACertificate` (and the cause) through `errors.Is`. Test: `TestTransportOptions_GarbagePemCaCertFileIsRejected`, `..._EmptyCaCertFileAndDirectoryGetTheirOwnMessages`.
- List rendering: the server-variable and content-type messages render lists as `[a, b, c]` through `bracketedList`. Tests: `TestServerConfiguration_RejectionMessageNamesValueVariableAndAllowedValues` and the two content-type rows in `test/api/pet_api_test.mustache`.
- Server URL substitution: all placeholders are replaced in one pass (`strings.NewReplacer`), so a value that contains `{other}` is never expanded again and the result no longer depends on map iteration order. Test: `TestServerConfiguration_AValueIsNeverExpandedAgain`.
- Cookies: the `Cookie` header from an authenticator is written sorted by cookie name. Test: `authintegration004`. A requirement that names several cookie schemes keeps its own order (`cookieOrder`), and an empty `Cookie` header counts as absent (#819, `langgo146`). The credentials are joined after the per-call headers, so a per-call `Cookie` header is kept and comes first (D404, `langgo160`).
- `make lint` runs `format-check` (`gofmt -s -l` and `gofumpt -l`, non-zero on any file listed), `vet` and `staticcheck` before golangci-lint.
- SKILLS and README: the error section names the `{{errorPrefix}}Exception` root and its four direct kinds, with a catch of the root after the `ApiException` arms; the README follows the java layout (Installation, Usage, Configuration with Raw responses, Timeouts, Retries, Expired tokens, Request id, Cancellation, Custom HTTP client; Caveats; Not supported with XML, Link Objects and mutual TLS); SKILLS Configuration has Custom Transport Options, Retries, Custom HTTP client, Cancellation and Raw responses. Tests: `TestReadme_HasTheSharedSectionsInTheSharedOrder`, `TestSkills_ConfigurationHasTheSharedSubsectionsInTheSharedOrder`, `TestSkills_ErrorHandlingNamesTheRootAndTheSiblingsOfApiError`.
- Tests only: F927 (the downgrade message is pinned exactly), F1065 (IPv6 proxy), F1073 and F1074 (bearer), F1112 (`BinaryVault.Equal`), F1129 (`TreatmentRecord`), F1124 (third server, `nickname`), F1135 (identity), F1136 (non-BMP filename), F1141 (`GetDefaults`), F1107 (snake_case and `...RedactsSecret` names renamed to `Test<Subject>_<Camel>`).
- Already conforming: F215 (`RequiredNullable` model and `TestDeserialize_RequiredNullableKeyMustBePresentAndNullIsKept`), F831 (`TooManyRequestsException`), F855 and F858 PKCE (batch 9), F1080 (batch 9), F1146 (`TestEdgeCases_InlinePhaseEnumRoundTripsItsWireValues`), F1180 (`auth.AccessTokenInvalidator`, batch 9), F290 (`AuthHeaders()` is infallible by the interface and `AuthHeadersOrError` is the one `base_api` calls; a panic would break the interface).
- Not done in go: a `String`/`GoString` on every model with a password field (F867: it needs a template flag for the field type, pointer or not, that cannot be verified without the gate), more charsets (they need `golang.org/x/text`), a released redirect body (net/http's client closes redirect bodies itself, and a closing double cannot be verified here), the response size limit option (#112) and the `models.Date` type (#126).

## Decisions taken in wave 2

Owner decisions of 2026-11-17 realised in go, with the triage of every item on the wave-2 work list.

The "Skipped" lists of batches 6, 7, 9 and 10 above are history: every id implemented below supersedes its entry there, and `TestModel_InlineEnumValueListIsNotExported` no longer exists (the list is exported, `TestModel_EnumsExposeTheirAllowedValues`).

### Implemented
- **F830 (request context on errors).** `ApiException` (so every subclass) has `RequestMethod()` and `RequestPath()` (the path without its query string or fragment), set by `AttachRequest(method, path)`, which keeps a value that is already set. `baseApi` calls it where it builds the error: a status error (`throwAPIError`), a refused redirect and a `*NetworkException` or `*NetworkTimeoutException` from the transport; the path is `params.path` after path substitution, or the URL path when a per-operation server made it absolute (`requestPathOf`). `Error()` gets a `Request: METHOD /path` line directly after the `HTTP status code` line, omitted when the request is unknown; the message text itself is unchanged (`API returned status code N`). The wording is the one python chose; csharp (`... for GET /path`) and dart (`GET /path returned status code N`) chose another, so the twelve still need one wording (shared decision). Test: `test/api_exception_test.mustache`, `test/base_api_test.mustache` (`StatusErrorCarriesTheRequestMethodAndPath...`), `test/base_api_unit_test.mustache`.
- **F827 and F842 (per-call options).** Every operation, convenience and `WithHTTPInfo`, ends in `callOptions ...RequestOption` (`request_option.mustache`): `WithTimeout(time.Duration)`, `WithHeaders(map)`, `WithMaxRetries(int)` and `WithRequestContentType(string)`. This frees the variadic slot `requestContentType ...string` held and gives an operation with no options struct a slot too. An invalid option (a timeout under one millisecond, a negative limit) returns `ErrInvalidTimeout` or `ErrInvalidMaxRetries` before any request is built. The timeout bounds the whole call, retries included, as a context deadline, and `RequestOptions.Timeout` hands it to `DefaultApiClient`, which gives that request a copy of its policy client with the timeout (so it can lengthen the client's too). The headers replace a header of the same name from any layer, after the authentication headers. A custom `ApiClient` is never retried, so `WithMaxRetries` does nothing for it. Test: `test/request_option_test.mustache`, `test/base_api_test.mustache` (`PerCall...`).
- **F868 (immutable models with a copy).** Every model property has `With<Property>(value)` with a value receiver returning the changed copy; an optional or nullable property also has `Without<Property>()`, and a model with additional properties has `WithAdditionalProperties(map)` (copies the map). The copy is shallow (the README says so). Test: `test/composed_schema_test.mustache` (`TestModel_With...`).
- **F1062 (several 2xx responses).** For an operation with `vendorExtensions.op.hasMultiple2xx`, `api.mustache` emits `decodeSuccess(status, body, &data)`: it decodes the body as the schema of that status (a `2XX` range last) and wraps it with the typed constructor; an undeclared 2xx falls back to the union's own decode. Test: `test/api/store_api_test.mustache` (`ReserveStockDecodesTheBodyByItsStatus`, a body that fits both schemas).
- **F878 (typed unions).** A oneOf or anyOf wrapper has `New<Variant><Union>(v)`, `As<Variant>() (v, ok)` and `Is<Variant>()` per variant (the names come from the descriptor's `variantNaming` and container suffixes: `[]byte` is `ByteSlice`, `map[string]int32` is `Int32Map`; the model templates print the decided variant name, and a success union's constructors read the `variantName` of each success row); `MarshalJSON` rejects a value that is not a declared variant, the zero union included. The untyped `New<Union>(any)` stays. Test: `test/composed_schema_test.mustache`, `BetterGoCodegenTest`.
- **F879 (interface per API group).** `<Group>ApiInterface` lists every operation and its `WithHTTPInfo` variant, with `var _ <Group>ApiInterface = (*<Group>Api)(nil)`. The assertion is the test: it fails to compile when the two drift.
- **F879 widened (mockable client, mocking001 to 009).** The `Client` group fields are typed as `<Group>ApiInterface`, not `*<Group>Api`, and `Client.Close()` returns nil when the client holds no transport, so `&pkg.Client{Pet: fake}` is a usable client of fakes. `newClient` builds each group, sets its scheme credentials on the concrete pointer, and only then stores it in the interface field. There is no client interface (Go interfaces carry no fields), so mocking007 is an exception and mocking008 is the Go test. Tests: `test/client_test.mustache` (mocking001, 002, 008), `test/api/pet_api_test.mustache` (003 to 006) and `test/readme_test.mustache` (009).
- **F877 (by value).** An operation returning a slice (byte slices too), a map or a string returns it by value (`vendorExtensions.returnByValue`, `returnsByValue`); an empty body is still the typed empty-body `ApiException`. `ApiResult[T].Data` stays `*T`: nil means no body, and the generic type has no by-value form. Test: `BetterGoCodegenTest`, and every generated test that reads such a result.
- **F894 (package metadata).** `repositoryUrl`, `homepageUrl`, `authors`, `documentationUrl` and `issueTrackerUrl` are registered in `BetterGoCodegen` and written to the README Module list when given, next to the version and `licenseId` (SPDX). `go.mod` has no metadata fields, so the manifest carries only the SPDX line it already had. The shared option plumbing is not changed (see the shared needs below).
- **F862 (credentials).** Every per-scheme authenticator constructor (`auth/scheme_authenticator.mustache`, rendered by `renderSchemeAuthenticator`) resolves each credential through `auth.ResolveCredential(passed, envName, what)`: a non-empty argument wins, then the variable the shared generator named (`envVars` in the scheme context, `{PREFIX}_{FIELD}`, qualified by scheme id when two schemes share a field), read once at construction; an empty variable is unset. A credential found in neither place returns an error wrapping `auth.ErrMissingCredential` (the root `ErrMissingCredential` is the same value) and naming the variable, so every scheme constructor, the OAuth ones included, returns `(T, error)`; a Bearer scheme's error also matches `auth.ErrInvalidBearerToken`, as the old empty-token check did. A Bearer scheme also has `New<Scheme>AuthenticatorWithProvider(host, provider)` (the provider is asked for every request and no variable is read). `New<Client>WithToken(host, accessToken, ...)` reads `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` with `envVarPrefix` (the API title, shared by all languages; the old go-only module-leaf `envPrefix` is gone), and `New<Client>WithTokenProvider(host, provider, ...)` and `auth.NewBearerAuthenticatorWithProvider` take a `func(ctx) (string, error)` run for every request. Test: `test/scheme_authenticator_test.mustache` (one set of tests per scheme from `schemeAuthTests`: precedence, empty and unset variable, provider) and `test/client_test.mustache`.
- **D167 (response media type by Accept).** `WithHeaders(map[string]string{"Accept": "image/png"})` replaces the declared Accept list, because `mergeHeaders` replaces a key that differs only in case, so the request carries one Accept header; no code change was needed. Test: `TestBhvOperations501_PetApi_GetPetPhotoSendsOnlyThePerCallAccept` in `test/api/pet_api_test.mustache`.
- **D168 (typed response headers).** `AbstractBetterCodegen.writeResponseHeadersFiles` renders `api/response_headers.mustache` to `pkg/options/<op>_response_headers.go` for each operation with `hasResponseHeaders`: unexported fields with exported getters (`*T`, or `[]T` for an array; a header of any other schema is a `string`) and `New<Op>ResponseHeadersFrom(map[string]string) (*<Op>ResponseHeaders, error)`, which looks names up without case and returns a `*SerializationException`. Test: `TestBhvHeaders501_...` and `TestBhvHeaders502_...` in `test/api/store_api_test.mustache`. D294 adds one extra method per non-primary response media type of an operation whose success schemas differ, named by the type suffix, which sends only that type in Accept (`GetPetPhotoJpeg`, test `operations502`); D295 gives a 4xx, 5xx or default response that declares headers its own `<Op><Status>ResponseHeaders` type read the same way (`GetMemo404`, `GetMemoServer`, tests `headers802` and `headers803`).
- **D208 (per-call raw query).** `WithRawQuery(string) RequestOption` (`request_option.mustache`) sets `callSettings.rawQuery`; the option validates it (RFC 3986 query characters and complete percent-encodings, `isRawQuery`) and an invalid value makes the call return `ErrInvalidRawQuery` before any request, wrapped as `invalid raw query: must hold only URL query characters and complete percent-encodings` (the lower-case first letter is the forced ST1005 idiom; the value is never echoed). `baseApi.invokeCall` appends it with `appendRawQuery` after the encoded query and any API-key query credential, on every attempt; a Link or next-URL page clears it in `fetch<Op>Page`, because that URL already holds the whole query. Test: `TestBhvMisc083_PetApi_...`, `TestBhvOptions800_PetApi_...`, `TestBhvOptions801_PetApi_...` in `test/api/pet_api_test.mustache`.
- **F827 (every operation takes per-call options).** Satisfied without an Options struct: the `...RequestOption` tail is on every operation, so `mintsOptionsForEveryOperation()` stays `false` (an empty Options struct in front of it would add a parameter and no capability). Test: `store_api_test.mustache` (`AnOperationWithoutAnOptionsStructTakesPerCallHeaders`), `BetterGoCodegenTest`.
- **F857 (one credential per scheme).** `credentials.mustache` generates `Credentials` (one `Authenticator` field per scheme, named after it, from `credentialSchemes`) and `New<Client>WithCredentials(host, credentials, transport)`. Each operation passes its accepted scheme ids (`authMethods`, spec order) as `schemes` to `invokeApi`, and `baseApi` applies the first one the client has a credential for, else the single authenticator of `New<Client>`; `security: []` still passes `noAuth`. The per-call `Auth` field and the `pkg/options/authenticator.go` mirror interface are gone. Shared need: `SharedOperationGenerator.withSignature` still adds an `options` argument to an operation whose only reason was security, so such an operation takes an empty Options struct (pass nil). Test: `pet_api_test.mustache` (`AddPetUsesOnlyTheCredentialOfTheSchemeItRequires` and neighbours).
- **F840 (cookies).** Already as decided: a legal value is sent raw, an illegal one returns `ErrInvalidCookie` before sending, a percent-encoded value stays as the caller wrote it. Test: `pet_api_test.mustache` (`CookieParamIsSentRawOrRefusedBeforeSending`). An explicit `style: form` is not told apart from the default by the shared parameter model, so nothing encodes on the caller's behalf.
- **F1078 (graceful Close).** `DefaultApiClient.Close` sets the closed flag and releases only the transport the SDK created; it no longer cancels a base context, so a request in flight finishes and only its own context cancels it. Test: `default_api_client_test.mustache` (`CloseLetsTheRequestsInFlightFinish`, `CloseNeverClosesACallerSuppliedClient`).
- **F316 (no validation at construction).** `New<Model>` and the `With` methods only assign. Test: `model_test.mustache` (`ConstructionNeverValidatesAnEnumValue`, `DecodingAnUnknownEnumValueFailsLoudly`).
- **F1085 (test TLS keys).** Done as a shared change: the run generates the test CA and server certificate and mounts them at `testdata/certs`; none is committed.
- **F866 (sibling default on a `$ref`).** the descriptor (`refSiblingEnumDefaultIsMember`) turns `siblingDefaultEnumType` plus `siblingDefaultEnumVar` into the property's default (`AvailabilityOnHold`), so the existing default paths of `model.mustache` (the `New` function and the decoder) apply it with no template change. Only a referenced string enum; the schema's own default wins. Test: `test/model_test.mustache` (`ASiblingDefault...`), `BetterGoCodegenTest`.
- **F874 and F1053 (the call context reaches the token request).** `auth.ContextAuthenticator` (`AuthHeadersOrErrorContext(ctx)`) is implemented by the client credentials, password, authorization code, OpenID Connect and bearer authenticators; `baseApi` prefers it, `auth.RequestOptions.Context` carries the context to the transport through `authApiClientAdapter`, and the token manager and OIDC discovery send their requests with it. Cancelling the call aborts the token request and releases the manager's lock. A caller blocked on that lock behind another call's token request still waits for it. Test: `test/base_api_test.mustache` (`CancellingTheCallAbortsTheTokenRequest`, `AnAuthenticatorThatNeedsRequestsReceivesTheCallContext`).
- **F882 (operation doc comments).** The comment lists only the positional parameters (`ctx`, path, body), `options` and `callOptions`, leaves the query, header, form and cookie parameters to the Options struct, and ends with a `//` paragraph and `METHOD /path`. After the parameter examples, D169 adds one `<heading> example: <summary>` line per `operationExamples` row (its description, then its value, each on its own `//` line, from the decided `row*Comment` text of the row) and D170 adds one `Extension <name>: <value>` line per `exposedExtensions` row, each group after a blank `//` line; a typed response header getter ends with `Example: <value>` when the header declares one.
- **Enum constants share the scope of the types (#533).** A constant is `<Type><Member>` at package scope, so `Status` with `active` collides with a model `StatusActive` and does not compile. `GoModelDescriptor` declares `enumMembersShareTypeScope()` and `ModelDecisions.freeEnumMembers` gives the constant the suffix `Value`, then a number; the model keeps its name. Test: `GoModelDescriptorTest`.
- **F876 (inline parameter enums).** An inline enum parameter is a named type in the options package (`FindPetsByStatusStatus`, constants `...Available`, a `String` method), built in `completeOptions`. Only a scalar string or integer enum; an array of enum values stays the element type.
- **F881 (enum values).** `All<Enum>Values()` is exported for inline enums too and every enum has `IsValid()`.
- **F308 (integer enum casing).** `NUMBER_1` becomes `Number1` (`PriorityNumber1`, `...NumberMinus1`).
- **F1055 (injected names).** A path or body parameter named like an argument or a local of the operation body (`ctx`, `options`, `server`, `callOptions`, `path`, `result`, the imported package names and the others in the descriptor's `injectedArguments`) gets the suffix `Param`. The petstore fixture row stays open because it needs the shared spec.
- **F229 (connection reuse).** The owned transport keeps 10 idle connections per host (`MaxIdleConnsPerHost`), where the default of 2 applies otherwise.
- **F889, F834, F835, F836, F837, F828 (README and SKILLS notes).** README sections Credentials, Per-call options, Errors, Operations with several success responses, Models are immutable, Logging and tracing, Response compression, Versioning and supported Go, Behaviours to know; SKILLS Credentials, Per-call options, Response compression, logging and versioning.
- **F930, F1121, F1140 (tests).** `test/base_api_unit_test.mustache` refuses a nested object and an array of objects in a form-urlencoded body (internal, since no operation has such a field) and pins that an explicit Accept header parameter beats the client default and the negotiated one; `test/default_api_client_unit_test.mustache` pins that a followed, a refused and an exhausted redirect response is closed.

### Already satisfied or forced
- **F1087.** go keeps its floor: `go.mod` says `go 1.25`, which is not newer than the oldest non-end-of-life Go.
- **F1178, F1082.** java and node only.
- **F875.** Done (D130, #126): `format: date` is `civil.Date` from `cloud.google.com/go/civil` in every parameter, option, form field and model field. Its text is `YYYY-MM-DD`, decoding refuses a value that is not a real date, and a zero date is refused as a missing path parameter. `format: time` stays a string.

### Shared, not go
- **Shared, not go.** The petstore spec names a security scheme it never declares (#121), and the wording of the request-context message differs in python, csharp and dart. The go public API added above (With/Without copies, typed union accessors, `All<Enum>Values`, `RequestOption`, `<Group>ApiInterface`, the request context on `ApiException`, the context-aware authenticator, the `callOptions` parameter) is the shape the other languages are compared against.

## Verify

```
etc/ci-local.sh check Go
./gradlew verify -Pgroups=go
```

Inside the generated module: `make lint`, `make vet`, `make staticcheck`, `make test`, `make docs`.

## Batch 5 (landed)

- F826: multipart file fields are `*BodySource` (streamed; see the multipart rule below), arrays are `[]*BodySource`, and the `file` type mapping stays `io.Reader` only for other uses (`operation/MultipartFileParts` rewrites the multipart fields).
- F831: `TooManyRequestsException` (429, a `ClientException`) selected by `FromResponse`; test rows in `test/api_exception_test.mustache`.
- F833: see Content parameters above; test `TestEncodeContentCookieValue_UsesTheUnreservedSetOnly` in `test/object_serializer_test.mustache`.
- F839: `CheckRedirect` restores the method and body on 301/302 for every method except POST (net/http demotes all of them); 303 and 307/308 already conform. Test `TestDefaultApiClient_RedirectMethodRewriting`.
- F824: `Close()` cancels the base context, closes idle connections of the owned transport only, and later calls return `ErrClientClosed`; test `TestDefaultApiClient_ClosedClientRejectsRequestsAndLeavesSuppliedDoerOpen`.
- F832: already conforming (the error names `Class.operationId`).

## Streaming: binary responses (capability 1 of #114, D118 to D122)

### The transport returns an unread body
Rule: a second interface, `StreamingApiClient`, carries `SendStreaming(method, url, headers, body, opts *RequestOptions) (*ApiStreamResponse, error)`; Go interfaces have no default method, so `baseApi.invokeCall` checks for it with a type assertion when a stream call starts (D118, the pattern `retryPolicyProvider` already uses). A transport without it fails the call with `ErrStreamingUnsupported`, whose message names the transport (`%T`), before anything is sent; its buffered calls are untouched. `ApiStreamResponse` holds `StatusCode`, lower-cased `Headers` and the open `Body io.ReadCloser`, with `ReadBounded(maxBytes)` (reads, closes, returns a buffered `*ApiHttpResponse` whose text is decoded for a text content type and base64 otherwise) and a `String()` of the status only. `RequestOptions` gained `IdleTimeout`.
Why: a method added to `ApiClient` would break every custom transport; a separate interface keeps them compiling.
Where: `api_client.mustache`, `api_stream_response.mustache`, `base_api.mustache` (`invokeApiForStream` and `invokeApiForResult` share the one `invokeCall`, so the hook, the headers, the authentication, the retries and the 401 replay are the buffered code), `default_api_client.mustache`.
Test: `default_api_client_unit_test.mustache` (`bhvStreaming001` and the rest), `base_api_unit_test.mustache` (012, 015, 017), `base_api_test.mustache` (008, 014, 018, 030), `client_test.mustache` (021), `api/pet_api_test.mustache` (009).

### The header phase and the timeout
Rule: the retry loop stays in `baseApi` (every attempt rebuilds the headers) and the redirects stay in the policy client, so a stream call is the buffered call up to the response headers. `DefaultApiClient.prepareRequest` is the header and body preparation both paths share. For a stream the policy client is copied with `Timeout = 0` (the body read would count against it) and `SendStreaming` runs a timer that cancels the request context unless the headers arrive first; `baseApi` passes what is left of the one budget (`RequestOptions.Timeout`) to each attempt and keeps the budget context only for authentication and the waits between retries. A non-2xx status is read up to 64 KiB through `ReadBounded` and raised through `throwAPIError`, so it can be retried like a buffered failure and never returns a stream. A 3xx that was not followed is treated the same way.
Where: `default_api_client.mustache`, `base_api.mustache`.
Test: `bhvStreaming010`, `014`, `016`, `008`.

### The body: idle timeout, truncation, decoding, cancellation
Rule: the body is a private `streamBody` over a `trackedBody` (remembers the last error of the connection, so a decoder failure is told from a transport failure) and, for an encoded body, a decoder built on the first read (gzip, deflate, br, zstd) so the header-phase timer is not spent on it. A read arms a per-read timer (`TransportOptions.IdleTimeout`, default 60000 ms, `nil` or `0` disables) that cancels the request context; the error is then `*NetworkTimeoutException`. A reset or a body shorter than its `Content-Length` is `*StreamException` (a `*NetworkException`, status 0, the cause kept); a corrupt compressed body is an `*ApiException` with the real status; a cancelled call context is the cancellation error and never a timeout; a read after `Close` is `io.ErrClosedPipe`. Nothing is retried once `invokeCall` has returned the stream. `Close` cancels the request context first and then closes the body: Go 1.27 reads the rest of an HTTP/1 body on `Close`, which an endless feed never finishes (`bhvStreaming031`). D92 holds: an encoded body's `content-encoding` and `content-length` headers are dropped.
Where: `default_api_client.mustache`, `transport_options.mustache`, `errors/stream_error.mustache`.
Test: `bhvStreaming011`, `012`, `013`, `015`, `019`, `020`, `031`, `032`, `033`, `transport_options_test.mustache` (the `IdleTimeout` row).

### Closing the client cancels open streams
Rule: `DefaultApiClient` keeps the open `streamBody` values in a registry; `Close` marks the client closed, aborts each of them (their next read returns `ErrClientClosed`) and releases the owned transport. A request in flight that is not a stream still finishes. `track` refuses a stream that finishes its headers after `Close` and the call returns `ErrClientClosed`.
Where: `default_api_client.mustache`.
Test: `client_test.mustache` (`bhvStreaming021`).

### Binary operations return `*ByteStream`
Rule: `BetterGoCodegen.printStreamReturn` sets `streamsBinary` on `vendorExtensions.op` and rewrites `returnType` to `ByteStream` (by pointer) for an operation whose `streamKind` is `binary`, so the interface, the method and `...WithHTTPInfo` (`*ApiResult[ByteStream]`, empty `RawBody`) say so and `api/api.mustache` calls `invokeApiForStream`. `ByteStream` has `StatusCode()`, `Headers()`, `Read`, `ReadAll()` (reads, closes), an idempotent `Close()` and a `String()` of the status and the bytes delivered. A `format: byte` return is not binary and stays `[]byte`. `AbstractBetterCodegen.postProcessSupportingFileData` hands the README and SKILLS the first such operation (`binaryStreamOperation`) for the Streaming example.
Where: `BetterGoCodegen`, `api/api.mustache`, `byte_stream.mustache`, `readme.mustache`, `skills.mustache`.
Test: `bhvStreaming009`, `bhvStreaming029`, the avatar, document and photo rows of `api/pet_api_test.mustache` (they close their stream).

## Streaming: JSON Lines and server-sent events (capability 2 of #114, D120 to D122)

### Operations
Rule: for `streamOnly` operations `BetterGoCodegen.printStreamReturn` sets `streamsSse` or `streamsJsonLines`, `streamTyped` (decode the line or data as the schema; a text SSE feed hands the raw string over) and `streamItem` (the Go item type, `string` when untyped), and rewrites `returnType` to `SseStream[T]` or `JsonLinesStream[T]`. `api/api.mustache` then emits only `<streamMethodName>(ctx, ...args, callOptions ...RequestOption) (*Carrier, error)` in the group interface and the struct: no buffered method and no `WithHTTPInfo`. The request preparation (validation, path, query, headers, body) is the partial `api/operation_prelude.mustache`, shared with the buffered method, and the method ends in `invokeSse` or `invokeJsonLines` with `decodeItem[T]` or `decodeText`. The stream settings are `RequestOption`s (`WithIdleTimeout`, `WithMaxReconnects`, `WithReconnectDelay`, `WithLastEventID`, `WithMaxEventBytes`) held in `callSettings`; an invalid one fails the call before any request.
Why: iter.Seq2 cannot carry a status, headers and an idempotent close, so the carriers are structs whose `All()` is the sequence; stream settings follow the existing call-option style (D-row: design 6.2 lists them as `RequestOption`s).
Where: `BetterGoCodegen`, `api/api.mustache`, `api/operation_prelude.mustache`, `request_option.mustache`.
Test: `base_api_unit_test.mustache` (`bhvStreaming028`).

### Parser and carriers
Rule: `lineReader` splits at LF, CR or CRLF (a CR sets a skip-LF flag) and drops one leading BOM; a last line without a line end is returned and flagged, so JSON Lines decodes it and the SSE parser discards it. `sseParser` follows the WHATWG grammar and returns nil at a clean end. `JsonLinesStream` skips blank lines, numbers lines from 1, and ends on the first item that does not decode, or is the JSON null, with a `*SerializationException` ("Line N ...", "Record N ...", "Part N ..."); a line or event over `maxEventBytes` (1 MiB) is a `*SerializationException` too. `All()` closes the stream when the loop ends or breaks.
Where: `event_stream.mustache`, `json_lines_stream.mustache`.
Test: `test/event_stream_test.mustache` (the new mirror test file of `event_stream.go`: `bhvStreaming002` to `005`, `bhvSse001` to `005`, `008` to `011`, `014`, `016`, `017`, `019`, `021` to `023`), `default_api_client_unit_test.mustache` (`bhvStreaming006`, `007`).

### Reconnect
Rule: `invokeSse` builds the opener: every connection is `invokeApiForStream` with a copy of the headers (plus `Last-Event-ID` when the id is not empty) and, after the first, a fresh `callState`, so the hook, the headers and the authentication are rebuilt and the retries apply. The first connection is made by the operation call. `SseStream.reconnect` runs after a clean end (it counts as a failure against `maxReconnects`; a clean end with no reconnects left is a `*StreamException`, and `0` ends quietly), a `*NetworkException` (a `*StreamException` or an idle `*NetworkTimeoutException`) and a 408, 429 or 5xx on the new connection; every other failure, a cancellation and `ErrClientClosed` end the stream. The wait (`reconnectWait`, tested without sleeping) is the server's `retry`, else `Retry-After` on 429, 502, 503 and 504, else the delay doubling to 30 s minus up to 25% jitter. An event named `error` is a `*ApiException`; the `sseTerminator` data ends the stream undelivered.
Where: `sse_stream.mustache`, `base_api.mustache` (`invokeSse`, `invokeJsonLines`).
Test: `default_api_client_unit_test.mustache` (`bhvSse007`, `015`, `018`), `base_api_unit_test.mustache` (`bhvSse006`, `012`, `013`, `020`).

## Streaming: uploads (capability 3 of #114, D121 item 6)

### `BodySource` is the body type of a raw binary request
Rule: `BodySource` (`body_source.mustache`, a struct in the SDK package) has the replayable constructors `BodyFromBytes` (the slice is not copied), `BodyFromFile` (opened and closed per send, length is the size), `BodyFromReadSeeker` (rewound to its start offset, never closed) and `BodyFromFactory` (every stream it returns is closed by the SDK), the single-use `BodyFromReader` (a reader that is an `io.ReadSeeker` becomes `BodyFromReadSeeker`; a second `Open` returns `ErrBodyConsumed`), `WithLength`, `Replayable`, `Length`, `Open` (public, for a custom `ApiClient`) and a `String` of kind and length only. `DecidedBody.retypeStreamedUpload` runs before the shared pass and sets the body parameter type to `*BodySource` when the request body is binary and not multipart or form. `baseApi.invokeCall` passes the `*BodySource` to the transport as the body under any selected content type and treats it as `streamBody` (no retry, no 401 replay) when it is single use.
Where: `BetterGoCodegen`, `body_source.mustache`, `base_api.mustache`.
Test: golden `api/pet_api_test.mustache` (the avatar rows), `base_api_test.mustache` (`bhvMisc217`).

### The transport sends it as it is read
Rule: `DefaultApiClient.prepareRequest` hands a `*BodySource` on and `newRequest` opens it for the send: a known length sets `ContentLength` (0 is `http.NoBody`), an unknown one `-1` (chunked), and a replayable body gets a `GetBody` that opens it again, which is what net/http uses for a 307 or 308 redirect. net/http returns a 307 or 308 with a body and no `GetBody` as an ordinary response, so `refusesToReplay` turns it into an `*ApiException` with the redirect status and `Refusing to replay a streamed request body` when redirects are followed; the body is never buffered. The retry loop stays in `baseApi`, so each retry opens the source again.
Where: `default_api_client.mustache`.
Test: `default_api_client_unit_test.mustache` (`bhvStreaming023`, `024`, `025`, `027`, `bhvRetries032`), `base_api_unit_test.mustache` (`bhvStreaming026`).

### An event stream request with a single-use body never reconnects
Rule: `openSse` takes `singleUse`; when true `maxReconnects` is 0 whatever the options say. `invokeSse` passes `singleUseBody(params.body)`.
Where: `sse_stream.mustache`, `base_api.mustache`.
Test: `event_stream_test.mustache` (`bhvSse016`).

## Pagination (capability 4 of #114, D123, D124)

### `Paginator[T, C]`, `Page[T, C]` and the Pages methods
Rule: for an operation with `vendorExtensions.op.hasPagesMethod` the api template emits `<Op>Pages(ctx, ...args, options, callOptions...)` (and the same line in `<Group>ApiInterface`, through `operation_pages_interface.mustache`) returning `*Paginator[Item, Cursor]`, with `NoCursor` as the cursor type of a `Link` list. `BetterGoCodegen.printPagination` adds `paginatorType`, `goCursorType` and `goCursorField` (the options struct field) to the shared `pagination` map. Go has no generic default, so `Paginator` and `Page` carry two type parameters (the design table writes one): the cursor must be typed like the request parameter (`*string`, `*int32`, `*int64`), and `Page.Result` is an `*ApiResult[any]` because a third parameter would make every signature unreadable. `Items()` and `Pages()` are `iter.Seq2` with the error as the second value; each range builds new state, so re-iteration restarts. The options struct is copied by value (`base := *options`) and the cursor set on the copy for each page. `pageItems` and `pageCursor` read the page property whether it is a value or a pointer and convert an integer cursor property to the integer type of the parameter.
Where: `BetterGoCodegen`, `paginator.mustache`, `page.mustache`, `api/api.mustache`, `api/operation_pages.mustache`, `api/operation_pages_interface.mustache`.
Test: `test/paginator_test.mustache` (the mirror test file of `paginator.go`: `bhvPagination001` to `032`).

### Link header lists and the loop guard
Rule: a `Link` operation is split into `<Op>WithHTTPInfo` and a private `fetch<Op>Page(..., pageURL *string, ...)` that replaces the path with the URL and clears the query parameters; `invokeCall` appends the authentication query to a URL that already has a query with `&`. `linkNext` (`link_header.mustache`, tested through the `Link` pagination ids in `paginator_test.mustache`) reads RFC 8288. `newLinkPaginator` resolves a relative link against the previous page URL (the base URL for the first page), refuses a scheme, host or port other than the client's with `*PaginationException` before anything is sent, and treats a link to the page just read as a repeat. `newCursorPaginator` ends on a nil or empty cursor and yields `*PaginationException` after the page whose cursor equals the one sent. `PaginationException` (`errors/pagination_error.mustache`) satisfies the root error directly, not `*ApiException` or `*NetworkException`.
Where: `paginator.mustache`, `link_header.mustache`, `errors/pagination_error.mustache`, `base_api.mustache`.
Test: `bhvPagination007`, `008`, `014`, `023`, `031`.

### Offset, page number, id cursor and next URL in the body lists
Rule: `BetterGoCodegen.printPagination` sets `goCursorType` to `NoCursor` for every list whose next page is a URL (`isUrlPaged`: a `Link` header or a body property), and to the cursor type otherwise (`int32` for an offset or a page number, the cursor type for a token or id cursor). `api/operation_pages.mustache` emits one branch per style: `newCursorPaginator` for the token and id cursors (the id style ends when `has_more` is false, read by `pageFlag`), `newOffsetPaginator` and `newPagePaginator` for the integer styles (`pageMore` ends a page with no items or a false flag), and `newNextURLPaginator` for a next URL in the body, which `api/api.mustache` fetches through the same private `fetch<Op>Page` as a `Link` list. The runtime reads a has_more flag and a next URL by reflection (`pageFlag`, `pageNextURL`), so a required or optional property works the same. No language impossibility is named: Go has the integer and string types each style needs.
Where: `BetterGoCodegen`, `paginator.mustache`, `api/operation_pages.mustache`, `api/api.mustache`, `page.mustache`.
Test: `bhvPagination004`, `005`, `006`, `029`, and `024` (the list of paged methods).

## Gate lessons (what broke the gate and how to avoid it)

- Generated code is verified only by the Docker specs, so a template edit is unproven until `etc/ci-local.sh check Go` is green (GoFormattingSpec, GoLintingSpec, GoClientSpec). Run it before every push; the quick mode skips the integration specs and lets lint failures through.
- Never write `{{` in a Go composite literal or a Mustache comment: `map[string]struct{{}}` and `{{! ... {{#x}} ... }}` close at the first `}}` and leak the tail. Add a space (`struct{ }`) or use `{{{ }}}`. Catch: `grep -rn '{{!.*{{' src/main/resources/templates/go`, then regenerate Go.
- Generated Go uses `/* */` comments, never `//` (GoFormattingSpec). Catch: `grep -rn '^\s*//' src/main/resources/templates/go`.
- staticcheck QF1002 wants a tagged switch (`switch x { case ... }`) instead of `switch { case x == ... }` on one variable; ST1005 wants lowercase error strings with no capital or trailing period when they come from `errors.New` or `fmt.Errorf`; the stream messages are built with `fmt.Sprintf`, which the check does not read, so they keep the capital the other SDKs use. Catch: GoLintingSpec (golangci-lint with staticcheck). Do not enable `F050` (generated files) without a baseline.
- Unit and integration test templates share one package: never reuse a `TestX` name across them (`func TestX redeclared`). Catch: `grep -rhn '^func Test' src/main/resources/templates/go/test | sort -k2 | uniq -d -f1`, or `go vet ./...` on the golden.
- A `[16]byte` (`uuid.UUID`) is a scalar, not a list: check it before the array/slice branch in `value_serializer.mustache` or it serializes as 16 numbers. Catch: a uuid parameter in GoClientSpec.
- Stub clients and canned responses in test templates must return a body the generated decoder accepts (a valid `Pet` object, not `""` or `{}` once required fields are enforced), or the test fails in `UnmarshalJSON`, not in the code under test. Catch: `go test ./...` in GoClientSpec.
- Encode once, at the URL builder: never strip or add percent-encoding in `SerializeValue`/`SerializeStyled` (double encoding). Catch: the path-encoding tests in GoClientSpec.
- Do not rename the response DTO to `ApiResponse` (it collides with the spec model through the dot-import). A multipart file, a raw binary request body are `*BodySource`, and a binary response is `*ByteStream`; none is `[]byte`. Catch: `go build`.
- Every struct model decodes through the one partial `models/unmarshal_json.mustache` (D214); never add a per-branch decoder again (the `isUnevaluatedPropertiesFalse` branch once skipped the required-field check). Enum defaults map the var name to the wire value through `enumVars`, never lowercase it. Catch: a fixture with an additionalProperties-only model and a non-lowercase enum value.
- Spec-enforced comment text: grep `src/spec` for `contains("` before rewording or deleting a "cruft" comment (the `preSeed` wording is asserted case-sensitively). gofmt rejects a raw U+FEFF, so write the escape in the test template.
- `devbox run` hijacks `go` and golangci-lint is not installed locally, so Go is checked in Docker through the specs. Redirect guards compare against the previous hop, not `via[0]`.

- **F15 (typed `additionalProperties`, #103).** `AdditionalProperties` is `map[string]V` (`*V` when nullable); `UnmarshalJSONFrom` decodes each extra into `V`, and rejects a `null` unless nullable.

### Round 2 exception conversions (misc033, misc050, misc074, misc100, misc103, misc145, misc178, misc185, serializationparam108, auth005, redirects056)
- **Several schemes in one requirement (misc074).** The shared generator hands every operation `vendorExtensions.op.securityAlternatives` (one entry per requirement object; `schemeIds`, `isAnd`). `api/api.mustache` passes them as `schemeGroups`; `base_api.mustache` builds an `allOfAuthenticator` from the first group of several schemes for which the client holds every credential, and otherwise falls back to the first scheme held, as before. The composite asks each member the way a single authenticator is asked, so a failing token request is its own error.
- **Multipart subtype (misc100, misc178).** `multipartMediaType` keeps `multipart/<token>` as declared and falls back to `multipart/form-data` for anything else; every place that compared with `multipart/form-data` goes through it.
- **API key provider (auth005).** `ApiKeyAuthenticator` has a `KeyProvider` constructor; `QueryParamsOrErrorContext` and `CookieParamsOrErrorContext` let the base API fail the call on a provider error for a key sent in a query parameter or a cookie. A key and a provider are separate constructors, so misc060 stays excepted.
- **Token manager Stop (misc185), copied extras (misc145), nested leaf (serializationparam108), no default headers (redirects056).** See the Behaviour notes of `docs/languages/go.md`. Where: `auth/oauth/oauth2_token_manager.mustache`, `models/model.mustache`, `value_serializer.mustache` (`serializeStyledChecked`), `api_client.mustache`, `default_api_client.mustache`. The credential order is D108: a provider passed in outranks the environment because a provider constructor reads none.
## Compiled examples (#111)

- `examples/quickstart/main.go` (`templates/go/examples/quickstart.mustache`, registered by `BetterGoCodegen` when `generateExamples` is on) is a `package main` whose `run() error` holds the README Usage statements, so it can `return err`; `main` turns the error into `log.Fatal`. The Usage statements live once in `usage_statements.mustache`, included by the README Usage fence, the SKILLS Quick Start fence and the quickstart (`examples003`). The example operation passes `nil` for its options struct and server: it has no required option by construction.
- `GoExamplesSpec` gives every fence its own package `fences` under `.out/fences/<file>_<nn>/` and builds them with one `go build`. A `file` fence is the file body after the package clause; a `statements` fence has its `import` lines hoisted and the rest placed in `func fence() error`, so `return err` is legal in it and an unused variable or import is a compile error, as in any Go code. The harness adds nothing else.
- A fence that calls an operation is a function taking the client and the operation's `signatureArgs` as typed arguments (`addPetOrReport(ctx, client, pet models.Pet, options *opts.AddPetOptions)`); the `models` and `opts` imports are emitted only when the first operation has a model body or an options struct, because Go rejects an unused import. Behaviours `examples001` to `examples006` are in `test/readme_test.mustache`.
- `make examples` runs `go vet ./examples/...` and builds every `package main` under `examples/` into `.out/examples/`; `make docs` excludes `./examples/...` because gomarkdoc documents libraries.
- D190 (#91): `auth/scheme_authenticator.mustache` gives the type a doc comment only when `schemeDeprecated`, with the deprecated-scheme sentence mid-paragraph (a paragraph starting `Deprecated:` is Go's deprecation marker and staticcheck SA1019 would flag the SDK's own references), and the exported const `<ClassName>MetadataURL` when `hasOAuth2MetadataUrl`. Test: `TestBhvAuthscheme700_...` in `scheme_authenticator_test` (first scheme with a metadata URL, `metadataUrlTest`).
- D191 (#92): `auth/oauth/oauth2_device_authorization_authenticator.mustache` (`DeviceAuthorization` struct, sentinel `ErrDeviceTokenNotPolled`) posts the device request through the token manager's unexported `client()` and polls through `exchange`; no sleep seam: the tests run the polling in a `testing/synctest` bubble, whose fake clock both `time.Sleep` and `time.Since` follow. Wrapper arguments: `buildGoSuperArgs`. Test: `oauth2_token_manager_test` (`TestBhvAuthoauthtwodevice700`-`706`).
- D192 (#89): `auth/digest_authenticator.mustache` (sentinels `ErrDigestUsernameEmpty`, `ErrDigestCredentialsControlChar`, `ErrDigestUsernameQuote`; a pointer to locked state so the value receiver `String` stays copy-safe) implements `auth.ChallengeAuthenticator` (in `http_aware_authenticator.mustache`), which `base_api.mustache` asks in `buildAttempt` and after a 401 (buffered and streaming share the loop); the test seam is the module-internal `internal/digestseam` package (`SetCnonce`), because the tests live in the external `test` package. Wrapper arguments: `buildGoSuperArgs`. Tests: `basic_authenticator_test` (`TestBhvAuthdigest700`-`706` except 702, 703) and `base_api_test` (702, 703).

### Streamed multipart bodies (operations900)
Rule: a multipart form body is built by `buildMultipartBodyOrdered` as a `*BodySource` (`composeMultipartBody`, a wrapper of `bodysource.ComposeMultipartBody`; `BodySource` itself lives in `pkg/internal/bodysource` because the options package names it and cannot import the root package): the framing bytes the `multipart.Writer` writes are kept as pieces, and each `*BodySource` file part is opened and read as the body is sent, never copied. Its length is the sum of the pieces when every file part's length is known (`Content-Length`), otherwise chunked; it is replayable exactly when every file part is (`multipartFieldsReplayable` decides the retry, 401 and redirect rules in `invokeCall`). `buildTransportMultipartBody` (a direct transport call with a map) builds the same body. Test: `TestBhvOperations900` in `test/api/pet_api_test.mustache`.

## Open review issues, second pass (2026-12-24)

- **Equality and string forms (#773, #774, #778).** Every model and union has `Equal` through `equalValues` and `String` through `printed` (`models/json_marshal.mustache`). Both work on a copy made by `rewriteLeaves`, which walks models, lists and maps by reflection and reaches the content of a union or a `Nullable` through its unexported `withLeaves`: `printed` replaces every `SecretString` by its placeholder, `equalValues` drops the trailing zeros of every decimal. A new type with unexported content must implement `withLeaves`, or a secret inside it is printed. Tests: `langgo142`, `langgo143`, `models018`.
- **anyOf on the wire (#769, #771).** `marshalMerged` keeps the keys in declaration order, and a union that holds nothing is refused like a oneOf. Tests: `unions009`, `unions010`, `misc047`.
- **A union as a parameter.** `stringify` writes the variant a union holds, before it looks for a `String` method.
- **Direct transport calls (#690).** `DefaultApiClient.SendRequestWithOptions` retries under `MaxRetries` unless `RequestOptions.call` is set, which only `baseApi` does because it retries itself. An authentication request is retried only when its method is idempotent, so discovery is retried and a token POST is sent once. Test: `langgo144`.
- **Timeout text (#738).** A used-up timeout of the call is `Request timed out after N ms` (`callLimit.transportError`); an expired deadline of the caller's own context keeps the transport's text. Test: `transport086`.
- **Header values (#727, #767).** `checkHeaderValues` refuses CR, LF and NUL in every merged header with `ErrInvalidRequest`. A cleared `UserAgent` is sent to net/http as an empty value, the only way to stop `Go-http-client`. Tests: `headers031`, `misc043`.
- **Numbers (#694, #802).** `formatFloat` writes the text encoding/json writes (an exponent only below 1e-6 and from 1e21), and `refuseNonFinite` refuses NaN and infinities in every parameter and form field. The constraint validator compares integers and decimals exactly (`exact` in `constraintCheck`, a `big.Rat`). Tests: `langgo145`, `serialization036`, `models707`.
- **401 renewal (#821).** A cancelled call is reported as cancelled even when a 401 came first. Test: `langgo147`.
- **Device flow (#754, #755).** `PollForTokenContext` and `RequestDeviceAuthorizationContext` take a context; a negative or malformed lifetime is zero and such an interval is 5 (D403). An expired token with no refresh token fails locally with `*OAuth2TokenException` (#749). Tests: `langgo161`, `langgo150`, `langgo151`.
- **Surface.** `Version`, `SseStream.LastEventID`, `ResponseHeaders.Without` and `IsEmpty`, `Page.String` (`Page(items: N, statusCode: S)`). Tests: `langgo149`, `langgo152`, `langgo153`, `langgo155`.
- **CA certificate (#763).** `NewDefaultApiClient` returns no error, so `Build()` is the only place that can refuse a bad file.
