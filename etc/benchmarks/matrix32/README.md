The shape matrix in OpenAPI 3.2: the same rows as `matrix`, plus the 3.2 slots (querystring, streamed itemSchema, the query method and an additional operation).
It also carries the 3.2 constructs the parser extension reads: $self, tag kind and parent, server name, components.mediaTypes, example dataValue and serializedValue, a response summary, and an OAuth scheme with oauth2MetadataUrl and a device authorization flow.
Run it with `etc/benchmarks/run.sh matrix32` (no spec.url: the spec is generated locally, not downloaded); it is not a CI job.
