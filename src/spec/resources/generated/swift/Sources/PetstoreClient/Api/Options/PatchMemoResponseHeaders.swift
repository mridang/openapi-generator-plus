import Foundation

/// The response headers the patchMemo operation declares, read in their
/// declared types. Build it from the headers of the raw result with
/// `PatchMemoResponseHeaders.from(result.headers)`.
public struct PatchMemoResponseHeaders: Sendable {
  /// The revision of the memo
  ///     /// # A line that starts with a hash mark, which a comment reads as a marker.
  ///     /// A line that closes */ early, and one that holds """ triple quotes.
  public let xRevision: Int?
  /// The labels of the memo
  /// Example: ["C:\\users\\Nina","*/*"]
  public let xLabels: [String]?
  /// Whether the memo is archived
  /// Example: false
  public let xArchived: Bool?
  /// When the memo expires
  public let xExpiresAt: Date?

  private init(xRevision: Int?, xLabels: [String]?, xArchived: Bool?, xExpiresAt: Date?) {
    self.xRevision = xRevision
    self.xLabels = xLabels
    self.xArchived = xArchived
    self.xExpiresAt = xExpiresAt
  }

  /// Reads the declared headers from a raw response header map, matching
  /// each name whatever its casing. An absent header leaves its property nil. A
  /// `Set-Cookie` row is every line the response carried, never a joined value.
  ///
  /// - Parameter headers: The response headers, as `ApiResult.headers` gives them.
  /// - Returns: The declared headers in their declared types.
  /// - Throws: `SerializationException` when a header value does not parse as its
  ///   declared type.
  public static func from(_ headers: ResponseHeaders) throws -> PatchMemoResponseHeaders {
    return PatchMemoResponseHeaders(
      xRevision: try headers.value(forName: "X-Revision").map { raw in
                try parse(raw, "X-Revision", "integer") { Int32($0).map { Int($0) } }
      },
      xLabels: headers.values(forName: "X-Labels").isEmpty
        ? nil : headers.values(forName: "X-Labels").flatMap(items),
      xArchived: try headers.value(forName: "X-Archived").map { raw in
        try parse(raw, "X-Archived", "boolean") { Bool($0) }
      },
      xExpiresAt: try headers.value(forName: "X-Expires-At").map { raw in
        try parse(raw, "X-Expires-At", "date-time") { ObjectSerializer.parseDate($0) }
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
