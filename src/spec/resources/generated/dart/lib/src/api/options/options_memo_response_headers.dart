import '../../api_http_response.dart';
import '../../errors/serialization_exception.dart';

/// The headers the success response of the optionsMemo operation declares,
/// read in their declared types from the raw response headers that a
/// `...WithHttpInfo` call returns in `ApiResult.headers`.
class OptionsMemoResponseHeaders {
  /// The `Allow` response header, or null when the response did not
  /// carry it.
  final String? allow;

  /// Creates the headers from values already parsed.
  const OptionsMemoResponseHeaders({
    this.allow,
  });

  /// Reads each declared header from [headers] by name, in any case. An absent
  /// header leaves its field null; a value that does not parse as the declared
  /// type raises [SerializationException]. A `Set-Cookie` field is the list of
  /// every line the response carried, never a joined string.
  factory OptionsMemoResponseHeaders.from(ResponseHeaders headers) => OptionsMemoResponseHeaders(
        allow: _read(headers, 'Allow', (value) => value),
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
