# Naming and union audit of the OpenAI findings

Companion to `FINDINGS.md`. Read-only analysis of the generator; nothing here is fixed yet.
Paths are relative to `src/main/java/io/github/mridang/codegen/generators/` unless they start
with `templates/` (`src/main/resources/templates/`).

## Findings

| Finding | Deciding lines | Where | Proposed change | Petstore shape |
|---|---|---|---|---|
| Inline enum default uses the raw property name (python, ruby, node, rust), fixed: `declaredInlineEnumType` reads the decided field | `AbstractBetterCodegen.java:3567` `inlineEnumType` (`model + items.datatypeWithEnum`), fed by `:2769` `toEnumName` and `:2783` `wireNamedEnum` (first letter upper-cased only); used by `:3311` `containerLiteral` | legacy `AbstractBetterCodegen` | Take the type name from the decided inline enum (`decidedEnum.typeName()`), as the scalar const default already does, so declaration and default share one source | `SubmitTicket.reply_channels` |
| Typed error `XError` collides with model `XError` (node, go, swift fail; two types in every language) | `ErrorResponses.java:240` `schemaClassName` (`modelName + suffix`); suffix from each codegen's `errorSuffix()` (base `AbstractBetterCodegen.java:9411`) | shared helper outside the model generator | Claim error class names in the same scope as model names, and number or rename the loser identically in all twelve. The doc comment at `:232` says it "can never collide", which is false | `AccessRefusal` (403 of `submitTicket`) |
| Union alias `<Union>Type` collides with a schema (node) | `templates/node/models/model.mustache:82` and `:220` (`export type {{classname}}Type`) | template | Name the alias in the shared generator so it takes part in collision resolution | `PetFoodType` beside union `PetFood` |
| Body parameter named like the method (swift) | `templates/swift/api/api_protocol.mustache:54-55` and `:62-63` (also `:44-45`, `:71`): the overload calls `{{operationId}}(...)` unqualified | template | Call through `self.` | `submitTicket` with body `SubmitTicket` and an optional header |
| `object` renamed `object2` in part of a class (java) | `model/ModelResolver.java:410` (`composedNames` adds `"Object"` for an inline allOf member), `:377` `refWires`, `model/NamePipeline.java:202` `resolveFields`, called at `model/ModelDecisions.java:163` | shared model generator (the constructor still uses the legacy `CodegenProperty` name) | Stop the composed word `Object` claiming a real property (it is not a generated member here), or give every part of the class the decided name | `StampedRecord` |
| Union variants extend a wrapper with no no-arg constructor (java) | `templates/java/models/model.mustache`: the `exclusiveUnion` branch handles `variantsExtendIt` (`:174-191`), the `inclusiveUnion` branch (`:365`) does not; parent chosen by `model/ModelRenderer.java:527` `parentOf` | template | Handle `variantsExtendIt` in the anyOf branch, or do not make anyOf variants extend the union | `JournalEntry` (anyOf with discriminator), `TextEntry`, `LinesEntry` |
| Wrapper's static variant list names its subclasses (java, `-Werror`) | `templates/java/models/model.mustache:371-373` (`ANY_OF_SCHEMAS`); `:202-204` for oneOf | template | Follows from the row above: no subclass relation, or build the list lazily in the deserializer | same as above |
| C# generation does not finish | `csharp/BetterCSharpCodegen.java:957-958` `toModelName` → `AbstractBetterCodegen.java:14842` `sharedTuple` → `:14797` `sharedModels` → `:14828` `sameComponents` (walks every component on every call). Upstream `updateCodegenPropertyEnum` calls `toModelName` once per model per enum property; `:6837` has a similar loop | per-language codegen over legacy base | Look tuple names up in a map built once per document, or invalidate the shared result only where rules add components | none: reproduces only at scale |
| Kotlin compiler heap too small | `templates/kotlin/gradle_properties.mustache:3` (`-Xmx2g`) | template | Raise the heap, or make it scale with model count | none: size only |
| Kotlin ktlint `function-naming` (matrix) | Upstream `DefaultCodegen.addOperationToGroup` appends `_0` to a method name already taken; reached through `AbstractBetterCodegen.java:12815`. Trigger: operationIds that differ only in case (`Status`, `status`) give `status` and `status_0` | upstream, not overridden | Renumber without an underscore (cased, as `status0`) in `addOperationToGroup`, for all twelve | `SubmitTicket` beside `submitTicket` |

### Why the other eight languages do not fail on the enum default

The enum name is derived from the property's name in the language's own casing. Only python,
ruby, node and rust keep the wire spelling (`output_modalities`), so only they build
`...Output_modalitiesEnum`. Java, Kotlin, PHP, Dart, Go, Swift and C# have camel or Pascal
property names, so the first-letter upper-casing happens to give the declared name. Elixir uses
atoms and names no type. No default is dropped: in the OpenAI output `timestamp_granularities`
and `output_modalities` defaults are present and typed in java, kotlin, php, dart, go, swift and
elixir, and in the new petstore shape also in C# (the OpenAI C# output does not exist).

### `object2` detail

An `object` that comes from a `$ref` member of an allOf with an inline member is renamed
`object2` consistently in several languages: it compiles, but the public property name silently
differs from the wire. An `object` declared in the inline member is renamed by Java alone, in the
field and builder but not in the constructor, which does not compile. Why Java treats that
inline property as inherited was not traced.

## Naming decisions outside the shared model generator

Method declarations that decide a name or import, in `AbstractBetterCodegen`, `ErrorResponses`
and the twelve codegens. Template literals such as `{{classname}}Type` are not counted.

| Kind | Sites |
|---|---|
| type | 15 |
| file or folder | 19 |
| property, parameter or method | 10 |
| enum | 7 |
| import | 15 |
| total | 66 |

| File | type | file | property | enum | import |
|---|---|---|---|---|---|
| AbstractBetterCodegen.java | 11 | 4 | 8 | 7 | 4 |
| ErrorResponses.java | 2 | 0 | 0 | 0 | 0 |
| csharp | 2 | 1 | 0 | 0 | 1 |
| dart | 0 | 1 | 0 | 0 | 1 |
| elixir | 0 | 1 | 0 | 0 | 1 |
| go | 0 | 2 | 0 | 0 | 1 |
| java | 0 | 0 | 0 | 0 | 1 |
| kotlin | 0 | 0 | 1 | 0 | 0 |
| node | 0 | 1 | 0 | 0 | 2 |
| php | 0 | 2 | 0 | 0 | 1 |
| python | 0 | 1 | 0 | 0 | 0 |
| ruby | 0 | 3 | 1 | 0 | 1 |
| rust | 0 | 1 | 0 | 0 | 1 |
| swift | 0 | 2 | 0 | 0 | 1 |

### Lines

Type names:

- `AbstractBetterCodegen.java`: `schemeClassName:2161`, `toAuthClassName:2605`,
  `rootErrorName:2649`, `getSchemaType:2833`, `getTypeDeclaration:2948` and `:4196`,
  `inlineEnumType:3567`, `toModelName:5972`, `operationTypeName:6455`,
  `operationTypeStem:6472`, `statusClassName:9422`.
- `ErrorResponses.java`: `statusClassName:225`, `schemaClassName:240`.
- `csharp/BetterCSharpCodegen.java`: `statusClassName:60`, `toModelName:957`.

File and folder names:

- `AbstractBetterCodegen.java`: `modelFileFolder:2966`, `apiFileFolder:2987`,
  `toModelFilename:6349`, `toApiFilename:6381`.
- `apiFileFolder`: csharp `:642`, dart `:546`, elixir `:885`, go `:686`, node `:543`,
  php `:1049`, python `:1027`, ruby `:1073`, rust `:543`, swift `:1054`.
- `modelFileFolder`: go `:676`, php `:1039`, ruby `:1058`, swift `:908`.
- `ruby`: `toApiFilename:1112`.

Property, parameter and method names:

- `AbstractBetterCodegen.java`: `escapeReservedWord:2742`, `constructorParameterName:2758`,
  `toApiName:5955`, `toVarName:6127`, `toParamName:6305`, `toOperationId:6393`,
  `formatOperationId:6424`, `escapeReservedOperationId:6445`.
- `kotlin`: `escapeReservedOperationId:1439`. `ruby`: `toParamName:1176`.

Enum names (all `AbstractBetterCodegen.java`): `toEnumName:2769`, `formatEnumDefault:4011`,
`getEnumDefaultValue:5348`, `fixEnumDefaultValue:5373`, `toEnumValue:6485`,
`updateCodegenPropertyEnum:6810`, `toEnumVarName:6930`.

Imports:

- `AbstractBetterCodegen.java`: `toModelImport:2928`, `getModelImportContextKey:7984`,
  `importDelimiters:13982`, `modelImportEntry:15558`.
- `importDelimiters` (the `ImportDeriver` users): csharp `:1589`, dart `:2030`, elixir `:1604`,
  go `:2064`, java `:1714`, node `:2367`, php `:2372`, ruby `:2071`, rust `:1889`,
  swift `:918`. `node`: `getModelImportContextKey:711`.

`sameComponents` has one caller, `sharedModels` (`AbstractBetterCodegen.java:14806`).

### Direct overwrites

Beyond the methods above, the codegens also assign `classname`, `datatypeWithEnum`, `enumName`,
`dataType` or add to `imports` on already-built objects. A grep for those assignments counts
lines per file: base 17, ruby 9, dart 8, python 6, node 6, go, rust, java, swift, kotlin and
csharp 5 each, elixir 3, php 0. These were counted, not reviewed one by one.
