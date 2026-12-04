# Ruby

The `ruby-plus` generator produces a gem built on Faraday 2 for HTTP and `dry-struct` for models. This page covers what the generated gem needs, how it maps OpenAPI types, the options the generator accepts, and where Ruby differs from the other eleven languages. For the type table across all languages see [../types.md](../types.md); for the pipeline see [../how-it-works.md](../how-it-works.md).

## Versions and support policy

The generated gemspec sets `required_ruby_version = '>= 4.0'`, the `Gemfile` declares `ruby '>= 4.0'`, RuboCop targets 4.0, and the generator's tests run in the `ruby:4.0-alpine` image; the formatter runs in `ruby:4.0`, pinned by digest. The floor is Ruby 4.0, the current release line, set by the owner (see decision D237 in [docs/decisions.md](../decisions.md)). Ruby 3.2 reached end of life on 2026-04-01 and the 3.2 to 3.4 lines are not supported any more; `Set` is core and needs no gem, `bigdecimal` accepts the 3.x and 4.x series, and the `cgi/escape` library replaces `cgi`.

## Type mapping

| OpenAPI | Ruby type | Notes |
|---|---|---|
| `integer`, `int32`, `int64` | `Integer` | Ruby integers have arbitrary precision, so 64-bit values are exact. A model property declared `int32` is range checked on decode: a value outside the 32-bit range fails with `SerializationError` (D210). |
| `number` with `format: float` or `double` | `Float` | |
| `number` with no format, `format: decimal` | `BigDecimal` | Read from the JSON text with `decimal_class: BigDecimal` and written as a bare JSON number in plain notation. A decoded `BigDecimal` is written back with the decimal places it was read with, so `12.50` stays `12.50`. A `type: string` decimal is read from a JSON string only and written as a JSON string. An untyped or free-form number is still a `Float`. Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). The decimal library is always a dependency, whether or not the specification uses `format: decimal` (D204). |
| `string` with `format: ipv4` or `ipv6` | `IPAddr` | Read from the plain address text only (a prefix length, a zone id, brackets, a leading zero and the wrong family fail with `SerializationError`) and written in canonical text, RFC 5952 for IPv6. |
| `boolean` | `true` or `false` | |
| `string` | `String` | |
| `string` with `format: date` | `Date` | |
| `string` with `format: date-time` | `Time` | Decoded with `Time.iso8601`. |
| `string` with `format: time` | `Tod::TimeOfDay` | From the `tod` gem. |
| `string` with `format: duration` | `ISO8601::Duration` | From the `iso8601` gem, the documented fallback: Ruby's standard library has no duration type (D145). The wire form is the protobuf-JSON form such as `3600s`. |
| `string` with `format: uuid` | `String` | Validated against the canonical 8-4-4-4-12 form and written in lowercase. Ruby has no UUID class. |
| `string` with `format: uri` | `String` | Validated, not parsed into a `URI` object: `URI.parse` lowercases the scheme, drops a default port and refuses a square bracket in a path, so the text would not round-trip (D146). |
| `string` with `format: email`, `hostname` | `String` | |
| `string` with `format: byte` | `String` in binary encoding | Strictly base64-decoded on read. |
| `string` with `format: binary` | `BodySource` for a raw request body; `ByteStream` for a response | The request is sent as it is read and the response body is read as you consume it, see Streaming. |
| file upload and download | `BodySource` part of a multipart upload, `BodySource` for a raw body, `ByteStream` download | Same as `binary`. |
| `array` | `Array` | |
| `array` with `uniqueItems` | `Set` | |
| `additionalProperties` map | `Hash` | `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form object | `Object` | |
| nullable or optional | `nil` | |
| `enum` | a constant class with a `VALUES` array and `validate!` | Ruby has no enum type. |
| `oneOf`, `anyOf` | module functions `actual_instance` and `matched_instances`, plus a `build` that returns the variant | `anyOf` also has a `*Composite` struct. There is no wrapper object. |

The model classes declare their attributes as `Types::Any.optional`, and the real type of each attribute lives in an `OPENAPI_TYPES` table that the serializer uses. So `dry-struct` does no type checking when you construct a model; a wrong type is caught when the model is serialized, or by Steep through the generated `.rbs` signatures. See "Known limits".

## Dependencies

The generated `sig/faraday.rbs` stub gives Steep Faraday's types without a gem RBS collection, and it is emitted for every gem, so the gem type-checks on its own. The gemspec declares these runtime dependencies: `base64` (~> 0.3), `bigdecimal` (~> 3.1), `dry-struct` (~> 1.6), `dry-types` (~> 1.7), `faraday` (~> 2.0), `iso8601` (~> 0.13), `json` (~> 2.6), `set` (~> 1.1) and `tod` (~> 3.1). `base64`, `json` and `set` are declared explicitly because Ruby is moving them out of the default install.

Response decompression for `br` and `zstd` is optional. The `Gemfile` puts `brotli` (~> 0.5) and `zstd-ruby` (~> 1.5) in an `optional` group. The client requires them inside `begin`/`rescue` and offers a codec in `Accept-Encoding` only when it loaded. Both are C extensions with no precompiled musl build, so install them on a glibc platform if you want them.

The generated `Gemfile` also pins `bigdecimal` to 3.1.3, so Bundler uses the precompiled copy that ships with the Ruby base image instead of compiling a newer one on Alpine. That pin applies to the SDK's own tests, not to the gemspec.

Development tools (minitest, RuboCop, Steep, YARD, SimpleCov, and `bundler-audit` for `make audit`, D181) are in the `development` and `test` groups only. The tests of the OpenTelemetry recipe add `opentelemetry-sdk` (~> 1.5) and `opentelemetry-metrics-sdk` (~> 0.12) to the same groups. The SDK itself depends on no OpenTelemetry gem.

## Options

Pass options with `--additional-properties` or a config file. Options that apply to every language, such as `clientClassName`, `errorPrefix`, `generateTests`, `generateUnitTests`, `licenseId` and `licenseUrl`, are shared by all twelve generators and are not repeated here. The Ruby generator adds these:

| Option | Meaning |
|---|---|
| `gemName` | The gem name. Defaults to the snake_case form of `moduleName`. It also sets the product token in the default `User-Agent`. |
| `moduleName` | The top-level module that namespaces the generated code, for example `Petstore::Client`. |
| `gemVersion` | The version written to the gemspec. Defaults to `info.version`, else `1.0.0`. |
| `authors` | Comma-separated authors for the gemspec. Defaults to the API title. |
| `repositoryUrl`, `homepageUrl`, `documentationUrl`, `issueTrackerUrl` | Written to the gemspec as `source_code_uri`, `homepage`, `documentation_uri` and `bug_tracker_uri`, only when given. |
| `apiErrorParent` | A fully qualified class to use as the root of the SDK's error tree, so one `rescue` of your own base class catches every SDK error. Defaults to a generated `<moduleName>::<errorPrefix>Error`. |

## Idiom notes

- **Sharing a client (D201).** One `Client` (and the `DefaultApiClient` under it) is safe to share across threads: build it once and use it from every thread, and each call gets the response to its own request. The Faraday connection is built once, under the client's lock, and `net_http_persistent` gives each thread its own connection from the pool.
- The entry class is `Client` inside the module, for example `Petstore::Client::Client`.
- Operations, variables and files use snake_case; enum constants are upper case. Every file opens with the compact form `module A::B`, and each file declares exactly the constant its path names.
- `Configuration` and `TransportOptions` are built with builders whose setters take a parameter named `val`.
- `Configuration` takes `validate_constraints` (builder `validate_constraints(val)`, keyword `validate_constraints:`, off by default, D189). When it is on, every request body is checked against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of the models it holds before anything is sent, and a body that breaks one raises `ArgumentError` (`Invalid request body: label must be at least 2 characters long`). Lengths count characters (code points), a pattern is searched with Ruby's `Regexp` and one it cannot compile is not enforced, and responses are never checked.
- **Response decoders.** `TransportOptions.builder.content_decoder(name, decoder)` registers a decoder (any object that responds to `call`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205).
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `request_content_type:` keyword takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes.
- `TransportOptions` takes `max_response_bytes` (off by default): a buffered response whose body, raw or decompressed, passes it fails with `ResponseTooLargeError` (D138). `DefaultApiClient` reads a buffered body through Faraday's `on_data` and counts it as it arrives, then counts the decoded size by feeding the decoder 256 compressed bytes at a time, so decoding stops once the limit is passed; raising inside the read leaves it unfinished, which drops the connection instead of draining it.
- `Exception#cause` is Ruby's built-in chaining, so `ApiError`, `NetworkError` and `NetworkTimeoutError` take no `cause` argument.
- The server list is the constant `Servers::ALL`, and `Servers.by_name(name)` returns the server an OpenAPI 3.2 document names (`ArgumentError` for an unknown name).
- A call is cancelled by raising into or killing the thread that makes it. `TransportOptions.builder.cancellation_token(token)` sets a client-level `CancellationToken` (`cancel`, `cancelled?`) that cancels every call of the client in flight, and refuses later ones, with `Errors::CancelledError` (`The call was cancelled`), never a timeout; either one cancels the call (D202). It covers a streamed body for its whole life: cancelling it while the body is open aborts the connection, and the next read raises the same error.
- The gem ships RBS signatures in `sig/` and a `Steepfile`, and the type check must pass over `lib`.
- A credential that is not passed comes from an environment variable. Each security scheme reads its own variables, named `<PREFIX>_<FIELD>` (`PETSTORE_TOKEN`, `PETSTORE_API_KEY`, `PETSTORE_CLIENT_ID`), or `<PREFIX>_<SCHEME>_<FIELD>` for every scheme that shares a field name with another, so no scheme reads another's secret. The prefix is the shared `envVarPrefix` option, else the API title without a trailing `SDK`. The order is the value you pass, then (for a Bearer token) the `token_provider:` callback, then the variable. The variable is read once, when the authenticator is built, and an empty variable counts as unset. A credential that is still missing raises `ArgumentError` before the client is built. An authenticator built without a scheme (`Client.with_token`, or `BearerAuthenticator`, `BasicAuthenticator` and `ApiKeyAuthenticator` on their own) reads `<PREFIX>_TOKEN`, `<PREFIX>_USERNAME`, `<PREFIX>_PASSWORD` or `<PREFIX>_API_KEY`. Every authenticator takes an `env:` keyword (default `ENV`) naming where the variables are read from, so a test passes a hash instead of changing the process environment.
- A security scheme the API marks `deprecated: true` keeps its authenticator, and the authenticator's class comment says so (no deprecation tag, D190); a scheme that declares `oauth2MetadataUrl` exposes it as the constant `METADATA_URL` on its authenticator (for example `MachineAuthClientCredentialsAuthenticator::METADATA_URL`), which the SDK never fetches.
- The OAuth2 device authorization flow (D191) is `OAuth2DeviceAuthorizationAuthenticator.new(host, client_id, device_authorization_url, token_url, scopes, refresh_url: nil)`: `request_device_authorization` returns a frozen `DeviceAuthorization` (`Data.define`, its own file under the one-constant-per-file rule) and `poll_for_token(authorization)` waits through the private `pause` and `monotonic_now`, which the tests replace with `define_singleton_method`.
- HTTP Digest (D192) is `DigestAuthenticator.new(host, username = nil, password = nil, env: ENV)`, reading `<PREFIX>_USERNAME` and `<PREFIX>_PASSWORD` like Basic; it sends nothing until the server's 401 challenge, which the SDK answers with the standard library's `Digest::MD5` or `Digest::SHA256` before replaying the request once.
- The client takes one optional credential per distinct security scheme, as a keyword argument named after the scheme in snake case (`pet_store_bearer:`, `api_key_header:`), beside the optional `authenticator` and `transport_options` positional arguments: `Client.new(authenticator = nil, transport_options = nil, pet_store_bearer: nil, ...)`. An operation uses the credential of the first scheme in its own security requirement (in the order the spec lists them) that the client holds, and falls back to `authenticator` when none matches. An operation that declares `security: []` sends no credential. There is no per-call scheme override. The base URL comes from the first credential given, `authenticator` first, and a client given no credential raises `ArgumentError`. A scheme whose name is a Ruby keyword, or one of the client's own arguments, gets the suffix `_credential`.
- Every operation takes an optional Options object, even one with no query, header, form or cookie parameter and no security. It carries the per-call `timeout` (milliseconds), `headers`, `max_retries` and `raw_query` (query text appended after the encoded query parameters exactly as written; only URL query characters and complete percent-encodings, anything else raises `ArgumentError` before the request is sent). A member left `nil` keeps the client's value. There is no `auth` member: the credentials belong to the client. The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- An operation whose success responses declare headers also gets `Api::Options::<Operation>ResponseHeaders` beside its Options object (D168): one frozen, nil-when-absent reader per declared header in its declared type, and `from_headers(result.headers)` that reads them from the `ApiResult` headers without regard to case and raises `SerializationError` for a value that does not parse.
- `close` is graceful and idempotent. It marks the client closed at once, a request already in flight finishes, and the connection the SDK built is released when the last in-flight request completes (at once when none is running). A request started after it raises a `RuntimeError` ("ApiClient has been closed and can no longer send requests"), a second `close` does nothing, and a connection supplied through `TransportOptions` is never closed.
- Streaming. An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream` from the one operation method (there is no second method), and `..._with_http_info` returns an `ApiResult` whose `data` is the `ByteStream` and whose `raw_body` is empty. A `ByteStream` has `status_code`, the `headers` (a `ResponseHeaders`), `bytes_delivered`, `read(length = nil, outbuf = nil)` with the semantics of `IO#read`, `each(chunk_size)`, an idempotent `close` that aborts the connection instead of draining it, `closed?`, a `read_all` that reads the rest and leaves the stream closed, and an `inspect` (also `to_s`) that shows only the status and the bytes delivered. A read of a closed stream raises `IOError`. The transport gets `ApiClient#send_streaming(method, url, headers, body, timeout:, max_retries:, idle_timeout:)`, which returns an `ApiStreamResponse` (status, headers, open body); its default implementation raises `NotImplementedError` naming the transport, and `BaseApi` raises the same for a transport object that has no `send_streaming` at all, so an injected `ApiClient` that only implements `send_request` keeps working for buffered calls. `DefaultApiClient` runs the buffered call's header phase (retries, redirects, the end-to-end `timeout`, the header rules, a 401 replay) and stops there: the `timeout` ends at the response headers, `TransportOptions.builder.idle_timeout(milliseconds)` (default 60 seconds, `0` or `nil` disables) bounds the gap between two reads of the body and raises `NetworkTimeoutError`, and nothing is retried after the first body byte. The request runs on a producer thread that hands the head and then the body chunks to the reader through a bounded queue (the thread is stopped, which closes the socket, when the stream is closed); a gzip or deflate body is decoded as it arrives, and a stream call advertises only those two encodings, since `br` and `zstd` cannot be decoded as the body arrives (a stream response in either is refused with an `ApiError` carrying its status). A non-2xx status raises the usual typed error with its body read up to 64 KiB. A reset, or a body shorter than its `Content-Length`, raises `StreamError` (a `NetworkError`, status 0). `client.close` cancels the streams still open; their next read raises the `RuntimeError` of a closed client. A connection supplied through `TransportOptions` still streams, but reports the headers with the first body chunk. Uploads are unchanged.
- Uploads. An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of a `File` or `StringIO`, in `<operation>`, `..._with_http_info`, the YARD tags and the RBS. `BodySource.of(string)` (replayable bytes, copied), `BodySource.of_file(path)` (replayable, the length is the file size, the SDK opens and closes it for every send), `BodySource.from_factory(callable_or_block, length: nil)` (replayable, a fresh stream from every call, closed by the SDK) and `BodySource.once(io, length: nil)` (single use, never closed by the SDK) are the constructors; `BodySource.from(value, length: nil)` takes the native carrier (a `String` is bytes, a `Pathname` is a file, a callable is a factory, an `IO` or `File` is single use). A known length is sent as `Content-Length` and an unknown one as `Transfer-Encoding: chunked`; the body is handed to Net::HTTP as a `body_stream` and never buffered (a `BodySource` of bytes is the one exception: a `String` the library sends as it is). `DefaultApiClient#dispatch` opens the source for each send and releases it in an `ensure`. A replayable source is opened again for a retry (after a 5xx, a 429 or a network error), for a 307 or 308 and for a 401 replay; a single-use source is never retried (the original response or error surfaces unchanged), a 307 or 308 that would need it again raises `ApiError` with `Refusing to replay a streamed request body`, and `SseStream.open(single_use_body: true)` never reconnects. The Net::HTTP object of a streamed request has its own `max_retries` set to 0 (`HeadSignal#request`), so the library never sends the stream a second time of its own accord. `BodySource#to_s` shows the kind and the length, never the content or the path. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.
- Pagination. A GET list that the shared detector finds paged (a token cursor, an id cursor with `has_more`, an offset, a page number, a `Link` header or a next URL in the body; D123, D124) has `<operation>_pages(<parameters>, options = nil)` beside its plain method and `..._with_http_info`. It returns a `Paginator`, an `Enumerable` of items (`each`, so `first(n)`, `lazy` and `each_slice` work) with `items` (an `Enumerator`) and `pages` (an `Enumerator` of `Page`); `Page` has `items` (a frozen array), `next_cursor` (nil on the last page, always nil for `Link`) and `result` (the `ApiResult` of the page). The cursor is an optional query parameter, so it lives in the `<Operation>Options` object, whose `copy_with(**changes)` (generated for a paged operation only) gives each page its own cursor and leaves the caller's options untouched. The method sends nothing; every call of `each`, `items` or `pages` builds a fresh walker, so a second loop starts again, a page is an ordinary `..._with_http_info` call, and a failed page raises from the read that needed it. A cursor equal to the one just sent, or a `Link` that points back at the page just read or leaves the origin of the client, delivers the page it came with and raises `PaginationError` (a direct child of the root error, not an `ApiError`, with `request_path`) from the next read. A `Link` page is requested through `<operation>_page(<parameters>, page_url: nil)` that replaces the path with the absolute URL, so authentication, retries and the call hook apply, and the RFC 8288 parsing is `LinkHeader`. A next URL in the body is followed the same way (`Paginator.of_next_url`), and an absent, nil or empty URL ends the list. An offset list sends the offset past the items it received, a page-number list sends the page after the one it asked for, and both end on an empty page or when a declared `has_more` is false; an id cursor passes its `last_id` or `next_cursor` as the starting cursor and ends when `has_more` is false. Cancel by raising into or killing the reading thread.
- JSON Lines, JSON text sequences and server-sent events. An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), `application/json-seq` (and its `+json-seq` types) or `text/event-stream` has no buffered method and no `..._with_http_info`: it has `<operation>_stream(<parameters>, options = nil, stream_options = nil)` and returns a `JsonLinesStream` or an `SseStream`, each an `Enumerable` with `each` (so `lazy`, `first` and `take` work), an idempotent `close`, `status_code`, `headers` and a redacted `inspect`. `ServerSentEvent` is a `Data` value (`id`, `event` defaulting to `"message"`, `data`, `retry`, `raw`). `StreamOptions.new(idle_timeout:, max_reconnects:, reconnect_delay:, last_event_id:, max_event_bytes:)` takes milliseconds like the rest of the SDK. The parser (`EventStream::LineReader` and `SseParser`) reads through `ByteStream#read_partial`, which returns what has arrived instead of waiting to fill a buffer. Each SSE connection is a fresh pass through `invoke_api_for_result` (authentication, headers, then the hook), the reconnect wait is `SseStream.reconnect_wait_ms`, and the SSE request adds `Accept: text/event-stream`, `Cache-Control: no-cache` and `Accept-Encoding: identity` unless the caller set them. A JSON Lines stream keeps the `gzip, deflate` of a stream call and decodes it as the body arrives. A JSON Lines stream is a plain `Enumerable` rather than an `Enumerator::Lazy`; call `lazy` for one.
- A cookie parameter is sent raw when every character of its value is a legal RFC 6265 cookie-octet (printable ASCII except space, double quote, comma, semicolon and backslash). Any other value raises `ArgumentError` before the request is sent, so the caller pre-encodes it.
- The call hook is any object that responds to `start(info, headers)` and returns an observer that responds to `finish(outcome)`, or `nil`; there is no module to include. `CallInfo` and `CallOutcome` are `Data` values (`Data.define` needs the Ruby 3.2 floor, which the 4.0 floor includes), each in its own file, and `CallHook.chain(*hooks)` returns a hook that starts them in order and finishes their observers in reverse. `CallInfo` names the method `http_method`, because a `method` member would shadow `Object#method`. `CallInfo` carries `clock`, the clock the client was built with, and `CallOutcome` carries `duration`, the time on the client's clock from the moment the hook's `start` returns to the moment the outcome is known (read before `finish` runs), as an `ISO8601::Duration`; the hook's own time is not in it, and the duration includes building the request, authentication, retries, backoff and reading the body. A hook times a call from `duration`, and one that needs the start reads `clock` when the call starts. The hook is set with `Configuration::Builder#call_hook(hook)`, which refuses an object that does not respond to `start` with an `ArgumentError`, or with the `call_hook:` keyword of `Client.new`, `Client.with_token` and `Client.with_authenticator` (the client has no builder). `finish` runs from an `ensure`, so an interruption raised into the thread (`Interrupt`) is observed too and re-raised as it is; Ruby has no cancellation handle, so that is what "cancelled" means here. The hook's header changes are kept as a delta and put back on every transport retry and on the replay after a 401, where the fresh credentials still win over a hook header of the same name.
- The SDK ships no OpenTelemetry adapter. The traces API is stable, but the metrics API is a separate gem (`opentelemetry-metrics-api`) that is not, so the identical span, count and histogram promise is met by a recipe, a `TelemetryCallHook` class the README shows. The README prints it from the partial `call_hook_recipe.mustache`, and `test/call_hook_recipe_test.rb` includes the same partial, so the text a user copies is the text under test. It sets `error.type` to `cancelled` for a `SignalException` (`Interrupt` included). `TraceContextUtil` still injects the propagated trace context before `start`; the recipe injects it again for the client span, and its value replaces the first.
- A property that is a `$ref` with a `default` written beside it (an OpenAPI 3.1 sibling keyword) starts at that default: a referenced enum becomes the matching constant, so `StockItem.new(priority: 1).availability` is `Availability::ON_HOLD`, and a decoded body that leaves the property out gets it too.
- Testing your code: `interface _<Group>ApiInterface` in each group's `.rbs` and `interface _<Client>Interface` in `sig/infrastructure.rbs`; no runtime module (duck typing needs none, and Steep's `:test` target has core diagnostics off). The tests read the signature files and compare the interface members with `public_instance_methods(false)`.
- With `generateExamples` on, the gem ships `examples/quickstart.rb`, a script that requires the gem, builds a client with `Client.with_token` from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` (`ENV.fetch`, so a missing variable raises `KeyError`), calls the example operation and closes the client in an `ensure` block. `make examples` checks its syntax with `ruby -wc` and type-checks it with the Steepfile's `examples` target (default diagnostics), and `make examples-run` runs it with `-Ilib`. The README and SKILLS install line is `bundle add`.

A prefixItems tuple (OpenAPI 3.1) is a `Data` value (`Data.define`, so the Ruby 3.2 floor applies), named after its schema, with one reader per element: the element's title when it is a plain identifier unique in the tuple, otherwise `item0`, `item1` and so on. Each reader is typed by that element's normal mapping. A tuple is immutable and is built positionally or by name. On the wire it is a JSON array of exactly as many elements as the tuple declares: encoding writes them in index order, and decoding a shorter or longer array raises `Errors::SerializationError`, the error every malformed body raises.

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In Ruby a clock is any object that answers `now`, `monotonic` and `sleep(seconds)`, passed as the client option `clock:`; the default is `SystemClock`, and `jitter(false)` on the transport options builder turns jitter off. `TelemetryCallHook` takes no clock: it records the `duration` of each call, so its durations follow the client's clock. `StreamBody` takes `clock:` for its idle timeout and head wait. The `Timeout.timeout` that bounds one hop (`run_hop`) stays on real time.

```ruby
options = Petstore::Client::TransportOptions.builder.jitter(false).build
client = Petstore::Client::Petstore.new(authenticator, options, clock: clock)
```

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/openapi-generator-plus/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`) and the final headers, which it can read and replace, and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the response headers (a read-only `ResponseHeaders`, `nil` when no response arrived) and the error the caller receives (none on success). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `call_hook:` is the name to look for in this SDK.

```ruby
class TenantHook
  def start(_info, headers)
    headers['X-Tenant'] = 'a'
    nil
  end
end

client = Petstore::Client::Petstore.with_token('/api/v3', 'token', call_hook: TenantHook.new)
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options stay `timeout`, `headers`, `maxRetries` and `rawQuery` (D208).

```ruby
eu = Petstore::Client::Petstore.with_token('https://eu.api.example.com', 'eu-token')
us = Petstore::Client::Petstore.with_token('https://us.api.example.com', 'us-token')
```

Call `close` on each when you are done.

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#renaming-with-a-script)). A schema renamed to `Animal` is generated as `models/animal.rb`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `..._with_http_info` variant that returns the status code, the response headers (a `ResponseHeaders` with lower-cased names, every repeated line kept), the raw body and the decoded data. `headers.get(name)` returns the first value of a header, and `nil` when it is absent; `headers.get_fields(name)` returns an array of every value in order, so `get_fields('set-cookie')` holds every cookie and nothing is joined. Every failure that carries an HTTP response is an `ApiError` that holds the status code, the response headers and the response body. A live response object is not exposed for a buffered operation (a binary operation returns a `ByteStream`, see Streaming and [decisions](../decisions.md)); to see or change what goes over the wire, use the call hook above or the transport you supply.

```ruby
result = client.pet.add_pet_with_http_info(pet)
status = result.status_code
etag = result.headers.get('etag')
cookies = result.headers.get_all('set-cookie')
raw = result.raw_body

begin
  client.pet.add_pet(pet)
rescue Petstore::Client::Errors::ApiError => e
  puts [e.status_code, e.response_headers, e.response_body].inspect
end
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from Faker (`faker` ~> 3.5), a test-only dependency. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left empty and `contains` is not applied.

**Browser test.** The SDK has no browser target, so no browser test runs.

## Known limits

- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- A model never validates when it is constructed: a value of the wrong type, or an inline enum string the spec does not list, is held as given (a required property still has to be present and not `nil`). Decoding is where the check happens: a wrong type or an unknown enum value fails the decode loudly with `SerializationError`. See the type mapping above.
- A `BigDecimal` keeps no trailing zero of its own, so the SDK remembers the decimal places of each decoded value in a weak side table and writes `12.50` back as `12.50`; a `BigDecimal` you build yourself is written as it is.
- An overflowing double literal such as `1e400` decodes to Infinity.
- Faraday's default `net_http` adapter opens a connection per request. Connection reuse would need `net_http_persistent`, which is an open decision.
- SOCKS proxies are not supported; `proxy` accepts `http://` and `https://` only.
- Callbacks, webhooks, XML bodies, Link Objects and mutual TLS are out of scope. OpenAPI 3.1 and 3.2 support is tracked in the epics #96 and #49.
- The YARD documentation build (`yard --fail-on-warning`) is in the generated Makefile but no test runs it. No `LICENSE` file is generated.
- Operations are blocking only, as a plain method call, by decision D111. There is no asynchronous variant of an operation, because each SDK follows the style of its own language. Run the call on your own thread or task when you need concurrency.
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. A three-state type for PATCH-style APIs is declined for now.
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/openapi-generator-plus/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- A security requirement that names several schemes together (for example a bearer token and an API key) sends the credentials of all of them, by decision D116. The client must hold every credential of the requirement; an alternative the client holds only in part is used only when no other alternative is complete. A requirement that names one scheme works as before.
- The OpenID Connect authenticator sends a nonce and checks the `id_token` claims (nonce, issuer, audience, expiry), but does not verify the `id_token` signature, by decision D140. Signature verification can be added later without changing the public API, because the discovery document already gives the `jwks_uri`.

## Under review

These are ideas from a review of the type mapping against current Ruby. None is decided, and none changes what the SDK does today.

- Tighten model attributes from `Types::Any` to the real `dry-types`, but only if lenient decoding is not wanted. Otherwise the plan is to document `OPENAPI_TYPES` as the contract. This needs an owner decision.
- Keep `String` for `uuid`, `uri`, `email` and `hostname`. Ruby has no UUID class, and parsing a URI risks changing its text.
- Ruby 4.0 has no Temporal-like type, so `tod` and `iso8601` remain the libraries for time of day and duration.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. `OpenTelemetry.propagation.inject` reads `OpenTelemetry::Context.current` on the caller's thread (`Context.with_current`); no thread or fiber is created on the header path.
