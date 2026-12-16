package com.spdev22.extracontacts.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class ContactKind(val label: String) {
    EXTRA("Extra Contact"),
    PHONEBOOK("Phonebook Contact")
}

/**
 * A durable snapshot used by Trash, storage transfer and merge. It contains
 * enough readily-available fields to restore a contact without depending on
 * the original row still existing.
 */
data class ContactSnapshot(
    val kind: ContactKind,
    val name: String,
    val phones: List<String>,
    val emails: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val notes: String = "",
    val birthday: String = "",
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val accountType: String = "",
    val accountName: String = "",
    val storageKey: String = ContactStorage.EXTRA.key,
    val storageLabel: String = "Extra",
    val extraId: Long = 0L,
    val rawContactId: Long = 0L,
    val contactId: Long = 0L,
    val lookupKey: String = "",
    val organization: String = "",
    val website: String = "",
    val lifeLimitAt: Long = 0L
) {
    val phone: String get() = phones.firstOrNull().orEmpty()
    val email: String get() = emails.firstOrNull().orEmpty()

    fun toExtraContact(newId: Long = 0L): ExtraContact = ExtraContact(
        id = newId,
        name = name.ifBlank { phone },
        phone = phone,
        tags = tags,
        notes = notes,
        pinned = pinned,
        createdAt = createdAt,
        email = email,
        extraPhones = phones.drop(1),
        birthday = birthday,
        lifeLimitAt = lifeLimitAt
    )

    fun toJson(): String = JSONObject().apply {
        put("kind", kind.name)
        put("name", name)
        put("phones", JSONArray(phones))
        put("emails", JSONArray(emails))
        put("tags", JSONArray(tags))
        put("notes", notes)
        put("birthday", birthday)
        put("pinned", pinned)
        put("createdAt", createdAt)
        put("accountType", accountType)
        put("accountName", accountName)
        put("storageKey", storageKey)
        put("storageLabel", storageLabel)
        put("extraId", extraId)
        put("rawContactId", rawContactId)
        put("contactId", contactId)
        put("lookupKey", lookupKey)
        put("organization", organization)
        put("website", website)
        put("lifeLimitAt", lifeLimitAt)
    }.toString()

    companion object {
        fun fromExtra(contact: ExtraContact): ContactSnapshot = ContactSnapshot(
            kind = ContactKind.EXTRA,
            name = contact.name,
            phones = (listOf(contact.phone) + contact.extraPhones)
                .map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            emails = listOf(contact.email).filter { it.isNotBlank() },
            tags = contact.tags,
            notes = contact.notes,
            birthday = contact.birthday,
            pinned = contact.pinned,
            createdAt = contact.createdAt,
            storageKey = ContactStorage.EXTRA.key,
            storageLabel = "Extra",
            extraId = contact.id,
            lifeLimitAt = contact.lifeLimitAt
        )

        fun fromDevice(contact: DeviceContact): ContactSnapshot {
            val storage = contact.storage
            return ContactSnapshot(
                kind = ContactKind.PHONEBOOK,
                name = contact.name,
                phones = (listOf(contact.phone) + contact.extraPhones)
                    .map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                emails = contact.emails.ifEmpty {
                    listOf(contact.email).filter { it.isNotBlank() }
                },
                tags = contact.categories,
                notes = contact.notes,
                birthday = contact.birthday,
                accountType = contact.accountType,
                accountName = contact.accountName,
                storageKey = storage.key,
                storageLabel = storage.label,
                rawContactId = contact.rawContactId,
                contactId = contact.contactId,
                lookupKey = contact.lookupKey.orEmpty(),
                organization = contact.organization,
                website = contact.website,
                lifeLimitAt = contact.lifeLimitAt
            )
        }

        fun fromJson(raw: String): ContactSnapshot? = runCatching {
            val o = JSONObject(raw)
            ContactSnapshot(
                kind = runCatching {
                    ContactKind.valueOf(o.optString("kind", ContactKind.EXTRA.name))
                }.getOrDefault(ContactKind.EXTRA),
                name = o.optString("name"),
                phones = o.optJSONArray("phones").toStringList(),
                emails = o.optJSONArray("emails").toStringList(),
                tags = o.optJSONArray("tags").toStringList(),
                notes = o.optString("notes"),
                birthday = o.optString("birthday"),
                pinned = o.optBoolean("pinned", false),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                accountType = o.optString("accountType"),
                accountName = o.optString("accountName"),
                storageKey = o.optString("storageKey", ContactStorage.EXTRA.key),
                storageLabel = o.optString("storageLabel", "Extra"),
                extraId = o.optLong("extraId", 0L),
                rawContactId = o.optLong("rawContactId", 0L),
                contactId = o.optLong("contactId", 0L),
                lookupKey = o.optString("lookupKey"),
                organization = o.optString("organization"),
                website = o.optString("website"),
                lifeLimitAt = o.optLong("lifeLimitAt", 0L)
            )
        }.getOrNull()

        private fun JSONArray?.toStringList(): List<String> {
            if (this == null) return emptyList()
            val out = ArrayList<String>()
            for (i in 0 until length()) {
                val value = optString(i).trim()
                if (value.isNotEmpty()) out.add(value)
            }
            return out.distinct()
        }
    }
}

data class TrashItem(
    val id: Long = 0L,
    val snapshot: ContactSnapshot,
    val deletedAt: Long = System.currentTimeMillis(),
    val autoDeleteAt: Long = 0L,
    val warningMask: Int = 0,
    val reason: String = "Deleted"
) {
    val kind: ContactKind get() = snapshot.kind
}

data class LifeLimit(
    val id: Long = 0L,
    val kind: ContactKind,
    val extraId: Long = 0L,
    val rawContactId: Long = 0L,
    val contactId: Long = 0L,
    val lookupKey: String = "",
    val name: String,
    val phone: String,
    val accountType: String = "",
    val accountName: String = "",
    val storageKey: String = ContactStorage.EXTRA.key,
    val storageLabel: String = "Extra",
    val dueAt: Long,
    val createdAt: Long = System.currentTimeMillis()
)

enum class LifeLimitUnit(val label: String, val millis: Long) {
    MINUTES("Min", 60_000L),
    HOURS("Hour", 60L * 60_000L),
    DAYS("Day", 24L * 60L * 60_000L)
}

object LifeLimitMath {
    const val HOUR_MILLIS: Long = 60L * 60_000L
    const val DAY_MILLIS: Long = 24L * HOUR_MILLIS

    fun durationMillis(value: Long, unit: LifeLimitUnit): Long {
        if (value <= 0L) return 0L
        val cappedValue = value.coerceAtMost(36_500L)
        return cappedValue * unit.millis
    }

    fun dueAt(now: Long, durationMillis: Long): Long =
        if (durationMillis <= 0L) 0L else now + durationMillis

    fun delayedDueAt(now: Long, currentDueAt: Long): Long =
        maxOf(now, currentDueAt) + HOUR_MILLIS

    fun remainingLabel(dueAt: Long, now: Long = System.currentTimeMillis()): String {
        if (dueAt <= 0L) return ""
        val diff = dueAt - now
        if (diff <= 0L) return "Due now"
        val minutes = (diff + 59_999L) / 60_000L
        return when {
            minutes < 60L -> "${minutes}m left"
            minutes < 24L * 60L -> {
                val hours = minutes / 60L
                val mins = minutes % 60L
                if (mins == 0L) "${hours}h left" else "${hours}h ${mins}m left"
            }
            else -> {
                val days = (diff + DAY_MILLIS - 1L) / DAY_MILLIS
                if (days == 1L) "1 day left" else "$days days left"
            }
        }
    }

    fun dateTimeLabel(millis: Long): String {
        if (millis <= 0L) return "Never"
        return SimpleDateFormat("dd MMM, h:mm a", Locale.getDefault()).format(Date(millis))
    }

    fun dateLabel(millis: Long): String {
        if (millis <= 0L) return "Never"
        return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(millis))
    }
}

object TrashMath {
    /** Trash retention is fixed by product decision: exactly 30 days. */
    const val RETENTION_DAYS: Int = 30
    const val WARNING_3_DAYS: Int = 1
    const val WARNING_2_DAYS: Int = 2
    const val WARNING_1_DAY: Int = 4

    fun autoDeleteAt(deletedAt: Long): Long =
        deletedAt + RETENTION_DAYS.toLong() * LifeLimitMath.DAY_MILLIS

    fun warningTimes(autoDeleteAt: Long): List<Pair<Int, Long>> {
        if (autoDeleteAt <= 0L) return emptyList()
        return listOf(
            WARNING_3_DAYS to autoDeleteAt - 3L * LifeLimitMath.DAY_MILLIS,
            WARNING_2_DAYS to autoDeleteAt - 2L * LifeLimitMath.DAY_MILLIS,
            WARNING_1_DAY to autoDeleteAt - LifeLimitMath.DAY_MILLIS
        )
    }

    fun warningBit(daysBefore: Int): Int = when (daysBefore) {
        3 -> WARNING_3_DAYS
        2 -> WARNING_2_DAYS
        1 -> WARNING_1_DAY
        else -> 0
    }

    fun daysBeforeForBit(bit: Int): Int = when (bit) {
        WARNING_3_DAYS -> 3
        WARNING_2_DAYS -> 2
        WARNING_1_DAY -> 1
        else -> 0
    }

    /** Local calendar-day key used to group Trash alerts due on the same day. */
    fun dayKey(millis: Long): String {
        if (millis <= 0L) return "never"
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return "%04d%02d%02d".format(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun countdownLabel(autoDeleteAt: Long, now: Long = System.currentTimeMillis()): String {
        if (autoDeleteAt <= 0L) return "Auto-delete after 30 days"
        val diff = autoDeleteAt - now
        if (diff <= 0L) return "Permanent delete due"
        val days = (diff + LifeLimitMath.DAY_MILLIS - 1L) / LifeLimitMath.DAY_MILLIS
        val whenText = when (days) {
            1L -> "in 1 day"
            else -> "in $days days"
        }
        return "Auto-delete $whenText · ${LifeLimitMath.dateLabel(autoDeleteAt)}"
    }
}
