# Catalogue exceptions

`src/spec/resources/test-catalogue-exceptions.txt` lists the catalogue behaviours a language does not test. Every line now names either a precise language or platform limit (a call that does not compile, a type that cannot hold the value, a runtime or HTTP stack that does the work before the SDK sees it) or an owner decision by its D-number. A behaviour that could be tested was given a test instead, and its line was removed (#169, #168).

| Language | Before | After | Language or platform limit | Owner decision cited |
|---|---|---|---|---|
| C# | 13 | 13 | 12 | 1 |
| Dart | 20 | 19 | 14 | 5 |
| Elixir | 26 | 24 | 24 | 0 |
| Go | 26 | 25 | 23 | 2 |
| Java | 20 | 16 | 16 | 0 |
| Kotlin | 27 | 24 | 19 | 5 |
| Node | 25 | 22 | 21 | 1 |
| PHP | 17 | 16 | 14 | 2 |
| Python | 11 | 9 | 7 | 2 |
| Ruby | 8 | 6 | 6 | 0 |
| Rust | 49 | 46 | 45 | 1 |
| Swift | 40 | 39 | 18 | 21 |
| Total | 282 | 259 | 219 | 40 |

The tests that replaced exceptions in this pass: ruby misc116 (an `int32` property is now refused outside the 32-bit range on decode, D210) and misc129; python misc006 and misc085; elixir misc268 and retries019; php misc128; rust misc050, misc129 and config024; go mocking007 (a `ClientInterface` with one accessor per group plus `Close`, implemented by `*Client`); java lifecycle026, serialization128, misc128 and misc129; kotlin lifecycle026, misc105 and config024; dart config024; node errors042 and serialization012 (a plain object that is not shaped like a model is written with its keys in ascending order); and misc030 in node and swift, where a per-call timeout spent while the credential is obtained now raises the timeout error before anything is sent, as in java, dart and ruby. That timeout carries the same message in all twelve SDKs: `The call timed out before it was sent` (go `the call timed out before it was sent`, lower case by its error convention).

Most of what remains is a call that cannot be written in the language: typed options, typed credentials and typed copies (misc051, misc052, misc075, misc149, misc231), separate token and token-provider constructors (authbearer026, auth039, misc060), non-null and typed parameters (operations111, headers002/005/015, serialization044, misc004 to misc012 in rust), and in-memory multipart parts with no caller stream to leave open (transport061, transport091, misc098, misc101). The rest are runtime limits: duration precision (serialization129), JavaScript numbers and dates in node, PHP's single request per process, and Elixir's absent builder and exception subclassing.

Swift's 39 split into four groups. Nineteen are the Linux transport: swift-corelibs-foundation gives the libcurl handle no proxy option and no server-trust challenge, so the SDK refuses a proxy (D74) and a CA file or disabled verification (D72) on Linux; their tests run on the Apple platforms in `DefaultApiClientAppleTests`. Eight are bodies `URLSession` decodes itself (transport030, 049, 073, 074, 089, 801, misc285) and its own User-Agent (misc043). Two are redirect internals `URLSession` does not expose (redirects045, transport064), and ten are calls that do not compile. A Chasm or loopback server does not help any of them: the limit is in the client stack, which decodes, refuses or adds the header before the SDK sees the response, whichever server answers. Every other Swift behaviour runs against Chasm or the loopback server.
