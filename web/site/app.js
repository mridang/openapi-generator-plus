import { loadGenerator } from './engine/index.js';
import { zip } from './zip.js';

const $ = (id) => document.getElementById(id);
const megabytes = (bytes) => `${(bytes / 1e6).toFixed(1)} MB`;

let generator;
let files = {};
let language = '';

function say(text) {
  $('status').textContent = text;
}

function fail(what, error) {
  say(what);
  $('error').textContent = error.message;
  $('error').hidden = false;
}

function busy(running) {
  $('progress').hidden = !running;
  $('cancel').hidden = !running || generator === undefined;
  $('generate').disabled = running || generator === undefined;
}

async function load() {
  busy(true);
  $('bar').removeAttribute('value');
  say('Loading the generator');
  try {
    const started = performance.now();
    generator = await loadGenerator({
      onDownload(loaded, total) {
        say(`Loading the generator: ${megabytes(loaded)}${total ? ` of ${megabytes(total)}` : ''}`);
        if (total) {
          $('bar').max = total;
          $('bar').value = loaded;
        }
      },
    });
    const chosen = $('language').value;
    $('language').replaceChildren(...generator.languages.map((name) => new Option(name, name)));
    $('language').value = chosen || 'java';
    say(`Ready. The generator loaded in ${((performance.now() - started) / 1000).toFixed(1)} s.`);
  } catch (error) {
    fail('The generator did not load.', error);
  }
  busy(false);
}

function options() {
  const chosen = {};
  for (const row of document.querySelectorAll('.options-row')) {
    const [name, value] = row.querySelectorAll('input');
    if (name.value.trim()) {
      chosen[name.value.trim()] = value.value;
    }
  }
  chosen.validateSpec = String($('validate').checked);
  return chosen;
}

function addOption(name = '', value = '') {
  const row = document.createElement('div');
  row.className = 'options-row';
  const fields = [
    ['Option name', name],
    ['Option value', value],
  ].map(([label, text]) => {
    const input = document.createElement('input');
    input.setAttribute('aria-label', label);
    input.placeholder = label;
    input.spellcheck = false;
    input.value = text;
    return input;
  });
  const remove = document.createElement('button');
  remove.type = 'button';
  remove.textContent = 'Remove';
  remove.addEventListener('click', () => row.remove());
  row.append(...fields, remove);
  $('options').append(row);
  return fields[0];
}

async function generate() {
  const text = $('document').value;
  $('error').hidden = true;
  if (!text.trim()) {
    fail('There is nothing to generate.', new Error('Paste an OpenAPI document or open a file first.'));
    return;
  }
  busy(true);
  $('bar').removeAttribute('value');
  const chosen = $('language').value;
  const started = performance.now();
  const seconds = () => ((performance.now() - started) / 1000).toFixed(1);
  let stage = 'reading the document and working out the models';
  const show = () => say(`Generating ${chosen}, ${seconds()} s: ${stage}`);
  const clock = setInterval(show, 100);
  try {
    files = await generator.generate(text, chosen, options(), {
      onProgress({ count, path }) {
        stage = `${count} files written, ${path}`;
      },
    });
    language = chosen;
    say(`Generated ${chosen} in ${seconds()} s.`);
    showFiles();
  } catch (error) {
    if (error.name === 'AbortError') {
      return; // The cancel button is loading the next generator, which shows its own progress.
    }
    fail(`The ${chosen} SDK was not generated.`, error);
  } finally {
    clearInterval(clock);
  }
  busy(false);
}

function showFiles() {
  const paths = Object.keys(files);
  $('summary').textContent = `${language}: ${paths.length} files`;
  const root = { folders: new Map(), files: [] };
  for (const path of paths) {
    const parts = path.split('/');
    const name = parts.pop();
    let folder = root;
    for (const part of parts) {
      if (!folder.folders.has(part)) {
        folder.folders.set(part, { folders: new Map(), files: [] });
      }
      folder = folder.folders.get(part);
    }
    folder.files.push({ name, path });
  }
  $('tree').replaceChildren(...entries(root));
  $('result').hidden = false;
  open(paths.find((path) => path === 'README.md') ?? paths[0]);
}

// A folder is filled when it is first opened, because a large SDK has thousands of files.
function entries(folder) {
  const folders = [...folder.folders].map(([name, content]) => {
    const details = document.createElement('details');
    const summary = document.createElement('summary');
    summary.textContent = name;
    details.append(summary);
    details.addEventListener('toggle', () => details.append(...entries(content)), { once: true });
    return details;
  });
  const leaves = folder.files.map(({ name, path }) => {
    const button = document.createElement('button');
    button.type = 'button';
    button.textContent = name;
    button.dataset.path = path;
    button.addEventListener('click', () => open(path));
    return button;
  });
  return [...folders, ...leaves];
}

function open(path) {
  $('path').textContent = path;
  $('content').textContent = files[path];
  $('content').parentElement.scrollTo(0, 0);
  for (const button of $('tree').querySelectorAll('button')) {
    button.setAttribute('aria-current', String(button.dataset.path === path));
  }
}

$('form').addEventListener('submit', (event) => {
  event.preventDefault();
  generate();
});

// A run cannot be stopped from outside, so the worker is ended and a new one is loaded from the cache.
$('cancel').addEventListener('click', () => {
  const old = generator;
  generator = undefined;
  old.close();
  load();
});

$('add-option').addEventListener('click', () => addOption().focus());

$('file').addEventListener('change', async ({ target }) => {
  const [file] = target.files;
  if (file) {
    $('document').value = await file.text();
    $('source').textContent = `${file.name}, ${megabytes(file.size)}`;
  }
  target.value = '';
});

$('example').addEventListener('click', async () => {
  $('document').value = await (await fetch('example.yaml')).text();
  $('source').textContent = 'example.yaml';
});

$('download').addEventListener('click', async () => {
  $('download').disabled = true;
  try {
    const link = document.createElement('a');
    link.href = URL.createObjectURL(await zip(files, `${language}-sdk`));
    link.download = `${language}-sdk.zip`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 60_000);
  } catch (error) {
    fail('The zip archive was not made.', error);
  }
  $('download').disabled = false;
});

/**
 * Starts the service worker, which keeps every file of the page, so the next visit needs no network. It has to be in
 * charge before the generator is loaded: then it keeps the module while the page reads it, in one download. The page
 * works without it too, for example where the browser forbids one.
 */
async function keepOffline() {
  const workers = navigator.serviceWorker;
  if (!workers || workers.controller) {
    workers?.register('offline.js');
    return;
  }
  const inCharge = new Promise((resolve) => workers.addEventListener('controllerchange', resolve, { once: true }));
  const patience = new Promise((resolve) => setTimeout(resolve, 5000));
  try {
    await workers.register('offline.js');
    await Promise.race([inCharge, patience]);
  } catch {
    // Only the offline use is lost.
  }
}

await keepOffline();
await load();
