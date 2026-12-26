# Kaminoid - An OpenAPI Client Generator

**Kaminoid** is a command-line tool that reads the description of a web API and
writes a client library for it. It writes the library in any of twelve
languages: Java, Kotlin, C#, PHP, Python, Ruby, Node.js / TypeScript, Dart, Go,
Rust, Swift and Elixir. The twelve libraries have the same methods, options,
errors and retry behaviour, and they send the same bytes.

Formerly openapi-generator-plus. The published container image and jar still
have older names, which are given below.

This page uses a few terms:

- An **OpenAPI document** (also called a specification) is a JSON or YAML file
  that lists the operations of a web API, with their inputs and outputs.
  Kaminoid reads versions 3.0, 3.1 and 3.2.
- A **client**, or SDK, is the library that Kaminoid writes. Your program calls
  its methods, and the client sends the HTTP requests.
- A **generator** is the part of Kaminoid that writes one language. The
  generator for Python is called `python-plus`.
- The **transport** is the part of a client that sends the bytes: the HTTP
  library, with its proxy, TLS and timeout settings.
- A **golden** is a complete example client that is stored in this repository
  and tested with every change.

Kaminoid writes clients only. It does not write servers. It is built on
[OpenAPI Generator](https://openapi-generator.tech), and you do not need to know
that project to use this one.

## Installation

The latest release is
[v1.10.0](https://github.com/mridang/kaminoid/releases/tag/v1.10.0). It was made
before the project was renamed. This is what is published and what is not:

| Artifact | Where | State |
|---|---|---|
| Container image | `ghcr.io/mridang/openapi-generator-plus:1.10.0` | Published for `linux/amd64`. There is no `latest` tag. |
| Jar | `codegen-plus-1.10.0.jar` on the [release page](https://github.com/mridang/kaminoid/releases/tag/v1.10.0), and `io.github.mridang:codegen-plus:1.10.0` on Maven Central | Published |
| Container image with the new name | `ghcr.io/mridang/kaminoid` | Not published yet |
| Native binary for Linux x64, which needs no Java and no Docker | The release page | Not published yet |
| Web page | GitHub Pages | Not published yet |
| npm package `@mridang/kaminoid` | The release page and npm | Not published yet |

This page describes the `master` branch, which is newer than v1.10.0. A feature
that v1.10.0 does not have is marked "after v1.10.0". To use such a feature,
[build Kaminoid from source](#building).

### Using Docker

Pull the image:

```sh
docker pull ghcr.io/mridang/openapi-generator-plus:1.10.0
```

Mount your folder on `/work`, as the examples below do. Do not mount it on
`/local`: the image keeps its own jar there, and the mount would hide it.

### Using Java

You need Java 25 or newer and two jars: Kaminoid, and the command line of
OpenAPI Generator 7.28.0. Use exactly that version of the second jar.

```sh
curl -fsSLO https://github.com/mridang/kaminoid/releases/download/v1.10.0/codegen-plus-1.10.0.jar
curl -fsSLO https://repo1.maven.org/maven2/org/openapitools/openapi-generator-cli/7.28.0/openapi-generator-cli-7.28.0.jar
```

Put Kaminoid first in the class path. On Windows, write `;` in place of `:`.

```sh
java -cp codegen-plus-1.10.0.jar:openapi-generator-cli-7.28.0.jar \
  io.github.mridang.codegen.Main generate \
  --input-spec petstore.json --generator-name python-plus --output client
```

## Usage

This example writes a Python client for the public Swagger Petstore API and calls
it. You need Docker, Python 3.10 or newer and `curl`, on Linux or macOS.

```sh
mkdir kaminoid-demo && cd kaminoid-demo
curl -fsSL -o petstore.json https://raw.githubusercontent.com/mridang/kaminoid/v1.10.0/src/test/resources/petstore3.openapi.json
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name python-plus --output client
python3 -m venv .venv
.venv/bin/pip install ./client
```

The `docker run` command ends with a table that says `python-plus ok`. Save this
as `main.py`:

```python
import asyncio

from openapi_client.client import Client
from openapi_client.errors import ApiException


async def main() -> None:
    with Client.with_token("https://petstore3.swagger.io/api/v3", "any-token") as client:
        print(await client.store.get_inventory())
        try:
            await client.pet.get_pet_by_id(-1)
        except ApiException as error:
            print(error.status_code, error.response_body)


asyncio.run(main())
```

Run it with `.venv/bin/python main.py`. It prints the number of pets in each
state, and then `404 Pet not found` for a pet that does not exist. The numbers
change, because everyone shares that server.

For your own API, replace `petstore.json` with your document, and the address
and the token with yours. Each client has a `README.md` for people and a
`SKILLS.md` for coding assistants. They describe the methods of that client.

### Writing Several Clients

Separate the generator names with commas. Each client then goes to a folder of
its own, such as `clients/go-plus`:

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name go-plus,java-plus --output clients
```

### Formatting the Output

After it writes the files, Kaminoid formats them. For that it starts a container
with the formatter of the language, which needs Docker and network access. The
published image has no Docker inside, so **its output is not formatted**. The
code still builds, except in Go, where you must run one more command (see
[Go](#go)). To skip this step when you run the jar, set the environment variable
`SKIP_DOCKER_FORMAT=true`.

Each client also has a `Makefile`. Its `format` target runs the formatter of the
language, if you have it installed.

## Configuration

Settings come from three places: the arguments of the command, the options of
the client and the rules that change the document.

### Command-Line Arguments

These are the arguments of `generate` that you need most. For the full list, run
the image with `help generate`.

| Argument | Short | Description |
|---|---|---|
| `--input-spec` | `-i` | The OpenAPI document, as a path or a URL. Required. |
| `--generator-name` | `-g` | The generator, or several separated by commas. Required. |
| `--output` | `-o` | The folder to write to. |
| `--config` | `-c` | A YAML or JSON file with client options. |
| `--additional-properties` | `-p` | Client options as `name=value` pairs, separated by commas. |
| `--openapi-normalizer` | | Rules that change the document before the client is written. See [Changing the Document](#changing-the-document). |
| `--skip-validate-spec` | | Continue when the document has mistakes. The client may then be wrong or incomplete. |
| `--allowed-ref-origins` | | The other servers that the document may load parts from, separated by commas. After v1.10.0. |

A document can refer to parts at any web address, and the generator downloads
them. Use `--allowed-ref-origins` for a document that you do not trust. It takes
origins, such as `https://schemas.example.com`. With any other origin the run
stops with exit status 2 before it contacts that server. An empty value
(`--allowed-ref-origins ""`) allows no other server.

### Client Options

Client options change the code that is written. Put them in a file, such as this
`config.yaml` for Python, and pass it with `--config config.yaml`:

```yaml
packageName: petstore_client
clientClassName: Petstore
errorPrefix: Petstore
```

These options work for every language:

| Option | Default | Description |
|---|---|---|
| `clientClassName` | `Client` | The name of the class that your program creates. |
| `errorPrefix` | `OpenAPI` | The start of the name of the main error type. The default gives `OpenAPIException`. |
| `envVarPrefix` | The title of the API, else `API` | The prefix of the environment variables that a client reads credentials from. |
| `pagination` | `auto` | `auto` adds a method that reads all pages of a list. `off` adds none. |
| `paginationOverrides` | | A JSON object that sets the paging style of an operation by its id, or `none`. |
| `sseTerminator` | | The value that ends an event stream, such as `[DONE]`. |
| `threeStateOptional` | `false` | In the body of a JSON `PATCH` request, keep "not set", "null" and "a value" apart. |
| `exposedExtensions` | | The `x-` extensions of an operation to copy into its documentation, separated by commas. |
| `generateExamples` | `false` | Also write a small example program to `examples`. |
| `codeSamples` | `false` | Also write a call of each operation to `code-samples.overlay.yaml`. After v1.10.0. |
| `generateUnitTests` | `false` | Also write tests of the shared parts of the client. See [Testing a Client](#testing-a-client). |
| `generateTests` | `false` | Write the complete tests of the golden. They only work with the example document of this repository. |
| `skipFormatter` | `false` | Do not start the formatter container. |
| `generationThreads` | The number of processors | The number of threads for work on single files. |
| `licenseId`, `licenseUrl` | The licence in the document, else `MIT` | The licence of the client. |
| `authors` | The contact in the document | The names of the authors, separated by commas. |
| `repositoryUrl`, `homepageUrl`, `documentationUrl`, `issueTrackerUrl` | | Addresses for the package file and the `README.md` of the client. |

The options that name the package differ by language. They are in the section of
each language under [Supported Languages](#supported-languages).

The command `config-help` lists the options of one generator:

```sh
docker run --rm ghcr.io/mridang/openapi-generator-plus:1.10.0 config-help -g go-plus
```

It also lists options that come from OpenAPI Generator and that Kaminoid does not
document: `allowUnicodeIdentifiers`, `disallowAdditionalPropertiesIfNotPresent`,
`ensureUniqueParams`, `enumUnknownDefaultCase`, `legacyDiscriminatorBehavior`,
`prependFormOrBodyParameters`, `sortModelPropertiesByRequiredFlag` and
`sortParamsByRequiredFlag`. Leave them at their defaults.

The options `typeMappings` and `importMappings` of OpenAPI Generator are not
supported. The generator logs a warning when you set one.

### Changing the Document

The **normalizer** changes the document before the client is written. Use it to
keep only a part of an API, or to repair a document that you cannot edit.

The rule `FILTER` keeps the operations that match an operation id, a tag, a
method or a path. This command keeps two operations:

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name python-plus --output client \
  --openapi-normalizer "FILTER=operationId:addPet|getPetById"
```

Kaminoid adds the rules in the table below. **They are ignored unless you also
select its own normalizer** with `NORMALIZER_CLASS`. It is easiest to write both
in the `--config` file:

```yaml
openapiNormalizer:
  NORMALIZER_CLASS: io.github.mridang.codegen.AdvancedOpenAPINormalizer
  FILTER_METHODS: get
```

On the command line, separate them with commas:

```sh
--openapi-normalizer "NORMALIZER_CLASS=io.github.mridang.codegen.AdvancedOpenAPINormalizer,FILTER_METHODS=get"
```

The log says `Invalid openapi-normalizer rule name` for each of these rules, also
when the rule works. A rule that works has a line `Executing rule` as well.

| Rule | Description |
|---|---|
| `FILTER_PATHS` | Keep the paths that match a regular expression, such as `/store.*`. |
| `FILTER_METHODS` | Keep the operations with these HTTP methods, such as `get\|head`. |
| `EXCLUDE_METHODS` | Remove the operations with these HTTP methods. |
| `FILTER_TAGS` | Keep the operations with one of these tags. |
| `EXCLUDE_TAGS` | Remove the operations with one of these tags. |
| `STRIP_PARAMS` | Remove these parameters from every operation. |
| `ONLY_ALLOW_JSON` | Keep only `application/json` bodies. The run fails if another type is left. |
| `CLEAN_EMPTY_REQUEST_BODIES` | Mark (`Tag`) or delete (`Remove`) request bodies that are empty. |
| `CONTENT_ENCODING` | Turn the OpenAPI 3.1 keyword `contentEncoding` into the older `format`. |
| `GARBAGE_COLLECT_COMPONENTS` | Remove the parts that nothing refers to any more. |
| `RUN_SCRIPT` | Change the document with your own JavaScript file. It does not work with the published image or jar, which lack the JavaScript engine. The run stops with `NoClassDefFoundError: org/graalvm/polyglot/Context`. |

Names in a list are separated by `|`. An operation marked `x-internal: true` is
always left out.

### Runtime Settings

| Setting | Description |
|---|---|
| `SKIP_DOCKER_FORMAT=true` | Environment variable. Do not start the formatter container. |
| `JAVA_OPTS` | Environment variable of the image, with options for the Java process, such as `-Xmx4g`. |
| `-DstrictSpec=true` | Java option. Stop when the document has a part that is ignored or a reference that leads nowhere. Without it, the run logs a warning and continues. |
| `-Dcodegen.languages=1` | Java option. Write one language at a time, in place of two. This needs less memory. |

## Supported Languages

The minimum version comes from the package file of each golden. The link opens
the page with all details of that language.

| Language | Generator | Minimum version | HTTP library | Calls |
|---|---|---|---|---|
| [Java](docs/languages/java.md) | `java-plus` | Java 21 | `java.net.http.HttpClient` | Blocking |
| [Kotlin](docs/languages/kotlin.md) | `kotlin-plus` | Kotlin 2.2 on JVM 17, or Android 8.0 | Ktor | `suspend` |
| [C#](docs/languages/csharp.md) | `csharp-plus` | .NET 10, C# 14 | `HttpClient` | `Task` |
| [PHP](docs/languages/php.md) | `php-plus` | PHP 8.3 | Symfony HTTP client | Blocking |
| [Python](docs/languages/python.md) | `python-plus` | Python 3.10 | urllib3, or httpx | `async` |
| [Ruby](docs/languages/ruby.md) | `ruby-plus` | Ruby 4.0 | Faraday | Blocking |
| [Node.js / TypeScript](docs/languages/node.md) | `node-plus` | Node.js 22 | `fetch` | `Promise` |
| [Dart](docs/languages/dart.md) | `dart-plus` | Dart 3.11 | `package:http` | `Future` |
| [Go](docs/languages/go.md) | `go-plus` | Go 1.26 | `net/http` | Blocking |
| [Rust](docs/languages/rust.md) | `rust-plus` | Rust 1.89 | reqwest | `async` |
| [Swift](docs/languages/swift.md) | `swift-plus` | Swift 6.0, macOS 13, iOS 16 | `URLSession` | `async throws` |
| [Elixir](docs/languages/elixir.md) | `elixir-plus` | Elixir 1.17 on OTP 27 | Req | Blocking |

Each client has one style of call, the usual one of its language. There is no
second, blocking version of an `async` client. The type that each language uses
for each OpenAPI type is in the [type table](docs/types.md).

### What Every Client Supports

These features are the same in all twelve languages:

| Feature | Description |
|---|---|
| Authentication | Bearer token, Basic, Digest, API key in a header, a query parameter or a cookie, OAuth 2 (client credentials, authorization code with PKCE, password, implicit and device flows) and OpenID Connect. |
| Credentials | Passed as arguments, or read from environment variables. A client can hold one credential for each security scheme. |
| Token refresh | OAuth 2 and OpenID Connect tokens are cached and renewed 60 seconds before they expire. After a 401 the request is sent once more with a new token. |
| Saved tokens | Save a token, use it again in a later process, and revoke it. After v1.10.0. |
| Retries | Two by default, for network errors and for statuses 408, 409, 429 and 500 to 599, except 501. The wait grows from half a second to 8 seconds. A `Retry-After` header is respected. |
| Timeout | One limit for the whole call, with all retries and redirects. The default is 60 seconds. |
| Cancellation | The usual way of the language, such as a thread interrupt, a cancelled task, an `AbortSignal` or a `context.Context`. |
| Pagination | A method that ends in `Pages` reads a list page by page. It knows cursors, offsets, page numbers, `Link` headers and next addresses in the body. |
| Streaming | Large downloads and uploads are not held in memory. JSON Lines, JSON text sequences and server-sent events arrive one item at a time. |
| Models | Typed models and enums, unions for `oneOf` and `anyOf`, exact decimals for `format: decimal`, and equality by value. |
| Multipart | File uploads, sent as they are read. |
| Transport | Proxy, extra CA certificate, redirects, a limit on the response size, and your own HTTP client. |
| Idempotency key | One generated key for each call that changes something, the same in every retry. Off by default. |
| Call hook | Your code runs before and after each call. Use it for logs, metrics and OpenTelemetry. |
| Checks | Optional checks of a request body against limits such as `minLength` and `pattern`. Off by default. |
| Test support | An interface for each API group, so that a test can use a fake client. |
| Request controls | Default query parameters, a request that is built but not sent (`...AsRequest`), and an unread response (`...WithStreamingResponse`). After v1.10.0. |
| `REFERENCE.md` | A page in each client with an example of every operation. After v1.10.0. |
| `.gitattributes` | Marks the API and model files as generated, so that GitHub folds them in a pull request. After v1.10.0. |

### What Differs

| Language | Compressed responses it can read | OpenTelemetry | Proxy and own CA |
|---|---|---|---|
| Java | gzip, deflate; br and zstd with an optional library | Adapter | Yes |
| Kotlin | gzip, deflate; br and zstd with an optional library | Adapter | Yes. Without a proxy setting, it uses the one of the JVM. |
| C# | gzip, deflate, br | Adapter | Yes, but not in a browser |
| PHP | gzip, deflate; br and zstd with an extension | Adapter | Yes |
| Python | gzip, deflate; br and zstd with the extra `compression` | Adapter | Yes |
| Ruby | gzip, deflate; br and zstd with an optional gem | Recipe | Yes |
| Node.js | gzip, deflate, br; zstd where the runtime has it | Adapter | Yes on Node.js, but not where only `fetch` exists |
| Dart | gzip, deflate | Recipe | Yes, but not in a browser |
| Go | gzip, deflate; br and zstd with the package `pkg/codecs` | Adapter | Yes |
| Rust | gzip, deflate, br, zstd, each a feature that is on | Adapter, with the feature `opentelemetry` | Yes, but not in a browser |
| Swift | gzip, deflate | Recipe | Yes on Apple systems, but not on Linux |
| Elixir | gzip, deflate; br with an optional library, zstd on OTP 28 | Recipe | Yes |

"Adapter" means that the client contains the class. "Recipe" means that the
`README.md` of the client shows the code to copy. Where a proxy or an own CA is
not possible, the client raises an error when you set one.

### Testing a Client

A client has no tests in it by default, so the test commands below have nothing
to run until you write some.

The option `generateUnitTests=true` adds tests of the shared parts. They need the
packages in `.openapi-generator/DEV-DEPENDENCIES`. In v1.10.0 they do not work
for every document. In a trial with the document of the example above, all of
them passed in Ruby and Elixir, and some failed in Go, Java, PHP, Python and
Rust. In C#, Dart and Node.js they did not build. In Swift, `swift test` found no
tests, because the package does not list them. Kotlin was not tried.

The goldens have complete tests, which this repository runs. See
[Building](#building).

### Java

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name java-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `invokerPackage` | `org.openapitools` | The main Java package. |
| `apiPackage` | `<invokerPackage>.api` | The package of the API classes. |
| `modelPackage` | `<invokerPackage>.model` | The package of the models. |
| `groupId` | The main package | The Maven group. |
| `artifactId` | The last part of the main package and `-client` | The Maven artifact. |
| `artifactVersion` | The version in the document, else `1.0.0` | The Maven version. |
| `sourceFolder` | `src/main/java` | The folder of the source code. |

Build the client with `mvn compile` and test it with `mvn test`. **Use JDK 25 for
the build.** The build passes an option to the compiler that JDK 21 does not
know. The finished client runs on Java 21.

The client uses the HTTP client of the JDK, and Jackson for JSON. A call blocks
its thread, so use virtual threads for many calls at once. An interrupt of the
thread cancels the call. The client works in a GraalVM native image. It does not
run on Android: use the Kotlin client there.

Golden: [src/spec/resources/generated/java](src/spec/resources/generated/java)

### Kotlin

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name kotlin-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `invokerPackage` | `org.openapitools` | The main Kotlin package. |
| `apiPackage` | `<invokerPackage>.api` | The package of the API classes. |
| `modelPackage` | `<invokerPackage>.model` | The package of the models. |
| `groupId` | The main package | The Gradle group. |
| `artifactId` | The last part of the main package and `-client` | The name of the project. |
| `artifactVersion` | The version in the document, else `1.0.0` | The version of the project. |
| `sourceFolder` | `src/main/kotlin` | The folder of the source code. |

Build the client with `gradle assemble` and test it with `gradle test`. You need
your own Gradle, 8.10 or newer. Do not use `gradle build` on code from the image:
it also checks the style, and that code is not formatted.

Every operation is a `suspend` function. To cancel a call, cancel its coroutine.
The client uses Ktor, and `kotlinx.serialization` for JSON. It runs on the JVM.
Support for Android 8.0 and newer came after v1.10.0. Other Kotlin targets do not
work.

Golden: [src/spec/resources/generated/kotlin](src/spec/resources/generated/kotlin)

### C#

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name csharp-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `packageName` | `OpenApi` | The NuGet package, the namespace and the project folder. |
| `packageVersion` | The version in the document, else `1.0.0` | The version of the package. |
| `sourceFolder` | `src` | The folder of the project. |
| `targetFramework` | `net10.0` | The target framework. No other value is accepted today. |

Build the client with `dotnet build src/OpenApi` and test it with `dotnet test`.
If you set `packageName`, use that name in the path.

Every operation returns a `Task` and takes a `CancellationToken`. The client
needs no other package at run time. It works with trimming and Native AOT.

Golden: [src/spec/resources/generated/csharp](src/spec/resources/generated/csharp)

### PHP

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name php-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `invokerPackage` | `OpenAPI\Client` | The main namespace. |
| `packageName` | Made from the namespace | The Composer package, such as `vendor/name`. |
| `packageVersion` | The version in the document, else `1.0.0` | The version of the package. |
| `apiPackage`, `modelPackage` | `Api`, `Models` | The namespaces below the main one. |

Build the client with `composer install` and test it with `vendor/bin/pest`. PHP
needs the extensions `curl`, `json`, `mbstring` and `zlib`.

A call blocks until it ends. The client has its own `CancellationToken`. You can
use any HTTP client that follows the PSR-18 standard.

Golden: [src/spec/resources/generated/php](src/spec/resources/generated/php)

### Python

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name python-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `packageName` | `openapi_client` | The name in `import`. |
| `projectName` | The package name | The name that `pip` uses. |
| `packageVersion` | The version in the document, else `1.0.0` | The version of the package. |

Build and install the client with `pip install .` and test it with `pytest`.

Every operation is `async`. The default transport is urllib3 on worker threads.
After v1.10.0, the extra `httpx` and the setting `async_transport(True)` send the
calls on the event loop, which is better for many calls at once. The models use
pydantic, and the client has type hints.

Golden: [src/spec/resources/generated/python](src/spec/resources/generated/python)

### Ruby

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name ruby-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `gemName` | Made from `moduleName` | The name of the gem. |
| `moduleName` | `Opigen::Client` | The main module, such as `Petstore::Client`. |
| `gemVersion` | The version in the document, else `1.0.0` | The version of the gem. |
| `apiErrorParent` | | A class of your own that all errors of the client inherit from. |

Install the libraries with `bundle install` and test the client with
`bundle exec rake test`.

A call blocks until it ends, and many threads can share one client. The gem has
type files for Steep (RBS) and Sorbet (RBI).

Golden: [src/spec/resources/generated/ruby](src/spec/resources/generated/ruby)

### Node

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name node-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `npmName` | `openapi-typescript-client` | The name of the package. |
| `packageVersion` | The version in the document, else `1.0.0` | The version of the package. |

Build the client with `npm install && npm run build` and test it with `npm test`.

The client is written in TypeScript. Every operation returns a `Promise` and
takes an `AbortSignal`. It is made for Node.js, and for Deno, Bun, Cloudflare
Workers, Vercel Edge and browsers, where it uses only `fetch`. An `int64` is a
`bigint`, so no digit is lost.

Golden: [src/spec/resources/generated/node](src/spec/resources/generated/node)

### Dart

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name dart-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `packageName` | `openapi_client` | The name of the package and of its main file. |
| `packageVersion` | The version in the document, else `1.0.0` | The version of the package. |

Install the libraries with `dart pub get` and test the client with `dart test`.

Every operation returns a `Future`. The client is made for the Dart VM, Flutter
and the web. It picks the right transport by itself.

Golden: [src/spec/resources/generated/dart](src/spec/resources/generated/dart)

### Go

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name go-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `packageName` | `openapiclient` | The name of the module. |
| `packageVersion` | The version in the document, else `1.0.0` | The version in the `README.md` of the client. |

Code that is not formatted can have imports that are not used, and the Go
compiler refuses them. Remove them first, then build the client:

```sh
cd client
go run golang.org/x/tools/cmd/goimports@latest -w pkg
go mod tidy
go build ./...
```

Test the client with `go test ./...`.

A call takes a `context.Context` as its first argument and returns an error value
for `errors.Is` and `errors.As`. Many goroutines can share one client. The
OpenTelemetry adapter is in the package `pkg/otelhook`.

Golden: [src/spec/resources/generated/go](src/spec/resources/generated/go)

### Rust

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name rust-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `packageName` | `openapi_client` | The name of the crate. |
| `packageVersion` | The version in the document, else `1.0.0` | The version of the crate. |
| `modelsPerCrate` | A split above 3000 models | The largest number of models in one crate. |

Build the client with `cargo build` and test it with `cargo test`.

Every operation is `async` on Tokio and returns a `Result`. Its error type is an
enum that you can `match`. To cancel a call, drop its future or use a
`CancellationToken`. The crate has no `unsafe` code.

Golden: [src/spec/resources/generated/rust](src/spec/resources/generated/rust)

### Swift

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name swift-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `packageName` | `OpenApiClient` | The name of the package. |
| `packageVersion` | The version in the document, else `1.0.0` | The version of the package. |

Build the client with `swift build` and test it with `swift test`.

Every operation is `async throws`. To cancel a call, cancel its `Task`. The
client uses only Foundation. It works on macOS 13, iOS 16, tvOS 16 and watchOS 9
or newer, and on Linux.

Golden: [src/spec/resources/generated/swift](src/spec/resources/generated/swift)

### Elixir

```sh
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name elixir-plus --output client
```

| Option | Default | Description |
|---|---|---|
| `packageName` | `openapi_client` | The name of the application. |
| `moduleName` | `OpenApiClient` | The main module. |
| `packageVersion` | The version in the document, else `1.0.0` | The version of the application. |

Build the client with `mix deps.get && mix compile` and test it with `mix test`.

A call blocks its process, and many processes can share one client.

Golden: [src/spec/resources/generated/elixir](src/spec/resources/generated/elixir)

## WebAssembly and WASI

**WebAssembly** (WASM) is a compact program format that runs in browsers and
other hosts. In a browser or in Node.js, a module sends HTTP requests with the
`fetch` function of the host. **WASI** is a standard for modules outside a
browser. Its version `wasip1` has files and clocks but no network, so a client
that builds for it can send a request only when the host supplies a function for
it.

This is the state of the clients today:

| Language | In a browser or another JavaScript host | WASI (`wasip1`) |
|---|---|---|
| Dart | Works. Tested in Chromium, as JavaScript and as WebAssembly. | No. Dart has no such target. |
| Node.js | Works as JavaScript. Tested in Chromium. | No. |
| Go | Builds with Go and TinyGo. No test runs it in a browser. | Builds with Go and TinyGo. No test sends a request. |
| C# | Builds for Blazor WebAssembly. No test runs it in a browser. | Builds, but the transport is not supported there. |
| Rust | Builds for `wasm32-unknown-unknown`, but calls do not work yet, because the time functions they use do not exist there. | No. The HTTP library reqwest has no client for it. |
| Java | Planned. The client does not build yet. | No. |
| Swift | Planned for later. The client does not build, because `URLSession` is missing. | No, for the same reason. |
| Ruby | On hold. The gem `bigdecimal` does not load there. | On hold, for the same reason. |
| Kotlin | Not decided. The client builds only for the JVM. | Not decided. |
| PHP, Python, Elixir | Not planned. | Not planned. |

In a browser, a client refuses a proxy, an own CA certificate and a setting that
turns off the TLS check, because `fetch` has none of them.

The browser tests of Dart and Node.js and the Go builds are part of
`./gradlew verify`. The other builds are large and run only when you ask for
them:

| Command | Target |
|---|---|
| `./gradlew integrationTest --tests RustWasmSpec -Dwasm.rust=true` | Rust, `wasm32-unknown-unknown` |
| `./gradlew integrationTest --tests DartWasmSpec -Dwasm.dart=true` | Dart, WebAssembly |
| `./gradlew integrationTest --tests CSharpWasmSpec -Dwasm.csharp=true` | C#, browser and WASI |
| `./gradlew integrationTest --tests GoTinyGoWasmSpec -Dwasm.tinygo=true` | Go with TinyGo, browser and WASI |
| `./gradlew integrationTest --tests JavaGraalWasmSpec -Dwasm.graal=true` | Java, GraalVM native image |

The open work is in these issues:
[#189](https://github.com/mridang/kaminoid/issues/189) for all targets,
[#525](https://github.com/mridang/kaminoid/issues/525) for JavaScript hosts,
[#526](https://github.com/mridang/kaminoid/issues/526) for WASI,
[#513](https://github.com/mridang/kaminoid/issues/513) for Ruby,
[#515](https://github.com/mridang/kaminoid/issues/515) for Swift and
[#516](https://github.com/mridang/kaminoid/issues/516) for Kotlin. The newer
version of WASI, `wasip2`, is out of scope for now. The research is in
[WebAssembly and WASI support](docs/design/wasm-and-wasi-support.md).

### The Generator in the Browser

Kaminoid itself also builds as WebAssembly, as a web page and as an npm package.
Neither is published yet. This build cannot format the code, load other files or
run your own scripts. How to build and use it is in
[The generator in the browser](docs/playground.md).

## How It Works

A run has four steps:

1. Kaminoid reads the document and checks it. The normalizer changes it, if you
   asked for that.
2. The part that all twelve generators share decides the names, types, operations
   and errors.
3. The templates of the language write the files.
4. The formatter of the language formats them, if Docker is available.

The generators follow one rule: a difference between two languages is a mistake,
unless a feature of the language requires it. The goldens show the complete
result. The details are in [How it works](docs/how-it-works.md), and the reasons
are in [Decisions](docs/decisions.md).

## Reading Errors

### Errors of the Generator

Each run ends with a table. It has a row for each language, with `ok` or `FAILED`
and the first line of the error:

```text
language  result  seconds   files  error
python-plus FAILED      0.7       0  Exception in thread "main" org.openapitools.codegen.SpecValidationException: There were issues with the specification. ...
1 languages, 0 ok, 1 failed, 1.7 s
```

The full error is above the table. Look for the line with `ERROR` and
`was not generated`, and read what follows it. For a document with mistakes, a
list says what is wrong:

```text
 | Error count: 1, Warning count: 0
Errors:
	-attribute info.version is missing
```

You can ignore the lines that start with `at`. They show the place in the source
code of Kaminoid. The exit status is 0 when every language was written.

| Message | Reason and solution |
|---|---|
| `Could not find or load main class io.github.mridang.codegen.Main` | In Docker, your folder is mounted on `/local`. Mount it on `/work`. |
| `denied` for `ghcr.io/mridang/kaminoid` | That image is not published yet. Use `ghcr.io/mridang/openapi-generator-plus:1.10.0`. |
| `UnsupportedClassVersionError` with `class file version 69.0` | Your Java is older than 25. |
| `Unable to parse an OpenAPI document from ...` | The path is wrong, or the file is not an OpenAPI document. In Docker, the file must be inside the mounted folder. |
| `There were issues with the specification` | Correct the mistakes in the list, or pass `--skip-validate-spec`. |
| `Check the spelling of the generator's name` | The generator does not exist. The names end in `-plus`. |
| `Docker formatter ... exited with code 1` | The formatter container failed, for example without network access. Set `SKIP_DOCKER_FORMAT=true`. |
| `imported and not used` in a Go client | Run `goimports`. See [Go](#go). |

### Errors of a Client

Every error that a client raises for a failed call comes from one main type,
`OpenAPIException`. The names are the same in all twelve languages:

```text
OpenAPIException
├── ApiException                      the request failed
│   ├── ClientException               status 400 to 499, such as NotFoundException
│   ├── ServerException               status 500 to 599
│   └── NetworkException              no response arrived (status 0)
│       └── NetworkTimeoutException   the call took too long
├── SerializationException            a body could not be written or read
├── OAuth2ServerException             the token server answered with an error
└── OAuth2TokenException              the answer of the token server had no usable token
```

An `ApiException` holds the status, the headers and the body of the response, and
the method and the path of the request. A wrong argument, such as a bad proxy
address, raises the usual argument error of the language. A cancelled call raises
the usual cancellation error.

## Frequently Asked Questions

**Can I write a client for only some operations?** Yes. See
[Changing the Document](#changing-the-document).

**Can I change the name of a model or a field?** Change it in the document. The
name of a field is also its name in the JSON, so a new name changes the requests.

**Can I use my own type for a schema?** No. `typeMappings` and `importMappings`
are not supported.

**What happens when the server sends a new enum value?** The client raises a
`SerializationException`. Write the client again when the API adds a value.

**Does the client check my data?** Only the request body, and only when you turn
on `validateConstraints` in the configuration of the client.

**How do I clear a field with a `PATCH` request?** Set the client option
`threeStateOptional` to `true`.

**Can I add code that runs with every request?** Yes. Use the call hook for
headers, logs and metrics, or pass your own HTTP client.

**How does it compare with other generators?** The project was compared with
[ogen](docs/comparisons/ogen.md) for Go, [Orval](docs/comparisons/orval.md) for
TypeScript, [progenitor](docs/comparisons/progenitor.md) for Rust and
[swift-openapi-generator](docs/comparisons/swift-openapi-generator.md) for Swift.
Each of them serves one language. Ogen and swift-openapi-generator also write
servers.

More answers are in the [full list of questions](docs/faq.md).

## Building

You need Git and JDK 25. You do not need to install Gradle, because `./gradlew`
downloads the right version.

```sh
git clone https://github.com/mridang/kaminoid.git
cd kaminoid
./gradlew jar copyOpenapiGeneratorCli
java -cp "build/libs/*:build/cli/*" io.github.mridang.codegen.Main version
```

The last command prints `7.28.0`, the version of OpenAPI Generator. To write a
client, put `generate` and its arguments in place of `version`.

The tests come in two groups. The unit tests check the generator and write the
goldens again. The integration tests build, check and test the goldens in
containers.

| Command | What it runs | Needs Docker |
|---|---|---|
| `./gradlew spotlessCheck` | The check of the source format | No |
| `./gradlew test --tests '*GenerateArgumentsTest'` | One class of unit tests | No |
| `./gradlew test` | All unit tests | Yes, to format the goldens |
| `./gradlew integrationTest --tests 'Go*Spec'` | The integration tests of one language | Yes |
| `./gradlew verify -Pgroups=go` | All checks and tests of one language | Yes |
| `./gradlew verify` | Everything. It downloads about 12 GB of images. | Yes |

The names for `-Pgroups` are `java`, `kotlin`, `csharp`, `php`, `python`, `ruby`,
`node`, `dart`, `go`, `rust`, `swift` and `elixir`. Without Docker,
`./gradlew test` leaves the goldens unformatted. Do not commit them in that
state.

A build can stop with `Received status code 429`. Maven Central limits the number
of downloads. Wait a few minutes and run the command again. Gradle keeps what it
already has.

The native binary and the browser build need GraalVM. They are described in
[How it works](docs/how-it-works.md#the-native-command-line) and
[The generator in the browser](docs/playground.md#building-it).

## Reporting a Problem

Search the [issues](https://github.com/mridang/kaminoid/issues) first. If your
problem is new,
[open an issue](https://github.com/mridang/kaminoid/issues/new/choose) with:

- the version of Kaminoid and the command that you ran
- the error from the output
- the smallest OpenAPI document that shows the problem

Remove passwords and tokens before you post.

## Caveats

### Unsupported Features

Callbacks, webhooks, XML bodies, Link Objects, mutual TLS and SOCKS proxies are
not supported in any language.

### Java Clients from the Master Branch

A Java client that you write with the current `master` branch may not compile. For
the document of the example above, the build stops because the class
`ChallengeAuthenticator` is missing. Clients from v1.10.0 are not affected.

### Numbers

A `number` without a format is a floating-point value in PHP, Dart, Go, Rust,
Swift and Elixir, and can lose digits. Use `format: decimal` for an exact value.

### OpenID Connect

A client checks the contents of an `id_token`, but not its signature.

### Licence File

A client has no `LICENSE` file. Add your own before you publish it.

## Contributing

Contributions are welcome! If you find a bug or have suggestions for improvement,
please open an issue or submit a pull request.

Open the issue first, so that the change can be discussed. Read
[AGENTS.md](AGENTS.md), which holds the rules of the project. Change the
templates in `src/main/resources/templates` or the code in `src/main/java`, and
never the goldens by hand. Make the same change in all twelve languages, with a
test, and update the documentation.

## License

Apache License 2.0 © 2024 Mridang Agarwalla
