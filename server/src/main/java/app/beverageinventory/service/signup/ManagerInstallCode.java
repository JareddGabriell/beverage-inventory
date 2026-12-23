package app.beverageinventory.service.signup;

import app.beverageinventory.domain.InstallCode;
import app.beverageinventory.repository.ManagerSignUpRepository;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * The install code that proves control of the server at sign-up (#50). While
 * no manager exists, the startup opens the sign-up: it generates a code and
 * writes it to the log once, at WARN. Only the SHA-256 of the code is kept,
 * and a typed code is compared in constant time. The code has 100 random
 * bits, so a fast hash is enough.
 *
 * <p>LANDMINE: the generated code is the one secret written to the log, by
 * decision (security.md): only while no manager exists, once per opening.
 * Never log the code at any other place, and never log the configured one.
 */
@Singleton
public class ManagerInstallCode {

    private static final Logger LOG = Logger.getLogger(ManagerInstallCode.class);

    private final ManagerSignUpRepository repository;
    private final Optional<String> configured;
    private final SecureRandom random = new SecureRandom();

    /** The SHA-256 of the normalized code; null while the sign-up is closed. */
    private final AtomicReference<byte[]> hash = new AtomicReference<>();

    ManagerInstallCode(ManagerSignUpRepository repository,
            @ConfigProperty(name = "manager.install-code") Optional<String> configured) {
        this.repository = repository;
        this.configured = configured;
    }

    void onStart(@Observes StartupEvent event) {
        open();
    }

    /**
     * Opens the sign-up while no manager exists, with the configured code or
     * else a new one, and closes it otherwise.
     */
    void open() {
        if (repository.managerExists()) {
            hash.set(null);
            return;
        }
        if (configured.isPresent()) {
            hash.set(sha256(InstallCode.normalize(configured.get())));
            LOG.warn("Manager sign-up is open with the install code from MANAGER_INSTALL_CODE");
            return;
        }
        String code = InstallCode.generate(random);
        hash.set(sha256(InstallCode.normalize(code)));
        LOG.warnf("Manager sign-up is open. Install code: %s", code);
    }

    /** Closes the sign-up: the manager was just created, so the code is single-use. */
    void close() {
        hash.set(null);
    }

    /** Whether the typed code is the install code; always false while the sign-up is closed. */
    public boolean matches(String typed) {
        byte[] expected = hash.get();
        return expected != null && MessageDigest.isEqual(expected, sha256(InstallCode.normalize(typed)));
    }

    private static byte[] sha256(String code) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("the JDK has no SHA-256", e);
        }
    }
}
