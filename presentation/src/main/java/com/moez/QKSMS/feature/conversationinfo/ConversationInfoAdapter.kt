/*
 * SPDX-FileCopyrightText: 2020 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversationinfo

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Switch
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import com.jakewharton.rxbinding2.view.clicks
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkAdapter
import org.prauga.messages.common.base.QkViewHolder
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.common.util.extensions.resolveThemeColorStateList
import org.prauga.messages.common.util.extensions.setVisible
import org.prauga.messages.databinding.ConversationInfoSettingsBinding
import org.prauga.messages.databinding.ConversationMediaListItemBinding
import org.prauga.messages.databinding.ConversationRecipientListItemBinding
import org.prauga.messages.databinding.InfoHeaderBinding
import org.prauga.messages.databinding.InfoMediaHeaderBinding
import org.prauga.messages.databinding.InfoRecipientsBinding
import org.prauga.messages.extensions.isVideo
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoHeader
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoMedia
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoMediaHeader
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoRecipients
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoSettings
import org.prauga.messages.util.GlideApp
import org.prauga.messages.util.PhoneNumberUtils

class ConversationInfoAdapter
@Inject
constructor(
    private val context: Context,
    private val colors: Colors,
    private val phoneNumberUtils: PhoneNumberUtils,
) : QkAdapter<ConversationInfoItem, QkViewHolder>() {

    companion object {
        const val TYPE_RECIPIENTS = 0
        const val TYPE_SETTINGS = 1
        const val TYPE_MEDIA = 2
        const val TYPE_HEADER = 3
        const val TYPE_MEDIA_HEADER = 4
    }

    val recipientClicks: Subject<Long> = PublishSubject.create()
    val recipientLongClicks: Subject<Long> = PublishSubject.create()
    val callClicks: Subject<Long> = PublishSubject.create()
    val themeClicks: Subject<Long> = PublishSubject.create()
    val nameClicks: Subject<Unit> = PublishSubject.create()
    val hideAlertsClicks: Subject<Unit> = PublishSubject.create()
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
                setGutters(binding.root, parent.width)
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

                    binding.actionCall.setOnClickListener { recipientId()?.run(callClicks::onNext) }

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
                setGutters(binding.root, parent.width)
                binding.recipients.clipToOutline = true
                QkViewHolder(binding.root)
            }

            TYPE_SETTINGS -> {
                val binding = ConversationInfoSettingsBinding.inflate(inflater, parent, false)
                setGutters(binding.root, parent.width)
                QkViewHolder(binding.root).apply {
                    binding.root.children.forEach { card -> card.clipToOutline = true }
                    binding.groupName.clicks().subscribe(nameClicks)
                    binding.hideAlerts.setOnClickListener {
                        binding.hideAlertsSwitch.toggle()
                        hideAlertsClicks.onNext(Unit)
                    }
                    ViewCompat.setAccessibilityDelegate(
                        binding.hideAlerts,
                        object : AccessibilityDelegateCompat() {
                            override fun onInitializeAccessibilityNodeInfo(
                                host: View,
                                info: AccessibilityNodeInfoCompat,
                            ) {
                                super.onInitializeAccessibilityNodeInfo(host, info)
                                info.className = Switch::class.java.name
                                info.isCheckable = true
                                info.checked =
                                    if (binding.hideAlertsSwitch.isChecked) {
                                        AccessibilityNodeInfo.CHECKED_STATE_TRUE
                                    } else {
                                        AccessibilityNodeInfo.CHECKED_STATE_FALSE
                                    }
                            }
                        },
                    )
                    binding.notifications.clicks().subscribe(notificationClicks)
                    binding.markUnread.clicks().subscribe(markUnreadClicks)
                    binding.archive.clicks().subscribe(archiveClicks)
                    binding.block.clicks().subscribe(blockClicks)
                    binding.delete.clicks().subscribe(deleteClicks)
                }
            }

            TYPE_MEDIA_HEADER -> {
                val binding = InfoMediaHeaderBinding.inflate(inflater, parent, false)
                setGutters(binding.root, parent.width)
                QkViewHolder(binding.root)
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
                val validRecipients = item.recipients.filter { it.isValid }
                val recipient = validRecipients.singleOrNull()

                binding.avatars.recipients = validRecipients

                binding.title.collapseEnabled = item.collapsible
                binding.title.text = item.title

                binding.address.text = recipient?.address?.let(phoneNumberUtils::formatNumber)
                binding.address.setVisible(recipient?.hasOwnName() == true)

                binding.identity.isClickable = recipient != null
                binding.identity.isLongClickable = recipient != null

                binding.actions.setVisible(recipient != null)
                binding.actionCall.isVisible =
                    recipient != null && recipient.address.none { it.isLetter() }
                binding.actionContact.setImageResource(
                    when (recipient?.contact) {
                        null -> R.drawable.inbox_menu_add_contact
                        else -> R.drawable.info_ic_contact
                    }
                )
                binding.actionContact.contentDescription =
                    binding.root.context.getString(
                        when (recipient?.contact) {
                            null -> R.string.main_menu_add_contact
                            else -> R.string.info_view_contact
                        }
                    )
            }

            is ConversationInfoRecipients -> {
                val binding = InfoRecipientsBinding.bind(holder.containerView)
                val inflater = LayoutInflater.from(binding.root.context)

                binding.recipients.removeAllViews()
                val validRecipients = item.recipients.filter { it.isValid }
                validRecipients.forEachIndexed { index, recipient ->
                    val row =
                        ConversationRecipientListItemBinding.inflate(
                            inflater,
                            binding.recipients,
                            true,
                        )
                    val recipientId = recipient.id

                    row.avatar.setRecipient(recipient)

                    row.name.text = recipient.getInfoDisplayName()

                    row.address.text = phoneNumberUtils.formatNumber(recipient.address)
                    row.address.setVisible(recipient.hasOwnName())

                    row.add.setVisible(recipient.contact == null)
                    row.divider.setVisible(index < validRecipients.lastIndex)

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

                binding.hideAlerts.isEnabled = !item.blocked
                binding.hideAlertsSwitch.isChecked = item.muted

                binding.notifications.isEnabled = !item.blocked

                binding.archive.isEnabled = !item.blocked
                binding.archive.setText(
                    when (item.archived) {
                        true -> R.string.info_unarchive
                        false -> R.string.info_archive
                    }
                )

                val res = binding.root.resources
                val members = item.recipients.takeIf { it.isValid }?.size ?: 0
                binding.block.text =
                    when {
                        item.blocked -> res.getString(R.string.info_unblock)
                        members > 1 ->
                            res.getQuantityString(
                                R.plurals.info_block_members_title,
                                members,
                                members,
                            )
                        else -> res.getString(R.string.info_block)
                    }
                binding.block.setTextColor(
                    binding.root.context.resolveThemeColorStateList(
                        when (item.blocked) {
                            true -> android.R.attr.textColorPrimary
                            false -> R.attr.colorError
                        }
                    )
                )
            }

            ConversationInfoMediaHeader -> Unit

            is ConversationInfoMedia -> {
                val binding = ConversationMediaListItemBinding.bind(holder.containerView)
                val part = item.value

                GlideApp.with(context).load(part.getUri()).centerCrop().into(binding.thumbnail)

                binding.video.isVisible = part.isVideo()
                binding.root.contentDescription =
                    binding.root.context.getString(
                        when (part.isVideo()) {
                            true -> R.string.info_media_video
                            false -> R.string.info_media_photo
                        }
                    )
            }
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (data[position]) {
            is ConversationInfoHeader -> TYPE_HEADER
            is ConversationInfoRecipients -> TYPE_RECIPIENTS
            is ConversationInfoSettings -> TYPE_SETTINGS
            ConversationInfoMediaHeader -> TYPE_MEDIA_HEADER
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

            old is ConversationInfoMediaHeader && new is ConversationInfoMediaHeader -> {
                true
            }

            old is ConversationInfoMedia && new is ConversationInfoMedia -> {
                old.value.id == new.value.id
            }

            else -> false
        }
    }

    private fun setGutters(view: View, parentWidth: Int) {
        val resources = view.resources
        val width =
            parentWidth.takeIf { it > 0 }
                ?: resources.configuration.screenWidthDp.dpToPx(view.context)
        val gutter = resources.getDimensionPixelSize(R.dimen.info_gutter)
        val maxWidth = resources.getDimensionPixelSize(R.dimen.info_content_max_width)
        val padding = maxOf(gutter, (width - maxWidth) / 2)
        view.updatePaddingRelative(start = padding, end = padding)
    }
}
