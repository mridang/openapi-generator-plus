# Swagger Petstore - OpenAPI 3.0 SDK

Auto-generated Python SDK client for the Swagger Petstore - OpenAPI 3.0 API.

## API information

Pets, owners and orders for integration tests

- **Contact:** Petstore API support
- **Contact email:** support@example.com
- **Contact URL:** https://example.com/support
- **License:** Apache 2.0 (https://spdx.org/licenses/Apache-2.0.html)
- **Terms of service:** https://example.com/terms

## Requirements

- Python 3.10+
- `pip`

## Installation

```bash
pip install petstore-client
```

## Usage

```python statements
import asyncio
import os

from petstore_client.client import Client

async def main() -> None:
    host = os.environ["SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL"]
    token = os.environ["SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"]
    with Client.with_token(host, token) as client:
        result = await client.documents.search_documents()
        print(result)
        
asyncio.run(main())
```

See [SKILLS.md](SKILLS.md) for authentication, errors, transport options and a worked example.

### Raw responses

Every operation has a `<operation>_with_http_info` variant returning an `ApiResult` with `status_code`, `headers` (a read-only copy), `raw_body` and the typed `data`.
An operation whose success response declares headers also has a `<Operation>ResponseHeaders` type; `<Operation>ResponseHeaders.from_headers(result.headers)` reads them in their declared types. A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type, where the status is the code (404), Client for 4XX, Server for 5XX or Default, read the same way from the error's response headers.

### Timeouts

`TransportOptions.builder().timeout(5000)` sets one end-to-end budget in milliseconds for the whole call: the connection, every redirect, every retry and the response body. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms, and `None` waits indefinitely.

`TransportOptions.builder().max_response_bytes(n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Automatic retries

A request that fails with a transient error is retried by the SDK. `TransportOptions.builder().max_retries(n)` sets how many times (default 2, so up to three attempts); `max_retries(0)` disables retrying.

```python file
from petstore_client.transport_options import TransportOptions

def make_transport() -> TransportOptions:
    return TransportOptions.builder().max_retries(4).build()
```

A request is retried after a network error that happened before a response arrived, and after a 408, 409, 429 or 5xx response (not 501). The wait starts at 0.5 s, doubles up to 8 s and is shortened by up to 25% at random; a `Retry-After` header (seconds or an HTTP date, at most 60 s) replaces it. A `Retry-After-Ms` header (milliseconds, at most 60 seconds) is read before it, and an `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. Retries never extend the request timeout: when the next wait would outlast what is left of it, the last failure is reported, and a timeout itself is not retried. A single-use `BodySource`, or a multipart body with a single-use file part, is never retried, and every retry is a new request with freshly built authentication headers.

`should_retry` in the per-call options decides for one call. It is given the failed attempt (a `RetryInfo`) and whether the SDK would send it again, and its answer replaces that decision: `False` stops, `True` retries a status or a dropped connection the SDK would not retry. It is asked only while a retry is still possible, so `max_retries`, the timeout and a single-use body keep their limits, and it is not asked after a timeout or for a 401, which the credential renewal answers. An error it raises ends the call. An operation whose document turns retries off (`x-fern-retries` with `disabled: true`) is sent once, whatever the options say.

The `clock` argument of the client's constructor injects the clock the SDK reads time from and waits on: an object with `now()`, `monotonic()`, `sleep(seconds)` and `asleep(seconds)` (by default `SystemClock`). It supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. `TransportOptions.builder().jitter(False)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Idempotency key

Name an idempotency header in the transport options and the SDK adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call and every retry sends the same value. A key you send yourself, in the default or the per-call headers, is kept and repeated the same way.

```python statements
from petstore_client import TransportOptions

transport = TransportOptions.builder().idempotency_header("Idempotency-Key").build()
```

### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again unless a challenge callback gives new credentials, and a call that carries its own `Authorization` header is never sent again.

### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `set_token_listener` hands you after every grant and refresh, and give it to `restore_token` before the first call. `set_token_params` adds parameters such as `audience` to every token request. `revoke_token` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out.

### Step-up authentication

An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks the user to sign in again, with a stronger method or more recently (RFC 9470), and `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the description of the call and a client for the authorization server. When it returns an authenticator, the SDK sends the call once more with those credentials and keeps them for later calls. When it returns nothing, the caller gets the error of the API.

```python file
from typing import Callable, Optional

from petstore_client.auth import AuthenticationChallenge, Authenticator, AuthServerClient, BearerAuthenticator
from petstore_client.call_hook import CallInfo
from petstore_client.client import Client

# Your own sign-in: it sends the user to the authorization server and returns the new access token.
SignIn = Callable[[Optional[str], Optional[int], Optional[str]], str]

def create_step_up_client(host: str, token: str, sign_in: SignIn) -> Client:
    def on_challenge(
        challenge: AuthenticationChallenge, call: CallInfo, auth_server: AuthServerClient
    ) -> Optional[Authenticator]:
        error = challenge.error
        # Any other challenge keeps its error.
        if error not in ("insufficient_user_authentication", "insufficient_scope"):
            return None
        new_token = sign_in(challenge.acr_values, challenge.max_age, challenge.scope)
        return BearerAuthenticator(host, new_token)

    authenticator = BearerAuthenticator(host, token)
    authenticator.set_challenge_callback(on_challenge)
    return Client(authenticator)
```

Calls that meet the same challenge at the same time wait for one run of the callback and share its answer, and the time it takes does not count against the timeout of the call. An error it raises reaches the caller. A call is sent again once at most, and never when its body can be sent only once or when it carries its own `Authorization` header. When the API later refuses the new credentials with 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not use the client it answers for.

### Client-initiated backchannel authentication (CIBA)

With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback is enough to build one. The callback below asks the authorization server to contact the user, then polls the token endpoint at the pace the server sets and returns the new token. Set it on the authenticator as in the section above. The client it is given posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test can replace the wait.

```python file
from typing import Optional

from petstore_client.auth import (
    AuthenticationChallenge,
    Authenticator,
    AuthServerClient,
    BearerAuthenticator,
    ChallengeCallback,
)
from petstore_client.call_hook import CallInfo
from petstore_client.errors import OAuth2ServerException

def backchannel_sign_in(
    host: str, backchannel_url: str, token_url: str, client_id: str, client_secret: str, login_hint: str
) -> ChallengeCallback:
    def on_challenge(
        challenge: AuthenticationChallenge, call: CallInfo, auth_server: AuthServerClient
    ) -> Optional[Authenticator]:
        # Any other challenge keeps its error.
        if challenge.error != "insufficient_user_authentication":
            return None

        # Ask the authorization server to contact the user.
        request = {
            "client_id": client_id,
            "client_secret": client_secret,
            "login_hint": login_hint,
            "scope": "openid",
            "binding_message": f"Approve {call.operation_id}",
        }
        if challenge.acr_values is not None:
            request["acr_values"] = challenge.acr_values
        started = auth_server.post_form(backchannel_url, request)

        # Poll the token endpoint until the user has answered.
        poll = {
            "grant_type": "urn:openid:params:grant-type:ciba",
            "auth_req_id": started["auth_req_id"],
            "client_id": client_id,
            "client_secret": client_secret,
        }
        interval = started.get("interval", 5)
        while True:
            call.clock.sleep(interval)
            try:
                token = auth_server.post_form(token_url, poll)
                return BearerAuthenticator(host, token["access_token"])
            except OAuth2ServerException as refusal:
                code = refusal.code
                if code == "slow_down":
                    # The server asks for five more seconds between two polls.
                    interval += 5
                elif code == "expired_token":
                    # The user did not answer in time, so the caller gets the error of the API.
                    return None
                elif code != "authorization_pending":
                    # Any other refusal, such as access_denied, reaches the caller.
                    raise

    return on_challenge
```

### Request id

The SDK sends no request id by default. `TransportOptions.builder().inject_request_id(True)` adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

### Cancellation

Cancelling the asyncio task that awaits an operation aborts that request
itself: its socket is shut down and the connection dropped, instead of the
call running on in a worker thread. A `CancellationToken` set with
`TransportOptions.builder().cancellation_token(token)` does the same for every
call of the client: `token.cancel()` aborts the calls in flight and refuses the
later ones with a `RuntimeError` ("The call was cancelled"). It covers a
streamed body for its whole life: cancelling it while the body is open aborts
the connection, and the next read raises the same error. To bound how long a
call can take, set the
request timeout on `TransportOptions`; a call that exceeds it fails with
`NetworkTimeoutException`.

### Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns a `ByteStream` instead of the whole body in memory, so a large download never has to fit in memory. The call returns as soon as the response headers arrive, and the body is read as you consume it. A `ByteStream` has the status code, the lower-cased headers and an idempotent `close()` that aborts the connection instead of draining it, so close it when you stop early (`async with`). `read_all()` reads the rest into memory and leaves the stream closed.

```python file
from pathlib import Path

from petstore_client._types import Int64
from petstore_client.client import Client

async def save_to(client: Client, pet_id: Int64, document_id: Int64, target: Path) -> None:
    stream = await client.pet.download_pet_document(pet_id, document_id)
    async with stream:
        print(stream.status_code)
        with target.open('wb') as file:
            async for chunk in stream:
                file.write(chunk)
```

The call `timeout` covers the wait for the response headers and stops there. `idle_timeout` (in `TransportOptions`, default 60 seconds, `0` or `None` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. Retries, redirects, token refresh and the error contract apply up to the headers exactly as for a buffered call; a request is never retried after the first body byte, and a non-2xx status raises the usual typed error with its body read up to 64 KiB and never returns a stream. A connection reset, or a body that ends before its declared `Content-Length`, raises `StreamException`, a `NetworkException` with status 0. `client.close()` cancels the streams that are still open, and their next read raises the closed-client error. A custom transport that does not implement `send_streaming` fails a stream call with `NotImplementedError` naming it, and its buffered calls keep working.

An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of buffering the bytes, so a large upload never has to fit in memory. A `BodySource` is replayable, made with `BodySource.of(bytes)`, `BodySource.of_file(path)` or `BodySource.from_factory(factory)` (a factory that opens a fresh stream each time), or single use, made with `BodySource.once(stream)`. The body is sent as it is read: a known length (bytes, a file, or a length you pass) goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is read again for a retry after a 5xx, a 429 or a network error and for a 307 or 308 redirect. A single-use body is never retried, so the original error is raised unchanged, and a 307 or 308 is refused with `Refusing to replay a streamed request body`; it is never buffered to make a replay possible. The SDK never closes a stream you pass to `once` and closes the streams it opens itself from a file or a factory. It is replayed for a retry or a redirect only when every file part is replayable, and a single-use file part makes the whole body single use, under the same rules as above. A 401 that refreshes the token follows the same rule, and an event stream request with a single-use body is never reconnected. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered method. It has a `<operation>_stream` method that takes the operation's parameters, its options object and a trailing `StreamOptions`, and returns a `JsonLinesStream[T]` of the schema type or an `SseStream[T]` of `ServerSentEvent[T]` (`id`, `event`, `data`, `retry` and the raw `data` text; `T` is the schema of the `data`, or a string). Iterate it, and close it when you stop early. A JSON Lines line or JSON sequence record that does not decode or is `null`, and a line or event longer than `max_event_bytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

```python file
from petstore_client.client import Client

async def read_feed(client: Client) -> None:
    feed = await client.store.export_order_lines_stream()
    async with feed:
        async for item in feed:
            print(item)
```

```python file
from petstore_client.client import Client

async def watch_feed(client: Client) -> None:
    feed = await client.store.follow_orders_stream()
    async with feed:
        async for event in feed:
            print(event.data)
```

An event stream reconnects when the connection ends, fails or stays silent for the idle timeout: it asks again with fresh headers and `Last-Event-ID`, waits the server's `retry` value or `reconnect_delay` (1 second, doubling to 30 seconds with jitter), and raises the last failure after `max_reconnects` failures in a row without an event (5; 0 for a request with a body; `-1` is unlimited). It never reconnects after a 204, a status other than 408, 429 and 5xx, a response that is not `text/event-stream`, a cancellation or `client.close()`. An event named `error` raises `ApiException` with the response status and the data as its body, and a comment line such as a heartbeat counts as activity for the idle timeout. The generator option `sseTerminator` names a data value (such as `[DONE]`) that ends the stream and is not delivered. `StreamOptions` also takes `idle_timeout` and `last_event_id`.

### Pagination

An operation that returns a list one page at a time has a `<operation>_pages` method next to its plain method. It takes the same parameters in the same order and returns a `Paginator[T, C]`, where `T` is the item type and `C` is the type of the cursor parameter. The method sends no request: the first request goes out when you first read an item or a page, and each next request goes out only when you ask for more, so stopping early sends nothing further and leaves nothing to close. Iterate the paginator with `async for` for the items, or call `pages()` for `Page[T, C]` values with `items`, `next_cursor` and `result`, the same `ApiResult` that the `_with_http_info` variant returns, so the status and headers stay reachable. Iterating again starts again from the starting position.

```python file
from petstore_client.client import Client

async def list_everything(client: Client) -> None:
    paginator = client.pet.list_pet_catalog_pages()
    async for item in paginator:
        print(item)
    async for page in paginator.pages():
        print(len(page.items), page.result.status_code)
```

The cursor you pass to the method is the starting position, and the next cursor of a page resumes the list: pass it as the starting cursor of a new call. The page size and every other parameter, option and header are repeated unchanged on each page request, and each page is an ordinary call with its own retries, timeout, redirects, authentication and redaction. An error on a later page is raised from the read that needed it, after the items of the earlier pages were delivered, and ends the iteration; the SDK never skips a page. A list ends when the next cursor is absent, `None` or empty, and an empty page with a next cursor continues. A page that returns the cursor that was just sent raises `PaginationException`, a direct child of `OpenAPIException`, after its items were delivered, instead of looping. There is no total limit and no collect-all: use `break`.

How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list that is followed by a `Link` header (`rel="next"`, RFC 8288) takes the next URL from the header of each response. A next URL that leaves the scheme, host or port of the client is refused with `PaginationException` and nothing, no credentials either, is sent to it; such a method has no starting cursor, so it cannot resume.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

`TransportOptions.builder().pool_manager(pool)` sends every request through a
`urllib3.PoolManager` you built. The client takes it as an argument as well
(`Client(authenticator, pool_manager=pool)`; `with_token` and
`with_authenticator` take it too). The SDK defaults (timeout, redirect policy,
user agent, request id, default headers) are applied on top of it, and the SDK
never closes it: you own its lifecycle. Combining it with a proxy, a CA bundle
or `verify_ssl(False)` in `TransportOptions` raises `ValueError`, because those
settings belong to the pool manager you built.

### Testing your code

Every API group has an interface (`AdoptionsApiProtocol`) and the client has one (`ClientProtocol`), so a test can replace the SDK with a hand-written fake: no mocking library, no network.

```python file
from typing import cast

from petstore_client import AdoptionsApiProtocol

# Code under test takes the group interface, never the generated class.
def use(api: AdoptionsApiProtocol) -> None:
    pass

# A fake is any object with the operations your code calls; cast it where the interface is expected.
class Fake:
    pass

use(cast(AdoptionsApiProtocol, Fake()))
```

A new operation in the API adds a method to the interface, so a fake that implements the whole interface stops type-checking after you regenerate; give the fake only the operations your code calls and cast it, as above, so only the operation you fake is written.

### Per-call options

Every operation takes an optional `options` argument, an Options object that also carries eight settings for that one call: `timeout` (milliseconds, one end-to-end budget of at least 1), `headers` (they replace a default header of the same name), `max_retries` (at least 0; `0` turns retrying off), `raw_query`, `raw_body`, `omit_headers`, `request_url` (see Request controls) and `should_retry`. `None` keeps the client's setting. `raw_query` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent.

```python file
from petstore_client.api.options import SearchDocumentsOptions
from petstore_client.client import Client

async def call(client: Client) -> object:
    return await client.documents.search_documents(options=SearchDocumentsOptions(timeout=2000, max_retries=0))
```

A custom `ApiClient` owns its own timeout, so only the headers, the retry budget, the raw query and the raw body reach it.

### Undocumented fields and endpoints

Send a field the document does not declare with `raw_body` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `credential_origins` allows other origins for one call.

```python file
from petstore_client.api.options import SearchDocumentsOptions
from petstore_client.client import Client

async def call(client: Client) -> object:
    return await client.documents.search_documents(options=SearchDocumentsOptions(raw_body={'nickname': 'Rex'}))
```

```python file
from petstore_client import Client, RequestOptions

async def call(client: Client) -> object:
    result = await client.request('POST', '/items/7/label', query={'dryRun': True}, body={'label': 'north'}, options=RequestOptions(timeout=2000))
    return result.data
```

### Request controls

- **Leave out a default header.** `omit_headers=['X-Team']` in the per-call options sends one call as if neither the configuration nor the transport options held a default header of that name, in any case. A header you set on the call itself, and the credential, are still sent.
- **Call a URL the server returned.** `request_url=url` in the per-call options runs an operation against an absolute `http` or `https` URL, such as a saved link or a delta link, and still returns its typed result. The URL takes the place of the base URL, the path and the documented query, so the path and query arguments of that call are not sent. The credential is sent only to the origin (scheme, host and port) of the base URL; your default headers are sent wherever the call goes. On a `..._pages` method the URL is the first page.
- **Build a request without sending it.** Every operation has an `..._as_request` variant that returns a `BuiltRequest` with `method`, `url`, `headers` and `body`, for a batch or a sender of your own. It holds the credential, so do not log its headers. Nothing is sent, and the call hook is not called.
- **Read any response as a stream.** Every operation that returns a decoded body has a `..._with_streaming_response` variant that returns a `ByteStream` as soon as the headers arrive, with the body unread and undecoded. Close it when you are done.
- **Name an uploaded file.** `BodySource.of_file('scan.pdf').with_filename('invoice.pdf').with_content_type('application/pdf')` sets the filename and the media type of a multipart file part. Without them the part is sent under the name of its field.
- **Number the attempts.** `TransportOptions.builder().attempt_header('X-Attempt-Number')` sends the number of the attempt on every send, `1` for the first, so a server can tell a retry from a first attempt. It is off by default.
- **Compress request bodies.** `TransportOptions.builder().compress_requests(True)` sends JSON, form and text bodies gzipped. Streamed and multipart bodies are sent as they are, and a body that a server refuses with 415 is sent once more uncompressed. It is off by default.

### Hooks and telemetry

One optional hook runs around every operation call. It can edit the request headers before the send and observe the status or the error afterwards, and it does nothing when none is set. It runs once per call, however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `with_http_info` variant alike, and also when you supply your own transport.

```python file
from petstore_client import CallInfo, CallOutcome, Client

class TimingHook:
    def start(self, info: CallInfo, headers: dict[str, str]):
        headers['X-Caller'] = 'billing'

        class Observer:
            def finish(self, outcome: CallOutcome) -> None:
                print(info.operation_id, outcome.status_code, outcome.duration.total_seconds())

        return Observer()

client = Client.with_token("https://api.example.com", "your-token", call_hook=TimingHook())
```

`start(info, headers)` runs after the headers are final (defaults, operation headers, per-call headers, authentication, cookies and the propagated trace context), so it can read and replace any of them; reuse the spelling a header already has. A header it sets is on every send of the call. `info` carries `operation_id` (as written in the spec), `method`, `url_template`, `url` (without query string and fragment), `server_address` and `clock`, the clock the client was built with. It returns the observer to call when the call ends, or `None`. `finish(outcome)` runs exactly once on every way the call can end, with `status_code` (`0` when no response arrived), the lower-cased response `headers` (`None` when no response arrived), the `error` the caller receives (`None` on success) and `duration`, the time from the start of the call to its end, on the client's clock. A hook that times a call reads `duration`; a hook that needs the start reads `info.clock` when the call starts. An error raised by `start` reaches the caller unchanged, nothing is sent and `finish` is not called; an error raised by `finish` is swallowed. The hook never changes the result or the error of the call. Combine several hooks with `chain(first, second)`: they start in the order given and finish in the reverse order. `start` and `finish` are plain functions called on the event loop, so they must not block.

`OpenTelemetryCallHook` is the hook that records one span, one request count and one duration histogram per call with the OpenTelemetry API. Install `petstore-client[opentelemetry]` (the SDK itself does not need it), then pass `OpenTelemetryCallHook()` for the global providers or `OpenTelemetryCallHook(tracer_provider, meter_provider)` for your own.

```python statements
from petstore_client import Client
from petstore_client.opentelemetry_call_hook import OpenTelemetryCallHook

client = Client.with_token("https://api.example.com", "your-token", call_hook=OpenTelemetryCallHook())
```

The span is named with the operation id, has kind client and carries `http.request.method`, `url.template`, `server.address`, `http.response.status_code` (only when a response arrived) and `error.type` (only on failure: the status code for a status of 400 or more, otherwise `timeout`, `network_error`, `serialization_error`, `cancelled` or `_OTHER`). The counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`, the outcome's `duration`) carry the same attributes; the histogram's own count equals the request count. The instrumentation scope is the published package name and the SDK version. The hook writes `traceparent` itself, so it names the client span as its parent. No attribute carries a query string, a header value or a credential.

#### Retry notifications

The observer a hook returns can also take a retry notification. It is called before each wait with the number of the attempt that failed, the wait, the status code (0 when no response arrived) and the error. The number of attempts of a call is one more than the number of notifications.

```python file
from petstore_client import CallInfo, CallOutcome, RetryInfo, RetryObserver

class RetryLoggingHook:
    def start(self, info: CallInfo, headers: dict[str, str]) -> RetryObserver:
        class Observer:
            def retry(self, info: RetryInfo) -> None:
                seconds = info.delay.total_seconds()
                print(f"attempt {info.attempt} failed with {info.status_code}, next in {seconds:.1f} s")

            def finish(self, outcome: CallOutcome) -> None:
                pass

        return Observer()
```

### Operation metadata

Every operation carries what the specification says about it: the operation id, the HTTP method, the path template, the tags, the summary, the deprecated flag, the security requirements (the schemes and scopes of each alternative) and the vendor extensions (`x-...`), each value as JSON text.

- **Call hook.** The call information that a hook is told holds these values: `operation_id`, `method`, `url_template`, `tags`, `summary`, `deprecated`, `security` and `extensions`.
- **Documentation.** The documentation comment of every operation method shows its tags, deprecation, security and extensions.
- **Annotation.** Every operation method carries `__operation__` with the same values, readable with reflection.

To refuse the calls of operations with a tag such as `unsafe`, add a hook that raises when the call starts. Nothing is sent, and the caller receives the error.

```python file
from petstore_client import CallInfo, Client

class RefuseUnsafe:
    def start(self, info: CallInfo, headers: dict[str, str]) -> None:
        if "unsafe" in info.tags:
            raise RuntimeError(f"{info.operation_id} is tagged unsafe")

client = Client.with_token("https://api.example.com", "your-token", call_hook=RefuseUnsafe())
```

To read the annotation:

```python statements
from petstore_client import Client

client = Client.with_token("https://api.example.com", "your-token")
api = client.documents
for name in dir(api):
    operation = getattr(getattr(api, name), "__operation__", None)
    if operation is not None:
        print(operation.operation_id, ",".join(operation.tags))
```

### Operations and OAuth scopes

Each operation is listed with the OAuth scopes its security requirement declares. An operation whose accepted schemes name no scope lists none, and sends the scopes the authenticator is configured with.

`REFERENCE.md` has an example of every operation.

| Operation | Method and path | OAuth scopes |
| --- | --- | --- |
| `create_adoption` | `POST /adoptions` | `adoptions:write` of `adoptionAuth` |
| `find_pets_by_status` | `GET /pet/findByStatus` | none |
| `get_adoption` | `GET /adoptions/{adoptionId}` | `adoptions:read` of `adoptionClientAuth` |
| `upload_adoption_contract` | `PUT /adoptions/{adoptionId}/contract` | none |
| `search_documents` | `GET /search/documents` | none |
| `ping_health` | `GET /health/ping` | none |
| `probe_health` | `GET /health/probe/{probe}` | none |
| `acknowledge_notice` | `POST /notices/acknowledgement` | none |
| `attach_notice_image` | `PUT /notices/attachment` | none |
| `add_pet` | `POST /pet` | none |
| `add_pet_label` | `POST /pet/{petId}/label` | none |
| `add_pet_label_form` | `POST /pet/{petId}/label` | none |
| `add_pet_photos` | `POST /pet/{petId}/photos` | none |
| `add_pet_treatment` | `POST /pet/{petId}/treatment` | none |
| `append_pet_note` | `POST /pet/{petId}/notes/append` | none |
| `attach_pet_files` | `POST /pet/{petId}/attachments` | none |
| `attach_pet_image` | `POST /pet/{petId}/images` | none |
| `create_adoption` | `POST /adoptions` | `adoptions:write` of `adoptionAuth` |
| `delete_pet` | `DELETE /pet/{petId}` | `pets:write` of `machineAuth` |
| `download_pet_document` | `GET /pet/{petId}/documents/{documentId}` | none |
| `find_pets_born_on` | `GET /pet/born-on/{bornOn}` | none |
| `find_pets_by_status` | `GET /pet/findByStatus` | none |
| `get_external_pet_info` | `GET /pet/{petId}/external` | none |
| `get_multi_server_pet_info` | `GET /pet/{petId}/multi` | none |
| `get_pet_avatar` | `GET /pet/{petId}/avatar` | none |
| `get_pet_avatar_thumbnail` | `GET /pet/{petId}/avatar/thumbnail` | none |
| `get_pet_by_id` | `GET /pet/{petId}` | none |
| `get_pet_by_name` | `GET /pet/byName/{name}` | none |
| `get_pet_by_note` | `GET /pet/byNote` | none |
| `get_pet_passport` | `GET /pet/{petId}/passport` | none |
| `get_pet_photo` | `GET /pet/{petId}/photos/{photoId}` | none |
| `get_pet_photo_jpeg` | `GET /pet/{petId}/photos/{photoId}` | none |
| `get_pet_photo_png` | `GET /pet/{petId}/photos/{photoId}` | none |
| `get_pet_summary` | `GET /pet/{petId}/summary/{asOf}` | none |
| `get_pet_tag` | `GET /pet/{petId}/tag/{tagName}` | none |
| `get_staging_pet_info` | `GET /pet/{petId}/staging` | none |
| `list_pet_archive` | `GET /pet/archive` | none |
| `list_pet_catalog` | `GET /pet/catalog` | none |
| `list_pet_events` | `GET /pet/events` | none |
| `list_pet_feed` | `GET /pet/feed` | none |
| `list_pet_matches` | `GET /pet/matches` | none |
| `list_pet_next_url` | `GET /pet/next` | none |
| `list_pet_notes` | `GET /pet/notes` | none |
| `list_pet_offsets` | `GET /pet/offsets` | none |
| `list_pet_page_numbers` | `GET /pet/pages` | none |
| `list_pets_after` | `GET /pet/after` | none |
| `post_note` | `POST /notes` | none |
| `post_note_xml` | `POST /notes` | none |
| `read_pet_as_machine` | `GET /pet/{petId}/machine-read` | `pets:read` of `machineAuth` |
| `record_pet_catalog_entry` | `POST /pet/{petId}/catalog-entries` | none |
| `register_pet_webhook` | `POST /pet/{petId}/webhooks` | none |
| `schedule_pet_reminder` | `POST /pet/{petId}/reminder` | none |
| `search_pets_by_owner` | `GET /pet/search` | none |
| `set_pet_avatar` | `PUT /pet/{petId}/avatar` | none |
| `set_pet_avatar_jpeg` | `PUT /pet/{petId}/avatar` | none |
| `set_pet_avatar_png` | `PUT /pet/{petId}/avatar` | none |
| `set_pet_avatar_thumbnail` | `PUT /pet/{petId}/avatar/thumbnail` | none |
| `set_pet_preferences` | `POST /pet/{petId}/preferences` | none |
| `update_pet` | `PUT /pet/{petId}` | none |
| `update_pet_profile` | `PATCH /pet/{petId}/profile` | none |
| `upload_pet_certificate` | `POST /pet/{petId}/certificate` | none |
| `upload_pet_document` | `POST /pet/{petId}/documents` | none |
| `upload_pet_document_octet` | `POST /pet/{petId}/documents` | none |
| `upload_pet_scan` | `PUT /pet/{petId}/scan` | none |
| `get_fallback` | `GET /fallbacks/{fallbackId}` | none |
| `get_member` | `GET /members/{memberId}` | none |
| `get_project` | `GET /projects/{projectId}` | none |
| `get_range` | `GET /ranges/{rangeId}` | none |
| `get_upstream` | `GET /upstreams/{upstreamId}` | none |
| `take_lock` | `PUT /locks/{lockId}` | none |
| `audit_shelves` | `GET /store/shelf-audit` | none |
| `auditr153` | `GET /store/tickets/audits` | none |
| `count_shelves` | `GET /store/shelf-count` | none |
| `create_account` | `POST /store/account` | none |
| `delete_order` | `DELETE /store/order/{orderId}` | none |
| `export_order_lines` | `GET /store/orders/lines` | none |
| `export_order_parts` | `GET /store/orders/parts` | none |
| `export_orders` | `GET /store/orders/export` | none |
| `export_orders_sequence` | `GET /store/orders/sequence` | none |
| `export_shelves` | `GET /store/shelf-export` | none |
| `follow_orders` | `GET /store/orders/feed` | none |
| `follow_orders` | `GET /store/orders/feed` | none |
| `get_audit_trail` | `GET /store/audit` | none |
| `get_by_swatch` | `GET /store/by-swatch/{pathSwatch}` | none |
| `get_defaults` | `GET /store/defaults` | none |
| `get_department` | `GET /store/department` | none |
| `get_grouped_categories` | `GET /store/grouped-categories` | none |
| `get_inventory` | `GET /store/inventory` | none |
| `get_ledger_entry` | `GET /store/ledgers/{accountId}/{path}` | none |
| `get_matrix` | `GET /store/matrix` | none |
| `get_memo` | `GET /store/memos/{memoId}` | none |
| `get_native_amount` | `GET /store/native-values/amount` | none |
| `get_native_values` | `GET /store/native-values` | none |
| `get_order_by_id` | `GET /store/order/{orderId}` | none |
| `get_order_by_tracking_id` | `GET /store/order/by-tracking/{trackingId}` | none |
| `get_stock_item` | `GET /store/stock-item` | none |
| `get_swatch` | `GET /store/swatch` | none |
| `get_swatch_groups` | `GET /store/swatch-groups` | none |
| `get_timestamp_groups` | `GET /store/timestamp-groups` | none |
| `get_tree` | `GET /store/tree` | none |
| `get_workspace` | `GET /store/workspaces/{quote}` | none |
| `head_memo` | `HEAD /store/memos/{memoId}/revisions` | none |
| `list_native_amounts` | `GET /store/native-values/amounts` | none |
| `lookup_account` | `GET /store/account/lookup` | none |
| `options_memo` | `OPTIONS /store/memos/{memoId}/revisions` | none |
| `patch_memo` | `PATCH /store/memos/{memoId}/revisions` | none |
| `place_order` | `POST /store/order` | none |
| `plan_shelves` | `POST /store/shelf-plan` | none |
| `reserve_stock` | `POST /store/reservation` | none |
| `search_store` | `GET /store/search` | none |
| `submit_allowance` | `POST /store/allowance` | none |
| `submit_ticket` | `POST /store/tickets` | none |
| `submit_ticket_0` | `POST /store/tickets/resubmissions` | none |
| `tickets_settings` | `GET /store/tickets/settings/{ticketCode}` | none |
| `trace_memo` | `TRACE /store/memos/{memoId}/revisions` | none |
| `watch_notices` | `GET /store/notices` | none |
| `watch_order_envelopes` | `GET /store/orders/envelopes` | none |
| `watch_orders` | `GET /store/orders/events` | none |
| `get_current_task` | `GET /tasks/current` | none |

### Security schemes

- `petStoreBearer`: A bearer token from the sign-in flow, sent in the Authorization header. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes */ early, and one that holds \"\"\" triple quotes.

### Credentials

The authorization-code flow uses PKCE (`S256`): `build_authorization_url()` creates the code verifier, keeps it in the authenticator and puts the `code_challenge` on the URL, and `exchange_code()` sends the `code_verifier`. Build the URL and exchange the code on the same authenticator.

The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call request_device_authorization() to get the user code and verification URI to show to the user, then poll_for_token() to wait for the approval.

HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.

A token response whose `token_type` is not `bearer` (any case) raises `OAuth2TokenException`, and an OpenID Connect discovery document whose `issuer` differs from the discovery URL, or whose endpoints are not https (loopback hosts excepted), raises `SerializationException`.

`Client.with_token(host, access_token)` builds a client with a Bearer token. Each credential is resolved once, when the client is built: the argument you pass wins, then the environment variable (`SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL` for the host, `SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN` for the token); an empty value counts as unset. A host or token that cannot be resolved raises `ValueError` there and then, not on the first request. Pass `token_provider=` (a callable returning the current token, run for every request) instead of a static token when the token rotates. 

The authenticator written for each security scheme in the API does the same for its own credentials: the argument you pass wins, then its environment variable, read once when the authenticator is built (an empty variable counts as unset), and a credential found in neither place raises `ValueError` there and then. A bearer scheme also accepts `token_provider=` in place of `token`. The variables are:

| Scheme | Field | Environment variable |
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

Set `envVarPrefix` when generating to change the `SWAGGER_PETSTORE_OPEN_API_3_0` prefix.

### Credentials per security scheme

`Client` takes one optional credential for each security scheme of the API, as a keyword argument named after the scheme: `pet_store_basic`, `admin_basic`, `archive_digest`, `pet_store_bearer`, `service_token`, `api_key_header`, `internal_api_key`, `api_key_query`, `session_cookie`, `api_key`, `machine_auth`, `legacy_auth`, `user_auth`, `browser_auth`, `device_auth`, `adoption_auth`, `pkce_auth`, `adoption_client_auth`, `sso_auth`, `partner_auth`. Each operation uses the credential of the first scheme its spec lists that you configured; there is no per-call override. A single `authenticator` is the default for an operation none of whose schemes you configured, and a call with no matching credential and no default sends none. The base URL comes from the first credential given, `authenticator` first, and a client built with no credential at all raises `ValueError`.

```python file
from petstore_client.client import Client
from petstore_client.auth.pet_store_basic_authenticator import PetStoreBasicAuthenticator

def make_client() -> Client:
    return Client(pet_store_basic=PetStoreBasicAuthenticator("https://api.example.com"))
```

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `ValueError` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you.

### Errors

An API error (`ApiException` and every subclass) carries `status_code`, `response_headers`, `response_body`, `error_body`, and the request it answers: `request_method` and `request_path` (the path without its query string). `str(error)` shows them on a `Request: METHOD /path` line right after the `HTTP status code` line.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

### Operations with several success responses

When an operation declares several 2xx responses with different schemas, it returns a union, and the body is decoded as the schema of the status code the server answered with, never by guessing from its shape. Its `actual_instance` holds the decoded value.

### Models

**Constructing and decoding models.** Constructing a model never validates and never raises on a value: a value that fits its field is coerced as usual (a list given for a set field becomes a set), and one that does not, such as a wrong type, an unknown enum string or a value outside a constraint, is kept exactly as given and sent to the server. Only a required field you leave out raises `TypeError`. Validation happens when a document is decoded, which raises `SerializationException`, and an unknown enum value fails there loudly.

Models are frozen pydantic models: assigning a field raises `pydantic.ValidationError`, and they are hashable (a model that holds a list, map or set is hashed by value), so they work as dict keys and set members. Make a changed copy with `model.copy_with(name="new")`, which takes attribute or wire names and raises `TypeError` naming any attribute the model does not declare; the copy is not validated, and neither is a constructor, so validate a value that comes from outside with `Model.model_validate(...)`.

### Closing the client

`client.close()` closes the client, and closing it twice does nothing more. A `with` block closes it for you. The client is marked closed at once, so a call that starts afterwards fails with `RuntimeError`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes a `urllib3.PoolManager` you supplied.

### Response compression

The client sends an `Accept-Encoding` header naming the codecs it can decode (`gzip` and `deflate` always; `br` and `zstd` when the optional extra is installed with `pip install petstore-client[compression]`) and decodes the body for you. A decoded response drops `content-encoding` and `content-length` from `headers`; a body sent with `Content-Encoding: identity` is passed through untouched.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `TransportOptions.builder().content_decoder('zstd', lambda encoded: zstandard.decompress(encoded))`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Logging

The SDK logs nothing unless you add the logging hook: `Client(authenticator, call_hook=LoggingCallHook())`. It is exported from `petstore_client`. It writes to the logger `petstore_client` of the standard `logging` module, or to one of your own with `LoggingCallHook(logger)`.

A call then writes one `DEBUG` record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one `WARNING` record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). At level 5, below `DEBUG`, it also writes the names of the headers, never their values. The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.request_body_size`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect `logging` to OpenTelemetry in your application.

When `opentelemetry` is installed, the current trace context is sent as `traceparent` and `tracestate` request headers.

### Configuration and transport options

`Configuration` holds what belongs to the API (the base URL and the default headers) and `TransportOptions` holds how bytes travel (proxy, TLS, timeout, retries and redirects). They stay two objects on purpose: one transport can serve several APIs, and one API can be reached through different transports.

`TransportOptions.builder()` sets `timeout` (milliseconds, one end-to-end budget across redirects and retries; `None` or at least 1), `proxy`, `verify_ssl`, `ca_cert_path`, `follow_redirects`, `max_redirects`, `user_agent`, `default_headers`, `inject_request_id`, `max_retries`, `idle_timeout`, `max_response_bytes` and `async_transport`. The proxy is exactly what you configure: `HTTP_PROXY` and `NO_PROXY` are ignored.

### Default query parameters

`Client(authenticator, default_query_params=params)` (or `Configuration.builder().default_query_params(params)`) sets query parameters once for every request, for example a tenant or an API version. A value is a string, a number, a boolean or a list of them, and a parameter the call sends itself under the same name wins. Like a default header it goes to every URL the client calls, and never to the OAuth2 token endpoint or the OpenID Connect discovery document.

### Versioning

The version of this package is `2.4.1`. It is the version the generator was given and is not derived from the API document, so raise it when you generate from a changed document. The package follows semantic versioning: the clients, the options, the models and the errors are its public API. The oldest supported runtime is under Requirements, and it moves up when that release reaches its end of life.

## Development

The package has a `Makefile` with a target for each step below.

```bash
pip install -e . --group dev
```

### Build

```bash
make build
```

### Test

```bash
pytest
```

### Format and lint

```bash
ruff format .
```

```bash
ruff check .
```

```bash
mypy .
```

### Dependency audit

```bash
make audit
```

Fails when a dependency has a known vulnerability (`pip-audit --skip-editable`, every installed distribution).

### Package

- Name: `petstore-client`
- Version: `2.4.1`
- License: Apache-2.0

## Platform notes

**OpenAPI type mapping.** This SDK leans on pydantic 2's native typed surfaces:

| OAS `type` / `format`              | Python type                       |
| ---------------------------------- | --------------------------------- |
| `string`                           | `pydantic.StrictStr`              |
| `integer`, `format: int32`         | `int` (`Int32`, strict and bounded) |
| `integer`                          | `int` (`Int64`, strict and bounded) |
| `number` (no format)               | `decimal.Decimal` (`JsonNumber`)  |
| `number`, `format: float` / `double` | `pydantic.StrictFloat`          |
| `boolean`                          | `pydantic.StrictBool`             |
| `string`, `format: uri`            | URL-validated `str` (round-trips verbatim) |
| `string`, `format: uri-reference`  | `pydantic.StrictStr` (may be relative) |
| `string`, `format: uri-template`   | `pydantic.StrictStr` (RFC 6570)   |
| `string`, `format: password`       | `SecretString`                    |
| `string`, `format: date-time`      | `pydantic.AwareDatetime` (tz-aware) |
| `string`, `format: date`           | `datetime.date`                   |
| `string`, `format: time`           | `datetime.time` (written `HH:MM:SS`, plus `.SSS` only when the millisecond part is non-zero) |
| `string`, `format: duration`       | `datetime.timedelta`              |
| `string`, `format: uuid`           | `uuid.UUID`                       |
| `string`, `format: byte/binary`    | `bytes`                           |

`Strict*` types reject lax coercion (`"1"` → `1`, `1.0` → `1`, etc.),
matching the strict-type-coercion contract of the other SDKs.
`AwareDatetime` rejects naive datetimes — RFC 3339 mandates a timezone
offset.

**Async transport.** By default a call is sent with urllib3 on a worker thread, so the thread
pool of the event loop bounds how many calls run at once. For many calls at the same time,
install the `httpx` extra (`pip install "petstore-client[httpx]"`) and turn on `async_transport`,
which sends on the event loop itself. Everything else of the SDK stays the same.

```python statements
from petstore_client.client import Client
from petstore_client.transport_options import TransportOptions

options = TransportOptions.builder().async_transport(True).build()
client = Client.with_token("https://api.example.com", "my-token", options)
```

A connection belongs to the event loop that opened it, so open and close the client inside that
loop: `with` goes inside the coroutine you pass to `asyncio.run`, not around the call.
`async_transport` cannot be combined with your own `pool_manager`. Token requests of an OAuth
authenticator still use urllib3 on a worker thread.

## Caveats

### Decimal precision

A bare `type: number` (no `format`) maps to `decimal.Decimal`, which
preserves exact decimal representation in Python — safe for in-process
arithmetic on monetary values. On the wire it serializes as an UNQUOTED
JSON number (`1.5`, never the quoted string `"1.5"`) because the spec
types it as a JSON number; the exact decimal digits are written, never
rounded through a binary `float`, and the digits of a response number are
read back exactly. A quoted string is rejected for a `type: number` field. `format: float` and `format: double` map to
`pydantic.StrictFloat`, i.e. Python's native `float`, which is a 64-bit
IEEE-754 binary float. Values such fields carry cannot represent every
decimal fraction exactly: `0.1 + 0.2` in Python is `0.30000000000000004`.

Do not do arithmetic on prices, balances, or other money-typed fields
that the spec declares as `format: float` / `format: double`. If you need
exact decimal arithmetic, model the field as a bare `type: number` so it
deserializes to `decimal.Decimal`, or parse the raw response body yourself
and feed the string into `decimal.Decimal`.

`format: int64` is unaffected — Python's `int` is arbitrary-precision and
represents the full 64-bit range (and beyond) without loss.

### Optional and nullable

A property that is optional and a property that is nullable are both `None`, so a missing key and an explicit `null` read the same once decoded, and neither is written back. A property that is required and nullable must be present when decoding and is always written, as `null` when it has no value. A required nullable query parameter is kept the same way: when its value is `None` the key is still sent, with an empty value (`?key=`).

A JSON `PATCH` body keeps an absent key, a null and a value apart, so a partial update can leave a property as it is or clear it. A property that is optional and nullable is left out of such a body until it is set, and a null one is written as `null`. No schema default is sent for the caller. Such a property is an `Optional[T]`: an argument that is not passed leaves it absent, `None` clears it and a value sets it, and `model_fields_set` tells an absent one from `None`.

### Unknown enum values and discriminators

An enum value the document does not list, and a discriminator value that maps to no schema, fail loudly with `SerializationException` when a response is decoded. They are never replaced by a default or kept as a raw value, so generate the SDK again when the API adds a value.

### Response headers

Every line of a header the server repeats is kept as its own value, in the order received, and nothing is joined. Names match without regard to case. `get(name)` returns the first value and `get_all(name)` returns every value, so a `Set-Cookie` whose `Expires` contains a comma comes back intact.

### Schema constraints

The constraints `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`,
`multipleOf`, `minItems` and `maxItems` are validated by the server. The
generated models do not check them: a response is decoded as the server sent
it, and constructing a model never validates and sends the value you gave. The
only client-side checks are the type checks the models make while decoding
(an `int32` field refuses a value outside the 32-bit range) and the presence of
required properties.
Request parameters outside a model are not checked client-side.

A `uniqueItems` array is held in a `set` and written in a defined order,
whatever order its members were added in: strings in code point order and
numbers in numeric order, so equal sets always give the same bytes. Do not
rely on the order of any other kind of member.

Constraint validation can be turned on with the `validate_constraints` configuration option, which is off by default. The SDK then checks every request body against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of the models it holds before the request is sent, and refuses a body that breaks one with an argument error such as `Invalid request body: label must be at least 2 characters long`. Responses are never checked, and a pattern the regular expression engine cannot compile is not enforced.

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

`mutualTLS` security schemes produce no authenticator. Configure the client certificate on your own `urllib3.PoolManager` and pass it as described under Custom HTTP client.

### Conditional-required validation (`dependentRequired` / `dependentSchemas`)

JSON Schema 2019-09 keywords for "if field X is present, field Y is
also required" are **not enforced** by this SDK. No mainstream
OpenAPI client codegen implements them. The server is the authoritative
validator; if you want client-side checking, plug in a JSON Schema
validator library for your language.

### SOCKS proxies

`TransportOptions.builder().proxy()` accepts only `http://` and `https://` URLs.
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
