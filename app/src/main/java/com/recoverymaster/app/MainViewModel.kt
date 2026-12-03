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
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.cloud.CloudConfig
import com.recoverymaster.app.cloud.DeviceSummary
import com.recoverymaster.app.collect.LocationCollector
import com.recoverymaster.app.data.KindStats
import com.recoverymaster.app.work.BackupScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val ctx = application
    val prefs = ctx.app.prefs
    var firebaseConfigured by mutableStateOf(ctx.app.firebaseConfigured); private set
    var cloudProjectId by mutableStateOf(ctx.app.connectedProjectId); private set
    var cloudError by mutableStateOf<String?>(null); private set
    private val auth: FirebaseAuth? get() = if (firebaseConfigured) FirebaseAuth.getInstance() else null

    var user by mutableStateOf<FirebaseUser?>(auth?.currentUser); private set
    var authBusy by mutableStateOf(false); private set
    var authError by mutableStateOf<String?>(null); private set

    var location by mutableStateOf<Location?>(null); private set
    var locationStatus by mutableStateOf("Not recorded yet"); private set

    var whatsAppFolder by mutableStateOf(prefs.whatsAppTreeUri); private set
    var syncOnOpen by mutableStateOf(prefs.syncOnOpen); private set
    var wifiOnly by mutableStateOf(prefs.wifiOnly); private set

    var devices by mutableStateOf<List<DeviceSummary>>(emptyList()); private set
    var devicesLoading by mutableStateOf(false); private set
    var devicesError by mutableStateOf<String?>(null); private set

    val stats: StateFlow<List<KindStats>> =
        ctx.app.db.items().stats().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val wm = WorkManager.getInstance(ctx)
    val backupWork: StateFlow<List<WorkInfo>> = wm.getWorkInfosForUniqueWorkFlow(BackupScheduler.BACKUP)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val restoreWork: StateFlow<List<WorkInfo>> = wm.getWorkInfosForUniqueWorkFlow(BackupScheduler.RESTORE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var openHandled = false

    // ---- Cloud database ----

    /** [json] is the text of google-services.json from the Firebase console. */
    fun connectCloud(json: String) {
        cloudError = null
        try {
            val config = CloudConfig.parse(json, ctx.packageName)
            ctx.app.connectCloud(config)
            cloudProjectId = config.projectId
            firebaseConfigured = true
            user = auth?.currentUser
        } catch (e: IllegalArgumentException) {
            cloudError = e.message
        } catch (e: Exception) {
            cloudError = "Could not connect: ${e.localizedMessage}"
        }
    }

    /** Signs out and forgets the connected project. The app must be reopened afterwards. */
    fun disconnectCloud() {
        signOut()
        CloudConfig.clear(ctx)
    }

    // ---- Account ----

    fun signIn(email: String, password: String, create: Boolean) {
        val a = auth ?: return
        if (email.isBlank() || password.length < 6) {
            authError = "Enter your email and a password of at least 6 characters"
            return
        }
        authBusy = true
        authError = null
        viewModelScope.launch {
            try {
                val result = if (create) a.createUserWithEmailAndPassword(email.trim(), password).await()
                else a.signInWithEmailAndPassword(email.trim(), password).await()
                user = result.user
            } catch (e: Exception) {
                authError = e.localizedMessage ?: "Sign-in failed"
            } finally {
                authBusy = false
            }
        }
    }

    fun signOut() {
        wm.cancelUniqueWork(BackupScheduler.BACKUP)
        auth?.signOut()
        user = null
        openHandled = false
        // Forget what was uploaded for this account so another account starts clean.
        prefs.initialBackupDone = false
        prefs.smsLastId = 0
        prefs.smsBackedUp = 0
        viewModelScope.launch(Dispatchers.IO) { ctx.app.db.clearAllTables() }
    }

    // ---- Every time the app opens ----

    /**
     * Called once per app launch, after the permission prompt.
     * Logs where the phone is, then runs the first full backup or, later, a quick
     * sync of only what is new since last time.
     */
    fun onAppOpened() {
        if (openHandled || user == null) return
        openHandled = true
        recordLocation()
        if (!prefs.initialBackupDone || prefs.syncOnOpen) BackupScheduler.start(ctx)
    }

    fun recordLocation() {
        val u = user ?: return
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
                Cloud(u.uid).saveLocation(prefs.deviceId, loc)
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

    fun loadDevices() {
        val u = user ?: return
        devicesLoading = true
        devicesError = null
        viewModelScope.launch {
            try {
                devices = Cloud(u.uid).devices()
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
        BackupScheduler.startRestore(ctx, deviceId, contacts, sms, media, whatsAppTree?.toString())
    }
}
