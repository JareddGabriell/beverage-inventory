package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isIn
import net.jqwik.api.Arbitraries
import net.jqwik.api.Arbitrary
import net.jqwik.api.Combinators
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.Provide

/** Properties of the WhatsApp number of [SupplierRules], checked by jqwik on random inputs. */
class SupplierRulesProperties {

    @Property
    fun `a Brazilian number gives the same digits however it is typed`(
        @ForAll("nationalNumbers") national: String,
        @ForAll("prefixes") prefix: String,
        @ForAll("separators") separators: List<String>,
    ) {
        val typed = prefix + national.toList().zip(separators) { digit, separator -> "$digit$separator" }.joinToString("")

        assertThat(SupplierRules.whatsappOf(typed)).isEqualTo("55$national")
    }

    @Property
    fun `the number shown is read back as the one stored`(@ForAll("nationalNumbers") national: String) {
        val shown = SupplierRules.formattedWhatsapp("55$national")

        assertThat(SupplierRules.whatsappOf(shown)).isEqualTo("55$national")
    }

    /** The digits go into a wa.me link as they are. */
    @Property
    fun `whatever is typed, the result is refused or is 55 and 10 or 11 digits`(@ForAll("typedTexts") typed: String) {
        val stored = SupplierRules.whatsappOf(typed) ?: return

        assertThat(stored.take(2)).isEqualTo("55")
        assertThat(stored.length).isIn(12, 13)
        assertThat(stored.filter { it in '0'..'9' }).isEqualTo(stored)
    }

    @Provide
    fun nationalNumbers(): Arbitrary<String> {
        val areaCode = Arbitraries.strings().withCharRange('1', '9').ofLength(2)
        val mobile = Arbitraries.strings().numeric().ofLength(8).map { "9$it" }
        val landline = Combinators.combine(
            Arbitraries.chars().range('2', '9'),
            Arbitraries.strings().numeric().ofLength(7),
        ).`as` { first, rest -> "$first$rest" }
        return Combinators.combine(areaCode, Arbitraries.oneOf(mobile, landline)).`as` { area, number -> area + number }
    }

    @Provide
    fun prefixes(): Arbitrary<String> = Arbitraries.of("", "55", "+55", "+55 ", " +55")

    @Provide
    fun separators(): Arbitrary<List<String>> =
        Arbitraries.of("", " ", "-", "(", ")", ") ", "\u00a0").list().ofSize(11)

    @Provide
    fun typedTexts(): Arbitrary<String> =
        Arbitraries.strings().withChars("0123456789559911+-() a").ofMinLength(8).ofMaxLength(16)
}
