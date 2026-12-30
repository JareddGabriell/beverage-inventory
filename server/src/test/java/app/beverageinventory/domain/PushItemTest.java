package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The pushed items (#57): the type and id each result names, and a toString
 * that leaves out every text, since a supplier's WhatsApp number and the
 * notes are personal data (security.md). Values are invented.
 */
class PushItemTest {

    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID OTHER = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    private static final Instant AT = Instant.parse("2026-12-24T10:00:00Z");
    private static final List<String> TEXTS = List.of("Distribuidora Teste", "+55 67 99999-0000",
            "Entrega às terças", "Refrigerante Teste", "Lata 350 ml", "Duas latas amassadas", "Pedido de teste", "Olá, distribuidora!");

    private static final PushItem.Settings SETTINGS = new PushItem.Settings("Olá, distribuidora!", AT);

    @Test
    void eachItemNamesItsTypeAndId() {
        assertThat(supplier().type()).isEqualTo("SUPPLIER");
        assertThat(product().type()).isEqualTo("PRODUCT");
        assertThat(count().type()).isEqualTo("COUNT");
        assertThat(edit().type()).isEqualTo("COUNT_EDIT");
        assertThat(order().type()).isEqualTo("ORDER");
        assertThat(SETTINGS.type()).isEqualTo("SETTINGS");
        assertThat(List.of(supplier().idText(), product().idText(), count().idText(), edit().idText(),
                order().idText())).containsOnly(ID.toString());
        assertThat(SETTINGS.idText()).isEqualTo(RestaurantSettings.ID.toString());
    }

    @Test
    void toStringNamesTheIdsAndLeavesEveryTextOut() {
        for (Object item : List.of(supplier(), product(), count(), count().lines().getFirst(), edit(), order())) {
            assertThat(item.toString()).contains(ID.toString());
            for (String text : TEXTS) {
                assertThat(item.toString()).doesNotContain(text);
            }
        }
    }

    @Test
    void toStringOfTheSettingsLeavesTheHeaderOut() {
        assertThat(SETTINGS.toString()).contains(AT.toString()).doesNotContain("Olá");
    }

    private static PushItem.CountEdit edit() {
        return new PushItem.CountEdit(ID, OTHER, OTHER, OTHER, 9, 12, AT);
    }

    private static PushItem.Order order() {
        return new PushItem.Order(ID, OTHER, OTHER, OTHER, AT, "Pedido de teste",
                List.of(new OrderLine(OTHER, 2, PackageType.BOX, 12)));
    }

    private static PushItem.Supplier supplier() {
        return new PushItem.Supplier(ID, "Distribuidora Teste", "+55 67 99999-0000", "Entrega às terças", AT, null);
    }

    private static PushItem.Product product() {
        return new PushItem.Product(ID, OTHER, "Refrigerante Teste", "Lata 350 ml", PackageType.BOX, 12, AT, null);
    }

    private static PushItem.Count count() {
        return new PushItem.Count(ID, OTHER, AT, AT, List.of(new PushItem.Line(ID, OTHER, 3, "Duas latas amassadas")));
    }
}
