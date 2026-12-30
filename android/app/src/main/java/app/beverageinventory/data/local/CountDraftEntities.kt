package app.beverageinventory.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import java.time.Instant
import java.util.UUID

/**
 * A count that its author did not finish yet (#133): one for each person on
 * this phone. It never leaves the phone, so it is the one user change that has
 * no outbox entry (offline-sync.md).
 */
@Entity(tableName = "count_draft")
data class CountDraftEntity(
    @PrimaryKey @ColumnInfo(name = "author_id") val authorId: UUID,
    @ColumnInfo(name = "started_at") val startedAt: Instant,
)

/** What was typed for one product of a draft, as it was typed: the units may not be a number. */
@Entity(
    tableName = "count_draft_item",
    primaryKeys = ["author_id", "product_id"],
    foreignKeys = [
        ForeignKey(
            entity = CountDraftEntity::class,
            parentColumns = ["author_id"],
            childColumns = ["author_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class CountDraftItemEntity(
    @ColumnInfo(name = "author_id") val authorId: UUID,
    @ColumnInfo(name = "product_id") val productId: UUID,
    val units: String,
    val note: String?,
) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountDraftItemEntity(productId=$productId)"
}
