const HERE = new URL('./', import.meta.url).href;

/**
 * Loads the generator. In a browser it runs in a Web Worker, so the page stays responsive; in Node.js it runs in the
 * calling thread.
 *
 * @param {import('./index.d.ts').LoadOptions} [options]
 * @returns {Promise<import('./index.d.ts').Generator>}
 */
export async function loadGenerator({ baseUrl = HERE, onDownload = () => {} } = {}) {
  return typeof Worker === 'undefined' || typeof document === 'undefined'
    ? loadHere(baseUrl)
    : loadInWorker(new URL(baseUrl, document.baseURI).href, onDownload);
}

function closedError() {
  return new DOMException('The generator was closed', 'AbortError');
}

function loadInWorker(base, onDownload) {
  const worker = new Worker(new URL('worker.js', base));
  // The runs are answered in the order they were asked for.
  const runs = [];
  let closed = false;
  return new Promise((resolve, reject) => {
    let ready = false;
    const fail = (message) => {
      const error = new Error(message);
      if (!ready) {
        worker.terminate();
        reject(error);
        return;
      }
      runs.shift()?.reject(error);
    };
    worker.onerror = (event) => fail(event.message || `Cannot load the worker from ${base}`);
    worker.onmessage = ({ data }) => {
      switch (data.type) {
        case 'download':
          onDownload(data.loaded, data.total);
          break;
        case 'ready':
          ready = true;
          resolve({
            languages: data.languages,
            generate: (text, language, options = {}, { onProgress = () => {} } = {}) =>
              new Promise((done, failed) => {
                if (closed) {
                  throw closedError();
                }
                // First, because it throws for a value that cannot be sent, and such a run gets no answer.
                worker.postMessage({ document: text, language, options });
                runs.push({ resolve: done, reject: failed, onProgress });
              }),
            close() {
              closed = true;
              worker.terminate();
              for (const run of runs.splice(0)) {
                run.reject(closedError());
              }
            },
          });
          break;
        case 'progress':
          runs[0]?.onProgress({ count: data.count, path: data.path });
          break;
        case 'done':
          runs.shift()?.resolve(data.files);
          break;
        default:
          fail(data.message);
      }
    };
    worker.postMessage({ base });
  });
}

async function loadHere(base) {
  const [{ readFile }, { runInThisContext }] = await Promise.all([import('node:fs/promises'), import('node:vm')]);
  for (const script of ['generator.js', 'engine.js']) {
    const url = new URL(script, base);
    runInThisContext(await readFile(url, 'utf8'), { filename: url.href });
  }
  const module = new Blob([await readFile(new URL('generator.js.wasm', base))]);
  const generator = await globalThis.openapiGeneratorStart(module);
  return {
    languages: generator.languages,
    async generate(text, language, options = {}, { onProgress = () => {} } = {}) {
      let count = 0;
      return generator.generate(text, language, options, (path) => onProgress({ count: (count += 1), path }));
    },
    close() {},
  };
}
