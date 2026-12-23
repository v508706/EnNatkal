package com.bruce.ennatkal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun LockScreen(
    firstRun: Boolean,
    busy: Boolean,
    error: String?,
    crashReport: String?,
    onCopyCrash: () -> Unit,
    onDismissCrash: () -> Unit,
    onUnlock: () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Filled.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("என் நாட்கள்", style = MaterialTheme.typography.headlineLarge)
            Text("En Natkal", style = MaterialTheme.typography.titleMedium)
            Text(
                "Version " + com.bruce.ennatkal.CrashLog.version(androidx.compose.ui.platform.LocalContext.current),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))

            if (crashReport != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Sorry, the app closed unexpectedly last time", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "A technical report was saved on this phone (no diary text). Copy it and send it to fix the problem.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            crashReport.lineSequence().drop(3).filter { it.isNotBlank() }.take(3).joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onCopyCrash) { Text("Copy details") }
                            OutlinedButton(onClick = onDismissCrash) { Text("Dismiss") }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            if (firstRun) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Offline by design", style = MaterialTheme.typography.titleMedium)
                        Text("• This app has no internet permission. Android itself blocks it from going online.")
                        Text("• Your diary is encrypted on this phone and unlocks only with your fingerprint or screen-lock PIN.")
                        Text("• Nothing is backed up to Google. You'll make your own encrypted backups (coming in a later update).")
                        Text("• If you remove your phone's screen lock or reset the phone, the diary can't be opened without a backup.")
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            if (busy) {
                CircularProgressIndicator()
            } else {
                Button(onClick = onUnlock, modifier = Modifier.fillMaxWidth()) {
                    Text(if (firstRun) "Set up & open my diary" else "Unlock")
                }
            }
            if (error != null) {
                Spacer(Modifier.height(16.dp))
                Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
        }
    }
}
