/*
 * SPDX-FileCopyrightText: 2019 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.repository

import io.realm.Realm
import io.realm.RealmResults
import io.realm.Sort
import javax.inject.Inject
import org.prauga.messages.extensions.anyOf
import org.prauga.messages.model.BlockedNumber
import org.prauga.messages.util.PhoneNumberUtils

class BlockingRepositoryImpl @Inject constructor(private val phoneNumberUtils: PhoneNumberUtils) :
    BlockingRepository {

    override fun blockNumber(vararg addresses: String) {
        Realm.getDefaultInstance().use { realm ->
            realm.refresh()

            val blockedNumbers = realm.where(BlockedNumber::class.java).findAll()
            val newAddresses = mutableListOf<String>()
            addresses
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { address ->
                    val alreadyBlocked =
                        blockedNumbers.any { number ->
                            phoneNumberUtils.compare(number.address, address)
                        } || newAddresses.any { existing -> phoneNumberUtils.compare(existing, address) }
                    if (!alreadyBlocked) newAddresses += address
                }

            val maxId = realm.where(BlockedNumber::class.java).max("id")?.toLong() ?: -1

            realm.executeTransaction {
                realm.insert(
                    newAddresses.mapIndexed { index, address ->
                        BlockedNumber(maxId + 1 + index, address)
                    }
                )
            }
        }
    }

    override fun getBlockedNumbers(): RealmResults<BlockedNumber> {
        return Realm.getDefaultInstance()
            .where(BlockedNumber::class.java)
            .sort("id", Sort.DESCENDING)
            .findAllAsync()
    }

    override fun getBlockedNumber(id: Long): BlockedNumber? {
        return Realm.getDefaultInstance().use { realm ->
            realm
                .where(BlockedNumber::class.java)
                .equalTo("id", id)
                .findFirst()
                ?.let(realm::copyFromRealm)
        }
    }

    override fun isBlocked(address: String): Boolean {
        return Realm.getDefaultInstance().use { realm ->
            realm.refresh()
            realm.where(BlockedNumber::class.java).findAll().any { number ->
                phoneNumberUtils.compare(number.address, address)
            }
        }
    }

    override fun unblockNumber(id: Long) {
        Realm.getDefaultInstance().use { realm ->
            realm.executeTransaction {
                realm
                    .where(BlockedNumber::class.java)
                    .equalTo("id", id)
                    .findAll()
                    .deleteAllFromRealm()
            }
        }
    }

    override fun unblockNumbers(vararg addresses: String) {
        Realm.getDefaultInstance().use { realm ->
            realm.refresh()
            val ids =
                realm
                    .where(BlockedNumber::class.java)
                    .findAll()
                    .filter { number ->
                        addresses.any { address ->
                            phoneNumberUtils.compare(number.address, address)
                        }
                    }
                    .map { number -> number.id }
                    .toLongArray()

            realm.executeTransaction {
                realm
                    .where(BlockedNumber::class.java)
                    .anyOf("id", ids)
                    .findAll()
                    .deleteAllFromRealm()
            }
        }
    }
}
