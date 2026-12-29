package app.beverageinventory.api.auth;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.SignUpRequests.Applicant;
import app.beverageinventory.service.auth.PasswordHashes;
import app.beverageinventory.service.signup.ManagerInstallCode;
import app.beverageinventory.service.signup.OpenSignUp;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.smallrye.jwt.auth.principal.JWTParser;
import io.smallrye.jwt.auth.principal.ParseException;
import io.vertx.ext.mail.MailMessage;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * POST /auth/sign-up/confirm (#50): the id of the pending sign-up and the
 * 6-digit code sent to the email. It creates the manager and returns a
 * session. The code is valid for 15 minutes, and the 5th wrong code
 * invalidates it (decided on #50, 2026-12-23).
 */
@QuarkusTest
class SignUpConfirmIT {

    private static final Duration CODE_VALIDITY = Duration.ofMinutes(15);
    private static final int MAX_CODE_ATTEMPTS = 5;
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

    @Inject
    JWTParser parser;

    private TestUsers users;
    private String installCodeValue;

    @BeforeEach
    void open() {
        users = new TestUsers(dataSource, hashes);
        installCodeValue = OpenSignUp.openAndReadCode(installCode);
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
    void theRightCodeCreatesTheManagerAndReturnsASession() throws SQLException, ParseException {
        Applicant applicant = Applicant.invented();
        String code = start(applicant);

        Response response = SignUpRequests.confirm(applicant.id(), code);

        response.then().statusCode(200).contentType(ContentType.JSON);
        JsonPath body = response.jsonPath();
        assertThat(body.getString("tokenType")).isEqualTo("Bearer");
        assertThat(body.getString("refreshToken")).isNotBlank();
        JsonWebToken token = parser.parse(body.getString("accessToken"));
        assertThat(token.getSubject()).isEqualTo(applicant.id().toString());
        assertThat(token.getGroups()).containsExactly("manager");
        assertThat(body.getMap("user")).isEqualTo(Map.of(
                "id", applicant.id().toString(), "username", applicant.username(), "role", "manager"));
        assertThat(managerRow(applicant.id())).containsExactly(
                applicant.username(), applicant.email(), null, "manager", "true");
        AuthRequests.login(applicant.username(), applicant.password()).then().statusCode(200);
        AuthRequests.refresh(body.getString("refreshToken")).then().statusCode(200);
    }

    /** An app from before #122 still sends one. */
    @Test
    void aNameSentByAnOlderAppIsIgnoredAndNotStored() throws SQLException {
        Applicant applicant = Applicant.invented();
        users.deleteAfterwards(applicant.id());
        AuthRequests.post(SignUpRequests.START, Map.of(
                "id", applicant.id().toString(),
                "installCode", OpenSignUp.openAndReadCode(installCode),
                "name", "Gerente Teste",
                "email", applicant.email(),
                "username", applicant.username(),
                "password", applicant.password())).then().statusCode(204);

        SignUpRequests.confirm(applicant.id(), lastCodeSentTo(applicant)).then().statusCode(200);

        assertThat(managerRow(applicant.id())).containsExactly(
                applicant.username(), applicant.email(), null, "manager", "true");
    }

    @Test
    void aWrongCodeIsRefusedAndTheRightOneStillWorks() {
        Applicant applicant = Applicant.invented();
        String code = start(applicant);

        Response wrong = SignUpRequests.confirm(applicant.id(), otherThan(code));

        assertProblem(wrong, 400, "Bad Request", SignUpRequests.CONFIRM);
        SignUpRequests.confirm(applicant.id(), code).then().statusCode(200);
    }

    @Test
    void anExpiredCodeIsRefused() {
        Applicant applicant = Applicant.invented();
        String code = start(applicant);
        clock.advance(CODE_VALIDITY);

        assertProblem(SignUpRequests.confirm(applicant.id(), code), 410, "Gone", SignUpRequests.CONFIRM);
        assertThat(managerCount()).isZero();
    }

    @Test
    void theFifthWrongCodeInvalidatesIt() {
        Applicant applicant = Applicant.invented();
        String code = start(applicant);
        for (int i = 1; i < MAX_CODE_ATTEMPTS; i++) {
            assertProblem(SignUpRequests.confirm(applicant.id(), otherThan(code)), 400, "Bad Request",
                    SignUpRequests.CONFIRM);
        }

        assertProblem(SignUpRequests.confirm(applicant.id(), otherThan(code)), 429, "Too Many Requests",
                SignUpRequests.CONFIRM);
        assertProblem(SignUpRequests.confirm(applicant.id(), code), 429, "Too Many Requests", SignUpRequests.CONFIRM);
        assertThat(managerCount()).isZero();
    }

    @Test
    void aNewStartGivesTheNewCodeFiveAttemptsAgain() {
        Applicant applicant = Applicant.invented();
        String first = start(applicant);
        for (int i = 0; i < MAX_CODE_ATTEMPTS; i++) {
            SignUpRequests.confirm(applicant.id(), otherThan(first));
        }

        String second = start(applicant);

        SignUpRequests.confirm(applicant.id(), second).then().statusCode(200);
    }

    @Test
    void theSignUpOfAnotherStartIsGone() {
        Applicant replaced = Applicant.invented();
        String code = start(replaced);
        start(Applicant.invented());

        assertProblem(SignUpRequests.confirm(replaced.id(), code), 410, "Gone", SignUpRequests.CONFIRM);
    }

    @Test
    void anUnknownSignUpIsGone() {
        assertProblem(SignUpRequests.confirm(UUID.randomUUID(), "123456"), 410, "Gone", SignUpRequests.CONFIRM);
    }

    @Test
    void aCodeThatIsNotSixDigitsIsAnInvalidField() {
        JsonPath problem = assertProblem(SignUpRequests.confirm(UUID.randomUUID(), "12345a"), 400, "Bad Request",
                SignUpRequests.CONFIRM);

        assertThat(problem.getList("errors.field", String.class)).containsExactly("code");
    }

    @Test
    void afterTheSignUpBothEndpointsAreClosedAndTheInstallCodeStopsWorking() {
        Applicant applicant = Applicant.invented();
        String code = start(applicant);
        SignUpRequests.confirm(applicant.id(), code).then().statusCode(200);

        assertProblem(SignUpRequests.confirm(applicant.id(), code), 409, "Conflict", SignUpRequests.CONFIRM);
        assertProblem(SignUpRequests.start(Applicant.invented(), installCodeValue), 409, "Conflict",
                SignUpRequests.START);
        assertThat(installCode.matches(installCodeValue)).as("the generated install code").isFalse();
    }

    @Test
    void twoConcurrentConfirmationsCreateOneManager() throws Exception {
        Applicant applicant = Applicant.invented();
        String code = start(applicant);
        CountDownLatch ready = new CountDownLatch(2);
        Callable<Integer> confirm = () -> {
            ready.countDown();
            ready.await();
            return SignUpRequests.confirm(applicant.id(), code).statusCode();
        };

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = pool.invokeAll(List.of(confirm, confirm), 60, TimeUnit.SECONDS);
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(managerCount()).isEqualTo(1);
    }

    /** Starts the sign-up, registers its manager for deletion, and returns the code from the email. */
    private String start(Applicant applicant) {
        users.deleteAfterwards(applicant.id());
        int before = mailbox.getMailMessagesSentTo(applicant.email()).size();
        SignUpRequests.start(applicant, installCodeValue).then().statusCode(204);
        List<MailMessage> received = mailbox.getMailMessagesSentTo(applicant.email());
        assertThat(received).hasSize(before + 1);
        return lastCodeSentTo(applicant);
    }

    private String lastCodeSentTo(Applicant applicant) {
        Matcher digits = SIX_DIGITS.matcher(mailbox.getMailMessagesSentTo(applicant.email()).getLast().getText());
        assertThat(digits.find()).isTrue();
        return digits.group();
    }

    private static String otherThan(String code) {
        return String.format("%06d", (Integer.parseInt(code) + 1) % 1_000_000);
    }

    private List<String> managerRow(UUID id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(
                        "SELECT username, email, name, role, active FROM app_user WHERE id = ?")) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) {
                    throw new AssertionError("no manager row with the id of the sign-up");
                }
                return Arrays.asList(row.getString(1), row.getString(2), row.getString(3), row.getString(4),
                        Boolean.toString(row.getBoolean(5)));
            }
        }
    }

    private long managerCount() {
        try (Connection connection = dataSource.getConnection();
                Statement select = connection.createStatement();
                ResultSet row = select.executeQuery("SELECT count(*) FROM app_user WHERE role = 'manager'")) {
            return row.next() ? row.getLong(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
