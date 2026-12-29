package app.beverageinventory.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack

/**
 * Where the signed-in user is: one of the [tabs], with the [opened] screens
 * over it. The tabs do not show while a screen is open, so a tab never
 * changes under it.
 */
class TabNavigation(
    private val tabs: List<NavKey>,
    private val selected: MutableIntState,
    private val opened: MutableList<NavKey>,
    private val settled: MutableState<NavKey?>,
    unsavedCount: MutableState<Boolean>,
) {
    /**
     * Something typed in the count is not saved. Another tab or an opened
     * screen keeps it; leaving the app or signing out would lose it.
     */
    var unsavedCount: Boolean by unsavedCount

    /** The selected tab, shown or under an opened screen. */
    val tab: NavKey get() = tabs[selected.intValue]

    /** The screen that shows. */
    val current: NavKey get() = opened.lastOrNull() ?: tab

    fun select(tab: NavKey) {
        if (opened.isEmpty()) selected.intValue = tabs.indexOf(tab)
    }

    /**
     * Whether a tap was meant for the screen that shows.
     *
     * LANDMINE: a leaving screen can still be tapped during its exit
     * animation, while the bars change at once. Without this check, a double
     * tap opens a screen twice, and one on the back arrow also hits what takes
     * its place, such as the sync indicator. A change of tab does not count:
     * the bars stay the same.
     */
    private val takesTaps: Boolean
        get() = settled.value == current || (opened.isEmpty() && settled.value in tabs)

    /** Opens [key] over the screen that shows. */
    fun open(key: NavKey) {
        if (takesTaps) opened.add(key)
    }

    /**
     * The back arrow of an opened screen. It goes through [systemBack], so a
     * screen that asks before it closes (a BackHandler) asks for both.
     */
    fun close(systemBack: () -> Unit) {
        if (takesTaps) systemBack()
    }

    /**
     * Closes the opened screen [key], whose work is done, such as an editor
     * that saved. It is not a tap, so it does not wait for the screen to
     * settle: the screen would stay open for good. Nothing happens when
     * another screen shows by now.
     */
    fun finish(key: NavKey) {
        if (opened.lastOrNull() == key) opened.removeAt(opened.lastIndex)
    }

    /** The back of the system: closes the opened screen or, on a tab, returns to the first one. From there, back leaves the app. */
    fun back() {
        if (opened.isNotEmpty()) opened.removeAt(opened.lastIndex) else selected.intValue = 0
    }

    /**
     * The entries to show, the last one on top. Every tab keeps its state and
     * its ViewModel while another one shows, so a look at another tab loses
     * nothing that was typed.
     */
    @Composable
    fun entries(entryProvider: (NavKey) -> NavEntry<NavKey>): List<NavEntry<NavKey>> {
        val provider = { key: NavKey -> settling(entryProvider(key), key) }
        val tabEntries = rememberDecoratedNavEntries(tabs, entryDecorators(), provider)
        val openedEntries = rememberDecoratedNavEntries(opened, entryDecorators(), provider)
        return listOf(tabEntries.first(), tabEntries[selected.intValue]).distinct() + openedEntries
    }

    /** The [entry], noting when it has settled: NavDisplay resumes it once its animation has ended. */
    private fun settling(entry: NavEntry<NavKey>, key: NavKey) = NavEntry(navEntry = entry) {
        LifecycleResumeEffect(key) {
            settled.value = key
            onPauseOrDispose {}
        }
        entry.Content()
    }
}

/** The navigation of the signed-in app, saved across configuration changes and process death. */
@Composable
fun rememberTabNavigation(tabs: List<NavKey>): TabNavigation {
    val selected = rememberSaveable { mutableIntStateOf(0) }
    val opened = rememberNavBackStack()
    val settled = remember { mutableStateOf<NavKey?>(null) }
    val unsavedCount = rememberSaveable { mutableStateOf(false) }
    return TabNavigation(tabs, selected, opened, settled, unsavedCount)
}
