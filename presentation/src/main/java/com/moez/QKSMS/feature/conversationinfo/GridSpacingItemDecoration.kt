/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.conversationinfo

import android.content.Context
import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import org.prauga.messages.common.util.extensions.dpToPx
import org.prauga.messages.feature.conversationinfo.ConversationInfoItem.ConversationInfoMedia

class GridSpacingItemDecoration(
    private val adapter: ConversationInfoAdapter,
    private val context: Context,
    private val spanCount: Int,
) : RecyclerView.ItemDecoration() {

    private val spacing = 2.dpToPx(context)

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State,
    ) {
        super.getItemOffsets(outRect, view, parent, state)

        val position = parent.getChildAdapterPosition(view)
        val item = adapter.getItemOrNull(position)

        if (item is ConversationInfoMedia) {
            val firstPartIndex = adapter.data.indexOfFirst { it is ConversationInfoMedia }
            val localPartIndex = position - firstPartIndex

            val column = localPartIndex % spanCount
            val start = column * spacing / spanCount
            val end = spacing - (column + 1) * spacing / spanCount
            val rtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL

            outRect.top = spacing
            outRect.left = if (rtl) end else start
            outRect.right = if (rtl) start else end
        }
    }
}
