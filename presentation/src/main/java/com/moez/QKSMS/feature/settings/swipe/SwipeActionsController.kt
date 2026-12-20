/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.settings.swipe

import android.graphics.Color
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import com.jakewharton.rxbinding2.view.clicks
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import io.reactivex.Observable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.QkDialog
import org.prauga.messages.common.base.QkController
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.extensions.animateLayoutChanges
import org.prauga.messages.common.util.extensions.getColorCompat
import org.prauga.messages.common.util.extensions.setBackgroundTint
import org.prauga.messages.common.util.extensions.setTint
import org.prauga.messages.feature.settings.bindToolbarDivider
import org.prauga.messages.injection.appComponent

class SwipeActionsController :
    QkController<SwipeActionsView, SwipeActionsState, SwipeActionsPresenter>(), SwipeActionsView {

    @Inject override lateinit var presenter: SwipeActionsPresenter
    @Inject lateinit var actionsDialog: QkDialog
    @Inject lateinit var colors: Colors

    private lateinit var right: ConstraintLayout
    private lateinit var rightIcon: ImageView
    private lateinit var rightLabel: TextView
    private lateinit var left: ConstraintLayout
    private lateinit var leftIcon: ImageView
    private lateinit var leftLabel: TextView
    private lateinit var leftAlerts: ImageView

    /** Allows us to subscribe to [actionClicks] more than once */
    private val actionClicks: Subject<SwipeActionsView.Action> = PublishSubject.create()

    init {
        appComponent.inject(this)
        layoutRes = R.layout.shared_settings_swipe_actions

        actionsDialog.adapter.setData(R.array.settings_swipe_actions)
    }

    override fun onViewCreated() {
        super.onViewCreated()

        val view = containerView ?: return

        right = view.findViewById(R.id.right)
        rightIcon = view.findViewById(R.id.rightIcon)
        rightLabel = view.findViewById(R.id.rightLabel)
        left = view.findViewById(R.id.left)
        leftIcon = view.findViewById(R.id.leftIcon)
        leftLabel = view.findViewById(R.id.leftLabel)
        leftAlerts = view.findViewById(R.id.leftAlerts)

        colors.theme().let { theme ->
            leftAlerts.setBackgroundTint(theme.theme)
            leftAlerts.setTint(theme.textPrimary)
        }

        right.postDelayed({ right.animateLayoutChanges = true }, 100)
        left.postDelayed({ left.animateLayoutChanges = true }, 100)

        Observable.merge(
                right
                    .clicks()
                    .doOnNext { actionsDialog.setTitle(R.string.settings_swipe_actions_right) }
                    .map { SwipeActionsView.Action.RIGHT },
                left
                    .clicks()
                    .doOnNext { actionsDialog.setTitle(R.string.settings_swipe_actions_left) }
                    .map { SwipeActionsView.Action.LEFT },
            )
            .autoDispose(scope())
            .subscribe(actionClicks)
    }

    override fun onAttach(view: View) {
        super.onAttach(view)
        presenter.bindIntents(this)
        setTitle(R.string.settings_swipe_actions)
        showBackButton(true)
        bindToolbarDivider(view)
    }

    override fun actionClicks(): Observable<SwipeActionsView.Action> = actionClicks

    override fun actionSelected(): Observable<Int> = actionsDialog.adapter.menuItemClicks

    override fun showSwipeActions(@StringRes title: Int, selected: Int) {
        actionsDialog.setTitle(title)
        actionsDialog.adapter.selectedItem = selected
        activity?.let(actionsDialog::show)
    }

    override fun render(state: SwipeActionsState) {
        rightIcon.showAction(state.rightIcon, state.rightDestructive)
        rightLabel.text = state.rightLabel

        leftIcon.showAction(state.leftIcon, state.leftDestructive)
        leftLabel.text = state.leftLabel
    }

    private fun ImageView.showAction(@DrawableRes icon: Int, destructive: Boolean) {
        isVisible = icon != 0
        setImageResource(icon)
        if (destructive) {
            setBackgroundTint(context.getColorCompat(R.color.inbox_destructive_fill))
            setTint(Color.WHITE)
        } else {
            val theme = colors.theme()
            setBackgroundTint(theme.theme)
            setTint(theme.textPrimary)
        }
    }
}
