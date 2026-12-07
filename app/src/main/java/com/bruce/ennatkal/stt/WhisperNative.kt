package com.bruce.ennatkal.stt

import java.io.File

fun interface ProgressListener {
    /** 0..100 for the chunk currently being transcribed. */
    fun onProgress(percent: Int)
}

/** Thin JNI layer over whisper.cpp (see src/main/cpp/whisper_jni.cpp). */
object WhisperNative {
    @Volatile private var loaded = false

    @Synchronized
    fun load() {
        if (loaded) return
        // Use the ARMv8.2 half-precision build when the CPU supports it ("fphp"), else baseline.
        val fp16 = try {
            File("/proc/cpuinfo").readText().contains("fphp")
        } catch (e: Exception) {
            false
        }
        if (fp16) {
            try {
                System.loadLibrary("ennatkal_whisper_fp16")
                loaded = true
                return
            } catch (e: UnsatisfiedLinkError) {
                // fall through to baseline
            }
        }
        System.loadLibrary("ennatkal_whisper")
        loaded = true
    }

    @JvmStatic external fun nativeInit(modelPath: String): Long
    @JvmStatic external fun nativeFree(ctx: Long)
    @JvmStatic external fun nativeAbort()
    @JvmStatic external fun nativeSystemInfo(): String
    @JvmStatic external fun nativeTranscribe(
        ctx: Long, samples: FloatArray, language: String, prompt: String?, threads: Int, listener: ProgressListener?,
    ): Int
    @JvmStatic external fun nativeSegmentCount(ctx: Long): Int
    @JvmStatic external fun nativeSegmentText(ctx: Long, i: Int): ByteArray
    @JvmStatic external fun nativeSegmentT0(ctx: Long, i: Int): Long
    @JvmStatic external fun nativeSegmentT1(ctx: Long, i: Int): Long
    @JvmStatic external fun nativeDetectedLanguage(ctx: Long): String
}

class TranscriptionAborted : Exception("Cancelled")

/** One loaded model. Not thread-safe: use from a single worker. */
class WhisperModel private constructor(private var ctx: Long, val file: File) : AutoCloseable {

    /** Transcribes 16 kHz mono float samples; segment times are relative to [offsetMs]. */
    fun transcribe(
        samples: FloatArray, language: String, prompt: String?, threads: Int, offsetMs: Long,
        progress: ProgressListener?,
    ): List<TextFix.Segment> {
        check(ctx != 0L) { "Model closed" }
        val rc = WhisperNative.nativeTranscribe(ctx, samples, language, prompt, threads, progress)
        if (rc == -999) throw TranscriptionAborted()
        check(rc == 0) { "Whisper failed (code $rc)" }
        val n = WhisperNative.nativeSegmentCount(ctx)
        return (0 until n).map { i ->
            TextFix.Segment(
                startMs = offsetMs + WhisperNative.nativeSegmentT0(ctx, i),
                endMs = offsetMs + WhisperNative.nativeSegmentT1(ctx, i),
                // Lenient decode: a segment can end in the middle of a multi-byte Tamil character.
                text = String(WhisperNative.nativeSegmentText(ctx, i), Charsets.UTF_8),
            )
        }
    }

    fun detectedLanguage(): String = WhisperNative.nativeDetectedLanguage(ctx)

    override fun close() {
        if (ctx != 0L) WhisperNative.nativeFree(ctx)
        ctx = 0L
    }

    companion object {
        fun load(file: File): WhisperModel {
            WhisperNative.load()
            val ctx = WhisperNative.nativeInit(file.absolutePath)
            check(ctx != 0L) { "Couldn't load model ${file.name}. Is it a whisper.cpp ggml file?" }
            return WhisperModel(ctx, file)
        }

        /** Big cores only: using every core (incl. little ones) is usually slower. */
        fun defaultThreads(): Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 8).let { (it / 2).coerceAtLeast(2) + 1 }.coerceAtMost(6)
    }
}
