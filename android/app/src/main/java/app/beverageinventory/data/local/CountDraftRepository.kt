package app.beverageinventory.data.local

import androidx.room.withTransaction
import java.time.Clock
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The counts that are not final yet (#134), one for each person on this phone.
 * They have no outbox entry, because they never leave the phone
 * (offline-sync.md). Only [finalize] makes something to send.
 */
@Singleton
class CountDraftRepository @Inject constructor(
    private val database: AppDatabase,
    private val counts: CountRepository,
    private val clock: Clock,
) {
    /**
     * Runs one change at a time, in the order they were asked for: each letter
     * is a write that the screen does not wait for, and the last one must win.
     */
    private val writing = Mutex()

    /** The draft of [authorId], or null when there is none. What was asked to be written before is in it. */
    fun observe(authorId: UUID): Flow<CountDraft?> = flow {
        writing.withLock {}
        emitAll(database.countDraftDao().observe(authorId))
    }

    /**
     * Keeps what is typed for one product, as typed. The first value starts
     * the draft, and a draft with nothing left is over: the next value starts
     * another one, with its own start.
     */
    suspend fun save(item: CountDraftItemEntity) = change { now ->
        val dao = database.countDraftDao()
        if (!dao.hasItems(item.authorId)) dao.delete(item.authorId)
        if (item.units.isEmpty() && item.note.isNullOrEmpty()) {
            dao.deleteItem(item.authorId, item.productId)
            if (!dao.hasItems(item.authorId)) dao.delete(item.authorId)
        } else {
            if (dao.find(item.authorId) == null) dao.insert(CountDraftEntity(item.authorId, startedAt = now))
            dao.upsertItem(item)
        }
    }

    suspend fun discard(authorId: UUID) = change { database.countDraftDao().delete(authorId) }

    /**
     * Stores [items] as the count [countId], queues it and deletes the draft,
     * all or nothing. False when there is no draft: it was finalized already,
     * and nothing is stored.
     */
    suspend fun finalize(countId: UUID, authorId: UUID, items: List<StockCountItemEntity>): Boolean = change { end ->
        val draft = database.countDraftDao().find(authorId) ?: return@change false
        // The clock of the phone can move back during the draft, and the server refuses a start after the end.
        counts.saveCount(StockCountEntity(countId, authorId, countedAt = end, startedAt = minOf(draft.startedAt, end)), items)
        database.countDraftDao().delete(authorId)
        true
    }

    /** [block] gets the time at which it was asked for, not the one at which its turn came. */
    private suspend fun <T> change(block: suspend (Instant) -> T): T {
        val now = clock.instant()
        return writing.withLock { database.withTransaction { block(now) } }
    }
}
