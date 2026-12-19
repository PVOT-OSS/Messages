/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose.editing

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.animation.AlphaAnimation
import android.widget.RelativeLayout
import org.prauga.messages.common.util.AnimationConfig
import org.prauga.messages.databinding.ContactChipDetailedBinding
import org.prauga.messages.model.Recipient

class DetailedChipView(context: Context) : RelativeLayout(context) {

    private val binding: ContactChipDetailedBinding

    init {
        binding = ContactChipDetailedBinding.inflate(LayoutInflater.from(context), this, true)

        setOnClickListener { hide() }

        visibility = View.GONE

        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun setRecipient(recipient: Recipient) {
        binding.avatar.setRecipient(recipient)
        binding.name.text = recipient.contact?.name?.takeIf { it.isNotBlank() } ?: recipient.address
        binding.info.text = recipient.address
    }

    fun show() {
        startAnimation(AlphaAnimation(0f, 1f).apply { duration = AnimationConfig.FADE_DURATION_MS })

        visibility = View.VISIBLE
        requestFocus()
        isClickable = true
    }

    fun hide() {
        startAnimation(AlphaAnimation(1f, 0f).apply { duration = AnimationConfig.FADE_DURATION_MS })

        visibility = View.GONE
        clearFocus()
        isClickable = false
    }

    fun setOnDeleteListener(listener: (View) -> Unit) {
        binding.delete.setOnClickListener(listener)
    }
}
