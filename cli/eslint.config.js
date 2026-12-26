import oclif from 'eslint-config-oclif';
import prettier from 'eslint-config-prettier';

export default [
  { ignores: ['dist/**', 'dist-test/**'] },
  ...oclif,
  prettier,
  // Files are written and languages generated one after the other on purpose.
  { rules: { 'no-await-in-loop': 'off' } },
  // The tests run with node:test, not Mocha, and are not shipped.
  {
    files: ['test/**'],
    rules: {
      'mocha/no-global-tests': 'off',
      'mocha/no-top-level-hooks': 'off',
      'n/no-unsupported-features/node-builtins': 'off',
    },
  },
];
