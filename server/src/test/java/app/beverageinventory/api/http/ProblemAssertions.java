package app.beverageinventory.api.http;

import static org.assertj.core.api.Assertions.assertThat;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;

/** Checks that a response is RFC 9457 problem details with the request id, as every error must be. */
public final class ProblemAssertions {

    public static final String PROBLEM_JSON = "application/problem+json";
    public static final String REQUEST_ID = "X-Request-Id";

    private ProblemAssertions() {
    }

    /**
     * Asserts the status, the content type and the problem members, and that
     * the {@code requestId} member is the X-Request-Id header.
     *
     * @return the problem, for checks of its other members
     */
    public static JsonPath assertProblem(Response response, int status, String title, String instance) {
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
