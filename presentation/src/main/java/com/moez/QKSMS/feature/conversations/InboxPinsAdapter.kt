/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversations

import android.graphics.Typeface
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import io.realm.RealmChangeListener
import io.realm.RealmResults
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.base.QkBindingViewHolder
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.databinding.InboxPinItemBinding
import org.prauga.messages.databinding.InboxPinsBinding
import org.prauga.messages.feature.main.RowAction
import org.prauga.messages.model.Conversation

class InboxPinsAdapter
@Inject
constructor(private val colors: Colors, private val navigator: Navigator) :
    RecyclerView.Adapter<QkBindingViewHolder<InboxPinsBinding>>() {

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

    private var data: RealmResults<Conversation>? = null
    private var attached = false
    private var shown = false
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
        if (attached) results?.addChangeListener(listener)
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
        if (grid.tag != pins.size) {
            build(grid, pins.size)
            grid.tag = pins.size
        }
        pins.forEachIndexed { index, conversation ->
            val row = grid.getChildAt(index / COLUMNS) as? ViewGroup ?: return@forEachIndexed
            val cell = row.getChildAt(index % COLUMNS) ?: return@forEachIndexed
            bindCell(InboxPinItemBinding.bind(cell), conversation)
        }
    }

    override fun getItemCount(): Int = if (shown) 1 else 0

    override fun getItemId(position: Int): Long = HEADER_ID

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attached = true
        data?.takeIf { it.isValid }?.addChangeListener(listener)
        refresh()
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        attached = false
        data?.takeIf { it.isValid }?.removeChangeListener(listener)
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

    private fun build(grid: LinearLayout, count: Int) {
        grid.removeAllViews()
        val inflater = LayoutInflater.from(grid.context)
        (0 until count).chunked(COLUMNS).forEach { cells ->
            val row =
                LinearLayout(grid.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    weightSum = COLUMNS.toFloat()
                    clipChildren = false
                }
            cells.forEach {
                val cell = InboxPinItemBinding.inflate(inflater, row, false)
                cell.inboxPinName.setTag(R.id.inbox_pin_typeface, cell.inboxPinName.typeface)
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
        val title = conversation.getTitle()
        val active = !editing && !selecting

        cell.inboxPinAvatar.recipients = conversation.recipients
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
        cell.inboxPinUnread.isVisible = unread
        cell.inboxPinUnread.setTint(colors.theme().theme)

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
        val pinned = context.getString(R.string.inbox_row_pinned)
        ViewCompat.setStateDescription(
            cell.root,
            if (unread) {
                context.getString(
                    R.string.inbox_state_pair,
                    context.getString(R.string.main_filter_unread),
                    pinned,
                )
            } else {
                pinned
            },
        )

        cell.root.setOnClickListener { navigator.showConversation(threadId) }
        cell.root.setOnLongClickListener {
            if (conversation.isValid) onLongPress?.invoke(cell.inboxPinAvatar, conversation)
            true
        }
        cell.root.isClickable = active
        cell.root.isLongClickable = active
        cell.root.alpha = if (selecting) DISABLED_ALPHA else 1f
    }

    private companion object {
        const val COLUMNS = 3
        const val HEADER_ID = Long.MIN_VALUE
        const val PINS_CHANGED = "pins_changed"
        const val DISABLED_ALPHA = 0.38f
    }
}
