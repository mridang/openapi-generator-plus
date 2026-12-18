The TIDAL API, a JSON:API description of TIDAL's music catalogue and user functionality, with 354 paths and 1766 schemas.
It is published by TIDAL at developer.tidal.com; `run.sh` downloads it at run time from `spec.url` and it is never committed to this repository.
It stresses very large schema counts, JSON:API relationship documents and the `application/vnd.api+json` media type, and OAuth2 authorization code with PKCE next to client credentials.
