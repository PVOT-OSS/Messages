/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import io.realm.Realm
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.messages.testutil.RealmTestHelper
import org.prauga.messages.util.PhoneNumberUtils

@RunWith(AndroidJUnit4::class)
class BlockingRepositoryInstrumentedTest {

    private lateinit var realm: Realm
    private lateinit var repository: BlockingRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        RealmTestHelper.init(context)
        realm = RealmTestHelper.getRealm()
        repository = BlockingRepositoryImpl(PhoneNumberUtils(context))
    }

    @After
    fun tearDown() {
        realm.close()
        RealmTestHelper.tearDown()
    }

    private fun listed(): List<String> {
        var addresses = emptyList<String>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val results = repository.getBlockedNumbers()
            results.load()
            addresses = results.map { number -> number.address }
            results.realm.close()
        }
        return addresses
    }

    @Test
    fun givenABlockedSenderId_whenOtherSendersWrite_thenOnlyThatSenderIsBlocked() {
        repository.blockNumber("VM-PRAUGA")

        assertThat(repository.isBlocked("VM-PRAUGA")).isTrue()
        assertThat(repository.isBlocked("vm-prauga")).isTrue()
        assertThat(repository.isBlocked("AX-HDFCBK")).isFalse()
        assertThat(repository.isBlocked("TX-IRCTC")).isFalse()
        assertThat(repository.isBlocked("57575")).isFalse()
    }

    @Test
    fun givenSenderIdsThatShareOnlyTheLetterN_whenBlockingOne_thenTheOtherStaysAllowed() {
        repository.blockNumber("JD-SBINBK")

        assertThat(repository.isBlocked("JM-INDIGO")).isFalse()
    }

    @Test
    fun givenSeveralBlockedSenderIds_whenUnblockingOne_thenTheOthersStayBlocked() {
        repository.blockNumber("VM-PRAUGA")
        repository.blockNumber("AX-HDFCBK")
        repository.blockNumber("+1 555-010-0001")

        assertThat(listed()).containsExactly("+1 555-010-0001", "AX-HDFCBK", "VM-PRAUGA").inOrder()

        repository.unblockNumbers("VM-PRAUGA")

        assertThat(listed()).containsExactly("+1 555-010-0001", "AX-HDFCBK").inOrder()
        assertThat(repository.isBlocked("+15550100001")).isTrue()
    }

    @Test
    fun givenNumbersBlockedOneByOne_whenListing_thenTheNewestComesFirst() {
        repository.blockNumber("+15550100099")
        repository.blockNumber("+15550100097")
        repository.blockNumber("+15550100098")

        assertThat(listed())
            .containsExactly("+15550100098", "+15550100097", "+15550100099")
            .inOrder()
    }
}
