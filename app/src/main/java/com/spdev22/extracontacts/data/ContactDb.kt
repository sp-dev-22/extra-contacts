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
 * DB_VERSION 1: the complete schema (categories/tags, email, extra
 * numbers and birthday included from the start). Future upgrades must be
 * in-place ALTER TABLEs — data is never dropped.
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
        db.execSQL("CREATE TABLE IF NOT EXISTS $TAGS_TABLE ($COL_TAG_NAME TEXT PRIMARY KEY)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // No migrations yet (DB_VERSION 1). Future upgrades: in-place
        // ALTER TABLEs only, never drop user data.
        db.execSQL("CREATE TABLE IF NOT EXISTS $TAGS_TABLE ($COL_TAG_NAME TEXT PRIMARY KEY)")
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

    /** Columns added in v3 may be absent on a database mid-upgrade; read safe. */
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

    // ---- tags ------------------------------------------------------------

    fun allTags(): List<String> {
        val out = ArrayList<String>()
        readableDatabase.query(
            TAGS_TABLE, arrayOf(COL_TAG_NAME), null, null, null, null,
            "$COL_TAG_NAME COLLATE NOCASE ASC"
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    /**
     * Adds a tag. Case-insensitive: if "family" already exists, adding
     * "Family" does nothing instead of creating a second, twin tag.
     */
    fun addTag(name: String) {
        val clean = Tags.clean(name)
        if (clean.isEmpty()) return
        if (allTags().any { Tags.same(it, clean) }) return
        val values = ContentValues().apply { put(COL_TAG_NAME, clean) }
        writableDatabase.insertWithOnConflict(
            TAGS_TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    /**
     * Renames a tag everywhere: the master list and every contact carrying it
     * (matched case-insensitively). Returns false when the new name is blank,
     * already exists as a different tag, or the old tag does not exist.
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
            val values = ContentValues().apply { put(COL_TAG_NAME, cleanNew) }
            db.insertWithOnConflict(
                TAGS_TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE
            )
            db.query(TABLE, arrayOf(COL_ID, COL_TAGS), null, null, null, null, null).use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val tags = Tags.parse(c.getString(1))
                    if (tags.any { Tags.same(it, oldName) }) {
                        val updated = tags.map { if (Tags.same(it, oldName)) cleanNew else it }
                        val v = ContentValues().apply { put(COL_TAGS, Tags.join(updated)) }
                        db.update(TABLE, v, "$COL_ID = ?", arrayOf(id.toString()))
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return true
    }

    /** Removes a tag from the master list and from every contact carrying it. */
    fun deleteTag(name: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TAGS_TABLE, "$COL_TAG_NAME = ? COLLATE NOCASE", arrayOf(name))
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
        toDelete.forEach { delete(it) }
        return toDelete.size
    }

    private fun ExtraContact.toValues() = ContentValues().apply {
        put(COL_NAME, name)
        put(COL_PHONE, phone)
        // The old single-value "category" column is retired but still NOT NULL
        // in existing databases, so keep writing an empty placeholder. It
        // cannot be dropped: DROP COLUMN needs SQLite 3.35+ (Android 12+),
        // while minSdk is 26.
        put(COL_CATEGORY, "")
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
        private const val DB_VERSION = 1
        private const val TABLE = "extra_contacts"
        private const val TAGS_TABLE = "tags"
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
    }
}
