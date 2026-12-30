package app.beverageinventory.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant
import java.util.UUID

/**
 * A change made on this device that the server has not acknowledged yet
 * (offline-sync.md). Entries are sent in the order of [id].
 */
@Entity(tableName = "outbox")
data class OutboxEntryEntity(
    /**
     * Local to this device, 0 until inserted. Room makes it AUTOINCREMENT, so
     * SQLite never gives a deleted entry's id to a new one: a late
     * acknowledgement cannot delete another change.
     */
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "entity_type") val entityType: OutboxEntityType,
    @ColumnInfo(name = "entity_id") val entityId: UUID,
    /** The changed entity as JSON (OutboxPayloads). It holds personal data: never log it. */
    val payload: String,
    /** Who made the change. On a shared phone another user may send it. */
    @ColumnInfo(name = "author_id") val authorId: UUID,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    val status: OutboxStatus = OutboxStatus.PENDING,
    /** Why the server rejected the change; null while pending. */
    @ColumnInfo(name = "rejection_reason") val rejectionReason: String? = null,
) {
    /** Leaves the payload out: it holds personal data (security.md). */
    override fun toString(): String = "OutboxEntryEntity(id=$id, entityType=$entityType, entityId=$entityId, " +
        "status=$status, rejectionReason=$rejectionReason)"
}

// LANDMINE: Room stores the constant names of these enums. Renaming one makes
// the rows already on the phones unreadable; it needs a Migration.

/** What an outbox entry changes. A count goes in one entry, with its items, and so does an order. */
enum class OutboxEntityType { SUPPLIER, PRODUCT, COUNT, COUNT_EDIT, ORDER, SETTINGS }

/** Pending entries wait to be sent; rejected ones stay, to be shown to the user. */
enum class OutboxStatus { PENDING, REJECTED }
