package app.beverageinventory.domain

/** The rules of a supplier's fields that the app checks before it saves one. */
object SupplierRules {

    private const val COUNTRY_CODE = "55"

    /** The first group is the area code, which has no 0. A mobile number starts with 9, a landline with 2 to 9. */
    // LANDMINE: [0-9] and not \d, which on Android also matches the digits of other scripts.
    private val NATIONAL_NUMBER = Regex("([1-9]{2})(9[0-9]{4}|[2-9][0-9]{3})([0-9]{4})")

    /** The area code and the 9 digits of a mobile number. Anything longer has a country code. */
    private const val LONGEST_NATIONAL_NUMBER = 11

    /**
     * The digits of a Brazilian number [typed] with its area code, after the
     * country code 55, which may be left out; null when it is not one. The
     * digits go into a `wa.me` link, which needs the country code.
     */
    fun whatsappOf(typed: String): String? {
        val compact = typed.filterNot { it.isWhitespace() || it in "()-" }
        val digits = compact.removePrefix("+")
        // 55 is an area code too, so only the length or a plus tells that it is the country.
        val hasCountryCode = compact.startsWith("+") || digits.length > LONGEST_NATIONAL_NUMBER
        if (hasCountryCode && !digits.startsWith(COUNTRY_CODE)) return null
        val national = if (hasCountryCode) digits.removePrefix(COUNTRY_CODE) else digits
        return if (NATIONAL_NUMBER.matches(national)) COUNTRY_CODE + national else null
    }

    /** A [stored] number as people write it, such as (11) 90000-0000. Any other text stays as it is. */
    fun formattedWhatsapp(stored: String): String {
        if (!stored.startsWith(COUNTRY_CODE)) return stored
        val number = NATIONAL_NUMBER.matchEntire(stored.removePrefix(COUNTRY_CODE)) ?: return stored
        val (areaCode, start, end) = number.destructured
        return "($areaCode) $start-$end"
    }
}
