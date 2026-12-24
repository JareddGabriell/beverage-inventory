package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SupplierDao {

    @Upsert
    suspend fun upsert(supplier: SupplierEntity)

    /** The suppliers that are not deleted, by name. */
    // COLLATE LOCALIZED sorts as the language of the phone does: accents and
    // case do not push a name to the end.
    // LANDMINE: only Android's own SQLite has it. A bundled SQLite driver
    // (BundledSQLiteDriver) would fail on this query.
    @Query("SELECT * FROM supplier WHERE deleted_at IS NULL ORDER BY name COLLATE LOCALIZED, id")
    fun observeAll(): Flow<List<SupplierEntity>>
}
