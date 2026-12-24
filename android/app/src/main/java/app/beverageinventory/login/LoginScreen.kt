package app.beverageinventory.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.ui.theme.AppButton
import app.beverageinventory.ui.theme.AppTextButton

/** The login screen, connected to its ViewModel. */
@Composable
fun LoginRoute(
    onCreateManagerAccount: () -> Unit,
    onHaveInvite: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LoginScreen(
        state = state,
        onUsernameChange = viewModel::onUsernameChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::onSubmit,
        onCreateManagerAccount = onCreateManagerAccount,
        onHaveInvite = onHaveInvite,
        modifier = modifier,
    )
}

/**
 * The same login screen for everyone: the role decides what comes after it.
 * One centered column, a field per line and the main action below at the
 * same width, no app bar (DESIGN.md).
 */
@Composable
fun LoginScreen(
    state: LoginUiState,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCreateManagerAccount: () -> Unit,
    onHaveInvite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The password field keeps its own text state (the secure field needs
    // one) and sends each change up, so the ViewModel still decides.
    // LANDMINE: plain remember, not rememberTextFieldState: that one is
    // saveable and would put the password in the saved instance state.
    val password = remember { TextFieldState(state.password) }
    val currentPassword by rememberUpdatedState(state.password)
    val currentOnPasswordChange by rememberUpdatedState(onPasswordChange)
    LaunchedEffect(password) {
        snapshotFlow { password.text.toString() }.collect { if (it != currentPassword) currentOnPasswordChange(it) }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            // The keyboard shrinks the scrolling area, so the main action can
            // always be scrolled above it (edge-to-edge skill, IME section).
            .fitInside(WindowInsetsRulers.Ime.current)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val fieldModifier = Modifier.fillMaxWidth().widthIn(max = FORM_MAX_WIDTH)
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(
            value = state.username,
            onValueChange = onUsernameChange,
            modifier = fieldModifier,
            label = { Text(stringResource(R.string.login_username)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
            ),
        )
        Spacer(Modifier.height(16.dp))
        OutlinedSecureTextField(
            state = password,
            // LANDMINE: the secure field marks its node as a password but
            // still gives accessibility services (screen readers, UiAutomator,
            // any app with such a service) the typed text as EditableText
            // (Compose 1.13). A View EditText gives them the masked text, so
            // this outer modifier, applied last, replaces it with one bullet
            // per character. Autofill reads InputText, which keeps the raw
            // text. Drop this only when LoginScreenAccessibilityTest passes
            // without it.
            modifier = fieldModifier.semantics { editableText = AnnotatedString(masked(password.text)) },
            label = { Text(stringResource(R.string.login_password)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            // The last keystroke may not have reached the state yet: send it
            // first, and let the ViewModel decide whether to submit.
            onKeyboardAction = {
                currentOnPasswordChange(password.text.toString())
                onSubmit()
            },
        )
        state.error?.let { error ->
            Spacer(Modifier.height(16.dp))
            Text(
                text = errorText(error),
                modifier = fieldModifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = onSubmit, modifier = fieldModifier, enabled = state.canSubmit) {
            Text(stringResource(R.string.login_submit))
        }
        Spacer(Modifier.height(16.dp))
        AppTextButton(onClick = onCreateManagerAccount, modifier = fieldModifier) {
            Text(stringResource(R.string.login_create_manager_account))
        }
        AppTextButton(onClick = onHaveInvite, modifier = fieldModifier) {
            Text(stringResource(R.string.login_have_invite))
        }
    }
}

@Composable
private fun errorText(error: LoginError): String = when (error) {
    LoginError.WrongCredentials -> stringResource(R.string.login_error_wrong_credentials)
    is LoginError.Locked -> error.minutes?.let {
        pluralStringResource(R.plurals.login_error_locked_minutes, it.toInt(), it)
    } ?: stringResource(R.string.login_error_locked)
    LoginError.NoConnection -> stringResource(R.string.login_error_no_connection)
    LoginError.Failed -> stringResource(R.string.login_error_failed)
}

/** The password as a View EditText shows it: one bullet per character. */
private fun masked(password: CharSequence): String = PASSWORD_MASK.toString().repeat(password.length)

private const val PASSWORD_MASK = '\u2022'

/** Keeps the form a readable width on a tablet or in landscape. */
private val FORM_MAX_WIDTH = 480.dp
