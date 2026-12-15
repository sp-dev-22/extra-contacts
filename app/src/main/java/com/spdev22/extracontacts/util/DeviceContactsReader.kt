package com.spdev22.extracontacts.util

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.provider.ContactsContract
import com.spdev22.extracontacts.data.DeviceContact

/**
 * Reads (and edits) phone numbers from the device contact store.
 *
 * Everything runs on a background thread and streams the cursor row by row
 * into a plain list, with no row cap. The original app used to choke once the
 * phone had a large address book; a lazy list on top of this is what fixes it.
 */
class DeviceContactsReader(private val context: Context) {

    fun load(): List<DeviceContact> {
        val result = ArrayList<DeviceContact>()

        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.RAW_CONTACT_ID,
            ContactsContract.Data.LOOKUP_KEY,
            ContactsContract.Data.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
            ContactsContract.RawContacts.ACCOUNT_TYPE,
            ContactsContract.RawContacts.ACCOUNT_NAME
        )

        val selection = "${ContactsContract.Data.MIMETYPE} = ?"
        val args = arrayOf(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
        val sort = "${ContactsContract.Data.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"

        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI, projection, selection, args, sort
        )?.use { c ->
            val iContact = c.getColumnIndex(ContactsContract.Data.CONTACT_ID)
            val iRaw = c.getColumnIndex(ContactsContract.Data.RAW_CONTACT_ID)
            val iLookup = c.getColumnIndex(ContactsContract.Data.LOOKUP_KEY)
            val iName = c.getColumnIndex(ContactsContract.Data.DISPLAY_NAME_PRIMARY)
            val iNumber = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val iType = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
            val iLabel = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
            val iAccType = c.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
            val iAccName = c.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)

            while (c.moveToNext()) {
                val number = if (iNumber >= 0) c.getString(iNumber) else null
                if (number.isNullOrBlank()) continue
                val name = (if (iName >= 0) c.getString(iName) else null)?.trim().orEmpty()
                val type = if (iType >= 0) c.getInt(iType)
                else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                val label = if (iLabel >= 0) c.getString(iLabel) else null
                val typeLabel = ContactsContract.CommonDataKinds.Phone
                    .getTypeLabel(context.resources, type, label).toString()

                result.add(
                    DeviceContact(
                        contactId = if (iContact >= 0) c.getLong(iContact) else 0L,
                        rawContactId = if (iRaw >= 0) c.getLong(iRaw) else 0L,
                        lookupKey = if (iLookup >= 0) c.getString(iLookup) else null,
                        name = name.ifBlank { number },
                        phone = number,
                        typeLabel = typeLabel,
                        accountType = (if (iAccType >= 0) c.getString(iAccType) else null).orEmpty(),
                        accountName = (if (iAccName >= 0) c.getString(iAccName) else null).orEmpty()
                    )
                )
            }
        }
        // One extra query fills in each contact's first email address, so
        // copying a device contact to Extra keeps its email.
        val emails = loadEmails(result.map { it.contactId }.toSet())
        return result.map { it.copy(email = emails[it.contactId].orEmpty()) }
    }

    /** contactId -> first email address, for the given contacts. */
    private fun loadEmails(contactIds: Set<Long>): Map<Long, String> {
        if (contactIds.isEmpty()) return emptyMap()
        val out = HashMap<Long, String>()
        val placeholders = contactIds.joinToString(",") { "?" }
        val args = contactIds.map { it.toString() }.toTypedArray()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                ContactsContract.CommonDataKinds.Email.DATA
            ),
            "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} IN ($placeholders)",
            args, null
        )?.use { c ->
            val iId = c.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
            val iData = c.getColumnIndex(ContactsContract.CommonDataKinds.Email.DATA)
            while (c.moveToNext()) {
                if (iId < 0 || iData < 0) continue
                val id = c.getLong(iId)
                val email = c.getString(iData)?.trim().orEmpty()
                if (email.isNotEmpty() && id !in out) out[id] = email
            }
        }
        return out
    }

    /** Deletes a whole device contact (all of its raw rows). */
    fun deleteContact(contactId: Long): Boolean = try {
        val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
        context.contentResolver.delete(uri, null, null) > 0
    } catch (t: Throwable) {
        false
    }

    fun deleteBatch(contactIds: Collection<Long>): Int {
        var count = 0
        for (id in contactIds) if (deleteContact(id)) count++
        return count
    }

    /** Writes a brand new contact into the phone's own store. */
    fun addContact(
        name: String,
        number: String,
        email: String?,
        extraPhones: List<String> = emptyList()
    ): Boolean = try {
        val ops = ArrayList<ContentProviderOperation>()
        ops.add(
            ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                .build()
        )
        ops.add(
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                )
                .withValue(
                    ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,
                    name.trim()
                )
                .build()
        )
        ops.add(
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, number.trim())
                .withValue(
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                )
                .build()
        )
        if (!email.isNullOrBlank()) {
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.Email.DATA, email.trim())
                    .withValue(
                        ContactsContract.CommonDataKinds.Email.TYPE,
                        ContactsContract.CommonDataKinds.Email.TYPE_HOME
                    )
                    .build()
            )
        }
        // A contact's 2nd, 3rd... numbers are written as their own phone
        // rows, so none of them is lost when copying to the device.
        for (extra in extraPhones) {
            if (extra.isBlank()) continue
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, extra.trim())
                    .withValue(
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                    )
                    .build()
            )
        }
        val results = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        results.isNotEmpty()
    } catch (t: Throwable) {
        false
    }
}
