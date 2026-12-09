package com.bruce.ennatkal.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import com.bruce.ennatkal.data.AudioClip
import com.bruce.ennatkal.data.DiaryDatabase
import com.bruce.ennatkal.data.Entry
import androidx.room.withTransaction
import java.io.File
import java.util.UUID

/** Moves finished recordings into encrypted storage and links them to entries. */
object AudioStore {

    fun audioDir(ctx: Context) = File(ctx.filesDir, "audio").apply { mkdirs() }

    fun fileFor(ctx: Context, clip: AudioClip) = File(audioDir(ctx), clip.fileName)

    /** Recording start time, from the "rec-<millis>.aac" file name. */
    fun startedAt(file: File): Long =
        file.nameWithoutExtension.removePrefix("rec-").toLongOrNull() ?: file.lastModified()

    /** Unsaved recordings left behind by a crash (excluding the one recording right now). */
    fun orphanRecordings(ctx: Context): List<File> {
        val current = Recorder.currentFile
        return Recorder.recordingsDir(ctx).listFiles().orEmpty()
            .filter { it.isFile && it.extension == "aac" && it != current }
            .sortedBy { it.name }
    }

    fun durationMs(file: File): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (e: Exception) {
            null
        } finally {
            r.release()
        } ?: (file.length() * 8 * 1000 / 48_000) // estimate from the 48 kbps bitrate
    }

    /**
     * Encrypts [src] into storage, deletes the plaintext, and attaches it to [entryId]
     * (or a new entry). Returns the entry id. Call on a background thread.
     */
    suspend fun importRecording(
        ctx: Context, db: DiaryDatabase, crypto: AudioCrypto, src: File, entryId: Long?,
    ): Long {
        val started = startedAt(src)
        val duration = durationMs(src)
        val plainSize = src.length()
        val name = UUID.randomUUID().toString() + ".enc"
        val dst = File(audioDir(ctx), name)
        // Leftovers from an earlier failed attempt.
        audioDir(ctx).listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
        try {
            crypto.encryptFile(src, dst)
        } catch (e: Throwable) {
            dst.delete()
            throw e
        }
        val id = db.withTransaction {
            val id = entryId?.takeIf { db.entries().get(it) != null }
                ?: db.entries().insert(Entry(createdAt = started, updatedAt = started, title = "", body = ""))
            db.clips().insert(
                AudioClip(entryId = id, fileName = name, createdAt = started, durationMs = duration, sizeBytes = plainSize)
            )
            id
        }
        src.delete() // only after the encrypted copy and the DB rows are safely in place
        return id
    }

    suspend fun deleteClip(ctx: Context, db: DiaryDatabase, clip: AudioClip) {
        db.transcripts().deleteForClip(clip.id)
        db.clips().delete(clip)
        fileFor(ctx, clip).delete()
    }

    suspend fun deleteEntry(ctx: Context, db: DiaryDatabase, entry: Entry) {
        db.clips().forEntry(entry.id).forEach { deleteClip(ctx, db, it) }
        db.entries().delete(entry)
    }
}
