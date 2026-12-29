package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {

    @Upsert
    suspend fun upsert(user: UserEntity)

    /** The whole directory by username, inactive users included: they still have counts. */
    // LANDMINE: COLLATE LOCALIZED needs Android's own SQLite (see SupplierDao).
    @Query("SELECT * FROM app_user ORDER BY username COLLATE LOCALIZED, id")
    fun observeAll(): Flow<List<UserEntity>>
}
