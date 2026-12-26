# Swagger Petstore - OpenAPI 3.0 SDK

Auto-generated Kotlin SDK client for the Swagger Petstore - OpenAPI 3.0 API.

## API information

Pets, owners and orders for integration tests

- **Contact:** Petstore API support
- **Contact email:** support@example.com
- **Contact URL:** https://example.com/support
- **License:** Apache 2.0 (https://spdx.org/licenses/Apache-2.0.html)
- **Terms of service:** https://example.com/terms

## Requirements

- **Kotlin** 2.2 (Kotlin Multiplatform — `jvm` target)
- **JVM** 17 or newer (the build uses whichever JDK is on the `PATH`; static analysis targets 17)
- **Gradle** 8.x (8.10+) or Gradle 9.x, installed on the `PATH` (the SDK ships no Gradle wrapper)

## Installation

```kts
implementation("com.example.petstore:petstore-client:2.4.1")
```

## Usage

Create a client from an authenticator and call the operations from a coroutine
(every operation is a `suspend` function). `SKILLS.md` has the full reference:
every authentication scheme, transport options, error handling and models.

```kotlin statements
import com.example.petstore.Client
import kotlinx.coroutines.runBlocking

val host = System.getenv("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL") ?: error("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL is not set")
val token = System.getenv("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN") ?: error("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN is not set")
Client.withToken(host, token).use { client ->
    val result = runBlocking { client.documents.searchDocuments() }
    println(result)
}
```

### Raw responses

Every operation has a `*WithHttpInfo` variant that returns an `ApiResult`
holding the status code, the response headers (lower-cased names) and the
decoded body; use it when you need to read a header. An operation whose success response declares headers also has a `<Operation>ResponseHeaders` type; `<Operation>ResponseHeaders.from(result.headers)` reads them in their declared types. A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type, where the status is the code (404), Client for 4XX, Server for 5XX or Default, read the same way from the error's response headers. A declared `Set-Cookie` header is a list of every cookie line.

### Timeouts

`TransportOptions.builder().timeout(5000)` sets one end-to-end budget in milliseconds for the whole call: the connection, every redirect, every retry and the response body. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms, and `null` waits indefinitely.

`TransportOptions.builder().maxResponseBytes(n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Automatic retries

A failed request is sent again up to twice (`TransportOptions.maxRetries`,
default 2; `0` turns retries off). A request is retried after a network error
that happened before any response arrived, and after a 408, 409, 429 or 5xx
answer except 501. The wait starts at 0.5 seconds, doubles up to 8 seconds and
loses up to 25% of its length at random; a `Retry-After` header (seconds or an
HTTP date) replaces it, capped at 60 seconds. A `Retry-After-Ms` header (milliseconds, at most 60 seconds) is read before it, and an `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. Retries share the one end-to-end
`timeout`: a wait that does not fit in what is left of it ends the retrying and
the last answer or error is reported. A timeout is never retried, and
cancelling the calling coroutine stops the wait. Every retry is a new request:
its headers are built again (a new `X-Request-ID`), and the body is sent again. A request whose
body is a single-use `BodySource` is never retried.

```kotlin statements
import com.example.petstore.TransportOptions

val transport = TransportOptions.builder().maxRetries(0).build()
```

`shouldRetry` in the per-call options decides for one call. It is given the failed attempt (a `RetryInfo`) and whether the SDK would send it again, and its answer replaces that decision: `false` stops, `true` retries a status or a dropped connection the SDK would not retry. It is asked only while a retry is still possible, so `maxRetries`, the timeout and a single-use body keep their limits, and it is not asked after a timeout or for a 401, which the credential renewal answers. An error it throws ends the call. An operation whose document turns retries off (`x-fern-retries` with `disabled: true`) is sent once, whatever the options say.

`TransportOptions.builder().clock(clock)` injects the clock the SDK reads time from and waits on: a `Clock` (by default `SystemClock`) that supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. `CallInfo.clock` is the clock the client was built with, so a call hook that needs the start of a call reads it there. `TransportOptions.builder().jitter(false)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Idempotency key

Name an idempotency header in the transport options and the SDK adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call and every retry sends the same value. A key you send yourself, in the default or the per-call headers, is kept and repeated the same way.

```kotlin statements
import com.example.petstore.TransportOptions

val transport = TransportOptions.builder().idempotencyHeader("Idempotency-Key").build()
```

### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again unless a challenge callback gives new credentials, and a call that carries its own `Authorization` header is never sent again.

### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `setTokenListener` hands you after every grant and refresh, and give it to `restoreToken` before the first call. `setTokenParams` adds parameters such as `audience` to every token request. `revokeToken` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out.

### Step-up authentication

An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks the user to sign in again, with a stronger method or more recently (RFC 9470), and `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the description of the call and a client for the authorization server. When it returns an authenticator, the SDK sends the call once more with those credentials and keeps them for later calls. When it returns nothing, the caller gets the error of the API.

```kotlin file
import com.example.petstore.Client
import com.example.petstore.auth.BearerAuthenticator

/** Your own sign-in: it sends the user to the authorization server and returns the new access token. */
fun interface SignIn {
    suspend fun signIn(acrValues: String?, maxAge: Int?, scope: String?): String
}

fun createStepUpClient(host: String, token: String, signIn: SignIn): Client {
    val authenticator = BearerAuthenticator(host, token)
    authenticator.setChallengeCallback { challenge, _, _ ->
        val error = challenge.error
        // Any other challenge keeps its error.
        if (error != "insufficient_user_authentication" && error != "insufficient_scope") {
            return@setChallengeCallback null
        }
        val newToken = signIn.signIn(challenge.acrValues, challenge.maxAge, challenge.scope)
        BearerAuthenticator(host, newToken)
    }
    return Client.withAuthenticator(authenticator)
}
```

Calls that meet the same challenge at the same time wait for one run of the callback and share its answer, and the time it takes does not count against the timeout of the call. An error it raises reaches the caller. A call is sent again once at most, and never when its body can be sent only once or when it carries its own `Authorization` header. When the API later refuses the new credentials with 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not use the client it answers for.

### Client-initiated backchannel authentication (CIBA)

With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback is enough to build one. The callback below asks the authorization server to contact the user, then polls the token endpoint at the pace the server sets and returns the new token. Set it on the authenticator as in the section above. The client it is given posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test can replace the wait.

```kotlin file
import com.example.petstore.auth.BearerAuthenticator
import com.example.petstore.auth.ChallengeCallback
import com.example.petstore.errors.OAuth2ServerException
import kotlin.time.Duration.Companion.seconds

fun backchannelSignIn(
    host: String,
    backchannelUrl: String,
    tokenUrl: String,
    clientId: String,
    clientSecret: String,
    loginHint: String,
): ChallengeCallback =
    callback@{ challenge, call, authServer ->
        // Any other challenge keeps its error.
        if (challenge.error != "insufficient_user_authentication") {
            return@callback null
        }

        // Ask the authorization server to contact the user.
        val request =
            mutableMapOf(
                "client_id" to clientId,
                "client_secret" to clientSecret,
                "login_hint" to loginHint,
                "scope" to "openid",
                "binding_message" to "Approve ${call.operationId}",
            )
        challenge.acrValues?.let { request["acr_values"] = it }
        val started = authServer.postForm(backchannelUrl, request)

        // Poll the token endpoint until the user has answered.
        val poll =
            mapOf(
                "grant_type" to "urn:openid:params:grant-type:ciba",
                "auth_req_id" to started["auth_req_id"].toString(),
                "client_id" to clientId,
                "client_secret" to clientSecret,
            )
        var interval = (started["interval"] as? Number)?.toInt() ?: 5
        var token: Map<String, Any?>? = null
        while (token == null) {
            call.clock.sleep(interval.seconds)
            try {
                token = authServer.postForm(tokenUrl, poll)
            } catch (refusal: OAuth2ServerException) {
                val code = refusal.code
                if (code == "slow_down") {
                    // The server asks for five more seconds between two polls.
                    interval += 5
                } else if (code == "expired_token") {
                    // The user did not answer in time, so the caller gets the error of the API.
                    return@callback null
                } else if (code != "authorization_pending") {
                    // Any other refusal, such as access_denied, reaches the caller.
                    throw refusal
                }
            }
        }
        BearerAuthenticator(host, token["access_token"].toString())
    }
```

### Request id

The SDK sends no request id by default. `TransportOptions.builder().injectRequestId(true)` adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

### Cancellation

Operations are `suspend` functions, so cancellation is coroutine cancellation:
cancel the calling coroutine (or use `withTimeout`) and the request is aborted.
The call then raises `kotlinx.coroutines.CancellationException`, never a
`NetworkTimeoutException`; that one is only raised when the SDK's own
`TransportOptions` timeout elapses. A `Job` set with
`TransportOptions.builder().cancellationToken(job)` cancels every call of the
client: `job.cancel()` aborts the calls in flight and refuses the later ones
with a `CancellationException` ("The call was cancelled"). It covers a streamed
body for its whole life: cancelling it while the body is open aborts the
connection, and the next read raises the same error.

```kotlin file
import com.example.petstore.Client
import kotlinx.coroutines.withTimeout

suspend fun searchDocumentsWithinTwoSeconds(client: Client) {
    withTimeout(2_000) { client.documents.searchDocuments() }
}
```

### Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns a `ByteStream` instead of the whole body in memory, so a large download never has to fit in memory. The call returns as soon as the response headers arrive, and the body is read as you consume it. A `ByteStream` has the status code, the lower-cased headers and an idempotent `close()` that aborts the connection instead of draining it, so close it when you stop early (`use { }`). `readAll()` reads the rest into memory and leaves the stream closed.

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.DownloadPetDocumentOptions
import java.io.FileOutputStream
import java.nio.file.Path

suspend fun saveTo(client: Client, petId: Long, documentId: Long, options: DownloadPetDocumentOptions?, target: Path) {
    client.pet.downloadPetDocument(petId, documentId, options).use { stream ->
        println(stream.statusCode)
        FileOutputStream(target.toFile()).use { out ->
            stream.chunks().collect { chunk -> out.write(chunk) }
        }
    }
}
```

The call `timeout` covers the wait for the response headers and stops there. `idleTimeout` (in `TransportOptions`, default 60 seconds, `0` or `null` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. Retries, redirects, token refresh and the error contract apply up to the headers exactly as for a buffered call; a request is never retried after the first body byte, and a non-2xx status raises the usual typed error with its body read up to 64 KiB and never returns a stream. A connection reset, or a body that ends before its declared `Content-Length`, raises `StreamException`, a `NetworkException` with status 0. `client.close()` cancels the streams that are still open, and their next read raises the closed-client error. A custom transport that does not implement `sendStreaming` fails a stream call with `UnsupportedOperationException` naming it, and its buffered calls keep working.

An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of buffering the bytes, so a large upload never has to fit in memory. A `BodySource` is replayable, made with `BodySource.of(bytes)`, `BodySource.ofFile(path)` or `BodySource.fromSupplier(factory)` (a factory that opens a fresh stream each time), or single use, made with `BodySource.once(stream)`. The body is sent as it is read: a known length (bytes, a file, or a length you pass) goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is read again for a retry after a 5xx, a 429 or a network error and for a 307 or 308 redirect. A single-use body is never retried, so the original error is raised unchanged, and a 307 or 308 is refused with `Refusing to replay a streamed request body`; it is never buffered to make a replay possible. The SDK never closes a stream you pass to `once` and closes the streams it opens itself from a file or a factory. It is replayed for a retry, a 307 or 308 redirect or a 401 token refresh only when every file part is replayable; a single-use part is never retried, and a redirect that needs the body again raises `Refusing to replay a streamed request body`. A 401 that refreshes the token follows the same rule, and an event stream request with a single-use body is never reconnected. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered method. It has a `<operation>Stream` method that takes the operation's parameters, its options object and a trailing `StreamOptions`, and returns a `JsonLinesStream<T>` of the schema type or an `SseStream<T>` of `ServerSentEvent<T>` (`id`, `event`, `data`, `retry` and the raw `data` text; `T` is the schema of the `data`, or a string). Collect its `items()` (its `events()` for an `SseStream`), and close it when you stop early. A JSON Lines line or JSON sequence record that does not decode or is `null`, and a line or event longer than `maxEventBytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.ExportOrderLinesOptions

suspend fun readJsonLines(client: Client, options: ExportOrderLinesOptions?) {
    client.store.exportOrderLinesStream(options).use { feed ->
        feed.items().collect { println(it) }
    }
}
```

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.FollowOrdersOptions

suspend fun readEvents(client: Client, options: FollowOrdersOptions?) {
    client.store.followOrdersStream(options).use { feed ->
        feed.events().collect { println(it.data) }
    }
}
```

An event stream reconnects when the connection ends, fails or stays silent for the idle timeout: it asks again with fresh headers and `Last-Event-ID`, waits the server's `retry` value or `reconnectDelay` (1 second, doubling to 30 seconds with jitter), and raises the last failure after `maxReconnects` failures in a row without an event (5; 0 for a request with a body; `-1` is unlimited). It never reconnects after a 204, a status other than 408, 429 and 5xx, a response that is not `text/event-stream`, a cancellation or `client.close()`. An event named `error` raises `ApiException` with the response status and the data as its body, and a comment line such as a heartbeat counts as activity for the idle timeout. The generator option `sseTerminator` names a data value (such as `[DONE]`) that ends the stream and is not delivered. `StreamOptions` also takes `idleTimeout` and `lastEventId`.

### Pagination

An operation that returns a list one page at a time has a `<operation>Pages` method next to its plain method. It takes the same parameters in the same order and returns a `Paginator<T, C>`, where `T` is the item type and `C` is the type of the cursor parameter. The method sends no request: the first request goes out when you first read an item or a page, and each next request goes out only when you ask for more, so stopping early sends nothing further and leaves nothing to close. Collect `items()` for a `Flow<T>` of the items, or `pages()` for a `Flow<Page<T, C>>` of `Page<T, C>` values with `items`, `nextCursor` and `result`, the same `ApiResult` that the `WithHttpInfo` variant returns, so the status and headers stay reachable. Collecting again starts again from the starting position.

```kotlin file
import com.example.petstore.Page
import com.example.petstore.Paginator
import com.example.petstore.Client
import com.example.petstore.models.Pet
import com.example.petstore.api.options.ListPetCatalogOptions

suspend fun listEverything(client: Client, options: ListPetCatalogOptions?) {
    val list: Paginator<Pet, String> = client.pet.listPetCatalogPages(options)
    list.items().collect { item: Pet -> println(item) }
    list.pages().collect { page: Page<Pet, String> ->
        println("${page.items.size} items, status ${page.result.statusCode}")
    }
}
```

The cursor you pass to the method is the starting position, and the next cursor of a page resumes the list: pass it as the starting cursor of a new call. The page size and every other parameter, option and header are repeated unchanged on each page request, and each page is an ordinary call with its own retries, timeout, redirects, authentication and redaction. An error on a later page is raised from the read that needed it, after the items of the earlier pages were delivered, and ends the iteration; the SDK never skips a page. A list ends when the next cursor is absent, `null` or empty, and an empty page with a next cursor continues. A page that returns the cursor that was just sent raises `PaginationException`, a direct child of `OpenAPIException`, after its items were delivered, instead of looping. There is no total limit and no collect-all: use `Flow.take`.

How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list that is followed by a `Link` header (`rel="next"`, RFC 8288) takes the next URL from the header of each response. A next URL that leaves the scheme, host or port of the client is refused with `PaginationException` and nothing, no credentials either, is sent to it; such a method has no starting cursor, so it cannot resume.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

`TransportOptions.builder().httpClient(myKtorClient)` sends every request
through your own Ktor `HttpClient`, which must be built with `followRedirects = false`
(`build()` refuses one that follows redirects, since the SDK manages redirects itself). The SDK keeps its timeout, redirect
policy, user agent and header defaults applied on top of it, and never closes
it: you own its lifecycle. It cannot be combined with `proxy`, `caCertPath` or
`verifySsl(false)`; `build()` rejects the combination, so configure proxy and
TLS on the client you supply.

### Testing your code

Every API group has an interface (`AdoptionsApiInterface`) and the client has one (`ClientInterface`), so a test can replace the SDK with a hand-written fake: no mocking library, no network.

```kotlin file
import com.example.petstore.api.AdoptionsApiInterface
import com.example.petstore.api.DocumentsApiInterface
import com.example.petstore.api.HealthApiInterface
import com.example.petstore.api.NoticesApiInterface
import com.example.petstore.api.PetApiInterface
import com.example.petstore.api.ProblemsApiInterface
import com.example.petstore.api.StoreApiInterface
import com.example.petstore.api.TasksApiInterface
import com.example.petstore.ClientInterface
import java.lang.reflect.Proxy

// Code under test takes the group interface, never the generated class.
fun use(api: AdoptionsApiInterface) {}

// A fake is any implementation of the interface; this one records every call it receives.
inline fun <reified T : Any> fake(calls: MutableList<String>): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        calls.add(method.name)
        null
    } as T

fun main() {
    val calls = mutableListOf<String>()
    use(fake<AdoptionsApiInterface>(calls))

    val client =
        object : ClientInterface {
            override val adoptions: AdoptionsApiInterface = fake(calls)
            override val documents: DocumentsApiInterface = fake(calls)
            override val health: HealthApiInterface = fake(calls)
            override val notices: NoticesApiInterface = fake(calls)
            override val pet: PetApiInterface = fake(calls)
            override val problems: ProblemsApiInterface = fake(calls)
            override val store: StoreApiInterface = fake(calls)
            override val tasks: TasksApiInterface = fake(calls)

            override fun close() {}
        }
    client.close()
    println(calls)
}
```

A new operation in the API adds a method to the interface, so a fake that implements the whole interface stops compiling after you regenerate; delegate to a base fake with `by` or use a proxy like this one, so only the operation you fake is written.

### Per-call options

Every operation takes an options object, also an operation with no parameters and no
security. Besides the operation's own parameters it carries `timeout` (milliseconds,
one end-to-end budget for this call), `headers` (sent with this call only; a header
of the same name set anywhere else is replaced), `maxRetries` (`0` turns the
retries of this call off), `rawQuery` and `rawBody`, and `omitHeaders` and
`requestUrl`, which are described under Request controls. Each replaces the client-wide
setting for that call and leaves it as it was for every other.
`rawQuery` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent.

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.SearchDocumentsOptions

suspend fun searchDocumentsWithOptions(client: Client) {
    client.documents.searchDocuments(options = SearchDocumentsOptions(timeout = 2_000, maxRetries = 0))
}
```

### Undocumented fields and endpoints

Send a field the document does not declare with `rawBody` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `credentialOrigins` allows other origins for one call.

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.SearchDocumentsOptions

suspend fun searchDocumentsWithRawBody(client: Client) {
    client.documents.searchDocuments(options = SearchDocumentsOptions(rawBody = mapOf("extraField" to "value")))
}
```

```kotlin statements
import com.example.petstore.Client
import kotlinx.coroutines.runBlocking

val client = Client.withToken("https://api.example.com", "token")
val result = runBlocking { client.request("GET", "/v1/ping", query = mapOf("verbose" to true)) }
println("${result.statusCode} ${result.data}")
```

### Request controls

- **Leave out a default header.** `omitHeaders = listOf("X-Team")` in the options sends one call as if neither the configuration nor the transport options held a default header of that name, in any case. A header you set on the call itself, and the credential, are still sent.
- **Call a URL the server returned.** `requestUrl = url` in the options runs an operation against an absolute `http` or `https` URL, such as a saved link or a delta link, and still returns its typed result. The URL takes the place of the base URL, the path and the documented query, so the path and query arguments of that call are not sent. The credential is sent only to the origin (scheme, host and port) of the base URL; your default headers are sent wherever the call goes. On a `...Pages` method the URL is the first page.
- **Build a request without sending it.** Every operation has an `...AsRequest` variant that returns a `BuiltRequest` with `method`, `url`, `headers` and `body`, for a batch or a sender of your own. It holds the credential, so do not log its headers. Nothing is sent, and the call hook is not called.
- **Read any response as a stream.** Every operation that returns a decoded body has a `...WithStreamingResponse` variant that returns a `ByteStream` as soon as the headers arrive, with the body unread and undecoded. Close it when you are done.
- **Name an uploaded file.** `BodySource.ofFile(Path.of("scan.pdf")).withFilename("invoice.pdf").withContentType("application/pdf")` sets the filename and the media type of a multipart file part. Without them the part is sent under the name of its field.
- **Number the attempts.** `TransportOptions.builder().attemptHeader("X-Attempt-Number")` sends the number of the attempt on every send, `1` for the first, so a server can tell a retry from a first attempt. It is off by default.
- **Compress request bodies.** `TransportOptions.builder().compressRequests(true)` sends JSON, form and text bodies gzipped. Streamed and multipart bodies are sent as they are, and a body that a server refuses with 415 is sent once more uncompressed. It is off by default.

### Hooks and telemetry

Every operation calls one small, optional hook around the call. The hook can edit the request headers before the send and observe the status or the error afterwards. With no hook set nothing changes, and the hook is the only seam for tracing.

`start` runs once per operation call, however many sends happen inside it (retries, the one replay after a `401`), after the request headers are final and before the body is encoded. It receives the call (`operationId` as written in the spec, `method`, `urlTemplate`, the `url` without its query string and `serverAddress`) and the headers, which it may read and replace; what it sets is on every send of the call. It returns an observer, or nothing. The observer's `finish` runs exactly once, whatever way the call ends, with the `statusCode` (0 when no response arrived), the lower-cased response `headers` (nothing when no response arrived) and the very error the caller receives. An error thrown by `start` reaches the caller unchanged, nothing is sent and `finish` is not called; an error thrown by `finish` is swallowed. A hook never changes the result or the error of a call, and it also runs when you supply your own transport. Several hooks are combined with `chain`, which starts them in the order given and finishes them in the reverse order.

```kotlin statements
import com.example.petstore.CallHook
import com.example.petstore.CallObserver
import com.example.petstore.Client

val hook = CallHook { info, headers ->
    headers["X-Request-Source"] = "reports"
    CallObserver { outcome -> println("${info.operationId} ended with ${outcome.statusCode}") }
}
val client = Client.withToken("https://api.example.com", "token", callHook = hook)
```

The hook runs inline on the calling coroutine, so it must not block.

The optional `OpenTelemetryCallHook` records one span, one request count and one duration value per call. It is built on the OpenTelemetry API package only; add `io.opentelemetry:opentelemetry-api` to your project to use it. The span is named with the operation id, has kind client and is a child of the active span; the hook injects `traceparent` itself. Attributes are `http.request.method`, `url.template`, `server.address`, `http.response.status_code` (only when a response arrived) and `error.type` (only on failure); the instruments are the counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`), whose own count equals the counter; the duration value is `CallOutcome.duration`, the time from the start of the call to its end, on the client's clock. The instrumentation scope is `petstore-client` with the SDK version. Without a configured provider the hook does nothing.

```kotlin statements
import com.example.petstore.Client
import com.example.petstore.OpenTelemetryCallHook

val client = Client.withToken("https://api.example.com", "token", callHook = OpenTelemetryCallHook.create())
```

`OpenTelemetryCallHook.create(openTelemetry)` uses the instance you give it instead of the global one.

#### Retry notifications

The observer a hook returns can also take a retry notification. It is called before each wait with the number of the attempt that failed, the wait, the status code (0 when no response arrived) and the error. The number of attempts of a call is one more than the number of notifications.

```kotlin statements
import com.example.petstore.CallHook
import com.example.petstore.CallObserver
import com.example.petstore.CallOutcome
import com.example.petstore.RetryInfo

val retryHook = CallHook { call, _ ->
    object : CallObserver {
        override fun retry(info: RetryInfo) = println("${call.operationId} attempt ${info.attempt} failed with ${info.statusCode}, waiting ${info.delay}")

        override fun finish(outcome: CallOutcome) = println("${call.operationId} ended with ${outcome.statusCode}")
    }
}
```

### Operation metadata

Every operation carries what the specification says about it: the operation id, the HTTP method, the path template, the tags, the summary, the deprecated flag, the security requirements (the schemes and scopes of each alternative) and the vendor extensions (`x-...`), each value as JSON text.

- **Call hook.** The call information that a hook is told holds these values: `operationId`, `method`, `urlTemplate`, `tags`, `summary`, `deprecated`, `security` and `extensions`.
- **Documentation.** The documentation comment of every operation method shows its tags, deprecation, security and extensions.
- **Annotation.** Every operation method carries `@OperationDetails` with the same values, readable with reflection.

To refuse the calls of operations with a tag such as `unsafe`, add a hook that throws when the call starts. Nothing is sent, and the caller receives the error.

```kotlin statements
import com.example.petstore.CallHook
import com.example.petstore.Client

val refuseUnsafe = CallHook { info, _ ->
    check("unsafe" !in info.tags) { "${info.operationId} is tagged unsafe" }
    null
}
val client = Client.withToken("https://api.example.com", "token", callHook = refuseUnsafe)
```

To read the annotation:

```kotlin statements
import com.example.petstore.Client
import com.example.petstore.OperationDetails

val client = Client.withToken("https://api.example.com", "token")
for (method in client.adoptions.javaClass.methods) {
    val details = method.getAnnotation(OperationDetails::class.java) ?: continue
    println("${details.operationId} ${details.tags.joinToString(",")}")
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

A credential you pass to an authenticator always wins. When you pass none, the
authenticator reads an environment variable once, when it is built, and an empty
value counts as not set. `BearerAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN`,
`ApiKeyAuthenticator` reads `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY`, and `BasicAuthenticator` reads
`SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME` and `SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD`. A credential that is neither
passed nor set fails right there with an `IllegalArgumentException` that names the
variable, before any request is made.

The authenticator generated for a security scheme reads the variable of its own
scheme, so two schemes never read each other's secret:

| Variable | Security scheme | Credential |
|---|---|---|
| `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME` | `adminBasic` | `username` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD` | `adminBasic` | `password` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID` | `adoptionAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET` | `adoptionAuth` | `clientSecret` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI` | `adoptionAuth` | `redirectUri` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID` | `adoptionClientAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET` | `adoptionClientAuth` | `clientSecret` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY` | `apiKeyHeader` | `apiKey` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY` | `apiKeyQuery` | `apiKey` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY` | `api_key` | `apiKey` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME` | `archiveDigest` | `username` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD` | `archiveDigest` | `password` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID` | `browserAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID` | `deviceAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY` | `internalApiKey` | `apiKey` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID` | `legacyAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET` | `legacyAuth` | `clientSecret` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME` | `legacyAuth` | `username` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD` | `legacyAuth` | `password` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID` | `machineAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET` | `machineAuth` | `clientSecret` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID` | `partnerAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET` | `partnerAuth` | `clientSecret` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME` | `petStoreBasic` | `username` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD` | `petStoreBasic` | `password` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN` | `petStoreBearer` | `token` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID` | `pkceAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET` | `pkceAuth` | `clientSecret` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI` | `pkceAuth` | `redirectUri` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN` | `serviceToken` | `token` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY` | `sessionCookie` | `apiKey` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID` | `ssoAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET` | `ssoAuth` | `clientSecret` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI` | `ssoAuth` | `redirectUri` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID` | `userAuth` | `clientId` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET` | `userAuth` | `clientSecret` |
| `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI` | `userAuth` | `redirectUri` |

A Bearer token or an API key that rotates takes a provider as well: the lambda is
called on every request and its result is checked like a static value. The order is
the argument, then the environment variable, then the provider, so a provider is
used only when neither of the other two is set.

```kotlin file
import com.example.petstore.auth.BearerAuthenticator

fun rotatingAuthenticator(currentToken: suspend () -> String): BearerAuthenticator =
    BearerAuthenticator("https://api.example.com", tokenProvider = currentToken)
```

### Credentials per security scheme

`Client(host, <scheme> = credential, transportOptions)` takes one optional
credential for each security scheme of the API, named after the scheme: `petStoreBasic`, `adminBasic`, `archiveDigest`, `petStoreBearer`, `serviceToken`, `apiKeyHeader`, `internalApiKey`, `apiKeyQuery`, `sessionCookie`, `apiKey`, `machineAuth`, `legacyAuth`, `userAuth`, `browserAuth`, `deviceAuth`, `adoptionAuth`, `pkceAuth`, `adoptionClientAuth`, `ssoAuth`, `partnerAuth`.
Each operation uses the credential of the first scheme its spec lists that you passed.
There is no per-call override, so an operation's options object carries no authenticator.
An operation none of whose schemes you passed a credential for uses the authenticator of
`Client(authenticator)` when you gave one and is otherwise sent without a
credential; an operation declared with no security never sends one.

The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call requestDeviceAuthorization() to get the user code and verification URI to show to the user, then pollForToken() to wait for the approval.

HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `IllegalArgumentException` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you.

### Errors

Every `ApiException` has `requestMethod` and `requestPath` (the path of the
request, without its query string) next to `statusCode`, the headers and the
body, and its string form shows them on a `Request:` line. They are null for an
exception you built yourself.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

### Operations with several success responses

When an operation declares several 2xx responses with different schemas, it returns a union, and the body is decoded as the schema of the status code the server answered with, never by guessing from its shape. `asVariant()` reads it, and is `null` when it holds another schema.

### Models

Models are immutable: a model is a `data class` whose properties are all `val`. `copy(name = "x")` returns a changed copy and leaves the original as it was. The copy is shallow, so a list or map property still refers to the same collection. A union (`oneOf` or `anyOf`) is read with `asVariant()`, which returns `null` when it holds another schema. `match` takes one function per variant and returns the result of the one that holds, so a variant the document gains later is a compile error and not a missed case; a union with a variant that is a list, a map or a free-form value has no `match`.

### Closing the client

`client.close()` closes the client, and closing it twice does nothing more. The client is marked closed at once, so a call that starts afterwards fails with `IllegalStateException`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes a Ktor `HttpClient` you supplied.

### Response compression

The SDK sends `Accept-Encoding: gzip, deflate` and decodes the answer itself;
`br` and `zstd` are offered too when `org.brotli:dec` and `com.github.luben:zstd-jni` are on the
classpath. A body in any other encoding is an error, never returned still encoded.
After decoding, `Content-Encoding` and `Content-Length` are dropped from the returned
headers.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `TransportOptions.builder().contentDecoder("zstd") { encoded -> Zstd.decompress(encoded) }`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Logging

The SDK logs nothing unless you add the logging hook: `Client(host, callHook = LoggingCallHook.create())`. It writes to SLF4J: add `org.slf4j:slf4j-api` 2 to your build, or hand it a logger of your own with `LoggingCallHook.create(logger)`.

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warn record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). At trace level it also writes the names of the headers, never their values. The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.requestBodySize`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `CallHook.chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect SLF4J to OpenTelemetry in your application.

### Configuration and transport options

`Configuration` holds what belongs to the API (the base URL and the default headers) and `TransportOptions` holds how bytes travel (proxy, TLS, timeout, retries and redirects). They stay two objects on purpose: one transport can serve several APIs, and one API can be reached through different transports.

### Default query parameters

`Client(host, defaultQueryParams = map)` (or `Configuration.builder().defaultQueryParams(map)`) sets query parameters once for every request, for example a tenant or an API version. A value is a string, a number, a boolean or a list of them, and a parameter the call sends itself under the same name wins. Like a default header it goes to every URL the client calls, and never to the OAuth2 token endpoint or the OpenID Connect discovery document.

### Versioning

The version of this package is `2.4.1`. It is the version the generator was given and is not derived from the API document, so raise it when you generate from a changed document. The package follows semantic versioning: the clients, the options, the models and the errors are its public API. The oldest supported runtime is under Requirements, and it moves up when that release reaches its end of life.

## Development

The package has a `Makefile` with a target for each step below.

### Build

```bash
gradle build
```

### Test

```bash
gradle test
```

### Format and lint

The SDK ships with two configured tools:

- **ktlint** — formatter / style enforcer (`org.jlleitschuh.gradle.ktlint`)
- **detekt** — linter + static analyser with the `detekt-formatting`
  and `detekt-rules-libraries` rulesets enabled

Run them together:

```bash
gradle ktlintCheck detekt
```

To auto-fix formatting issues:

```bash
gradle ktlintFormat
```

### Dependency audit

The package has no `audit` target, because the toolchain has no audit command of its own. Use the dependency alerts of your repository host.

### Package

- Group: `com.example.petstore`
- Artifact: `petstore-client`
- Version: `2.4.1`

## Platform notes

**Ambient proxy settings.**

`TransportOptions.builder().proxy(...)` is the way to configure a proxy, but it is not the
only source on the JVM: when no proxy is configured, the Ktor CIO engine asks the JVM's
default `ProxySelector`, so `http.proxyHost` and the system proxy settings apply. The engine
offers no way to ask for a direct connection, so the SDKs' rule that ambient proxy settings
are ignored cannot hold here; set a `ProxySelector` of your own if you need to override it.

**Android.**

The SDK runs on Android 8.0 (API level 26) and newer; add the dependency as in any Gradle
project, and the `INTERNET` permission to the manifest. Older versions lack `java.time`.
The jar ships its own rules for R8 and ProGuard in `META-INF/proguard`, which the Android
Gradle plugin applies to a minified build, so an app needs no keep rule for the SDK.

## Caveats

### Decimal precision

`format: number` / `format: decimal` fields are typed as
`java.math.BigDecimal` and serialized through a precision-preserving
serializer that round-trips the JSON number as a string, so exact
decimal values survive deserialization unchanged — unlike languages
that decode JSON numbers into a binary `float64`. You can safely do
arithmetic on prices, balances, and other money-typed fields using
`BigDecimal`'s exact operators.

The IEEE-754 binary types are a different story: `format: float` and
`format: double` map to Kotlin's `Float` / `Double`, which **cannot**
represent every decimal fraction exactly (`0.1 + 0.2` is
`0.30000000000000004`). Do not use a `double`/`float`-typed field for
money. If a monetary value is typed as `format: double` in the spec,
read it from the raw response body and parse it into a `BigDecimal`
yourself.

`format: int64` is unaffected — Kotlin's `Long` natively represents the
full 64-bit range without precision loss.

### Optional and nullable

A property that is optional and a property that is nullable are both a nullable type (`T?`), so a missing key and an explicit `null` read the same once decoded, and neither is written back. A property that is required and nullable must be present when decoding and is always written, as `null` when it has no value. A required nullable query parameter is kept the same way: when its value is `null` the key is still sent, with an empty value (`?key=`).

A JSON `PATCH` body keeps an absent key, a null and a value apart, so a partial update can leave a property as it is or clear it. A property that is optional and nullable is left out of such a body until it is set, and a null one is written as `null`. No schema default is sent for the caller. Such a property is a `PatchValue<T>`: `PatchValue.absent()` is its default, `PatchValue.ofNull()` clears it and `PatchValue.of(value)` sets it.

### Unknown enum values and discriminators

An enum value the document does not list, and a discriminator value that maps to no schema, fail loudly with `SerializationException` when a response is decoded. They are never replaced by a default or kept as a raw value, so generate the SDK again when the API adds a value.

### Response headers

Every line of a header the server repeats is kept as its own value, in the order received, and nothing is joined. Names match without regard to case. `get(name)` returns the first value and `getAll(name)` returns every value, so a `Set-Cookie` whose `Expires` contains a comma comes back intact.

### Schema constraints

The constraints `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`,
`multipleOf`, `minItems` and `maxItems` are validated by the server, not by
this SDK. The generated models are kotlinx.serialization data classes: their
model layer checks only the JSON type of each field (an integer must be an
in-range integer, a string must be a string, a required field must be
present), so a value that breaks one of these constraints is sent as given and
the server decides. The server is the authoritative validator; if you want a
fast failure before the network round trip, plug in a JSON Schema validator.

A `uniqueItems` array is held in a `Set` (a `LinkedHashSet`) and written in a
defined order, whatever order its members were added in: strings in code point
order and numbers in numeric order, so equal sets always give the same bytes.
Do not rely on the order of any other kind of member.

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

`mutualTLS` security schemes produce no authenticator. Configure the client certificate on your own Ktor `HttpClient` and pass it as described under Custom HTTP client.

### Conditional-required validation (`dependentRequired` / `dependentSchemas`)

JSON Schema 2019-09 keywords for "if field X is present, field Y is
also required" are **not enforced** by this SDK. No mainstream
OpenAPI client codegen implements them. The server is the authoritative
validator; if you want client-side checking, plug in a JSON Schema
validator library for your language.

### SOCKS proxies

`TransportOptions.builder().proxy(...)` accepts only `http://` and `https://` URLs.
Passing a `socks://`, `socks4://`, or `socks5://` scheme is rejected
at construction time with a clear error. SOCKS support would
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
