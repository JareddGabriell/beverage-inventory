package app.beverageinventory.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import java.util.UUID

/** The products that the report [countId] left out, connected to their ViewModel. */
@Composable
fun AddProductRoute(
    countId: UUID,
    onPick: (UUID) -> Unit,
    onFinished: () -> Unit,
    viewModel: AddProductViewModel = hiltViewModel<AddProductViewModel, AddProductViewModel.Factory> { it.create(countId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnFinished by rememberUpdatedState(onFinished)
    LaunchedEffect(state.finished) { if (state.finished) currentOnFinished() }
    AddProductScreen(state, onSearchChange = viewModel::onSearchChange, onPick = onPick)
}

/** The search over the products that the report left out. A tap on one opens its edit. */
@Composable
fun AddProductScreen(state: AddProductUiState, onSearchChange: (String) -> Unit, onPick: (UUID) -> Unit) {
    val products = state.products ?: return
    if (products.isEmpty()) {
        Message(stringResource(R.string.history_add_product_empty))
        return
    }
    val list = rememberLazyListState()
    // The keyboard shrinks the list, so its last product scrolls above it (edge-to-edge skill, IME section).
    LazyColumn(modifier = Modifier.fillMaxSize().fitInside(WindowInsetsRulers.Ime.current), state = list) {
        // It scrolls with the list: a phone on its side has no room for both.
        item(key = "search") {
            SearchField(
                search = state.search,
                onChange = {
                    // Otherwise the list stays where it was, and the first result may be above it.
                    list.requestScrollToItem(0)
                    onSearchChange(it)
                },
            )
        }
        if (state.shown.isEmpty()) item(key = "empty") { Message(stringResource(R.string.count_search_empty)) }
        items(state.shown, key = { it.id.toString() }) { product ->
            val supplier: (@Composable () -> Unit)? = product.supplier?.let { { Text(it) } }
            ListItem(onClick = { onPick(product.id) }, supportingContent = supplier) { Text(product.name) }
            HorizontalDivider()
        }
    }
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
    Column {
        OutlinedTextField(
            value = search,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            label = { Text(stringResource(R.string.count_search)) },
            trailingIcon = clear,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            // The list already follows each letter, so the key only makes room for it.
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )
        HorizontalDivider()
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
