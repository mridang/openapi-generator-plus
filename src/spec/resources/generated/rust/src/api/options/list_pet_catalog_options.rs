use crate::models::*;
use std::collections::HashMap;
use std::time::Duration;

/// Options for the list_pet_catalog operation.
#[derive(Debug, Clone, Default)]
pub struct ListPetCatalogOptions {
    /// Bucket to filter the catalog by, an integer enum with non-contiguous values
    pub bucket: Option<Bucket>,
    /// The number of pets on a page
    pub limit: Option<i32>,
    /// Where to continue, as returned in next_cursor of the previous page
    pub cursor: Option<String>,
    /// Replaces the client's end-to-end timeout for this call. Zero is refused
    /// with `ConfigurationException::InvalidTimeout` before anything is sent.
    pub timeout: Option<Duration>,
    /// Replaces the client's retry budget for this call; `Some(0)` turns the
    /// retries off.
    pub max_retries: Option<u32>,
    /// Headers added to this call. They win over the client's default headers
    /// and the operation's header parameters; the authentication headers are
    /// applied after them.
    pub headers: HashMap<String, String>,
    /// Query text appended after the encoded query parameters exactly as
    /// written, for a parameter the specification does not declare. It may hold
    /// only URL query characters and complete percent-encodings.
    pub raw_query: Option<String>,
}

impl ListPetCatalogOptions {
    /// Creates a new ListPetCatalogOptions with default values.
    pub fn new() -> Self {
        Self::default()
    }

    /// Sets the bucket field.
    pub fn bucket(mut self, bucket: Bucket) -> Self {
        self.bucket = Some(bucket);
        self
    }

    /// Sets the limit field.
    pub fn limit(mut self, limit: i32) -> Self {
        self.limit = Some(limit);
        self
    }

    /// Sets the cursor field.
    pub fn cursor(mut self, cursor: String) -> Self {
        self.cursor = Some(cursor);
        self
    }

    /// Sets the end-to-end timeout of this call, replacing the client's.
    pub fn timeout(mut self, timeout: Duration) -> Self {
        self.timeout = Some(timeout);
        self
    }

    /// Sets the retry budget of this call, replacing the client's.
    pub fn max_retries(mut self, max_retries: u32) -> Self {
        self.max_retries = Some(max_retries);
        self
    }

    /// Adds one header to this call, replacing an earlier one of the same name.
    pub fn header(mut self, name: &str, value: &str) -> Self {
        self.headers.insert(name.to_string(), value.to_string());
        self
    }

    /// Sets query text appended after the encoded query parameters exactly as
    /// written, for a parameter the specification does not declare. It may hold
    /// only URL query characters and complete percent-encodings; anything else is
    /// refused with `ConfigurationException::InvalidRawQuery` before the request is
    /// sent. An empty value adds nothing.
    pub fn raw_query(mut self, raw_query: &str) -> Self {
        self.raw_query = Some(raw_query.to_string());
        self
    }

    /// The per-call settings the transport layer applies.
    pub(crate) fn call_options(&self) -> crate::api::base_api::CallOptions {
        crate::api::base_api::CallOptions {
            timeout: self.timeout,
            max_retries: self.max_retries,
            headers: self.headers.clone(),
            raw_query: self.raw_query.clone(),
            idle_timeout: None,
        }
    }
}
