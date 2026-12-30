package app.beverageinventory

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.autofill.AutofillManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.core.graphics.drawable.toDrawable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import app.beverageinventory.account.InviteRoute
import app.beverageinventory.account.PasswordResetCodeRoute
import app.beverageinventory.account.PasswordResetRoute
import app.beverageinventory.account.SignUpAccount
import app.beverageinventory.account.SignUpCodeRoute
import app.beverageinventory.account.SignUpRoute
import app.beverageinventory.data.settings.ThemeMode
import app.beverageinventory.login.LoginRoute
import app.beverageinventory.navigation.AppNavDisplay
import app.beverageinventory.navigation.InviteKey
import app.beverageinventory.navigation.LoginKey
import app.beverageinventory.navigation.ManagerSignUpCodeKey
import app.beverageinventory.navigation.ManagerSignUpKey
import app.beverageinventory.navigation.PasswordResetCodeKey
import app.beverageinventory.navigation.PasswordResetKey
import app.beverageinventory.navigation.StaffSignUpCodeKey
import app.beverageinventory.navigation.rememberSignedOutBackStack
import app.beverageinventory.session.AppUiState
import app.beverageinventory.session.SessionViewModel
import app.beverageinventory.settings.ThemeViewModel
import app.beverageinventory.shell.SignedInRoute
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import app.beverageinventory.ui.theme.DarkColorScheme
import app.beverageinventory.ui.theme.LightColorScheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Before the window shows; styleWindow() then gives it the theme in use.
        enableEdgeToEdge()
        setContent {
            val themeViewModel: ThemeViewModel = hiltViewModel()
            val theme by themeViewModel.uiState.collectAsStateWithLifecycle()
            // From API 31 on, "the system" is already the mode of the app (AppNightMode).
            val darkTheme = when (theme.mode) {
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
                ThemeMode.System, null -> isSystemInDarkTheme()
            }
            DisposableEffect(darkTheme) {
                styleWindow(darkTheme)
                onDispose {}
            }
            BeverageInventoryTheme(darkTheme = darkTheme) {
                val sessionViewModel: SessionViewModel = hiltViewModel()
                val state by sessionViewModel.uiState.collectAsStateWithLifecycle()
                // Before API 31 the app would open in the mode of the system and
                // change a moment later, so it waits for the setting too.
                BeverageInventoryApp(if (theme.mode == null) AppUiState.Loading else state)
            }
        }
    }

    /**
     * Android offers to save the login typed on the screen when its activity
     * finishes. A login that succeeded was offered already, so what is left was
     * never accepted.
     */
    override fun finish() {
        cancelAutofill()
        super.finish()
    }

    /**
     * A new activity takes over, when the phone turns for example. Compose
     * would take the end of this one for an accepted form (see the LANDMINE in
     * SignedOutApp) and offer a login that no one accepted yet.
     *
     * LANDMINE: onDestroy is too late, Compose has already offered it by then.
     */
    override fun onStop() {
        if (isChangingConfigurations) cancelAutofill()
        super.onStop()
    }

    private fun cancelAutofill() {
        getSystemService(AutofillManager::class.java)?.cancel()
    }

    /**
     * Draws the app behind transparent system bars, with the bar icons and the
     * window background of the theme in use and not of the system. Before API
     * 31 nothing else gives the chosen mode to the window.
     */
    private fun styleWindow(darkTheme: Boolean) {
        val background = (if (darkTheme) DarkColorScheme else LightColorScheme).background
        window.setBackgroundDrawable(background.toArgb().toDrawable())
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
            navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { darkTheme },
        )
        // The tab bar draws behind the navigation bar; enableEdgeToEdge() would
        // put a translucent scrim of the system over it (edge-to-edge skill).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
    }

    private companion object {
        /** The defaults of enableEdgeToEdge(), which are private there. Only API 26 to 28 show them. */
        val LIGHT_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)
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
    //
    // LANDMINE: Compose offers what was typed to the password manager by itself,
    // once the last field with a content type leaves the screen. After a login or
    // a new account that is the moment to do it, so nothing here commits. A form
    // left any other way must be cancelled (SavedLoginFlowTest). The way from a
    // sign-up to its email code and back cancels nothing: the account is the same.
    val autofill = LocalAutofillManager.current
    fun openFromLogin(key: NavKey): () -> Unit = {
        if (backStack.lastOrNull() == LoginKey) {
            autofill?.cancel()
            backStack.add(key)
        }
    }
    val back: () -> Unit = {
        backStack.removeLastOrNull()
        if (backStack.lastOrNull() == LoginKey) autofill?.cancel()
    }
    fun leave(key: NavKey): () -> Unit = { if (backStack.lastOrNull() == key) back() }
    val backToLogin: () -> Unit = {
        autofill?.cancel()
        while (backStack.size > 1) backStack.removeLastOrNull()
    }
    AppNavDisplay(
        backStack = backStack,
        onBack = back,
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
                    account = SignUpAccount.Manager,
                    email = key.email,
                    onAnotherCode = leave(key),
                    onBackToLogin = backToLogin,
                )
            }
            entry<PasswordResetKey> { key ->
                PasswordResetRoute(
                    onCodeSent = {
                        // The address is not the username: a password manager
                        // must not save the new password under it.
                        autofill?.cancel()
                        backStack.add(PasswordResetCodeKey(it))
                    },
                    onBack = leave(key),
                )
            }
            entry<PasswordResetCodeKey> { key ->
                PasswordResetCodeRoute(email = key.email, onAnotherCode = leave(key), onBackToLogin = backToLogin)
            }
            entry<InviteKey> { key ->
                InviteRoute(
                    onCodeSent = { backStack.add(StaffSignUpCodeKey(it.signUpId, it.email)) },
                    onBack = leave(key),
                )
            }
            entry<StaffSignUpCodeKey> { key ->
                SignUpCodeRoute(
                    signUpId = key.signUpId,
                    account = SignUpAccount.Staff,
                    email = key.email,
                    onAnotherCode = leave(key),
                    onBackToLogin = backToLogin,
                )
            }
        },
        modifier = modifier,
    )
}
