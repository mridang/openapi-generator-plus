import { expect, test } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { mkdtempSync, readdirSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = (path) => fileURLToPath(new URL(path, import.meta.url));
const PETSTORE = here('../../src/spec/resources/specs/petstore/openapi.yaml');
const REFERENCE = here('../../build/wasm/reference');
const LANGUAGES = ['csharp', 'dart', 'elixir', 'go', 'java', 'kotlin', 'node', 'php', 'python', 'ruby', 'rust', 'swift'];

/** What the normal generator wrote for a document in a language, by path. */
function reference(document, language) {
  const root = join(REFERENCE, document, language);
  return Object.fromEntries(
    readdirSync(root, { recursive: true, withFileTypes: true })
      .filter((entry) => entry.isFile())
      .map((entry) => join(entry.parentPath, entry.name))
      .map((file) => [relative(root, file), readFileSync(file, 'utf8')]),
  );
}

async function openPage(page) {
  await page.goto('/');
  await ready(page);
}

/** Waits for the generator to load, or fails at once with the reason the page gives. */
async function ready(page) {
  await expect(page.locator('#status')).toContainText(/Ready|did not load/, { timeout: 120_000 });
  await expect(page.getByRole('alert')).toBeHidden();
  await expect(page.locator('#status')).toContainText('Ready');
}

async function addOption(page, name, value) {
  await page.getByRole('button', { name: 'Add an option' }).click();
  await page.getByLabel('Option name').last().fill(name);
  await page.getByLabel('Option value').last().fill(value);
}

async function generate(page, language) {
  await page.getByLabel('Language').selectOption(language);
  await page.getByRole('button', { name: 'Generate', exact: true }).click();
  await expect(page.locator('#status')).toContainText(`Generated ${language}`, { timeout: 200_000 });
}

test('the page generates the petstore in two languages and lists, shows and packs every file', async ({ page }) => {
  const outside = [];
  page.on('request', (request) => {
    if (!/^(blob:)?http:\/\/localhost:4173\//.test(request.url())) {
      outside.push(request.url());
    }
  });
  await openPage(page);
  await expect(page.locator('#notice')).toContainText('not formatted or linted');
  await expect(page.getByLabel('Language').locator('option')).toHaveText(LANGUAGES);
  await page.locator('#file').setInputFiles(PETSTORE);
  await expect(page.locator('#source')).toContainText('openapi.yaml');
  await page.getByLabel('Refuse a document').uncheck();
  await addOption(page, 'generateTests', 'true');
  await addOption(page, 'generateExamples', 'true');
  for (const language of ['go', 'python']) {
    await generate(page, language);
    const expected = reference('petstore', language);
    await expect(page.locator('#summary')).toHaveText(`${language}: ${Object.keys(expected).length} files`);
    await expect(page.locator('#path')).toHaveText('README.md');
    expect(await page.locator('#content').textContent()).toBe(expected['README.md']);

    const downloading = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download all as zip' }).click();
    const archive = await (await downloading).path();
    const folder = mkdtempSync(join(tmpdir(), 'opigen-'));
    execFileSync('unzip', ['-q', archive, '-d', folder]);
    const packed = readdirSync(join(folder, `${language}-sdk`), { recursive: true, withFileTypes: true })
      .filter((entry) => entry.isFile())
      .map((entry) => relative(join(folder, `${language}-sdk`), join(entry.parentPath, entry.name)));
    expect(packed.sort()).toEqual(Object.keys(expected).sort());
    for (const path of packed) {
      expect(readFileSync(join(folder, `${language}-sdk`, path), 'utf8'), path).toBe(expected[path]);
    }
  }
  await page.locator('#tree summary').filter({ hasText: 'test' }).first().click();
  await expect(page.locator('#tree details[open] > :not(summary)').first()).toBeVisible();
  expect(outside).toEqual([]);
});

test('every language gives the bytes of the normal generator', async ({ page }) => {
  test.setTimeout(900_000);
  await openPage(page);
  const documents = { petstore: PETSTORE, example: here('../site/example.yaml') };
  const runs = Object.keys(documents).flatMap((name) => LANGUAGES.map((language) => [name, language]));
  for (const [name, language] of runs) {
    const files = await page.evaluate(
      async ([text, name]) => {
        const { loadGenerator } = await import('/engine/index.js');
        globalThis.generator ??= await loadGenerator();
        const options = { validateSpec: 'false', generateTests: 'true', generateExamples: 'true' };
        return globalThis.generator.generate(text, name, options);
      },
      [readFileSync(documents[name], 'utf8'), language],
    );
    const expected = reference(name, language);
    expect(Object.keys(files).sort(), `${name} ${language}`).toEqual(Object.keys(expected).sort());
    const different = Object.keys(expected).filter((path) => files[path] !== expected[path]);
    expect(different, `${name} ${language}`).toEqual([]);
  }
});

test('an error names what failed and the page goes on', async ({ page }) => {
  await openPage(page);
  await page.getByRole('button', { name: 'Generate', exact: true }).click();
  await expect(page.getByRole('alert')).toHaveText('Paste an OpenAPI document or open a file first.');

  await page.locator('#document').fill('hello: world');
  await page.getByRole('button', { name: 'Generate', exact: true }).click();
  await expect(page.locator('#status')).toHaveText('The java SDK was not generated.');
  await expect(page.getByRole('alert')).toContainText('attribute hello is unexpected');

  await page.getByRole('button', { name: 'Use the example' }).click();
  await expect(page.locator('#source')).toHaveText('example.yaml');
  await generate(page, 'java');
  await expect(page.getByRole('alert')).toBeHidden();
});

test('a run can be cancelled', async ({ page }) => {
  await openPage(page);
  await page.locator('#file').setInputFiles(PETSTORE);
  await expect(page.locator('#source')).toContainText('openapi.yaml');
  await page.getByLabel('Refuse a document').uncheck();
  await page.getByRole('button', { name: 'Generate', exact: true }).click();
  await page.getByRole('button', { name: 'Cancel' }).click();
  await ready(page);
  await expect(page.locator('#result')).toBeHidden();
  await expect(page.getByRole('button', { name: 'Generate', exact: true })).toBeEnabled();
});

test('the page works without a network after the first visit', async ({ page, context }) => {
  await openPage(page);
  await page.waitForFunction(() => caches.match('engine/generator.js.wasm'));
  await context.setOffline(true);
  await page.reload();
  await ready(page);
  await page.getByRole('button', { name: 'Use the example' }).click();
  await expect(page.locator('#source')).toHaveText('example.yaml');
  await generate(page, 'rust');
});
