# Java SDK generator

The java generator (`java-plus`) emits a Maven project for Java 21 or newer (the pom compiles with `<release>21</release>`; the spec container is `maven:3.9-eclipse-temurin-25-alpine`, and the pom's OpenRewrite recipe is `UpgradeToJava25`). The HTTP stack is the JDK's own `java.net.http.HttpClient` (`DefaultApiClient`), with Jackson 2.19 (`jackson-databind`, `jsr310`) for JSON, optional `dec` (brotli) and `zstd-jni` codecs for response decoding, and an optional OpenTelemetry API for trace context. Tests run under JUnit 6 with AssertJ, JUnit parallelism enabled through `junit-platform.properties`, and Testcontainers for the chasm and squid fixtures. Compilation runs with `-Xlint:all`, `failOnWarning`, Error Prone and NullAway at error level; the pom also wires Spotless (google-java-format 1.28.0), Checkstyle (the bundled `google_checks.xml`), SpotBugs, JaCoCo, javadoc with `failOnWarnings` and OpenRewrite. The codegen class javadoc still says "Apache HttpClient"; that is stale, nothing in the templates imports it.

## Read first

- [Shared generator rules](../AGENTS.md), where every cross-language decision is written once.
- [Repository root rules](../../../../../../../../../AGENTS.md).
- Codegen class: [BetterJavaCodegen.java](BetterJavaCodegen.java).
- Templates: `src/main/resources/templates/java/` (the pointer file there leads back to this one).
- Spec classes: `src/spec/java/io/github/mridang/codegen/spec/java/` (`JavaSpec`, `JavaBuildSpec`, `JavaClientSpec`, `JavaStaticAnalysisSpec`, `JavaRewriteSpec`, `JavaFormattingSpec`, `JavaReservedWordsSpec`, `JavaGraalWasmSpec`, opt-in with `-Dwasm.graal=true`).
- Golden: `src/spec/resources/generated/java/` (never hand-edit; regenerate).

## Layout

| Path | What lives there | Edit this to change |
|---|---|---|
| `generators/java/BetterJavaCodegen.java` | type mapping (`BigDecimal`, `java.time`, `InputStream`, `byte[]`), reserved words, `Error` to `ModelError`, spec-derived `artifactId` and User-Agent, supporting-file list, `hasMultipleConsumes` flag | type mapping, which files are emitted, Maven coordinates |
| `templates/java/errors/*.mustache`, `api_exception.mustache`, `root_exception.mustache` | the error tree (`*Exception` suffix), `ApiException` and `fromResponse` | error classes and messages |
| `templates/java/auth/**`, `authenticator.mustache` | Basic, Bearer, ApiKey authenticators, the composed per-scheme wrappers (`scheme_authenticator.mustache`), and `auth/oauth/*` token manager, flows and OIDC | auth behaviour |
| `templates/java/default_api_client.mustache`, `transport_options.mustache`, `configuration.mustache`, `client.mustache` | redirects, deadline, decompression, proxy and TLS, builders, the `Client` facade | transport options and wire behaviour |
| `templates/java/object_serializer.mustache`, `value_serializer.mustache`, `base_api.mustache`, `header_selector.mustache` | Jackson mapper, path, query, header and form encoding, multipart, response routing | serialization |
| `templates/java/models/model.mustache` | plain models, enums, oneOf/anyOf unions, allOf parents | models |
| `templates/java/api/*.mustache` | per-tag API classes, per-operation `*Options` classes, server variants | operation surface |
| `templates/java/test/**` | the emitted JUnit tests (extend these; never add a test file) | generated tests |
| `templates/java/pom.mustache`, `checkstyle_suppressions.mustache`, `dev_dependencies.mustache`, `editorconfig.mustache`, `makefile.mustache`, `reflect_config.mustache` | build file, named Checkstyle suppressions, dev-dependency list, GraalVM reflection config | dependencies, compiler and lint flags |
| `templates/java/byte_stream.mustache`, `api_stream_response.mustache`, `errors/StreamException.mustache` | `ByteStream` (the binary response carrier), `ApiStreamResponse` (the transport result with an unread body), `StreamException` | streaming types |
| `templates/java/call_hook.mustache`, `call_info.mustache`, `call_observer.mustache`, `call_outcome.mustache`, `retry_info.mustache`, `open_telemetry_call_hook.mustache` | the call hook types (one public type per file) and the OpenTelemetry adapter; `base_api.mustache` calls the hook, `configuration.mustache` and `client.mustache` carry it | hook and telemetry behaviour |
| `templates/java/readme.mustache`, `skills.mustache`, `usage_statements.mustache`, `credentials_per_scheme.mustache`, `examples/Quickstart.mustache` | README, SKILLS.md and the shipped quickstart | docs and examples || `src/main/resources/reserved-words/java.txt`, `src/test/resources/scripts/JavaKeywords.java` | reserved words, pinned by `JavaReservedWordsSpec` | escaped identifiers |

## Idioms (deliberate differences from the other eleven)

| Topic | What java does | Why |
|---|---|---|
| Error suffix and caller mistakes | `*Exception`; caller mistakes raise `IllegalArgumentException` or `IllegalStateException` | the JDK's own exception classes |
| Cancellation | a thread interrupt surfaces as `java.util.concurrent.CancellationException`, never the timeout error (S7) | the platform primitive per call; `TransportOptions.builder().cancellationToken(CancellationToken)` is the client-level cancellation (D202), which interrupts the calling thread up to the headers; an open stream body follows the token (`StreamBody.followToken`), so cancelling it aborts the connection and the next read raises `CancellationException("The call was cancelled")` |
| Lifecycle | `AutoCloseable.close()`, graceful and idempotent | try-with-resources |
| Client credentials per scheme | `Client.builder(host)` with one setter per scheme, `.transportOptions(...)`, `.build()` | java has no named or optional constructor arguments; a builder is how it spells one optional argument per scheme |
| Optional arguments | `@Nullable` parameters plus overloads; the caller passes `null` | java has no default arguments |
| Per-operation optionals | a generated `<Operation>Options` class passed last | no named or optional arguments |
| `ServerVariable` | its own file `ServerVariable.java` | one public top-level class per `.java` file |
| Union wrappers | no `actualInstance` member: the decoded value is itself the variant through a polymorphic base class | Jackson polymorphic deserialization |
| `ObjectSerializer`, `ValueSerializer`, `HeaderSelector` | package-private | hides Jackson from the public surface |
| `parseJson` | no separate helper; Jackson parses and applies the depth limit | standard library parser |
| Cause chaining | no `cause` member on `SerializationException`; `OAuth2TokenException` takes an optional cause in its constructors | `Throwable.getCause` already exists |
| Auth-header accessor | one synchronous `getAuthHeaders` | the HTTP client is synchronous |
| Per-scheme authenticator wrappers | composed (hold a base authenticator), not subclasses; `instanceof` the base is false | the three base authenticators are `final` so SpotBugs `CT_CONSTRUCTOR_THROW` stays quiet |
| Model named like a `java.lang` type (`Error`, `Runtime`) | generated as `ModelError`, `ModelRuntime` | would shadow the `java.lang` type (Error Prone `JavaLangClash`) |
| Reserved words | `true`, `false`, `null` and `_` are escaped too | they are illegal identifiers though not keywords (D44) |
| `format: number`, `decimal` | `BigDecimal` | precision-preserving, like kotlin and csharp |
| `format: binary` | `BodySource` for a raw request body, `ByteStream extends InputStream` for a success response (D119, D121) | the response is read as consumed and the request is sent as it is read |
| Doc comments | `///` markdown doc-comments allowed; `//` line comments rejected in `src/main` | Java 23+ markdown doc-comments and `JavaFormattingSpec` |

## Settled decisions (do not re-open in review)

The 2026-11-16 session decisions come first. The rules are written once in the shared file; each entry here says how java realises it. Where a decision is not landed in java yet, the entry says so.

### Injected transport is `java.net.http.HttpClient` (S9, 2026-11-16)
Rule: the client builder accepts a caller-supplied `java.net.http.HttpClient`, keeps the SDK defaults applied, never closes the caller's client and fails fast when it conflicts with the SDK's own proxy, TLS or pool settings.
Why: every SDK generator compared (OpenAI, Stainless, Speakeasy, Fern, Azure, Stripe) accepts the standard client object.
Where: `client.mustache`, `default_api_client.mustache`, `transport_options.mustache` (`TransportOptions.builder().httpClient(...)`). Landed.
Test: `ClientTest`, `DefaultApiClientUnitTest` (add rows there).

### Cancellation is the platform's interrupt (S7, 2026-11-16)
Rule: java has no new parameter; a thread interrupt during a request surfaces as `CancellationException` ("The call was cancelled") and is never rewrapped as `NetworkTimeoutException`. D202: the SDK-owned `CancellationToken` on `TransportOptions` cancels every call of the client by interrupting the thread making it; `DefaultApiClient.withClientCancellation` registers the thread for the call and clears an interrupt it caused when the call ends.
Why: the interrupt is what Java callers already use; a shared `RequestOptions` wrapper is less natural than the native handle.
Where: `default_api_client.mustache` (the `InterruptedException` branch builds the `CancellationException`).
Test: `DefaultApiClientUnitTest`.

### Parameter order is fixed (S8, 2026-11-16)
Rule: required parameters, then the server, then the `*Options` object, always, whether or not the operation has security; adding security never moves an argument.
Why: a positional options parameter inserted before the server silently broke existing server-only call sites.
Where: `api/api.mustache`, `BetterJavaCodegen.serverPlacement` (`operation/ServerPlacement`) and `BetterJavaCodegen.populateOperationDecorators` (`callArgsNullServer`). Landed.
Test: `test/api/*ApiTest.mustache` (golden `PetApiTest`).

### allOf with a discriminator uses class inheritance, once (S4, 2026-11-16)
Rule: only the allOf-plus-discriminator parent is a superclass (`extends {{parent}}` in `model.mustache`); a model reused in two unions is not re-parented, unions use the polymorphic base and `@JsonTypeInfo`/`@JsonSubTypes`.
Why: a Java class has one parent. F802 (the `DeprecatedFood` union re-parents `DryFood` and `WetFood`) is the bug this closes.
Where: `models/model.mustache`. Not landed: F802 needs a shared-Java fix (`DiscriminatorWiring.setParent` keeps the first union that claims a child).
Landed (#104): the shared pass `DiscriminatorWiring.markClassicInheritance` marks the base (`x-allof-base`), its children (`x-allof-child`) and the inherited properties (`x-inherited`). The base is an abstract class with `@JsonTypeInfo`/`@JsonSubTypes`, the common fields and one protected constructor and no builder; a child declares only its own fields, passes the common ones through `super(...)` (`superArgs`, set by `BetterJavaCodegen.decorateClassicDiscriminatorChild`) and repeats the type info with `defaultImpl` so it still decodes as itself. Why no builder on the base: a static `builder()` or `toBuilder()` in both classes would clash on the return type. An unknown value fails with Jackson's invalid-type-id error naming it.
Test: `test/ComposedSchemaTest.mustache` (`AllOfDiscriminatorTests`, bhv unions 301-304, bhv serializationobject 301).

### Required plus nullable keeps the key (S5, D66, 2026-11-16)
Rule: a required nullable property must be present on decode (missing is an error), an explicit null is a legal value and is kept, and encode always writes the key, null when unset.
Why: OpenAPI separates required from nullable; java used to accept a missing key. D66 puts `@JsonInclude(ALWAYS)` and `required = true` on the creator parameter without `requireNonNull`.
Where: `models/model.mustache`, `object_serializer.mustache`. F215 is open for the decode side.
Test: golden model tests and `ObjectSerializerTest`.

### Strict containers (S1, 2026-11-16)
Rule: a response that is a container of primitives (`Map<String,Integer>`, `List<List<Integer>>`) is checked element by element like a single primitive.
Why: container returns bypassed the strict primitive checks in seven SDKs, java among them.
Where: `object_serializer.mustache`, `base_api.mustache`. Landed in wave 2: the mapper's coercion rules already apply to every container element (see Decisions taken in wave 2).
Test: `ObjectSerializerTest`, `BaseApiTest`.

### Content parameters use the SDK serializer (S2, D50, D80, 2026-11-16)
Rule: a `content:` parameter is encoded through `ObjectSerializer.serialize` in every location (query, header, path, cookie), the same bytes as the other eleven.
Why: twelve different JSON encoders produced twelve byte forms. The query branch is already canonical; header, path and cookie are open.
Where: `api/api.mustache`, `value_serializer.mustache`.
Test: `ValueSerializerTest`, golden `PetApiTest`.

### Schema constraints are not enforced (S3, D55, 2026-11-16)
Rule: `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`, `multipleOf`, `minItems` and `maxItems` are never checked client-side; the server owns validation. The README documents it in the section "Schema constraints".
Why: only python enforces them (natively through pydantic); java would need Bean Validation at the cost of a dependency and a second source of truth.
Where: `models/model.mustache`, `readme.mustache`.
Test: none by design; do not add enforcement.
Opt-in (D189): `Configuration.builder().validateConstraints(true)` runs the package-private `api/ConstraintValidator.java` (`constraint_validator.mustache`, fed by `constraintModels`) from `BaseApi.invokeCall` before the hook and the send; it throws `IllegalArgumentException`. Tests: `BaseApiTest.ConstraintValidation` (`models706`-`models709`).

### uniqueItems arrays are written sorted (S6)
Rule: a set of strings is written in code point order and a set of numbers in numeric order, whatever order the members were added in; the README says so and promises nothing for other members.
Why: equal sets must give equal bytes in all twelve; the rule and its history are in S6 of the shared file.
Where: `uniqueItemsModule` in `object_serializer.mustache`, `readme.mustache`.
Test: catalogue ids `misc111` and `serializationobject015`.

### Dependencies: pure JVM libraries only (S10, 2026-11-16)
Rule: a small pure library or a version bump is acceptable when it standardises behaviour; a dependency that needs a native binary is not.
Why: native binaries break the build matrix. The one exception already present is `zstd-jni`, an optional codec: without it a `zstd` response raises (`ClassNotFoundException` becomes `IOException`).
Where: `pom.mustache`, `dev_dependencies.mustache`.
Test: `etc/ci-local.sh check Java` (`JavaBuildSpec`, dependency analysis in the client's CI).

### Secrets are redacted in string forms (S15, 2026-11-16)
Rule: the `toString` of `Configuration` and `TransportOptions` redacts the proxy password and any default header named `Authorization`, `Proxy-Authorization`, `Cookie` or containing key, token or secret, as `***`.
Why: string forms end up in logs.
Where: `configuration.mustache`, `transport_options.mustache`. Not landed in java: neither template renders `***` yet.
Test: `ConfigurationTest`, `TransportOptionsTest`.

### Timeouts, redirects and proxy validation (S16, D76, D71, D73, D74, D75, 2026-11-16)
Rule: `timeout` is one end-to-end deadline: a `System.nanoTime()` deadline is taken before the first send and each redirect hop gets the remaining budget, throwing `NetworkTimeoutException` at zero (D76). An unparseable `Location` behaves like a missing one: the 3xx is returned (D71). `caCertPath` is validated whenever set, even with `verifySsl=false` (D73). Ambient proxy settings are ignored: without `TransportOptions.proxy` the client uses `ProxySelector.of(null)` (D74). The SDK's own `Proxy-Authorization` survives redirect hops (D75). A caller-supplied stream or file handle is never closed by the SDK; proxy URL validation happens in `build()`.
Why: byte-identical behaviour across the twelve; the JDK client otherwise honours `http.proxyHost` and the system proxy.
Where: `default_api_client.mustache`, `transport_options.mustache`.
Test: `DefaultApiClientUnitTest`, `DefaultApiClientTest`, `TransportOptionsTest`.

### Scope order, UUID case, blank keys, error cause (S14, D04, D19, D67, 2026-11-16)
Rule: OAuth scopes keep the spec's declared order (one generator fix, `SchemeAuthSpec` uses a `LinkedHashMap`); a UUID is written lowercase and validated; an api key or bearer token is blank only when empty or ASCII whitespace (`isAsciiBlank`, never `String.isBlank`), and `Bearer ` is stripped once in the constructor (D19); every status-specific exception accepts an optional cause.
Why: `String.isBlank` treats Unicode whitespace as blank, which no other SDK does.
Where: `AbstractBetterCodegen` (`formatJavaScopes`), `auth/bearer_authenticator.mustache`, `auth/api_key_authenticator.mustache`, `errors/*.mustache`.
Test: `BearerAuthenticatorTest`, `ApiKeyAuthenticatorTest`, `ApiExceptionTest`.

### OIDC rediscovery keeps the session, and the exchange replaces it (D01, D02, D03)
Rule: the exchanged flag lives in `OAuth2TokenManager` (`markExchanged`, `isExchanged`); the OIDC authenticator rebuilds its delegate around the previous delegate's manager under the authenticator's `ReentrantLock`. `exchange(tokenUrl, params, extraHeaders)` always POSTs the authorization_code grant, restores the previous state on failure and replaces the session on success. The refresh grant carries client authentication and the password authenticator no longer branches on a stored refresh token.
Why: RFC 6749 sections 3.2.1, 4.1.3 and 6; rediscovery used to drop the session and `exchangeCode` could skip the request.
Where: `auth/oauth/{oauth2_token_manager,oauth2_auth_code_authenticator,oauth2_password_authenticator,openid_connect_authenticator}.mustache`.
Test: `OAuth2TokenManagerTest`, `OAuth2AuthCodeAuthenticatorTest`, `OAuth2PasswordAuthenticatorTest`, `OpenIdConnectAuthenticatorTest`.

### Locks held across network calls are `ReentrantLock` (JDK 21 to 23 pinning)
Rule: a lock that is held while a request or a stream is opened or closed is a `java.util.concurrent.locks.ReentrantLock`, never a `synchronized` monitor. A virtual thread that blocks inside a monitor is pinned to its carrier thread on JDK 21 to 23, which the SDK floor (21) allows. The token manager and the OpenID Connect authenticator share one lock per object, and public methods keep the same single-flight behaviour. A monitor is kept only where it guards a short, non-blocking update.
Why: the lock keeps the serialisation and removes the pinning. The other eleven languages hold their own locks on purpose and are not defects.
Where: `auth/oauth/oauth2_token_manager.mustache`, `auth/oauth/openid_connect_authenticator.mustache`, `default_api_client.mustache` (`OpenedStreams`), `cancellation_token.mustache`.
Test: `OAuth2TokenManagerTest` (801, 802), `OpenIdConnectAuthenticatorTest` (042), `DefaultApiClientUnitTest` (cancellationtoken001).

### OAuth request details (D05, D06, D08, D10, D11)
Rule: OIDC always requests `openid` first (the configured scopes are deduplicated against it); an empty implicit-flow token is "unset" and `getAuthHeaders` throws `IllegalStateException`; `expires_in` and discovery max-age are clamped to one year (31 536 000 s) before date arithmetic; token-request and authorize-URL parameters use `LinkedHashMap` in the fixed order; an empty `state` is omitted. The token manager requires a JSON string `refresh_token` (`JsonNode.isTextual()`) and ignores a numeric or boolean one.
Why: OIDC Core 3.1.2.1, RFC 6749 sections 4.1.1 and 5.1, and byte-identical wire output.
Where: `auth/oauth/*.mustache`.
Test: the per-flow `OAuth2*AuthenticatorTest`, `OAuth2TokenManagerTest`.

### A decode failure carries the response (errors205)
Rule: a response body that fails to decode into its return type (JSON parse, a schema mismatch, a Content-Type that is not JSON for a non-string return, the decoder of an operation with several 2xx schemas) raises the same `SerializationException` as before, now carrying the status code, the lower-cased headers, the raw body, and the request method and the path with its query stripped. A `SerializationException` with no response behind it has status `0` and null fields. It stays a `SerializationException` and not an `ApiException` because decisions.md promises the serialization error for a decode failure (unknown enum values included).
Why: a 200 whose body does not parse is otherwise an unexplained failure; the status and raw body are what a caller logs.
Where: `errors/SerializationException.mustache` (new constructor and getters; `ApiException.stripQuery` is package-private and shared), `base_api.mustache` (the success decode of `invokeApiForResult` is wrapped and rethrown with the response), `api_exception.mustache`.
Not covered: a Content-Encoding that cannot be decompressed is raised by `default_api_client.mustache` as `ApiException` with a null body and no method or path (D13); the catalogue promise names the raw body, so the owner decides whether that path changes.
Test: `BaseApiTest` (`bhvErrors205ADecodeFailureCarriesTheStatusHeadersRawBodyAndRequestWithoutItsQuery`), `ApiExceptionTest` (`serializationExceptionWithoutAResponseHasNoResponseContextAndStripsTheQuery`, unnumbered).

### The error carries the real response (D13)
Rule: an `ApiException` for a response that arrived but was unusable (decompress failure, redirect refusals) carries the real status and the lower-cased response header map, null body, and the failure as cause; `ApiException(int, String, Map, Throwable)` replaces the old three-argument constructor. `responseHeaders` null means no HTTP response arrived and is never defaulted to an empty map (see the shared "Forced divergences").
Why: callers branch on null headers to tell a transport failure from a bad response.
Where: `api_exception.mustache`, `default_api_client.mustache`.
Test: `ApiExceptionTest`, `DefaultApiClientUnitTest`.

### Header injection is case-insensitive and the caller wins (D21, D22)
Rule: `User-Agent` and `X-Request-ID` are injected only when no `equalsIgnoreCase` match exists in the merged headers, and the caller's key is left as written. The default User-Agent product token is the spec-derived Maven `artifactId` (the invoker package's last segment plus `-client`), not the invoker package.
Why: RFC 9110 5.1; the published package name is the identifier users can look up. An explicit `artifactId` option still overrides the derived one.
Where: `default_api_client.mustache`, `transport_options.mustache`, `BetterJavaCodegen` (`artifactId`, `userAgentDefault`).
Test: `DefaultApiClientTest`, `TransportOptionsTest`.
D167: `BaseApi.invokeCall` merges the operation's header parameters and per-call headers over the negotiated ones by `equalsIgnoreCase`, so a per-call `Accept` (any case) replaces the declared media-type list and is sent once (test `bhvOperations501` in `BaseApiTest`).
D168: an operation whose 2xx responses declare headers gets `<Operation>ResponseHeaders` in the `options` package beside its Options class (`api/response_headers.mustache`, written by `AbstractBetterCodegen.writeResponseHeadersFiles`), with a nullable record-style accessor per header and `from(Map<String, String>)` that finds each header without regard to case and raises `SerializationException` on a value that does not parse (tests `bhvHeaders501`/`502` in `StoreApiTest`). D294 adds one extra method per non-primary success media type, named by the suffix table and sending only that type in `Accept`, and D295 gives a 4xx, 5xx or default response that declares headers its own `<Operation><Status>ResponseHeaders` type read the same way (tests `headers802`/`803` in `StoreApiTest`, `operations502`/`503` in `BaseApiTest`).

### Models: string form, equality, any-properties (D23, D24, D63)
Rule: `toString` dumps `ClassName{prop=value, ...}` over all vars plus the additionalProperties bucket, a top-level `byte[]` through `Arrays.toString` and containers through `ObjectSerializer.structuralToString`; oneOf/anyOf wrappers delegate equality and hash to the held variant with `Objects.deepEquals`; the `@JsonAnyGetter` omits keys that equal declared property names so the declared value wins and the key is written once; a composed scheme wrapper prints the redacted base repr under its own class name.
Why: identity hashes and type names in logs look like data; equality on a decoded union must not be identity.
Where: `models/model.mustache`, `auth/scheme_authenticator.mustache`.
Test: `ComposedSchemaTest`, `MetadataTest`, `ObjectSerializerTest`. F321 is parked: java renders nested containers of byte arrays raw in places.

### Response routing: binary, byte, text (D30, D31, D32, D34, D35)
Rule: a `format: binary` return (`InputStream`) is never JSON-parsed. A `format: byte` return with an empty or JSON content type is JSON-parsed and decoded with the strict base64 decoder; every failure is a `SerializationException`. A non-JSON success type on a non-binary return gives a `String` return the text only for text-class types and otherwise throws a `SerializationException` naming the content type. A binary request body is sent verbatim under any selected content type through `rawBody`. An empty Content-Type is text-class in both transport and the `BaseApi` mirror.
Why: the transport hands text-class media types over as decoded text; every other outcome used to be an unchecked cast.
Where: `base_api.mustache`, `api/api.mustache`, `default_api_client.mustache`.
Test: `BaseApiTest`, `DefaultApiClientTest`, `ApiResultTest`.

### Multipart and form encoding (D36, D39, D53, D90)
Rule: a multipart primitive is a plain text part (`ObjectSerializer.toFormValue`, no part Content-Type), only models and maps are `application/json` parts; a form-urlencoded nested object or map is rejected with `SerializationException`; query, form and multipart parts use `LinkedHashMap` in declaration order; the multipart filename directive replaces each non-ASCII or control code point with one `_` (iterating `codePoints()`).
D165: a form-urlencoded field whose Encoding Object sets `style` or `explode` (`formStyled`) is written by the prelude through `ValueSerializer.serializeStyled(..., "query", ...)` and `putQuery` into the form map, then form-encoded as usual (`aliases=a+b%7Cc`).
D166: a multipart field with a declared part `contentType` or fixed part headers (`partEncoded`) is wrapped by `ValueSerializer.encodedPart` in the public `ObjectSerializer.EncodedPart` record (public because `DefaultApiClient` lives in another package); `addMultipartField` replaces the chosen part Content-Type with the declared one and writes each header after it, a list applies it to every item, and the form-urlencoded encoder, `extractBinaryPart` and `isReplayableBody` see through it with `ObjectSerializer.withoutPartEncoding`. Every declared `multipart/<subtype>` (such as `multipart/mixed`) now reaches the transport as multipart and keeps its subtype (`DefaultApiClient.multipartSubtype`). D297 and D298: a part with a declared content-type list takes an optional `<part>ContentType` option (checked against the list and sent as the part's Content-Type) and a part header with no fixed value takes an optional `<part><Header>` option sent after the fixed headers; the shared runtime helpers and the prelude already do this, and the Java tests `serializationwire504`-`509` pin it.
Why: one stringify form and one deterministic order across twelve SDKs.
Where: `default_api_client.mustache` (`addMultipartField`, `buildFilenameDirective`), `base_api.mustache`, `api/api.mustache`.
Test: `BaseApiTest`, `DefaultApiClientTest`, golden `PetApiTest`.

### Value serialisation (D48, D49, D51, D58, D62, D81)
Rule: a path segment written as exactly `.` or `..` throws `IllegalArgumentException`; `allowReserved` leaves literal only the RFC 3986 query set and always encodes `#`, `[` and `]`; `format: byte` parameters are base64 with padding (`ObjectSerializer.stringify`) and decoded with a strict RFC 4648 standard-alphabet pattern before `Base64.getDecoder()`; `format: uri` must be absolute (`URI.create` alone accepts relative); `format: time` is `HH:mm:ss`, plus `.SSS` only when the millisecond part is non-zero.
Rule (D146): `format: ipv4` and `ipv6` stay `String` but decode strictly through `ObjectSerializer.Ipv4StringDeserializer` and `Ipv6StringDeserializer` (builder `@JsonDeserialize`, `contentUsing` for a list); a leading zero, prefix length, zone id, brackets, whitespace or the other family is a `SerializationException`.
Why: byte-identical wire output across the twelve.
Where: `value_serializer.mustache`, `object_serializer.mustache`.
Test: `ValueSerializerTest`, `ObjectSerializerTest`.

### Required parameters, strings and the missing-parameter message (D28, D29, AGENTS Resolved)
Rule: a required string parameter in any location must be non-empty; the message is `Missing the required parameter '<name>' when calling <Class>.<operation>`, naming the caller-facing identifier (`{{paramName}}`, so `X-Correlation-Id` reads `xCorrelationId`); a multi-consumes selector rejects an unknown content type with `IllegalArgumentException`; a deprecated operation carries one `@Deprecated` before the `WithHttpInfo` method, so every overload that delegates to it carries the marker once.
Why: a second `@Deprecated` on one method is a compile error ("not a repeatable annotation interface"); a uniform message is the error contract.
Where: `api/api.mustache`, `default_api_client.mustache`. Do not add a per-branch guard.
Test: golden `PetApiTest`, `StoreApiTest`.

### Codegen escaping and names (D40, D41, D42, D43, D44, D46)
Rule: spec strings in code literals go through one escaper (`escapeText`; quote and backslash escaped, tab, newline and CR become a space, `*/` becomes `*_/`); doc prose is HTML-unescaped once in `preprocessOpenAPI` and kept `*/`-safe; the pom description uses `lambda.escapeXml`; per-operation server enums are emitted once from `serverEnums`; a digit-leading name gets an `n` prefix before casing; `java.txt` plus `null`, `true`, `false`, `_` are reserved; enum string literals escape backslash and quote, and the javadoc `{@code ...}` sink uses a comment-safe value.
Why: a literal must evaluate to exactly the spec's bytes; a keyword or literal as an identifier fails the compile.
Where: `AbstractBetterCodegen`, `BetterJavaCodegen`, `api/api.mustache`, `servers.mustache`, `pom.mustache`, `models/model.mustache`, `reserved-words/java.txt`.
Test: `JavaReservedWordsSpec`, `MetadataTest`, `FixtureVocabularyLeakTest`.

### Models and unions on the wire (D56, D64, D65, D66)
Rule: `readOnly` and `writeOnly` have no wire effect (java's `access =` Jackson modes are removed; a plain `@JsonProperty` plus the javadoc remark); non-discriminated oneOf/anyOf variants are tried in declaration order; a null element in a container of models is rejected unless the element schema is nullable.
Why: the OAS keywords only document; ordering and null handling must match the other eleven.
Where: `models/model.mustache` (`ONE_OF_SCHEMAS`), `object_serializer.mustache`.
Test: `ObjectSerializerTest`, `ComposedSchemaTest`.

### Decompression and response headers (D92, AGENTS Resolved)
Rule: an unrecognised response `Content-Encoding` raises (`IOException`, wrapped as `ApiException` with the status); an empty body passes through for any declared encoding (`data.length == 0`); `deflate` is zlib-wrapped (`InflaterInputStream`); a missing optional codec (`dec`, `zstd-jni`) raises instead of returning still-encoded bytes; after a successful manual decompress `Content-Encoding` and `Content-Length` are removed from the returned headers. A decoder registered with `TransportOptions.builder().contentDecoder(name, decoder)` (D205) is looked up first, by lower-case name, on a buffered call only (`byte[]` in, `byte[]` out), and its name is appended to the `Accept-Encoding` of a buffered call; a streamed call advertises only the built-in codecs.
Why: never hand the caller bytes that are still encoded; the removed headers describe a body that no longer exists.
Where: `default_api_client.mustache`.
Test: `DefaultApiClientUnitTest`, `DefaultApiClientTest`.

### README and package metadata (AGENTS Resolved)
Rule: `Version` is `{{artifactVersion}}`, not the empty `{{packageVersion}}`; the decimal caveat says `BigDecimal` is precision-preserving and limits the IEEE-754 loss warning to `format: float` and `double`; `artifactId` defaults to the invoker package's last segment plus `-client`.
Why: the mismatched variable rendered blank fields, and the lossy-double caveat sent users to a workaround they do not need.
Where: `readme.mustache`, `BetterJavaCodegen`.
Test: `etc/ci-local.sh check Java` (golden diff).

### `ServerVariable` is its own file and is not folded back (Forced divergences)
Rule: `ServerVariable.java` stays separate from `ServerConfiguration.java`.
Why: java allows one public top-level class per file; the other nine co-locate it.
Where: `server_variable.mustache`, `server_configuration.mustache`.
Test: `ServerVariableTest`, `ServerConfigurationTest`.

### The call hook and the OpenTelemetry adapter (#158, #108)
Rule: `BaseApi.invokeCall` runs the first attempt's authentication first (the auth headers, the Digest answer and the cookies), then `TraceContextUtil.injectTraceContext`, then `CallHook.start`, so the hook sees the `Authorization` header. It reads the clock right after `start` returns (the duration START), runs the body encoding, send, any re-authentication after a 401, retries and decode in `sendAndDecode`, reads the clock when the outcome is known (the duration END) and only then calls `finish`, exactly once on every exit path (a throwing `finish` is swallowed, a throwing `start` propagates). The hook is held by `Configuration` (`getCallHook`, builder `callHook`) and the client builder; the retries inside `DefaultApiClient` and the 401 replay are inside one call, and the replay's fresh authentication headers replace a hook header of the same name because the one header map is shared. The api template passes the spec id (`operationIdOriginal`) and the path template to the 16-argument overload; the shorter overloads fall back to `operationId` and the substituted path. `OpenTelemetryCallHook` is the adapter, built on the OpenTelemetry API only (an optional dependency); `hasOpenTelemetryAdapter()` is true. Every `CallOutcome` carries `duration` (the time from the clock read after `start` returns to the clock read when the outcome is known, on the client's clock, set from `apiClient.clock()` on every exit path, so the first attempt's authentication is excluded; a `CallHook.chain` whose hook throws at start measures from the chain's own start), and `CallInfo.clock` is the clock the client was built with. `OpenTelemetryCallHook` reads `outcome.duration()` and has no clock of its own. The four hook types are separate files because java allows one public top-level type per file.
Why: one seam for editing, observing and tracing, with no OpenTelemetry in the core types.
Where: `base_api.mustache`, `api/api.mustache`, `configuration.mustache`, `client.mustache`, `call_*.mustache`, `open_telemetry_call_hook.mustache`.
Test: `BaseApiTest$CallHooks`, `ClientTest`, `ConfigurationTest`, `CallHookTest`, `OpenTelemetryCallHookTest` (golden-only, it reuses `BaseApiTest` helpers).

### The logging call hook (D1123)

`logging_call_hook.mustache` emits `LoggingCallHook` on SLF4J 2, an optional dependency in the pom, with `create()` and `create(Logger)`. It uses the fluent API, so a provider that knows no pairs gets them in the message.

### The idempotency key, the retry notification and the decode path (D450, D451, D452)
Rule (D450): `TransportOptions.Builder.idempotencyHeader(String)` (`null` by default, an HTTP token or `IllegalArgumentException`). `BaseApi.invokeCall` makes the key, right before `CallHook.start`, in the one header map every send of the call shares, so the retries, the 401 replay and the redirect hops repeat it. It asks the transport for the name through `ApiClient.idempotencyHeader()` (a `default` method returning `null`); `DefaultApiClient` returns `null` when its own default headers already carry the name, because those are merged below the hook. The usual name contains the word `key`, which the credential heuristic strips on a cross-origin redirect, so `DefaultApiClient.isIdempotencyHeader` exempts the named header unless the static list or the spec knows it as a credential.
Rule (D451): `CallObserver.retry(RetryInfo)` is a `default` method, so `CallObserver` stays a functional interface. The notification travels from `DefaultApiClient.nextAttempt` (after the budget check, before the wait) through a `Consumer<RetryInfo>` that new `default` overloads of `ApiClient.sendRequest` and `sendStreaming` take; `BaseApi` passes one only when a hook returned an observer. The attempt number counts the attempts of one send, so it starts again at 1 after a 401 replay. The one stale-connection replay of `sendWithRetry` is inside its attempt and is not notified. The error is the `NetworkException` the caller would have got.
Rule (D452): `ObjectSerializer.decodePathOf` writes the path from `JsonMappingException.getPath`, which Jackson fills on the way out of every bean, list and map. The code that decodes by hand adds its own step with `JsonMappingException.wrapWithPath`: a tuple element (`readElement` in the record) and a null element (`NullModelElementDeserializer`). A `null` for a required property fails at the property (`@JsonSetter(nulls = FAIL)` on the builder method); a missing one, an unknown one and a bad discriminator fail at the model that should hold it. Text that is not JSON (`JsonParseException`) or passes a parser limit has no path, although Jackson wraps it with one, because it is a failure of the whole body. Limits: a union without a discriminator names the path of the union, not of a variant's property, because no variant was chosen; in a `uniqueItems` array Jackson counts the distinct elements read so far, so an index after a repeated element is too low, and a null element there names the array.
Test: `BaseApiTest` (`retries066` to `retries068`, `hooks026` to `hooks028`), `TransportOptionsTest` (`retries069`), `ObjectSerializerTest` (`errors206` to `errors208`).

### Request controls (D960 to D966)
Rule: each operation has one private `<operation>Described` method that checks the arguments and returns a `BaseApi.DescribedCall` (package-private); `<operation>WithHttpInfo`, the stream method, the page fetch, `<operation>AsRequest` and `<operation>WithStreamingResponse` all start from it. The older protected `invokeApiFor*` overloads stay for subclasses and build the same record. `requestUrl` is resolved late (`DescribedCall.located`), so `atPage` can replace it with a next link and the credential is decided again for that URL. Cursor, offset and number pages pass `requestUrl` only when the cursor is the start of the list.
Rule: retries live in the transport in Java, so the loop of Go is split. `BaseApi` puts attempt `1` in the headers before the hook and gives the next number through the `retryHeaders` supplier, which the transport asks once per retry. `BaseApi.encodeBody` gzips the body, and the transport answers a 415 inside its own loop, under the same deadline and attempt number, with the body that the `plainBody` supplier gives; asking it also makes the replay after a `401` send the plain body. The omitted default headers, `plainBody` and `shouldRetry` (D1101) are the last three arguments of the longest `sendRequest` and `sendStreaming` overloads; the default implementations ignore them, so an existing `ApiClient` compiles and works.
Rule: a transport takes the parts of a multipart body as a map or an `OrderedParts`, but a `BuiltRequest` is finished: `BuiltRequest.ofParts` has `DefaultApiClient.multipartSource` encode them into one `BodySource` and puts the boundary in `Content-Type`. It is public because `BaseApi` is in another package; the constructor only copies the headers. That source can be opened once when a file part is single use.
Where: `base_api.mustache`, `default_api_client.mustache`, `api_client.mustache`, `body_source.mustache`, `api/api_request*.mustache`, `api/api_streaming_response*.mustache`, `built_request.mustache`. Test: `BaseApiTest` (`RequestControls`, `PagedLists`), `PetApiTest`, `TransportOptionsTest`.

### Default query, retry decision, retry switch and match (D1100 to D1103)
Rule (D1100): `BaseApi.withDefaultQuery` appends the defaults after the query of the call and before `appendRawQuery`; it runs before the Digest answer is computed, because that covers the whole request target. Rule (D1101): the `BiPredicate<RetryInfo, Boolean>` of the options travels in the `DescribedCall` and as the last argument of the longest `ApiClient.sendRequest` and `sendStreaming` overloads and is asked in `DefaultApiClient.nextAttempt`, after the budget check and before the listener. Rule (D1102): `JavaOperationView.maxRetriesValue` prints `0`. Rule (D1103): `models/union_match.mustache` prints the cases of `JavaModelView.matchCases`; a variant that extends the union is tested on `this`, a wrapped one through `isX()` and `asX()`.
Test: `PetApiTest`, `ClientTest`, `ConfigurationTest` (`options970` to `options973`), `DefaultApiClientUnitTest`, `StoreApiTest` (`retries971` to `retries977`), `ComposedSchemaTest` (`unions971`, `unions972`).

### Generated code never disables a tool (Guardrails, Linting)
Rule: no generated file disables a rule set. Findings generated code cannot satisfy are named once, with a reason, in `checkstyle-suppressions.xml` (`SummaryJavadoc`, `AbbreviationAsWordInName`, `LineLength`, `MemberName`, `OverloadMethodsDeclarationOrder`, `VariableDeclarationUsageDistance`, `MethodName`/`ParameterName` for `*Options` and for a model file (a builder method named after a property such as `IPAM`), `MethodName` for an API file (a colliding operation name such as `submitTicket_0` stays, as in every SDK), and `Indentation` for a model file whose class name is 86 characters or longer, because google-java-format wraps such declarations), in the pom's `-Xlint:-unchecked`, `-Xlint:-deprecation`, `-Xlint:-this-escape`, `-Xlint:-dangling-doc-comments`, `-Xep:InlineMeSuggester:OFF`, `-Xep:TypeParameterUnusedInFormals:OFF` and `-Xep:VariableNameSameAsType:OFF` (a property named exactly like its type, such as `IPAM IPAM`, keeps the document's name), or by a class-level `@SuppressFBWarnings(justification = "generated code")` on `Client`, `DefaultApiClient` and models.
Why: suppressions scattered through sources hide real defects; the house rule forbids inline `@SuppressWarnings`.
Where: `pom.mustache`, `checkstyle_suppressions.mustache`, `client.mustache`, `default_api_client.mustache`.
Test: `JavaBuildSpec`, `JavaStaticAnalysisSpec`.

### Test layout and the dev-dependency list (Guardrails 1)
Rule: `.openapi-generator/DEV-DEPENDENCIES` lists only dependencies of tests a client actually receives (`emitUnitTests()`), not those of golden-only `generateTests` tests (`assertj-core` in `MetadataTest`/`ComposedSchemaTest`, `junit-jupiter-params` in `BaseApiTest`/`OAuth2TokenManagerTest`, `testcontainers` in the containers). Add a unit test to an existing template in `templates/java/test/`, never a new file.
Why: a client that declares an unused dependency fails `mvn dependency:analyze`.
Where: `dev_dependencies.mustache`, `templates/java/test/**`.
Test: a real client's CI gates; the golden does not run them.

Test servers: JUnit runs the tests of a class at the same time, so a test mounts its handler below a path of its own on a shared server (`ChasmContainer.mount`, or `mount` in `DefaultApiClientUnitTest`, which ships without containers). It starts a server of its own only for redirects, two origins, exact request targets and proxies. A refused connection comes from `refusingPort()`, a socket that is bound and never listens; never close a port and connect to it.

### Mock seam (mocking001 to 009, issue #122 and the Invoker line of #131)
Rule: every API group has an interface and the client has one where the language can state it, additive next to the existing classes, using only SDK and standard-library types. `<Group>ApiInterface` (a `...Interface.java` file per group, registered in `BetterJavaCodegen` with the suffix `Interface.java`) and `ClientInterface extends AutoCloseable` with `get<Group>()` accessors beside the public fields. The convenience overloads are `default` methods that delegate to the full form, so a fake implements one form per operation; every class method carries `@Override` because Error Prone's `MissingOverride` is an error at `failOnWarning`. Tests: ClientTest.mustache (001, 002, 007, 008), api/PetApiTest.mustache (003 to 006, a `Proxy` fake that runs default methods with `InvocationHandler.invokeDefault`), ReadmeTest.mustache (009). Where: the templates named above, `BetterJavaCodegen`, the README template (`Testing your code`), `docs/languages/java.md`.

## Shared model generator (migration status)

Java's model vocabulary is data in `JavaModelDescriptor` (`DESCRIPTOR`), and `BetterJavaCodegen.modelDescriptor()` returns it. The shared layer (`AbstractBetterCodegen` and `generators.model`) reads every value below from it; `BetterJavaCodegen` declares none of them. The generated output did not change: each step was checked with the snapshot diff of every benchmark spec and the golden. See the design in the shared `AGENTS.md`, section "Shared model generator".

Moved to the descriptor (the Java override or registration is deleted):

| Decision | Descriptor value | Was |
|---|---|---|
| Field, enum member and type casing | `casing` | `getVarCasing` |
| Constant-style field names kept (`MAX_RETRIES`) | `uppercaseNames(PRESERVE)` | `getUppercaseIdentifierStrategy` |
| Reserved words (keywords, `null`, `true`, `false`, `_`) | `reserved` | `reservedWords` in the constructor |
| Reserved-word escape `defaultValue`, `TRY_VALUE`, `underscoreValue` | `escape(CASED_SUFFIX, "Value")`, spelled by `NamePipeline.escapeReserved` | `escapeReservedWord` |
| `java.lang` clash prefix (`ModelError`) | `shadowedBuiltins` | `toModelName`, `JAVA_LANG_CLASHES` |
| Inline enum named after the unescaped wire name (`ClassEnum`, `DefaultValueEnum`) | the shared descriptor rule of `toEnumName` | `toEnumName` |
| Scalar type text (28 type keys) | `scalars`, including `INT16`, `NUMBER` (`BigDecimal`), `TIME`, `DURATION`, `BINARY` (`InputStream`) | `typeMapping.put` |
| Container names and instantiation classes | `container(LIST/SET/MAP, ...)` | `typeMapping.put`, `instantiationTypes.put` |
| Imports of types and Jackson annotations | `importFor` | `importMapping.put` |
| Language primitives | `primitives` | `languageSpecificPrimitives` |
| A `$ref` names its model before the type mapping (#300) | `referencesNameTheModel(true)` | `getSchemaType` |
| Numeric types for enum member names | derived from the numeric `scalars` | `getNumericDataTypes` |
| Property and model imports (Jackson, collections) | `imports(ImportRole, ...)` | the five `get*PropertyImports` hooks, `postProcessModelsEnum`, the import half of `fromModel` |
| Scalar default literals (`5L`, `1.5F`, `2D`, `new java.math.BigDecimal("1")`, escaped strings) | `literals`, `stringEscape(CONTROL_CHARACTERS)` | `toDefaultValue` |
| Null, enum member, date, empty and filled container, and model defaults | `defaultForm(...)`, `defaultSeparator` | `toDefaultValue`, `formatEnumDefault`, `formatDateDefault`, `formatDateTimeDefault`, `formatArrayDefault`, `formatMapDefault`, `formatModelDefault` |
| Enum raw types and the `L` of a 64-bit enum literal | `enumRawType(...)`, `literals` | `enumRawType`, `formatEnumLiteral` |
| An enum default stays the member reference; inline enum element defaults | `enumDefaultIsMember(true)` | `EnumPropertyDefaults` |
| allOf child extends its discriminated base; variant discriminator default | `parentForm(EXTENDS)`, `discriminatorOnVariant(true)` | `setsDiscriminatorParent`, `setsDiscriminatorDefaultOnChildren`, `demotesDiscriminatorFromRequiredVars` |

Moved after that table, with the Java override deleted: the union default (`formatUnionDefault`, now `defaultForm(UNION, "{0}.of{2}({1})")` with `unionDefaultBareNames(true)`), the enum-typed discriminator default (`discriminatorDefaultFor`, the shared form of the descriptor's `ENUM_MEMBER`), the `LinkedHashSet` rewrite of a unique list default (`postProcessModelProperty`; the shared `SET` default form writes it), the `super(...)` argument list of an allOf child (`decorateClassicDiscriminatorChild`; the template prints `decided.inheritedFields`, the fields the shared inheritance pass marks as the parent's), the collection copy kind and class (`recordCollectionCopy`; `decided.copyKind`, `decided.copyImpl`), the union variant names and flags, a default written beside a `$ref` to an enum (`refSiblingEnumDefaultIsMember(true)`; the template no longer reads `siblingDefault...`), the redacted secret (`redactsSecrets(true)`; `decided.redacted`) and the empty-container initializer of an optional container (`skipsImplicitContainerDefaults(true)`).

## The model template prints decided values

`models/model.mustache` reads `vendorExtensions.decided` and nothing else for a decision. It picks the kind of the model from `decided.enumeration`, `decided.positional` (a `prefixItems` tuple, written as a record whose elements are read by `decided.fields[].index`), `decided.exclusiveUnion`, `decided.inclusiveUnion` and `decided.object`, and the shape of an object from `decided.discriminatedBase` (the abstract base of a classic allOf family), `decided.parent` and `decided.parentDiscriminator` (an allOf subtype of that base). Each field is printed from its decided value: `bareType`, `defaultText`, `required`, `nullable`, `container`, `redacted`, `inherited`, `wireLiteral`, `annotations`, `annotationLines` and `equality`. The union variants, the discriminator, its mapping and its default variant, the nested enums and their members, and the type of the values of additional properties (`additionalValueType`, `additionalShape`, `closed`) are decided values as well. The template writes no `import` line: the import derivation (`ImportDeriver`, `BetterJavaCodegen.rewriteImportBlock`) adds each one from the identifiers the file uses.

What the model template still reads from the legacy `CodegenModel`, none of it a decision:

- Documentation text and marks: `description`, `externalDocumentation`, `isDeprecated`, `deprecated`, `isReadOnly`, `isWriteOnly`, `example` and `pluralExamples`.
- The lists it loops over: `vars`, `requiredVars` and `hasRequired`. The shared base already orders `requiredVars` in spec order and takes the discriminator of a subtype out of them (`discriminator(true, true)`, as C# does), and the public constructor takes the same arguments in the same order; the decided `requiredFields` puts a defaulted field last, which would reorder the constructor.
- Jackson class annotations (`@JsonTypeInfo`, `@JsonSubTypes`, `@JsonPOJOBuilder`, `@JsonAutoDetect`): runtime facts of how Jackson reads the base model, which the `ModelDescriptor` does not describe.

What stays in code, each with its reason:

- `BetterJavaCodegen.fromModel` and `endWithPeriod`: a formatting rule. The model's header Javadoc summary must end with a period under google_checks `SummaryJavadoc`; it changes the text of the author's description, not a model decision.
- `BetterJavaCodegen.sdkOwnTypeNames`: a model named `Builder` cannot be a class nested in the class with that name, a fact of the language.
- The legacy default text that `SpelledDefaults` lays over a decided field (a container, a model or a union default). Every language that prints decided defaults shares it; the descriptor decides which of the texts a language keeps.

## Differences from before the shared generator

Intended, harmless differences of the generated models, each decided by the shared generator in one place:

- A blank line of whitespace before `public final` in a field declaration is gone (the annotation lines are printed one per line).
- An optional nullable container (`List`, `Set`, `Map`) with no schema default no longer carries `@JsonInclude(ALWAYS)`. Before, the container's implicit default made it count as defaulted; D222 says a nullable property with no default stays omitted when null.
- A nullable property with a schema default whose type is a `$ref` wrapped in `allOf` now carries `@JsonInclude(ALWAYS)`, where the wrapper hid its default (D222).
- A `BigDecimal` field is compared by value (`structuralEquals`), where it was compared with `Objects.equals` when its schema had no `decimal` format.
- A field that references a union with a `null` branch is nullable (`@Nullable`), as the shared resolver follows a reference to the schema that holds the null branch.
- An alias scalar inside a container prints as its underlying type (`Set<String>`, not `Set<SnowflakeType>`), as the shared generator unwraps scalar aliases once everywhere (RC-14).
- An inline enum item default names the nested type (`Defaults.ModesEnum.LOW`), and a `double` enum literal has the `D` suffix, so the literal and the declared raw type agree.
- An integer enum takes the narrowest raw type that holds every member (`int` where `long` was written), by the shared value-fit rule.
- Inline enums are nested in their owner and named by field (`ObjectEnum`, not `Object2Enum`); the number suffix was a counter of collisions that the per-owner scope removes.
- A field merged into a model from several composed variants takes the first variant's declaration and is optional when any variant leaves it out; before, the last one won and it was required.
- A free-form object inside a container (`List<Object>`, `Map<String, Object>`) is the any type `Object`, where it was a `Map<String, Object>` element, as the shared resolver decides it once for every language.
- A discriminated union whose variants an earlier union (in name order) already owns is the wrapper form with a decoding class (`TitledDiscriminatedMembers`), where it was an abstract class with an empty `@JsonSubTypes({})` that could decode nothing; a Java class has one base class (`unionOwnsVariants`, shared with C#).
- A union variant with an inline enum is the enum's raw value type, and a variant that holds any object is `Object`, as the variant has no schema to decode into.
- A property of `const` (and a discriminator with one mapping value) starts at its only value (`kind = KindEnum.A`), as the shared generator names the enum member for the default; before, the builder started it unset.
- A tuple element of an unformatted integer is `Long`, as a field of that schema is; before, the element was `Integer`.
- A subtype extends its union only when the union is the abstract-class form (the template and the subtype read the same decided parent); before, the subtype read the legacy parent and extended a wrapper-form union that could not be extended.
- A default of `format: uuid`, `uri`, `time`, `duration`, `byte` or `binary` is written as the Java value (`java.util.UUID.fromString("...")`, `java.net.URI.create`, `java.time.LocalTime.parse`, `java.time.Duration.parse`, `java.util.Base64.getDecoder().decode`, a `ByteArrayInputStream`) by the descriptor's default forms; before, the default was dropped.
- A schema that is an alias of a union (`AliasOfUnion`) is the union wrapper with its variants (`ofString`, `ofNote`, `isString`, `asNote`), not a class with a `text` field that decoded none of its variants. Bug fixed, decided by the shared resolver for every language.

Java has no boxing (`Boxing.NONE`) and writes equality and hashing as methods in the template; neither is a decision in `BetterJavaCodegen`.

## Known limitations and out of scope

Callbacks, webhooks, XML bodies, Link Objects and mutual TLS are out of scope (#53, #70, #78, #88, #90). OpenAPI 3.1 and 3.2 are tracked as epics #96 and #49; 3.2 documents load through the shared parser extension (D150).

These java gaps are known:

- The client does not run on a WebAssembly JS host yet. It stays blocking (D111, D303). The planned route is JSPI with a loader around the Graal Web Image output, tracked in #525 and written up in `docs/design/wasm-and-wasi-support.md`. An async client (#529) is parked.
- An optional request body can be omitted only on an operation that takes nothing else (`placeOrder()`), because an overload that drops the body from a longer signature makes a literal `null` ambiguous (D26, wave 2). With path, options, server or content-type arguments the body stays `@Nullable`.
- A model with required properties has no no-argument constructor: it is built with its required-argument constructor or `builder()`, and a missing required property fails in `build()` (D68, wave 2).
- `refreshUrl` keeps its position in the public OAuth2 constructors; moving it breaks positional callers.
- A raw `format: binary` request body is a `BodySource`, not `InputStream` or `byte[]`; a multipart file part is a `BodySource` too; a binary response is `ByteStream` (see "Streaming: binary responses" and "Streaming: uploads").
- Models named like a `java.lang` type or an imported type are prefixed `Model`; other collisions with SDK type names are unguarded (D45, open).
- Object-valued query and header parameters are unsupported (D47, parked).
- `BigDecimal` is written with `toString`, so a value such as `1E+3` may appear in exponent notation; `WRITE_BIGDECIMAL_AS_PLAIN` is not enabled (D83 proposed it).
- The `FormattingSpec` and static-analysis specs do not gate tests as strictly as sources: SpotBugs does not run over generated tests (about 140 findings), javadoc with `failOnWarnings` and the OpenRewrite recipe are in the pom but run by no spec.
- OAuth2 authenticator repr field sets and the per-model oneOf/anyOf no-match wording differ from other languages; not harmonised.

## Build-breaking rules

- `mvn compile` must pass with `-Xlint:all`, `failOnWarning`, Error Prone and NullAway at ERROR over `{{invokerPackage}}`; fix the template, never add an inline `@SuppressWarnings`.
- `spotless:check` (google-java-format 1.28.0) must pass on `src/main` and `src/test`; a `//` line comment in `src/main` fails `JavaFormattingSpec` (use `/* */`, `/** */` or `///`), and file header comments are exempt.
- Checkstyle runs the unmodified `google_checks.xml` with `violationSeverity=warning` over sources and tests; only the named suppressions apply.
- SpotBugs runs at threshold Low with no exclude filter; the base authenticators stay `final` and wrappers compose them.
- `JavaReservedWordsSpec` pins `reserved-words/java.txt` against `JavaKeywords.java`.
- The spec runs in `maven:3.9-eclipse-temurin-25-alpine` with the Maven repository under `/root/.cache/java/m2`; a `ContainerLaunchException` or exit 137 is infrastructure, re-run once.
- Regenerate all twelve goldens together; the formatters run in Docker and local regeneration can drift.
- Test sample data must not use petstore vocabulary (`FixtureVocabularyLeakTest`).

## Verify

```
etc/ci-local.sh check Java
etc/ci-local.sh gradle test
```

Language-specific: `./gradlew verify -Pgroups=java`; inside a generated SDK `mvn compile`, `mvn test`, `mvn spotless:check`, `mvn spotbugs:check checkstyle:check`.

### Batch 5
Rule: the `Client` facade is `AutoCloseable` and closes the `DefaultApiClient` it built, gracefully (see round 4; a caller-supplied `HttpClient` is never closed; a closed client throws `IllegalStateException`). HTTP 429 maps to `TooManyRequestsException` (a `ClientException`). The "Unexpected response Content-Type" error names `Class.operationId`, passed as the first argument of `invokeApi`/`invokeApiForResult`. A `content:` cookie is encoded by `BaseApi.encodeContentCookie` (only `A-Z a-z 0-9 - . _ ~` literal, UTF-8 percent-encoded). Redirects follow RFC 9110 15.4: 301/302 rewrite only POST to GET, 303 rewrites everything but HEAD, 307/308 keep method and body.
Where: `client.mustache`, `errors/TooManyRequestsException.mustache`, `api_exception.mustache`, `base_api.mustache`, `api/api.mustache`, `default_api_client.mustache`.
Test: `ClientTest`, `ApiExceptionTest`, `BaseApiTest`, `DefaultApiClientUnitTest`.

## Decisions taken in batch 6

Where an owner decision was needed, java took the audit's own proposal. Each rule is scoped to java and written once.

### Token expiry uses one margin
Rule: `OAuth2TokenManager` stores `expiry - min(60 s, ceil(expires_in / 2))` and serves the token while `now` is before it, so a 60 s token is reused for 30 s and a 1 s or 0 s token is never reused. A grant response without `expires_in` clears the expiry (cached until `invalidateAccessToken`), so a refresh answer without it no longer keeps the lapsed expiry. A `token_type` other than `bearer` (any case) raises `OAuth2TokenException("Unsupported token_type in token response")`; an absent one is accepted.
Where: `auth/oauth/oauth2_token_manager.mustache`. Test: `OAuth2TokenManagerTest` (`expiresInAppliesOneMarginCappedAtHalfTheLifetime`, `refreshResponseWithoutExpiresInKeepsNoExpiry`, `tokenTypeOtherThanBearerIsRejected`).

### OIDC discovery is checked
Rule: a discovery document with no `issuer`, or whose `issuer` differs from the discovery URL minus `/.well-known/openid-configuration` (trailing slash ignored) raises `SerializationException`; `authorization_endpoint`, `token_endpoint` and the discovery URL must be https unless the host is `localhost`, an address of `127.0.0.0/8` or `[::1]` (D305). The base OAuth2 constructors do not check their URLs yet.
Where: `auth/oauth/openid_connect_authenticator.mustache`. Test: `OpenIdConnectAuthenticatorTest`.

### One end-to-end budget for the stale-connection retry (D76)
Rule: `sendWithRetry` takes the deadline; the one replay after "header parser received no bytes" gets the remaining nanos (rebuilt with `HttpRequest.newBuilder(request, ...)`) and raises `NetworkTimeoutException` when the budget is spent. `QUERY` counts as idempotent (partial: the shared classification is not done).
Where: `default_api_client.mustache`. Test: `DefaultApiClientUnitTest` (`staleConnectionRetryDrawsFromTheRemainingBudget`, `queryIsReplayedAsAnIdempotentMethodAndPostIsNot`).

### Redirect budget, wording and header case (D16, D29, D70, D77)
Rule: "too many redirects" fires only when the budget is exhausted and a usable `Location` is present; a bare 3xx is returned. Messages are `Too many redirects (exceeded <N>)`, `Refusing to replay request body across HTTPS->HTTP redirect: <current> -> <next>`, `Refusing to follow redirect to non-HTTP(S) URL: <next>` and `ApiClient has been closed and can no longer send requests`. `maxRedirects` below zero and `timeout <= 0` are rejected in the builder (`Invalid maxRedirects: must not be negative (got N)`, `Invalid timeout: must be a positive number of milliseconds (got N)`). A caller's `Accept-Encoding` in any case suppresses the SDK's. Proxy userinfo is percent-decoded without turning `+` into a space.
Where: `default_api_client.mustache`, `transport_options.mustache`. Test: `DefaultApiClientUnitTest`, `TransportOptionsTest`. The HTTPS-to-HTTP message is not pinned end to end (it needs a TLS fixture).

### Typed tuples (D188, #85)
Rule: a `prefixItems` tuple is a Java `record` named after the schema (`GeoPoint`), with one component per item in prefix order, named by the item title or `item0`, `item1`, and typed by the normal mapping of each item. It is the public type; the record's nested `Serializer` writes a JSON array of exactly its arity and its nested `Deserializer` reads one, rejecting any other length or a non-array with `MismatchedInputException`, which the object mapper surfaces as `SerializationException`. Items after the prefix are not modelled. The record is chosen over a `Tuple` class or a builder because Java has no native tuple type that carries names and an array codec, and a record gives value equality, `toString` and immutability for free. Consequence: a tuple has no `Builder`, so a model default for a tuple (`formatModelDefault`) that emits `.builder()` does not apply to it.
Where: `models/model.mustache` (the `vendorExtensions.javaModel.tuple` branch, reading `javaModel.arity`).
Test: `ObjectSerializerTest` (`aTupleModelEncodesAsAJsonArrayInIndexOrderAndDecodesBackEqual`, `aTupleModelRejectsAJsonArrayShorterOrLongerThanItsArity`).

### Error and serializer messages (D15, D17)
Rule: `ApiException.toString` renders `Response headers: {"a":"b"}` as compact JSON with sorted keys; the serializer says `Failed to serialize object to JSON: <detail>`, `Failed to deserialize JSON: <detail>` and `JSON nesting depth <N> exceeds limit 1000`.
Where: `api_exception.mustache`, `object_serializer.mustache`. Test: `ApiExceptionTest`, `ObjectSerializerTest`.

### Models
Rule: additional properties are written with the builder (`putAdditionalProperty`, `putAllAdditionalProperties`, `removeAdditionalProperty`, `additionalProperties(map)`), `setAdditionalProperty` is gone and the read accessor is unmodifiable (wave 2); the string form of an enum constant is its wire value; a `format: password` field prints as `***` in the model's `toString` (the wire still carries the value); a schema named like a public `java.lang` type of Java 21 is prefixed `Model` (all but `Module`, which `JavaLangClash` does not report); apiKey header names are escaped as Java literals in the redirect strip list.
Where: `models/model.mustache`, `BetterJavaCodegen` (`JAVA_LANG_CLASHES`, `processOpenAPI`). Test: `MetadataTest`, `ObjectSerializerTest`, `BetterJavaCodegenTest`.

### Per-call authenticators get the client
Rule: `BaseApi` hands its `ApiClient` to a per-call `HttpAwareAuthenticator` before using it, so a per-call OAuth2 or OIDC authenticator works.
Where: `base_api.mustache`. Test: `BaseApiTest` (`perCallHttpAwareAuthenticatorReceivesTheClient`).

### README and SKILLS
Rule: the README order is Requirements, Installation, Usage (quick start, raw responses, timeouts, request id, cancellation, custom HTTP client), Build, Test, Package, Caveats, Not supported. Cancellation is documented as the thread interrupt raising `CancellationException`; "Not supported" lists retries, XML bodies and `nodeType`, Link Objects and mutual TLS. SKILLS gains custom HTTP client, cancellation and raw-response sections.
Where: `readme.mustache`, `skills.mustache`.

### Already conforming in batch 6
Already conforming: F803 (server before options), F054 (content parameters in every location), F149 and F832 (`Class.operationId` in the Content-Type error), F215 (required plus nullable keeps the key), F824, F831, F833, F839, F868 (superseded in wave 2: final fields and a builder). F929 (java has one synchronous accessor, so D12 does not apply).


## Decisions taken in batch 7

- F1086 (D79): proxy URL validation messages replace any `user:password@` userinfo with `***@` (`TransportOptions.Builder.redactUserInfo`). Test: `TransportOptionsTest` (`unusableProxyUrlIsRejectedWithTheExactMessage` rows).
- F860: a request sent with `noDefaultHeaders` (the OAuth2 token POST and OIDC discovery) carries no `TransportOptions.defaultHeaders`. Test: `DefaultApiClientUnitTest`.
- F1162 (D83): a `BigDecimal` is written in plain notation in bodies (`StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN`) and in `stringify` (`toPlainString`). Test: `ObjectSerializerTest` (`FixtureWireValueTests`).
- F1080: the rendered `ApiException` caps the body at 1 KiB with a `... (N more bytes)` suffix, escapes CR, LF and control characters, and masks `Authorization`, `Proxy-Authorization`, `Cookie`, `Set-Cookie` and any header containing key, token or secret as `***`. The fields keep the real values. Test: `ApiExceptionTest`.
- F1093: a cross-origin redirect strips the static list plus any header whose name contains key, token or secret (the S15 heuristic). Test: `DefaultApiClientUnitTest` (`proxyAuthorizationSurvivesACrossOriginHttpRedirect`).
- F1165 (D92): a decoded response drops `content-encoding` and `content-length` from the returned headers; an identity body keeps them. Test: `DefaultApiClientUnitTest` (`zlibWrappedDeflateBodyIsDecompressed`).
- F1100: no pagination is generated yet. When added (D123, D124) it is a separate `<operation>Pages` method with the base method's parameters, returning a `Paginator<T>` with `items()` and `pages()`, found by inference in the generator or set by an override option, with vendor extensions read only by the Java generator as hints, never by a template, and never by changing the base method's return type. Nothing to test yet.
- F1084: SKILLS.md documents the whole error tree (`{{errorPrefix}}Exception` root, `SerializationException`, `OAuth2ServerException`, `OAuth2TokenException`, `ApiException`).
- Test additions with no source change: F1063 (`DefaultApiClientUnitTest`), F1067, F1114, F1115, F1116, F1124, F1130, F1144, F1146, F1148, F1149, F1163, F1164, F1175 (`ObjectSerializerTest`, `FixtureWireValueTests`, `ServerConfigurationTest`), F1068, F1113, F1127, F1142, F1143, F1155, F1158, F1161 (`PetApiTest`), F1069, F1070 (`StoreApiTest`), F1075 (`OAuth2TokenManagerTest`), F1121, F1169 (`BaseApiTest`), F1133 (`DefaultApiClientTest`).

## Decisions taken in batch 9

### A 401 on an OAuth2 or OIDC call drops the token and replays once
Rule: `HttpAwareAuthenticator` gains `default void invalidateAccessToken()` (a no-op), overridden by the client-credentials, password, auth-code and OIDC authenticators, which drop the cached access token and keep the refresh token (OIDC drops through its current delegate and never triggers discovery). `BaseApi.sendReplayingOnUnauthorized` calls it on a 401 from an `HttpAwareAuthenticator`, rebuilds the auth headers and sends the request once more; a second 401 is the usual `UnauthorizedException`. The request is not replayed when its body is not null, a `String` or a `byte[]` (stream, `File` and multipart are not); fresh headers equal to the ones just sent are still replayed once, as in the other SDKs (#821). API key, basic and bearer authenticators are not `HttpAwareAuthenticator`, so they never replay.
Where: `auth/http_aware_authenticator.mustache`, `auth/oauth/*`, `base_api.mustache`. Test: `BaseApiTest` (`UnauthorizedReplay`), the four `OAuth2*AuthenticatorTest`/`OpenIdConnectAuthenticatorTest` `invalidatingTheToken...` rows.

### PKCE S256 on the authorization-code flow
Rule: `buildAuthorizationUrl` always appends `code_challenge` and `code_challenge_method=S256` after `state`, from a fresh 43-character verifier (32 `SecureRandom` bytes, unpadded base64url) held in the authenticator; `exchangeCode` sends it once as `code_verifier` and forgets it (no verifier when no URL was built first). The challenge is `BASE64URL(SHA-256(verifier))` through `MessageDigest` (JDK only). OIDC rediscovery with new endpoints builds a new delegate and hands it the pending verifier (`adoptPkceVerifierFrom`). The OIDC authenticator appends a fresh 43-character `nonce` last, holds it across rediscovery and checks the `id_token` on exchange through the package-private `exchangeCode(code, idTokenCheck)` and `OAuth2TokenManager.exchange(..., idTokenCheck)`; a failure is an `OAuth2TokenException` and restores the previous session (D140).
Where: `auth/oauth/oauth2_auth_code_authenticator.mustache`, `auth/oauth/openid_connect_authenticator.mustache`. Test: `OAuth2AuthCodeAuthenticatorTest` (RFC 7636 appendix B vector, verifier shape, challenge proved by the exchange, single use), `OpenIdConnectAuthenticatorTest` (`rediscoveryKeepsThePkceVerifierOfTheAuthorizationUrl`).

### Automatic retries with backoff
Rule: `TransportOptions.Builder.maxRetries(int)` (default 2, 0 disables, negative rejected) and `getMaxRetries()`. `DefaultApiClient.sendHeaderPhase` runs one retry loop around the first send and its redirect hops, so a call has one retry count and a retry starts again from the first URL; it retries an `IOException` before a response (never a timeout, a `SSLHandshakeException` or an interrupt) and the statuses 408, 409, 429 and 500 to 599 except 501. The delay is `min(8 s, 0.5 s * 2^n)` reduced by up to 25% jitter, or `Retry-After` (seconds or HTTP date by the one grammar of D307, capped at 60 s). The wait and the retry draw from the single end-to-end deadline: when the remaining budget cannot cover the wait, the last response is returned (or the last error thrown) instead of retrying, so retrying never extends the timeout; an interrupt during the wait is the `CancellationException`. A stream body, or a multipart map holding a stream, is never retried (`isReplayableBody`). A retry is a fresh `HttpRequest` built from the first one, so it carries the same headers, authentication headers included (the transport never sees an authenticator; an expired token is replaced by the 401 replay above). The one stale-connection replay of `sendWithRetry` stays inside each attempt. README "Automatic retries" and SKILLS "Retries" replace the old "Not supported" entry.
Where: `transport_options.mustache`, `default_api_client.mustache`, `readme.mustache`, `skills.mustache`. Test: `DefaultApiClientUnitTest` (retry count, retryable statuses, `Retry-After`, budget, stream, fresh request, cancellation), `TransportOptionsTest`. Existing tests that expect one failing request now build the client with `maxRetries(0)` (`BaseApiTest.TestableApi`, `PetApiTest` typed routes, the dropped-connection rows).

### Rendered error text (already conforming, two gaps closed)
Rule: the rendered `ApiException` already capped the body at 1 KiB with `... (N more bytes)`, escaped CR, LF and control characters, and masked authorization, proxy-authorization, cookie, set-cookie and any name containing key, token or secret. Added `www-authenticate` and `proxy-authenticate` to the masked list and a `\t` escape (the same `\n`, `\r`, `\t`, `\uNNNN` forms node and rust render; java does not use `\xNN`). The fields keep the real values.
Where: `api_exception.mustache`. Test: `ApiExceptionTest`.

## Decisions taken in batch 10

### Fixed (code and test)
- F1103 (D79): a CA certificate that cannot be read says `failed to read CA certificate from "<path>": <cause>`, one that holds no certificate or does not parse says `failed to parse CA certificate from "<path>": <cause>` (an empty or non-PEM file gives `no PEM blocks found`). Where: `default_api_client.mustache`. Test: `DefaultApiClientUnitTest` (`nonexistentCaCertPathFailsFast`, `garbagePemCaCertPathThrowsIllegalArgumentException`, `emptyCaCertFileIsReportedAsNoPemBlocks`).
- F1118: `ServerConfiguration.getUrl` validates every variable, then substitutes in one pass over the template, so a value that contains `{other}` is never expanded again and an unknown placeholder stays literal. Where: `server_configuration.mustache`. Test: `ServerConfigurationTest`.
- F1088: `make lint` runs `mvn spotless:check checkstyle:check spotbugs:check`. Where: `makefile.mustache`.
- F1094: the jar manifest carries `Automatic-Module-Name` set to the invoker package (maven-jar-plugin 3.4.2). No `module-info.java`. Where: `pom.mustache`.
- F1096 (half): `jackson-jaxrs-json-provider` is gone (nothing used it). `jsr305` stays a compile dependency because the public types carry `javax.annotation.Nullable`; moving it to `provided` is a decision for the owner.
- F1055: the descriptor's `injectedArguments` is `options`, `server`, `requestContentType` and the locals of the operation body (`path`, `queryParams`, `headerParams`, `callTimeout`, `callMaxRetries`, `callHeaders`, `callRawQuery`), so a path or body parameter of that name becomes `optionsParam` and so on. Test: `BetterJavaCodegenTest.renamesAParameterNamedLikeAnInjectedArgument`.
- F893 (java half): the named examples of an optional parameter are rendered on its Options setter (`Example — <summary>: {@code <value>}`). Where: `api/options.mustache`, `BetterJavaCodegen.completeOptions`. Test: `JavaFormattingSpec.pluralExamplesShouldBeAttributedToParameter` (required `petId` examples on the operation); the optional-parameter rendering shows in the regenerated golden.
- F1072: `BetterJavaCodegenTypeMappingTest` is now `BetterJavaCodegenTest` (mirrors its source) and covers the generator identity, naming conventions, collection templates, discriminator flags and the injected names.

### Tests added for behaviour that already conformed
F901 (`proxyPasswordKeepsALiteralPlusSign`), F926 (`unusableTokenResponseHasTheCanonicalMessageAndNoCause`, five rows), F927 (`redirectThatDowngradesHttpsToHttpRefusesToReplayTheBody`, driven by a scripted `HttpClient`, so no TLS fixture), F1065 (IPv6 proxy rows in `TransportOptionsTest`), F1073 and F1074 (`BearerAuthenticatorTest`), F1119 (`ReadmeTest.socksNoteNamesTheJavaProxySetter`), F1123 (`ClientTest.customTransportWithoutCloseCanBeClosedTwice`), F1135 (`identityEncodedBodyPassesThroughUndecodedAndKeepsItsHeaders`), F1139 (`ServerConfigurationTest`, map and enum list copies), F1129 (`ComposedSchemaTest.TreatmentRecordTests`), F1161 (`StoreApiTest` typed status routes, 400 to 502), F1170 (`BaseApiTest` `sendsNoBodyWhenNull` now asserts a null body and no `Content-Type` or `Content-Length`), F1107 (the four remaining snake_case test names renamed).

### Already conforming
F215 (`ObjectSerializerTest` `requiredNullableKeepsExplicitNull`, `requiredNullableRejectsMissingKey`), F855 and F858 (batch 9), F1124 (the `o'neil` server, `ZZZZZZZZZZ` nickname and the slug rows are in the java tests), F1080 (batch 9).

### Not done in java, with the reason
- Binary response type: settled by D119 and built as `ByteStream` (see "Streaming: binary responses").
- A vulnerability and unused-dependency audit is #105.
- F1140: java reads each redirect body whole (`BodyHandlers.ofByteArray`), so a hop holds no connection to release and there is nothing to count.

## Gate lessons (what broke the gate and how to avoid it)

Generated Java is verified only by the Docker specs (`JavaBuildSpec`, `JavaClientSpec`, `JavaStaticAnalysisSpec`, `JavaRewriteSpec` (the OpenRewrite `UpgradeToJava25` dry run must change nothing, D182), `JavaFormattingSpec`, plus the lint and type specs). `JavaClientSpec` alone proves little. Run the whole set with `etc/ci-local.sh check Java` before any push; a compile error hides later Checkstyle and SpotBugs findings, so re-run everything after fixing one.
- Keep the generator class at Java 11 syntax: no `record`, no pattern-matching `instanceof`, no switch expressions, no `Stream.toList()`. Example: `AbstractBetterCodegen` failed with "switch expressions are not supported in -source 11". Catch it with `etc/ci-local.sh gradle --offline compileJava` after every codegen edit.
- Pattern matching is the opposite inside generated Java: Error Prone `PatternMatchingInstanceof` fires on `getClass()`/cast equals, and `EqualsGetClass` fires on the other form. Use `instanceof X other` directly in `model.mustache`. Catch it with `JavaBuildSpec`.
- Generated code and tests run with `-Werror` plus Error Prone, so any warning is a build error. Examples: `CanonicalDuration` (`Duration.ofMinutes(2)`, not `ofSeconds(120)`), `GetClassOnEnum`, `EmptyCatch`, `DuplicateBranches`, `OperatorPrecedence` (parenthesise mixed operators), `BooleanLiteral`, an unchecked `<T> T deserialize(...)` assigned to a concrete type. Catch with `JavaBuildSpec`; re-run without `-q`, which hides the warning text, and grep `WARNING.*\.java`.
- NullAway covers generated tests: never pass `null` to a `@NonNull` parameter, never dereference `getMessage()` or `getActualInstance()` (use `assertThat(ex).hasMessageContaining(...)`), and never narrow a `@Nullable` parameter in an override or mock. Example: `OAuth2TokenManagerTest` mock `sendRequest(@Nullable Object body)`. Catch with `JavaStaticAnalysisSpec`.
- NullAway also covers the generator: wrap a nullable value in `Objects.toString(x, "")` before it reaches a non-null helper. Example: `spec.keyParamName()` broke 8 codegens at once. Catch with `etc/ci-local.sh gradle --offline testClasses` before launching language gates.
- SpotBugs gates the generator and the generated code: `IMPROPER_UNICODE` (`ContentEncodingRule`), `MODIFICATION_AFTER_VALIDATION` (compute the replaced value before the `matcher`), `NP_NULL_PARAM_DEREF`, `DE_MIGHT_IGNORE`, and `EI_EXPOSE_REP` on models and options with mutable collections (keep their `@SuppressFBWarnings`). Fix the hit in the generator, never call it pre-existing. Catch with `./gradlew check` (not `compileJava`) and `./gradlew spotbugsMain`.
- Checkstyle (google_checks) rejects method names whose second letter is uppercase: `X-Swatch` becomes `xSwatch`, `X-Report-Date` becomes `xReportDate`. Name fixture parameters so the camelCase form has a lowercase second letter. The same holds for test methods: a sentence starting with the article "a" drops it from the method name (`@DisplayName("a null authenticator is refused at construction") void nullAuthenticatorIsRefusedAtConstruction()`), never from the display name. Suppress `AbbreviationAsWordInName` for spec-derived acronyms (`OpenAPIException`, `BetaOIDCService`). Never use `\uXXXX` escapes (`AvoidEscapedUnicodeCharacters`); write the character or a named constant. Keep local variable names lowerCamel, static factories out of the middle of a constructor group, and a javadoc glued to its method.
- `LineLength` cannot be fixed in generated Javadoc because google-java-format does not wrap spec prose; it is disabled in the checkstyle config. Lint a client regenerated from a real spec, since the petstore golden has short descriptions.
- Never use `//` comments in Java templates (`FormattingSpec` rejects `^\s*//($|[^/])`); use a `{{! }}` Mustache comment or a block comment. A `{{! }}` comment ends at the first `}}`, so never put a tag inside it. Catch with `grep -rnE '^\s*//([^/]|$)' src/main/resources/templates/java`, then regenerate.
- Never subclass what a template made `final` and never reorder constructor parameters without fixing every `super(...)` call. Example: `PetStoreBasicAuthenticator extends BasicAuthenticator`. Catch with `grep -rn "extends <Class>"` before adding `final`, then compile.
- Imports in generated tests are checked only by compiling (`java.util.Map`, `OffsetDateTime` in the Options class); a type that moves into the same package leaves an unused import that `-Werror` rejects. Catch with `mvn -q compile` on the regenerated client right after a move.
- Never format numbers with the default locale; use `Locale.ROOT` (`HeaderSelector` produced `q=0,9`). Catch with the unit test under `-Duser.language=de`.
- Keep the pins: Error Prone 2.41 (2.49 needs `--add-exports` and breaks the forked javac), the pinned google-java-format, `<release>` 21 for `HttpClient.close()`. Do not swap `jsr305` for `org.jspecify` or add `module-info.java` without a full spec pass.
- Keep `mvn dependency:analyze` in the local gate: the generated pom must list exactly what shipped files import (CI "Lint Dependencies" job). Unit test reports live in `build/reports/tests/test`; a unit failure skips the integration specs, so run unit tests first.
- Use neutral names in templates (`FixtureVocabularyLeakTest`, `./gradlew -q test --tests FixtureVocabularyLeakTest`) and build test password and PKCE literals at runtime (GitGuardian). Regenerate and commit all 12 goldens with the template change; a stale golden passes locally and fails in CI.

## Decisions taken in wave 2

Owner decisions of 2026-11-17 and the triaged parity findings for java. Test names are generated-test names (templates under `templates/java/test/`) unless a generator test class is named.

### Error context on every API error
Rule: `ApiException` and every subclass carry `getRequestMethod()` and `getRequestPath()` (the path without scheme, host, query string or fragment). `BaseApi` sets them through `ApiException.fromResponse(method, path, status, headers, body)`; the older three-argument `fromResponse` leaves them `null`. `toString()` adds a `Request: GET /items/7` line after the status line when both are set; `getMessage()` is unchanged (the words of the server, or `API returned status code N` without any, D1120), as the class comment already requires. The OpenID Connect discovery failure sets them too.
Where: `api_exception.mustache`, `base_api.mustache`, `auth/oauth/openid_connect_authenticator.mustache`. Test: `ApiExceptionTest` (`fromResponseRecordsTheRequestMethodAndPathWithoutTheQueryString`, `everyStatusExceptionCarriesTheRequestContext`, `anAbsoluteRequestUrlIsReducedToItsPath`, `anErrorWithoutARequestRendersNoRequestLine`), `OpenIdConnectAuthenticatorTest` (`aFailedDiscoveryNamesTheRequestInTheError`). The canonical line wording is `Request: <METHOD> <path>`; the integrator reconciles it with the other eleven.

### `forUnusableResponse` is gone
Rule: the public factory is removed; `DefaultApiClient` builds the error with the public six-argument constructor. The F1177 and F1178 allow rows are dropped.
Test: the existing `ApiExceptionTest` constructor rows and `DefaultApiClientUnitTest` (`zlibWrappedDeflateBodyIsDecompressed`).

### Per-call options
Rule: every per-operation Options object carries `timeout(Integer millis)` (positive), `maxRetries(Integer)` (not negative) and `headers(Map)`, each with a getter. `timeout` and `maxRetries` replace the transport's value for that call (`TransportOptions` stays the default); `headers` are merged after the default headers and replace an authentication header of the same name (D21, #645). Java passes the operation's header parameters and the per-call headers in one map, so a declared header parameter with the name of an authentication header replaces it too. `ApiClient` has the default methods `sendRequest(..., Integer timeoutMillis, Integer maxRetries)`, the same with a `Supplier` of the authentication headers of a retry (also on `sendStreaming`), and `sendRequest(..., boolean noRedirect, boolean noDefaultHeaders)`; a transport that ignores them keeps working. `BaseApi` calls the four-argument method when no override is set. A parameter named `timeout`, `maxRetries` or `headers` becomes `timeoutParam` and so on (the descriptor's `injectedArguments`; `auth` left the list when the per-call authenticator did).
Rule (D208): every Options object also has `rawQuery(String)` and its getter, validated in the setter like `timeout` (a character outside the RFC 3986 query set or an incomplete percent-encoding is an `IllegalArgumentException` reading `Invalid raw query: must hold only URL query characters and complete percent-encodings`; the value is never echoed); the prelude reads it into `callRawQuery`, the `invokeApiFor*` methods hand it to `BaseApi.invokeCall`, and `appendRawQuery` adds it after the whole encoded query (the credential's query included) with `&` or `?`; a `Link` or next-URL page sets it to `null`. Test: `PetApiTest` (`bhvMisc083`, `bhvOptions800`, `bhvOptions801`).

Rule (D950 to D953): `invokeRequest` hands `NO_AUTH` to the pipeline when `credentialAllowed` is false. `OAuth2TokenManager.requestToken` holds the refresh and its fallback, and `notifyListener` runs after it, so an exception of the listener is never taken for a failed refresh. `ClientAuthMethod.authenticate` builds the client authentication of the grants and of the revocation.

Rule (D1124): `BaseAuthenticator` holds the `ChallengeResponder`, so the OAuth authenticators extend it as well, and the copy that `withScopes` makes shares it. `ChallengeResponder` and `challengeResponder()` are public only because the dispatch is in another package. `AuthServerClient` is in `auth.oauth` next to `OAuth2TokenManager`, which sends its requests with the package-private `AuthServerClient.post`. `BaseApi.answeredByCallback` runs the callback before the Digest answer and the token renewal, and `CallBudget.leaveOut` takes its time out of the timeout. `onChallenge` may throw `InterruptedException`, so a recipe can call `Clock.sleep`; it becomes the `CancellationException` of a cancelled call. Test: `BaseApiTest$ChallengeCallbacks`.

Rule (D405): every Options object also has `rawBody(Map<String, Object>)` (a `LinkedHashMap` copy, so the order and `null` values are kept) and its getter; the prelude reads it into `callRawBody`, `JavaOperationView.rawBodyArgument` hands it to the `invokeApiFor*` methods right after `rawQuery`, and `BaseApi.invokeCall` refuses it before anything is encoded when the body is not encoded as JSON (`isJsonBody`: binary, text, form, multipart), with the `undocumented.rawBodyMessage` text as an `IllegalArgumentException`. `sendAndDecode` merges it with `ObjectSerializer.mergeRawBody`, which finds the span of each top-level value with Jackson's parser locations and splices the text, so the documented properties keep their bytes; a body that serialises as an array or scalar is refused there, and a call with no body sends the map as the whole body with `Content-Type: application/json`. Its parameter in `sendAndDecode` is `rawFields`, because the method already has a local named `rawBody`. A `Link` or next-URL page keeps it. `Client.request(method, path, query, headers, body, RequestOptions)` returns `ApiResult<Object>` and calls `BaseApi.invokeRequest` through a private nested `Requester extends BaseApi` (the entry point's `request` is not on the `Client` interface, so fakes keep compiling): it checks the method and the path (`undocumented.*`), copies the query (a `null` value or list element is dropped), calls `invokeApiForResult` with the operation id `request`, and decodes the body to `Object` only when the answer is JSON and not empty. `RequestOptions` has `timeout`, `maxRetries`, `credentialOrigins`, `omitHeaders` and `shouldRetry`: a call is cancelled by interrupting the thread or by the client's `CancellationToken`, which no per-operation Options has. Tests: `PetApiTest` (`options802` to `options805`) and `ClientTest` (`options806` to `options813`).
Limit: superseded by wave 3: `mintsOptionsForEveryOperation()` is true, so an operation with no query, header, form or cookie parameter and no security has an Options object too (see "Every operation has an Options object" below).
Where: `api/options.mustache`, `api/api.mustache`, `base_api.mustache`, `api_client.mustache`, `default_api_client.mustache`, `BetterJavaCodegen`. Test: `BaseApiTest` (`PerCallOptions`), `DefaultApiClientUnitTest` (`aPerCallRetryCountReplacesTheTransportsForThatCallOnly`, `aPerCallRetryCountCanRaiseWhatTheTransportSet`, `aPerCallTimeoutAppliesWhenTheTransportHasNone`), `BetterJavaCodegenTest` (`renamesAParameterNamedLikeAPerCallSetting`).

### OIDC discovery keeps the default headers off the identity provider
Rule: discovery calls `sendRequest(..., false, true)`, a request that follows redirects but carries none of the transport's default headers. The token POST passes both flags. `noRedirect` alone keeps the default headers (D334).
Test: `DefaultApiClientUnitTest` (`aRequestWithoutDefaultHeadersSendsOnlyItsOwn`), `OpenIdConnectAuthenticatorTest` (`discoveryKeepsTheTransportsDefaultHeadersOffTheIdentityProvider`).

### Models are immutable with `toBuilder` (D68)
Rule: a model's fields are `public final`; `Model.builder()` and `model.toBuilder()` build and copy; `build()` (and the required-argument constructor) check the required properties, so a missing one fails with `<name> is required` whether it comes from code or from JSON. Jackson decodes through the nested `Builder` (`@JsonDeserialize(builder)`, `@JsonPOJOBuilder(withPrefix = "")`, auto-detection off on the builder so only annotated methods are properties). A required nullable property needs an explicit set (`<name>IsSet`), which keeps the D66 rule. A collection is copied into an unmodifiable one when the instance is built (`copyKind` and `copyImpl` come from the decided field, `vendorExtensions.decided`); a `byte[]` is cloned. A defaulted property keeps its default in the builder. A model with additional properties writes them through `putAdditionalProperty` (the any-setter), `putAllAdditionalProperties`, `removeAdditionalProperty` and `additionalProperties(map)`, reads them through the unmodifiable `getAdditionalProperties()`, and has no public `setAdditionalProperty`.
Where: `models/model.mustache`, `BetterJavaCodegen.postProcessModelProperty`. Test: `MetadataTest` (additional-property rows, `testModelFieldsAreFinal`, `testToBuilderCopiesWithOnePropertyChanged`, `testCollectionPropertyIsCopiedAndUnmodifiable`, `testBuilderRejectsAMissingRequiredProperty`, `testBuilderMethodsAreNotJsonProperties`), `BetterJavaCodegenTest` (`recordsHowACollectionPropertyIsCopiedIntoTheImmutableModel`).

### Typed union factories and accessors
Rule: a `oneOf` or `anyOf` wrapper gains `ofVariant(v)` per variant and, for a variant that is a bare class name, `isVariant()` and `asVariant()` (an `Optional`); a generic or array variant has only the factory because `instanceof` is not legal for it. The variant name is the Java type read as words (`ListOfString`, `ByteArray`). The `(Object)` constructor stays, so nothing breaks; java does not reject a non-variant in the constructor.
Where: `models/model.mustache`, `vendorExtensions.variantName` from the shared walker (`BetterJavaCodegen.unionVariantBaseName`: `ListOfString`), with `isPlainVariant` and `isObjectVariant` set by `BetterJavaCodegen.markUnionVariantFlags`. Test: `ComposedSchemaTest` (`TypedVariantTests`), `BetterJavaCodegenTest` (`namesTheVariantsOfAUnionForTheTypedFactories`).

### Several 2xx responses decode by the status that arrived
Rule: for an operation with `hasMultiple2xx` the generated method passes `BaseApi` a decoder that decodes the body as the schema of the actual status (a `2XX` range last) and wraps it with the union's `(Object)` constructor; the other statuses and the empty body are unchanged. A body that does not match the schema of its status is a `SerializationException`, never a fall-through to another variant.
Where: `api/api.mustache`, `base_api.mustache` (`decodeVariant`). Test: `StoreApiTest` (`testReserveStockDecodesTheBodyAsTheSchemaOfTheStatusThatArrived`, `testReserveStockRejectsABodyThatDoesNotMatchTheSchemaOfItsStatus`).

### Optional body with no other argument
Rule: an operation whose only argument is an optional request body also has `op()` and `opWithHttpInfo()` (`hasOptionalBodyOnly`, computed after the shared pass because that is what removes inherited global security).
Test: `StoreApiTest` (`testPlaceOrderWithoutAnArgumentSendsNoBody`), `BetterJavaCodegenTest` (`onlyAnOperationWithNothingButAnOptionalBodyGetsTheNoArgumentOverload`).

### Non-finite decode and strict containers
Rule: a `float` or `double` literal that overflows to infinity (`1e400`, `1e40` for a float) fails the decode with `Number is out of range for Double`; the stock deserializer still does everything else, so every coercion rule stays. F006: the mapper's strict coercion (`ALLOW_COERCION_OF_SCALARS` off, `ACCEPT_FLOAT_AS_INT` off) already applies to each element of a `Map` or `List`, so no extra walk is needed; the new rows pin a fractional, a quoted and an out-of-range map value.
Where: `object_serializer.mustache` (`FiniteNumberDeserializer`). Test: `ObjectSerializerTest` (`overflowingNumberLiteralIsRejected`, `wrongTypedMapValueThrows`, the matrix row).

### Package metadata and the sources jar
Rule: the options `repositoryUrl`, `homepageUrl` (defaults to `repositoryUrl`), `authors` (comma separated, one pom `developer` each), `documentationUrl` and `issueTrackerUrl` are wired into `pom.xml` (`url`, `scm`, `developers`, `issueManagement`) and the README Package list; `licenseId` already existed. The pom builds a sources jar (`maven-source-plugin` `jar-no-fork`). Nothing is rendered for an option that is not given.
Where: `BetterJavaCodegen` (`cliOptions`, `processOpts`), `pom.mustache`, `readme.mustache`. Test: `BetterJavaCodegenTest` (`homepageDefaultsToTheRepositoryAndAuthorsBecomeAList`), the generated pom in the golden.

### Named examples reach the Options setter
Rule: batch 10 rendered the examples in `options.mustache` but the shared pass captures them only after the Options files are written, so the golden showed none. `completeOptions` now captures them first (`model/DocExamples.captureForParameters`), so `FindPetsByStatusOptions.status` carries `Example — Available only: {@code available}`.
Where: `BetterJavaCodegen`. Test: the generated Options javadoc in the golden (`JavaFormattingSpec.pluralExamplesShouldBeAttributedToParameter` covers the required ones).

D169 and D170: the operation javadoc (method, `WithHttpInfo` and stream variants, through `api/operation_doc_examples.mustache` after the response summaries, since javadoc block tags must come last) renders each request-body and success-response example as `<p>{heading} example: {summary}`, its description and `{@code value}`, then each option-listed vendor extension as `<p>Extension {name}: {value}`, and each typed response-header accessor in `api/response_headers.mustache` adds `<p>Example: {@code value}`.

### README notes
Rule: the README Caveats say that optional and nullable are one `null` (except required plus nullable), that an unknown enum or discriminator value fails, that repeated response headers are joined with `, `, which compression is negotiated, that the SDK logs nothing without the logging hook (D1123), that a binary response is a stream (see the Streaming section), that `Configuration` and `TransportOptions` stay separate, and what the version means; a Usage section covers per-call options, error context, immutable models and unions.
Where: `readme.mustache`, `skills.mustache`.

### Recorded, not implemented in wave 2
- F862 (credential environment variables and token provider): landed in wave 3 (see below).
- F1087 (runtime floor): java stays at 21. The floor is forced by `HttpClient.close()` (JDK 21), which `DefaultApiClient.close()` and the injected-transport rule depend on; the code otherwise needs 17 (sealed interfaces, records, pattern matching). 21 is a current LTS, so lowering it to 17 would mean giving up `close()` on the built-in client.
- F1060 and F1061 (warning for dropped OAuth2 flows and unnamed HTTP schemes): the warning is emitted by `AbstractBetterCodegen.buildOAuthSpec` and the security mapping, shared code.
- F866 ($ref sibling default): landed in wave 3 (see below).
- F1157 (`petstore_auth` in the petstore spec): the spec is shared by all twelve.
- F889 (compression, logging, versioning): done for java in the README Caveats above.

## Decisions taken in wave 3

The shared generator now hands every language the data for F827, F862 and F866; java adopts it in its own templates only.

### Every operation has an Options object
Rule: `BetterJavaCodegen.mintsOptionsForEveryOperation()` returns true, so each operation takes a trailing `<Operation>Options` (nullable, with an overload that omits it) carrying `timeout`, `maxRetries` and `headers`, even with no query, header, form or cookie parameter and no security. Such an Options object has a public no-argument constructor; no Options object has an `auth` field any more (see "Decisions taken in round 4"). The operation javadoc documents `@param options` for it (`vendorExtensions.op.optionsMinted`).
Where: `BetterJavaCodegen`, `api/api.mustache`, `api/operation_doc*.mustache`. Test: `BaseApiTest` (`PerCallOptions`: `anOperationWithNothingElseTakesThePerCallSettings`, `anOperationWithNothingElseWorksWithoutOptions`, `anInvalidTimeoutOrRetryCountIsRefused`), `BetterJavaCodegenTest` (`everyOperationGetsAnOptionsObject`).

### Credentials default from the environment
Rule: the generated per-scheme authenticator reads each credential it is given as `null` or empty from its `{PREFIX}_{FIELD}` variable (`securitySchemeEnvVars`, computed once for all twelve languages): the caller's value wins, then the variable, read once when the authenticator is built from `System.getenv()`; an empty variable counts as unset; a credential found nowhere throws `IllegalArgumentException` that names the scheme, the field and the variable. The package-private constructor `(…, Map<String, String> environment)` is the seam tests use, because a JVM cannot change its own environment; the public constructors pass `System.getenv()`. The general `BasicAuthenticator`, `BearerAuthenticator` and `ApiKeyAuthenticator` never read the environment. `BearerAuthenticator` gains `(host, tokenProvider)` and `(host, token, tokenProvider)` where the `Supplier<String>` runs before every request, each result validated like a fixed token; exactly one of token and provider is allowed. The per-scheme wrappers do not take the callback: a rotating token uses `BearerAuthenticator` directly, so the wrapper surface stays the majority `(host, token)`.
Where: `auth/scheme_authenticator.mustache`, `auth/bearer_authenticator.mustache`, `BetterJavaCodegen.renderSchemeAuthenticator`. Test: `SchemeAuthenticatorTest` (the wrappers of the Basic, Bearer and API key schemes: precedence, empty value, missing), `OAuth2ClientCredentialsAuthenticatorTest` (precedence, empty string, missing), `BetterJavaCodegenTest` (the three `...Wrapper...` rows).

### A `$ref` with a sibling default starts at the default
Rule: a property that is a `$ref` to a string enum with a `default` written next to it is initialised in the builder to `Enum.MEMBER` (`vendorExtensions.siblingDefaultIsEnum`, `siblingDefaultEnumType`, `siblingDefaultEnumVar`), so both the required-argument constructor and a decode that omits the key carry the default. A sibling default on a `$ref` to something other than an enum is still ignored.
Where: `models/model.mustache`. Test: `ObjectSerializerTest` (`refPropertyWithSiblingDefaultStartsAtTheDefault`).

### Error constructors take the request (surface)
Rule: `ApiException(statusCode, message, headers, body, errorBody, cause, requestMethod, requestPath)` is the full constructor (the path loses its query string there), the request fields are `final`, and each status exception has the matching `(message, headers, body, errorBody, cause, requestMethod, requestPath)` constructor, as the other eleven take them.
Where: `api_exception.mustache`, `errors/*Exception.mustache`. Test: `ApiExceptionTest` (`everyExceptionConstructorTakesTheRequestMethodAndPath`).

## Decisions taken in round 4

Owner decisions of 2026-11-17 that the shared generator now backs with data (`clientSchemes`, `hasClientSchemes` on the additional properties; `securitySchemeOrder`, `hasSecuritySchemes` and `securityNone` on each operation's `vendorExtensions.op`). java adopts them in its own templates only.

### The client takes one optional credential per security scheme
Rule: `Client.builder(host)` returns a `Client.Builder` with one setter per distinct security scheme, named after the scheme in camel case (`petStoreBasic`, `apiKeyHeader`; a name that is a Java reserved word or one of the builder's own methods gets `Credential` appended, `BetterJavaCodegen.javaClientSchemes`), each typed as that scheme's generated authenticator (OAuth 2 and OpenID Connect ones live in `auth.oauth`), plus `transportOptions(...)` and `build()`. A `null` argument leaves the scheme unset. `new Client(authenticator[, transportOptions])` stays for one credential that applies to every operation. Each operation resolves its credential with `BaseApi.resolveSchemeAuth("a", "b")`, passing the schemes of its own security list in the order the spec lists them: the first one the client holds wins, and `null` falls back to the client-level authenticator and then to no credential. `security: []` passes the `NO_AUTH` sentinel. The API classes take the per-scheme map as an optional fourth constructor argument (`(apiClient, config, authenticator, schemeAuthenticators)`). An OAuth 2 or OpenID Connect scheme credential is handed the shared `ApiClient` like the single authenticator. There is no per-call scheme override: no Options object has an `auth` field, `injectAuthFieldContext` is no longer called, `auth` is no longer an injected argument name, and the `Internal` method split that existed only to read `options.auth()` is gone. Every per-scheme wrapper also gains a `(String host)` constructor that reads every credential from its environment variable, which is how java expresses the canonical "all credentials optional" shape.
Where: `BetterJavaCodegen` (`processOpenAPI`, `javaClientSchemes`, `completeOptions`, the descriptor's `injectedArguments`), `client.mustache`, `base_api.mustache`, `api/api.mustache`, `api/options.mustache`, `api/operation_doc*.mustache`, `auth/scheme_authenticator.mustache`, `readme.mustache`, `skills.mustache`. Idiom differences: the extra fourth API-class constructor argument, the missing `*options.auth`, and the `PetFood` and `ReserveStockResponse` member differences (S4).
Test: golden `PetApiTest` (`testAddPetUsesTheCredentialOfTheSchemeTheSpecRequires`, `testAddPetUsesTheFirstDeclaredSchemeTheClientHoldsACredentialFor`, `testAddPetIgnoresACredentialHeldForAnotherScheme`, `testAddPetFallsBackToTheClientLevelAuthenticatorWhenNoSchemeMatches`, `testTheClientRoutesEachSchemeCredentialToTheOperationThatRequiresIt`, `testAClientWithNoCredentialSendsNoAuthenticationHeader`, `testNoOperationOptionsOffersAPerCallAuthenticator`), `ClientTest` (`builderTakesOneSetterPerSecuritySchemeNamedAfterIt`), `BetterJavaCodegenTest` (`clientSchemesCarryTheAuthenticatorImportAndTheBuilderSetterName`, `everyWrapperCanBeBuiltFromTheHostAlone`, `aParameterNamedAuthKeepsItsNameBecauseNoOptionsObjectHasAnAuthSetting`).

### Cookie parameters are sent raw or refused
Rule: a cookie parameter is sent exactly as given when every character is a legal RFC 6265 cookie-octet (`%` is one, so a value the caller percent-encoded stays as written); any other value (space, quote, comma, semicolon, backslash, control or non-ASCII character) throws `IllegalArgumentException` before the request, with the message `Cookie value for '<name>' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it`. The SDK never encodes a cookie value (a `content:` cookie is the exception: the SDK serialises it and encodes it itself, batch 5). The check already existed (`BaseApi.isValidCookieValue`); round 4 added the message hint and the tests.
Where: `api/api.mustache`. Test: golden `PetApiTest` (`deletePetRefusesACookieValueWithAnIllegalCookieOctet`, `deletePetSendsALegalCookieValueRaw`).

### Closing is graceful and idempotent
Rule: `DefaultApiClient.close()` marks the client closed and returns at once. A request is counted in (`beginRequest`) before it starts and out (`endRequest`) when it ends, both under one lock; the SDK-created `HttpClient` is released when the last in-flight request completes (immediately when none is), exactly once. A request after closing throws `IllegalStateException("ApiClient has been closed and can no longer send requests")`; a second `close()` does nothing; a caller-supplied `HttpClient` is never closed. `HttpClient.close()` on the JDK blocks until its own requests finish, so releasing only after the last one means `close()` itself never waits. `isTransportReleased()` is package-private, for tests.
Where: `default_api_client.mustache`, `client.mustache`. Test: `DefaultApiClientUnitTest` (`closingTheClientLetsARunningRequestFinish`, `closingTwiceIsANoOpAndReleasesTheTransportOnce`, `closingNeverReleasesACallerSuppliedTransport`), `ClientTest` (`closedClientRejectsFurtherRequests` pins the message, `closingTheClientLeavesASuppliedHttpClientOpenWhenBuiltFromTheBuilder`).

### Models are not validated when built
Rule: java is statically typed, so a model's builder and constructors cannot be handed a wrong type or an enum string that is not a constant, and they check no schema constraint (S3). Nothing in them raises on a value. A payload is validated only when decoded: a wrong-typed value, an unknown enum string and a missing or `null` required property fail with `SerializationException`. A model built in code without a required property still fails in `build()` (the settled D68 and  rule, `<name> is required`); the owner decision does not name it and java has not changed it, because turning the check off needs the required fields to hold `null` under NullAway, which the null checker forbids without relaxing it. Raise it with the owner before changing it.
Test: `ObjectSerializerTest` (`constructionNeverValidatesTheValuesItIsGiven`, `constructionAcceptsEveryDeclaredEnumConstant`, `decodingAWrongTypedValueFailsLoudly`, `unknownEnumStringIsRefusedByTheEnumDecodeFactory`, beside the existing `unknownEnumValueThrowsSerializationException` and `missingRequiredFieldThrowsSerializationException`).

### Not adopted in round 4
F1085 (generated TLS test material) is shared and out of scope for java.

- Trace context from the caller (#136): reads `Context.current()` on the caller's thread (`span.makeCurrent()`); the call is blocking, so no hand-off precedes the read (D95).

- **F15 (typed `additionalProperties`, #103).** The builder, accessor and `putAdditionalProperty` take the value type (`Map<String, V>`); Jackson types the any-setter value from the parameter, so a wrong JSON type fails with `SerializationException`. A null extra is rejected by `putAdditionalProperty` (a `NullPointerException`, wrapped in `SerializationException` on decode) unless the value schema is nullable.

## Compiled examples (#111)

- `src/examples/java/<package>/examples/Quickstart.java` (`templates/java/examples/Quickstart.mustache`, registered by `BetterJavaCodegen.planFiles` when `generateExamples` is on) puts the README Usage statements in `main`. The statements live once in `usage_statements.mustache`, included by the README Usage fence, the SKILLS Quick Start fence and the quickstart (`examples003`); the try-with-resources block closes the client, and with no example operation the client is built and closed. The credentials-per-scheme fence is one partial, `credentials_per_scheme.mustache`, shared by README and SKILLS.
- The pom adds `src/examples/java` as a second build-helper test source root, includes it in Spotless and pins `exec-maven-plugin` (main class and the test class path), all under `{{#generateExamples}}`, so a real client's pom does not change until it opts in. `make examples` is `mvn test-compile` (Error Prone and NullAway at error, `-Xlint:all`, `failOnWarning`); Checkstyle reads every test source root, so the example passes `google_checks.xml` with no suppression; SpotBugs analyses only main classes. `make examples-run` maps `API_BASE_URL` to `{PREFIX}_BASE_URL`, passes a placeholder `{PREFIX}_TOKEN` and runs `mvn exec:java`.
- `JavaExamplesSpec` writes every fence to `.out/fences/<file>_<nn>/Fence.java` in its own package `fences.<file>_<nn>`, so package-private class names never clash: a `file` fence is the file after the package clause (its classes are package-private, so the file name does not matter), a `statements` fence has its `import` lines hoisted and the rest placed in `static void fence() throws Exception` of a class `Fence`. It compiles them with `javac -Xlint:all -Werror` against `target/classes` and the class path from a pinned `maven-dependency-plugin:3.8.1:build-classpath`; nothing is run.
- A fence that calls an operation is a method taking the client and the operation's own arguments (`signatureArgsNoServer`: path, body, options) as typed parameters (`addPetOrReport(Client client, Pet pet, AddPetOptions options)`), never a model built with `new Model()` (the old `skills_example_arg.mustache` is gone, since a model with required properties has no public no-argument constructor). Behaviours `examples001` to `examples006` are in `test/ReadmeTest.mustache`, under `{{#generateExamples}}`; use `split(regex, -1)` there, since Error Prone's `StringSplitter` warning fails the test compile.

## Streaming: binary responses (capability 1 of #114, D118 to D122)

### The transport returns an unread body
Rule: `ApiClient.sendStreaming(method, url, headers, body, timeoutMillis, maxRetries, idleTimeoutMillis)` returns an `ApiStreamResponse` record (status, lower-cased headers, the open body, `readBounded(maxBytes)`, `close()`, a `toString()` of the status only). The default implementation throws `UnsupportedOperationException` whose message is `<transport class name> cannot stream: it does not implement sendStreaming, ...`, so an injected `ApiClient` keeps working for buffered calls and never falls back to buffering. A non-2xx response is returned like any other (open body), as `sendRequest` returns it; `BaseApi` reads up to 64 KiB of it, closes it and raises the typed error with the operation's error schemas, because the schemas live there.
Where: `api_client.mustache`, `api_stream_response.mustache`, `base_api.mustache` (`invokeApiForStream`, shares the one `invokeCall` with `invokeApiForResult`, so the hook, the headers, the authentication and the 401 replay are the buffered code), `default_api_client.mustache`.
Test: `DefaultApiClientUnitTest` (`bhvStreaming001` and the rest), `BaseApiTest$BinaryStreams` (008, 017, 018, 030), `ClientTest` (021), golden `PetApiTest` (009).

### One header phase for both paths
Rule: `DefaultApiClient.prepare` merges the headers and builds the first request, and `sendHeaderPhase` runs the retries, the redirect loop (`followRedirects`) and the end-to-end deadline for a `BodyHandler<T>`; the buffered call passes `ofByteArray()`, the stream call `ofInputStream()`. A response that is retried or followed is handed to a `discard` consumer (a no-op for bytes, `close` for a stream). `HttpRequest.timeout` and the existing whole-future wait both end when the headers arrive with `ofInputStream`, so `timeout` bounds the header phase and never the body. The buffered path is behaviourally unchanged.
Where: `default_api_client.mustache`.
Test: every existing `DefaultApiClientUnitTest` row, `bhvStreaming010`, `014`, `016`.

### The body: idle timeout, truncation, decoding, cancellation
Rule: the body is a private `StreamBody` over a `WireGuard` (counts the wire bytes, remembers a connection failure, and raises when the body ends before its declared `Content-Length`) and, for an encoded body, a `LazyDecoder` (gzip, deflate, and br or zstd when the codec is on the class path) that opens the decoder on the first byte, so the call returns before the body starts. A read arms the idle timer on the injected clock (D232): a clock that implements the package-private `SystemClock.Scheduler` runs it on its own time (the test fake does), any other clock on the one shared daemon timer of `SystemClock`; the public `Clock` interface is unchanged. A read disarms it on return; expiry aborts the connection and the blocked read raises `NetworkTimeoutException`. A failed read is raised as `StreamException` (reset or truncation, status 0), `ApiException` with the real status and the cause (a decode failure), `CancellationException` (an interrupt, never a timeout), or `IllegalStateException` with the closed-client message (the client was closed). `close()` aborts instead of draining and is idempotent; end of body releases the connection. `TransportOptions.idleTimeout` is `Integer` milliseconds, default 60000, `0` or `null` disables it and `getIdleTimeout()` returns `null` when disabled.
Where: `default_api_client.mustache`, `transport_options.mustache`, `errors/StreamException.mustache`.
Test: `DefaultApiClientUnitTest` (`bhvStreaming011`, `012`, `013`, `015`, `019`, `020`, `031`, `032`, `033`, `clock004` on a fake clock), `TransportOptionsTest` (constructor rows).

### Response size cap (D138)
Rule: `TransportOptions.maxResponseBytes` is a `Long`, `null` (no limit) by default, validated in the builder setter and the constructor (`Invalid maxResponseBytes: must be a positive number of bytes (got N)`). With it set, the buffered call's `BodyHandler` is a private `CappedBodySubscriber` that fails before reading when a declared `Content-Length` passes the limit (not for HEAD, 204 or 304) and otherwise cancels the subscription, which drops the connection, as soon as the running count passes it; the failure is a private `BodyTooLarge` `IOException` that the retry loop never retries and `sendRequestInFlight` turns into `ResponseTooLargeException` (a direct `ApiException`, real status and lower-cased headers, empty body, `getLimit()`, `isRetryable()` false). `decompressBody` reads every decoder through `readCapped`, so a body that inflates past the limit stops there. It applies to every hop the buffered call reads; streams are untouched.
Where: `default_api_client.mustache`, `transport_options.mustache`, `errors/ResponseTooLargeException.mustache`.
Test: `TransportOptionsTest` (`bhvOptions069`), `DefaultApiClientUnitTest` (`bhvTransport095`, `096`), `ApiExceptionTest` (`bhvErrors044`, `094`).

### Closing the client cancels open streams
Rule: `DefaultApiClient` counts an open stream as an in-flight request until it is closed or ends, and tracks it. `close()` marks the client closed, cancels every open stream (each frees its count, the last one releases the `HttpClient`), and returns; requests in flight that are not streams finish as before. A stream whose headers arrive after `close()` is closed and raises the closed-client error. The next read of a cancelled stream raises `IllegalStateException("ApiClient has been closed and can no longer send requests")`.
Where: `default_api_client.mustache`, `client.mustache`.
Test: `ClientTest` (`bhvStreaming021`).

### Binary operations return `ByteStream`
Rule: `BetterJavaCodegen.printStreamReturn` sets `streamsBinary` on `vendorExtensions.op` and rewrites `returnType` to `ByteStream` for an operation whose `streamKind` is `binary`, so every template (operation, interface, docs, `WithHttpInfo`) says `ByteStream` and `api.mustache` calls `invokeApiForStream`. The type reference field is not emitted for it. `ByteStream` is a `final` class extending `InputStream` (`getStatusCode()`, `getHeaders()`, `readAllBytes()` that reads everything and closes, an idempotent `close()` with no `throws`, a `toString()` of status and bytes delivered); `ApiResult<ByteStream>` has an empty `rawBody`. `AbstractBetterCodegen.postProcessSupportingFileData` hands the README and SKILLS the first such operation (`binaryStreamOperation`) for the Streaming example. An injected transport without `sendStreaming` makes a binary operation fail with the unsupported error: this is the accepted breaking edge of D119.
Where: `BetterJavaCodegen`, `api/api.mustache`, `api/api_interface.mustache`, `byte_stream.mustache`, `readme.mustache`, `skills.mustache`.
Test: golden `PetApiTest` (`bhvStreaming009`, the existing avatar, document and photo rows now close their stream), `DefaultApiClientUnitTest` (`bhvStreaming029`).

## Streaming: JSON Lines and server-sent events (capability 2 of #114, D120 to D122, D125)

### The stream method and the types
Rule: an operation with `streamOnly` (decorators `streamsSse` or `streamsJsonLines`, set by `BetterJavaCodegen.printStreamReturn`) has no buffered method and no `WithHttpInfo` variant in the class or the interface; `api.mustache` and `api_interface.mustache` emit `<op>Stream(...signatureArgs, @Nullable StreamOptions)` (the `operation_prelude` partial builds the path, query, headers and options exactly as the buffered method does) and an interface default overload without the `StreamOptions`. The return type is `JsonLinesStream<T>` or `SseStream<T>` (`T` is `streamItem`: the schema type, or `String` for a plain payload); a `{{operationId}}ItemType` field replaces the `TypeRef` field. `ServerSentEvent<T>` is a record, `StreamOptions` a fluent class with `Integer` milliseconds and bytes (`null` keeps the default), `EventStream` (package-private) holds `LineReader` (CRLF, LF, CR without a blocking look-ahead, a cut-off last line reported through `wasTerminated`, UTF-8, BOM dropped, `TooLongException` past the limit) and `SseParser` (`RawEvent`, `lastEventId()`, `retry()`).
Where: `event_stream.mustache`, `server_sent_event.mustache`, `stream_options.mustache`, `json_lines_stream.mustache`, `sse_stream.mustache`, `base_api.mustache` (`invokeApiForJsonLines`, `invokeApiForSse`), `api/*.mustache`, `BetterJavaCodegen`.
Test: `EventStreamTest` (the one mirror file, `streaming002` to `005` and `sse001` to `sse023` parser and engine rows), `DefaultApiClientUnitTest` (`streaming006`, `007`, `sse007`, `015`, `018` over the raw server), `BaseApiTest$EventStreams` (`streaming028`, `sse006`, `012`, `013`, `020`), `ClientTest` (`bhvMocking001` lists the stream method of a stream-only operation).

### The engine
Rule: `SseStream.open` sends the first request (its failure is raised from the operation method) and checks the answer; each reconnect is `opener.apply(lastEventId)`, which `BaseApi` implements as a fresh `invokeCall` (so the headers and the credential are built again, and the call hook runs again) with `Last-Event-ID` added only when the id is not empty. `Cache-Control: no-cache` and `Accept-Encoding: identity` are added unless the caller or the default headers set them. A lost connection is a clean end, a `NetworkException` (a `StreamException`, an idle `NetworkTimeoutException`) or, on a reconnect, a 408, 429 or 5xx status; it counts one consecutive failure, reset by an event; a clean end that exhausts the budget raises a `StreamException`. `reconnectWaitMillis` (package-private, tested) is the server `retry` value, else `Retry-After`, else the delay doubling to 30 s less up to 25% jitter. An event named `error` raises `ApiException` with the real status and the data as the body; the terminator comes from the generator option `sseTerminator`; the SSE content type is checked on every connection and a mismatch is a `SerializationException`.
Where: `sse_stream.mustache`, `base_api.mustache`.
Test: `EventStreamTest`, `BaseApiTest$EventStreams`.

## Streaming: uploads (capability 3 of #114, D121 item 6)

### `BodySource` is the body type of a raw binary request
Rule: `BodySource` (`body_source.mustache`, a `final` class in the SDK package) has the replayable constructors `of(byte[])` (copied, length known), `ofFile(Path)` (length is the file size, reopened per send) and `fromSupplier(Supplier<? extends InputStream>[, long length])`, and the single-use `once(InputStream[, long length])`; `isReplayable()`, `length()` (`OptionalLong`), `open()` (public, for a custom transport; a single-use body opens once and its stream ignores `close()`) and a `toString()` of kind and length only. `DecidedBody.retypeStreamedUpload` runs before the shared pass and sets the body parameter type to `BodySource` when the operation's request body is binary and not multipart or form, so the operation, `WithHttpInfo`, the interface and the signature arguments all say `BodySource`; a multipart file parameter is a `BodySource` too (`MultipartFileParts.retype` retypes the operation's form parameters, and a list of them to `List<BodySource>`); a model's binary property keeps `InputStream`, as it is not a file input. `BaseApi` passes the `BodySource` to the transport as the body under any selected request content type and treats it as replayable for the 401 replay only when `isReplayable()`.
Where: `BetterJavaCodegen`, `body_source.mustache`, `api/api.mustache`, `api/api_interface.mustache`, `base_api.mustache`.
Test: golden `PetApiTest` (the avatar rows `bhvOperations070`, `071`, `072`, `076`), `BaseApiTest` (`bhvMisc217`).

### The transport sends it as it is read
Rule: `DefaultApiClient.prepare` turns a `BodySource` into a publisher: in-memory bytes use `ofByteArray`, anything else `BodyPublishers.ofInputStream(supplier)` wrapped by `fromPublisher(publisher, length)` when the length is known (Content-Length) and left alone when it is not (chunked); a known length of 0 is `NO_BODY`. The JDK subscribes once per send, so a retry and a 307 or 308 follow-up open the source again. Every stream the supplier opens is recorded on the `PreparedCall` and closed when the next one opens and when the call ends (`closeOpenedBody`, in the `finally` of both send paths); a single-use body hands out a stream whose `close()` does nothing, so the JDK's own close at the end of the data never closes the caller's stream. `isReplayableBody` is `isReplayable()`, so a single-use body gets no retry. A redirect that would keep the body (not a 303, and not the 301 or 302 that turn a POST into a GET) with a single-use body raises `ApiException` with the redirect status and `Refusing to replay a streamed request body`; the body is never buffered. The `InputStream` raw-body branch and the `File` and `byte[]` multipart branches are unchanged and still buffer.
Where: `default_api_client.mustache`.
Test: `DefaultApiClientUnitTest` (`bhvStreaming023` to `027`, `bhvMisc163`), `BaseApiTest` (`bhvRetries032`, at the SDK call level).

### A multipart body streams its file parts
Rule: a multipart file parameter is typed `BodySource` by `MultipartFileParts.retype` (only the operation's parameters; the Options class imports it from its printed types, see `libraryImportsOf`). `DefaultApiClient.buildMultipartBody` collects the body as segments: the bytes of every part's headers and text, and each `BodySource` file part. A body with no source is built whole in memory, as before. A body with one is `streamedMultipart`: `BodyPublishers.ofInputStream` over a `SequenceInputStream` of `PartStreams`, an enumeration that opens each source when its turn comes, so a file is never held whole. `fromPublisher(publisher, total)` sends `Content-Length` when every source knows its length and the body is chunked otherwise. The sources are recorded in the same `openedBody` list as a body source, so retries and redirects reopen them and the call closes them. `isReplayableBody` of a multipart map is `false` as soon as one part is a single-use source, which sets `singleUseBody`; a redirect that needs the body again raises the existing `Refusing to replay a streamed request body`. `BaseApi.replayableBody` applies the same rule to the 401 replay.
Where: `default_api_client.mustache` (`buildMultipartBody`, `streamedMultipart`, `PartStreams`, `addMultipartField`, `isReplayableBody`), `base_api.mustache` (`replayableBody`, `invokeApiForSse`).
Test: `DefaultApiClientUnitTest` (`bhvSerialization059A`, `bhvMisc036A`, `bhvMisc098A`, `bhvMisc163A`), `PetApiTest` (`bhvOperations900`).

### An event stream request with a single-use body never reconnects
Rule: `SseStream.open` has an overload with `singleUseBody`; when it is true `maxReconnects` is 0 whatever the options say. `invokeApiForSse` passes `body instanceof BodySource source && !source.isReplayable()`.
Where: `sse_stream.mustache`, `base_api.mustache`.
Test: `EventStreamTest` (`bhvSse016`).

## Pagination (#163, D123, D124)

### The detector is shared, the Java templates only render it
Rule: `AbstractBetterCodegen.populatePaginationDecorators` computes `vendorExtensions.op.pagination` (`style`, `isToken`, `isLink`, `source`, `requestParam`, `requestParamName`, `cursorType`, `responseProperty`, `responsePropertyName`, `itemsProperty`, `itemsPropertyName`, `itemsFromBody`, `itemType`, `itemModel`) and `hasPagesMethod`/`pagesMethodName`; Java adds `paginatorType` (`Paginator<Item, Cursor>`, `Void` for a `Link` list). Model properties are public fields in Java, so the templates read `page.<propertyName>`, never a getter. It runs twice, once before the Options file is written (so a paged operation's Options object gets `copy()`) and once in the decorator pass; both agree because it is a pure function of the operation.
Where: `AbstractBetterCodegen`, `BetterJavaCodegen.populateOperationDecorators` and `completeOptions`.
Test: `OperationDecoratorTest`.

### `Paginator<T, C>`, `Page<T, C>`, `PaginationException`
Rule: `Paginator` (`paginator.mustache`) is an interface over `Iterable<T>` with `stream()` and `pages()`; the package-private `api/PaginatorFactory` (`paginator_factory.mustache`) holds the implementation and the factories the generated `...Pages` methods call: `ofCursor(start, fetch, items, next, hasMore, path)`, `ofOffset`, `ofPage`, `ofLink` and `ofNextUrl` (D1031: Java has no access level that spans the two packages, so a final class could not hide them). `LinkHeader` is package-private beside it. Each iteration gets a new page iterator, so nothing is read before the first `hasNext`/`next`, one request is made per page and there is no read-ahead. An end is an absent, `null` or empty cursor, or no `rel="next"`. A cursor equal to the one just sent (or a `Link` to the page just read, or a foreign origin) is held back: the page it arrived with is delivered and the next read raises `PaginationException`. Any failure of a fetch ends the iteration. `Page` is a record (`items` copied unmodifiable, `nextCursor`, `result`). `PaginationException` (`errors/PaginationException.mustache`) extends the root exception directly and carries the path without the query.
Where: `paginator.mustache`, `page.mustache`, `errors/PaginationException.mustache`, `api/operation_pages.mustache`, `api/operation_pages_interface.mustache`.
Test: `BaseApiTest$PagedLists` (`bhvPagination001` to `032`).

### Each page is an ordinary call; a `Link` page replaces the path
Rule: a token page calls `<op>WithHttpInfo` with `pageOptions.copy().<cursor>(token)`, so retries, timeouts, redirects, authentication, redaction and per-call options apply to every page. A `Link` operation's `WithHttpInfo` delegates to a private `<op>Page(...args, @Nullable String pageUrl)` whose body is the buffered call; when `pageUrl` is set it replaces `path` and clears the query, and `invokeCall` joins an authentication query to a URL that already has one with `&`. The origin of a next URL is checked against `config.getBaseUrl()`; an operation with a server of its own is not paged.
Where: `api/api.mustache`, `base_api.mustache`, `paginator.mustache`, `link_header.mustache`.
Test: `BaseApiTest$PagedLists` (`bhvPagination007`, `008`, `023`, `027`).

### Build lesson: the JDK 25 Unsafe notice
Rule: NullAway runs data-flow analysis for some constructs (a local assigned `null`, a nullable field read after a check), which loads Guava's cache and makes the forked javac print a `sun.misc.Unsafe` notice that `failOnWarning` counts. The generated pom passes `-J--sun-misc-unsafe-memory-access=allow` to the forked compiler, so such code no longer fails the build; a real warning hidden behind that notice (an unused field, for example) shows once the flag is set.
Where: `pom.mustache`.

- **D190 (security scheme 3.2 fields).** `auth/scheme_authenticator.mustache` adds a plain sentence to the doc comment of a scheme marked `deprecated: true` (`schemeDeprecated`; never a deprecation attribute) and exposes a declared `oauth2MetadataUrl` as `public static final String METADATA_URL` (`oauth2MetadataUrlLiteral`, escaped in `renderSchemeAuthenticator`). Test: `SchemeAuthenticatorTest` (`bhvAuthScheme700`).
- **D191 (device authorization flow).** `auth/oauth/oauth2_device_authorization_authenticator.mustache` (nested record `DeviceAuthorization`; package-private `sleeper` and `monotonicNanos` seams for tests) posts through the token manager's package-private `postDeviceAuthorization` and polls through `exchange`; the wrapper's arguments come from `buildJavaSuperArgs`. Test: `OAuth2TokenManagerTest` (`bhvAuthOauthTwoDevice700`-`706`).
- **D192 (HTTP Digest).** `auth/digest_authenticator.mustache` (`DigestAuthenticator`, `synchronized` challenge state, package-private constructor taking a cnonce `Supplier` as the test seam) implements `auth/challenge_authenticator.mustache` (`ChallengeAuthenticator`, registered by `planAuthFiles` under `hasDigestAuth`; public only because `BaseApi` is in another package); the per-scheme wrapper implements it by delegation (`isDigestWrapper`) and takes basic's arguments in `buildJavaSuperArgs`. `base_api.mustache` adds the answer after the auth headers and replays an accepted 401 challenge once in `sendReplayingOnUnauthorized` and `sendStreamReplayingOnUnauthorized` (`answerChallenge`, `requestTargetOf`), all under `{{#hasDigestAuth}}`. A digest scheme is a client scheme like basic (credential selection by scheme). Tests: `BasicAuthenticatorTest` (`bhvAuthDigest700`, `701`, `704`-`706`), `BaseApiTest$UnauthorizedReplay` (`702`, `703`, `DigestChallengeApiClient`).

- **D254 (File).** `BetterJavaCodegen.getSchemaType` resolves a schema `$ref` before the `typeMapping` (a `$ref` to a model named `File` is `File`); the `File`-to-`InputStream` mapping and the `java.io.File` import mapping are removed. The SDK code writes `java.io.File` in full in `default_api_client.mustache` and no longer imports it. A binary or file format still maps to `InputStream`.

- **Imported type names and blank descriptions.** `JavaModelDescriptor.IMPORTED_TYPES` lists every simple name in `importFor` (`List`, `Map`, `Duration`, `URI`, `UUID`, the Jackson annotations and so on), and each takes the `Model` prefix (`ModelDuration`), because a single-type import wins over a class of the same package and would hide the model in every file that uses it. `everyImportedTypeIsShadowed` in `JavaModelDescriptorTest` keeps the list equal to the `importFor` keys. `BetterJavaCodegen.postProcessModelProperty` clears a blank property description, so the model template does not print an empty Javadoc block (javadoc rejects it under `-Werror`). Test: `BetterJavaCodegenTest.aBlankPropertyDescriptionIsNoDescriptionInJava`.

## Nested serializer class names

Rule: a union or alias model's nested deserializer is `<Model>Deserializer`, and a tuple's serializer is `<Model>Serializer`. When the model name is longer than 100 characters it is `Deserializer` or `Serializer` (numbered when a model has that name), because the class file name `<Model>$<Model>Deserializer.class` passes the 255-byte file name limit. Where: `BetterJavaCodegen.nestedName`. Test: `BetterJavaCodegenTest`.

### SecretString in models and parameters (D288, #253)
Rule: the descriptor declares `scalar(PASSWORD, "SecretString")`, so a `format: password` field and parameter print `SecretString` and `ModelResolver` gives the field the `PASSWORD` kind; `Shape.secret()` keeps a codec from casting or writing it as it is. The `secretModule()` of `object_serializer.mustache` writes and reads the plain JSON string, the model builder has a plain-`String` overload (`secretOverloads` of `JavaModelView`), and four authenticators hold a `SecretString`. Tests: `ObjectSerializerTest` (serializationobject007, 018), `SecretStringTest`, `BasicAuthenticatorTest`, `BearerAuthenticatorTest`, `ApiKeyAuthenticatorTest`.

### Review round C: Java aligned with the majority (#727, #736, #738, #752, #753, #754, #771, #773, #775, #787, #794, #801, #802, #806)
Rule: a header value with CR, LF or NUL is refused in `applyHeaders` with `Header '<name>' contains a line break or NUL byte; the value is not shown`, whatever its source. The rendered error body is cut at 1 KiB without splitting a character, counts the bytes left out from the cut, and writes every control character as `\xNN`. A call that used up its time says `Request timed out after <n> ms`. `ApiKeyAuthenticator` takes a `Supplier<String>`; a discovery document that does not parse says `OIDC discovery document is not valid JSON` with no parser detail or cause; `pollForToken(authorization, cancellationToken)` ends with the cancelled error. An empty `anyOf` wrapper is refused with `<Name> has no instance to serialize`, a union prints `<Name>(<held value>)`, and an `anyOf` value that matched two variants alike equals the factory-built value. `SseStream.getLastEventId()` exists. A pattern `$` means the end of the whole value (`\z`), an integer bound is compared as `BigDecimal`, and NaN fails every bound and `multipleOf`. A 401 is replayed once even when the authenticator returns the headers it already sent. `api_exception.mustache` is the template of `ApiException` (#794).
Test: `ApiExceptionTest`, `DefaultApiClientUnitTest`, `ApiKeyAuthenticatorTest`, `OpenIdConnectAuthenticatorTest`, `OAuth2TokenManagerTest`, `ComposedSchemaTest`, `EventStreamTest`, `BaseApiTest` (`langjava068` to `langjava083`).
