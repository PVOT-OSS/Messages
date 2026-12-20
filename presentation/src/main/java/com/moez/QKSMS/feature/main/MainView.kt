/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.main

import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.reactivex.Observable
import org.prauga.messages.R
import org.prauga.messages.common.base.QkView
import org.prauga.messages.manager.ChangelogManager

interface MainView : QkView<MainState> {

    val onNewIntentIntent: Observable<Intent>
    val activityResumedIntent: Observable<Boolean>
    val queryChangedIntent: Observable<CharSequence>
    val composeIntent: Observable<Unit>
    val drawerToggledIntent: Observable<Boolean>
    val homeIntent: Observable<*>
    val navigationIntent: Observable<NavItem>
    val optionsItemIntent: Observable<Int>
    val filterSelectedIntent: Observable<MessageCategory>
    val unreadToggledIntent: Observable<Unit>

    //    val plusBannerIntent: Observable<*>
    val dismissRatingIntent: Observable<*>
    val rateIntent: Observable<*>
    val conversationsSelectedIntent: Observable<List<Long>>
    val confirmDeleteIntent: Observable<List<Long>>
    val renameConversationIntent: Observable<String>
    val swipeConversationIntent: Observable<Pair<Long, RowAction>>
    val changelogMoreIntent: Observable<*>
    val undoArchiveIntent: Observable<Unit>
    val snackbarButtonIntent: Observable<Unit>

    fun requestDefaultSms()

    fun requestPermissions()

    fun restartActivity()

    fun clearSearch()

    fun clearSelection()

    fun toggleSelectAll()

    fun themeChanged()

    fun showBlockingDialog(conversations: List<Long>, block: Boolean)

    fun showDeleteDialog(conversations: List<Long>)

    fun showRenameDialog(conversationName: String)

    fun showChangelog(changelog: ChangelogManager.CumulativeChangelog)

    fun showArchivedSnackbar(countConversationsArchived: Int, isArchiving: Boolean)

    fun drawerToggled(opened: Boolean)
}

enum class NavItem {
    BACK,
    INBOX,
    ARCHIVED,
    BACKUP,
    SCHEDULED,
    BLOCKING,
    SETTINGS,
    PLUS,
    HELP,
    INVITE,
}

enum class RowAction(
    @DrawableRes val icon: Int,
    @StringRes val label: Int,
    @DrawableRes val swipeIcon: Int,
    val destructive: Boolean = false,
) {
    ARCHIVE(
        R.drawable.inbox_menu_archived,
        R.string.main_menu_archive,
        R.drawable.inbox_swipe_ic_archive,
    ),
    UNARCHIVE(
        R.drawable.inbox_action_unarchive,
        R.string.main_menu_unarchive,
        R.drawable.inbox_swipe_ic_unarchive,
    ),
    DELETE(
        R.drawable.inbox_action_delete,
        R.string.main_menu_delete,
        R.drawable.inbox_swipe_ic_delete,
        destructive = true,
    ),
    BLOCK(
        R.drawable.inbox_menu_blocking,
        R.string.main_menu_block,
        R.drawable.inbox_swipe_ic_block,
        destructive = true,
    ),
    CALL(R.drawable.ic_call_white_24dp, R.string.menu_call, R.drawable.inbox_swipe_ic_call),
    READ(R.drawable.inbox_menu_read, R.string.main_menu_read, R.drawable.inbox_swipe_ic_read),
    UNREAD(
        R.drawable.inbox_menu_unread,
        R.string.main_menu_unread,
        R.drawable.inbox_swipe_ic_unread,
    ),
    SPEAK(R.drawable.ic_round_volume_up_24, R.string.inbox_speak, R.drawable.inbox_swipe_ic_speak),
    MUTE(R.drawable.inbox_alerts_off, R.string.inbox_hide_alerts, R.drawable.inbox_swipe_ic_mute),
    UNMUTE(
        R.drawable.inbox_alerts_on,
        R.string.inbox_show_alerts,
        R.drawable.inbox_swipe_ic_unmute,
    ),
    PIN(R.drawable.inbox_menu_pin, R.string.main_menu_pin, R.drawable.inbox_swipe_ic_pin),
    UNPIN(R.drawable.inbox_menu_unpin, R.string.main_menu_unpin, R.drawable.inbox_swipe_ic_unpin),
}
