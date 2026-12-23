package app.beverageinventory.service.auth;

import java.io.Serial;

/**
 * A refresh refused for any reason: unknown, expired or reused token, revoked
 * family or deactivated user. One exception on purpose: the client only needs
 * to know that it must sign in again.
 */
public class RefreshRefusedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public RefreshRefusedException() {
        super("Refresh refused", null, false, false);
    }
}
