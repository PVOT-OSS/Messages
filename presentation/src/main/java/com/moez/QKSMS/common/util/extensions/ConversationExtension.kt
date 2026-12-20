/*
 * SPDX-FileCopyrightText: 2025 Vivien F <vivien@netc.fr>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util.extensions

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View.MeasureSpec
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import org.prauga.messages.R
import org.prauga.messages.common.widget.GroupAvatarView
import org.prauga.messages.model.Conversation
import timber.log.Timber

fun Conversation.getThemedIcon(context: Context, width: Int, height: Int): IconCompat {
    return try {
        val view = GroupAvatarView(context)
        view.recipients = recipients

        view.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)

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
