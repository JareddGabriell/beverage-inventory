package app.beverageinventory.account

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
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

/** The email step of the password reset, connected to its ViewModel. */
@Composable
fun PasswordResetRoute(
    onCodeSent: (email: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PasswordResetViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnCodeSent by rememberUpdatedState(onCodeSent)
    LaunchedEffect(state.codeSentTo) {
        state.codeSentTo?.let {
            currentOnCodeSent(it)
            viewModel.onCodeScreenOpened()
        }
    }
    PasswordResetScreen(
        state = state,
        onEmailChange = viewModel::onEmailChange,
        onSubmit = viewModel::onSubmit,
        onBack = onBack,
        modifier = modifier,
    )
}

/** The address to send the code to. An invite from the manager is the other way, for the staff. */
@Composable
fun PasswordResetScreen(
    state: PasswordResetUiState,
    onEmailChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FormColumn(modifier) { fieldModifier ->
        FormTitle(stringResource(R.string.password_reset_title))
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.password_reset_intro),
            modifier = fieldModifier,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        EmailField(state.email, onEmailChange, ImeAction.Done, fieldModifier, onSubmit)
        FormError(state.error?.let { accountErrorText(it) }, fieldModifier)
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = onSubmit, modifier = fieldModifier, enabled = state.canSubmit) {
            Text(stringResource(R.string.account_continue))
        }
        Spacer(Modifier.height(16.dp))
        AppTextButton(onClick = onBack, modifier = fieldModifier) { Text(stringResource(R.string.back)) }
    }
}

/** The code and new password step of the reset, connected to its ViewModel. */
@Composable
fun PasswordResetCodeRoute(
    email: String,
    onAnotherCode: () -> Unit,
    onBackToLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PasswordResetCodeViewModel =
        hiltViewModel<PasswordResetCodeViewModel, PasswordResetCodeViewModel.Factory> { it.create(email) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PasswordResetCodeScreen(
        state = state,
        email = email,
        onCodeChange = viewModel::onCodeChange,
        onNewPasswordChange = viewModel::onNewPasswordChange,
        onSubmit = viewModel::onSubmit,
        onAnotherCode = onAnotherCode,
        onBackToLogin = onBackToLogin,
        modifier = modifier,
    )
}

/**
 * The code and the new password. The server answers the same for every
 * address, so the text does not say that a code was sent.
 */
@Composable
fun PasswordResetCodeScreen(
    state: PasswordResetCodeUiState,
    email: String,
    onCodeChange: (String) -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onAnotherCode: () -> Unit,
    onBackToLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FormColumn(modifier) { fieldModifier ->
        CodeSentHeader(R.string.password_reset_code_sent, email, fieldModifier)
        CodeField(state.code, onCodeChange, ImeAction.Next, fieldModifier)
        Spacer(Modifier.height(16.dp))
        PasswordField(
            password = state.newPassword,
            onPasswordChange = onNewPasswordChange,
            label = stringResource(R.string.password_reset_new_password),
            onSubmit = onSubmit,
            contentType = ContentType.NewPassword,
            modifier = fieldModifier,
            locked = state.submitting,
            hint = stringResource(R.string.account_password_hint),
        )
        FormError(state.error?.let { accountErrorText(it) }, fieldModifier)
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = onSubmit, modifier = fieldModifier, enabled = state.canSubmit) {
            Text(stringResource(R.string.password_reset_confirm))
        }
        CodeStepExits(onAnotherCode, onBackToLogin, fieldModifier)
    }
}
