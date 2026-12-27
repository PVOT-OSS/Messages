/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversations

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.core.view.children
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.recyclerview.widget.RecyclerView
import javax.inject.Inject
import kotlin.math.abs
import org.prauga.messages.R
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.common.util.Spring
import org.prauga.messages.common.util.cancelSpring
import org.prauga.messages.common.util.spring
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

    val hasOpenRow: Boolean
        get() = open?.let { row -> isOpen(row) } == true

    private val config = ViewConfiguration.get(context)
    private val touchSlop = config.scaledTouchSlop
    private val flingVelocity = config.scaledMinimumFlingVelocity * FLING_SCALE
    private val gap = context.resources.getDimension(R.dimen.inbox_swipe_gap)
    private val bounds = Rect()

    private var recyclerView: RecyclerView? = null
    private var velocity: VelocityTracker? = null
    private var candidate: ConversationListItemBinding? = null
    private var open: ConversationListItemBinding? = null
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var dragging = false
    private var swallowTap = false
    private var armed = false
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
        endGesture()
        view?.addOnItemTouchListener(this)
        view?.addOnScrollListener(scrollListener)
    }

    fun close(animate: Boolean = true) {
        cancelDrag(animate)
        val row = open ?: return
        open = null
        if (animate) {
            settle(row, 0f)
        } else {
            row.inboxRowContent.animate().cancel()
            row.inboxRowContent.cancelSpring(DynamicAnimation.TRANSLATION_X)
            row.showSwipe(0f)
        }
    }

    private fun cancelDrag(animate: Boolean = false) {
        val dragged = candidate.takeIf { dragging }
        endGesture()
        if (dragged != null) {
            dragged.restButtons()
            if (animate) {
                settle(dragged, 0f)
            } else {
                dragged.inboxRowContent.animate().cancel()
                dragged.inboxRowContent.cancelSpring(DynamicAnimation.TRANSLATION_X)
                dragged.showSwipe(0f)
            }
        }
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(e) }
                activePointerId = e.getPointerId(0)
                downX = e.x
                downY = e.y
                dragging = false
                swallowTap = false
                armed = false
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
                            touched?.takeIf { row -> row.canSwipe() }
                        }
                    }
            }

            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                val index = e.findPointerIndex(activePointerId)
                if (index < 0) {
                    endGesture()
                    return false
                }
                val x = e.getX(index)
                val y = e.getY(index)
                val dx = x - downX
                val dy = y - downY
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
                    startDrag(rv, row, x)
                    return true
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val actionIndex = e.actionIndex
                if (e.getPointerId(actionIndex) == activePointerId) {
                    endGesture()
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
            MotionEvent.ACTION_MOVE -> {
                val index = e.findPointerIndex(activePointerId)
                if (index < 0) {
                    endGesture()
                    release(row, 0f, commit = false)
                    return
                }
                val translation = clamp(row, startX + e.getX(index) - downX)
                val fullSwipe = row.fullSwipe(translation)
                if (fullSwipe != armed) {
                    armed = fullSwipe
                    rv.performHapticFeedback(feedback(fullSwipe))
                    row.innerEnd(translation)
                        ?.animate()
                        ?.alpha(if (fullSwipe) 0f else 1f)
                        ?.setDuration(ARM_FADE_DURATION)
                        ?.start()
                }
                row.showSwipe(translation, armed)
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val actionIndex = e.actionIndex
                if (e.getPointerId(actionIndex) == activePointerId) {
                    val newIndex = if (actionIndex == 0) 1 else 0
                    activePointerId = e.getPointerId(newIndex)
                    downX = e.getX(newIndex)
                    startX = row.inboxRowContent.translationX
                }
            }

            MotionEvent.ACTION_UP -> {
                val speed =
                    velocity?.run {
                        computeCurrentVelocity(VELOCITY_UNITS)
                        xVelocity
                    } ?: 0f
                endGesture()
                release(row, speed, commit = true)
            }

            MotionEvent.ACTION_CANCEL -> {
                endGesture()
                release(row, 0f, commit = false)
            }
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && !dragging) {
            endGesture()
        }
    }

    private fun startDrag(rv: RecyclerView, row: ConversationListItemBinding, x: Float) {
        dragging = true
        swallowTap = false
        open?.takeIf { opened -> opened !== row }?.let { close() }
        row.inboxRowContent.animate().cancel()
        row.inboxRowContent.cancelSpring(DynamicAnimation.TRANSLATION_X)
        downX = x
        startX = row.inboxRowContent.translationX
        rv.parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun endGesture() {
        dragging = false
        candidate = null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        swallowTap = false
        armed = false
        velocity?.recycle()
        velocity = null
    }

    private fun release(row: ConversationListItemBinding, speed: Float, commit: Boolean) {
        val current = row.inboxRowContent.translationX
        row.restButtons()
        row.showSwipe(current)

        val sign = row.direction()
        val offset = current * sign
        if (offset == 0f) {
            settle(row, 0f)
            return
        }

        val end = offset < 0f
        val reveal = (if (end) row.inboxSwipeEnd else row.inboxSwipeStart).width + gap
        val target = (if (end) -reveal else reveal) * sign
        val outermost = row.outermost(end)

        when {
            commit && outermost != null && row.fullSwipe(current) -> {
                settle(row, target, speed)
                outermost.performClick()
            }

            commit && abs(speed) > flingVelocity -> {
                val opening = (speed * sign < 0f) == end
                settle(row, if (opening) target else 0f, speed)
            }

            else -> settle(row, if (abs(offset) > reveal / 2) target else 0f, speed)
        }
    }

    private fun settle(row: ConversationListItemBinding, target: Float, speed: Float = 0f) {
        if (target != 0f) {
            open?.takeIf { opened -> opened !== row }?.let { close() }
            open = row
        } else if (open === row) {
            open = null
        }

        val content = row.inboxRowContent
        content.animate().cancel()
        if (content.translationX == target && speed == 0f) {
            content.cancelSpring(DynamicAnimation.TRANSLATION_X)
            row.showSwipe(target)
            return
        }

        content.spring(
            DynamicAnimation.TRANSLATION_X,
            target,
            Spring.Settle,
            speed,
            onUpdate = row::showSwipe,
            onEnd = { row.showSwipe(target) },
        )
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

    private fun feedback(fullSwipe: Boolean): Int =
        when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                HapticFeedbackConstants.CONTEXT_CLICK
            fullSwipe -> HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
            else -> HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE
        }

    private fun ConversationListItemBinding.canSwipe(): Boolean = hasStart() || hasEnd()

    private fun ConversationListItemBinding.canSwipe(dx: Float): Boolean =
        if (dx * direction() > 0f) hasStart() else hasEnd()

    private fun ConversationListItemBinding.hasStart(): Boolean = inboxSwipeStartButton.isVisible

    private fun ConversationListItemBinding.hasEnd(): Boolean =
        inboxSwipeAlerts.isVisible || inboxSwipeAction.isVisible

    private fun ConversationListItemBinding.fullSwipe(translation: Float): Boolean {
        val offset = translation * direction()
        if (offset == 0f) return false
        return outermost(offset < 0f) != null && abs(offset) >= root.width * FULL_SWIPE
    }

    private fun ConversationListItemBinding.innerEnd(translation: Float): View? =
        inboxSwipeAlerts.takeIf { alerts ->
            translation * direction() < 0f && alerts.isVisible && inboxSwipeAction.isVisible
        }

    private companion object {
        const val FULL_SWIPE = 0.6f
        const val FLING_SCALE = 4
        const val ARM_FADE_DURATION = 150L
        const val VELOCITY_UNITS = 1000
    }
}

private const val MIN_BUTTON_SCALE = 0.6f

internal fun ConversationListItemBinding.direction(): Float =
    if (root.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f

internal fun ConversationListItemBinding.showSwipe(translation: Float, armed: Boolean = false) {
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

    val sign = direction()
    val offset = translation * sign
    inboxSwipeStart.isInvisible = offset <= 0f
    inboxSwipeEnd.isInvisible = offset >= 0f
    if (!moved) {
        restButtons()
        return
    }

    val end = offset < 0f
    val group = if (end) inboxSwipeEnd else inboxSwipeStart
    if (group.width == 0) return
    val gap = root.resources.getDimension(R.dimen.inbox_swipe_gap)
    val shown = abs(offset)
    val reveal = group.width + gap
    val edge = if (end) sign else -sign
    val ratio = (shown / reveal).coerceAtMost(1f)
    val scale = ratio.coerceAtLeast(MIN_BUTTON_SCALE)
    group.translationX = (reveal - shown).coerceAtLeast(0f) * edge
    group.alpha = ratio
    for (i in 0 until group.childCount) {
        val button = group.getChildAt(i)
        button.scaleX = scale
        button.scaleY = scale
    }

    val outer = outermost(end) ?: return
    val reach = if (edge > 0f) group.width - outer.left else outer.right
    outer.translationX = if (armed) -(shown - gap - reach).coerceAtLeast(0f) * edge else 0f
}

private fun ConversationListItemBinding.outermost(end: Boolean): View? =
    if (end) {
        inboxSwipeAction.takeIf { it.isVisible } ?: inboxSwipeAlerts.takeIf { it.isVisible }
    } else {
        inboxSwipeStartButton.takeIf { it.isVisible }
    }

private fun ConversationListItemBinding.restButtons() {
    resetSwipeGroup(inboxSwipeStart)
    resetSwipeGroup(inboxSwipeEnd)
}

private fun resetSwipeGroup(group: ViewGroup) {
    group.translationX = 0f
    for (i in 0 until group.childCount) {
        val button = group.getChildAt(i)
        button.animate().cancel()
        button.alpha = 1f
        button.translationX = 0f
        button.scaleX = 1f
        button.scaleY = 1f
    }
}
