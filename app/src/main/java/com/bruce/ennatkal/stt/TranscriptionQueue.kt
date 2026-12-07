package com.bruce.ennatkal.stt

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.bruce.ennatkal.audio.AudioCrypto
import com.bruce.ennatkal.audio.AudioStore
import com.bruce.ennatkal.data.DiaryDatabase
import com.bruce.ennatkal.data.Transcript
import com.bruce.ennatkal.data.getOr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File

sealed interface SttStatus {
    data object Queued : SttStatus
    data class Running(val percent: Int) : SttStatus
    data class Failed(val message: String) : SttStatus
}

/**
 * Single background worker that transcribes voice clips one at a time, on the phone.
 * Runs while the diary is unlocked; if the user locks mid-job, the job finishes first and
 * the database is closed right after (see Session.lock).
 */
object TranscriptionQueue {
    private data class Task(
        val clipId: Long, val language: String?, val replaceEdits: Boolean,
        val db: DiaryDatabase, val audio: AudioCrypto,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pending = ArrayDeque<Task>()
    private var worker: Job? = null

    private val _status = MutableStateFlow<Map<Long, SttStatus>>(emptyMap())
    val status: StateFlow<Map<Long, SttStatus>> = _status

    /** Called when the queue becomes empty (Session uses it to close a deferred-locked DB). */
    @Volatile var onIdle: (() -> Unit)? = null

    val isBusy: Boolean @Synchronized get() = worker?.isActive == true

    @Synchronized
    fun enqueue(
        ctx: Context, db: DiaryDatabase, audio: AudioCrypto, clipIds: List<Long>,
        language: String? = null, replaceEdits: Boolean = false,
    ) {
        if (clipIds.isEmpty()) return
        for (id in clipIds) {
            pending.removeAll { it.clipId == id }
            pending.addLast(Task(id, language, replaceEdits, db, audio))
            setStatus(id, SttStatus.Queued)
        }
        if (worker?.isActive != true) {
            val app = ctx.applicationContext
            try {
                app.startService(Intent(app, TranscribeService::class.java))
            } catch (e: Exception) {
                com.bruce.ennatkal.CrashLog.record(app, e, "start TranscribeService")
            }
            worker = scope.launch { runLoop(app) }
        }
    }

    /** Stops the current job and clears the queue. */
    @Synchronized
    fun cancelAll() {
        pending.clear()
        _status.value = _status.value.filterValues { it is SttStatus.Failed }
        WhisperNative.nativeAbort()
    }

    /** Takes the next task; when none is left, marks the worker finished atomically. */
    @Synchronized private fun next(): Task? =
        pending.removeFirstOrNull() ?: run { worker = null; null }

    private suspend fun runLoop(ctx: Context) {
        val models = ModelCache()
        try {
            while (true) {
                val task = next() ?: break
                try {
                    process(ctx, task, models)
                    clearStatus(task.clipId)
                } catch (e: TranscriptionAborted) {
                    clearStatus(task.clipId)
                } catch (e: Throwable) {
                    setStatus(task.clipId, SttStatus.Failed(e.message ?: e.javaClass.simpleName))
                }
            }
        } finally {
            models.close()
            if (!isBusy) {
                ctx.stopService(Intent(ctx, TranscribeService::class.java))
                onIdle?.invoke()
            }
        }
    }

    private suspend fun process(ctx: Context, t: Task, models: ModelCache) {
        val db = t.db
        val clip = db.transcripts().clip(t.clipId) ?: return
        val kv = db.kv()
        val lang = t.language ?: kv.getOr(ModelManager.KV_LANG, "auto")
        val modelFile = ModelManager.resolve(ctx, db, lang)
        val m = models.get(modelFile)
        val prompt = TextFix.hintPrompt(kv.getOr(ModelManager.KV_HINTS, "")).ifEmpty { null }
        val threads = WhisperModel.defaultThreads()
        val totalMs = clip.durationMs.coerceAtLeast(1)

        setStatus(t.clipId, SttStatus.Running(0))
        val segments = mutableListOf<TextFix.Segment>()
        var detected = ""
        val source = t.audio.dataSource(AudioStore.fileFor(ctx, clip), clip.sizeBytes)
        try {
            AudioDecoder().decode(source) { samples, offsetMs ->
                val chunkMs = samples.size * 1000L / AudioDecoder.SR
                segments += m.transcribe(samples, lang, prompt, threads, offsetMs) { p ->
                    val done = offsetMs + chunkMs * p / 100
                    setStatus(t.clipId, SttStatus.Running((done * 100 / totalMs).toInt().coerceIn(0, 99)))
                }
                if (detected.isEmpty()) detected = m.detectedLanguage()
            }
        } finally {
            source.close()
        }

        val rules = db.dictionary().all().map { it.wrong to it.right }
        val cleaned = segments
            .map { it.copy(text = TextFix.applyDictionary(TextFix.cleanSegment(it.text), rules)) }
            .filter { it.text.isNotEmpty() }
        val machine = TextFix.joinSegments(cleaned)
        val existing = db.transcripts().get(t.clipId)
        val keepEdits = existing?.edited == true && !t.replaceEdits
        db.transcripts().upsert(
            Transcript(
                clipId = t.clipId,
                machineText = machine,
                text = if (keepEdits) existing!!.text else machine,
                segments = TextFix.encodeSegments(cleaned),
                model = modelFile.name,
                language = if (lang == "auto") detected.ifEmpty { "auto" } else lang,
                createdAt = System.currentTimeMillis(),
                edited = keepEdits,
            )
        )
    }

    /** Keeps one model loaded across consecutive clips (loading takes a few seconds). */
    private class ModelCache : AutoCloseable {
        private var model: WhisperModel? = null
        fun get(file: File): WhisperModel {
            model?.let { if (it.file == file) return it; it.close() }
            return WhisperModel.load(file).also { model = it }
        }
        override fun close() { model?.close(); model = null }
    }

    /**
     * Benchmark: transcribe the first ~30 s of [clipId] with [file]. Returns (seconds, text).
     * Runs on the caller's (background) thread; don't call while the queue is busy.
     */
    fun benchmark(ctx: Context, db: DiaryDatabase, audio: AudioCrypto, clipId: Long, file: File, lang: String): Pair<Double, String> =
        runBlocking {
            val clip = db.transcripts().clip(clipId) ?: error("Clip not found")
            val prompt = TextFix.hintPrompt(db.kv().getOr(ModelManager.KV_HINTS, "")).ifEmpty { null }
            var first: FloatArray? = null
            val source = audio.dataSource(AudioStore.fileFor(ctx, clip), clip.sizeBytes)
            try {
                AudioDecoder(chunkSeconds = 30).decode(source) { s, _ -> if (first == null) first = s }
            } finally {
                source.close()
            }
            val samples = first ?: error("Clip is empty")
            WhisperModel.load(file).use { m ->
                val t0 = SystemClock.elapsedRealtime()
                val segs = m.transcribe(samples, lang, prompt, WhisperModel.defaultThreads(), 0, null)
                val secs = (SystemClock.elapsedRealtime() - t0) / 1000.0
                secs to TextFix.joinSegments(segs)
            }
        }

    private fun setStatus(id: Long, s: SttStatus) {
        _status.value = _status.value + (id to s)
    }

    private fun clearStatus(id: Long) {
        _status.value = _status.value - id
    }
}

/** Queue every voice note that has no transcript yet, if auto-transcribe is on (default on). */
suspend fun autoTranscribe(ctx: Context, db: DiaryDatabase, audio: AudioCrypto) {
    if (db.kv().getOr(ModelManager.KV_AUTO, "1") != "1") return
    TranscriptionQueue.enqueue(ctx, db, audio, db.transcripts().untranscribedClipIds())
}
