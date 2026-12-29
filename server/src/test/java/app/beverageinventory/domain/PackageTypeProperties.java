package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/** Properties of the package types (#118), checked by jqwik on random types and units. */
class PackageTypeProperties {

    /** An edit queued without a type never becomes a product that the rules refuse. */
    @Property
    void theDefaultTypeHoldsTheUnitsItWasChosenFor(@ForAll @IntRange(min = 1, max = 1_000_000) int units) {
        assertThat(PackageType.defaultFor(units).holds(units)).isTrue();
    }

    @Property
    void aPushedProductPassesOnlyWhenItsTypeHoldsItsUnits(
            @ForAll PackageType type, @ForAll @IntRange(min = -10, max = 1_000) int units) {
        assertThat(PushRules.product("Refrigerante Teste", null, type, units).isEmpty()).isEqualTo(type.holds(units));
    }
}
