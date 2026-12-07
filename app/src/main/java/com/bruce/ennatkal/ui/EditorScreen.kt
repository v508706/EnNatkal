package com.bruce.ennatkal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bruce.ennatkal.data.Entry
import com.bruce.ennatkal.audio.AudioCrypto
import com.bruce.ennatkal.audio.AudioStore
import com.bruce.ennatkal.data.AudioClip
import com.bruce.ennatkal.data.DiaryDatabase
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.bruce.ennatkal.R
import kotlinx.coroutines.flow.flowOf
import com.bruce.ennatkal.data.TimelineLogic
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    db: DiaryDatabase,
    audio: AudioCrypto,
    entryId: Long?,
    onDone: () -> Unit,
    onAddVoice: (Long) -> Unit,
) {
    val dao = db.entries()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clips by remember(entryId) {
        if (entryId != null) db.clips().observeForEntry(entryId) else flowOf(emptyList<AudioClip>())
    }.collectAsState(initial = emptyList())
    var loaded by remember { mutableStateOf(entryId == null) }
    var original by remember { mutableStateOf<Entry?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var mood by remember { mutableStateOf<Int?>(null) }
    var favourite by remember { mutableStateOf(false) }
    var createdAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(entryId) {
        if (entryId != null) {
            dao.get(entryId)?.let { e ->
                original = e
                title = e.title; body = e.body; mood = e.mood; favourite = e.favourite
                createdAt = e.createdAt
            }
            loaded = true
        }
    }

    /** Saves changes; returns the entry id (null if a new entry is still empty). */
    suspend fun persist(forceCreate: Boolean = false): Long? {
        val now = System.currentTimeMillis()
        val o = original
        val empty = title.isBlank() && body.isBlank()
        return when {
            o == null && (!empty || forceCreate) -> dao.insert(
                Entry(createdAt = createdAt, updatedAt = now, title = title.trim(), body = body,
                    mood = mood, favourite = favourite)
            ).also { id -> original = dao.get(id) }
            o != null -> {
                val changed = o.title != title.trim() || o.body != body || o.mood != mood || o.favourite != favourite
                if (changed) {
                    val updated = o.copy(title = title.trim(), body = body, mood = mood, favourite = favourite, updatedAt = now)
                    dao.update(updated)
                    original = updated
                }
                o.id
            }
            else -> null
        }
    }

    fun saveAndClose() {
        scope.launch {
            persist()
            onDone()
        }
    }

    fun addVoice() {
        scope.launch {
            persist(forceCreate = true)?.let(onAddVoice)
        }
    }

    BackHandler { saveAndClose() }

    val dateText = remember(createdAt) {
        Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy · h:mm a"))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(dateText, style = MaterialTheme.typography.titleSmall) },
                navigationIcon = {
                    IconButton(onClick = ::saveAndClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Save and go back") }
                },
                actions = {
                    IconButton(onClick = { favourite = !favourite }) {
                        Icon(if (favourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favourite")
                    }
                    if (original != null) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                    IconButton(onClick = ::saveAndClose) { Icon(Icons.Filled.Done, "Save") }
                },
            )
        },
    ) { pad ->
        if (!loaded) return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Text("How was today?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TimelineLogic.MOODS.forEachIndexed { i, emoji ->
                    val value = i + 1
                    FilterChip(
                        selected = mood == value,
                        onClick = { mood = if (mood == value) null else value },
                        label = { Text(emoji) },
                    )
                }
            }
            PrivateTextField(
                value = title,
                onValueChange = { title = it },
                hint = "Title (optional)",
                singleLine = true,
                textSizeSp = 22f,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            HorizontalDivider()
            if (clips.isNotEmpty()) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    clips.forEach { clip ->
                        ClipPlayer(clip, db, audio, onDelete = {
                            scope.launch { AudioStore.deleteClip(ctx, db, clip) }
                        })
                    }
                }
            }
            OutlinedButton(onClick = ::addVoice, modifier = Modifier.padding(top = 8.dp)) {
                Icon(painterResource(R.drawable.ic_mic), null)
                Text(if (clips.isEmpty()) "  Add voice note" else "  Add another voice note")
            }
            PrivateTextField(
                value = body,
                onValueChange = { body = it },
                hint = "What happened today? Wins, worries, family, running, money…",
                modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp).padding(top = 8.dp),
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this entry?") },
            text = { Text("It will be permanently removed from this phone. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        original?.let { AudioStore.deleteEntry(ctx, db, it) }
                        onDone()
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
