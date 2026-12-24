package app.beverageinventory.api.staff;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.http.TestTokens;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.sql.DataSource;

/**
 * The staff endpoints of #52 as the app calls them, for the *IT tests, and
 * the cleanup of the invites a test creates. Values are invented and need no
 * JSON escaping.
 *
 * <p>The manager endpoints need only a manager's token, not a manager row:
 * the tests sign one for a random id, so no test collides with the one
 * manager the database allows.
 */
final class StaffRequests implements AutoCloseable {

    static final String STAFF = "/staff";
    static final String INVITES = "/staff/invites";
    static final String CHECK = "/auth/invite/check";
    static final String REDEEM = "/auth/invite/redeem";
    static final String LOGIN = "/auth/login";
    static final String REFRESH = "/auth/refresh";

    private final DataSource dataSource;
    private final List<String> lookups = new ArrayList<>();

    StaffRequests(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    static String managerToken() {
        return TestTokens.valid(UUID.randomUUID(), "manager");
    }

    static String staffToken() {
        return TestTokens.valid(UUID.randomUUID(), "staff");
    }

    static String deactivatePath(UUID staffId) {
        return STAFF + "/" + staffId + "/deactivate";
    }

    /** POST /staff/invites with the token; a null staff id asks for a new-staff invite. */
    Response createInvite(String token, UUID staffId) {
        Map<String, String> body = new LinkedHashMap<>();
        if (staffId != null) {
            body.put("staffId", staffId.toString());
        }
        Response response = authorized(token).contentType(ContentType.JSON).body(json(body)).when().post(INVITES);
        String code = response.statusCode() == 201 ? response.jsonPath().getString("code") : null;
        if (code != null) {
            lookups.add(code.replace("-", "").substring(0, 4));
        }
        return response;
    }

    /** A new-staff invite created by a manager; returns its code. */
    String newStaffInvite() {
        Response response = createInvite(managerToken(), null);
        response.then().statusCode(201);
        return response.jsonPath().getString("code");
    }

    /** A reset invite for the staff member, created by a manager; returns its code. */
    String resetInvite(UUID staffId) {
        Response response = createInvite(managerToken(), staffId);
        response.then().statusCode(201);
        return response.jsonPath().getString("code");
    }

    static Response check(String code) {
        return post(CHECK, Map.of("code", code));
    }

    static Response redeemNew(String code, UUID id, String name, String username, String password) {
        return post(REDEEM, Map.of("code", code, "id", id.toString(), "name", name, "username", username,
                "password", password));
    }

    static Response redeemReset(String code, String password) {
        return post(REDEEM, Map.of("code", code, "password", password));
    }

    static Response list(String token) {
        return authorized(token).when().get(STAFF);
    }

    static Response deactivate(String token, UUID staffId) {
        return authorized(token).when().post(deactivatePath(staffId));
    }

    static Response login(String username, String password) {
        return post(LOGIN, Map.of("username", username, "password", password));
    }

    static Response refresh(String refreshToken) {
        return post(REFRESH, Map.of("refreshToken", refreshToken));
    }

    /** The refresh token of a new login of the user, as a device holds it. */
    static String refreshTokenOfANewLogin(String username, String password) {
        Response response = login(username, password);
        response.then().statusCode(200);
        return response.jsonPath().getString("refreshToken");
    }

    /** A wrong code with the lookup of the given one: it finds the invite, and its secret is wrong. */
    static String wrongSecretOf(String code) {
        String last = code.substring(code.length() - 1);
        return code.substring(0, code.length() - 1) + ("A".equals(last) ? "B" : "A");
    }

    static Response post(String path, Map<String, String> fields) {
        return given().contentType(ContentType.JSON).body(json(fields)).when().post(path);
    }

    private static RequestSpecification authorized(String token) {
        return given().header("Authorization", "Bearer " + token);
    }

    private static String json(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(entry -> "\"" + entry.getKey() + "\": \"" + entry.getValue() + "\"")
                .collect(Collectors.joining(", ", "{", "}"));
    }

    /** Deletes the invites the test created, redeemed or not. */
    @Override
    public void close() throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement delete = connection.prepareStatement("DELETE FROM staff_invite WHERE lookup = ?")) {
            for (String lookup : lookups) {
                delete.setString(1, lookup);
                delete.executeUpdate();
            }
        }
        lookups.clear();
    }

    static void assertCodeFormat(String code) {
        assertThat(code).matches("[A-Z2-7]{4}-[A-Z2-7]{4}-[A-Z2-7]{4}");
    }
}
