/*
 * SPDX-FileCopyrightText: 2025 peanut250 <209579534+peanut250@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.blocking.filters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.common.base.QkRealmAdapter
import org.prauga.messages.databinding.MessageContentFilterListItemBinding
import org.prauga.messages.model.MessageContentFilter

class MessageContentFiltersAdapter :
    QkRealmAdapter<
        MessageContentFilter,
        QkBindingViewHolder<MessageContentFilterListItemBinding>,
    >() {

    val removeMessageContentFilter: Subject<Long> = PublishSubject.create()

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): QkBindingViewHolder<MessageContentFilterListItemBinding> {
        val binding =
            MessageContentFilterListItemBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
        listOf(binding.caseIcon, binding.regexIcon, binding.contactsIcon).forEach { icon ->
            icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        return QkBindingViewHolder(binding).apply {
            binding.removeFilter.setOnClickListener {
                val filter = getItem(adapterPosition) ?: return@setOnClickListener
                removeMessageContentFilter.onNext(filter.id)
            }
        }
    }

    override fun onBindViewHolder(
        holder: QkBindingViewHolder<MessageContentFilterListItemBinding>,
        position: Int,
    ) {
        val item = getItem(position) ?: return
        val context = holder.itemView.context
        holder.binding.caseIcon.visibility = if (item.caseSensitive) View.VISIBLE else View.GONE
        holder.binding.regexIcon.visibility = if (item.isRegex) View.VISIBLE else View.GONE
        holder.binding.contactsIcon.visibility =
            if (item.includeContacts) View.VISIBLE else View.GONE
        holder.binding.filter.text = item.value
        holder.binding.filter.contentDescription =
            listOfNotNull(
                    item.value,
                    context.getString(R.string.message_content_filters_dialog_case_switch).takeIf {
                        item.caseSensitive
                    },
                    context.getString(R.string.message_content_filters_dialog_regex_switch).takeIf {
                        item.isRegex
                    },
                    context
                        .getString(R.string.message_content_filters_dialog_contacts_switch)
                        .takeIf { item.includeContacts },
                )
                .joinToString(", ")
        holder.binding.removeFilter.contentDescription =
            context.getString(R.string.shared_screens_remove_filter_cd, item.value)
    }
}
