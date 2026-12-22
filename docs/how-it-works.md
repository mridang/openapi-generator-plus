# How it works

This page explains how one OpenAPI document becomes twelve SDKs, how the project proves the result is correct, and what every generated SDK has in common. It is written for people who want to change the generator and for users who want to know why the SDKs behave alike. Per-language details live in [languages](languages/), the type table in [types](types.md) and the settled decisions in [decisions](decisions.md).

## The idea

The generator is a set of twelve code generators for the OpenAPI Generator toolkit, registered as `java-plus`, `kotlin-plus`, `csharp-plus`, `php-plus`, `python-plus`, `ruby-plus`, `node-plus`, `dart-plus`, `go-plus`, `rust-plus`, `swift-plus` and `elixir-plus`. They share one rule: the twelve SDKs have the same public API shape, send the same bytes on the wire, accept and reject the same inputs and raise the same errors. They differ only where a language forces it, such as a builder in one language and a keyword list in another. A difference between two languages is a defect until someone can name the language feature that requires it.

## The pipeline

A run goes through these steps in order.

1. The OpenAPI document is loaded and, if you asked for it, rewritten by the normaliser.
2. The shared generator reads the document, prepares it further and builds the model that the templates render.
3. The language's Mustache templates produce the SDK source, its tests and its build files.
4. A formatter for that language runs in a Docker container over the output.
5. The result is checked in as a golden, and a spec builds, lints, formats and tests the golden.

### Reading OpenAPI 3.2

The bundled swagger-parser reads OpenAPI 3.0 and 3.1 only, and even its newest release returns no document for `openapi: 3.2.0`. The generator jar therefore registers a parser extension, `OpenApi32ParserExtension`, which swagger-parser asks once its own reader has given up, so 3.0 and 3.1 documents are read exactly as before and nothing changes on the command line. The extension reads a 3.2 document as written, maps the 3.2 constructs onto their 3.1 form and hands the result to the 3.1 reader; the document keeps `3.2.0` as its version. The mappings are: `$self` becomes the base URI that relative references resolve against, and a reference back into the document itself becomes a local one; a `$ref` to `components.mediaTypes` is replaced by the Media Type Object it names; a media type's `itemSchema` becomes its `schema` when it has none (the item of a streamed response); an Example Object's `dataValue` becomes its `value`, and without one a `serializedValue` under a JSON media type is parsed into the value; the fields the parsed model has no room for (a server's `name`, a tag's `summary`, `parent` and `kind`, a response's `summary`) are carried to the shared generator; and an operation under a path item's `query` field or in its `additionalOperations` map is moved into a path item of its own, so it is generated with its method like any other operation; a `querystring` parameter with form content becomes the exploded form query parameter that writes the same query string; a cookie parameter's `style: cookie` is carried to the generator, and every SDK writes such a parameter as RFC 6265 pairs without percent-encoding (D163); and `allowReserved` on a path parameter keeps `/` and the other path-legal reserved characters literal (D164), which 3.0 and 3.1 allow only for query parameters. Any other 3.2 field is passed to the 3.1 reader, which reports it as unexpected. See decisions [D150](decisions.md#d150-openapi-32-documents-load-through-a-parser-extension) to [D164](decisions.md#d164-allowreserved-applies-to-a-path-parameter-and-to-a-form-field).

A run validates the document by default, and any message of the parser ends it. The 3.1 reader also reports constructs that OpenAPI allows, so both versions pass through `ReadableDocument`, which leaves nothing for it to report: the fields 3.2 adds, a 3.2 response without a `description`, an operation without `responses` and a schema written as `true` or `false`. A 3.1 document takes this step only when the reader had messages. A field that no version of OpenAPI knows is still reported ([D310](decisions.md#d310-every-construct-openapi-allows-loads-with-validation-on)).

swagger-parser shares one OpenAPI 3.1 dereferencer between every parse in the JVM, and that object holds the document it is working on, so two documents read at the same time could be swapped. The generator jar registers `PerParseDereferencer31`, which gives each parse a dereferencer of its own, so one JVM can generate several SDKs in parallel.

### Normalising the specification

The normaliser is `AdvancedOpenAPINormalizer`. It first runs the stock OpenAPI Generator normalisation and then applies any of these rules whose key you passed in `--openapi-normalizer "RULE=VALUE,..."`, in this order:

| Rule | What it does |
|---|---|
| `CONTENT_ENCODING` | Turns the OpenAPI 3.1 `contentEncoding` keyword into the 3.0 `format: byte` or `format: binary` form the generators understand, and writes `contentMediaType` into the description. |
| `STRIP_PARAMS` | Removes the named parameters (a `\|`-separated, case-insensitive list) from every operation. The shared components stay. |
| `CLEAN_EMPTY_REQUEST_BODIES` | Finds request bodies that are effectively empty. In the default `Tag` mode a required empty body is tagged; in `Remove` mode an optional empty body is deleted. |
| `ONLY_ALLOW_JSON` | Keeps `application/json` as the only content type of request and response bodies, then fails the run if anything else is left. |
| `FILTER_PATHS` | Keeps only the paths that match at least one of the given regular expressions (a comma-separated list), so you can generate an SDK for part of an API. |
| `FILTER_METHODS` | Keeps only the operations whose HTTP method is in the given `\|`-separated, case-insensitive list (for example `get\|head` for a read-only SDK). A path left with no operation is removed. |
| `EXCLUDE_METHODS` | Removes the operations whose HTTP method is in the given list. It runs after `FILTER_METHODS`, so an exclusion always wins. |
| `FILTER_TAGS` | Keeps only the operations that carry at least one of the given tags (a `\|`-separated, case-insensitive list). Untagged operations are removed. A path left with no operation is removed. |
| `EXCLUDE_TAGS` | Removes the operations that carry at least one of the given tags. It runs after `FILTER_TAGS`, so an exclusion always wins. |
| `RUN_SCRIPT` | Runs your own JavaScript transformation through GraalVM. |
| `GARBAGE_COLLECT_COMPONENTS` | Removes components nothing refers to any more. Run it last so it sees the effect of the other rules. |

Two rules run before the stock normalisation, because it names a model for every schema that looks like one: a schema whose type is a string, a number or a boolean loses any `properties`, `required` and `additionalProperties`, which do not apply to it, and an `allOf` of one inline schema and members that only annotate it (a description, say) is replaced by that inline schema.

Some rules need no configuration because the generator applies them to every document when it processes it. They run in this order: OpenAPI 3.1 `prefixItems` tuples are turned into a plain array of any value, with the original per-index types written into the description, because no language has a portable fixed-length mixed tuple; `contentEncoding` is translated as above and `contentMediaType` is noted in the description; `additionalProperties: false`, which the parser reads as a boolean schema, is read as the plain `false` that marks a closed model; a `description` or `summary` written beside a `$ref` overrides the referenced text for that use ([D156](decisions.md#d156-text-written-beside-a-reference-overrides-the-referenced-text)); operations marked `x-internal: true` are dropped from the generator's view; and an operation with two or more `2xx` responses of different schemas gets one generated `oneOf` result type named `<OperationId>Response`, with the status-to-schema mapping kept so the right schema is used for the status that arrives. An operation whose `2xx` responses share one schema, or that has no body next to one schema, is left alone. A component that only refers to an enum, a list, a map or a free-form object, with text of its own or inside a one-member `allOf`, is replaced by a copy of that schema, so no empty class is written for it. Human-facing text (titles, summaries, descriptions) has its HTML entities decoded, because some specs produced by protocol-buffer tooling arrive with quotes and angle brackets escaped.

In an OpenAPI 3.1 or 3.2 document, three passes first give JSON Schema 2020-12 spellings the form the later steps know: keywords that shape a value beside a schema `$ref` become an `allOf` with the reference, a schema in `unevaluatedProperties` types the extra properties ([D311](decisions.md#d311-the-keywords-beside-a-schema-reference-and-unevaluated-properties-shape-the-model)), and binary content written without a schema or a type becomes `type: string, format: binary` ([D312](decisions.md#d312-binary-content-needs-no-format-binary-in-openapi-31)).

Before all of them, the generator rewrites what no later step can read: a `$ref` that points inside a component becomes a copy of its target, a property named with the empty string is dropped with a warning, and an `allOf` base whose discriminator cannot be realised is made inheritable or plain ([D281](decisions.md#d281-references-into-a-component-unnamed-properties-and-allof-bases-that-cannot-be-inherited)); an inline object in a property of a nested `allOf` becomes a named component ([D283](decisions.md#d283-inline-objects-in-a-property-of-a-nested-allof-become-components)).

The `x-internal` rule is how the shared test specification works: transport-test endpoints (echo, delay, compression, redirects, error statuses) live in the same file that the mock server serves, and are removed before generation so they do not become SDK methods.

The generator option `generationThreads` (or the system property `codegen.threads`) sets how many threads the per-file work after generation may use; the default is the number of processors. The stages that decide, check, render and write the files share one pool per JVM, sized by the system property or the number of processors; with the value 1 they leave the pool and run one after another on the calling thread, which is the way to rule out threading when an output looks wrong (D292). The generator option `exposedExtensions` lists operation-level vendor extensions (such as `x-audience`) that every SDK writes into that operation's documentation as `Extension <name>: <value>`; by default none are (D170). The operation documentation also shows the examples of the request body, of each success response and of each parameter (D169).

Every run also has a warning pass over the specification, after the stock normalisation and before the rules above. It logs each `$ref` that does not resolve inside the document (a dangling reference, or a reference that is not a local JSON pointer) each construct the generators ignore (callbacks, webhooks, Link Objects and the `xml` object), each path template or server URL that breaks the OpenAPI 3.2 grammar or names a parameter or variable that is not declared (D162), and each 3.2 operation or parameter the 3.2 loader had to leave out (D160, D161), with the JSON pointer of the place where it was found, such as `#/paths/~1pets/get/responses/200`. Each JSON Schema keyword the generators read and ignore (such as `not`, `if`/`then`/`else` or `patternProperties`) is logged once as well. By default the run stays lenient and carries on. Pass `-DstrictSpec=true` to the JVM and any of these warnings fails the run after all of them have been logged (D142).

### The shared generator

`AbstractBetterCodegen` is about six thousand lines and holds everything the twelve have in common, so changing it changes every SDK. It escapes literals and enum values, normalises doc comments, decides which model names collide with reserved words, adds per-operation server information, renders each operation's Options class, detects the security schemes in the document and exposes them to the templates, and prepares the data the templates need. Each language adds a thin `Better<Lang>Codegen` class with only what is its own: its type mappings, its reserved words, its identifier casing and its file layout.

Three small helpers sit beside it. `NamingConvention` names the casing strategies a language uses. `BarrelFileEmitter` is an opt-in interface for the index file that re-exports the Options classes, implemented by Python, Node, Dart and Rust. `WithTypeSignatureSupport` is an opt-in interface for companion signature files, implemented only by Ruby (RBS files for the Steep type checker). A change that must apply to every language goes into the shared class behind an opt-in flag where it could break one of them.

Operations are moving into a shared operation generator, in the package `generators/operation`. `SharedOperationGenerator` decides one `DecidedOperation` per operation (its names, verb and path, doc text, signature, return type and the models its file imports), `OperationTypes` decides the types it prints from the same models the model files use, and `AbstractBetterCodegen` only hands the decisions to the templates.

Which files an SDK gets is decided in one place, the file plan in `generators/files`. A language declares each file with its template, folder, name and the named conditions it depends on (the test and example options, the kinds of security scheme in the document), and the plan writes the files whose conditions hold. Which authenticators a security scheme gets is decided once for all languages in `generators/auth`: the kind, class name, constructor parameters and endpoints of each.

### Model generation (planned)

In the Java, Kotlin and Python SDKs the imports of a file come from the types that the file prints: operations and Options files in all three, and model files in Python. A printed type that is neither a generated model, a declared library type nor a built-in name stops the generation and names it, so an import cannot go missing without a failure. The other languages still take these imports from their own lists.

Model generation is moving out of the per-language classes into one shared model generator. A shared resolver reads each schema once into an immutable type tree, computes every model decision once (names, nullability, defaults, equality, hashing, boxing, inheritance, imports and file paths), and checks invariants that make a dangling reference or a duplicate name impossible to emit. Each language then declares its model syntax as a data object, with no code path of its own, and the model templates only print the decided values. The design, the decision catalogue and the migration order are in `src/main/java/io/github/mridang/codegen/generators/AGENTS.md` under "Shared model generator". Until each language's step lands, its model code stays as it is. Once a language migrates, a unit test in `./gradlew test` (no Docker) checks its descriptor, the invariants over the shape matrix and petstore for all twelve descriptors, and a ratchet that refuses model logic in its `Better<Lang>Codegen` class or its model templates. The normal build then catches the model bugs that the invariants and the ratchet can express, on every push. Seven of the benchmark's failure classes (RC-1, RC-2, RC-7, RC-10, RC-11, RC-14 and RC-15) are confirmed only by a compiler or formatter in the Docker benchmark run, so a bug of those kinds that the invariants do not express can still reach the benchmark first. Three classes (RC-6, RC-8 and the operation side of RC-12) have no check in the normal build yet; the design lists them as open.

### Templates

The SDK source is written only in Mustache templates under `src/main/resources/templates/<lang>/`. File content is never assembled in Java code, and templates never read vendor extensions. A template is the only durable source: the goldens are output and are never edited by hand. The same trees hold the templates for each SDK's tests, which is how every SDK ships tests with the same names and structure.

A few rules keep templates from breaking: a Mustache comment must never contain a literal tag; generated PHP and C# code may not use `//` comments; no generated file may contain an HTML entity (write `&#38;` where one is needed); and no generated file may disable a whole linter or rule set. A specific rule may be suppressed only by name, with the reason in the shipped configuration.

### Formatting

After generation each language's own formatter runs in a Docker container through `DockerFormatter`, a few containers at a time, and in parallel over the files where the tool allows it, because on a large spec formatting takes longer than generating. It fails loudly on any error; a swallowed formatter failure once left a language unformatted from run to run. Formatters install their tooling from the network, so regenerating on a laptop can show spurious differences, mostly in PHP and Swift. The rule is to commit all twelve goldens current, never a subset, and to treat a run that changes more than a hundred files as a missing formatter container, not as a real change.

### JVM options

The JVM options of the generator are in `etc/generator.jvmopts`, which the image's entrypoint and `etc/benchmarks/run.sh` both read, so the benchmark measures what the image runs. The image also carries an AOT cache (JEP 483, 514 and 515), recorded while the image is built by generating the petstore SDK in all twelve languages. It holds the loaded and linked classes and the method profiles of that run, so a run spends less time starting and warming up (decision D305). The cache never changes the output. It fits one JVM build, class path and object layout: with `-XX:+UseZGC`, `-XX:+UseCompactObjectHeaders` or a heap of 32 GB or more in `JAVA_OPTS`, the JVM prints a warning and runs without it. `JAVA_OPTS=-XX:AOTMode=off` turns it off without the warning.

## Goldens

A golden is a complete SDK generated from the petstore-derived fixture specification `src/spec/resources/specs/petstore/openapi.yaml`, committed under `src/spec/resources/generated/<lang>/`. It includes the source, the generated tests, the build manifest, a README and a `SKILLS.md` reference for AI assistants. Because it is committed, a change to a template shows up as a diff in the golden, and CI fails if regenerating leaves the tree dirty.

The fixture specification holds every shape the templates must handle. A new template shape is added to the `probe` specification (`src/spec/resources/specs/probe/openapi.yaml`) and all twelve goldens are regenerated. `FixtureVocabularyLeakTest` fails the build if petstore vocabulary such as `pet` or `swatch` leaks into a template or into generated test sample data, because real clients use the same templates.

Regenerate the goldens with `./gradlew test --tests 'Generate*ClientTest' --tests FixtureVocabularyLeakTest`. The build manifest of each golden is also where this documentation reads each language's version floor from.

## The specs and the gates

Each language has a set of specs under `src/spec/java/io/github/mridang/codegen/spec/<lang>/`. They do not generate anything. They take the committed golden and, inside a Docker container with that language's toolchain, build it, lint it, check its formatting, type-check or statically analyse it where the language has such a tool, run its generated tests, and check its reserved words. The exact classes differ a little by language (Java has a static-analysis spec, Go has a WebAssembly spec), but the client spec that runs the generated tests and the formatting spec exist everywhere. Linters and type checkers run in check mode over sources and tests, and a golden that fails one fails the build. Run one language end to end with `./gradlew verify -Pgroups=<lang>`, or everything with `./gradlew verify`.

`etc/ci-local.sh` is the single definition of green and CI runs the same steps. `etc/ci-local.sh check <Lang>` runs spotless, spotbugs, the unit tests and that language's specs, then requires a clean tree after regeneration. `check --quick` skips the integration specs. A commit is allowed only after the check has passed on it locally. A `ContainerLaunchException`, a `404 exec` or a container killed with exit code 137 is infrastructure, not a code failure; re-run that language once before concluding anything.

### Compiled examples

`AbstractExamplesSpec` reads `README.md` and `SKILLS.md` from the golden, takes every fence tagged with the SDK language, checks that each declares its kind, wraps them with the language's harness and builds them in the runtime container. The same golden ships `examples/quickstart`, built by `make examples` and run by `make examples-run`; it calls the example operation, the first operation that needs no parameter, body or security and is not deprecated, or only builds and closes the client when the spec has none. A language that declares a minimum runtime also has a `<Lang>MinRuntimeSpec` that runs its client spec in the image of that runtime.

### Shared helper containers

Two services support the generated tests. Chasm is a mock server that serves the full fixture specification, so each SDK's tests talk to a real HTTP server; Squid is a proxy used for the proxy and authentication tests. `SharedHelperContainers` starts one Chasm and one Squid per Gradle run on a shared network and stops them in the same shutdown hook that closes the network. `SharedRuntimeContainer` hands their addresses to every language container through environment variables (`CHASM_HTTP_URL`, `CHASM_HTTPS_URL` and the internal variants, `PROXY_URL` and others).

Every language's test fixture checks `CHASM_HTTP_URL` and `PROXY_URL`. When both are set it uses those instances and starts nothing; when they are not set it starts its own containers, so a generated SDK's tests still run on their own in a real project. Both servers are stateless, and no test may assume exclusive access to them. A new fixture must keep both paths.

No private key is committed, in the repository or in a generated SDK. `TestCertificates` generates a throwaway CA and one server certificate (names `chasm`, `wiremock`, `localhost`, `host.docker.internal` and `127.0.0.1`) with the JDK's `keytool` once per Gradle run, into a temporary directory that is deleted on exit. `SharedHelperContainers` gives the server certificate and key to the shared Chasm, and `SharedRuntimeContainer` mounts the directory read-only into each language container at the path that language's tests read `ca.pem`, `server.pem` and `server-key.pem` from. The generated SDK does not contain them. `NoCommittedPrivateKeysTest` fails the build if a private key appears under `src/main` or `src/spec/resources`.

### The public API shape

A script that compared the public surfaces of the twelve SDKs was removed, so nothing in the build tells you yet when a public signature changes or leaks an internal type. The replacement is a set of Java specs that keep a reviewed snapshot of each surface, check that every public type is exported and that no public signature exposes a third-party type, and it is tracked in [#122](https://github.com/mridang/openapi-generator-plus/issues/122). Until it lands, the rule is that a public member is added to all twelve in the same change and that a difference between two languages needs a named language feature behind it.

### The test parity check

Each language's client spec ends by reading the JUnit XML its test runner wrote and saving a summary to `build/test-parity/<lang>.json`: how many tests ran and the canonical key of each. `TestParitySpec` then compares the summaries of the languages that ran. It is ordered after every other spec and runs on its own, and it waits for any client spec still marked as running. It ignores summaries older than the current run, so a run of two languages compares those two and a run of one skips with a message.

A key is `group::test`. The group is the unit under test, read from the class, module, suite or function-name prefix of the language, and the test is its name reduced to lower-case words with the language's test prefix, case number, parameter suffix and repeated group words removed, so Java `testFooBar`, Python `test_foo_bar`, Go `TestFoo_Bar`, Rust `test_foo_bar`, Swift `testFooBar()`, Elixir `test foo bar`, C# `FooBar`, Ruby `test_0001_foo bar` and the Node, Dart and PHP sentences all meet. `Exception` is read as `Error`. A group or test is common when at least two thirds of the languages that ran have it. The spec fails when a language lacks a common group or has a group no other language has, when a report cannot be read, and when a language reports zero tests. When all twelve ran it also fails on a common test a language lacks and on an allow entry that no longer matches a gap; tests only one language has are normal and are only logged, and test names are not judged on a partial run because common is only meaningful for the whole family.

Every gap is a decision, recorded with a reason in `src/spec/resources/test-parity-allow.json`: `missingGroups`, `extraGroups` and `missingTests` per language, and `partialGroups` for groups only some languages have. A key ending in `*` covers a prefix. Entries marked `tracked in #118` are real differences waiting for an owner; the rest name the language feature that forces them. The classes live in `src/spec/java/io/github/mridang/codegen/spec/parity/` and their unit tests mirror them under `src/test`.

Once `src/spec/resources/test-catalogue.txt` lists behaviours, the spec compares by behaviour id instead (the group and quorum comparison above stays for as long as the catalogue is empty). The catalogue has one line per behaviour, `areaNNN | plain-English promise`, with a trailing `| multi` for a behaviour that several tests intentionally cover. An id is an area (lower-case letters only) and exactly three digits, such as `transport014`. A test name is a plain sentence and never carries the id: every generated test carries its id in the test metadata of its language, `@Tag("transport014")` beside `@DisplayName("retries on 503")` (Java, Kotlin), `[Trait("bhv", "transport014")]` beside `[Fact(DisplayName = "retries on 503")]` (C#), `->group('transport014')` (PHP), `@pytest.mark.bhv("transport014")` (Python), `tags: ['transport014']` (Dart), `@tag bhv: "transport014"` (Elixir), a `// bhv: transport014` comment line directly above the test (Node, Go, Swift), a `/* bhv: transport014 */` block comment (Rust, whose unit tests sit in library source that allows no line comment) or `# bhv: transport014` (Ruby). The test runners do not write that metadata into their JUnit reports, so each client spec reads the ids from the SDK's test sources (`TestIdIndex`) and matches every reported test to its declaration by name: both are lower-cased with every character that is not a letter or digit removed, and the declaration whose name ends the reported name gives the id (the longer name first, then the one in the class, suite or file the report names, then the one matched by the kind of name reported, display name or identifier); tests are counted per suite, so tests with the same sentence in different suites each keep their own id. A reported name that two tests with different ids match equally well fails the check, so two tests in one scope never share a sentence. The check fails, per language, on a catalogue id the language lacks (listed with its promise), on an id that is not in the catalogue, on an id used by two tests (unless the catalogue line is `multi`), on a test with no id, and on an exception that is stale. Gaps are excused in `src/spec/resources/test-catalogue-exceptions.txt`, plain lines `language | areaNNN | specific reason`, or `language | *unnumbered | reason` for a language that has tests without an id. Only the languages that ran are compared, and a run of fewer than two is skipped.

### How work and decisions are tracked

Open work is a GitHub issue in the milestone "Rebuild: harmonised SDKs", and the list is in [decisions](decisions.md#under-review). Settled decisions live in the `AGENTS.md` files, with the reason, so that review does not reopen them, and in [decisions](decisions.md) for people who use the SDKs. Work is done in direct batches grouped by the kind of bug: edit the templates, regenerate, run the quick gate, commit once per batch and push once per round. Every fix needs a test or a golden that fails without it, in all twelve languages when the bug could exist in all twelve.

## The standard every SDK follows

Every generated SDK has the same parts in the same order. Names follow the language's own casing, and every error type ends in `Exception` in all twelve languages (#320), and the examples below use the shape of the Java SDK.

### The client

The entry point is a class named `Client`; the `clientClassName` option renames it. It owns the connection, and each tag in the API is a typed field on it (`client.pet`). Operations are methods with required parameters first, then the server, then an options object for the optional parameters, then the per-call cancellation handle where the language has one. A client that is closed raises the language's built-in state error when used again. C# spells this `Dispose`, Java uses `AutoCloseable`, and Python uses a context manager.

Every operation also has a variant that returns the raw response (`...WithHttpInfo` in Java), carrying the status code, the body as received and the lower-cased headers. It is the way to read a response header.

### Configuration and transport

Two objects configure a client, and they stay separate on purpose. `Configuration` holds what belongs to the API: the base URL, the default headers and the authenticator. `TransportOptions` holds how bytes travel: proxy, TLS settings, timeout, retries, redirects and an optional caller-supplied HTTP client. Both are built with a builder in every language except Elixir, which takes a keyword list because its data is immutable. The string forms of both hide the proxy password and any default header that carries a credential.

A caller may pass the language's standard HTTP client object. The SDK keeps its own defaults on top of it, never closes a client it did not create, and refuses combinations that conflict, such as a supplied client together with a proxy.

`timeout` is one end-to-end budget in milliseconds, covering connecting, TLS, redirects, retries and the body. Redirects are limited: a redirect to a non-HTTP address and a replay of a request body from HTTPS to HTTP are refused. The SDK ignores proxy settings from the environment; only the `proxy` option counts. A custom CA certificate replaces the system store and is validated whenever it is set.

### Servers and authentication

If the document declares servers, the SDK exposes each one as a constant, and server variables are checked against their allowed values. A server that an OpenAPI 3.2 document names is also found by that name, and a name no server has fails with the language's argument error, which lists the known names (decision [D153](decisions.md#d153-a-named-server-is-found-by-its-name)). Servers declared on a path item apply to every operation under that path that declares none of its own, exactly like servers declared on the operation: the operation can be sent to one of them, and without a choice it goes to the client's base URL. A document without servers means the single server `/`, relative to where the document is served; an SDK has no such location, so its default base URL is then `http://localhost` in all twelve and the caller sets the real one (decision [D134](decisions.md#d134-a-document-without-servers-defaults-to-httplocalhost)). A document without paths, which OpenAPI 3.1 allows, generates its models and no operations. Authentication is a set of authenticators, one per security scheme in the document: bearer token, HTTP basic, API key (header or query), OAuth 2 client credentials, authorization code, password and implicit flows, and OpenID Connect. `Client.withToken(url, token)` is the shortcut for the common bearer case. A `NO_AUTH` value means a request needs no credentials.

OAuth 2 and OpenID Connect share one token manager. It caches the access token, refreshes it sixty seconds before its declared expiry, uses the refresh token when the server issues one, and, when an API call is answered with 401, drops the access token and sends the request once more with a fresh one. A second 401 is raised as an error; a request with a stream or multipart body is not replayed, and API key, basic and bearer authenticators never replay. Credentials may be sent in the token request body or in a Basic header. Scopes are sent in the order the document declares them, and OpenID Connect always requests `openid`.

### Options and retries

An operation that has optional parameters takes an Options object. Every Options object also accepts three per-call settings that apply to that call only: `timeout`, `maxRetries` and `headers`. The `headers` setting adds request headers after the default headers; authentication headers are applied last and still win.

Every SDK orders an operation's arguments the same way: the path parameters, then the required arguments (a required body, a required Options object), then the optional ones (an optional body, the server, an optional Options object), each group in the order the spec declares it. A required argument never follows an optional one, because TypeScript and Python reject that, so a spec with an optional body ahead of a required query parameter gets the body after the Options object. The shared generator sets that order once in `operation/SharedOperationGenerator.requiredFirst`, and every template reads it.

Retries are on by default: two retries, and `0` turns them off. A call is retried after a network error that happened before any response, and after HTTP 408, 409, 429 and 500 to 599 except 501. The wait starts at half a second, doubles up to eight seconds and is shortened by up to a quarter at random, and a `Retry-After` header (seconds or an HTTP date, capped at sixty seconds) replaces it. Retries share the one end-to-end timeout and never extend it, and a request whose body is a `BodySource` is retried only when the source is replayable. A streaming call is retried only until the response headers are accepted, never after the first body byte. The SDK adds a `User-Agent` of the form `<package>/<version> (<language>)` unless you set your own. It adds a unique `X-Request-ID` header only when you turn request ids on in the transport options (`injectRequestId(true)` in each language's spelling); they are off by default in all twelve SDKs, and a header you set yourself always wins.

### Errors

Every SDK raises the same error for the same failure. All errors descend from one root, whose prefix is the `errorPrefix` option (default `OpenAPI`), and each one lives in the SDK's errors namespace:

```
OpenAPIException                      root
├── ApiException                      an HTTP response came back, or none did
│   ├── ClientException               4xx: BadRequest 400, Unauthorized 401, Forbidden 403,
│   │                             NotFound 404, Conflict 409, UnprocessableEntity 422,
│   │                             TooManyRequests 429
│   ├── ServerException               5xx: InternalServerErrorException 500
│   └── NetworkException              no response: refused, DNS, TLS, reset (status 0)
│       └── NetworkTimeoutException   the request timed out (status 0)
├── SerializationException            any encode or decode failure, either direction
├── OAuth2ServerException             the token endpoint answered with an error
└── OAuth2TokenException              the token endpoint answered 2xx but unusably
```

An `ApiException` carries the status code, the response headers and body, and the request method and path (without the query string, which may hold a credential). A missing `responseHeaders` means no response arrived; an empty map means a response arrived with no headers. A mistake by the caller, such as a bad proxy URL, an empty credential or a server variable outside its allowed values, is not an SDK error: it raises the language's own argument error. The SDK has no cancellation API of its own. It uses the language's native one, and a cancelled call raises the platform's own cancellation signal and is never reported as a timeout.

### Models and serialisation

Each schema becomes a model, each enum a typed enum, each `oneOf` and `anyOf` a union (see [types](types.md)). A `oneOf` with no discriminator whose variants accept the same JSON type logs one generation-time warning naming the schema and the variants, and its variants keep their declaration order. A discriminator with no `mapping` takes its values from the `const` (or single-value `enum`) each member declares for the discriminator property, when every member is a reference that declares a different one; otherwise the schema names are the values. The wire rules are the same everywhere: object keys are written in declaration order with `additionalProperties` after them; strings are written literally; a request body is never decoded and re-encoded when it is binary; a space is `%20` in a query string and `+` in a form body; and unknown enum values, discriminators that match nothing and malformed values are a `SerializationException`. Void responses are never decoded. The client does not enforce schema constraints such as `pattern` or `minimum`; the server owns validation.

Out of scope for every SDK: callbacks and webhooks, XML bodies, Link Objects and mutual TLS. An OpenAPI 3.2 document loads (see "Reading OpenAPI 3.2" above); the remaining 3.1 and 3.2 features are tracked as separate epics, and the public API shape is fixed now so that those features are additive.

## Where to go next

For the types each SDK uses, see [types](types.md). For what one language needs and accepts, see its page under [languages](languages/). For the choices that are settled and the work that is deferred, see [decisions](decisions.md). For the contributor rules in full, read the repository `AGENTS.md` and the scoped `AGENTS.md` for the generators and for the language you touch.
