package com.recoverymaster.app.collect

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/**
 * "Allow all the time" for location. Android only lets an app ask for this once ordinary
 * (foreground) location is already granted, and only as its own, separate request — not
 * bundled with other permissions. Without it, a location read from a background check
 * (the ~15-minute check, or right after the phone restarts) can be blocked by the OS once
 * the app hasn't been opened in a while, which would defeat finding a lost phone.
 */
object BackgroundLocationAccess {
    fun granted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun foregroundGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
}
