package com.spdev22.extracontacts

import com.spdev22.extracontacts.data.ContactKind
import com.spdev22.extracontacts.data.ContactSnapshot
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.data.LifeLimitMath
import com.spdev22.extracontacts.data.LifeLimitUnit
import com.spdev22.extracontacts.data.StorageKind
import com.spdev22.extracontacts.data.TrashMath
import com.spdev22.extracontacts.ui.UiState
import com.spdev22.extracontacts.ui.advancedDuplicateGroups
import com.spdev22.extracontacts.ui.unifiedContacts
import com.spdev22.extracontacts.util.ContactIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageTrashLifeLimitTest {

    @Test
    fun `storage classification uses actual account type and name`() {
        assertEquals(StorageKind.PHONE, StorageKind.from(null, null))
        assertEquals(StorageKind.PHONE, StorageKind.from("", ""))
        assertEquals(StorageKind.PHONE, StorageKind.from("com.android.localphone", "Phone"))
        assertEquals(StorageKind.SIM, StorageKind.from("com.android.contacts.sim", "SIM1"))
        assertEquals(StorageKind.GMAIL, StorageKind.from("com.google", "user@gmail.com"))
        assertEquals(StorageKind.WHATSAPP, StorageKind.from("com.whatsapp", "WhatsApp"))
        assertEquals(StorageKind.TELEGRAM, StorageKind.from("org.telegram.messenger", "Telegram"))
        assertEquals(StorageKind.OTHER, StorageKind.from("com.example.sync", "Work"))
    }

    @Test
    fun `whatsapp and telegram are source only`() {
        assertFalse(StorageKind.WHATSAPP.canBeDestination)
        assertFalse(StorageKind.TELEGRAM.canBeDestination)
        assertTrue(StorageKind.EXTRA.canBeDestination)
        assertTrue(StorageKind.PHONE.canBeDestination)
        assertTrue(StorageKind.SIM.canBeDestination)
        assertTrue(StorageKind.GMAIL.canBeDestination)

        val whatsapp = ContactStorage.fromAccount("com.whatsapp", "WhatsApp")
        assertFalse(whatsapp.canWrite)
        assertNotNull(whatsapp.readOnlyReason)
    }

    @Test
    fun `storage labels stay short and keys round-trip`() {
        val gmail = ContactStorage.fromAccount("com.google", "user+test@gmail.com")
        assertEquals("Gmail · user+test@gmail.com", gmail.label)
        assertEquals(gmail, ContactStorage.parseKey(gmail.key))

        val sim = ContactStorage.fromAccount("com.android.contacts.sim", "SIM")
        assertEquals("SIM", sim.label)
        assertEquals(sim, ContactStorage.parseKey(sim.key))

        assertEquals("Phone", ContactStorage.PHONE.label)
        assertEquals(ContactStorage.EXTRA, ContactStorage.parseKey("extra"))
    }

    @Test
    fun `keeper priority is extra gmail phone sim other app sources`() {
        val priorities = listOf(
            StorageKind.EXTRA, StorageKind.GMAIL, StorageKind.PHONE,
            StorageKind.SIM, StorageKind.OTHER, StorageKind.WHATSAPP,
            StorageKind.TELEGRAM
        ).map { it.mergePriority }
        assertEquals(priorities.sorted(), priorities)
    }

    @Test
    fun `lifelimit duration due delay and remaining`() {
        val now = 1_700_000_000_000L
        assertEquals(30L * 60_000L, LifeLimitMath.durationMillis(30, LifeLimitUnit.MINUTES))
        assertEquals(2L * LifeLimitMath.HOUR_MILLIS, LifeLimitMath.durationMillis(2, LifeLimitUnit.HOURS))
        assertEquals(3L * LifeLimitMath.DAY_MILLIS, LifeLimitMath.durationMillis(3, LifeLimitUnit.DAYS))
        assertEquals(0L, LifeLimitMath.durationMillis(0, LifeLimitUnit.DAYS))
        assertEquals(now + LifeLimitMath.HOUR_MILLIS, LifeLimitMath.dueAt(now, LifeLimitMath.HOUR_MILLIS))
        assertEquals(now + LifeLimitMath.HOUR_MILLIS, LifeLimitMath.delayedDueAt(now, now - 5_000L))
        assertEquals("30m left", LifeLimitMath.remainingLabel(now + 30L * 60_000L, now))
        assertEquals("Due now", LifeLimitMath.remainingLabel(now, now))
    }

    @Test
    fun `trash auto-delete is fixed thirty days with 3 2 1 day warnings`() {
        val deletedAt = 1_700_000_000_000L
        val autoDeleteAt = TrashMath.autoDeleteAt(deletedAt)
        assertEquals(30, TrashMath.RETENTION_DAYS)
        assertEquals(deletedAt + 30L * LifeLimitMath.DAY_MILLIS, autoDeleteAt)

        val warnings = TrashMath.warningTimes(autoDeleteAt)
        assertEquals(3, warnings.size)
        assertEquals(TrashMath.WARNING_3_DAYS, warnings[0].first)
        assertEquals(autoDeleteAt - 3L * LifeLimitMath.DAY_MILLIS, warnings[0].second)
        assertEquals(TrashMath.WARNING_2_DAYS, warnings[1].first)
        assertEquals(autoDeleteAt - 2L * LifeLimitMath.DAY_MILLIS, warnings[1].second)
        assertEquals(TrashMath.WARNING_1_DAY, warnings[2].first)
        assertEquals(autoDeleteAt - LifeLimitMath.DAY_MILLIS, warnings[2].second)

        assertEquals(3, TrashMath.daysBeforeForBit(TrashMath.warningBit(3)))
        assertEquals(2, TrashMath.daysBeforeForBit(TrashMath.warningBit(2)))
        assertEquals(1, TrashMath.daysBeforeForBit(TrashMath.warningBit(1)))
        assertEquals(0, TrashMath.warningBit(7))
    }

    @Test
    fun `trash same-day grouping key is stable within a local day`() {
        val morning = TrashMath.dayKey(1_700_000_000_000L)
        assertEquals(8, morning.length)
        assertEquals("never", TrashMath.dayKey(0L))
        assertTrue(
            TrashMath.countdownLabel(
                TrashMath.autoDeleteAt(1_700_000_000_000L),
                1_700_000_000_000L
            ).startsWith("Auto-delete in 30 days")
        )
    }

    @Test
    fun `trash snapshot json round-trips restore fields`() {
        val snapshot = ContactSnapshot(
            kind = ContactKind.PHONEBOOK,
            name = "Rahul Kumar",
            phones = listOf("+919876543210", "+919999988888"),
            emails = listOf("rahul@example.com"),
            tags = listOf("Family"),
            notes = "Met at work",
            birthday = "12-05",
            accountType = "com.google",
            accountName = "user@gmail.com",
            storageKey = ContactStorage.fromAccount("com.google", "user@gmail.com").key,
            storageLabel = "Gmail · user@gmail.com",
            rawContactId = 42L,
            contactId = 24L,
            lookupKey = "lookup",
            organization = "Example",
            website = "https://example.com",
            lifeLimitAt = 1_800_000_000_000L
        )
        assertEquals(snapshot, ContactSnapshot.fromJson(snapshot.toJson()))
    }

    @Test
    fun `advanced duplicate grouping matches any phone across storages`() {
        val state = UiState(
            extra = listOf(
                ExtraContact(
                    id = 1L,
                    name = "Rahul Kumar",
                    phone = "+919876543210"
                )
            ),
            device = listOf(
                com.spdev22.extracontacts.data.DeviceContact(
                    contactId = 10L,
                    rawContactId = 11L,
                    lookupKey = "lookup",
                    name = "Rahul K",
                    phone = "9876543210",
                    typeLabel = "Mobile",
                    accountType = "",
                    accountName = ""
                )
            )
        )
        val contacts = unifiedContacts(
            state,
            setOf(ContactStorage.EXTRA.key, ContactStorage.PHONE.key)
        )
        val groups = advancedDuplicateGroups(contacts, byName = false)
        assertEquals(1, groups.size)
        assertEquals(2, groups.first().size)
    }

    @Test
    fun `lifelimit round-trips through vcard csv and json`() {
        val contact = ExtraContact(
            id = 7L,
            name = "Rahul Kumar",
            phone = "+919876543210",
            lifeLimitAt = 1_800_000_000_000L
        )
        assertEquals(
            contact.lifeLimitAt,
            ContactIO.parseVCard(ContactIO.toVCard(listOf(contact))).first().lifeLimitAt
        )
        assertEquals(
            contact.lifeLimitAt,
            ContactIO.parseCsv(ContactIO.toCsv(listOf(contact))).first().lifeLimitAt
        )
        assertEquals(
            contact.lifeLimitAt,
            ContactIO.parseJson(ContactIO.toJson(listOf(contact), emptyList()))
                .first().lifeLimitAt
        )
    }
}
