/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.repository

import android.content.Context
import android.os.Debug
import android.provider.Telephony
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import io.realm.Realm
import io.realm.RealmList
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.prauga.messages.filter.ContactFilter
import org.prauga.messages.filter.ConversationFilter
import org.prauga.messages.filter.PhoneNumberFilter
import org.prauga.messages.filter.RecipientFilter
import org.prauga.messages.mapper.CursorToConversation
import org.prauga.messages.mapper.CursorToRecipient
import org.prauga.messages.model.Contact
import org.prauga.messages.model.Conversation
import org.prauga.messages.model.Message
import org.prauga.messages.model.MmsPart
import org.prauga.messages.model.PhoneNumber
import org.prauga.messages.model.Recipient
import org.prauga.messages.model.SearchItem
import org.prauga.messages.testutil.RealmTestHelper
import org.prauga.messages.util.PhoneNumberUtils

@RunWith(AndroidJUnit4::class)
class ConversationSearchInstrumentedTest {

    private lateinit var realm: Realm
    private lateinit var repository: ConversationRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        RealmTestHelper.init(context)
        realm = RealmTestHelper.getRealm()
        val phoneNumberFilter = PhoneNumberFilter(PhoneNumberUtils(context))
        repository =
            ConversationRepositoryImpl(
                context,
                ConversationFilter(
                    RecipientFilter(ContactFilter(phoneNumberFilter), phoneNumberFilter)
                ),
                mock(CursorToConversation::class.java),
                mock(CursorToRecipient::class.java),
                PhoneNumberUtils(context),
            )
    }

    @After
    fun tearDown() {
        realm.close()
        RealmTestHelper.tearDown()
    }

    private fun sms(
        id: Long,
        threadId: Long,
        body: String,
        address: String = "",
        sent: Boolean = false,
    ) =
        Message().apply {
            this.id = id
            this.threadId = threadId
            type = "sms"
            this.body = body
            date = id
            this.address = address
            if (sent) boxId = Telephony.Sms.MESSAGE_TYPE_SENT
        }

    /** A layout part first, as carriers send them, then the text */
    private fun mms(id: Long, threadId: Long, text: String) =
        Message().apply {
            this.id = id
            this.threadId = threadId
            type = "mms"
            date = id
            parts =
                RealmList(
                    MmsPart().apply {
                        this.id = id * 10
                        messageId = id
                        type = "application/smil"
                        this.text = LAYOUT
                    },
                    MmsPart().apply {
                        this.id = id * 10 + 1
                        messageId = id
                        type = "text/plain"
                        this.text = text
                    },
                )
        }

    private fun recipient(id: Long, address: String, name: String? = null) =
        Recipient(
            id = id,
            address = address,
            contact =
                name?.let {
                    Contact(
                        lookupKey = "contact-$id",
                        numbers = RealmList(PhoneNumber(id = id, address = address)),
                        name = it,
                    )
                },
        )

    private fun Realm.conversation(
        id: Long,
        address: String,
        last: Message,
        blocked: Boolean = false,
    ) {
        conversation(id, listOf(Recipient(id = id, address = address)), last, blocked = blocked)
    }

    private fun Realm.conversation(
        id: Long,
        recipients: List<Recipient>,
        last: Message,
        pinned: Boolean = false,
        archived: Boolean = false,
        blocked: Boolean = false,
        name: String = "",
        draft: String = "",
    ) {
        insert(
            Conversation(
                id = id,
                archived = archived,
                blocked = blocked,
                pinned = pinned,
                recipients = RealmList(*recipients.toTypedArray()),
                lastMessage = where(Message::class.java).equalTo("id", last.id).findFirst(),
                draft = draft,
                draftDate = if (draft.isEmpty()) 0L else last.id,
                name = name,
            )
        )
    }

    private fun headers(query: String) =
        repository.searchConversationsGrouped(query).filterIsInstance<SearchItem.Header>().map {
            header ->
            header.conversationId
        }

    private fun messages(query: String) =
        repository.searchConversationsGrouped(query).filterIsInstance<SearchItem.Message>().map {
            message ->
            message.messageId
        }

    private fun bytesAllocated() = Debug.getRuntimeStat("art.gc.bytes-allocated").toLong()

    private fun listed(pinned: Boolean?, unreadAtTop: Boolean = false): List<Long> {
        var ids = emptyList<Long>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val results = repository.getConversations(unreadAtTop, pinned = pinned)
            results.load()
            ids = results.map { conversation -> conversation.id }
            results.realm.close()
        }
        return ids
    }

    @Test
    fun givenPinnedAndUnpinnedConversations_whenListing_thenThePinnedFilterSplitsThem() {
        realm.executeTransaction { r ->
            r.insert((1L..4L).map { id -> sms(id, id, "hello") })
            r.conversation(1, listOf(Recipient(id = 1, address = "5550001")), sms(1, 1, ""))
            r.conversation(
                2,
                listOf(Recipient(id = 2, address = "5550002")),
                sms(2, 2, ""),
                pinned = true,
            )
            r.conversation(3, listOf(Recipient(id = 3, address = "5550003")), sms(3, 3, ""))
            r.conversation(
                4,
                listOf(Recipient(id = 4, address = "5550004")),
                sms(4, 4, ""),
                pinned = true,
                archived = true,
            )
        }

        assertThat(listed(pinned = null)).containsExactly(2L, 3L, 1L).inOrder()
        assertThat(listed(pinned = true)).containsExactly(2L)
        assertThat(listed(pinned = false)).containsExactly(3L, 1L).inOrder()
    }

    @Test
    fun givenPinsWithNewMessagesDraftsAndUnreadOnes_whenListingPins_thenTheyKeepTheirPlaces() {
        realm.executeTransaction { r ->
            r.insert(sms(1, 1, "hello").apply { read = true })
            r.insert(sms(2, 2, "hello").apply { read = true })
            r.insert(sms(3, 3, "hello"))
            r.insert(sms(4, 4, "hello").apply { read = true })
            r.insert(sms(5, 1, "newest").apply { read = true })
            r.conversation(
                1,
                listOf(Recipient(id = 1, address = "5550001")),
                sms(5, 1, ""),
                pinned = true,
            )
            r.conversation(
                2,
                listOf(Recipient(id = 2, address = "5550002")),
                sms(2, 2, ""),
                pinned = true,
                draft = "see you",
            )
            r.conversation(
                3,
                listOf(Recipient(id = 3, address = "5550003")),
                sms(3, 3, ""),
                pinned = true,
            )
            r.conversation(4, listOf(Recipient(id = 4, address = "5550004")), sms(4, 4, ""))
        }

        assertThat(listed(pinned = true)).containsExactly(1L, 2L, 3L).inOrder()
        assertThat(listed(pinned = true, unreadAtTop = true)).containsExactly(1L, 2L, 3L).inOrder()
        assertThat(listed(pinned = null)).containsExactly(2L, 1L, 3L, 4L).inOrder()
    }

    @Test
    fun givenHugeInboxMatchingTheQuery_whenSearching_thenResultsAndMemoryStayBounded() {
        val count = 50_000
        realm.executeTransaction { r ->
            r.insert((1..count).map { sms(it.toLong(), 1, "hello number $it") })
            r.conversation(1, "5550001", sms(count.toLong(), 1, ""))
        }
        val openInstances = Realm.getLocalInstanceCount(realm.configuration)

        val before = bytesAllocated()
        val results = repository.searchConversationsGrouped("hello")
        val allocated = bytesAllocated() - before

        val messages = results.filterIsInstance<SearchItem.Message>()
        assertThat(messages).hasSize(ConversationRepositoryImpl.MAX_SEARCH_MESSAGES.toInt())
        assertThat(messages.first().messageId).isEqualTo(count.toLong())
        assertThat(messages.map { it.timestamp }).isInOrder(Comparator.reverseOrder<Long>())
        assertThat(Realm.getLocalInstanceCount(realm.configuration)).isEqualTo(openInstances)
        assertThat(allocated).isLessThan(ALLOCATION_LIMIT)
    }

    @Test
    fun givenMatchesInSeveralConversations_whenSearching_thenNewestHitFirstAndBlockedLeftOut() {
        realm.executeTransaction { r ->
            r.insert(listOf(sms(1, 1, "lunch?"), sms(2, 1, "lunch at 1"), sms(3, 2, "lunch!")))
            r.insert(sms(4, 3, "lunch from a blocked number"))
            r.conversation(1, "5550001", sms(2, 1, ""))
            r.conversation(2, "5550002", sms(3, 2, ""))
            r.conversation(3, "5550003", sms(4, 3, ""), blocked = true)
        }

        val results = repository.searchConversationsGrouped("LUNCH")

        assertThat(results.filterIsInstance<SearchItem.Header>().map { it.conversationId })
            .containsExactly(2L, 1L)
            .inOrder()
        assertThat(results.filterIsInstance<SearchItem.Message>().map { it.messageId })
            .containsExactly(3L, 2L, 1L)
            .inOrder()
    }

    @Test
    fun givenMms_whenSearchingAWordOnlyInItsLayout_thenNothingMatches() {
        realm.executeTransaction { r ->
            r.insert(mms(1, 1, "see you at noon"))
            r.conversation(1, "5550001", mms(1, 1, ""))
        }

        assertThat(repository.searchConversationsGrouped("layout")).isEmpty()
    }

    @Test
    fun givenMms_whenSearchingItsText_thenTheTextIsShownNotTheLayout() {
        realm.executeTransaction { r ->
            r.insert(mms(1, 1, "see you at noon"))
            r.conversation(1, "5550001", mms(1, 1, ""))
        }

        val messages =
            repository.searchConversationsGrouped("NOON").filterIsInstance<SearchItem.Message>()

        assertThat(messages.map { it.body }).containsExactly("see you at noon")
    }

    @Test
    fun givenAQueryWithQuotesAndBackslashes_whenSearching_thenItIsMatchedLiterally() {
        val text = """it's a \\ path"""
        realm.executeTransaction { r ->
            r.insert(mms(1, 1, text))
            r.conversation(1, "5550001", mms(1, 1, ""))
        }

        val results = repository.searchConversationsGrouped("""it's a \\""")

        val messages = results.filterIsInstance<SearchItem.Message>()

        assertThat(messages.map { it.body }).containsExactly(text)
    }

    @Test
    fun givenManyMmsWhoseLayoutHasTheWord_whenSearching_thenAnOlderTextMatchIsStillFound() {
        val count = ConversationRepositoryImpl.MAX_SEARCH_MESSAGES + 100
        realm.executeTransaction { r ->
            r.insert(sms(1, 1, "an image of the cat"))
            r.insert((2..count).map { mms(it, 1, "photo $it") })
            r.conversation(1, "5550001", sms(count, 1, ""))
        }

        val messages =
            repository.searchConversationsGrouped("image").filterIsInstance<SearchItem.Message>()

        assertThat(messages.map { it.messageId }).containsExactly(1L)
    }

    @Test
    fun givenANameInGroupsAndInThePersonsOwnThread_whenSearching_thenThePersonComesFirst() {
        realm.executeTransaction { r ->
            r.insert((1L..5L).map { id -> sms(id, id, "hello") })
            r.conversation(1, listOf(recipient(1, "+15550100002", "Zoya Khan")), sms(1, 1, ""))
            r.conversation(
                2,
                listOf(
                    recipient(2, "+15550100001", "Aarav Mehta"),
                    recipient(3, "+15550100012", "Zoya Khan"),
                ),
                sms(2, 2, ""),
            )
            r.conversation(3, listOf(recipient(4, "+15550100004", "Amazoya Store")), sms(3, 3, ""))
            r.conversation(
                4,
                listOf(recipient(5, "+15550100005", "Mum"), recipient(6, "+15550100006", "Dad")),
                sms(4, 4, ""),
                name = "Zoya's birthday",
            )
            r.conversation(
                5,
                listOf(
                    recipient(7, "+15550100002", "Dr. Zoya Khan"),
                    recipient(8, "+15550100008", "Kabir"),
                ),
                sms(5, 5, ""),
            )
        }

        assertThat(headers("Zoya")).containsExactly(1L, 3L, 4L, 5L, 2L).inOrder()
        assertThat(headers("zoya k")).containsExactly(1L, 5L, 2L).inOrder()
        assertThat(headers("5550100002")).containsExactly(1L, 5L).inOrder()
    }

    @Test
    fun givenNamesNumbersAndSenderIds_whenSearching_thenConversationsMatchWithoutAMessageHit() {
        realm.executeTransaction { r ->
            r.insert((1L..6L).map { id -> sms(id, id, "hello") })
            r.conversation(
                1,
                listOf(recipient(1, "+15550100002", "Zoya Khan")),
                sms(1, 1, ""),
                pinned = true,
            )
            r.conversation(2, listOf(recipient(2, "+15550100009", "Mum")), sms(2, 2, ""))
            r.conversation(3, listOf(recipient(3, "AX-HDFCBK")), sms(3, 3, ""))
            r.conversation(4, listOf(recipient(4, "57575")), sms(4, 4, ""))
            r.conversation(
                5,
                listOf(recipient(5, "+15550100005", "Zoya Blocked")),
                sms(5, 5, ""),
                blocked = true,
            )
            r.conversation(
                6,
                listOf(recipient(6, "+15550100006", "Zoya Archived")),
                sms(6, 6, ""),
                archived = true,
            )
        }

        assertThat(headers("Zoya")).containsExactly(1L, 6L).inOrder()
        assertThat(headers("zoya")).containsExactly(1L, 6L).inOrder()
        assertThat(headers("Mum")).containsExactly(2L)
        assertThat(headers("5550100002")).containsExactly(1L)
        assertThat(headers("555-010-0002")).containsExactly(1L)
        assertThat(headers("HDFCBK")).containsExactly(3L)
        assertThat(headers("57575")).containsExactly(4L)
        assertThat(messages("Zoya")).isEmpty()
    }

    @Test
    fun givenManyNameMatches_whenSearching_thenTheMostRecentOnesUpToTheCapAreListed() {
        realm.executeTransaction { r ->
            r.insert((1L..25L).map { id -> sms(id, id, "hello") })
            (1L..25L).forEach { id ->
                val address = "+1555010" + id.toString().padStart(4, '0')
                r.conversation(id, listOf(recipient(id, address, "Zoya $id")), sms(id, id, ""))
            }
        }

        val listed = headers("Zoya")

        assertThat(listed).hasSize(ConversationRepositoryImpl.MAX_SEARCH_CONVERSATIONS)
        assertThat(listed).containsExactlyElementsIn((25L downTo 6L).toList()).inOrder()
    }

    @Test
    fun givenANameMatchWithMessageHits_whenSearching_thenItsMessagesSitUnderItsOnlyHeader() {
        realm.executeTransaction { r ->
            r.insert(
                listOf(sms(1, 1, "ask zoya about it"), sms(2, 1, "ok"), sms(3, 2, "Zoya said hi"))
            )
            r.conversation(1, listOf(recipient(1, "+15550100002", "Zoya Khan")), sms(2, 1, ""))
            r.conversation(2, "+15550100003", sms(3, 2, ""))
        }

        val results = repository.searchConversationsGrouped("Zoya")

        assertThat(headers("Zoya")).containsNoDuplicates()
        assertThat(
                results.map { item ->
                    when (item) {
                        is SearchItem.Header -> "header ${item.conversationId}"
                        is SearchItem.Message -> "message ${item.messageId}"
                    }
                }
            )
            .containsExactly("header 1", "message 1", "header 2", "message 3")
            .inOrder()
    }

    @Test
    fun givenAccentedHindiAndKoreanText_whenSearching_thenTheQueryMatchesAsTyped() {
        realm.executeTransaction { r ->
            r.insert(
                listOf(
                    sms(1, 1, "Bonjour"),
                    sms(2, 2, "Danke für alles"),
                    sms(3, 2, "Élodie is here"),
                    sms(4, 3, "Meet at the café"),
                    sms(5, 3, "Meet at the cafe"),
                    sms(6, 4, "नमस्ते दोस्त"),
                    sms(7, 4, "안녕하세요 친구"),
                )
            )
            r.conversation(
                1,
                listOf(recipient(1, "+15550100006", "Dr. Élodie O'Connor")),
                sms(1, 1, ""),
            )
            r.conversation(2, "+15550100007", sms(3, 2, ""))
            r.conversation(3, "+15550100008", sms(5, 3, ""))
            r.conversation(4, "+15550100009", sms(7, 4, ""))
        }

        assertThat(messages("für")).containsExactly(2L)
        assertThat(headers("Élodie")).containsExactly(1L, 2L).inOrder()
        assertThat(messages("Élodie")).containsExactly(3L)
        assertThat(headers("elodie")).containsExactly(1L)
        assertThat(messages("café")).containsExactly(5L, 4L).inOrder()
        assertThat(messages("cafe")).contains(5L)
        assertThat(messages("दोस्त")).containsExactly(6L)
        assertThat(messages("친구")).containsExactly(7L)
    }

    @Test
    fun givenGroupAndOneToOneHits_whenSearching_thenMessagesSayWhoSentThem() {
        realm.executeTransaction { r ->
            r.insert(
                listOf(
                    sms(1, 1, "tickets?", address = "+15550100001"),
                    sms(2, 1, "tickets booked", address = "+15550100001", sent = true),
                    sms(3, 2, "tickets at noon", address = "+15550100003"),
                    sms(4, 1, "no tickets left", address = "+15550100002"),
                )
            )
            r.conversation(
                1,
                listOf(
                    recipient(1, "+15550100001", "Aarav Mehta"),
                    recipient(2, "+15550100002", "Dr. Zoya Khan"),
                ),
                sms(4, 1, ""),
            )
            r.conversation(2, listOf(recipient(3, "+15550100003", "Mum")), sms(3, 2, ""))
        }

        val hits =
            repository
                .searchConversationsGrouped("tickets")
                .filterIsInstance<SearchItem.Message>()
                .associateBy { message -> message.messageId }

        assertThat(hits.getValue(1L).isMe).isFalse()
        assertThat(hits.getValue(1L).sender).isEqualTo("Aarav")
        assertThat(hits.getValue(2L).isMe).isTrue()
        assertThat(hits.getValue(2L).sender).isNull()
        assertThat(hits.getValue(4L).sender).isEqualTo("Zoya")
        assertThat(hits.getValue(3L).isMe).isFalse()
        assertThat(hits.getValue(3L).sender).isNull()
    }

    private companion object {
        const val ALLOCATION_LIMIT = 4_000_000L
        const val LAYOUT =
            "<smil><head><layout><root-layout/><region id=\"Image\" top=\"0%\" left=\"0%\" " +
                "height=\"80%\"/></layout></head><body><par dur=\"5000ms\">" +
                "<img src=\"image.jpg\" region=\"Image\"/></par></body></smil>"
    }
}
