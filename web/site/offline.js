// Keeps the page usable without a network. The small files are stored when this starts. The module of the generator is
// stored when the page first reads it, so a first visit downloads it once. The build writes the list of files and a name
// that changes with the content of the site.
const CACHE = 'opigen-@VERSION@';
const FILES = [/* @FILES@ */];
const MODULE = 'engine/generator.js.wasm';

// The files of two releases do not work together, so none may come from the HTTP cache, which can hold older ones.
const fresh = (file) => new Request(file, { cache: 'reload' });

async function others() {
  return (await caches.keys()).filter((name) => name.startsWith('opigen-') && name !== CACHE);
}

async function install() {
  const cache = await caches.open(CACHE);
  await cache.addAll(FILES.map(fresh));
  if ((await others()).length === 0) {
    await self.skipWaiting();
    return;
  }
  // A new release. The open pages go on with the old one, and it is deleted when they are closed, so everything the
  // new one needs is stored before that.
  await cache.add(fresh(MODULE));
}

async function activate() {
  await Promise.all((await others()).map((name) => caches.delete(name)));
  await self.clients.claim();
}

async function answer(event) {
  const cache = await caches.open(CACHE);
  const kept = await cache.match(event.request, { ignoreSearch: true });
  if (kept) {
    return kept;
  }
  const response = await fetch(event.request, { cache: 'no-cache' });
  if (response.status === 200) {
    event.waitUntil(cache.put(event.request, response.clone()));
  }
  return response;
}

self.addEventListener('install', (event) => event.waitUntil(install()));

self.addEventListener('activate', (event) => event.waitUntil(activate()));

self.addEventListener('fetch', (event) => {
  if (event.request.method === 'GET' && new URL(event.request.url).origin === location.origin) {
    event.respondWith(answer(event));
  }
});
