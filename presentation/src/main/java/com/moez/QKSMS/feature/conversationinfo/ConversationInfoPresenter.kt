/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversationinfo

import android.content.Context
import android.os.Build
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.rxkotlin.Observables
import io.reactivex.rxkotlin.plusAssign
import io.reactivex.schedulers.Schedulers
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import javax.inject.Named
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.base.QkPresenter
import org.prauga.messages.common.util.ClipboardUtils
import org.prauga.messages.common.util.extensions.makeToast
import org.prauga.messages.extensions.asObservable
import org.prauga.messages.extensions.mapNotNull
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoHeader
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoRecipients
import org.prauga.messages.interactor.DeleteConversations
import org.prauga.messages.interactor.MarkArchived
import org.prauga.messages.interactor.MarkUnarchived
import org.prauga.messages.interactor.MarkUnread
import org.prauga.messages.manager.PermissionManager
import org.prauga.messages.model.Conversation
import org.prauga.messages.repository.ConversationRepository
import org.prauga.messages.repository.MessageRepository
import org.prauga.messages.util.Preferences

class ConversationInfoPresenter
@Inject
constructor(
    @Named("threadId") threadId: Long,
    messageRepo: MessageRepository,
    private val context: Context,
    private val conversationRepo: ConversationRepository,
    private val deleteConversations: DeleteConversations,
    private val markUnread: MarkUnread,
    private val markArchived: MarkArchived,
    private val markUnarchived: MarkUnarchived,
    private val navigator: Navigator,
    private val permissionManager: PermissionManager,
    private val prefs: Preferences,
) :
    QkPresenter<ConversationInfoView, ConversationInfoState>(
        ConversationInfoState(threadId = threadId)
    ) {

    companion object {
        private const val MAX_UNBROKEN_NAME = 24
        private const val NO_BREAK_SPACE = '\u00a0'
    }

    private val conversation: Subject<Conversation> = BehaviorSubject.create()

    init {
        disposables +=
            conversationRepo
                .getConversationAsync(threadId)
                .asObservable()
                .filter { conversation -> conversation.isLoaded }
                .doOnNext { conversation ->
                    if (!conversation.isValid) {
                        newState { copy(hasError = true) }
                    }
                }
                .filter { conversation -> conversation.isValid }
                .filter { conversation -> conversation.id != 0L }
                .subscribe(conversation::onNext)

        disposables += markArchived
        disposables += markUnarchived
        disposables += deleteConversations

        disposables +=
            Observables.combineLatest(
                    conversation,
                    messageRepo.getPartsForConversation(threadId).asObservable(),
                    prefs.notifications(threadId).asObservable(),
                ) { conversation, parts, notifications ->
                    val header = mutableListOf<ConversationInfoItem>()

                    // If some data was deleted, this isn't the place to handle it
                    if (
                        !conversation.isLoaded ||
                            !conversation.isValid ||
                            !parts.isLoaded ||
                            !parts.isValid
                    ) {
                        return@combineLatest
                    }

                    val recipients = conversation.recipients.toList()
                    val named = conversation.name.isNotBlank()
                    header +=
                        ConversationInfoHeader(
                            title =
                                recipients.singleOrNull()?.getInfoDisplayName()
                                    ?: conversation.name.takeIf { named }
                                    ?: recipients.joinToString(", ") { recipient ->
                                        recipient.getInfoDisplayName().let { name ->
                                            when (name.length <= MAX_UNBROKEN_NAME) {
                                                true -> name.replace(' ', NO_BREAK_SPACE)
                                                false -> name
                                            }
                                        }
                                    },
                            recipients = recipients,
                            collapsible = recipients.size > 1 && !named,
                        )
                    if (recipients.size > 1) {
                        header += ConversationInfoRecipients(recipients)
                    }
                    header +=
                        ConversationInfoItem.ConversationInfoSettings(
                            name = conversation.name,
                            recipients = conversation.recipients,
                            archived = conversation.archived,
                            blocked = conversation.blocked,
                            muted = !notifications,
                        )

                    val media = parts.createSnapshot()
                    if (media.isNotEmpty()) {
                        header += ConversationInfoItem.ConversationInfoMediaHeader
                    }

                    val data = ConversationInfoItems(header, media)
                    newState { copy(data = data) }
                }
                .subscribe()
    }

    override fun bindIntents(view: ConversationInfoView) {
        super.bindIntents(view)

        // Add or display the contact
        view
            .recipientClicks()
            .mapNotNull(conversationRepo::getRecipient)
            .doOnNext { recipient ->
                recipient.contact?.lookupKey?.let(navigator::showContact)
                    ?: navigator.addContact(recipient.address)
            }
            .autoDispose(view.scope())
            .subscribe()

        // Copy phone number
        view
            .recipientLongClicks()
            .mapNotNull(conversationRepo::getRecipient)
            .map { recipient -> recipient.address }
            .observeOn(AndroidSchedulers.mainThread())
            .autoDispose(view.scope())
            .subscribe { address ->
                ClipboardUtils.copy(context, address)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    context.makeToast(R.string.info_copied_address)
                }
            }

        view
            .callClicks()
            .mapNotNull(conversationRepo::getRecipient)
            .map { recipient -> recipient.address }
            .filter { address -> address.none { it.isLetter() } }
            .autoDispose(view.scope())
            .subscribe(navigator::makePhoneCall)

        // Show the theme settings for the conversation
        view.themeClicks().autoDispose(view.scope()).subscribe(view::showThemePicker)

        // Show the conversation title dialog
        view
            .nameClicks()
            .withLatestFrom(conversation) { _, conversation -> conversation }
            .map { conversation ->
                conversation.name to
                    conversation.recipients.joinToString { recipient ->
                        recipient.getInfoDisplayName()
                    }
            }
            .autoDispose(view.scope())
            .subscribe { (name, placeholder) -> view.showNameDialog(name, placeholder) }

        // Set the conversation title
        view
            .nameChanges()
            .withLatestFrom(conversation) { name, conversation ->
                conversationRepo
                    .setConversationName(conversation.id, name)
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
            }
            .flatMapCompletable { it }
            .autoDispose(view.scope())
            .subscribe()

        view
            .hideAlertsClicks()
            .withLatestFrom(conversation) { _, conversation -> conversation }
            .autoDispose(view.scope())
            .subscribe { conversation -> prefs.notifications(conversation.id).run { set(!get()) } }

        // Show the notifications settings for the conversation
        view
            .notificationClicks()
            .withLatestFrom(conversation) { _, conversation -> conversation }
            .autoDispose(view.scope())
            .subscribe { conversation -> navigator.showNotificationSettings(conversation.id) }

        view
            .markUnreadClicks()
            .withLatestFrom(conversation) { _, conversation -> conversation }
            .autoDispose(view.scope())
            .subscribe { conversation ->
                markUnread.execute(listOf(conversation.id))
                navigator.showMainActivity()
            }

        // Toggle the archived state of the conversation
        view
            .archiveClicks()
            .withLatestFrom(conversation) { _, conversation -> conversation }
            .autoDispose(view.scope())
            .subscribe { conversation ->
                when (conversation.archived) {
                    true -> markUnarchived.execute(listOf(conversation.id))
                    false -> markArchived.execute(listOf(conversation.id))
                }
            }

        // Toggle the blocked state of the conversation
        view
            .blockClicks()
            .withLatestFrom(conversation) { _, conversation -> conversation }
            .autoDispose(view.scope())
            .subscribe { conversation ->
                view.showBlockingDialog(listOf(conversation.id), !conversation.blocked)
            }

        // Show the delete confirmation dialog
        view
            .deleteClicks()
            .filter { permissionManager.isDefaultSms().also { if (!it) view.requestDefaultSms() } }
            .autoDispose(view.scope())
            .subscribe { view.showDeleteDialog() }

        // Delete the conversation
        view
            .confirmDelete()
            .withLatestFrom(conversation) { _, conversation -> conversation }
            .autoDispose(view.scope())
            .subscribe { conversation -> deleteConversations.execute(listOf(conversation.id)) }

        // Media
        view.mediaClicks().autoDispose(view.scope()).subscribe(navigator::showMedia)
    }
}
