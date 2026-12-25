import { SerializationException } from "../../errors/serialization-exception.js";

import type { ResponseHeaders } from "../../response-headers.js";

/**
 * The headers the success response of the headMemo operation declares,
 * read in their declared types. An absent header leaves its field undefined.
 */
export class HeadMemoResponseHeaders {
  /** The revision of the memo
   * # A line that starts with a hash mark, which a comment reads as a marker.
   * A line that closes *\/ early, and one that holds """ triple quotes. */
  readonly xRevision: number | undefined;

  private constructor(headers: ResponseHeaders) {
    this.xRevision = readHeader(headers, "X-Revision", (value) =>
      parseIntegerHeader("X-Revision", "integer", value),
    );
  }

  /**
   * Reads the declared headers from a response's headers, matching each name
   * without regard to case. A declared list takes every line and splits
   * each on its commas; any other header is read as its single value.
   *
   * @param headers the response headers, for example `ApiResult.headers`
   * @returns the headers in their declared types
   * @throws SerializationException when a header value does not parse as its declared type
   */
  static from(headers: ResponseHeaders): HeadMemoResponseHeaders {
    return new HeadMemoResponseHeaders(headers);
  }
}

/** The value of the header with this name in any case, parsed, or undefined when it is absent. */
function readHeader<T>(
  headers: ResponseHeaders,
  wireName: string,
  parse: (value: string) => T,
): T | undefined {
  const value = headers.get(wireName);
  return value === undefined ? undefined : parse(value);
}

/** The error for a header value that does not parse as its declared type. */
function invalidHeader(
  wireName: string,
  kind: string,
  value: string,
): SerializationException {
  return new SerializationException(
    `Response header '${wireName}' is not a valid ${kind}: '${value}'`,
  );
}

/** A base-10 integer with an optional sign. */
function parseIntegerHeader(
  wireName: string,
  kind: string,
  value: string,
): number {
  if (!/^[+-]?\d+$/.test(value)) {
    throw invalidHeader(wireName, kind, value);
  }
  const number = Number(value);
  /* A plain integer is 32 bits wide in every SDK; a long is 64 bits. */
  if (kind === "integer" && (number < -2147483648 || number > 2147483647)) {
    throw invalidHeader(wireName, kind, value);
  }
  return number;
}
