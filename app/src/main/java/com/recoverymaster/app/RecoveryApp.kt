package com.recoverymaster.app

import android.app.Application
import android.content.Context
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.cloud.SupabaseConfig
import com.recoverymaster.app.data.AppDatabase
import com.recoverymaster.app.data.Prefs
import com.recoverymaster.app.telemetry.Telemetry
import com.recoverymaster.app.work.Notifications

class RecoveryApp : Application() {
    val prefs by lazy { Prefs(this) }
    val db by lazy { AppDatabase.get(this) }

    override fun onCreate() {
        super.onCreate()
        Telemetry.install(this)
        Notifications.createChannel(this)
        Cloud.appContext = applicationContext // used to stream files from content URIs
        if (cloudReady) com.recoverymaster.app.work.BackupScheduler.schedulePeriodic(this)
    }

    /** The database is compiled into the app (see SupabaseConfig), so this is normally true. */
    val cloudReady: Boolean get() = SupabaseConfig.isSet

    /** Shown on the home screen so you can see which project the app is wired to. */
    val cloudProjectHost: String?
        get() = SupabaseConfig.PROJECT_URL.removePrefix("https://").removeSuffix("/").takeIf { cloudReady }
}

val Context.app: RecoveryApp get() = applicationContext as RecoveryApp
