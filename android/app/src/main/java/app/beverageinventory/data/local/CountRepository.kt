package app.beverageinventory.data.local

import androidx.room.withTransaction
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

/** The stock counts on this device. A count is written once and never changed (offline-sync.md). */
class CountRepository @Inject constructor(
    private val database: AppDatabase,
    private val outbox: OutboxWriter,
    private val json: Json,
) {
    /** The latest count of each product, by any phone. A product never counted has none. */
    fun observeLastCounts(): Flow<List<LastCount>> = database.countDao().observeLastCounts()

    /** Whether the count was stored on this device. */
    suspend fun isStored(countId: UUID): Boolean = database.countDao().isStored(countId)

    /** Stores a new count with its [items], and queues them in one outbox entry. */
    suspend fun saveCount(count: StockCountEntity, items: List<StockCountItemEntity>) = outbox.write(
        entityType = OutboxEntityType.COUNT,
        entityId = count.id,
        payload = json.encodeToString(count.toPayload(items)),
        authorId = count.authorId,
    ) {
        database.countDao().insert(count, items)
    }

    /**
     * Stores an edit of a count and queues it. The count itself never changes.
     * It is stored and sent with an editedAt newer than the edits of the same
     * product that this device knows (see [newerThan]).
     */
    suspend fun saveEdit(edit: StockCountEditEntity) = database.withTransaction {
        val newest = database.countDao().newestEditAt(edit.stockCountId, edit.productId)
        val stored = edit.copy(editedAt = edit.editedAt.newerThan(newest))
        outbox.write(
            entityType = OutboxEntityType.COUNT_EDIT,
            entityId = stored.id,
            payload = json.encodeToString(stored.toPayload()),
            authorId = stored.authorId,
        ) {
            database.countDao().insertEdit(stored)
        }
    }
}
