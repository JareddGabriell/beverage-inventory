package app.beverageinventory.service.passwordreset;

import app.beverageinventory.domain.LoginAttempts;
import app.beverageinventory.repository.ManagerContact;
import app.beverageinventory.repository.PasswordResetRepository;
import app.beverageinventory.repository.PendingReset;
import app.beverageinventory.service.auth.IssuedTokens;
import app.beverageinventory.service.auth.PasswordHashes;
import app.beverageinventory.service.auth.SessionService;
import app.beverageinventory.service.auth.SignedInUser;
import app.beverageinventory.service.background.BackgroundTasks;
import app.beverageinventory.service.email.EmailSender;
import app.beverageinventory.service.email.EmailTemplates;
import jakarta.enterprise.context.ApplicationScoped;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * The manager's password reset by email (#51). Neither endpoint tells whether
 * an address is the manager's: the start answers the same and does the
 * address-dependent work in the background, and every refused confirmation
 * gets the same exception. Log lines name the manager by its public id only,
 * never an email, a code or a password (security.md).
 */
@ApplicationScoped
public class PasswordResetService {

    /** The email code: 6 digits, valid for 15 minutes, as the sign-up's (decided on #51, 2026-12-23). */
    static final Duration CODE_VALIDITY = Duration.ofMinutes(15);

    /** The 5th wrong code invalidates it (decided on #51, 2026-12-23). */
    static final int MAX_CODE_ATTEMPTS = 5;

    /** At most 5 starts per address in 15 minutes send an email (decided on #51, 2026-12-23). */
    static final int MAX_STARTS = 5;
    static final Duration START_WINDOW = Duration.ofMinutes(15);

    private static final Logger LOG = Logger.getLogger(PasswordResetService.class);

    private final PasswordResetRepository repository;
    private final PasswordHashes hashes;
    private final EmailSender email;
    private final SessionService sessions;
    private final BackgroundTasks background;
    private final Clock clock;
    // The login limiter counts any key: here the address, whatever its case.
    // Unknown addresses are counted too, so the limit does not tell them apart.
    private final LoginAttempts starts;
    private final SecureRandom random = new SecureRandom();

    PasswordResetService(PasswordResetRepository repository, PasswordHashes hashes, EmailSender email,
            SessionService sessions, BackgroundTasks background, Clock clock) {
        this.repository = repository;
        this.hashes = hashes;
        this.email = email;
        this.sessions = sessions;
        this.background = background;
        this.clock = clock;
        this.starts = new LoginAttempts(clock, MAX_STARTS, START_WINDOW);
    }

    /**
     * Sends a new code to the address if it is the active manager's, after the
     * response, unless the address took too many starts. Returns the same way
     * in every case.
     */
    public void start(String address) {
        if (starts.begin(address).isPresent()) {
            LOG.info("Password reset start ignored: too many starts for the address");
            return;
        }
        background.run("password reset start", () -> sendCode(address));
    }

    private void sendCode(String address) {
        Optional<ManagerContact> found = repository.findActiveManager(address);
        if (found.isEmpty()) {
            LOG.info("Password reset start for an address that is not the active manager's: nothing sent");
            return;
        }
        ManagerContact manager = found.get();
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        Instant now = clock.instant();
        repository.replacePending(manager.id(), hashes.hash(code), now, now.plus(CODE_VALIDITY));
        email.send(manager.email(), EmailTemplates.passwordResetCode(code, CODE_VALIDITY));
        LOG.infof("Password reset code sent to user %s", manager.id());
    }

    /**
     * Checks the code, sets the new password, revokes every refresh token
     * family of the manager and starts a new session.
     *
     * @throws PasswordResetRefusedException for any refusal, without saying why
     */
    public IssuedTokens confirm(String address, String code, String newPassword) {
        Instant now = clock.instant();
        Optional<PendingReset> counted = repository.countAttempt(address, MAX_CODE_ATTEMPTS, now);
        if (counted.isEmpty()) {
            // The same bcrypt work as a wrong code, so the response time does
            // not tell that the address has no usable code.
            hashes.matchesNone(code);
            LOG.info("Password reset refused: no usable code for the address");
            throw new PasswordResetRefusedException();
        }
        PendingReset reset = counted.get();
        if (!hashes.matches(code, reset.codeHash())) {
            LOG.infof("Password reset refused for user %s: wrong code", reset.userId());
            throw new PasswordResetRefusedException();
        }
        if (!repository.complete(reset.userId(), reset.codeHash(), hashes.hash(newPassword), now)) {
            LOG.infof("Password reset refused for user %s: the code was used or replaced meanwhile", reset.userId());
            throw new PasswordResetRefusedException();
        }
        LOG.infof("Password reset for user %s: password changed, every refresh token family revoked",
                reset.userId());
        return sessions.start(new SignedInUser(reset.userId(), reset.username(), "manager"));
    }
}
