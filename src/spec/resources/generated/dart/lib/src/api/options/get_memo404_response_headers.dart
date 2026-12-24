import '../../api_http_response.dart';
import '../../errors/serialization_exception.dart';

/// The headers the success response of the getMemo operation declares,
/// read in their declared types from the raw response headers that a
/// `...WithHttpInfo` call returns in `ApiResult.headers`.
class GetMemo404ResponseHeaders {
  /// The id of the failed request
  final String? xRequestId;

  /// The seconds after which the memo may exist
  final int? retryAfter;

  /// Creates the headers from values already parsed.
  const GetMemo404ResponseHeaders({this.xRequestId, this.retryAfter});

  /// Reads each declared header from [headers] by name, in any case. An absent
  /// header leaves its field null; a value that does not parse as the declared
  /// type raises [SerializationException]. A `Set-Cookie` field is the list of
  /// every line the response carried, never a joined string.
  factory GetMemo404ResponseHeaders.from(ResponseHeaders headers) =>
      GetMemo404ResponseHeaders(
        xRequestId: _read(headers, 'X-Request-Id', (value) => value),
        retryAfter: _read(
          headers,
          'Retry-After',
          (value) => _integer('Retry-After', value, 'long'),
        ),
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

  /// [value] read as a base-10 integer with an optional sign; [kind] names the
  /// declared type in the error.
  static int _integer(String name, String value, [String kind = 'integer']) {
    final parsed = RegExp(r'^[+-]?[0-9]+$').hasMatch(value)
        ? int.tryParse(value, radix: 10)
        : null;
    /* A plain integer is 32 bits wide in every SDK; a long is 64 bits. */
    if (parsed == null ||
        (kind == 'integer' && (parsed < -2147483648 || parsed > 2147483647))) {
      throw SerializationException(
        "Response header '$name' is not a valid $kind: '$value'",
      );
    }
    return parsed;
  }
}
