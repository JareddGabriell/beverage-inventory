package app.beverageinventory.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * A line of the user directory, which names the author of a count. It comes
 * from the server only, without email or role.
 */
@Entity(tableName = "app_user")
data class UserEntity(
    @PrimaryKey val id: UUID,
    val username: String,
    val active: Boolean,
)
