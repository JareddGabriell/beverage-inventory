package app.beverageinventory.service.passwordreset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.beverageinventory.repository.ManagerContact;
import app.beverageinventory.repository.PasswordResetRepository;
import app.beverageinventory.service.auth.PasswordHashes;
import app.beverageinventory.service.auth.SessionService;
import app.beverageinventory.service.background.BackgroundTasks;
import app.beverageinventory.service.email.EmailSender;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * The start of a password reset does not wait for the email (#51): its
 * response time must not tell whether the address is the manager's, and an
 * SMTP server takes far longer than the lookup of an unknown address. The
 * repository and the SMTP connection are mocked: they are the edges here,
 * and PasswordResetStartIT runs the same start on PostgreSQL.
 */
class PasswordResetServiceTest {

    private static final String ADDRESS = "gerente-teste@example.com";
    private static final Duration WAIT = Duration.ofSeconds(10);

    @Test
    void theStartReturnsWhileTheEmailIsStillBeingSent() throws InterruptedException {
        PasswordResetRepository repository = mock(PasswordResetRepository.class);
        when(repository.findActiveManager(ADDRESS))
                .thenReturn(Optional.of(new ManagerContact(UUID.randomUUID(), "Gerente Teste", ADDRESS)));
        CountDownLatch smtpAnswers = new CountDownLatch(1);
        CountDownLatch sent = new CountDownLatch(1);
        EmailSender slowSmtp = (recipient, email) -> {
            try {
                if (smtpAnswers.await(WAIT.toSeconds(), TimeUnit.SECONDS)) {
                    sent.countDown();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        PasswordResetService service = new PasswordResetService(repository, new PasswordHashes(), slowSmtp,
                mock(SessionService.class), new BackgroundTasks(), Clock.systemUTC());

        // Fails instead of hanging if the start waits for the SMTP server.
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> service.start(ADDRESS));

        assertThat(sent.getCount()).as("emails sent when the start returned").isEqualTo(1);
        smtpAnswers.countDown();
        assertThat(sent.await(WAIT.toSeconds(), TimeUnit.SECONDS)).as("the email is sent afterwards").isTrue();
    }
}
