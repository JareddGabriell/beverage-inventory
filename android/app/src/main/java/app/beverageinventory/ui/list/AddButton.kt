package app.beverageinventory.ui.list

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.beverageinventory.R

/** The button of a list the manager adds to, over its bottom end (DESIGN.md). */
@Composable
fun AddButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ExtendedFloatingActionButton(onClick = onClick, modifier = modifier.padding(16.dp)) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null)
        Text(text, modifier = Modifier.padding(start = 12.dp))
    }
}

/** The add button (56dp) and its margins, so the last item scrolls clear of it. */
val ADD_BUTTON_SPACE = 88.dp
