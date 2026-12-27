/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.SystemClock
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ClickableSpan
import android.text.style.StyleSpan
import android.text.style.URLSpan
import android.text.util.Linkify
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.core.view.marginEnd
import androidx.core.view.marginStart
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import com.jakewharton.rxbinding2.view.clicks
import com.moez.QKSMS.common.QkMediaPlayer
import io.reactivex.disposables.Disposable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import io.realm.RealmResults
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.base.QkRealmAdapter
import org.prauga.messages.common.base.QkViewHolder
import org.prauga.messages.common.base.Selection
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.DateFormatter
import org.prauga.messages.common.util.Motion
import org.prauga.messages.common.util.TextViewStyler
import org.prauga.messages.common.util.cancelSprings
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.setBackgroundTint
import org.prauga.messages.common.util.extensions.setPadding
import org.prauga.messages.common.util.extensions.setVisible
import org.prauga.messages.common.util.extensions.withAlpha
import org.prauga.messages.common.util.pressOnHold
import org.prauga.messages.compat.SubscriptionManagerCompat
import org.prauga.messages.databinding.MessageListItemInBinding
import org.prauga.messages.databinding.MessageListItemOutBinding
import org.prauga.messages.extensions.isSmil
import org.prauga.messages.extensions.isText
import org.prauga.messages.extensions.joinTo
import org.prauga.messages.extensions.millisecondsToMinutes
import org.prauga.messages.extensions.truncateWithEllipses
import org.prauga.messages.feature.compose.BubbleUtils.canGroup
import org.prauga.messages.feature.compose.BubbleUtils.getBubble
import org.prauga.messages.feature.compose.part.PartsAdapter
import org.prauga.messages.feature.extensions.emojiOnlyCount
import org.prauga.messages.model.Conversation
import org.prauga.messages.model.Message
import org.prauga.messages.model.Recipient
import org.prauga.messages.util.PhoneNumberUtils
import org.prauga.messages.util.Preferences

class MessagesAdapter
@Inject
constructor(
    subscriptionManager: SubscriptionManagerCompat,
    private val context: Context,
    private val colors: Colors,
    private val dateFormatter: DateFormatter,
    private val partsAdapterProvider: Provider<PartsAdapter>,
    private val phoneNumberUtils: PhoneNumberUtils,
    private val prefs: Preferences,
    private val textViewStyler: TextViewStyler,
    private val navigator: Navigator,
) : QkRealmAdapter<Message, QkViewHolder>() {

    // Helper interface to access common views from both binding types
    private interface MessageBinding {
        val timestamp: org.prauga.messages.common.widget.QkTextView
        val sim: ImageView
        val simIndex: org.prauga.messages.common.widget.QkTextView
        val body: org.prauga.messages.common.widget.TightTextView
        val parts: org.prauga.messages.common.widget.QkContextMenuRecyclerViewLongMmsPart
        val status: org.prauga.messages.common.widget.QkTextView
        val reactions: android.widget.LinearLayout
        val reactionText: android.widget.TextView
    }

    // Wrapper for MessageListItemInBinding
    private class InBindingWrapper(private val binding: MessageListItemInBinding) : MessageBinding {
        override val timestamp = binding.timestamp
        override val sim = binding.sim
        override val simIndex = binding.simIndex
        override val body = binding.body
        override val parts = binding.parts
        override val status = binding.status
        override val reactions = binding.reactions
        override val reactionText = binding.reactionText
        val avatar = binding.avatar
        val bubbleSender = binding.bubbleSender
        val bubbleAvatarSpace = binding.bubbleAvatarSpace
    }

    // Wrapper for MessageListItemOutBinding
    private class OutBindingWrapper(val binding: MessageListItemOutBinding) :
        MessageBinding {
        override val timestamp = binding.timestamp
        override val sim = binding.sim
        override val simIndex = binding.simIndex
        override val body = binding.body
        override val parts = binding.parts
        override val status = binding.status
        override val reactions = binding.reactions
        override val reactionText = binding.reactionText
        val cancelFrame = binding.cancelFrame
        val cancel = binding.cancel
        val sendNowIcon = binding.sendNowIcon
        val resendIcon = binding.resendIcon
    }

    class AudioState(
        var partId: Long = -1,
        var state: QkMediaPlayer.PlayingState = QkMediaPlayer.PlayingState.Stopped,
        var seekBarUpdater: Disposable? = null,
        var viewHolder: QkViewHolder? = null,
    )

    companion object {
        private const val VIEW_TYPE_MESSAGE_IN = 0
        private const val VIEW_TYPE_MESSAGE_OUT = 1

        private const val MAX_MESSAGE_DISPLAY_LENGTH = 5000

        private const val JUMBO_EMOJI_MAX = 3
        private const val JUMBO_EMOJI_MAX_LENGTH = 64

        private const val DOWNLOAD_FEEDBACK_MILLIS = 60_000L

        private val NEIGHBOUR_CHANGED = Any()
    }

    // click events passed back to compose view model
    val partClicks: Subject<Long> = PublishSubject.create()
    val messageLinkClicks: Subject<Uri> = PublishSubject.create()
    val cancelSendingClicks: Subject<Long> = PublishSubject.create()
    val sendNowClicks: Subject<Long> = PublishSubject.create()
    val resendClicks: Subject<Long> = PublishSubject.create()
    val downloadClicks: Subject<Long> = PublishSubject.create()
    val partContextMenuRegistrar: Subject<View> = PublishSubject.create()
    val messageLongPresses: Subject<MessageLongPress> = PublishSubject.create()

    var data: Pair<Conversation, RealmResults<Message>>? = null
        set(value) {
            if (field === value) return

            field = value
            contactCache.clear()

            updateData(value?.second)
        }

    /** Safely return the conversation, if available */
    private val conversation: Conversation?
        get() = data?.first?.takeIf { it.isValid }

    private val contactCache = ContactCache()
    private val expanded = HashMap<Long, Boolean>()
    private val expandedSelections = mutableListOf<Selection>()
    private val downloading = HashMap<Long, Long>()

    private var revealing = -1L
        private set

    override val selectAllByRange = true
    private val subs = subscriptionManager.activeSubscriptionInfoList

    var theme: Colors.Theme = colors.theme()
        set(value) {
            if (field == value) return

            field = value
            notifyDataSetChanged()
        }

    private val audioState = AudioState()

    fun release() {
        audioState.seekBarUpdater?.dispose()
        audioState.seekBarUpdater = null
        audioState.viewHolder = null
    }

    init {
        registerAdapterDataObserver(
            object : RecyclerView.AdapterDataObserver() {
                override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                    if (positionStart > 0) notifyItemChanged(positionStart - 1, NEIGHBOUR_CHANGED)
                    val after = positionStart + itemCount
                    if (after < getItemCount()) notifyItemChanged(after, NEIGHBOUR_CHANGED)
                }

                override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                    if (positionStart > 0) notifyItemChanged(positionStart - 1, NEIGHBOUR_CHANGED)
                    if (positionStart < getItemCount()) {
                        notifyItemChanged(positionStart, NEIGHBOUR_CHANGED)
                    }
                }
            }
        )
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): QkViewHolder {
        // Use the parent's context to inflate the layout, otherwise link clicks will crash the app
        val inflater = LayoutInflater.from(parent.context)

        return if (viewType == VIEW_TYPE_MESSAGE_OUT) {
            val binding = MessageListItemOutBinding.inflate(inflater, parent, false)
            binding.body.hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE

            // register recycler view with compose activity for context menus
            partContextMenuRegistrar.onNext(binding.parts)

            QkViewHolder(binding.root).apply {
                val onClick =
                    View.OnClickListener { _ ->
                        getItem(adapterPosition)?.let {
                            when (toggleSelection(it.id, false)) {
                                true -> containerView.isActivated = isSelected(it.id)
                                false ->
                                    if (it.isFailedMessage()) {
                                        binding.resendIcon.visibility = View.GONE
                                        resendClicks.onNext(it.id)
                                    } else {
                                        expanded[it.id] = binding.status.visibility != View.VISIBLE
                                        revealing = it.id
                                        notifyItemChanged(adapterPosition)
                                    }
                            }
                        }
                    }
                val onLongClick =
                    View.OnLongClickListener { _ ->
                        onMessageLongPress(binding.body, binding.parts)
                    }
                containerView.setOnClickListener(onClick)
                containerView.setOnLongClickListener(onLongClick)
                forwardBodyTouches(binding.body, onClick, onLongClick)
                val bubble = { if (binding.body.isVisible) binding.body else binding.parts }
                containerView.pressOnHold(target = bubble)
                binding.body.pressOnHold(target = bubble)
            }
        } else {
            val binding = MessageListItemInBinding.inflate(inflater, parent, false)
            binding.body.hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE

            // register recycler view with compose activity for context menus
            partContextMenuRegistrar.onNext(binding.parts)

            QkViewHolder(binding.root).apply {
                val onClick =
                    View.OnClickListener { _ ->
                        getItem(adapterPosition)?.let {
                            when (toggleSelection(it.id, false)) {
                                true -> containerView.isActivated = isSelected(it.id)
                                false ->
                                    if (it.isPendingMmsDownload() && !it.isExpiredMmsDownload()) {
                                        if (!isDownloading(it)) {
                                            val id = it.id
                                            downloading[id] = SystemClock.elapsedRealtime()
                                            downloadClicks.onNext(id)
                                            notifyItemChanged(adapterPosition)
                                            containerView.postDelayed(
                                                {
                                                    if (containerView.isAttachedToWindow) {
                                                        notifyMessageChanged(id)
                                                    }
                                                },
                                                DOWNLOAD_FEEDBACK_MILLIS,
                                            )
                                        }
                                    } else {
                                        expanded[it.id] = binding.status.visibility != View.VISIBLE
                                        revealing = it.id
                                        notifyItemChanged(adapterPosition)
                                    }
                            }
                        }
                    }
                val onLongClick =
                    View.OnLongClickListener { _ ->
                        onMessageLongPress(binding.body, binding.parts)
                    }
                containerView.setOnClickListener(onClick)
                containerView.setOnLongClickListener(onLongClick)
                forwardBodyTouches(binding.body, onClick, onLongClick)
                val bubble = { if (binding.body.isVisible) binding.body else binding.parts }
                containerView.pressOnHold(target = bubble)
                binding.body.pressOnHold(target = bubble)
            }
        }
    }

    private fun forwardBodyTouches(
        body: TextView,
        onClick: View.OnClickListener,
        onLongClick: View.OnLongClickListener,
    ) {
        body.setOnClickListener { view ->
            if (body.hasSelection()) BubbleLinkMovementMethod.clearLink(body)
            else onClick.onClick(view)
        }
        body.setOnLongClickListener(onLongClick)
    }

    private fun QkViewHolder.onMessageLongPress(body: TextView, parts: View): Boolean {
        BubbleLinkMovementMethod.clearLink(body)
        getItem(adapterPosition)?.let {
            if (toggleSelection(it.id, false)) {
                containerView.isActivated = isSelected(it.id)
                return true
            }
            if (!messageLongPresses.hasObservers()) return true
            messageLongPresses.onNext(
                MessageLongPress(
                    it.id,
                    it.getText(false),
                    if (body.isVisible) body else parts,
                    canReact = !it.isMe() && !it.isEmojiReaction && it.hasNonWhitespaceText(),
                )
            )
        }
        return true
    }

    private fun notifyMessageChanged(id: Long) {
        val messages = data?.second?.takeIf { it.isValid } ?: return
        val position = messages.indexOfFirst { it.id == id }
        if (position >= 0) notifyItemChanged(position)
    }

    private fun isDownloading(message: Message): Boolean {
        val started = downloading[message.id] ?: return false
        return message.isPendingMmsDownload() &&
            !message.isExpiredMmsDownload() &&
            SystemClock.elapsedRealtime() - started < DOWNLOAD_FEEDBACK_MILLIS
    }

    override fun onViewRecycled(holder: QkViewHolder) {
        super.onViewRecycled(holder)
        holder.containerView.cancelSprings()
        holder.containerView.alpha = 1f
        holder.containerView.scaleX = 1f
        holder.containerView.scaleY = 1f
        holder.containerView.translationX = 0f
        (holder.containerView.findViewById<View>(R.id.cancel)?.tag as? ObjectAnimator)?.cancel()
    }

    override fun onBindViewHolder(holder: QkViewHolder, position: Int) {
        holder.containerView.cancelSprings()
        holder.containerView.alpha = 1f
        holder.containerView.scaleX = 1f
        holder.containerView.scaleY = 1f
        holder.containerView.translationX = 0f

        val message = getItem(position) ?: return
        val previous = if (position == 0) null else getItem(position - 1)
        val next = if (position == itemCount - 1) null else getItem(position + 1)

        if (!isDownloading(message)) downloading -= message.id

        // Create binding wrapper based on view type
        val binding: MessageBinding =
            if (message.isMe()) {
                val wrapper =
                    (holder.containerView.tag as? OutBindingWrapper)
                        ?: OutBindingWrapper(MessageListItemOutBinding.bind(holder.containerView))
                            .also { holder.containerView.tag = it }
                val outBinding = wrapper.binding

                // Bind outgoing-specific views
                val isCancellable = message.isSending() && message.date > System.currentTimeMillis()
                wrapper.cancelFrame.visibility = if (isCancellable) View.VISIBLE else View.GONE
                wrapper.cancelFrame.setOnClickListener { cancelSendingClicks.onNext(message.id) }
                (wrapper.cancel.tag as? ObjectAnimator)?.cancel()
                wrapper.cancel.tag = null
                wrapper.cancel.progress = 2

                if (isCancellable) {
                    val delay =
                        when (prefs.sendDelay.get()) {
                            Preferences.SEND_DELAY_SHORT -> 3000
                            Preferences.SEND_DELAY_MEDIUM -> 5000
                            Preferences.SEND_DELAY_LONG -> 10000
                            else -> 0
                        }
                    val progress =
                        (1 - (message.date - System.currentTimeMillis()) / delay.toFloat()) * 100

                    wrapper.cancel.tag =
                        ObjectAnimator.ofInt(wrapper.cancel, "progress", progress.toInt(), 100)
                            .setDuration((message.date - System.currentTimeMillis()).coerceAtLeast(0L))
                            .apply { start() }
                }

                // bind the send now icon view
                if (message.isSending() && message.date > System.currentTimeMillis()) {
                    wrapper.sendNowIcon.visibility = View.VISIBLE
                    wrapper.sendNowIcon.setOnClickListener { sendNowClicks.onNext(message.id) }
                } else {
                    wrapper.sendNowIcon.visibility = View.GONE
                    wrapper.sendNowIcon.setOnClickListener(null)
                }

                // bind the resend icon view
                if (message.isFailedMessage()) {
                    wrapper.resendIcon.visibility = View.VISIBLE
                    wrapper.resendIcon.setOnClickListener {
                        resendClicks.onNext(message.id)
                        wrapper.resendIcon.visibility = View.GONE
                    }
                } else {
                    wrapper.resendIcon.visibility = View.GONE
                    wrapper.resendIcon.setOnClickListener(null)
                }

                val resources = holder.containerView.resources
                outBinding.body.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    marginStart =
                        if (isCancellable) {
                            wrapper.cancelFrame.layoutParams.width + wrapper.cancelFrame.marginEnd
                        } else {
                            0
                        }
                }

                val endControl =
                    listOf(wrapper.sendNowIcon, wrapper.resendIcon).firstOrNull { it.isVisible }
                outBinding.status.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    marginEnd =
                        resources.getDimensionPixelSize(R.dimen.bubble_padding_horizontal) +
                            (endControl?.let { it.layoutParams.width + it.marginStart } ?: 0)
                }

                wrapper
            } else {
                (holder.containerView.tag as? InBindingWrapper)
                    ?: InBindingWrapper(MessageListItemInBinding.bind(holder.containerView)).also {
                        holder.containerView.tag = it
                    }
            }

        // Update the selected state
        holder.containerView.isActivated = isSelected(message.id) || highlight == message.id

        val subject = message.getCleansedSubject()

        var isMsgTextTruncated = false

        // get message text to display, which may need to be truncated
        val displayText =
            if (message.isExpiredMmsDownload()) context.getString(R.string.message_mms_expired)
            else if (message.isPendingMmsDownload())
                context.getString(R.string.message_mms_not_downloaded)
            else
                subject.joinTo(message.getText(false), "\n").let {
                    isMsgTextTruncated = (it.length > MAX_MESSAGE_DISPLAY_LENGTH)

                    // make subject sub-string bold, if subject is not blank
                    if (subject.isNotBlank())
                        SpannableString(it.truncateWithEllipses(MAX_MESSAGE_DISPLAY_LENGTH)).apply {
                            setSpan(
                                StyleSpan(Typeface.BOLD),
                                0,
                                subject.length,
                                Spannable.SPAN_INCLUSIVE_EXCLUSIVE,
                            )
                        }
                    else it.truncateWithEllipses(MAX_MESSAGE_DISPLAY_LENGTH)
                }

        // Bind the message status
        bindStatus(holder, binding, isMsgTextTruncated, message, next)

        // Bind the timestamp
        val subscription = subs.find { it.subscriptionId == message.subId }
        val simChanged = subs.size > 1 && subscription != null && message.subId != previous?.subId

        binding.timestamp.apply {
            text = dateFormatter.getThreadTimestamp(message.date)
            setVisible(
                ((message.date - (previous?.date ?: 0)).millisecondsToMinutes() >=
                    BubbleUtils.TIMESTAMP_THRESHOLD) || simChanged
            )
        }

        binding.simIndex.text = subscription?.simSlotIndex?.plus(1)?.toString()
        binding.sim.setVisible(simChanged)
        binding.simIndex.setVisible(simChanged)

        // Bind the grouping
        holder.containerView.setPadding(
            bottom = if (canGroup(message, next)) 0 else 4.dpToPx(context)
        )

        if (!message.isMe()) {
            val incoming = binding as InBindingWrapper
            val isGroupChat = (conversation?.recipients?.size ?: 0) > 1
            val sender = if (isGroupChat) contactCache[message.address] else null

            incoming.avatar.apply {
                if (isGroupChat) {
                    setRecipient(sender)
                    setVisible(!canGroup(message, next), View.INVISIBLE)
                } else {
                    visibility = View.GONE
                }
            }
            incoming.bubbleAvatarSpace.setVisible(isGroupChat)
            incoming.bubbleSender.apply {
                val name = if (isGroupChat) senderName(message) else null
                text = name
                setVisible(name != null && !canGroup(message, previous))
            }
        }

        val viewContext = holder.containerView.context
        val bubbleTextColor = BubbleUtils.bubbleTextColor(viewContext, message.isMe())
        binding.body.apply {
            setTextColor(bubbleTextColor)
            setBackgroundTint(BubbleUtils.bubbleColor(viewContext, message.isMe()))
            highlightColor = bubbleTextColor.withAlpha(0x55)
        }

        // Bind the body text
        val emojiOnly = isJumboEmoji(displayText)
        val emojiUnderReaction = emojiOnly && message.emojiReactions.isNotEmpty()
        binding.body.includeFontPadding = !emojiOnly || emojiUnderReaction
        textViewStyler.setTextSize(
            binding.body,
            when (emojiOnly) {
                true -> TextViewStyler.SIZE_EMOJI
                false -> TextViewStyler.SIZE_PRIMARY
            },
        )

        val quoteParsed = if (subject.isBlank()) ReplyQuote.parse(displayText) else null
        val quoteEnd = quoteParsed?.quote?.length ?: 0
        val spanString =
            SpannableStringBuilder(
                if (subject.isBlank()) ReplyQuote.style(viewContext, displayText, bubbleTextColor)
                else displayText
            )

        val linkMask = Linkify.EMAIL_ADDRESSES or Linkify.PHONE_NUMBERS or Linkify.WEB_URLS
        val linkHandling = prefs.messageLinkHandling.get()
        when (linkHandling) {
            Preferences.MESSAGE_LINK_HANDLING_BLOCK -> {
                binding.body.autoLinkMask = 0
                binding.body.movementMethod = null
            }
            Preferences.MESSAGE_LINK_HANDLING_ASK -> {
                binding.body.autoLinkMask = 0
                binding.body.linksClickable = false
                Linkify.addLinks(spanString, linkMask)
                spanString.apply {
                    for (span in getSpans(0, length, URLSpan::class.java)) {
                        val start = getSpanStart(span)
                        val end = getSpanEnd(span)
                        val flags = getSpanFlags(span)
                        removeSpan(span)
                        if (quoteEnd > 0 && start < quoteEnd) continue
                        setSpan(
                            object : ClickableSpan() {
                                override fun onClick(widget: View) {
                                    messageLinkClicks.onNext(span.url.toUri())
                                }
                            },
                            start,
                            end,
                            flags,
                        )
                    }
                }
            }
            else -> {
                binding.body.autoLinkMask = 0
                Linkify.addLinks(spanString, linkMask)
                if (quoteEnd > 0) {
                    for (span in spanString.getSpans(0, quoteEnd, URLSpan::class.java)) {
                        spanString.removeSpan(span)
                    }
                }
            }
        }

        binding.body.apply {
            text = spanString
            if (linkHandling != Preferences.MESSAGE_LINK_HANDLING_BLOCK) {
                movementMethod = BubbleLinkMovementMethod
            }
            setVisible(message.isSms() || spanString.isNotBlank())

            setBackgroundResource(
                getBubble(
                    emojiOnly = emojiOnly,
                    canGroupWithPrevious =
                        canGroup(message, previous) ||
                            message.parts.any { !it.isSmil() && !it.isText() },
                    canGroupWithNext =
                        next != null && canGroup(message, next) && !isJumboEmoji(next),
                    isMe = message.isMe(),
                )
            )
            if (emojiUnderReaction) {
                setPadding(top = resources.getDimensionPixelSize(R.dimen.bubble_padding_vertical))
            }

            val links = (text as? Spanned)?.getSpans(0, text.length, ClickableSpan::class.java)
            importantForAccessibility =
                if (links.isNullOrEmpty()) View.IMPORTANT_FOR_ACCESSIBILITY_NO
                else View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }

        val hasMediaParts = message.isMms() && message.parts.any { !it.isSmil() && !it.isText() }
        binding.parts.isVisible = hasMediaParts
        if (hasMediaParts) {
            val partsAdapter =
                (binding.parts.adapter as? PartsAdapter)
                    ?: partsAdapterProvider.get().also { adapter ->
                        adapter.clicks.subscribe(partClicks)
                        binding.parts.adapter = adapter
                    }
            partsAdapter.theme = this@MessagesAdapter.theme
            partsAdapter.setData(message, previous, next, holder, audioState)
            partsAdapter.contextMenuValue = message.id
        } else {
            (binding.parts.adapter as? PartsAdapter)?.data = emptyList()
        }

        showEmojiReactions(binding, message)

        bindDescription(holder, binding, message, displayText)
    }

    private fun bindDescription(
        holder: QkViewHolder,
        binding: MessageBinding,
        message: Message,
        displayText: CharSequence,
    ) {
        val viewContext = holder.containerView.context
        val text = displayText.takeIf { it.isNotBlank() } ?: message.getSummary()
        val line =
            if (message.isMe()) {
                viewContext.getString(R.string.main_sender_you, text)
            } else {
                val name = senderName(message) ?: conversation?.getTitle().orEmpty()
                viewContext.getString(R.string.bubble_sender_message, name, text)
            }
        val reactionSummary =
            message.emojiReactions
                .takeIf { it.isNotEmpty() }
                ?.groupingBy { it.emoji }
                ?.eachCount()
                ?.entries
                ?.joinToString(" ") { (emoji, count) -> if (count > 1) "$emoji $count" else emoji }

        holder.containerView.contentDescription =
            listOfNotNull(
                    line,
                    reactionSummary,
                    dateFormatter.getMessageTimestamp(message.date),
                    binding.status.text?.takeIf { binding.status.isVisible },
                )
                .joinToString(", ")
    }

    private fun senderName(message: Message): String? =
        contactCache[message.address]?.getDisplayName()
            ?: message.address.takeIf { it.isNotBlank() }

    private fun isJumboEmoji(text: CharSequence): Boolean =
        text.length <= JUMBO_EMOJI_MAX_LENGTH && text.emojiOnlyCount() in 1..JUMBO_EMOJI_MAX

    private fun isJumboEmoji(message: Message): Boolean =
        !message.isPendingMmsDownload() &&
            isJumboEmoji(message.getCleansedSubject().joinTo(message.getText(false), "\n"))

    private fun showEmojiReactions(binding: MessageBinding, message: Message) {
        val reactions = message.emojiReactions
        val hasReactions = reactions.isNotEmpty()

        if (hasReactions) {
            // Get unique emojis sorted by count (most popular first)
            val uniqueEmojis =
                reactions
                    .groupBy { it.emoji }
                    .toList()
                    .sortedByDescending { it.second.size }
                    .map { it.first }
                    .joinToString("")

            binding.reactionText.text = uniqueEmojis
        }

        binding.reactions.setVisible(hasReactions)
        makeRoomForEmojis(binding.reactions, hasReactions)
    }

    private fun makeRoomForEmojis(reactionsContainer: View, hasReactions: Boolean) {
        val paddingTop =
            when (hasReactions) {
                true -> context.resources.getDimensionPixelSize(R.dimen.bubble_reaction_overhang)
                false -> 0
            }

        (reactionsContainer.parent as? ViewGroup)?.let { parent ->
            parent.setPaddingRelative(
                parent.paddingStart,
                paddingTop,
                parent.paddingEnd,
                parent.paddingBottom,
            )
        }
    }

    private fun bindStatus(
        holder: QkViewHolder,
        binding: MessageBinding,
        bodyTextTruncated: Boolean,
        message: Message,
        next: Message?,
    ) {
        binding.status.apply {
            text =
                when {
                    isDownloading(message) -> context.getString(R.string.compose_mms_downloading)
                    message.isSending() -> context.getString(R.string.message_status_sending)
                    message.isDelivered() ->
                        context.getString(
                            R.string.message_status_delivered,
                            dateFormatter.getTimestamp(message.dateSent),
                        )

                    message.isFailedMessage() -> context.getString(R.string.message_status_failed)
                    bodyTextTruncated ->
                        context.getString(R.string.message_body_too_long_to_display)
                    (!message.isMe() && (conversation?.recipients?.size ?: 0) > 1) ->
                        // incoming group message
                        dateFormatter.getTimestamp(message.date).let { time ->
                            senderName(message)?.let { name -> "$name • $time" } ?: time
                        }

                    else -> dateFormatter.getTimestamp(message.date)
                }

            val themedContext = holder.containerView.context
            val statusColor = themedContext.resolveThemeColor(android.R.attr.textColorSecondary)
            setTextColor(
                when (message.isFailedMessage()) {
                    true -> themedContext.resolveThemeColor(R.attr.colorError, statusColor)
                    false -> statusColor
                }
            )

            val age = TimeUnit.MILLISECONDS.toMinutes(System.currentTimeMillis() - message.date)

            setVisible(
                when {
                    isDownloading(message) -> true
                    expanded[message.id] == true -> true
                    expanded[message.id] == null && expandedSelections.any { message.id in it } ->
                        true
                    message.isSending() -> true
                    message.isFailedMessage() -> true
                    bodyTextTruncated -> true
                    expanded[message.id] == false -> false
                    (message.isDelivered() &&
                        (next?.isDelivered() != true) &&
                        (age <= BubbleUtils.TIMESTAMP_THRESHOLD)) -> true

                    else -> false
                }
            )

            animate().cancel()
            alpha = 1f
            translationY = 0f
            if (message.id == revealing) {
                revealing = -1L
                if (isVisible && Motion.enabled(context)) {
                    alpha = 0f
                    translationY = -resources.displayMetrics.density * 4f
                    animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(Motion.CHANGE)
                        .setInterpolator(Motion.emphasizedDecelerate)
                        .start()
                }
            }
        }
    }

    override fun getItemId(position: Int): Long {
        return getItem(position)?.id ?: -1
    }

    fun isOutgoing(holder: RecyclerView.ViewHolder) = holder.itemViewType == VIEW_TYPE_MESSAGE_OUT

    fun canReplyAt(position: Int): Boolean =
        position != RecyclerView.NO_POSITION && getItem(position)?.let(ReplyQuote::canQuote) == true

    override fun getItemViewType(position: Int): Int {
        val message = getItem(position) ?: return -1
        return when (message.isMe()) {
            true -> VIEW_TYPE_MESSAGE_OUT
            false -> VIEW_TYPE_MESSAGE_IN
        }
    }

    fun expandMessages(selection: Selection) {
        expandedSelections += selection
        notifyDataSetChanged()
    }

    /**
     * Cache the contacts in a map by the address, because the messages we're binding don't have a
     * reference to the contact.
     */
    private inner class ContactCache : HashMap<String, Recipient?>() {
        override fun get(key: String): Recipient? {
            if (super.get(key)?.isValid != true)
                set(
                    key,
                    conversation?.recipients?.firstOrNull {
                        phoneNumberUtils.compare(it.address, key)
                    },
                )

            return super.get(key)?.takeIf { it.isValid }
        }
    }
}
