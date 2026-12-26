# Elixir SDK generator

The `elixir-plus` generator (`BetterElixirCodegen`) emits a Mix project: a `lib/<package>/` tree of one module per API group, model, error and authenticator, plus `mix.exs`, `.formatter.exs`, `.credo.exs`, a `Makefile`, `README.md`, `SKILLS.md` and an ExUnit suite under `test/`. The HTTP stack is Req (`{:req, "~> 0.5"}`, which sits on Finch and Mint), not a hand-rolled client; JSON is Jason, with optional Brotli. The test runner is ExUnit with ExCoveralls and `junit_formatter`, and the containerised fixtures use `testcontainers`. The floor is Elixir `~> 1.17` (`mix.exs`), the specs run on `elixir:1.19-alpine`, and the lint gates are `mix compile --warnings-as-errors`, `mix credo --strict`, Dialyzer (flags in `mix.exs`) and `mix format --check-formatted`.

## Read first

- Shared cross-language rules: [`../AGENTS.md`](../AGENTS.md)
- Repository root: [`../../../../../../../../../AGENTS.md`](../../../../../../../../../AGENTS.md)
- Codegen class: [`BetterElixirCodegen.java`](BetterElixirCodegen.java)
- Templates: [`src/main/resources/templates/elixir/`](../../../../../../../resources/templates/elixir/) (its pointer file leads back here)
- Spec classes: `src/spec/java/io/github/mridang/codegen/spec/elixir/` (`ElixirSpec` holds the image and cache environment; `ElixirClientSpec`, `ElixirLintingSpec`, `ElixirFormattingSpec`, `ElixirReservedWordsSpec`)
- Golden: `src/spec/resources/generated/elixir/`
- Reserved words: `src/main/resources/reserved-words/elixir.txt`

## Layout

| Path | What lives there | Edit this to change |
| --- | --- | --- |
| `BetterElixirCodegen.java` | the default-value rules the descriptor cannot hold (listed below), supporting-file list (`planFiles`), OAuth wrapper rendering, escaping, Mustache lambdas | file names, identifier casing, default literals, string escaping, which tests are emitted |
| `ElixirModelDescriptor.java` | the model descriptor: casing, reserved words and their escape, scalar and container typespecs, enum raw types, literal and default forms, field order, the model directory | model names, model typespecs, model default values |
| `templates/elixir/errors/*.mustache` | one module per error type (`ApiException`, status errors, `NetworkException`, `NetworkTimeoutException`, `SerializationException`, `OAuth2ServerException`, `OAuth2TokenException`, the root `<Prefix>Exception`) | error classes and their rendering |
| `templates/elixir/auth/`, `auth/oauth/` | one authenticator per scheme kind, the OAuth2 token manager (an Agent), OIDC discovery | auth, token handling |
| `templates/elixir/call_hook.mustache`, `call_info.mustache`, `call_outcome.mustache`, `retry_info.mustache`, `call_hook_recipe.mustache` | The call hook behaviour with `chain/1`, the `CallInfo`, `CallOutcome` and `RetryInfo` structs (one module per file) and the OpenTelemetry recipe partial the README and `test/call_hook_recipe_test` both include | Hook surface, recipe text |
| `templates/elixir/transport_options.mustache`, `default_api_client.mustache`, `client.mustache`, `configuration.mustache` | transport settings, the Req-backed client (proxy, TLS, redirects, deadlines, decompression, multipart), the facade, `Configuration.new/1` | transport options, redirect and timeout behaviour |
| `templates/elixir/byte_stream.mustache`, `api_stream_response.mustache`, `stream_body.mustache`, `errors/stream_error.mustache` | `ByteStream` (the binary response carrier), `ApiStreamResponse` (the transport result with an unread body), `StreamBody` (the process that owns an open body), `StreamException` | streaming types |
| `templates/elixir/base_api.mustache`, `value_serializer.mustache`, `object_serializer.mustache`, `header_selector.mustache` | request building, parameter styles, JSON encode and decode | wire encoding and decoding |
| `templates/elixir/api/api.mustache`, `api/options.mustache` | one module per API group, the per-operation options structs | operations and their signatures |
| `templates/elixir/models/model.mustache`, `models_module.mustache` | structs, typespecs, oneOf/anyOf builders, discriminator dispatch | models |
| `templates/elixir/test/*.mustache` | the ExUnit suite emitted into every generated SDK | tests |
| `readme.mustache`, `skills.mustache`, `mix_exs.mustache`, `dev_dependencies.mustache` | README, SKILLS.md, the manifest and the generator-owned list of test dependencies | docs, dependencies |

## Model descriptor

`ElixirModelDescriptor` holds every model decision that is data, and the shared `model` package decides the models from it: names and casing, reserved words and the `_` escape, the scalar and container typespecs, the set form `MapSet.t({0})`, the decimal number, enum raw types, the `+0.0` zero float, the default forms (`nil`, `:member`, `~D[...]`, lists, `MapSet.new`, maps), the discriminator default on each variant, how a type annotation names a struct or a nested enum (`annotations`), the names `ObjectSerializer` needs for a binary, UUID, URI or decimal string (`runtimeScalar`) and the `lib/{packageName}/models` directory. `models/model.mustache` reads only the decided view (`vendorExtensions.decided`) for every model decision; what it still reads from the codegen model is documentation text and names (`classname`, `description`, `isDeprecated`, `externalDocumentation`, plural examples). Change a model decision in the descriptor or the shared package, not in `BetterElixirCodegen`.

`models/model_fieldless.mustache` writes a schema that only renames another one, which has no decided view.

These runtime facts stay in `BetterElixirCodegen` because they compute a value and are not data:

- `formatDateTimeDefault` writes a UTC sigil, or a `%DateTime{}` struct when the value has an offset, which a format string cannot choose.
- `formatModelDefault` needs the module name of the generated SDK, which is known only at run time.
- `toModuleTypespec` writes the typespecs of operation parameters and return types with the same module name.
- The descriptor's `stringReplacement` escapes the `#{` interpolation opener in every enum string literal, in models and operations alike.

`models/model.mustache` prints `memberWireToken` (the `enumWireToken` hook), which percent-encodes the wire value of an inline enum member inside the `Enum<name=wire>` text of `openapi_types/0`, so a quote, a separator or `#{` in a value cannot break the descriptor that `ObjectSerializer` parses. It is the format of this SDK's runtime and decides nothing about the model.

Derives, boxing and the union shape do not apply. Elixir is dynamic: a struct has no derive list, a recursive field needs no box, and a oneOf is a typespec union that `models/model.mustache` writes.

## Idioms (deliberate differences from the other eleven)

| Topic | What Elixir does | Why |
| --- | --- | --- |
| Construction | `Configuration.new/1` and `TransportOptions.new/1` take a keyword list; there is no builder (`default/0` mirrors the other languages' default configuration) | Data is immutable and there are no mutable objects to chain. |
| Receiver | The api struct is the first argument of every operation | No instance methods. |
| Optional arguments | Trailing optional arguments (server override, content-type selector, refresh URL) fold into one `opts` keyword list, validated with `Keyword.validate!` | Function arity and keyword lists are the language's way to take options. |
| Required operation options | A missing required option raises `ArgumentError` at call time; options structs do not use `@enforce_keys` | `@enforce_keys` would raise a `KeyError` when the struct is built, so the error would differ from the other SDKs. |
| Error hierarchy | No inheritance: `api_error?/1`, `client_error?/1`, `server_error?/1` and one predicate per status error (`not_found?/1`) are the is-a predicates, `exceptions/0` lists the hierarchy for `rescue` clauses, and the error generated for a declared error schema names the errors above it in `__ancestors__/0`, which `ApiException.specialises?/2` reads. An operation passes its own `%{status => error module}` map to `ApiException.from_response/4`; `retryable?/1` and `request_id/1` take any error of the family | Exceptions are plain structs. |
| Union models | oneOf/anyOf `build` returns the matched variant (anyOf may return an `AnyOfComposite` struct); there is no wrapper object, so `actual_instance`/`matched_instances` are module functions | Elixir has no wrapper class to hold a value. |
| Call hook | A behaviour (`start/2`, `finish/2` and the optional `retry/2`, D451) or `{module, opts}` (`start/3`); `start` returns the headers to send and an opaque state for `finish`, and a `nil` state means no observer; the hook goes in through the `call_hook:` option of `Configuration.new/1`, `Client.new/4`, `with_token/4` and `with_authenticator/3` | Data is immutable, there is no builder and no object to hold state between the two calls. |
| Authenticators | A behaviour plus `__using__/1`; the token manager is an Agent started by `start_link/1` and stopped by `Client.close/1` (optional `close/1` callback); `NO_AUTH` is a unique atom | OTP conventions; no implementation inheritance. |
| Sync only | One `get_auth_headers`, no async variant | The HTTP client is synchronous. |
| Bang names | `vendorExtensions.ex.bangName` and `streamBangName` (`ElixirOperationBlocks`) name the functions that raise; `vendorExtensions.op.streamMethodName` is the operation id and `_stream` | A trailing `!` is the Elixir idiom. Templates print the value and never glue it. |
| Binary and `format: number` | `format: binary` is raw bytes for a request body and a `ByteStream` (an `Enumerable` of binaries) for a response; bare `number` is the native `float()`; `format: decimal` is `Decimal.t()` from the `decimal` package (D135): `deserialize/2` reads the text with Jason's `floats: :decimals` and every non-decimal target turns a `Decimal` back into a float (`floats/1`), a number decimal is written as a `Jason.Fragment` in plain notation and a string decimal (descriptor `DecimalString`) as a JSON string | Erlang floats are IEEE-754 doubles, and the standard library has no decimal. |
| uniqueItems | Held as a `MapSet`, written sorted (S6) | A `MapSet` over 32 members iterates in hash order, so it is always sorted. |
| Secrets in structs | Structs are transparent maps; the authenticators mask secrets through `defimpl Inspect` | There is no private field. See "Inspect bypass" below. |
| Deprecation | Deprecated operations carry `@deprecated`; deprecated model fields get a `**Deprecated field**` note in `@moduledoc` | `@deprecated` attaches to functions only, not struct fields. |

## Settled decisions (do not re-open in review)

The cross-language rules live once in the shared file; each entry says how Elixir realises one. "Intended" in a Rule line means the decision is agreed but I could not confirm it in the templates at the time of writing, so a reviewer should treat the template as the thing to fix, not the decision as the thing to debate.

### Cross-language decisions of the 2026-11-16 session (S1 to S16)

Rule: Elixir follows the shared decisions S1 to S16 (strict containers, content parameters, schema constraints, allOf discriminator, required plus nullable, uniqueItems order, cancellation, parameter order, injected transport, dependencies, out-of-scope list, test speed, scope order and ASCII-blank keys, secrets redaction, timeouts) and the entries below state the Elixir realisation of each. Why: one reading for all twelve. Where: see each entry. Test: see each entry.

### allOf with a discriminator flattens into each struct (S4, 2026-11-16)

Rule: intended. Each subtype is a flat struct; the base module carries a dispatch function that reads the discriminator, and a behaviour declares the shared accessors. A model reused in two unions is never re-parented. Why: structs cannot inherit; a class-style parent was rejected. Where: `models/model.mustache`, `BetterElixirCodegen` (`setsDiscriminatorDefaultOnChildren` already fills the discriminator default on subtypes). The base module's `build/1` dispatches a payload to the subtype its mapping names (`hasChildren` plus `discriminator` gate it), and `ObjectSerializer.convert_to_type/2` routes to it. The shared behaviour for accessors is not in the template yet. Test: `test/composed_schema_test.mustache`.

### Required plus nullable (S5, D66, 2026-11-16)

Rule: a required, nullable property must be present when decoding (missing is a `SerializationException`), an explicit `nil` is kept, and encoding always writes the key. Why: the key and its value are separate facts. Where: `models/model.mustache` (`required_fields/0` for required non-nullable keys, `required_nullable_fields/0` for key presence only). Test: `test/composed_schema_test.mustache`, `test/object_serializer_test.mustache`.

Query side (D98): the Options typespec is `T | nil`; struct fields default to `nil` whether required or not, so an omitted key and an explicit `nil` both send the key with an empty value.

### Content parameters use the SDK serializer (S2, 2026-11-16)

Rule: a `content: application/json` parameter in query, header, path or cookie goes through `ObjectSerializer.serialize/1`, never `Jason.encode!`. Why: identical bytes in all twelve. Where: `api/api.mustache` (`vendorExtensions.decided.queryContent` branches in each location). Test: `test/value_serializer_test.mustache`, `test/base_api_test.mustache`.

### Schema constraints are not enforced (S3, 2026-11-16)

Rule: `pattern`, length, range, `multipleOf` and item-count keywords are not checked by the client; the model layer checks only that required properties are present and values have the declared type. The README section "Schema constraints" says so. Why: Elixir structs and typespecs carry no constraints, and the server owns validation. Where: `readme.mustache`. Test: README text only; no behaviour to test.

Opt-in validation (D189): `Configuration.new(validate_constraints: true)` (struct field, default false); the validator is `{{moduleName}}.ConstraintValidator` in `constraint_validator.mustache` (`@moduledoc false`), called first in `BaseApi.invoke_api_for_result/12`; it matches the model struct exactly and raises `ArgumentError`; a pattern is compiled with `Regex.compile/2` (`"u"`) at check time and skipped when it does not compile. `BetterElixirCodegen.constraintHelperUse` sets the `elixirConstraintHas*` flags so an unused private helper is never emitted (`--warnings-as-errors`). Test: `test/api/store_api_test.mustache` (`bhv models 706` to `709`).

### uniqueItems arrays are written sorted (S6)
Rule: a set of strings is written in code point order and a set of numbers in numeric order, whatever order the members were added in; the README says so and promises nothing for other members.
Why: equal sets must give equal bytes in all twelve; the rule and its history are in S6 of the shared file.
Where: `sorted_members/1` in `object_serializer.mustache`, `readme.mustache`.
Test: catalogue ids `misc111` and `serializationobject015`.

### Cancellation is a CancellationToken (S7, D202)

Rule: `<Root>.CancellationToken` (`new/0`, `cancel/1`, `cancelled?/1`) is an `:atomics` reference, so it needs no process and every process that holds it sees the cancel. A call takes it as the `:cancellation_token` option of its `opts` (validated with the other per-call settings by `BaseApi.call_settings/2` and every `Keyword.validate!` list, and carried to stream reconnects by `EventStream.request_options/3`); `TransportOptions.new(cancellation_token: token)` stores a client-level one, and `DefaultApiClient` merges the two, so either cancels the call. With a token the request runs in a task that `CancellationToken.await/3` watches every 10 ms; a cancel kills the task (closing the connection) and raises `Errors.CancelledException`, and the streaming hop polls the tokens while it waits for the headers; the tokens then go into the `StreamBody` owner, which checks them on every read and every 10 ms while a read waits, so a cancel while the body is open (the client-level token included) aborts the connection and the next read raises `CancelledException` (`ByteStream.read_all/1` returns it as `{:error, error}`). A token already cancelled is refused by `BaseApi.attempt` before the request is built (so before any token request), by the retry wait, and by `send_request/6` and `send_streaming/6`. `BaseApi.run_api_call` turns a raised `CancelledException` into `{:error, error}` after the hook's `finish`, like every other failure of a call; the bang form raises it. `CancelledException` is not in the `ApiException` family or `errors/0`, `with_transport_errors/1` never wraps it, and it is never a `NetworkTimeoutException`. The authenticator behaviour has the optional callback `auth_headers/2`, called with `[cancellation_token: token]` (the call's, else the client's) when defined; the OAuth2 and OpenID Connect authenticators define it and pass the token to `OAuth2TokenManager.get_access_token/5` as `:cancellation_token`, whose token request (inside the Agent, single flight) is cancelled through the same transport, and a cancelled refresh is raised without the fallback grant. Ending the calling process still cancels a call (transport060, 083, 084, misc262). Why: D202 asks for a per-call and a client-level handle in every SDK; a process exit cannot be given to a call as a value, refused before it starts or handed to an authenticator, and an `:atomics` handle needs no lifecycle. Where: `cancellation_token.mustache`, `errors/cancelled_error.mustache`, `default_api_client.mustache`, `stream_body.mustache`, `byte_stream.mustache`, `base_api.mustache`, `transport_options.mustache`, `authenticator.mustache`, `auth/oauth/*.mustache`, `api/api.mustache`, `event_stream.mustache`. Test: `test/default_api_client_unit_test` (bhv transport 068, 069, misc 153, streaming 800), `test/base_api_test` (bhv misc 035, 061, 152), `test/transport_options_test` (bhv misc 135), `test/oauth2_token_manager_test` (bhv auth 013, 027).

### Parameter order (S8, owner confirmation pending)

Rule: required arguments come first and everything optional (server, content type) travels in the trailing `opts` keyword list, with or without security, so adding security never moves an argument. Per-operation auth rides in the options struct, not in `opts`. Why: keyword options are the Elixir idiom for what the other languages order positionally. Where: `api/api.mustache`. Test: `test/base_api_test.mustache`.

### Injected transport is Req options (S9)

Rule: `TransportOptions.new(req_options: [...])` accepts any `Req.new/1` options (a custom `:adapter` or `:plug`); the SDK's own settings win and are merged key by key. Passing `:connect_options` or `:finch` together with `proxy`, `ca_cert_path` or `verify_ssl: false` raises `ArgumentError`. Why: Req is the standard HTTP client object here, and a silent override of the SDK's proxy or TLS settings is worse than a failure. The SDK never starts or stops the global Finch pool, so there is nothing of the caller's to close. Where: `transport_options.mustache`, `default_api_client.mustache` (`merge_req_options`). Test: `test/transport_options_test.mustache`, `test/default_api_client_unit_test.mustache`.

### Dependencies (S10)

Rule: Req, Jason, Mime and an optional Brotli are the runtime dependencies. A pure-Elixir library or a version bump is acceptable; a dependency that needs a native binary is not. Why: the cross-language rule, applied here. Where: `mix_exs.mustache`, `dev_dependencies.mustache`. Test: the generated suite fails with a message naming `DEV-DEPENDENCIES` when a test dependency is missing from `mix.exs`.

### Out of scope (S11, issues #53, #70, #78, #88, #90)

Rule: callbacks and webhooks, XML bodies, Link Objects and mutual TLS are not generated, and the README says so. Why: closed backlog issues. Where: `readme.mustache` (the "Not supported" section names webhooks and callbacks, `dependentRequired` and SOCKS; the XML, Link Object and mutual TLS lines landed in batch 6). Test: none.

### Scope order, UUID case, blank keys, error cause (S14)

Rule: OAuth scopes keep the spec's declared order (the wrapper test in `oauth2_client_credentials_authenticator_test.mustache` sorts them today, so it cannot see order; assert the unsorted list); uuid is written lowercase and validated (`encode_uuid_param`); an API key or bearer token is blank only when empty or ASCII whitespace (intended: the templates still use `String.trim/1`, which strips Unicode whitespace); `ApiException` accepts a `:cause`. Why: shared decision. Where: `auth/api_key_authenticator.mustache`, `auth/bearer_authenticator.mustache`, `errors/api_exception.mustache`, `AbstractBetterCodegen` (scope order). Test: `test/api_key_authenticator_test.mustache`, `test/bearer_authenticator_test.mustache`, `test/api_exception_test.mustache`.

### Secrets are redacted (S15)

Rule: `inspect/1` of `TransportOptions` shows the proxy password and every sensitive default header (`Authorization`, `Proxy-Authorization`, `Cookie`, anything containing key, token or secret) as `***`; the authenticators mask their secrets through `defimpl Inspect`. Why: logs must not leak credentials. Where: `transport_options.mustache` (`redact_proxy/1`, `redact_headers/1`), `auth/**`. Test: `test/transport_options_test.mustache`, the authenticator tests.

### Timeouts, redirects, proxy and CA validation (S16)

Rule: `timeout` is one end-to-end budget: the deadline is fixed once and every redirect hop spends what is left, enforced by running each hop in a `Task` and shutting it down on overrun. `ca_cert_path` is validated whenever it is set, even with `verify_ssl: false`. A caller-supplied stream or file handle is never closed by the SDK. `timeout <= 0` is rejected with `Invalid timeout: must be a positive number of milliseconds (got N)` (`nil` still means no timeout). Moving proxy validation to `build()` has no Elixir meaning (there is no builder); it is checked in `new/1`. Why: Req's `:receive_timeout` is per chunk and resets on every packet, so it cannot bound a slow trickle. Where: `default_api_client.mustache` (`do_request_with_redirects`), `transport_options.mustache`. Test: `test/default_api_client_test.mustache`, `test/transport_options_test.mustache`.

### No ambient proxy, caCertPath pins, SDK proxy credentials survive redirects

Rule: no proxy unless `TransportOptions.proxy` is set; `ca_cert_path` replaces the system trust store; the SDK's own `Proxy-Authorization` is built into the connection options and is not stripped on a cross-origin redirect. Why: one transport rule for all twelve. Where: `default_api_client.mustache` (`request_options`, `proxy_request_options`), `transport_options.mustache`. Test: `test/default_api_client_test.mustache`. The template does not pass `proxy: :none` and relies on Req not reading the environment; that was not re-verified.

### 429 error and redirect methods

Rule: HTTP 429 maps to `TooManyRequestsException` (a `ClientException`, listed in `ApiException.from_response/3`, `ClientException`, the root error list and the README-style docs). Redirects follow RFC 9110 section 15.4 through `DefaultApiClient.redirect_method/2`: 307 and 308 keep the method, 303 turns everything but HEAD into GET, 301 and 302 turn only POST into GET. Content cookies are `URI.encode(..., &URI.char_unreserved?/1)` of the serializer JSON, which is already the shared unreserved set. Why: one rule for all twelve. Where: `errors/too_many_requests_error.mustache`, `errors/api_exception.mustache`, `default_api_client.mustache`. Test: `test/api_exception_test.mustache`, `test/default_api_client_unit_test.mustache`, `test/value_serializer_test.mustache`.

### Header injection is case-insensitive

Rule: `User-Agent` and `X-Request-ID` are injected only when no header of any casing is already present; the caller's header always wins. Why: HTTP field names are case-insensitive. Where: `default_api_client.mustache` (`has_header?/2`). Test: `test/default_api_client_unit_test.mustache`.

### OAuth token handling

Rule: a token request runs inside the token manager's Agent, so every other call on that Agent goes through `read/2` or `write/2`, which wait with `:infinity`; the default five seconds would exit the caller of a call that only waits (test `langelixir096`). the OIDC authenticator starts its token manager in `new/6` and hands it to every delegate, so a rediscovery keeps the session and a token can be restored before the first discovery; a restored expiry is kept as `{:wall, ms}` and compared with the wall clock, every other one is monotonic; a refresh grant takes the refresh token held when its turn in the Agent comes, and none after a revocation; the state is a struct whose Inspect form leaves the secrets out, because a crash report prints it; the token listener runs inside the Agent and whatever it raises, throws or exits with is raised again in the caller; a refresh carries client authentication through `get_access_token/5` with a `:refresh_url` option; `exchange/4` replaces the session only on success and restores it on failure; an empty implicit-flow token counts as unset; the token body and authorize URL use one fixed key order and drop an empty `state`; OIDC always requests `openid`. Still intended and not in the templates: the single-flight discovery fetch, the one-year ceiling and decimal grammar for `expires_in`, and the canonical message `Must call exchange_code() before making API requests` (the template word differs). Why: shared OAuth contract. Where: `auth/oauth/*.mustache`. Test: `test/oauth2_token_manager_test.mustache` and the per-flow authenticator tests.

### Error messages

Rule: landed in batch 6. One wording set for token and discovery errors (`Token response is not valid JSON` versus `... is not a JSON object`), serializer errors (`Failed to serialize object to JSON: <detail>`, `Failed to deserialize JSON: <detail>`), redirect refusals (capitalised canonical strings), `Response headers: <compact JSON, sorted keys>`, use after close (`ApiClient has been closed and can no longer send requests`, a `RuntimeError`), and real response headers on every `ApiException` raised for a response that arrived but was unusable. Pinned by tests in `api_exception_test`, `object_serializer_test`, `oauth2_token_manager_test`, `default_api_client_test` and `default_api_client_unit_test`. Why: byte-identical messages across twelve. Where: `default_api_client.mustache`, `object_serializer.mustache`, `errors/api_exception.mustache`, `auth/oauth/*.mustache`. Test: `test/api_exception_test.mustache` (add table rows for the exact rendering).

### Response bodies: binary, byte, non-JSON

Rule: a `format: binary` return is raw bytes, never JSON-parsed; `format: byte` follows the JSON path with one strict base64 decoder; a non-JSON success Content-Type returns the text for a `String.t()` return and raises `SerializationException` otherwise. The strict final clause landed in batch 6 (`String` and `String.t()` returns keep the text). Why: one rule per Content-Type class. Where: `base_api.mustache`, `api/api.mustache`. Test: `test/base_api_test.mustache`.

### Request bodies: binary, multipart, form

Rule: a binary body is sent verbatim under any selected content type (`{:raw_body, bytes}`); multipart scalar parts, including `DateTime`, `Date`, `Time` and `Duration`, are plain text parts built with `ObjectSerializer.stringify` and only a map or model becomes a JSON part; a form-urlencoded field that is a map or nested list raises `SerializationException` (`ensure_form_scalar!`). Query, form and multipart order follows spec declaration order through lists of `{key, value}` tuples. A form-urlencoded field whose Encoding Object declares `style` or `explode` (`formStyled`, D165) is serialized in the operation with `ValueSerializer.serialize_styled/7` as a query value and then form-encoded (`a b|c` is `a+b%7Cc`). A multipart field whose Encoding Object declares a part Content-Type or fixed part headers (`partEncoded`, D166) is wrapped by `ValueSerializer.encoded_part/3` (`{:encoded_part, value, content_type, headers}`); `DefaultApiClient.build_multipart_body/2` writes the declared Content-Type in place of its own and the headers after it, every other consumer sees the plain value, and a declared multipart subtype such as `multipart/mixed` keeps its subtype on the wire. A part whose Encoding Object lists several types takes the caller's pick through `ValueSerializer.part_content_type/3` (D297), which checks it against the list or range and raises `SerializationException` otherwise; a part header with no fixed value takes the caller's value through `ValueSerializer.part_headers/3` (D298), sent after the fixed headers and refused when it holds a control character. Both are plain calls made by the operation; when unset, the wire bytes are unchanged. Why: no per-language repr of nested values on the wire. Where: `base_api.mustache`, `default_api_client.mustache`, `api/api.mustache`. Test: `test/base_api_test.mustache` (`serializationwire502` to `serializationwire509`), `test/default_api_client_test.mustache`.

### Encoding: allowReserved, percent-encoding, path dots

Rule: query and form encoding keeps only `A-Za-z0-9-._~` literal; a path value of exactly `.` or `..` is rejected before dispatch (`ArgumentError`); `format: byte` parameters are base64-encoded (`encode_base64_param`). Narrowing `allowReserved` to the RFC 3986 query set and expanding a `MapSet` like an array are intended, not confirmed. Why: shared encoding contract. Where: `value_serializer.mustache`, `base_api.mustache`, `object_serializer.mustache`. Test: `test/value_serializer_test.mustache`, `test/base_api_test.mustache`.

### Models: decode, defaults, equality

Rule: `readOnly` and `writeOnly` have no wire effect and appear as a `Read-only` or `Write-only` note in `@moduledoc`; an inline enum atom outside the declared values raises `SerializationException` on encode; required properties are checked on decode; a required property with a default is filled when absent; the declared value wins over a colliding `additionalProperties` key. Untyped struct fields and wrong-typed scalars are still not validated on construction. Why: shared model contract. Where: `models/model.mustache`, `object_serializer.mustache`. Test: `test/object_serializer_test.mustache`, `test/composed_schema_test.mustache`.
Rule: an inline enum atom is matched by its member name before its wire text when it is encoded, so `:asc` of `Enum<asc=ASC,desc=DESC,asc2=asc,desc2=desc>` writes `ASC` and not `asc` (the wire text of `asc2`). A string value is matched by wire text first. Why: a member name and another member's wire text can be equal when values differ only by case. Where: `object_serializer.mustache` (`sanitize_field_value`). Test: `BetterElixirCodegenTest` and the round-trip in `test/object_serializer_test.mustache`.

### Per-operation servers

Rule: one module per server variable per operation, named `<Variant><Var>` only where a name repeats across variants; the typed server variants validate enum values in `url/1`; the `:server` option exists only on operations that declare `servers:` and resolves through the variant's own `url/1`. Why: one type per variable, no dead variant modules. Where: `api/api.mustache`, `BetterElixirCodegen.enrichOperationServers`. Test: `test/server_variable_test.mustache`.

### Per-call raw query (D208)
D208: `raw_query` is a field of every `<Operation>Options` struct and a key of the trailing `opts` keyword list (and of `EventStream.request_options`); `BaseApi.call_settings/2` validates it and raises `ArgumentError` before any request, and `build_request` appends it verbatim after the encoded query (`append_raw_query/2`); a page URL from a `Link` header or the body drops it.

### Undocumented fields and endpoints (D405)
D405: `raw_body` is a field of every `<Operation>Options` struct and a key of the trailing `opts` keyword list (a map with string keys, or a list of `{name, value}` pairs when the order matters; a map is sent in key order, as Elixir maps have no insertion order); `BaseApi.call_settings/2` normalizes it to the list of pairs, `check_raw_body!/3` refuses it with `ArgumentError` ("rawBody can only be added to a JSON object body") before anything is built or sent when the body is not a JSON object (a form, multipart, binary or array body), and `build_request` merges it through `ObjectSerializer.serialize_with_extras/2` into the ordered JSON tree the serializer wrote (a key of a documented property replaces its value in place, any other is added at the end), so the documented properties keep their bytes; with no body the pairs are the whole body under `Content-Type: application/json` unless the caller set one. `Client.request/7` (`request(client, method, path, query \\ nil, headers \\ nil, body \\ nil, options \\ nil)`) calls `BaseApi.request/7`, which validates the method, path, query and options (`ArgumentError`, canonical texts from `undocumented`), then runs `invoke_api_for_result` with the operation id `request`, the path as URL template, the client's authenticator and the pseudo return type `"term()"`, which `decode_success_body` reads as untyped JSON (`data` is nil unless the answer is JSON with a body). `RequestOptions` is a struct (`timeout`, `max_retries`, `cancellation_token`); a keyword list with the same keys is accepted. The `Client` struct gained `config` to build the state. Test: `test/api/pet_api_test` (options802 to options805), `test/client_test` (options806 to options813).

### Identifiers, enum literals, reserved words

Rule: a digit-leading name gets the letter `n` before casing; model names that collide with SDK module names take the `Model` prefix; enum string literals escape the quote, backslash and the interpolation opener `#{` (written `\#{`); text that lands in an interpolating heredoc goes through `escapeUnsafeCharacters`. Dropping the escape for `and`, `or` and `not` is intended only if they compile as struct keys under `--warnings-as-errors`; that was not verified. Why: generated source must evaluate to exactly the spec's bytes. Where: `ElixirModelDescriptor` (`stringReplacement`), `BetterElixirCodegen` (`escapeUnsafeCharacters`, `toHeredocText`), `models/model.mustache`, `reserved-words/elixir.txt`. Test: `ElixirReservedWordsSpec`, `ElixirFormattingSpec`.

### A call hook around every call; OpenTelemetry as a recipe (#158, #108)

Rule: `Configuration` carries one optional hook (`call_hook`, also the `call_hook:` option of `Client.new/4`, `with_token/4` and `with_authenticator/3`). `BaseApi.run_api_call` starts it from `build_request`, right after the authentication headers and `TraceContextUtil.inject_trace_context/1` (so the first attempt's `Authorization` is visible to `start`) and before the body is encoded, once per call (`op` and `op_with_http_info` are one call, and the transport's retries and the 401 replay are inside it), and finishes it from one `try` around the whole call, so a returned error, a raised exception, an exit and a throw are all observed and then returned, raised or exited as before. Every outcome carries `duration`, the time on the client's clock from the start of the call to its end (D232): `apply_call_hook/3` reads that clock once `start_one` has returned and keeps it with the observer in the process dictionary (`started`), `call_duration/1` reads the end before `finish` runs on each exit path, and `CallInfo.clock` is the same clock. The recipe reads `outcome.duration` and has no clock option. A call that ends with an exit or a throw reports `{:exit, reason}` or `{:throw, value}` as its error, which the recipe calls `cancelled`; a timeout is the `NetworkTimeoutException`, and a decode failure is the `SerializationException` with the status that arrived. `operation_id` (`operationIdOriginal`, else `operationId`) and `url_template` (`path`) come from the operation as `Keyword.put(call, :operation, {id, template})`, passed through `lambda.elixirString`. An error from `start` propagates, one from `finish` is swallowed. The hook's state lives in the process dictionary under a per-call reference, because the request is rebuilt inside the retry loop; what the hook changed is kept as a delta and put back on every rebuild (the hook wins) and on the replay (the fresh credentials win over a hook header of the same name). There is no adapter: the metrics API is experimental (`opentelemetry_api_experimental`, 0.x), so the README "Hooks and telemetry" section shows the `TelemetryCallHook` recipe, printed from `call_hook_recipe.mustache`, which `test/call_hook_recipe_test` includes too.
Why: one hook is the only seam for editing, observing and tracing in all twelve; the core has no OpenTelemetry in the hook types; a recipe that is tested like code cannot drift from its README text.
Where: `base_api.mustache`, `api/api.mustache`, `configuration.mustache`, `client.mustache`, `call_hook.mustache`, `call_info.mustache`, `call_outcome.mustache`, `call_hook_recipe.mustache`, `readme.mustache`, `skills.mustache`, `BetterElixirCodegen` (`elixirString`).
Test: `test/base_api_test` (bhv hooks 001-019 and 021), `test/api/pet_api_test` (bhv hooks 009 through a real operation), `test/call_hook_test` (bhv hooks 020), `test/configuration_test`, `test/client_test`, `test/call_hook_recipe_test` (bhv telemetry 001-014). The recipe tests need `opentelemetry_api_experimental` and `opentelemetry_experimental` as test dependencies (in `DEV-DEPENDENCIES` and `mix.exs`); the metric reader is configured in the test's `setup_all` with a recording exporter, and each test uses its own url template so the cumulative metrics of one test never reach another.

### The idempotency key, the retry notification and the decode path (D450, D451, D452)

Rule (D450): `TransportOptions.new(idempotency_header: name)` (`nil` by default) is an HTTP token or an `ArgumentError` (`Invalid idempotencyHeader: must be a valid HTTP header name (got '...')`). `BaseApi.with_idempotency_key/4` puts the key into the header parameters once, in `perform_call`, before the request is built for the first time, so every attempt repeats it and the hook sees it. A client with no `TransportOptions` gets no key. `DefaultApiClient.strip_sensitive_headers/2` leaves the configured header out of the word rule on a cross-origin redirect; a fixed credential name is still stripped.
Rule (D451): the notification is the optional callback `retry(state, info)` of the `CallHook` behaviour, found with `function_exported?/3`. The retry loop in `BaseApi.attempt/5` calls it before `pause/3`. `attempt` is counted apart from `retries`, because the replay after a 401 counts from 1 again while the retry budget goes on. A cancellation in the notification is seen by the check that starts the wait.
Rule (D452): `ObjectSerializer.decode_at/2` wraps every step into a value and records the segment on the exception under a key its struct does not declare (`:__decode_path__`); only `deserialize/2` takes it off and writes the path into the text. So `convert_to_type/2` and a union's `build/1`, called directly, give the text without a path. A union swallows the errors of the variants it tries, so its own refusal is reported at the union.
Where: `transport_options.mustache`, `default_api_client.mustache`, `base_api.mustache`, `call_hook.mustache`, `retry_info.mustache`, `object_serializer.mustache`, `models/model.mustache` (a tuple element).
Test: `base_api_test` (retries066 to 068, hooks026 to 028), `transport_options_test` (retries069), `object_serializer_test` (errors206 to 208).

### Request controls (D960 to D966)
Rule: each operation has one private `<helperName>_call_params` function that checks the arguments and returns the call as a map; the `_with_http_info`, stream, `_as_request` and `_with_streaming_response` functions hand it to `BaseApi.invoke/2`, `as_request/2` or `invoke_streaming/2`, so a prelude is never written twice. `BaseApi.at_request_url/2` applies `request_url` at its end, and `credential_allowed?/3` decides whether the credential may go to that URL. A page after the first takes the URL back with `page_settings/2` (the value `:none`, because a `nil` in `opts` falls through to the options struct) or replaces it with `follow_page/2`. `prepare_call/6` and `next_request/2` build the first attempt; `as_request/2` stops there and encodes a multipart body with `DefaultApiClient.encode_body/2`, so its boundary is in `Content-Type`. `next_request/2` gzips a body that is a non-empty binary, after the call hook, and keeps the bytes in the attempt state for the next attempt; a 415 clears `compress`.
Why: the request is rebuilt for every attempt, so its number is on the headers before the hook sees them. A retry after the replay of a 401 is rebuilt too (it resent the request of the replay before D962), because its number differs. A 415 is answered before the 401 and the retry rules, so it costs no retry. `SseStream.first_request_options/1` and `JsonLinesStream.first_request_options/1` give `_as_request` the headers a stream adds.
Where: `api/api.mustache`, `api/api_request.mustache`, `api/api_streaming_response.mustache`, `built_request.mustache`, `base_api.mustache`, `default_api_client.mustache`, `transport_options.mustache`, `body_source.mustache`, `sse_stream.mustache`, `json_lines_stream.mustache`, `ElixirOperationBlocks` (`callParamsName`, `asRequestOptions`).
Test: `test/api/pet_api_test.mustache` (operations960 to 963, options960 to 964, streaming960 and 961), `test/base_api_test.mustache` (retries960 and 961, transport960 to 962), `test/paginator_test.mustache` (pagination960), `test/transport_options_test.mustache` (retries962), `test/default_api_client_unit_test.mustache` (operations960, unnamed parts).

### Default query, retry decision and retry switch (D1100 to D1102)

Rule (D1100): `BaseApi.with_default_query/3` runs in `build_request` after the query of the call and before `append_raw_query/2`, so the Digest answer covers the defaults. It reads them with `request_query/1`, so a map or a list of pairs is taken as in `Client.request/7`. Rule (D1101): the function is a call setting (`@call_keys`), kept in the state of the retry loop and asked in `attempt/5` by `retry_wanted?/4`, after `next_delay/3` checked the budget and before `notify_retry/2`; what it raises, exits with or throws leaves the call after the held response is let go. Rule (D1102): `ElixirOperationBlocks.retrySwitch` puts `max_retries: 0` over the settings of the call. A union has no `match` (D1103).
Test: `pet_api_test`, `client_test`, `configuration_test` (options970 to options973), `base_api_test`, `store_api_test` (retries971 to retries977).

### Charset and compression (AGENTS.md rounds 7 and 8)

Rule: `deflate` decodes zlib-wrapped data only, with no raw fallback; an unsupported `Content-Encoding` raises; an empty body passes through for any encoding; `windows-1252` decodes through a C1 table. Replacing an unknown charset with a lossy-valid string and dropping `Content-Encoding` and `Content-Length` from decoded responses are intended. A decoder registered in `TransportOptions.new(content_decoders: [{name, decoder}])` (D205) is looked up first, by lower-case name, on a buffered call only (a binary in, a binary out), and its name is appended to the `Accept-Encoding` of a buffered call; a streamed call advertises only the built-in codecs. Why: one codec contract. Where: `default_api_client.mustache` (`decode_text_body`, decompress helpers). Test: `test/default_api_client_test.mustache`.

### Redirect downgrade guard anchors on the current hop (AGENTS.md round 6)

Rule: the HTTPS to HTTP body-replay guard compares the current hop, not the original request, so an http, https, http chain is caught on the last hop. Why: the original-anchored check replayed a TLS body in cleartext. Where: `default_api_client.mustache`. Test: `test/default_api_client_test.mustache`.

### The "security: []" comment is gated (AGENTS.md round 6)

Rule: the no-auth sentinel note appears only on operations with `vendorExtensions.op.securityNone`; inherited-auth operations say they inherit the global requirement. Why: the old comment contradicted the code. Where: `api/api.mustache`. Test: `ElixirFormattingSpec`.

### Fixture names in templates

Rule: the Elixir test templates are petstore fixtures by design and the OAuth wrapper tests are registered without scheme-name flags (`planOAuthTestFiles`); `FixtureVocabularyLeakTest` guards what a real client sees. Why: guarding them would need new codegen context across six test files, and the other SDKs bind to petstore the same way. Where: `BetterElixirCodegen.java`. Test: `FixtureVocabularyLeakTest`.

### Inspect bypass is accepted (forced)

Rule: `inspect(auth, structs: false)` prints raw credentials and will keep doing so. Why: it is an Elixir opt-out that skips the `Inspect` protocol, so no `defimpl` can intercept it; closing it would mean not storing the secret in the struct, which breaks the authenticator design. Where: `auth/oauth/*_authenticator.mustache`. Test: none.

### Idiom differences from the other eleven

Rule: these Elixir differences are settled and are not defects: error members through `api_error?/1`, `extra*` props on transparent structs, `start_link/1`, `__using__/1`, `exceptions/0`, the receiver-first argument, the keyword-list constructors and `default/0`, no `BaseAuthenticator` members (a behaviour), `AnyOfComposite`, the module functions `actual_instance` and `matched_instances`, `Metadata.additionalProperties` being non-nil by its `%{}` default, no `@enforce_keys` on options structs, the trailing `opts` keyword list, and extra helpers on the support modules. Why: each is forced by structs, behaviours or the lack of visibility across files.

### Mock seam (mocking001 to 009, issue #122 and the Invoker line of #131)
Rule: every API group has an interface and the client has one where the language can state it, additive next to the existing classes, using only SDK and standard-library types. `<Group>ApiBehaviour` in the group file, with a `@callback` for the full arity of each operation, its bang form and its `_with_http_info` form; `PetApi` declares `@behaviour` and `@impl true`. A fake is a module (Elixir calls a module, not a value), so code under test takes the group module. There is no client behaviour: `Client` is a struct of group structs. The tests use a hand-written module, not Mox. Tests: test/client_test.mustache (001, 002), test/api/pet_api_test.mustache (003 to 006), test/fake_group.mustache (the shared fake). Where: the templates named above, `BetterElixirCodegen`, the README template (`Testing your code`), `docs/languages/elixir.md`.

## Compiled examples (#111)

- `examples/quickstart.ex` (`templates/elixir/examples/quickstart.mustache`, registered by `BetterElixirCodegen.planFiles` when `generateExamples` is on) is `defmodule Quickstart` with `main/0`, holding the statements of `usage_statements.mustache`; the README Usage fence and the SKILLS Quick Start fence include the same partial (`examples003`). It is a `.ex` file, not a script, so that a missing module or function is a compile warning: `examples/` is outside `elixirc_paths`, the package never compiles it and `files` does not ship it. `make examples` runs `mix compile` and then `elixirc --warnings-as-errors -o .out/examples` with `-pa "_build/dev/lib/*/ebin"`; `make examples-run` runs `mix run -r examples/quickstart.ex -e "Quickstart.main()"`. `.formatter.exs` lists `examples` among its inputs (and so does the generator's formatter step), because partial indentation leaves the quickstart raw.
- `ElixirExamplesSpec` writes every `elixir` fence to `.out/fences/<file>_<nn>.ex`: a `file` fence as written, a `statements` fence indented into `def run` of `defmodule Fence`. It runs `MIX_ENV=test mix compile` and then one `elixirc --warnings-as-errors` per file with the test environment's code path, because the OpenTelemetry recipe needs the test-only OpenTelemetry packages. Warnings are errors since a call to a function that does not exist is only a warning in Elixir; for the same reason a fence declares no unused variable (a fake takes `_`-prefixed arguments).
- The fake in README Testing your code builds a stub for every callback with a `for` over `behaviour_info(:callbacks)`, so a behaviour that grows a callback never leaves the fake with a missing-callback warning. A fence that calls an operation is a function taking the client and the operation's own arguments; the model fence copies a struct with the update syntax on its first field. The OpenTelemetry recipe and the module that passes it as the `call_hook` are one `elixir file` fence. A `mix.exs` snippet is tagged `text`. Behaviours `examples001` to `examples006` are in `test/readme_test.mustache`, under `{{generateExamples}}`.

### The logging call hook (D1123)

`logging_call_hook.mustache` emits the module `LoggingCallHook` on `Logger`. A record is a report. The state of an observer cannot change, so the retries are counted in a `:counters` reference.

### Operation metadata (D1140)

`operation_metadata.mustache` and `security_requirement.mustache` emit the structs `OperationMetadata` and `SecurityRequirement`. Each API module registers `@operation_metadata` as accumulating and persisted, and holds one value per operation, which `call[:metadata]` carries to `CallInfo`. The attribute is read with `__info__(:attributes)`.

## Known limitations and out of scope

- Charsets: `shift_jis` and the other `iso-8859-x` labels return the raw bytes, because Erlang's `:unicode` has no multi-charset support (partial).
- Struct fields are not validated on construction beyond inline enums: untyped fields and wrong-typed scalars pass.
- Fractional and quoted values are rejected on decode, in containers too (wave 2). A model field or additional property declared `format: int32` is range checked on decode (`int32_key?/1`, `additional_properties_int32?/0`, misc116); every other integer is held to the int64 range by `convert_to_type/2` (`serialization870`), in a field and in a container.
- `format: time` sub-millisecond truncation and `format: uri` validation are parked or not reached. Object-valued query and header parameters are done (D47, D139).
- The warnings-fatal docs build is not run by any spec (deferred): `makefile.mustache` runs `mix docs --warnings-as-errors`, but no `ElixirLintingSpec` step does.
- Spec gates differ from the client `Makefile`: `make build` and `make lint` run plain `mix compile`, while `ElixirLintingSpec` adds `--warnings-as-errors`. The client suite does not use `--warnings-as-errors` because it calls deprecated operations.
- SOCKS proxies are rejected at construction (README).
- No per-field example or description in model docs; the `@moduledoc` carries the model description, named examples and the deprecated-field note.
- Webhooks, callbacks, XML bodies, Link Objects and mutual TLS are out of scope (S11). OpenAPI 3.1 and 3.2 support is tracked in epics #96 and #49 with sub-issues; 3.2 documents load through the shared parser extension (D150).

Model helper kept in `BetterElixirCodegen`: `constraintHelperUse` only reads the checks the shared `ConstraintChecks` computed, to tell the validator file which private helpers it needs. It decides and rewrites no model.

## Line length (the guard in AbstractBetterCodegen)

Rule: a generated line longer than 120 characters in `lib/` or `test/` is marked after the formatter runs, by `AbstractBetterCodegen.enforceMaxLineLength()`, with `# credo:disable-for-next-line Credo.Check.Readability.MaxLineLength` on the line above, indented like the line. The limit is the one `.credo.exs` sets. Nothing else in the file changes, and no global Credo check is switched off. Only lines Credo measures are marked: a line inside a heredoc, or one that is short enough once its strings and sigils are left out, is not (Credo's `ignore_heredocs`, `ignore_strings` and `ignore_sigils` defaults), because a mark inside a heredoc becomes part of the documentation. A long value on the line after a bare keyword such as `do:` gets `# credo:disable-for-lines:2` above the keyword, because mix format moves a comment out from between a keyword and its value. Test: `BetterElixirCodegenTest`.

## Build-breaking rules

- Generated code is compiled with `--warnings-as-errors` in `ElixirLintingSpec`, so an unused variable, alias or import fails the build; comments are `#` only.
- `mix credo --strict` runs over `lib/` and `test/` with the generated `.credo.exs`; name a rule in that file with a reason rather than suppressing in source.
- Dialyzer runs with `:error_handling`, `:extra_return`, `:missing_return`, `:underspecs`, `:unknown` and `:unmatched_returns`; every public function needs a correct `@spec`.
- `mix format --check-formatted` must pass; the generator formats twice (`getFormatterCommands`) because a super call ending in a keyword option is not a fixed point of one pass.
- Text from the spec that lands in an interpolating string or heredoc must be escaped for `#{` (`escapeUnsafeCharacters`, `toHeredocText`); a raw `#{` interpolates an undefined variable and breaks compilation.
- Keep `_build/` project-local in the specs. Relocating it (`MIX_BUILD_PATH`) made `Code.ensure_loaded?/1` miss generated structs and broke discriminator decoding.
- `testcontainers` pulls `fs`, which is declared `runtime: false, override: true` in `mix.exs` to stop an `inotifywait` warning; do not remove that. `TESTCONTAINERS_RYUK_DISABLED=true` is set by the shared container.
- A test file mirrors its source file: extend the test template of the source, and add a new one (registered in `planFiles` under `UNIT_TESTS` when it needs no petstore name) only for a source that has none (`response_headers_test`, `body_source_test`, `page_test`, `paginator_test`, `<package>_test`).
- A Dialyzer or Credo step that hangs is bounded by `timeout` in `ElixirLintingSpec`; keep the bounds.

## Verify

- `etc/ci-local.sh check Elixir`
- `./gradlew verify -Pgroups=elixir` for the four spec classes end to end.
- Regenerate the golden with `./gradlew test --tests 'Generate*ClientTest' --tests FixtureVocabularyLeakTest`, then commit all twelve goldens current.
- Save build output to a file and grep it; never pipe it into `tail`.

## Decisions taken in batch 6

Each entry uses the audit finding's own proposal as the default. The owner may revisit any of them.

### Token expiry and refresh

Rule: one safety margin, applied once when the expiry is stored: `min(60 s, expires_in / 2)`, so a 60 s token is reused for 30 s. Expiry is kept on the monotonic clock (`System.monotonic_time(:millisecond)`), in the token manager and in the OIDC discovery expiry. A grant or refresh response without `expires_in` clears the expiry (cached until a 401 or `invalidate_access_token/1`); `expires_in <= 0` or unparseable is stale at once. Where: `auth/oauth/oauth2_token_manager.mustache`, `auth/oauth/openid_connect_authenticator.mustache`. Test: `test/oauth2_token_manager_test.mustache` (31, 60, 90 and 120 s tokens are reused; `expires_in` 0 refetches; refresh without `expires_in` is cached).

### OIDC discovery

Rule: a failed rediscovery keeps serving the previous delegate (stale-if-error) and retries on the next call; `max-age=0` still means a fetch per use (the floor was not added). The document's `issuer` must equal the discovery URL minus `/.well-known/openid-configuration` (trailing slash ignored; a missing issuer is refused; a discovery URL without the suffix is not compared), and `authorization_endpoint` and `token_endpoint` must be https unless the host is loopback; both raise `SerializationException`. Token and discovery requests pass `no_default_headers: true` to `send_request/6`, so `TransportOptions.default_headers` never reach the identity provider. Not applied: https checks on the `tokenUrl`/`authorizationUrl` the wrapper constructors receive. Test: `test/openid_connect_authenticator_test.mustache`, `test/default_api_client_unit_test.mustache`.

### token_type

Rule: `token_type` of any case of `bearer`, or absent, is accepted; anything else raises `OAuth2TokenException` with `Unsupported token_type in token response` (the value is not echoed). Test: `test/oauth2_token_manager_test.mustache`.

### Closing

Rule (made graceful in round 4, see  below): `Client.close/1` closes the `DefaultApiClient` the client built and calls the optional `close/1` of the authenticator and of each scheme credential (`HttpAwareAuthenticator` callback; the three token-flow authenticators and OIDC implement it by stopping their `OAuth2TokenManager` and the discovery cache). It is idempotent. The `Client` struct carries `api_client`, `authenticator` and `schemes`. A call on a stopped token manager raises `OAuth2TokenException` (`The token manager has been stopped.`) instead of exiting with `:noproc`. Not done: starting the managers under an SDK-owned supervisor; they stay `Agent.start_link` processes linked to the caller that built the authenticator, so closing is the way to release them. Test: `test/client_test.mustache`, `test/oauth2_token_manager_test.mustache`.

### Challenge callback (D1124)

Rule: `use BaseAuthenticator` defines `set_challenge_callback/2`, and every built-in struct has a `:challenge_responder` field, `nil` until a callback is set, so a client without a callback starts no process and sends no message. The first callback starts `Auth.ChallengeResponder` (`@moduledoc false`, a `GenServer` linked to the caller, like the token manager), whose pid the returned struct, its copies and its scoped views (`with_scopes/2`) hold. An authenticator of the caller needs the same field in its own struct; without it the function raises `ArgumentError`. A client built from the authenticator as it was before the first callback does not see it, because a struct is a value.
Rule: the callback runs in the process of the refused call and never in the responder, which only says whose turn it is and so always answers at once. Every call to it has the timeout `:infinity`. A waiting call holds a `:gen_server.send_request` and looks at its cancellation tokens every 10 ms. The responder monitors the process that runs the callback: when it dies, or the run ends with `CancelledException`, that run is no outcome, and one of the calls that wait runs the callback itself. A callback set during a run makes that run count for nothing, so the refused credentials are not sent again; what the run raised still reaches its own call. A call that the callback itself makes with the client, in the same process, gets the error of the API; one from another process waits for ever, as documented.
Rule: a callback that returns the authenticator itself, or a view of it, gives its own credentials anew. The callback is a closure written before the struct holds its responder, so `ChallengeResponder` compares the struct without that field, and a view by its token manager (`view_of?/2`), never the pid.
Rule: `BaseApi.prepare_call` unwraps the authenticator (`challenged/2` notes the number of runs before `current_credentials/2` reads the credentials). `attempt/5` asks the callback for a 401 before `renew_or_retry/6`, and for a 403 only when no retry is left or wanted, because the 401 is checked inside the retry loop. Its replay is built in `:attempt` mode, so a header the hook changed stays, and `left_out/2` moves the deadline by the time of the callback.
Rule: `BaseApi.release_authenticators/1` stops the responder of each authenticator and releases the credentials the callback gave that have a `close/1`. A stopped responder counts as no callback, and setting one again starts a new one.
Rule: `Auth.OAuth.AuthServerClient` holds the one form post (`post/4`, hidden), its field order and the RFC 6749 error parser, and `OAuth2TokenManager` sends its requests with it. The client a callback is given carries the `:cancellation_token` of the call.
Test: `test/base_api_test.mustache` (`bhv challenge001` to `challenge026`).

### Error messages and URLs

Rule: redirect refusals use the D16 strings (`Refusing to follow redirect to non-HTTP(S) URL: <url>`, `Refusing to replay request body across HTTPS->HTTP redirect: <current> -> <next>`, `Too many redirects (exceeded N)`) and the URLs in them go through `DefaultApiClient.redact_url/1` (query, userinfo and fragment dropped) so a query-parameter API key never lands in a message. `ApiException.message/1` renders `Response headers:` as compact JSON with sorted keys. Token errors are `Token response is not valid JSON`, `... is not a JSON object`, `... missing or empty access_token field`. Serializer errors are `Failed to serialize object to JSON: <detail>` and `Failed to deserialize JSON: <detail>`. Test: the mirror test of each source file above.

### Headers

Rule: the transport default headers and the caller's headers merge case-insensitively (the later layer wins and keeps its spelling), and a caller's `accept-encoding` of any casing suppresses the SDK's. Where: `default_api_client.mustache` (`merge_headers/2`, `has_header?/2`). Test: `test/default_api_client_unit_test.mustache`.

### Non-JSON success bodies

Rule: a non-JSON success Content-Type on a `String`/`String.t()` return keeps the text; any other non-binary return raises `SerializationException`. Test: `test/base_api_test.mustache`.

### format: password

Rule: a model with a `format: password` property derives `Inspect` with those fields excluded (`vendorExtensions.x-has-password-field`, set in `BetterElixirCodegen.postProcessModelProperty`). The field type stays `String.t()`. Test: `test/object_serializer_test.mustache`.

### Documentation

Rule: the README gained a `Usage` section (install line, quick start, link to SKILLS.md, custom HTTP client, cancellation, closing, raw responses and request id), and `Not supported` now names XML bodies, Link Objects, mutual TLS, automatic retries and per-call options. The word "retries" is gone from the custom-transport text. SKILLS `Models` builds the first model with its enforced keys set to `nil` placeholders, and gained `Closing the client`, `Cancellation` and `Timeouts and retries`.

## Decisions taken in batch 7

Each entry uses the audit finding's own proposal as the default. The owner may revisit any of them.

### Object-valued query and header parameters (D47)

Rule: a model struct or a map in a query, header or cookie parameter is written by its wire names: a model in `json_key_order/0` order, a map in key order; unset properties are left out. `form` with `explode: true` in the query repeats each property as its own `name=value` pair (`ValueSerializer.serialize_styled/7` returns `{:exploded_object, pairs}`, which `BaseApi.query_string_pairs` unpacks); `form` with `explode: false` and `simple` write `k1,v1,k2,v2`; `deepObject` writes `name[k]=v`. A nested object or array leaf raises `SerializationException`. Where: `value_serializer.mustache` (`object_pairs/2`), `base_api.mustache`. Test: `test/value_serializer_test.mustache`, `test/api/pet_api_test.mustache`.

### Scheme credentials get the transport

Rule: an authenticator the client holds, the default one and each scheme credential, is handed the client's `ApiClient` through `set_api_client/2` when the client is built (`Client.new/3`), and a credential resolved by `BaseApi.invoke_api_for_result` is handed it again (`inject_api_client/2`). There is no per-call authenticator since F857 (see Round 4 below). Where: `client.mustache`, `base_api.mustache`. Test: `test/client_test.mustache`, `test/base_api_test.mustache`.

### expires_in and max-age ceiling (D08)

Rule: a server-supplied `expires_in` and an OIDC discovery `max-age` are clamped to 31 536 000 seconds before the expiry is computed. Where: `auth/oauth/oauth2_token_manager.mustache`, `auth/oauth/openid_connect_authenticator.mustache`. Test: `test/oauth2_token_manager_test.mustache`, `test/openid_connect_authenticator_test.mustache`.

### Protobuf durations are bounded (D88)

Rule: a `format: duration` value above +-315 576 000 000 seconds is a `SerializationException` on decode. Where: `object_serializer.mustache` (`parse_protobuf_duration/1`). Test: `test/object_serializer_test.mustache`.

### Proxy URL errors mask the userinfo (D79)

Rule: the two `Invalid proxy URL` messages print the value with `user:pass@` replaced by `***@`. Where: `transport_options.mustache` (`mask_userinfo/1`). Test: `test/transport_options_test.mustache`.

### Redirect handling

Rule: a 3xx whose `Location` is absent, cannot be resolved, or names an http(s) URL the transport cannot send (`http://[bad`, no host) comes back as that response, never as an exception. On a cross-origin hop every header whose name contains `key`, `token` or `secret` is removed together with the static list (the S15 redaction rule), so a default header or a custom authenticator's header does not follow the hop. Where: `default_api_client.mustache` (`resolve_url/2`, `strip_sensitive_headers/1`). Test: `test/default_api_client_unit_test.mustache`.

### Generated literals and parameter names

Rule: every spec value written into an authenticator constructor call (api key name, token, authorization and OpenID Connect URLs, scopes) goes through `ElixirModelDescriptor.DESCRIPTOR.stringLiteral` (backslash, quote, `#{`, line breaks and tab escaped). A path or body parameter named like a binding the operation function makes itself (`api`, `opts`, `options`, `auth`, `path`, `server` and the request-building locals) gets the suffix `_param`; the wire name is unaffected. Where: `BetterElixirCodegen`. Test: `BetterElixirCodegenTest`.

### Decoded responses drop Content-Encoding and Content-Length (D92)

Rule: when a non-empty body was decoded (any Content-Encoding other than none or `identity`) the returned headers no longer carry `content-encoding` or `content-length`; an identity or empty body and an undecodable one (the `ApiException`) keep them. Where: `default_api_client.mustache`. Test: `test/default_api_client_test.mustache` (gzip, zstd), `test/default_api_client_unit_test.mustache` (identity).

### SKILLS error section

Rule: the Error Handling section names the root grouping (`<Prefix>Exception`, `exceptions/0`, `<prefix>_error?/1`), `SerializationException`, `OAuth2ServerException` and `OAuth2TokenException`, and ends the example with the root predicate. Where: `skills.mustache`.

## Decisions taken in batch 9

Each entry uses the audit finding's own proposal as the default. The owner may revisit any of them.

### A 401 replays the request once

Rule: a 401 on a call authenticated by the OAuth2 client-credentials, password, authorization-code or OpenID Connect authenticator drops the cached access token (`invalidate_access_token/1`, public on all four; the refresh token is kept) and the request is sent once more, rebuilt, so it carries fresh headers. A second 401 comes back as the usual `UnauthorizedException`. API-key, basic and bearer authenticators have no `invalidate_access_token/1` and never replay. The replay lives in `Api.BaseApi` (`attempt/5`), because only there are the authentication headers built. Elixir has no stream or file-handle bodies (the transport takes bytes, and multipart parts are bytes built in memory), so a body is replayable unless it is a function or a struct (`replayable?/1`); multipart is replayed, which is a deliberate difference from the SDKs that hold a handle. Where: `base_api.mustache`, `auth/oauth/*_authenticator.mustache`. Test: `test/base_api_test.mustache`, the four authenticator tests.

### PKCE S256 on the authorization-code flow

Rule: `build_authorization_url/2` draws a 43-character verifier (32 random bytes, base64url, no padding; `:crypto`, already in `extra_applications`), keeps it in the token manager (`begin_pkce/1`, `code_verifier/1`) and appends `code_challenge` and `code_challenge_method=S256` after `state`; `exchange_code/2` sends `code_verifier` when one exists. The verifier lives in the token manager, not the struct, so every copy of the authenticator and the OIDC delegate that survives a rediscovery see it. The OIDC authorization URL ends with a fresh 43-character `nonce` (D140); it and the discovered issuer live in the OIDC discovery-cache Agent, which every copy shares, and the exchange spends the nonce and validates the `id_token` claims (nonce, issuer, client id in the audience, expiry with 60 s skew) through the `id_token_check` argument of `OAuth2TokenManager.exchange/5`, raising `OAuth2TokenException` and keeping the previous session. The signature is not verified. Each URL replaces the verifier, so the last URL built is the one the exchange proves. Where: `auth/oauth/oauth2_token_manager.mustache`, `oauth2_auth_code_authenticator.mustache`. Test: `test/oauth2_auth_code_authenticator_test.mustache`, `test/openid_connect_authenticator_test.mustache`.

### Automatic retries with backoff

Rule: `TransportOptions.new(max_retries: n)` (default 2, 0 disables, a negative or non-integer value raises `ArgumentError`). A call is retried after a `NetworkException` (a failure before any response; a `NetworkTimeoutException` is not) and after the statuses 408, 409, 429 and 500 to 599 except 501. The wait is 0.5 s doubling to 8 s less up to 25% jitter; a `Retry-After` (seconds or HTTP date by the one grammar of D307) replaces it, capped at 60 s. The call has one deadline, fixed when the first request has been built and handed to `DefaultApiClient.send_request/6` as `deadline:`; a wait that would end past it means no retry. Every retry rebuilds the request, so authentication headers are re-applied. A client without `transport_options` (a custom `ApiClient`) is never retried; the existing per-API tests that expect a single failing request use `max_retries: 0`. Cancellation is the process exit that ends the `Process.sleep`. Where: `base_api.mustache` (`send_with_retries/4`, `retry_after_ms/2`, `backoff_delay/2`), `transport_options.mustache`, `default_api_client.mustache`. Test: `test/base_api_test.mustache`, `test/transport_options_test.mustache`, `test/default_api_client_unit_test.mustache`.

### Response size limit (D138, issue #112)

Rule: `TransportOptions.new(max_response_bytes: n)` (default `nil`, no limit; zero, negative or non-integer raises `ArgumentError` `Invalid maxResponseBytes: must be a positive number of bytes (got N)`) bounds every buffered body `DefaultApiClient.send_request/6` reads, redirect hops included. `send_hop/8` (buffered) passes Req an `into:` function (`bounded_into/1`) that counts the raw chunks and halts, which drops the connection, as soon as the count or the declared `Content-Length` passes the limit; `ensure_within_limit!/2` then raises, and also checks the size of a body a custom adapter returned whole. `decompress_body/4` inflates gzip (window bits 31) and deflate (15) with `bounded_inflate/5` over `:zlib.safeInflate/2`, raising as soon as the output passes the limit; zstd goes through `zstd_within/5` over OTP 28's `:zstd.stream/2` and `:zstd.finish/2`, 16 input bytes at a time, and stops the same way (test transport096 caps the heap of the calling process). br goes through `brotli_within/5` over the optional library's `:brotli_nif.decoder_decompress_stream/2` and `decoder_take_output/1` (the calls `:brotli_decoder.stream/2` makes), counting each piece of output the decoder hands over, at most one brotli window, and stops the same way (issue #186); the client asks for the same codecs with or without a limit. The error is `Errors.ResponseTooLargeException` (in `exceptions/0`, the `ApiException` family and the root tree; not a `NetworkException`): real status, lower-cased headers, empty body, `limit`, message `Response body exceeds the limit of N bytes`; `ApiException.retryable?/1` is false for it and the retry loop only retries `NetworkException` and statuses, so it is never retried. Streams are not bounded.
Where: `transport_options.mustache`, `default_api_client.mustache`, `errors/response_too_large_error.mustache` (registered in `BetterElixirCodegen`), `errors/api_exception.mustache`, `errors/root_error.mustache`, `main_module.mustache`, `readme.mustache`, `skills.mustache`.
Test: `test/transport_options_test.mustache` (options 069), `test/default_api_client_unit_test.mustache` (transport 095, 096), `test/api_exception_test.mustache` (errors 018, 095, the `with_request` module table).

### Rendered ApiException text is capped and masked

Rule: `ApiException.message/1` renders the response body cut at 1 KiB with `... (N more bytes)`, control characters as `\n`, `\r`, `\t` or `\xNN`, and the response headers with `authorization`, `proxy-authorization`, `cookie`, `set-cookie`, `www-authenticate`, `proxy-authenticate` and any name containing key, token or secret masked as `***`. `response_body` and `response_headers` keep the full values. Where: `errors/api_exception.mustache`. Test: `test/api_exception_test.mustache`.

## Decisions taken in batch 10

Each entry uses the audit finding's own proposal as the default. The owner may revisit any of them.

### Lists in messages render as `[a, b, c]` (D20)

Rule: the allowed values of a server variable (global `ServerConfiguration.url/2` and the per-operation server variants) and the declared content types of an operation are joined with `, ` inside brackets, unquoted, not printed through `inspect/1`. Where: `server_configuration.mustache`, `api/api.mustache`. Test: `test/server_configuration_test.mustache` (three-element list), `test/api/pet_api_test.mustache`.

### Server URL substitution is one pass

Rule: `ServerConfiguration.url/2` and the per-operation server variants replace each `{name}` placeholder once, in a single `Regex.replace/3`, so a placeholder introduced by a substituted value is never expanded again; a placeholder with no declared variable stays as written. Where: `server_configuration.mustache`, `api/api.mustache`. Test: `test/server_configuration_test.mustache`. The per-operation variant has no test for the re-expansion: its variables are enums, so a value holding a placeholder is refused first.

### Auth-code precondition wording (D09)

Rule: the call before `exchange_code/2` raises `Must call exchange_code() before making API requests`, with the call parentheses. The use-after-close sentence was already canonical. Test: `test/oauth2_auth_code_authenticator_test.mustache`.

### Options modules document the examples of optional parameters

Rule: the named examples of an optional parameter are written into the `@moduledoc` of its `Api.Options.*` module as `### <name> example` blocks, the way the operation function documents a required parameter. Where: `BetterElixirCodegen.toExampleDocs`, `api/options.mustache`. Test: `BetterElixirCodegenTest`.

The operation `@doc` (and the stream-only operation's `@doc`) renders `operationExamples` as `<heading> example: <summary>` lines with the value as an indented code block, then each `exposedExtensions` row as `Extension <name>: <value>`, after the Parameters section and before Returns, all through the `docProseText` and `docBlockText` hooks (D169, D170); a typed response header with an example gets an `Example:` code block under its bullet in `api/response_headers.mustache`.

### Documentation layout

Rule: SKILLS `Configuration` follows the java and kotlin order and level: `Custom Transport Options`, `Retries`, `Custom HTTP client` (renamed from `Custom HTTP Transport`), `Cancellation`, `Closing the client`, and `Raw responses, timeouts and the request id` (replaces `Timeouts and retries`). README gained a `Dependency audit` section. Where: `skills.mustache`, `readme.mustache`.

### Dependency audit target

Rule: the generated `Makefile` has `make audit`, which runs `mix hex.audit`. Hex reports retired packages only, so it is a floor and not a vulnerability scan. Where: `makefile.mustache`, `readme.mustache`.

### Tests added for behaviour that already held

F1073 and F1074 (`test/bearer_authenticator_test.mustache`: a Unicode-space token is rejected by the printable-ASCII rule, `bearerxyz` is kept whole, a doubled prefix is stripped once), F1065 (an IPv6 literal proxy host is accepted verbatim; the unterminated form is not asserted because `URI.parse/1` accepts it and the result could not be run here), F1123 (`close/1` is an optional callback, the default transport implements it), F1129 and F1112 (`test/composed_schema_test.mustache`, `test/object_serializer_test.mustache`), F1124 (the hostile third server, `Pet.nickname` longer than its maximum, `Order.quantity` 500), F1161 (the typed `/test/status/<code>` routes through `getOrderById`, `test/api/store_api_test.mustache`), F1167 (the default user agent equals `{{userAgentDefault}}` on the options and on the wire), F1064 (a caller shut down mid-call ends with no reply and no SDK error), F927 (`DefaultApiClient.replay_refusal_message/2` carries the D16 replay sentence and is tested).

## Decisions taken in wave 2

Owner decisions of 2026-11-17 and the triaged parity findings for elixir. Test names are generated-test names (templates under `templates/elixir/test/`) unless a generator test class is named.

### Error context on every API error
Rule: `ApiException` and every error that specialises it (the 4xx and 5xx errors, `NetworkException`, `NetworkTimeoutException`) carry `request_method` (upper case, `"GET"`) and `request_path` (the URL's path, query string and fragment dropped). `ApiException.with_request/3` sets them and leaves an error that already has them alone; `Api.BaseApi` calls it on every error it returns, a response error and a transport error alike. `ApiException.message/1` adds a `Request: GET /path` line after the `HTTP status code:` line when both are set; the detail message is unchanged (the words of the server, or `API returned status code N` without any, D1120). The line wording is the java one; the integrator reconciles it with the other eleven. Not done: OpenID Connect discovery failures do not carry the request, because they are built outside `BaseApi` from `ApiException.from_response/3`.
Where: `errors/*.mustache`, `base_api.mustache`. Test: `test/api_exception_test.mustache` (message line, `with_request`, every error module), `test/base_api_test.mustache` (response and network errors, query stripped), `test/api/pet_api_test.mustache`, `test/api/store_api_test.mustache`.

### Per-call options
Rule: every operation takes `:timeout` (positive milliseconds), `:headers` (a map) and `:max_retries` (not negative) in its trailing `opts` keyword list, and every options struct has the same three fields (`timeout`, `headers`, `max_retries`). The `opts` key wins over the struct field, a nil is the client's own setting, and a bad value raises `ArgumentError` with the transport's wording before any request is built (`BaseApi.call_settings/2`). `timeout` replaces the transport's connect, idle and total deadlines for that call (`send_request/6` option `:timeout`); `max_retries` replaces the retry count (a client with no transport options is retried only when the call asks); `headers` are merged after the default and operation headers and before the authentication headers, replacing a header of the same name in any casing. `invoke_api/11` and `invoke_api_for_result/11` take the settings as their last argument. A parameter named `timeout`, `headers`, `max_retries` or `call` gets the `_param` suffix (the descriptor's `injectedArguments`).
Every operation gets an options struct, even one with no query, header, form or cookie parameter (`mintsOptionsForEveryOperation()` returns true): that struct has only the parameters of the operation and the three per-call fields, never an `auth` field, and an operation with no parameter says so in its moduledoc (`callSettingsOnly`). The options argument therefore sits before the `opts` keyword list on every operation (`get_inventory(api, options, opts)`; pass `nil` to give only `opts`), as in the other SDKs.
Where: `api/options.mustache`, `api/api.mustache`, `base_api.mustache`, `default_api_client.mustache`, the descriptor's `injectedArguments`. Test: `test/base_api_test.mustache` (retries, headers, timeout, `call_settings`), `test/api/pet_api_test.mustache`, `test/api/store_api_test.mustache` (`get_inventory`, an operation with no parameters), `GenerateElixirClientTest.everyOptionsStructCarriesThePerCallSettings`, `BetterElixirCodegenTest.suffixesAParameterNamedLikeABindingTheOperationMakesItself`.

### Several 2xx responses decode by the status
Rule: an operation with more than one 2xx schema passes `{union_type, [{status, type}, ...]}` as its return type. `BaseApi` decodes the body as the type of the status that arrived (a `"2XX"` row matches the whole range, listed last) and as the union when no row names the status. The result is the decoded variant itself, as for any union here (no wrapper), so a 200 gives the first schema's struct and a 201 the second's.
Where: `api/api.mustache` (`vendorExtensions.op.successResponses`), `base_api.mustache` (`return_type_for_status/2`). Test: `test/base_api_test.mustache`, `test/api/store_api_test.mustache` (`reserve_stock`), `GenerateElixirClientTest.severalSuccessResponsesDecodeByStatus`.

### Credentials
Rule: an authenticator constructor takes `nil` for a credential and then reads one environment variable, once, at construction. A security scheme's authenticator (`auth/scheme_authenticator.mustache`) reads the variable the shared generator names for that scheme and field (`securitySchemeEnvVars`, `envVars`, `envName`: `{PREFIX}_{FIELD}`, or `{PREFIX}_{SCHEME}_{FIELD}` where two schemes share a field), resolves every credential argument (`\\ nil` defaults) through `BaseAuthenticator.credential/3` and then delegates to the base authenticator with concrete values. An authenticator built on its own (`BearerAuthenticator`, `BasicAuthenticator`, `ApiKeyAuthenticator`) reads `{PREFIX}_{FIELD}` through `credential/2` (the generic OAuth 2 and OpenID Connect ones read nothing and refuse a `nil` through `required_argument/2`, D422, D1001), where `{PREFIX}` is `envVarPrefix` (the option, else the API title without a trailing SDK). A value that was passed always wins (an explicit empty string still fails its own check), an empty variable is unset, and a credential found nowhere raises `ArgumentError` (`Missing the credential 'token': pass it, or set the environment variable X_TOKEN`) when the authenticator is built, so before the client. A bearer token and an API key may also be a zero-argument function (the token-provider callback, so it is the explicit value and wins over the environment), called for every request and checked like a passed value at call time; `inspect/1` still shows `***`. Not done: a provider for the OAuth2 client credentials or password (they are exchanged for a token already).
Where: `auth/base_authenticator.mustache` (`credential/2`, `credential/3`), `auth/scheme_authenticator.mustache`, `auth/*_authenticator.mustache`, `auth/oauth/*_authenticator.mustache`, `BetterElixirCodegen.renderSchemeAuthenticator`. Test: `test/scheme_authenticator_test.mustache` (every scheme: precedence, read once, empty and missing; it mirrors the source `scheme_authenticator.mustache` and the python and ruby SDKs have the same file), and the bearer, API key and basic authenticator tests for the standalone variables.

### Union accessors
Rule: a union module has `from_<variant>/1`, `<variant>?/1` and `as_<variant>/1` for every model variant of a oneOf or anyOf (`composedSchemas`, `isModel`). `from_` checks the struct and returns it (another value raises `ArgumentError`), `<variant>?` is `match?/2`, `as_` returns the value or `nil`. The predicate is `<variant>?`, not `is_<variant>`: Credo's `PredicateFunctionNames` rejects an `is_` prefix, the prefix belongs to guards, and the surface extractor keys `reservation?` and `is_reservation` alike. The first parameter of the predicate and of `as_` is named after the union module in snake case (`reserve_stock_response`) because the extractor drops the receiver by that name and so reads them as zero-argument accessors. Where: `models/model.mustache` (oneOf and anyOf blocks, `variantSnakeName` and `classSnakeName`). Test: `test/composed_schema_test.mustache`.

### Sibling default of a $ref property
Rule: a property that is a `$ref` to an enum with a `default` beside it starts at that default: `defstruct` writes `availability: :on_hold` from `vendorExtensions.siblingDefaultEnumVar` lower-cased, which is the atom the enum module defines. A pair must come after the plain atoms in `defstruct`, so `postProcessAllModels` sorts every defaulted property last, counting a sibling default (`hasStructDefault`); the shared sort on `defaultValue` alone would write `[:a, b: 1, :c]`, which does not compile. Where: `models/model.mustache`, `BetterElixirCodegen.postProcessAllModels`. Test: `test/object_serializer_test.mustache`, `BetterElixirCodegenTest.writesAPropertyAsADefaultedPairWhenItHasADefaultOrASiblingEnumDefault`.

### Manifest options
Rule: the generator options `repositoryUrl`, `homepageUrl`, `documentationUrl`, `issueTrackerUrl` and `authors` (comma separated) are written to `mix.exs` (`source_url`, `homepage_url`, Hex `maintainers` and a `links` map with Repository, Homepage, Documentation and Issues) and to the README `Package` list; an option that is not set writes nothing. The license is the shared `licenseId`, which already feeds `licenses` and the README. Every value goes through `ElixirModelDescriptor.DESCRIPTOR.stringLiteral`. The options live in `BetterElixirCodegen` (`putManifestProperties`) because the shared plumbing in `AbstractBetterCodegen` does not exist yet: when it lands, drop `putManifestProperties` and keep the data keys `authorList`, `manifestLinks`, `repositoryUrlLiteral`, `homepageUrlLiteral` and `hasAuthors` that `ElixirClientBlocks` reads, or rename them there.
Where: `mix_exs.mustache`, `readme.mustache`, `BetterElixirCodegen`. Test: `GenerateElixirClientTest.manifestOptionsReachTheMixProjectAndTheReadme` (the golden is generated with the five options).

### Container returns are strict (S1)
Rule: already satisfied by `convert_element/2`: a map or list of integers is checked element by element with the scalar `integer()` clause, so a fractional, quoted or boolean element raises `SerializationException` (`Expected Integer, got 1.5`). An element outside the int64 range is refused too (`serialization870`); the int32 range applies to a scalar model field or additional property declared `int32` (misc116), because the element descriptor is the width-less `integer()`.
Test: `test/object_serializer_test.mustache` (map and grid rows).

### Immutable models
Rule: already satisfied. A model is a struct and never mutates; the copy method is the struct update `%{model | field: value}`, documented in the README and SKILLS. No generated `with_` helper: it would only rename the language's own syntax.

### Unions
Rule: no change. A oneOf or anyOf here is the matched variant itself (see Union models above), so the typed factory is the variant's own struct constructor and the typed accessor is a pattern match or `is_struct/2`. A `Models.<Union>.build/1` that finds no variant raises `SerializationException`, which is the "rejects non-variants" rule.

### Documentation notes
README `Behaviours that differ from what you may expect` states the optional-versus-nullable collapse, the loud failure on an unknown enum or discriminator value, the joined repeated response header, that a binary response is a stream (see the Streaming section), and that `Configuration` and `TransportOptions` stay separate; README `Response compression` and `Versioning` and the `Raw responses` section name the compression negotiation, that the SDK does not log, and the support policy.

### Floor
Rule: the Elixir floor stays `~> 1.17` and OTP 27: 1.17 still gets security fixes, so it is not newer than the oldest supported release.

### Not done in elixir, with the reason
- F1151: a multipart file part is a `BodySource` (D234), like a raw binary body, and the SDK leaves a handle passed to `once` open. F1140: Req reads each redirect response whole, so a hop holds no connection to release. Both are the language's limit.
- F1154: the S8 rule is checked on the golden (`GenerateElixirClientTest.theServerTravelsInTheTrailingOptsAfterTheOptionsStruct`); there is no positional server argument.

## Decisions taken in round 4 (owner decisions of 2026-11-17)

### One credential per security scheme
Rule: `Client.new(authenticator, transport_options \\ nil, schemes \\ [])` takes the optional authenticator first and a keyword list second, one optional credential per distinct security scheme, named after the scheme in snake case (`pet_store_basic:`); the keys come from the shared `clientSchemes` data (printed as `snakeName`), a key that is no scheme raises `ArgumentError` (`Keyword.validate!/2`), and a client with neither an authenticator nor a credential raises `ArgumentError`. The client keeps the credentials in `client.schemes` (a map by the scheme's name in the spec) and hands them, with the authenticator, to every API struct (`Api.<Group>.new/4`, field `scheme_authenticators`). Each operation resolves its credential in `api.mustache`: `BaseApi.scheme_auth(api, [ids])` over the operation's own `vendorExtensions.op.securitySchemeOrder` (the first scheme it lists that the client holds), `nil` when none matches (the call then uses the client-level authenticator), and the no-auth sentinel for `securityNone` (`security: []`, or an empty list). The base URL comes from the authenticator, else the first credential in the spec's scheme order. There is no per-call scheme override: the options structs have no `auth` field (`hasAuthField` is gone from the template) and an `:auth` key in `opts` is rejected as an unknown key by `Keyword.validate!/2`. Where: `client.mustache`, `api/api.mustache`, `api/options.mustache`, `base_api.mustache` (`scheme_auth/2`), `BetterElixirCodegen.completeOptions`. Test: `test/client_test.mustache` (construction, host, unknown key, no credential), `test/base_api_test.mustache` (`scheme_auth/2`, precedence), `test/api/pet_api_test.mustache` (first scheme in the order wins, fallback, a scheme the operation does not name is never sent, no `auth` on the options), `test/api/store_api_test.mustache` (`security: []`, the inherited root requirement).

### Cookie values are raw or refused
Rule: a cookie value, from an operation's cookie parameter or from an authenticator, goes into the `Cookie` header exactly as given when every character is an RFC 6265 cookie-octet (`%x21 / %x23-2B / %x2D-3A / %x3C-5B / %x5D-7E`); any other character (space, double quote, comma, semicolon, backslash, a control character, a non-ASCII one) raises `ArgumentError` ("contains characters forbidden by RFC 6265") before a request is built, and the SDK never percent-encodes (the caller pre-encodes). Already so; round 4 added the tests. Where: `api/api.mustache` (operation cookie parameters), `base_api.mustache` (authenticator cookies). Test: `test/api/pet_api_test.mustache` (`delete_pet`: a table of illegal values, a table of legal values sent verbatim), `test/base_api_test.mustache` (the same two tables for an authenticator cookie).

### Graceful close
Rule: `Client.close/1` marks the client closed and is idempotent. A request that was admitted before it runs to the end, a request that starts after it raises `RuntimeError` "ApiClient has been closed and can no longer send requests" (the one canonical error), and what the SDK started for the client (the authenticators' token-manager and discovery processes, through `close/1` of each held authenticator) is stopped by whoever wins `DefaultApiClient.claim_release/1`: `close/1` when nothing is in flight, else the last admitted request to finish. `BaseApi.invoke_api_for_result` admits a request (`begin_request/1`) and leaves it in an `after` block (`finish_request/1`, then `claim_release/1`); the state is one `:atomics` word (bit 0 closed, the rest the in-flight count) and a second one for the release claim, changed by compare-and-exchange. While a request is in flight the client still serves that request's own follow-up calls (a token fetch, a retry): `send_request` refuses only a closed client with nothing in flight. Req and Finch own the HTTP pool, so no transport is released; a transport in `req_options` is never touched by the SDK (the forced elixir shape of "the SDK-created transport is released with the last request"). A client with a custom `api_client` that is not a `DefaultApiClient` is not counted. Where: `default_api_client.mustache`, `base_api.mustache`, `client.mustache`. Test: `test/client_test.mustache` (in-flight request finishes and the release follows it, new request refused, second close is a no-op, supplied transport untouched), `test/default_api_client_unit_test.mustache` (the counter).

### No validation at construction
Rule: a struct is built with `%Model{}`, which never validates a type or an enum member; validation (a wrong type, a missing required property, an unknown enum string, an unknown discriminator value) happens when a response is decoded and raises `SerializationException`. The enforced keys of a model are the one construction check, and a language feature. Already so; round 4 added the tests and corrected the docs ("not validated beyond inline enums" was wrong: an inline enum atom is checked when the model is encoded, not when it is built). Test: `test/object_serializer_test.mustache` (`constructing a model does not validate, decoding does`).

## Gate lessons (what broke the gate and how to avoid it)

- Generated code is verified only by the Docker specs, so a template edit is unproven until `etc/ci-local.sh check Elixir` is green (ElixirFormattingSpec, ElixirLintingSpec, ElixirClientSpec). `ElixirClientSpec` must exist and run in Gradle: its absence once hid Elixir from CI for months. Check that every language has the same Spec set.
- Credo `--strict` runs under `timeout -k 30 900` in ElixirLintingSpec. A hang at 0 percent CPU or a timeout is infrastructure: rerun solo before touching code. Never use `credo:disable-for-this-file`. Credo bans negated if/else (`if x not in [...], do: a, else: b`; invert the condition), prefers sigils over escaped-quote strings, enforces an arity limit after adding parameters, and wants test helper modules defined before use.
- Never pipe into `in` (`x |> in(list)` does not compile) and keep remote calls out of guards (`String.starts_with?`); pattern-match or use `when x in [...]`. Enum function names start lowercase (`{{value}}`, not `{{name}}`).
- Dialyzer is the slowest step: update every `@spec` when a type widens (`invoke_api/10`), write fully qualified typespecs (`PetstoreClient.Models.Pet.t()`), and use `MapSet.t()` for uniqueItems. Re-raise with `__STACKTRACE__`, never discard a variable silently under `--warnings-as-errors`.
- Compile warnings are errors (`mix compile --warnings-as-errors --force`): Jason duplicate keys in a map literal, a literal U+2028 or U+2029 character in a string (write the escape ` `), two files defining one module (parallel compilation breaks), an unused alias, `function_exported?` on an unloaded module (call `Code.ensure_loaded` first, Elixir 1.19 loads lazily), and `:preferred_cli_env` (use `def cli`).
- mix.lock: `src/spec/resources/generated/*/mix.lock` is gitignored in this repo, so a generated project resolves fresh dependencies. Pin ranges in `mix_exs.mustache` (`{:req, "~> 0.5"}`) and decompress gzip explicitly instead of trusting one Req version; never edit or commit a lock in the golden. `*.beam` and `erl_crash.dump` stay ignored. Do not redirect `MIX_BUILD_PATH` (it breaks discriminator module discovery).
- Test doubles and fixtures: canned responses need a body the decoder accepts once required fields are enforced (`body: "{}"` fails); `photo_urls` is a `MapSet`; `DateTime.from_iso8601/1` normalizes to UTC, so build offset DateTimes by hand; add `from_value/1` to doubles when the serializer calls it; do not redefine modules inside mocks. Redaction is by omission (`@derive {Inspect, except: ...}`), so assert absence of the secret.
- Req and tasks: the method is a lowercase atom, the proxy host a binary, UUID hex lowercase; catch errors inside `Task.async`, assert `Req.TransportError` or `Finch.TransportError` resiliently, and make every deadline (pool wait included) raise the timeout error. Compare anyOf keys through `attribute_map()`.
- Testcontainers ignores `TESTCONTAINERS_HOST_OVERRIDE` (read it explicitly) and leaks containers when Ryuk is disabled: add `ExUnit.after_suite` teardown and check `docker ps -q | wc -l` before a run. `mix deps.get` "Could not find a Mix.Project" in the formatting spec is a container flake; rerun solo. Install Elixir in devbox for a quick local `mix compile --warnings-as-errors` before the Docker loop.

## Decisions taken in the test-alignment round (ELIXIR behaviours of the shared catalogue)

### A client needs a host and a token at construction

Rule: `Client.new/1` refuses an authenticator or scheme credential whose host is nil or empty with `ArgumentError`, and a bearer token that is empty is refused when the authenticator is built, so no client is returned. Why: the other eleven SDKs refuse both at construction (`lifecycle 039`). Where: `client.mustache` (`new/3`), `auth/bearer_authenticator.mustache`. Test: `test/client_test.mustache` (`bhv lifecycle 039`).

### No User-Agent header when the transport user agent is nil

Rule: `TransportOptions.user_agent: nil` removes the SDK's own default. Req adds `req/<version>` through its `put_user_agent` request step, so `DefaultApiClient` removes that step from the base request when the user agent is nil. Mint 1.11.0 then adds `mint/<version>` itself, because `Mint.HTTP1.add_default_headers/2` runs `Headers.put_new("User-Agent", ...)` on every request that has no user-agent, and no connect or request option turns it off (Finch 0.24 and Req 0.5.18 pass the request straight to Mint). Omitting the header entirely would need a bypass of Mint's HTTP/1 request path, which is not done. A caller-set `User-Agent` still goes out as given. Where: `default_api_client.mustache` (`base_request/1`). Test: `test/default_api_client_unit_test.mustache` (`bhv options 061`, which asserts the wire value is nil or `mint/`, never the SDK default).

### Header values with CR or LF are refused before sending

Rule: Mint refuses a header value containing CR or LF before any byte is written, and the SDK surfaces that as a `NetworkException`. Where: nothing to change, Mint validates it. Test: `test/default_api_client_unit_test.mustache` (`bhv headers 031`).

- Trace context from the caller (#136): `:otel_propagator_text_map.inject` reads the process's context; the headers are built in the calling process (`Tracer.with_span`) (D95).

- **F15 (typed `additionalProperties`, #103).** The typespec is `%{String.t() => V}`, the model defines `additional_properties_type/0` (and `additional_properties_nullable/0`), and `capture_additional_properties` converts each extra through `convert_to_type` and raises on a null unless nullable.

## Streaming: binary responses (capability 1 of #114, D118 to D122)

### The transport returns an unread body
Rule: the `ApiClient` behaviour has the optional callback `send_streaming(client, method, url, headers, body, opts)` that returns an `ApiStreamResponse` struct (status, lower-cased headers, an `Enumerable` body of binaries and a zero-arity `close` function). There is no default method in a behaviour, so `BaseApi` checks `function_exported?` at call time and raises `RuntimeError` whose message is `<transport module> cannot stream: it does not implement send_streaming/6, ...` before anything is sent, so a transport written before streaming keeps working for buffered calls and never falls back to buffering (a module-style transport is checked for `send_streaming/4`). Retries and redirects are not in the callback: the retry loop and the 401 replay are in `BaseApi` (as in go and python), so the stream call reuses `attempt/5`, which closes a response that it retries or replays; the redirect loop is `DefaultApiClient.do_request_with_redirects`, whose hop is now `send_hop/8` (buffered or `{:stream, idle_timeout}`). A non-2xx response is returned like any other with its body open; `BaseApi` reads up to 64 KiB of it through `ApiStreamResponse.read_bounded/2` (which closes it) and raises the typed error with the operation's error schemas.
Where: `api_client.mustache`, `api_stream_response.mustache`, `base_api.mustache` (the `call` keyword carries `stream: true`, set by `api/api.mustache` for a binary operation, and `invoke_api_for_result/12` does the rest, so the hook, the headers, the authentication and the replay are the buffered code), `default_api_client.mustache`.
Test: `test/default_api_client_unit_test.mustache` (`bhv streaming 001`, `010`, `011`, `013`, `016`, `019`, `020`, `022`, `029`, `031`, `032`, `033`, each against `RawServer`, an in-process server on a raw socket), `test/base_api_test.mustache` (`008`, `012`, `014`, `015`, `017`, `018`, `030`), `test/client_test.mustache` (`021`), `test/api/pet_api_test.mustache` (`009`, through the shared mock server).

### One process owns an open body
Rule: `StreamBody.open/2` spawns an owner process that makes the request with Req's `into: :self` mode (the response comes back at the headers, with the body a `Req.Response.Async`) and relays the body one read at a time to whoever enumerates it, so a stream can be read from any process (`Req.Response.Async` can be read only by the process that made the request). Reads are `{:read, ref, from}` messages answered with `{:chunk, binary}`, `:done` or `{:error, exception}`. The owner is linked to the process that opened the body and monitors it, so a caller that is killed (the cancellation idiom, S7) releases the connection in any phase and one that exits normally releases it when the owner next waits; `close/1` unlinks before it kills. The owner decodes gzip and deflate with `:zlib` as the chunks arrive (a stream asks for `gzip, deflate` only, since br and zstd need the whole body, and a body encoded with anything else raises `ApiException` with the real status on its first read), drops `content-encoding` and `content-length` from the headers it reports (D92), and when the body ends before its declared `Content-Length` raises `StreamException`. Req and Finch run with `receive_timeout: :infinity` for a stream, because one socket setting cannot be both the header deadline and the idle timeout: the header phase is bounded by the caller waiting for the owner until the deadline (then the owner is killed and `NetworkTimeoutException` raised), and a read is bounded by `after idle_timeout` in the owner, which cancels the request and answers `NetworkTimeoutException`. A failure after the headers is a `StreamException`, a `NetworkException` with status 0 (`NetworkException.network_error?/1` is true for it). A transport that is not Finch (a `req_options` `:adapter` or `:plug`) answers with a whole body, which is delivered as one chunk.
Known limit: `into: :self` has no flow control (Finch sends every chunk to the owner as it arrives), so a consumer slower than the server leaves the unread chunks in the owner's mailbox. Req 0.8 adds `Req.stream/4`; the use of `into:` is confined to `StreamBody.run/3`, so a later move is internal.
Where: `stream_body.mustache`, `default_api_client.mustache` (`send_streaming/6`, `send_hop/8`), `transport_options.mustache` (`idle_timeout`, default 60000, `0` or `nil` disables it and is stored as `nil`).

### Closing the client cancels open streams
Rule: `DefaultApiClient.new/1` creates a public ETS table of the owner processes of its open bodies (`owners`), `close/1` sets the closed flag and sends `{:cancellation_token, :client_closed}` to each, and a cancelled owner answers every later read with the closed-client `RuntimeError` until the body is closed. The table belongs to the process that built the client; once that process has gone the table is gone and a body is no longer cancelled by `close/1`. A stream is not counted as in flight, so closing releases the authenticators at once.
Where: `default_api_client.mustache`, `stream_body.mustache` (`cancel_all/1`).
Test: `test/client_test.mustache` (`bhv streaming 021`).

### Binary operations return `ByteStream`
Rule: `BetterElixirCodegen.printStreamReturn` sets `streamsBinary` on `vendorExtensions.op` and rewrites `returnType` to `<module>.ByteStream.t()` for an operation whose `streamKind` is `binary`, so the typespecs, the docs and the behaviour all say `ByteStream`, and `api/api.mustache` puts `stream: true` in the call settings and passes no return type. `ByteStream` is a struct (`status_code`, `headers` and an opaque source) that implements `Enumerable` (a lazy `Stream.resource` that closes the stream when it ends, when the consumer stops early and when a read raises) and `Inspect` (status and bytes delivered only); `read_all/1` returns `{:ok, binary} | {:error, exception}` and `read_all!/1` raises, as the language's error idiom is tuples. `ApiResult.raw_body` is empty. `AbstractBetterCodegen.postProcessSupportingFileData` hands the README and SKILLS the first such operation (`binaryStreamOperation`) for the Streaming example. A binary operation fails with the unsupported error on a transport without `send_streaming`: the accepted breaking edge of D119.
Where: `BetterElixirCodegen`, `api/api.mustache`, `byte_stream.mustache`, `readme.mustache`, `skills.mustache`.
Test: `test/api/pet_api_test.mustache` (`bhv streaming 009`, `bhv operations 045`), `bhv streaming 029`, `022`.

## Streaming: JSON Lines and server-sent events (capability 2 of #114, D120 to D122)

### Stream-only operations
Rule: `BetterElixirCodegen.printStreamReturn` also sets `streamsSse`, `streamsJsonLines` (only for `streamOnly`), `streamsAny`, `streamTyped` and `streamItem` and rewrites `returnType` to `<module>.SseStream.t()` or `<module>.JsonLinesStream.t()`. `api/api.mustache` emits, for such an operation, no `op`, `op!` or `op_with_http_info` (and no callbacks for them) but the private `<helperName>_call_params` that every operation has (its call is made with `stream: true`) and the public `op_stream` and `op_stream!`. The stream settings are keys of `opts` (`Keyword.validate!` lists them); `:idle_timeout` is a per-call setting (`BaseApi.call_settings`, passed to `send_streaming`). `AbstractBetterCodegen.postProcessSupportingFileData` hands the README and SKILLS the first operation of each kind (`sseStreamOperation`, `jsonLinesStreamOperation`).
Where: `BetterElixirCodegen`, `api/api.mustache`, `base_api.mustache`, `readme.mustache`, `skills.mustache`.
Test: `test/api/store_api_test.mustache` (`bhv streaming 028`).

### Carriers, parser and reconnect
Rule: `EventStream` holds the incremental line splitter (CR, LF and CRLF, with a CR at the end of a chunk and an LF at the start of the next as one line end; BOM dropped; an over-long line ends the list with `{:error, exception}` so the lines before it are still delivered), the WHATWG parser and `reconnect_wait/5`. `JsonLinesStream` and `SseStream` are structs implementing `Enumerable` through `Stream.resource`, so stopping early or a raise closes them; the SSE state (parser, connection continuation, queue, consecutive failures) is the resource accumulator and an ETS cell holds the current connection, the closed flag and the last event id so that `close/1` works from any process. `close/1` deletes the table (it would otherwise live as long as the process that opened the stream), so a missing table means closed: the reader writes through `put/2`, closes a connection that was made while the stream was being closed, and `inspect/1` shows an empty last event id afterwards (test `langelixir095`). A clean end counts as a failure against `:max_reconnects` (`StreamException` when exhausted; 0 ends quietly), a lost connection is a `NetworkException`-family raise from the read (idle timeout included), a retryable status is 408, 429 and 5xx, and the first request is made by the operation call. Each request is `op_open` again, with `Last-Event-ID` only when the id is not empty and `Cache-Control: no-cache` and `Accept-Encoding: identity` unless the caller set them.
Where: `event_stream.mustache`, `sse_stream.mustache`, `json_lines_stream.mustache`, `server_sent_event.mustache`.
Test: `test/event_stream_test.mustache` (the shared parser table, the one new test file, mirrors the Java `EventStreamTest`), `test/base_api_test.mustache` (`sse006`, `007`, `013`, `015`, `018` through the call pipeline and `RawServer`), `test/default_api_client_unit_test.mustache` (`streaming006`, `007`).

## Uploads (capability 3 of #114, D121)

### Streamed multipart file parts (D234)
Rule: a multipart file part, and each element of a list of files, is a `BodySource` in the per-operation options, the type a raw binary body takes. The multipart body is written as pieces: the framing and the text and JSON parts in memory, each file part read from its own source as the body is sent, with `Content-Length` when every part's length is known and chunked otherwise. It is replayed for a retry, a 307 or 308 and the 401 replay only when every file part is replayable; a single-use file part is never retried and a redirect that would resend it raises `Refusing to replay a streamed request body`. A file part takes the field name as its filename.
Why: no file part is held whole in memory, and the twelve SDKs share one file type (owner decision 2026-11-30).
Where: `MultipartFileParts.retype`, `body_source`, `base_api`, `default_api_client`, `readme`, `skills`.
Test: `base_api_test` (`bhv operations 900` against a local recording server, retries003, retries006).

### A raw binary body is a `BodySource`
Rule: `DecidedBody.retypeStreamedUpload` runs before the shared pass and sets the body type of an operation whose body is `format: binary` (not multipart, no form parameters) to `<module>.BodySource.t()`, so the typespecs and the behaviour say `BodySource`. `api/api.mustache` calls `BodySource.validate!/1` (a binary raises `ArgumentError`, use `BodySource.of/1`) and tags the body `{:raw_body, source}`, which `BaseApi` passes to the transport unchanged. `BodySource` (`body_source.mustache`) is a struct with `of/1`, `of_file/1`, `from_factory/2` (a function that returns a fresh `Enumerable`, optionally with a length) and `once/2` (an `Enumerable` or an open IO device, optionally with a length); `open/1` gives the transport what to send and its length. Its `Inspect` and `String.Chars` show the kind and the length, never the content.
Rule: `DefaultApiClient.hop_body/2` opens the source for every hop of the redirect loop: bytes in memory go to Req as iodata, anything else as a lazy stream, with `Content-Length` when the length is known and none (so Mint sends it chunked) when it is not. A source read from a file is closed by the stream itself; an IO device the caller passed is only read, never closed.
Rule: `BaseApi.replayable?/1` is false for a single use `BodySource`, so a 5xx, a 429, a network error and the 401 replay return the first result unchanged. In the redirect loop a single use body on a 307 or 308 (any redirect that keeps the method) raises `ApiException` with the message `Refusing to replay a streamed request body` and the redirect status; the body is never buffered. A replayable source is opened again for the replay.
Rule: `SseStream.open/3` takes `:single_use_body` (set by the stream operation from `BodySource.single_use?/1`), which turns reconnecting off whatever `:max_reconnects` says.
Where: `BetterElixirCodegen`, `body_source.mustache`, `api/api.mustache`, `base_api.mustache`, `default_api_client.mustache`, `sse_stream.mustache`, `api_client.mustache`.
Test: `test/base_api_test.mustache` (`bhv streaming 023` to `027`, each against `RawServer`, whose `read_body/2` reads a chunked or Content-Length body), `test/event_stream_test.mustache` (`bhv sse016`), `test/api/pet_api_test.mustache` (the binary upload tests send `BodySource.of/1`).

## Pagination (#163, D123, D124)

### The detector is shared, the Elixir templates render it
Rule: `AbstractBetterCodegen.populatePaginationDecorators` computes `vendorExtensions.op.pagination` and `hasPagesMethod`/`pagesMethodName` (`list_items_pages`); `api/api.mustache` renders, for each paged operation, a `@callback` in the behaviour and `<op>_pages(api, ..., options, opts)` with the parameters of the plain function. `AbstractBetterCodegen.postProcessSupportingFileData` hands the README and SKILLS the first paged operation as `pagedOperation`. The fake module of the behaviour test (`test/fake_group.mustache`) implements the new callback.
Where: `api/api.mustache`, `test/fake_group.mustache`, `BetterElixirCodegen`.
Test: `test/base_api_test.mustache` (`bhv pagination 024`, `025`, `026`, `030`, `032`).

### `%Paginator{}`, `%Page{}`, `PaginationException`
Rule: `Paginator` (`paginator.mustache`) is a struct built by the hidden (`@doc false`, D1031) `of_cursor/6` (its `has_more` is nil for a token list), `of_offset/5`, `of_page/5`, `of_link/4` and `of_next_url/5` and implements `Enumerable` of the items (`reduce/3` over `Paginator.items/1`; `count`, `member?` and `slice` return `{:error, module}`, so `Enum` reads it). `items/1` and `pages/1` return lazy `Stream`s built with `Stream.resource/3`, so nothing is read before the first element, one request is made per page and there is no read-ahead, and each enumeration starts again from the starting position. A failed page (`{:error, exception}` from `<op>_with_http_info`) is raised, never returned, from the read that needed it, after the earlier items were delivered. An absent, `nil` or empty cursor ends the list; a cursor equal to the one just sent (or a Link to the page just read, or to a foreign origin) is held back: the page it arrived with is delivered and the next read raises `PaginationException`. `Page` has `items`, `next_cursor` and `result` (the `ApiResult`). `PaginationException` (`errors/pagination_error.mustache`) is in the root error family (`exceptions/0`, `errors/0`) and is neither a network error nor an API error; `request_path` is the path without the query. The RFC 8288 Link parser is private to `Paginator` (a separate file would be an extraneous role).
Where: `paginator.mustache`, `page.mustache`, `errors/pagination_error.mustache`, `errors/root_error.mustache`, `main_module.mustache`.
Test: `test/base_api_test.mustache` (`bhv pagination 001` to `003`, `007` to `023`, `027`, `028`, `031`), through `paged_server/1`, a `RawServer` that answers per cursor.

### Each page is an ordinary call; a `Link` or next URL page replaces the path
Rule: a token page calls `<op>_with_http_info` with `%{options | cursor: token}`, so retries, timeouts, redirects, authentication, redaction and per-call options apply to every page. A `Link` or next URL operation (`isUrlPaged`) fetches a next page with `<op>_with_http_info` and the next URL as `request_url` (`BaseApi.follow_page/2`, which also drops the raw query), so it replaces the path and the query parameters, and `build_request` joins an authentication query to a URL that already has one with `&`. The origin of a next URL is checked against `config.base_url`.
Where: `api/api.mustache`, `base_api.mustache`, `paginator.mustache`.
Test: `bhv pagination 007`, `008`, `023`, `027`, `029`.

### Id, offset, page and next URL styles
Rule: an id list (`of_cursor/6` with a `has_more`) passes the `last_id` or `next_cursor` of each page as the next starting cursor and ends when `has_more` is false. An offset list (`of_offset/5`) sends the offset that is past the items received (the offset sent, or 0, plus the count), and a page-number list (`of_page/5`) sends the next page number (the page sent, or 1, plus one); both end on an empty page or when a declared `has_more` is false, so their next position is computed from the items, never read from the server. A next URL list (`of_next_url/5`) reads the URL from the body of each page through the same `:link` path as a `Link` list, and ends when the property is absent, `nil` or empty. A cursor, offset or page that does not advance raises `PaginationException`, as a token cursor does. The `Paginator` `next` field takes the decoded page for cursors and the whole result for `:link` lists.
Where: `paginator.mustache`, `api/api.mustache` (one branch per style; the `isId`, `isOffset`, `isPage` and `isBody` blocks), `readme.mustache`, `skills.mustache`.
Test: `bhv pagination 004` (offset), `005` (page number), `006` (id cursor), `029` (next URL in the body and a refused foreign origin), `024` (the paged function names).
Language impossibility: none. Elixir needs no runtime type for the cursor, so the offset and page styles are plain integers.

### Response media type and typed response headers (D167, D168)

Rule: a caller picks the response media type with the per-call `Accept` header (`headers: %{"Accept" => "image/png"}`), which `BaseApi.put_header/3` puts in place of the declared list in any letter case, so exactly one Accept is sent. An operation whose 2xx responses declare headers gets `<Module>.Api.ResponseHeaders.<Operation>ResponseHeaders` (`lib/<package>/api/response_headers/`, rendered from `api/response_headers.mustache` by `AbstractBetterCodegen.writeResponseHeadersFiles`), whose `from_headers/1` reads `ApiResult.headers` case-insensitively into typed `nil`-able fields and raises `SerializationException` for a value that does not parse; only the parse functions a struct needs are emitted. D294: an operation whose 2xx responses declare several media types with different schemas gets one extra function per non-primary type, named by the suffix table (`get_pet_photo_jpeg`, `get_pet_photo_png`), which sends only that type in Accept. D295: a 4xx, 5xx or default response that declares headers gets its own `<Module>.Api.ResponseHeaders.<Operation><Status>ResponseHeaders` (Status is the code, `Client`, `Server` or `Default`), read the same way from the error's response headers. Why: shared decisions. Where: `base_api.mustache`, `api/response_headers.mustache`. Test: `test/api/pet_api_test.mustache` (`operations 501`, `operations 502`, `operations 503`), `test/api/store_api_test.mustache` (`headers 501`, `headers 502`, `headers 802`, `headers 803`).

### Deprecated security schemes, device authorization and HTTP Digest (D190-D192)

- D190 (#91): `auth/scheme_authenticator.mustache` adds the deprecated-scheme sentence to the `@moduledoc` when `schemeDeprecated` (never `@deprecated`), and `metadata_url/0` with `@doc` and `@spec` (a `ElixirModelDescriptor.DESCRIPTOR.stringLiteral` literal) when `hasOAuth2MetadataUrl`. Test: `bhv authscheme 700` in `scheme_authenticator_test` (first scheme with a metadata URL, `metadataUrlTest`).
- D191 (#92): `auth/oauth/oauth2_device_authorization_authenticator.mustache` holds both `DeviceAuthorization` and the authenticator; the device request goes through `OAuth2TokenManager.post_form/3` and `lifetime_seconds/1` (`@doc false`), the poll through `exchange/3`; the `:sleep` and `:clock` options of `new/6` are the test seams. Test: `bhv authoauthtwodevice 700`-`706` in `oauth2_token_manager_test` (706 rendered over `perSchemeAuthEntries` `deviceTest`).
- D192 (#89): `auth/digest_authenticator.mustache` (`DigestAuthenticator`, the challenge and nonce count in an `Agent` started by `new/3`, the `cnonce_source` struct field the test seam); the challenge contract is duck-typed, `authorization/3` and `accept_challenge/2` exported (`challenge_authenticator?/1` in `base_api.mustache`): `build_request` adds the answer for the method and request target, and `reauthenticate/2` feeds a 401's `WWW-Authenticate` to it when no token can be dropped, so the replay shares the token path (buffered and streamed). Test: `bhv authdigest 700`, `701`, `704`-`706` in `basic_authenticator_test`, `702`, `703` in `base_api_test` (`DigestStreamApiClient`, `ScriptedApiClient`).

### Tuples (issue #85, prefixItems)

Rule: a tuple schema is the language's native tuple as the public type. The `Models.<Name>` module of a tuple model has no struct: `@type t :: {float(), float(), String.t()}` (element types from each item's normal mapping), `tuple_arity/0`, `element_types/0` (the element descriptors in index order), `build/1` (decode a JSON array, raising `SerializationException` for a non-array or any other length) and `serialize/1` (encode the elements in index order). The shared Java model sets `isTuple` and `tupleArity`, and the template reads only those. A nested tuple field is walked by `ObjectSerializer.sanitize_field_value/2` (a tuple value whose declared type has `tuple_arity/0` goes to that module's `serialize/1`), decoded by the `convert_to_type/2` branch that calls `build/1`, and a null element of an array of tuples raises. Why: a native tuple is the idiomatic type and needs no wrapper; a struct would hide the arity behind field names; Elixir has no tuple behaviour that every value could share, so the module owns the arity check. Where: `models/model.mustache` (the `vendorExtensions.isTuple` branch inside `anyOf`), `object_serializer.mustache`, `skills.mustache` (the ModelCopy example skips a tuple model). Test: `test/object_serializer_test.mustache`, describe "tuple models" (GeoPoint round trip, array order, and the shorter and longer arrays). Known risk, not verified: `constraint_validator.mustache` matches constrained models as structs, so a tuple model whose items carry constraints is untested there.

## Differences from before the shared generator

Each is an intended difference, classified as naming, ordering or a bug fixed:

- `openapi_types/0`, `json_key_order/0`, `attribute_map/0` and the typespec list properties in schema declaration order, inherited properties first; `defstruct` puts the defaulted ones last. Ordering.
- A model inside a list, map or set is named in full in a typespec (`[MyApi.Models.Pet.t()]`, not `[Pet]`), and a `uniqueItems` query parameter is typed `MapSet.t(T)`, not `list()`. Bug fixed: a bare alias names no module.
- An enum default is the member's atom, also in a list and for a value written `1` for the member `1.0`. Bug fixed: the wire string was quoted as an atom that the decoder never builds when the member name differs.
- A required `const` or one-value `enum` stays in `@enforce_keys` and has its value as the `defstruct` default. As before, `required_fields/0` does not list it, so a payload without it decodes to the value. A required boolean `enum: [true]` is now enforced too, and a variant's one-value discriminator property now shows its default. An optional one-value enum starts at its value. Consistency across constants.
- A required property with a `default` written beside its `$ref` is no longer in `@enforce_keys`, like any other required property with a default. A change of behaviour.
- An inline enum is named from the wire name (`WIDGETEnum`), and an integer enum declared `format: int32` is range checked like any int32. Naming and bug fixed.
- A schema that only refers to a union (`AliasOfUnion`) is that union, not a struct with one `text` field. A `oneOf` with a discriminator and no mapping is matched by the schema name, and by shape when the value names no variant. Also, a mapping entry to a type outside the union is no longer written. Bug fixed.
- A map member of an `anyOf` is typed `%{String.t() => T}`, not `AnyType`, so a payload that matches no variant now raises. Bug fixed.
- A `deprecated` property written as a `$ref` or as a union with `null` is documented as deprecated. Bug fixed.
- An empty JSON object matches a union variant that can be built from it, instead of failing as no variant. Bug fixed.

## Parity review of issues #690 to #864

Each rule is Elixir's reading of a cross-language rule. The text of a message is the one the review chose; the shared layer may still change it.

- An unknown enum value is `Unexpected value 'x' for enum Name` (the property name for an inline enum), a missing discriminator is `Missing discriminator property 'p' in Model`, an unknown one is `Unknown discriminator value 'x' for Model` (`ObjectSerializer.missing_discriminator!/1`, `unknown_discriminator!/2`). A read of a closed `ByteStream` says `The byte stream is closed`; a used-up call timeout says `Request timed out after N ms`. Tests: `object_serializer_test` (serializationobject024, 076, errors076), `composed_schema_test` (unions015, 016), `default_api_client_unit_test` (streaming019, transport070). Bugs fixed.
- A CR, LF or NUL in any merged request header is an `ArgumentError` (`Header 'X' must not contain CR, LF or NUL characters`) before anything is sent; a multipart field name and file name have one text each at every depth. Test: `default_api_client_unit_test` (headers031), `base_api_test` (serialization057, langelixir032, 105). Bug fixed.
- The properties of a nested multipart part follow the declaration order of the model (`nested_body_parts/3` reads the JSON as ordered objects). Test: langelixir104. Bug fixed.
- The `$` of a schema pattern is the end of the whole value, so a pattern is compiled with each unescaped `$` outside a character class written `\z` (Elixir's `Regex` has no `dollar_endonly` modifier). Test: `store_api_test` (models707 rows). Bug fixed.
- An anyOf keeps every variant that decodes and no longer drops one that shares no key with the payload (D64); a `oneOf` resolved by shape still does. The merged object of an anyOf is written in the order of the variants and of their properties, and an empty `AnyOfComposite` is refused when written. Tests: langelixir094, 112, 113, unions009. Bugs fixed.
- An additional property named like a declared property never reaches the wire, set or not (models010). Bug fixed.
- `ObjectSerializer.equal?/2` compares models, lists and maps by value, decimals included, because `==` on two `%Decimal{}` compares coefficient and exponent (models018). `==` is not changed: a struct cannot override it.
- An expired access token with no refresh token raises `OAuth2TokenException` (`The access token has expired and no refresh token is held`) and sends no request, in both the authorization code and the device flow (langelixir108). `poll_for_token/3` takes `:cancellation_token` (langelixir109). A negative or malformed device `interval` and `expires_in` is 0 (langelixir110).
- A renewal after a 401 that fails with any SDK error but a cancellation leaves the 401; a cancellation is raised (langelixir124). The OpenID Connect discovery GET is retried under the transport's retry settings, the token POST is not (authoidc055).
- A discovery document that does not parse is `OIDC discovery document is not valid JSON`; one that is not an object is `... is not a JSON object` (langelixir103). A bad CA file says `failed to parse CA certificate from "path": no PEM blocks found`.
- Several credential cookies are written in the order of the security requirement, and an empty `Cookie` header of the caller counts as absent (langelixir122, 123). A per-call `Cookie` header is still joined with the credential cookie.
- An error body in an API error is cut at 1 KiB on a character boundary and the bytes left out are counted from the cut (errors075). A secret nested in a struct prints as the placeholder through its own `Inspect` (langelixir114).
- The public surface gained `ResponseHeaders.names/1`, `SseStream.last_event_id/1` (the id is held while the stream is open; the counters and the closed flag of a stream are private and shown by `inspect`, D408 and D1032), a `Page` text form `#Mod.Page<items: N, status_code: S>` and `Mod.version/0`. `BodySource.multipart/1` is hidden from the documentation. A contact of the document is the Hex maintainer when the `authors` option is empty (`ElixirClientBlocks.maintainerNames`; the golden sets the option, so it shows no change).
- `errors/api_exception.mustache` and `test/api_exception_test.mustache` are named after the type. The pagination tests that need no petstore name are in `test/paginator_test.mustache`; the others stay in `base_api_test` because they share its `RawServer`.
