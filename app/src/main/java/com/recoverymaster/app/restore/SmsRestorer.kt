package com.recoverymaster.app.restore

import android.content.ContentValues
import android.content.Context
import android.provider.Telephony
import android.provider.Telephony.Sms
import com.recoverymaster.app.collect.SmsCollector
import com.recoverymaster.app.collect.SmsRecord

object SmsRestorer {

    fun isDefaultSmsApp(context: Context) =
        Telephony.Sms.getDefaultSmsPackage(context) == context.packageName

    /**
     * Writes backed-up SMS into the phone's message store. Android only allows this
     * while this app is the default SMS app. Returns how many messages were added.
     */
    suspend fun restore(context: Context, messages: List<SmsRecord>, onProgress: suspend (Int, Int) -> Unit): Int {
        val existing = SmsCollector.existingIds(context)
        val missing = messages.filter { it.id !in existing }.sortedBy { it.date }
        var added = 0
        for (chunk in missing.chunked(200)) {
            val values = chunk.map { m ->
                ContentValues().apply {
                    put(Sms.ADDRESS, m.address)
                    put(Sms.BODY, m.body)
                    put(Sms.DATE, m.date)
                    put(Sms.DATE_SENT, m.dateSent)
                    put(Sms.TYPE, m.type)
                    put(Sms.READ, if (m.read) 1 else 0)
                    put(Sms.SEEN, 1)
                }
            }.toTypedArray()
            added += context.contentResolver.bulkInsert(Sms.CONTENT_URI, values)
            onProgress(added, missing.size)
        }
        return added
    }
}
