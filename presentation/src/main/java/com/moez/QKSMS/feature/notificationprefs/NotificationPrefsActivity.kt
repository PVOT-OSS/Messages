/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.notificationprefs

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.CompoundButton
import androidx.annotation.StringRes
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import com.jakewharton.rxbinding2.view.clicks
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import dagger.android.AndroidInjection
import io.reactivex.Observable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.QkDialog
import org.prauga.messages.common.ViewModelFactory
import org.prauga.messages.common.base.QkThemedActivity
import org.prauga.messages.common.util.extensions.animateLayoutChanges
import org.prauga.messages.common.util.extensions.setVisible
import org.prauga.messages.common.widget.PreferenceView
import org.prauga.messages.databinding.NotificationPrefsActivityBinding

class NotificationPrefsActivity :
    QkThemedActivity<NotificationPrefsActivityBinding>(NotificationPrefsActivityBinding::inflate),
    NotificationPrefsView {

    @Inject lateinit var previewModeDialog: QkDialog

    @Inject lateinit var actionsDialog: QkDialog

    @Inject lateinit var viewModelFactory: ViewModelFactory

    override val preferenceClickIntent: Subject<PreferenceView> = PublishSubject.create()
    override val previewModeSelectedIntent by lazy { previewModeDialog.adapter.menuItemClicks }
    override val ringtoneSelectedIntent: Subject<String> = PublishSubject.create()
    override val actionsSelectedIntent by lazy { actionsDialog.adapter.menuItemClicks }

    private val viewModel by lazy {
        ViewModelProvider(this, viewModelFactory)[NotificationPrefsViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidInjection.inject(this)
        super.onCreate(savedInstanceState)
        setTitle(R.string.title_notification_prefs)
        showBackButton(true)
        supportActionBar?.setHomeAsUpIndicator(R.drawable.thread_back_circle)
        viewModel.bindView(this)

        binding.preferences.postDelayed({ binding.preferences?.animateLayoutChanges = true }, 100)

        val hasOreo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

        binding.notificationsO.setVisible(hasOreo)
        binding.notifications.setVisible(!hasOreo)
        binding.vibration.setVisible(!hasOreo)
        binding.ringtone.setVisible(!hasOreo)

        previewModeDialog.setTitle(R.string.settings_notification_previews_title)
        previewModeDialog.adapter.setData(R.array.notification_preview_options)
        actionsDialog.adapter.setData(R.array.notification_actions)

        binding.preferencesScroll.setOnScrollChangeListener { view, _, _, _, _ ->
            syncToolbarDivider(view)
        }

        // Listen to clicks for all of the preferences
        val actions = listOf(binding.action1, binding.action2, binding.action3)
        listOf(binding.notificationsCard, binding.actionsCard, binding.qkreplyCard)
            .flatMap { card -> card.children.filterIsInstance<PreferenceView>().toList() }
            .map { preference -> preference.clicks().map { preference } }
            .let { Observable.merge(it) }
            .doOnNext { preference ->
                if (preference in actions) actionsDialog.title = preference.title
            }
            .autoDispose(scope())
            .subscribe(preferenceClickIntent)
    }

    override fun render(state: NotificationPrefsState) {
        if (state.threadId != 0L) {
            title = state.conversationTitle
        }

        binding.notifications.findViewById<CompoundButton>(R.id.checkbox)?.isChecked =
            state.notificationsEnabled
        binding.previews.summary = state.previewSummary
        previewModeDialog.adapter.selectedItem = state.previewId
        binding.wake.findViewById<CompoundButton>(R.id.checkbox)?.isChecked = state.wakeEnabled
        binding.silentNotContact.findViewById<CompoundButton>(R.id.checkbox)?.isChecked =
            state.silentNotContact
        binding.silentNotContact.isVisible = state.threadId == 0L
        binding.vibration.findViewById<CompoundButton>(R.id.checkbox)?.isChecked =
            state.vibrationEnabled
        binding.ringtone.summary = state.ringtoneName

        binding.actionsTitle.isVisible = state.threadId == 0L
        binding.actionsCard.isVisible = state.threadId == 0L
        binding.action1.isVisible = state.threadId == 0L
        binding.action1.summary = state.action1Summary
        binding.action2.isVisible = state.threadId == 0L
        binding.action2.summary = state.action2Summary
        binding.action3.isVisible = state.threadId == 0L
        binding.action3.summary = state.action3Summary

        binding.qkreplyTitle.isVisible = state.threadId == 0L
        binding.qkreplyCard.isVisible = state.threadId == 0L
        binding.qkreply.findViewById<CompoundButton>(R.id.checkbox)?.isChecked =
            state.qkReplyEnabled
        binding.qkreply.isVisible = state.threadId == 0L
        binding.qkreplyTapDismiss.isVisible = state.threadId == 0L
        binding.qkreplyTapDismiss.isEnabled = state.qkReplyEnabled
        binding.qkreplyTapDismiss.findViewById<CompoundButton>(R.id.checkbox)?.isChecked =
            state.qkReplyTapDismiss
    }

    private fun syncToolbarDivider(scrollView: View) {
        binding.toolbarDivider.alpha = if (scrollView.canScrollVertically(-1)) 1f else 0f
    }

    override fun showPreviewModeDialog() = previewModeDialog.show(this)

    override fun showRingtonePicker(default: Uri?) {
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, default)
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
        startActivityForResult(intent, 123)
    }

    override fun showActionDialog(@StringRes title: Int, selected: Int) {
        actionsDialog.setTitle(title)
        actionsDialog.adapter.selectedItem = selected
        actionsDialog.show(this)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 123 && resultCode == Activity.RESULT_OK) {
            val uri: Uri? = data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            ringtoneSelectedIntent.onNext(uri?.toString() ?: "")
        }
    }
}
