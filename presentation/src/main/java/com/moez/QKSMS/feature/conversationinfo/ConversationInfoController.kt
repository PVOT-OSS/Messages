/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversationinfo

import android.app.Dialog
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.bluelinelabs.conductor.RouterTransaction
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import io.reactivex.Observable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.blocking.BlockingClient
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.QkChangeHandler
import org.prauga.messages.common.base.QkController
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.common.util.extensions.scrapViews
import org.prauga.messages.common.widget.TextInputDialog
import org.prauga.messages.feature.blocking.BlockingDialog
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoHeader
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoSettings
import org.prauga.messages.feature.conversationinfo.injection.ConversationInfoModule
import org.prauga.messages.feature.themepicker.ThemePickerController
import org.prauga.messages.injection.appComponent
import org.prauga.messages.util.Preferences

class ConversationInfoController(bundle: Bundle) :
    QkController<ConversationInfoView, ConversationInfoState, ConversationInfoPresenter>(),
    ConversationInfoView {

    companion object {
        private const val THREAD_ID = "threadId"
        private const val SHOWN_DIALOG = "shownDialog"
        private const val NAME_DRAFT = "nameDraft"
        private const val NAME_PLACEHOLDER = "namePlaceholder"
        private const val DIALOG_NAME = "name"
        private const val DIALOG_DELETE = "delete"
        private const val DIALOG_BLOCK = "block"
    }

    constructor(threadId: Long) : this(Bundle().apply { putLong(THREAD_ID, threadId) })

    val threadId: Long = bundle.getLong(THREAD_ID)

    @Inject override lateinit var presenter: ConversationInfoPresenter
    @Inject lateinit var blockingClient: BlockingClient
    @Inject lateinit var blockingDialog: BlockingDialog
    @Inject lateinit var navigator: Navigator
    @Inject lateinit var adapter: ConversationInfoAdapter
    @Inject lateinit var prefs: Preferences

    private lateinit var recyclerView: RecyclerView

    private var dialog: Dialog? = null
    private var shownDialog: String? = null
    private var nameDraft: String? = null
    private var namePlaceholder: String? = null

    private val nameChangeSubject: Subject<String> = PublishSubject.create()
    private val confirmDeleteSubject: Subject<Unit> = PublishSubject.create()

    init {
        args.putAll(bundle)

        appComponent
            .conversationInfoBuilder()
            .conversationInfoModule(ConversationInfoModule(this))
            .build()
            .inject(this)

        layoutRes = R.layout.conversation_info_controller
    }

    override fun onViewCreated() {
        super.onViewCreated()

        val view = containerView ?: return
        val context = view.context

        val width = context.resources.configuration.screenWidthDp.dpToPx(context)
        val minCellWidth = context.resources.getDimensionPixelSize(R.dimen.info_media_min_width)
        val columns = maxOf(3, width / minCellWidth)

        recyclerView = view.findViewById(R.id.recyclerView)

        recyclerView.adapter = adapter
        (recyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        recyclerView.addItemDecoration(GridSpacingItemDecoration(adapter, context, columns))
        recyclerView.layoutManager =
            GridLayoutManager(context, columns).apply {
                spanSizeLookup =
                    object : GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(position: Int): Int =
                            when (adapter.getItemViewType(position)) {
                                ConversationInfoAdapter.TYPE_MEDIA -> 1
                                else -> columns
                            }
                    }
            }
        recyclerView.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    syncTopBar()
                }
            }
        )

        themedActivity?.theme?.autoDispose(scope())?.subscribe { recyclerView.scrapViews() }
    }

    override fun onAttach(view: View) {
        super.onAttach(view)
        presenter.bindIntents(this)
        setTitle(R.string.info_title)
        showBackButton(true)
        syncTopBarTitle()
        syncTopBar()
    }

    override fun render(state: ConversationInfoState) {
        if (state.hasError) {
            activity?.finish()
            return
        }

        adapter.data = state.data
        syncTopBarTitle()
        syncTopBar()

        if (dialog == null && state.data.isNotEmpty()) {
            restoreDialog()
        }
    }

    override fun onDestroyView(view: View) {
        dialog?.let { shown ->
            nameDraft = (shown as? TextInputDialog)?.text ?: nameDraft
            shown.setOnDismissListener(null)
            shown.dismiss()
        }
        dialog = null
        super.onDestroyView(view)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SHOWN_DIALOG, shownDialog)
        outState.putString(NAME_DRAFT, (dialog as? TextInputDialog)?.text ?: nameDraft)
        outState.putString(NAME_PLACEHOLDER, namePlaceholder)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        shownDialog = savedInstanceState.getString(SHOWN_DIALOG)
        nameDraft = savedInstanceState.getString(NAME_DRAFT)
        namePlaceholder = savedInstanceState.getString(NAME_PLACEHOLDER)
    }

    override fun recipientClicks(): Observable<Long> = adapter.recipientClicks

    override fun recipientLongClicks(): Observable<Long> = adapter.recipientLongClicks

    override fun callClicks(): Observable<Long> = adapter.callClicks

    override fun themeClicks(): Observable<Long> = adapter.themeClicks

    override fun nameClicks(): Observable<*> = adapter.nameClicks

    override fun nameChanges(): Observable<String> = nameChangeSubject

    override fun hideAlertsClicks(): Observable<*> = adapter.hideAlertsClicks

    override fun notificationClicks(): Observable<*> = adapter.notificationClicks

    override fun markUnreadClicks(): Observable<*> = adapter.markUnreadClicks

    override fun archiveClicks(): Observable<*> = adapter.archiveClicks

    override fun blockClicks(): Observable<*> = adapter.blockClicks

    override fun deleteClicks(): Observable<*> = adapter.deleteClicks

    override fun confirmDelete(): Observable<*> = confirmDeleteSubject

    override fun mediaClicks(): Observable<Long> = adapter.mediaClicks

    override fun showNameDialog(name: String, placeholder: String) {
        val activity = activity ?: return
        if (dialog != null) return

        val title = activity.getString(R.string.info_name)
        namePlaceholder = placeholder
        TextInputDialog(activity, title, placeholder, nameChangeSubject::onNext)
            .setText(name)
            .also { input -> track(input, DIALOG_NAME) }
            .show()
    }

    override fun showThemePicker(recipientId: Long) {
        router.pushController(
            RouterTransaction.with(ThemePickerController(recipientId))
                .pushChangeHandler(QkChangeHandler())
                .popChangeHandler(QkChangeHandler())
        )
    }

    override fun showBlockingDialog(conversations: List<Long>, block: Boolean) {
        val activity = activity as? ComponentActivity ?: return
        val immediate =
            blockingClient.getClientCapability() ==
                BlockingClient.Capability.BLOCK_WITHOUT_PERMISSION

        if (!block || !immediate) {
            blockingDialog.show(activity, conversations, block)
            return
        }

        showBlockConfirmation(activity, conversations)
    }

    private fun showBlockConfirmation(activity: ComponentActivity, conversations: List<Long>) {
        if (dialog != null) return

        val members = (adapter.data.firstOrNull() as? ConversationInfoHeader)?.recipients.orEmpty()
        val title =
            when {
                members.size > 1 ->
                    activity.resources.getQuantityString(
                        R.plurals.info_block_members_title,
                        members.size,
                        members.size,
                    )
                else -> activity.getString(R.string.blocking_block_title)
            }
        val message =
            when {
                members.size > 1 ->
                    activity.getString(
                        R.string.info_block_members_message,
                        members.joinToString { recipient -> recipient.getInfoDisplayName() },
                    )
                prefs.drop.get() -> activity.getString(R.string.info_block_drop_message)
                else -> activity.getString(R.string.info_block_message)
            }

        AlertDialog.Builder(activity, R.style.AppThemeDialog_Destructive)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.blocking_block_title) { _, _ ->
                blockingDialog.show(activity, conversations, true)
            }
            .setNegativeButton(R.string.button_cancel, null)
            .create()
            .also { confirmation -> track(confirmation, DIALOG_BLOCK) }
            .show()
    }

    override fun requestDefaultSms() {
        navigator.showDefaultSmsDialog(activity!!)
    }

    override fun showDeleteDialog() {
        val activity = activity ?: return
        if (dialog != null) return

        AlertDialog.Builder(activity, R.style.AppThemeDialog_Destructive)
            .setTitle(R.string.dialog_delete_title)
            .setMessage(activity.resources.getQuantityString(R.plurals.dialog_delete_message, 1))
            .setPositiveButton(R.string.button_delete) { _, _ -> confirmDeleteSubject.onNext(Unit) }
            .setNegativeButton(R.string.button_cancel, null)
            .create()
            .also { confirmation -> track(confirmation, DIALOG_DELETE) }
            .show()
    }

    private fun track(shown: Dialog, type: String) {
        dialog = shown
        shownDialog = type
        shown.setOnDismissListener {
            if (dialog === shown) {
                dialog = null
                shownDialog = null
                nameDraft = null
                namePlaceholder = null
            }
        }
    }

    private fun restoreDialog() {
        when (shownDialog) {
            DIALOG_NAME -> {
                val draft = nameDraft.orEmpty()
                nameDraft = null
                showNameDialog(draft, namePlaceholder.orEmpty())
            }

            DIALOG_DELETE -> showDeleteDialog()

            DIALOG_BLOCK -> {
                val activity = activity as? ComponentActivity
                val settings =
                    adapter.data
                        .asSequence()
                        .filterIsInstance<ConversationInfoSettings>()
                        .firstOrNull()
                val immediate =
                    blockingClient.getClientCapability() ==
                        BlockingClient.Capability.BLOCK_WITHOUT_PERMISSION
                when {
                    activity != null && immediate && settings?.blocked == false ->
                        showBlockConfirmation(activity, listOf(threadId))
                    else -> shownDialog = null
                }
            }
        }
    }

    private fun syncTopBarTitle() {
        val header = adapter.data.firstOrNull() as? ConversationInfoHeader
        (activity as? ConversationInfoActivity)?.setTopBarTitle(header?.title)
    }

    private val titleLocation = IntArray(2)
    private val listLocation = IntArray(2)

    private fun syncTopBar() {
        val activity = activity as? ConversationInfoActivity ?: return
        if (!::recyclerView.isInitialized) return

        val header = recyclerView.layoutManager?.findViewByPosition(0)
        val title = header?.findViewById<View>(R.id.title)
        val barHeight = recyclerView.resources.getDimensionPixelSize(R.dimen.info_top_bar_height)
        val collapsed =
            when (title) {
                null -> recyclerView.canScrollVertically(-1)
                else -> {
                    title.getLocationInWindow(titleLocation)
                    recyclerView.getLocationInWindow(listLocation)
                    titleLocation[1] + title.height - listLocation[1] <= barHeight
                }
            }

        activity.setTopBarCollapsed(collapsed)
    }
}
