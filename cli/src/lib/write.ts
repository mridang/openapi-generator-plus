import { lstat, mkdir, readFile, realpath, writeFile } from 'node:fs/promises';
import { dirname, isAbsolute, join, relative, resolve, sep } from 'node:path';

import { ignores } from './ignore.js';

export const IGNORE_FILE = '.openapi-generator-ignore';

export interface WriteOptions {
  dryRun?: boolean;
  force?: boolean;
  /** An ignore file to use in place of the one in the output folder. */
  ignoreFile?: string;
}

export interface WriteResult {
  /** Kept because the ignore file names them. */
  ignored: string[];
  /** Kept because they exist and differ, and `force` was not set. */
  skipped: string[];
  /** Written, or with `dryRun`, that would be written. */
  written: string[];
}

async function readIfPresent(path: string): Promise<string | undefined> {
  try {
    return await readFile(path, 'utf8');
  } catch (error) {
    if ((error as NodeJS.ErrnoException).code === 'ENOENT') return undefined;
    throw error;
  }
}

function inside(root: string, path: string): boolean {
  const rest = relative(root, path);
  return rest !== '..' && !rest.startsWith(`..${sep}`) && !isAbsolute(rest);
}

/**
 * The place of a generated file, refused when its name or a link in the folder would take it out of the output
 * folder.
 */
async function target(root: string, realRoot: string | undefined, name: string): Promise<string> {
  const parts = name.split('/');
  if (name.includes('\\') || name.includes('\0') || isAbsolute(name) || /^[a-z]:/i.test(name)) {
    throw new Error(`Refusing to write '${name}': it is not a relative path`);
  }

  if (parts.some((part) => part === '' || part === '.' || part === '..')) {
    throw new Error(`Refusing to write '${name}': it leaves the output folder or is not a plain path`);
  }

  const path = resolve(root, ...parts);
  if (realRoot === undefined) return path;
  // The nearest part that exists decides where the file would really go.
  for (let current = path; current !== root; current = dirname(current)) {
    let link: boolean;
    try {
      link = (await lstat(current)).isSymbolicLink();
    } catch (error) {
      const { code } = error as NodeJS.ErrnoException;
      if (code === 'ENOENT' || code === 'ENOTDIR') continue;
      throw error;
    }

    let real: string | undefined;
    try {
      real = await realpath(current);
    } catch (error) {
      if (!link) throw error;
    }

    if (real === undefined || !inside(realRoot, real)) {
      throw new Error(`Refusing to write '${name}': a link takes it out of the output folder`);
    }

    break;
  }

  return path;
}

/**
 * Writes the generated files into the output folder. Every name is checked before the first file is written. A file
 * that the ignore file names is never written, and the ignore file of the user is never replaced.
 */
export async function writeFiles(
  output: string,
  files: Readonly<Record<string, string>>,
  { dryRun = false, force = false, ignoreFile }: WriteOptions = {},
): Promise<WriteResult> {
  const root = resolve(output);
  let realRoot: string | undefined;
  try {
    realRoot = await realpath(root);
  } catch (error) {
    if ((error as NodeJS.ErrnoException).code !== 'ENOENT') throw error;
  }

  const rules = ignoreFile
    ? await readFile(ignoreFile, 'utf8')
    : await readIfPresent(join(root, IGNORE_FILE));
  const ignored = rules === undefined ? () => false : ignores(rules);
  const names = Object.keys(files).sort();
  const targets: Array<[string, string]> = [];
  for (const name of names) targets.push([name, await target(root, realRoot, name)]);

  const result: WriteResult = { ignored: [], skipped: [], written: [] };
  for (const [name, path] of targets) {
    if (ignored(name)) {
      result.ignored.push(name);
      continue;
    }

    const present = await readIfPresent(path);
    if (present !== undefined && (!force || name === IGNORE_FILE)) {
      if (present !== files[name]) result.skipped.push(name);
      continue;
    }

    if (!dryRun) {
      await mkdir(dirname(path), { recursive: true });
      // 'wx' fails rather than replacing a file that appeared since it was looked for.
      await writeFile(path, files[name], { flag: present === undefined ? 'wx' : 'w' });
    }

    result.written.push(name);
  }

  return result;
}
