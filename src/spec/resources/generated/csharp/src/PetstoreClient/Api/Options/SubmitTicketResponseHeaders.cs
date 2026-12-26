#nullable enable
namespace PetstoreClient.Api.Options;

/// <summary>
/// The response headers the success responses of the SubmitTicket operation declare, read in
/// their declared types.
/// </summary>
public sealed class SubmitTicketResponseHeaders
{
    private SubmitTicketResponseHeaders() { }

    /// <summary>The Set-Cookie response header, or null when the response does not carry it.</summary>
    public List<string>? SetCookie { get; private init; }

    /// <summary>
    /// Reads the declared headers from the raw response headers, such as
    /// <see cref="ApiResult{T}.Headers"/>. A header name is matched whatever its case, and a
    /// header the response does not carry stays null. A declared Set-Cookie header is the list of
    /// its lines, and every other header is its joined value.
    /// </summary>
    /// <param name="headers">The response headers.</param>
    /// <returns>The declared headers in their declared types.</returns>
    /// <exception cref="PetstoreClient.Errors.SerializationException">A header value does not parse as its declared type.</exception>
    public static SubmitTicketResponseHeaders From(ResponseHeaders headers)
    {
        ArgumentNullException.ThrowIfNull(headers);
        return new SubmitTicketResponseHeaders
        {
            SetCookie = headers.GetValues("Set-Cookie") is { Count: > 0 } header0
                ? [.. header0]
                : null,
        };
    }
}
