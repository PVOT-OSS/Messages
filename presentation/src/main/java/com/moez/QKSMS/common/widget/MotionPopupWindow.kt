/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.PointF
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.doOnPreDraw
import org.prauga.messages.common.util.Motion
import org.prauga.messages.common.util.cancelSprings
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
    private var dismissNotified = false
    private var leaving = false
    private var pendingPreDraw: OneShotPreDrawListener? = null

    init {
        animationStyle = 0
        super.setOnDismissListener { notifyDismiss() }
    }

    override fun setOnDismissListener(onDismissListener: OnDismissListener?) {
        listener = onDismissListener
    }

    override fun showAsDropDown(anchor: View, xoff: Int, yoff: Int, gravity: Int) {
        isTouchable = true
        super.showAsDropDown(anchor, xoff, yoff, gravity)
        enter(anchor)
    }

    override fun showAtLocation(parent: View, gravity: Int, x: Int, y: Int) {
        isTouchable = true
        super.showAtLocation(parent, gravity, x, y)
        enter(null)
    }

    private fun enter(anchor: View?) {
        val frame = contentView?.rootView ?: return
        pendingPreDraw?.removeListener()
        pendingPreDraw = null
        leaving = false
        dismissNotified = false
        if (!Motion.enabled(frame.context)) return
        frame.alpha = 0f
        pendingPreDraw =
            frame.doOnPreDraw {
                pendingPreDraw = null
                if (leaving || !isShowing) return@doOnPreDraw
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

    fun dismissImmediately() {
        pendingPreDraw?.removeListener()
        pendingPreDraw = null
        leaving = true
        contentView?.rootView?.let { frame ->
            frame.cancelSprings()
            frame.animate().cancel()
        }
        notifyDismiss()
        if (isShowing) super.dismiss()
    }

    override fun dismiss() {
        val frame = contentView?.rootView
        val hostClosing = contentView?.context?.findActivity()?.let { it.isFinishing || it.isDestroyed } == true
        if (
            hostClosing ||
                frame == null ||
                !isShowing ||
                !frame.isAttachedToWindow ||
                !Motion.enabled(frame.context)
        ) {
            dismissImmediately()
            return
        }
        if (leaving) return
        pendingPreDraw?.removeListener()
        pendingPreDraw = null
        leaving = true
        isTouchable = false
        update()
        notifyDismiss()
        frame.popOut(onEnd = ::close)
    }

    private fun notifyDismiss() {
        if (dismissNotified) return
        dismissNotified = true
        listener?.onDismiss()
    }

    private fun close() {
        if (isShowing) super.dismiss()
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }
}
