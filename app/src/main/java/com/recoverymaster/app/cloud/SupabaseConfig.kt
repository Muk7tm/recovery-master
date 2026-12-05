package com.recoverymaster.app.cloud

/**
 * One Supabase project. `url`/`anonKey` come from that project's Settings › API page.
 */
data class SupabaseProject(val url: String, val anonKey: String) {
    val restUrl get() = "$url/rest/v1"
    val storageUrl get() = "$url/storage/v1"
}

/**
 * The database the app talks to, compiled straight into the app (no setup screen).
 *
 * [PROJECTS] holds one Supabase project (on the Pro plan, so its 100 GB of Storage is
 * plenty): it holds everything — contacts, SMS, locations, devices, diagnostics, and files.
 *
 * The list form is kept on purpose: more projects can be added after the first as
 * **storage overflow only** (new files go there once the first one's Storage is full; see
 * [Cloud]'s upload fallback, and run `supabase/storage-overflow.sql` once in each).
 *
 * The anon key is meant to be public (it ships in the app). Your data is protected only
 * by this being a single-owner setup (see supabase/schema.sql) — anyone holding this APK,
 * or the keys inside it, can read the backups, so don't share it.
 *
 * ⚠️ Each uploaded file remembers its project by its position in this list (0, 1, 2, …),
 * so once a project holds files, never remove or reorder it. Only add new ones at the end.
 */
object SupabaseConfig {
    val PROJECTS: List<SupabaseProject> = listOf(
        // The only project (Supabase Pro): contacts, SMS, locations, devices, diagnostics, and files.
        SupabaseProject(
            url = "https://utthxpbbaunypldvvaee.supabase.co",
            anonKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InV0dGh4cGJiYXVueXBsZHZ2YWVlIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTY0ODQwNzEsImV4cCI6MjExMjA2MDA3MX0.3al6udtSJsyf43HKAChzKjtg_QLY6JhauU9KrRCdR-A",
        ),
    )

    /** Holds contacts, SMS, locations, devices and diagnostics — always this one, never an overflow project. */
    val PRIMARY: SupabaseProject get() = PROJECTS[0]

    const val BUCKET = "backups"

    val isSet: Boolean
        get() = PROJECTS.isNotEmpty() && PRIMARY.url.startsWith("https://") && !PRIMARY.url.contains("YOUR_PROJECT") &&
            PRIMARY.anonKey.length > 20 && !PRIMARY.anonKey.contains("YOUR_")
}
