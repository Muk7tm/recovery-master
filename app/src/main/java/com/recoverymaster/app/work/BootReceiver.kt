package com.recoverymaster.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.recoverymaster.app.app

/** Starts the recurring background backup check as soon as the phone finishes starting up. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (context.app.cloudReady) BackupScheduler.schedulePeriodic(context)
    }
}
