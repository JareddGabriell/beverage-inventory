package app.beverageinventory.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.beverageinventory.R

/**
 * Montserrat, bundled in the APK so the app shows it offline from the first
 * launch. One variable font file (wght axis 100 to 900) from google/fonts;
 * origin and license in assets/licenses/montserrat/.
 *
 * LANDMINE: the default of the wght axis is 100 (Thin). Every Font here must
 * set wght to its own weight, or it renders as Thin. Font variations need
 * API 26, the minSdk.
 */
val Montserrat = FontFamily(
    montserrat(FontWeight.W400),
    montserrat(FontWeight.W500),
    montserrat(FontWeight.W600),
)

private fun montserrat(weight: FontWeight) = Font(
    resId = R.font.montserrat_wght,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val M3 = Typography()

private fun TextStyle.inMontserrat() = copy(fontFamily = Montserrat)

/** The M3 type scale (sizes, line heights, weights, tracking) in Montserrat. */
val Typography = Typography(
    displayLarge = M3.displayLarge.inMontserrat(),
    displayMedium = M3.displayMedium.inMontserrat(),
    displaySmall = M3.displaySmall.inMontserrat(),
    headlineLarge = M3.headlineLarge.inMontserrat(),
    headlineMedium = M3.headlineMedium.inMontserrat(),
    headlineSmall = M3.headlineSmall.inMontserrat(),
    titleLarge = M3.titleLarge.inMontserrat(),
    titleMedium = M3.titleMedium.inMontserrat(),
    titleSmall = M3.titleSmall.inMontserrat(),
    bodyLarge = M3.bodyLarge.inMontserrat(),
    bodyMedium = M3.bodyMedium.inMontserrat(),
    bodySmall = M3.bodySmall.inMontserrat(),
    labelLarge = M3.labelLarge.inMontserrat(),
    labelMedium = M3.labelMedium.inMontserrat(),
    labelSmall = M3.labelSmall.inMontserrat(),
)
