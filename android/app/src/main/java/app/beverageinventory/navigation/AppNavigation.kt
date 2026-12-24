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

/** The manager sign-up, reached from the login. */
@Serializable
data object ManagerSignUpKey : NavKey

/**
 * The email code of the sign-up [signUpId]. The key holds what the code
 * needs, so the screen still works if Android ends the process while the
 * manager reads the email.
 */
@Serializable
data class ManagerSignUpCodeKey(val signUpId: String, val email: String) : NavKey {
    /** Leaves the email out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "ManagerSignUpCodeKey(signUpId=$signUpId)"
}

/** The manager's password reset, reached from the login. */
@Serializable
data object PasswordResetKey : NavKey

/**
 * The email code and the new password of a reset. The key holds the address
 * for the same reason.
 *
 * LANDMINE: Navigation 3 identifies an entry by the text of its key, so with
 * the email left out two of these keys in one back stack would share their
 * state. The stack holds one at a time.
 */
@Serializable
data class PasswordResetCodeKey(val email: String) : NavKey {
    /** Leaves the email out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "PasswordResetCodeKey"
}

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
