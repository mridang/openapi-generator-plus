The shape matrix: one generated OpenAPI 3.0 document, built by ShapeMatrixGenerator, with every container shape (array and map, nested to depth three) over every leaf shape.
It also carries every reserved word of the twelve languages as a property name, the built-in and SDK-own type names as schema names, case-variant enum values, and doc text full of escape-breaking characters.
Run it with `etc/benchmarks/run.sh matrix` (no spec.url: the spec is generated locally, not downloaded); it is not a CI job.
