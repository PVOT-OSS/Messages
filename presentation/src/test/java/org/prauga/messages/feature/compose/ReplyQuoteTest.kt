/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose

import android.content.Context
import android.graphics.Color
import android.text.Spanned
import android.text.style.LeadingMarginSpan
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReplyQuoteTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun composedReplyParsesBack() {
        val parsed = ReplyQuote.parse(ReplyQuote.compose("Are you coming tonight?", "Yes, at 8"))

        assertEquals("Are you coming tonight?", parsed.quote)
        assertEquals("Yes, at 8", parsed.body.toString())
    }

    @Test
    fun plainTextHasNoQuote() {
        assertNull(ReplyQuote.parse("Hello").quote)
        assertNull(ReplyQuote.parse("> only one line").quote)
        assertNull(ReplyQuote.parse(">\nbody").quote)
    }

    @Test
    fun styleDrawsTheQuoteLineAndDropsThePrefix() {
        val styled = ReplyQuote.style(context, "> Quote\nReply", Color.WHITE)

        assertEquals("Quote\nReply", styled.toString())
        val bars = (styled as Spanned).getSpans(0, styled.length, LeadingMarginSpan::class.java)
        assertTrue(bars.size == 1 && styled.getSpanEnd(bars[0]) == "Quote".length)
    }

    @Test
    fun styleLeavesPlainTextAlone() {
        val text = "Just text"
        assertSame(text, ReplyQuote.style(context, text, Color.WHITE))
    }

    @Test
    fun truncateSnippetUsesAsciiEllipsisAndPreservesSurrogatePairs() {
        val longAscii = "a".repeat(60)
        val truncated = ReplyQuote.truncateSnippet(longAscii)
        assertTrue(truncated.endsWith("..."))
        assertTrue(truncated.length <= 50)
        assertTrue(truncated.none { it == '…' })

        val withEmojiAtBoundary = "a".repeat(46) + "😀" + "b".repeat(10)
        val emojiTruncated = ReplyQuote.truncateSnippet(withEmojiAtBoundary)
        assertTrue(emojiTruncated.endsWith("..."))
        assertTrue(emojiTruncated.none { Character.isHighSurrogate(it) || Character.isLowSurrogate(it) })
    }
}
