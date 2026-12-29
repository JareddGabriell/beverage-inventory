package app.beverageinventory.service.auth;

import app.beverageinventory.domain.LoginAttempts;
import app.beverageinventory.repository.UserCredentials;
import app.beverageinventory.repository.UserRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * Signs a user in with a username and a password (#47). Log lines name users
 * by their public id only, never by username (security.md).
 */
@ApplicationScoped
public class LoginService {

    private static final Logger LOG = Logger.getLogger(LoginService.class);

    private final UserRepository users;
    private final PasswordHashes hashes;
    private final LoginAttempts attempts;
    private final SessionService sessions;

    LoginService(UserRepository users, PasswordHashes hashes, LoginAttempts attempts, SessionService sessions) {
        this.users = users;
        this.hashes = hashes;
        this.attempts = attempts;
        this.sessions = sessions;
    }

    /**
     * Checks the username and the password, starts a refresh token family and
     * issues an access token and its first refresh token.
     *
     * @throws LoginLockedException when the username is locked after repeated failures
     * @throws LoginFailedException when the username is unknown, the password is
     *                              wrong or the account is inactive, without saying which
     */
    public IssuedTokens login(String username, String password) {
        Optional<Duration> lock = attempts.begin(username);
        if (lock.isPresent()) {
            LOG.warn("Login refused: the username is locked after repeated failed logins");
            throw new LoginLockedException(lock.get());
        }
        Optional<UserCredentials> found = users.findCredentials(username);
        if (found.isEmpty()) {
            // The same bcrypt work as a wrong password, so the response time
            // does not tell that the username does not exist.
            hashes.matchesNone(password);
            LOG.info("Login failed for an unknown username");
            throw new LoginFailedException();
        }
        UserCredentials user = found.get();
        if (!hashes.matches(password, user.passwordHash())) {
            LOG.infof("Login failed for user %s: wrong password", user.id());
            throw new LoginFailedException();
        }
        if (!user.active()) {
            LOG.infof("Login failed for user %s: the account is inactive", user.id());
            throw new LoginFailedException();
        }
        attempts.succeeded(username);
        LOG.infof("Login succeeded for user %s", user.id());
        return sessions.start(new SignedInUser(user.id(), user.username(), user.role()));
    }
}
