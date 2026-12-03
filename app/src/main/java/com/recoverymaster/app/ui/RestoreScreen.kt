package com.recoverymaster.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.recoverymaster.app.MainViewModel
import com.recoverymaster.app.cloud.DeviceSummary
import com.recoverymaster.app.collect.WhatsAppCollector
import com.recoverymaster.app.data.Kind
import com.recoverymaster.app.work.RestoreWorker

@Composable
fun RestoreScreen(vm: MainViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { vm.loadDevices() }
    val restoreWork by vm.restoreWork.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("‹ Back") }
                Text("Restore & find my phone", style = MaterialTheme.typography.titleLarge)
            }
            RestoreProgress(restoreWork)

            when {
                vm.devicesLoading -> Row(Modifier.padding(16.dp)) { CircularProgressIndicator() }
                vm.devicesError != null -> Text("Could not load: ${vm.devicesError}", color = MaterialTheme.colorScheme.error)
                vm.devices.isEmpty() -> Muted("No backups in this account yet.")
            }
            vm.devices.forEach { d ->
                DeviceCard(
                    d = d,
                    isThisPhone = d.id == vm.prefs.deviceId,
                    expanded = selected == d.id,
                    onToggle = { selected = if (selected == d.id) null else d.id },
                    onRestore = { contacts, media, waTree -> vm.startRestore(d.id, contacts, media, waTree) },
                )
            }
            OutlinedButton(onClick = vm::loadDevices, modifier = Modifier.padding(vertical = 8.dp)) { Text("Refresh") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun RestoreProgress(work: List<WorkInfo>) {
    val w = work.lastOrNull() ?: return
    Section("Restore") {
        when (w.state) {
            WorkInfo.State.RUNNING -> {
                val done = w.progress.getInt("done", 0)
                val total = w.progress.getInt("total", 0)
                Text((w.progress.getString("phase") ?: "Restoring") + if (total > 0) ": $done of $total" else "…")
                Spacer(Modifier.height(6.dp))
                if (total > 0) LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> Text("Waiting for internet connection…")
            WorkInfo.State.SUCCEEDED -> Text("Done: " + (w.outputData.getString(RestoreWorker.SUMMARY) ?: ""))
            WorkInfo.State.FAILED -> Text("Restore failed. Check your connection and try again.")
            WorkInfo.State.CANCELLED -> Text("Restore cancelled.")
        }
    }
}

@Composable
private fun DeviceCard(
    d: DeviceSummary,
    isThisPhone: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRestore: (Boolean, Boolean, Uri?) -> Unit,
) {
    val context = LocalContext.current
    Section(d.model + if (isThisPhone) "  (this phone)" else "") {
        Muted("Last opened: ${formatTime(d.lastSeenAt)}")
        Muted("Last backup: ${formatTime(d.lastBackupAt)}")
        val counts = listOf(Kind.IMAGE, Kind.VIDEO, Kind.AUDIO, Kind.WHATSAPP, Kind.WHATSAPP_EXPORT)
            .mapNotNull { k -> d.counts[k]?.takeIf { it > 0 }?.let { "$it ${Kind.label(k).lowercase()}" } }
        if (counts.isNotEmpty()) Muted(counts.joinToString(" · "))

        Spacer(Modifier.height(8.dp))
        if (d.lastLat != null && d.lastLng != null) {
            Text("Last known location", fontWeight = FontWeight.Medium)
            Text("%.5f, %.5f (±%.0f m)".format(d.lastLat, d.lastLng, d.lastAccuracy ?: 0.0))
            Muted("at ${formatTime(d.lastLocationTime)}")
            OutlinedButton(onClick = { openMap(context, d.lastLat, d.lastLng) }) { Text("Show on map") }
        } else {
            Muted("No location recorded.")
        }

        Spacer(Modifier.height(8.dp))
        if (!expanded) {
            Button(onClick = onToggle) { Text("Restore from this phone") }
        } else {
            RestoreOptions(onCancel = onToggle, onRestore = onRestore)
        }
    }
}

@Composable
private fun RestoreOptions(onCancel: () -> Unit, onRestore: (Boolean, Boolean, Uri?) -> Unit) {
    var contacts by rememberSaveable { mutableStateOf(true) }
    var media by rememberSaveable { mutableStateOf(true) }
    var whatsapp by rememberSaveable { mutableStateOf(false) }
    var waFolder by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        waFolder = uri?.toString()
    }

    CheckRow("Contacts", contacts) { contacts = it }
    CheckRow("Photos, videos, audio & exported chats", media) { media = it }
    CheckRow("WhatsApp folder (chat backup + media)", whatsapp) { whatsapp = it }
    if (whatsapp) {
        Muted(
            "1. Install WhatsApp but don't open it yet.\n" +
                "2. Pick Android › media › com.whatsapp (create a \"WhatsApp\" folder inside it if missing) and open it.\n" +
                "3. After the restore, open WhatsApp, verify your number and tap Restore."
        )
        OutlinedButton(onClick = { picker.launch(WhatsAppCollector.initialUri) }) {
            Text(if (waFolder == null) "Choose target folder" else "✓ Folder chosen")
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            enabled = (contacts || media || whatsapp) && (!whatsapp || waFolder != null),
            onClick = { onRestore(contacts, media, if (whatsapp) waFolder?.let(Uri::parse) else null); onCancel() },
        ) { Text("Start restore") }
        TextButton(onClick = onCancel) { Text("Cancel") }
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}
