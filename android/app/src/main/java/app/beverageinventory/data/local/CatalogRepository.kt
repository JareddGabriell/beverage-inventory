package app.beverageinventory.data.local

import java.util.UUID
import javax.inject.Inject
import kotlinx.serialization.json.Json

/** The catalog on this device. Each change is queued for the server as it is written. */
class CatalogRepository @Inject constructor(
    private val database: AppDatabase,
    private val outbox: OutboxWriter,
    private val json: Json,
) {
    /**
     * Creates or edits a supplier. [authorId] is the signed-in user.
     *
     * LANDMINE: saving a supplier with deletedAt set does not delete its
     * products. Deleting one means saving each product with deletedAt too, in
     * the same transaction (#63).
     */
    suspend fun saveSupplier(supplier: SupplierEntity, authorId: UUID) = outbox.write(
        entityType = OutboxEntityType.SUPPLIER,
        entityId = supplier.id,
        payload = json.encodeToString(supplier.toPayload()),
        authorId = authorId,
    ) {
        database.supplierDao().upsert(supplier)
    }

    /** Creates, edits or, with deletedAt set, deletes a product. [authorId] is the signed-in user. */
    suspend fun saveProduct(product: ProductEntity, authorId: UUID) = outbox.write(
        entityType = OutboxEntityType.PRODUCT,
        entityId = product.id,
        payload = json.encodeToString(product.toPayload()),
        authorId = authorId,
    ) {
        database.productDao().upsert(product)
    }
}
