package app.beverageinventory.api.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.quarkus.mailer.MockMailbox;
import io.restassured.response.Response;
import io.vertx.ext.mail.MailMessage;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The password reset endpoints of #51 as the app calls them, and the emails
 * they send, for the *IT tests. Values are invented.
 *
 * <p>The server sends the email in the background, after the response, on a
 * single thread that runs the starts in order (service.background.BackgroundTasks).
 * So a test waits for an email instead of reading the mailbox at once, and
 * proves that a start sent nothing by waiting for the email of a later start.
 */
final class PasswordResetRequests {

    static final String START = "/auth/password-reset";
    static final String CONFIRM = "/auth/password-reset/confirm";
    static final String SUBJECT = "Código para redefinir a senha";

    private static final Duration EMAIL_WAIT = Duration.ofSeconds(10);
    private static final Pattern SIX_DIGITS = Pattern.compile("\\b\\d{6}\\b");

    private PasswordResetRequests() {
    }

    /** An invented address no other test uses, so the start limit of one test does not reach another. */
    static String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    static Response start(String email) {
        return AuthRequests.post(START, Map.of("email", email));
    }

    static Response confirm(String email, String code, String newPassword) {
        return AuthRequests.post(CONFIRM, Map.of("email", email, "code", code, "newPassword", newPassword));
    }

    /** Waits until the address has received {@code count} emails, and returns the code of the last one. */
    static String awaitCode(MockMailbox mailbox, String email, int count) {
        await().atMost(EMAIL_WAIT).until(() -> mailbox.getMailMessagesSentTo(email).size() >= count);
        List<MailMessage> received = mailbox.getMailMessagesSentTo(email);
        assertThat(received).hasSize(count);
        MailMessage last = received.getLast();
        assertThat(last.getSubject()).isEqualTo(SUBJECT);
        Matcher digits = SIX_DIGITS.matcher(last.getText());
        assertThat(digits.find()).as("a 6-digit code in the email").isTrue();
        return digits.group();
    }

    static String otherThan(String code) {
        return String.format("%06d", (Integer.parseInt(code) + 1) % 1_000_000);
    }
}
