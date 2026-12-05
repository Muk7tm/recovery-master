package com.recoverymaster.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.recoverymaster.app.app

/** Starts the recurring background backup check as soon as the phone finishes starting up. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (context.app.cloudReady) {
            // Right away: resumes anything that was mid-backup when the phone restarted.
            // (WorkManager itself also resumes any interrupted upload on its own, since
            // nothing is marked done until it actually finishes; this just makes sure a
            // fresh check starts immediately instead of waiting for the next recurring tick.)
            BackupScheduler.start(context)
            BackupScheduler.schedulePeriodic(context)
        }
    }
}
