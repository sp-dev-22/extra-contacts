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

    /** "05/12" (DD/MM) -> "12-05" (MM-dd), or null when invalid / blank. */
    fun parseInput(input: String): String? {
        val t = input.trim()
        if (t.isEmpty()) return ""
        val parts = t.split('/', '-', '.')
        if (parts.size != 2) return null
        val day = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        if (month !in 1..12) return null
        if (day !in 1..MONTH_DAYS[month - 1]) return null
        return "%02d-%02d".format(month, day)
    }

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
}
