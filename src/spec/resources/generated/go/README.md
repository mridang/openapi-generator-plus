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

### Tooling

```bash
# Format (gofmt is built into the Go toolchain)
go fmt ./...
gofumpt -w .

# Static analysis
go vet ./...

# Lint (runs errcheck, govet, ineffassign, staticcheck and unused)
golangci-lint run
```

## Installation

```bash
go get petstore
```

## Usage

```go statements
import (
	"os"

	"petstore/pkg"
)

client, err := petstore.NewClientWithToken(os.Getenv("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL"), os.Getenv("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"), nil)
if err != nil {
	return err
}
defer func() { _ = client.Close() }()
```

Close the client to release its connections: requests already in flight finish, a request sent afterwards returns `ErrClientClosed`, and a second `Close` does nothing. Streams that are still open are cancelled. Cancel a single request through its context. Errors satisfy the `OpenAPIException` interface; `NetworkException` and `NetworkTimeoutException` mean no HTTP response arrived, and `TooManyRequestsException` is HTTP 429. See [SKILLS.md](SKILLS.md) for authentication, servers and error handling.

## Configuration

### Raw responses

Every operation has a `...WithHTTPInfo` variant returning an `*ApiResult[T]` with `StatusCode`, `Data`, `RawBody` and `Headers`. It is the way to read a response header: `Headers.Get(name)` returns one value (for `Set-Cookie`, the first line) and `Headers.Values(name)` returns every line of a repeated header. An operation whose success response declares headers also has an `options.<Operation>ResponseHeaders` type; `options.New<Operation>ResponseHeadersFrom(result.Headers)` reads them in their declared types. A 4xx, 5xx or default response that declares headers has its own `options.<Operation><Status>ResponseHeaders` type, where the status is the code (404), Client for 4XX, Server for 5XX or Default, read the same way from the error's response headers.

### Timeouts

`NewTransportOptionsBuilder().Timeout(&ms)` sets one end-to-end budget in milliseconds (a positive integer) for the whole call, redirects and retries included. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms; `Timeout(nil)` asks for none.

`NewTransportOptionsBuilder().MaxResponseBytes(&n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Retries

A failed request is retried automatically, up to `MaxRetries` times (default 2; `MaxRetries(0)` disables retries). The retry applies to a network error that happened before a response and to the statuses 408, 409, 429 and 500-599 except 501. The wait starts at 0.5 seconds, doubles up to 8 seconds and loses up to 25% to jitter; a `Retry-After` header (seconds or an HTTP date, capped at 60 seconds) replaces it. The retries never extend the end-to-end `Timeout`: a wait that would outlast it ends the retries and the last failure is returned. Cancelling the context stops them. Every retry is a fresh request, so the authentication headers are applied again. A request whose body is a single-use `BodySource`, or a multipart body with a single-use file part, is sent once and never retried.

```go file
import "petstore/pkg"

func newTransport() (*petstore.TransportOptions, error) {
	return petstore.NewTransportOptionsBuilder().
		MaxRetries(5).
		Build()
}
```

`petstore.WithClock(clock)`, a client option passed to any `NewClient` constructor, injects the clock the SDK reads time from and waits on: a `Clock` (by default the system clock) that supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. A call hook reads the same clock as `CallInfo.Clock`. `petstore.NewTransportOptionsBuilder().Jitter(false)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Expired tokens

A 401 on a request authenticated by an OAuth2 or OpenID Connect authenticator is handled separately: the cached access token is dropped (`InvalidateAccessToken`, the refresh token is kept) and the request is replayed once with new headers; a second 401 is returned as an `UnauthorizedException`. API key, basic and bearer authenticators never replay.

### Request id

The SDK sends no request id by default. Set `NewTransportOptionsBuilder().InjectRequestID(true)` and it adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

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

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered method. It has a `<operation>Stream` method that takes the operation's parameters, its options object and the call options, and returns a `*JsonLinesStream[T]` of the schema type or a `*SseStream[T]` of `ServerSentEvent[T]` (`ID`, `Event`, `Data`, `Retry` and the `Raw` data text; `T` is the schema of the `data`, or a string). Range over its `All()` method, and close it when you stop early. A JSON Lines line or JSON sequence record that does not decode, and a line or event longer than `WithMaxEventBytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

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
`Build()` with `ErrInvalidProxyURL`: configure those on your own transport.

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

### Operations and OAuth scopes

Each operation is listed with the OAuth scopes its security requirement declares. An operation whose accepted schemes name no scope lists none, and sends the scopes the authenticator is configured with.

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

Each security scheme has an authenticator of its own in `pkg/auth` (`pkg/auth/oauth` for OAuth2 and OpenID Connect), and its constructor resolves credentials the same way. A credential you pass wins. An empty string is read once, when the authenticator is built, from the variable of that scheme, and an empty variable counts as unset. A credential found in neither place returns an error that matches `auth.ErrMissingCredential` (and, for a Bearer scheme, `auth.ErrInvalidBearerToken`) and names the variable, so the client fails when it is built and not on the first request. To hold a credential for several security schemes in one client, build it with `NewClientWithCredentials(host, petstore.Credentials{...}, transportOptions)`: `Credentials` has one optional `Authenticator` field per scheme, named after the scheme. Each operation uses the credential of the scheme its spec requires (the first scheme it accepts, in spec order, that you set), never one of a scheme it does not accept, and an operation declared without security sends none. A call cannot override the scheme. A Bearer scheme also has a `New<Scheme>AuthenticatorWithProvider(host, provider)` constructor, which asks the provider for the token on every request and reads no variable.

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

### Per-call options

Every operation takes any number of `RequestOption` values as its last arguments, including an operation with no parameters and no security, which has no options struct of its own: `WithTimeout` (one end-to-end budget of at least one millisecond, retries included), `WithHeaders` (they replace a default header of the same name) and `WithMaxRetries` (at least 0; `0` turns retrying off for the call). `WithRawQuery` appends query text after the encoded query parameters exactly as written, for a parameter the specification does not declare; it may hold only URL query characters and complete percent-encodings, and anything else is refused before the request is sent. An operation that declares several request content types also takes `WithRequestContentType`. An option you leave out keeps the client's setting.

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

### Errors

An API error (`ApiException` and every subclass) carries `StatusCode()`, `ResponseHeaders()`, `ResponseBody()`, `ErrorBody()`, and the request it answers: `RequestMethod()` and `RequestPath()` (the path without its query string). `Error()` shows them on a `Request: METHOD /path` line before the status code. `NetworkException` and `NetworkTimeoutException` carry them too.

### Operations with several success responses

When an operation declares more than one 2xx response with different schemas, it returns a union (a generated `<Operation>Response` type), and the body is decoded by the status code the server answered with, never by guessing from its shape. Read the variant with `As<Variant>()` or test it with `Is<Variant>()`.

### Models are immutable

A model is a plain struct, and every property has a `With<Property>` method with a value receiver that returns a changed copy, so the original is never touched; an optional or nullable property also has `Without<Property>`. The copy is shallow: a slice or a map in the copy is the same one the original holds, so clone it before you change it in place.

### Logging and tracing

The SDK writes no log lines. To log requests, pass your own `http.RoundTripper` with `TransportOptionsBuilder.RoundTripper` or your own `ApiClient`; every `String` form of an authenticator and an error masks credentials. The current trace context is sent as `traceparent` and `tracestate` request headers once you register a propagator with `SetTraceContextPropagator`.

### Response compression

Requests advertise `Accept-Encoding: gzip, deflate, br, zstd` unless you set your own, and the SDK decodes `gzip`, `deflate`, `br` and `zstd` responses before it reads them, dropping `Content-Encoding` and `Content-Length` from the headers it returns. A response in another encoding is returned as it arrived.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `NewTransportOptionsBuilder().ContentDecoder("zstd", func(encoded []byte) ([]byte, error) { return zstd.Decompress(nil, encoded) })`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Versioning and supported Go

The module version follows semantic versioning; the clients, the `RequestOption` functions, the `opts` option structs, the models and the errors are the public API, and an unexported name is private. Go is supported from the oldest release that has not reached end of life; the floor moves up when a release does.

### Behaviours to know

- Optional and nullable: an optional property that is absent and one that is `null` both read as a nil pointer, and a nil pointer is left out when a model is encoded, so a decoded `null` is not sent again. An optional nullable property that has a schema default is a `models.Nullable[T]` instead, so the three states stay apart: absent writes the default, `null` writes `null` and a value writes the value. A required, nullable property is the exception: the key must be present, `null` is kept, and encoding writes it. A required nullable query parameter is kept the same way: when its value is `nil` the key is still sent, with an empty value (`?key=`).
- Unknown values fail loudly: an enum value or a discriminator value the SDK does not know returns an error that names the value; it is never coerced to a default.
- Repeated response headers keep every value and are never joined. `Get` returns the first value of a header and `Values` returns every value, in the order received, so a `Set-Cookie` whose `Expires` contains a comma comes back intact. Names match without regard to case.
- `Configuration` (base URL, default headers) and `TransportOptions` (timeout, proxy, TLS, retries) stay separate objects: the client builds the first from the authenticator's host and takes the second as an argument.

## Build

```bash
go build ./...
```

## Test

```bash
go test ./...
```

## Dependency audit

```bash
make audit
```

Fails when a dependency has a known vulnerability (`govulncheck`, only the vulnerable code the module actually calls).

## Module

- Module: `petstore`
- Version: `2.4.1`
- License: Apache-2.0

## Caveats

### Decimal / `format: number` precision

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

Request and response bodies in `application/xml` and the XML `nodeType`
keyword are not generated (#70, #88). An operation that only declares XML has
no usable body in this SDK.

### Link Objects

OpenAPI Link Objects are ignored (#78).

### Mutual TLS security schemes

`mutualTLS` security schemes produce no authenticator (#90). Configure a client
certificate on your own `http.Client` or `http.RoundTripper` and pass it with
`TransportOptionsBuilder.HttpClient(...)` or `TransportOptionsBuilder.RoundTripper(...)`.

### Conditional-required validation (`dependentRequired` / `dependentSchemas`)

JSON Schema 2019-09 keywords for "if field X is present, field Y is
also required" are **not enforced** by this SDK. No mainstream
OpenAPI client codegen implements them. The server is the authoritative
validator; if you want client-side checking, plug in a JSON Schema
validator library for your language.

### SOCKS proxies

`TransportOptionsBuilder.Proxy(...)` accepts only `http://` and `https://` URLs.
`Build()` refuses an empty string; to send requests without a proxy, call
`TransportOptionsBuilder.ClearProxy()`. Passing a `socks://`, `socks4://`, or `socks5://` scheme is rejected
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
