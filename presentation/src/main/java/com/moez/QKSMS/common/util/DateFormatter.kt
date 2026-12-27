/*
 * SPDX-FileCopyrightText: 2017 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.style.MetricAffectingSpan
import android.text.style.StyleSpan
import androidx.annotation.RequiresApi
import androidx.core.text.buildSpannedString
import androidx.core.text.inSpans
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import org.prauga.messages.common.util.extensions.isSameDay
import org.prauga.messages.common.util.extensions.isSameWeek
import org.prauga.messages.common.util.extensions.isSameYear

@Singleton
class DateFormatter @Inject constructor(val context: Context) {

    private val formatters = ThreadLocal<HashMap<String, SimpleDateFormat>>()

    private fun getFormatter(skeleton12: String, skeleton24: String = skeleton12): SimpleDateFormat {
        val locale = Locale.getDefault()
        val is24Hour = DateFormat.is24HourFormat(context)
        val skeleton = if (is24Hour) skeleton24 else skeleton12
        val key = "${locale.toLanguageTag()}|$is24Hour|$skeleton"
        val cache = formatters.get() ?: HashMap<String, SimpleDateFormat>().also(formatters::set)
        return cache.getOrPut(key) {
            SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
        }
    }

    fun getDetailedTimestamp(date: Long): String {
        return getFormatter("M/d/y, h:mm:ss a", "M/d/y, H:mm:ss").format(date)
    }

    fun getTimestamp(date: Long): String {
        return getFormatter("h:mm a", "H:mm").format(date)
    }

    fun getMessageTimestamp(date: Long): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance()
        then.timeInMillis = date

        return when {
            now.isSameDay(then) -> getFormatter("h:mm a", "H:mm")
            now.isSameWeek(then) -> getFormatter("E h:mm a", "E H:mm")
            now.isSameYear(then) -> getFormatter("MMM d, h:mm a", "MMM d, H:mm")
            else -> getFormatter("MMM d yyyy, h:mm a", "MMM d yyyy, H:mm")
        }.format(date)
    }

    fun getThreadTimestamp(date: Long): CharSequence {
        val days = daysAgo(date)
        val day =
            when {
                days == 0 || days == 1 -> relativeDay(date)
                days in 2..6 -> getFormatter("EEEE").format(date)
                isThisYear(date) -> getFormatter("EEE, d MMM").format(date)
                else -> getFormatter("d MMM yyyy").format(date)
            }

        return buildSpannedString {
            inSpans(dayStyle()) { append(day) }
            append(' ')
            append(getFormatter("h:mm a", "H:mm").format(date))
        }
    }

    fun getConversationTimestamp(date: Long): String {
        val days = daysAgo(date)

        return when {
            days == 0 -> getFormatter("h:mm a", "H:mm").format(date)
            days == 1 -> relativeDay(date)
            days in 2..6 -> getFormatter("EEEE").format(date)
            isThisYear(date) -> getFormatter("MMM d").format(date)
            else -> getFormatter("yMd").format(date)
        }
    }

    fun getScheduledTimestamp(date: Long): String {
        return when (daysAgo(date)) {
            in -1..1 ->
                DateUtils.getRelativeDateTimeString(
                        context,
                        date,
                        DateUtils.DAY_IN_MILLIS,
                        DateUtils.WEEK_IN_MILLIS,
                        DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
                    )
                    .toString()

            else ->
                DateUtils.formatDateTime(
                    context,
                    date,
                    DateUtils.FORMAT_SHOW_WEEKDAY or
                        DateUtils.FORMAT_SHOW_DATE or
                        DateUtils.FORMAT_SHOW_TIME or
                        DateUtils.FORMAT_ABBREV_ALL,
                )
        }
    }

    private fun relativeDay(date: Long): String =
        DateUtils.getRelativeTimeSpanString(
                date,
                System.currentTimeMillis(),
                DateUtils.DAY_IN_MILLIS,
            )
            .toString()

    private fun daysAgo(date: Long): Int {
        val today = startOfDay(System.currentTimeMillis())
        val then = startOfDay(date)
        return ((today - then).toDouble() / DateUtils.DAY_IN_MILLIS).roundToInt()
    }

    private fun startOfDay(date: Long): Long =
        Calendar.getInstance()
            .apply {
                timeInMillis = date
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            .timeInMillis

    private fun isThisYear(date: Long): Boolean =
        Calendar.getInstance().isSameYear(Calendar.getInstance().apply { timeInMillis = date })

    private fun dayStyle(): Any =
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> WeightSpan(SEMIBOLD)
            else -> StyleSpan(Typeface.BOLD)
        }

    @RequiresApi(Build.VERSION_CODES.P)
    private class WeightSpan(private val weight: Int) : MetricAffectingSpan() {

        override fun updateDrawState(paint: TextPaint) = applyWeight(paint)

        override fun updateMeasureState(paint: TextPaint) = applyWeight(paint)

        private fun applyWeight(paint: TextPaint) {
            val italic = paint.typeface?.isItalic == true
            paint.typeface = Typeface.create(paint.typeface, weight, italic)
        }
    }

    private companion object {
        const val SEMIBOLD = 600
    }
}
