package com.recoverymaster.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.recoverymaster.app.MainViewModel

@Composable
fun AuthScreen(vm: MainViewModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).safeDrawingPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text("Recovery Master", style = MaterialTheme.typography.headlineMedium)
            Muted(
                "Sign in to your backup account. Use the same account after a factory reset " +
                    "to get your contacts, photos, videos, audio and WhatsApp backup back."
            )
            OutlinedTextField(
                value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it }, label = { Text("Password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            vm.authError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = { vm.signIn(email, password, create = false) },
                enabled = !vm.authBusy, modifier = Modifier.fillMaxWidth(),
            ) { Text("Sign in") }
            OutlinedButton(
                onClick = { vm.signIn(email, password, create = true) },
                enabled = !vm.authBusy, modifier = Modifier.fillMaxWidth(),
            ) { Text("Create account") }
        }
    }
}

@Composable
fun NotConfiguredScreen() {
    Scaffold { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Cloud not set up", style = MaterialTheme.typography.headlineSmall)
            Text(
                "This build has no Firebase configuration. Create a Firebase project, add an Android app " +
                    "with package name com.recoverymaster.app, download google-services.json into the app/ " +
                    "folder and build again. See README.md."
            )
        }
    }
}
