package app.beverageinventory.api.http;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A protected endpoint with a missing, expired, invalid or wrong-role access
 * token (#47). Every refusal is problem details with the request id, like any
 * other error, and a 401 keeps its WWW-Authenticate challenge.
 */
@QuarkusTest
class AccessTokenIT {

    private static final String MANAGER_ONLY = "/test/access/manager-only";
    private static final String SIGNED_IN = "/test/access/signed-in";
    private static final String CHALLENGE = "WWW-Authenticate";

    private final UUID user = UUID.randomUUID();

    @Test
    void aTokenWithTheRoleIsAccepted() {
        given().auth().oauth2(TestTokens.valid(user, "manager"))
                .when().get(MANAGER_ONLY)
                .then().statusCode(200)
                .body(org.hamcrest.Matchers.equalTo(user.toString()));
    }

    @Test
    void aStaffTokenIsAcceptedWhereAnySignedInUserMayGo() {
        given().auth().oauth2(TestTokens.valid(user, "staff"))
                .when().get(SIGNED_IN)
                .then().statusCode(200)
                .body(org.hamcrest.Matchers.equalTo(user.toString()));
    }

    @Test
    void aMissingTokenIsA401Problem() {
        Response response = given().when().get(MANAGER_ONLY);

        assertUnauthorized(response, MANAGER_ONLY);
    }

    @Test
    void aMissingTokenIsA401ProblemWhereAnySignedInUserMayGo() {
        Response response = given().when().get(SIGNED_IN);

        assertUnauthorized(response, SIGNED_IN);
    }

    @Test
    void anExpiredTokenIsA401Problem() {
        Response response = given().auth().oauth2(TestTokens.expired(user, "manager"))
                .when().get(MANAGER_ONLY);

        assertUnauthorized(response, MANAGER_ONLY);
    }

    @Test
    void aTokenSignedWithAnotherKeyIsA401Problem() {
        Response response = given().auth().oauth2(TestTokens.signedWithAnotherKey(user, "manager"))
                .when().get(MANAGER_ONLY);

        assertUnauthorized(response, MANAGER_ONLY);
    }

    @Test
    void aTokenFromAnotherIssuerIsA401Problem() {
        Response response = given().auth().oauth2(TestTokens.fromAnotherIssuer(user, "manager"))
                .when().get(MANAGER_ONLY);

        assertUnauthorized(response, MANAGER_ONLY);
    }

    @Test
    void aMalformedTokenIsA401Problem() {
        Response response = given().auth().oauth2("not-a-jwt")
                .when().get(MANAGER_ONLY);

        assertUnauthorized(response, MANAGER_ONLY);
    }

    @Test
    void aTokenWithTheWrongRoleIsA403Problem() {
        Response response = given().auth().oauth2(TestTokens.valid(user, "staff"))
                .when().get(MANAGER_ONLY);

        assertProblem(response, 403, "Forbidden", MANAGER_ONLY);
        assertThat(response.header(CHALLENGE)).as("no challenge on a 403").isNull();
    }

    /**
     * Authentication is not proactive: a public endpoint ignores the token, so
     * a stale token left in a client does not block the ping or the login.
     */
    @Test
    void anExpiredTokenDoesNotBlockAPublicEndpoint() {
        given().auth().oauth2(TestTokens.expired(user, "manager"))
                .when().get("/api/ping")
                .then().statusCode(200);
    }

    @Test
    void anInvalidTokenDoesNotBlockTheHealthCheck() {
        given().auth().oauth2("not-a-jwt")
                .when().get("/q/health")
                .then().statusCode(200);
    }

    private static void assertUnauthorized(Response response, String path) {
        assertProblem(response, 401, "Unauthorized", path);
        assertThat(response.header(CHALLENGE)).as(CHALLENGE + " header").startsWith("Bearer");
    }
}
