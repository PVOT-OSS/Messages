/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.common.base

import android.view.View
import android.view.ViewGroup
import io.reactivex.observers.TestObserver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.messages.model.Message
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QkRealmAdapterSelectionTest {

    /** Items with ids 1..[size], none of them ever read */
    private class Adapter(
        private val size: Int,
        override val selectAllByRange: Boolean,
        private val firstId: Long = 1L,
    ) : QkRealmAdapter<Message, QkViewHolder>() {
        var idsRead = 0

        override fun getItemCount() = size

        override fun getItemId(position: Int): Long {
            idsRead++
            return position + firstId
        }

        override fun newestId() = firstId + size - 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            QkViewHolder(View(parent.context))

        override fun onBindViewHolder(holder: QkViewHolder, position: Int) = Unit

        fun tap(id: Long) = toggleSelection(id)

        fun longPressOff(id: Long) = toggleSelection(id, force = false)

        fun selected(id: Long) = isSelected(id)

        fun setBatch(ids: Collection<Long>) = setSelection(ids)
    }

    private fun Adapter.observe() = TestObserver<Selection>().also { selections.subscribe(it) }

    private val TestObserver<Selection>.last
        get() = values().last()

    @Test
    fun givenABillionMessages_whenSelectingAll_thenNoIdIsListed() {
        val adapter = Adapter(1_000_000_000, selectAllByRange = true)
        val selections = adapter.observe()

        adapter.toggleSelectAll()

        assertEquals(0, adapter.idsRead)
        assertEquals(Selection(upToId = 1_000_000_000, count = 1_000_000_000), selections.last)
        assertTrue(adapter.selected(1) && adapter.selected(1_000_000_000))
        assertFalse(adapter.selected(1_000_000_001))
    }

    @Test
    fun givenEverythingSelected_whenTappingSome_thenOnlyThoseAreRemembered() {
        val adapter = Adapter(1_000_000_000, selectAllByRange = true)
        val selections = adapter.observe()
        adapter.toggleSelectAll()

        adapter.tap(7)
        adapter.tap(9)
        adapter.tap(1_000_000_005)

        assertEquals(
            Selection(1_000_000_000, setOf(7, 9), setOf(1_000_000_005), 999_999_999),
            selections.last,
        )
        assertFalse(adapter.selected(7))
        assertTrue(adapter.selected(8) && adapter.selected(1_000_000_005))

        adapter.toggleSelectAll()
        assertEquals(Selection(upToId = 1_000_000_000, count = 1_000_000_000), selections.last)

        adapter.toggleSelectAll()
        assertEquals(Selection(), selections.last)
    }

    @Test
    fun givenEverythingSelected_whenEachIsTappedOff_thenNothingIsSelected() {
        val adapter = Adapter(3, selectAllByRange = true)
        val selections = adapter.observe()
        adapter.toggleSelectAll()

        listOf(1L, 2L, 3L).forEach(adapter::tap)

        assertEquals(Selection(), selections.last)
        assertFalse(adapter.selected(1))
    }

    @Test
    fun givenAListThatListsIds_whenSelectingAll_thenEveryIdIsListedAsBefore() {
        val adapter = Adapter(5, selectAllByRange = false)
        val ids = TestObserver<List<Long>>().also { adapter.selectionChanges.subscribe(it) }

        adapter.toggleSelectAll()

        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), ids.values().last())
        assertTrue(adapter.selected(3))
        assertEquals(0, adapter.observe().valueCount())
    }

    @Test
    fun givenAnItemWithIdZero_whenSelecting_thenItBehavesLikeAnyOther() {
        listOf(false, true).forEach { range ->
            val adapter = Adapter(3, selectAllByRange = range, firstId = 0L)
            val ids = TestObserver<List<Long>>().also { adapter.selectionChanges.subscribe(it) }

            assertFalse(adapter.selected(0) || adapter.selected(1) || adapter.selected(2))

            adapter.tap(0)
            assertEquals(listOf(0L), ids.values().last())
            assertTrue(adapter.selected(0))
            assertFalse(adapter.selected(1) || adapter.selected(2))

            adapter.tap(0)
            adapter.toggleSelectAll()
            assertTrue(adapter.selected(0) && adapter.selected(1) && adapter.selected(2))

            adapter.tap(0)
            assertFalse(adapter.selected(0))
            assertTrue(adapter.selected(1) && adapter.selected(2))
        }
    }

    @Test
    fun givenOnlyIdZeroPicked_whenReadingTheSelection_thenOnlyZeroIsInIt() {
        val adapter = Adapter(3, selectAllByRange = true, firstId = 0L)
        val selections = adapter.observe()

        adapter.tap(0)

        assertEquals(Selection(picked = setOf(0L), count = 1), selections.last)
        assertTrue(0L in selections.last)
        assertFalse(1L in selections.last)
        assertFalse(0L in Selection())
    }

    @Test
    fun givenNothingSelected_whenTappingOutsideSelectionMode_thenNothingIsSelected() {
        val adapter = Adapter(5, selectAllByRange = true)

        assertFalse(adapter.longPressOff(1))
        assertFalse(adapter.selected(1))
    }

    @Test
    fun givenBatchSelection_whenSetSelection_thenEmitsOnceWithAllIds() {
        val adapter = Adapter(5, selectAllByRange = false)
        val ids = TestObserver<List<Long>>().also { adapter.selectionChanges.subscribe(it) }

        adapter.setBatch(listOf(1L, 3L, 5L, 3L))

        assertEquals(1, ids.valueCount())
        assertEquals(listOf(1L, 3L, 5L), ids.values().single())
        assertTrue(adapter.selected(1L) && adapter.selected(3L) && adapter.selected(5L))
    }
}
