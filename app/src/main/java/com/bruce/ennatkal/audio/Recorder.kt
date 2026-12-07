package com.bruce.ennatkal.audio

import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

sealed interface RecState {
    data object Idle : RecState
    data class Active(val elapsedMs: Long, val paused: Boolean, val maxReached: Boolean = false) : RecState
}

/**
 * Records AAC in an ADTS stream (16 kHz mono, 48 kbps ≈ 360 KB/min).
 * ADTS is a sequence of self-contained frames, so if the app or phone dies mid-recording,
 * everything written so far is still playable — that's the crash safety.
 * The in-progress file sits in noBackupFilesDir/rec/ (app-private) and is encrypted and
 * deleted as soon as it is saved.
 */
object Recorder {
    const val MAX_MS = 30 * 60 * 1000L
    private const val LEVEL_BARS = 48

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow<RecState>(RecState.Idle)
    val state: StateFlow<RecState> = _state
    private val _levels = MutableStateFlow(List(LEVEL_BARS) { 0f })
    val levels: StateFlow<List<Float>> = _levels

    private var recorder: MediaRecorder? = null
    private var ticker: Job? = null
    private var accumulatedMs = 0L
    private var segmentStart = 0L

    var currentFile: File? = null
        private set
    /** Entry the recording will be attached to (null = create a new entry). */
    var targetEntryId: Long? = null
        private set

    fun recordingsDir(ctx: Context) = File(ctx.noBackupFilesDir, "rec").apply { mkdirs() }

    fun start(ctx: Context, entryId: Long?) {
        if (_state.value != RecState.Idle) return
        val app = ctx.applicationContext
        val file = File(recordingsDir(app), "rec-${System.currentTimeMillis()}.aac")
        val mr = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(app) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(16_000)
            mr.setAudioChannels(1)
            mr.setAudioEncodingBitRate(48_000)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
        } catch (e: Exception) {
            mr.release()
            file.delete()
            throw e
        }
        recorder = mr
        currentFile = file
        targetEntryId = entryId
        accumulatedMs = 0L
        segmentStart = SystemClock.elapsedRealtime()
        _levels.value = List(LEVEL_BARS) { 0f }
        _state.value = RecState.Active(0, paused = false)
        // Plain startService (we're in the foreground): the service then promotes itself to a
        // foreground service. If the phone refuses that, recording still works while the app is open.
        try {
            app.startService(Intent(app, RecorderService::class.java))
        } catch (e: Exception) {
            com.bruce.ennatkal.CrashLog.record(app, e, "start RecorderService")
        }
        startTicker()
    }

    fun pause() {
        val s = _state.value as? RecState.Active ?: return
        if (s.paused) return
        recorder?.pause()
        accumulatedMs += SystemClock.elapsedRealtime() - segmentStart
        _state.value = s.copy(elapsedMs = accumulatedMs, paused = true)
    }

    fun resume() {
        val s = _state.value as? RecState.Active ?: return
        if (!s.paused || s.maxReached) return
        recorder?.resume()
        segmentStart = SystemClock.elapsedRealtime()
        _state.value = s.copy(paused = false)
    }

    /** Stops and returns the finished (unencrypted, private) file, or null if nothing was captured. */
    fun stop(ctx: Context): File? {
        val file = currentFile
        val ok = finish(ctx)
        return if (ok && file != null && file.length() > 0) file else { file?.delete(); null }
    }

    fun discard(ctx: Context) {
        val file = currentFile
        finish(ctx)
        file?.delete()
    }

    private fun finish(ctx: Context): Boolean {
        ticker?.cancel()
        var ok = true
        recorder?.let {
            try { it.stop() } catch (e: RuntimeException) { ok = false } // no audio captured
            it.release()
        }
        recorder = null
        currentFile = null
        targetEntryId = null
        _state.value = RecState.Idle
        ctx.applicationContext.stopService(Intent(ctx.applicationContext, RecorderService::class.java))
        return ok
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val s = _state.value as? RecState.Active ?: break
                if (!s.paused) {
                    val elapsed = accumulatedMs + (SystemClock.elapsedRealtime() - segmentStart)
                    val amp = try { recorder?.maxAmplitude ?: 0 } catch (e: Exception) { 0 }
                    val level = (amp / 32767f).coerceIn(0f, 1f)
                    _levels.value = _levels.value.drop(1) + level
                    if (elapsed >= MAX_MS) {
                        pause()
                        _state.value = (_state.value as RecState.Active).copy(maxReached = true)
                    } else {
                        _state.value = s.copy(elapsedMs = elapsed)
                    }
                }
                delay(100)
            }
        }
    }
}
