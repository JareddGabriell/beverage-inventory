package app.beverageinventory.ui.theme

import android.content.Context
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.each
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.prop
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The theme sets Montserrat (bundled in res/font) on the 15 M3 type styles
 * and keeps every other M3 value (docs/design/DESIGN.md, Typography).
 */
@RunWith(AndroidJUnit4::class)
class ThemeTypographyTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun everyStyleIsTheM3StyleWithTheBundledMontserrat() {
        val typography = compose.captureTypography()
        val m3 = Typography()

        styles(typography).forEach { (name, style) ->
            assertThat(style.fontFamily, name).isNotNull().isInstanceOf(FontListFontFamily::class.java)
                .prop(FontListFontFamily::fonts).each {
                    it.isInstanceOf<ResourceFont>().prop("resource") { font -> resourceName(font.resId) }
                        .isEqualTo("montserrat_wght")
                }
            assertThat(style, name).isEqualTo(styles(m3).getValue(name).copy(fontFamily = style.fontFamily))
        }
    }

    @Test
    fun bundlesWeights400To600EachPinnedOnTheWeightAxis() {
        val family = compose.captureTypography().bodyLarge.fontFamily

        assertThat(family).isNotNull().isInstanceOf(FontListFontFamily::class.java)
            .prop("weights") { it.fonts.map(Font::weight) }
            .containsExactlyInAnyOrder(FontWeight.W400, FontWeight.W500, FontWeight.W600)
        // LANDMINE: the default of the variable font's wght axis is 100
        // (Thin). A font without a wght setting renders every weight as Thin.
        (family as FontListFontFamily).fonts.forEach { font ->
            val wght = (font as ResourceFont).variationSettings.settings.single { it.axisName == "wght" }
            assertThat(wght.toVariationValue(null), "wght of ${font.weight}")
                .isEqualTo(font.weight.weight.toFloat())
        }
    }

    private fun resourceName(resId: Int): String =
        ApplicationProvider.getApplicationContext<Context>().resources.getResourceEntryName(resId)

    private fun styles(typography: Typography): Map<String, TextStyle> = with(typography) {
        mapOf(
            "displayLarge" to displayLarge,
            "displayMedium" to displayMedium,
            "displaySmall" to displaySmall,
            "headlineLarge" to headlineLarge,
            "headlineMedium" to headlineMedium,
            "headlineSmall" to headlineSmall,
            "titleLarge" to titleLarge,
            "titleMedium" to titleMedium,
            "titleSmall" to titleSmall,
            "bodyLarge" to bodyLarge,
            "bodyMedium" to bodyMedium,
            "bodySmall" to bodySmall,
            "labelLarge" to labelLarge,
            "labelMedium" to labelMedium,
            "labelSmall" to labelSmall,
        )
    }
}
