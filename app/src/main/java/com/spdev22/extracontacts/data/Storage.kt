package com.spdev22.extracontacts.data

import java.net.URLDecoder
import java.net.URLEncoder

/** Kind of place a contact lives. Labels are deliberately short for compact UI. */
enum class StorageKind(val label: String, val mergePriority: Int) {
    EXTRA("Extra", 0),
    GMAIL("Gmail", 1),
    PHONE("Phone", 2),
    SIM("SIM", 3),
    OTHER("Other", 4),
    WHATSAPP("WhatsApp", 5),
    TELEGRAM("Telegram", 6);

    val canBeDestination: Boolean
        get() = this != WHATSAPP && this != TELEGRAM

    companion object {
        fun from(accountType: String?, accountName: String?): StorageKind {
            val t = accountType?.lowercase().orEmpty()
            val n = accountName?.lowercase().orEmpty()
            return when {
                t.contains("sim") || n.contains("sim") -> SIM
                t.contains("whatsapp") || n.contains("whatsapp") -> WHATSAPP
                t.contains("telegram") || t.contains("challegram") || n.contains("telegram") -> TELEGRAM
                t.contains("google") || n.contains("gmail") || n.contains("google") -> GMAIL
                t.isEmpty() || t.contains("local") || t.contains("phone") ||
                    n.contains("phone") || n.contains("local") -> PHONE
                else -> OTHER
            }
        }
    }
}

/**
 * One actual storage/account. Phonebook storages are discovered from raw
 * contacts present in Android's contacts provider; the app never invents a
 * SIM or Gmail account that the provider does not expose.
 */
data class ContactStorage(
    val key: String,
    val kind: StorageKind,
    val label: String,
    val accountType: String = "",
    val accountName: String = "",
    val count: Int = 0,
    val available: Boolean = true
) {
    val isExtra: Boolean get() = kind == StorageKind.EXTRA
    val canWrite: Boolean get() = available && kind.canBeDestination
    val readOnlyReason: String?
        get() = when {
            !available -> "Not available on this phone"
            kind == StorageKind.WHATSAPP || kind == StorageKind.TELEGRAM ->
                "Source only — ${kind.label} contacts cannot be created here"
            else -> null
        }

    fun withCount(value: Int): ContactStorage = copy(count = value)

    companion object {
        val EXTRA = ContactStorage(
            key = "extra",
            kind = StorageKind.EXTRA,
            label = "Extra"
        )

        /** Local phone storage. Empty account fields are Android's local account. */
        val PHONE = fromAccount("", "")

        fun fromAccount(accountType: String?, accountName: String?, count: Int = 0): ContactStorage {
            val type = accountType.orEmpty()
            val name = accountName.orEmpty()
            val kind = StorageKind.from(type, name)
            return ContactStorage(
                key = accountKey(type, name),
                kind = kind,
                label = labelFor(kind, type, name),
                accountType = type,
                accountName = name,
                count = count
            )
        }

        fun accountKey(accountType: String, accountName: String): String =
            "account:" + encode(accountType) + ":" + encode(accountName)

        fun parseKey(key: String?): ContactStorage? {
            if (key.isNullOrBlank()) return null
            if (key == EXTRA.key) return EXTRA
            if (!key.startsWith("account:")) return null
            val rest = key.removePrefix("account:")
            val split = rest.indexOf(':')
            if (split < 0) return null
            val type = decode(rest.substring(0, split))
            val name = decode(rest.substring(split + 1))
            return fromAccount(type, name)
        }

        fun labelFor(kind: StorageKind, accountType: String, accountName: String): String {
            val name = accountName.trim()
            val type = accountType.trim()
            return when (kind) {
                StorageKind.EXTRA -> "Extra"
                StorageKind.PHONE -> "Phone"
                StorageKind.SIM -> {
                    val useful = name.takeIf {
                        it.isNotBlank() && !it.equals("sim", true) &&
                            !it.contains("sim", true)
                    }
                    if (useful == null) "SIM" else "SIM · $useful"
                }
                StorageKind.GMAIL -> if (name.isBlank()) "Gmail" else "Gmail · $name"
                StorageKind.WHATSAPP -> "WhatsApp"
                StorageKind.TELEGRAM -> "Telegram"
                StorageKind.OTHER -> when {
                    name.isNotBlank() -> "Other · $name"
                    type.isNotBlank() -> "Other · $type"
                    else -> "Other"
                }
            }
        }

        private fun encode(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        private fun decode(value: String): String =
            runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }
}

/** Backwards-compatible source classification used by older UI helpers. */
enum class ContactSource(val label: String) {
    PHONE("Phone"),
    SIM("SIM"),
    GMAIL("Gmail"),
    WHATSAPP("WhatsApp"),
    TELEGRAM("Telegram"),
    OTHER("Other");

    val kind: StorageKind
        get() = when (this) {
            PHONE -> StorageKind.PHONE
            SIM -> StorageKind.SIM
            GMAIL -> StorageKind.GMAIL
            WHATSAPP -> StorageKind.WHATSAPP
            TELEGRAM -> StorageKind.TELEGRAM
            OTHER -> StorageKind.OTHER
        }

    companion object {
        fun from(accountType: String?, accountName: String?): ContactSource =
            when (StorageKind.from(accountType, accountName)) {
                StorageKind.PHONE, StorageKind.EXTRA -> PHONE
                StorageKind.SIM -> SIM
                StorageKind.GMAIL -> GMAIL
                StorageKind.WHATSAPP -> WHATSAPP
                StorageKind.TELEGRAM -> TELEGRAM
                StorageKind.OTHER -> OTHER
            }

        fun fromKind(kind: StorageKind): ContactSource = when (kind) {
            StorageKind.PHONE, StorageKind.EXTRA -> PHONE
            StorageKind.SIM -> SIM
            StorageKind.GMAIL -> GMAIL
            StorageKind.WHATSAPP -> WHATSAPP
            StorageKind.TELEGRAM -> TELEGRAM
            StorageKind.OTHER -> OTHER
        }
    }
}
