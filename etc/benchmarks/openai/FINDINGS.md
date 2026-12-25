# OpenAI spec generation findings

The OpenAI API description (see `spec.url`) is the largest real spec the generator has run
against. It exposed the defects below. Status is `fixed` (with a unit test and a petstore
fixture shape), `partial`, or `open`.

## 1. YAML over 3 MB cannot be read

- Status: fixed.
- Cause: swagger-parser reads the `maxYamlCodePoints` system property; SnakeYAML's default of
  3145728 code points rejects the OpenAI document (about 4 MB).
- Fix: `AbstractBetterCodegen` raises the property to 50000000 in its class initialiser unless
  the user has set it. The class initialiser runs when a generator is constructed, which is
  before any spec is loaded. Unit tests: `AbstractBetterCodegenTest` (unset and user-set cases).

## 2. `anyOf&lt;&gt;` emitted as a type and import

- Status: fixed.
- Shape: a property `anyOf: [{}, {type: null}]`. The null branch becomes an untyped nullable
  schema, so the composite has two untyped branches and the generators name it after the
  keyword. Node printed `anyOf<> | null` and an `import { anyOf<> }`, Go and Rust failed to
  format, Java and Dart imported the type.
- Fix: new rule `CollapseUntypedAnyOfRule` (run after `NormalizeNullTypeRule`) rewrites an
  `anyOf` whose branches are all untyped into one untyped nullable schema. A typed branch or a
  typed parent leaves the composite as it is.
- Tests: `CollapseUntypedAnyOfRuleTest`; petstore `Category.annotation`.

## 3. Python defines a model twice in one file

- Status: fixed.
- Cause: a model imported its own class (a oneOf wrapper whose variant shares its name), so the
  file ended with `from <own module> import <own class>`, a redefinition ruff reports as F811.
- Fix: `BetterPythonCodegen.postProcessAllModels` removes the model's own import line.
- Tests: `BetterPythonCodegenTest.aModelNeverImportsItsOwnClass`.

## 4. Kotlin lines over 140 characters

- Status: open. Handed off as a separate task; the wrapType path in the Kotlin model template
  does not take effect, and this batch did not reach it.

## 5. Node, Go and Rust formatters failed

- Node and Go: caused by finding 2 (`anyOf<>`). Fixed with it.
- Rust: `fn default_r#type()`. A raw identifier is not allowed in a function name. Fix: the
  default functions take a `defaultFnName` vendor extension without the `r#` prefix.
- Tests: `BetterRustCodegenTest.aRawIdentifierDefaultFunctionDropsTheRawPrefix`; petstore
  `Category.type` with a default.

## 6. Quadratic per-model work

- Status: fixed for the decorator pass.
- Cause: `populatePropertyDecorators` called `isUnionModel`, which scanned every model for every
  property.
- Fix: the decorator pass builds a name-to-model map once, and `isUnionModel` looks it up.
- Tests: the existing decorator behaviour is covered by the petstore goldens; no new unit test
  for the lookup itself.

## Not reproduced here

- Dart `Expected a type name` in `mcp_approval_request_resource_mcp_tool_call.dart` is the
  same `anyOf` shape as finding 2 (the rule runs before every generator), so it is expected to
  be fixed by it. Not verified by a Dart run in this batch.
- The Elixir crash in the logs (`OpenApi32ParserExtension` not found) came from the benchmark
  classpath, not from the generator.

## Compile run of all languages (8c307c651e)

Each SDK was generated with the formatter on and patched in a throwaway copy, never in the
generator, until the build command of `run.sh` passed. Counts are full counts, with compiler
error limits lifted. The SDKs were not run against a server.

An earlier pass with the formatter skipped also showed 5 phpstan errors in PHP, missing
`go.sum` entries in Go and unused imports in Dart. None of those occur with the formatter on,
so they are not findings.

### Shared cause A: inline enum default uses the raw property name

The default value of an inline enum property names the enum type as
`...Output_modalitiesEnum`, while the enum is declared as `...OutputModalitiesEnum`. Three
properties (`timestamp_granularities`, and `output_modalities` twice). Seen in node, python,
ruby and rust.
`create_transcription_request.py:84: Name "CreateTranscriptionRequestTimestamp_granularitiesEnum" is not defined`.

### Shared cause B: typed error class collides with a model

A response schema `X` gets a typed error class `XError`. When `X` also has an inline object
property `error`, its model is also called `XError`. Here `X` is `PermissionErrorResponse` and
`DecisionsUsagePermissionErrorResponse`. Seen in node, go and swift.
`errors.go:89:2: PermissionErrorResponseError already declared through dot-import of package models`.
Swift reports it as two files with one name: `couldn't build ...PermissionErrorResponseError.swift.o because of multiple producers`.

### Java: compiles after three patches

1. Union variants extend the union wrapper class, which has only value constructors. 384 of 392
   `javac` errors, in 19 wrapper parents (`ConversationInputItem`, `ResponsesServerEvent` and
   others), all `discriminator` unions.
   Patched: added `protected X() {}` to each parent.
2. Const property `object` is declared `object2` in the field and builder of `Response` and
   `BetaResponse`, while the required-arguments constructor, `equals` and `hashCode` use
   `object`. 8 errors. Patched: renamed `object2` to `object` in those two files.
3. Shown only after javac passed: Error Prone `ClassInitializationDeadlock`, fatal under
   `-Werror`, because a wrapper's static variant list names its own subclasses.
   `ConversationInputItem.java:[241,64] EasyInputMessage is a subclass of the containing class`.
   18 wrapper classes. Patched: `@SuppressWarnings` on each.

With these, `mvn compile` passes.

### Python: compiles after one patch

Cause A, 3 `mypy` errors. Patched: PascalCased the enum name. `mypy` then reports no issues.

### Ruby: compiles after one patch

Cause A, 3 `steep` problems. Patched as for Python. `steep check` then passes.

### Rust: compiles after one patch

Cause A, 8 errors (`error[E0433]: cannot find type`). Patched as for Python. `cargo build` then
passes, with 256 warnings (240 unused imports) that do not fail the build.

### Node: compiles after three patches

1. Cause A, 6 errors (`TS2552`). Patched as for Python.
2. Cause B, 2 errors (`TS2308`). Patched: renamed the two error classes.
3. A union's type alias is named `<Union>Type`, which collides with a schema called
   `<Union>Type`: `ModerationInput` and `BetaModerationInput`, 2 errors.
   `TS2308: Module "./moderation-input.js" has already exported a member named 'ModerationInputType'`.
   Patched: renamed the alias.

With these, `tsc --noEmit` passes for both tsconfig files.

### Go: compiles after one patch

Cause B, 2 errors. Patched: renamed the two aliases in `pkg/errors.go`. `go build` and `go vet`
then pass.

### Dart and PHP: compile unpatched

`dart analyze --fatal-warnings --fatal-infos` finds no issues, and `phpstan` passes.

### Swift: compiles after two patches

1. Cause B. SwiftPM refuses two source files with one name:
   `couldn't build ...PermissionErrorResponseError.swift.o because of multiple producers`.
   Patched: renamed the two error files and classes.
2. Shown only after patch 1: an operation whose body parameter has the same name as the method
   (`betaCreateResponse(betaCreateResponse:)`). In the protocol extension overload that omits the
   options, the parameter shadows the method.
   `ResponsesApiProtocol.swift:118:15: cannot call value of non-function type 'BetaCreateResponse'`.
   2 errors. Patched: called the method through `self.`.

With these, `swift build` with strict warnings passes. Swift did not show cause A.

### Elixir: compiles unpatched

`mix compile --warnings-as-errors` passes.

### Kotlin: compiles after one configuration change

No source errors. The generated `gradle.properties` gives the compiler 2 GB of heap, which is
not enough: `compileKotlinJvm` fails after 4 minutes with `java.lang.OutOfMemoryError: Java heap
space`. Patched: `-Xmx8g`. The compile then passes in under 3 minutes, and so does
`gradle assemble compileTestKotlinJvm`.

### C#: unknown, generation does not finish

The generator was stopped after 40 minutes, still in model post-processing, with no files
written. Two thread dumps show the same stack:
`DefaultCodegen.updateCodegenPropertyEnum` filters all models and calls
`BetterCSharpCodegen.toModelName` on each, which calls `sharedTuple`, `sharedModels` and then
`AbstractBetterCodegen.sameComponents`, a walk over all 2584 components. The work grows with
enum properties times models times components. Nothing is known about whether the C# SDK
compiles. No hand patch was possible without changing the generator.

## Causes shared across languages

| Cause | Kind | java | kotlin | csharp | php | python | ruby | node | dart | go | rust | swift | elixir |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Inline enum default uses the raw property name | naming | | | ? | | 3 | 3 | 6 | | | 8 | | |
| Typed error `XError` collides with model `XError` | naming | | | ? | | | | 2 | | 2 | | 2 files | |
| Union alias `<Union>Type` collides with a schema | naming | | | ? | | | | 2 | | | | | |
| Body parameter named like the method | naming | | | ? | | | | | | | | 2 | |
| Variant extends a union wrapper with no no-arg constructor | unions | 384 | | ? | | | | | | | | | |
| Wrapper's variant list names its subclasses (`-Werror`) | unions | 18 classes | | ? | | | | | | | | | |
| `object` renamed `object2` in part of a class | naming | 8 | | ? | | | | | | | | | |
| 2 GB compiler heap too small | size | | 1 | | | | | | | | | | |
| Generation does not finish | size | | | 1 | | | | | | | | | |

Compiling state: Dart, PHP and Elixir compile unpatched. Java, Kotlin, Python, Ruby, Node, Go,
Rust and Swift compile after the patches above. C# is unknown.
