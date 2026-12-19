import Foundation

/// The response headers the getMemo operation declares, read in their
/// declared types. Build it from the headers of the raw result with
/// `GetMemo404ResponseHeaders.from(result.headers)`.
public struct GetMemo404ResponseHeaders: Sendable {
  /// The id of the failed request
  public let xRequestId: String?
  /// The seconds after which the memo may exist
  public let retryAfter: Int?

  private init(xRequestId: String?, retryAfter: Int?) {
    self.xRequestId = xRequestId
    self.retryAfter = retryAfter
  }

  /// Reads the declared headers from a raw response header map, matching
  /// each name whatever its casing. An absent header leaves its property nil. A
  /// `Set-Cookie` row is every line the response carried, never a joined value.
  ///
  /// - Parameter headers: The response headers, as `ApiResult.headers` gives them.
  /// - Returns: The declared headers in their declared types.
  /// - Throws: `SerializationException` when a header value does not parse as its
  ///   declared type.
  public static func from(_ headers: ResponseHeaders) throws -> GetMemo404ResponseHeaders {
    return GetMemo404ResponseHeaders(
      xRequestId: headers.value(forName: "X-Request-Id"),
      retryAfter: try headers.value(forName: "Retry-After").map { raw in
        try parse(raw, "Retry-After", "long") { Int($0) }
      }
    )
  }

  /// Every value of a list header, each split on commas, each item converted; nil when the header is absent.
  private static func typedList<T>(_ lines: [String], _ convert: (String) throws -> T) rethrows
    -> [T]?
  {
    guard !lines.isEmpty else { return nil }
    return try lines.flatMap(items).map(convert)
  }

  /// The comma-separated items of a header value, each one trimmed.
  private static func items(_ raw: String) -> [String] {
    return raw.split(separator: ",", omittingEmptySubsequences: false)
      .map { $0.trimmingCharacters(in: .whitespaces) }
  }

  /// Converts one header value, or throws the error that names the header.
  private static func parse<T>(
    _ raw: String, _ name: String, _ kind: String, _ convert: (String) -> T?
  ) throws -> T {
    guard let value = convert(raw) else {
      throw SerializationException(
        message: "Response header '\(name)' is not a valid \(kind): '\(raw)'")
    }
    return value
  }
}
