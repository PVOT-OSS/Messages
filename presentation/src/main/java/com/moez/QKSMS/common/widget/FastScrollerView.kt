/*
 * SPDX-FileCopyrightText: 2026 Shubham-344 <shubhamanand030404@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.moez.QKSMS.common.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.TextView
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.prauga.messages.R

class FastScrollerView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    FrameLayout(context, attrs, defStyleAttr) {

    interface SectionTitleProvider {
        fun getSectionTitle(position: Int): String
    }

    private var recyclerView: RecyclerView? = null
    private var thumb: View
    private var popup: TextView
    var onDragStart: (() -> Unit)? = null

    private var isDragging = false
    private var isPending = false
    private var downY = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var thumbShown = false
    private var hidePopupRunnable = Runnable { popup.visibility = View.GONE }
    private val hideThumb = Runnable {
        thumbShown = false
        thumb.animate().alpha(0f).setDuration(THUMB_FADE_OUT_MS).start()
    }

    // --- OPTIMIZATION CACHES ---
    private var lastTargetPos = -1
    private var lastOffset = -1
    private var lastPopupPos = -1
    private var cachedItemHeight = 0
    private var cachedMaxTargetPos = 0

    init {
        LayoutInflater.from(context).inflate(R.layout.fast_scroller_view, this, true)
        thumb = findViewById(R.id.fast_scroller_thumb)
        popup = findViewById(R.id.fast_scroller_popup)
        popup.visibility = View.GONE
        thumb.alpha = 0f
    }

    private val scrollListener =
        object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) {
                    showThumb()
                    if (!isDragging && !isPending) postDelayed(hideThumb, THUMB_HIDE_DELAY_MS)
                }
                if (!isDragging) {
                    updateThumbPosition()
                }
            }
        }

    fun setupWithRecyclerView(recyclerView: RecyclerView) {
        if (this.recyclerView === recyclerView) return
        this.recyclerView?.removeOnScrollListener(scrollListener)
        this.recyclerView = recyclerView
        recyclerView.addOnScrollListener(scrollListener)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(hideThumb)
        removeCallbacks(hidePopupRunnable)
        thumb.animate().cancel()
        thumb.alpha = 0f
        thumb.isPressed = false
        popup.visibility = View.GONE
        thumbShown = false
        isDragging = false
        isPending = false
    }

    private fun showThumb() {
        removeCallbacks(hideThumb)
        if (thumbShown) return

        thumbShown = true
        thumb.animate().cancel()
        thumb.animate().alpha(1f).setDuration(THUMB_FADE_IN_MS).start()
    }

    private fun onThumb(ev: MotionEvent): Boolean {
        val density = resources.displayMetrics.density
        val slopX = THUMB_SLOP_X_DP * density
        val slopY = THUMB_SLOP_Y_DP * density
        return thumbShown &&
            thumb.visibility == View.VISIBLE &&
            thumb.alpha > 0f &&
            ev.x >= thumb.left - slopX &&
            ev.x <= thumb.right + slopX &&
            ev.y >= thumb.y - slopY &&
            ev.y <= thumb.y + thumb.height + slopY
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateThumbPosition()
    }

    private fun updateThumbPosition() {
        val rv = recyclerView ?: return
        val extent = rv.computeVerticalScrollExtent()
        val range = rv.computeVerticalScrollRange()
        val offset = rv.computeVerticalScrollOffset()

        if (range <= extent || range == 0) {
            thumb.visibility = View.GONE
            return
        }

        thumb.visibility = View.VISIBLE
        val proportion = offset.toFloat() / (range - extent).toFloat()
        val maxThumbY = height - thumb.height
        val safeProportion = if (proportion.isNaN()) 0f else min(max(0f, proportion), 1f)
        thumb.y = safeProportion * maxThumbY
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && onThumb(ev)) {
            return true
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val rv = recyclerView ?: return super.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!onThumb(event)) return false

                isPending = true
                downY = event.y
                removeCallbacks(hideThumb)
                thumb.animate().cancel()
                thumb.alpha = 1f
                thumbShown = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isPending && abs(event.y - downY) > touchSlop) {
                    isPending = false
                    isDragging = true
                    thumb.isPressed = true
                    removeCallbacks(hidePopupRunnable)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    onDragStart?.invoke()

                    // Pre-calculate expensive math once when dragging starts
                    prepareScrollMath(rv)
                }
                if (isDragging) {
                    updateScrollAndPopup(event.y)
                    return true
                }
                if (isPending) return true
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                if (isPending) {
                    isPending = false
                    postDelayed(hideThumb, THUMB_HIDE_DELAY_MS)
                    return true
                }
                if (isDragging) {
                    isDragging = false
                    thumb.isPressed = false
                    postDelayed(hidePopupRunnable, 500)
                    postDelayed(hideThumb, THUMB_HIDE_DELAY_MS)

                    // Reset caches
                    lastTargetPos = -1
                    lastOffset = -1
                    lastPopupPos = -1
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun prepareScrollMath(rv: RecyclerView) {
        val adapter = rv.adapter ?: return
        val itemCount = adapter.itemCount

        // Grab height from the first visible view safely
        val firstView = firstRow(rv) ?: rv.getChildAt(0)
        cachedItemHeight =
            firstView?.height?.takeIf { it > 0 } ?: (72 * resources.displayMetrics.density).toInt()

        val visibleItemCount = max(1, rv.height / cachedItemHeight)
        cachedMaxTargetPos = max(0, itemCount - visibleItemCount)
    }

    private fun updateScrollAndPopup(y: Float) {
        val rv = recyclerView ?: return
        val layoutManager = rv.layoutManager as? LinearLayoutManager ?: return
        val adapter = rv.adapter ?: return
        if (cachedMaxTargetPos <= 0) return

        // 1. Move the thumb visually
        val maxThumbY = height - thumb.height
        if (maxThumbY <= 0) return
        val newY = min(max(0f, y - thumb.height / 2f), maxThumbY.toFloat())
        thumb.y = newY
        val proportion = newY / maxThumbY

        // 2. Calculate smooth position
        val exactPosition = proportion * cachedMaxTargetPos
        val targetPos = exactPosition.toInt().coerceIn(0, cachedMaxTargetPos)
        val subItemFraction = exactPosition - targetPos
        val rowHeight =
            rv.findViewHolderForAdapterPosition(targetPos)?.itemView?.height?.takeIf { it > 0 }
                ?: cachedItemHeight
        val offset = -(subItemFraction * rowHeight).toInt()

        // 3. ONLY trigger a layout pass if the position or offset actually changed
        // This prevents the UI thread from being spammed with redundant draw calls
        if (targetPos != lastTargetPos || abs(offset - lastOffset) > 1) {
            layoutManager.scrollToPositionWithOffset(targetPos, offset)
            lastTargetPos = targetPos
            lastOffset = offset
        }

        // 4. Update Date Modal Y-position constantly so it tracks the thumb perfectly
        val maxPopupY = height - popup.height
        popup.y = min(max(0f, newY + thumb.height / 2f - popup.height / 2f), maxPopupY.toFloat())

        // 5. ONLY re-format the date text if we crossed into a new item
        if (targetPos != lastPopupPos) {
            val title = sectionTitle(adapter, targetPos).orEmpty()
            if (title.isNotEmpty()) {
                popup.text = title
                if (popup.visibility != View.VISIBLE) popup.visibility = View.VISIBLE
            } else {
                popup.visibility = View.GONE
            }
            lastPopupPos = targetPos
        }
    }

    private fun firstRow(rv: RecyclerView): View? =
        (0 until rv.childCount).map(rv::getChildAt).firstOrNull { child ->
            child.height > 0 && rv.getChildViewHolder(child).bindingAdapter is SectionTitleProvider
        }

    private fun sectionTitle(adapter: RecyclerView.Adapter<*>, position: Int): String? {
        if (adapter is SectionTitleProvider) return adapter.getSectionTitle(position)
        if (adapter !is ConcatAdapter) return null

        var start = 0
        for (child in adapter.adapters) {
            val count = child.itemCount
            if (position < start + count) return sectionTitle(child, position - start)
            start += count
        }
        return null
    }

    private companion object {
        const val THUMB_HIDE_DELAY_MS = 1500L
        const val THUMB_FADE_IN_MS = 150L
        const val THUMB_FADE_OUT_MS = 200L
        const val THUMB_SLOP_X_DP = 20
        const val THUMB_SLOP_Y_DP = 12
    }
}
