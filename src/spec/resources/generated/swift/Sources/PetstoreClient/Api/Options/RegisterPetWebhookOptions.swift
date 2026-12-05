import Foundation

/// Options for the registerPetWebhook operation.
public struct RegisterPetWebhookOptions: Sendable {
  public let callbackUri: String
  public let url: String
  public let filter: AnyCodable?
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
    callbackUri: String, url: String, filter: AnyCodable? = nil, timeout: Int? = nil,
    headers: [String: String]? = nil, maxRetries: Int? = nil, rawQuery: String? = nil
  ) {
    self.callbackUri = callbackUri
    self.url = url
    self.filter = filter
    self.timeout = timeout
    self.headers = headers
    self.maxRetries = maxRetries
    self.rawQuery = rawQuery
  }
}
