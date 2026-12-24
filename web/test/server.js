// Serves a site as GitHub Pages does: compressed, and kept by the browser for ten minutes.
//
//   node test/server.js [folder] [port]
import { createReadStream } from 'node:fs';
import { stat } from 'node:fs/promises';
import { createServer } from 'node:http';
import { extname, join, normalize, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createGzip } from 'node:zlib';

const [, , folder = fileURLToPath(new URL('../../build/wasm/site', import.meta.url)), port = '4173'] = process.argv;
const ROOT = resolve(folder) + sep;
const TYPES = {
  '.css': 'text/css',
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript',
  '.svg': 'image/svg+xml',
  '.wasm': 'application/wasm',
  '.yaml': 'text/yaml',
};

createServer(async (request, response) => {
  const path = decodeURIComponent(new URL(request.url, 'http://localhost').pathname);
  const file = join(ROOT, normalize(path.endsWith('/') ? `${path}index.html` : path));
  try {
    if (!file.startsWith(ROOT) || !(await stat(file)).isFile()) {
      throw new Error('not a file');
    }
  } catch {
    response.writeHead(404).end();
    return;
  }
  response.writeHead(200, {
    'content-type': TYPES[extname(file)] ?? 'application/octet-stream',
    'content-encoding': 'gzip',
    'cache-control': 'max-age=600',
  });
  createReadStream(file).pipe(createGzip({ level: 1 })).pipe(response);
}).listen(Number(port));
