package com.example.petstore.api.options;

import com.example.petstore.ApiHttpResponse;
import java.util.function.BiFunction;
import javax.annotation.Nullable;

/**
 * The response headers the optionsMemo operation declares, read in their declared types.
 *
 * <p>Build it from the headers of a raw response with {@link
 * #from(ApiHttpResponse.ResponseHeaders)}. A header the response does not carry is {@code null}.
 */
public final class OptionsMemoResponseHeaders {

  /** The {@code Allow} header. */
  @Nullable private final String allow;

  private OptionsMemoResponseHeaders(ApiHttpResponse.ResponseHeaders headers) {
    this.allow = read(headers, "Allow", (name, value) -> value);
  }

  /**
   * Reads the declared headers from the headers of a raw response, matching the names without
   * regard to case. A {@code Set-Cookie} row takes every line; every other row takes the value.
   *
   * @param headers the response headers, as {@code ApiResult.headers()} returns them
   * @return the typed headers; a header the response does not carry is {@code null}
   */
  public static OptionsMemoResponseHeaders from(ApiHttpResponse.ResponseHeaders headers) {
    return new OptionsMemoResponseHeaders(headers);
  }

  /**
   * Returns the {@code Allow} header.
   *
   * @return the value, or {@code null} when the response does not carry the header
   */
  @Nullable
  public String allow() {
    return allow;
  }

  @Nullable
  private static <T> T read(
      ApiHttpResponse.ResponseHeaders headers, String name, BiFunction<String, String, T> parser) {
    String value = headers.firstValue(name).orElse(null);
    return value == null ? null : parser.apply(name, value);
  }
}
