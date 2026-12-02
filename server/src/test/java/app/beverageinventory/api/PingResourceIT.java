package app.beverageinventory.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import io.quarkus.test.junit.QuarkusTest;
import java.time.Instant;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PingResourceIT {

    @Test
    void pingAnswersOkWithTheServerTime() {
        String serverTime = given()
                .when().get("/api/ping")
                .then()
                .statusCode(200)
                .contentType("application/json")
                .body("status", equalTo("ok"))
                .extract().path("serverTime");

        assertThat(Instant.parse(serverTime)).isNotNull();
    }
}
