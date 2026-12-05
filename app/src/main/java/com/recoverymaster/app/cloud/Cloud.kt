package com.recoverymaster.app.cloud

import android.content.Context
import android.location.Location
import android.net.Uri
import android.os.Build
import com.recoverymaster.app.collect.ContactRecord
import com.recoverymaster.app.collect.PhoneNumber
import com.recoverymaster.app.collect.SmsRecord
import com.recoverymaster.app.collect.sha1
import com.recoverymaster.app.data.BackupItem
import com.recoverymaster.app.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/**
 * Talks to Supabase over its REST API. The project URL and anon key are compiled in (see
 * [SupabaseConfig]), so there is no setup screen, no login and no backup key. The
 * database is open to the app; each phone's data is grouped by its device id.
 *
 * Contacts, SMS, locations, devices and diagnostics always go to [SupabaseConfig.PRIMARY].
 * File bytes (Storage) can go to any configured project: see [uploadToStorageWithFallback].
 */
class Cloud {

    private fun headersFor(project: SupabaseProject) = Headers.Builder()
        .add("apikey", project.anonKey)
        .add("Authorization", "Bearer ${project.anonKey}")
        .build()

    private val headers = headersFor(SupabaseConfig.PRIMARY)

    private fun rest(path: String) = "${SupabaseConfig.PRIMARY.restUrl}/$path"

    private suspend fun postRows(table: String, onConflict: String?, rows: JSONArray) = withContext(Dispatchers.IO) {
        val url = rest(table) + if (onConflict != null) "?on_conflict=$onConflict" else ""
        val req = Request.Builder().url(url).headers(headers)
            .addHeader("Content-Type", "application/json")
            .addHeader("Prefer", if (onConflict != null) "resolution=merge-duplicates,return=minimal" else "return=minimal")
            .post(prepareBatch(rows, onConflict).toString().toRequestBody(JSON)).build()
        client.newCall(req).execute().use { check(it, "write $table") }
    }

    private suspend fun getRows(table: String, query: String): JSONArray = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(rest("$table?$query")).headers(headers).get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("read $table failed (${resp.code}): ${body.take(200)}")
            JSONArray(body)
        }
    }

    // ---- device + location ----

    /** Telemetry: hardware/software details for this phone (kept apart from the backup calls, so a failure here never affects them). */
    suspend fun sendDeviceInfo(deviceId: String, info: JSONObject) = postRows("devices", "device_id",
        jsonArr(JSONObject().put("device_id", deviceId).put("info", info).put("last_seen", nowIso())))

    suspend fun sendEvents(events: List<JSONObject>) = postRows("app_events", null, JSONArray(events))

    suspend fun registerDevice(deviceId: String) = postRows("devices", "device_id", jsonArr(deviceRow(deviceId)))

    private fun deviceRow(deviceId: String, extra: JSONObject.() -> Unit = {}) = JSONObject().apply {
        put("device_id", deviceId)
        put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
        put("android_version", Build.VERSION.RELEASE)
        put("last_seen", nowIso())
        extra()
    }

    suspend fun saveLocation(deviceId: String, loc: Location) {
        postRows("locations", null, jsonArr(JSONObject().apply {
            put("device_id", deviceId); put("lat", loc.latitude); put("lng", loc.longitude)
            put("accuracy", loc.accuracy.toDouble()); put("time", loc.time)
        }))
        postRows("devices", "device_id", jsonArr(deviceRow(deviceId) {
            put("last_lat", loc.latitude); put("last_lng", loc.longitude)
            put("last_accuracy", loc.accuracy.toDouble()); put("last_location_time", loc.time)
        }))
    }

    suspend fun markBackupFinished(deviceId: String, counts: Map<String, Int>) {
        postRows("devices", "device_id", jsonArr(deviceRow(deviceId) {
            put("last_backup", nowIso()); put("counts", JSONObject(counts as Map<*, *>))
        }))
    }

    // ---- contacts ----

    suspend fun saveContacts(deviceId: String, contacts: List<ContactRecord>) {
        contacts.chunked(300).forEach { chunk ->
            val arr = JSONArray()
            chunk.forEach { c ->
                arr.put(JSONObject().apply {
                    put("device_id", deviceId); put("contact_id", c.key); put("name", c.name)
                    put("phones", JSONArray(c.phones.map { JSONObject().apply {
                        put("number", it.number); put("type", it.type); put("label", it.label)
                    } }))
                    put("emails", JSONArray(c.emails))
                })
            }
            postRows("contacts", "device_id,contact_id", arr)
        }
    }

    suspend fun contacts(deviceId: String): List<ContactRecord> =
        getRows("contacts", "device_id=eq.$deviceId&select=contact_id,name,phones,emails").map { o ->
            ContactRecord(
                key = o.optString("contact_id"), name = o.optString("name"),
                phones = o.optJSONArray("phones")?.objects()?.map {
                    PhoneNumber(it.optString("number"), it.optInt("type"), it.optString("label"))
                }.orEmpty().filter { it.number.isNotBlank() },
                emails = o.optJSONArray("emails")?.strings().orEmpty(),
            )
        }

    // ---- sms ----

    suspend fun saveSmsBatch(deviceId: String, messages: List<SmsRecord>) {
        require(messages.size <= 500)
        val arr = JSONArray()
        messages.forEach { m ->
            arr.put(JSONObject().apply {
                put("device_id", deviceId); put("msg_id", m.id)
                put("address", m.address); put("contact_name", m.contactName)
                put("body", m.body); put("date", m.date); put("date_sent", m.dateSent); put("type", m.type)
                put("direction", when (m.type) { 1 -> "received"; 2 -> "sent"; else -> "other" })
                put("read", m.read)
            })
        }
        postRows("sms", "device_id,msg_id", arr)
    }

    suspend fun sms(deviceId: String): List<SmsRecord> =
        getRows("sms", "device_id=eq.$deviceId&select=address,contact_name,body,date,date_sent,type,read").map { o ->
            SmsRecord(
                address = o.optString("address"), body = o.optString("body"),
                date = o.optLong("date"), dateSent = o.optLong("date_sent"),
                type = o.optInt("type", 1), read = o.optBoolean("read", true),
                contactName = o.optString("contact_name").ifEmpty { null },
            )
        }

    // ---- files ----

    suspend fun uploadFile(deviceId: String, item: BackupItem): String {
        val id = sha1(item.key)
        val safeName = item.displayName.replace(Regex("""[\\/#?%\s]"""), "_").take(120)
        val path = "$deviceId/${item.kind.lowercase()}/${id}_$safeName"
        val projectIndex = uploadToStorageWithFallback(path, Uri.parse(item.sourceUri), item.mime)
        postRows("files", "device_id,item_key", jsonArr(JSONObject().apply {
            put("device_id", deviceId); put("item_key", item.key); put("kind", item.kind)
            put("name", item.displayName); put("relative_path", item.relativePath)
            put("size", item.size); put("modified", item.modified); put("date_taken", item.dateTaken)
            put("mime", item.mime); put("fingerprint", item.fingerprint); put("storage_path", path)
            put("storage_project", projectIndex.toString())
        }))
        return path
    }

    suspend fun uploadReadable(deviceId: String, file: File, mime: String) {
        uploadToStorageWithFallback("$deviceId/readable/${file.name}", Uri.fromFile(file), mime)
    }

    suspend fun remoteFingerprints(deviceId: String): Map<String, String> =
        getRows("files", "device_id=eq.$deviceId&select=item_key,fingerprint")
            .objects().associate { it.optString("item_key") to it.optString("fingerprint") }

    suspend fun files(deviceId: String): List<RemoteFile> =
        getRows(
            "files",
            "device_id=eq.$deviceId&select=kind,name,relative_path,size,date_taken,mime,storage_path,storage_project",
        ).map { o ->
            RemoteFile(
                kind = o.optString("kind"), name = o.optString("name"),
                relativePath = o.optString("relative_path"), size = o.optLong("size"),
                dateTaken = o.optLong("date_taken"), mime = o.optString("mime").ifEmpty { null },
                storagePath = o.optString("storage_path"),
                // Older rows (uploaded before multi-project storage existed) have no value here: they're on PRIMARY.
                storageProjectIndex = o.optString("storage_project").toIntOrNull() ?: 0,
            )
        }

    // ---- storage (can span more than one Supabase project; see SupabaseConfig) ----

    /**
     * Uploads to whichever project is currently "active" (remembered in [Prefs], so a
     * full project isn't retried on every single file), falling back to the next one(s)
     * in [SupabaseConfig.PROJECTS] if that project's Storage is full. Returns the index
     * of the project the file actually landed in, to save alongside it.
     */
    private suspend fun uploadToStorageWithFallback(path: String, uri: Uri, mime: String?): Int {
        val prefs = Prefs(appContext)
        val start = prefs.activeStorageProject.coerceIn(0, SupabaseConfig.PROJECTS.lastIndex)
        var lastError: Exception? = null
        for (offset in SupabaseConfig.PROJECTS.indices) {
            val index = (start + offset) % SupabaseConfig.PROJECTS.size
            try {
                uploadToStorage(SupabaseConfig.PROJECTS[index], path, uri, mime)
                if (index != prefs.activeStorageProject) prefs.activeStorageProject = index
                return index
            } catch (e: StorageFullException) {
                lastError = e // this project is full: try the next one configured, if any
            }
        }
        throw lastError ?: IOException("No Supabase project is configured")
    }

    private suspend fun uploadToStorage(project: SupabaseProject, path: String, uri: Uri, mime: String?) =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url("${project.storageUrl}/object/${SupabaseConfig.BUCKET}/$path")
                .headers(headersFor(project)).addHeader("x-upsert", "true").post(uriBody(uri, mime)).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) return@use
                val body = resp.body?.string().orEmpty()
                if (isStorageFullError(resp.code, body)) throw StorageFullException(body)
                throw IOException("upload file failed (${resp.code}): ${body.take(200)}")
            }
        }

    suspend fun download(storageProjectIndex: Int, storagePath: String, out: OutputStream) = withContext(Dispatchers.IO) {
        val project = SupabaseConfig.PROJECTS.getOrElse(storageProjectIndex) { SupabaseConfig.PRIMARY }
        val req = Request.Builder().url("${project.storageUrl}/object/${SupabaseConfig.BUCKET}/$storagePath")
            .headers(headersFor(project)).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("download failed (${resp.code})")
            resp.body!!.byteStream().use { it.copyTo(out, 256 * 1024) }
        }
        Unit
    }

    private fun uriBody(uri: Uri, mime: String?): RequestBody = object : RequestBody() {
        override fun contentType() = (mime ?: "application/octet-stream").toMediaTypeOrNull()
        override fun writeTo(sink: BufferedSink) {
            (appContext.contentResolver.openInputStream(uri) ?: throw IOException("cannot open $uri")).use { input ->
                input.source().use { sink.writeAll(it) }
            }
        }
    }

    // ---- restore listing ----

    suspend fun devices(): List<DeviceSummary> =
        getRows("devices", "select=*&order=last_seen.desc").map { o ->
            DeviceSummary(
                id = o.optString("device_id"),
                model = o.optString("model").ifEmpty { "Unknown phone" },
                lastSeenAt = parseIso(o.optString("last_seen")),
                lastBackupAt = parseIso(o.optString("last_backup")),
                lastLat = o.optDoubleOrNull("last_lat"), lastLng = o.optDoubleOrNull("last_lng"),
                lastAccuracy = o.optDoubleOrNull("last_accuracy"), lastLocationTime = o.optLong("last_location_time"),
                counts = o.optJSONObject("counts")?.let { c -> c.keys().asSequence().associateWith { k -> c.optInt(k) } }.orEmpty(),
            )
        }

    companion object {
        private val JSON = "application/json".toMediaType()
        lateinit var appContext: Context

        private val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(0, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true).build()

        private fun check(resp: okhttp3.Response, what: String) {
            if (!resp.isSuccessful) throw IOException("$what failed (${resp.code}): ${resp.body?.string().orEmpty().take(200)}")
        }
    }
}

private fun jsonArr(o: JSONObject) = JSONArray().put(o)

/**
 * Supabase (PostgREST) rejects a batch unless every row has exactly the same fields, and
 * fails if two rows in one batch share a primary key. JSONObject drops fields set to null
 * (e.g. a contact with no name), so: give every row every field (missing → null), and keep
 * only the last row for each primary key.
 */
internal fun prepareBatch(rows: JSONArray, onConflict: String?): JSONArray {
    val objs = rows.objects()
    val pk = onConflict?.split(",")
    val unique = if (pk == null) objs
        else objs.associateBy { o -> pk.joinToString("\u0000") { o.optString(it) } }.values.toList()
    val fields = objs.flatMap { it.keys().asSequence().toList() }.toSet()
    return JSONArray().apply {
        unique.forEach { o -> fields.forEach { f -> if (!o.has(f)) o.put(f, JSONObject.NULL) }; put(cleanJson(o)) }
    }
}

/**
 * Postgres can't store the NUL character (\u0000) or half of an emoji (an unpaired
 * surrogate); either makes it refuse the whole batch. Some SMS contain them, so they
 * are removed from every text value before sending.
 */
internal fun cleanText(s: String): String {
    if (s.none { it == '\u0000' || Character.isSurrogate(it) }) return s
    val out = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        when {
            c == '\u0000' -> {}
            Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1]) -> { out.append(c).append(s[i + 1]); i++ }
            Character.isSurrogate(c) -> {}
            else -> out.append(c)
        }
        i++
    }
    return out.toString()
}

private fun cleanJson(v: Any?): Any? = when (v) {
    is String -> cleanText(v)
    is JSONObject -> v.apply { keys().asSequence().toList().forEach { k -> put(k, cleanJson(get(k))) } }
    is JSONArray -> v.apply { for (i in 0 until length()) put(i, cleanJson(get(i))) }
    else -> v
}
private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
private fun JSONArray.strings(): List<String> = (0 until length()).map { optString(it) }
private fun <T> JSONArray.map(block: (JSONObject) -> T): List<T> = (0 until length()).map { block(getJSONObject(it)) }
private fun JSONObject.optDoubleOrNull(name: String): Double? = if (has(name) && !isNull(name)) optDouble(name) else null

private fun nowIso(): String = java.time.Instant.now().toString()
private fun parseIso(s: String?): Long = if (s.isNullOrEmpty()) 0L else
    try { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }
    catch (e: Exception) { try { java.time.Instant.parse(if (s.endsWith("Z")) s else "${s}Z").toEpochMilli() } catch (e2: Exception) { 0L } }

data class DeviceSummary(
    val id: String, val model: String, val lastSeenAt: Long, val lastBackupAt: Long,
    val lastLat: Double?, val lastLng: Double?, val lastAccuracy: Double?, val lastLocationTime: Long,
    val counts: Map<String, Int>,
)

data class RemoteFile(
    val kind: String, val name: String, val relativePath: String, val size: Long,
    val dateTaken: Long, val mime: String?, val storagePath: String,
    /** Which entry in [SupabaseConfig.PROJECTS] this file's bytes are stored in. */
    val storageProjectIndex: Int = 0,
)

/** Thrown when a Supabase project's Storage is full, so the caller can try the next project. */
private class StorageFullException(message: String) : IOException(message)

/**
 * Best-effort: Supabase doesn't document one single error for "this project's free Storage
 * is full", so this matches on the status codes and wording it's known to use for it. If a
 * project's uploads keep silently moving to the next one when it still has room, or a
 * genuinely full project isn't detected, this is the pattern to adjust.
 */
private fun isStorageFullError(code: Int, body: String): Boolean {
    if (code == 413 || code == 507) return true
    val b = body.lowercase()
    return (code == 400 || code == 403) &&
        listOf("quota", "storage limit", "insufficient storage", "payload too large", "exceeded").any { it in b }
}
