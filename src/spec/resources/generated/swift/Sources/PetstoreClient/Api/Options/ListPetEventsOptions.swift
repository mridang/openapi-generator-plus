import Foundation

/// Options for the listPetEvents operation.
public struct ListPetEventsOptions: Sendable {
  public let since: String?
  /// Per-call timeout in milliseconds, greater than zero. Replaces the
  /// transport's timeout for this call; nil keeps it.
  public let timeout: Int?
  /// Per-call request headers. Sent after the default and authentication
  /// headers and replacing a header of the same name, whatever its casing.
  public let headers: [String: String]?
  /// Per-call retry limit. Replaces the transport's `maxRetries` for this
  /// call; 0 turns retries off and nil keeps the transport's value.
  public let maxRetries: Int?
  /// Query text appended after the encoded query parameters exactly as
  /// written, for a parameter the specification does not declare. It may hold
  /// only URL query characters and complete percent-encodings.
  public let rawQuery: String?

  public init(
    since: String? = nil, timeout: Int? = nil, headers: [String: String]? = nil,
    maxRetries: Int? = nil, rawQuery: String? = nil
  ) {
    self.since = since
    self.timeout = timeout
    self.headers = headers
    self.maxRetries = maxRetries
    self.rawQuery = rawQuery
  }

  /// Returns a copy of these options that continues the list at `cursor`: the
  /// same value for every other parameter and the same timeout, headers,
  /// retry count and raw query. A paged list uses it to send each page with its own cursor.
  public func withCursor(_ cursor: String) -> ListPetEventsOptions {
    return ListPetEventsOptions(
      since: cursor, timeout: timeout, headers: headers, maxRetries: maxRetries, rawQuery: rawQuery)
  }
}
