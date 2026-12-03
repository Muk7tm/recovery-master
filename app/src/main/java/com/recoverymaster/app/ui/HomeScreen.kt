package com.recoverymaster.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.recoverymaster.app.MainViewModel
import com.recoverymaster.app.collect.LocationCollector
import com.recoverymaster.app.collect.WhatsAppCollector
import com.recoverymaster.app.data.BackupKey
import com.recoverymaster.app.data.Kind
import com.recoverymaster.app.data.KindStats
import com.recoverymaster.app.work.BackupScheduler
import com.recoverymaster.app.work.ScanWorker

private fun allPermissions(): Array<String> = buildList {
    add(Manifest.permission.READ_CONTACTS)
    add(Manifest.permission.WRITE_CONTACTS)
    add(Manifest.permission.READ_SMS)
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) {
        add(Manifest.permission.READ_MEDIA_IMAGES)
        add(Manifest.permission.READ_MEDIA_VIDEO)
        add(Manifest.permission.READ_MEDIA_AUDIO)
        add(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        add(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}.toTypedArray()

@Composable
fun HomeScreen(vm: MainViewModel, onOpenRestore: () -> Unit) {
    val context = LocalContext.current
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.prefs.permissionsAsked = true
        resumeTick++
        vm.onAppOpened()
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setWhatsAppFolder(uri)
    }

    // First launch: ask for everything once, then start. Later launches: start straight away.
    LaunchedEffect(Unit) {
        if (!vm.prefs.permissionsAsked) permissionLauncher.launch(allPermissions()) else vm.onAppOpened()
    }

    val stats by vm.stats.collectAsStateWithLifecycle()
    val work by vm.backupWork.collectAsStateWithLifecycle()

    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Recovery Master", style = MaterialTheme.typography.headlineSmall)
                    vm.cloudProjectId?.let { Muted("Cloud: $it") }
                }
            }

            BackupSection(context, stats, work, vm)
            vm.backupKey?.let { BackupKeySection(it) }

            // Re-evaluated on every resume so it updates after the user changes permissions in Settings.
            val perms = remember(resumeTick) { permissionSummary(context) }
            Section("Permissions") {
                perms.forEach { (label, ok) -> Text((if (ok) "✓  " else "✗  ") + label) }
                if (perms.any { !it.second }) {
                    Spacer(Modifier.height(8.dp))
                    Muted("Anything without a tick is not backed up.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { permissionLauncher.launch(allPermissions()) }) { Text("Grant") }
                        OutlinedButton(onClick = { openAppSettings(context) }) { Text("App settings") }
                    }
                }
            }

            Section("WhatsApp") {
                if (vm.whatsAppFolder == null) {
                    Muted(
                        "Pick the WhatsApp folder (Android › media › com.whatsapp › WhatsApp) and tap " +
                            "\"Use this folder\". This backs up WhatsApp's own chat backup file and all " +
                            "WhatsApp photos, videos, voice notes and documents."
                    )
                } else {
                    Text("✓  WhatsApp folder connected")
                    Muted("Tip: in WhatsApp, run Settings › Chats › Chat backup › Back up first so the chat backup file is current.")
                }
                Spacer(Modifier.height(4.dp))
                Muted("To save a chat as readable text: open the chat › ⋮ › More › Export chat › Save to Recovery Master.")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { folderPicker.launch(WhatsAppCollector.initialUri) }) {
                    Text(if (vm.whatsAppFolder == null) "Choose WhatsApp folder" else "Change folder")
                }
            }

            Section("Phone location") {
                val loc = vm.location
                if (loc != null) {
                    Text("%.5f, %.5f  (±%.0f m)".format(loc.latitude, loc.longitude, loc.accuracy))
                    Muted("Recorded ${formatTime(loc.time)} · ${vm.locationStatus}")
                } else {
                    Muted(vm.locationStatus)
                }
                Muted("Logged every time you open the app. Check it from another phone under \"Restore & find my phone\".")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::recordLocation) { Text("Update now") }
                    if (loc != null) OutlinedButton(onClick = { openMap(context, loc.latitude, loc.longitude) }) { Text("Open map") }
                }
            }

            Section("Settings") {
                SettingSwitch(
                    "Sync new items when the app opens",
                    "Only new or changed items are uploaded. Nothing is uploaded twice.",
                    vm.syncOnOpen, vm::updateSyncOnOpen,
                )
                SettingSwitch(
                    "Upload files on Wi-Fi only",
                    "Saves mobile data. Contacts and location are always sent.",
                    vm.wifiOnly, vm::updateWifiOnly,
                )
                if (vm.cloudProjectId != null) {
                    var confirm by remember { mutableStateOf(false) }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { confirm = true }) { Text("Disconnect this phone…") }
                    if (confirm) {
                        AlertDialog(
                            onDismissRequest = { confirm = false },
                            title = { Text("Disconnect this phone?") },
                            text = {
                                Text(
                                    "Backups stop on this phone and the app closes. Your data stays in the cloud. " +
                                        "Make sure you have your backup key: you need it to connect again."
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    vm.disconnect()
                                    // Firebase can only be set up once per run, so close the app.
                                    (context as? Activity)?.finishAndRemoveTask()
                                    Runtime.getRuntime().exit(0)
                                }) { Text("Disconnect") }
                            },
                            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
                        )
                    }
                }
            }

            Button(onClick = onOpenRestore, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text("Restore & find my phone")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BackupKeySection(key: String) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val formatted = BackupKey.format(key)
    Section("Your backup key") {
        SelectionContainer {
            Text(formatted, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(4.dp))
        Muted(
            "This key is the lock on your backup, instead of an account. Keep a copy off this phone " +
                "(e.g. email it to yourself). You type it in after a factory reset. If you lose it, it is " +
                "shown in the Firebase console under Firestore › backups."
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(formatted)) }) { Text("Copy") }
            OutlinedButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Recovery Master backup key")
                    .putExtra(Intent.EXTRA_TEXT, "Recovery Master backup key: $formatted")
                context.startActivity(Intent.createChooser(send, "Save backup key"))
            }) { Text("Share / save") }
        }
    }
}

@Composable
private fun BackupSection(context: Context, stats: List<KindStats>, work: List<WorkInfo>, vm: MainViewModel) {
    Section("Backup") {
        val status = backupStatus(work)
        Text(status.text, fontWeight = FontWeight.Medium)
        if (status.running) {
            Spacer(Modifier.height(6.dp))
            if (status.total > 0) LinearProgressIndicator(progress = { status.done.toFloat() / status.total }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(8.dp))
        val byKind = stats.associateBy { it.kind }
        val smsCount = vm.prefs.smsBackedUp
        if (smsCount > 0) Text("${Kind.label(Kind.SMS)}: $smsCount backed up", style = MaterialTheme.typography.bodyMedium)
        listOf(Kind.CONTACT, Kind.IMAGE, Kind.VIDEO, Kind.AUDIO, Kind.WHATSAPP, Kind.WHATSAPP_EXPORT).forEach { k ->
            val s = byKind[k] ?: return@forEach
            val size = if (k == Kind.CONTACT) "" else " · " + Formatter.formatShortFileSize(context, s.bytes)
            Text("${Kind.label(k)}: ${s.done} of ${s.total} backed up$size", style = MaterialTheme.typography.bodyMedium)
        }
        if (stats.isEmpty() && smsCount == 0) Muted("Nothing backed up yet.")
        Muted("Last finished: ${formatTime(vm.prefs.lastBackupAt)}")
        Spacer(Modifier.height(8.dp))
        Button(onClick = vm::backupNow, enabled = !status.running) { Text("Back up now") }
    }
}

private data class Status(val text: String, val running: Boolean, val done: Int = 0, val total: Int = 0)

private fun backupStatus(work: List<WorkInfo>): Status {
    if (work.isEmpty()) return Status("Not started", false)
    work.firstOrNull { it.state == WorkInfo.State.RUNNING }?.let { w ->
        val p = w.progress
        val done = p.getInt("done", 0)
        val total = p.getInt("total", 0)
        val phase = p.getString("phase") ?: if (BackupScheduler.TAG_SCAN in w.tags) "Scanning phone" else "Uploading"
        return Status(if (total > 0) "$phase: $done of $total" else "$phase…", true, done, total)
    }
    if (work.any { it.state == WorkInfo.State.ENQUEUED && BackupScheduler.TAG_UPLOAD in it.tags }) {
        return Status("Waiting for Wi-Fi / connection to upload", true)
    }
    if (work.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }) {
        return Status("Waiting for internet connection", true)
    }
    if (work.any { it.state == WorkInfo.State.FAILED }) return Status("Last backup stopped with an error. Tap Back up now.", false)
    return Status("Up to date", false)
}

private fun permissionSummary(context: Context): List<Pair<String, Boolean>> = listOf(
    "Contacts" to ScanWorker.granted(context, Manifest.permission.READ_CONTACTS),
    "SMS messages" to ScanWorker.granted(context, Manifest.permission.READ_SMS),
    "Photos, videos & audio" to ScanWorker.hasMediaPermission(context),
    "Location" to LocationCollector.hasPermission(context),
) + if (Build.VERSION.SDK_INT >= 33) {
    listOf("Notifications (progress)" to ScanWorker.granted(context, Manifest.permission.POST_NOTIFICATIONS))
} else emptyList()

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    )
}
