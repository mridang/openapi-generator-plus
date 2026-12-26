# Decisions

This page lists the choices that are settled for all twelve SDKs, written for people who use the generated clients. Each one says what the SDK does and where to read the details for your language. The language pages are in [docs/languages](languages), and the type table is in [types.md](types.md). Work that is still open is listed at the end, with a link to its issue.

## Retries are on by default

Every client retries a failed call up to two times unless you change it. A call is retried after a network error that happened before any response arrived, and after a response with status 408, 409, 429 or any 5xx except 501. The end-to-end timeout covers all attempts together, so a wait that no longer fits in it ends the retrying. The wait starts at half a second and doubles up to eight seconds, with up to a quarter taken off at random, and a `Retry-After-Ms` or `Retry-After` header from the server is used when it is present. An `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. Set the retry count to `0` on the transport options to turn retries off, or change it for a single call with a per-call option (below).

A client that you build around your own HTTP client keeps the retry rules of that client in some languages: the Go page says that such a client never retries, for example. See the Retries or Automatic retries section of your language page: [Java](languages/java.md), [Kotlin](languages/kotlin.md), [C#](languages/csharp.md), [Node.js](languages/node.md), [Python](languages/python.md), [Ruby](languages/ruby.md), [PHP](languages/php.md), [Go](languages/go.md), [Rust](languages/rust.md), [Swift](languages/swift.md), [Dart](languages/dart.md), [Elixir](languages/elixir.md).

## Models are immutable

A model is never changed after it is built. To change one, you make a copy with the new value and leave the original as it was. The way to copy follows the language: a builder in Java (`toBuilder()`), a `with` expression on a record in C#, `copyWith` in Dart, `copy(...)` in Swift, `with` in Node.js and Ruby, `With<Property>` methods in Go and PHP (`withX()`), `model_copy` in Python, `with_<field>` methods in Rust, and the struct update syntax in Elixir. Kotlin models are data classes with read-only properties. Copies are shallow: a list or map inside the copy is the same one the original holds, so clone it before you change it in place.

## Enum member names and descriptions

An author can name the members of an enum with `x-enum-varnames`, `x-enumNames` or `x-enumnames` (an array by position in the `enum` list, or an object keyed by wire value) and describe them with `x-enum-descriptions`, `x-enumDescriptions` or `x-enumdescriptions`. If more than one spelling of a key is present the first in the order written here wins and generation logs a warning. A supplied name is treated as a source word: it is cleaned and cased exactly like a name derived from the wire value (so `on hold` is `ON_HOLD`, `OnHold`, `onHold` or `on_hold` by language), and two names that collide after casing get a numbered suffix. The wire value never changes, and only it is written and accepted on the wire; decoding a member name fails like any unknown value. A member with a description carries it as the one-line doc comment directly above it; a member without one keeps the comment it has today, so a spec without these keys generates identical code. A default on an enum property names the member that has the supplied name. A specification that already carried one of these keys may see members renamed (for example `LOW` becoming `Low` in a language that does not keep the author's casing).

The JSON Schema spelling of the same thing is read too (#676). A `oneOf` whose members are all `const` values is one enum; the `description` of each member is that member's description, and when the values are not strings (integer codes, for example) the `title` of each member is its name, provided every member has one. A string enum written this way keeps the names derived from its values. A member of the null type (`{type: 'null'}`) makes the enum nullable. An `x-enum-varnames` or `x-enum-descriptions` key on the schema wins over the titles and descriptions.

An enum type has values of one JSON type. An `enum` that mixes them, such as `enum: [1, a, true]`, is not generated as an enum in any SDK: the value is any JSON value (or the union its type array declares), it is written and read as it is, and generation logs a specification warning (#743). A `type: string` schema is the exception: its unquoted `1.0` or `yes` are the texts the author meant, so it stays a string enum.

## Descriptions show their quotes as written

A description from the spec is shown in the generated doc comments as the spec states it. A triple quote inside a parameter description appears as three plain double quotes in the Kotlin and PHP doc comments. Python is the one exception, because a Python docstring ends at a bare triple quote, so there the quotes are written with a backslash in front of each one. Nothing else in the generated code changes.

## Unknown enum values fail loudly

When a response carries an enum value, or a discriminator value, that the SDK does not know, decoding fails with the SDK's serialization error and the message names the value; for an enum it also names the enum (or the property that holds it). The SDK never maps an unknown value to a default or a catch-all member and never passes it through silently. The reason is that a specification that is out of date should fail where you can see it, not produce a wrong value later. Read the section on unknown values in your language page to see the exact error type. This is D200, which supersedes D117.

## D117: An unknown enum value decodes to a catch-all member (superseded by D200)

**Decision (superseded).** Every enum had a catch-all member that an unknown wire value decoded to, and writing that member raised the serialization error. It was built in [#176](https://github.com/mridang/kaminoid/pull/176) for [#160](https://github.com/mridang/kaminoid/issues/160) and removed again by D200; no SDK has the member any more.

## Repeated response headers keep every value

The SDK never joins the values of a response header into one string. A header that the server sends on several lines, such as `Link` or `Set-Cookie`, keeps each line as its own value, in the order received. Header names are matched without regard to case. Every result, error, stream and call-hook outcome exposes two lookups, named after the platform's own header API: a single-value lookup that returns the first value (the only value of a header the server sent once), and an all-values lookup that returns every value, so a `Set-Cookie` whose `Expires` date contains a comma comes back intact. Iterating over every header stays possible in each language. A response header that the spec declares is typed, and a declared `Set-Cookie` is a list.

The names are: `Get` and `Values` in Go; `firstValue` and `allValues` in Java; `get` and `getAll` in Kotlin; `GetValue` and `GetValues` in C#; `get` and `get_list` in Python; `get` and `getAll` in Node.js; `[]` and `get_fields` in Ruby; `getFirstHeader` and `getHeader` in PHP; `get` and `get_all` in Rust; `value` and `values` in Dart; `value(forName:)` and `values(forName:)` in Swift; `get/2` and `get_all/2` in Elixir. Each language page gives the exact signature.

Swift is the one place the platform joins repeated lines before the SDK sees them: `URLSession` gives a repeated header as one comma-joined string. The SDK recovers the separate `Set-Cookie` lines with Foundation's `HTTPCookie.cookies(withResponseHeaderFields:for:)`, which parses each cookie itself. Any other repeated header keeps the form Foundation gives it. The Swift page says so.

## D115: Header parameters named Accept, Content-Type or Authorization are ignored

**Context.** The OpenAPI specification says a header parameter named `Accept`, `Content-Type` or `Authorization` shall be ignored, because those headers are defined by the media-type and security objects. The SDKs turned such a parameter into an option that overrode the negotiated header ([#125](https://github.com/mridang/kaminoid/issues/125)).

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

**No credential at all (#675).** An operation whose `security`, its own or the one it inherits from the document, is the empty list or lists only empty requirements (`security: [{}]`) takes no credential: no SDK attaches the client's credential to it. A list that names a scheme beside an empty requirement is optional security, and the credential is sent when the client holds one.

## D118: Streaming goes through one transport method that returns an unread body

**Context.** The transport contract of all twelve SDKs (`sendRequest` returning a response whose body is a string) reads every response in full before it returns, so it cannot carry a server-sent event feed, a JSON Lines export or a large download, and the finding F837 deferred streaming for that reason ([#114](https://github.com/mridang/kaminoid/issues/114)). The injected transport is the only escape hatch and it makes every user rebuild signing, error mapping and decoding.

**Options considered.** (1) Keep the buffered contract and document the injected transport as the only way to stream. (2) Replace the buffered method with a streaming one everywhere. (3) Add one method next to the buffered one that returns the response with its body not read yet, with a default implementation that throws. (4) A callback or reactive style (the AWS Java event stream handlers).

**What was compared.** The Swift OpenAPI runtime makes every body an `HTTPBody` (an `AsyncSequence` of chunks) and says transports need no extra support, and progenitor makes the stream the only form: option 2 would break every custom transport in twelve languages. Guzzle says streaming "must be implemented by the HTTP handler used by a client" and PSR-18 cannot express it, so a transport has to opt in. The AWS Java handlers are a reactive adapter, not a base. The full table of about two dozen SDKs and generators, with sources, is in [docs/design/streaming.md](design/streaming.md).

**Decision.** The transport gets one new method, `sendStreaming` in the language's casing, that returns the status, the headers and a body that has not been read. Its default implementation throws the language's built-in unsupported error with a message that names the transport, so a transport someone injected keeps working for buffered calls and a streaming call on it fails clearly instead of falling back to buffering. A language whose interfaces cannot carry a default method (Go, PHP) reaches the same behaviour with a second interface that the SDK checks at call time. The buffered `sendRequest` is unchanged.

**Consequences.** Retries before the first body byte, redirects, authentication refresh, redaction and the error contract run in the SDK on top of the new method, so a caller keeps them. A transport that does not implement the method fails binary operations too (D119). Supersedes the part of F837 that deferred the transport contract.

## D119: Binary responses are streams in all twelve SDKs

**Context.** Today the shape of a binary response differs: java, csharp and ruby return an object that looks like a stream but is memory-backed, and the other nine return bytes in memory. Either way the whole body is read before the caller sees it, so a large download can exhaust the memory of the caller's process ([#114](https://github.com/mridang/kaminoid/issues/114), findings F837 and F332).

**Options considered.** (1) Bytes in the base method and a stream only in a separate method. (2) A stream in the base method in all twelve, with a helper to read it all. (3) Leave the three different shapes.

**What was compared.** Stainless-generated OpenAI and Anthropic SDKs return a buffered result and offer a separate streaming call; the Swift runtime and progenitor make the stream the only form; Go's `net/http` hands out a `Body` the caller must close. The earlier proposals recommended option 1 because it matches the Stainless pattern and breaks three languages instead of nine. The owner weighed that against memory safety: with option 1 the easy call is the unsafe one.

**Decision.** Option 2. An operation whose success response is binary (`application/octet-stream`, an image, `type: string, format: binary`, any binary media type) returns a byte-stream carrier (`ByteStream`) in every language. The carrier has the status code, the lower-cased headers, an idempotent `close()` and a read-all helper for the caller who wants the bytes in memory. There is no second `Stream` method for a binary operation. JSON and text responses stay buffered. The carrier per language is in [docs/design/streaming.md](design/streaming.md) section 6.1.

**Consequences.** A breaking change for all twelve, which is allowed before the first release: java, csharp and ruby change the type they return and the other nine change from bytes to a stream. A caller that wants the old behaviour calls the read-all helper. A transport that does not implement the streaming method (D118) fails binary operations with the clear unsupported error. This replaces the recommendation of the earlier drafts (bytes in the base method).

## D120: JSON Lines and server-sent events get a `<op>Stream` method that returns a typed sequence of items

**Context.** Specifications that describe an endless or very long response (`text/event-stream`, `application/x-ndjson`, `application/jsonl`) are generated as an operation that reads the whole body, which never ends for an event feed ([#114](https://github.com/mridang/kaminoid/issues/114), [#71](https://github.com/mridang/kaminoid/issues/71), [#72](https://github.com/mridang/kaminoid/issues/72)).

**Options considered.** (1) A generator option or a vendor extension that switches streaming on. (2) A method chosen by a request parameter such as `stream: true` (Speakeasy fragments, Fern `stream-condition`). (3) A method generated from the response media type alone.

**What was compared.** The content type is the signal in ogen, the Swift runtime, Speakeasy, Fern (auto-detected since February 2026), liblab and APIMatic; no vendor needs a switch except for a mixed endpoint. OpenAPI 3.2 added `itemSchema` for sequential types. Stock openapi-generator has no streaming support at all. The existing decision to decline opt-in feature flags (#131) points at option 3.

**Decision.** Option 3, with no rollout flag. For a JSON Lines or SSE success response the generator adds `<op>Stream`, which returns the language's lazy sequence of items: the schema type `T` for JSON Lines and `ServerSentEvent<T>` (with `id`, `event`, `data`, `retry`) for SSE. Such an operation has no buffered method, unless the success response also declares a JSON or binary media type: then the operation gets both methods, the buffered one for the other media type (it does not ask for the stream) and `<op>Stream` for the events. TypeScript returns `SseStream<T> extends AsyncIterable<ServerSentEvent<T>>` with an idempotent `close()`; Java returns `SseStream<T> extends Iterator<ServerSentEvent<T>>, AutoCloseable` with an idempotent `close()` and `asPublisher()`; the carriers of the other ten are in [docs/design/streaming.md](design/streaming.md) section 6.1. The schema is read per version: in OpenAPI 3.0 and 3.1 `schema` is the item (JSON Lines) or the `data` payload (SSE), in 3.2 `itemSchema` is the item (for SSE the event envelope with `contentSchema` on `data`), and the registered extension `x-oai-itemSchema` is accepted as an input by the Java detector and never by a template. `application/json-seq` stays excluded. An operation that is streamed is never also given a paged method (D123).

**Consequences.** The surface of every SDK grows by a small family of stream types and `ServerSentEvent`. `OnlyAllowJsonRule` must keep the streaming media types. An endpoint that returns JSON or a stream depending on a request parameter is not covered in v1.

## D121: Streams share one set of lifecycle rules

**Context.** A stream outlives the call that opened it, so the buffered rules for timeouts, retries, closing and uploads do not carry over unchanged.

**Options considered.** For the timeout: keep the end-to-end timeout over the body, or split it. For errors: reuse the network error or add a class. For closing the client: wait for open streams or cancel them. For uploads: native stream types with a native replay rule, or one small wrapper.

**What was compared.** Go's `Client.Timeout` "will interrupt reading of the Response.Body", .NET's `ResponseHeadersRead` bounds only the headers, Anthropic exposes a per-read timeout, Guzzle has `read_timeout` and APIMatic has a 60 second stream read timeout: an end-to-end timeout cannot apply to a body. Stainless, Anthropic, ogen and Speakeasy close the response when the consumer stops early. The Swift runtime's `HTTPBody` has the same replayable-or-single-use pair this design adopts for uploads. Go 1.27 drains an HTTP/1 body on `Close()`, which an endless feed would never finish.

**Decision.** (1) Stopping early releases the connection, even when the consumer never reads to the end. (2) `close()` is idempotent in every language. (3) There is one `StreamException`, a subclass of the SDK's network error, for a failure after the headers (a reset, a body that ends short); an idle timeout stays the network timeout error and a decode failure stays the serialization error. (4) The call timeout covers dial, TLS, send, the wait for the headers, redirects and retry waits and stops at the headers; an idle timeout bounds the gap between two reads of the body, 60 seconds by default for every kind, `0` or none turns it off, and an SSE comment line counts as activity. (5) Nothing is retried after the first body byte has been handed to the caller. (6) An upload takes a `BodySource`, replayable (bytes, a file or path, a factory that opens a fresh stream) or single use (a stream handed over); a single-use body is never buffered and never retried, and a 307 or 308 is refused for it. (7) `client.close()` cancels the streams that are open, where it used to finish what is running; requests in flight that are not streams still finish, and the Go stream `Close()` cancels the context before it closes the body.

**Consequences.** The sentence about closing a client in [The client](how-it-works.md#the-client) gains an exception for open streams when this is built. `StreamException` is one new public class in each SDK. A 60 second idle default means a quiet feed needs a heartbeat or a larger setting.

## D122: Server-sent events reconnect on a GET, end on a terminator, and raise in-band errors

**Context.** A server-sent event feed can drop, can end with a marker value, and can report a failure as an event after the status line already said 200.

**Options considered.** For reconnect: automatic by default (browsers, ogen, go-sse), opt-in (Fern `resumable`, Ktor), never (OpenAI, Anthropic, httpx-sse, the .NET parser, the Swift runtime). For the end marker: hard-coded (OpenAI's `[DONE]`), a spec setting (Speakeasy, Fern, APIMatic), a generator option, nothing. For an error event: deliver it as an item (Anthropic's wire design) or raise it (the OpenAI Python SDK raises on an `error` payload).

**What was compared.** The WHATWG text reconnects on a network error, sends `Last-Event-ID` when the last id is not empty and stops on a 204 or a non-`text/event-stream` response. Replaying a request that has a body is the hazard, which is why Fern's switch is off by default. The 2025 and 2026 releases add parser cases: a comment line must not crash the stream, LF, CR and CRLF all end a line, an event with an id and no data is not dispatched but records the id. Details and sources: [docs/design/streaming.md](design/streaming.md) sections 11, 12 and 16.

**Decision.** Reconnect is off for a request that has a body, and for a GET it gives up after five consecutive failures without an event; both can be changed by the caller. Each reconnect is a fresh request that sends `Last-Event-ID`. The terminator is a generator option, default none, and the terminator value ends the stream and is not delivered. An in-band event named `error` raises the SDK's API error (the response status, the event data as the body) and is not reconnected; any other event is an item. The parser follows the WHATWG grammar and the test table includes comments and heartbeats, the three line endings and the id-only event.

**Consequences.** The GET default is the more eager end of the field (Fern ships it off), which the owner may revisit. A feed that sends no heartbeat is cut by the 60 second idle timeout (D121) and reconnects.

## D123: A paged operation gets a `<op>Pages` method that returns a paginator

**Context.** None of the twelve SDKs helps with a paged list: the caller reads the next-page token, offset or `Link` header from each response and writes the loop again ([#163](https://github.com/mridang/kaminoid/issues/163)). F1100 (java) and the C# note already say that pagination, when added, is a separate additive method and never a change to the return type of the existing one.

**Options considered.** (A) The existing method returns a page object. (B) A new method returns only an item sequence. (C) A new method returns a paginator with an item view and a page view. (D) An explicit cursor object. (E) Callbacks. (F) Reactive publishers. (G) Eager collect-all.

**What was compared.** Mature SDKs split into two families that both offer both views: AWS makes the page primary with item helpers, and Stripe, OpenAI, Anthropic, Azure, Octokit and Fern make the item primary with a page escape hatch; Google does both through one object. Each one uses the language's own sequence protocol, makes laziness free and treats page size and a total cap as different knobs; Stripe forces a limit on its collect-all. AWS Go and Soto stop on a repeated token, silently. The table of about two dozen SDKs and generators with sources is in [docs/design/pagination.md](design/pagination.md).

**Decision.** Option C. For each paged operation the generator adds `<operation>Pages` (C# `<Operation>PagesAsync`) with the same parameters in the same order as the base method; it returns a paginator with `items()` and `pages()` and no page wrapper as the primary type, and `pages()` yields a `Page<T>` value (items, next cursor, the same result `...WithHttpInfo` returns). The method makes no request until the first read, and each page is an ordinary buffered call with every retry, timeout, redirect, authentication and redaction rule. The cursor type follows the request parameter. A failed page raises the SDK error after the earlier items were delivered. A cursor equal to the one just sent, or an offset that did not advance, raises a new `PaginationException`, a direct child of the SDK's root error. There is no `maxItems` and no collect-all in v1. Iterating again restarts from the starting position. Elixir raises on a failed page instead of returning a tuple. Supersedes F1100 in its first form and the C# "Batch 7 follow-up" note.

**Consequences.** The base methods and the transport do not change, so this is additive. Each SDK gains `Paginator`, `Page` and `PaginationException`. Resuming is passing the next cursor as the starting parameter, with no separate resume API.

## D124: Pagination is detected conservatively, with vendor extensions as hints and an override

**Context.** An OpenAPI document has no pagination keyword, and the repository forbids a template to read a spec-sourced `x-*` key, forbids client-side validation and says an ambiguous spec must leave the manual call ([#163](https://github.com/mridang/kaminoid/issues/163)).

**Options considered.** A vendor extension read by the generator (Speakeasy, Fern, Stainless, Kiota), a service-model trait (Smithy), a structural convention (Google AIP-158), the run-time `Link` header (Octokit), conservative inference with an override (the Spring option `autoXSpringPaginated` is the only precedent in openapi-generator).

**What was compared.** Nobody infers freely: Stainless, Speakeasy, Fern, liblab and APIMatic all need a declaration, and Stainless's id cursor silently ends when the last item has no `id`, which is the failure #163 forbids. OpenAPI 3.2 added no pagination keyword. In 2026 Fern and Speakeasy added next-URL pagination, HTTP QUERY became RFC 10008, and nobody added inference. See [docs/design/pagination.md](design/pagination.md) sections 4, 7 and 9.

**Decision.** Detection is a Java rule in the shared generator that computes a generator-owned model; templates never read an `x-*` key. An operation is eligible only when it is a GET with one 2xx JSON response, exactly one array property, exactly one matching style and exactly one candidate each for the request and the response parameter; otherwise it gets no paged method and the generation log says why. Tiers 1 (token cursor) and 3 (`Link` header, RFC 8288, same origin only) ship first. Tiers 2 (id cursor with `has_more`), 4 (offset or page number) and 5 (next URL in the body) come later behind the explicit override. The Java generator reads `x-ms-pageable`, `x-fern-pagination`, `x-speakeasy-pagination`, `x-stainless-pagination-property`, `x-liblab-pagination`, APIMatic `x-pagination` and `x-dropshot-pagination` as hints, and a generator option overrides a hint and inference, for one operation or for the whole feature. A cursor in a POST body and a cursor in a response header other than `Link` are out of v1; HTTP QUERY (RFC 10008) is the later path for a read-only search with a body.

**Consequences.** Inference leaves some real paged operations manual, and the override and the hints exist for them. The generation log names every operation that was skipped. Link-header support needs an RFC 8288 parser and an origin check. A paged test fixture is an open item: whether the Chasm mock can answer a different page per cursor is not settled, and Go can use the in-memory test server of Go 1.27.

## D125: How binary streams were built in each language

**Context.** The first capability of D118 to D121 (the transport method, binary responses as streams, the idle timeout and `StreamException`) was built in all twelve SDKs, and the design left some points open or wrong for a given language.

**Decision.** (1) The transport returns a non-2xx response unthrown with its body open; the operation layer reads up to 64 KiB, closes it and raises the typed error, because the error schemas live there. Languages whose retry loop is in the operation layer (go, python, dart, rust, swift, elixir) run the retry and the 401 replay there and keep the transport call single shot; the others retry in the transport. (2) The unsupported error is the language's own: `UnsupportedOperationException` (java, kotlin), `NotSupportedException` (csharp), `BadMethodCallException` (php), `NotImplementedException` (python, ruby), `TypeError` (node), a `RuntimeError` (elixir), an `Unsupported` I/O error (rust), the sentinel `ErrStreamingUnsupported` (go), `UnsupportedError` (dart) and the new case `ConfigurationException.unsupported` (swift). Go, PHP, Python and Dart use a second interface or protocol checked at call time, because a structurally matched or `implements` class inherits no default method. (3) `idleTimeout` is a transport option in milliseconds, default 60000, `0` or none disables it, and a negative value is refused. In Rust it is applied per read by the SDK, not with the reqwest `read_timeout`, because that setting is client wide and would also bound the header wait. (4) The error class is spelled in the language's own idiom (`StreamException`, `StreamException`) and is a child of the network error with status 0. (5) `client.close()` cancels open streams and the next read raises the closed-client error; a stream whose headers arrive after the close is closed at once. (6) Compression: a stream call decodes gzip and deflate incrementally; where the platform cannot decode br or zstd incrementally or hides the decoder (php, ruby, elixir, swift, rust) the call asks for `identity` or `gzip, deflate` only. (7) Python's floor for urllib3 is 2.2.0, because the body is read with `read1`. (8) Rust does not enable the reqwest `stream` feature and does not use `async-compression`; `Response::chunk()` is enough, and its dependencies are `bytes`, `futures-core` and `futures-util`. (9) A .NET response drains up to 1 MiB for about 2 seconds on dispose, so the C# stream drops the connection with a cancelled read. (10) Elixir has no flow control with Req 0.5 (`into: :self`); Req 0.8 `Req.stream/4` would fix it and its use is confined to one module.

**Consequences.** The design page keeps the original signatures; this row is where the built shape differs. Nothing here is a new public concept beyond the names in D118 to D121.

## D126: JSON Lines and server-sent events as built

**Decision.** (1) The operation call sends the first request, so a first-request failure (typed error, wrong content type) is raised from `<op>Stream` itself. (2) A clean end of an event stream counts as a failure against `maxReconnects`, and a `StreamException` is raised when the budget is spent; with `maxReconnects` 0 (the default for a request with a body) a clean end just ends the stream. (3) Each reconnect is a fresh call through the SDK pipeline, so the call hook runs again and headers and authentication are rebuilt; `Last-Event-ID` is sent only when it is not empty. (4) The wait before a reconnect is the server `retry` value, else `Retry-After` on 429, 502, 503 and 504, else `reconnectDelay` doubling to 30 seconds with up to 25 percent jitter, computed by a pure function so tests never sleep. (5) A final line cut off by the end of the connection is dropped for server-sent events and decoded for JSON Lines. (6) A corrupt compressed stream raises the API error with the real status and the decoder error as its cause. (7) The parser is one table of raw inputs run in every language, in a mirror test of its source file (one new test file per language, as the design recommended). (8) The Rust parser decodes compressed bodies incrementally with the push decoders already in the manifest. (9) Swift decodes through URLSession; on Apple a corrupt compressed body reaches the SDK undecoded, so the corrupt-stream test runs on Linux only. (10) `StreamOptions` is a trailing argument of the stream method, except in Go (call options), Elixir (keyword list), Node (it extends the request options) and PHP, where a JSON Lines stream is a bare generator. (11) The generator option `sseTerminator` is validated to printable ASCII without quotes, backslashes, braces, `$` and `#`.

**Consequences.** The carriers that cannot be a language's own lazy protocol (Kotlin `Flow`, Ruby `Enumerator::Lazy`) are plain classes with `items()` or `lazy`.

## D127: Uploads as built

**Decision.** (1) `BodySource` is replayable (`of` bytes, `ofFile`, `fromFactory` or `fromSupplier`) or single use (`once`), with the constructors spelled in each language's idiom and accepting its native stream types. (2) A known length sends `Content-Length` and an unknown length is chunked; a length of 0 sends no body. (3) Any redirect that would keep the body (307 and 308, and 301 and 302 for a method other than POST) is refused for a single-use body with `Refusing to replay a streamed request body`; nothing is buffered. (4) A 401 replay needs a replayable body. (5) The SDK closes the streams it opens from a file or a factory and never the stream the caller passed. (6) An event stream request with a single-use body is never reconnected. (7) Multipart parts stayed buffered until D234, which streams a multipart file part from a `BodySource`. (8) The Dart browser transport buffers request bodies and has no file path.

## D128: Pagination as built

**Decision.** (1) Tiers 1 (token cursor) and 3 (`Link` header) are inferred; tiers 2, 4 and 5 are not shipped, because the id cursor and offset styles have weak inference (an item without an id, a short page against the end) and a next URL has no inferable name; they stay reachable through the override. Ids pagination004, 005, 006 and 029 are therefore not in the catalogue. (2) The override is the generator option `paginationOverrides` (a JSON map from `operationId` to `none` or to `{style, requestParam, responseProperty, itemsProperty}`) and `pagination=off` turns the feature off. (3) Vendor hints are read by the Java detector for `x-fern-pagination` (cursor form) and `x-speakeasy-pagination` (type cursor); any other style is ignored with a log line, and the order is override, then hint, then inference. (4) The request and the response cursor must both be strings or both integers, and an operation with its own servers is not paged. (5) `Paginator` and `Page` carry the cursor type as a second type parameter in the typed languages (`Void` or `Unit` or `never` for a `Link` list), and Rust and Go name the body type or erase it. (6) A repeated cursor, a `Link` back to the page just read or a cross-origin `Link` delivers the page it came with and raises `PaginationException` on the next read. (7) Pagination id 021 reads "A page that does not decode on a later page fails with the serialization error after the earlier items were delivered", because an unknown enum value on a later page fails the decode with the serialization error in every SDK (D200). (8) A `Link` page goes through a private `<op>Page` method that takes the page URL. (9) The test fixture is an in-process stateful server in the test templates of every language (Chasm cannot answer per cursor); Go does not need Go 1.27 for it.

## D129: Pagination tiers 2, 4 and 5 as built

**Decision.** The four styles that D128 left out are built in all twelve SDKs, behind the same inference, override and vendor hint rules as tiers 1 and 3. (1) An id cursor (tier 2) is a query parameter named `starting_after`, `after_id` or `after` with a boolean `has_more` and a string `last_id` or `next_cursor` on the page; the list ends when `has_more` is false. (2) An offset (tier 4) is an `offset` query parameter with a `limit`, and a page number (tier 4) is a `page` query parameter with `per_page`, `page_size`, `size` or `limit`; the next offset is the offset sent plus the items received, the next page is the page sent plus one, and both end on an empty page or when a declared `has_more` is false. Offsets and page numbers are 32-bit integers. (3) A next URL in the body (tier 5) is a string property named `next_url`, `next_uri`, `nextlink` or `next_link`, optional or nullable, on an operation with no cursor parameter; the URL is followed only within the origin of the client, as a `Link` list is. A property that only has `format: uri` is not enough to page an operation, because response models carry such fields for other reasons (the petstore `getNativeValues` response shows it), so the name is required; an override names the property explicitly. (4) An operation that matches more than one style is ambiguous and keeps only its plain method. (5) The override option accepts the styles `token`, `link`, `id`, `offset`, `page` and `body`, and an optional `hasMoreProperty` key. The detector and the wire behaviour are the same in every language; each language's paginator reads the same fields.

**Consequences.** The catalogue ids pagination004, 005, 006 and 029 are covered by one test per language on the petstore operations `listPetOffsets`, `listPetPageNumbers`, `listPetsAfter` and `listPetNextUrl`, with the fake transport. The design page section 4.2 is the source of the detection rules. D128 stands for tier 1 and tier 3 and is superseded for tiers 2, 4 and 5 only.


## D130: A date is a calendar date type in Go

**Decision.** In Go a `format: date` value is `civil.Date` from `cloud.google.com/go/civil`, in every position: a path, query, header or cookie parameter, a form field, an option, a model field and an array of dates. Its text form is `YYYY-MM-DD` both ways. Decoding refuses a value that is not a real calendar date, such as `2024-02-30`, with the SDK's `SerializationException`, and a required date path parameter that is left at its zero value is refused as a missing parameter before anything is sent. `civil` has no clock and no location, so a date never shifts with the time zone of the machine that sends it.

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

**Consequences.** Go, Rust, Dart, PHP and Elixir change the public type of a decimal field and parameter from a float to the decimal type, and Node's `Decimal` changes from a branded string to the decimal.js class; these are breaking changes for those SDKs. A value the decimal type cannot hold fails the decode with the `SerializationException` instead of being rounded (C# and Rust about 28 digits, Swift 38). Ruby and Dart keep no trailing zero, so `12.50` is written back as `12.5`. A bare `type: number` with no format is unchanged (D83).

## D136: Rust operations return a typed error enum

**Decision.** Every Rust operation, its `_with_http_info` variant, its `_stream` method and the pages of its paginator return `Result<T, <crate>::Error>`. `Error` is a `#[non_exhaustive]` enum with one variant per error kind the other eleven SDKs raise: a variant for each named HTTP status (`NotFound`, `TooManyRequests` and so on), `Client` and `Server` for any other 4xx and 5xx, `Api` for any other status, `Network`, `NetworkTimeout` and `Stream` for a failure with no response, `Serialization`, `Pagination`, `Configuration` and the three OAuth2 errors, one variant per error schema the API declares, and `Other(Box<dyn std::error::Error + Send + Sync>)` for anything else, such as an error a custom transport returns. It implements `std::error::Error` and `Display`, so `?` works into a boxed error or any error type with a `From`, and `api_error()` returns the `ApiException` of any HTTP failure. This matches the AWS SDK for Rust, progenitor, async-openai, octocrab and async-stripe (#113, owner decision).

**Consequences.** This is a breaking change for the Rust SDK: code that downcast the boxed error now matches the variant instead, and the `ErrorExt` helpers and the source-chain walk that the generated `SKILLS.md` used to show are gone. Each variant boxes its error so that a `Result` stays small. The items of a byte, JSON Lines or event stream still fail with a boxed error, because they are read after the operation has returned; `Error::from` sorts one into its variant.

## D137: The timeout is one deadline for the whole call, 60 seconds by default

**Decision.** The `timeout` on each operation's existing per-call options object and the `timeout` of the transport options are one end-to-end deadline that covers connecting, TLS, every redirect hop, the retries and the whole body read of a buffered call; the per-call value replaces the transport one for that call. Python and Ruby used to apply the budget to each socket read, so a server that trickled the body could hold a call far past it: Python now resets the socket timeout to what remains of the budget before every read of the body, and Ruby bounds each hop with one deadline on top of the socket timeouts. The default goes from 10 to 60 seconds, so an ordinary upload or download no longer needs a second client (#116, owner decision).

**Consequences.** A call that used to fail after 10 seconds now waits up to 60; set the transport `timeout` to keep the old budget. No method gained a parameter. Streamed calls keep D121: their timeout stops at the response headers and the idle timeout bounds the body.

## D138: A maximum response size on the default HTTP client

**Decision.** The transport options of the default HTTP client take `maxResponseBytes` (`max_response_bytes` in Python, Ruby, Rust and Elixir, `MaxResponseBytes` in C# and Go). It is off by default. When it is set, the default client counts every buffered response body it reads, a success or an error body, both on the wire and after decompression, and stops reading and decoding as soon as the count passes the limit, so neither a large body nor a decompression bomb is read into memory. The call then fails with `ResponseTooLargeException` (`ResponseTooLargeException` where the SDK's errors end in Exception), an `ApiException` that carries the response's status and headers and the limit, and is never retried. The option belongs to the transport, not to the API client or to an operation, because it says how bytes travel, like the timeout and the proxy (#112, owner decision).

**Consequences.** Nothing changes until a caller sets the option. Streamed responses are read by the caller and are not counted, and a custom `ApiClient` is untouched. PHP and Elixir decode zstd, and PHP Brotli, a few bytes at a time, and Elixir counts a Brotli body's output each time the decoder hands it over, at most one Brotli window (#186); Node and Swift count the decoded bytes, because `fetch` and `URLSession` decompress before the SDK sees the body, and check the wire size through `Content-Length`.

## D139: Object-valued query and header parameters follow their style

**Decision.** A query or header parameter whose value is an object, a generated model or a map, is written by its wire names as the OpenAPI style rules say, in all twelve SDKs: `form` with `explode: true` sends one `key=value` query entry per property (`breed=lab&min_age=3`), `form` with `explode: false` sends one entry under the parameter's name with keys and values joined by commas (`criteriaCsv=breed,lab,min_age,3`), and `simple`, the header style, sends `breed,lab,min_age,3`. A model's properties keep their declaration order and an unset property is left out; a map's entries are written in the map's own order (sorted where the language's map has no order) and a `null` entry is left out. A property that is itself an object has no form in these styles and fails with the SDK's `SerializationException` before anything is sent. The wire forms are the ones the OpenAPI specification defines, so nothing had to be chosen (#109).

**Consequences.** A model passed as a query or header parameter was already expanded in every SDK (D47); C# and PHP now expand a dictionary, a `\Ds\Map` or an associative array the same way, where they used to write it as one opaque value. `deepObject` and `content` parameters are unchanged.

## D140: The OpenID Connect authenticator sends a nonce and checks the id_token claims

**Decision.** Every authorization URL the OpenID Connect authenticator builds carries a fresh `nonce`, in all twelve SDKs. On the code exchange the authenticator reads the `id_token` of the token response and checks its claims before it keeps the new session: the `nonce` must be the one of the authorization URL, `iss` must equal the `issuer` of the discovery document, `aud` must contain the client id, and `exp` must not have passed, allowing 60 seconds of clock skew. A token that fails a check, or that cannot be decoded, fails the exchange with the SDK's OAuth2 token error (`OAuth2TokenException`, or `OAuth2TokenException` where errors end in Exception), and the previous session is kept. The payload is decoded with base64url and JSON only; no JWT library is added (#110, owner decision).

**Consequences.** The signature of the `id_token` is not verified. This is a known limitation: the claims are checked, but a token forged by someone who can answer in place of the token endpoint would not be detected. Signature checking can be added later without changing the public API, because the discovery document already names the provider's keys in `jwks_uri`. A token response without an `id_token` is not checked, and the nonce is not checked when the exchange follows no authorization URL built by the same authenticator. The plain OAuth2 authorization-code authenticator sends no nonce, as before.

## D141: One call hook around every operation, with OpenTelemetry as an optional adapter

**Decision.** Every SDK has one small call hook, set on the configuration (and on the client builder) and unset by default, so a client without one behaves exactly as before. It is called once per operation call with the operation id exactly as the specification writes it, the upper-case method, the URL template, the URL without its query string and fragment, and the server address. It runs after the headers are final (defaults, authentication and trace context included), so it can add, replace or read any of them, and the headers it sets are on every send of the call. After the call its observer gets the status, the lower-cased response headers and the very error the caller receives, or status 0 and no headers when no response arrived. It runs once per call, not once per attempt: a call that the transport retries, or replays after a 401, starts and finishes the hook once. An error from the start of the hook reaches the caller and nothing is sent; an error from its observer is swallowed. Hooks combine with a chain that starts them in order and finishes them in reverse. When a later hook of a chain refuses the call, the observers that already started are finished in reverse with status 0, no headers, the refusal and a zero duration, because the call never began, and the caller receives the same error (#630). The SDK core takes no OpenTelemetry dependency. Java, Kotlin, C#, PHP, Python, Node, Go and Rust ship an optional OpenTelemetry adapter built on the OpenTelemetry API package (C# on the base class library's `ActivitySource` and `Meter`), and Ruby, Elixir, Dart and Swift, whose OpenTelemetry metrics API is not stable or cannot be an optional dependency, get the hook and a README recipe that is tested like code. The adapter and the recipe write the trace headers with the propagator they were given, or else the one the application configured (D1030), and record the same span (named with the operation id, kind client), the request count `http.client.request.count` and the duration histogram `http.client.request.duration` in seconds, with `http.request.method`, `url.template`, `server.address`, `http.response.status_code` and `error.type` (#158 and #108, owner decision).

**Consequences.** Nothing changes for a caller that sets no hook. The hook runs above the transport, so it also fires with a caller-supplied HTTP client, and it sees the operation name that a transport wrapper cannot. A cancelled call reaches `finish` with the cancellation error in every SDK (D202). The documented recipe of wrapping the transport stays available for a custom transport.

## D142: Specification warnings, lenient by default with an optional strict flag

**Decision.** Every run has a warning pass in the shared normaliser. It logs each `$ref` that does not resolve inside the document (a dangling reference, or a reference that is not a local JSON pointer) and each construct the generators ignore (callbacks, webhooks, Link Objects, the `xml` object, and the JSON Schema keywords the generators read and ignore, such as `not`, `if`/`then`/`else` and `patternProperties`), with the JSON pointer of the place where it was found. The default stays lenient: the run logs the warnings and carries on, because accepting an imperfect specification is a deliberate strength. Setting the system property `strictSpec` to `true` fails the run on any warning, after all of them have been logged. The generator does not stop on the first problem the way ogen does, and it leaves the messages of swagger-parser as they are (#139, owner decision).

**Consequences.** A specification that generated before still generates, with the same output, unless `strictSpec` is set. In strict mode a specification that uses an ignored keyword or construct, or holds a dangling reference, fails instead of generating a client that silently leaves it out.

**Where it runs.** Both normalisers run the pass, the default one included, so every run logs the warnings with the pointers of the specification. The stock generator logs what a normaliser throws and carries on, so the shared generator reads the result after the normaliser and fails the run there when `strictSpec` is set (#558).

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

**Decision.** A 3.2 document's `$self` sets the base URI that its relative references resolve against. A relative `$self` is first resolved against the location the document was read from, as the specification says; an absolute one is used as written. A reference whose target is the document itself (its `$self` URI with a fragment) becomes a local reference, and every other relative reference is written as an absolute location against that base. The stock reader then gets no base, so a remote `$self` never causes the document's own `#/...` references to be fetched (a parse of a remote-`$self` document took 46-88 s before). Without `$self` the location the document was read from stays the base (#51).

**Consequences.** A document that moves its base with `$self` resolves its external references from the declared place. An external reference is inlined by swagger-parser's 3.1 reader, exactly as in a 3.1 document.

**Other documents.** An object of another document that is not a schema (a path item, a response, a parameter, a media type) is copied to where the entry document references it before the 3.2 constructs are converted, so a `query` operation or an `itemSchema` in it is generated like one of the document itself (`ExternalObjects`, #555). A schema is still inlined as in a 3.1 document. The values of a discriminator `mapping` resolve against `$self` like a `$ref`; a bare schema name stays a name (#551).

## D152: A JSON Schema dialect other than the OpenAPI one is read as the OpenAPI dialect, with a warning

**Decision.** The schemas are read in the OpenAPI dialect, which extends JSON Schema 2020-12. `jsonSchemaDialect` and a schema's `$schema` are accepted silently when they name the OpenAPI 3.1 or 3.2 dialect (`https://spec.openapis.org/oas/3.1/dialect/...`, `https://spec.openapis.org/oas/3.2/dialect/...`) or JSON Schema 2020-12 (`https://json-schema.org/draft/2020-12/schema`). Any other dialect, such as draft-07, is reported by the specification warning pass (D142) with its JSON pointer, and its schemas are still read as the OpenAPI dialect; with `strictSpec` set the run fails instead. Rewriting older dialects keyword by keyword was declined: the keywords whose meaning changed between drafts (`items` as an array, `dependencies`, `$recursiveRef`) are the ones the generators do not use (#52).

**Consequences.** Nothing changes for a document in the OpenAPI dialect. A document in another dialect generates as before and now says so.

## D153: A named server is found by its name

**Decision.** An OpenAPI 3.2 Server Object's `name` is kept on the generated server configuration in all twelve SDKs, and the list of servers can be searched by it: java and kotlin `Servers.byName`, csharp `Servers.ByName`, php `Servers::byName`, python `servers.by_name`, ruby `Servers.by_name`, node `Servers.byName`, dart `serverByName`, go `ServerByName`, rust `servers::by_name`, swift `Servers.byName` and elixir `Servers.by_name/1`. A name that no server has fails with the error each SDK already raises for a server variable outside its enum, or its argument error where that one is specific to variables: `IllegalArgumentException`, `ArgumentException`, `\InvalidArgumentException`, `ValueError`, `ArgumentError`, `TypeError`, go's sentinel `ErrUnknownServer`, rust's `ConfigurationException::InvalidArgument` and swift's `ConfigurationException.invalidArgument`, with the message `Unknown server name '<name>'. Known names: [<a>, <b>]`. A server without a name has no name: null where the language has it, the empty string in dart, go, rust and swift, which use the empty string for an absent description too. The index constants stay, so nothing existing changes; the name is additive (a new accessor, a new optional constructor argument, `NewNamedServerConfiguration` in go and `with_name` in rust, whose constructors take no optional arguments). Only the document's top-level servers are searched; a path-level or operation-level server is chosen through its operation, as before (#55).

**Consequences.** A 3.0 or 3.1 document has no server names, so every lookup fails and lists no names. Rust and swift reuse their argument error instead of adding a variant, because a new variant would break an exhaustive match in callers' code.

## D154: A reusable Media Type Object is inlined where it is referenced

**Decision.** A `$ref` to `#/components/mediaTypes/<name>` in a request body, a response, a parameter or a header is replaced by a copy of the Media Type Object it names (following a chain of such references), and `components.mediaTypes` is then removed. The operation generates exactly what the inline object generates (#57).

**Consequences.** A reference to a media type that does not exist is left in place and the 3.1 reader reports it.

## D155: A path item's summary and description document its operations

**Decision.** A Path Item Object's `summary` and `description` are the summary and description of each operation under it that has none of its own; an operation's own text wins. A path item that is a `$ref` (to `components.pathItems` or another path) is inlined first, with the referencing item's own fields winning over the target's, so its text reaches the operations the same way. An operation reached through a reusable path item is generated exactly as the same operation written under `paths`: the early rules that give a streamed response its item schema and a tuple its model read `components.pathItems` too (#714). A path item that refers to a path item that is itself a reference is followed to the end of the chain, the nearer item's fields winning at each hop; a chain that comes back to itself is skipped with a warning (#741). No template changes: every SDK already prints the operation summary and description in its generated documentation (#58).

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

A parameter that uses `content` keeps the examples written beside it in the same way (#559).

## D159: A QUERY operation is generated like any other operation

**Decision.** An operation declared under a 3.2 path item's `query` field is generated in all twelve SDKs as an ordinary operation sent with the method `QUERY`, with its request body, parameters, responses and documentation. The parsed model has a field for the eight methods of OpenAPI 3.1 only, so the 3.2 loader (D150) moves the operation (under `paths` and `webhooks`; a reusable `components.pathItems` entry is copied only where a path references it) into a path item of its own, keyed by the path and the method, which carries a copy of the path item's summary, description, servers and parameters; the shared generator reads the method from the operation and the path from the key, so nothing of the internal key reaches an SDK. Every transport already sends a custom method with its body, and QUERY is safe and idempotent in all twelve (RFC 10008): a connection that drops before a response is retried for QUERY as for GET (go was missing QUERY in its idempotent set and now has it). The normaliser's method filter matches the operation as `query` (#60).

**Consequences.** The petstore stays a 3.1 document, so the operation is generated from the 3.2 fixture by the 3.2 unit test; the transport behaviour is covered by the existing tests `misc041` (a custom method keeps its body) and `misc161` (QUERY is retried after a dropped connection) in all twelve.

**Paths and filters.** A path item that references another path gets that path's QUERY and additional operations too, and a copied operation whose `operationId` is taken is named after its path and method, as in `findQuery` (#556). `FILTER` and `FILTER_PATHS` match the declared method and the path, so `FILTER=method:query` keeps the QUERY operations and `method:post` does not (#557).

## D160: A custom method in `additionalOperations` is generated with its name

**Decision.** Each entry of a 3.2 path item's `additionalOperations` is generated in all twelve SDKs as an operation sent with exactly the method name written as its key, through the same mechanism as QUERY (D159). The name must be upper-case letters, digits and underscores starting with a letter, such as `LINK` or `PURGE`: Ruby and Elixir write the method as a bare symbol or atom, and Faraday, Elixir's transport and the Fetch standard upper-case or normalise what they are given, so a method outside that set could not be sent byte for byte in every language. A key outside it (`purge`, `M-SEARCH`), and a key that names a method the path item has a field for (`POST`, `QUERY`, in any case, which the specification forbids), is left out and reported by the specification warning pass (D142) with its JSON pointer; with `strictSpec` set the run fails instead (#61).

**Consequences.** A spec with a lower-case or hyphenated custom method generates every other operation and tells the user which one was dropped and why.

## D161: A querystring parameter with form content is an exploded form query parameter

**Decision.** A 3.2 parameter `in: querystring` whose `content` is `application/x-www-form-urlencoded` is generated in all twelve SDKs as one argument of the content's schema (a model or a map), and its value is written as the whole query string: each property becomes a `name=value` pair in declaration order, form-encoded, nulls left out, a nested object refused with the serialization error. That is byte for byte the exploded form style of an object query parameter (D139), so the 3.2 loader rewrites the parameter into exactly that (`in: query`, `style: form`, `explode: true`, the content's schema as its `schema`) and every SDK reuses the encoder it already has and tests (`serializationparam036`, `operations067`). A querystring parameter with any other media type (JSON, `application/jsonpath`, plain text) is left out, together with every reference to it, and reported by the specification warning pass (D142); the specification gives such a value no encoding of its own beyond "percent-encode the serialised text", and each SDK would need a second, untested query writer for it. An operation that declares a querystring parameter beside a query parameter, at the operation or the path-item level, or two querystring parameters, is reported as well, since the specification forbids both; the parameters are all kept and sent. The plan in `docs/design/openapi-31-32.md` (C17) proposed writing any content after `?` and failing generation on mixing; the narrower rule keeps every SDK on an encoder it already tests and follows the lenient warning pass of D142 (#63).

**Consequences.** A form-content querystring parameter needs no template change. Supporting another media type later is additive: a new argument kind with its own encoder.

**Arrays and Encoding Objects (#549).** The value is written like a form body. An array property gives one pair per item, and the Encoding Object of a property applies as it does to a form field (D165): `style` and `explode` choose the delimiter, `allowReserved` keeps reserved characters literal, and a JSON `contentType` writes the property as one JSON text. A `deepObject` style is not applied, as in a body. A nested object, or an object inside an array, is still refused with the serialization error. `QueryStringEncoding` decides it once, and each SDK has one function for it, `serializeQueryString` in the casing of the language (`query_string_pairs` in Rust); the test is `serializationparam504`. An ordinary exploded object parameter has no form for an array and refuses it in all twelve, Python included (#550). A media type behind a reference is resolved first (#548).

## D162: Path templates and server URLs are checked against the 3.2 grammar

**Decision.** The specification warning pass (D142) checks every path and every server URL (top level, path item and operation) against the grammars that OpenAPI 3.2 states, for documents of every version. A path must start with `/`, have no empty segment, write its literals in RFC 3986 path characters or percent-encoded octets, and close every `{name}` without nesting or repeating it; each operation must declare a path parameter, on itself or its path item, for every name in its path. A server URL must not contain a space, a control character, `"`, `<`, `>`, `\`, `^`, `` ` `` or `|`, may use `%` only for a percent-encoded octet, closes every `{name}` without nesting or repeating it, and declares each name in `variables`; a variable's `enum` is not empty and holds its `default`. Each problem is a warning with its JSON pointer and the reason; with `strictSpec` set the run fails instead. The generator still generates a lenient document as before, so nothing that generated today stops generating (#94).

**Consequences.** A typo such as `/items/{id` or a server variable missing from `variables` is reported where it is written, instead of surfacing as a broken URL in twelve SDKs.

## D163: A `style: cookie` parameter is written as RFC 6265 pairs

**Decision.** A 3.2 cookie parameter declared `style: cookie` is written in all twelve SDKs by one serializer function, `cookiePairs` in each language's spelling (`cookie_pairs`, `CookiePairs`): a scalar as `name=value`; an array as `name=a,b` or, exploded (the default), `name=a; name=b`; an object or map, in declaration order with nulls left out, as `name=k1,v1,k2,v2` or, exploded, `k1=v1; k2=v2`. Nothing is percent-encoded, as the specification says: a value that needs escaping is passed in escaped form, so `a%2Cb` is sent as written. Every item, key and value must be RFC 6265 cookie-octets, and any other character (a space, a semicolon, a comma inside an item, a quote, a control or non-ASCII character) is refused before anything is sent, with the error and message each SDK already raises for an operation cookie value outside that set; the comma and the `; ` the function adds itself are the structure the specification defines. The parser's style enum has no `cookie`, so the 3.2 loader carries it (`x-oas32-style`) and the shared generator marks the parameter. A cookie parameter without `style: cookie` keeps today's `form` behaviour (#65).

**Consequences.** The petstore stays 3.1 and cannot declare the style, so the operation hook is rendered from the 3.2 fixture by the 3.2 unit test, and the function is tested in all twelve (`serializationparam501`, `serializationparam502`).

## D164: `allowReserved` applies to a path parameter and to a form field

**Decision.** In a 3.2 document a path parameter with `allowReserved: true` keeps `/` and the other reserved characters RFC 3986 allows in a path (`: @ ! $ & ' ( ) * + , ; =`) literal, and still percent-encodes `?`, `#`, `[`, `]`, `%` and everything outside the unreserved set, so the value can never end the path or start a query or a fragment. Each SDK applies its normal path encoding and then `allowReservedInPath` (in each language's spelling), which turns exactly those octets back into their characters; a `%2F` the caller wrote was encoded to `%252F` and stays so. OpenAPI 3.0 and 3.1 restrict `allowReserved` to query parameters, so a 3.0 or 3.1 document's path parameter is encoded as before. A field of an `application/x-www-form-urlencoded` body whose Encoding Object sets `allowReserved: true` (any version) is encoded with the query rule of D49: the query-legal reserved characters stay literal, `#`, `[` and `]` are encoded, and a space is `%20`; the key and every other field are encoded as before. In a multipart body the flag has no effect, as the specification says (#66).

**Consequences.** The petstore's form operation `setPetPreferences` gained the optional field `route` with that encoding (`serializationwire501` in all twelve); the path rule is tested on the serializer (`serializationparam503`) and rendered from the 3.2 fixture.

## D39: An object in a form-urlencoded body is JSON

**Decision.** A model, map or nested array in an `application/x-www-form-urlencoded` field is written as compact JSON and then percent-encoded in all twelve SDKs, which is the default the specification gives such a value; each object of an array is one value under the repeated key. A field whose Encoding Object declares a JSON `contentType` (and no `style`, `explode` or `allowReserved`) is one JSON text whatever its value, so a list becomes `labels=%5B%22a%22%2C%22b%22%5D`. Before #268 such a value was refused with a serialization error.

## D165: A form field's Encoding Object `style` and `explode` are applied

**Decision.** A field of an `application/x-www-form-urlencoded` body whose Encoding Object declares `explode`, or a `style` other than `form`, is written in all twelve SDKs with the styling a query parameter of that style and explode uses (`form`, `spaceDelimited`, `pipeDelimited`), and the result is then encoded with the form rules: a joined value is one field (`aliases=a+b%7Cc` for `pipeDelimited`), an exploded list repeats the key. `allowReserved` still applies as in D164. A field without such an encoding keeps the canonical form encoding. `deepObject` is not applied (the field keeps the default form style), and a body that also declares a multipart media type keeps its plain values, because the same field map feeds the multipart encoder. The parser fills a missing `style` with `form`, so a lone `style: form` is the default and changes nothing (#75).

**Consequences.** The petstore form operation `setPetPreferences` gained the field `aliases` with `style: pipeDelimited` (`serializationwire502` in all twelve).

## D166: A multipart part carries its declared Content-Type and fixed part headers

**Decision.** A part of a `multipart/*` body whose Encoding Object declares one concrete `contentType` (not a list, no wildcard) is sent with that Content-Type in all twelve SDKs, replacing the type the SDK would choose (a text part, which has none, gets it; a file part's detected type is replaced). Each part header the Encoding Object declares is sent after the Content-Type, in declaration order, when the document fixes its value: the schema's `default`, its `const` or a single `enum` value. A header without such a value is sent only when the caller supplies it (D298); `Content-Type` and `Content-Disposition` in `headers` are ignored, as the specification says; a name that is not a token, or a value with a control character, a quote, a backslash, `$`, `#`, a backtick or a brace, is not sent (the value is written into each SDK as a string literal). A list part applies the encoding to each item. The generator wraps such a value in each language's encoded-part wrapper, beside the D164 allow-reserved wrapper, and every other consumer of the field map sees through it. A header without such a value, and a part that lists several content types, take the caller's value as an optional Options field (D297, D298).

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

## D253: A model named like an SDK type takes the `Model` suffix

**Decision.** A schema whose name is the name of a type the SDK itself generates takes the suffix `Model`, so a schema `ClientError` is the model `ClientErrorModel`. The SDK's own types are its status error classes (`ClientException`, `ConflictException`, `NotFoundException` and the rest, all spelled with `Exception`; the older `Error` spelling stays reserved so that no model changes its name), its root error type (`OpenAPIException`, or the `errorPrefix` you set), the client class and the two OAuth error types. The rule is the same in all twelve SDKs, even in a language where the name would not clash, so a model has one name everywhere. The wire form is unchanged: the schema name is still what the JSON carries and what a discriminator maps to.

**Consequences.** A clash used to break the build in Node, Swift, Go and Rust (#301). Now every reference, file name and import of such a model uses the suffixed name. A schema named like a type a language adds for its own support (such as a configuration class) is not yet renamed; only the shared set is reserved in all twelve SDKs.

## D254: A built-in type a model would shadow is written in a form no model can take

**Decision.** A model keeps its schema name in all twelve SDKs. Where the language has a type of the same name that the SDK itself uses (`Task` in C# and Swift, `File` in Dart), the SDK's own code writes the built-in in a spelling a model cannot shadow: C# writes `global::System.Threading.Tasks.Task` (and `global::System.IO.Stream`, `global::System.Uri`), Swift writes `_Concurrency.Task`, and Dart writes `io.File`. A built-in is written plain when no model has its name, so a spec without a clash generates the same code as before. Dart always writes `io.File`, because its `dart:io` import is prefixed `io` in every file that uses it.

Java is decided separately. A schema named `File` is a model and is referenced as `File`, not as the stream a binary format maps to, and the SDK's own code writes `java.io.File` in full.

**Consequences.** A model named `Task` made about 1,300 C# compile errors and broke Swift's concurrency code; a model named `File` clashed with `dart:io` in Dart, and in Java it was silently replaced by a stream (#300). Now the models keep their names and the SDKs build. Swift's `Data`, `URL` and `Date` and Dart's `Directory` are not in the list yet; no petstore model has those names.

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

**Consequences.** A 3.2 document that declares them still loads; the keywords are carried and reported by the 3.2 loader (D286), and such a body is generated as it was before. Superseded by D287: all twelve SDKs now generate the positional body and its nested encoding.

## D180: The public API guard is built from each documentation tool's own output

**Decision.** The guard asked for in #122 is three Java specs that run after each language's documentation spec, in the order the issue gives: a committed, normalised snapshot of each SDK's public signatures that fails on any difference and labels a removed or changed signature breaking and a new one additive; a reachability check that every public type is exported from the package entry point and nothing marked internal is; and a leak check that no public signature, field or exception names a type of a third-party library (the HTTP client, the JSON library, a logging framework). The signatures come from the machine-readable output the documentation tools already produce (TypeDoc JSON, the C# XML documentation file, Swift's symbol graph, PHP's phpDocumentor structure file, Python's `griffe` dump, Dart's `dartdoc` index, YARD's `.yardoc` registry, ExDoc's `docs_chunks` or BEAM chunks), and a small reader of its own only where a tool has none: a doclet for Java, a `go/types` program for Go, `rustdoc --output-format json` (nightly only) or a `syn` reader for Rust, and Dokka's or the Kotlin compiler's `-Xdump-declarations` for Kotlin. The snapshots live under `src/spec/resources/api-surface/<lang>.txt` and are rewritten with `-DupdateApiSurface=true`, the same way goldens are regenerated, so a change to a signature always reaches review as a diff.

**Consequences.** Built (#122): `AbstractApiSurfaceSpec` copies a reader from `src/spec/resources/api-surface/extractors/` into the language container and parses the signatures, public types, reachable types and internal-but-exported types it prints. The readers are javap (Java), the Kotlin Gradle plugin's ABI dump, a C# reflection program, `go/types` over the export data, the TypeScript checker from the package `exports`, Python `inspect`, PHP Reflection with the docblock types, Ruby reflection with the YARD registry, the Dart analyzer from the package barrel, rustdoc JSON, the Swift symbol graph and `Code.fetch_docs` for Elixir. The snapshots are committed per language and rewritten with `-DupdateApiSurface=true`. The first run found leaks that are by design (a caller-supplied HTTP client, OpenTelemetry, decimal, date and UUID types that the standard library lacks, model base classes such as pydantic `BaseModel` and `Dry::Struct`) and some that are defects to fix later: Node `ApiException.getTypedErrorBody` takes class-transformer's `ClassConstructor` and `DefaultApiClient.buildDispatcher` returns undici agents; Java's and Kotlin's `ObjectSerializer` expose Jackson and kotlinx.serialization helpers; Elixir `ObjectSerializer.parse_json` returns a `Jason.DecodeError`; Dart does not export `BaseApi`; Rust's `#[doc(hidden)]` paginator traits are public; Node does not export several base types. Each is listed with its reason in `<lang>.leaks.txt` or `<lang>.reach.txt`, so removing a line from those files is how a fix is proven.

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

The value schema of a pattern is read like any other schema of the model, so a type array, a null type or a reference with neighbours in it means what it means in `additionalProperties` (#678).

**Consequences.** A pattern-keyed map needs no new public field and no template change, and an SDK reads it exactly like a typed `additionalProperties` map. A key that does not match the pattern is still kept as an extra property.

## D186: A conditional schema is one model with the properties of both branches

**Decision.** A schema with `if`, `then` and `else` generates one model. The properties that `then` or `else` declares are optional properties of that model, after its own properties, so a payload of either branch decodes and writes back without loss. A property the schema declares itself keeps its own schema, and a property both branches declare with different schemas keeps the `then` schema, with a warning at generation time. The `if` condition and the `required` lists of the branches are not checked, like the other validation keywords (S3) (#86).

**Consequences.** A caller reads `customsCode` and `postcode` from one `Shipment` model whatever the payload's `kind`; nothing tells it which branch the server meant, which the server owns.

## D187: A discriminator's default mapping catches missing and unknown values

**Decision.** When a discriminator declares `defaultMapping`, a payload whose discriminating property is missing, or holds a value the mapping does not list, decodes as the variant `defaultMapping` names, in every SDK and for both a `oneOf` or `anyOf` union and a classic `allOf` base. A listed value still picks its own variant. Without `defaultMapping` nothing changes: a missing or unknown discriminator fails the decode with the serialization error, so an out-of-date specification is still visible. `propertyName` stays required, as OpenAPI 3.2 has it; what becomes optional is the property in the payload. The parser the generator uses does not keep `defaultMapping`, so the generator reads it from the document as written (#87).

**Consequences.** The default variant must be one of the variants of the union. A document that names another schema fails to compile in the SDKs whose unions are closed types (Rust, Swift).

**Inline and shared unions.** The 3.2 loader moves `defaultMapping` to a carrier on the schema that declares it, so a union written inline in a property or a response keeps its default (#552). A variant can extend one union only in Java and C#, so another union of the same variants wraps them; it reads the discriminator and the default like any other union, and tries the variants in order only when it declares no mapping (#553). A mapping value may be a bare schema name in every SDK (#554).

## D188: Typed tuples for `prefixItems`

**Decision.** A `prefixItems` tuple is a native positional type in every language, wherever the document writes it and the same in a 3.1 and a 3.2 document (#679): a component such as `GeoPoint`, a property at any depth, the items of an array, the value of a map, a member of an `allOf`, a JSON body or a response. The tuple becomes its object model before the normaliser runs, since the stock rewrite of a 3.1 array drops `prefixItems`. An inline tuple in a property of a component is hoisted into a named component `<Owner><Property>` (for example `LetterRoute` for the property `route` of `Letter`), and the property refers to it. The inliner names any other inline tuple as it names an inline object. Each slot is named by its item's title when that is a plain identifier unique in the tuple, otherwise `item0`, `item1` and so on. The shared model code marks the tuple with `x-generator-tuple`, and each language renders its own tuple form with a JSON array codec that refuses an array of the wrong length (#85, #235).

**Consequences.** A tuple field is typed in all twelve SDKs, so the type of the position is known to the caller. An inline tuple whose generated name is already taken by another component is kept as a list of any values, and the generator logs it at debug level. Items after the declared prefix are not modelled.

**Where a tuple is a list.** A parameter and a response header write the items of a list by their style, and the parts of a multipart body have a position and no name, so none of them holds a JSON array. A tuple there, inline or behind a reference, is a list of the type all its positions share, whatever their titles say, or of any value when they differ (#715, #544).


## D189: Constraint validation is an opt-in check of the request body

**Decision.** Every SDK's `Configuration` takes a `validateConstraints` option (in each language's spelling), off by default. When it is on, the request body of every call is checked before it is sent against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema's properties, and of every model it holds directly or in a list, depth first in declaration order. The first violation is refused with the language's own argument error (a caller mistake, as in the error contract) and one message in all twelve: `Invalid request body: <path> <rule>`, where the path is the wire names joined by dots with list indexes in brackets (`tier.level`, `parts[0].level`) and the rule is fixed text such as `must be at least 2 characters long`, `must be greater than 0` or `must match the pattern ^[a-z]+$`. A null or absent value is not checked. Lengths count Unicode code points; `multipleOf` holds when the quotient is within 1e-9 of a whole number; a pattern is searched, not anchored, with the language's own regular expression engine, and a pattern that engine cannot compile is not enforced. The checks are computed once by the generator (`ConstraintChecks`, from the raw schema, so OpenAPI 3.1 numeric exclusive bounds count) and each SDK runs them from one internal validator file.

**Consequences.** The default is unchanged: models are still not validated when you build them, responses are never checked, and the server stays the authority (S3, D55). No SDK checks these keywords when a response is decoded, Python included (D210); with the option on, Python checks the request body with the same validator as the other eleven. The option is on `Configuration` only: a client facade that builds its own configuration does not take it, in any of the twelve. Keywords on the items of a scalar list, on a map's values and on the body when it is not a model are not checked. Issue #83. Tests: `models706` to `models709`. A schema that wraps a single union (an allOf of one anyOf or oneOf) is a union, not a struct, so it has no member checks (`ConstraintChecks.isPlainObject`). A property whose generated type is a union is not read as a list of models, even when the parent schema declares the property as an array of them.

## D190: A deprecated security scheme is documented and its metadata URL is exposed

**Decision.** A security scheme marked `deprecated: true` (OpenAPI 3.2) keeps its authenticator, and the generated per-scheme authenticator's documentation comment says that the API marks the scheme as deprecated. A scheme that declares `oauth2MetadataUrl` (RFC 8414 authorization server metadata) exposes it as a constant on its generated authenticator (`METADATA_URL`, `MetadataUrl`, `metadataUrl` or `metadata_url`, as the language names constants). swagger-models 2.2 has neither field, so `RawSpecReader.securitySchemes` reads them from the document as written and hands them to the per-scheme template as `schemeDeprecated`, `hasOAuth2MetadataUrl` and `oauth2MetadataUrl`.

**Consequences.** The deprecation is a documentation note, not the language's deprecation attribute: the SDK's own wiring refers to every per-scheme authenticator, and an attribute would turn every build that treats warnings as errors (C# `--warnaserror`, Kotlin, Swift) red for a scheme the caller does not even use, the same reason deprecated parameters are documented in C#. The authenticators do not fetch the metadata: every OAuth flow already declares its own `tokenUrl` and `authorizationUrl`, so discovery would only repeat them, and the constant lets a caller read the document when it needs other endpoints. A Security Requirement Object may name its scheme by URI, see [D310](#d310-every-construct-openapi-allows-loads-with-validation-on). Issue #91. Test: `authscheme700`.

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

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/kaminoid/issues/131)): these are ogen's own formats, not standard OpenAPI, and no caller has asked for them. Supporting them would mean five new semantics that all twelve SDKs must read and write byte for byte, beside the fixed `date-time` wire form.

**Consequences.** A spec author models a Unix timestamp as an `integer` (`int64`), and the caller converts it with the language's own date library. An unknown `format` is ignored as before.

## D194: Sized, unsigned and string-encoded integer formats stay declined

**Context.** ogen maps `int8` to `int64`, `uint` to `uint64` and string-encoded integers to Go's sized and unsigned types ([docs/comparisons/ogen-source-review.md](comparisons/ogen-source-review.md), section A5). Our SDKs know `int32`, `int64` and the unformatted integer, which is 64-bit (D113).

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/kaminoid/issues/131)): these are ogen's own formats, not standard OpenAPI, and no caller has asked for them. Several of the twelve languages have no unsigned or small integer type, so the type table could not be the same in all of them.

**Consequences.** Such a format gets no type of its own. A spec author declares `int32` or `int64` and states a narrower range with `minimum` and `maximum`, which the server enforces and D189 checks on a request body when it is turned on; a string-encoded integer stays a string.

## D195: The generator produces client SDKs only, never a server

**Context.** ogen generates a server, a router and a `Handler` interface from the same document as its client ([docs/comparisons/ogen.md](comparisons/ogen.md), row "Server generation").

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/kaminoid/issues/131)): this project generates client SDKs only. A server is a second product with its own templates in every language, and even a spike is declined. Webhook clients stay out of scope with it (S11).

**Consequences.** Nothing in the generator, the templates or the tests serves requests. A feature that matters only to a server (routing, request validation on receipt, server middleware) is out of scope.

## D196: Go models get no extra struct tags

**Context.** ogen can add struct tags such as `db` or `validate` to generated Go fields (`x-oapi-codegen-extra-tags`).

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/kaminoid/issues/131)). The tags serve an ORM or a server, not a client, and a Go-only option would break the rule that the twelve SDKs have the same capabilities. Models are immutable (F868).

**Consequences.** A caller who needs such tags wraps the generated model in a type of its own.

## D197: Go initialisms are fixed, and names change through the normaliser

**Context.** ogen lets the user choose the initialisms of Go identifiers (`Id` or `ID`).

**Decision.** Declined (owner decision in [#131](https://github.com/mridang/kaminoid/issues/131)): there is no Go naming option. A Go-only option would change public identifiers and fork the naming rules from the other eleven (D40 to D46), and no caller has asked for it. The fixed list of upper-case initialisms (`URL`, `ID`, `HTTP`) stays.

**Consequences.** To get other names, rename the schema or operation through the OpenAPI normaliser (the `RUN_SCRIPT` rule, set with `--openapi-normalizer`), which renames it in all twelve SDKs at once.

## D198: No command-line client is generated

**Context.** progenitor can generate a command-line program for an API from its build script (`Generator::cli`) ([docs/comparisons/progenitor.md](comparisons/progenitor.md), row "CLI and httpmock generators").

**Decision.** Declined (owner decision in [#134](https://github.com/mridang/kaminoid/issues/134)): a command-line program is not a client SDK.

**Consequences.** A caller who wants a command line builds one on top of the SDK. The mock half of the same row is covered by the client and API groups that can be replaced in tests (#122).

## D199: No websocket upgrade operations

**Context.** progenitor turns an operation marked with the Dropshot extension `x-dropshot-websocket` into a method that returns the upgraded connection ([docs/comparisons/progenitor.md](comparisons/progenitor.md), row "WebSocket").

**Decision.** Declined (owner decision in [#134](https://github.com/mridang/kaminoid/issues/134)): the operation is driven by a vendor extension, which templates never read (root `AGENTS.md`), and a websocket client is not a feature that can be given the same shape in all twelve languages. The Dropshot pagination extension, declined in the same issue, is now only a hint the generator reads for D124.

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

**Context.** The catalogue promises that a collection passed into a model or a server variable is copied, and that reading the undeclared keys returns a copy (`servers024`, `servers026`, `misc139`, `misc145`). Kotlin, PHP, Python, Node.js and Dart do not keep that promise today, and keeping it would change their public API ([#169](https://github.com/mridang/kaminoid/issues/169)).

**Decision.** Left as it is (owner decision of 2026-11-29). Kotlin models and `ServerVariable` are data classes that keep the `List` or `Map` you passed, because a frozen copy would turn each into a regular class with hand-written `equals`, `hashCode` and `copy`. PHP returns the stored `Ds` collection from a readonly property, and `Ds` has no frozen form. Python and Kotlin expose the undeclared keys as the model's own map field. A Node.js model constructor assigns its data without copying or freezing it, while decoded collections are frozen copies. A Dart model or `ServerVariable` is built by a `const` constructor, which cannot copy a list or a map. In those SDKs, do not change a collection after you hand it to a model or a server variable, and copy the undeclared keys before you change them.

**Consequences.** The exceptions for those ids in the test catalogue cite this decision. The other SDKs keep their copies.

## D207: A streamed request body is sent once

**Decision.** A request body that can be read only once (a single use `BodySource`) is sent once and never buffered to make a second send possible (owner decision of 2026-11-29). A retry after a network error or a retryable status is not attempted and the original error is returned; after a `401` the request is not replayed and the `401` error is returned; a `307` or `308` redirect that would send the body again fails with the SDK's API error saying `Refusing to replay a streamed request body`. A replayable body (bytes, a file, a factory) is retried and replayed as usual. Separately, a request body is replayed across a redirect from https to http only when it is empty. This is the same in all twelve SDKs.

**Consequences.** Kotlin, C#, PHP, Node.js, Dart, Rust and Python no longer refuse an empty body on an https-to-http redirect. Tests: `retries032`, `retries045`, `misc173`, `misc217`, `streaming026` and `streaming027` in all twelve languages.

## D208: A per-call raw query is appended as written

**Decision.** Every operation's per-call options take a raw query (`rawQuery`; `raw_query` in Python, Ruby, Rust and Elixir; `RawQuery` in C#; `WithRawQuery` in Go), next to `timeout`, `headers` and `maxRetries` (owner decision of 2026-11-29). It is for a query parameter the specification does not declare. The text is appended after the query the SDK encodes (the operation's parameters and an API key sent in the query), after `&` when there is already a query and after `?` otherwise, and it is never decoded, re-encoded, sorted or deduplicated. An absent or empty raw query adds nothing. It may hold only URL query characters (letters, digits, `-._~!$&'()*+,;=:@/?`) and complete percent-encodings; anything else is refused before the request is sent with `Invalid raw query: must hold only URL query characters and complete percent-encodings` (Go writes it in lower case, as Go error strings are), and the value is never repeated in the error. A cursor page sends the raw query again; a page fetched from a `Link` header or a next-page URL uses that URL as given.

**Consequences.** Dart sends the query exactly as written although its `Uri` would rewrite `%7E` as `~`. The PHP default transport (Symfony HttpClient) rewrites a percent-encoded unreserved character such as `%7E` as `~` before sending, which RFC 3986 treats as the same value; everything else is sent as written. Tests: `misc083`, `options800` and `options801` in all twelve languages.

## D202: Every SDK cancels a call, per call and for the whole client

**Decision.** Every SDK lets you cancel a call that is in flight in its own idiom, and every SDK also takes a client-level cancellation on its transport options that cancels every call of the client. The two are merged: either one cancels the call. A call whose cancellation already fired sends nothing, a token request included. Cancelling raises the language's cancellation error, never the network timeout error, and the SDK never wraps it in its own errors; where the SDK raises it itself, the message is "The call was cancelled" (Go spells it "the call was cancelled", because Go error strings are lower case). The per-call handle is the language's own where it has one: a `context.Context` (Go), a `CancellationToken` (C#), an `AbortSignal` (Node.js), coroutine cancellation (Kotlin), thread interruption (Java), raising into or killing the thread (Ruby), the asyncio task or a `RequestHandle` (Python), dropping the future or a tokio-util `CancellationToken` in `RequestOptions` (Rust) and Task cancellation (Swift). Dart, PHP and Elixir have none, so they take an SDK-owned `CancellationToken` in the options of every operation: Dart builds it on the abortable requests of `package:http` 1.5 and raises `CancelledException`, with the `package:http` abort as its cause; PHP checks it from the progress callback of the Symfony transport and raises `CancelledException` (a caller-supplied PSR-18 transport is checked before each request only, because PSR-18 has no way to abort a request); Elixir runs the request in a task that a cancel shuts down and returns `{:error, %CancelledException{}}`. The client-level cancellation is set on the transport options as `cancellationToken` in each language's casing (`Context` in Go, which takes a `context.Context`; an `AbortSignal` in Node.js; a `CancellationToken` in C#; a `kotlinx.coroutines.Job` in Kotlin; tokio-util's `CancellationToken` in Rust; an SDK-owned `CancellationToken` with only `cancel` and `isCancelled` in Java, Python, Ruby, PHP, Dart, Swift and Elixir). The client-level cancellation covers a streamed response for its whole life: cancelling it while the body is open aborts the connection and the next read raises the cancellation error. Where the SDK raises a cancellation of its own it is a type outside the API error tree, `CancelledException` or `CancelledException` by the language's suffix, except where the language has a cancellation error: Java and Kotlin `CancellationException`, Python `RuntimeError` from its `RequestHandle`, Go `context.Canceled`, C# `OperationCanceledException`, Node.js the `AbortError`, and Swift `CancellationError`, which carries no message.

**Consequences.** The authenticator receives the caller's cancellation in Dart, PHP and Elixir, so a token request started by a cancelled call stops with it, and a cancelled token refresh is rethrown instead of falling back to the original grant. Rust adds the `tokio-util` dependency and the `CancelledException` type; Ruby, PHP, Dart and Elixir add a cancellation error outside the API error tree; Dart raises its `package:http` floor to 1.5.0. The Node.js client signal moved from `Configuration` to `TransportOptions.cancellationToken` before any release shipped it. PHP authenticators take the call token as `getAuthHeaders(?CancellationToken $cancellationToken = null)`. Test `streaming800` pins the stream life in all twelve. The exceptions that said a language had no cancellation handle are gone, and each is a test now (transport060, 068, 069, 083, 084, 085, auth013, auth027, hooks015, misc035, misc061, misc135, misc152, misc153, pagination019, misc262, streaming020, and Swift misc061, misc135, misc152, misc153 and transport083).

## D220: Every model is round-tripped with random values in every SDK

**Context.** The model tests of the twelve SDKs decoded hand-written JSON for a few chosen models, so a model the tests did not name, or a value of a format, a variant or a bound they did not write, could fail to read back what the SDK itself wrote. The owner decided on 2026-11-29 that every SDK gets generated round-trip tests for every model.

**Decision.** The generated test suite of every SDK has one test, `serialization850`, that loops over every model in the specification. For each model it draws five random values that the schema allows from the language's established faker or property-testing library with a fixed seed (Java Datafaker, Kotlin kotest-property, C# Bogus, PHP fakerphp/faker, Python Faker, Ruby faker, Node.js @faker-js/faker, Dart faker, Go gofakeit, Rust fake, Elixir StreamData; Swift has no maintained library, so a small seeded SplitMix64 generator in the test), encodes the value to JSON, decodes it, encodes and decodes it again, and asserts with the model's own equality (D144) that the two decodes are equal. The values respect enum members, formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte`, `decimal`), length and range bounds and `multipleOf`, the variants of `oneOf` and `anyOf` with the discriminator value each mapped model carries, null where the schema allows it, and additional properties, including the patterned ones. The generator describes each model once, from the normalised document, in the same way for all twelve languages (`RoundTripSchemas`), and hands the test one base64 JSON document, so the twelve tests draw from the same description. The faker library is a test-only dependency, added to the manifest only when the full test suite is generated.

**Consequences.** A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is left out. The values follow the normalised document, so a tuple (`prefixItems`) is left empty and `contains` is not applied, as the SDKs do not support either (D184, D188). Node.js has no runtime value for a `oneOf` without a discriminator, a TypeScript union type, so its test decodes such a model as the first variant the value decodes as, the rule its operations use. A failure names the model and the JSON it was given, and the fixed seed draws the same values again. The round trip also settled how a few SDKs compare what they decode: a property left unset and one holding null are the same value when the property does not write its null (D222), so Node.js `equals()` treats `undefined` and `null` alike and Ruby reads such a null as an absent key; PHP compares two durations by the wire value they encode to, because PHP cannot compare two `DateInterval` objects; Java and Kotlin compare byte arrays held in additional properties by content; Elixir writes a decoded enum atom through its enum's `value/1` and Ruby a decoded `oneOf` through the union's own encoder, as an operation body is sent, since a bare value does not name its type. It also fixed several encoders: Kotlin writes a union holding an empty map as `{}` and Kotlin, Ruby and Node.js keep a null additional-property value whose schema is nullable, and PHP and Dart write a `format: date` property as `YYYY-MM-DD` instead of a date-time.

## D221: `typeMappings` and `importMappings` are not supported

**Decision.** The OpenAPI Generator options `typeMappings` and `importMappings`, which put a type the caller supplies in place of a schema, are not supported in any of the twelve SDKs (owner decision of 2026-11-29). A type the caller supplies cannot be tested by the generated suites, which round-trip every model (D220), and cannot be kept the same in all twelve SDKs. When either option is set, the generator logs one warning naming the entries, `typeMappings and importMappings are not supported and the generated SDK may not build or round-trip with them (D221): ...`, and generates the SDK with them anyway.

**Consequences.** A caller who needs a different name renames the schema with the normaliser instead. The FAQ and the Known limits of every language page say so.

## D222: A nullable property with a default writes its null

**Context.** The round trip of D220 found that a nullable property with a schema default, such as `label` in the petstore `Defaults`, did not read back: an explicit `null` decodes as null (`serialization095`), but every SDK dropped the null when encoding, so the next decode gave the default instead.

**Decision.** In all twelve SDKs a nullable property that has a schema default and holds null is written as an explicit JSON `null`, as a required nullable property already is (S5). Unset, such a property holds its default, so a null there was set by the caller or read from the wire, and it reads back as null. A nullable property with no default is still omitted when it is null, because null and unset are the same value (D112), except in a PATCH body under `threeStateOptional` (D460). The generator marks these properties once (`writesNull`, `AbstractBetterCodegen.markWritesNull`) and each SDK's encoder keeps their null: a Jackson `JsonInclude.ALWAYS` (Java), a `WritesNull` serial-info annotation (Kotlin), `JsonIgnoreCondition.Never` (C#), the model's always-written list (PHP, Ruby, Node.js, Elixir), the model serializer (Python), the `toJson` branch (Dart), no `omitempty` (Go), no `skip_serializing_if` (Rust) and `encode` instead of `encodeIfPresent` (Swift).

**Consequences.** Node.js types an optional nullable property as `T | null`, like every other nullable, so a caller sets null without a cast. In Go an optional nullable property with a default is a `Nullable[T]` whose zero value is unset (D289), so a struct literal that leaves it unset writes the default, and only a field set to null writes null. A required nullable property has a nil pointer as its null. Test: `serialization851` in all twelve.

## D225: An absent optional property decodes to its schema default, whatever its type

**Context.** The ogen comparison (#131) and the owner's parity decisions (#173) left one item open: enum and scalar defaults were applied on decode, but a `default` on a boolean, array or object property was dropped, so the property decoded as unset: no SDK wrote a literal for an array or object default, and the petstore had no boolean default to show it.

**Decision.** In all twelve SDKs an optional property that has a schema `default` and is absent from the payload decodes to that default, for strings, numbers, booleans, arrays and objects alike, through the same mechanism that already filled enum and scalar defaults (owner decision of 2026-11-30): the default is the property's initial value, and a decode that leaves the key out keeps it. An array default is written as a literal of the language's list (a set when `uniqueItems` is true) and an object default, a `type: object` with typed `additionalProperties`, as a literal of its map, each element rendered as a scalar default of its type is (`AbstractBetterCodegen.toContainerDefaultValue`): a member of a referenced string enum as that enum member, a `date` or `date-time` as the language's native date value read from the literal, and a referenced model as that model built from the JSON object, with the properties the object leaves out at their own defaults. A `date` or `date-time` scalar default is written the same way. A key present on the wire wins, and a `null` present on the wire stays null (D222). Encoding is unchanged: a model holding its default writes it like any other value.

**Consequences.** Strings, numbers, booleans, members of a referenced enum, dates, date-times and referenced models can all be elements of an array or object default, at any depth. An element that is a union is rendered as the union's branch its value matches, as D235 describes; a value that matches no branch or several is not rendered, so the property starts unset. An element that is an inline enum is rendered in all twelve languages as the member of the model's enum, and the array is typed as a list of that enum. A decimal element is rendered in each language as its exact decimal value (Dart as `Decimal.parse` from the digits the document holds, applied on decode because a `Decimal` has no const form), except Swift and Node.js, whose decimal types take no bare number literal (their elements are dropped). PHP makes a container parameter nullable with a `null` default, and the constructor assigns the default (`new \Ds\Vector`, `new \Ds\Set` or `new \Ds\Map`) when the argument is null, so the property is never null and PHPStan accepts the default; the dates and models inside it use `new` as well, Ruby freezes it because dry-types shares a default between instances, Dart writes it `const` because its models are, and Python builds it with a `default_factory`. A Dart parameter default must be a compile-time constant and `DateTime` has no const constructor, so a Dart default that holds a date or date-time is applied when a payload leaves the key out but not by the constructor. PHP also decodes each element of an array of `format: date` or `format: date-time` values to a `\DateTime`, so a present array holds the type its default does. Test: `serializationobject850` in all twelve, on `Defaults.since`, `swatches`, `dates`, `stamps` and `categories`. A request built without the model's constructor holds the defaults too: a Go struct literal writes the default of an unset property when it is marshalled (an optional nullable one is a `Nullable[T]` whose unset state takes the default, D289; a required nullable one's nil pointer is its null, D222), and Node.js fills the defaults into an object literal before it is serialized, for the body and for every object literal it nests as a model, a list item or a map value. Test: `serialization020` in Go and Node.js.

## D226: No feature flags or generator configuration file

**Context.** ogen turns optional behaviour on and off with sixteen feature flags and an `ogen.yml` file, and #173 asked whether to offer the same.

**Decision.** Declined (recommended and not objected to by the owner (2026-11-30)). The generator keeps the options it already has (the `--additional-properties` switches each language page lists), and the generated code carries no feature flag: every SDK has one fixed shape, so a behaviour such as applying defaults on decode (D225) is always on. A flag doubles the test matrix and the goldens for every language, and the options already cover what a caller needs to choose.

**Consequences.** A request for a feature flag is answered by this decision; a behaviour that needs to be optional for callers becomes a runtime configuration option of the SDK, held the same in all twelve, not a generation switch.

## D230: Operations are filtered by the normaliser, not by a generator option

**Context.** Users ask how to generate an SDK for part of an API, and the answer is spread over the normaliser rules and the upstream documentation. The generator has no option of its own for choosing operations, and none is needed.

**Decision.** A subset of operations is chosen in the normaliser with the `FILTER` rule of upstream OpenAPI Generator (the OpenAPI Normalizer section of its `docs/customization.md`), passed as `--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"`. Its filters are `operationId`, `method`, `tag` and `path`; the values of one filter are separated by `|` and filters by `;`. An operation that does not match is marked `x-internal: true`, and the generator drops every operation so marked (`DropInternalOperationsRule`), so no code is written for it. The repository's own normaliser also has `FILTER_PATHS`, `FILTER_METHODS`, `EXCLUDE_METHODS`, `FILTER_TAGS` and `EXCLUDE_TAGS` for the same job, documented in `docs/how-it-works.md`. Both are normaliser rules, so this decision adds no generator option.

**Consequences.** Filtering is a property of the normaliser run, so the same subset is generated in all twelve languages. The language pages and the FAQ point here. Anything a caller needs beyond the normaliser rules is a request for a new rule, not a new option.

## D231: The extension point is the call hook and a supplied transport, not a middleware chain

**Context.** Users ask whether a generated client needs a middleware or interceptor chain, as some other SDK generators and SDKs offer, to add headers, log, retry or change requests and responses. Every SDK here already has a per-call `CallHook` (Start and Finish) and accepts a transport supplied by the caller, in all twelve languages. The owner's rule: a chain is added to all twelve SDKs only if the AWS SDKs, the Kubernetes clients, Stainless SDKs and Speakeasy SDKs all offer one.

**Decision.** No chain is added. The extension points are the call hook, which can edit the final request headers and observe the status and error of each operation call once, and a transport the caller supplies, which sees every send, including each retry. The compared tools were checked in their source on 2026-11-30, pinned to the commit read:

AWS SDKs offer a chain. The AWS SDK for Java v2 has an `ExecutionInterceptor` chain registered on the client (https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/interceptors.html), and Smithy (smithy-typescript) has an ordered middleware stack with steps and relative placement (https://npmjs.com/@smithy/middleware-stack).

Kubernetes client-go offers composable transport wrappers, not a request middleware chain. `rest.Config.WrapTransport` is a `transport.WrapperFunc` ([rest/config.go L125](https://github.com/kubernetes/client-go/blob/96596e7a999d6a7b10f037ee1eabe384c4dd91a2/rest/config.go#L125)), and `Config.Wrap` composes a new wrapper onto the existing ones ([transport/config.go L137-138](https://github.com/kubernetes/client-go/blob/96596e7a999d6a7b10f037ee1eabe384c4dd91a2/transport/config.go#L137-L138)). Each wrapper is an `http.RoundTripper` decorator, which is what a supplied transport already gives our callers.

Stainless SDKs offer a chain, read in the generated source of the OpenAI and Anthropic SDKs:

- Go, both vendors: `option.WithMiddleware(...Middleware)`, where `Middleware` is `func(*http.Request, MiddlewareNext) (*http.Response, error)` and runs in the order given ([anthropic-sdk-go option/requestoption.go L202-216](https://github.com/anthropics/anthropic-sdk-go/blob/548df0f89f6e529e6f52c16929a0eafa192f68b0/option/requestoption.go#L202-L216), [openai-go option/requestoption.go L93-106](https://github.com/openai/openai-go/blob/8d44d3ccfe1fcf6e866f14e9a41c839aa3237f83/option/requestoption.go#L93-L106)).
- Java, both vendors: Anthropic has its own `Interceptor` that wraps the `HttpClient`, added with `ClientOptions.Builder.interceptors` and `addInterceptor` ([Interceptor.kt L10](https://github.com/anthropics/anthropic-sdk-java/blob/b0349e817c4cb805a2906b019d4ac0caa66d02e6/anthropic-java-core/src/main/kotlin/com/anthropic/core/http/Interceptor.kt#L10), [ClientOptions.kt L310-315](https://github.com/anthropics/anthropic-sdk-java/blob/b0349e817c4cb805a2906b019d4ac0caa66d02e6/anthropic-java-core/src/main/kotlin/com/anthropic/core/ClientOptions.kt#L310-L315)); OpenAI's builder takes OkHttp application interceptors that run in registration order for each attempt, retries included ([OpenAIOkHttpClient.kt L98-104](https://github.com/openai/openai-java/blob/273ed57253318b382c9e3e90a5b6ce4cdb700ed4/openai-java-client-okhttp/src/main/kotlin/com/openai/client/okhttp/OpenAIOkHttpClient.kt#L98-L104)).
- TypeScript and Python, Anthropic: a `middleware` client option of `(request, next, ctx) => Promise<Response>` functions ([core/middleware.ts L16 and L132](https://github.com/anthropics/anthropic-sdk-typescript/blob/554d74b26bebc9d065372aa5919d2a7fa6df9b3c/src/core/middleware.ts#L132-L136), [client.ts L874](https://github.com/anthropics/anthropic-sdk-typescript/blob/554d74b26bebc9d065372aa5919d2a7fa6df9b3c/src/client.ts#L874)), and in Python a `Middleware` class with `handle(request, call_next)` plus `middleware=` and `with_middleware()` on the client ([_middleware.py L46-63](https://github.com/anthropics/anthropic-sdk-python/blob/f1edcd7d751a4cd6d72cf8b6454930d8aab2c97c/src/anthropic/_middleware.py#L46-L63), [_client.py L185 and L557](https://github.com/anthropics/anthropic-sdk-python/blob/f1edcd7d751a4cd6d72cf8b6454930d8aab2c97c/src/anthropic/_client.py#L557)).
- TypeScript and Python, OpenAI: no chain. The caller supplies `fetch` and `fetchOptions` ([client.ts L417-424](https://github.com/openai/openai-node/blob/3ee4d75beda64e704845356bd3537c99682ea56a/src/client.ts#L417-L424)) or an `http_client` ([_client.py L302](https://github.com/openai/openai-python/blob/f2b2399c8615bcc667660b5a014b8f34792e37c5/src/openai/_client.py#L302)), and subclasses can override the protected `prepareOptions`/`prepareRequest` and `_prepare_options`/`_prepare_request` hooks ([client.ts L1416-1424](https://github.com/openai/openai-node/blob/3ee4d75beda64e704845356bd3537c99682ea56a/src/client.ts#L1416-L1424), [_base_client.py L1079-1086](https://github.com/openai/openai-python/blob/f2b2399c8615bcc667660b5a014b8f34792e37c5/src/openai/_base_client.py#L1079-L1086)).

Speakeasy SDKs offer ordered hook lists, not a chain. In Go, `Hooks.BeforeRequest`, `AfterSuccess` and `AfterError` loop over the registered hooks and pass each one's result to the next, with no `next` to call, so a hook cannot wrap the send, retry it or answer in its place ([internal/hooks/hooks.go L55-68 and L122-155](https://github.com/speakeasy-api/speakeasy-client-sdk-go/blob/f77f00bd814ed84882fcfb7cae2cbdbae7623c1d/internal/hooks/hooks.go#L122-L155)). The register functions are unexported, and hooks are added by the SDK author in `initHooks`, a file generated once and then edited by hand ([internal/hooks/registration.go L9-12](https://github.com/speakeasy-api/speakeasy-client-sdk-go/blob/f77f00bd814ed84882fcfb7cae2cbdbae7623c1d/internal/hooks/registration.go#L9-L12)). TypeScript has the same lists in `SDKHooks` ([src/hooks/hooks.ts L96-97](https://github.com/mistralai/client-ts/blob/3e87497eea3ae73f482cd683b043469e72f12389/src/hooks/hooks.ts#L96-L97)), and the caller's way in is a supplied `HTTPClient` whose `addHook("beforeRequest" | "requestError" | "response")` again runs listeners in order ([src/lib/http.ts L86-97](https://github.com/mistralai/client-ts/blob/3e87497eea3ae73f482cd683b043469e72f12389/src/lib/http.ts#L86-L97)). The `sdkInit` hook may replace the HTTP client, which is a supplied transport again.

So two of the four (AWS and Stainless) offer a middleware chain; client-go offers transport wrapping and Speakeasy offers before and after hooks, both of which our supplied transport and call hook already match. The rule needs all four, so the verdict stands: the call hook and the pluggable transport are the extension point.

**Consequences.** A caller who wants to change a request body or a response uses the supplied transport, not the hook, since the hook only edits headers. A use that neither covers, or Kubernetes and Speakeasy adding a chain, is the trigger to revisit this decision with evidence.

## D232: The source of time is an injectable clock, and retry jitter is a retry option

**Context.** Every SDK read the system time directly for token expiry, OpenID Connect discovery and id_token checks, device-flow polling, retry backoff and `Retry-After` dates, the per-call deadline and event-stream reconnects. A test of any of these had to sleep for real, patch the language's time functions or override protected seams, and the wall-clock retry tests (`retries026`, `retries029`) were flaky on CI. A caller had no supported way to run the SDK on a clock of their own, and retry jitter could not be turned off.

**Decision.** Every SDK takes a clock as public, supported configuration, in its own idiom, and uses the system clock when none is given (owner decision of 2026-11-30). A clock gives the wall-clock time, a monotonic reading for elapsed time (one clock serves both where the language has one), and a sleep that is cancellable wherever the SDK already supports cancellation. Java has a `Clock` interface (`instant`, `nanoTime`, `sleep`) set with `TransportOptions.Builder.clock`, default `SystemClock`. Kotlin has a `Clock` interface (`now`, `markNow`, suspending `sleep`) on `kotlin.time`, set with the `TransportOptions` builder's `clock`, default `SystemClock`. C# takes `System.TimeProvider` through `TransportOptionsBuilder.TimeProvider`, default `TimeProvider.System`. PHP takes a PSR-20 `Psr\Clock\ClockInterface` and a `Sleeper` through `TransportOptions` `clock` and `sleeper`, default `SystemClock` and `SystemSleeper`. Python has a `Clock` protocol (`now`, `monotonic`, `sleep`, `asleep`) passed as the client keyword `clock=`, default `SystemClock()`. Ruby takes any object answering `now`, `monotonic` and `sleep` as the `clock:` option, default `SystemClock`. Node has a `Clock` interface (`now`, `monotonic`, `sleep(ms, signal?)`, `schedule(ms, callback)`) passed as the client option `clock`, default `systemClock`. Dart has a `Clock` abstract class (`now`, `elapsed`, `sleep`, `schedule(duration, action)`) passed as the client parameter `clock`, default `SystemClock()`. Go has a `Clock` interface (`Now`, `Since`, `Sleep(ctx, d)`) set with the `WithClock` client option, default system. Rust has a `Clock` trait (`now`, `instant`, `sleep`) set with `TransportOptionsBuilder::clock(Arc<dyn Clock>)`, default `SystemClock`. Swift has an `SDKClock` protocol (`now`, `uptime`, `sleep(for:)`) set with `TransportOptionsBuilder.clock`, default `SystemClock`. Elixir has a `Clock` behaviour (`now/0`, `monotonic_ms/0`, `sleep/1`) passed as the `clock:` module option, default `Clock.System`.

The clock is read for the OAuth2 token expiry and refresh, the OpenID Connect discovery max-age and the id_token `exp`, device-flow polling, the retry backoff wait and `Retry-After` HTTP dates, the event-stream reconnect wait and its `Retry-After`, and the per-call deadline and transport budget. Jitter is not part of the clock: the retry options gain a `jitter` setting (default true, in each language's casing) that, when false, makes every retry and reconnect wait exactly the computed delay. The token refresh margin is the same in all twelve, Java's rule: half the lifetime rounded up to whole seconds, capped at 60 seconds, so a token with `expires_in` 60 is reused for 29 seconds and fetched again at 31.

**The call duration and the call clock (issue #238).** Every SDK exposes one name for each. The outcome that a call hook receives has a `duration` member: the time from the start of the call to its end, measured on the client's clock, set on every exit (success, error, refusal, cancellation and no response). Its type is the language's own `format: duration` type from the table in `docs/types.md`: `java.time.Duration` (Java, Kotlin), `TimeSpan` (C#), `\DateInterval` (PHP), `timedelta` (Python), `ISO8601::Duration` (Ruby), `Temporal.Duration` (Node), `Duration` (Dart, Swift), `time.Duration` (Go), `chrono::TimeDelta` (Rust) and the SDK's `Duration` (Elixir). Go, Dart and Swift keep their zero default, and every other language takes the member as a required argument. The call info that a hook receives has a `clock` member, the clock the client was built with (the system clock when none was given), typed with the language's clock type. The rule for the duration's two ends is the same in all twelve: the first attempt's authentication runs first, so the call hook sees the `Authorization` header; the clock is then read immediately after the call hook's start returns, which excludes the hook itself, and again when the outcome is known, before the call hook's finish runs. The duration is the difference, so it covers the request send, a re-authentication after a 401, retries, backoff and reading the body, and excludes the first-attempt authentication. A call refused before the hook starts has no observer and no duration to report beyond zero. A hook that times a call reads `CallOutcome.duration`; the OpenTelemetry recipes no longer take a clock option of their own, which removes the Node `clock` option, the Python `clock` keyword, the C# `TimeProvider` overload and the Ruby `clock:` keyword.

**Consequences.** Tests use a hand-written fake clock and assert the waits it recorded, never elapsed wall time and never a mock. Issue #227 moved the remaining timers onto the clock the client was built with. The duration recorded by the OpenTelemetry call hook and the call-hook recipes, the cancel-after delay of a cancellation token, and the idle and call-budget timers now read that clock in most languages, so a fake clock times them the way it times retries. The idle timeout of a streamed body is the engine's own timeout while the system clock is in use, so a default client adds no polling and no thread. An injected clock switches it to a watchdog on that clock: Kotlin expires the read on `DeadlineClock`, Python runs a watchdog thread for each armed read, and PHP polls the stream and waits through the client's sleeper, with a real-time check as the outer safety net. The engine's timeout stays as the outer safety net in Python and Kotlin. Java's idle watchdog is scheduled on the clock when the injected clock keeps its own timer (a fake does) and on the system timer otherwise. The watchdogs still on real time are Swift's call-budget watchdog, Dart's `connectionTimeout`, Ruby's `Timeout.timeout` around one hop, and Rust's per-request `reqwest` timeouts; C# keeps none. No language has a clock004 exception. PHP's `cancelAfter` uses the clock passed to it, which defaults to the system clock, so the client's clock must be passed explicitly. Node's `TooManyRequestsException.retryAfter` reads the clock the error was built with. Test: `authoauthtwotokenmgr800` in all twelve.

## D233: Node's binary values are Uint8Array, not Buffer

**Context.** The Node SDK carried its binary values as Node `Buffer`s. Browsers and fetch-only runtimes (Cloudflare Workers, Deno, Bun, Vercel Edge) have no `Buffer`, so a browser bundle needed the `buffer` package installed as a global before the SDK loaded, and a Worker needed `nodejs_compat`.

**Decision.** The public API of the Node SDK types every binary value as `Uint8Array`: a `format: byte` or `format: binary` model property, a binary parameter, the `readAll()` of a `ByteStream` and every buffered binary return. Inputs are typed `Uint8Array`, and a `Buffer` still passes because it extends `Uint8Array`; outputs are plain `Uint8Array`. Inside the SDK, base64 uses `btoa` and `atob` through a small pure helper module, UTF-8 uses `TextEncoder` and `TextDecoder`, and no code path calls a `Buffer` method. The Node-only paths (the file body of `BodySource`, the zstd decoder from `node:zlib`, the CA file of the Node transport) still load their Node modules lazily, and the CA bytes stay a `Buffer` inside that transport because Node's TLS options require one. The browser test no longer installs a polyfill.

**Consequences.** A caller that calls a `Buffer` method on a value the SDK returned (`toString('utf8')`, `equals`) wraps it first, with `Buffer.from(value)`, which copies. The docs and the generator rules now name `Uint8Array` wherever they named `Buffer`. The change is in the public type of every binary field, so it is a breaking change for a Node caller that relied on `Buffer`-only methods.

## D234: A multipart file part is streamed from a BodySource

**Context.** A raw binary upload was already a `BodySource` sent as it is read (D121), but every SDK still read a multipart body whole into memory, file parts included, so a large file sent as a form part had to fit in memory, and the file part types differed (Java `InputStream`, C# `Stream`, PHP `\SplFileObject`, Go `io.Reader`, bytes elsewhere).

**Decision.** In all twelve SDKs a multipart file part, and each element of a list of files, takes the same `BodySource` a raw binary body takes (owner decision of 2026-11-30); bytes are passed with the in-memory constructor (`BodySource.of`). The multipart body is written as a stream: the parts go out in order, the text and JSON parts are framed in memory, and each file part is copied from its source in chunks, never held whole. When every part's length is known the body carries a `Content-Length` computed from the boundaries, the part headers and the part lengths; otherwise it is chunked. The body is replayable only when every file part is: then a retry, a 307 or 308 redirect and the replay after a token refresh open each source again, and a body with a single-use file part is never retried, and a redirect that would need it raises the SDK's `Refusing to replay a streamed request body` error, exactly as a single-use raw upload does. A file part takes the field name as its filename. C# streams the body whatever the redirect setting, with no pre-buffer.

**Consequences.** The Options and per-operation types of a file part changed to `BodySource` (a list of them for a multi-file field), which is a breaking change for callers that passed a stream, a file handle or bytes; models keep their own file type. A multipart body whose parts are all replayable is now retried and replayed, where it used to be sent once. Test: `operations900` in all twelve (a 3 MiB single-use file part and a caption sent to `attachPetFiles` arrive with the exact bytes and the caption), and `retries003` and `retries006` (a multipart body with a single-use file part is not retried or replayed).

## D235: A union default is the one branch its value matches

**Context.** D225 applied a default on decode to every type, but a default whose value is a union (a `oneOf` or `anyOf`, inline or referenced) was still dropped, and so was an array of a union with a default: the property started unset although the schema said what it was.

**Decision.** In all twelve SDKs a union default, on a property or as the elements of an array default, is the one branch of the union that the value matches. A discriminator picks the branch its tag names (the mapping, or the schema name when there is no mapping). Otherwise a branch matches by its JSON type (string, number, integer, boolean, array, object) or by its enum membership, and the value matches a union only when exactly one branch accepts it. A value that matches no branch, or two or more, is not rendered: the property keeps no default and the generator logs a warning, as it does for an ambiguous `oneOf`. The branch's default is rendered as a literal of its own type (with the D225 rules for enums, dates, decimals and models), and the literal is then constructed through the union's own wrapper: `ofVariant` in Java, `fromVariant` in Kotlin, `new Union(value)` in C# and Node.js, `Union::fromVariant` in PHP, `Union(value)` in Python, the named constructor of the variant in Dart, `NewVariantUnion(value)` in Go, a struct with the variant's `Option` field set in Rust, and `Union([value])!` in Swift. Ruby and Elixir have no wrapper for a single matched branch, so the value is the branch itself. A branch whose wrapper a language does not offer, such as a Dart branch that is not a scalar and a Swift branch that is not a scalar, is not rendered.

**Consequences.** A union default can be a scalar union (`measure`) or an array of a referenced union (`readings`) in the petstore `Defaults` schema, and a test per language pins the wrapper. A discriminated default that names a model is rendered in the languages whose model default is rendered (D225), so a language that renders no model default drops it. Where a union is ambiguous the default is dropped rather than guessed, and the warning names the union.

## D236: JSON text sequences stream like JSON Lines

**Context.** A JSON text sequence (`application/json-seq`, RFC 7464, and its structured suffix types such as `application/geo+json-seq`) carries one JSON item per record, as the OpenAPI 3.2 sequential media types do. Until now the generator excluded it from streaming, so such an operation read the whole body as one value. Issue #71 asked for it to stream as JSON Lines does.

**Options considered.** (1) A second stream type per record format. (2) One lazy reader for line-separated and record-separated bodies, switched by the media type.

**What was compared.** The RFC defines the record format (a record starts with the RS byte 0x1E and ends with LF); the sequential types of the OpenAPI 3.2 specification are read the same way, one item per entry, so one reader with a mode covers both.

**Decision.** Option 2. `application/json-seq` and every `+json-seq` type stream exactly as JSON Lines does, in all twelve SDKs: `<op>Stream` returns the same stream type (`JsonLinesStream` or its per-language equivalent) and there is no buffered method. A record starts with the RS byte and runs to the next record, may span several lines and is decoded as JSON. A record with no content is skipped. A record that does not decode, or a body cut off inside a record, ends the stream with a serialization error that names its 1-based record number; a final record without a trailing LF is accepted. A body with no RS byte at all is a serialization error that names record 1.

**Consequences.** The petstore fixture has one JSON text sequence operation, `exportOrdersSequence`, which mirrors the JSON Lines export. `OnlyAllowJsonRule` keeps the json-seq types, and the shared generator marks a record-separated stream so each template reads records. The behaviour is tested by `streaming034` to `streaming038` in all twelve languages. `multipart/mixed` sequential responses are streamed too (D285).

## D237: The Ruby SDK's minimum is Ruby 4.0

**Decision.** The generated Ruby SDK requires Ruby 4.0 or later. The gemspec and the `Gemfile` say so, RuboCop targets 4.0, the spec and benchmark images run `ruby:4.0-alpine`, and the formatter runs `ruby:4.0` pinned by digest. The owner set the floor; it is not the oldest release that still receives security fixes, which is the rule the other language floors use.

**Consequences.** Ruby 3.2 to 3.4 can no longer install the gem. Three Ruby 4.0 changes are handled in the templates: the OAuth authorization-code authenticator requires `cgi/escape` (the `cgi` library was removed from the default gems); the `set` gem is no longer declared because `Set` is core; and `bigdecimal` accepts the 3.x and 4.x series, so the copy Ruby 4.0 bundles satisfies the gemspec. `Configuration`, `TransportOptions` and the authenticators keep their `inspect` overrides, which mask secrets on every Ruby. The Ruby 4.0 `instance_variables_to_inspect` hook would show the instance variables themselves and cannot produce the masked `***` form, so it is not used. The client CI now runs the generated Ruby SDK on 4.0, the newest release, which is the test that catches a future removal of a stdlib library.

## D252: An int64 is a bigint in Node, read from its exact digits

**Context.** A JavaScript `number` holds every integer only up to 2^53, and `JSON.parse` rounds a larger number before any code sees it, so the Node SDK decoded an `int64` above 2^53 to a different value, while the other eleven SDKs kept it exact (#270). The fix is a type change, so it had to be decided before the Node surface is frozen.

**Decision.** In the Node SDK a `type: integer` with `format: int64` is a `bigint` everywhere the SDK types a value: model fields (bare, in an array, a set or a map), query, path and header parameters, and bare or container response bodies. Decoding builds the `bigint` from the number's exact source text, which the `JSON.parse` reviver receives through its source-text argument, so `9007199254740993` keeps every digit and a value outside the int64 range, a fraction or a quoted number is refused. Encoding writes the `bigint` as a bare JSON number through `JSON.rawJSON`, so no digit is quoted and none is rounded. The SDK needs that source-text access, which Node 21 and newer, and Chromium 114 and newer, provide; the Node SDK's floor is Node 22, and the browser build runs under headless Chromium in its own spec. A runtime without the access refuses an `int64` above 2^53 instead of rounding it.

An `int32` stays a `number`. An unformatted `type: integer` also stays a `number` in Node, the owner's decision in #270. This is the one place the Node SDK departs from D113, which makes an unformatted integer 64-bit in all twelve languages: the rule still writes `format: int64` on it, and the Node generator keeps the type `number` for that schema, so a value above 2^53 in an unformatted integer is not exact in Node. Every other SDK keeps it exact.

**Consequences.** The Node documentation's precision limit on `int64` is gone, and the type table in `docs/types.md` says which integers are `bigint`. Code that reads an `int64` field in Node compares it with a `bigint` literal (`10n`), not `10`; a `bigint` cannot be mixed with a `number` in arithmetic without a conversion. The petstore fixture carries `microchipId`, an `int64` above 2^53, on `Pet` so that every SDK round-trips it.
## D256: A license without an SPDX identifier is written as the document declares it

A document whose `info.license` has a name or a URL but no `identifier` is not given the MIT license any more. The generated manifests carry the declared name and URL, and each registry gets the form it accepts for a license that is not an SPDX identifier. Maven and Gradle get the name and the URL as the license block. npm writes `SEE LICENSE IN LICENSE`, Cargo writes `license-file = "LICENSE"`, a Python project writes `license = {file = "LICENSE"}`, RubyGems writes `Nonstandard`, a .NET project writes `PackageLicenseFile` with `LICENSE`, and Composer, Hex and the README take the declared name. No SPDX identifier is invented. A document that names an SPDX identifier is unchanged: the identifier and its URL are used, and a document that declares no license at all still gets MIT. The `licenseId` option still wins when you set it. The generator does not write the license text, so add the `LICENSE` file in your release pipeline as before.

## D257: The package version comes from `info.version` unless you set it

When you do not pass the version option of your language (`packageVersion`, `artifactVersion` or `gemVersion`), the SDK is published under `info.version` from the document. A version the registry does not accept for that language keeps the old default, `1.0.0`, and generation logs a spec warning that names the option to set. The rule for each language is its own: semantic versions for npm, Composer, NuGet, Cargo, pub, SwiftPM, Hex, Go and the Dart, Elixir and Swift manifests; PEP 440 for Python; a Maven version for Java and Kotlin; a RubyGems version for Ruby. A value you pass on the command line always wins. A version such as `1.0` is not a semantic version and keeps the default in the semantic-version languages.

## D258: A relative server URL is resolved, and one that cannot be is reported

A top-level server given as a relative reference, such as `/`, `./v1` or `v1`, is resolved against the address the document was loaded from when that address is an `http` or `https` URL. A document read from a file has no address to resolve against, so its relative server is used as written and generation logs a spec warning. A path-level or operation-level server that is relative is resolved against the top-level server, so an operation can send its requests to a different path or host than the rest of the API. When the top-level server is itself relative, the operation's server cannot be made a full URL, so it is not applied and generation logs a spec warning that names it. Each warning carries the JSON pointer of the server.

## D259: Every OAuth2 flow a scheme declares gets an authenticator

A security scheme that declares several OAuth2 flows used to get an authenticator only for the first flow, in the order client credentials, password, authorization code, implicit and device authorization, and the others were dropped with a warning. Each declared flow now gets its own authenticator class, named after the scheme and the flow (for example `PkceAuthAuthorizationCodeAuthenticator` and `PkceAuthImplicitAuthenticator`), built from the same template as the other per-flow authenticators. The first flow in the order above is still the scheme's primary authenticator, which the client takes as the credential for that scheme, so the names and the client constructors of a single-flow scheme are unchanged. The additional classes are new public types in each SDK.

## Every error type ends in `Exception` in all twelve languages (#320)

**Decision.** The typed error classes, the status classes and the root error all end in `Exception` in every SDK: `ApiException`, `NotFoundException`, `InternalServerErrorException`, `OpenAPIException` and, for a schema `Foo` that a response carries, `FooException`. Go, Node, Ruby, Rust, Swift and Elixir used to end in `Error`. The suffix is one constant, `CodeNames.ERROR_SUFFIX`, read through `AbstractBetterCodegen.errorSuffix()`, which a language generator cannot override. Casing and file layout stay each language's own (`not_found_exception.go`, `not-found-exception.ts`, `NotFoundException.swift`).

**Why.** The languages must behave the same, and the split name made one input break three of them: a schema `Foo` that carries an error response and a model `FooError` (for example from an inline property called `error`) both produced a type `FooError`, which does not compile in Node, Go and Swift and was hidden only by separate namespaces in Ruby, Rust and Elixir. With the one suffix a model has to be called `FooException` to clash, as it already did in Java.

**Consequences.** This renames public error classes in Go, Node, Ruby, Rust, Swift and Elixir, so their goldens and API-surface snapshots change. The older `Error` spelling stays in the reserved set of D253, so no model changes its name. A schema named `FooException` that is also carried by an error response still collides with its own typed error class.

## D260: Server-sent event data is typed by its contentSchema, and a streamed media type reads itemSchema

**Context.** Issue [#269](https://github.com/mridang/kaminoid/issues/269) asked how a `text/event-stream` response types its events. A streamed media type that declared both `schema` and `itemSchema` silently used `schema`, because the loader kept it and dropped `itemSchema`. The reading rule per OpenAPI version is in [streaming.md](design/streaming.md) section 4.1.1.

**Decision.** For a `text/event-stream` response the schema is read as the event envelope only when it has a `data` property. When `data` declares a JSON `contentMediaType` (`application/json` or a `+json` type) with a `contentSchema`, each event's data is decoded into that model; otherwise `data` is a string. A schema with no `data` property is the event data itself, so the stream is typed by that schema: `watchOrders` in the petstore fixture is a stream of `Order` in every SDK. In a streamed media type (JSON Lines, JSON text sequences, server-sent events) that declares both `schema` and an item schema, the item schema is used and `schema` is ignored with a generation-time warning. The item schema is `itemSchema` in OpenAPI 3.2 and `x-oai-itemSchema` in 3.0 and 3.1. The rule is `StreamedMediaTypeRule`, run from `SpecPreChecks` before the stock normaliser.

**Consequences.** A document whose event envelope has a `data` property gets typed events from its `contentSchema`; a document whose event schema is the payload itself keeps its type. The petstore fixture gains `watchOrderEnvelopes` (typed events) and `exportOrderLines` (a JSON Lines response with `schema` and `x-oai-itemSchema`), and the goldens of all twelve SDKs are regenerated. The warning names the media type, and `-DstrictSpec=true` fails the run on it.

**Envelopes and whole content.** The `data` property is found through `$ref` and `allOf`, and a `oneOf` or `anyOf` in which every variant is an envelope is an envelope; its data is the payload the variants share, or a string when they differ (#547). In a JSON Lines or JSON text sequence response a `schema` without an item schema describes the whole content, so an array reads as its `items` (#545). A vendor type with a `+jsonl`, `+jsonlines` or `+x-ndjson` suffix streams like JSON Lines. An `itemSchema` of any other response media type is not the type of the body: the warning pass reports it, and the body is binary when the media type declares no `schema` (#546).

## D261: An operation with several request media types gets one method per type; responses are typed by the primary type

**Decision.** An operation whose request body declares several media types gets one method per type in all twelve SDKs, each typed from its own media type's schema. The primary type keeps the plain operation name: the exact `application/json`, else the first `+json` type, else the first declared type. Every other variant takes the operation name plus a suffix from one table in the shared generator (`MediaTypeVariants`): `multipart/form-data` is `FormData`, `application/x-www-form-urlencoded` is `Form`, `text/plain` is `Text`, `application/octet-stream` is `Octet`, and any other type takes its subtype in the language's casing (`image/jpeg` is `setPetAvatarJpeg`, `image/svg+xml` is `SvgXml`). A media range keeps the request content-type selector of D216 and its own variant, named `ImageAny` or `Any`. When two types would share a suffix both take the full form, as `TextXml` and `ApplicationXml`. The per-call request content-type selector is no longer offered for an operation with several concrete types, since each method now fixes its type.

A success response is typed from the same primary type: its schema comes from the primary media type, not from the first declared one. The declared media types and the Accept header keep their declaration order (D167). When the declared media types of a success response share one schema, the operation keeps one method and decodes whatever Content-Type the server returns, so a `+json` type is read as JSON. When the declared schemas differ, the typed method stays typed to the primary type and no other response variant, union or wrapper result is added; a response in another declared media type is reached through the existing raw-response call with an explicit `Accept` in the per-call headers (D21, D167), and comes back as bytes.

**Consequences.** `setPetAvatar`, the JSON variant of `image/jpeg`, `image/png` and `application/json`, now takes the typed `SetPetAvatarRequest` instead of a body source, and `setPetAvatarJpeg` and `setPetAvatarPng` take the body source. `postNote` and `postNoteXml` take the same request model; `uploadPetDocument` keeps its multipart method and gains `uploadPetDocumentOctet`. The fixture gained `addPetLabel` (JSON and form, method `addPetLabelForm` for the form) and `getPetPassport` declares a second success type with the same schema, `application/vnd.petstore.passport+json`, so both the shared-schema decode and the variant names are tested in all twelve SDKs.

**Status.** The request methods and the primary response typing are generated in all twelve SDKs. The raw-bytes path for a response in a non-primary type with a different schema is verified only by the client specs in CI. Issue [#270](https://github.com/mridang/kaminoid/issues/270).

**An operation without an `operationId` (#799).** The id is optional. An operation that declares none gets the id the generator derives from its path and method (`textPost` for `POST /text`) before any decision reads it, so its media type methods are named `textPost` and `textPostText`, and an operation with two success bodies gets its result union (`TextPostResponse`) like a named one. A 3.2 `QUERY` or additional operation is named from the path and the method the document declares (`thingsQuery`, #832), not from the way the loader holds it.

**The return type follows the primary type (#816).** The method's return type is read from the same primary media type as the response, so a response that declares `text/plain` or `application/xml` before `application/json` returns the JSON model from its plain method. It used to be typed from the first declared media type.

## D262: The OAuth scopes of each operation are listed in its docs

**Decision.** The generated doc comment of each operation and the Operations table in the README list the OAuth scopes that its security requirement declares, per accepted scheme, as written in the spec (for example `pets:read` of `machineAuth`). An operation whose accepted schemes name no scope says none. How the declared scopes are used when a call is made is decided in D279, which replaced this decision's original "listing only, no per-operation token cache".

**Consequences.** The generator carries each requirement's scopes on `securityAlternatives` (`requirementScopes`), so the same listing is produced in all twelve SDKs. The petstore fixture gains `readPetAsMachine`, which requires `pets:read` of `machineAuth`, so the listing is tested in every SDK. Issue [#271](https://github.com/mridang/kaminoid/issues/271).

## D263: Documentation types are computed once, in the shared layer

**Decision.** Every property and parameter carries its documentation type as `vendorExtensions.docType`, computed once by the shared pass from its item tree. A language spells the containers in its own syntax through a hook: PHP writes `list<T>` for an Options field and `\Ds\Vector<T>` or `\Ds\Set<T>` for a property, `array<string, T>` and `\Ds\Map<string, T>` for maps; RBS writes `Array[T]`, `Set[T]` and `Hash[String, T]`. A doc tag value such as `@example` goes through the shared tag renderer, and PHP quotes a value that begins with a parenthesis, which PHPStan reads as a type and rejects, and writes every other value as it is.

**Consequences.** A template prints the value and builds no generic of its own, so a spelling the language does not use (`Enum<string>` in PHPDoc, `Array<String>` in an RBS member) cannot come from a template. The petstore fixture gains `searchDocuments`, an array query parameter of an inline enum, and `DocumentShapes`, an array of arrays of an inline enum, an enum-typed property and a regular expression as an example. Issues [#303](https://github.com/mridang/kaminoid/issues/303) and [#304](https://github.com/mridang/kaminoid/issues/304).

## Models are not validated when you build them

Building a model does not check anything: the wrong values are caught where the data crosses the wire. A response with an enum value that the SDK does not know, a missing required property or a `format: uri` that is not absolute fails when it is decoded. The SDK does not enforce schema constraints such as `pattern`, length or range, because the server is the authority. Java also checks that the required properties are set when you call `build()` on a builder.

## Native types for durations, addresses, URIs and decimals

A format that a language's standard library can represent is that language's own type, and the wire form underneath is the same in all twelve SDKs: a duration is the protobuf JSON form such as `3600s`, an IP address is its canonical text, a `uri` is written byte for byte, and a number is written in plain notation with every digit. A language without such a type keeps a documented fallback (a small library type or the plain string), and `docs/types.md` says which. An address that does not parse, like any other typed value that cannot be read, fails the decode with the SDK's `SerializationException` and never turns a response into a string; an address is preserved and its text is canonical, so `2001:0DB8:0:0:0:0:0:1` is written back as `2001:db8::1`.

## Extra properties have the type their schema declares

A schema whose `additionalProperties` declares a value type (a string, an `int32`, a `date-time`, a `byte`, a model, an array or a map) exposes the extra keys as a string-keyed map of that type, so you read a `Map<String, String>` and never cast. Each extra value is decoded like an element of a map of the same type: a value of the wrong JSON type, an `int32` out of range, an unknown enum value or a model with a missing required property fails the decode with the SDK's serialization error, and a `null` is rejected unless the value schema is nullable. Extras are written back at the top level in their wire form, after the declared properties, and a declared property wins over an extra with the same name. A free-form `additionalProperties` (`true`, an empty schema or no `type`) keeps accepting and returning any JSON value. Constraint keywords such as `pattern` or `maximum` are not checked on extras, as for declared properties.

## Language version floors

The minimum version of each language is the oldest release that its maintainers still support, and it is written in the build manifest of the generated SDK (`pom.xml`, `build.gradle.kts`, the `.csproj`, `package.json`, `pyproject.toml`, the gemspec, `composer.json`, `go.mod`, `Cargo.toml`, `Package.swift`, `pubspec.yaml` and `mix.exs`). A generated README states the same floor as its manifest, and the language page for each SDK is the single place where the floor is explained. The generated READMEs describe how a floor moves: the Node.js, C# and Swift READMEs say that dropping a runtime is a major release, and the Ruby README says that dropping an end-of-life Ruby is a minor release. The current floors are in the table in the [README](../README.md#supported-languages).

## Examples are compiled

Every code fence in a generated README, SKILLS or REFERENCE file that is tagged with the SDK language is built by the SDK's own compiler or type checker in the test suite, and every SDK ships one complete program, `examples/quickstart`, that is built and run against the mock server. A fence is therefore self-contained: it declares its kind (`file` or `statements`) after the language, imports what it uses, and only the reference page builds a model, from the examples and the types of its schema (D970). The oldest supported runtime of node, rust, elixir, python, kotlin and csharp is also exercised by running that SDK's test suite in its image.

## Out of scope

These OpenAPI features are not supported: callbacks and webhooks, Link Objects, XML bodies and the `xml` object, and mutual TLS. Callbacks and links are ignored when the specification contains them. The reasons are in [What is not supported and why](#what-is-not-supported-and-why).

## What is not supported and why

Each item below was weighed and left out on purpose, or deferred to an open issue. The reason is given so that the question does not need to be asked again. Items with an issue number are listed under review in the next section; the others are settled.

### Left out on purpose

* **Server generation, a command-line client and websocket upgrades (D195, D198, D199).** This project generates client SDKs only.
* **ogen's own formats and Go-only options (D193, D194, D196, D197).** Unix time formats, sized and unsigned integer formats, extra Go struct tags and custom Go initialisms are not standard OpenAPI or would fork one SDK from the other eleven.
* **Callbacks, webhooks, Link Objects, XML bodies and mutual TLS.** They need a design of their own and no caller has asked for them, so the generators ignore callbacks and links and the READMEs say so. The tracking issues are #53, #70, #78 and #90.
* **SOCKS proxies.** Only `http://` and `https://` proxy URLs are accepted, and a `socks` URL fails when the client is built. The HTTP libraries underneath do not agree on SOCKS support, and a client that quietly ignored the setting would send traffic outside the proxy.
* **Proxy settings on Swift for Linux.** `URLSession` in swift-corelibs-foundation does not implement the proxy dictionary, so the Swift client raises a `ConfigurationException` instead of ignoring the setting. Supporting it would mean replacing the transport.
* **Ambient proxy settings.** The SDKs use only the proxy you pass in the transport options and ignore proxy environment variables, with one exception: the Kotlin client runs on the Ktor CIO engine, which falls back to the JVM proxy selector (`http.proxyHost` and the system proxy) and cannot be told not to. This is the one settled difference in the proxy behaviour.
* **A `LICENSE`, a `CHANGELOG.md`, CI workflows, pre-commit hooks and a devcontainer in a generated SDK.** The generator does not know which licence text you want or what changed since the last run, and the CI setup belongs to the project that publishes the SDK. Add them in your release pipeline.
* **Feature flags and a generator configuration file (D226).** Every SDK has one fixed shape; the generator options each language page lists are the only switches, and the generated code has no flag.
* **`typeMappings` and `importMappings` (D221).** A type supplied in place of a schema cannot be tested or kept the same in all twelve SDKs; the generator warns when either option is set.
* **Client-side `dependentRequired` and `dependentSchemas`.** No mainstream client generator checks them and the server is the authority. Use a JSON Schema validator if you need it.
* **HTTP/2 and chunked transfer encoding.** The libraries underneath choose the protocol version and reassemble chunks themselves, and the caller sees the same bytes either way, so there is nothing for the SDK to set.
* **Replaying a multipart body on a 307 or 308 redirect in Kotlin, C# and PHP.** The libraries underneath drop or rewrite the body, and a fix means following redirects by hand as the Rust client does. The tests are skipped in those three languages and say why in the test file.

### Deferred to an issue

* **Sequential request bodies (#71).** A request body that is a stream of JSON Lines items or multipart parts is not generated; request bodies stream only as bytes (O5). A caller serialises the items and passes the bytes. A JSON Lines or JSON text sequence request body is therefore a binary body in every SDK, whatever `schema` or `itemSchema` it declares, and generation logs a specification warning for it (#677).
* **Positional multipart parts (#69, D172)** are done in D287, and typed tuples (#85) in D188.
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
* **An enum value keeps its exact characters.** A byte order mark inside an enum value is kept. Go writes it as the `\ufeff` escape because its source cannot hold that character; the other languages write the character itself, so the value on the wire is the same.

## The petstore test tree is opt-in

Decision D251: the generated test suite that checks the generator against the petstore fixture is off by default. A client generated from any other specification gets no petstore test, test template or test-only support file. The option is `generateTests`; set it to `true` only to regenerate the golden. The spec-independent unit tests are a separate option, `generateUnitTests`: they name no model, server, scheme or helper that the document in hand does not generate, so they compile in the SDK of any document.

## D268: A property named like its model takes the `Value` suffix where the language forbids it

**Decision.** A property whose generated name equals the name of the model that holds it takes the suffix `Value` in the languages that forbid a member named like its enclosing type. So the Box property `access_token` in the model `AccessToken` is the C# property `AccessTokenValue`, not `AccessToken.AccessToken`, which C# rejects (CS0542). The same rule holds in Swift (a reference to the type inside its own body resolves to the property) and in Dart (the analyzer's MEMBER_WITH_CLASS_NAME). Java, Kotlin, PHP, Python, Ruby, Node, Go, Rust and Elixir allow the name and keep it. The wire name is unchanged in every SDK: the property still reads and writes the schema's own name.

**Consequences.** A schema with a property named like its model compiles in C#, Swift and Dart (#308). The renamed property is documented under its new name, and its JSON key is the schema's name.

## D269: A schema default is a value of the property's type

**Decision.** In all twelve SDKs a schema `default` of a string format a language types apart from its string (`uuid`, `uri`, `time`, `duration`, `byte`, `binary`, `ipv4`, `ipv6`, `decimal`, `date`, `date-time`) is written as the typed value. The generator parses the declared text once and each language declares only the expression. A parameter in a query, header, path or cookie still sends nothing when the caller leaves it unset. The two language limits are listed in [types.md](types.md#defaults).

**Consequences.** A property that had no default because its text was no value of the type now has one.

## D270: An operation id that repeats, or is written in capitals, gets the same name in every SDK

**Decision.** An operation id that repeats an earlier one in its API class is numbered once, from 0, in all twelve SDKs (`status`, `status_0`). An id written in capitals with a separator, such as `STATUS_r153`, is one word in all twelve: `statusr153`, `Statusr153` or `STATUSR153` as the language's casing writes it. The snake case languages (Python, Ruby, Rust and Elixir) drop the separator as the others do and do not keep it as `status_r153`, and they no longer split the word after its first letter (`s_tatusr153`).

**Consequences.** Node names the second `status` operation `status_0`, not `status_1`. An id that begins with one lower-case letter and then two or more capitals is read as the word it was before the parent generator lowered its first letter, so `APIKey` is `api_key` in snake case, as it is `apiKey` in camel case (#323).

## D285: An error class named like an SDK error takes `Model` before its suffix

**Decision.** The typed error of a schema `Foo` that an error response carries is `FooException`. When that is the name of an error type the SDK declares itself, such as a status class, `NetworkException` or the root error, the typed error is `FooModelException`: the schema `not_implemented` has the model `NotImplemented` and the error `NotImplementedModelException`, which extends the 501 class `NotImplementedException`. The name is the same in all twelve SDKs. The model is not renamed.

**Why.** Both classes are declared in the same namespace, so the SDK did not compile ([#445](https://github.com/mridang/kaminoid/issues/445)). Renaming only the error class leaves every reference to the model as it was. The suffix follows D253.

## D275: A schema named like an operation's Options or Server class takes the `Model` suffix

**Decision.** The Options and Server classes of every operation (`<OperationId>Options`, `<OperationId>Server`, the operation id in Pascal case) are SDK types, and a schema named like one takes the suffix `Model` of D253: the schema `SubmitTicketOptions` next to the operation `submitTicket` is the model `SubmitTicketOptionsModel`, in all twelve SDKs. The spec's operation id keeps its generated class. An operation without an id is read under the id the generator derives from its path. The wire name of the schema is unchanged.

**Why.** Dart, Go, Node and Swift put the options classes and the models in one namespace (one library barrel, a dot-import, one export barrel, one module), so both declared the same name, and SwiftPM refuses two files of one name. The eight other languages keep them apart, but a model has one name in every SDK (D253), so the suffix is applied everywhere. A schema keeps its own name against another schema (the second is numbered), but an SDK type is never renamed, because the operation id is the name in the generated method.

**Consequences.** A spec with a schema that clashes sees that model renamed in all twelve SDKs; a spec without a clash generates the same bytes as before. An id that repeats and is numbered by the parent generator (`status_0`) is not reserved under its numbered name (#333).

## D276: The type an operation prints is decided by the shared generator, with the models

**Decision.** The type of every parameter, request body, response and header is decided once by `OperationTypes` (reached through `SharedModelGenerator.Result.operationTypes()`), from the same graph, names and descriptor as the models, so an operation prints the type of the model it names and imports exactly the models that type names. A reference to an alias prints what the alias stands for (a string alias is `String`, not a model name), an `allOf` of one reference with members that only annotate (a `default`, a restated `type`) is that reference, an inline enum is its base scalar, and a schema that cannot be resolved (an inline object with structure, a missing component) prints the language's generic type and logs a warning; generation never stops on it. An operation prints no field annotation, no nullable wrapper and no item annotation, a set only where the language writes sets outside models, and a free-form object as the language's object type. A synthesised success union takes a component key without `/` or `~`, so every reference to it resolves.

**Why.** The old openapi-generator hooks named a model by its component key, which disagreed with the models the shared generator declared: GitHub (an operation id with a slash) and Cloudflare (an enum reference with a default beside it, and a path parameter that references an alias of an alias) stopped generation in Java, Kotlin and Python, and the other languages wrote a type no file declares (#337, follow-up of #328).

**Consequences.** A spec without these shapes generates the same bytes as before. The operation id `repos/get-contributors-stats` keeps its method name; only the key of its synthesised response union changes.

## D277: What an operation imports, qualifies and decodes is read from its decided type

**Decision.** The models an Options class imports, the names an RBS signature qualifies, and the members of a success union (their type, their variant name and how each is decoded) are read from the type `OperationTypes` decided, never from a printed type string or from openapi-generator's `baseType`, `items` or `dataType`. A member of a success union can be a list, a map, a scalar or a free-form object. A reference to a component whose key is also a key of the language's type mapping (`file`, `binary`) is the model. `MultipleSuccessResponsesRule` writes its union into a copy of each response, so a response component shared by several operations stays as written.

**Why.** Each of these was derived separately from printed text, and each missed the same shapes: a model inside a map or inside a list in a map was not imported or qualified, a success body that was not a model was decoded as a class that does not exist, and the first operation to use a shared response gave its union to every other (#337, #357, #363, #364, #371, part of #300).

**Consequences.** Types and names that compiled and were correct are unchanged. An Options file can gain the import of a model it already named, and lose an import of the models namespace it never used.

**A referenced success response (#817).** A success response written as a `$ref` to `#/components/responses` is a member of the success union like an inline one. The reader of a 3.1 document leaves the reference in place, so `MultipleSuccessResponsesRule` follows it, and writes the union onto a copy so the shared response component is not changed.

## D47: An object parameter is written flat, a model in declaration order and a map in key order

**Decision.** A query, header, path or cookie parameter whose value is an object is written property by property under its wire names, in every style, `deepObject` included. A model keeps the order its schema declares. A map declares no order, so its keys are written in ascending order, as in a JSON body. A property without a value is left out. No parameter style can write an object or an array inside another, so such a value is refused before the request is sent with `Parameter 'p' has a nested value under 'k', which cannot be written in this style`. Before #657 six SDKs sorted the properties of a model in `deepObject`, five wrote a nested value as JSON text, and each refusal had its own wording.

**Consequences.** In Node a plain object literal counts as a map, because it carries no schema; an instance of the model class keeps the declared order. Go starts the message in lower case.

## D278: Names a language owns, deepObject lists and spec text in literals are handled in the shared layer

**Decision.** A reference to a component with properties whose name is also a `typeMapping` key (`File`) is that model. `Thread` and `Environment` in C#, `Thread` in Swift and `Default` in Rust are printed qualified when a model has the name (the rule of D254), so the model keeps its name. A path or body argument that the reserved-word escape would start with an underscore takes the underscore as a suffix where the descriptor says so (Elixir: `quote_`). An array of an inline enum held in a union is an array of the scalar. A `deepObject` parameter whose value is a list is written under its indexes (`expand[0]=a`), and a required `deepObject` object is written without a nil check. Auth URLs and scope names are escaped as string literals of the language, and a Java javadoc example that contains `*/` is escaped as prose.

**Why.** Each shape came from a public description (Stripe, GitHub, Box) and produced a client that did not compile or did not format (#300, #360, #361, #362, #365, #366, #367, #370).

**Consequences.** No public name that compiled before changes. The petstore description holds every shape, so the twelve petstore suites cover them.

## D279: An operation's token is requested and cached for the scopes it declares

**Context.** A Security Requirement Object lists the OAuth scopes an operation needs, but every OAuth authenticator requested the scopes it was configured with, so all operations shared one token.

**Decision.** Owner decision ([#271](https://github.com/mridang/kaminoid/issues/271)). In all twelve SDKs a client-credentials or password authenticator requests the token of an operation with the scopes that operation declares for its scheme, and caches one token per scope set: the order and repetition of the scopes do not matter, and the configured set shares the authenticator's own token. An operation that declares no scopes uses the configured scopes. No operation takes a new argument. When the client holds no credential for the operation's schemes, its single authenticator is scoped in the same way, provided exactly one scheme of the operation names scopes. When several alternatives name the same scheme, the scopes of the first are used.

**Consequences.** A `401` drops the token of the scope set that was rejected and leaves the others. The authorization code, implicit, device authorization and OpenID Connect authenticators are unchanged: their token is the one the user consented to, and a client cannot obtain another scope set without the user. Scopes are requested, not checked: the server decides what the token grants.

## D281: References into a component, unnamed properties and allOf bases that cannot be inherited

**Decision.** Three shapes are rewritten before generation, for all twelve SDKs at once. A `$ref` whose pointer goes below a component, such as `#/components/schemas/Order/properties/status`, is replaced by a copy of its target (a target that refers to itself becomes a component schema of its own). A property whose name is the empty string is ignored with a warning, because no language can declare a member for it and several serialisation libraries read an empty wire name as "use the member's name". A discriminator of an `allOf` base that has no `mapping` and whose property is an enum is ignored with a warning, because without a mapping the discriminator values are the child schema names, which the enum does not hold; the children are then plain compositions of the base.

**Consequences.** A child of an `allOf` base may list an inherited optional property as required, whether or not the base has a discriminator (#430); the property stays optional in the child, because a subclass cannot narrow the type of an inherited member. The child's own validation therefore does not require that property. The petstore `WeeklyRestriction` case pins it in all twelve SDKs. The discriminator property of a mapped `allOf` base stays optional when the base declares it so, and every child keeps it optional with its mapping value as the default (`Vessel`, `Boat` and `Ship` in the petstore description pin it in all twelve SDKs). PHP used to give a child's defaulted optional property the non-null type, which narrowed the base's `?string`; a redeclared inherited property now takes the type the base gives it, so a PHP child's discriminator property is `?string` like the base's, as it already was in the other eleven.

**A base inside a union (#797).** A discriminated `allOf` base may also be a member of a `oneOf` or `anyOf`, or one of two success bodies of an operation. Every SDK holds a union member as a value, never as a subclass of the union, so the base keeps its children and its own decoder still picks the child from the discriminator. Generation used to stop on this shape.

## D282: Annotated wrappers and object keywords on scalars are removed before the inline models are named

**Decision.** An `allOf` of one inline schema and members that only annotate it (a description, a title, `deprecated`, an example) is replaced by that inline schema, which takes the annotations. A schema whose one type is a string, a number, an integer or a boolean loses its `properties`, `required` and `additionalProperties`, with a warning. Both rewrites run in `SpecPreChecks`, before the stock normaliser and the inline model resolver. An inline enum is named from the first letter of its property, so `$template` gives `TemplateEnum`. A field called `other` is read through `this` in the equality of Dart and Kotlin models, and C# turns off `CA1712`.

**Why.** The stock resolver named a model for every `allOf` and for every scalar with `properties`, and no language wrote that model, so a property was typed as a class that did not exist (Box and Plaid: #435, #436, #437, #439, #440, #441). A wrapped `oneOf` was also validated as if it had the properties of its members.

**Consequences.** A property that held only a wrapper now has the inline type directly, so its type is a list, a map or an enum instead of a missing model. The petstore description holds each shape, so the twelve petstore suites cover them.

## D283: Inline objects in a property of a nested allOf become components

**Decision.** An inline object, or an array of inline objects, in a property of an `allOf` that sits inside another `allOf` is hoisted into a component before generation, for all twelve SDKs at once (`HoistNestedAllOfObjectsRule`). The component is named after the owning component and the property (`MeetingRegistrantListRegistrantsItem` for the items of `registrants`), numbered when the name is taken, and the property refers to it. The stock inliner leaves these objects inline, so the SDKs typed the property with a model that was never written (#460).

**Consequences.** A property of a direct `allOf` member, or of the schema itself, is still named by the stock inliner, so no name that compiled before changes.

## D284: A mapped discriminator value may select a variant that is no model

**Decision.** A discriminator value that the document maps to a variant with no generated model (an empty closed object, typed as the free-form object) is kept in `DecidedModel.plainMapping()` and read, together with the models, through `allMapping()`, where `Mapping.plain()` marks it. The model list `discriminatorMapping()` is unchanged, because the imports and class lookups of the languages need a file (#456).

**Consequences.** All twelve SDKs decode such a value as the free-form object of their language and keep the model variants as they were: the test `unions701` checks both in every language. The Node union tests the plain variant by its prototype, because `instanceof object` is not valid TypeScript, and documents it as code instead of a link. Kotlin reads and writes it through the contextual serializer of `Any` that the SDK registers.

## Under review

Nothing below is decided. Each item is an open issue, and the list can change.

* [#69](https://github.com/mridang/kaminoid/issues/69): positional multipart parts with `prefixEncoding` and `itemEncoding` (deferred by D172, then generated in all twelve SDKs by D287).
* [#85](https://github.com/mridang/kaminoid/issues/85): typed tuples for `prefixItems` (done by D188).
* [#111](https://github.com/mridang/kaminoid/issues/111): test the minimum supported runtimes (the code fences are compiled already).
* [#115](https://github.com/mridang/kaminoid/issues/115): cover the Dart browser client and derive the keyword lists from the toolchains.
* [#121](https://github.com/mridang/kaminoid/issues/121): harmonise the generated test suites of the twelve languages.
* [#131](https://github.com/mridang/kaminoid/issues/131), [#134](https://github.com/mridang/kaminoid/issues/134) and [#153](https://github.com/mridang/kaminoid/issues/153): the comparisons with ogen, progenitor and swift-openapi-generator.
* [#189](https://github.com/mridang/kaminoid/issues/189): keep every SDK portable to alternative targets (wasm, GraalVM, AOT, browser).

## D291: A multipart/mixed response with an item schema streams like JSON Lines

**Context.** OpenAPI 3.2 sequential media types include `multipart/mixed`, where `itemSchema` types each part ([#71](https://github.com/mridang/kaminoid/issues/71)). An ordinary `multipart/mixed` object body (a request with named parts) must not change.

**Options.** (1) A new stream type. (2) A third reading mode of the existing JSON Lines stream. (3) Leave it buffered.

**Decision.** Option 2. A 2xx `multipart/mixed` media type that declares an item schema (`itemSchema` in 3.2, `x-oai-itemSchema` in 3.0 and 3.1) is a JSON Lines operation: `<op>Stream` returns the same stream type, typed by the item schema, with no buffered method. The loader and `StreamedMediaTypeRule` mark such a media type with the generator-owned `x-oas32-sequential` extension, because once `itemSchema` has become `schema` a sequential body cannot otherwise be told from a multipart object; only `DecidedStream` reads the mark. The stream class picks its framing from the response: record mode when built for a JSON text sequence, parts mode when the response `Content-Type` is `multipart/mixed`, lines otherwise. Parts follow RFC 2046: the `boundary` parameter names the delimiter, the preamble and epilogue are ignored, part headers are skipped and each part body is decoded as JSON. A blank part is skipped, parts are numbered from 1, a part that does not decode raises a serialization error naming its number and ends the stream, a last part with no closing delimiter is decoded, and a response with no boundary is a serialization error. The tests are `streaming039` to `streaming044` in all twelve languages.

**Consequences.** The petstore fixture gains `exportOrderParts` and the 3.2 fixture `streamLedgerParts`. `OnlyAllowJsonRule` now keeps `multipart/mixed`. Request bodies of sequential types stay deferred.

**Several framings in one response (#560).** A response may offer JSON text sequences and JSON Lines for the same items. The stream reads the framing its response `Content-Type` names (`json-seq`, the JSON Lines types, `multipart/mixed`, and their vendor suffixes) and uses the declared one when the type names none. Test: `streaming045`.

**Events beside JSON values (#766).** Server-sent events are a different stream type, so one stream method cannot read both. A response that declares `text/event-stream` and a JSON Lines or JSON text sequence type keeps the framing it declares first; the other media type is removed from that response, is not sent in `Accept`, and generation logs a specification warning.

## D288: A sensitive value is a SecretString in every SDK, and one predicate decides what is sensitive

**Context.** Issue #253 found that a secret reached the SDKs as a plain string: a `format: password` field, an API key in a header, query string or cookie, and a bearer, basic or OAuth token held by an authenticator. Name lists stopped printers from showing a header value but could not protect a body field or a token. Before fixing the shape, the reference SDKs were checked. OpenAI and Anthropic (Stainless) keep `api_key` as a plain `str`. Stripe's Python SDK keeps `api_key` as a plain `Optional[str]`. Azure's `AccessTokenInfo.__repr__` writes the token in clear text. AWS's Go v2 SDK keeps credentials as plain strings. None of them ships a secret type. The idioms that do exist are per language: pydantic `SecretStr`, the Rust `secrecy` crate, Go's `slog.LogValuer` and `fmt.Formatter`, and PHP's `#[\SensitiveParameter]`.

**Decision.** Every SDK has one public `SecretString` type, with the same shape and the same name in all twelve languages (idiom only changes the casing of the accessor). It holds a sensitive string. The raw value is reachable only through `expose()` (`Expose()` in C# and Go, `expose/1` in Elixir). Every default text, structure or JSON form prints the placeholder `***`, the same literal the Configuration and TransportOptions string forms already use (S15, D237), so one placeholder runs through the SDK instead of two. The placeholder in the issue's example, `[REDACTED]`, is replaced by `***`. Equality compares the values and the hash does not expose the value. The generator marks as secret every schema property or parameter with `format: password` in requests and responses (responses too, as the issue asks), and every credential of a security scheme held by a configuration or an authenticator (apiKey in a header, query or cookie; http basic and bearer; oauth2 and openIdConnect tokens and client secrets). Setters and builders still accept a plain string and wrap it at once. `writeOnly` alone does not mark a value as secret.

**The header rule.** A single predicate, defined once in shared Java, decides which header names are sensitive: the always-sensitive names (authorization, proxy-authorization, cookie, set-cookie, www-authenticate, proxy-authenticate), any name containing key, token or secret, and the apiKey-in-header names of the spec. Every header printer, error renderer and redirect stripper uses that predicate and nothing else. The per-language lists and PHP's extra regex words are removed. A caller's own default headers are stripped on a cross-origin redirect only when the predicate matches their name, in all twelve, so no SDK keeps a separate rule for the caller's headers. A default header with any other name, such as a tenant or a trace id, follows the redirect (`redirects025`, `misc224`, #648).

**Consequences.** Adding a sensitive name is a change to the one shared predicate, not to twelve templates. There is no option that adds names: a caller who needs a header removed gives it a name that contains key, token or secret. The shape of `SecretString` is part of the public API surface and is checked by the ApiSurface specs when the goldens are next regenerated.

**How each language realises it.** Java, Kotlin, C#, Dart, Python, Ruby, PHP, Node, Go, Rust, Swift and Elixir each generate a `SecretString` file from one template with the shared name, accessor and placeholder. Equality compares the raw bytes in constant time in every language, and two models that differ only in a secret are not equal (`equality010`, #649) (`MessageDigest.isEqual`, `hmac.compare_digest`, `hash_equals`, `CryptographicOperations.FixedTimeEquals`, `subtle.ConstantTimeCompare`, a fold over the bytes elsewhere). Rust does not zero the buffer on drop, because that needs `unsafe`; the issue's zeroing promise is therefore not kept in Rust and this is a known gap. Go answers `%v`, `%+v`, `%#v` and `%q` through `Format` and writes a placeholder to `slog`. Elixir prints the placeholder through `Inspect` and `String.Chars`.

**What has landed.** The shared decision is in: `format: password` resolves to the `PASSWORD` scalar kind in every language whose descriptor declares a text for it (`SecretString`), `Shape.secret()` stops a codec from casting or writing the value as it is. All 12 SDKs now hold a `format: password` model property as a `SecretString` whose codec reads and writes the plain string (the wire bytes do not change), and their `ApiKeyAuthenticator`, `BasicAuthenticator` and `BearerAuthenticator` hold the credential as a `SecretString` and take the plain string too. The OAuth 2 and OpenID Connect authenticators of Java and C# do the same. Every `ObjectSerializer.stringify` unwraps a `SecretString`, so a `format: password` parameter (query, header, path or cookie) is a `SecretString` in all 12 SDKs and goes on the wire as its plain value. The header printers of all 12 print one header name list that Java decides (`SensitiveValues`). One documented limit: the Rust scheme authenticators (`{Scheme}Authenticator::new`, which resolve a credential from the environment) take `Option<&str>`, because a generic `Option<impl Into<SecretString>>` argument breaks inference of a bare `None`; the credential is held as a `SecretString` as soon as it is read.

**Public type changes (owner reads this list).** Decided by the owner for issue #253: every change below is made in all twelve SDKs, language idiom aside.

1. A schema property, request or response, with `format: password` is a `SecretString` field, where it was a string. Each model's read accessor returns `SecretString`, and the constructor and setters accept a `SecretString` or a plain string. Serialization writes the raw value on the wire and reads a string back as a `SecretString`.
2. A parameter with `format: password` (path, query, header or cookie) is taken as a `SecretString` in the options of the call, and goes on the wire as its plain value. The plain string is accepted where the language converts it on its own (C# implicit conversion, Rust `From<&str>`, Swift string literal, dynamic languages through the serializer).
3. The credential getters of `Configuration` and of every authenticator return `SecretString` (the API key, the bearer token, the basic password, the OAuth access and refresh tokens, and the client secret), and the setters accept either a `SecretString` or a plain string.
4. A new public type `SecretString` exists in every SDK, with `expose()` (`Expose()` in C# and Go, `expose/1` in Elixir).

Item 1 is in the generated code of the languages listed above; item 2 (a password parameter) is in all twelve; item 3 is in all twelve, with the Rust scheme wrapper limit named above; item 4 is in all twelve.

## D286: Positional multipart encodings are reported, not dropped

**Context.** OpenAPI 3.2 adds `prefixEncoding` and `itemEncoding` to a multipart Media Type Object, for unnamed, ordered parts ([#69](https://github.com/mridang/kaminoid/issues/69)). D172 deferred them because an ordered list of unnamed parts needs a new request body kind and a new public argument in all twelve transports. Until then the stock reader dropped both keywords with no message, so a document that relied on them was generated as if they were absent.

**Options.** (1) Generate the ordered parts now in all twelve SDKs. (2) Keep the keywords out of the loader as before. (3) Carry them to carriers and report them as not generated, as the other 3.2 gaps are.

**Decision.** Option 3. The 3.2 loader moves `prefixEncoding` and `itemEncoding` to the carriers `x-oas32-prefixEncoding` and `x-oas32-itemEncoding` and warns once per media type: that the parts are not generated yet and the body is sent with its named parts only. A positional encoding on a media type that is not multipart is reported as ignored, and one beside `encoding` as exclusive, as the specification requires. Under `strictSpec` each warning fails the run, as any other loader warning does. The generated output is unchanged. Option 1 waits for the public argument shape of an ordered body, which is an owner decision (the design in [docs/design/openapi-31-32.md](design/openapi-31-32.md), R9), and nested `encoding` inside a part is still not read.

**Consequences.** Superseded by D287: the warnings for positional keywords and for valid nested encoding are removed now that all twelve SDKs generate them. The loader still reports a nested encoding on a part that is not multipart, one nested deeper than one level, and one beside `encoding`. Test: `OpenApi32ParserExtensionTest`, the `positional` and `multipart` cases.

## D287: Ordered multipart parts are a list argument, with the encoding chosen by position

**Context.** D172 and D286 left `prefixEncoding` and `itemEncoding` (#69) unbuilt because the SDKs had no unnamed multipart part and no public shape for one. The specification (OpenAPI 3.2, Encoding By Position) says `prefixEncoding[i]` applies to the part at position `i`, `itemEncoding` applies to every later part, the keywords need `itemSchema` or an array schema, and `encoding` is exclusive with them. Nested encoding applies the same rules one level inside a part.

**Options and comparison.** The specification text is the only source checked for every choice. openapi-generator's DefaultCodegen and oapi-codegen's README do not model positional parts at all, so they give no precedent. Stainless, Speakeasy and Fern were not reachable from this environment as published source, so their shapes are not recorded here. The owner asked for a decision without waiting for it, so the choice rests on the specification and the existing SDK shape. (1) A new wrapper type per part, carrying its value and its encoding. (2) One ordered list argument typed by the item schema, with each part's encoding taken from its position. (3) A separate argument per position.

**Decision.** Option 2, in all twelve SDKs, only the idiom differing. A multipart body whose schema is an array (or that declares `itemSchema`) takes one ordered list argument named for the body, its element type the item type of the schema, with no wrapper type. The shared decision (`PositionalEncoding.encodingAt`) gives part `i` the Encoding Object of `prefixEncoding[i]`, else `itemEncoding`, and the wire rule applies that object's Content-Type and fixed headers as D166 does for a named part. An unnamed part has no `name` in its Content-Disposition. The loader carries `prefixEncoding`, `itemEncoding` and a part's nested `encoding`, `prefixEncoding`, `itemEncoding` to carriers (`x-oas32-*`), one level deep, and generation of a nested body is not built yet.

**Consequences.** This is an additive public argument, not a change to existing names. All twelve SDKs now generate the ordered body: the shared model stamps the positional table (`PositionalParts`), and each language sends the list as unnamed parts (`be6a1c8124`, `b0472a2b74`, `9b50d4abf4`). No language needed an impossibility record. The loader no longer warns about positional parts, which D286 had reported. Nested encoding inside a part (`encoding`, `prefixEncoding`, `itemEncoding` one level in) is generated in all twelve SDKs: the part is sent as a multipart body of its own, under its declared multipart Content-Type and with its own boundary, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list. The recorded limit: a binary property of a named nested body is sent as its base64 text inside the JSON form in every SDK, not as raw bytes through the file-part path. Tests: `PositionalEncodingTest`, `PositionalPartsTest`, the per-language view tests, and the positional and nested cases of `OpenApi32ParserExtensionTest`.

**What is an ordered body.** The body of a 3.2 request whose first media type is multipart is ordered when its schema is an array, inline or behind a reference, or when it declares an `itemSchema`, with or without positional encodings (#543). A `prefixItems` tuple is ordered too: the argument is a list of the type all positions share, or of any value when they differ, and not an object with `item0` and `item1` (#544).

## D289: A Go optional nullable property with a default is a three-state field

**Context.** D222 writes a nullable property with a schema default as `null` when it holds null, but in Go a nil pointer is both the null and the unset state, so a struct literal that leaves `Defaults.label` unset writes `null` where the default belongs, and D225 cannot fill the default because nil already means something. The owner asked for a Go field that tells unset, null and a value apart, so that the default is sent when unset, and for the choice to be the standard idiom. The research compared Stainless (`openai-go` and `anthropic-sdk-go`, `param.Opt[T]`, a value struct whose zero value is omitted, with `Null[T]()` for null, and written only for request parameters, not for response models), oapi-codegen (`nullable.Nullable[T]`, a `map[bool]T` whose zero value is unspecified, with the advice never to use `*Nullable`), Speakeasy (`OptionalNullable[T]`, a `map[bool]*T` with the same zero-value and no-`*` rules, read from its templates), Google (`googleapi` JSON structs with `NullFields` and `ForceSendFields` slices beside the field, not on it), AWS SDK for Go v2 and stripe-go (plain `*T` from `aws.String` and `stripe.String`, which can not send null from a model; the null handling was not read beyond the constructors).

**Decision.** A Go optional, nullable property that has a schema default is generated as `Nullable[T]`, a generic struct in the `models` package beside `Set`, whose zero value is unset: `type Nullable[T any] struct { value *T; null bool }`. `NewNullable(v)` holds a value, `NewNull[T]()` holds null, and `IsUnset()`, `IsNull()`, `Get() (T, bool)` and `Ptr() *T` read it. Unset, the model's MarshalJSON writes the schema default, as D225 already does for a non-nullable optional field; null is written as `null`; a value is written as the value. The type is a struct, not a map, because a map allocates and copies by reference, and the `value *T` inside keeps a recursive model finite and lets `T` be non-comparable, so an array or object default (D225) is allowed where Stainless's `Opt[T comparable]` is not. The zero value is unset, so a struct literal gets the default with no constructor, as the existing seeding does for every other optional field.

**Scope.** Only an optional property with a default changes. A required nullable property keeps `*T` because it is always written, so it has two states and the nil pointer is its null. An optional nullable property without a default keeps `*T` too, because null and unset are the same value there in all twelve SDKs (D112), and a third state would make Go differ from the others. Non-nullable properties and the other eleven SDKs are unchanged, because only Go lacks a three-state field.

**Consequences.** This is a public Go type change: a field such as `Defaults.Label` moves from `*string` to `models.Nullable[string]`, and its readers use `Get()` or `Ptr()` in place of a nil test. A model built as a struct literal and a model built with its `New` function both write the default when the field is unset, and a decode that leaves the key out sets the default as a value. `Without<Property>` leaves such a field unset, so it writes the default, as it leaves every other optional field unset. The constraint checks and the exact decimal encoder read the value through `Ptr()`, so a limit applies to a value and never to a null, as before. Test: the runtime is covered by `TestNullable_*` in `test/model_test.mustache`, and the decisions by the Java unit tests named in `go/AGENTS.md` (the presence cell, the form texts, the seeded fields and a rendered Go model).
## D290: Swift keeps URLSession on every platform; Linux proxy and CA pinning are a documented limit

**Context.** The Swift SDK declares macOS 13, iOS 16, tvOS 16 and watchOS 9 and is tested on Linux ([#485](https://github.com/mridang/kaminoid/issues/485), related to [#189](https://github.com/mridang/kaminoid/issues/189)). Built on a Mac, the library compiles for all four Apple platforms; the only Apple failure was the generated tests, where a model named `Category` clashed with the Objective-C runtime type of that name. On Linux, swift-corelibs-foundation `URLSession` has no proxy support (a `TODO` in `EasyHandle.swift`), no per-session CA setting (the CA file is the process-wide `URLSessionCertificateAuthorityInfoFile` environment variable), sends no body on a followed redirect and joins repeated response headers.

**Options considered.** (1) A pluggable transport with `URLSession` on Apple platforms and AsyncHTTPClient on Linux. swift-openapi-generator's runtime does this, but as separate packages: swift-openapi-urlsession says streaming on Linux needs the swift-openapi-async-http-client package, and neither is a dependency of the generated code. Soto uses AsyncHTTPClient everywhere, and Alamofire says it is unsupported on Linux because of swift-corelibs-foundation gaps. (2) Add AsyncHTTPClient as a Linux-only dependency of the SDK. It brings swift-nio, swift-nio-ssl, swift-nio-http2, swift-nio-extras, swift-log and swift-algorithms into every Linux consumer's build, and a second implementation of the buffered call, the streams, redirects, decompression, cancellation and timeouts that `DefaultApiClient` already has, which would have to stay byte for byte equal to the first. (3) Keep `URLSession`, document the limits, point to the supported ways around them, and leave the transport replaceable through `ApiClient`.

**Decision.** Option 3. `DefaultApiClient` stays on `URLSession` on every platform. A proxy, a CA path or `verifySsl(false)` on Linux still throws a `ConfigurationException`, and its message now names the ways out: the `https_proxy` and `http_proxy` environment variables that libcurl reads, the `URLSessionCertificateAuthorityInfoFile` environment variable, or an `ApiClient` of the caller's own on AsyncHTTPClient. The other two gaps are already closed or harmless: the SDK sends a 307 or 308 body again itself, and a joined header is the same value RFC 9110 5.3 defines, with `Set-Cookie` split by the SDK. Because the vendors compared put the second transport in an opt-in package, a later `ApiClient` package for AsyncHTTPClient fits the same shape and is not a breaking change.

**Consequences.** No public name or type changes. A generated test helper aliases every model named `Category`, `Protocol`, `Method`, `Selector` or `Ivar` to the SDK's own type, which fixes the macOS test build. The generated tests need Docker and the macOS-only testcontainers-swift, so they build on macOS and Linux only. CI cannot build for Apple platforms: the owner adds a macOS job that runs `swift build` and `xcodebuild build` for the iOS, tvOS and watchOS simulators against the generated Swift SDK (the edit is in the pull request).

## D296: A schema key becomes one model name by the same rule in every SDK, and a name is never empty, accented or longer than 128 characters

**Context.** [#282](https://github.com/mridang/kaminoid/issues/282) asked what the established generators call models with dotted, long and symbol-laden keys, before any rule is chosen. The comparison is in [model-names.md](comparisons/model-names.md).

**Options.** (1) Keep the full key as one PascalCase name. (2) Take the last dotted segment when it is unique. (3) Drop repeated words. (4) Honour a name extension.

**Decision.** Option 1 stays: it is what OpenAPI Generator, oapi-codegen and openapi-python-client do (Kiota alone uses a namespace), and the last segment (option 2) renames a type when a sibling is added. Options 3 and 4 are declined. Four defects of the shared naming layer (`NamePipeline.typeName`) are fixed for all twelve SDKs: a letter with a mark is written without it (`Café` is `Cafe`); a key with nothing to name a type from is `Model` and eight hex digits of a hash of the key; PHP no longer turns a symbol between letters into a word break, as the other eleven do not; a name over 128 characters is cut and ends in `_` and a hash of the whole name, so the class and its file agree. Keys that give one name are numbered in key order (`String.compareTo`), not in document order, in every language.

**Consequences.** These public type names change (before, after): `Café` `Caf`, `Cafe`; a key such as `用户` or `_` had no name, it is `Model<hash>`; in PHP only, `a$b` and any key with one of the symbols `! " # $ % & ' ) * + , ; < = > ? @ ^ ` { } ~` between letters `AB`, `Ab`; any name over 128 characters (none in the benchmark specs; Twilio's longest is 107); of two keys with one name, the first in key order keeps it, so where the document wrote the later key first the names swap (`model` then `Model`: `Model` was `Model2` and `model` was `Model`; now `Model` and `Model2`). Of `status`, `STATUS`, `Status` written in that order, `STATUS` keeps `STATUS`, `Status` is `Status2` and `status` is `Status3`. Pinned by `NamePipelineTest` and `AbstractBetterCodegenTest` (`modelNamesOfExoticKeysAreTheSameInEveryLanguage`, `aKeyInAnotherScriptIsNamedFromAHashInEveryLanguage`, `aVeryLongModelNameIsCutTheSameWayInEveryLanguage`) and by catalogue `models025` in all twelve SDKs with the fixture `Warehouse.stock-entry.Café`.

## D292: Generation removes its quadratic lookups first, and parallelises only the per-file work it owns

**Context.** A large spec generated one SDK on one busy core ([#471](https://github.com/mridang/kaminoid/issues/471)). Measured for Java on the OpenAI spec (4.4 MB, 3,907 files, `-Xmx1500m`, formatter skipped, JFR execution samples of the whole run): 22.4 s wall, 50.5 s CPU, so 2.3 cores, most of them the JIT and the collector. The main thread spent about 68% of its samples in `generateModels` (of which `toModelName` called by upstream's `updateCodegenPropertyEnum` was 35% and `sameComponents` 12%), 10% in `generateApis`, 8% in the parse and configure step, and only about 4% rendering and writing templates. PHP spent a further 26% of its samples in the line-length guard.

**Options.** (1) Render and write the files on several threads. (2) Run the languages at once. (3) Compute the model and operation decisions on several threads. (4) Remove the repeated work first, then parallelise what is independent per file.

**Decision.** Option 4. Repeated work removed, each with byte-identical output (five languages diffed over the whole output tree): `toModelName` is memoised and cleared when the numbering is reassigned; `sameComponents` compares the two ordered maps pairwise instead of hashing every entry on every call; the import tables of the decided models are built once per set of decided models instead of once per model; the models that compose a base are indexed once instead of scanning every model per base; and `RawSpecReader` parses the raw document once for its ten readers instead of ten times (the cache key is path, change time and size). Result: Java 22.4 s to 11.4-12.8 s wall, PHP 22.8 s to 13.5 s, Elixir 19.4 s to 12.0 s, Go 19.6 s to 11.2 s, Python 26.3 s to 12.4 s. The line-length guard (PHP, Elixir) now marks files on `generationThreads` threads (option, then the system property `codegen.threads`, then the number of processors; 1 is the old behaviour): 3.5 s to 1.7 s on 8 threads for PHP. The files are handed out in sorted order and a failure is reported for the first failing file, so the output does not depend on the thread count.

**Not parallelised, and why.** Rendering and writing templates is about 4-7% of the run, and the loops that do it are inside upstream's `DefaultGenerator`, which writes each file as it decides it from state the codegen mutates (the model maps, the file list, the codegen fields the templates read). Hooking them needs a `DefaultGenerator` subclass that every caller (the CLI, the Maven plugin) would have to use, for at most a 5% gain. The model and operation decisions run in `postProcessAllModels` and `fromOperation`, which are barriers over shared mutable maps; the shared model pipeline (`SharedModelGenerator`, about 11%) has a renderer with a current-model field and lazily built caches, so it is not pure. The upstream `updateCodegenPropertyEnum` still scans every component once per enum property; that is upstream code. Languages already run at once in the Maven suite (`parallel=methods`, the twelve `Generate*ClientTest` classes and the specs under the JUnit fixed pool), so no change was made there. The benchmark runner still parses the spec once more for its title; that is benchmark tooling only. Core use stays near 3.2 cores for the whole JVM (user plus system CPU over wall time, 2.3 before), because the remaining time is the single-threaded upstream loop.

**Consequences.** `generationThreads` and `codegen.threads` are new, with no effect on any generated byte. `LineLengthGuardTest` generates with 1 and with 8 threads and compares the trees. Since the model stages and the file writes run on the shared pool as well, the value 1 also makes them serial ([#644](https://github.com/mridang/kaminoid/issues/644)): that run is the reference the thread-count tests compare with, on a document with more than two thousand schemas.


## D294: A success media type with its own schema gets a method of its own

**Context.** D261 typed the plain method from the primary success media type and left every other type to the raw-response call with an explicit `Accept`, so a caller who wanted the `image/jpeg` body of an operation whose primary type is JSON got no typed method ([#270](https://github.com/mridang/kaminoid/issues/270), point 2).

**Options.** (1) Suffixed methods that keep the plain method as it is. (2) Suffixed methods that also change the plain method's return type. (3) One method returning a union decoded by the response `Content-Type`.

**Decision.** Option 1, in all twelve SDKs through the shared generator alone (`ResponseMediaVariants`; no template changed). An operation with at most one request media type whose success responses declare several media types gets one extra method for each type, other than the primary one, whose schema differs from the primary type's schema and that an SDK can read: a JSON type, or a body that is a string or binary. The method is named like the request variants (`MediaTypeVariants` suffixes: `getPetPhotoJpeg`, `getPetPhotoPng`), is typed from its own schema, and sends only its type in `Accept`. The plain method keeps its name, return type and declared `Accept`. Types that share the primary schema (`getPetPassport`), XML and multipart types and streaming types get no method; an operation that also has several request types, or that mixes a stream (D120), keeps its current methods.

**Consequences.** Additive: `getPetPhotoJpeg` and `getPetPhotoPng` (and their Options and `WithHttpInfo` forms) in every SDK. Tests: `operations502` and `operations503` in all twelve; unit test `ResponseMediaVariantsTest`.

## D295: Headers of an error response are read through a type named for the status

**Context.** D168 typed only the headers of 2xx responses; the headers declared on a 404, a `5XX` or a `default` response were reachable only raw from the error ([#269](https://github.com/mridang/kaminoid/issues/269), point 4). Error classes are shared per status across operations, so one operation's headers cannot become fields of the class.

**Options.** (a) A type per operation and status, read from the caught error's response headers. (b) Per-operation error subclasses. (c) Error classes parameterised by a headers type.

**Decision.** Option (a), in all twelve SDKs. Every non-2xx response that declares headers gets `<Operation><Status>ResponseHeaders`, built and read exactly like the 2xx type of D168 (`from`, `from_headers` or the language's spelling, taking the error's response headers). The status is the code (`404`), `Client`, `Server`, `Informational` or `Redirection` for a `4XX`, `5XX`, `1XX` or `3XX` range, and `Default`. Each response has its own type, so a header name may repeat across statuses. A type shared by the methods of one operation is written once.

**Consequences.** Additive. The petstore `getMemo` declares headers on its 404 and `5XX`; tests `headers802` and `headers803` in all twelve; unit tests in `DecidedResponseHeadersTest`.

## D297: A multipart part that lists several content types takes the caller's choice

**Context.** An Encoding Object `contentType` may list several types (`image/png, image/jpeg`) or a range (`image/*`). The SDK sent no Content-Type for such a part, so the caller could not say which type the bytes have.

**Options.** (a) Send the first listed type. (b) Keep the default and give no way to choose. (c) An optional `<part>ContentType` string on the Options type, checked against the list or range.

**Decision.** Option (c), in all twelve SDKs, decided in the shared layer (`FormFieldEncoding` records the list, `DecidedParameter.partChoices()` and `partTypeOption()` expose it). The comparison ignores case and parameters and honours `type/*` and `*/*`. A type outside the list raises the serialization error `Part '<part>' content type '<type>' is not one of: <list>` before anything is sent. When no type is given the wire bytes are as before.

**Consequences.** Additive. The petstore `attachPetImage` has a part listing two types; tests `serializationwire504` to `serializationwire506` in all twelve; unit tests in `FormFieldEncodingTest`.

## D298: A multipart part header with no fixed value takes the caller's value

**Context.** D166 sends part headers whose schema fixes a value. A header with no default, const or single enum value was dropped, so the caller could not send it.

**Options.** (a) Keep dropping them. (b) A map of extra headers per part. (c) One optional `<part><Header>` string on the Options type per such header.

**Decision.** Option (c), in all twelve SDKs. A supplied header is sent after the fixed ones in declaration order. A value with a control character other than tab raises the serialization error `Part header '<Header>' of part '<part>' contains a line break or control character`. An absent value sends no header. Content-Type and Content-Disposition are never taken. Positional and nested parts (D287) do not get these fields.

**Consequences.** Additive. The petstore `attachPetImage` note part declares `X-Note-Id` (variable) and `X-Note-Format` (fixed); tests `serializationwire507` to `serializationwire509` in all twelve.

## D299: Each SDK has a native transport and a browser transport, chosen by target, with the same capabilities and the same refusals

**Context.** D110 declared the Rust `wasm32-unknown-unknown` target unsupported. [#189](https://github.com/mridang/kaminoid/issues/189) asks that every SDK stay portable to browsers and WebAssembly, and Dart (a conditional import of `default_api_client_web.dart`) and Node (the `#transport` import map entry) already pick a transport per platform. The Rust crate failed on `wasm32-unknown-unknown` in layers: a multi-threaded Tokio and `fs`, a `uuid` with no random source, the C library behind `zstd`, a reqwest that has no proxy, TLS root, redirect or streaming-body API on `fetch`, and futures that are not `Send` ([#510](https://github.com/mridang/kaminoid/issues/510)).

**Options.** (a) Keep Rust native only and document it (D110). (b) `cfg` branches through the shared transport. (c) One browser backend file chosen by target, behind the same shared transport, with a `Send` marker that leaves every public and private signature as it is. (d) A `MaybeSend` alias or `?Send` futures, which change the signatures.

**Decision.** Option (c). A web transport never changes the public API of an SDK: every option and type stays, and what `fetch` cannot do is stated the same way in every language. In Rust, `platform_native.rs` and `platform_wasm.rs` hold everything that differs, `lib.rs` compiles one of them, and the shared transport reaches the platform only through `crate::platform`. The web transport (Dart web, Node fetch and Rust wasm alike) refuses a proxy, a custom CA certificate and disabled TLS verification when the options are built, with the same message on every platform (a `ConfigurationException::InvalidArgument` in Rust), collects a request body before it sends it, leaves content decoding to `fetch` and so advertises no encoding of its own, and lets the browser follow redirects. A file body keeps its constructor and fails when it is opened, with a message saying a file path is not available on the web. The `Send` bounds stay because the futures and responses of reqwest's web client are wrapped in `send_wrapper::SendWrapper`, which is sound on a single-threaded target. The native dependencies (`flate2`, `brotli`, `zstd`, the multi-threaded runtime, `fs` and rustls) are in a native-only dependency table.

**Consequences.** Supersedes D110. The target is `wasm32-unknown-unknown` only: reqwest has no web client for `wasm32-wasip1`. The crate compiles for the web (`RustWasmSpec`, opt-in with `-Dwasm.rust=true`); running it in a browser is not tested, and `std::time::Instant`, which the transport uses for deadlines, panics on that target until it is replaced. No public type or signature changes.

## D300: A Rust SDK with more than 3000 models is split into a workspace of crates

**Context.** rustc keeps a whole crate in memory while it expands the serde derives. The Cloudflare specification has 10,273 models, and `cargo check` of one crate was killed by the out-of-memory killer at about 15 GiB (#493). Without the serde derives the same models need a third of the memory, and dropping `Hash`, `PartialEq` or `Default` saves only 7 to 13 percent each, so a smaller derive set does not fix it.

**Options.** (a) Box large fields or drop derives, which does not bring the memory under the limit and changes the types of every SDK. (b) Put the models behind Cargo features, which still compiles one crate when a user turns them all on. (c) Split the models into dependency-ordered crates, as the AWS SDK for Rust, the Google Cloud SDK for Rust and async-stripe split theirs.

**Decision.** Option (c), in the shared Rust layout, for a specification with more than 3000 models (`modelsPerCrate` sets the size). Models go into crates of about 2600 models. Models that name each other in a cycle stay together, and a crate depends only on the crates before it (`RustModelChunks`). The modules the models read (`date_time`, `json_value`, `object_serializer`, `secret_string`, `proto_duration`, `base64_serde` and the generic exception types) go into one core crate. The SDK crate re-exports all of them, so every public path stays the one a single crate has. A model file is moved as it is: each model crate re-exports the core modules and the earlier model crates at its root, so `crate::date_time` and `super::Pet` name the same items. A specification with 3000 models or fewer stays one crate and its output does not change.

**Consequences.** Large specifications only. The peak memory of the largest crate is about 4.5 GB. `cargo fmt --all` formats the workspace. Unit tests in `RustModelChunksTest` and `RustWorkspaceLayoutTest`.

## D301: The C# SDK builds for Blazor WebAssembly and WASI, and its browser transport follows D299

**Context.** [#512](https://github.com/mridang/kaminoid/issues/512) asks for the C# SDK to be built for WebAssembly, as Go, Rust and Dart already are. The committed golden compiled for `browser-wasm` and `wasi-wasm`, and a Blazor WebAssembly app built against it, with no change, because .NET compiles to the same IL and reference assemblies on every target. The compile does not show the browser problem: the platform analyzer (CA1416) reports that the browser does not provide the proxy, the custom root and certificate-validation handler, the redirect and cookie policy of `HttpClientHandler`, `BrotliStream`, `X509Chain.Build` and MD5 (digest authentication). A call to one of them throws `PlatformNotSupportedException` at run time, so a clean build does not prove the browser works.

**Decision.** The browser transport is the one D299 describes. On `OperatingSystem.IsBrowser()` the client is `new HttpClient()` with the browser's own handler and no handler configuration. A proxy, a custom CA bundle or disabled TLS verification is refused when the options are built, with an `ArgumentException` whose message is the same as the Dart and Rust refusals. The SDK sends no `Accept-Encoding` of its own, passes on a body the browser has decoded, and leaves redirects and cookies to the browser. Digest authentication computes MD5 in managed code (RFC 1321), because the browser has no MD5. The guards are run-time checks, not compile-time symbols, because a consumer compiles the SDK once for its own target. The public API does not change; every change is `internal` or `private`.

WASI is compile-only. The build succeeds, and `CSharpWasmSpec` checks it, but the analyzer reports `BrotliStream` and `System.Net.Mime.ContentType` as unsupported on WASI, so the HTTP transport is not supported there.

**Consequences.** `CSharpWasmSpec` runs the browser analyzer over the SDK and builds a Blazor WebAssembly app and a WASI console app against it. It is opt-in with `-Dwasm.csharp=true` and is never enabled in CI, because the .NET WebAssembly workloads are large. Running the SDK in a browser is not tested. The Rust and Dart transports are unchanged.

## D302: The Java SDK builds with GraalVM native-image, and its reflection metadata covers every class Jackson and the codecs load

**Context.** [#514](https://github.com/mridang/kaminoid/issues/514) asked whether the Java SDK builds ahead of time with GraalVM native-image and whether Graal's experimental wasm backend builds it. The reflection metadata the generator shipped listed the models and their inline enums only. A native binary of the petstore then failed at run time: Jackson could not find the `build` method of a model's nested `Builder`, could not construct a nested tuple or union codec, and `Class.forName` of the zstd codec loaded its native library, whose failure is a `LinkageError` and not the `ClassNotFoundException` the code caught, so a client crashed on its first request.

**Decision.** The reflection metadata registers, for every model, its nested `Builder`; for a tuple, its serializer and deserializer; for a union that is not a discriminated base and does not extend its variants, its deserializer; and the optional brotli and zstd codec classes. A codec whose class or native library cannot load is unavailable: the client does not advertise it and a response in that encoding fails with the usual unavailable-library error, whether the failure is a `ClassNotFoundException` or a `LinkageError`. `JavaGraalWasmSpec` builds the petstore with native-image and runs the binary, opt-in with `-Dwasm.graal=true`.

**Consequences.** Native-image works for the SDK's own types. zstd is not available in a native image, because its native library cannot be loaded there. The Graal wasm backend (`native-image --tool:svm-wasm`, Oracle GraalVM 25, binaryen 120) builds a program that uses only the models and the object mapper, and it does not build the client: it cannot analyse `Thread.isInterrupted` reached through the JDK's HTTP client and its threads. That failure is Graal's, is recorded on #514, and does not block. No public type or signature changes.

## D303: The Java SDK stays blocking, and JSPI is the route to a JS host

**Context.** [#525](https://github.com/mridang/kaminoid/issues/525) asks for every SDK to run on a WebAssembly JS host, where HTTP goes through `fetch`, which returns a Promise. The Java client blocks the calling thread. GraalVM Web Image has one Java thread. `Unsafe.park` throws, `Thread.start` does nothing and virtual threads throw, so a blocking call has nothing to wait on. A spike showed that a `CompletableFuture` completed from a `fetch` callback works and that `future.get()` traps.

**Options.** (a) An async-only Java client. (b) A second async client beside the blocking one, as in [#529](https://github.com/mridang/kaminoid/issues/529). (c) Keep the blocking client and let blocking code suspend on a Promise with JSPI on a JS host.

**Decision.** Option (c). Stainless, Speakeasy, Fern and the AWS SDK give Java two clients or two return types for the same operations. Kiota went the other way and removed its futures. An async-only client would break every current Java user and would still need the same change in the other eleven SDKs. The twelve SDKs share one API shape, so a second async surface in Java would have to be built in the other eleven as well. Virtual threads already give the blocking style its concurrency on Java 21 and later. On a JS host a loader would wrap one named `@JS` import in `WebAssembly.Suspending` and the `main` export in `WebAssembly.promising`, and the generated JS would stay as Graal wrote it. A spike proved this on a small program. Graal has no option for it today. The mechanism, its tests and its limits are in `docs/design/wasm-and-wasi-support.md`.

**Consequences.** No public type or signature changes. The wasm transport must call the suspending import itself, so `future.get()`, thread pools and `java.net.http` stay unavailable on that target. JSPI needs Node 25 or later, or `--experimental-wasm-jspi` on Node 24, and a browser from Chrome 137, Firefox 153 or Safari 27. The loader reads names inside Oracle's generated output, so the implementation pins the Graal version and adds a spec that detects a change. Neither exists yet. The async client in #529 is parked until a user needs it.

## D304: An upstream upgrade does not change the generated SDKs

**Context.** [#542](https://github.com/mridang/kaminoid/issues/542) moves the generator from OpenAPI Generator 7.22.0 to 7.28.0. The newer release rewrites OpenAPI 3.1 documents differently before a generator sees them, so model names, property types and comments of a published SDK would change although neither the document nor our templates did. The difference is a handful of files in the petstore SDK and about seventy in the shape matrix SDK, in every language.

**Options.** (a) Accept the new output, which removes and renames public models of SDKs that are already in use. (b) Stay on the old release, which also gives up its parser and security fixes. (c) Take the new release and undo the rewrites that change the output in the shared layer.

**Decision.** Option (c). `StableOpenAPINormalizer`, the base of both normalisers, undoes four rewrites: the value schema of a map is replaced with its normalised copy, a map's own OpenAPI 3.1 types are rewritten, an untyped schema keeps its description and its additional properties, and a scalar schema loses its `oneOf`. `KeepTitledSchemasApartRule` stops the inline model resolver from merging schemas that share a title and differ only in their description or example. `AbstractBetterCodegen` ignores the mapped imports upstream now adds to an operation, because the import planner owns them. Each override names the rewrite it undoes, so one can be deleted later to adopt the upstream behaviour in all twelve languages at once.

**Consequences.** The output for the petstore, matrix and matrix32 documents is byte-identical to the one 7.22.0 produced. Keeping the description of an untyped property is an improvement that is left for a change of its own, because it changes the goldens. Unit tests in `PreNormalizerTest` and `KeepTitledSchemasApartRuleTest`.

## D305: The OpenID Connect discovery document is checked by one rule

**Context.** [#582](https://github.com/mridang/kaminoid/issues/582) found the discovery document checked differently in each SDK. Ten accepted a document without an `issuer`. Ten fetched the document over clear text from any host. What counted as a loopback host differed in five ways, and PHP and Swift took any name that starts with `127.`, such as `127.example.com`. A `max-age` too long for an integer was one year in some SDKs and one day in Java, Go and Rust.

**Decision.** The strict reading of OpenID Connect Discovery 1.0 holds in all twelve. The document must name an `issuer`, equal to the discovery URL without `/.well-known/openid-configuration`; a trailing slash is ignored. The discovery URL and both endpoints must be https, or http on a loopback host. A loopback host is `localhost`, an address of `127.0.0.0/8` or `::1`. A discovery URL that is neither is refused as an argument error before any request; an unusable document is the SDK's serialization error, with the same text in every language. An over-long `max-age` is the one-year ceiling.

**Consequences.** An identity provider that omits the issuer no longer works, which the specification does not allow. A discovery URL on plain http works only on the local machine: a test setup that uses a container name or `idp.localhost` needs https or a loopback address. Go gains one sentinel error, `ErrInsecureDiscoveryURL`.

## D306: A wrong timeout or stream setting is refused with one message, wherever it is set

**Context.** [#593](https://github.com/mridang/kaminoid/issues/593) and [#584](https://github.com/mridang/kaminoid/issues/584) found the same setting checked on one path and accepted on another. Node and Ruby took any `timeout` on direct construction of the transport options, Elixir took one that is not an integer, and Ruby, Node, Go and C# had their own text for a refused per-call timeout. Seven SDKs accepted any `maxReconnects`, `reconnectDelay` and `maxEventBytes`, so a `maxReconnects` of -5 reconnected for ever.

**Decision.** A setting has one rule and one message on every path. The timeout is null or a positive number of milliseconds, at least one: `Invalid timeout: must be a positive number of milliseconds (got N)` on the builder, on a public constructor and on a call. The stream settings are checked before the first request: `Invalid maxReconnects: must be -1 or more (got N)`, `Invalid reconnectDelay: must not be negative (got N)` and `Invalid maxEventBytes: must be positive (got N)`. Each is the argument error of the language. Go writes the first word in lower case and wraps `ErrInvalidTimeout` or `ErrInvalidStreamOption`; Swift and Rust raise their `ConfigurationException`.

**Consequences.** A value that was accepted and silently changed the behaviour of a stream now fails before anything is sent. Ruby no longer accepts a `max_event_bytes` of 0. Swift and Rust gain one case on `ConfigurationException` for a stream setting. A Rust `Duration` cannot be negative, so Rust has no refusal for the reconnect delay.

## D307: One grammar reads a Retry-After header

**Context.** [#580](https://github.com/mridang/kaminoid/issues/580) found the header read by the lenient number and date parsers of each language. `1e1` was ten seconds in one SDK and nothing in another, some accepted a signed number, `Infinity` or an ISO 8601 date, and the two obsolete forms of an HTTP date worked only in some. The event-stream reconnects of PHP and Ruby had a second reader of their own.

**Decision.** The value is digits with an optional fraction, or an HTTP date in one of the three forms of RFC 9110: `Sun, 06 Nov 1994 08:49:37 GMT`, `Sunday, 06-Nov-94 08:49:37 GMT` and `Sun Nov  6 08:49:37 1994`. The names are case-sensitive and the date must exist. A two-digit year is the latest one that is at most 50 years ahead. The wait is at most 60 seconds and a date in the past is no wait. Any other value is ignored, and the normal backoff applies. The retries and the event-stream reconnects use the same reader.

**Consequences.** The fraction is not in RFC 9110 and stays because servers send it. A header in any other format, which some SDKs used to honour, now gives the backoff in all twelve.

## D308: The image starts from an AOT cache

**Context.** More than half of the CPU time of a cold run on a large document is the JIT compiler ([#568](https://github.com/mridang/kaminoid/issues/568)). JVM flags and the JDK 25 AOT cache change that without a source change ([#570](https://github.com/mridang/kaminoid/issues/570)). A change was to be kept only if it is at least 5 percent faster in wall time, costs no more CPU and changes no byte.

**Options.** (a) Another collector, compact object headers, a fixed heap, fewer compiler threads or other compilation limits. (b) An AppCDS archive. (c) An AOT cache recorded in the image. (d) An AOT cache together with flags of (a).

**Decision.** Option (c), recorded over all twelve languages on the petstore document. In the image, over eight runs each compared with the runs before and after it, Go on the Cloudflare document takes 32.4 s instead of 34.4 s, which is 5.6 percent and only just over the limit (single runs gave 2.7 to 8.3 percent). The petstore document takes 2.2 to 2.3 s instead of 3.6 s in Go, Python and Java, because start-up is most of a small run. None of the flags in (a) reached 5 percent alone. The parallel collector on top of the cache was one point faster, which is within the noise, and used about 900 MB more memory. Higher C2 thresholds cut the CPU time by about a fifth but gave a smaller gain in wall time than the cache alone.

**Consequences.** The image is about 66 MB larger and its build runs the generator once, so a build in which any language fails to generate the petstore document fails. The options live in `etc/generator.jvmopts`, and `etc/benchmarks/run.sh` records its own cache, so the benchmark runs as the image does. The flags that were left out here were measured again in combination and three of them are set now (D346).

## D310: Every construct OpenAPI allows loads with validation on

**Context.** A run validates the document unless `--skip-validate-spec` is given, and any message of swagger-parser ends it. The 3.1 reader reports constructs that the specification allows: the 3.2 fields the loader (D150) left in place, a 3.2 response with no `description`, an operation with no `responses`, and a boolean schema as a component or as the schema of a media type, parameter or header (#572, #597, #598). The values the parser drops were also read again only from a local file, so a document at a URL lost them without a warning (#573).

**Decision.** `ReadableDocument` visits every object of the document by its type, also in callbacks, webhooks, links and `components`, and leaves nothing the 3.1 reader reports although the specification allows it. A field that no version of OpenAPI knows is still reported. The 3.2 loader always runs it; a 3.1 document is read a second time through it only when the reader had messages. `true` is the empty schema and `false` is `{not: {}}`, and both generate the any type. A 3.2 security requirement that names its scheme by URI names the component instead (#574); a component name wins over a URI, and a key that resolves to no scheme of the document is a specification warning. The summary of a response that is a reference, or that sits in a referenced path item, is the summary of its target, and a summary beside the reference wins (#581). The document as written is read once per location, from a file, a URL (with the same authorisation) or the class path, so the SDK does not depend on where the document came from. Its size does not matter either: every reader takes the code-point limit of swagger-parser, which the generator raises from the 3 MB of SnakeYAML to 50 million unless the system property `maxYamlCodePoints` is set (#716).

**Consequences.** A security scheme or a summary in another document is not followed: the first is reported and the second is left out. Tests: `ReadableDocumentTest`, `SpecDocumentsTest`, `RawSpecReaderTest` and `GenerationRunTest`, which generates all twelve SDKs from the 3.2 fixture with validation on, from a file and from a URL, and compares them.

## D311: The keywords beside a schema reference, and unevaluated properties, shape the model

**Context.** In OpenAPI 3.1 and 3.2 a schema `$ref` is an ordinary keyword and its neighbours apply as well. The stock normaliser composes them only when an annotation such as a `description` is present, so `{$ref: Pet, properties: {...}}` lost its properties without a warning, and the Java SDK did not generate (#599). `unevaluatedProperties` was read for the value `false` only: a schema as its value was ignored (#592), and `false` closed a model whose extra properties a pattern or `additionalProperties` admits, so an SDK rejected keys that its own schema allows (#600).

**Decision.** `ComposeReferenceSiblingsRule` turns a reference with a neighbour that shapes the value into an `allOf` of the reference and those keywords. An `enum`, `const` or `items` beside a reference to a scalar or a list gives an enum or a list of the target's type instead, because there is no model to compose with. As in a written `allOf`, `required` alone narrows a component and changes nothing inline. A 3.0 document is untouched, since 3.0 ignores the neighbours. `NormalizeUnevaluatedPropertiesRule` gives a schema in `unevaluatedProperties` the place of `additionalProperties`, so the extra keys of an `allOf` are typed; beside patterns with another value schema the extras are free-form ([D185](#d185-pattern-properties-type-the-extra-properties)). `unevaluatedProperties: false` closes a model only when neither the schema nor one it composes says what its extra properties are.

**Consequences.** All twelve SDKs take the change from the shared document, so no template changes, and the petstore output is the same. The key patterns are not checked (D185), so a model with typed extras cannot also refuse an undeclared key. Tests: `ComposeReferenceSiblingsRuleTest`, `NormalizeUnevaluatedPropertiesRuleTest`, `SpecPreChecksTest` (each spelling gives the SDK of its known form in all twelve) and the `Js...` shapes of both matrix documents.

## D312: Binary content needs no `format: binary` in OpenAPI 3.1

**Context.** Since 3.1 `format: binary` has no meaning. A file is a media type with no `schema`, a schema with a `contentMediaType` and no `type`, or an empty schema for a multipart part. The generators knew the 3.0 form only, so such an upload took no body, such a download returned nothing and such a part was an untyped value (#595).

**Decision.** `BinaryContentRule` gives each of them the 3.0 form before any other step in a 3.1 or 3.2 document. A request body or a `2xx` response with no schema is binary for a binary media type and any JSON value for a JSON one. A JSON body with no schema on a GET, HEAD or DELETE stays without one, because such documents declare it only to carry examples (#391). A text, XML, form or sequential media type and an error response stay as they are. An empty multipart part is a file unless its Encoding Object names a JSON or text type. When a component is both a form and used elsewhere, its empty properties stay any value.

**Consequences.** An operation of a 3.1 document whose JSON body or success response had no schema now has a body argument or a return value of the any type. Tests: `BinaryContentRuleTest` and `SpecPreChecksTest`.

## D320: One reading of integers, uuids and string decimals, and one order for keys and sets

**Context.** An audit ([#658](https://github.com/mridang/kaminoid/issues/658) to [#663](https://github.com/mridang/kaminoid/issues/663), [#666](https://github.com/mridang/kaminoid/issues/666) to [#668](https://github.com/mridang/kaminoid/issues/668)) found payloads that some SDKs decoded and others refused, because the text went to the language's own parser and each parser reads a different set. It also found that a map in a model was written in insertion order by some SDKs and in key order by others, and that the READMEs said a `uniqueItems` array is not sorted while every SDK sorts it.

**Options.** (a) Let each language keep its parser's grammar and document it. (b) Test the text against one grammar before the native parser reads it.

**Decision.** Option (b), with the strict form most SDKs had. An integer is written in plain digits, so `1.0` and `1e2` are refused, and it is held to the range of its format, or to 64 bits without one. A uuid is 8-4-4-4-12 hexadecimal digits in either case. A `type: string` decimal is an optional minus sign, digits and an optional fraction; leading zeros are read. A number token that is not JSON, such as `+1.5` or `007`, is a malformed payload. A `format: float` literal beyond the 32-bit range is refused where the language has a 32-bit float. In a request, map keys and additional properties are written in ascending code point order, set members that are strings in code point order and set members that are numbers in numeric order.

**Consequences.** A server that sends one of the refused forms now fails with the serialization error in every SDK, where some SDKs read it before. In Python an integer model field, parameter and result is annotated `Int32` or `Int64` in place of `StrictInt`; both are a strict `int`. The rows D54, D67, D86, D96 and section S6 of the shared generator rules hold the exact text of each rule.

## D331: A 401 drops only the access token that the refused request carried

**Context.** [#748](https://github.com/mridang/kaminoid/issues/748) found that a 401 dropped the cached access token whatever it was. When a call was refused with an old token after another call had already renewed it, the renewed token was dropped too, so one expired token cost several token requests. [#865](https://github.com/mridang/kaminoid/issues/865) found that Go and PHP never replayed a 401 when one security requirement names several schemes, because the combined authenticator had no way to drop a token. [#866](https://github.com/mridang/kaminoid/issues/866) found that Python dropped the token on the event loop, where the token manager can wait for the token request of another call. [#867](https://github.com/mridang/kaminoid/issues/867) found that the Go OpenID Connect authenticator held its mutex across the discovery request, so a waiting call could not leave and the session could not be read.

**Decision.** Every OAuth2 and OpenID Connect authenticator, and the token manager, has `invalidateRefusedToken` (spelled in each language's idiom). It takes the access token the refused request carried and clears the cached token only while it is still that one, in every scoped manager as well. On a 401 the SDK reads the Bearer token from the headers it sent and calls it; a request with no Bearer header drops whatever token is cached, as before. An authenticator that does not override it falls back to dropping the cached token. A requirement that names several schemes renews the token of the member that caches one and replays the request, in Go and PHP as in the other ten. Python runs the drop on a worker thread. The Go OpenID Connect authenticator holds a lock of one slot across the discovery request, as the token manager does across a token request, and its mutex only to read and commit; a waiting call leaves when its own context ends.

**Consequences.** The Go interface `auth.AccessTokenInvalidator` gains `InvalidateRefusedToken(string)`, so a type that a caller wrote to satisfy it must add the method. Every other change is additive. Tests: `authintegration021`, `authoauthtwotokenmgr049`, `langgo139`, `langgo140`, `langphp080` and `langpython218`.

## D325: A template may read a flag only around an optional block

**Context.** The thin-template check read every section under `when`, `unless`, `clientWhen`, `clientUnless` and `opt` as a loop, so 1,564 flag sections counted as nothing ([#681](https://github.com/mridang/kaminoid/issues/681)). About a third of them chose one line, 84 were negated, and many sat inside another flag.

**Options.** (a) No section on a flag at all, which would move multi-line code and documentation blocks into Java, where the layout rule (#563) forbids them. (b) Allow a flag to add a whole block, and nothing else.

**Decision.** Option (b). A flag stands only around several lines or a partial, never inside another flag, and never negated. It adds a block or leaves it out; it does not choose between texts. One line behind a flag is a text that Java decides. When there are two blocks, the view names both cases and the template reads each name. An optional value (`opt.<name>`) prints the value it holds.

**Consequences.** `ThinTemplateScanner` counts every other use as a violation and the baseline stays empty. `DecidedFlags` has no negated form. A block with an inner condition is a partial, so each file reads as plain text and lists. `TemplatesStayThinTest` prints how many optional blocks each language has.
## D334: Redirects, default headers and retries are independent

**Context.** Five SDKs had one switch for refusing redirects and for leaving out the default headers of the transport, so OpenID Connect discovery could not follow a redirect in four of them ([#686](https://github.com/mridang/kaminoid/issues/686), [#687](https://github.com/mridang/kaminoid/issues/687)). Java counted retries for each redirect hop ([#688](https://github.com/mridang/kaminoid/issues/688)), and Java and Kotlin sent the first authentication headers again on a retry ([#689](https://github.com/mridang/kaminoid/issues/689)).

**Decision.** The two switches are independent. A token request refuses redirects and leaves out the default headers. Discovery follows redirects and leaves out the default headers, and the issuer is still checked against the configured URL. One call has one retry count; a retry starts from the first URL and asks the authenticator for its headers again. A header that the caller gave for the call, or that the call hook changed, stays as it was.

**Consequences.** A caller who used the no-redirect switch to keep the default headers off a request now sets the second switch too.

## D335: A null item ends a stream

**Context.** An item of a JSON Lines, JSON sequence or multipart stream that is only `null` had four outcomes ([#701](https://github.com/mridang/kaminoid/issues/701)).

**Decision.** It raises the serialization error, and the message names the line, the record or the part. The rule holds for a nullable item schema too, because a decoder in a dynamic language cannot see that the schema is nullable, and an iterator cannot give null in every language.

## D336: One text for an API error

**Context.** The text of an API error named the request in three places ([#695](https://github.com/mridang/kaminoid/issues/695)).

**Decision.** The message is `API returned status code 404`. The text has the HTTP status line, the `Request:` line without the query string, the response headers and the response body, in this order.

**Consequences.** D1120 replaces the fixed message: it is now the default text, for a response in which the API sent no words. The order of the lines in the text is unchanged.

## D360: An operation parameter overrides a referenced path-level parameter

**Context.** A parameter of an operation replaces the path-level parameter with the same `name` and `in`, but the stock generator compared a path-level `$ref` before following it, so the two stayed side by side or the wrong one won ([#833](https://github.com/mridang/kaminoid/issues/833)).

**Decision.** A shared rule follows the reference first, gives each operation the path-level parameters it does not override and clears the path-level list. All twelve SDKs therefore have one argument for the header. An OpenAPI 3.0 document, where the parser has already merged the two and dropped the operation's own parameter, is not covered yet and stays open on the issue.

## D361: A list response header is read from every line it arrives on

**Context.** Ruby, Node and Rust read a declared array header from its first line only, where the other nine read all lines ([#848](https://github.com/mridang/kaminoid/issues/848)).

**Decision.** In every SDK the lines of a declared list header are joined with a comma and the result is split on the commas, so `X-Labels: a` and `X-Labels: b` give `["a", "b"]` and `a,b,` keeps its empty last item. A `Set-Cookie` list still takes one item per line and is never split.

## D362: The charset parameter of a response is found by its exact name

**Context.** Node and Dart found `charset` by a substring search ([#731](https://github.com/mridang/kaminoid/issues/731)).

**Decision.** The parameter is matched by its exact name, without case, with optional spaces around the equals sign, so `xcharset=` is not a charset and `charset = iso-8859-1` is. Java, Kotlin, C#, Python, Go, Rust, Swift and Elixir already did this; Node and Dart now do. PHP's error path and Ruby's streamed text still use the loose pattern and stay open on the issue.

## D363: The built query joins a URL that already has a query with an ampersand

**Context.** Swift joined the query with a second question mark to a paged link that already carried one ([#726](https://github.com/mridang/kaminoid/issues/726)).

**Decision.** The query the SDK builds is appended with `&` when the URL has a `?`, in every SDK, exactly as the raw query already was.

## D313: The https to http body refusal covers 301, 302, 307 and 308

**Context.** D70 said the refusal of a request body on a redirect from https to http fired only for 307 and 308, while all twelve SDKs also refuse it for 301 and 302 and let only 303 through ([#728](https://github.com/mridang/kaminoid/issues/728)).

**Decision.** A request with a non-empty body that is answered by 301, 302, 307 or 308 with an `http` Location from an `https` URL fails with `Refusing to replay request body across HTTPS->HTTP redirect`. A 303 is followed because the next request carries no body. Catalogue rows `misc124` and `redirects040` test this in all twelve.

**Consequences.** The text of D70 now matches the code, so nobody changes the code to match the old text.

## D337: A PKCE verifier is spent by a successful exchange

**Context.** The PKCE code verifier of the authorization code flow had three lifetimes: dropped before the exchange in Java and Go, dropped after a success in nine SDKs and never dropped in Elixir ([#750](https://github.com/mridang/kaminoid/issues/750)).

**Decision.** The verifier built with the authorization URL is sent with every code exchange until one succeeds, then it is forgotten. A failed exchange keeps it, so the same code can be tried again with it. A refresh never sends it. A verifier drawn by a later authorization URL is not forgotten by an exchange that sent the earlier one.

**Consequences.** Java and Go no longer drop the verifier before the request is sent. Elixir forgets it after a success through `OAuth2TokenManager.clear_pkce/2`. Test: `auth020`.

## D338: A 3xx at the operation layer is an API error

**Context.** A 3xx that reached the operation layer was a success in Go and in Python (without `Location`) and an `ApiException` in the other ten SDKs ([#729](https://github.com/mridang/kaminoid/issues/729)).

**Decision.** The transport returns a 3xx without a usable `Location` as it is (D70, `misc225`). An operation treats only 200 to 299 as success: any other status, a 3xx included, is raised as the API error of that status (`misc264`).

**Consequences.** Go and Python raise for 3xx at the operation layer, as the other ten do.

## D339: A proxy is checked at build and an empty string is refused

**Context.** An invalid proxy URL was refused in the setter in Node, Python and Ruby, an empty string cleared the proxy in five SDKs, and six SDKs printed texts that D79 does not have ([#759](https://github.com/mridang/kaminoid/issues/759), [#760](https://github.com/mridang/kaminoid/issues/760), [#761](https://github.com/mridang/kaminoid/issues/761)).

**Decision.** The proxy setter only stores the value and `build()` validates it (`options013`). An empty string is refused like any other value that is not an http or https URL with a host, and a proxy is cleared with no value (`null`, `None`, `nil`), never with an empty string (D109, `misc056`, `options031`). Go gains `ClearProxy()` and Rust `clear_proxy()` for the clear, because their setters take a string that cannot be absent. A URL that cannot be parsed at all is `Invalid proxy URL: <url>`, a value with another scheme or none is `Invalid proxy URL (must use http or https scheme): <url>` and a value with no host is `Invalid proxy URL (missing host): <url>`, each with the userinfo shown as `***@` (D79). No text names a parser detail such as an unterminated IPv6 literal.

**Consequences.** Node, Python and Ruby stop raising in the setter. Node, Kotlin, Python, Ruby, Elixir and Dart print the D79 texts, and Dart now shows the redacted URL. Node, Dart and C# refuse the empty string.

## D340: One text when a token and a token provider are both passed

**Context.** The refusal of a token together with a provider had five wordings, and Swift let the provider win silently ([#809](https://github.com/mridang/kaminoid/issues/809)).

**Decision.** Passing both is refused in every SDK that can receive both (D108, `auth039`) with `Pass either token or tokenProvider, not both`, and for an API key `Pass either apiKey or apiKeyProvider, not both`, the names written the way the language writes them (`token_provider`, `api_key_provider` in Python and Ruby).

**Consequences.** Swift `Client.fromEnvironment` refuses the pair.

## D341: A server decides a retry with X-Should-Retry and Retry-After-Ms

**Context.** The SDKs of Anthropic and OpenAI that Stainless generates read two headers beyond `Retry-After` ([#894](https://github.com/mridang/kaminoid/issues/894), [#896](https://github.com/mridang/kaminoid/issues/896), [#900](https://github.com/mridang/kaminoid/issues/900)). Ours retried on a fixed status list and read only `Retry-After`, so a server could neither forbid the retry of a 5xx, nor ask for one on another status, nor ask for a wait under a second.

**Decision.** For a response with a status of 400 or more, an `X-Should-Retry` header of `true` retries and `false` does not, whatever the status; the value is trimmed and matched without regard to case, and any other value leaves the status list (F823) to decide. A response below 400 is never retried. The wait is the `Retry-After-Ms` header when it is digits with an optional fraction (milliseconds, the fraction cut off, at most 60 seconds), else the `Retry-After` header (D307), else the backoff; an unreadable `Retry-After-Ms` falls through to the next. Both rules are in all twelve SDKs. Tests: `retries064`, `retries065`.

**Consequences.** The retry budget, the idempotence rule for a dropped connection and the cap of 60 seconds are unchanged. The event-stream reconnects keep reading `Retry-After` only.

## D345: The languages of one run are generated two at a time, not all at once

**Context.** Generating all twelve languages in one JVM ran out of memory at `-Xmx9g` and was killed by the kernel at `-Xmx12g` on the 32.8 MB Cloudflare document ([#471](https://github.com/mridang/kaminoid/issues/471), [#568](https://github.com/mridang/kaminoid/issues/568), [#569](https://github.com/mridang/kaminoid/issues/569)). A language holds the whole model and operation graph of the document until it ends (about 1.2 to 1.4 GB live for Go: 10,225 models, about 4,200 operations, 286,000 properties). A thread dump 60 s into the old run showed all twelve languages inside `GenerationRun.generate` at once: the languages were twelve units of one ForkJoin pool, and a worker that waits for the units of its own stage picks up any waiting unit, which is another language. After a language ends, nothing of it stays: with one language at a time in one JVM the live heap falls from 1.28 GB to 330 MB (the shared document, the raw document held softly and the caches) after each language.

**Options.** (1) Keep all twelve at once and ask for a bigger heap. (2) Trim the models and operations of a language as soon as their files are written. (3) Start only a few languages at a time, and hand the next one to the pool when one has ended.

**Decision.** Option 3. `GenerationPool.mapSettledAtMost` hands an element to the pool only when fewer than the limit are under way, so no waiting worker can pick up a language early. `GenerationRun` uses `GenerationThreads.languagesAtOnce()`: the system property `codegen.languages`, else two, or the number of threads when that is smaller. Each running language still uses the whole pool for its own stages. The generated bytes are the same as before (all twelve trees hashed, path and content, against the old code run two languages per JVM). Measured on 4 cores, formatter skipped, JDK 25: all twelve in one JVM take 127 to 133 s and fit in `-Xmx4g`; with `-Dcodegen.languages=1` they take 190 s and fit in `-Xmx2g`; with three at once, measured together with string deduplication, they took 151 s, so two is the default. Twelve JVMs one after another took 342 s. Option 2 is not done: the template data of every language is shared with the bundle of the supporting files (the round-trip rows, the example operation), and each language would need its own proof.

**Consequences.** `codegen.languages` is new and changes no generated byte. `-XX:+UseCompactObjectHeaders` is in `etc/generator.jvmopts` (live heap of Go alone -5 %, CPU of all twelve -7 %); string deduplication was measured and left out because it costs CPU the busy cores do not have. The formatter is not part of these numbers (Docker was not available).

## D346: The JVM options of a run favour a short run

**Context.** After D308 the C2 compiler still took 42 of the 75 CPU seconds of Go alone on the 32.8 MB Cloudflare document, more than the generator ([#569](https://github.com/mridang/kaminoid/issues/569)). D308 measured flags one at a time and kept none.

**Options.** (1) Stop at C1. (2) Raise the C2 thresholds. (3) Lower the C2 inlining limits. (4) Give the common pool no thread, so the upstream Caffeine caches do not wake one while names are read. (5) The parallel collector.

**Decision.** Options 3, 4 and 5 together, in `etc/generator.jvmopts`: `-XX:FreqInlineSize=100`, `-XX:InlineSmallCode=1000`, `-Djava.util.concurrent.ForkJoinPool.common.parallelism=0` and `-XX:+UseParallelGC`. `-XX:MetaspaceSize=256m` and `-XX:SweeperThreshold=100` go with the parallel collector, which otherwise runs two full collections in every run because the metaspace and the compiled code grow (0.9 s of Go alone). `-XX:+UseTransparentHugePages` makes the many lookups in a large heap wait less for memory (6 to 7 percent); only a JVM for Linux has it, so `-XX:+IgnoreUnrecognizedVMOptions` is set for the others, and a misspelt option in the file is no longer reported. On 4 cores, JDK 25, formatter skipped, runs interleaved with the old options: Go alone 21.5 to 24 s before and about 18 s after, all twelve in one JVM at `-Xmx4g` 144 s before and 108 s after (521 and 348 CPU seconds), Go with an AOT cache 19.3 s before and 15.5 s after, and Go on the petstore document 3.5 s before and 3.0 s after. Option 1 took 26 to 28 s for Go and option 2 between 22.6 and 26 s. The hash of every output tree is the same.

**Consequences.** The options apply to the image and to `etc/benchmarks/run.sh`, and not to a program that embeds the generator, which chooses its own. `JAVA_OPTS` still overrides each of them.

## D347: The languages of a run share the normalised document

**Context.** Every language of a run normalised its own copy of the parsed document and moved its inline schemas into components, twelve times with the same result ([#569](https://github.com/mridang/kaminoid/issues/569)).

**Options.** (1) Keep the stages per language. (2) Run them once and give each language a copy of the result. (3) Also share the stages after them (`preprocessOpenAPI`, the model graph).

**Decision.** Option 2, in `PreparedDocuments`. The result is shared by the languages whose options for the two stages are equal; a language with a normaliser rule or an inline schema option of its own gets a result of its own. Option 3 is not possible as it is: from `preprocessOpenAPI` on, the document is changed by names that the language decides.

**Consequences.** The normaliser logs the warnings of the document once for each set of options and not once for each language. The output is the same as that of a language that runs alone (`PreparedDocumentsTest`, `GenerationRunTest`). A run of one language prepares its document as before.

## D370: A path value is encoded once, and a content path value is encoded as a path segment

**Context.** PHP encoded every styled path value twice, so `a b` reached the server as `a%2520b` ([#717](https://github.com/mridang/kaminoid/issues/717)). Python and Elixir encoded a `content:` path value with the unreserved set where the other ten kept the path-segment characters literal ([#722](https://github.com/mridang/kaminoid/issues/722)).

**Decision.** A path value is encoded exactly once, by the serializer of its style. A `content:` path value is the JSON text of the serializer encoded as a path segment, which keeps `;=,:@!$&'()*+` literal, in all twelve SDKs.

## D371: A percent sign in an allowReserved query value is encoded

**Context.** Node and C# kept an existing percent triplet in an `allowReserved` query value and ten SDKs wrote `%25` ([#723](https://github.com/mridang/kaminoid/issues/723)), so the value `a%2Fb` reached the server as two different values.

**Decision.** D49 lists the characters that stay literal and `%` is not one of them. A percent sign is encoded as `%25` in all twelve SDKs, whether or not two digits follow it.

## D372: A text response keeps a leading byte order mark, and its charset parameter is found by its exact name

**Context.** Node, Dart and Rust removed a leading U+FEFF from a UTF-8 text body where the others kept it ([#732](https://github.com/mridang/kaminoid/issues/732)). Node, Dart, PHP and Ruby found `charset` anywhere in the `Content-Type`, so `xcharset` was honoured and `charset = x` was not ([#731](https://github.com/mridang/kaminoid/issues/731)).

**Decision.** D18 removes the mark on JSON paths only; a text body keeps it in all twelve SDKs. The `charset` parameter is the parameter of that exact name, matched without case and with white space around the equals sign allowed.

## D373: A response header of type integer is 32 bits, and a list header reads every line

**Context.** A plain integer response header was limited to 32 bits in six SDKs, to 64 bits in three and not at all in three ([#849](https://github.com/mridang/kaminoid/issues/849)). Ruby, Node and Rust read only the first line of a repeated list header ([#848](https://github.com/mridang/kaminoid/issues/848)).

**Decision.** D168 lists integer and long as separate kinds: an integer header outside the 32-bit range is a serialization error and a long header is held to 64 bits. A list header reads every line of the header and splits each line on its commas, keeping empty items.

## D374: A negative body length is refused with one text

**Context.** A negative length given to a `BodySource` was refused four ways, accepted by Go and written as `Content-Length: -5` by Swift, and the text form of the type had four shapes ([#823](https://github.com/mridang/kaminoid/issues/823)).

**Decision.** Every SDK that can receive a negative length refuses it with the text `The length of a body cannot be negative` and the argument error of its language (a panic in Go and a precondition in Swift). The text form is `BodySource[kind, N bytes]` or `BodySource[kind, length unknown]`, with `single use` as the kind of a body that is read once.

## D375: A multipart body has one boundary format and one reading of a null item

**Context.** The boundary had five formats ([#854](https://github.com/mridang/kaminoid/issues/854)), a `multipart/mixed` response with two `boundary` parameters was split on a different one per SDK ([#730](https://github.com/mridang/kaminoid/issues/730)), a null item of a list field had three outcomes ([#847](https://github.com/mridang/kaminoid/issues/847)) and a nested part ended differently in three SDKs ([#850](https://github.com/mridang/kaminoid/issues/850)).

**Decision.** The boundary of a request is a lower-case UUID with dashes. A response uses the first `boundary` parameter, and a quote is removed only as a pair. A null item of a list field is no part. The inner body of a nested part ends with its closing delimiter and then the line break that ends the part.

## D376: An unset secret prints as null, and a secret is not written by the native serialisation

**Context.** A `format: password` property that was not set printed as `***` in four SDKs ([#858](https://github.com/mridang/kaminoid/issues/858)), and `serialize()` and `Marshal.dump` wrote the raw value in PHP and Ruby ([#785](https://github.com/mridang/kaminoid/issues/785)).

**Decision.** A set secret prints the placeholder and an unset one prints null (Rust and Swift print the optional as it is), so a log shows whether a secret was present. PHP and Ruby refuse the native serialisation of a secret like Python refuses to pickle one. The JSON form of the Rust and Swift type stays the codec of the SDK and is left open in #785.

## D377: An event stream read after close ends with no items

**Context.** Elixir raised when a server-sent event stream was read after it was closed and the other eleven SDKs ended the iteration ([#786](https://github.com/mridang/kaminoid/issues/786)).

**Decision.** Reading a closed event stream ends with no items in all twelve SDKs. A `ByteStream` read after close stays an error (`streaming019`).

## D378: A success body of a type the operation cannot decode is the Content-Type error

**Context.** Elixir and Rust used their own text for the refusal of a non-JSON success body ([#734](https://github.com/mridang/kaminoid/issues/734)), PHP returned base64-decoded bytes in place of a model ([#852](https://github.com/mridang/kaminoid/issues/852)) and treated a body of white space as no data ([#735](https://github.com/mridang/kaminoid/issues/735)).

**Decision.** D32 holds in all twelve SDKs: a non-JSON success body for a return that is not a string, text or binary is a serialization error with the text `Unexpected response Content-Type '<media-type>' for <Api>.<operation>: expected a JSON body`. A body of only white space is a body and goes to the decoder.

## D379: An empty object in a non-exploded form query is sent as an empty value

**Context.** Python and Go left the parameter out where nine SDKs sent `name=` ([#721](https://github.com/mridang/kaminoid/issues/721)).

**Decision.** An object with no set field in a query parameter of `form` style with `explode: false` is written as `name=`, like an empty array.
## D390: A declared property never shares the name of the additional-properties holder

**Context.** A model that takes undeclared properties holds them in a member with a fixed name (`additionalProperties`, `AdditionalProperties`, `additional_properties`), and a declared property of that name got the same identifier ([#863](https://github.com/mridang/kaminoid/issues/863)).

**Decision.** In all twelve languages the field-naming step reserves the holder's name in the language's casing, so the declared property is numbered (`additionalProperties2`) like a property that clashes with a reserved member.

## D391: A number enum reads any JSON number token

**Context.** Dart cast the token of a number enum to `double`, so the whole-number token `1` that a JavaScript server writes for `1.0` failed on the VM ([#805](https://github.com/mridang/kaminoid/issues/805)).

**Decision.** A number enum is read from a JSON number of any spelling and converted to a double before the member lookup, as a plain double property already is.

## D392: A schema pattern is compiled in Unicode mode by both ECMAScript SDKs

**Context.** Node compiled a `pattern` with the `u` flag and Dart without it, so `.` and an identity escape meant different things ([#807](https://github.com/mridang/kaminoid/issues/807)).

**Decision.** Dart compiles a pattern with `unicode: true`, and a pattern that does not compile in that mode is not enforced, as in Node.

## D393: The numeric keywords apply to a Python decimal

**Context.** The Python validator guarded every numeric check with `int` or `float`, so a plain `type: number` property, which is a `Decimal`, was never checked ([#800](https://github.com/mridang/kaminoid/issues/800)).

**Decision.** A `Decimal` is a number for `minimum`, `maximum`, the exclusive bounds and `multipleOf`, as in the other eleven SDKs.

## D394: A union accessor answers null for a variant it does not hold

**Context.** The C# `anyOf` accessor of a value-type variant returned zero or false ([#772](https://github.com/mridang/kaminoid/issues/772)).

**Decision.** Every accessor of a variant that is not held returns null, whatever the variant's type.

A C# `anyOf` also has a typed factory per variant (`ReadingLevel.FromLong`), as a `oneOf` has.

## D395: The quickstart names the unset environment variable

**Context.** The Java, Kotlin and Go quickstarts passed an unset variable on, and the failure did not name it ([#793](https://github.com/mridang/kaminoid/issues/793)).

**Decision.** All twelve quickstarts stop with `<NAME> is not set` before they build the client.

## D396: A field name the language cannot hold as written

**Context.** A property whose wire name starts with an underscore kept it in Python, where pydantic refuses to register such a field ([#862](https://github.com/mridang/kaminoid/issues/862)).

**Decision.** A Python field loses the leading underscores of its name (`_id` is `id`) and keeps the wire name as its alias. A Python field named like a member of pydantic's `BaseModel` (`model_config`, `model_dump` and the others) takes the reserved-word escape.

**Consequences.** The wire is unchanged. A model with both `_id` and `id` has the Python fields `id` and `id2`.

## D400: An operation parameter overrides a referenced path-level parameter

**Context.** A parameter of an operation replaces the parameter of its path item with the same name and place. The reader of a 3.0 document merged the path-level parameter into the operation and dropped the operation's own one when the path-level parameter was a `$ref` ([#833](https://github.com/mridang/kaminoid/issues/833)).

**Decision.** The operation's own parameter wins in 3.0, 3.1 and 3.2 alike, whether the path-level parameter is written inline or by reference. `OverridePathParametersRule` restores the parameter from the document as written.

## D401: The no-model warning names operations only

**Context.** The warning that an inline schema of an operation declares no model printed for a document whose operations hold no such schema, because the base generator types a model's own schema through the same resolver ([#836](https://github.com/mridang/kaminoid/issues/836)).

**Decision.** The warning is written only when an operation is being built, never while a model is.

## D402: Wording of the failures that every SDK raises

**Context.** The same failure had up to ten texts across the SDKs ([#696](https://github.com/mridang/kaminoid/issues/696), [#697](https://github.com/mridang/kaminoid/issues/697), [#709](https://github.com/mridang/kaminoid/issues/709), [#738](https://github.com/mridang/kaminoid/issues/738), [#753](https://github.com/mridang/kaminoid/issues/753), [#727](https://github.com/mridang/kaminoid/issues/727)). No language feature forces a difference in the words.

**Decision.** Each failure has one text, with the error kind the language already uses for it, and the placeholders are the value as the spec or the wire states it:

| Failure | Text |
|---|---|
| An enum value the SDK does not know (D200) | `Unexpected value '<value>' for enum <Enum>` |
| A union payload without its discriminator property | `Missing discriminator property '<property>' in <Model>` |
| A discriminator value that maps to no variant | `Unknown discriminator value '<value>' for <Model>` |
| A read from a closed byte stream | `The byte stream is closed` |
| A call that used up its end-to-end timeout | `Request timed out after <n> ms` (`<n>` is the timeout in milliseconds; no class name, no cause, no `API` prefix) |
| An OIDC discovery document that does not parse | `The discovery document is not valid JSON` |
| An OIDC discovery document that is JSON but not an object | `The discovery document is not a JSON object` |
| A request header value with CR, LF or NUL, from any source (a transport default, a per-call header or a header parameter), refused before anything is sent | `Header '<name>' must not contain CR, LF or NUL characters` (the argument error of the language; the value is never shown) |
| A `rawBody` given to an operation whose request body is not a JSON object, refused before anything is sent (D405) | `rawBody can only be added to a JSON object body` (the argument error of the language; Go in lower case) |
| A `request` call with a method outside GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS and TRACE (D405) | `Unsupported HTTP method '<method>'` |
| A `request` call with a path that neither starts with `/` nor is an absolute http or https URL (D405) | `The path must start with '/' or be an absolute URL` |

No text carries parser detail or the name of a class of the platform.

Go writes the two discriminator texts and the CA texts with a lowercase first letter, because its linter (ST1005) refuses a capitalised error string; that is the one forced difference.

## D403: Behaviour that was left to each SDK

**Context.** Several cases had no shared rule, and each SDK did something different ([#735](https://github.com/mridang/kaminoid/issues/735), [#749](https://github.com/mridang/kaminoid/issues/749), [#754](https://github.com/mridang/kaminoid/issues/754), [#755](https://github.com/mridang/kaminoid/issues/755), [#719](https://github.com/mridang/kaminoid/issues/719), [#801](https://github.com/mridang/kaminoid/issues/801), [#802](https://github.com/mridang/kaminoid/issues/802), [#806](https://github.com/mridang/kaminoid/issues/806)).

**Decision.**

- A success body of only white space is decoded like any other body, so it fails with the serialization error when the operation declares a model. Only a body of length zero is no data.
- An expired access token with no refresh token fails locally, in the authorization code flow and the device flow alike, with the OAuth 2 error of the language and the text `The access token has expired and no refresh token is held`. No refresh grant with an empty value is sent.
- The device flow poll can be cancelled with the cancellation form the language uses for a call, and it ends with the shared cancelled error. A sleep that is not positive is skipped.
- A negative or malformed `interval` of a device response is the default of 5 seconds, and a negative or malformed `expires_in` is zero. A string value is read as digits with an optional fraction (`3600` and `3600.5`); `3600.` and `.5` are malformed.
- When the fields of an exploded object query parameter share a name with another query parameter, both pairs are sent, in declaration order. Nothing is overwritten.
- A `pattern` reads `^` as the start and `$` as the end of the whole value in every SDK: a value with a line break in it, or one that ends with a line feed, is refused when the pattern is anchored at both ends.
- An integer bound is compared with an integer, never with a double, for an integer property: a value one above `2^53` is refused by a bound of `2^53 - 1` in every SDK.
- A non-finite number (`NaN`) fails every bound and `multipleOf` check of its property with the message of that check.

## D404: The body decoding, cookie and multipart cases that were left to each SDK

**Context.** The SDKs disagreed on a few byte-level cases the earlier decisions did not reach ([#846](https://github.com/mridang/kaminoid/issues/846), [#853](https://github.com/mridang/kaminoid/issues/853), [#850](https://github.com/mridang/kaminoid/issues/850), [#818](https://github.com/mridang/kaminoid/issues/818), [#819](https://github.com/mridang/kaminoid/issues/819), [#829](https://github.com/mridang/kaminoid/issues/829)).

**Decision.**

- An operation that returns a string decodes the body as JSON when the content type is JSON or absent (D32), so `"pong"` is `pong` in all twelve. The C# and Node shortcut that returns the body text is removed. This is D33.
- An operation that returns binary content never JSON-parses the body (D30 and D31): whatever content type the server sends, the result is the raw bytes, for a string, an array or a scalar body alike.
- A nested multipart part ends with its closing delimiter, a line break, and then the line break before the next delimiter of the outer body (`--inner--` CRLF CRLF). The properties of a nested part are written in declaration order, never sorted.
- A per-call `Cookie` header is joined with the cookie credentials of the authenticator and does not replace them: `Cookie: x=1; sid=abc` (the credential is last). This is the one exception to D21, because a cookie header carries several independent cookies.
- Several cookie credentials are written in the order of the security requirement, never sorted, and an empty `Cookie` header from the caller is treated as absent.
- The API class carries the tag description and the tag's external documentation in every SDK that has a class (Dart documents the class, not the interface), and a deprecated operation is marked on the interface member wherever the language has one (Go and Python included).

## D420: A bad CA certificate file is refused where the client is made, with the text of D79

**Context.** A CA certificate file that is missing or does not parse was refused when the options were built in Go and Rust and when the client was made in the other ten SDKs, and the reason for a file with no PEM block had three forms ([#763](https://github.com/mridang/kaminoid/issues/763)). D73 did not name the point.

**Options.** (1) Refuse at the options build in all twelve, which means reading a file in a value builder. (2) Refuse when the client is made in all twelve. (3) Refuse when the client is made, and where the client constructor cannot fail or the options already hold the parsed bytes, refuse when the options are built.

**Decision.** Option 3. The point is the construction of the client, the first step that can fail before a request is sent. Go (`NewDefaultApiClient` returns no error) and Rust (the options hold the certificate bytes) refuse it in `Build()` of the options, which is the step that makes the same options usable by a client. The text is the one of D79 in all twelve: `failed to read CA certificate from "<path>": <cause>` for a file that cannot be read, and `failed to parse CA certificate from "<path>": no PEM blocks found` for a file that holds no `-----BEGIN ` marker. A file that holds a marker and does not parse says the cause of the platform. The words `or unparseable` are not used.

**Consequences.** Java, Kotlin and Python now say `no PEM blocks found` for a file with no PEM block; their tests compare the whole text.

## D421: A supplied HTTP client refuses a proxy, a CA path and `verifySsl(false)`, with one sentence

**Context.** The SDKs refused a supplied HTTP client combined with settings for different sets of settings, at different points and with a sentence of their own ([#764](https://github.com/mridang/kaminoid/issues/764)). Shared rule S9 and row `lifecycle041` say "proxy, TLS verification or redirect settings".

**Decision.** The set is the proxy, a CA path and `verifySsl(false)`: eight SDKs refuse exactly these, and they are the settings the native client owns and the SDK cannot apply to it afterwards. A redirect setting is not refused: the SDK applies its own redirect policy to a supplied client (Dart, Node) or the setting is a no-op for the caller and the redirect settings of the supplied client stay with it. The refusal is raised when the options are built. The sentence is `A supplied <NativeClient> owns its proxy and TLS settings; do not combine it with proxy, caCertPath or verifySsl(false)`, where `<NativeClient>` is the name of the native client type (`HttpClient`, `HttpClient`, `fetch`, `Net::HTTP`, `URLSession`, `reqwest::Client`, ...) and the setting names are those of the language.

**Consequences.** Swift and Rust drop the redirect refusal; Python and Rust move their refusal from the client constructor to the options build; every SDK words the refusal as above. Built (#764); D1000 names the native client types and the SDKs where the client and the options meet later than the options build. Test: `lifecycle041`.

## D422: The generic OAuth 2 authenticators take the client id as an argument and read no environment

**Context.** Dart and Elixir read the client id and secret from the environment when none is given, and the other ten require them ([#756](https://github.com/mridang/kaminoid/issues/756)); the constructors also differ in shape.

**Decision.** The generic OAuth 2 authenticators (password, client credentials, authorization code, device) require the client id and read nothing from the environment, as ten SDKs do. The environment fallback stays where a generated scheme class builds its authenticator from the scheme name (F862). Optional values (client secret, refresh URL, scopes) are optional in every language with the idiom of the language: Go and Rust take the refresh URL as a string where the empty string means none. Dart takes the positional shape of D191.

**Consequences.** Dart and Elixir remove the environment fallback from the generic authenticators. Built (#756); D1001 says how the rule covers the implicit and OpenID Connect authenticators.

## D430: Three-state optional and nullable properties are an opt-in of PATCH request bodies (built as D460)

**Context.** An optional and nullable property keeps the language's own optional type, so an absent key and an explicit `null` read and write the same (F834, D112). A caller cannot clear a field with a PATCH body ([#902](https://github.com/mridang/kaminoid/issues/902)). D112 asked for a design that is identical in all twelve before it is revisited.

**Decision.** A generator option `threeStateOptional` (off by default, so the default API shape does not move) gives each optional or nullable property of a PATCH request body one value with three states: absent (the key is not written), null (written as `null`) and a value. The shared Java layer decides which properties qualify and the encode and decode rule; the templates only print the decided type. Languages that already express absence natively keep it: Node and TypeScript use `undefined` against `null`, Kotlin, Swift, Rust, Go, C#, Java, Python, PHP, Ruby, Dart and Elixir get the same option and the same rule through one small wrapper of their own idiom (`Optional`, `Option<Option<T>>`, a `JsonNullable`-style type). Response models and every other request body are unchanged.

**Status.** Built as D460, which states the exact rule: a property that is optional and nullable qualifies, because an optional one that is not nullable has no legal `null` and a required one is never absent. Node.js, Python and Ruby keep what they have to tell the two apart and take no wrapper, and a schema that a PATCH body shares with a response is one model, so it holds three states there too.

## D431: C# uses System.Text.Json source generation for Native AOT (built as D470 to D472)

**Context.** The C# SDK serialises by reflection and says that Native AOT is not supported ([#905](https://github.com/mridang/kaminoid/issues/905)). Source generation was blocked because each model's enum converter is a private nested class (SYSLIB1220).

**Decision.** The SDK generates one `JsonSerializerContext` that lists every model, and the enum converters become `internal`, so the context can name them. The project sets `IsAotCompatible` only when a build with the trimming and AOT analysers reports no IL2026 and IL3050 warning. The model shape and the public API do not change, and the other eleven languages need nothing.

**Status.** Built, as D470 to D472 record it. The enum converters stay nested in their model.

## D432: Ruby ships Sorbet RBI files made from the same decided types as the RBS (built as D480)

**Context.** Ruby ships RBS only; Sorbet users have no `.rbi` files ([#899](https://github.com/mridang/kaminoid/issues/899)).

**Decision.** The generator writes an `rbi/` tree beside `sig/`, with one file per model, API class and options class, and one for the shared classes. Both trees are written from the same decided types in Java (`RbsSpelling` gains the RBI spelling), the RBI files use `sig` blocks with `T.nilable`, `T::Array` and `T::Hash`, and the gem takes no `sorbet-runtime` dependency because RBI files are never loaded at run time. The test checks that each RBS signature has an RBI signature of the same shape.

**Status.** Built, as D480 records it. The one difference is that the RBI files are read from the finished RBS files instead of being spelled by `RbsSpelling`.

## D440: The OpenTelemetry adapters and recipes set no span status description and no instrument description

**Context.** [#780](https://github.com/mridang/kaminoid/issues/780): the Rust adapter and the Ruby, Elixir and Swift recipes set the error status of the span with the error type as its description, and the other adapters and recipes set none. D141 says they record the same span and the same instruments and was silent on both texts.

**Options considered.** (1) Every adapter writes the error type as the description. (2) Every adapter writes no description and no instrument description.

**Decision.** Option 2, the form that the Java, Kotlin, C#, Python, Node, Go, PHP and Dart adapters already had. The span status of a call that ends with a status of 400 or more, or with an error, is the error code with an empty description; the `error.type` attribute carries the type. The counter and the histogram are created with a name and a unit only.

**Consequences.** The Rust adapter and the Ruby, Elixir and Swift recipes change, and their recipe tests assert the empty description. Nothing else changes.

## D406: The JSON form of a secret in Rust and Swift is the codec, and the other forms print the placeholder

**Context.** [#785](https://github.com/mridang/kaminoid/issues/785): D288 says that every default text, structure or JSON form of a secret prints the placeholder and that the codec reads and writes the plain string. In Rust and Swift the `Serialize` and `Encodable` conformance of the type is the codec of the SDK, so the two sentences cannot both hold for it. PHP and Ruby refuse or mask the native serialisation of a secret, Python refuses to pickle it, and Java, Kotlin, C#, Go, Node and Dart write the placeholder from their stand-alone JSON form.

**Options considered.** (1) Keep the conformance as the codec and record it. (2) Give every secret field of every model a field-level `serialize_with` or `encode` and make the conformance write the placeholder.

**Decision.** Option 1. In Rust and Swift the conformance of `SecretString` writes the plain string, because it is the codec the models use, and it is the one documented place where a secret is written in clear. Its `Debug`, `Display`, `description` and `debugDescription` forms print the placeholder. A caller who encodes a secret with `serde_json` or `JSONEncoder` outside the SDK serializer therefore writes the value, and the Rust and Swift pages say so.

**Consequences.** No code changes; the exception is now a decision and not a gap. Option 2 needs a field-level hook on every model and can be taken later with its own decision.

## D407: The factories of Paginator are hidden in every SDK and the set is one

**Context.** [#784](https://github.com/mridang/kaminoid/issues/784): the factories of `Paginator` are public in seven SDKs and hidden in five, and D123 names only `items()` and `pages()` as the public surface.

**Decision.** Following D123, the public surface of a paginator is `items()` and `pages()`. Every factory is hidden in the idiom of the language (`internal`, unexported, `@doc false`, `@internal`, package-private). The factory set is `ofCursor` with a `hasMore` argument, and nothing else: the separate `ofId` of Node, C# and Elixir and the `from_pages` of Rust fold into it, and PHP builds the same closure in the base API class.

**Consequences.** Java, Node, Python, Ruby, PHP, Dart and Rust hide their factories and the API surface snapshots change with them; this is a breaking change for a caller that paged a hand-written endpoint, and it is recorded on the issue for the language sessions that take it.

## D408: A stream exposes no counter and no closed flag

**Context.** [#788](https://github.com/mridang/kaminoid/issues/788): the bytes delivered, the lines read and the closed flag of a stream are public in Ruby, Rust and Elixir only.

**Decision.** The nine SDKs without the accessors are the majority and D118 gives a stream no surface beyond reading and closing it, so no SDK exposes the counters or the flag. They stay in the text form of the stream, whose field names are #712.

**Consequences.** Ruby (`bytes_delivered`, `closed?`), Rust (`bytes_delivered`, `is_closed`, `lines_read`) and Elixir (`bytes_delivered/1`) make them private, with their tests moved to the text form.

## D409: One public version constant in every SDK

**Context.** [#789](https://github.com/mridang/kaminoid/issues/789): `__version__` in Python and `VERSION` in Ruby are the only public constants, and the version is written in two or three places in the other SDKs.

**Decision.** Every SDK has one public constant, spelled in the idiom of the language: `VERSION` in Java, Kotlin, C#, PHP, Ruby, Dart, Swift, Elixir (`@version` with `version/0`) and Rust (`VERSION` from `CARGO_PKG_VERSION`), `__version__` in Python, `VERSION` in Node, and `Version` in Go. The default `User-Agent` and the telemetry scope read it.

**Consequences.** Language sessions add the constant and replace the private copies; Python and Ruby already comply.

## D410: The generated Makefiles share one set of target names

**Context.** [#791](https://github.com/mridang/kaminoid/issues/791).

**Decision.** Every Makefile has `build`, `install`, `test`, `lint`, `format`, `analyze`, `docs`, `clean`, `examples` and `examples-run`, and `audit` where D181 gives one. `analyze` runs the static analysis of the language (`typecheck`, `vet`, `dialyzer` and the like map to it), and is a no-op that prints that there is none in a language without one. `install` fetches the dependencies, or does nothing where the build tool does. The old names stay as aliases until the next major version. `all` and `format-check` are not part of the set.

**Consequences.** Each `makefile.mustache` and its golden gain the missing targets.

## D411: The pagination tests live in the test file of the paginator

**Context.** [#795](https://github.com/mridang/kaminoid/issues/795).

**Decision.** A unit test mirrors its source file, so the `pagination` catalogue rows are in `PaginatorTest`, `paginator_test` or its spelling in every SDK, as they already are in PHP and Go, and no row stays in the base API test or in the pet API test.

**Consequences.** Language sessions move the rows and add the paginator test template to the thin-template list of the language.

## D450: One idempotency key for all the retries of a call

**Context.** A retried `POST` carries nothing the server can use to see that it is the same call, and a caller who sets a key by hand gets it repeated only by accident ([#895](https://github.com/mridang/kaminoid/issues/895)). Speakeasy and Stainless SDKs reuse one key over the retries of a call.

**Decision.** The transport options take one optional setting, the name of the idempotency header (`idempotencyHeader` and the spelling of the language; it is unset by default, so nothing changes without it). The name is checked like a default header name and refused when it is not valid. When it is set, a call whose method is not `GET`, `HEAD`, `OPTIONS` or `TRACE` (the list is `IdempotencyRules.safeMethods`) and that carries no header of that name, compared without case, in the default headers or the per-call headers, gets one generated key: a random UUID version 4 in lower-case hyphenated form. The key is made once per call, before the call hook starts, so the hook sees it and can replace it. Every retry, every redirect hop and the replay after a `401` sends the same value. A key the caller sends is kept and repeated the same way. Unlike the `X-Request-ID` the SDK chooses, which is new for each attempt, the key belongs to the call. There is no per-call setting: a per-call header already does the job (D21).

## D451: The call hook is told of each retry

**Context.** A caller could not see how many attempts a call made, why one was retried or how long the SDK waited ([#906](https://github.com/mridang/kaminoid/issues/906)). Fern's Rust SDK has a retry observer.

**Decision.** The observer a call hook returns gets one more optional notification, `retry`, next to `finish`, in every SDK and in the idiom of the language. A language that cannot add a member to an existing observer type adds an optional second callback of the same name. It is told, for each retry and before the wait starts: the number of the attempt that failed (1 for the first send), the wait chosen in the unit and type the language uses for the duration of a call (the larger of the backoff and the server's `Retry-After-Ms` or `Retry-After`, capped as before), the status code of the failed attempt (0 when no response arrived) and the error that caused it (none for a status). It is called once per retry, in the order of the hooks of a chain, on the calling thread, and an error it throws is swallowed like one thrown by `finish`. It is not called for the last attempt, for a retry the time budget refuses, for the replay after a `401` or for a redirect, because none of them is a retry. A notification is optional: an observer written before it exists keeps working and nothing changes without one. The number of attempts of a call is one more than the number of notifications, so `CallOutcome` is not changed. The OpenTelemetry hooks are not changed either; they can record an event from `retry` in a later change.

## D452: The path of the property in a decode error

**Context.** A response that failed to decode told the caller what was wrong but not where, so a failure in `items[2].price` of a long body was a search ([#907](https://github.com/mridang/kaminoid/issues/907)). The stock Rust generator has `useSerdePathToError` for it.

**Decision.** When a model, a list or a map inside a body fails to decode, the `SerializationException` of the language carries the path of the failing value at the end of its text: the text the decoder gave, then ` (at <path>)`. The path is written by `DecodePathSyntax` and printed into every SDK from `decodePath`: the wire names of the properties and the keys of maps joined by a dot, a list index in brackets, so `items[2].price` and `[0].id`. A name outside letters, digits, underscore and hyphen is written as a quoted key in brackets (`labels["a.b"]`), with `"` and `\` escaped by a backslash. A failure of the whole body, with no property above it, has no path and keeps its text exactly. The path is only in the text; no new member is added to the error, and no dependency is added (Rust tracks the path itself instead of taking `serde_path_to_error`). The same rule holds for the decode of a response and for `ObjectSerializer.deserialize` called by the caller, and for failures that the decoder raises and those the SDK raises itself (an unknown enum value, a missing discriminator, a number out of range, a failed constraint check).

## D405: Undocumented fields and endpoints: `rawBody` on a call and `request` on the client

**Context.** The Stainless-generated SDKs (Anthropic, Increase) let a caller send a body field the document does not declare (`extra_body`) and call an endpoint the document does not describe (`client.request`), and keep authentication, retries and hooks while doing it. Only the extra query (D208) and the extra headers existed here ([#897](https://github.com/mridang/kaminoid/issues/897), [#898](https://github.com/mridang/kaminoid/issues/898), [#901](https://github.com/mridang/kaminoid/issues/901), [#903](https://github.com/mridang/kaminoid/issues/903)).

**Decision.** One shape in all twelve SDKs, in the casing of each language (`rawBody`; `raw_body` in Python, Ruby, Rust and Elixir; `RawBody` in C#; `WithRawBody` in Go).

- **`rawBody` on every operation's per-call options**, next to `timeout`, `headers`, `maxRetries` and `rawQuery`. It is a string-keyed map from a field name to any JSON value (the untyped JSON map of the language). It is merged into the top level of the JSON object body after the documented properties are written, in the order of the map. A key equal to the wire name of a documented property replaces that value where it stands (the extra wins and the position of the documented property is kept); any other key is added at the end. A `null` value is sent as JSON `null`; nested maps and lists keep their shape. An operation with no request body gets the map as its whole body with `Content-Type: application/json`; an empty or absent map adds nothing and creates no body. When the operation's body is not a JSON object (a form, multipart, binary, array or scalar body) the call is refused before anything is sent with `rawBody can only be added to a JSON object body` (Go writes it in lower case). The map is not validated against the document and the constraint checks of D55 do not see it. A page of a paged call sends it again, like `headers`. It is for a field the specification does not declare; it never changes the headers or the query (those have `headers` and `rawQuery`).
- **`request` on the client** (the entry point object), with the fixed parameters `method`, `path`, `query`, `headers`, `body` in that order and one trailing optional per-call options value of a new public type `RequestOptions` that holds `timeout`, `maxRetries` and the cancellation of the language (Go takes the `context.Context` first, as every Go call does). It sends the request through the same pipeline as a documented call (the client's authenticator, the default headers, the call hook, retries, redirects, the end-to-end timeout, the header checks of D402, cancellation) and returns the same result as a `...WithHttpInfo` call: the status code, the lower-cased headers, the raw body text and `data`, which is the decoded JSON value (the untyped value of the language) when the response content type is JSON and the body is not empty, and absent otherwise. The shared `request` pipeline lives in the base API class as a generic call with no declared response, so a failure is the typed error of its status, exactly as for a documented operation that declares no error schema.
- `method` is one of `GET`, `HEAD`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS` or `TRACE`, in any case, and is sent upper-cased; anything else is refused before anything is sent with `Unsupported HTTP method '<method>'`. `path` either starts with `/` (it is joined to the base URL of the client like the path of a documented operation, collapsing the slash) or is an absolute `http://` or `https://` URL (it is used as it is); anything else is refused with `The path must start with '/' or be an absolute URL`. The path is sent as written, never encoded; a `?` in it starts the query and the `query` argument is appended with `&`. `query` is a string-keyed map whose values are a string, number or boolean (written as a form value, encoded like an exploded query parameter) or a list of those (the key repeats); a `null` value is left out; the order of the map is the order sent. `headers` is a string-keyed map of strings that wins over the default headers like the per-call `headers` do (D21). `body` is any JSON value; it is always encoded as JSON, with `Content-Type: application/json` unless `headers` names its own content type, and an absent or `null` body adds no payload (where the transport of the language writes an empty body with `Content-Length: 0` for POST, PUT and PATCH, as Elixir does, that empty body is sent). A payload that is not JSON goes through the injected transport. No operation security applies, so the client-level authenticator is used, for the origins D950 allows.
- The call hook sees the operation id `request` and the given path as the URL template. The three refusals above are the argument error of the language (the one D402 names), never an SDK error.

**Consequences.** The per-call options of every operation and the client entry point gain a public member, so the API snapshots of all twelve change once. A sixth option is never added for the extra headers and the extra query: `headers` and `rawQuery` already are those. Tests: `options802` to `options813` in all twelve languages.

## D412: A parameter has one public name in every SDK, and an Options member is never renamed

**Context.** A parameter whose name equals a local of the generated method is renamed with a suffix, and each language listed its own locals, so the path parameter `path` was `pathParam` in nine SDKs and `path` in three, and the optional form parameter `url` was `urlParam` in Kotlin and C# only ([#857](https://github.com/mridang/kaminoid/issues/857)).

**Decision.**

- The names that two or more SDKs declare as a local or argument of a generated operation are reserved in all twelve (`CodeNames.SHARED_LOCALS`: `path`, `url`, `options`, `server`, `timeout`, `headers`, `auth`, `result` and the other names listed there). A parameter with one of those names takes the suffix of the language in every SDK, so its public name is `pathParam` or `path_param` everywhere. A name that only one language needs stays in that language's own list, which is a forced divergence of that language.
- Only a parameter that is an argument of the generated method takes the suffix: a path parameter, a required query, header or cookie parameter, and the body. An optional query, header or cookie parameter and every form field are members of the Options type, cannot clash with a local, and keep their name in every SDK (`url` and `Url`, never `urlParam`).

**Consequences.** The public names of a few parameters change in PHP, Python and Swift (`path`) and in the SDKs that did not reserve a shared name; the goldens and the API surface snapshots move with them.

## D413: Rules decided for the remaining cross-language differences of the final review

**Context.** Several issues of the last review round need one rule before the twelve SDKs can be made equal. The rules are decided here so that the language work has a specification; each issue names what is still to be done.

**Decision.**

- **Inline enum on an operation parameter ([#825](https://github.com/mridang/kaminoid/issues/825)).** The option keeps the plain wire type in all twelve SDKs, as ten of them do today. Go's typed enum (F876) and Node's unused constant are removed, and the check that the value is one of the declared values is the server's, as for a free string. A model property keeps its typed enum, because the model is what the caller reads back.
- **A binary member beside a JSON success body ([#835](https://github.com/mridang/kaminoid/issues/835)).** The method returns the union of the success bodies, and the decoder of the union reads the member declared binary from the raw bytes of the response for its status, never from the decoded text. The shared rule `DecidedStream.of` keeps the binary kind only when no JSON success is declared beside it; it changes in the same pull request as the decoders of the twelve SDKs.
- **The replay after a 401 ([#822](https://github.com/mridang/kaminoid/issues/822)).** The replay is part of the call: it runs under the end-to-end deadline of the call (D137) and under the retries the first send left, in every SDK, and PHP sends it through the retrying path with the per-call timeout.
- **Package metadata options ([#864](https://github.com/mridang/kaminoid/issues/864)).** `repositoryUrl`, `homepageUrl`, `authors`, `documentationUrl`, `issueTrackerUrl` and `licenseId` are registered once in `AbstractBetterCodegen` and read once. `homepageUrl` falls back to `repositoryUrl`, `authors` is split on a comma, and an empty value counts as absent. The language pages list the same shared options.
- **Operation documentation ([#828](https://github.com/mridang/kaminoid/issues/828), [#831](https://github.com/mridang/kaminoid/issues/831)).** The sentence for the `server` argument, the options argument (it names the per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision), the `WithHttpInfo` variant (the summary of the operation followed by its status code, headers and body), the parameter examples and the read-only and write-only notes is decided once in the shared Java code and printed by every template. The `WithHttpInfo` variant keeps the external documentation link of the operation.

## D460: Three states of an optional nullable property in a PATCH body are an opt-in

**Context.** An optional and nullable property keeps the language's own optional type, so an absent key and an explicit `null` read the same and neither is written (F834, D112). In a PATCH body the two mean different things to the server (RFC 7396): an absent key leaves the field as it is and a `null` clears it, so a caller could not clear a field ([#902](https://github.com/mridang/kaminoid/issues/902)). D112 left a three-state value out until one rule fits all twelve languages. This is that rule.

**Decision.** The generator option `threeStateOptional` is off by default, and without it no SDK changes. With it, in all twelve:

- A property qualifies when it is optional and nullable and its schema is carried by a JSON request body of a `PATCH` operation, directly or through a property, an item, a composition or a discriminator mapping. An `allOf` part without a discriminator lends its properties to that schema only, so another schema built from the same part does not change; a base class with a discriminator brings its subtypes, because they hand the property up. JSON is `application/json` or any `+json` type, because no other body has a `null`. A schema that a PATCH body shares with a response or another body is one model, so it holds three states there too.
- Absent is the state a property has until the caller sets it, and its key is not written. Null is written as `null`. A value is written in the wire form of its type. Decoding keeps the three apart, so a decoded body is written back as it was. A null and an absent property are not equal.
- No schema default is sent for the caller. An optional property of such a body has no default, nullable or not, because a default the caller did not set would overwrite the server's value. A `const` keeps its value.
- An optional property that is not nullable, and a required one, keep their two states and their type: a `null` is not a legal value of the first, and an absent key is not a legal state of the second.
- The opt-in constraint validation (D189) checks the value a property holds and skips an absent or null one.

No language is left out. What differs is what each one already has to tell absent from null, and a type is added only where it has nothing:

| Language | Absent | Null | A value |
|---|---|---|---|
| Dart, Kotlin | `PatchValue.absent()`, the default | `PatchValue.ofNull()` | `PatchValue.of(value)` |
| Swift | `.absent`, the default | `.null` | `.value(value)` |
| Java | the builder method is not called | `null` | the value; the model reads a `PatchValue<T>` |
| C# | the initializer does not name it | `null` | the value; the property is a `PatchValue<T>` |
| Go | the zero value of `models.Nullable[T]` | `models.NewNull[T]()` | `models.NewNullable(value)` |
| Rust | `None` | `Some(None)` | `Some(Some(value))` |
| Node | `undefined` | `null` | the value |
| Python | not passed (not in `model_fields_set`) | `None` | the value |
| Ruby | not passed (`attributes.key?` is false) | `nil` | the value |
| PHP | `PatchValue::Absent`, the default (`isAbsent()`) | `null` | the value |
| Elixir | `PatchValue.absent()`, the default | `nil` | the value |

- A parameter is written as before: an absent or null property of a model in a query, header, path or cookie parameter is left out.
- In Java the builder method of a three-state secret takes a `SecretString` only, because a second overload for plain text would make `null` ambiguous.
- Go already had the type (D289), and `Option<Option<T>>` is how serde users write a merge patch field, so neither takes a new one. Node, Python and Ruby record what the caller gave, so the SDK reads that.
- Dart, Kotlin, Swift, Java and C# have one null and no record of an argument that was left out, so the property needs a type. It has one name in all five, `PatchValue`, which no language's standard library uses (`Optional` and `Nullable` are taken in Java and C#). PHP and Elixir have no generic type to wrap a value in, so there `PatchValue` is the absent state alone and the value stays bare.

**Consequences.** `RequestBodyReach.patchSchemaNames` finds the schemas, the model pipeline marks the fields (`DecidedModel.Field.threeState` and `undefaulted`), and each descriptor declares its cell once (`threeStateFieldCell`), so the templates decide nothing. `PatchValue` is generated, and its name is reserved, only with the option on. The petstore goldens are generated with the option, and its one PATCH body with a schema is `PetProfileUpdate`. Tests: `threestate001` to `threestate007` in all twelve languages, `serialization850`, `AbstractBetterCodegenTest`, `SharedModelGeneratorTest`, `RequestBodyReachTest`, `PresenceSyntaxTest` and `ModelDescriptorTest`.

## D470: C# reads and writes JSON through a source-generated context

**Context.** The C# SDK serialised by reflection. Trimming needed a keep-list and suppressed warnings, and Native AOT, which has no reflection for JSON, was not supported ([#905](https://github.com/mridang/kaminoid/issues/905)).

**Options.** (a) One generated `JsonSerializerContext` that names every type. (b) Metadata written by our own templates through `JsonMetadataServices`. (c) A handwritten reader and writer per model.

**Decision.** Option (a). `ModelJsonContext` is internal and names every model, nested enum, tuple and container that a property, a parameter or a response is printed as, every type inside one, and the free-form values. Java decides that closed set (`CSharpJsonTypes`) and writes each type fully qualified, because a model may be named like a library type. A compound type gets a property name of its own, because the source generator names a type by its simple name and two models may each declare a `StatusEnum`; a scalar keeps the generator's own name, because the generator finds the converter of a scalar by it. The converters a model nests are `internal`, not `private`, so the context can name them. The project sets `IsAotCompatible`, so every build runs the trim and AOT analysers with warnings as errors, and the keep-list `ILLink.Descriptors.xml` is gone. The model shape, the wire bytes and the public API do not change. The other eleven languages need no change, because this is about one serializer.

## D471: A decoded C# model is built by its constructor and its init accessors

**Context.** The source generator passes every `init` property through an object initializer. That overwrites the default of a property the payload leaves out with null or zero, and it refuses an `init` dictionary of undeclared properties outright. The models are immutable, so the properties stay `init`.

**Decision.** `ModelShapes` gives the metadata of each model its parameterless constructor and one setter per property, each an `UnsafeAccessor` that the compiler binds by name without reflection. Only the properties that arrived are set, as the reflection resolver did it. The accessor of an inherited property belongs to the record that declares it. The same file rebuilds the lists and maps of the document in key order and converts typed undeclared properties, both of which used reflection before.

## D472: Reflection is the fallback for a type the document does not name

**Context.** A caller on the JIT can put an object of any class in a free-form value today. The generated context cannot name that class.

**Decision.** Where the application lets System.Text.Json use reflection, the reflection resolver answers for a type the context does not name, so nothing changes for a caller on the JIT. In an application published trimmed or with Native AOT that switch is off, the publish step removes the fallback, and such a type fails with `SerializationException`. The README names the free-form values that always work. `CSharpTrimmedSpec` publishes a consumer both ways, with every trim and AOT warning as an error, and runs it, because a test on the JIT hides a type or a converter that only reflection finds.

## D480: Ruby ships Sorbet RBI files that are written from the finished RBS files

**Context.** Ruby shipped RBS only, so a Sorbet user had no types for the SDK ([#899](https://github.com/mridang/kaminoid/issues/899)). The Stainless Ruby SDKs ship an `rbi/` tree with no `sorbet-runtime` dependency, and Tapioca imports the `rbi/` folder of a gem.

**Options considered.** (1) A second set of templates for the RBI files, next to the RBS ones. (2) A Java step that reads each finished RBS file and gives the same declarations to one template.

**Decision.** Option 2.

- `RubyRbiTypes` reads an RBS type or method form and spells it for Sorbet, `RubyRbiFile` does the same for the declarations of a file, and one template, `rbi.mustache`, lays them out. `sig/<path>.rbs` gives `rbi/<path>.rbi`. The RBS text already states every decided type, so the two trees cannot differ, and a new signature needs no second edit. A declaration the step cannot read stops the generation with its text.
- An RBI file states what a caller can use. Private methods, instance variables and RBS interfaces are left out (the RBS now marks as `private` the helpers that the gem keeps private and that it declared as public), and so are the stubs of other gems (`sig/vendor.rbs`, `sig/faraday.rbs`), because a caller has the RBI files of those gems from Tapioca.
- Sorbet has no structural type, so a value typed by an RBS interface (a call hook, a content decoder) is `T.untyped`. A nominal interface would refuse a correct object, because the gem has no such module at run time.
- Sorbet cannot tell a keyword form of a method from a positional one, so of two forms that take other parameters the first is kept, which is the keyword form of a `Data` class.
- A type parameter `T` is the type member `Elem`, and a model named `T` takes the `Model` suffix, because `T` is the module of every Sorbet type.
- The gem depends on neither `sorbet` nor `sorbet-runtime`.

**Consequences.** Ruby only: the other 11 languages state their types in one form that every checker of the language reads. `RubySorbetSpec` runs Sorbet over the shipped tree, over the shipped example and over a caller with mistakes, and `mocking010` compares the RBI files with the classes. This builds the design of D432.

## D490: A flag handed over as a list is still a flag

**Context.** D325 lets a flag stand only around a block of several lines or a partial, and never inside another flag. A view that returned `OptionalBlock.when(flag)`, a list of one item or none, was outside the rule: `TemplatesStayThinTest` read the name as a loop over prepared data. The Elixir, Rust, Kotlin and Swift templates chose a single line, or a part of one, by such a list in some 200 places, and nested one in a flag in some 80 ([#400](https://github.com/mridang/kaminoid/issues/400)).

**Options.** (a) List the names as flags by hand. The vocabulary is shared by the twelve languages, so a name that is a flag in one and a list of rows in another could not be listed. (b) Read the names from the generator classes of the language: an accessor that returns `List<Boolean>`, and a key that holds the result of `OptionalBlock.when`.

**Decision.** Option (b). The rule of D325 holds for those names. A single line is a text that Java decides and hands over with `OptionalBlock.of`, and the template prints it. A block with an inner condition is a partial. A section that holds only a line break is layout, so it stays. Within one language a name is either a flag or a list of rows, never both.

**Consequences.** `TemplatesStayThinTest.aFlagHandedOverAsAListAddsABlockAndNothingElse` checks Elixir, Kotlin, Rust and Swift. The other eight languages still choose single lines this way and are not checked yet. The generated SDKs do not change.

## D1090: The project is called kaminoid

**Context.** The project was called openapi-generator-plus, which reads as a part of OpenAPI Generator, and its README called it Opigen. The GitHub repository is now `mridang/kaminoid` ([#973](https://github.com/mridang/kaminoid/issues/973)).

**Options considered.** (1) Rename everything, the Java packages, the Maven coordinates and the generator ids included. (2) Rename what people read and download, and keep the names that a build or a configuration file holds.

**Decision.** Option 2.

- The new name is on the documentation, the repository URLs, the native binary and its release archives, the container image `ghcr.io/mridang/kaminoid`, the npm package `@mridang/kaminoid`, the playground and the `Code generated by kaminoid. DO NOT EDIT.` line of the generated Go files.
- The Java packages `io.github.mridang.codegen`, the Maven group `io.github.mridang` and artifact `codegen-plus`, and the generator ids such as `java-plus` keep their names, because a new name breaks every build and configuration that uses them.
- Two old names stay in the generated code, because a new one changes the output for existing users: the Ruby module `Opigen::Client`, which is the default when no `moduleName` is set, and the marker `:"$openapi_generator_plus_no_auth$"` in a type of the Elixir SDK. Names that only the build and the playground use internally stay too.

**Consequences.** GitHub redirects the old address of the repository. A container registry does not redirect, so new images are only under the new name and a script that pulls `ghcr.io/mridang/openapi-generator-plus` has to be changed to get them. Regenerating a Go SDK changes the first line of its files. The other eleven languages write no such line, so their output does not change.

## D1100: Query parameters set once on the client are an untyped map

**Context.** A parameter that many operations take, such as a tenant or an API version, had to be passed on every call or sent as a header ([#940](https://github.com/mridang/kaminoid/issues/940)). Stainless has an untyped map of default query parameters; Speakeasy and Fern make a parameter that the document marks a typed client option.

**Options considered.** (1) The untyped map. (2) The typed form, which needs a vendor extension or a normaliser rule to name the parameters, because no OpenAPI keyword says that a parameter belongs to the client. (3) Both.

**Decision.** Option 1. The client and its `Configuration` take one map, `defaultQueryParams` in the casing of each language, next to the call hook. A value is a string, a number, a boolean or a list of them (the name repeats), and a null value or list item is left out, exactly as in the `query` of `request` (D405), whose forms it takes (Elixir also takes a list of pairs, sent in its own order). The values are written after the parameters of the call and the query of its credential and before its `rawQuery`, in the order of the map (in name order where the map of the language has none). A default whose name the URL already carries, or that the `rawQuery` of the call names, is left out, so what a call sends wins. The defaults go wherever a default header goes: to an operation with its own server, to a page fetched by its URL and to an absolute URL given to `request`; the requests of the OAuth2 token endpoint and of OpenID Connect discovery do not carry them. The text form of the configuration masks a value whose name is sensitive, by the rule of the default headers.

**Consequences.** The typed form is not built: no client-level parameter is generated from the document, and no vendor extension marks one. D226 stays as it is. Tests: `options970` to `options973`.

## D1101: A callback decides a retry for one call

**Context.** A caller could set how many times a call is retried but not whether a given failure is worth it ([#941](https://github.com/mridang/kaminoid/issues/941)). The usual wish is to stop the retry of a `POST`, or to retry one status that a server uses for "not ready yet".

**Options considered.** (1) Let the caller replace the list of retried statuses. (2) A callback for one call that can stop or force a retry. (3) A callback on the client.

**Decision.** Option 2. The per-call options of every operation, and those of `request`, take `shouldRetry` in the casing of each language. It is given the `RetryInfo` the call hook also sees (D451: the attempt, the wait, the status or 0, the error) and a boolean that says whether the SDK would send the request again by its own rule, and it returns a boolean that decides. So `false` stops a retry, `true` forces one, and returning the second argument keeps the rule. It is asked for a status of 400 or more, and for a dropped connection, also one of a method that is not idempotent and that the SDK would not send again. It is asked only while a retry is still possible: not without a retry left, not for a body that can be sent once, not when the wait does not fit in the timeout, and not after a timeout, a cancellation, a TLS failure or a body over the size limit, and not for a `401`, which the renewal of the credential answers. It runs before the `retry` notification of the hook, so the hook is told only of a retry that happens. An error it throws ends the call and reaches the caller. In Go, Rust and Swift the callback returns only the boolean and has no error to report.

**Consequences.** The default list of statuses (F823) and the headers a server steers a retry with (D341) are unchanged, and the caller cannot replace the list; the callback sees their verdict as its second argument. A custom transport that runs its own retry loop has to ask the callback itself. Tests: `retries971` to `retries975` and `retries977`.

## D1102: The document can turn retries off for one operation

**Context.** The author of an API knows which operation must never be sent twice, and the caller may not ([#941](https://github.com/mridang/kaminoid/issues/941)).

**Decision.** An operation that carries `x-fern-retries: {disabled: true}` is sent once in every SDK. Neither the `maxRetries` of the client or of the call nor `shouldRetry` changes that. Fern gave the extension its name and meaning, and it is read in Java as the pagination hints of Fern and Speakeasy are (D123), so a template never sees it. Any other content of the extension has no effect. The renewal after a `401`, which replaces a refused credential, still happens, and so does the reconnect of an event stream, which has its own setting. A document without the extension gets it through the normaliser, like any other change to a document.

**Consequences.** No generator option is added (D226). Test: `retries976`.

## D1103: A union has a match method where the compiler can check it

**Context.** A caller of a `oneOf` or `anyOf` tests `isX()` and reads `asX()`, so a variant that is forgotten, or that the document gains later, is missed silently ([#945](https://github.com/mridang/kaminoid/issues/945)).

**Options considered.** (1) `match` in all twelve SDKs. (2) Only where a missing handler is a compile error.

**Decision.** Option 2. In Java, Kotlin, C#, Dart, Swift and Rust a union has `match` (`Match` in C#, `match_with` in Rust, where `match` is a keyword). It takes one required handler per variant, in the order of the document and named `on` and the name of the variant, calls the one whose variant the union holds with the value in its own type, and returns what it returns. When several variants of an `anyOf` hold, the first declared one is called. A handler left out does not compile, and neither does a call written before the document gained a variant. In Java, Kotlin, C# and Dart a union can be built around a value that is none of its variants; `match` then fails with the error the language uses for an invalid state and the text `The <Union> union holds no declared variant`. A Rust `anyOf` is a struct with one optional field per variant, so it can be empty: its `match_with` returns a `Result` whose error, `ConfigurationException::InvalidState`, has the same text. A Swift union and a Rust `oneOf`, which is an enum, always hold a variant.

Where a language gives a variant no `isX()`, because a value cannot be tested for its type (a list or a map in Java, for example, whose element type is gone at run time), that union has no `match` in that language. The base of an `allOf` family with a discriminator is a model and not a union, so it has none.

The other six are left as they are:

- **Go** has no exhaustive switch, and a method cannot have a type parameter, so `match` could not return the type of its handlers.
- **Node** has no union object: a union is a TypeScript type that is erased, with its `isX` functions beside it, so there is no value to put a method on, and a chain of tests that ends in an assignment to `never` is already checked by the compiler.
- **Python, PHP, Ruby and Elixir** check no call before it runs, so a missing handler would fail at run time, which is what `match` exists to prevent. The type checkers of Python and PHP are optional, and a caller without them would get no protection.

**Consequences.** `isX()` and `asX()` stay in every SDK. Tests: `unions971` and `unions972`.

## D960: A file part takes its filename and media type from the BodySource

**Context.** A multipart file part was always sent under the field name (D234), so an API that stores the name, or reads the format from the extension, got `file` instead of `invoice.pdf` ([#936](https://github.com/mridang/kaminoid/issues/936)). The Stainless SDKs let the caller name the part.

**Decision.** `BodySource` gets two optional values, `filename` and `contentType`, set by `withFilename` and `withContentType` next to `withLength` (in the casing of the language). Each returns a copy, so a source can be shared, and each has a reader of the same name. They are written in the headers of a file part and nowhere else; a raw binary body ignores them, because the operation declares its media type.

- The filename of a part is the one that was set, else the field name as before. An unnamed part (D287) has no field name, so it has a filename only when one was set.
- The media type of a part is the one that was set, else the one the Encoding Object declares (D166), else the one of the extension of the filename. So `withFilename("invoice.pdf")` alone gives `application/pdf`.
- An empty value counts as not set. A value with a CR, LF or NUL is refused before anything is sent, with the error that the SDK already raises for a part header.
- A source made from a path does not send the name of that file by itself. The name of a local file would then leave the machine without the caller asking for it, and every request sent today would change.

**Consequences.** Additive: the streaming rules of D234 and the bytes of a source with neither value do not change. Tests: `operations960` and `operations961`.

## D961: A call can leave out a default header

**Context.** A call could add or replace a default header but not remove it ([#956](https://github.com/mridang/kaminoid/issues/956)). The Stainless TypeScript SDK removes a header whose value is `null`. Go, Rust and Swift have no null in a map of strings, so that form cannot be the same in twelve languages.

**Decision.** The per-call options take `omitHeaders`, a list of header names compared without case. The call is sent as if neither the configuration nor the transport options held a default header of that name. This one sentence decides every other case: a header the call sets itself is sent even when its name is in the list, a header the SDK writes (`Accept`, `Content-Type`, `User-Agent`, the credential, the trace context, the request id) still goes out, and a generated idempotency key is no longer held back by the default header it replaces. A name that no default header has does nothing. Every retry, redirect, page and reconnect of the call leaves the header out, and the next call sends it again. The `RequestOptions` of `client.request` take it too. The SDK's own client is told the names with the request. A transport that the caller wrote is told them only where its interface already takes per-request options that can grow (Go, Node and the languages like them). Elsewhere a new argument would break it, so it keeps its own default headers and only those of the configuration are left out.

**Consequences.** Tests: `options960` and `options961`.

## D962: The attempt number is sent in a header the caller names

**Context.** A server cannot tell a retry from a first attempt ([#955](https://github.com/mridang/kaminoid/issues/955)). Stainless and Kiota send a count of their own; the names differ (`X-Stainless-Retry-Count`, `Retry-Attempt`) and no standard one exists.

**Decision.** The transport options take `attemptHeader`, the name of the header, next to `idempotencyHeader` (D450) and checked by the same rule. It is unset by default. When it is set, every send carries the number of the attempt: `1` for the first and one more for each retry. It is the number that the retry notification reports (D451), so a client log and a server log agree, and the replay after a `401` starts at `1` again as it does there. A redirect hop carries the number of its attempt, to another origin too. A header of that name that the caller sends, in the default or the per-call headers, is kept. The number is on the headers before the call hook sees them.

**Consequences.** The header is on the first attempt too, so a missing header means that the option is off and never that it was the first attempt. Tests: `retries960` to `retries962`.

## D963: A request body is compressed with gzip on request

**Context.** The SDKs decode compressed responses (D205) and send every body as it is ([#949](https://github.com/mridang/kaminoid/issues/949)). Kiota has an opt-in handler that compresses the body and sends it again as it is after a `415`.

**Decision.** The transport options take `compressRequests`, `false` by default. When it is on, a body that the SDK serialised itself (JSON, form, text) is sent gzipped with `Content-Encoding: gzip`. The body is compressed once per call and every attempt sends the same bytes.

- A `BodySource` and a multipart body are sent as they are. They are streamed (D234): compressing one loses the `Content-Length`, and a file is usually compressed already.
- A call that carries a `Content-Encoding` header of the caller, from any layer, is not compressed, and neither is an empty body.
- A `415 Unsupported Media Type` on a compressed call is answered by sending the body once more as it is, at once. The server has refused the request without acting on it, so this holds for every method and with `maxRetries` at 0. It is not a retry: the attempt number stays and the retry notification is not called. A `415` on the plain body is the error of the call. The client does not remember the answer.
- A redirect that drops the body drops `Content-Encoding` with it.

**Consequences.** There is no size limit below which a body is left alone, because that would make a bug depend on the size of the data. Tests: `transport960` to `transport962`.

## D964: Every operation can hand over its request without sending it

**Context.** Batching, a custom sender and a preview need the finished request ([#957](https://github.com/mridang/kaminoid/issues/957)). Kiota has `ToGetRequestInformation` on every request builder. The supplied transport and the call hook only see a request that is being sent.

**Options considered.** (1) One method per operation. (2) A mode of the client in which every operation returns its request: the return type of each method would have to change, which a typed language cannot do. (3) A transport that records the request and throws: this works today and is what the issue calls serving it in part.

**Decision.** Option 1: `<operation>AsRequest` takes the arguments of the operation and returns a `BuiltRequest` with `method`, `url`, `headers` and `body`. It is what the SDK hands to its transport for the first attempt: the arguments are checked, the credential is applied (an OAuth 2 authenticator may ask for a token), and the default headers of the configuration, the trace context, the idempotency key, the attempt number and the compression are in place. The body is the one a transport takes: the serialised bytes, a `BodySource` for a binary or multipart body, or none. The transport adds its own default headers, `User-Agent`, `Accept-Encoding` and the request id when it sends, so the four values passed to `sendRequest` of a transport make the same call. The one exception is a default header of the transport options that the call named in `omitHeaders`: the transport does not know the call and adds it again. No request is sent and the call hook is not called. The string form shows the method and the URL without its query, never a header or the body, because the request holds the credential.

The name does not end in `Request` alone: documents have both `getAccess` and `getAccessRequest`, and the two methods would clash. `BuiltRequest` is a reserved type name (D253).

**Consequences.** One public method per operation. Each operation builds its request in one private function that the call, this method and the method of D965 share, so its code is not repeated. Tests: `operations962` and `operations963`.

## D965: Any operation can hand over its unread response

**Context.** Only a binary, JSON Lines or event stream response streams (D118, D119). A very large JSON body had to fit in memory ([#954](https://github.com/mridang/kaminoid/issues/954)). The Stainless SDKs hand over the raw response of any call.

**Decision.** Every operation that decodes a body gets `<operation>WithStreamingResponse`. It takes the same arguments and returns the `ByteStream` of D119, which has the status code, the headers and the unread body, as soon as the headers arrive. Everything before that is the call it stands beside: the same retries, redirects, authentication, call hook and `Accept` header, and a status outside 2xx raises the same typed error. After that the rules of a stream hold (D121): the call timeout has ended, the idle timeout of the transport bounds the gap between two reads, nothing is retried and the caller closes the stream. The body is not decoded. An operation that already returns a stream, and one that returns nothing, gets no second method. A transport that cannot stream fails the call as it does for a binary response.

**Consequences.** This extends D118 and adds no type. Tests: `streaming960` and `streaming961`.

## D966: A documented operation can run against a URL that the server returned

**Context.** A saved link or a delta link could only be followed inside a paginator, or with `client.request`, which returns untyped JSON ([#947](https://github.com/mridang/kaminoid/issues/947)). Kiota has `WithUrl` on every request builder.

**Decision.** The per-call options take `requestUrl`, an absolute `http` or `https` URL. It takes the place of the base URL, the path and the documented query of the operation, because a URL from a server already holds them; the path and query arguments of that call are not sent. Everything else is the operation: the method, the body, the headers, the typed result and the typed errors. The `rawQuery` of the same call is still appended, and a fragment in the URL is dropped. Any other text is refused before anything is sent with `requestUrl must be an absolute http or https URL`, the argument error of the language.

The credential follows the rule of `client.request` with an absolute URL ([#935](https://github.com/mridang/kaminoid/issues/935)). It is sent only when the origin of the URL (scheme, host and port) is the origin of the base URL of the client; to any other origin the call goes out without it. A URL with user information, or with a backslash before its path, counts as another origin, because two parsers can read a different host from it. A next link that a paginator resolved and checked is no such URL: it keeps the credential, also when the base URL itself holds user information. The default headers are sent wherever the call goes; a call that must not carry one leaves it out with `omitHeaders` (D961).

On a `<operation>Pages` method the URL is the first page, which is how a delta link is read. The later pages are found as the document says: a next link is followed, and a cursor, an offset or a page number is sent to the documented URL.

**Consequences.** Tests: `options962` to `options964` and `pagination960`.

## D1000: The options carry the supplied HTTP client in Python and Rust too, and the refusal of D421 also runs where the client is passed apart

**Context.** D421 refuses a proxy, a CA path and `verifySsl(false)` next to a supplied HTTP client when the options are built ([#764](https://github.com/mridang/kaminoid/issues/764)). In Python, Rust and PHP the client was an argument of the client constructor and not part of the options, so the options build could not see it. A PSR-18 client also needs a request factory and a stream factory, which are not options.

**Options.** (1) Leave the refusal in the constructor of the three. (2) Move the client into the options and remove the constructor argument. (3) Let the options carry the client in Python and Rust, and keep the constructor argument, which runs the same check.

**Decision.** Option 3. Python has `TransportOptions.builder().pool_manager(pool)` and Rust has `TransportOptionsBuilder::http_client(client)`, and `build()` refuses the conflict as in the other nine. The `pool_manager` argument of the Python client and the `with_client` and `with_http_client` constructors of Rust stay; the client and the options first meet there, so they run the same check with the same sentence, and a client passed that way is used in place of the one in the options. PHP refuses in `Client::withHttpClient`, the only place that has the client.

The native type in the sentence is `HttpClient` (Java, Kotlin, C#), `HttpMessageHandler` (C#, when a handler is supplied), `HttpClient` or `RoundTripper` (Go, after the text of `ErrTransportConflict`), `fetch` (Node), `http.Client` (Dart), `Faraday::Connection` (Ruby), `PoolManager` (Python), `ClientInterface` (PHP), `reqwest::Client` (Rust), `URLSession` (Swift) and `Req connection` (Elixir, where only `:connect_options` and `:finch` supply a connection).

**Consequences.** A redirect setting next to a supplied client is accepted everywhere, so it has to work: Swift now applies `followRedirects` and `maxRedirects` to the requests of a supplied `URLSession`, where it used fixed defaults. Tests: `lifecycle041`, `langpython261`, `langrust114`, `langswift119`.

## D1001: No generic OAuth 2 or OpenID Connect authenticator reads the environment

**Context.** D422 names the password, client credentials, authorization code and device authenticators ([#756](https://github.com/mridang/kaminoid/issues/756)). The implicit and OpenID Connect authenticators of Dart and Elixir had the same fallback, and the same ones of the other ten SDKs have none.

**Decision.** The rule of D422 covers all six generic authenticators. The authenticator generated for a security scheme reads the variables of that scheme and passes the values on (F862). Dart takes the required values in the order of D191 as positional parameters, the scopes included, and `refreshUrl` and `clientAuthMethod` as named ones, as Elixir takes them in its options list. In Elixir, whose arguments have no static type, a `nil` credential raises `ArgumentError` with `Missing the credential 'client_id': pass it as an argument`.

**Consequences.** Calls of the generic Dart authenticators change from named to positional arguments. Tests: `langelixir130`, `BetterDartCodegenTest.anOAuthWrapperReadsItsVariablesAndPassesTheCredentialsInOrder`.

## D1002: The cases of D403 and the retried discovery request are one behaviour in all twelve SDKs

**Context.** D403 decided the blank success body, the expired token without a refresh token and the colliding query names, but not every SDK followed it ([#719](https://github.com/mridang/kaminoid/issues/719), [#735](https://github.com/mridang/kaminoid/issues/735), [#749](https://github.com/mridang/kaminoid/issues/749)), and the Rust transport sent an OpenID Connect discovery request once where the others retried it ([#690](https://github.com/mridang/kaminoid/issues/690)).

**Decision.**

- The error for an expired token with no refresh token is `OAuth2TokenException` in every SDK. In Swift it is the case `noRefreshToken`. Rust drops `OAuth2AuthorizationCodeException::NoRefreshToken`, which had its own text, and no longer reports the device flow as not polled.
- Java, Kotlin, Python, Ruby and PHP keep the fields of an exploded object under the name of their parameter until the query or form text is written, as the other seven do. A field therefore stands where its parameter is declared, and one that shares a name with another parameter is a second pair.
- The Rust transport retries a request of an idempotent method itself, under `TransportOptions::max_retries` and within the one timeout. `RequestOptions::max_retries` replaces the count for one request; an operation call sets it to zero, because `BaseApi` makes its retries, and so does a token request, which is sent once. A plain `send_request` is sent once too, because `BaseApi` calls it through a client that wraps the transport, and two retry loops would multiply (`langrust115`).

**Consequences.** Shared tests: `authoidc055`, `authoauthtwodevice707`, `authoauthtwoauthcode022`, `serializationwire514` and `serializationwire515`.

## D970: A reference page with a call of every operation, and its export as `x-codeSamples`

**Context.** An SDK shipped one quickstart and a table of its operations, and four of the six generators we compared commit a page with a ready call per operation ([#939](https://github.com/mridang/kaminoid/issues/939)).

**Options considered.** (1) Examples that take every argument as a parameter of the function around them, which always compile and show nothing about how a value is built. (2) Examples with values, made from the schema.

**Decision.** Option 2, with option 1 for the values that cannot be made up. Every SDK ships `REFERENCE.md`: one section per API group and one entry per operation, with its method, path, summary and a function that takes the client and makes the call. The call passes the path parameters, a required body and an Options object with its required parameters, and leaves out what a caller may leave out.

- `ExampleValues` makes the value: the example a parameter or a scalar schema declares when it fits the schema and its format, else the first enum value, else a fixed text for the format, else the smallest value inside the bounds. A model holds its required properties only.
- The value is written by the same code that writes a schema default (`SchemaDefaults`), so an example and a default of one type look the same. `ReferenceSyntax` is what a language declares on top of that: the form of an argument, of the Options object and of an import.
- A value that cannot be made up (a file, a string with a pattern and no example, a secret, a free-form object) is a parameter of the example's function, so that no example shows a value the server would refuse.
- A deprecated operation is listed with its deprecation text and no call, for the reason the quickstart avoids one: an example must not teach it, and several linters refuse it.
- An operation that only streams is called by its stream method, and every example that opens a stream closes it (Rust closes it when the value goes out of scope).
- The option `codeSamples` (default false) also writes `code-samples.overlay.yaml`, an OpenAPI Overlay 1.0 with one `x-codeSamples` entry per call. An overlay leaves the document of the caller alone, and the overlays of several SDKs can be applied one after the other, because an overlay appends to a list.

**Consequences.** The fence gate of each language compiles the page with the README (`<Lang>ExamplesSpec`), and `examples007` checks in every SDK that the page has every operation and a call exactly where the operation is not deprecated. Nothing on the wire and no public signature changes.

## D971: The deprecation marker carries the reason, the replacement and the dates

**Context.** The marker of a deprecated operation always read `This operation is deprecated.`, so a migration hint in the document never reached the editor ([#943](https://github.com/mridang/kaminoid/issues/943)).

**Decision.** The sentence stays and is followed, on the same line, by what the document declares: the reason (`x-speakeasy-deprecation-message`, else the `description` of `x-ms-deprecation`), `Use <method> instead.` (`x-speakeasy-deprecation-replacement`, an operation id, printed as the method the SDK gives that operation), `Deprecated since version <version> (<date>).` and `It will be removed on <removalDate>.` (`x-ms-deprecation`). The text is the same in all twelve SDKs but for the name of the method, and it stands where each language keeps its marker.

- The operation must be marked `deprecated: true`. An extension alone marks nothing.
- The extensions are read from the operation as D170 reads one, but without the `exposedExtensions` option. That option exists because an extension is often internal to the authors of the API; these are written for the callers.
- A replacement the document does not declare is printed as it is written, with a warning.

**Consequences.** Documentation only. Parameters, properties and schemas keep their plain sentence. `operations901` checks the text in every SDK.

## D972: A pre-release operation says so

**Context.** D170 could print `x-fern-availability` as a line of text, and no SDK marked the operation ([#959](https://github.com/mridang/kaminoid/issues/959)).

**Decision.** An operation whose `x-fern-availability` (a plain value, or the `status` of an object) is `alpha`, `beta` or `preview` ends its description with `Pre-release (<stage>): this operation can change or be removed without notice.` and the `message` of the object, in all twelve SDKs. Every other value adds nothing. Node also writes the TSDoc tag, `@alpha`, or `@beta` for a beta and a preview, as Fern does.

**Options considered.** A marker in more languages. C# `[Experimental]` and Kotlin `@RequiresOptIn` stop the build of every caller until they silence it, and removing the marker later is a change to their code as well. Dart `@experimental` needs `package:meta`, which the package does not depend on. Java, Python, Ruby, PHP, Go, Rust, Swift and Elixir have no marker that a package outside their standard library can use. A documentation tag that never changes whether a program builds is the only form added.

**Consequences.** Documentation only. `operations902` checks the sentence in every SDK, and the tag in Node.
## D1060: A bounded read of a stream gives a buffered response in PHP too

**Context.** `readBounded` returned an `ApiHttpResponse` in eleven SDKs and a string in PHP, where it was marked internal ([#810](https://github.com/mridang/kaminoid/issues/810)). PHP has no `ApiStreamResponse`, because a `ByteStream` already carries the status and the headers.

**Decision.** `ByteStream` stays the stream response of PHP, and its `readBounded(int $maxBytes)` is public and returns an `ApiHttpResponse`: the status, the headers, and the text of a text content type or the base64 text of any other one, as a buffered response has it.

**Consequences.** No second class that holds the same three things is added to PHP. Test: `langphp860`.

## D1061: The replay after a 401 runs in what the first send left of the call

**Context.** D413 decides that the replay shares the deadline and the retries of the call. Java, Kotlin, C#, Swift and PHP sent it as a second transport call with a new timeout and a new retry count ([#822](https://github.com/mridang/kaminoid/issues/822)).

**Decision.** The time is counted from the first send of the call, and the time in which a new token is obtained counts too. C#, Swift and Dart start counting a little earlier, before the credentials of the first send are obtained. The replay gets the milliseconds and the retries that are left. When no time is left the replay is not sent, and the call fails with `NetworkTimeoutException`. A transport that the caller wrote and that does not tell its own settings gets the per-call settings only.

**Consequences.** The Java `ApiClient` interface has two more default methods, `timeoutMillis()` and `maxRetries()`, next to `clock()` and `idempotencyHeader()`, because Java has no visibility between package and public; Kotlin, C#, Swift and PHP read them internally. Tests: `langjava860`, `langkotlin860`, `langcsharp860`, `langswift860`, `langgo860`, `langdart860`, `langrust860` and `langelixir860`, next to `langnode189`, `langpython241`, `langphp861` and `langruby112`.

## D1062: Go has no enum type for a parameter

**Context.** D413 decides that an inline enum on an operation parameter keeps the plain wire type. Node lost its unused constant with an earlier change; Go still declared a type ([#825](https://github.com/mridang/kaminoid/issues/825)).

**Decision.** The Go Options field is a pointer to the wire type (`Status *string`), and no type or constant is generated for the parameter. This replaces F876.

**Consequences.** Test: `GenerateGoClientTest`.

## D1063: A binary result keeps the bytes of a JSON body

**Context.** D404 decides that a binary result is never JSON-parsed. Two paths produce bytes: a stream, for `format: binary`, and a byte value, for `format: byte`, whose JSON form is a base64 string. For a byte value Rust read `[1,2,3]` as three bytes, Kotlin and Elixir failed on a number or a boolean, and Dart gave no data for `null` ([#853](https://github.com/mridang/kaminoid/issues/853)).

**Decision.** A stream hands over the bytes of every body as they arrived. A byte value decodes a JSON string as base64; an array, an object, a number, a boolean or `null` is handed over as the bytes that arrived.

**Consequences.** Test: `serialization860` in all twelve languages.

## D1064: The options of the published package are registered and read in one place

**Context.** D413 decides that the package metadata options are registered once and read once. Eleven generators registered them with a text of their own, PHP registered none, and the values were split, trimmed and defaulted differently ([#864](https://github.com/mridang/kaminoid/issues/864)).

**Decision.** `PackageOptions` registers `repositoryUrl`, `homepageUrl`, `authors`, `documentationUrl`, `issueTrackerUrl`, `licenseId`, `licenseUrl`, `skipFormatter` and `generationThreads` for all twelve, and reads them before a language does.

- A blank value counts as absent, and a URL is trimmed.
- `homepageUrl` falls back to `repositoryUrl` in every SDK.
- `authors` is split on a comma only, so a semicolon is part of a name. PHP still writes `Name <email>` as a name and an email, because `composer.json` has a member for each.
- `license`, the name Node accepted, is read as `licenseId` in every SDK when `licenseId` is not given.
- `npmName` of Node and `projectName` of Python are registered as options of those two languages.
- `apiPackage`, `modelPackage` and the default package names stay per language, because each is a name in the package system of its language. The default package name is fixed and does not follow `info.title`, so a new title never renames a published package.

**Consequences.** Every language page has the same table of the options that every SDK takes. Test: `PackageOptionsTest`, which also fails when a page does not list an option its generator registers.

## D1065: The documentation of an operation uses one set of sentences

**Context.** D413 decides that the sentences of the operation documentation are written once in the shared Java code. The server argument was described in five SDKs, the options argument had about ten wordings, and the `WithHttpInfo` variant kept the link to the external documentation in Java only ([#827](https://github.com/mridang/kaminoid/issues/827), [#828](https://github.com/mridang/kaminoid/issues/828)).

**Decision.** `OperationProse` holds the sentences, and every template prints them.

- The server argument: `The server to send the request to, or null for the default.`, with the word of the language for an absent value.
- The options argument: `The query, header, form and cookie parameters, and the per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision.`, without the first half when the operation has no such parameter. Go and Node pass the parameters and the per-call settings as two arguments, so each gets its half. On a Go operation with no such parameter the first says `The operation has no query, header, form or cookie parameters, so pass nil.`
- The `WithHttpInfo` variant: the summary of the operation followed by `, with its status code, headers and body.`, and the link to the external documentation of the operation.
- The description of a parameter ends with `(required)` or `(optional)`, and with `(deprecated)` when it is.
- A member of the operations interface has one line, `The <operation> operation.`, and `with its status code, headers and body` for the variant. Java and PHP keep the full comment there, because their tools show the comment of the interface on the class that implements it.

**Consequences.** Tests: `OperationProseTest`, and the operation view tests of each language.

## D1066: The documentation of parameters and properties says the same thing in the same place

**Context.** D413 decides that these texts are written once. The description of a parameter example was printed in four SDKs, the example of an optional parameter was on the method, on the Options type or on both, and the read-only and write-only notes had twelve wordings ([#831](https://github.com/mridang/kaminoid/issues/831)).

**Decision.**

- The example of a path parameter or of the body is on the method. The example of a parameter that travels in the Options type is on its member there, and nowhere else.
- An example on one line reads `<summary> (<description>): <value>`; an SDK that writes a block for each example puts the description on a line of its own.
- `ModelProse` holds the notes: `Read-only: set by the server, and still sent and received like any other property.` and `Write-only: never returned by the server, and still sent and received like any other property.` Python writes the note into the `description` of the field, next to the `readOnly` and `writeOnly` keys of its JSON schema.
- The comment of a model is its description. Go puts the name of the type in front, because a Go doc comment starts with the name it documents.

**Consequences.** Tests: `ModelProseTest`, and the view tests of each language.

## D1067: A binary success body beside a JSON one is a member of the union

**Context.** D413 decides that an operation with several success bodies returns their union. When one status answered with bytes and another with JSON, the method returned a stream, and a JSON answer was handed over as bytes ([#835](https://github.com/mridang/kaminoid/issues/835)).

**Decision.** Such an operation returns the union in every SDK. The binary body is a `format: byte` member, so it is read in full and the caller gets the bytes; the status decides which member the body is. The transport carries a binary body as base64 text, and the decoder takes that text as the JSON string of the member. An operation whose success statuses are all binary keeps its stream, and so does one status that offers both media types, because there the body is what the caller negotiated. It also keeps the stream when no union holds the bytes, as when the other status declares no schema. A success status the document does not name decodes as the first member that accepts the body.

**Consequences.** An empty file is an empty body, which the operation reports as it does for any other result, where a stream was empty. The binary status must answer with a content type that is not text or JSON; bytes that arrive under a text content type are decoded as that text says and refused. Tests: `MultipleSuccessResponsesRuleTest`, `DecidedStreamTest`, and `serialization861` in every SDK.
## D1030: The OpenTelemetry adapters and recipes write the trace headers with one propagator, which a caller can hand over

**Context.** [#779](https://github.com/mridang/kaminoid/issues/779): D141 is silent on the propagator. Python and Rust wrote a W3C `traceparent` whatever propagator the application had configured, and Rust, C# and the Ruby and Elixir recipes had no way to hand one over.

**Decision.** D141 is amended. Every adapter and recipe writes the trace headers with the propagator it was given, or with the one the application configured globally when it was given none, and never with a second one. The option is spelled in the idiom of the language: the propagators of the `OpenTelemetry` instance in Java and Kotlin, `OpenTelemetryCallHook(meterFactory, propagator)` with a `DistributedContextPropagator` in C#, the `propagator` argument or option in PHP, Python, Node and Dart, Swift, Ruby and Elixir, `WithPropagator` in Go and `with_propagator` in Rust. Rust still writes the W3C headers itself when no propagator is given or installed, because the global default of its API is a no-op.

**Consequences.** The constructors of C# and Rust and the recipes of Ruby and Elixir gain an optional argument; nothing changes for a caller that does not use it. Test: `telemetry040` in all twelve.

## D1031: How each SDK hides the factories of Paginator

**Context.** D407 decides that the factories are hidden and that the cursor factories fold into one `ofCursor` with a `hasMore` argument. It does not say what happens to the factories of the other list styles, nor how a language whose generated groups live in another package than `Paginator` hides them.

**Decision.** "One set" means one factory for each way a list advances, with the same name and the same role in every SDK: `ofCursor` (a token or an id, with the optional `hasMore`), `ofOffset`, `ofPage`, `ofLink` and `ofNextUrl`. Rust keeps one `of_cursor` for the first three, because its closure is given the cursor that was sent and the number of items. None of them is public:

- Kotlin and C# `internal`, Swift the default access, Go unexported names, Elixir `@doc false`, as before.
- PHP and Node `@internal`, Ruby `@api private`, Python a leading underscore (`Paginator._of_cursor`).
- Rust `pub(crate)`, with the helper traits of the generated pages, so the crate exports nothing of them.
- Dart a separate class `PaginatorFactory` in `lib/src`, which the barrel hides, because a static member cannot be hidden on its own.
- Java a package-private class `PaginatorFactory` in the package of the API groups. Java has no access level that spans two packages, so `Paginator` is an interface with `iterator()`, `stream()` and `pages()`, and the factory holds its implementation.

**Consequences.** This breaks a caller that paged a hand-written endpoint with a factory. In Java `Paginator` changes from a final class to an interface, which is source compatible for a caller that reads it. A Rust test double of a group gets a `Paginator` from a real group over its own transport. The API surface snapshots record the change.

## D1032: Node and Dart hide the stream counters too

**Context.** D408 names Ruby, Rust and Elixir. Node (`bytesDelivered`, `linesRead`, `eventsDelivered`, `closed`) and Dart (the same counters and `isClosed`) had gained public accessors as well, and so had the JSON Lines and SSE streams of Elixir.

**Decision.** D408 holds for all of them: no `ByteStream`, `JsonLinesStream` or `SseStream` exposes a counter or a closed flag. The counters stay in the text form. The last event id of an `SseStream` stays public, because a caller needs it to resume a stream.

**Consequences.** The accessors are gone from the five SDKs, and the tests that read them read the text form instead.

## D1033: The name and the place of the version constant

**Context.** D409 asks for one public version constant in every SDK and leaves its place open.

**Decision.** It is `VERSION` on the client class in Java, Kotlin and PHP, `SdkVersion` on the client class in C# (a `Version` constant would clash with the property of an API group of that name), the static `version` of the client class in Swift, `VERSION` in the module of Ruby, Node and Rust, `sdkVersion` in Dart, `Version` in the package of Go, `__version__` in Python and `version/0` of the main module in Elixir. The default `User-Agent` and the telemetry scope read it, so the version is written once in the code of an SDK, next to its manifest.

**Consequences.** Nothing changes on the wire. Test: `options940` in all twelve.

## D1034: What the shared Makefile targets run

**Context.** D410 gives the set of target names and leaves the commands open where a language had no such target.

**Decision.** `install` resolves the dependencies in Java, Kotlin, C#, Rust and Swift (`mvn dependency:go-offline`, `gradle dependencies`, `dotnet restore`, `cargo fetch`, `swift package resolve`). `analyze` runs `detekt` in Kotlin, `mypy` in Python, `steep` in Ruby, `clippy` in Rust, the build with strict concurrency in Swift and `dialyzer` in Elixir. The names `typecheck` (Python, Ruby), `analyse` (Swift) and `credo` and `dialyzer` (Elixir) stay as aliases or targets of their own until the next major version.

**Consequences.** A job that works across the SDKs calls one name for one task. Test: `metadata040` in all twelve.
## D950: `request` sends the credential to the origin of the base URL only

**Context.** `client.request` (D405) takes an absolute URL and applied the authenticator of the client to it, so a URL taken from a response could carry the token to another host. A test in each language showed it. Redirects and next-page links already had an origin rule; this was the one path without it ([#935](https://github.com/mridang/kaminoid/issues/935)). Kiota keeps a list of hosts that may receive the credential.

**Decision.** A call to `request` with an absolute URL applies the authenticator (its headers, query parameters and cookies, and the renewal after a 401) only when the origin of the URL, which is its scheme, host and port, is that of the base URL of the client or one the call allows. To any other origin the request is sent without a credential; it is not refused. The per-call options gain `credentialOrigins`, a list of origins such as `https://files.example.com` (`WithCredentialOrigins` in Go). An origin that is not a URL allows nothing. The comparison is the one the redirects use. A URL whose authority holds user information or a backslash matches no origin, because two URL parsers can read a different host from it.

**Consequences.** This replaces the sentence of D405 that the client-level authenticator is always used. A header the caller passes to the call, and the default headers of the client, are sent as before: the caller chose them. A documented operation is not affected, because its server comes from the specification or from the caller. Tests: `options950` and `options951`.

## D951: Extra parameters on the token request

**Context.** Some authorization servers refuse a token request without a parameter of their own, such as `audience` at Auth0, so a caller had to write an authenticator by hand ([#938](https://github.com/mridang/kaminoid/issues/938)).

**Decision.** Every authenticator that asks a token endpoint for a token (client credentials, password, authorization code, device authorization and OpenID Connect) and the token manager have `setTokenParams`, a map of names and values that is added to every token request: the grant, the code exchange, the device poll and the refresh. It adds fields and never replaces one: a field the grant itself sends keeps its value. The body keeps the order of D10, so an extra parameter stands after the known ones, sorted by name.

**Consequences.** It is a method and not a constructor argument, so no constructor changes and the generated authenticator of a security scheme has it too. The device authorization request, the authorization URL and the revocation request do not carry the parameters. They are not part of the printed form of the authenticator, because a value may be a secret. Tests: `authoauthtwotokenmgr950`, `authoauthtwoclientcred950` and `authoauthtwopassword950`.

## D952: A token can be saved and used again in a later process

**Context.** Tokens lived in memory only, so a command-line tool or a serverless function lost its token at the end of the process, and with the authorization code flow the user had to give consent again ([#937](https://github.com/mridang/kaminoid/issues/937)). APIMatic and Fern have a callback and a stored token.

**Options.** (a) A store interface with a read and a write. (b) A listener for new tokens and a method that restores one.

**Decision.** Option (b), because a store interface makes the SDK choose when to read and what a failed read means.

- `OAuth2Token` holds the access token and the refresh token (each a `SecretString`), `expiresAt` and `scopes`. `expiresAt` is the moment the SDK asks for a new token, which is the expiry of the server minus the safety margin, so a token that is saved and restored loses the margin only once. It is absent when the server gave no lifetime. `scopes` is the scope set of an operation (D279) and is empty for the scopes the authenticator was configured with.
- `setTokenListener` sets one function that receives every token the SDK obtains, by a grant, an exchange, a poll or a refresh. It is not told of a cached or a restored token. It runs after the token is kept and before the call goes on, one token at a time. An error it raises reaches the caller unchanged; the token is kept, so the next call uses it, and the original grant is not run as a fallback. It must not call the authenticator. When several calls wait for one token request, only the call that started it gets the error, and the others use the token. An error on the renewal after a 401 reaches the caller too, and is not reported as the 401.
- `restoreToken` replaces the session with a saved token, as if the authenticator had obtained it. The interactive flows then need no code exchange or approval. An empty access token makes the next call refresh. A token with scopes goes to that scope set. A token request in flight never replaces a restored token: a language with a lock waits for the request, and in the others the answer serves the call that asked for it and is then dropped without telling the listener.
- Each of the five authenticators and the token manager have the three.

**Consequences.** The SDK never writes a token anywhere: where and how it is kept, encryption included, is the caller's choice. The JSON form of a `SecretString` is redacted, so a caller reads the values with `expose`. The OpenID Connect authenticator owns its token manager from the start, so a token can be restored before the first discovery. Tests: `authoauthtwotokenmgr951`, `authoauthtwotokenmgr952`, `authoauthtwotokenmgr953`, `authoauthtwotokenmgr955`, `authoauthtwotokenmgr956`, `authintegration950`, `authoauthtwoauthcode950`, `authoauthtwodevice950` and `authoidc950`.

## D953: Token revocation, and what waits

**Context.** A sign-out should end the token at the server ([#953](https://github.com/mridang/kaminoid/issues/953)).

**Decision.** The five authenticators have `revokeToken(revocationUrl)`. It sends one form POST per held session (RFC 7009): the refresh token when there is one, because the server then ends its access tokens too, else the access token, with `token_type_hint` and the client authentication of the grant. The tokens of every scope set are revoked as well. Nothing is sent when no token is held. After a success the session is forgotten, so the interactive flows need a new exchange or approval and the other flows fetch a new token. A call that waited for the revocation does not refresh with the revoked token: it fails with the text of D403. A refusal is the OAuth 2 server error and the token is kept, so the call can be repeated. OpenAPI has no field for the revocation URL, so the caller passes it.

**Consequences.** DPoP (RFC 9449) needs a key, a signature per request and a signing API or library in each of the twelve languages, and a refresh through a plain JSON endpoint has no description in OpenAPI to generate from. Neither is cheap and no user has asked, so both stay open in the issue. Tests: `authoauthtwotokenmgr954`, `authoauthtwotokenmgr955`, `authoauthtwotokenmgr957` and the tests of each authenticator.
## D980: An allow-list of origins for external references

**Context.** swagger-parser fetches whatever URL a `$ref` names, so a document from someone else makes a run connect to any host it likes, one inside the user's network included ([#958](https://github.com/mridang/kaminoid/issues/958)). Kiota has `AllowedExternalOriginsStreamLoader`.

**Options considered.** (1) The `safelyResolveURL` option and the allow-list of swagger-parser. The configurator of OpenAPI Generator builds the parse options itself and has no setting for them, a private address that is allowed by name is needed for internal schemas, and a redirect between two hosts of one scheme is followed by the JDK without a check. (2) A generator option in the configuration file. It is read after the document was parsed, which is too late. (3) An option of the command line, checked before the parser runs.

**Decision.** Option 3, `--allowed-ref-origins`.

- An entry is exactly a scheme (`http` or `https`), a host and an optional port. There is no wildcard and no path, because an origin is what decides who answers.
- The origin of the input is always allowed. A document from a URL cannot name a file.
- `ReferenceOrigins` follows the references as the parser does: the aliases of YAML, `$self` in 3.2, `$id` in 3.1, the mapping of a discriminator, and each redirect. It reads a reference wherever it is written, because another reference can point there.
- The check fails closed. What it cannot read, and a reference that is not a URI, ends the run. It also runs with `--skip-validate-spec`.
- Without the option nothing changes.

**Consequences.** This is a setting of the generator, so it is the same for the twelve SDKs and no generated file changes; `ReferenceOriginsTest` runs all twelve generators against a refused origin. The allowed documents are fetched twice, once by the check and once by the parser, so an allowed host that answers differently the second time is not caught: naming a host is trusting it. The stock command line does not know the option and refuses it, so it is never ignored in silence.

## D981: Kotlin supports Android 8.0 and ships its shrinker rules

**Context.** No page said whether an SDK runs on Android, and no shrunk build had been tested ([#948](https://github.com/mridang/kaminoid/issues/948)). Kiota and Stainless support Android and ship keep rules in the jar. A test with R8 found four faults in the Kotlin SDK. A UUID in a multipart or form field was recognised by the name of its class, so a shrunk build sent it in quotes. Eleven calls used the `URLEncoder` and `URLDecoder` methods that take a `Charset`, which Android has from API level 33 only. A shrunk build stopped at the missing classes of OpenTelemetry. With that silenced, the app ran and lost the additional properties of every model without an error, because the serializer reads them by reflection.

**Options considered.** (1) An `androidTarget()` in the multiplatform build. It needs the Android SDK and the Android Gradle plugin in every build of the generated project, and it would hold the same classes, since Ktor's CIO engine and `java.time` are the same on both. (2) The jar of the `jvm()` target, tested against Android and with rules in `META-INF/proguard`.

**Decision.** Option 2. The lowest version is Android 8.0 (API level 26), the first with `java.time` and `java.util.Base64`; desugaring can add them to older versions and is not tested. `src/jvmMain/resources/META-INF/proguard/<invokerPackage>.pro` keeps the members `ObjectSerializer` reads by name in the model package, the `Signature` attribute, and the optional `br` and `zstd` decoders when an app has them, so unused models are still removed. The names of the other classes are shortened like any class of the app, so a `toString` or an error message can show a short class name. A new reflective read needs a rule there and a line in the probe app.

**Consequences.** Kotlin only. Java sends with `java.net.http`, which Android does not have, so the Java page points to Kotlin. The other languages have no Android app of their own to be shrunk into; Dart runs there through Flutter, whose compiler shrinks Dart code without such rules. `KotlinAndroidSpec` runs R8 over a small app and compares its output before and after, builds DEX code for API level 26 and checks the JDK calls of the SDK's own jar, not those of Ktor, with Animal Sniffer. `langkotlin062` checks that the rules are in the artifact. Nothing runs on a device or an emulator.

## D982: Python can send on the event loop with httpx

**Context.** The Python operations are `async def` over a blocking urllib3 pool, through `asyncio.to_thread`. The default thread pool holds `min(32, cores + 4)` threads, so more calls than that wait for each other ([#946](https://github.com/mridang/kaminoid/issues/946)). Fern runs its async client on httpx. D299 allows a transport per target with the same capabilities and the same refusals.

**Options considered.** (1) Move the SDK to httpx. Every user would get four more dependencies, and `pool_manager` would lose its meaning, which is a break. (2) A second, separate transport written for httpx. The rules of a call (header order, redirect guards, decoding, error texts) are some 900 lines, and two copies drift. (3) One set of rules and two ways to do the I/O. (4) Let the user pass a larger executor. It still costs a thread per call.

**Decision.** Option 3, behind `TransportOptions.async_transport`, which is off by default.

- The header phase of `DefaultApiClient` is a generator that yields what it needs from a transport: send this request, drain that redirect. urllib3 performs the steps on the calling thread and `HttpxApiClient` performs them on the event loop. The tail of a call, from the raw body to the decoded response, is one method for both.
- `HttpxApiClient` uses `httpx.AsyncHTTPTransport` and not `httpx.AsyncClient`, whose cookies, redirects, default headers and environment proxies the SDK would have to switch off. urllib3 parses the URL and builds the TLS settings for both.
- httpx is an extra, `[httpx]`, and one internal module imports it. A missing httpx and a `pool_manager` beside the option are refused when the client is built.
- A connection cannot move between event loops, so each loop has its own pool.
- The authenticators stay synchronous. They run on a worker thread and send with urllib3, as before.

**Consequences.** Python only. Node, Dart, C#, Kotlin, Rust and Swift already wait without a thread per call; Go and Elixir have cheap processes of their own; Java, Ruby and PHP block by design (D111). The public API gains one option. `test_httpx_api_client.py` sends the same calls through both transports and compares the bytes. When the rules of a call change, they change in `DefaultApiClient` once; a new kind of I/O needs a step that both transports perform.

## D1120: An error shows the words of the API, with a default when there are none

**Context.** D336 gave every API error one fixed text, such as `API returned status code 404`. The words the server sent are in the full error text but not in the message, so a caller who logs only the message sees nothing of what the server said ([#942](https://github.com/mridang/kaminoid/issues/942)). Kiota and APIMatic take the message from the error body.

**Options considered.** (1) Keep one fixed text for every error. (2) Take the message from the API when the error body has one, and the fixed text when it has none, for every kind of error the upstream API returns.

**Decision.** Option 2. The message of an error that the upstream API sent is the message the API sent, read from the field the document marks or from the description of the error response. When there is none, the message is the default text of D336. The rule is the same for every error status and in all twelve SDKs.

**Consequences.** This replaces D336 for errors that carry a message. The shared generator class `ErrorMessages` holds the order and the limit, and every SDK applies them at the one place that maps a status to an error, so an operation, a stream, the OpenID Connect discovery and the token endpoint follow the same rule. The message is the first of these that has text:

1. The property the error schema marks with `x-ms-primary-error-message: true` (the extension of Kiota), its own or one of an `allOf` part. A property with `format: password` is never read.
2. The members `message`, `error_description`, `error`, `detail` and `title` of a JSON object, in this order. A member that holds an object gives the `message` of that object, as in `{"error": {"message": "..."}}`; a member of another type is passed over.
3. A body that is a JSON string.
4. A body that is one line of plain, printable text of at most 512 bytes. Markup, broken JSON and binary data are not used.
5. The description of the response the operation declares for the status: the exact status, then `4XX` or `5XX`, then `default`.
6. The default text of D336, `API returned status code 404`.

The words of the server come before the description of the document, because every declared response has a description and the words of the server say what went wrong in this call. In a message from the document or from a JSON body, a run of white space or control characters is one space, and a text over 512 bytes of UTF-8 is cut between two characters and ends in `...`. The full error text still has the status, the request, the headers and the body.

The message of the OAuth2 token error follows the same rule, so it no longer starts with `Token request failed with status 400:` and no longer holds the whole body: the status, the error code and the raw body are fields of the error. An error the SDK raises itself, such as a refused redirect or a body it cannot decode, keeps its own text.

## D1121: Unknown response fields stay out of the models

**Context.** A field the server sends that is newer than the SDK is skipped on decode unless the schema allows extra properties. Stainless keeps such fields on the model ([#944](https://github.com/mridang/kaminoid/issues/944)).

**Options considered.** (1) Keep unknown keys on every model. It costs memory, touches equality (D144) and the round-trip tests (D220), and cuts against D200, which makes an unknown enum value fail the decode. (2) Read them only through the raw body of the `WithHttpInfo` variant.

**Decision.** Option 2. The models hold the fields the document declares and nothing else.

**Consequences.** No change to the generated SDKs. A caller who needs a field the SDK does not know reads it from the raw body.

## D1122: The generated C# types stay public

**Context.** Kiota has an option that makes the generated types `internal`, so a library can hold the client without showing it ([#951](https://github.com/mridang/kaminoid/issues/951)).

**Options considered.** (1) Add a C# option for the access modifier of the types. (2) Keep the types public, and have a library that wants to hide the client reference the compiled package, not copy the generated source into its own project.

**Decision.** Option 2. D226 keeps one shape for every SDK and declines generation switches, and the option would serve only the workaround of copying the generated source files into another project. The client is built as a package of its own, and a package that another project references does not expose its types to the users of that project.

**Consequences.** No change to the generated SDKs.

## D1123: A logging call hook writes one record for each call

**Context.** The SDKs logged nothing, and a caller who wanted to see the requests wrote a call hook or wrapped the transport ([#960](https://github.com/mridang/kaminoid/issues/960)). Fern, APIMatic and Stainless ship request logging. They write two or more records for one call, with the URL and the headers, and mask the values whose names are on a list, and Fern also logs a failed call as an error that the caller receives as well.

**Options considered.** (1) Keep "the SDK logs nothing". (2) Add a logger and a level to the client, as those tools do. (3) Ship one more call hook that logs, which the caller adds.

**Decision.** Option 3. It replaces the policy that the SDK logs nothing. `LoggingCallHook` (`createLoggingCallHook` in Node) implements the call hook of D141 and D451, and nothing is logged by a client without it: the default API client, the authenticators and the operations hold no logging code. It writes to the logger that is standard in the language, as an optional dependency where the package manager has one: SLF4J 2 in Java and Kotlin, `ILogger` in C#, a PSR-3 logger in PHP, `logging` in Python, `Logger` in Ruby and Elixir, `package:logging` in Dart, `log/slog` in Go, the `log` crate behind the feature `log` in Rust and swift-log in Swift. `os.Logger` was not an option there, because it does not exist on Linux and the SDK supports it. JavaScript has no standard logger, so Node takes an object with the methods `debug`, `info`, `warn` and `error`, which `console` has, and writes nothing without one. NuGet, Pub and a SwiftPM manifest of tools version 6.0 have no optional dependency, so C#, Dart and Swift depend on the package that holds the logger interface.

A call writes one record when it ends, at debug level, with key and value pairs: `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` in seconds, `http.request.attempts` (one more than the retries, as in D451, so the replay after a `401` is not counted), `http.request.body.size`, `http.response.body.size`, `http.response.content_type` without its parameters, `error.type`, `http.response.request_id` and `trace_id`. A field with no value is left out. Each retry writes one record at warn level with the first four fields, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt`, `retry.delay` in seconds, the status and the trace id. At trace level a third record holds the names of the headers; PHP, Ruby, Node and Elixir have no level below debug and write none. The names are written once, in `CallLogFields`, and a field that the span of D141 also has carries its name and its value, so `error.type` is the status of an error response or one of the words of D141, not the class name, which differs between the languages.

The record is an allow-list, so nothing is masked: no level holds a query string, a body, the URL that was sent, a credential, the text of an error or a header value other than the media type, the `Content-Length` and the `x-request-id` of the response. A failure is a debug record too, and never an error record, because the caller receives the error.

`CallOutcome` gets one more field, the size of the encoded request body before compression, absent for a body that is streamed, which a multipart body is. The size of the response is its `Content-Length`, absent when the server sends none.

The SDK has no dependency on the OpenTelemetry logs API. `trace_id` is read from the `traceparent` that the call sends, so the logging hook goes after the OpenTelemetry hook in a chain. An application that wants the records in OpenTelemetry connects its logger to it, and the records then carry the active trace.

The hook is not told of a redirect or of a token, which were considered with it. A redirect is followed inside the transport. In Java and C# a notification needs new overloads of the public transport interface, and in Python, Go, Rust, Dart and Elixir the retries are made above the transport, so there is no path from it to the observer. A token is fetched before the hook starts, because the hook sees the final headers (D141), so there is no observer to tell. Both would exist in some languages only.

**Consequences.** Nothing changes for a client without the hook. Tests: `logging001` to `logging003` in all twelve.

## D1124: A challenge callback, and the primitives for step-up and CIBA

**Context.** An API that refuses a call can say in `WWW-Authenticate` what would make it succeed: `insufficient_user_authentication` asks for a stronger or a more recent sign-in (RFC 9470) and `insufficient_scope` for more scopes (RFC 6750). A caller had to parse the header, get a token, put it into the client and send the call again by hand ([#992](https://github.com/mridang/kaminoid/issues/992)).

**Options considered.** (1) Ship a step-up flow and an authenticator for Client-Initiated Backchannel Authentication (CIBA). (2) Ship a callback and the few primitives that both need, and document both as recipes.

**Decision.** Option 2. Neither step-up nor CIBA is part of the OpenAPI specification, so no SDK has either built in and none will. Each README has a section with a complete recipe for both, and the test suite of every SDK runs that very code against a local server.

- **The challenge.** `AuthenticationChallenge` holds the scheme, `realm`, `error`, `error_description`, `scope`, `acr_values`, `max_age` in seconds, every parameter by its lower-case name, and the whole header. Its `parse` reads all the challenges of a header, several header lines joined by a comma. It never fails: a malformed header gives what could be read of it, and a `max_age` that is not one to nine digits is absent. The reference parser is `AuthenticationChallenge` in the shared generator, and the expected results of the cases that every SDK tests are computed from it. HTTP Digest reads its challenge with the same parser. The string form names only the scheme and the error, because the header is a sensitive one (D288).
- **The callback.** `setChallengeCallback` is on every built-in authenticator, next to `setTokenListener` (D952), and on each one generated for a security scheme. A client without a callback behaves as before. The callback is asked for a 401 or a 403 with a challenge. It is given the first challenge that names an `error`, else the first one, the `CallInfo` of the call that a call hook also sees (D141), and a client for the authorization server. It never sees the credentials of the call or the response body. It returns an authenticator or nothing. The headers of a returned authenticator replace those of the refused one, the call is sent once more, and later calls use it too. The replay takes only the headers, because a challenge is answered in a header (RFC 9110 section 11.6.2); a query parameter or a cookie of the new credentials goes on the later calls. They replace a default header of the same name, but a header that the call itself or the call hook set stays. When the callback returns the authenticator itself, its own credentials are good again and are read anew, with the scopes of the operation. When the new credentials cannot be read, the call goes on as with nothing. With nothing the caller gets the error of the API, or, for an OAuth 2 token and for Digest, the renewal that a 401 has always had. An error of the callback ends the call and reaches the caller unchanged.
- **Once only.** A call is sent again once at most, whether the callback, a renewed token or a Digest answer is the reason. A body that can be sent only once is not sent again, and the callback is then not asked. A call that carries its own `Authorization` header is left alone, like in the renewal. One run of the callback goes on at a time. PHP has no event loop to wait on, so a call of another fiber that is refused during a run gets the error of the API there instead of waiting. A call that was sent before a run ended and meets the same challenge (the same scheme, realm, error, scope, `acr_values` and `max_age`) takes the outcome of that run, an error included, and does not start another. A cancelled run is no outcome, and a run whose callback is replaced meanwhile gives nothing. The replay runs with the retries that are left and in the time that is left (D1061), and the time of the callback is not counted, because a person may have to answer.
- **Going back.** When a later 401 refuses credentials that the callback gave and the callback gives nothing, they are dropped and the next call sends the credentials of the authenticator itself. Setting a callback again does the same.
- **The primitives.** Credentials that change at run time were there (a token provider, `restoreToken`) and the callback adds to them. The clock of the client was there, on `CallInfo`, and so were the response headers of an error. In PHP the clock is a PSR-20 one, which cannot wait, so `CallInfo` there also carries the `Sleeper` of the transport options. One primitive was missing in every SDK: a way to post to the authorization server over the transport of the client. `AuthServerClient.postForm(url, fields)` posts a form to an absolute URL with the proxy, TLS and timeout settings of the client, and returns the JSON object of the answer. It is the request the token manager itself makes, which now shares it: it is sent once, follows no redirect and carries no default header, because it holds client credentials (D1002). A status that is not 2xx is the OAuth 2 server error with its `error` code, and a 2xx answer that is not a JSON object is the OAuth 2 token error.

**Consequences.** Every authenticator gains one public method and every SDK three public types. An authenticator the caller wrote answers challenges when it extends the base authenticator of its language. In Node it extends a class that the package exports, such as `BearerAuthenticator`, and in Rust, which has no base type, it wraps a built-in one. A callback must not use the client it answers for, because the call would wait for itself. The callback is also asked for the challenge of another host that the API redirected the call to, like the renewal of a token after a 401 today; new credentials never reach that host. The SDK never retries `postForm`, so a recipe that wants to go on after a failed poll catches the error. Tests: `challenge001` to `challenge026`.

## D1140: The metadata of an operation reaches the call hook, the documentation and the annotations

**Context.** [#1039](https://github.com/mridang/kaminoid/issues/1039): the call information held the operation id, the method and the path template, so a caller could not refuse a call to an operation with a tag such as `unsafe`, or log which tag a call belongs to.

**Decision.** Every SDK knows, for each operation: `operationId`, `method`, `urlTemplate`, `tags` (in document order), `summary` (empty when there is none), `deprecated`, `security` and `extensions`. `security` is the operation's security, or the document's when it declares none: one entry per alternative, each a list of `scheme` and `scopes`, and an empty alternative stays. `extensions` holds every `x-` extension of the operation, each value as compact JSON text, so that the values are the same in every language and an annotation can carry them. The shared generator reads them once (`OperationMetadata`), and each generated operation holds them in one constant. Three places read it:

- The call information of the call hook gets `tags`, `summary`, `deprecated`, `security` and `extensions` beside what it held. Hooks written before keep working, as with the retry notification (D451). A request that no operation describes has none of them.
- The documentation comment of every operation method has one block, in this order: tags, deprecated, security, extensions, each only when the operation has it. An extension that `exposedExtensions` (D170) already shows is not repeated.
- Java and Kotlin annotations, C# and PHP attributes, a Python decorator, a Node.js decorator or static property and an Elixir module attribute carry the same values on every operation. Go, Rust, Swift, Dart and Ruby cannot carry an annotation on a method, so they have the call information and the documentation only.

The logging call hook (D1123) writes `operation.tags`, the tags joined with commas, and leaves it out when there are none. The OpenTelemetry hook adds nothing: the HTTP semantic conventions have no key for the tags of an operation, and a made-up key is not added. A hook already refuses a call by throwing, or returning an error, when it starts (D141), so no new mechanism is added, and each README shows the recipe.

**Consequences.** There is no list of all operations; that is [#1038](https://github.com/mridang/kaminoid/issues/1038). Generated API files are longer by one constant and, where the language has them, one annotation per method.

## Decision numbers in use

D293, D309, D314 to D319, D321 to D324, D326 to D329, D332, D333, D342 to D344 and D348 onward are free on this branch except D405, D370 to D379, which are the decisions of the second review stack, D390 to D396, which are the decisions of the third, and D400 to D404, which are the decisions of the core completion, D430 to D432, which are the designs of the third competitor-gap session, D412 and D413, which are those of the final review, D450 to D452, which are the final gaps (idempotency key, retry notification, decode path), D460, which is the three-state decision, and D470 to D472, which are the Native AOT decisions of C#, D480, which is the Sorbet definitions of Ruby, and D490, which is the flags in lists of the templates (D491 to D499 are held for that work), D1060 to D1089, which are held for the third review of the older issues, D970 to D972, which are the reference page, the deprecation text and the pre-release note (D973 to D979 are held for the same work), and D1030 to D1034, which are those of the second review of the older issues (D1035 to D1059 are held for it), and D980 to D982, which are the platform gaps (D983 to D989 are held for that work), and D950 to D953, which are the credential and token decisions, and D1000 to D1002, which are the review findings of #690 to #764 (D1003 to D1029 are held for that work), and D960 to D966, which are the request controls of the competitor research (D967 to D969 are held for that work), and D1100 to D1103, which are the retry, default query and union decisions of the competitor gaps (D1104 to D1119 are held for that work), and D1120 to D1122, which are the decisions on the error text, the unknown fields and the C# visibility of the competitor research, and D1123, which is the logging call hook, and D1124, which is the challenge callback (D1125 to D1139 are held for the open pull requests), and D1140, which is the operation metadata (D1141 to D1149 are held for it), and D1090, which is the new name of the project (the language completions use D500, D600, D700 and D800 onward). D330 is a row of the shared generator rules only. D288 and a second D285 (the text that is D291 here) are in #487, D289 to D292 are in the base, and D297 and D298 are built for #268.
