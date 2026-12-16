package com.spdev22.extracontacts

import com.spdev22.extracontacts.data.Birthday
import com.spdev22.extracontacts.data.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagsBirthdayTest {

    @Test
    fun `tags de-duplicate case-insensitively`() {
        assertEquals(listOf("Family", "Friends"), Tags.parse("Family, family , Friends, FAMILY"))
        assertEquals("Family,Friends", Tags.join(listOf("Family", "family", "Friends")))
        assertEquals("Family", Tags.join(listOf("family", "Family")))
    }

    @Test
    fun `tags same ignores case and whitespace`() {
        assertEquals(true, Tags.same("Family", " family "))
        assertEquals(false, Tags.same("Family", "Friends"))
    }

    @Test
    fun `category create resolves to existing shared spelling`() {
        val existing = listOf("Family", "Work Friends")
        assertEquals("Family", Tags.canonical(" family ", existing))
        assertEquals("School", Tags.canonical(" School ", existing))
        assertEquals("", Tags.canonical(" , ", existing))
        assertEquals(
            listOf("Family", "Work Friends", "School"),
            Tags.sharedList(existing, listOf("family", "School", " school "))
        )
    }

    @Test
    fun `category selection is duplicate-safe and removable`() {
        val existing = listOf("Family", "Friends")
        assertEquals(
            listOf("Family"),
            Tags.select(listOf("family"), "FAMILY", existing)
        )
        assertEquals(
            listOf("Family", "Friends"),
            Tags.select(listOf("Family"), "friends", existing)
        )
        assertEquals(
            listOf("Friends"),
            Tags.deselect(listOf("Family", "Friends"), " family ")
        )
    }

    @Test
    fun `birthday input parses DD-MM and validates`() {
        assertEquals("12-05", Birthday.parseInput("05/12"))
        assertEquals("02-29", Birthday.parseInput("29/02"))
        assertEquals("", Birthday.parseInput(""))
        assertNull(Birthday.parseInput("30/02"))
        assertNull(Birthday.parseInput("05/13"))
        assertNull(Birthday.parseInput("5 Dec"))
    }

    @Test
    fun `birthday accepts digits separators single digits and optional year`() {
        assertEquals("12-05", Birthday.parseInput("0512"))
        assertEquals("12-05", Birthday.parseInput("5/12"))
        assertEquals("12-05", Birthday.parseInput("5-12"))
        assertEquals("12-05", Birthday.parseInput("5.12"))
        assertEquals("12-05", Birthday.parseInput("05/12/2026"))
        assertEquals("12-05", Birthday.parseInput("5-12-2026"))
        assertEquals("12-05", Birthday.parseInput("5.12.2026"))
        assertEquals("12-05", Birthday.parseInput("05122026"))
        assertEquals("12-05", Birthday.parseInput("2026-12-05"))
        assertEquals("02-29", Birthday.parseInput("29/02/2024"))
        assertNull(Birthday.parseInput("29/02/2025"))
        assertNull(Birthday.parseInput("31/04/2026"))
        assertNull(Birthday.parseInput("05/12/26"))
        assertNull(Birthday.parseInput("051"))
    }

    @Test
    fun `birthday typed formatter adds slash automatically`() {
        assertEquals("", Birthday.formatTypedInput(""))
        assertEquals("0", Birthday.formatTypedInput("0"))
        assertEquals("05", Birthday.formatTypedInput("05"))
        assertEquals("05/1", Birthday.formatTypedInput("051"))
        assertEquals("05/12", Birthday.formatTypedInput("0512"))
        assertEquals("05/12/2", Birthday.formatTypedInput("05122"))
        assertEquals("05/12/2026", Birthday.formatTypedInput("05122026"))
        assertEquals("05/12", Birthday.formatTypedInput("5-12"))
        assertEquals("05/12/2026", Birthday.formatTypedInput("5.12.2026"))
        assertEquals("05/", Birthday.formatTypedInput("05/"))
        assertEquals("05/12/", Birthday.formatTypedInput("05/12-"))
        assertEquals("2026/12/05", Birthday.formatTypedInput("2026-12-05"))
    }

    @Test
    fun `birthday formatter maps cursor by digit count`() {
        assertEquals("05/12" to 5, Birthday.formatTypedInput("0512", 4))
        assertEquals("05/12" to 2, Birthday.formatTypedInput("0512", 2))
        assertEquals("05/12" to 4, Birthday.formatTypedInput("0512", 3))
        assertEquals("05/1" to 4, Birthday.formatTypedInput("05/1", 4))
        assertEquals("05/" to 3, Birthday.formatTypedInput("05/", 3))
    }

    @Test
    fun `birthday validation error is clear and empty is allowed`() {
        assertNull(Birthday.validationError(""))
        assertNull(Birthday.validationError("0512"))
        assertEquals("Type DDMM, e.g. 0512", Birthday.validationError("05"))
        assertEquals(
            "Enter a real date as DD/MM, e.g. 05/12",
            Birthday.validationError("31/04")
        )
    }

    @Test
    fun `birthday display and input formats agree`() {
        assertEquals("05 Dec", Birthday.display("12-05"))
        assertEquals("05/12", Birthday.toInput("12-05"))
        assertEquals("12-05", Birthday.parseInput(Birthday.toInput("12-05")))
    }
}
