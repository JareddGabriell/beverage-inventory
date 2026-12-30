package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** Orders are append-only, like the counts: this DAO never gets an update or a delete. */
@Dao
interface SupplierOrderDao {

    /** Fails when the order is already stored. */
    @Insert
    suspend fun insert(order: SupplierOrderEntity, items: List<SupplierOrderItemEntity>)

    /** An order from the server: one already stored is the same order and is left as it is. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(order: SupplierOrderEntity, items: List<SupplierOrderItemEntity>)

    /** The orders made from a count, newest first. */
    @Transaction
    @Query("SELECT * FROM supplier_order WHERE stock_count_id = :countId ORDER BY ordered_at DESC, id")
    fun observeOfCount(countId: UUID): Flow<List<OrderWithItems>>
}
