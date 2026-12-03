package com.recoverymaster.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Only appears if the APK was built without the Supabase URL/key filled into SupabaseConfig. */
@Composable
fun NotConfiguredScreen() {
    Scaffold { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Database not set", style = MaterialTheme.typography.headlineSmall)
            Text("This build has no database configured. Fill in PROJECT_URL and ANON_KEY in SupabaseConfig.kt and build again. See README.md.")
        }
    }
}
