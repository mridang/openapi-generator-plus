package com.example.petstore.api.options;

import com.example.petstore.ApiHttpResponse;
import com.example.petstore.errors.SerializationException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * The response headers the patchMemo operation declares, read in their declared types.
 *
 * <p>Build it from the headers of a raw response with {@link
 * #from(ApiHttpResponse.ResponseHeaders)}. A header the response does not carry is {@code null}.
 */
public final class PatchMemoResponseHeaders {

  /** A base-10 integer with an optional sign. */
  private static final Pattern INTEGRAL = Pattern.compile("[+-]?\\d+");

  /** The {@code X-Revision} header. */
  @Nullable private final Integer xRevision;

  /** The {@code X-Labels} header. */
  @Nullable private final List<String> xLabels;

  /** The {@code X-Archived} header. */
  @Nullable private final Boolean xArchived;

  /** The {@code X-Expires-At} header. */
  @Nullable private final OffsetDateTime xExpiresAt;

  private PatchMemoResponseHeaders(ApiHttpResponse.ResponseHeaders headers) {
    this.xRevision = read(headers, "X-Revision", PatchMemoResponseHeaders::parseInteger);
    this.xLabels = readList(headers, "X-Labels", (name, value) -> value);
    this.xArchived = read(headers, "X-Archived", PatchMemoResponseHeaders::parseBoolean);
    this.xExpiresAt = read(headers, "X-Expires-At", PatchMemoResponseHeaders::parseOffsetDateTime);
  }

  /**
   * Reads the declared headers from the headers of a raw response, matching the names without
   * regard to case. A {@code Set-Cookie} row takes every line; every other row takes the value.
   *
   * @param headers the response headers, as {@code ApiResult.headers()} returns them
   * @return the typed headers; a header the response does not carry is {@code null}
   * @throws SerializationException if a header value does not parse as its declared type
   */
  public static PatchMemoResponseHeaders from(ApiHttpResponse.ResponseHeaders headers) {
    return new PatchMemoResponseHeaders(headers);
  }

  /**
   * Returns the {@code X-Revision} header.
   *
   * <p>The revision of the memo # A line that starts with a hash mark, which a comment reads as a
   * marker. A line that closes *{@literal /} early, and one that holds """ triple quotes.
   *
   * @return the value, or {@code null} when the response does not carry the header
   */
  @Nullable
  public Integer xRevision() {
    return xRevision;
  }

  /**
   * Returns the {@code X-Labels} header.
   *
   * <p>The labels of the memo.
   *
   * <p>Example: ["C:\{@literal u}sers\Nina","*{@literal /}*"]
   *
   * @return the value, or {@code null} when the response does not carry the header
   */
  @Nullable
  public List<String> xLabels() {
    return xLabels == null ? null : List.copyOf(xLabels);
  }

  /**
   * Returns the {@code X-Archived} header.
   *
   * <p>Whether the memo is archived.
   *
   * <p>Example: {@code false}
   *
   * @return the value, or {@code null} when the response does not carry the header
   */
  @Nullable
  public Boolean xArchived() {
    return xArchived;
  }

  /**
   * Returns the {@code X-Expires-At} header.
   *
   * <p>When the memo expires.
   *
   * @return the value, or {@code null} when the response does not carry the header
   */
  @Nullable
  public OffsetDateTime xExpiresAt() {
    return xExpiresAt;
  }

  @Nullable
  private static <T> T read(
      ApiHttpResponse.ResponseHeaders headers, String name, BiFunction<String, String, T> parser) {
    String value = headers.firstValue(name).orElse(null);
    return value == null ? null : parser.apply(name, value);
  }

  @Nullable
  private static <T> List<T> readList(
      ApiHttpResponse.ResponseHeaders headers, String name, BiFunction<String, String, T> parser) {
    List<String> lines = headers.allValues(name);
    if (lines.isEmpty()) {
      return null;
    }
    List<T> items = new ArrayList<>();
    for (String line : lines) {
      for (String item : line.split(",", -1)) {
        items.add(parser.apply(name, item.trim()));
      }
    }
    return List.copyOf(items);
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

  private static Integer parseInteger(String name, String value) {
    if (!INTEGRAL.matcher(value).matches()) {
      throw invalid(name, "integer", value);
    }
    try {
      return Integer.valueOf(value);
    } catch (NumberFormatException e) {
      throw invalid(name, "integer", value, e);
    }
  }

  private static Boolean parseBoolean(String name, String value) {
    if ("true".equals(value)) {
      return Boolean.TRUE;
    }
    if ("false".equals(value)) {
      return Boolean.FALSE;
    }
    throw invalid(name, "boolean", value);
  }

  private static OffsetDateTime parseOffsetDateTime(String name, String value) {
    try {
      return com.example.petstore.ObjectSerializer.parseDateTime(value);
    } catch (DateTimeParseException e) {
      throw invalid(name, "date-time", value, e);
    }
  }
}
