package app.beverageinventory.account

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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

/** The account step of the manager sign-up, connected to its ViewModel. */
@Composable
fun SignUpRoute(
    onCodeSent: (SentSignUpCode) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SignUpViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnCodeSent by rememberUpdatedState(onCodeSent)
    LaunchedEffect(state.sentCode) {
        state.sentCode?.let {
            currentOnCodeSent(it)
            viewModel.onCodeScreenOpened()
        }
    }
    SignUpScreen(
        state = state,
        onInstallCodeChange = viewModel::onInstallCodeChange,
        onNameChange = viewModel::onNameChange,
        onEmailChange = viewModel::onEmailChange,
        onUsernameChange = viewModel::onUsernameChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::onSubmit,
        onBack = onBack,
        modifier = modifier,
    )
}

/** The account of the manager-to-be, with the install code that proves who installed the server. */
@Composable
fun SignUpScreen(
    state: SignUpUiState,
    onInstallCodeChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FormColumn(modifier) { fieldModifier ->
        FormTitle(stringResource(R.string.login_create_manager_account))
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(
            value = state.installCode,
            onValueChange = onInstallCodeChange,
            modifier = fieldModifier,
            label = { Text(stringResource(R.string.sign_up_install_code)) },
            supportingText = { Text(stringResource(R.string.sign_up_install_code_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
            ),
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = state.name,
            onValueChange = onNameChange,
            modifier = fieldModifier,
            label = { Text(stringResource(R.string.account_name)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
        )
        Spacer(Modifier.height(16.dp))
        EmailField(state.email, onEmailChange, ImeAction.Next, fieldModifier)
        Spacer(Modifier.height(16.dp))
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
        PasswordField(
            password = state.password,
            onPasswordChange = onPasswordChange,
            label = stringResource(R.string.login_password),
            onSubmit = onSubmit,
            modifier = fieldModifier,
            hint = stringResource(R.string.account_password_hint),
        )
        FormError(state.error?.let { accountErrorText(it) }, fieldModifier)
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = onSubmit, modifier = fieldModifier, enabled = state.canSubmit) {
            Text(stringResource(R.string.account_continue))
        }
        Spacer(Modifier.height(16.dp))
        AppTextButton(onClick = onBack, modifier = fieldModifier) { Text(stringResource(R.string.back)) }
    }
}

/** The email code step of the manager sign-up, connected to its ViewModel. */
@Composable
fun SignUpCodeRoute(
    signUpId: String,
    email: String,
    onAnotherCode: () -> Unit,
    onBackToLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SignUpCodeViewModel =
        hiltViewModel<SignUpCodeViewModel, SignUpCodeViewModel.Factory> { it.create(signUpId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SignUpCodeScreen(
        state = state,
        email = email,
        onCodeChange = viewModel::onCodeChange,
        onSubmit = viewModel::onSubmit,
        onAnotherCode = onAnotherCode,
        onBackToLogin = onBackToLogin,
        modifier = modifier,
    )
}

/** The code sent to the manager's email. The right one creates the account and signs in. */
@Composable
fun SignUpCodeScreen(
    state: SignUpCodeUiState,
    email: String,
    onCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onAnotherCode: () -> Unit,
    onBackToLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FormColumn(modifier) { fieldModifier ->
        CodeSentHeader(R.string.sign_up_code_sent, email, fieldModifier)
        CodeField(state.code, onCodeChange, ImeAction.Done, fieldModifier, onSubmit)
        FormError(state.error?.let { accountErrorText(it) }, fieldModifier)
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = onSubmit, modifier = fieldModifier, enabled = state.canSubmit) {
            Text(stringResource(R.string.sign_up_confirm))
        }
        CodeStepExits(onAnotherCode, onBackToLogin, fieldModifier)
    }
}
