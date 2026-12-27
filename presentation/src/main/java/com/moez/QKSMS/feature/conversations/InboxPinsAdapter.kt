/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversations

import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.disposables.Disposable
import io.realm.RealmChangeListener
import io.realm.RealmResults
import javax.inject.Inject
import kotlin.math.min
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.common.util.pressOnHold
import org.prauga.messages.databinding.InboxPinItemBinding
import org.prauga.messages.databinding.InboxPinsBinding
import org.prauga.messages.feature.main.RowAction
import org.prauga.messages.model.Conversation
import org.prauga.messages.util.Preferences

private const val PIN_PRESSED_SCALE = 0.92f

class InboxPinsAdapter
@Inject
constructor(
    private val colors: Colors,
    private val navigator: Navigator,
    private val prefs: Preferences,
) : RecyclerView.Adapter<QkBindingViewHolder<InboxPinsBinding>>() {

    var onAction: ((View, Long, RowAction) -> Unit)? = null

    var onLongPress: ((View, Conversation) -> Unit)? = null

    var onChanged: (() -> Unit)? = null

    var editing = false
        set(value) {
            if (field == value) return
            field = value
            redraw()
        }

    var selecting = false
        set(value) {
            if (field == value) return
            field = value
            redraw()
        }

    val count: Int
        get() = current.size

    private var data: RealmResults<Conversation>? = null
    private var attached = false
    private var shown = false
    private var alerts: Disposable? = null
    private val listener = RealmChangeListener<RealmResults<Conversation>> { refresh() }

    private val current: List<Conversation>
        get() = data?.takeIf { it.isValid && it.isLoaded }?.filter { it.isValid } ?: emptyList()

    init {
        setHasStableIds(true)
    }

    fun updateData(results: RealmResults<Conversation>?) {
        if (data === results) return
        if (attached) data?.takeIf { it.isValid }?.removeChangeListener(listener)
        data = results
        if (attached) results?.takeIf { it.isValid }?.addChangeListener(listener)
        refresh()
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): QkBindingViewHolder<InboxPinsBinding> {
        val inflater = LayoutInflater.from(parent.context)
        return QkBindingViewHolder(InboxPinsBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: QkBindingViewHolder<InboxPinsBinding>, position: Int) {
        val grid = holder.binding.root
        val pins = current
        val columns = columns(grid)
        val layout = pins.size to columns
        if (grid.tag != layout) {
            build(grid, pins.size, columns)
            grid.tag = layout
        }
        pins.forEachIndexed { index, conversation ->
            val row = grid.getChildAt(index / columns) as? ViewGroup ?: return@forEachIndexed
            val cell = row.getChildAt(index % columns) ?: return@forEachIndexed
            val binding = (cell.tag as? InboxPinItemBinding) ?: InboxPinItemBinding.bind(cell)
            bindCell(binding, conversation)
        }
    }

    override fun getItemCount(): Int = if (shown) 1 else 0

    override fun getItemId(position: Int): Long = HEADER_ID

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attached = true
        data?.takeIf { it.isValid }?.addChangeListener(listener)
        alerts?.dispose()
        alerts =
            prefs.keyChanges
                .filter { key -> key == ALERTS_KEY || isThreadAlerts(key) }
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe { redraw() }
        refresh()
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        attached = false
        data?.takeIf { it.isValid }?.removeChangeListener(listener)
        alerts?.dispose()
        alerts = null
    }

    private fun refresh() {
        val show = current.isNotEmpty()
        when {
            show && !shown -> {
                shown = true
                notifyItemInserted(0)
            }

            !show && shown -> {
                shown = false
                notifyItemRemoved(0)
            }

            show -> notifyItemChanged(0, PINS_CHANGED)
        }
        onChanged?.invoke()
    }

    private fun redraw() {
        if (shown) notifyItemChanged(0, PINS_CHANGED)
    }

    private fun isThreadAlerts(key: String): Boolean =
        key.startsWith(ALERTS_THREAD_PREFIX) &&
            key.length > ALERTS_THREAD_PREFIX.length &&
            key.drop(ALERTS_THREAD_PREFIX.length).all { char -> char.isDigit() }

    private fun columns(grid: View): Int {
        val width = grid.resources.configuration.screenWidthDp - GRID_GUTTERS_DP
        return (width / MIN_CELL_DP).coerceIn(MIN_COLUMNS, MAX_COLUMNS)
    }

    private fun avatarSize(grid: View, columns: Int): Int {
        val resources = grid.resources
        val width = resources.configuration.screenWidthDp - GRID_GUTTERS_DP
        val fit = dp(grid, width / columns - CELL_INSET_DP)
        return min(resources.getDimensionPixelSize(R.dimen.inbox_pin_avatar_size), fit)
    }

    private fun build(grid: LinearLayout, count: Int, columns: Int) {
        grid.removeAllViews()
        val inflater = LayoutInflater.from(grid.context)
        val size = avatarSize(grid, columns)
        (0 until count).chunked(columns).forEach { cells ->
            val row =
                LinearLayout(grid.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    weightSum = columns.toFloat()
                    clipChildren = false
                }
            cells.forEach {
                val cell = InboxPinItemBinding.inflate(inflater, row, false)
                cell.root.tag = cell
                cell.inboxPinName.setTag(R.id.inbox_pin_typeface, cell.inboxPinName.typeface)
                cell.inboxPinAvatar.updateLayoutParams<ViewGroup.LayoutParams> {
                    width = size
                    height = size
                }
                cell.root.pressOnHold(PIN_PRESSED_SCALE) {
                    cell.inboxPinAvatar.takeIf { !editing && !selecting }
                }
                row.addView(
                    cell.root,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
            }
            grid.addView(
                row,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
    }

    private fun bindCell(cell: InboxPinItemBinding, conversation: Conversation) {
        val context = cell.root.context
        val threadId = conversation.id
        val unread = conversation.unread
        val failed = conversation.lastMessage?.isFailedMessage() == true
        val muted = !prefs.notifications(threadId).get()
        val title = conversation.getTitle()
        val active = !editing && !selecting

        cell.inboxPinAvatar.recipients = conversation.recipients
        cell.inboxPinName.collapseEnabled = conversation.recipients.size > 1
        cell.inboxPinName.text = title
        cell.inboxPinName.setTextColor(
            context.resolveThemeColor(
                if (unread) android.R.attr.textColorPrimary else android.R.attr.textColorSecondary
            )
        )
        cell.inboxPinName.setTypeface(
            cell.inboxPinName.getTag(R.id.inbox_pin_typeface) as? Typeface,
            if (unread) Typeface.BOLD else Typeface.NORMAL,
        )
        cell.inboxPinMuted.isVisible = muted
        cell.inboxPinUnread.isVisible = unread && !editing
        cell.inboxPinUnread.setTint(colors.theme().theme)
        cell.inboxPinFailed.isVisible = failed && !editing
        placeBadges(cell, conversation.recipients.size > 1)

        cell.inboxPinRemove.isVisible = editing
        cell.inboxPinRemove.contentDescription =
            context.getString(
                R.string.inbox_state_pair,
                context.getString(R.string.main_menu_unpin),
                title,
            )
        cell.inboxPinRemove.setOnClickListener { button ->
            onAction?.invoke(button, threadId, RowAction.UNPIN)
        }

        cell.root.contentDescription = title
        val states =
            listOfNotNull(
                context.getString(R.string.main_filter_unread).takeIf { unread },
                context.getString(R.string.notification_message_failed_title).takeIf { failed },
                context.getString(R.string.inbox_alerts_hidden).takeIf { muted },
                context.getString(R.string.inbox_row_pinned),
            )
        ViewCompat.setStateDescription(
            cell.root,
            states.reduce { first, second ->
                context.getString(R.string.inbox_state_pair, first, second)
            },
        )

        cell.root.setOnClickListener { navigator.showConversation(threadId) }
        cell.root.setOnLongClickListener { pressed ->
            if (conversation.isValid) onLongPress?.invoke(pressed, conversation)
            true
        }
        cell.root.isClickable = active
        cell.root.isLongClickable = active
        cell.root.alpha = if (selecting) DISABLED_ALPHA else 1f
        describePinActions(cell.root, threadId, unread, muted, active)
    }

    private fun describePinActions(
        view: View,
        threadId: Long,
        unread: Boolean,
        muted: Boolean,
        active: Boolean,
    ) {
        val existing = view.getTag(R.id.inbox_row_action) as? IntArray
        existing?.forEach { id -> ViewCompat.removeAccessibilityAction(view, id) }
        if (!active) {
            view.setTag(R.id.inbox_row_action, null)
            return
        }
        val ctx = view.context
        val actions =
            listOf(
                RowAction.UNPIN,
                if (unread) RowAction.READ else RowAction.UNREAD,
                if (muted) RowAction.UNMUTE else RowAction.MUTE,
                RowAction.DELETE,
            )
        val ids =
            actions
                .map { action ->
                    ViewCompat.addAccessibilityAction(view, ctx.getString(action.label)) { host, _ ->
                        onAction?.invoke(host, threadId, action)
                        true
                    }
                }
                .toIntArray()
        view.setTag(R.id.inbox_row_action, ids)
    }

    private fun placeBadges(cell: InboxPinItemBinding, group: Boolean) {
        val avatar = cell.inboxPinAvatar
        val margin = (avatar.layoutParams as ViewGroup.MarginLayoutParams).marginStart.toFloat()
        val size = avatar.layoutParams.width.toFloat()
        val upper: Circle
        val front: Circle
        if (group) {
            val near = margin + size * PAIR_SHARE / 2
            val far = margin + size * (1 - PAIR_SHARE / 2)
            val radius = size * PAIR_SHARE / 2 - dp(cell.root, PAIR_INSET_DP)
            upper = Circle(far, near, radius)
            front = Circle(near, far, radius)
        } else {
            val centre = margin + size / 2
            upper = Circle(centre, centre, size / 2 - dp(cell.root, SINGLE_INSET_DP))
            front = upper
        }

        place(cell.inboxPinRemove, upper, -upper.radius)
        place(cell.inboxPinUnread, upper, -(upper.radius + dp(cell.root, DOT_OVERLAP_DP)))
        place(cell.inboxPinFailed, front, front.radius)
    }

    private fun place(badge: View, circle: Circle, reach: Float) {
        val params = badge.layoutParams as FrameLayout.LayoutParams
        val start = (circle.x + reach * DIAGONAL - params.width / 2f).toInt().coerceAtLeast(0)
        val top = (circle.y + reach * DIAGONAL - params.height / 2f).toInt().coerceAtLeast(0)
        if (params.marginStart == start && params.topMargin == top) return
        badge.updateLayoutParams<FrameLayout.LayoutParams> {
            marginStart = start
            topMargin = top
        }
    }

    private fun dp(view: View, value: Int): Int =
        TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                view.resources.displayMetrics,
            )
            .toInt()

    private data class Circle(val x: Float, val y: Float, val radius: Float)

    companion object {
        const val MAX_PINS = 9

        private const val HEADER_ID = Long.MIN_VALUE
        private const val PINS_CHANGED = "pins_changed"
        private const val DISABLED_ALPHA = 0.38f
        private const val ALERTS_KEY = "notifications"
        private const val ALERTS_THREAD_PREFIX = "notifications_"
        private const val GRID_GUTTERS_DP = 32
        private const val CELL_INSET_DP = 16
        private const val MIN_CELL_DP = 120
        private const val MIN_COLUMNS = 3
        private const val MAX_COLUMNS = 6
        private const val PAIR_SHARE = 0.64f
        private const val PAIR_INSET_DP = 2
        private const val SINGLE_INSET_DP = 4
        private const val DOT_OVERLAP_DP = 3
        private const val DIAGONAL = 0.7071f
    }
}
