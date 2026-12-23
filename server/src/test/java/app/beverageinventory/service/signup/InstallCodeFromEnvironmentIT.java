package app.beverageinventory.service.signup;

import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.http.CapturedLogs;
import app.beverageinventory.domain.InstallCode;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/**
 * MANAGER_INSTALL_CODE (#50), here through its property: the configured code
 * replaces the generated one, and is never written to the log. The test
 * profile starts its own application.
 */
@QuarkusTest
@TestProfile(InstallCodeFromEnvironmentIT.ConfiguredCode.class)
class InstallCodeFromEnvironmentIT {

    /**
     * Never a literal next to its key (testing.md), and drawn from a fixed
     * seed: Quarkus loads this class in two class loaders, the profile's and
     * the test's, and a random value would differ between them.
     */
    static final String CONFIGURED = InstallCode.generate(new SplittableRandom(50));

    public static class ConfiguredCode implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("manager.install-code", CONFIGURED);
        }
    }

    @Inject
    ManagerInstallCode installCode;

    @Test
    void theStartupOpensTheSignUpWithTheConfiguredCode() {
        assertThat(installCode.matches(CONFIGURED)).isTrue();
        assertThat(installCode.matches(InstallCode.generate(new SecureRandom()))).isFalse();
    }

    @Test
    void openingSaysThatTheConfiguredCodeIsUsedWithoutWritingIt() {
        List<CapturedLogs.Line> lines;
        try (CapturedLogs logs = CapturedLogs.install()) {
            installCode.open();
            lines = logs.lines();
        }

        assertThat(lines).filteredOn(line -> line.message().contains("MANAGER_INSTALL_CODE"))
                .singleElement()
                .satisfies(line -> assertThat(line.level()).isEqualTo("WARN"));
        assertThat(lines)
                .noneMatch(line -> line.message().contains(CONFIGURED)
                        || line.message().contains(InstallCode.normalize(CONFIGURED)))
                .noneMatch(line -> OpenSignUp.INSTALL_CODE_LINE.matcher(line.message()).find());
        assertThat(installCode.matches(CONFIGURED)).isTrue();
    }
}
