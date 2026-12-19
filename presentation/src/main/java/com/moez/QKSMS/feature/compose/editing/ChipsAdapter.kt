/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose.editing

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.RelativeLayout
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import io.reactivex.subjects.PublishSubject
import javax.inject.Inject
import org.prauga.messages.app.R
import org.prauga.messages.common.base.QkAdapter
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.extensions.getColorCompat
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.setBackgroundTint
import org.prauga.messages.databinding.ContactChipBinding
import org.prauga.messages.model.Recipient

class ChipsAdapter @Inject constructor(private val colors: Colors) :
    QkAdapter<Recipient, QkBindingViewHolder<ContactChipBinding>>() {

    companion object {
        private const val TINT_ALPHA = 40
        private const val MIN_TEXT_CONTRAST = 3.0
        private const val TEXT_BLEND_RATIO = 0.4f
    }

    var view: RecyclerView? = null
    val chipDeleted: PublishSubject<Recipient> = PublishSubject.create<Recipient>()

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): QkBindingViewHolder<ContactChipBinding> {
        val binding = ContactChipBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        tintChip(binding)
        return QkBindingViewHolder(binding).apply {
            binding.root.setOnClickListener {
                val chip = getItemOrNull(adapterPosition) ?: return@setOnClickListener
                showDetailedChip(binding.root.context, chip)
            }
        }
    }

    override fun onBindViewHolder(holder: QkBindingViewHolder<ContactChipBinding>, position: Int) {
        val recipient = getItem(position)

        holder.binding.name.text =
            recipient.contact?.name?.takeIf { it.isNotBlank() } ?: recipient.address
    }

    private fun tintChip(binding: ContactChipBinding) {
        val context = binding.root.context
        val accent = colors.theme().theme
        val surface = context.getColorCompat(R.color.frost_surface)
        val background =
            ColorUtils.compositeColors(ColorUtils.setAlphaComponent(accent, TINT_ALPHA), surface)
        val text =
            when (ColorUtils.calculateContrast(accent, background) < MIN_TEXT_CONTRAST) {
                true -> {
                    val textPrimary = context.resolveThemeColor(android.R.attr.textColorPrimary)
                    ColorUtils.blendARGB(accent, textPrimary, TEXT_BLEND_RATIO)
                }
                false -> accent
            }

        binding.content.setBackgroundTint(background)
        binding.name.setTextColor(text)
    }

    /**
     * The [context] has to come from a view, because we're inflating a view that used themed attrs
     */
    private fun showDetailedChip(context: Context, recipient: Recipient) {
        val detailedChipView = DetailedChipView(context)
        detailedChipView.setRecipient(recipient)

        val rootView = view?.rootView as ViewGroup

        val layoutParams =
            RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )

        layoutParams.topMargin = context.resources.getDimensionPixelSize(R.dimen.margin_chip_top)
        layoutParams.marginStart =
            context.resources.getDimensionPixelSize(R.dimen.margin_chip_start)

        rootView.addView(detailedChipView, layoutParams)
        detailedChipView.show()

        detailedChipView.setOnDeleteListener {
            chipDeleted.onNext(recipient)
            detailedChipView.hide()
        }
    }
}
