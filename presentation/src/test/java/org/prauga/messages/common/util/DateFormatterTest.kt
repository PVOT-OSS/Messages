/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util

import android.os.SystemClock
import android.text.Spanned
import androidx.test.core.app.ApplicationProvider
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DateFormatterTest {

    private lateinit var locale: Locale
    private lateinit var formatter: DateFormatter

    @Before
    fun setUp() {
        locale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        SystemClock.setCurrentTimeMillis(Calendar.getInstance().timeInMillis)
        formatter = DateFormatter(ApplicationProvider.getApplicationContext())
    }

    @After fun tearDown() = Locale.setDefault(locale)

    private fun noonDaysAgo(days: Int): Long =
        Calendar.getInstance()
            .apply {
                add(Calendar.DAY_OF_YEAR, -days)
                set(Calendar.HOUR_OF_DAY, 12)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            .timeInMillis

    @Test
    fun givenYesterday_whenConversationTimestamp_thenYesterday() {
        assertEquals("Yesterday", formatter.getConversationTimestamp(noonDaysAgo(1)))
    }

    @Test
    fun givenThreeDaysAgo_whenConversationTimestamp_thenFullWeekday() {
        val date = noonDaysAgo(3)

        val expected = SimpleDateFormat("EEEE", Locale.US).format(date)
        assertEquals(expected, formatter.getConversationTimestamp(date))
    }

    @Test
    fun givenToday_whenThreadTimestamp_thenTodayInBoldBeforeTheTime() {
        val date = noonDaysAgo(0)

        val text = formatter.getThreadTimestamp(date)

        assertEquals("Today ${formatter.getTimestamp(date)}", text.toString())
        val spanned = text as Spanned
        val spans = spanned.getSpans(0, text.length, Any::class.java)
        assertEquals(1, spans.size)
        assertEquals(0, spanned.getSpanStart(spans[0]))
        assertEquals("Today".length, spanned.getSpanEnd(spans[0]))
    }

    @Test
    fun givenTomorrow_whenScheduledTimestamp_thenTheDayIsNamed() {
        val text = formatter.getScheduledTimestamp(noonDaysAgo(-1))

        assertTrue(text, text.startsWith("Tomorrow"))
        assertTrue(text, text.contains("12:00"))
    }
}
