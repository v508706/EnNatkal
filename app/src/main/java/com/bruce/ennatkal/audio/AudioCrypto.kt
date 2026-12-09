package com.bruce.ennatkal.audio

import android.media.MediaDataSource
import com.bruce.ennatkal.data.AppSecret
import com.bruce.ennatkal.data.SecretDao
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/**
 * Audio encryption with Google Tink StreamingAead (AES256_GCM_HKDF_4KB):
 * authenticated, chunked encryption that also supports random-access decryption, so
 * playback can seek without ever writing the decrypted audio to disk.
 *
 * The Tink keyset is stored inside the SQLCipher database (table app_secrets), so it is
 * itself protected by the Keystore-wrapped database key and only usable while unlocked.
 * The file name is bound as associated data, so encrypted files can't be swapped.
 */
class AudioCrypto private constructor(private val aead: StreamingAead) {

    fun encryptFile(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        val tmp = File(dst.parentFile, dst.name + ".part")
        FileOutputStream(tmp).use { fos ->
            // Tink's encrypting stream closes the stream it writes to. Shield the real file stream
            // so we can still fsync it afterwards (syncing an already-closed file made Save crash in 0.2–0.3.1).
            val shield = object : FilterOutputStream(fos) {
                override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
                override fun close() = flush()
            }
            aead.newEncryptingStream(shield, ad(dst.name)).use { enc ->
                FileInputStream(src).use { it.copyTo(enc, 64 * 1024) }
            }
            fos.flush()
            fos.fd.sync()
        }
        check(tmp.renameTo(dst)) { "Could not finish writing ${dst.name}" }
    }

    /** Random-access decrypted view of an encrypted file, for MediaPlayer. */
    fun dataSource(file: File, plainSize: Long): MediaDataSource {
        val channel = aead.newSeekableDecryptingChannel(FileInputStream(file).channel, ad(file.name))
        return DecryptingMediaDataSource(channel, plainSize)
    }

    private fun ad(name: String) = "ennatkal-audio:$name".toByteArray()

    companion object {
        private const val SECRET_NAME = "audio_keyset_v1"
        @Volatile private var registered = false

        /** Loads (or creates on first use) the audio keyset. Call on a background thread. */
        fun load(secrets: SecretDao): AudioCrypto {
            if (!registered) {
                StreamingAeadConfig.register()
                registered = true
            }
            val stored = secrets.get(SECRET_NAME)
            val handle = if (stored != null) {
                TinkProtoKeysetFormat.parseKeyset(stored, InsecureSecretKeyAccess.get())
            } else {
                KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM_HKDF_4KB")).also {
                    secrets.insert(
                        AppSecret(SECRET_NAME, TinkProtoKeysetFormat.serializeKeyset(it, InsecureSecretKeyAccess.get()))
                    )
                }
            }
            @Suppress("DEPRECATION")
            return AudioCrypto(handle.getPrimitive(StreamingAead::class.java))
        }
    }
}

private class DecryptingMediaDataSource(
    private val channel: SeekableByteChannel,
    private val plainSize: Long,
) : MediaDataSource() {

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= plainSize) return -1
        if (size == 0) return 0
        channel.position(position)
        val bb = ByteBuffer.wrap(buffer, offset, size)
        var total = 0
        while (bb.hasRemaining()) {
            val n = channel.read(bb)
            if (n <= 0) break
            total += n
        }
        return if (total == 0) -1 else total
    }

    override fun getSize(): Long = plainSize

    @Synchronized
    override fun close() {
        channel.close()
    }
}
