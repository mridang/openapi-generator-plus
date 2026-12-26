import { readFile } from 'node:fs/promises';
import { text } from 'node:stream/consumers';

/** Reads the document from a file, from an http or https URL, or from stdin when the source is `-`. */
export async function readSpec(
  source: string,
  stdin: NodeJS.ReadableStream = process.stdin,
): Promise<string> {
  if (source === '-') return text(stdin);
  if (!/^https?:\/\//i.test(source)) return readFile(source, 'utf8');
  const response = await fetch(source);
  if (!response.ok) throw new Error(`${response.status} ${response.statusText}`);
  return response.text();
}
