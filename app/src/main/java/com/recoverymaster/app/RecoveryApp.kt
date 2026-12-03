package com.recoverymaster.app

import android.app.Application
import android.content.Context
import com.google.firebase.FirebaseApp
import com.recoverymaster.app.cloud.CloudConfig
import com.recoverymaster.app.data.AppDatabase
import com.recoverymaster.app.data.Prefs
import com.recoverymaster.app.work.Notifications

class RecoveryApp : Application() {
    val prefs by lazy { Prefs(this) }
    val db by lazy { AppDatabase.get(this) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannel(this)
        // A google-services.json built into the APK initializes Firebase automatically.
        // Otherwise use the project the user connected on the "Connect cloud" screen.
        if (FirebaseApp.getApps(this).isEmpty()) {
            CloudConfig.load(this)?.let { FirebaseApp.initializeApp(this, it.toOptions()) }
        }
    }

    /** Connects to the user's Firebase project for this and every later launch. */
    fun connectCloud(config: CloudConfig) {
        CloudConfig.save(this, config)
        if (FirebaseApp.getApps(this).isEmpty()) FirebaseApp.initializeApp(this, config.toOptions())
    }

    val firebaseConfigured: Boolean
        get() = FirebaseApp.getApps(this).isNotEmpty()

    /** Project id when it was connected inside the app (null when built into the APK). */
    val connectedProjectId: String?
        get() = CloudConfig.load(this)?.projectId
}

val Context.app: RecoveryApp get() = applicationContext as RecoveryApp
