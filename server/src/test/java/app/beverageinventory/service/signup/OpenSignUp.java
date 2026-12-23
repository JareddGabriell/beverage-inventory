package app.beverageinventory.service.signup;

import app.beverageinventory.api.http.CapturedLogs;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Opens the manager sign-up the way the startup does, for the *IT tests, and
 * reads the install code from its log line, as a person reads it.
 */
public final class OpenSignUp {

    /** The stable message of the install code line, with the code as its last word. */
    public static final Pattern INSTALL_CODE_LINE =
            Pattern.compile("Manager sign-up is open\\. Install code: ([A-Z2-7]{4}(?:-[A-Z2-7]{4}){4})");

    private OpenSignUp() {
    }

    /** Opens the sign-up with a new code and returns it. */
    public static String openAndReadCode(ManagerInstallCode installCode) {
        try (CapturedLogs logs = CapturedLogs.install()) {
            installCode.open();
            return logs.lines().stream()
                    .map(line -> INSTALL_CODE_LINE.matcher(line.message()))
                    .filter(Matcher::matches)
                    .map(matcher -> matcher.group(1))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("no install code line in the log"));
        }
    }

    /** Opens or closes the sign-up, as the startup does, without reading the code. */
    public static void reopen(ManagerInstallCode installCode) {
        installCode.open();
    }
}
