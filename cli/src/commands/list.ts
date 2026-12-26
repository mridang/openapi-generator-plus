import { BaseCommand, GENERATION } from '../lib/base.js';
import { withGenerator } from '../lib/generator.js';

export default class List extends BaseCommand {
  static override description = 'List the languages a client can be generated in';

  async run(): Promise<void> {
    await this.parse(List);
    let languages: readonly string[] = [];
    try {
      languages = await withGenerator(async (generator) => generator.languages);
    } catch (error) {
      this.error(error instanceof Error ? error.message : String(error), { exit: GENERATION });
    }

    for (const language of languages) this.log(language);
  }
}
