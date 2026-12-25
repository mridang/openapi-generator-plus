# Shape matrix (OpenAPI 3.1) findings

Generator commit 8c307c651e. Compiled unpatched, with compiler error limits lifted. The SDKs
were not run against a server.

| Language | Result |
|---|---|
| java | compiles (`mvn compile` with Error Prone passes) |
| python | passes `mypy`; `compileall` prints invalid escape sequence warnings for docstrings |
| ruby, node, php, dart, go, rust, swift, elixir | compile |
| kotlin | generation fails in the formatter; compiles when the formatter is skipped |
| csharp | compiles |

## Kotlin: the formatter rejects the generated function names

`ktlint` fails on `DefaultApiInterface.kt` with 10 violations of `standard:function-naming`,
which it cannot correct, so generation exits with an error.
`DefaultApiInterface.kt:4607:17: Function name should start with a lowercase letter`.
With the formatter skipped, `gradle assemble compileTestKotlinJvm` passes (heap raised to 8 GB
for this run; 2 GB was not tried).
