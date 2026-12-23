package app.beverageinventory.service.email;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.List;
import org.eclipse.microprofile.config.Config;

/**
 * Stops the startup when the mailer sends for real and its SMTP connection is
 * incomplete (#49, security.md). In production every key comes from an
 * environment variable (application.properties).
 *
 * <p>LANDMINE: Quarkus fails the startup by itself only for a missing
 * SMTP_HOST. Port, username, password and sender are optional in the
 * mailer's configuration, and SmallRye Config leaves an optional value empty
 * when the variable of its expression is missing, so without this check a
 * server with no SMTP_PASSWORD would start and fail on the first email.
 * MailerConfigTest fails if a key is dropped from {@link #REQUIRED}.
 */
@ApplicationScoped
class SmtpSettings {

    static final List<String> REQUIRED = List.of(
            "quarkus.mailer.host",
            "quarkus.mailer.port",
            "quarkus.mailer.username",
            "quarkus.mailer.password",
            "quarkus.mailer.from");

    void onStart(@Observes StartupEvent event, Config config) {
        requireComplete(config);
    }

    /**
     * Throws {@link java.util.NoSuchElementException} for the first missing
     * key; its message names the key, or the environment variable of its
     * expression. Nothing to check in mock mode, which dev and test set.
     */
    static void requireComplete(Config config) {
        if (config.getOptionalValue("quarkus.mailer.mock", Boolean.class).orElse(false)) {
            return;
        }
        for (String key : REQUIRED) {
            config.getValue(key, String.class);
        }
    }
}
