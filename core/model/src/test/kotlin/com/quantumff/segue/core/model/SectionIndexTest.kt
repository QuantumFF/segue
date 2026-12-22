package com.quantumff.segue.core.model

import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.SectionIndex.Section
import org.junit.Test

class SectionIndexTest {
    @Test
    fun `counts become the index each initial starts at`() {
        val index = sectionIndex(listOf(InitialCount("a", 3), InitialCount("b", 1), InitialCount("d", 2)))

        assertThat(index.sections).containsExactly(Section("A", 0), Section("B", 3), Section("D", 4)).inOrder()
        assertThat(index.itemCount).isEqualTo(6)
    }

    @Test
    fun `missing names, digits and symbols in a row are one section`() {
        val index = sectionIndex(
            listOf(
                InitialCount(null, 1),
                InitialCount("", 1),
                InitialCount("(", 2),
                InitialCount("4", 3),
                InitialCount("a", 1),
            ),
        )

        assertThat(index.sections).containsExactly(Section("#", 0), Section("A", 7)).inOrder()
    }

    @Test
    fun `an initial that comes back later is its own section`() {
        // Symbols after the letters, and a key stored before accents were folded.
        val index = sectionIndex(
            listOf(InitialCount("1", 2), InitialCount("e", 2), InitialCount("~", 1), InitialCount("é", 1)),
        )

        assertThat(index.sections)
            .containsExactly(Section("#", 0), Section("E", 2), Section("#", 4), Section("E", 5)).inOrder()
    }

    @Test
    fun `each item has the initial of its section`() {
        val index = sectionIndex(listOf(InitialCount("a", 2), InitialCount("b", 1)))

        assertThat((0..2).map(index::initialAt)).containsExactly("A", "A", "B").inOrder()
        // The list can briefly be longer than the index.
        assertThat(index.initialAt(9)).isEqualTo("B")
        assertThat(sectionIndex(emptyList()).initialAt(0)).isNull()
    }
}
