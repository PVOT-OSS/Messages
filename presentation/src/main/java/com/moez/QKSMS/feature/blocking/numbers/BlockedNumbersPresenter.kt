/*
 * SPDX-FileCopyrightText: 2019 Moez Bhatti <moez.bhatti@gmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.prauga.messages.feature.blocking.numbers

import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDispose
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.schedulers.Schedulers
import javax.inject.Inject
import org.prauga.messages.common.base.QkPresenter
import org.prauga.messages.interactor.MarkBlocked
import org.prauga.messages.interactor.MarkUnblocked
import org.prauga.messages.repository.BlockingRepository
import org.prauga.messages.repository.ConversationRepository
import org.prauga.messages.util.Preferences

class BlockedNumbersPresenter
@Inject
constructor(
    private val blockingRepo: BlockingRepository,
    private val conversationRepo: ConversationRepository,
    private val markBlocked: MarkBlocked,
    private val markUnblocked: MarkUnblocked,
) :
    QkPresenter<BlockedNumbersView, BlockedNumbersState>(
        BlockedNumbersState(numbers = blockingRepo.getBlockedNumbers())
    ) {

    override fun bindIntents(view: BlockedNumbersView) {
        super.bindIntents(view)

        view
            .unblockAddress()
            .withLatestFrom(state) { id, current ->
                id to current.numbers?.firstOrNull { number -> number.id == id }?.address
            }
            .observeOn(Schedulers.io())
            .flatMapIterable { (id, address) -> listOfNotNull(unblock(id, address)) }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribeOn(Schedulers.io())
            .autoDispose(view.scope())
            .subscribe { number -> view.showUnblocked(number) }

        view
            .reblockAddress()
            .observeOn(Schedulers.io())
            .subscribeOn(Schedulers.io())
            .autoDispose(view.scope())
            .subscribe { number ->
                blockingRepo.blockNumber(number.address)
                number.threadId?.let { threadId ->
                    markBlocked.execute(
                        MarkBlocked.Params(
                            listOf(threadId),
                            number.blockingClient,
                            number.blockReason,
                        )
                    )
                }
            }

        view.addAddress().autoDispose(view.scope()).subscribe { view.showAddDialog() }

        view
            .saveAddress()
            .map { address -> address.trim() }
            .filter { address -> address.isNotBlank() }
            .observeOn(Schedulers.io())
            .subscribeOn(Schedulers.io())
            .autoDispose(view.scope())
            .subscribe { address -> blockingRepo.blockNumber(address) }
    }

    private fun unblock(id: Long, shown: String?): UnblockedNumber? {
        val address = shown ?: blockingRepo.getBlockedNumber(id)?.address
        val conversation = address?.let(conversationRepo::getConversation)
        val unblocked =
            address?.let { blocked ->
                UnblockedNumber(
                    address = blocked,
                    threadId = conversation?.takeIf { it.blocked }?.id,
                    blockingClient =
                        conversation?.blockingClient ?: Preferences.BLOCKING_MANAGER_QKSMS,
                    blockReason = conversation?.blockReason,
                )
            }

        conversation?.let { markUnblocked.execute(listOf(it.id)) }
        blockingRepo.unblockNumber(id)

        return unblocked
    }
}
