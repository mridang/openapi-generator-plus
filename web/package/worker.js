// The Web Worker of the generator. It gets { base } first and then one { document, language, options } per run.

let starting;

async function start(base) {
  importScripts(new URL('generator.js', base).href, new URL('engine.js', base).href);
  const module = await openapiGeneratorDownload(new URL('generator.js.wasm', base).href, (loaded, total) =>
    postMessage({ type: 'download', loaded, total }),
  );
  const generator = await openapiGeneratorStart(module);
  postMessage({ type: 'ready', languages: generator.languages });
  return generator;
}

onmessage = async ({ data }) => {
  try {
    if (data.base !== undefined) {
      starting = start(data.base);
      await starting;
      return;
    }
    const generator = await starting;
    let last = 0;
    let count = 0;
    const files = generator.generate(data.document, data.language, data.options, (path) => {
      count += 1;
      // A message for every file would keep the page busy with a large document.
      if (performance.now() - last > 50) {
        last = performance.now();
        postMessage({ type: 'progress', count, path });
      }
    });
    postMessage({ type: 'done', files });
  } catch (error) {
    postMessage({ type: 'failed', message: String(error?.message ?? error) });
  }
};
