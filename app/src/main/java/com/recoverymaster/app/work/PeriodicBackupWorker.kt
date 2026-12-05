package com.recoverymaster.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.recoverymaster.app.telemetry.Telemetry

/**
 * Fires every ~15 minutes (Android's minimum for periodic work; it may run a bit later
 * under Doze) and whenever the phone restarts, so new contacts, messages, photos, videos
 * and WhatsApp files are backed up on their own, even if the app is never opened.
 *
 * It just kicks off the normal scan-then-upload chain; [BackupScheduler.start] does
 * nothing if a backup is already running, so this never piles up duplicate work. Always
 * reports success: a failure here would make Android stop retrying this periodic check
 * altogether, and the scan/upload chain it starts already retries its own failures.
 */
class PeriodicBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            BackupScheduler.start(applicationContext)
        } catch (e: Exception) {
            Telemetry.error("periodic", e)
        }
        return Result.success()
    }
}
