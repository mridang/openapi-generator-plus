import type { ResponseHeaders } from "../../response-headers.js";

/**
 * The headers the success response of the listPetFeed operation declares,
 * read in their declared types. An absent header leaves its field undefined.
 */
export class ListPetFeedResponseHeaders {
  /** The next page as rel="next", when there is one */
  readonly link: string | undefined;

  private constructor(headers: ResponseHeaders) {
    this.link = readHeader(headers, "Link", (value) => value);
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
  static from(headers: ResponseHeaders): ListPetFeedResponseHeaders {
    return new ListPetFeedResponseHeaders(headers);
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
