/*
 * SPDX-FileCopyrightText: 2025 gavine99 <github@xymail.tk>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.extensions

import android.text.Spanned
import androidx.emoji2.text.EmojiCompat
import androidx.emoji2.text.EmojiCompat.REPLACE_STRATEGY_ALL
import androidx.emoji2.text.EmojiSpan

fun CharSequence.isEmojiOnly(considerWhitespace: Boolean = false): Boolean =
    emojiOnlyCount(considerWhitespace) > 0

fun CharSequence.emojiOnlyCount(considerWhitespace: Boolean = false): Int {
    val cs = if (considerWhitespace) this else this.replace(Regex("[\\s\n\r]"), "")

    if (cs.isEmpty()) return 0

    val emojiCompat = if (EmojiCompat.isConfigured()) EmojiCompat.get() else return 0
    if (emojiCompat.loadState != EmojiCompat.LOAD_STATE_SUCCEEDED) return 0

    val spanned =
        emojiCompat.process(cs, 0, cs.length, Int.MAX_VALUE, REPLACE_STRATEGY_ALL) as? Spanned
            ?: return 0
    val spans = spanned.getSpans(0, spanned.length, EmojiSpan::class.java)
    val covered = spans.sumOf { span -> spanned.getSpanEnd(span) - spanned.getSpanStart(span) }

    return if (covered == cs.length) spans.size else 0
}
