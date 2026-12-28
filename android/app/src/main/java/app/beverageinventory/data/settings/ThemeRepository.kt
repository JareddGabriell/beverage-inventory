package app.beverageinventory.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen

/**
 * The theme setting of DESIGN.md: the mode of the device, or always light or
 * dark. [stored] is what the settings file holds, so renaming a constant (R8
 * included) does not lose the choice.
 */
enum class ThemeMode(val stored: String) {
    System("system"),
    Light("light"),
    Dark("dark"),
}

/** The theme mode of this device (#69). It is not synced: each phone has its own. */
class ThemeRepository @Inject constructor(private val settings: DataStore<Preferences>) {
    /**
     * The chosen mode, or that of the system without a choice or when the
     * file cannot be read. After a failed read the file is read again, so the
     * flow never ends or fails: AppNightMode watches it in the process that
     * also sends the counts.
     */
    val mode: Flow<ThemeMode> = settings.data
        .map { stored -> ThemeMode.entries.find { it.stored == stored[MODE] } ?: ThemeMode.System }
        .retryWhen { failure, _ ->
            if (failure !is IOException) return@retryWhen false
            emit(ThemeMode.System)
            delay(READ_AGAIN_MILLIS)
            true
        }

    /** When the file cannot be written, as on a full disk, the old mode stays and [mode] still says so. */
    suspend fun setMode(mode: ThemeMode) {
        try {
            settings.edit { it[MODE] = mode.stored }
        } catch (_: IOException) {
            // Nothing to undo, and nothing worth stopping the app for.
        }
    }

    private companion object {
        const val READ_AGAIN_MILLIS = 5_000L
        val MODE = stringPreferencesKey("theme_mode")
    }
}
