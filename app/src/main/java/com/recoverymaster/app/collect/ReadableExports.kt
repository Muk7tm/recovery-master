package com.recoverymaster.app.collect

import android.provider.ContactsContract.CommonDataKinds.Phone
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Plain files kept next to the backup so it can be used without the app:
 * contacts.vcf imports into Google Contacts or any phone, messages.csv opens in
 * Google Sheets or Excel.
 */
object ReadableExports {

    fun writeContactsVcf(contacts: List<ContactRecord>, file: File) {
        file.bufferedWriter().use { w ->
            for (c in contacts.sortedBy { it.name.lowercase() }) {
                w.write("BEGIN:VCARD\r\nVERSION:3.0\r\n")
                w.write("FN:${vcardEscape(c.name)}\r\n")
                w.write("N:;${vcardEscape(c.name)};;;\r\n")
                for (p in c.phones) {
                    val type = when (p.type) {
                        Phone.TYPE_MOBILE -> "CELL"
                        Phone.TYPE_HOME -> "HOME"
                        Phone.TYPE_WORK -> "WORK"
                        else -> "VOICE"
                    }
                    w.write("TEL;TYPE=$type:${p.number}\r\n")
                }
                for (e in c.emails) w.write("EMAIL:$e\r\n")
                w.write("END:VCARD\r\n")
            }
        }
    }

    /** One row per message, grouped by contact and in date order within each conversation. */
    fun writeMessagesCsv(messages: List<SmsRecord>, file: File) {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        file.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("\uFEFF") // lets Excel detect UTF-8 (Arabic, emoji, etc.)
            w.write("Contact,Number,Direction,Date,Message\r\n")
            messages.sortedWith(compareBy({ (it.contactName ?: it.address).lowercase() }, { it.date })).forEach { m ->
                val direction = when (m.type) { 1 -> "Received"; 2 -> "Sent"; 3 -> "Draft"; else -> "Other" }
                w.write(
                    listOf(m.contactName.orEmpty(), m.address, direction, fmt.format(Date(m.date)), m.body)
                        .joinToString(",") { csv(it) } + "\r\n"
                )
            }
        }
    }

    private fun vcardEscape(s: String) = s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n")
    private fun csv(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
}
