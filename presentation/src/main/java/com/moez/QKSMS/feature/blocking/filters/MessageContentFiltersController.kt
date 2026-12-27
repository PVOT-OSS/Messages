/*
 * SPDX-FileCopyrightText: 2025 peanut250 <209579534+peanut250@users.noreply.github.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.blocking.filters

import android.content.DialogInterface
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.jakewharton.rxbinding2.view.clicks
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import io.reactivex.Observable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkController
import org.prauga.messages.common.widget.PreferenceView
import org.prauga.messages.feature.settings.bindToolbarDivider
import org.prauga.messages.injection.appComponent
import org.prauga.messages.model.MessageContentFilterData

class MessageContentFiltersController :
    QkController<
        MessageContentFiltersView,
        MessageContentFiltersState,
        MessageContentFiltersPresenter,
    >(),
    MessageContentFiltersView {

    @Inject override lateinit var presenter: MessageContentFiltersPresenter

    private lateinit var add: ImageView
    private lateinit var filters: RecyclerView
    private lateinit var empty: View

    private val adapter = MessageContentFiltersAdapter()
    private val saveFilterSubject: Subject<MessageContentFilterData> = PublishSubject.create()

    init {
        appComponent.inject(this)
        retainViewMode = RetainViewMode.RETAIN_DETACH
        layoutRes = R.layout.message_content_filters_controller
    }

    override fun onAttach(view: View) {
        super.onAttach(view)
        presenter.bindIntents(this)
        setTitle(R.string.message_content_filters_title)
        showBackButton(true)
        bindToolbarDivider(filters)
    }

    override fun onViewCreated() {
        super.onViewCreated()

        val view = containerView ?: return

        add = view.findViewById(R.id.add)
        filters = view.findViewById(R.id.filters)
        empty = view.findViewById(R.id.empty)

        adapter.emptyView = empty
        filters.adapter = adapter
    }

    private var activeDialog: AlertDialog? = null

    override fun onDestroyView(view: View) {
        activeDialog?.dismiss()
        activeDialog = null
        adapter.emptyView = null
        super.onDestroyView(view)
    }

    override fun render(state: MessageContentFiltersState) {
        adapter.updateData(state.filters)
    }

    override fun removeFilter(): Observable<Long> = adapter.removeMessageContentFilter

    override fun addFilter(): Observable<*> = add.clicks()

    override fun saveFilter(): Observable<MessageContentFilterData> = saveFilterSubject

    override fun showAddDialog() {
        if (activeDialog?.isShowing == true) return
        val host = activity ?: return
        val layout =
            LayoutInflater.from(host).inflate(R.layout.message_content_filters_add_dialog, null)
        val addDialog = layout.findViewById<LinearLayout>(R.id.add_dialog)
        val input = layout.findViewById<EditText>(R.id.input)
        val caseSensitivity = layout.findViewById<PreferenceView>(R.id.caseSensitivity)
        val regexp = layout.findViewById<PreferenceView>(R.id.regexp)
        val contacts = layout.findViewById<PreferenceView>(R.id.contacts)

        (0 until addDialog.childCount)
            .map { index -> addDialog.getChildAt(index) }
            .mapNotNull { view -> view as? PreferenceView }
            .map { preference -> preference.clicks().map { preference } }
            .let { Observable.merge(it) }
            .autoDispose(scope())
            .subscribe {
                it.findViewById<CompoundButton>(R.id.checkbox)?.let { checkbox ->
                    checkbox.isChecked = !checkbox.isChecked
                }
                caseSensitivity.isEnabled =
                    !(regexp.findViewById<CompoundButton>(R.id.checkbox)?.isChecked ?: false)
            }

        val dialog =
            AlertDialog.Builder(host, R.style.AppThemeDialog)
                .setTitle(R.string.message_content_filters_dialog_title)
                .setView(layout)
                .setPositiveButton(R.string.message_content_filters_dialog_create) { _, _ ->
                    var text = input.text.toString()
                    if (!text.isBlank()) {
                        if (
                            !(regexp.findViewById<CompoundButton>(R.id.checkbox)?.isChecked
                                ?: false)
                        )
                            text = text.trim()
                        saveFilterSubject.onNext(
                            MessageContentFilterData(
                                text,
                                (caseSensitivity
                                    .findViewById<CompoundButton>(R.id.checkbox)
                                    ?.isChecked == true) &&
                                    !(regexp.findViewById<CompoundButton>(R.id.checkbox)?.isChecked
                                        ?: false),
                                regexp.findViewById<CompoundButton>(R.id.checkbox)?.isChecked ==
                                    true,
                                contacts.findViewById<CompoundButton>(R.id.checkbox)?.isChecked ==
                                    true,
                            )
                        )
                    }
                }
                .setNegativeButton(R.string.button_cancel) { _, _ -> }
                .setOnDismissListener { activeDialog = null }
                .create()

        input.doAfterTextChanged { text ->
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.isEnabled = !text.isNullOrBlank()
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            val create = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            if (create?.isEnabled == true) create.performClick()
            true
        }

        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.isEnabled = input.text.isNotBlank()
            input.requestFocus()
            dialog.window?.let { window ->
                WindowCompat.getInsetsController(window, input).show(WindowInsetsCompat.Type.ime())
            }
        }

        activeDialog = dialog
        dialog.show()
    }
}
