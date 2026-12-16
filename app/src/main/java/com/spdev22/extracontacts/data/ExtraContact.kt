package com.spdev22.extracontacts.data

import java.util.Calendar

/**
 * A contact saved in the private, offline Extra Contacts list.
 *
 * Note on naming: the UI calls [tags] "Categories" (the user-defined,
 * multi-value categorisation). Internally — and in the SQLite column — it is
 * still called `tags` for backward compatibility with existing databases.
 *
 * Fields include [email] (kept when copying from Phonebook Contacts),
 * [extraPhones] (a contact's 2nd, 3rd... numbers — stored separately, never
 * joined into [phone]) and [birthday] (stored as "MM-dd", e.g. "12-05").
 */
data class ExtraContact(
    val id: Long = 0L,
    val name: String,
    val phone: String,
    val tags: List<String> = emptyList(),
    val notes: String = "",
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val email: String = "",
    val extraPhones: List<String> = emptyList(),
    val birthday: String = "",
    /** Active LifeLimit due time, populated from the life_limits table. 0 = none. */
    val lifeLimitAt: Long = 0L
)

/**
 * Birthdays are stored as "MM-dd" (no year — the app only needs the day).
 * The user types DD/MM, the Indian way; these helpers convert both ways and
 * validate the date (Feb 29 is allowed, Feb 30 is not).
 */
object Birthday {
    private val MONTH_DAYS = intArrayOf(31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    private val MONTH_NAMES = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    /**
     * Parses a typed/pasted birthday into stored "MM-dd".
     *
     * Accepted: `0512`, `05/12`, `5-12`, `5.12`, the same with an optional
     * four-digit year (`05/12/2026`), eight digits (`05122026`), and ISO
     * `2026-12-05` when pasted. Blank returns "" (birthday is optional);
     * invalid/incomplete input returns null. The year is validated (including
     * leap day) but never stored.
     */
    fun parseInput(input: String): String? {
        val t = input.trim().replace(" ", "")
        if (t.isEmpty()) return ""

        val parsed: Triple<Int, Int, Int?> = if (t.all { it.isDigit() }) {
            when (t.length) {
                4 -> Triple(
                    t.substring(0, 2).toInt(),
                    t.substring(2, 4).toInt(),
                    null
                )
                8 -> Triple(
                    t.substring(0, 2).toInt(),
                    t.substring(2, 4).toInt(),
                    t.substring(4, 8).toInt()
                )
                else -> return null
            }
        } else {
            if (t.any { !it.isDigit() && it != '/' && it != '-' && it != '.' }) return null
            val parts = t.split('/', '-', '.')
            if (parts.size !in 2..3 || parts.any { it.isEmpty() || !it.all { ch -> ch.isDigit() } }) {
                return null
            }
            when {
                // Pasted ISO date: YYYY-MM-DD (also YYYY/MM/DD, YYYY.MM.DD).
                parts.size == 3 && parts[0].length == 4 &&
                    parts[1].length in 1..2 && parts[2].length in 1..2 -> Triple(
                    parts[2].toInt(),
                    parts[1].toInt(),
                    parts[0].toInt()
                )
                parts[0].length in 1..2 && parts[1].length in 1..2 &&
                    (parts.size == 2 || parts[2].length == 4) -> Triple(
                    parts[0].toInt(),
                    parts[1].toInt(),
                    if (parts.size == 3) parts[2].toInt() else null
                )
                else -> return null
            }
        }

        val (day, month, year) = parsed
        if (year != null && year !in 1..9999) return null
        if (month !in 1..12) return null
        val maxDay = if (month == 2 && year != null && !isLeapYear(year)) {
            28
        } else {
            MONTH_DAYS[month - 1]
        }
        if (day !in 1..maxDay) return null
        return "%02d-%02d".format(month, day)
    }

    /** Clear inline error for the birthday field, or null when blank/valid. */
    fun validationError(input: String): String? {
        val t = input.trim()
        if (t.isEmpty() || parseInput(t) != null) return null
        val digits = t.filter { it.isDigit() }
        val looksIncomplete = t.all { it.isDigit() || it == '/' || it == '-' || it == '.' } &&
            digits.length < 4
        return if (looksIncomplete) {
            "Type DDMM, e.g. 0512"
        } else {
            "Enter a real date as DD/MM, e.g. 05/12"
        }
    }

    /**
     * Formats digits while typing so the numeric keyboard never needs `/`:
     * `0 -> 0`, `05 -> 05`, `051 -> 05/1`, `0512 -> 05/12`, then an optional
     * year continues as `05/12/2026`. Separators typed/pasted (`-`, `.`, `/`)
     * are normalised to `/`; a trailing separator is preserved so backspace
     * behaves normally instead of fighting the formatter.
     */
    fun formatTypedInput(input: String): String {
        val raw = input.trim().replace(" ", "")
        if (raw.isEmpty()) return ""
        if (raw.any { !it.isDigit() && it != '/' && it != '-' && it != '.' }) {
            return raw.take(10)
        }

        val hasSeparator = raw.any { it == '/' || it == '-' || it == '.' }
        if (!hasSeparator) {
            val digits = raw.take(8)
            return when {
                digits.length <= 2 -> digits
                digits.length <= 4 -> digits.substring(0, 2) + "/" + digits.substring(2)
                else -> digits.substring(0, 2) + "/" + digits.substring(2, 4) +
                    "/" + digits.substring(4)
            }
        }

        val trailingSeparator = raw.last() == '/' || raw.last() == '-' || raw.last() == '.'
        val parts = raw.split('/', '-', '.').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""

        // Keep a pasted ISO date readable; parseInput understands it.
        if (parts.size == 3 && parts[0].length == 4) {
            return parts.joinToString("/") { part ->
                if (part.length == 1) "0$part" else part.take(4)
            }.take(10)
        }

        val day = parts[0].take(2)
        val month = parts.getOrNull(1)?.take(2).orEmpty()
        val year = parts.getOrNull(2)?.take(4).orEmpty()
        val out = StringBuilder()
        out.append(if (parts.size > 1 && day.length == 1) "0$day" else day)
        if (parts.size > 1 || trailingSeparator) {
            out.append('/')
            out.append(if (parts.size > 2 && month.length == 1) "0$month" else month)
        }
        if (parts.size > 2 || (trailingSeparator && parts.size == 2)) {
            out.append('/')
            out.append(year)
        }
        return out.toString().take(10)
    }

    /**
     * [formatTypedInput] plus a mapped cursor position. The cursor follows the
     * same count of digits it was after, so inserting/deleting in the middle
     * does not make it jump to the end.
     */
    fun formatTypedInput(input: String, cursor: Int): Pair<String, Int> {
        val safeCursor = cursor.coerceIn(0, input.length)
        val digitsBeforeCursor = input.substring(0, safeCursor).count { it.isDigit() }
        val formatted = formatTypedInput(input)
        if (digitsBeforeCursor == 0) return formatted to 0
        // Keep the cursor after a trailing separator the user just typed,
        // e.g. "05/" stays at position 3 instead of jumping before '/'.
        if (safeCursor == input.length && formatted.endsWith('/') &&
            input.lastOrNull() in listOf('/', '-', '.')
        ) {
            return formatted to formatted.length
        }
        var seenDigits = 0
        for (index in formatted.indices) {
            if (formatted[index].isDigit()) {
                seenDigits++
                if (seenDigits == digitsBeforeCursor) {
                    return formatted to (index + 1)
                }
            }
        }
        return formatted to formatted.length
    }

    private fun isLeapYear(year: Int): Boolean =
        year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

    /** "12-05" (MM-dd) -> "05 Dec" for display. Returns "" for blank input. */
    fun display(stored: String): String {
        val parts = stored.split('-')
        if (parts.size != 2) return stored
        val month = parts[0].toIntOrNull() ?: return stored
        val day = parts[1].toIntOrNull() ?: return stored
        if (month !in 1..12) return stored
        return "%02d %s".format(day, MONTH_NAMES[month - 1])
    }

    /** "12-05" (MM-dd) -> "05/12" (DD/MM) for typing / CSV export. */
    fun toInput(stored: String): String {
        val parts = stored.split('-')
        if (parts.size != 2) return stored
        val month = parts[0].toIntOrNull() ?: return stored
        val day = parts[1].toIntOrNull() ?: return stored
        if (month !in 1..12) return stored
        return "%02d/%02d".format(day, month)
    }

    /** True when the stored "MM-dd" birthday falls on today's month/day. */
    fun isToday(stored: String): Boolean {
        if (stored.isBlank()) return false
        val now = Calendar.getInstance()
        val month = "%02d".format(now.get(Calendar.MONTH) + 1)
        val day = "%02d".format(now.get(Calendar.DAY_OF_MONTH))
        return stored == "$month-$day"
    }
}

/**
 * User-created categories (stored as `tags`). They are kept on the contact as
 * a comma-separated string, so a comma is not allowed inside a name.
 *
 * Category names are case-insensitive: "Family" and "family" are the same
 * tag. [join] and [parse] de-duplicate ignoring case (preferring the
 * capitalised spelling, e.g. "Family" over "family"), so the list never
 * sprouts near-identical twins.
 */
object Tags {
    private const val SEP = ","

    fun clean(name: String): String =
        name.trim().replace(SEP, " ").replace("\n", " ").replace("\r", " ").trim()

    fun parse(raw: String?): List<String> =
        dedupe((raw ?: "").split(SEP).map { it.trim() }.filter { it.isNotEmpty() })

    fun join(tags: List<String>): String =
        dedupe(tags.map { clean(it) }.filter { it.isNotEmpty() }).joinToString(SEP)

    /** Case-insensitive de-duplication, preferring a capitalised spelling. */
    private fun dedupe(names: List<String>): List<String> {
        val byKey = LinkedHashMap<String, String>()
        for (name in names) {
            val key = name.lowercase()
            val existing = byKey[key]
            if (existing == null ||
                (existing.firstOrNull()?.isLowerCase() == true &&
                    name.firstOrNull()?.isUpperCase() == true)
            ) {
                byKey[key] = name
            }
        }
        return byKey.values.toList()
    }

    /** Canonical form used when comparing two tag names. */
    fun same(a: String, b: String): Boolean = a.trim().lowercase() == b.trim().lowercase()

    /**
     * Existing spelling for [name] from the shared category list, or the
     * cleaned new name when it does not exist yet. This is what makes
     * "Create new: family" select existing "Family" instead of duplicating it.
     */
    fun canonical(name: String, existing: List<String>): String {
        val cleanName = clean(name)
        if (cleanName.isEmpty()) return ""
        return existing.firstOrNull { same(it, cleanName) }?.let { clean(it) } ?: cleanName
    }

    /** Shared, duplicate-safe category list preserving first spelling/order. */
    fun sharedList(vararg groups: List<String>): List<String> =
        dedupe(groups.flatMap { it }.map { clean(it) }.filter { it.isNotEmpty() })

    /** Adds [name] to a selection using the shared list's canonical spelling. */
    fun select(
        selected: List<String>,
        name: String,
        existing: List<String>
    ): List<String> {
        val canonical = canonical(name, existing + selected)
        if (canonical.isEmpty()) return dedupe(selected.map { clean(it) }.filter { it.isNotEmpty() })
        return dedupe(
            (selected.map { canonical(it, existing) } + canonical)
                .filter { it.isNotEmpty() }
        )
    }

    /** Removes [name] from a selection, case-insensitively. */
    fun deselect(selected: List<String>, name: String): List<String> =
        dedupe(selected.map { clean(it) }.filter { it.isNotEmpty() && !same(it, name) })
}
