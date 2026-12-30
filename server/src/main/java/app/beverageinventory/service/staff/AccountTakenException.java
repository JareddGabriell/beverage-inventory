package app.beverageinventory.service.staff;

import app.beverageinventory.repository.AccountField;
import java.io.Serial;

/** Another user has the username or the email of a new staff account, whatever its case. */
public class AccountTakenException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final boolean email;

    AccountTakenException(AccountField field, Throwable cause) {
        super("The account is taken", cause, false, false);
        this.email = field == AccountField.EMAIL;
    }

    /** Whether it is the email that is taken; the username otherwise. */
    public boolean isEmail() {
        return email;
    }
}
