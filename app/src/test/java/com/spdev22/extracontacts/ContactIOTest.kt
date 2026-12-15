package com.spdev22.extracontacts

import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.util.ContactIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactIOTest {

    private fun contact(
        id: Long = 7L,
        name: String = "Rahul Kumar",
        phone: String = "+919876543210",
        email: String = "rahul@example.com",
        birthday: String = "12-05",
        extraPhones: List<String> = listOf("+919999988888"),
        createdAt: Long = 1700000000000L
    ) = ExtraContact(
        id = id, name = name, phone = phone,
        tags = listOf("Family"), notes = "Met at work",
        pinned = true, createdAt = createdAt,
        email = email, extraPhones = extraPhones, birthday = birthday
    )

    @Test
    fun `vCard export has UID email and one TEL per number`() {
        val vcf = ContactIO.toVCard(listOf(contact()))
        assertTrue(vcf.contains("UID:extra-7-1700000000000"))
        assertTrue(vcf.contains("EMAIL:rahul@example.com"))
        assertTrue(vcf.contains("TEL;TYPE=CELL:+919876543210"))
        assertTrue(vcf.contains("TEL;TYPE=CELL:+919999988888"))
        assertTrue(vcf.contains("BDAY:--1205"))
    }

    @Test
    fun `vCard unfolding does not lose the first character`() {
        val vcf = "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Rahul\r\n" +
            "NOTE:This is a very long note that was fol\r\n ded across two lines\r\n" +
            "TEL;TYPE=CELL:+919876543210\r\nEND:VCARD\r\n"
        val parsed = ContactIO.parseVCard(vcf)
        assertEquals(1, parsed.size)
        assertEquals("This is a very long note that was folded across two lines", parsed[0].notes)
    }

    @Test
    fun `vCard multiple TEL lines become separate numbers`() {
        val vcf = "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Rahul\r\n" +
            "TEL;TYPE=CELL:+919876543210\r\nTEL;TYPE=HOME:+911412345678\r\n" +
            "END:VCARD\r\n"
        val parsed = ContactIO.parseVCard(vcf)
        assertEquals(1, parsed.size)
        assertEquals("+919876543210", parsed[0].phone)
        assertEquals(listOf("+911412345678"), parsed[0].extraPhones)
    }

    @Test
    fun `vCard email and birthday round-trip`() {
        val vcf = ContactIO.toVCard(listOf(contact()))
        val parsed = ContactIO.parseVCard(vcf)
        assertEquals(1, parsed.size)
        assertEquals("rahul@example.com", parsed[0].email)
        assertEquals("12-05", parsed[0].birthday)
        assertEquals(listOf("+919999988888"), parsed[0].extraPhones)
    }

    @Test
    fun `JSON backup keeps createdAt and orphan categories`() {
        val json = ContactIO.toJson(
            listOf(contact()),
            allTags = listOf("Family", "OrphanTag")
        )
        assertTrue(json.contains("\"createdAt\""))
        assertTrue(json.contains("OrphanTag"))
        val parsed = ContactIO.parseJson(json)
        assertEquals(1, parsed.size)
        assertEquals(1700000000000L, parsed[0].createdAt)
        assertEquals("rahul@example.com", parsed[0].email)
        assertEquals(listOf("+919999988888"), parsed[0].extraPhones)
        assertEquals("12-05", parsed[0].birthday)
        assertEquals(listOf("Family", "OrphanTag"), ContactIO.parseCategories(json))
    }

    @Test
    fun `old plain-array JSON backups still import`() {
        val old = """[{"name":"Rahul","phone":"9876543210","tags":["Family"],"notes":"","pinned":false}]"""
        val parsed = ContactIO.parseJson(old)
        assertEquals(1, parsed.size)
        assertEquals("Rahul", parsed[0].name)
        assertEquals("+919876543210", parsed[0].phone)
    }

    @Test
    fun `CSV round-trips email birthday and extra phones`() {
        val csv = ContactIO.toCsv(listOf(contact()))
        val parsed = ContactIO.parseCsv(csv)
        assertEquals(1, parsed.size)
        assertEquals("rahul@example.com", parsed[0].email)
        assertEquals("12-05", parsed[0].birthday)
        assertEquals(listOf("+919999988888"), parsed[0].extraPhones)
    }
}
