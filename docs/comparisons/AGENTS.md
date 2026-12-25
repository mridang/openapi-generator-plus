# Comparisons: how they are made

Read this before comparing an SDK with another generator for the same language. It says what to run,
where the evidence goes and how the result is published, so the next comparison starts from the last
one instead of from scratch.

## What a comparison produces

Every comparison leaves three things behind:

1. A public page, `docs/comparisons/<tool>.md`, that ends in one verdict per feature. Use the verdict
   words in `README.md` (`adopt`, `adopt-in-subset`, `recipe-only`, `defer`, `decline`,
   `already-covered`) and no others.
2. A row in the feature table below for each feature the page covers, so the same feature has the same
   name in every comparison and can be read across languages.
3. A method record, appended to the "Method log" section of this file: the tool and its version or
   commit, the commands that were run, which spec was used, what was run and what was only read, and
   where the raw output is kept. Mark anything that was not run or not checked as "not verified".

A source-level review (`<tool>-source-review.md`) is optional and covers what reading the tool's code
showed that its docs do not say.

## How to run one

* Run the other tool in Docker, never on the host, and pin its version or commit.
* Generate from `src/spec/resources/specs/petstore/openapi.yaml` and, as a second input, the official
  Swagger Petstore 3.0 document (`https://petstore3.swagger.io/api/v3/openapi.json`). If the tool
  rejects our spec (for example 3.1 only), say so and use a faithful 3.0 copy.
* Compile its output. Where it is cheap, call a small local server to observe runtime behaviour
  (errors, retries, timeouts, headers) instead of trusting the docs.
* Every claim about this project cites a generated file or a decision (`docs/decisions.md`). Every
  claim about the other tool cites its docs, its source file and line, or the run.
* Benchmarks use the harness in `benchmarks/` and record the machine, the versions and the numbers
  here; a number without its setup is not kept.
* Keep raw output outside the repository; record its location and the summary here.
* The other tool's features are proposals, not tasks: open items go to an issue and wait for an owner
  verdict.

## The feature table

Each language page links its comparison, and each comparison page includes this table, with one row per
feature and the same names everywhere. Add a row here before using it on a page. Columns: the feature,
what this project does (link the decision), what the other tool does, and the verdict.

| Feature | This project | Other tool | Verdict |
|---|---|---|---|
| OpenAPI versions read | | | |
| Typed responses per status | | | |
| Typed errors | | | |
| Authentication schemes | | | |
| Retries and backoff | | | |
| Timeouts and cancellation | | | |
| Pagination | | | |
| Streaming (SSE, JSON Lines, binary) | | | |
| Unions (oneOf, anyOf, discriminator) | | | |
| Unknown enum values | | | |
| Dates, decimals, durations | | | |
| Multipart and file upload | | | |
| Content-type handling (media ranges) | | | |
| Pluggable transport and middleware | | | |
| Mocking and test doubles | | | |
| Generated docs and examples | | | |
| Runtime dependencies | | | |
| Portability targets (wasm, AOT, browser) | | | |
| Model names for dotted, long and symbol keys | | | |

## Method log

* Orval (Node): see `orval.md`; run with msw 2.15.0 as recorded on that page.
* ogen v1.25.0 (Go): `ogen.md` (ran on our fixture) and `ogen-source-review.md` (source read).
* progenitor 0.16.1 (Rust): `progenitor.md` and `progenitor-source-review.md`; cargo-progenitor in a
  Rust container, on a 3.0 copy of our fixture and on the official Petstore 3.0.4.
* swift-openapi-generator, commit a800057 (Swift): `swift-openapi-generator.md`; docs and source read
  from a shallow clone. The generator was not run (the dependency fetch stalled in the swift:6.2.4
  container), so every row about its generated output is not verified.
* Model names (#282): OpenAPI Generator 7.14.0, Kiota, oapi-codegen, openapi-typescript and
  openapi-python-client read at source level from their raw files at the versions on `model-names.md`
  (read, not run); Fern, Speakeasy and Stainless from their public docs only. Not verified: Kiota for
  hyphens, `$` and accents, OpenAPI Generator for `$` and accents, any length limit in any tool, and
  Stainless's rules. Our own side was run: every ASCII punctuation key, accented and non-Latin keys and
  over-long keys through `toModelName` of all twelve generators.
