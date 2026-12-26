# Rust

The `rust-plus` generator (`BetterRustCodegen`) produces an async Rust crate with one module per API tag, one struct or enum per model, an `ApiClient` trait with a `DefaultApiClient`, authenticators, typed errors and a test suite. It uses `reqwest` on `tokio`, with `serde` for JSON. For the rules shared by all twelve languages see [how it works](../how-it-works.md), for the type table across languages see [types](../types.md), and for settled cross-language choices see [decisions](../decisions.md).

## Versions and support policy

The generated `Cargo.toml` sets `edition = "2021"` and `rust-version = "1.89"`, and the generated README says Rust 1.89 or newer. Rust has no end-of-life policy, only a current stable release, so the floor is set by the dependencies: it is the highest `rust-version` any crate in the dependency tree declares when the lock file is resolved fresh. Today that is `uuid` 1.29, which needs 1.89 (`darling` 0.24 through `serde_with`, `encoding_rs`, the `icu` crates under `url` and `home` need 1.88). The 2021 edition's resolver does not pick older versions to suit `rust-version`, so a lower floor would fail with "rustc is not supported by the following packages". `clippy.toml` carries the same `msrv`. The generator builds and checks the golden crate in a Rust 1.96 toolchain image.

The crate forbids `unsafe` code (`unsafe_code = "forbid"`).

## Type mapping

| OpenAPI type and format | Rust type | Notes |
|---|---|---|
| `string` | `String` | Also used for `email`, `hostname` and unknown formats; a `password` is a `SecretString`. |
| `string` / `ipv4`, `ipv6` | `std::net::Ipv4Addr`, `std::net::Ipv6Addr` | Read and written through the standard library's own serde implementation: a leading zero, a prefix length, a zone id, brackets, whitespace and the wrong family fail the decode, and an address is written in canonical text. |
| `string` / `date` | `chrono::NaiveDate` | |
| `string` / `date-time` | `crate::date_time::DateTime` | An SDK newtype over `chrono::DateTime<FixedOffset>`. The offset is kept. The wire form has a numeric offset (never `Z`) and a fixed three-digit millisecond fraction. |
| `string` / `time` | `chrono::NaiveTime` | A time string with a zone offset does not round trip. |
| `string` / `duration` | `chrono::TimeDelta` | Serialised through `crate::proto_duration` as the protobuf-JSON string such as `"3600s"`, not ISO 8601. The standard library's `std::time::Duration` is unsigned and cannot hold a negative duration, so `chrono` is the documented fallback (D145). |
| `string` / `uuid` | `uuid::Uuid` | decoded from the canonical 8-4-4-4-12 text only; braced, simple and urn spellings are refused |
| `string` / `byte` | `Vec<u8>` | Base64 through a serde adapter. |
| `string` / `binary`, file bodies | `BodySource` for a raw request body and for a multipart file part; `ByteStream` (a `Stream` of `Bytes`) for a response | The response body is read as you consume it and the request body is sent as it is read, see Streaming. |
| `string` / `uri` | `String` | |
| `integer` / `int32` | `i32` | `short` maps to `i16`. |
| `integer` / `int64` | `i64` | |
| `integer` with no format | `i64` | |
| `number` / `float` | `f32` | |
| `number` / `double`, `number` with no format | `f64` | |
| `number` / `decimal` | `rust_decimal::Decimal` | Exact (D135). Read from the digits of the JSON number, never through an `f64`, and written back as a bare JSON number in plain notation. A value with more digits than `Decimal` holds (28 significant digits) fails with `SerializationException` instead of being rounded. Every digit is kept on the way in and on the way out, in a model and a list (D204). The decimal library is always a dependency, whether or not the specification uses `format: decimal` (D204). |
| `string` / `decimal` | `rust_decimal::Decimal` | Exact (D135). Read only from a JSON string (a bare number fails with `SerializationException`) and written back as a JSON string that keeps its scale, so `"12.50"` stays `"12.50"`. |
| `boolean` | `bool` | |
| `array` | `Vec<T>` | |
| `array` with `uniqueItems` | `std::collections::HashSet<T>` when `T` derives `Hash` and `Eq`, otherwise `Vec<T>` | Written in sorted order by a serde adapter so the bytes are stable. A model with a float, a JSON value or a map field derives neither `Hash` nor `Eq` (D271). |
| `object` with `additionalProperties` | `std::collections::HashMap<String, T>` | `T` is the declared value type; a free-form bucket keeps the any-type |
| free-form `object`, any type | `crate::json_value::JsonValue` | An SDK newtype over `serde_json::Value`, so `serde_json` types do not appear in public signatures. |
| nullable | `Option<T>` | A required nullable property is handled by a dedicated serde adapter. |
| `enum` | Rust `enum` with `serde` renames | Integer enums use `serde_repr` and variants named `Number1`, `NumberMinus1` and so on. Number and boolean enums serialize their declared value through a hand-written `serde` impl. |
| `oneOf` | `enum` with payloads | Deserialised by hand-written code. |
| `anyOf` | struct of `Option` slots | |

Recursive properties are wrapped in `Box<T>`. A cycle that runs through a `oneOf` or `anyOf` union is boxed the same way: a union is an enum that holds its variants by value, so a variant that holds the union back would otherwise have no size. A discriminated `allOf` base is such a union of its subtypes, so a subtype property that holds the base is boxed too. Model names that would shadow the prelude (`Result`, `Option`, `Vec`, `Box`, `Some`, `None`, `Ok`, `Err`) get a `Model` prefix. Property names that are Rust keywords become raw identifiers (`r#type`).

A `prefixItems` tuple (OpenAPI 3.1, issue #85) is a native Rust tuple, not a struct. A tuple schema becomes a type alias such as `pub type GeoPoint = (f64, f64, String);`, with one element per position in declared order at that position's normal type, and serde reads and writes it as a JSON array. A nullable element is `Option<T>`. A body whose array is shorter or longer than the declared length fails to decode as a malformed body (`SerializationException`), and encoding writes exactly the declared elements in order.

## Dependencies

Runtime dependencies, from the generated `Cargo.toml`:

| Crate | Version | Used for |
|---|---|---|
| `reqwest` | 0.13 | HTTP, with `json`, `multipart`, `stream`, `http2`, `charset` and `rustls`, which builds rustls on the aws-lc-rs provider and verifies certificates against the platform roots (0.13 renamed `rustls-tls-native-roots`) |
| `tokio` | 1 | Async runtime |
| `tokio-util` | 0.7, no default features | `CancellationToken`, the per-call and client-level cancellation (D202) |
| `serde`, `serde_repr`, `serde_json` | 1, 0.1, 1 | JSON. `serde_json` uses `unbounded_depth`, `preserve_order` and `raw_value` (the source text of a decimal number) |
| `chrono` | 0.4 | Dates and times |
| `rust_decimal` | 1 | `format: decimal`, with `std` and `serde` only |
| `uuid` | 1 | The `uuid` type |
| `base64` | 0.22 | `byte` fields |
| `flate2` | 1 | Gzip request bodies on every target (D963) and gzip and deflate responses, in pure Rust |
| `brotli`, `zstd` | 7, 0.13 | Decoding `br` and `zstd` responses |
| `sha2`, `regex`, `urlencoding`, `encoding_rs` | 0.10, 1, 2, 0.8 | Hashing, matching, parameter encoding and charsets |
| `opentelemetry` | 0.32, optional | Trace-context propagation and the `OpenTelemetryCallHook` adapter (API only, traces and metrics), behind the `opentelemetry` feature |
| `log` | 0.4.21, optional | The logger of `LoggingCallHook`, behind the feature `log`, with `kv` |

Test-only dependencies are `opentelemetry_sdk` and `testcontainers`. The default feature set is empty.

## Options

| Option | Default | What it does |
|---|---|---|
| `packageName` | `openapi_client` | Name of the generated crate. |
| `packageVersion` | `1.0.0` | Version written to the manifest. Defaults to `info.version` when that is a valid version |
| `modelsPerCrate` | split above 3000 models | Splits an SDK with more models than this into crates of at most this many. |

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

## Clock

The SDK reads the time from one clock and waits on it. The wall-clock time decides token expiry, the `exp` of an id_token, the OIDC discovery max-age and the date of a `Retry-After` header; the monotonic time measures call deadlines and the transport budget; and the clock's sleep is the wait of retry backoff, event-stream reconnects and device-flow polling. The default is the system clock, and nothing needs configuring. Pass your own clock to decide time yourself, for example in a test that moves the clock by hand so that nothing waits in real time. Retry jitter is a separate setting on the transport options, not part of the clock: `jitter` is true by default and takes up to 25% off each retry and reconnect wait, and false makes every wait exactly the computed delay.

In Rust a clock implements the `Clock` trait (`now`, `instant` and `sleep`) and is set with `TransportOptions::builder().clock(Arc::new(...))`; the default is `SystemClock`, and `jitter(false)` on the same builder turns jitter off. `CallOutcome` has a public `duration: TimeDelta` field, measured on the client's clock: the clock is read right after the hook's `start` returns (so the hook's own time is excluded) and again when the outcome is known, before `finish` runs. It covers building the request, retries, backoff and reading the body. The headers, authentication included, are final before `start` runs, so authentication is not part of it. The duration is zero when a hook refuses the call before it starts. `CallInfo` has a public `clock: Arc<dyn Clock>` field, the clock the client was built with. The per-request timeouts of `reqwest` stay on real time.

```rust
use std::sync::Arc;

let transport = TransportOptions::builder()
    .clock(Arc::new(my_clock))
    .jitter(false)
    .build()?;
```

## Credentials and environment variables

The authenticator the generator writes for each security scheme (for example `PetStoreBearerAuthenticator`) takes every credential as an `Option<&str>`. The order is fixed:

1. The value you pass wins, even an empty string (the underlying authenticator then rejects it with its own message).
2. Otherwise the environment variable, read once when the authenticator is built. An empty variable counts as unset.
3. A Bearer scheme's authenticator also has `with_token_provider(host, provider)`, which takes the token from a callback that runs for every request and reads no variable; an error the callback returns fails that request with that same error (D211). `Client::with_token_provider` does the same for the client.

A credential found in none of these places makes `new` return `ConfigurationException::InvalidArgument` naming the variable, so the failure comes when the authenticator is built and not on the first request.

The variable for a field is `{PREFIX}_{FIELD}` in upper snake case, for example `ACME_TOKEN`, `ACME_API_KEY`, `ACME_USERNAME`, `ACME_CLIENT_ID`. `{PREFIX}` is the `envVarPrefix` option, or else the API title without a trailing `SDK`. When two schemes have a field of the same name, each name also carries the scheme id so that no scheme reads another's secret. The generated README lists the exact variable of every scheme and field. `Client::with_token` keeps reading `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` as before.

A security scheme the API marks `deprecated: true` keeps its authenticator, and the authenticator's doc comment says so (no `#[deprecated]` attribute, D190). A scheme that declares `oauth2MetadataUrl` exposes it as the associated constant `METADATA_URL` on its authenticator (for example `MachineAuthClientCredentialsAuthenticator::METADATA_URL`), which the SDK never fetches.

The OAuth2 device authorization flow (D191) is `OAuth2DeviceAuthorizationAuthenticator`: `request_device_authorization().await` returns a `DeviceAuthorization` with the user code and verification URI to show, and `poll_for_token(&authorization).await` waits on the tokio timer between polls until the user approves; before that, a request fails with `OAuth2AuthorizationCodeException::DeviceTokenNotPolled`.

HTTP Digest (D192) is `DigestAuthenticator::new(host, username, password)`, which fails with `ConfigurationException::InvalidArgument` for a bad credential; the per-scheme authenticator reads `<PREFIX>_USERNAME` and `<PREFIX>_PASSWORD` like Basic. It sends nothing until the server's 401 challenge, which the SDK answers (through the hidden `challenge_authorization` and `accept_challenge` methods of `Authenticator`) before replaying the request once. SHA-256 comes from `sha2`, which the SDK already used; MD5 needs the `md-5` crate, which is added only when the spec has a digest scheme.

## Idiom notes

- **Sharing a client (D201).** The client is `Send` and `Sync`: wrap it in an `Arc` and share it across tasks of a multi-thread runtime (or clone the `Arc` into every `tokio::spawn`), and each call gets the response to its own request. Per-call state lives in the call's future and `reqwest` pools the connections.
- Every operation takes an optional trailing `options` argument (`Option<&...Options>`), even one with no parameters and no security. Besides the operation's own parameters the Options struct carries `timeout(Duration)`, `max_retries(u32)` (`0` turns retrying off), `header(name, value)`, `raw_query(&str)`, `raw_body(Vec<(String, JsonValue)>)`, `omit_headers(&[&str])`, `request_url(&str)` and `should_retry(closure)` (D1101) for that one call. `raw_query` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused with `ConfigurationException::InvalidRawQuery` before the request is sent (D208). `raw_body` is an ordered list of name and `JsonValue` pairs (the crate's public API names no `serde_json` type, and a `HashMap` would lose the order): it is merged into the top level of a JSON object body after the documented properties, a name equal to a documented property replaces its value where it stands, and on an operation with no body it is the whole body with `Content-Type: application/json`. A form, multipart, binary, array or scalar body is refused with `ConfigurationException::InvalidRawBody` (`rawBody can only be added to a JSON object body`) before anything is sent (D405). An Options struct for an operation with no parameters and no security has no `auth` field. The per-call timeout, like the transport one (default 60 seconds), is one end-to-end deadline that covers connecting, every redirect hop and the whole body read of a buffered call (D137).
- **Retry decision.** `should_retry(|retry, by_default| ...)` on the per-call options decides for one call whether a failed attempt is sent again (D1101), and an operation whose document sets `x-fern-retries: {disabled: true}` is sent once (D1102). The closure is `Fn(&RetryInfo<'_>, bool) -> bool + Send + Sync + 'static`, kept in a `ShouldRetry`; it runs in the task of the call and returns no error, and a panic in it unwinds to the caller.
- **Default query parameters (D1100).** `client.with_default_query_params(params)`, or `Configuration::builder().default_query_params(params)`, adds query parameters to every request except the OAuth2 token and OpenID Connect discovery requests, in the order of the `Vec<(String, JsonValue)>`; one the call sends itself under the same name wins.
- `Client::request(method, path, query, headers, body, options)` sends a request to an endpoint the document does not describe through the pipeline of a documented call (the client's authenticator, default headers, call hook with the operation id `request` and the path as the URL template, retries, redirects, timeout, header checks, cancellation) and returns `Result<ApiResult<JsonValue>, Error>`: `data` is the decoded JSON when the response content type is JSON and the body is not empty, and `None` otherwise, and a status that is not a success raises the typed error of the status. `query` is `Option<&[(String, JsonValue)]>` (a string, number or boolean, or a list of those that repeats the key; `null` is left out; the order is the order sent), `headers` is `Option<&HashMap<String, String>>` and wins over the default headers, `body` is `Option<&JsonValue>` (sent as JSON with `Content-Type: application/json` unless `headers` names its own; `None` or `null` sends no body) and `options` is `Option<RequestOptions>`, whose `timeout(Duration)`, `max_retries(u32)`, `cancellation_token(CancellationToken)`, `credential_origins([...])`, `omit_headers(&[&str])` and `should_retry(closure)` are the per-call settings. An absolute URL is sent as written. It carries the client's credential only when its scheme, host and port are those of the base URL or of an origin given with `credential_origins(["https://files.example.com"])`; to any other origin the request goes out without it (D950). An unknown method is refused with `ConfigurationException::InvalidRequestMethod` (`Unsupported HTTP method '<method>'`) and a path that neither starts with `/` nor is an absolute http or https URL with `ConfigurationException::InvalidRequestPath` (`The path must start with '/' or be an absolute URL`), before anything is sent (D405). A client built with `with_credentials` has no single authenticator, so its `request` goes out unauthenticated.
- An operation whose success response declares headers also gets a `<Operation>ResponseHeaders` struct in `src/api/options/` beside its Options struct, with one `Option` getter per declared header and `from_headers(result.headers())`, which reads each header by name without case in its declared type and returns a `SerializationException` for a value that does not parse (D168). A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` struct (`GetMemo404ResponseHeaders`, `GetMemoServerResponseHeaders` for the petstore's `getMemo`), read the same way from the error's response headers (D295). An operation whose success response declares several media types with different schemas also gets one extra method per non-primary type, named by the operation and the type's suffix (`get_pet_photo_jpeg` and `get_pet_photo_png` for `getPetPhoto`), which sends only that type in Accept (D294).

- **Response decoders.** `TransportOptions::builder().content_decoder(name, decoder)` registers a decoder (`ContentDecoder`, the encoded body bytes in, the decoded bytes out) for a `Content-Encoding` name. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding goes through the decoder, which replaces a built-in codec of the same name; a streamed call advertises only the built-in codecs. A name that is not an HTTP token, or is `identity`, is refused (D205).
- **Media ranges (D216).** An operation may declare its request or response body under a media range such as `image/*` or `*/*`. A range is never sent as the Content-Type: the `request_content_type` argument takes a concrete type inside the range (`image/webp` for `image/*`), `application/octet-stream` is sent when you choose none and the first declared type is a range, and a type outside the declared types and ranges, or a range itself, is refused before the request with `Unsupported request content-type '<type>' for <operation>; declared types are [...]`. The Accept header is the declared list, and a binary body goes out and comes back as raw bytes.
- **Several request media types (D261).** An operation whose request body declares several media types has one method per type. The plain method (`set_pet_avatar`) takes the exact `application/json` type, else the first `+json` type, else the first declared type; every other type has a named variant (`set_pet_avatar_jpeg` for `image/jpeg`, `set_pet_avatar_png` for `image/png`) typed by its own schema. A success response is typed by the primary type, and when the declared types share one schema one method decodes whatever Content-Type comes back. Such an operation takes no per-call request content-type option.
- **Saved tokens and revocation (D951 to D953).** `set_token_params(HashMap<String, String>)`, `set_token_listener(Option<TokenListener>)`, `restore_token(OAuth2Token).await` and `revoke_token(revocation_url).await` are on every OAuth2 authenticator that asks for tokens and on the OpenID Connect one. They take `&self`; an `Arc` of an authenticator is an `Authenticator` too, so give the client `Box::new(auth.clone())` and keep `auth`. A `TokenListener` is an `Arc<dyn Fn(OAuth2Token) -> Pin<Box<dyn Future<Output = Result<(), Box<dyn Error + Send + Sync>>> + Send>> + Send + Sync>`, so write it as `Arc::new(|token| Box::pin(async move { ... }))`; the call that obtained the token awaits it and returns its error. Dropping that call drops the future too, so a store that must not be interrupted runs its work in a task of its own. `expires_at` is `None` when the server gave no lifetime.
- **OAuth scopes in the docs (D262).** The doc comment of each operation and the Operations table in the README list the OAuth scopes its security requirement declares. An OAuth2 client-credentials or password authenticator requests and caches its token per scope set, so a call to such an operation is sent with a token for those scopes (D279).
- **Idempotency key.** `TransportOptions::builder().idempotency_header(name)` (`None`, off, by default) adds one random UUID under that header to every call whose method is not GET, HEAD, OPTIONS or TRACE and that carries no header of that name. The key is made once per call, before the call hook starts, and every retry, redirect hop (another origin included) and replay after a 401 sends the same value. A name that is not a valid header name is reported by `build` as `ConfigurationException::InvalidIdempotencyHeader`. An `ApiClient` of your own names the header through the trait method `idempotency_header`, which returns `None` unless you write it (D450).
- **SDK version (D409).** The `VERSION` constant of the crate is the version of the SDK, the one the default `User-Agent` and the telemetry scope carry.
- **Request controls (D960 to D966).** `BodySource::with_filename` and `with_content_type` name a multipart file part. The per-call options `omit_headers(&[...])` and `request_url(url)` leave a default header out of one call and run an operation against a URL the server returned (`ConfigurationException::InvalidRequestUrl` for anything but an absolute http or https URL); the `RequestOptions` of `Client::request` have `omit_headers` too. `TransportOptions::builder().attempt_header(name)` numbers every send and `compress_requests(true)` gzips the serialized bodies with `flate2`, in the browser as well; both are off by default. Every operation has `<operation>_as_request`, which returns a `BuiltRequest` and sends nothing, and an operation with a decoded body has `<operation>_with_streaming_response`, which returns a `ByteStream`. The body of a `BuiltRequest` is an `api_client::RequestBody`: `Bytes` for a serialized body, `Source` for a binary or multipart one, which is framed already. An `ApiClient` of your own keeps compiling: it reads the omitted names from `RequestOptions::omit_default_headers`, and its calls are neither numbered nor compressed unless you write the trait methods `attempt_header` and `compresses_requests`.
- `TransportOptionsBuilder::max_response_bytes(Option<u64>)` is off by default: a buffered response whose body, raw or decompressed, passes it fails with `ResponseTooLargeException` (`Error::ResponseTooLarge`, an `ApiException` with the real status, never retried); `Some(0)` fails `build()` with `ConfigurationException::InvalidMaxResponseBytes` (D138).
- Operations return `Result<_, <crate>::Error>` (D136): a `#[non_exhaustive]` enum with one variant per error kind, such as `Error::NotFound`, `Error::Network` and `Error::Configuration` for a caller mistake, one variant per declared error schema, and `Error::Other` for anything else. It implements `std::error::Error`, so `?` works, and `api_error()` returns the `ApiException` of any HTTP failure. The items of a byte, JSON Lines or event stream still fail with a boxed error; `Error::from` sorts one into its variant.
- Streaming. An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream` from the one operation method (there is no second method), and `..._with_http_info` returns `ApiResult<ByteStream>` with an empty `raw_body()`. When another success status of the operation answers with JSON, the method returns the union of the success bodies instead, read in full, and its binary member holds the bytes (D1067). `ByteStream` is a `futures_core::Stream` of `Result<Bytes, Box<dyn Error + Send + Sync>>` with `status_code()`, the lower-cased `headers()`, an idempotent `close()` that aborts the connection instead of draining it (dropping it does the same), `is_closed()`, `bytes_delivered()` and `read_all(&mut self)` that reads the rest and leaves the stream closed; its `Debug` and `Display` show only the status and the bytes delivered. The transport gets `ApiClient::send_streaming(method, url, headers, body, &RequestOptions)`, which returns an `ApiStreamResponse` (status, headers, an unread body); its default implementation returns an `std::io::ErrorKind::Unsupported` error that names the transport, so an injected `ApiClient` keeps working for buffered calls. `TransportOptions::idle_timeout` (default `Some(60000)` ms, `Some(0)` or `None` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`; the call `timeout` stops at the headers. A reset or a body shorter than its `Content-Length` raises `StreamException`, a `NetworkException` with status 0. `Client::close()` cancels the open streams, whose next read raises `ConfigurationException::InvalidState`. A body the server compressed (gzip, deflate, br, zstd) is decoded as it arrives, incrementally, so the first items are available before the body ends; a body that does not decode ends the stream with an `ApiException` that carries the real status and the decoder error. `bytes_delivered()` counts decoded bytes, and the two headers that described the compressed body are dropped.
- Streaming. An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns `ByteStream` from the one operation method (there is no second method), and `..._with_http_info` returns `ApiResult<ByteStream>` with an empty `raw_body()`. `ByteStream` is a `futures_core::Stream` of `Result<Bytes, Box<dyn Error + Send + Sync>>` with `status_code()`, the lower-cased `headers()`, an idempotent `close()` that aborts the connection instead of draining it (dropping it does the same) and `read_all(&mut self)` that reads the rest and leaves the stream closed; its `Debug` and `Display` show only the status and the bytes delivered. The transport gets `ApiClient::send_streaming(method, url, headers, body, &RequestOptions)`, which returns an `ApiStreamResponse` (status, headers, an unread body); its default implementation returns an `std::io::ErrorKind::Unsupported` error that names the transport, so an injected `ApiClient` keeps working for buffered calls. `TransportOptions::idle_timeout` (default `Some(60000)` ms, `Some(0)` or `None` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`; the call `timeout` stops at the headers. A reset or a body shorter than its `Content-Length` raises `StreamException`, a `NetworkException` with status 0. `Client::close()` cancels the open streams, whose next read raises `ConfigurationException::InvalidState`. A body the server compressed (gzip, deflate, br, zstd) is decoded as it arrives, incrementally, so the first items are available before the body ends; a body that does not decode ends the stream with an `ApiException` that carries the real status and the decoder error. `bytes_delivered()` counts decoded bytes, and the two headers that described the compressed body are dropped.
- Uploads. An operation whose request body is raw binary takes a `BodySource` (`pub`, in the crate root) in every signature (the operation, `..._with_http_info`, the `...Trait` and the client): `BodySource::from_bytes(impl Into<Bytes>)` (`Vec<u8>` and `Bytes` convert with `.into()`), `BodySource::from_path(impl Into<PathBuf>)` and `BodySource::from_factory(|| stream)` are replayable, `BodySource::once(stream)` is single use, and `.with_length(n)` declares the length of a factory or single-use body. A stream is a `futures_core::Stream` of `std::io::Result<Bytes>`; it is the caller's to build, and it is moved into the SDK, so there is no handle left to close: the SDK reads it and drops it when the call ends, and anything the stream wraps that the caller still holds (a shared handle) is left open. The body is sent as it is read, never buffered: a known length sends `Content-Length`, an unknown one is chunked. A replayable body is opened again for a retry after a 5xx, a 429 or a network error and for a 307 or 308; a single-use body is never retried (the original error is returned unchanged), a redirect that would need it again raises `ApiException` with `Refusing to replay a streamed request body`, and a 401 token refresh and an SSE reconnect follow the same rule. `Debug` shows the kind and the length, never the content or a path. A custom `ApiClient` receives `RequestBody::Source(BodySource)` and reads it with `open().await`. A file that cannot be opened fails the call with `ConfigurationException::InvalidArgument`. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.
- Pagination. A GET list that the shared detector finds paged (one of the styles in the next bullet; D123, D124) has `<operation>_pages(...args, options)` beside its plain method, in the struct and in the `...Trait`. It is a plain method, not an `async fn`, and returns `Paginator<T, C, B>` (`T` the item type, `C` the cursor type, `()` for a `Link` or next URL list, `B` the page body type), whose `items()` is a `Stream` of `Result<T, Box<dyn Error + Send + Sync>>` and whose `pages()` is a `Stream` of `Result<Page<T, C, B>, ...>`; each call builds a fresh stream, so a second loop starts again, and dropping a stream stops the requests. `Page<T, C, B>` has `items()`, `into_items()`, `next_cursor()` (`None` on the last page, always `None` for `Link` and next URL lists) and `result()` (the `ApiResult<B>` of the page). The cursor is an optional query parameter, so it lives in the `<Operation>Options` struct (which is `Clone`): each page is an ordinary `_with_http_info` call with a clone of the options that carries the cursor, so the caller's options are never changed. A failed page is the last item of the stream, after the items of the earlier pages. A cursor equal to the one just sent, or a `Link` that points back at the page just read or leaves the origin of the client, delivers the page it came with and then yields `PaginationException` (a direct child of the SDK root error, not an `ApiException`). A `Link` page is requested through the private `<operation>_invoke`, which takes the absolute URL as `page_url`, replaces the path with it and clears the query; `BaseApi` joins an authentication query parameter to a URL that already has a query with `&`. The group structs are `Clone` (they hold `Arc`s) so the paginator owns its own copy and outlives the call. `ItemsOf` and `CursorOf` (hidden) read the items and the next cursor of a page whether the property is optional or not.
- Pagination styles. The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off. How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does. A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.
- JSON Lines, JSON text sequences and server-sent events. An operation whose success response is `application/x-ndjson`, `application/jsonl`, `application/jsonlines`, `application/json-seq` (and its `+json-seq` types), a `multipart/mixed` that declares an item schema (one item per part) or `text/event-stream` has no buffered method and no `..._with_http_info` variant. It has `<operation>_stream(...args, options, stream_options: Option<&StreamOptions>)` returning `JsonLinesStream<T>` (a `Stream` of `Result<T, Box<dyn Error + Send + Sync>>`) or `SseStream<T>` (a `Stream` of `Result<ServerSentEvent<T>, ...>`), both with `status_code()`, `headers()`, an idempotent `close()` and a redacted `Debug` and `Display`. `ServerSentEvent<T>` has the public fields `id`, `event` (`message` by default), `data`, `retry` and `raw`. `StreamOptions` is a consuming builder (`idle_timeout`, `max_reconnects`, `reconnect_delay`, `last_event_id`, `max_event_bytes`). The parser follows the WHATWG grammar (`event_stream.rs`, crate-private), a decode failure is a `SerializationException` naming the 1-based line (JSON Lines), and the generator option `sseTerminator` ends a feed on a named data value. An event stream reconnects after a clean end, a network error or an idle timeout with fresh headers and `Last-Event-ID`, up to `max_reconnects` times in a row (5; 0 for a request with a body; `-1` unlimited), waiting the server's `retry` value, else `Retry-After` on 429, 502, 503 and 504, else `reconnect_delay` doubling to 30 seconds with jitter; an event named `error` raises `ApiException`, and a 204, a 4xx, a response that is not `text/event-stream`, a cancellation or `client.close()` never reconnects.
- Dropping the future of a call cancels it. A `CancellationToken` (tokio-util's, re-exported by the crate) cancels a call through `RequestOptions::cancellation_token` or every call of a client through `TransportOptionsBuilder::cancellation_token`; the two are merged, so either one cancels the call in flight, and a call whose token is already cancelled sends nothing. The call fails with `CancelledException` (`The call was cancelled`), never `NetworkTimeoutException` (D202). It covers a streamed body for its whole life: cancelling it while the body is open aborts the connection, and the next read raises the same error. The `timeout` setting bounds a call.
- `auth_headers()` is infallible, and `try_auth_headers()` is the variant that returns a `Result`.
- Rust has no overloads or default arguments, so variants carry their own names, such as `*_with_content_type`, `get_access_token_with_refresh_url` and `send_request_with_options`.
- `Configuration` and the builders implement `Default`.
- `ApiResult::into_data(self)` moves the payload out of the result.
- `CallHook` is one small hook around every operation call: `start(&CallInfo, &mut HashMap<String, String>)` runs once per call after the headers are final and may edit them, and returns an `Option<Box<dyn CallObserver>>` whose `finish(self: Box<Self>, &CallOutcome)` runs exactly once on every way the call can end. Set it with `ConfigurationBuilder::call_hook(Arc<dyn CallHook>)` or `Client::with_call_hook(hook)` (Rust has no client builder, so the client takes it as a consuming method); `call_hook::chain(vec![a, b])` combines hooks. `CallInfo` carries `operation_id` (as written in the spec), `method`, `url_template`, `url` (no query string or fragment), `server_address` and `clock`, the clock the client was built with; `CallOutcome` carries `status_code` (`0` when no response arrived), the lower-cased `headers` (`None` when none arrived), the `error` the caller receives, borrowed, and `duration`, measured on the client's clock from right after `start` returns to the moment the outcome is known, before `finish` runs (D232). There are no exceptions to throw, so a panic in `start` unwinds to the caller with nothing sent, and a panic in `finish` is swallowed. Cancellation is dropping the future, so a dropped call finishes with `CallCancelled`.
- **Retry notification.** `CallObserver::retry(&mut self, &RetryInfo)` does nothing unless an observer writes it. It is told of each retry before its wait: `attempt` (1 for the first send), `delay` (a `TimeDelta`, as `CallOutcome::duration`), `status_code` (`0` when no response arrived) and `error` (`None` when a status caused the retry). The observers of a chain are told in the order of the hooks, and a panic in it is swallowed (D451).
- **Operation metadata (D1140).** `CallInfo` also carries `tags`, `summary`, `deprecated`, `security` (a slice of alternatives, each a slice of `SecurityRequirement { scheme, scopes }`) and `extensions` (name and JSON text pairs, in document order), all `&'static`. The doc comment of every operation method shows the tags, the deprecation, the security and the extensions. Rust cannot carry an annotation on a method, so there is none. A hook refuses a call by panicking in `start`, because `start` returns no error: nothing is sent and the panic reaches the caller. In a build with `panic = "abort"` it ends the process.
- When a body fails to decode inside a nested value, the text of the `SerializationException` ends with the path of the property, such as `(at items[2].price)` (D452). The SDK tracks the path itself, so it adds no crate for it; a model you decode with `serde_json` directly gives no path.
- Constraint validation: `ConfigurationBuilder::validate_constraints(true)` checks every request body against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of the models it holds, before it is serialized and before anything is sent (D189). It is off by default. The first violation is `Err` holding `ConfigurationException::InvalidRequestBody`, whose message is `Invalid request body: <path> <rule>`. Lengths count `char`s, a pattern runs in the `regex` crate and is skipped when that crate cannot compile it (a look-ahead, for example), and responses are never checked.
- `OpenTelemetryCallHook::new()` (global providers) or `with_providers(&tracer_provider, &meter_provider)`, behind the `opentelemetry` feature (add `.with_propagator(propagator)` to write the trace headers with your own propagator instead of the global one), is a `CallHook` that records one span (named with the operation id, kind client), the counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`) per call. The histogram records the `duration` of each call's `CallOutcome`, on the client's clock. It needs only the OpenTelemetry API; the application installs the SDK. It writes `traceparent` itself in the W3C format.
- Lint exclusions live in one place, the `[lints]` tables of `Cargo.toml`. Generated source files carry no `allow` attributes, and `cargo clippy -- -D warnings` is the gate.
- Testing your code: `<Group>ApiTrait` in the group file and `ClientTrait` in `client.rs`, re-exported from the crate root. The trait methods are `fn ... -> impl Future<Output = ...>` and not `async fn`, which keeps the `async_fn_in_trait` lint quiet; they are not required to be `Send`, because the per-operation server traits have no `Send + Sync` bound and requiring it would be a breaking change. No `async-trait`, no `dyn`. `ClientTrait` has one associated type per group so `Client` keeps its concrete group structs. The Rust gate compiles only on CI.
- With `generateExamples` on, the crate ships `examples/quickstart.rs`, a `#[tokio::main]` program that reads `{PREFIX}_BASE_URL` and `{PREFIX}_TOKEN` with `std::env::var`, builds the client with `Client::with_token`, calls the example operation, closes the client and lets any error escape with `?`. Cargo finds it with no manifest entry; `make examples` runs `cargo build --examples`, `make examples-run` runs it with `cargo run --example quickstart`, and `cargo clippy --all-targets` lints it. The README Usage fence is the quickstart's statements.
- `REFERENCE.md` lists every operation with an example that passes what the operation requires (D970). A value no example can make up, such as a file or a string with a pattern, is an argument of the example's function, and a deprecated operation has its deprecation text instead of a call. The examples are compiled with the fences of the README. With `codeSamples` on, the same calls are also written to `code-samples.overlay.yaml`, an OpenAPI Overlay that adds them to the document as `x-codeSamples`.
- The reason, the replacement, the version and the removal date of a deprecated operation, read from `x-speakeasy-deprecation-message`, `x-speakeasy-deprecation-replacement` and `x-ms-deprecation`, are in the note of `#[deprecated]`, which the compiler prints (D971).
- An operation marked `alpha`, `beta` or `preview` by `x-fern-availability` says in its documentation that it is a pre-release (D972). The language has no marker for it that leaves a caller's build alone, so the documentation is all there is.
- **Three states in a PATCH body (D460).** With `threeStateOptional` on, an optional nullable property of a JSON `PATCH` body is an `Option<Option<T>>`: `None` is absent, `Some(None)` is null and `Some(Some(value))` is a value. An absent one is not written, a null one is written as `null`, and no optional property of such a body takes its schema default.

A multipart part whose Encoding Object lists several content types, or a range such as `image/*`, takes an optional `<part>_content_type` field in its Options struct (D297), which is checked against that list and sent as the part's Content-Type. A multipart part header with no fixed value takes an optional `<part>_<header>` field in its Options struct (D298), which is sent after the fixed headers when it is set.

Ordered multipart bodies (OpenAPI 3.2, D287). A multipart request body whose schema is an array, or that declares `itemSchema`, takes one ordered `Vec` argument typed by the item schema, with no wrapper type. Part `i` is sent with the Content-Type and headers of `prefixEncoding[i]`, and every later part with `itemEncoding`. A part has no `name` in its Content-Disposition. An encoding one level inside a part is supported: the part is sent as a multipart body of its own, a named body as its JSON form with each property under its declared encoding and a positional body as an ordered list, and a binary property of a named nested body is sent as base64 text in that JSON form.

## Credentials per security scheme

`Credentials` holds one optional credential for each distinct security scheme of the API, set with a `with_<scheme>` method named after the scheme. `Client::with_credentials(host, credentials, transport_options)` builds a client from it. Each operation uses the credential of one of the schemes its specification requires that is set, the first in the order the generated operation lists them, and goes out unauthenticated when none is. A single call cannot pick another scheme: the Options struct carries no authenticator.

## Closing the client

Supply your own `reqwest::Client` with `TransportOptionsBuilder::http_client(client)`, or with `Client::with_http_client`. It owns its proxy and TLS settings, so combining it with `proxy`, `ca_cert_path` or `verify_ssl(false)` fails with `ConfigurationException::InvalidArgument` when the options are built, or when the client is made if you pass it there (D421, D1000).

`close()` is graceful and can be called more than once. A request already in flight finishes. A request started afterwards fails with `ConfigurationException::InvalidState("ApiClient has been closed and can no longer send requests")`. Only the transport the SDK built is released; a `reqwest::Client` you supplied is never closed. Cancel one call by dropping its future.

## Cookie parameters

A cookie parameter value is sent exactly as given when every character is a legal RFC 6265 cookie-octet. Otherwise the call fails with `ConfigurationException::InvalidArgument` before anything is sent. The SDK does not percent-encode the value, so encode a raw value yourself first.

## Models

Constructors and `Default` never validate. A wrong value or an unknown enum string fails only when a response or a payload is decoded; an enum decodes through its own `Deserialize` impl, so the error names the enum and the value (`unknown value "xl" for enum Tier`).

A `oneOf` that declares a discriminator and lists a `mapping` picks the variant from the mapping value. Without a `mapping`, the SDK picks the first variant that the payload decodes into.

Every `oneOf` and `anyOf` union has `match_with(on_a, on_b, ...)`, which takes one closure per variant, borrows the value and returns the result of the one that holds, so a variant that is forgotten does not compile (D1103). An `anyOf` is a struct of `Option` slots and can be built with none of them set, so its `match_with` returns a `Result`, and such a value gives `ConfigurationException::InvalidState` with the text `The <Union> union holds no declared variant`. The base of an `allOf` family is not a union and has none.

## Recipes

These are answers to questions that come up often, each built from what the generated SDK already has. None of them adds API.

### Hooks around every call

The call hook added by [#158](https://github.com/mridang/kaminoid/issues/158) is the one place to edit the request headers before the send and to observe the status or the error afterwards, for every operation and for the client as a whole. It is optional and does nothing when it is not set. It runs once per operation call however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport. `start` receives the call information (`operationId` as written in the spec, `method`, `urlTemplate`, `url` without its query string, `serverAddress`) and the final headers, which it can read and replace, and it returns the observer to call when the call ends or nothing. The observer's `finish` receives the status code (0 when no response arrived), the lower-cased response headers (none when no response arrived) and the error the caller receives (none on success). An error thrown by `start` reaches the caller and nothing is sent; an error thrown by `finish` is swallowed; the hook never changes the result or the error. `CallHook` is the name to look for in this SDK.

```rust,ignore
struct Tenant;

impl CallHook for Tenant {
    fn start(&self, _info: &CallInfo, headers: &mut HashMap<String, String>) -> Option<Box<dyn CallObserver>> {
        headers.insert("X-Tenant".to_string(), "a".to_string());
        None
    }
}

let client = Client::with_token(Some("https://api.example.com"), Some("token"), None)?
    .with_call_hook(Arc::new(Tenant));
```

To see every send of a call rather than the call as a whole (for example each retry), wrap the transport you hand to the SDK instead: see "Custom HTTP client" in the generated README. A transport you supply is never closed by the SDK, and the hook above still fires with it.

### Logging every call

The SDK logs nothing unless you add the logging hook: `client.with_call_hook(Arc::new(LoggingCallHook::new()))`. It needs the `log` feature and writes to the global logger of the `log` crate, or to one of your own with `LoggingCallHook::with_logger(logger)`; the fields are key and value pairs.

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts`, `http.request.body.size` (bytes before compression), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warn record before its wait, with `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). At trace level it also writes the names of the headers, never their values. No record holds a header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `call_hook::chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect the `log` crate to OpenTelemetry in your application. The decision is D1123 in [decisions](../decisions.md).

### Serving another region or tenant

A client is cheap, and its host, credentials, retry settings and connections belong to it. To call another region or another tenant, build another client; there is no per-call server URL or per-call HTTP client, and the per-call options are `timeout`, `headers`, `omit_headers`, `max_retries`, `raw_body`, `raw_query`, `request_url` and `should_retry` (D208, D405, D961, D966, D1101). `request_url` runs one call against a URL that a server returned; it is not a way to reach another region, because the credential stays at the origin of the base URL.

```rust,ignore
let eu = Client::with_token(Some("https://eu.api.example.com"), Some("eu-token"), None)?;
let us = Client::with_token(Some("https://us.api.example.com"), Some("us-token"), None)?;
```

### Renaming types, fields and parameters

The names come from the specification, so the seam is the normaliser: the `RUN_SCRIPT` rule runs your own JavaScript over the document before generation (see [how it works](../how-it-works.md#normalising-the-specification)). A schema renamed to `Animal` is generated as `src/models/animal.rs`, and this language's own casing, escaping of reserved words and file naming are applied to the new name like to any other. The SDK has no configuration map of names and never reads a vendor extension for a name. The name of a property or a parameter is also its name on the wire, so renaming one in the script renames it in the requests and responses as well: there is no rename that changes only the SDK name.

### Status, headers and the raw body

Every operation has a `..._with_http_info` variant that returns the status code, the lower-cased response headers, the raw body and the decoded data. Every failure that carries an HTTP response is an `ApiException` that holds the status code, the response headers and the response body. A live response object is not exposed, because that would need streaming (see [decisions](../decisions.md)); to see or change what goes over the wire, use the call hook above or the transport you supply.

```rust,ignore
let result = client.pet.add_pet_with_http_info(pet.clone(), None).await?;
let status = result.status_code();
let etag = result.headers().get("etag");
let raw = result.raw_body();

if let Err(err) = client.pet.add_pet(pet, None).await {
    if let Some(api) = err.api_error() {
        println!("{} {:?} {:?}", api.status_code(), api.response_headers(), api.response_body());
    }
}
```

### Generating only some operations

Choose the operations with the normaliser rather than a generator option: the `FILTER` rule keeps only the operations whose `operationId`, `tag`, `method` or `path` match, and the others are dropped before any code is written (D230).

```sh
--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"
```

## Testing

The generated test suite round-trips every model in the specification (D220). Each model is filled with random values that its schema allows: enum members, the formats (`date`, `date-time`, `time`, `duration`, `uuid`, `uri`, `email`, `hostname`, `ipv4`, `ipv6`, `byte` and `decimal`), length and range bounds, a variant of each `oneOf` and `anyOf` with its discriminator value, null where the schema allows it, and additional properties. The value is encoded to JSON, decoded, encoded again and decoded again, and the two decodes must be equal by the model's own equality. The seed is fixed, so a failure is reproducible, and each model is checked with five values. The values come from fake (`fake` 4 with `rand` 0.9 for the seeded generator), a test-only dependency. A model whose required property is a file (`format: binary`) is a multipart body, not JSON, and is not round-tripped; the values follow the document as the generator normalises it, so a tuple (`prefixItems`) is left empty and `contains` is not applied.

**Browser target.** `src/platform_native.rs` and `src/platform_wasm.rs` hold everything that differs between a native build and `wasm32-unknown-unknown`, and `lib.rs` compiles one of them. The web build runs reqwest on the browser's `fetch`, and behaves as the Dart web client and the Node fetch client do (D299):

| Setting | Native | `wasm32-unknown-unknown` |
|---|---|---|
| `proxy`, `ca_cert_path`, `verify_ssl(false)` | honoured | `TransportOptionsBuilder::build` returns `ConfigurationException::InvalidArgument`, so nothing is silently ignored |
| `follow_redirects`, `max_redirects` | the SDK follows redirects itself | accepted; the browser follows redirects, so the SDK never sees a 3xx and the cap does not apply |
| `BodySource::of_file` and a file part | streamed from disk | the constructor exists and opening it fails with an `io::Error` of kind `Unsupported` |
| request bodies from a stream | sent as they are read | collected into memory first, because `fetch` cannot stream a request body |
| `Accept-Encoding` and decompression | `gzip`, `deflate`, `br` and `zstd` are advertised and decoded by the SDK | none is advertised and the SDK decodes nothing itself; `fetch` decodes the body; a decoder registered for another encoding still runs |
| `Send` futures and streams | native | the same bounds, kept by wrapping reqwest's single-threaded futures in `send_wrapper::SendWrapper` |

The native-only dependencies (`brotli`, `zstd`, Tokio's multi-threaded runtime and `fs`, and rustls) are in a `cfg(not(target_arch = "wasm32"))` dependency table; `uuid/js` and `send_wrapper` are in the `wasm32` one. No public type or signature differs between the two builds.

`RustWasmSpec` runs `cargo check --lib --target wasm32-unknown-unknown`. The Rust toolchain image is large, so the spec is opt-in: run it with `-Dwasm.rust=true`.

## Known limits

- Model names: a schema key is named by the shared rule in all twelve SDKs: the whole key in PascalCase, accents removed, `Model` and a hash when no letter or digit is left, and at most 128 characters (D296, [comparison](../comparisons/model-names.md)).
- A model file that would be named `mod.rs` or `base64_serde.rs` (a schema `Base64Serde`) takes a trailing underscore (`base64_serde_.rs`), because the generator writes those files itself. The type name is unchanged.
- `typeMappings` and `importMappings` are not supported (D221): a type you put in place of a schema cannot be tested by the generated suite or kept the same in all twelve SDKs. The generator logs one warning when either option is set, and the generated SDK may not build or round-trip with it.
- The OpenID Connect authenticator checks the nonce, issuer, audience and expiry of the `id_token` but does not verify its signature, by decision D140. Signature verification can be added later without changing the public API, because the discovery document already names the provider's keys (`jwks_uri`).
- An operation whose security requirement names two schemes sends both credentials; an alternative is used only when the client holds every scheme in it.

- A `number` with no format, `float` or `double` is a binary float (`f32`, `f64`) and loses exactness; use `format: decimal` for money.
- A `format: decimal` value holds at most 28 significant digits (the limit of `rust_decimal`); a longer value fails to decode rather than being rounded. A decimal inside a `oneOf` or `anyOf` member is decoded from the JSON text and keeps every digit (#188); one in a response with a repeated key, or written back by an `anyOf`, passes through `serde_json::Value`, which holds a number as an `f64`, so only about 17 significant digits survive there. A `uniqueItems` set or a map of decimals uses `rust_decimal`'s own serde form, which writes a JSON string (D204). `rust_decimal` is pure Rust, so the SDK still builds for `wasm32`.
- A JSON, text or form request body and a JSON, text or form response body are read whole into memory. A raw binary request body, a multipart file part and a binary, a JSON Lines or JSON text sequence and a server-sent events response are streamed.
- Typed maps (`HashMap`) do not keep key order, while `JsonValue` does.
- An optional nullable property cannot tell an absent key from an explicit `null`. Both are `None`.
- `allOf` with a discriminator is not implemented yet.
- SOCKS proxies are rejected when the client is built. Only `http://` and `https://` proxies are accepted.
- A number such as `1e400` that overflows is rejected, where several other SDKs accept it as infinity.
- Schema constraints (`pattern`, `minLength`, `maximum` and so on) are not enforced by the client unless `validate_constraints` is on (D189, see Idiom notes).
- Callbacks and webhooks, XML bodies, Link Objects and mutual TLS are out of scope in every language.
- An optional and nullable property has no third state: an absent value and an explicit `null` are the same, by decision D112. The `threeStateOptional` option adds one for PATCH bodies (D460).
- The crate compiles for `wasm32-unknown-unknown` (D299, which supersedes D110) and is not run in a browser: no test does that, and `std::time::Instant` and `tokio::time::sleep`, which the retry and timeout code use, do not work on that target. `wasm32-wasip1` is not supported, because reqwest has no web client for it. See "Browser target" below for what the web transport does with each setting.
- Operations are asynchronous only, as `async fn` futures, by decision D111. There is no blocking variant of an operation, because each SDK follows the style of its own language. Call it from your language's async machinery.
- An `integer` with no format is 64 bits, the same as `int64`, by decision D113 ([#159](https://github.com/mridang/kaminoid/issues/159)). A value above 2^31, such as a large identifier, decodes exactly.
- A schema named like one of the SDK's own types, such as `ClientException`, `ConflictException` or the root error, is generated as the model `<Name>Model` (`ClientErrorModel`). The same holds for a schema named like the Options or Server class of an operation (`SubmitTicketOptions` beside the operation `submitTicket`, D275). The same name is used in all twelve SDKs (D253, #301). The wire name is unchanged.

## Comparison

progenitor, the Rust OpenAPI generator from Oxide Computer, reads OpenAPI 3.0 only and rejects several constructs of the fixture (`deepObject` and `pipeDelimited` queries, cookie parameters, multipart, several request media types). It generates no authenticators, no retries and no per-call timeout, and it lets the build choose between a positional and a builder call style. This SDK has one fixed shape in all twelve languages, so that choice is declined, as are its CLI generator and its Dropshot websocket upgrade. The feature-by-feature verdicts are in [the progenitor comparison](../comparisons/progenitor.md) and [the source review](../comparisons/progenitor-source-review.md) (issue [#134](https://github.com/mridang/kaminoid/issues/134)).

## Under review

These are ideas from a type review in November 2026. None of them is decided, and none changes the generated SDK today.

- `url::Url` for `uri`. It is already in the dependency tree through `reqwest`, but it normalises on parse, so values would not round trip byte for byte.
- `#[non_exhaustive]` on generated enums, so a new server value is not a breaking change for callers who match on them.
- Edition 2024, which 1.89 already supports.
- `jiff` in place of chrono is not recommended by the review for now.

Trace context: a request carries the span active in the context of the call, never one the SDK builds itself. `invoke_api` reads `Context::current()` once on its first poll and uses that value at every injection point, so a span attached on the caller's thread survives a move to another runtime thread; a caller may also use `FutureExt::with_context`.

- **Secrets (D288).** A `format: password` property is a `SecretString` (`Debug` and `Display` print `***`, `expose()` returns the value). Its serde impls read and write the plain string, so the wire bytes do not change. They are the codec of the models, so encoding a `SecretString` with `serde_json` outside the SDK writes the value in clear too (D406). `ApiKeyAuthenticator`, `BasicAuthenticator` and `BearerAuthenticator` take `impl Into<SecretString>` (a `&str`, a `String` or a `SecretString`) and hold a `SecretString`.
