package app.beverageinventory.api.sync;

import static io.restassured.RestAssured.given;

import app.beverageinventory.domain.RestaurantSettings;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * POST /sync/push (#57) as the app calls it, for the *IT tests. Each payload
 * is the JSON the app stores in its outbox (android/.../OutboxPayloads.kt):
 * the same field names, ids as strings and times in ISO-8601 with
 * milliseconds. Values are invented.
 */
final class SyncRequests {

    static final String PUSH = "/sync/push";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private SyncRequests() {
    }

    static Response push(String token, List<Map<String, Object>> items) {
        return push(token, "v2", items);
    }

    static Response push(String token, String version, List<Map<String, Object>> items) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("version", version);
        body.put("items", items);
        return given().auth().oauth2(token).contentType(ContentType.JSON).body(JSON.writeValueAsString(body))
                .when().post(PUSH);
    }

    /** The current time as the app sends it: in milliseconds. */
    static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    static Map<String, Object> item(String type, Map<String, Object> payload) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", type);
        item.put("payload", payload);
        return item;
    }

    static Map<String, Object> supplier(UUID id, String name, Instant updatedAt, Instant deletedAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id.toString());
        payload.put("name", name);
        payload.put("whatsapp", "+55 67 99999-0000");
        payload.put("notes", "Entrega às terças");
        payload.put("updatedAt", time(updatedAt));
        payload.put("deletedAt", time(deletedAt));
        return item("SUPPLIER", payload);
    }

    static Map<String, Object> product(UUID id, UUID supplierId, String name, Instant updatedAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id.toString());
        payload.put("supplierId", supplierId.toString());
        payload.put("name", name);
        payload.put("description", "Lata 350 ml");
        payload.put("packageType", "BUNDLE");
        payload.put("unitsPerPackage", 12);
        payload.put("updatedAt", time(updatedAt));
        payload.put("deletedAt", null);
        return item("PRODUCT", payload);
    }

    static Map<String, Object> count(UUID id, UUID authorId, Instant countedAt, List<Map<String, Object>> lines) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id.toString());
        payload.put("authorId", authorId.toString());
        payload.put("countedAt", time(countedAt));
        payload.put("items", lines);
        return item("COUNT", payload);
    }

    /** An edit of a count (#133); the old quantity is null for a product that the count did not have. */
    static Map<String, Object> countEdit(UUID id, UUID countId, UUID productId, UUID authorId, Integer oldQuantity,
            int newQuantity, Instant editedAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id.toString());
        payload.put("countId", countId.toString());
        payload.put("productId", productId.toString());
        payload.put("authorId", authorId.toString());
        payload.put("oldQuantity", oldQuantity);
        payload.put("newQuantity", newQuantity);
        payload.put("editedAt", time(editedAt));
        return item("COUNT_EDIT", payload);
    }

    static Map<String, Object> order(UUID id, UUID countId, UUID supplierId, UUID authorId, Instant orderedAt,
            List<Map<String, Object>> lines) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id.toString());
        payload.put("countId", countId.toString());
        payload.put("supplierId", supplierId.toString());
        payload.put("authorId", authorId.toString());
        payload.put("orderedAt", time(orderedAt));
        payload.put("message", "Pedido secreto\n• Refrigerante Teste: 2 fardos (24 un)\nObrigado!");
        payload.put("items", lines);
        return item("ORDER", payload);
    }

    static Map<String, Object> orderLine(UUID productId, int packages, String packageType, int unitsPerPackage) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("productId", productId.toString());
        line.put("packages", packages);
        line.put("packageType", packageType);
        line.put("unitsPerPackage", unitsPerPackage);
        return line;
    }

    static Map<String, Object> settings(String orderHeader, Instant updatedAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", RestaurantSettings.ID.toString());
        payload.put("orderHeader", orderHeader);
        payload.put("updatedAt", time(updatedAt));
        return item("SETTINGS", payload);
    }

    /** The item with one field of its payload replaced or added, or left out when the value is null. */
    static Map<String, Object> with(Map<String, Object> item, String field, Object value) {
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = new LinkedHashMap<>((Map<String, Object>) item.get("payload"));
        if (value == null) {
            payload.remove(field);
        } else {
            payload.put(field, value);
        }
        return item((String) item.get("type"), payload);
    }

    static Map<String, Object> line(UUID id, UUID productId, int quantity) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("id", id.toString());
        line.put("productId", productId.toString());
        line.put("quantity", quantity);
        line.put("note", "Duas latas amassadas");
        return line;
    }

    private static String time(Instant instant) {
        return instant == null ? null : instant.truncatedTo(ChronoUnit.MILLIS).toString();
    }
}
