package com.bruce.ennatkal.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.ui.res.painterResource
import com.bruce.ennatkal.R
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bruce.ennatkal.data.Entry
import com.bruce.ennatkal.data.ClipSummary
import com.bruce.ennatkal.data.DiaryDatabase
import com.bruce.ennatkal.data.TimelineLogic
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(
    db: DiaryDatabase,
    onOpen: (Long) -> Unit,
    onNew: () -> Unit,
    onRecord: () -> Unit,
    onPrivacy: () -> Unit,
    onLock: () -> Unit,
) {
    val entries by remember(db) { db.entries().observeAll() }.collectAsState(initial = null)
    val voice by remember(db) { db.clips().observeSummaries() }.collectAsState(initial = emptyList())
    val voiceByEntry = remember(voice) { voice.associateBy { it.entryId } }
    val texts by remember(db) { db.transcripts().observeEntryTexts() }.collectAsState(initial = emptyList())
    val textByEntry = remember(texts) { texts.groupBy({ it.entryId }, { it.text }).mapValues { it.value.joinToString(" ") } }
    val zone = remember { ZoneId.systemDefault() }
    val monthFmt = remember { DateTimeFormatter.ofPattern("MMMM yyyy") }
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE, d MMM · h:mm a") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("என் நாட்கள்") },
                actions = {
                    IconButton(onClick = onPrivacy) { Icon(Icons.Filled.Settings, "Privacy & settings") }
                    IconButton(onClick = onLock) { Icon(Icons.Filled.Lock, "Lock now") }
                },
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(onClick = onNew) { Icon(Icons.Filled.Create, "Write an entry") }
                ExtendedFloatingActionButton(
                    onClick = onRecord,
                    icon = { Icon(painterResource(R.drawable.ic_mic), null) },
                    text = { Text("Record today") },
                )
            }
        },
    ) { pad ->
        val list = entries
        when {
            list == null -> Box(Modifier.fillMaxSize().padding(pad))
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), Alignment.Center) {
                Text(
                    "No entries yet.\nTap \"Record today\" and talk about your day,\nor the pencil to type.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = pad.calculateTopPadding() + 8.dp,
                    bottom = pad.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TimelineLogic.groupByMonth(list, zone).forEach { (month, monthEntries) ->
                    item(key = "m-$month") {
                        Text(
                            month.format(monthFmt),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(monthEntries, key = { it.id }) { e ->
                        EntryCard(e, voiceByEntry[e.id], textByEntry[e.id].orEmpty(), Instant.ofEpochMilli(e.createdAt).atZone(zone).format(dayFmt)) { onOpen(e.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryCard(entry: Entry, voice: ClipSummary?, transcript: String, date: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(date, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                if (voice != null) {
                    Text("🎙 " + TimelineLogic.formatDuration(voice.totalMs), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(8.dp))
                }
                TimelineLogic.moodEmoji(entry.mood)?.let { Text(it) }
                if (entry.favourite) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Favorite, "Favourite", tint = MaterialTheme.colorScheme.secondary)
                }
            }
            Text(
                TimelineLogic.displayTitle(entry, hasVoice = voice != null, transcript = transcript),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            val preview = TimelineLogic.preview(entry, transcript = transcript)
            val titleFromText = entry.title.isBlank()
            if (preview.isNotEmpty() && (!titleFromText || preview.length > 60)) {
                Text(preview, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
            }
        }
    }
}
