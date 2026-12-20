/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.f2prateek.rx.preferences2.RxSharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.messages.R
import org.prauga.messages.util.PhoneNumberUtils
import org.prauga.messages.util.Preferences
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ColorsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val sharedPrefs = context.getSharedPreferences("colors-test", 0)
    private val colors =
        Colors(
            context,
            PhoneNumberUtils(context),
            Preferences(context, RxSharedPreferences.create(sharedPrefs), sharedPrefs),
        )
    private val white = context.getColor(R.color.textPrimaryDark)
    private val dark = context.getColor(R.color.textPrimary)

    @Test
    fun givenTheDefaultAccents_whenPickingTextOnThem_thenWhite() {
        assertEquals(white, colors.textPrimaryOnThemeForColor(Color.parseColor("#5A4BFF")))
        assertEquals(white, colors.textPrimaryOnThemeForColor(Color.parseColor("#8577FF")))
    }

    @Test
    fun givenALightAccent_whenPickingTextOnIt_thenDark() {
        assertEquals(dark, colors.textPrimaryOnThemeForColor(Color.parseColor("#9CCC65")))
        assertEquals(dark, colors.textPrimaryOnThemeForColor(Color.parseColor("#8BC34A")))
        assertEquals(dark, colors.textPrimaryOnThemeForColor(Color.parseColor("#7CB342")))
    }

    @Test
    fun givenAnAccentWhereWhiteStillReadsBetter_whenPickingText_thenWhite() {
        assertEquals(white, colors.textPrimaryOnThemeForColor(Color.parseColor("#E57373")))
    }

    @Test
    fun givenALightAccent_whenPickingSecondaryText_thenTheSameSideAsPrimary() {
        val accent = Color.parseColor("#9CCC65")

        assertEquals(
            context.getColor(R.color.textSecondary),
            colors.textSecondaryOnThemeForColor(accent),
        )
        assertEquals(
            context.getColor(R.color.textTertiary),
            colors.textTertiaryOnThemeForColor(accent),
        )
    }
}
