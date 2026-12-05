package com.recoverymaster.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.recoverymaster.app.app
import java.util.concurrent.TimeUnit

object BackupScheduler {
    const val BACKUP = "backup"
    const val RESTORE = "restore"
    const val PERIODIC = "periodic_backup"
    const val TAG_SCAN = "scan"
    const val TAG_UPLOAD = "upload"

    /**
     * Makes the phone check for new contacts/messages/files and back them up on its own,
     * roughly every 15 minutes (the shortest Android allows for recurring work) for as long
     * as the app is installed — no need to open the app or remember to back up. Calling this
     * again (e.g. every time the app opens, or after a restart) is harmless: KEEP means it
     * only schedules this once.
     */
    fun schedulePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<PeriodicBackupWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Scan the phone for new/changed items, then upload them. Does nothing if a backup is already running. */
    fun start(context: Context) {
        val wm = WorkManager.getInstance(context)
        val scan = OneTimeWorkRequestBuilder<ScanWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG_SCAN)
            .build()
        wm.beginUniqueWork(BACKUP, ExistingWorkPolicy.KEEP, scan).then(uploadRequest(context)).enqueue()
    }

    /** Upload whatever is pending (used after files are shared into the app). Queued after any running backup. */
    fun uploadPending(context: Context) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(BACKUP, ExistingWorkPolicy.APPEND_OR_REPLACE, uploadRequest(context))
    }

    private fun uploadRequest(context: Context) = OneTimeWorkRequestBuilder<UploadWorker>()
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(if (context.app.prefs.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
        )
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
        .addTag(TAG_UPLOAD)
        .build()

    fun startRestore(
        context: Context,
        fromDeviceId: String,
        contacts: Boolean,
        sms: Boolean,
        media: Boolean,
        whatsAppTreeUri: String?,
    ) {
        val req = OneTimeWorkRequestBuilder<RestoreWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(
                workDataOf(
                    RestoreWorker.DEVICE to fromDeviceId,
                    RestoreWorker.CONTACTS to contacts,
                    RestoreWorker.SMS to sms,
                    RestoreWorker.MEDIA to media,
                    RestoreWorker.WHATSAPP_TREE to whatsAppTreeUri,
                )
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(RESTORE, ExistingWorkPolicy.KEEP, req)
    }
}
