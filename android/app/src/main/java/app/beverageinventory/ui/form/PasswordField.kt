package app.beverageinventory.ui.form

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType

/**
 * A password as the last field of a form: the keyboard action submits.
 * [contentType] tells a password manager whether to fill an existing password
 * or to offer to save a new one. A [locked] field keeps its text while the form
 * is sent: a password manager saves what the field shows, which must be the
 * password the server accepted.
 */
@Composable
fun PasswordField(
    password: String,
    onPasswordChange: (String) -> Unit,
    label: String,
    onSubmit: () -> Unit,
    contentType: ContentType,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    hint: String? = null,
) {
    // The field keeps its own text state (the secure field needs one) and
    // sends each change up, so the ViewModel still decides.
    // LANDMINE: plain remember, not rememberTextFieldState: that one is
    // saveable and would put the password in the saved instance state.
    val typed = remember { TextFieldState(password) }
    val currentPassword by rememberUpdatedState(password)
    val currentOnPasswordChange by rememberUpdatedState(onPasswordChange)
    LaunchedEffect(typed) {
        snapshotFlow { typed.text.toString() }.collect { if (it != currentPassword) currentOnPasswordChange(it) }
    }
    OutlinedSecureTextField(
        state = typed,
        // LANDMINE: the secure field marks its node as a password but
        // still gives accessibility services (screen readers, UiAutomator,
        // any app with such a service) the typed text as EditableText
        // (Compose 1.13). A View EditText gives them the masked text, so
        // this outer modifier, applied last, replaces it with one bullet
        // per character. Autofill reads InputText, which keeps the raw
        // text. Drop this only when LoginScreenAccessibilityTest passes
        // without it.
        modifier = modifier.semantics {
            editableText = AnnotatedString(masked(typed.text))
            this.contentType = contentType
        },
        label = { Text(label) },
        inputTransformation = if (locked) KeepText else null,
        supportingText = hint?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        // The last keystroke may not have reached the state yet: send it
        // first, and let the ViewModel decide whether to submit.
        onKeyboardAction = {
            currentOnPasswordChange(typed.text.toString())
            onSubmit()
        },
    )
}

private val KeepText = InputTransformation { revertAllChanges() }

/** The password as a View EditText shows it: one bullet per character. */
private fun masked(password: CharSequence): String = PASSWORD_MASK.toString().repeat(password.length)

private const val PASSWORD_MASK = '\u2022'
