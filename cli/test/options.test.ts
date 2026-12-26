import assert from 'node:assert/strict';
import { test } from 'node:test';

import { parseConfig, parsePairs } from '../src/lib/options.js';

test('reads comma separated pairs from repeated flags', () => {
  assert.deepEqual(parsePairs(['a=1,b=x=y', 'c', 'a=2']), { a: '2', b: 'x=y', c: '' });
});

test('does not split between double quotes', () => {
  assert.deepEqual(parsePairs(['o={"a":"1,2"}']), { o: '{"a":"1,2"}' });
});

test('refuses a pair without a name', () => {
  assert.throws(() => parsePairs(['=1']), /no name/);
});

test('reads flat and nested options of a configuration file', () => {
  const config = '{"packageName":"p","generateExamples":true,"additionalProperties":{"errorPrefix":"E"}}';
  assert.deepEqual(parseConfig(config), { errorPrefix: 'E', generateExamples: 'true', packageName: 'p' });
  assert.deepEqual(parseConfig('{"openapiNormalizer":{"A":"1","B":true}}'), {
    openapiNormalizer: 'A=1,B=true',
  });
});

test('refuses a configuration file that names the run', () => {
  assert.throws(() => parseConfig('{"inputSpec":"x"}'), /not supported/);
  assert.throws(() => parseConfig('[]'), /object/);
});
