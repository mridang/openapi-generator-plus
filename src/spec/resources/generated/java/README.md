# Swagger Petstore - OpenAPI 3.0 SDK

Auto-generated Java SDK client for the Swagger Petstore - OpenAPI 3.0 API.

## API information

Pets, owners and orders for integration tests

- **Contact:** Petstore API support
- **Contact email:** support@example.com
- **Contact URL:** https://example.com/support
- **License:** Apache 2.0 (https://spdx.org/licenses/Apache-2.0.html)
- **Terms of service:** https://example.com/terms

## Requirements

- **Java 21** (LTS) or newer — minimum required JDK to build and run
- **Maven 3.9+** — build tool

## Installation

Add the dependency to your `pom.xml`:

```xml
<dependency>
    <groupId>com.example.petstore</groupId>
    <artifactId>petstore-client</artifactId>
    <version>2.4.1</version>
</dependency>
```

## Usage

```java statements
import com.example.petstore.Client;

String host = System.getenv("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL");
if (host == null) {
    throw new IllegalStateException("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL is not set");
}
String token = System.getenv("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN");
if (token == null) {
    throw new IllegalStateException("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN is not set");
}
try (Client client = Client.withToken(host, token)) {
    var result = client.documents.searchDocuments();
    System.out.println(result);
}
```

Errors derive
from `ApiException`; `NetworkException` and `NetworkTimeoutException` mean no
HTTP response arrived, and `TooManyRequestsException` is HTTP 429. See
[SKILLS.md](SKILLS.md) for authentication, servers and error handling.

### Raw responses

Every operation has a `...WithHttpInfo` variant returning an `ApiResult<T>`
with `statusCode()`, `data()`, `rawBody()` and `headers()`. It is the way to read a response
header: `headers().firstValue(name)` returns the first value as an `Optional<String>`, and
`headers().allValues(name)` returns every value of a repeated header, each kept as its own value. Nothing
is joined, so a `Set-Cookie` whose `Expires` contains a comma comes back intact; names match without case.
An operation whose success response declares headers also has a `<Operation>ResponseHeaders` type;
`<Operation>ResponseHeaders.from(result.headers())` reads them in their declared types. A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type, where the status is the code (404), Client for 4XX, Server for 5XX or Default, read the same way from the error's response headers.

### Timeouts

`TransportOptions.builder().timeout(5000)` sets one end-to-end budget in milliseconds for the whole call: the connection, every redirect, every retry and the response body. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms, and `null` waits indefinitely.

`TransportOptions.builder().maxResponseBytes(n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Automatic retries

`TransportOptions.builder().maxRetries(n)` sets how many times a failed call is
retried; the default is 2 and `0` turns retries off. A call is retried after a
network error that happened before any response arrived, and after HTTP 408,
409, 429 and 500 to 599 (501 excepted). The wait starts at 0.5 seconds, doubles
up to 8 seconds and is shortened by up to 25% of jitter; a `Retry-After` header
(seconds or an HTTP date, at most 60 seconds) replaces it. A `Retry-After-Ms` header (milliseconds, at most 60 seconds) is read before it, and an `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. Retries share the one
end-to-end `timeout` and never extend it: when the remaining time cannot cover
the wait, the last response or error is returned. A thread interrupt during the
wait raises `CancellationException`. A request whose body is a single-use `BodySource` is never
retried, and every retry is a fresh request with the same headers.

`shouldRetry` in the per-call options decides for one call. It is given the failed attempt (a `RetryInfo`) and whether the SDK would send it again, and its answer replaces that decision: `false` stops, `true` retries a status or a dropped connection the SDK would not retry. It is asked only while a retry is still possible, so `maxRetries`, the timeout and a single-use body keep their limits, and it is not asked after a timeout or for a 401, which the credential renewal answers. An error it throws ends the call. An operation whose document turns retries off (`x-fern-retries` with `disabled: true`) is sent once, whatever the options say.

`TransportOptions.builder().clock(clock)` injects the clock the SDK reads time from and waits on: a `Clock` (by default `SystemClock`) that supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. `TransportOptions.builder().jitter(false)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Idempotency key

Name an idempotency header in the transport options and the SDK adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call and every retry sends the same value. A key you send yourself, in the default or the per-call headers, is kept and repeated the same way. The option is `TransportOptions.builder().idempotencyHeader("Idempotency-Key")`, and it is off by default.

### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again unless a challenge callback gives new credentials, and a call that carries its own `Authorization` header is never sent again.

### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `setTokenListener` hands you after every grant and refresh, and give it to `restoreToken` before the first call. `setTokenParams` adds parameters such as `audience` to every token request. `revokeToken` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out.

### Step-up authentication

An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks the user to sign in again, with a stronger method or more recently (RFC 9470), and `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the description of the call and a client for the authorization server. When it returns an authenticator, the SDK sends the call once more with those credentials and keeps them for later calls. When it returns nothing, the caller gets the error of the API.

```java file
import com.example.petstore.Client;
import com.example.petstore.auth.BearerAuthenticator;

final class StepUp {

    /** Your own sign-in: it sends the user to the authorization server and returns the new access token. */
    interface SignIn {
        String signIn(String acrValues, Integer maxAge, String scope);
    }

    static Client createClient(String host, String token, SignIn signIn) {
        BearerAuthenticator authenticator = new BearerAuthenticator(host, token);
        authenticator.setChallengeCallback((challenge, call, authServer) -> {
            String error = challenge.error();
            // Any other challenge keeps its error.
            if (!"insufficient_user_authentication".equals(error) && !"insufficient_scope".equals(error)) {
                return null;
            }
            String newToken = signIn.signIn(challenge.acrValues(), challenge.maxAge(), challenge.scope());
            return new BearerAuthenticator(host, newToken);
        });
        return Client.withAuthenticator(authenticator);
    }
}
```

Calls that meet the same challenge at the same time wait for one run of the callback and share its answer, and the time it takes does not count against the timeout of the call. An error it raises reaches the caller. A call is sent again once at most, and never when its body can be sent only once or when it carries its own `Authorization` header. When the API later refuses the new credentials with 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not use the client it answers for.

### Client-initiated backchannel authentication (CIBA)

With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback is enough to build one. The callback below asks the authorization server to contact the user, then polls the token endpoint at the pace the server sets and returns the new token. Set it on the authenticator as in the section above. The client it is given posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test can replace the wait.

```java file
import com.example.petstore.auth.BearerAuthenticator;
import com.example.petstore.auth.ChallengeCallback;
import com.example.petstore.errors.OAuth2ServerException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

final class BackchannelSignIn {

    static ChallengeCallback callback(
            String host, String backchannelUrl, String tokenUrl, String clientId, String clientSecret, String loginHint) {
        return (challenge, call, authServer) -> {
            // Any other challenge keeps its error.
            if (!"insufficient_user_authentication".equals(challenge.error())) {
                return null;
            }

            // Ask the authorization server to contact the user.
            Map<String, String> request = new HashMap<>();
            request.put("client_id", clientId);
            request.put("client_secret", clientSecret);
            request.put("login_hint", loginHint);
            request.put("scope", "openid");
            request.put("binding_message", "Approve " + call.operationId());
            if (challenge.acrValues() != null) {
                request.put("acr_values", challenge.acrValues());
            }
            Map<String, Object> started = authServer.postForm(backchannelUrl, request);

            // Poll the token endpoint until the user has answered.
            Map<String, String> poll = new HashMap<>();
            poll.put("grant_type", "urn:openid:params:grant-type:ciba");
            poll.put("auth_req_id", String.valueOf(started.get("auth_req_id")));
            poll.put("client_id", clientId);
            poll.put("client_secret", clientSecret);
            int interval = started.get("interval") instanceof Number seconds ? seconds.intValue() : 5;
            while (true) {
                call.clock().sleep(Duration.ofSeconds(interval));
                try {
                    Map<String, Object> token = authServer.postForm(tokenUrl, poll);
                    return new BearerAuthenticator(host, String.valueOf(token.get("access_token")));
                } catch (OAuth2ServerException refusal) {
                    String code = refusal.getCode();
                    if ("slow_down".equals(code)) {
                        // The server asks for five more seconds between two polls.
                        interval += 5;
                    } else if ("expired_token".equals(code)) {
                        // The user did not answer in time, so the caller gets the error of the API.
                        return null;
                    } else if (!"authorization_pending".equals(code)) {
                        // Any other refusal, such as access_denied, reaches the caller.
                        throw refusal;
                    }
                }
            }
        };
    }
}
```

### Request id

The SDK sends no request id by default. `TransportOptions.builder().injectRequestId(true)` adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

### Cancellation

Interrupt the calling thread (`Future.cancel(true)`, an executor shutdown, or
`Thread.interrupt()`). The call throws `java.util.concurrent.CancellationException`,
with the `InterruptedException` as its cause and the thread's interrupt flag
restored. It is never reported as `NetworkTimeoutException`. A `CancellationToken`
set with `TransportOptions.builder().cancellationToken(token)` cancels every call
of the client: `token.cancel()` interrupts the calls in flight and refuses the
later ones with the same exception ("The call was cancelled"). It covers a
streamed body for its whole life: cancelling it while the body is open aborts the
connection, and the next read raises the same error. To bound a call by time
instead, set the timeout above.

### Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns a `ByteStream` instead of the whole body in memory, so a large download never has to fit in memory. The call returns as soon as the response headers arrive, and the body is read as you consume it. A `ByteStream` has the status code, the lower-cased headers and an idempotent `close()` that aborts the connection instead of draining it, so close it when you stop early (try-with-resources). `readAllBytes()` reads the rest into memory and leaves the stream closed.

```java file
import com.example.petstore.ByteStream;
import com.example.petstore.Client;
import com.example.petstore.api.options.DownloadPetDocumentOptions;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

class Download {
    static void saveTo(Client client, Long petId, Long documentId, DownloadPetDocumentOptions options, Path target)
            throws IOException {
        try (ByteStream stream = client.pet.downloadPetDocument(petId, documentId, options)) {
            System.out.println(stream.getStatusCode());
            Files.copy(stream, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
```

The call `timeout` covers the wait for the response headers and stops there. `idleTimeout` (in `TransportOptions`, default 60 seconds, `0` or `null` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. Retries, redirects, token refresh and the error contract apply up to the headers exactly as for a buffered call; a request is never retried after the first body byte, and a non-2xx status raises the usual typed error with its body read up to 64 KiB and never returns a stream. A connection reset, or a body that ends before its declared `Content-Length`, raises `StreamException`, a `NetworkException` with status 0. `client.close()` cancels the streams that are still open, and their next read raises the closed-client error. A custom transport that does not implement `sendStreaming` fails a stream call with `UnsupportedOperationException` naming it, and its buffered calls keep working.

An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of buffering the bytes, so a large upload never has to fit in memory. A `BodySource` is replayable, made with `BodySource.of(bytes)`, `BodySource.ofFile(path)` or `BodySource.fromSupplier(factory)` (a factory that opens a fresh stream each time), or single use, made with `BodySource.once(stream)`. The body is sent as it is read: a known length (bytes, a file, or a length you pass) goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is read again for a retry after a 5xx, a 429 or a network error and for a 307 or 308 redirect. A single-use body is never retried, so the original error is raised unchanged, and a 307 or 308 is refused with `Refusing to replay a streamed request body`; it is never buffered to make a replay possible. The SDK never closes a stream you pass to `once` and closes the streams it opens itself from a file or a factory. It is replayed for a retry, a 307 or 308 redirect or a 401 token refresh only when every file part is replayable; a single-use part is never retried, and a redirect that needs the body again raises `Refusing to replay a streamed request body`. A 401 that refreshes the token follows the same rule, and an event stream request with a single-use body is never reconnected. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered method. It has a `<operation>Stream` method that takes the operation's parameters, its options object and a trailing `StreamOptions`, and returns a `JsonLinesStream<T>` of the schema type or an `SseStream<T>` of `ServerSentEvent<T>` (`id`, `event`, `data`, `retry` and the raw `data` text; `T` is the schema of the `data`, or a string). Iterate it, and close it when you stop early. A JSON Lines line or JSON sequence record that does not decode or is `null`, and a line or event longer than `maxEventBytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

```java file
import com.example.petstore.JsonLinesStream;
import com.example.petstore.Client;
import com.example.petstore.models.Order;
import com.example.petstore.api.options.ExportOrderLinesOptions;

class JsonLinesFeed {
    static void read(Client client, ExportOrderLinesOptions options) {
        try (JsonLinesStream<Order> feed = client.store.exportOrderLinesStream(options)) {
            while (feed.hasNext()) {
                System.out.println(feed.next());
            }
        }
    }
}
```

```java file
import com.example.petstore.SseStream;
import com.example.petstore.Client;
import com.example.petstore.models.Order;
import com.example.petstore.api.options.FollowOrdersOptions;

class SseFeed {
    static void read(Client client, FollowOrdersOptions options) {
        try (SseStream<Order> feed = client.store.followOrdersStream(options)) {
            while (feed.hasNext()) {
                System.out.println(feed.next().data());
            }
        }
    }
}
```

An event stream reconnects when the connection ends, fails or stays silent for the idle timeout: it asks again with fresh headers and `Last-Event-ID`, waits the server's `retry` value or `reconnectDelay` (1 second, doubling to 30 seconds with jitter), and raises the last failure after `maxReconnects` failures in a row without an event (5; 0 for a request with a body; `-1` is unlimited). It never reconnects after a 204, a status other than 408, 429 and 5xx, a response that is not `text/event-stream`, a cancellation or `client.close()`. An event named `error` raises `ApiException` with the response status and the data as its body, and a comment line such as a heartbeat counts as activity for the idle timeout. The generator option `sseTerminator` names a data value (such as `[DONE]`) that ends the stream and is not delivered. `StreamOptions` also takes `idleTimeout` and `lastEventId`.

### Pagination

An operation that returns a list one page at a time has a `<operation>Pages` method next to its plain method. It takes the same parameters in the same order and returns a `Paginator<T, C>`, where `T` is the item type and `C` is the type of the cursor parameter. The method sends no request: the first request goes out when you first read an item or a page, and each next request goes out only when you ask for more, so stopping early sends nothing further and leaves nothing to close. Iterate the paginator for the items, call `stream()` for a `Stream<T>`, or call `pages()` for `Page<T, C>` values with `items()`, `nextCursor()` and `result()`, the same `ApiResult` that the `WithHttpInfo` variant returns, so the status and headers stay reachable. Iterating again starts again from the starting position.

```java file
import com.example.petstore.Page;
import com.example.petstore.Paginator;
import com.example.petstore.Client;
import com.example.petstore.models.Pet;
import com.example.petstore.api.options.ListPetCatalogOptions;

class ListEverything {
    static void read(Client client, ListPetCatalogOptions options) {
        Paginator<Pet, String> list = client.pet.listPetCatalogPages(options);
        for (Pet item : list) {
            System.out.println(item);
        }
        for (Page<Pet, String> page : list.pages()) {
            System.out.println(page.items().size() + " items, status " + page.result().statusCode());
        }
    }
}
```

The cursor you pass to the method is the starting position, and the next cursor of a page resumes the list: pass it as the starting cursor of a new call. The page size and every other parameter, option and header are repeated unchanged on each page request, and each page is an ordinary call with its own retries, timeout, redirects, authentication and redaction. An error on a later page is raised from the read that needed it, after the items of the earlier pages were delivered, and ends the iteration; the SDK never skips a page. A list ends when the next cursor is absent, `null` or empty, and an empty page with a next cursor continues. A page that returns the cursor that was just sent raises `PaginationException`, a direct child of `OpenAPIException`, after its items were delivered, instead of looping. There is no total limit and no collect-all: use `Stream.limit`.

How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list that is followed by a `Link` header (`rel="next"`, RFC 8288) takes the next URL from the header of each response. A next URL that leaves the scheme, host or port of the client is refused with `PaginationException` and nothing, no credentials either, is sent to it; such a method has no starting cursor, so it cannot resume.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

`TransportOptions.builder().httpClient(client)` makes the SDK send every
request through your own `java.net.http.HttpClient`. The SDK keeps its request
timeout, user agent and redirect handling on top and never closes the
client; you own its lifecycle. Because the client carries its own proxy and TLS
settings, combining it with `proxy`, `caCertPath` or `verifySsl(false)` fails
at `build()`, as does a client whose redirect policy is not `Redirect.NEVER`.

### Testing your code

Every API group has an interface (`AdoptionsApiInterface`) and the client has one (`ClientInterface`), so a test can replace the SDK with a hand-written fake: no mocking library, no network.

```java file
import com.example.petstore.api.AdoptionsApiInterface;
import com.example.petstore.api.DocumentsApiInterface;
import com.example.petstore.api.HealthApiInterface;
import com.example.petstore.api.NoticesApiInterface;
import com.example.petstore.api.PetApiInterface;
import com.example.petstore.api.ProblemsApiInterface;
import com.example.petstore.api.StoreApiInterface;
import com.example.petstore.api.TasksApiInterface;
import com.example.petstore.ClientInterface;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

final class FakeExample {
    // Code under test takes the group interface, never the generated class.
    static void use(AdoptionsApiInterface api) {}

    // A fake is any implementation of the interface; this one records every call it receives.
    static <T> T fake(Class<T> type, List<String> calls) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[] {type},
                (proxy, method, arguments) -> {
                    calls.add(method.getName());
                    return null;
                }));
    }

    public static void main(String[] args) {
        List<String> calls = new ArrayList<>();
        use(fake(AdoptionsApiInterface.class, calls));

        ClientInterface client = new ClientInterface() {
            @Override
            public AdoptionsApiInterface getAdoptions() {
                return fake(AdoptionsApiInterface.class, calls);
            }

            @Override
            public DocumentsApiInterface getDocuments() {
                return fake(DocumentsApiInterface.class, calls);
            }

            @Override
            public HealthApiInterface getHealth() {
                return fake(HealthApiInterface.class, calls);
            }

            @Override
            public NoticesApiInterface getNotices() {
                return fake(NoticesApiInterface.class, calls);
            }

            @Override
            public PetApiInterface getPet() {
                return fake(PetApiInterface.class, calls);
            }

            @Override
            public ProblemsApiInterface getProblems() {
                return fake(ProblemsApiInterface.class, calls);
            }

            @Override
            public StoreApiInterface getStore() {
                return fake(StoreApiInterface.class, calls);
            }

            @Override
            public TasksApiInterface getTasks() {
                return fake(TasksApiInterface.class, calls);
            }

            @Override
            public void close() {}
        };
        client.close();
        System.out.println(calls);
    }
}
```

A new operation in the API adds a method to the interface, so a fake that implements the whole interface stops compiling after you regenerate; delegate to a base fake or use a proxy like this one, so only the operation you fake is written.

### Per-call options

Every operation takes an optional trailing options object named after it
(`FindItemsOptions` and the like), even an operation that has no query, header,
form or cookie parameter and no security. Besides the operation's own optional
parameters, it accepts eight per-call settings that apply to that one call only:
`timeout(millis)` replaces the transport's end-to-end timeout, `maxRetries(n)`
replaces its retry count (`0` turns retries off), `headers(map)` adds
request headers after the default headers (authentication headers are applied
last and still win), `rawQuery(text)` adds query text, `rawBody(map)` adds body fields,
`omitHeaders(names)` and `requestUrl(url)` are described under Request controls, and
`shouldRetry(callback)` under Automatic retries.
`rawQuery` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent.
Leave the options object out, or pass `null`, to use the client's settings. An options object carries no authenticator: the credential comes
from the client, as described next.

### Undocumented fields and endpoints

Send a field the document does not declare with `rawBody` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `credentialOrigins` allows other origins for one call.

```java file
import com.example.petstore.Client;
import com.example.petstore.models.Adoption;
import com.example.petstore.api.options.CreateAdoptionOptions;
import java.util.Map;

class UndocumentedField {
    static void createAdoptionWithExtraField(Client client, Adoption adoption, CreateAdoptionOptions options) {
        options.rawBody(Map.of("campaign", "spring"));
        client.adoptions.createAdoption(adoption, options);
    }
}
```

```java statements
import com.example.petstore.ApiResult;
import com.example.petstore.Client;
import java.util.List;
import java.util.Map;

try (Client client = Client.withToken("https://api.example.com", "token")) {
    ApiResult<Object> result = client.request(
            "POST",
            "/reports/refresh",
            Map.of("region", List.of("eu", "us")),
            Map.of("X-Trace", "abc123"),
            Map.of("force", true),
            null);
    System.out.println(result.statusCode() + " " + result.data());
}
```

### Request controls

- **Leave out a default header.** `omitHeaders(List.of("X-Team"))` on the options sends one call as if neither the configuration nor the transport options held a default header of that name, in any case. A header you set on the call itself, and the credential, are still sent.
- **Call a URL the server returned.** `requestUrl(url)` on the options runs an operation against an absolute `http` or `https` URL, such as a saved link or a delta link, and still returns its typed result. The URL takes the place of the base URL, the path and the documented query, so the path and query arguments of that call are not sent. The credential is sent only to the origin (scheme, host and port) of the base URL; your default headers are sent wherever the call goes. On a `...Pages` method the URL is the first page.
- **Build a request without sending it.** Every operation has an `...AsRequest` variant that returns a `BuiltRequest` with `method()`, `url()`, `headers()` and `body()`, for a batch or a sender of your own. It holds the credential, so do not log its headers. Nothing is sent, and the call hook is not called.
- **Read any response as a stream.** Every operation that returns a decoded body has a `...WithStreamingResponse` variant that returns a `ByteStream` as soon as the headers arrive, with the body unread and undecoded. Close it when you are done.
- **Name an uploaded file.** `BodySource.ofFile(Path.of("scan.pdf")).withFilename("invoice.pdf").withContentType("application/pdf")` sets the filename and the media type of a multipart file part. Without them the part is sent under the name of its field.
- **Number the attempts.** `TransportOptions.builder().attemptHeader("X-Attempt-Number")` sends the number of the attempt on every send, `1` for the first, so a server can tell a retry from a first attempt. It is off by default.
- **Compress request bodies.** `TransportOptions.builder().compressRequests(true)` sends JSON, form and text bodies gzipped. Streamed and multipart bodies are sent as they are, and a body that a server refuses with 415 is sent once more uncompressed. It is off by default.

### Hooks and telemetry

One optional hook runs around every operation call. It can edit the request headers before the send and observe the status or the error afterwards, and it does nothing when none is set. It runs once per call, however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHttpInfo` variant alike, and also when you supply your own transport.

```java statements
import com.example.petstore.CallHook;
import com.example.petstore.Client;

CallHook hook = (info, headers) -> {
    headers.put("X-Caller", "billing");
    long started = System.nanoTime();
    return outcome -> System.out.println(
            info.operationId() + " " + outcome.statusCode() + " "
                    + (System.nanoTime() - started) / 1_000_000 + " ms");
};
Client client = Client.builder("https://api.example.com")
        .callHook(hook)
        .build();
```

`start(info, headers)` runs after the headers are final (defaults, operation headers, per-call headers, authentication, cookies and the propagated trace context), so it can read and replace any of them; reuse the spelling a header already has. A header it sets is on every send of the call. `info` carries `operationId` (as written in the spec), `method`, `urlTemplate`, `url` (without query string and fragment), `serverAddress` and `clock`, the clock the client was built with. It returns the observer to call when the call ends, or `null`. `finish(outcome)` runs exactly once on every way the call can end, with `statusCode` (`0` when no response arrived), the lower-cased response `headers` (`null` when no response arrived), the `error` the caller receives (`null` on success) and the `duration`, the time from the start of the call to its end, on the client's clock. An error thrown by `start` reaches the caller unchanged, nothing is sent and `finish` is not called; an error thrown by `finish` is swallowed. The hook never changes the result or the error of the call. Combine several hooks with `CallHook.chain(first, second)`: they start in the order given and finish in the reverse order.

`OpenTelemetryCallHook` is the hook that records one span, one request count and one duration histogram per call with the OpenTelemetry API. Add `opentelemetry-api` to your build (the SDK itself does not need it), then pass `OpenTelemetryCallHook.create()` for the global instance or `OpenTelemetryCallHook.create(openTelemetry)` for your own.

```java statements
import com.example.petstore.Client;
import com.example.petstore.OpenTelemetryCallHook;

Client client = Client.builder("https://api.example.com")
        .callHook(OpenTelemetryCallHook.create())
        .build();
```

The span is named with the operation id, has kind client and carries `http.request.method`, `url.template`, `server.address`, `http.response.status_code` (only when a response arrived) and `error.type` (only on failure: the status code for a status of 400 or more, otherwise `timeout`, `network_error`, `serialization_error`, `cancelled` or `_OTHER`). The counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`) carry the same attributes; the histogram's own count equals the request count, and its value is the outcome's `duration` in seconds. The instrumentation scope is the published package name and the SDK version. The hook writes `traceparent` itself, so it names the client span as its parent. No attribute carries a query string, a header value or a credential.

#### Retry notifications

The observer a hook returns can also take a retry notification. It is called before each wait with the number of the attempt that failed, the wait, the status code (0 when no response arrived) and the error. The number of attempts of a call is one more than the number of notifications. In Java it is the method `retry(info)` of `CallObserver`, which does nothing unless you override it; `info` is a `RetryInfo` with `attempt()`, `delay()`, `statusCode()` and `error()`.

### Operation metadata

Every operation carries what the specification says about it: the operation id, the HTTP method, the path template, the tags, the summary, the deprecated flag, the security requirements (the schemes and scopes of each alternative) and the vendor extensions (`x-...`), each value as JSON text.

- **Call hook.** The call information that a hook is told holds these values: `operationId`, `method`, `urlTemplate`, `tags`, `summary`, `deprecated`, `security` and `extensions`.
- **Documentation.** The documentation comment of every operation method shows its tags, deprecation, security and extensions.
- **Annotation.** Every operation method carries `@OperationDetails` with the same values, readable with reflection.

To refuse the calls of operations with a tag such as `unsafe`, add a hook that throws when the call starts. Nothing is sent, and the caller receives the error.

```java statements
import com.example.petstore.CallHook;
import com.example.petstore.Client;

CallHook refuseUnsafe = (info, headers) -> {
    if (info.tags().contains("unsafe")) {
        throw new IllegalStateException(info.operationId() + " is tagged unsafe");
    }
    return null;
};
Client client = Client.builder("https://api.example.com")
        .callHook(refuseUnsafe)
        .build();
```

To read the annotation:

```java statements
import com.example.petstore.Client;
import com.example.petstore.OperationDetails;

Client client = Client.builder("https://api.example.com").build();
for (java.lang.reflect.Method method : client.getAdoptions().getClass().getMethods()) {
    OperationDetails details = method.getAnnotation(OperationDetails.class);
    if (details != null) {
        System.out.println(details.operationId() + " " + String.join(",", details.tags()));
    }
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

The authenticator generated for each security scheme reads a credential you leave
out from an environment variable, once, when the authenticator is built. A value
you pass always wins; a `null` or empty value (and an empty variable) counts as
not set. A credential found in neither place fails the constructor with an
`IllegalArgumentException` that names the variable. A token that rotates comes
from a callback instead: `new BearerAuthenticator(host, () -> currentToken())`
runs it before every request (passing both a token and a callback is refused).
The variables are:

| Scheme | Credential | Variable |
| --- | --- | --- |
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

The prefix `SWAGGER_PETSTORE_OPEN_API_3_0` comes from the `envVarPrefix` generator option, or
the API title when the option is not set. The general `BearerAuthenticator`,
`BasicAuthenticator` and `ApiKeyAuthenticator` classes never read the environment.

### Credentials per security scheme

`Client.builder(host)` takes one optional credential per security scheme,
named after the scheme, so a client can hold several at once:

```java file
import com.example.petstore.Client;
import com.example.petstore.TransportOptions;
import com.example.petstore.auth.PetStoreBasicAuthenticator;
import com.example.petstore.auth.AdminBasicAuthenticator;
import com.example.petstore.auth.ArchiveDigestAuthenticator;
import com.example.petstore.auth.PetStoreBearerAuthenticator;
import com.example.petstore.auth.ServiceTokenAuthenticator;
import com.example.petstore.auth.ApiKeyHeaderAuthenticator;
import com.example.petstore.auth.InternalApiKeyAuthenticator;
import com.example.petstore.auth.ApiKeyQueryAuthenticator;
import com.example.petstore.auth.SessionCookieAuthenticator;
import com.example.petstore.auth.ApiKeySchemeAuthenticator;
import com.example.petstore.auth.oauth.MachineAuthClientCredentialsAuthenticator;
import com.example.petstore.auth.oauth.LegacyAuthPasswordAuthenticator;
import com.example.petstore.auth.oauth.UserAuthAuthorizationCodeAuthenticator;
import com.example.petstore.auth.oauth.BrowserAuthImplicitAuthenticator;
import com.example.petstore.auth.oauth.DeviceAuthDeviceAuthorizationAuthenticator;
import com.example.petstore.auth.oauth.AdoptionAuthAuthorizationCodeAuthenticator;
import com.example.petstore.auth.oauth.PkceAuthAuthorizationCodeAuthenticator;
import com.example.petstore.auth.oauth.AdoptionClientAuthClientCredentialsAuthenticator;
import com.example.petstore.auth.oauth.SsoAuthAuthenticator;
import com.example.petstore.auth.oauth.PartnerAuthClientCredentialsAuthenticator;

class Credentials {
    static Client build(
            PetStoreBasicAuthenticator petStoreBasic,
            AdminBasicAuthenticator adminBasic,
            ArchiveDigestAuthenticator archiveDigest,
            PetStoreBearerAuthenticator petStoreBearer,
            ServiceTokenAuthenticator serviceToken,
            ApiKeyHeaderAuthenticator apiKeyHeader,
            InternalApiKeyAuthenticator internalApiKey,
            ApiKeyQueryAuthenticator apiKeyQuery,
            SessionCookieAuthenticator sessionCookie,
            ApiKeySchemeAuthenticator apiKey,
            MachineAuthClientCredentialsAuthenticator machineAuth,
            LegacyAuthPasswordAuthenticator legacyAuth,
            UserAuthAuthorizationCodeAuthenticator userAuth,
            BrowserAuthImplicitAuthenticator browserAuth,
            DeviceAuthDeviceAuthorizationAuthenticator deviceAuth,
            AdoptionAuthAuthorizationCodeAuthenticator adoptionAuth,
            PkceAuthAuthorizationCodeAuthenticator pkceAuth,
            AdoptionClientAuthClientCredentialsAuthenticator adoptionClientAuth,
            SsoAuthAuthenticator ssoAuth,
            PartnerAuthClientCredentialsAuthenticator partnerAuth,
            TransportOptions transportOptions) {
        return Client.builder("https://api.example.com")
            .petStoreBasic(petStoreBasic)
            .adminBasic(adminBasic)
            .archiveDigest(archiveDigest)
            .petStoreBearer(petStoreBearer)
            .serviceToken(serviceToken)
            .apiKeyHeader(apiKeyHeader)
            .internalApiKey(internalApiKey)
            .apiKeyQuery(apiKeyQuery)
            .sessionCookie(sessionCookie)
            .apiKey(apiKey)
            .machineAuth(machineAuth)
            .legacyAuth(legacyAuth)
            .userAuth(userAuth)
            .browserAuth(browserAuth)
            .deviceAuth(deviceAuth)
            .adoptionAuth(adoptionAuth)
            .pkceAuth(pkceAuth)
            .adoptionClientAuth(adoptionClientAuth)
            .ssoAuth(ssoAuth)
            .partnerAuth(partnerAuth)
            .transportOptions(transportOptions)
            .build();
    }
}
```

Each operation uses the credential of the first scheme in its own security list that
the client holds. When it holds none of them, the operation falls back to the single
authenticator of `new Client(authenticator)` if there is one, and is sent
without a credential otherwise. An operation that declares `security: []` never sends one.
There is no per-call override of the scheme.

The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call requestDeviceAuthorization() to get the user code and verification URI to show to the user, then pollForToken() to wait for the approval.

HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `IllegalArgumentException` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you.

### Errors

A failed call throws a subclass of `ApiException`. Besides `getStatusCode()`,
`getResponseHeaders()` and `getResponseBody()`, it carries `getRequestMethod()`
and `getRequestPath()` (the path without its query string), and `toString()`
renders them on a `Request: GET /items/1` line, so a log line names the call
without the URL's query string, which may hold a credential.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

### Operations with several success responses

When an operation declares several 2xx responses with different schemas, it returns a union, and the body is decoded as the schema of the status code the server answered with, never by guessing from its shape. `isVariant()` tells which schema it holds and `asVariant()` reads it.

### Models

A model's fields are `final`. Build one with `Model.builder()` (or its
constructor when it has required properties) and copy it with one property
changed through `model.toBuilder().property(value).build()`. A required property
that is missing fails when the model is built, whether from code or from JSON.
Collections are copied into unmodifiable ones. A model that accepts extra keys
exposes them read-only through `getAdditionalProperties()` and writes them with
the builder's `putAdditionalProperty`, `putAllAdditionalProperties`,
`removeAdditionalProperty` and `additionalProperties(map)`.

**Unions.** A `oneOf` or `anyOf` model has a typed factory per variant (`Union.ofVariant(v)`)
and, for a variant that is a plain class, `isVariant()` and `asVariant()`
(an `Optional`). An operation with several `2xx` responses decodes the body as
the schema of the status that arrived and returns the union. `match` takes one function per
variant and returns the result of the one that holds, so a variant the document gains later
is a compile error and not a missed case; a union with a variant that is a list or a map has
no `match`.

### Closing the client

`client.close()` closes the client, and closing it twice does nothing more. A `try`-with-resources block closes it for you. The client is marked closed at once, so a call that starts afterwards fails with `IllegalStateException`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes a `java.net.http.HttpClient` you supplied.

### Response compression

Requests advertise `Accept-Encoding: gzip, deflate`, plus `br` and `zstd` when the
optional `org.brotli:dec` and `zstd-jni` dependencies are on the class path. A
compressed body is decoded for you and the returned headers drop `content-encoding`
and `content-length`. Set your own `Accept-Encoding` header to change it.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `TransportOptions.builder().contentDecoder("zstd", encoded -> Zstd.decompress(encoded))`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Logging

The SDK logs nothing unless you add the logging hook: `Client.builder(host).callHook(LoggingCallHook.create()).build()`. It writes to SLF4J: add `org.slf4j:slf4j-api` 2 to your build, or hand it a logger of your own with `LoggingCallHook.create(logger)`.

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warn record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). At trace level it also writes the names of the headers, never their values. The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.requestBodySize()`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `CallHook.chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect SLF4J to OpenTelemetry in your application.

### Configuration and transport options

`Configuration` holds what belongs to the API (the base URL and the default headers) and `TransportOptions` holds how bytes travel (proxy, TLS, timeout, retries and redirects). They stay two objects on purpose: one transport can serve several APIs, and one API can be reached through different transports.

### Default query parameters

`Client.builder(host).defaultQueryParams(map)` (or `Configuration.builder().defaultQueryParams(map)`) sets query parameters once for every request, for example a tenant or an API version. A value is a string, a number, a boolean or a list of them, and a parameter the call sends itself under the same name wins. Like a default header it goes to every URL the client calls, and never to the OAuth2 token endpoint or the OpenID Connect discovery document.

### Versioning

The version of this package is `2.4.1`. It is the version the generator was given and is not derived from the API document, so raise it when you generate from a changed document. The package follows semantic versioning: the clients, the options, the models and the errors are its public API. The oldest supported runtime is under Requirements, and it moves up when that release reaches its end of life.

## Development

The package has a `Makefile` with a target for each step below.

### Build

```bash
mvn compile
```

### Test

```bash
mvn test
```

### Format and lint

The generated project comes pre-wired with the following Maven plugins:

| Tool | Plugin | Invoke |
| --- | --- | --- |
| Formatter | `spotless-maven-plugin` (google-java-format) | `mvn spotless:apply` (write) / `mvn spotless:check` (verify) |
| Linter | `maven-checkstyle-plugin` (bundled `google_checks.xml` plus `checkstyle-suppressions.xml`) | `mvn checkstyle:check` |
| Static analyser | `spotbugs-maven-plugin` | `mvn spotbugs:check` |
| Static analyser (compile-time) | Error Prone + NullAway (via `maven-compiler-plugin`) | `mvn compile` |
| Auto-upgrader | `rewrite-maven-plugin` (`org.openrewrite.java.migrate.UpgradeToJava25` recipe) | `mvn rewrite:run` |

### Dependency audit

The package has no `audit` target, because the toolchain has no audit command of its own. Use the dependency alerts of your repository host.

### Package

- Group: `com.example.petstore`
- Artifact: `petstore-client`
- Version: `2.4.1`

## Platform notes

**GraalVM native image.** This SDK ships GraalVM reflection metadata
(`META-INF/native-image/.../reflect-config.json`) registering every generated
model with its nested Jackson builder, the codecs of its tuples and unions and
its inline enums, so Jackson can (de)serialize the models reflectively in the
native binary. Drop the dependency into a native-image project and build as
usual; no agent run or hand-written `reflect-config` is required for the SDK's
own types. (TLS for the HTTP client still needs `--enable-url-protocols=https`.)
The zstd decoder loads a native library, which a native image cannot load, so
the SDK does not advertise `zstd` there and a zstd-encoded response fails with
an error saying the library is unavailable. The brotli decoder is pure Java and
is found when its jar is on the class path.

## Caveats

### Decimal precision

`format: number` / `format: decimal` fields are typed as
`java.math.BigDecimal` and serialized through a precision-preserving
serializer that round-trips the JSON number as a string, so exact
decimal values survive deserialization unchanged — unlike languages
that decode JSON numbers into a binary `double`. You can safely do
arithmetic on prices, balances, and other money-typed fields using
`BigDecimal`'s exact operators.

The IEEE-754 binary types are a different story: `format: float` and
`format: double` map to Java's `Float` / `Double`, which **cannot**
represent every decimal fraction exactly (`0.1 + 0.2` is
`0.30000000000000004`). Do not use a `double`/`float`-typed field for
money. If a monetary value is typed as `format: double` in the spec,
read it from the raw response body and parse it into a `BigDecimal`
yourself.

`format: int64` is unaffected — Java's `long` natively represents the
full 64-bit range without precision loss.

### Optional and nullable

A property that is optional and a property that is nullable are both `null`, so a missing key and an explicit `null` read the same once decoded, and neither is written back. A property that is required and nullable must be present when decoding and is always written, as `null` when it has no value. A required nullable query parameter is kept the same way: when its value is `null` the key is still sent, with an empty value (`?key=`).

A JSON `PATCH` body keeps an absent key, a null and a value apart, so a partial update can leave a property as it is or clear it. A property that is optional and nullable is left out of such a body until it is set, and a null one is written as `null`. No schema default is sent for the caller. Such a property is a `PatchValue<T>`: a builder method that is not called leaves it absent, one called with `null` clears it and one called with a value sets it.

### Unknown enum values and discriminators

An enum value the document does not list, and a discriminator value that maps to no schema, fail loudly with `SerializationException` when a response is decoded. They are never replaced by a default or kept as a raw value, so generate the SDK again when the API adds a value.

### Response headers

Every line of a header the server repeats is kept as its own value, in the order received, and nothing is joined. Names match without regard to case. `firstValue(name)` returns the first value and `allValues(name)` returns every value, so a `Set-Cookie` whose `Expires` contains a comma comes back intact.

### Schema constraints

The constraints `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`,
`multipleOf`, `minItems` and `maxItems` are validated by the server. The
generated models do not check them: Java has no validation in its model layer
(the models are plain Jackson-bound classes), so a value outside a constraint
is sent as given and rejected by the server. The only client-side checks are
the type checks the models make while decoding and the presence of required
properties. If you want fast-fail validation before the network round trip,
plug in a Bean Validation or JSON Schema library.

A `uniqueItems` array is held in a `java.util.Set` (a `LinkedHashSet`) and
written in a defined order, whatever order its members were added in: strings
in code point order and numbers in numeric order, so equal sets always give
the same bytes. Do not rely on the order of any other kind of member.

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

`mutualTLS` security schemes produce no authenticator. Configure the client certificate on your own `java.net.http.HttpClient` and pass it as described under Custom HTTP client.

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
