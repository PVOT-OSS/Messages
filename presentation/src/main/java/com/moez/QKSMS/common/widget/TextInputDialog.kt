/*
 * SPDX-FileCopyrightText: 2019 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.app.Activity
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AlertDialog
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import org.prauga.messages.R
import org.prauga.messages.databinding.TextInputDialogBinding

class TextInputDialog(context: Activity, title: String, hint: String, listener: (String) -> Unit) :
    AlertDialog(context, R.style.AppThemeDialog) {

    private val layout = TextInputDialogBinding.inflate(LayoutInflater.from(context))

    private var placeholder: CharSequence? = null

    val text: String
        get() = layout.field.text?.toString().orEmpty()

    init {
        setTitle(title)
        placeholder = hint.takeIf { it.isNotBlank() }

        setView(layout.root)
        setButton(BUTTON_NEGATIVE, context.getString(R.string.button_cancel)) { _, _ -> }
        setButton(BUTTON_POSITIVE, context.getString(R.string.button_save)) { _, _ ->
            listener(layout.field.text?.toString().orEmpty().trim())
        }

        ViewCompat.setAccessibilityDelegate(
            layout.field,
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.hintText = listOfNotNull(title, placeholder).joinToString(", ")
                }
            },
        )
        layout.field.doAfterTextChanged { text -> layout.clear.isVisible = !text.isNullOrEmpty() }
        layout.field.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                getButton(BUTTON_POSITIVE)?.performClick()
                true
            } else {
                false
            }
        }
        layout.clear.setOnClickListener { layout.field.text?.clear() }

        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        setOnShowListener {
            layout.field.requestFocus()
            layout.field.setSelection(layout.field.length())
            window?.let {
                WindowCompat.getInsetsController(it, layout.field)
                    .show(WindowInsetsCompat.Type.ime())
            }
            val currentHint = placeholder
            if (currentHint != null) {
                layout.field.post { showPlaceholder(currentHint) }
            } else {
                layout.field.hint = null
            }
        }
    }

    fun setText(text: String): TextInputDialog {
        layout.field.setText(text)
        return this
    }

    fun setHint(hint: CharSequence): TextInputDialog {
        placeholder = hint.takeIf { it.isNotBlank() }
        return this
    }

    private fun showPlaceholder(hint: CharSequence) {
        val input = layout.field
        val available = input.width - input.totalPaddingStart - input.totalPaddingEnd
        input.hint =
            when {
                available > 0 ->
                    TextUtils.ellipsize(
                        hint,
                        input.paint,
                        available.toFloat(),
                        TextUtils.TruncateAt.END,
                    )
                else -> hint
            }
    }
}
