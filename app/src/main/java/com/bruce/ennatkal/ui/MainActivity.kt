package com.bruce.ennatkal.ui

import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.bruce.ennatkal.audio.AudioStore
import com.bruce.ennatkal.audio.RecState
import com.bruce.ennatkal.audio.Recorder
import com.bruce.ennatkal.stt.autoTranscribe
import java.io.File
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.bruce.ennatkal.EnNatkalApp
import com.bruce.ennatkal.LockState
import com.bruce.ennatkal.Session
import com.bruce.ennatkal.security.KeyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Timeline : Screen
    data class Editor(val entryId: Long?) : Screen
    data object Privacy : Screen
    data object Speech : Screen
    data class Record(val entryId: Long?, val autoStart: Boolean) : Screen
}

const val ACTION_RECORD = "com.bruce.ennatkal.RECORD"

class MainActivity : FragmentActivity() {
    private val session: Session get() = (application as EnNatkalApp).session
    private val unlockError = mutableStateOf<String?>(null)
    private val unlocking = mutableStateOf(false)
    /** Set by the widget / shortcut / Quick Settings tile. */
    private val recordRequested = mutableStateOf(false)
    private val crashReport = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applySecureFlag()
        handleIntent(intent)
        crashReport.value = com.bruce.ennatkal.CrashLog.read(this)
        setContent {
            EnNatkalTheme {
                val state by session.state.collectAsStateWithLifecycle()
                when (val s = state) {
                    LockState.Locked -> {
                        // Widget / tile / shortcut: go straight to the unlock prompt.
                        LaunchedEffect(recordRequested.value) {
                            if (recordRequested.value && !unlocking.value && !session.isFirstRun) startUnlock()
                        }
                        LockScreen(
                        firstRun = session.isFirstRun,
                        busy = unlocking.value,
                        error = unlockError.value,
                        crashReport = crashReport.value,
                        onCopyCrash = {
                            val cm = getSystemService(android.content.ClipboardManager::class.java)
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("En Natkal crash report", crashReport.value ?: ""))
                            android.widget.Toast.makeText(this, "Copied. Paste it in your chat with Claude.", android.widget.Toast.LENGTH_LONG).show()
                        },
                        onDismissCrash = {
                            com.bruce.ennatkal.CrashLog.clear(this)
                            crashReport.value = null
                        },
                        onUnlock = ::startUnlock,
                    )
                    }
                    is LockState.Unlocked -> UnlockedApp(s)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_RECORD) recordRequested.value = true
    }

    override fun onResume() {
        super.onResume()
        applySecureFlag()
    }

    fun applySecureFlag() {
        if (session.secureScreen) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    @Composable
    private fun UnlockedApp(s: LockState.Unlocked) {
        var screen by remember {
            // Coming back to a recording that is still running (e.g. after an auto-lock)?
            mutableStateOf<Screen>(
                if (Recorder.state.value != RecState.Idle) Screen.Record(Recorder.targetEntryId, false)
                else Screen.Timeline
            )
        }
        var orphans by remember { mutableStateOf<List<File>>(emptyList()) }
        val scope = rememberCoroutineScope()

        LaunchedEffect(Unit) {
            orphans = withContext(Dispatchers.IO) { AudioStore.orphanRecordings(this@MainActivity) }
        }
        LaunchedEffect(recordRequested.value) {
            if (recordRequested.value) {
                recordRequested.value = false
                if (screen !is Screen.Record) screen = Screen.Record(null, autoStart = true)
            }
        }

        BackHandler(enabled = screen != Screen.Timeline) {
            screen = if (screen == Screen.Speech) Screen.Privacy else Screen.Timeline
        }
        when (val sc = screen) {
            Screen.Timeline -> TimelineScreen(
                db = s.db,
                onOpen = { screen = Screen.Editor(it) },
                onNew = { screen = Screen.Editor(null) },
                onRecord = { screen = Screen.Record(null, autoStart = true) },
                onPrivacy = { screen = Screen.Privacy },
                onLock = { session.lock() },
            )
            is Screen.Editor -> EditorScreen(
                db = s.db,
                audio = s.audio,
                entryId = sc.entryId,
                onDone = { screen = Screen.Timeline },
                onAddVoice = { id -> screen = Screen.Record(id, autoStart = true) },
            )
            is Screen.Record -> RecordScreen(
                db = s.db,
                audio = s.audio,
                entryId = sc.entryId,
                autoStart = sc.autoStart,
                onSaved = { id -> screen = Screen.Editor(id) },
                onCancel = { screen = if (sc.entryId != null) Screen.Editor(sc.entryId) else Screen.Timeline },
            )
            Screen.Privacy -> PrivacyScreen(
                session = session,
                onSecureChanged = { applySecureFlag() },
                onSpeech = { screen = Screen.Speech },
                onBack = { screen = Screen.Timeline },
            )
            Screen.Speech -> SpeechScreen(
                db = s.db,
                audio = s.audio,
                onBack = { screen = Screen.Privacy },
            )
        }

        orphans.firstOrNull { it != Recorder.currentFile && it.exists() }?.let { file ->
            val time = DateFormat.getTimeFormat(this).format(java.util.Date(AudioStore.startedAt(file)))
            val day = DateFormat.getMediumDateFormat(this).format(java.util.Date(AudioStore.startedAt(file)))
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Recovered a recording") },
                text = { Text("A recording from $day, $time wasn't saved (the app closed while recording). Keep it?") },
                confirmButton = {
                    TextButton(onClick = {
                        scope.launch {
                            try {
                                val id = withContext(Dispatchers.IO) {
                                    AudioStore.importRecording(this@MainActivity, s.db, s.audio, file, null)
                                }
                                orphans = orphans - file
                                screen = Screen.Editor(id)
                                try {
                                    autoTranscribe(this@MainActivity, s.db, s.audio)
                                } catch (e: Throwable) {
                                    com.bruce.ennatkal.CrashLog.record(this@MainActivity, e, "auto-transcribe")
                                }
                            } catch (e: Throwable) {
                                com.bruce.ennatkal.CrashLog.record(this@MainActivity, e, "recover recording")
                                com.bruce.ennatkal.CrashLog.step(this@MainActivity, null)
                                orphans = orphans - file // hide for now; offered again next unlock
                                android.widget.Toast.makeText(
                                    this@MainActivity,
                                    "Couldn't save the recording (${e.javaClass.simpleName}). It's kept and will be offered again.",
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    }) { Text("Keep") }
                },
                dismissButton = {
                    TextButton(onClick = { file.delete(); orphans = orphans - file }) { Text("Discard") }
                },
            )
        }
    }

    private fun startUnlock() {
        unlockError.value = null
        try {
            KeyManager.ensureMasterKey()
        } catch (e: Exception) {
            unlockError.value =
                "Please set a screen lock (PIN, pattern or fingerprint) in phone Settings first. " +
                    "En Natkal uses it to protect your diary."
            return
        }
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    openDiary()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        unlockError.value = errString.toString()
                    }
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock En Natkal")
            .setSubtitle("என் நாட்கள்")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }

    private fun openDiary() {
        unlocking.value = true
        lifecycleScope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    session.openAfterAuth()
                    null
                } catch (e: android.security.keystore.KeyPermanentlyInvalidatedException) {
                    "The phone's screen lock was removed, so the diary key is gone. " +
                        "Restore from your encrypted backup."
                } catch (e: android.security.keystore.UserNotAuthenticatedException) {
                    "Unlock took too long. Please try again."
                } catch (e: Exception) {
                    "Could not open the diary: ${e.javaClass.simpleName}"
                }
            }
            unlocking.value = false
            unlockError.value = error
        }
    }
}
