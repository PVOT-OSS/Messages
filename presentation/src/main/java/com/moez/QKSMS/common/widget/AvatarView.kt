/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.widget.FrameLayout
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.signature.ObjectKey
import javax.inject.Inject
import kotlin.math.min
import org.prauga.messages.R
import org.prauga.messages.common.Navigator
import org.prauga.messages.common.util.Colors
import org.prauga.messages.databinding.AvatarViewBinding
import org.prauga.messages.injection.appComponent
import org.prauga.messages.model.Recipient
import org.prauga.messages.util.GlideApp

private const val SHORT_CODE_MAX_DIGITS = 6
private const val SINGLE_INITIAL_SIZE = 0.54f
private const val PAIRED_INITIALS_SIZE = 0.4f
private const val BUSINESS_CORNER = 0.24f
private val HONORIFIC = Regex("^\\p{L}{2,}\\.$")

fun isBusinessSender(address: String, saved: Boolean): Boolean {
    if (saved || '@' in address) return false

    val sender = address.trim()
    return sender.any { char -> char.isLetter() } ||
        (sender.length in 1..SHORT_CODE_MAX_DIGITS && sender.all { char -> char.isDigit() })
}

fun avatarInitials(name: String?): String {
    val words =
        name?.substringBefore(',')?.split(" ").orEmpty().filter { part -> part.isNotEmpty() }
    val initials =
        words
            .drop(if (words.size >= 2 && HONORIFIC.matches(words.first())) 1 else 0)
            .map { part -> part[0] }
            .filter { initial -> initial.isLetterOrDigit() }

    return when (initials.size) {
        0 -> ""
        1 -> initials.first().toString()
        else -> "${initials.first()}${initials.last()}"
    }
}

fun avatarInitialSize(avatarSize: Int, count: Int): Float {
    val scale = if (count > 1) PAIRED_INITIALS_SIZE else SINGLE_INITIAL_SIZE
    return avatarSize * scale
}

fun avatarCornerRadius(size: Int, business: Boolean): Float =
    if (business) size * BUSINESS_CORNER else size / 2f

class AvatarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {

    @Inject lateinit var colors: Colors
    @Inject lateinit var navigator: Navigator

    private var lookupKey: String? = null
    private var fullName: String? = null
    private var photoUri: String? = null
    private var lastUpdated: Long? = null
    private var business = false
    private var initials = ""
    private var glyph = R.drawable.avatar_base_profile
    private var photoRequests: RequestManager? = null
    private var layout: AvatarViewBinding
    private val tile: GradientDrawable?
    private val softwareClip by lazy(LazyThreadSafetyMode.NONE) { Path() }

    init {
        if (!isInEditMode) {
            appComponent.inject(this)
        }

        layout = AvatarViewBinding.inflate(LayoutInflater.from(context), this)
        setBackgroundResource(R.drawable.avatar_circle)
        tile = background?.mutate() as? GradientDrawable
        clipToOutline = true
    }

    /** Use the [contact] information to display the avatar. */
    fun setRecipient(recipient: Recipient?) {
        lookupKey = recipient?.contact?.lookupKey
        fullName = recipient?.contact?.name
        photoUri = recipient?.contact?.photoUri
        lastUpdated = recipient?.contact?.lastUpdate
        business =
            recipient != null && isBusinessSender(recipient.address, recipient.contact != null)
        updateView()
    }

    override fun onFinishInflate() {
        super.onFinishInflate()

        if (!isInEditMode) {
            updateView()
        }
    }

    private var loadedPhoto: Pair<String?, Long?>? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scaleInitials(min(w, h))
        updateShape()
    }

    override fun draw(canvas: Canvas) {
        if (canvas.isHardwareAccelerated) {
            super.draw(canvas)
            return
        }

        val radius = cornerRadius()
        softwareClip.rewind()
        softwareClip.addRoundRect(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            radius,
            radius,
            Path.Direction.CW,
        )

        val checkpoint = canvas.save()
        canvas.clipPath(softwareClip)
        super.draw(canvas)
        canvas.restoreToCount(checkpoint)
    }

    private fun updateView() {
        initials = avatarInitials(fullName)

        if (initials.isNotEmpty()) {
            layout.initial.text = initials
            layout.icon.visibility = GONE
        } else {
            layout.initial.text = null
            layout.icon.visibility = VISIBLE
        }
        layout.initial.visibility = VISIBLE

        val wanted = if (business) R.drawable.avatar_business else R.drawable.avatar_base_profile
        if (wanted != glyph) {
            glyph = wanted
            layout.icon.setImageResource(wanted)
        }

        scaleInitials(min(width, height))
        updateShape()

        val photoKey = photoUri to lastUpdated
        if (photoKey == loadedPhoto) return
        loadedPhoto = photoKey

        layout.photo.setImageDrawable(null)
        val uri = photoUri
        if (uri != null) {
            try {
                val requests = GlideApp.with(layout.photo)
                requests
                    .load(uri)
                    .signature(ObjectKey(lastUpdated ?: 0L))
                    .listener(photoShown)
                    .into(layout.photo)
                photoRequests = requests
            } catch (_: IllegalArgumentException) {
                loadedPhoto = null
            }
        } else {
            photoRequests?.clear(layout.photo)
            photoRequests = null
        }
    }

    private fun scaleInitials(size: Int) {
        if (size > 0 && initials.isNotEmpty()) {
            layout.initial.setTextSize(
                TypedValue.COMPLEX_UNIT_PX,
                avatarInitialSize(size, initials.length),
            )
        }
    }

    private fun updateShape() {
        val radius = cornerRadius()
        if (tile != null && tile.cornerRadius != radius) {
            tile.cornerRadius = radius
            invalidateOutline()
        }
    }

    fun cornerRadius(): Float = avatarCornerRadius(min(width, height), business)

    private val photoShown =
        object : RequestListener<Drawable> {
            override fun onLoadFailed(
                e: GlideException?,
                model: Any?,
                target: Target<Drawable>,
                isFirstResource: Boolean,
            ): Boolean = false

            override fun onResourceReady(
                resource: Drawable,
                model: Any,
                target: Target<Drawable>?,
                dataSource: DataSource,
                isFirstResource: Boolean,
            ): Boolean {
                layout.initial.visibility = GONE
                layout.icon.visibility = GONE
                return false
            }
        }
}
