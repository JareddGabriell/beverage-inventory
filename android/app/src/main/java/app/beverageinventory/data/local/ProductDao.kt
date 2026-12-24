package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {

    @Upsert
    suspend fun upsert(product: ProductEntity)

    /** The products of a supplier that are not deleted, by name. */
    // LANDMINE: COLLATE LOCALIZED needs Android's own SQLite (see SupplierDao).
    @Query(
        "SELECT * FROM product WHERE supplier_id = :supplierId AND deleted_at IS NULL " +
            "ORDER BY name COLLATE LOCALIZED, id",
    )
    fun observeBySupplier(supplierId: UUID): Flow<List<ProductEntity>>
}
