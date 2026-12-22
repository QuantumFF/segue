package com.quantumff.segue.core.model

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * How many items in a row of a name-sorted list have a sort key starting with [keyStart]: its first
 * character as stored, empty or null for a missing name.
 */
data class InitialCount(val keyStart: String?, val count: Int)

/**
 * Where each initial starts in a name-sorted list of [itemCount] items, for the fast scroller
 * (DESIGN.md §4.2). [sections] are runs in list order, so an initial can come twice: digits start a
 * list under "#", and other symbols can end it under "#" too.
 */
data class SectionIndex(val sections: ImmutableList<Section> = persistentListOf(), val itemCount: Int = 0) {
    data class Section(val initial: String, val startIndex: Int)

    /** The initial the item at [index] is listed under; null in an empty list. */
    fun initialAt(index: Int): String? =
        sections.lastOrNull { it.startIndex <= index }?.initial ?: sections.firstOrNull()?.initial
}

/** The section index of a list with these [counts], in list order. Neighbours with one initial are one section. */
fun sectionIndex(counts: List<InitialCount>): SectionIndex {
    val sections = mutableListOf<SectionIndex.Section>()
    var start = 0
    counts.filter { it.count > 0 }.forEach { (keyStart, count) ->
        val initial = nameInitial(keyStart)
        if (sections.lastOrNull()?.initial != initial) sections += SectionIndex.Section(initial, start)
        start += count
    }
    return SectionIndex(sections.toImmutableList(), start)
}
