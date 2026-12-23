package app.beverageinventory.service.email;

import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.http.CapturedLogs;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.ext.mail.MailMessage;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The email port (#49) against the Quarkus Mailer in the test profile, where
 * the mailer keeps every message in its mock mailbox and sends nothing.
 * Addresses are invented (security.md) and unique per test, because the
 * mailbox is shared by the whole test run.
 */
@QuarkusTest
class EmailSenderIT {

    /** The sender of the test profile (application.properties). */
    private static final String TEST_SENDER = "estoque@beverage-inventory.test";

    @Inject
    EmailSender sender;

    @Inject
    MockMailbox mailbox;

    @Test
    void aMessageReachesTheMockMailboxWithItsSubjectAndBody() {
        String recipient = uniqueAddress();

        sender.send(recipient, new Email("Assunto de teste", "Corpo com acentuação: código 123456."));

        List<MailMessage> received = mailbox.getMailMessagesSentTo(recipient);
        assertThat(received).hasSize(1);
        MailMessage message = received.getFirst();
        assertThat(message.getTo()).containsExactly(recipient);
        assertThat(message.getFrom()).isEqualTo(TEST_SENDER);
        assertThat(message.getSubject()).isEqualTo("Assunto de teste");
        assertThat(message.getText()).isEqualTo("Corpo com acentuação: código 123456.");
        assertThat(message.getHtml()).isNull();
    }

    /** The mock mailbox of Quarkus prints every message, recipient and body included, at INFO. */
    @Test
    void sendingLogsNeitherTheRecipientNorTheBody() {
        String recipient = uniqueAddress();
        String body = "Corpo único " + UUID.randomUUID();

        try (CapturedLogs logs = CapturedLogs.install()) {
            sender.send(recipient, new Email("Assunto de teste", body));

            assertThat(mailbox.getMailMessagesSentTo(recipient)).as("the message was sent").hasSize(1);
            assertThat(logs.lines())
                    .as("log lines of the send")
                    .noneMatch(line -> line.message().contains(recipient) || line.thrownText().contains(recipient))
                    .noneMatch(line -> line.message().contains(body));
        }
    }

    private static String uniqueAddress() {
        return "gerente-" + UUID.randomUUID() + "@example.com";
    }
}
