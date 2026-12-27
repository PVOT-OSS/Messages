/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.extensions

import java.text.Normalizer

/** Strip the accents from a string */
fun CharSequence.removeAccents(): String =
    Normalizer.normalize(this, Normalizer.Form.NFKD).replace(Regex("\\p{M}"), "")

fun CharSequence.foldLatinAccents(): String {
    var ascii = true
    for (i in 0 until length) {
        if (this[i].code >= 0x80) {
            ascii = false
            break
        }
    }
    if (ascii) return toString()

    val decomposed = Normalizer.normalize(this, Normalizer.Form.NFD)
    val out = StringBuilder(decomposed.length)
    var inLatin = false
    var i = 0
    while (i < decomposed.length) {
        val cp = Character.codePointAt(decomposed, i)
        val count = Character.charCount(cp)
        val isCombiningDiacritic = cp in 0x0300..0x036F
        if (isCombiningDiacritic && inLatin) {
            i += count
            continue
        }
        if (Character.getType(cp) != Character.NON_SPACING_MARK.toInt()) {
            inLatin = Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN
        }
        out.appendCodePoint(cp)
        i += count
    }
    return Normalizer.normalize(out, Normalizer.Form.NFC)
}

fun String.joinTo(rhs: String, separator: String) =
    when {
        this.isEmpty() -> rhs
        rhs.isEmpty() -> this
        else -> "$this$separator$rhs"
    }

fun String.truncateWithEllipses(maxLengthIncEllipses: Int) =
    when (this.length) {
        in 0..maxLengthIncEllipses -> this
        else -> this.take(maxLengthIncEllipses - 1) + "…"
    }

/**
 * Basic Levenshtein-distance fuzzy match with a cut-off to avoid expensive work. Returns true if
 * the distance is within [maxDistance].
 */
fun CharSequence.fuzzyMatch(other: CharSequence, maxDistance: Int = 2): Boolean {
    val lhs = this.toString().lowercase()
    val rhs = other.toString().lowercase()

    if (lhs == rhs) return true
    if (kotlin.math.abs(lhs.length - rhs.length) > maxDistance) return false
    if (lhs.isEmpty() || rhs.isEmpty()) return false

    val prev = IntArray(rhs.length + 1) { it }
    val curr = IntArray(rhs.length + 1)

    for (i in lhs.indices) {
        curr[0] = i + 1
        var bestInRow = curr[0]
        for (j in rhs.indices) {
            val cost = if (lhs[i] == rhs[j]) 0 else 1
            curr[j + 1] =
                minOf(
                    prev[j + 1] + 1, // deletion
                    curr[j] + 1, // insertion
                    prev[j] + cost, // substitution
                )
            bestInRow = minOf(bestInRow, curr[j + 1])
        }
        if (bestInRow > maxDistance) return false
        System.arraycopy(curr, 0, prev, 0, curr.size)
    }

    return prev[rhs.length] <= maxDistance
}
