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
import com.bruce.ennatkal.data.EntryDao
import com.bruce.ennatkal.data.TimelineLogic
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(dao: EntryDao, entryId: Long?, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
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

    fun saveAndClose() {
        scope.launch {
            val now = System.currentTimeMillis()
            val o = original
            val empty = title.isBlank() && body.isBlank()
            when {
                o == null && !empty -> dao.insert(
                    Entry(createdAt = createdAt, updatedAt = now, title = title.trim(), body = body,
                        mood = mood, favourite = favourite)
                )
                o != null -> {
                    val changed = o.title != title.trim() || o.body != body || o.mood != mood || o.favourite != favourite
                    if (changed) dao.update(o.copy(title = title.trim(), body = body, mood = mood,
                        favourite = favourite, updatedAt = now))
                }
            }
            onDone()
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
                        original?.let { dao.delete(it) }
                        onDone()
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
