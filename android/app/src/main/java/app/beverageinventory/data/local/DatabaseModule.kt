package app.beverageinventory.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The local database, in app-private storage. One instance, so every observer sees every write. */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    const val DATABASE_NAME = "beverage-inventory.db"

    /** Those written by hand; the automatic ones are in [AppDatabase]. */
    internal val migrations: Array<Migration> = arrayOf(MIGRATION_2_3, MIGRATION_3_4)

    // LANDMINE: the backup rules (res/xml) exclude this file by name, because it
    // holds personal data. BackupRulesTest fails if only one of them changes.
    // LANDMINE: never add fallbackToDestructiveMigration here. It would erase
    // the counts that were not sent yet (android-architecture.md).
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME).addMigrations(*migrations).build()
}
