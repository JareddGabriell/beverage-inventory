package app.beverageinventory.data.local

import app.beverageinventory.domain.Product
import app.beverageinventory.domain.Supplier
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.Json

/** The current units of a product in a count. [product] is what it is now, deleted or not, or null when this phone does not have it. */
data class CountedLine(val productId: UUID, val units: Int, val product: Product?)

/**
 * A count as an order starts from it: its products by name, and the suppliers
 * of now by name, the deleted ones marked. A supplier that is missing has not
 * reached this phone yet: a pull can bring a product before its supplier.
 */
data class CountedStock(val lines: List<CountedLine>, val suppliers: List<Supplier>)

/** What an order is built from, a count and the catalog on this device, and the orders that left (#133). */
class OrderRepository @Inject constructor(
    private val database: AppDatabase,
    private val outbox: OutboxWriter,
    private val json: Json,
) {

    /** The count [countId] with its current units, products and suppliers, as they change. */
    fun observeCount(countId: UUID): Flow<CountedStock> = combine(
        database.countDao().observeLines(countId),
        database.supplierDao().observeAllWithDeleted(),
    ) { lines, suppliers ->
        CountedStock(
            lines = lines.map { CountedLine(it.productId, it.quantity, it.product?.toDomain()) },
            suppliers = suppliers.map { it.toDomain() },
        )
    }.distinctUntilChanged()

    /** Stores an order as it left, with its [items], and queues them in one outbox entry. */
    suspend fun saveOrder(order: SupplierOrderEntity, items: List<SupplierOrderItemEntity>) = outbox.write(
        entityType = OutboxEntityType.ORDER,
        entityId = order.id,
        payload = json.encodeToString(order.toPayload(items)),
        authorId = order.authorId,
    ) {
        database.supplierOrderDao().insert(order, items)
    }

    private fun SupplierEntity.toDomain() = Supplier(id, name, whatsapp, isDeleted = deletedAt != null)

    private fun ProductEntity.toDomain() =
        Product(id, supplierId, name, packageType, unitsPerPackage, isDeleted = deletedAt != null)
}
