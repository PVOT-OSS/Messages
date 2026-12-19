/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose

import android.Manifest
import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.text.format.DateFormat
import android.view.ContextMenu
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.PopupWindow
import android.widget.SeekBar
import android.widget.Switch
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.TooltipCompat
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.children
import androidx.core.view.forEach
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.flexbox.FlexboxLayoutManager
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.datepicker.MaterialPickerOnPositiveButtonClickListener
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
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
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.math.min
import kotlin.math.roundToInt
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.ViewModelFactory
import org.prauga.messages.common.base.QkThemedActivity
import org.prauga.messages.common.base.Selection
import org.prauga.messages.common.util.DateFormatter
import org.prauga.messages.common.util.extensions.autoScrollToStart
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.common.util.extensions.getColorCompat
import org.prauga.messages.common.util.extensions.hideKeyboard
import org.prauga.messages.common.util.extensions.scrapViews
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.common.util.extensions.setVisible
import org.prauga.messages.common.util.extensions.showKeyboard
import org.prauga.messages.common.widget.MicInputCloudView
import org.prauga.messages.databinding.ComposeActivityBinding
import org.prauga.messages.databinding.ThreadMenuBinding
import org.prauga.messages.databinding.ThreadMenuItemBinding
import org.prauga.messages.extensions.mapNotNull
import org.prauga.messages.feature.compose.editing.ChipsAdapter
import org.prauga.messages.feature.contacts.ContactsActivity
import org.prauga.messages.model.Attachment
import org.prauga.messages.model.Recipient
import timber.log.Timber

private const val SCHEDULE_DATE_TAG = "schedule_date"
private const val SCHEDULE_TIME_TAG = "schedule_time"
private const val SCHEDULE_DAY_KEY = "schedule_day"
private const val SCHEDULE_TIME_KEY = "schedule_seed"
private const val DEFAULT_DIM_AMOUNT = 0.32f
private const val TITLE_MIN_CENTRED_DP = 96
private const val DIVIDER_FADE_MILLIS = 150L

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

    private val backCallback =
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = backPressedIntent.onNext(Unit)
        }

    private val dimAmount by lazy {
        val attributes = obtainStyledAttributes(intArrayOf(android.R.attr.backgroundDimAmount))
        val amount = attributes.getFloat(0, DEFAULT_DIM_AMOUNT)
        attributes.recycle()
        amount
    }
    private val scrimColor by lazy {
        ColorUtils.setAlphaComponent(Color.BLACK, (dimAmount * 255).roundToInt())
    }
    private val barScrim by lazy { ColorDrawable(scrimColor).apply { alpha = 0 } }
    private var barScrimLevel = 0
    private var barScrimAnimator: ValueAnimator? = null

    private var cameraDestination: Uri? = null
    private var isSelection = false
    private var titleChevron = false
    private var browsing = false
    private var canReplyHere = true
    private var moreItems = emptySet<Int>()
    private var moreMenu: PopupWindow? = null
    private var reactionSheet: PopupWindow? = null
    private var noReplyShown = false
    private var counterShown = false
    private var shadeShown = false
    private var titleBarDividerShown = false
    private var scheduleTime = 0L
    private var scheduleDay = 0L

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
            view.setOnClickListener { if (browsing) optionsItemIntent.onNext(R.id.info) }
        }
        binding.toolbarTitle.isClickable = false
        describeTitle()
        binding.toolbar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitTitle() }
        onBackPressedDispatcher.addCallback(this, backCallback)
        viewModel.bindView(this)

        binding.contentView.layoutTransition =
            LayoutTransition().apply { disableTransitionType(LayoutTransition.CHANGING) }

        findViewById<View>(android.R.id.content).background = barScrim
        binding.shadeBackground.setBackgroundColor(scrimColor)

        binding.toLabel.text = getString(R.string.compose_details_to, "").trim()
        binding.recipients.setOnClickListener { optionsItemIntent.onNext(R.id.add) }
        binding.recipientsAdd.setOnClickListener { optionsItemIntent.onNext(R.id.add) }
        binding.chips.itemAnimator = null
        binding.chips.layoutManager = FlexboxLayoutManager(this)

        describeGroupRow()

        messageAdapter.autoScrollToStart(binding.messageList)
        messageAdapter.emptyView = binding.messagesEmpty

        binding.messageList.adapter = messageAdapter
        binding.messageList.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) =
                    syncTitleBarDivider()
            }
        )

        binding.messageAttachments.adapter = composeAttachmentAdapter

        binding.message.supportsInputContent = true

        binding.audioMsgRecord.setColor(getColorCompat(R.color.bubbleOutgoing))

        theme
            .doOnNext {
                binding.loading.setTint(it.theme)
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

        (supportFragmentManager.findFragmentByTag(SCHEDULE_DATE_TAG) as? MaterialDatePicker<*>)
            ?.let(::bindDatePicker)
        (supportFragmentManager.findFragmentByTag(SCHEDULE_TIME_TAG) as? MaterialTimePicker)?.let(
            ::bindTimePicker
        )

        window.callback = ComposeWindowCallback(window.callback, this)

        disposables.add(messageLongPressIntent.subscribe { payload -> showReactionSheet(payload) })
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

        moreMenu?.dismiss()
        reactionSheet?.dismiss()
        barScrimAnimator?.cancel()
        seekBarUpdater?.dispose()
        disposables.clear()
    }

    override fun render(state: ComposeState) {
        if (state.hasError) {
            finish()
            return
        }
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
        binding.newTitle.setVisible(state.editingMode)
        binding.recipients.setVisible(state.editingMode)
        val conversation = state.messages?.first?.takeIf { it.isValid }
        binding.toolbarAvatar.setVisible(
            conversation != null && state.selectedMessages == 0 && state.query.isEmpty()
        )
        if (conversation != null && conversation.id != avatarThreadId) {
            avatarThreadId = conversation.id
            binding.toolbarAvatar.recipients = conversation.recipients
        }

        val noReply = !state.editingMode && state.validRecipientNumbers == 0
        binding.composeBar.setVisible(!state.loading && !noReply)

        val browsing = !state.editingMode && state.selectedMessages == 0 && state.query.isEmpty()
        if (browsing != this.browsing) {
            this.browsing = browsing
            binding.toolbarTitle.isClickable = browsing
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

        val selecting = !state.editingMode && state.selectedMessages > 0
        canReplyHere = state.validRecipientNumbers > 0
        moreItems = buildSet {
            if (browsing) add(R.id.info)
            if (!state.editingMode && state.selectedMessages == 0 && state.canSend) {
                add(R.id.clearDraft)
            }
            if (selecting && state.selectedMessagesHaveText) {
                add(R.id.copy)
                add(R.id.share)
            }
            if (!state.editingMode && state.selectedMessages == 1) add(R.id.forward)
            if (!state.editingMode && state.selectedMessagesCanReact) add(R.id.react)
            if (selecting) add(R.id.show_status)
        }

        val toolbarMenu = binding.toolbar.menu
        toolbarMenu.findItem(R.id.viewScheduledMessages)?.isVisible =
            browsing && state.hasScheduledMessages
        toolbarMenu.findItem(R.id.select_all)?.isVisible = selecting && messageAdapter.itemCount > 1
        toolbarMenu.findItem(R.id.add)?.isVisible = false
        toolbarMenu.findItem(R.id.call)?.isVisible = browsing && state.canCall
        toolbarMenu.findItem(R.id.details)?.isVisible =
            !state.editingMode && state.selectedMessages == 1
        toolbarMenu.findItem(R.id.delete)?.isVisible = selecting
        toolbarMenu.findItem(R.id.previous)?.isVisible =
            state.selectedMessages == 0 && state.query.isNotEmpty()
        toolbarMenu.findItem(R.id.next)?.isVisible =
            state.selectedMessages == 0 && state.query.isNotEmpty()
        toolbarMenu.findItem(R.id.clear)?.isVisible =
            state.selectedMessages == 0 && state.query.isNotEmpty()
        toolbarMenu.findItem(R.id.more)?.isVisible = moreItems.isNotEmpty()

        chipsAdapter.data = state.selectedChips

        binding.loading.setVisible(state.loading)

        binding.sendAsGroup.setVisible(
            state.editingMode && state.selectedChips.size >= 2 && state.groupMmsAllowed
        )
        binding.sendAsGroupSwitch.isChecked = state.sendAsGroup

        binding.messageList.setVisible(
            !state.editingMode || state.sendAsGroup || state.selectedChips.size == 1
        )
        messageAdapter.data = state.messages
        messageAdapter.highlight = state.searchSelectionId
        syncTitleBarDivider()

        binding.scheduledGroup.isVisible = state.scheduled != 0L
        binding.scheduledTime.text = dateFormatter.getScheduledTimestamp(state.scheduled)

        binding.messageAttachments.setVisible(state.attachments.isNotEmpty())
        composeAttachmentAdapter.data = state.attachments

        binding.attach.animate().rotation(if (state.attaching) 135f else 0f).start()
        binding.attach.contentDescription =
            getString(if (state.attaching) R.string.thread_close else R.string.compose_attach_cd)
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
        val shade = state.attaching || state.audioMsgRecording
        if (shade != shadeShown) {
            shadeShown = shade
            showShade(shade)
        }

        // show or hide audio message recording panel and shade background
        binding.audioMsgBackground.isVisible = state.audioMsgRecording

        binding.counter.text = state.remaining
        val counter = state.remaining.isNotBlank()
        binding.counter.setVisible(counter)
        if (counter != counterShown) {
            counterShown = counter
            binding.message.minHeight = (if (counter) 72 else 44).dpToPx(this)
            binding.message.updatePaddingRelative(end = (if (counter) 12 else 4).dpToPx(this))
        }

        binding.sim.setVisible(state.subscription != null && !noReply)
        binding.sim.contentDescription =
            getString(R.string.compose_sim_cd, state.subscription?.displayName)
        binding.simIndex.text = state.subscription?.simSlotIndex?.plus(1)?.toString()

        // show either send, audio msg record, or sendScheduled button
        binding.send.visibility =
            if (!noReply && state.canSend && !state.loading && state.scheduled == 0L) View.VISIBLE
            else View.INVISIBLE
        binding.recordAudioMsg.visibility =
            when {
                noReply -> View.GONE
                state.canSend && !state.loading -> View.INVISIBLE
                else -> View.VISIBLE
            }
        binding.scheduledSend.visibility =
            if (!noReply && state.canSend && (state.scheduled != 0L) && !state.loading) View.VISIBLE
            else View.INVISIBLE

        // if not in editing mode, and there are no non-me participants that can be sent to,
        // hide controls that allow constructing a reply and inform user no valid recipients
        if (noReply) {
            binding.noValidRecipients.setText(
                if ((conversation?.recipients?.size ?: 0) <= 1) R.string.thread_no_reply_sender
                else R.string.compose_no_valid_recipients
            )
        }
        if (noReply != noReplyShown) {
            noReplyShown = noReply
            binding.noValidRecipients.setVisible(noReply)

            // change constraint of messageList to constrain bottom to top of noValidRecipients
            ConstraintSet().apply {
                clone(binding.contentView)
                connect(
                    R.id.messageList,
                    ConstraintSet.BOTTOM,
                    if (noReply) R.id.noValidRecipients else R.id.messageBackground,
                    ConstraintSet.TOP,
                    0,
                )
                applyTo(binding.contentView)
            }
        }

        backCallback.isEnabled =
            state.selectedMessages > 0 || state.attaching || state.audioMsgRecording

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

    override fun requestDatePicker(initial: Long) {
        // On some devices, the keyboard can cover the date picker
        binding.message.hideKeyboard()

        if (supportFragmentManager.findFragmentByTag(SCHEDULE_DATE_TAG) != null) return

        scheduleTime = if (initial > System.currentTimeMillis()) initial else nextFullHour()
        val local = Calendar.getInstance().apply { timeInMillis = scheduleTime }
        val day =
            Calendar.getInstance(TimeZone.getTimeZone("UTC"))
                .apply {
                    clear()
                    set(
                        local.get(Calendar.YEAR),
                        local.get(Calendar.MONTH),
                        local.get(Calendar.DAY_OF_MONTH),
                    )
                }
                .timeInMillis
        val constraints =
            CalendarConstraints.Builder()
                .setOpenAt(day)
                .setValidator(DateValidatorPointForward.now())
                .build()
        val picker =
            MaterialDatePicker.Builder.datePicker()
                .setTheme(R.style.thread_date_picker)
                .setSelection(day)
                .setCalendarConstraints(constraints)
                .build()

        bindDatePicker(picker)
        picker.show(supportFragmentManager, SCHEDULE_DATE_TAG)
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
        binding.messageList.post {
            val position =
                messageAdapter.data?.second?.indexOfLast { message -> message.id == id } ?: -1
            if (position == -1) return@post

            when (val layoutManager = binding.messageList.layoutManager) {
                is LinearLayoutManager ->
                    layoutManager.scrollToPositionWithOffset(
                        position,
                        binding.messageList.height / 3,
                    )

                else -> binding.messageList.scrollToPosition(position)
            }
        }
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
                view.setOnClickListener {
                    if (item.itemId == R.id.more) showMoreMenu(view)
                    else optionsItemIntent.onNext(item.itemId)
                }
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
        outState.putLong(SCHEDULE_TIME_KEY, scheduleTime)
        outState.putLong(SCHEDULE_DAY_KEY, scheduleDay)
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        cameraDestination = savedInstanceState.getParcelable(ComposeView.CameraDestinationKey)
        scheduleTime = savedInstanceState.getLong(SCHEDULE_TIME_KEY)
        scheduleDay = savedInstanceState.getLong(SCHEDULE_DAY_KEY)
        super.onRestoreInstanceState(savedInstanceState)
    }

    override fun focusMessage() {
        binding.message.requestFocus()
    }

    private fun describeTitle() {
        ViewCompat.setAccessibilityDelegate(
            binding.toolbarTitle,
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    if (!browsing) return
                    info.className = Button::class.java.name
                    info.addAction(
                        AccessibilityActionCompat(
                            AccessibilityNodeInfoCompat.ACTION_CLICK,
                            getString(R.string.menu_info),
                        )
                    )
                }
            },
        )
    }

    private fun describeGroupRow() {
        binding.sendAsGroupBackground.contentDescription =
            getString(R.string.compose_send_group_title) +
                ", " +
                getString(R.string.compose_send_group_summary)
        ViewCompat.setAccessibilityDelegate(
            binding.sendAsGroupBackground,
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = Switch::class.java.name
                    info.isCheckable = true
                    info.checked =
                        if (binding.sendAsGroupSwitch.isChecked) {
                            AccessibilityNodeInfo.CHECKED_STATE_TRUE
                        } else {
                            AccessibilityNodeInfo.CHECKED_STATE_FALSE
                        }
                }
            },
        )
    }

    private fun fitTitle() {
        val toolbar = binding.toolbar
        val width = toolbar.width
        if (width == 0) return

        var left = toolbar.currentContentInsetLeft
        var right = toolbar.currentContentInsetRight
        toolbar.children.forEach { child ->
            if (child === binding.toolbarHeader || child === binding.newTitle) return@forEach
            if (child.visibility == View.GONE) return@forEach
            if (child.left + child.right < width) left = maxOf(left, child.right)
            else right = maxOf(right, width - child.left)
        }

        val gap = 8.dpToPx(this)
        val centred = width - 2 * maxOf(left, right) - 2 * gap
        val limit =
            if (centred >= TITLE_MIN_CENTRED_DP.dpToPx(this)) centred
            else (width - left - right - gap).coerceAtLeast(0)
        if (binding.toolbarTitle.maxWidth != limit) binding.toolbarTitle.maxWidth = limit
    }

    private fun syncTitleBarDivider() {
        val show = binding.messageList.isVisible && binding.messageList.canScrollVertically(-1)
        if (show == titleBarDividerShown) return

        titleBarDividerShown = show
        binding.titleBarShadow.animate().cancel()
        binding.titleBarShadow
            .animate()
            .alpha(if (show) 1f else 0f)
            .setDuration(DIVIDER_FADE_MILLIS)
            .start()
    }

    private fun showShade(show: Boolean) {
        val hidden =
            if (show) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        binding.messageList.importantForAccessibility = hidden
        binding.toolbar.importantForAccessibility = hidden

        val transition = binding.contentView.layoutTransition
        val type = if (show) LayoutTransition.APPEARING else LayoutTransition.DISAPPEARING
        barScrimAnimator?.cancel()
        barScrimAnimator =
            ValueAnimator.ofInt(barScrimLevel, if (show) 255 else 0).apply {
                duration = transition?.getDuration(type) ?: 0L
                startDelay = transition?.getStartDelay(type) ?: 0L
                addUpdateListener { animator ->
                    barScrimLevel = animator.animatedValue as Int
                    barScrim.alpha = barScrimLevel
                }
                start()
            }
    }

    private fun showMoreMenu(view: View) {
        moreMenu?.dismiss()

        val anchor = (view as? ViewGroup)?.getChildAt(0) ?: view
        val entries = PopupMenu(this, anchor).menu
        menuInflater.inflate(R.menu.thread_more, entries)

        val content = ThreadMenuBinding.inflate(layoutInflater)
        val popup = PopupWindow(content.root, 0, ViewGroup.LayoutParams.WRAP_CONTENT, true)

        entries.forEach { item ->
            if (item.itemId !in moreItems) return@forEach

            val row = ThreadMenuItemBinding.inflate(layoutInflater, content.threadMenuRows, true)
            row.threadMenuIcon.setImageDrawable(item.icon)
            row.threadMenuLabel.text = item.title
            row.root.setOnClickListener {
                popup.dismiss()
                optionsItemIntent.onNext(
                    if (item.itemId == R.id.clearDraft) R.id.delete else item.itemId
                )
            }
        }

        val offset = resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_offset)
        val margin = resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_margin)
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        content.root.measure(unspecified, unspecified)
        val width =
            content.root.measuredWidth
                .coerceAtLeast(resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_width))
                .coerceAtMost(binding.root.width - 2 * margin)
        content.root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            unspecified,
        )

        content.root.clipToOutline = true
        popup.width = width
        popup.height =
            min(content.root.measuredHeight, popup.getMaxAvailableHeight(anchor, offset) - margin)
        popup.elevation = resources.getDimension(R.dimen.inbox_filter_menu_elevation)
        popup.isOutsideTouchable = true
        popup.setOnDismissListener { moreMenu = null }
        moreMenu = popup
        popup.showAsDropDown(anchor, 0, offset, Gravity.END)
    }

    private fun showReactionSheet(payload: MessageLongPress) {
        val view = layoutInflater.inflate(R.layout.reaction_sheet, null)
        val outgoing = messageRepo.getMessage(payload.messageId)?.isMe() == true
        val hasText = payload.body.isNotBlank()
        var acted = false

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
                    elevation = resources.getDimension(R.dimen.inbox_filter_menu_elevation)
                    isOutsideTouchable = true
                    setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                    setOnDismissListener {
                        reactionSheet = null
                        if (!acted) messageAdapter.clearSelection()
                    }
                }
        reactionSheet = popup

        view.findViewById<View>(R.id.reaction_row).isVisible = payload.canReact && canReplyHere
        reactions.forEach { (button, emoji) ->
            button.setOnClickListener {
                acted = true
                reactionSelectedIntent.onNext(ReactionSelection(payload.messageId, emoji))
                popup.dismiss()
            }
        }

        view.findViewById<View>(R.id.action_copy).apply {
            isVisible = hasText
            setOnClickListener {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("message", payload.body))
                Snackbar.make(binding.root, R.string.toast_copied, Snackbar.LENGTH_SHORT).show()
                popup.dismiss()
            }
        }

        view.findViewById<View>(R.id.action_share).apply {
            isVisible = hasText
            setOnClickListener {
                val intent =
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, payload.body)
                    }
                startActivity(Intent.createChooser(intent, getString(R.string.compose_menu_share)))
                popup.dismiss()
            }
        }

        view.findViewById<View>(R.id.action_select_all).setOnClickListener {
            acted = true
            popup.dismiss()
            optionsItemIntent.onNext(R.id.select_all)
        }

        view.findViewById<View>(R.id.action_delete).setOnClickListener {
            acted = true
            popup.dismiss()
            optionsItemIntent.onNext(R.id.delete)
        }

        view.findViewById<View>(R.id.action_forward).setOnClickListener {
            acted = true
            popup.dismiss()
            optionsItemIntent.onNext(R.id.forward)
        }

        view.findViewById<View>(R.id.action_details).setOnClickListener {
            acted = true
            popup.dismiss()
            optionsItemIntent.onNext(R.id.show_status)
        }

        val root = binding.root
        val margin = 16.dpToPx(this)
        val gap = 8.dpToPx(this)

        // Measure popup content to calculate proper positioning
        view.measure(
            View.MeasureSpec.makeMeasureSpec(root.width - 2 * margin, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val popupWidth = view.measuredWidth
        var popupHeight = view.measuredHeight
        popup.width = popupWidth

        val rootLocation = IntArray(2).also(root::getLocationOnScreen)
        val anchorLocation = IntArray(2).also(payload.anchor::getLocationOnScreen)
        val toolbarLocation = IntArray(2).also(binding.toolbar::getLocationOnScreen)
        val floor =
            when {
                binding.messageBackground.isVisible -> binding.messageBackground
                binding.noValidRecipients.isVisible -> binding.noValidRecipients
                else -> null
            }
        val floorTop =
            floor?.let { IntArray(2).also(it::getLocationOnScreen)[1] }
                ?: (rootLocation[1] + root.height)

        val rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val minX = rootLocation[0] + margin
        val maxX = (rootLocation[0] + root.width - margin - popupWidth).coerceAtLeast(minX)
        val xPos =
            if (outgoing != rtl) {
                anchorLocation[0] + payload.anchor.width - popupWidth
            } else {
                anchorLocation[0]
            }

        val top = toolbarLocation[1] + binding.toolbar.height + gap
        val bottom = floorTop - gap
        val band = bottom - top
        if (band in 1 until popupHeight) {
            popupHeight = band
            popup.height = band
        }

        val above = anchorLocation[1] - gap - popupHeight
        val below = anchorLocation[1] + payload.anchor.height + gap
        val yPos =
            when {
                above >= top -> above
                below + popupHeight <= bottom -> below
                else -> (bottom - popupHeight).coerceAtLeast(top)
            }

        popup.showAtLocation(payload.anchor, Gravity.NO_GRAVITY, xPos.coerceIn(minX, maxX), yPos)
        dimBehind(popup)
    }

    private fun dimBehind(popup: PopupWindow) {
        val container = popup.contentView.rootView
        val params = container.layoutParams as? WindowManager.LayoutParams ?: return
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
        params.dimAmount = dimAmount
        windowManager.updateViewLayout(container, params)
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

    private fun bindDatePicker(picker: MaterialDatePicker<*>) {
        picker.addOnPositiveButtonClickListener(
            MaterialPickerOnPositiveButtonClickListener<Any?> { selection ->
                (selection as? Long)?.let { day -> showTimePicker(day, retry = false) }
            }
        )
    }

    private fun showTimePicker(day: Long, retry: Boolean) {
        scheduleDay = day
        val seed = Calendar.getInstance().apply { timeInMillis = scheduleTime }
        val format =
            if (DateFormat.is24HourFormat(this)) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H
        val builder =
            MaterialTimePicker.Builder()
                .setTheme(R.style.thread_time_picker)
                .setTimeFormat(format)
                .setHour(seed.get(Calendar.HOUR_OF_DAY))
                .setMinute(seed.get(Calendar.MINUTE))
        if (retry) builder.setTitleText(R.string.compose_scheduled_future)

        val picker = builder.build()
        bindTimePicker(picker)
        picker.show(supportFragmentManager, SCHEDULE_TIME_TAG)
    }

    private fun bindTimePicker(picker: MaterialTimePicker) {
        picker.addOnPositiveButtonClickListener { onScheduleTimePicked(picker.hour, picker.minute) }
    }

    private fun onScheduleTimePicked(hour: Int, minute: Int) {
        val day =
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = scheduleDay }
        val scheduled =
            Calendar.getInstance()
                .apply {
                    clear()
                    set(
                        day.get(Calendar.YEAR),
                        day.get(Calendar.MONTH),
                        day.get(Calendar.DAY_OF_MONTH),
                        hour,
                        minute,
                    )
                }
                .timeInMillis
        scheduleTime = scheduled

        if (scheduled <= System.currentTimeMillis()) {
            showTimePicker(scheduleDay, retry = true)
            return
        }

        scheduleSelectedIntent.onNext(scheduled)
    }

    private fun nextFullHour(): Long =
        Calendar.getInstance()
            .apply {
                add(Calendar.HOUR_OF_DAY, 1)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            .timeInMillis
}
