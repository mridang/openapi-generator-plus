use crate::api_http_response::ResponseHeaders;
use crate::errors::SerializationException;

/// The headers the success response of the list_pet_feed operation declares,
/// read in their declared types.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct ListPetFeedResponseHeaders {
    /// The next page as rel="next", when there is one
    link: Option<String>,
}

impl ListPetFeedResponseHeaders {
    /// Reads the declared headers from the response headers, as
    /// `ApiResult::headers()` returns them; names are compared without case. A
    /// header that is absent is left `None`, and a value that does not parse as
    /// its declared type is a `SerializationException`. A list header reads every
    /// line and splits each on its commas; a `Set-Cookie` header is read line by
    /// line, since a cookie may contain a comma.
    pub fn from_headers(headers: &ResponseHeaders) -> Result<Self, SerializationException> {
        Ok(Self {
            link: headers.get("Link"),
        })
    }

    /// The next page as rel="next", when there is one
    pub fn link(&self) -> Option<&str> {
        self.link.as_deref()
    }
}
