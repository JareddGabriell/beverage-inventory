package app.beverageinventory.service.email;

/** The port through which the services send email. */
public interface EmailSender {

    void send(String recipient, Email email);
}
