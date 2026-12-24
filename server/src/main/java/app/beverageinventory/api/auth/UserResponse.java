package app.beverageinventory.api.auth;

import app.beverageinventory.service.auth.SignedInUser;
import java.util.UUID;

/** The signed-in user in a token response: public id, name and role (#53). */
public record UserResponse(UUID id, String name, String role) {

    static UserResponse of(SignedInUser user) {
        return new UserResponse(user.id(), user.name(), user.role());
    }

    /** Leaves the name out, so a log line cannot carry it (security.md). */
    @Override
    public String toString() {
        return "UserResponse[id=" + id + ", role=" + role + "]";
    }
}
