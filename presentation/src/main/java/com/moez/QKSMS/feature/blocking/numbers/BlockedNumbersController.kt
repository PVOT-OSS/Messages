/*
 * SPDX-FileCopyrightText: 2019 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.blocking.numbers

import android.content.DialogInterface
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import com.jakewharton.rxbinding2.view.clicks
import io.reactivex.Observable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkController
import org.prauga.messages.common.util.Colors
import org.prauga.messages.feature.settings.bindToolbarDivider
import org.prauga.messages.injection.appComponent
import org.prauga.messages.util.PhoneNumberUtils

class BlockedNumbersController :
    QkController<BlockedNumbersView, BlockedNumbersState, BlockedNumbersPresenter>(),
    BlockedNumbersView {

    @Inject override lateinit var presenter: BlockedNumbersPresenter
    @Inject lateinit var colors: Colors
    @Inject lateinit var phoneNumberUtils: PhoneNumberUtils

    private lateinit var add: ImageView
    private lateinit var numbersScroll: NestedScrollView
    private lateinit var numbersCard: View
    private lateinit var numbers: RecyclerView
    private lateinit var empty: View

    private val adapter by lazy { BlockedNumbersAdapter(phoneNumberUtils) }
    private val saveAddressSubject: Subject<String> = PublishSubject.create()
    private val reblockSubject: Subject<UnblockedNumber> = PublishSubject.create()
    private var watchingCard = false

    private val cardWatcher =
        object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = syncNumbersCard()

            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = syncNumbersCard()

            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = syncNumbersCard()
        }

    init {
        appComponent.inject(this)
        retainViewMode = RetainViewMode.RETAIN_DETACH
        layoutRes = R.layout.blocked_numbers_controller
    }

    override fun onAttach(view: View) {
        super.onAttach(view)
        presenter.bindIntents(this)
        setTitle(R.string.blocked_numbers_title)
        showBackButton(true)
        bindToolbarDivider(numbersScroll)
    }

    override fun onViewCreated() {
        super.onViewCreated()

        val view = containerView ?: return

        add = view.findViewById(R.id.add)
        numbersScroll = view.findViewById(R.id.numbersScroll)
        numbersCard = view.findViewById(R.id.numbersCard)
        numbers = view.findViewById(R.id.numbers)
        empty = view.findViewById(R.id.empty)

        adapter.emptyView = empty
        if (!watchingCard) adapter.registerAdapterDataObserver(cardWatcher)
        watchingCard = true
        numbers.addItemDecoration(BlockedNumbersDivider(view.context))
        numbers.adapter = adapter
        syncNumbersCard()
    }

    private var addDialog: AlertDialog? = null

    override fun onDestroyView(view: View) {
        addDialog?.dismiss()
        addDialog = null
        adapter.emptyView = null
        if (watchingCard) adapter.unregisterAdapterDataObserver(cardWatcher)
        watchingCard = false
        super.onDestroyView(view)
    }

    override fun render(state: BlockedNumbersState) {
        adapter.updateData(state.numbers)
        syncNumbersCard()
    }

    override fun unblockAddress(): Observable<Long> = adapter.unblockAddress

    override fun reblockAddress(): Observable<UnblockedNumber> = reblockSubject

    override fun addAddress(): Observable<*> = add.clicks()

    override fun saveAddress(): Observable<String> = saveAddressSubject

    override fun showAddDialog() {
        if (addDialog?.isShowing == true) return
        val host = activity ?: return
        val layout =
            LayoutInflater.from(host).inflate(R.layout.blocked_numbers_add_dialog, null)
        val input = layout.findViewById<EditText>(R.id.input)
        val textWatcher = BlockedNumberTextWatcher(input, phoneNumberUtils)
        val dialog =
            AlertDialog.Builder(host, R.style.AppThemeDialog)
                .setTitle(R.string.blocked_numbers_dialog_title)
                .setView(layout)
                .setPositiveButton(R.string.blocked_numbers_dialog_block) { _, _ ->
                    saveAddressSubject.onNext(input.text.toString().trim())
                }
                .setNegativeButton(R.string.button_cancel) { _, _ -> }
                .setOnDismissListener {
                    textWatcher.dispose()
                    addDialog = null
                }
                .create()

        input.doAfterTextChanged { text ->
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.isEnabled = !text.isNullOrBlank()
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            val block = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            if (block?.isEnabled == true) block.performClick()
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

        addDialog = dialog
        dialog.show()
    }

    override fun showUnblocked(number: UnblockedNumber) {
        val root = containerView ?: return
        val shown = phoneNumberUtils.formatNumber(number.address)
        Snackbar.make(
                root,
                root.context.getString(R.string.shared_screens_unblocked_number, shown),
                Snackbar.LENGTH_LONG,
            )
            .setAction(R.string.button_undo) { reblockSubject.onNext(number) }
            .setAnchorView(add)
            .show()
    }

    private fun syncNumbersCard() {
        if (::numbersCard.isInitialized) numbersCard.isVisible = adapter.itemCount > 0
    }
}
