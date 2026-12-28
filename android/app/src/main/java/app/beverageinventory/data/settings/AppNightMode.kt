package app.beverageinventory.data.settings

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import app.beverageinventory.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Gives the theme mode to Android, which keeps it for the app from API 31 on
 * (#69). Android draws the splash before the app runs, so only a mode it
 * already knows can reach it.
 *
 * LANDMINE: values-night alone follows the system. Without this, Claro on a
 * phone in dark mode opens with a dark splash.
 *
 * Before API 31 Android has no mode for an app: the starting window follows
 * the system, and MainActivity applies the mode from then on (decided in #69).
 */
class AppNightMode @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val themes: ThemeRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /**
     * Watches for as long as the process lives. The mode is given at every
     * start and not only on a change, because Android does not know the one
     * that came with a restored backup or was chosen before an update to API 31.
     */
    fun start(): Job = CoroutineScope(ioDispatcher + SupervisorJob()).launch {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@launch
        val android = context.getSystemService(UiModeManager::class.java)
        themes.mode.collect { android.setApplicationNightMode(it.nightMode()) }
    }

    /** For an app, MODE_NIGHT_AUTO is no mode of its own: it follows the system again. */
    private fun ThemeMode.nightMode(): Int = when (this) {
        ThemeMode.System -> UiModeManager.MODE_NIGHT_AUTO
        ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
        ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
    }
}
