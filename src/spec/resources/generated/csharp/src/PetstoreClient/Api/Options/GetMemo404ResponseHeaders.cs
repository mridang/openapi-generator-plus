#nullable enable
namespace PetstoreClient.Api.Options;

/// <summary>
/// The response headers the success responses of the GetMemo operation declare, read in
/// their declared types.
/// </summary>
public sealed class GetMemo404ResponseHeaders
{
    private GetMemo404ResponseHeaders() { }

    /// <summary>The id of the failed request</summary>
    public string? XRequestId { get; private init; }

    /// <summary>The seconds after which the memo may exist</summary>
    public int? RetryAfter { get; private init; }

    /// <summary>
    /// Reads the declared headers from the raw response headers, such as
    /// <see cref="ApiResult{T}.Headers"/>. A header name is matched whatever its case, and a
    /// header the response does not carry stays null. A declared Set-Cookie header is the list of
    /// its lines, and every other header is its joined value.
    /// </summary>
    /// <param name="headers">The response headers.</param>
    /// <returns>The declared headers in their declared types.</returns>
    /// <exception cref="PetstoreClient.Errors.SerializationException">A header value does not parse as its declared type.</exception>
    public static GetMemo404ResponseHeaders From(ResponseHeaders headers)
    {
        ArgumentNullException.ThrowIfNull(headers);
        return new GetMemo404ResponseHeaders
        {
            XRequestId = ResponseHeaders.FirstOf(headers.GetValues("X-Request-Id"))
                is string header0
                ? header0
                : null,
            RetryAfter = ResponseHeaders.FirstOf(headers.GetValues("Retry-After")) is string header1
                ? int.TryParse(
                    header1,
                    System.Globalization.NumberStyles.AllowLeadingSign,
                    System.Globalization.CultureInfo.InvariantCulture,
                    out int header1Value
                )
                    ? header1Value
                    : throw Invalid("Retry-After", "long", header1)
                : null,
        };
    }

    /// <summary>The error raised for a header value that does not parse as its declared type.</summary>
    private static PetstoreClient.Errors.SerializationException Invalid(
        string name,
        string kind,
        string value
    )
    {
        return new PetstoreClient.Errors.SerializationException(
            "Response header '" + name + "' is not a valid " + kind + ": '" + value + "'"
        );
    }
}
