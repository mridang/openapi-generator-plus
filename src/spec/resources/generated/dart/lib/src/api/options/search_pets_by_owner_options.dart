import '../../cancellation_token.dart';
import '../../retry_info.dart';

import '../../models/tag.dart';

/// Options for the searchPetsByOwner operation.
class SearchPetsByOwnerOptions {
  /// The owner of the pets to search for; a manager is written `"the boss"` in the records.
  /// ### `owner` — Example
  ///
  /// ```json
  /// Ada
  /// ```
  final String owner;

  /// Tags the pets must carry.
  /// ### `tags` — Example
  ///
  /// ```json
  /// ["red","blue"]
  /// ```
  final List<String>? tags;

  /// Pet ids to match.
  /// ### `ids` — Example
  ///
  /// ```json
  /// [1,2,3]
  /// ```
  final List<int>? ids;

  /// Tag objects the pets must match.
  final List<Tag>? owners;

  final String? cursor;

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

  /// Decides for this call only whether a failed attempt is sent again. It is
  /// asked before each retry that is still possible, with the attempt that
  /// failed and whether the SDK would retry it by its own rule, and its answer
  /// decides: `false` stops, `true` retries. It is not asked when no retry is
  /// left, when the body can be sent only once, when the timeout leaves no time
  /// for the wait, or after a timeout or a 401. What it throws ends the call. Null keeps
  /// the SDK's own rule.
  final bool Function(RetryInfo retry, bool byDefault)? shouldRetry;

  /// Query text appended after the encoded query parameters exactly as written, for a parameter
  /// the specification does not declare. It may hold only URL query characters and complete
  /// percent-encodings.
  final String? rawQuery;

  /// Fields the specification does not declare, merged into the top level of a
  /// JSON object body after the documented properties, in the order of the map.
  /// A key named like a documented property replaces its value where it stands.
  /// An operation with no request body sends the map as its whole JSON body; an
  /// empty or null map adds nothing. A body that is not a JSON object is refused
  /// with an `ArgumentError`.
  final Map<String, Object?>? rawBody;

  /// Cancels this call: a token that is already cancelled sends nothing, and
  /// one cancelled while the call runs aborts its request (and the token
  /// request it started). Either way the call raises `CancelledException`
  /// (`The call was cancelled`). Merged with the client-level token of
  /// `TransportOptions`; null leaves only that one.
  final CancellationToken? cancellationToken;

  const SearchPetsByOwnerOptions({
    required this.owner,
    this.tags,
    this.ids,
    this.owners,
    this.cursor,
    this.timeout,
    this.headers,
    this.maxRetries,
    this.shouldRetry,
    this.rawQuery,
    this.rawBody,
    this.cancellationToken,
  });

  /// Returns a copy of these options that continues the list at [cursor]: the
  /// same value for every other parameter and the same timeout, headers,
  /// retry count, retry decision, raw query, raw body and cancellation token. A paged list uses it to send
  /// each page with
  /// its own cursor.
  SearchPetsByOwnerOptions withCursor(String cursor) =>
      SearchPetsByOwnerOptions(
        owner: owner,
        tags: tags,
        ids: ids,
        owners: owners,
        cursor: cursor,
        timeout: timeout,
        headers: headers,
        maxRetries: maxRetries,
        shouldRetry: shouldRetry,
        rawQuery: rawQuery,
        rawBody: rawBody,
        cancellationToken: cancellationToken,
      );
}
