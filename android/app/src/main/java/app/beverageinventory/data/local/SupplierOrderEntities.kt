package app.beverageinventory.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import app.beverageinventory.domain.PackageType
import java.time.Instant
import java.util.UUID

/**
 * The order of one supplier, made from a count and kept as it left for
 * WhatsApp (#133). Append-only: an order that changed is another order.
 *
 * No foreign key to the count or to the supplier: a pull page can bring the order first (AppDatabase).
 */
@Entity(tableName = "supplier_order", indices = [Index("stock_count_id")])
data class SupplierOrderEntity(
    @PrimaryKey val id: UUID,
    @ColumnInfo(name = "stock_count_id") val stockCountId: UUID,
    @ColumnInfo(name = "supplier_id") val supplierId: UUID,
    @ColumnInfo(name = "author_id") val authorId: UUID,
    @ColumnInfo(name = "ordered_at") val orderedAt: Instant,
    /** The whole text, header included. */
    val message: String,
) {
    /** Leaves the message out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "SupplierOrderEntity(id=$id)"
}

/** One product of an order, sold as it was at that moment: the product can change later. */
@Entity(
    tableName = "supplier_order_item",
    primaryKeys = ["supplier_order_id", "product_id"],
    foreignKeys = [
        ForeignKey(
            entity = SupplierOrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplier_order_id"],
        ),
    ],
)
data class SupplierOrderItemEntity(
    @ColumnInfo(name = "supplier_order_id") val supplierOrderId: UUID,
    @ColumnInfo(name = "product_id") val productId: UUID,
    val packages: Int,
    @ColumnInfo(name = "package_type") val packageType: PackageType,
    @ColumnInfo(name = "units_per_package") val unitsPerPackage: Int,
)

/** An order with its products, in no particular order. */
data class OrderWithItems(
    @Embedded val order: SupplierOrderEntity,
    @Relation(parentColumn = "id", entityColumn = "supplier_order_id")
    val items: List<SupplierOrderItemEntity>,
)
