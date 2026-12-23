package app.beverageinventory.service.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.mailer.runtime.Mailers;
import io.quarkus.mailer.runtime.MailerRuntimeConfig;
import io.quarkus.mailer.runtime.MailersRuntimeConfig;
import io.quarkus.runtime.configuration.DurationConverter;
import io.smallrye.config.ConfigValidationException;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.io.IOException;
import java.net.URL;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The SMTP connection of #49 comes from the environment in production, with
 * no default (security.md), and no profile commits an SMTP login. Reads the
 * real application.properties into the mailer's own configuration mapping,
 * which Quarkus builds and validates at startup, and runs the startup check
 * of {@link SmtpSettings}: either failing here is a server that does not start.
 */
class MailerConfigTest {

    /** Random, and never a literal next to its key (testing.md). */
    private static final String PASSWORD = UUID.randomUUID().toString();

    private static final Map<String, String> SMTP_ENVIRONMENT = Map.of(
            "SMTP_HOST", "smtp.example.com",
            "SMTP_PORT", "587",
            "SMTP_USERNAME", "estoque-smtp",
            "SMTP_PASSWORD", PASSWORD,
            "SMTP_FROM", "estoque@example.com");

    @Test
    void inProductionTheSmtpConnectionComesFromTheEnvironment() throws IOException {
        MailerRuntimeConfig mailer = defaultMailer(config("prod", SMTP_ENVIRONMENT));

        assertThat(mailer.host()).isEqualTo("smtp.example.com");
        assertThat(mailer.port()).hasValue(587);
        assertThat(mailer.username()).hasValue("estoque-smtp");
        assertThat(mailer.password()).hasValue(PASSWORD);
        assertThat(mailer.from()).hasValue("estoque@example.com");
    }

    /** The login is never sent in clear text, and a server that does not ask for it is refused. */
    @Test
    void inProductionTheConnectionRequiresStartTlsAndALogin() throws IOException {
        MailerRuntimeConfig mailer = defaultMailer(config("prod", SMTP_ENVIRONMENT));

        assertThat(mailer.startTLS()).isEqualTo("REQUIRED");
        assertThat(mailer.login()).isEqualTo("REQUIRED");
    }

    @Test
    void inProductionTheMailerSendsForReal() throws IOException {
        MailerRuntimeConfig mailer = defaultMailer(config("prod", SMTP_ENVIRONMENT));

        // Unset means false in prod (io.quarkus.mailer.runtime.Mailers).
        assertThat(mailer.mock().orElse(false)).as("quarkus.mailer.mock").isFalse();
    }

    @Test
    void inProductionEachMissingVariableStopsTheStartupAndIsNamed() {
        for (String variable : SMTP_ENVIRONMENT.keySet()) {
            Map<String, String> environment = new HashMap<>(SMTP_ENVIRONMENT);
            environment.remove(variable);

            // SMTP_HOST fails the mapping itself; the other keys are optional
            // there, and a missing variable would leave them empty without SmtpSettings.
            assertThatThrownBy(() -> SmtpSettings.requireComplete(config("prod", environment)))
                    .as(variable)
                    .isInstanceOfAny(ConfigValidationException.class, NoSuchElementException.class)
                    .hasMessageContaining(variable);
        }
    }

    /** Test keeps every message in the mock mailbox and holds no SMTP login. */
    @Test
    void testUsesTheMockMailboxWithoutCredentials() throws IOException {
        SmallRyeConfig config = config("test", Map.of());
        MailerRuntimeConfig mailer = defaultMailer(config);

        assertThat(mailer.mock()).hasValue(true);
        assertThat(mailer.username()).isEmpty();
        assertThat(mailer.password()).isEmpty();
        assertThatCode(() -> SmtpSettings.requireComplete(config)).doesNotThrowAnyException();
    }

    /**
     * Dev sends for real to Mailpit on this machine (infra/docker-compose.yml,
     * profile dev), which needs no login and offers no TLS (#50).
     */
    @Test
    void devSendsToMailpitWithoutALogin() throws IOException {
        SmallRyeConfig config = config("dev", Map.of());
        MailerRuntimeConfig mailer = defaultMailer(config);

        assertThat(mailer.mock().orElse(true)).as("quarkus.mailer.mock").isFalse();
        assertThat(mailer.host()).isEqualTo("localhost");
        assertThat(mailer.port()).hasValue(1025);
        assertThat(mailer.login()).isEqualTo("DISABLED");
        assertThat(mailer.startTLS()).isEqualTo("DISABLED");
        assertThat(mailer.username()).isEmpty();
        assertThat(mailer.password()).isEmpty();
        assertThatCode(() -> SmtpSettings.requireComplete(config)).doesNotThrowAnyException();
    }

    @Test
    void inProductionACompleteEnvironmentPassesTheStartupCheck() throws IOException {
        SmallRyeConfig config = config("prod", SMTP_ENVIRONMENT);

        assertThatCode(() -> SmtpSettings.requireComplete(config)).doesNotThrowAnyException();
    }

    private static MailerRuntimeConfig defaultMailer(SmallRyeConfig config) {
        return config.getConfigMapping(MailersRuntimeConfig.class).mailers().get(Mailers.DEFAULT_MAILER_NAME);
    }

    private static SmallRyeConfig config(String profile, Map<String, String> environment) throws IOException {
        URL properties = MailerConfigTest.class.getClassLoader().getResource("application.properties");
        assertThat(properties).as("application.properties on the classpath").isNotNull();
        return new SmallRyeConfigBuilder()
                .addDefaultInterceptors()
                .withProfile(profile)
                // Quarkus's own converter for durations such as the mailer's default "60S".
                .withConverter(Duration.class, 100, new DurationConverter())
                .withMapping(MailersRuntimeConfig.class)
                .withSources(new PropertiesConfigSource(properties, 250))
                .withSources(new PropertiesConfigSource(environment, "environment", 300))
                .build();
    }
}
