package com.bruce.ennatkal.ui

import android.media.MediaPlayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bruce.ennatkal.audio.AudioCrypto
import com.bruce.ennatkal.audio.AudioStore
import com.bruce.ennatkal.data.AudioClip
import com.bruce.ennatkal.data.TimelineLogic
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Plays an encrypted clip straight from the decrypting data source (no plaintext on disk). */
@Composable
fun ClipPlayer(clip: AudioClip, audio: AudioCrypto, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val duration = clip.durationMs.coerceAtLeast(1)

    DisposableEffect(clip.id) {
        onDispose { player?.release(); player = null }
    }
    LaunchedEffect(playing) {
        while (playing) {
            player?.let { position = it.currentPosition.toLong() }
            delay(200)
        }
    }

    fun ensurePlayer(onReady: (MediaPlayer) -> Unit) {
        player?.let { onReady(it); return }
        try {
            val mp = MediaPlayer()
            mp.setDataSource(audio.dataSource(AudioStore.fileFor(ctx, clip), clip.sizeBytes))
            mp.setOnCompletionListener { playing = false; position = 0; it.seekTo(0) }
            mp.setOnPreparedListener { player = it; onReady(it) }
            mp.setOnErrorListener { _, _, _ -> error = "Can't play this clip"; playing = false; true }
            mp.prepareAsync()
        } catch (e: Exception) {
            error = "Can't open this clip"
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    if (playing) { player?.pause(); playing = false }
                    else ensurePlayer { it.start(); playing = true }
                }) {
                    if (playing) Text("❚❚", fontSize = 18.sp) else Icon(Icons.Filled.PlayArrow, "Play")
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "🎙 " + Instant.ofEpochMilli(clip.createdAt).atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("h:mm a")),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        "${TimelineLogic.formatDuration(position)} / ${TimelineLogic.formatDuration(clip.durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete voice note") }
            }
            Slider(
                value = (position.toFloat() / duration).coerceIn(0f, 1f),
                onValueChange = { f ->
                    val target = (f * duration).toLong()
                    position = target
                    ensurePlayer { it.seekTo(target.toInt()) }
                },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this voice note?") },
            text = { Text("The recording will be permanently deleted from this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    player?.release(); player = null; playing = false
                    onDelete()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
