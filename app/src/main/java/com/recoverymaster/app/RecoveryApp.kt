package com.recoverymaster.app

import android.app.Application
import android.content.Context
import com.google.firebase.FirebaseApp
import com.recoverymaster.app.data.AppDatabase
import com.recoverymaster.app.data.Prefs
import com.recoverymaster.app.work.Notifications

class RecoveryApp : Application() {
    val prefs by lazy { Prefs(this) }
    val db by lazy { AppDatabase.get(this) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannel(this)
    }

    /** True when app/google-services.json was present at build time. */
    val firebaseConfigured: Boolean
        get() = FirebaseApp.getApps(this).isNotEmpty()
}

val Context.app: RecoveryApp get() = applicationContext as RecoveryApp
