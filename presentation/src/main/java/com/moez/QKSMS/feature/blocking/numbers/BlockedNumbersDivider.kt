/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.blocking.numbers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import androidx.recyclerview.widget.RecyclerView
import org.prauga.messages.R
import org.prauga.messages.common.util.extensions.getColorCompat

class BlockedNumbersDivider(context: Context) : RecyclerView.ItemDecoration() {

    private val paint = Paint().apply { color = context.getColorCompat(R.color.frost_divider) }
    private val thickness = context.resources.getDimension(R.dimen.shared_settings_card_stroke)
    private val inset = context.resources.getDimension(R.dimen.shared_screens_gutter)

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val left = parent.paddingLeft + inset
        val right = parent.width - parent.paddingRight - inset
        if (right <= left) return

        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            val position = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION || position >= state.itemCount - 1) continue

            val bottom = child.bottom + child.translationY
            paint.alpha = (child.alpha * 255).toInt()
            canvas.drawRect(left, bottom - thickness, right, bottom, paint)
        }
    }
}
