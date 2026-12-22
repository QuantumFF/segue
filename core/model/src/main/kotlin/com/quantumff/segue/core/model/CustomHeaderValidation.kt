package com.quantumff.segue.core.model

import kotlinx.collections.immutable.toImmutableList

/** Why a header's name can't be used. */
enum class HeaderNameError {
    Missing,

    /** Not an HTTP token. */
    Invalid,

    /** The HTTP stack or the player sets it, and another value would break requests. */
    Reserved,
}

val CustomHeader.nameError: HeaderNameError?
    get() {
        val name = name.trim()
        return when {
            name.isEmpty() -> HeaderNameError.Missing
            !name.all { it.isTokenChar() } -> HeaderNameError.Invalid
            name.lowercase() in RESERVED_NAMES -> HeaderNameError.Reserved
            else -> null
        }
    }

/** Whether the value holds something a header can't carry: a line break, a control or non-ASCII character. */
val CustomHeader.hasUnsendableValue: Boolean
    get() = value.any { it != '\t' && it !in ' '..'~' }

/** Whether connecting or saving must wait for the user to fix a header. */
val AdvancedOptions.hasHeaderErrors: Boolean
    get() = customHeaders.any { !it.isBlank && (it.nameError != null || it.hasUnsendableValue) }

/** What to connect with and store: rows the user never filled in are gone, the rest trimmed. */
fun AdvancedOptions.withoutBlankHeaders(): AdvancedOptions = copy(
    customHeaders = customHeaders
        .filterNot { it.isBlank }
        .map { CustomHeader(it.name.trim(), it.value.trim(' ', '\t')) }
        .toImmutableList(),
)

private val CustomHeader.isBlank: Boolean get() = name.isBlank() && value.isEmpty()

/** RFC 9110 §5.6.2 `tchar`. */
private fun Char.isTokenChar() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this in TOKEN_SYMBOLS

private const val TOKEN_SYMBOLS = "!#$%&'*+-.^_`|~"

private val RESERVED_NAMES = setOf(
    // Addressing, framing and the connection itself.
    "host",
    "content-length",
    "content-type",
    "content-encoding",
    "transfer-encoding",
    "connection",
    "keep-alive",
    "proxy-connection",
    "te",
    "trailer",
    "upgrade",
    "expect",
    // Seeking in a stream, and the compression OkHttp undoes only when it asked for it.
    "range",
    "if-range",
    "accept-encoding",
)
