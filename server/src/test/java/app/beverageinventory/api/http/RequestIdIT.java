package app.beverageinventory.api.http;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import java.util.UUID;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

/**
 * Every HTTP response carries a request id, so that an error screen on a
 * staff phone can be matched to a server log line (observability.md).
 */
@QuarkusTest
class RequestIdIT {

    private static final String REQUEST_ID = "X-Request-Id";

    @Test
    void aSuccessfulResponseCarriesARequestId() {
        String requestId = given().when().get("/api/ping")
                .then().statusCode(200)
                .extract().header(REQUEST_ID);

        assertIsAUuid(requestId);
    }

    @Test
    void aResponseOutsideTheRestLayerCarriesARequestId() {
        String requestId = given().when().get("/q/health")
                .then().statusCode(200)
                .extract().header(REQUEST_ID);

        assertIsAUuid(requestId);
    }

    @Test
    void eachRequestGetsItsOwnId() {
        String first = given().when().get("/api/ping").header(REQUEST_ID);
        String second = given().when().get("/api/ping").header(REQUEST_ID);

        assertThat(first).isNotBlank().isNotEqualTo(second);
    }

    @Test
    void theServerIgnoresARequestIdSentByTheClient() {
        String sent = "client-chosen-id";

        String requestId = given().header(REQUEST_ID, sent)
                .when().get("/api/ping")
                .header(REQUEST_ID);

        assertIsAUuid(requestId);
        assertThat(requestId).isNotEqualTo(sent);
    }

    @Test
    void theConsoleLogFormatPrintsTheRequestId() {
        String format = ConfigProvider.getConfig().getValue("quarkus.log.console.format", String.class);

        assertThat(format).contains("%X{" + CapturedLogs.REQUEST_ID_MDC_KEY + "}");
    }

    private static void assertIsAUuid(String requestId) {
        assertThat(requestId).as("X-Request-Id header").isNotBlank();
        assertThat(UUID.fromString(requestId)).hasToString(requestId);
    }
}
