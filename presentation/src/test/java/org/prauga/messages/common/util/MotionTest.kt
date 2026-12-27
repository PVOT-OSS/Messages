/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util

import android.content.Context
import android.provider.Settings
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.messages.common.widget.MotionItemAnimator
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MotionTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    @Config(sdk = [24])
    fun givenApi24_whenCheckingMotionEnabled_thenReadsAnimatorDurationScaleWithoutCrashing() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        assertTrue(Motion.enabled(context))

        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        assertFalse(Motion.enabled(context))
    }

    @Test
    fun givenMotionItemAnimator_whenAnimateAdd_thenPreservesRiseOffsetAndReportsRunning() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        val view = View(context)
        val holder = object : RecyclerView.ViewHolder(view) {}
        val animator = MotionItemAnimator { 24f }

        val added = animator.animateAdd(holder)

        assertTrue(added)
        assertEquals(24f, view.translationY, 0.01f)
        assertTrue(animator.isRunning)
    }
}
