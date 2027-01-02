/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.transition.AutoTransition
import androidx.transition.TransitionManager
import kotlin.math.abs
import org.prauga.messages.R

object Motion {
    const val FADE_IN = 180L
    const val FADE_OUT = 120L
    const val CHANGE = 260L
    const val STAGGER = 18L
    const val PRESSED_SCALE = 0.95f

    val emphasizedDecelerate: Interpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    val emphasizedAccelerate: Interpolator = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
    val standard: Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    fun enabled(): Boolean = ValueAnimator.areAnimatorsEnabled()
}

data class Spring(val stiffness: Float, val damping: Float) {
    companion object {
        private const val STIFFNESS_MEDIUM_LOW = 400f

        val Default = Spring(SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY)
        val Pop = Spring(STIFFNESS_MEDIUM_LOW, 0.78f)
        val Lift = Spring(STIFFNESS_MEDIUM_LOW, 0.62f)
        val Press = Spring(120f, SpringForce.DAMPING_RATIO_NO_BOUNCY)
        val Settle = Spring(STIFFNESS_MEDIUM_LOW, 0.86f)
    }
}

private class Springs : HashMap<DynamicAnimation.ViewProperty, SpringAnimation>() {
    val endActions = HashMap<DynamicAnimation.ViewProperty, () -> Unit>()
    val updateActions = HashMap<DynamicAnimation.ViewProperty, (Float) -> Unit>()
}

private fun View.springs(): Springs =
    getTag(R.id.motion_springs) as? Springs ?: Springs().also { setTag(R.id.motion_springs, it) }

private fun minimumChange(property: DynamicAnimation.ViewProperty): Float =
    when (property) {
        DynamicAnimation.SCALE_X,
        DynamicAnimation.SCALE_Y -> DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE
        DynamicAnimation.ALPHA -> DynamicAnimation.MIN_VISIBLE_CHANGE_ALPHA
        DynamicAnimation.ROTATION,
        DynamicAnimation.ROTATION_X,
        DynamicAnimation.ROTATION_Y -> DynamicAnimation.MIN_VISIBLE_CHANGE_ROTATION_DEGREES
        else -> DynamicAnimation.MIN_VISIBLE_CHANGE_PIXELS
    }

fun View.spring(
    property: DynamicAnimation.ViewProperty,
    target: Float,
    spec: Spring = Spring.Default,
    velocity: Float = 0f,
    onUpdate: ((Float) -> Unit)? = null,
    onEnd: (() -> Unit)? = null,
) {
    val springs = springs()
    if (!Motion.enabled()) {
        springs[property]?.cancel()
        property.setValue(this, target)
        onUpdate?.invoke(target)
        onEnd?.invoke()
        return
    }
    val animation =
        springs.getOrPut(property) {
            SpringAnimation(this, property).apply {
                spring = SpringForce()
                minimumVisibleChange = minimumChange(property)
                addUpdateListener { _, value, _ -> springs.updateActions[property]?.invoke(value) }
                addEndListener { _, canceled, _, _ ->
                    springs.updateActions.remove(property)
                    val action = springs.endActions.remove(property)
                    if (!canceled) action?.invoke()
                }
            }
        }
    animation.spring.stiffness = spec.stiffness
    animation.spring.dampingRatio = spec.damping
    if (onUpdate != null) springs.updateActions[property] = onUpdate
    else springs.updateActions.remove(property)
    if (onEnd != null) springs.endActions[property] = onEnd else springs.endActions.remove(property)
    if (velocity != 0f) animation.setStartVelocity(velocity)
    animation.animateToFinalPosition(target)
}

fun View.springScale(target: Float, spec: Spring = Spring.Default, onEnd: (() -> Unit)? = null) {
    spring(DynamicAnimation.SCALE_X, target, spec)
    spring(DynamicAnimation.SCALE_Y, target, spec, onEnd = onEnd)
}

fun View.cancelSprings() {
    val springs = getTag(R.id.motion_springs) as? Springs ?: return
    springs.endActions.clear()
    springs.updateActions.clear()
    springs.values.forEach(SpringAnimation::cancel)
}

fun View.cancelSpring(property: DynamicAnimation.ViewProperty) {
    val springs = getTag(R.id.motion_springs) as? Springs ?: return
    springs.endActions.remove(property)
    springs.updateActions.remove(property)
    springs[property]?.cancel()
}

fun View.popIn(
    pivotX: Float = width / 2f,
    pivotY: Float = height / 2f,
    from: Float = 0.86f,
    spec: Spring = Spring.Pop,
    delay: Long = 0L,
) {
    cancelSprings()
    animate().cancel()
    if (!Motion.enabled()) {
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
        return
    }
    this.pivotX = pivotX
    this.pivotY = pivotY
    alpha = 0f
    scaleX = from
    scaleY = from
    val start = {
        animate()
            .alpha(1f)
            .setDuration(Motion.FADE_IN)
            .setInterpolator(Motion.standard)
            .withLayer()
            .start()
        springScale(1f, spec)
    }
    if (delay > 0) postDelayed(start, delay) else start()
}

fun View.popOut(to: Float = 0.92f, onEnd: () -> Unit) {
    cancelSprings()
    animate().cancel()
    if (!Motion.enabled() || !isAttachedToWindow) {
        onEnd()
        return
    }
    animate()
        .alpha(0f)
        .scaleX(to)
        .scaleY(to)
        .setDuration(Motion.FADE_OUT)
        .setInterpolator(Motion.emphasizedAccelerate)
        .withLayer()
        .withEndAction(onEnd)
        .start()
}

/** Fades the visible children in one after another, each rising [rise] px into place */
fun ViewGroup.stagger(rise: Float, step: Long = Motion.STAGGER, delay: Long = 0L) {
    if (!Motion.enabled()) return
    children
        .filter { it.isVisible }
        .forEachIndexed { index, child ->
            child.animate().cancel()
            child.alpha = 0f
            child.translationY = rise
            child
                .animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay + index * step)
                .setDuration(Motion.CHANGE)
                .setInterpolator(Motion.emphasizedDecelerate)
                .start()
        }
}

/** Shows or hides with a fade and a small slide; [hidden] is the visibility it is left in */
fun View.fadeVisible(visible: Boolean, slide: Float = 0f, hidden: Int = View.GONE) {
    val hiding = getTag(R.id.motion_hiding) == true
    val showing = isVisible && !hiding
    if (visible == showing) {
        if (!visible && !hiding && visibility != hidden) visibility = hidden
        return
    }
    animate().cancel()
    val ready = Motion.enabled() && isAttachedToWindow && (parent as? View)?.isLaidOut == true
    if (!ready) {
        setTag(R.id.motion_hiding, null)
        alpha = 1f
        translationY = 0f
        visibility = if (visible) View.VISIBLE else hidden
        return
    }
    if (visible) {
        setTag(R.id.motion_hiding, null)
        if (!isVisible) {
            alpha = 0f
            translationY = slide
            visibility = View.VISIBLE
        }
        animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(Motion.CHANGE)
            .setInterpolator(Motion.emphasizedDecelerate)
            .start()
    } else {
        setTag(R.id.motion_hiding, true)
        animate()
            .alpha(0f)
            .translationY(slide)
            .setDuration(Motion.FADE_OUT)
            .setInterpolator(Motion.emphasizedAccelerate)
            .withEndAction {
                setTag(R.id.motion_hiding, null)
                visibility = hidden
                alpha = 1f
                translationY = 0f
            }
            .start()
    }
}

/**
 * Shows or hides with a small pop from [pivotX], [pivotY]; [hidden] is the visibility it is left in
 */
fun View.popVisible(
    visible: Boolean,
    hidden: Int = View.INVISIBLE,
    from: Float = 0.6f,
    pivotX: () -> Float = { width / 2f },
    pivotY: () -> Float = { height / 2f },
    spec: Spring = Spring.Lift,
) {
    val hiding = getTag(R.id.motion_hiding) == true
    val showing = isVisible && !hiding
    if (visible == showing) {
        if (!visible && !hiding && visibility != hidden) visibility = hidden
        return
    }
    val ready = Motion.enabled() && isAttachedToWindow && (parent as? View)?.isLaidOut == true
    if (!ready) {
        cancelSprings()
        animate().cancel()
        setTag(R.id.motion_hiding, null)
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
        visibility = if (visible) View.VISIBLE else hidden
        return
    }
    if (visible) {
        setTag(R.id.motion_hiding, null)
        val wasHidden = !isVisible
        visibility = View.VISIBLE
        if (wasHidden || alpha < 1f) {
            alpha = 0f
            doOnPreDraw { popIn(pivotX(), pivotY(), from, spec) }
        }
    } else {
        setTag(R.id.motion_hiding, true)
        this.pivotX = pivotX()
        this.pivotY = pivotY()
        popOut(from) {
            setTag(R.id.motion_hiding, null)
            visibility = hidden
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
        }
    }
}

/** Lets new content arrive with a short fade and rise, like switching between two screens */
fun View.arrive(rise: Float) {
    if (!Motion.enabled() || !isLaidOut) return
    animate().cancel()
    alpha = 0f
    translationY = rise
    animate()
        .alpha(1f)
        .translationY(0f)
        .setDuration(Motion.CHANGE)
        .setInterpolator(Motion.emphasizedDecelerate)
        .start()
}

/** Animates the next layout pass of this group: size, position and visibility changes */
fun ViewGroup.animateNextChanges() {
    if (!Motion.enabled() || !isLaidOut) return
    TransitionManager.beginDelayedTransition(
        this,
        AutoTransition().apply {
            duration = Motion.CHANGE
            interpolator = Motion.standard
        },
    )
}

/**
 * Presses [target] in while the finger rests on this view, and springs it back when the finger
 * lifts, moves away or the press turns into a scroll. The long press itself is untouched.
 */
@SuppressLint("ClickableViewAccessibility")
fun View.pressOnHold(pressed: Float = Motion.PRESSED_SCALE, target: () -> View? = { this }) {
    val slop = ViewConfiguration.get(context).scaledTouchSlop
    var held: View? = null
    var downX = 0f
    var downY = 0f
    val press = Runnable { held?.springScale(pressed, Spring.Press) }
    val release = {
        removeCallbacks(press)
        held?.springScale(1f, Spring.Pop)
        held = null
    }
    setOnTouchListener { _, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = target()
                downX = event.rawX
                downY = event.rawY
                if (held != null) postDelayed(press, ViewConfiguration.getTapTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE ->
                if (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop) release()
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> release()
        }
        false
    }
}
