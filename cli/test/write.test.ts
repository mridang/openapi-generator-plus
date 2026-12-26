import assert from 'node:assert/strict';
import { mkdir, mkdtemp, readdir, readFile, rm, symlink, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, test } from 'node:test';

import { ignores } from '../src/lib/ignore.js';
import { writeFiles } from '../src/lib/write.js';

const folders: string[] = [];
async function folder() {
  const path = await mkdtemp(join(tmpdir(), 'kaminoid-'));
  folders.push(path);
  return path;
}

after(async () => {
  await Promise.all(folders.map((path) => rm(path, { force: true, recursive: true })));
});

test('creates folders and keeps files that exist unless forced', async () => {
  const out = join(await folder(), 'client');
  const files = { 'a.txt': 'new', 'deep/er/b.txt': 'b' };
  assert.deepEqual((await writeFiles(out, files)).written, ['a.txt', 'deep/er/b.txt']);
  await writeFile(join(out, 'a.txt'), 'mine');
  const again = await writeFiles(out, files);
  assert.deepEqual([again.written, again.skipped], [[], ['a.txt']]);
  assert.equal(await readFile(join(out, 'a.txt'), 'utf8'), 'mine');
  assert.deepEqual((await writeFiles(out, files, { force: true })).written, ['a.txt', 'deep/er/b.txt']);
  assert.equal(await readFile(join(out, 'a.txt'), 'utf8'), 'new');
});

test('never writes what the ignore file names, even when forced', async () => {
  const out = await folder();
  await writeFile(join(out, '.openapi-generator-ignore'), 'a.txt\n');
  const result = await writeFiles(
    out,
    { '.openapi-generator-ignore': 'theirs', 'a.txt': 'new' },
    { force: true },
  );
  assert.deepEqual([result.written, result.ignored], [[], ['a.txt']]);
  assert.equal(await readFile(join(out, '.openapi-generator-ignore'), 'utf8'), 'a.txt\n');
});

test('writes nothing when one name leaves the output folder', async () => {
  for (const name of ['../x', 'a/../../x', '/etc/x', String.raw`a\..\x`, 'C:/x', 'a//b', '']) {
    const out = await folder();
    await assert.rejects(writeFiles(out, { '0.txt': 'ok', [name]: 'bad' }), /Refusing/, name);
    assert.deepEqual(await readdir(out), [], name);
  }
});

test('does not follow a link out of the output folder', async () => {
  const out = await folder();
  const outside = await folder();
  await mkdir(join(out, 'ok'));
  await symlink(outside, join(out, 'dir'));
  await symlink(join(outside, 'missing'), join(out, 'dangling'));
  await assert.rejects(writeFiles(out, { 'dir/x': 'bad' }, { force: true }), /link/);
  await assert.rejects(writeFiles(out, { dangling: 'bad' }, { force: true }), /link/);
  assert.deepEqual(await readdir(outside), []);
});

test('dry run writes nothing', async () => {
  const out = join(await folder(), 'none');
  assert.deepEqual((await writeFiles(out, { a: '1' }, { dryRun: true })).written, ['a']);
  await assert.rejects(readdir(out), /ENOENT/);
});

test('matches ignore patterns as OpenAPI Generator does', () => {
  const cases: Array<[string, string, boolean]> = [
    ['README.md', 'README.md', true],
    ['README.md', 'docs/README.md', false],
    ['**/README.md', 'docs/README.md', true],
    ['docs/*.md', 'docs/a.md', true],
    ['docs/*.md', 'docs/x/a.md', false],
    ['docs/**', 'docs/x/a.md', true],
    ['docs/', 'docs/x/a.md', true],
    ['/build.gradle', 'build.gradle', true],
    ['*.{yml,yaml}', 'a.yaml', true],
    ['# README.md', 'README.md', false],
    ['*.md\n!README.md', 'README.md', false],
    ['docs/\n!docs/a.md', 'docs/a.md', true],
    ['a.b', 'axb', false],
  ];
  for (const [rules, path, expected] of cases)
    assert.equal(ignores(rules)(path), expected, `${rules} ${path}`);
});
