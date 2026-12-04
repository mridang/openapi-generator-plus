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
