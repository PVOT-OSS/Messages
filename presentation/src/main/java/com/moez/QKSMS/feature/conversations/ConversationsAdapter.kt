/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversations

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import androidx.core.text.buildSpannedString
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.recyclerview.widget.RecyclerView
import com.moez.QKSMS.common.widget.FastScrollerView
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.rxkotlin.Observables
import io.reactivex.rxkotlin.plusAssign
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.common.base.QkRealmAdapter
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.DateFormatter
import org.prauga.messages.common.util.cancelSpring
import org.prauga.messages.common.util.extensions.getColorCompat
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.setBackgroundTint
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.common.util.pressOnHold
import org.prauga.messages.databinding.ConversationListItemBinding
import org.prauga.messages.extensions.isAudio
import org.prauga.messages.extensions.isImage
import org.prauga.messages.extensions.isSmil
import org.prauga.messages.extensions.isText
import org.prauga.messages.extensions.isVCard
import org.prauga.messages.extensions.isVideo
import org.prauga.messages.feature.main.RowAction
import org.prauga.messages.model.Conversation
import org.prauga.messages.model.Message
import org.prauga.messages.model.MmsPart
import org.prauga.messages.repository.ScheduledMessageRepository
import org.prauga.messages.util.Preferences

private const val ROW_PRESSED_SCALE = 0.97f

class ConversationsAdapter
@Inject
constructor(
    private val colors: Colors,
    private val context: Context,
    private val dateFormatter: DateFormatter,
    private val prefs: Preferences,
    private val scheduledMessageRepo: ScheduledMessageRepository,
    private val navigator: Navigator,
) :
    QkRealmAdapter<Conversation, QkBindingViewHolder<ConversationListItemBinding>>(),
    FastScrollerView.SectionTitleProvider {
    private val disposables = CompositeDisposable()
    private val selectionWatch = CompositeDisposable()
    private var scheduledConversations = emptySet<Long>()
    private var selectedIds = emptyList<Long>()
    private var swipeStart = prefs.swipeRight.get()
    private var swipeEnd = prefs.swipeLeft.get()

    var onAction: ((View, Long, RowAction) -> Unit)? = null

    var selecting = false
        set(value) {
            if (field == value) return
            val wasShowing = showChecks
            field = value
            if (showChecks != wasShowing) notifyItemRangeChanged(0, itemCount)
        }

    var archived = false
        set(value) {
            if (field == value) return
            field = value
            notifyItemRangeChanged(0, itemCount)
        }

    var editingPins = false
        set(value) {
            if (field == value) return
            field = value
            notifyItemRangeChanged(0, itemCount)
        }

    var pinsFull = false
        set(value) {
            if (field == value) return
            field = value
            if (editingPins) notifyItemRangeChanged(0, itemCount, ROW_ACTIONS)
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

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): QkBindingViewHolder<ConversationListItemBinding> {
        val layoutInflater = LayoutInflater.from(parent.context)
        val binding = ConversationListItemBinding.inflate(layoutInflater, parent, false)
        val holder = QkBindingViewHolder(binding)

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

        binding.root.setOnClickListener {
            if (editingPins) return@setOnClickListener
            val conversation =
                getItem(holder.bindingAdapterPosition)?.takeIf { it.isValid }
                    ?: return@setOnClickListener
            when (toggleSelection(conversation.id, selecting)) {
                true -> binding.root.isActivated = isSelected(conversation.id)
                false -> navigator.showConversation(conversation.id)
            }
        }
        binding.root.setOnLongClickListener {
            if (editingPins) return@setOnLongClickListener true
            val conversation =
                getItem(holder.bindingAdapterPosition)?.takeIf { it.isValid }
                    ?: return@setOnLongClickListener true
            toggleSelection(conversation.id)
            binding.root.isActivated = isSelected(conversation.id)
            true
        }

        binding.root.pressOnHold(ROW_PRESSED_SCALE) {
            binding.inboxRowContent.takeIf { !editingPins }
        }

        binding.inboxPinButton.setTag(R.id.inbox_row_action, RowAction.PIN)
        listOf(
                binding.inboxSwipeStartButton,
                binding.inboxSwipeAlerts,
                binding.inboxSwipeAction,
                binding.inboxPinButton,
            )
            .forEach { button ->
                button.setOnClickListener {
                    val conversation =
                        getItem(holder.bindingAdapterPosition)?.takeIf { it.isValid }
                            ?: return@setOnClickListener
                    val action =
                        button.getTag(R.id.inbox_row_action) as? RowAction
                            ?: return@setOnClickListener
                    onAction?.invoke(button, conversation.id, action)
                }
            }

        return holder
    }

    override fun onBindViewHolder(
        holder: QkBindingViewHolder<ConversationListItemBinding>,
        position: Int,
    ) {
        val conversation = getItem(position)?.takeIf { it.isValid } ?: return
        val binding = holder.binding
        val lastMessage = conversation.lastMessage

        binding.inboxRowContent.animate().cancel()
        binding.inboxRowContent.cancelSpring(DynamicAnimation.TRANSLATION_X)
        binding.showSwipe(0f)
        holder.containerView.isActivated = isSelected(conversation.id)

        binding.selectCheck.isVisible = showChecks
        binding.openChat.isVisible = !showChecks && !editingPins
        binding.date.isVisible = !editingPins
        binding.root.isClickable = !editingPins
        binding.root.isLongClickable = !editingPins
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
        bindActions(binding, conversation)

        ViewCompat.setStateDescription(
            holder.containerView,
            context.getString(R.string.main_filter_unread).takeIf { conversation.unread },
        )
    }

    override fun onBindViewHolder(
        holder: QkBindingViewHolder<ConversationListItemBinding>,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        val conversation = getItem(position)
        val actionsOnly = payloads.isNotEmpty() && payloads.all { it == ROW_ACTIONS }
        if (conversation == null || !conversation.isValid || !actionsOnly) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        bindActions(holder.binding, conversation)
    }

    override fun getItemId(position: Int): Long {
        return getItem(position)?.takeIf { it.isValid }?.id ?: -1
    }

    override fun getItemViewType(position: Int): Int {
        return if (getItem(position)?.takeIf { it.isValid }?.unread == false) 0 else 1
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

        disposables +=
            Observables.combineLatest(
                    prefs.swipeRight.asObservable(),
                    prefs.swipeLeft.asObservable(),
                ) { right, left ->
                    right to left
                }
                .subscribe { (right, left) ->
                    if (right == swipeStart && left == swipeEnd) return@subscribe
                    swipeStart = right
                    swipeEnd = left
                    notifyItemRangeChanged(0, itemCount, ROW_ACTIONS)
                }

        disposables +=
            prefs.keyChanges
                .filter { key -> key == ALERTS_KEY || threadOf(key) != null }
                .subscribe { key -> refreshAlerts(threadOf(key)) }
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

    private fun action(setting: Int, conversation: Conversation): RowAction? =
        when (setting) {
            Preferences.SWIPE_ACTION_ARCHIVE ->
                if (archived) RowAction.UNARCHIVE else RowAction.ARCHIVE
            Preferences.SWIPE_ACTION_DELETE -> RowAction.DELETE
            Preferences.SWIPE_ACTION_BLOCK -> RowAction.BLOCK
            Preferences.SWIPE_ACTION_CALL -> RowAction.CALL.takeIf { dialable(conversation) }
            Preferences.SWIPE_ACTION_READ,
            Preferences.SWIPE_ACTION_UNREAD ->
                if (conversation.unread) RowAction.READ else RowAction.UNREAD
            Preferences.SWIPE_ACTION_SPEAK -> RowAction.SPEAK
            else -> null
        }

    private fun bindActions(binding: ConversationListItemBinding, conversation: Conversation) {
        val muted = !prefs.notifications(conversation.id).get()
        binding.inboxMuted.isVisible = muted
        binding.inboxPinButton.isVisible = editingPins && !pinsFull

        val swipes = !showChecks && !editingPins
        val start = action(swipeStart, conversation).takeIf { swipes }
        val alerts = (if (muted) RowAction.UNMUTE else RowAction.MUTE).takeIf { swipes }
        val end = action(swipeEnd, conversation).takeIf { swipes }
        bindButton(binding.inboxSwipeStartButton, start)
        bindButton(binding.inboxSwipeAlerts, alerts)
        bindButton(binding.inboxSwipeAction, end)
        describeActions(
            binding.root,
            conversation.id,
            when {
                !editingPins -> listOfNotNull(start, alerts, end)
                pinsFull -> emptyList()
                else -> listOf(RowAction.PIN)
            },
        )
    }

    private fun dialable(conversation: Conversation): Boolean {
        val address = conversation.recipients.singleOrNull()?.address?.trim() ?: return false
        return address.isNotEmpty() && address.none { char -> char.isLetter() } && '@' !in address
    }

    private fun bindButton(button: ImageView, action: RowAction?) {
        button.setTag(R.id.inbox_row_action, action)
        button.isVisible = action != null
        if (action == null) return

        val viewContext = button.context
        val theme = colors.theme()
        button.setImageResource(action.swipeIcon)
        button.contentDescription = context.getString(action.label)
        if (action.destructive) {
            button.setBackgroundTint(viewContext.getColorCompat(R.color.inbox_destructive_fill))
            button.setTint(Color.WHITE)
        } else {
            button.setBackgroundTint(theme.theme)
            button.setTint(theme.textPrimary)
        }
    }

    private fun describeActions(row: View, threadId: Long, actions: List<RowAction>) {
        (row.getTag(R.id.inbox_row_actions) as? IntArray)?.forEach { id ->
            ViewCompat.removeAccessibilityAction(row, id)
        }
        val ids =
            actions.map { action ->
                ViewCompat.addAccessibilityAction(row, context.getString(action.label)) { view, _ ->
                    onAction?.invoke(view, threadId, action)
                    true
                }
            }
        row.setTag(R.id.inbox_row_actions, ids.toIntArray())
    }

    private fun refreshAlerts(threadId: Long?) {
        val conversations = data?.takeIf { it.isValid } ?: return
        if (threadId == null) {
            notifyItemRangeChanged(0, itemCount, ROW_ACTIONS)
            return
        }
        val index = conversations.indexOfFirst { conversation -> conversation.id == threadId }
        if (index >= 0) notifyItemChanged(index, ROW_ACTIONS)
    }

    private fun threadOf(key: String): Long? =
        key.takeIf { it.startsWith(ALERTS_THREAD_PREFIX) }
            ?.removePrefix(ALERTS_THREAD_PREFIX)
            ?.takeIf { id -> id.isNotEmpty() && id.all { char -> char.isDigit() } }
            ?.toLongOrNull()

    private fun mmsSummary(message: Message): String? {
        val photos = message.parts.count { part -> part.isImage() }
        val videos = message.parts.count { part -> part.isVideo() }
        val labels = message.parts.mapNotNull { part -> partLabel(part, photos, videos) }
        return (listOf(message.getCleansedSubject()) + labels)
            .map { label -> label.replace(WHITESPACE, " ").trim() }
            .filter { label -> label.isNotEmpty() }
            .distinct()
            .joinToString(" · ")
            .takeIf { summary -> summary.isNotEmpty() }
    }

    private fun partLabel(part: MmsPart, photos: Int, videos: Int): String? =
        when {
            part.isSmil() -> null
            part.isText() -> part.text
            part.isImage() ->
                context.resources.getQuantityString(R.plurals.inbox_preview_photos, photos, photos)
            part.isVideo() ->
                context.resources.getQuantityString(R.plurals.inbox_preview_videos, videos, videos)
            part.isAudio() -> context.getString(R.string.inbox_preview_audio)
            part.isVCard() || part.type.equals(VCARD_TYPE, ignoreCase = true) ->
                context.getString(R.string.compose_vcard_label)
            else ->
                part.name?.substringAfterLast('/')?.takeIf { name -> name.isNotBlank() }
                    ?: context.getString(R.string.compose_message_attachment)
        }

    private companion object {
        val WHITESPACE = Regex("\\s+")
        const val ROW_ACTIONS = "row_actions"
        const val ALERTS_KEY = "notifications"
        const val ALERTS_THREAD_PREFIX = "notifications_"
        const val VCARD_TYPE = "text/vcard"
    }
}
