package app.beverageinventory.api.http;

import static org.assertj.core.api.Assertions.assertThat;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.io.IOException;
import java.net.URL;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * In dev mode the server listens on localhost, and Quarkus 4 then answers 400
 * to any request whose Host is not a localhost name. The Android emulator
 * reaches the development machine as 10.0.2.2 (docs/dev-environment.md), so
 * the dev profile allows that host too. Production keeps the Quarkus default.
 */
class DevHostValidationConfigTest {

    private static final String ALLOWED_HOSTS = "quarkus.http.host-validation.allowed-hosts";

    // The addresses are what the test checks: the emulator's view of the host.
    @SuppressWarnings("PMD.AvoidUsingHardCodedIP")
    @Test
    void inDevTheEmulatorHostIsAllowed() throws IOException {
        List<String> hosts = config("dev").getOptionalValues(ALLOWED_HOSTS, String.class).orElse(List.of());

        assertThat(hosts).contains("10.0.2.2", "localhost", "127.0.0.1");
    }

    @Test
    void inProductionNoHostIsAddedByTheApplication() throws IOException {
        assertThat(config("prod").getOptionalValues(ALLOWED_HOSTS, String.class)).isEmpty();
    }

    private static SmallRyeConfig config(String profile) throws IOException {
        URL properties = DevHostValidationConfigTest.class.getClassLoader().getResource("application.properties");
        assertThat(properties).as("application.properties on the classpath").isNotNull();
        return new SmallRyeConfigBuilder()
                .addDefaultInterceptors()
                .withProfile(profile)
                .withSources(new PropertiesConfigSource(properties, 250))
                .build();
    }
}
