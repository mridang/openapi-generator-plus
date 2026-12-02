#nullable enable
namespace PetstoreClient.Api.Options;

/// <summary>
/// The response headers the success responses of the OptionsMemo operation declare, read in
/// their declared types.
/// </summary>
public sealed class OptionsMemoResponseHeaders
{
    private OptionsMemoResponseHeaders() { }

    /// <summary>The Allow response header, or null when the response does not carry it.</summary>
    public string? Allow { get; private init; }

    /// <summary>
    /// Reads the declared headers from the raw response headers, such as
    /// <see cref="ApiResult{T}.Headers"/>. A header name is matched whatever its case, and a
    /// header the response does not carry stays null. A declared Set-Cookie header is the list of
    /// its lines, and every other header is its joined value.
    /// </summary>
    /// <param name="headers">The response headers.</param>
    /// <returns>The declared headers in their declared types.</returns>
    /// <exception cref="PetstoreClient.Errors.SerializationException">A header value does not parse as its declared type.</exception>
    public static OptionsMemoResponseHeaders From(ResponseHeaders headers)
    {
        ArgumentNullException.ThrowIfNull(headers);
        return new OptionsMemoResponseHeaders
        {
            Allow = ResponseHeaders.FirstOf(headers.GetValues("Allow")) is string header0
                ? header0
                : null,
        };
    }
}
