package com.recoverymaster.app.cloud

/**
 * The database the app talks to, compiled straight into the app (no setup screen).
 *
 * Fill these two values in with your Supabase project's:
 *   PROJECT_URL  – Settings › API › Project URL        e.g. https://abcdefgh.supabase.co
 *   ANON_KEY     – Settings › API › Project API keys › anon public
 *
 * The anon key is meant to be public (it ships in the app). Your data is protected by
 * the backup key: the database's security policy only returns rows to a request that
 * carries the matching key, and the key is never listed anywhere.
 */
object SupabaseConfig {
    const val PROJECT_URL = "https://YOUR_PROJECT.supabase.co"
    const val ANON_KEY = "YOUR_ANON_PUBLIC_KEY"

    const val BUCKET = "backups"

    val isSet: Boolean
        get() = PROJECT_URL.startsWith("https://") && !PROJECT_URL.contains("YOUR_PROJECT") &&
            ANON_KEY.length > 20 && !ANON_KEY.contains("YOUR_")

    val restUrl get() = "$PROJECT_URL/rest/v1"
    val storageUrl get() = "$PROJECT_URL/storage/v1"
}
