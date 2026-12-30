package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import java.time.Instant
import kotlinx.coroutines.flow.Flow

/** The one row of the settings of the restaurant. */
@Dao
interface RestaurantSettingsDao {

    @Upsert
    suspend fun upsert(settings: RestaurantSettingsEntity)

    /** The settings, or null until the manager saved them once. */
    @Query("SELECT * FROM restaurant_settings")
    fun observe(): Flow<RestaurantSettingsEntity?>

    /** When the stored settings were changed, or null when there are none. */
    @Query("SELECT updated_at FROM restaurant_settings")
    suspend fun updatedAt(): Instant?

    /** Only for settings that were never synced (see SupplierDao.deleteNeverSynced, and its LANDMINE). */
    @Query("DELETE FROM restaurant_settings")
    suspend fun deleteNeverSynced()
}
