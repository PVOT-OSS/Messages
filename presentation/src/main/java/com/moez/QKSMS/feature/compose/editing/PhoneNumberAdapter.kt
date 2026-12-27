/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose.editing

import android.view.LayoutInflater
import android.view.ViewGroup
import org.prauga.messages.common.base.QkAdapter
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.common.util.SearchHighlighter
import org.prauga.messages.databinding.ContactNumberListItemBinding
import org.prauga.messages.model.PhoneNumber
import org.prauga.messages.util.PhoneNumberUtils

class PhoneNumberAdapter(
    private val phoneNumberUtils: PhoneNumberUtils,
    private val highlighter: SearchHighlighter,
) : QkAdapter<PhoneNumber, QkBindingViewHolder<ContactNumberListItemBinding>>() {

    companion object {
        private const val PAYLOAD_QUERY = "query"
    }

    var query: String = ""
        set(value) {
            if (field == value) return
            field = value
            notifyItemRangeChanged(0, itemCount, PAYLOAD_QUERY)
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): QkBindingViewHolder<ContactNumberListItemBinding> {
        val binding =
            ContactNumberListItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return QkBindingViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: QkBindingViewHolder<ContactNumberListItemBinding>,
        position: Int,
    ) {
        val number = getItem(position)
        val address = phoneNumberUtils.formatNumber(number.address)

        holder.binding.address.text =
            if (query.isEmpty()) address else highlighter.highlight(address, query)
        holder.binding.type.text = number.type
    }

    override fun areItemsTheSame(old: PhoneNumber, new: PhoneNumber): Boolean {
        return old.type == new.type && old.address == new.address
    }

    override fun areContentsTheSame(old: PhoneNumber, new: PhoneNumber): Boolean {
        return old.type == new.type && old.address == new.address
    }
}
