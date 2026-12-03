package com.recoverymaster.app.restore

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import com.recoverymaster.app.collect.ContactRecord
import com.recoverymaster.app.collect.ContactsCollector

object ContactsRestorer {

    /** Adds every backed-up contact the phone does not already have. Returns how many were added. */
    fun restore(context: Context, contacts: List<ContactRecord>): Int {
        val resolver = context.contentResolver
        val existing = HashSet<String>()
        resolver.query(Phone.CONTENT_URI, arrayOf(Phone.NUMBER), null, null, null)?.use { c ->
            while (c.moveToNext()) c.getString(0)?.let { existing += ContactsCollector.normalize(it) }
        }
        resolver.query(Email.CONTENT_URI, arrayOf(Email.ADDRESS), null, null, null)?.use { c ->
            while (c.moveToNext()) c.getString(0)?.let { existing += it.lowercase() }
        }

        val ops = ArrayList<ContentProviderOperation>()
        var added = 0
        for (contact in contacts) {
            val keys = contact.phones.map { ContactsCollector.normalize(it.number) } + contact.emails.map { it.lowercase() }
            if (keys.any { it in existing }) continue // already on the phone
            existing += keys

            val first = ops.size
            ops += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, null)
                .withValue(RawContacts.ACCOUNT_NAME, null)
                .build()
            ops += ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, first)
                .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                .withValue(StructuredName.DISPLAY_NAME, contact.name)
                .build()
            for (p in contact.phones) {
                val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, first)
                    .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                    .withValue(Phone.NUMBER, p.number)
                    .withValue(Phone.TYPE, p.type)
                if (p.type == Phone.TYPE_CUSTOM) b.withValue(Phone.LABEL, p.label)
                ops += b.build()
            }
            for (e in contact.emails) {
                ops += ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, first)
                    .withValue(Data.MIMETYPE, Email.CONTENT_ITEM_TYPE)
                    .withValue(Email.ADDRESS, e)
                    .withValue(Email.TYPE, Email.TYPE_OTHER)
                    .build()
            }
            added++
            if (ops.size > 300) {
                resolver.applyBatch(ContactsContract.AUTHORITY, ops)
                ops.clear()
            }
        }
        if (ops.isNotEmpty()) resolver.applyBatch(ContactsContract.AUTHORITY, ops)
        return added
    }
}
