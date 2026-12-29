package app.beverageinventory.domain;

import static app.beverageinventory.domain.PackageType.BOX;
import static app.beverageinventory.domain.PackageType.UNIT;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The package types (#118). */
class PackageTypeTest {

    /** Stored in PostgreSQL and on the phones, and sent between them. */
    @Test
    void theNamesNeverChange() {
        assertThat(PackageType.values()).extracting(Enum::name).containsExactly("BOX", "BUNDLE", "CRATE", "UNIT");
    }

    @Test
    void aSingleUnitHoldsExactlyOne() {
        assertThat(UNIT.holds(0)).isFalse();
        assertThat(UNIT.holds(1)).isTrue();
        assertThat(UNIT.holds(2)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(mode = EnumSource.Mode.EXCLUDE, names = "UNIT")
    void anyOtherPackageHoldsOneOrMore(PackageType type) {
        assertThat(type.holds(0)).isFalse();
        assertThat(type.holds(1)).isTrue();
        assertThat(type.holds(24)).isTrue();
    }

    @Test
    void aProductFromBeforeTheTypesIsAUnitWhenItHoldsOneAndABoxOtherwise() {
        assertThat(PackageType.defaultFor(1)).isEqualTo(UNIT);
        assertThat(PackageType.defaultFor(2)).isEqualTo(BOX);
    }
}
