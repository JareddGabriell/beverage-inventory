package app.beverageinventory.api.auth;

import static app.beverageinventory.api.auth.PasswordResetRequests.awaitCode;
import static app.beverageinventory.api.auth.PasswordResetRequests.otherThan;
import static app.beverageinventory.api.auth.PasswordResetRequests.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.http.CapturedLogs;
import app.beverageinventory.api.http.ProblemAssertions;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.mailer.MockMailbox;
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
 * The logs of the password reset (#51): no line carries an email, a code, a
 * password or a token, and the line of the email sent in the background
 * carries the request id of the start that asked for it.
 */
@QuarkusTest
class PasswordResetLogsIT {

    @Inject
    MockMailbox mailbox;

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    private TestUsers users;

    @BeforeEach
    void open() {
        users = new TestUsers(dataSource, hashes);
        mailbox.clear();
    }

    @AfterEach
    void close() throws SQLException {
        users.close();
    }

    @Test
    void theWholeResetLogsNoSecretAndNoPersonalData() throws SQLException {
        String username = TestUsers.uniqueUsername("gerente");
        String oldPassword = TestUsers.randomPassword();
        String email = uniqueEmail("gerente");
        String unknown = uniqueEmail("ninguem");
        String newPassword = TestUsers.randomPassword();
        UUID managerId = users.create(username, oldPassword, "manager", true, email);
        List<String> secrets = new ArrayList<>(List.of(email, email.toUpperCase(Locale.ROOT), unknown, username,
                oldPassword, newPassword));

        List<CapturedLogs.Line> lines;
        String startRequestId;
        try (CapturedLogs logs = CapturedLogs.install()) {
            PasswordResetRequests.start(unknown).then().statusCode(204);
            Response start = PasswordResetRequests.start(email);
            start.then().statusCode(204);
            startRequestId = start.header(ProblemAssertions.REQUEST_ID);
            String code = awaitCode(mailbox, email, 1);
            String wrong = otherThan(code);
            secrets.add(code);
            secrets.add(wrong);
            PasswordResetRequests.confirm(unknown, code, newPassword).then().statusCode(400);
            PasswordResetRequests.confirm(email, wrong, newPassword).then().statusCode(400);
            Response confirm = PasswordResetRequests.confirm(email, code, newPassword);
            confirm.then().statusCode(200);
            secrets.add(confirm.jsonPath().getString("accessToken"));
            secrets.add(confirm.jsonPath().getString("refreshToken"));
            lines = logs.lines();
        }

        for (String secret : secrets) {
            assertThat(lines).allSatisfy(line -> {
                assertThat(line.message()).doesNotContain(secret);
                assertThat(line.thrownText()).doesNotContain(secret);
            });
        }
        assertThat(lines).filteredOn(line -> line.message().equals("Password reset code sent to user " + managerId))
                .singleElement()
                .extracting(CapturedLogs.Line::requestId)
                .isEqualTo(startRequestId);
    }
}
