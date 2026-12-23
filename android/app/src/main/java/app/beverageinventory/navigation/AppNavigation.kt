package app.beverageinventory.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable

// Keys are @Serializable so rememberNavBackStack can save them.

/** The first screen once signed in. */
@Serializable
data object StartKey : NavKey

/** The login, the first screen while signed out. */
@Serializable
data object LoginKey : NavKey

/** The manager sign-up, reached from the login (#54). */
@Serializable
data object ManagerSignUpKey : NavKey

/** Accepting an invite, reached from the login (#55). */
@Serializable
data object InviteKey : NavKey

/**
 * The back stack while signed out, saved across configuration changes and
 * process death. Signing in replaces it with [rememberSignedInBackStack], so
 * back never leads from the app to the login.
 */
@Composable
fun rememberSignedOutBackStack(): NavBackStack<NavKey> = rememberNavBackStack(LoginKey)

/** The back stack while signed in. */
@Composable
fun rememberSignedInBackStack(): NavBackStack<NavKey> = rememberNavBackStack(StartKey)

/**
 * Shows the top of [backStack]. Each entry gets its own saveable state and its
 * own ViewModelStore, so a ViewModel (hiltViewModel() included) is created
 * when its entry is pushed and cleared when it is popped.
 *
 * LANDMINE: the saveable state decorator must come first in entryDecorators,
 * as the Navigation 3 guide requires.
 */
@Composable
fun AppNavDisplay(
    backStack: List<NavKey>,
    onBack: () -> Unit,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    modifier: Modifier = Modifier,
) {
    NavDisplay(
        backStack = backStack,
        modifier = modifier,
        onBack = onBack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider,
    )
}
