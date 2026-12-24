use crate::api_http_response::ResponseHeaders;
use crate::errors::SerializationException;

/// The headers the success response of the submit_ticket operation declares,
/// read in their declared types.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct SubmitTicketResponseHeaders {
    /// The `Set-Cookie` response header.
    set_cookie: Option<Vec<String>>,
}

impl SubmitTicketResponseHeaders {
    /// Reads the declared headers from the response headers, as
    /// `ApiResult::headers()` returns them; names are compared without case. A
    /// header that is absent is left `None`, and a value that does not parse as
    /// its declared type is a `SerializationException`. A list header reads every
    /// line and splits each on its commas; a `Set-Cookie` header is read line by
    /// line, since a cookie may contain a comma.
    pub fn from_headers(headers: &ResponseHeaders) -> Result<Self, SerializationException> {
        Ok(Self {
            set_cookie: Some(headers.get_all("Set-Cookie")).filter(|lines| !lines.is_empty()),
        })
    }

    /// The `Set-Cookie` response header.
    pub fn set_cookie(&self) -> Option<&[String]> {
        self.set_cookie.as_deref()
    }
}
