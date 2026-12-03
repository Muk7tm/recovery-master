package com.recoverymaster.app.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import com.recoverymaster.app.R

object Notifications {
    const val CHANNEL = "backup"
    const val BACKUP_ID = 1001
    const val RESTORE_ID = 1002

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Backup & restore", NotificationManager.IMPORTANCE_LOW)
        )
    }

    fun foregroundInfo(context: Context, id: Int, title: String, text: String, done: Int, total: Int): ForegroundInfo {
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_backup)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total, done, total <= 0)
            .build()
        return ForegroundInfo(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
}

/** Shows the progress notification; carries on without it if Android refuses. */
suspend fun CoroutineWorker.trySetForeground(id: Int, title: String, text: String, done: Int = 0, total: Int = 0) {
    try {
        setForeground(Notifications.foregroundInfo(applicationContext, id, title, text, done, total))
    } catch (e: Exception) {
        // e.g. ForegroundServiceStartNotAllowedException when started from the background
    }
}
