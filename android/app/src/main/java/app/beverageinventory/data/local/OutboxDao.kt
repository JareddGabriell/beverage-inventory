package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {

    @Insert
    suspend fun insert(entry: OutboxEntryEntity)

    /** Every entry on this device, rejected ones included, in the order they were made. */
    @Query("SELECT * FROM outbox ORDER BY id")
    fun observeAll(): Flow<List<OutboxEntryEntity>>

    /** The entries still to be sent, in the order they were made. */
    @Query("SELECT * FROM outbox WHERE status = 'PENDING' ORDER BY id")
    suspend fun pending(): List<OutboxEntryEntity>

    /** The entries still to be sent, in the order they were made. */
    @Query("SELECT * FROM outbox WHERE status = 'PENDING' ORDER BY id")
    fun observePending(): Flow<List<OutboxEntryEntity>>

    /** The id of the newest entry still to be sent, or 0. A new change always has a higher id than any before. */
    @Query("SELECT COALESCE(MAX(id), 0) FROM outbox WHERE status = 'PENDING'")
    fun observeNewestPendingId(): Flow<Long>

    /**
     * The rejected changes of a row that is replaced when it changes, the
     * suppliers, the products and the settings, in the order they were made.
     * What is append-only stays as it is after a refusal.
     */
    @Query("SELECT * FROM outbox WHERE status = 'REJECTED' AND entity_type IN ('SUPPLIER', 'PRODUCT', 'SETTINGS') ORDER BY id")
    suspend fun rejectedReplacements(): List<OutboxEntryEntity>

    /** The entry of a count, pending or rejected, or null once the server has it. A count is queued only once. */
    @Query("SELECT * FROM outbox WHERE entity_type = 'COUNT' AND entity_id = :countId")
    fun observeCount(countId: UUID): Flow<OutboxEntryEntity?>

    /** The id of the entry of a count that is still to be sent, or null. */
    @Query("SELECT id FROM outbox WHERE entity_type = 'COUNT' AND entity_id = :countId AND status = 'PENDING'")
    suspend fun pendingCountEntry(countId: UUID): Long?

    /** How many entries are still to be sent. */
    @Query("SELECT COUNT(*) FROM outbox WHERE status = 'PENDING'")
    suspend fun pendingCount(): Int

    /** Keeps an entry that the server refused, with its reason. It is not sent again. */
    @Query("UPDATE outbox SET status = 'REJECTED', rejection_reason = :reason WHERE id = :id")
    suspend fun reject(id: Long, reason: String)

    /** Only for an entry that the server acknowledged (offline-sync.md). */
    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun delete(id: Long)
}
