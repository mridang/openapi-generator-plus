# Swagger Petstore - OpenAPI 3.0 SDK

Auto-generated TypeScript SDK client for the Swagger Petstore - OpenAPI 3.0 API.

## API information

Pets, owners and orders for integration tests

- **Contact:** Petstore API support
- **Contact email:** support@example.com
- **Contact URL:** https://example.com/support
- **License:** Apache 2.0 (https://spdx.org/licenses/Apache-2.0.html)
- **Terms of service:** https://example.com/terms

## Requirements

- **Node.js**: 22 LTS or newer (`engines.node >= 22`)
- **Package manager**: npm 10.x (bundled with Node 22) or pnpm
- **TypeScript**: 5.7 or newer (installed as a devDependency)

## Installation

```bash
npm install petstore-client
```

## Usage

```typescript statements
import { Client } from "petstore-client";

const host = process.env.SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL;
if (host === undefined) {
  throw new Error("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL is not set");
}
const token = process.env.SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN;
if (token === undefined) {
  throw new Error("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN is not set");
}
const client = Client.withToken(host, token);
try {
  const result = await client.documents.searchDocuments();
  console.log(result);
} finally {
  await client.close();
}
```

Every error the SDK raises derives from `OpenAPIException`; an `ApiException` carries the HTTP status, with a subclass per status class. Authentication
schemes, servers, custom transports, cancellation and testing are covered in
[SKILLS.md](SKILLS.md).

The package declares `sideEffects`, so a bundler drops what you do not use. For a
size-sensitive edge bundle, import a single API class (for example
`AdoptionsApi`) instead of the `Client` facade, which
constructs every API group.

### Raw responses

Every operation has a `...WithHttpInfo` variant returning an `ApiResult<T>` with
`statusCode`, `data`, `rawBody` and the lower-cased `headers` (a read-only `ResponseHeaders`). It
is the way to read a response header. An operation whose success response
declares headers also has a `<Operation>ResponseHeaders` type;
`<Operation>ResponseHeaders.from(result.headers)` reads them in their declared types. A 4xx, 5xx or default response that declares headers has its own `<Operation><Status>ResponseHeaders` type, where the status is the code (404), `Client` for 4XX, `Server` for 5XX or `Default`, read the same way from the error's response headers.

### Timeouts

`TransportOptions.builder().timeout(5000)` sets one end-to-end budget in milliseconds for the whole call: the connection, every redirect, every retry and the response body. A call that exceeds it fails with `NetworkTimeoutException`. The default is 60000 ms, and `null` waits indefinitely.

`TransportOptions.builder().maxResponseBytes(n)` bounds a buffered response body to `n` bytes (off by default): a body that passes it, on the wire or once decompressed, fails with `ResponseTooLargeException` and is never retried. A streamed response is not bounded by it.

### Automatic retries

Every call is retried up to twice by default (`TransportOptions.builder().maxRetries(n)`, `0`
disables it). A request is retried after a network error that happened before any
response arrived and after a `408`, `409`, `429` or `5xx` response other than `501`.
The wait is 0.5 s doubling to 8 s with up to 25% jitter, or the server's `Retry-After`
(seconds or an HTTP date, at most 60 s). A `Retry-After-Ms` header (milliseconds, at most 60 seconds) is read before it, and an `X-Should-Retry` header of `true` or `false` overrides the status list for a status of 400 or more. The retries share the one end-to-end `timeout`
(they never extend it), stop at once when the call is cancelled, rebuild every header and
ask the authenticator for its headers again. A timeout and a failure while reading a
response body that did arrive are not retried, and neither is a request whose body is a
single-use `BodySource`.

`shouldRetry` in the per-call options decides for one call. It is given the failed attempt (a `RetryInfo`) and whether the SDK would send it again, and its answer replaces that decision: `false` stops, `true` retries a status or a dropped connection the SDK would not retry. It is asked only while a retry is still possible, so `maxRetries`, the timeout and a single-use body keep their limits, and it is not asked after a timeout or for a 401, which the credential renewal answers. An error it throws ends the call. An operation whose document turns retries off (`x-fern-retries` with `disabled: true`) is sent once, whatever the options say.

Set `clock` in the `ClientOptions` argument, as `{ clock }`, to inject the clock the SDK reads time from and waits on: an object with `now()`, `monotonic()` and `sleep(ms, signal)` (by default `systemClock`). It supplies the time for token expiry, `Retry-After` dates and call deadlines, and the waits for retries and reconnects. A test passes a clock it moves forward itself, so nothing waits in real time. `TransportOptions.builder().jitter(false)` turns off the random jitter on retry waits, which is on by default, so each wait is exactly the computed delay.

### Idempotency key

Name an idempotency header in the transport options and the SDK adds one generated key to every call whose method is not GET, HEAD, OPTIONS or TRACE. The key is made once per call and every retry sends the same value. A key you send yourself, in the default or the per-call headers, is kept and repeated the same way. The option is `TransportOptions.builder().idempotencyHeader('Idempotency-Key')`, and it is off by default.

### Expired tokens

When an OAuth2 or OpenID Connect call is answered with 401, the cached access token is dropped (the refresh token is kept) and the request is sent once more with fresh headers. A second 401 is reported as `UnauthorizedException`. A single-use body, or a multipart body with a single-use file part, is not sent again. API key, basic and bearer authenticators never send a request again unless a challenge callback gives new credentials, and a call that carries its own `Authorization` header is never sent again.

### Saving and revoking a token

An OAuth2 or OpenID Connect authenticator keeps its token in memory. To use it again in a later process, save the token that `setTokenListener` hands you after every grant and refresh, and give it to `restoreToken` before the first call. `setTokenParams` adds parameters such as `audience` to every token request. `revokeToken` ends the token at the revocation URL of the server (RFC 7009) and forgets it, for a sign-out.

### Step-up authentication

An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks the user to sign in again, with a stronger method or more recently (RFC 9470), and `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the description of the call and a client for the authorization server. When it returns an authenticator, the SDK sends the call once more with those credentials and keeps them for later calls. When it returns nothing, the caller gets the error of the API.

```typescript file
import { BearerAuthenticator, Client } from "petstore-client";

/** Your own sign-in: it sends the user to the authorization server and returns the new access token. */
type SignIn = (
  acrValues: string | null,
  maxAge: number | null,
  scope: string | null,
) => Promise<string>;

function createStepUpClient(
  host: string,
  token: string,
  signIn: SignIn,
): Client {
  const authenticator = new BearerAuthenticator(host, token);
  authenticator.setChallengeCallback(async (challenge) => {
    const error = challenge.error;
    // Any other challenge keeps its error.
    if (
      error !== "insufficient_user_authentication" &&
      error !== "insufficient_scope"
    ) {
      return null;
    }
    const newToken = await signIn(
      challenge.acrValues,
      challenge.maxAge,
      challenge.scope,
    );
    return new BearerAuthenticator(host, newToken);
  });
  return new Client(authenticator);
}
```

Calls that meet the same challenge at the same time wait for one run of the callback and share its answer, and the time it takes does not count against the timeout of the call. An error it raises reaches the caller. A call is sent again once at most, and never when its body can be sent only once or when it carries its own `Authorization` header. When the API later refuses the new credentials with 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not use the client it answers for.

### Client-initiated backchannel authentication (CIBA)

With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback is enough to build one. The callback below asks the authorization server to contact the user, then polls the token endpoint at the pace the server sets and returns the new token. Set it on the authenticator as in the section above. The client it is given posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test can replace the wait.

```typescript file
import {
  BearerAuthenticator,
  OAuth2ServerException,
  type ChallengeCallback,
} from "petstore-client";

function backchannelSignIn(
  host: string,
  backchannelUrl: string,
  tokenUrl: string,
  clientId: string,
  clientSecret: string,
  loginHint: string,
): ChallengeCallback {
  return async (challenge, call, authServer) => {
    // Any other challenge keeps its error.
    if (challenge.error !== "insufficient_user_authentication") {
      return null;
    }

    // Ask the authorization server to contact the user.
    const request: Record<string, string> = {
      client_id: clientId,
      client_secret: clientSecret,
      login_hint: loginHint,
      scope: "openid",
      binding_message: `Approve ${call.operationId}`,
    };
    if (challenge.acrValues !== null) {
      request.acr_values = challenge.acrValues;
    }
    const started = await authServer.postForm(backchannelUrl, request);

    // Poll the token endpoint until the user has answered.
    const poll = {
      grant_type: "urn:openid:params:grant-type:ciba",
      auth_req_id: String(started.auth_req_id),
      client_id: clientId,
      client_secret: clientSecret,
    };
    let interval = typeof started.interval === "number" ? started.interval : 5;
    while (true) {
      await call.clock.sleep(interval * 1000);
      try {
        const token = await authServer.postForm(tokenUrl, poll);
        return new BearerAuthenticator(host, String(token.access_token));
      } catch (refusal) {
        const code =
          refusal instanceof OAuth2ServerException ? refusal.code : null;
        if (code === "slow_down") {
          // The server asks for five more seconds between two polls.
          interval += 5;
        } else if (code === "expired_token") {
          // The user did not answer in time, so the caller gets the error of the API.
          return null;
        } else if (code !== "authorization_pending") {
          // Any other refusal, such as access_denied, reaches the caller.
          throw refusal;
        }
      }
    }
  };
}
```

### Request id

The SDK sends no request id by default. `TransportOptions.builder().injectRequestId(true)` adds a unique `X-Request-ID` header to every request unless you set your own (header names are matched case-insensitively). Quote it when you report a problem with a call.

### Cancellation

Every operation takes a trailing `RequestOptions` object carrying an
`AbortSignal`; aborting it cancels that call:

An operation with optional parameters takes them before the signal: pass `undefined` to skip
them. The cancelled call rejects with the signal's reason (an `AbortError` by default).

```typescript file
import { Client } from "petstore-client";

async function searchDocumentsCancelled(client: Client): Promise<void> {
  const controller = new AbortController();
  const pending = client.documents.searchDocuments(undefined, {
    signal: controller.signal,
  });
  controller.abort();
  await pending;
}
```

Set a client-level signal on the transport options
(`new Client(authenticator, TransportOptions.builder().cancellationToken(controller.signal).build())`)
to cancel every call of the client: a call in flight, a streamed body that is still open, and
every later call, which then sends nothing. The client-level and the per-call signals are merged:
either one cancels the call. Cancellation is distinct from the timeout, which still fails with
`NetworkTimeoutException`.

### Streaming

An operation whose success response is binary (an octet stream, an image, `type: string, format: binary`) returns a `ByteStream` instead of the whole body in memory, so a large download never has to fit in memory. The call returns as soon as the response headers arrive, and the body is read as you consume it. A `ByteStream` has the status code, the lower-cased headers and an idempotent `close()` that aborts the connection instead of draining it, so close it when you stop early (`try`/`finally`). `readAll()` reads the rest into memory and leaves the stream closed.

```typescript file
import { createWriteStream } from "node:fs";
import { Writable } from "node:stream";
import { Client } from "petstore-client";

async function saveTo(
  client: Client,
  path: string,
  ...args: Parameters<Client["pet"]["downloadPetDocument"]>
): Promise<void> {
  const stream = await client.pet.downloadPetDocument(...args);
  try {
    console.log(stream.statusCode);
    await stream.pipeTo(Writable.toWeb(createWriteStream(path)));
  } finally {
    await stream.close();
  }
}
```

The call `timeout` covers the wait for the response headers and stops there. `idleTimeout` (in `TransportOptions`, default 60 seconds, `0` or `null` disables it) bounds the gap between two reads of the body and raises `NetworkTimeoutException`. Retries, redirects, token refresh and the error contract apply up to the headers exactly as for a buffered call; a request is never retried after the first body byte, and a non-2xx status raises the usual typed error with its body read up to 64 KiB and never returns a stream. A connection reset, or a body that ends before its declared `Content-Length`, raises `StreamException`, a `NetworkException` with status 0. `client.close()` cancels the streams that are still open, and their next read raises the closed-client error. A custom transport that does not implement `sendStreaming` fails a stream call with `TypeError` naming it, and its buffered calls keep working.

An operation whose request body is raw binary (`type: string, format: binary`) takes a `BodySource` instead of buffering the bytes, so a large upload never has to fit in memory. A `BodySource` is replayable, made with `BodySource.of(bytes)`, `BodySource.ofFile(path)` or `BodySource.fromFactory(factory)` (a factory that opens a fresh stream each time), or single use, made with `BodySource.once(stream)`. The body is sent as it is read: a known length (bytes, a file, or a length you pass) goes out as `Content-Length` and an unknown length is sent chunked. A replayable body is read again for a retry after a 5xx, a 429 or a network error and for a 307 or 308 redirect. A single-use body is never retried, so the original error is raised unchanged, and a 307 or 308 is refused with `Refusing to replay a streamed request body`; it is never buffered to make a replay possible. The SDK never closes a stream you pass to `once` and closes the streams it opens itself from a file or a factory. It is replayed for a retry or a redirect only when every file part is replayable. A 401 that refreshes the token follows the same rule, and an event stream request with a single-use body is never reconnected. A multipart file part is a `BodySource` too, and it is streamed: the parts are sent in order and each file part is read from its source as the body is sent, never held whole in memory, with `Content-Length` when every part's length is known and chunked otherwise. A multipart body is sent again for a retry, a redirect or a token refresh only when every file part is replayable.

An operation whose success response is JSON Lines (`application/x-ndjson`, `application/jsonl`, `application/jsonlines`), a JSON text sequence (`application/json-seq`, or a `+json-seq` type such as `application/geo+json-seq`) or server-sent events (`text/event-stream`) has no buffered method. It has a `<operation>Stream` method that takes the operation's parameters, its options object and a trailing `StreamOptions`, and returns a `JsonLinesStream<T>` of the schema type or an `SseStream<T>` of `ServerSentEvent<T>` (`id`, `event`, `data`, `retry` and the raw `data` text; `T` is the schema of the `data`, or a string). Iterate it, and close it when you stop early. A JSON Lines line or JSON sequence record that does not decode or is `null`, and a line or event longer than `maxEventBytes` (1 MiB), raise `SerializationException` and end the stream. A JSON sequence record starts with the RS byte (0x1E) and may span lines; a body with no RS byte is an error naming record 1.

```typescript file
import { Client } from "petstore-client";

async function readFeed(
  client: Client,
  ...args: Parameters<Client["store"]["exportOrderLinesStream"]>
): Promise<void> {
  const feed = await client.store.exportOrderLinesStream(...args);
  try {
    for await (const item of feed) {
      console.log(item);
    }
  } finally {
    await feed.close();
  }
}
```

```typescript file
import { Client } from "petstore-client";

async function readEvents(
  client: Client,
  ...args: Parameters<Client["store"]["followOrdersStream"]>
): Promise<void> {
  const feed = await client.store.followOrdersStream(...args);
  try {
    for await (const event of feed) {
      console.log(event.data);
    }
  } finally {
    await feed.close();
  }
}
```

An event stream reconnects when the connection ends, fails or stays silent for the idle timeout: it asks again with fresh headers and `Last-Event-ID`, waits the server's `retry` value or `reconnectDelay` (1 second, doubling to 30 seconds with jitter), and raises the last failure after `maxReconnects` failures in a row without an event (5; 0 for a request with a body; `-1` is unlimited). It never reconnects after a 204, a status other than 408, 429 and 5xx, a response that is not `text/event-stream`, a cancellation or `client.close()`. An event named `error` raises `ApiException` with the response status and the data as its body, and a comment line such as a heartbeat counts as activity for the idle timeout. The generator option `sseTerminator` names a data value (such as `[DONE]`) that ends the stream and is not delivered. `StreamOptions` also takes `idleTimeout` and `lastEventId`.

### Pagination

An operation that returns a list one page at a time has a `<operation>Pages` method next to its plain method. It takes the same parameters in the same order and returns a `Paginator<T, C>`, where `T` is the item type and `C` is the type of the cursor parameter. The method sends no request: the first request goes out when you first read an item or a page, and each next request goes out only when you ask for more, so stopping early sends nothing further and leaves nothing to close. Iterate the paginator with `for await` for the items (or call `items()`), call `pages()` for `Page<T, C>` values with `items`, `nextCursor` and `result`, the same `ApiResult` that the `WithHttpInfo` variant returns, so the status and headers stay reachable. Iterating again starts again from the starting position.

```typescript file
import { Client } from "petstore-client";

async function listEverything(
  client: Client,
  ...args: Parameters<Client["pet"]["listPetCatalogPages"]>
): Promise<void> {
  const list = client.pet.listPetCatalogPages(...args);
  for await (const item of list) {
    console.log(item);
  }
  for await (const page of list.pages()) {
    console.log(`${page.items.length} items, status ${page.result.statusCode}`);
  }
}
```

The cursor you pass to the method is the starting position, and the next cursor of a page resumes the list: pass it as the starting cursor of a new call. The page size and every other parameter, option and header are repeated unchanged on each page request, and each page is an ordinary call with its own retries, timeout, redirects, authentication and redaction. An error on a later page is raised from the read that needed it, after the items of the earlier pages were delivered, and ends the iteration; the SDK never skips a page. A list ends when the next cursor is absent, `null` or empty, and an empty page with a next cursor continues. A page that returns the cursor that was just sent raises `PaginationException`, a direct child of `OpenAPIException`, after its items were delivered, instead of looping. There is no total limit and no collect-all: use `break`.

How each style ends and resumes: an id list passes the `last_id` or `next_cursor` of each page as the starting cursor of the next request and ends when a declared `has_more` is false. An offset list starts at the offset you pass, sends the offset past the items it received on each next request, and ends on an empty page or when a declared `has_more` is false. A page-number list sends the page you pass, or none, and then asks for the page after each one, and ends on an empty page or when a declared `has_more` is false. A next URL list takes the URL in the body of each page, follows it only within the origin of the client, and ends when the property is absent, `null` or empty. A cursor, offset or page that does not advance raises `PaginationException` as a token cursor does.

A list that is followed by a `Link` header (`rel="next"`, RFC 8288) takes the next URL from the header of each response. A next URL that leaves the scheme, host or port of the client is refused with `PaginationException` and nothing, no credentials either, is sent to it; such a method has no starting cursor, so it cannot resume.

A list whose page body carries the next URL in a property (a next URL list) is followed in the same way as a `Link` list: the URL is taken from the body of each response, a next URL that leaves the scheme, host or port of the client is refused with `PaginationException`, nothing is sent to it, and such a method cannot resume from a saved position.

The generator finds a paged operation by its names and shape. The operation must be a GET with one JSON 2xx response, and it must match exactly one of these styles. A token cursor is one query parameter among `cursor`, `after`, `page_token`, `next_token`, `continuation_token` and `marker`, paired with a next-cursor property among `next_cursor`, `next_page_token`, `next_token`, `next_marker`, `next_continuation_token`, `continuation_token` and `next` of the same type. An id cursor is one query parameter among `starting_after`, `after_id` and `after`, paired with a boolean `has_more` and a string `last_id` or `next_cursor` property. A `Link` list has a `Link` header declared on the response. An offset list has an `offset` query parameter with a `limit`, and a page-number list has a `page` query parameter with one of `per_page`, `page_size`, `size` or `limit`. A next URL list has no cursor parameter and a string property with `format: uri` or `uri-reference`, or one named `next_url`, `next_uri`, `nextlink` or `next_link`, that is optional or nullable. An operation that matches more than one style is ambiguous, and one that is streamed is never paged; either keeps only its plain method, and the generation log names it and says why. The `x-fern-pagination` and `x-speakeasy-pagination` (cursor type) extensions are read as hints. The generator option `paginationOverrides` (a JSON object that maps an operation id to `none` or to `{style, requestParam, responseProperty, itemsProperty, hasMoreProperty}`, where the style is `token`, `link`, `id`, `offset`, `page` or `body`) wins over a hint and over inference, and `pagination=off` switches the feature off.

### Custom HTTP client

The transport is `fetch`: `TransportOptions.builder().fetch(myFetch).fetchOptions({ ... })` routes every
request through your own `fetch` implementation. The SDK still applies its
timeout, user agent, redirect policy and header handling on top, and never
closes anything you supply. Combining a custom `fetch` with `proxy`,
`caCertPath` or `verifySsl(false)` throws a `TypeError` at `build()`, because
those belong on the `fetch` you provide.

### Testing your code

Every API group has an interface (`AdoptionsApiInterface`) and the client has one (`ClientInterface`), so a test can replace the SDK with a hand-written fake: no mocking library, no network.

```typescript file
import type {
  AdoptionsApiInterface,
  DocumentsApiInterface,
  HealthApiInterface,
  NoticesApiInterface,
  PetApiInterface,
  ProblemsApiInterface,
  StoreApiInterface,
  TasksApiInterface,
  ClientInterface,
} from "petstore-client";

// Code under test takes the group interface, never the generated class.
function use(api: AdoptionsApiInterface): void {}

// A fake is any object of that shape; Partial keeps the operations you do not fake out of the way.
const calls: string[] = [];
const fake = {} as Partial<AdoptionsApiInterface> as AdoptionsApiInterface;
use(fake);

const client: ClientInterface = {
  adoptions: fake as unknown as AdoptionsApiInterface,
  documents: fake as unknown as DocumentsApiInterface,
  health: fake as unknown as HealthApiInterface,
  notices: fake as unknown as NoticesApiInterface,
  pet: fake as unknown as PetApiInterface,
  problems: fake as unknown as ProblemsApiInterface,
  store: fake as unknown as StoreApiInterface,
  tasks: fake as unknown as TasksApiInterface,
  close: async () => {
    calls.push("close");
  },
};
void client;
```

A new operation in the API adds a member to the interface, so a fake typed as the whole interface stops compiling after you regenerate; type it as `Partial` of the interface and cast, as above, so only the operation you fake is written.

### Per-call options

Every operation takes a trailing `RequestOptions` object. Besides the `signal` below it
carries five overrides for that one call: `timeout` (milliseconds, a positive number,
or `null` to wait indefinitely), `maxRetries` (a non-negative integer, `0` disables
retries), `shouldRetry` (a function that decides on each retry), `headers` (extra request headers) and `rawQuery` (query text). They replace the
transport's `timeout` and `maxRetries` for the call; `headers` replace a client default or
an operation header of the same name, whatever its case, but never the authentication
headers. `rawQuery` appends query text after the encoded query parameters exactly as
written, for a parameter the specification does not declare; it may hold only URL query
characters and complete percent-encodings, and anything else is refused before the
request is sent. A value that is not valid throws a `TypeError` before anything is sent.

```typescript file
import { Client } from "petstore-client";

async function searchDocumentsWithinTwoSeconds(client: Client): Promise<void> {
  await client.documents.searchDocuments(undefined, {
    timeout: 2000,
    maxRetries: 0,
    headers: { "X-Trace-Id": "abc" },
  });
}
```

### Undocumented fields and endpoints

Send a field the document does not declare with `rawBody` in the per-call options: it is merged into the top level of a JSON object body after the documented properties, and a key with the name of a documented property replaces its value. Send a request to an endpoint the document does not describe with `request` on the client: it goes through the same authentication, retries, hooks, timeout and errors as a documented call and returns the status, headers, raw body and decoded JSON of the response. An absolute URL gets the credential of the client only when its scheme, host and port are those of the base URL; `credentialOrigins` allows other origins for one call.

```typescript file
import { Client } from "petstore-client";

async function searchDocumentsWithAnExtraField(client: Client): Promise<void> {
  await client.documents.searchDocuments(undefined, {
    rawBody: { "x-experimental": true },
  });
}
```

```typescript file
import { Client } from "petstore-client";

async function readBetaStatus(client: Client): Promise<unknown> {
  const result = await client.request("GET", "/beta/status", { verbose: true });
  return result.data;
}
```

### Request controls

- **Leave out a default header.** `omitHeaders: ['X-Team']` in the per-call options sends one call as if neither the configuration nor the transport options held a default header of that name, in any case. A header you set on the call itself, and the credential, are still sent.
- **Call a URL the server returned.** `requestUrl: url` in the per-call options runs an operation against an absolute `http` or `https` URL, such as a saved link or a delta link, and still returns its typed result. The URL takes the place of the base URL, the path and the documented query, so the path and query arguments of that call are not sent. The credential is sent only to the origin (scheme, host and port) of the base URL; your default headers are sent wherever the call goes. On a `...Pages` method the URL is the first page.
- **Build a request without sending it.** Every operation has an `...AsRequest` variant that returns a `BuiltRequest` with `method`, `url`, `headers` and `body`, for a batch or a sender of your own. It holds the credential, so do not log its headers. Nothing is sent, and the call hook is not called.
- **Read any response as a stream.** Every operation that returns a decoded body has a `...WithStreamingResponse` variant that returns a `ByteStream` as soon as the headers arrive, with the body unread and undecoded. Close it when you are done.
- **Name an uploaded file.** `BodySource.ofFile('scan.pdf').withFilename('invoice.pdf').withContentType('application/pdf')` sets the filename and the media type of a multipart file part. Without them the part is sent under the name of its field.
- **Number the attempts.** `TransportOptions.builder().attemptHeader('X-Attempt-Number')` sends the number of the attempt on every send, `1` for the first, so a server can tell a retry from a first attempt. It is off by default.
- **Compress request bodies.** `TransportOptions.builder().compressRequests(true)` sends JSON, form and text bodies gzipped. Streamed and multipart bodies are sent as they are, and a body that a server refuses with 415 is sent once more uncompressed. It is off by default.

### Hooks and telemetry

A call hook is one small, optional object that runs around every operation call. Before the request is sent it can read and edit the request headers, and when the call ends it is told the status or the error. A client with no hook does nothing extra. The hook runs once per call, however many sends happen inside it (transport retries, the one replay after a 401), and also when you supply the transport.

```typescript file
import { BearerAuthenticator, Client, type CallHook } from "petstore-client";

const authenticator = new BearerAuthenticator(
  "https://api.example.com",
  "your-token",
);

const timing: CallHook = {
  start(info, headers) {
    headers["X-Caller"] = "billing";
    return {
      finish(outcome) {
        console.log(
          info.operationId,
          outcome.statusCode,
          outcome.duration.total({ unit: "milliseconds" }),
        );
      },
    };
  },
};

const client = new Client(authenticator, undefined, { callHook: timing });
```

`start` receives a `CallInfo` (`operationId` exactly as written in the spec, the upper-case `method`, the `urlTemplate`, the `url` without its query string and fragment, the `serverAddress` and the `clock` the client was built with) and the final request headers, which it may edit: an edit is on every send of the call. It returns an observer, or nothing. `finish` receives a `CallOutcome` (`statusCode`, 0 when no response arrived, the lower-cased `headers`, null when no response arrived, the `error` the caller receives, or null, and the `duration`, the time from the start of the call to its end, on the client's clock) exactly once, whatever the outcome. An error thrown by `start` reaches the caller unchanged and nothing is sent; an error thrown by `finish` is swallowed. `chain(...hooks)` combines hooks: it starts them in the order given and finishes their observers in the reverse order. The hook goes on the `Configuration` builder (`.callHook(hook)`) or in the client options.

For OpenTelemetry, the `petstore-client/opentelemetry` entry point provides `createOpenTelemetryCallHook()`. It records one span named with the operation id (kind client), one `http.client.request.count` and one `http.client.request.duration` (seconds) per call, with `http.request.method`, `url.template`, `server.address`, `http.response.status_code` and `error.type` attributes, and writes `traceparent` itself. The duration is the call's `duration`, so it follows the clock the client was built with. It is built on `@opentelemetry/api`, an optional peer dependency, and records nothing when no provider is registered. Pass `{ tracerProvider, meterProvider }` to use providers other than the global ones.

```typescript file
import { BearerAuthenticator, Client } from "petstore-client";
import { createOpenTelemetryCallHook } from "petstore-client/opentelemetry";

const authenticator = new BearerAuthenticator(
  "https://api.example.com",
  "your-token",
);

const traced = new Client(authenticator, undefined, {
  callHook: createOpenTelemetryCallHook(),
});
```

#### Retry notifications

The observer a hook returns can also take a retry notification. It is called before each wait with the number of the attempt that failed, the wait, the status code (0 when no response arrived) and the error. The number of attempts of a call is one more than the number of notifications. In TypeScript it is the optional method `retry(info)` of `CallObserver`; `info` is a `RetryInfo` with `attempt`, `delay` (a `Temporal.Duration`), `statusCode` and `error`.

### Operation metadata

Every operation carries what the specification says about it: the operation id, the HTTP method, the path template, the tags, the summary, the deprecated flag, the security requirements (the schemes and scopes of each alternative) and the vendor extensions (`x-...`), each value as JSON text.

- **Call hook.** The call information that a hook is told holds these values: `operationId`, `method`, `urlTemplate`, `tags`, `summary`, `deprecated`, `security` and `extensions`.
- **Documentation.** The documentation comment of every operation method shows its tags, deprecation, security and extensions.
- **Annotation.** Every operation method carries `@operationDetails` with the same values, readable with reflection.

To refuse the calls of operations with a tag such as `unsafe`, add a hook that throws when the call starts. Nothing is sent, and the caller receives the error.

```typescript file
import { BearerAuthenticator, Client, type CallHook } from "petstore-client";

const refuseUnsafe: CallHook = {
  start(info) {
    if (info.tags?.includes("unsafe")) {
      throw new Error(`${info.operationId} is tagged unsafe`);
    }
  },
};

const authenticator = new BearerAuthenticator(
  "https://api.example.com",
  "your-token",
);
const client = new Client(authenticator, undefined, { callHook: refuseUnsafe });
```

To read the annotation:

```typescript file
import {
  BearerAuthenticator,
  Client,
  operationMetadataOf,
} from "petstore-client";

const client = new Client(
  new BearerAuthenticator("https://api.example.com", "your-token"),
);
const api = client.documents;
for (const name of Object.getOwnPropertyNames(Object.getPrototypeOf(api))) {
  const operation = operationMetadataOf(Reflect.get(api, name));
  if (operation !== undefined) {
    console.log(operation.operationId, operation.tags.join(","));
  }
}
```

### Operations and OAuth scopes

Each operation is listed with the OAuth scopes its security requirement declares. An operation whose accepted schemes name no scope lists none, and sends the scopes the authenticator is configured with.

`REFERENCE.md` has an example of every operation.

| Operation                | Method and path                             | OAuth scopes                             |
| ------------------------ | ------------------------------------------- | ---------------------------------------- |
| `createAdoption`         | `POST /adoptions`                           | `adoptions:write` of `adoptionAuth`      |
| `findPetsByStatus`       | `GET /pet/findByStatus`                     | none                                     |
| `getAdoption`            | `GET /adoptions/{adoptionId}`               | `adoptions:read` of `adoptionClientAuth` |
| `uploadAdoptionContract` | `PUT /adoptions/{adoptionId}/contract`      | none                                     |
| `searchDocuments`        | `GET /search/documents`                     | none                                     |
| `pingHealth`             | `GET /health/ping`                          | none                                     |
| `probeHealth`            | `GET /health/probe/{probe}`                 | none                                     |
| `acknowledgeNotice`      | `POST /notices/acknowledgement`             | none                                     |
| `attachNoticeImage`      | `PUT /notices/attachment`                   | none                                     |
| `addPet`                 | `POST /pet`                                 | none                                     |
| `addPetLabel`            | `POST /pet/{petId}/label`                   | none                                     |
| `addPetLabelForm`        | `POST /pet/{petId}/label`                   | none                                     |
| `addPetPhotos`           | `POST /pet/{petId}/photos`                  | none                                     |
| `addPetTreatment`        | `POST /pet/{petId}/treatment`               | none                                     |
| `appendPetNote`          | `POST /pet/{petId}/notes/append`            | none                                     |
| `attachPetFiles`         | `POST /pet/{petId}/attachments`             | none                                     |
| `attachPetImage`         | `POST /pet/{petId}/images`                  | none                                     |
| `createAdoption`         | `POST /adoptions`                           | `adoptions:write` of `adoptionAuth`      |
| `deletePet`              | `DELETE /pet/{petId}`                       | `pets:write` of `machineAuth`            |
| `downloadPetDocument`    | `GET /pet/{petId}/documents/{documentId}`   | none                                     |
| `findPetsBornOn`         | `GET /pet/born-on/{bornOn}`                 | none                                     |
| `findPetsByStatus`       | `GET /pet/findByStatus`                     | none                                     |
| `getExternalPetInfo`     | `GET /pet/{petId}/external`                 | none                                     |
| `getMultiServerPetInfo`  | `GET /pet/{petId}/multi`                    | none                                     |
| `getPetAvatar`           | `GET /pet/{petId}/avatar`                   | none                                     |
| `getPetAvatarThumbnail`  | `GET /pet/{petId}/avatar/thumbnail`         | none                                     |
| `getPetById`             | `GET /pet/{petId}`                          | none                                     |
| `getPetByName`           | `GET /pet/byName/{name}`                    | none                                     |
| `getPetByNote`           | `GET /pet/byNote`                           | none                                     |
| `getPetPassport`         | `GET /pet/{petId}/passport`                 | none                                     |
| `getPetPhoto`            | `GET /pet/{petId}/photos/{photoId}`         | none                                     |
| `getPetPhotoJpeg`        | `GET /pet/{petId}/photos/{photoId}`         | none                                     |
| `getPetPhotoPng`         | `GET /pet/{petId}/photos/{photoId}`         | none                                     |
| `getPetSummary`          | `GET /pet/{petId}/summary/{asOf}`           | none                                     |
| `getPetTag`              | `GET /pet/{petId}/tag/{tagName}`            | none                                     |
| `getStagingPetInfo`      | `GET /pet/{petId}/staging`                  | none                                     |
| `listPetArchive`         | `GET /pet/archive`                          | none                                     |
| `listPetCatalog`         | `GET /pet/catalog`                          | none                                     |
| `listPetEvents`          | `GET /pet/events`                           | none                                     |
| `listPetFeed`            | `GET /pet/feed`                             | none                                     |
| `listPetMatches`         | `GET /pet/matches`                          | none                                     |
| `listPetNextUrl`         | `GET /pet/next`                             | none                                     |
| `listPetNotes`           | `GET /pet/notes`                            | none                                     |
| `listPetOffsets`         | `GET /pet/offsets`                          | none                                     |
| `listPetPageNumbers`     | `GET /pet/pages`                            | none                                     |
| `listPetsAfter`          | `GET /pet/after`                            | none                                     |
| `postNote`               | `POST /notes`                               | none                                     |
| `postNoteXml`            | `POST /notes`                               | none                                     |
| `readPetAsMachine`       | `GET /pet/{petId}/machine-read`             | `pets:read` of `machineAuth`             |
| `recordPetCatalogEntry`  | `POST /pet/{petId}/catalog-entries`         | none                                     |
| `registerPetWebhook`     | `POST /pet/{petId}/webhooks`                | none                                     |
| `schedulePetReminder`    | `POST /pet/{petId}/reminder`                | none                                     |
| `searchPetsByOwner`      | `GET /pet/search`                           | none                                     |
| `setPetAvatar`           | `PUT /pet/{petId}/avatar`                   | none                                     |
| `setPetAvatarJpeg`       | `PUT /pet/{petId}/avatar`                   | none                                     |
| `setPetAvatarPng`        | `PUT /pet/{petId}/avatar`                   | none                                     |
| `setPetAvatarThumbnail`  | `PUT /pet/{petId}/avatar/thumbnail`         | none                                     |
| `setPetPreferences`      | `POST /pet/{petId}/preferences`             | none                                     |
| `updatePet`              | `PUT /pet/{petId}`                          | none                                     |
| `updatePetProfile`       | `PATCH /pet/{petId}/profile`                | none                                     |
| `uploadPetCertificate`   | `POST /pet/{petId}/certificate`             | none                                     |
| `uploadPetDocument`      | `POST /pet/{petId}/documents`               | none                                     |
| `uploadPetDocumentOctet` | `POST /pet/{petId}/documents`               | none                                     |
| `uploadPetScan`          | `PUT /pet/{petId}/scan`                     | none                                     |
| `getFallback`            | `GET /fallbacks/{fallbackId}`               | none                                     |
| `getMember`              | `GET /members/{memberId}`                   | none                                     |
| `getProject`             | `GET /projects/{projectId}`                 | none                                     |
| `getRange`               | `GET /ranges/{rangeId}`                     | none                                     |
| `getUpstream`            | `GET /upstreams/{upstreamId}`               | none                                     |
| `takeLock`               | `PUT /locks/{lockId}`                       | none                                     |
| `auditShelves`           | `GET /store/shelf-audit`                    | none                                     |
| `auditr153`              | `GET /store/tickets/audits`                 | none                                     |
| `countShelves`           | `GET /store/shelf-count`                    | none                                     |
| `createAccount`          | `POST /store/account`                       | none                                     |
| `deleteOrder`            | `DELETE /store/order/{orderId}`             | none                                     |
| `exportOrderLines`       | `GET /store/orders/lines`                   | none                                     |
| `exportOrderParts`       | `GET /store/orders/parts`                   | none                                     |
| `exportOrders`           | `GET /store/orders/export`                  | none                                     |
| `exportOrdersSequence`   | `GET /store/orders/sequence`                | none                                     |
| `exportShelves`          | `GET /store/shelf-export`                   | none                                     |
| `followOrders`           | `GET /store/orders/feed`                    | none                                     |
| `followOrders`           | `GET /store/orders/feed`                    | none                                     |
| `getAuditTrail`          | `GET /store/audit`                          | none                                     |
| `getBySwatch`            | `GET /store/by-swatch/{pathSwatch}`         | none                                     |
| `getDefaults`            | `GET /store/defaults`                       | none                                     |
| `getDepartment`          | `GET /store/department`                     | none                                     |
| `getGroupedCategories`   | `GET /store/grouped-categories`             | none                                     |
| `getInventory`           | `GET /store/inventory`                      | none                                     |
| `getLedgerEntry`         | `GET /store/ledgers/{accountId}/{path}`     | none                                     |
| `getMatrix`              | `GET /store/matrix`                         | none                                     |
| `getMemo`                | `GET /store/memos/{memoId}`                 | none                                     |
| `getNativeAmount`        | `GET /store/native-values/amount`           | none                                     |
| `getNativeValues`        | `GET /store/native-values`                  | none                                     |
| `getOrderById`           | `GET /store/order/{orderId}`                | none                                     |
| `getOrderByTrackingId`   | `GET /store/order/by-tracking/{trackingId}` | none                                     |
| `getStockItem`           | `GET /store/stock-item`                     | none                                     |
| `getSwatch`              | `GET /store/swatch`                         | none                                     |
| `getSwatchGroups`        | `GET /store/swatch-groups`                  | none                                     |
| `getTimestampGroups`     | `GET /store/timestamp-groups`               | none                                     |
| `getTree`                | `GET /store/tree`                           | none                                     |
| `getWorkspace`           | `GET /store/workspaces/{quote}`             | none                                     |
| `headMemo`               | `HEAD /store/memos/{memoId}/revisions`      | none                                     |
| `listNativeAmounts`      | `GET /store/native-values/amounts`          | none                                     |
| `lookupAccount`          | `GET /store/account/lookup`                 | none                                     |
| `optionsMemo`            | `OPTIONS /store/memos/{memoId}/revisions`   | none                                     |
| `patchMemo`              | `PATCH /store/memos/{memoId}/revisions`     | none                                     |
| `placeOrder`             | `POST /store/order`                         | none                                     |
| `planShelves`            | `POST /store/shelf-plan`                    | none                                     |
| `reserveStock`           | `POST /store/reservation`                   | none                                     |
| `searchStore`            | `GET /store/search`                         | none                                     |
| `submitAllowance`        | `POST /store/allowance`                     | none                                     |
| `submitTicket`           | `POST /store/tickets`                       | none                                     |
| `submitTicket_0`         | `POST /store/tickets/resubmissions`         | none                                     |
| `ticketsSettings`        | `GET /store/tickets/settings/{ticketCode}`  | none                                     |
| `traceMemo`              | `TRACE /store/memos/{memoId}/revisions`     | none                                     |
| `watchNotices`           | `GET /store/notices`                        | none                                     |
| `watchOrderEnvelopes`    | `GET /store/orders/envelopes`               | none                                     |
| `watchOrders`            | `GET /store/orders/events`                  | none                                     |
| `getCurrentTask`         | `GET /tasks/current`                        | none                                     |

### Security schemes

- `petStoreBearer`: A bearer token from the sign-in flow, sent in the Authorization header. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes */ early, and one that holds """ triple quotes.

### Credentials

An authenticator takes its credential from the argument you pass. When you pass none, it
reads an environment variable once, when it is built (an empty variable counts as unset):
`SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN` for `Client.withToken` and `BearerAuthenticator`,
`SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY` for `ApiKeyAuthenticator`, and `SWAGGER_PETSTORE_OPEN_API_3_0_USERNAME` with
`SWAGGER_PETSTORE_OPEN_API_3_0_PASSWORD` for `BasicAuthenticator`. The authenticator of a security scheme
reads the variable named for that scheme, so two schemes with a field of the same name never
share a variable:

- `PetStoreBasicAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME`, `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD`
- `AdminBasicAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME`, `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD`
- `ArchiveDigestAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME`, `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD`
- `PetStoreBearerAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN`
- `ServiceTokenAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN`
- `ApiKeyHeaderAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY`
- `InternalApiKeyAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY`
- `ApiKeyQueryAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY`
- `SessionCookieAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY`
- `ApiKeySchemeAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY`
- `MachineAuthClientCredentialsAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID`, `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET`
- `LegacyAuthPasswordAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID`, `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET`, `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME`, `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD`
- `UserAuthAuthorizationCodeAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID`, `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET`, `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI`
- `BrowserAuthImplicitAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID`
- `DeviceAuthDeviceAuthorizationAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID`
- `AdoptionAuthAuthorizationCodeAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID`, `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET`, `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI`
- `PkceAuthAuthorizationCodeAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID`, `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET`, `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI`
- `AdoptionClientAuthClientCredentialsAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID`, `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET`
- `SsoAuthAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID`, `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET`, `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI`
- `PartnerAuthClientCredentialsAuthenticator`: `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID`, `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET`

The OAuth 2.0 and OpenID Connect authenticators take their credentials as arguments only. A
credential that is missing from both throws a `TypeError` when the authenticator (and so the client)
is built, never at the first call. `BearerAuthenticator` and `withToken` also take a function in place
of the token; it is called for every request, so a token that rotates is always current:

```typescript file
import { Client } from "petstore-client";

function clientWithRotatingToken(readToken: () => Promise<string>): Client {
  return Client.withToken(
    "https://api.example.com",
    async () => await readToken(),
  );
}
```

The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: call requestDeviceAuthorization() to get the user code and verification URI to show to the user, then pollForToken() to wait for the approval.

HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first request goes without credentials, and the SDK answers the server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.

### Credentials per security scheme

`Client` takes one optional credential for each security scheme of the API, named after the scheme: `petStoreBasic`, `adminBasic`, `archiveDigest`, `petStoreBearer`, `serviceToken`, `apiKeyHeader`, `internalApiKey`, `apiKeyQuery`, `sessionCookie`, `apiKey`, `machineAuth`, `legacyAuth`, `userAuth`, `browserAuth`, `deviceAuth`, `adoptionAuth`, `pkceAuth`, `adoptionClientAuth`, `ssoAuth`, `partnerAuth`. Pass them as an object in place of the authenticator:

```typescript file
import { Client, type Authenticator } from "petstore-client";

function clientWithSchemeCredential(
  schemeAuthenticator: Authenticator,
): Client {
  return new Client({ petStoreBasic: schemeAuthenticator });
}
```

Each operation uses the credential of the first scheme in its own security requirement that you gave, so a credential is only sent to an operation whose spec names its scheme, and there is no per-call override. An optional `authenticator` in the same object serves any operation none of your scheme credentials matches. An operation the spec marks as needing no authentication never sends a credential. The client takes its base URL from the first credential given (`authenticator` first), and is refused with a `TypeError` when it gets none.

### Cookie parameters

A cookie parameter is sent exactly as you give it when every character is a legal RFC 6265 cookie-octet: printable ASCII except space, double quote, comma, semicolon and backslash. A value with any other character fails with `TypeError` before any request is sent, so percent-encode such a value first. The SDK never encodes a cookie value for you.

### Errors

An `ApiException` and every subclass carry the request that failed: `requestMethod` and `requestPath` (the path without its query string), next to the status code, the headers and the body. The query string is left out, so a key or token sent in it never reaches a log.

When a body fails to decode inside a nested value, the error text ends with the path of the property, such as `items[2].price`.

### Operations with several success responses

When an operation declares several 2xx responses with different schemas, it returns a union, and the body is decoded as the schema of the status code the server answered with, never by guessing from its shape. `isVariant()` tells which schema it holds and `asVariant()` reads it.

### Models

Models are immutable: every field is `readonly`, so a changed model is a new one. `with` returns a
copy with the given fields replaced and leaves the original alone. Building a model validates
nothing: the constructor accepts any value and never throws, so the types you wrote are the only
check until the model is decoded (see "Unknown enum values and discriminators").

```typescript file
import { AccessRefusal } from "petstore-client";

function copyOf(original: AccessRefusal): AccessRefusal {
  return original.with({});
}
```

**Dates.** A `format: date` value is a plain `YYYY-MM-DD` string, in models and in parameters alike. It is
validated (it must name a real calendar day; a date-time is refused), sent exactly as given and
read back as the same string, so it never moves with a time zone. A `Date` is also accepted where
a date goes in, and is sent as its UTC date. A `format: date-time` value is a `Date`.

### Closing the client

`await client.close()` closes the client, and closing it twice does nothing more. `await using` closes it for you. The client is marked closed at once, so a call that starts afterwards fails with `Error`. A call already in flight finishes, retries included, and the connections the SDK created are released when the last one ends. Streams that are still open are cancelled. The SDK never closes a `fetch` you supplied.

### Response compression

The SDK asks for a compressed response (`Accept-Encoding: gzip, deflate, br`, and `zstd` where
the running Node.js decodes it) unless you set your own `Accept-Encoding`, and decodes the body
before it reaches you, so `ApiResult.rawBody` is always the decoded text. A body whose
`Content-Encoding` does not match its bytes fails with an `ApiException` instead of being passed on
corrupt.

To decode an encoding the SDK has no codec for, register a decoder on the transport options: `TransportOptions.builder().contentDecoder('zstd', (encoded) => decompress(encoded))`. A decoder is a function from the encoded body bytes to the decoded bytes. On a buffered call the name is advertised in `Accept-Encoding` after the built-in codecs and a body sent with that encoding is decoded through your decoder, which replaces a built-in codec of the same name. A streamed call advertises only the built-in codecs. No codec library is bundled.

### Logging

The SDK logs nothing unless you add the logging hook: `new Client(authenticator, undefined, { callHook: createLoggingCallHook(logger) })`. It is exported from `petstore-client`. JavaScript has no standard logger, so it writes to any object with `debug`, `info`, `warn` and `error` methods that take a message and an object of fields. `console` is one, and without a logger nothing is written.

A call then writes one debug record when it ends, with the fields `operation.name`, `http.request.method`, `server.address`, `url.template`, `http.response.status_code`, `http.client.request.duration` (seconds), `http.request.attempts` (one more than the retries; the replay after a `401` is not counted), `http.request.body.size` (bytes before compression; none for a streamed or multipart body), `http.response.body.size` (the `Content-Length`), `http.response.content_type`, `error.type`, `http.response.request_id` (the `x-request-id` the server sent) and `trace_id`; a field with no value is left out. Each retry writes one warn record before its wait, with the first four of those fields, the status, `trace_id`, `retry.reason` (`timeout`, `rate_limit`, `status` or `network_error`), `retry.attempt` and `retry.delay` (seconds). The only header values in a record are the media type, the `Content-Length` and the `x-request-id` of the response. No record holds any other header value, a query string, a body, the URL that was sent or a credential, and a failure is not logged as an error, because you receive it.

A hook of your own reads the size of the request body from `outcome.requestBodySize`. The fields that a span also has are named like the attributes of the OpenTelemetry hook. Put the logging hook after that one in `chain`, and `trace_id` is the trace of the call. The SDK does not use the OpenTelemetry logs API: connect your logger to OpenTelemetry in your application.

An `ApiException` renders its response headers with the credential-bearing ones masked (`***`), so logging `error.toString()` is safe.

### Configuration and transport options

`Configuration` holds what belongs to the API (the base URL and the default headers) and `TransportOptions` holds how bytes travel (proxy, TLS, timeout, retries and redirects). They stay two objects on purpose: one transport can serve several APIs, and one API can be reached through different transports.

### Default query parameters

`new Client(authenticator, undefined, { defaultQueryParams })` (or `Configuration.builder().defaultQueryParams(map)`) sets query parameters once for every request, for example a tenant or an API version. A value is a string, a number, a boolean or a list of them, and a parameter the call sends itself under the same name wins. Like a default header it goes to every URL the client calls, and never to the OAuth2 token endpoint or the OpenID Connect discovery document.

### Versioning

The version of this package is `2.4.1`. It is the version the generator was given and is not derived from the API document, so raise it when you generate from a changed document. The package follows semantic versioning: the clients, the options, the models and the errors are its public API. The oldest supported runtime is under Requirements, and it moves up when that release reaches its end of life.

## Development

The package has a `Makefile` with a target for each step below.

```bash
npm install
```

### Build

```bash
npm run build
```

### Test

```bash
npm test
```

### Format and lint

The package ships with a formatter, linter and static analyser, all
runnable via the matching npm scripts:

```bash
npm run format     # prettier (uses .prettierrc.json)
npm run lint       # eslint 9 flat config (eslint.config.js)
npm run typecheck  # tsc --noEmit (strict mode)
npm run build      # tsc (emit to ./dist)
```

### Dependency audit

```bash
npm audit --omit=dev   # or: make audit
```

### Package

- Name: `petstore-client`
- Version: `2.4.1`
- License: Apache-2.0

## Platform notes

**Runtime support.** The HTTP transport ships in two variants resolved automatically by the
package's [subpath imports](https://nodejs.org/api/packages.html#subpath-imports)
(`#transport`); both share a single `AbstractApiClient` built on Web-standard
`fetch` / `crypto` / `DecompressionStream`, so redirect handling, decompression,
charset decoding, and header injection are identical everywhere:

- **Node.js** resolves to the `undici`-backed transport, with full support for
  proxy routing, custom CA certificates, and TLS-verification toggling. `undici`
  is an `optionalDependency` — installed on Node, skipped elsewhere.
- **Deno, Bun, and edge runtimes** (Cloudflare Workers, Vercel Edge) resolve to a
  portable transport that uses only the Fetch API and imports no `undici` or
  `node:*` module, so the package loads on runtimes that provide `fetch` but no
  Node built-ins. Proxy / custom-CA / TLS-off are not expressible through the
  standard Fetch API there, so requesting one throws a `TypeError` rather
  than being silently ignored; everything else (including the `maxRedirects`
  cap) works unchanged. Browsers are best-effort only — the manual redirect loop
  relies on reading `Location` from a `redirect: 'manual'` response, which CORS
  makes opaque.

## Caveats

### Decimal precision

A bare `type: number` and a `format: decimal` value, number- or
string-shaped, are a `Decimal` from the `decimal.js` package
(re-exported by this SDK as `Decimal`). The value is read from the
digits of the JSON text, never through a binary float, so
`12.345678901234567890123` keeps every digit, and it is written back in
plain notation (never with an exponent) with the decimal places it was
read with. A number-shaped field travels as a bare JSON number and a
string-shaped one as a JSON string. Use the exact operators
(`plus`, `times`, `eq`) for prices, balances and other money-typed
fields; build a value with `new Decimal('12.50')`.

A `format: int64` value is a `bigint`. JavaScript's `number` is a 64-bit
IEEE-754 float that holds integers exactly only up to
`Number.MAX_SAFE_INTEGER` (2^53 − 1 = 9 007 199 254 740 991), so the SDK
reads an `int64` from the digits of the JSON text rather than through the
float. A value such as a Twitter / X ID, a Snowflake or a Discord ID keeps
every digit. Compare it with a `bigint` literal such as `10n`, and convert
with `Number(...)` only where a rounded value is acceptable. The `bigint`
is written back as a bare JSON number. Reading it needs the `JSON.parse`
source-text access of Node 21 and newer; a runtime without that access
refuses an `int64` above 2^53 instead of rounding it.

An integer with no `format` stays a `number`, so an
identifier above 2^53 − 1 declared without a format is still rounded by
`JSON.parse`. Declare such a field `format: int64` to get the exact type.

Source: ECMA-262 §6.1.6.1.

### Optional and nullable

A property that is optional and a property that is nullable are both optional fields. A missing key reads as `undefined` and an explicit `null` as `null`, and neither is written back. A property that is required and nullable must be present when decoding and is always written, as `null` when it has no value. A required nullable query parameter is kept the same way: when its value is `null` the key is still sent, with an empty value (`?key=`).

A JSON `PATCH` body keeps an absent key, a null and a value apart, so a partial update can leave a property as it is or clear it. A property that is optional and nullable is left out of such a body until it is set, and a null one is written as `null`. No schema default is sent for the caller. Such a property is an optional field: `undefined` is absent, `null` clears it and a value sets it.

### Unknown enum values and discriminators

An enum value the document does not list, and a discriminator value that maps to no schema, fail loudly with `SerializationException` when a response is decoded. They are never replaced by a default or kept as a raw value, so generate the SDK again when the API adds a value.

### Response headers

Every line of a header the server repeats is kept as its own value, in the order received, and nothing is joined. Names match without regard to case. `get(name)` returns the first value and `getAll(name)` returns every value, so a `Set-Cookie` whose `Expires` contains a comma comes back intact.

### Schema constraints

The constraints `pattern`, `minLength`, `maxLength`, `minimum`, `maximum`,
`multipleOf`, `minItems` and `maxItems` are validated by the server. The
generated models do not check them: the class-transformer model layer has no
native constraint validation, so none of them is enforced client-side (only
Python validates them natively, through pydantic). If you want fast-fail
validation before the network round trip, plug in a JSON Schema validator
library.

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

`mutualTLS` security schemes produce no authenticator. Configure the client certificate on your own `fetch` and pass it as described under Custom HTTP client.

### Conditional-required validation (`dependentRequired` / `dependentSchemas`)

JSON Schema 2019-09 keywords for "if field X is present, field Y is
also required" are **not enforced** by this SDK. No mainstream
OpenAPI client codegen implements them. The server is the authoritative
validator; if you want client-side checking, plug in a JSON Schema
validator library for your language.

### SOCKS proxies

`TransportOptionsBuilder.proxy()` accepts only `http://` and `https://` URLs.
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
