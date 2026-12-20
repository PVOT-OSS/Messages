/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.settings.swipe

import androidx.annotation.DrawableRes
import org.prauga.messages.R

data class SwipeActionsState(
    @DrawableRes val rightIcon: Int = R.drawable.inbox_swipe_ic_archive,
    val rightLabel: String = "",
    val rightDestructive: Boolean = false,
    @DrawableRes val leftIcon: Int = R.drawable.inbox_swipe_ic_archive,
    val leftLabel: String = "",
    val leftDestructive: Boolean = false,
)
