import Foundation

/// Options for the getPetSummary operation.
public struct GetPetSummaryOptions: Sendable {
  /// Session token: \"a<b>\" & it's required
  public let session: String
  /// Extra dates to summarise
  public let days: [DateComponents]?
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
    session: String, days: [DateComponents]? = nil, timeout: Int? = nil,
    headers: [String: String]? = nil, maxRetries: Int? = nil, rawQuery: String? = nil
  ) {
    self.session = session
    self.days = days
    self.timeout = timeout
    self.headers = headers
    self.maxRetries = maxRetries
    self.rawQuery = rawQuery
  }
}
