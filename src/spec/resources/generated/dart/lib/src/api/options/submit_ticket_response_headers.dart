import '../../api_http_response.dart';
import '../../errors/serialization_exception.dart';

/// The headers the success response of the submitTicket operation declares,
/// read in their declared types from the raw response headers that a
/// `...WithHttpInfo` call returns in `ApiResult.headers`.
class SubmitTicketResponseHeaders {
  /// The `Set-Cookie` response header, or null when the response did not
  /// carry it.
  final List<String>? setCookie;

  /// Creates the headers from values already parsed.
  const SubmitTicketResponseHeaders({this.setCookie});

  /// Reads each declared header from [headers] by name, in any case. An absent
  /// header leaves its field null; a value that does not parse as the declared
  /// type raises [SerializationException]. A `Set-Cookie` field is the list of
  /// every line the response carried, never a joined string.
  factory SubmitTicketResponseHeaders.from(ResponseHeaders headers) =>
      SubmitTicketResponseHeaders(setCookie: _lines(headers, 'Set-Cookie'));

  /// Every line of the header [name], or null when the response did not carry
  /// it.
  static List<String>? _lines(ResponseHeaders headers, String name) {
    final values = headers.values(name);
    return values.isEmpty ? null : values;
  }
}
