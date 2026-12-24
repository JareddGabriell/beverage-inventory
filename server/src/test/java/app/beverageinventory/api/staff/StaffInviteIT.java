package app.beverageinventory.api.staff;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static app.beverageinventory.api.staff.StaffRequests.assertCodeFormat;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestClock;
import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * POST /staff/invites and POST /auth/invite/check (#52). The manager creates
 * a new-staff invite, or a reset invite for an active staff member, which
 * replaces any pending one of that member. The code is returned once, as 12
 * base32 characters in groups of 4, valid for 72 hours (decided on #52,
 * 2026-12-24). The check tells the kind of a code, and the username for a
 * reset invite.
 */
@QuarkusTest
class StaffInviteIT {

    static final String REFUSED = "The invite code is not valid, or it expired or was used."
            + " Ask the manager for a new invite.";

    private static final Duration VALIDITY = Duration.ofDays(3);

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    @Inject
    TestClock clock;

    private TestUsers users;
    private StaffRequests requests;

    @BeforeEach
    void open() {
        users = TestUsers.open(dataSource, hashes);
        requests = new StaffRequests(dataSource);
    }

    @AfterEach
    void close() throws SQLException {
        clock.reset();
        requests.close();
        users.close();
    }

    @Test
    void aNewStaffInviteReturnsItsCodeOnceWithItsKindAndExpiry() {
        Instant before = Instant.now();

        Response response = requests.createInvite(StaffRequests.managerToken(), null);

        response.then().statusCode(201).contentType(ContentType.JSON);
        JsonPath body = response.jsonPath();
        assertCodeFormat(body.getString("code"));
        assertThat(body.getString("kind")).isEqualTo("new-staff");
        assertThat(Instant.parse(body.getString("expiresAt")))
                .isBetween(before.plus(VALIDITY).minusSeconds(1), Instant.now().plus(VALIDITY).plusSeconds(1));
    }

    @Test
    void twoInvitesHaveDifferentCodes() {
        assertThat(requests.newStaffInvite()).isNotEqualTo(requests.newStaffInvite());
    }

    @Test
    void theCheckOfANewStaffInviteSaysItsKind() {
        String code = requests.newStaffInvite();

        Response response = StaffRequests.check(code);

        response.then().statusCode(200).contentType(ContentType.JSON);
        assertThat(response.jsonPath().getString("kind")).isEqualTo("new-staff");
        assertThat(response.jsonPath().getString("username")).isNull();
    }

    @Test
    void theCheckAcceptsTheCodeWhateverItsCaseHyphensAndSpaces() {
        String code = requests.newStaffInvite();

        StaffRequests.check(" " + code.toLowerCase(java.util.Locale.ROOT).replace("-", " ") + " ")
                .then().statusCode(200);
    }

    @Test
    void aResetInviteIsForAnActiveStaffMemberAndTheCheckGivesItsUsername() throws SQLException {
        String username = TestUsers.uniqueUsername("equipe");
        UUID staff = users.create(username, TestUsers.randomPassword(), "staff", true);

        Response created = requests.createInvite(StaffRequests.managerToken(), staff);

        created.then().statusCode(201);
        assertThat(created.jsonPath().getString("kind")).isEqualTo("reset");
        Response checked = StaffRequests.check(created.jsonPath().getString("code"));
        checked.then().statusCode(200);
        assertThat(checked.jsonPath().getString("kind")).isEqualTo("reset");
        assertThat(checked.jsonPath().getString("username")).isEqualTo(username);
        assertThat(Instant.parse(checked.jsonPath().getString("expiresAt")).truncatedTo(ChronoUnit.SECONDS))
                .isEqualTo(Instant.parse(created.jsonPath().getString("expiresAt")).truncatedTo(ChronoUnit.SECONDS));
    }

    @Test
    void aNewResetInviteReplacesThePendingOneOfTheSameStaffMember() throws SQLException {
        UUID staff = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true);
        String first = requests.resetInvite(staff);

        String second = requests.resetInvite(staff);

        assertProblem(StaffRequests.check(first), 400, "Bad Request", StaffRequests.CHECK);
        StaffRequests.check(second).then().statusCode(200);
    }

    @Test
    void aResetInviteForAnUnknownIdIsNotFound() {
        assertProblem(requests.createInvite(StaffRequests.managerToken(), UUID.randomUUID()), 404, "Not Found",
                StaffRequests.INVITES);
    }

    @Test
    void aResetInviteForTheManagerIsNotFound() throws SQLException {
        UUID manager = users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", true);

        assertProblem(requests.createInvite(StaffRequests.managerToken(), manager), 404, "Not Found",
                StaffRequests.INVITES);
    }

    @Test
    void aResetInviteForAnInactiveStaffMemberIsAConflict() throws SQLException {
        UUID staff = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", false);

        assertProblem(requests.createInvite(StaffRequests.managerToken(), staff), 409, "Conflict",
                StaffRequests.INVITES);
    }

    @Test
    void anUnknownCodeIsRefused() {
        JsonPath problem = assertProblem(StaffRequests.check("AAAA-AAAA-AAAA"), 400, "Bad Request",
                StaffRequests.CHECK);

        assertThat(problem.getString("detail")).isEqualTo(REFUSED);
    }

    @Test
    void aMalformedCodeIsRefusedAsAnUnknownOneIs() {
        JsonPath problem = assertProblem(StaffRequests.check("not-a-code"), 400, "Bad Request", StaffRequests.CHECK);

        assertThat(problem.getString("detail")).isEqualTo(REFUSED);
    }

    @Test
    void aWrongSecretIsRefusedAsAnUnknownCodeIs() {
        String code = requests.newStaffInvite();

        JsonPath problem = assertProblem(StaffRequests.check(StaffRequests.wrongSecretOf(code)), 400,
                "Bad Request", StaffRequests.CHECK);

        assertThat(problem.getString("detail")).isEqualTo(REFUSED);
    }

    @Test
    void anInviteExpiresAfterSeventyTwoHours() {
        String code = requests.newStaffInvite();
        clock.advance(VALIDITY.minusSeconds(5));
        StaffRequests.check(code).then().statusCode(200);

        clock.advance(Duration.ofSeconds(5));

        assertProblem(StaffRequests.check(code), 400, "Bad Request", StaffRequests.CHECK);
    }
}
