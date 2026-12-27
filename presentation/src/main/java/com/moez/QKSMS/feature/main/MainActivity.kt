/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.main

import android.Manifest
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.annotation.StringRes
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.app.ActivityCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.children
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.PopupWindowCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.snackbar.Snackbar
import com.jakewharton.rxbinding2.view.clicks
import com.jakewharton.rxbinding2.widget.textChanges
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import dagger.android.AndroidInjection
import io.reactivex.Observable
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.ViewModelFactory
import org.prauga.messages.common.androidxcompat.drawerOpen
import org.prauga.messages.common.base.QkThemedActivity
import org.prauga.messages.common.util.arrive
import org.prauga.messages.common.util.extensions.autoScrollToStart
import org.prauga.messages.common.util.extensions.dismissKeyboard
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.common.util.extensions.getColorCompat
import org.prauga.messages.common.util.extensions.hideKeyboard
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.scrapViews
import org.prauga.messages.common.util.extensions.setBackgroundTint
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.common.util.extensions.setVisible
import org.prauga.messages.common.util.extensions.showKeyboard
import org.prauga.messages.common.util.fadeVisible
import org.prauga.messages.common.widget.MotionItemAnimator
import org.prauga.messages.common.widget.MotionPopupWindow
import org.prauga.messages.common.widget.TextInputDialog
import org.prauga.messages.databinding.InboxDeletePopoverBinding
import org.prauga.messages.databinding.InboxFilterMenuBinding
import org.prauga.messages.databinding.InboxFilterMenuItemBinding
import org.prauga.messages.databinding.InboxFilterMenuLabelBinding
import org.prauga.messages.databinding.MainActivityBinding
import org.prauga.messages.feature.blocking.BlockingDialog
import org.prauga.messages.feature.changelog.ChangelogDialog
import org.prauga.messages.feature.conversations.ConversationItemTouchCallback
import org.prauga.messages.feature.conversations.ConversationsAdapter
import org.prauga.messages.feature.conversations.InboxPinsAdapter
import org.prauga.messages.manager.ChangelogManager
import org.prauga.messages.model.Conversation
import org.prauga.messages.repository.SyncRepository

private const val BOTTOM_SLIDE_DP = 20
private const val VIEW_RISE_DP = 16

class MainActivity : QkThemedActivity<MainActivityBinding>(MainActivityBinding::inflate), MainView {

    @Inject lateinit var blockingDialog: BlockingDialog

    @Inject lateinit var disposables: CompositeDisposable

    @Inject lateinit var navigator: Navigator

    @Inject lateinit var conversationsAdapter: ConversationsAdapter

    @Inject lateinit var pinsAdapter: InboxPinsAdapter

    @Inject lateinit var drawerBadgesExperiment: DrawerBadgesExperiment

    @Inject lateinit var searchAdapter: SearchAdapter

    @Inject lateinit var itemTouchCallback: ConversationItemTouchCallback

    @Inject lateinit var viewModelFactory: ViewModelFactory

    override val onNewIntentIntent: Subject<Intent> = PublishSubject.create()
    override val activityResumedIntent: Subject<Boolean> = PublishSubject.create()
    override val queryChangedIntent by lazy { binding.toolbarSearch.textChanges() }
    override val composeIntent by lazy { binding.compose.clicks() }
    override val filterSelectedIntent: Subject<MessageCategory> = PublishSubject.create()
    override val unreadToggledIntent: Subject<Unit> = PublishSubject.create()
    override val drawerToggledIntent: Observable<Boolean> by lazy {
        binding.drawerLayout.drawerOpen(Gravity.START)
    }
    override val homeIntent: Subject<Unit> = PublishSubject.create()

    override val navigationIntent: Observable<NavItem> by lazy {
        Observable.merge(
            listOf(
                backPressedSubject,
                binding.drawer.inbox.clicks().map { NavItem.INBOX },
                binding.drawer.archived.clicks().map { NavItem.ARCHIVED },
                binding.drawer.backup.clicks().map { NavItem.BACKUP },
                binding.drawer.scheduled.clicks().map { NavItem.SCHEDULED },
                binding.drawer.blocking.clicks().map { NavItem.BLOCKING },
                binding.drawer.settings.clicks().map { NavItem.SETTINGS },
                //                plus.clicks().map { NavItem.PLUS },
                //                help.clicks().map { NavItem.HELP },
                binding.drawer.invite.clicks().map { NavItem.INVITE },
            )
        )
    }
    override val optionsItemIntent: Subject<Int> = PublishSubject.create()

    //    override val plusBannerIntent by lazy { plusBanner.clicks() }
    override val dismissRatingIntent by lazy { binding.drawer.rateDismiss.clicks() }
    override val rateIntent by lazy { binding.drawer.rateOkay.clicks() }
    override val conversationsSelectedIntent by lazy { conversationsAdapter.selectionChanges }
    override val confirmDeleteIntent: Subject<List<Long>> = PublishSubject.create()
    override val renameConversationIntent: Subject<String> = PublishSubject.create()
    override val swipeConversationIntent: Subject<Pair<Long, RowAction>> = PublishSubject.create()
    override val changelogMoreIntent by lazy { changelogDialog.moreClicks }
    override val undoArchiveIntent: Subject<Unit> = PublishSubject.create()
    override val snackbarButtonIntent: Subject<Unit> = PublishSubject.create()

    private val viewModel by lazy {
        ViewModelProvider(this, viewModelFactory)[MainViewModel::class.java]
    }
    private val toggle by lazy {
        ActionBarDrawerToggle(
            this,
            binding.drawerLayout,
            binding.toolbar,
            R.string.main_drawer_open_cd,
            0,
        )
    }
    private val inboxAdapter by lazy {
        ConcatAdapter(
            ConcatAdapter.Config.Builder()
                .setStableIdMode(ConcatAdapter.Config.StableIdMode.SHARED_STABLE_IDS)
                .build(),
            pinsAdapter,
            conversationsAdapter,
        )
    }
    private val changelogDialog by lazy { ChangelogDialog(this) }
    private val backPressedSubject: Subject<NavItem> = PublishSubject.create()
    private val backCallback =
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                when {
                    editingPins -> setEditingPins(false)
                    selectionMode -> clearSelection()
                    searchActive -> clearSearch()
                    else -> backPressedSubject.onNext(NavItem.BACK)
                }
            }
        }

    private var activeFilter = MessageCategory.ALL
    private var unreadOnly = false
    private var filtersAvailable = true
    private var defaultSms = true
    private var page: MainPage? = null
    private var selected = 0
    private var markRead = false
    private var markUnread = false
    private var markPinned = true
    private var addContact = false
    private var syncing = false
    private var largeTitleView = true
    private var pinsView = true
    private var editingPins = false
    private var pendingDelete: Pair<Long, View>? = null
    private var barDeleteAnchor: View? = null
    private var permissionHint: PermissionHint? = null
    private var imeVisible = false
    private var activeImeAnimations = 0
    private var navInset = 0
    private var topBarTitleEnabled = false
    private var topBarTitleShown = false
    private var topBarDividerShown = false
    private var topBarSynced = false
    private var filterMenu: MotionPopupWindow? = null
    private val topBarPreDrawListener = ViewTreeObserver.OnPreDrawListener { syncTopBar() }
    private val filtered
        get() = filtersAvailable && (activeFilter != MessageCategory.ALL || unreadOnly)

    private val largeTitle
        get() = largeTitleView && !editingPins && !(pinsView && pinsAdapter.count > 0)

    private val largeTitleAllowed by lazy { resources.getBoolean(R.bool.inbox_large_title) }

    private val selectionMode
        get() = defaultSms && (conversationsAdapter.selecting || selected > 0)

    private val searchActive
        get() = defaultSms && (binding.toolbarSearch.hasFocus() || page is Searching)

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidInjection.inject(this)
        super.onCreate(savedInstanceState)
        applyWindowInsets()
        onBackPressedDispatcher.addCallback(this, backCallback)
        viewModel.bindView(this)
        onNewIntentIntent.onNext(intent)
        savedInstanceState?.takeIf { lastNonConfigurationInstance != null }?.let(::restoreSelection)
        savedInstanceState?.takeIf { lastNonConfigurationInstance == null }?.let(::restoreView)

        binding.snackbar.snackbarButton
            .clicks()
            .autoDispose(scope())
            .subscribe(snackbarButtonIntent)

        binding.snackbar.snackbarClose.setOnClickListener {
            permissionHint?.key?.let(prefs.inboxHintDismissed::set)
            permissionHint = null
            syncChrome()
        }

        binding.syncing.setOnInflateListener { _, inflated ->
            inflated.findViewById<ProgressBar>(R.id.syncingProgress)?.let {
                val accent = colors.theme().theme
                it.progressTintList = ColorStateList.valueOf(accent)
                it.indeterminateTintList = ColorStateList.valueOf(accent)
            }
        }

        binding.btnChangeDefaultSms.setOnClickListener { requestDefaultSms() }

        binding.clearSearch.clicks().autoDispose(scope()).subscribe {
            binding.toolbarSearch.text = null
        }

        binding.searchClose.clicks().autoDispose(scope()).subscribe { clearSearch() }

        binding.searchPill.setOnClickListener {
            if (binding.toolbarSearch.isVisible) binding.toolbarSearch.showKeyboard()
        }

        binding.toolbarSearch.setOnFocusChangeListener { _, focused ->
            if (focused) {
                itemTouchCallback.close()
                setEditingPins(false)
            }
            syncChrome()
        }

        binding.toolbarSearch.setOnEditorActionListener { _, actionId, event ->
            val search =
                actionId == EditorInfo.IME_ACTION_SEARCH || event?.keyCode == KeyEvent.KEYCODE_ENTER
            if (search) binding.toolbarSearch.hideKeyboard()
            search
        }

        binding.toolbarSearch.textChanges().autoDispose(scope()).subscribe { text ->
            binding.clearSearch.isVisible = text.isNotEmpty()
        }

        toggle.syncState()
        binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        title = ""
        binding.toolbar.setNavigationOnClickListener {
            dismissKeyboard()
            homeIntent.onNext(Unit)
        }

        binding.cVTopBar3.clicks().autoDispose(scope()).subscribe { showDrawerMenu() }

        binding.inboxEdit.clicks().autoDispose(scope()).subscribe {
            when {
                editingPins -> setEditingPins(false)
                selectionMode -> clearSelection()
                else -> showEditMenu()
            }
        }

        binding.inboxSelectAll.clicks().autoDispose(scope()).subscribe {
            setSelecting(true)
            optionsItemIntent.onNext(R.id.select_all)
        }

        binding.inboxSelectionRead.clicks().autoDispose(scope()).subscribe {
            optionsItemIntent.onNext(readAction())
        }

        binding.inboxSelectionArchive.clicks().autoDispose(scope()).subscribe {
            optionsItemIntent.onNext(if (page is Archived) R.id.unarchive else R.id.archive)
        }

        binding.inboxSelectionDelete.clicks().autoDispose(scope()).subscribe {
            pendingDelete = null
            barDeleteAnchor = binding.inboxSelectionDelete
            optionsItemIntent.onNext(R.id.delete)
        }

        binding.inboxSelectionMore.clicks().autoDispose(scope()).subscribe { showSelectionMenu() }

        conversationsAdapter.onAction = ::onRowAction
        pinsAdapter.onAction = ::onRowAction
        pinsAdapter.onLongPress = ::showPinMenu
        pinsAdapter.onChanged = {
            syncEmptyView()
            conversationsAdapter.pinsFull = pinsAdapter.count >= InboxPinsAdapter.MAX_PINS
        }
        inboxAdapter.autoScrollToStart(binding.recyclerView)
        inboxAdapter.registerAdapterDataObserver(
            object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() = itemTouchCallback.close()

                override fun onItemRangeInserted(positionStart: Int, itemCount: Int) =
                    itemTouchCallback.close()

                override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) =
                    itemTouchCallback.close()

                override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) =
                    itemTouchCallback.close()
            }
        )

        // Setup search adapter click listener
        searchAdapter.onMessageClickListener = { conversationId, messageId ->
            navigator.showConversation(conversationId, messageId)
        }
        searchAdapter.onHeaderClickListener = { conversationId ->
            navigator.showConversation(conversationId)
        }

        binding.fastScroller.setupWithRecyclerView(binding.recyclerView)
        binding.fastScroller.onDragStart = { itemTouchCallback.close() }
        binding.recyclerView.itemAnimator = MotionItemAnimator { 0f }
        binding.recyclerView.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) snapLargeTitle()
                }
            }
        )

        capTextSize(binding.inboxFilterTitle, R.dimen.inbox_top_bar_title_max_size)
        capTextSize(binding.inboxFilterSubtitle, R.dimen.inbox_top_bar_subtitle_max_size)
        capTextSize(binding.inboxEditLabel, R.dimen.inbox_top_bar_title_max_size)
        capTextSize(binding.inboxSelectAllLabel, R.dimen.inbox_top_bar_title_max_size)
        capTextSize(binding.inboxSelectionReadLabel, R.dimen.inbox_top_bar_title_max_size)
        ViewCompat.setAccessibilityHeading(binding.inboxFilterTitle, true)
        ViewCompat.setAccessibilityHeading(binding.messagesText, true)
        binding.inboxContent.touchDelegate =
            TouchTargets(
                binding.inboxContent,
                resources.getDimensionPixelSize(R.dimen.inbox_touch_target_extra),
                listOf(binding.inboxEdit, binding.cVTopBar3, binding.inboxSelectAll),
            )
        binding.root.viewTreeObserver.addOnPreDrawListener(topBarPreDrawListener)

        // Don't allow clicks to pass through the drawer layout
        binding.drawer.root.clicks().autoDispose(scope()).subscribe()

        // Set the theme color tint to the recyclerView, progressbar, and FAB
        theme.autoDispose(scope()).subscribe { theme ->
            // Set the color for the drawer icons
            val states =
                arrayOf(
                    intArrayOf(android.R.attr.state_activated),
                    intArrayOf(-android.R.attr.state_activated),
                )

            ColorStateList(
                    states,
                    intArrayOf(theme.theme, resolveThemeColor(android.R.attr.textColorSecondary)),
                )
                .let { tintList ->
                    binding.drawer.inboxIcon.imageTintList = tintList
                    binding.drawer.archivedIcon.imageTintList = tintList
                }

            // Miscellaneous views
            listOf(binding.drawer.plusBadge1, binding.drawer.plusBadge2).forEach { badge ->
                badge.setBackgroundTint(theme.theme)
                badge.setTextColor(theme.textPrimary)
            }
            findViewById<ProgressBar>(R.id.syncingProgress)?.let {
                it.progressTintList = ColorStateList.valueOf(theme.theme)
                it.indeterminateTintList = ColorStateList.valueOf(theme.theme)
            }
            binding.drawer.plusIcon.setTint(theme.theme)
            binding.drawer.rateIcon.setTint(theme.theme)

            val primaryTextColor = resolveThemeColor(android.R.attr.textColorPrimary)
            val tertiaryTextColor = resolveThemeColor(android.R.attr.textColorTertiary)
            binding.searchIcon.setTint(primaryTextColor)
            binding.clearSearch.setTint(tertiaryTextColor)
            binding.toolbarSearch.setTextColor(primaryTextColor)
            binding.toolbarSearch.setHintTextColor(tertiaryTextColor)

            binding.messagesText.setTextColor(primaryTextColor)
            binding.inboxComposeIcon.setTint(primaryTextColor)
            tintTopBar()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        onNewIntentIntent.onNext(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLongArray(
            STATE_SELECTION,
            conversationsAdapter.selectedConversations.toLongArray(),
        )
        outState.putBoolean(STATE_SELECTING, conversationsAdapter.selecting)
        outState.putBoolean(STATE_EDITING_PINS, editingPins)
        outState.putString(STATE_VIEW, activeFilter.name)
        outState.putBoolean(STATE_UNREAD, unreadOnly)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val down = ev.actionMasked == MotionEvent.ACTION_DOWN
        if (down && itemTouchCallback.hasOpenRow && !overRows(ev)) itemTouchCallback.close()
        return super.dispatchTouchEvent(ev)
    }

    override fun render(state: MainState) {
        defaultSms = state.defaultSms
        page = state.page
        syncing = state.syncing is SyncRepository.SyncProgress.Running
        filtersAvailable = state.defaultSms && (state.page is Inbox || state.page is Archived)
        val unread = state.currentFilter == ConversationFilterType.UNREAD
        val filterChanged = activeFilter != state.activeChip || unreadOnly != unread
        if (filterChanged) {
            activeFilter = state.activeChip
            unreadOnly = unread
            if (binding.recyclerView.isLaidOut) {
                binding.recyclerView.scrollToPosition(0)
                binding.recyclerView.arrive(VIEW_RISE_DP.dpToPx(this).toFloat())
            }
        }
        if ((filterChanged || !filtersAvailable) && conversationsAdapter.selecting) {
            setSelecting(false)
        }
        largeTitleView =
            largeTitleAllowed &&
                (!state.defaultSms || (state.page is Inbox && activeFilter == MessageCategory.ALL))
        pinsView =
            state.defaultSms &&
                state.page is Inbox &&
                activeFilter == MessageCategory.ALL &&
                !unreadOnly
        if (!pinsView) setEditingPins(false)

        addContact =
            when (state.page) {
                is Inbox -> state.page.addContact
                is Archived -> state.page.addContact
                else -> false
            }

        markPinned =
            when (state.page) {
                is Inbox -> state.page.markPinned
                is Archived -> state.page.markPinned
                else -> true
            }

        markRead =
            when (state.page) {
                is Inbox -> state.page.markRead
                is Archived -> state.page.markRead
                else -> true
            }

        markUnread =
            when (state.page) {
                is Inbox -> state.page.markUnread
                is Archived -> state.page.markUnread
                else -> true
            }

        selected =
            when (state.page) {
                is Inbox -> state.page.selected
                is Archived -> state.page.selected
                else -> 0
            }

        topBarTitleEnabled = state.defaultSms || !largeTitleAllowed

        if (!state.defaultSms) {
            binding.notDefaultSmsView.setVisible(true)
            binding.recyclerView.setVisible(false)
            conversationsAdapter.emptyView = null
            searchAdapter.emptyView = null
            binding.inboxEmptyState.setVisible(false)
            binding.snackbar.root.setVisible(false)
            binding.syncing.isVisible = false
            syncChrome()
            syncTopBar()
            return
        } else {
            binding.notDefaultSmsView.setVisible(false)
            binding.recyclerView.setVisible(true)
        }

        binding.toolbarTitle.setVisible(true)

        listOf(binding.drawer.plusBadge1, binding.drawer.plusBadge2).forEach { badge ->
            badge.isVisible = drawerBadgesExperiment.variant && !state.upgraded
        }
        //        plus.isVisible = state.upgraded
        binding.drawer.plusBanner.isVisible = !state.upgraded
        binding.drawer.rateLayout.setVisible(state.showRating)

        val searching = state.page as? Searching
        searchAdapter.emptyView =
            binding.inboxEmptyState.takeIf { searching != null && !searching.loading }
        if (searching?.loading == true && searching.data == null) {
            binding.inboxEmptyState.setVisible(false)
        }

        when (state.page) {
            is Inbox -> {
                showBackButton(state.page.selected > 0)
                binding.toolbarTitle.text =
                    when {
                        state.page.selected > 0 ->
                            getString(R.string.main_title_selected, state.page.selected)

                        else -> getString(R.string.app_name)
                    }
                if (binding.recyclerView.adapter !== inboxAdapter)
                    binding.recyclerView.adapter = inboxAdapter
                conversationsAdapter.archived = false
                conversationsAdapter.updateData(state.page.data)
                pinsAdapter.updateData(state.page.pins)
                itemTouchCallback.attachToRecyclerView(binding.recyclerView)
                binding.inboxEmptyIcon.setImageResource(R.drawable.inbox_empty_bubble)
                binding.inboxEmptyTitle.setText(emptyTitle())
                binding.empty.setText(emptyText())
                binding.empty.setVisible(true)
            }

            is Searching -> {
                showBackButton(true)
                if (binding.recyclerView.adapter !== searchAdapter)
                    binding.recyclerView.adapter = searchAdapter
                searchAdapter.submit(state.page.query, state.page.data ?: listOf())
                itemTouchCallback.attachToRecyclerView(null)
                binding.inboxEmptyIcon.setImageResource(R.drawable.ic_search)
                val query = state.page.query
                if (query.isEmpty()) {
                    binding.inboxEmptyTitle.setText(R.string.inbox_search_empty_text)
                    binding.empty.setVisible(false)
                } else {
                    val shown =
                        if (query.length <= QUERY_PREVIEW_LENGTH) query
                        else query.take(QUERY_PREVIEW_LENGTH) + Typography.ellipsis
                    binding.inboxEmptyTitle.text =
                        getString(R.string.inbox_search_empty_query, shown)
                    binding.empty.setText(R.string.inbox_search_empty_hint)
                    binding.empty.setVisible(true)
                }
            }

            is Archived -> {
                showBackButton(state.page.selected > 0)
                binding.toolbarTitle.text =
                    when {
                        state.page.selected > 0 ->
                            getString(R.string.main_title_selected, state.page.selected)

                        else -> getString(R.string.title_archived)
                    }
                if (binding.recyclerView.adapter !== inboxAdapter)
                    binding.recyclerView.adapter = inboxAdapter
                conversationsAdapter.archived = true
                conversationsAdapter.updateData(state.page.data)
                pinsAdapter.updateData(null)
                itemTouchCallback.attachToRecyclerView(binding.recyclerView)
                binding.inboxEmptyIcon.setImageResource(R.drawable.inbox_empty_bubble)
                binding.inboxEmptyTitle.setText(emptyTitle())
                binding.empty.setText(emptyText())
                binding.empty.setVisible(true)
            }

            else -> {
                binding.toolbarTitle.text = getString(R.string.app_name)
            }
        }
        syncEmptyView()

        binding.drawer.inbox.isActivated =
            state.page is Inbox && activeFilter == MessageCategory.ALL
        binding.drawer.archived.isActivated = state.page is Archived

        if (binding.drawerLayout.isDrawerOpen(GravityCompat.START) && !state.drawerOpen)
            binding.drawerLayout.closeDrawer(GravityCompat.START)
        else if (!binding.drawerLayout.isDrawerVisible(GravityCompat.START) && state.drawerOpen)
            binding.drawerLayout.openDrawer(GravityCompat.START)

        when (state.syncing) {
            is SyncRepository.SyncProgress.Idle -> binding.syncing.isVisible = false

            is SyncRepository.SyncProgress.Running -> {
                binding.syncing.isVisible = true
                findViewById<ProgressBar>(R.id.syncingProgress)?.let { progress ->
                    progress.max = state.syncing.max
                    progress.setProgress(state.syncing.progress, true)
                    progress.isIndeterminate = state.syncing.indeterminate
                }
            }
        }

        val hint =
            when {
                !state.smsPermission -> PermissionHint.SMS
                !state.contactPermission -> PermissionHint.CONTACTS
                !state.notificationPermission -> PermissionHint.NOTIFICATIONS
                else -> null
            }
        permissionHint = hint?.takeIf { it.key == null || it.key != prefs.inboxHintDismissed.get() }
        permissionHint?.let { shown ->
            binding.snackbar.snackbarTitle.setText(R.string.main_permission_required)
            binding.snackbar.snackbarMessage.setText(shown.message)
            binding.snackbar.snackbarButton.setText(R.string.main_permission_allow)
            binding.snackbar.snackbarClose.isVisible = shown.key != null
        }

        syncChrome()
        syncTopBar()
    }

    override fun onResume() = super.onResume().also { activityResumedIntent.onNext(true) }

    override fun onPause() =
        super.onPause().also {
            filterMenu?.dismiss()
            activityResumedIntent.onNext(false)
        }

    override fun onDestroy() {
        if (binding.root.viewTreeObserver.isAlive) {
            binding.root.viewTreeObserver.removeOnPreDrawListener(topBarPreDrawListener)
        }
        filterMenu?.dismissImmediately()
        filterMenu = null
        itemTouchCallback.attachToRecyclerView(null)
        binding.recyclerView.adapter = null
        super.onDestroy()
        disposables.dispose()
    }

    override fun showBackButton(show: Boolean) =
        toggle.let {
            it.onDrawerSlide(binding.drawer.root, if (show) 1f else 0f)
            it.drawerArrowDrawable.color =
                when (show) {
                    true -> resolveThemeColor(android.R.attr.textColorSecondary)
                    false -> resolveThemeColor(android.R.attr.textColorPrimary)
                }
        }

    override fun requestDefaultSms() {
        pendingDelete = null
        itemTouchCallback.close()
        navigator.showDefaultSmsDialog(this)
    }

    override fun restartActivity() {
        finish()
        startActivity(intent)
    }

    override fun requestPermissions() {
        val permissions =
            mutableListOf(
                Manifest.permission.READ_SMS,
                Manifest.permission.SEND_SMS,
                Manifest.permission.READ_CONTACTS,
            )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            permissions += Manifest.permission.POST_NOTIFICATIONS

        ActivityCompat.requestPermissions(this, permissions.toTypedArray(), 0)
    }

    override fun clearSearch() {
        dismissKeyboard()
        binding.toolbarSearch.text = null
        binding.toolbarSearch.clearFocus()
        binding.clearSearch.isVisible = false
        syncChrome()
    }

    override fun clearSelection() {
        setSelecting(false)
        conversationsAdapter.clearSelection()
    }

    override fun toggleSelectAll() = conversationsAdapter.toggleSelectAll()

    override fun themeChanged() = binding.recyclerView.scrapViews()

    override fun showBlockingDialog(conversations: List<Long>, block: Boolean) {
        blockingDialog.show(this, conversations, block)
    }

    override fun showDeleteDialog(conversations: List<Long>) {
        val anchor =
            pendingDelete
                ?.takeIf { (threadId, view) ->
                    conversations == listOf(threadId) && view.isAttachedToWindow && view.isShown
                }
                ?.second
        val bar = barDeleteAnchor?.takeIf { view -> view.isShown && conversations.isNotEmpty() }
        pendingDelete = null
        barDeleteAnchor = null
        if (anchor != null) {
            showDeletePopover(anchor, conversations)
            return
        }
        if (bar != null) {
            showDeletePopover(bar, conversations, above = true)
            return
        }

        val dialog =
            AlertDialog.Builder(this, R.style.AppThemeDialog_Destructive)
                .setTitle(R.string.dialog_delete_title)
                .setMessage(
                    resources.getQuantityString(
                        R.plurals.dialog_delete_message,
                        conversations.size,
                        conversations.size,
                    )
                )
                .setPositiveButton(R.string.button_delete) { _, _ ->
                    confirmDeleteIntent.onNext(conversations)
                }
                .setNegativeButton(R.string.button_cancel, null)
                .create()

        dialog.show()
    }

    override fun showRenameDialog(conversationName: String) =
        TextInputDialog(
                this,
                getString(R.string.main_menu_rename_conversation),
                getString(R.string.info_name),
                renameConversationIntent::onNext,
            )
            .setText(conversationName)
            .show()

    override fun showChangelog(changelog: ChangelogManager.CumulativeChangelog) =
        changelogDialog.show(changelog)

    override fun showArchivedSnackbar(countConversationsArchived: Int, isArchiving: Boolean) =
        Snackbar.make(
                binding.drawerLayout,
                if (isArchiving) {
                    resources.getQuantityString(
                        R.plurals.toast_archived,
                        countConversationsArchived,
                        countConversationsArchived,
                    )
                } else {
                    resources.getQuantityString(
                        R.plurals.toast_unarchived,
                        countConversationsArchived,
                        countConversationsArchived,
                    )
                },
                if (countConversationsArchived < 10) Snackbar.LENGTH_LONG
                else ARCHIVE_SNACKBAR_DURATION,
            )
            .let {
                it.setAnchorView(binding.inboxSnackbarAnchor)
                it.setAction(R.string.button_undo) { undoArchiveIntent.onNext(Unit) }
                it.setActionTextColor(colors.theme().theme)
                it.show()
            }

    override fun onOptionsItemSelected(item: MenuItem) =
        optionsItemIntent.onNext(item.itemId).let { true }

    override fun drawerToggled(opened: Boolean) {
        if (opened) {
            dismissKeyboard()
            if (!binding.drawer.inbox.isInTouchMode) binding.drawer.inbox.requestFocus()
        } else if (!binding.toolbarSearch.isInTouchMode) binding.toolbarSearch.requestFocus()
    }

    private fun applyWindowInsets() {
        val content = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = 0)
            navInset = bars.bottom
            if (activeImeAnimations == 0) placeBottomBar(ime.bottom)
            imeVisible = ime.bottom > 0
            syncImeBackdrop()
            insets
        }
        // Move the bottom bar with the keyboard frame by frame instead of jumping to its end
        ViewCompat.setWindowInsetsAnimationCallback(
            binding.root,
            object :
                WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onPrepare(animation: WindowInsetsAnimationCompat) {
                    if (animation.isIme()) activeImeAnimations++
                }

                override fun onProgress(
                    insets: WindowInsetsCompat,
                    running: List<WindowInsetsAnimationCompat>,
                ): WindowInsetsCompat {
                    if (running.any { it.isIme() }) {
                        placeBottomBar(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
                    }
                    return insets
                }

                override fun onEnd(animation: WindowInsetsAnimationCompat) {
                    if (!animation.isIme()) return
                    activeImeAnimations = (activeImeAnimations - 1).coerceAtLeast(0)
                    if (activeImeAnimations == 0) {
                        val ime =
                            ViewCompat.getRootWindowInsets(content)
                                ?.getInsets(WindowInsetsCompat.Type.ime())
                                ?.bottom ?: 0
                        placeBottomBar(ime)
                    }
                }
            },
        )
    }

    private fun WindowInsetsAnimationCompat.isIme(): Boolean =
        typeMask and WindowInsetsCompat.Type.ime() != 0

    private fun placeBottomBar(ime: Int) {
        val height = maxOf(ime, navInset)
        if (binding.navSpacer.layoutParams.height != height) {
            binding.navSpacer.updateLayoutParams { this.height = height }
        }
    }

    private fun restoreSelection(savedInstanceState: Bundle) {
        val ids = savedInstanceState.getLongArray(STATE_SELECTION) ?: LongArray(0)
        if (ids.isEmpty()) conversationsAdapter.clearSelection()
        else conversationsAdapter.restoreSelection(ids)
        setSelecting(savedInstanceState.getBoolean(STATE_SELECTING))
        if (savedInstanceState.getBoolean(STATE_EDITING_PINS)) setEditingPins(true)
    }

    private fun restoreView(savedInstanceState: Bundle) {
        savedInstanceState
            .getString(STATE_VIEW)
            ?.let { name -> MessageCategory.entries.firstOrNull { it.name == name } }
            ?.takeIf { category -> category != MessageCategory.ALL }
            ?.let(filterSelectedIntent::onNext)
        if (savedInstanceState.getBoolean(STATE_UNREAD)) unreadToggledIntent.onNext(Unit)
    }

    private fun viewLabel(category: MessageCategory): Int =
        when (category) {
            MessageCategory.ALL -> R.string.app_name
            MessageCategory.UNKNOWN -> R.string.inbox_view_unknown
            MessageCategory.ARCHIVED -> R.string.drawer_archived
        }

    private fun viewItem(category: MessageCategory): Int =
        when (category) {
            MessageCategory.ALL -> R.id.inbox_filter_all
            MessageCategory.UNKNOWN -> R.id.inbox_filter_unknown
            MessageCategory.ARCHIVED -> R.id.inbox_filter_archived
        }

    private fun emptyTitle(): Int =
        if (unreadOnly) R.string.inbox_empty_unread_title else R.string.inbox_empty_title

    private fun emptyText(): Int =
        when (activeFilter) {
            MessageCategory.ALL ->
                if (unreadOnly) R.string.inbox_unread_empty_text else R.string.inbox_empty_text

            MessageCategory.UNKNOWN ->
                if (unreadOnly) R.string.inbox_empty_unknown_unread_text
                else R.string.inbox_empty_unknown_text

            MessageCategory.ARCHIVED ->
                if (unreadOnly) R.string.inbox_empty_archived_unread_text
                else R.string.archived_empty_text
        }

    private fun readAction(): Int = if (markRead || selected == 0) R.id.read else R.id.unread

    private fun selectFilter(category: MessageCategory) {
        if (!filtersAvailable) return
        setSelecting(false)
        filterSelectedIntent.onNext(category)
    }

    private fun toggleUnread() {
        if (!filtersAvailable) return
        setSelecting(false)
        unreadToggledIntent.onNext(Unit)
    }

    private fun setSelecting(selecting: Boolean) {
        if (selecting) {
            pendingDelete = null
            itemTouchCallback.close(animate = false)
            setEditingPins(false)
        } else {
            barDeleteAnchor = null
        }
        conversationsAdapter.selecting = selecting
        syncChrome()
    }

    private fun setEditingPins(editing: Boolean) {
        if (editingPins == editing) return
        editingPins = editing
        if (editing) {
            filterMenu?.dismiss()
            itemTouchCallback.close(animate = false)
        }
        conversationsAdapter.editingPins = editing
        pinsAdapter.editing = editing
        syncChrome()
    }

    private fun syncEmptyView() {
        val lists = defaultSms && (page is Inbox || page is Archived)
        val loadingPins = (page as? Inbox)?.pins?.let { pins -> pins.isValid && !pins.isLoaded }
        val pinned = pinsAdapter.itemCount > 0 || loadingPins == true
        conversationsAdapter.emptyView = binding.inboxEmptyState.takeIf { lists && !pinned }
        if (lists && pinned) binding.inboxEmptyState.isVisible = false
    }

    private fun syncChrome() {
        val selection = selectionMode
        val search = !selection && searchActive
        val picked = selected > 0
        val pins = editingPins

        if (selection && binding.toolbarSearch.hasFocus()) dismissKeyboard()

        val editing = pins || selection
        binding.inboxEdit.visibility =
            when {
                !defaultSms -> View.GONE
                editing || (filtersAvailable && !search) -> View.VISIBLE
                else -> View.INVISIBLE
            }
        binding.inboxEditLabel.isGone = editing
        binding.inboxEditDone.isVisible = editing
        binding.inboxEdit.contentDescription = getString(R.string.inbox_done).takeIf { editing }
        binding.cVTopBar3.fadeVisible(!selection && !search && !pins, hidden = View.INVISIBLE)
        binding.inboxSelectAll.fadeVisible(selection)
        setTextIfChanged(
            binding.inboxSelectAllLabel,
            getString(
                if (picked && selected >= conversationsAdapter.itemCount) {
                    R.string.inbox_deselect_all
                } else {
                    R.string.main_menu_select_all
                }
            ),
        )

        val selectionTitle = getString(R.string.main_title_selected, selected).takeIf { picked }
        val label = if (filtersAvailable) viewLabel(activeFilter) else R.string.app_name
        setTextIfChanged(binding.inboxFilterTitle, selectionTitle ?: getString(label))
        setTextIfChanged(binding.messagesText, selectionTitle ?: getString(R.string.app_name))

        val subtitles =
            listOfNotNull(
                getString(R.string.main_filter_unread).takeIf { filtersAvailable && unreadOnly },
                getString(R.string.main_syncing).takeIf { syncing && defaultSms },
            )
        val subtitle =
            when (subtitles.size) {
                0 -> null
                1 -> subtitles[0]
                else -> getString(R.string.inbox_subtitle_pair, subtitles[0], subtitles[1])
            }
        listOf(binding.inboxFilterSubtitle, binding.inboxLargeSubtitle).forEach { view ->
            view.isVisible = subtitle != null
            subtitle?.let { setTextIfChanged(view, it) }
        }

        val drop = BOTTOM_SLIDE_DP.dpToPx(this).toFloat()
        binding.searchPill.fadeVisible(defaultSms && !selection && !pins, drop)
        binding.compose.fadeVisible(
            defaultSms && !selection && !pins && !search,
            drop,
            if (!defaultSms || selection || pins) View.GONE else View.INVISIBLE,
        )
        binding.searchClose.fadeVisible(defaultSms && search, drop)
        binding.snackbar.root.fadeVisible(
            permissionHint != null && defaultSms && !syncing && !selection && !search && !pins,
            drop,
        )
        syncImeBackdrop()

        val archived = page is Archived
        binding.inboxSelectionArchive.contentDescription =
            getString(if (archived) R.string.main_menu_unarchive else R.string.main_menu_archive)
        binding.inboxSelectionArchiveIcon.setImageResource(
            if (archived) R.drawable.inbox_action_unarchive else R.drawable.inbox_menu_archived
        )
        setTextIfChanged(
            binding.inboxSelectionReadLabel,
            getString(
                if (readAction() == R.id.read) R.string.main_menu_read
                else R.string.main_menu_unread
            ),
        )
        listOf<MaterialCardView>(
                binding.inboxSelectionRead,
                binding.inboxSelectionArchive,
                binding.inboxSelectionDelete,
                binding.inboxSelectionMore,
            )
            .forEach { control ->
                control.fadeVisible(selection, drop)
                control.isEnabled = picked
                control.getChildAt(0)?.alpha = if (picked) 1f else DISABLED_ALPHA
            }

        itemTouchCallback.swipeEnabled = defaultSms && !selection && !pins
        pinsAdapter.selecting = selection
        backCallback.isEnabled = defaultSms && (pins || selection || search || filtered)
        tintTopBar()
    }

    private fun syncImeBackdrop() {
        binding.inboxImeBackdrop.isVisible = imeVisible && !selectionMode && searchActive
    }

    private fun overRows(event: MotionEvent): Boolean {
        val x = event.rawX.toInt()
        val y = event.rawY.toInt()
        if (!screenRect(binding.recyclerView).contains(x, y)) return false
        val controls =
            listOf(binding.searchPill, binding.compose, binding.searchClose, binding.snackbar.root)
        return controls.none { control -> control.isShown && screenRect(control).contains(x, y) }
    }

    private fun screenRect(view: View): Rect {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }

    private fun windowRect(view: View): Rect {
        val location = IntArray(2)
        view.getLocationInWindow(location)
        return Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }

    private fun setTextIfChanged(view: TextView, text: CharSequence) {
        if (view.text.toString() != text.toString()) view.text = text
    }

    private fun tintTopBar() {
        val theme = colors.theme()
        val surface = getColorCompat(R.color.frost_surface)
        val stroke = getColorCompat(R.color.frost_stroke)
        val content = resolveThemeColor(android.R.attr.textColorPrimary)
        val accent = selectionMode || editingPins
        val fill = ColorUtils.setAlphaComponent(theme.theme, OPAQUE)
        val onAccent =
            if (ColorUtils.calculateContrast(Color.WHITE, fill) >= MIN_GLYPH_CONTRAST) Color.WHITE
            else Color.BLACK

        val menuGlyph = if (defaultSms) R.drawable.ic_filter else R.drawable.inbox_action_more
        if (binding.menuIcon.tag != menuGlyph) {
            binding.menuIcon.tag = menuGlyph
            binding.menuIcon.setImageResource(menuGlyph)
        }
        binding.cVTopBar3.setCardBackgroundColor(if (filtered) theme.theme else surface)
        binding.cVTopBar3.setStrokeColor(if (filtered) theme.theme else stroke)
        binding.menuIcon.setTint(if (filtered) onAccent else content)

        binding.inboxEdit.setCardBackgroundColor(if (accent) theme.theme else surface)
        binding.inboxEdit.setStrokeColor(if (accent) theme.theme else stroke)
        binding.inboxEditLabel.setTextColor(if (accent) onAccent else content)
        binding.inboxEditDone.setTint(onAccent)

        val states =
            listOfNotNull(
                getString(viewLabel(activeFilter)).takeIf { activeFilter != MessageCategory.ALL },
                getString(R.string.main_filter_unread).takeIf { unreadOnly },
            )
        ViewCompat.setStateDescription(
            binding.cVTopBar3,
            when {
                !filtered -> null
                states.size == 1 -> states[0]
                else -> getString(R.string.inbox_state_pair, states[0], states[1])
            },
        )
    }

    private fun capTextSize(view: TextView, maxSize: Int) {
        view.setTextSize(
            TypedValue.COMPLEX_UNIT_PX,
            min(view.textSize, resources.getDimension(maxSize)),
        )
    }

    private fun syncTopBar(): Boolean {
        val list = binding.recyclerView
        val header = binding.inboxLargeTitle
        if (!header.isLaidOut) return true

        val space = if (largeTitle) header.height else 0
        if (list.paddingTop != space) {
            val atTop = !list.canScrollVertically(-1)
            list.updatePadding(top = space)
            binding.inboxEmptyState.updatePadding(top = space)
            if (atTop) list.scrollToPosition(0)
            return false
        }

        val gap = resources.getDimensionPixelSize(R.dimen.inbox_bottom_bar_gap)
        val bottomSpace = (list.bottom - binding.inboxSnackbarAnchor.top).coerceAtLeast(0) + gap
        if (activeImeAnimations == 0 && list.paddingBottom != bottomSpace) {
            list.updatePadding(bottom = bottomSpace)
            return false
        }

        if (fitTopBarTitle()) return false

        val conversations = list.adapter === inboxAdapter
        val loadedEmpty =
            conversationsAdapter.data?.let { it.isValid && it.isLoaded && it.isEmpty() } == true
        if (conversations && loadedEmpty && conversationsAdapter.selecting) {
            setSelecting(false)
            return false
        }

        val rows = list.isVisible && (list.adapter?.itemCount ?: 0) > 0
        val editEnabled = selectionMode || editingPins || (conversations && rows)
        if (binding.inboxEdit.isEnabled != editEnabled) {
            binding.inboxEdit.isEnabled = editEnabled
            binding.inboxEditLabel.alpha = if (editEnabled) 1f else DISABLED_ALPHA
        }
        binding.inboxTitleDivider.isInvisible = !rows

        val offset = largeTitleOffset(space)
        val collapsed = offset >= space
        header.translationY = -offset.toFloat()
        header.alpha = if (collapsed) 0f else 1f
        header.importantForAccessibility = accessibilityOf(!collapsed)

        val showTitle = collapsed && topBarTitleEnabled && page !is Searching
        if (showTitle != topBarTitleShown) {
            topBarTitleShown = showTitle
            fade(binding.inboxTopBarTitle, showTitle)
            binding.inboxTopBarTitle.importantForAccessibility = accessibilityOf(showTitle)
        }

        val showDivider =
            if (largeTitle) collapsed else list.isVisible && list.canScrollVertically(-1)
        if (showDivider != topBarDividerShown) {
            topBarDividerShown = showDivider
            fade(binding.inboxTopBarDivider, showDivider)
        }

        topBarSynced = true
        return true
    }

    private fun largeTitleOffset(space: Int): Int {
        val list = binding.recyclerView
        val layoutManager = list.layoutManager
        val first = layoutManager?.findViewByPosition(0)
        return when {
            !list.isVisible || layoutManager == null || layoutManager.childCount == 0 -> 0
            first == null -> space
            else -> (space - layoutManager.getDecoratedTop(first)).coerceIn(0, space)
        }
    }

    private fun snapLargeTitle() {
        val list = binding.recyclerView
        if (!largeTitle || list.adapter !== inboxAdapter) return
        val space = binding.inboxLargeTitle.height
        if (space == 0 || list.paddingTop != space) return
        val offset = largeTitleOffset(space)
        if (offset <= 0 || offset >= space) return
        val collapse = offset >= space / 2 && list.canScrollVertically(1)
        list.smoothScrollBy(0, if (collapse) space - offset else -offset)
    }

    private fun fitTopBarTitle(): Boolean {
        val width = binding.inboxContent.width
        if (width == 0) return false

        val rtl = binding.inboxContent.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val startReach =
            binding.inboxEdit
                .takeIf { it.visibility != View.GONE }
                ?.let { if (rtl) width - it.left else it.right } ?: 0
        val endReach =
            listOf(binding.cVTopBar3, binding.inboxSelectAll)
                .filter { it.visibility != View.GONE }
                .maxOfOrNull { if (rtl) it.right else width - it.left } ?: 0
        val margin =
            max(startReach, endReach) +
                resources.getDimensionPixelSize(R.dimen.inbox_top_bar_title_gap)

        val params = binding.inboxTopBarTitle.layoutParams as ViewGroup.MarginLayoutParams
        if (params.marginStart == margin && params.marginEnd == margin) return false
        binding.inboxTopBarTitle.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            marginStart = margin
            marginEnd = margin
        }
        return true
    }

    private fun accessibilityOf(shown: Boolean): Int =
        if (shown) View.IMPORTANT_FOR_ACCESSIBILITY_YES
        else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

    private fun fade(view: View, show: Boolean) {
        val alpha = if (show) 1f else 0f
        view.animate().cancel()
        if (topBarSynced) view.animate().alpha(alpha).setDuration(150L).start()
        else view.alpha = alpha
    }

    private fun showEditMenu() {
        val entries = PopupMenu(this, binding.inboxEdit).menu
        val hasConversations = conversationsAdapter.itemCount > 0

        entries
            .add(
                Menu.NONE,
                R.id.inbox_menu_select_conversations,
                0,
                R.string.inbox_select_conversations,
            )
            .setIcon(R.drawable.inbox_menu_select)
            .apply { isEnabled = hasConversations }
        entries
            .add(Menu.NONE, R.id.select_all, 1, R.string.main_menu_select_all)
            .setIcon(R.drawable.inbox_menu_select_all)
            .apply { isEnabled = hasConversations }
        if (pinsView) {
            entries
                .add(Menu.NONE, R.id.inbox_menu_edit_pins, 2, R.string.inbox_edit_pins)
                .setIcon(R.drawable.inbox_menu_pin)
                .apply { isEnabled = hasConversations || pinsAdapter.itemCount > 0 }
        }

        showFrostMenu(binding.inboxEdit, entries, Gravity.START, overlap = true) { itemId ->
            when (itemId) {
                R.id.inbox_menu_edit_pins -> setEditingPins(true)
                else -> {
                    setSelecting(true)
                    if (itemId == R.id.select_all) optionsItemIntent.onNext(R.id.select_all)
                }
            }
        }
    }

    private fun showPinMenu(anchor: View, conversation: Conversation) {
        if (selectionMode || editingPins) return
        val threadId = conversation.id
        val muted = !prefs.notifications(threadId).get()
        val actions =
            listOf(
                RowAction.UNPIN,
                if (conversation.unread) RowAction.READ else RowAction.UNREAD,
                if (muted) RowAction.UNMUTE else RowAction.MUTE,
                RowAction.DELETE,
            )
        val entries = PopupMenu(this, anchor).menu
        actions.forEachIndexed { order, action ->
            val group = if (action.destructive) PIN_MENU_DESTRUCTIVE else PIN_MENU_ACTIONS
            entries.add(group, pinMenuId(action), order, action.label).setIcon(action.icon)
        }

        showFrostMenu(
            anchor,
            entries,
            menuGravity(anchor),
            overlap = false,
            destructiveId = pinMenuId(RowAction.DELETE),
            yOffset = 0,
        ) { itemId ->
            actions
                .firstOrNull { action -> pinMenuId(action) == itemId }
                ?.let { action -> onRowAction(anchor, threadId, action) }
        }
    }

    private fun pinMenuId(action: RowAction): Int = Menu.FIRST + action.ordinal

    private fun menuGravity(anchor: View): Int {
        val root = windowRect(binding.root)
        val target = windowRect(anchor)
        val leftHalf = target.centerX() < root.left + root.width() / 2
        val rtl = binding.root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        return if (leftHalf != rtl) Gravity.START else Gravity.END
    }

    private fun onRowAction(anchor: View, threadId: Long, action: RowAction) {
        if (action == RowAction.DELETE) {
            pendingDelete = threadId to anchor
        } else {
            pendingDelete = null
            itemTouchCallback.close()
        }
        swipeConversationIntent.onNext(threadId to action)
    }

    private fun showDeletePopover(anchor: View, conversations: List<Long>, above: Boolean = false) {
        if (isFinishing || isDestroyed || !binding.root.isAttachedToWindow) return
        if (binding.root.width <= 0 || binding.root.height <= 0) return
        filterMenu?.dismiss()

        val content = InboxDeletePopoverBinding.inflate(layoutInflater)
        val popup = MotionPopupWindow(content.root, 0, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        var deleted = false
        content.inboxDeleteMessage.text =
            resources.getQuantityString(
                R.plurals.dialog_delete_message,
                conversations.size,
                conversations.size,
            )
        content.inboxDeleteConfirm.setOnClickListener {
            deleted = true
            popup.dismiss()
            confirmDeleteIntent.onNext(conversations)
        }

        val margin = resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_margin)
        val gap = resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_offset)
        val maxWidth = (binding.root.width - 2 * margin).coerceAtLeast(1)
        val width =
            resources
                .getDimensionPixelSize(R.dimen.inbox_delete_popover_width)
                .coerceAtMost(maxWidth)
                .coerceAtLeast(1)
        content.root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val height = content.root.measuredHeight

        val root = windowRect(binding.root)
        val target = windowRect(anchor)
        val top = windowRect(binding.inboxTopBar).bottom + gap
        val stack = windowRect(binding.inboxSnackbarAnchor).bottom - gap
        val bottom = if (stack - top >= height) stack else windowRect(binding.navSpacer).top - gap
        val confirm = content.inboxDeleteConfirm
        val confirmMargin = (confirm.layoutParams as ViewGroup.MarginLayoutParams).topMargin
        val confirmCentre =
            (content.root.getChildAt(0)?.paddingTop ?: content.root.paddingTop) +
                content.inboxDeleteMessage.measuredHeight +
                confirmMargin +
                confirm.measuredHeight / 2
        val wanted = if (above) target.top - gap - height else target.centerY() - confirmCentre
        val room = bottom - top
        val y = if (room < height) top else wanted.coerceIn(top, bottom - height)

        val rtl = binding.root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val alignLeft = (menuGravity(anchor) == Gravity.START) != rtl
        val wantedX = if (alignLeft) target.left else target.right - width
        val minX = root.left + margin
        val x = wantedX.coerceIn(minX, (root.right - margin - width).coerceAtLeast(minX))

        content.root.clipToOutline = true
        popup.width = width
        popup.height = if (room in 1 until height) room else height
        popup.elevation = resources.getDimension(R.dimen.inbox_filter_menu_elevation)
        popup.isOutsideTouchable = true
        popup.setOnDismissListener {
            filterMenu = null
            if (!deleted) itemTouchCallback.close()
        }
        filterMenu = popup
        val from = IntArray(2).also(anchor::getLocationOnScreen)
        popup.origin = PointF(from[0] + anchor.width / 2f, from[1] + anchor.height / 2f)
        popup.showAtLocation(binding.root, Gravity.TOP or Gravity.LEFT, x, y)
    }

    private fun showSelectionMenu() {
        val anchor = binding.inboxSelectionMore
        val entries = PopupMenu(this, anchor).menu
        menuInflater.inflate(R.menu.main, entries)

        val picked = selected
        val barRead = readAction()
        val pinnedCount =
            io.realm.Realm.getDefaultInstance().use { realm ->
                realm
                    .where(Conversation::class.java)
                    .equalTo("pinned", true)
                    .equalTo("blocked", false)
                    .equalTo("archived", false)
                    .count()
                    .toInt()
            }
        val pinRoom = pinnedCount + picked <= InboxPinsAdapter.MAX_PINS
        entries.setGroupVisible(R.id.inbox_selection_bar_group, false)
        entries.findItem(R.id.add)?.isVisible = addContact && picked != 0
        entries.findItem(R.id.pin)?.isVisible = markPinned && picked != 0 && pinRoom
        entries.findItem(R.id.unpin)?.isVisible = !markPinned && picked != 0
        entries.findItem(R.id.read)?.isVisible = picked > 1 && barRead != R.id.read && markRead
        entries.findItem(R.id.unread)?.isVisible =
            picked > 1 && barRead != R.id.unread && markUnread
        entries.findItem(R.id.block)?.isVisible = picked != 0
        entries.findItem(R.id.rename)?.isVisible = picked == 1

        showFrostMenu(
            anchor,
            entries,
            Gravity.END,
            overlap = false,
            onClick = optionsItemIntent::onNext,
        )
    }

    private fun showDrawerMenu() {
        val entries = PopupMenu(this, binding.cVTopBar3).menu
        menuInflater.inflate(R.menu.drawer_menu, entries)
        entries.setGroupVisible(R.id.inbox_filter_group, filtersAvailable)
        entries.setGroupVisible(R.id.inbox_unread_group, filtersAvailable)
        entries.findItem(viewItem(activeFilter))?.isChecked = true
        entries.findItem(R.id.inbox_filter_unread)?.isChecked = unreadOnly

        showFrostMenu(
            binding.cVTopBar3,
            entries,
            Gravity.END,
            overlap = true,
            onClick = ::onFilterMenuItem,
        )
    }

    private fun showFrostMenu(
        anchor: View,
        entries: Menu,
        gravity: Int,
        overlap: Boolean,
        destructiveId: Int = View.NO_ID,
        yOffset: Int? = null,
        onClick: (Int) -> Unit,
    ) {
        if (isFinishing || isDestroyed || !binding.root.isAttachedToWindow) return
        if (binding.root.width <= 0 || binding.root.height <= 0) return
        filterMenu?.dismiss()
        itemTouchCallback.close()
        dismissKeyboard()
        binding.toolbarSearch.clearFocus()

        val content = InboxFilterMenuBinding.inflate(layoutInflater)
        val rows = content.inboxFilterRows
        val popup = MotionPopupWindow(content.root, 0, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        popup.rows = rows
        val items = entries.children.filter { it.isVisible }.toList()
        val hasChecks = items.any { it.isCheckable }
        val shownAt = SystemClock.uptimeMillis()
        var group: Int? = null

        items.forEach { item ->
            if (group != null && group != item.groupId) {
                layoutInflater.inflate(R.layout.inbox_filter_menu_divider, rows)
            }
            group = item.groupId

            if (item.itemId == R.id.inbox_filter_label) {
                val label = InboxFilterMenuLabelBinding.inflate(layoutInflater, rows, true)
                label.root.text = item.title
                ViewCompat.setAccessibilityHeading(label.root, true)
                return@forEach
            }

            val row = InboxFilterMenuItemBinding.inflate(layoutInflater, rows, true)
            row.inboxFilterIcon.setImageDrawable(item.icon)
            row.inboxFilterLabel.text = item.title
            if (hasChecks) {
                row.inboxFilterCheck.isInvisible = !item.isChecked
            } else {
                row.inboxFilterCheck.isGone = true
                row.inboxFilterIcon.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    marginStart = 0
                }
            }
            if (item.isCheckable) describeChecked(row.root, item)
            if (item.itemId == destructiveId) {
                val error = resolveThemeColor(R.attr.colorError)
                row.inboxFilterIcon.setTint(error)
                row.inboxFilterLabel.setTextColor(error)
            }
            if (!item.isEnabled) {
                row.root.isEnabled = false
                row.root.alpha = DISABLED_ALPHA
                return@forEach
            }
            row.root.setOnClickListener {
                if (overlap) {
                    val elapsed = SystemClock.uptimeMillis() - shownAt
                    if (elapsed < ViewConfiguration.getDoubleTapTimeout()) return@setOnClickListener
                }
                popup.dismiss()
                onClick(item.itemId)
            }
        }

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

        val gap = resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_offset)
        val offset = yOffset ?: if (overlap) 0 else -gap
        content.root.clipToOutline = true
        PopupWindowCompat.setOverlapAnchor(popup, overlap)
        val availableHeight = (popup.getMaxAvailableHeight(anchor, offset) - margin).coerceAtLeast(1)
        popup.width = width
        popup.height = min(content.root.measuredHeight, availableHeight).coerceAtLeast(1)
        popup.elevation = resources.getDimension(R.dimen.inbox_filter_menu_elevation)
        popup.isOutsideTouchable = true
        popup.setOnDismissListener {
            filterMenu = null
            anchor.alpha = 1f
        }
        filterMenu = popup
        if (overlap) anchor.alpha = 0f
        popup.showAsDropDown(anchor, 0, offset, gravity)
    }

    private fun describeChecked(row: View, item: MenuItem) {
        val role =
            if (item.groupId == R.id.inbox_filter_group) RadioButton::class.java
            else CheckBox::class.java
        val state =
            if (item.isChecked) AccessibilityNodeInfo.CHECKED_STATE_TRUE
            else AccessibilityNodeInfo.CHECKED_STATE_FALSE

        ViewCompat.setAccessibilityDelegate(
            row,
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = role.name
                    info.isCheckable = true
                    info.checked = state
                }
            },
        )
    }

    private fun onFilterMenuItem(itemId: Int) {
        when (itemId) {
            R.id.inbox_filter_all -> selectFilter(MessageCategory.ALL)
            R.id.inbox_filter_unknown -> selectFilter(MessageCategory.UNKNOWN)
            R.id.inbox_filter_archived -> selectFilter(MessageCategory.ARCHIVED)
            R.id.inbox_filter_unread -> toggleUnread()
            R.id.menu_scheduled -> backPressedSubject.onNext(NavItem.SCHEDULED)
            R.id.menu_backup -> backPressedSubject.onNext(NavItem.BACKUP)
            R.id.menu_blocking -> backPressedSubject.onNext(NavItem.BLOCKING)
            R.id.menu_settings -> backPressedSubject.onNext(NavItem.SETTINGS)

        //                R.id.menu_invite -> {
        //                    backPressedSubject.onNext(NavItem.INVITE)
        //                    true
        //                }
        }
    }

    private class TouchTargets(
        host: View,
        private val extra: Int,
        private val targets: List<View>,
    ) : TouchDelegate(Rect(), host) {
        private val bounds = Rect()
        private var delegate: TouchDelegate? = null

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                delegate =
                    targets
                        .firstOrNull { target ->
                            target.isShown && target.isEnabled && hits(target, event)
                        }
                        ?.let { target -> TouchDelegate(Rect(bounds), target) }
            }
            val current = delegate ?: return false
            val handled = current.onTouchEvent(event)
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                delegate = null
            }
            return handled
        }

        private fun hits(target: View, event: MotionEvent): Boolean {
            target.getHitRect(bounds)
            bounds.inset(-extra, -extra)
            return bounds.contains(event.x.toInt(), event.y.toInt())
        }
    }

    private enum class PermissionHint(@StringRes val message: Int, val key: String?) {
        SMS(R.string.main_permission_sms, null),
        CONTACTS(R.string.main_permission_contacts, "contacts"),
        NOTIFICATIONS(R.string.main_permission_notifications, "notifications"),
    }

    private companion object {
        const val STATE_SELECTION = "inbox_selection"
        const val STATE_SELECTING = "inbox_selecting"
        const val STATE_EDITING_PINS = "inbox_editing_pins"
        const val STATE_VIEW = "inbox_view"
        const val STATE_UNREAD = "inbox_unread"
        const val DISABLED_ALPHA = 0.38f
        const val OPAQUE = 0xFF
        const val MIN_GLYPH_CONTRAST = 3.0
        const val ARCHIVE_SNACKBAR_DURATION = 8000
        const val QUERY_PREVIEW_LENGTH = 40
        const val PIN_MENU_ACTIONS = 1
        const val PIN_MENU_DESTRUCTIVE = 2
    }
}
