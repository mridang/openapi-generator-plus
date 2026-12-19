
package com.example.petstore.api.options

import com.example.petstore.ResponseHeaders
import com.example.petstore.errors.SerializationException

/**
 * The headers the success response of the getMemo operation declares, read in their
 * declared types. Build one from the headers of an `ApiResult` with [from].
 */
class GetMemo404ResponseHeaders(
    /** The id of the failed request */
    val xRequestId: String? = null,
    /** The seconds after which the memo may exist */
    val retryAfter: Long? = null,
) {
    companion object {
        private val INTEGER = Regex("[+-]?[0-9]+")

        /**
         * Reads the declared headers from the response headers of a call, matching each name in
         * any letter case. A header the response does not carry stays null; a `Set-Cookie` row
         * takes every line, and an array header takes every line split on commas, each item trimmed.
         *
         * @param headers the response headers, as `ApiResult.headers` holds them
         * @return the declared headers in their declared types
         * @throws SerializationException when a declared header does not parse as its type
         */
        fun from(headers: ResponseHeaders): GetMemo404ResponseHeaders =
            GetMemo404ResponseHeaders(
                xRequestId = header(headers, "X-Request-Id"),
                retryAfter = header(headers, "Retry-After")?.let { parseLong("Retry-After", it) },
            )

        private fun header(
            headers: ResponseHeaders,
            name: String,
        ): String? = headers[name]

        private fun invalid(
            name: String,
            kind: String,
            value: String,
        ): SerializationException = SerializationException("Response header '$name' is not a valid $kind: '$value'")

        private fun parseLong(
            name: String,
            value: String,
        ): Long = value.takeIf { INTEGER.matches(it) }?.toLongOrNull() ?: throw invalid(name, "long", value)
    }
}
