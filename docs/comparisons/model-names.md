# Model names for dotted, long and symbol-laden schema keys

Issue [#282](https://github.com/mridang/openapi-generator-plus/issues/282). The question: what do the established generators call a model whose schema key has dots (`Foo.Bar.Baz`, Twilio's `api.v2010.account.address`), hyphens, underscores, `$`, accents or a hundred characters, so that the rule this project follows is a convention users already know. The decision is [D296](../decisions.md).

## What each tool does

Every claim cites the tool's own source at the version named. Nothing here was run; the names are read from the code. Anything not found is marked "not verified".

| Tool | `Foo.Bar.Baz` | `foo-bar`, `foo_bar` | `a$b` | Accented letter | Long keys | Two keys, one name |
|---|---|---|---|---|---|---|
| OpenAPI Generator 7.14.0 | `FooBarBaz` (`DefaultCodegen.toModelName` calls `camelize`, `StringUtils.camelize`) | `FooBar` | not verified | not verified | never shortened | no check: the later schema silently replaces the earlier one in `DefaultGenerator` (a "Duplicate file path" warning at most) |
| oapi-codegen | `FooBarBaz` (`SchemaNameToTypeName`, `ToCamelCase`) | `FooBar` | `Ab` (the `$` is dropped) | kept (`Café`) | never shortened | an error, unless `resolve-type-name-collisions` is set; `x-go-name` overrides |
| openapi-python-client | `FooBarBaz` (`strings.py`, `pascal_case`) | `FooBar` | `AB` | kept | never shortened | an error ("duplicate models with name") |
| openapi-typescript | the key is kept as written, `components["schemas"]["Foo.Bar.Baz"]`; only root aliases are cased | kept | kept | kept | never shortened | root aliases get `_2`, `_3` |
| Kiota | `Baz` in the namespace `Foo.Bar` (`KiotaBuilder`, `OpenApiSchemaExtensions`) | not verified | not verified | not verified | not verified | components: not verified; inline names get a number |
| Fern | not documented; `x-fern-type-name` names inline schemas only | not documented | not documented | not documented | not documented | not documented |
| Speakeasy | not documented; `x-speakeasy-name-override` names inline schemas only | not documented | not documented | not documented | not documented | conflicts get a prefix or suffix, then a number; the earliest keeps the bare name |
| Stainless | not verified; names come from the `models` config and `x-stainless-model` | not verified | not verified | not verified | not verified | diagnostics require unique names (search snippet only, not verified) |

Sources: `OpenAPITools/openapi-generator` tag v7.14.0 (`DefaultCodegen.java` 2610-2623, `StringUtils.java` 109-190, `DefaultGenerator.java` 583 and 1446-1449); `microsoft/kiota` main (`KiotaBuilder.cs` 1880-1888 and 2812-2830, `OpenApiSchemaExtensions.cs` 15-22); `oapi-codegen/oapi-codegen` main (`utils.go`, `codegen.go` 1086-1094 and 1488-1496, `schema.go` 304-315); `openapi-ts/openapi-typescript` main (`components-object.ts` 98-116); `openapi-generators/openapi-python-client` main (`strings.py`, `model_property.py` 116-118); the Speakeasy types page and the Fern schema-names page.

## What the evidence says

1. **The three tools whose naming was read from source and that name a component by its key (OpenAPI Generator, oapi-codegen, openapi-python-client) turn every dotted, hyphenated or underscored word of the key into one PascalCase name and keep all of it.** The Twilio name `ApiV2010AccountIncomingPhoneNumber...Extension` (107 characters) is what they give. Fern, Speakeasy and Stainless document nothing for component keys. This project already did the same, so no rule for dotted names changes.
2. **Only Kiota takes the last dotted segment, and it does so by making the earlier segments a namespace.** That is a convention of C# and Java namespaces; twelve languages cannot all express it, and the last segment alone is not stable: a spec that adds `b.Item` beside `a.Item` would rename the existing `Item`. The alternative from the issue, "last segment when unique, else the full path", has that same instability, so it is declined.
3. **No tool shortens a long name.** The issue's proposal of dropping repeated words (`IncomingPhoneNumberIncomingPhoneNumber...`) is not done by any of them and is declined.
4. **Collisions** are handled worst by the stock generator (silent loss), by an error in oapi-codegen and openapi-python-client, and by numbering in Speakeasy. This project numbers in the order of the keys, not of the document (`Model` keeps its name and `model` becomes `Model2`), so a reordered spec keeps its names; Speakeasy numbers too.
5. **Renaming by extension.** Only `x-go-name` (oapi-codegen) and the `models` config (Stainless) rename a component; the others rename inline schemas only. This project reads no such extension, and the issue's `x-codegen-name` and `title` ideas are not taken (see the faq).

## Where this project was worse, and the fix

Probed with every key a spec can hold, in all twelve generators (the shared naming layer, `NamePipeline.typeName`):

* A key with an accent lost the letter: `Café` was `Caf`. It is now `Cafe`, the way the letter is spelled without the mark.
* A key with no Latin letter or digit (`用户`, `_`, `é` in some paths) gave an empty class name. It is now `Model` and eight hex digits of a hash of the key (`Model0d0e1a86`), the same in every language.
* PHP alone treated `! " # $ % & ' ) * + , ; < = > ? @ ^ ` { } ~` between letters as a word break (`a$b` was `AB`, `foo$bar` was `FooBar`); the other eleven drop them (`Ab`, `Foobar`). PHP now matches.
* A name over 128 characters stayed as long as the key, which is a file name past the 255-byte limit of the common file systems. It is now cut to 128 characters ending in `_` and a hash of the whole name; the class and its file are cut the same way.

Not changed, and why: the 107-character Twilio names stay as they are, because every tool that names them keeps them; the numbering of colliding keys stays, but it now follows key order (D296).

## Per language

The rule is the shared layer's, so the class name is the same in all twelve; only the file spelling follows the language.

| Language | `Warehouse.stock-entry.Café` class | File |
|---|---|---|
| Java, Kotlin, C#, PHP, Swift | `WarehouseStockEntryCafe` | `WarehouseStockEntryCafe` |
| Python, Ruby, Go, Rust, Dart, Elixir | `WarehouseStockEntryCafe` | `warehouse_stock_entry_cafe` |
| Node | `WarehouseStockEntryCafe` | `warehouse-stock-entry-cafe` |

## Verdicts

| Feature | This project | Other tools | Verdict |
|---|---|---|---|
| Model names for dotted, long and symbol keys | Full key, PascalCase, one name in twelve languages (D296) | Same in the three tools read from source; Kiota uses a namespace | already-covered |
| Last dotted segment as the name | Not taken (unstable when a sibling is added) | Kiota only | decline |
| Dropping repeated words of a long name | Not taken | none | decline |
| Cut at 128 characters with a hash | Taken (D296) | none | adopt |
| Latin letters with marks | Marks removed (D296) | oapi-codegen and openapi-python-client keep the letter | adopt-in-subset |
| Name override by extension | Not taken | `x-go-name`, Stainless models | decline |
