package app.beverageinventory.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.beverageinventory.domain.PackageType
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

/**
 * A product of a supplier.
 *
 * LANDMINE: [minStock] and [targetStock] have no use since #123. They are here
 * only because the columns stay in the table, and Room refuses a table that
 * does not match its entity. Never read or set them: a row written before
 * #123 can still have a value.
 */
@Entity(tableName = "product", indices = [Index("supplier_id")])
data class ProductEntity(
    @PrimaryKey val id: UUID,
    @ColumnInfo(name = "supplier_id") val supplierId: UUID,
    val name: String,
    val description: String?,
    @ColumnInfo(name = "package_type") val packageType: PackageType,
    /** 1 when [packageType] is a single unit. */
    @ColumnInfo(name = "units_per_package") val unitsPerPackage: Int,
    @ColumnInfo(name = "min_stock") val minStock: Int? = null,
    @ColumnInfo(name = "target_stock") val targetStock: Int? = null,
    /** When a device last edited the product: last-write-wins compares it on the server. */
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "deleted_at") val deletedAt: Instant?,
)
