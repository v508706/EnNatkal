package com.bruce.ennatkal

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.bruce.ennatkal.audio.AudioCrypto
import com.bruce.ennatkal.data.DiaryDatabase
import com.bruce.ennatkal.security.KeyManager
import com.bruce.ennatkal.stt.TranscriptionQueue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface LockState {
    data object Locked : LockState
    data class Unlocked(val db: DiaryDatabase, val audio: AudioCrypto) : LockState
}

class EnNatkalApp : Application() {
    lateinit var session: Session
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        session = Session(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(session)
        TranscriptionQueue.onIdle = { session.closeIfLocked() }
    }
}

/** Holds the open (decrypted) database only while unlocked. */
class Session(private val app: Context) : DefaultLifecycleObserver {
    val prefs: SharedPreferences = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<LockState>(LockState.Locked)
    val state: StateFlow<LockState> = _state

    private var backgroundedAt = 0L
    /** DB kept open after locking only while a transcription finishes. */
    private var retained: LockState.Unlocked? = null

    var lockTimeoutSeconds: Int
        get() = prefs.getInt("lock_timeout_s", 60)
        set(v) { prefs.edit().putInt("lock_timeout_s", v).apply() }

    var secureScreen: Boolean
        get() = prefs.getBoolean("flag_secure", true)
        set(v) { prefs.edit().putBoolean("flag_secure", v).apply() }

    val isFirstRun: Boolean get() = !KeyManager.hasDatabaseKey(prefs)

    /** Call on a background thread right after the user authenticated. */
    @Synchronized
    fun openAfterAuth() {
        if (_state.value is LockState.Unlocked) return
        retained?.let { _state.value = it; retained = null; return }
        val key = KeyManager.databaseKey(prefs)
        try {
            val db = DiaryDatabase.open(app, key)
            val audio = AudioCrypto.load(db.secrets())
            _state.value = LockState.Unlocked(db, audio)
        } finally {
            key.fill(0)
        }
    }

    @Synchronized
    fun lock() {
        val open = _state.value as? LockState.Unlocked ?: return
        _state.value = LockState.Locked
        if (TranscriptionQueue.isBusy) {
            retained = open // closed by closeIfLocked() once the queue is idle
        } else {
            open.db.close()
        }
    }

    @Synchronized
    fun closeIfLocked() {
        if (_state.value == LockState.Locked) {
            retained?.db?.close()
            retained = null
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        backgroundedAt = SystemClock.elapsedRealtime()
        if (lockTimeoutSeconds == 0) lock()
    }

    override fun onStart(owner: LifecycleOwner) {
        // Timeout 0 already locked in onStop; re-checking here would re-lock right after a
        // screen-lock PIN unlock (the PIN screen briefly puts the app in the background).
        if (backgroundedAt == 0L || lockTimeoutSeconds == 0) return
        val away = (SystemClock.elapsedRealtime() - backgroundedAt) / 1000
        if (away >= lockTimeoutSeconds) lock()
    }
}
