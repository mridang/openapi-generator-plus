import '../../api_http_response.dart';
import '../../errors/serialization_exception.dart';
import '../../object_serializer.dart' show parseDateTime;

/// The headers the success response of the patchMemo operation declares,
/// read in their declared types from the raw response headers that a
/// `...WithHttpInfo` call returns in `ApiResult.headers`.
class PatchMemoResponseHeaders {
  /// The revision of the memo
  /// # A line that starts with a hash mark, which a comment reads as a marker.
  /// A line that closes */ early, and one that holds """ triple quotes.
  final int? xRevision;

  /// The labels of the memo
  ///
  /// Example: `["C:\\users\\Nina","*/*"]`
  final List<String>? xLabels;

  /// Whether the memo is archived
  ///
  /// Example: `false`
  final bool? xArchived;

  /// When the memo expires
  final DateTime? xExpiresAt;

  /// Creates the headers from values already parsed.
  const PatchMemoResponseHeaders({
    this.xRevision,
    this.xLabels,
    this.xArchived,
    this.xExpiresAt,
  });

  /// Reads each declared header from [headers] by name, in any case. An absent
  /// header leaves its field null; a value that does not parse as the declared
  /// type raises [SerializationException]. A `Set-Cookie` field is the list of
  /// every line the response carried, never a joined string.
  factory PatchMemoResponseHeaders.from(ResponseHeaders headers) =>
      PatchMemoResponseHeaders(
        xRevision: _read(
          headers,
          'X-Revision',
          (value) => _integer('X-Revision', value),
        ),
        xLabels: _readItems(headers, 'X-Labels', (item) => item),
        xArchived: _read(
          headers,
          'X-Archived',
          (value) => _boolean('X-Archived', value),
        ),
        xExpiresAt: _read(
          headers,
          'X-Expires-At',
          (value) => _dateTime('X-Expires-At', value),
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

  /// The items of a list header: every value of the header split on commas, each
  /// item trimmed, or null when the response did not carry it. A value is never
  /// joined with another before it is split.
  static List<T>? _readItems<T>(
    ResponseHeaders headers,
    String name,
    T Function(String item) parse,
  ) {
    final lines = headers.values(name);
    if (lines.isEmpty) {
      return null;
    }
    return [
      for (final line in lines)
        for (final item in line.split(',')) parse(item.trim()),
    ];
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

  /// [value] read as a boolean: exactly `true` or `false`.
  static bool _boolean(String name, String value) {
    if (value == 'true') {
      return true;
    }
    if (value == 'false') {
      return false;
    }
    throw SerializationException(
      "Response header '$name' is not a valid boolean: '$value'",
    );
  }

  /// [value] read as an RFC 3339 date-time with an offset, as a date-time
  /// property is read.
  static DateTime _dateTime(String name, String value) {
    try {
      return parseDateTime(value);
    } on SerializationException {
      throw SerializationException(
        "Response header '$name' is not a valid date-time: '$value'",
      );
    }
  }
}
