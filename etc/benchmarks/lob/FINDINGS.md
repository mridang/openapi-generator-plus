# Lob: the bundled document is not valid OpenAPI 3.0.3

Every language fails at the same place, before any generator runs: the spec parser throws `class com.fasterxml.jackson.databind.node.TextNode cannot be cast to class com.fasterxml.jackson.databind.node.ObjectNode`, and `BenchmarkRunner` now reports that as `cannot parse <spec>: ...` with exit 2 (no more NullPointerException).

The cause is in the document, not the generator. Two constructs are not OpenAPI 3.0.3:

- `content` is a map from media type to Media Type Object, but 52 responses (42 in `paths`, 10 in `components/responses`) set `content: { $ref: "#/components/mediaTypes/<name>" }`, a Reference Object where a map is required. A Reference Object is not allowed in `content`.
- `components/mediaTypes` (26 entries) is not a component key of OpenAPI 3.0.3, so the parser rejects the section that holds it.

Checked: with the paths and components only, each of `info`, `servers`, `security`, `tags`, `x-webhooks`, `x-tagGroups`, `securitySchemes`, `schemas`, `parameters` and `headers` parses on its own. `components/responses` alone is the failing section.

Checked: once each `content: { $ref }` is replaced by the media type it names, the document parses and the Java generator writes the SDK. This was a local experiment only; nothing was committed and the benchmark still runs the document as published.

The spec is recorded as invalid rather than fixed here. A benchmark run does not change the generator or the spec (see README.md). To benchmark Lob the owner must choose one of: inline the media types in `content` (as in the experiment), or ask Lob to publish a valid document. Until then the Lob row is 0 of 12 for a reason outside this repository.
