use crate::api_http_response::ResponseHeaders;
use crate::errors::SerializationException;

/// The headers the success response of the get_memo operation declares,
/// read in their declared types.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct GetMemoServerResponseHeaders {
    /// The trace of the failed request
    x_trace_id: Option<String>,
}

impl GetMemoServerResponseHeaders {
    /// Reads the declared headers from the response headers, as
    /// `ApiResult::headers()` returns them; names are compared without case. A
    /// header that is absent is left `None`, and a value that does not parse as
    /// its declared type is a `SerializationException`. A list header reads every
    /// line and splits each on its commas; a `Set-Cookie` header is read line by
    /// line, since a cookie may contain a comma.
    pub fn from_headers(headers: &ResponseHeaders) -> Result<Self, SerializationException> {
        Ok(Self {
            x_trace_id: headers.get("X-Trace-Id"),
        })
    }

    /// The trace of the failed request
    pub fn x_trace_id(&self) -> Option<&str> {
        self.x_trace_id.as_deref()
    }
}
