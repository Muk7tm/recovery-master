package com.recoverymaster.app.collect

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings

/**
 * "All files access" (MANAGE_EXTERNAL_STORAGE). With it, the app can read the WhatsApp
 * folder straight from its known location, so there is no folder to pick. It is one
 * toggle in system settings, not a normal runtime permission, so it needs its own screen.
 */
object StorageAccess {

    fun granted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else true // pre-Android 11: covered by the storage runtime permission

    /** Settings screen that turns the toggle on for this app. Falls back to the app list. */
    fun requestIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
            .takeIf { it.resolveActivity(context.packageManager) != null }
            ?: Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
}
