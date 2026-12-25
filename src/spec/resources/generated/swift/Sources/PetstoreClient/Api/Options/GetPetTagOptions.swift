import Foundation

/// Options for the getPetTag operation.
public struct GetPetTagOptions: Sendable {
  public let colors: [String]?
  public let sizes: [String]?
  public let filter: String?
  /// Query value whose RFC 3986 reserved characters must be sent literally (OAS allowReserved), for example a version expression such as v1.0/beta:rc1 keeping the slash and colon.
  public let revision: String?
  /// Object-valued query parameter, form style exploded (the OAS default for query)
  public let criteria: PetCriteria?
  public let criteriaCsv: PetCriteria?
  public let criteriaDeep: PetCriteria?
  /// Opaque bytes, base64 on the wire (OAS format byte)
  public let fingerprint: Data?
  public let xCriteria: PetCriteria?
  public let xFingerprint: Data?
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
  /// The names, in any case, of default headers to leave out of this call: it
  /// is sent as if neither the configuration nor the transport options held
  /// them. A header the call sets itself, and the credential of the client,
  /// are still sent. A name that no default header has does nothing.
  public let omitHeaders: [String]?
  /// An absolute http or https URL that the server returned, such as a saved
  /// link or a delta link, to send this call to. It takes the place of the base
  /// URL, the path and the documented query, so the path and query arguments of
  /// the call are not sent. The credential of the client is sent only when the
  /// URL has the origin (scheme, host and port) of the base URL. On a `Pages`
  /// method it is the first page. Any other text is refused with
  /// ``ConfigurationException/invalidRequest(_:)`` before anything is sent.
  public let requestUrl: String?

  public init(
    colors: [String]? = nil, sizes: [String]? = nil, filter: String? = nil, revision: String? = nil,
    criteria: PetCriteria? = nil, criteriaCsv: PetCriteria? = nil, criteriaDeep: PetCriteria? = nil,
    fingerprint: Data? = nil, xCriteria: PetCriteria? = nil, xFingerprint: Data? = nil,
    timeout: Int? = nil, headers: [String: String]? = nil, maxRetries: Int? = nil,
    rawQuery: String? = nil, rawBody: [String: AnyCodable]? = nil, omitHeaders: [String]? = nil,
    requestUrl: String? = nil,
    shouldRetry: (@Sendable (_ retry: RetryInfo, _ byDefault: Bool) -> Bool)? = nil
  ) {
    self.colors = colors
    self.sizes = sizes
    self.filter = filter
    self.revision = revision
    self.criteria = criteria
    self.criteriaCsv = criteriaCsv
    self.criteriaDeep = criteriaDeep
    self.fingerprint = fingerprint
    self.xCriteria = xCriteria
    self.xFingerprint = xFingerprint
    self.timeout = timeout
    self.headers = headers
    self.maxRetries = maxRetries
    self.shouldRetry = shouldRetry
    self.rawQuery = rawQuery
    self.rawBody = rawBody
    self.omitHeaders = omitHeaders
    self.requestUrl = requestUrl
  }
}
