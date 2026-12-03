package com.recoverymaster.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.recoverymaster.app.MainViewModel

@Composable
fun ConnectCloudScreen(vm: MainViewModel) {
    val context = LocalContext.current
    var pasted by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = try {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            } catch (e: Exception) {
                null
            }
            vm.connectCloud(text.orEmpty())
        }
    }

    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            Text("Connect your cloud database", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Your backup is stored in your own Firebase project (Google's cloud). " +
                    "Connect it once by loading its google-services.json file."
            )
            Muted(
                "1. On console.firebase.google.com create a project and turn on Authentication " +
                    "(Email/Password), Firestore Database and Storage.\n" +
                    "2. Project settings › Add app › Android, package name: com.recoverymaster.app\n" +
                    "3. Download google-services.json to this phone.\n" +
                    "4. Tap the button below and pick that file."
            )
            Button(
                onClick = { picker.launch(arrayOf("application/json", "application/octet-stream", "text/*", "*/*")) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Choose google-services.json") }

            Text("Or paste the file's contents:", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = pasted, onValueChange = { pasted = it },
                placeholder = { Text("{ \"project_info\": … }") },
                minLines = 4, maxLines = 8, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = { vm.connectCloud(pasted) }, enabled = pasted.isNotBlank()) { Text("Connect") }

            vm.cloudError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
