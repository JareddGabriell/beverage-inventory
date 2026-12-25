package app.beverageinventory.ui.form

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The layout of the forms: one column, a field per line and the main action
 * below at the same width (DESIGN.md). It is centered on the screens before
 * the login, which have no app bar, and starts at the top under one.
 * [content] gives every field and button the modifier it receives.
 */
@Composable
fun FormColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Center,
    content: @Composable ColumnScope.(fieldModifier: Modifier) -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            // The keyboard shrinks the scrolling area, so the main action can
            // always be scrolled above it (edge-to-edge skill, IME section).
            .fitInside(WindowInsetsRulers.Ime.current)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = verticalArrangement,
    ) {
        content(Modifier.widthIn(max = FORM_MAX_WIDTH).fillMaxWidth())
    }
}

@Composable
fun FormTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )
}

/** Why the last attempt failed, above the main action. Nothing while [text] is null. */
@Composable
fun FormError(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    Spacer(Modifier.height(16.dp))
    Text(
        text = text,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

/** Keeps the form a readable width on a tablet or in landscape. */
private val FORM_MAX_WIDTH = 480.dp
