/*
 * SPDX-FileCopyrightText: 2020 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversationinfo

import android.content.Context
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.TextViewCompat
import com.jakewharton.rxbinding2.view.clicks
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkAdapter
import org.prauga.messages.common.base.QkViewHolder
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.common.util.extensions.setVisible
import org.prauga.messages.common.widget.GroupAvatarView
import org.prauga.messages.databinding.ConversationInfoSettingsBinding
import org.prauga.messages.databinding.ConversationMediaListItemBinding
import org.prauga.messages.databinding.ConversationRecipientListItemBinding
import org.prauga.messages.databinding.InfoHeaderBinding
import org.prauga.messages.databinding.InfoRecipientsBinding
import org.prauga.messages.extensions.isVideo
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoHeader
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoMedia
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoRecipients
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoSettings
import org.prauga.messages.util.GlideApp

class ConversationInfoAdapter
@Inject
constructor(private val context: Context, private val colors: Colors) :
    QkAdapter<ConversationInfoItem, QkViewHolder>() {

    companion object {
        const val TYPE_RECIPIENTS = 0
        const val TYPE_SETTINGS = 1
        const val TYPE_MEDIA = 2
        const val TYPE_HEADER = 3
    }

    val recipientClicks: Subject<Long> = PublishSubject.create()
    val recipientLongClicks: Subject<Long> = PublishSubject.create()
    val callClicks: Subject<Long> = PublishSubject.create()
    val themeClicks: Subject<Long> = PublishSubject.create()
    val nameClicks: Subject<Unit> = PublishSubject.create()
    val notificationClicks: Subject<Unit> = PublishSubject.create()
    val markUnreadClicks: Subject<Unit> = PublishSubject.create()
    val archiveClicks: Subject<Unit> = PublishSubject.create()
    val blockClicks: Subject<Unit> = PublishSubject.create()
    val deleteClicks: Subject<Unit> = PublishSubject.create()
    val mediaClicks: Subject<Long> = PublishSubject.create()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): QkViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> {
                val binding = InfoHeaderBinding.inflate(inflater, parent, false)
                QkViewHolder(binding.root).apply {
                    val recipientId = {
                        val item = getItemOrNull(adapterPosition) as? ConversationInfoHeader
                        item?.recipients?.singleOrNull()?.id
                    }

                    binding.identity.setOnClickListener {
                        recipientId()?.run(recipientClicks::onNext)
                    }

                    binding.identity.setOnLongClickListener {
                        recipientId()?.run(recipientLongClicks::onNext)
                        true
                    }

                    binding.actionCall.setOnClickListener {
                        recipientId()?.run(callClicks::onNext)
                    }

                    binding.actionContact.setOnClickListener {
                        recipientId()?.run(recipientClicks::onNext)
                    }

                    binding.actionCopy.setOnClickListener {
                        recipientId()?.run(recipientLongClicks::onNext)
                    }

                    binding.actions.children.forEach { action -> action.clipToOutline = true }
                }
            }

            TYPE_RECIPIENTS -> {
                val binding = InfoRecipientsBinding.inflate(inflater, parent, false)
                binding.recipients.clipToOutline = true
                QkViewHolder(binding.root)
            }

            TYPE_SETTINGS -> {
                val binding = ConversationInfoSettingsBinding.inflate(inflater, parent, false)
                QkViewHolder(binding.root).apply {
                    binding.root.children.forEach { card -> card.clipToOutline = true }
                    binding.groupName.clicks().subscribe(nameClicks)
                    binding.notifications.clicks().subscribe(notificationClicks)
                    binding.markUnread.clicks().subscribe(markUnreadClicks)
                    binding.archive.clicks().subscribe(archiveClicks)
                    binding.block.clicks().subscribe(blockClicks)
                    binding.delete.clicks().subscribe(deleteClicks)
                }
            }

            TYPE_MEDIA -> {
                val binding = ConversationMediaListItemBinding.inflate(inflater, parent, false)
                QkViewHolder(binding.root).apply {
                    binding.root.setOnClickListener {
                        val item = getItemOrNull(adapterPosition) as? ConversationInfoMedia
                        item?.value?.id?.run(mediaClicks::onNext)
                    }
                }
            }

            else -> throw IllegalStateException()
        }
    }

    override fun onBindViewHolder(holder: QkViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is ConversationInfoHeader -> {
                val binding = InfoHeaderBinding.bind(holder.containerView)
                val recipient = item.recipients.singleOrNull()

                binding.avatars.recipients = item.recipients
                scaleAvatar(binding.avatars, recipient != null)

                binding.title.text = item.title

                binding.address.text = recipient?.address
                binding.address.setVisible(recipient?.contact != null)

                binding.identity.isClickable = recipient != null
                binding.identity.isLongClickable = recipient != null

                binding.actions.setVisible(recipient != null)
                binding.actionContact.setImageResource(
                    when (recipient?.contact) {
                        null -> R.drawable.ic_person_add_black_24dp
                        else -> R.drawable.ic_person_black_24dp
                    }
                )
                binding.actionContact.contentDescription =
                    binding.root.context.getString(
                        when (recipient?.contact) {
                            null -> R.string.main_menu_add_contact
                            else -> R.string.compose_vcard_label
                        }
                    )
            }

            is ConversationInfoRecipients -> {
                val binding = InfoRecipientsBinding.bind(holder.containerView)
                val inflater = LayoutInflater.from(binding.root.context)

                binding.recipients.removeAllViews()
                item.recipients.forEachIndexed { index, recipient ->
                    val row =
                        ConversationRecipientListItemBinding.inflate(
                            inflater,
                            binding.recipients,
                            true,
                        )
                    val recipientId = recipient.id

                    row.avatar.setRecipient(recipient)

                    row.name.text = recipient.contact?.name ?: recipient.address

                    row.address.text = recipient.address
                    row.address.setVisible(recipient.contact != null)

                    row.add.setVisible(recipient.contact == null)
                    row.divider.setVisible(index < item.recipients.lastIndex)

                    row.root.setOnClickListener { recipientClicks.onNext(recipientId) }
                    row.root.setOnLongClickListener {
                        recipientLongClicks.onNext(recipientId)
                        true
                    }
                }
            }

            is ConversationInfoSettings -> {
                val binding = ConversationInfoSettingsBinding.bind(holder.containerView)
                binding.groupNameSummary.text = item.name
                binding.groupNameSummary.setVisible(item.name.isNotEmpty())

                binding.notifications.isEnabled = !item.blocked

                binding.archive.isEnabled = !item.blocked
                binding.archive.setText(
                    when (item.archived) {
                        true -> R.string.info_unarchive
                        false -> R.string.info_archive
                    }
                )

                binding.block.setText(
                    when (item.blocked) {
                        true -> R.string.info_unblock
                        false -> R.string.info_block
                    }
                )
            }

            is ConversationInfoMedia -> {
                val binding = ConversationMediaListItemBinding.bind(holder.containerView)
                val part = item.value

                GlideApp.with(context).load(part.getUri()).fitCenter().into(binding.thumbnail)

                binding.video.isVisible = part.isVideo()
            }
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (data[position]) {
            is ConversationInfoHeader -> TYPE_HEADER
            is ConversationInfoRecipients -> TYPE_RECIPIENTS
            is ConversationInfoSettings -> TYPE_SETTINGS
            is ConversationInfoMedia -> TYPE_MEDIA
        }
    }

    override fun areItemsTheSame(old: ConversationInfoItem, new: ConversationInfoItem): Boolean {
        return when {
            old is ConversationInfoHeader && new is ConversationInfoHeader -> {
                true
            }

            old is ConversationInfoRecipients && new is ConversationInfoRecipients -> {
                true
            }

            old is ConversationInfoSettings && new is ConversationInfoSettings -> {
                true
            }

            old is ConversationInfoMedia && new is ConversationInfoMedia -> {
                old.value.id == new.value.id
            }

            else -> false
        }
    }

    private fun scaleAvatar(avatars: GroupAvatarView, large: Boolean) {
        val avatar = avatars.findViewById<View>(R.id.avatar1) ?: return

        avatar.findViewById<TextView>(R.id.initial)?.let { initial ->
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                initial,
                12,
                if (large) 40 else 22,
                1,
                TypedValue.COMPLEX_UNIT_SP,
            )
        }

        avatar.findViewById<View>(R.id.icon)?.updateLayoutParams {
            val size = (if (large) 44 else 24).dpToPx(context)
            width = size
            height = size
        }
    }
}
