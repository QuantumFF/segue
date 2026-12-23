package com.quantumff.segue.core.model

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class SortKeyTest {
    @Test
    fun `a sort key ignores case and accents`() {
        assertThat(sortKey("Édith Piaf")).isEqualTo("edith piaf")
        assertThat(sortKey("E\u0301dith Piaf")).isEqualTo("edith piaf")
        assertThat(sortKey("BJÖRK")).isEqualTo("bjork")
        assertThat(sortKey("Şebnem İstanbul")).isEqualTo("sebnem istanbul")
        assertThat(sortKey("Ệ")).isEqualTo("e")
        assertThat(sortKey("Άλφα")).isEqualTo("αλφα")
        assertThat(sortKey("ΟΔΟΣ")).isEqualTo(sortKey("οδός"))
    }

    @Test
    fun `letters Unicode does not decompose become their base letters`() {
        assertThat(sortKey("Øystein")).isEqualTo("oystein")
        assertThat(sortKey("Ælla")).isEqualTo("aella")
        assertThat(sortKey("Œuvre")).isEqualTo("oeuvre")
        assertThat(sortKey("Straße")).isEqualTo("strasse")
        assertThat(sortKey("ẞ")).isEqualTo("ss")
        assertThat(sortKey("Łona")).isEqualTo("lona")
        assertThat(sortKey("Đorđe")).isEqualTo("dorde")
        assertThat(sortKey("Þór")).isEqualTo("thor")
        assertThat(sortKey("Ðe")).isEqualTo("de")
        assertThat(sortKey("Ａｂ ﬁ")).isEqualTo("ab fi")
    }

    @Test
    fun `other scripts keep their letters`() {
        assertThat(sortKey("Йогурт Ёлка")).isEqualTo("йогурт ёлка")
        assertThat(sortKey("ガガ")).isEqualTo("ガガ")
        assertThat(sortKey("한국")).isEqualTo("한국")
        assertThat(sortKey("किशोर")).isEqualTo("किशोर")
    }

    @Test
    fun `names without a leading letter have the initial #`() {
        listOf("2Pac", "٣", "(What's the Story)", "…And Justice", "~", "🎵 Song", "ʻ", " ", "", null).forEach {
            assertWithMessage("initial of <$it>").that(nameInitial(it)).isEqualTo("#")
        }
    }

    @Test
    fun `a letter of another script is its own initial`() {
        assertThat(nameInitial("кино")).isEqualTo("К")
        assertThat(nameInitial("йогурт")).isEqualTo("Й")
        assertThat(nameInitial("椎名林檎")).isEqualTo("椎")
        assertThat(nameInitial("がらくた")).isEqualTo("が")
        assertThat(nameInitial("한국")).isEqualTo("한")
        assertThat(nameInitial("𠮷田")).isEqualTo("𠮷")
        assertThat(nameInitial("ქართული")).isEqualTo("ქ")
    }

    /** The section index groups by the key's first character, so it must give the name's own initial. */
    @Test
    fun `every character's key folds to itself and gives the same initial as the name`() {
        val characters = (0..Character.MAX_CODE_POINT)
            .filter { Character.isDefined(it) && Character.getType(it) != Character.SURROGATE.toInt() }
            .map { String(Character.toChars(it)) }

        val unstable = characters.filter { character ->
            val name = character + "a"
            val key = sortKey(name)
            val first = key.substring(0, key.offsetByCodePoints(0, 1))
            sortKey(key) != key || nameInitial(key) != nameInitial(name) || nameInitial(first) != nameInitial(name)
        }

        assertThat(unstable).isEmpty()
    }
}
