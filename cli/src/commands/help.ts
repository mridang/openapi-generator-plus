import { Args, loadHelpClass } from '@oclif/core';

import { BaseCommand } from '../lib/base.js';

/** `kaminoid help`, written here so that the package needs no plugin for it. */
export default class HelpCommand extends BaseCommand {
  static override args = { command: Args.string({ description: 'The command to explain' }) };
  static override description = 'Show help for kaminoid or one of its commands';

  async run(): Promise<void> {
    const { args } = await this.parse(HelpCommand);
    if (args.command && !this.config.findCommand(args.command)) {
      this.error(`Unknown command '${args.command}'`, { exit: 1 });
    }

    const Help = await loadHelpClass(this.config);
    await new Help(this.config).showHelp(args.command ? [args.command] : []);
  }
}
