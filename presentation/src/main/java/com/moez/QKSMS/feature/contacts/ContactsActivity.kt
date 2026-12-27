/*
 * SPDX-FileCopyrightText: 2019 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.contacts

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import com.jakewharton.rxbinding2.view.clicks
import com.jakewharton.rxbinding2.widget.editorActions
import com.jakewharton.rxbinding2.widget.textChanges
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import dagger.android.AndroidInjection
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.schedulers.Schedulers
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.ViewModelFactory
import org.prauga.messages.common.base.QkThemedActivity
import org.prauga.messages.common.util.extensions.hideKeyboard
import org.prauga.messages.common.util.extensions.showKeyboard
import org.prauga.messages.common.widget.QkDialog
import org.prauga.messages.databinding.ContactsActivityBinding
import org.prauga.messages.extensions.Optional
import org.prauga.messages.feature.compose.editing.ChipsAdapter
import org.prauga.messages.feature.compose.editing.ComposeItem
import org.prauga.messages.feature.compose.editing.ComposeItemAdapter
import org.prauga.messages.feature.compose.editing.PhoneNumberAction
import org.prauga.messages.feature.compose.editing.PhoneNumberPickerAdapter
import org.prauga.messages.interactor.SyncContacts
import org.prauga.messages.manager.PermissionManager
import org.prauga.messages.model.Recipient
import org.prauga.messages.repository.ContactRepository
import timber.log.Timber

private const val DIVIDER_FADE_MILLIS = 150L

class ContactsActivity :
    QkThemedActivity<ContactsActivityBinding>(ContactsActivityBinding::inflate), ContactsContract {

    companion object {
        const val SharingKey = "sharing"
        const val ChipsKey = "chips"
    }

    @Inject lateinit var contactsAdapter: ComposeItemAdapter
    @Inject lateinit var phoneNumberAdapter: PhoneNumberPickerAdapter
    @Inject lateinit var viewModelFactory: ViewModelFactory
    @Inject lateinit var contactsRepo: ContactRepository
    @Inject lateinit var navigator: Navigator
    @Inject lateinit var permissionManager: PermissionManager
    @Inject lateinit var syncContacts: SyncContacts
    @Inject lateinit var selectedChips: HashMap<String, String?>

    override val queryChangedIntent: Observable<CharSequence> by lazy {
        binding.search.textChanges()
    }
    override val queryClearedIntent: Observable<*> by lazy { binding.cancel.clicks() }
    override val queryEditorActionIntent: Observable<Int> by lazy {
        binding.search.editorActions().filter { actionId ->
            actionId != EditorInfo.IME_ACTION_DONE || !binding.search.text.isNullOrBlank()
        }
    }
    override val composeItemPressedIntent: Subject<ComposeItem> by lazy { contactsAdapter.clicks }
    override val composeItemLongPressedIntent: Subject<ComposeItem> by lazy {
        contactsAdapter.longClicks
    }
    override val phoneNumberSelectedIntent: Subject<Optional<Long>> by lazy {
        phoneNumberAdapter.selectedItemChanges
    }
    override val phoneNumberActionIntent: Subject<PhoneNumberAction> = PublishSubject.create()

    private val viewModel by lazy {
        ViewModelProvider(this, viewModelFactory)[ContactsViewModel::class.java]
    }

    private val phoneNumberDialog by lazy {
        QkDialog(this).apply {
            titleRes = R.string.compose_number_picker_title
            adapter = phoneNumberAdapter
            positiveButton = R.string.compose_number_picker_always
            positiveButtonListener = { phoneNumberActionIntent.onNext(PhoneNumberAction.ALWAYS) }
            negativeButton = R.string.compose_number_picker_once
            negativeButtonListener = { phoneNumberActionIntent.onNext(PhoneNumberAction.JUST_ONCE) }
            cancelListener = { phoneNumberActionIntent.onNext(PhoneNumberAction.CANCEL) }
        }
    }

    private val contactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            contactsBlocked =
                !granted && !shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS)
            updateContactsPermission()
        }

    private var contactsAllowed = true
    private var contactsBlocked = false
    private var currentQuery = ""
    private var shownItems: List<ComposeItem>? = null
    private var dividerShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidInjection.inject(this)
        super.onCreate(savedInstanceState)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        setTitle(
            when (selectedChips.isEmpty()) {
                true -> R.string.shortcut_compose_long_label
                false -> R.string.menu_add_person
            }
        )
        binding.toLabel.text = getString(R.string.compose_details_to, "").trim()
        binding.close.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.allowContacts.setOnClickListener { requestContacts() }
        viewModel.bindView(this)

        binding.contacts.adapter = contactsAdapter
        binding.contacts.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) =
                    syncDivider(recyclerView.canScrollVertically(-1))
            }
        )
        showSelectedChips()
    }

    override fun onResume() {
        super.onResume()
        updateContactsPermission()
    }

    override fun render(state: ContactsState) {
        currentQuery = state.query
        binding.cancel.isInvisible = state.query.isEmpty()

        contactsAdapter.showIndex = state.query.isBlank()
        if (state.composeItems !== shownItems) {
            shownItems = state.composeItems
            contactsAdapter.query = state.query
            contactsAdapter.data = suggestions(state)
        }
        renderEmpty()

        if (state.selectedContact != null && !phoneNumberDialog.isShowing) {
            phoneNumberAdapter.data = state.selectedContact.numbers
            phoneNumberDialog.subtitle = state.selectedContact.name
            phoneNumberDialog.show()
        } else if (state.selectedContact == null && phoneNumberDialog.isShowing) {
            phoneNumberDialog.dismiss()
        }
    }

    override fun clearQuery() {
        binding.search.text = null
    }

    override fun openKeyboard() {
        binding.search.postDelayed({ binding.search.showKeyboard() }, 200)
    }

    override fun finish(result: HashMap<String, String?>) {
        binding.search.hideKeyboard()
        val intent = Intent().putExtra(ChipsKey, result)
        setResult(RESULT_OK, intent)
        super.finish()
    }

    override fun finish() {
        // Set empty result if no result was already set
        val intent = Intent().putExtra(ChipsKey, hashMapOf<String, String?>())
        setResult(RESULT_OK, intent)
        super.finish()
    }

    private fun showSelectedChips() {
        if (selectedChips.isEmpty()) return

        binding.search.hint = null
        binding.selected.setTextColor(ChipsAdapter.chipTextColor(this, colors.theme().theme))

        Observable.fromCallable {
                selectedChips.map { (address, lookupKey) ->
                    val contact = lookupKey?.let(contactsRepo::getUnmanagedContact)
                    Recipient(address = address, contact = contact).getDisplayName()
                }
            }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .autoDispose(scope())
            .subscribe(
                { names ->
                    binding.selected.text = names.joinToString(", ", postfix = ",")
                    binding.selected.isVisible = true
                },
                { error -> Timber.w(error) },
            )
    }

    private fun updateContactsPermission() {
        val allowed = permissionManager.hasContacts()
        if (allowed && !contactsAllowed) syncContacts.execute(Unit)
        contactsAllowed = allowed
        renderEmpty()
    }

    private fun requestContacts() {
        when (contactsBlocked) {
            true -> navigator.showPermissions()
            false -> contactsPermission.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    private fun suggestions(state: ContactsState): List<ComposeItem> {
        if (state.query.isBlank()) return state.composeItems

        val starredKeys =
            state.composeItems.mapNotNullTo(HashSet()) { item ->
                (item as? ComposeItem.Starred)?.value?.lookupKey
            }
        if (starredKeys.isEmpty()) return state.composeItems

        return state.composeItems.filterNot { item ->
            item is ComposeItem.Person && item.value.lookupKey in starredKeys
        }
    }

    private fun renderEmpty() {
        val noItems = contactsAdapter.data.isEmpty()
        val askForContacts = !contactsAllowed && currentQuery.isBlank() && noItems

        binding.empty.setText(
            when (askForContacts) {
                true -> R.string.main_permission_contacts
                false -> R.string.inbox_search_empty_text
            }
        )
        binding.empty.isVisible = askForContacts || (currentQuery.isNotBlank() && noItems)
        binding.allowContacts.isVisible = askForContacts
        if (noItems) syncDivider(false)
    }

    private fun syncDivider(show: Boolean) {
        if (show == dividerShown) return

        dividerShown = show
        binding.divider.animate().cancel()
        binding.divider
            .animate()
            .alpha(if (show) 1f else 0f)
            .setDuration(DIVIDER_FADE_MILLIS)
            .start()
    }
}
