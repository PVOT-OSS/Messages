/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.view.marginTop
import org.prauga.messages.R

class PreferenceCard @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val edgeInset = resources.getDimensionPixelSize(R.dimen.shared_settings_divider_inset)
    private val titleBounds = Rect()

    init {
        val stroke = resources.getDimensionPixelSize(R.dimen.shared_settings_card_stroke)
        val divider = R.drawable.shared_settings_card_divider
        orientation = VERTICAL
        setPadding(stroke, stroke, stroke, stroke)
        setBackgroundResource(R.drawable.frost_card)
        dividerDrawable = ContextCompat.getDrawable(context, divider)
        showDividers = SHOW_DIVIDER_MIDDLE
        clipToOutline = true
    }

    override fun onDraw(canvas: Canvas) {
        val divider = dividerDrawable ?: return
        var above: View? = null
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE) continue
            above?.let { row -> drawDivider(canvas, divider, row, child.top - child.marginTop) }
            above = child
        }
    }

    private fun drawDivider(canvas: Canvas, divider: Drawable, row: View, bottom: Int) {
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val textStart = textStartOf(row, rtl)
        val left = if (rtl) paddingLeft + edgeInset else textStart
        val right = if (rtl) textStart else width - paddingRight - edgeInset
        if (right <= left) return
        divider.setBounds(left, bottom - divider.intrinsicHeight, right, bottom)
        divider.draw(canvas)
    }

    private fun textStartOf(row: View, rtl: Boolean): Int {
        val title = row.findViewById<View>(R.id.titleView)
        if (title == null || title.visibility != VISIBLE) {
            return if (rtl) width - paddingRight - edgeInset else paddingLeft + edgeInset
        }
        titleBounds.set(0, 0, title.width, title.height)
        offsetDescendantRectToMyCoords(title, titleBounds)
        return if (rtl) titleBounds.right else titleBounds.left
    }
}
