package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {

    @Upsert
    suspend fun upsert(product: ProductEntity)

    /** Only for a product that was never synced (see SupplierDao.deleteNeverSynced, and its LANDMINE). */
    @Query("DELETE FROM product WHERE id = :id")
    suspend fun deleteNeverSynced(id: UUID)

    /** When the stored version of the product was edited, or null when there is none. */
    @Query("SELECT updated_at FROM product WHERE id = :id")
    suspend fun updatedAt(id: UUID): Instant?

    /** The products of a supplier that are not deleted, by name. */
    // LANDMINE: COLLATE LOCALIZED needs Android's own SQLite (see SupplierDao).
    @Query(
        "SELECT * FROM product WHERE supplier_id = :supplierId AND deleted_at IS NULL " +
            "ORDER BY name COLLATE LOCALIZED, id",
    )
    fun observeBySupplier(supplierId: UUID): Flow<List<ProductEntity>>

    /** The products of every supplier that are not deleted, by name. */
    @Query("SELECT * FROM product WHERE deleted_at IS NULL ORDER BY name COLLATE LOCALIZED, id")
    fun observeAll(): Flow<List<ProductEntity>>

    /** Every product this phone has, the deleted ones too, in no particular order. */
    @Query("SELECT * FROM product")
    fun observeAllWithDeleted(): Flow<List<ProductEntity>>

    /** The products of a supplier that are not deleted, by name, read once. */
    @Query(
        "SELECT * FROM product WHERE supplier_id = :supplierId AND deleted_at IS NULL " +
            "ORDER BY name COLLATE LOCALIZED, id",
    )
    suspend fun ofSupplier(supplierId: UUID): List<ProductEntity>

    /** The product, or null when it is deleted or not on this device. */
    @Query("SELECT * FROM product WHERE id = :id AND deleted_at IS NULL")
    suspend fun find(id: UUID): ProductEntity?

    /** Whether the product is on this device as deleted. */
    @Query("SELECT EXISTS(SELECT 1 FROM product WHERE id = :id AND deleted_at IS NOT NULL)")
    suspend fun isDeleted(id: UUID): Boolean
}
