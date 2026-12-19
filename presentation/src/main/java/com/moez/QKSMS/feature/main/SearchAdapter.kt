/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.main

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import java.text.BreakIterator
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkAdapter
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.DateFormatter
import org.prauga.messages.databinding.SearchItemHeaderBinding
import org.prauga.messages.databinding.SearchItemMessageBinding
import org.prauga.messages.extensions.foldLatinAccents
import org.prauga.messages.model.SearchItem
import org.prauga.messages.repository.ConversationRepository
import org.prauga.messages.util.PhoneNumberUtils

class SearchAdapter
@Inject
constructor(
    colors: Colors,
    private val context: Context,
    private val dateFormatter: DateFormatter,
    private val conversationRepo: ConversationRepository,
    private val phoneNumberUtils: PhoneNumberUtils,
) : QkAdapter<SearchItem, RecyclerView.ViewHolder>() {

    companion object {
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_MESSAGE = 1
        private const val PAYLOAD_QUERY = "query"
        private const val EXCERPT_MATCH_LIMIT = 40
        private const val EXCERPT_LEAD_MIN = 20
        private const val EXCERPT_LEAD_MAX = 30
        private const val ELLIPSIS = "…"
        private val WHITESPACE = Regex("\\s+")
    }

    private val highlightColor: Int by lazy { colors.theme().highlight }
    private var query: String = ""
    var onHeaderClickListener: ((conversationId: Long) -> Unit)? = null
    var onMessageClickListener: ((conversationId: Long, messageId: Long) -> Unit)? = null

    fun setQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed == this.query) return
        this.query = trimmed
        notifyItemRangeChanged(0, itemCount, PAYLOAD_QUERY)
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position)) {
            is SearchItem.Header -> VIEW_TYPE_HEADER
            is SearchItem.Message -> VIEW_TYPE_MESSAGE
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
            else -> throw IllegalArgumentException("Unknown view type: $viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is SearchItem.Header -> (holder as HeaderViewHolder).bind(item)
            is SearchItem.Message -> (holder as MessageViewHolder).bind(item)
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
        when (val item = getItem(position)) {
            is SearchItem.Header -> (holder as HeaderViewHolder).highlight(item)
            is SearchItem.Message -> (holder as MessageViewHolder).bind(item)
        }
    }

    override fun areItemsTheSame(old: SearchItem, new: SearchItem): Boolean {
        return when {
            old is SearchItem.Header && new is SearchItem.Header ->
                old.conversationId == new.conversationId
            old is SearchItem.Message && new is SearchItem.Message -> old.messageId == new.messageId
            else -> false
        }
    }

    inner class HeaderViewHolder(private val binding: SearchItemHeaderBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private var subtitle: String = ""

        init {
            binding.root.setOnClickListener {
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    val item = getItem(position)
                    if (item is SearchItem.Header) {
                        onHeaderClickListener?.invoke(item.conversationId)
                    }
                }
            }
        }

        fun bind(header: SearchItem.Header) {
            // Get conversation to access recipients for avatar and phone number
            val conversation = conversationRepo.getConversation(header.conversationId)
            binding.headerAvatar.recipients = conversation?.recipients ?: emptyList()

            val recipient = conversation?.recipients?.singleOrNull()
            val named =
                recipient?.contact?.name.orEmpty().isNotBlank() ||
                    conversation?.name.orEmpty().isNotBlank()
            subtitle =
                recipient
                    ?.takeIf { named }
                    ?.let { phoneNumberUtils.formatNumber(it.address) }
                    ?.takeIf { number -> number != header.title }
                    .orEmpty()
            highlight(header)
        }

        fun highlight(header: SearchItem.Header) {
            binding.headerTitle.text = highlightText(header.title, query)
            binding.headerSubtitle.text = highlightText(subtitle, query)
            binding.headerSubtitle.isVisible = subtitle.isNotEmpty()
        }
    }

    inner class MessageViewHolder(private val binding: SearchItemMessageBinding) :
        RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.setOnClickListener {
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    val item = getItem(position)
                    if (item is SearchItem.Message) {
                        onMessageClickListener?.invoke(item.conversationId, item.messageId)
                    }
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
            binding.messageBody.text = highlightText(text, query, start, end)
            binding.messageDate.text = dateFormatter.getMessageTimestamp(message.timestamp)
        }
    }

    private fun excerptAroundMatch(body: String): String {
        val index = findMatches(body, query).firstOrNull()?.first ?: return body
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

    private fun highlightText(
        text: String,
        query: String,
        start: Int = 0,
        end: Int = text.length,
    ): SpannableString {
        val spannable = SpannableString(text)
        findMatches(text.substring(start, end), query).forEach { range ->
            spannable.setSpan(
                BackgroundColorSpan(highlightColor),
                start + range.first,
                start + range.last + 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return spannable
    }

    private fun findMatches(text: String, query: String): List<IntRange> {
        if (query.isEmpty() || text.isEmpty()) return emptyList()

        val exact = indexesOf(text, query)
        if (exact.isNotEmpty()) return exact

        val foldedText = text.foldLatinAccents()
        val foldedQuery = query.foldLatinAccents()
        if (foldedText.length != text.length || foldedQuery.isEmpty()) return emptyList()
        return indexesOf(foldedText, foldedQuery)
    }

    private fun indexesOf(text: String, needle: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var index = text.indexOf(needle, ignoreCase = true)
        while (index >= 0) {
            ranges.add(index until index + needle.length)
            index = text.indexOf(needle, index + needle.length, ignoreCase = true)
        }
        return ranges
    }
}
