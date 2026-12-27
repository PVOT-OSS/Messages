/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.min
import org.prauga.messages.R
import org.prauga.messages.common.util.Spring
import org.prauga.messages.common.util.cancelSpring
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.spring

/**
 * Drag a bubble toward the reading end to reply: the row follows the finger, a reply arrow grows
 * in the space it leaves, and letting go past [trigger] calls [onReply]. The row springs back
 * either way.
 */
class BubbleSwipeReply(
    context: Context,
    private val canReply: (RecyclerView.ViewHolder) -> Boolean,
    private val onReply: (RecyclerView.ViewHolder) -> Unit,
) : RecyclerView.ItemDecoration(), RecyclerView.OnItemTouchListener {

    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val trigger = TRIGGER_DP * density
    private val radius = CIRCLE_DP * density / 2
    private val inset = INSET_DP * density
    private val glyph = (GLYPH_DP * density).toInt()
    private val icon =
        ContextCompat.getDrawable(context, R.drawable.thread_swipe_ic_reply)!!.mutate().apply {
            setTint(context.resolveThemeColor(android.R.attr.textColorSecondary))
        }
    private val circle =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.resolveThemeColor(com.google.android.material.R.attr.colorSurfaceVariant)
        }
    private val bounds = Rect()

    private var recyclerView: RecyclerView? = null
    private var candidate: RecyclerView.ViewHolder? = null
    private var draggedBubble: View? = null
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var dragging = false
    private var armed = false
    private var downX = 0f
    private var downY = 0f

    fun attachToRecyclerView(view: RecyclerView) {
        recyclerView = view
        view.addItemDecoration(this)
        view.addOnItemTouchListener(this)
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = e.getPointerId(0)
                downX = e.x
                downY = e.y
                dragging = false
                armed = false
                candidate =
                    rv.findChildViewUnder(e.x, e.y)
                        ?.let(rv::getChildViewHolder)
                        ?.takeIf(canReply)
            }

            MotionEvent.ACTION_MOVE -> {
                val holder = candidate ?: return false
                val index = e.findPointerIndex(activePointerId)
                if (index < 0) {
                    candidate = null
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    return false
                }
                val x = e.getX(index)
                val y = e.getY(index)
                val dx = (x - downX) * direction(rv)
                val dy = y - downY
                when {
                    abs(dy) > touchSlop && abs(dy) >= abs(dx) -> candidate = null
                    dx < -touchSlop -> candidate = null
                    dx > touchSlop && dx > abs(dy) * 1.5f -> {
                        dragging = true
                        draggedBubble = bubbleOf(holder.itemView)
                        downX = x
                        holder.itemView.cancelSpring(DynamicAnimation.TRANSLATION_X)
                        rv.parent?.requestDisallowInterceptTouchEvent(true)
                        return true
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val actionIndex = e.actionIndex
                if (e.getPointerId(actionIndex) == activePointerId) {
                    candidate = null
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                }
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                candidate = null
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
        }
        return false
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        val holder = candidate ?: return
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val index = e.findPointerIndex(activePointerId)
                if (index < 0) {
                    finish(rv, holder)
                    return
                }
                val offset = resist(((e.getX(index) - downX) * direction(rv)).coerceAtLeast(0f))
                holder.itemView.translationX = offset * direction(rv)
                val past = offset >= trigger
                if (past != armed) {
                    armed = past
                    if (past) rv.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                rv.invalidate()
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val actionIndex = e.actionIndex
                if (e.getPointerId(actionIndex) == activePointerId) {
                    val newIndex = if (actionIndex == 0) 1 else 0
                    val currentOffset = holder.itemView.translationX * direction(rv)
                    activePointerId = e.getPointerId(newIndex)
                    downX = e.getX(newIndex) - currentOffset * direction(rv)
                }
            }

            MotionEvent.ACTION_UP -> {
                val reply = armed
                finish(rv, holder)
                if (reply && holder.bindingAdapterPosition != RecyclerView.NO_POSITION) {
                    onReply(holder)
                }
            }

            MotionEvent.ACTION_CANCEL -> finish(rv, holder)
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && !dragging) candidate = null
    }

    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val sign = direction(parent)
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val offset = child.translationX * sign
            if (offset <= 0f) continue
            val progress = min(1f, offset / trigger)
            val bubble =
                (if (candidate?.itemView === child) draggedBubble else null)
                    ?: bubbleOf(child)
                    ?: child
            bounds.set(0, 0, bubble.width, bubble.height)
            parent.offsetDescendantRectToMyCoords(bubble, bounds)
            val cy = bounds.exactCenterY()
            val edge = if (sign > 0) child.left.toFloat() else child.right.toFloat()
            val cx = edge + sign * (inset + radius)
            val scale = SCALE_FROM + (1f - SCALE_FROM) * progress
            val r = radius * scale
            val alpha = (255 * progress).toInt()
            circle.alpha = alpha
            canvas.drawCircle(cx, cy, r, circle)
            val half = (glyph * scale / 2).toInt()
            icon.setBounds(
                (cx - half).toInt(),
                (cy - half).toInt(),
                (cx + half).toInt(),
                (cy + half).toInt(),
            )
            icon.layoutDirection = parent.layoutDirection
            icon.alpha = alpha
            icon.draw(canvas)
        }
    }

    private fun finish(rv: RecyclerView, holder: RecyclerView.ViewHolder) {
        candidate = null
        draggedBubble = null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        dragging = false
        armed = false
        holder.itemView.spring(
            DynamicAnimation.TRANSLATION_X,
            0f,
            Spring.Settle,
            onUpdate = { rv.invalidate() },
            onEnd = { rv.invalidate() },
        )
    }

    private fun bubbleOf(row: View): View? {
        val body = row.findViewById<View>(R.id.body)
        if (body != null && body.isVisible) return body
        return row.findViewById<View>(R.id.parts)?.takeIf { it.isVisible }
    }

    private fun resist(raw: Float): Float =
        if (raw <= trigger) raw else trigger + (raw - trigger) * RESISTANCE

    private fun direction(rv: RecyclerView): Int =
        if (rv.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1 else 1

    private companion object {
        const val TRIGGER_DP = 64f
        const val CIRCLE_DP = 32f
        const val INSET_DP = 12f
        const val GLYPH_DP = 18f
        const val SCALE_FROM = 0.5f
        const val RESISTANCE = 0.3f
    }
}
