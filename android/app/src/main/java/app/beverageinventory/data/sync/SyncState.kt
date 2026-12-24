package app.beverageinventory.data.sync

import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionRepository
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/** What the sync indicator shows (#61). */
sealed interface SyncState {
    /**
     * Everything the signed-in user can send is on the server.
     * [waitingForManager] items, the manager's catalog edits and the counts
     * that need them, stay in the queue until the manager signs in on this
     * device.
     */
    data class Synced(val waitingForManager: Int = 0) : SyncState

    /** [items] are being sent now. */
    data class Sending(val items: Int) : SyncState

    /** [queued] items are not on the server: they wait for a connection, for the next try or for the manager. */
    data class Offline(val queued: Int) : SyncState
}

/** The state of the sync, from the outbox and the sender. Rejected entries do not count: nothing sends them. */
class SyncStateRepository @Inject constructor(
    database: AppDatabase,
    sessions: SessionRepository,
    sender: OutboxSender,
) {
    /**
     * LANDMINE: the queue is read again when [OutboxSender.sending] changes,
     * and not only combined with it. Room tells about the deleted entries a
     * moment after the run ends, so the indicator would show the items that
     * were just sent as offline.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: Flow<SyncState> = combine(sessions.session, sender.sending, sender.countsWaitingForManager, ::Triple)
        .flatMapLatest { (user, sending, waitingCounts) ->
            database.outboxDao().observePending().map { pending -> stateOf(pending, user, sending, waitingCounts) }
        }
        .distinctUntilChanged()

    private fun stateOf(
        pending: List<OutboxEntryEntity>,
        user: Session?,
        sending: Boolean,
        waitingCounts: Set<Long>,
    ): SyncState {
        val waiting = if (user == null || user.isManager) {
            0
        } else {
            pending.count { it.waitsForManager(user) || it.id in waitingCounts }
        }
        val ready = pending.size - waiting
        return when {
            ready == 0 -> SyncState.Synced(waitingForManager = waiting)
            sending -> SyncState.Sending(ready)
            else -> SyncState.Offline(pending.size)
        }
    }
}
