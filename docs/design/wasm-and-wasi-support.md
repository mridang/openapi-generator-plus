# WebAssembly and WASI support by language

Research state on 2026-12-21. Trackers: #189 (umbrella), #525 (JS host), #526 (WASI preview 1). WASI preview 2 is out of scope for now.

## Terms

A wasm module is pure compute. It has no network by itself. The host that runs it provides the network.

- JS host: a runtime with JavaScript (browser, Node, Deno, Bun). HTTP goes through the host `fetch`, which is asynchronous.
- WASI p1: preview 1. It has files and clocks. It has no sockets and no HTTP in the standard. A host can still hand the module its own HTTP function. WasmEdge, Extism and Spin do this. Each host names the function its own way.
- WASI p2: preview 2. It has `wasi:http` and `wasi:sockets`. Few toolchains support it.

"Compiles and runs" means the SDK code works. It does not mean the SDK can reach a server. HTTP needs a host function or a p2 host.

## Rule for the support table

A cell says "yes with host HTTP" for an SDK that builds for the target and takes a caller-supplied transport. A cell says "no" for an SDK that fails to build there, or has no transport option.

## State by language (sources and builds, 2026-12-21)

| Language | JS host | WASI p1 | WASI p2 |
|---|---|---|---|
| Go | Yes. Browser `fetch` works. Node falls back to a transport with no network. | Compiles and runs. `net` is a fake there. Needs an injected RoundTripper. | No `wasip2` port. Issue golang/go#65333 is open. |
| TinyGo 0.42 | Compiles and runs. `net/http` fails ("Netdev not set"). Needs a `fetch` RoundTripper. | Compiles and runs under Node WASI. HTTP fails the same way. | `-target wasip2` needs `wasm-tools` installed. HTTP is untested. |
| Rust | Yes (merged in #518). reqwest wasm client. No TLS, cookies or `timeout()`. | Target is tier 2. Our crate is untested there. reqwest has no wasip1 client. WasmEdge forks of tokio and reqwest exist (unverified). | Target is tier 2 since Rust 1.82. HTTP via the `wasi` crate is experimental. reqwest PR 2453 is a draft. |
| C# | Yes (merged in #524). Browser handler throws on proxy, certificates, cookies, decompression. | No .NET WASI workload through .NET 11 (dotnet/runtime#65895). The `wasi-wasm` claim in #524 is unexplained. | Community package `componentize-dotnet` on .NET 10 only. HTTP unknown. |
| Swift | Official Swift SDK for Wasm plus JavaScriptKit `fetch`. Our SDK needs about ten changes (see below). | Official SDK compiles. No sockets. Dispatch is not supported. | No Swift target. |
| Ruby | Yes (ruby.wasm, `fetch` via `JS.global`). | Builds. No networking. `bigdecimal` blocks the SDK (see below). | Partial. A p1 module wrapped as a component. |
| Python | Emscripten is tier 3. No `fetch` bridge found. | Tier 2 since 3.13. No HTTP. The PEP texts disagree on p1 and p3 labels. | `componentize-py` 0.26.0 builds components. It has `wasi:http` examples. Untested by us. |
| Java | Graal Web Image (experimental, needs 25.1+). `java.net.http` fails to build. | No toolchain found. | No. |
| Kotlin 2.5.0 | `wasmJs` compiles. Ktor CIO fetched under Node. Our SDK crashes the compiler. | `wasmWasi` compiles and runs under Node. Ktor has no `wasmWasi` variant, so no HTTP. | No. The compiler says the component model needs wasmtime. |
| Dart 3.14 | `dart compile wasm`. Our web transport works. | No target. | No target. |
| Node | Runs as is. | Node `node:wasi` is p1 and experimental. | `jco` and ComponentizeJS build p2 components. Our SDK is not proven there. |
| PHP | Third-party php-wasm only. | No first-party target. | No. |
| Elixir | Third-party (Popcorn, AtomVM) only. | No first-party target. | No. |

## Per-language blockers and plans

- Swift (#515). `URLSession` and `FoundationNetworking` do not exist on wasm. A probe with Swift 6.2.4 gave 245 errors. Files and causes: `DefaultApiClient.swift` (178) and `StreamTransfer.swift` (58) use `URLSession`. `TransportOptions.swift` (4) exposes `URLSession?`. `ApiHttpResponse.swift` (2) exposes `HTTPCookie`. `BodySource.swift` (2) uses `DispatchSemaphore` and `Thread`. `ISO8601Duration.swift` (1) overflows a 32-bit `Int`. `import CoreFoundation` needs `-D_WASI_EMULATED_SIGNAL`. Plan, in five steps. First, move the pure helpers out of `DefaultApiClient`. Second, make `BaseApi`, `Client` and `OpenIdConnectAuthenticator` use the `ApiClient` protocol. Third, guard the URLSession code with `#if !os(WASI)`. Fourth, use `Int64`. Fifth, add a wasm-only JavaScriptKit dependency and a `fetch` transport. On wasm the two public properties `TransportOptions.session` and `ApiHttpResponse.cookies` are absent. This needs the owner's approval. Also add visionOS and Mac Catalyst to `Package.swift` (not decided). The Apple platforms need no `URLSession` change. The 6.4.4 tests are still queued. Swift 6.4.4 is the current release.
- Java (#514). The generated Java client is synchronous. A `fetch` on a JS host is asynchronous, and Web Image has no way to wait for a Promise. A synchronous call has no way to return a `fetch` result. The options are: add an async API for wasm only (a public change), wait for Graal, or skip Java networking on wasm. PR #523 holds the native-image result and the opt-in spec. Test result: the GraalVM image used was 25.0.5.1, below the documented 25.1 minimum.
- Ruby (#513, parked). With `RUBY_WASM_ADDITIONAL_EXTS=bigdecimal`, `rbwasm build` works. `bigdecimal` still links as a loadable `.so`, because `ext/extmk.rb` builds bundled gems with `maybestatic` false. Init is never registered. Upstream: ruby/ruby.wasm#558, #453, #14. The socket-based requires (`net/http`, `ipaddr`) also fail on WASI. `base64` is not in the Ruby 4.0 standard library.
- Kotlin (#516, on hold). The SDK is JVM only today. It uses `java.time`, `BigDecimal`, `java.net.URI`, `java.security` and more. Kotlin has no common `BigDecimal`. Adding `wasmJs` to the golden crashes the compiler ("Symbol for Any not found") and gives 41 follow-on errors. The root cause is not found.
- C# (#524 merged). WASI is compile-only. The claim that `BrotliStream` and `ContentType` are unsupported on WASI is not backed by the .NET sources.
- Go and TinyGo. A host-provided RoundTripper is the route on JS and on WASI p1.
- Rust. Docs say Rust 1.96. The latest stable is 1.100.1.

## WasmEdge note

WasmEdge adds its own socket functions to WASI p1. That makes HTTP work on that one runtime. It needs patched `tokio` and `reqwest` forks in Rust. Unverified: the Rust agent got a 404 for the documentation. Wasmtime and wasmer do not have these functions.

## Still unverified at this date

Experiments queued behind Docker, with the results to land in #525 and #526:

- Swift 6.4.4: does `FoundationNetworking` compile on wasm, the petstore error count, JavaScriptKit `fetch` under Node, a wasmtime hello world.
- Rust: `cargo check` for `wasm32-unknown-unknown`, `wasip1` and `wasip2`. WasmEdge forks. tokio on wasip1 and wasip2.
- C#: what `wasi-wasm` really compiled in #524. `componentize-dotnet` with `wasi:http`.
- Go and TinyGo: Node `http.Get`. TinyGo `wasip2` with `wasm-tools`. WasmEdge.
- Ruby and Python: the `extmk.rb` patch for `bigdecimal`. CPython on Emscripten and WASI. `componentize-py` HTTP examples.
- Dart, Node, PHP, Elixir: `dart compile wasm` on our golden. `jco componentize` of the Node transport.

## Decisions taken in this work

- WASI p2 is out of scope.
- Separate trackers: #525 JS host, #526 WASI p1.
- Public API stays the same across SDKs. A wasm-only absence needs the owner's approval.
- Java on wasm waits for a Graal Promise facility, or an owner-approved async API.
- Kotlin and Ruby stay parked.
