package app.beverageinventory.api.auth;

import io.restassured.response.Response;
import java.util.Map;
import java.util.UUID;

/** The sign-up endpoints of #50 as the app calls them, for the *IT tests. Values are invented. */
final class SignUpRequests {

    static final String START = "/auth/sign-up";
    static final String CONFIRM = "/auth/sign-up/confirm";

    private SignUpRequests() {
    }

    /** A sign-up with invented, unique values; the password is random (testing.md). */
    record Applicant(UUID id, String name, String email, String username, String password) {

        static Applicant invented() {
            String unique = UUID.randomUUID().toString().substring(0, 8);
            return new Applicant(UUID.randomUUID(), "Gerente Teste " + unique, "gerente-" + unique + "@example.com",
                    "gerente-" + unique, TestUsers.randomPassword());
        }
    }

    static Response start(Applicant applicant, String installCode) {
        return AuthRequests.post(START, Map.of(
                "id", applicant.id().toString(),
                "installCode", installCode,
                "name", applicant.name(),
                "email", applicant.email(),
                "username", applicant.username(),
                "password", applicant.password()));
    }

    static Response confirm(UUID id, String code) {
        return AuthRequests.post(CONFIRM, Map.of("id", id.toString(), "code", code));
    }
}
