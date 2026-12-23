package app.beverageinventory.api.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * The start of the manager sign-up (#50): the id the app generated for the
 * manager-to-be, the install code, and the account. The password has at
 * least 8 characters; every length is bounded, and bcrypt reads only the
 * first 72 bytes of a password.
 */
public record SignUpStartRequest(
        @NotNull UUID id,
        @NotBlank @Size(max = 64) String installCode,
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 100) String username,
        @NotBlank @Size(min = 8, max = 128) String password) {

    /** Leaves the codes and the personal data out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "SignUpStartRequest[id=" + id + "]";
    }
}
