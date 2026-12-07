package com.bruce.ennatkal.stt

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.bruce.ennatkal.data.DiaryDatabase
import com.bruce.ennatkal.data.getOr
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

data class ModelInfo(val file: File, val bundled: Boolean) {
    val name: String get() = file.name
    val sizeMb: Long get() = file.length() / (1024 * 1024)
}

/** Whisper model files in app-private storage (filesDir/models). */
object ModelManager {
    const val BUNDLED = "ggml-base-q5_1.bin"
    private const val ASSET = "models/$BUNDLED"

    // Private settings (stored in the encrypted DB).
    const val KV_LANG = "stt_lang_default"      // auto | en | ta
    const val KV_AUTO = "stt_auto"              // "1" = transcribe after saving
    const val KV_HINTS = "stt_hints"
    fun kvModelFor(lang: String) = "stt_model_$lang"

    val LANGUAGES = listOf("auto" to "Auto-detect", "en" to "English", "ta" to "Tamil")

    fun dir(ctx: Context) = File(ctx.filesDir, "models").apply { mkdirs() }

    /** Copies the model shipped inside the APK to storage on first use. */
    @Synchronized
    fun ensureBundled(ctx: Context): File? {
        val dst = File(dir(ctx), BUNDLED)
        if (dst.exists() && dst.length() > 0) return dst
        return try {
            val tmp = File(dir(ctx), "$BUNDLED.part")
            ctx.assets.open(ASSET).use { input -> FileOutputStream(tmp).use { input.copyTo(it, 1 shl 20) } }
            tmp.renameTo(dst)
            dst
        } catch (e: Exception) {
            null // APK built without the bundled model
        }
    }

    fun list(ctx: Context): List<ModelInfo> {
        ensureBundled(ctx)
        return dir(ctx).listFiles().orEmpty()
            .filter { it.isFile && it.extension == "bin" }
            .sortedBy { it.name }
            .map { ModelInfo(it, it.name == BUNDLED) }
    }

    /** Model chosen for [lang], falling back to the bundled one. */
    suspend fun resolve(ctx: Context, db: DiaryDatabase, lang: String): File {
        val chosen = db.kv().getOr(kvModelFor(lang), "")
        val f = File(dir(ctx), chosen)
        if (chosen.isNotEmpty() && f.exists()) return f
        return ensureBundled(ctx) ?: list(ctx).firstOrNull()?.file
            ?: error("No speech model installed. Import one in Settings → Speech & models.")
    }

    /** Imports a whisper.cpp model chosen with the file picker. Returns the stored file. */
    fun import(ctx: Context, uri: Uri): File {
        val display = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "model.bin"
        val safe = display.replace(Regex("[^A-Za-z0-9._-]"), "_").let { if (it.endsWith(".bin")) it else "$it.bin" }
        val tmp = File(dir(ctx), "$safe.part")
        ctx.contentResolver.openInputStream(uri)!!.use { input ->
            FileOutputStream(tmp).use { input.copyTo(it, 1 shl 20) }
        }
        if (!looksLikeWhisperModel(tmp)) {
            tmp.delete()
            error("That file isn't a whisper.cpp model (ggml .bin).")
        }
        val dst = File(dir(ctx), safe)
        dst.delete()
        check(tmp.renameTo(dst)) { "Couldn't save the model" }
        return dst
    }

    /** whisper.cpp ggml files start with the magic 0x67676d6c ("lmgg" on disk). */
    fun looksLikeWhisperModel(f: File): Boolean = try {
        RandomAccessFile(f, "r").use { raf ->
            val b = ByteArray(4)
            raf.readFully(b)
            String(b, Charsets.US_ASCII) == "lmgg"
        }
    } catch (e: Exception) {
        false
    }

    fun delete(ctx: Context, model: ModelInfo): Boolean = !model.bundled && model.file.delete()
}
