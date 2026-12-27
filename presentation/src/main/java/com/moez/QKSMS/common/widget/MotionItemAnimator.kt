/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.animation.Animator
import android.animation.ObjectAnimator
import android.view.View
import androidx.core.animation.doOnEnd
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.RecyclerView
import org.prauga.messages.common.util.Motion

/**
 * Items fade in while rising [rise] px into place, others glide to their new place, and a changed
 * item is redrawn in place instead of cross-fading (which flashes on every status update).
 */
class MotionItemAnimator(private val rise: (RecyclerView.ViewHolder) -> Float) :
    DefaultItemAnimator() {

    private val rising = HashMap<RecyclerView.ViewHolder, Animator>()
    private val waiting = HashSet<RecyclerView.ViewHolder>()

    init {
        supportsChangeAnimations = false
        addDuration = Motion.CHANGE
        moveDuration = Motion.CHANGE
        removeDuration = Motion.FADE_OUT + 40L
    }

    override fun animateAdd(holder: RecyclerView.ViewHolder): Boolean {
        val added = super.animateAdd(holder)
        if (!added) return false
        endRise(holder)
        val offset = rise(holder)
        if (offset != 0f && Motion.enabled(holder.itemView.context)) {
            holder.itemView.translationY = offset
            waiting += holder
        }
        return true
    }

    override fun onAddStarting(item: RecyclerView.ViewHolder) {
        if (!waiting.remove(item)) return
        val view = item.itemView
        val from = view.translationY
        if (from == 0f) return
        val animator =
            ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, from, 0f).apply {
                duration = addDuration
                interpolator = Motion.emphasizedDecelerate
                doOnEnd {
                    rising.remove(item)
                    if (!isRunning) dispatchAnimationsFinished()
                }
            }
        rising[item] = animator
        animator.start()
    }

    override fun onAddFinished(item: RecyclerView.ViewHolder) {
        endRise(item)
        super.onAddFinished(item)
    }

    override fun isRunning(): Boolean =
        super.isRunning() || rising.isNotEmpty() || waiting.isNotEmpty()

    override fun endAnimation(item: RecyclerView.ViewHolder) {
        endRise(item)
        super.endAnimation(item)
    }

    override fun endAnimations() {
        (rising.keys + waiting).toList().forEach(::endRise)
        super.endAnimations()
    }

    private fun endRise(holder: RecyclerView.ViewHolder) {
        val animator = rising.remove(holder)
        val pending = waiting.remove(holder)
        if (animator == null && !pending) return
        animator?.cancel()
        holder.itemView.translationY = 0f
    }
}
