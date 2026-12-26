# Frequently asked questions

This page answers the questions people and agents ask most often about what the generator does and does not do. Each answer names the decision behind it. Settled decisions are in [decisions](decisions.md), and the language details are on the language pages, such as [Go](languages/go.md) and [Node](languages/node.md).

## Does the generator produce a server?

No. Decision D195: this project generates client SDKs only. Server generation and webhook client generation are out of scope, because a client SDK does not need a server to be useful. Callbacks and webhooks are not generated in any of the twelve languages.

## Can I add struct tags such as `db` or `validate` to Go models?

No. Decision D196: the project does not add extra struct tags to Go models. Tags such as `db` and `validate` are database and server concerns, and this project generates client SDKs only.

## Can I choose my own Go initialisms, such as `Id` instead of `ID`?

No. Decision D197: custom initialisms are not a Go option. Initialisms are written in upper case (`URL`, `ID`, `HTTP`) in every generated Go SDK. To get other names, rename the schema or operation through the OpenAPI normaliser: the `RUN_SCRIPT` rule runs your own JavaScript transformation through GraalVM, and you set it with `--openapi-normalizer`.

## Does the SDK support step-up authentication or CIBA?

You build both with a few lines, and the README of every generated SDK shows how. Decision D1123: neither is part of the OpenAPI specification, so the SDK ships no authenticator for them. It ships a challenge callback that is given the parsed `WWW-Authenticate` header of a 401 or a 403 and returns new credentials, and a client that posts forms to the authorization server over the transport of the SDK. The two recipes run in the test suite of every SDK.

## Are Unix timestamps or sized and unsigned integers typed?

No. Decisions D193 and D194: the formats `unix`, `unix-seconds`, `unix-milli`, `unix-micro`, `unix-nano` and `int8` to `uint64` are ogen's own, not standard OpenAPI. Declare a timestamp as an `int64` and convert it yourself, and state a narrower integer range with `minimum` and `maximum`.

## Does the generator produce a command-line client or websocket operations, as progenitor does?

No. Decisions D198 and D199: a command-line program is not a client SDK, and progenitor's websocket upgrade depends on a Dropshot vendor extension that the templates never read. Such an operation is generated as an ordinary HTTP call.

## Are declared error responses returned as values?

No. Decision: a failed call is an error in all twelve SDKs (the error contract), so one error check sees every failure and a 404 is never mistaken for a success. A declared error response has its own error type, one per operation, status and schema, with its body decoded into the declared model (#117, #123). Rust returns the error as the `Err` side of a `Result`, with a typed error enum (D136).

## Do generated Go models have a `Hash` method?

No. Decision D144: every model in all twelve SDKs has structural value equality (`Equal` in Go), and no hash method is added for it, because a client has no use for one and a Go model with a slice or map field is not comparable.

## Does the SDK validate requests or responses against schema constraints?

Only the request body, and only when you ask. Decision D189: the `validateConstraints` option of `Configuration`, off by default, checks the request body against keywords such as `pattern`, length and range before it is sent. Responses are never checked, because the server is the authority. Only the models a request body can carry get a check, and a check is one call of a shared helper, so the validator grows with the number of checks and not with their text (the Cloudflare specification: about 125,000 lines before, 18,000 after, in PHP).

## What type is a duration, and what does it look like on the wire?

Decision D145: a duration is the language's own duration type, `time.Duration` in Go. On the wire it is the protobuf-JSON string, such as `"3600s"`, in all twelve SDKs, and not an ISO 8601 value.

## How do I decode zstd or brotli where the SDK has no codec for it?

Register a content decoder on the transport options: an encoding name and a function from the encoded body bytes to the decoded bytes. The SDK then advertises that name in `Accept-Encoding` on a buffered call and decodes a body sent with it through your function. No codec library is bundled, so you choose the one you trust. See [D205](decisions.md#d205-response-compression-is-pluggable).

## Can I map a schema to my own type with `typeMappings` or `importMappings`?

No. Decision D221: the OpenAPI Generator options `typeMappings` and `importMappings`, which put a type you supply in place of a schema, are not supported in any of the twelve SDKs. A type of your own cannot be tested by the generated suite, which round-trips every model (D220), and cannot be kept the same in all twelve SDKs, so the generated SDK may not build or may not read and write the wire form. The generator logs one warning naming the entries when either option is set. To change a name, rename the schema with the normaliser instead (see the language page, "Renaming types, fields and parameters").

## How are the models tested?

Every model in the specification is round-tripped by the generated test suite (D220): it is filled with random values its schema allows, drawn from a seeded faker library of the language, encoded to JSON, decoded, and compared with the model's own equality. The seed is fixed, so a failure is reproducible. The faker library of each language is named in the Testing section of its language page.

## Why is a property written as `null` when I set it to null?

Decision D222: a nullable property that has a schema default is written as an explicit `null` when it holds null, so the server and the SDK itself read it back as null rather than as the default. A nullable property with no default is still left out when it is null.

## How do I clear a field with a PATCH request?

Decision D460: generate the SDK with `threeStateOptional` set to `true`. An optional nullable property of a JSON PATCH body is then left out until you set it, written as `null` when you set it to null, and written as its value otherwise, so a partial update can clear one field and leave the others alone. The option is off by default, because it changes the type of those properties in most languages.

## Does a property missing from a response get its schema default?

Decision D225: yes, in all twelve SDKs and for every type. An optional property that has a schema `default` and is absent from the payload decodes to that default, whether it is a string, a number, a boolean, an array or an object; a `null` present on the wire stays null. An array or object default applies when its elements are strings, numbers, booleans, members of a referenced enum, dates, date-times or referenced models; Dart applies a date default on decode only, because its constructor defaults must be constants. A union default applies when its value matches exactly one branch of the union (D235); a value that matches none or several leaves the property unset.

## Can I switch generated behaviour on and off with feature flags, as ogen does?

Decision D226: no. Every SDK has one fixed shape, and the generator options each language page lists are the only switches. A flag would double the tests and goldens of every language.

## Can I set a query parameter once for every call?

Decision D1100: yes. `defaultQueryParams` on the client is an untyped map of query parameters that every request carries, and a parameter the call sends itself wins. The SDK does not turn a parameter of the document into a typed client option, because no OpenAPI keyword marks one.

## Can I choose which failures are retried?

Decisions D1101 and D1102: for one call, with the `shouldRetry` callback of the per-call options, which can stop or force a retry. The list of retried statuses is fixed. The author of a document can turn the retries of one operation off with `x-fern-retries: {disabled: true}`.

## Can I generate only some of the operations?

Yes. Pass the normaliser rule `FILTER` with `operationId`, `tag`, `method` or `path` values, and the other operations are dropped before any code is written: `--openapi-normalizer "FILTER=operationId:addPet|getPetById ; tag:store"`. The repository's `FILTER_TAGS`, `FILTER_METHODS` and `FILTER_PATHS` rules do the same job when `NORMALIZER_CLASS=io.github.mridang.codegen.AdvancedOpenAPINormalizer` is passed with them. The generator has no option of its own for this (D230). `method:query` and the name of a custom method keep the OpenAPI 3.2 operations declared with them.

## Can I add a middleware or interceptor to every request?

Use the call hook to add headers and observe each call's status and error, and pass your own transport to wrap every send, including retries. Body and response changes go through the transport. No middleware chain is added, and the comparison with other SDKs is in D231.

## Can I get a request without sending it, or read a large JSON response as a stream?

Yes, on every operation. `<operation>AsRequest` takes the arguments of the operation and returns its method, URL, headers and body, for a batch or a sender of your own ([D964](decisions.md#d964-every-operation-can-hand-over-its-request-without-sending-it)). `<operation>WithStreamingResponse` returns the response when its headers arrive, with the body unread and undecoded ([D965](decisions.md#d965-any-operation-can-hand-over-its-unread-response)).

## Can I call the URL a response gave me and still get the typed model?

Yes, with the per-call option `requestUrl`: the operation runs against that URL in place of its own path and query. The credential goes only to the origin of your base URL ([D966](decisions.md#d966-a-documented-operation-can-run-against-a-url-that-the-server-returned)).

### Does a multipart/mixed response stream?

Yes, when its media type declares an item schema (`itemSchema` in OpenAPI 3.2, `x-oai-itemSchema` in 3.0 and 3.1). The operation gets `<op>Stream`, the same stream as for JSON Lines, with one decoded item per part (D291). A `multipart/mixed` response with no item schema, and a sequential request body, are not streamed.

### Can I choose the content type of a multipart part, or send a part header?

Yes, when the document allows it (D297, D298). A part whose Encoding Object lists several content types or a range takes an optional `<part>ContentType` on the operation's Options, checked against the list. A part header with no fixed value takes an optional `<part><Header>` on the Options.

## What is a model called when its schema key has dots, hyphens, accents or is very long?

The whole key, in PascalCase, in every language: `Foo.Bar.Baz` is `FooBarBaz` and Twilio's `api.v2010.account.address` is `ApiV2010AccountAddress`. This is what OpenAPI Generator, oapi-codegen and openapi-python-client do ([the comparison](comparisons/model-names.md), D296). Only Kiota shortens, by making the dotted prefix a namespace. A letter with a mark loses the mark (`Café` is `Cafe`), a key with no Latin letter or digit becomes `Model` and a hash, and a name over 128 characters is cut with a hash. Two keys that give one name are numbered in key order (`String.compareTo`, so `Model` keeps its name and `model` becomes `Model2`), whatever order the document writes them in. Taking only the last dotted segment, dropping repeated words and honouring a name extension are declined: see the verdicts in [the comparison](comparisons/model-names.md).

## Why does GitHub fold the API and model files of my SDK in a pull request?

The `.gitattributes` of the SDK marks them as `linguist-generated=true`, so a review of a regenerated SDK starts with the files a person wrote. Click "Load diff" to see one. [The files marked as generated](how-it-works.md#the-files-marked-as-generated) says which files are marked and how to write the file by hand.

## Under review

These questions are open. Each one links to its issue, and none is decided.

* [The ogen parity list (#131)](https://github.com/mridang/kaminoid/issues/131).
* [The progenitor comparison (#134)](https://github.com/mridang/kaminoid/issues/134).
* [The swift-openapi-generator comparison (#153)](https://github.com/mridang/kaminoid/issues/153).

Typed response headers (D168), the Go date type (D130), OpenTelemetry spans and metrics (D141) and streaming responses and uploads (D118 to D127) were on this list and are now built.
