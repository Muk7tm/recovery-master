package com.recoverymaster.app.telemetry

import android.Manifest
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.recoverymaster.app.app
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.config.Features
import com.recoverymaster.app.collect.StorageAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.TimeZone

/**
 * Diagnostics for you, the owner, so later versions can be made better: the phone's
 * hardware/software details, crashes, and errors. Nothing from your contacts, messages
 * or files is included (see [redact]).
 *
 * Crashes and errors are written to a small file on the phone first (so they survive a crash
 * or no signal) and sent to the `app_events` table the next time the app can reach the
 * database. Everything here is best-effort: telemetry never throws and never blocks a backup.
 */
object Telemetry {
    private const val FILE = "telemetry_queue.jsonl"
    private const val MAX_EVENTS = 200
    private val fileLock = Any()
    private val flushMutex = Mutex()
    @Volatile private var appContext: Context? = null
    @Volatile private var appVersion = "?"

    /** Call once from Application.onCreate: records uncaught crashes, then lets Android handle them as usual. */
    fun install(app: Application) {
        appContext = app.applicationContext
        appVersion = runCatching {
            val p = app.packageManager.getPackageInfo(app.packageName, 0)
            "${p.versionName} (${p.longVersionCode})"
        }.getOrDefault("?")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { enqueue("crash", "thread:${thread.name}", "${e.javaClass.simpleName}: ${e.message}", stackOf(e)) }
            previous?.uncaughtException(thread, e)
        }
    }

    fun error(tag: String, t: Throwable) =
        runCatching { enqueue("error", tag, "${t.javaClass.simpleName}: ${t.message}", stackOf(t)) }.let { }

    fun error(tag: String, message: String) =
        runCatching { enqueue("error", tag, message, null) }.let { }

    private fun enqueue(level: String, tag: String, message: String, stack: String?) {
        val ctx = appContext ?: return
        val o = JSONObject()
            .put("time", System.currentTimeMillis()).put("level", level).put("tag", tag)
            .put("message", redact(message).take(500))
            .put("stack", stack?.take(6000) ?: JSONObject.NULL)
            .put("app_version", appVersion)
        synchronized(fileLock) {
            val f = File(ctx.filesDir, FILE)
            val lines = if (f.exists()) f.readLines().filter { it.isNotBlank() } else emptyList()
            f.writeText((lines + o.toString()).takeLast(MAX_EVENTS).joinToString("\n") + "\n")
        }
    }

    /** Sends the device details and any queued crashes/errors. Safe to call any time; never throws. */
    suspend fun report(ctx: Context) {
        try {
            withContext(Dispatchers.IO) {
                recordProcessExits(ctx)
                val deviceId = ctx.app.prefs.deviceId
                val cloud = Cloud()
                runCatching { cloud.sendDeviceInfo(deviceId, deviceInfo(ctx)) }
                // Also updates the phone's location here, not just when the app is opened,
                // so "last known location" keeps refreshing on its own — including after the
                // phone is lost, for as long as it has a connection (see recordLocation below).
                runCatching {
                    com.recoverymaster.app.collect.LocationCollector.current(ctx)?.let { loc -> cloud.saveLocation(deviceId, loc) }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) { }
        flush(ctx)
    }

    /** Uploads queued events; whatever can't be sent now stays queued for next time. */
    suspend fun flush(ctx: Context) {
        try {
            flushMutex.withLock {
                withContext(Dispatchers.IO) {
                    val f = File(ctx.filesDir, FILE)
                    val lines = synchronized(fileLock) { if (f.exists()) f.readLines().filter { it.isNotBlank() } else emptyList() }
                    if (lines.isEmpty()) return@withContext
                    val deviceId = ctx.app.prefs.deviceId
                    val cloud = Cloud()
                    for (chunk in lines.chunked(100)) {
                        cloud.sendEvents(chunk.map { JSONObject(it).put("device_id", deviceId) })
                        synchronized(fileLock) {
                            val rest = f.readLines().filter { it.isNotBlank() }.toMutableList()
                            chunk.forEach { rest.remove(it) }
                            f.writeText(if (rest.isEmpty()) "" else rest.joinToString("\n") + "\n")
                        }
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) { }
    }

    /** Android remembers why earlier runs of the app died (killed for memory, ANR, native crash…). */
    private fun recordProcessExits(ctx: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        val prefs = ctx.app.prefs
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return
        val seen = prefs.telemetryExitSeen
        var newest = seen
        am.getHistoricalProcessExitReasons(null, 0, 10).filter { it.timestamp > seen }.forEach { r ->
            newest = maxOf(newest, r.timestamp)
            val name = when (r.reason) {
                ApplicationExitInfo.REASON_ANR -> "ANR"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAILURE"
                ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                else -> null // normal exits and Java crashes (already recorded with a stack)
            }
            if (name != null) {
                enqueue("exit", "process-exit",
                    "$name at ${r.timestamp}, importance=${r.importance}, rss=${r.rss / (1024 * 1024)}MB, ${r.description.orEmpty()}", null)
            }
        }
        prefs.telemetryExitSeen = newest
    }

    /** The phone's address on its own network (Wi-Fi/mobile). The public IP is added by the database. */
    private fun localIps(cm: ConnectivityManager?): List<String> = runCatching {
        cm?.activeNetwork?.let { cm.getLinkProperties(it) }?.linkAddresses
            ?.mapNotNull { it.address.hostAddress?.substringBefore('%') }.orEmpty()
    }.getOrDefault(emptyList())

    private fun deviceInfo(ctx: Context): JSONObject {
        val dm = ctx.resources.displayMetrics
        val mem = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it) }
        val data = StatFs(Environment.getDataDirectory().path)
        val battery = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100) }
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val pm = ctx.getSystemService(PowerManager::class.java)
        val prefs = ctx.app.prefs
        val perms = listOfNotNull(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_SMS.takeIf { Features.SMS_BACKUP },
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.POST_NOTIFICATIONS,
        )
        return JSONObject()
            .put("collected_at", System.currentTimeMillis())
            .put("app_version", appVersion)
            .put("hardware", JSONObject()
                .put("manufacturer", Build.MANUFACTURER).put("brand", Build.BRAND).put("model", Build.MODEL)
                .put("device", Build.DEVICE).put("product", Build.PRODUCT).put("board", Build.BOARD)
                .put("hardware", Build.HARDWARE)
                .put("soc", if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else JSONObject.NULL)
                .put("abis", JSONArray(Build.SUPPORTED_ABIS.toList()))
                .put("cpu_cores", Runtime.getRuntime().availableProcessors())
                .put("ram_total_mb", mem.totalMem / (1024 * 1024)).put("ram_free_mb", mem.availMem / (1024 * 1024))
                .put("low_memory", mem.lowMemory)
                .put("storage_total_gb", data.totalBytes / 1e9).put("storage_free_gb", data.availableBytes / 1e9)
                .put("screen", "${dm.widthPixels}x${dm.heightPixels} @${dm.densityDpi}dpi"))
            .put("software", JSONObject()
                .put("android", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT)
                .put("security_patch", Build.VERSION.SECURITY_PATCH).put("build", Build.DISPLAY)
                .put("fingerprint", Build.FINGERPRINT)
                .put("locale", Locale.getDefault().toLanguageTag()).put("timezone", TimeZone.getDefault().id))
            .put("state", JSONObject()
                .put("battery_percent", level ?: JSONObject.NULL)
                .put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
                .put("power_save", pm?.isPowerSaveMode ?: JSONObject.NULL)
                .put("battery_optimization_ignored", pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: JSONObject.NULL)
                .put("network", when {
                    caps == null -> "none"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                    else -> "other"
                })
                .put("metered", cm?.isActiveNetworkMetered ?: JSONObject.NULL)
                .put("local_ips", JSONArray(localIps(cm)))
                .put("carrier", ctx.getSystemService(TelephonyManager::class.java)?.networkOperatorName?.ifBlank { null } ?: JSONObject.NULL)
                .put("all_files_access", StorageAccess.granted(ctx))
                .put("permissions", JSONObject().also { j ->
                    perms.forEach { p -> j.put(p.substringAfterLast('.'), ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED) }
                })
                .put("initial_backup_done", prefs.initialBackupDone).put("wifi_only", prefs.wifiOnly)
                .put("sms_backed_up", if (Features.SMS_BACKUP) prefs.smsBackedUp else JSONObject.NULL))
    }
}
