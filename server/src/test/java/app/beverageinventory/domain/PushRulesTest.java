package app.beverageinventory.domain;

import static app.beverageinventory.domain.PushReason.MIN_STOCK_ABOVE_TARGET;
import static app.beverageinventory.domain.PushReason.MIN_STOCK_NEGATIVE;
import static app.beverageinventory.domain.PushReason.NAME_REQUIRED;
import static app.beverageinventory.domain.PushReason.NO_ITEMS;
import static app.beverageinventory.domain.PushReason.PRODUCT_REPEATED;
import static app.beverageinventory.domain.PushReason.QUANTITY_NEGATIVE;
import static app.beverageinventory.domain.PushReason.STOCK_PAIR_INCOMPLETE;
import static app.beverageinventory.domain.PushReason.TEXT_TOO_LONG;
import static app.beverageinventory.domain.PushReason.UNIT_HOLDS_ONE;
import static app.beverageinventory.domain.PushReason.UNITS_PER_PACKAGE_BELOW_ONE;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.domain.PushRules.CountLine;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The field rules of pushed items (#57): the rules of the V1 and V7 constraints, and
 * bounds on free text. Values are invented.
 */
class PushRulesTest {

    private static final String NAME = "Distribuidora Teste";
    private static final UUID PRODUCT = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID OTHER_PRODUCT = UUID.fromString("00000000-0000-4000-8000-000000000002");

    @Test
    void aSupplierWithANameAndNoOptionalFieldsPasses() {
        assertThat(PushRules.supplier(NAME, null, null)).isEmpty();
    }

    @Test
    void aSupplierNeedsANameThatIsNotBlank() {
        assertThat(PushRules.supplier(null, null, null)).hasValue(NAME_REQUIRED);
        assertThat(PushRules.supplier(" \t", null, null)).hasValue(NAME_REQUIRED);
    }

    @Test
    void theTextsOfASupplierAreBounded() {
        assertThat(PushRules.supplier(text(PushRules.MAX_NAME), text(PushRules.MAX_WHATSAPP),
                text(PushRules.MAX_TEXT))).isEmpty();
        assertThat(PushRules.supplier(text(PushRules.MAX_NAME + 1), null, null)).hasValue(TEXT_TOO_LONG);
        assertThat(PushRules.supplier(NAME, text(PushRules.MAX_WHATSAPP + 1), null)).hasValue(TEXT_TOO_LONG);
        assertThat(PushRules.supplier(NAME, null, text(PushRules.MAX_TEXT + 1))).hasValue(TEXT_TOO_LONG);
    }

    @Test
    void aProductWithOnePerPackageAndNoStockLevelsPasses() {
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 1, null, null)).isEmpty();
    }

    @Test
    void aProductNeedsANameThatIsNotBlank() {
        assertThat(PushRules.product(null, null, PackageType.BOX, 6, null, null)).hasValue(NAME_REQUIRED);
        assertThat(PushRules.product("", null, PackageType.BOX, 6, null, null)).hasValue(NAME_REQUIRED);
    }

    @Test
    void theTextsOfAProductAreBounded() {
        assertThat(PushRules.product(text(PushRules.MAX_NAME), text(PushRules.MAX_TEXT), PackageType.BOX, 6, null, null)).isEmpty();
        assertThat(PushRules.product(text(PushRules.MAX_NAME + 1), null, PackageType.BOX, 6, null, null)).hasValue(TEXT_TOO_LONG);
        assertThat(PushRules.product(NAME, text(PushRules.MAX_TEXT + 1), PackageType.BOX, 6, null, null)).hasValue(TEXT_TOO_LONG);
    }

    @Test
    void aProductHasAtLeastOneUnitPerPackage() {
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 0, null, null)).hasValue(UNITS_PER_PACKAGE_BELOW_ONE);
    }

    @Test
    void aProductSoldByTheUnitHoldsExactlyOne() {
        assertThat(PushRules.product(NAME, null, PackageType.UNIT, 1, null, null)).isEmpty();
        assertThat(PushRules.product(NAME, null, PackageType.UNIT, 2, null, null)).hasValue(UNIT_HOLDS_ONE);
        assertThat(PushRules.product(NAME, null, PackageType.UNIT, 0, null, null)).hasValue(UNITS_PER_PACKAGE_BELOW_ONE);
    }

    @Test
    void theMinimumAndTheTargetAreSetTogether() {
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 6, 10, null)).hasValue(STOCK_PAIR_INCOMPLETE);
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 6, null, 24)).hasValue(STOCK_PAIR_INCOMPLETE);
    }

    @Test
    void theMinimumIsNotNegativeAndNotAboveTheTarget() {
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 6, 0, 0)).isEmpty();
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 6, 24, 24)).isEmpty();
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 6, -1, 24)).hasValue(MIN_STOCK_NEGATIVE);
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 6, 25, 24)).hasValue(MIN_STOCK_ABOVE_TARGET);
    }

    @Test
    void aCountWithLinesForDifferentProductsPasses() {
        assertThat(PushRules.count(List.of(new CountLine(PRODUCT, 0, null),
                new CountLine(OTHER_PRODUCT, 12, text(PushRules.MAX_TEXT))))).isEmpty();
    }

    @Test
    void aCountHasAtLeastOneLine() {
        assertThat(PushRules.count(List.of())).hasValue(NO_ITEMS);
    }

    @Test
    void aQuantityIsNotNegative() {
        assertThat(PushRules.count(List.of(new CountLine(PRODUCT, -1, null)))).hasValue(QUANTITY_NEGATIVE);
    }

    @Test
    void aProductAppearsOnceInACount() {
        assertThat(PushRules.count(List.of(new CountLine(PRODUCT, 1, null), new CountLine(PRODUCT, 2, null))))
                .hasValue(PRODUCT_REPEATED);
    }

    @Test
    void theNoteOfALineIsBounded() {
        assertThat(PushRules.count(List.of(new CountLine(PRODUCT, 1, text(PushRules.MAX_TEXT + 1)))))
                .hasValue(TEXT_TOO_LONG);
    }

    private static String text(int length) {
        return "a".repeat(length);
    }
}
