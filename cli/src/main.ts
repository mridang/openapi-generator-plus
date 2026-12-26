import { flush, handle, run } from '@oclif/core';

/** Runs the command line. A command that does not exist is a usage error, which exits with 1 and not 2. */
export async function main(argv: string[], root: string): Promise<void> {
  try {
    await run(argv, root);
    await flush();
  } catch (error) {
    const failure = error as Error & { oclif?: { exit?: number } };
    if (/^command .+ not found$/i.test(failure.message) && failure.oclif) failure.oclif.exit = 1;
    await handle(failure);
  }
}
