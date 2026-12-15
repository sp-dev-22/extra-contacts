package com.spdev22.extracontacts.util

/**
 * Phone number helpers shared across the app.
 *
 * The "smart +91" rule: a bare 10-digit number gets +91 added automatically;
 * a number that already carries an international prefix (+1, +44, ...) is left
 * exactly as the user typed it.
 */
object PhoneUtils {

    /** Digits only, used for matching / duplicate detection. */
    fun digits(raw: String?): String = (raw ?: "").filter { it.isDigit() }

    /**
     * Full normalised number — country-code aware, so an Indian number and a
     * US number that share their last 10 digits are NOT the same contact.
     * A bare 10-digit number is treated as Indian (+91), exactly like
     * [normalize] does, so old and new rows still match each other.
     * Examples: "+91 98765 43210" -> "919876543210", "+1 415 555 0132" ->
     * "14155550132", "09876543210" -> "919876543210".
     */
    fun matchKey(raw: String?): String = digits(normalize(raw ?: ""))

    /**
     * Normalise a user-typed number into a stored form.
     *  - "+..."  -> kept, digits preserved
     *  - 10 digits -> prefixed with +91
     *  - 11 digits starting with 0 -> leading 0 dropped, +91 added
     *  - 12 digits starting with 91 -> + added
     *  - anything else -> best effort with a leading +
     */
    fun normalize(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("+")) return "+" + digits(trimmed)
        val d = digits(trimmed)
        return when {
            d.isEmpty() -> trimmed
            d.length == 10 -> "+91$d"
            d.length == 11 && d.startsWith("0") -> "+91${d.substring(1)}"
            d.length == 12 && d.startsWith("91") -> "+$d"
            else -> "+$d"
        }
    }

    /** Pretty form for display: groups the tail digits of an Indian number. */
    fun pretty(stored: String): String {
        val d = digits(stored)
        return when {
            stored.startsWith("+91") && d.length == 12 ->
                "+91 ${d.substring(2, 7)} ${d.substring(7)}"
            else -> stored
        }
    }
}
