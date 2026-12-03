package com.recoverymaster.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.recoverymaster.app.MainViewModel

/** Shown once, after the cloud is connected: start a new backup or continue an existing one. */
@Composable
fun BackupKeyScreen(vm: MainViewModel) {
    var input by rememberSaveable { mutableStateOf("") }
    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            Text("Set up your backup", style = MaterialTheme.typography.headlineSmall)

            Text("First time using Recovery Master", style = MaterialTheme.typography.titleMedium)
            Muted("Creates a new backup with its own backup key. No account or password needed.")
            Button(onClick = vm::createNewBackup, modifier = Modifier.fillMaxWidth()) { Text("Start new backup") }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text("Already have a backup (e.g. after a factory reset)", style = MaterialTheme.typography.titleMedium)
            Muted(
                "Type the backup key you saved. Lost it? Open console.firebase.google.com › your project › " +
                    "Firestore Database › backups: the key is the name of the entry there."
            )
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                label = { Text("Backup key") },
                placeholder = { Text("XXXX-XXXX-XXXX-XXXX-…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.fillMaxWidth(),
            )
            vm.keyError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedButton(
                onClick = { vm.useExistingKey(input) },
                enabled = input.isNotBlank() && !vm.keyBusy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (vm.keyBusy) "Checking…" else "Use this backup") }
        }
    }
}
