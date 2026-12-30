package app.beverageinventory.service.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The email templates of #49, in pt-BR: the second exception to English in the repository (AGENTS.md). */
class EmailTemplatesTest {

    @Test
    void theSignUpCodeEmail() {
        Email email = EmailTemplates.signUpCode("482913", Duration.ofMinutes(15));

        assertThat(email.subject()).isEqualTo("Código de confirmação do cadastro");
        assertThat(email.text()).isEqualTo("""
                Olá!

                Use este código para confirmar o seu e-mail no cadastro de gerente:

                482913

                O código vale por 15 minutos. Se você não pediu este cadastro, ignore este e-mail.
                """);
    }

    @Test
    void theStaffSignUpCodeEmail() {
        Email email = EmailTemplates.staffSignUpCode("316048", Duration.ofMinutes(15));

        assertThat(email.subject()).isEqualTo("Código de confirmação do cadastro");
        assertThat(email.text()).isEqualTo("""
                Olá!

                Use este código para confirmar o seu e-mail no cadastro da equipe:

                316048

                O código vale por 15 minutos. Se você não pediu este cadastro, ignore este e-mail.
                """);
    }

    @Test
    void thePasswordResetCodeEmail() {
        Email email = EmailTemplates.passwordResetCode("705162", Duration.ofMinutes(30));

        assertThat(email.subject()).isEqualTo("Código para redefinir a senha");
        assertThat(email.text()).isEqualTo("""
                Olá!

                Use este código para redefinir a sua senha:

                705162

                O código vale por 30 minutos. Se você não pediu a redefinição, ignore este e-mail: \
                a sua senha continua a mesma.
                """);
    }

    @Test
    void oneMinuteIsSingular() {
        assertThat(EmailTemplates.signUpCode("482913", Duration.ofMinutes(1)).text())
                .contains("O código vale por 1 minuto.");
    }

    @Test
    void aValidityThatIsNotAWholeNumberOfMinutesIsRefused() {
        assertThatThrownBy(() -> EmailTemplates.signUpCode("482913", Duration.ofSeconds(90)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EmailTemplates.passwordResetCode("705162", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
