/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversationinfo

import android.os.Bundle
import android.view.View
import com.bluelinelabs.conductor.Conductor
import com.bluelinelabs.conductor.Router
import com.bluelinelabs.conductor.RouterTransaction
import dagger.android.AndroidInjection
import org.prauga.messages.R
import org.prauga.messages.common.base.QkThemedActivity
import org.prauga.messages.databinding.InfoActivityBinding

class ConversationInfoActivity :
    QkThemedActivity<InfoActivityBinding>(InfoActivityBinding::inflate) {

    private lateinit var router: Router

    private var topBarCollapsed: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidInjection.inject(this)
        super.onCreate(savedInstanceState)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        supportActionBar?.setHomeAsUpIndicator(R.drawable.thread_back_circle)

        router = Conductor.attachRouter(this, binding.container, savedInstanceState)
        if (!router.hasRootController()) {
            val threadId = intent.extras?.getLong("threadId") ?: 0L
            router.setRoot(RouterTransaction.with(ConversationInfoController(threadId)))
        }
    }

    fun setTopBarTitle(title: CharSequence?) {
        binding.toolbarTitle.text = title
    }

    fun setTopBarCollapsed(collapsed: Boolean) {
        if (collapsed == topBarCollapsed) return

        val animate = topBarCollapsed != null
        topBarCollapsed = collapsed

        val bar = binding.infoTopBar
        val alpha = if (collapsed) 1f else 0f
        bar.animate().cancel()
        if (animate) bar.animate().alpha(alpha).setDuration(150L).start() else bar.alpha = alpha
        bar.isClickable = collapsed
        bar.importantForAccessibility =
            if (collapsed) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onBackPressed() {
        if (!router.handleBack()) {
            super.onBackPressed()
        }
    }
}
