/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.compose.part

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import javax.inject.Inject
import org.prauga.messages.R
import org.prauga.messages.common.base.QkViewHolder
import org.prauga.messages.common.util.Colors
import org.prauga.messages.common.util.extensions.setVisible
import org.prauga.messages.common.widget.BubbleImageView
import org.prauga.messages.databinding.MmsImagePreviewListItemBinding
import org.prauga.messages.extensions.isImage
import org.prauga.messages.extensions.isVideo
import org.prauga.messages.feature.compose.BubbleUtils
import org.prauga.messages.model.Message
import org.prauga.messages.model.MmsPart
import org.prauga.messages.util.GlideApp

class ImageBinder @Inject constructor(colors: Colors, private val context: Context) : PartBinder() {

    companion object {
        private const val DECODE_HEIGHT_FACTOR = 4
    }

    override val partLayout = R.layout.mms_image_preview_list_item
    override var theme = colors.theme()

    override fun canBindPart(part: MmsPart) = part.isImage() || part.isVideo()

    override fun bindPart(
        holder: QkViewHolder,
        part: MmsPart,
        message: Message,
        canGroupWithPrevious: Boolean,
        canGroupWithNext: Boolean,
    ) {
        val binding = MmsImagePreviewListItemBinding.bind(holder.containerView)
        val resources = holder.containerView.resources
        val width = resources.getDimensionPixelSize(R.dimen.bubble_media_width)
        val minHeight = resources.getDimensionPixelSize(R.dimen.bubble_media_min_height)
        val maxHeight = resources.getDimensionPixelSize(R.dimen.bubble_media_max_height)
        val tailHeight =
            if (canGroupWithNext) 0 else resources.getDimensionPixelSize(R.dimen.bubble_tail_height)
        val placeholder =
            ColorDrawable(BubbleUtils.bubbleColor(holder.containerView.context, false))

        binding.video.setVisible(part.isVideo())
        holder.containerView.setOnClickListener { clicks.onNext(part.id) }

        binding.thumbnail.bubbleStyle = BubbleImageView.Style.ONLY
        binding.thumbnail.isMe = message.isMe()
        binding.thumbnail.tail = !canGroupWithNext
        binding.thumbnail.layoutParams.height = width + tailHeight
        binding.thumbnail.requestLayout()

        val requests =
            try {
                GlideApp.with(binding.thumbnail)
            } catch (_: IllegalArgumentException) {
                return
            }
        requests
            .load(part.getUri())
            .override(width, maxHeight * DECODE_HEIGHT_FACTOR)
            .downsample(DownsampleStrategy.CENTER_INSIDE)
            .dontTransform()
            .placeholder(placeholder)
            .error(placeholder)
            .listener(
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
                        val sourceWidth = resource.intrinsicWidth
                        val sourceHeight = resource.intrinsicHeight
                        if (sourceWidth > 0 && sourceHeight > 0) {
                            binding.thumbnail.layoutParams.height =
                                (width.toLong() * sourceHeight / sourceWidth)
                                    .toInt()
                                    .coerceIn(minHeight, maxHeight) + tailHeight
                            binding.thumbnail.requestLayout()
                        }
                        return false
                    }
                }
            )
            .into(binding.thumbnail)
    }
}
