/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PhoneNumberUtilsPunctuationTest {

    private lateinit var phoneNumberUtils: PhoneNumberUtils

    @Before
    fun setUp() {
        phoneNumberUtils = PhoneNumberUtils(RuntimeEnvironment.getApplication())
    }

    @Test
    fun givenPunctuationOnlyStrings_whenComparing_thenNeverMatchesBlankOrOtherPunctuation() {
        assertFalse(phoneNumberUtils.compare("-", ""))
        assertFalse(phoneNumberUtils.compare("-", "()"))
        assertFalse(phoneNumberUtils.compare("   ", ""))
        assertFalse(phoneNumberUtils.compare("", ""))
    }

    @Test
    fun givenAlphanumericSenderIds_whenComparing_thenMatchesCaseInsensitively() {
        assertTrue(phoneNumberUtils.compare("VM-PRAUGA", "vm-prauga"))
        assertFalse(phoneNumberUtils.compare("JD-SBINBK", "JM-INDIGO"))
    }
}
