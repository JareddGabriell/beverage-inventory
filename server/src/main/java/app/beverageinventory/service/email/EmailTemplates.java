package app.beverageinventory.service.email;

import java.time.Duration;

/**
 * The emails the server sends (#49), as plain text. The manager and the staff
 * read them, so the subjects and bodies are in pt-BR: the second exception to English in
 * the repository, after the Android strings (AGENTS.md). Comments and names
 * stay in English.
 */
public final class EmailTemplates {

    private EmailTemplates() {
    }

    /** The code that confirms the manager's email during sign-up (#50). */
    public static Email signUpCode(String code, Duration validity) {
        return fill("Código de confirmação do cadastro", """
                Olá!

                Use este código para confirmar o seu e-mail no cadastro de gerente:

                {code}

                O código vale por {validity}. Se você não pediu este cadastro, ignore este e-mail.
                """, code, validity);
    }

    /** The code that confirms the email of a new staff member (#137). */
    public static Email staffSignUpCode(String code, Duration validity) {
        return fill("Código de confirmação do cadastro", """
                Olá!

                Use este código para confirmar o seu e-mail no cadastro da equipe:

                {code}

                O código vale por {validity}. Se você não pediu este cadastro, ignore este e-mail.
                """, code, validity);
    }

    /** The code that resets a password (#51): the manager's or, since #137, a staff member's. */
    public static Email passwordResetCode(String code, Duration validity) {
        return fill("Código para redefinir a senha", """
                Olá!

                Use este código para redefinir a sua senha:

                {code}

                O código vale por {validity}. Se você não pediu a redefinição, ignore este e-mail: \
                a sua senha continua a mesma.
                """, code, validity);
    }

    /** Line breaks stay \n on every platform, so no format string with %n. */
    private static Email fill(String subject, String text, String code, Duration validity) {
        return new Email(subject, text.replace("{code}", code).replace("{validity}", minutes(validity)));
    }

    private static String minutes(Duration validity) {
        if (validity.isNegative() || validity.isZero() || validity.toSecondsPart() != 0 || validity.toNanosPart() != 0) {
            throw new IllegalArgumentException("The validity of a code must be a positive whole number of minutes");
        }
        long minutes = validity.toMinutes();
        return minutes == 1 ? "1 minuto" : minutes + " minutos";
    }
}
