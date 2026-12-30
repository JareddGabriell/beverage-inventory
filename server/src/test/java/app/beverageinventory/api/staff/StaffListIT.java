package app.beverageinventory.api.staff;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * GET /staff and POST /staff/{id}/deactivate (#52). The list has every staff
 * member, active or not, and never the manager. Deactivation blocks the
 * login, revokes every refresh token family of the staff member and deletes
 * its pending reset invite; deactivating again changes nothing.
 */
@QuarkusTest
class StaffListIT {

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
    void theListHasEveryStaffMemberWithTheirUsernameAndStateAndNotTheManager() throws SQLException {
        String activeUsername = TestUsers.uniqueUsername("ativo");
        String inactiveUsername = TestUsers.uniqueUsername("inativo");
        UUID active = users.create(activeUsername, TestUsers.randomPassword(), "staff", true);
        UUID inactive = users.create(inactiveUsername, TestUsers.randomPassword(), "staff", false);
        UUID manager = users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", true);

        Response response = StaffRequests.list(StaffRequests.managerToken());

        response.then().statusCode(200).contentType(ContentType.JSON);
        List<Map<String, Object>> staff = response.jsonPath().getList("$");
        assertThat(staff).contains(
                Map.of("id", active.toString(), "username", activeUsername, "active", true),
                Map.of("id", inactive.toString(), "username", inactiveUsername, "active", false));
        assertThat(staff).extracting(member -> member.get("id")).doesNotContain(manager.toString());
    }

    @Test
    void theListIsByUsernameWhateverItsCase() throws SQLException {
        String last = TestUsers.uniqueUsername("zeca");
        String middle = TestUsers.uniqueUsername("Bruno");
        String first = TestUsers.uniqueUsername("ana");
        for (String username : List.of(last, middle, first)) {
            users.create(username, TestUsers.randomPassword(), "staff", true);
        }

        List<String> usernames = StaffRequests.list(StaffRequests.managerToken()).jsonPath().getList("username");

        assertThat(usernames).containsSubsequence(first, middle, last);
    }

    @Test
    void deactivationBlocksTheLoginAndTheRefreshOfEveryDevice() throws SQLException {
        String username = TestUsers.uniqueUsername("equipe");
        String password = TestUsers.randomPassword();
        UUID staff = users.create(username, password, "staff", true);
        String firstDevice = StaffRequests.refreshTokenOfANewLogin(username, password);
        String secondDevice = StaffRequests.refreshTokenOfANewLogin(username, password);

        StaffRequests.deactivate(StaffRequests.managerToken(), staff).then().statusCode(204);

        StaffRequests.login(username, password).then().statusCode(401);
        StaffRequests.refresh(firstDevice).then().statusCode(401);
        StaffRequests.refresh(secondDevice).then().statusCode(401);
        assertThat(stateOf(staff)).isFalse();
    }

    @Test
    void deactivationRevokesTheFamiliesInTheDatabase() throws SQLException {
        String username = TestUsers.uniqueUsername("equipe");
        String password = TestUsers.randomPassword();
        UUID staff = users.create(username, password, "staff", true);
        StaffRequests.refreshTokenOfANewLogin(username, password);

        StaffRequests.deactivate(StaffRequests.managerToken(), staff).then().statusCode(204);

        // A family left unrevoked would come back to life if the account
        // were ever made active again by hand.
        assertThat(unrevokedFamiliesOf(staff)).isZero();
    }

    @Test
    void deactivationDeletesThePendingResetInvite() throws SQLException {
        UUID staff = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true);
        String code = requests.resetInvite(staff);

        StaffRequests.deactivate(StaffRequests.managerToken(), staff).then().statusCode(204);

        assertProblem(StaffRequests.check(code), 400, "Bad Request", StaffRequests.CHECK);
    }

    /** Emails are unique, and a person who comes back needs a new account: the address must be free again (#137). */
    @Test
    void deactivationFreesTheEmailForANewAccount() throws SQLException {
        String email = TestUsers.uniqueUsername("equipe") + "@example.com";
        UUID staff = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true,
                email);

        StaffRequests.deactivate(StaffRequests.managerToken(), staff).then().statusCode(204);

        assertThatCode(() -> users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff",
                true, email)).doesNotThrowAnyException();
    }

    @Test
    void deactivatingAgainChangesNothing() throws SQLException {
        UUID staff = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true);
        StaffRequests.deactivate(StaffRequests.managerToken(), staff).then().statusCode(204);

        StaffRequests.deactivate(StaffRequests.managerToken(), staff).then().statusCode(204);

        assertThat(stateOf(staff)).isFalse();
    }

    @Test
    void anUnknownIdIsNotFound() {
        UUID unknown = UUID.randomUUID();

        JsonPath problem = assertProblem(StaffRequests.deactivate(StaffRequests.managerToken(), unknown), 404,
                "Not Found", StaffRequests.deactivatePath(unknown));

        assertThat(problem.getString("detail")).isEqualTo("No staff member has this id.");
    }

    @Test
    void theManagerCannotBeDeactivated() throws SQLException {
        UUID manager = users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", true);

        assertProblem(StaffRequests.deactivate(StaffRequests.managerToken(), manager), 404, "Not Found",
                StaffRequests.deactivatePath(manager));
        assertThat(stateOf(manager)).isTrue();
    }

    private boolean stateOf(UUID user) throws SQLException {
        try (var connection = dataSource.getConnection();
                var select = connection.prepareStatement("SELECT active FROM app_user WHERE id = ?")) {
            select.setObject(1, user);
            try (var row = select.executeQuery()) {
                if (!row.next()) {
                    throw new AssertionError("no user " + user);
                }
                return row.getBoolean(1);
            }
        }
    }

    private long unrevokedFamiliesOf(UUID user) throws SQLException {
        try (var connection = dataSource.getConnection();
                var select = connection.prepareStatement(
                        "SELECT count(*) FROM refresh_token_family WHERE user_id = ? AND revoked_at IS NULL")) {
            select.setObject(1, user);
            try (var row = select.executeQuery()) {
                if (!row.next()) {
                    throw new AssertionError("count(*) returned no row");
                }
                return row.getLong(1);
            }
        }
    }
}
