package app.beverageinventory.api.http;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Every error reaches the client as RFC 9457 (formerly RFC 7807) problem
 * details, with the request id of the X-Request-Id header, and never with the
 * text of an exception (server-architecture.md, observability.md).
 */
@QuarkusTest
class ProblemDetailsIT {

    private static final String PROBLEM_JSON = "application/problem+json";
    private static final String REQUEST_ID = "X-Request-Id";

    @Test
    void invalidFieldsReturn400WithTheFields() {
        Response response = given()
                .contentType(ContentType.JSON)
                .body("{\"name\": \" \", \"unitsPerPackage\": 0}")
                .when().post("/test/problems/validated");

        JsonPath problem = assertProblem(response, 400, "Bad Request", "/test/problems/validated");
        List<Map<String, String>> errors = problem.getList("errors");
        assertThat(errors)
                .extracting(error -> error.get("field"))
                .containsExactlyInAnyOrder("name", "unitsPerPackage");
        assertThat(errors).allSatisfy(error -> assertThat(error.get("message")).isNotBlank());
    }

    @Test
    void aMissingBodyReturns400NamingTheParameter() {
        Response response = given()
                .contentType(ContentType.JSON)
                .when().post("/test/problems/validated");

        JsonPath problem = assertProblem(response, 400, "Bad Request", "/test/problems/validated");
        assertThat(problem.getList("errors.field", String.class)).containsExactly("body");
    }

    @Test
    void malformedJsonReturns400() {
        Response response = given()
                .contentType(ContentType.JSON)
                .body("{\"name\": ")
                .when().post("/test/problems/validated");

        assertProblem(response, 400, "Bad Request", "/test/problems/validated");
    }

    @Test
    void jsonOfTheWrongTypeReturns400() {
        Response response = given()
                .contentType(ContentType.JSON)
                .body("{\"name\": \"Cola\", \"unitsPerPackage\": \"six\"}")
                .when().post("/test/problems/validated");

        assertProblem(response, 400, "Bad Request", "/test/problems/validated");
    }

    @Test
    void unknownPathReturns404() {
        Response response = given().when().get("/test/problems/no-such-path");

        assertProblem(response, 404, "Not Found", "/test/problems/no-such-path");
    }

    @Test
    void unexpectedErrorReturns500WithoutTheExceptionText() {
        Response response = given().when().get("/test/problems/failure");

        assertProblem(response, 500, "Internal Server Error", "/test/problems/failure");
        assertThat(response.asString())
                .doesNotContain(ProblemProbeResource.SECRET_MESSAGE)
                .doesNotContain("IllegalStateException")
                .doesNotContain("at app.beverageinventory");
    }

    @Test
    void databaseErrorReturns500WithoutTheDatabaseMessage() {
        Response response = given().when().get("/test/problems/database-failure");

        assertProblem(response, 500, "Internal Server Error", "/test/problems/database-failure");
        assertThat(response.asString())
                .doesNotContain(ProblemProbeResource.MISSING_TABLE)
                .doesNotContain("SQLException")
                .doesNotContain("PSQLException");
    }

    @Test
    void anInvalidResponseIsAServerErrorNotAClientError() {
        Response response = given().when().get("/test/problems/invalid-response");

        assertProblem(response, 500, "Internal Server Error", "/test/problems/invalid-response");
        assertThat(response.jsonPath().getList("errors")).as("no field list on a server error").isNull();
    }

    @Test
    void anAuthenticationFailureIsNotTurnedIntoA500() {
        given().when().get("/test/problems/manager-only")
                .then().statusCode(401)
                .header(REQUEST_ID, org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyOrNullString()));
    }

    @Test
    void unexpectedErrorIsLoggedWithTheRequestId() {
        try (CapturedLogs logs = CapturedLogs.install()) {
            Response response = given().when().get("/test/problems/failure");

            String requestId = response.header(REQUEST_ID);
            assertThat(requestId).as("X-Request-Id header").isNotBlank();
            assertThat(logs.lines())
                    .filteredOn(line -> line.thrownText().contains(ProblemProbeResource.SECRET_MESSAGE))
                    .as("the error is logged once, with its exception, in the context of the request")
                    .singleElement()
                    .extracting(CapturedLogs.Line::requestId)
                    .isEqualTo(requestId);
        }
    }

    @Test
    void databaseErrorIsLoggedWithTheRequestIdButWithoutTheDatabaseMessage() {
        try (CapturedLogs logs = CapturedLogs.install()) {
            Response response = given().when().get("/test/problems/database-failure");

            String requestId = response.header(REQUEST_ID);
            assertThat(requestId).as("X-Request-Id header").isNotBlank();
            assertThat(logs.lines())
                    .filteredOn(line -> requestId.equals(line.requestId()))
                    .as("log lines of the request")
                    .isNotEmpty()
                    .allSatisfy(line -> assertThat(line.message() + line.thrownText())
                            .doesNotContain(ProblemProbeResource.MISSING_TABLE));
            assertThat(logs.lines())
                    .as("no log line, of any request, carries the database message")
                    .noneSatisfy(line -> assertThat(line.message() + line.thrownText())
                            .contains(ProblemProbeResource.MISSING_TABLE));
        }
    }

    @Test
    void persistenceErrorIsLoggedWithTheRequestIdButWithoutItsMessage() {
        try (CapturedLogs logs = CapturedLogs.install()) {
            Response response = given().when().get("/test/problems/persistence-failure");

            assertProblem(response, 500, "Internal Server Error", "/test/problems/persistence-failure");
            String requestId = response.header(REQUEST_ID);
            assertThat(logs.lines())
                    .filteredOn(line -> requestId.equals(line.requestId()))
                    .as("log lines of the request")
                    .isNotEmpty()
                    .allSatisfy(line -> assertThat(line.message() + line.thrownText())
                            .doesNotContain(ProblemProbeResource.SECRET_MESSAGE));
        }
    }

    private static JsonPath assertProblem(Response response, int status, String title, String instance) {
        response.then()
                .statusCode(status)
                .contentType(PROBLEM_JSON);
        String requestId = response.header(REQUEST_ID);
        assertThat(requestId).as("X-Request-Id header").isNotBlank();

        JsonPath problem = response.jsonPath();
        assertThat(problem.getString("type")).isEqualTo("about:blank");
        assertThat(problem.getString("title")).isEqualTo(title);
        assertThat(problem.getInt("status")).isEqualTo(status);
        assertThat(problem.getString("detail")).isNotBlank();
        assertThat(problem.getString("instance")).isEqualTo(instance);
        assertThat(problem.getString("requestId")).isEqualTo(requestId);
        assertThat(response.asString()).doesNotContain("\tat ").doesNotContain("Exception");
        return problem;
    }
}
