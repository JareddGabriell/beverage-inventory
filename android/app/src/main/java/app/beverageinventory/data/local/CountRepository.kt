package app.beverageinventory.data.local

import javax.inject.Inject
import kotlinx.serialization.json.Json

/** The stock counts on this device. A count is written once and never edited (offline-sync.md). */
class CountRepository @Inject constructor(
    private val database: AppDatabase,
    private val outbox: OutboxWriter,
    private val json: Json,
) {
    /** Stores a new count with its [items], and queues them in one outbox entry. */
    suspend fun saveCount(count: StockCountEntity, items: List<StockCountItemEntity>) = outbox.write(
        entityType = OutboxEntityType.COUNT,
        entityId = count.id,
        payload = json.encodeToString(count.toPayload(items)),
        authorId = count.authorId,
    ) {
        database.countDao().insert(count, items)
    }
}
