package app.beverageinventory.api.auth;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.SignUpRequests.Applicant;
import app.beverageinventory.service.auth.PasswordHashes;
import app.beverageinventory.service.email.EmailTemplates;
import app.beverageinventory.service.signup.ManagerInstallCode;
import app.beverageinventory.service.signup.OpenSignUp;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.vertx.ext.mail.MailMessage;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * POST /auth/sign-up (#50): the install code, name, email, username and
 * password of the manager-to-be; the server sends a 6-digit code to the email,
 * valid for 15 minutes. 5 wrong install codes in a row lock the start for 15
 * minutes (decided on #50, 2026-12-23).
 */
@QuarkusTest
class SignUpStartIT {

    private static final Duration CODE_VALIDITY = Duration.ofMinutes(15);
    private static final Duration LOCK = Duration.ofMinutes(15);
    private static final Pattern SIX_DIGITS = Pattern.compile("\\b\\d{6}\\b");

    @Inject
    ManagerInstallCode installCode;

    @Inject
    MockMailbox mailbox;

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    @Inject
    TestClock clock;

    private TestUsers users;
    private String code;

    @BeforeEach
    void open() {
        users = new TestUsers(dataSource, hashes);
        code = OpenSignUp.openAndReadCode(installCode);
    }

    @AfterEach
    void close() throws SQLException {
        clock.reset();
        users.close();
        try (Connection connection = dataSource.getConnection(); Statement delete = connection.createStatement()) {
            delete.executeUpdate("DELETE FROM manager_sign_up");
        }
        OpenSignUp.reopen(installCode);
    }

    @Test
    void aStartSendsASixDigitCodeToTheEmail() {
        Applicant applicant = Applicant.invented();

        SignUpRequests.start(applicant, code).then().statusCode(204);

        List<MailMessage> received = mailbox.getMailMessagesSentTo(applicant.email());
        assertThat(received).hasSize(1);
        MailMessage message = received.getFirst();
        Matcher digits = SIX_DIGITS.matcher(message.getText());
        assertThat(digits.find()).as(message.getText()).isTrue();
        var expected = EmailTemplates.signUpCode(digits.group(), CODE_VALIDITY);
        assertThat(message.getSubject()).isEqualTo(expected.subject());
        assertThat(message.getText()).isEqualTo(expected.text());
    }

    @Test
    void eachStartSendsANewCode() {
        Applicant applicant = Applicant.invented();

        SignUpRequests.start(applicant, code).then().statusCode(204);
        SignUpRequests.start(applicant, code).then().statusCode(204);

        List<MailMessage> received = mailbox.getMailMessagesSentTo(applicant.email());
        assertThat(received).hasSize(2);
        assertThat(sentCode(received.get(0))).isNotEqualTo(sentCode(received.get(1)));
    }

    @Test
    void theInstallCodeIsAcceptedWhateverItsCaseHyphensAndSpaces() {
        SignUpRequests.start(Applicant.invented(), code.replace("-", " ").toLowerCase(java.util.Locale.ROOT))
                .then().statusCode(204);
    }

    @Test
    void aWrongInstallCodeIsRefusedAndSendsNothing() {
        Applicant applicant = Applicant.invented();

        Response response = SignUpRequests.start(applicant, "AAAA-AAAA-AAAA-AAAA-AAAA");

        assertProblem(response, 403, "Forbidden", SignUpRequests.START);
        assertThat(mailbox.getMailMessagesSentTo(applicant.email())).isEmpty();
        // A right code afterwards still works, and starts the count again.
        SignUpRequests.start(applicant, code).then().statusCode(204);
    }

    @Test
    void fiveWrongInstallCodesInARowLockTheStartForFifteenMinutes() {
        Applicant applicant = Applicant.invented();
        for (int i = 0; i < 5; i++) {
            assertProblem(SignUpRequests.start(applicant, "AAAA-AAAA-AAAA-AAAA-AAAA"), 403, "Forbidden",
                    SignUpRequests.START);
        }

        Response locked = SignUpRequests.start(applicant, code);

        assertProblem(locked, 429, "Too Many Requests", SignUpRequests.START);
        assertThat(Long.parseLong(locked.header("Retry-After"))).isBetween(LOCK.toSeconds() - 5, LOCK.toSeconds());
        assertThat(mailbox.getMailMessagesSentTo(applicant.email())).isEmpty();

        clock.advance(LOCK);
        SignUpRequests.start(applicant, code).then().statusCode(204);
    }

    @Test
    void onceAManagerExistsTheStartIsClosed() throws SQLException {
        users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", true);
        Applicant applicant = Applicant.invented();

        Response response = SignUpRequests.start(applicant, code);

        JsonPath problem = assertProblem(response, 409, "Conflict", SignUpRequests.START);
        assertThat(problem.getString("detail")).contains("manager already exists");
        assertThat(mailbox.getMailMessagesSentTo(applicant.email())).isEmpty();
    }

    @Test
    void invalidFieldsAreListed() {
        Applicant invalid = new Applicant(java.util.UUID.randomUUID(), "Gerente Teste", "not-an-email",
                TestUsers.uniqueUsername("gerente"), "short");

        JsonPath problem = assertProblem(SignUpRequests.start(invalid, code), 400, "Bad Request", SignUpRequests.START);

        assertThat(problem.getList("errors.field", String.class)).containsExactly("email", "password");
    }

    private static String sentCode(MailMessage message) {
        Matcher digits = SIX_DIGITS.matcher(message.getText());
        assertThat(digits.find()).as(message.getText()).isTrue();
        return digits.group();
    }
}
