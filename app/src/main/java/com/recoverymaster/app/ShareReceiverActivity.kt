package com.recoverymaster.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import androidx.activity.ComponentActivity
import com.google.firebase.auth.FirebaseAuth
import com.recoverymaster.app.data.BackupItem
import com.recoverymaster.app.data.Kind
import com.recoverymaster.app.data.State
import com.recoverymaster.app.work.BackupScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Receives files from the Android share sheet. In WhatsApp: open a chat → ⋮ → More →
 * Export chat → "Save to Recovery Master". The chat text (and media, if included) is
 * copied into the app and uploaded with the rest of the backup.
 */
class ShareReceiverActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!app.firebaseConfigured || FirebaseAuth.getInstance().currentUser == null) {
            Toast.makeText(this, "Open Recovery Master and sign in first", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val uris = sharedUris(intent)
        if (uris.isEmpty()) {
            finish()
            return
        }
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
            ?.replace(Regex("""[\\/:*?"<>|]"""), "_")?.take(80)
            ?: "Shared ${System.currentTimeMillis()}"

        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) { uris.mapNotNull { copyIn(it, subject) } }
            app.db.items().upsert(saved)
            BackupScheduler.uploadPending(this@ShareReceiverActivity)
            Toast.makeText(this@ShareReceiverActivity, "Saved ${saved.size} file(s) to your backup", Toast.LENGTH_LONG).show()
            setResult(Activity.RESULT_OK)
            finish()
        }
    }

    private fun sharedUris(intent: Intent): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> emptyList()
    }

    /** Copies the shared file into app storage (the share permission does not last). */
    private fun copyIn(uri: Uri, subject: String): BackupItem? = try {
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment ?: "file"
        val dir = File(filesDir, "exports/$subject").apply { mkdirs() }
        val target = File(dir, name)
        contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        BackupItem(
            key = "${Kind.WHATSAPP_EXPORT}:$subject/$name",
            kind = Kind.WHATSAPP_EXPORT,
            displayName = name,
            sourceUri = Uri.fromFile(target).toString(),
            relativePath = "$subject/",
            size = target.length(),
            modified = target.lastModified(),
            dateTaken = 0,
            mime = contentResolver.getType(uri),
            fingerprint = "${target.length()}:${target.lastModified()}",
            state = State.PENDING,
        )
    } catch (e: Exception) {
        null
    }
}
