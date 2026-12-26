# Swagger Petstore - OpenAPI 3.0 SDK

Auto-generated Elixir SDK client for the Swagger Petstore - OpenAPI 3.0 API.

## API information

Pets, owners and orders for integration tests

- **Contact:** Petstore API support
- **Contact email:** support@example.com
- **Contact URL:** https://example.com/support
- **License:** Apache 2.0 (https://spdx.org/licenses/Apache-2.0.html)
- **Terms of service:** https://example.com/terms

## Requirements

- **Elixir** 1.17+
- **Erlang/OTP** 27+
- **mix** (ships with Elixir)

## Installation

Add the package to the `deps` in `mix.exs`, and run `mix deps.get`:

```text
{:petstore_client, "~> 2.4.1"}
```

## Usage

```elixir statements
host = System.fetch_env!("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL")
token = System.fetch_env!("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN")
client = PetstoreClient.Client.with_token(host, token)

try do
  {:ok, result} =
    PetstoreClient.Api.DocumentsApi.search_documents(client.documents)

  IO.inspect(result)
after
  :ok = PetstoreClient.Client.close(client)
end
```

[SKILLS.md](SKILLS.md) covers authentication, error handling, transport options and models.

### Raw responses

Every operation has a `_with_http_info` variant that returns the status, headers and body as an `ApiResult`. An operation whose success response declares headers also has a `<Operation>ResponseHeaders` struct in `Api.ResponseHeaders`; `<Operation>ResponseHeaders.from_headers(result.headers)` reads them in their declared types. A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type, where the status is the code (404), `Client` for 4XX, `Server` for 5XX or `Default`, read the same way from the error's response headers.

### Timeouts

`TransportOptions.new(timeout: 5000)` sets one end-to-end budget in milliseconds for the whole call: the connection, every redirect, every retry and the response body. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms, and `nil` waits indefinitely.

`TransportOptions.new(max_response_bytes: n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Automatic retries

A failed call is retried up to `max_retries` times (default `2`; `0` turns retries off): after a network error that happened before any response, and after a response with status 408, 409, 429 or 500 to 599 other than 501. The wait starts at 0.5 s and doubles up to 8 s, less up to 25% jitter, and a `Retry-After` header (seconds or an HTTP date, capped at 60 s) replaces it. A `Retry-After-Ms` header (milliseconds, at most 60 seconds) is read before it, and an `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. Every retry is a fresh request with its authentication headers rebuilt, and no retry runs past the end-to-end `timeout`. A 401 on a call authenticated by OAuth2 or OpenID Connect drops the cached access token (the refresh token is kept) and replays the request once, rebuilt; a second 401 is the usual `UnauthorizedException`.

```elixir file
defmodule Retries do
  def transport, do: PetstoreClient.TransportOptions.new(max_retries: 0)
end
```

`should_retry` in the per-call options decides for one call. It is given the failed attempt (a `RetryInfo`) and whether the SDK would send it again, and its answer replaces that decision: `false` stops, `true` retries a status or a dropped connection the SDK would not retry. It is asked only while a retry is still possible, so `max_retries`, the timeout and a single-use body keep their limits, and it is not asked after a timeout or for a 401, which the credential renewal answers. An error it raises ends the call. An operation whose document turns retries off (`x-fern-retries` with `disabled: true`) is sent once, whatever the options say.

`PetstoreClient.TransportOptions.new(clock: MyClock)` injects the clock the SDK reads time from and waits on: a module that implements the `PetstoreClient.Clock` behaviour (by default `PetstoreClient.Clock.System`), which supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. `PetstoreClient.TransportOptions.new(jitter: false)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Idempotency key

Name an idempotency header in the transport options and the SDK adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call and every retry sends the same value. A key you send yourself, in the default or the per-call headers, is kept and repeated the same way. The option is `TransportOptions.new(idempotency_header: "Idempotency-Key")`, and it is off by default.

### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again unless a challenge callback gives new credentials, and a call that carries its own `Authorization` header is never sent again.

### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `set_token_listener` hands you after every grant and refresh, and give it to `restore_token` before the first call. `set_token_params` adds parameters such as `audience` to every token request. `revoke_token` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out.

### Step-up authentication

An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks the user to sign in again, with a stronger method or more recently (RFC 9470), and `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the description of the call and a client for the authorization server. When it returns an authenticator, the SDK sends the call once more with those credentials and keeps them for later calls. When it returns nothing, the caller gets the error of the API.

```elixir file
alias PetstoreClient.Auth.BearerAuthenticator
alias PetstoreClient.Client

defmodule StepUp do
  # Your own sign-in: it sends the user to the authorization server and returns the new access token.
  @type sign_in ::
          (acr_values :: String.t() | nil, max_age :: integer() | nil, scope :: String.t() | nil -> String.t())

  @spec create_client(String.t(), String.t(), sign_in()) :: Client.t()
  def create_client(host, token, sign_in) do
    authenticator = BearerAuthenticator.new(host, token)

    authenticator =
      BearerAuthenticator.set_challenge_callback(authenticator, fn challenge, _call, _auth_server ->
        error = challenge.error
        # Any other challenge keeps its error.
        if error in ["insufficient_user_authentication", "insufficient_scope"] do
          new_token = sign_in.(challenge.acr_values, challenge.max_age, challenge.scope)
          BearerAuthenticator.new(host, new_token)
        end
      end)

    Client.with_authenticator(authenticator)
  end
end
```

Calls that meet the same challenge at the same time wait for one run of the callback and share its answer, and the time it takes does not count against the timeout of the call. An error it raises reaches the caller. A call is sent again once at most, and never when its body can be sent only once or when it carries its own `Authorization` header. When the API later refuses the new credentials with 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not use the client it answers for.

### Client-initiated backchannel authentication (CIBA)

With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback is enough to build one. The callback below asks the authorization server to contact the user, then polls the token endpoint at the pace the server sets and returns the new token. Set it on the authenticator as in the section above. The client it is given posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test can replace the wait.

```elixir file
alias PetstoreClient.Auth.AuthenticationChallenge
alias PetstoreClient.Auth.BearerAuthenticator
alias PetstoreClient.Auth.OAuth.AuthServerClient
alias PetstoreClient.Errors.OAuth2ServerException

defmodule BackchannelSignIn do
  @spec callback(String.t(), String.t(), String.t(), String.t(), String.t(), String.t()) ::
          AuthenticationChallenge.callback()
  def callback(host, backchannel_url, token_url, client_id, client_secret, login_hint) do
    fn challenge, call, auth_server ->
      # Any other challenge keeps its error.
      if challenge.error == "insufficient_user_authentication" do
        # Ask the authorization server to contact the user.
        request = %{
          "client_id" => client_id,
          "client_secret" => client_secret,
          "login_hint" => login_hint,
          "scope" => "openid",
          "binding_message" => "Approve #{call.operation_id}"
        }

        request =
          if challenge.acr_values, do: Map.put(request, "acr_values", challenge.acr_values), else: request

        started = AuthServerClient.post_form(auth_server, backchannel_url, request)

        # Poll the token endpoint until the user has answered.
        poll = %{
          "grant_type" => "urn:openid:params:grant-type:ciba",
          "auth_req_id" => started["auth_req_id"],
          "client_id" => client_id,
          "client_secret" => client_secret
        }

        interval = Map.get(started, "interval", 5)
        ask = fn -> AuthServerClient.post_form(auth_server, token_url, poll) end
        wait_for_token(host, ask, call.clock, interval)
      end
    end
  end

  defp wait_for_token(host, ask, clock, interval) do
    clock.sleep(interval * 1000)
    token = ask.()
    BearerAuthenticator.new(host, token["access_token"])
  rescue
    refusal in OAuth2ServerException ->
      code = refusal.code

      case code do
        "slow_down" ->
          # The server asks for five more seconds between two polls.
          wait_for_token(host, ask, clock, interval + 5)

        "expired_token" ->
          # The user did not answer in time, so the caller gets the error of the API.
          nil

        "authorization_pending" ->
          wait_for_token(host, ask, clock, interval)

        _other ->
          # Any other refusal, such as access_denied, reaches the caller.
          reraise refusal, __STACKTRACE__
      end
  end
end
```

### Request id

The SDK sends no request id by default. `TransportOptions.new(inject_request_id: true)` adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

### Cancellation

Every operation takes a `:cancellation_token` option in its trailing `opts`, next to `:timeout`, `:headers` and `:max_retries`: a `PetstoreClient.CancellationToken`. Cancelling it with `CancellationToken.cancel/1` shuts down the request in flight, which closes its connection, and the call returns `{:error, %PetstoreClient.Errors.CancelledException{}}` (the bang form raises it). A call whose token is already cancelled is refused before any request is sent, a token request included, and a token request the call started is stopped with it. `TransportOptions.new(cancellation_token: token)` sets a client-level token; the client-level and the per-call tokens are merged, so either one cancels the call. A streamed body is covered for its whole life: cancelling either token while the body is open aborts the connection, and the next read raises `CancelledException`. Cancellation is distinct from the timeout, which still fails with `NetworkTimeoutException`. Ending the process that makes a call stops it as well.

```elixir file
defmodule Cancelling do
  def call(api) do
    token = PetstoreClient.CancellationToken.new()
    {:ok, _timer} = :timer.apply_after(2_000, PetstoreClient.CancellationToken, :cancel, [token])
    PetstoreClient.Api.DocumentsApi.search_documents(api, nil, cancellation_token: token)
  end
end
```

### Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns a `ByteStream` instead of the whole body in memory, so a large download never has to fit in memory. The call returns as soon as the response headers arrive, and the body is read as you consume it. A `ByteStream` has the status code, the lower-cased headers and an idempotent `close/1` that aborts the connection instead of draining it, so close it when you stop early (in an `after` block). `read_all/1` reads the rest into memory and leaves the stream closed.

```elixir file
defmodule Download do
  def save_to(client, pet_id, document_id, options, path) do
    {:ok, stream} = PetstoreClient.Api.PetApi.download_pet_document(client.pet, pet_id, document_id, options)

    try do
      IO.puts(stream.status_code)
      Enum.into(stream, File.stream!(path))
    after
      PetstoreClient.ByteStream.close(stream)
    end
  end
end
```

The call `timeout` covers the wait for the response headers and stops there. `idle_timeout` (in `TransportOptions`, default 60 seconds, `0` or `nil` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. Retries, redirects, token refresh and the error contract apply up to the headers exactly as for a buffered call; a request is never retried after the first body byte, and a non-2xx status raises the usual typed error with its body read up to 64 KiB and never returns a stream. A connection reset, or a body that ends before its declared `Content-Length`, raises `StreamException`, a `NetworkException` with status 0. `Client.close/1` cancels the streams that are still open, and their next read raises the closed-client error. A custom transport that does not implement `send_streaming` fails a stream call with `RuntimeError` naming it, and its buffered calls keep working.

An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of buffering the bytes, so a large upload never has to fit in memory. A `BodySource` is replayable, made with `BodySource.of(bytes)`, `BodySource.of_file(path)` or `BodySource.from_factory(factory)` (a function that opens a fresh stream each time), or single use, made with `BodySource.once(stream)`. The body is sent as it is read: a known length (bytes, a file, or a length you pass) goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is read again for a retry after a 5xx, a 429 or a network error and for a 307 or 308 redirect. A single-use body is never retried, so the original error is returned unchanged, and a 307 or 308 is refused with `Refusing to replay a streamed request body`; it is never buffered to make a replay possible. The SDK never closes a stream you pass to `once` and closes the streams it opens itself from a file or a factory. A 401 that refreshes the token follows the same rule, and an event stream request with a single-use body is never reconnected. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered function. It has a `<operation>_stream` function that takes the operation's parameters, its options struct and the trailing `opts` keyword list that carries the stream settings, and returns `{:ok, stream}`, a `JsonLinesStream` of the schema type or an `SseStream` of `ServerSentEvent` (`id`, `event`, `data`, `retry` and the raw `data` text; the `data` is the schema of the `data`, or a string). Enumerate it, and close it when you stop early. A JSON Lines line or JSON sequence record that does not decode or is `null`, and a line or event longer than `max_event_bytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

```elixir file
defmodule ExportLines do
  def run(client, options) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.export_order_lines_stream(client.store, options)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.JsonLinesStream.close(stream)
    end
  end
end
```

```elixir file
defmodule FollowEvents do
  def run(client, options) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.follow_orders_stream(client.store, options, max_reconnects: 3)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.SseStream.close(stream)
    end
  end
end
```

An event stream reconnects when the connection ends, fails or stays silent for the idle timeout: it asks again with fresh headers and `Last-Event-ID`, waits the server's `retry` value or `reconnect_delay` (1 second, doubling to 30 seconds with jitter), and raises the last failure after `max_reconnects` failures in a row without an event (5; 0 for a request with a body; `-1` is unlimited). It never reconnects after a 204, a status other than 408, 429 and 5xx, a response that is not `text/event-stream`, a cancellation or `Client.close/1`. An event named `error` raises `ApiException` with the response status and the data as its body, and a comment line such as a heartbeat counts as activity for the idle timeout. The generator option `sseTerminator` names a data value (such as `[DONE]`) that ends the stream and is not delivered. `opts` also takes `idle_timeout` and `last_event_id`.

### Pagination

An operation that returns a list one page at a time has a `<operation>_pages` function next to its plain function. It takes the same parameters in the same order and returns a `Paginator`, an `Enumerable` of the items. The function sends no request: the first request goes out when you first read an item or a page, and each next request goes out only when you ask for more, so stopping early sends nothing further and leaves nothing to close. Enumerate the paginator for the items, or call `Paginator.pages/1` for `Page` structs with `items`, `next_cursor` and `result`, the same `ApiResult` that the `_with_http_info` variant returns, so the status and headers stay reachable. Enumerating again starts again from the starting position.

```elixir file
defmodule ListEverything do
  def read(client, options) do
    list = PetstoreClient.Api.PetApi.list_pet_catalog_pages(client.pet, options)

    Enum.each(list, fn item -> IO.inspect(item) end)

    for page <- PetstoreClient.Paginator.pages(list) do
      IO.puts("#{length(page.items)} items, status #{page.result.status_code}")
    end
  end
end
```

The cursor you pass to the function is the starting position, and the next cursor of a page resumes the list: pass it as the starting cursor of a new call. The page size and every other parameter, option and header are repeated unchanged on each page request, and each page is an ordinary call with its own retries, timeout, redirects, authentication and redaction. An error on a later page is raised from the read that needed it, after the items of the earlier pages were delivered, and ends the enumeration; the SDK never skips a page. A list ends when the next cursor is absent, `nil` or empty, and an empty page with a next cursor continues. A page that returns the cursor that was just sent raises `PaginationException`, a member of the `OpenAPIException` family, after its items were delivered, instead of looping. There is no total limit and no collect-all: use `Enum.take/2`.

How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list that is followed by a `Link` header (`rel="next"`, RFC 8288) takes the next URL from the header of each response. A next URL that leaves the scheme, host or port of the client is refused with `PaginationException` and nothing, no credentials either, is sent to it; such a function has no starting cursor, so it cannot resume.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

Pass Req options such as an `:adapter` or a `:plug` through `TransportOptions.new(req_options: [...])`. The SDK's own settings win and the SDK never closes a transport you supply.

### Testing your code

Every API group has an interface (`PetstoreClient.Api.AdoptionsApiBehaviour`) and the client has one (`PetstoreClient.ClientBehaviour`), so a test can replace the SDK with a hand-written fake module: no mocking library, no network.

```elixir file
defmodule FakeGroup do
  @behaviour PetstoreClient.Api.AdoptionsApiBehaviour

  # Every callback gets a stub; replace the ones your code calls with the answers your test needs.
  for {name, arity} <- PetstoreClient.Api.AdoptionsApiBehaviour.behaviour_info(:callbacks) do
    arguments = for index <- 1..arity//1, do: Macro.var(:"_argument#{index}", __MODULE__)

    @impl true
    def unquote(name)(unquote_splicing(arguments)), do: {:error, :not_faked}
  end
end

defmodule Subject do
  # Code under test takes the group module, never the generated one.
  def fetch(group, api), do: group.url(api)
end
```

A new operation in the API adds a callback to the behaviour, and the loop above gives it a stub the moment you regenerate, so a fake module that implements the whole behaviour never warns about a missing callback; keep one fake module in your test support code so only the operation you fake is written.

### Per-call options

Every operation takes an optional options struct, even one with no query, header, form or cookie parameter. It carries the per-call settings `timeout` (milliseconds), `headers` (a map), `omit_headers` (a list of names), `max_retries`, `raw_query`, `raw_body`, `request_url` and `should_retry` (see Automatic retries); there is no per-call credential (see Credentials). The same settings can also be passed as `:timeout`, `:headers`, `:omit_headers`, `:max_retries`, `:raw_query`, `:raw_body`, `:request_url` and `:should_retry` in the trailing `opts` keyword list. A setting replaces the client's own for that call only; the `opts` key wins over the options struct. `headers` are merged after the default headers and before the authentication headers, and replace a header of the same name in any casing. `raw_query` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent. `raw_body` is a map from a field name to any JSON value; see Undocumented fields and endpoints. `omit_headers` and `request_url` are described in Request controls.

```elixir file
defmodule PerCall do
  def call(api) do
    options = %PetstoreClient.Api.Options.SearchDocumentsOptions{timeout: 5_000, headers: %{"X-Trace" => "1"}, max_retries: 0}
    PetstoreClient.Api.DocumentsApi.search_documents(api, options)
    PetstoreClient.Api.DocumentsApi.search_documents(api, nil, timeout: 5_000)
  end
end
```

### Undocumented fields and endpoints

Send a field the document does not declare with `raw_body` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `credential_origins` allows other origins for one call.

```elixir file
defmodule RawBody do
  def call(api) do
    options = %PetstoreClient.Api.Options.SearchDocumentsOptions{raw_body: %{"note" => "extra"}}
    PetstoreClient.Api.DocumentsApi.search_documents(api, options)
  end
end
```

```elixir file
defmodule Undocumented do
  def call(client) do
    {:ok, result} = PetstoreClient.Client.request(client, :get, "/status", %{"verbose" => true})
    result.data
  end
end
```

### Request controls

- **Leave out a default header.** The per-call option `omit_headers: ["X-Team"]` sends one call as if neither the configuration nor the transport options held a default header of that name, in any case. A header you set on the call itself, and the credential, are still sent.
- **Call a URL the server returned.** The per-call option `request_url: url` runs an operation against an absolute `http` or `https` URL, such as a saved link or a delta link, and still returns its typed result. The URL takes the place of the base URL, the path and the documented query, so the path and query arguments of that call are not sent. The credential is sent only to the origin (scheme, host and port) of the base URL; your default headers are sent wherever the call goes. On a `..._pages` function the URL is the first page.
- **Build a request without sending it.** Every operation has an `..._as_request` variant that returns a `BuiltRequest` with `method`, `url`, `headers` and `body`, for a batch or a sender of your own. It holds the credential, so do not log its headers. Nothing is sent, and the call hook is not called.
- **Read any response as a stream.** Every operation that returns a decoded body has a `..._with_streaming_response` variant that returns a `ByteStream` as soon as the headers arrive, with the body unread and undecoded. Close it when you are done.
- **Name an uploaded file.** `BodySource.of_file("scan.pdf") |> BodySource.with_filename("invoice.pdf") |> BodySource.with_content_type("application/pdf")` sets the filename and the media type of a multipart file part. Without them the part is sent under the name of its field.
- **Number the attempts.** `TransportOptions.new(attempt_header: "X-Attempt-Number")` sends the number of the attempt on every send, `1` for the first, so a server can tell a retry from a first attempt. It is off by default.
- **Compress request bodies.** `TransportOptions.new(compress_requests: true)` sends JSON, form and text bodies gzipped. Streamed and multipart bodies are sent as they are, and a body that a server refuses with 415 is sent once more uncompressed. It is off by default.

### Hooks and telemetry

Every operation calls one small, optional hook around the call. The hook can edit the request headers before the request is sent and observe the status or the error afterwards, and without a hook set the call does nothing extra.

A hook is a module that implements the `PetstoreClient.CallHook` behaviour, or `{module, opts}`, which is called as `module.start(info, headers, opts)`. `info` is a `CallInfo` with `operation_id` (exactly as the spec writes it), `method`, `url_template` (the spec path, for example `/items/{id}`), `url` (without query string and fragment), `server_address` (the host, lower-case, without port or IPv6 brackets) and `clock` (the clock the client was built with). `headers` is the final set of request headers: defaults, call headers, authentication, cookies and trace context are already in it. `start` returns the headers to send and a state, or `nil` for no change and nothing to observe. When the state is not `nil`, `finish(state, outcome)` is called once the call has ended. `outcome` is a `CallOutcome` with `status_code` (0 when no response arrived), `headers` (a `ResponseHeaders`, `nil` when no response arrived), `error` (the very error the caller receives, or `nil`) and `duration` (the time from the start of the call to its end, on the client's clock). Set the hook with the `call_hook:` option of `Configuration.new/1` or of the client, and use `CallHook.chain([first, second])` to run several: they start in the order given and finish in the reverse order.

`start` runs once per operation call, however many times the transport sends the request, and `finish` runs exactly once on every way the call can end. A header the hook sets is on every send of the call, and the fresh credentials of the one replay after a 401 still replace a header of the same name. An error raised by `start` reaches the caller unchanged and nothing is sent. An error raised by `finish` is swallowed. The hook runs above the transport, so it also runs when you supply your own, and it runs inline in the calling process, so it must not block. Headers are a plain map: reuse the spelling of an existing name to replace it.

```elixir file
defmodule TenantHook do
  @behaviour PetstoreClient.CallHook

  @impl true
  def start(_info, headers), do: {Map.put(headers, "X-Tenant", "a"), nil}

  @impl true
  def finish(_state, _outcome), do: :ok
end

defmodule TenantClient do
  def build do
    PetstoreClient.Client.with_token("https://api.example.com", "token", nil, call_hook: TenantHook)
  end
end
```

**OpenTelemetry.** This SDK ships no OpenTelemetry adapter and the SDK itself depends on no OpenTelemetry package: the Elixir OpenTelemetry metrics API is not stable yet, so the same hook is shown as a recipe instead. It records one span per call, named with the operation id, of kind client, with `http.request.method`, `url.template`, `server.address`, `http.response.status_code` (only when a response arrived) and `error.type` (the status code as text for a status of 400 or more, otherwise `timeout`, `network_error`, `serialization_error`, `cancelled` or `_OTHER`). It also records the counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`, taken from the outcome's `duration`) with the same attributes, under an instrumentation scope named after the package and carrying its version. It injects the `traceparent` header itself, so the span sent to the server is the client span. Add `opentelemetry_api` and `opentelemetry_api_experimental` to your own `mix.exs`; without an OpenTelemetry SDK it does nothing. The module at the end of the recipe passes it as the `call_hook`.

```elixir file
defmodule TelemetryCallHook do
  @moduledoc """
  A call hook that records one span, one request count and one duration per
  call. It needs `opentelemetry_api` and `opentelemetry_api_experimental` in
  your own `mix.exs`, and records nothing until an OpenTelemetry SDK runs.

  Pass it as `{TelemetryCallHook, tracer: tracer, meter: meter, propagator: propagator}`
  to use a tracer, a meter and a propagator other than the global ones.
  """

  @behaviour PetstoreClient.CallHook

  @scope_name :petstore_client
  @scope_version PetstoreClient.version()

  @impl true
  def start(info, headers), do: start(info, headers, [])

  @impl true
  def start(info, headers, opts) do
    tracer =
      Keyword.get_lazy(opts, :tracer, fn ->
        :opentelemetry.get_tracer(@scope_name, @scope_version, :undefined)
      end)

    meter =
      Keyword.get_lazy(opts, :meter, fn ->
        :opentelemetry_experimental.get_meter(
          :opentelemetry.instrumentation_scope(@scope_name, @scope_version, :undefined)
        )
      end)

    attributes = %{
      "http.request.method" => info.method,
      "url.template" => info.url_template,
      "server.address" => info.server_address
    }

    span =
      :otel_tracer.start_span(tracer, info.operation_id, %{
        kind: :client,
        attributes: attributes
      })

    propagator = Keyword.get_lazy(opts, :propagator, fn -> :opentelemetry.get_text_map_injector() end)

    # The hook writes the trace headers itself, so the request names the client span.
    headers =
      :otel_propagator_text_map.inject_from(
        :otel_tracer.set_current_span(:otel_ctx.get_current(), span),
        propagator,
        headers,
        fn key, value, carrier -> Map.put(carrier, key, value) end
      )

    {headers, %{span: span, meter: meter, attributes: attributes}}
  end

  @impl true
  def finish(state, outcome) do
    failure = error_type(outcome)

    attributes =
      state.attributes
      |> then(fn attributes ->
        if outcome.status_code > 0,
          do: Map.put(attributes, "http.response.status_code", outcome.status_code),
          else: attributes
      end)
      |> then(fn attributes ->
        if failure, do: Map.put(attributes, "error.type", failure), else: attributes
      end)

    :otel_span.set_attributes(
      state.span,
      Map.take(attributes, ["http.response.status_code", "error.type"])
    )

    if failure, do: :otel_span.set_status(state.span, :opentelemetry.status(:error, ""))
    :otel_span.end_span(state.span)

    seconds = outcome.duration.second + elem(outcome.duration.microsecond, 0) / 1_000_000

    context = :otel_ctx.get_current()
    :otel_counter.create(state.meter, :"http.client.request.count", %{unit: :"{request}"})
    :otel_counter.add(context, state.meter, :"http.client.request.count", 1, attributes)
    :otel_histogram.create(state.meter, :"http.client.request.duration", %{unit: :s})

    :otel_histogram.record(
      context,
      state.meter,
      :"http.client.request.duration",
      seconds,
      attributes
    )

    :ok
  end

  defp error_type(%{status_code: status}) when status >= 400, do: Integer.to_string(status)
  defp error_type(%{error: nil}), do: nil
  defp error_type(%{error: %PetstoreClient.Errors.NetworkTimeoutException{}}), do: "timeout"
  defp error_type(%{error: %PetstoreClient.Errors.NetworkException{}}), do: "network_error"
  defp error_type(%{error: %PetstoreClient.Errors.StreamException{}}), do: "network_error"

  defp error_type(%{error: %PetstoreClient.Errors.SerializationException{}}),
    do: "serialization_error"

  defp error_type(%{error: %PetstoreClient.Errors.CancelledException{}}), do: "cancelled"
  defp error_type(%{error: {:exit, _reason}}), do: "cancelled"
  defp error_type(_outcome), do: "_OTHER"
end

defmodule TelemetryClient do
  def build do
    PetstoreClient.Client.with_token("https://api.example.com", "token", nil, call_hook: TelemetryCallHook)
  end
end
```

#### Retry notifications

The observer a hook returns can also take a retry notification. It is called before each wait with the number of the attempt that failed, the wait, the status code (0 when no response arrived) and the error. The number of attempts of a call is one more than the number of notifications. In Elixir it is the optional callback `retry(state, info)` of the `CallHook` behaviour; `info` is a `RetryInfo` with `attempt`, `delay` (a `Duration`), `status_code` and `error`.

### Operation metadata

Every operation carries what the specification says about it: the operation id, the HTTP method, the path template, the tags, the summary, the deprecated flag, the security requirements (the schemes and scopes of each alternative) and the vendor extensions (`x-...`), each value as JSON text.

- **Call hook.** The call information that a hook is told holds these values: `operation_id`, `method`, `url_template`, `tags`, `summary`, `deprecated`, `security` and `extensions`.
- **Documentation.** The documentation comment of every operation method shows its tags, deprecation, security and extensions.
- **Annotation.** Every operation method carries `@operation_metadata` with the same values, readable with reflection.

To refuse the calls of operations with a tag such as `unsafe`, add a hook that raises when the call starts. Nothing is sent, and the caller receives the error.

```elixir file
defmodule RefuseUnsafeHook do
  @behaviour PetstoreClient.CallHook

  @impl true
  def start(info, headers) do
    if "unsafe" in info.tags do
      raise "#{info.operation_id} is tagged unsafe"
    end

    {headers, nil}
  end

  @impl true
  def finish(_state, _outcome), do: :ok
end

defmodule RefuseUnsafeClient do
  def build do
    PetstoreClient.Client.with_token("https://api.example.com", "token", nil, call_hook: RefuseUnsafeHook)
  end
end
```

To read the annotation:

```elixir file
defmodule OperationTags do
  def print do
    attributes = PetstoreClient.Api.AdoptionsApi.__info__(:attributes)

    for {:operation_metadata, values} <- attributes, metadata <- values do
      IO.puts(metadata.operation_id <> " " <> Enum.join(metadata.tags, ","))
    end
  end
end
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

The authenticator of a security scheme takes its credentials as arguments. A credential you do not pass (a `nil`) is read, once, when the authenticator is built, from an environment variable; an argument you pass always wins, and an empty variable counts as unset. A required credential found in neither place raises `ArgumentError` when the authenticator, and so the client, is built. A bearer token or an API key may also be a zero-argument function, called for every request, so a token that rotates is read fresh each time.

Each security scheme reads its own variables, named `SWAGGER_PETSTORE_OPEN_API_3_0_<FIELD>`, or `SWAGGER_PETSTORE_OPEN_API_3_0_<SCHEME>_<FIELD>` for every scheme that shares a field name with another:

| Security scheme | Credential | Environment variable |
|---|---|---|
| `adminBasic` | `username` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME` |
| `adminBasic` | `password` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD` |
| `adoptionAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID` |
| `adoptionAuth` | `client_secret` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET` |
| `adoptionAuth` | `redirect_uri` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI` |
| `adoptionClientAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID` |
| `adoptionClientAuth` | `client_secret` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET` |
| `apiKeyHeader` | `api_key` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY` |
| `apiKeyQuery` | `api_key` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY` |
| `api_key` | `api_key` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY` |
| `archiveDigest` | `username` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME` |
| `archiveDigest` | `password` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD` |
| `browserAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID` |
| `deviceAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID` |
| `internalApiKey` | `api_key` | `SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY` |
| `legacyAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID` |
| `legacyAuth` | `client_secret` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET` |
| `legacyAuth` | `username` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME` |
| `legacyAuth` | `password` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD` |
| `machineAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID` |
| `machineAuth` | `client_secret` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET` |
| `partnerAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID` |
| `partnerAuth` | `client_secret` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET` |
| `petStoreBasic` | `username` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME` |
| `petStoreBasic` | `password` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD` |
| `petStoreBearer` | `token` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN` |
| `pkceAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID` |
| `pkceAuth` | `client_secret` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET` |
| `pkceAuth` | `redirect_uri` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI` |
| `serviceToken` | `token` | `SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN` |
| `sessionCookie` | `api_key` | `SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY` |
| `ssoAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID` |
| `ssoAuth` | `client_secret` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET` |
| `ssoAuth` | `redirect_uri` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI` |
| `userAuth` | `client_id` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID` |
| `userAuth` | `client_secret` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET` |
| `userAuth` | `redirect_uri` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI` |

An authenticator you build without a scheme (`BearerAuthenticator`, `BasicAuthenticator` and `ApiKeyAuthenticator` on their own) reads `SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN`, `SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME`, `SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD` or `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY`. Set `envVarPrefix` when generating to change the `SWAGGER_PETSTORE_OPEN_API_3_0` prefix.

The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call request_device_authorization/1 to get the user code and verification URI to show to the user, then poll_for_token/2 to wait for the approval.

HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.

### Credentials per security scheme

`PetstoreClient.Client.new/3` takes one optional credential for each security scheme of the API, named after the scheme in a keyword list: `pet_store_basic`, `admin_basic`, `archive_digest`, `pet_store_bearer`, `service_token`, `api_key_header`, `internal_api_key`, `api_key_query`, `session_cookie`, `api_key`, `machine_auth`, `legacy_auth`, `user_auth`, `browser_auth`, `device_auth`, `adoption_auth`, `pkce_auth`, `adoption_client_auth`, `sso_auth`, `partner_auth`. Each is an authenticator. An operation uses the credential of the first scheme its own security requirement lists that the client holds, and there is no per-call override. The optional first argument, the authenticator, serves an operation that none of the scheme credentials matches. An operation whose spec says `security: []` sends no credential. The base URL comes from the first credential given, the authenticator first. The client is refused (`ArgumentError`) when it gets no credential at all, or a key that names no scheme of this API.

```elixir file
defmodule SchemeCredential do
  def client(credential) do
    PetstoreClient.Client.new(nil, nil, pet_store_basic: credential)
  end
end
```

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `ArgumentError` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you. The credential cookies of one security requirement are written in the order the requirement names its schemes, and a `Cookie` header that you pass empty counts as absent.

### Errors

An `ApiException` and every other error of a response carry the request that failed: `request_method` and `request_path` (the path without its query string), next to the status code, the headers and the body. The message has a `Request: GET /path` line after the status line.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

### Operations with several success responses

When an operation declares several 2xx responses with different schemas, it returns a union, and the body is decoded as the schema of the status code the server answered with, never by guessing from its shape. `<variant>?/1` tells which schema it holds and `as_<variant>/1` reads it.

### Models

A model is a struct, and a struct never changes in place. Make a changed copy with the update syntax, `%{model | name: "new"}`, which leaves the original as it was. Two models compare with `==`, except that two `Decimal` fields differing only in trailing zeros (`1.5` and `1.50`) are unequal there: `PetstoreClient.ObjectSerializer.equal?/2` compares models, lists and maps by value, decimals included.

### Closing the client

`PetstoreClient.Client.close(client)` closes the client, and closing it twice does nothing more. The client is marked closed at once, so a call that starts afterwards fails with `RuntimeError`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes a Req `:adapter` you supplied.

### Response compression

The SDK sends `Accept-Encoding` for the codecs it can decode (`gzip` and `deflate`, `br` when the optional `:brotli` dependency is present, `zstd` on OTP 28) and decodes the body before it returns; the returned headers no longer carry `content-encoding` or `content-length`. A caller-supplied `Accept-Encoding` header, in any casing, replaces the SDK's.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `TransportOptions.new(content_decoders: [{"zstd", &:ezstd.decompress/1}])`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Logging

The SDK logs nothing unless you add the logging hook: `PetstoreClient.Client.new(authenticator, nil, [], call_hook: PetstoreClient.LoggingCallHook)`. It writes to the standard `Logger`; the record is a report, a keyword list of fields.

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warning record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.request_body_size`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `CallHook.chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect `Logger` to OpenTelemetry in your application.

### Configuration and transport options

`Configuration` holds what belongs to the API (the base URL and the default headers) and `TransportOptions` holds how bytes travel (proxy, TLS, timeout, retries and redirects). They stay two objects on purpose: one transport can serve several APIs, and one API can be reached through different transports.

### Default query parameters

`PetstoreClient.Client.new(authenticator, nil, [], default_query_params: map)` (or `PetstoreClient.Configuration.new(default_query_params: map)`) sets query parameters once for every request, for example a tenant or an API version. A value is a string, a number, a boolean or a list of them, and a parameter the call sends itself under the same name wins. Like a default header it goes to every URL the client calls, and never to the OAuth2 token endpoint or the OpenID Connect discovery document.

### Versioning

The version of this package is `2.4.1`. It is the version the generator was given and is not derived from the API document, so raise it when you generate from a changed document. The package follows semantic versioning: the clients, the options, the models and the errors are its public API. The oldest supported runtime is under Requirements, and it moves up when that release reaches its end of life.

## Development

The package has a `Makefile` with a target for each step below.

### Build

```bash
mix deps.get && mix compile
```

### Test

```bash
mix test
```

### Format and lint

```bash
mix format
```

```bash
mix credo --strict
```

```bash
mix dialyzer
```

### Dependency audit

```bash
mix hex.audit
```

### Package

- Name: `petstore_client`
- Version: `2.4.1`
- License: Apache-2.0
- Authors: Ada Lovelace, Grace Hopper
- Repository: <https://example.com/acme/petstore-client>
- Homepage: <https://example.com/petstore>
- Documentation: <https://example.com/petstore/docs>
- Issue tracker: <https://example.com/acme/petstore-client/issues>

## Platform notes

A request body (except a raw binary upload, which is a `BodySource`) and a JSON, text or form response body are held in memory. A binary, JSON Lines or server-sent events response is a stream (see Streaming).

## Caveats

### Decimal precision

`format: decimal` values are `Decimal.t()` from the `decimal` package.
Their digits are read from the JSON text without passing through a
float, and they are written back with every digit: a `type: number`
decimal as a bare JSON number in plain notation, a `type: string`
decimal as a JSON string that keeps its decimal places (`"12.50"`). A
number with more than 34 significant digits after a decimal point, which
the `decimal` package refuses to parse, fails with a
`SerializationException` instead of being rounded.

A bare `type: number` with no format, `format: float` and
`format: double` are decoded into Elixir `float` (IEEE-754 double), so
they lose exact decimal representation. `0.1 + 0.2` in Elixir is
`0.30000000000000004`. Do not do arithmetic on prices, balances, or
other money-typed fields typed that way.

`format: int64` is unaffected — Elixir integers are arbitrary-precision
and represent the full 64-bit range without loss.

### Optional and nullable

A property that is optional and a property that is nullable are both `nil`, so a missing key and an explicit `null` read the same once decoded, and neither is written back. A property that is required and nullable must be present when decoding and is always written, as `null` when it has no value. A required nullable query parameter is kept the same way: when its value is `nil` the key is still sent, with an empty value (`?key=`).

A JSON `PATCH` body keeps an absent key, a null and a value apart, so a partial update can leave a property as it is or clear it. A property that is optional and nullable is left out of such a body until it is set, and a null one is written as `null`. No schema default is sent for the caller. Such a property is a struct field: `PatchValue.absent()` is its default, `nil` clears it and a value sets it.

### Unknown enum values and discriminators

An enum value the document does not list, and a discriminator value that maps to no schema, fail loudly with `SerializationException` when a response is decoded. They are never replaced by a default or kept as a raw value, so generate the SDK again when the API adds a value.

### Response headers

Every line of a header the server repeats is kept as its own value, in the order received, and nothing is joined. Names match without regard to case. `ResponseHeaders.get(headers, name)` returns the first value and `ResponseHeaders.get_all(headers, name)` returns every value, so a `Set-Cookie` whose `Expires` contains a comma comes back intact. `ResponseHeaders.names/1` lists the names, `ResponseHeaders.empty?/1` tells whether there are none and `ResponseHeaders.drop/2` returns a copy without some of them.

### Schema constraints

Schema constraints (`pattern`, `minLength`, `maxLength`, `minimum`,
`maximum`, `multipleOf`, `minItems`, `maxItems`) are validated by the server
and by the generated models only where the language's model layer does it
natively. Elixir structs and typespecs carry no constraint checking, so this
SDK enforces none of them: the model layer only checks, when a response is decoded,
that required properties are present and that values have the declared type.
Building a struct never validates: a wrong-typed value or an unknown enum
atom builds fine, and the unknown enum string fails loudly only when it is decoded. The server is
the authoritative validator. If you want fast-fail validation before the
network round trip, plug in a JSON Schema validator library.

A `uniqueItems` array is held in a `MapSet` and written in a defined order,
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

`mutualTLS` security schemes produce no authenticator. Configure the client certificate on your own Req options and pass it as described under Custom HTTP client.

### Conditional-required validation (`dependentRequired` / `dependentSchemas`)

JSON Schema 2019-09 keywords for "if field X is present, field Y is
also required" are **not enforced** by this SDK. No mainstream
OpenAPI client codegen implements them. The server is the authoritative
validator; if you want client-side checking, plug in a JSON Schema
validator library for your language.

### SOCKS proxies

The `proxy:` option of `TransportOptions.new/1` accepts only `http://` and `https://` URLs.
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
