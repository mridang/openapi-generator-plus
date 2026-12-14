"Passes" means that the SDK generates and compiles. No SDK here was tested against a server.

Measured on 2026-12-15 at e9c35ee1ea, except where noted.

| Spec | Operations | Schemas | Result |
|---|---|---|---|
| matrix32 | | | passes in all 12 |
| travel | | | passes in all 12 |
| svix | | | passes in all 12 |
| twilio | | | passes in all 12 |
| discord | | | passes in all 12 |
| openai | 425 | 2584 | Java does not compile, Kotlin hung, 9 not run (7a5768cbdd) |
| stripe | 612 | 1538 | no result |
| matrix | 653 | 1446 | no result |
| github | 1301 | 1023 | no result |
| cloudflare | 4021 | 7314 | no result |
| lob | | | cannot generate, the spec is invalid |
