package com.recoverymaster.app.collect

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * "Ignore battery optimizations". Without it, Android (and most phone makers' own battery
 * managers on top of it) can delay or stop the app's background checks and, on some phones,
 * block it from starting again after a restart. One toggle in system settings, asked for once.
 */
object BatteryAccess {
    fun granted(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: true

    fun requestIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
}
