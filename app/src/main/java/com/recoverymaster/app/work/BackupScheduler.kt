package com.recoverymaster.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.recoverymaster.app.app
import java.util.concurrent.TimeUnit

object BackupScheduler {
    const val BACKUP = "backup"
    const val RESTORE = "restore"
    const val TAG_SCAN = "scan"
    const val TAG_UPLOAD = "upload"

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
        restoreKey: String? = null,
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
                    RestoreWorker.KEY to restoreKey,
                )
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(RESTORE, ExistingWorkPolicy.KEEP, req)
    }
}
