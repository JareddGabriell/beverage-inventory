package app.beverageinventory.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import app.beverageinventory.domain.CurrentUnits
import java.time.Instant
import java.util.UUID

/** A count of the whole stock (#118). Append-only: a correction is a [StockCountEditEntity] (offline-sync.md). */
@Entity(tableName = "stock_count")
data class StockCountEntity(
    @PrimaryKey val id: UUID,
    /** Who counted, which on a shared phone may not be who sends the count. */
    @ColumnInfo(name = "author_id") val authorId: UUID,
    /** When it ended. */
    @ColumnInfo(name = "counted_at") val countedAt: Instant,
    /** Null for a count from before the reports (#133). */
    @ColumnInfo(name = "started_at") val startedAt: Instant? = null,
)

/**
 * A correction of the units of one product in a count (#133). Append-only,
 * like the count, which never changes. The units of now are of [CurrentUnits].
 *
 * No foreign key to the count: a pull page can bring the edit first (AppDatabase).
 */
@Entity(
    tableName = "stock_count_edit",
    indices = [Index("stock_count_id", "product_id"), Index("product_id")],
)
data class StockCountEditEntity(
    @PrimaryKey val id: UUID,
    @ColumnInfo(name = "stock_count_id") val stockCountId: UUID,
    @ColumnInfo(name = "product_id") val productId: UUID,
    @ColumnInfo(name = "author_id") val authorId: UUID,
    /** What the author saw. Null for a product that the count did not have. */
    @ColumnInfo(name = "old_quantity") val oldQuantity: Int?,
    @ColumnInfo(name = "new_quantity") val newQuantity: Int,
    @ColumnInfo(name = "edited_at") val editedAt: Instant,
)

/** The units counted of one product. A product has one line per count, as on the server. */
@Entity(
    tableName = "stock_count_item",
    foreignKeys = [
        ForeignKey(
            entity = StockCountEntity::class,
            parentColumns = ["id"],
            childColumns = ["stock_count_id"],
        ),
    ],
    indices = [
        Index("stock_count_id", "product_id", unique = true),
        Index("product_id"),
    ],
)
data class StockCountItemEntity(
    @PrimaryKey val id: UUID,
    @ColumnInfo(name = "stock_count_id") val stockCountId: UUID,
    @ColumnInfo(name = "product_id") val productId: UUID,
    /** In units, never in packages. */
    val quantity: Int,
    val note: String?,
)

/** The current units of a product in its latest count, and when that count was made. */
data class LastCount(val productId: UUID, val quantity: Int, val countedAt: Instant)

/** A count as the history lists it (#66). */
data class CountSummary(
    val id: UUID,
    @ColumnInfo(name = "author_id") val authorId: UUID,
    /** Null when the author is not in the user directory of this phone. */
    @ColumnInfo(name = "author_name") val authorName: String?,
    @ColumnInfo(name = "counted_at") val countedAt: Instant,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "has_notes") val hasNotes: Boolean,
    /** Null for a count from before the reports (#133). */
    @ColumnInfo(name = "started_at") val startedAt: Instant? = null,
    /** It has an edit, those the server refused aside: they changed nothing. */
    val edited: Boolean = false,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountSummary(id=$id)"
}

/** The current units of one product in a count. */
data class CountLine(
    val productId: UUID,
    /** The product as it is now, deleted or not. Null when this phone does not have it. */
    val product: ProductEntity?,
    val quantity: Int,
    val note: String?,
) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountLine(productId=$productId)"
}

/** An edit of a count as its detail lists it (#135). */
data class EditSummary(
    val id: UUID,
    /** Null when this phone does not have the product. */
    @ColumnInfo(name = "product_name") val productName: String?,
    @ColumnInfo(name = "author_id") val authorId: UUID,
    /** Null when the author is not in the user directory of this phone. */
    @ColumnInfo(name = "author_name") val authorName: String?,
    /** Null for a product that the count did not have. */
    @ColumnInfo(name = "old_quantity") val oldQuantity: Int?,
    @ColumnInfo(name = "new_quantity") val newQuantity: Int,
    @ColumnInfo(name = "edited_at") val editedAt: Instant,
    /** The state of its outbox entry, or null once the server has the edit. */
    val status: OutboxStatus?,
    @ColumnInfo(name = "rejection_reason") val rejectionReason: String?,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "EditSummary(id=$id, status=$status)"
}

/** A count with its items, in no particular order. */
data class CountWithItems(
    @Embedded val count: StockCountEntity,
    @Relation(parentColumn = "id", entityColumn = "stock_count_id")
    val items: List<StockCountItemEntity>,
)

/** A product of a count with one of its edits, or with none: a product with two edits has two rows. */
data class CountLineRow(
    @ColumnInfo(name = "product_id") val productId: UUID,
    /** Null for a product that only an edit added. */
    val counted: Int?,
    val note: String?,
    @Embedded(prefix = "edit_") val edit: EditRow?,
    @Relation(parentColumn = "product_id", entityColumn = "id") val product: ProductEntity?,
) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountLineRow(productId=$productId)"
}

/** A product in its latest count, in rows as [CountLineRow]. */
data class LastCountRow(
    @ColumnInfo(name = "product_id") val productId: UUID,
    val counted: Int?,
    @ColumnInfo(name = "counted_at") val countedAt: Instant,
    @Embedded(prefix = "edit_") val edit: EditRow?,
)

/** What [CurrentUnits] needs of an edit. */
data class EditRow(
    val id: UUID,
    val units: Int,
    @ColumnInfo(name = "edited_at") val editedAt: Instant,
    /** The server refused it: only the outbox of this phone knows. */
    val refused: Boolean,
)
