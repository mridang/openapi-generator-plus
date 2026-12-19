import '../../api_http_response.dart';
import '../../errors/serialization_exception.dart';

/// The headers the success response of the getMemo operation declares,
/// read in their declared types from the raw response headers that a
/// `...WithHttpInfo` call returns in `ApiResult.headers`.
class GetMemoServerResponseHeaders {
  /// The trace of the failed request
  final String? xTraceId;

  /// Creates the headers from values already parsed.
  const GetMemoServerResponseHeaders({this.xTraceId});

  /// Reads each declared header from [headers] by name, in any case. An absent
  /// header leaves its field null; a value that does not parse as the declared
  /// type raises [SerializationException]. A `Set-Cookie` field is the list of
  /// every line the response carried, never a joined string.
  factory GetMemoServerResponseHeaders.from(ResponseHeaders headers) =>
      GetMemoServerResponseHeaders(
        xTraceId: _read(headers, 'X-Trace-Id', (value) => value),
      );

  /// The value of the header [name] in [headers] (see [ResponseHeaders.get]),
  /// run through [parse]; null when the header is absent.
  static T? _read<T>(
    ResponseHeaders headers,
    String name,
    T Function(String value) parse,
  ) {
    final value = headers.value(name);
    return value == null ? null : parse(value);
  }
}
