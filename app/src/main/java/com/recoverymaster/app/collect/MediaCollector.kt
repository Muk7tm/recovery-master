package com.recoverymaster.app.collect

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.recoverymaster.app.data.Kind

object MediaCollector {

    /**
     * All photos, videos and audio files on the phone (internal storage and SD card).
     * When the WhatsApp folder is backed up separately, its media is skipped here so
     * it is not uploaded twice.
     */
    fun collect(context: Context, skipWhatsApp: Boolean): List<FileCandidate> {
        val sources = listOf(
            Kind.IMAGE to MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            Kind.VIDEO to MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            Kind.AUDIO to MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
        )
        return sources.flatMap { (kind, uri) -> query(context, kind, uri, skipWhatsApp) }
    }

    private fun query(context: Context, kind: String, collection: Uri, skipWhatsApp: Boolean): List<FileCandidate> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.VOLUME_NAME,
        )
        val out = ArrayList<FileCandidate>()
        context.contentResolver.query(collection, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val name = c.getString(1) ?: continue
                val size = c.getLong(2)
                if (size <= 0) continue
                val relativePath = c.getString(5).orEmpty()
                if (skipWhatsApp && isWhatsAppPath(relativePath)) continue
                val volume = c.getString(7) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY
                val itemUri = ContentUris.withAppendedId(volumeCollection(kind, volume), id)
                out += FileCandidate(
                    key = "$kind:$volume:$id",
                    kind = kind,
                    displayName = name,
                    sourceUri = itemUri.toString(),
                    relativePath = relativePath,
                    size = size,
                    modified = c.getLong(3),
                    dateTaken = if (c.isNull(6)) 0L else c.getLong(6),
                    mime = c.getString(4),
                )
            }
        }
        return out
    }

    private fun isWhatsAppPath(path: String) =
        path.startsWith("Android/media/com.whatsapp", ignoreCase = true) ||
            path.startsWith("WhatsApp/", ignoreCase = true)

    fun volumeCollection(kind: String, volume: String): Uri = when (kind) {
        Kind.IMAGE -> MediaStore.Images.Media.getContentUri(volume)
        Kind.VIDEO -> MediaStore.Video.Media.getContentUri(volume)
        else -> MediaStore.Audio.Media.getContentUri(volume)
    }
}
