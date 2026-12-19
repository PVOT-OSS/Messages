/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose.editing

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.PopupWindow
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import org.prauga.messages.R
import org.prauga.messages.databinding.ContactChipDetailedBinding
import org.prauga.messages.model.Recipient
import org.prauga.messages.util.PhoneNumberUtils

class DetailedChipView(context: Context, private val phoneNumberUtils: PhoneNumberUtils) :
    FrameLayout(context) {

    private val binding =
        ContactChipDetailedBinding.inflate(LayoutInflater.from(context), this, true)

    private val popup =
        PopupWindow(this, 0, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ContextCompat.getDrawable(context, R.drawable.frost_card))
            elevation = context.resources.getDimension(R.dimen.newmsg_chip_card_elevation)
            isOutsideTouchable = true
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            animationStyle = android.R.style.Animation_Dialog
        }

    private val anchorListener =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) = hide()
        }

    private var anchor: View? = null

    init {
        setOnClickListener { hide() }
        popup.setOnDismissListener {
            anchor?.removeOnAttachStateChangeListener(anchorListener)
            anchor = null
        }
    }

    fun setRecipient(recipient: Recipient) {
        binding.avatar.setRecipient(recipient)
        binding.name.text = recipient.getDisplayName()
        binding.info.text = phoneNumberUtils.formatNumber(recipient.address)
        binding.info.isVisible = recipient.contact?.name?.isNotBlank() == true
    }

    fun show(anchor: View) {
        val root = anchor.rootView
        val bars =
            ViewCompat.getRootWindowInsets(anchor)
                ?.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
        val gap = resources.getDimensionPixelSize(R.dimen.newmsg_chip_card_gap)
        val side =
            maxOf(bars?.left ?: 0, bars?.right ?: 0) +
                resources.getDimensionPixelSize(R.dimen.newmsg_chip_card_margin)
        val cardWidth = root.width - 2 * side

        measure(
            View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )

        val location = IntArray(2)
        anchor.getLocationInWindow(location)
        val top = (bars?.top ?: 0) + gap
        val bottom = root.height - (bars?.bottom ?: 0) - gap - measuredHeight
        val y =
            (location[1] + (anchor.height - measuredHeight) / 2)
                .coerceAtMost(bottom)
                .coerceAtLeast(top)

        this.anchor = anchor
        anchor.addOnAttachStateChangeListener(anchorListener)
        popup.width = cardWidth
        popup.showAtLocation(root, Gravity.TOP or Gravity.START, side, y)
    }

    fun hide() {
        popup.dismiss()
    }

    fun setOnDeleteListener(listener: (View) -> Unit) {
        binding.delete.setOnClickListener(listener)
    }
}
