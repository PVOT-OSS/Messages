/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.main

import androidx.lifecycle.viewModelScope
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import io.reactivex.Completable
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.rxkotlin.plusAssign
import io.reactivex.schedulers.Schedulers
import io.realm.Realm
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.launch
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.base.QkViewModel
import org.prauga.messages.extensions.mapNotNull
import org.prauga.messages.feature.main.ConversationFilterType.ALL
import org.prauga.messages.feature.main.ConversationFilterType.UNREAD
import org.prauga.messages.interactor.DeleteConversations
import org.prauga.messages.interactor.DownloadPendingMms
import org.prauga.messages.interactor.MarkAllSeen
import org.prauga.messages.interactor.MarkArchived
import org.prauga.messages.interactor.MarkPinned
import org.prauga.messages.interactor.MarkRead
import org.prauga.messages.interactor.MarkUnarchived
import org.prauga.messages.interactor.MarkUnpinned
import org.prauga.messages.interactor.MarkUnread
import org.prauga.messages.interactor.MigratePreferences
import org.prauga.messages.interactor.SpeakThreads
import org.prauga.messages.interactor.SyncContacts
import org.prauga.messages.interactor.SyncMessages
import org.prauga.messages.listener.ContactAddedListener
import org.prauga.messages.manager.BillingManager
import org.prauga.messages.manager.ChangelogManager
import org.prauga.messages.manager.PermissionManager
import org.prauga.messages.manager.RatingManager
import org.prauga.messages.model.SearchItem
import org.prauga.messages.model.SyncLog
import org.prauga.messages.repository.ConversationRepository
import org.prauga.messages.repository.EmojiReactionRepository
import org.prauga.messages.repository.MessageRepository
import org.prauga.messages.repository.SyncRepository
import org.prauga.messages.util.Preferences
import timber.log.Timber

class MainViewModel
@Inject
constructor(
    billingManager: BillingManager,
    contactAddedListener: ContactAddedListener,
    downloadPendingMms: DownloadPendingMms,
    markAllSeen: MarkAllSeen,
    migratePreferences: MigratePreferences,
    syncRepository: SyncRepository,
    private val changelogManager: ChangelogManager,
    private val conversationRepo: ConversationRepository,
    private val messageRepo: MessageRepository,
    private val deleteConversations: DeleteConversations,
    private val markArchived: MarkArchived,
    private val markPinned: MarkPinned,
    private val markRead: MarkRead,
    private val markUnarchived: MarkUnarchived,
    private val markUnpinned: MarkUnpinned,
    private val markUnread: MarkUnread,
    private val speakThreads: SpeakThreads,
    private val navigator: Navigator,
    private val permissionManager: PermissionManager,
    private val prefs: Preferences,
    private val ratingManager: RatingManager,
    private val reactions: EmojiReactionRepository,
    private val syncContacts: SyncContacts,
    private val syncMessages: SyncMessages,
) :
    QkViewModel<MainView, MainState>(
        MainState(
            page =
                Inbox(
                    data =
                        conversationRepo.getConversations(prefs.unreadAtTop.get(), pinned = false),
                    pins = conversationRepo.getConversations(prefs.unreadAtTop.get(), pinned = true),
                ),
            currentFilter = ALL,
            activeChip = MessageCategory.ALL,
        )
    ) {
    private var lastArchivedThreadIds = listOf<Long>(0)
    private var lastUnarchived = false

    private fun pinsShown(category: MessageCategory, filter: ConversationFilterType) =
        category == MessageCategory.ALL && filter == ALL

    private fun savableNumber(address: String): Boolean =
        address.any(Char::isDigit) && address.none(Char::isLetter) && '@' !in address

    private fun conversationData(category: MessageCategory, filter: ConversationFilterType) =
        conversationRepo.getConversations(
            prefs.unreadAtTop.get(),
            archived = category == MessageCategory.ARCHIVED,
            onlyUnread = filter == UNREAD,
            onlyUnknownSenders = category == MessageCategory.UNKNOWN,
            pinned = false.takeIf { pinsShown(category, filter) },
        )

    private fun pinnedData(category: MessageCategory, filter: ConversationFilterType) =
        if (pinsShown(category, filter)) {
            conversationRepo.getConversations(prefs.unreadAtTop.get(), pinned = true)
        } else {
            null
        }

    private fun MainState.showing(category: MessageCategory, filter: ConversationFilterType) =
        copy(
            activeChip = category,
            currentFilter = filter,
            page =
                when (category) {
                    MessageCategory.ARCHIVED -> Archived(data = conversationData(category, filter))
                    else ->
                        Inbox(
                            data = conversationData(category, filter),
                            pins = pinnedData(category, filter),
                        )
                },
        )

    init {
        disposables += deleteConversations
        disposables += downloadPendingMms
        disposables += markAllSeen
        disposables += markArchived
        disposables += markPinned
        disposables += markRead
        disposables += markUnarchived
        disposables += markUnpinned
        disposables += markUnread
        disposables += migratePreferences
        disposables += speakThreads
        disposables += syncContacts
        disposables += syncMessages

        // Show the syncing UI
        disposables +=
            syncRepository.syncProgress
                .sample(16, TimeUnit.MILLISECONDS)
                .distinctUntilChanged()
                .subscribe { syncing -> newState { copy(syncing = syncing) } }

        // Update the upgraded status
        disposables +=
            billingManager.upgradeStatus.subscribe { upgraded ->
                newState { copy(upgraded = upgraded) }
            }

        // Show the rating UI
        disposables +=
            ratingManager.shouldShowRating.subscribe { show ->
                newState { copy(showRating = show) }
            }

        // Migrate the preferences from 2.7.3
        migratePreferences.execute(Unit)

        // If we have all permissions and we've never run a sync, run a sync. This will be the case
        // when upgrading from 2.7.3, or if the app's data was cleared
        val lastSync =
            Realm.getDefaultInstance().use { realm ->
                realm.where(SyncLog::class.java)?.max("date") ?: 0
            }
        if (
            lastSync == 0 &&
                permissionManager.isDefaultSms() &&
                permissionManager.hasReadSms() &&
                permissionManager.hasContacts()
        ) {
            syncMessages.execute(Unit)
        }

        // This is only used when we update to a version that newly supports emoji reactions
        disposables +=
            Completable.fromAction { reactions.reparseIfNeeded() }
                .subscribeOn(Schedulers.io())
                .subscribe({}, Timber::w)

        // Sync contacts when we detect a change
        if (permissionManager.hasContacts()) {
            disposables +=
                contactAddedListener
                    .listen()
                    .debounce(1, TimeUnit.SECONDS)
                    .subscribeOn(Schedulers.io())
                    .subscribe { syncContacts.execute(Unit) }
        }

        ratingManager.addSession()
        markAllSeen.execute(Unit)

        downloadPendingMms.execute(Unit)
    }

    override fun bindView(view: MainView) {
        super.bindView(view)

        when {
            !permissionManager.isDefaultSms() -> view.requestDefaultSms()
            !permissionManager.hasReadSms() || !permissionManager.hasContacts() ->
                view.requestPermissions()
        }

        // when unreadAtTop preference changes, reload the model view data to refresh view
        prefs.unreadAtTop
            .asObservable()
            .skip(1)
            .debounce(400, TimeUnit.MILLISECONDS)
            .observeOn(AndroidSchedulers.mainThread())
            .withLatestFrom(state) { _, state ->
                if (state.page is Inbox || state.page is Archived)
                    newState { showing(activeChip, currentFilter) }
            }
            .autoDispose(view.scope())
            .subscribe()

        view.activityResumedIntent
            .filter { resumed -> resumed }
            .observeOn(Schedulers.io())
            .map { permissionManager.isDefaultSms() }
            .distinctUntilChanged()
            .skip(1) // Skip initial state
            .filter { it } // Only when becoming default (true)
            .observeOn(AndroidSchedulers.mainThread())
            .autoDispose(view.scope())
            .subscribe { view.restartActivity() }

        // Update state on every resume
        view.activityResumedIntent
            .filter { resumed -> resumed }
            .observeOn(Schedulers.io())
            .map { permissionManager.isDefaultSms() }
            .observeOn(AndroidSchedulers.mainThread())
            .autoDispose(view.scope())
            .subscribe { defaultSms -> newState { copy(defaultSms = defaultSms) } }

        // If the SMS Permission state changes, reflect it in the State
        view.activityResumedIntent
            .filter { resumed -> resumed }
            .observeOn(Schedulers.io())
            .map { permissionManager.hasReadSms() }
            .distinctUntilChanged()
            .doOnNext { smsPermission -> newState { copy(smsPermission = smsPermission) } }
            .autoDispose(view.scope())
            .subscribe()

        // If the Contacts Permission state changes, reflect it in the State
        view.activityResumedIntent
            .filter { resumed -> resumed }
            .observeOn(Schedulers.io())
            .map { permissionManager.hasContacts() }
            .distinctUntilChanged()
            .doOnNext { contactPermission ->
                newState { copy(contactPermission = contactPermission) }
            }
            .autoDispose(view.scope())
            .subscribe()

        // If the Notifications Permission state changes, reflect it in the State
        view.activityResumedIntent
            .filter { resumed -> resumed }
            .observeOn(Schedulers.io())
            .map { permissionManager.hasNotifications() }
            .distinctUntilChanged()
            .doOnNext { notificationPermission ->
                newState { copy(notificationPermission = notificationPermission) }
            }
            .autoDispose(view.scope())
            .subscribe()

        // If we go from not having all SMS permissions to having them, sync messages
        view.activityResumedIntent
            .filter { resumed -> resumed }
            .observeOn(Schedulers.io())
            .map {
                permissionManager.isDefaultSms() &&
                    permissionManager.hasReadSms() &&
                    permissionManager.hasContacts()
            }
            .distinctUntilChanged()
            .skip(1)
            .filter { hasAllPermissions -> hasAllPermissions }
            .autoDispose(view.scope())
            .subscribe { syncMessages.execute(Unit) }

        // Launch screen from intent
        view.onNewIntentIntent.autoDispose(view.scope()).subscribe { intent ->
            when (intent.getStringExtra("screen")) {
                "compose" -> navigator.showConversation(intent.getLongExtra("threadId", 0))
                "blocking" -> navigator.showBlockedConversations()
            }
        }

        // Show changelog
        if (changelogManager.didUpdate()) {
            if (Locale.getDefault().language.startsWith("en")) {
                viewModelScope.launch {
                    val changelog = changelogManager.getChangelog()
                    changelogManager.markChangelogSeen()
                    view.showChangelog(changelog)
                }
            } else {
                changelogManager.markChangelogSeen()
            }
        } else {
            changelogManager.markChangelogSeen()
        }

        view.changelogMoreIntent.autoDispose(view.scope()).subscribe { navigator.showChangelog() }

        view.queryChangedIntent
            .debounce { query ->
                if (query.isBlank()) Observable.empty()
                else Observable.timer(200, TimeUnit.MILLISECONDS)
            }
            .map { query -> query.trim() }
            .observeOn(AndroidSchedulers.mainThread())
            .withLatestFrom(state) { query, state -> Pair(query, state) }
            .switchMap { (query, currentState) ->
                if (query.isEmpty()) {
                    if (currentState.page is Searching) {
                        newState { showing(activeChip, currentFilter) }
                    }
                    Observable.empty<Pair<String, List<SearchItem>>>()
                } else {
                    newState {
                        val page = (page as? Searching) ?: Searching()
                        copy(page = page.copy(loading = true))
                    }
                    Observable.fromCallable {
                            Pair(
                                query.toString(),
                                conversationRepo.searchConversationsGrouped(query),
                            )
                        }
                        .onErrorReturn { error ->
                            Timber.w(error)
                            Pair(query.toString(), emptyList())
                        }
                        .subscribeOn(Schedulers.io())
                }
            }
            .observeOn(AndroidSchedulers.mainThread())
            .autoDispose(view.scope())
            .subscribe { (query, data) ->
                newState { copy(page = Searching(loading = false, data = data, query = query)) }
            }

        view.filterSelectedIntent
            .withLatestFrom(state) { chip, state -> Pair(chip, state.activeChip) }
            .filter { (chip, activeChip) -> chip != activeChip }
            .map { (chip, _) -> chip }
            .autoDispose(view.scope())
            .subscribe { chip -> newState { showing(chip, currentFilter) } }

        view.unreadToggledIntent.autoDispose(view.scope()).subscribe {
            newState { showing(activeChip, if (currentFilter == UNREAD) ALL else UNREAD) }
        }

        view.activityResumedIntent
            .filter { resumed -> !resumed }
            .switchMap {
                // Take until the activity is resumed
                prefs.keyChanges
                    .filter { key -> key.contains("theme") }
                    .map { true }
                    .doOnNext { view.themeChanged() }
                    .takeUntil(view.activityResumedIntent.filter { resumed -> resumed })
            }
            .autoDispose(view.scope())
            .subscribe()

        view.composeIntent.autoDispose(view.scope()).subscribe { navigator.showCompose() }

        view.homeIntent
            .withLatestFrom(state) { _, state ->
                when {
                    state.page is Searching -> view.clearSearch()
                    state.page is Inbox && state.page.selected > 0 -> view.clearSelection()
                    state.page is Archived && state.page.selected > 0 -> view.clearSelection()

                    else -> Unit
                }
            }
            .autoDispose(view.scope())
            .subscribe()

        view.drawerToggledIntent
            .doOnNext {
                newState { copy(drawerOpen = it) }
                view.drawerToggled(it)
            }
            .autoDispose(view.scope())
            .subscribe { open -> newState { copy(drawerOpen = open) } }

        view.navigationIntent
            .withLatestFrom(state) { drawerItem, state ->
                newState { copy(drawerOpen = false) }
                when (drawerItem) {
                    NavItem.BACK ->
                        when {
                            state.drawerOpen -> Unit
                            state.page is Searching -> view.clearSearch()
                            state.page is Inbox && state.page.selected > 0 -> view.clearSelection()
                            state.page is Archived && state.page.selected > 0 ->
                                view.clearSelection()
                            state.page !is Inbox ||
                                state.activeChip != MessageCategory.ALL ||
                                state.currentFilter == UNREAD ->
                                newState { showing(MessageCategory.ALL, ALL) }

                            else -> Unit
                        }

                    NavItem.BACKUP -> navigator.showBackup()
                    NavItem.SCHEDULED -> navigator.showScheduled(null)
                    NavItem.BLOCKING -> navigator.showBlockedConversations()
                    NavItem.SETTINGS -> navigator.showSettings()
                    //                        NavItem.PLUS ->
                    // navigator.showQksmsPlusActivity("main_menu")
                    //                        NavItem.HELP -> navigator.showSupport()
                    NavItem.INVITE -> navigator.showInvite()
                    else -> Unit
                }
                drawerItem
            }
            .distinctUntilChanged()
            .doOnNext { drawerItem ->
                when (drawerItem) {
                    NavItem.INBOX -> newState { showing(MessageCategory.ALL, currentFilter) }

                    NavItem.ARCHIVED ->
                        newState { showing(MessageCategory.ARCHIVED, currentFilter) }

                    else -> Unit
                }
            }
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.select_all }
            .autoDispose(view.scope())
            .subscribe { view.toggleSelectAll() }

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.archive }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversations ->
                lastArchivedThreadIds = conversations.toList()
                lastUnarchived = false
                markArchived.execute(lastArchivedThreadIds)
                view.clearSelection()
                view.showArchivedSnackbar(lastArchivedThreadIds.count(), true)
            }
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.unarchive }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversations ->
                val count = conversations.count()
                lastArchivedThreadIds = conversations.toList()
                lastUnarchived = true
                markUnarchived.execute(lastArchivedThreadIds)
                view.clearSelection()
                view.showArchivedSnackbar(count, false)
            }
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.delete }
            .filter { permissionManager.isDefaultSms().also { if (!it) view.requestDefaultSms() } }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversations ->
                view.showDeleteDialog(conversations)
            }
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.add }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversations -> conversations }
            .doOnNext { view.clearSelection() }
            .filter { conversations -> conversations.size == 1 }
            .map { conversations -> conversations.first() }
            .mapNotNull(conversationRepo::getConversation)
            .map { conversation -> conversation.recipients }
            .mapNotNull { recipients -> recipients[0]?.address?.takeIf { recipients.size == 1 } }
            .doOnNext(navigator::addContact)
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.pin }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversations ->
                markPinned.execute(conversations.toList())
                view.clearSelection()
            }
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.unpin }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversations ->
                markUnpinned.execute(conversations.toList())
                view.clearSelection()
            }
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.read }
            .filter { permissionManager.isDefaultSms().also { if (!it) view.requestDefaultSms() } }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversations ->
                markRead.execute(conversations.toList())
                view.clearSelection()
            }
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.unread }
            .filter { permissionManager.isDefaultSms().also { if (!it) view.requestDefaultSms() } }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversations ->
                markUnread.execute(conversations.toList())
                view.clearSelection()
            }
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.block }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversations ->
                view.showBlockingDialog(conversations.toList(), true)
                view.clearSelection()
            }
            .autoDispose(view.scope())
            .subscribe()

        view.optionsItemIntent
            .filter { itemId -> itemId == R.id.rename }
            .withLatestFrom(view.conversationsSelectedIntent) { _, conversationIds ->
                conversationIds.firstOrNull() ?: -1L
            }
            .filter { it != -1L }
            .mapNotNull { conversationId -> conversationRepo.getConversation(conversationId) }
            .autoDispose(view.scope())
            .subscribe { conversation -> view.showRenameDialog(conversation.name) }

        //        view.plusBannerIntent
        //                .autoDisposable(view.scope())
        //                .subscribe {
        //                    newState { copy(drawerOpen = false) }
        //                    navigator.showQksmsPlusActivity("main_banner")
        //                }

        view.rateIntent.autoDispose(view.scope()).subscribe {
            navigator.showRating()
            ratingManager.rate()
        }

        view.dismissRatingIntent.autoDispose(view.scope()).subscribe { ratingManager.dismiss() }

        view.conversationsSelectedIntent
            .withLatestFrom(state) { selection, state ->
                val conversations =
                    if (selection.isEmpty()) emptyList()
                    else conversationRepo.getConversations(*selection.toLongArray()).toList()
                val add =
                    conversations
                        .firstOrNull()
                        ?.takeIf { conversations.size == 1 }
                        ?.takeIf { conversation -> conversation.recipients.size == 1 }
                        ?.recipients
                        ?.first()
                        ?.takeIf { recipient -> recipient.contact == null }
                        ?.takeIf { recipient -> savableNumber(recipient.address) } != null
                val pin = conversations.sumBy { if (it.pinned) -1 else 1 } >= 0
                val read = conversations.any { conversation -> conversation.unread }
                val unread = conversations.any { conversation -> !conversation.unread }
                val selected = selection.size

                when (state.page) {
                    is Inbox -> {
                        val page =
                            state.page.copy(
                                addContact = add,
                                markPinned = pin,
                                markRead = read,
                                markUnread = unread,
                                selected = selected,
                            )
                        newState { copy(page = page) }
                    }

                    is Archived -> {
                        val page =
                            state.page.copy(
                                addContact = add,
                                markPinned = pin,
                                markRead = read,
                                markUnread = unread,
                                selected = selected,
                            )
                        newState { copy(page = page) }
                    }

                    is Searching -> {} // Ignore
                    else -> {}
                }
            }
            .autoDispose(view.scope())
            .subscribe()

        // Delete the conversation
        view.confirmDeleteIntent.autoDispose(view.scope()).subscribe { conversations ->
            deleteConversations.execute(conversations.toList())
            view.clearSelection()
        }

        view.renameConversationIntent
            .withLatestFrom(view.conversationsSelectedIntent) {
                newConversationName,
                selectedConversationIds ->
                Pair(newConversationName, selectedConversationIds.firstOrNull() ?: -1L)
            }
            .filter { (_, id) -> id != -1L }
            .doOnNext { view.clearSelection() }
            .map { newNameAndConversationId ->
                conversationRepo
                    .setConversationName(
                        newNameAndConversationId.second,
                        newNameAndConversationId.first,
                    )
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
            }
            .flatMapCompletable { it }
            .autoDispose(view.scope())
            .subscribe()

        view.swipeConversationIntent.autoDispose(view.scope()).subscribe { (threadId, action) ->
            when (action) {
                RowAction.ARCHIVE ->
                    markArchived.execute(listOf(threadId)) {
                        lastArchivedThreadIds = listOf(threadId)
                        lastUnarchived = false
                        view.showArchivedSnackbar(1, true)
                    }

                RowAction.UNARCHIVE -> {
                    lastArchivedThreadIds = listOf(threadId)
                    lastUnarchived = true
                    markUnarchived.execute(lastArchivedThreadIds)
                    view.showArchivedSnackbar(1, false)
                }

                RowAction.DELETE ->
                    if (permissionManager.isDefaultSms()) view.showDeleteDialog(listOf(threadId))
                    else view.requestDefaultSms()

                RowAction.BLOCK -> view.showBlockingDialog(listOf(threadId), true)

                RowAction.CALL -> {
                    (messageRepo
                            .getMessagesSync(threadId)
                            .lastOrNull { !it.isMe() }
                            ?.address // most recent non-me msg address
                        ?: conversationRepo
                                .getConversation(threadId)
                                ?.recipients
                                ?.firstOrNull()
                                ?.address // first recipient in convo
                        )
                        ?.let(navigator::makePhoneCall)
                }

                RowAction.READ -> markRead.execute(listOf(threadId))
                RowAction.UNREAD -> markUnread.execute(listOf(threadId))
                RowAction.SPEAK -> speakThreads.execute(listOf(threadId))
                RowAction.MUTE -> prefs.notifications(threadId).set(false)
                RowAction.UNMUTE -> prefs.notifications(threadId).set(true)
                RowAction.PIN -> markPinned.execute(listOf(threadId))
                RowAction.UNPIN -> markUnpinned.execute(listOf(threadId))
            }
        }

        view.undoArchiveIntent.autoDispose(view.scope()).subscribe {
            val threadIds = lastArchivedThreadIds.toList()
            if (lastUnarchived) markArchived.execute(threadIds)
            else markUnarchived.execute(threadIds)
            lastArchivedThreadIds = listOf()
        }

        view.snackbarButtonIntent
            .withLatestFrom(state) { _, state ->
                when {
                    !state.defaultSms -> view.requestDefaultSms()
                    !state.smsPermission -> view.requestPermissions()
                    !state.contactPermission -> view.requestPermissions()
                    !state.notificationPermission -> {
                        if (prefs.hasAskedForNotificationPermission.get()) {
                            navigator.showPermissions()
                        } else {
                            prefs.hasAskedForNotificationPermission.set(true)
                            view.requestPermissions()
                        }
                    }
                }
            }
            .autoDispose(view.scope())
            .subscribe()
    }
}
