/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversations

import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import javax.inject.Inject
import kotlin.math.abs
import org.prauga.messages.R
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.databinding.ConversationListItemBinding

class ConversationItemTouchCallback @Inject constructor(context: Context) :
    RecyclerView.OnItemTouchListener {

    var swipeEnabled = true
        set(value) {
            if (field == value) return
            field = value
            if (!value) {
                candidate = null
                swallowTap = false
                close(animate = false)
            }
        }

    private val config = ViewConfiguration.get(context)
    private val touchSlop = config.scaledTouchSlop
    private val flingVelocity = config.scaledMinimumFlingVelocity * FLING_SCALE
    private val gap = context.resources.getDimension(R.dimen.inbox_swipe_gap)
    private val interpolator = DecelerateInterpolator()
    private val bounds = Rect()

    private var recyclerView: RecyclerView? = null
    private var velocity: VelocityTracker? = null
    private var candidate: ConversationListItemBinding? = null
    private var open: ConversationListItemBinding? = null
    private var dragging = false
    private var swallowTap = false
    private var downX = 0f
    private var downY = 0f
    private var startX = 0f

    private val scrollListener =
        object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) close()
            }
        }

    fun attachToRecyclerView(view: RecyclerView?) {
        if (recyclerView === view) return
        recyclerView?.let { old ->
            close(animate = false)
            old.removeOnItemTouchListener(this)
            old.removeOnScrollListener(scrollListener)
        }
        recyclerView = view
        candidate = null
        view?.addOnItemTouchListener(this)
        view?.addOnScrollListener(scrollListener)
    }

    fun close(animate: Boolean = true) {
        val row = open ?: return
        open = null
        if (animate) {
            settle(row, 0f)
        } else {
            row.inboxRowContent.animate().cancel()
            row.showSwipe(0f)
        }
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(e) }
                downX = e.x
                downY = e.y
                dragging = false
                swallowTap = false
                val touched = rowAt(rv, e.x, e.y)
                val opened = open?.takeIf { row -> isOpen(row) }
                candidate =
                    when {
                        !swipeEnabled -> null
                        opened == null -> touched?.takeIf { row -> row.canSwipe() }
                        touched === opened && onButton(opened, e) -> null
                        touched === opened -> {
                            swallowTap = true
                            opened
                        }
                        else -> {
                            swallowTap = true
                            close()
                            null
                        }
                    }
            }

            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                val dx = e.x - downX
                val dy = e.y - downY
                if (abs(dx) > touchSlop || abs(dy) > touchSlop) swallowTap = false
                val row = candidate ?: return false
                if (abs(dy) > touchSlop && abs(dy) >= abs(dx)) {
                    candidate = null
                    return false
                }
                if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    if (!isOpen(row) && !row.canSwipe(dx)) {
                        candidate = null
                        return false
                    }
                    startDrag(rv, row, e.x)
                    return true
                }
            }

            MotionEvent.ACTION_UP -> {
                val swallow = swallowTap
                endGesture()
                if (swallow) {
                    close()
                    return true
                }
            }

            MotionEvent.ACTION_CANCEL -> endGesture()
        }
        return false
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        val row = candidate ?: return
        velocity?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> row.showSwipe(clamp(row, startX + e.x - downX))

            MotionEvent.ACTION_UP -> {
                val speed =
                    velocity?.run {
                        computeCurrentVelocity(VELOCITY_UNITS)
                        xVelocity
                    } ?: 0f
                endGesture()
                release(row, speed)
            }

            MotionEvent.ACTION_CANCEL -> {
                endGesture()
                release(row, 0f)
            }
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && !dragging) {
            candidate = null
            swallowTap = false
        }
    }

    private fun startDrag(rv: RecyclerView, row: ConversationListItemBinding, x: Float) {
        dragging = true
        swallowTap = false
        open?.takeIf { opened -> opened !== row }?.let { close() }
        row.inboxRowContent.animate().cancel()
        downX = x
        startX = row.inboxRowContent.translationX
        rv.parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun endGesture() {
        dragging = false
        candidate = null
        swallowTap = false
        velocity?.recycle()
        velocity = null
    }

    private fun release(row: ConversationListItemBinding, speed: Float) {
        val sign = row.direction()
        val offset = row.inboxRowContent.translationX * sign
        if (offset == 0f) {
            settle(row, 0f)
            return
        }

        val end = offset < 0f
        val reveal = (if (end) row.inboxSwipeEnd else row.inboxSwipeStart).width + gap
        val target = (if (end) -reveal else reveal) * sign
        val outermost =
            if (end) row.outermostEnd() else row.inboxSwipeStartButton.takeIf { it.isVisible }

        when {
            outermost != null && abs(offset) >= row.root.width * FULL_SWIPE -> {
                settle(row, target)
                outermost.performClick()
            }

            abs(speed) > flingVelocity -> {
                val opening = (speed * sign < 0f) == end
                settle(row, if (opening) target else 0f)
            }

            else -> settle(row, if (abs(offset) > reveal / 2) target else 0f)
        }
    }

    private fun settle(row: ConversationListItemBinding, target: Float) {
        if (target != 0f) {
            open?.takeIf { opened -> opened !== row }?.let { close() }
            open = row
        } else if (open === row) {
            open = null
        }

        val content = row.inboxRowContent
        content.animate().cancel()
        if (content.translationX == target) {
            row.showSwipe(target)
            return
        }

        content
            .animate()
            .translationX(target)
            .setDuration(SETTLE_DURATION)
            .setInterpolator(interpolator)
            .setUpdateListener { row.showSwipe(content.translationX) }
            .withEndAction { row.showSwipe(target) }
            .start()
    }

    private fun clamp(row: ConversationListItemBinding, translation: Float): Float {
        val sign = row.direction()
        val width = row.root.width.toFloat()
        val min = if (row.hasEnd()) -width else 0f
        val max = if (row.hasStart()) width else 0f
        return (translation * sign).coerceIn(min, max) * sign
    }

    private fun isOpen(row: ConversationListItemBinding) = row.inboxRowContent.translationX != 0f

    private fun rowAt(rv: RecyclerView, x: Float, y: Float): ConversationListItemBinding? {
        val child = rv.findChildViewUnder(x, y) ?: return null
        val holder = rv.getChildViewHolder(child) as? QkBindingViewHolder<*> ?: return null
        return holder.binding as? ConversationListItemBinding
    }

    private fun onButton(row: ConversationListItemBinding, e: MotionEvent): Boolean {
        val buttons = listOf(row.inboxSwipeStartButton, row.inboxSwipeAlerts, row.inboxSwipeAction)
        return buttons.any { button -> button.isShown && hits(row, button, e.x, e.y) }
    }

    private fun hits(row: ConversationListItemBinding, view: View, x: Float, y: Float): Boolean {
        view.getDrawingRect(bounds)
        row.root.offsetDescendantRectToMyCoords(view, bounds)
        bounds.offset(row.root.left, row.root.top)
        return bounds.contains(x.toInt(), y.toInt())
    }

    private fun ConversationListItemBinding.canSwipe(): Boolean = hasStart() || hasEnd()

    private fun ConversationListItemBinding.canSwipe(dx: Float): Boolean =
        if (dx * direction() > 0f) hasStart() else hasEnd()

    private fun ConversationListItemBinding.hasStart(): Boolean = inboxSwipeStartButton.isVisible

    private fun ConversationListItemBinding.hasEnd(): Boolean =
        inboxSwipeAlerts.isVisible || inboxSwipeAction.isVisible

    private fun ConversationListItemBinding.outermostEnd(): View? =
        inboxSwipeAction.takeIf { it.isVisible } ?: inboxSwipeAlerts.takeIf { it.isVisible }

    private companion object {
        const val FULL_SWIPE = 0.6f
        const val FLING_SCALE = 4
        const val SETTLE_DURATION = 200L
        const val VELOCITY_UNITS = 1000
    }
}

internal fun ConversationListItemBinding.direction(): Float =
    if (root.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f

internal fun ConversationListItemBinding.showSwipe(translation: Float) {
    val content = inboxRowContent
    content.translationX = translation
    val moved = translation != 0f
    if (content.getTag(R.id.inbox_row_moved) != moved) {
        content.setTag(R.id.inbox_row_moved, moved)
        content.setBackgroundResource(
            if (moved) R.drawable.inbox_swipe_card else R.drawable.conversation_item_background
        )
        divider.isInvisible = moved
    }

    val offset = translation * direction()
    inboxSwipeStart.isInvisible = offset <= 0f
    inboxSwipeEnd.isInvisible = offset >= 0f
    val group = if (offset > 0f) inboxSwipeStart else inboxSwipeEnd
    if (moved && group.width > 0) group.alpha = (abs(offset) / group.width).coerceAtMost(1f)
}
