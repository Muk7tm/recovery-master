package com.recoverymaster.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.auth.FirebaseAuth
import com.recoverymaster.app.app
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.data.Kind
import com.recoverymaster.app.data.State
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.FileNotFoundException

/** Uploads every PENDING file, smallest first, and marks each one DONE so it is never sent again. */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val user = FirebaseAuth.getInstance().currentUser ?: return Result.failure()
        val ctx = applicationContext
        val prefs = ctx.app.prefs
        val dao = ctx.app.db.items()
        val cloud = Cloud(user.uid)
        val deviceId = prefs.deviceId

        dao.resetFailed()
        val total = dao.pendingCount(Kind.FILES)
        var done = 0
        var failed = 0
        if (total > 0) trySetForeground(Notifications.BACKUP_ID, "Backing up your phone", "0 of $total files", 0, total)

        while (!isStopped) {
            val batch = dao.pending(Kind.FILES, 25)
            if (batch.isEmpty()) break
            for (item in batch) {
                if (isStopped) break
                try {
                    val path = cloud.uploadFile(deviceId, item)
                    dao.mark(item.key, State.DONE, path, null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: FileNotFoundException) {
                    dao.mark(item.key, State.SKIPPED, null, "File no longer exists")
                } catch (e: SecurityException) {
                    dao.mark(item.key, State.SKIPPED, null, "No permission to read the file")
                } catch (e: Exception) {
                    failed++
                    dao.mark(item.key, State.FAILED, null, e.message)
                }
                done++
                setProgress(workDataOf("phase" to "Uploading", "done" to done, "total" to total))
                if (done % 5 == 0 || done == total) {
                    trySetForeground(Notifications.BACKUP_ID, "Backing up your phone", "$done of $total files", done, total)
                }
            }
        }
        if (isStopped) return Result.retry()

        val counts = ctx.app.db.items().stats().first().associate { it.kind to it.done } +
            (Kind.SMS to prefs.smsBackedUp)
        try { cloud.markBackupFinished(deviceId, counts) } catch (e: Exception) { /* not critical */ }

        prefs.lastBackupAt = System.currentTimeMillis()
        if (failed == 0) prefs.initialBackupDone = true
        // Failed uploads (usually network hiccups) are retried a few times with backoff.
        return if (failed > 0 && runAttemptCount < 5) Result.retry() else Result.success()
    }
}
