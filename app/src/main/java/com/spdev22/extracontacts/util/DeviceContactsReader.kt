package com.spdev22.extracontacts.util

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import com.spdev22.extracontacts.data.ContactSnapshot
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.DeviceContact
import com.spdev22.extracontacts.data.StorageKind

data class PhonebookInsertResult(
    val success: Boolean,
    val rawContactId: Long = 0L,
    val message: String = ""
)

/**
 * Reads and writes Phonebook raw contacts.
 *
 * Raw contacts are kept separate by account/storage. This is the safety core
 * of v0.2.0: deleting or moving a SIM copy must never delete the Gmail/Phone
 * copy that Android happened to aggregate into the same visible contact.
 */
class DeviceContactsReader(context: Context) {
    private val context: Context = context.applicationContext

    private class RawBuilder(
        val rawContactId: Long,
        var contactId: Long,
        var lookupKey: String?,
        var name: String,
        val accountType: String,
        val accountName: String
    ) {
        val phones = ArrayList<Pair<String, String>>()
        val emails = ArrayList<String>()
        var notes: String = ""
        var birthday: String = ""
        var organization: String = ""
        var website: String = ""
    }

    fun load(): List<DeviceContact> = loadInternal(null)

    fun loadOne(rawContactId: Long): DeviceContact? =
        loadInternal(setOf(rawContactId)).firstOrNull()

    fun snapshot(rawContactId: Long): ContactSnapshot? =
        loadOne(rawContactId)?.let { ContactSnapshot.fromDevice(it) }

    private fun loadInternal(rawIds: Set<Long>?): List<DeviceContact> {
        val builders = LinkedHashMap<Long, RawBuilder>()

        val rawProjection = arrayOf(
            ContactsContract.RawContacts._ID,
            ContactsContract.RawContacts.CONTACT_ID,
            ContactsContract.RawContacts.ACCOUNT_TYPE,
            ContactsContract.RawContacts.ACCOUNT_NAME,
            ContactsContract.RawContacts.DISPLAY_NAME_PRIMARY
        )
        val rawSelection = StringBuilder("${ContactsContract.RawContacts.DELETED} = 0")
        val rawArgs = ArrayList<String>()
        if (!rawIds.isNullOrEmpty()) {
            rawSelection.append(
                " AND ${ContactsContract.RawContacts._ID} IN (" +
                    rawIds.joinToString(",") { "?" } + ")"
            )
            rawArgs.addAll(rawIds.map { it.toString() })
        }

        runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                rawProjection,
                rawSelection.toString(),
                rawArgs.toTypedArray(),
                ContactsContract.RawContacts.DISPLAY_NAME_PRIMARY + " COLLATE NOCASE ASC"
            )?.use { c ->
                val iId = c.getColumnIndex(ContactsContract.RawContacts._ID)
                val iContact = c.getColumnIndex(ContactsContract.RawContacts.CONTACT_ID)
                val iType = c.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
                val iName = c.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                val iDisplay = c.getColumnIndex(ContactsContract.RawContacts.DISPLAY_NAME_PRIMARY)
                while (c.moveToNext()) {
                    if (iId < 0) continue
                    val rawId = c.getLong(iId)
                    builders[rawId] = RawBuilder(
                        rawContactId = rawId,
                        contactId = if (iContact >= 0) c.getLong(iContact) else 0L,
                        lookupKey = null,
                        name = if (iDisplay >= 0) c.getString(iDisplay).orEmpty().trim() else "",
                        accountType = if (iType >= 0) c.getString(iType).orEmpty() else "",
                        accountName = if (iName >= 0) c.getString(iName).orEmpty() else ""
                    )
                }
            }
        }
        if (builders.isEmpty()) return emptyList()

        val mimeTypes = listOf(
            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE
        )
        val dataSelection = StringBuilder(
            "${ContactsContract.Data.MIMETYPE} IN (" +
                mimeTypes.joinToString(",") { "?" } + ")"
        )
        val dataArgs = ArrayList(mimeTypes)
        if (!rawIds.isNullOrEmpty()) {
            dataSelection.append(
                " AND ${ContactsContract.Data.RAW_CONTACT_ID} IN (" +
                    rawIds.joinToString(",") { "?" } + ")"
            )
            dataArgs.addAll(rawIds.map { it.toString() })
        }

        val projection = arrayOf(
            ContactsContract.Data.RAW_CONTACT_ID,
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.LOOKUP_KEY,
            ContactsContract.Data.DISPLAY_NAME_PRIMARY,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA2,
            ContactsContract.Data.DATA3
        )

        runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                dataSelection.toString(),
                dataArgs.toTypedArray(),
                ContactsContract.Data.DISPLAY_NAME_PRIMARY + " COLLATE NOCASE ASC"
            )?.use { c ->
                val iRaw = c.getColumnIndex(ContactsContract.Data.RAW_CONTACT_ID)
                val iContact = c.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val iLookup = c.getColumnIndex(ContactsContract.Data.LOOKUP_KEY)
                val iDisplay = c.getColumnIndex(ContactsContract.Data.DISPLAY_NAME_PRIMARY)
                val iMime = c.getColumnIndex(ContactsContract.Data.MIMETYPE)
                val iData1 = c.getColumnIndex(ContactsContract.Data.DATA1)
                val iData2 = c.getColumnIndex(ContactsContract.Data.DATA2)
                val iData3 = c.getColumnIndex(ContactsContract.Data.DATA3)

                while (c.moveToNext()) {
                    if (iRaw < 0 || iMime < 0) continue
                    val builder = builders[c.getLong(iRaw)] ?: continue
                    if (iContact >= 0) builder.contactId = c.getLong(iContact)
                    if (iLookup >= 0) builder.lookupKey = c.getString(iLookup)
                    if (builder.name.isBlank() && iDisplay >= 0) {
                        builder.name = c.getString(iDisplay).orEmpty().trim()
                    }
                    val mime = c.getString(iMime).orEmpty()
                    val data1 = if (iData1 >= 0) c.getString(iData1).orEmpty().trim() else ""
                    val data2 = if (iData2 >= 0 && !c.isNull(iData2)) c.getInt(iData2) else 0
                    val data3 = if (iData3 >= 0) c.getString(iData3) else null
                    when (mime) {
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotBlank()) {
                                val label = ContactsContract.CommonDataKinds.Phone
                                    .getTypeLabel(context.resources, data2, data3).toString()
                                if (builder.phones.none {
                                        PhoneUtils.matchKey(it.first) == PhoneUtils.matchKey(data1)
                                    }
                                ) {
                                    builder.phones.add(data1 to label)
                                }
                            }
                        }
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotBlank() && data1 !in builder.emails) {
                                builder.emails.add(data1)
                            }
                        }
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                        ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotBlank()) builder.name = data1
                        }
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotBlank()) {
                                builder.notes = listOf(builder.notes, data1)
                                    .filter { it.isNotBlank() }.distinct().joinToString("\n")
                            }
                        }
                        ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> {
                            val parsed = parseEventBirthday(data1)
                            if (parsed.isNotBlank() &&
                                (data2 == ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY ||
                                    builder.birthday.isBlank())
                            ) {
                                builder.birthday = parsed
                            }
                        }
                        ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotBlank() && builder.organization.isBlank()) {
                                builder.organization = data1
                            }
                        }
                        ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotBlank() && builder.website.isBlank()) {
                                builder.website = data1
                            }
                        }
                    }
                }
            }
        }

        return builders.values
            .filter { it.phones.isNotEmpty() }
            .map { b ->
                val primary = b.phones.first()
                DeviceContact(
                    contactId = b.contactId,
                    rawContactId = b.rawContactId,
                    lookupKey = b.lookupKey,
                    name = b.name.ifBlank { primary.first },
                    phone = primary.first,
                    typeLabel = primary.second,
                    accountType = b.accountType,
                    accountName = b.accountName,
                    email = b.emails.firstOrNull().orEmpty(),
                    extraPhones = b.phones.drop(1).map { it.first },
                    emails = b.emails,
                    notes = b.notes,
                    birthday = b.birthday,
                    organization = b.organization,
                    website = b.website
                )
            }
            .sortedWith(
                compareBy<DeviceContact> { it.name.lowercase() }
                    .thenBy { it.storage.label.lowercase() }
                    .thenBy { it.rawContactId }
            )
    }

    /**
     * Actual storages exposed by the contacts provider. Extra and Phone are
     * always available; SIM/Gmail/Other appear only when an account/raw
     * contact for them is present. WhatsApp/Telegram are source-only.
     */
    fun loadStorages(device: List<DeviceContact>): List<ContactStorage> {
        val counts = device.groupingBy { it.storage.key }.eachCount()
        val found = LinkedHashMap<String, ContactStorage>()
        found[ContactStorage.EXTRA.key] = ContactStorage.EXTRA
        found[ContactStorage.PHONE.key] = ContactStorage.PHONE

        runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.RawContacts.ACCOUNT_TYPE,
                    ContactsContract.RawContacts.ACCOUNT_NAME
                ),
                "${ContactsContract.RawContacts.DELETED} = 0",
                null,
                null
            )?.use { c ->
                val iType = c.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
                val iName = c.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                while (c.moveToNext()) {
                    val type = if (iType >= 0) c.getString(iType).orEmpty() else ""
                    val name = if (iName >= 0) c.getString(iName).orEmpty() else ""
                    val storage = ContactStorage.fromAccount(type, name)
                    if (storage.key !in found) found[storage.key] = storage
                }
            }
        }
        // Also include anything in the loaded list in case the raw query was
        // restricted by an OEM provider.
        for (contact in device) {
            if (contact.storage.key !in found) found[contact.storage.key] = contact.storage
        }

        return found.values
            .map { storage ->
                val count = if (storage.isExtra) storage.count else counts[storage.key] ?: 0
                storage.withCount(count)
            }
            .sortedWith(
                compareBy<ContactStorage> { it.kind.mergePriority }
                    .thenBy { it.label.lowercase() }
            )
    }

    fun insertSnapshot(
        snapshot: ContactSnapshot,
        storage: ContactStorage
    ): PhonebookInsertResult {
        if (storage.isExtra) {
            return PhonebookInsertResult(false, message = "Extra is not a Phonebook storage")
        }
        if (!storage.canWrite) {
            return PhonebookInsertResult(
                false,
                message = storage.readOnlyReason ?: "Storage is read-only"
            )
        }
        val phones = snapshot.phones.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (snapshot.name.isBlank() && phones.isEmpty()) {
            return PhonebookInsertResult(false, message = "Nothing to save")
        }

        return try {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(
                        ContactsContract.RawContacts.ACCOUNT_TYPE,
                        storage.accountType.ifBlank { null }
                    )
                    .withValue(
                        ContactsContract.RawContacts.ACCOUNT_NAME,
                        storage.accountName.ifBlank { null }
                    )
                    .build()
            )
            ops.add(dataInsert(
                ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,
                snapshot.name.ifBlank { phones.firstOrNull().orEmpty() }
            ))

            val phonesToWrite = if (storage.kind == StorageKind.SIM) phones.take(1) else phones
            phonesToWrite.forEachIndexed { index, number ->
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, number)
                        .withValue(
                            ContactsContract.CommonDataKinds.Phone.TYPE,
                            if (index == 0) ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                            else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                        )
                        .build()
                )
            }

            if (storage.kind != StorageKind.SIM) {
                for (email in snapshot.emails.filter { it.isNotBlank() }.distinct()) {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                            .withValue(
                                ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                            )
                            .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email)
                            .withValue(
                                ContactsContract.CommonDataKinds.Email.TYPE,
                                ContactsContract.CommonDataKinds.Email.TYPE_HOME
                            )
                            .build()
                    )
                }
                val note = combinedNote(snapshot)
                if (note.isNotBlank()) {
                    ops.add(dataInsert(
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                        ContactsContract.CommonDataKinds.Note.NOTE,
                        note
                    ))
                }
                if (snapshot.organization.isNotBlank()) {
                    ops.add(dataInsert(
                        ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
                        ContactsContract.CommonDataKinds.Organization.COMPANY,
                        snapshot.organization
                    ))
                }
                if (snapshot.website.isNotBlank()) {
                    ops.add(dataInsert(
                        ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE,
                        ContactsContract.CommonDataKinds.Website.URL,
                        snapshot.website
                    ))
                }
                if (snapshot.birthday.isNotBlank()) {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                            .withValue(
                                ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE
                            )
                            .withValue(
                                ContactsContract.CommonDataKinds.Event.START_DATE,
                                "--" + snapshot.birthday
                            )
                            .withValue(
                                ContactsContract.CommonDataKinds.Event.TYPE,
                                ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY
                            )
                            .build()
                    )
                }
            }

            val results = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            val rawId = results.firstOrNull()?.uri?.let { ContentUris.parseId(it) } ?: 0L
            if (rawId <= 0L) {
                return PhonebookInsertResult(false, message = "Contacts provider returned no id")
            }
            if (!verifyInserted(rawId, storage, phones.firstOrNull().orEmpty())) {
                // Do not claim a SIM/Gmail save when the provider quietly put
                // the contact somewhere else. Remove only the row we created.
                deleteRawContact(rawId)
                return PhonebookInsertResult(
                    false,
                    message = "Provider did not save it in ${storage.label}"
                )
            }
            PhonebookInsertResult(true, rawId, "Saved to ${storage.label}")
        } catch (t: Throwable) {
            PhonebookInsertResult(
                false,
                message = t.message?.take(120) ?: "Could not save to ${storage.label}"
            )
        }
    }

    private fun dataInsert(mimeType: String, column: String, value: String) =
        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, mimeType)
            .withValue(column, value)
            .build()

    private fun combinedNote(snapshot: ContactSnapshot): String {
        val parts = ArrayList<String>()
        if (snapshot.notes.isNotBlank()) parts.add(snapshot.notes.trim())
        if (snapshot.tags.isNotEmpty()) {
            parts.add("Categories: " + snapshot.tags.joinToString(", "))
        }
        return parts.distinct().joinToString("\n")
    }

    private fun verifyInserted(
        rawContactId: Long,
        storage: ContactStorage,
        expectedPhone: String
    ): Boolean {
        var accountOk = false
        runCatching {
            context.contentResolver.query(
                ContentUris.withAppendedId(
                    ContactsContract.RawContacts.CONTENT_URI, rawContactId
                ),
                arrayOf(
                    ContactsContract.RawContacts.ACCOUNT_TYPE,
                    ContactsContract.RawContacts.ACCOUNT_NAME,
                    ContactsContract.RawContacts.DELETED
                ),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val type = c.getString(0).orEmpty()
                    val name = c.getString(1).orEmpty()
                    val deleted = c.getInt(2)
                    val actualKind = StorageKind.from(type, name)
                    accountOk = deleted == 0 && when (storage.kind) {
                        StorageKind.PHONE -> actualKind == StorageKind.PHONE
                        StorageKind.SIM -> actualKind == StorageKind.SIM
                        else -> type == storage.accountType && name == storage.accountName
                    }
                }
            }
        }
        if (!accountOk) return false
        if (expectedPhone.isBlank()) return true
        val loaded = loadOne(rawContactId) ?: return false
        val expectedKey = PhoneUtils.matchKey(expectedPhone)
        return loaded.allPhones.any { PhoneUtils.matchKey(it) == expectedKey }
    }

    /** Deletes only this raw contact, never the aggregate contact. */
    fun deleteRawContact(rawContactId: Long): Boolean {
        if (rawContactId <= 0L) return false
        return try {
            val uri: Uri = ContentUris.withAppendedId(
                ContactsContract.RawContacts.CONTENT_URI, rawContactId
            )
            context.contentResolver.delete(uri, null, null)
            // Sync adapters may only mark DELETED=1 until they sync. That is
            // still a successful user-visible removal of this raw copy.
            var gone = true
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.RawContacts.DELETED),
                null, null, null
            )?.use { c ->
                gone = !c.moveToFirst() || c.getInt(0) != 0
            }
            gone
        } catch (_: Throwable) {
            false
        }
    }

    fun deleteRawBatch(rawContactIds: Collection<Long>): Int =
        rawContactIds.distinct().count { deleteRawContact(it) }

    /**
     * Adds missing phones/emails (and simple fields) to an existing raw
     * keeper during merge. Returns false if the provider rejects the update;
     * callers must not delete duplicate copies in that case.
     */
    fun addMissingToRaw(
        rawContactId: Long,
        storage: ContactStorage,
        merged: ContactSnapshot
    ): Boolean {
        val existing = loadOne(rawContactId) ?: return false
        if (storage.kind == StorageKind.WHATSAPP || storage.kind == StorageKind.TELEGRAM) {
            return false
        }
        val existingPhoneKeys = existing.allPhones.map { PhoneUtils.matchKey(it) }.toSet()
        val missingPhones = merged.phones.filter {
            PhoneUtils.matchKey(it) !in existingPhoneKeys
        }
        val existingEmails = existing.allEmails.map { it.lowercase() }.toSet()
        val missingEmails = merged.emails.filter { it.lowercase() !in existingEmails }

        val ops = ArrayList<ContentProviderOperation>()
        if (storage.kind != StorageKind.SIM) {
            for (number in missingPhones) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, number)
                        .withValue(
                            ContactsContract.CommonDataKinds.Phone.TYPE,
                            ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                        )
                        .build()
                )
            }
            for (email in missingEmails) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email)
                        .withValue(
                            ContactsContract.CommonDataKinds.Email.TYPE,
                            ContactsContract.CommonDataKinds.Email.TYPE_HOME
                        )
                        .build()
                )
            }
            val note = combinedNote(merged)
            if (note.isNotBlank() && !existing.notes.contains(note)) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Note.NOTE, note)
                        .build()
                )
            }
            if (merged.organization.isNotBlank() && existing.organization.isBlank()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE
                        )
                        .withValue(
                            ContactsContract.CommonDataKinds.Organization.COMPANY,
                            merged.organization
                        )
                        .build()
                )
            }
            if (merged.website.isNotBlank() && existing.website.isBlank()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Website.URL, merged.website)
                        .build()
                )
            }
            if (merged.birthday.isNotBlank() && existing.birthday.isBlank()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE
                        )
                        .withValue(
                            ContactsContract.CommonDataKinds.Event.START_DATE,
                            "--" + merged.birthday
                        )
                        .withValue(
                            ContactsContract.CommonDataKinds.Event.TYPE,
                            ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY
                        )
                        .build()
                )
            }
        }
        if (ops.isEmpty()) return true
        return try {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            val after = loadOne(rawContactId) ?: return false
            val afterPhoneKeys = after.allPhones.map { PhoneUtils.matchKey(it) }.toSet()
            val afterEmails = after.allEmails.map { it.lowercase() }.toSet()
            missingPhones.all { PhoneUtils.matchKey(it) in afterPhoneKeys } &&
                missingEmails.all { it.lowercase() in afterEmails }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Replaces the fields of one existing raw contact in place with
     * [snapshot] (T-Space "Replace original"): name, phones, emails, note,
     * birthday, organization and website rows are deleted and re-inserted
     * for this raw id only, in one batch, then verified by reloading.
     * WhatsApp/Telegram source-only accounts are refused honestly; SIM
     * keeps only name + first number. Callers snapshot the old original
     * to Trash first so a bad replace stays recoverable.
     */
    fun updateRawSnapshot(
        rawContactId: Long,
        snapshot: ContactSnapshot,
        storage: com.spdev22.extracontacts.data.ContactStorage
    ): PhonebookInsertResult {
        if (rawContactId <= 0L) {
            return PhonebookInsertResult(false, message = "No original contact")
        }
        if (storage.kind == StorageKind.WHATSAPP ||
            storage.kind == StorageKind.TELEGRAM
        ) {
            return PhonebookInsertResult(
                false,
                message = "${storage.label} original is read-only here — " +
                    "edit it in ${storage.label}"
            )
        }
        val existing = loadOne(rawContactId)
            ?: return PhonebookInsertResult(
                false, message = "Original contact no longer exists"
            )
        val phones = snapshot.phones.map { it.trim() }
            .filter { it.isNotEmpty() }.distinct()
        if (snapshot.name.isBlank() && phones.isEmpty()) {
            return PhonebookInsertResult(false, message = "Nothing to save")
        }

        return try {
            val ops = ArrayList<ContentProviderOperation>()
            fun deleteRows(mimeType: String, extraSelection: String = "", extraArg: String? = null) {
                val selection = StringBuilder(
                    "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND " +
                        "${ContactsContract.Data.MIMETYPE} = ?"
                )
                val args = arrayListOf(rawContactId.toString(), mimeType)
                if (extraSelection.isNotBlank() && extraArg != null) {
                    selection.append(" AND ").append(extraSelection)
                    args.add(extraArg)
                }
                ops.add(
                    ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                        .withSelection(selection.toString(), args.toTypedArray())
                        .build()
                )
            }
            fun insertRow(mimeType: String, column: String, value: String) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        .withValue(ContactsContract.Data.MIMETYPE, mimeType)
                        .withValue(column, value)
                        .build()
                )
            }

            deleteRows(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            deleteRows(ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE)
            deleteRows(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
            insertRow(
                ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,
                snapshot.name.ifBlank { phones.firstOrNull().orEmpty() }
            )
            val phonesToWrite = if (storage.kind == StorageKind.SIM) {
                phones.take(1)
            } else {
                phones
            }
            phonesToWrite.forEachIndexed { index, number ->
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, number)
                        .withValue(
                            ContactsContract.CommonDataKinds.Phone.TYPE,
                            if (index == 0) {
                                ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                            } else {
                                ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                            }
                        )
                        .build()
                )
            }

            if (storage.kind != StorageKind.SIM) {
                deleteRows(ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                for (email in snapshot.emails.filter { it.isNotBlank() }.distinct()) {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                            .withValue(
                                ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                            )
                            .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email)
                            .withValue(
                                ContactsContract.CommonDataKinds.Email.TYPE,
                                ContactsContract.CommonDataKinds.Email.TYPE_HOME
                            )
                            .build()
                    )
                }
                deleteRows(ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                val note = combinedNote(snapshot)
                if (note.isNotBlank()) {
                    insertRow(
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                        ContactsContract.CommonDataKinds.Note.NOTE,
                        note
                    )
                }
                deleteRows(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
                if (snapshot.organization.isNotBlank()) {
                    insertRow(
                        ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
                        ContactsContract.CommonDataKinds.Organization.COMPANY,
                        snapshot.organization
                    )
                }
                deleteRows(ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE)
                if (snapshot.website.isNotBlank()) {
                    insertRow(
                        ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE,
                        ContactsContract.CommonDataKinds.Website.URL,
                        snapshot.website
                    )
                }
                // Only the birthday event is replaced; other events
                // (anniversary etc.) on the raw contact stay untouched.
                deleteRows(
                    ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                    "${ContactsContract.CommonDataKinds.Event.TYPE} = ?",
                    ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString()
                )
                if (snapshot.birthday.isNotBlank()) {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                            .withValue(
                                ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE
                            )
                            .withValue(
                                ContactsContract.CommonDataKinds.Event.START_DATE,
                                "--" + snapshot.birthday
                            )
                            .withValue(
                                ContactsContract.CommonDataKinds.Event.TYPE,
                                ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY
                            )
                            .build()
                    )
                }
            }

            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)

            val after = loadOne(rawContactId)
                ?: return PhonebookInsertResult(
                    false,
                    message = "Replace could not be verified — " +
                        "old copy is in Trash"
                )
            val primaryKey = PhoneUtils.matchKey(phones.firstOrNull().orEmpty())
            val phoneOk = primaryKey.isBlank() ||
                after.allPhones.any { PhoneUtils.matchKey(it) == primaryKey }
            val expectedName = snapshot.name.trim()
            val nameOk = expectedName.isBlank() ||
                after.name.equals(expectedName, ignoreCase = true) ||
                // SIM providers may truncate names; accept a prefix match.
                (storage.kind == StorageKind.SIM &&
                    expectedName.startsWith(after.name, ignoreCase = true) &&
                    after.name.isNotBlank())
            if (!phoneOk || !nameOk) {
                return PhonebookInsertResult(
                    false,
                    message = "${storage.label} did not keep the replaced " +
                        "fields — old copy is in Trash"
                )
            }
            PhonebookInsertResult(true, rawContactId, "Replaced ${existing.name}")
        } catch (t: Throwable) {
            PhonebookInsertResult(
                false,
                message = (t.message?.take(120)
                    ?: "Could not replace in ${storage.label}") +
                    " — old copy is in Trash"
            )
        }
    }

    /** Legacy convenience wrapper: add to local Phone storage. */
    fun addContact(
        name: String,
        number: String,
        email: String?,
        extraPhones: List<String> = emptyList()
    ): Boolean = insertSnapshot(
        ContactSnapshot(
            kind = com.spdev22.extracontacts.data.ContactKind.PHONEBOOK,
            name = name,
            phones = listOf(number) + extraPhones,
            emails = listOfNotNull(email).filter { it.isNotBlank() },
            storageKey = ContactStorage.PHONE.key,
            storageLabel = "Phone"
        ),
        ContactStorage.PHONE
    ).success

    private fun parseEventBirthday(raw: String): String {
        val value = raw.trim()
        if (value.isBlank()) return ""
        val digits = value.filter { it.isDigit() }
        return when {
            value.startsWith("--") && digits.length == 4 ->
                digits.substring(0, 2) + "-" + digits.substring(2)
            digits.length == 8 ->
                digits.substring(4, 6) + "-" + digits.substring(6)
            value.length >= 10 && value[4] == '-' && value[7] == '-' ->
                value.substring(5, 7) + "-" + value.substring(8, 10)
            else -> ""
        }
    }
}
