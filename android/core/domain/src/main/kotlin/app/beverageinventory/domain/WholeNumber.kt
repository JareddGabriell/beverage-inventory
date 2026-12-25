package app.beverageinventory.domain

// LANDMINE: [0-9] and not toIntOrNull alone, which also takes a sign and the digits of other scripts.
private val WHOLE_NUMBER = Regex("[0-9]+")

/**
 * Reads a whole number from 0 as typed in a field, spaces around it aside.
 * Null for anything else, a number too long for an Int included.
 */
internal fun wholeNumber(typed: String): Int? = typed.trim().takeIf(WHOLE_NUMBER::matches)?.toIntOrNull()
