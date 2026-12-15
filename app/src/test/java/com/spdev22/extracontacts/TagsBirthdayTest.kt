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
    fun `birthday input parses DD-MM and validates`() {
        assertEquals("12-05", Birthday.parseInput("05/12"))
        assertEquals("02-29", Birthday.parseInput("29/02"))
        assertEquals("", Birthday.parseInput(""))
        assertNull(Birthday.parseInput("30/02"))
        assertNull(Birthday.parseInput("05/13"))
        assertNull(Birthday.parseInput("5 Dec"))
    }

    @Test
    fun `birthday display and input formats agree`() {
        assertEquals("05 Dec", Birthday.display("12-05"))
        assertEquals("05/12", Birthday.toInput("12-05"))
        assertEquals("12-05", Birthday.parseInput(Birthday.toInput("12-05")))
    }
}
