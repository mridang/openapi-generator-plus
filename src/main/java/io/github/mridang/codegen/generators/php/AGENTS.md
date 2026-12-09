# PHP SDK generator

This folder holds `BetterPHPCodegen` (generator name `php-plus`), which turns an OpenAPI document into a Composer package whose namespace is `invokerPackage` and whose sources live under `lib/` (PSR-4, one class per file). The generated SDK sends requests through the Symfony HTTP client (`DefaultApiClient`) or, when the caller injects one, any PSR-18 client (`Psr18ApiClient`), serialises with Symfony Serializer and `php-ds` collections (`\Ds\Vector`, `\Ds\Set`, `\Ds\Map`), and tests with Pest 4 (parallel) over PHPUnit 12. The floor is PHP 8.3, the oldest release that still gets security fixes (the manifest requires `ext-curl`, `ext-json`, `ext-mbstring`, `ext-zlib`; `format: uri` is a `string`, the native URI type needs 8.5). The shipped tooling is php-cs-fixer (`@PSR12`), PHP_CodeSniffer (PSR-12), PHPStan level 9 with peststan over sources and tests (with `phpVersion: 80300`, so a function newer than the floor fails), and Rector (`UP_TO_PHP_83`, code quality, dead code, early return, type declarations). Cross-language rules are written once in the shared file; this file states only how php realises them. Decisions marked "pending in the golden" are settled but not yet implemented in the checked-in golden.

## Read first

- Shared cross-language rules: [`../AGENTS.md`](../AGENTS.md)
- Repository root rules: [`AGENTS.md`](../../../../../../../../../AGENTS.md) (parity workflow, error contract, commands)
- Codegen class: [`BetterPHPCodegen.java`](BetterPHPCodegen.java)
- Templates: `src/main/resources/templates/php/` (`api/`, `auth/`, `auth/oauth/`, `errors/`, `models/`, `serializer/`, `tests/`)
- Spec classes: `src/spec/java/io/github/mridang/codegen/spec/php/` (`PhpSpec`, `PhpClientSpec`, `PhpFormattingSpec`, `PhpStaticAnalysisSpec`, `PhpModernizationSpec`, `PhpReservedWordsSpec`)
- Golden: `src/spec/resources/generated/php/` (never hand-edit; regenerate)

## Layout

| Path | What lives there | Edit this to change |
|---|---|---|
| `BetterPHPCodegen.java` | type mapping, reserved words, defaults, enum case names, supporting-file registration, formatter commands, mustache lambdas (`phpdocDescription`, `phpSingleQuoted`) | naming, type mapping, which files are emitted, the formatter chain |
| `templates/php/errors/*.mustache`, `api_error.mustache`, `root_exception.mustache` | `ApiException` and its status leaves, `OAuth2ServerException`, `SerializationException`, `NetworkException` | error classes, message rendering, response-header rendering; `errors/SchemaException.mustache` renders one typed error per declared error schema (`<Model>Exception`, class hierarchy, `getErrorBody()` typed by the model, static `fromErrorResponse`); each operation passes its own status-to-`fromErrorResponse(...)` map as `errorSchemas:` and `BaseApi` hands it to `ApiException::fromResponse`; `SerializationException::withResponse` attaches the response status, headers, raw body, method and path to a response decode failure |
| `templates/php/auth/`, `auth/oauth/` | authenticators, `NoAuth`, OAuth2 token manager, OIDC | auth, scopes, token handling |
| `templates/php/default_api_client.mustache`, `psr18_api_client.mustache`, `abstract_api_client.mustache` | the two transports and the shared redirect, decompression, charset and header-injection loop | transport behaviour, TLS, proxy, redirects, multipart parts |
| `templates/php/transport_options*.mustache`, `configuration*.mustache`, `server_*.mustache`, `servers.mustache` | `TransportOptions` and builder, `Configuration` and `ConfigurationBuilder`, server configuration | options and their validation |
| `templates/php/base_api.mustache`, `api/api.mustache`, `api/options.mustache`, `api/response_headers.mustache`, `api/server_*.mustache` | per-tag API classes, per-operation `Options` and `ResponseHeaders`, request building and response typing | operation signatures, parameter handling, response decoding |
| `templates/php/object_serializer.mustache`, `value_serializer.mustache`, `serializer/*.mustache`, `models/*.mustache` | body and parameter (de)serialisation, Ds normalizers, models and enums | wire format, models |
| `templates/php/readme.mustache`, `skills.mustache` | README (Requirements, Caveats, Not supported) and the SDK skill file | prose, README sections |
| `templates/php/{composer,dev_dependencies,php_cs_fixer,phpcs_xml,phpstan_neon,rector,makefile,editorconfig,gitignore}.mustache` | manifest and tooling configuration | dependencies, lint and format rules |
| `templates/php/tests/` | Pest tests, `bootstrap.php`, `phpunit.xml`, stubs; golden-only and client-emitted sets (`emitUnitTests()`) | generated tests |
| `src/spec/.../spec/php/` | the container specs: Pest run, formatting, static analysis, modernisation, reserved words | spec commands and image |

## Idioms (deliberate differences from the other eleven)

| Topic | What php does | Why |
|---|---|---|
| Collections | `\Ds\Vector`, `\Ds\Set`, `\Ds\Map` (`ext-ds` optional, `php-ds` userland fallback) | PHP arrays cannot carry a `uniqueItems` set or typed generics; PHPDoc generics satisfy PHPStan 9 |
| One class per file, own files for `ServerVariable`, `ConfigurationBuilder`, `NoAuth` | PSR-4 autoloading, checked by `composer dump-autoload --strict-psr` | PHP has no nested or co-located public classes (see the forced divergences in the shared file) |
| Composer package name `vendor/package` | default `openapi/<namespace lower-case>`; the package segment is spec-derived, the vendor is structural | Composer requires `vendor/package` |
| Typed defaulted properties | a property with a default and a non-nullable schema is non-nullable (`int $retries = 3`); no default stays `?type = null` | spec-faithful; see D-php-defaults below |
| OAuth2 error code | `OAuth2ServerException::$errorCode` | `\Exception` already declares `protected int $code` |
| Error cause | the `$previous` constructor argument, `getPrevious()` | `\Throwable` chaining; `SerializationError.cause` is allowed missing |
| Transport injection | `Psr18ApiClient` plus a trailing client argument on `Client` factories | PSR-18 is the PHP standard HTTP client interface (S9) |
| Concurrency | synchronous only; one `getAuthHeaders`, no lock around OIDC rediscovery | single-threaded request model |
| Reserved words | trailing underscore (`Foo_`) and only for names PHP cannot use (`$this`, class and constant names) | a leading underscore trips the `Squiz.NamingConventions.ValidVariableName` sniff; PHP 8 allows keywords as variables, properties and named arguments |
| Enums | native backed `enum` with `UPPER_SNAKE_CASE` cases, `V_` prefix for digit-leading names | PHP enum case rules |
| Dates and times | `date` and `date-time` as `\DateTime`, `time` as `\DateTimeImmutable`, `duration` as `\DateInterval` or `PreciseDuration` | no time-of-day type; `PreciseDuration` carries sub-second protobuf durations (no duration type in PHP for it) |
| Binary response | `ByteStream implements StreamInterface` | PSR-7 is the PHP stream interface; the transport side is a second interface because PHP 8.3 interfaces cannot carry a default method (D118) |
| Multipart files | `BodySource` in the Options (`BodySource[]` for a list), field name as filename (D234); a hand-built part map may still hold an `\SplFileObject` (its own filename and sniffed MIME), a resource or a PSR-7 stream | one file type across the twelve; the runtime types stay for callers of the transport |
| Config and tests | Pest on PHPUnit, `phpunit.xml`, `tests/bootstrap.php` builds the chasm and squid containers | testcontainers-php specifics, see "Build-breaking rules" |

## Settled decisions (do not re-open in review)

Newest first. Ids are the numbered decisions of the shared file (D), the owner decisions written out there (F) and the 2026-11-16 session (S).

### Documentation types (D263, #303)

Rule: the PHPDoc type of a property or parameter is `vendorExtensions.docType`, computed by the shared pass. An Options field is documented as `list<T>` or `array<string, T>` (its native type is a plain `array`); a property, a path or a body parameter as `\Ds\Vector<T>`, `\Ds\Set<T>` or `\Ds\Map<string, T>`. An array of an inline enum names the enum at its innermost item, so a nested array is `\Ds\Vector<\Ds\Vector<Enum>>`. An `@example` value that begins with `(` is quoted (`phpDocTagValue`), because PHPStan reads that value as a type and rejects a regular expression such as `(^[a-z]+)`; every other value, spaces included, is written as it is.
Where: `BetterPHPCodegen` (`docArrayType`, `docMapType`, `docLeafType`, `docTagValue`, `postProcessModelProperty`), `phpdoc_type.mustache`, `models/model.mustache`, `api/options.mustache`.
Test: `BetterPHPCodegenTest`, `AbstractBetterCodegenTest`; the petstore fixture `searchDocuments` and `DocumentShapes`.

### Docblock prose without code spans (D274)

Rule: docblock prose drops the backticks of a Markdown code span (`escapeDocCommentLine`, which also breaks `*/`). PHPStan's docblock lexer cannot pair a double quote inside a code span that holds a space (`` `"the boss"` ``): the stray quote opens a string that runs to the next quote in the constructor docblock, so every `@param` in between is lost and an array option reports `missingType.iterableValue` with no value type. Without the backticks every quote pairs and the array types are read.
Where: `BetterPHPCodegen.escapeDocCommentLine`, `api/options.mustache`.
Test: `BetterPHPCodegenTest` (`aCodeSpanInDocblockProseIsWrittenWithoutItsBackticks`); the petstore fixture `searchPetsByOwner` (a required `owner` whose description and example hold the code span, before the array `tags` whose example holds quotes), checked by `PhpStaticAnalysisSpec`.

### Pagination (capability 4 of #114, D123, D124)
Rule: `AbstractBetterCodegen.populatePaginationDecorators` computes `vendorExtensions.op.pagination` (`isToken`, `isId`, `isOffset`, `isPage`, `isLink`, `isBody`, `isUrlPaged` (`isLink` or `isBody`, the URL-driven lists), `requestParam`, `requestParamName`, `cursorType`, `responsePropertyName`, `nextUrlPropertyName`, `hasMorePropertyName`, `itemsPropertyName`, `itemsFromBody`, `itemType`, `itemModel`) and `hasPagesMethod`/`pagesMethodName`; `BetterPHPCodegen.markPaged` adds `phpItemType` (the fully qualified model for the documentation), `phpCursorParamType` (`int` for an offset or a page number, else the cursor type) and `phpCursorType` (`null` for a `Link` list or a next URL in the body) and the `hasPagedOperation` flag that makes the group and its interface import `Paginator`. Model properties are public readonly, so the templates read `$page->items` and `$page->nextCursor`. `Paginator` (`paginator.mustache`, `final`, an `\IteratorAggregate` over generators) has the factories `ofCursor($start, $fetch, $items, $next, $path)` (a token cursor, and an id cursor whose `$next` returns null when `has_more` is false), `ofOffset` and `ofPage` (the next offset is the one sent or 0 plus the items received, the next page is the one sent or 1 plus one; both take an optional `has_more` closure), `ofLink($baseUrl, $fetch, $items, $path)` and `ofNextUrl($baseUrl, $fetch, $items, $next, $path)` (the next URL read from the body, followed like a `Link`); all of them share one private `cursorPages` or `linkPages` generator; `items()` and `pages()` return a new generator each call, so nothing is read before the first `current()` and there is no read-ahead. A cursor equal to the one just sent (a `Link` to the page just read, or to another origin) is held back: the page is delivered and the next read raises `PaginationException` (`errors/PaginationException.mustache`, direct child of the root exception, `getRequestPath()` without a query). An end is an absent, null or empty cursor, or no `rel="next"`. `Page` (`page.mustache`) holds `items` (a list), `nextCursor` and `result`. A token, id, offset or page-number operation calls `<op>WithHttpInfo($options->withPageCursor($cursor))` (`withPageCursor` is generated into the Options class of a cursor-paged operation, from the context keys `hasPageCursor` and `pageCursorType`, set for `isToken`, `isId`, `isOffset` and `isPage`), so retries, timeouts, redirects, authentication, redaction and per-call options apply to every page. A `Link` or next-URL operation's `WithHttpInfo` delegates to a private `<op>Page($options, ?string $pageUrl)`: a given URL replaces `$path` and clears the query, and `invokeCall` joins an authentication query to a URL that has one with `&`. `LinkHeader` (`link_header.mustache`) parses RFC 8288; the next URL is resolved and compared with `AbstractApiClient::resolveUrl` and `sameOrigin` (public and `@internal` for this) against `config->baseUrl`. An operation with a server of its own is not paged.
Why: one lazy sequence per language (a generator here), one request per page, and the same failure rules as the other eleven.
Where: `paginator`, `page`, `link_header`, `errors/PaginationException`, `api/api`, `api/api_interface`, `api/operation_pages`, `api/operation_pages_interface`, `api/operation_pages_doc`, `api/options`, `base_api`, `abstract_api_client`, `readme`, `skills`, `BetterPHPCodegen`.
Test: `PaginatorTest` (named after `Paginator`, pagination001 to 032 over `RawServer`; 019 cancels the page request in flight with a `CancellationToken`), `OperationDecoratorTest` (the detector).

### Streaming: uploads (capability 3 of #114, D121 item 6)
Rule: `BodySource` (`body_source.mustache`, a `final` class in the SDK namespace) has the replayable constructors `of(string)`, `ofFile(string $path)` (length is the file size, reopened per send) and `fromFactory(callable[, ?int $length])` (the factory returns a stream resource, a PSR-7 stream, an `\SplFileObject` or a string), and the single-use `once($stream[, ?int $length])`; `isReplayable()`, `length()`, `chunks()` (a `\Generator` of strings that a transport reads, public for a custom transport; a single-use body can be read once and its stream is never closed) and a string form of kind and length only. `BetterPHPCodegen` turns the declared type of a raw binary request body (the `\SplFileObject` body parameter; multipart and form bodies keep theirs) into `\<Package>\BodySource` in every signature; `BaseApi::serializeBody` hands a `BodySource` through unread, `isReplayableBody` gates the 401 replay, and `invokeApiForSse` tells `SseStream::open` about a single-use body (`maxReconnects` is 0 whatever the options say). `AbstractApiClient::prepareRequest` sets `Content-Length` from a known length and removes a stale one; `attemptLoop` retries only null, string and replayable bodies; `sendAndFollow` refuses a 307 or 308 (any redirect that keeps the body) of a single-use body with `ApiException` `Refusing to replay a streamed request body`. `DefaultApiClient::buildOptions` gives Symfony a reader closure (no header means chunked, a zero length is an empty string) and `Psr18ApiClient::buildRequest` a forward-only PSR-7 stream over the generator. A stream the SDK opened is closed by the generator when its end (or the declared length) was read, and when the generator is dropped.
Why: a large upload never has to fit in memory, and a retry or a redirect is possible only when the source can be read again.
Where: `body_source`, `abstract_api_client`, `default_api_client`, `psr18_api_client`, `sse_stream`, `base_api`, `api/api`, `api/api_interface`, `tests/RawServer` (`recordBody()`), `readme`, `skills`, `BetterPHPCodegen`.
Test: `DefaultApiClientUnitTest` (streaming023 to 027 against `RawServer` over both bundled transports), `EventStreamTest` (sse016), golden `PetApiTest` (the avatar rows 070, 071, 072, 076, 073) and `BaseApiTest` (misc217).

### Streaming: multipart file parts (D234)
Rule: `BetterPHPCodegen.multipartFileType` types a multipart file field of the Options class as `\<Package>\BodySource` (`BodySource[]` in the docblock for a list). `BaseApi::serializeBody` hands the part map through unread; `AbstractApiClient::multipartSource` turns it, once per call at `sendRequest`, `sendWithRetries` or `sendStreamingWithRetries`, into a `BodySource::composed` body (`@internal`): the framing and the text and JSON parts are strings, each file part is its own `BodySource` read in chunks, and `multipartHeaders` puts `<declared multipart type or multipart/form-data>; boundary=...` on every attempt. Both transports send it like a raw upload (`Content-Length` when every piece's length is known, chunked otherwise), so the Symfony `FormDataPart` and the in-memory PSR-18 encoder are gone. The composed body is replayable only when every file part is; `attemptLoop`, `sendAndFollow` and `BaseApi::isReplayableBody` (which walks a part map for the 401 and digest replays and the SSE single-use flag) apply the raw-upload rules. A hand-built part map may hold an `\SplFileObject` (read again from its path for each send, its own filename), a resource or a PSR-7 stream (single use).
Why: no file part is held whole in memory, and the twelve SDKs share one file type (owner decision 2026-11-30).
Where: `body_source`, `abstract_api_client`, `default_api_client`, `psr18_api_client`, `base_api`, `readme`, `skills`, `BetterPHPCodegen`.
Test: `PetApiTest` (operations900 against `RawServer`, 092, 094), `DefaultApiClientUnitTest` (retries003, retries006), `BaseApiTest` (serializationwire503).

### Streaming: JSON Lines and server-sent events (capability 2 of #114, D120 to D122)
Rule: an operation with `streamOnly` (`streamKind` `jsonlines` or `sse`) has no buffered method, no `WithHttpInfo` and no buffered entry in the group interface; `BetterPHPCodegen.markBinaryStream` sets `streamsSse` or `streamsJsonLines`, `streamTyped` and `streamItemPhp` and the return types (`\Generator` of the item, or `SseStream<T>`), and `api/api.mustache` renders `<operation>Stream` from the shared `api/operation_prelude` partial (the URL, query, header, cookie and body building of `WithHttpInfo`) followed by `invokeApiForJsonLines` or `invokeApiForSse`, with a trailing `?StreamOptions`. Both open the first request in the call itself, through `invokeCall(true, ...)`, so the hook, headers, authentication and error mapping are the binary stream's. JSON Lines is `EventStream::jsonLines()`, a generator that skips blank lines, names the 1-based line that does not decode, ends on a line over the limit, and closes the source when left. `SseStream` is an `IteratorAggregate` over a reconnecting loop: the opener is a closure that reruns `invokeCall` with `Last-Event-ID` only when the id is not empty (so the hook, headers and credential are built again), `SseStream::reconnectWaitMillis` is the pure wait rule (server `retry`, else `Retry-After`, else `reconnectDelay` doubling to 30 s with up to 25% jitter), a clean end counts as a failure against `maxReconnects` (5; 0 with a body; -1 unlimited) and raises `StreamException` when exhausted, and a `pause` closure is the seam that tests replace. `EventStream` is the parser (CR with a skip-LF flag, BOM, one space after the colon, cut-off last line dropped for SSE); an over-limit line raises `\LengthException`, which the stream types turn into `SerializationException`. SSE adds `Cache-Control: no-cache` and `Accept-Encoding: identity` unless the caller or the configuration set them; JSON Lines keeps `gzip, deflate`, decoded as it is read, and a corrupt compressed body raises `ApiException` with the real status (streaming007).
Why: one stream shape for the two kinds, with the language's lazy sequence for JSON Lines (D120) and an iterator that owns the connection for events.
Where: `event_stream`, `sse_stream`, `server_sent_event`, `stream_options`, `base_api` (`invokeApiForJsonLines`, `invokeApiForSse`), `api/api`, `api/api_interface`, `api/operation_prelude`, `readme`, `skills`, `BetterPHPCodegen`.
Test: `EventStreamTest` (the parser table and the reconnect rules over canned streams; the one new test file, named after `EventStream`), `DefaultApiClientUnitTest` (streaming006, 007, sse007, 015, 018 against `RawServer`), `BaseApiTest` (streaming028, sse006, 012, 013, 020), `ClientTest` (the interface lists the stream methods).
Not done in php: a JSON Lines stream is a plain `\Generator`, so it has no status code, headers or `close()` of its own.

### Streaming: binary responses (capability 1 of #114, D118 to D122)
Rule: an operation whose success response is binary (`streamKind` `binary`) returns `ByteStream` from the one operation method; `BetterPHPCodegen.markBinaryStream` sets `streamsBinary` on `vendorExtensions.op` and rewrites the return type, and `api/api.mustache` calls `BaseApi::invokeApiForStream` (no return type, no success types), which shares the one `invokeCall` with `invokeApiForResult`, so the hook, the headers, the authentication and the 401 replay are the buffered code. `ByteStream` is a `final` class implementing the PSR-7 `StreamInterface` (read-only, forward-only) with the public `statusCode` and lower-cased `headers`, `readAll()` (reads the rest and closes), an idempotent `close()` that aborts, and a string form of the status and bytes delivered only; `ApiResult<ByteStream>` has an empty `rawBody`. The transport side is a second interface (D118), `StreamingApiClient::sendStreaming(method, url, headers, body, timeoutMs, maxRetries, idleTimeoutMs): ByteStream`, so `ApiClient` still compiles for a custom transport; `AbstractApiClient` implements both and `BaseApi` checks at call time (`instanceof AbstractApiClient` for the retrying `sendStreamingWithRetries`, `instanceof StreamingApiClient` for a plain call, otherwise `\BadMethodCallException` naming the transport). The header phase is shared with the buffered call (`prepareRequest`, `armDeadline`, `sendAndFollow`, `attemptLoop`); only the exchange differs: `executeStreaming` returns a `RawStreamResponse` (status, headers, a `pull` closure and an `abort` closure) and `wrapStream` adds the incremental gzip and deflate decoding (`inflate_init`; a streaming call offers `Accept-Encoding: gzip, deflate` because br and zstd have no incremental decoder here), the declared `Content-Length` check and the tracking. `DefaultApiClient::executeStreaming` sends with `buffer => false` and `max_duration => 0` so the call `timeout` (the inactivity timer, set to what is left of the budget) bounds only the wait for the headers, then reads with `HttpClientInterface::stream($response, $idle)`, whose timeout is the idle gap: an idle expiry raises `NetworkTimeoutException`, a transport failure after the headers raises `StreamException`. `Psr18ApiClient::executeStreaming` reads the PSR-7 body of the response lazily (a PSR-18 client that buffers delivers it all at once) and cannot apply the idle timeout. A non-2xx status is returned open by the transport and `BaseApi::openStream` reads at most 64 KiB, closes it and raises the typed error; a retried 503 is closed unread before the wait. `ClientLifecycle` tracks the streams a client hands out through `WeakReference` entries (so a dropped stream still releases its connection through `__destruct`) and `close()` cancels them, as does `close()` of a transport for its own; a cancelled stream raises the closed-client `\LogicException` on its next read. `TransportOptions::$idleTimeout` (builder `idleTimeout()`, default 60 000 ms, `0` or `null` stored as `null`) is the gap bound.
Why: memory safety for a large download (D119) and a transport contract that custom transports keep (D118); the PSR-7 interface makes the carrier usable with any PSR-7 consumer.
Where: `byte_stream`, `streaming_api_client`, `raw_stream_response`, `errors/StreamException`, `abstract_api_client`, `default_api_client`, `psr18_api_client`, `base_api`, `client_lifecycle`, `transport_options`, `transport_options_builder`, `api/api`, `api/api_interface`, `readme`, `skills`, `BetterPHPCodegen` (`markBinaryStream`, `postProcessSupportingFileData`).
Test: `DefaultApiClientUnitTest` (streaming001, 010 to 016, 019, 022, 029, 031 to 033, and clock004 on `FakeClock` and `FakeSleeper`, against `RawServer`, a scripted raw-socket child process), `BaseApiTest` (008, 017, 018, 030), `ClientTest` (021), golden `PetApiTest` (009, and the existing avatar, document and photo rows). `BaseApiTest` (020: a cancelled token aborts the stream and raises `CancelledException`).
Not done in php: a connection reset (RST) cannot be scripted without `ext-sockets`, so the reset tests close the connection mid-body instead, which the client sees as the same failure.

### Response media type and typed response headers (D167, D168)
Rule: D167 needs no code: `BaseApi::invokeCall` drops every header whose name matches a per-call header without case before adding it, so a per-call `Accept` replaces the declared media types and the response is still decoded by the declared return type. D168: `BetterPHPCodegen.writeResponseHeadersFile` renders `api/response_headers.mustache` into `lib/Api/Options/<Operation>ResponseHeaders.php` for every operation with `vendorExtensions.op.hasResponseHeaders`, a `final` class of readonly nullable properties (a list header is `?array`, `list<T>`) with `from(array $headers)` that reads the lower-cased names and raises `SerializationException` for a value that does not parse; only the parsers a header needs are emitted, because PHPStan reports an unused private method. D169 and D170: the shared `api/operation_doc_examples` partial writes the operation examples (`<heading> example: <summary>`, the description, the value) and then the exposed vendor extensions (`Extension <name>: <value>`), each group after one blank line and every value through `phpdocDescription`, into the description part of the method docblock in `api/api` and `api/api_interface` (after the response summaries, because PHPDoc prose after a tag belongs to that tag), and a response header's example is an `Example:` line under its `@param` in `api/response_headers`.
Test: `PetApiTest` (operations501), `StoreApiTest` (headers501, headers502).

### A hook around every call and the OpenTelemetry adapter (#158, #108)
Rule: `Configuration::getCallHook()` (builder `callHook()`, trailing `callHook` argument of `Client` and its factories) holds one optional `CallHook`. `BaseApi::invokeApiForResult()` builds the header set once (the first attempt's authentication runs inside `$buildHeaders`, before `start`, so the hook sees `Authorization`), calls `start($info, &$headers)` right after `TraceContextUtil::injectTraceContext()` (the last step of `$buildHeaders`) and keeps what the hook changed as a delta (added or changed headers, removed names) that `applyHeaderEdits()` puts on the headers of every later attempt, because the retry loop and the 401 replay call the header builder again; the replay's fresh authentication headers still win by `array_merge`. The body is serialised after `start` so an unencodable body still finishes the call. `finish` runs once on every exit path through one `catch (\Throwable)` around the send, the replay, the status check and the decode; the observer is told the status and lower-cased headers of the last response, and an exception from it is swallowed. `operationId` is `operationIdOriginal` and `urlTemplate` is `path`, passed as named arguments from `per_call_arguments.mustache`. `OpenTelemetryCallHook` uses only `open-telemetry/api`, resolves the global providers at each `start`, writes `traceparent` itself with `Globals::propagator()` and is the only file other than `TraceContextUtil` that names OpenTelemetry. The scope name is the Composer package name (`composerPackageName`). `CallInfo` carries the client's clock (`SystemClock::of()`, the system clock when the client has none) and `CallOutcome` carries `duration`, a `PreciseDuration` of the microseconds on that clock from the moment `start` returns (`$startedAt` is read right after the hook's `start`, so the hook's own time is excluded; a call refused before `start` has no observer) to the end of the call, which covers the send, the re-authentication after a `401`, the retries and the backoff (read in `finishCall` before `finish` runs), on every exit path; `OpenTelemetryCallHook` records that duration and has no clock of its own.
Why: one seam for editing, observing and tracing, above the transport so a supplied transport is covered (S9). A cancelled call's outcome carries its `CancelledException`, which the adapter records as `error.type` `cancelled` (hooks015, telemetry004).
Where: `call_hook`, `call_observer`, `call_info`, `call_outcome`, `call_hook_chain`, `open_telemetry_call_hook`, `base_api`, `per_call_arguments`, `configuration`, `configuration_builder`, `client`, `composer` (suggest), `readme`, `skills`.
Test: `tests/BaseApiTest` (hooks001-019, 021, clock001, telemetry006 and 007 end to end), `tests/CallHookChainTest` (hooks020), `tests/OpenTelemetryCallHookTest` (telemetry001-014), `tests/ConfigurationTest`, `tests/ClientTest`; helpers `RecordingCallHook`, `ScriptedApiClient`, `HookTelemetry`.

### Batch 5 (2026-11-16)
Rule: `Client::close()` (and `__destruct`) closes only the `DefaultApiClient` the SDK built itself, which then rejects later requests with the closed-client `\LogicException`; a supplied transport is never closed and keeps working (S9). HTTP 429 maps to `TooManyRequestsException` (a `ClientException`, same constructor shape). The redirect loop follows RFC 9110 15.4 (301/302: only POST becomes GET; 303: all but HEAD become GET; 307/308 keep method), and the HTTPS to HTTP body-replay refusal applies whenever the body would be replayed. Binary bodies and multipart parts also accept a PSR-7 `StreamInterface`. `content:` cookies are `rawurlencode` of the serializer JSON (already the D52 set). The 'Unexpected response Content-Type' error does not exist in php.
Open: the declared parameter type of binary bodies and upload fields is still `\SplFileObject` (a union with string, resource and `StreamInterface` needs an API-shape decision); the runtime already accepts them.
Where: `client.mustache`, `abstract_api_client.mustache`, `base_api.mustache`, `default_api_client.mustache`, `psr18_api_client.mustache`, `errors/TooManyRequestsException.mustache`, `api_error.mustache`.
Test: `ClientTest`, `ApiExceptionTest`, `BaseApiTest`, `Psr18ApiClientUnitTest`, `DefaultApiClientUnitTest`, `ObjectSerializerTest`.

### Container responses are checked element by element (S1, 2026-11-16, pending in the golden)
Rule: a response typed as a container of primitives (`map<string,int32>`, `array<array<int32>>`) is checked per element exactly like a single primitive.
Why: php was one of seven SDKs where the container bypassed the strict primitive checks; the owner decided all twelve agree.
Where: `templates/php/object_serializer.mustache`, `base_api.mustache`.
Test: the container rows of `ObjectSerializerTest` (wrong type, null, quoted number, fractional and out-of-range int elements); already satisfied, wave 2 only added the out-of-range row.

### `content:` parameters go through `ObjectSerializer::serialize` (S2, D50, D80, 2026-11-16)
Rule: query, header, path and cookie parameters declared with `content:` are encoded by the SDK's own object serializer, never by `json_encode`, giving the same bytes as the other eleven.
Why: twelve different JSON encoders were in use; one serializer is the only way to get identical bytes.
Where: `templates/php/api/api.mustache`, `object_serializer.mustache`.
Test: `ValueSerializerTest`, `BaseApiTest`, and the petstore content-parameter operations.

### Schema constraints are not enforced client-side (S3, D55, 2026-11-16)
Rule: php does not enforce `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`, `multipleOf`, `minItems`, `maxItems`; the server owns validation.
Why: only python's pydantic enforces them natively and cheaply; php would need a validator dependency for no correctness gain.
Where: `templates/php/readme.mustache` (the single "Schema constraints" section; the older "Numeric / string constraint validation" caveat was removed in batch 6).
Test: README golden.
Opt-in check (D189): `Configuration::$validateConstraints` (default false) runs `lib/ConstraintValidator.php` (`constraint_validator.mustache`, `@internal`, an `instanceof` chain over the models) from `BaseApi::invokeCall` before the call hook. `BetterPHPCodegen.postProcessAllModels` adds `phpNullable` (the nullability rule of `model_var_type.mustache`, so a non-nullable property is never compared with null under PHPStan) and `phpPattern` (the pattern in `/.../u` delimiters) to the shared check data. Test: `tests/BaseApiTest.mustache` (bhv models 706-709).

### allOf with a discriminator uses class inheritance (S4, 2026-11-16)
Rule: php models the `allOf` plus discriminator parent as a parent class and subtypes extend it; a model reused in two unions is not re-parented (unions use interfaces and wrappers, not inheritance).
Why: PHP has single inheritance but class inheritance, so the natural shape works; re-parenting would break the second union.
Where: `models/model.mustache`, `BetterPHPCodegen` discriminator defaults (subtype constructor defaults the discriminator and demotes it behind required parameters).
Status (#104): a classic base (`x-allof-base`) gets `DISCRIMINATOR_MAPPING` and a public static `subtypeClass(array)` that names the subtype or throws on a missing, non-string or unknown value; `ObjectSerializer::deserializeInternal` calls it before the union branch and decodes to the subtype it returns (a subtype returns itself, so decoding stops). Subtypes keep their own constructors and readonly fields, which write the discriminator default, so an encode writes `vehicleType`/`shapeType`.
Test: `ComposedSchemaTest` (bhv unions 301-304, bhv serializationobject 301).

### Required plus nullable (S5, D66, 2026-11-16)
Rule: the key must be present on decode (missing is an error), an explicit `null` is kept, and encode always writes the key (`null` when unset).
Why: required-ness is about the key, nullability about the value; `assertRequiredPresent` already treats key presence as satisfied by null, the normalizer must not skip null for these keys.
Where: `object_serializer.mustache` (`assertRequiredPresent`), `models/model.mustache`.
Test: `ObjectSerializerTest` required-nullable rows.

### Typed tuples (#85, D188)

Rule: a prefixItems tuple is a `final readonly` class with one promoted, typed property per position in wire order, `ELEMENT_TYPES` (the element type of each position, a leading `?` for a nullable one), `fromArray(array): self` and `toArray(): list<mixed>`, and it is written and read as a JSON array of exactly its arity. The public type is the class, not a `Pair` or `Triple`, because PHP has no tuple type; a tuple nested in another model is normalised by a Symfony normaliser registered in `ObjectSerializer::getSerializer()`. Why: a class gives the positions names and types the way a record does in the other languages, and `ELEMENT_TYPES` lets the serializer decode each element through the normal property path, so a string is never read as JSON text and a wrong element type fails as `InvalidArgumentException`, which `deserialize()` wraps as `SerializationException`. Arity is exact: a shorter or longer array, or a JSON object, is refused with the same exception.
Where: `models/model.mustache` (the tuple branch, which replaces the class body of the model), `object_serializer.mustache` (`isTupleClass`, `isTupleValue`, `tupleToWire`, the tuple branch of `deserializeInternal`, the tuple normaliser).
Test: `tests/ObjectSerializerTest.mustache` (`serializationtuple`: the GeoPoint round trip and the shorter and longer arrays).

### Required defaults come last in the constructor (2026-12-08)
Rule: the shared field order (`DEFAULT_VALUE_LAST` in `PhpModelDescriptor`) stable-sorts the fields so a required property with a default (a required constant such as `event_version: const 1`) is written after the required properties without one. PHP reads a required parameter after a defaulted one as optional, which PHP 8 deprecates and PHPStan reports, so a Clay constructor reported 266 such lines before the sort. Spec order is kept within each group, so only the defaulted required parameter moves; the public constructor argument order of such a model changes, and the API surface snapshot is accepted for it.
Why: the constructor is positional, and the defaulted parameter sat between required ones in spec order.
Where: `models/model.mustache` (the constructor writes the decided fields in order), `PhpModelDescriptor`. Test: `BetterPHPCodegenTest.aRequiredConstantIsNotWrittenBeforeARequiredParameter`.

### Container defaults and their elements (2026-11-30)
Rule: a container property with a schema default is a nullable constructor parameter with a `null` default, and the constructor assigns `$x ?? $xDefault` where `$xDefault` is a local typed by a `@var` naming the full container type. An inline `@var` on the property assignment is not honoured by PHPStan, and an untyped literal `new \Ds\Vector([Swatch::RED, Swatch::BLUE])` infers `Ds\Vector<Swatch::BLUE|Swatch::RED>`, which `Ds\Vector<Swatch>` does not accept because `TValue` is not covariant. An array of `format: date` or `format: date-time` decodes each element to a `\DateTime` (`readDateFields`, `DATE_PROPERTIES` and `DATE_TIME_ITEM_PROPERTIES`), so a present array and its default hold the same type, since `DsVectorNormalizer` receives no element type.
Why: the round trip compared a default `\DateTime` with a decoded string, so the equality check failed for any absent date array with a default; string-to-string comparisons had hidden the decode bug.
Where: `models/model.mustache`, `object_serializer.mustache` (`readDateFields`, `dateProperties`), `BetterPHPCodegen` (`hasDateTimeItemVars`).
Test: `ObjectSerializerTest` (`serializationobject 850`, the default and the decoded date arrays), `ObjectSerializerTest` bhv serialization 850 round trip, `PhpStaticAnalysisSpec`.

### uniqueItems order is unspecified; do not sort (S6, supersedes D69, 2026-11-16)
Rule: a `\Ds\Set` is sent in the set's natural iteration order; php never sorts. The README states the order is unspecified.
Why: the owner chose unspecified order over sorted bytes; D69's sort step is withdrawn.
Where: `object_serializer.mustache` (`Ds` set normalizer).
Test: `ObjectSerializerTest` (set round trip, no order assertion).

### Cancellation (S7, D202, 2026-11-29)
Rule: the SDK owns `CancellationToken` (public `cancel()` and `isCancelled()` only, the shared D202 surface; the plumbing `current()`, `throwIfCancelled()`, `any()`, `bind()`, `run()` and the test seam `cancelAfter()` are static methods of the `@internal` class `CancellationScope`, which keeps the deadlines and the linked sources in `WeakMap`s that `isCancelled()` consults) and `CancelledException` (a `final` `\Exception` in the root namespace, deliberately outside the `OpenAPIException` tree, so a catch of SDK errors, the refresh fallback, the retry loop and the SSE reconnect never take it, and it is never a `NetworkTimeoutException`). Per call: every options class has `?CancellationToken $cancellationToken` (copied by `withPageCursor()`), passed by `per_call_arguments` to every `invokeApiFor*`. Client level (as C#, Dart and Elixir): `TransportOptionsBuilder::cancellationToken()`, stored on `TransportOptions::$cancellationToken` (not in `__debugInfo()`) and read through the `@internal` `AbstractApiClient::cancellationToken()`. `BaseApi::invokeCall()` links the call token, the transport token and the current one (`CancellationScope::any()`), refuses an already cancelled call before anything runs (no hook, no authenticator, no token request) and binds the linked token as `CancellationScope::current()` around `runCall()` (one slot per fiber, a `WeakMap`, restored in `finally`), so token requests and transports see it; the authenticator receives it as the argument of `getAuthHeaders(?CancellationToken $cancellationToken = null)` (as Dart and Elixir pass it to theirs), and `CompositeAuthenticator` and `OpenIdConnectAuthenticator` pass it on. `AbstractApiClient::prepareRequest()` checks it before every request (attempts, the 401 replay, token requests) and `pause()` waits in 50 ms slices checking it. `DefaultApiClient` sets Symfony's `on_progress` (only when a token is current) to throw from the token, which aborts the request in flight; `throwIfCancelledBy()` turns the resulting `TransportException` back into the `CancelledException`, and the streaming `pull` checks the token captured when the stream opened (after `isTimeout()`, which raises an error chunk's failure), so the linked token, a client-level one included, covers the body for its whole life. `Psr18ApiClient` checks before each request only (PSR-18 cannot abort one in flight). `ByteStream::readBounded()` rethrows a cancellation. `OpenTelemetryCallHook` maps it to `error.type` `cancelled`.
Why: D202 asks every SDK for a per-call and a client-level cancellation in its own idiom. PHP has no standard token, so the SDK owns one named like the C# type; `on_progress` is the Symfony client's documented way to abort a request from its callback, and an ambient per-fiber scope (the PHP analogue of Node's AsyncLocalStorage) reaches the SDK's own transports and token requests without changing the `ApiClient` interface; it is internal so the public token has the shared `cancel()`/`isCancelled()` surface, and the authenticator gets the token as an argument instead. PHP is single-threaded, so a token is cancelled from a signal handler or code running during the call; the official PHP image has no ext-pcntl, so the in-flight tests use the internal `CancellationScope::cancelAfter()` seam against a silent `RawServer`.
Where: `cancellation_token`, `cancellation_scope`, `cancelled_exception`, `base_api`, `abstract_api_client`, `default_api_client`, `psr18_api_client`, `byte_stream`, `api/options`, `per_call_arguments`, `api/operation_doc_throws`, `api/operation_pages_doc`, `transport_options`, `transport_options_builder`, `api_client`, `authenticator`, `auth/*` (`getAuthHeaders` argument), `root_exception`, `open_telemetry_call_hook`, `readme` ("Cancellation"), `skills`, `BetterPHPCodegen` (supporting files, `cancellationToken` injected name).
Test: `BaseApiTest` (transport060, 068, 069, 084, 085, misc035, 061, 152, 153, 262, hooks015, streaming020, 800), `PaginatorTest` (pagination019), `OAuth2TokenManagerTest` (auth013, 027), `TransportOptionsTest` (misc135), `DefaultApiClientUnitTest` (retries028), `OpenTelemetryCallHookTest` (telemetry004).

### Parameter order (S8, 2026-11-16, owner confirmation pending)
Rule: required parameters, then server, then the per-operation `Options` object; adding security never moves an argument.
Why: callers' existing call sites must not break when an operation gains security.
Where: `api/api.mustache`, `api/options.mustache`.
Test: `BaseApiTest`, per-tag API tests.

### Injected transport is PSR-18 (S9, 2026-11-16)
Rule: the `Client` factories accept a trailing `ApiClient` (normally `Psr18ApiClient` wrapping any PSR-18 client); the SDK defaults stay applied, it never closes a caller-supplied client, and conflicts with SDK-owned TLS, proxy or pool settings fail fast. `TransportOptions` TLS, proxy and timeout are not applied to an injected client (documented in the README).
Why: Guzzle, Symfony's adapter and Laravel's client are all PSR-18. PSR-18 carries no transport config and has no redirect hook, so the SDK runs its own redirect loop and the caller must disable redirects.
Where: `psr18_api_client.mustache`, `client.mustache`, `readme.mustache`.
Test: `Psr18ApiClientUnitTest`, `ClientTest`.

### Dependencies (S10, 2026-11-16)
Rule: a small pure library is acceptable when it standardises behaviour; never one needing a native binary. `ext-brotli` and `ext-zstd` stay optional (`suggest`), `ext-ds` optional; mandatory `ext-uri` and `ext-zlib` are listed in the README Requirements.
Why: a native binary breaks installs on bare PHP images; the manifest and README Requirements must agree (R-readme-ext).
Where: `composer.mustache`, `readme.mustache`.
Test: `PhpClientSpec` (installs the optional extensions so their tests run, not skip).

### Out of scope (S11, closed #53, #70, #78, #88, #90, 2026-11-16)
Rule: callbacks and webhooks, XML bodies and `nodeType`, Link Objects and mutual TLS are not generated; the README "Not supported" section says so.
Why: closed backlog issues; client-to-server only.
Where: `readme.mustache`.
Test: README golden.

### Test runner speed and caches (S13, 2026-11-16)
Rule: the php spec runs `vendor/bin/pest --parallel --log-junit .out/reports/junit.xml` (no `--testdox`), keeps `COMPOSER_HOME` under `/root/.cache/php/composer`, and installs `pcov brotli zstd` with a five-attempt retry; spec parallelism is 3; never touch `.github` workflows from this repo.
Why: the CI test job is CPU-bound; `--testdox --parallel` leaks serialised PHPUnit blobs (Pest 4.x bug, no fixed version); pecl downloads are flaky.
Where: `PhpClientSpec`, `PhpSpec`.
Test: the php spec itself.

### Scope order, UUID case, blank keys, error cause (S14, 2026-11-16)
Rule: OAuth scopes keep the spec's declared order; uuid is written lowercase and validated; an api key or bearer token is blank only when empty or ASCII whitespace; every status-specific error accepts an optional cause (`$previous`).
Why: deterministic wire and identical blank-credential behaviour in all twelve.
Where: `auth/*.mustache`, `errors/*.mustache`, `BetterPHPCodegen.formatPhpScopes`.
Test: `ApiKeyAuthenticatorTest`, `BearerAuthenticatorTest`, `ApiExceptionTest`, `OAuth2*Test`.

### Secrets are redacted in string forms (S15, 2026-11-16)
Rule: string forms of `Configuration` and `TransportOptions` redact the proxy password and default headers named `Authorization`, `Proxy-Authorization`, `Cookie` or containing key, token or secret as `***`. Sensitive constructor parameters (`apiKey`, `token`, `password`, `clientSecret`) are also kept out of stack traces (`SENSITIVE_PARAMS`).
Why: logs and stack traces must not leak credentials.
Where: `transport_options.mustache`, `configuration.mustache`, `BetterPHPCodegen` (`SENSITIVE_PARAMS`, `#[\SensitiveParameter]`).
Test: `TransportOptionsTest`, `ConfigurationTest`.

### Timeouts, redirects and proxy validation (S16, 2026-11-16)
Rule: one end-to-end budget across redirect hops and the body read; a caller-supplied stream or file handle is never closed by the SDK; proxy URL validation happens in `build()`, not in the builder setter; `caCertPath` is validated even when `verifySsl` is false.
Why: a per-hop timeout lets a redirect chain exceed the budget; setter validation makes builders order-dependent.
Where: `abstract_api_client.mustache` (`hrtime` deadline, `NetworkTimeoutException`), `default_api_client.mustache`, `transport_options*.mustache`.
Test: `DefaultApiClientTest`, `TransportOptionsTest`.

### A malformed request URL is a caller mistake (bhv errors 040)
Rule: `AbstractApiClient::sendRequest` refuses any URL that is not an absolute http or https URL with a usable host (a bracketed IPv6 literal must parse) before a header is merged or the transport is touched, and throws `\InvalidArgumentException("Malformed request URL: <url>")`; the URL in the message has no query and any userinfo shown as `***@`. Both transports (`DefaultApiClient` and `Psr18ApiClient`) get it from the shared method.
Why: `parse_url()` accepts `http://[bad`, and the Symfony transport then reported it as a `NetworkException`; the cross-language contract makes a caller mistake the language's argument error, never an SDK error. Dart and elixir refuse it up front in the same way.
Where: `abstract_api_client.mustache` (`isUsableWebUrl`, `hasUsableHost`, `loggableUrl`, shared with `resolveUrl`).
Test: `DefaultApiClientUnitTest` (`bhv errors 040`, rows for `http://[bad` and a scheme-less `not a url`).

### Response size cap (D138)
Rule: `TransportOptions::$maxResponseBytes` (builder `maxResponseBytes()`, default `null`; the constructor, which `build()` runs, throws `\InvalidArgumentException('Invalid maxResponseBytes: must be a positive number of bytes (got N)')` for `<= 0`, like `timeout`) bounds a buffered body of the bundled Symfony transport only: `AbstractApiClient::maxResponseBytes()` returns null and `DefaultApiClient` overrides it, so `Psr18ApiClient` and a custom transport are untouched. `DefaultApiClient::execute` then sends with `buffer => false` and `readWithin` reads the chunks of `HttpClientInterface::stream()`: a `Content-Length` over the limit fails before reading and a body that passes it cancels the response (the connection is dropped, not drained), every redirect hop included. `AbstractApiClient::decompressWithin` inflates gzip and deflate with `inflate_add` 256 input bytes at a time and stops when the output passes the limit; br and zstd go through the incremental decoders of their optional extensions (`brotli_uncompress_add`, `zstd_uncompress_add`) 16 input bytes at a time, since a few bytes of either can stand for megabytes, and stop the same way (`decodeIncrementally`; test transport096). The failure is `Errors\ResponseTooLargeException`, a direct `ApiException` with the real status, lower-cased headers, an empty body and the public readonly `limit`; `isRetryable()` returns false and `attemptLoop` retries only `NetworkException`. Streams are not capped.
Why: issue #112, owner decision.
Where: `transport_options.mustache`, `transport_options_builder.mustache`, `abstract_api_client.mustache`, `default_api_client.mustache`, `errors/ResponseTooLargeException.mustache`, `BetterPHPCodegen` (supporting file).
Test: `TransportOptionsTest` (options069), `DefaultApiClientUnitTest` (transport095, transport096), `ApiExceptionTest` (errors type table row).

### Timeout must be a positive millisecond count or null (D77)
Rule: the `TransportOptions` constructor (which `build()` runs) throws `\InvalidArgumentException('Invalid timeout: must be a positive number of milliseconds (got N)')` for `<= 0` (templates done in batch 6, golden regeneration pending).
Why: zero or negative is ambiguous across transports.
Where: `transport_options_builder.mustache`, `transport_options.mustache`.
Test: `TransportOptionsTest` (negative and zero rows pin the message).

### Ambient proxy settings are ignored (D74)
Rule: with no `TransportOptions::proxy`, php passes `no_proxy = '*'` to Symfony so `HTTP(S)_PROXY` env vars are ignored (pending in the golden).
Why: one rule in all twelve: no proxy unless configured; verify with the dead-proxy test.
Where: `default_api_client.mustache`.
Test: `DefaultApiClientTest` dead-proxy case.

### CA validation and message grammar (D73, D79)
Rule: `file_get_contents` and `openssl_x509_read` of `caCertPath` run before the `verifySsl` branch; `cafile` is set only when verifying. Proxy and CA error messages use the shared grammar with credentials redacted.
Why: a bad CA path must fail whether or not verification is on.
Where: `default_api_client.mustache`, `transport_options.mustache`.
Test: `TransportOptionsTest`, `DefaultApiClientTest`.

### Redirect, header and error rendering (D13, D16, D17, D21, D29)
Rule: the three redirect refusals pass the real response headers and use the shared wording (`Refusing to follow redirect to non-HTTP(S) URL: <url>`, `... redirect: <from> -> <to>`, `Too many redirects (exceeded N)`); `ApiException` headers default to `null` (null means no response arrived); the `Response headers:` line is compact JSON with sorted keys and unescaped slashes and unicode (D17 pending in the golden); User-Agent and X-Request-ID checks are case-insensitive via `array_change_key_case`; use-after-close throws `\LogicException` with the canonical message.
Why: one rendering and one injection rule for all twelve; a null versus empty header map is a signal (see R-headers).
Where: `abstract_api_client.mustache`, `api_error.mustache`, `default_api_client.mustache`, `psr18_api_client.mustache`.
Test: `ApiExceptionTest`, `DefaultApiClientTest`, `Psr18ApiClientUnitTest`.

### Serializer messages and BOM (D15, D18)
Rule: serialize and deserialize failures use the shared messages (no `to <class>` suffix); a pre-scan enforces the depth cap with the canonical text rather than relying on `JsonException`; a leading BOM is stripped in `ObjectSerializer::decodeJson`, which the error-body path also uses.
Why: error text and BOM handling must match the success path in all twelve.
Where: `object_serializer.mustache`, `api_error.mustache`.
Test: `ObjectSerializerTest`, `ApiExceptionTest`.

### Credential emptiness (D19)
Rule: `trim($x, " \t\n\v\f\r")` (not default `trim`, which strips NUL and not form feed), after stripping a `Bearer ` prefix in the constructor.
Why: one explicit ASCII-whitespace set.
Where: `auth/api_key_authenticator.mustache`, `auth/bearer_authenticator.mustache`.
Test: `ApiKeyAuthenticatorTest`, `BearerAuthenticatorTest`.

### OAuth2 session, refresh and scopes (D01, D02, D03, D04, D05, D06, D07, D08, D11)
Rule: the exchanged flag lives in `OAuth2TokenManager`; `OpenIdConnectAuthenticator` rebuilds its delegate around the previous manager on rediscovery (second constructor argument `?OAuth2TokenManager`), with no lock; `getAccessToken` takes an optional `?string $refreshUrl`; `exchangeCode` always POSTs the authorization_code grant and restores state in a catch and rethrow; scopes come from the generator in spec order and OIDC always requests `openid`; an empty implicit access token and an empty `state` count as absent; token and discovery responses are decoded with `JSON_THROW_ON_ERROR` and must be objects with non-blank endpoint strings; `expires_in` and `max-age` match `/^[0-9]+(\.[0-9]+)?$/` and are clamped before the integer cast.
Why: a cache refresh must not discard a session, and parser detail must not reach error messages. No lock is forced: PHP serves one request per process.
Where: `templates/php/auth/oauth/*.mustache`, `BetterPHPCodegen.renderSchemeAuthenticator`.
Test: `OAuth2TokenManagerTest`, `OAuth2AuthCodeAuthenticatorTest`, `OAuth2PasswordAuthenticatorTest`, `OAuth2ImplicitAuthenticatorTest`, `OpenIdConnectAuthenticatorTest`.

### Authorize URL and form space encoding (R-space-encoding)
Rule: `buildAuthorizationUrl` uses `http_build_query(..., PHP_QUERY_RFC3986)` (`%20`); the form-urlencoded request body keeps `+`.
Why: RFC 3986 for URLs, form encoding for bodies; never revert the authorize URL to a default encoder.
Where: `auth/oauth/oauth2_auth_code_authenticator.mustache`, `value_serializer.mustache`.
Test: `OAuth2AuthCodeAuthenticatorTest`, `ValueSerializerTest`.

### Binary and non-JSON response handling (D30, D31, D32)
Rule: a `format: binary` success response is a `ByteStream` (see "Streaming: binary responses"); the `binary` return token and the base64 decode below remain for a buffered call whose return type is `string` and whose body is not text. A text or absent content type returns the body unchanged, anything else is strictly base64-decoded and a failure throws `SerializationException`, never routed to `ObjectSerializer::deserialize`. A non-JSON success type on a non-binary return gives the body only for `string` with a text media type; otherwise `SerializationException`. `format: byte` responses use one strict decoder.
Why: one rule for JSON, absent, text and binary content types.
Where: `base_api.mustache`, `api/api.mustache`, `BetterPHPCodegen` binary-response rewrite.
Test: `BaseApiTest`.

### Request bodies and multipart (D35, D36, D39, D89, R-multipart-filename)
Rule: a binary request body is a `BodySource` and is sent verbatim, as it is read, for any content type (see "Streaming: uploads"; an `\SplFileObject`, resource or PSR-7 stream taken from a multipart map for a raw content type becomes a `BodySource` and is never drained); multipart scalar parts are plain text parts, `DateTimeInterface`, `BackedEnum` and uuid objects count as scalars and only models are `application/json` parts; no part carries `Content-Transfer-Encoding`; x-www-form-urlencoded rejects nested objects; a `BodySource` file part sends the field name as its filename, an `\SplFileObject` its real filename and sniffed MIME.
A form-urlencoded field whose Encoding Object sets `style` or `explode` (`formStyled`, D165) is written into the form map through `ValueSerializer::serializeStyled(..., 'query', ...)` and `putQueryParam`, so a joined value is one field encoded with the form rules and an exploded list repeats the key. A multipart field whose Encoding Object declares a Content-Type or fixed part headers (`partEncoded`, D166) is wrapped by `ValueSerializer::encodedPart` in `EncodedPart` (item by item for a list); `AbstractApiClient::multipartSource` writes the declared Content-Type in place of the chosen one and then each header in declaration order, the form encoder and `extractBinaryPart` look through it with `EncodedPart::unwrap`, and `serializeBody` hands a part map of any `multipart/*` subtype to the transport.
Why: identical multipart bytes from both transports, because one encoder serves them.
Where: `base_api.mustache`, `abstract_api_client.mustache`, `encoded_part.mustache`, `api/operation_prelude.mustache` (and its copy in `api/api.mustache`).
Test: `BaseApiTest` (serializationwire 502, 503), `DefaultApiClientTest`, `MultipartModelPart` fixture.

### Required string parameters and error naming (D28, R-empty-required)
Rule: a required string parameter (path, query, header, form, cookie) must be non-empty, else `\InvalidArgumentException("Missing the required parameter '<name>' when calling <Class>.<operation>")`, naming the caller-facing `{{paramName}}`; the exception is a query parameter with `allowEmptyValue: true`. A null required Options object reports the same message.
Why: an empty string is not a present value; one message in all twelve.
Where: `api/api.mustache`.
Test: per-tag API tests (`tests/Api`), `BaseApiTest`.

### Multi-consumes selector rejects unknown values (R-content-type-selector)
Rule: an unrecognised request content type throws `\InvalidArgumentException`; null defaults to the first declared type.
Why: a typo must never ride the wire as an undeclared Content-Type.
Where: `api/api.mustache`, `base_api.mustache`.
Test: `BaseApiTest`.

### Compressed responses (R-content-encoding, R-empty-body)
Rule: `br` and `zstd` raise when the optional extension is absent (never return still-encoded bytes); an unrecognised or chained `Content-Encoding` raises and is wrapped into `ApiException` with the response status; `identity`, absent, and an empty body (`$body === ''`) pass through; returned response headers drop `Content-Encoding` and `Content-Length` once the body is decoded (D92, same decision). A decoder registered with `TransportOptions::builder()->contentDecoder(name, decoder)` (D205) is looked up first, by trimmed lower-case name, on a buffered call only (`string` in, `string` out; `AbstractApiClient::decodeRegistered`, from both `decompressBody` and `decompressWithin`), and its name is appended to the `Accept-Encoding` of a buffered call (`getSupportedEncodings`); a streamed call offers only `STREAMING_ENCODINGS`. Like `maxResponseBytes`, only the bundled transport applies them: `AbstractApiClient::contentDecoders()` returns `[]` and `DefaultApiClient` overrides it, so `Psr18ApiClient` is untouched.
Why: returning encoded bytes is silent corruption; an empty 204 with a stale header has nothing to decode.
Where: `default_api_client.mustache`, `abstract_api_client.mustache`.
Test: `DefaultApiClientTest`, `DefaultApiClientUnitTest` (brotli and zstd tests run in the container where the extensions are installed).

### Parameter encoding (D47, D48, D49, D50, D51, D81, D82)
Rule: object-valued query and header parameters (a model, a `\Ds\Map` or an associative array) become a wire-keyed map in `serializeObjectStyled` (a model through `ObjectSerializer`, null entries left out) and expand per the style (D139); a path value of exactly `.` or `..` throws; `allowReserved` leaves only the RFC 3986 query-legal reserved set literal (PSR-7 already encodes `# [ ]`); `format: byte` parameters are `base64_encode`d; `format: time` is `H:i:s` plus `.v` only when non-zero (pending in the golden); a `\Ds\Set` or `\Ds\Collection` parameter expands like an array via `toArray()`.
Why: one wire rule per type in all twelve.
Where: `value_serializer.mustache`, `object_serializer.mustache`, `api/api.mustache`.
Test: `ValueSerializerTest`, `ObjectSerializerTest`.

### Model decode and encode rules (D54, D57, D58, D60, D62, D63, D65, D66)
Rule: the typed additional properties of a model whose value schema is an integer check the int32 range at decode (`ADDITIONAL_PROPERTIES_INT32`), and a decode failure that names a property path adds the refused wire value to the `SerializationException` message (`ObjectSerializer::decodeFailureMessage`); `int32` range of declared properties is checked after denormalise against a per-model `INT32_PROPERTIES` list and on normalise (pending in the golden; `int64` needs nothing, overflow is already rejected); `date-time` accepts only RFC 3339 with an offset through `ObjectSerializer::parseRfc3339`, never the host clock or zone; `format: byte` fields are validated in the post-denormalise hook with a strict base64 regex and `base64_decode`; a defaulted `$ref` enum emits `Availability::ON_HOLD` as the constructor and property default; `format: uri` rejects relative references; an `additionalProperties` key that collides with a declared property loses to the declared value; a null element of an array or map of models throws unless the element schema is nullable.
Why: identical accepted and rejected inputs in all twelve.
Where: `object_serializer.mustache`, `models/model.mustache`, `BetterPHPCodegen` enum default fix.
Test: `ObjectSerializerTest`.

### Codegen escaping and names (D40, D41, D42, D43, D44, D45, D46, D22)
Rule: string defaults and enum literals are single-quoted with only `\` and `'` escaped (the single-quoted PHP literal interprets nothing else), so `shouldEscapeQuotationMark` is false and `escapesEnumControlCharacters` is false; doc prose breaks `*/`; `composer.json` descriptions use a JSON-string lambda; per-operation server enums are rendered once per `serverEnums` entry; digit-leading enum names get the `V_` prefix; reserved-word escaping applies only to names PHP cannot use (a field's reserved set in `PhpModelDescriptor` is only `this`); model names that collide with PHP or SDK types get the `Model` prefix from a dedicated reserved-model-name set; the default `User-Agent` product token is the composer package segment (not `invokerPackage`).
Why: one escaper per target literal and one reserved-word rule in all twelve; leading underscores trip phpcs.
Where: `PhpModelDescriptor.java` (the trailing-underscore escape, the field reserved set `this`), `BetterPHPCodegen.java` (`toPhpEnumCaseName`, `toDefaultValue`, `userAgentDefault`), `composer.mustache`, `api/api.mustache`.
Test: `PhpReservedWordsSpec`, `PhpFormattingSpec`, golden diff.

### List rendering in messages (D20)
Rule: allowed values for server variables and declared content types render as `[a, b, c]` (`'[' . implode(', ', $x) . ']'`); done in the templates in batch 10, the golden waits for regeneration.
Why: one list syntax in all twelve.
Where: `server_configuration.mustache`, `api/api.mustache`.
Test: `ServerConfigurationTest`, per-tag API tests.

### Value semantics and string forms (D23, D24, D27)
Rule: every model has a field-dumping string form and union wrappers get the same equality; `ApiResult::headers` is a defensive copy. Equality (issue #154) is `equals(?self $other): bool` on every model and union wrapper, comparing all properties through `ObjectSerializer::valuesEqual`: nested models by their own `equals`, lists and maps by content, sets as unordered members, date-times by instant, enums by case; a different class or null is never equal and nothing throws.
Why: identical diagnostic and equality behaviour; php had no equality before #154, so `==` on the readonly objects was the only comparison.
Where: `models/model.mustache`, `model_equals.mustache`, `object_serializer.mustache` (`valuesEqual`).
Test: `ApiResultTest`, `ComposedSchemaTest`.

### Typed defaults (R-defaults, forced)
Rule: php types a defaulted, schema-non-nullable property as non-nullable (`Defaults::$retries int = 3`, `Order::$status OrderStatusEnum = PLACED`) and rejects `null`; a property with no default stays `?type = null`. Do not align php to the looser majority.
Why: spec-faithful (it honours the nullable versus optional distinction).
Where: `models/model.mustache`, `BetterPHPCodegen.toDefaultValue`.
Test: `ObjectSerializerTest`, petstore `Defaults` model golden.

### Own files and names forced by PSR-4 and `\Exception` (R-forced-files)
Rule: `ConfigurationBuilder`, `ServerVariable`, `NoAuth`, `Psr18ApiClient`, `RawHttpResponse`, `PreciseDuration` and the Ds, URI, duration and decimal normalizers are separate public classes; the OAuth2 error code is `errorCode`, with `statusCode` held in `OAuth2ServerException`'s own property (its `getCode()` is 0, while `ApiException` passes `statusCode` to the parent as `$code`); the composer package name carries the `openapi/` vendor.
Why: PSR-4 one class per file, `\Exception::$code` is `int`, Composer needs `vendor/package`.
Where: `BetterPHPCodegen.registerAuthSupportingFiles`, `errors/OAuth2ServerException.mustache`, `composer.mustache`.
Test: `PhpStaticAnalysisSpec` (`composer dump-autoload --optimize --strict-psr`).

### `format: decimal` is `Brick\Math\BigDecimal`; a bare number is a float (R-number)
Rule: `format: decimal`, number- or string-shaped, maps to `\Brick\Math\BigDecimal` (`brick/math`, #157); a bare `number`, `float` and `double` stay `float`, and the README "Decimal / `format: number` precision" section states the loss for them. Symfony also routes `int64` through `float` above 2^53 (documented, same section).
How: `json_decode` makes a float of every fraction, so the digits come from the JSON text. `ObjectSerializer::deserialize()` keeps the text; `liftDecimals()` walks a model payload by a per-class plan (decimal, list or map of decimals, nested model; an allOf base resolves to its subtype) and swaps each decimal for a `BigDecimal` before Symfony denormalizes, reading a number's digits from a second decode of the text in which every number is quoted (`decodeKeepingNumberText()`, built on first use and addressed by the payload path). A string decimal (`#[WireFormat('decimal')]`, from `vendorExtensions.isDecimalString`) is read only from a JSON string, a number decimal only from a JSON number, both with a bounded `BigDecimal::parse` (4096 digits). On encode `DecimalNormalizer` emits a per-process NUL-prefixed marker that `serialize()` replaces with the bare digits after `json_encode`; `flattenAdditionalProperties()` turns the marker back into text for a string decimal. `stringify()` writes `toString()` (plain notation, scale kept). `valuesEqual()` compares decimals by value.
A oneOf or anyOf variant keeps the text (#188): the union branch of `deserializeInternal` records the union's place in `$unionPath` around `build()`, and the public `deserialize()` the variant goes through uses it once instead of starting afresh; a discriminated oneOf held in a model field is resolved to its variant by `concreteClass()`, so `liftDecimals()` reads its decimals before the union is built.
Limits: a decimal reached without the JSON text (a payload the caller decoded, a non-discriminated oneOf or an anyOf held in a model field, a typed additionalProperties value) is read from its float in the shortest form; a model in a deepObject query parameter goes through `json_decode` and loses digits.
Where: `PhpModelDescriptor` (the `DECIMAL` scalar, which the shared `DescriptorTypes.schemaType` gives a `format: decimal` number), `BetterPHPCodegen` (`toDefaultValue`), `object_serializer.mustache`, `serializer/decimal_normalizer.mustache`, `models/model.mustache`, `composer.mustache`, `readme.mustache`.
Test: `ObjectSerializerTest` serializationobject 410 to 413, `ValueSerializerTest` serializationparam 106.

### Security comment only on `security: []` (R-no-auth-comment)
Rule: the "explicitly unauthenticated, pass the no-auth sentinel" comment appears only on `vendorExtensions.op.securityNone` operations; inherited-auth operations say they inherit the global requirement and pass `null`.
Why: the comment used to contradict the code on every other operation.
Where: `api/api.mustache`.
Test: golden.

### Maps of `format: byte` (R-byte-map)
Rule: `format: byte` map values round-trip as base64 strings on the wire through an accessor pair, never a plain map copy.
Why: raw map copy left the surface base64-undecoded.
Where: `models/model.mustache`, `object_serializer.mustache`.
Test: `ObjectSerializerTest`.

### oneOf and anyOf no-match string (R-oneof-string)
Rule: the central `ObjectSerializer` throws `No oneOf/anyOf variant matched the JSON`; non-discriminated variants are tried in declaration order.
Why: shared central-helper wording; the per-model wordings elsewhere are not harmonised.
Where: `object_serializer.mustache`, `models/model.mustache`.
Test: `ComposedSchemaTest`.

### Spec gates are thinner than the client Makefile in one place (R-known-thin)
Rule: the client `make format` is `phpcbf || true` (no Rector) and `make lint` is phpcs only, while the specs also gate `php-cs-fixer check` and a Rector dry run. Accepted as-is; do not strengthen the Makefile into a cascade of golden fixes.
Why: WONTFIX, see the known-thin gates in the shared file.
Where: `makefile.mustache`, `PhpFormattingSpec`, `PhpModernizationSpec`.
Test: the two specs.

### Mock seam (mocking001 to 009, issue #122 and the Invoker line of #131)
Rule: every API group has an interface and the client has one where the language can state it, additive next to the existing classes, using only SDK and standard-library types. `<Group>ApiInterface` and `ClientInterface` (one file each, PSR-4), with `get<Group>()` accessors beside the `readonly` properties because interface properties need PHP 8.4. `ClientInterface` is not the PSR-18 `Psr\Http\Client\ClientInterface`: `Client.php` imports the PSR one, so it names ours by its full name. The tests build fakes with `fakeGroup()` in `tests/bootstrap.php`, which generates a class from the interface with reflection and `eval`. Tests: tests/ClientTest.mustache (001, 002, 007, 008), tests/api/PetApiTest.mustache (003 to 006), tests/bootstrap.php (the fake builder). Where: the templates named above, `BetterPhpCodegen`, the README template (`Testing your code`), `docs/languages/php.md`.

## Decisions taken in batch 6

### Float text is the shortest round-trip form
Rule: `ObjectSerializer::stringify` writes a finite float with `json_encode(..., JSON_PRESERVE_ZERO_FRACTION)` (exponent marker upper-cased), so query, path, header, form and multipart text carry the same digits as a JSON body whatever the `precision` ini says. Non-finite values keep the `(string)` form.
Where: `object_serializer.mustache`. Test: `ObjectSerializerTest` (precision ini set to 14).

### A bad `caCertPath` fails with `verifySsl` off too (D73)
Rule: the CA file is read and parsed first; `cafile`/`capath` are set only when verifying.
Where: `default_api_client.mustache`. Test: `DefaultApiClientUnitTest`.

### An unreadable body or part throws
Rule: a binary body file, and a multipart `\SplFileObject` part, that cannot be read throws `\InvalidArgumentException` naming the path ("Failed to read request body file", "Failed to read multipart file") before anything is sent; it never sends an empty body.
Where: `base_api.mustache`, `abstract_api_client.mustache`, `body_source.mustache`. Test: `BaseApiTest`, `Psr18ApiClientUnitTest`.

### One OAuth2 expiry margin and expiry reset
Rule: the token is stored expiring 30 s early (never more than its lifetime) and read with no second margin, so a 60 s token is reused for 30 s; a response without `expires_in` clears the previous expiry; invalid JSON reports `Token response is not valid JSON`, a list or scalar `Token response is not a JSON object`.
Where: `auth/oauth/oauth2_token_manager.mustache`. Test: `OAuth2TokenManagerTest`.

### Redirect refusals, no-Location tail, maxRedirects, Accept-Encoding
Rule: the three refusals use the shared wording and carry the real lower-cased response headers; a final 3xx without a usable `Location` after the budget is returned, not refused; `maxRedirects < 0` throws `Invalid maxRedirects: must not be negative (got N)`; a caller's `accept-encoding` in any casing suppresses the SDK's own, and the body-less Content-Type removal is case-insensitive.
Where: `abstract_api_client.mustache`, `transport_options.mustache`. Test: `DefaultApiClientUnitTest`, `TransportOptionsTest`.

### SKILLS model sample
Rule: the sample builds the first model with named arguments for its required scalar and collection properties.
Where: `skills.mustache`. Test: golden.

### Pinned messages
Rule: the timeout message, the use-after-close message and `Authorization code must not be empty` are asserted verbatim.
Test: `TransportOptionsTest`, `DefaultApiClientUnitTest`, `OAuth2AuthCodeAuthenticatorTest`.

## Decisions taken in batch 7

### One OAuth2 expiry margin, one-year ceiling, strict grammar (D08)
Rule: a token is stored expiring `min(60 s, expires_in / 2)` early and read with no second margin, so a 60 s token is reused for 30 s and a 30 s token for 15 s; tests that need an already-stale token send `expires_in` 0. `expires_in` strings match `^[0-9]+(\.[0-9]+)?$` after trimming ASCII whitespace (hex, exponent, sign, underscore, trailing dot are stale), and the parsed value and the OIDC `max-age` are clamped to 31 536 000 s before any arithmetic (an over-long digit run saturates to the ceiling).
Where: `auth/oauth/oauth2_token_manager.mustache`, `auth/oauth/openid_connect_authenticator.mustache`. Test: `OAuth2TokenManagerTest`, `OpenIdConnectAuthenticatorTest`.

### Ambient proxy variables are ignored (D74)
Rule: with no `TransportOptions::proxy` the Symfony client gets `no_proxy = '*'`, so `http_proxy`, `https_proxy`, `all_proxy` and `no_proxy` in the environment are never used (implemented in the template in batch 7; it was only described before).
Where: `default_api_client.mustache`. Test: `DefaultApiClientTest` (dead proxy in `$_SERVER`).

### A text body for a typed return is a `SerializationException`
Rule: a non-JSON text 2xx body (text/plain, XML) for any return type other than `string` or no return type throws `SerializationException` naming the Content-Type; `string` and untyped operations still get the body unchanged. Binary (non-text) bodies keep the base64 path.
Where: `base_api.mustache`. Test: `BaseApiTest`.

### Canonical serializer messages (D15)
Rule: deserialize failures read `Failed to deserialize JSON: <detail>` (no `to <class>`), and a JSON text nested past 1000 levels fails with `JSON nesting depth <N> exceeds limit 1000` from an SDK pre-scan that only runs when the text holds more than 1000 openers and ignores brackets inside strings.
Where: `object_serializer.mustache`. Test: `ObjectSerializerTest`.

### Proxy errors do not echo credentials (D79)
Rule: the three `Invalid proxy URL` messages render the URL with any userinfo replaced by `***@`.
Where: `transport_options.mustache`. Test: `TransportOptionsTest`.

### Symfony constraint floor
Rule: Symfony components are required as `^6.4|^7.4` (6.0 to 6.3 are end of life). Symfony 8 is not admitted until the templates and the php spec are verified against it; the PSR-18 transport already lets an application avoid the Symfony client.
Where: `composer.mustache`.

### Auth behaviour added in batch 7
Rule: a 401 on a request authenticated by an OAuth2 or OIDC authenticator calls its new public `invalidateAccessToken()` and replays the request once with a fresh token (a refresh grant first); a body that is not a string or null is not replayed and a failed re-authentication leaves the 401. A per-call authenticator from `Options` gets the transport injected before use. The authorization-code URL carries a PKCE S256 `code_challenge` and `exchangeCode` sends the matching `code_verifier`. OIDC discovery rejects an `issuer` that differs from the discovery URL minus `/.well-known/openid-configuration` (a document with no issuer is accepted) and an authorization or token endpoint that is not https unless loopback. A request sent with `noRedirect` (the token POST) omits `TransportOptions::defaultHeaders`. A cross-origin redirect also strips any header whose name contains key, token, secret, auth or credential, and any transport default header except `User-Agent`. The OIDC authenticator appends a fresh 43-character `nonce` last to each URL and consumes it in `exchangeCode`, which passes an id_token check (`?\Closure`, internal) through `OAuth2AuthorizationCodeAuthenticator::exchangeCode` to `OAuth2TokenManager::exchange`: nonce, discovered issuer, client id in `aud`, `exp` with 60 s skew; a failure is `OAuth2TokenException` and restores the previous session; no signature check (D140).
Where: `base_api.mustache`, `auth/oauth/*.mustache`, `abstract_api_client.mustache`. Test: `BaseApiTest`, `OAuth2AuthCodeAuthenticatorTest`, `OpenIdConnectAuthenticatorTest`, `DefaultApiClientUnitTest`.

### Rendering and headers
Rule: `ApiException::__toString()` shows at most 1024 body bytes with `... (N more bytes)`, escapes control characters as `\xNN`, and renders `authorization`, `proxy-authorization`, `cookie`, `set-cookie`, `www-authenticate`, `proxy-authenticate` and any header named like key, token or secret as `***`. A decoded response drops `content-encoding` and `content-length` from the returned headers (D92). Models with a `format: password` property define `__debugInfo()` that masks it.
Where: `api_error.mustache`, `abstract_api_client.mustache`, `models/model.mustache` (`decided.hasPasswordFields`). Test: `ApiExceptionTest`, `DefaultApiClientUnitTest`, `ObjectSerializerTest`.

### Decisions taken in batch 9 (verified)
Rule: `TransportOptions::$maxRetries` (builder `maxRetries()`, default 2, 0 disables, negative rejected) retries a request after a network error that happened before a response and after 408, 409, 429 and 5xx except 501. The wait is 0.5 s doubling to 8 s, cut by up to 25% of jitter, and a `Retry-After` (seconds or HTTP date, at most 60 s) replaces it. The loop is `AbstractApiClient::sendWithRetries()`, which `BaseApi` uses for any client derived from `AbstractApiClient` (a bare `ApiClient` implementation sends once); it takes a header builder that is called on every attempt, so authentication, cookies and trace context are rebuilt. A body that is neither null nor a string (stream, multipart parts) is sent once. The whole call, waits included, stays inside the one `timeout` (an attempt is bounded by the remaining budget, and a wait that would outlast it ends the loop with the last failure). Token requests, redirect hops and the 401 replay go through `sendRequest()` and are not retried. A cancellation (S7) ends a wait early with `CancelledException`. F855 (public `invalidateAccessToken()`, one replay, no replay of a non-string body), F858 (PKCE S256; the nonce came later with D140) and F1080 (rendering cap, `\xNN`, masked headers) were already in place from batch 7 and are unchanged. F825 is rust only.
Where: `abstract_api_client.mustache`, `base_api.mustache`, `transport_options.mustache`, `transport_options_builder.mustache`, `readme.mustache`, `skills.mustache`. Test: `DefaultApiClientUnitTest` (count, backoff, `Retry-After`, no retry on 400/404/501, budget, `maxRetries(0)`, network errors, bodies, rebuilt headers), `BaseApiTest` (rebuilt authentication on retry; the status table runs with `maxRetries(0)`), `TransportOptionsTest`. `StubbedDefaultApiClient` overrides the protected `pause()` and `jitter()` seams so no test sleeps.

### Wire names on encode, object parameters, deserialize message (verification fixes)
Rule: the `DsAwareObjectNormalizer` is built with a `MetadataAwareNameConverter` over an `AttributeLoader`, so every model key is read and written under its `SerializedName` in both directions (without it a `min_age` or `2fa` property was emitted as `minAge` or `n2fa` and a `{"2fa":true}` body left it null); `flattenAdditionalProperties` therefore matches properties by wire name. A model passed as a styled query, path or header parameter is laid out by `ValueSerializer::serializeObjectStyled` (form and simple, exploded or not, label, matrix, space and pipe delimited); an exploded form object is a name-keyed map that `ValueSerializer::putQueryParam` merges into the query, every other value is set under the parameter name. Every deserialize failure that is not already a `SerializationException` is wrapped as `Failed to deserialize JSON: <detail>`. A `Location` with an unusable host (`http://[bad`) is not followed.
Where: `object_serializer.mustache`, `value_serializer.mustache`, `api/api.mustache`, `abstract_api_client.mustache`. Test: `PetApiTest`, `ObjectSerializerTest`, `DefaultApiClientUnitTest`.

### Decisions taken in batch 10 (-)
Rule: a model named like a type PHP forbids as a class name (`String`, `Object`, `Int`, `Mixed` and the rest, any case) takes the `Model` prefix from the forbidden type names of `PhpModelDescriptor`, which the shared `toModelName` applies; `Error` and `Result` are legal in the models namespace and keep their names. A path or body parameter named `options`, `server` or `requestContentType` gets a `Param` suffix (`getInjectedArgumentNames`). Non-discriminated anyOf variants are tried in declaration order (`composedSchemas.anyOf`, as oneOf already was; the bare `anyOf` set is alphabetical, D64). A token response whose `token_type` is neither missing nor `bearer` (any case) is an `OAuth2TokenException` `Unsupported token_type in token response` that never echoes the value. The server-variable and content-type messages render `[a, b, c]` (D20, the template had still printed a bare `implode`), `ServerConfiguration::getUrl()` substitutes in one `strtr` pass so a placeholder a value introduces is never expanded again, and an unreadable CA file reads `failed to read CA certificate from "<path>": <cause>` (D79). The named examples of an optional parameter reach the options class docblock as `@example`. The Makefile has an `audit` target (`composer audit`). The README follows the java layout (Installation, Usage, Raw responses, Timeouts, Automatic retries, Expired tokens, Request id, Custom HTTP client, Build, Test, Package, Caveats, Not supported with XML, Link Objects and mutual TLS listed) and SKILLS Configuration has `Custom Transport Options`, `Retries`, `Custom HTTP client`, `Cancellation` and `Raw responses, timeouts and the request id`. Enum cases are documented as `->value` (a backed enum cannot be interpolated; forced).
Not done in php: a `retryAfter` accessor (a public API addition that must land in all twelve at once); a `maxResponseBytes` option (#112); and a released redirect hop, which needs no test because every hop is read to completion by `getContent(false)` before the loop continues.
Where: `BetterPHPCodegen.java`, `models/model.mustache`, `auth/oauth/oauth2_token_manager.mustache`, `server_configuration.mustache`, `api/api.mustache`, `api/options.mustache`, `default_api_client.mustache`, `makefile.mustache`, `readme.mustache`, `skills.mustache`.
Test: `BetterPHPCodegenTest`, `BearerAuthenticatorTest` (a Unicode space is rejected by the printable-ASCII rule), `TransportOptionsTest` (IPv6 literal proxy), `ServerConfigurationTest`, `DefaultApiClientUnitTest` (non-BMP filename, extension table, identity encoding, CA cause:), `DefaultApiClientTest` (repeated response headers), `StoreApiTest` and `PetApiTest` (typed status routes), `OAuth2TokenManagerTest` (the three D07 messages, `token_type`), `ObjectSerializerTest` (byte-array content), `ComposedSchemaTest` (declaration order). F1124 already holds in php (Separator, o'neil server, nickname ZZZZZZZZZZ, slug 12/ab).

### Decisions taken in wave 2 (-)
Rule: every `ApiException` (and subclass) built by `BaseApi` carries `getRequestMethod()` and `getRequestPath()` (the path of the URL, query and fragment dropped); `__toString()` adds a `Request: GET /items/7` line after the status line; `getMessage()` is unchanged (`API returned status code N`). An options object (`...Options`) gains `timeout` (positive ms), `headers` (win over a configured header of the same name, also over the authenticator's) and `maxRetries` (0 or more), validated at construction with the `TransportOptions` messages; `BaseApi` passes them to `AbstractApiClient::sendWithRetries()`, a transport written straight against `ApiClient` gets the headers and ignores the other two. A parameter named `auth`, `timeout`, `headers` or `maxRetries` takes the `Param` suffix like `options` does. Models are immutable: every property is `public readonly`, there is no default on the property (the constructor keeps the defaults), and each property has `withX()` returning a copy built with named constructor arguments (`withAdditionalProperties()` too; `additionalProperties` is a read-only property holding the `\Ds\Map` the constructor creates, filled by the serializer through `putAll`). A oneOf or anyOf wrapper has `fromX()`, `isX()` and `asX()` for each model, scalar and date variant (the `\Ds` container and file variants have none: they need generics a native type cannot carry); the loose `__construct(mixed)` stays because the serializer builds wrappers with it. An operation with several 2xx schemas passes `successTypes` (`'201' => \Model`, `'2XX' => ...`) to `BaseApi`, which decodes the body as the schema of the status that arrived and wraps it in the result union, falling back to trial decoding only when no status matches. The floor is PHP 8.3: `format: uri` is a `string` (no `UriNormalizer`, no `ext-uri`), redirect `Location` resolution is RFC 3986 section 5.2 in pure PHP, `array_any` is gone. `Bearer`, `Basic` and `ApiKey` authenticators take their credential as an argument or, when it is `null`, from an environment variable (read once at construction, empty is unset, a missing one throws `InvalidArgumentException` when the authenticator is built); Bearer and ApiKey also take a `\Closure` provider called per request; the variable names are the shared per-scheme names of wave 3 below. The generator options `authors` (comma separated, `Name <email>`), `homepageUrl`, `repositoryUrl`, `documentationUrl`, `issueTrackerUrl` and `licenseId` reach `composer.json` (`authors`, `homepage`, `support`, `license`) and the README. `sendRequest()` has a `noDefaultHeaders` argument that the token POST and OpenID Connect discovery set so an `Authorization` or API key default header never reaches the identity provider (`noRedirect` is no longer about headers). A decoded number that overflows to infinity (`1e400`) is a `SerializationException` in a top-level float, a container element and a model field. A required property that is nullable is `?type` with no default, keeps an explicit `null`, a missing key is an error, and its key is always written (`null` when unset) through the `REQUIRED_NULLABLE_PROPERTIES` constant. A binary request body is `\SplFileObject|StreamInterface|string` (raw bytes), a multipart file field stays `\SplFileObject` or a PSR-7 stream. The options docblock keeps the named examples of an optional parameter.
Why: the owner decisions of 2026-11-17 plus the triaged parity findings; the same shape in all twelve, in PHP idiom (named arguments, `readonly`, `withX`).
Where: `api_error.mustache`, `errors/*`, `base_api.mustache`, `abstract_api_client.mustache`, `api_client.mustache`, `api/api.mustache`, `api/options.mustache`, `per_call_arguments.mustache`, `models/model.mustache`, `model_var_type.mustache`, `object_serializer.mustache`, `auth/*`, `composer.mustache`, `readme.mustache`, `skills.mustache`, `phpstan_neon.mustache`, `rector.mustache`, `BetterPHPCodegen.java` (`unionVariants`, `addCopyArguments`, `composerExtras`, `resolveEnvPrefix`, `exampleDocLines`).
Test: `ApiExceptionTest` and `BaseApiTest` (request context), `PetApiTest` (per-call headers, options validation, in-memory binary body), `DefaultApiClientUnitTest` (per-call `maxRetries` and `timeout`, default headers off without `noRedirect`), `StoreApiTest` (multi 2xx by status, union accessors), `ComposedSchemaTest` and `MetadataTest` (variant accessors, immutability, `withX`), `ObjectSerializerTest` (uri string, required nullable, infinity, out of range), `BearerAuthenticatorTest`, `BasicAuthenticatorTest`, `ApiKeyAuthenticatorTest` (environment, provider), `OpenIdConnectAuthenticatorTest` and `OAuth2TokenManagerTest` (no default headers), `Psr18ApiClientUnitTest` and `DefaultApiClientUnitTest` (relative redirects), `BetterPHPCodegenTest`, `PhpFormattingSpec` (plural examples).
The new package metadata options have no defaults or CLI registration in `AbstractBetterCodegen`; the templates read the keys when they are present.

### Decisions taken in wave 3 (for every operation,  per-scheme variables)
Rule: `mintsOptionsForEveryOperation()` is `true`, so every operation, also one with no query, header, form or cookie parameter and no security scheme, takes `?<Operation>Options $options = null` as its last argument (the server argument still comes before an optional options object). The options object of such an operation holds only `timeout`, `headers` and `maxRetries` (no `auth` field); `BaseApi` receives them through `per_call_arguments.mustache` exactly as for the other operations. Credentials: the environment variable of a credential is no longer one name per authenticator type (`<PREFIX>_TOKEN`) but one per scheme and field, from the shared `securitySchemeEnvVars` (`{PREFIX}_{FIELD}`, `{PREFIX}_{SCHEME}_{FIELD}` when two schemes share a field name; the prefix is the shared `envVarPrefix` option, else the API title without a trailing `SDK`; the php-only `envPrefix` option and `resolveEnvPrefix` are gone). Each generated basic, bearer, API key or OAuth 2 authenticator (client credentials, password, authorization code, implicit) declares `protected const array ENV_VARS = ['token' => 'NAME']` (fields `token`, `username`, `password`, `apiKey`, `clientId`, `clientSecret`, `redirectUri`, only those the scheme takes); `BaseAuthenticator::environmentCredential()` and `environmentHint()` read `static::ENV_VARS`, so the base classes `BearerAuthenticator`, `BasicAuthenticator`, `ApiKeyAuthenticator` and the OAuth 2 base classes used directly read no variable and no constructor signature changed. An OAuth 2 scheme class passes each credential to its base as `static::credentialOrEnvironment($clientId, 'clientId')`, which returns the argument when one is passed (an empty one too) and otherwise the variable, read once, and fails with the variable's name when neither is set. Order: the explicit argument, then the variable (read once when the authenticator is built, an empty value is unset), then the `\Closure` provider where the class has one (a provider is never combined with an environment read); a credential found nowhere throws `InvalidArgumentException` naming the variable(s), before the client exists. The OpenID Connect authenticator stays explicit-only (the SsoAuth scheme reads no variable, see authscheme008). The OAuth 2 flows read the environment when a credential is not passed, by owner decision (#119), as every other SDK does. F866: a `$ref` with a sibling `default` starts at it: `BetterPHPCodegen.siblingDefaultLiteral` turns `siblingDefault*` into a constant expression (an enum case, or a string, int, float or bool literal) that `addSiblingDefaultLiterals` stores as `vendorExtensions.siblingDefaultLiteral` on `vars`, `allVars`, `requiredVars` and `optionalVars`; `model.mustache` writes it as the constructor default of an optional property (`?Availability $availability = Availability::ON_HOLD`). It is deliberately not the property's own `defaultValue`: that would reorder the constructor behind the other optional properties and drop the `?`.
F857 (owner decision): the `Client` constructor takes `?Authenticator $authenticator = null`, the transport options and the transport, then one optional `?Authenticator` named parameter per distinct supported security scheme, named by the camelCase scheme id (`BetterPHPCodegen.processOpenAPI`, `schemeCredentials`). The credentials reach `BaseApi` as `array<string, Authenticator>` keyed by scheme id; each operation passes its requirement as a literal (`securityRequirements: [['apiKeyHeader'], ['petStoreBearer']]`, from `fromOperation`, `phpSecurityRequirements`) and `BaseApi::schemeAuthenticatorFor()` takes the first alternative whose schemes are all configured, joining several with `CompositeAuthenticator`; none configured sends no credential. With no scheme credential the first authenticator still serves a secured operation (the `withToken()` path). There is no per-call authenticator: `injectAuthFieldContext` gives no options object an `auth` field. F1078: `ClientLifecycle` is shared by the client and every API group; `Client::close()` closes it, so a later call fails with `\LogicException('client closed')` (the same message `AbstractApiClient` raises), and only a transport the SDK built is released. F840: an operation cookie value passes raw when every character is a cookie-octet, otherwise `InvalidArgumentException` before sending (already so; tests added). F316: a model constructor validates nothing beyond PHP's native types, and an unknown enum string fails at decode (already so; tests added). F1085 is done as a shared change: the run generates the test certificates and mounts them at `tests/fixtures/certs`; none is committed.
Why: the shared generator now offers the three behaviours to all twelve languages; the same shape in every SDK, in PHP idiom (named arguments, a class constant, `?T` with a default).
Where: `BetterPHPCodegen.java` (`mintsOptionsForEveryOperation`, `schemeCredentialEnvVars`, `recordCredentialScheme`, `siblingDefaultLiteral`, `addSiblingDefaultLiterals`), `api/api.mustache`, `per_call_arguments.mustache`, `auth/base_authenticator.mustache`, `auth/bearer_authenticator.mustache`, `auth/basic_authenticator.mustache`, `auth/api_key_authenticator.mustache`, `auth/scheme_authenticator.mustache`, `models/model.mustache`, `readme.mustache`, `skills.mustache`, `client.mustache`, `base_api.mustache`, `client_lifecycle.mustache`, `auth/composite_authenticator.mustache`.
Test: `BetterPHPCodegenTest` (every-operation flag, which fields read the environment, the sibling default literal for an enum, a scalar and the shapes with none), `StoreApiTest` (per-call headers and validation on `getInventory`, no `auth` field), `BearerAuthenticatorTest`, `BasicAuthenticatorTest` and `ApiKeyAuthenticatorTest` (precedence, empty and missing, read once, a provider wins, the base class reads nothing; they build the first generated scheme class of each kind and its generated variable name), `ObjectSerializerTest` (construction, decode without the key, decode with the key, explicit `null`).

## Compiled examples (#111)

- `examples/quickstart.php` (`templates/php/examples/quickstart.mustache`, registered by `BetterPHPCodegen.getSupportingFileSpecs` when `generateExamples` is on) is a script outside the PSR-4 root: the file header, `use` of the client, `require __DIR__ . '/../vendor/autoload.php'`, then the statements of `usage_statements.mustache`, which the README Usage fence and the SKILLS Quick Start fence include too (`langswift088`). A missing variable fails with `\RuntimeException` through `getenv(...) ?: throw`, the client is closed in `finally`, and with no example operation the client is only built and closed. The shipped `phpstan.neon` (paths `.`), `phpcs.xml` and `rector.php` already cover `examples/`, so no config changed; php-cs-fixer formats `lib/` only.
- `make examples` is `php -l` on every file under `examples` plus `vendor/bin/phpstan analyse --memory-limit=-1 examples`; `make examples-run` maps `API_BASE_URL` to `{PREFIX}_BASE_URL`, passes a placeholder `{PREFIX}_TOKEN` and runs the script.
- `PhpExamplesSpec` writes every fence to `.out/fences/<file>_<nn>.php` under `namespace Fences\<File><nn>;` (so two fences may declare the same function), hoists the `use` lines of a `statements` fence above a `function fence(): void` that holds the rest, then runs `php -l` on each file and PHPStan level 9 over the directory. PHPStan is the real gate: `php -l` alone accepts an undeclared variable. Operation fences are functions taking the client and the operation's `signatureArgsNoServer`; the models fence copies one property with `withX()` instead of building a model; every statements fence imports the client class it uses.
- The gate found that every operation documented only `@throws ApiException`, so PHPStan called the SKILLS catch of the root exception dead; `api/api.mustache` now also documents `@throws SerializationException`. Behaviours `langswift086` to `langswift091` are in `tests/ConfigurationTest.mustache`, under `{{#generateExamples}}`.


- Model fields of `format: byte` hold the base64 text (`?string`), with raw bytes through `getXAsBytes()` and `setXFromBytes()`; the other eleven hold native bytes. Decode validation is decided (D58) but the representation difference is deferred, so the root "native bytes in memory in all 12" sentence is false for php.
- Deferred: schema-constraint enforcement (S3), SOCKS proxies (README), the missing `LICENSE` file, webhooks, callbacks, XML, Link Objects and mutual TLS (S11, closed #53, #70, #78, #88, #90).
- Loading OpenAPI 3.2 documents and the 3.1 and 3.2 feature backlog are tracked as epics #49 (3.2) and #96 (3.1); 3.2 documents load through the shared parser extension (D150).
- Pending in the golden although decided: S1, D17, D20, D47, D54, D74, D81. D73, D77 and the batch 6 items below are done in the templates and wait for golden regeneration.
- Not run by a spec: the warnings-fatal phpDocumentor docs build (`make docs`, deferred).
- Typed `int64` values above 2^53 lose precision through Symfony's `float` step (README caveat; not fixable without changing the wire layer).

## Shared model generator (state of the PHP step)

PHP models are written from the decided model of the shared model generator (shared file, section "Shared model generator (design of the target)"). `AbstractBetterCodegen.attachDecidedModels` runs the pipeline `ModelResolver`, `ModelDecisions`, `ModelRenderer` during every real generation and stores each `DecidedModel` at `vendorExtensions.decided` on the model and on each property (matched by wire name). The model templates print that data and nothing else about a model's shape.

Moved to shared code and `PhpModelDescriptor` data, and deleted from `BetterPHPCodegen`: the name rules and escapes, the type table and declarations, every default form, field order, the owner-named inline enums, the union variant names, accessors and type checks (`variantCheck`, `refVariantCheck`), the discriminator mapping and the subtype list, `oneOf` against `anyOf`, the wire flags (byte, int32, date, date-time item, password, writes-null), the copy methods (`copyMethods("with", ...)`), the constructor parameter type and default (`absentDefault`, `bodyContainerDefaults`), nullability and the nullable parameter type, equality, and the enum member names and raw types. The `formatUnionDefault`, `enumRawType`, `requiredNullableNames`, `orderRequiredDefaultsLast`, `has*Vars` and copy-argument code and the `model_var_type` fallback are gone.

Kept in `BetterPHPCodegen`, each with its reason:

- `modelFileFolder`: the folder derives from the configured namespace (`invokerPackage`, `modelPackage`), a per-project value a fixed layout directory cannot give.
- `writeInlineEnums`, `decidedEnumVars` and `phpBackingType`: the file writer of the enum class. It writes the members the shared generator named and decided. The backing type is a language runtime fact: a PHP enum can be backed only by `int` or `string`, so a number or boolean enum is a pure enum with a `value()` method.
- `toDefaultValue` with `toPhpStringLiteral`: an escape function. A string default is single-quoted unless it holds a control character, which only a double-quoted literal can spell. The descriptor's `controlStringPattern` carries the pattern, and the escape function remains for the API code that has no model.
- `postProcessModelProperty` (URI sub-formats kept as strings, an array of an inline enum typed as its enum class): it feeds the Options and the serializer, which read `CodegenProperty`, not the model.
- `postProcessAllModels`, `isBigDecimal`, `phpBoundCondition`, `phpRegex`, `inheritanceDepth`: the constraint validator. PHP cannot order an object with an operator (`BigDecimal` compares by method), a PCRE pattern needs delimiters and the `u` modifier, and the `instanceof` chain must test a subclass before its parent. These are formatting and runtime facts, not model decisions. `isPhpNullable` reads the decided type.
- `rewriteImportBlock` and `libraryTypeImports`: `use` statement layout and the Composer package of each library type. Formatting and a runtime fact.
- `docArrayType`, `docMapType`, `docLeafType`, `withDsGenerics`, `phpDocReturnType` and `resolvePhpType`: PHPDoc text of API parameters and return types. The model's own doc types come from the decided model.

Not yet decided by the shared generator: typed tuples (`vendorExtensions.isTuple`), which the model template still iterates through `{{#vars}}`.

### Differences from before the shared generator

Each group is an intended, harmless change. Names, ordering and qualification differ; the approach (decorators, docblocks, `\Ds` collections, readonly promoted constructor, copy methods) does not.

- A model class used in a type, a default or a mapping is written fully qualified (`\PetstoreClient\Models\Pet`) instead of as a short name with a `use`. One rule for every reference, and no import collision.
- `DISCRIMINATOR_MAPPING` lists variants in the order of the decided model, not the order of the legacy mapping.
- A `oneOf` or `anyOf` with a discriminator and no mapping names each model variant by its schema name (the implicit mapping of the OpenAPI document), so the lookup runs. Before, such a union always threw.
- A union variant that is an enum gets `from`, `is` and `as` accessors, and its deserialiser names the enum class. Before, the variant was typed `string` and had no accessor.
- A union whose variant has no name takes the name of its type, with `List` or `Map` for a container (`StringList`), instead of `Variant0`.
- A copy method (`withX`) lists its named arguments in field order of the decided model. Order of named arguments has no effect.
- An optional container with a default takes `?\Ds\Map $x = null` and builds the default in the body, as before; the decided model now states this.
- A parameter tag reads `@param \Ds\Map<string, string>|null $x` for a field the decided model marks nullable.
- An enum case that is a reserved word is no longer given a trailing underscore (`LIST`, not `LIST_`): a PHP enum case may be a reserved word.
- An integer of an unknown format (`uint64`) counts as a 32-bit integer for the wire flag, which is the shared default.
- A schema that composes a union with its own properties becomes one object with the merged properties, instead of an empty class. (`LiveServerEvent` becomes a discriminated union wrapper.)
- A model that merges an inherited property no longer renames it with a number (`object2`): `composedNameClashes(false)` keeps the property flat.

## Line length (the guard in AbstractBetterCodegen)

Rule: phpcs enforces PSR-12's 120 columns on every PHP file outside `vendor/`. A line still longer after formatting is marked by `AbstractBetterCodegen.enforceMaxLineLength()` through the shared placement: `/* phpcs:ignore Generic.Files.LineLength.TooLong */` on the line above code, ` * phpcs:ignore Generic.Files.LineLength.TooLong` above a docblock line, and `phpcs:disable` / `phpcs:enable` comments around a heredoc, because a comment inside one would be part of its text. `BetterPHPCodegen.lineLengthDirectives` supplies only the limit, the comment form, the three directives and the heredoc opener. Test: `BetterPHPCodegenTest.aLongPhpLineIsMarkedWithABlockCommentPhpcsReads`.

## Build-breaking rules

- No `//` line comments in generated php (`PhpFormattingSpec`, `^\s*//`); use `/* */` or `/** */`. `rector.php` alone is exempt.
- No HTML entities in generated code (`&amp;` and the like); write `&` and use `{{{triple}}}` or the `phpdocDescription` lambda.
- No generated file disables a tool or sniff (`phpcs:ignoreFile` is banned); name a sniff in `phpcs.xml` with a reason (currently only `PSR1.Files.SideEffects`).
- Every class must autoload under strict PSR-4, one class per file (`composer dump-autoload --optimize --strict-psr`).
- PHPStan level 9 must pass over sources and tests; PHPDoc generics are required on every `\Ds\*` type (`missingType.generics`).
- Formatting runs Rector, then php-cs-fixer, then phpcbf (exit 1 tolerated), and the output must pass `phpcs`, `php-cs-fixer check` and a Rector dry run unchanged.
- No leading-underscore names (escape with a trailing underscore instead); a leading underscore trips `Squiz.NamingConventions.ValidVariableName`.
- Do not use Pest `--testdox` with `--parallel` (leaks serialised result blobs).
- testcontainers-php sets `PortBindings` but not `ExposedPorts`, so on a strict daemon (CI) published ports get no binding; `tests/bootstrap.php` builds the chasm (4010, 8443) and squid (3128, 3129) fixtures through a container that sets `ExposedPorts` for every requested port. Any new published fixture port must be exposed there and verified on CI.
- The Dev-dependency list for client-emitted tests must match what `emitUnitTests()` emits (the shared guardrail), including for php.

## Verify

- `etc/ci-local.sh check Php` (spotless, spotbugs, unit tests and the php integration specs)
- `etc/ci-local.sh mvn -B verify -Dgroups=php` for the php specs alone
- Regenerate the goldens with `etc/ci-local.sh mvn -B test -Dtest='Generate*ClientTest,FixtureVocabularyLeakTest' -DforkCount=0 -Djacoco.skip=true -DfailIfNoTests=false`
- A container or exit-137 failure is infrastructure: re-run once before concluding anything

## Gate lessons (what broke the gate and how to avoid it)

- Generated code is verified only by the Docker specs (PhpClientSpec, PhpStaticAnalysisSpec, PhpFormattingSpec, PhpModernizationSpec). Run them with `etc/ci-local.sh check Php` before every push, not only a quick check; CI takes about 25 minutes. Rerun only that language when Docker flakes ("port already in use", mock-server startup), after `docker ps` and `lsof -i :PORT`.
- Pest `toThrow(fn ...)` resolves the closure parameter with `class_exists()`: an interface such as `\Throwable` is read as message text and the closure never runs. Type it `\Exception` and narrow with `instanceof ApiException` for PHPStan (the neon ignore pattern expects `Closure(Exception): void`). Command: `etc/ci-local.sh check Php`.
- PHPStan level 9 covers tests too: no `assertTrue(true)` (use `addToAssertionCount(1)`), guard nullable properties with `instanceof`, cast `json_encode()` (`string|false`) and `mixed` body fields, no anonymous wrapper classes in `Client`, and `\Ds\Map` keys are `mixed` so use `->toArray()` first.
- Never enable php-cs-fixer `fully_qualified_strict_types` with `import_symbols`: it shortens `\Ds\Vector` to `Vector` without a `use`. Use short imported names in signatures (a 134-character FQN signature broke the 120-column limit). Command: php-cs-fixer, then PhpStaticAnalysisSpec.
- `composer dump-autoload --optimize --strict-psr` needs one class per file and namespaces that follow directories (after `exceptions/` became `errors/` the class vanished). A shared test double such as `MockTokenApiClient` is its own supporting file. Command: PhpClientSpec, not only static analysis.
- int64 stays `int`: turning it into string put `{"id":"1"}` on the wire and Prism rejected every call. Any numeric type change needs a round-trip test against the mock server first.
- Symfony PropertyInfo turns `\Ds\Vector<Model>` into `Model[]`, so constructors receive plain arrays; test the real `PetApi::findPetsByStatus` path, not only `ObjectSerializer::deserialize`. Rewrite generic doc types for operation `@return` as well as model properties. The serializer name converter must be in line with the generated property names (escape a leading underscore with a trailing one).
- Symfony timeouts: set both `timeout` and `max_duration` and map both to the SDK timeout error. `MockHttpClient` keeps headers in `$options['normalized_headers']`, not `headers`. Command: a mock test that throws exactly the total-budget exception.
- Rector and php-cs-fixer run as write steps in post-process, and Rector can delete live branches (a redirect loop became an unconditional `break`) and wants `#[\Override]` on `__debugInfo()`. Keep dead-code rules off and keep a redirect test. Command: `composer rector -- --dry-run`.
- Do not stop emitting a type models still reference (the enum refactor dropped `*ConnectErrorCodeEnum.php`, 58 phpstan errors); keep an enum-typed property in the fixture. `#[\Deprecated]` cannot target properties, the file docblock must be `/**`, and an optional parameter before a required one is deprecated: order required, server, options.
- No `//` comments or HTML entities in generated PHP. Command: `grep -rnE '^\s*//([^/]|$)|&[a-z]+;' src/main/resources/templates/php`.
- Pest: `--testdox` with `--parallel` leaks serialised blobs, never filter with `--testsuite unit` in CI (the specs never ran), and a repo with both `test/` and `spec/` cannot bootstrap Pest. Check library signatures in `vendor/` first (testcontainers-php `withExposedPorts(array)`, Pest 3+ for phpunit 10.5).
- Toolchain: `php -v` must equal the composer `require.php` (php 8.3 crashed php-cs-fixer on 8.5 vendor code), Alpine `composer:2` uses `apk`, and a transient `pecl install` outage shows as PhpModernizationSpec ERROR, not FAILURE: reproduce with `docker run php:8.5-cli pecl install pcov` before debugging code.
- Date parameters need the `|date` marker at every `serializeStyled` call site (query, header, cookie, form); keep `format: date` fixture parameters for each. After any encoder change, `grep -rn "+profile\|scope=.*+" src/main/resources/templates/php`.

- Trace context from the caller (#136): `Globals::propagator()->inject` uses the current context (`$span->activate()`); one request at a time, so no hand-off (D95).

- **F15 (typed `additionalProperties`, #103).** PHP has no generics: the value type is the docblock `\Ds\Map<string, V>` and the protected `ADDITIONAL_PROPERTIES_TYPE` constant, read through reflection; `captureAdditionalProperties` decodes each extra through `deserializeInternal`, rejects a null unless `ADDITIONAL_PROPERTIES_NULLABLE`, and the encoder writes `byte` extras as base64.

- **Wire formats and equality (round 2).** `format: uri`, `ipv4` and `ipv6` string properties carry `#[\<Pkg>\WireFormat('<format>')]` (emitted from `isUri`, `vendorExtensions.isIpv4` and `isIpv6`); `ObjectSerializer::deserialize()` walks the decoded models, lists and maps and refuses a value that is not an absolute URI, a dotted-decimal IPv4 address with no leading zero, or an IPv6 address (`SerializationException`); `uri-reference` stays unchecked. Every model implements `\Ds\Hashable` (`equals(mixed)` and `hash()`, built from the class and the string, integer and boolean properties). `OAuth2TokenManager::stop()` is idempotent and later requests throw `OAuth2TokenException` ('The token manager has been stopped.'). D108: a token or key provider passed to `BearerAuthenticator` or `ApiKeyAuthenticator` outranks the environment variable. Cancellation tests use a `CancellationToken` (`cancelAfter()` against a silent `RawServer`); fiber-based tests stand in for concurrent callers (two fibers suspended in a transport) and for an exception thrown into a call in flight (`Fiber::throw()`).

- **D190 (security scheme 3.2 fields).** `auth/scheme_authenticator.mustache` adds a plain sentence to the doc comment of a scheme marked `deprecated: true` (`schemeDeprecated`; never a deprecation attribute) and exposes a declared `oauth2MetadataUrl` as `public const string METADATA_URL` (`oauth2MetadataUrlLiteral`, escaped in `renderSchemeAuthenticator`). Test: `tests/OAuth2ClientCredentialsAuthenticatorTest.mustache` (`bhv authscheme 700`).
- **D191 (device authorization flow).** `auth/oauth/oauth2_device_authorization_authenticator.mustache` holds the authenticator and `auth/oauth/device_authorization.mustache` the `DeviceAuthorization` value (its own PSR-4 file, registered in `registerAuthSupportingFiles`); the device request goes through the `@internal` `OAuth2TokenManager::postForm` (shared with the token request, so `device_code` follows `client_id` in the form order) and the poll through `exchange`; the private `sleep`/`clock` closures are the test seam, replaced by reflection. `recordOAuthScheme` adds `oauthDeviceAuthorizationScheme`. Test: `tests/OAuth2TokenManagerTest.mustache` (bhv authoauthtwodevice 700-706).
- **D192 (HTTP Digest).** `auth/digest_authenticator.mustache` holds `DigestAuthenticator` (reads its variables through `ENV_VARS` like basic, listed in `CREDENTIAL_FALLBACK_BASES`); `base_api.mustache` checks the type directly (no separate interface file): `$buildHeaders` adds the answer, and `invokeCall` and `openStream` replay a 401 whose challenge is accepted once, all under `{{#hasDigestAuth}}`. The private `cnonceSource` closure is the test seam, replaced by reflection. A digest scheme is a client scheme like basic. Tests: `tests/BasicAuthenticatorTest.mustache` (bhv authdigest 700, 701, 704-706), `tests/BaseApiTest.mustache` (702, 703).
- **D208 (per-call raw query).** `api/options.mustache` gives every Options class `?string $rawQuery`, validated in its constructor beside `timeout` (`InvalidArgumentException`, canonical message) and copied by `withPageCursor`; `per_call_arguments.mustache` passes it to the `invokeApiFor*` methods (null for a `Link` or next-URL page after the first), and `BaseApi::invokeCall` checks it again and appends it after the encoded query. Tests: `PetApiTest` (misc 083, options 800, options 801).
