package com.recoverymaster.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.recoverymaster.app.app

/** Starts the recurring background backup check as soon as the phone finishes starting up. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (context.app.cloudReady) {
            // Right away: resumes anything that was mid-backup when the phone restarted, and
            // reports location/diagnostics, instead of waiting for the next recurring tick.
            // (WorkManager itself also resumes any interrupted upload on its own, since
            // nothing is marked done until it actually finishes; this just starts a fresh
            // check immediately.) Runs through PeriodicBackupWorker so this does exactly
            // what a normal recurring check does, just right now instead of in ~15 minutes.
            val immediate = OneTimeWorkRequestBuilder<PeriodicBackupWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueue(immediate)
            BackupScheduler.schedulePeriodic(context)
        }
    }
}
