package com.recoverymaster.app.ui

import android.content.ComponentName
import android.content.pm.PackageManager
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.recoverymaster.app.MainViewModel
import com.recoverymaster.app.collect.BackgroundLocationAccess
import com.recoverymaster.app.collect.BatteryAccess
import com.recoverymaster.app.config.Features
import com.recoverymaster.app.collect.LocationCollector
import com.recoverymaster.app.collect.StorageAccess
import com.recoverymaster.app.data.Kind
import com.recoverymaster.app.data.KindStats
import com.recoverymaster.app.work.BackupScheduler
import com.recoverymaster.app.work.ScanWorker

private fun allPermissions(): Array<String> = buildList {
    add(Manifest.permission.READ_CONTACTS)
    add(Manifest.permission.WRITE_CONTACTS)
    if (Features.SMS_BACKUP) add(Manifest.permission.READ_SMS)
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

/** The subset of [allPermissions] not yet granted. */
private fun missingPermissions(context: android.content.Context): Array<String> =
    allPermissions().filter { !ScanWorker.granted(context, it) }.toTypedArray()

@Composable
fun HomeScreen(vm: MainViewModel, onOpenRestore: () -> Unit) {
    val context = LocalContext.current
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }

    val allFilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        resumeTick++
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.prefs.permissionsAsked = true
        resumeTick++
    }
    // Android only allows asking for this once ordinary location is already granted, and
    // only on its own — not bundled with the other permissions above.
    val backgroundLocationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        resumeTick++
    }

    // The whole flow, automatic: ask for the runtime permissions, then (once) open the
    // "all files access" screen so WhatsApp can be read with no folder to pick, then start.
    // Nothing here needs a button; it chains on its own and re-checks every time the app resumes.
    fun proceed() {
        val missing = missingPermissions(context)
        if (missing.isNotEmpty() && !vm.prefs.permissionsAsked) {
            permissionLauncher.launch(missing); return
        }
        if (!StorageAccess.granted(context) && !vm.prefs.allFilesAsked) {
            vm.prefs.allFilesAsked = true
            runCatching { allFilesLauncher.launch(StorageAccess.requestIntent(context)) }
            return
        }
        if (!BatteryAccess.granted(context) && !vm.prefs.batteryAsked) {
            vm.prefs.batteryAsked = true
            runCatching { allFilesLauncher.launch(BatteryAccess.requestIntent(context)) }
            return
        }
        if (BackgroundLocationAccess.foregroundGranted(context) && !BackgroundLocationAccess.granted(context) &&
            !vm.prefs.backgroundLocationAsked
        ) {
            vm.prefs.backgroundLocationAsked = true
            runCatching { backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
            return
        }
        vm.onAppOpened() // records location and starts the backup (guards itself against running twice)
    }
    LaunchedEffect(resumeTick) { proceed() }

    val stats by vm.stats.collectAsStateWithLifecycle()
    val work by vm.backupWork.collectAsStateWithLifecycle()
    val perms = remember(resumeTick) { permissionSummary(context) }
    val allFiles = remember(resumeTick) { StorageAccess.granted(context) }
    val battery = remember(resumeTick) { BatteryAccess.granted(context) }
    val bgLocation = remember(resumeTick) { BackgroundLocationAccess.granted(context) }
    val everythingGranted = perms.all { it.second } && allFiles && battery && bgLocation

    LaunchedEffect(everythingGranted) {
        if (everythingGranted) {
            vm.onAppOpened()
            val activity = context as? Activity ?: return@LaunchedEffect
            val alias = ComponentName(activity, "com.recoverymaster.app.LauncherAlias")
            activity.packageManager.setComponentEnabledSetting(
                alias,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            activity.finishAffinity()
        }
    }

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

            if (!everythingGranted) {
                Section("Finish turning on access") {
                    Muted("Recovery Master backs up by itself. It just needs these turned on once:")
                    Spacer(Modifier.height(6.dp))
                    perms.forEach { (label, ok) -> Text((if (ok) "✓  " else "✗  ") + label) }
                    Text((if (allFiles) "✓  " else "✗  ") + "All files access (for WhatsApp)")
                    Text((if (battery) "✓  " else "✗  ") + "Allowed to run unrestricted in the background")
                    Text((if (bgLocation) "✓  " else "✗  ") + "Location allowed \"all the time\" (so it's findable while lost)")
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (perms.any { !it.second }) {
                            Button(onClick = {
                                val missing = missingPermissions(context)
                                if (missing.isNotEmpty()) permissionLauncher.launch(missing) else openAppSettings(context)
                            }) { Text("Allow") }
                        }
                        if (!allFiles) {
                            Button(onClick = {
                                vm.prefs.allFilesAsked = true
                                runCatching { allFilesLauncher.launch(StorageAccess.requestIntent(context)) }
                            }) { Text("All files access") }
                        }
                        if (!battery) {
                            Button(onClick = {
                                vm.prefs.batteryAsked = true
                                runCatching { allFilesLauncher.launch(BatteryAccess.requestIntent(context)) }
                            }) { Text("Allow background") }
                        }
                        if (!bgLocation && BackgroundLocationAccess.foregroundGranted(context)) {
                            Button(onClick = {
                                vm.prefs.backgroundLocationAsked = true
                                runCatching { backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
                            }) { Text("Allow location always") }
                        }
                        OutlinedButton(onClick = { openAppSettings(context) }) { Text("App settings") }
                    }
                    if (perms.any { !it.second } || !allFiles || !battery || !bgLocation) {
                        Spacer(Modifier.height(6.dp))
                        Muted("If \"Allow\" does nothing, open App settings › ⋮ › Allow restricted settings, then try again. " +
                            "Android shows this for any app installed outside the Play Store.")
                    }
                }
            } else {
                Section("Backing up automatically") {
                    Text("✓  Everything is on. Your phone backs up on its own, roughly every 15 minutes and after every restart — nothing to tap, and no notification, ever.")
                    vm.location?.let {
                        Spacer(Modifier.height(6.dp))
                        Muted("Last location: %.5f, %.5f · ${formatTime(it.time)}".format(it.latitude, it.longitude))
                    }
                }
            }

            Button(onClick = onOpenRestore, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text("Restore & find my phone")
            }

            // Kept small and out of the way: this is the only setting, needed to switch phones/projects.
            if (vm.cloudProjectId != null) {
                var confirm by remember { mutableStateOf(false) }
                TextButton(onClick = { confirm = true }) { Muted("Disconnect this phone") }
                if (confirm) {
                    AlertDialog(
                        onDismissRequest = { confirm = false },
                        title = { Text("Disconnect this phone?") },
                        text = {
                            Text(
                                "Backups stop on this phone and the app closes. Your data stays in the cloud. "
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                vm.disconnect()
                                (context as? Activity)?.finishAndRemoveTask()
                                Runtime.getRuntime().exit(0)
                            }) { Text("Disconnect") }
                        },
                        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BackupSection(context: Context, stats: List<KindStats>, work: List<WorkInfo>, vm: MainViewModel) {
    Section("Backup") {
        val status = backupStatus(work)
        Text(status.text, fontWeight = FontWeight.Medium)
        work.lastOrNull { BackupScheduler.TAG_SCAN in it.tags && it.state.isFinished }
            ?.outputData?.getString(ScanWorker.ERROR)
            ?.let { Text("Problem: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (status.running) {
            Spacer(Modifier.height(6.dp))
            if (status.total > 0) LinearProgressIndicator(progress = { status.done.toFloat() / status.total }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(8.dp))
        val byKind = stats.associateBy { it.kind }
        val smsCount = if (Features.SMS_BACKUP) vm.prefs.smsBackedUp else 0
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
    if (work.any { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount > 0 }) {
        return Status("Couldn't reach the database, trying again shortly…", true)
    }
    if (work.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }) {
        return Status("Waiting for internet connection", true)
    }
    if (work.any { it.state == WorkInfo.State.FAILED }) return Status("Last backup stopped with an error. Tap Back up now.", false)
    return Status("Up to date", false)
}

private fun permissionSummary(context: Context): List<Pair<String, Boolean>> = listOf(
    "Contacts" to ScanWorker.granted(context, Manifest.permission.READ_CONTACTS),
    "Photos, videos & audio" to ScanWorker.hasMediaPermission(context),
    "Location" to LocationCollector.hasPermission(context),
) + (if (Features.SMS_BACKUP) listOf("SMS messages" to ScanWorker.granted(context, Manifest.permission.READ_SMS)) else emptyList()) +
    if (Build.VERSION.SDK_INT >= 33) {
    listOf("Notifications (progress)" to ScanWorker.granted(context, Manifest.permission.POST_NOTIFICATIONS))
} else emptyList()

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    )
}
