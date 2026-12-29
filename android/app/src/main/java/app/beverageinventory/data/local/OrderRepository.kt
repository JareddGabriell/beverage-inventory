package app.beverageinventory.data.local

import app.beverageinventory.domain.Product
import app.beverageinventory.domain.Supplier
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** The units of a product in a count. [product] is what it is now, deleted or not, or null when this phone does not have it. */
data class CountedLine(val productId: UUID, val units: Int, val product: Product?)

/**
 * A count as an order starts from it: its products by name, and the suppliers
 * of now by name, the deleted ones marked. A supplier that is missing has not
 * reached this phone yet: a pull can bring a product before its supplier.
 */
data class CountedStock(val lines: List<CountedLine>, val suppliers: List<Supplier>)

/** What an order is built from: a count and the catalog on this device. Nothing of an order is stored. */
class OrderRepository @Inject constructor(private val database: AppDatabase) {

    /** The count [countId], which never changes, with its products and suppliers as they change. */
    fun observeCount(countId: UUID): Flow<CountedStock> = combine(
        database.countDao().observeItems(countId),
        database.supplierDao().observeAllWithDeleted(),
    ) { items, suppliers ->
        CountedStock(
            lines = items.map { CountedLine(it.item.productId, it.item.quantity, it.product?.toDomain()) },
            suppliers = suppliers.map { it.toDomain() },
        )
    }.distinctUntilChanged()

    private fun SupplierEntity.toDomain() = Supplier(id, name, whatsapp, isDeleted = deletedAt != null)

    private fun ProductEntity.toDomain() =
        Product(id, supplierId, name, packageType, unitsPerPackage, stockLevels(), isDeleted = deletedAt != null)
}
