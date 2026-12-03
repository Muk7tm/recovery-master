package com.recoverymaster.app.collect

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Data
import java.security.MessageDigest

data class PhoneNumber(val number: String, val type: Int, val label: String)

data class ContactRecord(
    val key: String,
    val name: String,
    val phones: List<PhoneNumber>,
    val emails: List<String>,
) {
    val fingerprint: String by lazy {
        sha1("$name|${phones.joinToString { "${it.number}/${it.type}/${it.label}" }}|${emails.joinToString()}")
    }
}

object ContactsCollector {

    /** Every contact that has at least one phone number or email, with all of them. */
    fun collect(context: Context): List<ContactRecord> {
        class Builder(val lookup: String, var name: String) {
            val phones = LinkedHashMap<String, PhoneNumber>()
            val emails = LinkedHashSet<String>()
        }

        val byContact = LinkedHashMap<Long, Builder>()
        val projection = arrayOf(
            Data.CONTACT_ID, Data.LOOKUP_KEY, Data.DISPLAY_NAME, Data.MIMETYPE,
            Data.DATA1, Data.DATA2, Data.DATA3,
        )
        context.contentResolver.query(
            Data.CONTENT_URI,
            projection,
            "${Data.MIMETYPE} IN (?, ?)",
            arrayOf(Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE),
            "${Data.DISPLAY_NAME} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val contactId = c.getLong(0)
                val lookup = c.getString(1) ?: contactId.toString()
                val name = c.getString(2).orEmpty()
                val mime = c.getString(3)
                val value = c.getString(4)?.trim().orEmpty()
                if (value.isEmpty()) continue
                val b = byContact.getOrPut(contactId) { Builder(lookup, name) }
                if (b.name.isEmpty()) b.name = name
                when (mime) {
                    Phone.CONTENT_ITEM_TYPE -> {
                        val type = if (c.isNull(5)) Phone.TYPE_MOBILE else c.getInt(5)
                        val label = Phone.getTypeLabel(context.resources, type, c.getString(6)).toString()
                        // The same number often appears once per synced account; keep one.
                        b.phones.putIfAbsent(normalize(value), PhoneNumber(value, type, label))
                    }
                    Email.CONTENT_ITEM_TYPE -> b.emails.add(value)
                }
            }
        }
        return byContact.values.map {
            ContactRecord(
                key = "CONTACT:${it.lookup}",
                name = it.name.ifEmpty { it.phones.values.firstOrNull()?.number ?: it.emails.first() },
                phones = it.phones.values.toList(),
                emails = it.emails.toList(),
            )
        }
    }

    /** Digits only, last 9 kept, so "+44 7700 900123" and "07700900123" match. */
    fun normalize(number: String): String = number.filter { it.isDigit() }.takeLast(9)
}

fun sha1(text: String): String =
    MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
