package app.beverageinventory.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.staff.StaffResponse;
import app.beverageinventory.domain.StaffMember;
import app.beverageinventory.repository.PendingInvite;
import app.beverageinventory.repository.PendingReset;
import app.beverageinventory.repository.PendingSignUp;
import app.beverageinventory.repository.PendingStaffSignUp;
import app.beverageinventory.repository.StoredRefreshToken;
import app.beverageinventory.repository.UserCredentials;
import app.beverageinventory.service.auth.SignedInUser;
import app.beverageinventory.service.signup.NewManager;
import app.beverageinventory.service.staff.NewStaff;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The username is personal data: the text of a value that has one leaves it out, so no log line gets it (#122). */
class UsernameToStringTest {

    private static final UUID ID = UUID.randomUUID();
    private static final Instant AT = Instant.EPOCH;
    private static final String USERNAME = "ana-teste";

    @ParameterizedTest
    @MethodSource("valuesWithAUsername")
    void theTextOfAValueHasItsIdAndNotItsUsername(Record value) {
        assertThat(value.toString()).contains(ID.toString()).doesNotContain(USERNAME);
    }

    static Stream<Record> valuesWithAUsername() {
        return Stream.of(
                new SignUpStartRequest(ID, "", "", USERNAME, ""),
                new StaffSignUpRequest("", ID, USERNAME, "", ""),
                new UserResponse(ID, USERNAME, "staff"),
                new StaffResponse(ID, USERNAME, true),
                new StaffMember(ID, USERNAME, true),
                new NewManager(ID, "", USERNAME, ""),
                new NewStaff(ID, USERNAME, "", ""),
                new SignedInUser(ID, USERNAME, "staff"),
                new PendingSignUp(ID, "", USERNAME, "", "", AT, AT, 0),
                new PendingInvite(ID, "", AT, ID, USERNAME),
                new PendingStaffSignUp(ID, ID, USERNAME, "", "", "", AT, AT, 0),
                new PendingReset(ID, USERNAME, "staff", ""),
                new StoredRefreshToken(ID, ID, ID, USERNAME, "staff", true, AT, null, false),
                new UserCredentials(ID, USERNAME, "staff", true, ""));
    }
}
