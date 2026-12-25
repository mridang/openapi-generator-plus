# kaminoid

kaminoid is a command-line tool that reads the description of a web API and writes a client library for it. It writes the library in any of twelve languages, and the twelve libraries work the same way.

Formerly openapi-generator-plus. The published container image still has the old name, see [Install](#install).

Some words used on this page:

* An **OpenAPI document** (also called a specification) is a JSON or YAML file that lists the operations of a web API, with their inputs and outputs. kaminoid reads versions 3.0, 3.1 and 3.2.
* A **client**, or SDK, is the library that kaminoid writes. Your program calls its methods, and it sends the HTTP requests for you.
* A **generator** is the part of kaminoid that writes one language. The generator for Python is called `python-plus`.

## Who it is for

kaminoid is for you if you have an OpenAPI document and want to call that API from your own code, or publish client libraries for your own API. It helps most when you need more than one language, because the clients share the same methods, options, errors and retry behaviour. It writes clients only, not servers.

You do not need to know [OpenAPI Generator](https://openapi-generator.tech), the project kaminoid is built on.

## Quick start

This example makes a Python client for the public Swagger Petstore API and calls it. You need Docker, Python 3.10 or later and `curl`, on Linux or macOS.

```shell
mkdir kaminoid-demo && cd kaminoid-demo
curl -fsSL -o petstore.json https://raw.githubusercontent.com/mridang/kaminoid/v1.10.0/src/test/resources/petstore3.openapi.json
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name python-plus --output client
python3 -m venv .venv
.venv/bin/pip install ./client
```

The `docker run` command ends with a table that says `python-plus ok`. The client is now in the `client` folder. Save this as `main.py`:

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

Run it with `.venv/bin/python main.py`. It prints the number of pets in each state, and then the error for a pet that does not exist, `404 Pet not found`. The numbers change, because everyone shares that server.

To use your own API, replace `petstore.json` with your document, and the address and the token in `main.py` with yours. The `README.md` and `SKILLS.md` files in the `client` folder explain the rest of the client.

## Install

The latest release is [v1.10.0](https://github.com/mridang/kaminoid/releases/tag/v1.10.0). It was made before the project was renamed. This is what you can use today:

| Way to run it | Where it is | Status |
|---|---|---|
| Container image | `ghcr.io/mridang/openapi-generator-plus:1.10.0` | Published, for `linux/amd64` only. There is no `latest` tag. |
| Jar | `codegen-plus-1.10.0.jar` on the [release page](https://github.com/mridang/kaminoid/releases/tag/v1.10.0), or [`io.github.mridang:codegen-plus`](https://central.sonatype.com/artifact/io.github.mridang/codegen-plus) on Maven Central | Published |
| Container image under the new name | `ghcr.io/mridang/kaminoid` | Not published yet |
| Native binary, which needs no Java and no Docker | The release page | Not published yet. How it is built is in [How it works](docs/how-it-works.md#the-native-command-line). |
| Web page and npm package `@mridang/kaminoid-wasm` | See [the playground page](docs/playground.md) | Not published yet |

This page and the pages in `docs/` describe the `master` branch, which is newer than v1.10.0. If an option does not work in v1.10.0, read [the documentation of that version](https://github.com/mridang/kaminoid/tree/v1.10.0/docs) or [build from source](#build-from-source).

### Run it with Docker

Mount your folder on a path that is not `/local`. The quick start uses `/work`. The image keeps its own jar in `/local`, and a mount there hides it.

### Run it with Java

You need Java 25 or later and two jars: kaminoid, and the command line of OpenAPI Generator 7.28.0. Put kaminoid first in the class path.

```shell
curl -fsSLO https://github.com/mridang/kaminoid/releases/download/v1.10.0/codegen-plus-1.10.0.jar
curl -fsSLO https://repo1.maven.org/maven2/org/openapitools/openapi-generator-cli/7.28.0/openapi-generator-cli-7.28.0.jar
export SKIP_DOCKER_FORMAT=true
java -cp codegen-plus-1.10.0.jar:openapi-generator-cli-7.28.0.jar io.github.mridang.codegen.Main generate \
  --input-spec petstore.json --generator-name python-plus --output client
```

After it writes the files, kaminoid can also format them. For that it starts a container with the formatter of the language, which needs Docker and network access. `SKIP_DOCKER_FORMAT=true` turns this off. The container image has no Docker inside, so its output is not formatted. The `Makefile` in each client has a `format` target that runs the formatter of the language, if you have it installed.

## Languages

Use the quick start command and change `--generator-name`. Then run the build command in the output folder. The minimum versions, type tables and limits are on the page of each language.

| Language | Generate | Build the client | Test command |
|---|---|---|---|
| [Java](docs/languages/java.md) | `--generator-name java-plus` | `mvn compile` (use JDK 25) | `mvn test` |
| [Kotlin](docs/languages/kotlin.md) | `--generator-name kotlin-plus` | `gradle assemble` | `gradle test` |
| [C#](docs/languages/csharp.md) | `--generator-name csharp-plus` | `dotnet build src/OpenApi` | `dotnet test` |
| [PHP](docs/languages/php.md) | `--generator-name php-plus` | `composer install` | `vendor/bin/pest` |
| [Python](docs/languages/python.md) | `--generator-name python-plus` | `pip install .` | `pytest` |
| [Ruby](docs/languages/ruby.md) | `--generator-name ruby-plus` | `bundle install` | `bundle exec rake test` |
| [Node.js / TypeScript](docs/languages/node.md) | `--generator-name node-plus` | `npm install && npm run build` | `npm test` |
| [Dart](docs/languages/dart.md) | `--generator-name dart-plus` | `dart pub get` | `dart test` |
| [Go](docs/languages/go.md) | `--generator-name go-plus` | `go mod tidy && go build ./...` | `go test ./...` |
| [Rust](docs/languages/rust.md) | `--generator-name rust-plus` | `cargo build` | `cargo test` |
| [Swift](docs/languages/swift.md) | `--generator-name swift-plus` | `swift build` | `swift test` |
| [Elixir](docs/languages/elixir.md) | `--generator-name elixir-plus` | `mix deps.get && mix compile` | `mix test` |

In C#, `OpenApi` is the default package name. If you set `packageName`, use that name in the path.

**A generated client has no tests in it by default**, so the test command has nothing to run until you write some. The option `generateUnitTests=true` adds tests of the shared parts of the client. They need the packages listed in `.openapi-generator/DEV-DEPENDENCIES`, and in v1.10.0 some of them fail for a document other than the example in this repository.

For each language, [src/spec/resources/generated](src/spec/resources/generated) has a client made from that example, with its complete tests. Those tests need servers and certificates that this project prepares, so run them as described in [Run the tests](#run-the-tests).

To make several clients in one run, separate the names with commas. Each client then goes to a folder of its own, such as `clients/go-plus`:

```shell
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  ghcr.io/mridang/openapi-generator-plus:1.10.0 generate \
  --input-spec petstore.json --generator-name go-plus,java-plus --output clients
```

## Options

These are the arguments of `generate` that you need most:

| Argument | What it does |
|---|---|
| `--input-spec`, `-i` | The OpenAPI document, as a path or a URL. Required. |
| `--generator-name`, `-g` | The generator to use, or several separated by commas. Required. |
| `--output`, `-o` | The folder to write to. |
| `--config`, `-c` | A YAML file with client options, one `name: value` on each line. |
| `--additional-properties` | Client options on the command line, as `name=value` pairs separated by commas. |
| `--openapi-normalizer` | Rules that change the document before the client is written. For example, `FILTER_METHODS=get` keeps only the GET operations. See [the list of rules](docs/how-it-works.md#normalising-the-specification). |
| `--skip-validate-spec` | Continue when the document has errors. The client may then be wrong or incomplete. |
| `--allowed-ref-origins` | The other servers that the document may load parts from. Use it for a document you do not trust. It is not in v1.10.0. See [Limiting external references](docs/how-it-works.md#limiting-external-references). |

Client options change the code that is written. These work for every language:

| Client option | Default | What it does |
|---|---|---|
| `clientClassName` | `Client` | The name of the class that your program creates. |
| `errorPrefix` | `OpenAPI` | The start of the name of the main error type. The default gives `OpenAPIException`. |
| `generateExamples` | `false` | Also write a small example program to `examples`. |
| `pagination` | `auto` | `auto` adds a method that reads all the pages of a list, where the API has pages. `off` adds none. |

The name of the package has a different option in each language, such as `packageName` in Python and `artifactId` in Java. The page of each language lists all its options. A `config.yaml` for a Python client looks like this:

```yaml
packageName: petstore_client
projectName: petstore-client
clientClassName: Petstore
```

## When something fails

### The generator stops

Each run ends with a table. It has one row for each language, with `ok` or `FAILED` and the first line of the error:

```text
language  result  seconds   files  error
python-plus FAILED      0.3       0  Exception in thread "main" org.openapitools.codegen.SpecValidationException: There were issues with the specification. ...
1 languages, 0 ok, 1 failed, 0.6 s
```

The full error is above the table. Look for the line with `ERROR` and `was not generated`, and read what follows it. For a document with mistakes, a list says what is wrong and where:

```text
 | Error count: 1, Warning count: 0
Errors:
	-attribute info.version is missing
```

You can ignore the lines that start with `at`. They show the place in the source code of kaminoid, and are useful only in a bug report. The exit status is 0 when every language was written, and not 0 when something failed.

### A call in your program fails

Every error of a client comes from one main type, `OpenAPIException`. The one you meet most is `ApiException`, for a failed request. It holds the HTTP status, the headers and the body of the response. A status of 0 means that no response arrived. The [complete list](docs/how-it-works.md#errors) has a more exact type for the common statuses, such as `NotFoundException` for 404.

## Troubleshooting

**`Could not find or load main class io.github.mridang.codegen.Main`** in Docker. Your folder is mounted on `/local`, which hides the jar of the image. Mount it on `/work`, as in the quick start.

**`denied` when you pull `ghcr.io/mridang/kaminoid`.** That image is not published yet. Use `ghcr.io/mridang/openapi-generator-plus:1.10.0`.

**`UnsupportedClassVersionError` with `class file version 69.0`.** Your Java is older than 25. Check it with `java -version`.

**`Unable to parse an OpenAPI document from ...`.** Check the path first. In Docker, the file must be inside the folder you mounted.

**`There were issues with the specification`.** The document has mistakes. Correct those in the list, or pass `--skip-validate-spec` to continue anyway.

**`Docker formatter ... exited with code 1`.** The formatter container failed, for example because it could not download a tool through a proxy. Set `SKIP_DOCKER_FORMAT=true` and run again.

**A Java client stops with `Compilation failure` and no reason.** The build of the client passes an option to the compiler that Java 21 does not know. Build it with JDK 25. The finished client is compiled for Java 21.

**A Kotlin client fails in the `detekt` task.** `gradle build` also checks the style, and code from the container image is not formatted. Use `gradle assemble`.

**A Go client says `missing go.sum entry`.** Run `go mod tidy` first.

**`Received status code 429` in a Gradle build.** Maven Central limits the number of downloads. Wait a few minutes and run the command again. Gradle keeps what it already downloaded.

**The first Gradle run is slow.** It downloads Gradle and all the libraries. Later runs reuse them.

## Get help or report a problem

Read the [frequently asked questions](docs/faq.md) first, then search the [issues](https://github.com/mridang/kaminoid/issues). If your problem is new, [open an issue](https://github.com/mridang/kaminoid/issues/new/choose). For a bug, include the command you ran, the version, the error from the output, and the smallest OpenAPI document that shows the problem. Remove passwords and tokens before you post.

## Build from source

You need Git and JDK 25. You do not need to install Gradle, because `./gradlew` downloads the right version.

```shell
git clone https://github.com/mridang/kaminoid.git
cd kaminoid
./gradlew jar copyOpenapiGeneratorCli
java -cp "build/libs/*:build/cli/*" io.github.mridang.codegen.Main version
```

The Gradle command writes `build/libs/codegen-plus-<version>.jar` and the second jar it needs, `build/cli/openapi-generator-cli.jar`. To generate a client, put `generate` and its arguments in place of `version`.

### Run the tests

| Command | What it runs | Needs Docker |
|---|---|---|
| `./gradlew spotlessCheck` | The check of the source format | No |
| `./gradlew test --tests '*GenerateArgumentsTest'` | One test class | No |
| `./gradlew test` | All the unit tests. They also write the example clients again. | Yes, to format the example clients |
| `./gradlew integrationTest --tests 'Go*Spec'` | Builds, checks and tests the example client of one language | Yes |
| `./gradlew verify -Pgroups=go` | The checks and the tests of one language. The names are `java`, `kotlin`, `csharp`, `php`, `python`, `ruby`, `node`, `dart`, `go`, `rust`, `swift` and `elixir`. | Yes |
| `./gradlew verify` | Everything, as the project does for each pull request. It downloads about 12 GB of images and can take more than an hour. | Yes |

Without Docker, `./gradlew test` leaves the example clients unformatted. Do not commit them in that state.

## Contribute

1. Open an issue first, so that the change can be discussed.
2. Read [AGENTS.md](AGENTS.md). It holds the rules of the project.
3. Change the templates in `src/main/resources/templates` or the Java code in `src/main/java`. Do not edit the files in `src/spec/resources/generated` by hand, because the tests write them.
4. Make the same change in all twelve languages, with a test, and update the documentation.
5. Open a pull request that names the issue.

## More documentation

* [How it works](docs/how-it-works.md): the steps of a run, the rules that change a document, and what all clients have in common.
* [Types](docs/types.md): the type that each language uses for each OpenAPI type.
* [Frequently asked questions](docs/faq.md)
* [Decisions](docs/decisions.md): why the clients behave as they do, and what is not supported.
* [Comparisons](docs/comparisons/README.md) with other generators.
* [The generator in the browser](docs/playground.md)

## License

Apache License 2.0, copyright 2024 Mridang Agarwalla. See [LICENSE](LICENSE).
