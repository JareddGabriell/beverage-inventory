package app.beverageinventory.data.local

import androidx.room.withTransaction
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

/** What a save of the catalog ended with. Only [Saved] wrote something. */
enum class CatalogSave {
    Saved,

    /** The supplier, or the one of the product, was deleted meanwhile, on another phone. */
    SupplierDeleted,

    /** The product was deleted meanwhile, on another phone. */
    ProductDeleted,
}

/** The catalog on this device. Each change is queued for the server as it is written. */
class CatalogRepository @Inject constructor(
    private val database: AppDatabase,
    private val outbox: OutboxWriter,
    private val json: Json,
) {
    /** The suppliers that are not deleted, by name. */
    fun observeSuppliers(): Flow<List<SupplierEntity>> = database.supplierDao().observeAll()

    /** The supplier, or null while it is deleted or not on this device. */
    fun observeSupplier(id: UUID): Flow<SupplierEntity?> = database.supplierDao().observe(id)

    /** The products of a supplier that are not deleted, by name. */
    fun observeProducts(supplierId: UUID): Flow<List<ProductEntity>> = database.productDao().observeBySupplier(supplierId)

    /** The products of every supplier that are not deleted, by name. */
    fun observeEveryProduct(): Flow<List<ProductEntity>> = database.productDao().observeAll()

    /** The product, or null when it is deleted or not on this device. */
    suspend fun product(id: UUID): ProductEntity? = database.productDao().find(id)

    /** The supplier, or null when it is deleted or not on this device. */
    suspend fun supplier(id: UUID): SupplierEntity? = database.supplierDao().find(id)

    /**
     * Creates or edits a supplier. [authorId] is the signed-in user. The
     * edit is stored and sent with an updatedAt newer than the version it
     * replaces (see [newerThan]).
     *
     * A supplier that is deleted here by now is not saved: the edit would be
     * newer than the delete, and would undo it on every phone.
     *
     * LANDMINE: saving a supplier with deletedAt set does not delete its
     * products. Delete one with [deleteSupplier].
     */
    suspend fun saveSupplier(supplier: SupplierEntity, authorId: UUID): CatalogSave = database.withTransaction {
        if (database.supplierDao().isDeleted(supplier.id)) return@withTransaction CatalogSave.SupplierDeleted
        val stored = database.supplierDao().updatedAt(supplier.id)
        val edit = supplier.copy(updatedAt = supplier.updatedAt.newerThan(stored))
        outbox.write(
            entityType = OutboxEntityType.SUPPLIER,
            entityId = edit.id,
            payload = json.encodeToString(edit.toPayload()),
            authorId = authorId,
        ) {
            database.supplierDao().upsert(edit)
        }
        CatalogSave.Saved
    }

    /**
     * Creates or edits a product. [authorId] is the signed-in user. Its updatedAt is handled as in [saveSupplier], and
     * neither a deleted product nor one of a deleted supplier is saved.
     *
     * LANDMINE: a supplier that is not on this device at all does not stop
     * the save, since a pull can bring a product before its supplier. The
     * server then refuses the product, and its entry stays in the queue.
     */
    suspend fun saveProduct(product: ProductEntity, authorId: UUID): CatalogSave = database.withTransaction {
        if (database.supplierDao().isDeleted(product.supplierId)) return@withTransaction CatalogSave.SupplierDeleted
        if (database.productDao().isDeleted(product.id)) return@withTransaction CatalogSave.ProductDeleted
        val stored = database.productDao().updatedAt(product.id)
        val edit = product.copy(updatedAt = product.updatedAt.newerThan(stored))
        outbox.write(
            entityType = OutboxEntityType.PRODUCT,
            entityId = edit.id,
            payload = json.encodeToString(edit.toPayload()),
            authorId = authorId,
        ) {
            database.productDao().upsert(edit)
        }
        CatalogSave.Saved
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

    /**
     * Soft-deletes a product. Its counts stay, because they are history.
     * Nothing happens when it is already deleted. [authorId] is the
     * signed-in user.
     */
    suspend fun deleteProduct(id: UUID, deletedAt: Instant, authorId: UUID) = database.withTransaction {
        val product = database.productDao().find(id) ?: return@withTransaction
        saveProduct(product.copy(updatedAt = deletedAt, deletedAt = deletedAt), authorId)
    }

    /**
     * This time, or 1 ms after the [stored] version when that is later. The
     * server ignores an edit that is not newer than its version
     * (last-write-wins), so an edit made after the clock of the phone moved
     * back would be lost.
     *
     * LANDMINE: 1 ms is the precision of the stored and the sent times. A
     * smaller step would be cut off, and the edit would be a duplicate.
     */
    private fun Instant.newerThan(stored: Instant?): Instant =
        if (stored == null) this else maxOf(this, stored.plusMillis(1))
}
