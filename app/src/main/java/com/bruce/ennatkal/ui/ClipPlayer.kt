package com.bruce.ennatkal.ui

import android.media.MediaPlayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bruce.ennatkal.audio.AudioCrypto
import com.bruce.ennatkal.audio.AudioStore
import com.bruce.ennatkal.data.AudioClip
import com.bruce.ennatkal.data.DiaryDatabase
import com.bruce.ennatkal.data.DictEntry
import com.bruce.ennatkal.data.TimelineLogic
import com.bruce.ennatkal.data.Transcript
import com.bruce.ennatkal.stt.ModelManager
import com.bruce.ennatkal.stt.SttStatus
import com.bruce.ennatkal.stt.TextFix
import com.bruce.ennatkal.stt.TranscriptionQueue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * One voice note: player (straight from the encrypted file, no plaintext on disk) and its
 * transcript. Tap a sentence to jump there in the audio.
 */
@Composable
fun ClipPlayer(clip: AudioClip, db: DiaryDatabase, audio: AudioCrypto, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var confirmReplace by remember { mutableStateOf<String?>(null) }
    val suggestions = remember { mutableStateListOf<Pair<String, String>>() }
    val duration = clip.durationMs.coerceAtLeast(1)

    val transcript by remember(clip.id) { db.transcripts().observe(clip.id) }.collectAsState(initial = null)
    val statusMap by TranscriptionQueue.status.collectAsStateWithLifecycle()
    val status = statusMap[clip.id]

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

    fun seekAndPlay(ms: Long) {
        position = ms
        ensurePlayer { it.seekTo(ms.toInt()); it.start(); playing = true }
    }

    fun transcribe(language: String?, replaceEdits: Boolean) {
        TranscriptionQueue.enqueue(ctx, db, audio, listOf(clip.id), language, replaceEdits)
    }

    fun requestRetranscribe(language: String?) {
        if (transcript?.edited == true) confirmReplace = language ?: "" else transcribe(language, false)
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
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
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        ModelManager.LANGUAGES.forEach { (code, label) ->
                            DropdownMenuItem(
                                text = { Text(if (transcript == null) "Transcribe ($label)" else "Re-transcribe ($label)") },
                                leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                                onClick = { menuOpen = false; requestRetranscribe(code) },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Delete voice note") },
                            leadingIcon = { Icon(Icons.Filled.Delete, null) },
                            onClick = { menuOpen = false; confirmDelete = true },
                        )
                    }
                }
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
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 12.dp)) }

            HorizontalDivider(Modifier.padding(horizontal = 12.dp))
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                when (status) {
                    is SttStatus.Queued -> Text("Waiting to transcribe…", style = MaterialTheme.typography.bodySmall)
                    is SttStatus.Running -> {
                        Text("Transcribing on this phone… ${status.percent}%", style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(
                            progress = { status.percent / 100f },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                    is SttStatus.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Transcription failed: ${status.message}", color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { transcribe(null, false) }) { Text("Retry") }
                    }
                    null -> {}
                }

                val t = transcript
                when {
                    editing -> {
                        PrivateTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            hint = "Transcript",
                            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                        )
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { editing = false }) { Text("Cancel") }
                            TextButton(onClick = {
                                val base = t ?: return@TextButton
                                editing = false
                                scope.launch {
                                    db.transcripts().upsert(base.copy(text = draft.trim(), edited = true))
                                    suggestions.clear()
                                    suggestions.addAll(TextFix.suggestRules(base.machineText, draft))
                                }
                            }) { Text("Save") }
                        }
                    }
                    t != null -> {
                        TranscriptText(t, position, playing) { ms -> seekAndPlay(ms) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                (if (t.edited) "Edited · " else "") + "${t.language} · ${t.model.removeSuffix(".bin")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { draft = t.text; editing = true }) { Icon(Icons.Filled.Edit, "Edit transcript") }
                        }
                    }
                    status == null -> TextButton(onClick = { transcribe(null, false) }) { Text("Transcribe") }
                }
            }
        }
    }

    if (suggestions.isNotEmpty()) {
        val checked = remember(suggestions.toList()) { mutableStateListOf(*Array(suggestions.size) { true }) }
        AlertDialog(
            onDismissRequest = { suggestions.clear() },
            title = { Text("Always fix these?") },
            text = {
                Column {
                    Text("Add to auto-correct, so future transcripts get them right:")
                    suggestions.forEachIndexed { i, (wrong, right) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = checked.getOrElse(i) { false }, onCheckedChange = { checked[i] = it })
                            Text("$wrong → $right")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val chosen = suggestions.filterIndexed { i, _ -> checked.getOrElse(i) { false } }
                    suggestions.clear()
                    scope.launch { chosen.forEach { (w, r) -> db.dictionary().insert(DictEntry(wrong = w, right = r)) } }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { suggestions.clear() }) { Text("Not now") } },
        )
    }

    confirmReplace?.let { lang ->
        AlertDialog(
            onDismissRequest = { confirmReplace = null },
            title = { Text("Replace your edits?") },
            text = { Text("You've edited this transcript. Re-transcribing can keep your edited text, or replace it with the new result.") },
            confirmButton = {
                TextButton(onClick = { confirmReplace = null; transcribe(lang.ifEmpty { null }, true) }) { Text("Replace") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplace = null; transcribe(lang.ifEmpty { null }, false) }) { Text("Keep my edits") }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this voice note?") },
            text = { Text("The recording and its transcript will be permanently deleted from this phone.") },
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

/** Unedited transcripts: one tappable chip per segment, current one highlighted while playing. */
@Composable
private fun TranscriptText(t: Transcript, positionMs: Long, playing: Boolean, onSeek: (Long) -> Unit) {
    val segments = remember(t.segments) { TextFix.decodeSegments(t.segments) }
    if (t.edited || segments.isEmpty()) {
        Text(t.text.ifEmpty { "(no speech detected)" }, style = MaterialTheme.typography.bodyLarge)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        segments.forEach { seg ->
            val current = playing && positionMs in seg.startMs until seg.endMs
            Text(
                seg.text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSeek(seg.startMs) }
                    .padding(vertical = 2.dp),
            )
        }
    }
}
