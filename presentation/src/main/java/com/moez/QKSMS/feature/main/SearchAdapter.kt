/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.main

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import io.realm.Realm
import java.text.BreakIterator
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkAdapter
import org.prauga.messages.common.util.DateFormatter
import org.prauga.messages.common.util.SearchHighlighter
import org.prauga.messages.databinding.SearchItemHeaderBinding
import org.prauga.messages.databinding.SearchItemMessageBinding
import org.prauga.messages.databinding.SearchItemMoreBinding
import org.prauga.messages.model.Conversation
import org.prauga.messages.model.Recipient
import org.prauga.messages.model.SearchItem
import org.prauga.messages.repository.ConversationRepository
import org.prauga.messages.util.PhoneNumberUtils

class SearchAdapter
@Inject
constructor(
    private val context: Context,
    private val dateFormatter: DateFormatter,
    private val conversationRepo: ConversationRepository,
    private val phoneNumberUtils: PhoneNumberUtils,
    private val highlighter: SearchHighlighter,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_MESSAGE = 1
        private const val VIEW_TYPE_MORE = 2
        private const val PAYLOAD_QUERY = "query"
        private const val COLLAPSED_MESSAGES = 3
        private const val MIN_HIDDEN_MESSAGES = 2
        private const val EXCERPT_MATCH_LIMIT = 40
        private const val EXCERPT_LEAD_MIN = 20
        private const val EXCERPT_LEAD_MAX = 30
        private const val ELLIPSIS = "…"
        private val WHITESPACE = Regex("\\s+")
    }

    private sealed class Row {
        data class Item(val item: SearchItem) : Row()

        data class More(val conversationId: Long, val hidden: Int) : Row()
    }

    private var items: List<SearchItem> = listOf()

    var data: List<SearchItem>
        get() = items
        set(value) {
            if (items === value) return
            items = value
            conversations.clear()
            updateRows()
            emptyView?.isVisible = value.isEmpty()
        }

    var emptyView: View? = null
        set(value) {
            field = value
            field?.isVisible = items.isEmpty()
        }

    var onHeaderClickListener: ((conversationId: Long) -> Unit)? = null
    var onMessageClickListener: ((conversationId: Long, messageId: Long) -> Unit)? = null

    private var rows: List<Row> = listOf()
    private var query: String = ""
    private val expanded = mutableSetOf<Long>()
    private val conversations = HashMap<Long, Conversation?>()
    private var realm: Realm? = null

    fun submit(query: String, newItems: List<SearchItem>) {
        val trimmed = query.trim()
        val queryChanged = trimmed != this.query
        val dataChanged = newItems !== items
        if (!queryChanged && !dataChanged) return
        if (queryChanged) {
            this.query = trimmed
            expanded.clear()
        }
        if (dataChanged) {
            items = newItems
            conversations.clear()
        }
        updateRows(queryChanged)
        emptyView?.isVisible = items.isEmpty()
    }

    fun setQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed == this.query) return
        this.query = trimmed
        expanded.clear()
        updateRows(notifyQuery = true)
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        if (realm == null || realm?.isClosed == true) {
            realm = Realm.getDefaultInstance()
        }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        conversations.clear()
        realm?.takeIf { !it.isClosed }?.close()
        realm = null
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int {
        return when (val row = rows[position]) {
            is Row.More -> VIEW_TYPE_MORE
            is Row.Item ->
                when (row.item) {
                    is SearchItem.Header -> VIEW_TYPE_HEADER
                    is SearchItem.Message -> VIEW_TYPE_MESSAGE
                }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_HEADER -> {
                val binding = SearchItemHeaderBinding.inflate(inflater, parent, false)
                HeaderViewHolder(binding)
            }
            VIEW_TYPE_MESSAGE -> {
                val binding = SearchItemMessageBinding.inflate(inflater, parent, false)
                MessageViewHolder(binding)
            }
            VIEW_TYPE_MORE -> {
                val binding = SearchItemMoreBinding.inflate(inflater, parent, false)
                MoreViewHolder(binding)
            }
            else -> throw IllegalArgumentException("Unknown view type: $viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.More -> (holder as MoreViewHolder).bind(row.hidden)
            is Row.Item ->
                when (val item = row.item) {
                    is SearchItem.Header -> (holder as HeaderViewHolder).bind(item, position)
                    is SearchItem.Message -> (holder as MessageViewHolder).bind(item)
                }
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.isEmpty() || payloads.any { payload -> payload != PAYLOAD_QUERY }) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        when (val item = itemAt(position)) {
            is SearchItem.Header -> (holder as HeaderViewHolder).highlight(item, position)
            else -> onBindViewHolder(holder, position)
        }
    }

    private fun itemAt(position: Int): SearchItem? = (rows.getOrNull(position) as? Row.Item)?.item

    private fun updateRows(notifyQuery: Boolean = false) {
        val old = rows
        val new = buildRows(data)
        if (old.size.toLong() + new.size > QkAdapter.MAX_DIFF_ITEMS) {
            rows = new
            notifyDataSetChanged()
        } else {
            val diff =
                DiffUtil.calculateDiff(
                    object : DiffUtil.Callback() {
                        override fun getOldListSize() = old.size

                        override fun getNewListSize() = new.size

                        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                            isSameRow(old[oldItemPosition], new[newItemPosition])

                        override fun areContentsTheSame(
                            oldItemPosition: Int,
                            newItemPosition: Int,
                        ) = old[oldItemPosition] == new[newItemPosition]
                    }
                )
            rows = new
            diff.dispatchUpdatesTo(this)
        }
        if (notifyQuery && itemCount > 0) notifyItemRangeChanged(0, itemCount, PAYLOAD_QUERY)
    }

    private fun buildRows(items: List<SearchItem>): List<Row> {
        val result = ArrayList<Row>(items.size)
        var start = 0
        while (start < items.size) {
            var end = start + 1
            while (end < items.size && items[end] !is SearchItem.Header) end++
            val section = items.subList(start, end)
            val id = (section.first() as? SearchItem.Header)?.conversationId
            val hidden = section.size - 1 - COLLAPSED_MESSAGES
            if (id == null || id in expanded || hidden < MIN_HIDDEN_MESSAGES) {
                section.mapTo(result) { item -> Row.Item(item) }
            } else {
                section.take(COLLAPSED_MESSAGES + 1).mapTo(result) { item -> Row.Item(item) }
                result.add(Row.More(id, hidden))
            }
            start = end
        }
        return result
    }

    private fun isSameRow(old: Row, new: Row): Boolean {
        val oldItem = (old as? Row.Item)?.item
        val newItem = (new as? Row.Item)?.item
        return when {
            old is Row.More && new is Row.More -> old.conversationId == new.conversationId
            oldItem is SearchItem.Header && newItem is SearchItem.Header ->
                oldItem.conversationId == newItem.conversationId
            oldItem is SearchItem.Message && newItem is SearchItem.Message ->
                oldItem.messageId == newItem.messageId
            else -> false
        }
    }

    private fun conversation(id: Long): Conversation? {
        conversations[id]?.takeIf { it.isValid }?.let { return it }
        val activeRealm = realm?.takeIf { !it.isClosed }
        val found =
            activeRealm?.where(Conversation::class.java)?.equalTo("id", id)?.findFirst()
                ?: conversationRepo.getConversation(id)
        conversations[id] = found
        return found
    }

    private fun subtitle(header: SearchItem.Header): String {
        val conversation = conversation(header.conversationId) ?: return ""
        val recipients = conversation.recipients
        recipients.singleOrNull()?.let { recipient ->
            val named =
                recipient.contact?.name.orEmpty().isNotBlank() || conversation.name.isNotBlank()
            return phoneNumberUtils
                .formatNumber(recipient.address)
                .takeIf { number -> named && number != header.title }
                .orEmpty()
        }
        if (highlighter.findMatches(header.title, query).isNotEmpty()) return ""
        return recipients
            .asSequence()
            .map { recipient -> memberLabel(recipient) }
            .firstOrNull { label -> highlighter.findMatches(label, query).isNotEmpty() }
            .orEmpty()
    }

    private fun memberLabel(recipient: Recipient): String {
        val number = phoneNumberUtils.formatNumber(recipient.address)
        val name = recipient.contact?.name?.trim().orEmpty()
        return if (name.isEmpty()) number
        else context.getString(R.string.search_member_number, name, number)
    }

    private inner class HeaderViewHolder(private val binding: SearchItemHeaderBinding) :
        RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.setOnClickListener {
                val header = itemAt(bindingAdapterPosition) as? SearchItem.Header
                if (header != null) {
                    onHeaderClickListener?.invoke(header.conversationId)
                }
            }
        }

        fun bind(header: SearchItem.Header, position: Int) {
            binding.headerAvatar.recipients =
                conversation(header.conversationId)?.recipients ?: emptyList()
            highlight(header, position)
        }

        fun highlight(header: SearchItem.Header, position: Int) {
            val subtitle = subtitle(header)
            binding.headerTitle.text = highlighter.highlight(header.title, query)
            binding.headerSubtitle.text = highlighter.highlight(subtitle, query)
            binding.headerSubtitle.isVisible = subtitle.isNotEmpty()

            val next = rows.getOrNull(position + 1)
            val alone = next == null || (next as? Row.Item)?.item is SearchItem.Header
            binding.headerOpen.isVisible = alone
            binding.headerGap.isVisible = alone
            binding.headerDivider.isVisible = alone
        }
    }

    private inner class MessageViewHolder(private val binding: SearchItemMessageBinding) :
        RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.setOnClickListener {
                val message = itemAt(bindingAdapterPosition) as? SearchItem.Message
                if (message != null) {
                    onMessageClickListener?.invoke(message.conversationId, message.messageId)
                }
            }
        }

        fun bind(message: SearchItem.Message) {
            val excerpt = excerptAroundMatch(message.body.replace(WHITESPACE, " ").trim())
            val sender = message.sender?.takeIf { it.isNotBlank() }
            val text =
                when {
                    message.isMe -> context.getString(R.string.main_sender_you, excerpt)
                    sender != null ->
                        context.getString(R.string.search_sender_message, sender, excerpt)
                    else -> excerpt
                }
            val start =
                if (text.endsWith(excerpt)) text.length - excerpt.length
                else text.indexOf(excerpt).coerceAtLeast(0)
            val end = (start + excerpt.length).coerceAtMost(text.length)
            binding.messageBody.text = highlighter.highlight(text, query, start, end)
            binding.messageDate.text =
                dateFormatter.getThreadTimestamp(message.timestamp).toString()
        }
    }

    private inner class MoreViewHolder(private val binding: SearchItemMoreBinding) :
        RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.setOnClickListener {
                val more = rows.getOrNull(bindingAdapterPosition) as? Row.More
                if (more != null) {
                    expanded.add(more.conversationId)
                    updateRows()
                }
            }
        }

        fun bind(hidden: Int) {
            binding.moreLabel.text =
                context.resources.getQuantityString(R.plurals.search_show_more, hidden, hidden)
        }
    }

    private fun excerptAroundMatch(body: String): String {
        val index = highlighter.findMatches(body, query).firstOrNull()?.first ?: return body
        if (index <= EXCERPT_MATCH_LIMIT) return body

        val space = body.lastIndexOf(' ', index - EXCERPT_LEAD_MIN)
        val start =
            if (space >= index - EXCERPT_LEAD_MAX) space + 1
            else graphemeStart(body, index - EXCERPT_LEAD_MIN)
        return ELLIPSIS + body.substring(start)
    }

    private fun graphemeStart(text: String, offset: Int): Int {
        val breaks = BreakIterator.getCharacterInstance()
        breaks.setText(text)
        return if (breaks.isBoundary(offset)) offset else breaks.preceding(offset).coerceAtLeast(0)
    }
}
