package app.beverageinventory.account

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.beverageinventory.R
import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.roundedUpToMinutes
import app.beverageinventory.ui.form.FormTitle
import app.beverageinventory.ui.theme.AppTextButton

// What the sign-up, the password reset and the staff invite have in common.

/** The username of a new account. */
@Composable
internal fun UsernameField(username: String, onUsernameChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = username,
        onValueChange = onUsernameChange,
        modifier = modifier.semantics { contentType = ContentType.NewUsername },
        label = { Text(stringResource(R.string.login_username)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Next,
        ),
    )
}

@Composable
internal fun EmailField(
    email: String,
    onEmailChange: (String) -> Unit,
    imeAction: ImeAction,
    modifier: Modifier = Modifier,
    onSubmit: () -> Unit = {},
) {
    OutlinedTextField(
        value = email,
        onValueChange = onEmailChange,
        modifier = modifier.semantics { contentType = ContentType.EmailAddress },
        label = { Text(stringResource(R.string.account_email)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Email,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
    )
}

/** The title of a code step and where the code went, with the address standing out. */
@Composable
internal fun CodeSentHeader(@StringRes sentTo: Int, email: String, modifier: Modifier = Modifier) {
    FormHeader(stringResource(R.string.account_code_title), sentTo, email, modifier)
}

/**
 * The title of a step and the sentence below it, in which [highlighted], the
 * argument of [sentence], stands out in onSurface (DESIGN.md).
 */
@Composable
internal fun FormHeader(title: String, @StringRes sentence: Int, highlighted: String, modifier: Modifier = Modifier) {
    val text = stringResource(sentence, highlighted)
    val start = text.indexOf(highlighted)
    val highlightStyle = SpanStyle(color = MaterialTheme.colorScheme.onSurface)
    FormTitle(title)
    Spacer(Modifier.height(16.dp))
    Text(
        text = buildAnnotatedString {
            append(text)
            addStyle(highlightStyle, start, start + highlighted.length)
        },
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(32.dp))
}

/** What androidx.autofill.HintConstants calls a one-time code sent by email. */
private val EmailCode = ContentType("emailOTPCode")

/**
 * The code from the email: larger and centered, as DESIGN.md sets for a code.
 *
 * LANDMINE: its content type does more than name the code. Compose commits
 * the typed login to the password manager as soon as no field with a content
 * type is on the screen, so without it the form of a sign-up would be offered
 * before its account exists (SavedLoginFlowTest).
 */
@Composable
internal fun CodeField(
    code: String,
    onCodeChange: (String) -> Unit,
    imeAction: ImeAction,
    modifier: Modifier = Modifier,
    onSubmit: () -> Unit = {},
) {
    OutlinedTextField(
        value = code,
        onValueChange = onCodeChange,
        modifier = modifier.semantics { contentType = EmailCode },
        textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center),
        label = { Text(stringResource(R.string.account_code)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
    )
}

/** The ways out of a code step. */
@Composable
internal fun CodeStepExits(onAnotherCode: () -> Unit, onBackToLogin: () -> Unit, modifier: Modifier = Modifier) {
    Spacer(Modifier.height(16.dp))
    AppTextButton(onClick = onAnotherCode, modifier = modifier) {
        Text(stringResource(R.string.account_another_code))
    }
    AppTextButton(onClick = onBackToLogin, modifier = modifier) {
        Text(stringResource(R.string.account_back_to_login))
    }
}

@Composable
internal fun accountErrorText(error: AccountError): String = when (error) {
    AccountError.WrongInstallCode -> stringResource(R.string.account_error_wrong_install_code)
    AccountError.SignUpClosed -> stringResource(R.string.account_error_sign_up_closed)
    is AccountError.Locked -> error.retryAfter?.roundedUpToMinutes()?.let {
        pluralStringResource(R.plurals.login_error_locked_minutes, it.toInt(), it)
    } ?: stringResource(R.string.login_error_locked)
    AccountError.InvalidData -> stringResource(R.string.account_error_invalid_data)
    AccountError.WrongCode -> stringResource(R.string.account_error_wrong_code)
    AccountError.ExpiredCode -> stringResource(R.string.account_error_expired_code)
    AccountError.CodeLocked -> stringResource(R.string.account_error_code_locked)
    AccountError.RefusedResetCode -> stringResource(R.string.account_error_refused_reset_code)
    AccountError.RefusedInviteCode -> stringResource(R.string.account_error_refused_invite_code)
    AccountError.UsernameTaken -> stringResource(R.string.account_error_username_taken)
    AccountError.EmailTaken -> stringResource(R.string.account_error_email_taken)
    AccountError.AccountTaken -> stringResource(R.string.account_error_account_taken)
    AccountError.InviteEmailsUsedUp -> stringResource(R.string.account_error_invite_emails_used_up)
    AccountError.NoConnection -> stringResource(R.string.account_error_no_connection)
    AccountError.Failed -> stringResource(R.string.account_error_failed)
}
