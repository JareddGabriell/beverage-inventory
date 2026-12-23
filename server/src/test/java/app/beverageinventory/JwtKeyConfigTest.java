package app.beverageinventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.io.IOException;
import java.net.URL;
import java.util.Map;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

/**
 * The JWT keys of #47 come from the environment in production, with no
 * default (security.md), and no profile commits a key. Reads the real
 * application.properties with SmallRye Config, the way Quarkus resolves it.
 */
class JwtKeyConfigTest {

    private static final String SIGN_KEY = "smallrye.jwt.sign.key";
    private static final String VERIFY_KEY = "mp.jwt.verify.publickey";

    @Test
    void inProductionTheSigningKeyIsTheEnvironmentVariable() throws IOException {
        SmallRyeConfig config = config("prod", Map.of("JWT_PRIVATE_KEY", "private-key-from-the-environment"));

        assertThat(config.getValue(SIGN_KEY, String.class)).isEqualTo("private-key-from-the-environment");
    }

    @Test
    void inProductionTheVerificationKeyIsTheEnvironmentVariable() throws IOException {
        SmallRyeConfig config = config("prod", Map.of("JWT_PUBLIC_KEY", "public-key-from-the-environment"));

        assertThat(config.getValue(VERIFY_KEY, String.class)).isEqualTo("public-key-from-the-environment");
    }

    @Test
    void inProductionAMissingSigningKeyIsAnErrorNamingTheVariable() throws IOException {
        SmallRyeConfig config = config("prod", Map.of());

        assertThatThrownBy(() -> config.getValue(SIGN_KEY, String.class))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("JWT_PRIVATE_KEY");
    }

    @Test
    void inProductionAMissingVerificationKeyIsAnErrorNamingTheVariable() throws IOException {
        SmallRyeConfig config = config("prod", Map.of());

        assertThatThrownBy(() -> config.getValue(VERIFY_KEY, String.class))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("JWT_PUBLIC_KEY");
    }

    /** In dev and test, smallrye-jwt generates a key pair when none is configured. */
    @Test
    void devAndTestConfigureNoKey() throws IOException {
        for (String profile : new String[] {"dev", "test"}) {
            SmallRyeConfig config = config(profile, Map.of());

            assertThat(config.getOptionalValue(SIGN_KEY, String.class)).as(profile).isEmpty();
            assertThat(config.getOptionalValue(VERIFY_KEY, String.class)).as(profile).isEmpty();
        }
    }

    private static SmallRyeConfig config(String profile, Map<String, String> environment) throws IOException {
        URL properties = JwtKeyConfigTest.class.getClassLoader().getResource("application.properties");
        assertThat(properties).as("application.properties on the classpath").isNotNull();
        return new SmallRyeConfigBuilder()
                .addDefaultInterceptors()
                .withProfile(profile)
                .withSources(new PropertiesConfigSource(properties, 250))
                .withSources(new PropertiesConfigSource(environment, "environment", 300))
                .build();
    }
}
