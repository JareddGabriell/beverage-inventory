package app.beverageinventory.api.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * The start of a staff sign-up (#137): the code of a new-staff invite, the id
 * the app generated for the staff member-to-be, and the account, with the
 * bounds of the manager's sign-up.
 */
public record StaffSignUpRequest(
        @NotBlank @Size(max = 64) String inviteCode,
        @NotNull UUID id,
        @NotBlank @Size(max = 100) String username,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 8, max = 128) String password) {

    /** Leaves the code and the personal data out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "StaffSignUpRequest[id=" + id + "]";
    }
}
