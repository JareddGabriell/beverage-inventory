package app.beverageinventory.domain

import java.nio.charset.StandardCharsets

/** The `wa.me` link that opens WhatsApp with a text ready to send (android-architecture.md). */
object WhatsAppLink {

    /**
     * Returns `https://wa.me/<digits>?text=<encoded>`, or `https://wa.me/?text=<encoded>`
     * when [number] has no digit, so WhatsApp asks for the contact.
     *
     * @param number the number as typed (`+55 (11) 9...`): only its digits are kept
     */
    fun of(number: String?, text: String): String {
        val digits = number.orEmpty().filter { it in '0'..'9' }
        return "https://wa.me/$digits?text=${percentEncoded(text)}"
    }

    /**
     * Percent-encodes every UTF-8 byte of [text] except the unreserved
     * characters of RFC 3986, so a space is `%20`.
     * LANDMINE: not java.net.URLEncoder. It writes a space as `+`, not `%20`,
     * and its Charset overload needs Android API 33 (minSdk is 26).
     */
    private fun percentEncoded(text: String): String = buildString {
        for (byte in text.toByteArray(StandardCharsets.UTF_8)) {
            val char = (byte.toInt() and 0xFF).toChar()
            if (char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' || char in UNRESERVED_MARKS) {
                append(char)
            } else {
                append('%').append(HEX[byte.toInt() shr 4 and 0xF]).append(HEX[byte.toInt() and 0xF])
            }
        }
    }

    private const val UNRESERVED_MARKS = "-._~"
    private const val HEX = "0123456789ABCDEF"
}
