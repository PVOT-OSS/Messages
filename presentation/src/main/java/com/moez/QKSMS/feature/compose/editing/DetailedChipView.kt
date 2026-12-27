/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose.editing

import android.content.Context
import android.graphics.PointF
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
import org.prauga.messages.common.widget.MotionPopupWindow
import org.prauga.messages.databinding.ContactChipDetailedBinding
import org.prauga.messages.model.Recipient
import org.prauga.messages.util.PhoneNumberUtils

class DetailedChipView(context: Context, private val phoneNumberUtils: PhoneNumberUtils) :
    FrameLayout(context) {

    private val binding =
        ContactChipDetailedBinding.inflate(LayoutInflater.from(context), this, true)

    private val popup =
        MotionPopupWindow(this, 0, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ContextCompat.getDrawable(context, R.drawable.frost_card))
            elevation = context.resources.getDimension(R.dimen.newmsg_chip_card_elevation)
            isOutsideTouchable = true
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        }

    private val anchorListener =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) = hideImmediately()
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
        val name = recipient.getDisplayName()
        binding.avatar.setRecipient(recipient)
        binding.name.text = name
        binding.info.text = phoneNumberUtils.formatNumber(recipient.address)
        binding.info.isVisible = recipient.contact?.name?.isNotBlank() == true
        binding.delete.contentDescription = context.getString(R.string.newmsg_chip_remove_cd, name)
    }

    fun show(chip: View, pill: View) {
        val root = chip.rootView
        if (root.width <= 0 || root.height <= 0) return
        val bars =
            ViewCompat.getRootWindowInsets(chip)
                ?.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime()
                )
        val gap = resources.getDimensionPixelSize(R.dimen.newmsg_chip_card_gap)
        val side =
            maxOf(bars?.left ?: 0, bars?.right ?: 0) +
                resources.getDimensionPixelSize(R.dimen.newmsg_chip_card_margin)
        val cardWidth = (root.width - 2 * side).coerceAtLeast(1)

        layoutDirection = chip.layoutDirection
        measure(
            View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )

        val location = IntArray(2)
        pill.getLocationInWindow(location)
        val top = (bars?.top ?: 0) + gap
        val bottom = root.height - (bars?.bottom ?: 0) - gap - measuredHeight
        val below = location[1] + pill.height + gap
        val y =
            when (below <= bottom) {
                true -> below
                false -> (location[1] - gap - measuredHeight).coerceAtLeast(top)
            }

        anchor = chip
        chip.addOnAttachStateChangeListener(anchorListener)
        popup.width = cardWidth
        val from = IntArray(2).also(chip::getLocationOnScreen)
        popup.origin = PointF(from[0] + chip.width / 2f, from[1] + chip.height / 2f)
        popup.showAtLocation(root, Gravity.TOP or Gravity.START, side, y)
    }

    fun hide() {
        popup.dismiss()
    }

    fun hideImmediately() {
        popup.dismissImmediately()
    }

    fun setOnDeleteListener(listener: (View) -> Unit) {
        binding.delete.setOnClickListener(listener)
    }
}
