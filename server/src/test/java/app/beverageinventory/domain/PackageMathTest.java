package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class PackageMathTest {

    @Test
    void exactMultipleNeedsNoExtraPackage() {
        assertThat(PackageMath.wholePackages(24, 12)).isEqualTo(2);
    }

    @Test
    void remainderRoundsUpToTheNextPackage() {
        assertThat(PackageMath.wholePackages(25, 12)).isEqualTo(3);
    }

    @Test
    void singleUnitNeedsOnePackage() {
        assertThat(PackageMath.wholePackages(1, 12)).isEqualTo(1);
    }

    @Test
    void zeroUnitsNeedNoPackage() {
        assertThat(PackageMath.wholePackages(0, 6)).isZero();
    }

    @Test
    void negativeUnitsAreRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> PackageMath.wholePackages(-1, 6));
    }

    @Test
    void packageWithoutUnitsIsRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> PackageMath.wholePackages(10, 0));
    }
}
