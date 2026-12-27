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
import android.content.ContentValues
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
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
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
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
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.core.view.forEach
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.view.updatePaddingRelative
import androidx.dynamicanimation.animation.DynamicAnimation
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
import org.prauga.messages.common.util.ClipboardUtils
import org.prauga.messages.common.util.DateFormatter
import org.prauga.messages.common.util.Motion
import org.prauga.messages.common.util.Spring
import org.prauga.messages.common.util.cancelSprings
import org.prauga.messages.common.util.extensions.autoScrollToStart
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.common.util.extensions.getColorCompat
import org.prauga.messages.common.util.extensions.scrapViews
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.common.util.extensions.setVisible
import org.prauga.messages.common.util.extensions.showKeyboard
import org.prauga.messages.common.util.fadeVisible
import org.prauga.messages.common.util.popIn
import org.prauga.messages.common.util.popOut
import org.prauga.messages.common.util.popVisible
import org.prauga.messages.common.util.spring
import org.prauga.messages.common.util.springScale
import org.prauga.messages.common.util.stagger
import org.prauga.messages.common.widget.MicInputCloudView
import org.prauga.messages.common.widget.MotionItemAnimator
import org.prauga.messages.common.widget.MotionPopupWindow
import org.prauga.messages.common.widget.isBusinessSender
import org.prauga.messages.databinding.ComposeActivityBinding
import org.prauga.messages.databinding.ReactionSheetBinding
import org.prauga.messages.databinding.ThreadMenuBinding
import org.prauga.messages.databinding.ThreadMenuItemBinding
import org.prauga.messages.extensions.mapNotNull
import org.prauga.messages.feature.compose.editing.ChipsAdapter
import org.prauga.messages.feature.contacts.ContactsActivity
import org.prauga.messages.model.Attachment
import org.prauga.messages.model.Recipient
import org.prauga.messages.repository.EmojiReactionRepository
import timber.log.Timber

private const val SCHEDULE_DATE_TAG = "schedule_date"
private const val SCHEDULE_TIME_TAG = "schedule_time"
private const val SCHEDULE_DAY_KEY = "schedule_day"
private const val SCHEDULE_TIME_KEY = "schedule_seed"
private const val CONTACTS_PENDING_KEY = "contacts_pending"
private const val IS_SELECTION_KEY = "is_selection"
private const val DEFAULT_DIM_AMOUNT = 0.32f
private const val SHEET_EXIT_TIMEOUT = 420L
private const val LIFT_HANDOVER_MILLIS = 48L
private const val ATTACH_RISE_DP = 8
private const val BLUR_RADIUS_DP = 10f
private const val RISE_OUTGOING_DP = 28
private const val RISE_INCOMING_DP = 14
private const val TITLE_MIN_CENTRED_DP = 96
private const val DIVIDER_FADE_MILLIS = 150L
private const val FIRST_FRAME_TIMEOUT_MS = 300L

class ComposeActivity :
    QkThemedActivity<ComposeActivityBinding>(ComposeActivityBinding::inflate), ComposeView {

    @Inject lateinit var composeAttachmentAdapter: ComposeAttachmentAdapter
    @Inject lateinit var chipsAdapter: ChipsAdapter
    @Inject lateinit var dateFormatter: DateFormatter
    @Inject lateinit var emojiReactions: EmojiReactionRepository
    @Inject lateinit var messageAdapter: MessagesAdapter
    @Inject lateinit var navigator: Navigator
    @Inject lateinit var viewModelFactory: ViewModelFactory

    override val activityVisibleIntent: Subject<Boolean> = PublishSubject.create()
    override val chipsSelectedIntent: Subject<HashMap<String, String?>> = PublishSubject.create()
    override val chipDeletedIntent: Subject<Recipient> by lazy { chipsAdapter.chipDeleted }
    override val menuReadyIntent: Observable<Unit> = menu.map { Unit }
    override val optionsItemIntent: Subject<Int> = PublishSubject.create()
    private var avatarKey: Any? = null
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
    override val messageMenuIntent: Subject<Pair<Int, Long>> = PublishSubject.create()
    override val replyIntent: Subject<Long> = PublishSubject.create()
    override val replyCancelIntent by lazy { binding.replyCancel.clicks() }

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
    private var contactsPending = false
    private var skipNextShowContacts = false
    private var closeShown: Boolean? = null
    private var scheduledHintShown = false
    private var groupSummaryOn: Boolean? = null
    private var titleChevron = false
    private var browsing = false
    private var canReplyHere = true
    private var moreItems = emptySet<Int>()
    private var moreMenu: MotionPopupWindow? = null
    private var reactionSheet: PopupWindow? = null
    private var reactionSheetClose: (() -> Unit)? = null
    private var composeBarShown: Boolean? = null
    private val anchorDataObserver =
        object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() {
                binding.messageList.post { anchorListToContent() }
            }

            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                binding.messageList.post { anchorListToContent() }
            }

            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                binding.messageList.post { anchorListToContent() }
            }
        }
    private val releaseFirstFrameRunnable = Runnable { releaseFirstFrame() }
    private val buttonRole =
        object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: AccessibilityNodeInfoCompat,
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
    private var noReplyShown = false
    private var counterShown = false
    private var shadeShown = false
    private var attachShown = false
    private var blurAnimator: ValueAnimator? = null
    private var blurRadius = 0f
    private var titleBarDividerShown = false
    private var scheduleTime = 0L
    private var scheduleDay = 0L
    private var firstFrameHeld = true
    private var holdsThread = false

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
        skipNextShowContacts = savedInstanceState?.getBoolean(CONTACTS_PENDING_KEY) == true
        isSelection = savedInstanceState?.getBoolean(IS_SELECTION_KEY) == true
        chipsAdapter.cardAnchor = binding.recipients
        holdFirstFrame()
        viewModel.bindView(this)

        findViewById<View>(android.R.id.content).background = barScrim
        followKeyboard()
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
        binding.messageList.itemAnimator = MotionItemAnimator { holder ->
            (if (messageAdapter.isOutgoing(holder)) RISE_OUTGOING_DP else RISE_INCOMING_DP)
                .dpToPx(this)
                .toFloat()
        }
        messageAdapter.registerAdapterDataObserver(anchorDataObserver)
        binding.messageList.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            anchorListToContent()
        }
        BubbleSwipeReply(
                this,
                canReply = { holder ->
                    browsing &&
                        canReplyHere &&
                        binding.composeBar.isVisible &&
                        messageAdapter.canReplyAt(holder.bindingAdapterPosition)
                },
                onReply = { holder ->
                    messageAdapter.getItemId(holder.bindingAdapterPosition).let(replyIntent::onNext)
                },
            )
            .attachToRecyclerView(binding.messageList)
        binding.messageList.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) =
                    syncTitleBarDivider()
            }
        )

        binding.messageAttachments.adapter = composeAttachmentAdapter

        binding.message.supportsInputContent = true
        if (resources.configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO) {
            binding.message.requestFocus()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.getDrawable(this, R.drawable.cursor)?.mutate()?.let { cursor ->
                cursor.setTint(getColorCompat(R.color.bubbleOutgoing))
                binding.message.textCursorDrawable = cursor
            }
        }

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

        disposables.add(messageLongPressIntent.subscribe { payload -> showReactionSheet(payload) })
    }

    override fun onStart() {
        super.onStart()
        activityVisibleIntent.onNext(true)
    }

    override fun onPause() {
        super.onPause()
        activityVisibleIntent.onNext(false)
        moreMenu?.dismiss()
        reactionSheet?.dismiss()
    }

    override fun onDestroy() {
        super.onDestroy()

        // stop any playing audio
        QkMediaPlayer.reset()

        window.decorView.removeCallbacks(releaseFirstFrameRunnable)
        messageAdapter.unregisterAdapterDataObserver(anchorDataObserver)
        moreMenu?.dismissImmediately()
        moreMenu = null
        reactionSheetClose?.invoke()
        reactionSheetClose = null
        reactionSheet = null
        blurAnimator?.cancel()
        applyBlur(0f)
        barScrimAnimator?.cancel()
        seekBarUpdater?.dispose()
        messageAdapter.release()
        binding.chips.adapter = null
        disposables.clear()
    }

    override fun render(state: ComposeState) {
        if (state.hasError) {
            finish()
            return
        }
        if (firstFrameHeld && (state.messages != null || state.threadId == 0L && !holdsThread)) {
            binding.root.post(::releaseFirstFrame)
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
        if (state.editingMode != closeShown) {
            closeShown = state.editingMode
            if (state.editingMode) binding.toolbar.navigationIcon = null
            else binding.toolbar.setNavigationIcon(R.drawable.thread_back_circle)
        }
        val conversation = state.messages?.first?.takeIf { it.isValid }
        binding.toolbarAvatar.setVisible(
            conversation != null && state.selectedMessages == 0 && state.query.isEmpty()
        )
        if (conversation != null) {
            val key =
                conversation.id to
                    conversation.recipients.map {
                        Triple(it.id, it.contact?.lastUpdate, it.contact?.photoUri)
                    }
            if (key != avatarKey) {
                avatarKey = key
                binding.toolbarAvatar.recipients = conversation.recipients
            }
        }

        val noReply = !state.editingMode && state.validRecipientNumbers == 0
        val showComposeBar = !state.loading && !noReply
        if (showComposeBar != composeBarShown) {
            composeBarShown = showComposeBar
            binding.composeBar.setVisible(showComposeBar)
        }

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
            if (browsing && canReplyHere) add(R.id.info)
            if (browsing && state.hasScheduledMessages) add(R.id.viewScheduledMessages)
            if (!state.editingMode && state.selectedMessages == 0 && state.canSend) {
                add(R.id.clearDraft)
            }
            if (selecting && messageAdapter.itemCount > 1) add(R.id.select_all)
            if (selecting && state.selectedMessages == 1) add(R.id.details)
            if (selecting && state.selectedMessagesHaveText) {
                add(R.id.copy)
                add(R.id.share)
            }
            if (!state.editingMode && state.selectedMessages == 1) add(R.id.forward)
            if (selecting) add(R.id.show_status)
        }

        val toolbarMenu = binding.toolbar.menu
        toolbarMenu.findItem(R.id.add)?.isVisible = false
        toolbarMenu.findItem(R.id.call)?.isVisible = browsing && state.canCall
        toolbarMenu.findItem(R.id.delete)?.isVisible = selecting
        toolbarMenu.findItem(R.id.previous)?.isVisible =
            state.selectedMessages == 0 && state.query.isNotEmpty()
        toolbarMenu.findItem(R.id.next)?.isVisible =
            state.selectedMessages == 0 && state.query.isNotEmpty()
        toolbarMenu.findItem(R.id.clear)?.isVisible =
            state.selectedMessages == 0 && state.query.isNotEmpty()
        toolbarMenu.findItem(R.id.closeNew)?.isVisible = state.editingMode
        toolbarMenu.findItem(R.id.more)?.isVisible = moreItems.isNotEmpty()

        chipsAdapter.data = state.selectedChips

        binding.loading.setVisible(state.loading)

        binding.sendAsGroup.setVisible(
            state.editingMode && state.selectedChips.size >= 2 && state.groupMmsAllowed
        )
        binding.sendAsGroupSwitch.isChecked = state.sendAsGroup
        if (state.sendAsGroup != groupSummaryOn) {
            groupSummaryOn = state.sendAsGroup
            binding.sendAsGroupSummary.setText(
                if (state.sendAsGroup) R.string.compose_send_group_summary
                else R.string.newmsg_send_group_summary_off
            )
            binding.sendAsGroupBackground.contentDescription =
                getString(R.string.compose_send_group_title) +
                    ", " +
                    binding.sendAsGroupSummary.text
        }

        val showList = !state.editingMode || state.sendAsGroup || state.selectedChips.size == 1
        binding.messageList.setVisible(showList)
        messageAdapter.emptyView = if (showList) binding.messagesEmpty else null
        if (!showList) binding.messagesEmpty.isVisible = false
        messageAdapter.data = state.messages
        messageAdapter.highlight = state.searchSelectionId
        syncTitleBarDivider()

        binding.scheduledGroup.isVisible = state.scheduled != 0L
        val reply = state.replyTo
        binding.replyPreview.fadeVisible(reply != null && binding.composeBar.isVisible)
        if (reply != null) {
            binding.replyTitle.text =
                reply.name?.let { name -> getString(R.string.thread_reply_to, name) }
                    ?: getString(R.string.thread_reply_to_self)
            binding.replyText.text = reply.snippet
        }
        binding.scheduledTime.text = dateFormatter.getScheduledTimestamp(state.scheduled)
        if ((state.scheduled != 0L) != scheduledHintShown) {
            scheduledHintShown = state.scheduled != 0L
            binding.message.setHint(
                if (scheduledHintShown) R.string.thread_attach_later else R.string.compose_hint
            )
        }

        binding.messageAttachments.fadeVisible(
            showComposeBar && state.attachments.isNotEmpty(),
            ATTACH_RISE_DP.dpToPx(this).toFloat(),
        )
        composeAttachmentAdapter.data = state.attachments

        binding.attach.contentDescription =
            getString(if (state.attaching) R.string.thread_close else R.string.compose_attach_cd)
        if (state.attaching != attachShown) {
            attachShown = state.attaching
            binding.attach.animate().rotation(if (state.attaching) 135f else 0f).start()
            showAttachMenu(state.attaching)
        }

        binding.shadeBackground.apply {
            when {
                state.attaching -> elevation = 4.dpToPx(context).toFloat() // below attach menu
                state.audioMsgRecording ->
                    elevation = 5.dpToPx(context).toFloat() // above attach menu
            }
        }
        val shade = state.attaching || state.audioMsgRecording
        if (shade != shadeShown) {
            shadeShown = shade
            if (shade) dismissKeyboard()
            showShade(shade)
        }

        // show or hide audio message recording panel and shade background
        binding.audioMsgBackground.isVisible = state.audioMsgRecording

        binding.counter.text = state.remaining
        val counter = showComposeBar && state.remaining.isNotBlank()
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
        binding.send.popVisible(
            !noReply && state.canSend && !state.loading && state.scheduled == 0L
        )
        binding.recordAudioMsg.popVisible(
            !noReply && !(state.canSend && !state.loading),
            if (noReply) View.GONE else View.INVISIBLE,
        )
        binding.scheduledSend.popVisible(
            !noReply && state.canSend && (state.scheduled != 0L) && !state.loading
        )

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
                    try {
                        ContextCompat.startActivity(
                            this,
                            Intent(Intent.ACTION_VIEW).setData(uri),
                            null,
                        )
                    } catch (e: ActivityNotFoundException) {
                        Timber.w(e)
                    }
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
        dismissKeyboard()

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
                .setTitleText(R.string.thread_attach_later)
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
        if (skipNextShowContacts) {
            skipNextShowContacts = false
            return
        }

        dismissKeyboard()
        // Track if this is the initial contact selection (no existing chips)
        isSelection = chips.isEmpty()
        val serialized =
            HashMap(chips.associate { chip -> chip.address to chip.contact?.lookupKey })
        val intent =
            Intent(this, ContactsActivity::class.java)
                .putExtra(ContactsActivity.SharingKey, sharing)
                .putExtra(ContactsActivity.ChipsKey, serialized)
        contactsPending = true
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
            aboveComposer()
            show()
        }
    }

    override fun showScheduledSnackbar() {
        Snackbar.make(binding.contentView, R.string.compose_scheduled_toast, Snackbar.LENGTH_LONG)
            .run {
                setAction(R.string.scheduled_title) {
                    optionsItemIntent.onNext(R.id.viewScheduledMessages)
                }
                setActionTextColor(colors.theme().theme)
                aboveComposer()
                show()
            }
    }

    override fun showDeleteDialog(selection: Selection) {
        val count = selection.count
        val dialog =
            AlertDialog.Builder(this, R.style.AppThemeDialog_Destructive)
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
                    when (item.itemId) {
                        R.id.more -> showMoreMenu(view)
                        R.id.closeNew -> optionsItemIntent.onNext(android.R.id.home)
                        else -> optionsItemIntent.onNext(item.itemId)
                    }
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
        if (requestCode == ComposeView.SelectContactRequestCode) {
            contactsPending = false
            skipNextShowContacts = false
        }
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
        outState.putBoolean(CONTACTS_PENDING_KEY, contactsPending)
        outState.putBoolean(IS_SELECTION_KEY, isSelection)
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
            else (width - left - right - 2 * gap).coerceAtLeast(0)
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

        binding.shadeBackground.fadeVisible(show)
        barScrimAnimator?.cancel()
        barScrimAnimator =
            ValueAnimator.ofInt(barScrimLevel, if (show) 255 else 0).apply {
                duration =
                    if (!Motion.enabled(this@ComposeActivity)) 0L
                    else if (show) Motion.CHANGE else Motion.FADE_OUT
                interpolator = if (show) Motion.emphasizedDecelerate else Motion.emphasizedAccelerate
                addUpdateListener { animator ->
                    barScrimLevel = animator.animatedValue as Int
                    barScrim.alpha = barScrimLevel
                }
                start()
            }
    }

    private fun showMoreMenu(view: View) {
        if (isFinishing || isDestroyed || !binding.root.isAttachedToWindow) return
        moreMenu?.dismiss()

        val anchor = (view as? ViewGroup)?.getChildAt(0) ?: view
        val entries = PopupMenu(this, anchor).menu
        menuInflater.inflate(R.menu.thread_more, entries)

        val content = ThreadMenuBinding.inflate(layoutInflater)
        val popup = MotionPopupWindow(content.root, 0, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        popup.rows = content.threadMenuRows

        var group: Int? = null
        entries.forEach { item ->
            if (item.itemId !in moreItems) return@forEach

            if (group != null && group != item.groupId) {
                layoutInflater.inflate(
                    R.layout.inbox_filter_menu_divider,
                    content.threadMenuRows,
                    true,
                )
            }
            group = item.groupId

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

        content.root.clipToOutline = true
        val availableHeight = (popup.getMaxAvailableHeight(anchor, offset) - margin).coerceAtLeast(1)
        popup.width = width
        popup.height = min(content.root.measuredHeight, availableHeight).coerceAtLeast(1)
        popup.elevation = resources.getDimension(R.dimen.inbox_filter_menu_elevation)
        popup.isOutsideTouchable = true
        popup.setOnDismissListener { moreMenu = null }
        moreMenu = popup
        popup.showAsDropDown(anchor, 0, offset, Gravity.END)
    }

    private fun showAttachMenu(show: Boolean) {
        val menu = binding.attachMenu
        val pivotX = { if (menu.layoutDirection == View.LAYOUT_DIRECTION_RTL) menu.width else 0 }
        if (show) {
            binding.attaching.isVisible = true
            if (!Motion.enabled(this)) return
            menu.alpha = 0f
            menu.doOnPreDraw {
                menu.popIn(pivotX().toFloat(), menu.height.toFloat(), 0.85f)
                (menu.getChildAt(0) as? ViewGroup)?.stagger(
                    rise = ATTACH_RISE_DP.dpToPx(this).toFloat(),
                    delay = 30L,
                )
            }
        } else if (Motion.enabled(this) && menu.isLaidOut && menu.isVisible) {
            menu.pivotX = pivotX().toFloat()
            menu.pivotY = menu.height.toFloat()
            menu.popOut(0.9f) {
                if (!attachShown) binding.attaching.isVisible = false
                menu.alpha = 1f
                menu.scaleX = 1f
                menu.scaleY = 1f
            }
        } else {
            binding.attaching.isVisible = false
        }
    }

    private fun showReactionSheet(payload: MessageLongPress) {
        binding.root.post {
            if (!isFinishing && !isDestroyed && payload.anchor.isAttachedToWindow) {
                openReactionSheet(payload)
            }
        }
    }

    private fun openReactionSheet(payload: MessageLongPress) {
        val targetMessage =
            messageRepo.getMessage(payload.messageId)?.takeIf { it.isValid } ?: return
        val outgoing = targetMessage.isMe()
        val canQuote = ReplyQuote.canQuote(targetMessage)
        val sheet = ReactionSheetBinding.inflate(layoutInflater)
        val anchor = payload.anchor
        val held =
            generateSequence(anchor) { it.parent as? View }
                .firstOrNull { it.parent === binding.messageList } ?: anchor
        val hasText = payload.body.isNotBlank()

        val stage = FrameLayout(this).apply { contentDescription = getString(R.string.thread_close) }
        val scrim = View(this).apply { setBackgroundColor(scrimColor) }
        stage.addView(scrim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val leave = SheetExit()
        lateinit var forceClose: () -> Unit
        val popup =
            object : PopupWindow(stage, MATCH_PARENT, MATCH_PARENT, true) {
                    override fun dismiss() {
                        if (leave.started) return
                        leave.started = true
                        reactionSheet = null
                        val done = { forceClose() }
                        if (isFinishing || isDestroyed || !stage.isAttachedToWindow) done()
                        else leave.run(done)
                    }

                    fun closeNow() {
                        if (isShowing) super.dismiss()
                    }
                }
                .apply {
                    animationStyle = 0
                    isClippingEnabled = false
                    setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                }
        forceClose = {
            leave.started = true
            stage.removeCallbacks(null)
            held.alpha = 1f
            blurAnimator?.cancel()
            applyBlur(0f)
            popup.closeNow()
            if (reactionSheet === popup) reactionSheet = null
            if (reactionSheetClose === forceClose) reactionSheetClose = null
        }
        reactionSheet = popup
        reactionSheetClose = forceClose
        stage.setOnClickListener { popup.dismiss() }
        sheet.root.setOnClickListener { popup.dismiss() }

        val business =
            messageAdapter.data
                ?.first
                ?.takeIf { it.isValid }
                ?.recipients
                ?.any { recipient ->
                    isBusinessSender(recipient.address, recipient.contact != null)
                } ?: false
        sheet.reactionRow.isVisible = payload.canReact && canReplyHere && !business
        val mine =
            if (sheet.reactionRow.isVisible) emojiReactions.myReactionEmoji(payload.messageId)
            else null
        listOf(
                sheet.reactionLove to "❤️",
                sheet.reactionLike to "👍",
                sheet.reactionDislike to "👎",
                sheet.reactionLaugh to "😂",
                sheet.reactionEmphasize to "‼️",
                sheet.reactionQuestion to "❓",
            )
            .forEach { (button, emoji) ->
                ViewCompat.setAccessibilityDelegate(button, buttonRole)
                val chosen = emoji == mine
                button.isSelected = chosen
                if (chosen) {
                    ViewCompat.setStateDescription(
                        button,
                        getString(R.string.thread_reaction_chosen),
                    )
                }
                button.setOnClickListener {
                    reactionSelectedIntent.onNext(
                        ReactionSelection(payload.messageId, emoji, isRemoval = chosen)
                    )
                    popup.dismiss()
                }
            }

        sheet.actionReply.apply {
            isVisible = canReplyHere && binding.composeBar.isVisible && canQuote
            ViewCompat.setAccessibilityDelegate(this, buttonRole)
            setOnClickListener {
                popup.dismiss()
                replyIntent.onNext(payload.messageId)
            }
        }

        sheet.actionCopy.apply {
            isVisible = hasText
            ViewCompat.setAccessibilityDelegate(this, buttonRole)
            setOnClickListener {
                ClipboardUtils.copy(this@ComposeActivity, payload.body.take(250_000))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    val copied = R.string.toast_copied
                    Snackbar.make(binding.contentView, copied, Snackbar.LENGTH_SHORT).run {
                        aboveComposer()
                        show()
                    }
                }
                popup.dismiss()
            }
        }

        sheet.actionShare.apply {
            isVisible = hasText
            ViewCompat.setAccessibilityDelegate(this, buttonRole)
            setOnClickListener {
                popup.dismiss()
                if (payload.body.length > 250_000) {
                    messageMenuIntent.onNext(R.id.share to payload.messageId)
                } else {
                    val intent =
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, payload.body)
                        }
                    try {
                        startActivity(
                            Intent.createChooser(intent, getString(R.string.compose_menu_share))
                        )
                    } catch (e: RuntimeException) {
                        Timber.w(e)
                    }
                }
            }
        }

        sheet.actionSelectAll.apply {
            ViewCompat.setAccessibilityDelegate(this, buttonRole)
            setOnClickListener {
                popup.dismiss()
                optionsItemIntent.onNext(R.id.select_all)
            }
        }

        listOf(
                sheet.actionForward to R.id.forward,
                sheet.actionDetails to R.id.show_status,
                sheet.actionDelete to R.id.delete,
            )
            .forEach { (row, itemId) ->
                ViewCompat.setAccessibilityDelegate(row, buttonRole)
                row.setOnClickListener {
                    popup.dismiss()
                    messageMenuIntent.onNext(itemId to payload.messageId)
                }
            }

        val root = binding.root
        if (root.width <= 0 || root.height <= 0) return
        val margin = 16.dpToPx(this)
        val gap = 8.dpToPx(this)
        val row = sheet.reactionRow
        val card = sheet.threadSheetCard
        val showRow = row.isVisible

        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        if (showRow) row.measure(unspecified, unspecified)
        card.measure(unspecified, unspecified)
        val width =
            maxOf(
                    if (showRow) row.measuredWidth else 0,
                    card.measuredWidth,
                    resources.getDimensionPixelSize(R.dimen.inbox_filter_menu_width),
                )
                .coerceAtMost((root.width - 2 * margin).coerceAtLeast(1))
                .coerceAtLeast(1)
        val exactWidth = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
        if (showRow) row.measure(exactWidth, unspecified)
        card.measure(exactWidth, unspecified)
        val rowHeight = if (showRow) row.measuredHeight else 0
        val rowSpace = if (showRow) rowHeight + gap else 0
        var cardHeight = card.measuredHeight

        // Measured and drawn at full size: the press squeeze would crop the far edges and the tail
        val squeezed =
            generateSequence(anchor) { (it.parent as? View)?.takeIf { _ -> it !== held } }
                .plus(held)
                .distinct()
                .filter { it.scaleX != 1f || it.scaleY != 1f }
                .toList()
        val pressed = squeezed.firstOrNull()?.scaleX ?: 1f
        squeezed.forEach { view ->
            view.cancelSprings()
            view.scaleX = 1f
            view.scaleY = 1f
        }

        val rootLocation = IntArray(2).also(root::getLocationOnScreen)
        val anchorLocation = IntArray(2).also(anchor::getLocationOnScreen)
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
        val top = toolbarLocation[1] + binding.toolbar.height + gap
        val bottom = floorTop - gap

        val local = Rect()
        val shown = anchor.getLocalVisibleRect(local) && !local.isEmpty
        if (!shown) local.set(0, 0, anchor.width, anchor.height)
        val target = Rect(local).apply { offset(anchorLocation[0], anchorLocation[1]) }
        val fits = rowSpace + target.height() + gap + cardHeight <= bottom - top
        val lifted = if (shown && fits) snapshot(anchor, local) else null
        squeezed.forEach { view ->
            view.scaleX = pressed
            view.scaleY = pressed
        }

        val bubble = lifted?.let { Rect(target) }
        val stackTop: Int
        var cardAbove = false
        if (bubble != null) {
            val reactionsFit = bubble.top - rowSpace >= top
            when {
                reactionsFit && bubble.bottom + gap + cardHeight <= bottom -> {
                    stackTop = bubble.top - rowSpace
                }
                bubble.top - rowSpace - gap - cardHeight >= top && bubble.bottom <= bottom -> {
                    cardAbove = true
                    stackTop = bubble.top - rowSpace - gap - cardHeight
                }
                else -> {
                    val block = rowSpace + bubble.height() + gap + cardHeight
                    stackTop = (bubble.top - rowSpace).coerceIn(top, bottom - block)
                    bubble.offsetTo(bubble.left, stackTop + rowSpace)
                }
            }
        } else {
            val safeBottom = bottom.coerceAtLeast(top + rowSpace + 1)
            val room = safeBottom - top - rowSpace
            if (room in 1 until cardHeight) cardHeight = room
            val stack = rowSpace + cardHeight
            val above = target.top - gap - stack
            val below = target.bottom + gap
            stackTop =
                when {
                    above >= top -> above
                    below + stack <= safeBottom -> below
                    else -> (safeBottom - stack).coerceAtLeast(top)
                }
        }
        val cardTop =
            when {
                cardAbove -> stackTop
                bubble != null -> bubble.bottom + gap
                else -> stackTop + rowSpace
            }
        val rowTop = if (cardAbove && bubble != null) bubble.top - rowSpace else stackTop

        val rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val minX = rootLocation[0] + margin
        val maxX = (rootLocation[0] + root.width - margin - width).coerceAtLeast(minX)
        val left =
            (if (outgoing != rtl) anchorLocation[0] + anchor.width - width else anchorLocation[0])
                .coerceIn(minX, maxX)

        val rowArea = Rect(left, rowTop, left + width, rowTop + rowHeight)
        val cardArea = Rect(left, cardTop, left + width, cardTop + cardHeight)
        val box = Rect(cardArea)
        if (showRow) box.union(rowArea)
        if (bubble != null) box.union(bubble)

        sheet.root.layoutDirection = root.layoutDirection
        if (showRow) placeIn(box, row, rowArea, rtl)
        placeIn(box, card, cardArea, rtl)
        if (bubble != null) {
            sheet.threadSheetBubble.setImageBitmap(lifted)
            sheet.threadSheetBubble.isVisible = true
            placeIn(box, sheet.threadSheetBubble, bubble, rtl)
        }

        val window = IntArray(2).also(root.rootView::getLocationOnScreen)
        stage.addView(
            sheet.root,
            FrameLayout.LayoutParams(box.width(), box.height(), Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = box.left - window[0]
                topMargin = box.top - window[1]
            },
        )
        val bubbleView = sheet.threadSheetBubble.takeIf { bubble != null }
        val moved = bubble?.let { (target.top - it.top).toFloat() } ?: 0f
        val towardsEnd = outgoing != rtl
        val rise = 6f * resources.displayMetrics.density

        stage.doOnPreDraw {
            if (!Motion.enabled(this@ComposeActivity)) {
                if (bubbleView != null) held.alpha = 0f
                blurBehind(true)
                return@doOnPreDraw
            }
            scrim.alpha = 0f
            scrim
                .animate()
                .alpha(1f)
                .setDuration(Motion.CHANGE)
                .setInterpolator(Motion.standard)
                .start()
            blurBehind(true)
            bubbleView?.run {
                pivotX = width / 2f
                pivotY = height / 2f
                scaleX = pressed
                scaleY = pressed
                translationY = moved
                stage.postDelayed({ if (!leave.started) held.alpha = 0f }, LIFT_HANDOVER_MILLIS)
                springScale(1f, Spring.Lift)
                spring(DynamicAnimation.TRANSLATION_Y, 0f, Spring.Settle)
            }
            if (showRow) {
                row.popIn(if (towardsEnd) row.width.toFloat() else 0f, row.height.toFloat(), 0.6f)
                row.children.forEachIndexed { index, emoji ->
                    emoji.popIn(from = 0.3f, spec = Spring.Lift, delay = 30L + index * 22L)
                }
            }
            val below = card.top >= (bubbleView?.bottom ?: (target.bottom - box.top))
            card.popIn(
                if (towardsEnd) card.width.toFloat() else 0f,
                if (below) 0f else card.height.toFloat(),
                0.82f,
                delay = 40L,
            )
            (card.getChildAt(0) as? ViewGroup)?.stagger(rise = -rise, delay = 90L)
        }

        leave.animation = { done ->
            var finished = false
            val finish = {
                if (!finished) {
                    finished = true
                    done()
                }
            }
            scrim
                .animate()
                .alpha(0f)
                .setDuration(Motion.CHANGE)
                .setInterpolator(Motion.standard)
                .start()
            blurBehind(false)
            if (showRow) row.popOut(0.85f) {}
            card.popOut(0.9f) {}
            if (bubbleView != null) {
                bubbleView.springScale(1f, Spring.Settle)
                bubbleView.spring(
                    DynamicAnimation.TRANSLATION_Y,
                    moved,
                    Spring.Settle,
                    onEnd = finish,
                )
                stage.postDelayed(finish, SHEET_EXIT_TIMEOUT)
            } else {
                stage.postDelayed(finish, Motion.CHANGE)
            }
        }

        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, 0, 0)
    }

    private fun blurBehind(on: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val target = if (on) BLUR_RADIUS_DP * resources.displayMetrics.density else 0f
        blurAnimator?.cancel()
        if (!Motion.enabled(this)) {
            applyBlur(target)
            return
        }
        blurAnimator =
            ValueAnimator.ofFloat(blurRadius, target).apply {
                duration = Motion.CHANGE
                interpolator = Motion.standard
                addUpdateListener { applyBlur(it.animatedValue as Float) }
                start()
            }
    }

    private fun applyBlur(radius: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        blurRadius = radius
        window.decorView.setRenderEffect(
            if (radius < 0.5f) null
            else RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
        )
    }

    private class SheetExit {
        var started = false
        var animation: ((() -> Unit) -> Unit)? = null

        fun run(done: () -> Unit) = animation?.invoke(done) ?: done()
    }

    private fun placeIn(box: Rect, child: View, area: Rect, rtl: Boolean) {
        child.layoutParams =
            FrameLayout.LayoutParams(area.width(), area.height(), Gravity.TOP or Gravity.START)
                .apply {
                    topMargin = area.top - box.top
                    marginStart = if (rtl) box.right - area.right else area.left - box.left
                }
    }

    private fun snapshot(view: View, area: Rect): Bitmap? {
        if (area.width() <= 0 || area.height() <= 0) return null
        return try {
            val bitmap = Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ARGB_8888)
            Canvas(bitmap).run {
                translate(-area.left.toFloat(), -area.top.toFloat())
                view.draw(this)
            }
            bitmap
        } catch (e: RuntimeException) {
            Timber.w(e)
            null
        } catch (e: OutOfMemoryError) {
            Timber.w(e)
            null
        }
    }

    private fun Snackbar.aboveComposer() {
        if (binding.messageBackground.isVisible) setAnchorView(binding.messageBackground)
    }

    private fun dismissKeyboard() {
        getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(binding.message.windowToken, 0)
    }

    /** Short threads start under the header, long ones at the newest message; true if it flipped */
    /**
     * Resize the screen with the keyboard frame by frame, so the message bar and the newest
     * messages ride on top of it instead of jumping to where it will end up.
     */
    private fun followKeyboard() {
        val content = findViewById<View>(android.R.id.content)
        val bars = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        val ime = WindowInsetsCompat.Type.ime()
        var activeImeAnimations = 0
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val edges = insets.getInsets(bars or ime)
            view.updatePadding(
                left = edges.left,
                top = edges.top,
                right = edges.right,
                bottom = if (activeImeAnimations > 0) view.paddingBottom else edges.bottom,
            )
            insets
        }
        ViewCompat.setWindowInsetsAnimationCallback(
            content,
            object :
                WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onPrepare(animation: WindowInsetsAnimationCompat) {
                    if (animation.typeMask and ime != 0) activeImeAnimations++
                }

                override fun onProgress(
                    insets: WindowInsetsCompat,
                    running: List<WindowInsetsAnimationCompat>,
                ): WindowInsetsCompat {
                    if (running.any { it.typeMask and ime != 0 }) {
                        content.updatePadding(bottom = insets.getInsets(bars or ime).bottom)
                    }
                    return insets
                }

                override fun onEnd(animation: WindowInsetsAnimationCompat) {
                    if (animation.typeMask and ime == 0) return
                    activeImeAnimations = (activeImeAnimations - 1).coerceAtLeast(0)
                    if (activeImeAnimations == 0) ViewCompat.requestApplyInsets(content)
                }
            },
        )
    }

    private fun holdFirstFrame() {
        holdsThread = intent.getLongExtra("threadId", 0L) != 0L
        val root = window.decorView
        root.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (firstFrameHeld) return false
                    root.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            }
        )
        root.postDelayed(releaseFirstFrameRunnable, FIRST_FRAME_TIMEOUT_MS)
    }

    private fun releaseFirstFrame() {
        if (!firstFrameHeld || isDestroyed) return
        firstFrameHeld = false
        window.decorView.removeCallbacks(releaseFirstFrameRunnable)
        window.decorView.invalidate()
        binding.root.post {
            if (isDestroyed) return@post
            binding.contentView.layoutTransition =
                LayoutTransition().apply {
                    disableTransitionType(LayoutTransition.CHANGING)
                    disableTransitionType(LayoutTransition.APPEARING)
                    disableTransitionType(LayoutTransition.DISAPPEARING)
                }
        }
    }

    private fun anchorListToContent(): Boolean {
        val list = binding.messageList
        val manager = list.layoutManager as? LinearLayoutManager ?: return false
        val count = messageAdapter.itemCount
        if (count == 0 || list.isLayoutRequested) return false

        val overflows = list.computeVerticalScrollRange() > list.computeVerticalScrollExtent()
        if (manager.stackFromEnd == overflows) return false

        manager.stackFromEnd = overflows
        if (overflows) list.scrollToPosition(count - 1)
        return true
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
                .setTimeFormat(format)
                .setHour(seed.get(Calendar.HOUR_OF_DAY))
                .setMinute(seed.get(Calendar.MINUTE))
        builder.setTitleText(
            if (retry) R.string.compose_scheduled_future else R.string.thread_attach_later
        )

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
