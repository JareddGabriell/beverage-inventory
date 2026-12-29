package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
interface SupplierDao {

    @Upsert
    suspend fun upsert(supplier: SupplierEntity)

    /**
     * Only for a supplier that was never synced: created here, rejected, and
     * not brought back by a pull from the start that ended (#60).
     *
     * LANDMINE: never call it for any other row. A synced row is soft-deleted,
     * so that other phones learn about the delete (offline-sync.md).
     */
    @Query("DELETE FROM supplier WHERE id = :id")
    suspend fun deleteNeverSynced(id: UUID)

    /** When the stored version of the supplier was edited, or null when there is none. */
    @Query("SELECT updated_at FROM supplier WHERE id = :id")
    suspend fun updatedAt(id: UUID): Instant?

    /** The suppliers that are not deleted, by name. */
    // COLLATE LOCALIZED sorts as the language of the phone does: accents and
    // case do not push a name to the end.
    // LANDMINE: only Android's own SQLite has it. A bundled SQLite driver
    // (BundledSQLiteDriver) would fail on this query.
    @Query("SELECT * FROM supplier WHERE deleted_at IS NULL ORDER BY name COLLATE LOCALIZED, id")
    fun observeAll(): Flow<List<SupplierEntity>>

    /** Every supplier this phone has, the deleted ones too, by name. The LANDMINE of [observeAll] applies. */
    @Query("SELECT * FROM supplier ORDER BY name COLLATE LOCALIZED, id")
    fun observeAllWithDeleted(): Flow<List<SupplierEntity>>

    /** The supplier, or null when it is deleted or not on this device. */
    @Query("SELECT * FROM supplier WHERE id = :id AND deleted_at IS NULL")
    suspend fun find(id: UUID): SupplierEntity?

    /** The same supplier, as it changes. */
    @Query("SELECT * FROM supplier WHERE id = :id AND deleted_at IS NULL")
    fun observe(id: UUID): Flow<SupplierEntity?>

    /** Whether the supplier is on this device as deleted. */
    @Query("SELECT EXISTS(SELECT 1 FROM supplier WHERE id = :id AND deleted_at IS NOT NULL)")
    suspend fun isDeleted(id: UUID): Boolean
}
