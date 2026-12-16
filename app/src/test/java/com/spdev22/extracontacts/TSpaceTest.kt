package com.spdev22.extracontacts

import com.spdev22.extracontacts.data.ContactKind
import com.spdev22.extracontacts.data.ContactSnapshot
import com.spdev22.extracontacts.data.TSpaceItem
import com.spdev22.extracontacts.data.TSpaceLogic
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

    private fun item(id: Long, snapshot: ContactSnapshot, stagedAt: Long = id) =
        TSpaceItem(id = id, snapshot = snapshot, stagedAt = stagedAt)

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
}
