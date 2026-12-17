
package com.example.petstore.api.options

import com.example.petstore.ResponseHeaders
import com.example.petstore.errors.SerializationException

/**
 * The headers the success response of the submitTicket operation declares, read in their
 * declared types. Build one from the headers of an `ApiResult` with [from].
 */
class SubmitTicketResponseHeaders(
    /** The `Set-Cookie` response header; null when the response does not carry it. */
    val setCookie: List<String>? = null,
) {
    companion object {
        /**
         * Reads the declared headers from the response headers of a call, matching each name in
         * any letter case. A header the response does not carry stays null; a `Set-Cookie` row
         * takes every line, and an array header takes every line split on commas, each item trimmed.
         *
         * @param headers the response headers, as `ApiResult.headers` holds them
         * @return the declared headers in their declared types
         * @throws SerializationException when a declared header does not parse as its type
         */
        fun from(headers: ResponseHeaders): SubmitTicketResponseHeaders =
            SubmitTicketResponseHeaders(
                setCookie = headers.getAll("Set-Cookie").takeIf { it.isNotEmpty() },
            )

        private fun header(
            headers: ResponseHeaders,
            name: String,
        ): String? = headers[name]
    }
}
