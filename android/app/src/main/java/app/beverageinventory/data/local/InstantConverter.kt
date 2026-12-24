package app.beverageinventory.data.local

import androidx.room.TypeConverter
import java.time.Instant

/** Stores an Instant as epoch milliseconds: finer precision is dropped. */
class InstantConverter {

    @TypeConverter
    fun toEpochMilli(instant: Instant?): Long? = instant?.toEpochMilli()

    @TypeConverter
    fun fromEpochMilli(epochMilli: Long?): Instant? = epochMilli?.let(Instant::ofEpochMilli)
}
