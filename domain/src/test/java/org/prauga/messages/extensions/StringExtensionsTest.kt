/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.extensions

import org.junit.Assert.assertEquals
import org.junit.Test

class StringExtensionsTest {

    @Test
    fun givenLatinAccents_whenFolded_thenOnlyTheMarksAreRemoved() {
        assertEquals("Elodie", "Élodie".foldLatinAccents())
        assertEquals("fur", "für".foldLatinAccents())
        assertEquals("cafe", "café".foldLatinAccents())
        assertEquals("cafe", "café".foldLatinAccents())
        assertEquals("Ozgur Asa", "Özgür Åsa".foldLatinAccents())
    }

    @Test
    fun givenPrecomposedLatinText_whenFolded_thenTheLengthIsKept() {
        val text = "Bonjour Élodie, à demain"

        assertEquals(text.length, text.foldLatinAccents().length)
    }

    @Test
    fun givenIndicThaiArabicAndKoreanText_whenFolded_thenItIsUnchanged() {
        listOf("नमस्ते दोस्त", "สวัสดี", "مَرْحَبًا", "안녕하세요 친구", "こんにちは ガギ").forEach { text ->
            assertEquals(text, text.foldLatinAccents())
        }
    }

    @Test
    fun givenCyrillicText_whenFolded_thenLettersArePreserved() {
        listOf("мой", "май", "ёжик", "їжак").forEach { text ->
            assertEquals(text, text.foldLatinAccents())
        }
    }
}
