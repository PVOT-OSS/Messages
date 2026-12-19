/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.blocking.messages

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.rxkotlin.plusAssign
import io.reactivex.subjects.PublishSubject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkRealmAdapter
import org.prauga.messages.common.base.QkViewHolder
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.DateFormatter
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.databinding.ConversationListItemBinding
import org.prauga.messages.model.Conversation
import org.prauga.messages.util.Preferences

class BlockedMessagesAdapter
@Inject
constructor(
    private val colors: Colors,
    private val context: Context,
    private val dateFormatter: DateFormatter,
) : QkRealmAdapter<Conversation, QkViewHolder>() {

    val clicks: PublishSubject<Long> = PublishSubject.create()

    private val selectionWatch = CompositeDisposable()
    private var selecting = false

    init {
        selectionWatch +=
            selectionChanges.subscribe { ids ->
                val wasSelecting = selecting
                selecting = ids.isNotEmpty()
                if (selecting != wasSelecting) notifyItemRangeChanged(0, itemCount)
            }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): QkViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ConversationListItemBinding.inflate(inflater, parent, false)

        binding.title.setTypeface(binding.title.typeface, Typeface.BOLD)
        binding.unread.isVisible = viewType == 1
        binding.pinned.isVisible = false
        binding.scheduled.isVisible = false
        binding.failed.isVisible = false

        val theme = colors.theme()
        val ring = parent.context.resolveThemeColor(android.R.attr.textColorTertiary)
        binding.selectCheck.backgroundTintList =
            ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_activated), intArrayOf()),
                intArrayOf(theme.theme, ring),
            )
        binding.selectCheck.imageTintList = ColorStateList.valueOf(theme.textPrimary)

        ViewCompat.setAccessibilityDelegate(
            binding.root,
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    if (!selecting) return
                    info.isCheckable = true
                    info.checked =
                        if (host.isActivated) AccessibilityNodeInfo.CHECKED_STATE_TRUE
                        else AccessibilityNodeInfo.CHECKED_STATE_FALSE
                }
            },
        )

        return QkViewHolder(binding.root).apply {
            binding.root.setOnClickListener {
                val conversation = getItem(adapterPosition) ?: return@setOnClickListener
                when (toggleSelection(conversation.id, false)) {
                    true -> binding.root.isActivated = isSelected(conversation.id)
                    false -> clicks.onNext(conversation.id)
                }
            }
            binding.root.setOnLongClickListener {
                val conversation = getItem(adapterPosition) ?: return@setOnLongClickListener true
                toggleSelection(conversation.id)
                binding.root.isActivated = isSelected(conversation.id)
                true
            }
        }
    }

    override fun onBindViewHolder(holder: QkViewHolder, position: Int) {
        val conversation = getItem(position) ?: return
        val binding = ConversationListItemBinding.bind(holder.containerView)

        holder.containerView.isActivated = isSelected(conversation.id)

        binding.selectCheck.isVisible = selecting
        binding.openChat.isVisible = !selecting
        binding.unread.setTint(colors.theme().theme)

        binding.avatars.recipients = conversation.recipients
        binding.title.collapseEnabled = conversation.recipients.size > 1
        binding.title.text = conversation.getTitle()
        binding.date.text =
            conversation.date.takeIf { it > 0 }?.let(dateFormatter::getConversationTimestamp)

        val blocker =
            when (conversation.blockingClient) {
                Preferences.BLOCKING_MANAGER_CC ->
                    context.getString(R.string.blocking_manager_call_control_title)
                Preferences.BLOCKING_MANAGER_SIA ->
                    context.getString(R.string.blocking_manager_sia_title)
                else -> null
            }
        val reason =
            blocker?.let { name ->
                listOfNotNull(name, conversation.blockReason?.takeIf { it.isNotBlank() })
            }
        val preview =
            conversation.snippet?.replace(WHITESPACE, " ")?.let { snippet ->
                when (conversation.me) {
                    true -> context.getString(R.string.main_sender_you, snippet)
                    false -> snippet
                }
            }
        binding.snippet.text =
            listOfNotNull(reason?.joinToString(" · "), preview)
                .filter { line -> line.isNotBlank() }
                .joinToString("\n")

        ViewCompat.setStateDescription(
            holder.containerView,
            context.getString(R.string.main_filter_unread).takeIf { conversation.unread },
        )
    }

    override fun getItemViewType(position: Int): Int {
        val conversation = getItem(position)
        return if (conversation?.unread == false) 0 else 1
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}
