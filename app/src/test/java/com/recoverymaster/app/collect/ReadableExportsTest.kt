package com.recoverymaster.app.collect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReadableExportsTest {
    @Test
    fun contactsVcf() {
        val f = File.createTempFile("contacts", ".vcf")
        ReadableExports.writeContactsVcf(
            listOf(ContactRecord("k", "Smith, John", listOf(PhoneNumber("+44 7700 900123", 2, "Mobile")), listOf("j@example.com"))),
            f,
        )
        val text = f.readText()
        assertTrue(text.contains("FN:Smith\\, John\r\n"))
        assertTrue(text.contains("TEL;TYPE=CELL:+44 7700 900123\r\n"))
        assertTrue(text.contains("EMAIL:j@example.com\r\n"))
        assertEquals(1, Regex("BEGIN:VCARD").findAll(text).count())
    }

    @Test
    fun messagesCsvQuotesAndGroups() {
        val f = File.createTempFile("messages", ".csv")
        ReadableExports.writeMessagesCsv(
            listOf(
                SmsRecord("200", "later", 2_000, 0, 2, true, "Bob"),
                SmsRecord("100", "He said \"hi\", ok\nnew line", 1_000, 0, 1, true, "Ann"),
                SmsRecord("200", "earlier", 1_000, 0, 1, true, "Bob"),
            ),
            f,
        )
        val rows = f.readText(Charsets.UTF_8).removePrefix("﻿").split("\r\n").filter { it.isNotEmpty() }
        assertEquals("Contact,Number,Direction,Date,Message", rows[0])
        assertTrue(rows[1].startsWith("\"Ann\",\"100\",\"Received\""))
        assertTrue(rows[1].endsWith("\"He said \"\"hi\"\", ok\nnew line\""))
        assertTrue(rows[2].contains("\"earlier\""))
        assertTrue(rows[3].contains("\"Sent\"") && rows[3].contains("\"later\""))
    }
}
