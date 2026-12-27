/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Region
import android.os.Build
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.databinding.GroupAvatarViewBinding
import org.prauga.messages.model.Recipient

class GroupAvatarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {

    private var layout: GroupAvatarViewBinding =
        GroupAvatarViewBinding.inflate(LayoutInflater.from(context), this)

    private val gap = Path()

    var recipients: List<Recipient> = ArrayList()
        set(value) {
            field = value.sortedWith(compareByDescending { contact -> contact.contact?.lookupKey })
            updateView()
        }

    override fun onFinishInflate() {
        super.onFinishInflate()

        if (!isInEditMode) {
            updateView()
        }
    }

    private var isGroupLayout: Boolean? = null

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (recipients.size >= 2) rebuildGap()
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child !== layout.avatar2Frame || recipients.size < 2 || gap.isEmpty) {
            return super.drawChild(canvas, child, drawingTime)
        }

        val checkpoint = canvas.save()
        clipOut(canvas, gap)
        val drawn = super.drawChild(canvas, child, drawingTime)
        canvas.restoreToCount(checkpoint)
        return drawn
    }

    @Suppress("DEPRECATION")
    private fun clipOut(canvas: Canvas, path: Path) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canvas.clipOutPath(path)
        } else {
            canvas.clipPath(path, Region.Op.DIFFERENCE)
        }
    }

    private fun updateView() {
        val group = recipients.size > 1
        if (isGroupLayout != group) {
            isGroupLayout = group
            val padding = (if (group) PAIR_PADDING_DP else SINGLE_PADDING_DP).dpToPx(context)
            layout.avatar1Frame.updateLayoutParams<LayoutParams> {
                matchConstraintPercentWidth = if (group) PAIR_WIDTH else 1.0f
            }
            layout.avatar1Frame.setPadding(padding, padding, padding, padding)
            layout.avatar2Frame.isVisible = group
        }

        recipients.getOrNull(0).run(layout.avatar1::setRecipient)
        recipients.getOrNull(1).run(layout.avatar2::setRecipient)
        if (group) updateGap() else gap.rewind()
    }

    private fun updateGap() {
        rebuildGap()
        invalidate()
    }

    private fun rebuildGap() {
        val frame = layout.avatar1Frame
        val radius = layout.avatar1.cornerRadius() + frame.paddingTop
        gap.rewind()
        gap.addRoundRect(
            frame.left.toFloat(),
            frame.top.toFloat(),
            frame.right.toFloat(),
            frame.bottom.toFloat(),
            radius,
            radius,
            Path.Direction.CW,
        )
    }

    private companion object {
        const val PAIR_WIDTH = 0.64f
        const val PAIR_PADDING_DP = 2
        const val SINGLE_PADDING_DP = 4
    }
}
