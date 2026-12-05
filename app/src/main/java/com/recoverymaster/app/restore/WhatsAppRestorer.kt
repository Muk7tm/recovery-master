package com.recoverymaster.app.restore

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.recoverymaster.app.cloud.Cloud
import com.recoverymaster.app.cloud.RemoteFile

/**
 * Writes the backed-up WhatsApp folder (Databases/, Backups/, Media/...) into the folder
 * the user picked, recreating sub-folders. Do this after installing WhatsApp but BEFORE
 * opening it and verifying your number, so WhatsApp finds the local backup.
 */
class WhatsAppRestorer(private val context: Context, private val cloud: Cloud, treeUri: Uri) {
    private val root = DocumentFile.fromTreeUri(context, treeUri) ?: error("Cannot open the chosen folder")
    private val dirs = HashMap<String, DocumentFile>()
    private val names = HashMap<String, MutableMap<String, DocumentFile>>()

    /** Returns false if an identical file was already there. */
    suspend fun restore(f: RemoteFile): Boolean {
        val dir = dirFor(f.relativePath)
        val children = names.getOrPut(f.relativePath) {
            dir.listFiles().filter { it.name != null }.associateBy { it.name!! }.toMutableMap()
        }
        val existing = children[f.name]
        if (existing != null) {
            if (existing.length() == f.size) return false
            existing.delete() // e.g. an empty chat database created by a fresh WhatsApp install
        }
        // application/octet-stream keeps the file name exactly as it was (no extension added).
        val file = dir.createFile("application/octet-stream", f.name) ?: error("Could not create ${f.name}")
        try {
            context.contentResolver.openOutputStream(file.uri)!!.use { cloud.download(f.storageProjectIndex, f.storagePath, it) }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        children[f.name] = file
        return true
    }

    private fun dirFor(relativePath: String): DocumentFile {
        dirs[relativePath]?.let { return it }
        var current = root
        var path = ""
        for (segment in relativePath.split('/').filter { it.isNotBlank() }) {
            path += "$segment/"
            current = dirs.getOrPut(path) {
                current.findFile(segment)?.takeIf { it.isDirectory }
                    ?: current.createDirectory(segment)
                    ?: error("Could not create folder $segment")
            }
        }
        dirs[relativePath] = current
        return current
    }
}
