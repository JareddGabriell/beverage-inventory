package app.beverageinventory.probe

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProbeDao {

    @Insert
    suspend fun insert(probe: ProbeEntity)

    @Query("SELECT * FROM probe ORDER BY name")
    fun observeAll(): Flow<List<ProbeEntity>>
}
