package app.beverageinventory.api.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The confirmation of a password reset (#51): the email, the 6-digit code
 * sent to it, and the new password, with the bounds of the sign-up password.
 */
public record PasswordResetConfirmRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull @Pattern(regexp = "\\d{6}") String code,
        @NotBlank @Size(min = 8, max = 128) String newPassword) {

    /** Leaves every field out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "PasswordResetConfirmRequest[]";
    }
}
