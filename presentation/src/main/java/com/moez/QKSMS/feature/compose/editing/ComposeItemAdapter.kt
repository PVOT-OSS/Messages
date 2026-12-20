/*
 * SPDX-FileCopyrightText: 2019 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose.editing

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.rxkotlin.plusAssign
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkAdapter
import org.prauga.messages.common.base.QkViewHolder
import org.prauga.messages.common.util.SearchHighlighter
import org.prauga.messages.common.util.extensions.forwardTouches
import org.prauga.messages.databinding.ContactListItemBinding
import org.prauga.messages.extensions.associateByNotNull
import org.prauga.messages.extensions.removeAccents
import org.prauga.messages.model.Contact
import org.prauga.messages.model.ContactGroup
import org.prauga.messages.model.Conversation
import org.prauga.messages.model.PhoneNumber
import org.prauga.messages.model.Recipient
import org.prauga.messages.repository.ConversationRepository
import org.prauga.messages.util.PhoneNumberUtils

class ComposeItemAdapter
@Inject
constructor(
    private val conversationRepo: ConversationRepository,
    private val highlighter: SearchHighlighter,
    private val phoneNumberUtils: PhoneNumberUtils,
) : QkAdapter<ComposeItem, QkViewHolder>() {

    val clicks: Subject<ComposeItem> = PublishSubject.create()
    val longClicks: Subject<ComposeItem> = PublishSubject.create()

    private val numbersViewPool = RecyclerView.RecycledViewPool()
    private val disposables = CompositeDisposable()

    var recipients: Map<String, Recipient> = mapOf()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    var showIndex: Boolean = true

    var query: String = ""
        set(value) {
            field = value.trim()
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): QkViewHolder {
        val layoutInflater = LayoutInflater.from(parent.context)
        val binding = ContactListItemBinding.inflate(layoutInflater, parent, false)

        binding.numbers.setRecycledViewPool(numbersViewPool)
        binding.numbers.adapter = PhoneNumberAdapter(phoneNumberUtils, highlighter)
        binding.numbers.forwardTouches(binding.root)

        return QkViewHolder(binding.root).apply {
            binding.root.setOnClickListener {
                val item = getItemOrNull(adapterPosition) ?: return@setOnClickListener
                clicks.onNext(item)
            }
            binding.root.setOnLongClickListener {
                val item = getItemOrNull(adapterPosition) ?: return@setOnLongClickListener true
                longClicks.onNext(item)
                true
            }
        }
    }

    override fun onBindViewHolder(holder: QkViewHolder, position: Int) {
        val prevItem = if (position > 0) getItem(position - 1) else null
        val item = getItem(position)

        when (item) {
            is ComposeItem.New -> bindNew(holder, item.value)
            is ComposeItem.Recent -> bindRecent(holder, item.value, prevItem)
            is ComposeItem.Starred -> bindStarred(holder, item.value, prevItem)
            is ComposeItem.Person -> bindPerson(holder, item.value, prevItem)
            is ComposeItem.Group -> bindGroup(holder, item.value, prevItem)
        }
    }

    private fun bindNew(holder: QkViewHolder, contact: Contact) {
        val binding = ContactListItemBinding.bind(holder.containerView)

        binding.index.isVisible = false

        binding.icon.isVisible = false

        binding.avatar.recipients = listOf(createRecipient(contact))

        binding.title.text = contact.numbers.joinToString { it.address }

        binding.subtitle.isVisible = false

        binding.numbers.isVisible = false
    }

    private fun bindRecent(holder: QkViewHolder, conversation: Conversation, prev: ComposeItem?) {
        val binding = ContactListItemBinding.bind(holder.containerView)

        binding.index.isVisible = false

        binding.icon.isVisible = prev !is ComposeItem.Recent
        binding.icon.setImageResource(R.drawable.ic_history_black_24dp)

        binding.avatar.recipients = conversation.recipients

        binding.title.text = conversation.getTitle()

        binding.subtitle.isVisible = conversation.recipients.size > 1 && conversation.name.isBlank()
        binding.subtitle.text =
            conversation.recipients.joinToString(", ") { recipient -> recipient.getDisplayName() }
        binding.subtitle.collapseEnabled = conversation.recipients.size > 1

        binding.numbers.isVisible = conversation.recipients.size == 1
        bindNumbers(
            binding,
            conversation.recipients
                .mapNotNull { recipient -> recipient.contact }
                .flatMap { contact -> contact.numbers },
        )
    }

    private fun bindStarred(holder: QkViewHolder, contact: Contact, prev: ComposeItem?) {
        val binding = ContactListItemBinding.bind(holder.containerView)

        binding.index.isVisible = false

        binding.icon.isVisible = prev !is ComposeItem.Starred
        binding.icon.setImageResource(R.drawable.ic_star_black_24dp)

        binding.avatar.recipients = listOf(createRecipient(contact))

        binding.title.text = highlight(contact.name)

        binding.subtitle.isVisible = false

        binding.numbers.isVisible = true
        bindNumbers(binding, contact.numbers)
    }

    private fun bindGroup(holder: QkViewHolder, group: ContactGroup, prev: ComposeItem?) {
        val binding = ContactListItemBinding.bind(holder.containerView)

        binding.index.isVisible = false

        binding.icon.isVisible = prev !is ComposeItem.Group
        binding.icon.setImageResource(R.drawable.ic_people_black_24dp)

        binding.avatar.recipients = group.contacts.map(::createRecipient)

        binding.title.text = highlight(group.title)

        binding.subtitle.isVisible = true
        binding.subtitle.text = group.contacts.joinToString(", ") { it.name }
        binding.subtitle.collapseEnabled = group.contacts.size > 1

        binding.numbers.isVisible = false
    }

    private fun bindPerson(holder: QkViewHolder, contact: Contact, prev: ComposeItem?) {
        val binding = ContactListItemBinding.bind(holder.containerView)

        val index = indexLabel(contact.name)
        binding.index.text = index
        binding.index.isVisible =
            showIndex && (prev !is ComposeItem.Person || indexLabel(prev.value.name) != index)

        binding.icon.isVisible = false

        binding.avatar.recipients = listOf(createRecipient(contact))

        binding.title.text = highlight(contact.name)

        binding.subtitle.isVisible = false

        binding.numbers.isVisible = true
        bindNumbers(binding, contact.numbers)
    }

    private fun bindNumbers(binding: ContactListItemBinding, numbers: List<PhoneNumber>) {
        val adapter = binding.numbers.adapter as PhoneNumberAdapter
        adapter.data = numbers
        adapter.query = query
    }

    private fun highlight(text: String): CharSequence {
        return if (query.isEmpty()) text else highlighter.highlight(text, query)
    }

    private fun indexLabel(name: String): String {
        val first = name.firstOrNull()?.takeIf { it.isLetter() } ?: return "#"
        val base = first.toString().removeAccents().firstOrNull() ?: first
        return base.uppercaseChar().toString()
    }

    private fun createRecipient(contact: Contact): Recipient {
        return recipients[contact.lookupKey]
            ?: Recipient(address = contact.numbers.firstOrNull()?.address ?: "", contact = contact)
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        disposables +=
            conversationRepo
                .getUnmanagedRecipients()
                .map { recipients ->
                    recipients.associateByNotNull { recipient -> recipient.contact?.lookupKey }
                }
                .subscribe { recipients -> this@ComposeItemAdapter.recipients = recipients }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        disposables.clear()
    }

    override fun areItemsTheSame(old: ComposeItem, new: ComposeItem): Boolean {
        val oldIds = old.getContacts().map { contact -> contact.lookupKey }
        val newIds = new.getContacts().map { contact -> contact.lookupKey }
        return oldIds == newIds
    }

    override fun areContentsTheSame(old: ComposeItem, new: ComposeItem): Boolean {
        return false
    }
}
