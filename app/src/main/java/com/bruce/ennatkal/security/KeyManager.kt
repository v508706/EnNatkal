package com.bruce.ennatkal.security

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Key design (no home-made crypto):
 * - A random 256-bit "database key" encrypts the diary (via SQLCipher).
 * - That database key is stored only in wrapped (encrypted) form in app prefs.
 * - The wrapping key is an AES-256-GCM key inside the Android Keystore (hardware-backed,
 *   StrongBox when available). It never leaves the secure hardware and can only be used
 *   for 30 s after the user unlocks with fingerprint or screen-lock PIN.
 * - setInvalidatedByBiometricEnrollment(false): adding a new fingerprint must NOT
 *   destroy the diary.
 * Consequence: removing the phone's screen lock or factory reset makes the diary
 * unreadable. The encrypted backup (M6) with its own passphrase is the recovery path.
 */
object KeyManager {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "ennatkal_master_v1"
    private const val PREF_WRAPPED = "wrapped_db_key_v1"
    private const val AUTH_WINDOW_SECONDS = 30

    fun hasMasterKey(): Boolean =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.containsAlias(ALIAS)

    /** Throws if the phone has no secure screen lock. */
    fun ensureMasterKey() {
        if (hasMasterKey()) return
        try {
            generate(strongBox = true)
        } catch (e: StrongBoxUnavailableException) {
            generate(strongBox = false)
        }
    }

    private fun generate(strongBox: Boolean) {
        val spec = KeyGenParameterSpec.Builder(
            ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(
                AUTH_WINDOW_SECONDS,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
            )
            .setInvalidatedByBiometricEnrollment(false)
            .setIsStrongBoxBacked(strongBox)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(spec)
            generateKey()
        }
    }

    private fun masterKey(): SecretKey =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(ALIAS, null) as SecretKey

    /**
     * Returns the database key. First call creates and wraps it.
     * Must be called within the auth window right after a successful unlock.
     */
    fun databaseKey(prefs: SharedPreferences): ByteArray {
        val stored = prefs.getString(PREF_WRAPPED, null)
        if (stored == null) {
            val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, masterKey())
            val ct = cipher.doFinal(raw)
            val encoded = b64(cipher.iv) + ":" + b64(ct)
            check(prefs.edit().putString(PREF_WRAPPED, encoded).commit()) { "Could not save key" }
            return raw
        }
        val (ivPart, ctPart) = stored.split(":", limit = 2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(128, unb64(ivPart)))
        return cipher.doFinal(unb64(ctPart))
    }

    fun hasDatabaseKey(prefs: SharedPreferences): Boolean = prefs.contains(PREF_WRAPPED)

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
