package com.spdev22.extracontacts.data

/** A read-only contact pulled from the device's own contact store. */
data class DeviceContact(
    val contactId: Long,
    val rawContactId: Long,
    val lookupKey: String?,
    val name: String,
    val phone: String,
    val typeLabel: String,
    val accountType: String,
    val accountName: String,
    /** First email address on the device record, "" when none. */
    val email: String = ""
) {
    /** Where this contact physically lives — drives the storage filter. */
    val source: ContactSource get() = ContactSource.from(accountType, accountName)
}

/**
 * The storage a contact belongs to. This is the "where does it live" filter,
 * as opposed to the duplicate / merge filter which works on names and numbers.
 */
enum class ContactSource(val label: String) {
    PHONE("Phone Storage"),
    SIM("SIM"),
    GMAIL("Gmail / Google"),
    WHATSAPP("WhatsApp"),
    TELEGRAM("Telegram"),
    OTHER("Other");

    companion object {
        fun from(accountType: String?, accountName: String?): ContactSource {
            val t = accountType?.lowercase().orEmpty()
            val n = accountName?.lowercase().orEmpty()
            return when {
                t.contains("sim") || n.contains("sim") -> SIM
                t.contains("whatsapp") || n.contains("whatsapp") -> WHATSAPP
                t.contains("telegram") || t.contains("challegram") -> TELEGRAM
                t.contains("google") || n.contains("gmail") || n.contains("google") -> GMAIL
                t.contains("local") || t.contains("phone") || n.contains("phone") -> PHONE
                t.isEmpty() -> PHONE
                else -> OTHER
            }
        }
    }
}
