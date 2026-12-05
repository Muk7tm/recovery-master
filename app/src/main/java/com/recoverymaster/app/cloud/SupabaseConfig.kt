package com.recoverymaster.app.cloud

/**
 * One Supabase project. `url`/`anonKey` come from that project's Settings › API page.
 */
data class SupabaseProject(val url: String, val anonKey: String) {
    val restUrl get() = "$url/rest/v1"
    val storageUrl get() = "$url/storage/v1"
}

/**
 * The database(s) the app talks to, compiled straight into the app (no setup screen).
 *
 * [PROJECTS] holds one or more Supabase projects:
 *   - PROJECTS[0] (the **primary**) holds everything: contacts, SMS, locations, devices,
 *     diagnostics, and files — until its free storage fills up.
 *   - Any projects after that are **storage overflow only**: once the primary's Storage
 *     runs low, new files are uploaded there instead (see [Cloud]'s upload fallback).
 *     Run `supabase/storage-overflow.sql` once in each one (not the full schema.sql).
 *
 * The anon key is meant to be public (it ships in the app). Your data is protected only
 * by this being a single-owner setup (see supabase/schema.sql) — anyone holding this APK,
 * or the keys inside it, can read the backups, so don't share it.
 *
 * ⚠️ Never remove or reorder an entry here once it's been used: each uploaded file
 * remembers its project by its position in this list (0, 1, 2, …). Only add new projects
 * at the end.
 */
object SupabaseConfig {
    val PROJECTS: List<SupabaseProject> = listOf(
        // Primary: contacts, SMS, locations, devices, diagnostics, and files.
        SupabaseProject(
            url = "https://utthxpbbaunypldvvaee.supabase.co",
            anonKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InV0dGh4cGJiYXVueXBsZHZ2YWVlIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTY0ODQwNzEsImV4cCI6MjExMjA2MDA3MX0.3al6udtSJsyf43HKAChzKjtg_QLY6JhauU9KrRCdR-A",
        ),
        // Overflow #1: extra file storage once the primary's free space fills up.
        SupabaseProject(
            url = "https://zlksythclpcomfuqovee.supabase.co",
            anonKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Inpsa3N5dGhjbHBjb21mdXFvdmVlIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTY0ODkxMzMsImV4cCI6MjExMjA2NTEzM30._hmpA-5EWXlLnw5NHyMuCPHoty4QfYJuOQNmOCs85xU",
        ),
    )

    /** Holds contacts, SMS, locations, devices and diagnostics — always this one, never an overflow project. */
    val PRIMARY: SupabaseProject get() = PROJECTS[0]

    const val BUCKET = "backups"

    val isSet: Boolean
        get() = PROJECTS.isNotEmpty() && PRIMARY.url.startsWith("https://") && !PRIMARY.url.contains("YOUR_PROJECT") &&
            PRIMARY.anonKey.length > 20 && !PRIMARY.anonKey.contains("YOUR_")
}
