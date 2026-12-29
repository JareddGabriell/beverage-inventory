package app.beverageinventory.order

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.beverageinventory.R
import app.beverageinventory.history.Status
import app.beverageinventory.ui.form.FormError
import app.beverageinventory.ui.theme.AppButton
import app.beverageinventory.ui.theme.AppOutlinedButton
import app.beverageinventory.ui.theme.AppTextButton

/** The review of the order: for each supplier, its message and the buttons that send and copy it. */
@Composable
internal fun OrderReview(messages: List<SupplierMessage>, withdrawn: List<String>, actions: OrderActions) {
    if (messages.isEmpty()) {
        Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
            Text(
                text = stringResource(R.string.order_gone),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            WithdrawnSuppliers(withdrawn)
        }
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            // The keyboard shrinks the list, which then scrolls the message
            // above it (edge-to-edge skill, IME section).
            .fitInside(WindowInsetsRulers.Ime.current),
    ) {
        if (withdrawn.isNotEmpty()) {
            item(key = "withdrawn") {
                Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    WithdrawnSuppliers(withdrawn)
                }
                HorizontalDivider()
            }
        }
        items(messages, key = { it.supplierId.toString() }) { message ->
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)) {
                SupplierHeader(message)
                MessageField(message, onChange = { actions.onMessageChange(message.supplierId, it) })
                Notices(message, onRebuild = { actions.onRebuildMessage(message.supplierId) })
                AppButton(
                    onClick = { actions.onSend(message.supplierId) },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    enabled = message.canSend,
                ) {
                    Text(stringResource(R.string.order_send))
                }
                AppOutlinedButton(
                    onClick = { actions.onCopy(message.supplierId) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    enabled = message.canSend,
                ) {
                    Text(stringResource(R.string.order_copy))
                }
            }
            HorizontalDivider()
        }
    }
}

/** The suppliers that have an order in WhatsApp and nothing in this one any more: they have no message to say it. */
@Composable
internal fun WithdrawnSuppliers(names: List<String>) {
    names.forEach { FormError(stringResource(R.string.order_withdrawn, it)) }
}

@Composable
private fun SupplierHeader(message: SupplierMessage) {
    Text(
        text = message.supplier,
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
    Text(
        text = message.whatsapp ?: stringResource(R.string.order_no_number),
        modifier = Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (message.opened) {
        Spacer(Modifier.height(8.dp))
        Status(R.drawable.ic_check, stringResource(R.string.order_opened), MaterialTheme.colorScheme.primary)
    }
    if (message.changed) FormError(stringResource(R.string.order_changed))
}

@Composable
private fun MessageField(message: SupplierMessage, onChange: (String) -> Unit) {
    // LANDMINE: not the String overload, which leaves the cursor where it was
    // when a change of the order builds the message again. What is typed next
    // would land in the middle of it.
    var typed by remember { mutableStateOf(TextFieldValue()) }
    val shown = if (typed.text == message.text) typed else TextFieldValue(message.text, TextRange(message.text.length))
    OutlinedTextField(
        value = shown,
        onValueChange = {
            typed = it
            if (it.text != message.text) onChange(it.text)
        },
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        label = { Text(stringResource(R.string.order_message)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
}

@Composable
private fun Notices(message: SupplierMessage, onRebuild: () -> Unit) {
    if (message.outdated) {
        FormError(stringResource(R.string.order_outdated))
        AppTextButton(
            onClick = onRebuild,
            // The padding inside a text button is 12dp: its text lines up with the notice.
            modifier = Modifier.offset(x = (-12).dp),
        ) {
            Text(stringResource(R.string.order_rebuild))
        }
    }
    if (message.cannotOpen) FormError(stringResource(R.string.order_cannot_open))
}
