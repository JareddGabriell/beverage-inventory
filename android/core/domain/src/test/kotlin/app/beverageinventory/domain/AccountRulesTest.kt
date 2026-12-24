package app.beverageinventory.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.jupiter.api.Test

class AccountRulesTest {

    @Test
    fun `a new password has 8 to 128 characters`() {
        assertThat(AccountRules.isValidNewPassword("a".repeat(7))).isFalse()
        assertThat(AccountRules.isValidNewPassword("a".repeat(8))).isTrue()
        assertThat(AccountRules.isValidNewPassword("a".repeat(128))).isTrue()
        assertThat(AccountRules.isValidNewPassword("a".repeat(129))).isFalse()
    }

    @Test
    fun `a password of spaces only is refused, as on the server`() {
        assertThat(AccountRules.isValidNewPassword(" ".repeat(8))).isFalse()
    }

    @Test
    fun `an email code keeps only digits`() {
        assertThat(AccountRules.emailCodeOf("012 345")).isEqualTo("012345")
        assertThat(AccountRules.emailCodeOf("a1-2")).isEqualTo("12")
    }

    @Test
    fun `an email code keeps only the digits 0 to 9, the ones the server accepts`() {
        assertThat(AccountRules.emailCodeOf("\u0661\u0662" + "34")).isEqualTo("34")
    }

    @Test
    fun `an email code stops at 6 digits`() {
        assertThat(AccountRules.emailCodeOf("01234567")).isEqualTo("012345")
    }
}
