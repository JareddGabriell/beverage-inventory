package app.beverageinventory.service.email;

import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.List;

/**
 * The email port on the Quarkus Mailer (#49): plain text, one recipient, the
 * sender of quarkus.mailer.from. The SMTP connection comes from the
 * configuration (application.properties); dev and test use the mock mailbox.
 *
 * <p>LANDMINE: a failure leaves as an {@link EmailNotSentException} that
 * names only the exception classes, without the original exception as its
 * cause. Their messages, an SMTP reply such as "550 5.1.1 &lt;address&gt;:
 * Recipient address rejected", often quote the recipient, and the exception
 * is logged where it is handled. Never attach the original exception.
 */
@ApplicationScoped
class MailerEmailSender implements EmailSender {

    private final Mailer mailer;

    MailerEmailSender(Mailer mailer) {
        this.mailer = mailer;
    }

    @Override
    // The original exception is left out on purpose: see the LANDMINE above.
    @SuppressWarnings("PMD.PreserveStackTrace")
    public void send(String recipient, Email email) {
        try {
            mailer.send(Mail.withText(recipient, email.subject(), email.text()));
        } catch (RuntimeException failure) {
            throw new EmailNotSentException("Email not sent: " + classesOf(failure));
        }
    }

    private static String classesOf(Throwable failure) {
        List<String> classes = new ArrayList<>();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            classes.add(cause.getClass().getName());
        }
        return String.join(" caused by ", classes);
    }
}
