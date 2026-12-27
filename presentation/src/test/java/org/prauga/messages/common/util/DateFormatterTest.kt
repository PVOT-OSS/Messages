/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.util

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.text.Spanned
import androidx.test.core.app.ApplicationProvider
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun given24HourClock_whenFormattingAfternoon_thenNoZeroPrefixOrAmPm() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
        val afternoon =
            Calendar.getInstance()
                .apply {
                    set(Calendar.HOUR_OF_DAY, 14)
                    set(Calendar.MINUTE, 30)
                    set(Calendar.SECOND, 0)
                }
                .timeInMillis

        listOf(Locale.forLanguageTag("en-IN"), Locale.KOREA, Locale.SIMPLIFIED_CHINESE).forEach { loc ->
            Locale.setDefault(loc)
            val formatted = formatter.getTimestamp(afternoon)
            assertFalse("Unexpected 4-digit hour in $loc: $formatted", formatted.contains("0014"))
            assertTrue("Expected 14:30 in $loc: $formatted", formatted.contains("14:30"))
            assertFalse("Unexpected AM/PM marker in $loc: $formatted", formatted.contains("오후") || formatted.contains("下午") || formatted.contains("PM"))
        }
    }
}
