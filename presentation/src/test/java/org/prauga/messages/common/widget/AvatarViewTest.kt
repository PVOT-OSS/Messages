/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarViewTest {

    @Test
    fun givenAnAlphanumericSenderId_whenNotSaved_thenBusiness() {
        assertTrue(isBusinessSender("MYBANK", saved = false))
        assertTrue(isBusinessSender("AX-SHOPCO", saved = false))
        assertTrue(isBusinessSender("VM-560012-S", saved = false))
    }

    @Test
    fun givenAShortCode_whenNotSaved_thenBusiness() {
        assertTrue(isBusinessSender("121", saved = false))
        assertTrue(isBusinessSender("56789", saved = false))
        assertTrue(isBusinessSender(" 123456 ", saved = false))
    }

    @Test
    fun givenAPhoneNumber_whenNotSaved_thenPerson() {
        assertFalse(isBusinessSender("1234567", saved = false))
        assertFalse(isBusinessSender("5550100123", saved = false))
        assertFalse(isBusinessSender("+15550100123", saved = false))
        assertFalse(isBusinessSender("(555) 010-0123", saved = false))
        assertFalse(isBusinessSender("+1 23", saved = false))
    }

    @Test
    fun givenAnEmailAddress_whenNotSaved_thenPerson() {
        assertFalse(isBusinessSender("someone@example.com", saved = false))
        assertFalse(isBusinessSender("12345@example.com", saved = false))
    }

    @Test
    fun givenNoAddress_whenNotSaved_thenPerson() {
        assertFalse(isBusinessSender("", saved = false))
        assertFalse(isBusinessSender("   ", saved = false))
    }

    @Test
    fun givenASavedContact_whenAddressLooksLikeABusiness_thenPerson() {
        assertFalse(isBusinessSender("MYBANK", saved = true))
        assertFalse(isBusinessSender("56789", saved = true))
    }

    @Test
    fun givenAName_whenTakingInitials_thenFirstAndLastWordCount() {
        assertEquals("J", avatarInitials("Jane"))
        assertEquals("JD", avatarInitials("Jane Doe"))
        assertEquals("JD", avatarInitials("Jane  Mary   Doe"))
        assertEquals("D", avatarInitials("Doe, Jane"))
        assertEquals("J4", avatarInitials("Jane (work) 4"))
    }

    @Test
    fun givenALeadingHonorific_whenTakingInitials_thenItIsSkipped() {
        assertEquals("\u00c9O", avatarInitials("Dr. \u00c9lodie O'Connor"))
        assertEquals("S", avatarInitials("Dr. Smith"))
        assertEquals("JS", avatarInitials("J. R. Smith"))
        assertEquals("D", avatarInitials("Dr."))
    }

    @Test
    fun givenNoUsableName_whenTakingInitials_thenEmpty() {
        assertEquals("", avatarInitials(null))
        assertEquals("", avatarInitials(""))
        assertEquals("", avatarInitials("  "))
        assertEquals("", avatarInitials("+ -"))
    }

    @Test
    fun givenTwoInitials_whenSizing_thenSmallerThanOne() {
        assertEquals(54f, avatarInitialSize(100, 1), 0.01f)
        assertEquals(40f, avatarInitialSize(100, 2), 0.01f)
    }

    @Test
    fun givenABusinessSender_whenShaping_thenRoundedSquare() {
        assertEquals(24f, avatarCornerRadius(100, business = true), 0.01f)
        assertEquals(21.12f, avatarCornerRadius(88, business = true), 0.01f)
    }

    @Test
    fun givenAPerson_whenShaping_thenCircle() {
        assertEquals(50f, avatarCornerRadius(100, business = false), 0.01f)
        assertEquals(14f, avatarCornerRadius(28, business = false), 0.01f)
    }
}
