/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import org.prauga.messages.R
import org.prauga.messages.extensions.isSmil
import org.prauga.messages.extensions.isText
import org.prauga.messages.model.Message

/**
 * SMS has no reply field, so a reply carries its context as a first line `> quote`. Any app shows
 * that line as text; this one draws it as a quote above the reply.
 */
object ReplyQuote {

    private const val PREFIX = "> "
    private const val SNIPPET_LENGTH = 50
    private const val QUOTE_ALPHA = 0.7f
    private const val QUOTE_SIZE = 0.88f
    private val whitespace = Regex("\\s+")

    data class Parsed(val quote: String?, val body: CharSequence)

    fun canQuote(message: Message): Boolean =
        message.isValid &&
            !message.isEmojiReaction &&
            !message.isPendingMmsDownload() &&
            (message.getText(false).isNotBlank() ||
                message.parts.any { part -> !part.isSmil() && !part.isText() })

    fun snippet(context: Context, message: Message): String {
        val text = parse(message.getText(false)).body.toString().replace(whitespace, " ").trim()
        if (text.isEmpty()) return context.getString(R.string.thread_reply_attachment)
        return truncateSnippet(text)
    }

    internal fun truncateSnippet(text: String, maxLength: Int = SNIPPET_LENGTH): String {
        if (text.length <= maxLength) return text
        var end = (maxLength - 3).coerceAtLeast(1)
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) end--
        return text.substring(0, end).trimEnd() + "..."
    }

    fun compose(snippet: String, reply: String): String = "$PREFIX$snippet\n$reply"

    fun parse(text: CharSequence): Parsed {
        if (!text.startsWith(PREFIX)) return Parsed(null, text)
        val newline = text.indexOf('\n')
        if (newline < 0) return Parsed(null, text)
        val quote = text.substring(PREFIX.length, newline).trim()
        if (quote.isEmpty()) return Parsed(null, text)
        return Parsed(quote, text.subSequence(newline + 1, text.length))
    }

    /** Returns [text] with a leading `> quote` line drawn as a quote, or [text] unchanged. */
    fun style(context: Context, text: CharSequence, textColor: Int): CharSequence {
        val parsed = parse(text)
        val quote = parsed.quote ?: return text
        val density = context.resources.displayMetrics.density
        val quoteColor =
            (textColor and 0x00FFFFFF) or
                ((android.graphics.Color.alpha(textColor) * QUOTE_ALPHA).toInt() shl 24)
        return SpannableStringBuilder().apply {
            append(quote)
            val end = length
            if (parsed.body.isNotEmpty()) append('\n').append(parsed.body)
            val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            setSpan(QuoteBar(quoteColor, 3 * density, 8 * density), 0, end, flags)
            setSpan(ForegroundColorSpan(quoteColor), 0, end, flags)
            setSpan(RelativeSizeSpan(QUOTE_SIZE), 0, end, flags)
        }
    }

    private class QuoteBar(color: Int, private val width: Float, private val gap: Float) :
        LeadingMarginSpan {

        private val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.FILL
            }
        private val rect = RectF()

        override fun getLeadingMargin(first: Boolean): Int = (width + gap).toInt()

        override fun drawLeadingMargin(
            canvas: Canvas,
            paint: Paint,
            x: Int,
            dir: Int,
            top: Int,
            baseline: Int,
            bottom: Int,
            text: CharSequence,
            start: Int,
            end: Int,
            first: Boolean,
            layout: Layout?,
        ) {
            val left = if (dir > 0) x.toFloat() else x - width
            rect.set(left, top.toFloat(), left + width, bottom.toFloat())
            canvas.drawRoundRect(rect, width / 2, width / 2, this.paint)
        }
    }
}
