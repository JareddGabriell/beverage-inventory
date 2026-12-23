package app.beverageinventory.service.signup;

import app.beverageinventory.domain.LoginAttempts;
import app.beverageinventory.repository.ManagerSignUpRepository;
import app.beverageinventory.repository.PendingSignUp;
import app.beverageinventory.service.auth.IssuedTokens;
import app.beverageinventory.service.auth.PasswordHashes;
import app.beverageinventory.service.auth.SessionService;
import app.beverageinventory.service.auth.SignedInUser;
import app.beverageinventory.service.email.EmailSender;
import app.beverageinventory.service.email.EmailTemplates;
import jakarta.enterprise.context.ApplicationScoped;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.jboss.logging.Logger;

/**
 * The one-time manager sign-up (#50): the install code proves control of the
 * server, and a code sent by email proves control of the address. Log lines
 * name the manager-to-be by its public id only, never the email, username,
 * password or a code (security.md).
 */
@ApplicationScoped
public class ManagerSignUpService {

    /** The email code: 6 digits, valid for 15 minutes (decided on #50, 2026-12-23). */
    static final Duration CODE_VALIDITY = Duration.ofMinutes(15);

    /** The 5th wrong email code invalidates it (decided on #50, 2026-12-23). */
    static final int MAX_CODE_ATTEMPTS = 5;

    /** 5 wrong install codes in a row lock the start for 15 minutes (decided on #50, 2026-12-23). */
    static final int MAX_INSTALL_CODE_FAILURES = 5;
    static final Duration INSTALL_CODE_LOCK = Duration.ofMinutes(15);

    private static final Logger LOG = Logger.getLogger(ManagerSignUpService.class);

    /** The install code is one for the whole server, so its failures are counted under one key. */
    private static final String INSTALL_CODE_KEY = "install-code";

    private final ManagerSignUpRepository repository;
    private final ManagerInstallCode installCode;
    private final PasswordHashes hashes;
    private final EmailSender email;
    private final SessionService sessions;
    private final Clock clock;
    private final LoginAttempts installCodeAttempts;
    private final SecureRandom random = new SecureRandom();

    ManagerSignUpService(ManagerSignUpRepository repository, ManagerInstallCode installCode, PasswordHashes hashes,
            EmailSender email, SessionService sessions, Clock clock) {
        this.repository = repository;
        this.installCode = installCode;
        this.hashes = hashes;
        this.email = email;
        this.sessions = sessions;
        this.clock = clock;
        this.installCodeAttempts = new LoginAttempts(clock, MAX_INSTALL_CODE_FAILURES, INSTALL_CODE_LOCK);
    }

    /**
     * Checks the install code, stores the manager-to-be as the pending sign-up
     * in place of any other, and sends a new code to its email.
     *
     * @throws SignUpClosedException when the manager exists
     * @throws SignUpLockedException after repeated wrong install codes
     * @throws InstallCodeRefusedException when the install code is wrong
     */
    public void start(NewManager manager, String typedInstallCode) {
        if (repository.managerExists()) {
            LOG.info("Sign-up start refused: the manager exists");
            throw new SignUpClosedException();
        }
        Optional<Duration> lock = installCodeAttempts.begin(INSTALL_CODE_KEY);
        if (lock.isPresent()) {
            LOG.warn("Sign-up start refused: locked after repeated wrong install codes");
            throw new SignUpLockedException(lock.get());
        }
        if (!installCode.matches(typedInstallCode)) {
            LOG.warn("Sign-up start refused: wrong install code");
            throw new InstallCodeRefusedException();
        }
        installCodeAttempts.succeeded(INSTALL_CODE_KEY);

        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        Instant now = clock.instant();
        repository.replacePending(new PendingSignUp(manager.id(), manager.name(), manager.email(), manager.username(),
                hashes.hash(manager.password()), hashes.hash(code), now, now.plus(CODE_VALIDITY), 0));
        email.send(manager.email(), EmailTemplates.signUpCode(code, CODE_VALIDITY));
        LOG.infof("Sign-up started for user %s: email code sent", manager.id());
    }

    /**
     * Checks the email code of the pending sign-up, creates the manager,
     * closes the sign-up and starts a session for the manager.
     *
     * @throws SignUpClosedException when the manager exists, also when another
     *                               confirmation created it at the same time
     * @throws EmailCodeRefusedException when the code is wrong
     * @throws EmailCodeLockedException when the code took too many wrong attempts
     * @throws EmailCodeExpiredException when the code expired, or no pending
     *                                   sign-up has the id
     */
    public IssuedTokens confirm(UUID id, String code) {
        if (repository.managerExists()) {
            LOG.infof("Sign-up confirmation refused for user %s: the manager exists", id);
            throw new SignUpClosedException();
        }
        Instant now = clock.instant();
        Optional<PendingSignUp> counted = repository.countAttempt(id, MAX_CODE_ATTEMPTS, now);
        if (counted.isEmpty()) {
            throw refusal(id);
        }
        PendingSignUp signUp = counted.get();
        if (!hashes.matches(code, signUp.codeHash())) {
            if (signUp.attempts() >= MAX_CODE_ATTEMPTS) {
                LOG.infof("Sign-up confirmation refused for user %s: wrong code, no attempt left", id);
                throw new EmailCodeLockedException();
            }
            LOG.infof("Sign-up confirmation refused for user %s: wrong code", id);
            throw new EmailCodeRefusedException();
        }
        if (!repository.createManager(id, now)) {
            LOG.infof("Sign-up confirmation refused for user %s: another confirmation created the manager", id);
            throw new SignUpClosedException();
        }
        installCode.close();
        LOG.infof("Sign-up confirmed: manager %s created", id);
        return sessions.start(new SignedInUser(id, signUp.name(), "manager"));
    }

    /** Why no attempt could be counted: decided on the stored state. */
    private RuntimeException refusal(UUID id) {
        if (repository.managerExists()) {
            LOG.infof("Sign-up confirmation refused for user %s: the manager exists", id);
            return new SignUpClosedException();
        }
        Optional<PendingSignUp> pending = repository.find(id);
        if (pending.isPresent() && pending.get().attempts() >= MAX_CODE_ATTEMPTS) {
            LOG.infof("Sign-up confirmation refused for user %s: no attempt left", id);
            return new EmailCodeLockedException();
        }
        LOG.infof("Sign-up confirmation refused for user %s: expired, replaced or unknown", id);
        return new EmailCodeExpiredException();
    }
}
