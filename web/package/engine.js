// Starts the WebAssembly generator in the current thread. This is a classic script, because the loader that GraalVM
// writes (generator.js) is one: it declares a global and exports nothing. It is loaded as GraalVM wrote it, since
// its licence allows only the unmodified output to be passed on.

/**
 * Reads the module and reports how much of it has arrived.
 *
 * @param {string} url where generator.js.wasm is
 * @param {(loaded: number, total: number) => void} onDownload told the bytes so far and in all, 0 when not known
 * @returns {Promise<Blob>} the module
 */
async function openapiGeneratorDownload(url, onDownload) {
  const response = await fetch(url);
  if (!response.ok) {
    throw new Error(`Cannot load ${url}: ${response.status} ${response.statusText}`);
  }
  // The length header counts the compressed bytes, the stream gives the plain ones.
  const total = response.headers.get('content-encoding') ? 0 : Number(response.headers.get('content-length') ?? 0);
  const parts = [];
  let loaded = 0;
  const reader = response.body.getReader();
  for (let part = await reader.read(); !part.done; part = await reader.read()) {
    parts.push(part.value);
    loaded += part.value.length;
    onDownload(loaded, total);
  }
  return new Blob(parts, { type: 'application/wasm' });
}

/**
 * Runs the main method of the generator, which publishes one function, and wraps that function.
 *
 * @param {Blob} module the content of generator.js.wasm
 * @returns {Promise<{languages: string[], generate: Function}>} the generator
 */
async function openapiGeneratorStart(module) {
  const config = new GraalVM.Config();
  config.wasm_path = URL.createObjectURL(module);
  try {
    await GraalVM.run([], config);
  } finally {
    URL.revokeObjectURL(config.wasm_path);
  }
  const published = globalThis.openapiGeneratorPlus;
  delete globalThis.openapiGeneratorPlus;
  if (published === undefined) {
    throw new Error('The generator did not start. It needs a runtime with WebAssembly garbage collection.');
  }
  return {
    languages: published.languages,
    generate(document, language, options, onFile) {
      const answer = JSON.parse(published.generate(document, language, JSON.stringify(options), onFile));
      if (answer.error !== undefined) {
        throw new Error(answer.error);
      }
      return answer.files;
    },
  };
}
