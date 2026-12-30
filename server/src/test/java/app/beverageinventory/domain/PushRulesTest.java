package app.beverageinventory.domain;

import static app.beverageinventory.domain.PushReason.NAME_REQUIRED;
import static app.beverageinventory.domain.PushReason.NO_ITEMS;
import static app.beverageinventory.domain.PushReason.PRODUCT_REPEATED;
import static app.beverageinventory.domain.PushReason.QUANTITY_NEGATIVE;
import static app.beverageinventory.domain.PushReason.PACKAGES_BELOW_ONE;
import static app.beverageinventory.domain.PushReason.STARTED_AFTER_END;
import static app.beverageinventory.domain.PushReason.TEXT_REQUIRED;
import static app.beverageinventory.domain.PushReason.TEXT_TOO_LONG;
import static app.beverageinventory.domain.PushReason.UNIT_HOLDS_ONE;
import static app.beverageinventory.domain.PushReason.UNITS_PER_PACKAGE_BELOW_ONE;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.domain.PushRules.CountLine;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The field rules of pushed items (#57): the rules of the V1, V7 and V8 constraints, and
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
    void aProductWithOnePerPackagePasses() {
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 1)).isEmpty();
    }

    @Test
    void aProductNeedsANameThatIsNotBlank() {
        assertThat(PushRules.product(null, null, PackageType.BOX, 6)).hasValue(NAME_REQUIRED);
        assertThat(PushRules.product("", null, PackageType.BOX, 6)).hasValue(NAME_REQUIRED);
    }

    @Test
    void theTextsOfAProductAreBounded() {
        assertThat(PushRules.product(text(PushRules.MAX_NAME), text(PushRules.MAX_TEXT), PackageType.BOX, 6)).isEmpty();
        assertThat(PushRules.product(text(PushRules.MAX_NAME + 1), null, PackageType.BOX, 6)).hasValue(TEXT_TOO_LONG);
        assertThat(PushRules.product(NAME, text(PushRules.MAX_TEXT + 1), PackageType.BOX, 6)).hasValue(TEXT_TOO_LONG);
    }

    @Test
    void aProductHasAtLeastOneUnitPerPackage() {
        assertThat(PushRules.product(NAME, null, PackageType.BOX, 0)).hasValue(UNITS_PER_PACKAGE_BELOW_ONE);
    }

    @Test
    void aProductSoldByTheUnitHoldsExactlyOne() {
        assertThat(PushRules.product(NAME, null, PackageType.UNIT, 1)).isEmpty();
        assertThat(PushRules.product(NAME, null, PackageType.UNIT, 2)).hasValue(UNIT_HOLDS_ONE);
        assertThat(PushRules.product(NAME, null, PackageType.UNIT, 0)).hasValue(UNITS_PER_PACKAGE_BELOW_ONE);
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

    @Test
    void aCountMayStartWhenItEndsOrHaveNoStart() {
        Instant end = Instant.parse("2026-12-30T10:00:00Z");

        assertThat(PushRules.countTimes(null, end)).isEmpty();
        assertThat(PushRules.countTimes(end, end)).isEmpty();
        assertThat(PushRules.countTimes(end.plusMillis(1), end)).hasValue(STARTED_AFTER_END);
    }

    @Test
    void anEditHasNoNegativeUnits() {
        assertThat(PushRules.countEdit(null, 0)).isEmpty();
        assertThat(PushRules.countEdit(0, 0)).isEmpty();
        assertThat(PushRules.countEdit(3, -1)).hasValue(QUANTITY_NEGATIVE);
        assertThat(PushRules.countEdit(-1, 3)).hasValue(QUANTITY_NEGATIVE);
    }

    @Test
    void anOrderHasAMessageOfABoundedLength() {
        List<OrderLine> lines = List.of(new OrderLine(PRODUCT, 1, PackageType.BOX, 12));

        assertThat(PushRules.order(text(PushRules.MAX_ORDER_MESSAGE), lines)).isEmpty();
        assertThat(PushRules.order(text(PushRules.MAX_ORDER_MESSAGE + 1), lines)).hasValue(TEXT_TOO_LONG);
        assertThat(PushRules.order("\n", lines)).hasValue(TEXT_REQUIRED);
        assertThat(PushRules.order(null, lines)).hasValue(TEXT_REQUIRED);
    }

    @Test
    void anOrderHasOneLineOfWholePackagesPerProduct() {
        OrderLine line = new OrderLine(PRODUCT, 1, PackageType.UNIT, 1);

        assertThat(PushRules.order(NAME, List.of(line, new OrderLine(OTHER_PRODUCT, 2, PackageType.BOX, 1)))).isEmpty();
        assertThat(PushRules.order(NAME, List.of())).hasValue(NO_ITEMS);
        assertThat(PushRules.order(NAME, List.of(line, line))).hasValue(PRODUCT_REPEATED);
        assertThat(PushRules.order(NAME, List.of(new OrderLine(PRODUCT, 0, PackageType.BOX, 12))))
                .hasValue(PACKAGES_BELOW_ONE);
        assertThat(PushRules.order(NAME, List.of(new OrderLine(PRODUCT, 1, PackageType.BOX, 0))))
                .hasValue(UNITS_PER_PACKAGE_BELOW_ONE);
        assertThat(PushRules.order(NAME, List.of(new OrderLine(PRODUCT, 1, PackageType.UNIT, 2))))
                .hasValue(UNIT_HOLDS_ONE);
    }

    @Test
    void theHeaderOfTheOrderMessageIsRequiredAndBounded() {
        assertThat(PushRules.settings(text(PushRules.MAX_ORDER_HEADER))).isEmpty();
        assertThat(PushRules.settings(text(PushRules.MAX_ORDER_HEADER + 1))).hasValue(TEXT_TOO_LONG);
        assertThat(PushRules.settings(" ")).hasValue(TEXT_REQUIRED);
    }

    private static String text(int length) {
        return "a".repeat(length);
    }
}
