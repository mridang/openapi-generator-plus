"Passes" means that the SDK generates and compiles. No SDK here was tested against a server.

Measured on 2026-12-15 at e9c35ee1ea, except where noted.

| Spec | Operations | Schemas | Result |
|---|---|---|---|
| matrix32 | | | passes in all 12 |
| travel | | | passes in all 12 |
| svix | | | passes in all 12 |
| twilio | | | passes in all 12 |
| discord | | | passes in all 12 |
| openai | 425 | 2584 | dart, php, elixir pass; 8 others compile only with hand patches; C# does not finish generating (8c307c651e) |
| stripe | 612 | 1538 | no result |
| matrix | 653 | 1446 | no result |
| github | 1301 | 1023 | no result |
| pagerduty | 475 | 303 | passes in all 12, with no spec patch (6c33dcef75) |
| cloudflare | 4021 | 7314 | passes in all 12. Rust is split into a workspace of five crates (D300) and builds in 6 minutes. Compile times: rust 354 s, elixir 189 s, dart 126 s, php 541 s, swift 660 s, kotlin 1676 s with the generated 13 GB heap. Measured on 2026-12-20 at 11f73875b7 |
| lob | | | cannot generate, the spec is invalid |
