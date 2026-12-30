package app.beverageinventory.api.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The start of a password reset (#51): the address to send the code to, if an active account has it. */
public record PasswordResetStartRequest(@NotBlank @Email @Size(max = 254) String email) {

    /** Leaves the email out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "PasswordResetStartRequest[]";
    }
}
