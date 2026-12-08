package app.beverageinventory

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import app.beverageinventory.ui.theme.BeverageInventoryTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BeverageInventoryTheme {
                BeverageInventoryApp()
            }
        }
    }
}

/** The root of the UI, inside the theme the caller applies. */
@Composable
fun BeverageInventoryApp() {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        StartScreen(modifier = Modifier.padding(innerPadding))
    }
}

/** The first screen. A placeholder until the first feature replaces it. */
@Composable
fun StartScreen(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.app_name),
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
fun StartScreenPreview() {
    BeverageInventoryTheme {
        StartScreen()
    }
}
