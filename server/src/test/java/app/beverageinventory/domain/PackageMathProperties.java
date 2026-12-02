package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

class PackageMathProperties {

    @Property
    void packagesHoldEveryUnitNeeded(
            @ForAll @IntRange(min = 0, max = 1_000_000) int units,
            @ForAll @IntRange(min = 1, max = 1_000) int unitsPerPackage) {
        int packages = PackageMath.wholePackages(units, unitsPerPackage);

        assertThat((long) packages * unitsPerPackage).isGreaterThanOrEqualTo(units);
    }

    @Property
    void oneFewerPackageWouldNotBeEnough(
            @ForAll @IntRange(min = 1, max = 1_000_000) int units,
            @ForAll @IntRange(min = 1, max = 1_000) int unitsPerPackage) {
        int packages = PackageMath.wholePackages(units, unitsPerPackage);

        assertThat((long) (packages - 1) * unitsPerPackage).isLessThan(units);
    }
}
