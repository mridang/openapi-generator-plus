import Foundation

/// Options for the findPetsByStatus operation.
public struct FindPetsByStatusOptions: Sendable {
  /// Status values that need to be considered for filter
  @available(*, deprecated, message: "This parameter is deprecated.")
  public let status: String?
  /// Filter criteria as key-value pairs
  public let filter: [String: String]?
  /// Only return pets born on or after this date
  public let bornAfter: DateComponents?
  public let n2ndPage: Int?
  /// Reference date for the report
  public let reportDate: DateComponents?
  /// Per-call timeout in milliseconds, greater than zero. Replaces the
  /// transport's timeout for this call; nil keeps it.
  public let timeout: Int?
  /// Per-call request headers. Sent after the default and authentication
  /// headers and replacing a header of the same name, whatever its casing.
  public let headers: [String: String]?
  /// Per-call retry limit. Replaces the transport's `maxRetries` for this
  /// call; 0 turns retries off and nil keeps the transport's value.
  public let maxRetries: Int?
  /// Decides for this call only whether a failed attempt is sent again. It is
  /// asked before each retry that is still possible, with the attempt that
  /// failed and whether the SDK would retry it by its own rule, and its answer
  /// decides: `false` stops, `true` retries. It is not asked when no retry is
  /// left, when the body can be sent only once, when the timeout leaves no
  /// time for the wait, or after a timeout or a 401. Nil keeps the SDK's own rule.
  public let shouldRetry: (@Sendable (_ retry: RetryInfo, _ byDefault: Bool) -> Bool)?
  /// Query text appended after the encoded query parameters exactly as
  /// written, for a parameter the specification does not declare. It may hold
  /// only URL query characters and complete percent-encodings.
  public let rawQuery: String?
  /// Fields merged into the top level of a JSON object body after the
  /// documented properties, for a field the specification does not declare,
  /// added in key order. A key named like a documented property replaces its
  /// value. On an operation with no body the map is the whole JSON body.
  public let rawBody: [String: AnyCodable]?

  public init(
    status: String? = nil, filter: [String: String]? = nil, bornAfter: DateComponents? = nil,
    n2ndPage: Int? = nil, reportDate: DateComponents? = nil, timeout: Int? = nil,
    headers: [String: String]? = nil, maxRetries: Int? = nil,
    shouldRetry: (@Sendable (_ retry: RetryInfo, _ byDefault: Bool) -> Bool)? = nil,
    rawQuery: String? = nil, rawBody: [String: AnyCodable]? = nil
  ) {
    self.status = status
    self.filter = filter
    self.bornAfter = bornAfter
    self.n2ndPage = n2ndPage
    self.reportDate = reportDate
    self.timeout = timeout
    self.headers = headers
    self.maxRetries = maxRetries
    self.shouldRetry = shouldRetry
    self.rawQuery = rawQuery
    self.rawBody = rawBody
  }
}
