/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.main

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.f2prateek.rx.preferences2.RxSharedPreferences
import io.reactivex.Observable
import io.reactivex.subjects.PublishSubject
import io.realm.Realm
import io.realm.RealmResults
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.MockedStatic
import org.mockito.Mockito.mockStatic
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.prauga.messages.manager.BillingManager
import org.prauga.messages.manager.ChangelogManager
import org.prauga.messages.manager.RatingManager
import org.prauga.messages.model.Conversation
import org.prauga.messages.repository.ConversationRepository
import org.prauga.messages.repository.SyncRepository
import org.prauga.messages.util.Preferences
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class MainViewModelTest {

    private class TestView : MainView {
        override val lifecycle = LifecycleRegistry(this)
        override val onNewIntentIntent = PublishSubject.create<Intent>()
        override val activityResumedIntent = PublishSubject.create<Boolean>()
        override val queryChangedIntent = PublishSubject.create<CharSequence>()
        override val composeIntent = PublishSubject.create<Unit>()
        override val drawerToggledIntent = PublishSubject.create<Boolean>()
        override val homeIntent = PublishSubject.create<Unit>()
        override val navigationIntent = PublishSubject.create<NavItem>()
        override val optionsItemIntent = PublishSubject.create<Int>()
        override val filterSelectedIntent = PublishSubject.create<MessageCategory>()
        override val unreadToggledIntent = PublishSubject.create<Unit>()
        override val dismissRatingIntent = PublishSubject.create<Unit>()
        override val rateIntent = PublishSubject.create<Unit>()
        override val conversationsSelectedIntent = PublishSubject.create<List<Long>>()
        override val confirmDeleteIntent = PublishSubject.create<List<Long>>()
        override val renameConversationIntent = PublishSubject.create<String>()
        override val swipeConversationIntent = PublishSubject.create<Pair<Long, Int>>()
        override val changelogMoreIntent = PublishSubject.create<Unit>()
        override val undoArchiveIntent = PublishSubject.create<Unit>()
        override val snackbarButtonIntent = PublishSubject.create<Unit>()

        val states = mutableListOf<MainState>()

        override fun render(state: MainState) {
            states += state
        }

        override fun requestDefaultSms() = Unit

        override fun requestPermissions() = Unit

        override fun restartActivity() = Unit

        override fun clearSearch() = Unit

        override fun clearSelection() = Unit

        override fun toggleSelectAll() = Unit

        override fun themeChanged() = Unit

        override fun showBlockingDialog(conversations: List<Long>, block: Boolean) = Unit

        override fun showDeleteDialog(conversations: List<Long>) = Unit

        override fun showRenameDialog(conversationName: String) = Unit

        override fun showChangelog(changelog: ChangelogManager.CumulativeChangelog) = Unit

        override fun showArchivedSnackbar(countConversationsArchived: Int, isArchiving: Boolean) =
            Unit

        override fun drawerToggled(opened: Boolean) = Unit
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val conversationRepo: ConversationRepository = mock()
    private val view = TestView()
    private lateinit var realm: MockedStatic<Realm>

    private val state
        get() = view.states.last()

    @Before
    fun setUp() {
        val realmInstance: Realm = mock()
        realm = mockStatic(Realm::class.java)
        realm.`when`<Realm> { Realm.getDefaultInstance() }.thenReturn(realmInstance)

        val sharedPrefs = context.getSharedPreferences("main-test", 0)
        val prefs = Preferences(context, RxSharedPreferences.create(sharedPrefs), sharedPrefs)
        val billingManager: BillingManager = mock()
        whenever(billingManager.upgradeStatus).thenReturn(Observable.empty())
        val ratingManager: RatingManager = mock()
        whenever(ratingManager.shouldShowRating).thenReturn(Observable.empty())
        val syncRepository: SyncRepository = mock()
        whenever(syncRepository.syncProgress).thenReturn(Observable.empty())
        val conversations: RealmResults<Conversation> = mock()
        whenever(
                conversationRepo.getConversations(
                    anyBoolean(),
                    anyBoolean(),
                    anyBoolean(),
                    anyBoolean(),
                )
            )
            .thenReturn(conversations)

        MainViewModel(
                billingManager = billingManager,
                contactAddedListener = mock(),
                downloadPendingMms = mock(),
                markAllSeen = mock(),
                migratePreferences = mock(),
                syncRepository = syncRepository,
                changelogManager = mock(),
                conversationRepo = conversationRepo,
                messageRepo = mock(),
                deleteConversations = mock(),
                markArchived = mock(),
                markPinned = mock(),
                markRead = mock(),
                markUnarchived = mock(),
                markUnpinned = mock(),
                markUnread = mock(),
                speakThreads = mock(),
                navigator = mock(),
                permissionManager = mock(),
                prefs = prefs,
                ratingManager = ratingManager,
                reactions = mock(),
                syncContacts = mock(),
                syncMessages = mock(),
            )
            .bindView(view)
        view.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        idle()
    }

    @After
    fun tearDown() {
        realm.close()
        view.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun pick(category: MessageCategory) {
        view.filterSelectedIntent.onNext(category)
        idle()
    }

    private fun toggleUnread() {
        view.unreadToggledIntent.onNext(Unit)
        idle()
    }

    private fun back() {
        view.navigationIntent.onNext(NavItem.BACK)
        idle()
    }

    private fun verifyLoaded(
        archived: Boolean = false,
        onlyUnread: Boolean = false,
        onlyUnknownSenders: Boolean = false,
        count: Int = 1,
    ) {
        verify(conversationRepo, times(count))
            .getConversations(false, archived, onlyUnread, onlyUnknownSenders)
    }

    @Test
    fun givenMessages_whenUnknownSendersPicked_thenOnlyUnknownSendersAreLoaded() {
        pick(MessageCategory.UNKNOWN)

        assertEquals(MessageCategory.UNKNOWN, state.activeChip)
        assertEquals(ConversationFilterType.ALL, state.currentFilter)
        assertTrue(state.page is Inbox)
        verifyLoaded(onlyUnknownSenders = true)
    }

    @Test
    fun givenUnknownSenders_whenUnreadToggled_thenBothApply() {
        pick(MessageCategory.UNKNOWN)

        toggleUnread()

        assertEquals(MessageCategory.UNKNOWN, state.activeChip)
        assertEquals(ConversationFilterType.UNREAD, state.currentFilter)
        assertTrue(state.page is Inbox)
        verifyLoaded(onlyUnread = true, onlyUnknownSenders = true)
    }

    @Test
    fun givenUnreadOn_whenArchivedPicked_thenUnreadStaysOn() {
        toggleUnread()

        pick(MessageCategory.ARCHIVED)

        assertEquals(MessageCategory.ARCHIVED, state.activeChip)
        assertEquals(ConversationFilterType.UNREAD, state.currentFilter)
        assertTrue(state.page is Archived)
        verifyLoaded(archived = true, onlyUnread = true)
    }

    @Test
    fun givenUnreadOn_whenToggledTwiceAtOnce_thenUnreadStaysOn() {
        toggleUnread()

        view.unreadToggledIntent.onNext(Unit)
        view.unreadToggledIntent.onNext(Unit)
        idle()

        assertEquals(ConversationFilterType.UNREAD, state.currentFilter)
        verifyLoaded(onlyUnread = true, count = 2)
        verifyLoaded(count = 2)
    }

    @Test
    fun givenUnknownSenders_whenPickedAgain_thenTheListIsLoadedOnce() {
        pick(MessageCategory.UNKNOWN)

        pick(MessageCategory.UNKNOWN)

        verifyLoaded(onlyUnknownSenders = true)
    }

    @Test
    fun givenMessagesAfterUnknownSenders_whenUnknownSendersPicked_thenTheListIsLoadedAgain() {
        pick(MessageCategory.UNKNOWN)
        pick(MessageCategory.ALL)

        pick(MessageCategory.UNKNOWN)

        assertEquals(MessageCategory.UNKNOWN, state.activeChip)
        verifyLoaded(onlyUnknownSenders = true, count = 2)
    }

    @Test
    fun givenUnknownSenders_whenBackPressed_thenMessagesAreShown() {
        pick(MessageCategory.UNKNOWN)

        back()

        assertEquals(MessageCategory.ALL, state.activeChip)
        assertTrue(state.page is Inbox)
        assertFalse(state.hasError)
        verifyLoaded(count = 2)
    }

    @Test
    fun givenArchivedWithUnreadOn_whenBackPressed_thenAllMessagesAreShown() {
        toggleUnread()
        pick(MessageCategory.ARCHIVED)

        back()

        assertEquals(MessageCategory.ALL, state.activeChip)
        assertEquals(ConversationFilterType.ALL, state.currentFilter)
        assertTrue(state.page is Inbox)
        assertFalse(state.hasError)
        verifyLoaded(count = 2)
    }

    @Test
    fun givenMessagesWithUnreadOn_whenBackPressed_thenUnreadIsTurnedOff() {
        toggleUnread()

        back()

        assertEquals(MessageCategory.ALL, state.activeChip)
        assertEquals(ConversationFilterType.ALL, state.currentFilter)
        assertTrue(state.page is Inbox)
        assertFalse(state.hasError)
        verifyLoaded(count = 2)
    }

    @Test
    fun givenMessages_whenBackPressed_thenTheScreenCloses() {
        back()

        assertTrue(state.hasError)
    }
}
