/*
 * SPDX-FileCopyrightText: 2025 Vivien F <vivien@netc.fr>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util.extensions

import android.annotation.TargetApi
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.provider.ContactsContract
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View.GONE
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.Person
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import org.prauga.messages.R
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.widget.QkTextView
import org.prauga.messages.common.widget.avatarInitialSize
import org.prauga.messages.common.widget.avatarInitials
import org.prauga.messages.common.widget.isBusinessSender
import org.prauga.messages.model.Recipient
import org.prauga.messages.util.GlideApp
import org.prauga.messages.util.tryOrNull
import timber.log.Timber

fun Recipient.getThemedIcon(
    context: Context,
    theme: Colors.Theme,
    width: Int,
    height: Int,
): IconCompat {
    var icon: IconCompat? = null
    val photoUri = contact?.photoUri
    if (photoUri != null) {
        val req =
            GlideApp.with(context).asBitmap().circleCrop().load(photoUri).submit(width, height)

        val bitmap = tryOrNull { req.get() }
        if (bitmap != null) {
            icon = IconCompat.createWithBitmap(bitmap)
        }
    }
    if (icon == null) {
        // If there is no contact or no photo, create the default icon using the avatar_view layout
        try {
            val themedContext = ContextThemeWrapper(context, R.style.AppTheme)
            val inflater = LayoutInflater.from(themedContext)
            val container = FrameLayout(themedContext)
            container.layoutParams = FrameLayout.LayoutParams(width, height)
            val view = inflater.inflate(R.layout.avatar_view, container)
            val textView = view.findViewById<QkTextView>(R.id.initial)
            val iconView = view.findViewById<ImageView>(R.id.icon)
            val photoView = view.findViewById<ImageView>(R.id.photo)

            photoView.visibility = GONE
            view.setBackgroundResource(R.drawable.avatar_circle)

            val initials = avatarInitials(contact?.name)
            if (initials.isNotEmpty()) {
                textView.text = initials
                textView.setTextSize(
                    TypedValue.COMPLEX_UNIT_PX,
                    avatarInitialSize(minOf(width, height), initials.length),
                )
                iconView.visibility = GONE
            } else {
                textView.visibility = GONE
                if (isBusinessSender(address, contact != null)) {
                    iconView.setImageResource(R.drawable.avatar_business)
                }
            }

            container.apply {
                measure(
                    MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
                )
                layout(0, 0, measuredWidth, measuredHeight)
            }

            val bitmap =
                createBitmap(
                    container.measuredWidth,
                    container.measuredHeight,
                    Bitmap.Config.ARGB_8888,
                )
            val canvas = android.graphics.Canvas(bitmap)
            canvas.clipPath(
                Path().apply {
                    addCircle(
                        (width / 2).toFloat(),
                        (height / 2).toFloat(),
                        (width / 2).toFloat(),
                        Path.Direction.CW,
                    )
                }
            )
            container.draw(canvas)

            icon = IconCompat.createWithBitmap(bitmap)
        } catch (e: Exception) {
            Timber.e(e)
            return IconCompat.createWithResource(context, R.mipmap.ic_shortcut_person)
        }
    }
    return icon ?: IconCompat.createWithResource(context, R.mipmap.ic_shortcut_person)
}

@TargetApi(29)
fun Person.Builder.fromRecipient(
    recipient: Recipient,
    context: Context,
    colors: Colors,
): Person.Builder {
    setName(recipient.getDisplayName())
    setIcon(recipient.getThemedIcon(context, colors.theme(recipient), 512, 512))

    recipient.contact
        ?.let { contact -> "${ContactsContract.Contacts.CONTENT_LOOKUP_URI}/${contact.lookupKey}" }
        ?.let(this::setUri)

    setKey(recipient.address)

    return this
}

/** Return a Person object corresponding to this recipient */
@TargetApi(29)
fun Recipient.toPerson(context: Context, colors: Colors): Person {
    val person = Person.Builder().fromRecipient(this, context, colors)
    return person.build()
}
