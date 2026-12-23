package app.beverageinventory.service.signup;

import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.api.http.CapturedLogs;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The install code of #50 at startup: while no manager exists, the server
 * generates one and writes it once to the log at WARN, with a stable message.
 * The test opens the sign-up again the way the startup does, under a log capture.
 */
@QuarkusTest
class ManagerInstallCodeIT {

    @Inject
    ManagerInstallCode installCode;

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    private TestUsers users;

    @BeforeEach
    void open() {
        users = TestUsers.open(dataSource, hashes);
    }

    @AfterEach
    void close() throws SQLException {
        users.close();
        installCode.open();
    }

    @Test
    void whileNoManagerExistsTheCodeIsWrittenOnceAtWarn() {
        List<CapturedLogs.Line> lines;
        try (CapturedLogs logs = CapturedLogs.install()) {
            installCode.open();
            lines = logs.lines().stream().filter(line -> line.message().contains("Install code")).toList();
        }

        assertThat(lines).hasSize(1);
        assertThat(lines.getFirst().level()).isEqualTo("WARN");
        assertThat(OpenSignUp.INSTALL_CODE_LINE.matcher(lines.getFirst().message()).matches()).as(lines.getFirst().message()).isTrue();
    }

    @Test
    void theWrittenCodeMatchesWhateverItsCaseHyphensAndSpaces() {
        String code = openAndReadCode();

        assertThat(installCode.matches(code)).isTrue();
        assertThat(installCode.matches(" " + code.replace("-", " ").toLowerCase(Locale.ROOT))).isTrue();
        assertThat(installCode.matches("AAAA-AAAA-AAAA-AAAA-AAAA")).isFalse();
    }

    @Test
    void eachOpeningGeneratesANewCode() {
        String first = openAndReadCode();
        String second = openAndReadCode();

        assertThat(second).isNotEqualTo(first);
        assertThat(installCode.matches(first)).isFalse();
    }

    @Test
    void onceAManagerExistsNoCodeIsWrittenAndNoneMatches() throws SQLException {
        String code = openAndReadCode();
        users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", true);

        try (CapturedLogs logs = CapturedLogs.install()) {
            installCode.open();

            assertThat(logs.lines()).noneMatch(line -> line.message().contains("Install code"));
        }
        assertThat(installCode.matches(code)).isFalse();
    }

    private String openAndReadCode() {
        return OpenSignUp.openAndReadCode(installCode);
    }
}
