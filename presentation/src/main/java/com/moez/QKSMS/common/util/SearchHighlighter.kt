/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util

import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import javax.inject.Inject
import org.prauga.messages.extensions.foldLatinAccents

class SearchHighlighter @Inject constructor(private val colors: Colors) {

    companion object {
        private const val MIN_QUERY_DIGITS = 3
    }

    private val highlightColor: Int
        get() = colors.theme().highlight

    fun highlight(
        text: String,
        query: String,
        start: Int = 0,
        end: Int = text.length,
    ): SpannableString {
        val spannable = SpannableString(text)
        findMatches(text.substring(start, end), query).forEach { range ->
            spannable.setSpan(
                BackgroundColorSpan(highlightColor),
                start + range.first,
                start + range.last + 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return spannable
    }

    fun findMatches(text: String, query: String): List<IntRange> {
        if (query.isEmpty() || text.isEmpty()) return emptyList()

        return indexesOf(text, query)
            .ifEmpty { foldedMatches(text, query) }
            .ifEmpty { digitMatches(text, query) }
    }

    private fun foldedMatches(text: String, query: String): List<IntRange> {
        val foldedText = text.foldLatinAccents()
        val foldedQuery = query.foldLatinAccents()
        if (foldedText.length != text.length || foldedQuery.isEmpty()) return emptyList()
        return indexesOf(foldedText, foldedQuery)
    }

    private fun digitMatches(text: String, query: String): List<IntRange> {
        if (query.any { c -> c.isLetter() }) return emptyList()
        val queryDigits = query.filter { c -> c.isDigit() }
        if (queryDigits.length < MIN_QUERY_DIGITS) return emptyList()

        val positions = text.indices.filter { index -> text[index].isDigit() }
        val digits = text.filter { c -> c.isDigit() }
        return indexesOf(digits, queryDigits).map { range ->
            positions[range.first]..positions[range.last]
        }
    }

    private fun indexesOf(text: String, needle: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var index = text.indexOf(needle, ignoreCase = true)
        while (index >= 0) {
            ranges.add(index until index + needle.length)
            index = text.indexOf(needle, index + needle.length, ignoreCase = true)
        }
        return ranges
    }
}
