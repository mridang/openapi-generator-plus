package com.example.petstore.api.options;

import com.example.petstore.ApiHttpResponse;
import java.util.List;
import javax.annotation.Nullable;

/**
 * The response headers the submitTicket operation declares, read in their declared types.
 *
 * <p>Build it from the headers of a raw response with {@link
 * #from(ApiHttpResponse.ResponseHeaders)}. A header the response does not carry is {@code null}.
 */
public final class SubmitTicketResponseHeaders {

  /** The {@code Set-Cookie} header. */
  @Nullable private final List<String> setCookie;

  private SubmitTicketResponseHeaders(ApiHttpResponse.ResponseHeaders headers) {
    this.setCookie = readLines(headers, "Set-Cookie");
  }

  /**
   * Reads the declared headers from the headers of a raw response, matching the names without
   * regard to case. A {@code Set-Cookie} row takes every line; every other row takes the value.
   *
   * @param headers the response headers, as {@code ApiResult.headers()} returns them
   * @return the typed headers; a header the response does not carry is {@code null}
   */
  public static SubmitTicketResponseHeaders from(ApiHttpResponse.ResponseHeaders headers) {
    return new SubmitTicketResponseHeaders(headers);
  }

  /**
   * Returns the {@code Set-Cookie} header.
   *
   * @return the value, or {@code null} when the response does not carry the header
   */
  @Nullable
  public List<String> setCookie() {
    return setCookie == null ? null : List.copyOf(setCookie);
  }

  /**
   * The lines of a repeated header, one item each; {@code null} when the response does not carry
   * it.
   */
  @Nullable
  private static List<String> readLines(ApiHttpResponse.ResponseHeaders headers, String name) {
    List<String> lines = headers.allValues(name);
    return lines.isEmpty() ? null : lines;
  }
}
