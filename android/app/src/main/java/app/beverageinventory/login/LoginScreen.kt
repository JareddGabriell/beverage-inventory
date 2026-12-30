package app.beverageinventory.login

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.ui.form.FormColumn
import app.beverageinventory.ui.form.FormError
import app.beverageinventory.ui.form.FormTitle
import app.beverageinventory.ui.form.PasswordField
import app.beverageinventory.ui.theme.AppButton
import app.beverageinventory.ui.theme.AppTextButton

/** The login screen, connected to its ViewModel. */
@Composable
fun LoginRoute(
    onForgotPassword: () -> Unit,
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
        onForgotPassword = onForgotPassword,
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
    onForgotPassword: () -> Unit,
    onCreateManagerAccount: () -> Unit,
    onHaveInvite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FormColumn(modifier) { fieldModifier ->
        FormTitle(stringResource(R.string.app_name))
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(
            value = state.username,
            onValueChange = onUsernameChange,
            modifier = fieldModifier.semantics { contentType = ContentType.Username },
            label = { Text(stringResource(R.string.login_username)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
            ),
        )
        Spacer(Modifier.height(16.dp))
        PasswordField(
            password = state.password,
            onPasswordChange = onPasswordChange,
            label = stringResource(R.string.login_password),
            onSubmit = onSubmit,
            contentType = ContentType.Password,
            modifier = fieldModifier,
            locked = state.submitting,
        )
        FormError(state.error?.let { errorText(it) }, fieldModifier)
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = onSubmit, modifier = fieldModifier, enabled = state.canSubmit) {
            Text(stringResource(R.string.login_submit))
        }
        Spacer(Modifier.height(16.dp))
        AppTextButton(onClick = onForgotPassword, modifier = fieldModifier) {
            Text(stringResource(R.string.login_forgot_password))
        }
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
