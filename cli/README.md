# kaminoid

A command line that generates API clients from an OpenAPI document in twelve languages: C#, Dart, Elixir, Go, Java, Kotlin, Node.js, PHP, Python, Ruby, Rust and Swift. It needs Node.js 22 or later, and no Java and no Docker: it runs the WebAssembly build of [kaminoid](https://github.com/mridang/kaminoid).

```sh
npx kaminoid generate --input-spec openapi.json --generator-name python --output client
```

**The output is not formatted and not linted**, because no formatter runs in WebAssembly. Run the formatter of the language yourself before you commit the files. In Go you must do this before the client builds: see the kaminoid documentation.

## Commands

| Command                   | What it does         |
| ------------------------- | -------------------- |
| `kaminoid generate`       | Writes a client      |
| `kaminoid list`           | Prints the languages |
| `kaminoid help [command]` | Prints help          |
| `kaminoid --version`      | Prints the version   |

## Arguments of `generate`

The names are those of the JVM command line.

| Argument                                                                                                     | Short | Description                                                                                                                  |
| ------------------------------------------------------------------------------------------------------------ | ----- | ---------------------------------------------------------------------------------------------------------------------------- |
| `--input-spec`                                                                                               | `-i`  | The document, as a file, an http or https URL, or `-` for stdin. Required.                                                   |
| `--generator-name`                                                                                           | `-g`  | A language (`python` or `python-plus`), or several separated by commas. Required.                                            |
| `--output`                                                                                                   | `-o`  | The folder to write to, `.` by default. With several languages it is required, and each writes to a folder of its own in it. |
| `--config`                                                                                                   | `-c`  | A JSON file of client options, `<file>` for all languages or `<language>=<file>` for one.                                    |
| `--additional-properties`                                                                                    | `-p`  | Client options as `name=value`, separated by commas. Can be repeated.                                                        |
| `--openapi-normalizer`                                                                                       |       | Rules that change the document, as `RULE=value`, separated by commas.                                                        |
| `--skip-validate-spec`                                                                                       |       | Continue when the document has mistakes.                                                                                     |
| `--package-name`                                                                                             |       | The option `packageName`.                                                                                                    |
| `--api-package`, `--model-package`, `--invoker-package`, `--group-id`, `--artifact-id`, `--artifact-version` |       | The options of the same names in camel case.                                                                                 |
| `--api-name-suffix`, `--model-name-prefix`, `--model-name-suffix`                                            |       | The same.                                                                                                                    |
| `--git-host`, `--git-user-id`, `--git-repo-id`, `--release-note`, `--http-user-agent`                        |       | The same.                                                                                                                    |
| `--force`                                                                                                    | `-f`  | Replace files that exist.                                                                                                    |
| `--skip-overwrite`                                                                                           | `-s`  | Keep files that exist. This is the default.                                                                                  |
| `--ignore-file-override`                                                                                     |       | An ignore file to use in place of the one in the output folder.                                                              |
| `--dry-run`                                                                                                  |       | List the files without writing them.                                                                                         |
| `--quiet`                                                                                                    | `-q`  | Do not list the files.                                                                                                       |

The client options, such as `clientClassName` or `errorPrefix`, are listed in the [kaminoid documentation](https://github.com/mridang/kaminoid#client-options). An option given as a flag of its own wins over `-p`, which wins over the configuration file. A list is split at the commas that are not between double quotes, so put a JSON value such as `paginationOverrides` in the configuration file.

## Files that exist

A file that exists is kept, and named on stderr when its content differs. To generate a client again, pass `--force`.

A `.openapi-generator-ignore` file in the output folder names the files you wrote by hand. They are never written, even with `--force`, and the ignore file itself is never replaced. It takes the patterns of OpenAPI Generator.

Every file name is checked before the first file is written: a name that would leave the output folder, directly or through a link, stops the run.

## Output and exit status

The paths of the written files go to stdout, one a line. Everything else goes to stderr.

| Status | Meaning                                                                  |
| ------ | ------------------------------------------------------------------------ |
| 0      | Success, also when files were kept                                       |
| 1      | Wrong arguments, or a document or configuration file that cannot be read |
| 2      | The client could not be generated                                        |

With several languages the run stops at the first that fails; the ones before it stay written.

## What differs from the JVM command line

- The output is not formatted.
- Existing files are kept unless you pass `--force`. The JVM command line replaces them.
- The document must be whole: a reference to another file or URL cannot be followed.
- A configuration file must be JSON, not YAML.
- The normaliser rule `RUN_SCRIPT` is not available.
- These arguments are refused: `--template-dir`, `--engine`, `--library`, `--auth`, `--global-property`, the `--*-mappings` arguments, `--allowed-ref-origins`, `--strict-spec`, `--verbose` and the other flags not listed above.
- Only the twelve languages of kaminoid are available, not the generators of OpenAPI Generator.
- A large document takes several times longer.

## Working on this package

The generator is the dependency `@mridang/kaminoid`. Until a version of it is on npm, `npm install` cannot resolve it. Link a local copy, and do not commit the change:

```sh
# The built package, from a kaminoid checkout: ./gradlew wasmPackage
npm pkg set 'dependencies.@mridang/kaminoid=file:../build/wasm/package'
# Without a build, which is enough to compile and test (web/package has the types but not the module)
npm pkg set 'dependencies.@mridang/kaminoid=file:../web/package'
npm install
```

To go back, set `dependencies.@mridang/kaminoid` to the published range again.

```sh
npm run build
npm run lint
npm test
./bin/run.js list
```

The tests replace the WebAssembly package with a small fake, `test/fixtures/fake-generator.mjs`, through a module hook preloaded with `node --import`. They test the command line, not the generator, and the shipped code has no switch for it.

## Publishing

1. Publish `@mridang/kaminoid` first, and set the dependency here to that version, such as `^1.11.0`.
2. Run `npm install` and commit `package-lock.json` (remove it from `.gitignore`).
3. Run `npm run lint && npm test`, and `./bin/run.js generate` with a real document.
4. Set `version` in `package.json`, then run `npm publish`. The `prepack` script builds `dist`.

## License

Apache License 2.0. The generator package has its own terms, in its `NOTICE.md`.
