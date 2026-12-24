# @mridang/openapi-generator-plus-wasm

[Opigen](https://github.com/mridang/openapi-generator-plus) as WebAssembly. It generates client SDKs from an OpenAPI document in twelve languages, in the browser, with no server.

```js
import { loadGenerator } from '@mridang/openapi-generator-plus-wasm';

const generator = await loadGenerator();
const files = await generator.generate(openApiText, 'python', { packageName: 'petstore' });
console.log(files['README.md']);
generator.close();
```

`generate` gives the text of each file by its path. The languages are in `generator.languages`. In a browser the generator runs in a Web Worker; in Node.js 22 or later it runs in the calling thread. A bundler does not copy the module, so serve the files of this package yourself and pass their address as `loadGenerator({ baseUrl: '/opigen/' })`.

The code is not formatted or linted, because no formatter runs in a browser. Everything else is the same as the output of the command line. The limits, the size and the speed are in the [documentation](https://github.com/mridang/openapi-generator-plus/blob/master/docs/playground.md), and the licences are in `NOTICE.md`.
