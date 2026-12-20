package com.zaid.platinumm50remote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaid.platinumm50remote.discovery.Candidate
import com.zaid.platinumm50remote.domain.CommandDraft
import com.zaid.platinumm50remote.domain.Hex
import com.zaid.platinumm50remote.domain.IrProtocol
import com.zaid.platinumm50remote.domain.RemoteButton

@Composable
fun DiscoveryScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ui by vm.ui.collectAsStateCompat()

    var proto by remember { mutableStateOf(IrProtocol.NEC) }
    var addrText by remember { mutableStateOf("00") }
    var cmdText by remember { mutableStateOf("00") }
    var rawText by remember { mutableStateOf("") }
    var carrierText by remember(ui.defaultCarrierHz) { mutableStateOf(ui.defaultCarrierHz.toString()) }
    var manualErrors by remember { mutableStateOf<List<String>>(emptyList()) }

    var sweepFrom by remember { mutableStateOf("0000") }
    var sweepTo by remember { mutableStateOf("FFFF") }
    var sweepDelay by remember { mutableStateOf("150") }

    var target by remember { mutableStateOf(RemoteButton.POWER) }
    var holdWorks by remember { mutableStateOf(false) }
    LaunchedEffect(ui.targetHint) { ui.targetHint?.let { target = it } }

    Column(Modifier.fillMaxSize().background(Pal.Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Pal.Text) }
            Text("Signal testing", color = Pal.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {

            Section("Transport") {
                Text("${ui.activeKind.name.replace('_', ' ')} – ${statusText(ui.activeStatus)}", color = Pal.Text)
                Dim("Aim the phone's IR window at the soundbar's receiver, 20–50 cm away. \"Transmitted\" never means \"the soundbar reacted\" – only you can confirm that.")
            }

            // ---- pending result ----
            ui.pending?.let { p ->
                Section("Did the soundbar react to ${p.describe()}?") {
                    Dim("Pick the function you observed, then confirm. Nothing is saved as verified without your confirmation.")
                    RemoteButton.entries.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { b ->
                                FilterChip(selected = target == b, onClick = { target = b }, label = { Text(b.label, fontSize = 11.sp, maxLines = 1) }, modifier = Modifier.weight(1f))
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = holdWorks, onCheckedChange = { holdWorks = it })
                        Text("Holding repeats the effect (tested)", color = Pal.Text, fontSize = 13.sp)
                    }
                    OutlinedButton(onClick = { vm.holdTestPending() }) { Text("Run 2 s hold test") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.recordResult(target, true, holdWorks); holdWorks = false }) { Text("Yes – it did ${target.label}") }
                        OutlinedButton(onClick = { vm.recordResult(target, false, false) }) { Text("No reaction") }
                    }
                    TextButton(onClick = vm::dismissPending) { Text("Dismiss without logging") }
                }
            }

            // ---- manual candidate ----
            Section("Manual candidate") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IrProtocol.entries.forEach { p ->
                        FilterChip(selected = proto == p, onClick = { proto = p }, label = { Text(if (p == IrProtocol.NEC_EXT) "NEC ext" else p.name) })
                    }
                }
                OutlinedTextField(carrierText, { carrierText = it }, label = { Text("Carrier Hz (NEC: blank = default)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (proto == IrProtocol.RAW) {
                    OutlinedTextField(rawText, { rawText = it }, label = { Text("Durations µs, comma separated, mark first") }, modifier = Modifier.fillMaxWidth())
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(addrText, { addrText = it }, label = { Text(if (proto == IrProtocol.NEC) "Address (hex 00–FF)" else "Address (hex, 16-bit)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(cmdText, { cmdText = it }, label = { Text("Command (hex)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                manualErrors.forEach { Text(it, color = Pal.Red, fontSize = 12.sp) }
                Button(onClick = {
                    when (val r = CommandDraft(proto, addrText, cmdText, rawText, carrierText).build(RemoteButton.POWER, null)) {
                        is CommandDraft.Result.Ok -> {
                            manualErrors = emptyList()
                            vm.sendCandidate(r.command.copy(commandId = "candidate", buttonName = "", source = "manual"))
                        }
                        is CommandDraft.Result.Invalid -> manualErrors = r.errors
                    }
                }) { Text("Transmit candidate") }
            }

            // ---- sweep ----
            Section("NEC sweep (8-bit address)") {
                Dim("Sends every address/command pair in order. Watch and listen to the soundbar. When anything happens, press \"Something happened\" and re-test the most recent codes one by one. A full sweep is 65,536 codes (roughly 4 h at 150 ms, including transmit time); start at address 00.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(sweepFrom, { sweepFrom = it }, label = { Text("From (AACC hex)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(sweepTo, { sweepTo = it }, label = { Text("To (AACC hex)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(sweepDelay, { sweepDelay = it }, label = { Text("ms/code") }, singleLine = true, modifier = Modifier.weight(0.8f))
                }
                val s = ui.sweep
                Dim("Carrier for the sweep: ${ui.defaultCarrierHz} Hz (change in Settings › IR hardware)")
                if (s.total > 0) {
                    LinearProgressIndicator(progress = { (s.sent.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Dim("Sent ${s.sent}/${s.total} · current ${s.current?.hex() ?: "–"}")
                }
                s.message?.let { Dim(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!s.running) {
                        Button(onClick = {
                            val from = Hex.parse(sweepFrom) ?: 0
                            val to = Hex.parse(sweepTo) ?: 0xFFFF
                            vm.startSweep(from, to, (sweepDelay.toLongOrNull() ?: 150L).coerceAtLeast(80L))
                        }) { Text("Start sweep") }
                        s.current?.let { cur ->
                            OutlinedButton(onClick = {
                                vm.startSweep(cur.index + 1, Hex.parse(sweepTo) ?: 0xFFFF, (sweepDelay.toLongOrNull() ?: 150L).coerceAtLeast(80L))
                            }) { Text("Resume") }
                        }
                    } else {
                        Button(onClick = vm::stopSweep) { Text("Something happened – pause") }
                    }
                }
                if (!s.running && s.history.isNotEmpty()) {
                    Dim("Most recent codes (oldest first). Re-send each and watch:")
                    s.history.forEach { c: Candidate ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.hex(), color = Pal.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { vm.sendNecCandidate(c) }) { Text("Send") }
                        }
                    }
                }
            }

            // ---- matrix ----
            Section("Test matrix (${ui.tests.size})") {
                if (ui.tests.isEmpty()) Dim("No tests recorded yet.")
                ui.tests.takeLast(30).reversed().forEach {
                    Dim("${it.button} | ${it.candidate} | tx=${it.transmitted} | ${it.response} | verified=${it.verified}")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
