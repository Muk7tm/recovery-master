package com.recoverymaster.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.recoverymaster.app.ui.AppTheme
import com.recoverymaster.app.ui.BackupKeyScreen
import com.recoverymaster.app.ui.HomeScreen
import com.recoverymaster.app.ui.ConnectCloudScreen
import com.recoverymaster.app.ui.RestoreScreen

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                var showRestore by rememberSaveable { mutableStateOf(false) }
                when {
                    !vm.firebaseConfigured -> ConnectCloudScreen(vm)
                    vm.backupKey == null -> BackupKeyScreen(vm)
                    showRestore -> RestoreScreen(vm, onBack = { showRestore = false })
                    else -> HomeScreen(vm, onOpenRestore = { showRestore = true })
                }
            }
        }
    }
}
