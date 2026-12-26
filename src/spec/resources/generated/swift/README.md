# Swagger Petstore - OpenAPI 3.0 SDK

Auto-generated Swift SDK client for the Swagger Petstore - OpenAPI 3.0 API.

## API information

Pets, owners and orders for integration tests

- **Contact:** Petstore API support
- **Contact email:** support@example.com
- **Contact URL:** https://example.com/support
- **License:** Apache 2.0 (https://spdx.org/licenses/Apache-2.0.html)
- **Terms of service:** https://example.com/terms

## Requirements

- **Swift 6.0+** (toolchain available at <https://swift.org/download/>)
- **macOS 13+, iOS 16+, tvOS 16+ or watchOS 9+**, or a Linux distribution supported by the Swift toolchain.
- [`swift-format`](https://github.com/apple/swift-format) (bundled with the
  Swift 6.0 toolchain) — formatter and basic linter
- [`swiftlint`](https://github.com/realm/SwiftLint) — opinionated linter
  used in addition to `swift-format`
- The Swift 6 compiler is invoked with `-warnings-as-errors` (see the
  `analyse` target) to provide static-analysis coverage on every build

## Installation

Add the package to your `Package.swift`, using the Git URL it is published at:

```text
dependencies: [
    .package(url: "https://github.com/your-org/PetstoreClient", from: "1.0.0")
]
```

Then add `PetstoreClient` as a dependency of your target.

## Usage

Create a client from an authenticator and call the operations with `try await`
(every operation is an `async throws` function). `SKILLS.md` has the full
reference: every authentication scheme, transport options, error handling and
models.

```swift statements
import Foundation
import PetstoreClient

let environment = ProcessInfo.processInfo.environment
guard let host = environment["SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL"] else {
    throw ConfigurationException.invalidArgument("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL is not set")
}
guard let token = environment["SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"] else {
    throw ConfigurationException.invalidArgument("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN is not set")
}
let client = try Client.withToken(host: host, accessToken: token)
defer { client.close() }
let result = try await client.documents.searchDocuments()
print(result)
```

### Raw responses

Every operation has a `*WithHTTPInfo` variant that returns an `ApiResult`
holding the status code, the response headers, the raw body and the decoded
data; use it when you need to read a header. An operation whose success
response declares headers also has a `<Operation>ResponseHeaders` type;
`<Operation>ResponseHeaders.from(result.headers)` reads them in their declared
types, and a declared `Set-Cookie` field is the list of every line the response
carried.
A 4xx, 5xx or default response that declares headers has its own
<Operation><Status>ResponseHeaders type, where the status is the code (404),
Client for 4XX, Server for 5XX or Default, read the same way from the error's
response headers.

### Timeouts

`TransportOptionsBuilder().timeout(5000)` sets one end-to-end budget in milliseconds for the whole call: the connection, every redirect, every retry and the response body. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms, and `nil` waits indefinitely.

`TransportOptionsBuilder().maxResponseBytes(n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Automatic retries

`TransportOptionsBuilder.maxRetries(_:)` sets how many times a failed call is
retried (default 2; 0 disables retries). A call is retried after a network
error that happened before any response, and after a response with status 408,
409, 429 or 500 to 599 except 501. The wait starts at 0.5 s, doubles up to 8 s
and loses up to 25% to jitter; a `Retry-After` header (seconds or an HTTP date,
capped at 60 s) is used instead when the server sends one. A `Retry-After-Ms` header (milliseconds, at most 60 seconds) is read before it, and an `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. The request timeout
is the single end-to-end budget: retries never extend it, and a wait that does
not fit in what is left is skipped. Every retry is a fresh request that asks the
authenticator for its headers again. A single-use `BodySource` and the OAuth2 token request
are never retried, and a request that timed out is not retried.

`shouldRetry` in the per-call options decides for one call. It is given the failed attempt (a `RetryInfo`) and whether the SDK would send it again, and its answer replaces that decision: `false` stops, `true` retries a status or a dropped connection the SDK would not retry. It is asked only while a retry is still possible, so `maxRetries`, the timeout and a single-use body keep their limits, and it is not asked after a timeout or for a 401, which the credential renewal answers. An operation whose document turns retries off (`x-fern-retries` with `disabled: true`) is sent once, whatever the options say.

`TransportOptionsBuilder.clock(_:)` injects the clock the SDK reads time from and waits on: a value conforming to `SDKClock` (by default `.system`) that supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. `TransportOptionsBuilder.jitter(_:)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Idempotency key

Name an idempotency header in the transport options and the SDK adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call and every retry sends the same value. A key you send yourself, in the default or the per-call headers, is kept and repeated the same way. The option is `TransportOptionsBuilder().idempotencyHeader("Idempotency-Key")`, and it is off by default.

### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again unless a challenge callback gives new credentials, and a call that carries its own `Authorization` header is never sent again.

### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `setTokenListener` hands you after every grant and refresh, and give it to `restoreToken` before the first call. `setTokenParams` adds parameters such as `audience` to every token request. `revokeToken` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out.

### Step-up authentication

An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks the user to sign in again, with a stronger method or more recently (RFC 9470), and `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the description of the call and a client for the authorization server. When it returns an authenticator, the SDK sends the call once more with those credentials and keeps them for later calls. When it returns nothing, the caller gets the error of the API.

```swift file
import PetstoreClient

/// Your own sign-in: it sends the user to the authorization server and returns the new access token.
typealias SignIn = @Sendable (_ acrValues: String?, _ maxAge: Int?, _ scope: String?) async throws -> String

func createStepUpClient(host: String, token: String, signIn: @escaping SignIn) throws -> Client {
    let authenticator = try BearerAuthenticator(host: host, token: token)
    authenticator.setChallengeCallback { challenge, _, _ in
        let error = challenge.error
        // Any other challenge keeps its error.
        if error != "insufficient_user_authentication" && error != "insufficient_scope" {
            return nil
        }
        let newToken = try await signIn(challenge.acrValues, challenge.maxAge, challenge.scope)
        return try BearerAuthenticator(host: host, token: newToken)
    }
    return try Client.withAuthenticator(authenticator)
}
```

Calls that meet the same challenge at the same time wait for one run of the callback and share its answer, and the time it takes does not count against the timeout of the call. An error it raises reaches the caller. A call is sent again once at most, and never when its body can be sent only once or when it carries its own `Authorization` header. When the API later refuses the new credentials with 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not use the client it answers for.

### Client-initiated backchannel authentication (CIBA)

With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback is enough to build one. The callback below asks the authorization server to contact the user, then polls the token endpoint at the pace the server sets and returns the new token. Set it on the authenticator as in the section above. The client it is given posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test can replace the wait.

```swift file
import PetstoreClient

func backchannelSignIn(
    host: String, backchannelURL: String, tokenURL: String, clientID: String, clientSecret: String,
    loginHint: String
) -> ChallengeCallback {
    return { challenge, call, authServer in
        // Any other challenge keeps its error.
        if challenge.error != "insufficient_user_authentication" {
            return nil
        }

        // Ask the authorization server to contact the user.
        var request = [
            "client_id": clientID,
            "client_secret": clientSecret,
            "login_hint": loginHint,
            "scope": "openid",
            "binding_message": "Approve \(call.operationId)",
        ]
        request["acr_values"] = challenge.acrValues
        let started = try await authServer.postForm(url: backchannelURL, fields: request)

        // Poll the token endpoint until the user has answered.
        let poll = [
            "grant_type": "urn:openid:params:grant-type:ciba",
            "auth_req_id": started["auth_req_id"]?.value as? String ?? "",
            "client_id": clientID,
            "client_secret": clientSecret,
        ]
        var interval = started["interval"]?.value as? Int ?? 5
        while true {
            try await call.clock.sleep(for: .seconds(interval))
            do {
                let token = try await authServer.postForm(url: tokenURL, fields: poll)
                return try BearerAuthenticator(host: host, token: token["access_token"]?.value as? String ?? "")
            } catch let refusal as OAuth2ServerException {
                let code = refusal.code
                if code == "slow_down" {
                    // The server asks for five more seconds between two polls.
                    interval += 5
                } else if code == "expired_token" {
                    // The user did not answer in time, so the caller gets the error of the API.
                    return nil
                } else if code != "authorization_pending" {
                    // Any other refusal, such as access_denied, reaches the caller.
                    throw refusal
                }
            }
        }
    }
}
```

### Request id

The SDK sends no request id by default. `TransportOptionsBuilder().injectRequestID(true)` adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

### Cancellation

Cancel the Swift `_Concurrency.Task` that made the call and the in-flight `URLSession` task
is cancelled with it, the call throwing `CancellationError`. A
`CancellationToken` set with `TransportOptions.builder().cancellationToken(token)`
does the same for every call of the client: `token.cancel()` cancels the calls
in flight, an open streamed body included, and refuses the later ones before
anything is sent, with the same `CancellationError`. The standard library's
`CancellationError` carries no message, so the SDK cannot attach the text
"The call was cancelled" the other SDKs use. To bound how long a call can take, set the
request timeout on `TransportOptions`; a call that exceeds it fails with
`NetworkTimeoutException`. A call that is waiting for an OAuth2 token another call
is already fetching stops waiting at once; the fetch finishes for the others.

```swift file
import PetstoreClient

func searchDocumentsCancelled(client: Client) async {
    let task = _Concurrency.Task { _ = try await client.documents.searchDocuments() }
    task.cancel()
    _ = await task.result
}
```

### Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns a `ByteStream` instead of the whole body in memory, so a large download never has to fit in memory. The call returns as soon as the response headers arrive, and the body is read as you consume it. A `ByteStream` has the status code, the lower-cased headers and an idempotent `close()` that aborts the connection instead of draining it, so close it when you stop early (`defer`). `readAll()` reads the rest into memory and leaves the stream closed.

```swift file
import Foundation
import PetstoreClient

func saveDownload(client: Client, petId: Int64, documentId: Int64, to target: URL) async throws {
    let stream = try await client.pet.downloadPetDocument(petId: petId, documentId: documentId)
    defer { stream.close() }
    print(stream.statusCode)
    _ = FileManager.default.createFile(atPath: target.path, contents: nil)
    let handle = try FileHandle(forWritingTo: target)
    defer { try? handle.close() }
    for try await chunk in stream {
        try handle.write(contentsOf: chunk)
    }
}
```

The call `timeout` covers the wait for the response headers and stops there. `idleTimeout` (in `TransportOptions`, default 60 seconds, `0` or `nil` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. Retries, redirects, token refresh and the error contract apply up to the headers exactly as for a buffered call; a request is never retried after the first body byte, and a non-2xx status raises the usual typed error with its body read up to 64 KiB and never returns a stream. A connection reset, or a body that ends before its declared `Content-Length`, raises `StreamException`, a `NetworkException` with status 0. `client.close()` cancels the streams that are still open, and their next read raises the closed-client error. A custom transport that does not implement `sendStreaming` fails a stream call with `ConfigurationException.unsupported` naming it, and its buffered calls keep working.

An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of buffering the bytes, so a large upload never has to fit in memory. A `BodySource` is replayable, made with `BodySource.of(data)`, `BodySource.ofFile(url)` or `BodySource.fromFactory(factory)` (a factory that opens a fresh sequence each time), or single use, made with `BodySource.once(stream)`. The body is sent as it is read: a known length (bytes, a file, or a length you pass) goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is read again for a retry after a 5xx, a 429 or a network error and for a 307 or 308 redirect. A single-use body is never retried, so the original error is raised unchanged, and a 307 or 308 is refused with `Refusing to replay a streamed request body`; it is never buffered to make a replay possible. The SDK never closes a stream you pass to `once` and closes the streams it opens itself from a file or a factory. A 401 that refreshes the token follows the same rule, and an event stream request with a single-use body is never reconnected. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered method. It has a `<operation>Stream` method that takes the operation's parameters, its options object and a trailing `StreamOptions`, and returns a `JsonLinesStream<T>` of the schema type or an `SseStream<T>` of `ServerSentEvent<T>` (`id`, `event`, `data`, `retry` and the raw `data` text; `T` is the schema of the `data`, or a string). Iterate it, and close it when you stop early. A JSON Lines line or JSON sequence record that does not decode or is `null`, and a line or event longer than `maxEventBytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

```swift file
import PetstoreClient

func readJsonLinesFeed(client: Client) async throws {
    let feed = try await client.store.exportOrderLinesStream()
    defer { feed.close() }
    for try await item in feed {
        print(item)
    }
}
```

```swift file
import PetstoreClient

func readSseFeed(client: Client) async throws {
    let feed = try await client.store.followOrdersStream()
    defer { feed.close() }
    for try await event in feed {
        print(event.data)
    }
}
```

An event stream reconnects when the connection ends, fails or stays silent for the idle timeout: it asks again with fresh headers and `Last-Event-ID`, waits the server's `retry` value or `reconnectDelay` (1 second, doubling to 30 seconds with jitter), and raises the last failure after `maxReconnects` failures in a row without an event (5; 0 for a request with a body; `-1` is unlimited). It never reconnects after a 204, a status other than 408, 429 and 5xx, a response that is not `text/event-stream`, a cancellation or `client.close()`. An event named `error` raises `ApiException` with the response status and the data as its body, and a comment line such as a heartbeat counts as activity for the idle timeout. The generator option `sseTerminator` names a data value (such as `[DONE]`) that ends the stream and is not delivered. `StreamOptions` also takes `idleTimeout` and `lastEventId`.

### Pagination

An operation that returns a list one page at a time has a `<operation>Pages` method next to its plain method. It takes the same parameters in the same order and returns a `Paginator<T, C>`, where `T` is the item type and `C` is the type of the cursor parameter. The method sends no request: the first request goes out when you first read an item or a page, and each next request goes out only when you ask for more, so stopping early sends nothing further and leaves nothing to close. Read the items with `for try await item in paginator`, or the pages with `pages()`, an `AsyncSequence` of `Page<T, C>` whose values have `items`, `nextCursor` and `result`, the same `ApiResult` that the `WithHTTPInfo` variant returns, so the status and headers stay reachable. Reading again starts again from the starting position.

```swift file
import PetstoreClient

func readEverything(client: Client) async throws {
    let list = client.pet.listPetCatalogPages()
    for try await item in list {
        print(item)
    }
    for try await page in list.pages() {
        print("\(page.items.count) items, status \(page.result.statusCode)")
    }
}
```

The cursor you pass to the method is the starting position, and the next cursor of a page resumes the list: pass it as the starting cursor of a new call. The page size and every other parameter, option and header are repeated unchanged on each page request, and each page is an ordinary call with its own retries, timeout, redirects, authentication and redaction. An error on a later page is raised from the read that needed it, after the items of the earlier pages were delivered, and ends the iteration; the SDK never skips a page. A list ends when the next cursor is absent, `nil` or empty, and an empty page with a next cursor continues. A page that returns the cursor that was just sent raises `PaginationException`, a direct child of `OpenAPIException`, after its items were delivered, instead of looping. There is no total limit and no collect-all: use `break` or `prefix`.

How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list that is followed by a `Link` header (`rel="next"`, RFC 8288) takes the next URL from the header of each response. A next URL that leaves the scheme, host or port of the client is refused with `PaginationException` and nothing, no credentials either, is sent to it; such a method has no starting cursor, so it cannot resume.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

`TransportOptionsBuilder.session(_:)` sends every request through your own `URLSession`
you supply. The timeout, `User-Agent`, default headers and request id still
apply on top. You own the session: `close()` never invalidates it. A session
cannot be combined with the SDK's own `proxy`, `caCertPath` or `verifySsl(false)`,
because those are properties of the session itself; `build()` throws a
`ConfigurationException`. The SDK's redirect settings apply to a session you supply.

### Testing your code

Every API group has an interface (`AdoptionsApiProtocol`) and the client has one (`ClientProtocol`), so a test can replace the SDK with a hand-written fake: no mocking library, no network.

```swift file
import PetstoreClient

// Code under test takes the group interface, never the generated class.
func use<A: AdoptionsApiProtocol>(_ api: A) {}

// A fake conforms to the interface; the compiler lists the operations it still has to implement.
// use(MyFake())
```

A new operation in the API adds a requirement to the interface, so a fake that conforms to the whole interface stops compiling after you regenerate; keep the fake in one place, or wrap the generated type and forward the operations you do not fake, so only the operation you fake is written.

### Per-call options

Every operation takes an options struct (`<Operation>Options`) as its last
argument, and the argument can be left out. Next to the operation's own query,
header, form and cookie parameters it carries eight per-call settings: `timeout`
(milliseconds, greater than zero) replaces the transport timeout for that call,
`maxRetries` replaces the retry limit (`0` turns retries off), `shouldRetry` decides about each retry
(see Automatic retries) and `headers` adds
request headers, sent after the default and authentication headers and replacing
a header of the same name. `rawQuery` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent. `rawBody` adds fields to a JSON body, as described in the next section. `omitHeaders` and `requestUrl` are described under Request controls. Anything left `nil` keeps the transport's setting. An
operation with no parameters and no security requirement still has the struct,
with only these eight settings: `try await api.operation(options: OperationOptions(timeout: 2000))`.

### Undocumented fields and endpoints

Send a field the document does not declare with `rawBody` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `credentialOrigins` allows other origins for one call.

```swift file
import PetstoreClient

func searchDocumentsWithExtraField(client: Client) async throws {
    let options = SearchDocumentsOptions(rawBody: ["note": AnyCodable("sent although undocumented")])
    _ = try await client.documents.searchDocuments(options: options)
}
```

```swift file
import PetstoreClient

func undocumentedCall(client: Client) async throws {
    let query = ["verbose": AnyCodable(true)]
    let result = try await client.request(method: "GET", path: "/status", query: query)
    print(result.statusCode, result.data?.description ?? "no JSON body")
}
```

### Request controls

- **Leave out a default header.** `omitHeaders: ["X-Team"]` in the per-call options sends one call as if neither the configuration nor the transport options held a default header of that name, in any case. A header you set on the call itself, and the credential, are still sent.
- **Call a URL the server returned.** `requestUrl: url` in the per-call options runs an operation against an absolute `http` or `https` URL, such as a saved link or a delta link, and still returns its typed result. The URL takes the place of the base URL, the path and the documented query, so the path and query arguments of that call are not sent. The credential is sent only to the origin (scheme, host and port) of the base URL; your default headers are sent wherever the call goes. On a `...Pages` method the URL is the first page.
- **Build a request without sending it.** Every operation has an `...AsRequest` variant that returns a `BuiltRequest` with `method`, `url`, `headers` and `body`, for a batch or a sender of your own. It holds the credential, so do not log its headers. Nothing is sent, and the call hook is not called.
- **Read any response as a stream.** Every operation that returns a decoded body has a `...WithStreamingResponse` variant that returns a `ByteStream` as soon as the headers arrive, with the body unread and undecoded. Close it when you are done.
- **Name an uploaded file.** `BodySource.ofFile(URL(fileURLWithPath: "scan.pdf")).withFilename("invoice.pdf").withContentType("application/pdf")` sets the filename and the media type of a multipart file part. Without them the part is sent under the name of its field.
- **Number the attempts.** `TransportOptionsBuilder().attemptHeader("X-Attempt-Number")` sends the number of the attempt on every send, `1` for the first, so a server can tell a retry from a first attempt. It is off by default.
- **Compress request bodies.** `TransportOptionsBuilder().compressRequests(true)` sends JSON, form and text bodies gzipped. Streamed and multipart bodies are sent as they are, and a body that a server refuses with 415 is sent once more uncompressed. It is off by default.

### Hooks and telemetry

Every operation calls one small, optional hook around the call: it can edit the request headers before the request is sent and observe the status or the error afterwards, and it does nothing when no hook is set. Set it once on the client or on the `Configuration`, and combine several with `CallHooks.chain`, which starts them in the order given and finishes their observers in the reverse order.

```swift file
import Foundation
import PetstoreClient

struct SourceHook: CallHook {
    func start(info: CallInfo, headers: inout [String: String]) throws -> (any CallObserver)? {
        headers["X-Source"] = "nightly-job"
        return nil
    }
}

func hookedClient() throws -> Client {
    try Client.withToken(
        host: "https://api.example.com",
        accessToken: "your-token",
        callHook: SourceHook()
    )
}
```

`start` runs once per call, however many sends the call takes, right after the trace context is injected, so `headers` is the final header set: authentication and default headers included, and any of them can be replaced. A header you set is on every send of the call, retries and the replay after a 401 included; the fresh authentication headers of a replay still replace a header of the same name. `start` returns a `CallObserver`, or `nil` when it has nothing to observe, and `CallObserver.finish` is called exactly once when the call has ended, with a `CallOutcome`: the `statusCode` (0 when no response arrived), the lower-cased response `headers` (`nil` when no response arrived) and the `error`, the very error the caller receives, and the `duration`, the time from just after `start` returns to the moment the outcome is known, before `finish` runs, on the client's clock, so the time the hook itself takes is not counted. `CallInfo` carries the `operationId` as written in the spec, the upper-case `method`, the `urlTemplate`, the `url` without its query string, the `serverAddress` and the `clock`, the clock the client was built with. An error thrown by `start` reaches the caller unchanged, nothing is sent and `finish` is not called; an error thrown by `finish` is swallowed. The hook runs above the transport, so it also fires with a `URLSession` you supplied.

To record one span, one request count and one duration per call, give the SDK a hook built on the OpenTelemetry API. The SDK itself has no OpenTelemetry dependency and a Swift package cannot declare an optional one, so this is a recipe you copy into your project rather than a class the SDK ships. It names the span after the operation id with kind client, sets `http.request.method`, `url.template`, `server.address`, `http.response.status_code` (only when a response arrived) and `error.type` (the status code for a status of 400 or more, else `timeout`, `network_error`, `serialization_error`, `cancelled` or `_OTHER`), and writes the `traceparent` of the client span into the request itself. The metrics API of opentelemetry-swift has no way to name a unit, so the count and the duration go to the closures you pass as `onRequest` and `onDuration`; forward them to your metrics library. The function at the end of the recipe passes it as the `callHook`, with your tracer provider and propagator.

```swift file
import Foundation
import OpenTelemetryApi
import PetstoreClient

/// Records one span for every call, and hands its count and its duration to
/// the closures you give it.
public final class OpenTelemetryCallHook: CallHook, @unchecked Sendable {
    private let tracerProvider: (any TracerProvider)?
    private let propagator: (any TextMapPropagator)?
    private let activeSpan: (@Sendable () -> (any Span)?)?
    private let onRequest: (@Sendable ([String: AttributeValue]) -> Void)?
    private let onDuration: (@Sendable (Double, [String: AttributeValue]) -> Void)?

    /// - Parameters:
    ///   - tracerProvider: The provider the spans come from; the global provider when nil.
    ///   - propagator: Writes the trace context into the request; the global one when nil.
    ///   - activeSpan: The span the call's span is a child of; the active span when nil.
    ///   - onRequest: Called once per call with the attributes of its span.
    ///   - onDuration: Called once per call with its duration in seconds and the attributes of its span.
    public init(
        tracerProvider: (any TracerProvider)? = nil,
        propagator: (any TextMapPropagator)? = nil,
        activeSpan: (@Sendable () -> (any Span)?)? = nil,
        onRequest: (@Sendable ([String: AttributeValue]) -> Void)? = nil,
        onDuration: (@Sendable (Double, [String: AttributeValue]) -> Void)? = nil
    ) {
        self.tracerProvider = tracerProvider
        self.propagator = propagator
        self.activeSpan = activeSpan
        self.onRequest = onRequest
        self.onDuration = onDuration
    }

    public func start(info: CallInfo, headers: inout [String: String]) throws -> (any CallObserver)? {
        let provider = tracerProvider ?? OpenTelemetry.instance.tracerProvider
        if provider is DefaultTracerProvider {
            /* No provider is configured: record nothing and leave the call alone. */
            return nil
        }
        let tracer = provider.get(
            instrumentationName: "PetstoreClient", instrumentationVersion: Client.version)
        let attributes: [String: AttributeValue] = [
            "http.request.method": .string(info.method),
            "url.template": .string(info.urlTemplate),
            "server.address": .string(info.serverAddress)
        ]
        let builder = tracer.spanBuilder(spanName: info.operationId).setSpanKind(spanKind: .client)
        for (key, value) in attributes {
            builder.setAttribute(key: key, value: value)
        }
        if let parent = (activeSpan ?? { OpenTelemetry.instance.contextProvider.activeSpan })() {
            builder.setParent(parent)
        }
        let span = builder.startSpan()
        var carrier: [String: String] = [:]
        (propagator ?? OpenTelemetry.instance.propagators.textMapPropagator).inject(
            spanContext: span.context, carrier: &carrier, setter: HeaderSetter())
        for (name, value) in carrier where !value.isEmpty {
            headers[name] = value
        }
        return SpanObserver(hook: self, span: span, attributes: attributes)
    }

    fileprivate func recorded(seconds: Double, attributes: [String: AttributeValue]) {
        onRequest?(attributes)
        onDuration?(seconds, attributes)
    }
}

private struct HeaderSetter: Setter {
    func set(carrier: inout [String: String], key: String, value: String) {
        carrier[key] = value
    }
}

private final class SpanObserver: CallObserver, @unchecked Sendable {
    private let hook: OpenTelemetryCallHook
    private let span: any Span
    private let attributes: [String: AttributeValue]

    init(hook: OpenTelemetryCallHook, span: any Span, attributes: [String: AttributeValue]) {
        self.hook = hook
        self.span = span
        self.attributes = attributes
    }

    func finish(_ outcome: CallOutcome) throws {
        var attributes = self.attributes
        if outcome.statusCode > 0 {
            attributes["http.response.status_code"] = .int(outcome.statusCode)
        }
        if let errorType = SpanObserver.errorType(of: outcome) {
            attributes["error.type"] = .string(errorType)
            span.status = .error(description: "")
        }
        span.setAttributes(attributes)
        span.end()
        let seconds = outcome.duration / .seconds(1)
        hook.recorded(seconds: seconds, attributes: attributes)
    }

    private static func errorType(of outcome: CallOutcome) -> String? {
        if outcome.statusCode >= 400 {
            return String(outcome.statusCode)
        }
        guard let error = outcome.error else {
            return nil
        }
        if error is CancellationError {
            return "cancelled"
        }
        if error is NetworkTimeoutException {
            return "timeout"
        }
        if error is NetworkException {
            return "network_error"
        }
        if error is SerializationException {
            return "serialization_error"
        }
        return "_OTHER"
    }
}

func tracedClient() throws -> Client {
    try Client.withToken(
        host: "https://api.example.com",
        accessToken: "your-token",
        callHook: OpenTelemetryCallHook(
            tracerProvider: OpenTelemetry.instance.tracerProvider,
            propagator: W3CTraceContextPropagator()
        )
    )
}
```

#### Retry notifications

The observer a hook returns can also take a retry notification. It is called before each wait with the number of the attempt that failed, the wait, the status code (0 when no response arrived) and the error. The number of attempts of a call is one more than the number of notifications. In Swift it is the method `retry(_:)` of `CallObserver`, which does nothing unless you implement it; its argument is a `RetryInfo` with `attempt`, `delay` (a `Duration`), `statusCode` and `error`.

### Operation metadata

Every operation carries what the specification says about it: the operation id, the HTTP method, the path template, the tags, the summary, the deprecated flag, the security requirements (the schemes and scopes of each alternative) and the vendor extensions (`x-...`), each value as JSON text.

- **Call hook.** The call information that a hook is told holds these values: `operationId`, `method`, `urlTemplate`, `tags`, `summary`, `deprecated`, `security` and `extensions`.
- **Documentation.** The documentation comment of every operation method shows its tags, deprecation, security and extensions.
- **Annotation.** Swift cannot carry an annotation on a method, so the metadata is in the call information and the documentation only.

To refuse the calls of operations with a tag such as `unsafe`, add a hook that throws when the call starts. Nothing is sent, and the caller receives the error.

```swift file
import PetstoreClient

struct TaggedUnsafe: Error {
    let operationId: String
}

struct RefuseUnsafe: CallHook {
    func start(info: CallInfo, headers: inout [String: String]) throws -> (any CallObserver)? {
        if info.tags.contains("unsafe") {
            throw TaggedUnsafe(operationId: info.operationId)
        }
        return nil
    }
}

func refusingClient() throws -> Client {
    try Client.withToken(
        host: "https://api.example.com",
        accessToken: "your-token",
        callHook: RefuseUnsafe()
    )
}
```

### Operations and OAuth scopes

Each operation is listed with the OAuth scopes its security requirement declares. An operation whose accepted schemes name no scope lists none, and sends the scopes the authenticator is configured with.

`REFERENCE.md` has an example of every operation.

| Operation | Method and path | OAuth scopes |
| --- | --- | --- |
| `createAdoption` | `POST /adoptions` | `adoptions:write` of `adoptionAuth` |
| `findPetsByStatus` | `GET /pet/findByStatus` | none |
| `getAdoption` | `GET /adoptions/{adoptionId}` | `adoptions:read` of `adoptionClientAuth` |
| `uploadAdoptionContract` | `PUT /adoptions/{adoptionId}/contract` | none |
| `searchDocuments` | `GET /search/documents` | none |
| `pingHealth` | `GET /health/ping` | none |
| `probeHealth` | `GET /health/probe/{probe}` | none |
| `acknowledgeNotice` | `POST /notices/acknowledgement` | none |
| `attachNoticeImage` | `PUT /notices/attachment` | none |
| `addPet` | `POST /pet` | none |
| `addPetLabel` | `POST /pet/{petId}/label` | none |
| `addPetLabelForm` | `POST /pet/{petId}/label` | none |
| `addPetPhotos` | `POST /pet/{petId}/photos` | none |
| `addPetTreatment` | `POST /pet/{petId}/treatment` | none |
| `appendPetNote` | `POST /pet/{petId}/notes/append` | none |
| `attachPetFiles` | `POST /pet/{petId}/attachments` | none |
| `attachPetImage` | `POST /pet/{petId}/images` | none |
| `createAdoption` | `POST /adoptions` | `adoptions:write` of `adoptionAuth` |
| `deletePet` | `DELETE /pet/{petId}` | `pets:write` of `machineAuth` |
| `downloadPetDocument` | `GET /pet/{petId}/documents/{documentId}` | none |
| `findPetsBornOn` | `GET /pet/born-on/{bornOn}` | none |
| `findPetsByStatus` | `GET /pet/findByStatus` | none |
| `getExternalPetInfo` | `GET /pet/{petId}/external` | none |
| `getMultiServerPetInfo` | `GET /pet/{petId}/multi` | none |
| `getPetAvatar` | `GET /pet/{petId}/avatar` | none |
| `getPetAvatarThumbnail` | `GET /pet/{petId}/avatar/thumbnail` | none |
| `getPetById` | `GET /pet/{petId}` | none |
| `getPetByName` | `GET /pet/byName/{name}` | none |
| `getPetByNote` | `GET /pet/byNote` | none |
| `getPetPassport` | `GET /pet/{petId}/passport` | none |
| `getPetPhoto` | `GET /pet/{petId}/photos/{photoId}` | none |
| `getPetPhotoJpeg` | `GET /pet/{petId}/photos/{photoId}` | none |
| `getPetPhotoPng` | `GET /pet/{petId}/photos/{photoId}` | none |
| `getPetSummary` | `GET /pet/{petId}/summary/{asOf}` | none |
| `getPetTag` | `GET /pet/{petId}/tag/{tagName}` | none |
| `getStagingPetInfo` | `GET /pet/{petId}/staging` | none |
| `listPetArchive` | `GET /pet/archive` | none |
| `listPetCatalog` | `GET /pet/catalog` | none |
| `listPetEvents` | `GET /pet/events` | none |
| `listPetFeed` | `GET /pet/feed` | none |
| `listPetMatches` | `GET /pet/matches` | none |
| `listPetNextUrl` | `GET /pet/next` | none |
| `listPetNotes` | `GET /pet/notes` | none |
| `listPetOffsets` | `GET /pet/offsets` | none |
| `listPetPageNumbers` | `GET /pet/pages` | none |
| `listPetsAfter` | `GET /pet/after` | none |
| `postNote` | `POST /notes` | none |
| `postNoteXml` | `POST /notes` | none |
| `readPetAsMachine` | `GET /pet/{petId}/machine-read` | `pets:read` of `machineAuth` |
| `recordPetCatalogEntry` | `POST /pet/{petId}/catalog-entries` | none |
| `registerPetWebhook` | `POST /pet/{petId}/webhooks` | none |
| `schedulePetReminder` | `POST /pet/{petId}/reminder` | none |
| `searchPetsByOwner` | `GET /pet/search` | none |
| `setPetAvatar` | `PUT /pet/{petId}/avatar` | none |
| `setPetAvatarJpeg` | `PUT /pet/{petId}/avatar` | none |
| `setPetAvatarPng` | `PUT /pet/{petId}/avatar` | none |
| `setPetAvatarThumbnail` | `PUT /pet/{petId}/avatar/thumbnail` | none |
| `setPetPreferences` | `POST /pet/{petId}/preferences` | none |
| `updatePet` | `PUT /pet/{petId}` | none |
| `updatePetProfile` | `PATCH /pet/{petId}/profile` | none |
| `uploadPetCertificate` | `POST /pet/{petId}/certificate` | none |
| `uploadPetDocument` | `POST /pet/{petId}/documents` | none |
| `uploadPetDocumentOctet` | `POST /pet/{petId}/documents` | none |
| `uploadPetScan` | `PUT /pet/{petId}/scan` | none |
| `getFallback` | `GET /fallbacks/{fallbackId}` | none |
| `getMember` | `GET /members/{memberId}` | none |
| `getProject` | `GET /projects/{projectId}` | none |
| `getRange` | `GET /ranges/{rangeId}` | none |
| `getUpstream` | `GET /upstreams/{upstreamId}` | none |
| `takeLock` | `PUT /locks/{lockId}` | none |
| `auditShelves` | `GET /store/shelf-audit` | none |
| `auditr153` | `GET /store/tickets/audits` | none |
| `countShelves` | `GET /store/shelf-count` | none |
| `createAccount` | `POST /store/account` | none |
| `deleteOrder` | `DELETE /store/order/{orderId}` | none |
| `exportOrderLines` | `GET /store/orders/lines` | none |
| `exportOrderParts` | `GET /store/orders/parts` | none |
| `exportOrders` | `GET /store/orders/export` | none |
| `exportOrdersSequence` | `GET /store/orders/sequence` | none |
| `exportShelves` | `GET /store/shelf-export` | none |
| `followOrders` | `GET /store/orders/feed` | none |
| `followOrders` | `GET /store/orders/feed` | none |
| `getAuditTrail` | `GET /store/audit` | none |
| `getBySwatch` | `GET /store/by-swatch/{pathSwatch}` | none |
| `getDefaults` | `GET /store/defaults` | none |
| `getDepartment` | `GET /store/department` | none |
| `getGroupedCategories` | `GET /store/grouped-categories` | none |
| `getInventory` | `GET /store/inventory` | none |
| `getLedgerEntry` | `GET /store/ledgers/{accountId}/{path}` | none |
| `getMatrix` | `GET /store/matrix` | none |
| `getMemo` | `GET /store/memos/{memoId}` | none |
| `getNativeAmount` | `GET /store/native-values/amount` | none |
| `getNativeValues` | `GET /store/native-values` | none |
| `getOrderById` | `GET /store/order/{orderId}` | none |
| `getOrderByTrackingId` | `GET /store/order/by-tracking/{trackingId}` | none |
| `getStockItem` | `GET /store/stock-item` | none |
| `getSwatch` | `GET /store/swatch` | none |
| `getSwatchGroups` | `GET /store/swatch-groups` | none |
| `getTimestampGroups` | `GET /store/timestamp-groups` | none |
| `getTree` | `GET /store/tree` | none |
| `getWorkspace` | `GET /store/workspaces/{quote}` | none |
| `headMemo` | `HEAD /store/memos/{memoId}/revisions` | none |
| `listNativeAmounts` | `GET /store/native-values/amounts` | none |
| `lookupAccount` | `GET /store/account/lookup` | none |
| `optionsMemo` | `OPTIONS /store/memos/{memoId}/revisions` | none |
| `patchMemo` | `PATCH /store/memos/{memoId}/revisions` | none |
| `placeOrder` | `POST /store/order` | none |
| `planShelves` | `POST /store/shelf-plan` | none |
| `reserveStock` | `POST /store/reservation` | none |
| `searchStore` | `GET /store/search` | none |
| `submitAllowance` | `POST /store/allowance` | none |
| `submitTicket` | `POST /store/tickets` | none |
| `submitTicket_0` | `POST /store/tickets/resubmissions` | none |
| `ticketsSettings` | `GET /store/tickets/settings/{ticketCode}` | none |
| `traceMemo` | `TRACE /store/memos/{memoId}/revisions` | none |
| `watchNotices` | `GET /store/notices` | none |
| `watchOrderEnvelopes` | `GET /store/orders/envelopes` | none |
| `watchOrders` | `GET /store/orders/events` | none |
| `getCurrentTask` | `GET /tasks/current` | none |

### Security schemes

- `petStoreBearer`: A bearer token from the sign-in flow, sent in the Authorization header. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes */ early, and one that holds """ triple quotes.

### Credentials

`Client.fromEnvironment()` reads the host from `SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL` and
the bearer token from `SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN`, once, when the client is built; an empty
value counts as unset. The `host`, `token` and `tokenProvider` arguments win over the
environment, and a `tokenProvider` callback is called before every request, so a token
refreshed elsewhere is picked up. A missing host or credential fails the call that
builds the client with `ConfigurationException.invalidArgument`.

Each security scheme's authenticator reads its own credentials the same way: the
argument you pass wins, else the environment variable below, read once when the
authenticator is built (an empty value counts as unset). A credential found in neither
place throws `ConfigurationException.invalidArgument` there, before any request. The
variable names start with `SWAGGER_PETSTORE_OPEN_API_3_0`; the `envVarPrefix` generator option changes it.

| Scheme | Credential | Environment variable |
|---|---|---|
| `adminBasic` | `username` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME` |
| `adminBasic` | `password` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD` |
| `adoptionAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID` |
| `adoptionAuth` | `clientSecret` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET` |
| `adoptionAuth` | `redirectUri` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI` |
| `adoptionClientAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID` |
| `adoptionClientAuth` | `clientSecret` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET` |
| `apiKeyHeader` | `apiKey` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY` |
| `apiKeyQuery` | `apiKey` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY` |
| `api_key` | `apiKey` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY` |
| `archiveDigest` | `username` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME` |
| `archiveDigest` | `password` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD` |
| `browserAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID` |
| `deviceAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID` |
| `internalApiKey` | `apiKey` | `SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY` |
| `legacyAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID` |
| `legacyAuth` | `clientSecret` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET` |
| `legacyAuth` | `username` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME` |
| `legacyAuth` | `password` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD` |
| `machineAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID` |
| `machineAuth` | `clientSecret` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET` |
| `partnerAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID` |
| `partnerAuth` | `clientSecret` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET` |
| `petStoreBasic` | `username` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME` |
| `petStoreBasic` | `password` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD` |
| `petStoreBearer` | `token` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN` |
| `pkceAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID` |
| `pkceAuth` | `clientSecret` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET` |
| `pkceAuth` | `redirectUri` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI` |
| `serviceToken` | `token` | `SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN` |
| `sessionCookie` | `apiKey` | `SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY` |
| `ssoAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID` |
| `ssoAuth` | `clientSecret` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET` |
| `ssoAuth` | `redirectUri` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI` |
| `userAuth` | `clientId` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID` |
| `userAuth` | `clientSecret` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET` |
| `userAuth` | `redirectUri` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI` |

### Credentials per security scheme

An API that declares several security schemes does not need one authenticator that
fits them all. `Client(host:...)` takes one optional credential per scheme,
each named after its scheme, and any ``Authenticator`` will do:

```swift file
import PetstoreClient

func clientWithSchemeCredential(authenticator: any Authenticator) throws -> Client {
    try Client(host: "https://api.example.com", petStoreBasic: authenticator)
}
```

| Scheme | Argument | Typical authenticator |
|---|---|---|
| `petStoreBasic` | `petStoreBasic` | `PetStoreBasicAuthenticator` |
| `adminBasic` | `adminBasic` | `AdminBasicAuthenticator` |
| `archiveDigest` | `archiveDigest` | `ArchiveDigestAuthenticator` |
| `petStoreBearer` | `petStoreBearer` | `PetStoreBearerAuthenticator` |
| `serviceToken` | `serviceToken` | `ServiceTokenAuthenticator` |
| `apiKeyHeader` | `apiKeyHeader` | `ApiKeyHeaderAuthenticator` |
| `internalApiKey` | `internalApiKey` | `InternalApiKeyAuthenticator` |
| `apiKeyQuery` | `apiKeyQuery` | `ApiKeyQueryAuthenticator` |
| `sessionCookie` | `sessionCookie` | `SessionCookieAuthenticator` |
| `api_key` | `apiKey` | `ApiKeySchemeAuthenticator` |
| `machineAuth` | `machineAuth` | `MachineAuthClientCredentialsAuthenticator` |
| `legacyAuth` | `legacyAuth` | `LegacyAuthPasswordAuthenticator` |
| `userAuth` | `userAuth` | `UserAuthAuthorizationCodeAuthenticator` |
| `browserAuth` | `browserAuth` | `BrowserAuthImplicitAuthenticator` |
| `deviceAuth` | `deviceAuth` | `DeviceAuthDeviceAuthorizationAuthenticator` |
| `adoptionAuth` | `adoptionAuth` | `AdoptionAuthAuthorizationCodeAuthenticator` |
| `pkceAuth` | `pkceAuth` | `PkceAuthAuthorizationCodeAuthenticator` |
| `adoptionClientAuth` | `adoptionClientAuth` | `AdoptionClientAuthClientCredentialsAuthenticator` |
| `ssoAuth` | `ssoAuth` | `SsoAuthAuthenticator` |
| `partnerAuth` | `partnerAuth` | `PartnerAuthClientCredentialsAuthenticator` |

Each operation uses the credential of the first scheme its own spec lists that you
gave the client, so a credential never goes to an operation that does not accept its
scheme, and a call cannot pick another scheme: there is no per-call authenticator. An
operation declared without security (`security: []`) never carries a credential. An
operation none of whose schemes has a credential uses the single authenticator of
`Client(authenticator:)` when the client was built from one, and is sent
without a credential otherwise. A credential that makes HTTP calls of its own (OAuth2,
OpenID Connect) is given the client's transport, so it shares its proxy, TLS and
timeout settings.

The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call requestDeviceAuthorization() to get the user code and verification URI to show to the user, then pollForToken() to wait for the approval.

HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `ConfigurationException.invalidArgument` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you.

### Errors

An `ApiException` and every subclass carry `requestMethod` and `requestPath` (the
path without its query string) next to `statusCode` and `responseBody`, and the
error description shows them on a `Request:` line, such as `Request: GET /items/7`, and the message is what the server sent, or `API returned status code 404` when it sent no words. The query
string is left out so a key or token sent in it never reaches a log.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

### Operations with several success responses

When an operation declares several 2xx responses with different schemas, it returns a union, and the body is decoded as the schema of the status code the server answered with, never by guessing from its shape. `isVariant` tells which schema it holds and `asVariant` reads it. `match` takes one function per variant and returns the result of the one that holds, so a variant the document gains later is a compile error and not a missed case; every union has it.

### Models

Model properties are `let`, so a model is never changed after it is built. Copy
it with `copy(...)`, which replaces the properties you pass and keeps the rest:
`let next = item.copy(name: "x")`. A bare `nil` also means "keep"; to clear an
optional property pass `.some(nil)`. The copy is shallow, so an array or
dictionary property still holds the same elements. A union (`oneOf`) wrapper is
immutable too: build it with `Wrapper.fromVariant(value)` or `Wrapper(value)`
and read it back with `isVariant` and `asVariant`.

**Building a model checks nothing.** A model's initializer never validates and never throws: a value the schema would
refuse is still a value you can build, and an unknown enum string builds no enum at
all (`Status(rawValue: "x")` is `nil`). Checking happens when the SDK decodes a payload: an
unknown enum string, a missing required property or a `format: uri` that is not an
absolute URI throws `SerializationException`.

### Closing the client

`client.close()` closes the client, and closing it twice does nothing more. The client is marked closed at once, so a call that starts afterwards fails with `ConfigurationException.invalidState`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes a `URLSession` you supplied.

### Response compression

`URLSession` decodes `gzip` and `deflate` itself, so the body you read is always
the decoded one. A buffered call asks for `gzip, deflate`, and a body the SDK finds
still gzip encoded after the transport is decoded by the SDK.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `TransportOptionsBuilder().contentDecoder("zstd") { encoded in try ZSTD.decompress(encoded) }`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Logging

The SDK logs nothing unless you add the logging hook: `Client(authenticator: authenticator, callHook: LoggingCallHook())`. It writes to a swift-log `Logger` labelled `PetstoreClient`, or to one of your own with `LoggingCallHook(logger: logger)`; the fields are its metadata.

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warning record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). At trace level it also writes the names of the headers, never their values. The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.requestBodySize`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `CallHooks.chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect swift-log to OpenTelemetry in your application.

### Configuration and transport options

`Configuration` holds what belongs to the API (the base URL and the default headers) and `TransportOptions` holds how bytes travel (proxy, TLS, timeout, retries and redirects). They stay two objects on purpose: one transport can serve several APIs, and one API can be reached through different transports.

### Default query parameters

`Client(authenticator: authenticator, defaultQueryParams: map)` (or `Configuration.builder().defaultQueryParams(map)`) sets query parameters once for every request, for example a tenant or an API version. A value is a string, a number, a boolean or a list of them, each in an `AnyCodable`, and a parameter the call sends itself under the same name wins. Like a default header it goes to every URL the client calls, and never to the OAuth2 token endpoint or the OpenID Connect discovery document.

### Versioning

The version of this package is `2.4.1`. It is the version the generator was given and is not derived from the API document, so raise it when you generate from a changed document. The package follows semantic versioning: the clients, the options, the models and the errors are its public API. The oldest supported runtime is under Requirements, and it moves up when that release reaches its end of life.

## Development

The package has a `Makefile` with a target for each step below.

### Build

```bash
swift build
```

### Test

```bash
swift test
```

### Format and lint

```bash
# Apply formatting in-place
make format

# Fail the build on any formatting or lint violation
make lint

# Static-analyse with strict concurrency and warnings-as-errors
make analyze
```

`swift-format` is configured via `.swift-format` and `swiftlint` via
`.swiftlint.yml` at the package root. Both files ship alongside the
generated sources and can be customised in place.

No generated source file disables a linter or a rule: `.swiftlint.yml`
relaxes nothing, and every `swift-format` rule the generated code cannot
satisfy is named in `.swift-format` — JSON carries no comments, so the
reason for each is recorded here.

| Rule | Why the generated code cannot satisfy it |
|---|---|
| `AlwaysUseLowerCamelCase` | Enum cases come verbatim from the OpenAPI document (`US`, `SANDBOX`, `V2`) and are the identifiers the other SDKs expose for the same schema. |
| `NoBlockComments` | Generated sources comment with `/* ... */` by convention across all twelve SDKs, and the generator's own spec fails the build on a `//` comment in a generated source. The two rules are mutually exclusive. |
| `AllPublicDeclarationsHaveDocumentation` | A schema or operation without a `description` has no documentation to emit, and inventing one would put generator prose in the caller's API docs. |
| `BeginDocumentationCommentWithOneLineSummary` | Doc comments are the document's own `description` text, reproduced unaltered; it is not the generator's to re-punctuate into a one-line summary. |
| `ValidateDocumentationComments` | Same reason: a document's `description` does not list the operation's Swift parameters. |
| `NoLeadingUnderscores` | An underscore-prefixed stored property is the backing store for a same-named computed property, which Swift has no other spelling for. |
| `OmitExplicitReturns`, `UseEarlyExits`, `UseWhereClausesInForLoops`, `NoEmptyLinesOpeningClosingBraces`, `AlwaysUseLiteralForEmptyCollectionInit` | Body shape is emitted uniformly from one template that must cover every document shape, so it cannot be rewritten per call site. |

### Dependency audit

The package has no `audit` target, because the toolchain has no audit command of its own. Use the dependency alerts of your repository host.

### Package

- Name: `PetstoreClient`
- Version: managed via git tags (SwiftPM)
- License: Apache-2.0

The package follows semantic versioning: a patch release only fixes bugs, a minor
release only adds members, and a major release may change the public API. The
package builds with Swift 6.0 or newer and the platforms listed under
Requirements; a toolchain or platform that its vendor stops supporting is
dropped from the supported set in a major release.

## Platform notes

On Linux `URLSession` has no proxy support and no CA pinning: a client built with a proxy, a CA certificate path or `verifySsl(false)` throws a `ConfigurationException`. An `ApiClient` built on AsyncHTTPClient is the way to get them there.

The library builds and runs on macOS, iOS and iPadOS, and on Linux. On Apple platforms it uses the system `URLSession`, so proxies, certificate pinning and redirect bodies work as the system provides them; the Linux-only limits above do not apply there. `make build-ios` builds the package for the iOS Simulator. tvOS, watchOS and visionOS are declared in `Package.swift` and share the Apple code path, but only macOS, iOS and Linux are built and tested.

## Caveats

### Decimal precision

`format: decimal` fields and parameters are typed as `ExactDecimal`,
the SDK's own exact decimal type. The digits are read from the JSON
text without passing through a `Double`, so exact decimal values
survive deserialization unchanged, and they are written back with every
digit and trailing zero: a `type: number` decimal as a bare JSON number
in plain notation, a `type: string` decimal as a JSON string. A value
holds up to 38 significant digits, and a longer number fails to decode
rather than being rounded. You can safely do arithmetic on prices,
balances, and other money-typed fields using `ExactDecimal`'s exact
operators or its Foundation `decimalValue`.

A bare `type: number` with no format, `format: float` and
`format: double` are `Double` (or `Float`), which **cannot**
represent every decimal fraction exactly (`0.1 + 0.2` is
`0.30000000000000004`). Do not use a float-typed field for money.

`format: int64` is unaffected — Swift's `Int` is 64-bit on all
supported platforms and represents the full range without loss.

### Optional and nullable

A property that is optional and a property that is nullable are both an optional (`T?`), so a missing key and an explicit `null` read the same once decoded, and neither is written back. A property that is required and nullable must be present when decoding and is always written, as `null` when it has no value. A required nullable query parameter is kept the same way: when its value is `nil` the key is still sent, with an empty value (`?key=`).

A JSON `PATCH` body keeps an absent key, a null and a value apart, so a partial update can leave a property as it is or clear it. A property that is optional and nullable is left out of such a body until it is set, and a null one is written as `null`. No schema default is sent for the caller. Such a property is a `PatchValue<T>`: `.absent` is its default, `.null` clears it and `.value(value)` sets it.

### Unknown enum values and discriminators

An enum value the document does not list, and a discriminator value that maps to no schema, fail loudly with `SerializationException` when a response is decoded. They are never replaced by a default or kept as a raw value, so generate the SDK again when the API adds a value.

### Response headers

Every line of a header the server repeats is kept as its own value, in the order received, and nothing is joined. Names match without regard to case. `value(forName: name)` returns the first value and `values(forName: name)` returns every value, so a `Set-Cookie` whose `Expires` contains a comma comes back intact.

### Schema constraints

The constraints `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`,
`multipleOf`, `minItems` and `maxItems` are validated by the server. The
generated models do not check them: a model is a `Codable` struct, and Swift's
decoder enforces only the declared types (a quoted number, a fractional value
for an integer or an out-of-range integer is rejected), not the value
constraints. The one value check the models make themselves is that a
`format: uri` property is an absolute URI. If you want fast-fail validation
before the network round trip, plug in a JSON Schema validator library.

A `uniqueItems` array is held in a `Set` and written in a defined order,
whatever order its members were added in: strings in code point order and
numbers in numeric order, so equal sets always give the same bytes. Do not
rely on the order of any other kind of member.

Constraint validation can be turned on with the `validateConstraints` configuration option, which is off by default. The SDK then checks every request body against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of the models it holds before the request is sent, and refuses a body that breaks one with an argument error such as `Invalid request body: label must be at least 2 characters long`. Responses are never checked, and a pattern the regular expression engine cannot compile is not enforced.

## Not supported

### Webhooks and callbacks

This SDK is **client → server** only. Spec entries describing
server-initiated calls — OAS 3.1 top-level `webhooks` and OAS 3.0
per-operation `callbacks` — are intentionally skipped during code
generation. If you need to receive webhook deliveries, write the
handler yourself and use this SDK only to deserialize the incoming
payload (e.g. by reusing the relevant request-body model).

### XML bodies and `nodeType`

Request and response bodies in `application/xml` and the `xml` keywords of a schema (`name`, `attribute`, `wrapped`, `nodeType`) are not generated. An operation that declares only XML has no usable body in this SDK, so encode and decode the XML yourself.

### Link Objects

OpenAPI Link Objects are ignored. Make the follow-up call yourself.

### Mutual TLS security schemes

`mutualTLS` security schemes produce no authenticator. Configure the client certificate on your own `URLSession` and pass it as described under Custom HTTP client.

### Conditional-required validation (`dependentRequired` / `dependentSchemas`)

JSON Schema 2019-09 keywords for "if field X is present, field Y is
also required" are **not enforced** by this SDK. No mainstream
OpenAPI client codegen implements them. The server is the authoritative
validator; if you want client-side checking, plug in a JSON Schema
validator library for your language.

### SOCKS proxies

`TransportOptionsBuilder.proxy(_:)` accepts only `http://` and `https://` URLs.
Passing a `socks://`, `socks4://`, or `socks5://` scheme is rejected
when the proxy is set, with a `ConfigurationException.invalidProxy`. SOCKS support would
require enabling extra dependencies / feature flags on the underlying
HTTP library in every one of the 12 SDKs we generate, with non-trivial
API divergence; we explicitly chose not to. If you need SOCKS, route
through a local HTTP-CONNECT bridge or configure it at the OS level.

### `LICENSE` file is not auto-emitted

The package manifest declares Apache-2.0, but no `LICENSE` / `LICENSE.md` file
is generated alongside the sources. Drop the appropriate license text
into the generated tree as part of your release pipeline before
publishing to a registry — most registries warn or block on a missing
file, and the GitHub license auto-detect cannot pick up a manifest-only
declaration.
