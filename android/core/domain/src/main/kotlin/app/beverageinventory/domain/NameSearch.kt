package app.beverageinventory.domain

import java.text.Normalizer
import java.util.Locale

/** The accents, once [Normalizer] has taken each one apart from its letter. */
private val ACCENTS = Regex("\\p{Mn}+")

/** The search of a product by its name. */
object NameSearch {

    /** Whether [name] has what was [typed] in it, whatever the case and the accents. A blank search finds every name. */
    fun matches(name: String, typed: String): Boolean = plain(typed.trim()) in plain(name)

    private fun plain(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase(Locale.ROOT)
}
