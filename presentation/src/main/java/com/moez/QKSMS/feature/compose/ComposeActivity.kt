/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose

import android.Manifest
import android.animation.LayoutTransition
import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.text.format.DateFormat
import android.view.ContextMenu
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.SeekBar
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.TooltipCompat
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.forEach
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import com.google.android.flexbox.FlexboxLayoutManager
import com.google.android.material.snackbar.Snackbar
import com.jakewharton.rxbinding2.view.clicks
import com.jakewharton.rxbinding2.widget.textChanges
import com.moez.QKSMS.common.QkMediaPlayer
import com.uber.autodispose.ObservableSubscribeProxy
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import dagger.android.AndroidInjection
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.disposables.Disposable
import io.reactivex.schedulers.Schedulers
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.ViewModelFactory
import org.prauga.messages.common.base.QkThemedActivity
import org.prauga.messages.common.base.Selection
import org.prauga.messages.common.util.DateFormatter
import org.prauga.messages.common.util.extensions.autoScrollToStart
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.common.util.extensions.hideKeyboard
import org.prauga.messages.common.util.extensions.resolveThemeColor
import org.prauga.messages.common.util.extensions.scrapViews
import org.prauga.messages.common.util.extensions.setBackgroundTint
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.common.util.extensions.setVisible
import org.prauga.messages.common.util.extensions.showKeyboard
import org.prauga.messages.common.widget.MicInputCloudView
import org.prauga.messages.databinding.ComposeActivityBinding
import org.prauga.messages.extensions.mapNotNull
import org.prauga.messages.feature.compose.editing.ChipsAdapter
import org.prauga.messages.feature.contacts.ContactsActivity
import org.prauga.messages.model.Attachment
import org.prauga.messages.model.Recipient
import timber.log.Timber

class ComposeActivity :
    QkThemedActivity<ComposeActivityBinding>(ComposeActivityBinding::inflate), ComposeView {

    @Inject lateinit var composeAttachmentAdapter: ComposeAttachmentAdapter
    @Inject lateinit var chipsAdapter: ChipsAdapter
    @Inject lateinit var dateFormatter: DateFormatter
    @Inject lateinit var messageAdapter: MessagesAdapter
    @Inject lateinit var navigator: Navigator
    @Inject lateinit var viewModelFactory: ViewModelFactory

    override val activityVisibleIntent: Subject<Boolean> = PublishSubject.create()
    override val chipsSelectedIntent: Subject<HashMap<String, String?>> = PublishSubject.create()
    override val chipDeletedIntent: Subject<Recipient> by lazy { chipsAdapter.chipDeleted }
    override val menuReadyIntent: Observable<Unit> = menu.map { Unit }
    override val optionsItemIntent: Subject<Int> = PublishSubject.create()
    private var avatarThreadId = -1L
    override val contextItemIntent: Subject<MenuItem> = PublishSubject.create()
    override val scheduleAction: Subject<Boolean> = PublishSubject.create()
    override val sendAsGroupIntent by lazy { binding.sendAsGroupBackground.clicks() }
    override val messagePartClickIntent: Subject<Long> by lazy { messageAdapter.partClicks }
    override val messagePartContextMenuRegistrar: Subject<View> by lazy {
        messageAdapter.partContextMenuRegistrar
    }
    override val messagesSelectedIntent by lazy { messageAdapter.selections }
    override val cancelSendingIntent: Subject<Long> by lazy { messageAdapter.cancelSendingClicks }
    override val sendNowIntent: Subject<Long> by lazy { messageAdapter.sendNowClicks }
    override val resendIntent: Subject<Long> by lazy { messageAdapter.resendClicks }
    override val downloadMmsIntent: Subject<Long> by lazy { messageAdapter.downloadClicks }
    override val attachmentDeletedIntent: Subject<Attachment> by lazy {
        composeAttachmentAdapter.attachmentDeleted
    }
    override val textChangedIntent by lazy { binding.message.textChanges() }
    override val attachIntent by lazy {
        Observable.merge(binding.attach.clicks(), binding.shadeBackground.clicks())
    }
    override val cameraIntent by lazy {
        Observable.merge(binding.camera.clicks(), binding.cameraLabel.clicks())
    }
    override val attachImageFileIntent by lazy {
        Observable.merge(binding.gallery.clicks(), binding.galleryLabel.clicks())
    }
    override val attachAnyFileIntent by lazy {
        Observable.merge(binding.attachAFileIcon.clicks(), binding.attachAFileLabel.clicks())
    }
    override val scheduleIntent by lazy {
        Observable.merge(
            binding.schedule.clicks(),
            binding.scheduleLabel.clicks(),
            binding.scheduledTime.clicks(),
        )
    }
    override val attachContactIntent by lazy {
        Observable.merge(binding.contact.clicks(), binding.contactLabel.clicks())
    }
    override val attachAnyFileSelectedIntent: Subject<Uri> = PublishSubject.create()
    override val contactSelectedIntent: Subject<Uri> = PublishSubject.create()
    override val inputContentIntent by lazy { binding.message.inputContentSelected }
    override val scheduleSelectedIntent: Subject<Long> = PublishSubject.create()
    override val changeSimIntent by lazy { binding.sim.clicks() }
    override val scheduleCancelIntent by lazy { binding.scheduledCancel.clicks() }
    override val sendIntent by lazy {
        Observable.merge(binding.send.clicks(), binding.scheduledSend.clicks())
    }
    override val viewQksmsPlusIntent: Subject<Unit> = PublishSubject.create()
    override val backPressedIntent: Subject<Unit> = PublishSubject.create()

    private val backCallback =
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = backPressedIntent.onNext(Unit)
        }

    init {
        onBackPressedDispatcher.addCallback(this, backCallback)
    }

    override val confirmDeleteIntent: Subject<Selection> = PublishSubject.create()
    override val clearCurrentMessageIntent: Subject<Boolean> = PublishSubject.create()
    override val messageLinkAskIntent: Subject<Uri> by lazy { messageAdapter.messageLinkClicks }
    override val shadeIntent by lazy { binding.shadeBackground.clicks() }
    override val recordAudioStartStopRecording: Subject<Boolean> = PublishSubject.create()
    override val recordAnAudioMessage by lazy {
        Observable.merge(
            binding.recordAudioMsg.clicks(),
            binding.attachAnAudioMessageIcon.clicks(),
            binding.attachAnAudioMessageLabel.clicks(),
        )
    }
    override val recordAudioAbort by lazy { binding.audioMsgAbort.clicks() }
    override val recordAudioAttach by lazy { binding.audioMsgAttach.clicks() }
    override val recordAudioPlayerPlayPause: Subject<QkMediaPlayer.PlayingState> =
        PublishSubject.create()
    override val recordAudioPlayerConfigUI: Subject<QkMediaPlayer.PlayingState> =
        PublishSubject.create()
    override val recordAudioPlayerVisible: Subject<Boolean> = PublishSubject.create()
    override val recordAudioMsgRecordVisible: Subject<Boolean> = PublishSubject.create()
    override val recordAudioChronometer: Subject<Boolean> = PublishSubject.create()
    override val recordAudioRecord: Subject<MicInputCloudView.ViewState> = PublishSubject.create()
    override val reactionSelectedIntent: Subject<ReactionSelection> = PublishSubject.create()
    override val messageLongPressIntent by lazy { messageAdapter.messageLongPresses }

    private val disposables = CompositeDisposable()

    private var seekBarUpdater: Disposable? = null

    private val viewModel by lazy {
        ViewModelProvider(this, viewModelFactory)[ComposeViewModel::class.java]
    }

    private var cameraDestination: Uri? = null
    private var isSelection = false
    private var plainOverflowIcon: Drawable? = null
    private var frostOverflow = true
    private var titleChevron = false

    private fun getSeekBarUpdater(): ObservableSubscribeProxy<Long> {
        return Observable.interval(500, TimeUnit.MILLISECONDS)
            .subscribeOn(Schedulers.single())
            .observeOn(AndroidSchedulers.mainThread())
            .autoDispose(scope())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidInjection.inject(this)
        super.onCreate(savedInstanceState)
        showBackButton(true)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        binding.toolbar.setNavigationIcon(R.drawable.thread_back_circle)
        listOf(binding.toolbarAvatar, binding.toolbarTitle).forEach { view ->
            view.setOnClickListener {
                if (binding.toolbar.menu.findItem(R.id.info)?.isVisible == true) {
                    optionsItemIntent.onNext(R.id.info)
                }
            }
        }
        viewModel.bindView(this)

        binding.contentView.layoutTransition =
            LayoutTransition().apply { disableTransitionType(LayoutTransition.CHANGING) }
        chipsAdapter.view = binding.chips

        binding.chips.itemAnimator = null
        binding.chips.layoutManager = FlexboxLayoutManager(this)

        messageAdapter.autoScrollToStart(binding.messageList)
        messageAdapter.emptyView = binding.messagesEmpty

        binding.messageList.setHasFixedSize(true)
        binding.messageList.adapter = messageAdapter

        binding.messageAttachments.adapter = composeAttachmentAdapter

        binding.message.supportsInputContent = true

        theme
            .doOnNext {
                binding.loading.setTint(it.theme)

                binding.send.setBackgroundTint(it.theme)
                binding.send.setTint(it.textPrimary)
                binding.scheduledSend.setBackgroundTint(it.theme)
                binding.scheduledSend.setTint(it.textPrimary)
                binding.scheduledTitle.setBackgroundTint(it.theme)
                binding.scheduledSeparator.setBackgroundTint(it.theme)

                // entire attach menu
                binding.contact.setBackgroundTint(it.theme)
                binding.contact.setTint(it.textPrimary)
                binding.schedule.setBackgroundTint(it.theme)
                binding.schedule.setTint(it.textPrimary)
                binding.attachAFileIcon.setBackgroundTint(it.theme)
                binding.attachAFileIcon.setTint(it.textPrimary)
                binding.attachAnAudioMessageIcon.setBackgroundTint(it.theme)
                binding.attachAnAudioMessageIcon.setTint(it.textPrimary)
                binding.gallery.setBackgroundTint(it.theme)
                binding.gallery.setTint(it.textPrimary)
                binding.camera.setBackgroundTint(it.theme)
                binding.camera.setTint(it.textPrimary)

                // audio message recording
                binding.audioMsgRecord.setColor(it.theme)
                binding.audioMsgPlayerPlayPause.setTint(it.theme)
                binding.audioMsgPlayerSeekBar.apply {
                    thumbTintList = ColorStateList.valueOf(it.theme)
                    progressBackgroundTintList = ColorStateList.valueOf(it.theme)
                    progressTintList = ColorStateList.valueOf(it.theme)
                }

                messageAdapter.theme = it
            }
            .autoDispose(scope())
            .subscribe()

        // context menu registration for message parts
        messagePartContextMenuRegistrar
            .mapNotNull { it }
            .autoDispose(scope())
            .subscribe { registerForContextMenu(it) }

        // start/stop audio message recording
        binding.audioMsgRecord.setOnClickListener {
            recordAudioRecord.onNext(binding.audioMsgRecord.getState())
        }

        recordAudioChronometer
            .subscribeOn(AndroidSchedulers.mainThread())
            .distinctUntilChanged()
            .autoDispose(scope())
            .subscribe {
                if (it) {
                    binding.audioMsgDuration.base = SystemClock.elapsedRealtime()
                    binding.audioMsgDuration.start()
                } else {
                    binding.audioMsgDuration.stop()
                }
            }

        // audio record playback play/pause button
        binding.audioMsgPlayerPlayPause.setOnClickListener {
            recordAudioPlayerPlayPause.onNext(
                binding.audioMsgPlayerPlayPause.tag as QkMediaPlayer.PlayingState
            )
        }

        recordAudioMsgRecordVisible
            .subscribeOn(AndroidSchedulers.mainThread())
            .distinctUntilChanged()
            .autoDispose(scope())
            .subscribe {
                binding.audioMsgRecord.isVisible = it
                binding.audioMsgDuration.isVisible =
                    it // chronometer follows record button visibility
                binding.audioMsgBluetooth.isVisible = !it
            }

        recordAudioPlayerVisible
            .subscribeOn(AndroidSchedulers.mainThread())
            .distinctUntilChanged()
            .autoDispose(scope())
            .subscribe {
                binding.audioMsgPlayerBackground.isVisible = it
                recordAudioPlayerConfigUI.onNext(QkMediaPlayer.PlayingState.Stopped)
            }

        recordAudioPlayerConfigUI
            .subscribeOn(AndroidSchedulers.mainThread())
            .distinctUntilChanged()
            .autoDispose(scope())
            .subscribe {
                when (it) {
                    QkMediaPlayer.PlayingState.Playing -> {
                        binding.audioMsgPlayerPlayPause.tag = QkMediaPlayer.PlayingState.Playing
                        QkMediaPlayer.start()
                        binding.audioMsgPlayerPlayPause.setImageResource(R.drawable.exo_icon_pause)
                        seekBarUpdater =
                            getSeekBarUpdater().subscribe {
                                binding.audioMsgPlayerSeekBar.progress =
                                    QkMediaPlayer.currentPosition
                                binding.audioMsgPlayerSeekBar.max = QkMediaPlayer.duration
                            }
                        binding.audioMsgPlayerSeekBar.isEnabled = true
                    }

                    QkMediaPlayer.PlayingState.Paused -> {
                        binding.audioMsgPlayerPlayPause.tag = QkMediaPlayer.PlayingState.Paused
                        QkMediaPlayer.pause()
                        binding.audioMsgPlayerPlayPause.setImageResource(R.drawable.exo_icon_play)
                        seekBarUpdater?.dispose()
                    }

                    else -> {
                        binding.audioMsgPlayerPlayPause.tag = QkMediaPlayer.PlayingState.Stopped
                        QkMediaPlayer.reset()
                        binding.audioMsgPlayerPlayPause.setImageResource(R.drawable.exo_icon_play)
                        seekBarUpdater?.dispose()
                        binding.audioMsgPlayerSeekBar.progress = 0
                        binding.audioMsgPlayerSeekBar.isEnabled = false
                    }
                }
            }
        // audio msg player seek bar handler
        binding.audioMsgPlayerSeekBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(p0: SeekBar?, progress: Int, fromUser: Boolean) {
                    // if seek was initiated by the user and this part is currently playing
                    if (fromUser) QkMediaPlayer.seekTo(progress)
                }

                override fun onStartTrackingTouch(p0: SeekBar?) {}

                override fun onStopTrackingTouch(p0: SeekBar?) {}
            }
        )

        window.callback = ComposeWindowCallback(window.callback, this)

        disposables.add(messageLongPressIntent.subscribe { payload -> showReactionSheet(payload) })
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        plainOverflowIcon = binding.toolbar.overflowIcon
        showOverflowIcon()
    }

    override fun onStart() {
        super.onStart()
        activityVisibleIntent.onNext(true)
    }

    override fun onPause() {
        super.onPause()
        activityVisibleIntent.onNext(false)
    }

    override fun onDestroy() {
        super.onDestroy()

        // stop any playing audio
        QkMediaPlayer.reset()

        seekBarUpdater?.dispose()
        disposables.clear()
    }

    override fun render(state: ComposeState) {
        if (state.hasError) {
            finish()
            return
        }
        backCallback.isEnabled = state.selectedMessages > 0 || state.attaching

        threadId.onNext(state.threadId)

        title =
            when {
                state.selectedMessages > 0 ->
                    getString(R.string.compose_title_selected, state.selectedMessages)

                state.query.isNotEmpty() -> state.query
                else -> state.conversationtitle
            }

        binding.toolbarSubtitle.setVisible(state.query.isNotEmpty())
        binding.toolbarSubtitle.text =
            getString(
                R.string.compose_subtitle_results,
                state.searchSelectionPosition,
                state.searchResults,
            )

        binding.toolbarHeader.setVisible(!state.editingMode)
        val conversation = state.messages?.first?.takeIf { it.isValid }
        binding.toolbarAvatar.setVisible(
            conversation != null && state.selectedMessages == 0 && state.query.isEmpty()
        )
        if (conversation != null && conversation.id != avatarThreadId) {
            avatarThreadId = conversation.id
            binding.toolbarAvatar.recipients = conversation.recipients
        }
        binding.chips.setVisible(state.editingMode)
        binding.composeBar.setVisible(!state.loading)

        val browsing = !state.editingMode && state.selectedMessages == 0 && state.query.isEmpty()
        if (browsing != frostOverflow) {
            frostOverflow = browsing
            if (plainOverflowIcon != null) showOverflowIcon()
        }
        val chevron = browsing && state.conversationtitle.isNotEmpty()
        if (chevron != titleChevron) {
            titleChevron = chevron
            binding.toolbarTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0,
                0,
                if (chevron) R.drawable.thread_ic_chevron_right else 0,
                0,
            )
        }

        // Don't set the adapters unless needed
        if (state.editingMode && binding.chips.adapter == null) binding.chips.adapter = chipsAdapter

        binding.toolbar.menu.findItem(R.id.viewScheduledMessages)?.isVisible =
            !state.editingMode &&
                state.selectedMessages == 0 &&
                state.query.isEmpty() &&
                state.hasScheduledMessages
        binding.toolbar.menu.findItem(R.id.select_all)?.isVisible =
            !state.editingMode && (messageAdapter.itemCount > 1) && state.selectedMessages != 0
        binding.toolbar.menu.findItem(R.id.add)?.isVisible = state.editingMode
        binding.toolbar.menu.findItem(R.id.call)?.isVisible =
            !state.editingMode && state.selectedMessages == 0 && state.query.isEmpty()
        binding.toolbar.menu.findItem(R.id.info)?.isVisible =
            !state.editingMode && state.selectedMessages == 0 && state.query.isEmpty()
        binding.toolbar.menu.findItem(R.id.copy)?.isVisible =
            !state.editingMode && state.selectedMessages > 0 && state.selectedMessagesHaveText
        binding.toolbar.menu.findItem(R.id.share)?.isVisible =
            !state.editingMode && state.selectedMessages > 0 && state.selectedMessagesHaveText
        binding.toolbar.menu.findItem(R.id.details)?.isVisible =
            !state.editingMode && state.selectedMessages == 1
        binding.toolbar.menu.findItem(R.id.react)?.isVisible =
            !state.editingMode && state.selectedMessagesCanReact
        binding.toolbar.menu.findItem(R.id.delete)?.isVisible =
            !state.editingMode && state.selectedMessages > 0
        binding.toolbar.menu.findItem(R.id.clearDraft)?.isVisible =
            !state.editingMode && state.selectedMessages == 0 && state.canSend
        binding.toolbar.menu.findItem(R.id.forward)?.isVisible =
            !state.editingMode && state.selectedMessages == 1
        binding.toolbar.menu.findItem(R.id.show_status)?.isVisible =
            !state.editingMode && state.selectedMessages > 0
        binding.toolbar.menu.findItem(R.id.previous)?.isVisible =
            state.selectedMessages == 0 && state.query.isNotEmpty()
        binding.toolbar.menu.findItem(R.id.next)?.isVisible =
            state.selectedMessages == 0 && state.query.isNotEmpty()
        binding.toolbar.menu.findItem(R.id.clear)?.isVisible =
            state.selectedMessages == 0 && state.query.isNotEmpty()

        chipsAdapter.data = state.selectedChips

        binding.loading.setVisible(state.loading)

        binding.sendAsGroup.setVisible(state.editingMode && state.selectedChips.size >= 2)
        binding.sendAsGroupSwitch.isChecked = state.sendAsGroup

        binding.messageList.setVisible(
            !state.editingMode || state.sendAsGroup || state.selectedChips.size == 1
        )
        messageAdapter.data = state.messages
        messageAdapter.highlight = state.searchSelectionId

        binding.scheduledGroup.isVisible = state.scheduled != 0L
        binding.scheduledTime.text = dateFormatter.getScheduledTimestamp(state.scheduled)

        binding.messageAttachments.setVisible(state.attachments.isNotEmpty())
        composeAttachmentAdapter.data = state.attachments

        binding.attach.animate().rotation(if (state.attaching) 135f else 0f).start()
        binding.attaching.isVisible = state.attaching

        binding.shadeBackground.apply {
            when {
                state.attaching -> {
                    visibility = View.VISIBLE
                    elevation = 4.dpToPx(context).toFloat() // below attach menu
                }

                state.audioMsgRecording -> {
                    visibility = View.VISIBLE
                    elevation = 5.dpToPx(context).toFloat() // above attach menu
                }

                else -> visibility = View.GONE
            }
        }

        // show or hide audio message recording panel and shade background
        binding.audioMsgBackground.isVisible = state.audioMsgRecording

        binding.counter.text = state.remaining
        binding.counter.setVisible(binding.counter.text.isNotBlank())

        binding.sim.setVisible(state.subscription != null)
        binding.sim.contentDescription =
            getString(R.string.compose_sim_cd, state.subscription?.displayName)
        binding.simIndex.text = state.subscription?.simSlotIndex?.plus(1)?.toString()

        // show either send, audio msg record, or sendScheduled button
        binding.send.visibility =
            if (state.canSend && !state.loading && state.scheduled == 0L) View.VISIBLE
            else View.INVISIBLE
        binding.recordAudioMsg.visibility =
            if (state.canSend && !state.loading) View.INVISIBLE else View.VISIBLE
        binding.scheduledSend.visibility =
            if (state.canSend && (state.scheduled != 0L) && !state.loading) View.VISIBLE
            else View.INVISIBLE

        // if not in editing mode, and there are no non-me participants that can be sent to,
        // hide controls that allow constructing a reply and inform user no valid recipients
        if (!state.editingMode && (state.validRecipientNumbers == 0)) {
            binding.composeBar.visibility = View.GONE
            binding.sim.visibility = View.GONE
            binding.recordAudioMsg.visibility = View.GONE
            binding.noValidRecipients.visibility = View.VISIBLE

            // change constraint of messageList to constrain bottom to top of noValidRecipients
            ConstraintSet().apply {
                clone(binding.contentView)
                connect(
                    R.id.messageList,
                    ConstraintSet.BOTTOM,
                    R.id.noValidRecipients,
                    ConstraintSet.TOP,
                    0,
                )
                applyTo(binding.contentView)
            }
        }

        // if scheduling mode is set, show schedule dialog
        if (state.scheduling) scheduleAction.onNext(true)
    }

    override fun clearSelection() = messageAdapter.clearSelection()

    override fun toggleSelectAll() {
        messageAdapter.toggleSelectAll()
    }

    override fun expandMessages(selection: Selection) {
        messageAdapter.expandMessages(selection)
    }

    override fun showDetails(details: String) {
        val dialog =
            AlertDialog.Builder(this, R.style.AppThemeDialog)
                .setTitle(R.string.compose_details_title)
                .setMessage(details)
                .setCancelable(true)
                .create()

        dialog.show()
    }

    override fun showMessageLinkAskDialog(uri: Uri) {
        val dialog =
            AlertDialog.Builder(this, R.style.AppThemeDialog)
                .setTitle(R.string.messageLinkHandling_dialog_title)
                .setMessage(getString(R.string.messageLinkHandling_dialog_body, uri.toString()))
                .setPositiveButton(R.string.messageLinkHandling_dialog_positive) { _, _ ->
                    ContextCompat.startActivity(this, Intent(Intent.ACTION_VIEW).setData(uri), null)
                }
                .setNegativeButton(R.string.messageLinkHandling_dialog_negative) { _, _ -> {} }
                .create()

        dialog.show()
    }

    override fun requestDefaultSms() {
        navigator.showDefaultSmsDialog(this)
    }

    override fun requestStoragePermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            0,
        )
    }

    override fun requestRecordAudioPermission() {
        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 0)
    }

    override fun requestSmsPermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS),
            0,
        )
    }

    override fun requestDatePicker() {
        val calendar = Calendar.getInstance()
        val datePicker =
            DatePickerDialog(
                this,
                DatePickerDialog.OnDateSetListener { _, year, month, day ->
                    val timePicker =
                        TimePickerDialog(
                            this,
                            TimePickerDialog.OnTimeSetListener { _, hour, minute ->
                                calendar.set(Calendar.YEAR, year)
                                calendar.set(Calendar.MONTH, month)
                                calendar.set(Calendar.DAY_OF_MONTH, day)
                                calendar.set(Calendar.HOUR_OF_DAY, hour)
                                calendar.set(Calendar.MINUTE, minute)
                                scheduleSelectedIntent.onNext(calendar.timeInMillis)
                            },
                            calendar.get(Calendar.HOUR_OF_DAY),
                            calendar.get(Calendar.MINUTE),
                            DateFormat.is24HourFormat(this),
                        )
                    tintDialogButtons(timePicker)
                    timePicker.show()
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH),
            )
        tintDialogButtons(datePicker)
        datePicker.show()

        // On some devices, the keyboard can cover the date picker
        binding.message.hideKeyboard()
    }

    override fun requestContact() {
        val intent = Intent(Intent.ACTION_PICK).setType(ContactsContract.Contacts.CONTENT_TYPE)

        startActivityForResult(
            Intent.createChooser(intent, null),
            ComposeView.AttachContactRequestCode,
        )
    }

    override fun showContacts(sharing: Boolean, chips: List<Recipient>) {
        binding.message.hideKeyboard()
        // Track if this is the initial contact selection (no existing chips)
        isSelection = chips.isEmpty()
        val serialized =
            HashMap(chips.associate { chip -> chip.address to chip.contact?.lookupKey })
        val intent =
            Intent(this, ContactsActivity::class.java)
                .putExtra(ContactsActivity.SharingKey, sharing)
                .putExtra(ContactsActivity.ChipsKey, serialized)
        startActivityForResult(intent, ComposeView.SelectContactRequestCode)
    }

    override fun themeChanged() {
        binding.messageList.scrapViews()
    }

    override fun showKeyboard() {
        binding.message.postDelayed({ binding.message.showKeyboard() }, 200)
    }

    override fun requestCamera() {
        cameraDestination =
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
                .format(Date())
                .let { timestamp ->
                    ContentValues().apply { put(MediaStore.Images.Media.TITLE, timestamp) }
                }
                .let { cv ->
                    contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                }

        val destination = cameraDestination ?: return
        val intent =
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                .putExtra(MediaStore.EXTRA_OUTPUT, destination)
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
        intent.clipData = ClipData.newRawUri(null, destination)
        try {
            startActivityForResult(intent, ComposeView.TakePhotoRequestCode)
        } catch (e: ActivityNotFoundException) {
            Timber.w(e)
        }
    }

    override fun requestGallery(mimeType: String, requestCode: Int) {
        val intent =
            Intent(Intent.ACTION_PICK)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, false)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .setType(mimeType)
        startActivityForResult(Intent.createChooser(intent, null), requestCode)
    }

    override fun requestFile() {
        val intent =
            Intent(Intent.ACTION_GET_CONTENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .setType("*/*")
        try {
            startActivityForResult(intent, ComposeView.AttachAFileRequestCode)
        } catch (e: ActivityNotFoundException) {
            Timber.w(e)
        }
    }

    override fun setDraft(draft: String) {
        binding.message.setText(draft)
        binding.message.setSelection(draft.length)
    }

    override fun scrollToMessage(id: Long) {
        messageAdapter.data
            ?.second
            ?.indexOfLast { message -> message.id == id }
            ?.takeIf { position -> position != -1 }
            ?.let(binding.messageList::scrollToPosition)
    }

    override fun showQksmsPlusSnackbar(message: Int) {
        Snackbar.make(binding.contentView, message, Snackbar.LENGTH_LONG).run {
            setAction(R.string.button_more) { viewQksmsPlusIntent.onNext(Unit) }
            setActionTextColor(colors.theme().theme)
            show()
        }
    }

    override fun showDeleteDialog(selection: Selection) {
        val count = selection.count
        val dialog =
            AlertDialog.Builder(this, R.style.AppThemeDialog)
                .setTitle(R.string.dialog_delete_title)
                .setMessage(resources.getQuantityString(R.plurals.dialog_delete_chat, count, count))
                .setPositiveButton(R.string.button_delete) { _, _ ->
                    confirmDeleteIntent.onNext(selection)
                }
                .setNegativeButton(R.string.button_cancel, null)
                .create()

        dialog.show()
    }

    override fun showClearCurrentMessageDialog() {
        val dialog =
            AlertDialog.Builder(this, R.style.AppThemeDialog)
                .setTitle(R.string.dialog_clear_compose_title)
                .setMessage(R.string.dialog_clear_compose)
                .setPositiveButton(R.string.button_clear) { _, _ ->
                    clearCurrentMessageIntent.onNext(false)
                }
                .setNegativeButton(R.string.button_cancel, null)
                .create()

        dialog.show()
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.compose, menu)
        menu?.forEach { item ->
            item.actionView?.let { view ->
                TooltipCompat.setTooltipText(view, item.title)
                view.setOnClickListener { optionsItemIntent.onNext(item.itemId) }
            }
        }
        return super.onCreateOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        optionsItemIntent.onNext(if (item.itemId == R.id.clearDraft) R.id.delete else item.itemId)
        return true
    }

    override fun onCreateContextMenu(
        menu: ContextMenu?,
        v: View?,
        menuInfo: ContextMenu.ContextMenuInfo?,
    ) {
        super.onCreateContextMenu(menu, v, menuInfo)
        menuInflater.inflate(R.menu.mms_part_menu, menu)
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        super.onContextItemSelected(item)
        contextItemIntent.onNext(item)
        return true
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) return

        when (requestCode) {
            ComposeView.SelectContactRequestCode -> {
                val selectedContacts =
                    data?.getSerializableExtra(ContactsActivity.ChipsKey)?.let { serializable ->
                        serializable as? HashMap<String, String?>
                    } ?: hashMapOf()

                // finish immediately to avoid showing empty compose screen
                if (isSelection && selectedContacts.isEmpty()) {
                    finish()
                    return
                }

                // Reset the flag after handling
                isSelection = false
                chipsSelectedIntent.onNext(selectedContacts)
            }

            ComposeView.TakePhotoRequestCode -> {
                cameraDestination?.let(attachAnyFileSelectedIntent::onNext)
            }

            ComposeView.AttachAFileRequestCode -> {
                data
                    ?.clipData
                    ?.itemCount
                    ?.let { count -> 0 until count }
                    ?.mapNotNull { i -> data.clipData?.getItemAt(i)?.uri }
                    ?.forEach(attachAnyFileSelectedIntent::onNext)
                    ?: data?.data?.let(attachAnyFileSelectedIntent::onNext)
            }

            ComposeView.AttachContactRequestCode -> {
                data?.data?.let(contactSelectedIntent::onNext)
            }

            else -> super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putParcelable(ComposeView.CameraDestinationKey, cameraDestination)
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        cameraDestination = savedInstanceState.getParcelable(ComposeView.CameraDestinationKey)
        super.onRestoreInstanceState(savedInstanceState)
    }

    override fun focusMessage() {
        binding.message.requestFocus()
    }

    private fun showOverflowIcon() {
        binding.toolbar.overflowIcon =
            if (frostOverflow) AppCompatResources.getDrawable(this, R.drawable.thread_more_circle)
            else plainOverflowIcon
    }

    private fun showReactionSheet(payload: MessageLongPress) {
        val view = layoutInflater.inflate(R.layout.reaction_sheet, null)

        val reactions =
            listOf(
                view.findViewById<View>(R.id.reaction_love) to "❤️",
                view.findViewById<View>(R.id.reaction_like) to "👍",
                view.findViewById<View>(R.id.reaction_dislike) to "👎",
                view.findViewById<View>(R.id.reaction_laugh) to "😂",
                view.findViewById<View>(R.id.reaction_emphasize) to "‼️",
                view.findViewById<View>(R.id.reaction_question) to "❓",
            )

        val popup =
            PopupWindow(
                    view,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    true,
                )
                .apply {
                    elevation = 16f
                    isOutsideTouchable = true
                    setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                }

        reactions.forEach { (button, emoji) ->
            button.setOnClickListener {
                reactionSelectedIntent.onNext(ReactionSelection(payload.messageId, emoji))
                popup.dismiss()
            }
        }

        view.findViewById<View>(R.id.action_copy).setOnClickListener {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("message", payload.body))
            Snackbar.make(binding.root, R.string.toast_copied, Snackbar.LENGTH_SHORT).show()
            popup.dismiss()
        }

        view.findViewById<View>(R.id.action_share).setOnClickListener {
            val intent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, payload.body)
                }
            startActivity(Intent.createChooser(intent, getString(R.string.compose_menu_share)))
            popup.dismiss()
        }

        view.findViewById<View>(R.id.action_select_all).setOnClickListener {
            popup.dismiss()
            optionsItemIntent.onNext(R.id.select_all)
        }

        view.findViewById<View>(R.id.action_delete).setOnClickListener {
            popup.dismiss()
            optionsItemIntent.onNext(R.id.delete)
        }

        view.findViewById<View>(R.id.action_forward).setOnClickListener {
            popup.dismiss()
            optionsItemIntent.onNext(R.id.forward)
        }

        view.findViewById<View>(R.id.action_details).setOnClickListener {
            popup.dismiss()
            optionsItemIntent.onNext(R.id.show_status)
        }

        // Measure popup content to calculate proper positioning
        view.measure(
            View.MeasureSpec.makeMeasureSpec(
                resources.displayMetrics.widthPixels - 32,
                View.MeasureSpec.AT_MOST,
            ),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val popupWidth = view.measuredWidth
        val popupHeight = view.measuredHeight
        popup.width = popupWidth

        // Get anchor location and screen dimensions
        val location = IntArray(2)
        payload.anchor.getLocationOnScreen(location)
        val anchorX = location[0]
        val anchorY = location[1]
        val anchorWidth = payload.anchor.width
        val anchorHeight = payload.anchor.height

        val displayMetrics = resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels

        // Calculate X position - center on anchor, but keep within screen bounds
        var xPos = anchorX + (anchorWidth - popupWidth) / 2
        xPos = xPos.coerceIn(16, screenWidth - popupWidth - 16)

        // Calculate Y position - prefer above the anchor, fall back to below if no space
        val yPos =
            if (anchorY - popupHeight > 0) {
                anchorY - popupHeight - 8
            } else {
                anchorY + anchorHeight + 8
            }

        popup.showAtLocation(payload.anchor, android.view.Gravity.NO_GRAVITY, xPos, yPos)
    }

    override fun showReactionPicker(messageId: Long) {
        val options =
            listOf(
                ReactionSelection(messageId, "❤️") to getString(R.string.reaction_picker_love),
                ReactionSelection(messageId, "👍") to getString(R.string.reaction_picker_like),
                ReactionSelection(messageId, "👎") to getString(R.string.reaction_picker_dislike),
                ReactionSelection(messageId, "😂") to getString(R.string.reaction_picker_laugh),
                ReactionSelection(messageId, "‼️") to getString(R.string.reaction_picker_emphasize),
                ReactionSelection(messageId, "❓") to getString(R.string.reaction_picker_question),
            )

        AlertDialog.Builder(this)
            .setTitle(R.string.compose_menu_react)
            .setItems(options.map { it.second }.toTypedArray()) { _, index ->
                reactionSelectedIntent.onNext(options[index].first)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun tintDialogButtons(dialog: android.app.AlertDialog) {
        dialog.setOnShowListener {
            val color =
                resolveThemeColor(android.R.attr.textColorPrimary, colors.theme().textPrimary)
            listOf(
                    DialogInterface.BUTTON_POSITIVE,
                    DialogInterface.BUTTON_NEGATIVE,
                    DialogInterface.BUTTON_NEUTRAL,
                )
                .forEach { type -> dialog.getButton(type)?.setTextColor(color) }
        }
    }
}
