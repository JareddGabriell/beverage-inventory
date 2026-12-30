package app.beverageinventory.repository;

import java.io.Serial;

/**
 * Another user has the username or the email, whatever its case. Thrown
 * inside the transaction that creates a staff account, so the invite and the
 * sign-up it deleted come back.
 */
public class AccountFieldInUseException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final AccountField field;

    AccountFieldInUseException(AccountField field) {
        super("Another account has the same " + field, null, false, false);
        this.field = field;
    }

    public AccountField field() {
        return field;
    }
}
