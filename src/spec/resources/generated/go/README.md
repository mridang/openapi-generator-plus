# Swagger Petstore - OpenAPI 3.0 SDK

Auto-generated Go SDK client for the Swagger Petstore - OpenAPI 3.0 API.

## API information

Pets, owners and orders for integration tests

- **Contact:** Petstore API support
- **Contact email:** support@example.com
- **Contact URL:** https://example.com/support
- **License:** Apache 2.0 (https://spdx.org/licenses/Apache-2.0.html)
- **Terms of service:** https://example.com/terms

## Requirements

- Go 1.26+
- [`gofumpt`](https://github.com/mvdan/gofumpt) — stricter formatter (superset of `gofmt`)
- [`golangci-lint`](https://golangci-lint.run/) — linter aggregator (the generated `.golangci.yml` runs its default linters: `errcheck`, `govet`, `ineffassign`, `staticcheck`, `unused`, over the generated sources as well)

## Installation

```bash
go get petstore
```

## Usage

```go statements
import (
	"log"
	"os"

	"petstore/pkg"
)

host := os.Getenv("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL")
if host == "" {
	log.Fatal("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL is not set")
}
token := os.Getenv("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN")
if token == "" {
	log.Fatal("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN is not set")
}
client, err := petstore.NewClientWithToken(host, token, nil)
if err != nil {
	return err
}
defer func() { _ = client.Close() }()
```

Cancel a single request through its context. Errors satisfy the `OpenAPIException` interface; `NetworkException` and `NetworkTimeoutException` mean no HTTP response arrived, and `TooManyRequestsException` is HTTP 429. See [SKILLS.md](SKILLS.md) for authentication, servers and error handling.

### Raw responses

Every operation has a `...WithHTTPInfo` variant returning an `*ApiResult[T]` with `StatusCode`, `Data`, `RawBody` and `Headers`. It is the way to read a response header: `Headers.Get(name)` returns one value (for `Set-Cookie`, the first line) and `Headers.Values(name)` returns every line of a repeated header. An operation whose success response declares headers also has an `options.<Operation>ResponseHeaders` type; `options.New<Operation>ResponseHeadersFrom(result.Headers)` reads them in their declared types. A 4xx, 5xx or default response that declares headers has its own `options.<Operation><Status>ResponseHeaders` type, where the status is the code (404), Client for 4XX, Server for 5XX or Default, read the same way from the error's response headers.

### Timeouts

`NewTransportOptionsBuilder().Timeout(&ms)` sets one end-to-end budget in milliseconds for the whole call: the connection, every redirect, every retry and the response body. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms, and `nil` waits indefinitely.

`NewTransportOptionsBuilder().MaxResponseBytes(&n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Automatic retries

A failed request is retried automatically, up to `MaxRetries` times (default 2; `MaxRetries(0)` disables retries). The retry applies to a network error that happened before a response and to the statuses 408, 409, 429 and 500-599 except 501. The wait starts at 0.5 seconds, doubles up to 8 seconds and loses up to 25% to jitter; a `Retry-After` header (seconds or an HTTP date, capped at 60 seconds) replaces it. A `Retry-After-Ms` header (milliseconds, at most 60 seconds) is read before it, and an `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. The retries never extend the end-to-end `Timeout`: a wait that would outlast it ends the retries and the last failure is returned. Cancelling the context stops them. Every retry is a fresh request, so the authentication headers are applied again. A request whose body is a single-use `BodySource`, or a multipart body with a single-use file part, is sent once and never retried.

`WithShouldRetry` in the per-call options decides for one call. It is given the failed attempt (a `RetryInfo`) and whether the SDK would send it again, and its answer replaces that decision: `false` stops, `true` retries a status or a dropped connection the SDK would not retry. It is asked only while a retry is still possible, so `MaxRetries`, the timeout and a single-use body keep their limits, and it is not asked after a timeout or for a 401, which the credential renewal answers. A panic in it is not recovered. An operation whose document turns retries off (`x-fern-retries` with `disabled: true`) is sent once, whatever the options say.

```go file
import "petstore/pkg"

func newTransport() (*petstore.TransportOptions, error) {
	return petstore.NewTransportOptionsBuilder().
		MaxRetries(5).
		Build()
}
```

`petstore.WithClock(clock)`, a client option passed to any `NewClient` constructor, injects the clock the SDK reads time from and waits on: a `Clock` (by default the system clock) that supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. A call hook reads the same clock as `CallInfo.Clock`. `petstore.NewTransportOptionsBuilder().Jitter(false)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Idempotency key

Name an idempotency header in the transport options and the SDK adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call and every retry sends the same value. A key you send yourself, in the default or the per-call headers, is kept and repeated the same way. The option is `NewTransportOptionsBuilder().IdempotencyHeader("Idempotency-Key")`, and it is off by default.

### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again unless a challenge callback gives new credentials, and a call that carries its own `Authorization` header is never sent again.

### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `SetTokenListener` hands you after every grant and refresh, and give it to `RestoreToken` before the first call. `SetTokenParams` adds parameters such as `audience` to every token request. `RevokeToken` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out.

### Step-up authentication

An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks the user to sign in again, with a stronger method or more recently (RFC 9470), and `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the description of the call and a client for the authorization server. When it returns an authenticator, the SDK sends the call once more with those credentials and keeps them for later calls. When it returns nothing, the caller gets the error of the API.

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/auth"
)

// Your own sign-in: it sends the user to the authorization server and returns the new access token.
type SignIn func(ctx context.Context, acrValues string, maxAge *int, scope string) (string, error)

func newStepUpClient(host, token string, signIn SignIn) (*petstore.Client, error) {
	authenticator, err := auth.NewBearerAuthenticator(host, token)
	if err != nil {
		return nil, err
	}
	authenticator.SetChallengeCallback(func(ctx context.Context, challenge auth.AuthenticationChallenge, call petstore.CallInfo, authServer *auth.AuthServerClient) (auth.Authenticator, error) {
		// Any other challenge keeps its error.
		if challenge.Error != "insufficient_user_authentication" && challenge.Error != "insufficient_scope" {
			return nil, nil
		}
		newToken, err := signIn(ctx, challenge.AcrValues, challenge.MaxAge, challenge.Scope)
		if err != nil {
			return nil, err
		}
		return auth.NewBearerAuthenticator(host, newToken)
	})
	return petstore.NewClientWithAuthenticator(authenticator, nil), nil
}
```

Calls that meet the same challenge at the same time wait for one run of the callback and share its answer, and the time it takes does not count against the timeout of the call. An error it raises reaches the caller. A call is sent again once at most, and never when its body can be sent only once or when it carries its own `Authorization` header. When the API later refuses the new credentials with 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not use the client it answers for.

### Client-initiated backchannel authentication (CIBA)

With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback is enough to build one. The callback below asks the authorization server to contact the user, then polls the token endpoint at the pace the server sets and returns the new token. Set it on the authenticator as in the section above. The client it is given posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test can replace the wait.

```go file
import (
	"context"
	"errors"
	"fmt"
	"time"

	"petstore/pkg"
	"petstore/pkg/auth"
)

func backchannelSignIn(host, backchannelURL, tokenURL, clientID, clientSecret, loginHint string) auth.ChallengeCallback {
	return func(ctx context.Context, challenge auth.AuthenticationChallenge, call petstore.CallInfo, authServer *auth.AuthServerClient) (auth.Authenticator, error) {
		// Any other challenge keeps its error.
		if challenge.Error != "insufficient_user_authentication" {
			return nil, nil
		}

		// Ask the authorization server to contact the user.
		request := map[string]string{
			"client_id":       clientID,
			"client_secret":   clientSecret,
			"login_hint":      loginHint,
			"scope":           "openid",
			"binding_message": "Approve " + call.OperationID,
		}
		if challenge.AcrValues != "" {
			request["acr_values"] = challenge.AcrValues
		}
		started, err := authServer.PostForm(ctx, backchannelURL, request)
		if err != nil {
			return nil, err
		}

		// Poll the token endpoint until the user has answered.
		poll := map[string]string{
			"grant_type":    "urn:openid:params:grant-type:ciba",
			"auth_req_id":   fmt.Sprint(started["auth_req_id"]),
			"client_id":     clientID,
			"client_secret": clientSecret,
		}
		interval := 5 * time.Second
		if seconds, ok := started["interval"].(float64); ok {
			interval = time.Duration(seconds) * time.Second
		}
		for {
			if err := call.Clock.Sleep(ctx, interval); err != nil {
				return nil, err
			}
			token, err := authServer.PostForm(ctx, tokenURL, poll)
			if err == nil {
				return auth.NewBearerAuthenticator(host, fmt.Sprint(token["access_token"]))
			}
			var refusal *petstore.OAuth2ServerException
			if !errors.As(err, &refusal) {
				return nil, err
			}
			switch refusal.Code() {
			case "slow_down":
				// The server asks for five more seconds between two polls.
				interval += 5 * time.Second
			case "expired_token":
				// The user did not answer in time, so the caller gets the error of the API.
				return nil, nil
			case "authorization_pending":
			default:
				// Any other refusal, such as access_denied, reaches the caller.
				return nil, err
			}
		}
	}
}
```

### Request id

The SDK sends no request id by default. `NewTransportOptionsBuilder().InjectRequestID(true)` adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

### Cancellation

Every operation takes a `ctx context.Context` as its first parameter.
Cancelling it aborts the request, and the error satisfies
`errors.Is(err, context.Canceled)`; it is distinct from the
`NetworkTimeoutException` raised when the transport timeout elapses.
`NewTransportOptionsBuilder().Context(ctx)` sets a client-level context, merged
with the call context: cancelling it cancels every call of the client in flight
and refuses the later ones. It covers a streamed body for its whole life:
cancelling it while the body is open aborts the connection, and the next read
returns the same error. `Close()` cancels
only the streams that are still open: it is graceful otherwise, so a request in
flight finishes.

### Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns a `ByteStream` instead of the whole body in memory, so a large download never has to fit in memory. The call returns as soon as the response headers arrive, and the body is read as you consume it. A `ByteStream` has the status code, the lower-cased headers and an idempotent `Close()` that aborts the connection instead of draining it, so close it when you stop early (`defer stream.Close()`). `ReadAll()` reads the rest into memory and leaves the stream closed.

```go file
import (
	"context"
	"fmt"
	"io"
	"os"

	"petstore/pkg"
)

func saveTo(ctx context.Context, client *petstore.Client, petId int64, documentId int64, target string) error {
	stream, err := client.Pet.DownloadPetDocument(ctx, petId, documentId)
	if err != nil {
		return err
	}
	defer func() { _ = stream.Close() }()
	fmt.Println(stream.StatusCode())
	file, err := os.Create(target)
	if err != nil {
		return err
	}
	defer func() { _ = file.Close() }()
	_, err = io.Copy(file, stream)
	return err
}
```

The call `timeout` covers the wait for the response headers and stops there. `IdleTimeout` (on `TransportOptionsBuilder`, default 60 seconds, `0` or `nil` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. Retries, redirects, token refresh and the error contract apply up to the headers exactly as for a buffered call; a request is never retried after the first body byte, and a non-2xx status raises the usual typed error with its body read up to 64 KiB and never returns a stream. A connection reset, or a body that ends before its declared `Content-Length`, raises `StreamException`, a `NetworkException` with status 0. `client.Close()` cancels the streams that are still open, and their next read raises the closed-client error. A custom transport that does not implement `SendStreaming` fails a stream call with `ErrStreamingUnsupported` naming it, and its buffered calls keep working.

An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of buffering the bytes, so a large upload never has to fit in memory. A `BodySource` is replayable, made with `BodyFromBytes(bytes)`, `BodyFromFile(path)`, `BodyFromReadSeeker(stream)` or `BodyFromFactory(factory)` (a factory that opens a fresh stream each time), or single use, made with `BodyFromReader(stream)` (a reader that can seek is replayable). The body is sent as it is read: a known length (bytes, a file, or a length you pass with `WithLength`) goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is read again for a retry after a 5xx, a 429 or a network error and for a 307 or 308 redirect. A single-use body is never retried, so the original error is raised unchanged, and a 307 or 308 is refused with `Refusing to replay a streamed request body`; it is never buffered to make a replay possible. The SDK never closes a stream you pass to `BodyFromReader` and closes the streams it opens itself from a file or a factory. It is replayed for a retry or a redirect only when every file part is replayable. A 401 that refreshes the token follows the same rule, and an event stream request with a single-use body is never reconnected. A multipart file part is a `*BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered method. It has a `<operation>Stream` method that takes the operation's parameters, its options object and the call options, and returns a `*JsonLinesStream[T]` of the schema type or a `*SseStream[T]` of `ServerSentEvent[T]` (`ID`, `Event`, `Data`, `Retry` and the `Raw` data text; `T` is the schema of the `data`, or a string). Range over its `All()` method, and close it when you stop early. A JSON Lines line or JSON sequence record that does not decode or is `null`, and a line or event longer than `WithMaxEventBytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func readItems(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.ExportOrderLinesStream(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for item, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	return nil
}
```

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func readEvents(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.FollowOrdersStream(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for event, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(event.Data)
	}
	return nil
}
```

An event stream reconnects when the connection ends, fails or stays silent for the idle timeout: it asks again with fresh headers and `Last-Event-ID`, waits the server's `retry` value or `WithReconnectDelay` (1 second, doubling to 30 seconds with jitter), and raises the last failure after `WithMaxReconnects` failures in a row without an event (5; 0 for a request with a body; `-1` is unlimited). It never reconnects after a 204, a status other than 408, 429 and 5xx, a response that is not `text/event-stream`, a cancellation or `client.Close()`. An event named `error` raises `ApiException` with the response status and the data as its body, and a comment line such as a heartbeat counts as activity for the idle timeout. The generator option `sseTerminator` names a data value (such as `[DONE]`) that ends the stream and is not delivered. The call options `WithIdleTimeout` and `WithLastEventID` also apply.

### Pagination

An operation that returns a list one page at a time has a `<operation>Pages` method next to its plain method. It takes the same parameters in the same order and returns a `*Paginator[T, C]`, where `T` is the item type and `C` is the type of the cursor parameter. The method sends no request: the first request goes out when you first read an item or a page, and each next request goes out only when you ask for more, so stopping early sends nothing further and leaves nothing to close. Range over `Items()` for the items, or over `Pages()` for `*Page[T, C]` values with `Items`, `NextCursor` and `Result`, an `ApiResult` that holds the status, the headers, the raw body and the decoded body of the page, so the status and headers stay reachable. Iterating again starts again from the starting position.

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
	opts "petstore/pkg/options"
)

func listEverything(ctx context.Context, client *petstore.Client, options *opts.ListPetCatalogOptions) error {
	list := client.Pet.ListPetCatalogPages(ctx, options)
	for item, err := range list.Items() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	for page, err := range list.Pages() {
		if err != nil {
			return err
		}
		fmt.Println(len(page.Items), "items, status", page.Result.StatusCode)
	}
	return nil
}
```

The cursor you pass to the method is the starting position, and the next cursor of a page resumes the list: pass it as the starting cursor of a new call. The page size and every other parameter, option and header are repeated unchanged on each page request, and each page is an ordinary call with its own retries, timeout, redirects, authentication and redaction. An error on a later page is yielded from the read that needed it, after the items of the earlier pages were delivered, and ends the iteration; the SDK never skips a page. A list ends when the next cursor is absent, `nil` or empty, and an empty page with a next cursor continues. A page that returns the cursor that was just sent yields a `PaginationException`, a direct child of `OpenAPIException`, after its items were delivered, instead of looping. There is no total limit and no collect-all: break out of the loop.

How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list that is followed by a `Link` header (`rel="next"`, RFC 8288) takes the next URL from the header of each response. A next URL that leaves the scheme, host or port of the client is refused with `PaginationException` and nothing, no credentials either, is sent to it; such a method has no starting cursor, so it cannot resume.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

`TransportOptionsBuilder.HttpClient(doer)` accepts anything with a
`Do(*http.Request) (*http.Response, error)` method (an `*http.Client`
qualifies) and `TransportOptionsBuilder.RoundTripper(rt)` wraps your
`http.RoundTripper`. The SDK keeps its defaults on top (user agent, headers,
timeout and, around a RoundTripper or an `*http.Client`'s transport, its
redirect policy) and never closes what you supply. Combining a supplied
transport with `Proxy`, `CACertPath` or `VerifySsl(false)` is rejected by
`Build()` with `ErrTransportConflict`: configure those on your own transport.

### Testing your code

Every API group has an interface (`AdoptionsApiInterface`) and the client has one (`Client`, a struct whose group fields are typed as those interfaces), so a test can replace the SDK with a hand-written fake: no mocking library, no network.

```go file
import "petstore/pkg"

// Code under test takes the group interface, never the generated struct.
func use(api petstore.AdoptionsApiInterface) {}

// The fake embeds the interface, so only the operations you fake are written.
type fakeAdoptionsApi struct {
    petstore.AdoptionsApiInterface
}

func example() {
    fake := fakeAdoptionsApi{}
    use(fake)

    client := &petstore.Client{ Adoptions: fake }
    defer client.Close() // a client of fakes holds no transport, so Close returns nil
    _ = client.Adoptions
}
```

A new operation in the API adds a method to the interface, so a fake that implements the whole interface stops compiling after you regenerate; embed the interface so only the operation you fake is written.

### Per-call options

Every operation takes any number of `RequestOption` values as its last arguments, including an operation with no parameters and no security, which has no options struct of its own: `WithTimeout` (one end-to-end budget of at least one millisecond, retries included), `WithHeaders` (they replace a default header of the same name) and `WithMaxRetries` (at least 0; `0` turns retrying off for the call). `WithRawBody` adds fields the specification does not declare to a JSON object body (see below). `WithRawQuery` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent. An operation that declares several request content types also takes `WithRequestContentType`. An option you leave out keeps the client's setting.

```go file
import (
	"time"

	"petstore/pkg"
)

func newCallOptions() []petstore.RequestOption {
	return []petstore.RequestOption{
		petstore.WithTimeout(2 * time.Second),
		petstore.WithHeaders(map[string]string{"X-Trace": "abc"}),
		petstore.WithMaxRetries(0),
		petstore.WithRawQuery("trace=1"),
	}
}
```

Pass them with `callOptions...` after the other arguments of any operation. A client built around your own `ApiClient` never retries, and that client owns its timeout, so for it a per-call timeout only bounds the call's context.

### Undocumented fields and endpoints

Send a field the document does not declare with `WithRawBody` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `Request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `WithCredentialOrigins` allows other origins for one call.

```go file
import (
	"context"

	"petstore/pkg"
)

func newExtraFields() petstore.RequestOption {
	return petstore.WithRawBody(map[string]any{"experimental": true, "tags": []string{"beta"}})
}

func callUndocumented(ctx context.Context, client *petstore.Client) (any, error) {
	result, err := client.Request(ctx, "POST", "/v1/experimental", map[string]any{"verbose": true}, nil, map[string]any{"name": "rex"})
	if err != nil {
		return nil, err
	}
	if result.Data == nil {
		return nil, nil
	}
	return *result.Data, nil
}
```

### Request controls

- **Leave out a default header.** `WithOmitHeaders("X-Team")` sends one call as if neither the configuration nor the transport options held a default header of that name, in any case. A header you set on the call itself, and the credential, are still sent.
- **Call a URL the server returned.** `WithRequestURL(url)` runs an operation against an absolute `http` or `https` URL, such as a saved link or a delta link, and still returns its typed result. The URL takes the place of the base URL, the path and the documented query, so the path and query arguments of that call are not sent. The credential is sent only to the origin (scheme, host and port) of the base URL; your default headers are sent wherever the call goes. On a `...Pages` method the URL is the first page.
- **Build a request without sending it.** Every operation has an `...AsRequest` variant that returns a `BuiltRequest` with `Method`, `URL`, `Headers` and `Body`, for a batch or a sender of your own. It holds the credential, so do not log its headers. Nothing is sent, and the call hook is not called.
- **Read any response as a stream.** Every operation that returns a decoded body has a `...WithStreamingResponse` variant that returns a `*ByteStream` as soon as the headers arrive, with the body unread and undecoded. Close it when you are done.
- **Name an uploaded file.** `BodyFromFile("scan.pdf").WithFilename("invoice.pdf").WithContentType("application/pdf")` sets the filename and the media type of a multipart file part. Without them the part is sent under the name of its field.
- **Number the attempts.** `NewTransportOptionsBuilder().AttemptHeader("X-Attempt-Number")` sends the number of the attempt on every send, `1` for the first, so a server can tell a retry from a first attempt. It is off by default.
- **Compress request bodies.** `NewTransportOptionsBuilder().CompressRequests(true)` sends JSON, form and text bodies gzipped. Streamed and multipart bodies are sent as they are, and a body that a server refuses with 415 is sent once more uncompressed. It is off by default.

### Hooks and telemetry

One optional hook runs around every operation call. It can edit the request headers before the send and observe the status or the error afterwards, and it does nothing when none is set. It runs once per call, however many sends happen inside it (retries, the one replay after a `401`), once for the plain and the `WithHTTPInfo` variant alike, and also when you supply your own transport.

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

type timing struct {
    operation string
}

func (t timing) Finish(outcome petstore.CallOutcome) {
    fmt.Println(t.operation, outcome.StatusCode, outcome.Duration)
}

func newHooked() (*petstore.Client, error) {
    hook := petstore.CallHookFunc(func(ctx context.Context, info petstore.CallInfo, headers map[string]string) (petstore.CallObserver, error) {
        headers["X-Caller"] = "billing"
        return timing{operation: info.OperationID}, nil
    })
    return petstore.NewClientWithToken("https://api.example.com", "your-token", nil, petstore.WithCallHook(hook))
}
```

`Start(ctx, info, headers)` runs after the headers are final (defaults, operation headers, per-call headers, authentication, cookies and the propagated trace context), so it can read and replace any of them; reuse the spelling a header already has. A header it sets is on every send of the call. `info` carries `OperationID` (as written in the spec), `Method`, `URLTemplate`, `URL` (without query string and fragment), `ServerAddress` and `Clock` (the clock the client was built with). It returns the observer to call when the call ends, or `nil`. `Finish(outcome)` runs exactly once on every way the call can end, with `StatusCode` (`0` when no response arrived), the response `Headers` (the zero value when no response arrived; `Get` joins the repeated lines of a header except `Set-Cookie`, which gives its first line, and `Values` returns every line, with each `Set-Cookie` line kept as its own row), the `Error` the caller receives (`nil` on success) and the `Duration` of the call on the client's clock, from just after `Start` returns to the moment the outcome is known (before `Finish` runs), retries and waits included. An error returned by `Start` reaches the caller unchanged, nothing is sent and `Finish` is not called; a panic in `Finish` is recovered. The hook never changes the result or the error of the call. Combine several hooks with `ChainCallHooks(first, second)`: they start in the order given and finish in the reverse order. The hook is also set with `NewConfigurationBuilder().CallHook(hook)`.

`otelhook.New()` in the package `pkg/otelhook` is the hook that records one span, one request count and one duration histogram per call with the OpenTelemetry API. Add `go.opentelemetry.io/otel` to your module (the SDK core does not import it), then pass `otelhook.New()` for the global providers or `otelhook.New(otelhook.WithTracerProvider(tp), otelhook.WithMeterProvider(mp))` for your own.

```go file
import (
	"petstore/pkg"
	"petstore/pkg/otelhook"
)

func newTraced() (*petstore.Client, error) {
	return petstore.NewClientWithToken("https://api.example.com", "your-token", nil, petstore.WithCallHook(otelhook.New()))
}
```

The span is named with the operation id, has kind client and carries `http.request.method`, `url.template`, `server.address`, `http.response.status_code` (only when a response arrived) and `error.type` (only on failure: the status code for a status of 400 or more, otherwise `timeout`, `network_error`, `serialization_error`, `cancelled` or `_OTHER`). The counter `http.client.request.count` (unit `{request}`) and the histogram `http.client.request.duration` (unit `s`) carry the same attributes; the histogram's own count equals the request count. The instrumentation scope is the published package name and the SDK version. The hook writes `traceparent` itself, so it names the client span as its parent. No attribute carries a query string, a header value or a credential.

#### Retry notifications

The observer a hook returns can also take a retry notification. It is called before each wait with the number of the attempt that failed, the wait, the status code (0 when no response arrived) and the error. The number of attempts of a call is one more than the number of notifications. In Go it is the method `Retry(info)` of `RetryObserver`, a `CallObserver` that also has that method; `info` is a `RetryInfo` with `Attempt`, `Delay`, `StatusCode` and `Error`.

### Operation metadata

Every operation carries what the specification says about it: the operation id, the HTTP method, the path template, the tags, the summary, the deprecated flag, the security requirements (the schemes and scopes of each alternative) and the vendor extensions (`x-...`), each value as JSON text.

- **Call hook.** The call information that a hook is told holds these values: `OperationID`, `Method`, `URLTemplate`, `Tags`, `Summary`, `Deprecated`, `Security` and `Extensions`.
- **Documentation.** The documentation comment of every operation method shows its tags, deprecation, security and extensions.
- **Annotation.** Go cannot carry an annotation on a method, so the metadata is in the call information and the documentation only.

To refuse the calls of operations with a tag such as `unsafe`, add a hook that returns an error when the call starts. Nothing is sent, and the caller receives the error.

```go file
import (
	"context"
	"fmt"
	"slices"

	"petstore/pkg"
)

func newRefusing() (*petstore.Client, error) {
	refuseUnsafe := petstore.CallHookFunc(func(_ context.Context, info petstore.CallInfo, _ map[string]string) (petstore.CallObserver, error) {
		if slices.Contains(info.Tags, "unsafe") {
			return nil, fmt.Errorf("%s is tagged unsafe", info.OperationID)
		}
		return nil, nil
	})
	return petstore.NewClientWithToken("https://api.example.com", "your-token", nil, petstore.WithCallHook(refuseUnsafe))
}
```

### Operations and OAuth scopes

Each operation is listed with the OAuth scopes its security requirement declares. An operation whose accepted schemes name no scope lists none, and sends the scopes the authenticator is configured with.

`REFERENCE.md` has an example of every operation.

| Operation | Method and path | OAuth scopes |
| --- | --- | --- |
| `CreateAdoption` | `POST /adoptions` | `adoptions:write` of `adoptionAuth` |
| `FindPetsByStatus` | `GET /pet/findByStatus` | none |
| `GetAdoption` | `GET /adoptions/{adoptionId}` | `adoptions:read` of `adoptionClientAuth` |
| `UploadAdoptionContract` | `PUT /adoptions/{adoptionId}/contract` | none |
| `SearchDocuments` | `GET /search/documents` | none |
| `PingHealth` | `GET /health/ping` | none |
| `ProbeHealth` | `GET /health/probe/{probe}` | none |
| `AcknowledgeNotice` | `POST /notices/acknowledgement` | none |
| `AttachNoticeImage` | `PUT /notices/attachment` | none |
| `AddPet` | `POST /pet` | none |
| `AddPetLabel` | `POST /pet/{petId}/label` | none |
| `AddPetLabelForm` | `POST /pet/{petId}/label` | none |
| `AddPetPhotos` | `POST /pet/{petId}/photos` | none |
| `AddPetTreatment` | `POST /pet/{petId}/treatment` | none |
| `AppendPetNote` | `POST /pet/{petId}/notes/append` | none |
| `AttachPetFiles` | `POST /pet/{petId}/attachments` | none |
| `AttachPetImage` | `POST /pet/{petId}/images` | none |
| `CreateAdoption` | `POST /adoptions` | `adoptions:write` of `adoptionAuth` |
| `DeletePet` | `DELETE /pet/{petId}` | `pets:write` of `machineAuth` |
| `DownloadPetDocument` | `GET /pet/{petId}/documents/{documentId}` | none |
| `FindPetsBornOn` | `GET /pet/born-on/{bornOn}` | none |
| `FindPetsByStatus` | `GET /pet/findByStatus` | none |
| `GetExternalPetInfo` | `GET /pet/{petId}/external` | none |
| `GetMultiServerPetInfo` | `GET /pet/{petId}/multi` | none |
| `GetPetAvatar` | `GET /pet/{petId}/avatar` | none |
| `GetPetAvatarThumbnail` | `GET /pet/{petId}/avatar/thumbnail` | none |
| `GetPetById` | `GET /pet/{petId}` | none |
| `GetPetByName` | `GET /pet/byName/{name}` | none |
| `GetPetByNote` | `GET /pet/byNote` | none |
| `GetPetPassport` | `GET /pet/{petId}/passport` | none |
| `GetPetPhoto` | `GET /pet/{petId}/photos/{photoId}` | none |
| `GetPetPhotoJpeg` | `GET /pet/{petId}/photos/{photoId}` | none |
| `GetPetPhotoPng` | `GET /pet/{petId}/photos/{photoId}` | none |
| `GetPetSummary` | `GET /pet/{petId}/summary/{asOf}` | none |
| `GetPetTag` | `GET /pet/{petId}/tag/{tagName}` | none |
| `GetStagingPetInfo` | `GET /pet/{petId}/staging` | none |
| `ListPetArchive` | `GET /pet/archive` | none |
| `ListPetCatalog` | `GET /pet/catalog` | none |
| `ListPetEvents` | `GET /pet/events` | none |
| `ListPetFeed` | `GET /pet/feed` | none |
| `ListPetMatches` | `GET /pet/matches` | none |
| `ListPetNextUrl` | `GET /pet/next` | none |
| `ListPetNotes` | `GET /pet/notes` | none |
| `ListPetOffsets` | `GET /pet/offsets` | none |
| `ListPetPageNumbers` | `GET /pet/pages` | none |
| `ListPetsAfter` | `GET /pet/after` | none |
| `PostNote` | `POST /notes` | none |
| `PostNoteXml` | `POST /notes` | none |
| `ReadPetAsMachine` | `GET /pet/{petId}/machine-read` | `pets:read` of `machineAuth` |
| `RecordPetCatalogEntry` | `POST /pet/{petId}/catalog-entries` | none |
| `RegisterPetWebhook` | `POST /pet/{petId}/webhooks` | none |
| `SchedulePetReminder` | `POST /pet/{petId}/reminder` | none |
| `SearchPetsByOwner` | `GET /pet/search` | none |
| `SetPetAvatar` | `PUT /pet/{petId}/avatar` | none |
| `SetPetAvatarJpeg` | `PUT /pet/{petId}/avatar` | none |
| `SetPetAvatarPng` | `PUT /pet/{petId}/avatar` | none |
| `SetPetAvatarThumbnail` | `PUT /pet/{petId}/avatar/thumbnail` | none |
| `SetPetPreferences` | `POST /pet/{petId}/preferences` | none |
| `UpdatePet` | `PUT /pet/{petId}` | none |
| `UpdatePetProfile` | `PATCH /pet/{petId}/profile` | none |
| `UploadPetCertificate` | `POST /pet/{petId}/certificate` | none |
| `UploadPetDocument` | `POST /pet/{petId}/documents` | none |
| `UploadPetDocumentOctet` | `POST /pet/{petId}/documents` | none |
| `UploadPetScan` | `PUT /pet/{petId}/scan` | none |
| `GetFallback` | `GET /fallbacks/{fallbackId}` | none |
| `GetMember` | `GET /members/{memberId}` | none |
| `GetProject` | `GET /projects/{projectId}` | none |
| `GetRange` | `GET /ranges/{rangeId}` | none |
| `GetUpstream` | `GET /upstreams/{upstreamId}` | none |
| `TakeLock` | `PUT /locks/{lockId}` | none |
| `AUDITR153` | `GET /store/tickets/audits` | none |
| `AuditShelves` | `GET /store/shelf-audit` | none |
| `CountShelves` | `GET /store/shelf-count` | none |
| `CreateAccount` | `POST /store/account` | none |
| `DeleteOrder` | `DELETE /store/order/{orderId}` | none |
| `ExportOrderLines` | `GET /store/orders/lines` | none |
| `ExportOrderParts` | `GET /store/orders/parts` | none |
| `ExportOrders` | `GET /store/orders/export` | none |
| `ExportOrdersSequence` | `GET /store/orders/sequence` | none |
| `ExportShelves` | `GET /store/shelf-export` | none |
| `FollowOrders` | `GET /store/orders/feed` | none |
| `FollowOrders` | `GET /store/orders/feed` | none |
| `GetAuditTrail` | `GET /store/audit` | none |
| `GetBySwatch` | `GET /store/by-swatch/{pathSwatch}` | none |
| `GetDefaults` | `GET /store/defaults` | none |
| `GetDepartment` | `GET /store/department` | none |
| `GetGroupedCategories` | `GET /store/grouped-categories` | none |
| `GetInventory` | `GET /store/inventory` | none |
| `GetLedgerEntry` | `GET /store/ledgers/{accountId}/{path}` | none |
| `GetMatrix` | `GET /store/matrix` | none |
| `GetMemo` | `GET /store/memos/{memoId}` | none |
| `GetNativeAmount` | `GET /store/native-values/amount` | none |
| `GetNativeValues` | `GET /store/native-values` | none |
| `GetOrderById` | `GET /store/order/{orderId}` | none |
| `GetOrderByTrackingId` | `GET /store/order/by-tracking/{trackingId}` | none |
| `GetStockItem` | `GET /store/stock-item` | none |
| `GetSwatch` | `GET /store/swatch` | none |
| `GetSwatchGroups` | `GET /store/swatch-groups` | none |
| `GetTimestampGroups` | `GET /store/timestamp-groups` | none |
| `GetTree` | `GET /store/tree` | none |
| `GetWorkspace` | `GET /store/workspaces/{quote}` | none |
| `HeadMemo` | `HEAD /store/memos/{memoId}/revisions` | none |
| `ListNativeAmounts` | `GET /store/native-values/amounts` | none |
| `LookupAccount` | `GET /store/account/lookup` | none |
| `OptionsMemo` | `OPTIONS /store/memos/{memoId}/revisions` | none |
| `PatchMemo` | `PATCH /store/memos/{memoId}/revisions` | none |
| `PlaceOrder` | `POST /store/order` | none |
| `PlanShelves` | `POST /store/shelf-plan` | none |
| `ReserveStock` | `POST /store/reservation` | none |
| `SearchStore` | `GET /store/search` | none |
| `SubmitAllowance` | `POST /store/allowance` | none |
| `SubmitTicket` | `POST /store/tickets` | none |
| `SubmitTicket_0` | `POST /store/tickets/resubmissions` | none |
| `TicketsSettings` | `GET /store/tickets/settings/{ticketCode}` | none |
| `TraceMemo` | `TRACE /store/memos/{memoId}/revisions` | none |
| `WatchNotices` | `GET /store/notices` | none |
| `WatchOrderEnvelopes` | `GET /store/orders/envelopes` | none |
| `WatchOrders` | `GET /store/orders/events` | none |
| `GetCurrentTask` | `GET /tasks/current` | none |

### Security schemes

- `petStoreBearer`: A bearer token from the sign-in flow, sent in the Authorization header. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes */ early, and one that holds """ triple quotes.

### Credentials

`NewClientWithToken(host, accessToken, transportOptions)` builds a client with a Bearer token. Each credential is resolved once, when the client is built: the argument you pass wins, then the environment variable (`SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL` for the host, `SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN` for the token); an empty value counts as unset. A host or token that cannot be resolved returns `ErrMissingCredential` there and then, not on the first request. `NewClientWithTokenProvider(host, provider, transportOptions)` takes a function returning the current token instead of a static one; the function runs for every request and receives the context of the call.

Each security scheme has an authenticator of its own in `pkg/auth` (`pkg/auth/oauth` for OAuth2 and OpenID Connect), and its constructor resolves credentials the same way. A credential you pass wins. An empty string is read once, when the authenticator is built, from the variable of that scheme, and an empty variable counts as unset. A credential found in neither place returns an error that matches `auth.ErrMissingCredential` (and, for a Bearer scheme, `auth.ErrInvalidBearerToken`) and names the variable, so the client fails when it is built and not on the first request. A Bearer scheme also has a `New<Scheme>AuthenticatorWithProvider(host, provider)` constructor, which asks the provider for the token on every request and reads no variable.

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

```go file
import (
	"context"
	"os"

	"petstore/pkg"
)

func newClient() (*petstore.Client, error) {
	return petstore.NewClientWithTokenProvider("https://api.example.com", func(ctx context.Context) (string, error) {
		return os.Getenv("API_TOKEN"), nil
	}, nil)
}
```

The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call RequestDeviceAuthorization() to get the user code and verification URI to show to the user, then PollForToken() to wait for the approval.

HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.

### Credentials per security scheme

`NewClientWithCredentials(host, petstore.Credentials{...}, transportOptions)` takes one optional `Authenticator` for each security scheme of the API, in a field named after the scheme. Each operation uses the credential of the first scheme in its own security requirement that you configured, and there is no per-call override. The single authenticator, when there is one, serves an operation none of your scheme credentials matches. An operation that declares no security never sends a credential.

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `ErrInvalidCookie` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you.

### Errors

An API error (`ApiException` and every subclass) carries `StatusCode()`, `ResponseHeaders()`, `ResponseBody()`, `ErrorBody()`, and the request it answers: `RequestMethod()` and `RequestPath()` (the path without its query string). `Error()` shows them on a `Request: METHOD /path` line after the status code. `NetworkException` and `NetworkTimeoutException` carry them too.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

### Operations with several success responses

When an operation declares several 2xx responses with different schemas, it returns a union, and the body is decoded as the schema of the status code the server answered with, never by guessing from its shape. `IsVariant()` tells which schema it holds and `AsVariant()` reads it.

### Models

A model is a plain struct, and every property has a `With<Property>` method with a value receiver that returns a changed copy, so the original is never touched; an optional or nullable property also has `Without<Property>`. The copy is shallow: a slice or a map in the copy is the same one the original holds, so clone it before you change it in place.

### Closing the client

`client.Close()` closes the client, and closing it twice does nothing more. The client is marked closed at once, so a call that starts afterwards fails with `ErrClientClosed`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes an `http.RoundTripper` you supplied.

### Response compression

Requests advertise `Accept-Encoding: gzip, deflate, br, zstd` unless you set your own, and the SDK decodes `gzip`, `deflate`, `br` and `zstd` responses before it reads them, dropping `Content-Encoding` and `Content-Length` from the headers it returns. A response in another encoding is returned as it arrived.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `NewTransportOptionsBuilder().ContentDecoder("zstd", func(encoded []byte) ([]byte, error) { return zstd.Decompress(nil, encoded) })`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Logging

The SDK logs nothing unless you add the logging hook: `petstore.WithCallHook(petstore.NewLoggingCallHook(nil))`. It writes to `slog.Default()`, or to a `*slog.Logger` of your own with `NewLoggingCallHook(logger)`.

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warn record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). At level -8, below debug, it also writes the names of the headers, never their values. The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.RequestBodySize`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `ChainCallHooks`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect `log/slog` to OpenTelemetry in your application.

The current trace context is sent as `traceparent` and `tracestate` request headers once you register a propagator with `SetTraceContextPropagator`.

### Configuration and transport options

`Configuration` holds what belongs to the API (the base URL and the default headers) and `TransportOptions` holds how bytes travel (proxy, TLS, timeout, retries and redirects). They stay two objects on purpose: one transport can serve several APIs, and one API can be reached through different transports.

### Default query parameters

The client option `WithDefaultQueryParams(map)` (or `NewConfigurationBuilder().DefaultQueryParams(map)`) sets query parameters once for every request, for example a tenant or an API version. A value is a string, a number, a boolean or a list of them, and a parameter the call sends itself under the same name wins. Like a default header it goes to every URL the client calls, and never to the OAuth2 token endpoint or the OpenID Connect discovery document.

### Versioning

The version of this package is `2.4.1`. It is the version the generator was given and is not derived from the API document, so raise it when you generate from a changed document. The package follows semantic versioning: the clients, the options, the models and the errors are its public API. The oldest supported runtime is under Requirements, and it moves up when that release reaches its end of life.

## Development

The package has a `Makefile` with a target for each step below.

### Build

```bash
go build ./...
```

### Test

```bash
go test ./...
```

### Format and lint

```bash
# Format (gofmt is built into the Go toolchain)
go fmt ./...
gofumpt -w .

# Static analysis
go vet ./...

# Lint (runs errcheck, govet, ineffassign, staticcheck and unused)
golangci-lint run
```

### Dependency audit

```bash
make audit
```

Fails when a dependency has a known vulnerability (`govulncheck`, only the vulnerable code the module actually calls).

### Package

- Module: `petstore`
- Version: `2.4.1`
- License: Apache-2.0

## Platform notes

A `format: date` value is a `civil.Date` (`cloud.google.com/go/civil`), which has no time of day and no time zone.

## Caveats

### Decimal precision

`format: decimal` fields and parameters are typed as `decimal.Decimal`
from `github.com/shopspring/decimal`. The digits are read from the
JSON text without passing through a `float64`, so exact decimal values
survive deserialization unchanged, and they are written back with every
digit and trailing zero: a `type: number` decimal as a bare JSON number
in plain notation, a `type: string` decimal as a JSON string. You can
safely do arithmetic on prices, balances, and other money-typed fields
using `decimal.Decimal`'s exact operators.

A bare `type: number` with no format, `format: float` and
`format: double` are `float64` (or `float32`), which **cannot**
represent every decimal fraction exactly (`0.1 + 0.2` is
`0.30000000000000004`). Do not use a float-typed field for money.

`format: int64` is unaffected — Go's `int64` natively represents the
full 64-bit range without precision loss.

### Optional and nullable

A property that is optional and a property that is nullable are both a nil pointer, so a missing key and an explicit `null` read the same once decoded, and neither is written back. A property that is required and nullable must be present when decoding and is always written, as `null` when it has no value. A required nullable query parameter is kept the same way: when its value is `nil` the key is still sent, with an empty value (`?key=`). An optional nullable property that has a schema default is a `models.Nullable[T]` instead: absent writes the default, `null` writes `null` and a value writes the value.

A JSON `PATCH` body keeps an absent key, a null and a value apart, so a partial update can leave a property as it is or clear it. A property that is optional and nullable is left out of such a body until it is set, and a null one is written as `null`. No schema default is sent for the caller. Such a property is a `models.Nullable[T]`: its zero value is absent, `models.NewNull[T]()` clears it and `models.NewNullable(value)` sets it.

### Unknown enum values and discriminators

An enum value the document does not list, and a discriminator value that maps to no schema, fail loudly with `SerializationException` when a response is decoded. They are never replaced by a default or kept as a raw value, so generate the SDK again when the API adds a value.

### Response headers

Every line of a header the server repeats is kept as its own value, in the order received, and nothing is joined. Names match without regard to case. `Get(name)` returns the first value and `Values(name)` returns every value, so a `Set-Cookie` whose `Expires` contains a comma comes back intact.

### Schema constraints

The constraints `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`,
`multipleOf`, `minItems` and `maxItems` are validated by the server, and by
the generated models only where Go's model layer does it natively. Go's
`encoding/json` validates types, and the generated models additionally check
that required properties are present, that enum values are declared members
and that `format: uri` and `format: byte` values are well formed. The numeric,
string and array constraints above are not checked on the client; if you want
fast-fail validation before the network round trip, plug in a JSON Schema
validator library.

A `uniqueItems` array is held in a `models.Set[T]` and written in a defined
order, whatever order its members were added in: strings in code point order
and numbers in numeric order, so equal sets always give the same bytes. Do not
rely on the order of any other kind of member.

Constraint validation can be turned on with the `ValidateConstraints` configuration option, which is off by default. The SDK then checks every request body against the `minLength`, `maxLength`, `pattern`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `minItems`, `maxItems`, `minProperties` and `maxProperties` keywords of its schema and of the models it holds before the request is sent, and refuses a body that breaks one with an argument error such as `Invalid request body: label must be at least 2 characters long`. Responses are never checked, and a pattern the regular expression engine cannot compile is not enforced.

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

`mutualTLS` security schemes produce no authenticator. Configure the client certificate on your own `http.RoundTripper` and pass it as described under Custom HTTP client.

### Conditional-required validation (`dependentRequired` / `dependentSchemas`)

JSON Schema 2019-09 keywords for "if field X is present, field Y is
also required" are **not enforced** by this SDK. No mainstream
OpenAPI client codegen implements them. The server is the authoritative
validator; if you want client-side checking, plug in a JSON Schema
validator library for your language.

### SOCKS proxies

`TransportOptionsBuilder.Proxy(...)` accepts only `http://` and `https://` URLs.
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
