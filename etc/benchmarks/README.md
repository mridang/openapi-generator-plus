This directory benchmarks the generator on real-world OpenAPI documents: each spec is generated into all twelve SDKs and every generated SDK is compiled, so a spec that breaks the generator or one language shows up without anyone redoing the setup by hand.

Run one spec with `etc/benchmarks/run.sh <name>`, or `etc/benchmarks/run.sh <name> generate` to stop after generation.
The script needs Docker and a JDK 25 (`etc/ci-local.sh` finds it the same way the specs do).
It prints a table with, per language, whether generation and compilation succeeded, how long each took, and the first error line; it exits non-zero when a generator crashed.
The spec and every generated SDK stay in a fresh temporary directory whose path it prints, with the logs and any warnings under `logs/`; nothing is committed.

To add a spec, create a directory named with one lowercase word, such as `stripe`, and put the raw URL of the document on the first line of `spec.url`.
Add a `README.md` of five lines or fewer saying what the spec is, its licence and what it stresses.
Specs are downloaded at run time and never committed, because most are licensed and all of them change.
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

## Snapshots for refactors

`SNAPSHOT_DIR=<dir> etc/benchmarks/run.sh <name> snapshot` runs only the generator for every language in `etc/benchmarks/languages` (or `LANGUAGES`), with the formatter container skipped (`-Dbenchmark.skipFormatter=true`), and writes `<dir>/<name>/<lang>/`. It needs no Docker and no compile. `<name>` is any entry here or `petstore`, the repository fixture.

The snapshot proves that the raw generator output is byte-identical. It does not compare formatter-written files (lockfiles, `go mod tidy` output, `cargo` or `gradle` output), because the formatter is skipped; a periodic full run without `snapshot` covers those.

Each spec is downloaded once into `SPEC_CACHE_DIR` (default `${TMPDIR:-/tmp}/openapi-spec-cache`), keyed by a hash of its URL, and read from there on later runs. Each spec directory also records `SPEC.sha256`, the hash of the spec the snapshot came from. A directory that holds snapshots of another spec is refused, and `snapshot-diff.sh` reports a spec whose hash differs, so a purged or refetched cache cannot produce a false difference.

A generator crash leaves no language directory; it writes `<lang>.crashed` beside it with the first error line. Languages are never silently skipped: a language that neither tree generated is reported.

`etc/benchmarks/snapshot-diff.sh <baseline-dir> <new-dir> [lang...]` compares two snapshot trees. It prints, per spec and language, identical, the number of entries that differ (with the first hunks), crashed in both with the same error, or not generated. It also compares the executable bits and symbolic link targets, which the content diff does not see. It exits 1 on any difference and 2 when nothing was compared.

Required first step for a baseline: the oracle is only trustworthy if the same tree produces the same bytes twice. Generate the baseline, then generate it again into a second directory, and diff the two. The diff must be empty before the baseline is used.

`etc/benchmarks/snapshot-diff.test.sh` tests the diff script on fixture trees. Run it after changing `snapshot-diff.sh`.

A snapshot needs the network for the first spec download and for the Maven step that builds the generator's classpath, which is not offline: a cold `target/` or a cold local Maven repository fetches dependencies and adds that time to the first language. The step also runs `etc/ci-local.sh`, so it must run inside a git repository.
