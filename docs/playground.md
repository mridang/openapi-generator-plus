# The generator in the browser

The generator is also built as WebAssembly, so it runs in a web page with no server, no Docker and no Java. The playground is a page that does this, and the same build can be packed as the npm package `@mridang/kaminoid` for use in other pages. From the next release on, a release carries the package as `mridang-kaminoid-<version>.tgz`, which `npm install` takes by its address.

**Neither is published yet.** The page will be at `https://mridang.github.io/kaminoid/`. Until then, build both as described in [Building it](#building-it).

## Using the playground

1. Paste an OpenAPI document (JSON or YAML), or open a file. **Use the example** fills in a small one.
2. Pick one of the twelve languages.
3. Add the options you need, by name and value. They are the additional properties on the page of each [language](languages/), for example `packageName`.
4. Press **Generate**. The files appear in a tree, and **Download all as zip** packs them.

The document stays in the page: nothing is uploaded, and the page sends no request to another host. After the first visit it also works without a network.

Two option names are not passed to the language. `openapiNormalizer` takes the rules of the [normaliser](how-it-works.md#normalising-the-specification) as `RULE=value` pairs separated by commas, and `validateSpec` is what the checkbox sets.

## Using the npm package

```js
import { loadGenerator } from '@mridang/kaminoid';

const generator = await loadGenerator();
const files = await generator.generate(openApiText, 'python', { packageName: 'petstore' });
console.log(files['README.md']);
generator.close();
```

`generate` gives the text of each file by its path, and its last argument takes an `onProgress` function. In a browser the generator runs in a Web Worker. In Node.js 22 or later it runs in the calling thread. A bundler does not copy the WebAssembly module, so serve the files of the package yourself and name their address: `loadGenerator({ baseUrl: '/kaminoid/' })`.

A page with a content security policy needs `'wasm-unsafe-eval'` in `script-src` and `blob:` in `connect-src`.

## What is different from the command line

**The code is not formatted and not linted.** The command line runs the formatter of each language in a container, which a browser cannot do. Run the formatter yourself before you commit the files. Apart from that the files are the same bytes that the command line writes with `skipFormatter=true`, and a test in Chromium compares all twelve languages with it.

These cannot work in a browser:

* A document that refers to another file or URL. Bundle it into one document first. With validation on, the error names the reference that was not found.
* The normaliser rule `RUN_SCRIPT`, which reads a script from the disk and needs a JavaScript engine inside the generator.
* Your own templates, and an `.openapi-generator-ignore` file.
* The generators of OpenAPI Generator itself. Only the twelve of this project are in the module.

The generator runs on one thread, so a large document takes longer than on a JVM. Its time zone is UTC and its locale English, as in the Docker image.

## Size and speed

Measured in Chromium 159 on a cloud machine with 4 cores, the page served from the same machine:

| | |
|---|---|
| Module | 64.7 MB, 20.3 MB with gzip, 14.0 MB with Brotli |
| Load, from navigation to ready | 2 to 3 s |
| The petstore of this repository (OpenAPI 3.1, about 500 files) | 2 to 7 s, the first run in a page being the slowest |
| The Cloudflare document (32 MB, 15,720 Go files) | 2 to 2.5 min, against about 30 s on a JVM with 4 threads |

About 30 MB of the module are the templates of the twelve languages, which compress well. A visitor downloads it once.

The page needs WebAssembly garbage collection and `light-dark()` colours, which are in Chrome and Edge 123, Firefox 120 and Safari 18.2 or later. It is tested in Chromium only.

## Building it

```shell
./gradlew wasmTest
```

`wasmTest` builds everything and compares what it generates with the normal output, in Chromium. `wasmSite` writes only the page, to `build/wasm/site`, and `wasmPackage` only the npm package, to `build/wasm/package`. `wasmDist` runs the test and packs the package to `build/wasm-dist`. They use the Oracle GraalVM that `GRAALVM_HOME` names, and on Linux x64 Gradle downloads one when none is named. `CHROMIUM_PATH` names a Chromium to use instead of the one Playwright installs. The compiler is Web Image, an experimental part of Oracle GraalVM; the Community Edition was not tried. It needs `wasm-as` of Binaryen, which Gradle installs with npm, takes about five minutes and up to 6 GB of memory. The entry point is `InMemoryGenerator`, which takes the text of a document and returns the files without the disk, a process or a second thread, and which any Java program can call too. The bridge to JavaScript and the few classes the compiler needs replaced are in `src/wasm`.

The other routes were tried and do not work. TeaVM 0.17.1 stops because its class library lacks more than a hundred classes and members the generator uses, among them `ReentrantLock`, `StringJoiner`, `File.toPath` and `MethodHandles.lookup`. CheerpJ 5.0 runs Java 25 only as a preview, and that fails inside a string concatenation of the generator; its free licence also forbids serving the runtime from anywhere but its own CDN, which rules out an npm package and offline use.

semantic-release runs `wasmDist` for every release and attaches the packed file to the GitHub release. Nothing in the release publishes to npm; that is done by hand with `npm publish <file>`. The page is not a part of the release either, because the job has no permission to deploy to GitHub Pages: the workflow `publish-wasm.yml` deploys it when it is started by hand with its `dry-run` input turned off.

## Licences

The module holds parts of Oracle GraalVM. Its [terms](https://www.oracle.com/downloads/licenses/graal-free-license.html) allow the output of the compiler to be passed on free of charge and unmodified, so the build does not post-process the two files GraalVM writes. `NOTICE.md` in the package lists this and the libraries inside.
