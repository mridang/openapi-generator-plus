use crate::api_http_response::ResponseHeaders;
use crate::errors::SerializationException;

/// The headers the success response of the options_memo operation declares,
/// read in their declared types.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct OptionsMemoResponseHeaders {
    /// The `Allow` response header.
    allow: Option<String>,
}

impl OptionsMemoResponseHeaders {
    /// Reads the declared headers from the response headers, as
    /// `ApiResult::headers()` returns them; names are compared without case. A
    /// header that is absent is left `None`, and a value that does not parse as
    /// its declared type is a `SerializationException`. A list header reads every
    /// line and splits each on its commas; a `Set-Cookie` header is read line by
    /// line, since a cookie may contain a comma.
    pub fn from_headers(headers: &ResponseHeaders) -> Result<Self, SerializationException> {
        Ok(Self {
            allow: headers.get("Allow"),
        })
    }

    /// The `Allow` response header.
    pub fn allow(&self) -> Option<&str> {
        self.allow.as_deref()
    }
}
