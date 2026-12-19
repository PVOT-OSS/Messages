/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.common.util.extensions.getColorCompat
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.setBackgroundTint
import org.prauga.messages.databinding.GroupAvatarViewBinding
import org.prauga.messages.model.Recipient

class GroupAvatarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {

    private var layout: GroupAvatarViewBinding =
        GroupAvatarViewBinding.inflate(LayoutInflater.from(context), this)

    private val ring: GradientDrawable? =
        layout.avatar1Frame.background?.mutate() as? GradientDrawable

    var recipients: List<Recipient> = ArrayList()
        set(value) {
            field = value.sortedWith(compareByDescending { contact -> contact.contact?.lookupKey })
            updateView()
        }

    init {
        layout.avatar1Frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateRing() }
    }

    override fun onFinishInflate() {
        super.onFinishInflate()

        if (!isInEditMode) {
            updateView()
        }
    }

    private fun updateView() {
        val group = recipients.size > 1
        val padding = (if (group) PAIR_PADDING_DP else SINGLE_PADDING_DP).dpToPx(context)

        layout.avatar1Frame.setBackgroundTint(
            when (group) {
                true -> context.resolveThemeColor(android.R.attr.windowBackground)
                false -> context.getColorCompat(android.R.color.transparent)
            }
        )
        layout.avatar1Frame.updateLayoutParams<LayoutParams> {
            matchConstraintPercentWidth = if (group) PAIR_WIDTH else 1.0f
        }
        layout.avatar1Frame.setPadding(padding, padding, padding, padding)
        layout.avatar2Frame.isVisible = group

        recipients.getOrNull(0).run(layout.avatar1::setRecipient)
        recipients.getOrNull(1).run(layout.avatar2::setRecipient)
        updateRing()
    }

    private fun updateRing() {
        val ring = ring ?: return
        val radius = layout.avatar1.cornerRadius() + layout.avatar1Frame.paddingTop
        if (ring.cornerRadius != radius) {
            ring.cornerRadius = radius
        }
    }

    private companion object {
        const val PAIR_WIDTH = 0.64f
        const val PAIR_PADDING_DP = 2
        const val SINGLE_PADDING_DP = 4
    }
}
