package app.beverageinventory.placeholder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.beverageinventory.R
import app.beverageinventory.ui.theme.AppTextButton

/** Stands in for the content of a screen inside the signed-in app that a later issue builds. */
@Composable
fun ComingSoon(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text = stringResource(R.string.coming_soon), style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Stands in for a screen that a later issue builds: the invite (#55).
 */
@Composable
fun ComingSoonScreen(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(text = stringResource(R.string.coming_soon), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        AppTextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
    }
}
