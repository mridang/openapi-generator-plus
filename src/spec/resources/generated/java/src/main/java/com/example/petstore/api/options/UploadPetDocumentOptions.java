package com.example.petstore.api.options;

import com.example.petstore.BodySource;
import com.example.petstore.models.Swatch;
import java.time.OffsetDateTime;
import java.util.Map;
import javax.annotation.Nullable;

/** Options for the uploadPetDocument operation. */
public final class UploadPetDocumentOptions {
  private final BodySource file;
  @Nullable private String documentType;
  @Nullable private String notes;
  @Nullable private Boolean isPrimary;
  @Nullable private Long pageCount;
  @Nullable private OffsetDateTime takenAt;
  @Nullable private Swatch swatch;
  @Nullable private Integer timeout;
  @Nullable private Integer maxRetries;

  @Nullable
  private java.util.function.BiPredicate<com.example.petstore.RetryInfo, Boolean> shouldRetry;

  @Nullable private Map<String, String> headers;
  @Nullable private String rawQuery;
  @Nullable private Map<String, Object> rawBody;

  /**
   * Creates an options instance with the required parameters.
   *
   * @param file the {@code file} parameter
   */
  public UploadPetDocumentOptions(BodySource file) {
    this.file = file;
  }

  /**
   * Returns the {@code file} parameter.
   *
   * @return the {@code file} parameter
   */
  public BodySource file() {
    return file;
  }

  /**
   * Sets the {@code documentType} parameter.
   *
   * @param documentType the {@code documentType} parameter
   * @return this options instance for chaining
   */
  public UploadPetDocumentOptions documentType(String documentType) {
    this.documentType = documentType;
    return this;
  }

  /**
   * Returns the {@code documentType} parameter.
   *
   * @return the {@code documentType} parameter, or {@code null} if unset
   */
  @Nullable
  public String documentType() {
    return documentType;
  }

  /**
   * Sets the {@code notes} parameter.
   *
   * @param notes the {@code notes} parameter
   * @return this options instance for chaining
   */
  public UploadPetDocumentOptions notes(String notes) {
    this.notes = notes;
    return this;
  }

  /**
   * Returns the {@code notes} parameter.
   *
   * @return the {@code notes} parameter, or {@code null} if unset
   */
  @Nullable
  public String notes() {
    return notes;
  }

  /**
   * Sets the {@code isPrimary} parameter.
   *
   * @param isPrimary the {@code isPrimary} parameter
   * @return this options instance for chaining
   */
  public UploadPetDocumentOptions isPrimary(Boolean isPrimary) {
    this.isPrimary = isPrimary;
    return this;
  }

  /**
   * Returns the {@code isPrimary} parameter.
   *
   * @return the {@code isPrimary} parameter, or {@code null} if unset
   */
  @Nullable
  public Boolean isPrimary() {
    return isPrimary;
  }

  /**
   * Sets the {@code pageCount} parameter.
   *
   * @param pageCount the {@code pageCount} parameter
   * @return this options instance for chaining
   */
  public UploadPetDocumentOptions pageCount(Long pageCount) {
    this.pageCount = pageCount;
    return this;
  }

  /**
   * Returns the {@code pageCount} parameter.
   *
   * @return the {@code pageCount} parameter, or {@code null} if unset
   */
  @Nullable
  public Long pageCount() {
    return pageCount;
  }

  /**
   * Sets the {@code takenAt} parameter.
   *
   * @param takenAt the {@code takenAt} parameter
   * @return this options instance for chaining
   */
  public UploadPetDocumentOptions takenAt(OffsetDateTime takenAt) {
    this.takenAt = takenAt;
    return this;
  }

  /**
   * Returns the {@code takenAt} parameter.
   *
   * @return the {@code takenAt} parameter, or {@code null} if unset
   */
  @Nullable
  public OffsetDateTime takenAt() {
    return takenAt;
  }

  /**
   * Sets the {@code swatch} parameter.
   *
   * @param swatch the {@code swatch} parameter
   * @return this options instance for chaining
   */
  public UploadPetDocumentOptions swatch(Swatch swatch) {
    this.swatch = swatch;
    return this;
  }

  /**
   * Returns the {@code swatch} parameter.
   *
   * @return the {@code swatch} parameter, or {@code null} if unset
   */
  @Nullable
  public Swatch swatch() {
    return swatch;
  }

  /**
   * Sets the end-to-end timeout for this call only, in milliseconds. It replaces the transport's
   * timeout for this call.
   *
   * @param timeout the timeout in milliseconds (positive), or {@code null} to keep the transport's
   *     timeout
   * @return this options instance for chaining
   * @throws IllegalArgumentException if {@code timeout} is not positive
   */
  public UploadPetDocumentOptions timeout(@Nullable Integer timeout) {
    if (timeout != null && timeout <= 0) {
      throw new IllegalArgumentException(
          "Invalid timeout: must be a positive number of milliseconds (got " + timeout + ")");
    }
    this.timeout = timeout;
    return this;
  }

  /**
   * Returns the per-call timeout in milliseconds.
   *
   * @return the timeout, or {@code null} to use the transport's timeout
   */
  @Nullable
  public Integer timeout() {
    return timeout;
  }

  /**
   * Sets the retry count for this call only. It replaces the transport's retry count for this call.
   *
   * @param maxRetries the number of retries ({@code 0} disables retries), or {@code null} to keep
   *     the transport's retry count
   * @return this options instance for chaining
   * @throws IllegalArgumentException if {@code maxRetries} is negative
   */
  public UploadPetDocumentOptions maxRetries(@Nullable Integer maxRetries) {
    if (maxRetries != null && maxRetries < 0) {
      throw new IllegalArgumentException(
          "Invalid maxRetries: must be a non-negative integer (got " + maxRetries + ")");
    }
    this.maxRetries = maxRetries;
    return this;
  }

  /**
   * Returns the per-call retry count.
   *
   * @return the retry count, or {@code null} to use the transport's retry count
   */
  @Nullable
  public Integer maxRetries() {
    return maxRetries;
  }

  /**
   * Decides for this call only whether a failed attempt is sent again. It is asked before each
   * retry that is still possible, with the attempt that failed and whether the SDK would retry it
   * by its own rule, and its answer decides: {@code false} stops, {@code true} retries. It is not
   * asked when no retry is left, when the body can be sent only once, when the timeout leaves no
   * time for the wait, or after a timeout or a 401. What it throws ends the call.
   *
   * @param shouldRetry the decision, or {@code null} for the SDK's own rule
   * @return this options instance for chaining
   */
  public UploadPetDocumentOptions shouldRetry(
      @Nullable
          java.util.function.BiPredicate<com.example.petstore.RetryInfo, Boolean> shouldRetry) {
    this.shouldRetry = shouldRetry;
    return this;
  }

  /**
   * Returns the retry decision of this call.
   *
   * @return the decision, or {@code null} for the SDK's own rule
   */
  @Nullable
  public java.util.function.BiPredicate<com.example.petstore.RetryInfo, Boolean> shouldRetry() {
    return shouldRetry;
  }

  /**
   * Sets extra request headers for this call only. They are sent after the default headers and
   * replace a default header of the same name; the authentication headers are applied after them.
   *
   * @param headers the headers to send, or {@code null} for none
   * @return this options instance for chaining
   */
  public UploadPetDocumentOptions headers(@Nullable Map<String, String> headers) {
    this.headers = headers == null ? null : java.util.Map.copyOf(headers);
    return this;
  }

  /**
   * Returns the per-call request headers.
   *
   * @return the headers, or {@code null} when none were set
   */
  @Nullable
  public Map<String, String> headers() {
    return headers;
  }

  /**
   * Query text appended after the encoded query parameters exactly as written, for a parameter the
   * specification does not declare. It may hold only URL query characters and complete
   * percent-encodings.
   *
   * @param rawQuery the query text to append, or {@code null} (or empty) to append nothing
   * @return this options instance for chaining
   * @throws IllegalArgumentException if {@code rawQuery} holds a character that is not allowed in a
   *     URL query or an incomplete percent-encoding
   */
  public UploadPetDocumentOptions rawQuery(@Nullable String rawQuery) {
    if (rawQuery != null && !isRawQuery(rawQuery)) {
      throw new IllegalArgumentException(
          "Invalid raw query: must hold only URL query characters and complete percent-encodings");
    }
    this.rawQuery = rawQuery;
    return this;
  }

  /**
   * Returns the per-call raw query.
   *
   * @return the raw query, or {@code null} when none was set
   */
  @Nullable
  public String rawQuery() {
    return rawQuery;
  }

  /**
   * Fields for the request body that the specification does not declare. They are merged into the
   * top level of a JSON object body after the documented properties, in the order of the map, and a
   * key with the name of a documented property replaces its value. An operation with no request
   * body sends the map as its whole body. A value of {@code null} is sent as JSON {@code null}. A
   * call whose request body is not a JSON object (a form, multipart, binary, array or scalar body)
   * is refused before anything is sent.
   *
   * @param rawBody the fields to send, or {@code null} (or empty) to send none
   * @return this options instance for chaining
   */
  public UploadPetDocumentOptions rawBody(@Nullable Map<String, Object> rawBody) {
    this.rawBody =
        rawBody == null
            ? null
            : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(rawBody));
    return this;
  }

  /**
   * Returns the per-call raw body fields.
   *
   * @return a copy of the fields in their order, or {@code null} when none were set
   */
  @Nullable
  public Map<String, Object> rawBody() {
    return rawBody == null ? null : new java.util.LinkedHashMap<>(rawBody);
  }

  /* RFC 3986 query characters: ASCII letters, digits, -._~, !$&'()*+,;=, :@/? and a percent
   * sign followed by exactly two hex digits. */
  private static boolean isRawQuery(String value) {
    int i = 0;
    while (i < value.length()) {
      char c = value.charAt(i);
      if (c == '%') {
        if (i + 2 >= value.length()
            || !isHexDigit(value.charAt(i + 1))
            || !isHexDigit(value.charAt(i + 2))) {
          return false;
        }
        i += 3;
      } else if ((c >= 'a' && c <= 'z')
          || (c >= 'A' && c <= 'Z')
          || (c >= '0' && c <= '9')
          || "-._~!$&'()*+,;=:@/?".indexOf(c) >= 0) {
        i++;
      } else {
        return false;
      }
    }
    return true;
  }

  private static boolean isHexDigit(char c) {
    return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
  }
}
