package com.recoverymaster.app.cloud

/**
 * The database the app talks to, compiled straight into the app (no setup screen).
 *
 * Fill these two values in with your Supabase project's:
 *   PROJECT_URL  – Settings › API › Project URL        e.g. https://abcdefgh.supabase.co
 *   ANON_KEY     – Settings › API › Project API keys › anon public
 *
 * The database is open to this anon key (single-owner setup, see supabase/schema.sql),
 * so anyone holding this APK, or the key inside it, can read the backups. Don't share it.
 */
object SupabaseConfig {
    const val PROJECT_URL = "https://gvlcptubpvjqgbwntuaw.supabase.co"
    const val ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Imd2bGNwdHVicHZqcWdid250dWF3Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTYyOTIxMDgsImV4cCI6MjExMTg2ODEwOH0.paexoLD6LTlNqeCBNK3ODuNwzCUBehhZOX_mnUVI93I"

    const val BUCKET = "backups"

    val isSet: Boolean
        get() = PROJECT_URL.startsWith("https://") && !PROJECT_URL.contains("YOUR_PROJECT") &&
            ANON_KEY.length > 20 && !ANON_KEY.contains("YOUR_")

    val restUrl get() = "$PROJECT_URL/rest/v1"
    val storageUrl get() = "$PROJECT_URL/storage/v1"
}
