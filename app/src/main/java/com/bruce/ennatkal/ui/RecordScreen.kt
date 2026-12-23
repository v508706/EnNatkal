package com.bruce.ennatkal.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bruce.ennatkal.R
import com.bruce.ennatkal.audio.AudioCrypto
import com.bruce.ennatkal.audio.AudioStore
import com.bruce.ennatkal.audio.RecState
import com.bruce.ennatkal.audio.Recorder
import com.bruce.ennatkal.data.DiaryDatabase
import com.bruce.ennatkal.data.TimelineLogic
import com.bruce.ennatkal.stt.autoTranscribe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordScreen(
    db: DiaryDatabase,
    audio: AudioCrypto,
    entryId: Long?,
    autoStart: Boolean,
    onSaved: (Long) -> Unit,
    onCancel: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Recorder.state.collectAsStateWithLifecycle()
    val levels by Recorder.levels.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    fun begin() {
        error = null
        try {
            Recorder.start(ctx, entryId)
        } catch (e: Exception) {
            com.bruce.ennatkal.CrashLog.record(ctx, e, "Recorder.start")
            error = "Couldn't start the microphone (${e.javaClass.simpleName}). Is another app using it?"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) begin()
        else error = "Microphone permission is needed to record. You can allow it in phone Settings → Apps → En Natkal."
    }

    fun requestAndStart() {
        val needed = buildList {
            if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            val prefs = ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
            if (Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                !prefs.getBoolean("asked_notifications", false)
            ) {
                prefs.edit().putBoolean("asked_notifications", true).apply()
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            begin()
        } else {
            try {
                permissionLauncher.launch(needed.toTypedArray())
            } catch (e: Exception) {
                com.bruce.ennatkal.CrashLog.record(ctx, e, "permission request")
                if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
                else error = "Please allow the microphone for En Natkal in phone Settings → Apps → En Natkal → Permissions."
            }
        }
    }

    LaunchedEffect(Unit) {
        if (autoStart && Recorder.state.value == RecState.Idle) requestAndStart()
    }

    fun save() {
        saving = true
        val target = Recorder.targetEntryId ?: entryId
        com.bruce.ennatkal.CrashLog.step(ctx, "save: stopping recorder")
        val file = Recorder.stop(ctx)
        scope.launch {
            if (file == null) {
                com.bruce.ennatkal.CrashLog.step(ctx, null)
                saving = false
                error = "Nothing was recorded."
                return@launch
            }
            val id = try {
                withContext(Dispatchers.IO) { AudioStore.importRecording(ctx, db, audio, file, target) }
            } catch (e: Throwable) {
                com.bruce.ennatkal.CrashLog.record(ctx, e, "save recording")
                com.bruce.ennatkal.CrashLog.step(ctx, null)
                saving = false
                error = "Couldn't save (${e.javaClass.simpleName}). The recording is kept; it will be offered again next time you unlock."
                return@launch
            }
            try {
                autoTranscribe(ctx, db, audio)
            } catch (e: Throwable) {
                com.bruce.ennatkal.CrashLog.record(ctx, e, "auto-transcribe")
            }
            onSaved(id)
        }
    }

    val active = state as? RecState.Active
    BackHandler {
        if (active != null) confirmDiscard = true else onCancel()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (entryId != null) "Add voice note" else "Voice entry") },
                navigationIcon = {
                    IconButton(onClick = { if (active != null) confirmDiscard = true else onCancel() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                TimelineLogic.formatDuration(active?.elapsedMs ?: 0),
                fontSize = 56.sp,
                style = MaterialTheme.typography.displayMedium,
            )
            Text(
                when {
                    saving -> "Encrypting & saving…"
                    active == null -> "Tap the mic and talk about your day"
                    active.maxReached -> "30-minute limit reached. Save this one, then start another."
                    active.paused -> "Paused"
                    else -> "Recording…"
                },
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            LevelBars(levels, active != null && !active.paused, Modifier.fillMaxWidth().height(80.dp))
            Spacer(Modifier.height(40.dp))

            when {
                saving -> CircularProgressIndicator()
                active == null -> FilledIconButton(
                    onClick = ::requestAndStart,
                    modifier = Modifier.size(112.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(painterResource(R.drawable.ic_mic), "Start recording", Modifier.size(56.dp))
                }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { confirmDiscard = true }) {
                        Icon(Icons.Filled.Close, null); Text(" Discard")
                    }
                    if (!active.maxReached) {
                        FilledIconButton(onClick = { if (active.paused) Recorder.resume() else Recorder.pause() }, modifier = Modifier.size(72.dp)) {
                            if (active.paused) Icon(Icons.Filled.PlayArrow, "Resume", Modifier.size(36.dp))
                            else Text("❚❚", fontSize = 22.sp)
                        }
                    }
                    Button(onClick = ::save) {
                        Icon(Icons.Filled.Check, null); Text(" Save")
                    }
                }
            }
            if (error != null) {
                Spacer(Modifier.height(16.dp))
                Text(error!!, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "Keeps recording with the screen off. Audio is encrypted as soon as you save.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this recording?") },
            text = { Text("The audio will be deleted and can't be recovered.") },
            confirmButton = {
                TextButton(
                    onClick = { confirmDiscard = false; Recorder.discard(ctx); onCancel() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep recording") } },
        )
    }
}

@Composable
private fun LevelBars(levels: List<Float>, live: Boolean, modifier: Modifier) {
    val color = if (live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Canvas(modifier) {
        val n = levels.size
        if (n == 0) return@Canvas
        val slot = size.width / n
        val barW = slot * 0.6f
        levels.forEachIndexed { i, v ->
            val h = (size.height * (0.06f + 0.94f * kotlin.math.sqrt(v))).coerceAtMost(size.height)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * slot + (slot - barW) / 2, (size.height - h) / 2),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2),
            )
        }
    }
}
