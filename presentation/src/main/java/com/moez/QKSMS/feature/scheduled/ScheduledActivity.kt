/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.scheduled

import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.forEach
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.ViewModelProvider
import com.jakewharton.rxbinding2.view.clicks
import dagger.android.AndroidInjection
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import kotlin.math.min
import org.prauga.messages.R
import org.prauga.messages.common.ViewModelFactory
import org.prauga.messages.common.base.QkThemedActivity
import org.prauga.messages.common.util.extensions.setBackgroundTint
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.common.widget.MotionPopupWindow
import org.prauga.messages.databinding.ScheduledActivityBinding
import org.prauga.messages.databinding.ThreadMenuBinding
import org.prauga.messages.databinding.ThreadMenuItemBinding

class ScheduledActivity :
    QkThemedActivity<ScheduledActivityBinding>(ScheduledActivityBinding::inflate), ScheduledView {

    @Inject lateinit var scheduledMessageAdapter: ScheduledMessageAdapter
    @Inject lateinit var viewModelFactory: ViewModelFactory

    override val composeIntent by lazy { binding.compose.clicks() }
    override val upgradeIntent by lazy { binding.upgrade.clicks() }
    override val exactAlarmsIntent by lazy { binding.alarmHintButton.clicks() }
    override val messagesSelectedIntent by lazy { scheduledMessageAdapter.selectionChanges }
    override val optionsItemIntent: Subject<Int> = PublishSubject.create()
    override val deleteScheduledMessages: Subject<List<Long>> = PublishSubject.create()
    override val sendScheduledMessages: Subject<List<Long>> = PublishSubject.create()
    override val editScheduledMessage: Subject<Long> = PublishSubject.create()
    override val backPressedIntent: Subject<Unit> = PublishSubject.create()
    override val activityResumedIntent: Subject<Unit> = PublishSubject.create()

    private val backCallback =
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = backPressedIntent.onNext(Unit)
        }

    init {
        onBackPressedDispatcher.addCallback(this, backCallback)
    }

    private val viewModel by lazy {
        ViewModelProvider(this, viewModelFactory)[ScheduledViewModel::class.java]
    }

    private var moreMenu: MotionPopupWindow? = null
    private var selectedCount = 0
    private var exactAlarmsAllowed = true
    private val alarmHintObserver =
        object : androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
            override fun onChanged() = syncAlarmHint()

            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = syncAlarmHint()

            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = syncAlarmHint()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidInjection.inject(this)
        super.onCreate(savedInstanceState)
        setTitle(R.string.scheduled_title)
        showBackButton(true)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        supportActionBar?.setHomeAsUpIndicator(R.drawable.thread_back_circle)
        viewModel.bindView(this)

        scheduledMessageAdapter.emptyView = binding.empty
        scheduledMessageAdapter.registerAdapterDataObserver(alarmHintObserver)
        binding.messages.adapter = scheduledMessageAdapter

        binding.scheduledScroll.setOnScrollChangeListener(
            NestedScrollView.OnScrollChangeListener { view, _, _, _, _ -> syncToolbarDivider(view) }
        )

        colors.theme().let { theme ->
            binding.upgrade.setBackgroundTint(theme.theme)
            binding.upgradeIcon.setTint(theme.textPrimary)
            binding.upgradeLabel.setTextColor(theme.textPrimary)
        }
    }

    override fun onResume() {
        super.onResume()
        activityResumedIntent.onNext(Unit)
    }

    override fun render(state: ScheduledState) {
        backCallback.isEnabled = state.selectedMessages > 0
        scheduledMessageAdapter.updateData(state.scheduledMessages)

        setTitle(
            when {
                (state.selectedMessages > 0) ->
                    getString(R.string.compose_title_selected, state.selectedMessages)

                else -> getString(R.string.scheduled_title)
            }
        )

        // show/hide menu items
        val selecting = (scheduledMessageAdapter.itemCount != 0) && (state.selectedMessages != 0)
        selectedCount = state.selectedMessages
        binding.toolbar.menu.findItem(R.id.select_all)?.isVisible =
            ((scheduledMessageAdapter.itemCount > 1) && (state.selectedMessages != 0))
        binding.toolbar.menu.findItem(R.id.delete)?.isVisible = selecting
        binding.toolbar.menu.findItem(R.id.more)?.isVisible = selecting
        if (!selecting) moreMenu?.dismiss()

        exactAlarmsAllowed = state.exactAlarmsAllowed
        syncAlarmHint()

        // show compose button
        binding.compose.isVisible = state.upgraded && (state.conversationId == null)
        binding.upgrade.isVisible = !state.upgraded
    }

    private fun syncAlarmHint() {
        binding.alarmHint.isVisible = !exactAlarmsAllowed && scheduledMessageAdapter.itemCount > 0
    }

    private fun syncToolbarDivider(scrollView: View) {
        binding.toolbarDivider.alpha = if (scrollView.canScrollVertically(-1)) 1f else 0f
    }

    override fun clearSelection() = scheduledMessageAdapter.clearSelection()

    override fun toggleSelectAll() = scheduledMessageAdapter.toggleSelectAll()

    override fun showDeleteDialog(messages: List<Long>) {
        val count = messages.size
        val dialog =
            AlertDialog.Builder(this, R.style.AppThemeDialog_Destructive)
                .setTitle(R.string.dialog_delete_title)
                .setMessage(resources.getQuantityString(R.plurals.dialog_delete_chat, count, count))
                .setPositiveButton(R.string.button_delete) { _, _ ->
                    deleteScheduledMessages.onNext(messages)
                }
                .setNegativeButton(R.string.button_cancel, null)
                .create()

        dialog.show()
    }

    override fun showSendNowDialog(messages: List<Long>) {
        val count = messages.size
        val dialog =
            AlertDialog.Builder(this, R.style.AppThemeDialog)
                .setTitle(R.string.main_menu_send_now)
                .setMessage(resources.getQuantityString(R.plurals.dialog_send_now, count, count))
                .setPositiveButton(R.string.main_menu_send_now) { _, _ ->
                    sendScheduledMessages.onNext(messages)
                }
                .setNegativeButton(R.string.button_cancel, null)
                .create()

        dialog.show()
    }

    override fun showEditMessageDialog(message: Long) {
        val dialog =
            AlertDialog.Builder(this, R.style.AppThemeDialog)
                .setTitle(R.string.dialog_edit_scheduled_message_title)
                .setMessage(R.string.dialog_edit_scheduled_message)
                .setPositiveButton(R.string.dialog_edit_scheduled_message_positive_button) { _, _ ->
                    editScheduledMessage.onNext(message)
                }
                .setNegativeButton(R.string.button_cancel, null)
                .create()

        dialog.show()
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.scheduled_messages, menu)
        menu?.forEach { item ->
            item.actionView?.let { view ->
                TooltipCompat.setTooltipText(view, item.title)
                view.setOnClickListener {
                    when (item.itemId) {
                        R.id.more -> showMoreMenu(view)
                        else -> optionsItemIntent.onNext(item.itemId)
                    }
                }
            }
        }
        return super.onCreateOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        optionsItemIntent.onNext(item.itemId)
        return true
    }

    override fun finishActivity() {
        finish()
    }

    override fun onPause() {
        moreMenu?.dismiss()
        super.onPause()
    }

    override fun onDestroy() {
        scheduledMessageAdapter.unregisterAdapterDataObserver(alarmHintObserver)
        moreMenu?.dismissImmediately()
        moreMenu = null
        super.onDestroy()
    }

    private fun showMoreMenu(view: View) {
        if (isFinishing || isDestroyed || !binding.root.isAttachedToWindow) return
        if (binding.root.width <= 0 || binding.root.height <= 0) return
        moreMenu?.dismiss()

        val anchor = (view as? ViewGroup)?.getChildAt(0) ?: view
        val entries = PopupMenu(this, anchor).menu
        menuInflater.inflate(R.menu.shared_screens_scheduled_more, entries)

        val content = ThreadMenuBinding.inflate(layoutInflater)
        val popup = MotionPopupWindow(content.root, 0, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        popup.rows = content.threadMenuRows

        entries.forEach { item ->
            if (item.itemId == R.id.edit_message && selectedCount != 1) return@forEach

            val row = ThreadMenuItemBinding.inflate(layoutInflater, content.threadMenuRows, true)
            row.threadMenuIcon.setImageDrawable(item.icon)
            row.threadMenuLabel.text = item.title
            row.root.setOnClickListener {
                popup.dismiss()
                optionsItemIntent.onNext(item.itemId)
            }
        }

        val offset = resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_offset)
        val margin = resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_margin)
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        content.root.measure(unspecified, unspecified)
        val maxWidth = (binding.root.width - 2 * margin).coerceAtLeast(1)
        val width =
            content.root.measuredWidth
                .coerceAtLeast(resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_width))
                .coerceAtMost(maxWidth)
                .coerceAtLeast(1)
        content.root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            unspecified,
        )

        content.root.clipToOutline = true
        val availableHeight = (popup.getMaxAvailableHeight(anchor, offset) - margin).coerceAtLeast(1)
        popup.width = width
        popup.height = min(content.root.measuredHeight, availableHeight).coerceAtLeast(1)
        popup.elevation = resources.getDimension(R.dimen.inbox_filter_menu_elevation)
        popup.isOutsideTouchable = true
        popup.setOnDismissListener { moreMenu = null }
        moreMenu = popup
        popup.showAsDropDown(anchor, 0, offset, Gravity.END)
    }
}
