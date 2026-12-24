use crate::api_http_response::ResponseHeaders;
use crate::errors::SerializationException;

/// The headers the success response of the head_memo operation declares,
/// read in their declared types.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct HeadMemoResponseHeaders {
    /// The revision of the memo
    /// # A line that starts with a hash mark, which a comment reads as a marker.
    /// A line that closes */ early, and one that holds """ triple quotes.
    x_revision: Option<i32>,
}

/// The error for a header value that does not parse as its declared type.
fn invalid(name: &str, kind: &str, value: &str) -> SerializationException {
    SerializationException::new(
        format!(
            "Response header '{}' is not a valid {}: '{}'",
            name, kind, value
        ),
        None,
    )
}

impl HeadMemoResponseHeaders {
    /// Reads the declared headers from the response headers, as
    /// `ApiResult::headers()` returns them; names are compared without case. A
    /// header that is absent is left `None`, and a value that does not parse as
    /// its declared type is a `SerializationException`. A list header reads every
    /// line and splits each on its commas; a `Set-Cookie` header is read line by
    /// line, since a cookie may contain a comma.
    pub fn from_headers(headers: &ResponseHeaders) -> Result<Self, SerializationException> {
        Ok(Self {
            x_revision: headers
                .get("X-Revision")
                .as_deref()
                .map(|item| {
                    item.parse::<i32>()
                        .map_err(|_| invalid("X-Revision", "integer", item))
                })
                .transpose()?,
        })
    }

    /// The revision of the memo
    /// # A line that starts with a hash mark, which a comment reads as a marker.
    /// A line that closes */ early, and one that holds """ triple quotes.
    pub fn x_revision(&self) -> Option<i32> {
        self.x_revision
    }
}
