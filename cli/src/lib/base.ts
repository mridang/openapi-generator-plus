import { Command } from '@oclif/core';

/** The exit status of wrong arguments. */
export const USAGE = 1;
/** The exit status of a document that cannot be generated. */
export const GENERATION = 2;

export abstract class BaseCommand extends Command {
  /** oclif exits with 2 for arguments it cannot parse; here that is a usage error. */
  protected override async catch(
    error: Error & { oclif?: { exit?: number }; parse?: unknown },
  ): Promise<void> {
    if (error.parse !== undefined && error.oclif) error.oclif.exit = USAGE;
    await super.catch(error);
  }
}
