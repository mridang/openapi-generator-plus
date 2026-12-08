The shape matrix in OpenAPI 3.2: the same rows as `matrix`, plus the 3.2 slots (querystring, streamed itemSchema, the query method and an additional operation).
It also carries the 3.2 constructs the parser extension reads: $self, tag kind and parent, server name, components.mediaTypes, components.pathItems and components.parameters references, and example dataValue and serializedValue.
Run it with `etc/benchmarks/run.sh matrix32` (no spec.url: the spec is generated locally, not downloaded); it is not a CI job.
The 3.1 document of the same rows is `matrix`.
