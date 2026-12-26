# Swagger Petstore - OpenAPI 3.0 SDK - AI Agent Reference

## Installation

Add to your `mix.exs`:

```text
defp deps do
  [
    {:petstore_client, "~> 2.4.1"}
  ]
end
```

Then run:

```bash
mix deps.get
```

## Quick Start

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

## Authentication

All authentication is handled via `Authenticator` implementations passed to the client constructor.

### Security schemes

- `petStoreBearer`: A bearer token from the sign-in flow, sent in the Authorization header. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes */ early, and one that holds """ triple quotes.

### Bearer Token

```elixir file
defmodule BearerAuthentication do
  def client do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", "your-token")

    PetstoreClient.Client.new(authenticator)
  end
end
```

### Basic Auth

```elixir file
defmodule BasicAuthentication do
  def client do
    authenticator = PetstoreClient.Auth.BasicAuthenticator.new("https://api.example.com", "username", "password")

    PetstoreClient.Client.new(authenticator)
  end
end
```

### API Key

```elixir file
defmodule ApiKeyAuthentication do
  def client do
    authenticator = PetstoreClient.Auth.ApiKeyAuthenticator.new(
      "https://api.example.com", "key-name", "key-value", :header)

    PetstoreClient.Client.new(authenticator)
  end
end
```

### OAuth2 Client Credentials

```elixir file
defmodule ClientCredentialsAuthentication do
  def client do
    authenticator = PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
      "https://api.example.com", "client-id", "client-secret", "https://auth.example.com/token", [])

    PetstoreClient.Client.new(authenticator)
  end
end
```

### OAuth2 Authorization Code

```elixir file
defmodule AuthorizationCodeAuthentication do
  def client do
    authenticator = PetstoreClient.Auth.OAuth.OAuth2AuthorizationCodeAuthenticator.new(
      "https://api.example.com", "client-id", "client-secret",
      "https://auth.example.com/authorize", "https://auth.example.com/token",
      "https://app.example.com/callback", [])

    PetstoreClient.Client.new(authenticator)
  end
end
```

### OAuth2 Password

```elixir file
defmodule PasswordAuthentication do
  def client do
    authenticator = PetstoreClient.Auth.OAuth.OAuth2PasswordAuthenticator.new(
      "https://api.example.com", "client-id", "client-secret",
      "https://auth.example.com/token", "username", "password", [])

    PetstoreClient.Client.new(authenticator)
  end
end
```

### OAuth2 Implicit

The implicit flow obtains the access token out of band (typically in the browser). Pass the token to the authenticator:

```elixir file
defmodule ImplicitAuthentication do
  def client do
    authenticator =
      PetstoreClient.Auth.OAuth.OAuth2ImplicitAuthenticator.new(
        "https://api.example.com", "client-id", "https://auth.example.com/authorize", [])
      |> PetstoreClient.Auth.OAuth.OAuth2ImplicitAuthenticator.set_access_token("your-access-token")

    PetstoreClient.Client.new(authenticator)
  end
end
```

### OpenID Connect

```elixir file
defmodule OpenIdConnectAuthentication do
  def client do
    authenticator = PetstoreClient.Auth.OAuth.OpenIdConnectAuthenticator.new(
      "https://api.example.com", "https://auth.example.com/.well-known/openid-configuration",
      "client-id", "client-secret", "https://app.example.com/callback", [])

    PetstoreClient.Client.new(authenticator)
  end
end
```

### Credentials per security scheme

`PetstoreClient.Client.new/3` takes one optional credential for each security scheme of the API, named after the scheme in a keyword list: `pet_store_basic`, `admin_basic`, `archive_digest`, `pet_store_bearer`, `service_token`, `api_key_header`, `internal_api_key`, `api_key_query`, `session_cookie`, `api_key`, `machine_auth`, `legacy_auth`, `user_auth`, `browser_auth`, `device_auth`, `adoption_auth`, `pkce_auth`, `adoption_client_auth`, `sso_auth`, `partner_auth`. Each is an authenticator. An operation uses the credential of the first scheme its own security requirement lists that the client holds, and there is no per-call override. The optional first argument, the authenticator, serves an operation that none of the scheme credentials matches. An operation whose spec says `security: []` sends no credential. The base URL comes from the first credential given, the authenticator first. The client is refused (`ArgumentError`) when it gets no credential at all, or a key that names no scheme of this API.

```elixir file
defmodule SchemeCredential do
  def client(credential) do
    PetstoreClient.Client.new(nil, nil, pet_store_basic: credential)
  end
end
```

### Credentials from the environment

The client takes one optional credential for each security scheme, named after the scheme, in the keyword list that is its third argument: `pet_store_basic`, `admin_basic`, `archive_digest`, `pet_store_bearer`, `service_token`, `api_key_header`, `internal_api_key`, `api_key_query`, `session_cookie`, `api_key`, `machine_auth`, `legacy_auth`, `user_auth`, `browser_auth`, `device_auth`, `adoption_auth`, `pkce_auth`, `adoption_client_auth`, `sso_auth`, `partner_auth`. An operation uses the credential of the first scheme its own security requirement lists that the client holds; the authenticator in the first argument serves an operation that none of them matches, and an operation declared `security: []` sends no credential. There is no per-call override, and the client is refused when it gets no credential at all.

```elixir file
defmodule EnvironmentCredential do
  def client(credential) do
    PetstoreClient.Client.new(nil, nil, pet_store_basic: credential)
  end
end
```

Leave a credential out of a security scheme's authenticator and the authenticator reads it once, when it is built, from an environment variable. A value you pass wins, an empty variable counts as unset, and a missing required credential raises `ArgumentError` when the client is built. A bearer token or an API key may be a zero-argument function that returns it, called for every request.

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

An authenticator you build without a scheme (`BearerAuthenticator`, `BasicAuthenticator`, `ApiKeyAuthenticator`) reads `SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN`, `SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME`, `SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD` or `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY`. Set `envVarPrefix` when generating to change the `SWAGGER_PETSTORE_OPEN_API_3_0` prefix.

```elixir file
defmodule RotatingToken do
  def authenticator do
    PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", fn -> System.fetch_env!("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN") end)
  end
end
```

### OAuth2 token lifecycle

#### Async authentication

OAuth2 authenticators resolve the access token by making an HTTP call to the token endpoint, which happens before the request carrying it is sent.

#### Refresh tokens

When an OAuth2 grant (Authorization Code, Password, or OpenID Connect) returns a `refresh_token` alongside the access token, the generated `OAuth2TokenManager` will automatically use `grant_type=refresh_token` to obtain a fresh access token when the cached one expires. If the refresh attempt fails (for example because the refresh token itself has been revoked or has expired), the token manager falls back to re-running the original grant. Client Credentials never receives a refresh token; that flow always re-runs the client-credentials grant.

#### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again, and neither does a call that carries its own `Authorization` header.

#### PKCE

The authorization code and OpenID Connect flows use PKCE with S256 (RFC 7636). `build_authorization_url` adds the `code_challenge` to the URL and keeps the matching verifier in the authenticator, and `exchange_code` sends it as `code_verifier`. Build the URL and exchange the code on the same authenticator.

#### Token caching

The token manager caches the access token in memory and refreshes it before its declared expiry, by one safety margin of `60` seconds or half of the token's lifetime, whichever is smaller. The margin avoids a race where a token returned by `/token` could be rejected by the API moments later because the clocks of the two services drift. A token valid for 60 seconds is therefore reused for 30 seconds. A token response without `expires_in` is cached until the API answers 401 or the token is invalidated.

#### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `set_token_listener` hands you after every grant and refresh, and give it to `restore_token` before the first call. `set_token_params` adds parameters such as `audience` to every token request. `revoke_token` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out. The URL is the argument of the call, or else the one set with `set_revocation_url`, which starts as the `x-revocation-url` of the security scheme; with neither, the call fails and nothing is sent. A refused revocation keeps the token, so the call can be repeated.

#### Client authentication method

OAuth2 clients can transmit their `client_id` and `client_secret` to the token endpoint two ways (RFC 6749 §2.3.1):

- `:body` (default) sends them as `application/x-www-form-urlencoded` parameters in the request body.
- `:basic` sends them as an HTTP Basic `Authorization` header.

Override the default if your authorization server only accepts one form:

```elixir file
defmodule BasicClientAuthentication do
  def authenticator do
    PetstoreClient.Auth.OAuth.OAuth2ClientCredentialsAuthenticator.new(
      "https://api.example.com", "client-id", "client-secret", "https://auth.example.com/token", [],
      client_auth_method: :basic)
  end
end
```

## Servers

If the OpenAPI spec defines multiple servers, the generated `PetstoreClient.Servers` module exposes each as a `server_N/0` function returning a `ServerConfiguration`, plus a `PetstoreClient.Servers.all/0` list. A server the spec gives a name is also found by that name with `Servers.by_name("name")`, which fails with `ArgumentError` when no server has the name. Pass the desired server's URL to the client:

```elixir file
defmodule ServerClient do
  def client do
    url = PetstoreClient.Servers.server_0() |> PetstoreClient.ServerConfiguration.url()
    PetstoreClient.Client.with_token(url, "your-token")
  end
end
```

## Testing

The `Authenticator` behaviour is the seam for tests: substitute a fake authenticator that returns a known header map, and assert your code calls the API the way you expect.

```elixir file
defmodule FakeAuthenticator do
  @behaviour PetstoreClient.Auth.Authenticator

  defstruct []

  @impl true
  def host(_), do: "https://api.example.com"

  @impl true
  def auth_headers(_), do: %{"Authorization" => "Bearer test-token"}

  @impl true
  def query_params(_), do: %{}

  @impl true
  def cookie_params(_), do: %{}
end

defmodule FakeClient do
  def client, do: PetstoreClient.Client.new(%FakeAuthenticator{})
end
```

## Error Handling

Every failure the SDK raises or returns is one of the exceptions listed by `PetstoreClient.Errors.OpenAPIException.exceptions/0`, and `PetstoreClient.Errors.OpenAPIException.open_api_error?/1` is true for each of them: that is the root to catch last. Every error for an HTTP response or a network failure derives from `ApiException`; encoding and decoding failures are `SerializationException`, and the token flows add `OAuth2ServerException` (the token endpoint answered 4xx or 5xx) and `OAuth2TokenException` (it answered unusably). The error hierarchy is:

- `OpenAPIException` (root grouping: `exceptions/0` and `open_api_error?/1`)
  - `SerializationException` (a body could not be encoded or decoded)
  - `OAuth2ServerException` (token endpoint answered 4xx or 5xx)
  - `OAuth2TokenException` (token endpoint answered unusably)
  - `ApiException` (an HTTP response or a network failure)
    - `ClientException` (4xx)
      - `BadRequestException` (400)
      - `UnauthorizedException` (401)
      - `ForbiddenException` (403)
      - `NotFoundException` (404)
      - `ConflictException` (409)
      - `UnprocessableEntityException` (422)
      - `TooManyRequestsException` (429)
      - `PaymentRequiredException` (402)
      - `MethodNotAllowedException` (405)
      - `RequestTimeoutException` (408)
      - `GoneException` (410)
      - `PayloadTooLargeException` (413)
      - `UnsupportedMediaTypeException` (415)
      - `LockedException` (423)
    - `ServerException` (5xx)
      - `InternalServerErrorException` (500)
      - `NotImplementedException` (501)
      - `BadGatewayException` (502)
      - `ServiceUnavailableException` (503)
      - `GatewayTimeoutException` (504)
    - `NetworkException` (no HTTP response, status 0)
      - `NetworkTimeoutException` (the request timed out, status 0)

```elixir file
defmodule ErrorHandling do
  def create_adoption_or_report(client, adoption, options \\ nil) do
    case PetstoreClient.Api.AdoptionsApi.create_adoption(client.adoptions, adoption, options) do
      {:ok, result} ->
        IO.inspect(result)

      {:error, %PetstoreClient.Errors.NotFoundException{} = e} ->
        IO.puts("Not found: #{e.message}")

      # Elixir has no inheritance: each error in the hierarchy above has a
      # predicate that is true for it and for every error below it.
      {:error, e} ->
        cond do
          PetstoreClient.Errors.ClientException.client_error?(e) ->
            IO.puts("Client error #{e.status_code}: #{e.message}")

          PetstoreClient.Errors.ServerException.server_error?(e) ->
            IO.puts("Server error: #{e.message}")

          PetstoreClient.Errors.OpenAPIException.open_api_error?(e) ->
            IO.puts("SDK error: #{Exception.message(e)}")

          true ->
            IO.puts("Error: #{Exception.message(e)}")
        end
    end
  end
end
```

An error that answers a request carries `request_method` (`"GET"`) and `request_path` (the path without the query string); its message has a `Request: GET /path` line after the status line.

The text of an `ApiException` (`Exception.message/1`) cuts the response body at 1 KiB with a `... (N more bytes)` suffix, writes control characters as `\xNN`, and masks credential response headers (`Authorization`, `Cookie`, `Set-Cookie`, `WWW-Authenticate` and any name containing key, token or secret). The full body stays on `response_body` and the full headers on `response_headers`.

## Configuration

### Custom Transport Options

```elixir file
defmodule ProxiedClient do
  def client do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", "your-token")

    transport =
      PetstoreClient.TransportOptions.new(
        proxy: "http://proxy:3128",
        timeout: 5000
      )

    PetstoreClient.Client.new(authenticator, transport)
  end
end
```

### Retries

`max_retries` on `TransportOptions` is how many times a failed call is tried again (default `2`; `0` turns retries off). A call is retried after a network error that happened before any response, and after a response with status 408, 409, 429 or 500 to 599 other than 501 (a timeout, 400, 401, 403, 404, 422 and 501 are not retried). The wait starts at 0.5 s and doubles up to 8 s, less up to 25% jitter; a `Retry-After` header (seconds or an HTTP date) replaces it, capped at 60 s. Every retry is a fresh request: headers, authentication included, are rebuilt. Retries share the single end-to-end `timeout` and never extend it. `should_retry` in the per-call options is given each failed attempt and the decision of the SDK, and its answer decides for that call. An operation whose document sets `x-fern-retries` with `disabled: true` is sent once.

```elixir file
defmodule NoRetriesClient do
  def client do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", "your-token")
    transport = PetstoreClient.TransportOptions.new(max_retries: 0)
    PetstoreClient.Client.new(authenticator, transport)
  end
end
```

`PetstoreClient.TransportOptions.new(clock: MyClock)` injects the clock the SDK reads time from and waits on: a module that implements the `PetstoreClient.Clock` behaviour (by default `PetstoreClient.Clock.System`), which supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. `PetstoreClient.TransportOptions.new(jitter: false)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

`TransportOptions.new(content_decoders: [{name, decoder}])` registers a response decoder for a `Content-Encoding` the SDK has no codec for: on a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with it is decoded through the decoder, a function from the encoded body bytes to the decoded bytes.

`TransportOptions.new(max_response_bytes: n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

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

Pagination covers the token cursor, id cursor, offset, page number, `Link` header and next URL in the body styles. The override option and the vendor hints are as described in the readme.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

Pass Req options such as an `:adapter` function or a `:plug` through `req_options`. The SDK's own settings (timeouts, redirect policy, proxy, TLS, user agent) are applied on top, and the SDK never closes anything you supply. Combining `:connect_options` or `:finch` with `proxy`, `ca_cert_path` or `verify_ssl: false` raises `ArgumentError`.

```elixir file
defmodule AdapterClient do
  def client do
    authenticator = PetstoreClient.Auth.BearerAuthenticator.new("https://api.example.com", "your-token")
    adapter = fn request -> {request, Req.Response.new(status: 200)} end
    transport = PetstoreClient.TransportOptions.new(req_options: [adapter: adapter])
    PetstoreClient.Client.new(authenticator, transport)
  end
end
```

### Cancellation

Every operation takes a `:cancellation_token` option in its trailing `opts` (a `PetstoreClient.CancellationToken`, next to the per-call options above). A client-level token goes in `TransportOptions.new(cancellation_token: token)` and is merged with the per-call token; either one cancels the call, and a streamed body for its whole life (the next read raises `CancelledException`). A cancelled call returns `{:error, %PetstoreClient.Errors.CancelledException{}}` (the bang form raises it), never `NetworkTimeoutException`, and a call whose token is already cancelled sends nothing.

```elixir file
defmodule Cancelling do
  def call(client) do
    token = PetstoreClient.CancellationToken.new()
    {:ok, _timer} = :timer.apply_after(2_000, PetstoreClient.CancellationToken, :cancel, [token])
    PetstoreClient.Api.DocumentsApi.search_documents(client.documents, nil, cancellation_token: token)
  end
end
```

### Per-call options

`PetstoreClient.Client.new(authenticator, nil, [], default_query_params: map)` sets query parameters for every request; one the call sends itself wins.

Every operation takes an optional options struct, even one with no query, header, form or cookie parameter. It carries `timeout` (milliseconds), `headers` (a map), `omit_headers` (a list of names), `max_retries`, `raw_query`, `raw_body`, `request_url` and `should_retry`; there is no per-call credential. The same settings can be passed as `:timeout`, `:headers`, `:omit_headers`, `:max_retries`, `:raw_query`, `:raw_body`, `:request_url` and `:should_retry` in the trailing `opts` keyword list, which wins over the struct. Each replaces the client's own setting for that one call. `raw_query` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent. `raw_body` is a map from a field name to any JSON value; see Undocumented fields and endpoints. `omit_headers` and `request_url` are described in Request controls.

```elixir file
defmodule PerCall do
  def call(client) do
    options = %PetstoreClient.Api.Options.SearchDocumentsOptions{timeout: 5_000, headers: %{"X-Trace" => "1"}, max_retries: 0}
    PetstoreClient.Api.DocumentsApi.search_documents(client.documents, options)
    PetstoreClient.Api.DocumentsApi.search_documents(client.documents, nil, timeout: 5_000)
  end
end
```

### Undocumented fields and endpoints

Send a field the document does not declare with `raw_body` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `credential_origins` allows other origins for one call.

```elixir file
defmodule RawBody do
  def call(client) do
    options = %PetstoreClient.Api.Options.SearchDocumentsOptions{raw_body: %{"note" => "extra"}}
    PetstoreClient.Api.DocumentsApi.search_documents(client.documents, options)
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

### Raw responses, timeouts and the request id

Every operation has a `..._with_http_info` variant that returns an `ApiResult` with the status code, the headers, the raw body and the decoded data; it is the way to read a response header. `timeout` on the transport options is one end-to-end budget in milliseconds for the whole call (default 60000), and a call that exceeds it fails with `NetworkTimeoutException`. `TransportOptions.new(inject_request_id: true)` adds a unique `X-Request-ID` header to every request unless you set your own.

`TransportOptions.new(idempotency_header: "Idempotency-Key")` (off by default) adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE; every retry of the call sends the same value, and a key you send yourself is kept.

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `ArgumentError` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you.

### Closing the client

`PetstoreClient.Client.close(client)` closes the client, and closing it twice does nothing more. The client is marked closed at once, so a call that starts afterwards fails with `RuntimeError`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes a Req `:adapter` you supplied.

### Response compression, logging and versioning

A compressed response is decoded for you, and [README.md](README.md) lists the encodings. The SDK logs nothing unless you add the logging hook; the README shows how, and lists the fields it writes. The package follows semantic versioning.

### Hooks and telemetry

Every operation calls one small, optional hook around the call. The hook can edit the request headers before the request is sent and observe the status or the error afterwards, and without a hook set the call does nothing extra.

A hook is a module that implements the `PetstoreClient.CallHook` behaviour, or `{module, opts}`. `start(info, headers)` returns the headers to send and a state, or `nil`. `info` is a `CallInfo` (`operation_id`, `method`, `url_template`, `url`, `server_address`, `clock`), `headers` is the final request header map and `outcome` is a `CallOutcome` (`status_code`, `headers`, `error`, `duration`). `start` runs once per call, `finish(state, outcome)` exactly once on every way the call can end, an error raised by `start` reaches the caller and an error raised by `finish` is swallowed. A hook that defines the optional `retry(state, info)` is told of each retry before its wait with a `RetryInfo` (`attempt`, `delay`, `status_code`, `error`). `CallHook.chain([first, second])` runs several hooks in order.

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

For OpenTelemetry the SDK ships no adapter, and the README shows a `TelemetryCallHook` recipe that records one span, one request count and one duration per call.

## API Methods

Each API group is exposed as a typed field on the client (e.g., `client.adoptions`). API classes have methods that correspond to OpenAPI operations, accepting typed request parameters and returning typed response models.

## Models

Models are generated as Elixir structs under the `PetstoreClient.Models` namespace. A property the spec marks required (and that has no default) is an enforced key: the struct cannot be built without it.

```elixir file
defmodule ModelCopy do
  def copy_of(%PetstoreClient.Models.AccessRefusal{} = model) do
    %{model | error: model.error}
  end
end
```

Models never change in place. Make a changed copy with the struct update syntax: `%{model | name: "new"}`.

## Binary / File Uploads

A raw binary request body is a `BodySource` (see Streaming). Multipart file parameters are typed as `BodySource` (`[BodySource.t()]` for a multi-file field), the same type as a raw binary body, and are streamed (see Streaming). A binary response body is returned as a `ByteStream`, an `Enumerable` of binaries (see Streaming).

## Comment Style

Never place a comment on the same line as code. Use `#` comments; `@moduledoc` and `@doc` are fine.

```good
# This explains the logic
x = 1
```

```bad
x = 1  # This explains the logic
```
