package com.zaid.platinumm50remote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.zaid.platinumm50remote.ui.CommandsScreen
import com.zaid.platinumm50remote.ui.DiscoveryScreen
import com.zaid.platinumm50remote.ui.M50Theme
import com.zaid.platinumm50remote.ui.MainViewModel
import com.zaid.platinumm50remote.ui.RemoteScreen
import com.zaid.platinumm50remote.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            M50Theme {
                var screen by rememberSaveable { mutableStateOf("remote") }
                val snack = remember { SnackbarHostState() }
                LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }
                BackHandler(enabled = screen != "remote") { screen = if (screen == "discovery" || screen == "commands") "settings" else "remote" }

                Box(Modifier.fillMaxSize()) {
                    when (screen) {
                        "settings" -> SettingsScreen(vm, onBack = { screen = "remote" }, onSignalTesting = { screen = "discovery" }, onCommands = { screen = "commands" })
                        "commands" -> CommandsScreen(vm, onBack = { screen = "settings" }, onTest = { screen = "discovery" })
                        "discovery" -> DiscoveryScreen(vm, onBack = { screen = "settings" })
                        else -> RemoteScreen(vm, onSettings = { screen = "settings" })
                    }
                    SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp))
                }
            }
        }
    }
}
