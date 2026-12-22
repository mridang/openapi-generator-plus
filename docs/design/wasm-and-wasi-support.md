# WebAssembly and WASI support by language

Research state on 2026-12-22. Trackers: #189 (umbrella), #525 (JS host), #526 (WASI preview 1). WASI preview 2 is out of scope for now.

## Terms

A wasm module is pure compute. It has no network by itself. The host that runs it provides the network.

- JS host: a runtime with JavaScript (browser, Node, Deno, Bun). HTTP goes through the host `fetch`, which is asynchronous.
- WASI p1: preview 1. It has files and clocks. It has no sockets and no HTTP in the standard. A host can still hand the module its own HTTP function. WasmEdge, Extism and Spin do this. Each host names the function its own way.
- WASI p2: preview 2. It has `wasi:http` and `wasi:sockets`. Few toolchains support it.
- JSPI: JavaScript Promise Integration. A wasm import wrapped in `WebAssembly.Suspending` returns a Promise to the host. A wasm export wrapped in `WebAssembly.promising` runs on its own stack. When the import is called on that stack, the wasm code stops until the Promise settles. Then the code goes on as if the call had blocked. This is how blocking code waits for `fetch`.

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
| Java | Graal Web Image (experimental, public builds from GraalVM 25.1). The blocking client needs JSPI to wait for `fetch`. See "Java on a JS host". | No toolchain found. | No. |
| Kotlin 2.5.0 | `wasmJs` compiles. Ktor CIO fetched under Node. Our SDK crashes the compiler. | `wasmWasi` compiles and runs under Node. Ktor has no `wasmWasi` variant, so no HTTP. | No. The compiler says the component model needs wasmtime. |
| Dart 3.14 | `dart compile wasm`. Our web transport works. | No target. | No target. |
| Node | Runs as is. | Node `node:wasi` is p1 and experimental. | `jco` and ComponentizeJS build p2 components. Our SDK is not proven there. |
| PHP | Third-party php-wasm only. | No first-party target. | No. |
| Elixir | Third-party (Popcorn, AtomVM) only. | No first-party target. | No. |

## Per-language blockers and plans

- Swift (#515). `URLSession` and `FoundationNetworking` do not exist on wasm. A probe with Swift 6.2.4 gave 245 errors. Files and causes: `DefaultApiClient.swift` (178) and `StreamTransfer.swift` (58) use `URLSession`. `TransportOptions.swift` (4) exposes `URLSession?`. `ApiHttpResponse.swift` (2) exposes `HTTPCookie`. `BodySource.swift` (2) uses `DispatchSemaphore` and `Thread`. `ISO8601Duration.swift` (1) overflows a 32-bit `Int`. `import CoreFoundation` needs `-D_WASI_EMULATED_SIGNAL`. Plan, in five steps. First, move the pure helpers out of `DefaultApiClient`. Second, make `BaseApi`, `Client` and `OpenIdConnectAuthenticator` use the `ApiClient` protocol. Third, guard the URLSession code with `#if !os(WASI)`. Fourth, use `Int64`. Fifth, add a wasm-only JavaScriptKit dependency and a `fetch` transport. On wasm the two public properties `TransportOptions.session` and `ApiHttpResponse.cookies` are absent. This needs the owner's approval. Also add visionOS and Mac Catalyst to `Package.swift` (not decided). The Apple platforms need no `URLSession` change. The 6.4.4 tests are still queued. Swift 6.4.4 is the current release.
- Java (#514, #525). The generated Java client is blocking, and it stays blocking (D303). A `fetch` on a JS host is asynchronous, so a blocking call needs JSPI to wait for it. The result is in the section "Java on a JS host". PR #523 holds the native-image result and the opt-in spec.
- Ruby (#513, parked). With `RUBY_WASM_ADDITIONAL_EXTS=bigdecimal`, `rbwasm build` works. `bigdecimal` still links as a loadable `.so`, because `ext/extmk.rb` builds bundled gems with `maybestatic` false. Init is never registered. Upstream: ruby/ruby.wasm#558, #453, #14. The socket-based requires (`net/http`, `ipaddr`) also fail on WASI. `base64` is not in the Ruby 4.0 standard library.
- Kotlin (#516, on hold). The SDK is JVM only today. It uses `java.time`, `BigDecimal`, `java.net.URI`, `java.security` and more. Kotlin has no common `BigDecimal`. Adding `wasmJs` to the golden crashes the compiler ("Symbol for Any not found") and gives 41 follow-on errors. The root cause is not found.
- C# (#524 merged). WASI is compile-only. The claim that `BrotliStream` and `ContentType` are unsupported on WASI is not backed by the .NET sources.
- Go and TinyGo. A host-provided RoundTripper is the route on JS and on WASI p1.
- Rust. Docs say Rust 1.96. The latest stable is 1.100.1.

## Java on a JS host

The owner decided on 2026-12-22 that the Java client stays blocking. Virtual threads are the concurrency model on the JVM. On a JS host the module waits for `fetch` through JSPI. The decision is D303. The async client in #529 is parked until a user needs it.

### Corrections to earlier notes

- Web Image public builds exist from GraalVM 25.1. Oracle GraalVM 25.6.5.1 is verified. The number 25.0.5.1 in the earlier test is the JDK version and not the Graal version, so the image was not below the minimum.
- The Oracle GraalVM build has `svm-wasm`. The Community build 25.6.5.1 for macOS has no `svm-wasm`.
- `java.net.http` builds in a small program and fails at run time with `UnsupportedFeatureError: Unsupported constructor java.net.Socket.<init>() is reachable`. It is not a transport for wasm. The full SDK did not build in the earlier test, because of `Thread.isInterrupted` (D302).
- A `CompletableFuture` that a `fetch` callback completes works.
- `future.get()` traps with `UnsupportedOperationException: Unsafe.park`. The source confirms it: `Unsafe.park` and `Unsafe.unpark` always throw.
- `Executors.newFixedThreadPool(1).submit(...).get()` fails with `IllegalThreadStateException`. `ForkJoinPool.commonPool().submit(...).get()` fails with `Unsafe.park`. `CompletableFuture.supplyAsync(...).get()` works, because the backend runs `ForkJoinTask.fork()` inline.
- `Thread.start` is unsupported. `WebImageJSJavaThreads` starts no native thread, so the body never runs and no error is raised. `Thread.ofVirtual().start(...)` throws `UnsupportedOperationException: VirtualThread.runContinuation`. The backend has one Java thread.

### What was tried

All runs used Oracle GraalVM 25.6.5.1, Binaryen version_134.a and Node 24.12.0 with `--experimental-wasm-jspi --experimental-wasm-exnref`, on macOS arm64.

1. An official option. None exists. The `svm-wasm` tool has seven wasm options (DebugNames, ImageHeapObjectsPerFunction, UseBinaryen, WasmAsPath, WasmComments, WasmVerifyReferences, Wat2WasmPath). The Web Image docs and the 25.1 release notes do not mention JSPI, Promise, async or threads. A search of the public `oracle/graal` source (`web-image`, commit `beb5ebc0`, 2026-12-21) finds no JSPI, `Suspending`, `promising` or stack switching. `@JS.Export` and `@JS.Import` are not implemented. The open issue `oracle/graal#12936` is about JSPI in GraalWasm, the interpreter, and not about Web Image. No upstream issue about Web Image and JSPI exists.
2. A post-build patch of the generated JS. It works. A script rewrites the text of one import and of the `main` call. It breaks when Oracle changes that text.
3. A host loader. It works and it is the recommended route. The generated file is not touched.
4. An upstream contribution. Not filed. See "Cost and open items".

### How the loader works

A Web Image build writes `app.js` and `app.js.wasm`. The JS file reads the wasm bytes and calls `WebAssembly.instantiate(bytes, wasmImports)`. Every `@JS` method becomes a function in `wasmImports.jsbody`. Java `main` is a wasm export. The loader runs before `app.js` and replaces `WebAssembly.instantiate` with a wrapper that does four things:

- It wraps the named `jsbody` imports in `WebAssembly.Suspending`.
- It turns a rejected Promise into a Java exception. It uses the generated import `_JSConversion.javaScriptToJava___Object_Object` and the export `convert.throwjserror`. Without this step a rejection is a raw JS error that Java `catch` blocks do not see.
- It replaces the `main` export with `WebAssembly.promising(main)`.
- It fails at load time when an expected import or export is missing.

The generated Java code has one class with one method, `await(JSValue p)`, whose `@JS` body returns `p`. The loader wraps only that import. The transport calls `await(startFetch(url))` and gets the response text back as a normal return value. No future and no callback are involved. This is the spike loader:

```js
// Preload with: node --experimental-wasm-jspi --experimental-wasm-exnref -r ./loader.cjs app.js
// Wraps the named @JS imports in WebAssembly.Suspending and the main export in WebAssembly.promising
// by intercepting WebAssembly.instantiate. The generated JS file is not modified.
const names = (process.env.JSPI_IMPORTS || '').split(',').filter(Boolean)
const blockingCallbacks = (process.env.JSPI_PROMISING || '').split(',').filter(Boolean)
const realInstantiate = WebAssembly.instantiate.bind(WebAssembly)

WebAssembly.instantiate = async function (bytes, imports) {
  const jsbody = imports.jsbody
  const toJava = jsbody['_JSConversion.javaScriptToJava___Object_Object']
  if (typeof toJava !== 'function') {
    throw new Error('jspi loader: import _JSConversion.javaScriptToJava___Object_Object not found')
  }
  let exportsRef = null
  const matched = []
  for (const key of Object.keys(jsbody)) {
    if (!names.some((n) => key.includes(n))) continue
    matched.push(key)
    const original = jsbody[key]
    jsbody[key] = new WebAssembly.Suspending(async (...args) => {
      try {
        return await original(...args)
      } catch (e) {
        if (e instanceof WebAssembly.Exception) throw e
        // Let Java throw it, so that a Java catch block sees the rejection.
        exportsRef['convert.throwjserror'](toJava(undefined, e))
      }
    })
  }
  if (matched.length !== names.length) {
    throw new Error('jspi loader: expected imports ' + names + ' but matched ' + matched)
  }
  const result = await realInstantiate(bytes, imports)
  const ex = result.instance.exports
  for (const name of ['main', 'convert.throwjserror']) {
    if (typeof ex[name] !== 'function') throw new Error('jspi loader: export ' + name + ' not found')
  }
  exportsRef = ex
  const wrapped = Object.assign({}, ex, { main: WebAssembly.promising(ex.main) })
  // Java callbacks that JS calls and that block. Graal's proxy expects a plain return value,
  // so the call returns nothing and the result goes back through a JS callback.
  for (const name of Object.keys(ex)) {
    if (/^(SAM|META)\./.test(name) && blockingCallbacks.some((n) => name.includes(' ' + n + ' '))) {
      const promising = WebAssembly.promising(ex[name])
      wrapped[name] = (...a) => {
        promising(...a).catch((e) => console.error('async Java callback failed:', e))
      }
    }
  }
  return { module: result.module, instance: { exports: wrapped } }
}
```

Results with the generated JS file unmodified:

| Program | Result |
|---|---|
| a blocking call `JSValue v = getText()` whose `@JS` body returns `fetch(...).then(r => r.text())` | prints "before blocking call", then "after blocking call: hello-from-jspi" |
| two sequential `await(startFetch(url))` calls | returns "one" and "two" |
| a rejected Promise that Java catches with `catch (Throwable t)` | caught as a `ThrownFromJavaScript` that names the JS error `boom`, and the next fetch works |
| blocking on a `CompletableFuture` through a helper that awaits a Promise the future resolves | "done before block: false", then "done after block: true value=via-future" |
| a JS app calls `globalThis.javaGet(url)` and awaits it, and the Java handler blocks on two fetches | the Promise resolves with "first+second", and a second call gives "third+second" |
| the first program without the loader | `ClassCastException`, because the import returned a Promise to wasm code |
| the loader without the `--experimental-wasm-jspi` flag | `TypeError: WebAssembly.Suspending is not a constructor` |
| the loader with an import name that does not exist | `Error: jspi loader: expected imports nosuchimport but matched` at load time |

The patch route (option 2) gave the same result for the first four rows.

### The JS frame rule, tested

JSPI suspends only when the wasm code runs on a stack that a `promising` export started. A JS function between that export and the suspending import breaks it. A Graal export that JS calls is a plain entry, and it is not `promising`. Results:

- Java calls a `@JS` function, which calls a Java callback, which calls `await`. The callback runs on the plain stack. The suspending import then acts as an ordinary import and returns the Promise to wasm code. Java sees a `ThrownFromJavaScript` that wraps a JS `TypeError` with the text "type incompatibility when transforming from/to JS". The message does not name JSPI.
- A callback that JS calls from a Promise reaction fails the same way.
- Wrapping the callback export (the `SAM.*` and `META.*` export names) in `WebAssembly.promising` makes the callback suspend and resume. The caller then gets a Promise where it expects a return value, and Graal's proxy fails on it. The loader hides the Promise, so the call is fire and forget. The Java code that called the `@JS` function goes on before the callback ends.
- A JS app that calls Java registers a handler that gets `{url, ok, err}`. The loader wraps the handler export as above. The Java handler blocks as often as it needs and then calls `ok(result)`. The JS side wraps this as `new Promise((ok, err) => handler({url, ok, err}))`. This gave the result in the table above.

Rule for the SDK on wasm: blocking code runs on the call chain of a `promising` export, and the only JS function it calls is the suspending `await` import. A JS app reaches the SDK through a handler that returns its result through `ok`.

### Stack size

The JSPI stack is 984 kB by default (`--wasm-stack-switching-stack-size`, in kB). The ordinary Node stack has the same size. A trivial recursive Java method reached 15000 frames and failed at 20000 frames, both with JSPI and without it. A stack overflow reaches Java as a raw JS `RangeError` that `catch (Throwable)` does not see. Running with `--stack-size=7000 --wasm-stack-switching-stack-size=8192` made 40000 frames pass. Neither flag alone did. A single SDK call is far below this limit. A deeply nested JSON body and the full client are not tested.

### Where JSPI works today

| Host | Status | Source |
|---|---|---|
| Chrome, Edge | Since 137 (2025-05-27 and 2025-05-29) | [web-features explorer](https://web-platform-dx.github.io/web-features-explorer/features/wasm-jspi), [V8 blog](https://v8.dev/blog/jspi-newapi) |
| Firefox | Since 153 (2026-07-21), on by default on all platforms | web-features explorer, [intent to ship](https://groups.google.com/a/mozilla.org/g/dev-platform/c/8cOxM-dWaNs) |
| Safari, Safari on iOS | Since 27 (2026-09-14) | web-features explorer, [caniuse](https://caniuse.com/wf-wasm-jspi) |
| Node | Needs `--experimental-wasm-jspi` on 24.12.0 (tested). On by default since 25.0.0 (2025-10-15). Not run on 25 or 26. | [Node 25.0.0 notes](https://nodejs.org/blog/release/v25.0.0) |
| Deno | Works with no flag since 2.3.2, says a Deno maintainer. Not run here. | [deno#30025](https://github.com/denoland/deno/issues/30025) |
| Bun | Works with no flag since 1.3.14, says the closing comment. Not run here. | [bun#20878](https://github.com/oven-sh/bun/issues/20878) |
| Cloudflare Workers | Not confirmed. `workerd` has a JSPI switch in `src/workerd/jsg/setup.h`, and its Python Workers test JSPI. No public statement for user Workers was found. A Worker loads wasm as a precompiled module only. The generated JS passes bytes to `WebAssembly.instantiate`, so it would need a change. | `cloudflare/workerd` source |

The spec is a phase 4 proposal of the WebAssembly community group. The web-features explorer reports Baseline "newly available" since 2026-09-14.

### Cost and open items

- The loader runs before the generated file. Node needs `-r`. A browser needs a script before the generated one. An ES module build needs another hook. Only Node is tested.
- The loader depends on names inside Oracle's output: the `jsbody` module, the `_JSConversion.javaScriptToJava___Object_Object` import and the `main` and `convert.throwjserror` exports. It fails at load time when one is missing. Web Image is experimental, so pin the Graal version.
- Tests planned for the implementation of #525, not part of this pull request. One is a unit test of the loader with a fake `instantiate`. The other is an opt-in spec like `JavaGraalWasmSpec`. It builds the petstore with Oracle GraalVM and runs a blocking call under Node. It detects a change in Oracle's output shape.
- Only the explicit `await` blocks. `future.get()`, thread pools and `java.net.http` still fail. The transport on wasm uses `await`.
- Not tested: the full generated client, a deep stack in a real call, a browser, Node 25 and later, Deno, Bun and Workers.
- Node issue [nodejs/node#67016](https://github.com/nodejs/node/issues/67016) (open, 2026-10-26) reports that destroyed JSPI stacks stay mapped. Address space grows with every call that starts its own `promising` stack. One `promising` call for each request is not proven safe for a long-running process.
- The upstream request is not filed. A feature request to `oracle/graal` for a suspending `@JS` option and a `promising` entry would remove the loader. A change to `Unsafe.park` that suspends through JSPI would make `future.get()` work. External pull requests to `web-image` exist and need the Oracle Contributor Agreement.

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
- The Java client stays blocking (D303). On a JS host it waits for `fetch` through JSPI, with a host loader that wraps one named import and the `main` export. An async client is parked (#529).
- Kotlin and Ruby stay parked.
