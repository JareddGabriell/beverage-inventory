package app.beverageinventory.service.signup;

import static org.assertj.core.api.Assertions.assertThat;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.io.IOException;
import java.net.URL;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * MANAGER_INSTALL_CODE replaces the generated install code of #50, in every
 * profile, and is optional. Reads the real application.properties with
 * SmallRye Config, the way Quarkus resolves it.
 */
class InstallCodeConfigTest {

    private static final String KEY = "manager.install-code";

    @Test
    void theEnvironmentVariableReplacesTheGeneratedCodeInEveryProfile() throws IOException {
        String code = UUID.randomUUID().toString();
        for (String profile : new String[] {"prod", "dev", "test"}) {
            SmallRyeConfig config = config(profile, Map.of("MANAGER_INSTALL_CODE", code));

            assertThat(config.getOptionalValue(KEY, String.class)).as(profile).hasValue(code);
        }
    }

    @Test
    void withoutTheVariableThereIsNoConfiguredCode() throws IOException {
        for (String profile : new String[] {"prod", "dev", "test"}) {
            SmallRyeConfig config = config(profile, Map.of());

            assertThat(config.getOptionalValue(KEY, String.class)).as(profile).isEmpty();
        }
    }

    private static SmallRyeConfig config(String profile, Map<String, String> environment) throws IOException {
        URL properties = InstallCodeConfigTest.class.getClassLoader().getResource("application.properties");
        assertThat(properties).as("application.properties on the classpath").isNotNull();
        return new SmallRyeConfigBuilder()
                .addDefaultInterceptors()
                .withProfile(profile)
                .withSources(new PropertiesConfigSource(properties, 250))
                .withSources(new PropertiesConfigSource(environment, "environment", 300))
                .build();
    }
}
