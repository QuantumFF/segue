package com.quantumff.segue.core.model

import java.lang.Character.UnicodeScript
import java.text.Normalizer

/** The [nameInitial] of names that start with a digit or symbol, and of missing names. */
const val NO_LETTER_INITIAL = "#"

/**
 * Folds [name] into the key the Library sorts it by: lowercase, with Latin and Greek letters
 * reduced to their base letters, so "Édith" sorts among the E's and "Øystein" among the O's.
 *
 * Other scripts keep their marks, which there make another letter (Й is not И). Folding a key again
 * changes nothing.
 */
fun sortKey(name: String): String {
    val decomposed = Normalizer.normalize(name, Normalizer.Form.NFD).withPlainLatin()
    val folded = buildString(decomposed.length) {
        var dropsMarks = true
        decomposed.forEachCodePoint { codePoint ->
            if (!isMark(codePoint)) {
                dropsMarks = !Character.isLetter(codePoint) || UnicodeScript.of(codePoint) in MARK_FREE_SCRIPTS
                val lower = Character.toLowerCase(codePoint)
                BASE_LETTERS[lower]?.let(::append) ?: appendCodePoint(lower)
            } else if (!dropsMarks) {
                appendCodePoint(codePoint)
            }
        }
    }
    return Normalizer.normalize(folded, Normalizer.Form.NFC)
}

/**
 * The capital letter [name] is listed under, or [NO_LETTER_INITIAL]. Taken from the [sortKey], so it
 * follows the order of the list: a raw name, its key and the key's first character all give the same
 * initial.
 */
fun nameInitial(name: String?): String {
    val first = name?.let(::sortKey)?.takeIf { it.isNotEmpty() }?.codePointAt(0) ?: return NO_LETTER_INITIAL
    val isInitial = Character.isLetter(first) && Character.getType(first) != Character.MODIFIER_LETTER.toInt()
    // Title case is upper case, except where capitals are not used to start a name (Georgian).
    return if (isInitial) String(Character.toChars(Character.toTitleCase(first))) else NO_LETTER_INITIAL
}

/** Full-width Latin letters and Latin ligatures as plain letters. Only Latin: NFKD would split other scripts. */
private fun String.withPlainLatin(): String = buildString(length) {
    this@withPlainLatin.forEachCodePoint { codePoint ->
        if (codePoint > MAX_ASCII && UnicodeScript.of(codePoint) == UnicodeScript.LATIN) {
            append(Normalizer.normalize(String(Character.toChars(codePoint)), Normalizer.Form.NFKD))
        } else {
            appendCodePoint(codePoint)
        }
    }
}

private inline fun String.forEachCodePoint(action: (Int) -> Unit) {
    var index = 0
    while (index < length) {
        val codePoint = codePointAt(index)
        action(codePoint)
        index += Character.charCount(codePoint)
    }
}

private fun isMark(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
    Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
    else -> false
}

private const val MAX_ASCII = 0x7F

private val MARK_FREE_SCRIPTS = setOf(UnicodeScript.LATIN, UnicodeScript.GREEK)

/** Lowercase letters that Unicode does not decompose, with the letters they are usually filed under. */
private val BASE_LETTERS: Map<Int, String> = mapOf(
    'æ' to "ae",
    'œ' to "oe",
    'ß' to "ss",
    'þ' to "th",
    'ø' to "o",
    'ł' to "l",
    'đ' to "d",
    'ð' to "d",
    'ħ' to "h",
    'ı' to "i",
    'ŋ' to "n",
    'ŧ' to "t",
    'ĸ' to "k",
    'ə' to "e",
    'ǝ' to "e",
    'ɛ' to "e",
    'ɔ' to "o",
    'ɵ' to "o",
    'ƀ' to "b",
    'ɓ' to "b",
    'ƈ' to "c",
    'ȼ' to "c",
    'ɖ' to "d",
    'ɗ' to "d",
    'ɇ' to "e",
    'ƒ' to "f",
    'ǥ' to "g",
    'ɠ' to "g",
    'ɣ' to "g",
    'ɨ' to "i",
    'ɩ' to "i",
    'ɉ' to "j",
    'ƙ' to "k",
    'ƚ' to "l",
    'ɲ' to "n",
    'ƥ' to "p",
    'ɍ' to "r",
    'ƭ' to "t",
    'ʈ' to "t",
    'ⱦ' to "t",
    'ʉ' to "u",
    'ʋ' to "v",
    'ⱥ' to "a",
    'ⱳ' to "w",
    'ɏ' to "y",
    'ƴ' to "y",
    'ƶ' to "z",
    'ȥ' to "z",
    // Not another letter, only its form at the end of a word.
    'ς' to "σ",
).mapKeys { it.key.code }
