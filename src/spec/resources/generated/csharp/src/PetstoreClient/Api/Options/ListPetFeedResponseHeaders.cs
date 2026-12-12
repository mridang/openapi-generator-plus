#nullable enable
namespace PetstoreClient.Api.Options;

/// <summary>
/// The response headers the success responses of the ListPetFeed operation declare, read in
/// their declared types.
/// </summary>
public sealed class ListPetFeedResponseHeaders
{
    private ListPetFeedResponseHeaders() { }

    /// <summary>The next page as rel=\"next\", when there is one</summary>
    public string? Link { get; private init; }

    /// <summary>
    /// Reads the declared headers from the raw response headers, such as
    /// <see cref="ApiResult{T}.Headers"/>. A header name is matched whatever its case, and a
    /// header the response does not carry stays null. A declared Set-Cookie header is the list of
    /// its lines, and every other header is its joined value.
    /// </summary>
    /// <param name="headers">The response headers.</param>
    /// <returns>The declared headers in their declared types.</returns>
    /// <exception cref="PetstoreClient.Errors.SerializationException">A header value does not parse as its declared type.</exception>
    public static ListPetFeedResponseHeaders From(ResponseHeaders headers)
    {
        ArgumentNullException.ThrowIfNull(headers);
        return new ListPetFeedResponseHeaders
        {
            Link = ResponseHeaders.FirstOf(headers.GetValues("Link")) is string header0
                ? header0
                : null,
        };
    }
}
