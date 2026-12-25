#nullable enable
using PetstoreClient.Models;

namespace PetstoreClient.Api.Options;

/// <summary>
/// Options for the SearchPetsByOwner operation.
/// </summary>
public sealed class SearchPetsByOwnerOptions
{
    /// <summary>The owner of the pets to search for; a manager is written `\"the boss\"` in the records.</summary>
    /// <example>Example: Ada</example>
    public required string Owner { get; init; }

    /// <summary>Tags the pets must carry.</summary>
    /// <example>Example: ["red","blue"]</example>
    public List<string>? Tags { get; init; }

    /// <summary>Pet ids to match.</summary>
    /// <example>Example: [1,2,3]</example>
    public List<long>? Ids { get; init; }

    /// <summary>Tag objects the pets must match.</summary>
    public List<Tag>? Owners { get; init; }

    public string? Cursor { get; init; }

    /// <summary>
    /// End-to-end timeout in milliseconds for this call only: it replaces
    /// <see cref="TransportOptions.Timeout"/> and must be greater than zero.
    /// When null the transport's timeout applies.
    /// </summary>
    public int? Timeout { get; init; }

    /// <summary>
    /// Extra request headers for this call only. They are sent after the
    /// default and authentication headers and replace a header of the same
    /// name, whatever its casing.
    /// </summary>
    public IReadOnlyDictionary<string, string>? Headers
    {
        get => _headers;
        init => _headers = value is null ? null : new Dictionary<string, string>(value);
    }

    private readonly IReadOnlyDictionary<string, string>? _headers;

    /// <summary>
    /// Maximum number of retries for this call only: it replaces
    /// <see cref="TransportOptions.MaxRetries"/>, and 0 turns retries off.
    /// When null the transport's setting applies.
    /// </summary>
    public int? MaxRetries { get; init; }

    /// <summary>
    /// Decides for this call only whether a failed attempt is sent again. It is asked before each
    /// retry that is still possible, with the attempt that failed and whether the SDK would retry it
    /// by its own rule, and its answer decides: false stops, true retries. It is not asked when no
    /// retry is left, when the body can be sent only once, when the timeout leaves no time for the
    /// wait, or after a timeout or a 401. What it throws ends the call. When null the rule of the SDK applies.
    /// </summary>
    public Func<RetryInfo, bool, bool>? ShouldRetry { get; init; }

    /// <summary>
    /// Query text appended after the encoded query parameters exactly as written, for a
    /// parameter the specification does not declare. It may hold only URL query characters
    /// and complete percent-encodings.
    /// </summary>
    public string? RawQuery { get; init; }

    /// <summary>
    /// Extra fields for the JSON request body of this call only, for a field the specification
    /// does not declare. They are merged into the top level of a JSON object body after the
    /// documented properties, in the order of the map, and a key named like a documented
    /// property replaces its value. A call with no request body sends the map as its whole
    /// JSON body; an empty map adds nothing. A body that is not a JSON object is refused.
    /// </summary>
    public IReadOnlyDictionary<string, object?>? RawBody
    {
        get => _rawBody;
        init => _rawBody = value is null ? null : new Dictionary<string, object?>(value);
    }

    private readonly IReadOnlyDictionary<string, object?>? _rawBody;

    /// <summary>
    /// Returns a copy of these options that starts at another cursor: the same value for every
    /// other parameter, the same timeout, retry count, retry decision, headers, raw query and raw
    /// body. A paged list uses it to send each page with its own cursor.
    /// </summary>
    /// <param name="cursor">The cursor of the copy.</param>
    internal SearchPetsByOwnerOptions WithCursor(string? cursor)
    {
        return new SearchPetsByOwnerOptions
        {
            Owner = this.Owner,
            Tags = this.Tags,
            Ids = this.Ids,
            Owners = this.Owners,
            Cursor = cursor,
            Timeout = this.Timeout,
            Headers = this.Headers,
            MaxRetries = this.MaxRetries,
            ShouldRetry = this.ShouldRetry,
            RawQuery = this.RawQuery,
            RawBody = this.RawBody,
        };
    }
}
