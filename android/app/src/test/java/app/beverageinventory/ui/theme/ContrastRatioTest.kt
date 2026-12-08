package app.beverageinventory.ui.theme

import androidx.compose.ui.graphics.Color
import assertk.assertThat
import assertk.assertions.isCloseTo
import assertk.assertions.isEqualTo
import org.junit.Test
import kotlin.math.floor

/** The contrast helper of the tests, against ratios published in DESIGN.md. */
class ContrastRatioTest {

    @Test
    fun blackOnWhiteIs21() {
        assertThat(contrastRatio(Color.Black, Color.White)).isCloseTo(21.0, 0.001)
    }

    @Test
    fun sameColorIs1() {
        assertThat(contrastRatio(Color(0xFF0D4B34), Color(0xFF0D4B34))).isCloseTo(1.0, 0.001)
    }

    @Test
    fun matchesTheRatiosOfDesignMd() {
        // DESIGN.md shows the ratios of contrast.py, truncated to two decimals.
        assertThat(truncated(contrastRatio(Color.White, Color(0xFF4BA48C)))).isEqualTo(3.00)
        assertThat(truncated(contrastRatio(Color(0xFF717973), Color.White))).isEqualTo(4.48)
        assertThat(truncated(contrastRatio(Color(0xFF206F59), Color(0xFFDFE3E0)))).isEqualTo(4.65)
        assertThat(truncated(contrastRatio(Color(0xFFE2E3E0), Color(0xFF121413)))).isEqualTo(14.35)
    }

    private fun truncated(ratio: Double): Double = floor(ratio * 100) / 100
}
