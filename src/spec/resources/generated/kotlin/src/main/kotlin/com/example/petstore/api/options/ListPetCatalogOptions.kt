package com.example.petstore.api.options

import com.example.petstore.models.Bucket

/**
 * Options for the listPetCatalog operation.
 */
class ListPetCatalogOptions(
    /** Bucket to filter the catalog by, an integer enum with non-contiguous values */
    val bucket: Bucket? = null,
    /** The number of pets on a page */
    val limit: Int? = null,
    /** Where to continue, as returned in next_cursor of the previous page */
    val cursor: String? = null,
    /**
     * The end-to-end timeout of this call in milliseconds, in place of the client's
     * `TransportOptions.timeout`; null keeps the client's setting.
     */
    val timeout: Long? = null,
    /**
     * Headers sent with this call only; one replaces any header of the same name set
     * elsewhere. Null sends none.
     */
    val headers: Map<String, String>? = null,
    /**
     * How many times this call is sent again after a retryable failure, in place of the
     * client's `TransportOptions.maxRetries`; `0` disables retries and null keeps the
     * client's setting.
     */
    val maxRetries: Int? = null,
    /**
     * Query text appended after the encoded query parameters exactly as written, for a parameter
     * the specification does not declare. It may hold only URL query characters and complete
     * percent-encodings.
     */
    val rawQuery: String? = null,
) {
    /**
     * Returns a copy of these options with the given values: every parameter, the timeout, the retry
     * count, the headers and the raw query keep the value they have here unless a new one is passed. A paged list
     * uses it to send each page with its own cursor and leaves the caller's options untouched.
     */
    internal fun copy(
        bucket: Bucket? = this.bucket,
        limit: Int? = this.limit,
        cursor: String? = this.cursor,
        timeout: Long? = this.timeout,
        headers: Map<String, String>? = this.headers,
        maxRetries: Int? = this.maxRetries,
        rawQuery: String? = this.rawQuery,
    ): ListPetCatalogOptions =
        ListPetCatalogOptions(
            bucket = bucket,
            limit = limit,
            cursor = cursor,
            timeout = timeout,
            headers = headers,
            maxRetries = maxRetries,
            rawQuery = rawQuery,
        )
}
