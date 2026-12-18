# Comparison with swift-openapi-generator

This page compares this project, through its generated Swift SDK (`BetterSwiftCodegen`, the `swift-plus` generator), with [swift-openapi-generator](https://github.com/apple/swift-openapi-generator), Apple's generator for Swift clients and servers. Issue [#153](https://github.com/mridang/openapi-generator-plus/issues/153) asked for this page. Claims about swift-openapi-generator were checked against its repository (a shallow clone at commit a800057676919e8ec551922d92dcbb4d386df4c5, dated 2025-11-25) and its documentation. Claims about our side cite files in this repository. A claim that was not checked is marked "not verified".

## How this was verified

The upstream repository was cloned with `git clone --depth 1` into a directory outside this repository. Its README, the article `Sources/swift-openapi-generator/Documentation.docc/Articles/Supported-OpenAPI-features.md`, `Configuring-the-generator.md`, `Project-scope-and-goals.md`, the FAQ and the example list under `Examples/` were read. The generator source was searched for security handling (`Sources/_OpenAPIGeneratorCore`), undocumented responses (`Translator/ClientTranslator/translateClientMethod.swift`), OpenAPI version handling (`Parser/YamsParser.swift`) and feature flags (`FeatureFlags.swift`).

The generator was not run on our petstore fixture. An attempt to build it in a `swift:6.2.4` container stalled while fetching its package dependencies, so no generated output exists to compare. Every row about what swift-openapi-generator emits, and every row about the behaviour of the code it emits, is therefore marked "not verified (generator not run)". The run is the first thing to add when the comparison is repeated.

## Scope

swift-openapi-generator generates a client and a server from an OpenAPI document, and it leaves the HTTP library to the caller through `ClientTransport` and `ServerTransport`. Its `Configuration` is a YAML file with `generate`, `accessModifier`, `filter`, `namingStrategy`, `nameOverrides`, `typeOverrides` and `featureFlags` (Configuring-the-generator.md). Its project goals state that functionality beyond reducing the code a developer writes is out of scope by default (Project-scope-and-goals.md). This project generates clients only, in twelve languages, so server generation is a scope difference, not a gap in this SDK.

## Feature table

Verdicts use the words of the Orval, ogen and progenitor comparisons: `already-covered` (this project has the feature), `adopt`, `adopt-in-subset`, `recipe-only`, `defer` and `decline`. A row marked "not verified" is one whose upstream behaviour or our generated output was not checked in a run.

| Axis | swift-openapi-generator | Ours | Verdict | Evidence |
|---|---|---|---|---|
| Scope | Client and server, plus middleware and transport protocols | Client only, twelve languages | decline (server generation is outside this SDK's scope) | Project-scope-and-goals.md; docs/decisions.md "Client SDK scope" |
| OpenAPI versions | 3.0.3 and 3.1.0 documented; the parser also accepts 3.2.0 (preliminary) | 3.0, 3.1 and 3.2 input (D150 to D188) | already-covered | Supported-OpenAPI-features.md; Parser/YamsParser.swift:72-81; docs/decisions.md |
| Typed value per declared response | Operation output is an enum with a case per declared status and an `undocumented` case (translateClientMethod.swift:109-128) | Operations return the decoded model; a non-2xx is a thrown typed error per status (`Errors/`, 40 files) | not verified (generator not run) for the exact output shape | translateClientMethod.swift; src/spec/resources/generated/swift/Sources/PetstoreClient/Api/PetApi.swift:1039 |
| Typed errors per declared status | Not verified (generator not run) | `Errors/` holds one type per declared status, such as `NotFoundException` and `ConflictException`, with an `ApiException` base | not verified | src/spec/resources/generated/swift/Sources/PetstoreClient/Errors/ |
| Streaming bodies | Request and response bodies stream through `HTTPBody`, documented as a streaming body type | Binary response is a `ByteStream` (D119); JSON Lines and SSE get `<op>Stream` (D120, D122) | not verified (upstream streaming behaviour not run) | Supported-OpenAPI-features.md; docs/languages/swift.md "Idiom notes" |
| Transport and middleware seam | `ClientTransport` and `ClientMiddleware` from swift-openapi-runtime; many transport and middleware packages | `TransportOptions` with an injectable `URLSession` (`TransportOptions.session`), one call hook (D141) | adopt-in-subset: a middleware-style seam is not in the SDK, only the call hook | FAQ "Which underlying HTTP library"; docs/languages/swift.md "Idiom notes" |
| Retries | None built in; the retrying middleware is an example (`Examples/retrying-middleware-example`) | On by default, backoff with jitter and `Retry-After` (docs/decisions.md "Retries are on by default") | already-covered (we are ahead) | Examples/retrying-middleware-example/README.md |
| Timeouts | None built in | One deadline per call, 60 seconds by default (D137), per-call `timeout` | already-covered (we are ahead) | docs/decisions.md D137; src/spec/resources/generated/swift/Sources/PetstoreClient/TransportOptions.swift |
| Authentication and security schemes | Security Scheme Object and Security Requirement Object are not implemented: docs list them unchecked, and the generator source has no security-requirement handling (only a comment in TypeAssigner.swift:498) | An authenticator per scheme (bearer, basic, API key, digest, OAuth2 flows, OpenID Connect), credentials from arguments or environment (D116, D140, D191, D192) | already-covered (we are far ahead) | Supported-OpenAPI-features.md; Sources/_OpenAPIGeneratorCore grep; src/spec/resources/generated/swift/Sources/PetstoreClient/Auth/ |
| Concurrency and sendability | Not verified (generator not run) for the emitted types | `Client` is `Sendable` (Client.swift:32), `DefaultApiClient` is `@unchecked Sendable` (D201) | not verified | src/spec/resources/generated/swift/Sources/PetstoreClient/Client.swift:32 |
| Sync or async position | Async operations (FAQ examples use `async` and `await`) | `async throws` only (D111) | already-covered | docs/languages/swift.md "Known limits" |
| Cancellation | Not verified (generator not run) | Cancelling the Swift `Task` cancels the request; a `CancellationToken` cancels every call (D202) | not verified | docs/languages/swift.md "Idiom notes" |
| Typed formats | Supported-OpenAPI-features.md: `date-time` maps to `Foundation.Date`, `int32` and `int64`, `float` and `double` are typed, and other formats do not change the type | `date` is `DateComponents`, `duration` is `ISO8601Duration`, `decimal` is `ExactDecimal`, `date-time` is `Date` (docs/languages/swift.md "Type mapping") | already-covered (we are ahead on formats) | Supported-OpenAPI-features.md "format" |
| Naming | `defensive` default and `idiomatic` strategy, with `nameOverrides` | Names follow the shared contract; the Swift page lists the escaping rule (D132) | DIFFERENT: naming is fixed here, configurable upstream | Configuring-the-generator.md; docs/languages/swift.md; docs/decisions.md D132 |
| Schema constraints | Not verified (generator not run) | Off by default, `validateConstraints` (D189) | not verified | docs/languages/swift.md "Idiom notes" |
| Multipart and forms | multipart (SOAR-0009) and URL-encoded form bodies | multipart and form bodies | not verified (generator not run) | Supported-OpenAPI-features.md; docs/languages/swift.md |
| Filters and configuration file | `filter` by operation, tag, path or schema; YAML configuration file | Generator options per language, no per-operation filter | defer (a filter option is an owner decision for all twelve SDKs) | Configuring-the-generator.md |
| Generation mode | Swift package plugin, command plugin or CLI, code generated at build time | Maven generator writing a committed Swift package | DIFFERENT, a design choice | Configuring-the-generator.md; README.md |
| Compile time, size and throughput | Not verified (generator not run) | Golden package sizes in docs/languages/swift.md and benchmarks/ | not verified | none run |
| Dependencies | Generator depends on swift-argument-parser, OpenAPIKit, Yams and swift-algorithms; the generated runtime is `swift-openapi-runtime` | No runtime dependencies; Foundation only (docs/languages/swift.md "Dependencies") | DIFFERENT, a design choice | Package.swift in the upstream repository; docs/languages/swift.md |

## What swift-openapi-generator does better

Its runtime and transport split is cleaner than ours for teams that want to swap the HTTP stack without changing generated code. The `ClientTransport` and `ClientMiddleware` protocols let a team replace the whole transport layer with one of the packages in its README ecosystem. Our call hook covers observation and wrapping, but not the same swap point. Whether this matters in practice is not verified.

It is also smaller in scope and therefore easier to keep current with the OpenAPI document. Its project goals say so directly.

## What we do better

Security is the largest difference. swift-openapi-generator does not implement security schemes or security requirements, so a caller writes its own authentication in middleware. Our SDK ships an authenticator for every scheme the fixture declares, with credentials read from arguments or environment variables.

Transport behaviour is part of our SDK: retries with backoff and `Retry-After`, a per-call timeout and a client-wide deadline. Upstream provides these only through examples.

Our SDK generates every fixture operation for all twelve languages, with one error contract and one set of goldens. This comparison does not show that swift-openapi-generator fails on the fixture, because it was not run.

## Findings worth an issue

No new issue is needed from this page alone. Two points are candidates for owner review. First, a middleware seam for the Swift SDK (the call hook covers observation only), which touches every language and so belongs on #131. Second, the generated-output rows above need one real run of swift-openapi-generator on `src/spec/resources/specs/petstore/openapi.yaml` before any verdict on typed errors, streaming, cancellation or size is final. Track that run under #153.

## Unverified

- The generated output shape of swift-openapi-generator (its Output enum cases, error types, `HTTPBody` usage) was not run.
- Compile time, generated code size and request throughput for both sides.
- Cancellation and sendability behaviour of swift-openapi-generator's generated code.
- Whether swift-openapi-generator rejects any part of the petstore fixture. It was not run.
