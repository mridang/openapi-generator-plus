# Node (TypeScript)

The `node-plus` generator produces a TypeScript package built on the Fetch API, with class-transformer driving model decoding. This page covers what the generated package needs, how it maps OpenAPI types, the options the generator accepts, and where Node differs from the other eleven languages. For the type table across all languages see [../types.md](../types.md); for the pipeline see [../how-it-works.md](../how-it-works.md).

## Versions and support policy

The generated `package.json` sets `engines.node` to `>=22`. The package targets ES2024 with `strict: true`, and the TypeScript dependency is `^5.7`. The generator's tests and formatters run in the `node:24` image.

The policy is the oldest Node line that is not end of life. A review of the type mapping (see "Under review") found that Node 22 is that line today, in maintenance until 2027-04-30, so the floor matches the policy for now.

The package runs on Node and on runtimes that have only `fetch`: Deno, Bun, Cloudflare Workers and Vercel Edge. An import map entry named `#transport` selects the HTTP client. On Node it resolves to a client built on `fetch` plus an undici dispatcher, which provides proxy and custom TLS. On other runtimes it resolves to a client that uses only web-standard APIs and throws a `TypeError` at construction if you ask for a proxy, a custom CA or disabled TLS verification.

## Type mapping

| OpenAPI | TypeScript type | Notes |
|---|---|---|
| `integer`, `int32`, `number` with `format: float` or `double`, and an unformatted `integer` | `number` | A JavaScript number is a double, so an integer above 2^53 - 1 is rounded by `JSON.parse`. An unformatted `integer` stays a `number` by decision D252, so it is not exact above 2^53; its default is a number literal (`0`), never a `bigint` literal (`0n`). The generated README documents this. |
| `integer` with `format: int64` | `bigint` | Exact at any value in the int64 range. Decoding reads the number's digits from its source text (the `JSON.parse` reviver, Node 21 and newer); a fraction, a quoted number or a value out of range is refused. Encoding writes a bare JSON number through `JSON.rawJSON`. Decision D252. |
| `number` with no format, `format: decimal` (number- or string-shaped) | `Decimal` from `decimal.js` | Exact arithmetic (`plus`, `times`, `eq`). Decoding builds the value from the source text of the number, which the `JSON.parse` reviver reads (Node 22 floor), never from a double, and keeps every digit and the decimal places it was written with (`12.50` is written back as `12.50`); a value you build or compute is written with the places it needs. Encoding writes plain notation, never an exponent: a bare JSON number through `JSON.rawJSON`, or a JSON string for a `type: string` decimal, which is read from a JSON string holding a plain decimal number only (a bare number or other text is refused). A `format: decimal` parameter is a `Decimal` too (D135), and so is an element of an array or map of decimals and a response body that is one decimal or a list of them, each read from its own source text (#187). Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). The decimal library is always a dependency, whether or not the specification uses `format: decimal` (D204). |
| `boolean` | `boolean` | |
| `string` | `string` | |
| `string` with `format: date` | `string` | A plain `YYYY-MM-DD` string, because a `Date` would carry a time and a zone the wire value never had. |
| `string` with `format: date-time` | `Date` | Millisecond precision. A wire value that is not an RFC 3339 date-time with an offset fails when the response is decoded. |
| `string` with `format: time` | `Temporal.PlainTime` | From `temporal-polyfill`. |
| `string` with `format: duration` | `Temporal.Duration` | From `temporal-polyfill`, the documented fallback: Node has no standard library duration type at the Node 22 floor (D145). The wire form is the protobuf-JSON form such as `3600s`. |
| `string` with `format: uuid` | `UUID` (a branded string) | Decoding validates the canonical 8-4-4-4-12 form. |
| `string` with `format: uri` | `URI` (a branded string) | Absolute URIs only. `uri-reference` and `uri-template` stay `string`. |
| `string` with `format: email` | `Email` (a branded string) | |
| `string` with `format: hostname` | `string` | |
| `string` with `format: ipv4`, `ipv6` | `string` | No standard library address type. The text is kept as given and read strictly: a leading zero, a prefix length, a zone id, brackets, whitespace or the wrong family fails the decode (D146). |
| `string` with `format: byte` | `Uint8Array` | Base64 on the wire, converted by the serializer. |
| `string` with `format: binary`, file upload and download | `BodySource` for a raw request body, `ByteStream` for a download | A multipart file part is a `BodySource`, the same type as a raw binary body, and is streamed. A download is read as you consume it and a raw upload is sent as it is read, see Streaming. |
| `array` | `Array<T>` | |
| `array` with `uniqueItems` | `Set<T>` | Written in insertion order. |
| `additionalProperties` map | `{ [key: string]: T }` | `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form object | `unknown` | |
| nullable | `T \| null` | A property that is required and nullable is always sent, as `null` when empty. |
| `enum` | a `const` object plus a string-literal union | No TypeScript `enum`. |
| `oneOf`, `anyOf` | a union type alias plus a wrapper class | The class exists for runtime decoding, for a oneOf of models with or without a discriminator (a union of primitives or arrays stays a plain alias), and carries the discriminator mapping when there is one, and has an `isX()` and an `asX()` (the variant, or `null`) for each model variant beside `getActualInstance()`. A union of primitives is a plain alias with no wrapper. |

A branded string is a `string` with a compile-time tag, so a plain string does not pass where a `UUID` is expected, but there is no cost at run time.

## Dependencies

Runtime dependencies are `class-transformer` (`^0.5`), `decimal.js` (`^10.6`), `reflect-metadata` (`^0.2`) and `temporal-polyfill` (`^0.3`). `undici` (`^6`) is an optional dependency used by the Node transport. `@opentelemetry/api` (`^1.0.0`) is an optional peer dependency, used for trace propagation and by the OpenTelemetry adapter when you install it.

The package uses legacy `experimentalDecorators`, because class-transformer needs them. It leaves `emitDecoratorMetadata` off, because turning it on causes temporal-dead-zone errors when models import each other in a cycle.

Content decoding is left to `fetch`, which already decodes gzip, deflate, `br` and `zstd`. Any other encoding is decoded only through a content decoder you register (D205).

Development tools are Jest 30 with ts-jest, ESLint 9, Prettier 3 and typedoc, all in `devDependencies`.

## Options

Pass options with `--additional-properties` or a config file. Options that apply to every language, such as `clientClassName`, `errorPrefix`, `envVarPrefix`, `generateTests`, `generateUnitTests` and `licenseId`, are shared by all twelve generators and are not repeated here. The Node generator adds these:

| Option | Meaning |
|---|---|
| `npmName` | The package name. Defaults to `openapi-typescript-client`. It also sets the product token in the default `User-Agent`. |
| `packageVersion` | The version written to `package.json`. Defaults to `info.version`, else `1.0.0`. |
| `license` | The SPDX identifier, as a synonym for `licenseId`. If both are given, `licenseId` wins. Defaults to `MIT`. |
| `authors` | Written to the manifest and README. |
| `repositoryUrl`, `homepageUrl`, `issueTrackerUrl` | Written to the manifest and README only when given. |
| `documentationUrl` | Written to the README only when given. |

## Idiom notes

- **Sharing a client (D201).** One `Client` (and the `DefaultApiClient` under it) is meant to be shared: build it once and run as many calls at once as you like (`Promise.all`), and each call gets the response to its own request. Per-call state lives in the call and the undici agent pools the connections.
- **Tuples (D188).** A `prefixItems` schema is a type alias to the positional TypeScript tuple, for example `export type GeoPoint = [number, number, string];`, with no class behind it. The model that holds it names the alias, and the value is the JSON array as decoded, so its elements keep their JSON types; a tuple of models holds plain objects. A tuple or a plain union alias also exports a constant of the same name, which only names the alias for the decoder; a tuple response of the wrong length raises `SerializationException`.
- `Configuration` and `TransportOptions` take one options object and also have a fluent builder.
- Every error class takes the ES2022 `{ cause }` bag as its last argument, which is how `Error` itself chains causes.
- Response headers keep every value. `ApiResult.headers` and the error and stream objects expose a `ResponseHeaders` with `get(name)`, which returns the first value, and `getAll(name)`, which returns every value (a `Set-Cookie` whose `Expires` holds a comma comes back intact). Names match without regard to case. `fetch` itself joins a repeated header other than `Set-Cookie` into one string, as the Fetch standard defines it, so that one header arrives as a single value; `Set-Cookie` is read with `getSetCookie()`, so its lines are never joined.
- Every operation, including one that has no parameters and no security, takes a trailing `RequestOptions` object: `{ signal?, timeout?, maxRetries?, headers?, rawQuery? }`. `timeout` (positive milliseconds, or `null` to wait indefinitely), `maxRetries` (a non-negative integer) and `headers` replace the transport's values for that one call, `rawQuery` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare (only URL query characters and complete percent-encodings; D208), and an invalid value throws a `TypeError` before anything is sent. This one object is where node keeps the per-call settings that the other SDKs put on a per-operation Options type, so node does not generate an empty Options type for an operation that has no parameters of its own. `TransportOptions.builder().cancellationToken(signal)` sets a client-level `AbortSignal` (stored as `transportOptions.cancellationToken`) that cancels every call of the client in flight, a streamed body that is still open included, and refuses later ones, which send nothing; it is merged with the per-call `signal`, so either one cancels the call (D202). Cancellation raises the signal's reason (an `AbortError` by default), never the timeout error. The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- An operation whose success response declares headers also has a `<Operation>ResponseHeaders` class in `src/api/options/` beside its Options interface, exported from the package: one read-only field per declared header, typed by its schema (a format such as a date stays a `string`) and `undefined` when absent, and `<Operation>ResponseHeaders.from(result.headers)` reads each header by name in any case and throws `SerializationException` on a value that does not parse (D168).
- **Response decoders.** `TransportOptions.builder().contentDecoder(name, decoder)` registers a decoder (`ContentDecoder`, `(encoded: Uint8Array) => Uint8Array`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205). A codec that `fetch` decodes itself cannot be replaced, because the body reaches the SDK already decoded.
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `requestContentType` argument takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes.
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`setPetAvatar`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`setPetAvatarJpeg` for `image/jpeg`, `setPetAvatarPng` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. The listing is documentation: the SDK sends the scopes its authenticator is configured with.
- `TransportOptions` takes `maxResponseBytes` (off by default): a buffered response whose body, raw or decompressed, passes it fails with `ResponseTooLargeException` (D138).
- An authenticator whose credential is not passed reads it from the environment once, when it is built. The variable is `<PREFIX>_<FIELD>` in upper snake case (`ACME_TOKEN`, `ACME_API_KEY`, `ACME_USERNAME`, `ACME_PASSWORD`). `<PREFIX>` is the `envVarPrefix` option, else the API title without a trailing "SDK". When two security schemes have a field of the same name, each is qualified with its scheme id (`ACME_PARTNER_TOKEN_TOKEN`), and the generated README lists the names for the spec. An explicit argument wins over the variable, an empty variable counts as unset, and a credential that neither supplies throws a `TypeError` when the authenticator, and so the client, is built. `BearerAuthenticator` and `Client.withToken` also accept a function returning the token (or a promise of it), called for every request. OAuth 2.0 and OpenID Connect authenticators take their credentials as arguments only.
- **Security scheme metadata (D190).** A security scheme marked `deprecated: true` gets a sentence saying so in its generated authenticator's doc comment (no deprecation attribute), and a scheme that declares `oauth2MetadataUrl` exposes that URL on its authenticator as `static readonly METADATA_URL`; it is not fetched.
- **Device authorization flow (D191).** A scheme with a `deviceAuthorization` flow gets an `OAuth2DeviceAuthorizationAuthenticator`: `requestDeviceAuthorization()` returns a `DeviceAuthorization` (an exported type) to show to the user, and `pollForToken()` waits for the approval; both are async, and until a token is polled `getAuthHeadersAsync()` rejects with `Must call pollForToken() before making API requests`.
- **HTTP Digest (D192).** A `type: http, scheme: digest` scheme gets a `DigestAuthenticator(host, username, password)` (credentials from `<PREFIX>_USERNAME`/`<PREFIX>_PASSWORD` like basic when not passed): the first request goes without credentials, `BaseApi` answers the 401 `WWW-Authenticate: Digest` challenge and replays the request once (buffered and streaming), and later requests carry the answer up front with the nonce count incremented. MD5 and SHA-256 come from `node:crypto`; no dependency was added. Negotiate is not supported.
- A property that is a `$ref` to an enum and carries a `default` beside the reference starts at that default: the field is initialised to the enum member, and decoding a payload that omits the key gives the same member. An explicit value or an explicit `null` is never replaced.
- **Schema defaults in an object literal (D225).** A request body given as an object literal does not go through the model's constructor, so the schema defaults are filled in before it is sent: for the body (each item, for a list body) and for every object literal nested in it as a model, a list item or a map value. A literal inside a union or inside a model instance is written as given.
- The client takes one optional credential per distinct security scheme of the API, named after the scheme (`new Client({ petStoreBearer: bearer, apiKeyHeader: apiKey })`), as an object in place of the single authenticator. An optional `authenticator` in the same object is the default credential. Each operation uses the credential of the first scheme in its own security requirement that the client holds, so a credential only goes to an operation whose spec names its scheme; when none of its schemes is held the operation uses the default `authenticator`, and when there is none it is sent without a credential. An operation declared `security: []` never sends one. The base URL comes from the first credential given, `authenticator` first, and a client given no credential at all throws a `TypeError`. There is no per-call authenticator: an Options interface has no `auth` member, and an operation with no parameters of its own has no Options interface, only the trailing `RequestOptions`. The single-authenticator constructor, `Client.withToken` and `Client.withAuthenticator` stay.
- A cookie parameter is sent exactly as given when every character is an RFC 6265 cookie-octet (printable ASCII except space, double quote, comma, semicolon and backslash). Any other character throws a `TypeError` before anything is sent, so the caller percent-encodes first. A `content` cookie is serialised and percent-encoded by the SDK.
- `Client.close()` (and `await using`) is graceful and idempotent. It marks the client closed at once; a request issued afterwards fails with `ApiClient has been closed and can no longer send requests`. A request already running finishes, and the connection pool the SDK built (the undici dispatcher) is released when the last one completes, or at once when none is running. `close()` never waits for a running request, cancels the streams that are still open (their next read raises the same closed-client error), and a `fetch` the caller supplied is never closed. Cancellation is per request, through its `signal`.
- **Streaming.** An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream` from the one operation method (there is no second method), and `...WithHttpInfo` returns `ApiResult<ByteStream>` with an empty `rawBody`. `ByteStream` is a Web `ReadableStream<Uint8Array>` (subclassed, so `for await`, `pipeTo` and `getReader()` work) with `statusCode`, the lower-cased `headers`, an idempotent `close()` that aborts the connection instead of draining it, a `readAll(): Promise<Uint8Array>` that reads the rest and closes the stream, and a `toString()` that shows only the status and the bytes delivered. The transport gets the optional `ApiClient.sendStreaming(method, url, headers, body, options)`, which resolves to an `ApiStreamResponse` (status, headers, open body); an injected `ApiClient` that does not implement it keeps working for buffered calls and fails a stream call with a `TypeError` that names the transport. `DefaultApiClient` (the Node and the portable transport both) runs the buffered call's header phase (retries, redirects, the end-to-end `timeout`, the header rules) and stops there: the `timeout` ends at the response headers, `TransportOptions.builder().idleTimeout(ms)` (default 60 seconds, `0` or `null` disables) bounds the gap between two reads of the body and raises `NetworkTimeoutException`, and nothing is retried after the first body byte. A non-2xx status raises the usual typed error with its body read up to 64 KiB. A reset, or a body shorter than its `Content-Length`, raises `StreamException` (a `NetworkException`, status 0).
- **JSON Lines, JSON text sequences and server-sent events.** An operation whose success response is `application/x-ndjson`, `application/jsonl`, `application/jsonlines`, `application/json-seq` (and its `+json-seq` types) or `text/event-stream` has no buffered method and no `WithHttpInfo` variant. It has `<operation>Stream(...args, options?, streamOptions?)` returning `Promise<JsonLinesStream<T>>` or `Promise<SseStream<T>>` (the first request is sent by the call, so its failure is raised there). Both are `AsyncIterableIterator`s and `AsyncDisposable`s (`for await`, `await using`) with `statusCode`, `headers`, an idempotent `close()` and a redacted `toString()`. `ServerSentEvent<T>` is a readonly interface (`id`, `event` defaulting to `message`, `data`, `retry`, `raw`). `StreamOptions extends RequestOptions` and adds `idleTimeout`, `maxReconnects`, `reconnectDelay`, `lastEventId` and `maxEventBytes` (milliseconds and bytes), so the stream method takes one trailing object where the other methods take `RequestOptions`. The parser follows the WHATWG grammar (`event-stream.ts`), a decode failure is a `SerializationException` naming the 1-based line (JSON Lines), and the generator option `sseTerminator` ends a feed on a named data value. An event stream reconnects after a clean end, a network error or an idle timeout with fresh headers and `Last-Event-ID`, up to `maxReconnects` times in a row (5; 0 for a request with a body; `-1` unlimited), waiting the server's `retry` value, else `Retry-After` on 429, 502, 503 and 504, else `reconnectDelay` doubling to 30 seconds with jitter; an event named `error` raises `ApiException`, and a 204, a 4xx, a response that is not `text/event-stream`, a cancellation or `client.close()` never reconnects. JSON Lines and binary bodies are decoded by `fetch` (gzip, deflate, br, zstd) as they arrive; an SSE request asks for `Accept-Encoding: identity`.
- **Uploads.** An operation whose request body is raw binary takes a `BodySource` (an exported class) in every signature (the operation, `...WithHttpInfo`, the `...ApiInterface` and the client): `BodySource.of(bytes)` (a `Uint8Array`), `BodySource.ofFile(path)` and `BodySource.fromFactory(factory, length?)` (a function that returns a fresh Node `Readable`, Web `ReadableStream` or async iterable each time) are replayable, `BodySource.once(stream, length?)` is single use. The body is sent as it is read, never buffered, as a `ReadableStream` with `duplex: 'half'`: a known length sends `Content-Length`, an unknown one is chunked. A replayable body is opened again for a retry after a 5xx, a 429 or a network error and for a 307 or 308; a single-use body is never retried (the original answer or error is returned unchanged), a redirect that would need it again raises `ApiException` with `Refusing to replay a streamed request body`, and a 401 token refresh and an SSE reconnect follow the same rule. The SDK never closes a stream passed to `once` (it reads it with `next()` and never calls `return()`, and releases the lock of a Web stream without cancelling it) and closes what it opened from a file or a factory when the call ends. `toString()` shows the kind and the length, never the content or the path. A custom `ApiClient` receives the `BodySource` as the `body` and reads it with `open()`. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.
- **Pagination.** A GET list that the shared detector finds paged (a token cursor, an id cursor, an offset, a page number, a `Link` header declared on the response or a next URL in the body; D123, D124) has `<operation>Pages(...args, options, requestOptions)` beside its plain method, in the class and in the `...ApiInterface`. It returns `Paginator<T, C>` (`T` the item type, `C` the cursor type, `never` for a list that follows a next URL), an `AsyncIterable<T>` (also `items()`) with `pages()`, an `AsyncGenerator` of `Page<T, C>`; `Page<T, C>` is an interface of `items` (frozen), `nextCursor` (`null` on the last page, always `null` for `Link`) and `result` (the `ApiResult` of the page). The cursor is an optional query parameter, so it lives in the `<Operation>Options` object, and each page is a call of `...WithHttpInfo` with `{ ...options, cursor }` and the same `requestOptions`. The method sends nothing; `items()` and `pages()` are async generators that build a fresh run on every call, so a second loop starts again, `break` stops it with nothing to close, and a failed page raises from the read that needed it. A cursor equal to the one just sent, or a `Link` that points back at the page just read or leaves the origin of the client, delivers the page it came with and raises `PaginationException` (a direct child of the root error, not an `ApiException`) from the next read. A `Link` page is requested through a private `<operation>Page(...args, pageUrl)` that replaces the path with the absolute URL and clears the query, so authentication, retries and the call hook apply, and RFC 8288 parsing is `link-header.ts`. Cancel with the `signal` of the `requestOptions`, which aborts the page request that is in flight and raises the abort reason, never a timeout. How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does. The styles are token, id, offset, page, `Link` and body (a next URL in the body), and the language has no impossibility that changes them.
- A model constructor validates nothing and never throws, whatever it is given. The checks run when a response is decoded: a missing required field, a value of the wrong type, an unknown enum string and a malformed date, UUID, URI or base64 value each fail with a `SerializationException`, nested models included.
- `Configuration` takes `validateConstraints` (the options object key and the builder method `validateConstraints(true)`), off by default (D189). When it is on, the request body of every call is checked before the call hook runs and before anything is serialized or sent, against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of every model it holds or lists, and the first violation throws a `TypeError` with the message `Invalid request body: <path> <rule>` (for example `Invalid request body: parts[1].level must be greater than or equal to 0`). A plain object literal is checked like a model instance, since each operation names its body model. Lengths count code points and a pattern is a `u`-flag `RegExp` search; a pattern that `RegExp` cannot compile is not enforced. Off, nothing is checked.
- Authenticators have a synchronous header method and a distinct `...Async` one. The package exports `isNoAuth` and `isHttpAwareAuthenticator` type guards.
- Models are classes with an `equals()` method that compares every field structurally, nested models, arrays, sets, maps and `Uint8Array`s included (D144), and returns false for `null`, `undefined` or another class without throwing. Their string form is `util.inspect`, with `format: password` fields shown as `***`.
- **Argument order.** The request wrapper lists the required arguments first, then the optional ones (the server, the Options object, the request options), so a required argument never follows an optional one (TypeScript error TS1016). The order is the shared one in [how it works](../how-it-works.md).
- A missing required parameter throws a `TypeError`, and its message is written with double quotes because it embeds `'<param>'`.
- Property names keep the wire spelling (`modelPropertyNaming` is `original`) and imports end in `.js`.
- Testing your code: `<Group>ApiInterface` in each group file and `ClientInterface` in `client.ts`, both exported from the entry point. The classes have protected members, so TypeScript treats them nominally and an object literal cannot stand in for them; the interface is what a fake satisfies.
- A call hook runs around every operation call. `CallHook` has one method, `start(info, headers)`, that may edit the request headers and returns a `CallObserver` (one method, `finish(outcome)`) or nothing; `CallInfo` carries `operationId`, `method`, `urlTemplate`, `url`, `serverAddress` and `clock` (the clock the client was built with), and `CallOutcome` carries `statusCode`, `headers`, `error` and `duration` (the time on the client's clock from the moment `start` returns to the moment the outcome is known, read before `finish` runs; the hook's own time is left out). `chain(...hooks)` combines hooks. Set it with `Configuration.builder().callHook(hook)` or the `callHook` client option. It lives in `BaseApi`, above the transport, so it also runs with a supplied `fetch`. The OpenTelemetry adapter is the `./opentelemetry` subpath of the package: `createOpenTelemetryCallHook({ tracerProvider, meterProvider, propagator })`. It is the only file that imports `@opentelemetry/api` statically, and the package root never loads it. Its scope is the package name and version.
- With `generateExamples` on, the package ships `examples/quickstart.ts`, an `async main` that imports the package by its own name, builds a client with `Client.withToken` from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` (a missing variable throws an `Error`), calls the example operation and closes the client in a `finally` block. `make examples` builds the package and compiles the example with `tsconfig.examples.json` into `.out/examples` (the package is CommonJS, so there is no top-level `await`), and `make examples-run` runs it with `node`. The README quick start is now the `Installation` and `Usage` sections, whose Usage fence is the quickstart's statements.

### Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In Node a clock implements `Clock` (`now()`, `monotonic()` and `sleep(ms, signal?)`) and is passed as the client option `clock`; the default is `systemClock`, and `jitter(false)` on the transport options builder turns jitter off. `Clock.schedule(ms, callback)` runs `callback` after `ms` and returns a function that stops it; the OpenTelemetry hook has no clock option and records `CallOutcome.duration`, which the SDK measures on the client's clock; and `TooManyRequestsException.retryAfter` reads the clock the error was built with. The socket timeouts handed to `undici` stay on real time.

```ts
const clock: Clock = {
  now: () => fixedWallClockMillis,
  monotonic: () => elapsedMillis,
  sleep: async () => {},
};
const client = new Client(authenticator, TransportOptions.builder().jitter(false).build(), { clock });
```

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/openapi-generator-plus/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`, and the `clock` the client was built with) and the final headers (the first attempt's authentication headers are already in them, so the hook sees the `Authorization` header), which it can read and replace, and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the lower-cased response headers (none when no response arrived), the error the caller receives (none on success) and the `duration`, the time on the client's clock from the moment `start` returns to the moment the outcome is known, read before `finish` runs (so the hook's own time is left out, and the duration includes building the request, authentication, retries, backoff and reading the body). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `CallHook` is the name to look for in this SDK.

```typescript
const timing: CallHook = {
  start(info, headers) {
    headers["X-Caller"] = "billing";
    return {
      finish(outcome) {
        console.log(info.operationId, outcome.statusCode, outcome.duration.total({ unit: "milliseconds" }));
      },
    };
  },
};

const client = new Client(authenticator, undefined, { callHook: timing });
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options stay `timeout`, `headers`, `maxRetries` and `rawQuery` (D208).

```typescript
const eu = new Client(new BearerAuthenticator("https://eu.api.example.com", "eu-token"));
const us = new Client(new BearerAuthenticator("https://us.api.example.com", "us-token"));
```

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#renaming-with-a-script)). A schema renamed to `Animal` is generated as `src/models/animal.ts`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `...WithHttpInfo` variant that returns the status code, the lower-cased response headers, the raw body and the decoded data. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A live response object is not exposed (a binary download is the one stream, see Streaming); to see or change what goes over the wire, use the call hook above or the transport you supply.

```typescript
const result = await client.pet.addPetWithHttpInfo(pet);
const status = result.statusCode;
const etag = result.headers["etag"];
const raw = result.rawBody;

try {
  await client.pet.addPet(pet);
} catch (e) {
  if (e instanceof ApiException) {
    console.log(e.statusCode, e.responseHeaders, e.responseBody);
  }
}
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from Faker (`@faker-js/faker` ^9.9.0), a test-only dependency. A `oneOf` of models without a discriminator has a wrapper class like the others, so it is decoded through the serializer as the first variant the value decodes as. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is a type alias rather than a class and is skipped by the round-trip loop, and `contains` is not applied.

**Browser test.** The SDK has a browser target, and a browser test runs it in headless Chromium against the mock server: `NodeBrowserSpec` bundles the package for the browser with esbuild, so the `#transport` import resolves to the portable client and every module the package loads must load in a browser, and sends a request through that client. The SDK's binary values are plain `Uint8Array`s, so the page needs no polyfill.

## Known limits

- A model file that would be named `index.ts` (a schema `Index`) is named `index_.ts`, because `index.ts` is the barrel of the models folder. The type name is unchanged.
- A schema named like a branded scalar (`Email`, `UUID`, `URI`, `Decimal`) or like `Error` or `Result` is generated as `Model<Name>` (for example `ModelEmail`), and every reference to it names that class, not the brand. An enum that the same operation declares under several tags is declared once, by the first API file that carries it, so the barrel exports one copy.
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- An unformatted `type: integer` above 2^53 is not preserved: it stays a `number` (D252). An `int64` is a `bigint` and is exact (its digits come from the JSON source text, so a runtime without that access refuses an `int64` above 2^53 rather than rounding it). A `Decimal` you build yourself with `new Decimal('12.50')` drops the trailing zero (decimal.js keeps no scale) and is written as `12.5`; only a decoded value keeps the places it was written with.
- A tuple (`prefixItems`, D188) is a type alias with no runtime constructor. A property that holds one, directly or as the items of an array, is decoded as the JSON array without checking each element against its item type, so a wrong element type reaches the caller as it arrived.
- A map whose values are maps, or arrays, of a model (`{ [key: string]: { [key: string]: Tag } }`) is typed as that nested map, and its values stay plain JSON objects rather than model instances, so they have no model methods and their nested fields are not decoded (D266, #306).
- The fetch-only transport cannot do proxies, a custom CA or disabled TLS verification.
- Digest authentication needs `node:crypto` and a file request body (`BodySource.ofFile`) needs `node:fs`; both load only at run time, so a browser bundle builds, and in a browser the Digest authenticator throws a `TypeError` at construction and opening a file body rejects with an `Error`.
- A JSON, text or form request body and a JSON, text or form response body are read whole into memory. Only a raw binary or multipart request body, and a binary, JSON Lines, JSON text sequence or server-sent events response, are streams.
- An optional nullable property cannot tell "absent" from "null" on the way out: both are left out of the request body.
- Callbacks, webhooks, XML bodies, Link Objects and mutual TLS are out of scope. OpenAPI 3.1 support is tracked in epic #96, and 3.2 in epic #49; a 3.2 document loads ([D150](../decisions.md#d150-openapi-32-documents-load-through-a-parser-extension)).
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. A three-state type for PATCH-style APIs is declined for now.
- Operations are asynchronous only, as Promises, by decision D111. There is no blocking variant of an operation, because each SDK follows the style of its own language. Call it from your language's async machinery.
- An `integer` with no format is 64 bits in every SDK by decision D113 ([#159](https://github.com/mridang/openapi-generator-plus/issues/159)), except that in Node it stays a `number` (D252): a value above 2^31 decodes exactly, and one above 2^53 does not.
- A security requirement that names several schemes together (for example a bearer token and an API key) sends the credentials of all of them, by decision D116. The client must hold every credential of the requirement; an alternative the client holds only in part is used only when no other alternative is complete. A requirement that names one scheme works as before.
- The OpenID Connect authenticator sends a nonce and checks the `id_token` claims (nonce, issuer, audience, expiry), but does not verify the `id_token` signature, by decision D140. Signature verification can be added later without changing the public API, because the discovery document already gives the `jwks_uri`.
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.

## Comparison with Orval

Orval generates code for application frameworks: query hooks for React, Vue, Svelte, Solid and Angular, Zod and Valibot schemas, and MSW and faker mocks. This project generates a framework-free client that runs in Node.js and in the browser, with no dependency on a UI framework, a schema library or a mock server.

Most of Orval's framework-specific output has no consumer in a client SDK, so it is declined. The feature-by-feature verdicts are in [the Orval comparison](../comparisons/orval.md).

## Under review

These are ideas from a review of the type mapping against current Node and TypeScript. None is decided, and none changes what the SDK does today.

### The Temporal story

The SDK already depends on `temporal-polyfill` and uses it for `format: time` and `format: duration`. It does not use Temporal for `format: date` or `format: date-time`: dates are plain strings and date-times are `Date`. The generator's AGENTS file says "no native date-only type", which is the reason `date` is a string, but the review points out that the same dependency could provide `Temporal.PlainDate`. Everything below is a proposal.

- Map `format: date` to `Temporal.PlainDate`. It needs `@Transform` wiring like the one for `PlainTime`, serializer and README changes, and a golden regeneration. It changes the public type of every date field, so it is an API change.
- For `format: date-time`, `Date` stays the least surprising choice with class-transformer. `Temporal.Instant` would keep nanoseconds and `Temporal.ZonedDateTime` would keep the offset, but only if sub-millisecond or offset fidelity is wanted.
- Native Temporal arrives in Node 26 (on by default), but Node 22 and Node 24 lack it. So `temporal-polyfill` would have to stay until Node 24 is end of life (2028-04-30) at the earliest, and the web transport needs it as well because browsers do not all ship Temporal. The review does not suggest raising `engines.node`.

### Other ideas


Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. `injectTraceContext` reads `context.active()`; async context follows `await` when the application registers an async-local-storage context manager (`context.with(ctx, fn)`).
