package app.beverageinventory.api.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * The redeem of an invite code (#52). A new-staff invite needs the id the
 * app generated for the account, the name and the username; a reset invite
 * ignores them. The password has the bounds of the sign-up password.
 */
public record RedeemInviteRequest(
        @NotBlank @Size(max = 64) String code,
        UUID id,
        @Size(max = 100) String name,
        @Size(max = 100) String username,
        @NotBlank @Size(min = 8, max = 128) String password) {

    /** Leaves the code and the personal data out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "RedeemInviteRequest[id=" + id + "]";
    }
}
