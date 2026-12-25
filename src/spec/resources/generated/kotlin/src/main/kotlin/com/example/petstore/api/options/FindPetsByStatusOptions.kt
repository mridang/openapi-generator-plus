package com.example.petstore.api.options

import java.time.LocalDate

/**
 * Options for the findPetsByStatus operation.
 */
class FindPetsByStatusOptions(
    /**
     * Status values that need to be considered for filter
     * Example — Available only: `available`
     * Example — Sold pets: `sold`
     *
     * @deprecated This parameter is deprecated.
     */
    @Deprecated("This parameter is deprecated.")
    val status: String? = null,
    /** Filter criteria as key-value pairs */
    val filter: Map<String, String>? = null,
    /** Only return pets born on or after this date */
    val bornAfter: LocalDate? = null,
    val n2ndPage: Int? = null,
    /** Reference date for the report */
    val reportDate: LocalDate? = null,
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
    /**
     * A field the specification does not declare, sent in the JSON object body of this call: it is
     * merged into the top level after the documented properties, in the order of the map, and a key
     * named like a documented property replaces its value. An operation with no request body sends it
     * as the whole body; a body that is not a JSON object refuses the call.
     */
    val rawBody: Map<String, Any?>? = null,
    /**
     * Decides for this call only whether a failed attempt is sent again. It is asked before each
     * retry that is still possible, with the attempt that failed and whether the SDK would retry it
     * by its own rule, and its answer decides: `false` stops, `true` retries. It is not asked when no
     * retry is left, when the body can be sent only once, when the timeout leaves no time for the
     * wait, or after a timeout or a 401. What it throws ends the call. Null keeps the SDK's own rule.
     */
    val shouldRetry: ((com.example.petstore.RetryInfo, Boolean) -> Boolean)? = null,
)
