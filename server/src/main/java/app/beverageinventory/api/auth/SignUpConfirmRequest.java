package app.beverageinventory.api.auth;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** The confirmation of a sign-up, the manager's (#50) or a staff member's (#137): the id sent at the start, and the 6-digit email code. */
public record SignUpConfirmRequest(
        @NotNull UUID id,
        @NotNull @Pattern(regexp = "\\d{6}") String code) {

    /** Leaves the code out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "SignUpConfirmRequest[id=" + id + "]";
    }
}
