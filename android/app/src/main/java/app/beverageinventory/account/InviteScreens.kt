package app.beverageinventory.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.data.session.Invite
import app.beverageinventory.ui.form.FormColumn
import app.beverageinventory.ui.form.FormError
import app.beverageinventory.ui.form.FormTitle
import app.beverageinventory.ui.form.PasswordField
import app.beverageinventory.ui.form.notForAutofill
import app.beverageinventory.ui.theme.AppButton
import app.beverageinventory.ui.theme.AppTextButton

/**
 * "Tenho um convite", connected to its ViewModel. A new staff member goes on to
 * the email code; a new password signs in, and the app root leaves this screen.
 */
@Composable
fun InviteRoute(
    onCodeSent: (SentSignUpCode) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: InviteViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val autofill = LocalAutofillManager.current
    val currentOnCodeSent by rememberUpdatedState(onCodeSent)
    LaunchedEffect(state.sentCode) {
        state.sentCode?.let {
            currentOnCodeSent(it)
            viewModel.onCodeScreenOpened()
        }
    }
    InviteScreen(
        state = state,
        onCodeChange = viewModel::onCodeChange,
        onEmailChange = viewModel::onEmailChange,
        onUsernameChange = viewModel::onUsernameChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::onSubmit,
        onBackToCode = {
            // The typed account is abandoned: no password manager may offer it.
            if (!state.submitting) autofill?.cancel()
            viewModel.onBackToCode()
        },
        onBack = onBack,
        modifier = modifier,
    )
}

/**
 * The invite code, then, as the server says the code is for, the account of a
 * new staff member or the new password of one who forgot it. Back from the
 * second step, the button or the system's, returns to the code.
 */
@Composable
fun InviteScreen(
    state: InviteUiState,
    onCodeChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBackToCode: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val invite = state.invite
    BackHandler(enabled = invite != null, onBack = onBackToCode)
    FormColumn(modifier) { fieldModifier ->
        when (invite) {
            null -> CodeStep(state, onCodeChange, onSubmit, fieldModifier)
            Invite.NewStaff -> NewStaffStep(
                state, onEmailChange, onUsernameChange, onPasswordChange, onSubmit, fieldModifier,
            )
            is Invite.Reset -> ResetStep(invite.username, state, onPasswordChange, onSubmit, fieldModifier)
        }
        FormError(state.error?.let { accountErrorText(it) }, fieldModifier)
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = onSubmit, modifier = fieldModifier, enabled = state.canSubmit) {
            Text(stringResource(mainActionOf(invite)))
        }
        Spacer(Modifier.height(16.dp))
        AppTextButton(onClick = if (invite == null) onBack else onBackToCode, modifier = fieldModifier) {
            Text(stringResource(R.string.back))
        }
    }
}

@Composable
private fun CodeStep(state: InviteUiState, onCodeChange: (String) -> Unit, onSubmit: () -> Unit, fieldModifier: Modifier) {
    FormTitle(stringResource(R.string.login_have_invite))
    Spacer(Modifier.height(16.dp))
    Text(
        text = stringResource(R.string.invite_intro),
        modifier = fieldModifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(32.dp))
    // Larger and centered, as DESIGN.md sets for the code from an email.
    OutlinedTextField(
        value = state.code,
        onValueChange = onCodeChange,
        modifier = fieldModifier.notForAutofill(),
        // The answer of a check is for the code that was sent.
        enabled = !state.submitting,
        textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center),
        label = { Text(stringResource(R.string.invite_code)) },
        singleLine = true,
        visualTransformation = InviteCodeGroups,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
    )
}

@Composable
private fun NewStaffStep(
    state: InviteUiState,
    onEmailChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    fieldModifier: Modifier,
) {
    FormTitle(stringResource(R.string.invite_new_staff_title))
    Spacer(Modifier.height(32.dp))
    EmailField(state.email, onEmailChange, ImeAction.Next, fieldModifier)
    Spacer(Modifier.height(16.dp))
    UsernameField(state.username, onUsernameChange, fieldModifier)
    Spacer(Modifier.height(16.dp))
    PasswordField(
        password = state.password,
        onPasswordChange = onPasswordChange,
        label = stringResource(R.string.login_password),
        onSubmit = onSubmit,
        contentType = ContentType.NewPassword,
        modifier = fieldModifier,
        locked = state.submitting,
        hint = stringResource(R.string.account_password_hint),
    )
}

/** The username stands out: a staff member who forgot the password may have forgotten it too. */
@Composable
private fun ResetStep(
    username: String,
    state: InviteUiState,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    fieldModifier: Modifier,
) {
    FormHeader(stringResource(R.string.password_reset_title), R.string.invite_reset_for, username, fieldModifier)
    PasswordField(
        password = state.password,
        onPasswordChange = onPasswordChange,
        label = stringResource(R.string.password_reset_new_password),
        onSubmit = onSubmit,
        contentType = ContentType.NewPassword,
        modifier = fieldModifier,
        locked = state.submitting,
        hint = stringResource(R.string.account_password_hint),
    )
}

private fun mainActionOf(invite: Invite?): Int = when (invite) {
    null, Invite.NewStaff -> R.string.account_continue
    is Invite.Reset -> R.string.password_reset_confirm
}

/**
 * Shows the code in groups of 4, ABCD-EFGH-IJKL, as the manager sees it; the
 * state keeps only its 12 characters, which is what the server gets.
 */
private object InviteCodeGroups : VisualTransformation {
    private const val GROUP = 4

    override fun filter(text: AnnotatedString): TransformedText {
        val grouped = text.text.chunked(GROUP).joinToString("-")
        return TransformedText(AnnotatedString(grouped), Offsets)
    }

    /** A hyphen follows every whole group that has a character after it. */
    private object Offsets : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int = offset + (offset - 1).coerceAtLeast(0) / GROUP

        override fun transformedToOriginal(offset: Int): Int = offset - offset / (GROUP + 1)
    }
}
