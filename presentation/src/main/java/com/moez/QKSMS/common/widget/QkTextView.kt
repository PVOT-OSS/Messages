/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.content.Context
import android.text.Layout
import android.text.StaticLayout
import android.text.TextUtils
import android.util.AttributeSet
import android.widget.TextView.BufferType
import androidx.appcompat.widget.AppCompatTextView
import javax.inject.Inject
import org.prauga.messages.common.util.TextViewStyler
import org.prauga.messages.injection.appComponent

open class QkTextView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    AppCompatTextView(context, attrs) {

    @Inject lateinit var textViewStyler: TextViewStyler

    /**
     * Collapse a multiline list of strings into a single line
     *
     * Ex.
     *
     * Toronto, New York, Los Angeles, Seattle, Portland
     *
     * Will be converted to
     *
     * Toronto, New York, Los Angeles, +2
     */
    var collapseEnabled: Boolean = false

    private var collapseSource: CharSequence? = null
    private var collapsing = false
    private var lastCollapseSource: CharSequence? = null
    private var lastCollapseWidth: Int = -1

    init {
        if (!isInEditMode) {
            appComponent.inject(this)
            textViewStyler.applyAttributes(this, attrs)
        } else {
            TextViewStyler.applyEditModeAttributes(this, attrs)
        }
    }

    override fun onTextContextMenuItem(id: Int): Boolean = ignoringMissingActivity {
        super.onTextContextMenuItem(id)
    }

    override fun setText(text: CharSequence?, type: BufferType?) {
        if (!collapsing) collapseSource = text.takeIf { collapseEnabled }
        super.setText(text, type)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)

        if (collapseEnabled) collapse()
    }

    private fun collapse() {
        val source = collapseSource ?: text ?: return
        collapseSource = source

        val available = width - compoundPaddingLeft - compoundPaddingRight
        if (source == lastCollapseSource && available == lastCollapseWidth) return
        lastCollapseSource = source
        lastCollapseWidth = available

        val names = source.split(", ")
        if (names.size < 2 || available <= 0) return

        val target =
            source.takeIf { fits(source, available) }
                ?: (names.size - 1 downTo 1)
                    .asSequence()
                    .map { kept -> names.take(kept).joinToString(", ") + countSuffix(names, kept) }
                    .firstOrNull { candidate -> fits(candidate, available) }
                ?: text.takeIf { current ->
                    current.toString() != source.toString() &&
                        current.endsWith(countSuffix(names, 1)) &&
                        fits(current, available)
                }
                ?: shortenedFirstName(names, available)
                ?: source

        if (target.toString() != text.toString()) {
            collapsing = true
            text = target
            collapsing = false
        }
    }

    private fun countSuffix(names: List<String>, kept: Int) = ", +${names.size - kept}"

    private fun shortenedFirstName(names: List<String>, available: Int): String? {
        if (maxLines != 1) return null

        val suffix = countSuffix(names, 1)
        val room = available - Layout.getDesiredWidth(suffix, paint)
        if (room <= 0) return null

        val first = TextUtils.ellipsize(names.first(), paint, room, TextUtils.TruncateAt.END)
        return "$first$suffix".takeIf { first.any(Char::isLetterOrDigit) }
    }

    private fun fits(candidate: CharSequence, available: Int): Boolean {
        val lines = maxLines
        return when {
            lines < 1 || lines == Int.MAX_VALUE -> true
            lines == 1 -> Layout.getDesiredWidth(candidate, paint) <= available
            else ->
                StaticLayout.Builder.obtain(candidate, 0, candidate.length, paint, available)
                    .setIncludePad(includeFontPadding)
                    .setLineSpacing(lineSpacingExtra, lineSpacingMultiplier)
                    .setBreakStrategy(breakStrategy)
                    .setHyphenationFrequency(hyphenationFrequency)
                    .build()
                    .lineCount <= lines
        }
    }

    override fun setTextColor(color: Int) {
        super.setTextColor(color)
        setLinkTextColor(color)
    }
}
