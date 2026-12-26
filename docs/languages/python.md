# Python

The `python-plus` generator produces a Python package built on pydantic v2 models and an `async` API. This page covers what the generated SDK needs, how it maps OpenAPI types, the options the generator accepts, and where Python differs from the other eleven languages. For the type table across all languages see [../types.md](../types.md); for the pipeline see [../how-it-works.md](../how-it-works.md).

## Versions and support policy

The generated `pyproject.toml` declares `requires-python = ">=3.10"`, and the mypy setting `python_version = "3.10"` checks the SDK's own code against that floor, so a standard-library call that only exists on a newer Python fails the type check instead of failing on a user's machine. The generator's own tests run in the `python:3.14-alpine` image. The image is pinned because a floating tag moved to a release for which `zstandard` had no wheel.

The policy behind the floor is the oldest Python release that still receives security fixes. A review of the type mapping (see "Under review") found that Python 3.10 reached end of life on 2026-10-01, so the floor is now behind that policy. Whether to raise it is not settled.

## Type mapping

| OpenAPI | Python type | Notes |
|---|---|---|
| `integer`, `int32`, `int64` | `Int32` for `int32`, `Int64` for the others | A strict `int` with the bounds of its width, from `_types`. A string, a float, a boolean and a value outside the range are refused on decode. |
| `number` with `format: float` or `double` | `LaxFloat` | A strict float that also accepts an integral JSON number such as `5`. NaN and infinity are rejected. |
| `number` with no format, `format: decimal` | `JsonNumber` (`decimal.Decimal`) | The digits are kept exactly on decode. On encode the value is written as a bare JSON number, never a quoted string. A quoted number is rejected on decode. Every digit is kept on the way in and on the way out, in a model, a list and a body built from maps and lists (D204). |
| `boolean` | `StrictBool` | |
| `string` | `StrictStr` | |
| `string` with `format: date` | `CalendarDate` (`datetime.date`) | Read only as `YYYY-MM-DD` and only as a real day. |
| `string` with `format: date-time` | `OffsetDateTime` (a timezone-aware `datetime`) | A datetime without a timezone is rejected. It is written with exactly three fractional digits and a numeric offset such as `+00:00`, never `Z`. |
| `string` with `format: time` | `TimeOfDay` (`datetime.time`) | Written as `HH:MM:SS`, with milliseconds only when they are not zero. |
| `string` with `format: duration` | `ProtobufDuration` (`datetime.timedelta`) | The wire form is the protobuf-JSON form such as `3600s`, not ISO 8601. |
| `string` with `format: uuid` | `uuid.UUID` | Only the 8-4-4-4-12 form is read. A declared default is built as `uuid.UUID('...')`. |
| `string` with `format: uri` | `UrlStr` (a `str`) | Validated as an absolute RFC 3986 URI and returned unchanged, so the text round-trips byte for byte. `uri-reference` and `uri-template` stay plain strings. |
| `string` with `format: email`, `hostname` | `StrictStr` | No format validation. |
| `string` with `format: byte` | `Base64Bytes` (`bytes`) | Raw bytes in memory, base64 on the wire. Decoding is strict. |
| `string` with `format: binary`, file upload and download | `BodySource` for a raw request body, `ByteStream` for a response | The response is read as you consume it and the request body is sent as it is read, see Streaming. |
| `string` with `format: password` | `SecretString` | The value is masked in `repr` and `str()`, and the real value is sent on the wire. |
| `array` | `List[T]` | |
| `array` with `uniqueItems` | `Set[T]` | |
| `additionalProperties` map | `Dict[str, T]` | `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form object | `object` | |
| nullable or optional | `Optional[T]` | |
| `enum` | a class derived from `str` and `Enum` | |
| `oneOf`, `anyOf` | a pydantic `RootModel` wrapper | The chosen value is `actual_instance`. There is no `match` method, because Python checks no call before it runs (D1103). |

The mapping in the table comes from `BetterPythonCodegen.java` and the aliases in the generated `_types.py` and `_duration.py`.

A `prefixItems` tuple (for example `GeoPoint`, a number, a number and a string) is a native Python tuple alias, `GeoPoint = tuple[float, float, str]`, with each slot typed by its item's own mapping above. A model field that uses it is typed with the alias, so `Pet.location` holds a tuple. The JSON array is read and written by `ObjectSerializer`, which rejects an array of the wrong length with a `SerializationException`, the same error as any other malformed body. Items after the prefix are not modelled.

## Dependencies

Runtime dependencies are `urllib3` (2.8 or newer, below 3) and `pydantic` (2.11 or newer, below 3). The HTTP transport is a synchronous urllib3 `PoolManager`, called from the async API through `asyncio.to_thread`.

The async transport is an optional extra: `pip install <project-name>[httpx]` installs `httpx` (0.28 or newer, below 1). Only `<package>/_httpx_api_client.py` imports it, and only when `TransportOptions.async_transport` is on; see [Async transport](#async-transport).

Response decompression for `br` and `zstd` is an optional extra: `pip install <project-name>[compression]` installs `brotli` (1.0.0 or newer) and `zstandard` (0.23.0 or newer). The client imports them inside `try`/`except ImportError` and offers a codec in `Accept-Encoding` only when its package is installed. Without them the client still handles gzip and deflate.

The OpenTelemetry call hook is another optional extra: `pip install <project-name>[opentelemetry]` installs `opentelemetry-api` (1.20.0 or newer), the API package only and never the SDK. The core package never imports it; only `<package>/opentelemetry_call_hook.py` does, so importing the client works without it.

The development group in the manifest adds pytest, `pytest-asyncio`, mypy, ruff, sphinx, `pip-audit` (run by `make audit`, D181), the test containers library and `docker`, which the test bootstrap imports itself. These are not needed at runtime.

## Options

Pass options with `--additional-properties` or a config file. The options that every SDK takes are in the second table. The Python generator adds these:

| Option | Meaning |
|---|---|
| `packageName` | The import package name, for example `petstore_client`. |
| `projectName` | The published distribution name, for example `petstore-client`. It is the `name` in `pyproject.toml` and the product token in the default `User-Agent`. Defaults to `packageName`. |
| `packageVersion` | The version written to the manifest. Defaults to `info.version`, else `1.0.0`. |

### Options every SDK takes

The twelve generators register these options once and read them the same way (D1064). An empty value counts as not given.

| Option | Default | Effect |
|---|---|---|
| `repositoryUrl` | none | URL of the source repository, written to the package manifest, where the manifest has a place for it, and to the README |
| `homepageUrl` | `repositoryUrl` | URL of the project home page, written to the same places |
| `documentationUrl` | none | URL of the documentation, written to the same places |
| `issueTrackerUrl` | none | URL of the issue tracker, written to the same places |
| `authors` | the contact of the document, where the manifest has an author | names of the authors, separated by commas |
| `licenseId` | the license of the document, else `MIT` | SPDX identifier of the package license; it is also read under the name `license` |
| `licenseUrl` | the one of the document, else derived from `licenseId` | URL of the license text |
| `clientClassName` | `Client` | name of the client facade |
| `errorPrefix` | `OpenAPI` | prefix of the root error type; `Exception` is appended |
| `envVarPrefix` | the API title in upper snake case without a trailing `SDK`, else `API` | prefix of the environment variables that the credentials default from |
| `sseTerminator` | none | the `data` value that ends an event stream and is not delivered, such as `[DONE]`; printable ASCII without quotes, backslashes, braces, `$` or `#` |
| `pagination` | `auto` | `auto` generates a pages method for each paged list operation, `off` generates none |
| `paginationOverrides` | none | a JSON object that maps an operation id to `none` or to its paging style and property names; it beats detection |
| `exposedExtensions` | none | comma-separated `x-` extension names of an operation that the SDK documents on it |
| `threeStateOptional` | `false` | keep an absent key, a null and a value apart in the optional nullable properties of a JSON PATCH body ([D460](../decisions.md)) |
| `codeSamples` | `false` | also write the calls of `REFERENCE.md` to `code-samples.overlay.yaml`, an OpenAPI Overlay of `x-codeSamples` ([D970](../decisions.md)) |
| `generateExamples` | `false` | emit `examples/quickstart`, one complete program that calls an operation |
| `generateTests` | `false` | emit the full test suite, including the petstore-coupled tests (the golden only; a client never needs it) |
| `generateUnitTests` | `false` | emit only the spec-independent unit tests |
| `skipFormatter` | `false` | leave the files as the templates write them and start no formatter container |
| `generationThreads` | the number of processors | number of threads for the work that is independent per file |

- **Secrets (D288).** A `format: password` property is a `SecretString` (`petstore_client.secret_string`; `str()` and `repr()` print `***`, `expose()` returns the value). It replaces the old `PasswordStr` alias. The model field reads a plain string or a `SecretString` and writes the plain string in JSON, so the wire bytes do not change. `ApiKeyAuthenticator`, `BasicAuthenticator`, `BearerAuthenticator` and the per-scheme authenticators take the credential as a `str` or a `SecretString` and hold it as a `SecretString`.

## Credentials and environment variables

Every authenticator the generator writes for a security scheme (for example `PetStoreBearerAuthenticator`) takes its credentials from the constructor, and falls back to an environment variable. The order is fixed:

1. The argument you pass wins, even an empty string (the authenticator then rejects it with its own message).
2. Otherwise the environment variable, read once when the authenticator is built. An empty variable counts as unset.
3. For a bearer scheme, `token_provider` (a callable that returns the current token and runs for every request) is an alternative to `token`. It wins over the environment variable, and giving both `token` and `token_provider` raises `ValueError`.

A credential found in none of these places raises `ValueError` when the authenticator is built, naming the variable, so the failure comes before the client exists and not on the first request.

The variable for a field is `{PREFIX}_{FIELD}` in upper snake case, for example `ACME_TOKEN`, `ACME_API_KEY`, `ACME_USERNAME`, `ACME_CLIENT_ID`. `{PREFIX}` is the `envVarPrefix` option, or else the API title without a trailing `SDK`. When two schemes have a field of the same name, each name also carries the scheme id (`ACME_SERVICE_TOKEN_TOKEN`) so that no scheme reads another's secret. The generated README lists the exact names for the API. `Client.with_token()` reads `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` in the same order. The base authenticators (`BearerAuthenticator`, `BasicAuthenticator`, `ApiKeyAuthenticator`) and the OAuth2 classes they build on take explicit values only; the environment is read by the per-scheme classes.

HTTP Digest (D192): a `type: http, scheme: digest` scheme gets a `DigestAuthenticator(host, username, password)`. The first request goes without credentials; the base API answers the 401 `WWW-Authenticate: Digest` challenge and replays the request once (buffered and streaming), and later requests carry the answer up front with the nonce count incremented. MD5 and SHA-256 come from `hashlib`; no dependency was added. Negotiate is not supported.

## Idiom notes

- **Sharing a client (D201).** One `Client` (and the `DefaultApiClient` under it) is safe to share across threads: build it once and use it from every thread, and each call gets the response to its own request. Per-call state lives in the call and urllib3's `PoolManager` pools the connections.
- Every operation takes an optional trailing `options` argument, an Options object (`<Operation>Options`), even one with no parameters and no security. Besides the operation's own parameters it carries `timeout` (milliseconds, at least 1), `headers` (they replace a default header of the same name), `max_retries` (at least 0; `0` turns retrying off), `raw_query` (query text appended after the encoded query parameters exactly as written; only URL query characters and complete percent-encodings, anything else raises `ValueError` before the request is sent), `raw_body` (a `Mapping[str, Any]` merged into a JSON object body, D405), `omit_headers`, `request_url` (D961, D966) and `should_retry` (D1101) for that call only. There is no per-call authenticator: the credential is set on the client, per security scheme. A custom `ApiClient` owns its own timeout, so only the other settings reach it. The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- An operation whose success response declares headers (other than `Content-Type`) also gets a frozen dataclass `<Operation>ResponseHeaders` in `api/options/`, one `Optional` field per header typed `str`, `int`, `float`, `bool` or a `List` of them, and `<Operation>ResponseHeaders.from_headers(result.headers)` reads the declared headers case-insensitively, raising `SerializationException` for a value that does not parse (D168). A 4xx, 5xx or default response that declares headers also gets its own `<Operation><Status>ResponseHeaders` type, read the same way from the error's response headers (D295).
- **Streaming.** An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream`, an async context manager and async iterator of `bytes`, from the one operation method (there is no second method), and `..._with_http_info` returns `ApiResult[ByteStream]` with an empty `raw_body`. When another success status of the operation answers with JSON, the method returns the union of the success bodies instead, read in full, and its binary member holds the bytes (D1067). A `ByteStream` has `status_code`, the lower-cased `headers`, `read(n)` (up to `n` bytes as soon as some arrive, `b''` at the end), `read_all()` (reads the rest and leaves the stream closed), an idempotent `close()` that aborts the connection instead of draining it, and a `repr` that shows only the status and the bytes delivered. The transport gets a second interface, the `runtime_checkable` Protocol `StreamingApiClient` with `send_streaming(method, url, headers, body, idle_timeout)`, which returns an `ApiStreamResponse` (status code, headers, open body); a custom `ApiClient` that only implements `send_request` keeps working for buffered calls, and a stream call on it raises `NotImplementedException` naming it. `DefaultApiClient` runs the buffered call's header phase and `BaseApi` its retries, redirects and token refresh up to the headers: the `timeout` ends at the response headers, `TransportOptions.builder().idle_timeout(milliseconds)` (default 60 seconds, `0` or `None` disables) bounds the gap between two reads of the body and raises `NetworkTimeoutException`, and nothing is retried after the first body byte. A non-2xx status raises the usual typed error with its body read up to 64 KiB. A reset, or a body shorter than its `Content-Length`, raises `StreamException` (a `NetworkException`, status 0). `client.close()` cancels the streams still open; their next read raises `RuntimeError` ("ApiClient has been closed and can no longer send requests"). 
- **Argument order.** The arguments follow the shared order in [how it works](../how-it-works.md): the path parameters, then the required arguments, then the optional ones. A required argument never follows a default one, which Python rejects. The operation passes its request body to the `_with_http_info` method by keyword, so the order inside the call cannot shift an argument.
- **Uploads.** An operation whose request body is raw binary takes a `BodySource` (in the SDK package) in every signature (the operation, `_with_http_info`, the `Protocol`): `BodySource.of(bytes)`, `BodySource.of_file(path)` and `BodySource.from_factory(factory, length=None)` are replayable, `BodySource.once(stream, length=None)` is single use. A stream is a binary file object, an iterable of `bytes` or an async iterable of `bytes` (read on the event loop of the call); the constructors take the native types, so the wrapper costs one line at the call site. The body is sent as it is read, never buffered: a known length sends `Content-Length`, an unknown one is chunked. A replayable body is opened again for a retry after a 5xx, a 429 or a network error and for a 307 or 308; a single-use body is never retried (the original error is raised unchanged), a redirect that would need it again raises `ApiException` with `Refusing to replay a streamed request body`, and a 401 token refresh and an SSE reconnect follow the same rule. The SDK never closes a stream passed to `once`, and closes what it opened from a file or a factory when the send is over. `repr` shows the kind and the length, never the content or the path. A custom `ApiClient` receives the `BodySource` as the `body` and reads it with `open()`, which returns an iterator of `bytes` with `close()`. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.
- **Pagination.** A GET list that the shared detector finds paged (a token cursor, an id cursor, an offset and limit, a page number, a `Link` header declared on the response, or a next URL in the body; D123, D124) has `<operation>_pages(...args, options=None)` beside its plain method, in the class and in its `Protocol`. It is a plain `def`, not a coroutine, and returns `Paginator[T, C]` (`T` the item type, `C` the cursor type, `int` for an offset or a page number, `None` for a `Link` or next URL list), whose `__aiter__` and `items()` are async iterators of the items and whose `pages()` is an async iterator of `Page[T, C]`, a frozen dataclass of `items`, `next_cursor` (`None` on the last page, always `None` for `Link` and for a next URL in the body) and `result` (the `ApiResult` of the page). The cursor is an optional query parameter, so it lives in the `<Operation>Options` dataclass, and `dataclasses.replace` gives each page its own cursor and leaves the caller's options untouched. The method sends nothing; each `items()`, `pages()` or `async for` builds a fresh page iterator, so a second loop starts again, a page is an ordinary `_with_http_info` call (so cancelling the awaiting task aborts the page in flight), and a failed page raises from the read that needed it and ends the iteration. A cursor equal to the one just sent, or a `Link` that points back at the page just read or leaves the origin of the client, delivers the page it came with and raises `PaginationException` (a direct child of the root exception, not an `ApiException`) from the next read. A `Link` page is requested through a private `_<operation>_page(...args, page_url=None)` that replaces the path with the absolute URL, so authentication, retries and the call hook apply to it unchanged; the link is parsed per RFC 8288 in `link_header.py`.
- **Pagination ends and resumes.** How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.
- **Pagination by next URL.** A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.
- **JSON Lines, JSON text sequences and server-sent events.** An operation whose success response is `application/x-ndjson`, `application/jsonl`, `application/jsonlines`, `application/json-seq` (and its `+json-seq` types), a `multipart/mixed` that declares an item schema (one item per part) or `text/event-stream` has no buffered method and no `_with_http_info` variant, in the class or in its `Protocol`. It has `<operation>_stream(...args, options=None, stream_options=None)` returning `JsonLinesStream[T]` or `SseStream[T]`, an async iterator and async context manager with `status_code`, the lower-cased `headers`, an idempotent `close()` and a `repr` that never shows the data; `await` of the method sends the first request, so its failure is raised there. `StreamOptions` is a frozen dataclass of `idle_timeout`, `max_reconnects`, `reconnect_delay`, `last_event_id` and `max_event_bytes`, all `None` for the default. `ServerSentEvent[T]` is a frozen dataclass of `id`, `event` (`'message'` by default), `data`, `retry` and `raw`. The grammar is WHATWG (`event_stream.py`: `LineReader`, `SseParser`); an event stream reconnects as the README says, with a fresh `_invoke_api_for_stream` call per connection (so the hook, headers, authentication and 401 replay run again), `Last-Event-ID` only when the id is not empty, and a wait of the server `retry`, `Retry-After` (429, 502, 503, 504) or `reconnect_delay` doubling to 30 s with jitter. An SSE request sends `Cache-Control: no-cache` and `Accept-Encoding: identity` unless the caller set them; a gzip, deflate (and br or zstd when installed) body is decoded as it arrives, and a corrupt one raises `ApiException` with the real status and the decoder error as its cause. The `sseTerminator` generator option ends the stream at a matching `data` value.
- The client takes one optional credential per distinct security scheme, as a keyword argument named after the scheme in snake case (`Client(pet_store_bearer=..., admin_basic=...)`), plus an optional default `authenticator` that serves an operation no scheme credential matches. Each operation uses the credential of the first scheme its own spec lists that you configured; an operation with `security: []` sends none. With no matching credential and no default, no credential is sent. The base URL comes from the first credential given, `authenticator` first, and a client built with none raises `ValueError`. Every credential that needs the transport (OAuth 2 and OpenID Connect) is given the client's own.
- **Security scheme metadata (D190).** A security scheme marked `deprecated: true` gets a sentence saying so in its generated authenticator's doc comment (no deprecation attribute), and a scheme that declares `oauth2MetadataUrl` exposes that URL on its authenticator as the class attribute `METADATA_URL: ClassVar[str]`; it is not fetched.
- **Device authorization flow (D191).** A scheme with a `deviceAuthorization` flow gets an `OAuth2DeviceAuthorizationAuthenticator`: `request_device_authorization()` returns a frozen `DeviceAuthorization` dataclass to show to the user, and `poll_for_token()` blocks until the approval; until a token is polled `get_auth_headers()` raises `RuntimeError('Must call poll_for_token() before making API requests')`.
- A cookie parameter is sent exactly as given when every character is a legal RFC 6265 cookie-octet; otherwise the call raises `ValueError` before anything is sent, so percent-encode the value yourself.
- **Undocumented fields and endpoints (D405).** `raw_body` (`Mapping[str, Any]`) on every Options object is merged into the top level of a JSON object body after the documented properties, in the order of the map; a key equal to a documented wire name replaces that value in place, and the documented text keeps its bytes (`_merge_raw_body` in `base_api.py` splices the serialized JSON). An operation with no body sends the map as the whole body with `Content-Type: application/json`; an empty or `None` map adds nothing; a form, multipart, binary, array or scalar body raises `ValueError("rawBody can only be added to a JSON object body")` before anything is sent. `await client.request(method, path, query=None, headers=None, body=None, options=None)` sends a call the specification does not describe through the same `BaseApi` pipeline (client authenticator, default headers, call hook with operation id `request` and the path as URL template, retries, redirects, timeout) and returns an `ApiResult[Any]` whose `data` is the decoded JSON when the response is JSON and not empty, else `None`. `options` is a `RequestOptions` (`timeout`, `max_retries`, `credential_origins`, `omit_headers`, `should_retry`; cancel by cancelling the awaiting asyncio task). An absolute URL is sent as written. It carries the client's credential only when its scheme, host and port are those of the base URL or of an origin given with `RequestOptions(credential_origins=["https://files.example.com"])`; to any other origin the request goes out without it (D950). A method outside GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS and TRACE raises `ValueError("Unsupported HTTP method '<method>'")`, a path that neither starts with `/` nor is an absolute http(s) URL raises `ValueError("The path must start with '/' or be an absolute URL")`. A non-2xx answer raises the typed error of its status. The method is also on `ClientProtocol`.
- Every operation is `async def`. Cancelling the awaiting asyncio task aborts the call. `TransportOptions.builder().cancellation_token(token)` sets a client-level `CancellationToken` (`cancel()`, `cancelled`) that aborts every call of the client in flight, and refuses later ones, with a `RuntimeError` whose message is `The call was cancelled`, never a timeout; it is merged with the per-call cancellation, so either one cancels the call (D202). It covers a streamed body for its whole life: cancelling it while the body is open aborts the connection, and the next read raises the same error. The blocking socket read runs in a worker thread and cannot be interrupted part way.
- **Response decoders.** `TransportOptions.builder().content_decoder(name, decoder)` registers a decoder (`Callable[[bytes], bytes]`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205).
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `request_content_type` argument takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes. An operation whose success response declares several media types with different schemas also gets one extra method per non-primary type, named by the suffix table (`get_pet_photo_jpeg` for `image/jpeg`), that sends only that type in `Accept` (D294).
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`set_pet_avatar`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`set_pet_avatar_jpeg` for `image/jpeg`, `set_pet_avatar_png` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. An OAuth2 client-credentials or password authenticator requests and caches its token per scope set, so a call to such an operation is sent with a token for those scopes (D279).
- `TransportOptions` takes `max_response_bytes` (off by default): a buffered response whose body, raw or decompressed, passes it fails with `ResponseTooLargeException` (D138). `DefaultApiClient` counts the bytes as `read1` returns them and decodes gzip and deflate through `zlib` with a `max_length`, brotli with its output limit and zstd in small input pieces, so decoding stops once the limit is passed; the connection is dropped, not drained.
- Supply your own urllib3 `PoolManager` with `TransportOptions.builder().pool_manager(pool)`, or with the `pool_manager` argument of `Client` and `DefaultApiClient`. It owns its proxy and TLS settings, so combining it with `proxy`, `ca_cert_path` or `verify_ssl(False)` raises `ValueError` when the options are built, or when the client is made if you pass it there (D421, D1000). The SDK never closes a manager it did not create.
- The client works as a context manager and also has `close()`. Closing is graceful and idempotent: the client is marked closed at once, calls already in flight (retries and token requests included) run to their end, the `PoolManager` the SDK created is released when the last of them completes, and a call started afterwards raises `RuntimeError` (`ApiClient has been closed and can no longer send requests`). A `pool_manager` you supplied is never closed. Abandoning one call is done by cancelling the asyncio task that awaits it.
- Constructing a model never validates and never raises on a value: a value that fits its field is coerced (a list given for a set field becomes a set), and one that does not, such as a wrong type, an unknown enum string or a value outside a constraint, is kept as given and sent. A required field left out raises `TypeError`. Validation, and the loud failure on an unknown enum value, happen when a document is decoded (`SerializationException`, or `pydantic.ValidationError` from `model_validate`).
- **Decode errors.** The text of the `SerializationException` ends with the path of the value when it is nested in the body, such as `(at items[2].price)` (D452). When a body has several failures the path is the one of the first that pydantic lists.
- Decoding checks types, required properties and enum values, and does not enforce `pattern`, length, range, `multipleOf` or item-count keywords, like the other eleven (D210); an `int32` property still refuses a value outside the 32-bit range.
- `model.copy_with(**changes)` returns a changed copy and takes attribute or wire names; a name the model does not declare raises `TypeError` naming it (D213). The copy is shallow and not validated.
- `Configuration` and `TransportOptions` are frozen dataclasses with a builder and also a public constructor. Their `repr` hides the proxy password and any default header named `Authorization`, `Proxy-Authorization` or `Cookie`, or containing `key`, `token` or `secret`.
- `Configuration` takes `validate_constraints` (a dataclass field and `Configuration.builder().validate_constraints(True)`), `False` by default (D189). Because construction never validates, a body built with values outside its constraints is sent as given unless the option is on. When it is on, the request body of every call is checked before the call hook runs and before anything is serialized or sent, against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of every model it holds or lists, and the first violation raises `ValueError` with the message `Invalid request body: <path> <rule>` (for example `Invalid request body: parts[1].level must be greater than or equal to 0`). Lengths count code points and a pattern is an `re.search`; a pattern `re` cannot compile is not enforced. The check is the private `<package>/_constraint_validator.py`; decoding keeps validating through pydantic whatever the option says.
- **Idempotency key.** `TransportOptions.builder().idempotency_header("Idempotency-Key")` (off by default) names a header that carries one generated UUID version 4 on every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call, before the call hook starts, and every retry, redirect hop (another origin included) and replay after a `401` sends the same value. A header of that name in the default or the per-call headers, in any case, is kept instead. A name that is not a valid header name is refused with `ValueError` (D450). A custom `ApiClient` carries no transport options, so its calls get no key.
- **SDK version (D409).** `__version__` of the package is the version of the SDK, the one the default `User-Agent` and the telemetry scope carry.
- **Request controls (D960 to D966).** `BodySource.with_filename` and `with_content_type` name a multipart file part. The per-call options `omit_headers` (a list of names) and `request_url` leave a default header out of one call and run an operation against a URL the server returned (a `ValueError` for anything but an absolute http or https URL). `TransportOptions.builder().attempt_header(name)` numbers every send and `compress_requests(True)` gzips the serialised bodies with the standard `gzip` module; both are off by default. Every operation has `<operation>_as_request`, a coroutine because an authenticator may fetch a token, which returns a `BuiltRequest` and sends nothing, and an operation with a decoded body has `<operation>_with_streaming_response`, which returns a `ByteStream`. A transport of your own takes no names, so `omit_headers` leaves out the default headers of the configuration there and that transport keeps its own.
- **Retry decision.** `should_retry` (a `Callable[[RetryInfo, bool], bool]`) on the per-call options decides for one call whether a failed attempt is sent again (D1101), and an operation whose document sets `x-fern-retries: {disabled: true}` is sent once (D1102). It is a plain function called on the event loop, so it must not block.
- **Default query parameters (D1100).** `Client(authenticator, default_query_params=params)`, or `Configuration.builder().default_query_params(params)`, adds query parameters to every request except the OAuth2 token and OpenID Connect discovery requests; one the call sends itself under the same name wins.
- **Retry notification.** An observer that has a `retry` method, the shape of the `RetryObserver` protocol, is also told of each retry: `retry(info)` runs before the wait with a `RetryInfo` of `attempt` (1 for the first send), `delay` (a `timedelta`, as `CallOutcome.duration`), `status_code` (`0` when no response arrived) and `error` (`None` when a status caused the retry). It is a second protocol, so an observer written against `CallObserver` keeps working and type-checking (D451).
- One optional call hook runs around every operation call. `CallHook` and `CallObserver` are `Protocol` classes, `CallInfo` (`operation_id`, `method`, `url_template`, `url`, `server_address`, `clock`) and `CallOutcome` (`status_code`, `headers`, `error`, `duration`) are frozen dataclasses, and `chain(*hooks)` combines hooks. Set it with `Client(authenticator, call_hook=hook)` or `Configuration.builder().call_hook(hook)`. `start` and `finish` are plain functions called on the event loop, so they must not block. Because the headers are rebuilt for every send, the edits a hook makes are kept and applied again to each rebuilt set; the fresh authentication headers of a replay after a `401` still replace a hook header of the same name. `OpenTelemetryCallHook(tracer_provider=None, meter_provider=None)` in `<package>.opentelemetry_call_hook` records the span, `http.client.request.count` and `http.client.request.duration` (the outcome's `duration`, in seconds); it writes `traceparent` itself.
- Models accept either the attribute name or the wire name in the constructor.
- Error constructors take an optional `cause`, which also sets `__cause__`.
- Server URLs are module constants `SERVER_0`, `SERVER_1` and so on, with one `Enum` per server variable; `by_name(name)` returns the server an OpenAPI 3.2 document names and raises `ValueError` for an unknown name.
- Names follow PEP 8: snake_case operations, attributes and modules.
- Testing your code: `<Group>ApiProtocol(Protocol)` in the group file and `ClientProtocol(Protocol)` in the client file, both exported from `__init__`. `PetApi` is not changed: it satisfies the protocol structurally, and a fake subclasses the protocol so only the operations it fakes are written (the stubs return `None`).
- With `generateExamples` on, the package ships `examples/quickstart.py`, a script that builds a client from `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN`, calls the example operation inside `with ... as client:` and runs through `asyncio.run(main())`; `make examples` type-checks everything under `examples/` with mypy and byte-compiles it, and `make examples-run` runs the quickstart. `pyproject.toml` packages only the SDK package, so `examples/` never ships in the wheel.
- `REFERENCE.md` lists every operation with an example that passes what the operation requires (D970). A value no example can make up, such as a file or a string with a pattern, is an argument of the example's function, and a deprecated operation has its deprecation text instead of a call. The examples are compiled with the fences of the README. With `codeSamples` on, the same calls are also written to `code-samples.overlay.yaml`, an OpenAPI Overlay that adds them to the document as `x-codeSamples`.
- The reason, the replacement, the version and the removal date of a deprecated operation, read from `x-speakeasy-deprecation-message`, `x-speakeasy-deprecation-replacement` and `x-ms-deprecation`, are in the `.. deprecated::` note of the docstring, on the class and on the protocol (D971).
- An operation marked `alpha`, `beta` or `preview` by `x-fern-availability` says in its documentation that it is a pre-release (D972). The language has no marker for it that leaves a caller's build alone, so the documentation is all there is.
- `set_token_params(params)`, `set_token_listener(listener)`, `restore_token(token)` and `revoke_token(revocation_url=None)` are on every OAuth2 authenticator that asks for tokens and on the OpenID Connect one (D951 to D953). The listener is a plain function that takes an `OAuth2Token`; an error it raises is raised by the call that obtained the token. `refresh_token` and `expires_at` of an `OAuth2Token` are `None` when the server gave none.
- `set_revocation_url(url)` sets the URL that `revoke_token` uses when it gets none; the authenticator of a scheme that declares `x-revocation-url` starts with it (D954). With no URL, the call raises `ValueError` before anything is sent.
- `OAuth2TokenManager.stop()` ends the manager: a later token request raises `OAuth2TokenException` with the message "The token manager has been stopped." and sends nothing. Stopping twice does nothing.
- **Three states in a PATCH body (D460).** With `threeStateOptional` on, an optional nullable property of a JSON `PATCH` body is an `Optional[T]`: an argument that is not passed is absent, `None` is null, and `model_fields_set` tells them apart. An absent one is not written, a null one is written as `null`, and no optional property of such a body takes its schema default.

Ordered multipart bodies (OpenAPI 3.2, D287). A multipart request body whose schema is an array, or that declares `itemSchema`, takes one ordered `list` argument typed by the item schema, with no wrapper type. Part `i` is sent with the Content-Type and headers of `prefixEncoding[i]`, and every later part with `itemEncoding`. A part has no `name` in its Content-Disposition. An encoding one level inside a part is supported: the part is sent as a multipart body of its own, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list, and a binary property of a named nested body is sent as base64 text in that JSON form.

A multipart part whose Encoding Object lists several content types or a range takes an optional `<part>_content_type` argument on its Options object, checked against that list before anything is sent (D297). A multipart part header whose value the document does not fix takes an optional `<part>_<header>` argument, such as `note_x_note_id`, sent after the fixed headers when set and refused with `SerializationException` when it holds a line break or other control character (D298).

## Async transport

The operations are `async`, and by default each one is sent with urllib3 on a worker thread. `TransportOptions.builder().async_transport(True)` sends them on the event loop with httpx instead ([D982](../decisions.md#d982-python-can-send-on-the-event-loop-with-httpx)). It is off by default, so the SDK needs nothing but urllib3 and pydantic.

```python
options = TransportOptions.builder().async_transport(True).build()
client = Client.with_token("https://api.example.com", "token", options)
```

- **What it changes.** A call that waits holds no thread. On a machine with 4 cores, 300 calls of half a second each took 19 seconds with the default transport and 1.1 seconds with this one.
- **What stays.** The operations, their options, the errors, the retries, the redirect rules, the timeouts, cancellation, the streams and the bytes on the wire. `DefaultApiClient` holds the rules of a call as steps, and each transport only performs them. HTTP/2 is off in both.
- **Event loops.** A connection belongs to the loop that opened it. One client can be used from several loops, each with its own connections. Close the client while its loop still runs, so put `with` inside the coroutine you pass to `asyncio.run` and not around it. After the loop has ended, the sockets are closed when Python frees them, and it can report them as unclosed.
- **Limits.** The number of connections in use has none, so bound your own concurrency when the server needs it. Up to 100 idle connections are kept for each loop.
- **Worker threads that remain.** `get_auth_headers` of an authenticator, which may fetch a token with urllib3, the reads of a file or stream request body, and the decoding of a response body over 64 KiB.
- **Refused.** `pool_manager` together with `async_transport` is a `ValueError`, and `async_transport` without httpx is an `ImportError` that names the extra. Both are raised when the client is built.

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In Python a clock follows the `Clock` protocol (`now()`, `monotonic()`, `sleep(seconds)` and `async asleep(seconds)`) and is passed as the client keyword `clock=`; the default is `SystemClock()`, and `jitter(False)` on the transport options builder turns jitter off. The OpenTelemetry hook has no clock of its own: it times each call with the outcome's `duration`, which the SDK measures on the client's clock. A hook that needs the start of a call reads `info.clock`, the clock the client was built with. With the system clock the idle timeout of a streamed body is the socket timeout, and no thread is started. An injected clock adds a watchdog for each read: once the clock has moved on by the idle timeout the body is aborted, and the socket timeout stays as the outer safety net.

```python
from petstore_client.clock import SystemClock  # the default; any object with now(), monotonic(), sleep() and asleep() works
client = Client(authenticator, TransportOptions.builder().jitter(False).build(), clock=SystemClock())
```

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/kaminoid/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`, `clock`) and the final headers, which it can read and replace, and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the lower-cased response headers (none when no response arrived), the error the caller receives (none on success) and the `duration`, the time from the moment `start` returns to the end of the call, on the client's clock (the time `start` itself takes is not counted; the end is read before `finish` runs). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `CallHook` is the name to look for in this SDK.

```python
class TenantHook:
    def start(self, info: CallInfo, headers: dict[str, str]):
        headers['X-Tenant'] = 'a'
        return None

client = Client(authenticator, call_hook=TenantHook())
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Logging every call

The SDK logs nothing unless you add the logging hook: `Client(authenticator, call_hook=LoggingCallHook())`. It is exported from the package. It writes to the logger `petstore_client` of the standard `logging` module, or to one of your own with `LoggingCallHook(logger)`.

A call then writes one `DEBUG` record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one `WARNING` record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). At level 5, below `DEBUG`, it also writes the names of the headers, never their values. The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.request_body_size`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect `logging` to OpenTelemetry in your application. The decision is D1123 in [decisions](../decisions.md).

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options are `timeout`, `headers`, `omit_headers`, `max_retries`, `raw_body`, `raw_query`, `request_url` and `should_retry` (D208, D405, D961, D966, D1101). `request_url` runs one call against a URL that a server returned; it is not a way to reach another region, because the credential stays at the origin of the base URL.

```python
with Client.with_token("https://eu.api.example.com", "eu-token") as eu, \
        Client.with_token("https://us.api.example.com", "us-token") as us:
    ...
```

Closing one client does not affect the other.

### Renaming types, fields and parameters

An operation named after a builtin that a signature annotation names (`object`, `str`, `int`, `float`, `bool`, `bytes`) takes the reserved-word escape, so the method does not hide the type.

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#normalising-the-specification)). A schema renamed to `Animal` is generated as `models/animal.py`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `..._with_http_info` variant that returns the status code, the response headers (a `ResponseHeaders`, with lower-cased names), the raw body and the decoded data. `headers.get(name, default=None)` returns the first value of a header, or `default` when it is absent; `headers.get_all(name)` returns a tuple of every value in order, so `get_all('set-cookie')` holds every cookie and nothing is joined. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A live response object is not exposed, because that would need streaming (see [decisions](../decisions.md)); to see or change what goes over the wire, use the call hook above or the transport you supply.

```python
result = await client.pet.add_pet_with_http_info(pet)
status = result.status_code
etag = result.headers.get("etag")
cookies = result.headers.get_all("set-cookie")
raw = result.raw_body

try:
    await client.pet.add_pet(pet)
except ApiException as e:
    print(e.status_code, e.response_headers, e.response_body)
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from Faker (`faker` >=30.0), a test-only dependency. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left out of that loop and covered by its own GeoPoint tests, and `contains` is not applied.

**Browser test.** The SDK has no browser target, so no browser test runs.

## Known limits

- Model names: a schema key is named by the shared rule in all twelve SDKs: the whole key in PascalCase, accents removed, `Model` and a hash when no letter or digit is left, and at most 128 characters (D296, [comparison](../comparisons/model-names.md)).
- The OpenTelemetry hook takes no clock argument: it records the outcome's `duration`, which follows the clock passed to the client.
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- With the default transport a call occupies a worker thread of the event loop until its response is read, so at most `min(32, cores + 4)` calls run at once and the others wait. Turn on `async_transport` for more ([Async transport](#async-transport), D982).
- A JSON, text or form request body and a JSON, text or form response body are held in memory. A binary, JSON Lines, JSON text sequence or server-sent events response is a stream, and a raw binary request body is sent from a `BodySource` as it is read; a multipart body streams its file parts (see Uploads).
- Constructors accept the attribute name, but mypy reports `Metadata(created_at=...)` because pydantic types `__init__` by alias.
- SOCKS proxies are rejected at construction, and proxy environment variables are ignored on purpose; only `TransportOptions.proxy` is used.
- Callbacks, webhooks, XML bodies, Link Objects and mutual TLS are out of scope. OpenAPI 3.1 and 3.2 support is tracked in the epics #96 and #49.
- The generated documentation build (`make docs`) exists but no test runs it, and the Makefile type-check target is named `typecheck`.
- No `LICENSE` file is generated.
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. The `threeStateOptional` option adds one for PATCH bodies (D460).
- Operations are asynchronous only, as `async def` coroutines, by decision D111. There is no blocking variant of an operation, because each SDK follows the style of its own language. Call it from your language's async machinery.
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/kaminoid/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- A security requirement that names several schemes together (for example a bearer token and an API key) sends the credentials of all of them, by decision D116. The client must hold every credential of the requirement; an alternative the client holds only in part is used only when no other alternative is complete. A requirement that names one scheme works as before.
- The OpenID Connect authenticator sends a nonce and checks the `id_token` claims (nonce, issuer, audience, expiry), but does not verify the `id_token` signature, by decision D140. Signature verification can be added later without changing the public API, because the discovery document already gives the `jwks_uri`.
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.

## Under review

These are ideas from a review of the type mapping against current Python. None is decided, and none changes what the SDK does today.

- Raise the floor to Python 3.11, because 3.10 is past end of life. That would allow `enum.StrEnum` in place of the `str, Enum` classes, `datetime.UTC` and the standard `tomllib` for the tests.
- Write annotations with built-in generics and `X | None` instead of `List`, `Dict`, `Set` and `Optional`. This works on 3.10 and does not change the floor.
- Use `frozenset` for `uniqueItems` so frozen models hash without the helper that freezes sets today. This needs a test of pydantic strict JSON handling.
- Type free-form objects as `Any` rather than `object`, so mypy allows attribute access.
- Not planned for now: `frozendict` (Python 3.15) and `uuid7` generation (3.14), because both are above the floor and the SDK generates no ids.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. `inject` reads the `ContextVar` context of the awaiting task (`use_span` or `context.attach`); headers are built in the coroutine, not offloaded.
