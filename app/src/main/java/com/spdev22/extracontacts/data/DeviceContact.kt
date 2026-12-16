package com.spdev22.extracontacts.data

/**
 * One raw Phonebook contact. A person may have several raw contacts (Phone,
 * SIM, Gmail, WhatsApp...); keeping them separate is essential so copy/move,
 * delete and merge only touch the chosen storage, never the whole aggregate.
 */
data class DeviceContact(
    val contactId: Long,
    val rawContactId: Long,
    val lookupKey: String?,
    val name: String,
    val phone: String,
    val typeLabel: String,
    val accountType: String,
    val accountName: String,
    /** First email address on the raw record, "" when none. */
    val email: String = "",
    val extraPhones: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val notes: String = "",
    val birthday: String = "",
    val organization: String = "",
    val website: String = "",
    /**
     * App-local categories for this rawContactId, populated by the ViewModel
     * from the shared category list. They are not Android system groups.
     */
    val categories: List<String> = emptyList(),
    /** Active LifeLimit due time, populated by the ViewModel. 0 = none. */
    val lifeLimitAt: Long = 0L
) {
    val storage: ContactStorage
        get() = ContactStorage.fromAccount(accountType, accountName)

    /** Backwards-compatible coarse source classification. */
    val source: ContactSource get() = ContactSource.from(accountType, accountName)

    val allPhones: List<String>
        get() = (listOf(phone) + extraPhones)
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    val allEmails: List<String>
        get() = emails.ifEmpty { listOf(email).filter { it.isNotBlank() } }
}
