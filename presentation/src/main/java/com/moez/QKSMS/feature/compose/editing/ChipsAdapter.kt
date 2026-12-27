/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose.editing

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.recyclerview.widget.RecyclerView
import io.reactivex.subjects.PublishSubject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkAdapter
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.extensions.getColorCompat
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.setBackgroundTint
import org.prauga.messages.databinding.ContactChipBinding
import org.prauga.messages.model.Recipient
import org.prauga.messages.util.PhoneNumberUtils

class ChipsAdapter
@Inject
constructor(private val colors: Colors, private val phoneNumberUtils: PhoneNumberUtils) :
    QkAdapter<Recipient, QkBindingViewHolder<ContactChipBinding>>() {

    companion object {
        private const val TINT_ALPHA = 40
        private const val MIN_TEXT_CONTRAST = 3.0
        private const val TEXT_BLEND_RATIO = 0.4f

        fun chipBackgroundColor(context: Context, accent: Int): Int {
            val surface = context.getColorCompat(R.color.frost_surface)
            return ColorUtils.compositeColors(
                ColorUtils.setAlphaComponent(accent, TINT_ALPHA),
                surface,
            )
        }

        fun chipTextColor(context: Context, accent: Int): Int {
            val background = chipBackgroundColor(context, accent)
            return when (ColorUtils.calculateContrast(accent, background) < MIN_TEXT_CONTRAST) {
                true -> {
                    val textPrimary = context.resolveThemeColor(android.R.attr.textColorPrimary)
                    ColorUtils.blendARGB(accent, textPrimary, TEXT_BLEND_RATIO)
                }
                false -> accent
            }
        }
    }

    val chipDeleted: PublishSubject<Recipient> = PublishSubject.create<Recipient>()

    var cardAnchor: View? = null

    private var detailedChip: DetailedChipView? = null
    private var recyclerView: RecyclerView? = null

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): QkBindingViewHolder<ContactChipBinding> {
        val binding = ContactChipBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        tintChip(binding)
        ViewCompat.replaceAccessibilityAction(
            binding.root,
            AccessibilityActionCompat.ACTION_CLICK,
            parent.context.getString(R.string.newmsg_chip_details_action),
            null,
        )
        return QkBindingViewHolder(binding).apply {
            binding.root.setOnClickListener {
                val chip = getItemOrNull(adapterPosition) ?: return@setOnClickListener
                showDetailedChip(binding.content, chip)
            }
        }
    }

    override fun onBindViewHolder(holder: QkBindingViewHolder<ContactChipBinding>, position: Int) {
        val recipient = getItem(position)

        holder.binding.name.text = recipient.getDisplayName()
    }

    override fun onDatasetChanged() {
        super.onDatasetChanged()
        hideDetailedChip()
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        this.recyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        if (this.recyclerView === recyclerView) this.recyclerView = null
        detailedChip?.hideImmediately()
        detailedChip = null
    }

    private fun tintChip(binding: ContactChipBinding) {
        val context = binding.root.context
        val accent = colors.theme().theme

        binding.content.setBackgroundTint(chipBackgroundColor(context, accent))
        binding.name.setTextColor(chipTextColor(context, accent))
    }

    private fun showDetailedChip(anchor: View, recipient: Recipient) {
        hideDetailedChip()

        val card = DetailedChipView(anchor.context, phoneNumberUtils)
        card.setRecipient(recipient)
        card.setOnDeleteListener {
            chipDeleted.onNext(recipient)
            card.hide()
        }

        detailedChip = card
        card.show(anchor, cardAnchor ?: recyclerView ?: anchor)
    }

    private fun hideDetailedChip() {
        detailedChip?.hide()
        detailedChip = null
    }
}
