package com.spdev22.extracontacts

import com.spdev22.extracontacts.util.DuplicateDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateDetectorTest {

    @Test
    fun `normalizePhone is country-code aware`() {
        assertEquals("919876543210", DuplicateDetector.normalizePhone("9876543210"))
        assertEquals("14155550132", DuplicateDetector.normalizePhone("+14155550132"))
    }

    @Test
    fun `similarNames catches first-name variants`() {
        assertTrue(DuplicateDetector.similarNames("Rahul", "Rahul Kumar"))
        assertTrue(DuplicateDetector.similarNames("Rahul Kumar", "Rahul"))
        assertTrue(DuplicateDetector.similarNames("Rahul Kumar", "rahul kumar"))
        assertTrue(DuplicateDetector.similarNames("Amit Shah", "Amit Shah"))
        assertFalse(DuplicateDetector.similarNames("Rahul", "Rohan"))
        assertFalse(DuplicateDetector.similarNames("Rahul Kumar", "Rohan Kumar"))
        assertFalse(DuplicateDetector.similarNames("", "Rahul"))
        assertFalse(DuplicateDetector.similarNames(null, "Rahul"))
    }

    @Test
    fun `similarNames ignores single-letter tokens`() {
        assertFalse(DuplicateDetector.similarNames("A", "A B"))
    }

    @Test
    fun `groupByNameSimilarity clusters variants together`() {
        val names = listOf("Rahul", "Rahul Kumar", "Rohan", "Rohan Sharma", "Amit")
        val groups = DuplicateDetector.groupByNameSimilarity(names) { it }
        assertEquals(2, groups.size)
        assertEquals(setOf(2, 2), groups.map { it.size }.toSet())
        assertTrue(groups.any { it.contains("Rahul") && it.contains("Rahul Kumar") })
        assertTrue(groups.any { it.contains("Rohan") && it.contains("Rohan Sharma") })
    }

    @Test
    fun `group keeps exact number matches`() {
        val numbers = listOf("9876543210", "+919876543210", "9999999999")
        val groups = DuplicateDetector.group(numbers) { DuplicateDetector.normalizePhone(it) }
        assertEquals(1, groups.size)
        assertEquals(2, groups.first().size)
    }
}
