/*
 * SPDX-FileCopyrightText: 2025 Vivien F <vivien@netc.fr>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util.extensions

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import org.prauga.messages.R
import org.prauga.messages.common.widget.AvatarView
import org.prauga.messages.model.Conversation
import timber.log.Timber

fun Conversation.getThemedIcon(context: Context, width: Int, height: Int): IconCompat {
    return try {
        val inflater = LayoutInflater.from(context)
        val parent =
            ConstraintLayout(context).apply {
                layoutParams = ConstraintLayout.LayoutParams(width, height)
            }
        val view =
            inflater.inflate(R.layout.group_avatar_view, parent, true).apply {
                layoutParams = ConstraintLayout.LayoutParams(width, height)
            }

        val avatar1 = view.findViewById<AvatarView>(R.id.avatar1)
        val avatar2 = view.findViewById<AvatarView>(R.id.avatar2)
        val avatar1Frame = view.findViewById<FrameLayout>(R.id.avatar1Frame)

        val multipleRecipients = recipients.size > 1

        avatar1Frame.setBackgroundTint(
            if (multipleRecipients) context.resolveThemeColor(android.R.attr.windowBackground)
            else context.getColorCompat(android.R.color.transparent)
        )
        avatar1Frame.updateLayoutParams<ConstraintLayout.LayoutParams> {
            matchConstraintPercentWidth = if (multipleRecipients) 0.64f else 1.0f
        }
        avatar2.isVisible = multipleRecipients

        recipients.getOrNull(0)?.let(avatar1::setRecipient)
        recipients.getOrNull(1)?.let(avatar2::setRecipient)

        view.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        (avatar1Frame.background?.mutate() as? GradientDrawable)?.cornerRadius =
            avatar1.cornerRadius() + avatar1Frame.paddingTop

        Timber.v("w: ${view.measuredWidth}; h: ${view.measuredHeight}")

        val bitmap = createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)

        IconCompat.createWithBitmap(bitmap)
    } catch (e: Exception) {
        Timber.e(e, "Error creating default icon")
        IconCompat.createWithResource(context, R.mipmap.ic_shortcut_people)
    }
}
