package com.spdev22.extracontacts

import com.spdev22.extracontacts.data.ContactKind
import com.spdev22.extracontacts.data.ContactSnapshot
import com.spdev22.extracontacts.data.TSpaceItem
import com.spdev22.extracontacts.data.TSpaceLogic
import com.spdev22.extracontacts.data.TSpaceOriginalState
import com.spdev22.extracontacts.data.TSpaceSpace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TSpaceTest {

    private fun snapshot(
        name: String = "Rahul Kumar",
        phones: List<String> = listOf("+919876543210"),
        emails: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        notes: String = "",
        birthday: String = "",
        organization: String = "",
        website: String = "",
        pinned: Boolean = false,
        lifeLimitAt: Long = 0L,
        kind: ContactKind = ContactKind.EXTRA,
        storageKey: String = "extra",
        storageLabel: String = "Extra",
        extraId: Long = 0L,
        rawContactId: Long = 0L,
        createdAt: Long = 1_000L
    ) = ContactSnapshot(
        kind = kind,
        name = name,
        phones = phones,
        emails = emails,
        tags = tags,
        notes = notes,
        birthday = birthday,
        pinned = pinned,
        createdAt = createdAt,
        storageKey = storageKey,
        storageLabel = storageLabel,
        extraId = extraId,
        rawContactId = rawContactId,
        organization = organization,
        website = website,
        lifeLimitAt = lifeLimitAt
    )

    private fun item(
        id: Long,
        snapshot: ContactSnapshot,
        stagedAt: Long = id,
        spaceId: Long = 1L,
        securedAt: Long = 0L,
        originalState: TSpaceOriginalState = TSpaceOriginalState.NONE
    ) = TSpaceItem(
        id = id,
        snapshot = snapshot,
        stagedAt = stagedAt,
        spaceId = spaceId,
        securedAt = securedAt,
        originalState = originalState
    )

    @Test
    fun `fingerprint ignores ids source and number format`() {
        val fromExtra = snapshot(extraId = 7L)
        val fromPhone = snapshot(
            phones = listOf("098765 43210"),
            kind = ContactKind.PHONEBOOK,
            storageKey = "account::",
            storageLabel = "Phone",
            rawContactId = 42L,
            createdAt = 9_999L
        )
        assertEquals(
            TSpaceLogic.fingerprint(fromExtra),
            TSpaceLogic.fingerprint(fromPhone)
        )
    }

    @Test
    fun `fingerprint keeps genuinely different contacts with same name and number`() {
        val base = snapshot()
        assertFalse(
            TSpaceLogic.fingerprint(base) ==
                TSpaceLogic.fingerprint(snapshot(notes = "College friend"))
        )
        assertFalse(
            TSpaceLogic.fingerprint(base) ==
                TSpaceLogic.fingerprint(snapshot(emails = listOf("rahul@example.com")))
        )
        assertFalse(
            TSpaceLogic.fingerprint(base) ==
                TSpaceLogic.fingerprint(snapshot(tags = listOf("Family")))
        )
        assertFalse(
            TSpaceLogic.fingerprint(base) ==
                TSpaceLogic.fingerprint(snapshot(lifeLimitAt = 123_456L))
        )
        assertFalse(
            TSpaceLogic.fingerprint(base) ==
                TSpaceLogic.fingerprint(
                    snapshot(phones = listOf("+919876543210", "+919123456780"))
                )
        )
    }

    @Test
    fun `partitionNew skips exact duplicates already staged and inside batch`() {
        val existing = setOf(TSpaceLogic.fingerprint(snapshot()))
        val different = snapshot(name = "Priya", phones = listOf("+919123456780"))
        val (fresh, skipped) = TSpaceLogic.partitionNew(
            existing,
            listOf(snapshot(), different, different.copy(extraId = 99L))
        )
        assertEquals(listOf(different), fresh)
        assertEquals(2, skipped)
    }

    @Test
    fun `duplicate groups by number union through shared extra numbers`() {
        val a = item(1, snapshot(phones = listOf("+919876543210", "+919111111111")))
        val b = item(
            2,
            snapshot(
                name = "Rahul",
                phones = listOf("9111111111", "+919222222222")
            )
        )
        val c = item(
            3,
            snapshot(name = "Someone Else", phones = listOf("+91 92222 22222"))
        )
        val d = item(4, snapshot(name = "Priya", phones = listOf("+919333333333")))
        val groups = TSpaceLogic.duplicateGroups(listOf(a, b, c, d), byName = false)
        assertEquals(1, groups.size)
        assertEquals(setOf(1L, 2L, 3L), groups.first().map { it.id }.toSet())
    }

    @Test
    fun `duplicate groups by similar name`() {
        val a = item(1, snapshot(name = "Rahul", phones = listOf("+919876543210")))
        val b = item(2, snapshot(name = "Rahul Kumar", phones = listOf("+919123456780")))
        val c = item(3, snapshot(name = "Priya Sharma", phones = listOf("+919333333333")))
        val groups = TSpaceLogic.duplicateGroups(listOf(a, b, c), byName = true)
        assertEquals(1, groups.size)
        assertEquals(setOf(1L, 2L), groups.first().map { it.id }.toSet())
    }

    @Test
    fun `merged snapshot unions fields and keeps earliest LifeLimit`() {
        val keeper = item(
            1,
            snapshot(
                phones = listOf("+919876543210"),
                emails = listOf("Rahul@Example.com"),
                tags = listOf("Family"),
                notes = "College",
                lifeLimitAt = 5_000L,
                extraId = 7L,
                createdAt = 2_000L
            )
        )
        val other = item(
            2,
            snapshot(
                name = "Rahul",
                phones = listOf("09876543210", "+919123456780"),
                emails = listOf("rahul@example.com", "work@example.com"),
                tags = listOf("family", "Work"),
                notes = "Office",
                birthday = "12-05",
                organization = "Acme",
                website = "https://example.com",
                pinned = true,
                lifeLimitAt = 3_000L,
                kind = ContactKind.PHONEBOOK,
                storageLabel = "Phone",
                rawContactId = 42L,
                createdAt = 1_000L
            )
        )
        val merged = TSpaceLogic.mergedSnapshot(listOf(keeper, other))
        assertEquals(2, merged.phones.size)
        assertTrue(merged.phones.any { it.endsWith("9876543210") })
        assertTrue(merged.phones.any { it.endsWith("9123456780") })
        assertEquals(2, merged.emails.size)
        assertEquals(setOf("Family", "Work"), merged.tags.toSet())
        assertEquals("College\nOffice", merged.notes)
        assertEquals("12-05", merged.birthday)
        assertEquals("Acme", merged.organization)
        assertEquals("https://example.com", merged.website)
        assertTrue(merged.pinned)
        assertEquals(3_000L, merged.lifeLimitAt)
        assertEquals(1_000L, merged.createdAt)
        // Merged keeper is a staged copy, not either original row.
        assertEquals(0L, merged.extraId)
        assertEquals(0L, merged.rawContactId)
    }

    @Test
    fun `keeper is the most complete staged copy`() {
        val thin = item(1, snapshot(), stagedAt = 1L)
        val rich = item(
            2,
            snapshot(
                emails = listOf("rahul@example.com"),
                tags = listOf("Family"),
                notes = "College"
            ),
            stagedAt = 2L
        )
        assertEquals(2L, TSpaceLogic.chooseKeeper(listOf(thin, rich)).id)
    }

    @Test
    fun `search matches name number category and source`() {
        val staged = snapshot(tags = listOf("Family"), storageLabel = "Phone")
        assertTrue(TSpaceLogic.matchesQuery(staged, "rahul"))
        assertTrue(TSpaceLogic.matchesQuery(staged, "98765"))
        assertTrue(TSpaceLogic.matchesQuery(staged, "family"))
        assertTrue(TSpaceLogic.matchesQuery(staged, "phone"))
        assertTrue(TSpaceLogic.matchesQuery(staged, ""))
        assertFalse(TSpaceLogic.matchesQuery(staged, "priya"))
    }

    @Test
    fun `space names are cleaned and case-insensitively unique`() {
        val spaces = listOf(
            TSpaceSpace(id = 1L, name = "Main", itemCount = 3),
            TSpaceSpace(id = 2L, name = "Old files", itemCount = 0)
        )
        assertEquals("Old files", TSpaceLogic.cleanSpaceName("  Old   files  "))
        assertEquals(
            "Enter a space name",
            TSpaceLogic.spaceNameError("   ", spaces)
        )
        assertEquals(
            "\"Main\" already exists",
            TSpaceLogic.spaceNameError(" main ", spaces)
        )
        assertEquals(
            "\"Old files\" already exists",
            TSpaceLogic.spaceNameError("OLD FILES", spaces, excludeSpaceId = 1L)
        )
        // Renaming a space to its own name (any casing) is allowed.
        assertEquals(null, TSpaceLogic.spaceNameError("MAIN", spaces, excludeSpaceId = 1L))
        assertEquals(null, TSpaceLogic.spaceNameError("To check", spaces))
        assertTrue(
            TSpaceLogic.cleanSpaceName("x".repeat(80)).length <=
                TSpaceLogic.MAX_SPACE_NAME_LENGTH
        )
    }

    @Test
    fun `edited snapshot cleans fields and keeps provenance`() {
        val original = snapshot(
            tags = listOf("Family"),
            notes = "Old note",
            kind = ContactKind.PHONEBOOK,
            storageKey = "account::",
            storageLabel = "Phone",
            rawContactId = 42L,
            createdAt = 5_000L
        )
        val edited = TSpaceLogic.editedSnapshot(
            original = original,
            name = "  Rahul Sharma ",
            phones = listOf("+91 98765 43210", "09876543210", "+919123456780", " "),
            emails = listOf(" Rahul@Example.com ", "rahul@example.com", ""),
            tags = listOf("family", "Work", "work"),
            notes = "  New note ",
            birthday = "12-05",
            organization = " Acme ",
            website = " https://example.com ",
            pinned = true,
            lifeLimitAt = 9_000L
        )
        assertEquals("Rahul Sharma", edited.name)
        assertEquals(2, edited.phones.size)
        assertEquals(listOf("Rahul@Example.com"), edited.emails)
        assertEquals(setOf("family", "Work"), edited.tags.toSet())
        assertEquals("New note", edited.notes)
        assertEquals("12-05", edited.birthday)
        assertEquals("Acme", edited.organization)
        assertEquals("https://example.com", edited.website)
        assertTrue(edited.pinned)
        assertEquals(9_000L, edited.lifeLimitAt)
        // Provenance preserved; editing the copy never rewrites the original.
        assertEquals(ContactKind.PHONEBOOK, edited.kind)
        assertEquals("Phone", edited.storageLabel)
        assertEquals(42L, edited.rawContactId)
        assertEquals(5_000L, edited.createdAt)
        assertEquals("Rahul Kumar", original.name)
        // Fingerprint follows the edit, so dedupe sees the new content.
        assertFalse(
            TSpaceLogic.fingerprint(original) == TSpaceLogic.fingerprint(edited)
        )
    }

    @Test
    fun `edit creating exact duplicate is detectable and both can be kept`() {
        val first = item(1, snapshot(name = "Rahul"))
        val second = item(
            2,
            snapshot(name = "Rahul Old", phones = listOf("+919111111111"))
        )
        val editedSecond = TSpaceLogic.editedSnapshot(
            original = second.snapshot,
            name = "Rahul",
            phones = listOf("+919876543210"),
            emails = emptyList(),
            tags = emptyList(),
            notes = "",
            birthday = "",
            organization = "",
            website = "",
            pinned = false,
            lifeLimitAt = 0L
        )
        val duplicate = TSpaceLogic.exactDuplicateOf(
            editedSecond,
            listOf(first, second),
            excludeItemId = second.id
        )
        assertEquals(1L, duplicate?.id)
        // No false positive against itself or a genuinely different contact.
        assertEquals(
            null,
            TSpaceLogic.exactDuplicateOf(
                first.snapshot, listOf(first), excludeItemId = first.id
            )
        )
    }

    @Test
    fun `transfer partition is per destination space`() {
        val rahul = item(1, snapshot(), spaceId = 1L)
        val priya = item(
            2,
            snapshot(name = "Priya", phones = listOf("+919123456780")),
            spaceId = 1L
        )
        val rahulAgain = item(3, snapshot(extraId = 99L), spaceId = 1L)
        // Destination space already holds Rahul: he is skipped there, but
        // the same contact may still be staged in a different space.
        val destinationPrints = setOf(TSpaceLogic.fingerprint(snapshot()))
        val (movable, skipped) = TSpaceLogic.partitionTransfer(
            destinationPrints,
            listOf(rahul, priya, rahulAgain)
        )
        assertEquals(listOf(2L), movable.map { it.id })
        assertEquals(2, skipped)
        val (allMovable, noneSkipped) = TSpaceLogic.partitionTransfer(
            emptySet(),
            listOf(rahul, priya)
        )
        assertEquals(listOf(1L, 2L), allMovable.map { it.id })
        assertEquals(0, noneSkipped)
        // Edited content searches by its new name/category.
        val edited = TSpaceLogic.editedSnapshot(
            original = rahul.snapshot,
            name = "Rahul Sharma",
            phones = rahul.snapshot.phones,
            emails = emptyList(),
            tags = listOf("College"),
            notes = "",
            birthday = "",
            organization = "",
            website = "",
            pinned = false,
            lifeLimitAt = 0L
        )
        assertTrue(TSpaceLogic.matchesQuery(edited, "sharma"))
        assertTrue(TSpaceLogic.matchesQuery(edited, "college"))
    }

    @Test
    fun `delete original is gated on secured known original`() {
        val extra = item(1, snapshot(extraId = 7L))
        val phonebook = item(
            2,
            snapshot(
                kind = ContactKind.PHONEBOOK,
                storageKey = "phone",
                storageLabel = "Phone",
                rawContactId = 42L
            )
        )
        val imported = item(
            3,
            snapshot(
                storageKey = TSpaceLogic.IMPORT_STORAGE_KEY,
                storageLabel = TSpaceLogic.IMPORT_STORAGE_LABEL
            ),
            securedAt = 5_000L
        )
        assertTrue(TSpaceLogic.hasOriginal(extra))
        assertTrue(TSpaceLogic.hasOriginal(phonebook))
        assertFalse(TSpaceLogic.hasOriginal(imported))

        // Not secured yet: locked with a clear reason, even with original.
        assertFalse(extra.isSecured)
        assertFalse(TSpaceLogic.canDeleteOriginal(extra))
        assertEquals(
            "Save or copy out first",
            TSpaceLogic.deleteOriginalBlockReason(extra)
        )
        // Imported copy has nothing to delete, secured or not.
        assertFalse(TSpaceLogic.canDeleteOriginal(imported))
        assertEquals(
            "No original",
            TSpaceLogic.deleteOriginalBlockReason(imported)
        )

        // Exported/copied out: unlocked for both kinds.
        val securedExtra = extra.copy(securedAt = 5_000L)
        val securedPhonebook = phonebook.copy(securedAt = 5_000L)
        assertTrue(securedExtra.isSecured)
        assertTrue(TSpaceLogic.canDeleteOriginal(securedExtra))
        assertTrue(TSpaceLogic.canDeleteOriginal(securedPhonebook))
        assertEquals(null, TSpaceLogic.deleteOriginalBlockReason(securedExtra))

        // Already deleted original: locked again with its own reason.
        val deleted = securedExtra.copy(
            originalState = TSpaceOriginalState.DELETED
        )
        assertFalse(TSpaceLogic.canDeleteOriginal(deleted))
        assertEquals(
            "Original deleted",
            TSpaceLogic.deleteOriginalBlockReason(deleted)
        )
    }

    @Test
    fun `replace original needs a live known original but not secured`() {
        val extra = item(1, snapshot(extraId = 7L))
        val imported = item(2, snapshot())
        val deleted = item(
            3,
            snapshot(extraId = 7L),
            securedAt = 5_000L,
            originalState = TSpaceOriginalState.DELETED
        )
        val replaced = item(
            4,
            snapshot(extraId = 7L),
            originalState = TSpaceOriginalState.REPLACED
        )
        // Old original is snapshotted to Trash first, so replace is allowed
        // before any export/copy-out.
        assertTrue(TSpaceLogic.canReplaceOriginal(extra))
        assertEquals(null, TSpaceLogic.replaceOriginalBlockReason(extra))
        assertFalse(TSpaceLogic.canReplaceOriginal(imported))
        assertEquals(
            "No original",
            TSpaceLogic.replaceOriginalBlockReason(imported)
        )
        assertFalse(TSpaceLogic.canReplaceOriginal(deleted))
        assertEquals(
            "Original deleted",
            TSpaceLogic.replaceOriginalBlockReason(deleted)
        )
        // Replacing again after another edit stays possible.
        assertTrue(TSpaceLogic.canReplaceOriginal(replaced))
    }
}
