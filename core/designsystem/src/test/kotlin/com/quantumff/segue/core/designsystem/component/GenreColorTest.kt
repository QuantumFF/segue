package com.quantumff.segue.core.designsystem.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GenreColorTest {
    @Test
    fun `a genre keeps its color however its name is capitalised`() {
        assertThat(genreColor("Rock", isDark = true)).isEqualTo(genreColor(" rock", isDark = true))
    }

    @Test
    fun `genres get different colors`() {
        val names = listOf("Rock", "Jazz", "Electronic", "Hip-Hop", "Ambient", "Classical")
        assertThat(names.map { genreColor(it, isDark = true) }.toSet()).hasSize(names.size)
    }
}
