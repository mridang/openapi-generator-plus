import { Flags } from '@oclif/core';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';

import { BaseCommand, GENERATION, USAGE } from '../lib/base.js';
import { languageOf, withGenerator } from '../lib/generator.js';
import { readSpec } from '../lib/input.js';
import { NAMED_OPTIONS, parseConfig, parsePairs, splitList } from '../lib/options.js';
import { writeFiles, type WriteResult } from '../lib/write.js';

const named = Object.fromEntries(
  Object.entries(NAMED_OPTIONS).map(([flag, option]) => [
    flag,
    Flags.string({ description: `Sets the client option ${option}`, helpGroup: 'CLIENT OPTION' }),
  ]),
) as Record<keyof typeof NAMED_OPTIONS, ReturnType<typeof Flags.string>>;

const message = (error: unknown) => (error instanceof Error ? error.message : String(error));

export default class Generate extends BaseCommand {
  static override description =
    'Generate an API client from an OpenAPI document. The files are not formatted or linted.';
  static override examples = [
    '<%= config.bin %> generate -i openapi.json -g python -o client',
    '<%= config.bin %> generate -i https://example.com/openapi.yaml -g go,java -o clients',
    'cat openapi.yaml | <%= config.bin %> generate -i - -g node -o client -p clientClassName=Petstore',
  ];
  static override flags = {
    'additional-properties': Flags.string({
      aliases: ['additional-property'],
      char: 'p',
      description: 'Client options as name=value, separated by commas',
      multiple: true,
      multipleNonGreedy: true,
    }),
    config: Flags.string({
      char: 'c',
      description: 'A JSON file of client options, as <file> for all languages or <language>=<file>',
      multiple: true,
      multipleNonGreedy: true,
    }),
    'dry-run': Flags.boolean({ description: 'List the files without writing them' }),
    force: Flags.boolean({ char: 'f', description: 'Replace files that exist' }),
    'generator-name': Flags.string({
      char: 'g',
      description: 'The language, or several separated by commas (see "list")',
      required: true,
    }),
    'ignore-file-override': Flags.string({
      description: 'An ignore file to use in place of the one in the output',
    }),
    'input-spec': Flags.string({
      char: 'i',
      description: 'The OpenAPI document: a file, a URL, or - for stdin',
      required: true,
    }),
    'openapi-normalizer': Flags.string({
      description: 'Rules that change the document, as RULE=value, separated by commas',
      multiple: true,
      multipleNonGreedy: true,
    }),
    output: Flags.string({ char: 'o', description: 'The folder to write to [default: .]' }),
    quiet: Flags.boolean({ char: 'q', description: 'Do not list the files' }),
    'skip-overwrite': Flags.boolean({
      char: 's',
      description: 'Keep files that exist (the default)',
      exclusive: ['force'],
    }),
    'skip-validate-spec': Flags.boolean({ description: 'Continue when the document has mistakes' }),
    ...named,
  };

  async run(): Promise<void> {
    const { flags } = await this.parse(Generate);
    const names = splitList(flags['generator-name']).map((name) => name.trim());
    if (names.length === 0) this.fail('No language is named', USAGE);
    if (new Set(names.map((name) => languageOf(name))).size !== names.length) {
      this.fail('A language is named twice', USAGE);
    }

    if (names.length > 1 && !flags.output) {
      this.fail('The output folder (-o) is needed: it is the parent of one folder per language', USAGE);
    }

    const shared: Record<string, string> = {};
    const own = new Map<string, Record<string, string>>();
    for (const entry of flags.config ?? []) {
      const at = entry.indexOf('=');
      const language = at > 0 && names.includes(entry.slice(0, at)) ? entry.slice(0, at) : undefined;
      const file = language ? entry.slice(at + 1) : entry;
      try {
        const options = parseConfig(await readFile(file, 'utf8'));
        if (language) own.set(language, options);
        else Object.assign(shared, options);
      } catch (error) {
        this.fail(`Cannot read the configuration file ${file}: ${message(error)}`, USAGE);
      }
    }

    const overrides = this.overrides(flags);
    let spec = '';
    try {
      spec = await readSpec(flags['input-spec']);
    } catch (error) {
      this.fail(`Cannot read ${flags['input-spec']}: ${message(error)}`, USAGE);
    }

    try {
      await withGenerator(async (generator) => {
        const unknown = names.find((name) => !generator.languages.includes(languageOf(name)));
        if (unknown !== undefined) {
          this.fail(
            `Unknown language '${unknown}', it must be one of ${generator.languages.join(', ')} (see "kaminoid list")`,
            USAGE,
          );
        }

        for (const name of names) {
          const output = names.length > 1 ? join(flags.output!, name) : (flags.output ?? '.');
          const options = { ...shared, ...own.get(name), ...overrides };
          const files = await generator.generate(spec, languageOf(name), options);
          const result = await writeFiles(output, files, {
            dryRun: flags['dry-run'],
            force: flags.force,
            ignoreFile: flags['ignore-file-override'],
          });
          this.report(output, result, flags.quiet);
        }
      });
    } catch (error) {
      // An error this command raised already has its exit status.
      if ((error as { oclif?: unknown }).oclif !== undefined) throw error;
      this.fail(message(error), GENERATION);
    }
  }

  private fail(text: string, exit: number): never {
    this.error(text, { exit });
  }

  /** The options given on the command line; a flag of its own wins over the same name in -p. */
  private overrides(flags: Record<string, unknown>): Record<string, string> {
    let options: Record<string, string> = {};
    try {
      options = parsePairs((flags['additional-properties'] as string[] | undefined) ?? []);
    } catch (error) {
      this.fail(message(error), USAGE);
    }

    for (const [flag, option] of Object.entries(NAMED_OPTIONS)) {
      const value = flags[flag];
      if (typeof value === 'string') options[option] = value;
    }

    const rules = flags['openapi-normalizer'] as string[] | undefined;
    if (rules) options.openapiNormalizer = rules.join(',');
    if (flags['skip-validate-spec']) options.validateSpec = 'false';
    return options;
  }

  private report(output: string, { ignored, skipped, written }: WriteResult, quiet: boolean): void {
    if (!quiet) for (const name of written) this.log(join(output, name));
    for (const name of skipped) this.logToStderr(`Kept ${join(output, name)}: it exists (use --force)`);
    if (!quiet) {
      for (const name of ignored) this.logToStderr(`Kept ${join(output, name)}: the ignore file names it`);
    }
  }
}
