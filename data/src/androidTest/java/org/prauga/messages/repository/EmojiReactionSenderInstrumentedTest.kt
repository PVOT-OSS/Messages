/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.repository

import android.provider.Telephony.Sms
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import io.realm.Realm
import java.util.concurrent.atomic.AtomicLong
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.messages.manager.KeyManager
import org.prauga.messages.model.Message
import org.prauga.messages.testutil.RealmTestHelper

@RunWith(AndroidJUnit4::class)
class EmojiReactionSenderInstrumentedTest {

    private lateinit var realm: Realm
    private lateinit var repository: EmojiReactionRepositoryImpl

    private val ids = AtomicLong(1_000)
    private val keys =
        object : KeyManager {
            override fun reset() = Unit

            override fun newId() = ids.getAndIncrement()
        }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        RealmTestHelper.init(context)
        realm = RealmTestHelper.getRealm()
        repository = EmojiReactionRepositoryImpl(context, keys, Moshi.Builder().build())
        realm.executeTransaction { r -> r.insert(sms(1, TEXT, Sms.MESSAGE_TYPE_INBOX)) }
    }

    @After
    fun tearDown() {
        realm.close()
        RealmTestHelper.tearDown()
    }

    private fun sms(id: Long, body: String, box: Int) =
        Message().apply {
            this.id = id
            threadId = 1
            type = "sms"
            address = THEM
            boxId = box
            this.body = body
            date = id
        }

    private fun receive(id: Long, emoji: String, box: Int, removal: Boolean = false) {
        realm.executeTransaction { r ->
            val message = r.copyToRealmOrUpdate(sms(id, "reaction $id", box))
            val parsed = ParsedEmojiReaction(emoji, TEXT, isRemoval = removal)
            val target = repository.findTargetMessage(1, TEXT, r)
            repository.saveEmojiReaction(message, parsed, target, r)
        }
    }

    private fun target() = realm.where(Message::class.java).equalTo("id", 1L).findFirst()!!

    @Test
    fun givenTheyReacted_whenWeReact_thenBothReactionsAreKept() {
        receive(2, "❤️", Sms.MESSAGE_TYPE_INBOX)
        receive(3, "👍", Sms.MESSAGE_TYPE_SENT)

        assertThat(target().emojiReactions.map { it.emoji }).containsExactly("❤️", "👍")
        assertThat(repository.myReactionEmoji(target())).isEqualTo("👍")
    }

    @Test
    fun givenBothReactedWithTheSameEmoji_whenWeRemoveOurs_thenTheirsStays() {
        receive(2, "❤️", Sms.MESSAGE_TYPE_INBOX)
        receive(3, "❤️", Sms.MESSAGE_TYPE_SENT)

        receive(4, "❤️", Sms.MESSAGE_TYPE_SENT, removal = true)

        val left = target().emojiReactions
        assertThat(left.map { it.reactionMessageId }).containsExactly(2L)
        assertThat(repository.myReactionEmoji(target())).isNull()
    }

    @Test
    fun givenWeReacted_whenWeReactWithAnotherEmoji_thenOursIsReplacedAndTheirsStays() {
        receive(2, "😂", Sms.MESSAGE_TYPE_INBOX)
        receive(3, "👍", Sms.MESSAGE_TYPE_SENT)

        receive(4, "❤️", Sms.MESSAGE_TYPE_SENT)

        assertThat(target().emojiReactions.map { it.emoji }).containsExactly("😂", "❤️")
        assertThat(repository.myReactionEmoji(target())).isEqualTo("❤️")
    }

    private companion object {
        const val THEM = "+15550100"
        const val TEXT = "dinner at 8?"
    }
}
