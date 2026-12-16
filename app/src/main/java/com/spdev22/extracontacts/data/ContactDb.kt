package com.spdev22.extracontacts.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.spdev22.extracontacts.util.PhoneUtils

/**
 * Small, dependency-free SQLite store for the private Extra Contacts list,
 * plus the user's tag list. It lives entirely inside the app's sandbox —
 * nothing is ever synced.
 *
 * DB_VERSION 2 adds Trash snapshots and LifeLimit reminders. DB_VERSION 3
 * adds app-local Phonebook categories keyed by rawContactId. DB_VERSION 4
 * adds the Labs T-Space staging table. Upgrades are in-place CREATE/ALTER
 * operations only — existing Extra data is never dropped.
 */
class ContactDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_NAME TEXT NOT NULL,
                $COL_PHONE TEXT NOT NULL,
                $COL_TAGS TEXT NOT NULL DEFAULT '',
                $COL_NOTES TEXT NOT NULL DEFAULT '',
                $COL_PINNED INTEGER NOT NULL DEFAULT 0,
                $COL_CREATED INTEGER NOT NULL,
                $COL_EMAIL TEXT NOT NULL DEFAULT '',
                $COL_EXTRA_PHONES TEXT NOT NULL DEFAULT '',
                $COL_BIRTHDAY TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        ensureV2Tables(db)
        ensureV3Tables(db)
        ensureV4Tables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 -> v2 -> v3 -> v4 is additive only. Never drop or recreate contacts.
        ensureV2Tables(db)
        ensureV3Tables(db)
        ensureV4Tables(db)
    }

    private fun ensureV2Tables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS $TAGS_TABLE ($COL_TAG_NAME TEXT PRIMARY KEY)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TRASH_TABLE (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_KIND TEXT NOT NULL,
                $COL_NAME TEXT NOT NULL,
                $COL_PHONE TEXT NOT NULL DEFAULT '',
                $COL_PAYLOAD TEXT NOT NULL,
                $COL_DELETED_AT INTEGER NOT NULL,
                $COL_AUTO_DELETE_AT INTEGER NOT NULL DEFAULT 0,
                $COL_WARNING_MASK INTEGER NOT NULL DEFAULT 0,
                $COL_REASON TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $LIFE_TABLE (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_KIND TEXT NOT NULL,
                $COL_EXTRA_ID INTEGER NOT NULL DEFAULT 0,
                $COL_RAW_CONTACT_ID INTEGER NOT NULL DEFAULT 0,
                $COL_CONTACT_ID INTEGER NOT NULL DEFAULT 0,
                $COL_LOOKUP_KEY TEXT NOT NULL DEFAULT '',
                $COL_NAME TEXT NOT NULL,
                $COL_PHONE TEXT NOT NULL DEFAULT '',
                $COL_ACCOUNT_TYPE TEXT NOT NULL DEFAULT '',
                $COL_ACCOUNT_NAME TEXT NOT NULL DEFAULT '',
                $COL_STORAGE_KEY TEXT NOT NULL DEFAULT '',
                $COL_STORAGE_LABEL TEXT NOT NULL DEFAULT '',
                $COL_DUE_AT INTEGER NOT NULL,
                $COL_CREATED INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun ensureV3Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $PHONEBOOK_CATEGORIES_TABLE (
                $COL_RAW_CONTACT_ID INTEGER NOT NULL,
                $COL_CATEGORY TEXT NOT NULL COLLATE NOCASE,
                PRIMARY KEY ($COL_RAW_CONTACT_ID, $COL_CATEGORY)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_phonebook_categories_category " +
                "ON $PHONEBOOK_CATEGORIES_TABLE ($COL_CATEGORY COLLATE NOCASE)"
        )
    }

    private fun ensureV4Tables(db: SQLiteDatabase) {
        // T-Space staging snapshots. No auto-delete columns on purpose:
        // staged contacts stay until the user removes/moves/clears them.
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TSPACE_TABLE (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_KIND TEXT NOT NULL,
                $COL_NAME TEXT NOT NULL,
                $COL_PHONE TEXT NOT NULL DEFAULT '',
                $COL_PAYLOAD TEXT NOT NULL,
                $COL_FINGERPRINT TEXT NOT NULL DEFAULT '',
                $COL_STAGED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_t_space_fingerprint " +
                "ON $TSPACE_TABLE ($COL_FINGERPRINT)"
        )
    }

    // ---- reads -----------------------------------------------------------

    fun all(): List<ExtraContact> {
        val out = ArrayList<ExtraContact>()
        readableDatabase.query(
            TABLE, null, null, null, null, null,
            "$COL_PINNED DESC, $COL_NAME COLLATE NOCASE ASC"
        ).use { c ->
            while (c.moveToNext()) out.add(c.toContact())
        }
        return out
    }

    fun get(id: Long): ExtraContact? {
        readableDatabase.query(
            TABLE, null, "$COL_ID = ?", arrayOf(id.toString()), null, null, null
        ).use { c ->
            return if (c.moveToFirst()) c.toContact() else null
        }
    }

    private fun Cursor.toContact() = ExtraContact(
        id = getLong(getColumnIndexOrThrow(COL_ID)),
        name = getString(getColumnIndexOrThrow(COL_NAME)),
        phone = getString(getColumnIndexOrThrow(COL_PHONE)),
        tags = Tags.parse(getString(getColumnIndexOrThrow(COL_TAGS))),
        notes = getString(getColumnIndexOrThrow(COL_NOTES)),
        pinned = getInt(getColumnIndexOrThrow(COL_PINNED)) == 1,
        createdAt = getLong(getColumnIndexOrThrow(COL_CREATED)),
        email = optString(COL_EMAIL),
        extraPhones = optString(COL_EXTRA_PHONES)
            .split(",").map { it.trim() }.filter { it.isNotEmpty() },
        birthday = optString(COL_BIRTHDAY)
    )

    private fun Cursor.optLong(col: String): Long {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) 0L else getLong(idx)
    }

    /** Columns added later may be absent on a database mid-upgrade; read safe. */
    private fun Cursor.optString(col: String): String {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) "" else getString(idx).orEmpty()
    }

    // ---- writes ----------------------------------------------------------

    fun insert(contact: ExtraContact): Long =
        writableDatabase.insert(TABLE, null, contact.toValues())

    /**
     * Re-inserts a contact with its original id — used by Delete Undo so a
     * restored contact keeps its place (and id) instead of becoming a new row.
     */
    fun restore(contact: ExtraContact): Long {
        val values = contact.toValues().apply { put(COL_ID, contact.id) }
        return writableDatabase.insertWithOnConflict(
            TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun restoreAll(contacts: List<ExtraContact>) {
        if (contacts.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (c in contacts) restore(c)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun insertAll(contacts: List<ExtraContact>): Int {
        val db = writableDatabase
        db.beginTransaction()
        var count = 0
        try {
            for (c in contacts) {
                if (db.insert(TABLE, null, c.toValues()) != -1L) count++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return count
    }

    fun update(contact: ExtraContact) {
        writableDatabase.update(
            TABLE, contact.toValues(), "$COL_ID = ?",
            arrayOf(contact.id.toString())
        )
    }

    fun delete(id: Long) {
        writableDatabase.delete(TABLE, "$COL_ID = ?", arrayOf(id.toString()))
    }

    fun deleteBatch(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (id in ids) db.delete(TABLE, "$COL_ID = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun setPinned(id: Long, pinned: Boolean) {
        val values = ContentValues().apply { put(COL_PINNED, if (pinned) 1 else 0) }
        writableDatabase.update(TABLE, values, "$COL_ID = ?", arrayOf(id.toString()))
    }


    // ---- Trash -----------------------------------------------------------

    fun insertTrash(item: TrashItem): Long =
        writableDatabase.insert(TRASH_TABLE, null, item.toTrashValues())

    fun trashItems(): List<TrashItem> {
        val out = ArrayList<TrashItem>()
        readableDatabase.query(
            TRASH_TABLE, null, null, null, null, null,
            "$COL_DELETED_AT DESC, $COL_ID DESC"
        ).use { c -> while (c.moveToNext()) c.toTrashItem()?.let { out.add(it) } }
        return out
    }

    fun trashItem(id: Long): TrashItem? {
        readableDatabase.query(
            TRASH_TABLE, null, "$COL_ID = ?", arrayOf(id.toString()), null, null, null
        ).use { c -> return if (c.moveToFirst()) c.toTrashItem() else null }
    }

    fun deleteTrash(id: Long): Boolean =
        writableDatabase.delete(TRASH_TABLE, "$COL_ID = ?", arrayOf(id.toString())) > 0

    fun deleteTrashBatch(ids: Collection<Long>): Int {
        if (ids.isEmpty()) return 0
        val db = writableDatabase
        var count = 0
        db.beginTransaction()
        try {
            for (id in ids) {
                if (db.delete(TRASH_TABLE, "$COL_ID = ?", arrayOf(id.toString())) > 0) count++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return count
    }

    fun clearTrash(): Int = writableDatabase.delete(TRASH_TABLE, null, null)

    fun updateTrashSchedule(
        id: Long,
        deletedAt: Long,
        autoDeleteAt: Long,
        warningMask: Int
    ): Boolean {
        val values = ContentValues().apply {
            put(COL_DELETED_AT, deletedAt)
            put(COL_AUTO_DELETE_AT, autoDeleteAt)
            put(COL_WARNING_MASK, warningMask)
        }
        return writableDatabase.update(
            TRASH_TABLE, values, "$COL_ID = ?", arrayOf(id.toString())
        ) > 0
    }

    fun markTrashWarning(id: Long, warningBit: Int) {
        val item = trashItem(id) ?: return
        val values = ContentValues().apply {
            put(COL_WARNING_MASK, item.warningMask or warningBit)
        }
        writableDatabase.update(TRASH_TABLE, values, "$COL_ID = ?", arrayOf(id.toString()))
    }

    /**
     * Atomically snapshots an Extra contact into Trash and removes the active
     * row. Its LifeLimit is cancelled, but the due time stays in the snapshot
     * so a restore can recreate it if it is still in the future.
     */
    fun moveExtraToTrash(
        contact: ExtraContact,
        autoDeleteAt: Long,
        reason: String = "Deleted"
    ): Long {
        val db = writableDatabase
        var trashId = -1L
        db.beginTransaction()
        try {
            val due = if (contact.lifeLimitAt > 0L) contact.lifeLimitAt
            else lifeLimitForExtra(contact.id)?.dueAt ?: 0L
            val snapshot = ContactSnapshot.fromExtra(contact.copy(lifeLimitAt = due))
            trashId = db.insert(
                TRASH_TABLE, null,
                TrashItem(
                    snapshot = snapshot,
                    autoDeleteAt = autoDeleteAt,
                    reason = reason
                ).toTrashValues()
            )
            if (trashId != -1L) {
                db.delete(TABLE, "$COL_ID = ?", arrayOf(contact.id.toString()))
                db.delete(
                    LIFE_TABLE,
                    "$COL_KIND = ? AND $COL_EXTRA_ID = ?",
                    arrayOf(ContactKind.EXTRA.name, contact.id.toString())
                )
                db.setTransactionSuccessful()
            }
        } finally {
            db.endTransaction()
        }
        return trashId
    }

    fun moveExtraBatchToTrash(
        contacts: List<ExtraContact>,
        autoDeleteAt: Long,
        reason: String = "Deleted"
    ): List<Long> {
        val ids = ArrayList<Long>()
        for (contact in contacts) {
            val id = moveExtraToTrash(contact, autoDeleteAt, reason)
            if (id != -1L) ids.add(id)
        }
        return ids
    }

    /**
     * Restores an Extra Trash item. The original id is reused when free;
     * otherwise a new id is assigned rather than overwriting another contact.
     * Returns the restored Extra id, or -1 when the item is not Extra.
     */
    fun restoreTrashExtra(item: TrashItem): Long {
        if (item.kind != ContactKind.EXTRA) return -1L
        val db = writableDatabase
        var restoredId = -1L
        db.beginTransaction()
        try {
            val originalId = item.snapshot.extraId
            val idTaken = originalId > 0L && get(originalId) != null
            val contact = item.snapshot.toExtraContact(
                newId = if (originalId > 0L && !idTaken) originalId else 0L
            )
            val values = contact.toValues()
            if (contact.id > 0L) values.put(COL_ID, contact.id)
            restoredId = db.insertWithOnConflict(
                TABLE, null, values, SQLiteDatabase.CONFLICT_ABORT
            )
            if (restoredId != -1L) {
                contact.tags.forEach { addTagInternal(db, it) }
                db.delete(TRASH_TABLE, "$COL_ID = ?", arrayOf(item.id.toString()))
                if (item.snapshot.lifeLimitAt > System.currentTimeMillis()) {
                    insertLifeLimitInternal(
                        db,
                        LifeLimit(
                            kind = ContactKind.EXTRA,
                            extraId = restoredId,
                            name = contact.name,
                            phone = contact.phone,
                            storageKey = ContactStorage.EXTRA.key,
                            storageLabel = "Extra",
                            dueAt = item.snapshot.lifeLimitAt
                        )
                    )
                }
                db.setTransactionSuccessful()
            }
        } catch (_: Throwable) {
            restoredId = -1L
        } finally {
            db.endTransaction()
        }
        return restoredId
    }

    private fun TrashItem.toTrashValues() = ContentValues().apply {
        put(COL_KIND, snapshot.kind.name)
        put(COL_NAME, snapshot.name)
        put(COL_PHONE, snapshot.phone)
        put(COL_PAYLOAD, snapshot.toJson())
        put(COL_DELETED_AT, deletedAt)
        put(COL_AUTO_DELETE_AT, autoDeleteAt)
        put(COL_WARNING_MASK, warningMask)
        put(COL_REASON, reason)
    }

    private fun Cursor.toTrashItem(): TrashItem? {
        val snapshot = ContactSnapshot.fromJson(optString(COL_PAYLOAD)) ?: return null
        return TrashItem(
            id = getLong(getColumnIndexOrThrow(COL_ID)),
            snapshot = snapshot,
            deletedAt = optLong(COL_DELETED_AT),
            autoDeleteAt = optLong(COL_AUTO_DELETE_AT),
            warningMask = getInt(getColumnIndexOrThrow(COL_WARNING_MASK)),
            reason = optString(COL_REASON)
        )
    }

    // ---- T-Space ---------------------------------------------------------

    fun tSpaceItems(): List<TSpaceItem> {
        val out = ArrayList<TSpaceItem>()
        readableDatabase.query(
            TSPACE_TABLE, null, null, null, null, null,
            "$COL_STAGED_AT DESC, $COL_ID DESC"
        ).use { c -> while (c.moveToNext()) c.toTSpaceItem()?.let { out.add(it) } }
        return out
    }

    /**
     * Stages snapshots in T-Space in one transaction. When [skipExactDuplicates]
     * is true, a snapshot whose content fingerprint is already staged (or
     * repeated inside this batch) is skipped and counted, never duplicated.
     * Returns (added, skipped). Original contacts are not touched.
     */
    fun insertTSpaceBatch(
        snapshots: List<ContactSnapshot>,
        skipExactDuplicates: Boolean
    ): Pair<Int, Int> {
        if (snapshots.isEmpty()) return 0 to 0
        val db = writableDatabase
        var added = 0
        var skipped = 0
        db.beginTransaction()
        try {
            val seen = HashSet<String>()
            if (skipExactDuplicates) {
                db.query(
                    TSPACE_TABLE, arrayOf(COL_FINGERPRINT),
                    null, null, null, null, null
                ).use { c ->
                    while (c.moveToNext()) {
                        c.getString(0)?.takeIf { it.isNotEmpty() }?.let { seen.add(it) }
                    }
                }
            }
            val now = System.currentTimeMillis()
            for (snapshot in snapshots) {
                val fingerprint = TSpaceLogic.fingerprint(snapshot)
                if (skipExactDuplicates && fingerprint in seen) {
                    skipped++
                    continue
                }
                val id = db.insert(
                    TSPACE_TABLE, null,
                    TSpaceItem(snapshot = snapshot, stagedAt = now).toTSpaceValues()
                )
                if (id == -1L) {
                    skipped++
                } else {
                    seen.add(fingerprint)
                    snapshot.tags.forEach { addTagInternal(db, it) }
                    added++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return added to skipped
    }

    fun deleteTSpaceBatch(ids: Collection<Long>): Int {
        if (ids.isEmpty()) return 0
        val db = writableDatabase
        var count = 0
        db.beginTransaction()
        try {
            for (id in ids) {
                if (db.delete(TSPACE_TABLE, "$COL_ID = ?", arrayOf(id.toString())) > 0) count++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return count
    }

    fun clearTSpace(): Int = writableDatabase.delete(TSPACE_TABLE, null, null)

    /**
     * Merges one T-Space duplicate group atomically: the keeper row is
     * updated with [merged] first, and only then are the other staged rows
     * removed. If the keeper update fails, nothing is removed.
     */
    fun mergeTSpaceGroup(
        keeperId: Long,
        merged: ContactSnapshot,
        removeIds: Collection<Long>
    ): Boolean {
        val db = writableDatabase
        var ok = false
        db.beginTransaction()
        try {
            val updated = db.update(
                TSPACE_TABLE,
                TSpaceItem(id = keeperId, snapshot = merged).toTSpaceValues(
                    keepStagedAt = true
                ),
                "$COL_ID = ?",
                arrayOf(keeperId.toString())
            )
            if (updated > 0) {
                merged.tags.forEach { addTagInternal(db, it) }
                for (id in removeIds) {
                    if (id != keeperId) {
                        db.delete(TSPACE_TABLE, "$COL_ID = ?", arrayOf(id.toString()))
                    }
                }
                db.setTransactionSuccessful()
                ok = true
            }
        } finally {
            db.endTransaction()
        }
        return ok
    }

    private fun TSpaceItem.toTSpaceValues(keepStagedAt: Boolean = false) =
        ContentValues().apply {
            put(COL_KIND, snapshot.kind.name)
            put(COL_NAME, snapshot.name)
            put(COL_PHONE, snapshot.phone)
            put(COL_PAYLOAD, snapshot.toJson())
            put(COL_FINGERPRINT, TSpaceLogic.fingerprint(snapshot))
            if (!keepStagedAt) put(COL_STAGED_AT, stagedAt)
        }

    private fun Cursor.toTSpaceItem(): TSpaceItem? {
        val snapshot = ContactSnapshot.fromJson(optString(COL_PAYLOAD)) ?: return null
        return TSpaceItem(
            id = getLong(getColumnIndexOrThrow(COL_ID)),
            snapshot = snapshot,
            stagedAt = optLong(COL_STAGED_AT)
        )
    }

    /** Rewrites category names inside staged snapshots (rename/delete). */
    private fun updateTSpaceCategories(
        db: SQLiteDatabase,
        transform: (List<String>) -> List<String>
    ) {
        val updates = ArrayList<Pair<Long, ContactSnapshot>>()
        db.query(
            TSPACE_TABLE, arrayOf(COL_ID, COL_PAYLOAD), null, null, null, null, null
        ).use { c ->
            while (c.moveToNext()) {
                val snapshot = ContactSnapshot.fromJson(c.getString(1).orEmpty())
                    ?: continue
                val next = transform(snapshot.tags)
                if (next != snapshot.tags) {
                    updates.add(c.getLong(0) to snapshot.copy(tags = next))
                }
            }
        }
        for ((id, snapshot) in updates) {
            db.update(
                TSPACE_TABLE,
                TSpaceItem(id = id, snapshot = snapshot).toTSpaceValues(
                    keepStagedAt = true
                ),
                "$COL_ID = ?",
                arrayOf(id.toString())
            )
        }
    }

    // ---- LifeLimit -------------------------------------------------------

    fun lifeLimits(): List<LifeLimit> {
        val out = ArrayList<LifeLimit>()
        readableDatabase.query(
            LIFE_TABLE, null, null, null, null, null, "$COL_DUE_AT ASC"
        ).use { c -> while (c.moveToNext()) out.add(c.toLifeLimit()) }
        return out
    }

    fun lifeLimit(id: Long): LifeLimit? {
        readableDatabase.query(
            LIFE_TABLE, null, "$COL_ID = ?", arrayOf(id.toString()), null, null, null
        ).use { c -> return if (c.moveToFirst()) c.toLifeLimit() else null }
    }

    fun lifeLimitForExtra(extraId: Long): LifeLimit? =
        lifeLimits().firstOrNull { it.kind == ContactKind.EXTRA && it.extraId == extraId }

    fun lifeLimitForRaw(rawContactId: Long): LifeLimit? =
        lifeLimits().firstOrNull {
            it.kind == ContactKind.PHONEBOOK && it.rawContactId == rawContactId
        }

    /** Inserts or replaces the one active LifeLimit for a contact. */
    fun upsertLifeLimit(limit: LifeLimit): Long {
        val db = writableDatabase
        var id = -1L
        db.beginTransaction()
        try {
            when (limit.kind) {
                ContactKind.EXTRA -> db.delete(
                    LIFE_TABLE,
                    "$COL_KIND = ? AND $COL_EXTRA_ID = ?",
                    arrayOf(limit.kind.name, limit.extraId.toString())
                )
                ContactKind.PHONEBOOK -> db.delete(
                    LIFE_TABLE,
                    "$COL_KIND = ? AND $COL_RAW_CONTACT_ID = ?",
                    arrayOf(limit.kind.name, limit.rawContactId.toString())
                )
            }
            id = insertLifeLimitInternal(db, limit)
            if (id != -1L) db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return id
    }

    private fun insertLifeLimitInternal(db: SQLiteDatabase, limit: LifeLimit): Long =
        db.insert(LIFE_TABLE, null, ContentValues().apply {
            put(COL_KIND, limit.kind.name)
            put(COL_EXTRA_ID, limit.extraId)
            put(COL_RAW_CONTACT_ID, limit.rawContactId)
            put(COL_CONTACT_ID, limit.contactId)
            put(COL_LOOKUP_KEY, limit.lookupKey)
            put(COL_NAME, limit.name)
            put(COL_PHONE, limit.phone)
            put(COL_ACCOUNT_TYPE, limit.accountType)
            put(COL_ACCOUNT_NAME, limit.accountName)
            put(COL_STORAGE_KEY, limit.storageKey)
            put(COL_STORAGE_LABEL, limit.storageLabel)
            put(COL_DUE_AT, limit.dueAt)
            put(COL_CREATED, limit.createdAt)
        })

    fun updateLifeLimitDue(id: Long, dueAt: Long): Boolean {
        val values = ContentValues().apply { put(COL_DUE_AT, dueAt) }
        return writableDatabase.update(
            LIFE_TABLE, values, "$COL_ID = ?", arrayOf(id.toString())
        ) > 0
    }

    fun deleteLifeLimit(id: Long): Boolean =
        writableDatabase.delete(LIFE_TABLE, "$COL_ID = ?", arrayOf(id.toString())) > 0

    fun deleteLifeLimitForExtra(extraId: Long): Boolean =
        writableDatabase.delete(
            LIFE_TABLE,
            "$COL_KIND = ? AND $COL_EXTRA_ID = ?",
            arrayOf(ContactKind.EXTRA.name, extraId.toString())
        ) > 0

    fun deleteLifeLimitForRaw(rawContactId: Long): Boolean =
        writableDatabase.delete(
            LIFE_TABLE,
            "$COL_KIND = ? AND $COL_RAW_CONTACT_ID = ?",
            arrayOf(ContactKind.PHONEBOOK.name, rawContactId.toString())
        ) > 0

    private fun Cursor.toLifeLimit(): LifeLimit = LifeLimit(
        id = getLong(getColumnIndexOrThrow(COL_ID)),
        kind = runCatching {
            ContactKind.valueOf(optString(COL_KIND))
        }.getOrDefault(ContactKind.EXTRA),
        extraId = optLong(COL_EXTRA_ID),
        rawContactId = optLong(COL_RAW_CONTACT_ID),
        contactId = optLong(COL_CONTACT_ID),
        lookupKey = optString(COL_LOOKUP_KEY),
        name = optString(COL_NAME),
        phone = optString(COL_PHONE),
        accountType = optString(COL_ACCOUNT_TYPE),
        accountName = optString(COL_ACCOUNT_NAME),
        storageKey = optString(COL_STORAGE_KEY),
        storageLabel = optString(COL_STORAGE_LABEL),
        dueAt = optLong(COL_DUE_AT),
        createdAt = optLong(COL_CREATED)
    )

    // ---- tags / shared categories --------------------------------------

    /**
     * One shared category list for Extra and Phonebook. Master rows keep their
     * spelling first; assignment-only names (for example from an older import)
     * are included too so the picker never hides a category already in use.
     */
    private fun masterTags(db: SQLiteDatabase = readableDatabase): List<String> {
        val master = ArrayList<String>()
        db.query(
            TAGS_TABLE, arrayOf(COL_TAG_NAME), null, null, null, null,
            "$COL_TAG_NAME COLLATE NOCASE ASC"
        ).use { c ->
            while (c.moveToNext()) master.add(c.getString(0))
        }
        return master
    }

    fun allTags(): List<String> {
        val master = masterTags()
        val assigned = ArrayList<String>()
        readableDatabase.query(
            TABLE, arrayOf(COL_TAGS), null, null, null, null, null
        ).use { c ->
            while (c.moveToNext()) assigned.addAll(Tags.parse(c.getString(0)))
        }
        assigned.addAll(phonebookCategories().values.flatten())
        // Categories that currently exist only on staged T-Space copies are
        // part of the shared list too, so the picker/export never hide them.
        assigned.addAll(tSpaceItems().flatMap { it.snapshot.tags })
        return Tags.sharedList(master, assigned)
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    /**
     * Adds a category and returns its canonical shared spelling.
     * Case-insensitive: if "Family" already exists, adding "family" returns
     * "Family" instead of creating a second, twin category.
     */
    fun addTag(name: String): String {
        val canonical = Tags.canonical(name, allTags())
        if (canonical.isEmpty()) return ""
        addTagInternal(writableDatabase, canonical)
        return canonical
    }

    private fun addTagInternal(db: SQLiteDatabase, name: String): String {
        val clean = Tags.clean(name)
        if (clean.isEmpty()) return ""
        val canonical = Tags.canonical(clean, masterTags(db))
        val values = ContentValues().apply { put(COL_TAG_NAME, canonical) }
        db.insertWithOnConflict(
            TAGS_TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE
        )
        return canonical
    }

    /** App-local Phonebook categories, grouped by rawContactId. */
    fun phonebookCategories(): Map<Long, List<String>> {
        val out = LinkedHashMap<Long, MutableList<String>>()
        readableDatabase.query(
            PHONEBOOK_CATEGORIES_TABLE,
            arrayOf(COL_RAW_CONTACT_ID, COL_CATEGORY),
            null, null, null, null,
            "$COL_RAW_CONTACT_ID ASC, $COL_CATEGORY COLLATE NOCASE ASC"
        ).use { c ->
            while (c.moveToNext()) {
                val rawId = c.getLong(0)
                val category = Tags.clean(c.getString(1).orEmpty())
                if (rawId > 0L && category.isNotEmpty()) {
                    out.getOrPut(rawId) { ArrayList() }.add(category)
                }
            }
        }
        return out.mapValues { (_, categories) -> Tags.sharedList(categories) }
    }

    fun categoriesForRaw(rawContactId: Long): List<String> =
        if (rawContactId <= 0L) emptyList()
        else phonebookCategories()[rawContactId].orEmpty()

    /**
     * Replaces categories for one Phonebook raw contact. Names are canonicalised
     * against the shared list and added to it, so Phone/SIM/Gmail copies use
     * exactly the same categories as Extra contacts.
     */
    fun setPhonebookCategories(rawContactId: Long, categories: List<String>) {
        if (rawContactId <= 0L) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Master-list canonicalisation is enough here and avoids scanning
            // every contact during bulk import/transfer.
            val master = masterTags(db)
            val canonical = Tags.sharedList(
                categories.map { Tags.canonical(it, master) }
            )
            canonical.forEach { addTagInternal(db, it) }
            db.delete(
                PHONEBOOK_CATEGORIES_TABLE,
                "$COL_RAW_CONTACT_ID = ?",
                arrayOf(rawContactId.toString())
            )
            for (category in canonical) {
                val values = ContentValues().apply {
                    put(COL_RAW_CONTACT_ID, rawContactId)
                    put(COL_CATEGORY, category)
                }
                db.insertWithOnConflict(
                    PHONEBOOK_CATEGORIES_TABLE, null, values,
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Merges categories into a Phonebook raw contact without removing others. */
    fun addPhonebookCategories(rawContactId: Long, categories: List<String>) {
        if (rawContactId <= 0L || categories.isEmpty()) return
        setPhonebookCategories(
            rawContactId,
            Tags.sharedList(categoriesForRaw(rawContactId), categories)
        )
    }

    fun deletePhonebookCategories(rawContactId: Long) {
        if (rawContactId <= 0L) return
        writableDatabase.delete(
            PHONEBOOK_CATEGORIES_TABLE,
            "$COL_RAW_CONTACT_ID = ?",
            arrayOf(rawContactId.toString())
        )
    }

    /**
     * Renames a category everywhere: shared list, Extra contacts and Phonebook
     * assignments (matched case-insensitively). Returns false when the new
     * name is blank, already exists as a different category, or old is absent.
     */
    fun renameTag(oldName: String, newName: String): Boolean {
        val cleanNew = Tags.clean(newName)
        if (cleanNew.isEmpty()) return false
        val existing = allTags()
        if (existing.none { Tags.same(it, oldName) }) return false
        if (existing.any { Tags.same(it, cleanNew) && !Tags.same(it, oldName) }) return false
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TAGS_TABLE, "$COL_TAG_NAME = ? COLLATE NOCASE", arrayOf(oldName))
            addTagInternal(db, cleanNew)

            val extraUpdates = ArrayList<Pair<Long, String>>()
            db.query(TABLE, arrayOf(COL_ID, COL_TAGS), null, null, null, null, null).use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val tags = Tags.parse(c.getString(1))
                    if (tags.any { Tags.same(it, oldName) }) {
                        val updated = tags.map { if (Tags.same(it, oldName)) cleanNew else it }
                        extraUpdates.add(id to Tags.join(updated))
                    }
                }
            }
            for ((id, joined) in extraUpdates) {
                val v = ContentValues().apply { put(COL_TAGS, joined) }
                db.update(TABLE, v, "$COL_ID = ?", arrayOf(id.toString()))
            }

            // Avoid a primary-key clash if a raw contact somehow has both
            // spellings, then rename the remaining assignments.
            db.execSQL(
                "DELETE FROM $PHONEBOOK_CATEGORIES_TABLE " +
                    "WHERE $COL_CATEGORY = ? COLLATE NOCASE AND $COL_RAW_CONTACT_ID IN " +
                    "(SELECT $COL_RAW_CONTACT_ID FROM $PHONEBOOK_CATEGORIES_TABLE " +
                    "WHERE $COL_CATEGORY = ? COLLATE NOCASE)",
                arrayOf(oldName, cleanNew)
            )
            val phonebookValues = ContentValues().apply { put(COL_CATEGORY, cleanNew) }
            db.update(
                PHONEBOOK_CATEGORIES_TABLE,
                phonebookValues,
                "$COL_CATEGORY = ? COLLATE NOCASE",
                arrayOf(oldName)
            )
            updateTSpaceCategories(db) { tags ->
                Tags.sharedList(
                    tags.map { if (Tags.same(it, oldName)) cleanNew else it }
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return true
    }

    /** Removes a category from the shared list and every Extra/Phonebook contact. */
    fun deleteTag(name: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TAGS_TABLE, "$COL_TAG_NAME = ? COLLATE NOCASE", arrayOf(name))
            db.delete(
                PHONEBOOK_CATEGORIES_TABLE,
                "$COL_CATEGORY = ? COLLATE NOCASE",
                arrayOf(name)
            )
            val updates = ArrayList<Pair<Long, String>>()
            db.query(TABLE, arrayOf(COL_ID, COL_TAGS), null, null, null, null, null).use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val tags = Tags.parse(c.getString(1))
                    if (tags.any { Tags.same(it, name) }) {
                        updates.add(id to Tags.join(tags.filterNot { Tags.same(it, name) }))
                    }
                }
            }
            for ((id, joined) in updates) {
                val v = ContentValues().apply { put(COL_TAGS, joined) }
                db.update(TABLE, v, "$COL_ID = ?", arrayOf(id.toString()))
            }
            updateTSpaceCategories(db) { tags ->
                tags.filterNot { Tags.same(it, name) }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Removes duplicate rows (same full normalised number). Because [all]
     * returns pinned rows first, the surviving copy is a pinned one when
     * available, otherwise the first saved.
     */
    fun mergeDuplicates(): Int {
        val seen = HashMap<String, Long>()
        val toDelete = ArrayList<Long>()
        for (c in all()) {
            val key = PhoneUtils.matchKey(c.phone)
            if (key.isEmpty()) continue
            if (seen.containsKey(key)) toDelete.add(c.id) else seen[key] = c.id
        }
        val autoDeleteAt = TrashMath.autoDeleteAt(System.currentTimeMillis())
        var moved = 0
        for (id in toDelete) {
            val contact = get(id) ?: continue
            if (moveExtraToTrash(contact, autoDeleteAt, "Duplicate merge") != -1L) moved++
        }
        return moved
    }

    private fun ExtraContact.toValues() = ContentValues().apply {
        put(COL_NAME, name)
        put(COL_PHONE, phone)
        put(COL_TAGS, Tags.join(tags))
        put(COL_NOTES, notes)
        put(COL_PINNED, if (pinned) 1 else 0)
        put(COL_CREATED, createdAt)
        put(COL_EMAIL, email.trim())
        put(COL_EXTRA_PHONES, extraPhones.map { PhoneUtils.normalize(it) }
            .filter { it.isNotEmpty() }.distinct().joinToString(","))
        put(COL_BIRTHDAY, birthday.trim())
    }

    companion object {
        private const val DB_NAME = "extra_contacts.db"
        private const val DB_VERSION = 4
        private const val TABLE = "extra_contacts"
        private const val TAGS_TABLE = "tags"
        private const val TRASH_TABLE = "trash"
        private const val TSPACE_TABLE = "t_space"
        private const val LIFE_TABLE = "life_limits"
        private const val PHONEBOOK_CATEGORIES_TABLE = "phonebook_categories"
        private const val COL_ID = "_id"
        private const val COL_NAME = "name"
        private const val COL_PHONE = "phone"
        private const val COL_TAGS = "tags"
        private const val COL_NOTES = "notes"
        private const val COL_PINNED = "pinned"
        private const val COL_CREATED = "created_at"
        private const val COL_EMAIL = "email"
        private const val COL_EXTRA_PHONES = "extra_phones"
        private const val COL_BIRTHDAY = "birthday"
        private const val COL_TAG_NAME = "name"
        private const val COL_KIND = "kind"
        private const val COL_PAYLOAD = "payload"
        private const val COL_DELETED_AT = "deleted_at"
        private const val COL_AUTO_DELETE_AT = "auto_delete_at"
        private const val COL_WARNING_MASK = "warning_mask"
        private const val COL_REASON = "reason"
        private const val COL_EXTRA_ID = "extra_id"
        private const val COL_RAW_CONTACT_ID = "raw_contact_id"
        private const val COL_CONTACT_ID = "contact_id"
        private const val COL_LOOKUP_KEY = "lookup_key"
        private const val COL_ACCOUNT_TYPE = "account_type"
        private const val COL_ACCOUNT_NAME = "account_name"
        private const val COL_STORAGE_KEY = "storage_key"
        private const val COL_STORAGE_LABEL = "storage_label"
        private const val COL_DUE_AT = "due_at"
        private const val COL_CATEGORY = "category"
        private const val COL_FINGERPRINT = "fingerprint"
        private const val COL_STAGED_AT = "staged_at"
    }
}
