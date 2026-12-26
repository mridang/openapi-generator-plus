import type { Generator } from '@mridang/kaminoid';

/** Runs a step of the module with whatever it prints sent to stderr, because stdout is the list of the files. */
async function quietly<T>(step: () => Promise<T>): Promise<T> {
  const { debug, info, log } = console;
  const toStderr = (...args: unknown[]) => console.error(...args);
  Object.assign(console, { debug: toStderr, info: toStderr, log: toStderr });
  try {
    return await step();
  } finally {
    Object.assign(console, { debug, info, log });
  }
}

/** Loads the WebAssembly generator and runs `use` with it. */
export async function withGenerator<T>(use: (generator: Generator) => Promise<T>): Promise<T> {
  const loaded = await quietly(async () => {
    const { loadGenerator } = await import('@mridang/kaminoid');
    return loadGenerator();
  });
  try {
    return await use({
      close: () => loaded.close(),
      generate: (document, language, options) => quietly(() => loaded.generate(document, language, options)),
      languages: loaded.languages,
    });
  } finally {
    loaded.close();
  }
}

/** The name the generator knows: the JVM command line calls the generator of Python `python-plus`. */
export function languageOf(name: string): string {
  return name.replace(/-plus$/, '');
}
