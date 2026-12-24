/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose

import android.content.Context
import java.util.concurrent.TimeUnit
import org.prauga.messages.R
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.withAlpha
import org.prauga.messages.model.Message

object BubbleUtils {

    const val TIMESTAMP_THRESHOLD = 10

    private const val SUBTEXT_ALPHA_ON_OUTGOING = 0xB3

    fun canGroup(message: Message, other: Message?): Boolean {
        if (other == null) return false
        if (message.emojiReactions.isNotEmpty() || other.emojiReactions.isNotEmpty()) return false
        val diff = TimeUnit.MILLISECONDS.toMinutes(Math.abs(message.date - other.date))
        return message.compareSender(other) && diff < TIMESTAMP_THRESHOLD
    }

    fun getBubble(
        emojiOnly: Boolean,
        canGroupWithPrevious: Boolean,
        canGroupWithNext: Boolean,
        isMe: Boolean,
    ): Int {
        return when {
            emojiOnly -> R.drawable.message_emoji
            !canGroupWithPrevious && canGroupWithNext ->
                if (isMe) R.drawable.message_out_first else R.drawable.message_in_first
            canGroupWithPrevious && canGroupWithNext ->
                if (isMe) R.drawable.message_out_middle else R.drawable.message_in_middle
            else -> if (isMe) R.drawable.message_out_last else R.drawable.message_in_last
        }
    }

    fun bubbleColor(context: Context, isMe: Boolean): Int =
        context.getColor(if (isMe) R.color.bubbleOutgoing else R.color.bubble_incoming_fill)

    fun bubbleTextColor(context: Context, isMe: Boolean): Int =
        if (isMe) context.getColor(R.color.bubbleOutgoingText)
        else context.resolveThemeColor(android.R.attr.textColorPrimary)

    fun bubbleSubtextColor(context: Context, isMe: Boolean): Int =
        if (isMe) context.getColor(R.color.bubbleOutgoingText).withAlpha(SUBTEXT_ALPHA_ON_OUTGOING)
        else context.resolveThemeColor(android.R.attr.textColorSecondary)
}
