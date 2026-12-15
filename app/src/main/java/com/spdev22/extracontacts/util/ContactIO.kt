package com.spdev22.extracontacts.util

import com.spdev22.extracontacts.data.Birthday
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.data.Tags
import org.json.JSONArray
import org.json.JSONObject

/**
 * Import / export for the private Extra Contacts list in three formats:
 * vCard (.vcf), Spreadsheet (.csv) and JSON backup (.json).
 *
 * The user-defined categories travel as vCard CATEGORIES (so they round-trip
 * through Google Contacts), CSV "Categories", and a JSON array.
 *
 * Every contact exports a stable UID, an EMAIL line, one TEL line per
 * number (a contact's 2nd number is its own field, never joined into the
 * first), and a BDAY. The JSON backup is now an object
 * `{version, contacts, categories}` so it also keeps `createdAt` (sort order
 * and "Recent" survive a restore) and orphan categories — categories
 * that exist in the app but are not attached to any contact yet. The old
 * plain-array JSON backups still import fine.
 */
object ContactIO {

    // ---- export ----------------------------------------------------------

    fun toVCard(contacts: List<ExtraContact>): String {
        val sb = StringBuilder()
        for (c in contacts) {
            sb.append("BEGIN:VCARD\r\n")
            sb.append("VERSION:3.0\r\n")
            sb.append("UID:extra-").append(c.id).append('-').append(c.createdAt).append("\r\n")
            sb.append("FN:").append(escapeVCard(c.name)).append("\r\n")
            sb.append("N:").append(escapeVCard(c.name)).append(";;;;\r\n")
            sb.append("TEL;TYPE=CELL:").append(escapeVCard(c.phone)).append("\r\n")
            for (extra in c.extraPhones) {
                sb.append("TEL;TYPE=CELL:").append(escapeVCard(extra)).append("\r\n")
            }
            if (c.email.isNotBlank()) {
                sb.append("EMAIL:").append(escapeVCard(c.email)).append("\r\n")
            }
            if (c.birthday.isNotBlank()) {
                // Partial date (--MMDD) — vCard allows it for a birthday
                // whose year the user did not give.
                sb.append("BDAY:--").append(c.birthday.replace("-", "")).append("\r\n")
            }
            if (c.tags.isNotEmpty()) {
                // Category names never contain a comma, so a plain join is safe.
                sb.append("CATEGORIES:").append(c.tags.joinToString(",")).append("\r\n")
            }
            if (c.notes.isNotBlank()) {
                sb.append("NOTE:").append(escapeVCard(c.notes)).append("\r\n")
            }
            if (c.lifeLimitAt > 0L) {
                sb.append("X-LIFELIMIT:").append(c.lifeLimitAt).append("\r\n")
            }
            sb.append("END:VCARD\r\n")
        }
        return sb.toString()
    }

    fun toCsv(contacts: List<ExtraContact>): String {
        val sb = StringBuilder()
        sb.append("Name,Phone,Email,Categories,Notes,Birthday,Extra Phones,LifeLimit At\r\n")
        for (c in contacts) {
            sb.append(csv(c.name)).append(',')
                .append(csv(c.phone)).append(',')
                .append(csv(c.email)).append(',')
                .append(csv(c.tags.joinToString("; "))).append(',')
                .append(csv(c.notes)).append(',')
                .append(csv(Birthday.toInput(c.birthday))).append(',')
                .append(csv(c.extraPhones.joinToString("; "))).append(',')
                .append(csv(if (c.lifeLimitAt > 0L) c.lifeLimitAt.toString() else ""))
                .append("\r\n")
        }
        return sb.toString()
    }

    /**
     * Full JSON backup. [allTags] is every known category, including orphans
     * (categories not attached to any contact) — they are restored too, so a
     * backup round-trip loses neither contacts nor categories.
     */
    fun toJson(contacts: List<ExtraContact>, allTags: List<String> = emptyList()): String {
        val arr = JSONArray()
        for (c in contacts) {
            arr.put(
                JSONObject().apply {
                    put("name", c.name)
                    put("phone", c.phone)
                    put("email", c.email)
                    put("tags", JSONArray(c.tags))
                    put("notes", c.notes)
                    put("pinned", c.pinned)
                    put("createdAt", c.createdAt)
                    put("extraPhones", JSONArray(c.extraPhones))
                    put("birthday", c.birthday)
                    put("lifeLimitAt", c.lifeLimitAt)
                }
            )
        }
        return JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("contacts", arr)
            put("categories", JSONArray(allTags.distinct()))
        }.toString(2)
    }

    // ---- import ----------------------------------------------------------

    /** Picks a parser from the file name / content and returns the contacts. */
    fun parse(fileName: String, content: String): List<ExtraContact> {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".vcf") || content.contains("BEGIN:VCARD") -> parseVCard(content)
            lower.endsWith(".json") || content.trimStart().startsWith("[") ||
                content.trimStart().startsWith("{") -> parseJson(content)
            else -> parseCsv(content)
        }
    }

    /**
     * Categories stored in a JSON backup file (the "categories" array of the
     * object format). Empty for vCard / CSV / old array-format JSON.
     */
    fun parseCategories(content: String): List<String> {
        return try {
            val o = JSONObject(content.trim())
            val arr = o.optJSONArray("categories") ?: return emptyList()
            val out = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val v = arr.optString(i)
                if (v.isNotBlank()) out.add(v.trim())
            }
            out.distinct()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun parseVCard(content: String): List<ExtraContact> {
        val out = ArrayList<ExtraContact>()
        // Unfold: a line starting with a space or tab continues the previous
        // one — the continuation marker itself is dropped, but every other
        // character is kept. (The old code also dropped the previous line's
        // first character via substring(1) on it.)
        val rawLines = content.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val lines = ArrayList<String>()
        for (line in rawLines) {
            if ((line.startsWith(" ") || line.startsWith("\t")) && lines.isNotEmpty()) {
                lines[lines.lastIndex] = lines.last() + line.substring(1)
            } else {
                lines.add(line)
            }
        }

        var name = ""
        val phones = ArrayList<String>()
        var email = ""
        var birthday = ""
        var categories: List<String> = emptyList()
        var notes = ""
        var lifeLimitAt = 0L
        var inCard = false

        fun flush() {
            if (name.isNotBlank() || phones.isNotEmpty()) {
                out.add(
                    ExtraContact(
                        name = name.ifBlank { phones.firstOrNull().orEmpty() },
                        phone = PhoneUtils.normalize(phones.firstOrNull().orEmpty()),
                        tags = categories,
                        notes = notes,
                        email = email.trim(),
                        extraPhones = phones.drop(1)
                            .map { PhoneUtils.normalize(it) }
                            .filter { it.isNotEmpty() }.distinct(),
                        birthday = birthday,
                        lifeLimitAt = lifeLimitAt
                    )
                )
            }
            name = ""; phones.clear(); email = ""; birthday = ""
            categories = emptyList(); notes = ""; lifeLimitAt = 0L
        }

        for (line in lines) {
            val upper = line.uppercase()
            when {
                upper.startsWith("BEGIN:VCARD") -> {
                    inCard = true
                    name = ""; phones.clear(); email = ""; birthday = ""
                    categories = emptyList(); notes = ""; lifeLimitAt = 0L
                }
                upper.startsWith("END:VCARD") -> {
                    if (inCard) flush(); inCard = false
                }
                !inCard -> {}
                upper.startsWith("FN:") || upper.startsWith("FN;") ->
                    name = unescapeVCard(line.substringAfter(':', ""))
                upper.startsWith("N:") && name.isBlank() ->
                    name = unescapeVCard(line.substringAfter(':', "").substringBefore(';'))
                upper.startsWith("TEL") -> {
                    val value = line.substringAfter(':', "")
                    if (value.isNotBlank()) phones.add(value)
                }
                upper.startsWith("EMAIL") -> email = line.substringAfter(':', "")
                upper.startsWith("BDAY") -> birthday = parseBday(line.substringAfter(':', ""))
                upper.startsWith("CATEGORIES") ->
                    categories = splitTags(line.substringAfter(':', ""))
                upper.startsWith("NOTE:") || upper.startsWith("NOTE;") ->
                    notes = unescapeVCard(line.substringAfter(':', ""))
                upper.startsWith("X-LIFELIMIT") ->
                    lifeLimitAt = line.substringAfter(':', "").trim().toLongOrNull() ?: 0L
            }
        }
        return out
    }

    /** "20001205", "2000-12-05" and "--1205" all become stored "12-05". */
    private fun parseBday(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        val digits = t.filter { it.isDigit() }
        return when {
            t.startsWith("--") && digits.length == 4 ->
                "${digits.substring(0, 2)}-${digits.substring(2)}"
            digits.length == 8 ->
                "${digits.substring(4, 6)}-${digits.substring(6)}"
            else -> {
                // Try DD/MM typed by hand.
                Birthday.parseInput(t) ?: ""
            }
        }
    }

    fun parseCsv(content: String): List<ExtraContact> {
        val rows = parseCsvRows(content)
        val out = ArrayList<ExtraContact>()
        if (rows.isEmpty()) return out

        val header = rows.first().map { it.trim().lowercase() }
        val hasHeader = header.any { it == "name" || it == "phone" || it == "number" }
        val nameIdx = header.indexOfFirst { it == "name" }
        val phoneIdx = header.indexOfFirst { it == "phone" || it == "number" || it == "mobile" }
        val emailIdx = header.indexOfFirst { it == "email" }
        val tagsIdx = header.indexOfFirst { it == "categories" || it == "category" || it == "tags" || it == "tag" }
        val noteIdx = header.indexOfFirst { it == "notes" || it == "note" }
        val bdayIdx = header.indexOfFirst { it == "birthday" }
        val extraPhonesIdx = header.indexOfFirst { it == "extra phones" || it == "extra phone" }
        val lifeLimitIdx = header.indexOfFirst { it == "lifelimit at" || it == "lifelimit" }

        val dataRows = if (hasHeader) rows.drop(1) else rows
        for (row in dataRows) {
            if (row.all { it.isBlank() }) continue
            val name = if (hasHeader && nameIdx >= 0) row.getOrNull(nameIdx).orEmpty()
            else row.getOrNull(0).orEmpty()
            val phone = if (hasHeader && phoneIdx >= 0) row.getOrNull(phoneIdx).orEmpty()
            else row.getOrNull(1).orEmpty()
            if (phone.isBlank() && name.isBlank()) continue
            val tagValue = if (hasHeader && tagsIdx >= 0) row.getOrNull(tagsIdx).orEmpty() else ""
            val bdayRaw = if (hasHeader && bdayIdx >= 0) row.getOrNull(bdayIdx).orEmpty() else ""
            val extraRaw = if (hasHeader && extraPhonesIdx >= 0) row.getOrNull(extraPhonesIdx).orEmpty() else ""
            val lifeRaw = if (hasHeader && lifeLimitIdx >= 0) row.getOrNull(lifeLimitIdx).orEmpty() else ""
            out.add(
                ExtraContact(
                    name = name.ifBlank { phone },
                    phone = PhoneUtils.normalize(phone),
                    tags = splitTags(tagValue),
                    notes = if (hasHeader && noteIdx >= 0) row.getOrNull(noteIdx).orEmpty() else "",
                    email = if (hasHeader && emailIdx >= 0) row.getOrNull(emailIdx).orEmpty().trim() else "",
                    birthday = Birthday.parseInput(bdayRaw) ?: parseBday(bdayRaw),
                    extraPhones = splitTags(extraRaw)
                        .map { PhoneUtils.normalize(it) }
                        .filter { it.isNotEmpty() }.distinct(),
                    lifeLimitAt = lifeRaw.trim().toLongOrNull() ?: 0L
                )
            )
        }
        return out
    }

    /**
     * Accepts both the old plain-array backups and the object format.
     * `createdAt` is restored when present, so "Recent" sorting and
     * the original add order survive a restore.
     */
    fun parseJson(content: String): List<ExtraContact> {
        val out = ArrayList<ExtraContact>()
        try {
            val trimmed = content.trim()
            val arr = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("contacts")
                    ?: JSONArray()
                else -> return out
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name")
                val phone = o.optString("phone")
                if (name.isBlank() && phone.isBlank()) continue
                val tags = ArrayList<String>()
                val tagArr = o.optJSONArray("tags") ?: o.optJSONArray("categories")
                if (tagArr != null) {
                    for (t in 0 until tagArr.length()) {
                        val v = tagArr.optString(t)
                        if (v.isNotBlank()) tags.add(v.trim())
                    }
                } else {
                    tags.addAll(splitTags(o.optString("tags")))
                }
                val extraArr = o.optJSONArray("extraPhones")
                val extraPhones = ArrayList<String>()
                if (extraArr != null) {
                    for (t in 0 until extraArr.length()) {
                        val v = extraArr.optString(t)
                        if (v.isNotBlank()) extraPhones.add(PhoneUtils.normalize(v))
                    }
                }
                out.add(
                    ExtraContact(
                        name = name.ifBlank { phone },
                        phone = PhoneUtils.normalize(phone),
                        tags = tags.distinct(),
                        notes = o.optString("notes"),
                        pinned = o.optBoolean("pinned", false),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        email = o.optString("email"),
                        extraPhones = extraPhones.distinct(),
                        birthday = o.optString("birthday"),
                        lifeLimitAt = o.optLong("lifeLimitAt", 0L)
                    )
                )
            }
        } catch (_: Throwable) {
            // ignore malformed json, caller reports what it got
        }
        return out
    }

    // ---- helpers ---------------------------------------------------------

    /** Categories may be separated by ";" (our CSV) or "," (vCard). */
    private fun splitTags(raw: String): List<String> =
        raw.split(';', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

    private fun escapeVCard(value: String): String =
        value.replace("\\", "\\\\").replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;")

    private fun unescapeVCard(value: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    'n', 'N' -> sb.append('\n')
                    ',' -> sb.append(',')
                    ';' -> sb.append(';')
                    '\\' -> sb.append('\\')
                    else -> sb.append(value[i + 1])
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun csv(value: String): String {
        val needsQuote = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuote) "\"$escaped\"" else escaped
    }

    private fun parseCsvRows(content: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        val row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val text = content.replace("\r\n", "\n").replace("\r", "\n")
        while (i < text.length) {
            val ch = text[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            field.append('"'); i++
                        } else inQuotes = false
                    } else field.append(ch)
                }
                ch == '"' -> inQuotes = true
                ch == ',' -> {
                    row.add(field.toString()); field.clear()
                }
                ch == '\n' -> {
                    row.add(field.toString()); field.clear()
                    rows.add(ArrayList(row)); row.clear()
                }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(ArrayList(row))
        }
        return rows
    }
}
