use crate::body_source::BodySource;
use crate::models::*;
use std::collections::HashMap;
use std::time::Duration;

/// Options for the upload_pet_document operation.
#[derive(Debug, Clone)]
pub struct UploadPetDocumentOptions {
    pub file: BodySource,
    pub document_type: Option<String>,
    pub notes: Option<String>,
    pub is_primary: Option<bool>,
    pub page_count: Option<i64>,
    pub taken_at: Option<crate::date_time::DateTime>,
    pub swatch: Option<Swatch>,
    /// Replaces the client's end-to-end timeout for this call. Zero is refused
    /// with `ConfigurationException::InvalidTimeout` before anything is sent.
    pub timeout: Option<Duration>,
    /// Replaces the client's retry budget for this call; `Some(0)` turns the
    /// retries off.
    pub max_retries: Option<u32>,
    /// Decides for this call whether a failed attempt is sent again; `None` keeps the
    /// SDK's own rule.
    pub should_retry: Option<crate::call_hook::ShouldRetry>,
    /// Headers added to this call. They win over the client's default headers
    /// and the operation's header parameters; the authentication headers are
    /// applied after them.
    pub headers: HashMap<String, String>,
    /// Query text appended after the encoded query parameters exactly as
    /// written, for a parameter the specification does not declare. It may hold
    /// only URL query characters and complete percent-encodings.
    pub raw_query: Option<String>,
    /// Fields added to the top level of the JSON object body after the documented
    /// properties, in the order given, for a field the specification does not
    /// declare. A name equal to the wire name of a documented property replaces its
    /// value where it stands. On an operation with no request body the fields are
    /// the whole body, sent as `application/json`; an empty list adds nothing.
    pub raw_body: Option<Vec<(String, crate::json_value::JsonValue)>>,
    /// The names, in any case, of default headers this call leaves out: it is sent as
    /// if neither the configuration nor the transport options held them. A header the
    /// call sets itself, and the credential of the client, are still sent.
    pub omit_headers: Vec<String>,
    /// An absolute http or https URL that takes the place of the base URL, the path
    /// and the documented query. See the setter of the same name.
    pub request_url: Option<String>,
}

impl UploadPetDocumentOptions {
    /// Creates a new UploadPetDocumentOptions, requiring every required parameter up front.
    ///
    /// Required fields are taken as constructor arguments so they cannot be
    /// silently omitted; optional fields start as `None` and are populated via
    /// the chained setters below.
    pub fn new(file: BodySource) -> Self {
        Self {
            file,
            document_type: None,
            notes: None,
            is_primary: None,
            page_count: None,
            taken_at: None,
            swatch: None,
            timeout: None,
            max_retries: None,
            should_retry: None,
            headers: HashMap::new(),
            raw_query: None,
            raw_body: None,
            omit_headers: Vec::new(),
            request_url: None,
        }
    }

    /// Sets the document_type field.
    pub fn document_type(mut self, document_type: String) -> Self {
        self.document_type = Some(document_type);
        self
    }

    /// Sets the notes field.
    pub fn notes(mut self, notes: String) -> Self {
        self.notes = Some(notes);
        self
    }

    /// Sets the is_primary field.
    pub fn is_primary(mut self, is_primary: bool) -> Self {
        self.is_primary = Some(is_primary);
        self
    }

    /// Sets the page_count field.
    pub fn page_count(mut self, page_count: i64) -> Self {
        self.page_count = Some(page_count);
        self
    }

    /// Sets the taken_at field.
    pub fn taken_at(mut self, taken_at: crate::date_time::DateTime) -> Self {
        self.taken_at = Some(taken_at);
        self
    }

    /// Sets the swatch field.
    pub fn swatch(mut self, swatch: Swatch) -> Self {
        self.swatch = Some(swatch);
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

    /// Decides for this call only whether a failed attempt is sent again. The closure is
    /// asked before each retry that is still possible, with the attempt that failed and
    /// whether the SDK would retry it by its own rule, and its answer decides: `false`
    /// stops, `true` retries. It is not asked when no retry is left, when the body can be
    /// sent only once, when the timeout leaves no time for the wait, or after a timeout or a 401.
    /// It runs inline in the call's task, so it must not block, and a panic in it unwinds
    /// to the caller.
    pub fn should_retry(
        mut self,
        should_retry: impl Fn(&crate::call_hook::RetryInfo<'_>, bool) -> bool + Send + Sync + 'static,
    ) -> Self {
        self.should_retry = Some(crate::call_hook::ShouldRetry::new(should_retry));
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

    /// Sets fields added to the top level of the JSON object body after the
    /// documented properties, in the order given, for a field the specification does
    /// not declare. A name equal to the wire name of a documented property replaces
    /// its value where it stands; a `null` value is sent as JSON `null`. On an
    /// operation with no request body the fields are the whole body, sent as
    /// `application/json`; an empty list adds nothing. A body that is not a JSON
    /// object (a form, multipart, binary, array or scalar body) is refused with
    /// `ConfigurationException::InvalidRawBody` before the request is sent.
    pub fn raw_body(mut self, raw_body: Vec<(String, crate::json_value::JsonValue)>) -> Self {
        self.raw_body = Some(raw_body);
        self
    }

    /// Leaves default headers out of this call: it is sent as if neither the
    /// configuration nor the transport options held a header of these names, in any
    /// case. A header the call sets itself, and the credential of the client, are still
    /// sent. A name that no default header has does nothing. The names of several calls
    /// add up.
    pub fn omit_headers(mut self, names: &[&str]) -> Self {
        self.omit_headers
            .extend(names.iter().map(|name| name.to_string()));
        self
    }

    /// Sends this call to an absolute http or https URL that the server returned, such
    /// as a saved link or a delta link, and still returns the typed result of the
    /// operation. The URL takes the place of the base URL, the path and the documented
    /// query, so the path and query arguments of the call are not sent. The credential
    /// of the client is sent only when the URL has the origin (scheme, host and port) of
    /// the base URL. On a `_pages` method the URL is the first page. Any other text is
    /// refused with `ConfigurationException::InvalidRequestUrl` before the request is sent.
    pub fn request_url(mut self, request_url: &str) -> Self {
        self.request_url = Some(request_url.to_string());
        self
    }

    /// The per-call settings the transport layer applies.
    pub(crate) fn call_options(&self) -> crate::api::base_api::CallOptions {
        crate::api::base_api::CallOptions {
            timeout: self.timeout,
            max_retries: self.max_retries,
            should_retry: self.should_retry.clone(),
            headers: self.headers.clone(),
            raw_query: self.raw_query.clone(),
            raw_body: self.raw_body.clone(),
            idle_timeout: None,
            cancellation_token: None,
            omit_headers: self.omit_headers.clone(),
            request_url: self.request_url.clone(),
        }
    }
}
