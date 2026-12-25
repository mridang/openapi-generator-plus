package com.example.petstore.api.options;

import com.example.petstore.ApiHttpResponse;
import com.example.petstore.errors.SerializationException;
import java.util.function.BiFunction;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * The response headers the getMemo operation declares, read in their declared types.
 *
 * <p>Build it from the headers of a raw response with {@link
 * #from(ApiHttpResponse.ResponseHeaders)}. A header the response does not carry is {@code null}.
 */
public final class GetMemo404ResponseHeaders {

  /** A base-10 integer with an optional sign. */
  private static final Pattern INTEGRAL = Pattern.compile("[+-]?\\d+");

  /** The {@code X-Request-Id} header. */
  @Nullable private final String xRequestId;

  /** The {@code Retry-After} header. */
  @Nullable private final Long retryAfter;

  private GetMemo404ResponseHeaders(ApiHttpResponse.ResponseHeaders headers) {
    this.xRequestId = read(headers, "X-Request-Id", (name, value) -> value);
    this.retryAfter = read(headers, "Retry-After", GetMemo404ResponseHeaders::parseLong);
  }

  /**
   * Reads the declared headers from the headers of a raw response, matching the names without
   * regard to case. A {@code Set-Cookie} row takes every line; every other row takes the value.
   *
   * @param headers the response headers, as {@code ApiResult.headers()} returns them
   * @return the typed headers; a header the response does not carry is {@code null}
   * @throws SerializationException if a header value does not parse as its declared type
   */
  public static GetMemo404ResponseHeaders from(ApiHttpResponse.ResponseHeaders headers) {
    return new GetMemo404ResponseHeaders(headers);
  }

  /**
   * Returns the {@code X-Request-Id} header.
   *
   * <p>The id of the failed request.
   *
   * @return the value, or {@code null} when the response does not carry the header
   */
  @Nullable
  public String xRequestId() {
    return xRequestId;
  }

  /**
   * Returns the {@code Retry-After} header.
   *
   * <p>The seconds after which the memo may exist.
   *
   * @return the value, or {@code null} when the response does not carry the header
   */
  @Nullable
  public Long retryAfter() {
    return retryAfter;
  }

  @Nullable
  private static <T> T read(
      ApiHttpResponse.ResponseHeaders headers, String name, BiFunction<String, String, T> parser) {
    String value = headers.firstValue(name).orElse(null);
    return value == null ? null : parser.apply(name, value);
  }

  private static SerializationException invalid(String name, String kind, String value) {
    return invalid(name, kind, value, null);
  }

  private static SerializationException invalid(
      String name, String kind, String value, @Nullable Throwable cause) {
    return new SerializationException(
        "Response header '" + name + "' is not a valid " + kind + ": '" + value + "'",
        cause,
        0,
        null,
        null,
        null,
        null);
  }

  private static Long parseLong(String name, String value) {
    if (!INTEGRAL.matcher(value).matches()) {
      throw invalid(name, "long", value);
    }
    try {
      return Long.valueOf(value);
    } catch (NumberFormatException e) {
      throw invalid(name, "long", value, e);
    }
  }
}
