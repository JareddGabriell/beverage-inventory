package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** The numbers are invented (security.md). */
class SupplierRulesTest {

    @ParameterizedTest
    @ValueSource(
        strings = [
            "11900000000",
            "(11) 90000-0000",
            "5511900000000",
            "+55 (11) 90000-0000",
            "+5511900000000",
            "  11 90000 0000 ",
            "+55\u00a011\u00a090000-0000",
        ],
    )
    fun `a mobile number is kept as its digits after the country code`(typed: String) {
        assertThat(SupplierRules.whatsappOf(typed)).isEqualTo("5511900000000")
    }

    @ParameterizedTest
    @ValueSource(strings = ["1120000000", "(11) 2000-0000", "551120000000", "+55 11 2000-0000"])
    fun `a landline number is accepted too`(typed: String) {
        assertThat(SupplierRules.whatsappOf(typed)).isEqualTo("551120000000")
    }

    /** 55 is also the area code of Santa Maria, RS: the length tells it from the country code. */
    @Test
    fun `an area code 55 is not taken for the country code`() {
        assertThat(SupplierRules.whatsappOf("55 90000-0000")).isEqualTo("5555900000000")
        assertThat(SupplierRules.whatsappOf("55 3000-0000")).isEqualTo("555530000000")
        assertThat(SupplierRules.whatsappOf("+55 55 90000-0000")).isEqualTo("5555900000000")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "",
            " ",
            "+",
            "90000-0000",
            "119000000001",
            "119000000",
            "55119000000001",
        ],
    )
    fun `a number without its area code or with the wrong length is refused`(typed: String) {
        assertThat(SupplierRules.whatsappOf(typed)).isNull()
    }

    @ParameterizedTest
    @ValueSource(strings = ["+1 212 000 0000", "+11 90000-0000", "+55 90000-0000", "4411900000000"])
    fun `a number of another country is refused, even with the length of a Brazilian one`(typed: String) {
        assertThat(SupplierRules.whatsappOf(typed)).isNull()
    }

    /** With the 0 of a long distance call, or a digit missing, the link would open another number. */
    @ParameterizedTest
    @ValueSource(strings = ["0119000-0000", "011 90000-0000", "10 90000-0000", "11 80000-0000", "11 1000-0000", "11 0000-0000"])
    fun `a number that no Brazilian phone has is refused`(typed: String) {
        assertThat(SupplierRules.whatsappOf(typed)).isNull()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "11 90000-0000 (Bia)",
            "11900000000/11900000001",
            "11+900000000",
            "++5511900000000",
            "\u0661\u0661\u0669\u0660\u0660\u0660\u0660\u0660\u0660\u0660\u0660",
        ],
    )
    fun `anything but digits, spaces, parentheses, hyphens and a leading plus is refused`(typed: String) {
        assertThat(SupplierRules.whatsappOf(typed)).isNull()
    }

    @Test
    fun `a stored number is shown as people write it`() {
        assertThat(SupplierRules.formattedWhatsapp("5511900000000")).isEqualTo("(11) 90000-0000")
        assertThat(SupplierRules.formattedWhatsapp("551120000000")).isEqualTo("(11) 2000-0000")
    }

    /** Without the 55, or with a digit missing, it must not look like a number that works. */
    @ParameterizedTest
    @ValueSource(strings = ["+1 212 000 0000", "11900000000", "551190000"])
    fun `a stored text that is not a number of ours is shown as it is`(stored: String) {
        assertThat(SupplierRules.formattedWhatsapp(stored)).isEqualTo(stored)
    }
}
