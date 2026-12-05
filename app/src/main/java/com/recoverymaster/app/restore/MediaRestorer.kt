package com.recoverymaster.app.restore

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.cloud.RemoteFile
import com.recoverymaster.app.data.Kind

/** Puts photos, videos, audio and exported chats back into the phone's shared storage. */
class MediaRestorer(private val context: Context, private val cloud: Cloud) {

    /** Returns false if the file was already on the phone. */
    suspend fun restore(f: RemoteFile): Boolean {
        val resolver = context.contentResolver
        val collection = collectionFor(f.kind)
        val wantedPath = when {
            f.kind == Kind.WHATSAPP_EXPORT -> "Download/RecoveryMaster/WhatsApp chats/${f.relativePath}"
            f.relativePath.isNotBlank() -> f.relativePath
            else -> fallbackPath(f.kind)
        }.let { if (it.endsWith("/")) it else "$it/" }

        if (exists(collection, wantedPath, f.name) || exists(collection, fallbackPath(f.kind), f.name)) return false

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
            f.mime?.let { put(MediaStore.MediaColumns.MIME_TYPE, it) }
            put(MediaStore.MediaColumns.RELATIVE_PATH, wantedPath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (f.dateTaken > 0 && f.kind != Kind.AUDIO) put(MediaStore.MediaColumns.DATE_TAKEN, f.dateTaken)
        }
        // Android only allows each media type in certain top-level folders
        // (e.g. photos in DCIM/ or Pictures/). If the original folder is not allowed, use a default one.
        val uri: Uri = try {
            resolver.insert(collection, values)
        } catch (e: IllegalArgumentException) {
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, fallbackPath(f.kind))
            resolver.insert(collection, values)
        } ?: error("Could not create ${f.name}")

        try {
            resolver.openOutputStream(uri)!!.use { out -> cloud.download(f.storageProjectIndex, f.storagePath, out) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return true
    }

    private fun exists(collection: Uri, relativePath: String, name: String): Boolean =
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(relativePath, name),
            null,
        )?.use { it.count > 0 } ?: false

    private fun collectionFor(kind: String): Uri = when (kind) {
        Kind.IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        Kind.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        Kind.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }

    private fun fallbackPath(kind: String) = when (kind) {
        Kind.IMAGE -> "Pictures/Restored/"
        Kind.VIDEO -> "Movies/Restored/"
        Kind.AUDIO -> "Music/Restored/"
        else -> "Download/RecoveryMaster/"
    }
}
