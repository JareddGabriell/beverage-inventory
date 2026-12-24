package app.beverageinventory.api.staff;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static io.restassured.RestAssured.given;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The staff management endpoints of #52 are the manager's only, enforced on
 * the server: a staff token gets a 403 and no token a 401, both as problem
 * details, before the request reaches the service.
 */
@QuarkusTest
class StaffAccessIT {

    private static final UUID SOMEONE = UUID.randomUUID();

    @Test
    void aStaffTokenCannotListTheStaff() {
        assertForbidden(StaffRequests.list(StaffRequests.staffToken()), StaffRequests.STAFF);
    }

    @Test
    void aStaffTokenCannotCreateAnInvite() {
        Response response = given().header("Authorization", "Bearer " + StaffRequests.staffToken())
                .contentType(ContentType.JSON).body("{}").when().post(StaffRequests.INVITES);

        assertForbidden(response, StaffRequests.INVITES);
    }

    @Test
    void aStaffTokenCannotCreateAResetInvite() {
        Response response = given().header("Authorization", "Bearer " + StaffRequests.staffToken())
                .contentType(ContentType.JSON).body("{\"staffId\": \"" + SOMEONE + "\"}")
                .when().post(StaffRequests.INVITES);

        assertForbidden(response, StaffRequests.INVITES);
    }

    @Test
    void aStaffTokenCannotDeactivateAStaffMember() {
        assertForbidden(StaffRequests.deactivate(StaffRequests.staffToken(), SOMEONE),
                StaffRequests.deactivatePath(SOMEONE));
    }

    @Test
    void withoutATokenTheManagerEndpointsAreUnauthorized() {
        assertProblem(given().when().get(StaffRequests.STAFF), 401, "Unauthorized", StaffRequests.STAFF);
        assertProblem(given().contentType(ContentType.JSON).body("{}").when().post(StaffRequests.INVITES), 401,
                "Unauthorized", StaffRequests.INVITES);
        assertProblem(given().when().post(StaffRequests.deactivatePath(SOMEONE)), 401, "Unauthorized",
                StaffRequests.deactivatePath(SOMEONE));
    }

    private static void assertForbidden(Response response, String path) {
        assertProblem(response, 403, "Forbidden", path);
    }
}
