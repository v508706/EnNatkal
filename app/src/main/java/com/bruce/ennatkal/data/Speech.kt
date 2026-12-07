package com.bruce.ennatkal.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Transcript of one voice clip. [machineText] is what Whisper produced; [text] is what
 * the user sees and may have edited. Re-transcribing replaces machineText and, only with
 * the user's permission, text.
 */
@Entity(
    tableName = "transcripts",
    foreignKeys = [ForeignKey(
        entity = AudioClip::class,
        parentColumns = ["id"],
        childColumns = ["clipId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class Transcript(
    @PrimaryKey val clipId: Long,
    val machineText: String,
    val text: String,
    /** One segment per line: "startMs<TAB>endMs<TAB>text". */
    val segments: String,
    val model: String,
    val language: String,
    val createdAt: Long,
    val edited: Boolean,
)

/** Auto-correct rule: whole-word "wrong" → "right", applied after every transcription. */
@Entity(tableName = "dictionary")
data class DictEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val wrong: String,
    val right: String,
)

/** Small settings that may reveal personal info (hint words, names) live in the encrypted DB. */
@Entity(tableName = "kv")
data class Kv(
    @PrimaryKey val name: String,
    val value: String,
)

data class EntryText(val entryId: Long, val text: String)

@Dao
interface TranscriptDao {
    @Query("SELECT * FROM transcripts WHERE clipId = :clipId")
    fun observe(clipId: Long): Flow<Transcript?>

    @Query("SELECT * FROM transcripts WHERE clipId = :clipId")
    suspend fun get(clipId: Long): Transcript?

    @Upsert
    suspend fun upsert(t: Transcript)

    @Query("DELETE FROM transcripts WHERE clipId = :clipId")
    suspend fun deleteForClip(clipId: Long)

    /** Transcript text per entry, oldest clip first (for timeline titles/previews). */
    @Query(
        "SELECT c.entryId AS entryId, t.text AS text FROM transcripts t " +
            "JOIN audio_clips c ON c.id = t.clipId ORDER BY c.createdAt"
    )
    fun observeEntryTexts(): Flow<List<EntryText>>

    @Query("SELECT id FROM audio_clips ORDER BY createdAt")
    suspend fun allClipIds(): List<Long>

    @Query("SELECT id FROM audio_clips WHERE id NOT IN (SELECT clipId FROM transcripts) ORDER BY createdAt")
    suspend fun untranscribedClipIds(): List<Long>

    @Query("SELECT * FROM audio_clips WHERE id = :id")
    suspend fun clip(id: Long): AudioClip?
}

@Dao
interface DictionaryDao {
    @Query("SELECT * FROM dictionary ORDER BY wrong COLLATE NOCASE")
    fun observeAll(): Flow<List<DictEntry>>

    @Query("SELECT * FROM dictionary")
    suspend fun all(): List<DictEntry>

    @Insert
    suspend fun insert(e: DictEntry)

    @Query("DELETE FROM dictionary WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface KvDao {
    @Query("SELECT value FROM kv WHERE name = :name")
    suspend fun get(name: String): String?

    @Query("SELECT value FROM kv WHERE name = :name")
    fun observe(name: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(kv: Kv)
}

suspend fun KvDao.getOr(name: String, default: String) = get(name) ?: default
suspend fun KvDao.set(name: String, value: String) = put(Kv(name, value))
