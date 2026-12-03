package com.recoverymaster.app.cloud

import android.content.Context
import com.google.firebase.FirebaseOptions
import org.json.JSONObject

/**
 * The Firebase project the app talks to. It is read from the google-services.json file
 * that the Firebase console gives you, loaded inside the app on the "Connect cloud" screen,
 * so the same APK works with anyone's own Firebase project.
 */
data class CloudConfig(
    val projectId: String,
    val appId: String,
    val apiKey: String,
    val storageBucket: String,
    val senderId: String,
) {
    fun toOptions(): FirebaseOptions = FirebaseOptions.Builder()
        .setProjectId(projectId)
        .setApplicationId(appId)
        .setApiKey(apiKey)
        .setStorageBucket(storageBucket)
        .setGcmSenderId(senderId)
        .build()

    companion object {
        private const val FILE = "cloud_config"

        /** Reads google-services.json. Throws IllegalArgumentException with a readable message. */
        fun parse(json: String, packageName: String): CloudConfig {
            val root = try {
                JSONObject(json.trim())
            } catch (e: Exception) {
                throw IllegalArgumentException("That is not a google-services.json file.")
            }
            val info = root.optJSONObject("project_info")
                ?: throw IllegalArgumentException("That is not a google-services.json file (no project_info).")
            val clients = root.optJSONArray("client")
            if (clients == null || clients.length() == 0) {
                throw IllegalArgumentException("The file has no Android app. Add an Android app in Firebase first.")
            }
            val all = (0 until clients.length()).map { clients.getJSONObject(it) }
            val client = all.firstOrNull {
                it.optJSONObject("client_info")?.optJSONObject("android_client_info")?.optString("package_name") == packageName
            } ?: all.first()

            val projectId = info.optString("project_id")
            val bucket = info.optString("storage_bucket")
            val appId = client.optJSONObject("client_info")?.optString("mobilesdk_app_id").orEmpty()
            val apiKey = client.optJSONArray("api_key")?.optJSONObject(0)?.optString("current_key").orEmpty()
            if (projectId.isBlank() || appId.isBlank() || apiKey.isBlank()) {
                throw IllegalArgumentException("The file is missing the project id, app id or API key.")
            }
            if (bucket.isBlank()) {
                throw IllegalArgumentException("Storage is not turned on in this Firebase project. Turn on Storage, download google-services.json again and retry.")
            }
            return CloudConfig(projectId, appId, apiKey, bucket, info.optString("project_number"))
        }

        fun load(context: Context): CloudConfig? {
            val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val projectId = sp.getString("project_id", null) ?: return null
            return CloudConfig(
                projectId = projectId,
                appId = sp.getString("app_id", "")!!,
                apiKey = sp.getString("api_key", "")!!,
                storageBucket = sp.getString("bucket", "")!!,
                senderId = sp.getString("sender_id", "")!!,
            )
        }

        fun save(context: Context, c: CloudConfig) {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putString("project_id", c.projectId)
                .putString("app_id", c.appId)
                .putString("api_key", c.apiKey)
                .putString("bucket", c.storageBucket)
                .putString("sender_id", c.senderId)
                .commit()
        }

        fun clear(context: Context) {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }
}
