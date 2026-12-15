package com.spdev22.extracontacts

import com.spdev22.extracontacts.util.PhoneUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PhoneUtilsTest {

    @Test
    fun `matchKey is country-code aware`() {
        // Same last 10 digits, different countries -> different keys.
        assertEquals("919876543210", PhoneUtils.matchKey("+91 98765 43210"))
        assertEquals("919876543210", PhoneUtils.matchKey("9876543210"))
        assertEquals("919876543210", PhoneUtils.matchKey("09876543210"))
        assertEquals("14155550132", PhoneUtils.matchKey("+1 415 555 0132"))
        assertNotEquals(
            PhoneUtils.matchKey("+91 41555 50132"),
            PhoneUtils.matchKey("+1 415 555 0132")
        )
    }

    @Test
    fun `matchKey handles blanks`() {
        assertEquals("", PhoneUtils.matchKey(null))
        assertEquals("", PhoneUtils.matchKey(""))
    }

    @Test
    fun `normalize adds +91 to bare 10-digit numbers and keeps country codes`() {
        assertEquals("+919876543210", PhoneUtils.normalize("9876543210"))
        assertEquals("+919876543210", PhoneUtils.normalize("09876543210"))
        assertEquals("+919876543210", PhoneUtils.normalize("+91 98765 43210"))
        assertEquals("+14155550132", PhoneUtils.normalize("+1 415 555 0132"))
        assertEquals("+442071234567", PhoneUtils.normalize("+44 20 7123 4567"))
    }

    @Test
    fun `pretty groups an Indian number`() {
        assertEquals("+91 98765 43210", PhoneUtils.pretty("+919876543210"))
        assertEquals("+14155550132", PhoneUtils.pretty("+14155550132"))
    }
}
