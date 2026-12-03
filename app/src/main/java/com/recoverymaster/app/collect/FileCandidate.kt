package com.recoverymaster.app.collect

import com.recoverymaster.app.data.BackupItem

/** A file found on the phone during a scan. */
data class FileCandidate(
    val key: String,
    val kind: String,
    val displayName: String,
    val sourceUri: String,
    val relativePath: String,
    val size: Long,
    val modified: Long,
    val dateTaken: Long,
    val mime: String?,
) {
    val fingerprint: String get() = "$size:$modified"

    fun toItem(state: String) = BackupItem(
        key = key,
        kind = kind,
        displayName = displayName,
        sourceUri = sourceUri,
        relativePath = relativePath,
        size = size,
        modified = modified,
        dateTaken = dateTaken,
        mime = mime,
        fingerprint = fingerprint,
        state = state,
    )
}
