/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.net.Uri
import android.os.Vibrator
import android.telephony.SmsMessage
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.content.getSystemService
import androidx.core.net.toFile
import androidx.media3.common.MimeTypes
import com.klinker.android.send_message.SimpleCharacters
import com.moez.QKSMS.common.QkMediaPlayer
import com.moez.QKSMS.contentproviders.MmsPartProvider
import com.moez.QKSMS.manager.BluetoothMicManager
import com.moez.QKSMS.manager.MediaRecorderManager
import com.moez.QKSMS.manager.MediaRecorderManager.AUDIO_FILE_PREFIX
import com.moez.QKSMS.manager.MediaRecorderManager.AUDIO_FILE_SUFFIX
import com.moez.QKSMS.util.Constants.Companion.SAVED_MESSAGE_TEXT_FILE_PREFIX
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.rxkotlin.Observables
import io.reactivex.rxkotlin.plusAssign
import io.reactivex.rxkotlin.withLatestFrom
import io.reactivex.schedulers.Schedulers
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import org.prauga.messages.R
import org.prauga.messages.carrier.CarrierMmsConfig
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.base.QkViewModel
import org.prauga.messages.common.base.Selection
import org.prauga.messages.common.util.ClipboardUtils
import org.prauga.messages.common.util.MessageDetailsFormatter
import org.prauga.messages.common.util.extensions.makeToast
import org.prauga.messages.common.widget.MicInputCloudView
import org.prauga.messages.common.widget.QkContextMenuRecyclerView
import org.prauga.messages.compat.SubscriptionManagerCompat
import org.prauga.messages.extensions.asObservable
import org.prauga.messages.extensions.isImage
import org.prauga.messages.extensions.isSmil
import org.prauga.messages.extensions.isVideo
import org.prauga.messages.extensions.mapNotNull
import org.prauga.messages.interactor.AddScheduledMessage
import org.prauga.messages.interactor.CancelDelayedMessage
import org.prauga.messages.interactor.DeleteMessages
import org.prauga.messages.interactor.DownloadMms
import org.prauga.messages.interactor.MarkRead
import org.prauga.messages.interactor.RetrySending
import org.prauga.messages.interactor.SaveImage
import org.prauga.messages.interactor.SendDelayedMessageNow
import org.prauga.messages.interactor.SendMessage
import org.prauga.messages.manager.ActiveConversationManager
import org.prauga.messages.manager.BillingManager
import org.prauga.messages.manager.PermissionManager
import org.prauga.messages.model.Attachment
import org.prauga.messages.model.Conversation
import org.prauga.messages.model.Message
import org.prauga.messages.model.MessageSelection
import org.prauga.messages.model.MmsPart
import org.prauga.messages.model.Recipient
import org.prauga.messages.model.appendMessageText
import org.prauga.messages.repository.ContactRepository
import org.prauga.messages.repository.ConversationRepository
import org.prauga.messages.repository.EmojiReactionRepository
import org.prauga.messages.repository.MessageRepository
import org.prauga.messages.repository.ScheduledMessageRepository
import org.prauga.messages.util.ActiveSubscriptionObservable
import org.prauga.messages.util.FileUtils
import org.prauga.messages.util.PhoneNumberUtils
import org.prauga.messages.util.Preferences
import org.prauga.messages.util.SmsSettings
import org.prauga.messages.util.runAfter
import org.prauga.messages.util.tryOrNull
import timber.log.Timber

/** The clipboard goes through a Binder transaction, which fails above about 1 MB */
private const val MAX_COPY_CHARS = 250_000

private const val SEARCH_HIGHLIGHT_MILLIS = 1500L

private data class SendDraft(
    val body: String,
    val state: ComposeState,
    val conversationId: Long,
    val addresses: List<String>,
)

class ComposeViewModel
@Inject
constructor(
    @Named("query") private val query: String,
    @Named("threadId") private val threadId: Long,
    @Named("messageId") private val messageId: Long,
    @Named("addresses") private val addresses: List<String>,
    @Named("text") private val sharedText: String,
    @Named("attachments") val sharedAttachments: List<Attachment>,
    @Named("mode") private val mode: String,
    @Named("subscriptionId") val sharedSubscriptionId: Int,
    @Named("sendAsGroup") val sharedSendAsGroup: Boolean?,
    @Named("scheduleDateTime") val sharedScheduledDateTime: Long,
    private val contactRepo: ContactRepository,
    private val context: Context,
    private val activeConversationManager: ActiveConversationManager,
    private val addScheduledMessage: AddScheduledMessage,
    private val billingManager: BillingManager,
    private val cancelMessage: CancelDelayedMessage,
    private val sendDelayedMessageNow: SendDelayedMessageNow,
    private val conversationRepo: ConversationRepository,
    private val deleteMessages: DeleteMessages,
    private val downloadMms: DownloadMms,
    private val markRead: MarkRead,
    private val messageDetailsFormatter: MessageDetailsFormatter,
    private val messageRepo: MessageRepository,
    private val reactions: EmojiReactionRepository,
    private val scheduledMessageRepo: ScheduledMessageRepository,
    private val navigator: Navigator,
    private val permissionManager: PermissionManager,
    private val phoneNumberUtils: PhoneNumberUtils,
    private val prefs: Preferences,
    private val smsSettings: SmsSettings,
    private val retrySending: RetrySending,
    private val sendMessage: SendMessage,
    private val subscriptionManager: SubscriptionManagerCompat,
    private val saveImage: SaveImage,
) :
    QkViewModel<ComposeView, ComposeState>(
        ComposeState(
            editingMode = threadId == 0L && addresses.isEmpty(),
            threadId = threadId,
            query = query,
        )
    ) {
    private val chipsReducer: Subject<(List<Recipient>) -> List<Recipient>> =
        PublishSubject.create()
    private val conversation: Subject<Conversation> = BehaviorSubject.create()
    private val messages: Subject<List<Message>> = BehaviorSubject.create()
    private val selectedChips: Subject<List<Recipient>> = BehaviorSubject.createDefault(listOf())
    private val searchResults: Subject<List<Message>> = BehaviorSubject.create()
    private val searchSelection: Subject<Long> = BehaviorSubject.createDefault(-1)

    private var shouldShowContacts = threadId == 0L && addresses.isEmpty()
    private var showScheduledToast = false

    private var bluetoothMicManager: BluetoothMicManager? = null

    init {
        // set shared subscription into state if set
        subscriptionManager.activeSubscriptionInfoList
            .firstOrNull { it.subscriptionId == sharedSubscriptionId }
            ?.let { newState { copy(subscription = it) } }

        // set shared scheduled datetime into state if set
        if (sharedScheduledDateTime != 0L) newState { copy(scheduled = sharedScheduledDateTime) }

        // set shared sendAsGroup into state if set
        if (sharedSendAsGroup != null) newState { copy(sendAsGroup = sharedSendAsGroup) }

        // set shared attachments into state
        newState { copy(attachments = sharedAttachments) }

        val initialConversation =
            threadId
                .takeIf { it != 0L }
                ?.let { id ->
                    val updates = conversationRepo.getConversationAsync(id).asObservable()
                    conversationRepo.getConversation(id)?.let { now ->
                        Observable.just(now).concatWith(updates)
                    } ?: updates
                } ?: Observable.empty()

        val selectedConversation =
            selectedChips
                .skipWhile { recipients -> recipients.isEmpty() }
                .map { recipients -> recipients.map { it.address } }
                .distinctUntilChanged()
                .observeOn(Schedulers.io()) // background thread for possible long telephony running
                .doOnNext { addresses -> conversationRepo.getOrCreateConversation(addresses) }
                .observeOn(AndroidSchedulers.mainThread())
                .switchMap { addresses ->
                    conversationRepo
                        .getConversations(false)
                        .asObservable()
                        .filter { conversations -> conversations.isLoaded }
                        .mapNotNull { conversationRepo.getConversation(addresses)?.id }
                        .distinctUntilChanged()
                        .switchMap { conversationId ->
                            conversationRepo.getConversationAsync(conversationId).asObservable()
                        }
                }

        // Merges two potential conversation sources (constructor threadId and contact selection)
        // into a single stream of conversations. If the conversation was deleted, notify the
        // activity to shut down
        disposables +=
            selectedConversation
                .mergeWith(initialConversation)
                .filter { it.isLoaded }
                .filter { it.isValid.also { if (!it) newState { copy(hasError = true) } } }
                .subscribe(conversation::onNext)

        if (addresses.isNotEmpty())
            selectedChips.onNext(addresses.map { address -> Recipient(address = address) })

        disposables +=
            chipsReducer
                .scan(listOf<Recipient>()) { previousState, reducer -> reducer(previousState) }
                .doOnNext { chips -> newState { copy(selectedChips = chips) } }
                .skipUntil(state.filter { state -> state.editingMode })
                .takeUntil(state.filter { state -> !state.editingMode })
                .subscribe(selectedChips::onNext)

        // When the conversation changes, mark read, and update the recipientId and the messages for
        // the adapter
        disposables +=
            conversation
                .distinctUntilChanged { conversation -> conversation.id }
                .observeOn(AndroidSchedulers.mainThread())
                .map { conversation ->
                    val messages = messageRepo.getMessagesSync(conversation.id)
                    newState {
                        copy(threadId = conversation.id, messages = Pair(conversation, messages))
                    }
                    messages
                }
                .switchMap { messages -> messages.asObservable() }
                .subscribe(messages::onNext)

        disposables +=
            conversation
                .map { conversation -> conversation.getTitle() }
                .distinctUntilChanged()
                .subscribe { title -> newState { copy(conversationtitle = title) } }

        disposables +=
            Observables.combineLatest(
                    prefs.sendAsGroup.asObservable(),
                    state
                        .map { state -> state.subscription?.subscriptionId ?: -1 }
                        .distinctUntilChanged(),
                ) { _, subId ->
                    smsSettings.groupMessaging(subId) to groupMmsAllowed(subId)
                }
                .distinctUntilChanged()
                .subscribe { (enabled, allowed) ->
                    newState { copy(sendAsGroup = enabled, groupMmsAllowed = allowed) }
                }

        disposables +=
            conversation
                .map { conversation -> conversation.id }
                .distinctUntilChanged()
                .withLatestFrom(state) { id, state -> messageRepo.getMessages(id, state.query) }
                .switchMap { messages -> messages.asObservable() }
                .takeUntil(state.map { it.query }.filter { it.isEmpty() })
                .filter { messages -> messages.isLoaded }
                .filter { messages -> messages.isValid }
                .subscribe(searchResults::onNext)

        // on conversation change/init, work out how many non-me participants of the conversation
        // have a valid address (subscriber number) for replying/sending to
        disposables +=
            conversation
                .distinctUntilChanged { conversation -> conversation.id }
                .observeOn(AndroidSchedulers.mainThread())
                .map { conversation ->
                    var possibleNumbers = 0
                    conversation.recipients.forEach { recipient ->
                        if (phoneNumberUtils.isPossibleNumber(recipient.address)) ++possibleNumbers
                    }
                    possibleNumbers to conversation.recipients.any { isDialable(it.address) }
                }
                .subscribe { (validRecipientNumbers, canCall) ->
                    newState {
                        copy(validRecipientNumbers = validRecipientNumbers, canCall = canCall)
                    }
                }

        disposables +=
            Observables.combineLatest<Long, List<Message>, Unit>(searchSelection, searchResults) {
                    selected,
                    messages ->
                    if (selected == -1L) {
                        messages.lastOrNull()?.let { message -> searchSelection.onNext(message.id) }
                    } else {
                        val position = messages.indexOfFirst { it.id == selected } + 1
                        newState {
                            copy(searchSelectionPosition = position, searchResults = messages.size)
                        }
                    }
                    Unit
                }
                .subscribe()

        val latestSubId =
            messages.map { messages -> messages.lastOrNull()?.subId ?: -1 }.distinctUntilChanged()

        val subscriptions = ActiveSubscriptionObservable(subscriptionManager)
        disposables +=
            Observables.combineLatest(latestSubId, subscriptions) { subId, subs ->
                    val sub =
                        if (subs.size > 1)
                            SubscriptionManagerCompat.preferredSubscription(
                                subs,
                                subId,
                                subscriptionManager.defaultSmsSubscriptionId,
                            )
                        else null
                    newState { copy(subscription = sub) }
                }
                .subscribe()

        // checks if there are any scheduled messages in convo
        disposables +=
            conversation
                .distinctUntilChanged { conversation -> conversation.id }
                .observeOn(AndroidSchedulers.mainThread())
                .switchMap { conversation ->
                    scheduledMessageRepo
                        .getScheduledMessagesForConversation(conversation.id)
                        .asFlowable()
                        .toObservable()
                }
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe { liveResults ->
                    val hasAny = liveResults.isNotEmpty()
                    newState { copy(hasScheduledMessages = hasAny) }
                }

        // actions
        if (mode == "scheduling") newState { copy(scheduling = true) }
    }

    @SuppressLint("StringFormatInvalid")
    override fun bindView(view: ComposeView) {
        super.bindView(view)

        if (threadId != 0L && !permissionManager.isDefaultSms()) {
            view.requestDefaultSms()
            newState { copy(hasError = true) }
            return
        }

        // Scroll to specific message if messageId was provided
        if (messageId != 0L) {
            disposables +=
                messages
                    .filter { it.isNotEmpty() }
                    .take(1)
                    .observeOn(AndroidSchedulers.mainThread())
                    .autoDispose(view.scope())
                    .subscribe {
                        view.scrollToMessage(messageId)
                        newState {
                            if (query.isEmpty()) copy(searchSelectionId = messageId) else this
                        }
                    }

            disposables +=
                messages
                    .filter { it.isNotEmpty() }
                    .take(1)
                    .delay(SEARCH_HIGHLIGHT_MILLIS, TimeUnit.MILLISECONDS)
                    .observeOn(AndroidSchedulers.mainThread())
                    .autoDispose(view.scope())
                    .subscribe {
                        newState {
                            if (query.isEmpty() && searchSelectionId == messageId) {
                                copy(searchSelectionId = -1)
                            } else {
                                this
                            }
                        }
                    }
        }

        val sharing = (sharedText.isNotEmpty() || sharedAttachments.isNotEmpty())
        if (shouldShowContacts) {
            shouldShowContacts = false
            view.showContacts(sharing, selectedChips.blockingFirst())
        }

        view.chipsSelectedIntent
            .withLatestFrom(selectedChips) { hashmap, chips ->
                // Filter out any numbers that are already selected
                hashmap.filter { (address) ->
                    chips.none { recipient -> phoneNumberUtils.compare(address, recipient.address) }
                }
            }
            .filter { hashmap -> hashmap.isNotEmpty() }
            .map { hashmap ->
                hashmap.map { (address, lookupKey) ->
                    conversationRepo
                        .getRecipients()
                        .asSequence()
                        .filter { recipient -> recipient.contact?.lookupKey == lookupKey }
                        .firstOrNull { recipient ->
                            phoneNumberUtils.compare(recipient.address, address)
                        }
                        ?: Recipient(
                            address = address,
                            contact = lookupKey?.let(contactRepo::getUnmanagedContact),
                        )
                }
            }
            .withLatestFrom(selectedChips) { chips, selected ->
                val limit =
                    tryOrNull { CarrierMmsConfig.get(context, -1).recipientLimit } ?: Int.MAX_VALUE
                val room = (limit - selected.size).coerceAtLeast(0)
                if (chips.size > room) {
                    context.makeToast(context.getString(R.string.compose_recipient_limit, limit))
                }
                chips.take(room)
            }
            .autoDispose(view.scope())
            .subscribe { chips ->
                chipsReducer.onNext { list -> list + chips }
                view.showKeyboard()
            }

        // Set the contact suggestions list to visible when the add button is pressed
        view.optionsItemIntent
            .filter { it == R.id.add }
            .withLatestFrom(selectedChips) { _, chips ->
                newState {
                    copy(saveDraft = false)
                } // do not save draft on next activity invisibility
                view.showContacts(sharing, chips)
            }
            .autoDispose(view.scope())
            .subscribe()

        // Update the list of selected contacts when a new contact is selected or an existing one is
        // deselected
        view.chipDeletedIntent.autoDispose(view.scope()).subscribe { contact ->
            chipsReducer.onNext { contacts ->
                val result = contacts.filterNot { it == contact }
                if (result.isEmpty()) {
                    view.showContacts(sharing, result)
                }
                result
            }
        }

        // When the menu is loaded, trigger a new state so that the menu options can be rendered
        // correctly
        view.menuReadyIntent.autoDispose(view.scope()).subscribe { newState { copy() } }

        // Show scheduled messages
        view.optionsItemIntent
            .filter { it == R.id.viewScheduledMessages }
            .withLatestFrom(state, conversation)
            .autoDispose(view.scope())
            .subscribe { (_, _, conversation) -> navigator.showScheduled(conversation.id) }

        // toggle select all / select none
        view.optionsItemIntent
            .filter { it == R.id.select_all }
            .autoDispose(view.scope())
            .subscribe { view.toggleSelectAll() }

        // Open the phone dialer if the call button is clicked
        view.optionsItemIntent
            .filter { it == R.id.call }
            .withLatestFrom(state, conversation)
            .mapNotNull { (_, state, conversation) ->
                state.messages
                    ?.second
                    ?.lastOrNull { !it.isMe() && isDialable(it.address) }
                    ?.address // most recent non-me msg address
                ?: conversation.recipients
                        .firstOrNull { isDialable(it.address) }
                        ?.address // first recipient in convo
            }
            .autoDispose(view.scope())
            .subscribe { navigator.makePhoneCall(it) }

        // Open the conversation settings if info button is clicked
        view.optionsItemIntent
            .filter { it == R.id.info }
            .withLatestFrom(conversation) { _, conversation -> conversation }
            .autoDispose(view.scope())
            .subscribe { conversation -> navigator.showConversationInfo(conversation.id) }

        // Copy the message contents
        view.optionsItemIntent
            .filter { it == R.id.copy }
            .withLatestFrom(view.messagesSelectedIntent, conversation) { _, selection, conversation
                ->
                val text = StringBuilder()
                appendSelectedText(selection.of(conversation), text) {
                    text.length < MAX_COPY_CHARS
                }
                ClipboardUtils.copy(context, text.toString())
            }
            .autoDispose(view.scope())
            .subscribe { view.clearSelection() }

        // share the message text contents
        view.optionsItemIntent
            .filter { it == R.id.share }
            .withLatestFrom(view.messagesSelectedIntent, conversation) { _, selection, conversation
                ->
                selection.of(conversation)
            }
            .observeOn(Schedulers.io())
            .mapNotNull { selection ->
                val filename =
                    "$SAVED_MESSAGE_TEXT_FILE_PREFIX${
                    SimpleDateFormat(
                        "yyyy-MM-dd-HH-mm-ss",
                        Locale.getDefault(),
                    ).format(System.currentTimeMillis())
                }.txt"

                val mimeType = "${MimeTypes.BASE_TYPE_TEXT}/plain"

                // save all messages text to a file in cache
                val (uri, e) =
                    FileUtils.createAndWrite(
                        context,
                        FileUtils.Companion.Location.Cache,
                        filename,
                        mimeType,
                    ) { stream ->
                        stream.bufferedWriter().let { writer ->
                            appendSelectedText(selection, writer)
                            writer.flush()
                        }
                    }

                if (e is Exception) Pair(filename, e)
                else {
                    // share file from cache
                    navigator.viewFile(
                        FileProvider.getUriForFile(
                            context,
                            "org.prauga.messages.messagesText",
                            uri.toFile(),
                        ),
                        mimeType,
                    )

                    Pair(filename, null)
                }
            }
            .observeOn(AndroidSchedulers.mainThread())
            .map { (filename, e) ->
                if (e is Exception)
                    Toast.makeText(
                            context,
                            context.getString(R.string.messages_text_share_file_error),
                            Toast.LENGTH_LONG,
                        )
                        .show()
                        .also { Timber.e("Error writing to messages text cache file", e) }
                else Timber.d("Created and shared messages text file: $filename", e)
            }
            .autoDispose(view.scope())
            .subscribe { view.clearSelection() }

        // Show the message details
        view.optionsItemIntent
            .filter { it == R.id.details }
            .withLatestFrom(view.messagesSelectedIntent, conversation) { _, selection, conversation
                ->
                selection.of(conversation)
            }
            .mapNotNull { selection -> firstSelectedId(selection).also { view.clearSelection() } }
            .mapNotNull(messageRepo::getMessage)
            .map(messageDetailsFormatter::format)
            .autoDispose(view.scope())
            .subscribe { view.showDetails(it) }

        view.reactionSelectedIntent
            .withLatestFrom(conversation, state) { selection, convo, state ->
                Triple(selection, convo, state)
            }
            .autoDispose(view.scope())
            .subscribe { (selection, convo, currentState) ->
                val validConvo = convo.takeIf { it.isValid }
                val targetMessage = messageRepo.getMessage(selection.messageId) ?: return@subscribe
                if (
                    targetMessage.isMe() ||
                        targetMessage.isEmojiReaction ||
                        currentState.validRecipientNumbers == 0
                ) {
                    return@subscribe
                }

                if (!permissionManager.isDefaultSms()) {
                    view.requestDefaultSms()
                    return@subscribe
                }

                if (!permissionManager.hasSendSms()) {
                    view.requestSmsPermission()
                    return@subscribe
                }

                val subId = currentState.subscription?.subscriptionId ?: -1
                val addresses =
                    when {
                        validConvo != null && validConvo.recipients.isNotEmpty() ->
                            validConvo.recipients.map { it.address }
                        else -> listOf(targetMessage.address)
                    }
                if (addresses.size > 1 && !groupMmsAllowed(subId)) return@subscribe

                val body =
                    reactions.buildOutgoingReactionBody(
                        selection.emoji,
                        targetMessage.getText(false),
                        selection.isRemoval,
                    ) ?: return@subscribe

                val params =
                    SendMessage.Params(
                        subId,
                        validConvo?.id?.takeIf { it != 0L } ?: targetMessage.threadId,
                        addresses,
                        body,
                        listOf(),
                        0,
                        applySignature = false,
                        applySimpleCharacters = false,
                    )

                sendMessage.execute(params) { view.clearSelection() }
            }

        // Show the delete message dialog if one or more messages selected
        view.optionsItemIntent
            .filter { it == R.id.delete }
            .withLatestFrom(view.messagesSelectedIntent) { _, selection -> selection }
            .filter { selection -> selection.count > 0 }
            .filter { permissionManager.isDefaultSms().also { if (!it) view.requestDefaultSms() } }
            .autoDispose(view.scope())
            .subscribe { view.showDeleteDialog(it) }

        // show the clear current message dialog if no messages selected
        view.optionsItemIntent
            .filter { it == R.id.delete }
            .withLatestFrom(state) { _, state -> state }
            .filter { it.selectedMessages == 0 }
            .autoDispose(view.scope())
            .subscribe { view.showClearCurrentMessageDialog() }

        // Forward the message
        view.optionsItemIntent
            .filter { it == R.id.forward }
            .withLatestFrom(view.messagesSelectedIntent, conversation) { _, selection, conversation
                ->
                selection.of(conversation)
            }
            .autoDispose(view.scope())
            .subscribe { selection ->
                firstSelectedId(selection)?.let { id ->
                    messageRepo.getMessage(id)?.let { message ->
                        navigator.showCompose(
                            message.getText(),
                            message.parts.filter { !it.isSmil() }.mapNotNull { it.getUri() },
                        )
                        view.clearSelection()
                    }
                }
            }

        view.replyIntent
            .mapNotNull { id -> messageRepo.getMessage(id)?.takeIf(ReplyQuote::canQuote) }
            .withLatestFrom(conversation) { message, conversation ->
                val name =
                    if (message.isMe()) null
                    else
                        conversation.recipients
                            .firstOrNull { recipient ->
                                phoneNumberUtils.compare(recipient.address, message.address)
                            }
                            ?.getDisplayName() ?: message.address
                ReplyTarget(message.id, name, ReplyQuote.snippet(context, message))
            }
            .autoDispose(view.scope())
            .subscribe { target ->
                newState { copy(replyTo = target) }
                view.focusMessage()
                view.showKeyboard()
            }

        view.replyCancelIntent.autoDispose(view.scope()).subscribe {
            newState { copy(replyTo = null) }
        }

        view.messageMenuIntent.autoDispose(view.scope()).subscribe { (itemId, messageId) ->
            val selection = Selection(picked = setOf(messageId), count = 1)
            when (itemId) {
                R.id.delete ->
                    if (permissionManager.isDefaultSms()) view.showDeleteDialog(selection)
                    else view.requestDefaultSms()

                R.id.forward ->
                    messageRepo.getMessage(messageId)?.let { message ->
                        navigator.showCompose(
                            message.getText(),
                            message.parts.filter { !it.isSmil() }.mapNotNull { it.getUri() },
                        )
                    }

                R.id.show_status -> view.expandMessages(selection)
            }
        }

        // expand message to show additional info
        view.optionsItemIntent
            .filter { it == R.id.show_status }
            .withLatestFrom(view.messagesSelectedIntent) { _, selection -> selection }
            .autoDispose(view.scope())
            .subscribe { selection ->
                view.expandMessages(selection)
                view.clearSelection()
            }

        // Show the previous search result
        view.optionsItemIntent
            .filter { it == R.id.previous }
            .withLatestFrom(searchSelection, searchResults) { _, selection, messages ->
                val currentPosition = messages.indexOfFirst { it.id == selection }
                if (currentPosition <= 0L) messages.lastOrNull()?.id ?: -1
                else messages.getOrNull(currentPosition - 1)?.id ?: -1
            }
            .filter { id -> id != -1L }
            .autoDispose(view.scope())
            .subscribe(searchSelection)

        // Show the next search result
        view.optionsItemIntent
            .filter { it == R.id.next }
            .withLatestFrom(searchSelection, searchResults) { _, selection, messages ->
                val currentPosition = messages.indexOfFirst { it.id == selection }
                if (currentPosition >= messages.size - 1) messages.firstOrNull()?.id ?: -1
                else messages.getOrNull(currentPosition + 1)?.id ?: -1
            }
            .filter { id -> id != -1L }
            .autoDispose(view.scope())
            .subscribe(searchSelection)

        // Clear the search
        view.optionsItemIntent
            .filter { it == R.id.clear }
            .autoDispose(view.scope())
            .subscribe { newState { copy(query = "", searchSelectionId = -1) } }

        // message part context menu item selected - save
        view.contextItemIntent
            .filter { it.itemId == R.id.save }
            .filter {
                permissionManager.hasStorage().also { if (!it) view.requestStoragePermission() }
            }
            .autoDispose(view.scope())
            .subscribe {
                val menuInfo =
                    it.menuInfo as QkContextMenuRecyclerView.ContextMenuInfo<Long, MmsPart>
                if (menuInfo.viewHolderValue != null)
                    saveImage.execute(menuInfo.viewHolderValue.id) {
                        context.makeToast(R.string.gallery_toast_saved)
                    }
            }

        // message part context menu item selected - share
        view.contextItemIntent
            .filter { it.itemId == R.id.share }
            .autoDispose(view.scope())
            .subscribe {
                val menuInfo =
                    it.menuInfo as QkContextMenuRecyclerView.ContextMenuInfo<Long, MmsPart>
                if (menuInfo.viewHolderValue != null)
                    navigator.shareFile(
                        MmsPartProvider.getUriForMmsPartId(
                            menuInfo.viewHolderValue.id,
                            menuInfo.viewHolderValue.getBestFilename(),
                        ),
                        menuInfo.viewHolderValue.type,
                    )
            }

        // message part context menu item selected - forward
        view.contextItemIntent
            .filter { it.itemId == R.id.forward }
            .autoDispose(view.scope())
            .subscribe {
                val menuInfo =
                    it.menuInfo as QkContextMenuRecyclerView.ContextMenuInfo<Long, MmsPart>
                if (menuInfo.viewHolderValue != null)
                    navigator.showCompose("", listOf(menuInfo.viewHolderValue.getUri()))
            }

        // message part context menu item selected - open externally
        view.contextItemIntent
            .filter { it.itemId == R.id.openExternally }
            .autoDispose(view.scope())
            .subscribe {
                val menuInfo =
                    it.menuInfo as QkContextMenuRecyclerView.ContextMenuInfo<Long, MmsPart>
                if (menuInfo.viewHolderValue != null)
                    navigator.viewFile(
                        MmsPartProvider.getUriForMmsPartId(
                            menuInfo.viewHolderValue.id,
                            menuInfo.viewHolderValue.getBestFilename(),
                        ),
                        menuInfo.viewHolderValue.type,
                    )
            }

        // Toggle the group sending mode
        view.sendAsGroupIntent
            .withLatestFrom(state) { _, state -> state.sendAsGroup }
            .autoDispose(view.scope())
            .subscribe { sendAsGroup -> prefs.sendAsGroup.set(!sendAsGroup) }

        // Scroll to search position
        searchSelection
            .filter { id -> id != -1L }
            .doOnNext { id -> newState { copy(searchSelectionId = id) } }
            .autoDispose(view.scope())
            .subscribe(view::scrollToMessage)

        // Theme changes
        prefs.keyChanges
            .filter { key -> key.contains("theme") }
            .doOnNext { view.themeChanged() }
            .autoDispose(view.scope())
            .subscribe()

        // Media attachment clicks
        view.messagePartClickIntent
            .mapNotNull(messageRepo::getPart)
            .filter { part -> part.isImage() || part.isVideo() }
            .autoDispose(view.scope())
            .subscribe { part -> navigator.showMedia(part.id) }

        // Non-media attachment clicks
        view.messagePartClickIntent
            .mapNotNull(messageRepo::getPart)
            .filter { part -> !part.isImage() && !part.isVideo() }
            .autoDispose(view.scope())
            .subscribe {
                navigator.viewFile(
                    MmsPartProvider.getUriForMmsPartId(it.id, it.getBestFilename()),
                    it.type,
                )
            }

        // Update the State when the message selected count changes
        view.messagesSelectedIntent
            .withLatestFrom(conversation) { selection, conversation ->
                val selected = selection.of(conversation)
                val hasText =
                    selection.count > 0 && anySelected(selected) { it.hasNonWhitespaceText() }

                selection.count to hasText
            }
            .autoDispose(view.scope())
            .subscribe { (count, hasText) ->
                newState {
                    copy(
                        selectedMessages = count,
                        selectedMessagesHaveText = hasText,
                        editingMode = false,
                    )
                }
            }

        // Cancel sending a message
        view.cancelSendingIntent
            .mapNotNull(messageRepo::getMessage)
            .filter { message -> message.date > System.currentTimeMillis() }
            .doOnNext { message -> view.setDraft(message.getText(false)) }
            .autoDispose(view.scope())
            .subscribe { message ->
                cancelMessage.execute(CancelDelayedMessage.Params(message.id, message.threadId))
            }

        // send a delayed message now
        view.sendNowIntent
            .mapNotNull(messageRepo::getMessage)
            .autoDispose(view.scope())
            .subscribe { message ->
                sendDelayedMessageNow.execute(
                    SendDelayedMessageNow.Params(message.id, message.threadId)
                )
            }

        // resend a failed message
        view.resendIntent
            .mapNotNull(messageRepo::getMessage)
            .filter { message -> message.isFailedMessage() }
            .doOnNext { message -> retrySending.execute(message.id) }
            .autoDispose(view.scope())
            .subscribe()

        view.downloadMmsIntent.autoDispose(view.scope()).subscribe { messageId ->
            downloadMms.execute(messageId)
        }

        // Show the message details
        view.messageLinkAskIntent.autoDispose(view.scope()).subscribe {
            view.showMessageLinkAskDialog(it)
        }

        // Set the current conversation
        Observables.combineLatest(
                view.activityVisibleIntent.distinctUntilChanged(),
                conversation
                    .mapNotNull { conversation -> conversation.takeIf { it.isValid }?.id }
                    .distinctUntilChanged(),
            ) { visible, threadId ->
                when (visible) {
                    true -> {
                        activeConversationManager.setActiveConversation(threadId)
                        markRead.execute(listOf(threadId))
                    }

                    false -> activeConversationManager.setActiveConversation(null)
                }
            }
            .autoDispose(view.scope())
            .subscribe()

        // Save draft when the activity goes into the background
        view.activityVisibleIntent
            .filter { visible -> !visible }
            .withLatestFrom(conversation) { _, conversation -> conversation }
            .mapNotNull { conversation -> conversation.takeIf { it.isValid }?.id }
            .observeOn(Schedulers.io())
            .withLatestFrom(view.textChangedIntent, state) { threadId, draftText, state ->
                if (state.saveDraft)
                    conversationRepo.saveDraft(
                        threadId,
                        if (draftText.isNotBlank()) draftText.toString() else "",
                    )

                newState { copy(saveDraft = true) }
            }
            .autoDispose(view.scope())
            .subscribe()

        // Open the attachment options
        view.attachIntent.autoDispose(view.scope()).subscribe {
            newState { copy(attaching = !attaching) }
        }

        // Attach a photo from camera
        view.cameraIntent.autoDispose(view.scope()).subscribe {
            newState { copy(attaching = false) }
            view.requestCamera()
        }

        // pick a photo (specifically) from image provider apps
        view.attachImageFileIntent
            .doOnNext { newState { copy(attaching = false) } }
            .autoDispose(view.scope())
            .subscribe { view.requestGallery("image/*", ComposeView.AttachAFileRequestCode) }

        // pick any file from any provider apps
        view.attachAnyFileIntent
            .doOnNext { newState { copy(attaching = false) } }
            .autoDispose(view.scope())
            .subscribe { view.requestFile() }

        // Choose a time to schedule the message
        view.scheduleIntent
            .doOnNext { newState { copy(attaching = false) } }
            .withLatestFrom(billingManager.upgradeStatus) { _, upgraded -> upgraded }
            .filter { upgraded ->
                upgraded.also {
                    if (!upgraded) view.showQksmsPlusSnackbar(R.string.compose_scheduled_plus)
                }
            }
            .withLatestFrom(state) { _, state -> state.scheduled }
            .autoDispose(view.scope())
            .subscribe { scheduled -> view.requestDatePicker(scheduled) }

        view.scheduleAction
            .take(1)
            .doOnNext { newState { copy(scheduling = false) } }
            .withLatestFrom(state) { _, state -> state.scheduled }
            .autoDispose(view.scope())
            .subscribe { scheduled -> view.requestDatePicker(scheduled) }

        // an attachment was picked by the user
        Observable.merge(
                view.attachAnyFileSelectedIntent.map { uri -> Attachment(context, uri) },
                view.inputContentIntent.map { inputContent ->
                    Attachment(context, inputContent = inputContent)
                },
            )
            .autoDispose(view.scope())
            .subscribe { newState { copy(attachments = attachments + it, attaching = false) } }

        // Set the scheduled time
        view.scheduleSelectedIntent
            .filter { scheduled ->
                (scheduled > System.currentTimeMillis()).also { future ->
                    if (!future) context.makeToast(R.string.compose_scheduled_future)
                }
            }
            .autoDispose(view.scope())
            .subscribe { scheduled -> newState { copy(scheduled = scheduled) } }

        // Attach a contact
        view.attachContactIntent
            .doOnNext { newState { copy(attaching = false) } }
            .autoDispose(view.scope())
            .subscribe { view.requestContact() }

        // Contact was selected for attachment
        view.contactSelectedIntent
            .subscribeOn(Schedulers.io())
            .autoDispose(view.scope())
            .subscribe({
                newState { copy(attachments = attachments + Attachment(context, uri = it)) }
            }) { error ->
                context.makeToast(R.string.compose_contact_error)
                Timber.w(error)
            }

        // Detach an attachment
        view.attachmentDeletedIntent.autoDispose(view.scope()).subscribe {
            newState { copy(attachments = attachments - it) }

            // if the attachment is backed by a local file, delete the file
            it.removeCacheFile(context)
        }

        conversation
            .map { conversation -> conversation.draft }
            .distinctUntilChanged()
            .autoDispose(view.scope())
            .subscribe { draft ->

                // If text was shared into the conversation, it should take priority over the
                // existing draft
                //
                // TODO: Show dialog warning user about overwriting draft
                if (sharedText.isNotBlank()) {
                    view.setDraft(sharedText)
                } else {
                    view.setDraft(draft)
                }
            }

        // set canSend state depending on if there is text input, an attachment or a schedule set
        Observables.combineLatest(
                view.textChangedIntent, // input message text changed
                state
                    .distinctUntilChanged { state -> state.attachments } // attachments changed
                    .map { it.attachments.size }, // number of attachments
                state
                    .distinctUntilChanged { state -> state.scheduled } // schedule set or not
                    .map { it.scheduled },
            )
            .autoDispose(view.scope())
            .subscribe {
                newState {
                    copy(canSend = (it.first.isNotBlank() || (it.second > 0)), scheduled = it.third)
                }
            }

        // Show the remaining character counter when necessary
        Observables.combineLatest(
                view.textChangedIntent,
                state.map { it.replyTo?.snippet.orEmpty() }.distinctUntilChanged(),
                state.map { it.subscription?.subscriptionId ?: -1 }.distinctUntilChanged(),
            ) { draft, replySnippet, subId ->
                val text =
                    if (replySnippet.isNotEmpty()) ReplyQuote.compose(replySnippet, draft.toString())
                    else draft.toString()
                text to subId
            }
            .observeOn(Schedulers.computation())
            .mapNotNull { (text, subId) ->
                val sevenBit =
                    smsSettings.simpleCharacters(subId) &&
                        SimpleCharacters.get(context).canConvertAll(text)
                tryOrNull { SmsMessage.calculateLength(text, sevenBit) }
            }
            .map { array ->
                val messages = array[0]
                val remaining = array[2]

                when {
                    messages <= 1 && remaining > 10 -> ""
                    messages <= 1 && remaining <= 10 -> "$remaining"
                    else -> "$remaining/$messages"
                }
            }
            .distinctUntilChanged()
            .autoDispose(view.scope())
            .subscribe { remaining -> newState { copy(remaining = remaining) } }

        // Cancel the scheduled time
        view.scheduleCancelIntent.autoDispose(view.scope()).subscribe {
            newState { copy(scheduled = 0) }
        }

        // Toggle to the next sim slot
        view.changeSimIntent
            .withLatestFrom(state) { _, state ->
                val subs = subscriptionManager.activeSubscriptionInfoList
                val subIndex =
                    subs.indexOfFirst { it.subscriptionId == state.subscription?.subscriptionId }
                val subscription =
                    when {
                        subIndex == -1 -> null
                        subIndex < subs.size - 1 -> subs[subIndex + 1]
                        else -> subs[0]
                    }

                if (subscription != null) {
                    context.getSystemService<Vibrator>()?.vibrate(40)
                    context.makeToast(
                        context.getString(
                            R.string.compose_sim_changed_toast,
                            subscription.simSlotIndex + 1,
                            subscription.displayName,
                        )
                    )
                }

                newState { copy(subscription = subscription) }
            }
            .autoDispose(view.scope())
            .subscribe()

        // shade clicked
        view.shadeIntent.autoDispose(view.scope()).subscribe {
            newState { copy(attaching = false) }
        }

        // starting or stopping (change state) of audio message ui
        state
            .distinctUntilChanged { state -> state.audioMsgRecording }
            .skip(1) // skip initial value
            .autoDispose(view.scope())
            .subscribe {
                // stop any audio playback (ie from mms attachment or audio recorder)
                QkMediaPlayer.reset()

                // if leaving audio recording mode
                if (!it.audioMsgRecording) {
                    // ensure recording stopped and delete any recording file
                    FileUtils.deleteFile(MediaRecorderManager.stopRecording())
                    view.recordAudioStartStopRecording.onNext(false)
                }
            }

        // starting or stopping the recording of audio
        view.recordAudioStartStopRecording.autoDispose(view.scope()).subscribe {
            // if start recording
            if (it == true) {
                view.recordAudioPlayerVisible.onNext(false) // hide audio player

                // check have permissions to record audio
                if (
                    permissionManager.hasRecordAudio().also {
                        if (!it) view.requestRecordAudioPermission()
                    }
                ) {
                    // create bluetooth mic device manager
                    bluetoothMicManager?.close()
                    bluetoothMicManager =
                        BluetoothMicManager(
                            context,
                            object : BluetoothMicManager.Callbacks {
                                override fun onNoDeviceFound() {
                                    // no bluetooth sco device found, use built-in mic
                                    this.onConnected(null)
                                }

                                override fun onDeviceFound(device: AudioDeviceInfo?) {
                                    // show bluetooth placeholder until bluetooth connected
                                    view.recordAudioMsgRecordVisible.onNext(false)
                                }

                                override fun onConnecting(device: AudioDeviceInfo?) {
                                    /* nothing */
                                }

                                override fun onConnected(device: AudioDeviceInfo?) {
                                    // show record button and chronometer, hide bluetooth
                                    // placeholder
                                    view.recordAudioMsgRecordVisible.onNext(true)
                                    view.recordAudioChronometer.onNext(true) // start chronometer
                                    MediaRecorderManager.startRecording(context, device)
                                }

                                override fun onDisconnected(device: AudioDeviceInfo?) {
                                    // if bluetooth disconnects, stop recording
                                    if (device != null) {
                                        view.recordAudioRecord.onNext(
                                            MicInputCloudView.ViewState.PAUSED_STATE
                                        )
                                    }
                                }
                            },
                        )
                    bluetoothMicManager?.startBluetoothDevice()
                }
            } else {
                // stop recording
                bluetoothMicManager?.close()
                view.recordAudioChronometer.onNext(false) // stop chronometer
                MediaRecorderManager.stopRecording()
            }
        }

        // record an audio message menu item or main mic icon
        view.recordAnAudioMessage.autoDispose(view.scope()).subscribe {
            view.recordAudioStartStopRecording.onNext(true) // start recording
            newState { copy(attaching = false, audioMsgRecording = true) }
        }

        // abort recording audio message button
        view.recordAudioAbort.observeOn(Schedulers.io()).autoDispose(view.scope()).subscribe {
            newState { copy(audioMsgRecording = false) }
        }

        // main record/stop recording audio message button
        view.recordAudioRecord.autoDispose(view.scope()).subscribe {
            if (it == MicInputCloudView.ViewState.PAUSED_STATE) {
                view.recordAudioStartStopRecording.onNext(false) // stop recording
                view.recordAudioPlayerVisible.onNext(true) // show audio player
            } else { // state = start recording
                FileUtils.deleteFile(MediaRecorderManager.uri) // delete old recording file
                view.recordAudioStartStopRecording.onNext(true) // start new recording
            }
        }

        // attach recorded audio message button
        view.recordAudioAttach.autoDispose(view.scope()).subscribe {
            MediaRecorderManager.stopRecording()

            try {
                // create new filename for recorded file because leaving the recording ui
                // will delete the original filename as a catch-all to not leave orphaned files
                val (newUri, e) =
                    FileUtils.create(
                        FileUtils.Companion.Location.Cache,
                        context,
                        "$AUDIO_FILE_PREFIX-${UUID.randomUUID()}$AUDIO_FILE_SUFFIX",
                        "",
                    )
                if (e is Exception) throw e

                if (!FileUtils.renameTo(MediaRecorderManager.uri, newUri)) {
                    FileUtils.deleteFile(newUri)
                    throw IllegalStateException("Unable to move audio recording to $newUri")
                }

                // attach newly named file to message
                newState {
                    copy(
                        audioMsgRecording = false,
                        attachments = attachments + Attachment(context, newUri),
                    )
                }
            } catch (e: Exception) {
                Timber.w(e)
                context.makeToast(R.string.compose_record_audio_msg_attach_error)
            }
        }

        // audio recording player play/pause button
        view.recordAudioPlayerPlayPause.autoDispose(view.scope()).subscribe {
            when (it) {
                QkMediaPlayer.PlayingState.Paused ->
                    view.recordAudioPlayerConfigUI.onNext(QkMediaPlayer.PlayingState.Playing)

                QkMediaPlayer.PlayingState.Playing ->
                    view.recordAudioPlayerConfigUI.onNext(QkMediaPlayer.PlayingState.Paused)

                else -> {
                    if (MediaRecorderManager.uri != Uri.EMPTY) {
                        QkMediaPlayer.setOnPreparedListener {
                            view.recordAudioPlayerConfigUI.onNext(
                                QkMediaPlayer.PlayingState.Playing
                            )
                        }
                        QkMediaPlayer.setOnCompletionListener {
                            view.recordAudioPlayerConfigUI.onNext(
                                QkMediaPlayer.PlayingState.Stopped
                            )
                        }

                        // start the media player play sequence
                        QkMediaPlayer.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .build()
                        )

                        QkMediaPlayer.reset()

                        QkMediaPlayer.setDataSource(context, MediaRecorderManager.uri)

                        QkMediaPlayer.prepareAsync()
                    }
                }
            }
        }

        // Send a message when the send button is clicked, and disable editing mode if it's enabled
        view.sendIntent
            .withLatestFrom(view.textChangedIntent, state, conversation, selectedChips) {
                _,
                body,
                state,
                conversation,
                chips ->
                val validConvo = conversation.takeIf { it.isValid }
                val conversationId = validConvo?.id ?: 0L
                val addresses =
                    when (validConvo != null && validConvo.recipients.isNotEmpty()) {
                        true -> validConvo.recipients.map { it.address }
                        false -> chips.map { chip -> chip.address }
                    }
                SendDraft(body.toString(), state, conversationId, addresses)
            }
            .filter {
                if (!permissionManager.isDefaultSms()) {
                    view.requestDefaultSms()
                    return@filter false
                }
                if (!permissionManager.hasSendSms()) {
                    view.requestSmsPermission()
                    return@filter false
                }
                true
            }
            .observeOn(Schedulers.io())
            .doOnNext { (body, state, conversationId, addresses) ->
                if (state.scheduled in 1..System.currentTimeMillis()) {
                    AndroidSchedulers.mainThread().scheduleDirect {
                        context.makeToast(R.string.compose_scheduled_future)
                        view.requestDatePicker(state.scheduled)
                    }
                    return@doOnNext
                }

                val delay =
                    when (prefs.sendDelay.get()) {
                        Preferences.SEND_DELAY_SHORT -> 3000
                        Preferences.SEND_DELAY_MEDIUM -> 5000
                        Preferences.SEND_DELAY_LONG -> 10000
                        else -> 0
                    }

                if ((delay != 0 || state.scheduled != 0L) && !permissionManager.hasExactAlarms()) {
                    navigator.showExactAlarmsSettings()
                    return@doOnNext
                }

                val subId = state.subscription?.subscriptionId ?: -1
                val sendAsGroup =
                    ((addresses.size > 1) && // if more than one address to send to
                        (!state
                            .editingMode || // and is not a new convo (group msg or not is already
                            // set)
                            state.sendAsGroup) && // or (is a new convo and) send as group is
                        groupMmsAllowed(subId))

                val attachments = state.attachments
                val text =
                    state.replyTo?.let { reply -> ReplyQuote.compose(reply.snippet, body) }
                        ?: body
                val sendCount = if (state.scheduled == 0L && !sendAsGroup) addresses.size else 1
                val onSendComplete =
                    runAfter(sendCount) { attachments.forEach { it.removeCacheFile(context) } }

                when {
                    // Scheduling a message
                    state.scheduled != 0L ->
                        addScheduledMessage
                            .execute(
                                AddScheduledMessage.Params(
                                    state.scheduled,
                                    subId,
                                    addresses,
                                    sendAsGroup,
                                    text,
                                    attachments.map { it.uri.toString() },
                                    conversationId,
                                ),
                                onSendComplete,
                            )
                            .also {
                                newState { copy(scheduled = 0, hasScheduledMessages = true) }
                                showScheduledToast = true
                            }

                    // sending a group message
                    sendAsGroup ->
                        sendMessage.execute(
                            SendMessage.Params(
                                subId,
                                0,
                                addresses,
                                text,
                                attachments,
                                delay,
                            ),
                            onSendComplete,
                        )

                    // sending message to individual address(es)
                    else ->
                        addresses.forEach {
                            sendMessage.execute(
                                SendMessage.Params(
                                    subId,
                                    0,
                                    listOf(it),
                                    text,
                                    attachments,
                                    delay,
                                ),
                                onSendComplete,
                            )
                        }
                }

                val finishing = addresses.size > 1 && state.editingMode && !state.sendAsGroup
                if (showScheduledToast && finishing) {
                    showScheduledToast = false
                    AndroidSchedulers.mainThread().scheduleDirect {
                        context.makeToast(R.string.compose_scheduled_toast)
                    }
                }

                if (state.replyTo != null) newState { copy(replyTo = null) }

                // clear the current message ready for new message composition (or finish()
                // compose activity)
                view.clearCurrentMessageIntent.onNext(
                    ((addresses.size > 1) && // if more than one address to send to
                        state.editingMode && // and is a new convo
                        !state.sendAsGroup) // and is *not* sent as a group
                )
            }
            .observeOn(AndroidSchedulers.mainThread())
            .doOnNext {
                view.focusMessage()
                if (showScheduledToast) {
                    view.showScheduledSnackbar()
                    showScheduledToast = false
                }
            }
            .autoDispose(view.scope())
            .subscribe()

        // View QKSMS+
        view.viewQksmsPlusIntent.autoDispose(view.scope()).subscribe {
            navigator.showQksmsPlusActivity("compose_schedule")
        }

        // Navigate back
        view.optionsItemIntent
            .filter { it == android.R.id.home }
            .map {}
            .mergeWith(view.backPressedIntent)
            .withLatestFrom(state) { _, state ->
                when {
                    state.selectedMessages > 0 -> view.clearSelection()
                    state.attaching -> newState { copy(attaching = false) }
                    state.audioMsgRecording -> newState { copy(audioMsgRecording = false) }
                    else -> newState { copy(hasError = true) }
                }
            }
            .autoDispose(view.scope())
            .subscribe()

        // Delete the message
        view.confirmDeleteIntent
            .withLatestFrom(conversation, state) { selection, conversation, state ->
                Triple(selection, conversation, state)
            }
            .autoDispose(view.scope())
            .subscribe { (selection, conversation, state) ->
                val remainingMessages = state.messages?.second?.size ?: 0
                val deletingLastMessage =
                    remainingMessages > 0 && remainingMessages <= selection.count

                val params =
                    DeleteMessages.Params(
                        emptyList(),
                        conversation.id,
                        selection = selection.of(conversation),
                    )
                deleteMessages.execute(params) {
                    if (deletingLastMessage) {
                        newState { copy(hasError = true) }
                    }
                }

                view.clearSelection()
            }

        // clear the current message schedule, text and attachments
        // attachment files are deleted by the send itself once it no longer needs them
        view.clearCurrentMessageIntent
            .observeOn(AndroidSchedulers.mainThread())
            .autoDispose(view.scope())
            .subscribe { hasError ->
                view.setDraft("")
                newState {
                    copy(
                        editingMode = false,
                        hasError =
                            hasError, // hasError being kinda misused to finish() compose activity
                        attachments = listOf(),
                        scheduled = 0,
                        replyTo = null,
                    )
                }
            }
    }

    private fun groupMmsAllowed(subId: Int): Boolean =
        tryOrNull { CarrierMmsConfig.get(context, subId).groupMmsEnabled } ?: true

    private fun isDialable(address: String): Boolean =
        address.none { it.isLetter() } && phoneNumberUtils.isPossibleNumber(address)

    private fun Selection.of(conversation: Conversation) =
        MessageSelection(conversation.id, upToId = upToId, except = except, picked = picked)

    private fun firstSelectedId(selection: MessageSelection): Long? {
        if (selection.upToId == 0L) return selection.picked.firstOrNull()
        var id: Long? = null
        messageRepo.forEachMessage(selection) { message ->
            id = message.id
            false
        }
        return id
    }

    private fun anySelected(selection: MessageSelection, predicate: (Message) -> Boolean): Boolean {
        var found = false
        messageRepo.forEachMessage(selection) { message ->
            found = predicate(message)
            !found
        }
        return found
    }

    /** Appends the selected messages' text, oldest first, while [more] */
    private fun appendSelectedText(
        selection: MessageSelection,
        out: Appendable,
        more: () -> Boolean = { true },
    ) {
        var previous: Message? = null
        messageRepo.forEachMessage(selection) { message ->
            out.appendMessageText(previous, message)
            previous = message
            more()
        }
    }
}
