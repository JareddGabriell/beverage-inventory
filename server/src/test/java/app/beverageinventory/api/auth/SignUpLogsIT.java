package app.beverageinventory.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.SignUpRequests.Applicant;
import app.beverageinventory.api.http.CapturedLogs;
import app.beverageinventory.service.auth.PasswordHashes;
import app.beverageinventory.service.signup.ManagerInstallCode;
import app.beverageinventory.service.signup.OpenSignUp;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The logs of the sign-up (#50): the install code line is the one secret
 * written to the log, only while no manager exists, and no other line
 * carries an email, a username, a name, a password, a code or a token.
 */
@QuarkusTest
class SignUpLogsIT {

    private static final Pattern SIX_DIGITS = Pattern.compile("\\b\\d{6}\\b");

    @Inject
    ManagerInstallCode installCode;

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
    }

    @AfterEach
    void close() throws SQLException {
        users.close();
        try (Connection connection = dataSource.getConnection(); Statement delete = connection.createStatement()) {
            delete.executeUpdate("DELETE FROM manager_sign_up");
        }
        OpenSignUp.reopen(installCode);
    }

    @Test
    void theWholeSignUpLogsNoSecretAndNoPersonalData() {
        String install = OpenSignUp.openAndReadCode(installCode);
        Applicant applicant = Applicant.invented();
        users.deleteAfterwards(applicant.id());
        List<String> secrets = new ArrayList<>(List.of(install, install.replace("-", ""), applicant.email(),
                applicant.username(), applicant.name(), applicant.password()));

        List<CapturedLogs.Line> lines;
        try (CapturedLogs logs = CapturedLogs.install()) {
            SignUpRequests.start(applicant, "AAAA-AAAA-AAAA-AAAA-AAAA").then().statusCode(403);
            SignUpRequests.start(applicant, install).then().statusCode(204);
            String code = sentCode(applicant);
            secrets.add(code);
            String wrong = String.format("%06d", (Integer.parseInt(code) + 1) % 1_000_000);
            secrets.add(wrong);
            SignUpRequests.confirm(applicant.id(), wrong).then().statusCode(400);
            Response session = SignUpRequests.confirm(applicant.id(), code);
            session.then().statusCode(200);
            secrets.add(session.jsonPath().getString("accessToken"));
            secrets.add(session.jsonPath().getString("refreshToken"));
            SignUpRequests.start(Applicant.invented(), install).then().statusCode(409);
            lines = logs.lines();
        }

        assertThat(lines).as("the sign-up logs something").isNotEmpty();
        for (String secret : secrets) {
            assertThat(lines)
                    .as("log lines that carry a secret or personal data")
                    .noneMatch(line -> line.message().contains(secret) || line.thrownText().contains(secret));
        }
    }

    @Test
    void afterTheSignUpOpeningWritesNoInstallCode() {
        String install = OpenSignUp.openAndReadCode(installCode);
        Applicant applicant = Applicant.invented();
        users.deleteAfterwards(applicant.id());
        SignUpRequests.start(applicant, install).then().statusCode(204);
        SignUpRequests.confirm(applicant.id(), sentCode(applicant)).then().statusCode(200);

        try (CapturedLogs logs = CapturedLogs.install()) {
            installCode.matches(install);
            OpenSignUp.reopen(installCode);

            assertThat(logs.lines()).noneMatch(line -> line.message().contains("Install code"));
        }
    }

    private String sentCode(Applicant applicant) {
        Matcher digits = SIX_DIGITS.matcher(mailbox.getMailMessagesSentTo(applicant.email()).getLast().getText());
        assertThat(digits.find()).isTrue();
        return digits.group();
    }
}
