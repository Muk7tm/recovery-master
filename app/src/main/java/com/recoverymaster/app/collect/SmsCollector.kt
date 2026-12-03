package com.recoverymaster.app.collect

import android.content.Context
import android.provider.ContactsContract.PhoneLookup
import android.provider.Telephony.Sms
import android.net.Uri

data class SmsRecord(
    val address: String,
    val body: String,
    val date: Long,
    val dateSent: Long,
    /** Sms.MESSAGE_TYPE_INBOX (1), MESSAGE_TYPE_SENT (2), DRAFT, OUTBOX, FAILED, QUEUED */
    val type: Int,
    val read: Boolean,
    val contactName: String? = null,
    val localId: Long = 0,
) {
    /** Same message → same id, so re-uploading or restoring never creates duplicates. */
    val id: String get() = sha1("$address|$date|$type|$body")
}

object SmsCollector {

    /** Every SMS with a local id greater than [afterId], oldest first. */
    fun collect(context: Context, afterId: Long): List<SmsRecord> {
        val resolver = context.contentResolver
        val names = HashMap<String, String?>()
        val out = ArrayList<SmsRecord>()
        resolver.query(
            Sms.CONTENT_URI,
            arrayOf(Sms._ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.DATE_SENT, Sms.TYPE, Sms.READ),
            "${Sms._ID} > ?",
            arrayOf(afterId.toString()),
            "${Sms._ID} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val address = c.getString(1).orEmpty()
                out += SmsRecord(
                    localId = c.getLong(0),
                    address = address,
                    body = c.getString(2).orEmpty(),
                    date = c.getLong(3),
                    dateSent = c.getLong(4),
                    type = c.getInt(5),
                    read = c.getInt(6) == 1,
                    contactName = names.getOrPut(address) { lookupName(context, address) },
                )
            }
        }
        return out
    }

    /** Keys of every SMS already on the phone (used to skip duplicates on restore). */
    fun existingIds(context: Context): HashSet<String> {
        val ids = HashSet<String>()
        context.contentResolver.query(
            Sms.CONTENT_URI, arrayOf(Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.TYPE), null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                ids += SmsRecord(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getLong(2), 0, c.getInt(3), true).id
            }
        }
        return ids
    }

    private fun lookupName(context: Context, address: String): String? {
        if (address.isBlank()) return null
        return try {
            context.contentResolver.query(
                Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)),
                arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null,
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) {
            null // no contacts permission
        }
    }
}
