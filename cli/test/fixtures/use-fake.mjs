// Preloaded with `node --import`: resolves the WebAssembly package to the fake. No code of the command line knows it.
import { register } from 'node:module';

const fake = new URL('fake-generator.mjs', import.meta.url).href;
const hook = `export async function resolve(specifier, context, next) {
  return specifier === '@mridang/kaminoid' ? { url: ${JSON.stringify(fake)}, shortCircuit: true } : next(specifier, context);
}`;

register(`data:text/javascript,${encodeURIComponent(hook)}`);
