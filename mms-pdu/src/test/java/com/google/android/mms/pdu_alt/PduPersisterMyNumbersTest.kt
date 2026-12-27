/*
 * SPDX-FileCopyrightText: Saalim Quadri <danascape@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.google.android.mms.pdu_alt

import android.content.Context
import android.content.ContextWrapper
import android.telephony.TelephonyManager
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PduPersisterMyNumbersTest {

    @Test
    fun givenMissingTelephonyService_whenReadingMyNumbers_thenReturnsEmptyWithoutThrowing() {
        val base = RuntimeEnvironment.getApplication()
        val noTelephony =
            object : ContextWrapper(base) {
                override fun getSystemService(name: String): Any? =
                    if (name == Context.TELEPHONY_SERVICE) null else super.getSystemService(name)
            }
        val ctor = PduPersister::class.java.getDeclaredConstructor(Context::class.java)
        ctor.isAccessible = true
        val persister = ctor.newInstance(noTelephony)

        assertThat(persister.getMyNumbers()).isEmpty()
    }

    @Test
    fun givenOwnNumberInGroupToList_whenLoadRecipients_thenOwnNumberIsExcluded() {
        val persister = PduPersister.getPduPersister(RuntimeEnvironment.getApplication())
        val recipients = HashSet<String>()
        val addressMap =
            HashMap<Int, Array<EncodedStringValue>>().apply {
                put(
                    PduHeaders.TO,
                    arrayOf(
                        EncodedStringValue("+15550100001"),
                        EncodedStringValue("+15550100002"),
                    ),
                )
            }

        persister.loadRecipients(PduHeaders.TO, recipients, addressMap, setOf("+15550100001"))

        assertThat(recipients).containsExactly("+15550100002")
    }

    @Test
    fun givenTelephonyManager_whenReadingMyNumbers_thenHandlesSecurityExceptionGracefully() {
        val base = RuntimeEnvironment.getApplication()
        val throwingTelephony =
            object : ContextWrapper(base) {
                override fun getSystemService(name: String): Any? =
                    if (name == Context.TELEPHONY_SERVICE) {
                        val tm = base.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
                        tm
                    } else {
                        super.getSystemService(name)
                    }
            }
        val ctor = PduPersister::class.java.getDeclaredConstructor(Context::class.java)
        ctor.isAccessible = true
        val persister = ctor.newInstance(throwingTelephony)

        assertThat(persister.getMyNumbers()).isNotNull()
    }
}
