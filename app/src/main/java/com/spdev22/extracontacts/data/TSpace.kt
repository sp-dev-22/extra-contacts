package com.spdev22.extracontacts.data

import com.spdev22.extracontacts.util.DuplicateDetector
import com.spdev22.extracontacts.util.PhoneUtils

/**
 * One contact staged in Labs > T-Space (Temporary Space).
 *
 * T-Space is a staging/copy area: saving a contact here never changes or
 * removes the original Extra/Phonebook contact, and staged items are never
 * auto-deleted. The full [ContactSnapshot] is kept so categories, extra
 * numbers, email, notes, birthday, organization, website and any LifeLimit
 * time survive staging, export and a later Copy/Move out.
 */
/** What has happened to a staged copy's original contact, if it has one. */
enum class TSpaceOriginalState {
    /** Original untouched (or no original known). */
    NONE,

    /** Original was deleted from T-Space (it went to Trash, recoverable). */
    DELETED,

    /** Original was overwritten in place by the staged copy. */
    REPLACED
}

data class TSpaceItem(
    val id: Long = 0L,
    val snapshot: ContactSnapshot,
    val stagedAt: Long = System.currentTimeMillis(),
    /** Which named T-Space this staged copy belongs to. */
    val spaceId: Long = TSpaceLogic.DEFAULT_SPACE_ID,
    /**
     * When this staged copy was last secured outside T-Space (exported to a
     * backup file or copied out to a storage); 0 = never. "Delete original"
     * is enabled only once this is set, so the data exists somewhere else
     * before the original is removed. Editing the staged copy resets it:
     * the edited data has not been saved out yet.
     */
    val securedAt: Long = 0L,
    /** Delete/Replace-original outcome for this staged copy. */
    val originalState: TSpaceOriginalState = TSpaceOriginalState.NONE
) {
    val kind: ContactKind get() = snapshot.kind

    /** Where this staged copy came from, e.g. "Extra", "Phone", "Import". */
    val sourceLabel: String get() = snapshot.storageLabel

    /** True once the staged data has been exported or copied out. */
    val isSecured: Boolean get() = securedAt > 0L
}

/** One named T-Space (e.g. "Main", "Old files", "To check"). */
data class TSpaceSpace(
    val id: Long = 0L,
    val name: String,
    val itemCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/** Pure T-Space logic: spaces, exact-duplicate staging, duplicate groups, merge, edit. */
object TSpaceLogic {

    /** Storage key/label used for contacts imported from a file into T-Space. */
    const val IMPORT_STORAGE_KEY: String = "import"
    const val IMPORT_STORAGE_LABEL: String = "Import"

    /** Row id of the default space created by the DB v5 migration. */
    const val DEFAULT_SPACE_ID: Long = 1L
    const val DEFAULT_SPACE_NAME: String = "Main"
    const val MAX_SPACE_NAME_LENGTH: Int = 40

    /** Cleaned space name: trimmed, single-spaced, length-capped. */
    fun cleanSpaceName(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").take(MAX_SPACE_NAME_LENGTH).trim()

    /**
     * Error for a proposed space name, or null when it is usable. Names are
     * case-insensitively unique; [excludeSpaceId] is the space being renamed
     * (keeping its own name, even with different casing, is allowed).
     */
    fun spaceNameError(
        name: String,
        existing: List<TSpaceSpace>,
        excludeSpaceId: Long = 0L
    ): String? {
        val clean = cleanSpaceName(name)
        if (clean.isEmpty()) return "Enter a space name"
        val clash = existing.firstOrNull {
            it.id != excludeSpaceId && it.name.equals(clean, ignoreCase = true)
        }
        return if (clash != null) "\"${clash.name}\" already exists" else null
    }

    /**
     * Builds the edited snapshot for a staged copy. Only the staged copy
     * changes: kind, source storage and original row ids are preserved for
     * provenance, but nothing here writes back to the original contact.
     * Phones/emails/categories are cleaned and de-duplicated; blank entries
     * are dropped. Name falls back to the first phone when left blank.
     */
    fun editedSnapshot(
        original: ContactSnapshot,
        name: String,
        phones: List<String>,
        emails: List<String>,
        tags: List<String>,
        notes: String,
        birthday: String,
        organization: String,
        website: String,
        pinned: Boolean,
        lifeLimitAt: Long
    ): ContactSnapshot {
        val cleanPhones = phones
            .map { PhoneUtils.normalize(it) }
            .filter { it.isNotEmpty() }
            .distinctBy { PhoneUtils.matchKey(it) }
        val cleanEmails = emails
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        return original.copy(
            name = name.trim().ifBlank { cleanPhones.firstOrNull().orEmpty() },
            phones = cleanPhones,
            emails = cleanEmails,
            tags = Tags.sharedList(tags),
            notes = notes.trim(),
            birthday = birthday.trim(),
            pinned = pinned,
            organization = organization.trim(),
            website = website.trim(),
            lifeLimitAt = lifeLimitAt.coerceAtLeast(0L)
        )
    }

    /**
     * Another staged item in the same space whose content is now an exact
     * duplicate of [snapshot] (e.g. after an edit), or null. Callers warn
     * and keep both; nothing is silently deleted.
     */
    fun exactDuplicateOf(
        snapshot: ContactSnapshot,
        others: List<TSpaceItem>,
        excludeItemId: Long = 0L
    ): TSpaceItem? {
        val print = fingerprint(snapshot)
        return others.firstOrNull {
            it.id != excludeItemId && fingerprint(it.snapshot) == print
        }
    }

    /**
     * Splits staged [items] being copied/moved into another space into those
     * that can go and a count skipped because an exact duplicate is already
     * in the destination space (or repeated within the selection). The same
     * contact may still live in different spaces; dedupe is per-space.
     */
    fun partitionTransfer(
        destinationFingerprints: Set<String>,
        items: List<TSpaceItem>
    ): Pair<List<TSpaceItem>, Int> {
        val seen = destinationFingerprints.toMutableSet()
        val movable = ArrayList<TSpaceItem>()
        var skipped = 0
        for (item in items) {
            val print = fingerprint(item.snapshot)
            if (print in seen) {
                skipped++
            } else {
                seen.add(print)
                movable.add(item)
            }
        }
        return movable to skipped
    }

    /**
     * Identity of the *content* of a snapshot, ignoring row ids, staging
     * time and which storage it came from. Two snapshots with the same
     * fingerprint are exact duplicates: staging the second one again would
     * add nothing. Contacts that merely share a name or a number but differ
     * in any kept field (extra numbers, email, categories, notes, birthday,
     * organization, website, pinned, LifeLimit) have different fingerprints
     * and are always kept.
     */
    fun fingerprint(snapshot: ContactSnapshot): String {
        val phones = snapshot.phones
            .map { PhoneUtils.matchKey(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        val emails = snapshot.emails
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        val tags = snapshot.tags
            .map { Tags.clean(it).lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        return listOf(
            DuplicateDetector.normalizeName(snapshot.name),
            phones.joinToString(","),
            emails.joinToString(","),
            tags.joinToString(","),
            snapshot.notes.trim(),
            snapshot.birthday.trim(),
            snapshot.organization.trim().lowercase(),
            snapshot.website.trim().lowercase(),
            if (snapshot.pinned) "1" else "0",
            snapshot.lifeLimitAt.toString()
        ).joinToString("|")
    }

    /**
     * Splits [incoming] into the snapshots that are new and a count of exact
     * duplicates skipped, against [existingFingerprints] and within the
     * batch itself. Used when staging from Extra/Phonebook so tapping
     * "Save to T-Space" twice does not pile up identical copies.
     */
    fun partitionNew(
        existingFingerprints: Set<String>,
        incoming: List<ContactSnapshot>
    ): Pair<List<ContactSnapshot>, Int> {
        val seen = existingFingerprints.toMutableSet()
        val fresh = ArrayList<ContactSnapshot>()
        var skipped = 0
        for (snapshot in incoming) {
            val print = fingerprint(snapshot)
            if (print in seen) {
                skipped++
            } else {
                seen.add(print)
                fresh.add(snapshot)
            }
        }
        return fresh to skipped
    }

    /**
     * Likely-duplicate groups inside T-Space. By number: items sharing any
     * normalised phone number are unioned (so A-B and B-C land in one group).
     * By name: the same similar-name logic as the Extra/Phonebook tabs.
     */
    fun duplicateGroups(
        items: List<TSpaceItem>,
        byName: Boolean
    ): List<List<TSpaceItem>> {
        if (items.size < 2) return emptyList()
        if (byName) {
            return DuplicateDetector.groupByNameSimilarity(items) { it.snapshot.name }
        }
        val parent = IntArray(items.size) { it }
        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) root = parent[root]
            var current = x
            while (parent[current] != root) {
                val next = parent[current]
                parent[current] = root
                current = next
            }
            return root
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }
        val firstByNumber = HashMap<String, Int>()
        items.forEachIndexed { index, item ->
            for (phone in item.snapshot.phones) {
                val key = PhoneUtils.matchKey(phone)
                if (key.isBlank()) continue
                val first = firstByNumber[key]
                if (first == null) firstByNumber[key] = index else union(first, index)
            }
        }
        return items.indices
            .groupBy { find(it) }
            .values
            .filter { it.size > 1 }
            .map { indexes -> indexes.map { items[it] } }
            .sortedByDescending { it.size }
    }

    /** Most complete item of a group: more fields wins, earliest staged breaks ties. */
    fun chooseKeeper(group: List<TSpaceItem>): TSpaceItem =
        group.sortedWith(
            compareByDescending<TSpaceItem> { completeness(it.snapshot) }
                .thenBy { it.stagedAt }
                .thenBy { it.id }
        ).first()

    private fun completeness(snapshot: ContactSnapshot): Int =
        snapshot.phones.size * 4 + snapshot.emails.size * 3 +
            snapshot.tags.size * 2 +
            (if (snapshot.notes.isNotBlank()) 2 else 0) +
            (if (snapshot.birthday.isNotBlank()) 1 else 0) +
            (if (snapshot.organization.isNotBlank()) 1 else 0) +
            (if (snapshot.website.isNotBlank()) 1 else 0)

    /**
     * Merges a duplicate group into one snapshot without losing fields:
     * phones/emails/categories are unioned, distinct notes are kept (one per
     * line), birthday/organization/website take the keeper's or the first
     * non-blank value, pinned is OR-ed, and the earliest positive LifeLimit
     * is kept so no reminder is silently dropped. Original row ids are
     * cleared: the merged keeper is a staged copy, not the original contact.
     */
    fun mergedSnapshot(group: List<TSpaceItem>): ContactSnapshot {
        require(group.isNotEmpty()) { "Cannot merge an empty T-Space group" }
        val keeper = chooseKeeper(group)
        val base = keeper.snapshot
        val snapshots = group.map { it.snapshot }
        val phones = snapshots
            .flatMap { it.phones }
            .map { PhoneUtils.normalize(it) }
            .filter { it.isNotEmpty() }
            .distinctBy { PhoneUtils.matchKey(it) }
        val emails = snapshots
            .flatMap { it.emails }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        val notes = snapshots.map { it.notes.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("\n")
        val lifeLimits = snapshots.map { it.lifeLimitAt }.filter { it > 0L }
        return base.copy(
            name = base.name.ifBlank {
                snapshots.firstOrNull { it.name.isNotBlank() }?.name.orEmpty()
            },
            phones = if (phones.isEmpty()) base.phones else phones,
            emails = emails,
            tags = Tags.sharedList(snapshots.flatMap { it.tags }),
            notes = notes,
            birthday = base.birthday.ifBlank {
                snapshots.firstOrNull { it.birthday.isNotBlank() }?.birthday.orEmpty()
            },
            pinned = snapshots.any { it.pinned },
            createdAt = snapshots.minOf { it.createdAt },
            extraId = 0L,
            rawContactId = 0L,
            contactId = 0L,
            lookupKey = "",
            organization = base.organization.ifBlank {
                snapshots.firstOrNull { it.organization.isNotBlank() }?.organization.orEmpty()
            },
            website = base.website.ifBlank {
                snapshots.firstOrNull { it.website.isNotBlank() }?.website.orEmpty()
            },
            lifeLimitAt = lifeLimits.minOrNull() ?: 0L
        )
    }

    /**
     * True when the staged copy knows its original contact (Extra row id or
     * Phonebook rawContactId from staging provenance). Imported and merged
     * copies have no original.
     */
    fun hasOriginal(item: TSpaceItem): Boolean = when (item.snapshot.kind) {
        ContactKind.EXTRA -> item.snapshot.extraId > 0L
        ContactKind.PHONEBOOK -> item.snapshot.rawContactId > 0L
    }

    /**
     * "Delete original" gating: allowed only for a known original that has
     * not already been deleted, and only after the staged data has been
     * secured outside T-Space (exported to a file or copied out), so the
     * contact exists somewhere else first.
     */
    fun canDeleteOriginal(item: TSpaceItem): Boolean =
        hasOriginal(item) && item.isSecured &&
            item.originalState != TSpaceOriginalState.DELETED

    /** Short reason "Delete original" is disabled, or null when it is not. */
    fun deleteOriginalBlockReason(item: TSpaceItem): String? = when {
        !hasOriginal(item) -> "No original"
        item.originalState == TSpaceOriginalState.DELETED -> "Original deleted"
        !item.isSecured -> "Save or copy out first"
        else -> null
    }

    /**
     * "Replace original" gating: a known original that still exists. The
     * current original is snapshotted to Trash first, so no secured export
     * is required before overwriting it with the staged copy.
     */
    fun canReplaceOriginal(item: TSpaceItem): Boolean =
        hasOriginal(item) &&
            item.originalState != TSpaceOriginalState.DELETED

    /** Short reason "Replace original" is disabled, or null when it is not. */
    fun replaceOriginalBlockReason(item: TSpaceItem): String? = when {
        !hasOriginal(item) -> "No original"
        item.originalState == TSpaceOriginalState.DELETED -> "Original deleted"
        else -> null
    }

    /** True when [snapshot] matches a T-Space search query. */
    fun matchesQuery(snapshot: ContactSnapshot, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        val fields = listOf(
            snapshot.name,
            snapshot.phones.joinToString(" "),
            snapshot.emails.joinToString(" "),
            snapshot.tags.joinToString(" "),
            snapshot.notes,
            snapshot.organization,
            snapshot.storageLabel,
            snapshot.kind.label
        )
        return fields.any { it.lowercase().contains(q) }
    }
}
