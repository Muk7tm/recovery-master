package com.recoverymaster.app.work

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.recoverymaster.app.app
import com.recoverymaster.app.telemetry.Telemetry
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.data.Kind
import com.recoverymaster.app.restore.ContactsRestorer
import com.recoverymaster.app.restore.MediaRestorer
import com.recoverymaster.app.config.Features
import com.recoverymaster.app.restore.SmsRestorer
import com.recoverymaster.app.restore.WhatsAppRestorer
import kotlinx.coroutines.CancellationException

class RestoreWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        execute()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Telemetry.error("restore", e)
        Telemetry.flush(applicationContext)
        throw e
    }

    private suspend fun execute(): Result {
        val deviceId = inputData.getString(DEVICE) ?: return Result.failure()
        val ctx = applicationContext
        val cloud = Cloud()
        val summary = mutableListOf<String>()

        trySetForeground(Notifications.RESTORE_ID, "Restoring your backup", "Starting…")

        if (inputData.getBoolean(CONTACTS, false)) {
            setProgress(workDataOf("phase" to "Restoring contacts"))
            val added = ContactsRestorer.restore(ctx, cloud.contacts(deviceId))
            summary += "$added contacts added"
        }

        if (Features.SMS_BACKUP && inputData.getBoolean(SMS, false)) {
            if (SmsRestorer.isDefaultSmsApp(ctx)) {
                setProgress(workDataOf("phase" to "Restoring SMS"))
                val added = SmsRestorer.restore(ctx, cloud.sms(deviceId)) { done, total ->
                    setProgress(workDataOf("phase" to "Restoring SMS", "done" to done, "total" to total))
                }
                summary += "$added SMS added"
            } else {
                summary += "SMS skipped (Recovery Master was not the default SMS app)"
            }
        }

        val wantMedia = inputData.getBoolean(MEDIA, false)
        val waTree = inputData.getString(WHATSAPP_TREE)
        if (wantMedia || waTree != null) {
            val files = cloud.files(deviceId)
            val media = if (wantMedia) files.filter { it.kind in Kind.MEDIA || it.kind == Kind.WHATSAPP_EXPORT } else emptyList()
            val whatsapp = if (waTree != null) files.filter { it.kind == Kind.WHATSAPP } else emptyList()
            // Chat databases first so they are in place even if the media takes a long time.
            val ordered = media + whatsapp.sortedBy { if (it.relativePath.startsWith("Databases")) 0 else 1 }
            val total = ordered.size
            var restored = 0
            var failed = 0
            val mediaRestorer = MediaRestorer(ctx, cloud)
            val waRestorer = waTree?.let { WhatsAppRestorer(ctx, cloud, Uri.parse(it)) }

            ordered.forEachIndexed { i, f ->
                if (isStopped) return Result.retry()
                try {
                    val wrote = if (f.kind == Kind.WHATSAPP) waRestorer!!.restore(f) else mediaRestorer.restore(f)
                    if (wrote) restored++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                }
                setProgress(workDataOf("phase" to "Restoring files", "done" to i + 1, "total" to total))
                if (i % 5 == 0 || i + 1 == total) {
                    trySetForeground(Notifications.RESTORE_ID, "Restoring your backup", "${i + 1} of $total files", i + 1, total)
                }
            }
            summary += "$restored files restored"
            if (failed > 0) summary += "$failed failed (run restore again to retry them)"
        }

        return Result.success(workDataOf(SUMMARY to summary.joinToString(", ")))
    }

    companion object {
        const val DEVICE = "device"
        const val CONTACTS = "contacts"
        const val SMS = "sms"
        const val MEDIA = "media"
        const val WHATSAPP_TREE = "whatsapp_tree"
        const val SUMMARY = "summary"
    }
}
