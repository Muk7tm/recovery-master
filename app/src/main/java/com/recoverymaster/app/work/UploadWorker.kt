package com.recoverymaster.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.recoverymaster.app.app
import com.recoverymaster.app.telemetry.Telemetry
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.data.Kind
import com.recoverymaster.app.data.State
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.FileNotFoundException

/**
 * Uploads every PENDING file — photos first, then videos, then everything else (WhatsApp
 * files, audio), smallest first within each group — and marks each one DONE so it is never
 * sent again. Deliberately never shows a notification or runs as a foreground service: nothing
 * is marked done until it's actually confirmed saved, so if Android stops this for running
 * too long in the background, it just picks up where it left off on the next ~15-minute
 * check — a very large first backup completes gradually across several checks instead of
 * all at once, rather than losing anything.
 */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        execute()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Telemetry.error("upload", e)
        Telemetry.flush(applicationContext)
        throw e
    }

    private suspend fun execute(): Result {
        val ctx = applicationContext
        val prefs = ctx.app.prefs
        val dao = ctx.app.db.items()
        val cloud = Cloud()
        val deviceId = prefs.deviceId

        dao.resetFailed()
        val total = dao.pendingCount(Kind.FILES)
        var done = 0
        var failed = 0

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
                    if (failed <= 5) Telemetry.error("upload", e) // a few samples per run, not thousands
                    dao.mark(item.key, State.FAILED, null, e.message)
                }
                done++
                setProgress(workDataOf("phase" to "Uploading", "done" to done, "total" to total))
            }
        }
        if (isStopped) return Result.retry()

        val counts = ctx.app.db.items().stats().first().associate { it.kind to it.done } +
            (Kind.SMS to prefs.smsBackedUp) // always 0 while Features.SMS_BACKUP is off
        try { cloud.markBackupFinished(deviceId, counts) } catch (e: Exception) { /* not critical */ }

        prefs.lastBackupAt = System.currentTimeMillis()
        if (failed == 0) prefs.initialBackupDone = true
        Telemetry.flush(ctx)
        // Failed uploads (usually network hiccups) are retried a few times with backoff.
        return if (failed > 0 && runAttemptCount < 5) Result.retry() else Result.success()
    }
}
