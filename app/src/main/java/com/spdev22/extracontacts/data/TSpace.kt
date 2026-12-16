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
data class TSpaceItem(
    val id: Long = 0L,
    val snapshot: ContactSnapshot,
    val stagedAt: Long = System.currentTimeMillis()
) {
    val kind: ContactKind get() = snapshot.kind

    /** Where this staged copy came from, e.g. "Extra", "Phone", "Import". */
    val sourceLabel: String get() = snapshot.storageLabel
}

/** Pure T-Space logic: exact-duplicate staging, duplicate groups, merge. */
object TSpaceLogic {

    /** Storage key/label used for contacts imported from a file into T-Space. */
    const val IMPORT_STORAGE_KEY: String = "import"
    const val IMPORT_STORAGE_LABEL: String = "Import"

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
