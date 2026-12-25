package app.beverageinventory.ui.theme

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The buttons of the app: 48dp tall with 4dp corners (`extraSmall`), as
 * decided in DESIGN.md (#53). Screens use these and never a material3 button
 * directly.
 *
 * LANDMINE: material3 buttons do not read their shape from a slot of the
 * theme's Shapes (ButtonDefaults.shape is always fully rounded), so the
 * decision cannot live in Theme.kt. A new kind of button (FilledTonalButton)
 * gets its wrapper here when a screen first needs it.
 */
object AppButtonDefaults {
    val MinHeight = 48.dp
}

/** The main action of a screen. */
@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = AppButtonDefaults.MinHeight),
        enabled = enabled,
        shape = MaterialTheme.shapes.extraSmall,
        content = content,
    )
}

/** A secondary action next to a field or to the main action. */
@Composable
fun AppOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = AppButtonDefaults.MinHeight),
        enabled = enabled,
        shape = MaterialTheme.shapes.extraSmall,
        content = content,
    )
}

/** A low-emphasis action, below a form. */
@Composable
fun AppTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = AppButtonDefaults.MinHeight),
        enabled = enabled,
        shape = MaterialTheme.shapes.extraSmall,
        content = content,
    )
}
