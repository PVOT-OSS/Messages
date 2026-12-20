/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.settings.swipe

import android.content.Context
import androidx.annotation.DrawableRes
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import io.reactivex.rxkotlin.plusAssign
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkPresenter
import org.prauga.messages.util.Preferences

class SwipeActionsPresenter @Inject constructor(context: Context, private val prefs: Preferences) :
    QkPresenter<SwipeActionsView, SwipeActionsState>(SwipeActionsState()) {

    init {
        val actionLabels = context.resources.getStringArray(R.array.settings_swipe_actions)

        disposables +=
            prefs.swipeRight.asObservable().subscribe { action ->
                newState {
                    copy(
                        rightLabel = actionLabels[action],
                        rightIcon = iconForAction(action),
                        rightDestructive = isDestructive(action),
                    )
                }
            }

        disposables +=
            prefs.swipeLeft.asObservable().subscribe { action ->
                newState {
                    copy(
                        leftLabel = actionLabels[action],
                        leftIcon = iconForAction(action),
                        leftDestructive = isDestructive(action),
                    )
                }
            }
    }

    override fun bindIntents(view: SwipeActionsView) {
        super.bindIntents(view)

        view
            .actionClicks()
            .map { action ->
                when (action) {
                    SwipeActionsView.Action.RIGHT ->
                        R.string.settings_swipe_actions_right to prefs.swipeRight.get()
                    SwipeActionsView.Action.LEFT ->
                        R.string.settings_swipe_actions_left to prefs.swipeLeft.get()
                }
            }
            .autoDispose(view.scope())
            .subscribe { (title, selected) -> view.showSwipeActions(title, selected) }

        view
            .actionSelected()
            .withLatestFrom(view.actionClicks()) { actionId, action ->
                when (action) {
                    SwipeActionsView.Action.RIGHT -> prefs.swipeRight.set(actionId)
                    SwipeActionsView.Action.LEFT -> prefs.swipeLeft.set(actionId)
                }
            }
            .autoDispose(view.scope())
            .subscribe()
    }

    @DrawableRes
    private fun iconForAction(action: Int) =
        when (action) {
            Preferences.SWIPE_ACTION_ARCHIVE -> R.drawable.inbox_swipe_ic_archive
            Preferences.SWIPE_ACTION_DELETE -> R.drawable.inbox_swipe_ic_delete
            Preferences.SWIPE_ACTION_BLOCK -> R.drawable.inbox_swipe_ic_block
            Preferences.SWIPE_ACTION_CALL -> R.drawable.inbox_swipe_ic_call
            Preferences.SWIPE_ACTION_READ -> R.drawable.inbox_swipe_ic_read
            Preferences.SWIPE_ACTION_UNREAD -> R.drawable.inbox_swipe_ic_unread
            Preferences.SWIPE_ACTION_SPEAK -> R.drawable.inbox_swipe_ic_speak
            else -> 0
        }

    private fun isDestructive(action: Int) =
        action == Preferences.SWIPE_ACTION_DELETE || action == Preferences.SWIPE_ACTION_BLOCK
}
