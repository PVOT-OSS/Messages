/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversations

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.text.buildSpannedString
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.moez.QKSMS.common.widget.FastScrollerView
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.rxkotlin.plusAssign
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.base.QkRealmAdapter
import org.prauga.messages.common.base.QkViewHolder
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.DateFormatter
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.databinding.ConversationListItemBinding
import org.prauga.messages.model.Conversation
import org.prauga.messages.model.Message
import org.prauga.messages.repository.ScheduledMessageRepository

class ConversationsAdapter
@Inject
constructor(
    private val colors: Colors,
    private val context: Context,
    private val dateFormatter: DateFormatter,
    private val scheduledMessageRepo: ScheduledMessageRepository,
    private val navigator: Navigator,
) : QkRealmAdapter<Conversation, QkViewHolder>(), FastScrollerView.SectionTitleProvider {
    private val disposables = CompositeDisposable()
    private val selectionWatch = CompositeDisposable()
    private var scheduledConversations = emptySet<Long>()
    private var selectedIds = emptyList<Long>()

    var selecting = false
        set(value) {
            if (field == value) return
            val wasShowing = showChecks
            field = value
            if (showChecks != wasShowing) notifyItemRangeChanged(0, itemCount)
        }

    val selectedConversations: List<Long>
        get() = selectedIds

    private val showChecks: Boolean
        get() = selecting || selectedIds.isNotEmpty()

    init {
        // This is how we access the threadId for the swipe actions
        setHasStableIds(true)

        selectionWatch +=
            selectionChanges.subscribe { ids ->
                val wasShowing = showChecks
                selectedIds = ids.toList()
                if (showChecks != wasShowing) notifyItemRangeChanged(0, itemCount)
            }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): QkViewHolder {
        val layoutInflater = LayoutInflater.from(parent.context)
        val binding = ConversationListItemBinding.inflate(layoutInflater, parent, false)

        binding.title.setTypeface(binding.title.typeface, Typeface.BOLD)
        binding.snippet.setTag(R.id.snippet, binding.snippet.typeface)

        if (viewType == 1) {
            binding.unread.isVisible = true
        }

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
                    if (!showChecks) return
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
                when (toggleSelection(conversation.id, selecting)) {
                    true -> binding.root.isActivated = isSelected(conversation.id)
                    false -> navigator.showConversation(conversation.id)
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
        val lastMessage = conversation.lastMessage

        holder.containerView.isActivated = isSelected(conversation.id)

        binding.selectCheck.isVisible = showChecks
        binding.openChat.isVisible = !showChecks
        binding.unread.setTint(colors.theme().theme)

        binding.avatars.recipients = conversation.recipients
        binding.title.collapseEnabled = conversation.recipients.size > 1
        binding.title.text = buildSpannedString { append(conversation.getTitle()) }
        binding.date.text =
            conversation.date.takeIf { it > 0 }?.let(dateFormatter::getConversationTimestamp)
        val summary = lastMessage?.takeIf { it.isMms() }?.let(::mmsSummary) ?: conversation.snippet
        val snippet =
            when {
                conversation.draft.isNotEmpty() ->
                    context.getString(R.string.main_sender_draft, conversation.draft)
                conversation.me -> context.getString(R.string.main_sender_you, summary)
                else -> summary
            }
        binding.snippet.text = snippet?.replace(WHITESPACE, " ")

        // Make the preview in italics if draft
        binding.snippet.setTypeface(
            binding.snippet.getTag(R.id.snippet) as? Typeface,
            if (conversation.draft.isNotEmpty()) Typeface.ITALIC else Typeface.NORMAL,
        )

        binding.failed.isVisible = lastMessage?.isFailedMessage() == true
        binding.scheduled.isVisible = conversation.id in scheduledConversations
        binding.pinned.isVisible = conversation.pinned

        ViewCompat.setStateDescription(
            holder.containerView,
            context.getString(R.string.main_filter_unread).takeIf { conversation.unread },
        )
    }

    override fun getItemId(position: Int): Long {
        return getItem(position)?.id ?: -1
    }

    override fun getItemViewType(position: Int): Int {
        return if (getItem(position)?.unread == false) 0 else 1
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        disposables +=
            scheduledMessageRepo
                .getScheduledMessages()
                .asFlowable()
                .map { messages -> messages.map { message -> message.conversationId }.toSet() }
                .subscribe { ids ->
                    if (ids == scheduledConversations) return@subscribe
                    scheduledConversations = ids
                    notifyItemRangeChanged(0, itemCount)
                }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        disposables.clear()
    }

    /** Public method to start selection mode by selecting the first item */
    fun startSelectionMode() {
        if (itemCount > 0) {
            val firstId = getItemId(0)
            toggleSelection(firstId, force = true)
            notifyItemChanged(0)
        }
    }

    fun restoreSelection(ids: LongArray) {
        ids.filterNot(::isSelected).forEach { id -> toggleSelection(id) }
        notifyDataSetChanged()
    }

    override fun getSectionTitle(position: Int): String {
        val conversation = getItem(position) ?: return ""
        val timestamp = conversation.date
        return if (timestamp > 0) {
            dateFormatter.getConversationTimestamp(timestamp) ?: ""
        } else {
            ""
        }
    }

    private fun mmsSummary(message: Message): String? =
        (listOf(message.getCleansedSubject()) + message.parts.mapNotNull { it.getSummary() })
            .map { part -> part.replace(WHITESPACE, " ").trim() }
            .filter { part -> part.isNotEmpty() }
            .joinToString(" · ")
            .takeIf { summary -> summary.isNotEmpty() }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}
