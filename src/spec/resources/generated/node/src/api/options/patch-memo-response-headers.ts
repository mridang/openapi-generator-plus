import { SerializationException } from "../../errors/serialization-exception.js";

import { isDateTime } from "../../object-serializer.js";
import type { ResponseHeaders } from "../../response-headers.js";

/**
 * The headers the success response of the patchMemo operation declares,
 * read in their declared types. An absent header leaves its field undefined.
 */
export class PatchMemoResponseHeaders {
  /** The revision of the memo
   * # A line that starts with a hash mark, which a comment reads as a marker.
   * A line that closes *\/ early, and one that holds """ triple quotes. */
  readonly xRevision: number | undefined;
  /**
   * The labels of the memo
   * Example: ["C:\\users\\Nina","*\/*"]
   */
  readonly xLabels: Array<string> | undefined;
  /**
   * Whether the memo is archived
   * Example: false
   */
  readonly xArchived: boolean | undefined;
  /** When the memo expires */
  readonly xExpiresAt: Date | undefined;

  private constructor(headers: ResponseHeaders) {
    this.xRevision = readHeader(headers, "X-Revision", (value) =>
      parseIntegerHeader("X-Revision", "integer", value),
    );
    this.xLabels = readHeader(
      headers,
      "X-Labels",
      (value) => value.split(",").map((item) => item.trim()),
      true,
    );
    this.xArchived = readHeader(headers, "X-Archived", (value) =>
      parseBooleanHeader("X-Archived", "boolean", value),
    );
    this.xExpiresAt = readHeader(headers, "X-Expires-At", (value) =>
      parseDateTimeHeader("X-Expires-At", "date-time", value),
    );
  }

  /**
   * Reads the declared headers from a response's headers, matching each name
   * without regard to case. A declared Set-Cookie list takes every line; any
   * other header is read as its single value.
   *
   * @param headers the response headers, for example `ApiResult.headers`
   * @returns the headers in their declared types
   * @throws SerializationException when a header value does not parse as its declared type
   */
  static from(headers: ResponseHeaders): PatchMemoResponseHeaders {
    return new PatchMemoResponseHeaders(headers);
  }
}

/**
 * The value of the header with this name in any case, parsed, or undefined when it is absent. A list header
 * (`everyLine`) is read from every line it arrives on, joined with commas; any other header from its first line.
 */
function readHeader<T>(
  headers: ResponseHeaders,
  wireName: string,
  parse: (value: string) => T,
  everyLine = false,
): T | undefined {
  const lines = headers.getAll(wireName);
  if (lines.length === 0) {
    return undefined;
  }
  const value = everyLine ? lines.join(",") : headers.get(wireName);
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
  return Number(value);
}

/** Exactly `true` or `false`. */
function parseBooleanHeader(
  wireName: string,
  kind: string,
  value: string,
): boolean {
  if (value === "true") {
    return true;
  }
  if (value === "false") {
    return false;
  }
  throw invalidHeader(wireName, kind, value);
}

/** An RFC 3339 date-time with an explicit offset, read as a date-time property is read. */
function parseDateTimeHeader(
  wireName: string,
  kind: string,
  value: string,
): Date {
  if (!isDateTime(value)) {
    throw invalidHeader(wireName, kind, value);
  }
  return new Date(value);
}
