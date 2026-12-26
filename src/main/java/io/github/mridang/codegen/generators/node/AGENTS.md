# Node (TypeScript) SDK generator

The node generator (`node-plus`) emits a TypeScript SDK that runs on Node 22 or newer (`engines.node >=22`) and on fetch-only runtimes (Deno, Bun, Workers, Vercel Edge). It targets ES2024 with `strict: true`, NodeNext modules and legacy `experimentalDecorators` (class-transformer drives model decoding; `emitDecoratorMetadata` stays off to avoid temporal-dead-zone errors on circular model imports). The HTTP stack is the Fetch API: the `#transport` conditional import resolves to `DefaultApiClient` on Node (fetch plus an undici `Agent`/`ProxyAgent` dispatcher for proxy and custom TLS) and to a portable `DefaultApiClient` on other runtimes that uses only Web-standard APIs. Runtime dependencies are `class-transformer`, `reflect-metadata` and `temporal-polyfill`, with optional `undici` and an optional `@opentelemetry/api` peer. Tests run under Jest (ts-jest, `node --experimental-vm-modules`), lint is ESLint 9 flat config with `typescript-eslint` recommended, formatting is Prettier 3, docs are typedoc, and the formatter and spec container is `node:24`.

## Read first

- [Shared generator rules](../AGENTS.md), where every cross-language decision is written once.
- [Repository root rules](../../../../../../../../../AGENTS.md).
- Codegen class: [BetterNodeCodegen.java](BetterNodeCodegen.java).
- Templates: `src/main/resources/templates/node/` (the pointer file there leads back to this one).
- Spec classes: `src/spec/java/io/github/mridang/codegen/spec/node/` (`NodeSpec`, `NodeClientSpec`, `NodeFormattingSpec`, `NodeLintingSpec`, `NodeTypeCheckSpec`, `NodeReservedWordsSpec`, `NodeExamplesSpec`, and `NodeBrowserSpec`, which bundles the package for the browser with esbuild-wasm and runs a request through the portable client in headless Chromium against the mock server; it extends the shared `AbstractBrowserSpec` and its page and runner live in `src/spec/resources/browser/node/`). No module the package entry point loads may import a Node built-in: reach one at run time through `require` or `process.getBuiltinModule`, as `digest-authenticator.ts`, `body-source.ts` and `trace-context-util.ts` do.
- Golden: `src/spec/resources/generated/node/` (never hand-edit; regenerate).

## Layout

| Path | What lives there | Edit this to change |
|---|---|---|
| `generators/node/BetterNodeCodegen.java` | type mapping (branded types, Temporal), defaults, enum naming, supporting-file list, per-operation Options classes, scheme authenticators, barrel files | type mapping, enum members, which files are emitted |
| `templates/node/errors/*.mustache` | the error tree (`*Error` suffix, ES2022 `{ cause }` options bag) | error classes and messages; `schema-error.mustache` renders one `<Model>Error` per declared error schema, a subclass of the status error (`ClientException<Model>`, `NotFoundException<Model>`, ...) so `errorBody` is typed through the existing generic |
| `templates/node/auth/**` | authenticators and `auth/oauth/*` token manager, flows, OIDC | auth behaviour |
| `templates/node/abstract_api_client.mustache`, `default_api_client.mustache`, `web_api_client.mustache`, `transport_options.mustache` | redirects, timeout budget, decompression, cancellation, proxy and TLS, the two transports | transport options and wire behaviour |
| `templates/node/byte_stream.mustache`, `api_stream_response.mustache`, `errors/stream-error.mustache` | `ByteStream` (the binary response carrier), `ApiStreamResponse` (the transport result with an unread body), `StreamException` | streaming types |
| `templates/node/body_source.mustache` | `BodySource` (the raw binary request body: replayable or single use) and `OpenedBody` | upload types |
| `templates/node/event_stream.mustache`, `server_sent_event.mustache`, `stream_options.mustache`, `json_lines_stream.mustache`, `sse_stream.mustache` | the line splitter and SSE parser, `ServerSentEvent`, `StreamOptions`, `JsonLinesStream`, `SseStream` | JSON Lines and SSE behaviour |
| `templates/node/object_serializer.mustache`, `decode_path.mustache`, `value_serializer.mustache`, `base_api.mustache` | JSON decode and encode, path, query, header and form encoding, multipart | serialization |
| `templates/node/models/model.mustache`, `deserialize_arg.mustache`, `brand.mustache`, `deep_input.mustache` | model classes, branded `UUID`/`URI`/`Email`, the decimal.js `Decimal` re-export and its text helpers, `DeepInput` request types | models |
| `templates/node/api/*.mustache`, `client.mustache`, `configuration.mustache`, `server_configuration.mustache`, `servers.mustache` | per-tag API classes, Options classes, facade, builder | operation surface, server variants |
| `templates/node/test/**` | the emitted Jest tests (extend these; never add a test file) | generated tests |
| `templates/node/readme.mustache`, `skills.mustache`, `typedoc.mustache` | README, SKILLS.md, typedoc config | docs |
| `templates/node/package.mustache`, `tsconfig*.mustache`, `eslint_config.mustache`, `prettierrc.mustache`, `makefile.mustache` | package manifest and tooling config | dependencies, lint and compiler flags |
| `src/main/resources/reserved-words/node.txt` | reserved words, pinned by `NodeReservedWordsSpec` | escaped identifiers |

## Idioms (deliberate differences from the other eleven)

| Topic | What this language does | Why |
|---|---|---|
| Format types | `UUID`, `URI`, `Email` are branded string aliases and `Decimal` is decimal.js's class (D135); unions of primitives (`Array<Uint8Array> \| Uint8Array`) are plain aliases with no wrapper class; enums of some operations are literal unions | TypeScript has no nominal types. |
| `format: ipv4`, `ipv6` (D146) | plain `string`, checked in `__validate` with `isIpv4Address`/`isIpv6Address` from the object serializer, list elements included; a malformed address fails the decode | the standard library has no address type |
| Construction | `Configuration` and `TransportOptions` take one options object plus a fluent builder | named-argument idiom of TypeScript |
| Error construction | every `*Error` takes the ES2022 `{ cause }` bag as its last argument | that is the signature of `Error` itself |
| Auth header accessor | a distinct `...Async` method beside the sync one; `isNoAuth` and `isHttpAwareAuthenticator` type guards | value-wrapped async (`Promise`) like csharp and dart; no interface check at runtime |
| Cancellation | trailing per-call options object `{ signal?: AbortSignal }` plus an optional client-level `AbortSignal` set with `TransportOptions.builder().cancellationToken(signal)` | see S7; it is what the OpenAI and Stripe SDKs take |
| Transport swap | `#transport` conditional import: Node gets undici, other runtimes get a fetch-only client that throws `TypeError` for proxy, custom CA or disabled TLS verification | non-Node runtimes have no dispatcher |
| Content-Encoding | pass-through when the name is unknown; fetch already decoded gzip, deflate, br and zstd | forced, see D-FORCED-1 |
| Helper visibility | extra helpers on `ObjectSerializer`, `ValueSerializer`, `HeaderSelector`, `AbstractApiClient`, `DefaultApiClient`, `NO_AUTH`, `markExchanged` and the token-manager hand-over | no package-private visibility across files |
| Model equality and dump | classes with `equals()`; string form is `util.inspect`, with `format: password` fields masked as `***` | JS has no structural equality; inspect already dumps fields |
| Scheme credentials | the client takes `new Client({ <scheme>: authenticator, ..., authenticator })`, one optional credential per distinct security scheme in an object, or a single authenticator | the other SDKs use named arguments or a Credentials struct; TypeScript has no named arguments, so the object is the named-argument idiom |
| Missing-parameter error | `TypeError` with a double-quoted message string | the message embeds `'<param>'`, so a single-quoted literal is a syntax error |
| Dates and times | `Date` for date-time, `Temporal.PlainDate`/`PlainTime` from `temporal-polyfill` | no native date-only or time-only type |
| Decimals | decimal.js `Decimal`; decode builds it from the reviver's source text, encode writes plain notation via `JSON.rawJSON` | JS numbers are binary doubles |

## Settled decisions (do not re-open in review)

### Cancellation is a per-call `{ signal }` plus a client-level token (S7, D202, 2026-11-29)
Rule: every operation takes a trailing options object `{ signal?: AbortSignal }` and `TransportOptions.builder().cancellationToken(signal)` takes an optional client-level `AbortSignal` (the native token; the name follows the shared shape), stored as `transportOptions.cancellationToken`; `Configuration` has no signal. The two are merged in `AbstractApiClient` (`withClientCancellation`, so a stream's body stays covered for its whole life and a token request is cancelled too) and in `BaseApi` (`clientCancellation`, for the authenticator wait and the SSE reconnect wait); either cancels the call, and a pre-cancelled token sends nothing. Cancellation raises the caller's own abort reason (an `AbortError` by default), never `NetworkTimeoutException`; the timeout is a separate `AbortSignal.timeout`.
Why: this is what the OpenAI and Stripe SDKs take; a shared `RequestOptions` wrapper would be less natural than the native handle. The owner approved it.
Where: `abstract_api_client.mustache` (`isCallerAbort`, `withClientCancellation`), `transport_options.mustache` (`cancellationToken`), `base_api.mustache` (`clientCancellation`), `api/apis.mustache`.
Test: `test/default-api-client*.test.mustache` (streaming800), `test/transport-options.test.mustache` (misc135), `test/base-api.test.mustache`.

### Injected transport is `fetch` plus `fetchOptions` (S9, 2026-11-16)
Rule: the client builder accepts the standard `fetch` function and `fetchOptions`, keeps the SDK defaults applied, never closes a caller-supplied client, and fails fast when it conflicts with the SDK's own proxy, TLS or pool settings.
Why: every SDK generator that was compared (OpenAI, Stainless, Speakeasy, Fern, Azure, Stripe) accepts the standard client object.
Where: `abstract_api_client.mustache` (the `fetchOptions` spread; caller-controlled keys such as headers, body, redirect, timeout and signal always win), `client.mustache`.
Test: `test/default-api-client-unit.test.mustache`.

### Strict containers (S1, 2026-11-16)
Rule: a response that is a container of primitives is checked element by element like a single primitive.
Why: the old `x as T` casts check nothing at runtime. Open leftovers F469 and F470 are the plain string, `Decimal`, `UUID` and `Uint8Array` leaves in `deserialize_arg.mustache` and the bare primitive return in `apis.mustache` (`json as <returnType>`), which the petstore cannot lock until it gains such operations.
Where: `deserialize_arg.mustache`, `object_serializer.mustache` (`deserializeLeaf`), `api/apis.mustache`.
Test: `test/object-serializer.test.mustache`.

### Content parameters use the SDK serializer (S2, D50, D80, 2026-11-16)
Rule: `content: application/json` parameters in query, header, path and cookie go through `ObjectSerializer.serialize`, never `JSON.stringify`.
Why: wire names, canonical date-times, omitted nulls and rejected NaN must match the body path.
Where: `api/apis.mustache`, `value_serializer.mustache`.
Test: `test/value-serializer.test.mustache`, `test/base-api.test.mustache`.

### Schema constraints are not enforced (S3, D55, 2026-11-16)
Rule: node does not enforce pattern, length, range, multipleOf or item-count keywords; the server owns validation. The README has a "Schema constraints" section.
Opt-in check (D189): `Configuration.validateConstraints` (default false) runs `src/constraint-validator.ts` (`constraint_validator.mustache`, not in the barrel) from `BaseApi.invokeCall` before the call hook; each operation passes its body model name as the trailing `bodyType` argument, because a `DeepInput` literal has no runtime type. Test: `test/base-api.test.mustache` (bhv models 706-709).
Why: only python enforces them, natively via pydantic; class-transformer gives no cheap equivalent.
Where: `readme.mustache`, `models/model.mustache`.
Test: golden README and `test/metadata.test.mustache`.

### allOf with a discriminator uses class inheritance (S4, 2026-11-16)
Rule: the allOf parent with a discriminator is a base class that subtypes extend; a model reused in two unions is never re-parented, a oneOf of models is a type alias plus a wrapper class, so the alias is never referenced as a value (a bare alias fails tsc with TS2693); a union of primitives or arrays stays a plain alias. An operation whose success responses return such a wrapper builds each success through the wrapper (`new Wrapper(...)`), never a bare variant, so the declared return type holds.
Why: a class has one parent. Inheritance only where the schema is allOf plus discriminator.
Where: `models/model.mustache`, `NodeModelDescriptor`.
Landed (#104): the base class carries `DISCRIMINATOR_PROPERTY` and `DISCRIMINATOR_MAPPING`, and `ObjectSerializer.deserialize` routes a decode of the base (own static property, since subtypes inherit statics) to the subtype the value names; a missing or unlisted value throws `SerializationException` naming it. Not done: a property typed as the base inside another model is still decoded as the base by class-transformer (`@Type`), not routed.
Test: `test/composed-schema.test.mustache` (bhv unions 301-304, bhv serializationobject 301).

### Required plus nullable keeps the key (S5, D66, 2026-11-16)
Rule: decode rejects a missing key and keeps an explicit `null`; encode always writes the key, `null` when unset.
Why: it is the one reading of OpenAPI that distinguishes required from nullable.
Where: `models/model.mustache` (constructor and decode), `object_serializer.mustache` (serialize keeps the key).
Test: `test/object-serializer.test.mustache`.

Query side (D98): the Options field was already `T | null`; the guard no longer refuses `null` for a required nullable query parameter and the emission sends `''`. An omitted key and `undefined` are indistinguishable from `null` at run time (`== null`), so both send the key with an empty value.

### uniqueItems arrays are written sorted (S6)
Rule: a set of strings is written in code point order and a set of numbers in numeric order, whatever order the members were added in; the README says so and promises nothing for other members.
Why: equal sets must give equal bytes in all twelve; the rule and its history are in S6 of the shared file.
Where: `setElements` in `object_serializer.mustache`, `readme.mustache`.
Test: catalogue ids `misc111` and `serializationobject015`.

### Parameter order is fixed (S8, 2026-11-16)
Rule: required parameters, then server, then the Options object, then the per-call `{ signal }`, whether or not the operation has security. Adding security never moves an argument. Owner confirmation is still pending.
Why: adding `security` used to insert a positional parameter and break existing server-only call sites.
Where: `api/apis.mustache`, `BetterNodeCodegen.populateRequestWrapper`.
Test: `test/api/pet-api.test.mustache`.

### Dependencies: pure JS only (S10, 2026-11-16)
Rule: a small pure library or a version bump is acceptable when it standardises behaviour; never a dependency that needs a native binary.
Why: native binaries break the fetch-only runtimes and the container builds. `undici` is optional and pure JS.
Where: `package.mustache`.
Test: `NodeClientSpec` (`npm test`).

### Secrets are redacted in string forms (S15, 2026-11-16)
Rule: `Configuration` and `TransportOptions` string forms print the proxy password and any default header named Authorization, Proxy-Authorization, Cookie or containing key, token or secret as `***`.
Why: logs must not leak credentials.
Where: `configuration.mustache`, `transport_options.mustache`.
Test: `test/configuration.test.mustache`, `test/transport-options.test.mustache`.

### Timeouts, redirects and proxy validation (S16, D76, D77, D71, D73, D79, 2026-11-16)
Rule: one end-to-end timeout budget across redirect hops and the body read; a caller-supplied stream or file handle is never closed by the SDK; proxy URL validation happens in `build()`, not in the builder setter; `caCertPath` is validated even when `verifySsl` is false; a non-positive timeout throws `TypeError`; an unparseable `Location` behaves like a missing one and returns the 3xx.
Why: one budget stops a slow hop chain from outliving the caller's timeout; early validation reports caller mistakes at construction.
Where: `abstract_api_client.mustache` (resolve `new URL(location, currentUrl)` in try/catch before discarding the body), `transport_options.mustache`.
Test: `test/transport-options.test.mustache`, `test/default-api-client-unit.test.mustache`.

### Scope order, UUID case, blank keys, error cause (S14, D04, D19, D67, 2026-11-16)
Rule: OAuth scopes keep the spec's declared order; `UUID` is written lowercase and validated; an api key or bearer token is blank only when empty or ASCII whitespace (`/^[ \t\n\v\f\r]*$/`, never `trim()`, which also strips U+00A0 and U+FEFF), and a leading `Bearer ` is stripped once before the check; every status error accepts an optional cause.
Why: byte-identical wire across twelve SDKs; JS `trim()` is wider than the shared rule.
Where: `auth/*.mustache`, `BetterNodeCodegen.formatNodeScopes`, `models/model.mustache`, `value_serializer.mustache`, `errors/*.mustache`.
Test: `test/bearer-authenticator.test.mustache`, `test/api-key-authenticator.test.mustache`, `test/api-exception.test.mustache`.

### Out of scope features (S11, #53, #70, #78, #88, #90)
Rule: callbacks and webhooks, XML bodies and nodeType, Link Objects and mutual TLS are not generated; the README says so.
Why: closed backlog issues.
Where: `readme.mustache`.
Test: golden README.

### Test runner speed and caches (S13, 2026-11-16)
Rule: the node spec caches npm under `/root/.cache/node/npm` (`npm_config_cache`), keeps `node_modules` project-local, and does not touch `.github` workflows.
Why: the CI test job is CPU-bound; workflow issues are filed in mridang/action-runner-common #47-#50.
Where: `NodeSpec.getCacheEnv`.
Test: the spec run itself.

### `type: number` and `format: decimal` are decimal.js `Decimal` (D83, D135)
Rule: a bare `type: number` and a `format: decimal` field or parameter, number- or string-shaped, are the `Decimal` class of `decimal.js`, re-exported from `brand.ts`. Decode builds it from the number's source text, recorded by the `JSON.parse` reviver (`context.source`, always present at the Node 22 floor), never from the double; a string-shaped field accepts only a JSON string holding a plain decimal number. Encode reads the Decimal from the holder in the replacer (its `toJSON` has already run and may give an exponent) and writes `decimalText`: plain notation with every digit, a bare JSON number through `JSON.rawJSON`, or a JSON string for a field in `__stringDecimalFields`. decimal.js keeps no scale, so `decimalFromText` records the written places of a decoded value in a `WeakMap` and `12.50` is written back as `12.50`; a value the caller builds is written with the places it needs. Never call `Decimal.set`: the global configuration belongs to the caller. An array field of number-shaped decimals is `Array<Decimal>` read by `decodePlainNumberArray`; a decimal response body, bare or the leaf of an array or map, is typed `Decimal` by `markDecimalReturn` and read by `ObjectSerializer.deserializeDecimal` (`isDecimalLeaf` in `deserialize_arg`), which takes the element's text from the source `deserializeArray`/`deserializeMap` set around it and a bare body's text from `withNumberSource`, which `BaseApi` sets around the response deserializer (#187).
Why: the owner chose decimal.js in #157 so callers get exact arithmetic; the branded string kept the digits but offered none.
Where: `brand.mustache`, `object_serializer.mustache`, `value_serializer.mustache`, `deep_input.mustache`, `models/model.mustache`, `readme.mustache`, `NodeModelDescriptor`, `BetterNodeCodegen.fromParameter`. Test: `serializationobject410` to `413`, `serializationparam106`, `models018`.
Test: `serializationobject410` to `413`, `serializationparam106`, `models018`, `misc088` in `test/object-serializer.test.mustache` and `test/value-serializer.test.mustache`.

### Model names that collide get the `Model` prefix (D45)
Rule: node already prefixes colliding names (`ModelError`); the reserved set is `languageSpecificPrimitives`, and the prefix is the `PREFIX` escape `Model` of `NodeModelDescriptor`. The globals `Error`, `Result`, `Object`, `Date` and `Map` are the descriptor's shadowed built-ins.
Why: the shared decision adopts node's convention in all twelve.
Where: `NodeModelDescriptor` (escape, `shadowedBuiltin`), `languageSpecificPrimitives`.
Test: `NodeReservedWordsSpec`.

### Unions of primitives are aliases with no wrapper
Rule: `setPetAvatarThumbnailRequest` is `Array<Uint8Array> | Uint8Array`; there is no `actualInstance` accessor. Union classes for object variants carry `equals()` like plain models (D24), and variants are tried in declaration order via `ONE_OF_SCHEMAS`/`ANY_OF_SCHEMAS` (D64).
Why: TypeScript has no wrapper class for a primitive union.
Where: `models/model.mustache`, `NodeModelDescriptor.aliasesUnionsOfValues`.
Test: `test/composed-schema.test.mustache`.

### Response headers on failure carry the real map (D13, D92)
Rule: an `ApiException` for a response that arrived but was unusable carries its `ResponseHeaders` (lower-cased names, every Set-Cookie line kept), never `null`; the default of `responseHeaders` is `null` in the error leaves. When fetch has already decoded a Content-Encoding, `Content-Encoding` and `Content-Length` are removed from the returned headers.
Why: `null` means "no HTTP response arrived", an empty map means "no headers".
Where: `abstract_api_client.mustache`, `errors/client-error.mustache` and the leaf errors.
Test: `test/api-exception.test.mustache`.

### Message grammar and rendering (D15, D16, D17, D20, D29, D28)
Rule: `Failed to deserialize JSON:` and `Failed to serialize object to JSON:`; `JSON nesting depth <N> exceeds limit 1000`; `Refusing to replay request body across HTTPS->HTTP redirect: <from> -> <to>`; ``Too many redirects (exceeded ${n})``; `Response headers:` is compact JSON with sorted keys; lists render `[a, b, c]`; use-after-close is `ApiClient has been closed and can no longer send requests`; required Options parameters are named by the caller-facing identifier.
Why: one grammar across twelve SDKs so tests and users see identical text.
Where: `object_serializer.mustache`, `abstract_api_client.mustache`, `errors/api-exception.mustache`, `server_configuration.mustache`, `api/apis.mustache`.
Test: `test/object-serializer.test.mustache`, `test/api-exception.test.mustache`, `test/server-configuration.test.mustache`.

### Header injection is case-insensitive (D21, D22)
Rule: `User-Agent` and `X-Request-ID` are injected only when no case variant exists in the merged headers (an empty value counts as present); the default User-Agent token is the npm name.
Why: header names are case-insensitive (RFC 9110).
Where: `abstract_api_client.mustache`, `package.mustache`.
Test: `test/default-api-client-unit.test.mustache`.

### OAuth behaviour (D01, D02, D03, D05, D08, D12)
Rule: OIDC rediscovery rebuilds the delegate around the existing token manager (optional `tokenManager` constructor argument, `markExchanged` on the manager) and shares one in-flight discovery promise; the refresh grant carries client authentication and takes an optional `refreshUrl`; `exchangeCode` always POSTs the authorization-code grant and replaces the session; OIDC always requests `openid`; `expires_in` and discovery max-age are clamped to 31,536,000 seconds; the sync accessor on token flows throws and tells the caller to use the `...Async` method.
Why: a cache refresh must never discard a session; the shared RFC 6749 reading.
Where: `auth/oauth/*.mustache`.
Test: `test/oauth2-*.test.mustache`, `test/openid-connect-authenticator.test.mustache`.

### Decode strictness (D54, D57, D58, D62, D65, D68)
Rule: int32 values are range-checked beside `Number.isInteger`; an int64 (`format: int64`, a `bigint` in TypeScript, decision D252) is read by `deserializeLeaf` kind `'bigint'` from the exact digits of its JSON source text (the reviver's `context.source`, through `decodeWithSource` for a model field), refused when it is a fraction, a quoted number or outside [-2^63, 2^63-1], and written as a bare JSON number through `JSON.rawJSON` by the replacer; an unformatted integer stays a `number`, the owner's decision in #270, so it is exact only up to 2^53, and its default is a number literal (the `UNFORMATTED_INTEGER` literal kind, `0` not `0n`), and a runtime without JSON source-text access (`JSON_SOURCE_TEXT`) refuses an unsafe int64 rather than reading the rounded double; date-time decode needs RFC 3339 with an offset (`parseDateTime`); base64 decode requires the standard alphabet, padding and no whitespace (`decodeBase64`); `format: uri` must be an absolute RFC 3986 URI; a null model element in an array or map is a `SerializationException`; a missing required field is rejected when the response is decoded (`__validate()`), never by the constructor.
Why: one accepted-input set across twelve SDKs.
Where: `models/model.mustache`, `object_serializer.mustache`.
Test: `test/object-serializer.test.mustache`.

### Binary values are Uint8Array (D233)
Rule: every binary value is a `Uint8Array`. A `Buffer` still passes as an input because it extends `Uint8Array`, and an output is a plain `Uint8Array`. base64, UTF-8 and the byte helpers come from `bytes.mustache` (`bytes.ts`) through Web APIs only, and no template calls a `Buffer` method. The Node transport keeps `Buffer` only where Node's TLS options need one (the CA file).
Where: `bytes.mustache`, `object_serializer.mustache`, `abstract_api_client.mustache`, `models/model.mustache`.
Test: `test/object-serializer.test.mustache` (the byte round-trip group), `test/default-api-client-unit.test.mustache`.

### Binary, byte and non-JSON responses (D30, D31, D32, D35, D39)
Rule: a `format: binary` return is always raw bytes via a `binaryReturn` flag and never JSON-parsed; a `format: byte` return uses the strict `decodeBase64`; a string return decodes a JSON body and one with no content type (D404); a non-JSON success type on a non-binary return is a `SerializationException` unless the return is a string and the type is text; a binary request body is sent verbatim (`rawBody`) under any selected content type; a plain object in a form body is a `SerializationException`.
Why: no silent re-encoding or fallthrough.
Where: `base_api.mustache`, `api/apis.mustache`.
Test: `test/base-api.test.mustache`.

### Wire encoding details (D36, D47, D48, D49, D51, D81, D82, D89, D90)
Rule: multipart scalars are text parts using `ObjectSerializer.stringify`, only plain objects are JSON parts; object-valued params go through `ValueSerializer.toWireMap` (batch 7); a path segment written as exactly `.` or `..` throws `TypeError`; allowReserved keeps only the RFC 3986 query-legal set literal; `Uint8Array` values are base64 in parameters; `format: time` is `HH:mm:ss` plus `.SSS` only when milliseconds are non-zero; a `Set` parameter expands like an array; the multipart filename directive uses a byte-wise unreserved-only encoder. A form-urlencoded field whose Encoding Object sets `style` or `explode` (D165, `formStyled`) is styled by `ValueSerializer.serializeStyled` with the query rules and its result form encoded (an exploded list repeats the key). A multipart field whose Encoding Object declares a `contentType` or fixed part headers (D166, `partEncoded`) is wrapped in `EncodedPart` by `ValueSerializer.encodedPart`; `buildMultipartBody` writes the declared Content-Type in place of the chosen one, then each header in declaration order, and every other consumer of the form map unwraps it with `EncodedPart.unwrap`. D297: a part whose Encoding Object lists several types or a range takes an optional `<part>ContentType` on the Options type, checked by `ValueSerializer.partContentType` against the list (a `SerializationException` names the part otherwise) and sent as its Content-Type, the SDK default when unset. D298: a part header with no fixed value takes an optional `<part><Header>` on the Options type, appended by `ValueSerializer.partHeaders` after the fixed headers, and a value holding a line break or control character is refused with a `SerializationException`. Test: `test/api/pet-api.test.mustache` (serializationwire504 to 509).
Why: byte-identical wire.
Where: `abstract_api_client.mustache` (`buildContentDisposition`), `value_serializer.mustache`, `object_serializer.mustache`.
Test: `test/value-serializer.test.mustache`, `test/base-api.test.mustache`.

### Codegen escaping and names (D40, D41, D42, D43, D46, D60, D61)
Rule: string literals use the shared escaper; doc prose and manifest descriptions use triple braces with a `*/` guard and `lambda.jsonString` in `package.mustache`; one const object plus literal union per server variable; a `$ref` enum default becomes the typed member (`Availability.OnHold`); a branded decimal default is `'1.5' as Decimal`.
Why: a literal must evaluate to exactly the spec's bytes.
Where: `BetterNodeCodegen.toDefaultValue`, `toEnumVarName`, `api/apis.mustache`, `servers.mustache`, `package.mustache`.
Test: `NodeReservedWordsSpec`, golden diff.

### Doc and README metadata (round-8 sweep)
Rule: README `Name` uses `{{npmName}}`; model doc comments render descriptions through `{{#lambda.unescapeDocComment}}`; deprecated operations carry a doc-comment `@deprecated`, and deprecated fields carry it too; `format: byte` map values are `@Transform`ed from base64.
Why: the other variables render blank or escaped text.
Where: `readme.mustache`, `models/model.mustache`, `api/apis.mustache`.
Test: golden.

### FORCED: unknown Content-Encoding passes through (D-FORCED-1)
Rule: the fetch layer owns Content-Encoding, so node does not raise on an unrecognised coding; an empty body passes through for any declared coding via the gzip magic-byte gate. A decoder registered with `TransportOptions.builder().contentDecoder(name, decoder)` (D205) is looked up first in `ensureDecoded`, by lower-case name, on a buffered call only (`Uint8Array` in, `Uint8Array` out), and its name is appended to the `Accept-Encoding` of a buffered call (`supportedEncodings()` over `builtInEncodings()`); a streamed call advertises only the built-in codecs, and a decoder for a codec fetch decodes itself (`builtInEncodings()` and `x-gzip`) is never used.
Why: the client cannot tell an unknown but already-decoded body from a still-encoded one. Do not make node raise.
Where: `abstract_api_client.mustache`.
Test: `test/default-api-client-unit.test.mustache`.

### FORCED: fetch re-escapes `'` in allowReserved (D78)
Rule: the encoder keeps `'` literal but WHATWG URL parsing in fetch rewrites it to `%27`. Documented, not a defect.
Why: it is how fetch accepts a URL.
Where: `value_serializer.mustache`.
Test: `test/value-serializer.test.mustache`.

### A type expression is never a decorator target (D266)
Rule: a property whose complexType is an inline type (a map of maps such as `{ [key: string]: unknown }`, or a generic) gets no `@Type(() => X)` and no map-of-model decode, because a type expression names no class. The shared flags are `complexTypeIsInline` (on the property, and mirrored on its items) and `isMapOfModel`, which is false for a map whose value is a container.
Why: the decorator was printed as `@Type(() => { [key: string]: unknown })`, which prettier rejects, so the Node build failed with exit code 2 on the Box API (#306).
Where: `models/model.mustache`, computed in `AbstractBetterCodegen.populatePropertyDecorators`.
Test: `AbstractBetterCodegenTest` (`inlineTypeExpressionIsNotAClassName`, `mapOfArraysIsNotAMapOfModels`, `mapOfMapsHasAnInlineComplexType`) and the `NestedMapHolder` petstore model.

### Required fields are checked at decode, not at construction (D68)
Rule: `new Pet()` and `new Pet({})` succeed: the constructor assigns the data and applies the declared defaults and checks nothing (superseding the earlier required-check gated on `data !== undefined`). Required fields are enforced by `__validate()`, which `ObjectSerializer.deserialize` runs on the model it built.
Why: class-transformer builds every model with a no-argument constructor, and F316 says validation belongs at the wire boundary.
Where: `object_serializer.mustache`, `models/model.mustache`.
Test: `test/object-serializer.test.mustache`.

### Free-form null retention, OAuth2 repr, per-model union text (root AGENTS.md closed items)
Rule: node's serializer drops `null` entries from a free-form map (java and kotlin keep them); the OAuth2 auth-code repr shows only host, clientId and clientSecret; `ApiKeyAuthenticator` repr includes `location`; union no-match uses the central `No oneOf/anyOf variant matched the JSON`. Do not flag them.
Why: fixture-only, needs per-field metadata the schema lacks (for the free-form item); the rest are documented and unharmonised.
Where: `object_serializer.mustache`, `auth/oauth/*.mustache`.
Test: none beyond the golden.

### Response media type and typed response headers (D167, D168)
D167: the per-call `headers` of `RequestOptions` replace the SDK's own `Accept` case-insensitively (the `overlay` in `BaseApi`), so `{ headers: { Accept: 'image/png' } }` sends exactly that one Accept header; test `bhv operations 501` in `test/api/pet-api.test.mustache`.
D168: `AbstractBetterCodegen.writeResponseHeadersFiles` renders `api/response_headers.mustache` to `src/api/options/<operation>-response-headers.ts` (re-exported by the options barrel), a class with one `readonly <field>: T | undefined` per declared header (T from the value kind, so a date or uuid header stays `string`) and a static `from(headers)`; tests `bhv headers 501` and `502` in `test/api/store-api.test.mustache`. D294: an operation whose success responses declare several media types with different schemas gets one extra method per other media type whose schema differs from the primary one, named after the operation and the type's suffix (`getPetPhotoJpeg`), which sends only that type in Accept; tests `bhv operations 502` and `503` in `test/api/pet-api.test.mustache`. D295: a 4xx, 5xx or default response that declares headers gets its own `<Operation><Status>ResponseHeaders` class (`GetMemo404ResponseHeaders`, `GetMemoServerResponseHeaders`), read the same way from the error's response headers; tests `bhv headers 802` and `803` in `test/api/store-api.test.mustache`.

### Tests use no mocks or spies; the retry wait and jitter are seams (2026-11-30)
Rule: no `jest.fn`, `jest.spyOn`, `Date.now` reassignment or other mock library in a generated test. A test replaces behaviour with a real object or a small hand-written fake of an SDK type: an `ApiClient` that records its calls, a `fetch` given through `TransportOptions`, or a subclass that overrides a protected seam. The seams are `DefaultApiClient.protected pause(ms, signal?)` (the wait between two attempts, which waits on the injected clock) and `jitterSample()` (the backoff sample in [0, 1), 0 when the `jitter` transport option is off; named apart from the public `jitter` property, which reports the option), the same two seams PHP's `AbstractApiClient` has; `OAuth2TokenManager.protected now()` and `OpenIdConnectAuthenticator.protected now()` read the injected clock. A test that needs elapsed time gives its fake `ApiClient` a `FakeClock` and advances it, instead of overriding a seam. The PKCE challenge is the module function `pkceChallenge`, exported from its file but not from the package.
Why: owner rule; a fake of the SDK's own seam keeps a test independent of how the SDK uses timers, `Math.random` and the clock.
Where: `abstract_api_client.mustache`, `auth/oauth/oauth2_token_manager.mustache`, `auth/oauth/openid_connect_authenticator.mustache`, `auth/oauth/oauth2_auth_code_authenticator.mustache`.
Test: `test/default-api-client-unit.test.mustache` (retries 027, 030, 041, misc 168, misc 228), `test/base-api.test.mustache`, `test/opentelemetry-call-hook.test.mustache`, `test/oauth2-auth-code-authenticator.test.mustache` (auth 008), `test/oauth2-token-manager.test.mustache` (authoauthtwotokenmgr 003, 005, 007, 039), `test/openid-connect-authenticator.test.mustache` (authoidc 003, 021, auth 029).

### Mock seam (mocking001 to 009, issue #122 and the Invoker line of #131)
Rule: every API group has an interface and the client has one where the language can state it, additive next to the existing classes, using only SDK and standard-library types. `<Group>ApiInterface` in each group file and `ClientInterface` in `client.ts`, both exported from the entry point. The classes have protected members, so TypeScript treats them nominally and an object literal cannot stand in for them; the interface is what a fake satisfies. Tests: test/client.test.mustache (001, 002, 007, 008), test/api/pet-api.test.mustache (003 to 006). Where: the templates named above, `BetterNodeCodegen`, the README template (`Testing your code`), `docs/languages/node.md`.

### A hook around every call (issues #158 and #108)

The order in `BaseApi.invokeCall` (the shared path of `invokeApiForResult` and `invokeApiForStream`) is the target order of D232: the first attempt's authentication headers are built first, so the headers include `Authorization`; then `CallHook.start(info, headers)` runs after `injectTraceContext`; the duration starts right after `start` returns; the send, the 401 replay and the retries run inside the duration; and the duration ends before `finish`. `finish` runs on every exit path from `start` onward (the body is encoded, sent, replayed after a 401 and decoded inside one `try`/`finally`). `operationId` is `operationIdOriginal` (fallback `operationId`) and `urlTemplate` is the spec `path`, both written with `lambda.tsString` by `api/apis.mustache`. Node builds the headers once and reuses the same record on a replay and on transport retries, so a hook edit is on every send with no delta. The hook is on `Configuration` (`callHook`), and the client takes it in `ClientOptions`. `CallOutcome.duration` is a `Temporal.Duration` on the client's clock, read in `BaseApi.invokeCall` right after `hook.start` returns (`durationStart`, so the hook's own time is excluded) and read again in the `finally` before `BaseApi.finishCall` calls `observer.finish`, on every exit path; the `callStart` reading taken before authentication only serves the call timeout, and `CallInfo.clock` is the clock the client was built with, passed by `BaseApi.startCall`. The OpenTelemetry adapter takes no clock option and records `outcome.duration`. `src/call-hook.ts` imports nothing from OpenTelemetry. The adapter, `src/opentelemetry-call-hook.ts`, is its own entry point (the `./opentelemetry` export), imports `@opentelemetry/api` statically, takes the span parent from `context.active()` and writes `traceparent` itself with the propagator option or the global one. The tests load the OpenTelemetry packages with static imports because the package is CommonJS under Jest; the metrics test reader is `@opentelemetry/sdk-metrics` (in `DEV-DEPENDENCIES`).

## Compiled examples (#111)

- `examples/quickstart.ts` (`templates/node/examples/quickstart.mustache`, registered with `tsconfig_examples.mustache` by `BetterNodeCodegen.planFiles` when `generateExamples` is on) imports the package by its own name and runs the statements of `usage_statements.mustache` in an `async function main`, called with `void main()` so an error escapes as an unhandled rejection with its own type. The README Usage fence and the SKILLS Quick Start fence include the same partial (`examples003`). `package.json` has no `"type"`, so the package and the example are CommonJS and top-level `await` is not available.
- The example resolves `{{npmName}}` through the package's own `exports` (TypeScript and Node self-reference), which point at `dist`, so `make examples` depends on `build`; `tsconfig.examples.json` compiles `examples/**/*.ts` into `.out/examples` and `make examples-run` runs `node .out/examples/quickstart.js`. `tsconfig.jest.json` excludes `examples` because the type-check spec does not build `dist`. ESLint and Prettier already cover `examples/`.
- `NodeExamplesSpec` writes every `typescript` fence to `.out/fences/<file>_<nn>.ts`: a `file` fence as written plus `export {};`, a `statements` fence with its leading imports (multi-line ones included) kept on top and the rest inside `export async function fence()`. It runs `make build`, then `tsc -p .out/fences/tsconfig.json`, a harness tsconfig that extends `tsconfig.examples.json`. Unused locals are not an error under the shipped compiler options, so a statements fence may declare a client it never uses.
- Every operation fence is a function taking the client and the operation's own arguments (`<operation>OrReport(client, <body>)`, `<exampleOperation>WithinTwoSeconds(client)`, `<exampleOperation>Cancelled(client)`); an argument that sits before `RequestOptions` in the example operation is passed as `undefined`. The model fences take a model and call `with({})`, so no fence builds a model from nothing; `skills_example_arg.mustache` (which built `new Model()`) is gone. Behaviours `examples001` to `examples006` are in `test/client.test.mustache` (`generated documentation`), under `{{#generateExamples}}`.

## Model descriptor (shared model generator migration)

Node's model data is declared once, as data, in `NodeModelDescriptor`: the casing of each identifier kind, the reserved words, the `Model` prefix for a reserved type name (`typeEscapePrefix`) and the `_` prefix for any other reserved name, `flattensComposition` (a TypeScript model file flattens an `allOf` into its fields and names only the parent it extends, so only a union imports its members), the shadowed globals and brand types, the scalar and format texts (`bigint` for a declared `int64`, `number` for an unformatted integer, #270), the list, set and map patterns, the presence cells, the literal and default patterns (null, enum member, union, discriminator, date, date-time, model, list, set, map, single-precision float), the ECMAScript string escape, the reserved member names, the discriminator rule and the inline-enum-array typing. `BetterNodeCodegen` declares none of these: `AbstractBetterCodegen.modelDescriptor()` returns the descriptor and the shared hooks read it. `NodeModelDescriptorTest` pins the descriptor against small schema trees.

The shared pipeline (`SharedModelGenerator`) runs during every node generation (`attachDecidedModels`), so an invariant violation fails the generation. The decided view is on `vendorExtensions.decided` of each model and property, and `models/model.mustache` prints from it: the kind of the model, the union variants and discriminator mapping, whether a union is a class or a type alias (`aliasesUnionsOfValues` in the descriptor), each field's default, nullability and rename, and the `Shape` of its value, from which the template picks the decorators, the decoder (the `coded` forms of the shape, declared once in the codegen's `ShapeCodec`) and the checks. The template writes no `import` line; the import derivation adds every one from the identifiers the file uses. Documentation text, constraints and the read-only, write-only and deprecated marks are still read from `CodegenModel`.

A `prefixItems` tuple stays a model with a file of its own (`export type LetterRoute = [string, number]`), marked `decided.positional`. The descriptor declares no tuple pattern, because that path (`DecidedTuple`, as C# uses it) writes the tuple inline at each reference and removes the named type. The decode check of a model calls `checkTuple` for a property (or a list) of tuples, and `ObjectSerializer.deserialize` calls it for a tuple alone: the length and the JSON type of each item must match `TUPLE_ITEMS` (#612).

What `BetterNodeCodegen` keeps about models, each a fact of the runtime or the project, not a model decision:

- `modelDescriptor`: returns `NodeModelDescriptor`.
- `filtersOptionsOnlyModelImports`: the filter of the API file imports.
- `markBigint`, `markDecimalReturn` and the parameter handling in `fromParameter`: they type and decode operation parameters and responses, which the model generator does not cover.
- `markWrappedSuccessResponses`: an operation whose return type is a union class (read from the decided view) builds the response through it.

### Differences from before the shared generator

Each is an intended difference, classified as naming, ordering or a bug fixed:

- A union wrapper lists its variants in schema order (the type alias, `ONE_OF_SCHEMAS`, the accessors); before, the order was alphabetical. Ordering.
- A boolean `const` or `enum` member is `True`, not `NumberTrue` (`AllowanceConfirmedEnum.True`). Naming; a source-breaking rename of the member, the wire value is unchanged.
- An enum member named like a reserved word is not escaped (`Coverage.Try`, `Coverage.Class`, not `_Try`, `_Class`), because an object key may be any word. Naming; a source-breaking rename of the member.
- A union type alias lists its members in schema order (`string | Note`, not `Note | string`). Ordering; the type is the same.
- A `type: number` enum is typed by its members and read as a plain number; it was also marked as a `Decimal`, which rejected every value on decode and left an unused import. Bug fixed.
- A `$ref` to a schema that is an alias of a string (discord `SnowflakeType`) is typed as that schema or as `string`, not the non-existent `ModelString`. Bug fixed.
- A default on an array of decimals is written (`[new Decimal("1.5"), new Decimal("2.25")]`); before it was dropped. Bug fixed.
- A nullable property that has an enum default through a `$ref` is listed in `__requiredNullableFields`, as a property with a literal default is. Bug fixed (D222).
- A nullable object property with `default: null` is no longer initialised to `null` (a type error under `strict`). Bug fixed.
- A `float` default is written (`0.25`); a decimal default is built once, `new Decimal('1.5')`, and an enum default whose wire value has a dot keeps the whole value as the member (`ResponseDeleted`). Bug fixed.
- An inline enum of a reserved-word field is named from the wire name (`ReservedWordFields3ConstructorEnum`), not from the escaped field name. Naming.
- A schema key with a leading underscore names the type without it (`_Name` is `Name`), so its file name is valid. Naming.
- An empty object decodes into a `oneOf` or `anyOf` of variants with no required field; before, no variant matched. Bug fixed.
- A union whose discriminator has no mapped value is matched by the shape of its variants, as C# does; before, every payload was rejected. Bug fixed.
- An inline enum array is checked element by element (a `null` element is skipped, and a `Set` is checked like an array). Bug fixed.
- A list of lists of a model (`Allowance.rows`) keeps the additional properties of its elements, as a flat list does. Bug fixed.
- A map property whose values need no decoding (`AllowanceTier.meta`) is copied and frozen like other containers. Bug fixed.
- A `uniqueItems` field typed `Set<T>` is turned into a `Set`, and a `uniqueItems` field typed `Array<T>` (decimals) is not. Bug fixed.
- A schema that is an alias of a union (`AliasOfUnion`) is the type alias `string | Note`, not a class with a `text` field. Bug fixed.
- A `const` property default names the enum member (`ConstChildAObjectEnum.ThreadItem`), not the wire string. Naming; the value is the same.
- The checks of a constructor run in field order, with enum checks last, and the imports are sorted by the import derivation. Ordering.

## Known limitations and out of scope

Callbacks, webhooks, XML bodies, Link Objects and mutual TLS are out of scope (#53, #70, #78, #88, #90). OpenAPI 3.1 and 3.2 are tracked as epics #96 and #49; 3.2 documents load through the shared parser extension (D150). The fetch-only transport cannot do proxies, a custom CA or disabled TLS verification and throws `TypeError` at construction. `Decimal` decode is lossy until a reviver using `context.source` lands. The F469 and F470 container leaf and bare primitive checks cannot be locked until the petstore has those operations (spec change needed). The F446 raw operation-server description interpolated into a block comment is open. F779 (the petstore needs a model with `additionalProperties: {type: string}`) is open and needs a shared spec change; until then the index signature and the `additionalProperties` accessor are `unknown`-typed (: the typed branches were dead code and are gone, so the accessor can no longer conflict with the index signature). F278 is closed (`ModelDescriptor.stringLiteral` escapes the scheme name, pinned by `BetterNodeCodegenTest`). F749 is closed (the base-api test warms the connection up in a `beforeAll`). F848 (error bodies decoded against a declared error schema) and F852 (`prefixItems` tuples, under epic #96) are open. F191: typedoc is warnings-fatal in the Makefile but no spec runs it. Integer-enum casing is parked, and the missing discriminator default, and `format: time` parameters are parked as shared steps. The sorted-`Set` proposal (D69) and F090 environment proxy handling are not applied to node: node ignores ambient proxy variables because it only uses `TransportOptions.proxy`.

## Build-breaking rules

- Prettier check (`npx prettier --check .`) must pass on generated sources and tests; fix the template, never format by hand.
- ESLint recommended rules (`typescript-eslint` recommended) apply to every file in `src/` and `test/`; no file may disable a whole rule set or be excluded, and only `eslint.config.js` itself is CommonJS.
- `tsc --noEmit` runs with `strict`, then again with `tsconfig.jest.json` and `type=module`; a relative import without its file extension fails (`{{importFileExtension}}`).
- `emitDecoratorMetadata` stays false; do not add eager `design:type` references.
- Reserved words are pinned by `NodeReservedWordsSpec` against `reserved-words/node.txt`.
- Do not use vendor extensions in templates; build files with Mustache, not string concatenation.
- Every generated unit test must be added to an existing test template, never a new file.
- The formatter runs in Docker (`node:24`), so local regeneration can drift; commit all twelve goldens current.

## Verify

```
etc/ci-local.sh check Node
etc/ci-local.sh gradle test
```

Language-specific: `./gradlew verify -Pgroups=node`; inside a generated SDK `npm test`, `npx tsc --noEmit`, `npx eslint .`, `npx prettier --check .` and `npx typedoc --treatWarningsAsErrors`.

### Client lifecycle, 429 and redirects (2026-11-16)
Rule: the `Client` facade has `close()` and `[Symbol.asyncDispose]()`, which close only the `DefaultApiClient` the SDK built (a caller-supplied `fetch` is never called or closed; later requests fail with the closed-client error). HTTP 429 maps to `TooManyRequestsException`, a `ClientException`. Redirects follow RFC 9110 15.4: on 301/302 only POST becomes GET, on 303 everything but HEAD becomes GET, 307/308 keep method and body; a body kept on a non-GET/HEAD method is refused across an https to http downgrade.
Why: byte-identical behaviour across the twelve SDKs.
Where: `client.mustache`, `errors/too-many-requests-error.mustache`, `abstract_api_client.mustache`.
Test: `test/client.test.mustache`, `test/api-exception.test.mustache`, `test/base-api.test.mustache`, `test/default-api-client-unit.test.mustache`. F833 (content cookie bytes) and F832 (operation name in the content-type error) already conformed; `test/value-serializer.test.mustache` pins the cookie bytes.

## Decisions taken in batch 6

Each uses the audit's own proposal as the default; none was re-opened with the owner.

### Request bodies keep their required fields
Rule: `DeepInput<T>` no longer makes every property optional; it keeps the model's own optionality and only relaxes class-ness (method members dropped, nested models plain). `addPet({})` is a compile error; a constructed `Pet` still type-checks. A required field that has a default stays required in the type.
Where: `deep_input.mustache`. Test: `test/base-api.test.mustache` (`@ts-expect-error` on a body without `photoUrls`).

### Binary uploads accept a `Blob`
Rule: file and binary parameters of an Options class, including each file part of a multipart body, are typed `BodySource` (`Array<BodySource>`), the type a raw `format: binary` request body takes (see "Streaming: uploads"). Plain bytes are wrapped with `BodySource.of`; the transport still accepts a `Uint8Array` or a `Blob` at run time for callers outside the typed API. Response bodies stay `Uint8Array`.
Where: `BetterNodeCodegen.uploadType`, `api/apis.mustache` (`requestBody` union), `skills.mustache`. Test: `BetterNodeCodegenTest` (`uploadParametersAreBodySources`).

### Constraints are documented, not enforced (S3 stands)
Rule: `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`, `multipleOf`, `minItems` and `maxItems` render as doc-comment tags on a model property.
Where: `models/model.mustache`. Test: `test/metadata.test.mustache`.

### Bundling
Rule: `package.json` declares `sideEffects: ["./dist/src/object-serializer.js"]` (the only module with an import-time side effect, `reflect-metadata`); the README tells size-sensitive callers to import one API class. Standalone operation functions would change the API surface and are not done.
Where: `package.mustache`, `readme.mustache`. Test: `test/metadata.test.mustache`.

### Documentation
Rule: the README opens with Installation (install by name) and Usage (the quickstart's statements: construct, one call, close; superseded the Quick start that caught `ApiException`, #111) and links SKILLS.md; its "Not supported" part lists XML bodies, Link Objects and mutual TLS; the cancellation sample is a function calling the example operation with the per-call `{ signal }` and no `Configuration` route; SKILLS Testing shows a stub `fetch` through `TransportOptions`.
Where: `readme.mustache`, `skills.mustache`. Test: `test/client.test.mustache` (`generated documentation`).

### Wire and error details
- F913: a bare `charset=utf-16` honours a byte-order mark and defaults to big-endian only without one (`decodeBody`).
- F914: `deserializeMap` defines each key with `Object.defineProperty`, and model constructors skip an own `__proto__` key, so the wire key cannot re-prototype the result.
- F915: a `Uint8Array`, other typed array or `ArrayBuffer` body is sent as raw bytes, never as multipart.
- F916, F917, F921: the redirect refusals carry the real lower-cased response headers; the too-many-redirects error is raised only when the last 3xx still has a `Location`; the messages follow D16 (`Refusing to replay request body across HTTPS->HTTP redirect: <from> -> <to>`, `Too many redirects (exceeded <N>)`).
- F861: the two redirect messages mask every query value as `***` (`AbstractApiClient.redactUrl`).
- F920: header merging is case-insensitive in the transport and in `BaseApi`; a later layer replaces an earlier one of any case, and the body-less `Content-Type` removal ignores case.
- F860: `SendRequestOptions.noDefaultHeaders`; the OAuth2 token request and OIDC discovery set it, so `TransportOptions.defaultHeaders` never reach the identity provider.
- F854, F910: one expiry margin, applied when the cached token is read, `min(60 s, lifetime / 2)`; the stored expiry is the real one. A token with `expires_in` of 90 s or less is reused.
- F911: a token response without `expires_in` clears the stored expiry (no `expires_in` means no expiry).
- F863: a `token_type` other than `bearer` (any case) is an `OAuth2TokenException` with the fixed message `Unsupported token_type in token response`; an absent one is accepted.
- F924: a non-positive or NaN timeout throws `TypeError` `Invalid timeout: must be a positive number of milliseconds (got N)` (S16).
- F925: use-after-close says `ApiClient has been closed and can no longer send requests` (D29).
- F927, F931, F933: the redirect refusal messages, the empty-code message and the depth and parse messages are pinned by exact-message tests; `parseJson` says `Failed to deserialize JSON:` (D15).
- F290 already conformed (the sync accessor throws and names `...Async`).
Where: `abstract_api_client.mustache`, `base_api.mustache`, `object_serializer.mustache`, `models/model.mustache`, `transport_options.mustache`, `auth/oauth/oauth2_token_manager.mustache`, `auth/oauth/openid_connect_authenticator.mustache`, `api_client.mustache`.
Test: `test/default-api-client-unit.test.mustache`, `test/base-api.test.mustache`, `test/object-serializer.test.mustache`, `test/oauth2-token-manager.test.mustache`, `test/transport-options.test.mustache`, `test/oauth2-auth-code-authenticator.test.mustache`.

## Decisions taken in batch 7

Each uses the audit's own proposal as the default; none was re-opened with the owner.

### Object-valued parameters expand per style (D47)
Rule: an object-valued query, header, path or cookie parameter (a model or a free-form map) is expanded from `ValueSerializer.toWireMap`, which writes the wire names of a model in declaration order and of a plain object or a `Map` in key order (a plain literal has no declared order), drops nulls and rejects a nested object or array leaf with a `SerializationException`. `form` with `explode: true` becomes one query entry per property (`ExplodedObject`, expanded by `BaseApi`), `form` with `explode: false` and `simple` join `k,v,k,v`, `simple` with `explode: true` joins `k=v,k=v`, matrix, label, `spaceDelimited` and `pipeDelimited` follow RFC 6570. `deepObject` uses the same wire map.
Where: `value_serializer.mustache`, `base_api.mustache`. Test: `test/value-serializer.test.mustache`, `test/api/pet-api.test.mustache` (`getPetTag` criteria).

### Wire and auth details
- F1138 (D08): the OAuth2 `expires_in` and the OIDC discovery `max-age` are clamped to 31,536,000 seconds (`oauth2_token_manager`, `openid_connect_authenticator`). Test: `test/oauth2-token-manager.test.mustache`, `test/openid-connect-authenticator.test.mustache`.
- F1159 (D05): OIDC always requests `openid`, pinned by a table of caller scope lists.
- F856: `BaseApi` hands its own `ApiClient` to a per-call `HttpAwareAuthenticator` before it asks for headers. Test: `test/base-api.test.mustache`.
- F1059: any `multipart/*` request type is sent as a multipart envelope with the declared subtype (`multipart/mixed`, `multipart/related`) and the SDK boundary (`abstract_api_client.mustache`, `base_api.serializeBody`).
- F1086 (D79): proxy URL errors print the userinfo as `***@`, and the unparseable-URL error no longer carries the parser error as `cause` (it holds the raw input). Test: `test/transport-options.test.mustache`.
- F1093, D288: a cross-origin redirect hop removes the fixed list, the API key header names of the spec and any name that contains `key`, `token` or `secret`, whoever set the header; every other header, defaults included, is kept (#648). Test: `test/default-api-client-unit.test.mustache`.
- F1080: the rendered `ApiException.toString()` prints the body capped at 1024 characters with a `... (N more bytes)` suffix, escapes CR, LF and other control characters, and prints credential-bearing response headers (Authorization, Proxy-Authorization, Cookie, Set-Cookie, WWW-Authenticate, Proxy-Authenticate, and names containing key, token or secret) as `***`, keys sorted. `responseBody` and `responseHeaders` stay whole. Test: `test/api-exception.test.mustache`.
- F1106: Temporal values are recognised by `Symbol.toStringTag` (`isTemporalValue`), so a native `Temporal` or a second polyfill copy is accepted.

### Names and models
- F173, F1131 (D45): a schema named `Error` or `Result` is generated as `ModelError` or `ModelResult` (`BetterNodeCodegen.toModelName`, not `languageSpecificPrimitives`: a primitive is never rewritten where a property refers to it); the global `Error` is never shadowed. Test: `BetterNodeCodegenTest`, `test/object-serializer.test.mustache`.
- A property whose name differs from its wire name (`n2fa` for `2fa`) is written under the wire name: the model declares `__wireNames` and `ObjectSerializer.serialize` re-keys the instance, looking the field registries up by property name. Test: `test/object-serializer.test.mustache` (`keep their wire keys`).
- F1055: a parameter named `options`, `requestOptions`, `server` or a local of the operation body (`path`, `queryParams`, `headerParams`, `formBody`, `requestBody`, `serverUrl`) becomes `optionsParam`, `requestOptionsParam`, `serverParam`, `pathParam` (`CodeNames.parameterName`). Test: `BetterNodeCodegenTest`.
- A schema named `Date` or `Map` is generated as `ModelDate` or `ModelMap` (`GLOBAL_MODEL_NAMES`, the same prefix as `Error`), so a model file that imports it never shadows the global `Date` (`new Date`, `instanceof Date`, `getTime`) or `Map` (`instanceof Map`, `.size`). A date-time property stays the global `Date`, and only a `$ref` to a model named `Date` is renamed. Test: `BetterNodeCodegenTest` (`aModelNamedLikeAGlobalDateOrMapGetsThePrefix`, `aReferenceToAModelNamedDateNamesThePrefixedClass`).
- A property named like a member every class declares takes a suffix (`reservedMemberNames`): `constructor`, `with`, `equals`, `__validate`, and the `Object.prototype` methods (`toString`, `valueOf`, `hasOwnProperty`, ...). A legacy decorator checks its class against `Object`, so a non-function `toString` fails every decorator on the class with TS1240, and a field named `with` duplicates the generated method (TS2300). Test: `BetterNodeCodegenTest` (`aPropertyNamedLikeAnObjectPrototypeMethodGetsASuffix`, `aPropertyNamedLikeAGeneratedModelMethodGetsASuffix`).
- A map of date-times is not a map of models (`isMapOfModel` is false when the item is a date or date-time), so its values are not decoded with `new Date(object)`. Test: `AbstractBetterCodegenTest.mapOfDateTimesIsNotAMapOfModels`.
- F867: a model with a `format: password` field gets a `util.inspect` hook that prints the field as `***`; the field and the wire value are real. Test: `test/object-serializer.test.mustache`.
- F1156: the file header prints the info description through `lambda.unescapeDocComment`. Test: `test/metadata.test.mustache`.

### Documentation
F1084: README and SKILLS name the root `<Prefix>Exception`, the full tree (`ApiException`, `SerializationException`, `OAuth2ServerException`, `OAuth2TokenException`) and end the example with a root-error arm. Test: `test/client.test.mustache` (`generated documentation`).

### Tests added to close parity gaps
F1063, F1166 (`default-api-client-unit`), F1075 (`oauth2-token-manager`), F1114, F1116, F1117, F1144, F1146, F1148, F1149, F1067 (`object-serializer`), F1128, F1141, F1161 (`store-api`, the typed `/test/status/<code>/store/order/<id>` routes), F1113, F1127, F1158, F1142, F1125, F1124 (hostile third global server, in `pet-api` because the spec-independent `server-configuration` test cannot name `Servers`) (`pet-api`), F1133, F1161 (`/test/response-headers`) (`default-api-client`), F1151 (`default-api-client-unit`: a `Blob` handle stays readable), F1124, F1175 (`object-serializer`: `Separator`, `quantity: 500`, the `location` tuple), F1121, F1169 (`base-api`; the cookie test now asserts, a per-call `Accept` wins over the default and negotiated one).
F1150 is not tested: node never builds a `Proxy-Authorization` header, undici's `ProxyAgent` applies the proxy credentials itself, so there is nothing a redirect strip could remove.


## Decisions taken in batch 9

Each uses the owner's batch 9 defaults; none was re-opened.

### A 401 renews the OAuth2 token and replays once
Rule: `invalidateAccessToken()` is public on the OAuth2 client-credentials, password, authorization-code and OpenID Connect authenticators (it drops the access token and keeps the refresh token, through `OAuth2TokenManager.invalidateAccessToken`). `setTokenParams`, `setTokenListener`, `restoreToken` and `revokeToken` stand on the same authenticators and the manager (D951 to D953); the listener runs inside the token request in flight, after the fallback and rollback code, and `tokenExpiry` already has the safety margin taken off, so `OAuth2Token.expiresAt` is that value. `restoreToken` is synchronous and raises `generation`; a response, a rollback or a revocation that started before it does not touch the session. The calls that join `inflightRefresh` receive a `SharedToken`, so an error of the listener reaches only the call that sent the request. When an authenticator that has it is the effective one and the call answers 401, `BaseApi` invalidates, asks `getAuthHeadersAsync()` again (a refresh grant first) and sends the request once more with the fresh headers; a second 401 is the usual `UnauthorizedException`. A multipart body is replayed only when every file part is replayable (`AbstractApiClient.isReplayableRequestBody`), a failed re-authentication (any `<Prefix>Exception`) leaves the 401, and API key, basic, bearer and implicit authenticators have no such method and never replay. node has no stream body type, so every other body is replayable.

Rule (D1124): `BaseAuthenticator` holds the `ChallengeResponder` in a private field, so the OAuth authenticators extend it as well, and the copy that `withScopes` makes shares the field. `BaseAuthenticator`, `challengeResponderOf` and `ChallengeResponder` are not in the barrel, so an authenticator of the caller takes part when it extends an exported one. `ChallengeCallback` stands beside `AuthenticationChallenge` in `auth/authentication_challenge`, and `AuthServerClient` is in `auth/oauth` next to `OAuth2TokenManager`, which sends its requests with the internal `postAuthForm` of the same file. The run in flight is one shared promise: a waiting call looks at the outcome again when it ends, a call whose `AbortSignal` fires stops waiting while the run goes on for the others, and an `AbortError` of the callback is no outcome. A run belongs to one setting of the callback, so one whose callback is replaced meanwhile gives nothing. An `AsyncLocalStorage`, reached at run time like `node:crypto` in the Digest authenticator, holds the runs the current code belongs to, so a refused call that a callback makes with the client it answers for gets the error of the API; a browser has no such storage, and there the call waits for itself. An answer that shares the responder is the authenticator itself or a view of it, and is not stored. `BaseApi.answerOfCallback` runs the callback before the Digest answer and the token renewal, `answeredHeaders` in `invokeCall` moves `sendStart` by its time, and `withCredentials` puts the new headers in place of the old ones and of a default or operation header of the same name, as the first send does. A header the call hook changed stays, which `changedNames` finds by comparing the headers before and after the hook; the token renewal and a retry replace it (`hooks007`). The response of a streamed call is closed when the callback throws. Test: `challenge001` to `challenge026`, `BaseApi challenge callback` in `test/base-api.test.mustache`.
Where: `base_api.mustache`, `auth/oauth/*_authenticator.mustache`. Test: `test/base-api.test.mustache` (`a 401 on an OAuth2 call`), the four `test/oauth2-*`/`openid-connect` authenticator tests.

### PKCE S256 on the authorization code flow
Rule: `buildAuthorizationUrl()` makes a 43-character base64url verifier (32 random bytes), keeps it and adds `code_challenge` and `code_challenge_method=S256` (last in the query); `exchangeCode()` sends `code_verifier` and then forgets it. Building the URL again starts a new verifier. The verifier lives in a `PkceState` object the OpenID Connect authenticator shares with every delegate, so rediscovery keeps it. D140: the OIDC `buildAuthorizationUrl()` appends a fresh `nonce` (32 `crypto.getRandomValues` bytes, base64url) after the challenge, so it is last, and keeps it in the OIDC authenticator; `exchangeCode()` consumes it and checks the response's `id_token` through the `@internal` `exchangeCodeCheckingIdToken` and `OAuth2TokenManager.exchange(..., idTokenCheck)`: nonce, discovered issuer, client id in `aud`, `exp` with 60 s skew, else `OAuth2TokenException` with the previous session restored; no id_token, no check; no signature check (base64url decoding and `JSON.parse` only). SHA-256 is hand-written in `oauth2_auth_code_authenticator.mustache` (the URL builder is synchronous and the portable client runs without `node:crypto`).
Where: `auth/oauth/oauth2_auth_code_authenticator.mustache`, `openid_connect_authenticator.mustache`. Test: `test/oauth2-auth-code-authenticator.test.mustache` (`PKCE`), `test/openid-connect-authenticator.test.mustache`, `test/client.test.mustache` (the exact authorize URL minus the challenge).

### Automatic retries
Rule: `TransportOptions.maxRetries` (builder `maxRetries(n)`, default 2, 0 disables, a non-negative integer or `TypeError`). `AbstractApiClient.sendRequest` loops over `sendOnce`: it retries after a `NetworkException` that happened before a response (not a `NetworkTimeoutException`, not a failure while reading a body that arrived) and after 408, 409, 429 and 5xx except 501. Backoff is 0.5 s doubling to 8 s with up to 25% taken off; `Retry-After` (seconds or HTTP date by the one grammar of D307, capped at 60 s) wins. One `AbortSignal.timeout` made before the first attempt covers every attempt, a wait that would reach the deadline ends the retries and returns the last result, and the caller's signal stops the wait with its own reason. Each attempt rebuilds the headers (new `X-Request-ID`, new multipart boundary) and `SendRequestOptions.refreshAuthHeaders` (set by `BaseApi`) asks the authenticator for its headers again before every retry. The transport owns the retry, so an injected `ApiClient` stub and a token request through the transport behave the same. Tests that expect one failing request use `maxRetries(0)`.
Where: `abstract_api_client.mustache`, `transport_options.mustache`, `api_client.mustache`, `base_api.mustache`, `readme.mustache`, `skills.mustache`. Test: `test/default-api-client-unit.test.mustache` (`automatic retries`), `test/transport-options.test.mustache`.

### Response size limit (D138)
Rule: `TransportOptions.maxResponseBytes` (builder `maxResponseBytes(n)`, default `null` for no limit, a positive integer or `TypeError` with `Invalid maxResponseBytes: must be a positive number of bytes (got N)`). `sendOnce` reads a buffered body (success, error, or an unfollowed 3xx) through `readLimited`: a `Content-Length` over the limit fails before reading (not for HEAD, 204, 304), otherwise the body stream is read chunk by chunk and cancelled (the connection is dropped, not drained) once the running count passes the limit. `fetch` decodes `Content-Encoding` as it reads, so those chunks are the decompressed bytes and an inflating body stops after at most one chunk; `ensureDecoded` caps its own gzip and deflate `DecompressionStream` output the same way and passes `maxOutputLength` to the `node:zlib` zstd decoder. Limit: for an encoded body without `Content-Length` the bytes on the wire are not visible through `fetch`, so only the decoded count is checked. The failure is `ResponseTooLargeException` (a direct `ApiException` subclass with the real status, the lower-cased headers, an empty body and `limit`; `isRetryable` is false and the retry loop only retries `NetworkException`). Streamed bodies are not counted.
Where: `abstract_api_client.mustache`, `default_api_client.mustache`, `transport_options.mustache`, `errors/response-too-large-error.mustache`, `readme.mustache`, `skills.mustache`. Test: `test/transport-options.test.mustache` (`bhv options 069`), `test/default-api-client-unit.test.mustache` (`bhv transport 095`, `096`), `test/api-exception.test.mustache`.

### Already conforming
F1080 (the rendered `ApiException.toString()` cap, escapes and header masks; the body is cut at 1024 UTF-8 bytes on a character boundary; control characters are `\n`, `\r`, `\t` and `\xNN`, #736). F825 is rust only.

## Decisions taken in batch 10

Each uses the audit's own proposal as the default; none was re-opened with the owner.

### Enums are a const object plus a literal union
Rule: every generated enum (model, inline model field, server variable) is `export const X = { Member: 'wire' } as const;` with `export type X = (typeof X)[keyof typeof X];`. Member access is unchanged (`Availability.OnHold`) and a plain literal (`'on-hold'`, `2`) is assignable. Numeric enums lose the TypeScript reverse mapping, so the membership checks read `Object.values` directly with no reverse-mapping filter.
An inline enum of an operation parameter declares no constant: the option is a plain `string`, as in the other SDKs (#825).
Where: `models/model.mustache`, `servers.mustache`. Test: `test/object-serializer.test.mustache` (`a model enum accepts its literal wire values`).

### Closing aborts running requests, superseded
Superseded on 2026-11-17 by "Closing is graceful and idempotent" below: `close()` no longer destroys the dispatcher under a running request.

### Path values are never replacement patterns
Rule: the path parameter token is replaced with a function, so `$&`, `$$`, `$'` and `` $` `` in a value reach the URL as written. Test: `test/api/pet-api.test.mustache` (`getPetByName puts the value ... in the path as written`).

### OIDC discovery is checked
Rule: the discovery URL must be https (or an http loopback host: `localhost`, `127.0.0.0/8`, `[::1]`, D305), else `TypeError('OIDC discovery URL must use https')` before any request; a document `issuer` that differs from the discovery URL minus `/.well-known/openid-configuration` (trailing slash ignored), or a document with none, is a `SerializationException`; `authorization_endpoint` and `token_endpoint` must be https or loopback (`OIDC discovery document '<field>' must be an https URL`). The base OAuth2 constructors do not check their URLs yet.
Where: `auth/oauth/openid_connect_authenticator.mustache`. Test: `test/openid-connect-authenticator.test.mustache`.

### Error and message details
- F831: `TooManyRequestsException.retryAfter` is the `Retry-After` header as seconds (the header's seconds, or the time left to its HTTP date, never negative); `null` when absent or unparseable. Test: `test/api-exception.test.mustache`.
- F1104: the model decode failure says `Failed to deserialize JSON: <detail>` (it said `Failed to deserialize object`), the D15 stem. A serialize failure keeps its cause. Test: `test/object-serializer.test.mustache`, `test/composed-schema.test.mustache`.
- F1103: the CA read failure appends the cause (`failed to read CA certificate from "<path>": <cause>`); the parse message is unchanged. Test: `test/default-api-client-unit.test.mustache` (missing file, directory, empty file, garbage).
- F1160: `ApiResult.headers` is a frozen copy of the transport map (D27). Test: `test/base-api.test.mustache`.
- F1071: the doc comment names the parameter (`@example petId: Small breed ID - 1`, `@example options.<name>: ...` for options). Test: `NodeFormattingSpec.pluralExamplesShouldBeAttributedToParameter`.
- D169, D170: the operation and stream method doc comments (`api/operation_doc_examples.mustache`, after the response summaries and before the block tags, so JSDoc does not fold them into the last tag) list each request body and success response example (`<heading> example: <summary>`, the description, the value) and then each exposed vendor extension (`Extension <name>: <value>`); a typed response header field adds `Example: <value>`, and an Options field documents its parameter's examples as `@example <name>: <summary> - <value>`.

### Tooling and documentation
- F1088: `make lint` also runs `prettier --check .`. F1077: `make audit` runs `npm audit --omit=dev`; the README has a "Dependency audit" section.
- F884, F889, F890: the README has Raw responses, Timeouts, Automatic retries, Expired tokens, Request id, Cancellation and Custom HTTP client under Usage (before Develop), and Schema constraints under Caveats; SKILLS has Custom Transport Options, Retries, Custom HTTP client, Cancellation and Raw responses, timeouts and the request id under Configuration. Test: `test/client.test.mustache` (`generated documentation`).

### Tests added to close parity gaps
F926 (the three token-response messages as a table), F1065 (IPv6 proxy), F1074 (`bearerxyz` kept whole, doubled prefix stripped once), F1167 (default user agent is `<name>/<version> (node)` read from `package.json`), F1170 (null body sends no body and no `Content-Type`, GET and POST), F1112 (BinaryVault equality, bare, list and map), F1124 (`nickname` `ZZZZZZZZZZ`, `slug` `12/ab`), F1135 (identity `Content-Encoding`), F1141 (`getDefaults`), F1154 (`BetterNodeCodegenTest`: server before the options object, the `| undefined` form, no server).

## Decisions taken in wave 2

Owner decisions of 2026-11-17, realised for node. Every item of the node work list is listed once: implemented, already satisfied, forced by the language, or needing a shared file.

### Implemented

- **F830, error request context.** `ApiException` and every subclass (the status errors, `NetworkException`, `NetworkTimeoutException`) carry `requestMethod` and `requestPath`, both `string | null`. They arrive through the constructor's `options` object (`ApiErrorOptions`: `cause`, `requestMethod`, `requestPath`); `BaseApi` passes the method and the path of the request URL without its query string (the base path of the server stays, the host goes) to `ApiException.fromResponse`. `message` is unchanged (the words of the server, or `API returned status code N` without any, D1120); `toString()` renders `Request: <METHOD> <path>` on its own line after `HTTP status code: N` and before the headers, control characters escaped like the body, and prints nothing when either half is unknown, so every older format test holds. A transport failure has no request context (the transport does not know the operation path). Tests: `test/api-exception.test.mustache`, `test/base-api.test.mustache` (`BaseApi error request context`).
- **F827, per-call options.** `RequestOptions` gains `timeout` (positive milliseconds, or `null` for no deadline), `maxRetries` (non-negative integer) and `headers`. `BaseApi` validates them before anything is sent (`TypeError`, the messages of `TransportOptions`), passes `timeout` and `maxRetries` to the transport in `SendRequestOptions`, where they replace the transport's values for that call, and overlays `headers` after the client defaults and the operation headers (case-insensitive) and after the authentication headers too, so a per-call header replaces a credential of the same name (D21, #645). Tests: `test/base-api.test.mustache` (`BaseApi per-call request options`), `test/default-api-client-unit.test.mustache` (per-call timeout, retries).
- **F868, immutable models.** Every model field is `readonly` and every model has `with(patch)`, which builds the copy through the constructor (which validates nothing) and keeps the free-form keys and the `additionalProperties` wire key of a model that declares them. There is no runtime freeze: a subclass constructor assigns after `super()`, and class-transformer assigns fields. Tests: `test/object-serializer.test.mustache` (`model with (copy)`).
- **F862, credentials.** `BearerAuthenticator`, `ApiKeyAuthenticator`, `BasicAuthenticator` and the per-scheme authenticators built on them take the credential as an argument, else read an environment variable once at construction (empty string is unset; a runtime without `process` is unset), else throw a `TypeError` naming the variable. The variable names are the shared ones: `EnvVarNames` computes `{PREFIX}_{FIELD}` (qualified with the scheme id when two schemes share a field name) and hands them to the per-scheme template as `envVars`; the prefix is the shared `envVarPrefix` option, else the API title without a trailing SDK. The node-only `envPrefix` option is gone. The base classes default to `{PREFIX}_TOKEN`, `{PREFIX}_API_KEY`, `{PREFIX}_USERNAME` and `{PREFIX}_PASSWORD`; a per-scheme class resolves its own variable before `super()` (`resolveCredential(token, 'ACME_PARTNER_TOKEN_TOKEN', ...)`), so the base constructors take no environment argument. `BearerAuthenticator` and `Client.withToken` also take a `CredentialProvider` (`() => string | Promise<string>`), which counts as an explicit credential and is called for every request; `getAuthHeaders()` refuses an asynchronous provider, `getAuthHeadersAsync()` (the one `BaseApi` uses) takes either. The failure is at authenticator construction, which precedes the client, so the client is never built with a missing credential. API key and basic take no provider (the key location and `getQueryParams`/`getCookieParams` are synchronous); the OAuth2 and OpenID Connect per-scheme authenticators read their credentials (client id, client secret, username, password, redirect URI) from the scheme's environment variables when they are not passed, through `resolveOAuthCredential`, which also refuses a value with CR, LF or NUL; the explicit argument always wins, and the base OAuth2 and OpenID Connect classes stay explicit-only, so the token URL and scopes are never read from the environment. Tests: `test/credentials.test.mustache`, the three authenticator tests and `test/scheme-authenticators.test.mustache` (precedence, empty and missing for every generated scheme class), `BetterNodeCodegenTest`.
- **F866, `$ref` with a sibling default.** A property that is a `$ref` to an enum with a `default` beside it is initialised from `vendorExtensions.siblingDefault*` (shared `captureRefSiblingDefault`): the field initialiser and the constructor's absent-key fallback use `<Enum>.<Member>`, an explicit value or `null` is kept. Tests: `test/object-serializer.test.mustache` (`a $ref property with a sibling default`, `StockItem.availability`), `BetterNodeCodegenTest`.
- **D208, per-call raw query.** `RequestOptions.rawQuery` (`string`, absent by default) is validated in `BaseApi.checkCallLimits` (a `TypeError` with the canonical message, the value never echoed) and appended verbatim by `BaseApi.appendRawQuery` in `invokeCall` after the encoded query and any API-key query credential, so it reaches buffered, `WithHttpInfo`, stream, SSE and paged calls; a `Link` or next-URL page (`<op>Page` with `pageUrl`) drops it, because the URL is used as given. Tests: `test/api/pet-api.test.mustache` (`bhv misc 083`, `bhv options 800`, `bhv options 801`).
- **D405, undocumented fields and endpoints.** `RequestOptions.rawBody` (`Record<string, unknown>`, absent by default) is checked in `BaseApi.checkRawBody` before anything is built (a `TypeError` with the canonical message for a form, multipart, binary, text, array or scalar body) and merged by `BaseApi.withRawBody` in `invokeCall` into the serialized JSON text: a scanner finds the top-level members, a key named like a documented property has its value text replaced in place, any other key is appended in map order, so the documented properties keep their bytes; a call with no body gets `JSON.stringify` of the map and keeps `Content-Type: application/json`; an empty map adds nothing. A paged call repeats it like `headers`. `Client.request(method, path, query?, headers?, body?, options?)` takes the existing `RequestOptions` as its options (its `signal`, `timeout`, `maxRetries`, `headers`, `rawQuery`, `rawBody` and `credentialOrigins` all apply; to an absolute URL on another origin than the base URL or one of `credentialOrigins` it passes `NO_AUTH`, D950) and goes through `invokeApiForResult` of the private `UndocumentedApi` (a `BaseApi` subclass held in a `#` field, so it is not one of the client's API groups and adds no member to the API snapshot beyond `request`) with the client-level authenticator, the operation id `request` and the path as the URL template, then decodes the body with `ObjectSerializer.parseJson` when the content type is JSON and the body is not empty. `ClientInterface` does not gain `request`, so a hand-written fake keeps compiling. Tests: `test/api/pet-api.test.mustache` (`bhv options 802` to `options 805`) and `test/client.test.mustache` (`bhv options 806` to `options 813`).
- **D207, an empty body crosses an https to http redirect.** The downgrade guard of `AbstractApiClient` refuses only a non-empty body (`isEmptyBody`: absent, `''`, zero bytes, or a `BodySource` of length 0). Tests: `test/default-api-client-unit.test.mustache` (`bhv misc 173`), `test/base-api.test.mustache` (`bhv retries 032` through `BaseApi` and the real transport, `bhv retries 045`), `test/api/pet-api.test.mustache` (`bhv misc 217`).
- **F827, every operation takes per-call settings (adopted without minting).** The shared `mintsOptionsForEveryOperation()` stays `false` for node. The per-call `timeout`, `maxRetries` and `headers` live on the trailing `RequestOptions` argument that every operation already takes, so an operation with no parameters and no security needs no Options type to carry them; minting an empty one would only add a second place to put the same settings. Test: `test/api/pet-api.test.mustache` (an operation without an Options object takes the per-call settings), `test/base-api.test.mustache`.
- **F1082, `format: date`.** A date is a plain `YYYY-MM-DD` string in models, options and parameters (`typeMapping` `date` is `string`). `plainDate` (exported from `object-serializer`, imported by a model that has a date field) validates a real calendar day and reads a `Date` as its UTC date; the decode check of the model, `ValueSerializer.stringifyDate` and the `plainDate` leaf of `deserializeLeaf` use it, a date-time string is refused. Parameters (and arrays of them) are typed `string | Date` in the operation signatures and the options objects (`dateInputType`); model fields are `string`. `format: date-time` stays `Date`. Tests: `test/object-serializer.test.mustache` (`format: date`), `test/value-serializer.test.mustache`, `BetterNodeCodegenTest` (a spec with a date model, because the petstore fixture has no `format: date` model field).
- **F894, package metadata.** `PackageOptions` (D1064) reads `repositoryUrl`, `homepageUrl`, `authors`, `license` (the SPDX id; `licenseId` wins when both are set), `documentationUrl` and `issueTrackerUrl`. `package.json` gets `author`, `homepage`, `repository` and `bugs` (JSON-escaped through the `*Json` properties), the README `Package` section lists them. The options are declared in the node generator class because the shared plumbing is in `AbstractBetterCodegen`; see the shared needs below.
- **F308, integer enum members.** `Priority.Number1` instead of `NUMBER_1`, the casing of the string members (`BetterNodeCodegen.toEnumVarName`). Tests: `BetterNodeCodegenTest`, the object-serializer and store-api tests.
- **F390, non-finite doubles.** A `format: double` or `float` field rejects a value that is not finite (`1e400` decodes to `Infinity` in `JSON.parse`): the decode check of the model throws, and the new `double` leaf of `deserializeLeaf` does the same for array and map items. A `type: number` without a format is an arbitrary-precision `Decimal` and keeps its text. Tests: `test/object-serializer.test.mustache` (`format: double decode`, the canonical #4 block).
- **F834, F835, F836, F837, F828, F889.** README sections: optional versus nullable, unknown enum and discriminator values, repeated response headers joined with `", "`, a binary response is a stream (see the Streaming section), `Configuration` and `TransportOptions` stay separate, plus response compression, logging and versioning. SKILLS.md has the per-call options, credentials and model copy.

### Already satisfied or forced

- **F1062** (several 2xx responses): `apis.mustache` already decodes by the actual status code (`hasMultiple2xx`); `test/api/store-api.test.mustache` covers the 200 and 201 bodies.
- **F878** (typed variant constructors and accessors): the accessors are implemented (2026-11-17): a discriminated `oneOf` wrapper and a non-discriminated `anyOf` composite have `isX()` and `asX()` (the variant, or `null`) for each model variant, beside `getActualInstance()` and `getMatchedInstances()`. Test: `test/composed-schema.test.mustache`. The per-variant constructors stay forced: the wrapper constructor takes the typed union, so the type system narrows and there is no constructor-per-variant to add.
- **F1087** (runtime floor): `engines.node` is `>=22`, the oldest Node.js release that is not end-of-life.
- **F1160** (`ApiResult.headers` is a defensive frozen copy): `test/base-api.test.mustache` (`the headers are a frozen copy of the response map`) mutates the transport map afterwards and the frozen result; the work list entry looked in `api-result.test.mustache`, which tests only the type.
- **F1151** (a caller-supplied upload is never closed): forced. An upload is a `Uint8Array` or `Blob`, never a stream or a file handle; `test/default-api-client-unit.test.mustache` (`a Blob sent as a multipart part or as the whole body is still readable afterwards`) proves the SDK leaves the caller's value intact.
- **F1182** (`ExplodedObject` naming): node already exposes `entries`, the canonical name; dart renames `pairs` in its own worktree.
- **F879, F877, F1178, F878 (go)**: go and java only.

### Needing a shared file

- A `format: date` model field in the petstore or probe spec, so the date model path is generated and type-checked in all twelve goldens (node tests it through an inline spec in `BetterNodeCodegenTest`).

## Gate lessons (what broke the gate and how to avoid it)

- Generated code is verified only by the Docker specs. Run `etc/ci-local.sh check Node` before every push, and run the whole set (Client, Build, Linting, TypeCheck, Formatting), never only `NodeClientSpec`: that alone hid import bugs that CI later found.
- Read the generated file, not the log. A "prettier exit 2" or a `.prettierrc` failure was a syntax error in one generated file. Cheapest check: `node --check <file>` or `npx tsc --noEmit` inside the generated SDK.
- Strings with apostrophes: never emit `'Missing the required parameter 'pet' ...'` (6 sites). Use a double-quoted literal or `quoteSingle`; `node --check` catches it.
- tsc strict: stubs and fixtures need real return types (no implicit `any`, `TS7006` on test callbacks such as `trace-context-util.test.ts`). Give every callback parameter an explicit type. Check with `npx tsc --noEmit --strict` on `src/` and `test/`.
- tsc strict: `Set` versus array mismatches (`uniqueItems`) and `null` versus `string | undefined` fail; a literal union (`ParameterLocation`) rejects new members like `"cookie"`; `Uint8Array[]` needs a cast; branded types (`SetPetAvatarThumbnailRequest`) reject plain `string` fixtures. Prefer const objects with a derived union over `enum`, and keep the union and the object in sync.
- Relative imports need the `{{importFileExtension}}` suffix. Paths built in Java (`BetterNodeCodegen`) must follow the same naming as the templates: after any file rename or kebab/snake change, run `tsc --noEmit` and grep the `*.java` path builders, because the template sweep never sees them. Clean stale generated dirs (`git clean -n`) after renaming, or tsc reports thousands of bogus errors.
- Renamed schemas: `Error` becomes `ModelError`, `Result` becomes `ModelResult`. Every `$ref` property type, import, `getSchemaType` result and `@Type(() => X)` must use the renamed name, or tsc, eslint (unused import) and jest all fail. Fix it in the codegen, not per template. Referenced enums report `isEnum == false`, so `{{^isEnum}}` must not emit `@Type(() => Enum)` (circular-import crash).
- Wire names: serialize with the wire name (`baseName`), not the TS property name, and assert it in `NodeClientSpec` against the mock server. A changed contract updates its test in the same commit.
- ESLint (`NodeLintingSpec`): `no-empty` rejects comment-only `catch` blocks; chain `{ cause: e }` instead of swallowing. Remove unused or duplicate imports after merges. The lint job must run `eslint`, not only `prettier --write`. Regexes with control characters use character classes (`/[\r\n\x00]/`).
- Prettier: run `npx prettier --check .` on the generated output; fix the template, never the golden. A killed regeneration leaves half-formatted goldens: `git checkout -- <goldens>` and rerun cleanly.
- No `//` comments in templates: `NodeFormattingSpec` rejects `^\s*//($|[^/])`; use block comments. Check: `grep -rnE '^\s*//([^/]|$)' src/main/resources/templates/node`. A Mustache `{{! }}` comment ends at the first `}}`, so never put `{{x}}` inside one.
- Jest cross-realm errors: `instanceof Error` and `toThrow(SomeError)` fail when the error comes from another realm (undici, the ESM and CJS copies of a package). Assert on `name`, `code` and `message`, and load libraries (OpenTelemetry) the same way the SDK does. Do not assert an absent User-Agent header; undici injects one.
- When a test fails, check the test first (time margins, fake headers, `.000` formats) before changing the generator. Cover a fix in `BetterNodeCodegenTest` plus the existing node test templates, never a new file.
- Docker hygiene: check `docker ps -q | wc -l` before each run and clear leaked containers above about 20; run at most three languages at once.

## Decisions of 2026-11-17, round 4

### One optional credential per security scheme
Rule: the client takes one optional credential per distinct security scheme, named after the scheme, as `ClientCredentials` (`{ authenticator?, <schemeParam>?: Authenticator }`) in place of the single authenticator: `new Client({ petStoreBearer: bearer })`, with the transport and client options after it as before. The shared generator supplies `clientSchemes` (`schemeId`, `paramName`, `className`) for the client and, per operation, `vendorExtensions.op.securitySchemeOrder` and `hasSecuritySchemes`. An API class takes the credentials as a fourth `schemeAuthenticators` argument (a record keyed by the scheme's name in the spec); each operation passes `this.resolveSchemeAuth([...its schemes in its own order])` to `invokeApiForResult`, and `BaseApi` returns the credential of the first scheme the client holds. When none is held the operation uses the client-level `authenticator`, and with none of that it sends no credential; `security: []` still passes `NO_AUTH`. The base URL comes from the first credential given, `authenticator` first, and a client with no credential throws `TypeError('At least one credential is required')`. Every credential that is HTTP aware gets the shared `ApiClient`. There is no per-call authenticator: `injectAuthFieldContext` gives no Options interface an `auth` field, an operation with no query, header, form or cookie parameter gets no Options file (`completeOptions` returns null) and no `options` argument, and security adds no argument to the signature.
Why: an operation that needs Basic must never put an API key into a URL because the client was built for the API key; the owner chose the per-scheme client over a per-call override.
Where: `client.mustache`, `base_api.mustache`, `api/apis.mustache`, `api/options.mustache`, `BetterNodeCodegen` (`populateRequestWrapper`, `injectAuthFieldContext`, `completeOptions`).
Test: `test/api/pet-api.test.mustache` (`credentials per security scheme`), `test/client.test.mustache`, `test/base-api.test.mustache` (`BaseApi scheme credentials`), `BetterNodeCodegenTest`.

### Cookie values are raw or refused
Rule: an operation cookie value is sent exactly as given when every character is an RFC 6265 cookie-octet (`%x21 / %x23-2B / %x2D-3A / %x3C-5B / %x5D-7E`); any other character throws a `TypeError` before anything is sent (`Cookie value for '<name>' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it`), so the caller pre-encodes. A `content` cookie is serialised and percent-encoded by the SDK, so it always passes. The check was already there; the message and the tests are new.
Where: `api/apis.mustache`. Test: `test/api/pet-api.test.mustache` (`deletePet sends the cookie value ... exactly as given`, `deletePet refuses the cookie value ... before sending`).

### Closing is graceful and idempotent
Rule: `close()` marks the client closed at once and returns without waiting. A request already running finishes; the transport the SDK created (the undici dispatcher, closed with `dispatcher.close()`, not `destroy()`) is released when the last running request completes, or at once when none is running, and only once. A request issued after `close()` fails with the one error `ApiClient has been closed and can no longer send requests`. A caller-supplied `fetch` is never called or closed. A second `close()` is a no-op. Cancellation is per request, through its `signal`. A request counts as running from the moment it reaches the transport, so an operation still waiting for an authenticator's token when `close()` is called, and a replayed request after a 401, fail with the closed error.
Where: `abstract_api_client.mustache` (`inFlight`, `releaseTransportOnce`, `releaseTransport`), `default_api_client.mustache`, `client.mustache`.
Test: `test/default-api-client-unit.test.mustache` (`graceful close`), `test/client.test.mustache` (`closing`).

### No validation at construction
Rule: a model constructor assigns, applies defaults and never throws, whatever it is given (wrong types, an unknown enum string, missing required fields). Every check and coercion that used to run there moved to the instance method `__validate()` (required fields, primitive types, int32 range, finite doubles, UUID, URI, date, time, duration, base64, `uniqueItems` to a `Set`, enum membership), which `ObjectSerializer.deserialize` runs (`validateDecoded`) on the root model, on every nested model, and on each candidate variant of a `oneOf` or `anyOf`. A subclass calls `super.__validate()` first. Coercions assign through `Object.assign` because the fields are `readonly`. An unknown enum string fails loudly at decode with `SerializationException` and the allowed values.
Where: `models/model.mustache`, `object_serializer.mustache` (`validateDecoded`, `revalidateNestedValue`).
Test: `test/object-serializer.test.mustache` (`validation happens at decode, never at construction`), `BetterNodeCodegenTest` (`theConstructorValidatesNothingAndTheDecodeCheckDoes`).

### Surface rules after round 4
The transitional F830 rows for node are gone (the conditions are met). The idiom differences that remain: the trailing `requestOptions` in the optional-parameter list, no Options interface for an operation without parameters of its own, the `ClientCredentials` type and the credentials constructor shape, the `schemeAuthenticators` argument of an API class, and the absent per-call `auth` member (dropped by the other languages in their own adopt branches). F1085 (private keys in the shared fixture) is a shared change and is not done here.

- Trace context from the caller (#136): `injectTraceContext` reads `context.active()`; async context follows `await` when the application registers an async-local-storage context manager (`context.with(ctx, fn)`) (D95).

- **F15 (typed `additionalProperties`, #103).** The getter is `Record<string, V>`; the class index signature stays `unknown` (a declared `Date` property is not assignable to `string`). The model carries `__decodeAdditionalProperties`, which runs `ObjectSerializer.deserializeMap` with the element decoder of the value type (`deserialize_arg`, now with `string` and `byte` leaves), and `reattachAdditionalProperties` calls it.

## Streaming: binary responses (capability 1 of #114, D118 to D122)

### The transport returns an unread body
Rule: the optional `ApiClient.sendStreaming(method, url, headers, body, options?)` resolves to an `ApiStreamResponse` (status, lower-cased headers, the open `ReadableStream<Uint8Array>` body, `readBounded(maxBytes)`, `close()`, a `toString()` of the status only). It is optional on the interface, so an injected `ApiClient` keeps working for buffered calls; `BaseApi` fails a stream call on a transport without it with a `TypeError` whose message is `<transport class name> cannot stream: it does not implement sendStreaming, ...`, and never falls back to buffering. A non-2xx response is returned like any other (open body), as `sendRequest` returns it; `BaseApi` reads up to 64 KiB of it, closes it and raises the typed error with the operation's error schemas, because the schemas live there.
Where: `api_client.mustache` (`SendStreamingOptions`), `api_stream_response.mustache`, `base_api.mustache` (`invokeApiForStream` and `invokeApiForResult` share `invokeCall`, so the hook, the headers, the authentication and the 401 replay are the buffered code), `abstract_api_client.mustache`.
Test: `test/default-api-client-unit.test.mustache` (`bhv streaming 001` and the rest), `test/base-api.test.mustache` (`BaseApi binary streams`: 008, 017, 018, 030), `test/client.test.mustache` (021), `test/api/pet-api.test.mustache` (009).

### One header phase for both paths
Rule: `AbstractApiClient.fetchHeaderPhase` merges the headers, builds the request and runs the redirect loop up to the accepted headers of the final hop; the buffered `sendOnce` then reads the body, `streamAttempt` wraps it. `withRetries` is the one retry loop of both: a retryable response of a stream call is released (its body cancelled) before the wait. The buffered path is behaviourally unchanged. The streaming `timeout` is a `HeaderDeadline` (an `AbortController` and a timer) that `stop()` disarms when the headers are accepted, since an `AbortSignal.timeout` cannot be disarmed and would end the body; it aborts with a `TimeoutError`, so the shared classification gives `NetworkTimeoutException`.
Where: `abstract_api_client.mustache`.
Test: every existing `default-api-client-unit` row, `bhv streaming 010`, `014`, `016`.

### The body: idle timeout, truncation, cancellation
Rule: `streamBody` wraps the fetch body in a `ReadableStream` with a high-water mark of 0 (nothing is read ahead). Each read arms a timer for `TransportOptions.idleTimeout` (milliseconds, default 60000, `0` or `null` stores `null` and disables it) and disarms it on return; expiry aborts the request and the read raises `NetworkTimeoutException`. A failed read is mapped by `streamFailure`: `StreamException` (reset or truncation, a `NetworkException` with status 0), `NetworkTimeoutException` (idle, or a timeout the fetch layer reports), the caller's own abort reason (a cancellation, never a timeout), `ApiException` with the real status and the cause (a decode failure), or the plain closed-client `Error`. The SDK also counts the bytes of a body without `Content-Encoding` against its `Content-Length`, because a fetch implementation may end such a body cleanly. `cancel()` aborts the connection instead of draining it; end of body releases the connection. Limit: undici reads a reset after the headers of a `Connection: close` response as the end of that body (it treats the close as the end of an unframed body), so a reset in a chunked response from such a server is not detectable; a `Content-Length` body is checked by the byte count.
Where: `abstract_api_client.mustache`, `transport_options.mustache`, `errors/stream-error.mustache`.
Test: `test/default-api-client-unit.test.mustache` (`bhv streaming 011`, `012`, `013`, `015`, `019`, `020`, `031`, `032`, `033`).

### Closing the client cancels open streams
Rule: a stream counts as an in-flight request until it ends, fails or is closed (`StreamLife`). `close()` marks the client closed, aborts every open stream (each frees its count, the last one releases the dispatcher) and returns; requests in flight that are not streams finish as before. A stream whose headers arrive after `close()` is closed and raises the closed-client error. The next read of a cancelled stream raises `Error("ApiClient has been closed and can no longer send requests")`.
Where: `abstract_api_client.mustache` (`openStreams`, `close`), `client.mustache`.
Test: `test/client.test.mustache` (`bhv streaming 021`).

### Binary operations return `ByteStream`
Rule: `BetterNodeCodegen.printStreamReturn` sets `streamsBinary` on `vendorExtensions.op` and rewrites `returnType` to `ByteStream` for an operation whose `streamKind` is `binary`, so every template (operation, interface, docs, `WithHttpInfo`) says `ByteStream` and `api/apis.mustache` calls `invokeApiForStream` (no deserializer and no return kind). `ByteStream` extends the Web `ReadableStream<Uint8Array>` (`statusCode`, frozen lower-cased `headers`, `readAll(): Promise<Uint8Array>` that reads everything and closes, an idempotent `close()`, a `toString()` of status and bytes delivered); `ApiResult<ByteStream>` has an empty `rawBody`. A read after `close()` raises `Error("ByteStream has been closed")`. `AbstractBetterCodegen.postProcessSupportingFileData` hands the README and SKILLS the first such operation (`binaryStreamOperation`) for the Streaming example, which takes the operation's arguments as `...args: Parameters<...>` so it compiles whatever they are. An injected transport without `sendStreaming` makes a binary operation fail with the unsupported error: this is the accepted breaking edge of D119.
Where: `BetterNodeCodegen`, `api/apis.mustache`, `byte_stream.mustache`, `readme.mustache`, `skills.mustache`, `index.mustache`.
Test: golden `test/api/pet-api.test.ts` (`bhv streaming 009`, the existing avatar, document and photo rows now close their stream), `bhv streaming 029` in `default-api-client-unit`.

## Streaming: JSON Lines and server-sent events (capability 2 of #114, D120 to D122, D125)

### The stream method and the types
Rule: an operation with `streamOnly` (decorators `streamsSse` or `streamsJsonLines`, set by `BetterNodeCodegen.printStreamReturn`) has no buffered method and no `WithHttpInfo` variant in the class, the interface or the client facade; `api/apis.mustache` emits `<op>Stream(...fields, streamOptions?)` returning `Promise<JsonLinesStream<T>>` or `Promise<SseStream<T>>` (`T` is `streamItem`: the schema type, or `string` for a plain payload) and the `api/operation_prelude.mustache` partial builds the path, query, headers and options exactly as the buffered method does. The trailing argument is `StreamOptions`, which extends `RequestOptions`, so a stream method takes one trailing object. `ServerSentEvent<T>` is a readonly interface. `event-stream.ts` holds `LineReader` (CRLF, LF, CR with a skip-LF flag and no look-ahead, a cut-off last line reported through `terminated`, UTF-8 through `TextDecoder`, BOM dropped, `TooLongError` past the limit), `SseParser` and the pure `reconnectWaitMillis`. A `null` unit of a JSON Lines line, a JSON sequence record or a multipart part is refused in `JsonLinesStream.decodeItem`, whatever the item schema says, with the stream's serialization error.
Where: `event_stream.mustache`, `server_sent_event.mustache`, `stream_options.mustache`, `json_lines_stream.mustache`, `sse_stream.mustache`, `base_api.mustache` (`invokeApiForJsonLines`, `invokeApiForSse`), `api/*.mustache`, `BetterNodeCodegen`.
Test: `test/event-stream.test.mustache` (the one mirror file: `streaming 002` to `005` and the parser and engine rows of `sse`), `test/default-api-client-unit.test.mustache` (`streaming 006`, `007`, `sse 007`, `015`, `018` over the raw server), `test/base-api.test.mustache` (`BaseApi event streams`: `streaming 028`, `sse 006`, `012`, `013`, `020`).

### Idempotency key (D450)
Rule: `TransportOptions.idempotencyHeader` (builder `idempotencyHeader(name)`, optional constructor key, default `null`) is an HTTP token or a `TypeError` (`Invalid idempotencyHeader: must be a valid HTTP header name (got '...')`) from the setter and the constructor. `BaseApi.invokeCall` asks the `@internal` `AbstractApiClient.idempotencyHeaders(method)` once per call, right before the call hook starts, and puts the result in the one header map every send of the call shares, so the retries, the redirect hops and the 401 replay repeat it, while `X-Request-ID` is still made per attempt in `fetchHeadersOnce`. A header of that name in the configuration defaults, the per-call headers or the transport defaults wins, whatever its case. The cross-origin strip (`isCredentialHeader`) exempts the named header from the word rule only, because the usual name contains `key`; the fixed credential names are still dropped. A caller's own `ApiClient` carries no `TransportOptions`, so it gets no key. Each reconnect of an `SseStream` is a new call with a new key.
Where: `transport_options`, `abstract_api_client`, `base_api`.
Test: `test/base-api.test.mustache` (retries066 to retries068), `test/transport-options.test.mustache` (retries069).

### Request controls (D960 to D966)
Rule: each operation has one private `#<operation>Call` method that checks the arguments and returns an `OperationCall`; the `WithHttpInfo` method, `<operation>AsRequest`, `<operation>WithStreamingResponse`, the stream method and the page fetch all call it, so a prelude is never written twice. `atRequestUrl` applies `requestUrl` at its end, and `credentialAllowed` decides whether the credential may go to that URL. A page after the first clears the URL with `pageOptions` or replaces it with `followPage`. `prepareCall` (URL, headers, credential) and `prepareBody` (serialization, gzip) build the first attempt; `invokeForRequest` stops there and `invokeCall` runs the hook between the two, so both share every rule of a real call. The positional `invokeApi...` methods are protected members of exported classes, so they stay and only describe an `OperationCall`.
Why: the retry loop of this SDK is `withRetries` in the transport, not the base API. So `SendRequestOptions` carries `attemptHeader`, whose value the loop writes at each retry, and `plainBody`, which the loop calls once on a 415 and which makes the base API send the plain body in a later replay too. `asSingleBody` is static because a built multipart request needs its boundary before a transport is involved. A copy of a `BodySource` shares its `state`, so a single-use stream is spent for all of its copies.
Where: `api/operation_request`, `api/operation_streaming_response`, `built_request`, `api_client`, `base_api`, `abstract_api_client`, `body_source`, `bytes`, `transport_options`.
Test: `test/api/pet-api.test.mustache` (operations960 to 963, options960 to 964, streaming960 and 961), `test/base-api.test.mustache` (retries960 and 961, transport960 to 962, with both transports), `test/paginator.test.mustache` (pagination960), `test/transport-options.test.mustache` (retries962).

### Retry notification (D451)
Rule: `CallObserver.retry?(info: RetryInfo)` is an optional method, so an observer written before it still satisfies the interface. `RetryInfo` is an interface of `attempt`, `delay` (`Temporal.Duration`, as `CallOutcome.duration`), `statusCode` and `error`. The retry loop is in the transport, so `SendRequestOptions` has an optional `onRetry`, which `BaseApi` passes only when the observer has a `retry`; `AbstractApiClient.withRetries` calls it after the budget check and before the wait, and `BaseApi.notifyRetry` swallows what the observer throws. The attempts of the replay after a 401 count from 1 again. The API surface extractor does not list optional methods (`ApiClient.sendStreaming` is missing too), so `CallObserver.retry` is not in the snapshot.
Where: `call_hook`, `api_client`, `abstract_api_client`, `base_api`.
Test: `test/base-api.test.mustache` (hooks026 to hooks028).

### The logging call hook (D1123)

`logging_call_hook.mustache` emits `createLoggingCallHook(logger?)` and the `CallLogger` interface that `console` satisfies. It is in the main entry point, because it imports no package.

### Default query, retry decision and retry switch (D1100 to D1103)
Rule (D1100): `BaseApi.withDefaultQuery` appends the defaults after the query of the call and before `appendRawQuery`, so before the Digest answer is computed; `presentQuery` drops the null values for it and for `request`. Rule (D1101): `shouldRetry` is a member of `RequestOptions` and travels to the transport as an optional member of `SendRequestOptions`; `AbstractApiClient.withRetries` asks it after the budget check and before `onRetry`, and a held response is released when it throws. Rule (D1102): `NodeOperationBlocks` prints `{ ...requestOptions, maxRetries: 0 }`. Rule (D1103): Node has no `match` method on a union.
Test: `test/api/pet-api`, `test/client`, `test/configuration` (options970 to options973), `test/default-api-client-unit`, `test/api/store-api` (retries971 to retries977).

### Path of a decode failure (D452)
Rule: `src/decode-path.ts` (not in the barrel) keeps the path of a thrown error in a `WeakMap`; each reader that goes into a value adds its step when the error passes it (`readAt`, `checkItems`, `checkValues`, `invalidField`), and `decodeFailure` writes the text where an `ObjectSerializer` method hands the error out, from the text without a path, so a decode inside a decode never writes two paths. class-transformer gives a field decoder the object that holds the field and not its place, so `readField` records the object and `readTree` looks up its place in the wire value, only when a decode failed. A model calls the helpers itself: `NodeModelDescriptor.pathSteps` names the ones it imports. The `uniqueItems` Set is built last in `__validate()`, because an index taken from a Set skips repeated elements. A missing required property, a missing or unknown discriminator and an unknown extra property are reported at the model that should hold them, an explicit null for a required property at the property, a union with no matching variant at the union, and a map key of digits is a name.
Rule: a container with a map of models in it, at any depth, is decoded by `deserializeMap` and `deserializeArray` through `decodeWithSource` (`containerDecoders`, `NodeModelDescriptor.holdsMapOfModels`). `@Type` made class-transformer read the map as one model and drop its keys, so `PlanShelvesRequest.slots` decoded to an empty map and nested maps stayed raw objects. A container that allows a null inside keeps the old path, because the container decoders refuse a null.
Limits: a null element in a list of models of a model field, and an array where a whole-body object model belongs, are still accepted, so they raise nothing that could carry a path.
Where: `decode_path`, `object_serializer`, `models/model`, `NodeModelDescriptor`, `NodeModelBlocks`.
Test: `test/object-serializer.test.mustache` (errors206 to errors208, serializationobject229).

### The engine
Rule: `SseStream.open` sends the first request (its failure is raised from the operation method) and checks the answer; each reconnect is `opener(lastEventId)`, which `BaseApi` implements as a fresh `invokeCall` (so the headers and the credential are built again and the call hook runs again) with `Last-Event-ID` added only when the id is not empty. `Cache-Control: no-cache` and `Accept-Encoding: identity` are added unless the caller, the request options or the default headers set them. A lost connection is a clean end, a `NetworkException` (a `StreamException`, an idle `NetworkTimeoutException`) or, on a reconnect, a 408, 429 or 5xx status; it counts one consecutive failure, reset by an event; a clean end that exhausts the budget raises a `StreamException`. The wait is the server `retry` value, else `Retry-After`, else the delay doubling to 30 s less up to 25% jitter; the wait ends early when the stream is closed or the call is cancelled. A cancellation (the caller's abort reason) and the closed-client `Error` are not network errors, so they are raised and never reconnected. An event named `error` raises `ApiException` with the real status and the data as the body; the terminator comes from the generator option `sseTerminator`; the SSE content type is checked on every connection and a mismatch is a `SerializationException`.
Where: `sse_stream.mustache`, `base_api.mustache`.
Test: `test/event-stream.test.mustache`, `test/base-api.test.mustache`.

### Compressed JSON Lines
Rule: no exception is needed for `streaming006` and `007`: undici's `fetch` decodes `Content-Encoding` incrementally as the body arrives, so the first item is delivered before the body ends, and a corrupt gzip body fails the read with a zlib error code that the SDK raises as `ApiException` with the real status and the decoder error as its cause, without a retry.
Where: `abstract_api_client.mustache` (`streamFailure`, `isDecodeFailure`).
Test: `test/default-api-client-unit.test.mustache` (`bhv streaming 006`, `007`).

## Streaming: uploads (capability 3 of #114, D121 item 6)

### `BodySource` is the body type of a raw binary request
Rule: `BodySource` (`body_source.mustache`, a class exported from the package, no `node:` import at load) has the replayable constructors `of(bytes)` (copied, length known), `ofFile(path)` (size read when opened, reopened per send, needs `node:fs`) and `fromFactory(factory, length?)` (a function that returns a fresh `Readable`, Web `ReadableStream` or async iterable, possibly in a promise), and the single-use `once(stream, length?)`; `replayable`, `length`, `open()` (public, for a custom transport; it returns `OpenedBody` with `content` (bytes, or a pull-based `ReadableStream` with a high-water mark of 0), `length` and an idempotent `close()`) and a `toString()` of kind and length only. A single-use body opens once; its `close()` never closes the caller's stream (an async iterator is never asked to `return()`, a Web stream only releases its lock), while a stream opened from a file or a factory is closed with the opening. `DecidedBody.retypeStreamedUpload` runs before the request wrapper is built and sets the body parameter type to `BodySource` when the operation's request body is binary and not multipart or form (`hasBinaryUpload` adds the import), so the operation, `WithHttpInfo` and the interface all say `BodySource`. `BaseApi.serializeBody` hands a `BodySource` to the transport under any selected content type; it is replayable for the 401 replay only when `replayable`.
Where: `BetterNodeCodegen`, `body_source.mustache`, `api/apis.mustache`, `base_api.mustache`, `api_client.mustache`, `index.mustache`.
Test: golden `test/api/pet-api.test.ts` (the avatar rows `bhv operations 070`, `071`, `072`, `073`, `076`), `test/base-api.test.ts` (`bhv operations 071`).

### The transport sends it as it is read
Rule: `AbstractApiClient.fetchHeaderPhase` opens the `BodySource` and hands fetch the bytes, or the stream with `duplex: 'half'`; a known length sets `Content-Length` (replacing a caller's), an unknown one removes it so undici sends the body chunked. Every opening is recorded and closed when the header phase ends (`fetchHeadersOnce` collects, `fetchHeaderPhase` releases in a `finally`). `withRetries` treats a single-use body as spent: no retry for a 5xx, a 429 or a network error, so the original response or failure is returned unchanged, and a `BodySource` is not mistaken for a multipart object. A 307 or 308 (and a 301 or 302 that keeps a non-POST body) with a single-use body raises `ApiException` with the redirect status and `Refusing to replay a streamed request body`; a replayable body is opened again for the next hop; the body is never buffered. A multipart body is a `BodySource` built by `BodySource.composed` from the framing bytes and the file parts, so its file parts are read as they are sent; it is replayable exactly when every file part is, and `Content-Length` is set when every part's length is known. The byte and string branches are unchanged.
Where: `abstract_api_client.mustache`.
Test: `test/default-api-client-unit.test.mustache` (`bhv streaming 023` to `027` in the `DefaultApiClient uploads` suite over the raw server, `bhv retries 032`).

### An event stream request with a single-use body never reconnects
Rule: `SseStream.open` takes `singleUseBody` after `hasBody`; when it is true `maxReconnects` is 0 whatever the options say. `invokeApiForSse` passes `body instanceof BodySource && !body.replayable`.
Where: `sse_stream.mustache`, `base_api.mustache`.
Test: `test/event-stream.test.mustache` (`bhv sse 016`).

## Pagination (#163, D123, D124)

### The detector is shared, the Node templates only render it
Rule: `AbstractBetterCodegen.populatePaginationDecorators` computes `vendorExtensions.op.pagination` (`style`, `isToken`, `isId`, `isOffset`, `isPage`, `isLink`, `isBody`, `isUrlPaged` (a next URL in the header or the body), `hasHasMore`, `hasMorePropertyName`, `nextUrlPropertyName`, `source`, `requestParam`, `requestParamName`, `cursorType`, `responseProperty`, `responsePropertyName`, `itemsProperty`, `itemsPropertyName`, `itemsFromBody`, `itemType`, `itemModel`) and `hasPagesMethod`/`pagesMethodName`; `BetterNodeCodegen.printPagination` adds `paginatorType` (`Paginator<Item, Cursor>`, cursor `never` for a list that follows a next URL, `isUrlPaged`), `hasPagedOperation` (the `Paginator` import) and `addPagedItemImports` imports the item model, which no other signature names. The options entry of `requestWrapperFields` carries `isOptions`, so the Pages method can replace the options argument with `{ ...options, <cursor>: cursor }`. Model properties keep the spec's names, so the templates read `page.<propertyName>`.
Where: `AbstractBetterCodegen`, `BetterNodeCodegen`, `api/apis.mustache`.
Test: `OperationDecoratorTest`.

### `Paginator<T, C>`, `Page<T, C>`, `PaginationException`
Rule: `Paginator` (`paginator.mustache`) is a class implementing `AsyncIterable<T>` with `items()` and `pages()`; `ofCursor(start, fetch, items, next, hasMore, path)` (token and id cursors, #784), `ofOffset(start, fetch, items, hasMore, path)`, `ofPage(start, fetch, items, hasMore, path)`, `ofLink(baseUrl, fetch, items, path)` and `ofNextUrl(baseUrl, fetch, items, next, path)` are the `@internal` factories (D1031) the generated `...Pages` methods call. An offset list sends the offset past the items it received and a page-number list sends the page after the one it asked for; both end on an empty page or when a declared `has_more` is false, and the value they compute always moves forward, so the repeated-cursor check is the same as for a token. A next URL list reads the URL from the body and shares the origin check of a `Link` list. Both views are async generators over a source built on every call, so nothing is read before the first `next()`, one request is made per page, there is no read-ahead and a second loop starts again. An end is an absent, `null` or empty cursor, or no `rel="next"`. A cursor equal to the one just sent (or a `Link` to the page just read, or a foreign origin) is held back: the page it arrived with is delivered and the next read raises `PaginationException`. Any failure of a fetch ends the iteration. `Page` is an interface (`items` frozen, `nextCursor`, `result`). `PaginationException` (`errors/pagination-error.mustache`) extends the root error directly and carries `requestPath` without the query.
Where: `paginator.mustache`, `link_header.mustache`, `errors/pagination-error.mustache`, `index.mustache`.
Test: `test/paginator.test.mustache` (`bhv pagination 001` to `035`).

### Each page is an ordinary call; a `Link` page replaces the path
Rule: a token page calls `<op>WithHttpInfo({ ...options, cursor }, requestOptions)`, so retries, timeouts, redirects, authentication, redaction and per-call options apply to every page. A `Link` operation's `WithHttpInfo` delegates to a private `<op>Page(...args, pageUrl?)` whose body is the buffered call; when `pageUrl` is set it replaces the path and clears the query, and `invokeCall` joins an authentication query to a URL that already has one with `&`. The origin of a next URL is checked against `config.baseUrl`; an operation with a server of its own is not paged.
Where: `api/apis.mustache`, `base_api.mustache`, `paginator.mustache`.
Test: `test/paginator.test.mustache` (`bhv pagination 004`, `005`, `006`, `007`, `008`, `023`, `027`, `029`).

- **D190 (security scheme 3.2 fields).** `auth/scheme_authenticator.mustache` adds a plain sentence to the doc comment of a scheme marked `deprecated: true` (`schemeDeprecated`; never a deprecation attribute) and exposes a declared `oauth2MetadataUrl` as `static readonly METADATA_URL` (`oauth2MetadataUrlLiteral`, escaped in `renderSchemeAuthenticator`). Test: `test/scheme-authenticators.test.mustache` (`bhv authscheme 700`).
- **D191 (device authorization flow).** `auth/oauth/oauth2_device_authorization_authenticator.mustache` holds the authenticator and the `DeviceAuthorization` interface (both exported from `index.mustache`); the device request goes through the `@internal` `OAuth2TokenManager.postForm` (shared with the token request) and the poll through `exchange`; the private `sleep`/`now` fields are the test seam. `recordDeviceAuthorizationScheme` feeds `deviceAuthorizationSchemes` to the test. Test: `test/oauth2-token-manager.test.mustache` (bhv authoauthtwodevice 700-706).
- **D192 (HTTP Digest).** `auth/digest_authenticator.mustache` holds `DigestAuthenticator` (exported from `index.mustache` under `hasDigestAuth`) and the `ChallengeAuthenticator` contract with its `isChallengeAuthenticator` guard (not exported from the package); `base_api.mustache` adds the answer after the auth headers and replays a 401 whose challenge is accepted once, in `invokeApiForResult` and `sendStreamReplayingOnUnauthorized`, all under `{{#hasDigestAuth}}`. The private `cnonceSource` field is the test seam. A digest scheme is a client scheme like basic (credential selection by scheme). Tests: `test/basic-authenticator.test.mustache` (bhv authdigest 700, 701, 704-706), `test/base-api.test.mustache` (702, 703).

## Alignment with the other SDKs (review of the 72 open items)

- **Credentials (#752, #749, #754, #755, #818).** `ApiKeyAuthenticator` takes a `CredentialProvider` in place of the key; `invokeCall` obtains the authentication headers before it reads the query parameters and cookies, so all three carry the key of the call. An expired token with no refresh token is an `OAuth2TokenException` and nothing is sent. `pollForToken(authorization, { signal })` rejects with the reason of the signal. A negative or malformed interval is 5 seconds and such a lifetime is zero (D403). A per-call `Cookie` header is joined with the cookies of the authenticator, which come last (D404). Test: `langnode185` to `langnode192`, `authoauthtwodevice707`.
- **The replay after a 401 (#822).** `invokeCall` passes the replay the time and the retries the first send left; `AbstractApiClient.callLimits` (`@internal`) gives the transport's own limits and `refreshAuthHeaders` counts the retries. Test: `langnode189`.
- **Texts (#696, #697, #708, #709, #727, #736, #738, #753).** The texts of D402, and `multipart field name must not contain CR, LF, or NUL characters` for a multipart name.
- **Unions (#770, #771, #775).** `ObjectSerializer.assertVariants` refuses an `anyOf` wrapper that holds nothing or a value outside its variants, as for a `oneOf`. Two `anyOf` values are equal when their merged forms are. Test: `langnode194`, `unions045`.
- **Numbers (#694, #802, #806).** A non-finite number in a parameter is a `SerializationException`; `NaN` fails every bound and multiple of the constraint validator (D403). An integer bound above 2^53 is a `bigint` literal, because a comparison of a `number` or `bigint` with it is exact. Test: `langnode196` to `langnode198`.
- **Surface (#783, #787, #788, #789, #810).** A `Page` prints as `Page{items=<n>, statusCode=<status>}`; `SseStream` exposes its `lastEventId`, and no stream exposes a counter or a closed flag (D408, D1032); `readBounded` resolves to an `ApiHttpResponse`; `VERSION` (`version.mustache`) feeds the `User-Agent` and the telemetry scope. Test: `options940`, `langnode203`, `langnode204`.

The metadata fields of `CallInfo` (`tags`, `summary`, `deprecated`, `security`, `extensions`, D1140) are optional, so that code which builds a `CallInfo` of its own keeps compiling; the SDK sets them on every call.
