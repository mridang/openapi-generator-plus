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

## Compile run of all languages (first pass, 8c307c651e)

First grouping of the existing compile logs. Nothing has been patched yet, so a compiler that
stops at its first phase or at an error limit may hide further causes. These runs skipped the
formatter.

| Language | State | Errors seen |
|---|---|---|
| java | does not compile | 100 (javac limit) |
| node | does not compile | 10 |
| python | does not compile | 3 |
| ruby | does not type-check | 3 |
| php | phpstan fails | 5 |
| go | unknown: the only errors were missing go.sum entries (formatter skipped) | |
| dart | unknown: only unused imports and infos (formatter skipped) | |
| kotlin | unknown: `compileKotlinJvm` did not finish within 15 minutes | |
| csharp | unknown: generation itself did not finish within 15 minutes | |
| rust | unknown: the run was cut off during `cargo build` | |
| swift, elixir | not run yet | |

### Java

- A model that extends a schema generated as a union wrapper calls a no-argument constructor
  that the wrapper does not have. 92 of the 100 errors.
  `OutputMessage.java: no suitable constructor found for ConversationInputItem(no arguments)`.
  The missing parents include `ConversationInputItem`, `BetaResponsesServerEvent`,
  `RealtimeClientEvent` and `ResponseStreamEvent`.
- A property named `object` with a single `const` value is declared as `object2` in the field
  and the builder, but the required-arguments constructor, `equals` and `hashCode` still use
  `object`. 8 errors, in `Response.java` and `BetaResponse.java`:
  `cannot find symbol: method object(ObjectEnum), location: class Builder`.

### Node, Python, Ruby

- The default value of an inline enum property names the enum type by the raw property name
  (`Output_modalitiesEnum`), while the enum is declared as `OutputModalitiesEnum`. 3 sites per
  language (`timestamp_granularities`, `output_modalities` twice). Node counts 6 errors.
  `create_transcription_request.py:48: Name "CreateTranscriptionRequestTimestamp_granularitiesEnum" is not defined`.

### Node

- Two different declarations get the same exported name, so `export *` is ambiguous. 4 errors.
  An inline enum of a `type` property (`ModerationInput` + `Type`) collides with the schema
  `ModerationInputType`, and the same for `BetaModerationInputType`.
  `PermissionErrorResponseError` and `DecisionsUsagePermissionErrorResponseError` are exported
  twice by `src/index.ts`.
  `index.ts(2019,1): TS2308: Module './moderation-input.js' has already exported a member named 'ModerationInputType'`.

### PHP

- A constraint check compares a `Ds\Vector` that cannot be null with `!== null`. 5 errors, all
  in `ConstraintValidator.php`.
  `Strict comparison using !== between Ds\Vector<string> and null will always evaluate to true`.

### Causes by language

| Cause | java | node | python | ruby | php |
|---|---|---|---|---|---|
| inline enum default uses the raw property name | | 6 | 3 | 3 | |
| duplicate type names | | 4 | | | |
| model extends a union wrapper | 92 | | | | |
| `object` renamed to `object2` in part of the class | 8 | | | | |
| null check on a non-nullable collection | | | | | 5 |
