package com.recoverymaster.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings

class Prefs(private val context: Context) {
    private val sp = context.getSharedPreferences("recovery_prefs", Context.MODE_PRIVATE)

    /**
     * Identifies this phone in the cloud. ANDROID_ID survives reinstalling the app
     * but changes after a factory reset, so a reset phone shows up as a new device
     * and the old one stays available to restore from.
     */
    @get:SuppressLint("HardwareIds")
    val deviceId: String
        get() = sp.getString(KEY_DEVICE_ID, null) ?: run {
            val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                ?: java.util.UUID.randomUUID().toString()
            sp.edit().putString(KEY_DEVICE_ID, id).apply()
            id
        }

    /** Newest "why the app process died" record already sent as telemetry. */
    var telemetryExitSeen: Long
        get() = sp.getLong("telemetry_exit_seen", 0L)
        set(v) = sp.edit().putLong("telemetry_exit_seen", v).apply()

    /** Whether the one-time "ignore battery optimizations" screen has been opened already. */
    var batteryAsked: Boolean
        get() = sp.getBoolean("battery_asked", false)
        set(v) = sp.edit().putBoolean("battery_asked", v).apply()

    /** Whether the one-time "allow location all the time" request has been made already. */
    var backgroundLocationAsked: Boolean
        get() = sp.getBoolean("background_location_asked", false)
        set(v) = sp.edit().putBoolean("background_location_asked", v).apply()

    /** Which entry in SupabaseConfig.PROJECTS new files are uploaded to (moves on once one fills up). */
    var activeStorageProject: Int
        get() = sp.getInt("active_storage_project", 0)
        set(v) = sp.edit().putInt("active_storage_project", v).apply()

    /** Whether contacts.vcf / messages.csv are up to date in the cloud. */
    var contactsExported: Boolean
        get() = sp.getBoolean("contacts_exported", false)
        set(v) = sp.edit().putBoolean("contacts_exported", v).apply()
    var smsExported: Boolean
        get() = sp.getBoolean("sms_exported", false)
        set(v) = sp.edit().putBoolean("sms_exported", v).apply()

    var permissionsAsked: Boolean
        get() = sp.getBoolean("permissions_asked", false)
        set(v) = sp.edit().putBoolean("permissions_asked", v).apply()

    /** Whether the one-time "All files access" settings screen has been opened already. */
    var allFilesAsked: Boolean
        get() = sp.getBoolean("all_files_asked", false)
        set(v) = sp.edit().putBoolean("all_files_asked", v).apply()

    /** Set once the first full backup has finished. */
    var initialBackupDone: Boolean
        get() = sp.getBoolean("initial_backup_done", false)
        set(v) = sp.edit().putBoolean("initial_backup_done", v).apply()

    /** After the first backup, upload only new or changed items when the app opens. */
    var syncOnOpen: Boolean
        get() = sp.getBoolean("sync_on_open", true)
        set(v) = sp.edit().putBoolean("sync_on_open", v).apply()

    /** Hold file uploads until the phone is on Wi-Fi (contacts still go right away). */
    var wifiOnly: Boolean
        get() = sp.getBoolean("wifi_only", true)
        set(v) = sp.edit().putBoolean("wifi_only", v).apply()

    var whatsAppTreeUri: String?
        get() = sp.getString("whatsapp_tree", null)
        set(v) = sp.edit().putString("whatsapp_tree", v).apply()

    /** Highest local SMS id already uploaded; only newer messages are sent next time. */
    var smsLastId: Long
        get() = sp.getLong("sms_last_id", 0L)
        set(v) = sp.edit().putLong("sms_last_id", v).apply()

    var smsBackedUp: Int
        get() = sp.getInt("sms_count", 0)
        set(v) = sp.edit().putInt("sms_count", v).apply()

    var lastBackupAt: Long
        get() = sp.getLong("last_backup_at", 0L)
        set(v) = sp.edit().putLong("last_backup_at", v).apply()

    private companion object {
        const val KEY_DEVICE_ID = "device_id"
    }
}
