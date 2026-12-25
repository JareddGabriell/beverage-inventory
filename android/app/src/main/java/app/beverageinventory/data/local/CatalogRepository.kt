package app.beverageinventory.data.local

import androidx.room.withTransaction
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

/** The catalog on this device. Each change is queued for the server as it is written. */
class CatalogRepository @Inject constructor(
    private val database: AppDatabase,
    private val outbox: OutboxWriter,
    private val json: Json,
) {
    /** The suppliers that are not deleted, by name. */
    fun observeSuppliers(): Flow<List<SupplierEntity>> = database.supplierDao().observeAll()

    /** The supplier, or null when it is deleted or not on this device. */
    suspend fun supplier(id: UUID): SupplierEntity? = database.supplierDao().find(id)

    /**
     * Creates or edits a supplier. [authorId] is the signed-in user.
     *
     * LANDMINE: saving a supplier with deletedAt set does not delete its
     * products. Delete one with [deleteSupplier].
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

    /**
     * Soft-deletes a supplier and its products, each with its own outbox
     * entry, in one transaction: all of it is stored or none is. Nothing
     * happens when the supplier is already deleted. [authorId] is the
     * signed-in user.
     */
    suspend fun deleteSupplier(id: UUID, deletedAt: Instant, authorId: UUID) = database.withTransaction {
        val supplier = database.supplierDao().find(id) ?: return@withTransaction
        // The transactions of the saves below join this one.
        for (product in database.productDao().ofSupplier(id)) {
            saveProduct(product.copy(updatedAt = deletedAt, deletedAt = deletedAt), authorId)
        }
        saveSupplier(supplier.copy(updatedAt = deletedAt, deletedAt = deletedAt), authorId)
    }
}
