package app.beverageinventory.domain

/**
 * The rules of an account that the app checks before it calls the server. The
 * server checks them again, with the same bounds.
 */
object AccountRules {

    /** The digits of a code sent by email. */
    const val EMAIL_CODE_LENGTH = 6

    val PASSWORD_LENGTH = 8..128

    /** The most characters of a name or a username that the server takes. */
    const val NAME_MAX_LENGTH = 100

    /** Whether [password] can be chosen as a new password: not blank, 8 to 128 characters. */
    fun isValidNewPassword(password: String): Boolean =
        password.isNotBlank() && password.length in PASSWORD_LENGTH

    /** The digits of [typed], up to the length of a code, so a code pasted with spaces works. */
    fun emailCodeOf(typed: String): String = typed.filter { it in '0'..'9' }.take(EMAIL_CODE_LENGTH)

    /** The characters of a staff invite code, shown in groups of 4 such as ABCD-EFGH-IJKL. */
    const val INVITE_CODE_LENGTH = 12

    /**
     * The characters of [typed] that an invite code can have, upper case, up
     * to the length of a code. The server reads a code whatever its case,
     * hyphens and spaces, in the RFC 4648 base32 alphabet (A to Z, 2 to 7).
     */
    fun inviteCodeOf(typed: String): String = typed
        .map { it.uppercaseChar() }
        .filter { it in 'A'..'Z' || it in '2'..'7' }
        .take(INVITE_CODE_LENGTH)
        .joinToString("")
}
