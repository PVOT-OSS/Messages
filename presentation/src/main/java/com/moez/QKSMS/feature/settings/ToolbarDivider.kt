/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.settings

import android.view.View
import com.bluelinelabs.conductor.Controller
import org.prauga.messages.R

fun Controller.bindToolbarDivider(scrollView: View) {
    scrollView.setOnScrollChangeListener { view, _, _, _, _ ->
        if (isAttached) syncToolbarDivider(view)
    }
    syncToolbarDivider(scrollView)
}

fun Controller.syncToolbarDivider(scrollView: View) {
    activity?.findViewById<View>(R.id.toolbarDivider)?.alpha =
        if (scrollView.canScrollVertically(-1)) 1f else 0f
}
