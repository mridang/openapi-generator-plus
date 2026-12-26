import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, test } from 'node:test';
import { fileURLToPath } from 'node:url';

// The tests run from dist-test/test, and the command line under test is the built one.
const root = fileURLToPath(new URL('../..', import.meta.url));
const work = mkdtempSync(join(tmpdir(), 'kaminoid-cli-'));
writeFileSync(join(work, 'spec.json'), '{}');
writeFileSync(join(work, 'bad.json'), 'fail');
writeFileSync(join(work, 'config.json'), '{"packageName":"from-config","errorPrefix":"E"}');

after(() => rmSync(work, { force: true, recursive: true }));

function kaminoid(args: string[], input?: string) {
  const fake = new URL('../../test/fixtures/use-fake.mjs', import.meta.url).href;
  return spawnSync(process.execPath, ['--import', fake, join(root, 'bin/run.js'), ...args], {
    cwd: work,
    encoding: 'utf8',
    input,
  });
}

const read = (path: string) => readFileSync(join(work, path), 'utf8');

test('generates the files and lists only them on stdout', () => {
  const result = kaminoid([
    'generate',
    '--input-spec',
    'spec.json',
    '--generator-name',
    'python',
    '-o',
    'out',
  ]);
  assert.equal(result.status, 0, result.stderr);
  assert.equal(result.stdout, 'out/README.md\nout/options.json\nout/src/client.txt\n');
});

test('passes options, with flags over -p over the configuration file', () => {
  const result = kaminoid([
    'generate',
    '-i',
    'spec.json',
    '-g',
    'go-plus',
    '-o',
    'opts',
    '-q',
    '-c',
    'config.json',
    '-p',
    'packageName=from-p,a=1',
    '--additional-property',
    'b=2',
    '--package-name',
    'named',
    '--openapi-normalizer',
    'X=1',
    '--skip-validate-spec',
    '--group-id',
    'g',
  ]);
  assert.equal(result.status, 0, result.stderr);
  assert.equal(result.stdout, '');
  assert.deepEqual(JSON.parse(read('opts/options.json')), {
    a: '1',
    b: '2',
    errorPrefix: 'E',
    groupId: 'g',
    openapiNormalizer: 'X=1',
    packageName: 'named',
    validateSpec: 'false',
  });
});

test('reads stdin and writes one folder per language', () => {
  const result = kaminoid(['generate', '-i', '-', '-g', 'go,python-plus', '-o', 'many'], 'piped');
  assert.equal(result.status, 0, result.stderr);
  assert.equal(read('many/go/README.md'), 'go piped\n');
  assert.equal(read('many/python-plus/README.md'), 'python piped\n');
});

test('exits with 1 for wrong usage', () => {
  for (const args of [
    ['generate', '-g', 'go'],
    ['generate', '-i', 'spec.json', '-g', 'cobol'],
    ['generate', '-i', 'absent.json', '-g', 'go'],
    ['generate', '-i', 'spec.json', '-g', 'go,python'],
    ['generate', '-i', 'spec.json', '-g', 'go', '--template-dir', 'x'],
    ['nonsense'],
    ['help', 'nonsense'],
  ]) {
    const result = kaminoid(args);
    assert.equal(result.status, 1, `${args.join(' ')}: ${result.stderr}`);
    assert.equal(result.stdout, '');
  }

  assert.match(kaminoid(['generate', '-i', 'spec.json', '-g', 'cobol']).stderr, /go, python/);
});

test('exits with 2 when generation fails', () => {
  const result = kaminoid(['generate', '-i', 'bad.json', '-g', 'go', '-o', 'bad']);
  assert.equal(result.status, 2);
  assert.match(result.stderr, /cannot be read/);
});

test('lists the languages, the version and the help', () => {
  assert.equal(kaminoid(['list']).stdout, 'go\npython\n');
  assert.match(kaminoid(['--version']).stdout, /^kaminoid\//);
  assert.match(kaminoid(['help']).stdout, /generate/);
  assert.match(kaminoid(['help', 'generate']).stdout, /--input-spec/);
});
