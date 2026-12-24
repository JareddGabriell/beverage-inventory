package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Counts are append-only (offline-sync.md): this DAO never gets an update or a delete. */
@Dao
interface CountDao {

    /** Fails when the count, or one of its items, is already stored. */
    @Insert
    suspend fun insert(count: StockCountEntity, items: List<StockCountItemEntity>)

    /** Every count with its items, newest first. */
    @Transaction
    @Query("SELECT * FROM stock_count ORDER BY counted_at DESC, id")
    fun observeAll(): Flow<List<CountWithItems>>
}
