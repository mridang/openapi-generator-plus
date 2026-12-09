This directory benchmarks the generator on real-world OpenAPI documents: each spec is generated into all twelve SDKs and every generated SDK is compiled, so a spec that breaks the generator or one language shows up without anyone redoing the setup by hand.

Run one spec with `etc/benchmarks/run.sh <name>`, or `etc/benchmarks/run.sh <name> generate` to stop after generation.
The script needs Docker and a JDK 25 (`etc/ci-local.sh` finds it the same way the specs do).
It prints a table with, per language, whether generation and compilation succeeded, how long each took, and the first error line; it exits non-zero when a generator crashed.
The spec and every generated SDK stay in a fresh temporary directory whose path it prints, with the logs and any warnings under `logs/`; nothing is committed.

To add a spec, create a directory named with one lowercase word, such as `stripe`, and put the raw URL of the document on the first line of `spec.url`.
Add a `README.md` of five lines or fewer saying what the spec is, its licence and what it stresses.
Specs are downloaded at run time and never committed, because most are licensed and all of them change.
The two shape matrices, `matrix` (OpenAPI 3.1) and `matrix32` (OpenAPI 3.2), have no spec.url: run.sh generates each one locally with ShapeMatrixGenerator, from the grammar catalogues it derives its rows from.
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
