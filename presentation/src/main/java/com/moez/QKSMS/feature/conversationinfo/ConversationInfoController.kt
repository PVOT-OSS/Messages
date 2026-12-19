/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversationinfo

import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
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
import org.prauga.messages.feature.conversationinfo.injection.ConversationInfoModule
import org.prauga.messages.feature.themepicker.ThemePickerController
import org.prauga.messages.injection.appComponent

class ConversationInfoController(bundle: Bundle) :
    QkController<ConversationInfoView, ConversationInfoState, ConversationInfoPresenter>(),
    ConversationInfoView {

    companion object {
        private const val THREAD_ID = "threadId"
    }

    constructor(threadId: Long) : this(Bundle().apply { putLong(THREAD_ID, threadId) })

    val threadId: Long = bundle.getLong(THREAD_ID)

    @Inject override lateinit var presenter: ConversationInfoPresenter
    @Inject lateinit var blockingClient: BlockingClient
    @Inject lateinit var blockingDialog: BlockingDialog
    @Inject lateinit var navigator: Navigator
    @Inject lateinit var adapter: ConversationInfoAdapter

    private lateinit var recyclerView: RecyclerView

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
    }

    override fun recipientClicks(): Observable<Long> = adapter.recipientClicks

    override fun recipientLongClicks(): Observable<Long> = adapter.recipientLongClicks

    override fun callClicks(): Observable<Long> = adapter.callClicks

    override fun themeClicks(): Observable<Long> = adapter.themeClicks

    override fun nameClicks(): Observable<*> = adapter.nameClicks

    override fun nameChanges(): Observable<String> = nameChangeSubject

    override fun notificationClicks(): Observable<*> = adapter.notificationClicks

    override fun markUnreadClicks(): Observable<*> = adapter.markUnreadClicks

    override fun archiveClicks(): Observable<*> = adapter.archiveClicks

    override fun blockClicks(): Observable<*> = adapter.blockClicks

    override fun deleteClicks(): Observable<*> = adapter.deleteClicks

    override fun confirmDelete(): Observable<*> = confirmDeleteSubject

    override fun mediaClicks(): Observable<Long> = adapter.mediaClicks

    override fun showNameDialog(name: String) {
        val activity = activity ?: return
        val hint = activity.getString(R.string.info_name)
        val title = activity.getString(R.string.main_menu_rename_conversation)
        TextInputDialog(activity, title, hint, nameChangeSubject::onNext).setText(name).show()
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

        AlertDialog.Builder(activity, R.style.AppThemeDialog_Destructive)
            .setTitle(R.string.blocking_block_title)
            .setMessage(R.string.info_block_message)
            .setPositiveButton(R.string.blocking_block_title) { _, _ ->
                blockingDialog.show(activity, conversations, true)
            }
            .setNegativeButton(R.string.button_cancel, null)
            .show()
    }

    override fun requestDefaultSms() {
        navigator.showDefaultSmsDialog(activity!!)
    }

    override fun showDeleteDialog() {
        val activity = activity ?: return
        val dialog =
            AlertDialog.Builder(activity, R.style.AppThemeDialog_Destructive)
                .setTitle(R.string.dialog_delete_title)
                .setMessage(resources?.getQuantityString(R.plurals.dialog_delete_message, 1))
                .setPositiveButton(R.string.button_delete) { _, _ ->
                    confirmDeleteSubject.onNext(Unit)
                }
                .setNegativeButton(R.string.button_cancel, null)
                .create()

        dialog.show()
    }

    private fun syncTopBarTitle() {
        val header = adapter.data.firstOrNull() as? ConversationInfoHeader
        (activity as? ConversationInfoActivity)?.setTopBarTitle(header?.title)
    }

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
                    val titleTop = IntArray(2).also(title::getLocationInWindow)[1]
                    val listTop = IntArray(2).also(recyclerView::getLocationInWindow)[1]
                    titleTop - listTop < barHeight
                }
            }

        activity.setTopBarCollapsed(collapsed)
    }
}
