package com.recoverymaster.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.recoverymaster.app.ui.AppTheme
import com.recoverymaster.app.ui.HomeScreen
import com.recoverymaster.app.ui.NotConfiguredScreen
import com.recoverymaster.app.ui.RestoreScreen

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                var showRestore by rememberSaveable { mutableStateOf(false) }
                // When the cloud is built into the app this makes a backup key automatically,
                // so nothing needs tapping at launch.
                LaunchedEffect(vm.cloudReady) { vm.autoSetup() }
                when {
                    // Only shown if the app was built WITHOUT the database baked in (fallback).
                    !vm.cloudReady -> NotConfiguredScreen()
                    vm.backupKey == null -> HomeScreen(vm, onOpenRestore = { showRestore = true })
                    showRestore -> RestoreScreen(vm, onBack = { showRestore = false })
                    else -> HomeScreen(vm, onOpenRestore = { showRestore = true })
                }
            }
        }
    }
}
