/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.view.View
import android.view.ViewGroup
import androidx.core.animation.doOnEnd
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.changehandler.AnimatorChangeHandler
import org.prauga.messages.common.util.Motion
import org.prauga.messages.common.util.extensions.dpToPx

private const val SCREEN_MOTION_MILLIS = 380L

class QkChangeHandler : AnimatorChangeHandler(SCREEN_MOTION_MILLIS, true) {

    override fun getAnimator(
        container: ViewGroup,
        from: View?,
        to: View?,
        isPush: Boolean,
        toAddedToContainer: Boolean,
    ): Animator {
        val animatorSet = AnimatorSet()
        animatorSet.interpolator = Motion.emphasizedDecelerate
        val sign = if (container.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f

        if (isPush) {
            if (from != null) {
                animatorSet.play(
                    ObjectAnimator.ofFloat(
                        from,
                        View.TRANSLATION_X,
                        -sign * from.width.toFloat() / 4,
                    )
                )
            }
            if (to != null) {
                to.translationZ = 8.dpToPx(to.context).toFloat()
                animatorSet.play(
                    ObjectAnimator.ofFloat(to, View.TRANSLATION_X, sign * to.width.toFloat(), 0f)
                )
                animatorSet.doOnEnd { to.translationZ = 0f }
            }
        } else {
            if (from != null) {
                from.translationZ = 8.dpToPx(from.context).toFloat()
                animatorSet.play(
                    ObjectAnimator.ofFloat(from, View.TRANSLATION_X, sign * from.width.toFloat())
                )
            }
            if (to != null) {
                val fromLeft = from?.translationX ?: 0f
                animatorSet.play(
                    ObjectAnimator.ofFloat(
                        to,
                        View.TRANSLATION_X,
                        fromLeft - sign * to.width / 4,
                        0f,
                    )
                )
            }
        }

        return animatorSet
    }

    override fun resetFromView(from: View) {
        from.translationX = 0f
        from.translationZ = 0f
    }

    override fun copy(): ControllerChangeHandler {
        return QkChangeHandler()
    }
}
