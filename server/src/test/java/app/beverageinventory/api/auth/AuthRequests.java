package app.beverageinventory.api.auth;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.util.Map;
import java.util.stream.Collectors;

/** The auth endpoints as the app calls them, for the *IT tests. Values are invented and need no JSON escaping. */
final class AuthRequests {

    static final String LOGIN = "/auth/login";
    static final String REFRESH = "/auth/refresh";
    static final String LOGOUT = "/auth/logout";

    private AuthRequests() {
    }

    static Response login(String username, String password) {
        return post(LOGIN, Map.of("username", username, "password", password));
    }

    static Response refresh(String refreshToken) {
        return post(REFRESH, Map.of("refreshToken", refreshToken));
    }

    static Response logout(String refreshToken) {
        return post(LOGOUT, Map.of("refreshToken", refreshToken));
    }

    static Response post(String path, Map<String, String> fields) {
        return given().contentType(ContentType.JSON)
                .body(fields.entrySet().stream()
                        .map(entry -> "\"" + entry.getKey() + "\": \"" + entry.getValue() + "\"")
                        .collect(Collectors.joining(", ", "{", "}")))
                .when().post(path);
    }
}
