package app.beverageinventory.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The theme uses the color roles of docs/design/DESIGN.md (table "Color
 * roles"), every role, in both schemes, and never the wallpaper colors
 * (Robolectric runs on an API level with dynamic color).
 */
@RunWith(AndroidJUnit4::class)
class ThemeColorsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun lightSchemeMatchesDesignMd() {
        val scheme = compose.captureColorScheme(darkTheme = false)

        assertThat(scheme.rolesAsHex()).isEqualTo(LIGHT)
    }

    @Test
    fun darkSchemeMatchesDesignMd() {
        val scheme = compose.captureColorScheme(darkTheme = true)

        assertThat(scheme.rolesAsHex()).isEqualTo(DARK)
    }

    private fun ColorScheme.rolesAsHex(): Map<String, String> =
        roles().mapValues { (_, color) -> "#%06X".format(color.toArgb() and 0xFFFFFF) }

    private companion object {
        // Copied from docs/design/DESIGN.md. Change it together with that file.
        val LIGHT = mapOf(
            "primary" to "#0D4B34",
            "onPrimary" to "#FFFFFF",
            "primaryContainer" to "#B3EFD6",
            "onPrimaryContainer" to "#002115",
            "inversePrimary" to "#94D1BA",
            "secondary" to "#206F59",
            "onSecondary" to "#FFFFFF",
            "secondaryContainer" to "#4BA48C",
            "onSecondaryContainer" to "#00261A",
            "tertiary" to "#00703F",
            "onTertiary" to "#FFFFFF",
            "tertiaryContainer" to "#B4F0C8",
            "onTertiaryContainer" to "#00210E",
            "background" to "#F7FAF8",
            "onBackground" to "#191C1A",
            "surface" to "#F7FAF8",
            "onSurface" to "#191C1A",
            "surfaceVariant" to "#DFE3E0",
            "onSurfaceVariant" to "#414944",
            "surfaceTint" to "#0D4B34",
            "inverseSurface" to "#2E312F",
            "inverseOnSurface" to "#EEF1EF",
            "error" to "#BA1A1A",
            "onError" to "#FFFFFF",
            "errorContainer" to "#FFDAD6",
            "onErrorContainer" to "#410002",
            "outline" to "#717973",
            "outlineVariant" to "#C2C8C2",
            "scrim" to "#000000",
            "surfaceBright" to "#F7FAF8",
            "surfaceContainer" to "#EBEFEC",
            "surfaceContainerHigh" to "#E5E9E6",
            "surfaceContainerHighest" to "#DFE3E0",
            "surfaceContainerLow" to "#F1F4F2",
            "surfaceContainerLowest" to "#FFFFFF",
            "surfaceDim" to "#D7DBD8",
            "primaryFixed" to "#B3EFD6",
            "primaryFixedDim" to "#94D1BA",
            "onPrimaryFixed" to "#002115",
            "onPrimaryFixedVariant" to "#1E4F3E",
            "secondaryFixed" to "#CBE9DF",
            "secondaryFixedDim" to "#ABCEC2",
            "onSecondaryFixed" to "#062019",
            "onSecondaryFixedVariant" to "#324C44",
            "tertiaryFixed" to "#B4F0C8",
            "tertiaryFixedDim" to "#98D4AD",
            "onTertiaryFixed" to "#00210E",
            "onTertiaryFixedVariant" to "#175131",
        )

        val DARK = mapOf(
            "primary" to "#94D1BA",
            "onPrimary" to "#00382A",
            "primaryContainer" to "#1E4F3E",
            "onPrimaryContainer" to "#B3EFD6",
            "inversePrimary" to "#0D4B34",
            "secondary" to "#ABCEC2",
            "onSecondary" to "#1C352E",
            "secondaryContainer" to "#324C44",
            "onSecondaryContainer" to "#CBE9DF",
            "tertiary" to "#98D4AD",
            "onTertiary" to "#0C3820",
            "tertiaryContainer" to "#175131",
            "onTertiaryContainer" to "#B4F0C8",
            "background" to "#121413",
            "onBackground" to "#E2E3E0",
            "surface" to "#121413",
            "onSurface" to "#E2E3E0",
            "surfaceVariant" to "#333634",
            "onSurfaceVariant" to "#C2C8C2",
            "surfaceTint" to "#94D1BA",
            "inverseSurface" to "#E2E3E0",
            "inverseOnSurface" to "#2E312F",
            "error" to "#FFB4AB",
            "onError" to "#690005",
            "errorContainer" to "#93000A",
            "onErrorContainer" to "#FFDAD6",
            "outline" to "#8C928D",
            "outlineVariant" to "#424845",
            "scrim" to "#000000",
            "surfaceBright" to "#373A38",
            "surfaceContainer" to "#1E201F",
            "surfaceContainerHigh" to "#282B29",
            "surfaceContainerHighest" to "#333634",
            "surfaceContainerLow" to "#1A1C1B",
            "surfaceContainerLowest" to "#0D0F0D",
            "surfaceDim" to "#121413",
            "primaryFixed" to "#B3EFD6",
            "primaryFixedDim" to "#94D1BA",
            "onPrimaryFixed" to "#002115",
            "onPrimaryFixedVariant" to "#1E4F3E",
            "secondaryFixed" to "#CBE9DF",
            "secondaryFixedDim" to "#ABCEC2",
            "onSecondaryFixed" to "#062019",
            "onSecondaryFixedVariant" to "#324C44",
            "tertiaryFixed" to "#B4F0C8",
            "tertiaryFixedDim" to "#98D4AD",
            "onTertiaryFixed" to "#00210E",
            "onTertiaryFixedVariant" to "#175131",
        )
    }
}
