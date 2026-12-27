/*
 * SPDX-FileCopyrightText: 2018 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.widget.ImageView
import androidx.core.graphics.PathParser
import org.prauga.messages.R

class BubbleImageView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ImageView(context, attrs) {

    enum class Style(
        val topLeft: Boolean,
        val topRight: Boolean,
        val bottomRight: Boolean,
        val bottomLeft: Boolean,
    ) {

        ONLY(true, true, true, true),
        IN_FIRST(true, true, true, false),
        IN_MIDDLE(false, true, true, false),
        IN_LAST(false, true, true, true),
        OUT_FIRST(true, true, false, true),
        OUT_MIDDLE(true, false, false, true),
        OUT_LAST(true, false, true, true),
    }

    var bubbleStyle = Style.ONLY
        set(value) {
            if (field == value) return
            field = value
            setPath()
            invalidate()
        }

    var tail = false
        set(value) {
            if (field == value) return
            field = value
            setPath()
            invalidate()
        }

    var isMe = false
        set(value) {
            if (field == value) return
            field = value
            setPath()
            invalidate()
        }

    private val path = Path()
    private val radiusSmall =
        context.resources.getDimensionPixelSize(R.dimen.bubble_radius_small).toFloat()
    private val radiusLarge =
        context.resources.getDimensionPixelSize(R.dimen.bubble_radius_large).toFloat()
    private val tailHeight =
        context.resources.getDimensionPixelSize(R.dimen.bubble_tail_height).toFloat()
    private val tailSize =
        context.resources.getDimensionPixelSize(R.dimen.bubble_tail_size).toFloat()
    private val tailShape = PathParser.createPathFromPathData(TAIL_PATH)
    private val tailPath = Path()
    private val tailMatrix = Matrix()

    private val cornerRectSmall = RectF()
    private val cornerRectLarge = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        setPath()
    }

    override fun onRtlPropertiesChanged(layoutDirection: Int) {
        super.onRtlPropertiesChanged(layoutDirection)
        setPath()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (path.isEmpty) {
            super.onDraw(canvas)
            return
        }

        val checkpoint = canvas.save()
        canvas.clipPath(path)
        super.onDraw(canvas)
        canvas.restoreToCount(checkpoint)
    }

    private fun setPath() {
        path.rewind()
        if (width <= 0 || height <= 0) return

        val width = width.toFloat()
        val fullHeight = height.toFloat()
        val height = if (tail) fullHeight - tailHeight else fullHeight

        cornerRectSmall.set(-radiusSmall, -radiusSmall, radiusSmall, radiusSmall)
        cornerRectLarge.set(-radiusLarge, -radiusLarge, radiusLarge, radiusLarge)

        if (bubbleStyle.topLeft) {
            cornerRectLarge.offsetTo(0f, 0f)
            path.arcTo(cornerRectLarge, 180f, 90f)
        } else {
            cornerRectSmall.offsetTo(0f, 0f)
            path.arcTo(cornerRectSmall, 180f, 90f)
        }

        if (bubbleStyle.topRight) {
            cornerRectLarge.offsetTo(width - radiusLarge * 2, 0f)
            path.arcTo(cornerRectLarge, 270f, 90f)
        } else {
            cornerRectSmall.offsetTo(width - radiusSmall * 2, 0f)
            path.arcTo(cornerRectSmall, 270f, 90f)
        }

        if (bubbleStyle.bottomRight) {
            cornerRectLarge.offsetTo(width - radiusLarge * 2, height - radiusLarge * 2)
            path.arcTo(cornerRectLarge, 0f, 90f)
        } else {
            cornerRectSmall.offsetTo(width - radiusSmall * 2, height - radiusSmall * 2)
            path.arcTo(cornerRectSmall, 0f, 90f)
        }

        if (bubbleStyle.bottomLeft) {
            cornerRectLarge.offsetTo(0f, height - radiusLarge * 2)
            path.arcTo(cornerRectLarge, 90f, 90f)
        } else {
            cornerRectSmall.offsetTo(0f, height - radiusSmall * 2)
            path.arcTo(cornerRectSmall, 90f, 90f)
        }

        path.close()

        if (tail && width >= tailSize && fullHeight >= tailSize) {
            val onRight = isMe != (layoutDirection == LAYOUT_DIRECTION_RTL)
            val scale = tailSize / TAIL_VIEWPORT
            tailMatrix.setScale(if (onRight) scale else -scale, scale)
            tailMatrix.postTranslate(
                if (onRight) width - tailSize else tailSize,
                fullHeight - tailSize,
            )
            tailPath.set(tailShape)
            tailPath.transform(tailMatrix)
            path.op(tailPath, Path.Op.UNION)
        }
    }

    private companion object {
        const val TAIL_VIEWPORT = 24f
        const val TAIL_PATH =
            "M4,18C6.5,18 12,22.9 15.7,23.85C16.4,24.05 16.9,23.5 16.5,22.9C15.4,21.3 14.7,19.6 " +
                "14.7,17.6C14.7,16.3 15.7,15.3 17.06,14.2L6,10Z"
    }
}
