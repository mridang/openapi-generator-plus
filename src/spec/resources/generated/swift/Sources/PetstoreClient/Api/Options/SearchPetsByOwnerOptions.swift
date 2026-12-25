import Foundation

/// Options for the searchPetsByOwner operation.
public struct SearchPetsByOwnerOptions: Sendable {
  /// The owner of the pets to search for; a manager is written `"the boss"` in the records.
  public let owner: String
  /// Tags the pets must carry.
  public let tags: [String]?
  /// Pet ids to match.
  public let ids: [Int64]?
  /// Tag objects the pets must match.
  public let owners: [Tag]?
  public let cursor: String?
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
    owner: String, tags: [String]? = nil, ids: [Int64]? = nil, owners: [Tag]? = nil,
    cursor: String? = nil, timeout: Int? = nil, headers: [String: String]? = nil,
    maxRetries: Int? = nil,
    shouldRetry: (@Sendable (_ retry: RetryInfo, _ byDefault: Bool) -> Bool)? = nil,
    rawQuery: String? = nil, rawBody: [String: AnyCodable]? = nil
  ) {
    self.owner = owner
    self.tags = tags
    self.ids = ids
    self.owners = owners
    self.cursor = cursor
    self.timeout = timeout
    self.headers = headers
    self.maxRetries = maxRetries
    self.shouldRetry = shouldRetry
    self.rawQuery = rawQuery
    self.rawBody = rawBody
  }

  /// Returns a copy of these options that continues the list at `cursor`: the
  /// same value for every other parameter and the same timeout, headers,
  /// retry count, retry decision, raw query and raw body. A paged list uses it to send each page with its own cursor.
  public func withCursor(_ cursor: String) -> SearchPetsByOwnerOptions {
    return SearchPetsByOwnerOptions(
      owner: owner, tags: tags, ids: ids, owners: owners, cursor: cursor, timeout: timeout,
      headers: headers, maxRetries: maxRetries, shouldRetry: shouldRetry, rawQuery: rawQuery,
      rawBody: rawBody)
  }
}
