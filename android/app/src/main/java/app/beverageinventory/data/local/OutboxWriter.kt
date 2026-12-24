package app.beverageinventory.data.local

import androidx.room.withTransaction
import java.time.Clock
import java.util.UUID
import javax.inject.Inject

/**
 * Writes a change made on this device together with the outbox entry that
 * sends it, in one transaction: either both are stored or neither is
 * (offline-sync.md). Every user change goes through here.
 */
class OutboxWriter @Inject constructor(
    private val database: AppDatabase,
    private val clock: Clock,
) {
    suspend fun write(
        entityType: OutboxEntityType,
        entityId: UUID,
        payload: String,
        authorId: UUID,
        change: suspend () -> Unit,
    ) = database.withTransaction {
        change()
        database.outboxDao().insert(
            OutboxEntryEntity(
                entityType = entityType,
                entityId = entityId,
                payload = payload,
                authorId = authorId,
                createdAt = clock.instant(),
            ),
        )
    }
}
