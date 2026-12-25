package app.beverageinventory.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.beverageinventory.domain.StockLevels
import java.time.Instant
import java.util.UUID

/** A supplier. A deleted one keeps its row, with [deletedAt] set (offline-sync.md). */
@Entity(tableName = "supplier")
data class SupplierEntity(
    @PrimaryKey val id: UUID,
    val name: String,
    val whatsapp: String?,
    val notes: String?,
    /** When a device last edited the supplier: last-write-wins compares it on the server. */
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant?,
)

/** A product of a supplier. [minStock] and [targetStock] are set together, or both null. */
@Entity(tableName = "product", indices = [Index("supplier_id")])
data class ProductEntity(
    @PrimaryKey val id: UUID,
    @ColumnInfo(name = "supplier_id") val supplierId: UUID,
    val name: String,
    val description: String?,
    @ColumnInfo(name = "units_per_package") val unitsPerPackage: Int,
    @ColumnInfo(name = "min_stock") val minStock: Int?,
    @ColumnInfo(name = "target_stock") val targetStock: Int?,
    /** When a device last edited the product: last-write-wins compares it on the server. */
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant?,
)

/** The stock levels of the product, or null when it has none. */
fun ProductEntity.stockLevels(): StockLevels? =
    if (minStock != null && targetStock != null) StockLevels(minStock, targetStock) else null
