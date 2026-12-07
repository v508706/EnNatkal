package com.bruce.ennatkal.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** One diary entry. M3 adds transcripts, M4 tags/people. */
@Entity(tableName = "entries")
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val title: String,
    val body: String,
    /** 1 (low) .. 5 (great), null = not set. */
    val mood: Int? = null,
    val favourite: Boolean = false,
)

/** An encrypted voice recording attached to an entry. File lives in filesDir/audio/. */
@Entity(
    tableName = "audio_clips",
    foreignKeys = [ForeignKey(
        entity = Entry::class,
        parentColumns = ["id"],
        childColumns = ["entryId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("entryId")],
)
data class AudioClip(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val fileName: String,
    val createdAt: Long,
    val durationMs: Long,
    /** Plaintext size in bytes (needed for seeking during playback). */
    val sizeBytes: Long,
)

/** Small secrets that live inside the encrypted database (e.g. the audio encryption keyset). */
@Entity(tableName = "app_secrets")
class AppSecret(
    @PrimaryKey val name: String,
    val value: ByteArray,
)

data class ClipSummary(val entryId: Long, val count: Int, val totalMs: Long)

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Entry>>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun get(id: Long): Entry?

    @Insert
    suspend fun insert(entry: Entry): Long

    @Update
    suspend fun update(entry: Entry)

    @Delete
    suspend fun delete(entry: Entry)

    @Query("SELECT COUNT(*) FROM entries")
    suspend fun count(): Int
}

@Dao
interface AudioClipDao {
    @Query("SELECT * FROM audio_clips WHERE entryId = :entryId ORDER BY createdAt")
    fun observeForEntry(entryId: Long): Flow<List<AudioClip>>

    @Query("SELECT * FROM audio_clips WHERE entryId = :entryId")
    suspend fun forEntry(entryId: Long): List<AudioClip>

    @Query("SELECT entryId, COUNT(*) AS count, SUM(durationMs) AS totalMs FROM audio_clips GROUP BY entryId")
    fun observeSummaries(): Flow<List<ClipSummary>>

    @Insert
    suspend fun insert(clip: AudioClip): Long

    @Delete
    suspend fun delete(clip: AudioClip)
}

@Dao
interface SecretDao {
    @Query("SELECT value FROM app_secrets WHERE name = :name")
    fun get(name: String): ByteArray?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(secret: AppSecret)
}
