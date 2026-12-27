/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.repository

import android.net.Uri
import io.realm.RealmResults
import org.prauga.messages.model.Attachment
import org.prauga.messages.model.Message
import org.prauga.messages.model.MessageSelection
import org.prauga.messages.model.MmsPart
import org.prauga.messages.model.ReceivedSmsDetails

interface MessageRepository {

    fun getMessages(threadId: Long, query: String = ""): RealmResults<Message>

    fun getMessagesSync(threadId: Long, query: String = ""): RealmResults<Message>

    fun getMessage(id: Long): Message?

    fun getMessageForPart(id: Long): Message?

    fun getLastIncomingMessage(threadId: Long): RealmResults<Message>

    fun getUnreadCount(): Long

    fun getPart(id: Long): MmsPart?

    fun getPartsForConversation(threadId: Long): RealmResults<MmsPart>

    fun savePart(id: Long): Uri?

    /**
     * Retrieves the newest [limit] messages which should be shown in the notification for a given
     * conversation, newest first
     */
    fun getUnreadUnseenMessages(threadId: Long, limit: Long): RealmResults<Message>

    fun getUnreadUnseenCount(threadId: Long): Long

    /**
     * Calls [block] on each selected message, oldest first, until it returns false. The messages
     * are only valid inside [block].
     */
    fun forEachMessage(selection: MessageSelection, block: (Message) -> Boolean)

    fun deleteMessages(selection: MessageSelection)

    /** Deletes the unread, unseen messages in the conversation received at or before [date] */
    fun deleteUnreadUnseenMessages(threadId: Long, date: Long)

    /**
     * Retrieves the list of messages which should be shown in the quickreply popup for a given
     * conversation
     */
    fun getUnreadMessages(threadId: Long): RealmResults<Message>

    fun markAllSeen(): Int

    fun markSeen(threadId: Long): Int

    fun markRead(threadIds: Collection<Long>): Int

    fun markUnread(threadIds: Collection<Long>): Int

    fun sendMessage(
        subId: Int,
        threadId: Long,
        addresses: Collection<String>,
        body: String,
        attachments: Collection<Attachment>,
        delay: Int = 0,
        applySignature: Boolean = true,
        applySimpleCharacters: Boolean = true,
    )

    /**
     * Attempts to send the SMS message. This can be called if the message has already been
     * persisted
     */
    fun sendSms(message: Message)

    fun resendMms(message: Message)

    fun downloadMms(message: Message, automatic: Boolean = false)

    fun downloadMms(notificationUri: Uri, subId: Int, automatic: Boolean)

    fun getPendingMmsDownloads(since: Long): List<Message>

    fun getUnsentSms(): List<Message>

    fun scheduleDelayedSms(id: Long, sendTime: Long)

    fun isDelayedSmsWaiting(id: Long): Boolean

    fun delayedSmsFired(id: Long)

    fun sendDelayedSmsNow(id: Long)

    fun cancelDelayedSms(id: Long): Boolean

    fun insertSentSms(
        subId: Int,
        threadId: Long,
        address: String,
        body: String,
        date: Long,
    ): Message

    fun insertReceivedSms(
        subId: Int,
        address: String,
        body: String,
        sentTime: Long,
        details: ReceivedSmsDetails = ReceivedSmsDetails(),
    ): Message

    /** Marks the message as sending, in case we need to retry sending it */
    fun markSending(id: Long)

    fun markSent(id: Long)

    fun markFailed(id: Long, resultCode: Int)

    fun markDelivered(id: Long)

    fun markDeliveryFailed(id: Long, resultCode: Int)

    fun deleteMessages(messageIds: Collection<Long>)

    /** Returns the number of messages older than [maxAgeDays] per conversation */
    fun getOldMessageCounts(maxAgeDays: Int): Map<Long, Int>

    /** Deletes all messages older than [maxAgeDays] */
    fun deleteOldMessages(maxAgeDays: Int)
}
