package app.beverageinventory.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable

// Keys are @Serializable so rememberNavBackStack can save them.

/** The tab of the suppliers and their products, the first screen once signed in (#63). */
@Serializable
data object SuppliersKey : NavKey

/** The editor of the supplier [supplierId], or of a new one when it is null; for the manager only. */
@Serializable
data class SupplierEditorKey(val supplierId: String?) : NavKey

/** The products of the supplier [supplierId], opened from the supplier list. */
@Serializable
data class SupplierProductsKey(val supplierId: String) : NavKey

/** The editor of the product [productId] of a supplier, or of a new one when it is null; for the manager only. */
@Serializable
data class ProductEditorKey(val supplierId: String, val productId: String?) : NavKey

/** The tab of the stock count, which is of every product (#119). */
@Serializable
data object CountKey : NavKey

/** The tab of the orders, for the manager only: the counts, since an order starts from one (#121). */
@Serializable
data object OrdersKey : NavKey

/** The order from the count [countId], opened from the orders tab. */
@Serializable
data class OrderKey(val countId: String) : NavKey

/** The tab of the count history (#66). */
@Serializable
data object HistoryKey : NavKey

/** The count [countId], opened from the history. */
@Serializable
data class CountDetailKey(val countId: String) : NavKey

/** The edit of the units of the product [productId] in the report [countId], for its author and the manager (#135). */
@Serializable
data class CountEditKey(val countId: String, val productId: String) : NavKey

/** The products that the report [countId] left out, to add one with an edit (#135). */
@Serializable
data class AddProductKey(val countId: String) : NavKey

/** What this device still has to send, opened from the sync indicator (#62). */
@Serializable
data object DeviceQueueKey : NavKey

/** The account of the signed-in user, opened from the avatar panel. */
@Serializable
data object AccountKey : NavKey

/** The theme setting, opened from the account (#69). */
@Serializable
data object ThemeKey : NavKey

/** The staff management, opened from the manager's account (#68). */
@Serializable
data object StaffKey : NavKey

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

/** The email code of the staff sign-up [signUpId], reached from the invite; the key is as [ManagerSignUpCodeKey]. */
@Serializable
data class StaffSignUpCodeKey(val signUpId: String, val email: String) : NavKey {
    /** Leaves the email out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "StaffSignUpCodeKey(signUpId=$signUpId)"
}

/** The password reset by email, reached from the login. */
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
 * process death. Signing in replaces it with [rememberTabNavigation], so
 * back never leads from the app to the login.
 */
@Composable
fun rememberSignedOutBackStack(): NavBackStack<NavKey> = rememberNavBackStack(LoginKey)

/**
 * Shows the top of [backStack]. Each entry gets its own saveable state and its
 * own ViewModelStore, so a ViewModel (hiltViewModel() included) is created
 * when its entry is pushed and cleared when it is popped.
 */
@Composable
fun AppNavDisplay(
    backStack: List<NavKey>,
    onBack: () -> Unit,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    modifier: Modifier = Modifier,
) {
    AppNavDisplay(
        entries = rememberDecoratedNavEntries(backStack, entryDecorators(), entryProvider),
        onBack = onBack,
        modifier = modifier,
    )
}

/** Shows the last of [entries], which already carry the [entryDecorators]. */
@Composable
fun AppNavDisplay(entries: List<NavEntry<NavKey>>, onBack: () -> Unit, modifier: Modifier = Modifier) {
    NavDisplay(entries = entries, modifier = modifier, onBack = onBack)
}

/**
 * What gives each entry its own saveable state and ViewModelStore. One call
 * for each list of entries.
 *
 * LANDMINE: the saveable state decorator must come first, as the Navigation 3
 * guide requires.
 */
@Composable
internal fun entryDecorators(): List<NavEntryDecorator<NavKey>> = listOf(
    rememberSaveableStateHolderNavEntryDecorator(),
    rememberViewModelStoreNavEntryDecorator(),
)
