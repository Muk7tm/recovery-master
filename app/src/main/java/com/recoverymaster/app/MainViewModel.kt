package com.recoverymaster.app

import android.app.Application
import android.content.Intent
import android.location.Location
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.cloud.DeviceSummary
import com.recoverymaster.app.collect.LocationCollector
import com.recoverymaster.app.data.BackupKey
import com.recoverymaster.app.data.KindStats
import com.recoverymaster.app.work.BackupScheduler
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val ctx = application
    val prefs = ctx.app.prefs
    val cloudReady = ctx.app.cloudReady
    val cloudProjectId = ctx.app.cloudProjectHost

    var backupKey by mutableStateOf(prefs.backupKey); private set
    var keyBusy by mutableStateOf(false); private set
    var keyError by mutableStateOf<String?>(null); private set

    var location by mutableStateOf<Location?>(null); private set
    var locationStatus by mutableStateOf("Not recorded yet"); private set

    var whatsAppFolder by mutableStateOf(prefs.whatsAppTreeUri); private set
    var syncOnOpen by mutableStateOf(prefs.syncOnOpen); private set
    var wifiOnly by mutableStateOf(prefs.wifiOnly); private set

    var devices by mutableStateOf<List<DeviceSummary>>(emptyList()); private set
    var devicesLoading by mutableStateOf(false); private set
    var devicesError by mutableStateOf<String?>(null); private set
    /** Which backup key the Restore screen is viewing (defaults to this phone's own). */
    var restoreKey by mutableStateOf(prefs.backupKey); private set
    var restoreKeyError by mutableStateOf<String?>(null); private set

    val stats: StateFlow<List<KindStats>> =
        ctx.app.db.items().stats().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val wm = WorkManager.getInstance(ctx)
    val backupWork: StateFlow<List<WorkInfo>> = wm.getWorkInfosForUniqueWorkFlow(BackupScheduler.BACKUP)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val restoreWork: StateFlow<List<WorkInfo>> = wm.getWorkInfosForUniqueWorkFlow(BackupScheduler.RESTORE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var openHandled = false

    // ---- Cloud database ----

    /** Forgets the backup key and the connected project on this phone (the cloud data stays). */
    fun disconnect() {
        wm.cancelUniqueWork(BackupScheduler.BACKUP)
        prefs.backupKey = null
        prefs.initialBackupDone = false
        prefs.smsLastId = 0
        prefs.smsBackedUp = 0
        prefs.contactsExported = false
        prefs.smsExported = false
        ctx.app.db.clearAllTables() // blocking on purpose: the app closes right after
    }

    // ---- Backup key (instead of an account) ----

    /**
     * Called on launch. When the cloud is already built into the app, there is nothing to
     * set up: a backup key is created automatically the first time, so the app goes straight
     * to backing up with no screens to tap through.
     */
    fun autoSetup() {
        if (cloudReady && backupKey == null) createNewBackup()
    }

    /** Makes a new key (used automatically on first launch). */
    fun createNewBackup() {
        val key = BackupKey.generate()
        prefs.backupKey = key
        backupKey = key
        restoreKey = key
    }

    /** After a reset: type the key of the existing backup. */
    fun useExistingKey(input: String) {
        keyError = null
        val key = BackupKey.normalize(input)
        if (key == null) {
            keyError = "A backup key has 32 letters and numbers, like ABCD-EFGH-…"
            return
        }
        keyBusy = true
        viewModelScope.launch {
            try {
                if (Cloud(key).exists()) {
                    prefs.backupKey = key
                    backupKey = key
                } else {
                    keyError = "No backup found with this key in this Firebase project."
                }
            } catch (e: Exception) {
                keyError = "Could not check the key: ${e.localizedMessage}"
            } finally {
                keyBusy = false
            }
        }
    }

    // ---- Every time the app opens ----

    /**
     * Called once per app launch, after the permission prompt.
     * Logs where the phone is, then runs the first full backup or, later, a quick
     * sync of only what is new since last time.
     */
    fun onAppOpened() {
        if (openHandled || backupKey == null) return
        openHandled = true
        recordLocation()
        if (!prefs.initialBackupDone || prefs.syncOnOpen) BackupScheduler.start(ctx)
    }

    fun recordLocation() {
        val key = backupKey ?: return
        if (!LocationCollector.hasPermission(ctx)) {
            locationStatus = "Location permission not granted"
            return
        }
        locationStatus = "Getting location…"
        viewModelScope.launch {
            val loc = LocationCollector.current(ctx)
            if (loc == null) {
                locationStatus = "Location unavailable (is location turned on?)"
                return@launch
            }
            location = loc
            locationStatus = "Saving to cloud…"
            locationStatus = try {
                Cloud(key).saveLocation(prefs.deviceId, loc)
                "Saved to cloud"
            } catch (e: Exception) {
                "Could not save: ${e.localizedMessage}"
            }
        }
    }

    fun backupNow() = BackupScheduler.start(ctx)

    // ---- Settings ----

    fun setWhatsAppFolder(uri: Uri) {
        ctx.contentResolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        prefs.whatsAppTreeUri = uri.toString()
        whatsAppFolder = uri.toString()
    }

    fun updateSyncOnOpen(v: Boolean) { prefs.syncOnOpen = v; syncOnOpen = v }
    fun updateWifiOnly(v: Boolean) { prefs.wifiOnly = v; wifiOnly = v }

    // ---- Restore / find phone ----

    /** View a different phone's backup by typing its key (e.g. to restore after a reset). */
    fun useRestoreKey(input: String) {
        val key = BackupKey.normalize(input)
        if (key == null) { restoreKeyError = "A backup key has 32 letters and numbers."; return }
        restoreKeyError = null
        restoreKey = key
        loadDevices()
    }

    fun loadDevices() {
        val key = restoreKey ?: backupKey ?: return
        devicesLoading = true
        devicesError = null
        viewModelScope.launch {
            try {
                devices = Cloud(key).devices()
            } catch (e: Exception) {
                devicesError = e.localizedMessage
            } finally {
                devicesLoading = false
            }
        }
    }

    fun startRestore(deviceId: String, contacts: Boolean, sms: Boolean, media: Boolean, whatsAppTree: Uri?) {
        whatsAppTree?.let {
            ctx.contentResolver.takePersistableUriPermission(
                it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        BackupScheduler.startRestore(ctx, deviceId, contacts, sms, media, whatsAppTree?.toString(), restoreKey)
    }
}
