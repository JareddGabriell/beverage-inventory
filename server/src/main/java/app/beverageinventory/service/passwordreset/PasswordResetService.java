package app.beverageinventory.service.passwordreset;

import app.beverageinventory.domain.EmailCode;
import app.beverageinventory.domain.LoginAttempts;
import app.beverageinventory.repository.PasswordResetRepository;
import app.beverageinventory.repository.PendingReset;
import app.beverageinventory.repository.UserContact;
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
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * The password reset by email (#51), for every active account that has one,
 * the manager's and the staff's (#137). Neither endpoint tells whether an
 * address is of an account: the start answers the same and does the
 * address-dependent work in the background, and every refused confirmation
 * gets the same exception. Log lines name the user by the public id only,
 * never an email, a code or a password (security.md).
 */
@ApplicationScoped
public class PasswordResetService {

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
     * Sends a new code to the address if it is of an active account, after the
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
        Optional<UserContact> found = repository.findActiveUser(address);
        if (found.isEmpty()) {
            LOG.info("Password reset start for an address of no active account: nothing sent");
            return;
        }
        UserContact user = found.get();
        String code = EmailCode.generate(random);
        Instant now = clock.instant();
        repository.replacePending(user.id(), hashes.hash(code), now, now.plus(EmailCode.VALIDITY));
        email.send(user.email(), EmailTemplates.passwordResetCode(code, EmailCode.VALIDITY));
        LOG.infof("Password reset code sent to user %s", user.id());
    }

    /**
     * Checks the code, sets the new password, revokes every refresh token
     * family of the user and starts a new session with the user's own role.
     *
     * @throws PasswordResetRefusedException for any refusal, without saying why
     */
    public IssuedTokens confirm(String address, String code, String newPassword) {
        Instant now = clock.instant();
        Optional<PendingReset> counted = repository.countAttempt(address, EmailCode.MAX_ATTEMPTS, now);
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
            LOG.infof("Password reset refused for user %s: the code was used or replaced, or the account deactivated, meanwhile",
                    reset.userId());
            throw new PasswordResetRefusedException();
        }
        LOG.infof("Password reset for user %s: password changed, every refresh token family revoked",
                reset.userId());
        return sessions.start(new SignedInUser(reset.userId(), reset.username(), reset.role()));
    }
}
