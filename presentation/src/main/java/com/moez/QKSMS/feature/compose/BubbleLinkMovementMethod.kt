/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose

import android.text.Selection
import android.text.Spannable
import android.text.method.LinkMovementMethod
import android.view.MotionEvent
import android.widget.TextView

object BubbleLinkMovementMethod : LinkMovementMethod() {

    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_CANCEL -> Selection.removeSelection(buffer)
            MotionEvent.ACTION_UP -> if (!widget.hasSelection()) return true
        }
        return super.onTouchEvent(widget, buffer, event)
    }

    fun clearLink(widget: TextView) {
        (widget.text as? Spannable)?.let { text -> Selection.removeSelection(text) }
    }
}
