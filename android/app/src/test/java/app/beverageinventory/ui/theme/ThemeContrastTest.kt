package app.beverageinventory.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEmpty
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.math.floor

/**
 * WCAG 2.x AA for the color pairs of docs/design/DESIGN.md, on the real
 * schemes of the theme. A color change that drops a pair below its minimum
 * fails here, with every failing pair and its ratio in the message.
 */
@RunWith(AndroidJUnit4::class)
class ThemeContrastTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun lightSchemeMeetsWcagAa() {
        val scheme = compose.captureColorScheme(darkTheme = false)

        assertThat(pairsBelowMinimum(scheme)).isEmpty()
    }

    @Test
    fun darkSchemeMeetsWcagAa() {
        val scheme = compose.captureColorScheme(darkTheme = true)

        assertThat(pairsBelowMinimum(scheme)).isEmpty()
    }

    private fun pairsBelowMinimum(scheme: ColorScheme): List<String> {
        val roles = scheme.roles()
        return PAIRS.mapNotNull { pair ->
            val ratio = contrastRatio(roles.getValue(pair.foreground), roles.getValue(pair.background))
            if (ratio >= pair.minimum) {
                null
            } else {
                // Truncated, as DESIGN.md shows ratios: a failing ratio is never rounded up.
                "${pair.foreground} on ${pair.background}: %.2f:1, minimum %.1f:1"
                    .format(Locale.ROOT, floor(ratio * 100) / 100, pair.minimum)
            }
        }
    }

    private class ColorPair(val foreground: String, val background: String, val minimum: Double)

    private companion object {
        /** Text and icons (SC 1.4.3). */
        const val TEXT = 4.5

        /** Boundaries of UI components (SC 1.4.11). */
        const val UI = 3.0

        val PAIRS = listOf(
            // Each color with its on* color.
            ColorPair("onPrimary", "primary", TEXT),
            ColorPair("onPrimaryContainer", "primaryContainer", TEXT),
            ColorPair("onSecondary", "secondary", TEXT),
            ColorPair("onSecondaryContainer", "secondaryContainer", TEXT),
            ColorPair("onTertiary", "tertiary", TEXT),
            ColorPair("onTertiaryContainer", "tertiaryContainer", TEXT),
            ColorPair("onError", "error", TEXT),
            ColorPair("onErrorContainer", "errorContainer", TEXT),
            ColorPair("onBackground", "background", TEXT),
            ColorPair("onSurface", "surface", TEXT),
            ColorPair("onSurfaceVariant", "surfaceVariant", TEXT),
            ColorPair("inverseOnSurface", "inverseSurface", TEXT),
            ColorPair("onPrimaryFixed", "primaryFixed", TEXT),
            ColorPair("onPrimaryFixed", "primaryFixedDim", TEXT),
            ColorPair("onPrimaryFixedVariant", "primaryFixed", TEXT),
            ColorPair("onPrimaryFixedVariant", "primaryFixedDim", TEXT),
            ColorPair("onSecondaryFixed", "secondaryFixed", TEXT),
            ColorPair("onSecondaryFixed", "secondaryFixedDim", TEXT),
            ColorPair("onSecondaryFixedVariant", "secondaryFixed", TEXT),
            ColorPair("onSecondaryFixedVariant", "secondaryFixedDim", TEXT),
            ColorPair("onTertiaryFixed", "tertiaryFixed", TEXT),
            ColorPair("onTertiaryFixed", "tertiaryFixedDim", TEXT),
            ColorPair("onTertiaryFixedVariant", "tertiaryFixed", TEXT),
            ColorPair("onTertiaryFixedVariant", "tertiaryFixedDim", TEXT),
            // Surfaces and fields (DESIGN.md, Contrast).
            ColorPair("onSurfaceVariant", "surface", TEXT),
            ColorPair("onSurface", "surfaceContainerLowest", TEXT),
            ColorPair("onSurface", "surfaceContainerLow", TEXT),
            ColorPair("onSurface", "surfaceContainer", TEXT),
            ColorPair("onSurface", "surfaceContainerHigh", TEXT),
            ColorPair("onSurface", "surfaceContainerHighest", TEXT),
            ColorPair("onSurfaceVariant", "surfaceContainerHighest", TEXT),
            ColorPair("onSurfaceVariant", "surfaceContainerLowest", TEXT),
            ColorPair("inversePrimary", "inverseSurface", TEXT),
            ColorPair("primary", "surface", TEXT),
            ColorPair("outline", "surface", UI),
            ColorPair("outline", "surfaceContainerLowest", UI),
            // Accent colors on surfaces (DESIGN.md, Accent colors on surfaces).
            ColorPair("primary", "background", TEXT),
            ColorPair("primary", "surfaceContainerHighest", TEXT),
            ColorPair("secondary", "background", TEXT),
            ColorPair("secondary", "surfaceContainerHighest", TEXT),
            ColorPair("tertiary", "background", TEXT),
            ColorPair("tertiary", "surfaceContainerHighest", TEXT),
            ColorPair("error", "background", TEXT),
            ColorPair("error", "surfaceContainerHighest", TEXT),
        )
    }
}
