package com.recoverymaster.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

object Kind {
    const val CONTACT = "CONTACT"
    const val SMS = "SMS"
    const val IMAGE = "IMAGE"
    const val VIDEO = "VIDEO"
    const val AUDIO = "AUDIO"
    const val WHATSAPP = "WHATSAPP"
    const val WHATSAPP_EXPORT = "WHATSAPP_EXPORT"

    val FILES = listOf(IMAGE, VIDEO, AUDIO, WHATSAPP, WHATSAPP_EXPORT)
    val MEDIA = listOf(IMAGE, VIDEO, AUDIO)

    fun label(kind: String) = when (kind) {
        CONTACT -> "Contacts"
        SMS -> "SMS messages"
        IMAGE -> "Photos"
        VIDEO -> "Videos"
        AUDIO -> "Audio"
        WHATSAPP -> "WhatsApp files"
        WHATSAPP_EXPORT -> "Exported chats"
        else -> kind
    }
}

object State {
    const val PENDING = "PENDING"
    const val DONE = "DONE"
    const val FAILED = "FAILED"
    /** The file disappeared or can no longer be read; not retried. */
    const val SKIPPED = "SKIPPED"
}

/**
 * One thing found on the phone (a contact or a file) and whether it is in the cloud.
 * This table is how the app "remembers": an item whose fingerprint has not changed
 * since it was uploaded is never uploaded again.
 */
@Entity(tableName = "backup_items")
data class BackupItem(
    @PrimaryKey val key: String,
    val kind: String,
    val displayName: String,
    val sourceUri: String,
    val relativePath: String,
    val size: Long,
    val modified: Long,
    val dateTaken: Long,
    val mime: String?,
    val fingerprint: String,
    val state: String,
    val remotePath: String? = null,
    val error: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class KindStats(val kind: String, val total: Int, val done: Int, val bytes: Long)

@Dao
interface BackupItemDao {
    @Query("SELECT * FROM backup_items WHERE kind = :kind")
    suspend fun byKind(kind: String): List<BackupItem>

    @Query("SELECT * FROM backup_items WHERE kind IN (:kinds)")
    suspend fun byKinds(kinds: List<String>): List<BackupItem>

    @Upsert
    suspend fun upsert(items: List<BackupItem>)

    @Query(
        """SELECT * FROM backup_items WHERE state = 'PENDING' AND kind IN (:kinds)
           ORDER BY CASE kind WHEN 'IMAGE' THEN 0 WHEN 'VIDEO' THEN 1 ELSE 2 END, size ASC
           LIMIT :limit"""
    )
    suspend fun pending(kinds: List<String>, limit: Int): List<BackupItem>

    @Query("SELECT COUNT(*) FROM backup_items WHERE state = 'PENDING' AND kind IN (:kinds)")
    suspend fun pendingCount(kinds: List<String>): Int

    @Query("UPDATE backup_items SET state = 'PENDING' WHERE state = 'FAILED'")
    suspend fun resetFailed()

    @Query("UPDATE backup_items SET state = :state, remotePath = :remotePath, error = :error, updatedAt = :now WHERE `key` = :key")
    suspend fun mark(key: String, state: String, remotePath: String?, error: String?, now: Long = System.currentTimeMillis())

    @Query(
        """SELECT kind, COUNT(*) AS total,
                  SUM(CASE WHEN state = 'DONE' THEN 1 ELSE 0 END) AS done,
                  SUM(size) AS bytes
           FROM backup_items GROUP BY kind"""
    )
    fun stats(): Flow<List<KindStats>>
}

@Database(entities = [BackupItem::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun items(): BackupItemDao

    companion object {
        fun get(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "recovery.db").build()
    }
}
