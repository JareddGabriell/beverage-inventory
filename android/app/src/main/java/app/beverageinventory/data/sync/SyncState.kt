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

/** What the sync indicator shows (#61). */
sealed interface SyncState {
    /**
     * Everything the signed-in user can send is on the server.
     * [waitingForManager] items, those only the manager can send and those
     * that need them, stay in the queue until the manager signs in on this
     * device.
     */
    data class Synced(val waitingForManager: Int = 0) : SyncState

    /**
     * Everything the signed-in user can send is on the server, as in
     * [Synced], but the pull is stuck: the changes of the other devices do
     * not arrive (#62).
     */
    data object NotReceiving : SyncState

    /** [items] are being sent now. */
    data class Sending(val items: Int) : SyncState

    /** [queued] items are not on the server: they wait for a connection, for the next try or for the manager. */
    data class Offline(val queued: Int) : SyncState
}

/**
 * The state of the sync, from the outbox, the sender and whether the pull is
 * stuck. Rejected entries do not count: nothing sends them.
 */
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
    val state: Flow<SyncState> = combine(sessions.session, sender.sending, sender.entriesWaitingForManager, ::Triple)
        .flatMapLatest { (user, sending, waitingEntries) ->
            combine(database.outboxDao().observePending(), database.syncCursorDao().observeStuckSince()) { pending, stuck ->
                stateOf(pending, user, sending, waitingEntries, pullStuck = stuck != null)
            }
        }
        .distinctUntilChanged()

    private fun stateOf(
        pending: List<OutboxEntryEntity>,
        user: Session?,
        sending: Boolean,
        waitingEntries: Set<Long>,
        pullStuck: Boolean,
    ): SyncState {
        val waiting = if (user == null || user.isManager) {
            0
        } else {
            pending.count { it.waitsForManager(user) || it.id in waitingEntries }
        }
        val ready = pending.size - waiting
        return when {
            ready == 0 && pullStuck -> SyncState.NotReceiving
            ready == 0 -> SyncState.Synced(waitingForManager = waiting)
            sending -> SyncState.Sending(ready)
            else -> SyncState.Offline(pending.size)
        }
    }
}
