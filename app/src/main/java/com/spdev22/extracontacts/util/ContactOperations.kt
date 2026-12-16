package com.spdev22.extracontacts.util

import android.content.Context
import com.spdev22.extracontacts.data.ContactDb
import com.spdev22.extracontacts.data.ContactKind
import com.spdev22.extracontacts.data.ContactSnapshot
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.LifeLimit
import com.spdev22.extracontacts.data.TrashItem
import com.spdev22.extracontacts.data.TrashMath

data class OperationResult(val success: Boolean, val message: String, val id: Long = 0L)

/** Shared data operations used by both the ViewModel and notification receiver. */
object ContactOperations {

    fun autoDeleteAt(deletedAt: Long = System.currentTimeMillis()): Long =
        TrashMath.autoDeleteAt(deletedAt)

    /**
     * Snapshots a Phonebook raw contact into Trash, then deletes only that
     * raw copy. If deletion fails, the Trash entry is rolled back so Trash
     * does not claim a still-active contact was deleted.
     */
    fun movePhonebookToTrash(
        db: ContactDb,
        reader: DeviceContactsReader,
        snapshot: ContactSnapshot,
        reason: String = "Deleted"
    ): Long {
        if (snapshot.rawContactId <= 0L) return -1L
        val current = reader.snapshot(snapshot.rawContactId) ?: snapshot
        // Reader snapshots do not know app-local categories; carry them into
        // Trash explicitly so restore can reassign them to the new raw id.
        val categories = com.spdev22.extracontacts.data.Tags.sharedList(
            snapshot.tags,
            current.tags,
            db.categoriesForRaw(current.rawContactId)
        )
        val withLife = current.copy(
            tags = categories,
            lifeLimitAt = if (current.lifeLimitAt > 0L) current.lifeLimitAt
            else db.lifeLimitForRaw(current.rawContactId)?.dueAt ?: 0L
        )
        val trashId = db.insertTrash(
            TrashItem(
                snapshot = withLife,
                autoDeleteAt = autoDeleteAt(),
                reason = reason
            )
        )
        if (trashId == -1L) return -1L
        if (!reader.deleteRawContact(withLife.rawContactId)) {
            db.deleteTrash(trashId)
            return -1L
        }
        db.deleteLifeLimitForRaw(withLife.rawContactId)
        db.deletePhonebookCategories(withLife.rawContactId)
        return trashId
    }

    fun restoreTrashItem(
        context: Context,
        db: ContactDb,
        reader: DeviceContactsReader,
        item: TrashItem
    ): OperationResult {
        return when (item.kind) {
            ContactKind.EXTRA -> {
                val restoredId = db.restoreTrashExtra(item)
                if (restoredId == -1L) {
                    OperationResult(false, "Could not restore ${item.snapshot.name}")
                } else {
                    ReminderScheduler.scheduleAll(context)
                    OperationResult(true, "Restored ${item.snapshot.name} to Extra", restoredId)
                }
            }
            ContactKind.PHONEBOOK -> {
                val snapshot = item.snapshot
                val original = ContactStorage.parseKey(snapshot.storageKey)
                val available = runCatching {
                    reader.loadStorages(reader.load())
                }.getOrDefault(listOf(ContactStorage.EXTRA, ContactStorage.PHONE))
                val originalAvailable = original != null && original.canWrite &&
                    available.any { it.key == original.key }
                val destination = if (originalAvailable) original!! else ContactStorage.PHONE

                val inserted = reader.insertSnapshot(snapshot, destination)
                if (!inserted.success) {
                    return OperationResult(
                        false,
                        "Could not restore ${snapshot.name}: ${inserted.message}"
                    )
                }
                db.deleteTrash(item.id)
                // Raw id changes on restore; categories follow via snapshot.
                db.setPhonebookCategories(inserted.rawContactId, snapshot.tags)
                if (snapshot.lifeLimitAt > System.currentTimeMillis()) {
                    val loaded = reader.loadOne(inserted.rawContactId)
                    db.upsertLifeLimit(
                        LifeLimit(
                            kind = ContactKind.PHONEBOOK,
                            rawContactId = inserted.rawContactId,
                            contactId = loaded?.contactId ?: 0L,
                            lookupKey = loaded?.lookupKey.orEmpty(),
                            name = snapshot.name,
                            phone = snapshot.phone,
                            accountType = destination.accountType,
                            accountName = destination.accountName,
                            storageKey = destination.key,
                            storageLabel = destination.label,
                            dueAt = snapshot.lifeLimitAt
                        )
                    )
                }
                ReminderScheduler.scheduleAll(context)
                val message = if (originalAvailable) {
                    "Restored ${snapshot.name} to ${destination.label}"
                } else {
                    "Original storage unavailable — restored ${snapshot.name} to Phone"
                }
                OperationResult(true, message, inserted.rawContactId)
            }
        }
    }

    /** LifeLimit Delete action: move to Trash, never permanently delete. */
    fun deleteLifeLimitContact(
        context: Context,
        db: ContactDb,
        reader: DeviceContactsReader,
        limit: LifeLimit
    ): OperationResult {
        val result = when (limit.kind) {
            ContactKind.EXTRA -> {
                val contact = db.get(limit.extraId)
                    ?: return OperationResult(false, "Extra contact no longer exists")
                val trashId = db.moveExtraToTrash(
                    contact.copy(lifeLimitAt = limit.dueAt),
                    autoDeleteAt(),
                    "LifeLimit"
                )
                if (trashId == -1L) {
                    OperationResult(false, "Could not move ${limit.name} to Trash")
                } else {
                    OperationResult(true, "Moved ${limit.name} to Trash", trashId)
                }
            }
            ContactKind.PHONEBOOK -> {
                val snapshot = reader.snapshot(limit.rawContactId)
                    ?: return OperationResult(false, "Phonebook contact no longer exists")
                val trashId = movePhonebookToTrash(
                    db, reader, snapshot.copy(lifeLimitAt = limit.dueAt), "LifeLimit"
                )
                if (trashId == -1L) {
                    OperationResult(false, "Could not move ${limit.name} to Trash")
                } else {
                    OperationResult(true, "Moved ${limit.name} to Trash", trashId)
                }
            }
        }
        if (result.success) {
            db.deleteLifeLimit(limit.id)
            ReminderScheduler.scheduleAll(context)
        }
        return result
    }
}
