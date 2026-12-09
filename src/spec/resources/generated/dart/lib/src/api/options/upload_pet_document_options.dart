import 'dart:typed_data';

import '../../cancellation_token.dart';
import '../../object_serializer.dart';
import '../../body_source.dart';

import '../../models/swatch.dart';

/// Options for the uploadPetDocument operation.
class UploadPetDocumentOptions {
  final BodySource file;

  final String? documentType;

  final String? notes;

  final bool? isPrimary;

  final int? pageCount;

  final DateTime? takenAt;

  final Swatch? swatch;

  /// End-to-end timeout in milliseconds for this call only. When non-null it
  /// replaces the transport's timeout; null keeps it. Must not be negative.
  final int? timeout;

  /// Headers sent with this call only. A name that is already set, in any
  /// case, is replaced.
  final Map<String, String>? headers;

  /// How many times this call is sent again after a retryable failure,
  /// replacing the transport's `maxRetries`. 0 disables retries; null keeps
  /// the transport's value.
  final int? maxRetries;

  /// Query text appended after the encoded query parameters exactly as written, for a parameter
  /// the specification does not declare. It may hold only URL query characters and complete
  /// percent-encodings.
  final String? rawQuery;

  /// Cancels this call: a token that is already cancelled sends nothing, and
  /// one cancelled while the call runs aborts its request (and the token
  /// request it started). Either way the call raises `CancelledException`
  /// (`The call was cancelled`). Merged with the client-level token of
  /// `TransportOptions`; null leaves only that one.
  final CancellationToken? cancellationToken;

  const UploadPetDocumentOptions({
    required this.file,
    this.documentType,
    this.notes,
    this.isPrimary,
    this.pageCount,
    this.takenAt,
    this.swatch,
    this.timeout,
    this.headers,
    this.maxRetries,
    this.rawQuery,
    this.cancellationToken,
  });
}
