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

/** A stock count of one supplier. Append-only: a correction is a new count (offline-sync.md). */
@Entity(tableName = "stock_count")
data class StockCountEntity(
    @PrimaryKey val id: UUID,
    @ColumnInfo(name = "supplier_id") val supplierId: UUID,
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

/** A count with its items, in no particular order. */
data class CountWithItems(
    @Embedded val count: StockCountEntity,
    @Relation(parentColumn = "id", entityColumn = "stock_count_id")
    val items: List<StockCountItemEntity>,
)
