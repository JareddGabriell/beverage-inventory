package app.beverageinventory.api.staff;

import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import io.quarkus.mailer.MockMailbox;
import io.restassured.response.Response;
import io.vertx.ext.mail.MailMessage;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The two steps of the staff sign-up of #137 as the app calls them, for the *IT tests. Values are invented. */
final class StaffSignUpRequests {

    static final String START = "/auth/invite/sign-up";
    static final String CONFIRM = "/auth/invite/sign-up/confirm";

    private static final Pattern SIX_DIGITS = Pattern.compile("\\b\\d{6}\\b");

    private StaffSignUpRequests() {
    }

    /** A staff member-to-be with invented, unique values; the password is random (testing.md). */
    record Newcomer(UUID id, String username, String email, String password) {

        static Newcomer invented() {
            String username = TestUsers.uniqueUsername("equipe");
            return new Newcomer(UUID.randomUUID(), username, username + "@example.com", TestUsers.randomPassword());
        }

        Newcomer withUsername(String other) {
            return new Newcomer(id, other, email, password);
        }

        Newcomer withEmail(String other) {
            return new Newcomer(id, username, other, password);
        }
    }

    static Response start(String inviteCode, Newcomer newcomer) {
        return StaffRequests.post(START, Map.of(
                "inviteCode", inviteCode,
                "id", newcomer.id().toString(),
                "username", newcomer.username(),
                "email", newcomer.email(),
                "password", newcomer.password()));
    }

    static Response confirm(UUID id, String code) {
        return StaffRequests.post(CONFIRM, Map.of("id", id.toString(), "code", code));
    }

    /** Starts the sign-up, which sends exactly one email, and returns the code in it. */
    static String startAndReadCode(MockMailbox mailbox, String inviteCode, Newcomer newcomer) {
        int before = mailbox.getMailMessagesSentTo(newcomer.email()).size();
        start(inviteCode, newcomer).then().statusCode(204);
        assertThat(mailbox.getMailMessagesSentTo(newcomer.email())).hasSize(before + 1);
        return lastCode(mailbox, newcomer.email());
    }

    static String lastCode(MockMailbox mailbox, String email) {
        MailMessage last = mailbox.getMailMessagesSentTo(email).getLast();
        Matcher digits = SIX_DIGITS.matcher(last.getText());
        assertThat(digits.find()).as("a 6-digit code in the email").isTrue();
        return digits.group();
    }

    static String otherThan(String code) {
        return String.format("%06d", (Integer.parseInt(code) + 1) % 1_000_000);
    }
}
