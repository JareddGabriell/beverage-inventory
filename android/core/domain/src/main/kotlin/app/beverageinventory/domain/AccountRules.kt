package app.beverageinventory.domain

/**
 * The rules of an account that the app checks before it calls the server. The
 * server checks them again, with the same bounds.
 */
object AccountRules {

    /** The digits of a code sent by email. */
    const val EMAIL_CODE_LENGTH = 6

    val PASSWORD_LENGTH = 8..128

    /** Whether [password] can be chosen as a new password: not blank, 8 to 128 characters. */
    fun isValidNewPassword(password: String): Boolean =
        password.isNotBlank() && password.length in PASSWORD_LENGTH

    /** The digits of [typed], up to the length of a code, so a code pasted with spaces works. */
    fun emailCodeOf(typed: String): String = typed.filter { it in '0'..'9' }.take(EMAIL_CODE_LENGTH)
}
