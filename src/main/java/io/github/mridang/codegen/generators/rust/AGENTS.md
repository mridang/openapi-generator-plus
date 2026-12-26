# Rust SDK generator

`BetterRustCodegen` (generator name `rust-plus`) generates an async Rust crate: one module per API tag, one struct or enum per model, an `ApiClient` trait with a `DefaultApiClient`, authenticators, typed errors, and an in-crate and `tests/` suite. The HTTP stack is `reqwest` 0.13 with `rustls` (http2, multipart, stream, charset; aws-lc-rs provider, platform roots) on `tokio`; JSON is `serde` and `serde_json`; dates are `chrono`; response bodies are decoded by hand with `flate2`, `brotli` and `zstd`; the crate has an optional `opentelemetry` feature. Generated tests run with `cargo nextest` (JUnit XML through the `ci` profile), with `testcontainers` for the Squid and Chasm fixtures. The floor is edition 2021 with `rust-version = "1.89"` (also `clippy.toml` `msrv`), the Docker toolchain is `rust:1.96`, and formatting is stock `cargo fmt`.

## Read first

- Shared cross-language contract and decisions: `../AGENTS.md` (`src/main/java/io/github/mridang/codegen/generators/AGENTS.md`)
- Repository root: `/AGENTS.md` (workflow, commands, guardrails)
- Codegen class: `BetterRustCodegen.java` (this folder)
- Templates: `src/main/resources/templates/rust/`
- Specs: `src/spec/java/io/github/mridang/codegen/spec/rust/` (`RustSpec`, `RustBuildSpec`, `RustClientSpec`, `RustExamplesSpec`, `RustFormattingSpec`, `RustLintingSpec`, `RustReservedWordsSpec`)
- Golden: `src/spec/resources/generated/rust/`

## Layout

| Path | What lives there | Edit this to change |
|---|---|---|
| `BetterRustCodegen.java` | type mappings, operation naming, scheme-authenticator rendering, options structs, `mod.rs` emission, formatter image | an operation type mapping, the file list |
| `RustModelDescriptor.java` | the model decisions | a model type, an identifier rule, a model default, boxing |
| `templates/rust/errors/*.mustache` | `ApiException` and the status-specific errors, `ConfigurationException`, `OAuth2*Error`, `SerializationException`, `Network*Error` | error classes and their `Display` text |
| `templates/rust/auth/` and `auth/oauth/` | `Authenticator` trait, API key, basic, bearer, per-scheme wrappers, OAuth2 token manager and flows, OpenID Connect | authentication |
| `byte_stream.mustache`, `api_stream_response.mustache`, `errors/stream_error.mustache`, `test/raw_server.mustache` | `ByteStream` (the binary response carrier), `ApiStreamResponse` (the transport result with an unread body), `StreamException`, and the in-process raw-socket server the streaming tests use | streaming types |
| `default_api_client.mustache`, `transport_options.mustache` | reqwest client build, redirects, timeout budget, proxy, TLS, decompression, close | transport options and their validation |
| `base_api.mustache`, `api/api.mustache`, `api/options.mustache` | request assembly, response decoding, per-operation methods and option structs | an operation signature or request/response handling |
| `object_serializer.mustache`, `value_serializer.mustache`, `form_url_encode`, `models/` | JSON and parameter encoding, serde adapters, models, base64 | models and wire encoding |
| `decode_path.mustache` | the serde deserializer that records where a value failed to decode (D452) | the path in a decode error |
| `configuration.mustache`, `client.mustache`, `servers.mustache`, `server_configuration.mustache` | `Configuration` and builder, `Client` facade, server tables | client construction |
| `readme.mustache`, `skills.mustache`, `cargo_toml.mustache`, `makefile.mustache`, `clippy_toml`, `deny_toml`, `nextest_toml`, `rustfmt_toml` | README, SKILLS.md, manifest and lint config (the one home for lint exclusions) | README sections, dependencies, lints |
| `templates/rust/test/` and `test/api/` | generated tests (integration under `tests/`; unit tests are also in-crate `#[cfg(test)]` in the serializers) | generated tests |

## Model descriptor

`RustModelDescriptor` holds every model decision as data: names, reserved words, type text, `Option` and `Box` cells, defaults, unions, enums, `Hash` and `Default` derives. The templates under `templates/rust/models/` (and `model_enum.mustache`, `model_field_serde.mustache`, `integer_enum.mustache`, `raw_enum.mustache`) read `vendorExtensions.decided`. They read names, documentation text, the deprecation mark of a whole model and property order from the codegen model. Do not decide anything about a model in `BetterRustCodegen`.

The class keeps these facts, each for a reason outside the model generator:

- `renamePreludeModels` in `fromOperation`: a return type or error body still carries the raw schema name, so it is pointed at the renamed model.
- The `bareIdentifier` hook: a function name built from a raw identifier (`r#type`) drops the `r#` (`with_type`). Templates print `fieldBareName`.
- Operation and parameter names are decided by `CodeNames` from the descriptor's `operationCasing`, `parameterCasing` and `injectedArguments`.

Type text, reserved words and casing come from `RustModelDescriptor`, for operations too.

## Differences from before the shared generator

Each is an intended difference:

- A `oneOf` with a discriminator and no mapping is matched by the shape of its variants. It was an enum with no variant, so it did not decode at all. Bug fixed.
- A schema that only refers to a union (`AliasOfUnion`) is that union, not a struct with one `text` field. This changes the public API. Bug fixed.
- More models derive `Eq` and `Hash`: a union whose variants can all be hashed, and a model with enum, union, decimal, date, duration, IP address or tuple fields.
- A boolean enum variant is written `True`, not `r#True`, and `Try` is not written `r#Try`. The compiler reads each pair as the same identifier.
- A constant discriminator value is written as its enum member (`ConstChildAObjectEnum::ThreadItem.to_string()`), not as a string literal.
- Each inline enum has a `Display` implementation, which includes the item enum of a list.
- Order only: inline enums come before the default functions of the struct. A struct literal lists the fields in declared order, so an inherited discriminator comes first.
- The documentation comment of a defaulted field that refers to an enum component names "the declared default variant".

## Idioms (deliberate differences from the other eleven)

| Topic | What rust does | Why |
|---|---|---|
| Errors | no exceptions: operations return `Result<_, crate::Error>`, a `#[non_exhaustive]` enum with one boxed variant per error kind and `Other` (D136); caller mistakes are `ConfigurationException` (`Error::Configuration`), the not-yet-exchanged code is `OAuth2AuthorizationCodeException::CodeNotExchanged`; the parent error is reached by a composition accessor | no exceptions and no implementation inheritance |
| Auth header accessor | `auth_headers()` is infallible, `try_auth_headers()` is the `Result` variant, `as_http_aware_mut` is the downcast hook, `NO_AUTH` is pointer identity | `async fn` in a trait, no RTTI on trait objects; see D12 |
| Overloads and defaults | `*_with_content_type` request-content-type variants, `get_access_token_with_refresh_url`, `with_client_auth_method`, `send_request_with_options` | no default arguments or overloads |
| Unions | oneOf is an enum with payloads; anyOf is a struct of typed `Option` slots; no `actual_instance` wrapper | sum types are the only tagged union |
| Default config | `Default` trait on `Configuration` and builders | Rust `Default` idiom |
| Ownership | `ApiResult::into_data(self)` moves the payload out | by-value counterpart exists only with ownership |
| Support types | newtypes `JsonValue`, `DateTime`, `Base64Serde`, `ProtoDuration` | orphan rule and serde: no serde_json type leaks into a public signature |
| Model names | `Result`, `Option`, `Vec`, `Box`, `Some`, `None`, `Ok`, `Err` get the `Model` prefix (D45) | `use super::*` in `models/*.rs` would shadow the prelude |
| Recursive models | recursive properties become `Box<T>` (`ModelDecisions`), a cycle through a discriminated allOf base included | infinite-size struct (E0072) |
| Identifiers | real keywords become `r#name`; `crate`, `self`, `super`, `Self` keep a leading underscore | raw identifiers are rejected for those four |
| Numbers | a bare `type: number` is `f64`, documented lossy (D83); `format: decimal` is `rust_decimal::Decimal`, exact (D135); integer enum members are `Number<n>` (`NumberMinus1`) | native binary float; the standard library has no decimal |
| Cancellation | drop the future, or a tokio-util `CancellationToken` on `RequestOptions` / `TransportOptionsBuilder` (D202); `timeout` bounds a call | native async cancellation plus the ecosystem token; see S7 below |
| Call hook | `CallHook`/`CallObserver` traits over `Arc<dyn CallHook>`; `ConfigurationBuilder::call_hook` and the consuming `Client::with_call_hook` (no client builder exists); `start` returns `Option<Box<dyn CallObserver>>`; a panic in `start` unwinds to the caller, a panic in `finish` is swallowed; `CallObserver::retry(&mut self, &RetryInfo)` is a provided method that does nothing (D451); a dropped future finishes the observer with `CallCancelled` from `Drop` | no exceptions to throw and no cancellation signal: panics and `Drop` are the native equivalents; the hook state is `CallScope` in `call_hook.mustache` |
| OpenTelemetry adapter | `OpenTelemetryCallHook::new()` / `with_providers(&tracer_provider, &meter_provider)` in `open_telemetry_call_hook.mustache`, compiled only with the `opentelemetry` feature; writes the trace headers through the propagator given to `with_propagator`, else the global one the application installed (#779, D1030), and `traceparent`/`tracestate` itself only when none is installed (the no-op default); the tests that read or set the global propagator hold `trace_context_util::PROPAGATOR_LOCK`; tests are in-crate and run with `--all-features` | the core names no OpenTelemetry type; the dependency stays optional (API only, pinned 0.32) |
| Unique sets | `HashSet` when the item derives `Hash` and `Eq` (D271), written sorted by a serde adapter (D69); otherwise a `Vec` | hash order is random; a non-hashable item cannot be a set member |
| Optional description | `ServerConfiguration`/`ServerVariable` description is an empty `String` when absent | empty-string sentinel shared with go, swift and dart; metadata only, never on the wire |

## Settled decisions (do not re-open in review)

Each cross-language decision is stated once in the shared file; here only how rust realises it. Where the Rule line says "intended" the rule is the canonical behaviour for rust and the templates were not confirmed to implement it when this file was written; check the template before relying on it. Decisions on which rust needs no rust-specific rule are listed at the end of this section.

### Strict containers (S1, 2026-11-16)
Rule (intended): a container-of-primitives response (`HashMap<String, i32>`, `Vec<Vec<i32>>`) is checked element by element like a single primitive, so a fractional, quoted or out-of-range leaf is a `SerializationException`.
Why: the container path bypassed the primitive check in seven languages; all twelve now behave alike.
Where: `object_serializer.mustache`, `base_api.mustache`.
Test: the `ObjectSerializer` tests in `test/object_serializer_test.mustache` and the `getInventory`/`getMatrix` rows in the pet/store API tests.

### Content parameters use the SDK serializer (S2, D50, D80)
Rule: a `content: application/json` parameter in query, header, path or cookie is encoded by `object_serializer::serialize(..)?`, mapped to the operation's boxed `SerializationException`, in both the required and the optional arm.
Why: `serde_json::to_string(..).unwrap_or_default()` swallowed failures and produced bytes different from the other eleven SDKs.
Where: `api/api.mustache`, `object_serializer.mustache`.
Test: `searchStore.q` rows in `test/api/store_api_test.mustache`.

### Schema constraints are not enforced (S3, D55)
Rule: the client does not enforce `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`, `multipleOf`, `minItems`, `maxItems`; rust has no native enforcement, so the server owns validation, and the README section says so.
Why: only python gets it natively and cheaply through pydantic; hand-written enforcement would differ per language.
Where: `readme.mustache` (the "Schema constraints" section holds the constraint notes).
Test: none: asserting absence is not worth a test; the README text is the contract.
Opt-in validation (D189, #83): `ConfigurationBuilder::validate_constraints(bool)` turns on the request body check. The validator is the crate-private `constraint_validator.mustache` (`src/constraint_validator.rs`): a `Validated` impl per model in `constraintModels` (plus `Option`, `Box`, `Vec` impls for held models and lists), a `Constrained` trait that reads a property's text, number or size, and `validate_request_body(&dyn Any)` that downcasts the body to each model, `Vec` or `Option` of it. Rust serializes the body in each operation's `_invoke` (`api/api.mustache`), so the choke point is `BaseApi::validate_request_body`, called there right before `object_serializer::serialize`, before `invoke_api` and its call hook. The error is the new `ConfigurationException::InvalidRequestBody(String)`, displayed verbatim. The `regex` crate cannot compile `Pet.nickname`'s look-ahead, so it is skipped. Tests: `test_bhv_models_706`-`709` in `test/base_api_test.mustache`.

### allOf with a discriminator (S4)
Rule: the base is a discriminated enum with one variant per mapped subtype (the `oneOf` path, fed by `makeClassicBaseUnion` in `BetterRustCodegen`); its hand-written `Deserialize` dispatches on the discriminator, decodes into the mapped subtype, and rejects a missing or unknown value by naming it; each subtype struct keeps all fields (no serde `flatten`) and its constructor sets the discriminator to the mapping value, so it serializes that value. A model reused in two unions is never re-parented.
Why: structs cannot subclass; flattening plus dispatch keeps the wire identical. The same enum serves oneOf with a discriminator and classic allOf; `BetterRustCodegen.removesDiscriminatorPropertyFromChildren` (false) and `setsDiscriminatorDefaultOnChildren` carry the discriminator rules.
Where: `models/model.mustache`, `BetterRustCodegen.java`.
Test: `test/composed_schema_test.mustache` (oneOf cases and `test_bhv_unions_301` to `304`, `test_bhv_serializationobject_301`); fixture `Vehicle` and `Shape` in the petstore spec.

### Required and nullable (S5, D66)
Rule: a required nullable property must be present on decode (absent is an error), an explicit `null` is kept, and encode always writes the key (`null` when unset). A required non-nullable field hard-fails on `null`.
Why: the canonical behaviour is shared by all twelve; the `required_nullable` deserializer distinguishes absent from `null`.
Where: `models/model.mustache` (`requiredNullablePlain`), `object_serializer.mustache` (`required_nullable`).
Test: `test_required_nullable_null_is_kept`, `test_required_nullable_missing_key_rejected` and `test_required_nullable_writes_null_key` in `object_serializer.mustache`; `test/composed_schema_test.mustache` nullable `label` case.

Query side (D98): a required nullable query parameter is an `Option<T>` field that `new(...)` still requires; `None` pushes `(name, String::new(), false)`.

### uniqueItems arrays are written sorted (S6)
Rule: a set of strings is written in code point order and a set of numbers in numeric order, whatever order the members were added in; the README says so and promises nothing for other members.
Why: equal sets must give equal bytes in all twelve; the rule and its history are in S6 of the shared file.
Where: `sorted_set` in `object_serializer.mustache`, `readme.mustache`.
Test: catalogue ids `misc111` and `serializationobject015`.

### Cancellation is dropping the future (S7)
Rule: rust adds no cancellation parameter and no client signal: a caller cancels by dropping the future or wrapping it in `tokio::time::timeout`/`select!`, and `TransportOptions.timeout` bounds a call. Cancellation is never reported as `NetworkTimeoutException`. Superseded in part by D202: a tokio-util `CancellationToken` (re-exported as `CancellationToken`) on `TransportOptionsBuilder::cancellation_token` (client) or `RequestOptions::cancellation_token` (one transport request) cancels the request in flight through `default_api_client::cancellable`, which fails with `CancelledException` ("The call was cancelled"); a token already cancelled sends nothing. `wire_body` watches the same tokens on every chunk read, so a streamed body is covered for its whole life and the next read after a cancel fails with `CancelledException` (streaming800). Dropping the future still cancels a call.
Why: this is the native mechanism, and a wrapper handle would be less natural than the one every async Rust caller already uses. The README section "Cancellation" says so.
Where: `readme.mustache`, `default_api_client.mustache`.
Test: `test_cancelled_code_exchange_keeps_the_delegate` in `test/openid_connect_authenticator_test.mustache`.

### Parameter order (S8, owner confirmation pending)
Rule (intended): required parameters, then server, then the optional-parameters struct; rust has no per-call cancellation handle. Adding security never moves an argument.
Why: callers must not break when a spec gains security on an operation.
Where: `api/api.mustache`, `api/options.mustache`.
Test: server-override rows in `test/api/pet_api_test.mustache`.

### Injected transport (S9)
Rule: the client accepts a `reqwest::Client` (`TransportOptionsBuilder::http_client`, `Client::with_http_client`, `DefaultApiClient::with_client`; D1000), keeps the SDK defaults, never closes a caller-supplied client, and fails fast with `ConfigurationException::InvalidArgument` on a conflicting proxy, CA or `verify_ssl(false)`. Landed. Open: a supplied client that follows redirects itself bypasses the SDK redirect guard (F1047; reqwest offers no way to read the policy back, so the README tells callers to use `Policy::none()`).
Why: OpenAI, Stainless, Speakeasy, Fern, Azure and Stripe SDKs all accept the standard client. F405 is open.
Where: `default_api_client.mustache`, `transport_options.mustache`, `client.mustache`.
Test: none yet.
Landed with F824: the facade has `close()` and `is_closed()` (delegating to `ApiClient::close`/`is_closed`); a closed client fails requests with `ConfigurationException::InvalidState("ApiClient is closed")` and a supplied `reqwest::Client` is never shut down (`test/client_test.mustache`).
Also landed: `TooManyRequestsException` (429) wired like `ConflictException`; redirect method rewriting follows RFC 9110 15.4 (`redirect_next_method`); content cookies are `urlencoding::encode`d JSON, already the D52 unreserved set.

### Dependencies (S10)
Rule: a small pure crate or a version bump is acceptable when it standardises behaviour; never a crate that needs a native binary. `brotli`, `flate2`, `zstd` (static), `encoding_rs`, `urlencoding`, `regex`, `base64`, `sha2` (PKCE S256) are accepted; reqwest uses its `rustls` feature, not OpenSSL. Its aws-lc-rs provider builds through `aws-lc-sys`, which needs `cmake`, so the rust runtime image installs it (`RustSpec`); 0.13 has no ring-based rustls feature.
Why: a native-binary dependency makes the client harder to install and test.
Where: `cargo_toml.mustache`, `deny_toml.mustache`.
Test: `cargo deny check` (`make audit`), `RustBuildSpec`.

### Scope order, UUID case, ASCII blank keys, error cause (S14, D04, D19, D67)
Rule: OAuth scopes keep the spec's declared order (`formatRustScopes`, `scope=pets%3Aread+pets%3Awrite`); `Uuid` writes lowercase hyphenated; an API key or bearer token is blank only when empty or ASCII whitespace (space, `\t`, `\n`, `\r`, `\f`, `\v`) using `trim_matches` with that set, not `trim()`, and a leading `Bearer ` is stripped first (intended); every status-specific error accepts an optional cause through `with_source` (the `ApiException` constructor takes only status, message, headers and body, and the cause is attached afterwards).
Why: `str::trim` strips Unicode whitespace the other eleven keep.
Where: `BetterRustCodegen.formatRustScopes`, `auth/bearer_authenticator.mustache`, `auth/api_key_authenticator.mustache`, `errors/api_error.mustache`.
Test: `test/oauth2_client_credentials_authenticator_test.mustache`, `test/bearer_authenticator_test.mustache`, `test/api_error_test.mustache`.

### Secrets are redacted in string forms (S15)
Rule: the `Debug` forms of `Configuration` and `TransportOptions` mask the proxy password and any default header named `Authorization`, `Proxy-Authorization`, `Cookie`, or containing key, token or secret, as `***` (`redact_headers`).
Why: a logged client must not leak credentials.
Where: `configuration.mustache`, `transport_options.mustache`.
Test: `test/configuration_test.mustache`, `test/transport_options_test.mustache`.

### Timeouts, redirects, validation timing (S16, D76, D77, D79, D72, D73)
Rule: one end-to-end timeout budget (a `std::time::Instant` deadline; `remaining_budget` per hop, a zero remainder is `NetworkTimeoutException`); a caller-supplied stream or file handle is never closed; proxy URL validation happens in `build()`, not in the builder setter; `caCertPath` is validated even when `verify_ssl` is false and pins the trust store. The budget is landed. Landed (batch 6): `timeout` must be a positive number of milliseconds or `None`; zero and negative values fail `build()` with `ConfigurationException::InvalidTimeout`, displayed as `Invalid timeout: must be a positive number of milliseconds (got N)` (D77). Landed (batch 7): proxy and CA errors store the full canonical message and display it verbatim (D79): `Invalid proxy URL: <url>`, `Invalid proxy URL (must use http or https scheme): <url>`, `Invalid proxy URL (missing host): <url>` with the userinfo shown as `***@`, and `failed to read|parse CA certificate from "<path>": <cause or no PEM blocks found>`.
Why: the budget used to apply per hop; redirects could multiply it.
Where: `default_api_client.mustache`, `transport_options.mustache`, `errors/configuration_error.mustache`.
Test: `test/default_api_client_test.mustache`, `test/default_api_client_unit_test.mustache`, `test/transport_options_test.mustache`.

### Response size cap (D138)
Rule: `TransportOptionsBuilder::max_response_bytes(Option<u64>)` (`None`, the default, is no limit; `Some(0)` fails `build()` with `ConfigurationException::InvalidMaxResponseBytes(0)`, displayed `Invalid maxResponseBytes: must be a positive number of bytes (got 0)`; a negative value cannot be written). `DefaultApiClient` fails a buffered response whose `content_length()` passes it, otherwise reads the body chunk by chunk and stops as soon as it passes the limit; `decompress_body` reads the decoder through `Read::take(limit + 1)`, so a small body that inflates hugely is never inflated in full. Returning drops the response and aborts the connection. The error is `ResponseTooLargeException` (wraps an `ApiException` with the status and lower-cased headers, empty body, `limit()`, `is_retryable()` false), the variant `Error::ResponseTooLarge`, covered by `api_error()`, the `From` impls and `attach_request`; it is not a `NetworkException`, so it is never retried. Streams are not capped. `ApiErrorKind` has no variant for it (a 200 maps to `Other`).
Where: `transport_options.mustache`, `default_api_client.mustache`, `errors/response_too_large_error.mustache`, `errors/root_error.mustache`, `errors/configuration_error.mustache`.
Test: `test_bhv_options_069_*` in `test/transport_options_test.mustache`, `test_bhv_transport_095_*`/`096_*` in `test/default_api_client_unit_test.mustache`.

### OIDC rediscovery keeps the session (D01)
Rule: `OAuth2TokenManager` owns tokens and the exchanged flag (an `AtomicBool` read with `is_exchanged`); the auth-code authenticator holds an `Arc<OAuth2TokenManager>` and gains `pub(crate) with_token_manager`; the OIDC authenticator owns its manager from construction and builds every delegate around it, so a token can be restored before the first discovery (D952), and discovery is serialised (single-flight).
Why: replacing the delegate reset the session, so every call after the discovery max-age failed with "Must call exchange_code()". 11 of 12 SDKs had the bug; elixir was already correct.
Where: `auth/oauth/openid_connect_authenticator.mustache`, `oauth2_auth_code_authenticator.mustache`, `oauth2_token_manager.mustache`.
Test: `test/openid_connect_authenticator_test.mustache`.

### Refresh grant carries client authentication (D02)
Rule: `get_access_token_with_refresh_url(token_url, Option refresh_url, params, headers)` posts the refresh to `refresh_url` with `client_id`/`client_secret` from the params and the same extra headers; `get_access_token_with_headers` delegates to it.
Why: RFC 6749 sec 6 and 3.2.1; rust has no default arguments, hence the separate method.
Where: `auth/oauth/oauth2_token_manager.mustache`, `oauth2_password_authenticator.mustache`, `oauth2_auth_code_authenticator.mustache`.
Test: `test_refresh_grant_goes_to_the_refresh_url` in `test/oauth2_auth_code_authenticator_test.mustache`.

### exchange_code replaces the session (D03)
Rule: `OAuth2TokenManager::exchange` locks, saves and clears the session, posts the params verbatim, keeps only what the response carried, marks the session exchanged, and restores the old session on failure; `exchange_code` calls only it.
Why: the exchange used to go through the token cache and refresh path.
Where: `oauth2_token_manager.mustache`, `oauth2_auth_code_authenticator.mustache`.
Test: `test/oauth2_token_manager_test.mustache`.

### OAuth wording, grammar and request order (D05, D07, D08, D09, D10)
Rule: OIDC always requests `openid`; token and discovery errors use the shared wording ("Token response is not valid JSON", "... is not a JSON object", "Token response missing or empty access_token field", no parser detail); `expires_in` and `max-age` use one digits-plus-fraction grammar with a one-year ceiling and a saturating `max-age` parse; precondition texts are "Authorization code must not be empty" and "Must call exchange_code() before making API requests" (both landed in batch 6, pinned in `test/oauth2_auth_code_authenticator_test.mustache`). The token body and authorize URL are emitted in the fixed order grant_type, code, refresh_token, username, password, client_id, client_secret, redirect_uri, scope, then the rest sorted (`ordered_params`), which is landed; the remaining wording and grammar items are intended.
Why: `HashMap` order and per-language wording made bytes and messages differ.
Where: `auth/oauth/*.mustache`, `errors/oauth2_token_error.mustache`, `errors/oauth2_authorization_code_error.mustache`.
Test: the `test/oauth2_*_test.mustache` and `test/openid_connect_authenticator_test.mustache` files.

### Implicit flow, empty state, sync auth accessor (D06, D11, D12)
Rule: an empty implicit access token counts as unset; an empty `state` is absent in authorize URLs; the infallible `auth_headers()` returns an empty map on failure and is documented as forced, while `try_auth_headers()` is the loud path and is the one the transport calls.
Why: trait objects with an infallible accessor cannot throw; F290 stays open for the other SDKs.
Where: `auth/oauth/oauth2_implicit_authenticator.mustache`, `base_api.mustache`, `authenticator.mustache`.
Test: `test/oauth2_implicit_authenticator_test.mustache`.

### Unusable responses carry the real headers (D13)
Rule: the three redirect-refusal `ApiException::new` calls pass `Some(collect_headers(response.headers()))` and the decompress failure keeps `Some(resp_headers)` (landed in batch 7). Test: `test_collect_headers_lowercases_names_and_joins_repeated_lines` and `test_redirect_refusal_messages_are_canonical_and_credential_free` (in-crate, `default_api_client.mustache`).
Why: a response that arrived is not a "no response" error.
Where: `default_api_client.mustache`.
Test: `test/default_api_client_test.mustache`.

### Error text matrix (D14, D15, D16, D17, D20, D28, D29, D79)
Rule: landed in batch 6: the redirect refusals read "Refusing to follow redirect to non-HTTP(S) URL: <next>", "Refusing to replay request body across HTTPS->HTTP redirect: <cur> -> <next>" and "Too many redirects (exceeded {})" (D16; the URLs are printed without query or fragment); the "Response headers:" line is compact JSON with sorted keys (D17, a `BTreeMap` in `render_error`); use-after-close is `ConfigurationException::InvalidState("ApiClient has been closed and can no longer send requests")` (D29). Still intended: exact-string tests for `OAuth2ServerException`; serializer messages start with "Failed to ..."; list values render `[a, b, c]` not `{:?}`; `ConfigurationException` `Display` prints the reason verbatim (`InvalidTimeout`, `InvalidProxy` and `InvalidCaCertificate` do since batch 7; the rest keep their prefix); the missing-parameter message names the caller-facing `{{paramName}}` identifier.
Why: one message grammar across all twelve; `HashMap` order is random.
Where: `errors/*.mustache`, `object_serializer.mustache`, `default_api_client.mustache`, `server_configuration.mustache`, `api/api.mustache`.
Test: `test/api_error_test.mustache` (the headers rows are exact; replace the remaining `is_empty` assertion with exact-string rows), `test/default_api_client_unit_test.mustache` (redirect refusals, use-after-close), `test/server_configuration_test.mustache`.

### Header injection checks are case-insensitive (D21)
Rule: `has_header()` compares names with `eq_ignore_ascii_case`; if the caller supplied any case variant of `User-Agent` or `X-Request-ID`, even empty, nothing is injected and the caller's key and value stay as written.
Why: RFC 9110 sec 5.1.
Where: `default_api_client.mustache`.
Test: `test/default_api_client_test.mustache` (echo route).

### Response body decoding (D30, D31, D32, D33)
Rule (landed in batch 7 for the non-JSON branch): a binary return is raw bytes and never JSON-parsed; a `format: byte` return is JSON by default with one strict base64 decoder and every failure a `SerializationException`; a non-JSON success type on a non-binary return gives a `String` its text and anything else a `SerializationException` naming the content type; `.unwrap_or_default()` and `.ok()` are replaced by mapped errors; a `String` return never base64-decodes. `base_api.mustache` still derives binary from `params.return_type == "Vec<u8>"` (`is_binary_return`); the decision asks for an explicit `binary_return` flag.
Why: five different outcomes across the twelve SDKs.
Where: `base_api.mustache`, `api/api.mustache`.
Test: `test/base_api_test.mustache`.

### Form values and multipart order (D39, D53)
Rule: `form_value_to_string` writes an object or nested array as compact JSON, and a field with a JSON `contentType` is turned into its JSON text by the operation (D39); null array elements are skipped. Multipart parts are an ordered `Vec<(String, MultipartValue)>`, not a `HashMap`. A form field whose Encoding Object declares `style`/`explode` (D165) is styled by `value_serializer::styled_form_pairs` (the query rules) and the result is form-encoded as text (`serializationwire_502`). A multipart field whose Encoding Object declares a part Content-Type or fixed part headers (D166) is wrapped in `MultipartValue::Encoded` (built by `MultipartValue::encoded`), whose Content-Type replaces the one `append_multipart_part` would choose and whose headers follow it in order (`serializationwire_503`). A part whose Encoding Object lists several types (D297) or declares a header with no fixed value (D298) takes the caller's choice as an Options field and is wrapped with `MultipartValue::encoded_chosen`; `value_serializer::part_content_type` and `value_serializer::part_headers` check the choice and the header values before anything is sent, and raise `SerializationException` (`serializationwire_504` to `serializationwire_509`).
Why: `other.to_string()` emitted rust-specific repr; `HashMap` made part order nondeterministic.
Where: `base_api.mustache`, `api_client.mustache`, `default_api_client.mustache`, `api/api.mustache`.
Test: `test/base_api_test.mustache`, pet API tests for `setPetPreferences`.

### String literals and doc prose (D40, D41)
Rule: every spec string written into a code literal (defaults, server URLs and variables, OAuth URLs and scopes) goes through one value-preserving escaper (`toRustStringLiteral`; control characters as `\u{..}`; the API key name and the OAuth and OpenID Connect URLs of the scheme wrappers use it since batch 6), and descriptions use triple braces in `api.mustache` and `servers.mustache`; the manifest description goes through `lambda.jsonString`.
Why: stripping or double-escaping changed values.
Where: `RustModelDescriptor`, `formatRustScopes`, `servers.mustache`, `api/api.mustache`, `cargo_toml.mustache`.
Test: the golden, the escape rows in the shared specs and `BetterRustCodegenTest`.

### Per-operation server types (D42)
Rule: a server variable gets one type per operation; a name occurring in two or more variants of the operation becomes `<VariantName><Var>`, a variable used once keeps its plain name (`enrichOperationServers`, computed once).
Why: duplicate enum names failed to compile.
Where: `BetterRustCodegen.java`, `api/api.mustache`.
Test: `getMultiServerPetInfo` rows in `test/api/pet_api_test.mustache`.

### Identifier fallbacks and reserved words (D43, D44, D45)
Rule: a digit-leading or empty sanitised name gets a deterministic letter `n` before casing and never takes the reserved-word escape; `r#` is used only for real keywords, and `crate`, `self`, `super`, `Self` use an underscore; model names colliding with the prelude set get the `Model` prefix (landed for `Result` as `ModelResult`).
Why: the escape prefix made digit names illegal.
Where: `RustModelDescriptor` (`escape`, `escapeFallback`, `shadowedBuiltin`), `BetterRustCodegen.RUST_PRELUDE_TYPES`.
Test: `RustReservedWordsSpec`.

### String enum literals (D46)
Rule: enum string values are escaped in order: backslash doubling; CR, LF, TAB; then the language's enum escape table; the quote character is escaped, never stripped. The value sits inside `#[serde(rename = ...)]`, so the same escapes apply.
Why: dropping a quote changed the wire value.
Where: `ModelDescriptor.stringLiteral`, `BetterRustCodegen.toRustStringLiteral`.
Test: the enum golden and `EdgeCases` rows.

### Object-valued query and header parameters (D47)
Rule: a model or free-form map parameter becomes a wire-keyed map through `serde_json::to_value` (with `preserve_order` or a `Vec<(String,String)>`), then expands per the style/explode row in declaration order, with nested values a `SerializationException` (D139).
Why: the same expansion in all twelve (#109).
Where: `value_serializer.mustache`, `object_serializer.mustache`.
Test: `test/value_serializer_test.mustache`.

### Path parameter dot segments (D48)
Rule: a path segment written as exactly `.` or `..` (`.` and `..` in simple style, `.` in label style, never a matrix value) is rejected before dispatch by `value_serializer::reject_dot_segment` with `ConfigurationException::InvalidArgument("Path parameter '<name>' must not be '.' or '..'")`; the guard is skipped for uuid parameters (which also removed an `is_empty`-on-`Uuid` compile error). An empty required path parameter is an `Err`, never a panic.
Why: dot segments are normalised away by URL parsing and change the route.
Where: `api/api.mustache`, `value_serializer.mustache`.
Test: `test/api/pet_api_test.mustache`.

### allowReserved (D49, D78)
Rule: only the RFC 3986 section 3.4 query set stays literal; `#`, `[` and `]` are percent-encoded. The `'` to `%27` rewrite by the `url` crate (WHATWG special-query set) is a documented FORCED exception, pinned by a transport test; the encoder output (`encode_query_allowing_reserved`) is the contract.
Why: reqwest/url cannot be told to leave `'` alone.
Where: `value_serializer.mustache`, `default_api_client.mustache`.
Test: the full-string unit row and the `getPetTag` row in `test/value_serializer_test.mustache` and `test/api/pet_api_test.mustache`.

### format: byte parameters (D51, D58)
Rule: `Vec<u8>` parameters are base64 (STANDARD engine) in query, header, path, form and cookie, chosen by type: `stringify`, `to_query_value` and `to_header_value` check for `Vec<u8>` by downcasting through `Any`. A `format: byte` map value is a base64 string through `base64_serde::map` and `map_option`. Decode is strict RFC 4648 with padding.
Why: serde would otherwise emit a number array.
Where: `object_serializer.mustache`, `models/base64_serde.mustache`.
Test: `test/value_serializer_test.mustache`, `test/object_serializer_test.mustache`.

### Required parameters and read-only/write-only (D56)
Rule: `readOnly` and `writeOnly` have no wire effect in rust; `model.mustache` adds a "Read-only" or "Write-only" doc remark only. An empty required string parameter is rejected before dispatch in path, query, header, form and cookie, except `allowEmptyValue: true` query parameters (`queryStyledAllowEmpty`).
Why: rust was already wire-neutral.
Where: `models/model.mustache`, `api/api.mustache`.
Test: `Account.id`/`password` in the golden; `test/api/pet_api_test.mustache`.

### Defaults (D59, D60, D61)
Rule: floating-point defaults always carry a decimal point (`Some(2.0)`, landed); a required property with a default (including the synthetic discriminator) gets `#[serde(default = "default_<field>")]`, and a default on a `$ref` enum becomes the typed member (`Some(Availability::OnHold)`) consistent with the hand-written `Default` (both intended).
Why: `Some(2)` on an `f64` is E0308.
Where: `RustModelDescriptor` (`literal`, `decimalPoint`, `defaultForm`), `models/model.mustache`.
Test: the default-value assertions in the golden and `test/composed_schema_test.mustache`.

### format: uri and format: time (D62, D81)
Rule: `format: uri` sets `vendorExtensions.isUri` and decodes through `object_serializer::absolute_uri` (any scheme, relative references, whitespace and empty rejected). `format: time` is written by `object_serializer::format_time`: `HH:mm:ss`, plus `.SSS` (truncated) only when milliseconds are non-zero, in params and bodies.
Why: one wire rule in all twelve.
Where: `object_serializer.mustache`, `BetterRustCodegen.java`, `models/model.mustache`.
Test: `test_uri_property_accepts_any_absolute_uri_and_rejects_relative_references` and the `format_time` tests in `object_serializer.mustache`.

### additionalProperties collisions (D63)
Rule: `additional_properties` uses `#[serde(flatten, serialize_with = "serialize_additional_properties")]`, a per-model function that lists the declared wire names and calls `object_serializer::serialize_extras`, which drops colliding keys; the declared value wins.
Why: flatten alone writes the key twice.
Where: `models/model.mustache`, `object_serializer.mustache`.
Test: `Metadata` rows in `test/metadata_test.mustache`.

### Models cannot be sent incomplete (D68)
Rule (intended): no `Default` (derived or hand-written) for a model with required variables lacking defaults; `new(...)` is the constructor.
Why: java, node and rust let callers build a model missing required properties; see the open owner question in the shared file (D68).
Where: `models/model.mustache` (`hasDefaultedOptionalVars`).
Test: `test/composed_schema_test.mustache`, `test/metadata_test.mustache`.

### No ambient proxy (D74)
Rule: `build_http_client` starts from `ClientBuilder::new().no_proxy()`; only `TransportOptions.proxy` adds a proxy, so `HTTP(S)_PROXY` and `NO_PROXY` are ignored.
Why: reqwest reads the environment by default; the other SDKs ignore ambient settings.
Where: `default_api_client.mustache`.
Test: the `NO_PROXY` rows in `test/default_api_client_unit_test.mustache`.

### Brotli is advertised and decoded
Rule: `Accept-Encoding` is `gzip, deflate, br, zstd` and `decompress_body` has a `"br"` arm (`brotli::Decompressor`); an unsupported or chained `Content-Encoding` raises an `ApiException` with the status, and an empty body passes through for any coding. A decoder registered with `TransportOptions::builder().content_decoder(name, decoder)` (D205) is looked up first, by lower-case name, on a buffered call only (`&[u8]` in, `Vec<u8>` out), and its name is appended to the `Accept-Encoding` of a buffered call; a streamed call advertises only the built-in codecs. Response headers drop `Content-Encoding` and `Content-Length` when the body was decoded.
Why: rust was the only codec-capable SDK not advertising `br`; passing encoded bytes through is a silent failure.
Where: `default_api_client.mustache`, `cargo_toml.mustache`.
Test: `test/default_api_client_unit_test.mustache`. CI validates this (amd64).

### Request content type selector rejects unknown values
Rule: the `*_with_content_type` variants reject an unrecognised content type with `ConfigurationException::InvalidArgument`; `None` selects the first declared type.
Why: a typo must not ride the wire as an undeclared Content-Type.
Where: `api/api.mustache`.
Test: `test/api/pet_api_test.mustache` (`uploadPetDocument`, `setPetAvatar`).

### Per-scheme API-key wrappers import ApiKeyLocation
Rule: `renderSchemeAuthenticator` emits `use super::ApiKeyLocation;` only when the base is `ApiKeyAuthenticator` (`needsApiKeyLocation`); bearer, basic and OAuth wrappers must not import it.
Why: an unused import fails `-D warnings`; it was invisible locally because rust only compiles on CI.
Where: `BetterRustCodegen.renderSchemeAuthenticator`.
Test: `RustLintingSpec`, `RustBuildSpec`.

### The no-auth comment, deprecation markers, empty body message
Rule: the "explicitly unauthenticated" comment is emitted only when `vendorExtensions.op.securityNone`; every public variant of a deprecated operation carries `#[deprecated(note = "This operation is deprecated.")]` after its whole doc block, and a deprecated option parameter carries `This parameter is deprecated.` on its field and its setter (#625); an empty body error reads `Expected a response body for <op> but received none`.
Why: the comment contradicted inherited-auth operations; the wording is uniform in all twelve.
Where: `api/api.mustache`, `base_api.mustache`.
Test: the golden; `test/api/pet_api_test.mustache`.

### README floor and lint exclusions
Rule: the README "Requirements" version states `Cargo.toml rust-version` (1.89); lint exclusions live only in `[lints]` of `cargo_toml.mustache`, each with its reason, and no generated file carries `#![allow]` or `#[allow]`.
Why: an understated README advertises a version the build rejects; exclusions in one place are auditable.
Where: `readme.mustache`, `cargo_toml.mustache`, `clippy_toml.mustache`.
Test: `RustLintingSpec`.

### Decisions where rust already conforms
Rule: no rust-specific rule beyond the shared one for D18 (BOM stripped in the shared JSON helper), D22 (`User-Agent` token is the crate name), D23 and D24 (`derive(Debug)`, `PartialEq`), D25, D26 (no default arguments: the optional body is `Option`), D27 (`ApiResult` headers copy), D33 and D34 (text/plain on a `String` return), D35 to D38 and D89 and D90 (multipart), D52, D54, D57, D64, D65, D71, D75, D82, D84 to D86, D88 (`proto_duration` handles over-292-year durations; go is the forced one), D91 (`encoding_rs` full registry), D92, D94.
Why: confirmed already canonical.
Where: see the named templates in Layout.

### Mock seam (mocking001 to 009, issue #122 and the Invoker line of #131)
Rule: every API group has an interface and the client has one where the language can state it, additive next to the existing classes, using only SDK and standard-library types. `<Group>ApiTrait` in the group file and `ClientTrait` in `client.rs`, re-exported from the crate root. The trait methods are `fn ... -> impl Future<Output = ...>` and not `async fn`, which keeps the `async_fn_in_trait` lint quiet; they are not required to be `Send`, because the per-operation server traits have no `Send + Sync` bound and requiring it would be a breaking change. No `async-trait`, no `dyn`. `ClientTrait` has one associated type per group so `Client` keeps its concrete group structs. The Rust gate compiles only on CI. Tests: test/client_test.mustache (001, 002, 007, 008), test/api/pet_api_test.mustache (003 to 006), test/fake_group.mustache (the shared fake). Where: the templates named above, `BetterRustCodegen`, the README template (`Testing your code`), `docs/languages/rust.md`.

### Exact decimals (D135, issue #157)

Rule: `format: decimal` is `rust_decimal::Decimal` (crate `rust_decimal` 1, features `std` and `serde`), for a `type: number` and a `type: string` alike, in fields, `Vec` fields and parameters. A `type: number` decimal reaches the codegen as `f64` and `getSchemaType` retypes it; a `type: string` decimal is the `decimal` type mapping. The model template routes a scalar or `Option` field, and a non-unique `Vec`, through `object_serializer::decimal_number` (a bare JSON number) or `object_serializer::decimal_string` (a JSON string only, a bare number refused), flagged by `isDecimalNumber`, `isDecimalText`, `isDecimalNumberItems` and `isDecimalTextItems`. `scalar_override` writes a parameter with `Decimal::to_string`, plain notation with every digit. A default is `Decimal::from_str_exact("<plain text>")`.
Why: the owner's decision on #157 is an exact decimal in all twelve SDKs, read without passing through a float. `decimal_number` reads the source text of the number through the `serde_json` `raw_value` newtype (`$serde_json::private::RawValue`, a `deserialize_newtype_struct` that serde_json answers with the text) and writes it back as a `RawValue`; `Decimal::from_str_exact` refuses a value it cannot hold (more than 28 significant digits) instead of rounding, so `serializationobject412` expects a `SerializationException`, the same as C#. `serde_json`'s `arbitrary_precision` feature was rejected: it changes `serde_json::Number` for the whole crate and breaks numbers inside flattened and untagged types.
A union decodes its variant from the exact JSON text (#188): the discriminated oneOf, the untagged oneOf (hand-rolled, same order and message as serde's untagged enum) and the anyOf read the text with `object_serializer::json_text` (the same raw-value newtype, or the buffered value written back) and decode each variant with `object_serializer::from_json_text` (`matching_json_text` where a failure moves on to the next variant, D452), which drops serde_json's line and column so messages match a decode from a `Value`.
Limits: a decimal in a body decoded by the repeated-key fallback, or written by an anyOf (merged through `serde_json::Value`), passes through an `f64`, so it keeps about 17 significant digits; a `uniqueItems` set and a map of decimals use `rust_decimal`'s own serde form (a JSON string on write). Test: `serializationobject410` to `413`, `serializationparam106`.

### Tuples (D188, issue #85)

Rule: a `prefixItems` tuple is a native Rust tuple. The public type is a type alias such as `pub type GeoPoint = (f64, f64, String);`, one element per index in order, each element at its normal type (a nullable element is `Option<T>`, an inline enum element keeps its typed enum). serde reads and writes the alias as a JSON array. No struct is generated for a tuple.
Why: the tuple is the language's own positional type, so callers destructure it directly, and the wire form is the array the spec describes. A named struct would hide the positions behind field names the spec does not declare.
Arity: exact. A decode of a shorter or longer array fails inside serde (`invalid length`, or a trailing-characters error) and reaches the caller as a malformed body, `SerializationException`. Encoding writes exactly the declared elements in index order.
Where: `models/model.mustache` (the tuple branch, which suppresses the struct branch) and `constraint_validator.mustache` (a tuple gets a no-op `Validated` impl, since it has no named positions to check).
Limits: the opt-in constraint validator does not check the element positions of a tuple, and a tuple cannot be a `HashSet` element because its `f64` elements are not `Hash`.
Test: `a_geo_point_tuple_round_trips_as_a_three_element_json_array` and `a_geo_point_tuple_with_a_missing_or_extra_element_is_rejected` in `test/object_serializer_test.mustache`; `a_tuple_of_prefix_items_keeps_its_mixed_items_in_order` in `test/composed_schema_test.mustache`.

## Known limitations and out of scope

Out of scope in every SDK, and the README says so (S11, closed backlog issues #53, #70, #78, #88, #90): callbacks and webhooks, XML bodies and `xml.nodeType`, Link Objects and mutual TLS. OpenAPI 3.2 and 3.1 are tracked by epics #49 and #96, and 3.2 documents load through the shared parser extension (D150).

SOCKS proxies are rejected at construction (only `http://` and `https://`); enabling them needs extra reqwest features in all twelve. The SDK ships no `LICENSE` file.

Open or deferred items that touch rust: F346 (no data-returning variant of the request-content-type selector; needs a naming decision because `_with_content_type` returns `ApiResult` and cannot be renamed); F390 (an overflowing `1e400` is rejected in rust, go, swift and csharp; the other SDKs now reject it too); F195 (the inline-comment ban is off for rust because `getInlineCommentPattern()` returns null, deferred; doc comments are `///` and block comments are used); the docs build is #120; classic allOf with a discriminator is #104; F290 (infallible `auth_headers()` returns an empty map, forced here).

The oneOf and anyOf wrapper no-match strings differ per language (rust: `<X>: anyOf payload matched no member schema`); this is documented and not harmonised. A bare `type: number` is `f64` and lossy by design; `format: decimal` is exact (D135, below). The first-wins duplicate keys and 512-level decoder cap forced exceptions belong to swift, not rust.

### Decisions taken in batch 6

The audit's own proposal was used as the default where no owner decision existed. None of these changes the public API shape.

- **Header merging is case-insensitive (extends D21).** Every layer (transport defaults, configuration defaults, header selector, operation headers, auth headers, injected headers) writes through `api_client::insert_header`, which replaces an entry whose name matches under ASCII case-folding; the later layer wins and keeps its spelling. `remove_header` is the case-insensitive removal used for `Content-Type`. A caller's `accept-encoding` in any case suppresses the SDK's own. Where: `api_client.mustache`, `base_api.mustache`, `default_api_client.mustache`. Test: in-crate tests of `insert_header`/`remove_header` and `test_request_headers_merge_case_insensitively` in `test/default_api_client_unit_test.mustache`.
- **A 3xx without a usable Location is returned unchanged (D70).** "Too many redirects" is raised only when the budget is spent and the response carries a Location that resolves against the current URL, so `max_redirects(Some(0))` against a Location-less 302 returns the 302. Test: `test_a_3xx_without_location_is_returned_unchanged_when_max_redirects_is_zero` and its with-Location counterpart in `test/default_api_client_unit_test.mustache`.
- **One expiry margin.** The token manager stores `now + expires_in - min(60 s, expires_in / 2)` and compares it as is, so a 60 s token is reused for 30 s instead of never; a non-positive `expires_in` is stale at once. Test: `test_expires_in_within_the_old_stacked_margins_is_still_cached` in `test/oauth2_token_manager_test.mustache`. The stale-token tests now use `expires_in: 0`.
- **A refresh response without `expires_in` clears the expiry.** The token is then cached until a 401 or `invalidate_access_token`, as the first fetch and `exchange` already do; the old expiry is never kept. Test: `test_refresh_without_expires_in_clears_the_stale_expiry`.
- **Credentials stay out of messages.** `transport_error` calls `reqwest::Error::without_url` before it builds the message and keeps the stripped error as the source; the redirect-refusal messages print URLs through `redacted_url` (no query, no fragment). Test: `test_transport_error_does_not_carry_the_request_url` and `test_redacted_url_drops_the_query_and_fragment` (in-crate, `default_api_client.mustache`).
- **String enums implement `Display`.** A string-valued enum (standalone or inline) writes its wire value, so `Color::Green.to_string()` is `green`. Integer enums are unchanged. Where: `models/model.mustache`. Test: `test_string_enum_displays_its_wire_value` in `test/composed_schema_test.mustache`.
- **Scheme literals are escaped (D40).** The API key name, token URL, authorization URL, refresh URL and OpenID Connect URL go through `toRustStringLiteral`, so a name holding a quote or backslash cannot break the generated source. Test: `BetterRustCodegenTest`.
- **F580.** `test_custom_ca_cert_replaces_the_system_trust_store` fails, rather than returns, when `example.com:443` is unreachable: the sole-anchor coverage never disappears silently. The CI runner has network access (it fetches crates).
- **F804 close semantics.** The canonical text is reworded for rust: `close()` makes the client refuse new requests and drops its handle on the pooled `reqwest::Client`; idle keep-alive sockets are released by reqwest's idle timeout, not at the call. No `pool_max_idle_per_host(0)` (it would cost every caller a connection per request).
- **D77, D09, D16, D17, D29** landed as described under their sections above.

### Owner decisions of 2026-11-17, second round (rust)
- **F857 (credentials per scheme).** `Credentials` (`credentials.mustache`, only when the API has a security scheme) has one `with_<scheme>` setter per distinct scheme; `Client::with_credentials(host, credentials, transport)` hands them to every API group, and `BaseApi::authenticator_for` picks the credential of the first scheme the operation lists that is set. The Options struct has no `auth` field: there is no per-call scheme override. Tests: `test/api/pet_api_test.mustache` (`test_pet_api_credentials_*`).
- **F840 (cookie parameters).** Already as decided: a value is sent raw when every character is a cookie-octet, otherwise `ConfigurationException::InvalidArgument` before sending; nothing is percent-encoded. Tests: `pet_api_test.mustache`.
- **F1078 (close).** Already graceful and idempotent (`DefaultApiClient::close`); `test_close_lets_an_in_flight_request_finish` in `default_api_client_unit_test.mustache` pins the in-flight case.
- **F316 (no validation at construction).** Already so: constructors and `Default` never validate; unknown enum strings fail at decode (`composed_schema_test.mustache`).
- **F1085 (test TLS keys).** Not done: the shared writeTestFixtures copies `certs/*-key.pem` and the shared Chasm mounts `server-key.pem`; removing them is a shared change.

## Build-breaking rules

- No `#![allow(...)]` or `#[allow(...)]` in generated source: exclusions go in `[lints]` in `cargo_toml.mustache` with a reason.
- `cargo clippy --all-targets --all-features -- -D warnings` and `RUSTDOCFLAGS="-D warnings" cargo doc --no-deps` must pass (`RustLintingSpec`), so an unused import or a missing doc fails.
- `cargo fmt -- --check` must pass with stock rustfmt; the generator formats with `cargo fmt` in the pinned `rust:1.96` image (`RustFormattingSpec`).
- Generated tests use block comments in templates; the `//` inline-comment check is off for rust but do not add new inline comments.
- `unsafe_code` is forbidden; `Send` and `Sync` must follow from the field types.
- Rust compiles only in the Docker spec (amd64); a template change is not verified until `RustBuildSpec` passes. CPU is bounded with `CARGO_BUILD_JOBS=2`.
- Run `cargo nextest run --all-features` so the `opentelemetry` feature tests are built.
- The unit tests of serializers live in-crate; integration tests under `tests/` share fixture containers through `testcontainers_helper` with `reusable-containers`.
- The generator and the golden must be regenerated together; the golden formatters run in Docker and can be flaky (see the root AGENTS.md).

## Verify

```
etc/ci-local.sh check Rust
./gradlew verify -Pgroups=rust
```

Inside the generated crate: `make lint`, `make test`, `make docs`, `make audit`.

### Decisions taken in batch 7

The audit's own proposal was used as the default where no owner decision existed. None of these changes the public API shape.

- **A non-JSON 2xx body on a model return is a `SerializationException` (D32).** The non-JSON, non-binary branch of `invoke_api_for_result` gives a `String` return its text and every other return type `SerializationException` "Unexpected response Content-Type '<media-type>' for <Class>.<operation>" (the `operation` field of `InvokeApiParams`, rust naming, so `PetApi.get_pet_by_id`); a body that is not valid base64 is a `SerializationException` instead of an empty string. Test: `test_base_api_rejects_a_text_plain_body_for_a_model_return`, `test_text_plain_body_for_a_string_return_is_the_text`, `test_text_plain_body_for_a_model_return_is_a_serialization_error_naming_the_type` and `test_bhv_errors_054_an_unexpected_content_type_error_names_the_operation` in `test/base_api_test.mustache`. The four permissive base_api tests now assert their result.
- **An enum `$ref` multipart part is a text part (D36).** `api.mustache` writes a `$ref` to a top-level enum (`isEnumRef`) as `MultipartValue::Text(stringify(..))` with no part Content-Type; only models stay `application/json` parts. Test: `test_pet_api_upload_pet_document_scalar_parts_are_plain_text` (`swatch`). The binary-response tests in `test/base_api_test.mustache` use `get_pet_avatar_with_http_info`, because a model return now rejects a non-JSON body (D32).
- **Returned headers describe the decoded body (D92).** `Content-Encoding` and `Content-Length` are removed from the returned headers when `decompress_body` decoded the body, and kept when it passed through. Test: `test_every_advertised_content_encoding_is_decoded` and the gzip and zstd rows in `test/default_api_client_test.mustache`.
- **The cross-origin strip covers every credential-named header.** `is_credential_header` strips `SENSITIVE_HEADER_NAMES` plus any header the redaction rule (`is_sensitive_header`: `Authorization`, `Proxy-Authorization`, `Cookie`, or a name containing `key`, `token` or `secret`) calls a credential. A header with another name set by a custom authenticator (for example `X-Custom-Auth`) still follows the redirect; a per-origin tracking of SDK-attached headers is not done. Test: `test_is_credential_header_covers_the_redaction_rule` and `test_token_named_header_stripped_on_cross_origin_redirect`.
- **Error text is bounded and masked.** `render_error` caps the body at 1024 bytes with a `... (N more bytes)` suffix, escapes control characters (`\n`, `\r`, `\t`, `\u00XX`) and masks the value of `Set-Cookie`, `WWW-Authenticate`, `Proxy-Authenticate` and every header `is_sensitive_header` flags as `***`; the full body and headers stay on the error's accessors. Test: `test_api_error_display_caps_the_body_and_escapes_control_characters` and `test_api_error_display_masks_credential_bearing_response_headers`.
- **Additional properties are written in ascending key order.** `serialize_extras` sorts the extras so the body bytes do not depend on the per-process `HashMap` order. Map-typed properties (`HashMap<String, T>` fields) still iterate in hash order; changing them needs `BTreeMap` in the type mapping (a public API change) or a per-field `serialize_with`. Test: `test_serialize_extras_writes_the_keys_in_ascending_order`.
- **A default beside a `$ref` is the typed member or the literal of its type (D60).** The shared generator writes `Availability::OnHold` for a referenced string enum, `String::from("..")`, an integer, a boolean or a number with a decimal point otherwise. Test: `BetterRustCodegenTest.aDefaultIsWrittenAsAValueOfTheFieldsType` and `test/composed_schema_test.mustache` (`test_referenced_enum_with_sibling_default_...`, `StockItem.availability`).
- **Per-call authenticators get the transport.** `Authenticator::inject_api_client(&self, client)` (default: nothing) is called by `BaseApi` before it asks the effective authenticator for headers; the OAuth2 and OpenID Connect authenticators store the client only when they have none (`OAuth2TokenManager::ensure_api_client`). Public API addition. Test: `test_a_per_call_authenticator_is_given_the_transport`.
- **A 401 renews the token and replays once.** `Authenticator::invalidate_access_token(&self)` (default: `false`, so API-key, basic and bearer authenticators never replay) drops the cached access token and keeps the refresh token, so the next token call is a refresh grant first; the OAuth2 and OIDC authenticators return `true`. `BaseApi` replays the request once with the new headers when the first answer is 401; a multipart body is not replayed and a failed re-authentication leaves the original 401. Public API addition. Test: `test_a_401_renews_the_token_and_replays_the_request_once`, `test_a_second_401_is_reported_after_one_replay`, `test_invalidate_then_get_uses_the_refresh_grant_first`.
- **PKCE S256 on the authorization-code flow.** `build_authorization_url` adds `code_challenge` and `code_challenge_method=S256`; the verifier (43 characters from 32 random bytes) lives in the token manager, so OIDC rediscovery keeps it, and `exchange_code` sends it as `code_verifier` and clears it on success. New dependency: `sha2`. Test: `test_authorization_code_flow_uses_pkce_s256`.
- **OIDC nonce and id_token claims (D140).** `build_authorization_url` appends a fresh 43-character `nonce` last, held in the OIDC authenticator; `exchange_code` takes it and validates the `id_token` through the crate-private `exchange_code_checked`/`exchange_checked` hook (nonce, discovered issuer, client id in `aud`, `exp` with 60 s skew; base64 and serde_json, no signature check), failing with `OAuth2TokenException` and restoring the previous session. Test: `test_bhv_authoidc_034` to `041`.
- **OIDC discovery checks.** The discovery `issuer` is required (D305) and must equal the discovery URL minus `/.well-known/openid-configuration` (a trailing slash is ignored); the authorization and token endpoints must be https, or http on a loopback host (`localhost`, `127.0.0.0/8`, `[::1]`), and so must the discovery URL (`ConfigurationException::InvalidArgument`). Both failures are a `SerializationException`. Test: `test_discovery_issuer_must_match_the_discovery_url`, `test_discovery_refuses_clear_text_endpoints_except_loopback`.
- **Token and discovery requests skip default headers.** `RequestOptions::skip_default_headers` (new public field and builder) makes `DefaultApiClient` leave `TransportOptions::default_headers` out; the token POST and the OIDC discovery GET set it. Test: `test_token_request_headers_and_default_header_opt_out` (also pins the token request's `Content-Type` and `Accept`).
- **Object-valued parameters are expanded (D47).** A model or map parameter in form style with explode is one `name=value` pair per property (`object_serializer::object_query_pairs`); other styles join `k,v,k,v` (`k=v,k=v` for `simple` with explode, a space or `|` for the delimited styles) through `stringify_param`; a nested value is a `SerializationException`. Models keep declaration order because `serde_json` now has `preserve_order`; a map is sorted by key. Matrix and label styles with explode are not expanded per property. Test: `test_object_valued_parameters_expand_per_style` (in-crate) and `test_pet_api_get_pet_tag_object_valued_params_expand_per_style`.
- **Map properties are written in key order.** Optional, required and nullable map properties use `object_serializer::sorted_map`.
- **SKILLS.md documents the whole error tree.** Test: `test_skills_error_section_documents_the_full_error_tree`.
- **Still skipped in batch 7:** per-scheme credentials (an owner decision on the Client shape), a response size limit (since landed as D138), the caller-supplied `reqwest::Client` redirect guard (a client's redirect policy cannot be read back), cancellation, and the shared-Java findings.

### Decisions taken in batch 9

- **F855, F858, F1080 already conform.** The 401 renew-and-replay-once (`invalidate_access_token`), PKCE S256 on the authorization-code flow and the capped, masked error text landed in batch 7 (see above) and are unchanged.
- **Automatic retries.** `TransportOptionsBuilder::max_retries(u32)` (default 2, `0` disables; getter `TransportOptions::max_retries`). `BaseApi::invoke_api` owns the loop, because a retry must ask the authenticator for fresh headers: it retries a `NetworkException` that is not a body-read failure (`reqwest::Error::is_body` or `is_decode` on the source chain) and the statuses 408, 409, 429 and 500-599 except 501; a `NetworkTimeoutException` is never retried. The wait is 0.5 s doubling to 8 s with up to 25% jitter, or `Retry-After` (seconds or an HTTP date by the one grammar of D307, capped at 60 s). All attempts share one end-to-end deadline (`RequestOptions::deadline`, new public field and builder, which `DefaultApiClient` uses instead of starting its own clock), and a retry whose wait does not fit in what is left is not made, so the last failure is returned. A multipart body is never retried, and the 401 replay does not use up a retry. `ApiClient` gains `max_retries()` and `request_timeout()` with defaults `0` and `None`, so a custom client never retries. A `send_request` straight through `DefaultApiClient` is not retried (the loop of an operation is in `BaseApi`), while `send_request_with_options` retries an idempotent method unless `RequestOptions::max_retries` is `Some(0)`, which the discovery request relies on (D1002, `authoidc055`, `langrust115`). tokio gets the `time` feature for the sleep; dropping the future cancels the wait. Where: `base_api.mustache`, `api_client.mustache`, `transport_options.mustache`, `default_api_client.mustache`, `cargo_toml.mustache`, `readme.mustache`, `skills.mustache`. Test: the `test_a_retryable_status_is_retried_*` family in `test/base_api_test.mustache` (count, `Retry-After`, no retry on 400/404/422/501, budget, `max_retries(0)`, fresh auth headers, multipart, network vs timeout), the policy unit tests in `base_api.mustache`, `test_pet_api_retries_a_503_with_the_default_transport`, and the option tests in `test/transport_options_test.mustache`. Tests that expect one failing request through the default transport use `max_retries(0)`.
- **Boxed error helpers (superseded by D136).** Operations kept returning `Box<dyn std::error::Error + Send + Sync>`. The new extension trait `<Prefix>ErrorExt`, implemented for that trait object, gives `as_api_error()`, `is_api_error()` and `api_error_kind()`, resolving the root `ApiException`, `ClientException`, `ServerException`, `NetworkException`, `NetworkTimeoutException` and every status wrapper to their `ApiException`. Additive: no signature changes. Where: `errors/root_error.mustache`, `errors/mod.mustache`. Test: `test_boxed_error_helpers_*` and `test_boxed_error_kind_can_be_matched` in `test/api_error_test.mustache`.

### Decisions taken in batch 10

The audit's own proposal was used as the default where no owner decision existed.

- **Already conforming.** F215 (the `required_nullable` deserializer and its in-crate tests, `object_serializer.mustache`), F825 (the boxed-error helpers of batch 9; superseded by D136, which gives operations the `Error` enum), F831 (`TooManyRequestsException` and `ApiErrorKind::TooManyRequests`; no `retry_after` accessor, java has none), F1121 (`base_api.mustache` in-crate test, an explicit `Accept` parameter beats the configured and negotiated one), F1148 (`test_request_json_writes_line_separators_and_del_literally`, `object_serializer.mustache`), F173 (`RUST_PRELUDE_TYPES` in `BetterRustCodegen`, now with `BetterRustCodegenTest.aSchemaNamedLikeAPreludeItemGetsTheModelPrefix`; `String` and `Default` are not in the set, because the `dataType` rewrite of a prelude name would also rewrite the key type of a `HashMap<String, _>`).
- **Token response.** A 2xx token body that is not JSON is `OAuth2TokenException` "Token response is not valid JSON" (no parser detail), one that is not an object is "Token response is not a JSON object", and a missing or empty `access_token` is "Token response missing or empty access_token field". A `token_type` that is not `bearer` in any case (absent and `null` are fine) is "Unsupported token_type in token response", as in java. Test: `test_unusable_token_response_bodies_use_the_canonical_messages` and `test_a_token_type_other_than_bearer_is_refused` in `test/oauth2_token_manager_test.mustache`.
- **Default headers.** `RequestOptions::no_default_headers` (field and builder) leaves `TransportOptions::default_headers` out. A `no_redirect` request keeps them, so the token POST sets both switches, as in kotlin, php and swift. OIDC discovery sets only `no_default_headers`: it follows redirects and carries none of the default headers. Tests: `no_default_headers_leaves_the_transport_default_headers_off_a_request`, `a_request_that_only_refuses_redirects_still_carries_the_transport_default_headers` and `discovery_follows_a_redirect_and_carries_none_of_the_transport_default_headers` in `test/default_api_client_unit_test.mustache`.
- **Server URLs expand in one pass.** `ServerConfiguration::url` and the per-operation server structs call `server_configuration::expand_placeholders`, so a value that carries `{name}` is never expanded again; the old sequential `replace` made the result depend on `HashMap` order. Test: `test_url_never_re_expands_a_placeholder_a_value_introduces` and the in-crate tests of `server_configuration.mustache`.
- **Lists in messages.** The allowed server-variable values and the declared request content types print as `[a, b, c]`, not as the `{:?}` of a `Vec`. Test: `test_url_rejection_message_names_the_value_the_variable_and_the_allowed_values`, `test_pet_api_set_pet_avatar_rejects_unknown_content_type`.
- **Deterministic bytes.** Authenticator cookies are written sorted by name (`base_api.mustache`); a map of byte arrays is written in key order (`base64_serde::map`); a deepObject parameter lists a model's properties in declaration order and a map's keys sorted (`object_serializer::deep_object_pairs`, which `api.mustache` calls) and refuses a nested value (D47, #657). Test: `test_base_api_writes_auth_cookies_sorted_by_name`, the `base64_serde` in-crate tests, `test_typed_map_properties_are_written_in_ascending_key_order` and `test_deep_object_pairs_keep_model_declaration_order_and_sort_map_keys`.
- **format: password in Debug.** A model with a `format: password` property drops the `Debug` derive and gets a hand-written `Debug` that prints the property as `***` (`hasSecrets`, from the descriptor's `redactsSecrets`). The wire form is unchanged. Test: `test_password_property_is_masked_in_debug_output` in `test/object_serializer_test.mustache`.
- **Injected names.** A parameter named like an injected argument or a local of the operation body (`options`, `server`, `request_content_type`, `path`, `headers`, `params`, `result`, `items` and the other locals of `api.mustache`) is renamed with the suffix `_param` through the descriptor's `injectedArguments`. Test: `BetterRustCodegenTest.renamesAParameterNamedLikeAnInjectedArgumentOrALocal`.
- **make lint.** `make lint` runs `cargo fmt -- --check` before clippy.
- **Docs layout.** The README opens with Requirements (tooling table), Installation and Usage, then Raw responses, Timeouts, Automatic retries, Expired tokens, Request id, Cancellation and Custom HTTP client; Custom HTTP client and Cancellation are no longer under "Not supported". SKILLS gains Expired tokens, Custom HTTP client and "Raw responses, timeouts and the request id" beside Retries and Cancellation.
- **Tests added for behaviour that already held.** Unicode-space-only and look-alike bearer tokens, `Content-Encoding: identity` passthrough, an unparseable `Location` is returned as the response, dropping a call's future cancels it, the default no-op `close`, an IPv6 proxy host, a non-BMP multipart filename, byte-array equality, `TreatmentRecord` declaration order, the third global server, unenforced `slug`, `nickname` and `quantity` constraints, the Mirror operation server, a successful summary call, the mock's `/test/response-headers` and typed status routes, the malformed-body parse message.

## Decisions taken in wave 2

Owner decisions of 2026-11-17 realised in rust, with the triage of every item on the wave-2 work list.

### Implemented
- **F830 (request context on errors).** `ApiException` carries `request_method()` and `request_path()` (also `ApiErrorFields`; the status wrappers reach them through `api_error()`, `NetworkException` and `NetworkTimeoutException` get them through `attach_request`). The path is the operation path without scheme, host, query or fragment (`request_path_of`, cut at the first `?` or `#`). `ApiException::from_response(status, headers, body, request_method, request_path)` gives the message of D1120, `API returned status code 404` when the server sent no words, and the text (`Display`) adds a `Request: GET /items/7` line after the `HTTP status code` line when both are known. `with_request` records them on an error built elsewhere. `BaseApi::invoke_api` wraps the real work and attaches the request to every error that has none. Test: `the_request_method_and_path_appear_on_their_own_line_and_never_carry_the_query_string` and `from_response_names_the_request_in_the_text_and_the_fields` in `test/api_error_test.mustache`; `test_an_error_response_names_the_request_without_its_query_string` and `test_a_network_failure_carries_the_method_and_path_of_the_request` in `base_api.mustache`.
- **F827 (per-call options).** Every `...Options` struct gains `timeout: Option<Duration>`, `max_retries: Option<u32>` and `headers: HashMap<String, String>` with the chained `timeout`, `max_retries` and `header` setters, and `call_options()` hands them to `InvokeApiParams::call` (`CallOptions`). The timeout replaces the client's end-to-end budget (zero is `ConfigurationException::InvalidTimeout(0)`, nothing is sent), `Some(0)` retries turns retries off and a larger budget works on a client that never retries, and the headers are merged after the default headers and the operation's header parameters and before authentication. `BetterRustCodegen.mintsOptionsForEveryOperation()` returns `true`, so the shared pass mints an Options struct, the `options` signature entry and the `api/options/mod.rs` export for an operation with no query, header, form or cookie parameter and no security too (`vendorExtensions.op.optionsMinted`); that struct has no `auth` field. Every operation therefore ends with `options: Option<&...Options>` (before `request_content_type`). `RequestOptions` (the transport-level struct) is unchanged: the deadline it already carries is how the per-call timeout reaches the transport. `timeout`, `max_retries`, `header` and `call_options` are injected names (the descriptor's `injectedArguments`). Test: the `base_api.mustache` in-crate tests, `BetterRustCodegenTest.everyOperationTakesAnOptionsArgument`.
- **D208 (per-call raw query).** Every `...Options` struct has `raw_query: Option<String>` with the chained `raw_query(&str)` setter (`api/options.mustache`), handed on as `CallOptions::raw_query`. `BaseApi::invoke_api_inner` validates it next to the per-call timeout (`is_raw_query`: RFC 3986 query characters and complete percent-encodings) and refuses anything else with `ConfigurationException::InvalidRawQuery`, whose display text is `Invalid raw query: must hold only URL query characters and complete percent-encodings` (the value is not kept); it then appends it after the encoded query and any API-key query credential. A Link or next-URL page clears it (in the page closure of the `_pages` method), because that URL already holds the whole query. `raw_query` is an injected name. Tests: `test_bhv_misc_083_...`, `test_bhv_options_800_...`, `test_bhv_options_801_...` in `test/api/pet_api_test.mustache`.
- **D405 (rawBody and request).** Every `...Options` struct has `raw_body: Option<Vec<(String, crate::json_value::JsonValue)>>` with the chained `raw_body(Vec<...>)` setter (`api/options.mustache`), handed on as `CallOptions::raw_body`; it is an ordered list of pairs, not a `serde_json::Map`, because the public API names no `serde_json` type (the leak guard of `RustApiSurfaceSpec`). `BaseApi::invoke_api_inner` merges it before the hook starts (`merge_raw_body`): the serialized JSON body is read as `RawObject`, each member kept as its source text (`RawValue`), so the documented properties keep their wire bytes, a name equal to a documented property replaces that member in place and any other name is appended; with no body the pairs are the whole body and `Content-Type: application/json` is set unless the caller's headers name one. A multipart, ordered multipart, binary source, non-JSON or non-object body is refused with `ConfigurationException::InvalidRawBody` (text from `undocumented.rawBodyMessage`). A page of a paged call keeps it. `Client::request(method, path, query, headers, body, options)` (`client.mustache`) holds a `BaseApi` built with the client's authenticator and sends through `invoke_api_for_untyped_result` (`data` is `JsonValue` only for a JSON content type and a non-empty body); `RequestOptions` (`request_options.mustache`, re-exported at the root next to the transport `api_client::RequestOptions`) holds `timeout`, `max_retries`, `cancellation_token` (handed on as `CallOptions::cancellation_token`), `credential_origins` (D950) and `omit_headers`. The refusals are `ConfigurationException::InvalidRawBody`, `InvalidRequestMethod(String)` and `InvalidRequestPath`. A client built with `with_credentials` has no single authenticator, so `request` is unauthenticated there. `raw_body` was already an injected name. The README and SKILLS examples use the example operation through the `exampleNewOptions` and `exampleSomeOptions` argument forms. Tests: `options802` to `options813` in `test/client_test.mustache` against `RawServer`.
- **D207 (streamed body sent once).** A single use `BodySource` is never retried, never replayed after a 401 and refused on a 307 or 308; a redirect from HTTPS to HTTP is refused only when the body holds bytes (`payload_carries_bytes`: empty bytes or a source of length 0 follow it). Tests: `retries_032`, `retries_045`, `misc_217` in `test/base_api_test.mustache`; `misc_173` in `test/default_api_client_unit_test.mustache` drives a real redirect from `TlsServer` (`test/raw_server.mustache`, an HTTPS loopback server on `tests/fixtures/certs/server.pem` and `server-key.pem`) to a plain `RawServer`. `TlsServer` needs `rustls` as a dev-dependency (`aws-lc-rs` and `std` features only); reqwest already builds rustls with aws-lc-rs, so it adds no crate.
- **F868 (immutable models with a copy).** Fields stay `pub` (struct-update syntax is how every test and caller builds a model, and a value bound without `mut` cannot change); every property gets a consuming `with_<property>(value)` (an optional property takes the inner type and stores `Some`; `r#type` gives `with_type`), and `with_additional_properties`. A copy is `model.clone().with_x(v)`. Test: the `with_` methods are exercised by `test/composed_schema_test.mustache` through the models.
- **F1062 (several 2xx responses).** The operation calls `BaseApi::invoke_api_for_status_union` with a closure that matches the actual status (`200`, `201`, a `2XX` range as `200..=299`) and decodes the body as that variant; an undeclared 2xx falls back to the union's own untagged decoding. Test: `test_store_api_reserve_stock_decodes_the_variant_of_the_actual_status` (a body that satisfies both schemas, so only the status decides).
- **F862 (credentials).** `with_token(host: Option<&str>, access_token: Option<&str>, transport)`: the argument wins, then `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` read once at construction (empty means unset; the prefix is the upper-cased snake-case package name, `envPrefix`), and a missing value is `ConfigurationException::InvalidArgument` naming the variable. `with_token_provider(host, provider, transport)` takes a `TokenProvider` (`Arc<dyn Fn() -> String + Send + Sync>`) that `BearerAuthenticator` calls for every request; a token it returns that is empty or not header-safe fails that request through `try_auth_headers`. Only the Bearer path reads the environment; the other authenticators take their credentials as constructor arguments, so a missing one is already a compile error or an `InvalidArgument` at construction. Test: `test/client_test.mustache` (the `with_environment` tests) and `test/bearer_authenticator_test.mustache`.
- **F894 (package metadata).** Options `repositoryUrl`, `homepageUrl`, `authors` (comma-separated), `documentationUrl` and `issueTrackerUrl` are registered in `PackageOptions` (D1064) and written to `Cargo.toml` (`authors`, `repository`, `homepage`, `documentation`; cargo has no issue-tracker key) and the README Crate list when given; the licence is the existing `licenseId` (SPDX). The shared option plumbing is not touched. Test: `BetterRustCodegenTest.packageMetadataOptionsAndTheEnvironmentPrefixAreExposedToTheTemplates`.
- **F1087 (runtime floor).** Rust declares `rust-version = "1.89"`, the highest `rust-version` in the dependency tree a fresh resolve gives (uuid 1.29 needs 1.89; darling 0.24, encoding_rs, icu and home need 1.88), because the edition 2021 resolver is not MSRV-aware and a lower floor fails to build (the toolchain is 1.96; rust has no EOL policy of its own). Raise it when a dependency raises its own; check with `cargo metadata` over the normal dependencies.
- **F860 (OIDC discovery and default headers).** The discovery GET is sent with `RequestOptions::new().no_default_headers(true)`, so an API key or `Authorization` default header never reaches the identity provider. Discovery follows redirects, and a redirect keeps the default headers off. The token POST sets `no_redirect` and `no_default_headers`, so a 307 or 308 from its endpoint is an error. Test: `does_not_send_the_transport_default_headers_to_the_discovery_endpoint` in `test/openid_connect_authenticator_test.mustache`.
- **F129 (absent required discriminator).** A subtype's discriminator field gets `#[serde(default = "default_<field>")]` and a function returning the mapping value, so `{"weightKg":2.5}` decodes as a `DryFood` with `food_type == "dry"`. Test: `test_pet_food_subtype_without_its_discriminator_takes_the_mapping_value`.
- **F308 (integer enum casing).** Integer members are `Number1`, `NumberMinus1`, `Number1Dot5` (`casesNumericMembers` in the descriptor), and the `non_camel_case_types = "allow"` lint exception is removed from `Cargo.toml`. Test: `BetterRustCodegenTest.anIntegerEnumMemberIsCamelCased` and the `Priority::Number<n>` rows.
- **F933 (serializer messages).** `test_serialize_failure_messages_start_with_the_canonical_prefix` and `test_deserialize_failure_messages_start_with_the_canonical_prefix` in `object_serializer.mustache` pin both prefixes.
- **F1154 (S8 test).** `BetterRustCodegenTest.theServerComesBeforeTheOptionsInEverySignature` reads the golden.
- **F889, F828, F834, F835, F836, F837 (README notes).** The README sections "Credentials", "Per-call options", "Errors", "Operations with several success responses", "Models", "Behaviours to know" (optional versus nullable, unknown enum and discriminator values fail loudly, joined repeated headers, a binary response is a stream (see Streaming), `Configuration` versus `TransportOptions`), "Compression", "Logging and tracing" and "Versioning and supported Rust", with short matching entries in SKILLS.

### Already satisfied
- F1121 (`test_header_param_accept_wins_over_the_default_and_the_negotiated_accept`), F1136 (`test_build_filename_directive_non_bmp_character_is_one_underscore_in_the_fallback`, `default_api_client.mustache`), F1148 (`test_request_json_writes_line_separators_and_del_literally`), F1124 (the `slug` and `nickname` rows in `test/composed_schema_test.mustache`) and F1147 (the Mirror rows in `test/api/pet_api_test.mustache`) were already in the templates; the triage evidence looked in the wrong files.
- F878 and F879 (go) do not apply; rust's oneOf is an enum, so each variant constructor (`Union::Variant(v)`) is typed and `match` is the accessor.

### Forced or not done in rust
- **F870.** `Eq` and `Hash` need a per-model check of every field type (`f64`, `HashMap`, `JsonValue` are neither) and add trait bounds to the public models; the models are `Clone` and `PartialEq`, and `with_` covers the copy half of F868.
- **F1140.** reqwest owns the intermediate response of a followed redirect, so there is nothing to observe closing; a raw binary request body is a `BodySource`, see Streaming: uploads.
- **F1087 (PHP, Python, Ruby floors)** and **F877 (go)** do not apply to rust.


## Gate lessons (what broke the gate and how to avoid it)

- Generated code is verified only by the Docker specs, so a template edit is unproven until `etc/ci-local.sh check Rust` is green (RustFormattingSpec, RustLintingSpec, RustBuildSpec, RustClientSpec). `RustClientSpec` runs locally; run it, alone, before every push.
- No `//` line comments in generated code (RustFormattingSpec bans them; `///` doc comments are fine): use `/* */` for implementation comments. Catch before the first gate: `grep -rn '^\s*//[^/]' src/main/resources/templates/rust`. A Mustache `{{! }}` comment never contains `{{...}}` text.
- `cargo clippy -- -D warnings` is the gate (RustLintingSpec, ~110 s, toolchain pinned to rust:1.96): `redundant_field_names`, `derivable_impls`, `needless_lifetimes`, unused imports and dead code in tests, glob imports. Fix the template; add an `allow` only for lints that are structural (`upper_case_acronyms`). Import conditionally, because an unused import also fails.
- serde_json is built with `preserve_order` and `unbounded_depth` in `cargo_toml.mustache`; keep both, and keep serde_json out of public model signatures (wrap it in `JsonValue`). Optional `#[serde(with = ...)]` fields need `#[serde(default)]`.
- `sha2` (pure Rust) is the only hash dependency (PKCE in `oauth2_token_manager.mustache`); avoid crates that need a native binary (`ring`, `zstd-sys` link failures on macOS). tokio features are `macros,time,sync,io-util` everywhere, plus `rt-multi-thread,fs` on native (`fs` reads a `BodySource` file) and `rt` on `wasm32` (see the `[target]` tables in `cargo_toml.mustache` and D299).
- Recursive models must be boxed (`Option<Box<TreeNode>>`, E0072) and enum defaults emit `EnumName::Variant`, not `String::from(...)` (E0308). Catch: RustBuildSpec with the TreeNode and Employee/Department fixtures.
- When a constructor gains arguments or is renamed, update `Self::new(...)` inside the type, multi-line calls and struct-update idioms in every test template; search the bare name. Catch: `cargo test --no-run` in the golden.
- Test servers answering one request per connection send `Connection: close`; tests never reach external hosts (grep `https\?://` for non-local names); pin squid and chasm images by tag in every `GenericImage::new` (`grep -rn 'ubuntu/squid' src/main/resources/templates/rust`). Never `#[ignore]` a flaky test: run it 20 times.
- Builder features do nothing alone: call `.gzip(true)`, `.brotli(true)` on the `ClientBuilder`. Assert error text with `contains` (`Display` adds a prefix). Build file content from a Mustache template, never a Java StringBuilder.
- Environment noise is not a regression: `signal: 9` (OOM, run one spec alone, raise Docker memory), `rustc -vV` SIGSEGV, `liconv` or `ring` link errors on macOS, `can't find crate for petstore` after a killed run, a corrupted `CARGO_TARGET_DIR`. Compare against a HEAD baseline, then confirm on CI. A hand-patched copy of the golden under `src/spec/resources/generated/rust` can be built locally with `cargo build` or `cargo clippy -- -D warnings` to test a template idea before the 5-minute Docker loop; never commit that copy.

### Typed errors per declared schema (issue 123)
Rule: one struct per distinct declared error schema, `<Model>Error` in `src/errors/<snake>.rs` (`errors/schema_error.mustache`), wrapping the status error of its parent class (`ApiException`, `ClientException`, `ServerException` or a named status wrapper) and holding the decoded model (`status_error()`, `error_body()`). Each operation passes its own `("404" | "4XX" | "default", Type::from_error_response)` table in `InvokeApiParams::error_schemas`; `ApiException::from_response_with` picks exact status, then range, then default. A body that does not decode, or is empty, gives the plain status error (the decoding failure is its `source()`). `ApiErrorInfo` (status, headers, body, request, `is_retryable`, `request_id`) is implemented by every HTTP error type. Operations keep returning `Box<dyn Error + Send + Sync>`: a per-operation error enum would change the return type of every operation (a breaking change), so it is not done; callers downcast, or use `as_api_error()` / `api_error_kind()`. A decode failure of a response is a `SerializationException` that carries `status_code()`, `response_headers()`, `response_body()`, `request_method()` and `request_path()` (no query). A schema named like a prelude type keeps the `Model` prefix in return types and error bodies (`renamePreludeModels`).
Where: `errors/api_error.mustache`, `errors/schema_error.mustache`, `errors/root_error.mustache`, `errors/serialization_error.mustache`, `base_api.mustache`, `api/api.mustache`. Test: `test_bhv_errors_201` to `204` in `test/api_error_test.mustache`, `test_bhv_errors_205` in `base_api.mustache`.

- Trace context from the caller (#136): `invoke_api` reads `Context::current()` once on its first poll and uses that value at every injection point, so a span attached on the caller's thread survives a move to another runtime thread; a caller may also use `FutureExt::with_context` (D95).

- **F15 (typed `additionalProperties`, #103).** The field is `HashMap<String, V>` (`Option<V>` when nullable); a typed value fails the serde decode (null included), and a `byte` bucket uses `base64_serde::map` on decode and a base64 `serialize_additional_properties`.
- **Two schemes in one requirement (misc074).** The shared generator hands each operation `vendorExtensions.op.securityAlternatives` (one entry per requirement, each with its held `schemes`). `BaseApi::authenticator_for_alternatives` takes the first alternative whose schemes the client holds in full; an alternative that names several schemes becomes a `CombinedAuthenticator` that merges their headers, query parameters and cookies. A token provider passed to `BearerAuthenticator::with_token_provider` never reads the environment, so it outranks the environment variable (D108).
- **Declared multipart subtype (misc178).** `BaseApi` hands a declared `multipart/<subtype>` other than form-data to the client, which keeps the subtype and appends the boundary (misc100).
- **Token manager stop (misc185).** `OAuth2TokenManager::stop` is idempotent; a token request afterwards fails with an `OAuth2TokenException` ("The token manager has been stopped.").

## Settled by the owner (2026-11-20)
- **D299 the crate compiles for `wasm32-unknown-unknown` (it supersedes D110).** Everything that differs from a native build is in `platform_native.rs` and `platform_wasm.rs`, and `lib.rs` compiles one of them. Do not add `cfg(target_arch)` to any other file: put the function in both platform files, with the same signature. The shared transport keeps its `Send` bounds; the web backend wraps reqwest's `!Send` futures and responses in `SendWrapper`. `wasm32-wasip1` is not supported (reqwest has no web client for it). Check: `RustWasmSpec` (`cargo check --lib --target wasm32-unknown-unknown`, opt-in with `-Dwasm.rust=true`). Documented in `docs/languages/rust.md` and the generated README.
- **D111 async only.** Operations are `async fn`; there is no blocking variant.
- **D112 no three-state optional.** An optional nullable property is `Option<T>`; absent and `null` are both `None`.

## Compiled examples (#111)

- `examples/quickstart.rs` (`templates/rust/examples/quickstart.mustache`, registered by `BetterRustCodegen` when `generateExamples` is on) is a `#[tokio::main] async fn main() -> Result<(), Box<dyn Error + Send + Sync>>` holding the README Usage statements, so `?` and `.await` are legal in them. The statements live once in `usage_statements.mustache`, included by the README Usage fence, the SKILLS Quick Start fence and the quickstart (`examples003`). The host and token are read with `std::env::var("{envPrefix}_BASE_URL")` and `..._TOKEN` and passed to `with_token`; the call result is kept, the client is closed, then `?` lets the typed error escape. Cargo discovers `examples/*.rs` with no `Cargo.toml` entry, and the `[lints]` tables apply to the example targets too.
- `RustExamplesSpec` turns every `rust` fence into a module of one cargo example target, `examples/fences/main.rs` (`mod readme_01;` and so on, plus an empty `main`). A `file` fence is the module body as written; a `statements` fence is placed in `pub async fn fence() -> Result<(), Box<dyn Error + Send + Sync>>`, and its `use` lines stay in the function body, which Rust allows. The target is checked with `cargo clippy --example fences -- -D warnings`, so an unused import, an uninlined format argument or an undeclared name fails; `dead_code` is already allowed by `[lints]`, so the fence functions need no caller.
- A fence that calls an operation is an `async fn <operation>_or_report(client: &Client, <signatureArgs as typed arguments>)`, imports emitted only for what the first operation uses (its options struct, a model body, a server trait), because an unused import fails `-D warnings`. Constructor fences are `fn new_client() -> Result<Client, ConfigurationException>` (or `-> Client` when the authenticator cannot fail); no fence builds a model from nothing (the Models fence copies one with `clone`). Behaviours `examples001` to `examples006` are in `test/metadata_test.mustache`, behind `generateExamples`.
- `make examples` is `cargo build --examples`; `make examples-run` maps `API_BASE_URL` to `{envPrefix}_BASE_URL` with a placeholder `{envPrefix}_TOKEN` and runs `cargo run --example quickstart`. The spec runs both with `CARGO_BUILD_JOBS=2`.

## Streaming: binary responses (capability 1 of #114, D118 to D122)

### The transport returns an unread body
Rule: `ApiClient::send_streaming(method, url, headers, body, &RequestOptions)` returns an `ApiStreamResponse` (status, lower-cased headers, a boxed `Stream` of `Bytes` chunks, `into_parts()`, a `Debug` of the status only). The default implementation returns an `std::io::ErrorKind::Unsupported` error whose message is `<type name> cannot stream: it does not implement send_streaming, ...`, so an injected `ApiClient` keeps working for buffered calls and never falls back to buffering. A non-2xx response is returned like any other (open body); `BaseApi` reads up to 64 KiB of it, drops it and raises the typed error with the operation's declared error schemas.
Why: the retries, the 401 replay and the call hook live in `BaseApi` in rust (not in the transport as in java), so the transport method is a plain header phase and `BaseApi` runs one loop for both kinds (`invoke_api_inner(.., stream)` returns a private `Delivered`).
Where: `api_client.mustache`, `api_stream_response.mustache`, `base_api.mustache` (`invoke_api_for_stream`), `default_api_client.mustache`.
Test: `test/default_api_client_unit_test.mustache` (`streaming001` and the transport rows), `test/base_api_test.mustache` (`streaming008`, `012`, `014`, `015`, `017`, `018`, `030`), golden `pet_api_test` (`streaming009`).

### One header phase for both paths
Rule: `DefaultApiClient::dispatch(.., streaming)` merges the headers, builds the request and runs the redirect loop, and returns the `reqwest::Response` with the body unread; the buffered call reads and decodes it, the stream call wraps it. For a stream the end-to-end deadline bounds only the wait for each response's headers (`send_hop` wraps `send()` in `tokio::time::timeout`), and no reqwest per-request timeout is set, because reqwest's would run on through the body. The client-level reqwest `timeout` is no longer set at all: the deadline of `send_request_with_options` already applies it to every request of a buffered call.
Where: `default_api_client.mustache`.

### The body: idle timeout, truncation, cancellation
Rule: `wire_body` turns the response into a `futures_util::stream::unfold` stream that reads with `Response::chunk()` (no reqwest `stream` feature), bounds every read by `idle_timeout` with `tokio::time::timeout` (a stall is `NetworkTimeoutException`) and maps a failed read to `StreamException` (a `NetworkException` wrapper with status 0). A failure is the last item. Dropping the stream drops the response, which aborts the connection. `DefaultApiClient::close()` sets the closed flag and wakes every pending read through a `tokio::sync::Notify`, so a stream blocked on a read ends at once with `ConfigurationException::InvalidState("ApiClient has been closed and can no longer send requests")`. The request asks for the built-in `Accept-Encoding`, without the registered decoders (an event stream asks for `identity`), and a compressed body is decoded as it arrives (`StreamDecoder`, below); an error body of a non-2xx stream is decoded once, bounded by the 64 KiB read.
Why: `chunk()` suffices for a response, so the response path does not use the reqwest `stream` feature (the feature is enabled for uploads, see Streaming: uploads); reqwest `read_timeout` is client-level, would also bound the header wait and the buffered body of every call, and cannot be set on a client the caller supplied, so the idle timeout is the SDK's own. `async-compression` is not added: capability 2 decodes incrementally with the push decoders of the crates already used (`flate2::write`, `brotli::DecompressorWriter`, `zstd::stream::write`).
Where: `default_api_client.mustache`, `transport_options.mustache`, `errors/stream_error.mustache`, `Cargo.toml` (`futures-core`, `futures-util`, `bytes`, tokio `sync`).
Test: `test/default_api_client_unit_test.mustache` (`streaming010`, `011`, `013`, `016`, `019`, `020`, `021`, `022`, `029`, `031`, `032`, `033`).

### Binary operations return `ByteStream`
Rule: `BetterRustCodegen.printStreamReturn` sets `streamsBinary` on `vendorExtensions.op` and rewrites `returnType` to `ByteStream` for an operation whose `streamKind` is `binary`, so every template (operation, trait, `_with_http_info`) says `ByteStream` and `api.mustache` calls `invoke_api_for_stream`. `ApiResult<ByteStream>` has an empty `raw_body`. `read_all` takes `&mut self` (the design said `self`) so a test and a caller can see the stream left closed. `postProcessOperationsWithModels` hands the API templates `hasBinaryStream` (the import is emitted only where used, because an unused import fails `-D warnings`) and `AbstractBetterCodegen.postProcessSupportingFileData` hands the README, SKILLS and the facade test the first such operation (`binaryStreamOperation`).
Where: `BetterRustCodegen`, `api/api.mustache`, `byte_stream.mustache`, `readme.mustache`, `skills.mustache`.
Test: golden `pet_api_test` (the avatar, document and photo rows read their stream), `test/base_api_test.mustache` (`serializationwire018`, `operations012`).

## Streaming: uploads with `BodySource` (capability 3 of #114, D121)

### The type
Rule: `BodySource` (`body_source.mustache`, `pub`, re-exported from the crate root) is a `Clone` value with the constructors `from_bytes(impl Into<Bytes>)` (and `From<Vec<u8>>`, `From<Bytes>`), `from_path(impl Into<PathBuf>)`, `from_factory(|| stream)` (replayable) and `once(stream)` (single use, held in an `Arc<Mutex<Option<..>>>` so every clone shares the one stream), `with_length(n)` for a factory or single-use body, `is_replayable()`, `length()` and `open().await`, which returns the chunks (`Pin<Box<dyn Stream<Item = io::Result<Bytes>> + Send>>`) and the length when it is known. A second `open` of a single-use body fails. `Debug` shows the kind and the length only.
Why: Rust has no overloads, so each source has its own constructor and the length is a builder step; the stream item type is `io::Result<Bytes>`, which is what `tokio::fs` and `reqwest::Body::wrap_stream` speak, so a caller wraps a file, a channel or a socket in one line. A stream passed to `once` is moved into the SDK (ownership), so there is no handle left that the SDK could close; it is dropped when the call ends, and a handle the stream wraps that the caller keeps is left open (`streaming025` tests that).
Where: `body_source.mustache`, `api_client.mustache` (`RequestBody::Source`), `lib.mustache`.

### Streamed multipart file parts (D234)
Rule: a multipart file part, and each element of a list of files, is a `BodySource` in the per-operation options, the type a raw binary body takes. The multipart body is written as pieces: the framing and the text and JSON parts in memory, each file part read from its own source as the body is sent, with `Content-Length` when every part's length is known and chunked otherwise. It is replayed for a retry, a 307 or 308 and the 401 replay only when every file part is replayable; a single-use file part is never retried and a redirect that would resend it raises `Refusing to replay a streamed request body`. A file part takes the field name as its filename.
Why: no file part is held whole in memory, and the twelve SDKs share one file type (owner decision 2026-11-30).
Where: `MultipartFileParts.retype`, `body_source`, `api_client` (`MultipartValue::is_replayable`), `default_api_client`, `base_api`, `readme`, `skills`.
Test: `pet_api_test` (`test_bhv_operations_900_...` against a local recording server), `base_api_test` (retries003, retries006).

### The operation and the transport
Rule: `DecidedBody.retypeStreamedUpload` (before the shared pass, as in java) gives an operation whose body is raw binary the type `BodySource` in every signature, and sets `uploadsBodySource` and `hasBodySource`; `api.mustache` passes it as `InvokeApiParams::source`, `BaseApi` sends `RequestBody::Source` unchanged (no `serialize_body`). `DefaultApiClient::dispatch` keeps the payload as `Payload::Bytes` or `Payload::Source` through the redirect loop and opens a source for every send (`attach_payload`): a known length is a `Content-Length` header on a `reqwest::Body::wrap_stream` body, an unknown one is chunked. The retry loop and the 401 replay of `BaseApi` treat a single-use source like a multipart body (never sent twice, so the first error is the one returned); a 307 or 308 that would resend a single-use body returns `ApiException` with `Refusing to replay a streamed request body` before any buffering; `SseStream::open` takes `single_use_body` and never reconnects such a stream.
Why: reqwest's `stream` feature (a pure feature of a dependency already used) and tokio `fs` and `io-util` are enabled for `Body::wrap_stream` and for reading a file; nothing buffers the body.
Where: `BetterRustCodegen`, `api/api.mustache`, `base_api.mustache`, `default_api_client.mustache`, `sse_stream.mustache`, `cargo_toml.mustache`.
Test: `test/base_api_test.mustache` (`streaming023` to `027`, a raw server that reads the body), `test/default_api_client_unit_test.mustache` (`streaming022`), `sse_stream.rs` (`sse016`), and the exceptions `misc163`, `retries032` and `transport061` are covered by tests, not excepted.

## Pagination (#163, D123, D124)

### The detector is shared, the Rust templates render it
Rule: `AbstractBetterCodegen.populatePaginationDecorators` computes `vendorExtensions.op.pagination` and `hasPagesMethod`/`pagesMethodName`; `BetterRustCodegen.printPagination` adds `paginatorItem` and `paginatorCursor`, from which the templates write `Paginator<Item, Cursor, Body>` (`()` for a `Link` or next URL list, the body being `returnType`), after the shared pass and `postProcessOperationsWithModels` hands the API template `hasPagedOps`, `hasCursorPagedOps` (token or id, which read the cursor of the page), `hasMorePagedOps` (a `has_more` flag is read) and `hasBodyPagedOps` (a next URL in the body is read) (the imports are emitted only where used, because an unused import fails `-D warnings`); `AbstractBetterCodegen.postProcessSupportingFileData` hands the README, SKILLS and the facade test the first paged operation (`pagedOperation`, `pagedGroup`, `hasPagedOperation`). The Options struct is already `Clone`, so there is no `copy()`.
Where: `BetterRustCodegen`, `api/api.mustache`.
Test: `OperationDecoratorTest` (shared).

### `Paginator<T, C, B>`, `Page<T, C, B>`, `PaginationException`
Rule: `paginator.mustache` holds `Paginator` (an `Arc` of a function that opens a fresh `Pin<Box<dyn Stream>>` of pages, so `items(&self)` and `pages(&self)` restart, and both return `impl Stream + Send + Unpin + 'static`), `Page` and the `pub(crate)` constructors (D1031) the generated `_pages` methods call: `of_cursor(start, fetch, items, next, more, path)` for a token, an id cursor, an offset or a page number (`next` reads the cursor of the next page from the decoded page, the cursor that was sent and the number of items received, so an offset or page list computes its next value and cannot repeat; `more` reads the declared `has_more`, `true` when the page declares none, and a token list always passes `true`), `of_link(base_url, fetch, items, path)` for a `Link` list and `of_next_url(base_url, fetch, items, next, path)` for a next URL in the body, both over the shared `of_urls` reader, written as `futures_util::stream::unfold` state machines (no `async-stream` crate), so nothing is read before the first poll and the next request is sent only when the previous page's items are used up. An end is an absent, `None` or empty cursor, a `has_more` that is false, an empty page for an offset or page list, or no `rel="next"` or next URL. A cursor equal to the one just sent (or a `Link` to the page just read, or a foreign origin) is held back: the page it arrived with is delivered and the next poll yields `PaginationException`. Any failure of a fetch ends the stream. `ItemsOf`, `CursorOf`, `MoreOf` and `UrlOf` are `pub(crate)` traits that read the items, the next cursor, the `has_more` flag and the next URL of the decoded page whether the property is `Option` or not (an absent `has_more` does not end a list, an absent or empty URL does) (a model's field type depends on `required` and `nullable`, which the decorator does not carry). `PaginationException` (`errors/pagination_error.mustache`) implements the root trait directly and carries the path without the query. `link_header.mustache` is the crate-private RFC 8288 parser.
Why: `B` is a third type parameter because Rust has no wildcard for `Page::result()`, which is the `ApiResult` of the page; the generated method names all three, so a caller rarely does.
Where: `paginator.mustache`, `link_header.mustache`, `errors/pagination_error.mustache`, `errors/root_error.mustache`, `lib.mustache`.
Test: `test/base_api_test.mustache` (`pagination001` to `032`, a raw server that answers per cursor; `004`, `005`, `006` and `029` read the offset, page, id and next URL styles of the petstore).

### Each page is an ordinary call; a `Link` page replaces the path
Rule: the `_pages` method clones the group struct (`#[derive(Clone)]`, it holds `Arc`s) and the options into a `Fn` closure that returns a boxed future of one `_with_http_info` call (a token page, with `options.<cursor>` set to the cursor of the page) or of one `_prepared_call` pointed at the URL with `BaseApi::send_to`, then `_invoke` (a `Link` or next URL page). Retries, timeouts, redirects, authentication, redaction and per-call options therefore apply to every page. The origin of a next URL is checked against `BaseApi::base_url()` with `same_origin`; an operation with a server of its own is not paged. The `ApiClient` facade trait and the fake of the facade test gain the `_pages` method too.
Where: `api/api.mustache`, `base_api.mustache`, `test/fake_group.mustache`.
Test: `test/base_api_test.mustache` (`pagination007`, `008`, `023`, `027`, `029`).

## Streaming: JSON Lines and server-sent events (capability 2 of #114, D120 to D122, D125)

### The stream method and the types
Rule: an operation with `streamOnly` (decorators `streamsSse` or `streamsJsonLines`, set by `BetterRustCodegen.printStreamReturn`) has no buffered method, no `_with_http_info` variant, in the group, its `Trait` and the fake of the facade test; `api.mustache` emits `<op>_stream(...args, options, [request_content_type,] stream_options: Option<&StreamOptions>)` that calls the same `<op>_invoke` as before, which ends in `invoke_api_for_json_lines::<T>` or `invoke_api_for_sse::<T>`. `streamItem` is the item type (`String` for a plain payload, then the line or `data` is handed over as text, not decoded). `ServerSentEvent<T>` has public fields, `StreamOptions` is a consuming builder with `get_*` readers (`Duration::ZERO` disables the idle timeout), `JsonLinesStream<T>` and `SseStream<T>` are `futures_core::Stream`s with `status_code()`, `headers()`, `close()` and a redacted `Debug`.
Where: `event_stream.mustache` (crate-private `LineSplitter` and `SseParser`, fed chunks of bytes, CRLF split across chunks safe), `server_sent_event.mustache`, `stream_options.mustache`, `json_lines_stream.mustache`, `sse_stream.mustache`, `base_api.mustache`, `api/api.mustache`, `BetterRustCodegen`.
Test: the parser table in `event_stream.rs` (in-crate, the mirror file of the parser: `sse001` to `004`, `014`, `019`, `023`), `json_lines_stream.rs` (`streaming002` to `004`, `801`, the last one a `null` item of either framing), `sse_stream.rs` (`streaming005`, `sse005`, `008`, `009`, `010`, `011`, `016`, `017`, `021`, `022` over a scripted opener), `base_api.rs` (`sse013`), `test/base_api_test.mustache` (`streaming028`, `sse006`, `012`, `020`), `test/default_api_client_unit_test.mustache` (`streaming006`, `007`, `sse007`, `015`, `018` over the raw server).

### The engine
Rule: `SseStream::open` sends the first request (its failure is returned from the operation) and `Engine` reads chunks through an `unfold` stream; each reconnect calls the opener, which `BaseApi` builds from an owned copy of the call (`OperationCall`, so `InvokeApiParams::error_schemas` is `&'static`) and which is a fresh `invoke_scoped_for` (headers and credential built again, the call hook runs again) with `Last-Event-ID` only when the id is not empty. `Cache-Control: no-cache` and `Accept-Encoding: identity` are added unless the caller or the default headers set them. A lost connection is a clean end, a `NetworkException`, `StreamException` or `NetworkTimeoutException`, or, on a reconnect, a 408, 429 or 5xx status; it counts one consecutive failure, reset by an event; a clean end that exhausts the budget raises a `StreamException`. `reconnect_wait` is the server `retry` value, else `Retry-After`, else the delay doubling to 30 s less up to 25% jitter. Any other failure (`ConfigurationException::InvalidState` after `close()`, a 4xx) ends the stream and is the last item.
Where: `sse_stream.mustache`, `base_api.mustache`.

### Incremental decoding (streaming006, streaming007)
Rule: `send_streaming` wraps the wire body in `decoded_body` when `content-encoding` names gzip, deflate, br or zstd (`StreamDecoder` over `flate2::write::MultiGzDecoder`, `ZlibDecoder`, `brotli::DecompressorWriter` and `zstd::stream::write::Decoder`, all pure push decoders, no new dependency); `content-encoding` and `content-length` are dropped from the headers. A body that does not decode is an `ApiException` with the real status and the decoder error as the source, never retried (the headers are past). `RequestOptions::idle_timeout` is the per-call override (`StreamOptions::idle_timeout`). No exception line is needed for `streaming006` and `007`.
Where: `default_api_client.mustache`, `api_client.mustache`.

### D136: the operation error enum

- **Operations return `crate::Error`.** Every operation, `_with_http_info`, `_stream` method and paginator page returns `Result<T, crate::Error>` (issue #113, owner decision). The enum lives in `errors/root_error.mustache` next to the `<Prefix>Exception` marker trait and is re-exported from `errors/mod.mustache` and the crate root. Variants: each named status (`BadRequest` ... `Locked`, `InternalServerErrorException` ... `GatewayTimeout`), `Client`, `Server`, `Api`, one per declared error schema under its class name, `Network`, `NetworkTimeout`, `Stream`, `Serialization`, `Pagination`, `OAuth2Server`, `OAuth2Token`, `OAuth2AuthorizationCode`, `Configuration`, `Other(Box<dyn Error + Send + Sync>)`. Every variant boxes its error, because clippy's `result_large_err` rejects an unboxed `ApiException` in a `Result`.
- **Boundary conversion.** `BaseApi`, `ApiClient`, the `_invoke` helpers and the stream carriers keep the boxed error; the public methods convert with `From<Box<dyn Error + Send + Sync>> for Error`, which downcasts to each SDK type in turn (a boxed `Error` comes back as itself) and puts anything else in `Other`. `From<T>` exists for every SDK error type. `Display` and `source()` are those of the held error, so the source chain is unchanged. `api_error()`, `api_error_kind()`, `is::<T>()`, `downcast_ref::<T>()` and `AsRef<dyn Error + Send + Sync>` replace the removed `<Prefix>ErrorExt` trait; the crate-private `errors::api_error_of` reads a boxed error for `sse_stream`.
- **Docs.** The README Usage paragraph and the SKILLS error section describe the enum, and the SKILLS example matches `Error::NotFound` and `api_error()` instead of walking the source chain. Test: `bhv langrust 078`-`080`, `094` in `test/api_error_test.mustache`; the fakes in `test/fake_group.mustache` return the enum.

### D167 and D168: response media type and typed response headers

- **D167.** A per-call `Accept` header replaces the operation's negotiated Accept list through the case-insensitive `insert_header`, so exactly one Accept goes on the wire; nothing in the transport changed. Test: `operations501` in `test/base_api_test.mustache` (getPetPhoto over the raw server).
- **D168.** `AbstractBetterCodegen.writeResponseHeadersFiles` renders `api/response_headers.mustache` into `src/api/options/<operation>_response_headers.rs` for every operation with `hasResponseHeaders`, and `emitBarrelFiles` re-exports it from the options `mod.rs`; the struct has private `Option` fields, one getter each (`Option<T>` for numbers and booleans, `Option<&str>` and `Option<&[T]>` otherwise) and `from_headers(&HashMap<String, String>) -> Result<Self, SerializationException>`. Test: `headers501` and `headers502` in `test/api/store_api_test.mustache`. D295 gives a 4xx, 5xx or default response that declares headers its own `<Operation><Status>ResponseHeaders` type (`GetMemo404ResponseHeaders`, `GetMemoServerResponseHeaders`), read the same way from the error's headers (tests `headers802` and `headers803`). D294 adds one method per non-primary success media type with different schemas, named `get_pet_photo_jpeg` and `get_pet_photo_png`, which sends only that type in Accept (tests `operations502` and `operations503`).

### D169 and D170: examples and exposed extensions in the doc comments

- **D169, D170.** `api/api.mustache` closes the doc comment of each operation method (and of the stream-only `_stream` method) with its `operationExamples` rows (`<heading> example: <summary>`, the description, then the value in a ```` ```json ```` block like a parameter example) and then its `exposedExtensions` rows (`Extension <name>: <value>`), each group after one blank `///` line; a typed response header's example follows its description in `api/response_headers.mustache`, and `api/options.mustache` renders a parameter's `pluralExamples` on its field once `BetterRustCodegen.completeOptions` passes them (it does not yet).

### D190 to D192: deprecated security schemes, device authorization and HTTP Digest

- D190 (#91): `auth/scheme_authenticator.mustache` adds the deprecated-scheme sentence to the struct doc comment when `schemeDeprecated` (never `#[deprecated]`), and `pub const METADATA_URL: &'static str` (a `toRustStringLiteral` literal; the explicit `'static` avoids the elided-lifetime lint on associated consts) when `hasOAuth2MetadataUrl`. Test: `test_bhv_authscheme_700_...` in `scheme_authenticator_test` (first scheme with a metadata URL, `metadataUrlTest`).
- D950 to D953 (#935, #938, #937, #953): `RequestOptions::credential_origins` and `BaseApi::credential_allowed` (the no-auth sentinel for another origin); `auth/oauth/oauth2_token.mustache` (`OAuth2Token`, `TokenListener`, which returns a boxed future that is awaited under the session lock: a synchronous one would block the executor in a store that does I/O); `set_token_params`, `set_token_listener`, `restore_token` and `revoke_token` on the token manager and the five authenticators, which the scheme wrappers get through `Deref`. The parameters and the listener live in one `TokenSettings` shared by a manager and the managers of its scope sets. A restored expiry stays a `SystemTime` (`TokenExpiry::Restored`), because the clock of the client may be injected after the restore. Cancelling is dropping the future, as for every token request. `restore_token` waits for the session lock, an exchange builds the new session apart and commits it at the end, and a refresh grant is sent with the refresh token held once it is its turn (`revoked` in `TokenManagerInner` refuses it after a revocation). `callers_error` in `base_api.mustache` keeps the 401, or the failure that is retried, when the SDK fails to renew the token, and returns any other error. `Authenticator` is implemented for `Arc<T>`, because the client takes ownership of its authenticator and a sign-out needs a handle to it.
- D1124 (#992): each built-in authenticator holds an `Arc<ChallengeResponder>` (`auth/challenge_responder.mustache`), has its own `set_challenge_callback`, and returns the responder from the hidden trait method `Authenticator::challenge_responder`; a per-scheme newtype and `Arc<T>` delegate it, and `with_scopes` hands the same `Arc` to its view. There is no base type to inherit from, so an authenticator the caller wrote answers no challenge itself: it wraps a built-in one. The second hidden method, `current_credentials`, gives the credentials to send instead; `CombinedAuthenticator` overrides it to swap each part, because `BaseApi` sees a `&dyn Authenticator` and cannot match on its type. The responder keeps its state in a std `Mutex` that is never held across an await and the single flight in a tokio `Mutex<()>` held while the callback runs. Dropping a call drops its run: nothing is remembered, and the next waiter runs the callback. A callback that returns `CancelledException` leaves no outcome either, and one that was replaced while it ran gives nothing (its error still reaches the call that ran it). The callback runs in the scope of a tokio `task_local` that names its responder, so a refused call that it awaits on the client it answers for gets the error of the API instead of waiting for itself; a task that it spawns does not inherit the scope and waits. A returned authenticator whose responder is the same one, a scoped view included, is not kept as given: the call reads its own credentials again, through the view with its scopes. A `Box<dyn Error>` cannot be cloned, so `SharedError::hand_out` (`errors/root_error.mustache`) gives each waiting call a copy of an SDK error, and one shared handle of any other error, which `Error::is` and `Error::downcast_ref` look through; `OAuth2ServerException` and `OAuth2TokenException` are `Clone` for that. `BaseApi::answer_challenge` runs in the send loop, after a 401 before the Digest answer and the renewal, and after a 403 once no retry is made; `answered` allows one replay for all of them. It moves the deadline by the time the callback took and adds the headers the hook changed to `KeptHeaders`, so a later retry leaves them too. A `Refusal` owns what it needs of the response, because a streamed response is not `Sync` and the future must stay `Send`. `auth/auth_server_client.mustache` holds the form encoder order and the RFC 6749 error parser, in a crate-private `post` that `OAuth2TokenManager::post_form` calls; it is in `auth` and not in `auth/oauth`, because that module exists only with an OAuth 2 scheme. Test: `mod challenge_callback` in `test/base_api_test.mustache`.
- D191 (#92): `auth/oauth/oauth2_device_authorization_authenticator.mustache` (`DeviceAuthorization` struct, state error `OAuth2AuthorizationCodeException::DeviceTokenNotPolled`) posts through the token manager's `pub(crate) post_form` and polls through `exchange`; it waits with `tokio::time::sleep` and measures with `tokio::time::Instant`, so the tests use `#[tokio::test(start_paused = true)]` (tokio `test-util` is a dev-dependency only when the spec has the flow) instead of a sleep seam. A per-scheme test module with no test of its own is not emitted (`hasSchemeTests`). Test: `oauth2_token_manager_test` (`test_bhv_authoauthtwodevice_700`-`706`).
- D192 (#89): `auth/digest_authenticator.mustache` answers through the `#[doc(hidden)]` `Authenticator` methods `challenge_authorization` and `accept_challenge` (defaults `None`/`false`, delegated by the scheme wrapper); `base_api.mustache` asks them before sending, in `refresh_request_headers` for a retry and after a 401 (buffered and streaming). MD5 is the `md-5` crate (0.10, beside `sha2` 0.10), a dependency only with `hasDigestAuth`; the cnonce is the random bytes of two v4 UUIDs; the test seam is the `#[doc(hidden)]` `with_cnonce`. Tests: `basic_authenticator_test` (`test_bhv_authdigest_700`-`706` except 702, 703) and `base_api_test` (702, 703).

### Default query, retry decision, retry switch and match_with (D1100 to D1103)
Rule (D1100): `with_default_query` in `base_api.mustache` appends the defaults after the query of the call and before `append_raw_query`; it runs before the Digest answer is computed, because that covers the whole request target. `query_pairs` turns the values of the defaults and of `Client::request` into pairs. Rule (D1101): the closure is kept in `call_hook::ShouldRetry`, a newtype with a `Debug` form, so the options structs keep their derives; `BaseApi::invoke_api_inner` asks it after the budget check and before the headers are renewed, so a refused retry renews no token. Rule (D1102): `RustOperationView.callSettings` prints `max_retries: Some(0)` over the settings of the options. Rule (D1103): `RustModelView.matches` gives every `oneOf` and `anyOf` a `match_with` that borrows. A `oneOf` is an enum, so the compiler checks the arms (`models/union_match.mustache`); an `anyOf` is a struct of `Option` slots that can be empty, so its method returns a `Result` (`models/union_match_retained.mustache`).
Test: `pet_api_test`, `client_test`, `configuration_test` (`options970` to `options973`), `base_api.mustache` (`retries971` to `retries974`), `store_api_test` (`retries976`, `retries977`), `composed_schema_test` (`unions971`).

### The idempotency key, the retry notification and the decode path (D450, D451, D452)
Rule (D450): `TransportOptionsBuilder::idempotency_header(&str)` (getter `Option<&str>`, `None` by default) is an HTTP token or `build` returns `ConfigurationException::InvalidIdempotencyHeader` (`Invalid idempotencyHeader: must be a valid HTTP header name (got '...')`). `ApiClient::idempotency_header()` is a provided trait method (`None`), which `DefaultApiClient` answers with the name unless its own default headers hold it. `BaseApi::invoke_api_inner` puts the key into the one header map every send is made from, before authentication and the hook, so a retry and the 401 replay repeat it, while `DefaultApiClient::dispatch` still makes a new `X-Request-ID` for each send. A retry writes the per-call headers again over the renewed credentials; it writes them as the hook left them, so a key the hook replaced stays replaced. `is_stripped_header` exempts the named header from the word rule on a cross-origin hop, not from `SENSITIVE_HEADER_NAMES`.
Rule (D451): `CallObserver::retry` takes `&mut self`, because `finish` consumes the box, and `RetryInfo<'a>` borrows the error as `CallOutcome<'a>` does (`#[non_exhaustive]`, `delay` a `chrono::TimeDelta`). `CallScope::retrying` is called after the budget check and the renewed headers and right before `clock.sleep`; a panic is caught. Rust runs the replay after a 401 in the same loop and the same retry budget, so the attempts told are counted from the replay (`spent`).
Rule (D452): `decode_path::Tracked` wraps the deserializer of every decode; `Items` and `Entries` record the index or the key when a nested value fails. serde errors hold a text only, and a union decodes its variant with a deserializer of its own, so the steps are kept in a thread-local list while `decode_path::tracking` runs (a decode never awaits). The raw-value token of serde_json is passed through unwatched, because its one-entry map is not in the body. There is one wrapped decode and not a second one after a failure, because each deserializer type compiles every model again. `SerializationException::at` ends the message with the path, and `Display` writes it after the cause. The path is dropped when the body is not well-formed JSON as a whole, because serde_json reads as it goes and may meet a wrong value before the break. Open additional properties are decoded by serde after the declared ones, so they go through `object_serializer::extras`; a base64 list or map decodes each item where it stands. A number a 32-bit float cannot hold is refused by the tracker, so a bare `f32` body or list of them is refused too and not read as infinity. Limit: `serde_json::from_str::<Model>` called directly gives no path.
Where: `transport_options.mustache`, `api_client.mustache`, `default_api_client.mustache`, `base_api.mustache`, `call_hook.mustache`, `decode_path.mustache`, `object_serializer.mustache`, `models/`, `errors/serialization_error.mustache`, `errors/configuration_error.mustache`.
Test: `test/base_api_test.mustache` (retries066, retries067, hooks026 to hooks028), `base_api.mustache` (retries068), `test/transport_options_test.mustache` (retries069), `object_serializer.mustache` (errors206 to errors208).

### The logging call hook (D1123)

`logging_call_hook.mustache` emits `LoggingCallHook::new()` and `with_logger(Arc<dyn Log>)` behind the feature `log`. The pairs are also in the text, because most loggers print no pairs by default.

### Request controls (D960 to D966)
Rule: each operation has one private synchronous `<operation>_prepared_call` that checks the arguments and returns an owned `OperationCall`; the `_with_http_info` method, `_as_request`, `_with_streaming_response`, the stream method and the page fetch all start from it, so a prelude is never written twice, and `<operation>_invoke` sends it. `OperationCall::params` moves its values into the `InvokeApiParams` of one send; an event stream clones the call for every connection. `BaseApi::at_request_url` applies `request_url` at the end of the prelude, and `credential_allowed` decides whether the credential may go to that URL. The page closures clear `request_url` for every page after the first, and `BaseApi::send_to` points a URL page at its link. `invoke_api_inner` takes a `Delivery`: `Unsent` skips the hook and returns the first attempt as a `BuiltRequest`, which is how `build_request` shares every rule of a real call, and `frame_multipart` (the one the transport uses) frames a multipart body as one `BodySource`. The gzipped body is kept beside the plain one, and a 415 drops it. The attempt number is written over at each send unless the hook changed it. `ApiClient` gains only provided methods (`idempotency_header_omitting`, `attempt_header`, `compresses_requests`), so a transport written before D960 compiles, and the omitted names reach it in `RequestOptions::omit_default_headers`.
Why: the arguments of the provided methods carry the omitted names, because a default header of the transport is merged below the hook and would else hold back the header of the SDK. The prelude is synchronous because it holds the borrowed server argument, which is not `Send`. `flate2` is in the shared dependency table, because the browser build compresses too; its default backend is pure Rust. `BuiltRequest` is `non_exhaustive` with a `new`, so a field can be added and a fake can still build one.
Where: `api/api.mustache`, `api/api_prepared_call.mustache`, `api/api_request.mustache`, `api/api_streaming_response.mustache`, `api/api_*_companions.mustache`, `built_request.mustache`, `base_api.mustache`, `default_api_client.mustache`, `body_source.mustache`, `api/options.mustache`.
Test: `test/base_api_test.mustache` (operations960 to 963, options960 to 964, retries960 and 961, streaming960 and 961, transport960 to 962), `test/paginator_test.mustache` (pagination960), `test/transport_options_test.mustache` (retries962).

## A very large specification becomes a workspace

A specification with more than 3000 models is split into crates after its files are written (`RustWorkspaceLayout`, planned by `RustModelChunks`; the option `modelsPerCrate` sets the size). The models go into `crates/models_N`, the modules they read go into `crates/core`, and the SDK crate re-exports both, so every public path is the one a single crate has. A model file is moved as it is. Anything a model reads from the SDK crate must be in the core, so a new top-level module that a model names with `crate::` moves there on its own; a trait and the types it is implemented for must stay in the same crate (see `errors/api_error_info`). Decision D300.
