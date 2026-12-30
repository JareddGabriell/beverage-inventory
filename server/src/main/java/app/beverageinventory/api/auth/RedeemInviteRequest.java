package app.beverageinventory.api.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The redeem of a reset invite (#52): its code, and the new password with the bounds of the sign-up password. */
public record RedeemInviteRequest(
        @NotBlank @Size(max = 64) String code,
        @NotBlank @Size(min = 8, max = 128) String password) {

    /** Leaves every field out, so a log line cannot carry them (security.md). */
    @Override
    public String toString() {
        return "RedeemInviteRequest[]";
    }
}
