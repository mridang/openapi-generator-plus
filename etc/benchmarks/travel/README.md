The Train Travel API from Bump.sh, a sample OpenAPI 3.2 document for finding and booking train trips, and the smallest real-world spec in this benchmark.
It is licensed CC-BY-NC-SA and is only an example: `run.sh` downloads it at run time from `spec.url` into a temporary directory, and it is never committed to this repository.
It stresses the 3.2 features the generator has to handle: `itemSchema` for streamed bodies, `additionalOperations`, `oauth2MetadataUrl` and `deviceAuthorization` in the OAuth flows, `tags` with `kind` and `parent`, server-sent events, and webhooks.
