import type { ResponseHeaders } from "../../response-headers.js";

/**
 * The headers the success response of the getMemo operation declares,
 * read in their declared types. An absent header leaves its field undefined.
 */
export class GetMemoServerResponseHeaders {
  /** The trace of the failed request */
  readonly xTraceId: string | undefined;

  private constructor(headers: ResponseHeaders) {
    this.xTraceId = readHeader(headers, "X-Trace-Id", (value) => value);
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
  static from(headers: ResponseHeaders): GetMemoServerResponseHeaders {
    return new GetMemoServerResponseHeaders(headers);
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
