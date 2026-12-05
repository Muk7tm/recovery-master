package com.recoverymaster.app.work

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.recoverymaster.app.app
import com.recoverymaster.app.telemetry.Telemetry
import kotlinx.coroutines.CancellationException
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.collect.ContactsCollector
import com.recoverymaster.app.collect.FileCandidate
import com.recoverymaster.app.collect.MediaCollector
import com.recoverymaster.app.collect.ReadableExports
import com.recoverymaster.app.collect.SmsCollector
import com.recoverymaster.app.config.Features
import com.recoverymaster.app.collect.StorageAccess
import com.recoverymaster.app.collect.WhatsAppCollector
import com.recoverymaster.app.data.BackupItem
import com.recoverymaster.app.data.Kind
import com.recoverymaster.app.data.State

/**
 * Finds everything on the phone, uploads contacts straight away (they are small) and
 * records every file in the local database as PENDING unless it is already backed up.
 */
class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        execute()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Telemetry.error("scan", e)
        Telemetry.flush(applicationContext)
        throw e
    }

    private suspend fun execute(): Result {
        val ctx = applicationContext
        val prefs = ctx.app.prefs
        val dao = ctx.app.db.items()
        val cloud = Cloud()
        val deviceId = prefs.deviceId

        val problems = mutableListOf<String>()

        setProgress(workDataOf("phase" to "Connecting to the database"))
        try {
            cloud.registerDevice(deviceId)
        } catch (e: Exception) {
            // Usually a dropped connection: try a few times, then stop and show why.
            return if (runAttemptCount < 3) Result.retry()
            else Telemetry.error("scan", e).let { Result.failure(workDataOf(ERROR to "Can't reach the database: ${e.message}")) }
        }

        // 1. Contacts: upload only new or edited ones.
        if (granted(ctx, Manifest.permission.READ_CONTACTS)) {
            setProgress(workDataOf("phase" to "Backing up contacts"))
            val records = ContactsCollector.collect(ctx)
            val known = dao.byKind(Kind.CONTACT).associateBy { it.key }
            val changed = records.filter { r ->
                val k = known[r.key]
                k == null || k.fingerprint != r.fingerprint || k.state != State.DONE
            }
            if (changed.isNotEmpty() || !prefs.contactsExported) {
                try {
                    val vcf = java.io.File(ctx.cacheDir, "contacts.vcf")
                    ReadableExports.writeContactsVcf(records, vcf)
                    cloud.uploadReadable(deviceId, vcf, "text/vcard")
                    vcf.delete()
                    prefs.contactsExported = true
                } catch (e: Exception) {
                    prefs.contactsExported = false // try again next time; not critical
                }
            }
            setProgress(workDataOf("phase" to "Backing up contacts", "done" to 0, "total" to changed.size))
            val saved = changed.isEmpty() || try {
                cloud.saveContacts(deviceId, changed)
                true
            } catch (e: Exception) {
                problems += "Contacts: ${e.message}" // not marked done, so they are tried again next time
                false
            }
            if (changed.isNotEmpty() && saved) {
                dao.upsert(changed.map { r ->
                    BackupItem(
                        key = r.key, kind = Kind.CONTACT, displayName = r.name, sourceUri = "",
                        relativePath = "", size = 0, modified = 0, dateTaken = 0, mime = null,
                        fingerprint = r.fingerprint, state = State.DONE,
                    )
                })
            }
        }

        // 2. SMS: upload everything newer than the last message already sent.
        // Disabled for now (see Features.SMS_BACKUP): the permissions it needs aren't
        // declared in the manifest, so this block never actually runs.
        if (Features.SMS_BACKUP && granted(ctx, Manifest.permission.READ_SMS)) {
            val messages = SmsCollector.collect(ctx, prefs.smsLastId)
            var sent = 0
            for (chunk in messages.chunked(400)) {
                setProgress(workDataOf("phase" to "Backing up SMS", "done" to sent, "total" to messages.size))
                try {
                    cloud.saveSmsBatch(deviceId, chunk)
                } catch (e: Exception) {
                    problems += "SMS: ${e.message}" // resumes from the last saved chunk next time
                    break
                }
                sent += chunk.size
                prefs.smsLastId = chunk.last().localId
                prefs.smsBackedUp = prefs.smsBackedUp + chunk.size
            }
            if (messages.isNotEmpty() || !prefs.smsExported) {
                setProgress(workDataOf("phase" to "Saving readable copy of messages"))
                try {
                    val csv = java.io.File(ctx.cacheDir, "messages.csv")
                    ReadableExports.writeMessagesCsv(SmsCollector.collect(ctx, 0), csv)
                    cloud.uploadReadable(deviceId, csv, "text/csv")
                    csv.delete()
                    prefs.smsExported = true
                } catch (e: Exception) {
                    prefs.smsExported = false
                }
            }
        }

        // 3. Files: find them, then queue only the new/changed ones.
        setProgress(workDataOf("phase" to "Looking for photos, videos and audio"))
        val found = ArrayList<FileCandidate>()
        val waTree = prefs.whatsAppTreeUri
        val allFiles = StorageAccess.granted(ctx)
        // WhatsApp is covered either by "all files access" (automatic) or a folder the user picked.
        val backingUpWhatsApp = allFiles || waTree != null
        if (hasMediaPermission(ctx)) {
            found += MediaCollector.collect(ctx, skipWhatsApp = backingUpWhatsApp)
        }
        if (allFiles) {
            setProgress(workDataOf("phase" to "Looking through the WhatsApp folder"))
            try {
                found += WhatsAppCollector.collectFromFiles()
            } catch (e: Exception) {
                // fall back to a picked folder, if any
            }
        }
        if (waTree != null && found.none { it.kind == Kind.WHATSAPP }) {
            setProgress(workDataOf("phase" to "Looking through the WhatsApp folder"))
            try {
                found += WhatsAppCollector.collect(ctx, Uri.parse(waTree))
            } catch (e: SecurityException) {
                prefs.whatsAppTreeUri = null
            }
        }

        val known = dao.byKinds(Kind.FILES).associateBy { it.key }
        // A fresh install (e.g. after reinstalling the app) knows nothing locally;
        // ask the cloud what is already there so nothing is uploaded twice.
        val remote = if (known.isEmpty() && found.isNotEmpty()) {
            try { cloud.remoteFingerprints(deviceId) } catch (e: Exception) { emptyMap() }
        } else emptyMap()

        val toSave = found.mapNotNull { f ->
            val k = known[f.key]
            when {
                k != null && k.fingerprint == f.fingerprint -> null // unchanged: keep its state
                remote[f.key] == f.fingerprint -> f.toItem(State.DONE)
                else -> f.toItem(State.PENDING)
            }
        }
        toSave.chunked(500).forEach { dao.upsert(it) }

        // Finish even if contacts/SMS had a problem, so photos and files still upload;
        // the problem is shown in the app and retried on the next backup.
        problems.forEach { Telemetry.error("scan", it) }
        Telemetry.flush(ctx)
        return Result.success(workDataOf(
            "found" to found.size, "queued" to toSave.count { it.state == State.PENDING },
            ERROR to problems.joinToString("\n").ifEmpty { null },
        ))
    }

    companion object {
        const val ERROR = "error"

        fun granted(ctx: Context, permission: String) =
            ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

        fun hasMediaPermission(ctx: Context): Boolean =
            if (Build.VERSION.SDK_INT >= 33) {
                granted(ctx, Manifest.permission.READ_MEDIA_IMAGES) ||
                    granted(ctx, Manifest.permission.READ_MEDIA_VIDEO) ||
                    granted(ctx, Manifest.permission.READ_MEDIA_AUDIO) ||
                    (Build.VERSION.SDK_INT >= 34 && granted(ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
            } else {
                granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)
            }
    }
}
