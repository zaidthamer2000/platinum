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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaid.platinumm50remote.domain.CommandDraft
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrProtocol
import com.zaid.platinumm50remote.domain.RemoteButton

@Composable
fun CommandsScreen(vm: MainViewModel, onBack: () -> Unit, onTest: () -> Unit) {
    val ui by vm.ui.collectAsStateCompat()
    var editing by remember { mutableStateOf<RemoteButton?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportToUri(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.stageImport(uri)
    }

    Column(Modifier.fillMaxSize().background(Pal.Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Pal.Text) }
            Text("Commands", color = Pal.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Section("Backup") {
                Dim("Export writes the whole database as JSON. Import validates every entry first; invalid entries are rejected, never stored.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { exportLauncher.launch("platinum_m50_commands.json") }) { Text("Export file") }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("Import file") }
                }
            }
            Section("Buttons (${ui.verifiedCount}/${RemoteButton.entries.size} verified)") {
                RemoteButton.entries.forEach { b ->
                    val c = ui.commands[b]
                    val badge = when {
                        c == null || !c.hasCode -> "NO CODE"
                        c.verified -> "VERIFIED"
                        else -> "UNVERIFIED"
                    }
                    Row(Modifier.fillMaxWidth().clickable { editing = b }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(b.label, color = Pal.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Dim(c?.describe() ?: "no code")
                        }
                        Text(badge, color = if (c?.verified == true) Pal.Green else if (c?.hasCode == true) Pal.Amber else Pal.TextDim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    editing?.let { b ->
        EditDialog(b, ui.commands[b], vm, onClose = { editing = null }, onTest = onTest)
    }

    ui.importPreview?.let { p ->
        AlertDialog(
            onDismissRequest = vm::cancelImport,
            title = { Text("Import commands") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${p.acceptedCount} valid entr${if (p.acceptedCount == 1) "y" else "ies"}, ${p.claimedVerified} marked verified in the file, ${p.rejected.size} rejected.")
                    p.rejected.take(5).forEach { Text("• $it", fontSize = 12.sp, color = Pal.Red) }
                    Spacer(Modifier.height(8.dp))
                    Text("\"Restore\" keeps verified flags from your own backup. \"Unverified\" imports everything as a candidate you must re-test on the soundbar.", fontSize = 12.sp)
                }
            },
            confirmButton = {
                Column {
                    TextButton(onClick = { vm.confirmImport(true) }, enabled = p.acceptedCount > 0) { Text("Restore backup (keep verified)") }
                    TextButton(onClick = { vm.confirmImport(false) }, enabled = p.acceptedCount > 0) { Text("Import as unverified") }
                    TextButton(onClick = vm::cancelImport) { Text("Cancel") }
                }
            },
        )
    }
}

@Composable
private fun EditDialog(button: RemoteButton, existing: IrCommand?, vm: MainViewModel, onClose: () -> Unit, onTest: () -> Unit) {
    val init = remember(button) { CommandDraft.from(existing) }
    var proto by remember(button) { mutableStateOf(init.protocol) }
    var addr by remember(button) { mutableStateOf(init.address) }
    var cmd by remember(button) { mutableStateOf(init.command) }
    var raw by remember(button) { mutableStateOf(init.raw) }
    var carrier by remember(button) { mutableStateOf(init.carrier) }
    var repeat by remember(button) { mutableStateOf(init.repeat) }
    var errors by remember(button) { mutableStateOf<List<String>>(emptyList()) }

    fun draft() = CommandDraft(proto, addr, cmd, raw, carrier, repeat)

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(button.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (existing?.verified == true) "Currently VERIFIED. Changing the signal makes it unverified until you test it again."
                    else "Edits are saved as unverified candidates. Only a physical test can verify.",
                    fontSize = 12.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = proto == null, onClick = { proto = null }, label = { Text("No code") })
                    FilterChip(selected = proto == IrProtocol.NEC, onClick = { proto = IrProtocol.NEC }, label = { Text("NEC") })
                    FilterChip(selected = proto == IrProtocol.NEC_EXT, onClick = { proto = IrProtocol.NEC_EXT }, label = { Text("NEC ext") })
                    FilterChip(selected = proto == IrProtocol.RAW, onClick = { proto = IrProtocol.RAW }, label = { Text("RAW") })
                }
                if (proto != null) {
                    if (proto == IrProtocol.RAW) {
                        OutlinedTextField(raw, { raw = it }, label = { Text("Durations µs, comma separated, mark first") }, modifier = Modifier.fillMaxWidth())
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(addr, { addr = it }, label = { Text("Address (hex)") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(cmd, { cmd = it }, label = { Text("Command (hex)") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                    OutlinedTextField(carrier, { carrier = it }, label = { Text("Carrier Hz (NEC: blank = default)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(repeat, { repeat = it }, label = { Text("Repeat: NONE, NEC_STD or RAW:…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                errors.forEach { Text("• $it", color = Pal.Red, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    when (val r = vm.testEdited(button, draft())) {
                        is CommandDraft.Result.Ok -> if (r.command.hasCode) { onClose(); onTest() }
                        is CommandDraft.Result.Invalid -> errors = r.errors
                    }
                }) { Text("Test") }
                TextButton(onClick = {
                    when (val r = vm.saveCommandEdit(button, draft())) {
                        is CommandDraft.Result.Ok -> onClose()
                        is CommandDraft.Result.Invalid -> errors = r.errors
                    }
                }) { Text("Save") }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
