package com.recoverymaster.app.collect

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.recoverymaster.app.data.Kind

/**
 * Backs up the WhatsApp folder the user picked (normally
 * Internal storage/Android/media/com.whatsapp/WhatsApp).
 *
 * WhatsApp keeps the live chat database in its private storage, which no other app
 * can read on a normal (non-rooted) phone. What *is* reachable is this folder:
 *  - Databases/msgstore.db.cryptNN : WhatsApp's own encrypted nightly chat backup
 *  - Backups/                       : settings, wallpapers, stickers backups
 *  - Media/                         : every photo, video, voice note and document sent/received
 * Putting these files back before re-installing WhatsApp lets WhatsApp itself
 * offer "Restore from local backup".
 */
object WhatsAppCollector {

    /** Opens the folder picker on the WhatsApp folder so the user only has to tap "Use this folder". */
    val initialUri: Uri = DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents",
        "primary:Android/media/com.whatsapp/WhatsApp",
    )

    // msgstore-2025-01-31.1.db.crypt14 etc. are older daily copies of msgstore.db.cryptNN.
    private val datedChatBackup = Regex("""^msgstore-\d{4}-\d{2}-\d{2}.*""")

    fun collect(context: Context, treeUri: Uri): List<FileCandidate> {
        val resolver = context.contentResolver
        val projection = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
        val out = ArrayList<FileCandidate>()
        val stack = ArrayDeque<Pair<String, String>>() // documentId to relative path
        stack.addLast(DocumentsContract.getTreeDocumentId(treeUri) to "")

        while (stack.isNotEmpty()) {
            val (parentId, parentPath) = stack.removeLast()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            resolver.query(children, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2)
                    // Hidden folders are WhatsApp's caches, statuses and trash.
                    if (name.startsWith(".")) continue
                    if (mime == Document.MIME_TYPE_DIR) {
                        stack.addLast(id to "$parentPath$name/")
                        continue
                    }
                    if (datedChatBackup.matches(name)) continue
                    val size = if (c.isNull(3)) 0L else c.getLong(3)
                    if (size <= 0) continue
                    out += FileCandidate(
                        key = "${Kind.WHATSAPP}:$parentPath$name",
                        kind = Kind.WHATSAPP,
                        displayName = name,
                        sourceUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString(),
                        relativePath = parentPath,
                        size = size,
                        modified = if (c.isNull(4)) 0L else c.getLong(4),
                        dateTaken = 0L,
                        mime = mime,
                    )
                }
            }
        }
        return out
    }
}
