package app.beverageinventory.api.staff;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static app.beverageinventory.api.staff.StaffSignUpRequests.otherThan;
import static app.beverageinventory.api.staff.StaffSignUpRequests.startAndReadCode;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestClock;
import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.api.staff.StaffSignUpRequests.Newcomer;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.smallrye.jwt.auth.principal.JWTParser;
import io.smallrye.jwt.auth.principal.ParseException;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A new-staff invite is redeemed in two steps (#137). POST
 * /auth/invite/sign-up takes the invite code and the account, and emails a
 * 6-digit code; POST /auth/invite/sign-up/confirm takes the id and that code,
 * creates the account, uses the invite up and returns a session. The code has
 * the rules of the manager's: 15 minutes, 5 attempts, and a new start
 * replaces it. One invite sends at most 5 emails.
 */
@QuarkusTest
class StaffSignUpIT {

    private static final Duration CODE_VALIDITY = Duration.ofMinutes(15);
    private static final Duration INVITE_VALIDITY = Duration.ofDays(3);
    private static final int MAX_CODE_ATTEMPTS = 5;
    private static final int MAX_EMAILS = 5;
    private static final int MAX_WRONG_INVITE_CODES = 5;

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
    private StaffRequests requests;

    @BeforeEach
    void open() {
        users = TestUsers.open(dataSource, hashes);
        requests = new StaffRequests(dataSource);
        mailbox.clear();
    }

    @AfterEach
    void close() throws SQLException {
        clock.reset();
        requests.close();
        users.close();
    }

    @Test
    void theRightCodeCreatesTheStaffAccountAndReturnsItsSession() throws ParseException, SQLException {
        String invite = requests.newStaffInvite();
        Newcomer newcomer = newcomer();
        String code = startAndReadCode(mailbox, invite, newcomer);

        Response response = StaffSignUpRequests.confirm(newcomer.id(), code);

        response.then().statusCode(200).contentType(ContentType.JSON);
        JsonPath body = response.jsonPath();
        JsonWebToken token = parser.parse(body.getString("accessToken"));
        assertThat(token.getSubject()).isEqualTo(newcomer.id().toString());
        assertThat(token.getGroups()).containsExactly("staff");
        assertThat(body.getMap("user")).isEqualTo(
                Map.of("id", newcomer.id().toString(), "username", newcomer.username(), "role", "staff"));
        assertThat(response.asString()).doesNotContain(newcomer.email());
        assertThat(token.getClaimNames()).doesNotContain("email");
        assertThat(rowOf(newcomer.id())).containsExactly(
                newcomer.username(), newcomer.email(), null, "staff", "true");
        StaffRequests.refresh(body.getString("refreshToken")).then().statusCode(200);
        StaffRequests.login(newcomer.username(), newcomer.password()).then().statusCode(200);
        assertThat(StaffRequests.list(StaffRequests.managerToken()).asString())
                .contains(newcomer.username()).doesNotContain("@example.com");
    }

    @Test
    void theStartCreatesNoAccountAndLeavesTheInviteUsable() {
        String invite = requests.newStaffInvite();
        Newcomer newcomer = newcomer();

        startAndReadCode(mailbox, invite, newcomer);

        StaffRequests.login(newcomer.username(), newcomer.password()).then().statusCode(401);
        StaffRequests.check(invite).then().statusCode(200);
    }

    @Test
    void theEmailIsTheOneForStaff() {
        Newcomer newcomer = newcomer();

        startAndReadCode(mailbox, requests.newStaffInvite(), newcomer);

        assertThat(mailbox.getMailMessagesSentTo(newcomer.email()).getLast().getText())
                .contains("cadastro da equipe").doesNotContain("gerente");
    }

    @Test
    void theConfirmationUsesTheInviteUp() {
        String invite = requests.newStaffInvite();
        Newcomer newcomer = newcomer();
        String code = startAndReadCode(mailbox, invite, newcomer);
        StaffSignUpRequests.confirm(newcomer.id(), code).then().statusCode(200);

        assertInviteRefused(StaffSignUpRequests.start(invite, newcomer()));
        assertProblem(StaffRequests.check(invite), 400, "Bad Request", StaffRequests.CHECK);
        assertProblem(StaffSignUpRequests.confirm(newcomer.id(), code), 410, "Gone", StaffSignUpRequests.CONFIRM);
    }

    @Test
    void aWrongEmailCanBeStartedAgainWithTheSameInvite() throws SQLException {
        String invite = requests.newStaffInvite();
        Newcomer mistyped = newcomer();
        String replaced = startAndReadCode(mailbox, invite, mistyped);
        Newcomer corrected = mistyped.withEmail("certo-" + mistyped.email());

        String code = startAndReadCode(mailbox, invite, corrected);

        if (!replaced.equals(code)) {
            assertProblem(StaffSignUpRequests.confirm(mistyped.id(), replaced), 400, "Bad Request",
                    StaffSignUpRequests.CONFIRM);
        }
        StaffSignUpRequests.confirm(corrected.id(), code).then().statusCode(200);
        assertThat(rowOf(corrected.id())).contains(corrected.email());
    }

    @Test
    void aWrongCodeIsRefusedAndTheRightOneStillWorks() {
        Newcomer newcomer = newcomer();
        String code = startAndReadCode(mailbox, requests.newStaffInvite(), newcomer);

        assertProblem(StaffSignUpRequests.confirm(newcomer.id(), otherThan(code)), 400, "Bad Request",
                StaffSignUpRequests.CONFIRM);

        StaffSignUpRequests.confirm(newcomer.id(), code).then().statusCode(200);
    }

    @Test
    void anExpiredCodeIsGoneAndTheInviteStillWorks() {
        String invite = requests.newStaffInvite();
        Newcomer newcomer = newcomer();
        String code = startAndReadCode(mailbox, invite, newcomer);
        clock.advance(CODE_VALIDITY);

        assertProblem(StaffSignUpRequests.confirm(newcomer.id(), code), 410, "Gone", StaffSignUpRequests.CONFIRM);

        String another = startAndReadCode(mailbox, invite, newcomer);
        StaffSignUpRequests.confirm(newcomer.id(), another).then().statusCode(200);
    }

    @Test
    void theFifthWrongCodeInvalidatesItAndANewStartGivesFiveAttemptsAgain() {
        String invite = requests.newStaffInvite();
        Newcomer newcomer = newcomer();
        String code = startAndReadCode(mailbox, invite, newcomer);
        for (int i = 1; i < MAX_CODE_ATTEMPTS; i++) {
            assertProblem(StaffSignUpRequests.confirm(newcomer.id(), otherThan(code)), 400, "Bad Request",
                    StaffSignUpRequests.CONFIRM);
        }
        assertLocked(StaffSignUpRequests.confirm(newcomer.id(), otherThan(code)), StaffSignUpRequests.CONFIRM);
        assertLocked(StaffSignUpRequests.confirm(newcomer.id(), code), StaffSignUpRequests.CONFIRM);

        String another = startAndReadCode(mailbox, invite, newcomer);

        StaffSignUpRequests.confirm(newcomer.id(), another).then().statusCode(200);
    }

    @Test
    void anUnknownSignUpIsGone() {
        assertProblem(StaffSignUpRequests.confirm(UUID.randomUUID(), "123456"), 410, "Gone",
                StaffSignUpRequests.CONFIRM);
    }

    @Test
    void ofTwoPhonesThatStartWithOneInviteOnlyTheLastOneCanConfirm() {
        String invite = requests.newStaffInvite();
        Newcomer first = newcomer();
        Newcomer second = newcomer();
        String firstCode = startAndReadCode(mailbox, invite, first);
        String secondCode = startAndReadCode(mailbox, invite, second);

        assertProblem(StaffSignUpRequests.confirm(first.id(), firstCode), 410, "Gone", StaffSignUpRequests.CONFIRM);
        StaffSignUpRequests.confirm(second.id(), secondCode).then().statusCode(200);
    }

    @Test
    void twoStartsAtOnceWithOneInviteLeaveOneSignUpThatCanBeConfirmed() throws Exception {
        String invite = requests.newStaffInvite();
        Newcomer first = newcomer();
        Newcomer second = newcomer();

        assertThat(atOnce(() -> StaffSignUpRequests.start(invite, first).statusCode(),
                () -> StaffSignUpRequests.start(invite, second).statusCode())).containsExactly(204, 204);

        List<Integer> statuses = new ArrayList<>();
        for (Newcomer newcomer : List.of(first, second)) {
            String code = StaffSignUpRequests.lastCode(mailbox, newcomer.email());
            statuses.add(StaffSignUpRequests.confirm(newcomer.id(), code).statusCode());
        }
        assertThat(statuses).containsExactlyInAnyOrder(200, 410);
    }

    @Test
    void twoConfirmationsAtOnceCreateOneAccount() throws Exception {
        Newcomer newcomer = newcomer();
        String code = startAndReadCode(mailbox, requests.newStaffInvite(), newcomer);
        Callable<Integer> confirm = () -> StaffSignUpRequests.confirm(newcomer.id(), code).statusCode();

        assertThat(atOnce(confirm, confirm)).containsExactlyInAnyOrder(200, 410);
    }

    @Test
    void aTakenUsernameIsAConflictThatNamesTheFieldAndSendsNothing() throws SQLException {
        String taken = TestUsers.uniqueUsername("equipe");
        users.create(taken, TestUsers.randomPassword(), "staff", true);
        String invite = requests.newStaffInvite();
        Newcomer newcomer = newcomer();

        assertTaken("username", StaffSignUpRequests.start(invite,
                newcomer.withUsername(taken.toUpperCase(Locale.ROOT))), StaffSignUpRequests.START);

        assertThat(mailbox.getMailMessagesSentTo(newcomer.email())).isEmpty();
        StaffSignUpRequests.confirm(newcomer.id(), startAndReadCode(mailbox, invite, newcomer))
                .then().statusCode(200);
    }

    @Test
    void aTakenEmailIsAConflictThatNamesTheFieldAndSendsNothing() throws SQLException {
        String taken = TestUsers.uniqueUsername("email") + "@example.com";
        users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true, taken);
        String invite = requests.newStaffInvite();
        Newcomer newcomer = newcomer();

        assertTaken("email", StaffSignUpRequests.start(invite,
                newcomer.withEmail(taken.toUpperCase(Locale.ROOT))), StaffSignUpRequests.START);

        assertThat(mailbox.getTotalMessagesSent()).isZero();
        StaffSignUpRequests.confirm(newcomer.id(), startAndReadCode(mailbox, invite, newcomer))
                .then().statusCode(200);
    }

    @Test
    void aUsernameTakenAfterTheStartIsAConflictAndTheInviteStillWorks() throws SQLException {
        String invite = requests.newStaffInvite();
        Newcomer newcomer = newcomer();
        String code = startAndReadCode(mailbox, invite, newcomer);
        users.create(newcomer.username(), TestUsers.randomPassword(), "staff", true);

        assertTaken("username", StaffSignUpRequests.confirm(newcomer.id(), code), StaffSignUpRequests.CONFIRM);

        Newcomer renamed = newcomer.withUsername(TestUsers.uniqueUsername("equipe"));
        StaffSignUpRequests.confirm(renamed.id(), startAndReadCode(mailbox, invite, renamed))
                .then().statusCode(200);
    }

    @Test
    void anEmailTakenAfterTheStartIsAConflictAndTheInviteStillWorks() {
        Newcomer newcomer = newcomer();
        Newcomer faster = newcomer().withEmail(newcomer.email());
        String invite = requests.newStaffInvite();
        String code = startAndReadCode(mailbox, invite, newcomer);
        String fasterCode = startAndReadCode(mailbox, requests.newStaffInvite(), faster);
        StaffSignUpRequests.confirm(faster.id(), fasterCode).then().statusCode(200);

        assertTaken("email", StaffSignUpRequests.confirm(newcomer.id(), code), StaffSignUpRequests.CONFIRM);

        StaffRequests.check(invite).then().statusCode(200);
    }

    @Test
    void theSixthStartOfOneInviteSendsNothingWhateverTheAddress() {
        String invite = requests.newStaffInvite();
        Newcomer newcomer = newcomer();
        String lastCode = null;
        for (int i = 0; i < MAX_EMAILS; i++) {
            newcomer = newcomer.withEmail(i + "-" + newcomer.email());
            lastCode = startAndReadCode(mailbox, invite, newcomer);
        }

        Newcomer tooMany = newcomer.withEmail("demais-" + newcomer.email());
        assertLocked(StaffSignUpRequests.start(invite, tooMany), StaffSignUpRequests.START);

        assertThat(mailbox.getMailMessagesSentTo(tooMany.email())).isEmpty();
        // The refused start replaced nothing: the last code sent still works.
        StaffSignUpRequests.confirm(newcomer.id(), lastCode).then().statusCode(200);
    }

    @Test
    void anExpiredInviteStartsNothing() {
        String invite = requests.newStaffInvite();
        clock.advance(INVITE_VALIDITY);
        Newcomer newcomer = newcomer();

        assertInviteRefused(StaffSignUpRequests.start(invite, newcomer));

        assertThat(mailbox.getMailMessagesSentTo(newcomer.email())).isEmpty();
    }

    /** The email promised 15 minutes, also when the invite ends within them and another invite is created. */
    @Test
    void aCodeSentJustBeforeTheInviteExpiresStillWorks() {
        String invite = requests.newStaffInvite();
        clock.advance(INVITE_VALIDITY.minusMinutes(1));
        Newcomer newcomer = newcomer();
        String code = startAndReadCode(mailbox, invite, newcomer);
        clock.advance(Duration.ofMinutes(2));
        requests.newStaffInvite();

        StaffSignUpRequests.confirm(newcomer.id(), code).then().statusCode(200);
    }

    @Test
    void wrongInviteCodesInAStartCountAsInACheck() {
        String invite = requests.newStaffInvite();
        for (int i = 0; i < MAX_WRONG_INVITE_CODES; i++) {
            assertInviteRefused(StaffSignUpRequests.start(StaffRequests.wrongSecretOf(invite), newcomer()));
        }

        assertProblem(StaffRequests.check(invite), 400, "Bad Request", StaffRequests.CHECK);
    }

    @Test
    void aResetInviteStartsNoSignUp() throws SQLException {
        UUID staff = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true);
        String invite = requests.resetInvite(staff);
        Newcomer newcomer = newcomer();

        assertProblem(StaffSignUpRequests.start(invite, newcomer), 400, "Bad Request", StaffSignUpRequests.START);

        assertThat(mailbox.getMailMessagesSentTo(newcomer.email())).isEmpty();
        StaffRequests.check(invite).then().statusCode(200);
    }

    @Test
    void theStartNeedsEveryField() {
        JsonPath problem = assertProblem(StaffRequests.post(StaffSignUpRequests.START, Map.of()), 400, "Bad Request",
                StaffSignUpRequests.START);

        assertThat(problem.getList("errors.field", String.class))
                .containsExactly("email", "id", "inviteCode", "password", "username");
    }

    @Test
    void anAddressThatIsNotAnEmailAndAShortPasswordAreInvalidFields() {
        Newcomer invented = newcomer();
        Newcomer invalid = new Newcomer(invented.id(), invented.username(), "nao-e-email", "curta");

        JsonPath problem = assertProblem(StaffSignUpRequests.start("AAAA-AAAA-AAAA", invalid), 400, "Bad Request",
                StaffSignUpRequests.START);

        assertThat(problem.getList("errors.field", String.class)).containsExactly("email", "password");
    }

    @Test
    void aCodeThatIsNotSixDigitsIsAnInvalidField() {
        JsonPath problem = assertProblem(StaffSignUpRequests.confirm(UUID.randomUUID(), "12345a"), 400,
                "Bad Request", StaffSignUpRequests.CONFIRM);

        assertThat(problem.getList("errors.field", String.class)).containsExactly("code");
    }

    /** An invented newcomer, whose account is deleted after the test if it was created. */
    private Newcomer newcomer() {
        Newcomer newcomer = Newcomer.invented();
        users.deleteAfterwards(newcomer.id());
        return newcomer;
    }

    private static List<Integer> atOnce(Callable<Integer> one, Callable<Integer> other) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        List<Callable<Integer>> calls = new ArrayList<>();
        for (Callable<Integer> call : List.of(one, other)) {
            calls.add(() -> {
                ready.countDown();
                ready.await();
                return call.call();
            });
        }
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (Future<Integer> result : pool.invokeAll(calls, 60, TimeUnit.SECONDS)) {
                statuses.add(result.get());
            }
        }
        return statuses;
    }

    private static void assertInviteRefused(Response response) {
        JsonPath problem = assertProblem(response, 400, "Bad Request", StaffSignUpRequests.START);
        assertThat(problem.getString("detail")).isEqualTo(StaffInviteIT.REFUSED);
    }

    private static void assertLocked(Response response, String path) {
        assertProblem(response, 429, "Too Many Requests", path);
    }

    /** The app tells the two conflicts apart by the field in errors. */
    private static void assertTaken(String field, Response response, String path) {
        JsonPath problem = assertProblem(response, 409, "Conflict", path);
        assertThat(problem.getList("errors.field", String.class)).containsExactly(field);
    }

    private List<String> rowOf(UUID id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(
                        "SELECT username, email, name, role, active FROM app_user WHERE id = ?")) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) {
                    throw new AssertionError("no account " + id);
                }
                return Arrays.asList(row.getString(1), row.getString(2), row.getString(3), row.getString(4),
                        Boolean.toString(row.getBoolean(5)));
            }
        }
    }
}
