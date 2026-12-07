package com.bruce.ennatkal.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bruce.ennatkal.audio.AudioCrypto
import com.bruce.ennatkal.data.DiaryDatabase
import com.bruce.ennatkal.data.DictEntry
import com.bruce.ennatkal.data.getOr
import com.bruce.ennatkal.data.set
import com.bruce.ennatkal.stt.ModelInfo
import com.bruce.ennatkal.stt.ModelManager
import com.bruce.ennatkal.stt.TranscriptionQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeechScreen(db: DiaryDatabase, audio: AudioCrypto, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val kv = db.kv()

    var lang by remember { mutableStateOf("auto") }
    var auto by remember { mutableStateOf(true) }
    var hints by remember { mutableStateOf("") }
    var hintsSaved by remember { mutableStateOf(true) }
    var models by remember { mutableStateOf<List<ModelInfo>>(emptyList()) }
    val modelFor = remember { mutableStateMapOf<String, String>() }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var untranscribed by remember { mutableIntStateOf(0) }
    var confirmAll by remember { mutableStateOf(false) }
    var newWrong by remember { mutableStateOf("") }
    var newRight by remember { mutableStateOf("") }
    val dictionary by remember(db) { db.dictionary().observeAll() }.collectAsState(initial = emptyList())
    val queue by TranscriptionQueue.status.collectAsStateWithLifecycle()

    suspend fun reload() {
        data class Loaded(
            val lang: String, val auto: Boolean, val hints: String, val models: List<ModelInfo>,
            val modelFor: Map<String, String>, val untranscribed: Int,
        )
        val l = withContext(Dispatchers.IO) {
            Loaded(
                lang = kv.getOr(ModelManager.KV_LANG, "auto"),
                auto = kv.getOr(ModelManager.KV_AUTO, "1") == "1",
                hints = kv.getOr(ModelManager.KV_HINTS, ""),
                models = ModelManager.list(ctx),
                modelFor = ModelManager.LANGUAGES.associate { (code, _) ->
                    code to kv.getOr(ModelManager.kvModelFor(code), ModelManager.BUNDLED)
                },
                untranscribed = db.transcripts().untranscribedClipIds().size,
            )
        }
        lang = l.lang; auto = l.auto; hints = l.hints; hintsSaved = true; models = l.models
        modelFor.clear(); modelFor.putAll(l.modelFor); untranscribed = l.untranscribed
    }
    LaunchedEffect(Unit) { busy = true; reload(); busy = false }
    LaunchedEffect(queue.size) { untranscribed = withContext(Dispatchers.IO) { db.transcripts().untranscribedClipIds().size } }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            message = try {
                val f = withContext(Dispatchers.IO) { ModelManager.import(ctx, uri) }
                reload()
                "Imported ${f.name}. Choose which language should use it below."
            } catch (e: Exception) {
                e.message ?: "Import failed"
            }
            busy = false
        }
    }

    fun benchmark(model: ModelInfo) {
        busy = true
        scope.launch {
            message = try {
                val clipId = withContext(Dispatchers.IO) { db.transcripts().allClipIds().lastOrNull() }
                    ?: error("Record a voice note first; the benchmark uses your latest one.")
                val useLang = ModelManager.LANGUAGES.firstOrNull { modelFor[it.first] == model.name }?.first ?: lang
                val (secs, text) = withContext(Dispatchers.IO) {
                    TranscriptionQueue.benchmark(ctx, db, audio, clipId, model.file, useLang)
                }
                "${model.name}: first 30 s of your latest voice note took %.1f s.\n\n%s".format(secs, text.ifEmpty { "(no speech detected)" })
            } catch (e: Throwable) {
                "Benchmark failed: ${e.message}"
            }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Speech & models") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("All speech-to-text runs on this phone with whisper.cpp. Nothing is uploaded.",
                style = MaterialTheme.typography.bodyMedium)
            if (busy) CircularProgressIndicator()

            // Language + auto
            Text("Language you usually speak", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModelManager.LANGUAGES.forEach { (code, label) ->
                    FilterChip(selected = lang == code, onClick = {
                        lang = code; scope.launch { kv.set(ModelManager.KV_LANG, code) }
                    }, label = { Text(label) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Transcribe automatically", style = MaterialTheme.typography.titleMedium)
                    Text("Convert each voice note to text right after you save it.")
                }
                Switch(checked = auto, onCheckedChange = {
                    auto = it; scope.launch { kv.set(ModelManager.KV_AUTO, if (it) "1" else "0") }
                })
            }
            if (untranscribed > 0) {
                OutlinedButton(onClick = {
                    scope.launch {
                        val ids = withContext(Dispatchers.IO) { db.transcripts().untranscribedClipIds() }
                        TranscriptionQueue.enqueue(ctx, db, audio, ids)
                    }
                }) { Text("Transcribe $untranscribed voice note(s) without text") }
            }
            if (queue.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${queue.size} in the queue", modifier = Modifier.weight(1f))
                    TextButton(onClick = { TranscriptionQueue.cancelAll() }) { Text("Stop") }
                }
            }
            HorizontalDivider()

            // Models
            Text("Models", style = MaterialTheme.typography.titleMedium)
            Text("Tap a language to use that model for it. Bigger models are more accurate but slower.",
                style = MaterialTheme.typography.bodySmall)
            models.forEach { m ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.titleSmall)
                                Text("${m.sizeMb} MB" + if (m.bundled) " · built in" else "",
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (!m.bundled) {
                                IconButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            ModelManager.delete(ctx, m)
                                            ModelManager.LANGUAGES.forEach { (code, _) ->
                                                if (modelFor[code] == m.name) kv.set(ModelManager.kvModelFor(code), ModelManager.BUNDLED)
                                            }
                                        }
                                        reload()
                                    }
                                }) { Icon(Icons.Filled.Delete, "Delete model") }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ModelManager.LANGUAGES.forEach { (code, label) ->
                                FilterChip(
                                    selected = modelFor[code] == m.name,
                                    onClick = {
                                        modelFor[code] = m.name
                                        scope.launch { kv.set(ModelManager.kvModelFor(code), m.name) }
                                    },
                                    label = { Text(label) },
                                )
                            }
                        }
                        TextButton(onClick = { benchmark(m) }, enabled = !busy && queue.isEmpty()) { Text("Benchmark") }
                    }
                }
            }
            OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }) { Text("Import model file (.bin)") }
            Text(
                "Tamil model: on GitHub, open your EnNatkal repo → Actions → \"Convert Tamil model\" → Run workflow. " +
                    "Download the result to your phone, then import it here and tap \"Tamil\".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()

            // Hint words
            Text("Hint words", style = MaterialTheme.typography.titleMedium)
            Text("Names, places and words you often say (comma or one per line). Helps the model spell them right.",
                style = MaterialTheme.typography.bodySmall)
            Card(Modifier.fillMaxWidth()) {
                PrivateTextField(
                    value = hints,
                    onValueChange = { hints = it; hintsSaved = false },
                    hint = "e.g. Peravallur, Kolathur, Sabarimala, SIP, RSU",
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(8.dp),
                )
            }
            Button(enabled = !hintsSaved, onClick = {
                scope.launch { kv.set(ModelManager.KV_HINTS, hints.trim()); hintsSaved = true }
            }) { Text(if (hintsSaved) "Saved" else "Save hint words") }
            HorizontalDivider()

            // Dictionary
            Text("Auto-correct", style = MaterialTheme.typography.titleMedium)
            Text("Whole-word fixes applied after every transcription. Tip: when you correct a word in a transcript, you'll be offered to add it here.",
                style = MaterialTheme.typography.bodySmall)
            dictionary.forEach { d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${d.wrong}  →  ${d.right}", modifier = Modifier.weight(1f))
                    IconButton(onClick = { scope.launch { db.dictionary().delete(d.id) } }) { Icon(Icons.Filled.Delete, "Remove") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Card(Modifier.weight(1f)) {
                    PrivateTextField(newWrong, { newWrong = it }, "Heard as", singleLine = true, modifier = Modifier.padding(4.dp))
                }
                Text("→")
                Card(Modifier.weight(1f)) {
                    PrivateTextField(newRight, { newRight = it }, "Should be", singleLine = true, modifier = Modifier.padding(4.dp))
                }
            }
            OutlinedButton(enabled = newWrong.isNotBlank() && newRight.isNotBlank(), onClick = {
                val w = newWrong.trim(); val r = newRight.trim()
                newWrong = ""; newRight = ""
                scope.launch { db.dictionary().insert(DictEntry(wrong = w, right = r)) }
            }) { Text("Add rule") }
            HorizontalDivider()

            OutlinedButton(onClick = { confirmAll = true }) { Text("Re-transcribe all voice notes") }
            Text("Use after importing a better model. Your edited transcripts are kept.",
                style = MaterialTheme.typography.bodySmall)
        }
    }

    message?.let { msg ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
        )
    }
    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("Re-transcribe everything?") },
            text = { Text("This runs on the phone and can take a while (keep it charging). Transcripts you edited keep your edits.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAll = false
                    scope.launch {
                        val ids = withContext(Dispatchers.IO) { db.transcripts().allClipIds() }
                        TranscriptionQueue.enqueue(ctx, db, audio, ids)
                    }
                }) { Text("Start") }
            },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Cancel") } },
        )
    }
}
