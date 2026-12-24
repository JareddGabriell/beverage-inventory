package app.beverageinventory.api.staff;

import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.api.http.CapturedLogs;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Invites (#52) are logged by invite and user id only: no line carries a
 * code or a part of one, a name, a username, a password or a token
 * (security.md), whether the request succeeds or is refused.
 */
@QuarkusTest
class StaffInviteLogsIT {

    private static final String NEW_NAME = "Pessoa Convidada";

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    private TestUsers users;
    private StaffRequests requests;

    @BeforeEach
    void open() {
        users = TestUsers.open(dataSource, hashes);
        requests = new StaffRequests(dataSource);
    }

    @AfterEach
    void close() throws SQLException {
        requests.close();
        users.close();
    }

    @Test
    void invitesLogNoCodeAndNoPersonalData() throws SQLException {
        String staffUsername = TestUsers.uniqueUsername("equipe");
        String staffPassword = TestUsers.randomPassword();
        UUID staff = users.create(staffUsername, staffPassword, "staff", true);
        String newUsername = TestUsers.uniqueUsername("convidada");
        String newPassword = TestUsers.randomPassword();
        String resetPassword = TestUsers.randomPassword();
        UUID newId = UUID.randomUUID();
        users.deleteAfterwards(newId);
        List<String> secrets = new ArrayList<>(List.of(staffUsername, staffPassword, newUsername,
                newUsername.toUpperCase(Locale.ROOT), newPassword, resetPassword, NEW_NAME, TestUsers.NAME));

        List<CapturedLogs.Line> lines;
        try (CapturedLogs logs = CapturedLogs.install()) {
            String code = requests.newStaffInvite();
            String reset = requests.resetInvite(staff);
            String wrong = StaffRequests.wrongSecretOf(code);
            secrets.addAll(partsOf(code));
            secrets.addAll(partsOf(reset));
            secrets.add(wrong.replace("-", ""));
            StaffRequests.check("not-a-code").then().statusCode(400);
            StaffRequests.check(wrong).then().statusCode(400);
            StaffRequests.check(code).then().statusCode(200);
            StaffRequests.check(reset).then().statusCode(200);
            StaffRequests.redeemNew(code, UUID.randomUUID(), NEW_NAME, staffUsername.toUpperCase(Locale.ROOT),
                    newPassword).then().statusCode(409);
            Response created = StaffRequests.redeemNew(code, newId, NEW_NAME, newUsername, newPassword);
            created.then().statusCode(200);
            Response resetSession = StaffRequests.redeemReset(reset, resetPassword);
            resetSession.then().statusCode(200);
            StaffRequests.list(StaffRequests.managerToken()).then().statusCode(200);
            StaffRequests.deactivate(StaffRequests.managerToken(), staff).then().statusCode(204);
            for (Response session : List.of(created, resetSession)) {
                secrets.add(session.jsonPath().getString("accessToken"));
                secrets.add(session.jsonPath().getString("refreshToken"));
            }
            lines = logs.lines();
        }

        assertThat(lines).extracting(CapturedLogs.Line::message)
                .contains("Invite code refused: not an invite code", "Staff member " + staff
                        + " deactivated: every refresh token family revoked");
        for (String secret : secrets) {
            assertThat(lines).allSatisfy(line -> {
                assertThat(line.message()).doesNotContain(secret);
                assertThat(line.thrownText()).doesNotContain(secret);
            });
        }
    }

    /**
     * The code as typed, without hyphens, and its secret alone. Not the
     * lookup alone: 4 capital letters may well be a word of another log line.
     */
    private static List<String> partsOf(String code) {
        String plain = code.replace("-", "");
        return List.of(code, plain, plain.substring(4));
    }
}
