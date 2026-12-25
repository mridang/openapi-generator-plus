
package com.example.petstore.api.options

import com.example.petstore.ResponseHeaders
import com.example.petstore.errors.SerializationException
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/**
 * The headers the success response of the patchMemo operation declares, read in their
 * declared types. Build one from the headers of an `ApiResult` with [from].
 */
class PatchMemoResponseHeaders(
    /** The revision of the memo # A line that starts with a hash mark, which a comment reads as a marker. A line that closes * / early, and one that holds """ triple quotes. */
    val xRevision: Int? = null,
    /**
     * The labels of the memo
     * Example: `\["C:\users\Nina","* / *"\]`
     */
    val xLabels: List<String>? = null,
    /**
     * Whether the memo is archived
     * Example: `false`
     */
    val xArchived: Boolean? = null,
    /** When the memo expires */
    val xExpiresAt: OffsetDateTime? = null,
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
        fun from(headers: ResponseHeaders): PatchMemoResponseHeaders =
            PatchMemoResponseHeaders(
                xRevision = header(headers, "X-Revision")?.let { parseInteger("X-Revision", it) },
                xLabels =
                    headers
                        .getAll("X-Labels")
                        .takeIf { it.isNotEmpty() }
                        ?.flatMap { it.split(',') }
                        ?.map { it.trim() },
                xArchived = header(headers, "X-Archived")?.let { parseBoolean("X-Archived", it) },
                xExpiresAt = header(headers, "X-Expires-At")?.let { parseDateTime("X-Expires-At", it) },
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

        private fun parseInteger(
            name: String,
            value: String,
        ): Int = value.takeIf { INTEGER.matches(it) }?.toIntOrNull() ?: throw invalid(name, "integer", value)

        private fun parseDateTime(
            name: String,
            value: String,
        ): OffsetDateTime =
            try {
                com.example.petstore.ObjectSerializer
                    .parseDateTime(value)
            } catch (e: DateTimeParseException) {
                throw SerializationException("Response header '$name' is not a valid date-time: '$value'", e)
            }

        private fun parseBoolean(
            name: String,
            value: String,
        ): Boolean =
            when (value) {
                "true" -> true
                "false" -> false
                else -> throw invalid(name, "boolean", value)
            }
    }
}
