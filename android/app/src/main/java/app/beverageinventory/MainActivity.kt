package app.beverageinventory

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import app.beverageinventory.account.PasswordResetCodeRoute
import app.beverageinventory.account.PasswordResetRoute
import app.beverageinventory.account.SignUpCodeRoute
import app.beverageinventory.account.SignUpRoute
import app.beverageinventory.login.LoginRoute
import app.beverageinventory.navigation.AppNavDisplay
import app.beverageinventory.navigation.InviteKey
import app.beverageinventory.navigation.LoginKey
import app.beverageinventory.navigation.ManagerSignUpCodeKey
import app.beverageinventory.navigation.ManagerSignUpKey
import app.beverageinventory.navigation.PasswordResetCodeKey
import app.beverageinventory.navigation.PasswordResetKey
import app.beverageinventory.navigation.rememberSignedOutBackStack
import app.beverageinventory.placeholder.ComingSoonScreen
import app.beverageinventory.session.AppUiState
import app.beverageinventory.session.SessionViewModel
import app.beverageinventory.shell.SignedInRoute
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The tab bar draws behind the navigation bar; enableEdgeToEdge() would
        // put a translucent scrim of the system over it (edge-to-edge skill).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        setContent {
            BeverageInventoryTheme {
                val sessionViewModel: SessionViewModel = hiltViewModel()
                val state by sessionViewModel.uiState.collectAsStateWithLifecycle()
                BeverageInventoryApp(state)
            }
        }
    }
}

/** The root of the UI, inside the theme the caller applies: the login while signed out, the app once signed in. */
@Composable
fun BeverageInventoryApp(state: AppUiState) {
    if (state is AppUiState.SignedIn) {
        // On a shared phone, nothing of one user may reach the next. The key
        // keeps the screens that Android saved for one from being restored for
        // another, and the owner clears the ViewModels when the session ends.
        key(state.userId) {
            CompositionLocalProvider(LocalViewModelStoreOwner provides rememberViewModelStoreOwner()) {
                SignedInRoute(state)
            }
        }
        return
    }
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        // The Scaffold pads for the system bars; consuming them lets a screen
        // add the IME insets without counting the navigation bar twice.
        val modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
        if (state == AppUiState.SignedOut) SignedOutApp(modifier)
    }
}

@Composable
private fun SignedOutApp(modifier: Modifier) {
    val backStack = rememberSignedOutBackStack()
    // LANDMINE: a leaving screen can still be tapped during its exit animation.
    // Without the checks on the top of the stack, a double tap opens a screen
    // twice, or pops the login too, and NavDisplay crashes on an empty stack.
    fun openFromLogin(key: NavKey): () -> Unit = { if (backStack.lastOrNull() == LoginKey) backStack.add(key) }
    fun leave(key: NavKey): () -> Unit = { if (backStack.lastOrNull() == key) backStack.removeLastOrNull() }
    val backToLogin: () -> Unit = { while (backStack.size > 1) backStack.removeLastOrNull() }
    AppNavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryProvider = entryProvider {
            entry<LoginKey> {
                LoginRoute(
                    onForgotPassword = openFromLogin(PasswordResetKey),
                    onCreateManagerAccount = openFromLogin(ManagerSignUpKey),
                    onHaveInvite = openFromLogin(InviteKey),
                )
            }
            entry<ManagerSignUpKey> { key ->
                SignUpRoute(
                    onCodeSent = { backStack.add(ManagerSignUpCodeKey(it.signUpId, it.email)) },
                    onBack = leave(key),
                )
            }
            entry<ManagerSignUpCodeKey> { key ->
                SignUpCodeRoute(
                    signUpId = key.signUpId,
                    email = key.email,
                    onAnotherCode = leave(key),
                    onBackToLogin = backToLogin,
                )
            }
            entry<PasswordResetKey> { key ->
                PasswordResetRoute(onCodeSent = { backStack.add(PasswordResetCodeKey(it)) }, onBack = leave(key))
            }
            entry<PasswordResetCodeKey> { key ->
                PasswordResetCodeRoute(email = key.email, onAnotherCode = leave(key), onBackToLogin = backToLogin)
            }
            entry<InviteKey> { key ->
                ComingSoonScreen(title = stringResource(R.string.login_have_invite), onBack = leave(key))
            }
        },
        modifier = modifier,
    )
}
