/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.graphics.PointF
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.view.doOnPreDraw
import org.prauga.messages.common.util.Motion
import org.prauga.messages.common.util.popIn
import org.prauga.messages.common.util.popOut
import org.prauga.messages.common.util.stagger

/**
 * A popup that grows out of the view that opened it and shrinks back into it when dismissed. The
 * dismiss listener runs as soon as [dismiss] is called; the window goes once the exit ends.
 */
open class MotionPopupWindow(content: View, width: Int, height: Int, focusable: Boolean) :
    PopupWindow(content, width, height, focusable) {

    /** Rows that fade in one after another once the popup has grown */
    var rows: ViewGroup? = null

    /** Where the popup grows from, in screen coordinates; the anchor's centre when null */
    var origin: PointF? = null

    private var listener: OnDismissListener? = null
    private var leaving = false

    init {
        animationStyle = 0
        super.setOnDismissListener { listener?.onDismiss() }
    }

    override fun setOnDismissListener(onDismissListener: OnDismissListener?) {
        listener = onDismissListener
    }

    override fun showAsDropDown(anchor: View, xoff: Int, yoff: Int, gravity: Int) {
        super.showAsDropDown(anchor, xoff, yoff, gravity)
        enter(anchor)
    }

    override fun showAtLocation(parent: View, gravity: Int, x: Int, y: Int) {
        super.showAtLocation(parent, gravity, x, y)
        enter(null)
    }

    private fun enter(anchor: View?) {
        val frame = contentView?.rootView ?: return
        leaving = false
        if (!Motion.enabled()) return
        frame.alpha = 0f
        frame.doOnPreDraw {
            val spot = IntArray(2).also(frame::getLocationOnScreen)
            val point =
                origin
                    ?: anchor?.let { view ->
                        val at = IntArray(2).also(view::getLocationOnScreen)
                        PointF(at[0] + view.width / 2f, at[1] + view.height / 2f)
                    }
            val pivotX = point?.let { it.x - spot[0] } ?: (frame.width / 2f)
            val pivotY = point?.let { it.y - spot[1] } ?: 0f
            frame.popIn(
                pivotX.coerceIn(0f, frame.width.toFloat()),
                pivotY.coerceIn(0f, frame.height.toFloat()),
            )
            rows?.stagger(rise = -frame.resources.displayMetrics.density * 6f, delay = 40L)
        }
    }

    override fun dismiss() {
        if (leaving) return
        val frame = contentView?.rootView
        if (frame == null || !isShowing || !frame.isAttachedToWindow || !Motion.enabled()) {
            super.dismiss()
            return
        }
        leaving = true
        val pending = listener
        listener = null
        pending?.onDismiss()
        frame.popOut(onEnd = ::close)
    }

    private fun close() {
        if (isShowing) super.dismiss()
    }
}
