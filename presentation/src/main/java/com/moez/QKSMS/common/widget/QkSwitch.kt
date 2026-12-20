/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import androidx.appcompat.widget.SwitchCompat
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.extensions.getColorCompat
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.withAlpha
import org.prauga.messages.injection.appComponent
import org.prauga.messages.util.Preferences

class QkSwitch @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    SwitchCompat(context, attrs) {

    @Inject lateinit var colors: Colors
    @Inject lateinit var prefs: Preferences

    init {
        if (!isInEditMode) {
            appComponent.inject(this)
        }

        setThumbResource(R.drawable.switch_thumb)
        setTrackResource(R.drawable.switch_track)
        switchMinWidth = resources.getDimensionPixelSize(R.dimen.shared_settings_switch_width)
        setEnforceSwitchWidth(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()

        if (!isInEditMode) {
            val thumb = context.getColorCompat(android.R.color.white)
            val on = colors.theme().theme
            val off = context.resolveThemeColor(R.attr.switchTrackEnabled)

            thumbTintList =
                ColorStateList(
                    arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                    intArrayOf(thumb.withAlpha(0x99), thumb),
                )

            trackTintList =
                ColorStateList(
                    arrayOf(
                        intArrayOf(-android.R.attr.state_enabled, android.R.attr.state_checked),
                        intArrayOf(-android.R.attr.state_enabled),
                        intArrayOf(android.R.attr.state_checked),
                        intArrayOf(),
                    ),
                    intArrayOf(on.withAlpha(0x66), off.withAlpha(0x66), on, off),
                )
        }
    }
}
