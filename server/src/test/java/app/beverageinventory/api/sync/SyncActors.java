package app.beverageinventory.api.sync;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.api.http.TestTokens;
import java.sql.SQLException;
import java.util.UUID;

/**
 * The users of a sync test, with their access tokens: the manager and two
 * staff members, so a count can be made by one user and sent by another.
 */
record SyncActors(UUID manager, String managerToken, UUID staff, String staffToken, UUID otherStaff,
        String otherStaffToken) {

    static SyncActors create(TestUsers users) throws SQLException {
        UUID manager = users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", true);
        UUID staff = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true);
        UUID otherStaff = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true);
        return new SyncActors(manager, TestTokens.valid(manager, "manager"), staff, TestTokens.valid(staff, "staff"),
                otherStaff, TestTokens.valid(otherStaff, "staff"));
    }
}
