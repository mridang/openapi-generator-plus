This directory benchmarks the generator on real-world OpenAPI documents: each spec is generated into all twelve SDKs and every generated SDK is compiled, so a spec that breaks the generator or one language shows up without anyone redoing the setup by hand.

Run one spec with `etc/benchmarks/run.sh <name>`, or `etc/benchmarks/run.sh <name> generate` to stop after generation.
The script needs Docker and a JDK 25 (`etc/ci-local.sh` finds it the same way the specs do).
It prints a table with, per language, whether generation and compilation succeeded, how long each took, and the first error line; it exits non-zero when a generator crashed.
The generator runs with the JVM options of the Docker image (`etc/generator.jvmopts`) and from an AOT cache, as the image does. The first run records the cache over all twelve languages, which takes about 15 seconds, and keeps it in `build/benchmark.aot`; it is recorded again when a class or the JDK changes.
The spec and every generated SDK stay in a fresh temporary directory whose path it prints, with the logs and any warnings under `logs/`; nothing is committed.

To add a spec, create a directory named with one lowercase word, such as `stripe`, and put the raw URL of the document on the first line of `spec.url`.
Add a `README.md` of five lines or fewer saying what the spec is, its licence and what it stresses.
Specs are downloaded at run time and never committed, because most are licensed and all of them change.
The two shape matrices, `matrix` (OpenAPI 3.1) and `matrix32` (OpenAPI 3.2), have no spec.url: run.sh generates each one locally with ShapeMatrixGenerator, from the grammar catalogues it derives its rows from.
The two matrices also carry a nesting dimension (the `Nest` prefix, `ShapeMatrixNesting`): every allowed chain of one to three wrappers of allOf, oneOf, anyOf, a discriminated oneOf with and without a mapping, nullable, array and map, written inline and as referencing components, and a fixed block (the `Real` prefix) with one component per shape the real specs failed on (issues #427 to #460). They are separate from the covering array, so its rows and pair counts do not change. Generate and compile one language at a time (`LANGUAGES=<lang> etc/benchmarks/run.sh matrix models`): the document has about 2700 models, and a compile that Docker kills with exit 137 is a memory limit, so run it again when no other container runs.
The 3.1 and 3.2 matrices also carry a name-coincidence block (the `Coinc` prefix, `ShapeMatrixGenerator.NAME_COINCIDENCES`): one minimal pair of spec parts per kind of collision between parts of a spec, such as a schema next to a typed error class, a union alias, an operation's options class, an inline enum or inline object, a path-derived name, a body parameter named like its operation, or two operation ids that differ only in case. To check what a generator makes of them, snapshot `matrix32` and run `etc/ci-local.sh gradle test --tests GeneratedNameCheckerTest -Dmatrix.snapshot=<SNAPSHOT_DIR>/matrix32`: `GeneratedNameChecker` reads each language's output and reports a name declared twice in one namespace and a name used but never declared. The method-level kinds (an operation id in two cases, a body parameter named like its method) are not type declarations, so read the generated method names for them.
`etc/benchmarks/run.sh <name> models` generates only the models and the supporting files, with the formatter skipped, and compiles them with commands that run every check to the end, so the log in `logs/<language>.models.log` holds every compiler error rather than the first. Each language's models are checked with the compiler's error limit lifted where it has one (javac `-Xmaxerrs 100000`, `go build -gcflags=-e`, `cargo build --keep-going`, `gradle --continue`), PHP runs phpstan unfiltered and `php -l` on every file, Ruby runs steep and `ruby -c` on every file, and Python runs mypy and compileall. The mode makes one attempt per language, and it runs one language per invocation (`LANGUAGES=<language>`), so several invocations can run side by side under the shared build lock.
A generator failure on a spec is recorded in that directory's `FINDINGS.md` (language, symptom, first error lines), not fixed in the generator from the benchmark.

Planned next specs, each to be added as its own directory when it is run:

| Name | Raw URL |
|---|---|
| stripe | https://raw.githubusercontent.com/stripe/openapi/master/openapi/spec3.json |
| twilio | https://raw.githubusercontent.com/twilio/twilio-oai/main/spec/json/twilio_api_v2010.json |
| openai | https://raw.githubusercontent.com/openai/openai-openapi/master/openapi.yaml |
| discord | https://raw.githubusercontent.com/discord/discord-api-spec/main/specs/openapi.json |
| github | https://raw.githubusercontent.com/github/rest-api-description/main/descriptions/api.github.com/api.github.com.json |
| cloudflare | https://raw.githubusercontent.com/cloudflare/api-schemas/main/openapi.json |
| vercel | https://openapi.vercel.sh/ |

## Snapshots for refactors

`SNAPSHOT_DIR=<root> etc/benchmarks/run.sh <name> snapshot` runs only the generator for every language in `etc/benchmarks/languages` (or `LANGUAGES`), with the formatter container skipped (`-Dbenchmark.skipFormatter=true`), and writes `<root>/<name>/<lang>/`. It needs no Docker and no compile. `<name>` is any entry here or `petstore`, the repository fixture. Pass `LANGUAGES` to snapshot one language.

A snapshot is never written over an earlier one. If `<root>/<name>/<lang>` or its crash marker already exists, the run stops before generating anything, so a baseline cannot be overwritten or compared with itself. Use a new `SNAPSHOT_DIR` for each run.

The snapshot proves that the raw generator output is byte-identical. It does not compare formatter-written files (lockfiles, `go mod tidy` output, `cargo` or `gradle` output), because the formatter is skipped; a periodic full run without `snapshot` covers those.

Each spec is downloaded once into `SPEC_CACHE_DIR` (default `${TMPDIR:-/tmp}/openapi-spec-cache`), keyed by a hash of its URL, and read from there on later runs; the snapshot works offline once the cache is filled. Gradle still runs without `--offline` on every invocation, so a cold dependency cache or a missing artifact still needs the network. Each spec directory also records `SPEC.sha256`, the hash of the spec the snapshot came from. A directory that holds snapshots of another spec is refused. A spec that was refetched with the same content gives the same hash and compares; a refetched spec with changed content is reported as a difference, because the spec itself differs, which is the correct result.

A generator crash leaves no language directory; it writes `<lang>.crashed` beside it with the first error line. Languages are never silently skipped: a language that neither tree generated is reported.

`etc/benchmarks/snapshot-diff.sh <baseline-root> <new-root> [lang...]` compares two snapshot roots. The languages are the arguments; without them it uses `LANGUAGES` and then the file, so after a `LANGUAGES` snapshot pass the languages explicitly. For each spec and language it prints identical, the number of entries that differ (with the first hunks), empty tree, crashed in both with the same error, or not generated. An empty tree (no regular file on one side) is a difference, so a generator that writes nothing cannot pass. The two roots must be different directories: the same directory, a symbolic link to it, or one nested in the other is refused with exit 2. The diff also compares the executable bits and symbolic link targets, which the content diff does not see. It exits 1 on any difference and 2 for a usage error, a missing directory, a refused pair, or when nothing was compared.

Required first step for a baseline: the oracle is only trustworthy if the same tree produces the same bytes twice. Generate the baseline root, then generate it again into a second root, and diff the two with `snapshot-diff.sh`. The diff must be empty before the baseline is used. The two roots must differ, or the diff refuses.

`etc/benchmarks/snapshot-diff.test.sh` tests the diff script on fixture trees. It runs in `etc/ci-local.sh check`, so a regression in the oracle fails the same gate as the rest. Run it by hand after changing `snapshot-diff.sh`.

Generated output is deterministic and path-free only if the self-check says so: grep the baseline for the spec cache path and the snapshot root before trusting a diff, because a path that is written into the output would differ between two roots.

The petstore fixture is read from the repository, so its snapshot needs no download. Every other spec needs its cache file or the network on the first run.

run.sh starts the generator with `etc/benchmarks/logback-quiet.xml`, which logs warnings and errors only. Without a logging configuration logback logs at DEBUG, and for the Cloudflare document swagger-parser then writes the whole raw spec and every file name to the log: 10 million lines and 886 MB, about 6 s of a 26 s Go run. Pass `-Dlogback.configurationFile=<file>` to use another configuration.
