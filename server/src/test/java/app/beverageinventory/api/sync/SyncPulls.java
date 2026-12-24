package app.beverageinventory.api.sync;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * GET /sync/pull (#58) as the app calls it, for the *IT tests. The test
 * profile sets a page size of 3 (application.properties), so a few changes
 * already span several pages.
 */
final class SyncPulls {

    static final String PULL = "/sync/pull";

    /** The page size of the test profile. */
    static final int PAGE_SIZE = 3;

    /** Enough pages for the rows a test run leaves behind; more means the paging never ends. */
    private static final int MAX_PAGES = 10_000;

    private SyncPulls() {
    }

    /** A pull with the v1 payload, from the cursor, or from the start when it is null. */
    static Response pull(String token, String since) {
        RequestSpecification request = given().auth().oauth2(token).queryParam("version", "v1");
        if (since != null) {
            request = request.queryParam("since", since);
        }
        return request.when().get(PULL);
    }

    /** One page that must succeed. */
    static Page page(String token, String since) {
        Response response = pull(token, since);
        response.then().statusCode(200);
        JsonPath json = response.jsonPath();
        assertThat(json.getString("version")).isEqualTo("v1");
        return new Page(json.getList("changes"), json.getString("cursor"), json.getBoolean("hasMore"),
                response.asString());
    }

    /**
     * Pages from the start until nothing is left, as a device that installs
     * the app: the cursor after every change committed so far.
     */
    static String currentCursor(String token) {
        return pullAll(token, null).cursor();
    }

    /** Pages from the cursor until nothing is left: every change, and the cursor after them. */
    static Pulled pullAll(String token, String since) {
        List<Map<String, Object>> changes = new ArrayList<>();
        String cursor = since;
        for (int pages = 0; pages < MAX_PAGES; pages++) {
            Page page = page(token, cursor);
            assertThat(page.changes().size()).as("page size").isLessThanOrEqualTo(PAGE_SIZE);
            changes.addAll(page.changes());
            cursor = page.cursor();
            if (!page.hasMore()) {
                return new Pulled(changes, cursor);
            }
        }
        throw new AssertionError("The pull did not end after " + MAX_PAGES + " pages");
    }

    /** The ids of the changes, as TYPE:id, in the order of the pull. */
    static List<String> keys(List<Map<String, Object>> changes) {
        return changes.stream().map(SyncPulls::key).toList();
    }

    static String key(Map<String, Object> change) {
        return change.get("type") + ":" + payload(change).get("id");
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> payload(Map<String, Object> change) {
        return (Map<String, Object>) change.get("payload");
    }

    /** The last change of the type with this id, in pull order: what the device ends up with. */
    static Map<String, Object> last(List<Map<String, Object>> changes, String type, Object id) {
        Map<String, Object> found = null;
        for (Map<String, Object> change : changes) {
            if (change.get("type").equals(type) && payload(change).get("id").equals(id.toString())) {
                found = change;
            }
        }
        assertThat(found).as("a %s change for %s", type, id).isNotNull();
        return payload(found);
    }

    record Page(List<Map<String, Object>> changes, String cursor, boolean hasMore, String body) {
    }

    record Pulled(List<Map<String, Object>> changes, String cursor) {
    }
}
