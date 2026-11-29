# Decisions

This page lists the choices that are settled for all twelve SDKs, written for people who use the generated clients. Each one says what the SDK does and where to read the details for your language. The language pages are in [docs/languages](languages), and the type table is in [types.md](types.md). Work that is still open is listed at the end, with a link to its issue.

## Retries are on by default

Every client retries a failed call up to two times unless you change it. A call is retried after a network error that happened before any response arrived, and after a response with status 408, 409, 429 or any 5xx except 501. The end-to-end timeout covers all attempts together, so a wait that no longer fits in it ends the retrying. The wait starts at half a second and doubles up to eight seconds, with up to a quarter taken off at random, and a `Retry-After` header from the server is used when it is present. Set the retry count to `0` on the transport options to turn retries off, or change it for a single call with a per-call option (below).

A client that you build around your own HTTP client keeps the retry rules of that client in some languages: the Go page says that such a client never retries, for example. See the Retries or Automatic retries section of your language page: [Java](languages/java.md), [Kotlin](languages/kotlin.md), [C#](languages/csharp.md), [Node.js](languages/node.md), [Python](languages/python.md), [Ruby](languages/ruby.md), [PHP](languages/php.md), [Go](languages/go.md), [Rust](languages/rust.md), [Swift](languages/swift.md), [Dart](languages/dart.md), [Elixir](languages/elixir.md).

## Models are immutable

A model is never changed after it is built. To change one, you make a copy with the new value and leave the original as it was. The way to copy follows the language: a builder in Java (`toBuilder()`), a `with` expression on a record in C#, `copyWith` in Dart, `copy(...)` in Swift, `with` in Node.js and Ruby, `With<Property>` methods in Go and PHP (`withX()`), `model_copy` in Python, `with_<field>` methods in Rust, and the struct update syntax in Elixir. Kotlin models are data classes with read-only properties. Copies are shallow: a list or map inside the copy is the same one the original holds, so clone it before you change it in place.

## Enum member names and descriptions

An author can name the members of an enum with `x-enum-varnames`, `x-enumNames` or `x-enumnames` (an array by position in the `enum` list, or an object keyed by wire value) and describe them with `x-enum-descriptions`, `x-enumDescriptions` or `x-enumdescriptions`. If more than one spelling of a key is present the first in the order written here wins and generation logs a warning. A supplied name is treated as a source word: it is cleaned and cased exactly like a name derived from the wire value (so `on hold` is `ON_HOLD`, `OnHold`, `onHold` or `on_hold` by language), and two names that collide after casing get a numbered suffix. The wire value never changes, and only it is written and accepted on the wire; decoding a member name fails like any unknown value. A member with a description carries it as the one-line doc comment directly above it; a member without one keeps the comment it has today, so a spec without these keys generates identical code. A default on an enum property names the member that has the supplied name. A specification that already carried one of these keys may see members renamed (for example `LOW` becoming `Low` in a language that does not keep the author's casing).

## Unknown enum values fail loudly

When a response carries an enum value, or a discriminator value, that the SDK does not know, decoding fails with the SDK's serialization error and the message names the value; for an enum it also names the enum (or the property that holds it). The SDK never maps an unknown value to a default or a catch-all member and never passes it through silently. The reason is that a specification that is out of date should fail where you can see it, not produce a wrong value later. Read the section on unknown values in your language page to see the exact error type. This is D200, which supersedes D117.

## D117: An unknown enum value decodes to a catch-all member (superseded by D200)

**Decision (superseded).** Every enum had a catch-all member that an unknown wire value decoded to, and writing that member raised the serialization error. It was built in [#176](https://github.com/mridang/openapi-generator-plus/pull/176) for [#160](https://github.com/mridang/openapi-generator-plus/issues/160) and removed again by D200; no SDK has the member any more.

## Repeated response headers are joined

A response header that the server sends on several lines, such as `Link` or `Set-Cookie`, arrives as one value in which the lines are joined with `, ` in the order received. Header names are lower-cased. The headers are available from the `...WithHttpInfo` variant of each operation, which returns the status, the headers and the decoded body together.

## Streaming, uploads and pagination

A binary response is a `ByteStream`, so a large download never has to fit in memory, and a binary request body is a `BodySource` that is sent as it is read. A JSON Lines or server-sent events response has no buffered method: its `<operation>Stream` method returns a lazy sequence of items, and server-sent events reconnect with `Last-Event-ID` on a GET. A paged list gets an `<operation>Pages` method that returns a paginator with `items()` and `pages()`. Every SDK keeps retries, redirects, authentication refresh and the error contract up to the first body byte, and the call `timeout` stops at the response headers while an `idleTimeout` bounds each gap in the body. The decisions are D118 to D128 below, the per-language names are in each `docs/languages/<lang>.md` page, and an injected transport that cannot stream fails a stream call with a clear error while its buffered calls keep working.

## Options for a single call

Every operation accepts three settings that apply to that one call and replace the client-wide value: a timeout in milliseconds, extra headers (which win over a default header of the same name) and a retry count. Where a language has a native way to cancel a call, it is used instead of a shared wrapper: a `context.Context` in Go, a `CancellationToken` in C#, an `AbortSignal` in the Node.js per-call options, coroutine cancellation in Kotlin, thread interruption in Java, and so on; Dart, PHP and Elixir take an SDK-owned `CancellationToken` in the options of the call. A client-level cancellation set on the transport options cancels every call of the client (D202). Cancelling is never reported as a timeout.

## Several success responses decode by status

When an operation declares more than one 2xx response with different schemas, it returns a union of those schemas, and the body is decoded as the schema of the status that actually arrived, never by guessing from the shape of the body. Each language page shows how to ask the union which variant it holds.

## Unions are built with typed constructors where the language allows it

A `oneOf` or `anyOf` model is built from a variant, not from an untyped value, and read back through a per-variant test and accessor, wherever the language allows: `ofVariant`, `isVariant` and `asVariant` in Java, `FromVariant` in C#, `fromVariant` in Kotlin, Swift and PHP, `from_<variant>` in Ruby, a constructor per variant such as `NewDryFoodPetFood` in Go, a named constructor per variant in Dart, a sum type in Rust, a union type in TypeScript and module functions in Elixir. In Python the union is a pydantic wrapper that takes the variant as its one argument and rejects anything that is not a declared variant, so you read it with `isinstance` on `actual_instance`. A model that uses `allOf` with a discriminator is a different shape and is still open (issue #104).

## Credentials come from an argument, then the environment

An authenticator takes its credential as an argument. When you pass none, most SDKs read an environment variable once, when the client or authenticator is built, and an empty value counts as unset. An argument always wins over the environment. A credential that is found in neither place fails at construction time, not on the first request. A bearer token or an API key that rotates can instead come from a provider function that is called for every request. The variable names differ by language and by generated package, so they are listed on each language page. The OAuth 2 and OpenID Connect authenticators of every SDK, Dart and PHP included, read the environment the same way (#119).

## Errors say which request failed

An API error carries the HTTP method and the path of the request, without the query string and the fragment because a query may hold a credential, and the message shows them: `API returned status code 404 for GET /items/7`. The same fields exist on a network error and on a timeout, so a log line from a failed call tells you which call it was.

## Closing a client finishes what is running

Closing a client is safe to do twice. A request that is already in flight finishes, a request that starts afterwards fails with the error for a closed client, and an HTTP client that you supplied is never closed by the SDK. To stop one request, cancel that request (see the options for a single call above), not the client.

## Every API group and the client can be replaced in your tests

Every API group has an interface (an interface, protocol, trait or behaviour, whichever the language has) listing the operations of the group, and the client has one where the language can state it, so a test can replace the SDK with a hand-written fake: no mocking library, no network. The interfaces sit next to the existing classes and change nothing about them. The forms of an operation that leave out the optional parameters are default methods or extensions, so a fake writes one form per operation. A new operation in the API adds a member to the interface, and a fake that implements the whole interface stops compiling after you regenerate; the README of each SDK says how to write a fake that does not. Go has no client interface, because a Go interface cannot hold fields, so its `Client` fields are typed as the group interfaces and a struct literal of fakes closes cleanly; Elixir calls modules, so its fake is a module that implements the group behaviour.

## Configuration and transport options are separate

`Configuration` says what the API is (the base URL, the default headers and the server). `TransportOptions` says how bytes travel (proxy, TLS, timeout, retries and redirects). They overlap a little on purpose, because merging them would be a larger break than the overlap costs. The README of each SDK says which setting goes where.

## Optional and nullable are not told apart on the way out

A property that is optional and nullable is the language's own optional type, and an absent value and an explicit `null` are sent the same way, as absent, in every language except TypeScript. A property that is required and nullable is always written, as `null` when it has no value. A three-state type (absent, `null`, value) for PATCH-style APIs stays declined for now (decision [D112](#d112-the-three-state-optional-stays-declined)).

A query parameter that is required and nullable is kept the same way: when its value is `null` the key is still sent, with an empty value (`?note=`), never dropped, in every language. Its Options field is the language's nullable type with no default, so the caller must still state it. An empty string for a required nullable string parameter is still refused, and a required parameter that is not nullable still refuses `null`. Header, cookie, form, `content` and `deepObject` parameters keep their current behaviour.

## D110: Rust does not target the browser

**Context.** The Rust SDK is built on `reqwest` with `rustls-tls-native-roots`, Tokio, and native compression crates. The progenitor comparison ([#134](https://github.com/mridang/openapi-generator-plus/issues/134)) asked whether the crate should also build for `wasm32-unknown-unknown`. Go builds for `wasip1` (a different target, covered by `GoWasmSpec`) and Dart has a web transport; Rust had no stated position.

**Options considered.** (1) Support the browser target: it needs `cfg` branches for the transport, the TLS stack, the timers and the proxy and redirect options (none of which exist in a browser `fetch`), and a separate test harness. (2) Declare it unsupported and say so. (3) Say nothing.

**What was compared.** The progenitor comparison (#134) and `docs/comparisons/ogen.md` do not show a peer that promises browser support for a native-HTTP client. No browser build was benchmarked, because every transport option the SDK promises (proxy, CA, redirects, retries per socket) has no browser equivalent.

**Decision.** The `wasm32-unknown-unknown` browser target is not supported (owner decision of 2026-11-20). No code changes.

**Consequences.** Documented in [the Rust page](languages/rust.md#known-limits), the Rust `AGENTS.md` and the generated Rust README. Nobody adds `cfg` branches for the browser. A browser user calls the API through a server-side process.

## D111: Each SDK keeps the call style of its language

**Context.** ogen and progenitor each expose one style (ogen: blocking calls with a `context`; progenitor: `async`). Our twelve SDKs follow their language today, and the question was whether to add the other variant.

**Options considered.** (1) Offer a blocking and an async variant of every operation in every language. (2) Offer both only in languages with a split ecosystem (Rust, Python). (3) Keep one style per language, the style its developers expect.

**What was compared.** `docs/comparisons/ogen.md` (Go, blocking with `context.Context`), progenitor (Rust, async over `reqwest`) and swift-openapi-generator (`async throws` only). Doubling the operations would double the public surface of every SDK and every test suite, and the parity rules require the same shape in all twelve.

**Decision.** There are no sync and async variants. Node.js, Python, Dart, Rust, Swift, Kotlin and C# are asynchronous only; Java, PHP, Ruby, Go and Elixir are blocking only (owner decision of 2026-11-20). No code changes.

**Consequences.** Each language page lists its style under known limits. A caller who wants the other style wraps the call in its language's own machinery (a thread, a task or a runtime `block_on`).

## D112: The three-state optional stays declined

**Context.** ogen models optional and nullable values as `OptT`, `NilT` and `OptNilT` with `Set` and `Null` flags, so a PATCH-style call can send an absent key, an explicit `null` or a value ([docs/comparisons/ogen.md](comparisons/ogen.md), row "Optional and nullable"). Our SDKs use the language's own optional type and send absent and `null` the same way (F834).

**Options considered.** (1) A generator-owned wrapper type in all twelve languages. (2) Native three-state types where a language has one (TypeScript `undefined` versus `null`) and a wrapper elsewhere. (3) Keep the native optional and decline.

**What was compared.** ogen's `OptNil` types in Go, and the reference SDKs named in the root `AGENTS.md`, which keep the native optional. A wrapper changes every model signature in all twelve SDKs, and the shape must be identical across languages; no design was found that is idiomatic in each.

**Decision.** The three-state optional stays declined for now (owner decision of 2026-11-20). An optional and nullable property keeps the language's own optional type, and absent and `null` encode the same. A required nullable property is still written as `null`.

**Consequences.** A PATCH API that needs to clear a field with `null` cannot do so through a model; it needs a raw request. Revisit only with one design that works in all twelve languages. Documented in every language page's known limits.

## D113: An integer with no format is 64-bit

**Context.** An unformatted `type: integer` was 32-bit in all twelve SDKs (D54), so a server value above 2,147,483,647, such as a large identifier, failed to decode. The ogen comparison ([docs/comparisons/ogen.md](comparisons/ogen.md), row "Integer without format") found ogen maps it to `int`, which is 64-bit on the platforms that matter, and the progenitor comparison ([#134](https://github.com/mridang/openapi-generator-plus/issues/134)) found the same question. OpenAPI treats an integer without a format as unbounded.

**Options considered.** (1) Keep 32-bit and tell users to declare `int64`. (2) Widen it only where the language's native integer is already 64-bit. (3) Widen it everywhere.

**What was compared.** Option 2 leaves Java, Kotlin, C#, Go, Rust and Swift with a different type from Python, Ruby, PHP, Dart, Elixir and Node for the same schema, which the parity rules forbid. Option 3 changes the public type of every such field in six SDKs (`Integer` to `Long`, `int32` to `int64`, `i32` to `i64`, `Int` to `Int64` and so on), but the other six already hold 64-bit values.

**Decision.** An unformatted `integer` is 64-bit in all twelve SDKs (owner decision of 2026-11-20, supersedes D54 for the unformatted case). The generator writes `format: int64` on the schema before generation, so the range check and the error for a value outside the range are the ones `int64` already has. `format: int32` stays 32-bit.

**Consequences.** This is a breaking change to the type of every unformatted integer field, parameter and response in Java, Kotlin, C#, Go, Rust and Swift. A test in every language decodes a value above 2^31 (serialization131). In Node a value above 2^53 loses precision, as for `int64`. [docs/types.md](types.md) and each language page state the rule.

## D114: Go operations take the context as their first argument

**Context.** Issue [#146](https://github.com/mridang/openapi-generator-plus/issues/146) asked whether Go operations should take the cancellation context as the first argument, as Go code and ogen do, instead of inside the per-call options. [docs/comparisons/ogen.md](comparisons/ogen.md) lists the difference between the two clients.

**Options considered.** (1) Keep the context inside the options and default to a background context. (2) Take `ctx context.Context` as the first parameter of every operation.

**What was compared.** The reference clients named in the root `AGENTS.md` (the AWS SDK for Go v2, client-go, Stainless Go SDKs) and ogen all take the context first. Settled decision S7 (cancellation) already chose option 2 for the Go SDK, and the generated operations and every Go test already have the shape `api.AddPet(ctx, pet, options, callOptions...)`; the issue text described an older shape.

**Decision.** Go operations take `ctx` first, before the path parameters, the body and the options. No code changes were needed; the issue is answered by S7 and this record.

**Consequences.** A caller that has no context passes `context.Background()`. The trace context comes from the same argument (D101), and the `otelhook` adapter records its request count and duration in it too, so a metric exemplar names the caller's span, as the ambient context does in the other SDKs.

## D115: Header parameters named Accept, Content-Type or Authorization are ignored

**Context.** The OpenAPI specification says a header parameter named `Accept`, `Content-Type` or `Authorization` shall be ignored, because those headers are defined by the media-type and security objects. The SDKs turned such a parameter into an option that overrode the negotiated header ([#125](https://github.com/mridang/openapi-generator-plus/issues/125)).

**Options considered.** (1) Keep the override. (2) Ignore the parameter in every generator and let the SDK own the three headers. (3) Fail generation on such a parameter.

**What was compared.** ogen and the other generators that follow the specification drop these parameters; failing generation would block specs that exist in the wild.

**Decision.** `IgnoreReservedHeadersRule` removes a header parameter with one of the three names, in any case, from every operation and path item, whether it is written inline or by `$ref`, and the generation log warns about each one. The SDK negotiates `Accept` and `Content-Type` and the authenticators write `Authorization`. A caller who must send a different value still passes a per-call header.

**Consequences.** The Options type of an operation no longer has such a field, a breaking change for a caller that set one. The fixture operation `getPetByNote` declares the three parameters, so the petstore tests in all twelve languages prove they are gone: its generated signature and tests are unchanged.

## D116: A security requirement that names several schemes sends all of their credentials

**Context.** An operation's `security` is an OR of requirement objects, and each object is an AND of schemes: `security: [{bearer: [], apiKey: []}]` means one request must carry both credentials. Only the Rust, Dart, Go and PHP SDKs sent both; the other eight used the first scheme they held and sent a single credential (fixture operation `getAuditTrail`, catalogue id misc074). [docs/comparisons/ogen-source-review.md](comparisons/ogen-source-review.md) lists the question as a user need.

**Options considered.** (1) Keep one credential per operation and document it. (2) Send every credential of the requirement, with the same selection rule everywhere.

**What was compared.** The four SDKs that already did it share one rule, and the other eight had only a missing feature, no language reason: each has a per-scheme credential table and a composite is a small class over the language's own authenticator interface.

**Decision.** Every SDK picks the first requirement whose every scheme the client holds and sends the headers, query parameters and cookies of all of them; when no requirement is complete it uses the first one the client holds in part; when none matches it falls back to the client-level authenticator. A composite that includes a token authenticator hands the transport to it and drops its cached token on a 401, as a single token authenticator does. The shape is the same in each language: a requirement-aware resolver next to the existing scheme resolver (`resolveRequirementAuth`, `requirementAuthenticator`, `requirement_authenticator`, `requirement_auth`) and a composite authenticator class.

**Consequences.** An operation whose requirement names two schemes now sends both credentials in all twelve languages, with a tagged test per language (misc074). The exceptions for misc074 are removed.

## D118: Streaming goes through one transport method that returns an unread body

**Context.** The transport contract of all twelve SDKs (`sendRequest` returning a response whose body is a string) reads every response in full before it returns, so it cannot carry a server-sent event feed, a JSON Lines export or a large download, and the finding F837 deferred streaming for that reason ([#114](https://github.com/mridang/openapi-generator-plus/issues/114)). The injected transport is the only escape hatch and it makes every user rebuild signing, error mapping and decoding.

**Options considered.** (1) Keep the buffered contract and document the injected transport as the only way to stream. (2) Replace the buffered method with a streaming one everywhere. (3) Add one method next to the buffered one that returns the response with its body not read yet, with a default implementation that throws. (4) A callback or reactive style (the AWS Java event stream handlers).

**What was compared.** The Swift OpenAPI runtime makes every body an `HTTPBody` (an `AsyncSequence` of chunks) and says transports need no extra support, and progenitor makes the stream the only form: option 2 would break every custom transport in twelve languages. Guzzle says streaming "must be implemented by the HTTP handler used by a client" and PSR-18 cannot express it, so a transport has to opt in. The AWS Java handlers are a reactive adapter, not a base. The full table of about two dozen SDKs and generators, with sources, is in [docs/design/streaming.md](design/streaming.md).

**Decision.** The transport gets one new method, `sendStreaming` in the language's casing, that returns the status, the headers and a body that has not been read. Its default implementation throws the language's built-in unsupported error with a message that names the transport, so a transport someone injected keeps working for buffered calls and a streaming call on it fails clearly instead of falling back to buffering. A language whose interfaces cannot carry a default method (Go, PHP) reaches the same behaviour with a second interface that the SDK checks at call time. The buffered `sendRequest` is unchanged.

**Consequences.** Retries before the first body byte, redirects, authentication refresh, redaction and the error contract run in the SDK on top of the new method, so a caller keeps them. A transport that does not implement the method fails binary operations too (D119). Supersedes the part of F837 that deferred the transport contract.

## D119: Binary responses are streams in all twelve SDKs

**Context.** Today the shape of a binary response differs: java, csharp and ruby return an object that looks like a stream but is memory-backed, and the other nine return bytes in memory. Either way the whole body is read before the caller sees it, so a large download can exhaust the memory of the caller's process ([#114](https://github.com/mridang/openapi-generator-plus/issues/114), findings F837 and F332).

**Options considered.** (1) Bytes in the base method and a stream only in a separate method. (2) A stream in the base method in all twelve, with a helper to read it all. (3) Leave the three different shapes.

**What was compared.** Stainless-generated OpenAI and Anthropic SDKs return a buffered result and offer a separate streaming call; the Swift runtime and progenitor make the stream the only form; Go's `net/http` hands out a `Body` the caller must close. The earlier proposals recommended option 1 because it matches the Stainless pattern and breaks three languages instead of nine. The owner weighed that against memory safety: with option 1 the easy call is the unsafe one.

**Decision.** Option 2. An operation whose success response is binary (`application/octet-stream`, an image, `type: string, format: binary`, any binary media type) returns a byte-stream carrier (`ByteStream`) in every language. The carrier has the status code, the lower-cased headers, an idempotent `close()` and a read-all helper for the caller who wants the bytes in memory. There is no second `Stream` method for a binary operation. JSON and text responses stay buffered. The carrier per language is in [docs/design/streaming.md](design/streaming.md) section 6.1.

**Consequences.** A breaking change for all twelve, which is allowed before the first release: java, csharp and ruby change the type they return and the other nine change from bytes to a stream. A caller that wants the old behaviour calls the read-all helper. A transport that does not implement the streaming method (D118) fails binary operations with the clear unsupported error. This replaces the recommendation of the earlier drafts (bytes in the base method).

## D120: JSON Lines and server-sent events get a `<op>Stream` method that returns a typed sequence of items

**Context.** Specifications that describe an endless or very long response (`text/event-stream`, `application/x-ndjson`, `application/jsonl`) are generated as an operation that reads the whole body, which never ends for an event feed ([#114](https://github.com/mridang/openapi-generator-plus/issues/114), [#71](https://github.com/mridang/openapi-generator-plus/issues/71), [#72](https://github.com/mridang/openapi-generator-plus/issues/72)).

**Options considered.** (1) A generator option or a vendor extension that switches streaming on. (2) A method chosen by a request parameter such as `stream: true` (Speakeasy fragments, Fern `stream-condition`). (3) A method generated from the response media type alone.

**What was compared.** The content type is the signal in ogen, the Swift runtime, Speakeasy, Fern (auto-detected since February 2026), liblab and APIMatic; no vendor needs a switch except for a mixed endpoint. OpenAPI 3.2 added `itemSchema` for sequential types. Stock openapi-generator has no streaming support at all. The existing decision to decline opt-in feature flags (#131) points at option 3.

**Decision.** Option 3, with no rollout flag. For a JSON Lines or SSE success response the generator adds `<op>Stream`, which returns the language's lazy sequence of items: the schema type `T` for JSON Lines and `ServerSentEvent<T>` (with `id`, `event`, `data`, `retry`) for SSE. Such an operation has no buffered method. TypeScript returns `SseStream<T> extends AsyncIterable<ServerSentEvent<T>>` with an idempotent `close()`; Java returns `SseStream<T> extends Iterator<ServerSentEvent<T>>, AutoCloseable` with an idempotent `close()` and `asPublisher()`; the carriers of the other ten are in [docs/design/streaming.md](design/streaming.md) section 6.1. The schema is read per version: in OpenAPI 3.0 and 3.1 `schema` is the item (JSON Lines) or the `data` payload (SSE), in 3.2 `itemSchema` is the item (for SSE the event envelope with `contentSchema` on `data`), and the registered extension `x-oai-itemSchema` is accepted as an input by the Java detector and never by a template. `application/json-seq` stays excluded. An operation that is streamed is never also given a paged method (D123).

**Consequences.** The surface of every SDK grows by a small family of stream types and `ServerSentEvent`. `OnlyAllowJsonRule` must keep the streaming media types. An endpoint that returns JSON or a stream depending on a request parameter is not covered in v1.

## D121: Streams share one set of lifecycle rules

**Context.** A stream outlives the call that opened it, so the buffered rules for timeouts, retries, closing and uploads do not carry over unchanged.

**Options considered.** For the timeout: keep the end-to-end timeout over the body, or split it. For errors: reuse the network error or add a class. For closing the client: wait for open streams or cancel them. For uploads: native stream types with a native replay rule, or one small wrapper.

**What was compared.** Go's `Client.Timeout` "will interrupt reading of the Response.Body", .NET's `ResponseHeadersRead` bounds only the headers, Anthropic exposes a per-read timeout, Guzzle has `read_timeout` and APIMatic has a 60 second stream read timeout: an end-to-end timeout cannot apply to a body. Stainless, Anthropic, ogen and Speakeasy close the response when the consumer stops early. The Swift runtime's `HTTPBody` has the same replayable-or-single-use pair this design adopts for uploads. Go 1.27 drains an HTTP/1 body on `Close()`, which an endless feed would never finish.

**Decision.** (1) Stopping early releases the connection, even when the consumer never reads to the end. (2) `close()` is idempotent in every language. (3) There is one `StreamError`, a subclass of the SDK's network error, for a failure after the headers (a reset, a body that ends short); an idle timeout stays the network timeout error and a decode failure stays the serialization error. (4) The call timeout covers dial, TLS, send, the wait for the headers, redirects and retry waits and stops at the headers; an idle timeout bounds the gap between two reads of the body, 60 seconds by default for every kind, `0` or none turns it off, and an SSE comment line counts as activity. (5) Nothing is retried after the first body byte has been handed to the caller. (6) An upload takes a `BodySource`, replayable (bytes, a file or path, a factory that opens a fresh stream) or single use (a stream handed over); a single-use body is never buffered and never retried, and a 307 or 308 is refused for it. (7) `client.close()` cancels the streams that are open, where it used to finish what is running; requests in flight that are not streams still finish, and the Go stream `Close()` cancels the context before it closes the body.

**Consequences.** The sentence about closing a client in [Closing a client finishes what is running](#closing-a-client-finishes-what-is-running) gains an exception for open streams when this is built. `StreamError` is one new public class in each SDK. A 60 second idle default means a quiet feed needs a heartbeat or a larger setting.

## D122: Server-sent events reconnect on a GET, end on a terminator, and raise in-band errors

**Context.** A server-sent event feed can drop, can end with a marker value, and can report a failure as an event after the status line already said 200.

**Options considered.** For reconnect: automatic by default (browsers, ogen, go-sse), opt-in (Fern `resumable`, Ktor), never (OpenAI, Anthropic, httpx-sse, the .NET parser, the Swift runtime). For the end marker: hard-coded (OpenAI's `[DONE]`), a spec setting (Speakeasy, Fern, APIMatic), a generator option, nothing. For an error event: deliver it as an item (Anthropic's wire design) or raise it (the OpenAI Python SDK raises on an `error` payload).

**What was compared.** The WHATWG text reconnects on a network error, sends `Last-Event-ID` when the last id is not empty and stops on a 204 or a non-`text/event-stream` response. Replaying a request that has a body is the hazard, which is why Fern's switch is off by default. The 2025 and 2026 releases add parser cases: a comment line must not crash the stream, LF, CR and CRLF all end a line, an event with an id and no data is not dispatched but records the id. Details and sources: [docs/design/streaming.md](design/streaming.md) sections 11, 12 and 16.

**Decision.** Reconnect is off for a request that has a body, and for a GET it gives up after five consecutive failures without an event; both can be changed by the caller. Each reconnect is a fresh request that sends `Last-Event-ID`. The terminator is a generator option, default none, and the terminator value ends the stream and is not delivered. An in-band event named `error` raises the SDK's API error (the response status, the event data as the body) and is not reconnected; any other event is an item. The parser follows the WHATWG grammar and the test table includes comments and heartbeats, the three line endings and the id-only event.

**Consequences.** The GET default is the more eager end of the field (Fern ships it off), which the owner may revisit. A feed that sends no heartbeat is cut by the 60 second idle timeout (D121) and reconnects.

## D123: A paged operation gets a `<op>Pages` method that returns a paginator

**Context.** None of the twelve SDKs helps with a paged list: the caller reads the next-page token, offset or `Link` header from each response and writes the loop again ([#163](https://github.com/mridang/openapi-generator-plus/issues/163)). F1100 (java) and the C# note already say that pagination, when added, is a separate additive method and never a change to the return type of the existing one.

**Options considered.** (A) The existing method returns a page object. (B) A new method returns only an item sequence. (C) A new method returns a paginator with an item view and a page view. (D) An explicit cursor object. (E) Callbacks. (F) Reactive publishers. (G) Eager collect-all.

**What was compared.** Mature SDKs split into two families that both offer both views: AWS makes the page primary with item helpers, and Stripe, OpenAI, Anthropic, Azure, Octokit and Fern make the item primary with a page escape hatch; Google does both through one object. Each one uses the language's own sequence protocol, makes laziness free and treats page size and a total cap as different knobs; Stripe forces a limit on its collect-all. AWS Go and Soto stop on a repeated token, silently. The table of about two dozen SDKs and generators with sources is in [docs/design/pagination.md](design/pagination.md).

**Decision.** Option C. For each paged operation the generator adds `<operation>Pages` (C# `<Operation>PagesAsync`) with the same parameters in the same order as the base method; it returns a paginator with `items()` and `pages()` and no page wrapper as the primary type, and `pages()` yields a `Page<T>` value (items, next cursor, the same result `...WithHttpInfo` returns). The method makes no request until the first read, and each page is an ordinary buffered call with every retry, timeout, redirect, authentication and redaction rule. The cursor type follows the request parameter. A failed page raises the SDK error after the earlier items were delivered. A cursor equal to the one just sent, or an offset that did not advance, raises a new `PaginationError`, a direct child of the SDK's root error. There is no `maxItems` and no collect-all in v1. Iterating again restarts from the starting position. Elixir raises on a failed page instead of returning a tuple. Supersedes F1100 in its first form and the C# "Batch 7 follow-up" note.

**Consequences.** The base methods and the transport do not change, so this is additive. Each SDK gains `Paginator`, `Page` and `PaginationError`. Resuming is passing the next cursor as the starting parameter, with no separate resume API.

## D124: Pagination is detected conservatively, with vendor extensions as hints and an override

**Context.** An OpenAPI document has no pagination keyword, and the repository forbids a template to read a spec-sourced `x-*` key, forbids client-side validation and says an ambiguous spec must leave the manual call ([#163](https://github.com/mridang/openapi-generator-plus/issues/163)).

**Options considered.** A vendor extension read by the generator (Speakeasy, Fern, Stainless, Kiota), a service-model trait (Smithy), a structural convention (Google AIP-158), the run-time `Link` header (Octokit), conservative inference with an override (the Spring option `autoXSpringPaginated` is the only precedent in openapi-generator).

**What was compared.** Nobody infers freely: Stainless, Speakeasy, Fern, liblab and APIMatic all need a declaration, and Stainless's id cursor silently ends when the last item has no `id`, which is the failure #163 forbids. OpenAPI 3.2 added no pagination keyword. In 2026 Fern and Speakeasy added next-URL pagination, HTTP QUERY became RFC 10008, and nobody added inference. See [docs/design/pagination.md](design/pagination.md) sections 4, 7 and 9.

**Decision.** Detection is a Java rule in the shared generator that computes a generator-owned model; templates never read an `x-*` key. An operation is eligible only when it is a GET with one 2xx JSON response, exactly one array property, exactly one matching style and exactly one candidate each for the request and the response parameter; otherwise it gets no paged method and the generation log says why. Tiers 1 (token cursor) and 3 (`Link` header, RFC 8288, same origin only) ship first. Tiers 2 (id cursor with `has_more`), 4 (offset or page number) and 5 (next URL in the body) come later behind the explicit override. The Java generator reads `x-ms-pageable`, `x-fern-pagination`, `x-speakeasy-pagination`, `x-stainless-pagination-property`, `x-liblab-pagination`, APIMatic `x-pagination` and `x-dropshot-pagination` as hints, and a generator option overrides a hint and inference, for one operation or for the whole feature. A cursor in a POST body and a cursor in a response header other than `Link` are out of v1; HTTP QUERY (RFC 10008) is the later path for a read-only search with a body.

**Consequences.** Inference leaves some real paged operations manual, and the override and the hints exist for them. The generation log names every operation that was skipped. Link-header support needs an RFC 8288 parser and an origin check. A paged test fixture is an open item: whether the Chasm mock can answer a different page per cursor is not settled, and Go can use the in-memory test server of Go 1.27.

## D125: How binary streams were built in each language

**Context.** The first capability of D118 to D121 (the transport method, binary responses as streams, the idle timeout and `StreamError`) was built in all twelve SDKs, and the design left some points open or wrong for a given language.

**Decision.** (1) The transport returns a non-2xx response unthrown with its body open; the operation layer reads up to 64 KiB, closes it and raises the typed error, because the error schemas live there. Languages whose retry loop is in the operation layer (go, python, dart, rust, swift, elixir) run the retry and the 401 replay there and keep the transport call single shot; the others retry in the transport. (2) The unsupported error is the language's own: `UnsupportedOperationException` (java, kotlin), `NotSupportedException` (csharp), `BadMethodCallException` (php), `NotImplementedError` (python, ruby), `TypeError` (node), a `RuntimeError` (elixir), an `Unsupported` I/O error (rust), the sentinel `ErrStreamingUnsupported` (go), `UnsupportedError` (dart) and the new case `ConfigurationError.unsupported` (swift). Go, PHP, Python and Dart use a second interface or protocol checked at call time, because a structurally matched or `implements` class inherits no default method. (3) `idleTimeout` is a transport option in milliseconds, default 60000, `0` or none disables it, and a negative value is refused. In Rust it is applied per read by the SDK, not with the reqwest `read_timeout`, because that setting is client wide and would also bound the header wait. (4) The error class is spelled in the language's own idiom (`StreamException`, `StreamError`) and is a child of the network error with status 0. (5) `client.close()` cancels open streams and the next read raises the closed-client error; a stream whose headers arrive after the close is closed at once. (6) Compression: a stream call decodes gzip and deflate incrementally; where the platform cannot decode br or zstd incrementally or hides the decoder (php, ruby, elixir, swift, rust) the call asks for `identity` or `gzip, deflate` only. (7) Python's floor for urllib3 is 2.2.0, because the body is read with `read1`. (8) Rust does not enable the reqwest `stream` feature and does not use `async-compression`; `Response::chunk()` is enough, and its dependencies are `bytes`, `futures-core` and `futures-util`. (9) A .NET response drains up to 1 MiB for about 2 seconds on dispose, so the C# stream drops the connection with a cancelled read. (10) Elixir has no flow control with Req 0.5 (`into: :self`); Req 0.8 `Req.stream/4` would fix it and its use is confined to one module.

**Consequences.** The design page keeps the original signatures; this row is where the built shape differs. Nothing here is a new public concept beyond the names in D118 to D121.

## D126: JSON Lines and server-sent events as built

**Decision.** (1) The operation call sends the first request, so a first-request failure (typed error, wrong content type) is raised from `<op>Stream` itself. (2) A clean end of an event stream counts as a failure against `maxReconnects`, and a `StreamError` is raised when the budget is spent; with `maxReconnects` 0 (the default for a request with a body) a clean end just ends the stream. (3) Each reconnect is a fresh call through the SDK pipeline, so the call hook runs again and headers and authentication are rebuilt; `Last-Event-ID` is sent only when it is not empty. (4) The wait before a reconnect is the server `retry` value, else `Retry-After` on 429, 502, 503 and 504, else `reconnectDelay` doubling to 30 seconds with up to 25 percent jitter, computed by a pure function so tests never sleep. (5) A final line cut off by the end of the connection is dropped for server-sent events and decoded for JSON Lines. (6) A corrupt compressed stream raises the API error with the real status and the decoder error as its cause. (7) The parser is one table of raw inputs run in every language, in a mirror test of its source file (one new test file per language, as the design recommended). (8) The Rust parser decodes compressed bodies incrementally with the push decoders already in the manifest. (9) Swift decodes through URLSession; on Apple a corrupt compressed body reaches the SDK undecoded, so the corrupt-stream test runs on Linux only. (10) `StreamOptions` is a trailing argument of the stream method, except in Go (call options), Elixir (keyword list), Node (it extends the request options) and PHP, where a JSON Lines stream is a bare generator. (11) The generator option `sseTerminator` is validated to printable ASCII without quotes, backslashes, braces, `$` and `#`.

**Consequences.** The carriers that cannot be a language's own lazy protocol (Kotlin `Flow`, Ruby `Enumerator::Lazy`) are plain classes with `items()` or `lazy`.

## D127: Uploads as built

**Decision.** (1) `BodySource` is replayable (`of` bytes, `ofFile`, `fromFactory` or `fromSupplier`) or single use (`once`), with the constructors spelled in each language's idiom and accepting its native stream types. (2) A known length sends `Content-Length` and an unknown length is chunked; a length of 0 sends no body. (3) Any redirect that would keep the body (307 and 308, and 301 and 302 for a method other than POST) is refused for a single-use body with `Refusing to replay a streamed request body`; nothing is buffered. (4) A 401 replay needs a replayable body. (5) The SDK closes the streams it opens from a file or a factory and never the stream the caller passed. (6) An event stream request with a single-use body is never reconnected. (7) Multipart parts stay buffered. (8) The Dart browser transport buffers request bodies and has no file path.

## D128: Pagination as built

**Decision.** (1) Tiers 1 (token cursor) and 3 (`Link` header) are inferred; tiers 2, 4 and 5 are not shipped, because the id cursor and offset styles have weak inference (an item without an id, a short page against the end) and a next URL has no inferable name; they stay reachable through the override. Ids pagination004, 005, 006 and 029 are therefore not in the catalogue. (2) The override is the generator option `paginationOverrides` (a JSON map from `operationId` to `none` or to `{style, requestParam, responseProperty, itemsProperty}`) and `pagination=off` turns the feature off. (3) Vendor hints are read by the Java detector for `x-fern-pagination` (cursor form) and `x-speakeasy-pagination` (type cursor); any other style is ignored with a log line, and the order is override, then hint, then inference. (4) The request and the response cursor must both be strings or both integers, and an operation with its own servers is not paged. (5) `Paginator` and `Page` carry the cursor type as a second type parameter in the typed languages (`Void` or `Unit` or `never` for a `Link` list), and Rust and Go name the body type or erase it. (6) A repeated cursor, a `Link` back to the page just read or a cross-origin `Link` delivers the page it came with and raises `PaginationError` on the next read. (7) Pagination id 021 reads "A page that does not decode on a later page fails with the serialization error after the earlier items were delivered", because an unknown enum value on a later page fails the decode with the serialization error in every SDK (D200). (8) A `Link` page goes through a private `<op>Page` method that takes the page URL. (9) The test fixture is an in-process stateful server in the test templates of every language (Chasm cannot answer per cursor); Go does not need Go 1.27 for it.

## D129: Pagination tiers 2, 4 and 5 as built

**Decision.** The four styles that D128 left out are built in all twelve SDKs, behind the same inference, override and vendor hint rules as tiers 1 and 3. (1) An id cursor (tier 2) is a query parameter named `starting_after`, `after_id` or `after` with a boolean `has_more` and a string `last_id` or `next_cursor` on the page; the list ends when `has_more` is false. (2) An offset (tier 4) is an `offset` query parameter with a `limit`, and a page number (tier 4) is a `page` query parameter with `per_page`, `page_size`, `size` or `limit`; the next offset is the offset sent plus the items received, the next page is the page sent plus one, and both end on an empty page or when a declared `has_more` is false. Offsets and page numbers are 32-bit integers. (3) A next URL in the body (tier 5) is a string property named `next_url`, `next_uri`, `nextlink` or `next_link`, optional or nullable, on an operation with no cursor parameter; the URL is followed only within the origin of the client, as a `Link` list is. A property that only has `format: uri` is not enough to page an operation, because response models carry such fields for other reasons (the petstore `getNativeValues` response shows it), so the name is required; an override names the property explicitly. (4) An operation that matches more than one style is ambiguous and keeps only its plain method. (5) The override option accepts the styles `token`, `link`, `id`, `offset`, `page` and `body`, and an optional `hasMoreProperty` key. The detector and the wire behaviour are the same in every language; each language's paginator reads the same fields.

**Consequences.** The catalogue ids pagination004, 005, 006 and 029 are covered by one test per language on the petstore operations `listPetOffsets`, `listPetPageNumbers`, `listPetsAfter` and `listPetNextUrl`, with the fake transport. The design page section 4.2 is the source of the detection rules. D128 stands for tier 1 and tier 3 and is superseded for tiers 2, 4 and 5 only.


## D130: A date is a calendar date type in Go

**Decision.** In Go a `format: date` value is `civil.Date` from `cloud.google.com/go/civil`, in every position: a path, query, header or cookie parameter, a form field, an option, a model field and an array of dates. Its text form is `YYYY-MM-DD` both ways. Decoding refuses a value that is not a real calendar date, such as `2024-02-30`, with the SDK's `SerializationError`, and a required date path parameter that is left at its zero value is refused as a missing parameter before anything is sent. `civil` has no clock and no location, so a date never shifts with the time zone of the machine that sends it.

**Consequences.** Every date parameter, option and field of the Go SDK changes its type from `string` to `civil.Date`, which is a breaking change for Go callers and nothing else. The package is part of `cloud.google.com/go`, whose only dependency for this use is the standard library, so the SDK adds one module to its requirements and no transitive code. `format: time` stays a plain string, because Go's standard library has no time-of-day type that the SDK must not reimplement. This is the owner's choice of #126 over an SDK-owned date type.

## D131: The Ruby client keeps connections alive

**Decision.** The Ruby client sends every call through Faraday with the `faraday-net_http_persistent` adapter, so connections to a host are pooled and reused instead of opened per call, and `close` on the client shuts the pool.

**Consequences.** The gem gains one runtime dependency. Every other SDK already reuses connections through its HTTP library, so this brings Ruby in line rather than adding a difference.

## D132: Swift and Elixir keep escaping reserved names

**Decision.** The Swift and Elixir SDKs escape every name that is a reserved word in the language, including property names where the language would accept the bare word. This is intentional and settled by the owner (#128).

**Consequences.** Some Swift and Elixir property names carry an escape that is not strictly required. This is not a defect: do not raise it in reviews or audits, and do not open an issue for it.

## D133: A referenced enum starts at the default its component declares

**Decision.** A property that is a `$ref` to an enum starts at a typed enum member when it is absent: the `default` written next to the `$ref` if there is one, otherwise the `default` the enum component declares itself. The default beside the `$ref` wins. This completes D60 for the component case, which Java, Kotlin, Python and PHP had left at null.

**Consequences.** A model built without the property, or decoded from a body that leaves it out, holds that member in all twelve SDKs. A `$ref` to a schema that is not an enum takes no default from the component.

## D134: A document without servers defaults to `http://localhost`

**Decision.** OpenAPI says a document with no `servers` has the single server `/`, relative to the location of the document. The parser adds that server, and each SDK exposes it, but a generated SDK is not served from the document's location and cannot resolve a relative base, so the default base URL of every SDK for such a document is `http://localhost`, and the caller sets the real one.

**Consequences.** A server-less document still generates a working SDK, and a call goes nowhere unexpected until the caller configures the base URL. A document without `paths` generates its models and no operations.

## D135: A decimal is an exact decimal type in all twelve SDKs

**Decision.** A `format: decimal` value, whether the schema is a `type: number` or a `type: string`, is an exact decimal type in every SDK: Java and Kotlin `BigDecimal`, C# `decimal`, Python `Decimal`, Ruby `BigDecimal` (the `bigdecimal` gem), Elixir `Decimal`, Swift `Foundation.Decimal`, Go `shopspring/decimal`, Rust `rust_decimal`, Node decimal.js, Dart the `decimal` package and PHP `brick/math`. The digits are decoded from the JSON text without passing through a float and are encoded back exactly, as a bare JSON number in plain notation for a `type: number` and as a JSON string for a `type: string`. Node reads the source text through the `JSON.parse` reviver, and Dart and PHP, whose JSON decoders return a float, read it with a small number-preserving reader of their own (#157, owner decision, following D145 and D146).

**Consequences.** Go, Rust, Dart, PHP and Elixir change the public type of a decimal field and parameter from a float to the decimal type, and Node's `Decimal` changes from a branded string to the decimal.js class; these are breaking changes for those SDKs. A value the decimal type cannot hold fails the decode with the `SerializationError` instead of being rounded (C# and Rust about 28 digits, Swift 38). Ruby and Dart keep no trailing zero, so `12.50` is written back as `12.5`. A bare `type: number` with no format is unchanged (D83).

## D136: Rust operations return a typed error enum

**Decision.** Every Rust operation, its `_with_http_info` variant, its `_stream` method and the pages of its paginator return `Result<T, <crate>::Error>`. `Error` is a `#[non_exhaustive]` enum with one variant per error kind the other eleven SDKs raise: a variant for each named HTTP status (`NotFound`, `TooManyRequests` and so on), `Client` and `Server` for any other 4xx and 5xx, `Api` for any other status, `Network`, `NetworkTimeout` and `Stream` for a failure with no response, `Serialization`, `Pagination`, `Configuration` and the three OAuth2 errors, one variant per error schema the API declares, and `Other(Box<dyn std::error::Error + Send + Sync>)` for anything else, such as an error a custom transport returns. It implements `std::error::Error` and `Display`, so `?` works into a boxed error or any error type with a `From`, and `api_error()` returns the `ApiError` of any HTTP failure. This matches the AWS SDK for Rust, progenitor, async-openai, octocrab and async-stripe (#113, owner decision).

**Consequences.** This is a breaking change for the Rust SDK: code that downcast the boxed error now matches the variant instead, and the `ErrorExt` helpers and the source-chain walk that the generated `SKILLS.md` used to show are gone. Each variant boxes its error so that a `Result` stays small. The items of a byte, JSON Lines or event stream still fail with a boxed error, because they are read after the operation has returned; `Error::from` sorts one into its variant.

## D137: The timeout is one deadline for the whole call, 60 seconds by default

**Decision.** The `timeout` on each operation's existing per-call options object and the `timeout` of the transport options are one end-to-end deadline that covers connecting, TLS, every redirect hop, the retries and the whole body read of a buffered call; the per-call value replaces the transport one for that call. Python and Ruby used to apply the budget to each socket read, so a server that trickled the body could hold a call far past it: Python now resets the socket timeout to what remains of the budget before every read of the body, and Ruby bounds each hop with one deadline on top of the socket timeouts. The default goes from 10 to 60 seconds, so an ordinary upload or download no longer needs a second client (#116, owner decision).

**Consequences.** A call that used to fail after 10 seconds now waits up to 60; set the transport `timeout` to keep the old budget. No method gained a parameter. Streamed calls keep D121: their timeout stops at the response headers and the idle timeout bounds the body.

## D138: A maximum response size on the default HTTP client

**Decision.** The transport options of the default HTTP client take `maxResponseBytes` (`max_response_bytes` in Python, Ruby, Rust and Elixir, `MaxResponseBytes` in C# and Go). It is off by default. When it is set, the default client counts every buffered response body it reads, a success or an error body, both on the wire and after decompression, and stops reading and decoding as soon as the count passes the limit, so neither a large body nor a decompression bomb is read into memory. The call then fails with `ResponseTooLargeError` (`ResponseTooLargeException` where the SDK's errors end in Exception), an `ApiError` that carries the response's status and headers and the limit, and is never retried. The option belongs to the transport, not to the API client or to an operation, because it says how bytes travel, like the timeout and the proxy (#112, owner decision).

**Consequences.** Nothing changes until a caller sets the option. Streamed responses are read by the caller and are not counted, and a custom `ApiClient` is untouched. PHP and Elixir decode zstd, and PHP Brotli, a few bytes at a time, and Elixir counts a Brotli body's output each time the decoder hands it over, at most one Brotli window (#186); Node and Swift count the decoded bytes, because `fetch` and `URLSession` decompress before the SDK sees the body, and check the wire size through `Content-Length`.

## D139: Object-valued query and header parameters follow their style

**Decision.** A query or header parameter whose value is an object, a generated model or a map, is written by its wire names as the OpenAPI style rules say, in all twelve SDKs: `form` with `explode: true` sends one `key=value` query entry per property (`breed=lab&min_age=3`), `form` with `explode: false` sends one entry under the parameter's name with keys and values joined by commas (`criteriaCsv=breed,lab,min_age,3`), and `simple`, the header style, sends `breed,lab,min_age,3`. A model's properties keep their declaration order and an unset property is left out; a map's entries are written in the map's own order (sorted where the language's map has no order) and a `null` entry is left out. A property that is itself an object has no form in these styles and fails with the SDK's `SerializationError` before anything is sent. The wire forms are the ones the OpenAPI specification defines, so nothing had to be chosen (#109).

**Consequences.** A model passed as a query or header parameter was already expanded in every SDK (D47); C# and PHP now expand a dictionary, a `\Ds\Map` or an associative array the same way, where they used to write it as one opaque value. `deepObject` and `content` parameters are unchanged.

## D140: The OpenID Connect authenticator sends a nonce and checks the id_token claims

**Decision.** Every authorization URL the OpenID Connect authenticator builds carries a fresh `nonce`, in all twelve SDKs. On the code exchange the authenticator reads the `id_token` of the token response and checks its claims before it keeps the new session: the `nonce` must be the one of the authorization URL, `iss` must equal the `issuer` of the discovery document, `aud` must contain the client id, and `exp` must not have passed, allowing 60 seconds of clock skew. A token that fails a check, or that cannot be decoded, fails the exchange with the SDK's OAuth2 token error (`OAuth2TokenError`, or `OAuth2TokenException` where errors end in Exception), and the previous session is kept. The payload is decoded with base64url and JSON only; no JWT library is added (#110, owner decision).

**Consequences.** The signature of the `id_token` is not verified. This is a known limitation: the claims are checked, but a token forged by someone who can answer in place of the token endpoint would not be detected. Signature checking can be added later without changing the public API, because the discovery document already names the provider's keys in `jwks_uri`. A token response without an `id_token` is not checked, and the nonce is not checked when the exchange follows no authorization URL built by the same authenticator. The plain OAuth2 authorization-code authenticator sends no nonce, as before.

## D141: One call hook around every operation, with OpenTelemetry as an optional adapter

**Decision.** Every SDK has one small call hook, set on the configuration (and on the client builder) and unset by default, so a client without one behaves exactly as before. It is called once per operation call with the operation id exactly as the specification writes it, the upper-case method, the URL template, the URL without its query string and fragment, and the server address. It runs after the headers are final (defaults, authentication and trace context included), so it can add, replace or read any of them, and the headers it sets are on every send of the call. After the call its observer gets the status, the lower-cased response headers and the very error the caller receives, or status 0 and no headers when no response arrived. It runs once per call, not once per attempt: a call that the transport retries, or replays after a 401, starts and finishes the hook once. An error from the start of the hook reaches the caller and nothing is sent; an error from its observer is swallowed. Hooks combine with a chain that starts them in order and finishes them in reverse. The SDK core takes no OpenTelemetry dependency. Java, Kotlin, C#, PHP, Python, Node, Go and Rust ship an optional OpenTelemetry adapter built on the OpenTelemetry API package (C# on the base class library's `ActivitySource` and `Meter`), and Ruby, Elixir, Dart and Swift, whose OpenTelemetry metrics API is not stable or cannot be an optional dependency, get the hook and a README recipe that is tested like code. The adapter and the recipe record the same span (named with the operation id, kind client), the request count `http.client.request.count` and the duration histogram `http.client.request.duration` in seconds, with `http.request.method`, `url.template`, `server.address`, `http.response.status_code` and `error.type` (#158 and #108, owner decision).

**Consequences.** Nothing changes for a caller that sets no hook. The hook runs above the transport, so it also fires with a caller-supplied HTTP client, and it sees the operation name that a transport wrapper cannot. A cancelled call reaches `finish` with the cancellation error in every SDK (D202). The documented recipe of wrapping the transport stays available for a custom transport.

## D142: Specification warnings, lenient by default with an optional strict flag

**Decision.** Every run has a warning pass in the shared normaliser. It logs each `$ref` that does not resolve inside the document (a dangling reference, or a reference that is not a local JSON pointer) and each construct the generators ignore (callbacks, webhooks, Link Objects, the `xml` object, and the JSON Schema keywords the generators read and ignore, such as `not`, `if`/`then`/`else` and `patternProperties`), with the JSON pointer of the place where it was found. The default stays lenient: the run logs the warnings and carries on, because accepting an imperfect specification is a deliberate strength. Setting the system property `strictSpec` to `true` fails the run on any warning, after all of them have been logged. The generator does not stop on the first problem the way ogen does, and it leaves the messages of swagger-parser as they are (#139, owner decision).

**Consequences.** A specification that generated before still generates, with the same output, unless `strictSpec` is set. In strict mode a specification that uses an ignored keyword or construct, or holds a dangling reference, fails instead of generating a client that silently leaves it out.

## D143: The Go SDK decodes each model in one pass with JSON v2

Superseded by D214: the Go SDK decodes with the standard `encoding/json` again.

**Decision.** The Go SDK reads JSON with the JSON v2 API instead of `encoding/json`. Each model implements `UnmarshalJSONFrom` on a streaming `jsontext.Decoder` and reads its object once: every key is matched exactly against the declared wire names, so a key that differs only in letter case is an undeclared key, and each value is checked (absolute URI, IP address text, canonical UUID, decimal shape) and decoded as it is read. Required keys, nulls, defaults, undeclared keys (kept, skipped or refused, as the schema says), enums, decimals, durations and dates behave exactly as before. The module is `github.com/go-json-experiment/json`, pinned to its last commit that supports Go 1.25. The standard library's `encoding/json/v2` cannot be used yet: Go 1.25 and 1.26 ship it only behind `GOEXPERIMENT=jsonv2`, and it becomes stable in Go 1.27, above the SDK's floor. The tagged releases of the module (v1.27.x), which mirror the standard library package, need Go 1.26. When the floor reaches Go 1.27 the import moves to `encoding/json/v2` with no other change, because the module is a mirror of it (#107, owner decision).

**Consequences.** The map-based passes over every model are gone: the separate checks for URIs, addresses, UUIDs and decimals, the filter that removed mis-cased keys and encoded the object again, the scan of byte fields, the rewrite of duration strings and the second parse that found required and undeclared keys. A `format: byte` value is checked by JSON v2 itself, which refuses base64 that is not padded standard RFC 4648 text, as the SDK did. Writing JSON is unchanged and stays on `encoding/json`, so the bytes on the wire are identical. A union still reads its value twice, once for the discriminator and once for the variant, and a union without a discriminator tries each variant in turn, because the variant is not known until the whole value has been read.

## D144: Every model has structural value equality

**Decision.** Two models with the same contents compare as equal in all twelve SDKs, each in its language's idiom: `equals` in Java and Kotlin, `Equals` and `==` on a C# record, `==` in Python (pydantic), Ruby (`Dry::Struct`), Dart, Swift (`Equatable`), Rust (`PartialEq`) and Elixir (struct equality), `Equal(other *Model)` in Go, and an `equals()` method in Node and PHP, where `==` compares by identity or loosely. Equality covers every field, nested models, lists, sets, maps, byte arrays and additional properties included, and it never throws: comparing with `null` or a value of another type returns false. Wrappers of `oneOf` and `anyOf` follow the same rule (D24). No hash method is added for this: Go and Node have no use for one, and the languages that hash already provide it (#154).

**Consequences.** A Go or Node caller compares models with `Equal` or `equals()` instead of `reflect.DeepEqual` or a JSON round trip, and a PHP caller uses `equals()` instead of `==`. Every SDK carries the tests `equality001` and `equality002`, which fail without the method.

## D145: A duration is the language's own duration type

**Decision.** A `format: duration` value is the duration type of the language's standard library wherever the standard library has one, and the wire form stays the protobuf JSON string such as `3600s`, byte for byte the same in all twelve SDKs. Where the native type's own text form differs, the SDK encodes it itself. Go therefore uses the plain `time.Duration` in every model field, parameter, option and form field, in place of the SDK-owned `models.Duration`, and Swift uses the standard library `Duration` in place of `TimeInterval`. Java, Kotlin, C#, PHP, Python, Dart and Elixir already used their standard library type and are unchanged. Rust keeps `chrono::TimeDelta`, because `std::time::Duration` is unsigned and cannot hold a negative duration. Ruby and Node have no standard library duration type at their supported floors, so they keep the `iso8601` gem and `temporal-polyfill`, and the type table says so (#155, owner decision, following D130).

**Consequences.** Go callers pass and read a `time.Duration` directly; `models.Duration` is removed, and the protobuf codec moves to an internal package that the models and the serializer share, so `encoding/json` never writes a duration as nanoseconds. Swift's `Duration` keeps every nanosecond instead of rounding through a `Double`, and it raises the Swift package's platform minimums to macOS 13, iOS 16, tvOS 16 and watchOS 9. Both are breaking changes for callers of those two SDKs only.

## D146: Address, URI, email and hostname formats use the native type where one keeps the text

**Decision.** A `format: ipv4`, `ipv6` or `uri` value is the standard library type where the language has one, and a value that does not parse fails the decode with the SDK's serialization error, the same as a malformed date. Where the language has no such type the value stays a string, and that string is still read strictly, so the same text fails in all twelve SDKs. For addresses this is D95: C#, Python, Ruby, Go, Rust and Elixir use their address types, and Java, Kotlin, PHP, Node, Dart and Swift keep the text but refuse a leading zero, a prefix length, a zone id, brackets, whitespace or the wrong family. For a URI the native type must also keep the text byte for byte, because the wire contract writes a URI back exactly as read: Java, Kotlin and C# use `java.net.URI` and `System.Uri`; every other standard library type was checked against the shared URI corpus and rewrites it (Go's `url.URL`, Ruby's and Elixir's `URI`, Dart's `Uri` and Node's `URL` lowercase the scheme, drop a default port or re-encode characters), or does not exist at the supported floor (PHP before 8.5, Python, Rust), or behaves differently per platform (Swift's `URL`), so those SDKs keep a string checked as an absolute URI. `email` and `hostname` have no standard library type that keeps the text, so they are plain strings in all twelve and are never refused (#156, owner decision).

**Consequences.** Java, Kotlin, Node and Dart now refuse a malformed address on decode where they used to accept any text. A language moves to the native type when its floor reaches one that keeps the text: Java and Kotlin with `InetAddress.ofLiteral` from Java 22, PHP with `\Uri\Rfc3986\Uri` from PHP 8.5.

## D150: OpenAPI 3.2 documents load through a parser extension

**Decision.** A document that declares `openapi: 3.2.x` loads in all twelve generators. The bundled swagger-parser (2.1.38, and 2.1.49, the newest release) returns no document for a version that does not start with `3.0` or `3.1`, and swagger-models has no field for the 3.2 additions, so upgrading is not a way out. swagger-parser asks every registered `SwaggerParserExtension` once its own reader gives up, and the generator jar registers one, `OpenApi32ParserExtension`. It reads the document as written, maps the 3.2 constructs onto their 3.1 form (the following decisions), parses the result with the stock 3.1 reader and puts `3.2.x` back as the version. A 3.0 or 3.1 document never reaches it. A 3.2 field the extension does not map is reported by the 3.1 reader as unexpected and ignored, as for any unknown field. Forking swagger-models was rejected: it is a second copy of about 150 classes to keep in step (#50).

**Consequences.** The petstore fixture stays a 3.1 document because the mock server reads it. The 3.2 constructs live in a second fixture, `src/spec/resources/specs/oas32/openapi.yaml`, which no mock server serves and which has no goldens: a unit test generates all twelve SDKs from it and checks that each construct reaches the output. When swagger-parser reads 3.2 itself, the extension is deleted.

## D151: `$self` is the base URI of the document

**Decision.** A 3.2 document's `$self` sets the base URI that its relative references resolve against. A relative `$self` is first resolved against the location the document was read from, as the specification says; an absolute one is used as written. A reference whose target is the document itself (its `$self` URI with a fragment) becomes a local reference, so it is not fetched a second time. Without `$self` the location the document was read from stays the base (#51).

**Consequences.** A document that moves its base with `$self` resolves its external references from the declared place. An external reference is inlined by swagger-parser's 3.1 reader, exactly as in a 3.1 document.

## D152: A JSON Schema dialect other than the OpenAPI one is read as the OpenAPI dialect, with a warning

**Decision.** The schemas are read in the OpenAPI dialect, which extends JSON Schema 2020-12. `jsonSchemaDialect` and a schema's `$schema` are accepted silently when they name the OpenAPI 3.1 or 3.2 dialect (`https://spec.openapis.org/oas/3.1/dialect/...`, `https://spec.openapis.org/oas/3.2/dialect/...`) or JSON Schema 2020-12 (`https://json-schema.org/draft/2020-12/schema`). Any other dialect, such as draft-07, is reported by the specification warning pass (D142) with its JSON pointer, and its schemas are still read as the OpenAPI dialect; with `strictSpec` set the run fails instead. Rewriting older dialects keyword by keyword was declined: the keywords whose meaning changed between drafts (`items` as an array, `dependencies`, `$recursiveRef`) are the ones the generators do not use (#52).

**Consequences.** Nothing changes for a document in the OpenAPI dialect. A document in another dialect generates as before and now says so.

## D153: A named server is found by its name

**Decision.** An OpenAPI 3.2 Server Object's `name` is kept on the generated server configuration in all twelve SDKs, and the list of servers can be searched by it: java and kotlin `Servers.byName`, csharp `Servers.ByName`, php `Servers::byName`, python `servers.by_name`, ruby `Servers.by_name`, node `Servers.byName`, dart `serverByName`, go `ServerByName`, rust `servers::by_name`, swift `Servers.byName` and elixir `Servers.by_name/1`. A name that no server has fails with the error each SDK already raises for a server variable outside its enum, or its argument error where that one is specific to variables: `IllegalArgumentException`, `ArgumentException`, `\InvalidArgumentException`, `ValueError`, `ArgumentError`, `TypeError`, go's sentinel `ErrUnknownServer`, rust's `ConfigurationError::InvalidArgument` and swift's `ConfigurationError.invalidArgument`, with the message `Unknown server name '<name>'. Known names: [<a>, <b>]`. A server without a name has no name: null where the language has it, the empty string in dart, go, rust and swift, which use the empty string for an absent description too. The index constants stay, so nothing existing changes; the name is additive (a new accessor, a new optional constructor argument, `NewNamedServerConfiguration` in go and `with_name` in rust, whose constructors take no optional arguments). Only the document's top-level servers are searched; a path-level or operation-level server is chosen through its operation, as before (#55).

**Consequences.** A 3.0 or 3.1 document has no server names, so every lookup fails and lists no names. Rust and swift reuse their argument error instead of adding a variant, because a new variant would break an exhaustive match in callers' code.

## D154: A reusable Media Type Object is inlined where it is referenced

**Decision.** A `$ref` to `#/components/mediaTypes/<name>` in a request body, a response, a parameter or a header is replaced by a copy of the Media Type Object it names (following a chain of such references), and `components.mediaTypes` is then removed. The operation generates exactly what the inline object generates (#57).

**Consequences.** A reference to a media type that does not exist is left in place and the 3.1 reader reports it.

## D155: A path item's summary and description document its operations

**Decision.** A Path Item Object's `summary` and `description` are the summary and description of each operation under it that has none of its own; an operation's own text wins. A path item that is a `$ref` (to `components.pathItems` or another path) is inlined first, with the referencing item's own fields winning over the target's, so its text reaches the operations the same way. No template changes: every SDK already prints the operation summary and description in its generated documentation (#58).

**Consequences.** Text written once on a path is shown on every operation under it. The path item's text is not shown in addition to an operation's own text.

## D156: Text written beside a reference overrides the referenced text

**Decision.** The `description` (and, for an example, the `summary`) written next to a `$ref` overrides the text of the component it points to, for that use only, as the Reference Object of OpenAPI 3.1 and 3.2 says. It applies to the parameters of a path item and an operation, request bodies, responses, response headers and media-type examples: the generator replaces such a reference with a copy of its target that carries the overriding text, so the generated documentation of that operation shows it, and every other use of the component keeps the component's own text. A reference without sibling text, or one that does not resolve inside the document, is left as it is. A path item reference already lets the referencing item's fields win (D155). A schema `$ref` is a JSON Schema keyword, not a Reference Object, and is not changed (#81).

**Consequences.** The text is documentation only; no request or response changes.

## D157: Nested tags document an API group and do not regroup it

**Decision.** An OpenAPI 3.2 Tag Object's `summary`, `parent` and `kind` reach the templates as `tagSummary`, `tagParent` and `tagKind` of the API group the tag names. Every SDK prints the summary in the API group's documentation before the description, and for a tag with a parent the sentence "It belongs to the <parent> API group." after it, in the same words in all twelve. The API groups themselves stay one flat class or module per tag: the specification gives `parent` and `kind` no meaning for code (`kind` is free text and `nav` only a convention), and nesting the groups would change the public names of existing SDKs. No template reads `tagKind` today (#80).

**Consequences.** A 3.2 document's tag hierarchy is visible in the generated documentation, and a later navigation feature (a README index grouped by parent where `kind` is `nav`) can use the values without a generator change.

## D158: An Example Object's `dataValue` and `serializedValue` become its value

**Decision.** In a 3.2 document an Example Object's `dataValue` becomes its `value`, which is what the generator reads, so a parameter example written with `dataValue` is printed in the generated operation documentation exactly like one written with `value`. Without a `dataValue`, a `serializedValue` under a JSON media type is parsed into the value (and kept as a string when it is not valid JSON); a `serializedValue` of a parameter, a header or a non-JSON media type is not turned into a value, because it is the serialised form and not the data. An explicit `value` always wins (#79).

**Consequences.** A 3.2 example shows the same data in the generated documentation as its 3.1 spelling with `value`.

## D159: A QUERY operation is generated like any other operation

**Decision.** An operation declared under a 3.2 path item's `query` field is generated in all twelve SDKs as an ordinary operation sent with the method `QUERY`, with its request body, parameters, responses and documentation. The parsed model has a field for the eight methods of OpenAPI 3.1 only, so the 3.2 loader (D150) moves the operation into a path item of its own, keyed by the path and the method, which carries a copy of the path item's summary, description, servers and parameters; the shared generator reads the method from the operation and the path from the key, so nothing of the internal key reaches an SDK. Every transport already sends a custom method with its body, and QUERY is safe and idempotent in all twelve (RFC 10008): a connection that drops before a response is retried for QUERY as for GET (go was missing QUERY in its idempotent set and now has it). The normaliser's method filter matches the operation as `query` (#60).

**Consequences.** The petstore stays a 3.1 document, so the operation is generated from the 3.2 fixture by the 3.2 unit test; the transport behaviour is covered by the existing tests `misc041` (a custom method keeps its body) and `misc161` (QUERY is retried after a dropped connection) in all twelve.

## D160: A custom method in `additionalOperations` is generated with its name

**Decision.** Each entry of a 3.2 path item's `additionalOperations` is generated in all twelve SDKs as an operation sent with exactly the method name written as its key, through the same mechanism as QUERY (D159). The name must be upper-case letters, digits and underscores starting with a letter, such as `LINK` or `PURGE`: Ruby and Elixir write the method as a bare symbol or atom, and Faraday, Elixir's transport and the Fetch standard upper-case or normalise what they are given, so a method outside that set could not be sent byte for byte in every language. A key outside it (`purge`, `M-SEARCH`), and a key that names a method the path item has a field for (`POST`, `QUERY`, in any case, which the specification forbids), is left out and reported by the specification warning pass (D142) with its JSON pointer; with `strictSpec` set the run fails instead (#61).

**Consequences.** A spec with a lower-case or hyphenated custom method generates every other operation and tells the user which one was dropped and why.

## D161: A querystring parameter with form content is an exploded form query parameter

**Decision.** A 3.2 parameter `in: querystring` whose `content` is `application/x-www-form-urlencoded` is generated in all twelve SDKs as one argument of the content's schema (a model or a map), and its value is written as the whole query string: each property becomes a `name=value` pair in declaration order, form-encoded, nulls left out, a nested object refused with the serialization error. That is byte for byte the exploded form style of an object query parameter (D139), so the 3.2 loader rewrites the parameter into exactly that (`in: query`, `style: form`, `explode: true`, the content's schema as its `schema`) and every SDK reuses the encoder it already has and tests (`serializationparam036`, `operations067`). A querystring parameter with any other media type (JSON, `application/jsonpath`, plain text) is left out, together with every reference to it, and reported by the specification warning pass (D142); the specification gives such a value no encoding of its own beyond "percent-encode the serialised text", and each SDK would need a second, untested query writer for it. An operation that declares a querystring parameter beside a query parameter, at the operation or the path-item level, or two querystring parameters, is reported as well, since the specification forbids both; the parameters are all kept and sent. The plan in `docs/design/openapi-31-32.md` (C17) proposed writing any content after `?` and failing generation on mixing; the narrower rule keeps every SDK on an encoder it already tests and follows the lenient warning pass of D142 (#63).

**Consequences.** A form-content querystring parameter needs no template change. Supporting another media type later is additive: a new argument kind with its own encoder.

## D162: Path templates and server URLs are checked against the 3.2 grammar

**Decision.** The specification warning pass (D142) checks every path and every server URL (top level, path item and operation) against the grammars that OpenAPI 3.2 states, for documents of every version. A path must start with `/`, have no empty segment, write its literals in RFC 3986 path characters or percent-encoded octets, and close every `{name}` without nesting or repeating it; each operation must declare a path parameter, on itself or its path item, for every name in its path. A server URL must not contain a space, a control character, `"`, `<`, `>`, `\`, `^`, `` ` `` or `|`, may use `%` only for a percent-encoded octet, closes every `{name}` without nesting or repeating it, and declares each name in `variables`; a variable's `enum` is not empty and holds its `default`. Each problem is a warning with its JSON pointer and the reason; with `strictSpec` set the run fails instead. The generator still generates a lenient document as before, so nothing that generated today stops generating (#94).

**Consequences.** A typo such as `/items/{id` or a server variable missing from `variables` is reported where it is written, instead of surfacing as a broken URL in twelve SDKs.

## D163: A `style: cookie` parameter is written as RFC 6265 pairs

**Decision.** A 3.2 cookie parameter declared `style: cookie` is written in all twelve SDKs by one serializer function, `cookiePairs` in each language's spelling (`cookie_pairs`, `CookiePairs`): a scalar as `name=value`; an array as `name=a,b` or, exploded (the default), `name=a; name=b`; an object or map, in declaration order with nulls left out, as `name=k1,v1,k2,v2` or, exploded, `k1=v1; k2=v2`. Nothing is percent-encoded, as the specification says: a value that needs escaping is passed in escaped form, so `a%2Cb` is sent as written. Every item, key and value must be RFC 6265 cookie-octets, and any other character (a space, a semicolon, a comma inside an item, a quote, a control or non-ASCII character) is refused before anything is sent, with the error and message each SDK already raises for an operation cookie value outside that set; the comma and the `; ` the function adds itself are the structure the specification defines. The parser's style enum has no `cookie`, so the 3.2 loader carries it (`x-oas32-style`) and the shared generator marks the parameter. A cookie parameter without `style: cookie` keeps today's `form` behaviour (#65).

**Consequences.** The petstore stays 3.1 and cannot declare the style, so the operation hook is rendered from the 3.2 fixture by the 3.2 unit test, and the function is tested in all twelve (`serializationparam501`, `serializationparam502`).

## D164: `allowReserved` applies to a path parameter and to a form field

**Decision.** In a 3.2 document a path parameter with `allowReserved: true` keeps `/` and the other reserved characters RFC 3986 allows in a path (`: @ ! $ & ' ( ) * + , ; =`) literal, and still percent-encodes `?`, `#`, `[`, `]`, `%` and everything outside the unreserved set, so the value can never end the path or start a query or a fragment. Each SDK applies its normal path encoding and then `allowReservedInPath` (in each language's spelling), which turns exactly those octets back into their characters; a `%2F` the caller wrote was encoded to `%252F` and stays so. OpenAPI 3.0 and 3.1 restrict `allowReserved` to query parameters, so a 3.0 or 3.1 document's path parameter is encoded as before. A field of an `application/x-www-form-urlencoded` body whose Encoding Object sets `allowReserved: true` (any version) is encoded with the query rule of D49: the query-legal reserved characters stay literal, `#`, `[` and `]` are encoded, and a space is `%20`; the key and every other field are encoded as before. In a multipart body the flag has no effect, as the specification says (#66).

**Consequences.** The petstore's form operation `setPetPreferences` gained the optional field `route` with that encoding (`serializationwire501` in all twelve); the path rule is tested on the serializer (`serializationparam503`) and rendered from the 3.2 fixture.

## D165: A form field's Encoding Object `style` and `explode` are applied

**Decision.** A field of an `application/x-www-form-urlencoded` body whose Encoding Object declares `explode`, or a `style` other than `form`, is written in all twelve SDKs with the styling a query parameter of that style and explode uses (`form`, `spaceDelimited`, `pipeDelimited`), and the result is then encoded with the form rules: a joined value is one field (`aliases=a+b%7Cc` for `pipeDelimited`), an exploded list repeats the key. `allowReserved` still applies as in D164. A field without such an encoding keeps the canonical form encoding. `deepObject` is not applied (the field keeps the default form style), and a body that also declares a multipart media type keeps its plain values, because the same field map feeds the multipart encoder. The parser fills a missing `style` with `form`, so a lone `style: form` is the default and changes nothing (#75).

**Consequences.** The petstore form operation `setPetPreferences` gained the field `aliases` with `style: pipeDelimited` (`serializationwire502` in all twelve).

## D166: A multipart part carries its declared Content-Type and fixed part headers

**Decision.** A part of a `multipart/*` body whose Encoding Object declares one concrete `contentType` (not a list, no wildcard) is sent with that Content-Type in all twelve SDKs, replacing the type the SDK would choose (a text part, which has none, gets it; a file part's detected type is replaced). Each part header the Encoding Object declares is sent after the Content-Type, in declaration order, when the document fixes its value: the schema's `default`, its `const` or a single `enum` value. A header without such a value is not sent, since a call has no argument for it; `Content-Type` and `Content-Disposition` in `headers` are ignored, as the specification says; a name that is not a token, or a value with a control character, a quote, a backslash, `$`, `#`, a backtick or a brace, is not sent (the value is written into each SDK as a string literal). A list part applies the encoding to each item. The generator wraps such a value in each language's encoded-part wrapper, beside the D164 allow-reserved wrapper, and every other consumer of the field map sees through it. Caller-supplied part header values would need a new argument per part header in every SDK and are left for a later, additive change (#74).

**Consequences.** The petstore `attachPetFiles` (multipart/mixed) declares a `text/markdown` caption with the header `X-Caption-Format: commonmark` (`serializationwire503` in all twelve). Java, Kotlin, PHP, Ruby and Elixir sent a `multipart/mixed` body as JSON before; every `multipart/*` subtype now goes through the multipart encoder.

## D167: The caller picks the response media type with the per-call Accept header

**Decision.** An operation whose success response declares several media types sends them all in `Accept`, in declaration order, as before. To ask for one of them, the caller passes `Accept` in the per-call headers every operation already takes (D21: a caller header replaces the SDK's header of the same name, compared without case), and exactly that value is sent. No separate response-type argument is added: the per-call header already does the job in all twelve SDKs, and a second selector would be a new argument on every such operation with nothing to add. The response is decoded by the operation's declared return type, as before; the SDK does not check the value against the declared types, since `Accept` is the caller's to send (#73).

**Consequences.** Java merged per-call headers case-sensitively, so a lower-case `accept` was sent beside the SDK's own; it now replaces it like the other eleven. Test `operations501` in all twelve (`getPetPhoto`).

## D168: Declared response headers are read through a typed headers type

**Decision.** Every operation whose 2xx responses declare headers gets one more public type, `<Operation>ResponseHeaders`, beside its Options type, with one optional, read-only field per declared header (Content-Type left out; the first declaration of a name wins across statuses) and a constructor from the raw response headers the result already exposes (`from`, `from_headers` or `New<Operation>ResponseHeadersFrom`, in each language's idiom). A header is found by name without regard to case; an absent header leaves its field empty. A field is typed by its schema: integer, 64-bit integer, number, boolean, `format: date-time` (the SDK's date-time type, read as a date-time property is read: RFC 3339 with an offset) or string, or an array of one of them, written comma-separated and trimmed; any other schema (a date, a UUID, an object) is read as a string, and its field is typed as the language's string. A value that does not parse raises the SDK's serialization error with `Response header '<name>' is not a valid <kind>: '<value>'`. The return types of the operations are unchanged, so the type is additive: a caller reads `result.headers()` (or its spelling) through it when it wants typed values (#77).

**Consequences.** The petstore `getMemo` response declares `X-Revision`, `X-Labels`, `X-Archived` and the date-time `X-Expires-At` (`headers501`, `headers502`, `headers800`, `headers801` in all twelve). The README section on raw responses names the type. The description of a header reached through `$ref` is not carried to the field's documentation yet.

## D04a: A security scheme never takes the name of the SDK's own authenticator

**Decision.** The authenticator generated for a security scheme is named after the scheme (`<Scheme>Authenticator`, with the OAuth2 flow before `Authenticator`). When that name would be one of the SDK's own authenticator types, compared without case or separators so file names cannot collide either, `Scheme` is added to the scheme part: a scheme called `api_key` gets `ApiKeySchemeAuthenticator` beside the SDK's `ApiKeyAuthenticator`, and one called `basic` gets `BasicSchemeAuthenticator`. The same rule holds in all twelve SDKs.

**Consequences.** The official Swagger Petstore 3 document, whose header key scheme is called `api_key`, generates in every language; before, Rust declared one module twice, PHP refused a duplicate class and Java overwrote the built-in class. The petstore fixture declares an `api_key` scheme so every golden builds this case.

## D169: Parameter, body, response and header examples are documented

**Decision.** Every SDK documents, on the operation, the examples of its request body and of each 2xx response (the first media type of each: its `examples`, or else its single `example`) as `<Request body | Response NNN> example: <summary>`, the example's description and its value; a parameter's single `example` is documented like a named one; an example kept elsewhere (`externalValue`) is shown by its URL; a declared response header's example is documented on its field of the D168 headers type. node, dart and rust now document a parameter's examples on the Options field as the other nine do. The lines sit with the operation's other trailing documentation (before the tags in javadoc, KDoc, JSDoc and PHPDoc, where prose after a tag joins it); the `WithHttpInfo` variants that carry no parameter documentation carry none of it either. Values are written as compact JSON through each language's existing doc-comment escaping (#64).

**Consequences.** Documentation only; nothing on the wire changes. The petstore memo operations and the 3.2 fixture carry the examples, and `OpenApi32ParserExtensionTest` checks all twelve render them; `GlobalFeature.Examples` stays unclaimed because the generator still does not build example requests.

## D170: Listed vendor extensions are documented on the operation

**Decision.** The generator option `exposedExtensions` (comma-separated names, each starting with `x-`, default none) names the operation-level vendor extensions an SDK documents: each one present on an operation is written into its documentation as `Extension <name>: <value>` (a plain value, or compact JSON). Nothing is exposed by default, since an extension is often internal to the API's authors, and nothing reaches the runtime: a call hook that needs such a value can be given it by the application. Extensions on other objects (schemas, parameters, tags) are not exposed (#93).

**Consequences.** The golden generation lists `x-audience`, which the petstore `getMemo` carries; `OpenApi32ParserExtensionTest` checks all twelve render it from the 3.2 fixture.

## D171: A security scheme that references another is a copy of it

**Decision.** A security scheme in `components.securitySchemes` that is a `$ref` to another scheme there is replaced, before generation, by a copy of the scheme it names, following a chain and keeping a `description` written beside the reference; a reference that loops or names no scheme is left as it is. The parser keeps such an entry with no type, and every one of the twelve generators failed on it (#67, row `sec.ref`).

**Consequences.** The referencing name gets its own authenticator, exactly like a scheme written out in full. The other unverified rows of the 3.2 inventory are recorded in `docs/design/openapi-31-32.md` (section 3.4); the security scheme description is still not rendered.

## D172: Positional multipart parts (`prefixEncoding`, `itemEncoding`) are deferred

**Decision.** The 3.2 `prefixEncoding` and `itemEncoding` describe the parts of a multipart body whose schema is an array: unnamed parts in order, each with its own encoding. The SDKs build multipart bodies only from an object schema (one named part per property), so supporting them needs a new request body kind (an ordered list of unnamed parts, with per-position encoding) in all twelve transports, a new public argument shape, and a fixture that only a 3.2 document can hold, while the petstore must stay 3.1 for the mock server. The per-part machinery it would use (a part's Content-Type and headers) exists since D166. The work is left open in #69 rather than built half-way (#69).

**Consequences.** A 3.2 document that declares them still loads; the keywords are reported by the 3.1 reader and ignored, and such a body is generated as it was before.

## D180: The public API guard is built from each documentation tool's own output

**Decision.** The guard asked for in #122 is three Java specs that run after each language's documentation spec, in the order the issue gives: a committed, normalised snapshot of each SDK's public signatures that fails on any difference and labels a removed or changed signature breaking and a new one additive; a reachability check that every public type is exported from the package entry point and nothing marked internal is; and a leak check that no public signature, field or exception names a type of a third-party library (the HTTP client, the JSON library, a logging framework). The signatures come from the machine-readable output the documentation tools already produce (TypeDoc JSON, the C# XML documentation file, Swift's symbol graph, PHP's phpDocumentor structure file, Python's `griffe` dump, Dart's `dartdoc` index, YARD's `.yardoc` registry, ExDoc's `docs_chunks` or BEAM chunks), and a small reader of its own only where a tool has none: a doclet for Java, a `go/types` program for Go, `rustdoc --output-format json` (nightly only) or a `syn` reader for Rust, and Dokka's or the Kotlin compiler's `-Xdump-declarations` for Kotlin. The snapshots live under `src/spec/resources/api-surface/<lang>.txt` and are rewritten with `-DupdateApiSurface=true`, the same way goldens are regenerated, so a change to a signature always reaches review as a diff.

**Consequences.** Built (#122): `AbstractApiSurfaceSpec` copies a reader from `src/spec/resources/api-surface/extractors/` into the language container and parses the signatures, public types, reachable types and internal-but-exported types it prints. The readers are javap (Java), the Kotlin Gradle plugin's ABI dump, a C# reflection program, `go/types` over the export data, the TypeScript checker from the package `exports`, Python `inspect`, PHP Reflection with the docblock types, Ruby reflection with the YARD registry, the Dart analyzer from the package barrel, rustdoc JSON, the Swift symbol graph and `Code.fetch_docs` for Elixir. The snapshots are committed per language and rewritten with `-DupdateApiSurface=true`. The first run found leaks that are by design (a caller-supplied HTTP client, OpenTelemetry, decimal, date and UUID types that the standard library lacks, model base classes such as pydantic `BaseModel` and `Dry::Struct`) and some that are defects to fix later: Node `ApiError.getTypedErrorBody` takes class-transformer's `ClassConstructor` and `DefaultApiClient.buildDispatcher` returns undici agents; Java's and Kotlin's `ObjectSerializer` expose Jackson and kotlinx.serialization helpers; Elixir `ObjectSerializer.parse_json` returns a `Jason.DecodeError`; Dart does not export `BaseApi`; Rust's `#[doc(hidden)]` paginator traits are public; Node does not export several base types. Each is listed with its reason in `<lang>.leaks.txt` or `<lang>.reach.txt`, so removing a line from those files is how a fix is proven.

## D181: Every SDK has a dependency audit and declares only what it uses

**Decision.** The audit tool is the one each ecosystem ships or recommends, run by a `make audit` target and named in the README section "Dependency audit": `npm audit --omit=dev` for Node, `dotnet list package --vulnerable --include-transitive` for C#, `composer audit` for PHP, `mix hex.audit` for Elixir, `cargo deny check` for Rust, `pip-audit --skip-editable` for Python, `bundle-audit check --update` for Ruby and `govulncheck` for Go (#105). A dependency the generated code or tests do not use is removed from the manifest, and a dependency a test imports directly is declared even when another one already pulls it in. The first sweep removed `jackson-databind-nullable` and `jakarta.annotation-api` (Java), `kotlinx-coroutines-test` (Kotlin), `@typescript-eslint/parser` and `@typescript-eslint/eslint-plugin` (Node, which `typescript-eslint` already provides), `types-requests` and `types-urllib3` (Python, which uses neither `requests` nor urllib3 1.x) and `minitest-hooks` (Ruby), and declared `docker` for the Python tests. New dependencies are pure libraries; the only native code is optional and probed at run time (Java and Kotlin `zstd-jni`, the Python, Ruby and Elixir brotli and zstd bindings, PHP's compression extensions), apart from Rust's `zstd` crate, which compiles the C library into the crate.

**Consequences.** Java, Kotlin, Dart and Swift have no audit target: their ecosystems have no audit tool that runs without an external scanner binary (OSV-Scanner) or a vulnerability database download, so they rely on Dependabot until a gate decision picks one. No spec runs `make audit` yet; running it in CI needs network access to each advisory database and is a CI decision, because the workflows are not edited from this repository. Replacing `zstd-jni` with a pure-Java decoder and Rust's `zstd` with `ruzstd` are open follow-ups.

## D182: The build, lint, test and docs logs carry no warning the templates can remove

**Decision.** A warning printed while an SDK is built, linted, tested or documented is fixed in the templates when the generated code or test causes it, and otherwise belongs to one of three allowed kinds: a use of a declaration the spec itself marks deprecated (Swift's `DeprecatedDeclaration` on `Tag`, `status` and `getPetById`, which Swift cannot silence per use), a message from a third-party tool or library (the JDK's `sun.misc.Unsafe` notice printed by Spotless and Guava, Node's `punycode` and `url.parse()` notices from dependencies, Gradle's notice about deprecated features used by the detekt and ktlint plugins, Dialyxir's note about `:ignore_warnings`, the PHP image's `pecl` and `shtool` lines), or the C# trim analysis of the union converters, which call the reflection-based `JsonSerializer` until the SDK has a source-generated context. The sweep of the green `app-testing` log (#124) removed the rest: Swift test code (`var` never mutated in the fake groups, an options value compared with `nil`, `try` on calls that cannot throw, a lock taken in an async context, always-true type checks, a non-Sendable method reference, an unavailable `Sendable` conformance, an unused result), Kotlin's identity-sensitive `==` on nullable `java.time` fields in `equals()`, its unmarked experimental serializer lookup and always-true `is` checks in the tests, Python's invalid `\*` escape in the API class docstring and the deprecated-field reads in two tests, and two PHP Rector rules that no longer exist in any set. A Java spec now runs the pom's OpenRewrite recipe as a dry run and fails when it would change the generated code.

**Consequences.** The log scan with a reviewed allow list that the issue asks for is not built yet: it reads the captured output of every spec and needs a spec run to settle its list, so it follows the D180 guard. Kotlin's `allWarningsAsErrors` is armed once a run shows its compile output clean.

## D183: An OpenAPI 3.1 type array is a union of its types

**Decision.** A schema whose `type` is an array of several types, such as `[string, integer]` or `[array, object]`, becomes a union with one variant per type, the same wrapper a `oneOf` or `anyOf` gets in each language, and `null` in the array makes it nullable. A schema whose only type is `null` is an untyped value that may be null. An integer member without a format is a 64-bit integer, as everywhere else (D113). A model property whose type is such a union, or any other `oneOf` or `anyOf`, holds the value the wire carries, which may be a string, a number, a list or a map rather than an object: every SDK decodes it through the union's own rules and writes it back as the value it holds (#98).

**Consequences.** A union is now usable as a property of another model in all twelve SDKs; before, no fixture used one and several SDKs failed to compile it, to decode a scalar into it or to write it back. An `anyOf` whose matched variant is a scalar or a list writes that value as is, since only objects can be merged field by field. The mock server used by the tests cannot load a type array of two non-null types, so the test fixture declares the `anyOf` the generator produces for one, and the rewrite itself is tested in the generator.

## D184: The remaining JSON Schema keywords are mapped or warned about

**Decision.** `const` is an enum with one value. The `$defs` of a component schema become component schemas of their own, named after the definition (with the owning schema's name in front when that name is taken), and every reference into `$defs` follows them, so a definition generates a model like any other schema. The validation keywords `not`, `contains`, `minContains`, `maxContains`, `unevaluatedItems`, `contentSchema`, `dependentRequired` and `dependentSchemas` are read and not enforced, like `pattern` and the other constraints the server owns (S3): a value they would refuse decodes as given. `$dynamicRef` and `$dynamicAnchor` are ignored, because a reference resolved at validation time has no static type in any of the twelve languages. Each ignored keyword is logged once when the SDK is generated, and the strict mode of D142 fails on it (#82).

**Consequences.** The warnings now run before the stock OpenAPI 3.1 normaliser, which rebuilds array schemas without `contains` and its siblings, so those keywords are reported where they were silently dropped before. The mock server used by the tests cannot resolve a reference into `$defs`, so the hoist is tested in the generator.

## D185: Pattern properties type the extra properties

**Decision.** A schema's `patternProperties` describe keys a client cannot name in advance, which is what the map of extra properties already holds, so the value schema of the patterns types that map: a schema with `patternProperties: {'^s[0-9]+$': {type: integer}}` exposes its extra keys as a string-keyed map of integers in every SDK, with the same checks as a typed `additionalProperties` (a value of the wrong type fails the decode). When the patterns declare different value schemas, or `additionalProperties` declares a different schema or `true`, the extras stay free-form. The key patterns and `propertyNames` are not checked, like the other validation keywords (S3), and `propertyNames` is logged as ignored (#84).

**Consequences.** A pattern-keyed map needs no new public field and no template change, and an SDK reads it exactly like a typed `additionalProperties` map. A key that does not match the pattern is still kept as an extra property.

## D186: A conditional schema is one model with the properties of both branches

**Decision.** A schema with `if`, `then` and `else` generates one model. The properties that `then` or `else` declares are optional properties of that model, after its own properties, so a payload of either branch decodes and writes back without loss. A property the schema declares itself keeps its own schema, and a property both branches declare with different schemas keeps the `then` schema, with a warning at generation time. The `if` condition and the `required` lists of the branches are not checked, like the other validation keywords (S3) (#86).

**Consequences.** A caller reads `customsCode` and `postcode` from one `Shipment` model whatever the payload's `kind`; nothing tells it which branch the server meant, which the server owns.

## D187: A discriminator's default mapping catches missing and unknown values

**Decision.** When a discriminator declares `defaultMapping`, a payload whose discriminating property is missing, or holds a value the mapping does not list, decodes as the variant `defaultMapping` names, in every SDK and for both a `oneOf` or `anyOf` union and a classic `allOf` base. A listed value still picks its own variant. Without `defaultMapping` nothing changes: a missing or unknown discriminator fails the decode with the serialization error, so an out-of-date specification is still visible. `propertyName` stays required, as OpenAPI 3.2 has it; what becomes optional is the property in the payload. The parser the generator uses does not keep `defaultMapping`, so the generator reads it from the document as written (#87).

**Consequences.** The default variant must be one of the variants of the union. A document that names another schema fails to compile in the SDKs whose unions are closed types (Rust, Swift).

## D188: Tuples stay lists of any values for now, with a warning

**Decision.** A `prefixItems` tuple is still generated as a list of any values, with the positional types recorded in its documentation, and the generator now reports it as a specification warning, so the strict mode of D142 refuses it instead of shipping the untyped shape unnoticed. Typed tuples are deferred: when they are built, each tuple schema becomes a positional model that reads and writes a JSON array, in the idiom of each language (#85).

**Consequences.** Moving to typed tuples later changes the type of every tuple field in all twelve SDKs, so it is one decision for all of them. Until then callers read each position as an untyped value.


## D189: Constraint validation is an opt-in check of the request body

**Decision.** Every SDK's `Configuration` takes a `validateConstraints` option (in each language's spelling), off by default. When it is on, the request body of every call is checked before it is sent against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema's properties, and of every model it holds directly or in a list, depth first in declaration order. The first violation is refused with the language's own argument error (a caller mistake, as in the error contract) and one message in all twelve: `Invalid request body: <path> <rule>`, where the path is the wire names joined by dots with list indexes in brackets (`tier.level`, `parts[0].level`) and the rule is fixed text such as `must be at least 2 characters long`, `must be greater than 0` or `must match the pattern ^[a-z]+$`. A null or absent value is not checked. Lengths count Unicode code points; `multipleOf` holds when the quotient is within 1e-9 of a whole number; a pattern is searched, not anchored, with the language's own regular expression engine, and a pattern that engine cannot compile is not enforced. The checks are computed once by the generator (`ConstraintChecks`, from the raw schema, so OpenAPI 3.1 numeric exclusive bounds count) and each SDK runs them from one internal validator file.

**Consequences.** The default is unchanged: models are still not validated when you build them, responses are never checked, and the server stays the authority (S3, D55). No SDK checks these keywords when a response is decoded, Python included (D210); with the option on, Python checks the request body with the same validator as the other eleven. The option is on `Configuration` only: a client facade that builds its own configuration does not take it, in any of the twelve. Keywords on the items of a scalar list, on a map's values and on the body when it is not a model are not checked. Issue #83. Tests: `models706` to `models709`.

## D190: A deprecated security scheme is documented and its metadata URL is exposed

**Decision.** A security scheme marked `deprecated: true` (OpenAPI 3.2) keeps its authenticator, and the generated per-scheme authenticator's documentation comment says that the API marks the scheme as deprecated. A scheme that declares `oauth2MetadataUrl` (RFC 8414 authorization server metadata) exposes it as a constant on its generated authenticator (`METADATA_URL`, `MetadataUrl`, `metadataUrl` or `metadata_url`, as the language names constants). swagger-models 2.2 has neither field, so `RawSpecReader.securitySchemes` reads them from the document as written and hands them to the per-scheme template as `schemeDeprecated`, `hasOAuth2MetadataUrl` and `oauth2MetadataUrl`.

**Consequences.** The deprecation is a documentation note, not the language's deprecation attribute: the SDK's own wiring refers to every per-scheme authenticator, and an attribute would turn every build that treats warnings as errors (C# `--warnaserror`, Kotlin, Swift) red for a scheme the caller does not even use, the same reason deprecated parameters are documented in C#. The authenticators do not fetch the metadata: every OAuth flow already declares its own `tokenUrl` and `authorizationUrl`, so discovery would only repeat them, and the constant lets a caller read the document when it needs other endpoints. A scheme referenced by URI from a Security Requirement Object is not supported; requirements name components as before. Issue #91. Test: `authscheme700`.

## D191: The OAuth 2.0 device authorization flow has its own authenticator

**Decision.** A scheme whose `flows` declare `deviceAuthorization` (OpenAPI 3.2, RFC 8628) gets an `OAuth2DeviceAuthorizationAuthenticator`, shaped like the authorization code authenticator: it takes the host, the client id, the device authorization URL, the token URL, the scopes and an optional refresh URL, and holds its session in the shared `OAuth2TokenManager`. `requestDeviceAuthorization` posts `client_id` and `scope` (space separated, declared order) to the device authorization URL and returns a device authorization value with the device code, the user code, the verification URI, the complete verification URI when the server sends one, `expires_in` and `interval` (5 seconds when absent). `pollForToken` takes that value and posts `grant_type=urn:ietf:params:oauth:grant-type:device_code`, `client_id` and `device_code` (D10 order) to the token URL every interval: `authorization_pending` keeps polling, `slow_down` adds 5 seconds to the interval, a success replaces the session like `exchangeCode` (D03), and any other error ends with the OAuth2 server error. Polling stops with the OAuth2 token error `Device authorization expired before the user approved it` once `expires_in` has passed. A device authorization response that is not usable fails with the OAuth2 token error and one of `Device authorization response is not valid JSON`, `Device authorization response is not a JSON object` and `Device authorization response missing or empty <field> field` for `device_code`, `user_code` and `verification_uri`. Until a token is obtained, a request fails with `Must call pollForToken() before making API requests` (the method name in the language's spelling, D09). The flow is a public client: no client secret is sent.

**Consequences.** swagger-models 2.2 has no field for the flow, so `RawSpecReader.securitySchemes` reads it; a scheme that declares it alongside another flow keeps the existing flow order and the device flow comes last. The authenticator never prints or opens anything: showing the user code and the verification URI is the caller's job, which keeps the SDK free of a terminal or browser dependency. The wait between polls goes through an internal sleep the tests replace, so a `slow_down` test does not wait. Issue #92. Tests: `authoauthtwodevice700` to `authoauthtwodevice706`.

## D192: HTTP Digest gets an authenticator and Negotiate is declined

**Decision.** A scheme of `type: http, scheme: digest` gets a `DigestAuthenticator` (RFC 7616) built from the host, a username and a password, in all twelve SDKs, with pure code and each standard library's MD5 and SHA-256. It sends nothing until the server answers 401 with a `WWW-Authenticate: Digest` challenge; the SDK then asks the authenticator to answer it and replays the request once, like the 401 replay of the token authenticators (a body that cannot be replayed is not sent again, and a second 401 is returned as is). Later requests answer the remembered challenge up front with the nonce count incremented (`00000002`, ...). The header is `Digest username="<u>", realm="<r>", nonce="<n>", uri="<request target>", algorithm=<alg>, response="<hex>", qop=auth, nc=<8 hex digits>, cnonce="<c>", opaque="<o>"`, in that order, with `algorithm` only when the challenge named one, `qop`, `nc` and `cnonce` only when the challenge offered `qop`, and `opaque` only when it sent one. The algorithms are `MD5`, `MD5-sess`, `SHA-256` and `SHA-256-sess` (case-insensitive, MD5 when absent); the cnonce is 16 random bytes as 32 lower-case hex digits; the request target is the path and query of the URL. A challenge that offers only `qop=auth-int`, or names an algorithm outside those four, is not answered and the 401 stands. An empty username, or a username or password with a line break or NUL, or a username with a double quote, fails at construction; the string form masks the password.

**Consequences.** The Negotiate scheme (SPNEGO, RFC 4559) is declined: it needs a Kerberos or GSSAPI library, which is a native system library in every one of the twelve languages (none ships one in its standard library), and the SDKs keep native code optional (D181). A `negotiate` or other unknown http scheme still gets no authenticator and is named in the generator's warning, which now says that basic, bearer and digest get one. Digest needs the method and the request target for every answer, which the plain `Authenticator` contract does not carry, so the SDK's dispatch hands them to the digest authenticator through a small challenge contract of its own; the other authenticators are unchanged. A digest scheme is chosen per scheme like basic; inside a requirement that names several schemes at once it is not answered, since one 401 cannot be replayed for one part of a combined credential. Go's construction messages start lower-case like its other errors (ST1005). Rust adds the pure `md-5` crate only when a spec has a digest scheme; the other eleven use their standard library or plain code. Issue #89. Tests: `authdigest700` to `authdigest706`.

## D200: An unknown enum value fails the decode

**Context.** D117 (2026-11-20, #160) made an unknown enum value decode to a catch-all member, so that a server adding a value would not break older clients. The owner reviewed the result and reversed it on 2026-11-29: the catch-all member added a member to every public enum that no specification declares, it had to be refused on write, and Rust, Elixir, Go and Swift needed a different listing rule for it than the other eight.

**Decision.** An enum value the specification does not list fails the decode in all twelve SDKs with that language's normal decode error (the serialization error the SDK already raises for a wrong type), and the message names the value and the enum or the property that holds it. This holds for a standalone, an inline and a referenced enum, for a string and an integer enum, and for a decode of a bare enum value. No enum has a catch-all member. A discriminator value that maps to no variant still fails the same way (unions016). Building a model in code still validates nothing (serialization068).

**Consequences.** A server that adds an enum value breaks the decode of a response that carries it until the client is regenerated, as before D117; the error says which enum and which value, so the stale specification is found where it fails. Listing the members of an enum (`values()`, `entries`, `cases()`, `allCases`, `all_values()`) gives exactly the declared members. Tests: enums012 (the error names the enum and the value) and serializationobject024, 059, 119, 172, 182, 192 and 193 in all twelve.

## D193: Unix time formats stay declined

**Context.** ogen reads the formats `unix`, `unix-seconds`, `unix-milli`, `unix-micro` and `unix-nano` on an integer or a string as a Go `time.Time` ([docs/comparisons/ogen-source-review.md](comparisons/ogen-source-review.md), section A5). Our SDKs read such a value as the integer or string it is declared as.

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/openapi-generator-plus/issues/131)): these are ogen's own formats, not standard OpenAPI, and no caller has asked for them. Supporting them would mean five new semantics that all twelve SDKs must read and write byte for byte, beside the fixed `date-time` wire form.

**Consequences.** A spec author models a Unix timestamp as an `integer` (`int64`), and the caller converts it with the language's own date library. An unknown `format` is ignored as before.

## D194: Sized, unsigned and string-encoded integer formats stay declined

**Context.** ogen maps `int8` to `int64`, `uint` to `uint64` and string-encoded integers to Go's sized and unsigned types ([docs/comparisons/ogen-source-review.md](comparisons/ogen-source-review.md), section A5). Our SDKs know `int32`, `int64` and the unformatted integer, which is 64-bit (D113).

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/openapi-generator-plus/issues/131)): these are ogen's own formats, not standard OpenAPI, and no caller has asked for them. Several of the twelve languages have no unsigned or small integer type, so the type table could not be the same in all of them.

**Consequences.** Such a format gets no type of its own. A spec author declares `int32` or `int64` and states a narrower range with `minimum` and `maximum`, which the server enforces and D189 checks on a request body when it is turned on; a string-encoded integer stays a string.

## D195: The generator produces client SDKs only, never a server

**Context.** ogen generates a server, a router and a `Handler` interface from the same document as its client ([docs/comparisons/ogen.md](comparisons/ogen.md), row "Server generation").

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/openapi-generator-plus/issues/131)): this project generates client SDKs only. A server is a second product with its own templates in every language, and even a spike is declined. Webhook clients stay out of scope with it (S11).

**Consequences.** Nothing in the generator, the templates or the tests serves requests. A feature that matters only to a server (routing, request validation on receipt, server middleware) is out of scope.

## D196: Go models get no extra struct tags

**Context.** ogen can add struct tags such as `db` or `validate` to generated Go fields (`x-oapi-codegen-extra-tags`).

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/openapi-generator-plus/issues/131)). The tags serve an ORM or a server, not a client, and a Go-only option would break the rule that the twelve SDKs have the same capabilities. Models are immutable (F868).

**Consequences.** A caller who needs such tags wraps the generated model in a type of its own.

## D197: Go initialisms are fixed, and names change through the normaliser

**Context.** ogen lets the user choose the initialisms of Go identifiers (`Id` or `ID`).

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/openapi-generator-plus/issues/131)): there is no Go naming option. A Go-only option would change public identifiers and fork the naming rules from the other eleven (D40 to D46), and no caller has asked for it. The fixed list of upper-case initialisms (`URL`, `ID`, `HTTP`) stays.

**Consequences.** To get other names, rename the schema or operation through the OpenAPI normaliser (the `RUN_SCRIPT` rule, set with `--openapi-normalizer`), which renames it in all twelve SDKs at once.

## D198: No command-line client is generated

**Context.** progenitor can generate a command-line program for an API from its build script (`Generator::cli`) ([docs/comparisons/progenitor.md](comparisons/progenitor.md), row "CLI and httpmock generators").

**Decision.** Declined (owner decision in [#134](https://github.com/mridang/openapi-generator-plus/issues/134)): a command-line program is not a client SDK.

**Consequences.** A caller who wants a command line builds one on top of the SDK. The mock half of the same row is covered by the client and API groups that can be replaced in tests (#122).

## D199: No websocket upgrade operations

**Context.** progenitor turns an operation marked with the Dropshot extension `x-dropshot-websocket` into a method that returns the upgraded connection ([docs/comparisons/progenitor.md](comparisons/progenitor.md), row "WebSocket").

**Decision.** Declined (owner decision in [#134](https://github.com/mridang/openapi-generator-plus/issues/134)): the operation is driven by a vendor extension, which templates never read (root `AGENTS.md`), and a websocket client is not a feature that can be given the same shape in all twelve languages. The Dropshot pagination extension, declined in the same issue, is now only a hint the generator reads for D124.

**Consequences.** Such an operation is generated as an ordinary HTTP call. Streamed responses go through the streaming methods of D118 to D122.

## D201: One client can be shared by every thread, task and process of a program

**Decision.** A client instance, and the transport client under it, is safe to share: many calls running at once through one client each get the response to their own request, and nothing one call sets (its headers, its redirect count, its retry state, the response read off a pooled connection) reaches another. Build one client per configuration and reuse it; there is no need for a client per thread or per call. Per-call state lives in the call, the connection pool is the HTTP library's own thread-safe pool, and the shared mutable state that remains (the cached connection, the close flag, the token cache) is guarded. Java, Kotlin and C# share it across threads, Go across goroutines (its test suite runs under the race detector), Node.js and Dart across concurrent futures of one event loop, Rust across tasks of a multi-thread runtime (the client is `Send` and `Sync`), Swift across child tasks (the client is `Sendable`), Python and Ruby across threads, and Elixir across processes (the client is an immutable struct over a pooled Finch connection). PHP has no threads in its standard runtime and a call blocks until its response is read, so a PHP client serves its calls one after another; sharing it means reusing one client for every call of a worker.

**Consequences.** Every language page says so under its idioms. The Ruby client now builds its Faraday connection under its lock, so threads that start on a new client at the same moment no longer each build a connection pool and leak all but one. Issue #145. Test: `transport800` (50 calls at once on one client against the mock server, each sending its own `X-Call-Id` and expecting it back in the echo; PHP runs the 50 calls in sequence on one client).

## D210: Schema constraints are not enforced on decode

**Context.** S3 let an SDK enforce `pattern`, length and range where its model layer did so natively, and Python's pydantic models were the one SDK that did: a response holding a value outside a declared constraint failed to decode in Python and decoded in the other eleven. The owner settled it on 2026-11-29 (#169).

**Decision.** No SDK enforces `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems` or `maxItems` when it decodes a response: all twelve accept what the server sends. The keywords are checked only on a request body, and only when `validateConstraints` is on (D189). The type checks of decoding stay: an `int32` property refuses a value outside the 32-bit range, in Python as in the other eleven.

**Consequences.** Python's models no longer carry pydantic `Field` constraints or a pattern validator; an `int32` property keeps a 32-bit bound of its own, so an overflow still fails the decode. Tests: serializationobject010, serializationobject030, serializationobject032 and misc116 in all twelve (Python included), langpython185 and langpython216. PHP now refuses a decoded `int32` property outside the 32-bit range too (its int is 64-bit), so serializationobject030 holds in PHP; Node already refused a relative `format: uri` value on decode, so serialization049 is tested there.

## D211: Four public APIs every SDK has

**Context.** Four promises had a language that lacked the API behind them: the openIdConnect scheme authenticator reading its credentials from the environment (PHP), the list of every generated server (Node), a client-wide behaviour a fake client can implement (Elixir) and a token provider that can fail (Rust). The owner decided on 2026-11-29 (#169) that each is added where it is missing, in the shape the other languages already have.

**Decision.** (1) The generated authenticator of an openIdConnect scheme reads each credential it is not given (`clientId`, `clientSecret`, `redirectUri`) once, when it is built, from `<PREFIX>_<SCHEME>_CLIENT_ID`, `_CLIENT_SECRET` and `_REDIRECT_URI`; an empty variable counts as unset and a credential found nowhere fails construction naming the variable, as for every other scheme. Java already did so; PHP now does too. (2) `Servers.ALL` lists every generated server in declaration order in Node, as it already did; the test that pins the order is added. (3) Elixir gets `<Module>.<Client>Behaviour`, with one callback per API group that returns the group and `close/1`; the generated client implements it, so a fake client module built from fake groups stands in for it and never opens a connection. (4) Rust's `TokenProvider` returns `Result<String, Box<dyn Error + Send + Sync>>`, and an error it returns fails that request with that same error, as a throwing provider does in the other eleven.

**Consequences.** Rust's `TokenProvider` signature changes, so a provider closure wraps its token in `Ok`. Tests: authscheme008 (Java and PHP), misc156 (Node), mocking007 and mocking008 (Elixir) and misc067 (Rust).

## D212: A URL in a diagnostic keeps its scheme, host, port and path

**Decision.** A URL the SDK writes into a diagnostic (the refusal of a redirect to a non-HTTP scheme, the refusal to replay a body across an HTTPS to HTTP redirect) keeps its scheme, host, port and path, and its query string, user information and fragment are removed entirely, with no `***` marker in their place, in all twelve SDKs: `https://user:secret@api.example.com:8443/v1/items?api_key=k#frag` is written `https://api.example.com:8443/v1/items`. Each SDK has one internal helper for it (`redactUrl`, `RedactUrl`, `redactURL`, `redactedURL`, `redact_url`, `redacted_url`, `_redact_url`, `redact_url_text`). The request path an error carries (`requestPath`, errors026 and errors036) is the path of the request without its query string and fragment, as before.

**Consequences.** Java, Ruby, Dart and Swift used to write such a URL with only the query cut off or unchanged; C#, Go and Python replaced the query with `?***` and Node masked each query value. All of them now write the same text. A credential in a query parameter or in the user information of a URL never reaches an error message. Test: errors077 in all twelve, with the same input and the same expected string.

## D213: A Python model has a strict copy

**Context.** Every other SDK copies a model through an API that refuses an attribute the model does not declare, at compile time or with an error naming it. Python's pydantic `model_copy(update=...)` accepts any key. The owner decided on 2026-11-29 (#169) that Python gets a strict copy.

**Decision.** Every generated Python model has `copy_with(**changes)`, the snake-case form of Dart's `copyWith`: it returns a copy with the named attributes replaced, takes attribute or wire names, and raises `TypeError` naming any attribute the model does not declare. Like the constructor and the copies of the other eleven, it validates nothing and the copy is shallow.

**Consequences.** `model_copy` still works but is pydantic's, not the SDK's; the README documents `copy_with`. Tests: misc143, misc146, misc147, misc148 and misc149 in Python.


## D214: Every SDK reads and writes JSON with its language's standard JSON library

**Decision.** No SDK ships a generated JSON codec. Each one reads and writes JSON with the standard or de-facto library of its language (Jackson in Java, kotlinx.serialization in Kotlin, System.Text.Json in C#, `json_decode` with the Symfony Serializer in PHP, pydantic in Python, the `json` standard library in Ruby, `JSON.parse` in Node, `dart:convert` in Dart, `encoding/json` in Go, serde in Rust, `Codable` in Swift and Jason in Elixir). The per-model mapping each library expects (a `Codable` conformance, a serde derive, Dart's `fromJson` and `toJson`, a pydantic model) is that library's idiom, not a codec, and the strictness rules (exact wire names, required and null checks, defaults, strict primitives, the depth cap, canonical base64) are checks around that library, never a hand-written decoder. The proposal for generated codecs in [docs/design/json-codec.md](design/json-codec.md) is declined for all twelve. The Go SDK's one-pass decoder on the JSON v2 API (D143) is replaced: the standard library's `encoding/json/v2` still needs `GOEXPERIMENT=jsonv2` on Go 1.25 (the floor in `go.mod`) and on Go 1.26 (the toolchain image), so Go reads JSON with the standard `encoding/json` again. A model's `UnmarshalJSON` reads the object into its members by exact key with `encoding/json`, decodes each declared property with `encoding/json`, and runs the same checks as before (owner decision of 2026-11-29).

**Consequences.** The Go module no longer depends on `github.com/go-json-experiment/json`, and the models no longer have the exported `UnmarshalJSONFrom` method. The wire bytes, the error messages and every test are unchanged: a key that differs only in letter case is still an undeclared key, a repeated key keeps its last value, a `format: byte` value is still refused unless it is padded standard base64, and a `time.Duration` is still read from its protobuf-JSON string. When the Go floor reaches a release where `encoding/json/v2` is stable without the experiment flag, moving to it is a library change, not a codec.

## D215: A date and a time of day are native types in Swift; Dart keeps a time of day as a string

**Decision.** Swift types `format: date` and `format: time` as Foundation's `DateComponents`, like the native date and time types of the other SDKs: a calendar date holds the year, month and day and is written `yyyy-MM-dd`, and a time of day holds the hour, minute, second and nanosecond and is written `HH:mm:ss`, with `.SSS` only when the millisecond part is not zero (D81). Decoding refuses text of another shape and a day the Gregorian calendar does not have, such as `2023-02-29`, with the SDK's serialization error. A required parameter with no field set is refused as missing, like an empty string. Dart keeps `format: date` as `DateTime` (midnight UTC) and keeps `format: time` as a `String`: `dart:core` has no time-of-day type (`DateTime` is an instant and `Duration` a length of time), and Flutter's `TimeOfDay` lives in `package:flutter`, which a pure Dart package cannot depend on (owner decision of 2026-11-29).

**Consequences.** A Swift caller builds `DateComponents(year: 2024, month: 1, day: 15)` for a date and `DateComponents(hour: 10, minute: 30, second: 0)` for a time where it used to pass a string, and reads the same type back from a model. A model property that is a date, a time or a duration, alone or in a list, is read and written through `ObjectSerializer` in its wire text; a set or a map of them is not supported yet, in Swift as before for durations.

## D216: A media range is a declared request or response type

**Decision.** An operation may declare its request or response body under a media range such as `image/*`, `application/*` or `*/*` in all twelve SDKs. A range is never sent as a Content-Type: the request content-type selector is offered for an operation that declares a range even when it declares only one type, the caller picks a concrete type inside the range (`image/webp` for `image/*`, any `type/subtype` for `*/*`, compared without case and without parameters), and when the caller picks none and the first declared type is a range the SDK sends `application/octet-stream`. A type outside every declared type and range, or a range itself, is refused before any request with the canonical message `Unsupported request content-type '<type>' for <operation>; declared types are [<declared>]`. The Accept header is the declared list, ranges included, and a `format: binary` body goes out and comes back as raw bytes, as for any other binary type (D30, D35) (owner decision of 2026-11-29, #131).

**Consequences.** Before this, a request type declared as `image/*` was sent literally as the Content-Type and the caller had no way to name the real one. The petstore fixture declares `uploadPetScan` with an `image/*` request body and a `*/*` response, and the catalogue line `operations850` is tested in all twelve SDKs.
## D204: A decimal is exact in every SDK, wherever it is written, and keeps its decimal places

**Context.** D135 made `format: decimal` an exact decimal type in all twelve SDKs, but the Dart, Go and Rust test suites still listed promises as impossible because their bare `type: number` is a binary float, the twelve suites tested those promises with different values, some through a float, and Swift's Foundation `Decimal` dropped the trailing zeros of a decoded value.

**Decision.** The decimal type has the same shape and meaning in all twelve SDKs: it keeps every digit it was read with and the decimal places it was written with, never passes through a float, and is written as a bare JSON number in plain notation (a `type: string` decimal as a JSON string), whether it sits in a model, in a list or in a body the caller builds from maps and lists. `12.50` is read and written back as `12.50`. Dart uses `Decimal` from `package:decimal`, Go `decimal.Decimal` from `github.com/shopspring/decimal`, Rust `rust_decimal::Decimal`, which is pure Rust, so the SDK still builds for `wasm32`, and Swift its own `ExactDecimal`: a Foundation `Decimal` together with the decimal places it was written with, read from the text of the JSON number by the SDK's own reader (as Dart and PHP do) and written back with the same digits. Go and Python now write a decimal inside a body built from maps and lists as a bare JSON number with every digit; before, Go wrote shopspring's quoted string and Python a float. Every SDK whose standard library has no decimal type always depends on its decimal library (Dart `decimal`, Go `shopspring/decimal`, Rust `rust_decimal`, Node `decimal.js`, PHP `brick/math`, Elixir `decimal`, Ruby `bigdecimal`), whether or not the specification uses `format: decimal`: one rule for every SDK, and no generated variant that no test builds (owner decision of 2026-11-29).

**Consequences.** Swift's decimal fields, parameters and results change from Foundation `Decimal` to `ExactDecimal`, a breaking change for that SDK; `decimalValue` gives the Foundation value. Every SDK runs the same tests on the `format: decimal` fields: `serialization037` reads `0.1000000000000000055511151231` and writes it back unchanged, `serialization114` does the same for a list of decimals, `misc087` writes a map holding the decimal `12.5` as `{"amount":12.5}`, and `misc088` reads `{"amount":12.50,"ledger":"12.50"}` and writes back exactly that text. Rust has no body built from untyped maps, so its `misc087` writes a model holding the decimal. A bare `type: number` with no format is unchanged and stays a binary float in PHP, Dart, Go, Rust, Swift and Elixir (D83), so `serializationobject002` still lists Dart and Go as exceptions.

## D205: Response compression is pluggable

**Context.** Each SDK decodes the response codecs its platform or its optional libraries provide, so the set differed: Dart has no brotli or zstd, .NET and Kotlin's default build have no zstd, and Node.js and Swift decode only what their runtime decodes. Seven catalogue promises (br, zstd and the zstd expansion ratio) were listed as exceptions in those languages. The owner decided on 2026-11-29 that compression is pluggable in all twelve SDKs instead of bundling codec libraries.

**Decision.** The transport options of the default HTTP client take content decoders: a `Content-Encoding` name and a function from the encoded body bytes to the decoded bytes (`contentDecoder(name, decoder)` on the builders, `content_decoders` in Python, Ruby and Elixir, `ContentDecoder` in C# and Go). The name is matched without regard to case; a name that is not an HTTP token, or is `identity`, is refused with `Invalid content decoder name: must be an HTTP token other than identity (got '<name>')`. On a buffered call the SDK advertises in `Accept-Encoding` only the codecs it can decode: its built-in codecs as before, then each registered name it does not already list, in the order they were registered. A body sent with a registered encoding is handed to the decoder, which replaces a built-in codec of the same name; a decoder that fails raises the same API error as a corrupt body, and the decoded bytes count against `maxResponseBytes` (D138). A streamed call advertises only the built-in codecs, because a decoder of whole bodies cannot decode a stream as it arrives. A caller's own `Accept-Encoding` still wins. No codec library is bundled, and the built-in codecs are unchanged.

**Consequences.** A caller who needs zstd on .NET or brotli on Dart registers a decoder from a library of their choice. Node.js and Swift cannot replace a codec their runtime decodes itself (`fetch` and `URLSession` decode before the SDK sees the body), so there a registered decoder takes effect for the other encodings only; on Linux, Swift's libcurl refuses an encoding it does not know before the SDK sees the response, so a registered decoder is reached only on the Apple platforms. The promises transport004, transport006 and transport075 now say "the SDK's own codec, or a registered decoder", and their exceptions are tests of the plug point with a test decoder. Tests: transport801 (a registered decoder is advertised after the built-in codecs and decodes its encoding) and transport802 (a bad name is refused) in all twelve.

## D206: Collections passed into a model or a server variable are not copied in five SDKs

**Context.** The catalogue promises that a collection passed into a model or a server variable is copied, and that reading the undeclared keys returns a copy (`servers024`, `servers026`, `misc139`, `misc145`). Kotlin, PHP, Python, Node.js and Dart do not keep that promise today, and keeping it would change their public API ([#169](https://github.com/mridang/openapi-generator-plus/issues/169)).

**Decision.** Left as it is (owner decision of 2026-11-29). Kotlin models and `ServerVariable` are data classes that keep the `List` or `Map` you passed, because a frozen copy would turn each into a regular class with hand-written `equals`, `hashCode` and `copy`. PHP returns the stored `Ds` collection from a readonly property, and `Ds` has no frozen form. Python and Kotlin expose the undeclared keys as the model's own map field. A Node.js model constructor assigns its data without copying or freezing it, while decoded collections are frozen copies. A Dart model or `ServerVariable` is built by a `const` constructor, which cannot copy a list or a map. In those SDKs, do not change a collection after you hand it to a model or a server variable, and copy the undeclared keys before you change them.

**Consequences.** The exceptions for those ids in the test catalogue cite this decision. The other SDKs keep their copies.

## D207: A streamed request body is sent once

**Decision.** A request body that can be read only once (a single use `BodySource`) is sent once and never buffered to make a second send possible (owner decision of 2026-11-29). A retry after a network error or a retryable status is not attempted and the original error is returned; after a `401` the request is not replayed and the `401` error is returned; a `307` or `308` redirect that would send the body again fails with the SDK's API error saying `Refusing to replay a streamed request body`. A replayable body (bytes, a file, a factory) is retried and replayed as usual. Separately, a request body is replayed across a redirect from https to http only when it is empty. This is the same in all twelve SDKs.

**Consequences.** Kotlin, C#, PHP, Node.js, Dart, Rust and Python no longer refuse an empty body on an https-to-http redirect. Tests: `retries032`, `retries045`, `misc173`, `misc217`, `streaming026` and `streaming027` in all twelve languages.

## D208: A per-call raw query is appended as written

**Decision.** Every operation's per-call options take a raw query (`rawQuery`; `raw_query` in Python, Ruby, Rust and Elixir; `RawQuery` in C#; `WithRawQuery` in Go), next to `timeout`, `headers` and `maxRetries` (owner decision of 2026-11-29). It is for a query parameter the specification does not declare. The text is appended after the query the SDK encodes (the operation's parameters and an API key sent in the query), after `&` when there is already a query and after `?` otherwise, and it is never decoded, re-encoded, sorted or deduplicated. An absent or empty raw query adds nothing. It may hold only URL query characters (letters, digits, `-._~!$&'()*+,;=:@/?`) and complete percent-encodings; anything else is refused before the request is sent with `Invalid raw query: must hold only URL query characters and complete percent-encodings` (Go writes it in lower case, as Go error strings are), and the value is never repeated in the error. A cursor page sends the raw query again; a page fetched from a `Link` header or a next-page URL uses that URL as given.

**Consequences.** Dart sends the query exactly as written although its `Uri` would rewrite `%7E` as `~`. The PHP default transport (Symfony HttpClient) rewrites a percent-encoded unreserved character such as `%7E` as `~` before sending, which RFC 3986 treats as the same value; everything else is sent as written. Tests: `misc083`, `options800` and `options801` in all twelve languages.

## D202: Every SDK cancels a call, per call and for the whole client

**Decision.** Every SDK lets you cancel a call that is in flight in its own idiom, and every SDK also takes a client-level cancellation on its transport options that cancels every call of the client. The two are merged: either one cancels the call. A call whose cancellation already fired sends nothing, a token request included. Cancelling raises the language's cancellation error, never the network timeout error, and the SDK never wraps it in its own errors; where the SDK raises it itself, the message is "The call was cancelled" (Go spells it "the call was cancelled", because Go error strings are lower case). The per-call handle is the language's own where it has one: a `context.Context` (Go), a `CancellationToken` (C#), an `AbortSignal` (Node.js), coroutine cancellation (Kotlin), thread interruption (Java), raising into or killing the thread (Ruby), the asyncio task or a `RequestHandle` (Python), dropping the future or a tokio-util `CancellationToken` in `RequestOptions` (Rust) and Task cancellation (Swift). Dart, PHP and Elixir have none, so they take an SDK-owned `CancellationToken` in the options of every operation: Dart builds it on the abortable requests of `package:http` 1.5 and raises `CancelledException`, with the `package:http` abort as its cause; PHP checks it from the progress callback of the Symfony transport and raises `CancelledException` (a caller-supplied PSR-18 transport is checked before each request only, because PSR-18 has no way to abort a request); Elixir runs the request in a task that a cancel shuts down and returns `{:error, %CancelledError{}}`. The client-level cancellation is set on the transport options as `cancellationToken` in each language's casing (`Context` in Go, which takes a `context.Context`; an `AbortSignal` in Node.js; a `CancellationToken` in C#; a `kotlinx.coroutines.Job` in Kotlin; tokio-util's `CancellationToken` in Rust; an SDK-owned `CancellationToken` with only `cancel` and `isCancelled` in Java, Python, Ruby, PHP, Dart, Swift and Elixir). The client-level cancellation covers a streamed response for its whole life: cancelling it while the body is open aborts the connection and the next read raises the cancellation error. Where the SDK raises a cancellation of its own it is a type outside the API error tree, `CancelledException` or `CancelledError` by the language's suffix, except where the language has a cancellation error: Java and Kotlin `CancellationException`, Python `RuntimeError` from its `RequestHandle`, Go `context.Canceled`, C# `OperationCanceledException`, Node.js the `AbortError`, and Swift `CancellationError`, which carries no message.

**Consequences.** The authenticator receives the caller's cancellation in Dart, PHP and Elixir, so a token request started by a cancelled call stops with it, and a cancelled token refresh is rethrown instead of falling back to the original grant. Rust adds the `tokio-util` dependency and the `CancelledError` type; Ruby, PHP, Dart and Elixir add a cancellation error outside the API error tree; Dart raises its `package:http` floor to 1.5.0. The Node.js client signal moved from `Configuration` to `TransportOptions.cancellationToken` before any release shipped it. PHP authenticators take the call token as `getAuthHeaders(?CancellationToken $cancellationToken = null)`. Test `streaming800` pins the stream life in all twelve. The exceptions that said a language had no cancellation handle are gone, and each is a test now (transport060, 068, 069, 083, 084, 085, auth013, auth027, hooks015, misc035, misc061, misc135, misc152, misc153, pagination019, misc262, streaming020, and Swift misc061, misc135, misc152, misc153 and transport083).

## D220: Every model is round-tripped with random values in every SDK

**Context.** The model tests of the twelve SDKs decoded hand-written JSON for a few chosen models, so a model the tests did not name, or a value of a format, a variant or a bound they did not write, could fail to read back what the SDK itself wrote. The owner decided on 2026-11-29 that every SDK gets generated round-trip tests for every model.

**Decision.** The generated test suite of every SDK has one test, `serialization850`, that loops over every model in the specification. For each model it draws five random values that the schema allows from the language's established faker or property-testing library with a fixed seed (Java Datafaker, Kotlin kotest-property, C# Bogus, PHP fakerphp/faker, Python Faker, Ruby faker, Node.js @faker-js/faker, Dart faker, Go gofakeit, Rust fake, Elixir StreamData; Swift has no maintained library, so a small seeded SplitMix64 generator in the test), encodes the value to JSON, decodes it, encodes and decodes it again, and asserts with the model's own equality (D144) that the two decodes are equal. The values respect enum members, formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte`, `decimal`), length and range bounds and `multipleOf`, the variants of `oneOf` and `anyOf` with the discriminator value each mapped model carries, null where the schema allows it, and additional properties, including the patterned ones. The generator describes each model once, from the normalised document, in the same way for all twelve languages (`RoundTripSchemas`), and hands the test one base64 JSON document, so the twelve tests draw from the same description. The faker library is a test-only dependency, added to the manifest only when the full test suite is generated.

**Consequences.** A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is left out. The values follow the normalised document, so a tuple (`prefixItems`) is left empty and `contains` is not applied, as the SDKs do not support either (D184, D188). Node.js has no runtime value for a `oneOf` without a discriminator, a TypeScript union type, so its test decodes such a model as the first variant the value decodes as, the rule its operations use. A failure names the model and the JSON it was given, and the fixed seed draws the same values again. The round trip also settled how a few SDKs compare what they decode: a property left unset and one holding null are the same value when the property does not write its null (D222), so Node.js `equals()` treats `undefined` and `null` alike and Ruby reads such a null as an absent key; PHP compares two durations by the wire value they encode to, because PHP cannot compare two `DateInterval` objects; Java and Kotlin compare byte arrays held in additional properties by content; Elixir writes a decoded enum atom through its enum's `value/1` and Ruby a decoded `oneOf` through the union's own encoder, as an operation body is sent, since a bare value does not name its type. It also fixed several encoders: Kotlin writes a union holding an empty map as `{}` and Kotlin, Ruby and Node.js keep a null additional-property value whose schema is nullable, and PHP and Dart write a `format: date` property as `YYYY-MM-DD` instead of a date-time.

## D221: `typeMappings` and `importMappings` are not supported

**Decision.** The OpenAPI Generator options `typeMappings` and `importMappings`, which put a type the caller supplies in place of a schema, are not supported in any of the twelve SDKs (owner decision of 2026-11-29). A type the caller supplies cannot be tested by the generated suites, which round-trip every model (D220), and cannot be kept the same in all twelve SDKs. When either option is set, the generator logs one warning naming the entries, `typeMappings and importMappings are not supported and the generated SDK may not build or round-trip with them (D221): ...`, and generates the SDK with them anyway.

**Consequences.** A caller who needs a different name renames the schema with the normaliser instead. The FAQ and the Known limits of every language page say so.

## D222: A nullable property with a default writes its null

**Context.** The round trip of D220 found that a nullable property with a schema default, such as `label` in the petstore `Defaults`, did not read back: an explicit `null` decodes as null (`serialization095`), but every SDK dropped the null when encoding, so the next decode gave the default instead.

**Decision.** In all twelve SDKs a nullable property that has a schema default and holds null is written as an explicit JSON `null`, as a required nullable property already is (S5). Unset, such a property holds its default, so a null there was set by the caller or read from the wire, and it reads back as null. A nullable property with no default is still omitted when it is null, because null and unset are the same value (D112). The generator marks these properties once (`writesNull`, `AbstractBetterCodegen.markWritesNull`) and each SDK's encoder keeps their null: a Jackson `JsonInclude.ALWAYS` (Java), a `WritesNull` serial-info annotation (Kotlin), `JsonIgnoreCondition.Never` (C#), the model's always-written list (PHP, Ruby, Node.js, Elixir), the model serializer (Python), the `toJson` branch (Dart), no `omitempty` (Go), no `skip_serializing_if` (Rust) and `encode` instead of `encodeIfPresent` (Swift).

**Consequences.** Node.js types an optional nullable property as `T | null`, like every other nullable, so a caller sets null without a cast. A Go model built as a struct literal instead of with its `New` function has a nil pointer there and writes it as null. Test: `serialization851` in all twelve.

## D225: An absent optional property decodes to its schema default, whatever its type

**Context.** The ogen comparison (#131) and the owner's parity decisions (#173) left one item open: enum and scalar defaults were applied on decode, but a `default` on a boolean, array or object property was dropped, so the property decoded as unset: no SDK wrote a literal for an array or object default, and the petstore had no boolean default to show it.

**Decision.** In all twelve SDKs an optional property that has a schema `default` and is absent from the payload decodes to that default, for strings, numbers, booleans, arrays and objects alike, through the same mechanism that already filled enum and scalar defaults (owner decision of 2026-11-30): the default is the property's initial value, and a decode that leaves the key out keeps it. An array default is written as a literal of the language's list (a set when `uniqueItems` is true) and an object default, a `type: object` with typed `additionalProperties`, as a literal of its map, each element rendered as a scalar default of its type is (`AbstractBetterCodegen.toContainerDefaultValue`). A key present on the wire wins, and a `null` present on the wire stays null (D222). Encoding is unchanged: a model holding its default writes it like any other value.

**Consequences.** The leaves of an array or object default must be strings, numbers or booleans; a default whose elements are enums, dates or models is not rendered and the property starts unset, as before. PHP builds the default with `new \Ds\Vector`, `new \Ds\Set` or `new \Ds\Map` in the constructor (allowed in a parameter default since PHP 8.1), Ruby freezes it because dry-types shares a default between instances, Dart writes it `const` because its models are, and Python builds it with a `default_factory`. Test: `serializationobject850` in all twelve.

## D226: No feature flags or generator configuration file

**Context.** ogen turns optional behaviour on and off with sixteen feature flags and an `ogen.yml` file, and #173 asked whether to offer the same.

**Decision.** Declined (owner decision of 2026-11-30). The generator keeps the options it already has (the `--additional-properties` switches each language page lists), and the generated code carries no feature flag: every SDK has one fixed shape, so a behaviour such as applying defaults on decode (D225) is always on. A flag doubles the test matrix and the goldens for every language, and the options already cover what a caller needs to choose.

**Consequences.** A request for a feature flag is answered by this decision; a behaviour that needs to be optional for callers becomes a runtime configuration option of the SDK, held the same in all twelve, not a generation switch.

## D230: Operations are filtered by the normaliser, not by a generator option

**Context.** Users ask how to generate an SDK for part of an API, and the answer is spread over the normaliser rules and the upstream documentation. The generator has no option of its own for choosing operations, and none is needed.

**Decision.** A subset of operations is chosen in the normaliser with the `FILTER` rule of upstream OpenAPI Generator (the OpenAPI Normalizer section of its `docs/customization.md`), passed as `--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"`. Its filters are `operationId`, `method`, `tag` and `path`; the values of one filter are separated by `|` and filters by `;`. An operation that does not match is marked `x-internal: true`, and the generator drops every operation so marked (`DropInternalOperationsRule`), so no code is written for it. The repository's own normaliser also has `FILTER_PATHS`, `FILTER_METHODS`, `EXCLUDE_METHODS`, `FILTER_TAGS` and `EXCLUDE_TAGS` for the same job, documented in `docs/how-it-works.md`. Both are normaliser rules, so this decision adds no generator option.

**Consequences.** Filtering is a property of the normaliser run, so the same subset is generated in all twelve languages. The language pages and the FAQ point here. Anything a caller needs beyond the normaliser rules is a request for a new rule, not a new option.

## D231: The extension point is the call hook and a supplied transport, not a middleware chain

**Context.** Users ask whether a generated client needs a middleware or interceptor chain, as some other SDK generators and SDKs offer, to add headers, log, retry or change requests and responses. Every SDK here already has a per-call `CallHook` (Start and Finish) and accepts a transport supplied by the caller, in all twelve languages.

**Decision.** No chain is added. The extension points are the call hook, which can edit the final request headers and observe the status and error of each operation call once, and a transport the caller supplies, which sees every send, including each retry. The compared tools, with the source for each:

AWS SDK for Java v2 offers an `ExecutionInterceptor` chain registered on the client (https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/interceptors.html).

Smithy (smithy-typescript) offers an ordered middleware stack with steps and relative placement (https://npmjs.com/@smithy/middleware-stack, a package page; the smithy.io guide did not load).

Kubernetes client-go offers `rest.Config.WrapTransport`, which wraps the HTTP transport (https://pkg.go.dev/k8s.io/client-go/rest).

Speakeasy SDKs offer hooks `beforeRequest`, `afterSuccess`, `afterError` and `sdkInit` (https://www.speakeasy.com/docs/customize/code/sdk-hooks).

Stainless SDKs could not be verified: the public pages fetched described no hook or middleware mechanism, so no claim is made for them.

A chain would be needed only if all four offered one and our hook plus transport could not cover the uses. Stainless is not verified, and the uses are covered: headers and observation by the call hook, and sends, retries, request and response mutation by a supplied transport. So the verdict is that the call hook and the pluggable transport are the extension point.

**Consequences.** A caller who wants to change a request body or a response uses the supplied transport, not the hook, since the hook only edits headers. A use that neither covers is the trigger to revisit this decision with evidence.

## D232: The source of time is an injectable clock, and retry jitter is a retry option

**Context.** Every SDK read the system time directly for token expiry, OpenID Connect discovery and id_token checks, device-flow polling, retry backoff and `Retry-After` dates, the per-call deadline and event-stream reconnects. A test of any of these had to sleep for real, patch the language's time functions or override protected seams, and the wall-clock retry tests (`retries026`, `retries029`) were flaky on CI. A caller had no supported way to run the SDK on a clock of their own, and retry jitter could not be turned off.

**Decision.** Every SDK takes a clock as public, supported configuration, in its own idiom, and uses the system clock when none is given (owner decision of 2026-11-30). A clock gives the wall-clock time, a monotonic reading for elapsed time (one clock serves both where the language has one), and a sleep that is cancellable wherever the SDK already supports cancellation. Java has a `Clock` interface (`instant`, `nanoTime`, `sleep`) set with `TransportOptions.Builder.clock`, default `SystemClock`. Kotlin has a `Clock` interface (`now`, `markNow`, suspending `sleep`) on `kotlin.time`, set with the `TransportOptions` builder's `clock`, default `SystemClock`. C# takes `System.TimeProvider` through `TransportOptionsBuilder.TimeProvider`, default `TimeProvider.System`. PHP takes a PSR-20 `Psr\Clock\ClockInterface` and a `Sleeper` through `TransportOptions` `clock` and `sleeper`, default `SystemClock` and `SystemSleeper`. Python has a `Clock` protocol (`now`, `monotonic`, `sleep`, `asleep`) passed as the client keyword `clock=`, default `SystemClock()`. Ruby takes any object answering `now`, `monotonic` and `sleep` as the `clock:` option, default `SystemClock`. Node has a `Clock` interface (`now`, `monotonic`, `sleep(ms, signal?)`) passed as the client option `clock`, default `systemClock`. Dart has a `Clock` abstract class (`now`, `elapsed`, `sleep`) passed as the client parameter `clock`, default `SystemClock()`. Go has a `Clock` interface (`Now`, `Since`, `Sleep(ctx, d)`) set with the `WithClock` client option, default system. Rust has a `Clock` trait (`now`, `instant`, `sleep`) set with `TransportOptionsBuilder::clock(Arc<dyn Clock>)`, default `SystemClock`. Swift has an `SDKClock` protocol (`now`, `uptime`, `sleep(for:)`) set with `TransportOptionsBuilder.clock`, default `SystemClock`. Elixir has a `Clock` behaviour (`now/0`, `monotonic_ms/0`, `sleep/1`) passed as the `clock:` module option, default `Clock.System`.

The clock is read for the OAuth2 token expiry and refresh, the OpenID Connect discovery max-age and the id_token `exp`, device-flow polling, the retry backoff wait and `Retry-After` HTTP dates, the event-stream reconnect wait and its `Retry-After`, and the per-call deadline and transport budget. Jitter is not part of the clock: the retry options gain a `jitter` setting (default true, in each language's casing) that, when false, makes every retry and reconnect wait exactly the computed delay. The token refresh margin is the same in all twelve, Java's rule: half the lifetime rounded up to whole seconds, capped at 60 seconds, so a token with `expires_in` 60 is reused for 29 seconds and fetched again at 31.

**Consequences.** Tests use a hand-written fake clock and assert the waits it recorded, never elapsed wall time and never a mock. Three kinds of timer stay on real time on purpose, in every SDK: the duration recorded by the OpenTelemetry call hook and the call-hook recipes (it measures what the call really took), socket, idle and stream-watchdog timeouts handed to the HTTP stack, and the timer behind a cancellation token's cancel-after delay. Node's `TooManyRequestsError.retryAfter` accessor reads the system clock, because an error object carries no client. Test: `authoauthtwotokenmgr800` in all twelve.

## Models are not validated when you build them

Building a model does not check anything: the wrong values are caught where the data crosses the wire. A response with an enum value that the SDK does not know, a missing required property or a `format: uri` that is not absolute fails when it is decoded. The SDK does not enforce schema constraints such as `pattern`, length or range, because the server is the authority. Java also checks that the required properties are set when you call `build()` on a builder.

## Native types for durations, addresses, URIs and decimals

A format that a language's standard library can represent is that language's own type, and the wire form underneath is the same in all twelve SDKs: a duration is the protobuf JSON form such as `3600s`, an IP address is its canonical text, a `uri` is written byte for byte, and a number is written in plain notation with every digit. A language without such a type keeps a documented fallback (a small library type or the plain string), and `docs/types.md` says which. An address that does not parse, like any other typed value that cannot be read, fails the decode with the SDK's `SerializationError` and never turns a response into a string; an address is preserved and its text is canonical, so `2001:0DB8:0:0:0:0:0:1` is written back as `2001:db8::1`.

## Extra properties have the type their schema declares

A schema whose `additionalProperties` declares a value type (a string, an `int32`, a `date-time`, a `byte`, a model, an array or a map) exposes the extra keys as a string-keyed map of that type, so you read a `Map<String, String>` and never cast. Each extra value is decoded like an element of a map of the same type: a value of the wrong JSON type, an `int32` out of range, an unknown enum value or a model with a missing required property fails the decode with the SDK's serialization error, and a `null` is rejected unless the value schema is nullable. Extras are written back at the top level in their wire form, after the declared properties, and a declared property wins over an extra with the same name. A free-form `additionalProperties` (`true`, an empty schema or no `type`) keeps accepting and returning any JSON value. Constraint keywords such as `pattern` or `maximum` are not checked on extras, as for declared properties.

## Language version floors

The minimum version of each language is the oldest release that its maintainers still support, and it is written in the build manifest of the generated SDK (`pom.xml`, `build.gradle.kts`, the `.csproj`, `package.json`, `pyproject.toml`, the gemspec, `composer.json`, `go.mod`, `Cargo.toml`, `Package.swift`, `pubspec.yaml` and `mix.exs`). A generated README states the same floor as its manifest, and the language page for each SDK is the single place where the floor is explained. The generated READMEs describe how a floor moves: the Node.js, C# and Swift READMEs say that dropping a runtime is a major release, and the Ruby README says that dropping an end-of-life Ruby is a minor release. The current floors are in the table in the [README](../README.md#languages).

## Examples are compiled

Every code fence in a generated README or SKILLS file that is tagged with the SDK language is built by the SDK's own compiler or type checker in the test suite, and every SDK ships one complete program, `examples/quickstart`, that is built and run against the mock server. A fence is therefore self-contained: it declares its kind (`file` or `statements`) after the language, imports what it uses and builds no model from nothing. The oldest supported runtime of node, rust, elixir, python, kotlin and csharp is also exercised by running that SDK's test suite in its image.

## Out of scope

These OpenAPI features are not supported: callbacks and webhooks, Link Objects, XML bodies and the `xml` object, and mutual TLS. Callbacks and links are ignored when the specification contains them. The reasons are in [What is not supported and why](#what-is-not-supported-and-why).

## What is not supported and why

Each item below was weighed and left out on purpose, or deferred to an open issue. The reason is given so that the question does not need to be asked again. Items with an issue number are listed under review in the next section; the others are settled.

### Left out on purpose

* **Server generation, a command-line client and websocket upgrades (D195, D198, D199).** This project generates client SDKs only.
* **ogen's own formats and Go-only options (D193, D194, D196, D197).** Unix time formats, sized and unsigned integer formats, extra Go struct tags and custom Go initialisms are not standard OpenAPI or would fork one SDK from the other eleven.
* **Callbacks, webhooks, Link Objects, XML bodies and mutual TLS.** They need a design of their own and no caller has asked for them, so the generators ignore callbacks and links and the READMEs say so. The tracking issues are #53, #70, #78 and #90.
* **SOCKS proxies.** Only `http://` and `https://` proxy URLs are accepted, and a `socks` URL fails when the client is built. The HTTP libraries underneath do not agree on SOCKS support, and a client that quietly ignored the setting would send traffic outside the proxy.
* **Proxy settings on Swift for Linux.** `URLSession` in swift-corelibs-foundation does not implement the proxy dictionary, so the Swift client raises a `ConfigurationError` instead of ignoring the setting. Supporting it would mean replacing the transport.
* **Ambient proxy settings.** The SDKs use only the proxy you pass in the transport options and ignore proxy environment variables, with one exception: the Kotlin client runs on the Ktor CIO engine, which falls back to the JVM proxy selector (`http.proxyHost` and the system proxy) and cannot be told not to. This is the one settled difference in the proxy behaviour.
* **A `LICENSE`, a `CHANGELOG.md`, CI workflows, pre-commit hooks and a devcontainer in a generated SDK.** The generator does not know which licence text you want or what changed since the last run, and the CI setup belongs to the project that publishes the SDK. Add them in your release pipeline.
* **Feature flags and a generator configuration file (D226).** Every SDK has one fixed shape; the generator options each language page lists are the only switches, and the generated code has no flag.
* **`typeMappings` and `importMappings` (D221).** A type supplied in place of a schema cannot be tested or kept the same in all twelve SDKs; the generator warns when either option is set.
* **Client-side `dependentRequired` and `dependentSchemas`.** No mainstream client generator checks them and the server is the authority. Use a JSON Schema validator if you need it.
* **HTTP/2 and chunked transfer encoding.** The libraries underneath choose the protocol version and reassemble chunks themselves, and the caller sees the same bytes either way, so there is nothing for the SDK to set.
* **Replaying a multipart body on a 307 or 308 redirect in Kotlin, C# and PHP.** The libraries underneath drop or rewrite the body, and a fix means following redirects by hand as the Rust client does. The tests are skipped in those three languages and say why in the test file.

### Deferred to an issue

* **Positional multipart parts (#69, D172) and typed tuples (#85, D188).** Each changes generated output in all twelve languages and is waiting for its own change.
* **Minimum-runtime test runs for java, php, ruby, dart, go and swift (#111) and the Dart browser client (#115).** The README and SKILLS fences are compiled already; these runs extend the test setup and do not change the SDKs.

### Settled differences between languages

* **Cookie parameters.** A value is sent as given when every character is allowed in a cookie, and an illegal character fails before the request is sent. Nothing is percent-encoded for you, because the shared parameter model cannot tell an explicit `style: form` from the default.
* **One credential per security scheme.** Where a client takes one credential per scheme, an operation uses the credential of the first requirement the client holds in full (D116); a requirement that names several schemes sends all of their credentials. A per-call override of the scheme is deferred, and Rust has no such override.
* **Test TLS keys.** No private key is committed. The test CA and the server key are generated once per test run by the shared harness and mounted into the containers that run the generated tests. The Dart and Swift standard libraries cannot create X.509 certificates, so the generated SDK tests only read the material and do not create it.
* **Trace context comes from the caller's context (#136).** A request carries the span active in the context of the call. Go takes the context as the `ctx` argument; the other eleven read the ambient OpenTelemetry context in the caller's thread, task, fiber, process or zone. No SDK builds a context of its own, and a failure to inject never fails a call.
* **A response that lies about its encoding is an error.** When the server declares `Content-Encoding: gzip` (or another compression) and the body is not that encoding, the call fails with the SDK's API error. The body is never returned as if it were plain text, because that hides a broken server behind a success.
* **A time of day in a query keeps its milliseconds.** `10:20:30.250` is sent as `10:20:30.250`, a whole second as `10:20:30`, and anything finer than a millisecond is cut off. This is the same rule as for a time in a body.
* **readOnly and writeOnly have no effect on the wire.** The SDK writes and reads such a property like any other; the schema keyword is documentation. The server owns the decision to ignore it.
* **A duration fraction has at least three digits.** `1.5` seconds is written `1.500s`; the fraction grows to six or nine digits only when it needs them.
* **Multipart names that cannot be written are rejected.** A field name or filename with a carriage return, line feed or NUL fails before any request is sent; a double quote is escaped with a backslash.
* **A string result under a binary content type is decoded.** The internal base64 carrier the transport uses for binary bodies never reaches your code.
* **Blank credentials fail; blank variables are unset.** A credential you pass as an empty string is refused, never swapped for the environment. An environment variable that is set but empty counts as unset. A proxy is cleared by passing no value, never an empty string.

## Under review

Nothing below is decided. Each item is an open issue, and the list can change.

* [#69](https://github.com/mridang/openapi-generator-plus/issues/69): positional multipart parts with `prefixEncoding` and `itemEncoding` (deferred by D172).
* [#85](https://github.com/mridang/openapi-generator-plus/issues/85): typed tuples for `prefixItems` (deferred by D188).
* [#111](https://github.com/mridang/openapi-generator-plus/issues/111): test the minimum supported runtimes (the code fences are compiled already).
* [#115](https://github.com/mridang/openapi-generator-plus/issues/115): cover the Dart browser client and derive the keyword lists from the toolchains.
* [#121](https://github.com/mridang/openapi-generator-plus/issues/121): harmonise the generated test suites of the twelve languages.
* [#131](https://github.com/mridang/openapi-generator-plus/issues/131), [#134](https://github.com/mridang/openapi-generator-plus/issues/134) and [#153](https://github.com/mridang/openapi-generator-plus/issues/153): the comparisons with ogen, progenitor and swift-openapi-generator.
* [#189](https://github.com/mridang/openapi-generator-plus/issues/189): keep every SDK portable to alternative targets (wasm, GraalVM, AOT, browser).
