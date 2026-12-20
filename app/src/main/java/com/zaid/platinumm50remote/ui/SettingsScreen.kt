package com.zaid.platinumm50remote.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaid.platinumm50remote.domain.CommMode
import com.zaid.platinumm50remote.transport.BlePermissions
import com.zaid.platinumm50remote.transport.TransportStatus

@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onSignalTesting: () -> Unit, onCommands: () -> Unit) {
    val ui by vm.ui.collectAsStateCompat()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var permsGranted by remember { mutableStateOf(BlePermissions.granted(ctx)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        permsGranted = res.values.all { it }
    }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var carrierText by remember(ui.defaultCarrierHz) { mutableStateOf(ui.defaultCarrierHz.toString()) }
    var carrierError by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(Pal.Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Pal.Text) }
            Text("Settings", color = Pal.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {

            Section("1 · Communication mode") {
                listOf(
                    CommMode.AUTO to "Automatic (IR if available, otherwise BLE bridge)",
                    CommMode.DIRECT_IR to "Direct IR (built-in emitter)",
                    CommMode.BLUETOOTH_BRIDGE to "Bluetooth IR bridge (ESP32)",
                ).forEach { (m, text) ->
                    Row(Modifier.fillMaxWidth().clickable { vm.setMode(m) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = ui.mode == m, onClick = { vm.setMode(m) })
                        Text(text, color = Pal.Text, fontSize = 14.sp)
                    }
                }
                Dim("Active now: ${ui.activeKind.name.replace('_', ' ')} – ${statusText(ui.activeStatus)}")
            }

            Section("2 · IR hardware") {
                Text(if (ui.hasIr) "IR emitter detected" else "No IR emitter on this phone", color = Pal.Text)
                if (ui.hasIr) {
                    Dim(
                        if (ui.carrierRanges.isEmpty()) "Carrier ranges: not reported by this device"
                        else "Carrier ranges: " + ui.carrierRanges.joinToString { "${it.first}–${it.last} Hz" },
                    )
                } else Dim("Use the Bluetooth IR bridge mode, or run the app on a phone with an IR blaster.")
                Dim("Carrier for new NEC candidates in Hz. 38000 is only a hypothesis for this soundbar – change it if you discover otherwise.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(carrierText, { carrierText = it }, label = { Text("Hz") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = { carrierError = vm.setDefaultCarrier(carrierText) }) { Text("Apply") }
                }
                carrierError?.let { Text(it, color = Pal.Red, fontSize = 12.sp) }
            }

            Section("3 · BLE bridge") {
                Text("Status: ${statusText(ui.bridgeStatus)}", color = Pal.Text, fontSize = 14.sp)
                Dim("The bridge is a separate ESP32 + IR LED device. Bluetooth audio to the soundbar cannot carry remote commands.")
                if (!permsGranted) {
                    Button(onClick = { permLauncher.launch(BlePermissions.required()) }) { Text("Grant Bluetooth permission") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::startScan, enabled = !ui.scanning) { Text(if (ui.scanning) "Scanning…" else "Scan for bridge") }
                        if (ui.savedBridge != null) OutlinedButton(onClick = vm::reconnectBridge) { Text("Reconnect") }
                        if (ui.bridgeStatus is TransportStatus.Connected) OutlinedButton(onClick = vm::disconnectBridge) { Text("Disconnect") }
                    }
                    ui.scanResults.forEach { d ->
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.connectBridge(d.address) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(d.name, color = Pal.Text, fontSize = 14.sp)
                                Dim("${d.address} · ${d.rssi} dBm")
                            }
                            Text("CONNECT", color = Pal.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (!ui.scanning && ui.scanResults.isEmpty()) Dim("No bridge found yet. Power the bridge and scan again.")
                }
                ui.savedBridge?.let { Dim("Saved bridge: $it") }
                ui.reconnectNote?.let { Text(it, color = Pal.Amber, fontSize = 12.sp) }
            }

            Section("4 · Command database") {
                Text("${ui.verifiedCount} of ${com.zaid.platinumm50remote.domain.RemoteButton.entries.size} buttons verified", color = Pal.Text)
                Dim("Stored only on this phone. Verified = you saw the soundbar react.")
                Button(onClick = onCommands) { Text("Edit, export & import commands") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(vm.exportJson())) }) { Text("Copy JSON") }
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(vm.exportCsv())) }) { Text("Copy test matrix") }
                }
                OutlinedButton(onClick = { confirmClear = true }) { Text("Clear database") }
            }

            Section("5 · Signal testing") {
                Dim("Try candidate codes on the real soundbar and record what happens.")
                Button(onClick = onSignalTesting) { Text("Open signal testing") }
            }

            Section("6 · About") {
                Text("PLATINUM M50 REMOTE 1.0.0", color = Pal.Text)
                Dim("ENGINEERED BY ZAID · Platinum PTSB-120TR M50 · works offline, no account, no network access.")
            }

            Section("7 · Reset") {
                OutlinedButton(onClick = { confirmReset = true }) { Text("Reset application settings") }
                Dim("Resets mode and the saved bridge. The command database is kept.")
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        confirmButton = { TextButton(onClick = { vm.resetSettings(); confirmReset = false }) { Text("Reset") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        title = { Text("Reset settings?") }, text = { Text("Communication mode and saved bridge will be cleared.") },
    )
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        confirmButton = { TextButton(onClick = { vm.clearDatabase(); confirmClear = false }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        title = { Text("Clear command database?") }, text = { Text("All discovered codes and the test log will be deleted.") },
    )
}
