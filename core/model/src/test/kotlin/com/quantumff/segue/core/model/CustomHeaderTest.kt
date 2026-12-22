package com.quantumff.segue.core.model

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

class CustomHeaderTest {
    @Test
    fun `names that are HTTP tokens are accepted`() {
        val symbols = "!#$%&'*+-.^_`|~"
        listOf("Authorization", "CF-Access-Client-Secret", "x_token.v2", "User-Agent", "Cookie", symbols, " X ")
            .forEach { assertWithMessage(it).that(CustomHeader(it, "v").nameError).isNull() }
    }

    @Test
    fun `names that are not HTTP tokens are rejected`() {
        listOf("X Token", "X-Token:", "X\r\nHost", "Tökén", "(x)", "a/b", "\"q\"", ":authority")
            .forEach { assertWithMessage(it).that(CustomHeader(it, "v").nameError).isEqualTo(HeaderNameError.Invalid) }
        assertThat(CustomHeader("  ", "v").nameError).isEqualTo(HeaderNameError.Missing)
    }

    @Test
    fun `names the HTTP stack owns are rejected in any case`() {
        listOf(
            "Host", "content-length", "TRANSFER-ENCODING", "Connection", "Range", "If-Range", "Keep-Alive",
            "Proxy-Connection", "TE", "Trailer", "Upgrade", "Expect", "Accept-Encoding", "Content-Type",
            "Content-Encoding",
        ).forEach { assertWithMessage(it).that(CustomHeader(it, "v").nameError).isEqualTo(HeaderNameError.Reserved) }
    }

    @Test
    fun `values of printable ASCII and tabs are accepted`() {
        listOf("", "Basic dXNlcjpwYXNz", "a\tb", " ~!\"{} ")
            .forEach { assertWithMessage(it).that(CustomHeader("X", it).hasUnsendableValue).isFalse() }
    }

    @Test
    fun `values with line breaks, control characters or non-ASCII text are rejected`() {
        listOf("a\nb", "a\r", "token\n", "a\u0000b", "a\u007f", "sésame", "a\u00a0b", "🔑", "“quoted”")
            .forEach { assertWithMessage(it).that(CustomHeader("X", it).hasUnsendableValue).isTrue() }
    }

    @Test
    fun `rows left completely empty are dropped and the rest are trimmed`() {
        val options = AdvancedOptions(
            legacyAuth = true,
            customHeaders = persistentListOf(CustomHeader("", ""), CustomHeader(" X-Token ", " t0ken ")),
        )

        assertThat(options.hasHeaderErrors).isFalse()
        val trimmed = persistentListOf(CustomHeader("X-Token", "t0ken"))
        assertThat(options.withoutBlankHeaders())
            .isEqualTo(AdvancedOptions(legacyAuth = true, customHeaders = trimmed))
    }

    @Test
    fun `one bad header makes the options invalid`() {
        fun errors(header: CustomHeader) =
            AdvancedOptions(customHeaders = persistentListOf(CustomHeader("Ok", "v"), header)).hasHeaderErrors

        assertThat(errors(CustomHeader("", "v"))).isTrue()
        assertThat(errors(CustomHeader("Host", ""))).isTrue()
        assertThat(errors(CustomHeader("X", "é"))).isTrue()
        assertThat(errors(CustomHeader("X", ""))).isFalse()
    }
}
