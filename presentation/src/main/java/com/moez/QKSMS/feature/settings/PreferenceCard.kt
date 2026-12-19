/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.settings

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import org.prauga.messages.R

class PreferenceCard @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    init {
        val stroke = resources.getDimensionPixelSize(R.dimen.shared_settings_card_stroke)
        val divider = R.drawable.shared_settings_card_divider
        orientation = VERTICAL
        setPadding(stroke, stroke, stroke, stroke)
        setBackgroundResource(R.drawable.frost_card)
        dividerDrawable = ContextCompat.getDrawable(context, divider)
        showDividers = SHOW_DIVIDER_MIDDLE
        clipToOutline = true
    }
}
