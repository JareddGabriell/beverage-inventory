package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test

class PackageTypeTest {

    @Test
    fun `a single unit holds exactly one`() {
        assertThat(listOf(0, 1, 2).map(PackageType.UNIT::holds)).containsExactly(false, true, false)
    }

    @Test
    fun `every other type holds at least one`() {
        for (type in PackageType.entries - PackageType.UNIT) {
            assertThat(listOf(-1, 0, 1, 12).map(type::holds), name = type.name)
                .containsExactly(false, false, true, true)
        }
    }

    @Test
    fun `a product from before the types is a single unit when it holds one and a box otherwise`() {
        assertThat(PackageType.defaultFor(1)).isEqualTo(PackageType.UNIT)
        assertThat(PackageType.defaultFor(2)).isEqualTo(PackageType.BOX)
        assertThat(PackageType.defaultFor(12)).isEqualTo(PackageType.BOX)
    }

    /** They are in the databases of the phones and of the server. */
    @Test
    fun `the stored names never change`() {
        assertThat(PackageType.entries.map { it.name }).containsExactly("BOX", "BUNDLE", "CRATE", "UNIT")
    }
}
