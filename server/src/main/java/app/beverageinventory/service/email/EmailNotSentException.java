package app.beverageinventory.service.email;

/** The email could not be sent. */
public class EmailNotSentException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    EmailNotSentException(String message) {
        super(message);
    }
}
