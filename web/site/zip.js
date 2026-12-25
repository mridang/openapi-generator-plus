// Writes a zip archive with what the browser already has: CompressionStream does the deflate.

const TABLE = Uint32Array.from({ length: 256 }, (_, index) => {
  let value = index;
  for (let bit = 0; bit < 8; bit += 1) {
    value = value & 1 ? (value >>> 1) ^ 0xedb88320 : value >>> 1;
  }
  return value >>> 0;
});

export function crc32(bytes) {
  let crc = 0xffffffff;
  for (const byte of bytes) {
    crc = TABLE[(crc ^ byte) & 0xff] ^ (crc >>> 8);
  }
  return (crc ^ 0xffffffff) >>> 0;
}

async function deflate(bytes) {
  const stream = new Blob([bytes]).stream().pipeThrough(new CompressionStream('deflate-raw'));
  return new Uint8Array(await new Response(stream).arrayBuffer());
}

// The fields both headers of an entry share, from the version needed to the length of the extra field.
function common({ name, crc, packed, size }) {
  const view = new DataView(new ArrayBuffer(26));
  view.setUint16(0, 20, true);
  view.setUint16(2, 0x0800, true); // The names are UTF-8.
  view.setUint16(4, 8, true); // Deflate.
  view.setUint16(8, 0x21, true); // 1 January 1980, so the same files always give the same archive.
  view.setUint32(10, crc, true);
  view.setUint32(14, packed.length, true);
  view.setUint32(18, size, true);
  view.setUint16(22, name.length, true);
  return new Uint8Array(view.buffer);
}

function signature(value) {
  return new Uint8Array(new Uint32Array([value]).buffer);
}

/**
 * Packs files into one archive.
 *
 * @param {Record<string, string>} files the text of each file by its path
 * @param {string} root the folder every file goes into
 * @returns {Promise<Blob>} the archive
 */
export async function zip(files, root) {
  const encoder = new TextEncoder();
  const body = [];
  const directory = [];
  let offset = 0;
  let directorySize = 0;
  const names = Object.keys(files);
  if (names.length > 0xffff) {
    throw new Error(`${names.length} files are more than one zip archive can list`);
  }
  for (const path of names) {
    const bytes = encoder.encode(files[path]);
    const entry = {
      name: encoder.encode(`${root}/${path}`),
      crc: crc32(bytes),
      packed: await deflate(bytes),
      size: bytes.length,
    };
    const fields = common(entry);
    body.push(signature(0x04034b50), fields, entry.name, entry.packed);
    const tail = new DataView(new ArrayBuffer(14));
    tail.setUint32(10, offset, true);
    const madeBy = new Uint8Array([20, 0]);
    directory.push(signature(0x02014b50), madeBy, fields, new Uint8Array(tail.buffer), entry.name);
    offset += 4 + fields.length + entry.name.length + entry.packed.length;
    directorySize += 4 + 2 + fields.length + 14 + entry.name.length;
  }
  const end = new DataView(new ArrayBuffer(22));
  end.setUint32(0, 0x06054b50, true);
  end.setUint16(8, names.length, true);
  end.setUint16(10, names.length, true);
  end.setUint32(12, directorySize, true);
  end.setUint32(16, offset, true);
  return new Blob([...body, ...directory, end.buffer], { type: 'application/zip' });
}
