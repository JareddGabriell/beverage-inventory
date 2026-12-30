package app.beverageinventory.count

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.domain.PackageType
import app.beverageinventory.ui.form.DiscardDialog
import app.beverageinventory.ui.form.FormError
import app.beverageinventory.ui.theme.AppButton
import app.beverageinventory.ui.theme.AppButtonDefaults
import app.beverageinventory.ui.theme.AppOutlinedButton
import app.beverageinventory.ui.theme.AppTextButton
import java.util.UUID

/** What the user does in a count. */
class CountActions(
    val onUnitsChange: (UUID, String) -> Unit = { _, _ -> },
    val onAddPackage: (UUID) -> Unit = {},
    val onAddNote: (UUID) -> Unit = {},
    val onNoteChange: (UUID, String) -> Unit = { _, _ -> },
    val onSearchChange: (String) -> Unit = {},
    val onScrolled: () -> Unit = {},
    val onFinalize: () -> Unit = {},
    val onConfirmIncomplete: () -> Unit = {},
    val onDismissIncomplete: () -> Unit = {},
    val onAskDiscard: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onKeepDraft: () -> Unit = {},
)

/** The Contar tab, connected to its ViewModel. The draft stays in Room, so leaving loses nothing and asks nothing. */
@Composable
fun CountRoute(viewModel: CountViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CountScreen(
        state = state,
        actions = CountActions(
            onUnitsChange = viewModel::onUnitsChange,
            onAddPackage = viewModel::onAddPackage,
            onAddNote = viewModel::onAddNote,
            onNoteChange = viewModel::onNoteChange,
            onSearchChange = viewModel::onSearchChange,
            onScrolled = viewModel::onScrolled,
            onFinalize = viewModel::onFinalize,
            onConfirmIncomplete = viewModel::onConfirmIncomplete,
            onDismissIncomplete = viewModel::onDismissIncomplete,
            onAskDiscard = viewModel::onAskDiscard,
            onDiscard = viewModel::onDiscard,
            onKeepDraft = viewModel::onKeepDraft,
        ),
    )
}

/** The search over the products it finds, each with its last count and the fields of the new one, then the button that ends the count. */
@Composable
fun CountScreen(state: CountUiState, actions: CountActions) {
    if (!state.loaded) return
    if (state.items.isEmpty()) {
        Message(stringResource(R.string.count_no_products))
        return
    }
    val list = rememberLazyListState()
    // With the keyboard open, a phone on its side has room for one field only.
    val searchScrolls = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < COMPACT_HEIGHT
    val focus = LocalFocusManager.current
    LaunchedEffect(state.reveal, state.startOver) {
        val product = state.shown.indexOfFirst { it.productId == state.reveal }
        val index = when {
            product >= 0 -> if (searchScrolls) product + 1 else product
            state.startOver -> 0
            else -> return@LaunchedEffect
        }
        // Otherwise the keyboard would go on typing in the product the list leaves.
        focus.clearFocus()
        list.scrollToItem(index)
        actions.onScrolled()
    }
    val search: @Composable () -> Unit = {
        SearchField(
            search = state.search,
            onChange = {
                // Otherwise the list stays where it was, and the first result may be above it.
                list.requestScrollToItem(0)
                actions.onSearchChange(it)
            },
        )
        DraftStatus(state, actions.onAskDiscard)
        HorizontalDivider()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            // The keyboard shrinks the list, which then scrolls the field being
            // typed in above it (edge-to-edge skill, IME section).
            .fitInside(WindowInsetsRulers.Ime.current),
    ) {
        if (!searchScrolls) search()
        ProductList(state, list, actions, header = search.takeIf { searchScrolls })
    }
    state.leftOut?.let {
        IncompleteCountDialog(it, onConfirm = actions.onConfirmIncomplete, onDismiss = actions.onDismissIncomplete)
    }
    if (state.discarding) DiscardCountDialog(onConfirm = actions.onDiscard, onDismiss = actions.onKeepDraft)
}

@Composable
private fun SearchField(search: String, onChange: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val clear: (@Composable () -> Unit)? = if (search.isEmpty()) {
        null
    } else {
        {
            IconButton(onClick = { onChange("") }) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.count_search_clear))
            }
        }
    }
    OutlinedTextField(
        value = search,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        label = { Text(stringResource(R.string.count_search)) },
        trailingIcon = clear,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The list already follows each letter, so the key only makes room for it.
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
    )
}

/**
 * Whether there is a draft and since when, with its discard. The tab stays
 * open once a count ends, so it also says that the count left the screen.
 *
 * It always shows: a line that appears with the first value typed would move
 * the list under the finger. Only large text on a narrow phone still does.
 */
@Composable
private fun DraftStatus(state: CountUiState, onDiscard: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = AppButtonDefaults.MinHeight).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val room = Modifier.weight(1f).padding(vertical = 4.dp)
        when {
            state.finalized -> Text(
                text = stringResource(R.string.count_finalized),
                modifier = room.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
            )
            state.startedAt == null -> Text(
                text = stringResource(R.string.count_none_in_progress),
                modifier = room.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            else -> {
                Text(
                    text = stringResource(R.string.count_in_progress, state.startedAt),
                    modifier = room,
                    style = MaterialTheme.typography.bodyMedium,
                )
                AppTextButton(onClick = onDiscard, enabled = !state.finalizing) { Text(stringResource(R.string.discard_confirm)) }
            }
        }
    }
}

@Composable
private fun ProductList(
    state: CountUiState,
    list: LazyListState,
    actions: CountActions,
    header: (@Composable () -> Unit)?,
) {
    LazyColumn(modifier = Modifier.fillMaxSize(), state = list) {
        header?.let { item(key = "search") { Column { it() } } }
        if (state.shown.isEmpty()) item(key = "empty") { Message(stringResource(R.string.count_search_empty)) }
        itemsIndexed(state.shown, key = { _, item -> item.productId.toString() }) { index, item ->
            ProductCount(item, isLast = index == state.shown.lastIndex, actions)
            HorizontalDivider()
        }
        // It is about every product, also those the search hides.
        item(key = "finalize") { FinalizeCount(state, actions.onFinalize) }
    }
}

@Composable
private fun Message(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ProductCount(item: CountItem, isLast: Boolean, actions: CountActions) {
    // The text button brings its own space around its text.
    val bottom = if (item.note == null) 4.dp else 16.dp
    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = bottom)) {
        KnownStock(item)
        // The button goes below the field when both do not fit, as on a narrow phone with large text.
        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            UnitsField(
                item = item,
                onChange = { actions.onUnitsChange(item.productId, it) },
                imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
                // The width at which the row breaks: the weight then gives the field all that is left.
                modifier = Modifier.weight(1f).width(UNITS_MIN_WIDTH),
            )
            addPackageText(item.packageType)?.let {
                AppOutlinedButton(
                    onClick = { actions.onAddPackage(item.productId) },
                    // Centers the button on the outline of the field, whose label takes the 8dp above it.
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    Text(stringResource(it, item.unitsPerPackage))
                }
            }
        }
        if (item.note == null) {
            AppTextButton(
                onClick = { actions.onAddNote(item.productId) },
                // The padding inside a text button is 12dp: its text lines up with the name.
                modifier = Modifier.offset(x = (-12).dp),
            ) {
                Text(stringResource(R.string.count_add_note))
            }
        } else {
            OutlinedTextField(
                value = item.note,
                onValueChange = { actions.onNoteChange(item.productId, it) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                label = { Text(stringResource(R.string.count_note)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
    }
}

/** The text of the button that adds one package, or null for a product sold by the unit, which has none. */
@StringRes
private fun addPackageText(type: PackageType): Int? = when (type) {
    PackageType.BOX -> R.string.count_add_box
    PackageType.BUNDLE -> R.string.count_add_bundle
    PackageType.CRATE -> R.string.count_add_crate
    PackageType.UNIT -> null
}

/** What this phone knows of the product: its name, its supplier and its last count. */
@Composable
private fun KnownStock(item: CountItem) {
    Text(text = item.name, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    item.supplier?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val lastCount = item.lastCount?.let { stringResource(R.string.count_last, it.units, it.time) }
    listOfNotNull(item.description, lastCount ?: stringResource(R.string.count_never)).forEach {
        Text(
            text = it,
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UnitsField(item: CountItem, onChange: (String) -> Unit, imeAction: ImeAction, modifier: Modifier) {
    // LANDMINE: not the String overload, which leaves the cursor where it was
    // when the package button changes the text. The next digit would land in
    // the middle: "9", one more package of 6 and "0" would be 105, not 150.
    var typed by remember { mutableStateOf(TextFieldValue()) }
    val shown = if (typed.text == item.units) typed else TextFieldValue(item.units, TextRange(item.units.length))
    // The refusal can come from a button, so a screen reader has to be told.
    val refusal: (@Composable () -> Unit)? = if (item.refused) {
        { Text(stringResource(R.string.count_units_refused), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    } else {
        null
    }
    OutlinedTextField(
        value = shown,
        onValueChange = {
            typed = it
            if (it.text != item.units) onChange(it.text)
        },
        modifier = modifier,
        label = { Text(stringResource(R.string.count_units)) },
        supportingText = refusal,
        isError = item.refused,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
    )
}

/** The refused field can be far up in the list, so the button says that there is one. */
@Composable
private fun FinalizeCount(state: CountUiState, onFinalize: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)) {
        if (state.items.any { it.refused }) {
            FormError(stringResource(R.string.count_refused), Modifier.padding(bottom = 16.dp))
        }
        AppButton(onClick = onFinalize, modifier = Modifier.fillMaxWidth(), enabled = state.canFinalize) {
            Text(stringResource(R.string.count_finalize))
        }
    }
}

/** Asks before a count ends without the [leftOut] products that have no units. */
@Composable
internal fun IncompleteCountDialog(leftOut: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.count_incomplete_title)) },
        text = { Text(pluralStringResource(R.plurals.count_incomplete_message, leftOut, leftOut)) },
        confirmButton = { AppTextButton(onClick = onConfirm) { Text(stringResource(R.string.count_incomplete_confirm)) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Asks before the draft is deleted. */
@Composable
internal fun DiscardCountDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DiscardDialog(
        title = stringResource(R.string.count_discard_title),
        message = stringResource(R.string.count_discard_message),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** Room for the label of the field on one line, with large text too. */
private val UNITS_MIN_WIDTH = 144.dp

/** Below it, the height of a window is compact in Material 3, as on a phone on its side. */
private val COMPACT_HEIGHT = 480.dp
