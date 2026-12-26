/**
 * The `.openapi-generator-ignore` file, matched as OpenAPI Generator matches it: a pattern is a glob over the whole
 * path relative to the output folder, `*` stops at `/` and `**` does not, a trailing `/` names a folder, and `!`
 * takes a file back unless its folder is excluded.
 */
interface Rule {
  folder: boolean;
  negated: boolean;
  pattern: RegExp;
}

function toRegExp(glob: string): string {
  let out = '';
  let braces = 0;
  for (let at = 0; at < glob.length; at++) {
    const char = glob[at];
    if (char === '*' && glob[at + 1] === '*') {
      out += '.*';
      at++;
    } else
      switch (char) {
        case '*': {
          out += '[^/]*';
          break;
        }

        case ',': {
          out += braces > 0 ? '|' : ',';
          break;
        }

        case '?': {
          out += '[^/]';
          break;
        }

        case '[': {
          const end = glob.indexOf(']', at + 1);
          if (end === -1) out += String.raw`\[`;
          else {
            out += `[${glob
              .slice(at + 1, end)
              .replace(/^!/, '^')
              .replaceAll('\\', '\\\\')}]`;
            at = end;
          }

          break;
        }

        case '\\': {
          out += `\\${glob[++at] ?? '\\'}`;
          break;
        }

        case '{': {
          braces++;
          out += '(?:';
          break;
        }

        case '}': {
          if (braces > 0) {
            braces--;
            out += ')';
          } else out += String.raw`\}`;

          break;
        }

        default: {
          out += char.replace(/[$()+.^|\]]/, String.raw`\$&`);
        }
      }
  }

  return out;
}

function parseRule(line: string): Rule | undefined {
  let glob = line.trim();
  if (glob === '' || glob.startsWith('#')) return undefined;
  const negated = glob.startsWith('!');
  if (negated) glob = glob.slice(1);
  const folder = glob.endsWith('/');
  glob = glob.replace(/^\/+/, '').replace(/\/+$/, '');
  if (glob === '') return undefined;
  try {
    return { folder, negated, pattern: new RegExp(`^${toRegExp(glob)}${folder ? '(?:/.*)?' : ''}$`) };
  } catch {
    return undefined; // OpenAPI Generator passes over a pattern it cannot read
  }
}

/** Returns a test for the paths, with `/` between their parts, that the ignore file keeps from being written. */
export function ignores(content: string): (path: string) => boolean {
  const rules = content.split(/\r?\n/).flatMap((line) => parseRule(line) ?? []);
  return (path) => {
    const matching = rules.filter((rule) => rule.pattern.test(path));
    const excluded = matching.filter((rule) => !rule.negated);
    if (excluded.length === 0) return false;
    const byFolder = excluded.some((rule) => rule.folder);
    return !matching.some((rule) => rule.negated && (rule.folder || !byFolder));
  };
}
