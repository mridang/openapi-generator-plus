# Swagger Petstore - OpenAPI 3.0 SDK

Auto-generated Ruby SDK client for the Swagger Petstore - OpenAPI 3.0 API.

## API information

Pets, owners and orders for integration tests

- **Contact:** Petstore API support
- **Contact email:** support@example.com
- **Contact URL:** https://example.com/support
- **License:** Apache 2.0 (https://spdx.org/licenses/Apache-2.0.html)
- **Terms of service:** https://example.com/terms

## Requirements

- Ruby `>= 4.0` (the minimum is an owner decision; older runtimes are not
  supported and rubocop is configured with `TargetRubyVersion: 4.0`).
- Bundler `>= 2.x` (`gem install bundler` if missing).

## Installation

Add the gem to your `Gemfile` and install it with Bundler:

```bash
bundle add petstore_client
```

## Usage

```ruby statements
require 'petstore_client'

host = ENV.fetch('SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL')
token = ENV.fetch('SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN')
client = Petstore::Client::Petstore.with_token(host, token)
begin
  result = client.documents.search_documents
  pp result
ensure
  client.close
end
```

### Raw responses

Every operation has a `<operation>_with_http_info` variant returning an `ApiResult` with `status_code`, `headers` (a frozen `ResponseHeaders` whose names are lower-cased) and `data`. It is the way to read a response header: `result.headers.get('x-revision')` returns the first value of the header, or `nil` when it is absent, and `result.headers.get_fields('set-cookie')` returns every `Set-Cookie` value in order. An operation whose success response declares headers also has a `<Operation>ResponseHeaders` type; `<Operation>ResponseHeaders.from_headers(result.headers)` reads them in their declared types. A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type, where the status is the code (404), Client for 4XX, Server for 5XX or Default, read the same way from the error's response headers.

### Timeouts

`TransportOptions.builder.timeout(5000)` sets one end-to-end budget in milliseconds for the whole call: the connection, every redirect, every retry and the response body. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms, and `nil` waits indefinitely.

`TransportOptions.builder.max_response_bytes(n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Automatic retries

`TransportOptions.builder.max_retries(n)` sets how many times a failed request is sent again (default `2`; `0` turns retries off). A request is retried after a network error that happened before any response, and after a `408`, `409`, `429` or `5xx` (not `501`) response. The wait starts at 0.5 seconds and doubles up to 8 seconds, with up to 25% jitter; a `Retry-After` header (seconds or an HTTP date, at most 60 seconds) is honoured instead. A `Retry-After-Ms` header (milliseconds, at most 60 seconds) is read before it, and an `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. The `timeout` budget is never extended by retries, a TLS failure is not retried, and a single-use `BodySource`, or a multipart body with a single-use file part, is never sent twice. Every retry is a new request: its headers, authentication included, are built again.

`should_retry` in the per-call options decides for one call. It is given the failed attempt (a `RetryInfo`) and whether the SDK would send it again, and its answer replaces that decision: `false` stops, `true` retries a status or a dropped connection the SDK would not retry. It is asked only while a retry is still possible, so `max_retries`, the timeout and a single-use body keep their limits, and it is not asked after a timeout or for a 401, which the credential renewal answers. An error it raises ends the call. An operation whose document turns retries off (`x-fern-retries` with `disabled: true`) is sent once, whatever the options say.

The `clock:` keyword of the client's `new` injects the clock the SDK reads time from and waits on: an object that responds to `now`, `monotonic` and `sleep(seconds)` (by default `SystemClock`). It supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. `TransportOptions.builder.jitter(false)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Idempotency key

Name an idempotency header in the transport options and the SDK adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call and every retry sends the same value. A key you send yourself, in the default or the per-call headers, is kept and repeated the same way. The option is `TransportOptions.builder.idempotency_header('Idempotency-Key')`, and it is off by default.

### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again unless a challenge callback gives new credentials, and a call that carries its own `Authorization` header is never sent again.

### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `token_listener=` hands you after every grant and refresh, and give it to `restore_token` before the first call. `token_params=` adds parameters such as `audience` to every token request. `revoke_token` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out.

### Step-up authentication

An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks the user to sign in again, with a stronger method or more recently (RFC 9470), and `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the description of the call and a client for the authorization server. When it returns an authenticator, the SDK sends the call once more with those credentials and keeps them for later calls. When it returns nothing, the caller gets the error of the API.

```ruby file
require 'petstore_client'

# Your own sign-in: it sends the user to the authorization server and returns the new access token.
def create_step_up_client(host, token, sign_in)
  authenticator = Petstore::Client::Auth::BearerAuthenticator.new(host, token)
  authenticator.challenge_callback = lambda do |challenge, _call, _auth_server|
    error = challenge.error
    # Any other challenge keeps its error.
    next unless %w[insufficient_user_authentication insufficient_scope].include?(error)

    new_token = sign_in.call(challenge.acr_values, challenge.max_age, challenge.scope)
    Petstore::Client::Auth::BearerAuthenticator.new(host, new_token)
  end
  Petstore::Client::Petstore.with_authenticator(authenticator)
end
```

Calls that meet the same challenge at the same time wait for one run of the callback and share its answer, and the time it takes does not count against the timeout of the call. An error it raises reaches the caller. A call is sent again once at most, and never when its body can be sent only once or when it carries its own `Authorization` header. When the API later refuses the new credentials with 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not use the client it answers for.

### Client-initiated backchannel authentication (CIBA)

With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback is enough to build one. The callback below asks the authorization server to contact the user, then polls the token endpoint at the pace the server sets and returns the new token. Set it on the authenticator as in the section above. The client it is given posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test can replace the wait.

```ruby file
require 'petstore_client'

def backchannel_sign_in(host, backchannel_url, token_url, client_id, client_secret, login_hint)
  lambda do |challenge, call, auth_server|
    # Any other challenge keeps its error.
    next unless challenge.error == 'insufficient_user_authentication'

    # Ask the authorization server to contact the user.
    request = {
      'client_id' => client_id,
      'client_secret' => client_secret,
      'login_hint' => login_hint,
      'scope' => 'openid',
      'binding_message' => "Approve #{call.operation_id}"
    }
    request['acr_values'] = challenge.acr_values if challenge.acr_values
    started = auth_server.post_form(backchannel_url, request)

    # Poll the token endpoint until the user has answered.
    poll = {
      'grant_type' => 'urn:openid:params:grant-type:ciba',
      'auth_req_id' => started['auth_req_id'],
      'client_id' => client_id,
      'client_secret' => client_secret
    }
    interval = started.fetch('interval', 5)
    loop do
      call.clock.sleep(interval)
      token = auth_server.post_form(token_url, poll)
      break Petstore::Client::Auth::BearerAuthenticator.new(host, token['access_token'])
    rescue Petstore::Client::Errors::OAuth2ServerException => e
      code = e.code
      case code
      when 'slow_down'
        # The server asks for five more seconds between two polls.
        interval += 5
      when 'expired_token'
        # The user did not answer in time, so the caller gets the error of the API.
        break
      else
        # Any other refusal, such as access_denied, reaches the caller.
        raise unless code == 'authorization_pending'
      end
    end
  end
end
```

### Request id

The SDK sends no request id by default. `TransportOptions.builder.inject_request_id(true)` adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

### Cancellation

Ruby's native mechanisms (`Timeout`, raising into or killing the thread) cancel a call. A `CancellationToken` set with `TransportOptions.builder.cancellation_token(token)` cancels every call of the client: `token.cancel` aborts the calls in flight and refuses the later ones with `Errors::CancelledException` ("The call was cancelled"). It covers a streamed body for its whole life: cancelling it while the body is open aborts the connection, and the next read raises the same error. A call that exceeds the request timeout fails with `NetworkTimeoutException`.

### Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns a `ByteStream` instead of the whole body in memory, so a large download never has to fit in memory. The call returns as soon as the response headers arrive, and the body is read as you consume it. A `ByteStream` has the status code, the response headers (a `ResponseHeaders`) and an idempotent `close` that aborts the connection instead of draining it, so close it when you stop early (`ensure`). `read_all` reads the rest into memory and leaves the stream closed.

```ruby file
require 'petstore_client'

def save_to(client, pet_id, document_id, options, path)
  stream = client.pet.download_pet_document(pet_id, document_id, options)
  puts stream.status_code
  File.open(path, 'wb') { |file| stream.each { |chunk| file.write(chunk) } }
ensure
  stream&.close
end
```

The call `timeout` covers the wait for the response headers and stops there. `idle_timeout` (in `TransportOptions`, default 60 seconds, `0` or `nil` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. Retries, redirects, token refresh and the error contract apply up to the headers exactly as for a buffered call; a request is never retried after the first body byte, and a non-2xx status raises the usual typed error with its body read up to 64 KiB and never returns a stream. A connection reset, or a body that ends before its declared `Content-Length`, raises `StreamException`, a `NetworkException` with status 0. `client.close` cancels the streams that are still open, and their next read raises the closed-client error. A custom transport that does not implement `send_streaming` fails a stream call with `NotImplementedException` naming it, and its buffered calls keep working.

An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of buffering the bytes, so a large upload never has to fit in memory. A `BodySource` is replayable, made with `BodySource.of(bytes)`, `BodySource.of_file(path)` or `BodySource.from_factory(factory)` (a factory that opens a fresh stream each time), or single use, made with `BodySource.once(stream)`. The body is sent as it is read: a known length (bytes, a file, or a length you pass) goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is read again for a retry after a 5xx, a 429 or a network error and for a 307 or 308 redirect. A single-use body is never retried, so the original error is raised unchanged, and a 307 or 308 is refused with `Refusing to replay a streamed request body`; it is never buffered to make a replay possible. The SDK never closes a stream you pass to `once` and closes the streams it opens itself from a file or a factory. It is replayed for a retry or a redirect only when every file part is replayable, and a single-use file part makes the whole body single use, under the same rules as above. A 401 that refreshes the token follows the same rule, and an event stream request with a single-use body is never reconnected. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered method. It has a `<operation>_stream` method that takes the operation's parameters, its options object and a trailing `StreamOptions`, and returns a `JsonLinesStream` of the schema type or an `SseStream` of `ServerSentEvent` (`id`, `event`, `data`, `retry` and the raw `data` text; the `data` is decoded as the schema of the payload, or is a string). Iterate it, and close it when you stop early. A JSON Lines line or JSON sequence record that does not decode or is `null`, and a line or event longer than `max_event_bytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

```ruby file
require 'petstore_client'

def read_feed(client, options)
  feed = client.store.export_order_lines_stream(options)
  feed.each { |item| puts item }
ensure
  feed&.close
end
```

```ruby file
require 'petstore_client'

def read_events(client, options)
  events = client.store.follow_orders_stream(options)
  events.each { |event| puts event.data }
ensure
  events&.close
end
```

An event stream reconnects when the connection ends, fails or stays silent for the idle timeout: it asks again with fresh headers and `Last-Event-ID`, waits the server's `retry` value or `reconnect_delay` (1 second, doubling to 30 seconds with jitter), and raises the last failure after `max_reconnects` failures in a row without an event (5; 0 for a request with a body; `-1` is unlimited). It never reconnects after a 204, a status other than 408, 429 and 5xx, a response that is not `text/event-stream`, a cancellation or `client.close`. An event named `error` raises `ApiException` with the response status and the data as its body, and a comment line such as a heartbeat counts as activity for the idle timeout. The generator option `sseTerminator` names a data value (such as `[DONE]`) that ends the stream and is not delivered. `StreamOptions` also takes `idle_timeout` and `last_event_id`.

### Pagination

An operation that returns a list one page at a time has a `<operation>_pages` method next to its plain method. It takes the same parameters in the same order and returns a `Paginator`, an `Enumerable` of the item type. The method sends no request: the first request goes out when you first read an item or a page, and each next request goes out only when you ask for more, so stopping early sends nothing further and leaves nothing to close. Iterate the paginator for the items, call `items` for an `Enumerator` of items, or call `pages` for an `Enumerator` of `Page` values with `items`, `next_cursor` and `result`, the same `ApiResult` that the `_with_http_info` variant returns, so the status and headers stay reachable. Iterating again starts again from the starting position.

```ruby file
require 'petstore_client'

def read_everything(client, options)
  list = client.pet.list_pet_catalog_pages(options)
  list.each { |item| puts item }
  list.pages.each { |page| puts "#{page.items.size} items, status #{page.result.status_code}" }
end
```

The cursor you pass to the method is the starting position, and the next cursor of a page resumes the list: pass it as the starting cursor of a new call. The page size and every other parameter, option and header are repeated unchanged on each page request, and each page is an ordinary call with its own retries, timeout, redirects, authentication and redaction. An error on a later page is raised from the read that needed it, after the items of the earlier pages were delivered, and ends the iteration; the SDK never skips a page. A list ends when the next cursor is absent, `nil` or empty, and an empty page with a next cursor continues. A page that returns the cursor that was just sent raises `PaginationException`, a direct child of `OpenAPIException`, after its items were delivered, instead of looping. There is no total limit and no collect-all: use `first(n)`.

How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list that is followed by a `Link` header (`rel="next"`, RFC 8288) takes the next URL from the header of each response. A next URL that leaves the scheme, host or port of the client is refused with `PaginationException` and nothing, no credentials either, is sent to it; such a method has no starting cursor, so it cannot resume.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

`TransportOptions.builder.connection(faraday_connection)` supplies your own `Faraday::Connection`. The SDK keeps applying its timeout, user agent, redirect policy and query encoding, and never closes a connection you supplied. The SDK's own connection keeps up to 100 sockets alive between calls through `faraday-net_http_persistent`, closing each after 5 seconds idle. A connection you supply can use any Faraday adapter, and its pool is yours to manage.

### Testing your code

Every API group has an interface (`_AdoptionsApiInterface`, an RBS interface) and the client has one (`_PetstoreInterface`), so a test can replace the SDK with a hand-written fake: no mocking library, no network.

```ruby statements
# A fake is any object that responds to the operations you use; Ruby needs no base class.
fake = Class.new do
  def close; end
end.new

# Code under test takes anything that satisfies the group interface, never the generated class.
use = ->(api) { api }
use.call(fake)
```

A new operation in the API adds a method to the interface, so a fake that must satisfy the whole interface for Steep fails to type-check after you regenerate; fake only the operations your code calls, or delegate the rest to a base fake.

### Per-call options

Every operation takes an optional Options object, which accepts eight members that apply to that call alone: `timeout` (milliseconds, replacing the client's end-to-end timeout), `headers` (sent in addition to the default headers, and replacing a default of the same name), `max_retries` (replacing the client's retry count), `raw_query`, `raw_body`, `omit_headers`, `request_url` (see Request controls) and `should_retry`. `raw_query` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent. A member left `nil` keeps the client's value. A client built with your own `ApiClient` receives the headers and the raw query only. An operation that has no query, header, form or cookie parameter and no security has an Options object that carries only these eight members.

```ruby file
require 'petstore_client'

def search_documents_within_two_seconds(client)
  options = Petstore::Client::Api::Options::SearchDocumentsOptions.new(timeout: 2_000, headers: { 'X-Tenant' => 'a' }, max_retries: 0)
  client.documents.search_documents(options)
end
```

### Undocumented fields and endpoints

Send a field the document does not declare with `raw_body` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `credential_origins` allows other origins for one call.

```ruby file
require 'petstore_client'

def search_documents_with_raw_body(client)
  options = Petstore::Client::Api::Options::SearchDocumentsOptions.new(raw_body: { 'nickname' => 'Rex' })
  client.documents.search_documents(options)
end
```

```ruby statements
require 'petstore_client'

client = Petstore::Client::Petstore.with_token('https://api.example.com', 'token')
options = Petstore::Client::RequestOptions.new(timeout: 5_000, max_retries: 1)
result = client.request('POST', '/items', { 'dry_run' => true }, { 'X-Tenant' => 'a' }, { 'name' => 'Rex' }, options)
puts result.data
```

### Request controls

- **Leave out a default header.** `omit_headers: ['X-Team']` in the per-call options sends one call as if neither the configuration nor the transport options held a default header of that name, in any case. A header you set on the call itself, and the credential, are still sent.
- **Call a URL the server returned.** `request_url: url` in the per-call options runs an operation against an absolute `http` or `https` URL, such as a saved link or a delta link, and still returns its typed result. The URL takes the place of the base URL, the path and the documented query, so the path and query arguments of that call are not sent. The credential is sent only to the origin (scheme, host and port) of the base URL; your default headers are sent wherever the call goes. On a `..._pages` method the URL is the first page.
- **Build a request without sending it.** Every operation has an `..._as_request` variant that returns a `BuiltRequest` with `method`, `url`, `headers` and `body`, for a batch or a sender of your own. It holds the credential, so do not log its headers. Nothing is sent, and the call hook is not called.
- **Read any response as a stream.** Every operation that returns a decoded body has a `..._with_streaming_response` variant that returns a `ByteStream` as soon as the headers arrive, with the body unread and undecoded. Close it when you are done.
- **Name an uploaded file.** `BodySource.of_file('scan.pdf').with_filename('invoice.pdf').with_content_type('application/pdf')` sets the filename and the media type of a multipart file part. Without them the part is sent under the name of its field.
- **Number the attempts.** `TransportOptions.builder.attempt_header('X-Attempt-Number')` sends the number of the attempt on every send, `1` for the first, so a server can tell a retry from a first attempt. It is off by default.
- **Compress request bodies.** `TransportOptions.builder.compress_requests(true)` sends JSON, form and text bodies gzipped. Streamed and multipart bodies are sent as they are, and a body that a server refuses with 415 is sent once more uncompressed. It is off by default.

### Hooks and telemetry

Every operation calls one small, optional hook around the call. The hook can edit the request headers before the request is sent and observe the status or the error afterwards, and without a hook set the call does nothing extra.

A hook is any object that responds to `start(info, headers)`. `info` is a `CallInfo` with `operation_id` (exactly as the spec writes it), `http_method`, `url_template` (the spec path, for example `/items/{id}`), `url` (without query string and fragment) and `server_address` (the host, lower-case, without port or IPv6 brackets) and `clock` (the clock the client was built with). `headers` is the final, mutable set of request headers: defaults, call headers, authentication, cookies and trace context are already in it. `start` returns an observer, an object that responds to `finish(outcome)`, or `nil`. `outcome` is a `CallOutcome` with `status_code` (0 when no response arrived), `headers` (a read-only `ResponseHeaders`, `nil` when no response arrived) and `error` (the very error the caller receives, or `nil`) and `duration` (the time from the start of the call to its end, on the client's clock). Set the hook with `Configuration.builder.call_hook(hook)` or the `call_hook:` keyword of the client, and use `CallHook.chain(first, second)` to run several: they start in the order given and finish in the reverse order.

`start` runs once per operation call, however many times the transport sends the request, and `finish` runs exactly once on every way the call can end. A header the hook sets is on every send of the call, and the fresh credentials of the one replay after a 401 still replace a header of the same name. An error raised by `start` reaches the caller unchanged and nothing is sent. An error raised by `finish` is swallowed. The hook runs above the transport, so it also runs when you supply your own, and it runs inline on the calling thread, so it must not block. Headers are a plain `Hash`: reuse the spelling of an existing name to replace it.

```ruby statements
require 'petstore_client'

tenant_hook = Class.new do
  def start(_info, headers)
    headers['X-Tenant'] = 'a'
    nil
  end
end.new

client = Petstore::Client::Petstore.with_token('https://api.example.com', 'token', call_hook: tenant_hook)
```

**OpenTelemetry.** This SDK ships no OpenTelemetry adapter and the SDK itself depends on no OpenTelemetry gem: the Ruby OpenTelemetry metrics API is not stable yet, so the same hook is shown as a recipe instead. It records one span per call, named with the operation id, of kind client, with `http.request.method`, `url.template`, `server.address`, `http.response.status_code` (only when a response arrived) and `error.type` (the status code as text for a status of 400 or more, otherwise `timeout`, `network_error`, `serialization_error`, `cancelled` or `_OTHER`). It also records the counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`, the call's `duration` in seconds) with the same attributes, under an instrumentation scope named after the gem and carrying its version. It injects the `traceparent` header itself, so the span sent to the server is the client span. Add `opentelemetry-api` and `opentelemetry-metrics-api` to your own `Gemfile`; without an OpenTelemetry SDK it does nothing.

```rb
require 'opentelemetry-api'
require 'opentelemetry-metrics-api'

# A call hook that records one span, one request count and one duration per
# call. It needs the opentelemetry-api and opentelemetry-metrics-api gems, and
# does nothing until you configure an OpenTelemetry SDK or pass providers. The
# duration is the +duration+ of the call outcome, measured on the client's clock,
# so it follows a fake clock in tests.
class TelemetryCallHook
  # Ends the span and records the count and the duration of one call.
  class Observer
    def initialize(span, attributes, count, duration)
      @span = span
      @attributes = attributes
      @count = count
      @duration = duration
    end

    def finish(outcome)
      attributes = @attributes.dup
      attributes['http.response.status_code'] = outcome.status_code if outcome.status_code.positive?
      failure = error_type(outcome)
      attributes['error.type'] = failure if failure
      @span.add_attributes(attributes.slice('http.response.status_code', 'error.type'))
      @span.status = OpenTelemetry::Trace::Status.error if failure
      @span.finish
      @count.add(1, attributes: attributes)
      @duration.record(outcome.duration.to_seconds.to_f, attributes: attributes)
    end

    private

    def error_type(outcome)
      return outcome.status_code.to_s if outcome.status_code >= 400

      case outcome.error
      when nil then nil
      when ::Petstore::Client::Errors::NetworkTimeoutException then 'timeout'
      when ::Petstore::Client::Errors::NetworkException then 'network_error'
      when ::Petstore::Client::Errors::SerializationException then 'serialization_error'
      when ::Petstore::Client::Errors::CancelledException then 'cancelled'
      else '_OTHER'
      end
    end
  end

  def initialize(tracer_provider: OpenTelemetry.tracer_provider, meter_provider: OpenTelemetry.meter_provider,
                 propagator: nil)
    @propagator = propagator
    @tracer = tracer_provider.tracer('petstore_client', ::Petstore::Client::VERSION)
    meter = meter_provider.meter('petstore_client', version: ::Petstore::Client::VERSION)
    @count = meter.create_counter('http.client.request.count', unit: '{request}')
    @duration = meter.create_histogram('http.client.request.duration', unit: 's')
  end

  def start(info, headers)
    attributes = {
      'http.request.method' => info.http_method,
      'url.template' => info.url_template,
      'server.address' => info.server_address
    }
    span = @tracer.start_span(info.operation_id, kind: :client, attributes: attributes)
    (@propagator || OpenTelemetry.propagation).inject(headers, context: OpenTelemetry::Trace.context_with_span(span))
    Observer.new(span, attributes, @count, @duration)
  end
end
```

```rb
client = Petstore::Client::Petstore.with_token('https://api.example.com', 'token', call_hook: TelemetryCallHook.new)
```

#### Retry notifications

The observer a hook returns can also take a retry notification. It is called before each wait with the number of the attempt that failed, the wait, the status code (0 when no response arrived) and the error. The number of attempts of a call is one more than the number of notifications. In Ruby it is the method `retry(info)` of the observer, which is called only when the observer responds to it; `info` is a `RetryInfo` with `attempt`, `delay`, `status_code` and `error`.

### Operation metadata

Every operation carries what the specification says about it: the operation id, the HTTP method, the path template, the tags, the summary, the deprecated flag, the security requirements (the schemes and scopes of each alternative) and the vendor extensions (`x-...`), each value as JSON text.

- **Call hook.** The call information that a hook is told holds these values: `operation_id`, `http_method`, `url_template`, `tags`, `summary`, `deprecated`, `security` and `extensions`.
- **Documentation.** The documentation comment of every operation method shows its tags, deprecation, security and extensions.
- **Annotation.** Ruby cannot carry an annotation on a method, so the metadata is in the call information and the documentation only.

To refuse the calls of operations with a tag such as `unsafe`, add a hook that raises when the call starts. Nothing is sent, and the caller receives the error.

```ruby statements
require 'petstore_client'

refuse_unsafe = Class.new do
  def start(info, _headers)
    raise "#{info.operation_id} is tagged unsafe" if info.tags.include?('unsafe')

    nil
  end
end.new

client = Petstore::Client::Petstore.with_token('https://api.example.com', 'token', call_hook: refuse_unsafe)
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

- `petStoreBearer`: A bearer token from the sign-in flow, sent in the Authorization header. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes */ early, and one that holds """ triple quotes.

### Credentials

A credential comes from the first of: the value you pass to the constructor, for a Bearer token a token provider (`token_provider:`, called for every request), and the environment variable of its security scheme. The variable is read only when neither was passed, once, when the authenticator is built, and an empty variable counts as unset. A client whose required credential is missing is not built: the constructor raises `ArgumentError`.

| Security scheme | Credential | Environment variable |
|---|---|---|
| `adminBasic` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME` |
| `adminBasic` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD` |
| `adoptionAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID` |
| `adoptionAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET` |
| `adoptionAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI` |
| `adoptionClientAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID` |
| `adoptionClientAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET` |
| `apiKeyHeader` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY` |
| `apiKeyQuery` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY` |
| `api_key` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY` |
| `archiveDigest` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME` |
| `archiveDigest` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD` |
| `browserAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID` |
| `deviceAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID` |
| `internalApiKey` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY` |
| `legacyAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID` |
| `legacyAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET` |
| `legacyAuth` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME` |
| `legacyAuth` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD` |
| `machineAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID` |
| `machineAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET` |
| `partnerAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID` |
| `partnerAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET` |
| `petStoreBasic` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME` |
| `petStoreBasic` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD` |
| `petStoreBearer` | `TOKEN` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN` |
| `pkceAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID` |
| `pkceAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET` |
| `pkceAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI` |
| `serviceToken` | `TOKEN` | `SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN` |
| `sessionCookie` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY` |
| `ssoAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID` |
| `ssoAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET` |
| `ssoAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI` |
| `userAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID` |
| `userAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET` |
| `userAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI` |

An authenticator you build without a scheme (`Petstore.with_token`, or `BearerAuthenticator`, `BasicAuthenticator` and `ApiKeyAuthenticator` on their own) reads `SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN`, `SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME`, `SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD` or `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY`.

### Credentials per security scheme

`Petstore.new` takes one optional credential for each security scheme of the API, named after the scheme: `pet_store_basic:`, `admin_basic:`, `archive_digest:`, `pet_store_bearer:`, `service_token:`, `api_key_header:`, `internal_api_key:`, `api_key_query:`, `session_cookie:`, `api_key:`, `machine_auth:`, `legacy_auth:`, `user_auth:`, `browser_auth:`, `device_auth:`, `adoption_auth:`, `pkce_auth:`, `adoption_client_auth:`, `sso_auth:`, `partner_auth:`. Each operation uses the credential of the first scheme in its own security requirement that you configured; there is no per-call override. An optional `authenticator` (the first argument) serves any operation no scheme credential matches, and an operation that declares no security sends no credential of its own. The client is refused, with an `ArgumentError`, when it gets no credential at all.

The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call request_device_authorization() to get the user code and verification URI to show to the user, then poll_for_token() to wait for the approval.

HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.

See [SKILLS.md](SKILLS.md) for authentication, errors, transport options and a worked example.

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `ArgumentError` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you.

### Errors

An `ApiException` (and every subclass, `NetworkException` included) carries `status_code`, `response_headers`, `response_body`, `error_body`, `request_method` and `request_path`, the path of the request without its query string. The message names them as `Request: GET /items/1` after the status code line.

An operation that declares an error response with a schema raises a class of its own for it: one error class per distinct schema, named after the schema with an `Error` suffix, subclassing the class of the status it is declared under (`4XX` gives `ClientException`, `5XX` gives `ServerException`, `default` gives `ApiException`). Its `error_body` is the decoded schema object, and the same status can be a different class in two operations. A body that does not match the schema never hides the real error: the status error is raised with the raw body and the decoding failure as its `cause`. `retryable?` is true for the statuses the client itself retries and `request_id` is the `x-request-id` response header. A response body that cannot be decoded raises a `SerializationException` carrying `status_code`, `response_headers`, `response_body`, `request_method` and `request_path`.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

**Discriminator no-match raises.** A `oneOf` payload whose discriminator value is missing, or whose
value is not listed in the schema's `discriminator.mapping`, raises
`SerializationException` instead of silently falling through to the
base type.

### Operations with several success responses

When an operation declares several 2xx responses with different schemas, it returns a union, and the body is decoded as the schema of the status code the server answered with, never by guessing from its shape. `<variant>_variant?` tells which schema it holds and `as_<variant>` reads it.

### Models

Models are immutable: a model has no writers. `with` returns a copy with the given attributes replaced and leaves the original as it was, and `additional_properties` holds the extra keys of a schema that allows them.

### Closing the client

`client.close` closes the client, and closing it twice does nothing more. The client is marked closed at once, so a call that starts afterwards fails with `RuntimeError`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes a `Faraday::Connection` you supplied.

### Response compression

The SDK asks for `gzip, deflate` and decompresses the body itself; `br` and `zstd` are also advertised when the optional `brotli` and `zstd-ruby` gems are installed (the `optional` group in the `Gemfile`). A body that cannot be decoded raises an `ApiException` carrying the response's status.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `TransportOptions.builder.content_decoder('zstd', ->(encoded) { Zstd.decompress(encoded) })`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Logging

The SDK logs nothing unless you add the logging hook: `Petstore.new(authenticator, call_hook: Petstore::Client::LoggingCallHook.new(logger))`. It writes to the standard `Logger` you hand it; the record is a Hash, which a formatter of your own can write as JSON.

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warn record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.request_body_size`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `CallHook.chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect `Logger` to OpenTelemetry in your application.

Authorization headers and other credentials are never part of an error message or of `inspect`.

### Configuration and transport options

`Configuration` holds what belongs to the API (the base URL and the default headers) and `TransportOptions` holds how bytes travel (proxy, TLS, timeout, retries and redirects). They stay two objects on purpose: one transport can serve several APIs, and one API can be reached through different transports.

`TransportOptions.builder` sets `timeout` (milliseconds, one end-to-end budget across redirects; a non-positive value raises `ArgumentError`), `proxy`, `verify_ssl`, `ca_cert_path`, `follow_redirects`, `max_redirects`, `user_agent`, `default_headers`, `inject_request_id`, `max_retries` and `max_response_bytes`. The proxy is exactly what you configure: `HTTP_PROXY` and `NO_PROXY` are ignored.

### Default query parameters

`Petstore.new(authenticator, default_query_params: params)` (or `Configuration.builder.default_query_params(params)`) sets query parameters once for every request, for example a tenant or an API version. A value is a string, a number, a boolean or a list of them, and a parameter the call sends itself under the same name wins. Like a default header it goes to every URL the client calls, and never to the OAuth2 token endpoint or the OpenID Connect discovery document.

### Versioning

The version of this package is `2.4.1`. It is the version the generator was given and is not derived from the API document, so raise it when you generate from a changed document. The package follows semantic versioning: the clients, the options, the models and the errors are its public API. The oldest supported runtime is under Requirements, and it moves up when that release reaches its end of life.

## Development

The package has a `Makefile` with a target for each step below.

```bash
bundle install
```

### Build

```bash
make build
```

### Test

```bash
bundle exec rake test
```

### Format and lint

`rubocop` is the formatter and the linter. Lint without modifying
files, then auto-correct in place:

```bash
bundle exec rubocop          # lint only
bundle exec rubocop -A       # auto-correct (format)
```

`steep` type-checks the gem against the bundled RBS signatures in
`sig/`:

```bash
bundle exec steep check
```

### Dependency audit

```bash
make audit
```

Fails when a dependency has a known vulnerability (`bundle-audit check --update`, every locked gem).

### Package

- Name: `petstore_client`
- Version: `2.4.1`
- License: Apache-2.0

## Platform notes

**`format: byte` is base64-decoded into binary Strings.** Properties typed `string` + `format: byte` are exposed as raw,
binary-encoded Ruby `String`s on the model surface — **not** as the
base64 text from the wire. The transport layer base64-decodes on
read and base64-encodes (strict, no line breaks) on write.

```ruby statements
require 'petstore_client'

json = '{"seal":"aGVsbG8="}'
model = Petstore::Client::ObjectSerializer.deserialize(json, 'BinaryVault')
model.seal.encoding  # => #<Encoding:ASCII-8BIT>
File.binwrite('out.bin', model.seal)
```

Assigning a non-base64 string when serializing raises
`SerializationException`. Round-tripping a wire value preserves the
original bytes exactly.

**`format: uuid` is a validated String.** Properties typed `string` + `format: uuid` remain Ruby `String`s
(no `uuid` gem dependency), but are validated against RFC 4122
canonical form (`/\A\h{8}-\h{4}-\h{4}-\h{4}-\h{12}\z/`) on both
the deserialize and serialize paths. Invalid values raise
`SerializationException`. Use `SecureRandom.uuid` to generate new
identifiers.

**Sorbet.** The gem ships RBI definitions in `rbi/`, made from the same
types as the RBS signatures in `sig/`, and it does not depend on
`sorbet-runtime`. Tapioca imports them:

```bash
bundle exec tapioca gem petstore_client
```

Sorbet has no type for an object that only has to respond to some
methods, so a call hook and a content decoder are `T.untyped` there.
Steep checks both through the RBS interfaces.

## Caveats

### Decimal precision

`format: decimal` / `format: number` values are typed as `BigDecimal`
(stdlib `bigdecimal`). A typed field is read from the JSON text with
`decimal_class: BigDecimal`, so no digit passes through a binary float, and it
is written back as a bare JSON number in plain notation with no exponent. A
decoded value keeps the decimal places it was read with, so `12.50` is written
as `12.50`. A
`type: string` decimal is read from a JSON string only and written as a JSON
string. A number in an untyped or free-form value is still a `Float`, and
`format: float` / `format: double` map to `Float`, which **cannot** represent
every decimal fraction exactly (`0.1 + 0.2` is `0.30000000000000004`): do not
use a `Float`-typed field for money.

`format: int64` is unaffected — Ruby's `Integer` is arbitrary-
precision (`Bignum`) and represents the full 64-bit range without
loss.

### Optional and nullable

A property that is optional and a property that is nullable are both `nil`, so a missing key and an explicit `null` read the same once decoded, and neither is written back. A property that is required and nullable must be present when decoding and is always written, as `null` when it has no value. A required nullable query parameter is kept the same way: when its value is `nil` the key is still sent, with an empty value (`?key=`).

A JSON `PATCH` body keeps an absent key, a null and a value apart, so a partial update can leave a property as it is or clear it. A property that is optional and nullable is left out of such a body until it is set, and a null one is written as `null`. No schema default is sent for the caller. Such a property is an attribute: one that is not passed is absent, `nil` clears it and a value sets it, and `attributes.key?` tells an absent one from `nil`.

### Unknown enum values and discriminators

An enum value the document does not list, and a discriminator value that maps to no schema, fail loudly with `SerializationException` when a response is decoded. They are never replaced by a default or kept as a raw value, so generate the SDK again when the API adds a value.

### Response headers

Every line of a header the server repeats is kept as its own value, in the order received, and nothing is joined. Names match without regard to case. `get(name)` returns the first value and `get_fields(name)` returns every value, so a `Set-Cookie` whose `Expires` contains a comma comes back intact.

### Schema constraints

The constraints `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`,
`multipleOf`, `minItems` and `maxItems` are validated by the server. The
generated models are `Dry::Struct` classes that check types but declare no
constraint predicates, so Ruby does not enforce them client-side. If you want
fast-fail validation before the network round trip, plug in a JSON Schema
validator.

A `uniqueItems` array is held in a `Set` and written in a defined order,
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

`mutualTLS` security schemes produce no authenticator. Configure the client certificate on your own `Faraday::Connection` and pass it as described under Custom HTTP client.

### Conditional-required validation (`dependentRequired` / `dependentSchemas`)

JSON Schema 2019-09 keywords for "if field X is present, field Y is
also required" are **not enforced** by this SDK. No mainstream
OpenAPI client codegen implements them. The server is the authoritative
validator; if you want client-side checking, plug in a JSON Schema
validator library for your language.

### SOCKS proxies

`TransportOptions.builder.proxy(url)` accepts only `http://` and `https://` URLs.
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
