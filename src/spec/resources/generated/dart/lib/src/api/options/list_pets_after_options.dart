/// Options for the listPetsAfter operation.
class ListPetsAfterOptions {
  /// The id of the last pet of the previous page
  final String? startingAfter;

  /// The number of pets on a page
  final int? limit;

  /// End-to-end timeout in milliseconds for this call only. When non-null it
  /// replaces the transport's timeout; null keeps it. Must not be negative.
  final int? timeout;

  /// Headers sent with this call only. A name that is already set, in any
  /// case, is replaced.
  final Map<String, String>? headers;

  /// How many times this call is sent again after a retryable failure,
  /// replacing the transport's `maxRetries`. 0 disables retries; null keeps
  /// the transport's value.
  final int? maxRetries;

  /// Query text appended after the encoded query parameters exactly as written, for a parameter
  /// the specification does not declare. It may hold only URL query characters and complete
  /// percent-encodings.
  final String? rawQuery;

  const ListPetsAfterOptions({
    this.startingAfter,
    this.limit,
    this.timeout,
    this.headers,
    this.maxRetries,
    this.rawQuery,
  });

  /// Returns a copy of these options that continues the list at [cursor]: the
  /// same value for every other parameter and the same timeout, headers,
  /// retry count and raw query. A paged list uses it to send each page with
  /// its own cursor.
  ListPetsAfterOptions withCursor(String cursor) => ListPetsAfterOptions(
    startingAfter: cursor,
    limit: limit,
    timeout: timeout,
    headers: headers,
    maxRetries: maxRetries,
    rawQuery: rawQuery,
  );
}
