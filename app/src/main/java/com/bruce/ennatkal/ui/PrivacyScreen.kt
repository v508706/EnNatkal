package com.bruce.ennatkal.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bruce.ennatkal.Session

/** Reads the app's real permissions at runtime — nothing hardcoded. */
fun requestedPermissions(ctx: Context): List<String> {
    val info = if (Build.VERSION.SDK_INT >= 33) {
        ctx.packageManager.getPackageInfo(
            ctx.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
        )
    } else {
        @Suppress("DEPRECATION")
        ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
    }
    return info.requestedPermissions?.toList().orEmpty().sorted()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen(session: Session, onSecureChanged: () -> Unit, onSpeech: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val perms = remember { requestedPermissions(ctx) }
    val hasInternet = Manifest.permission.INTERNET in perms ||
        ctx.checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED
    var secure by remember { mutableStateOf(session.secureScreen) }
    var timeout by remember { mutableIntStateOf(session.lockTimeoutSeconds) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings & privacy") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (hasInternet) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (hasInternet) "⚠️ Internet permission FOUND" else "✅ No internet permission",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        if (hasInternet) "This build can reach the network. It should not — please report it."
                        else "Android will not let this app connect to the internet or your Wi-Fi. Your diary stays on this phone.",
                    )
                }
            }

            OutlinedButton(onClick = onSpeech, modifier = Modifier.fillMaxWidth()) {
                Text("🎙  Speech & models (language, Tamil model, hint words, auto-correct)")
            }

            Text("Permissions this app holds", style = MaterialTheme.typography.titleMedium)
            if (perms.isEmpty()) Text("None")
            perms.forEach { Text("• " + it.substringAfterLast('.'), style = MaterialTheme.typography.bodyMedium) }

            Text("Auto-lock", style = MaterialTheme.typography.titleMedium)
            Text("Lock the diary after the app has been in the background for:")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Immediately", 60 to "1 min", 300 to "5 min").forEach { (sec, label) ->
                    FilterChip(
                        selected = timeout == sec,
                        onClick = { timeout = sec; session.lockTimeoutSeconds = sec },
                        label = { Text(label) },
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hide in screenshots & recent apps", style = MaterialTheme.typography.titleMedium)
                    Text("Blocks screenshots and blanks the preview in the app switcher.")
                }
                Switch(checked = secure, onCheckedChange = {
                    secure = it; session.secureScreen = it; onSecureChanged()
                })
            }

            Text("Storage", style = MaterialTheme.typography.titleMedium)
            Text("Diary text is encrypted with SQLCipher (AES-256). Voice notes are encrypted with Tink (AES-256-GCM) and play back without being decrypted to storage. Speech-to-text runs on the phone (whisper.cpp). All keys are protected by Android Keystore and your screen lock. Google backup is turned off for this app.")
            Text("Version ${com.bruce.ennatkal.CrashLog.version(ctx)}", style = MaterialTheme.typography.labelMedium)
        }
    }
}
