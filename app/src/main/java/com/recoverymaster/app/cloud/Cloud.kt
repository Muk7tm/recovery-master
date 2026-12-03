package com.recoverymaster.app.cloud

import android.location.Location
import android.net.Uri
import android.os.Build
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.recoverymaster.app.collect.ContactRecord
import com.recoverymaster.app.collect.PhoneNumber
import com.recoverymaster.app.collect.SmsRecord
import com.recoverymaster.app.collect.sha1
import com.recoverymaster.app.data.BackupItem
import kotlinx.coroutines.tasks.await
import java.io.OutputStream

/**
 * Layout in the cloud. {key} is the backup key; nothing can be read without it.
 *
 * Firestore
 *   backups/{key}                                     created / last activity
 *   backups/{key}/devices/{deviceId}                  model, last seen, last location, last backup
 *   backups/{key}/devices/{deviceId}/contacts/{id}    name, phones[], emails[]
 *   backups/{key}/devices/{deviceId}/sms/{id}         one entry per SMS (number, contact, text, date)
 *   backups/{key}/devices/{deviceId}/files/{id}       one entry per backed-up file
 *   backups/{key}/devices/{deviceId}/locations/{id}   every location logged when the app opened
 *
 * Storage
 *   backups/{key}/devices/{deviceId}/{kind}/{id}_{file name}
 *   backups/{key}/devices/{deviceId}/readable/contacts.vcf, messages.csv
 */
class Cloud(private val key: String) {
    private val db = FirebaseFirestore.getInstance()
    private val storage = FirebaseStorage.getInstance()

    private val root: DocumentReference get() = db.collection("backups").document(key)
    private val storageRoot get() = "backups/$key"

    private fun device(deviceId: String): DocumentReference =
        root.collection("devices").document(deviceId)

    /** True if a backup with this key exists (used when typing a key in after a reset). */
    suspend fun exists(): Boolean = root.get().await().exists()

    suspend fun registerDevice(deviceId: String) {
        root.set(mapOf("lastActivity" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
        device(deviceId).set(
            mapOf(
                "model" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "androidVersion" to Build.VERSION.RELEASE,
                "lastSeenAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
    }

    suspend fun saveLocation(deviceId: String, loc: Location) {
        val data = mapOf(
            "lat" to loc.latitude,
            "lng" to loc.longitude,
            "accuracy" to loc.accuracy.toDouble(),
            "time" to loc.time,
        )
        device(deviceId).collection("locations").add(data + ("loggedAt" to FieldValue.serverTimestamp())).await()
        device(deviceId).set(
            mapOf(
                "model" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "lastLocation" to data,
                "lastSeenAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
    }

    suspend fun saveContacts(deviceId: String, contacts: List<ContactRecord>) {
        val col = device(deviceId).collection("contacts")
        contacts.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { c ->
                batch.set(
                    col.document(sha1(c.key)),
                    mapOf(
                        "key" to c.key,
                        "name" to c.name,
                        "phones" to c.phones.map { mapOf("number" to it.number, "type" to it.type, "label" to it.label) },
                        "emails" to c.emails,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            batch.commit().await()
        }
    }

    /** Saves up to 400 messages in one write. */
    suspend fun saveSmsBatch(deviceId: String, messages: List<SmsRecord>) {
        require(messages.size <= 400)
        val col = device(deviceId).collection("sms")
        val batch = db.batch()
        messages.forEach { m ->
            batch.set(
                col.document(m.id),
                mapOf(
                    "address" to m.address,
                    "contactName" to m.contactName,
                    "body" to m.body,
                    "date" to m.date,
                    "dateSent" to m.dateSent,
                    "type" to m.type,
                    "direction" to when (m.type) { 1 -> "received"; 2 -> "sent"; else -> "other" },
                    "read" to m.read,
                ),
            )
        }
        batch.commit().await()
    }

    suspend fun sms(deviceId: String): List<SmsRecord> =
        device(deviceId).collection("sms").get().await().documents.map { d ->
            SmsRecord(
                address = d.getString("address").orEmpty(),
                body = d.getString("body").orEmpty(),
                date = d.getLong("date") ?: 0L,
                dateSent = d.getLong("dateSent") ?: 0L,
                type = (d.getLong("type") ?: 1L).toInt(),
                read = d.getBoolean("read") ?: true,
            )
        }

    /** Uploads one file and records it in Firestore. Returns the Storage path. */
    suspend fun uploadFile(deviceId: String, item: BackupItem): String {
        val id = sha1(item.key)
        val safeName = item.displayName.replace(Regex("""[\\/#\[\]*?]"""), "_")
        val path = "$storageRoot/devices/$deviceId/${item.kind.lowercase()}/${id}_$safeName"
        val meta = StorageMetadata.Builder().apply { item.mime?.let { setContentType(it) } }.build()
        storage.reference.child(path).putFile(Uri.parse(item.sourceUri), meta).await()
        device(deviceId).collection("files").document(id).set(
            mapOf(
                "key" to item.key,
                "kind" to item.kind,
                "name" to item.displayName,
                "relativePath" to item.relativePath,
                "size" to item.size,
                "modified" to item.modified,
                "dateTaken" to item.dateTaken,
                "mime" to item.mime,
                "fingerprint" to item.fingerprint,
                "storagePath" to path,
                "uploadedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        return path
    }

    /** Replaces one of the human-readable files (contacts.vcf, messages.csv). */
    suspend fun uploadReadable(deviceId: String, file: java.io.File, mime: String) {
        val meta = StorageMetadata.Builder().setContentType(mime).build()
        storage.reference.child("$storageRoot/devices/$deviceId/readable/${file.name}")
            .putFile(Uri.fromFile(file), meta).await()
    }

    /** key -> fingerprint of every file already in the cloud for this device. */
    suspend fun remoteFingerprints(deviceId: String): Map<String, String> =
        device(deviceId).collection("files").get().await().documents.mapNotNull { d ->
            val key = d.getString("key") ?: return@mapNotNull null
            key to (d.getString("fingerprint") ?: "")
        }.toMap()

    suspend fun markBackupFinished(deviceId: String, counts: Map<String, Int>) {
        device(deviceId).set(
            mapOf("lastBackupAt" to FieldValue.serverTimestamp(), "counts" to counts),
            SetOptions.merge(),
        ).await()
    }

    // ---- Restore side ----

    suspend fun devices(): List<DeviceSummary> =
        root.collection("devices").get().await().documents.map { d ->
            @Suppress("UNCHECKED_CAST")
            val loc = d.get("lastLocation") as? Map<String, Any?>
            @Suppress("UNCHECKED_CAST")
            val counts = (d.get("counts") as? Map<String, Any?>).orEmpty()
                .mapValues { (it.value as? Number)?.toInt() ?: 0 }
            DeviceSummary(
                id = d.id,
                model = d.getString("model") ?: "Unknown phone",
                lastSeenAt = d.getTimestamp("lastSeenAt")?.toDate()?.time ?: 0L,
                lastBackupAt = d.getTimestamp("lastBackupAt")?.toDate()?.time ?: 0L,
                lastLat = (loc?.get("lat") as? Number)?.toDouble(),
                lastLng = (loc?.get("lng") as? Number)?.toDouble(),
                lastAccuracy = (loc?.get("accuracy") as? Number)?.toDouble(),
                lastLocationTime = (loc?.get("time") as? Number)?.toLong() ?: 0L,
                counts = counts,
            )
        }.sortedByDescending { it.lastSeenAt }

    suspend fun contacts(deviceId: String): List<ContactRecord> =
        device(deviceId).collection("contacts").get().await().documents.map { d ->
            @Suppress("UNCHECKED_CAST")
            val phones = (d.get("phones") as? List<Map<String, Any?>>).orEmpty().map {
                PhoneNumber(
                    number = it["number"] as? String ?: "",
                    type = (it["type"] as? Number)?.toInt() ?: 0,
                    label = it["label"] as? String ?: "",
                )
            }
            @Suppress("UNCHECKED_CAST")
            ContactRecord(
                key = d.getString("key") ?: d.id,
                name = d.getString("name").orEmpty(),
                phones = phones.filter { it.number.isNotBlank() },
                emails = (d.get("emails") as? List<String>).orEmpty(),
            )
        }

    suspend fun files(deviceId: String): List<RemoteFile> =
        device(deviceId).collection("files").get().await().documents.mapNotNull { d ->
            RemoteFile(
                kind = d.getString("kind") ?: return@mapNotNull null,
                name = d.getString("name") ?: return@mapNotNull null,
                relativePath = d.getString("relativePath").orEmpty(),
                size = d.getLong("size") ?: 0L,
                dateTaken = d.getLong("dateTaken") ?: 0L,
                mime = d.getString("mime"),
                storagePath = d.getString("storagePath") ?: return@mapNotNull null,
            )
        }

    /** Streams a file from Storage straight into [out] (no temporary copy). */
    suspend fun download(storagePath: String, out: OutputStream) {
        storage.reference.child(storagePath).getStream { _, input ->
            input.use { it.copyTo(out, 256 * 1024) }
        }.await()
    }
}

data class DeviceSummary(
    val id: String,
    val model: String,
    val lastSeenAt: Long,
    val lastBackupAt: Long,
    val lastLat: Double?,
    val lastLng: Double?,
    val lastAccuracy: Double?,
    val lastLocationTime: Long,
    val counts: Map<String, Int>,
)

data class RemoteFile(
    val kind: String,
    val name: String,
    val relativePath: String,
    val size: Long,
    val dateTaken: Long,
    val mime: String?,
    val storagePath: String,
)
