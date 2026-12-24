package app.beverageinventory.data.sync

import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.di.IoDispatcher
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Asks for a sync on every new change, and when a user signs in or the app
 * opens with changes still in the queue.
 *
 * It watches the outbox instead of being called by OutboxWriter: Room tells
 * about a change after its transaction commits. A sync that ran before the
 * commit would not see the entry, and nothing would ask for another one.
 */
class SyncTrigger @Inject constructor(
    private val sessions: SessionRepository,
    private val database: AppDatabase,
    private val scheduler: SyncScheduler,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /** Watches for as long as the process lives. */
    fun start(): Job = CoroutineScope(ioDispatcher + SupervisorJob()).launch { watch() }

    private suspend fun watch() {
        // The user and not the session, which changes with every refresh.
        sessions.session.map { it?.userId }.distinctUntilChanged().collectLatest { userId ->
            if (userId == null) return@collectLatest
            scheduler.keepSyncing()
            var newest = 0L
            database.outboxDao().observeNewestPendingId().collect { id ->
                // The id goes down when the newest entry leaves the queue.
                if (id > newest) {
                    newest = id
                    scheduler.syncNow()
                }
            }
        }
    }
}
