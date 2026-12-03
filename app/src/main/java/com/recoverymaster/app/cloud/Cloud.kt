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
 * Talks to Supabase over its REST API, with no setup screen: the project URL and key are
 * compiled into the app (see [SupabaseConfig]).
 *
 * There is no account to create by hand. The backup key doubles as a login: the app signs
 * itself in with it automatically, so every launch is silent. Supabase's row-level security
 * then isolates each account's data by its user id, so one backup can't see another, and
 * nothing is readable without the key.
 *
 * Tables (see supabase/schema.sql): devices, contacts, sms, files, locations.
 * Storage bucket `backups`, objects at {userId}/{deviceId}/{kind}/{id}_{name}.
 */
class Cloud(private val key: String) {

    private var accessToken: String? = null
    private var refreshToken: String? = null
    private var userId: String? = null

    private val email get() = "${key.lowercase()}@recoverymaster.app"

    /** Signs in with the backup key; [create] makes the account the first time (during backup). */
    private suspend fun ensureSession(create: Boolean) {
        if (accessToken != null) return
        if (!SupabaseConfig.isSet) throw IOException("No database configured in this build.")
        // Try to sign in first; only sign up if that fails and we're allowed to create.
        val signedIn = auth("token?grant_type=password", JSONObject().put("email", email).put("password", key), expectSession = false)
        if (signedIn != null) { store(signedIn); return }
        if (!create) throw IOException("No backup found for this key.")
        val signedUp = auth("signup", JSONObject().put("email", email).put("password", key), expectSession = true)
            ?: throw IOException("Could not create the backup. In Supabase, turn OFF Authentication > Sign In / Providers > 'Confirm email'.")
        store(signedUp)
    }

    private fun store(session: JSONObject) {
        accessToken = session.optString("access_token").ifEmpty { null }
        refreshToken = session.optString("refresh_token").ifEmpty { null }
        userId = session.optJSONObject("user")?.optString("id")
            ?: session.optString("user_id").ifEmpty { null }
    }

    private suspend fun auth(path: String, body: JSONObject, expectSession: Boolean): JSONObject? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${SupabaseConfig.PROJECT_URL}/auth/v1/$path")
            .addHeader("apikey", SupabaseConfig.ANON_KEY)
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON)).build()
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) return@withContext null
            val json = JSONObject(text)
            // signup with email-confirmation on returns a user but no token: treat as failure.
            if (expectSession && json.optString("access_token").isEmpty()) return@withContext null
            json
        }
    }

    private suspend fun refresh() {
        val rt = refreshToken ?: return
        accessToken = null
        auth("token?grant_type=refresh_token", JSONObject().put("refresh_token", rt), expectSession = true)?.let { store(it) }
    }

    private fun authHeaders() = Headers.Builder()
        .add("apikey", SupabaseConfig.ANON_KEY)
        .add("Authorization", "Bearer ${accessToken!!}")
        .build()

    // ---- REST helpers (retry once on an expired token) ----

    private fun rest(path: String) = "${SupabaseConfig.restUrl}/$path"

    private suspend fun execRetrying(build: () -> Request, what: String): okhttp3.Response = withContext(Dispatchers.IO) {
        var resp = client.newCall(build()).execute()
        if (resp.code == 401) { resp.close(); refresh(); resp = client.newCall(build()).execute() }
        if (!resp.isSuccessful) {
            val msg = resp.body?.string().orEmpty().take(200); resp.close()
            throw IOException("$what failed (${resp.code}): $msg")
        }
        resp
    }

    private suspend fun postRows(table: String, onConflict: String?, rows: JSONArray, create: Boolean = true) {
        ensureSession(create)
        val url = rest(table) + if (onConflict != null) "?on_conflict=$onConflict" else ""
        execRetrying({
            Request.Builder().url(url).headers(authHeaders())
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", if (onConflict != null) "resolution=merge-duplicates,return=minimal" else "return=minimal")
                .post(rows.toString().toRequestBody(JSON)).build()
        }, "write $table").close()
    }

    private suspend fun getRows(table: String, query: String, create: Boolean = false): JSONArray {
        ensureSession(create)
        val resp = execRetrying({ Request.Builder().url(rest("$table?$query")).headers(authHeaders()).get().build() }, "read $table")
        return resp.use { JSONArray(it.body!!.string()) }
    }

    // ---- device + location ----

    suspend fun exists(): Boolean = try { ensureSession(create = false); true } catch (e: IOException) { false }

    suspend fun registerDevice(deviceId: String) = postRows("devices", "owner,device_id", jsonArr(deviceRow(deviceId)))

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
        postRows("devices", "owner,device_id", jsonArr(deviceRow(deviceId) {
            put("last_lat", loc.latitude); put("last_lng", loc.longitude)
            put("last_accuracy", loc.accuracy.toDouble()); put("last_location_time", loc.time)
        }))
    }

    suspend fun markBackupFinished(deviceId: String, counts: Map<String, Int>) {
        postRows("devices", "owner,device_id", jsonArr(deviceRow(deviceId) {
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
            postRows("contacts", "owner,device_id,contact_id", arr)
        }
    }

    suspend fun contacts(deviceId: String): List<ContactRecord> =
        getRows("contacts", "device_id=eq.$deviceId&select=contact_id,name,phones,emails").map { o ->
            ContactRecord(
                key = o.optString("contact_id"),
                name = o.optString("name"),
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
        postRows("sms", "owner,device_id,msg_id", arr)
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
        ensureSession(create = true)
        val id = sha1(item.key)
        val safeName = item.displayName.replace(Regex("""[\\/#?%\s]"""), "_").take(120)
        val path = "$userId/$deviceId/${item.kind.lowercase()}/${id}_$safeName"
        uploadToStorage(path, Uri.parse(item.sourceUri), item.mime)
        postRows("files", "owner,device_id,item_key", jsonArr(JSONObject().apply {
            put("device_id", deviceId); put("item_key", item.key); put("kind", item.kind)
            put("name", item.displayName); put("relative_path", item.relativePath)
            put("size", item.size); put("modified", item.modified); put("date_taken", item.dateTaken)
            put("mime", item.mime); put("fingerprint", item.fingerprint); put("storage_path", path)
        }))
        return path
    }

    suspend fun uploadReadable(deviceId: String, file: File, mime: String) {
        ensureSession(create = true)
        uploadToStorage("$userId/$deviceId/readable/${file.name}", Uri.fromFile(file), mime)
    }

    suspend fun remoteFingerprints(deviceId: String): Map<String, String> =
        getRows("files", "device_id=eq.$deviceId&select=item_key,fingerprint")
            .objects().associate { it.optString("item_key") to it.optString("fingerprint") }

    suspend fun files(deviceId: String): List<RemoteFile> =
        getRows("files", "device_id=eq.$deviceId&select=kind,name,relative_path,size,date_taken,mime,storage_path").map { o ->
            RemoteFile(
                kind = o.optString("kind"), name = o.optString("name"),
                relativePath = o.optString("relative_path"), size = o.optLong("size"),
                dateTaken = o.optLong("date_taken"), mime = o.optString("mime").ifEmpty { null },
                storagePath = o.optString("storage_path"),
            )
        }

    // ---- storage ----

    private suspend fun uploadToStorage(path: String, uri: Uri, mime: String?) {
        execRetrying({
            Request.Builder().url("${SupabaseConfig.storageUrl}/object/${SupabaseConfig.BUCKET}/$path")
                .headers(authHeaders()).addHeader("x-upsert", "true")
                .post(uriBody(uri, mime)).build()
        }, "upload file").close()
    }

    suspend fun download(storagePath: String, out: OutputStream) {
        ensureSession(create = false)
        val resp = execRetrying({
            Request.Builder().url("${SupabaseConfig.storageUrl}/object/authenticated/${SupabaseConfig.BUCKET}/$storagePath")
                .headers(authHeaders()).get().build()
        }, "download")
        resp.use { it.body!!.byteStream().use { input -> input.copyTo(out, 256 * 1024) } }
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
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(0, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

private fun jsonArr(o: JSONObject) = JSONArray().put(o)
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
)
