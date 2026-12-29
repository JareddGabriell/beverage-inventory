package app.beverageinventory.data.local

import app.beverageinventory.domain.Product
import app.beverageinventory.domain.SuggestedOrder
import app.beverageinventory.domain.Supplier
import app.beverageinventory.domain.SupplierOrder
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The suggested orders, from the catalog and the counts on this device. Nothing of an order is stored. */
class OrderRepository @Inject constructor(private val database: AppDatabase) {

    /** One order per supplier with something to order, by name, each with its products by name. */
    fun observeOrders(): Flow<List<SupplierOrder>> = combine(
        database.supplierDao().observeAll(),
        database.productDao().observeAll(),
        database.countDao().observeEveryLastCount(),
    ) { suppliers, products, lastCounts ->
        SuggestedOrder.of(
            suppliers = suppliers.map { it.toDomain() },
            products = products.map { it.toDomain() },
            lastCountedUnits = lastCounts.associate { it.productId to it.quantity },
        )
    }.distinctUntilChanged()

    /** The order of one supplier, or null while there is nothing to order from it. */
    fun observeOrder(supplierId: UUID): Flow<SupplierOrder?> =
        observeOrders().map { orders -> orders.find { it.supplier.id == supplierId } }.distinctUntilChanged()

    private fun SupplierEntity.toDomain() = Supplier(id, name, whatsapp, isDeleted = deletedAt != null)

    private fun ProductEntity.toDomain() =
        Product(id, supplierId, name, packageType, unitsPerPackage, stockLevels(), isDeleted = deletedAt != null)
}
