package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import net.jqwik.api.Arbitraries
import net.jqwik.api.Arbitrary
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.Provide
import net.jqwik.api.constraints.IntRange

/** Properties of [NameSearch], checked by jqwik on random inputs. */
class NameSearchProperties {

    /** Any piece of a name finds it, typed in capitals or not, with its accents or without them. */
    @Property
    fun `a piece of a name finds it`(
        @ForAll("names") name: String,
        @ForAll @IntRange(min = 0, max = 19) from: Int,
        @ForAll @IntRange(min = 0, max = 20) length: Int,
    ) {
        val piece = name.drop(from).take(length)

        for (typed in listOf(piece, piece.uppercase(), piece.lowercase(), piece.withoutAccents())) {
            assertThat(NameSearch.matches(name, typed)).isTrue()
        }
    }

    @Property
    fun `the case and the accents never change what is found`(@ForAll("names") name: String, @ForAll("names") typed: String) {
        val found = NameSearch.matches(name, typed)

        assertThat(NameSearch.matches(name.uppercase(), typed.withoutAccents())).isEqualTo(found)
        assertThat(NameSearch.matches(name.withoutAccents(), typed.uppercase())).isEqualTo(found)
    }

    /** The letters of a name in Portuguese, few of them, so that one name is often in another. */
    @Provide
    fun names(): Arbitrary<String> = Arbitraries.strings().withChars("aáàâãcçeéiíoóuüAÁCÇ 1").ofMaxLength(20)

    /** One letter for another, unlike the code under test. */
    private fun String.withoutAccents(): String =
        map { letter -> ACCENTED.indexOf(letter).let { if (it < 0) letter else PLAIN[it] } }.joinToString("")

    private companion object {
        const val ACCENTED = "áàâãçéíóüÁÇ"
        const val PLAIN = "aaaaceiouAC"
    }
}
