/** The flags of the JVM command line that set one client option each, by flag name. */
export const NAMED_OPTIONS = {
  'api-name-suffix': 'apiNameSuffix',
  'api-package': 'apiPackage',
  'artifact-id': 'artifactId',
  'artifact-version': 'artifactVersion',
  'git-host': 'gitHost',
  'git-repo-id': 'gitRepoId',
  'git-user-id': 'gitUserId',
  'group-id': 'groupId',
  'http-user-agent': 'httpUserAgent',
  'invoker-package': 'invokerPackage',
  'model-name-prefix': 'modelNamePrefix',
  'model-name-suffix': 'modelNameSuffix',
  'model-package': 'modelPackage',
  'package-name': 'packageName',
  'release-note': 'releaseNote',
} as const;

/** Keys of a configuration file of the JVM command line that are arguments of the run, not client options. */
const RUN_KEYS = new Set(['auth', 'generatorName', 'inputSpec', 'library', 'outputDir', 'templateDir']);

/** Splits at the commas that are not between double quotes, as the JVM command line does. */
export function splitList(input: string): string[] {
  return input.split(/,(?=(?:[^"]*"[^"]*")*[^"]*$)/).filter((part) => part !== '');
}

/** Reads `name=value,name=value` lists. A name without `=` has an empty value. */
export function parsePairs(lists: readonly string[]): Record<string, string> {
  const pairs: Array<[string, string]> = [];
  for (const entry of lists.flatMap((list) => splitList(list))) {
    const at = entry.indexOf('=');
    if (at === 0) throw new Error(`'${entry}' has no name before '='`);
    pairs.push(at < 0 ? [entry, ''] : [entry.slice(0, at), entry.slice(at + 1)]);
  }

  return Object.fromEntries(pairs);
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function asText(value: unknown): string {
  return typeof value === 'string' ? value : JSON.stringify(value);
}

/** Reads the client options of a JSON configuration file, flat or under `additionalProperties`. */
export function parseConfig(text: string): Record<string, string> {
  const parsed: unknown = JSON.parse(text);
  if (!isObject(parsed)) throw new Error('it must hold a JSON object');
  const { additionalProperties = {}, openapiNormalizer, ...flat } = parsed;
  if (!isObject(additionalProperties)) throw new Error('additionalProperties must be an object');
  const options: Record<string, string> = {};
  for (const [name, value] of Object.entries({ ...additionalProperties, ...flat })) {
    if (RUN_KEYS.has(name)) throw new Error(`'${name}' is not supported in a configuration file`);
    options[name] = asText(value);
  }

  if (openapiNormalizer !== undefined) {
    options.openapiNormalizer = isObject(openapiNormalizer)
      ? Object.entries(openapiNormalizer)
          .map(([rule, value]) => `${rule}=${asText(value)}`)
          .join(',')
      : asText(openapiNormalizer);
  }

  return options;
}
