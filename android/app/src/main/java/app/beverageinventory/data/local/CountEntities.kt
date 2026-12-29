package app.beverageinventory.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.time.Instant
import java.util.UUID

/** A count of the whole stock (#118). Append-only: a correction is a new count (offline-sync.md). */
@Entity(tableName = "stock_count")
data class StockCountEntity(
    @PrimaryKey val id: UUID,
    /** Who counted, which on a shared phone may not be who sends the count. */
    @ColumnInfo(name = "author_id") val authorId: UUID,
    @ColumnInfo(name = "counted_at") val countedAt: Instant,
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

/** The units of a product in its latest count, and when that count was made. */
data class LastCount(
    @ColumnInfo(name = "product_id") val productId: UUID,
    val quantity: Int,
    @ColumnInfo(name = "counted_at") val countedAt: Instant,
)

/** A count as the history lists it (#66). */
data class CountSummary(
    val id: UUID,
    @ColumnInfo(name = "author_id") val authorId: UUID,
    /** Null when the author is not in the user directory of this phone. */
    @ColumnInfo(name = "author_name") val authorName: String?,
    @ColumnInfo(name = "counted_at") val countedAt: Instant,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "has_notes") val hasNotes: Boolean,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountSummary(id=$id)"
}

/** The units of one product in a count, as the detail of the history shows them (#66). */
data class CountLine(
    val id: UUID,
    /** Null when this phone does not have the product. A deleted one keeps its name. */
    @ColumnInfo(name = "product_name") val productName: String?,
    val quantity: Int,
    val note: String?,
) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountLine(id=$id)"
}

/** A count with its items, in no particular order. */
data class CountWithItems(
    @Embedded val count: StockCountEntity,
    @Relation(parentColumn = "id", entityColumn = "stock_count_id")
    val items: List<StockCountItemEntity>,
)

/** The units of one product in a count, with the product as it is now: null when this phone does not have it. */
data class CountItemWithProduct(
    @Embedded val item: StockCountItemEntity,
    @Relation(parentColumn = "product_id", entityColumn = "id")
    val product: ProductEntity?,
)
