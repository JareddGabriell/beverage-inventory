package app.beverageinventory.data.local

import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

/** The stock counts on this device. A count is written once and never edited (offline-sync.md). */
class CountRepository @Inject constructor(
    private val database: AppDatabase,
    private val outbox: OutboxWriter,
    private val json: Json,
) {
    /** The latest count of each product of a supplier, by any phone. A product never counted has none. */
    fun observeLastCounts(supplierId: UUID): Flow<List<LastCount>> = database.countDao().observeLastCounts(supplierId)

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
