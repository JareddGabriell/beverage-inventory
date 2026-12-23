package app.beverageinventory.service.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

/**
 * A failed send (#49). The SMTP server's reply often quotes the recipient, and
 * the exception that leaves the port is logged by whoever handles it
 * (ProblemDetailsMapper logs the whole chain), so no part of that chain may
 * carry the address. The Mailer is mocked: it is the network edge.
 */
class MailerEmailSenderTest {

    private static final String RECIPIENT = "gerente@example.com";
    private static final Email EMAIL = new Email("Assunto", "Corpo");

    @Test
    void aFailedSendThrowsAnExceptionThatDoesNotNameTheRecipient() {
        Mailer mailer = mock(Mailer.class);
        doThrow(new CompletionException(new IllegalStateException(
                "recipient address not accepted: 550 5.1.1 <" + RECIPIENT + ">: Recipient address rejected")))
                .when(mailer).send(any(Mail[].class));

        Throwable thrown = catchThrowable(() -> new MailerEmailSender(mailer).send(RECIPIENT, EMAIL));

        assertThat(thrown).isInstanceOf(EmailNotSentException.class);
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            assertThat(cause.toString()).as("a throwable of the chain").doesNotContain(RECIPIENT);
        }
    }

    @Test
    void aFailedSendNamesTheExceptionClassesOfTheFailure() {
        Mailer mailer = mock(Mailer.class);
        doThrow(new CompletionException(new IllegalStateException(RECIPIENT)))
                .when(mailer).send(any(Mail[].class));

        Throwable thrown = catchThrowable(() -> new MailerEmailSender(mailer).send(RECIPIENT, EMAIL));

        assertThat(thrown).hasMessage("Email not sent: java.util.concurrent.CompletionException"
                + " caused by java.lang.IllegalStateException");
    }
}
