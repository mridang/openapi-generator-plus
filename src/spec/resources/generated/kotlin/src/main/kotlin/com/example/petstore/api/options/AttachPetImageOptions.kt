package com.example.petstore.api.options

import com.example.petstore.BodySource

/**
 * Options for the attachPetImage operation.
 */
class AttachPetImageOptions(
    val image: BodySource,
    val note: String? = null,
    /** The content type of the image part, one of those its encoding declares. */
    val imageContentType: String? = null,
    /** The value of the X-Note-Id header of the note part. */
    val noteXNoteId: String? = null,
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
)
