use crate::api_http_response::ResponseHeaders;
use crate::errors::SerializationException;

/// The headers the success response of the patch_memo operation declares,
/// read in their declared types.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct PatchMemoResponseHeaders {
    /// The revision of the memo
    /// # A line that starts with a hash mark, which a comment reads as a marker.
    /// A line that closes */ early, and one that holds """ triple quotes.
    x_revision: Option<i32>,
    /// The labels of the memo
    /// Example:
    /// ```json
    /// ["C:\\users\\Nina","*/*"]
    /// ```
    x_labels: Option<Vec<String>>,
    /// Whether the memo is archived
    /// Example:
    /// ```json
    /// false
    /// ```
    x_archived: Option<bool>,
    /// When the memo expires
    x_expires_at: Option<crate::date_time::DateTime>,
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

impl PatchMemoResponseHeaders {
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
            x_labels: Some(headers.get_all("X-Labels"))
                .filter(|lines| !lines.is_empty())
                .map(|lines| {
                    lines
                        .iter()
                        .flat_map(|line| line.split(','))
                        .map(|item| item.trim().to_string())
                        .collect()
                }),
            x_archived: headers
                .get("X-Archived")
                .as_deref()
                .map(|item| match item {
                    "true" => Ok(true),
                    "false" => Ok(false),
                    _ => Err(invalid("X-Archived", "boolean", item)),
                })
                .transpose()?,
            x_expires_at: headers
                .get("X-Expires-At")
                .as_deref()
                .map(|item| {
                    item.parse::<crate::date_time::DateTime>()
                        .map_err(|_| invalid("X-Expires-At", "date-time", item))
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

    /// The labels of the memo
    /// Example:
    /// ```json
    /// ["C:\\users\\Nina","*/*"]
    /// ```
    pub fn x_labels(&self) -> Option<&[String]> {
        self.x_labels.as_deref()
    }

    /// Whether the memo is archived
    /// Example:
    /// ```json
    /// false
    /// ```
    pub fn x_archived(&self) -> Option<bool> {
        self.x_archived
    }

    /// When the memo expires
    pub fn x_expires_at(&self) -> Option<crate::date_time::DateTime> {
        self.x_expires_at
    }
}
