package com.zaid.platinumm50remote.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.RemoteButton
import com.zaid.platinumm50remote.domain.TransportKind
import com.zaid.platinumm50remote.transport.TransportStatus

private enum class KeyStatus { VERIFIED, UNVERIFIED, NO_CODE }

@Composable
fun RemoteKey(
    command: IrCommand?,
    modifier: Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    brush: Brush = Pal.KeyBrush,
    label: String? = null,
    glyph: GlyphKind? = null,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    val status = when {
        command == null || !command.hasCode -> KeyStatus.NO_CODE
        !command.verified -> KeyStatus.UNVERIFIED
        else -> KeyStatus.VERIFIED
    }
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, label = "keyScale")
    val haptic = LocalHapticFeedback.current
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    val contentColor = if (status == KeyStatus.NO_CODE) Pal.TextDim.copy(alpha = 0.6f) else Pal.Text
    val borderColor = when {
        pressed -> Pal.Amber
        status == KeyStatus.NO_CODE -> Pal.Border.copy(alpha = 0.5f)
        else -> Pal.Border
    }

    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(brush, shape)
            .border(1.dp, borderColor, shape)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    pressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    press()
                    try { tryAwaitRelease() } finally { pressed = false; release() }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        if (glyph != null) Glyph(glyph, contentColor) else Text(label ?: "", color = contentColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        when (status) {
            KeyStatus.UNVERIFIED -> Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(6.dp).background(Pal.Amber, CircleShape))
            KeyStatus.NO_CODE -> Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(6.dp).border(1.dp, Pal.TextDim, CircleShape))
            KeyStatus.VERIFIED -> Unit
        }
    }
}

@Composable
fun RemoteScreen(vm: MainViewModel, onSettings: () -> Unit) {
    val ui by vm.ui.collectAsStateCompat()

    @Composable
    fun Key(b: RemoteButton, modifier: Modifier, label: String? = null, glyph: GlyphKind? = null, brush: Brush = Pal.KeyBrush, shape: Shape = RoundedCornerShape(16.dp)) {
        RemoteKey(ui.commands[b], modifier, shape, brush, label ?: b.label, glyph, { vm.onPress(b) }, { vm.onRelease(b) })
    }

    @Composable
    fun Pair2(l: RemoteButton, r: RemoteButton, lLabel: String? = null, rLabel: String? = null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key(l, Modifier.weight(1f).height(52.dp), lLabel)
            Key(r, Modifier.weight(1f).height(52.dp), rLabel)
        }
    }

    Column(
        Modifier.fillMaxSize().background(Pal.Bg).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ---- header ----
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PLATINUM M50", color = Pal.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                val kind = if (ui.activeKind == TransportKind.DIRECT_IR) "DIRECT IR" else "BLE BRIDGE"
                val s = ui.activeStatus
                val dot = when (s) { is TransportStatus.Ready, is TransportStatus.Connected -> Pal.Green; is TransportStatus.Connecting -> Pal.Amber; else -> Pal.Red }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(dot, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text("$kind · ${statusText(s)}", color = Pal.TextDim, fontSize = 12.sp)
                }
            }
            Icon(
                Icons.Default.Settings, "Settings", tint = Pal.Text,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onSettings).padding(10.dp),
            )
        }
        Text(
            ui.lastTx ?: " ", color = Pal.TextDim, fontSize = 11.sp, maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        )
        val banner = when {
            ui.activeKind == TransportKind.DIRECT_IR && !ui.hasIr ->
                "No IR emitter on this phone – open Settings › Communication mode and use the Bluetooth IR bridge."
            !ui.activeStatus.isUsable -> ui.reconnectNote ?: statusText(ui.activeStatus)
            else -> ui.reconnectNote
        }
        if (banner != null) {
            Text(banner, color = Pal.Amber, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
        }

        // ---- remote body ----
        Column(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(28.dp)).background(Pal.Surface)
                .border(1.dp, Pal.Border, RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Key(RemoteButton.POWER, Modifier.width(76.dp).height(44.dp), glyph = GlyphKind.POWER, brush = Pal.RedBrush)
                Key(RemoteButton.MUTE, Modifier.width(76.dp).height(44.dp), brush = Pal.GreenBrush)
            }
            Pair2(RemoteButton.PAIR, RemoteButton.INPUT)
            Pair2(RemoteButton.LUM, RemoteButton.RESET)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Key(RemoteButton.REPEAT, Modifier.size(width = 56.dp, height = 40.dp), glyph = GlyphKind.REPEAT)
                Key(RemoteButton.STOP, Modifier.size(width = 56.dp, height = 40.dp), glyph = GlyphKind.STOP)
            }
            // ---- circular pad ----
            Box(
                Modifier.size(210.dp).clip(CircleShape).background(Pal.KeyBrush, CircleShape).border(1.dp, Pal.Border, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Key(RemoteButton.VOL_UP, Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(width = 80.dp, height = 44.dp), brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
                Key(RemoteButton.VOL_DOWN, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(width = 80.dp, height = 44.dp), brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
                Key(RemoteButton.PREVIOUS, Modifier.align(Alignment.CenterStart).padding(start = 8.dp).size(52.dp), glyph = GlyphKind.PREV, brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)), shape = CircleShape)
                Key(RemoteButton.NEXT, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).size(52.dp), glyph = GlyphKind.NEXT, brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)), shape = CircleShape)
                Key(RemoteButton.PLAY_PAUSE, Modifier.size(84.dp), glyph = GlyphKind.PLAY_PAUSE, shape = CircleShape)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Key(RemoteButton.MINUS_10, Modifier.size(48.dp), shape = CircleShape)
                Key(RemoteButton.PLUS_10, Modifier.size(48.dp), shape = CircleShape)
            }
            Pair2(RemoteButton.TREBLE_DOWN, RemoteButton.TREBLE_UP)
            Pair2(RemoteButton.BASS_DOWN, RemoteButton.BASS_UP)
            Pair2(RemoteButton.MUSIC, RemoteButton.MOVIE)
            Pair2(RemoteButton.NEWS, RemoteButton.THREE_D)
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "● unverified code    ○ no code yet    ·  ${ui.verifiedCount}/${RemoteButton.entries.size} verified",
            color = Pal.TextDim, fontSize = 10.sp,
        )
        Text("ENGINEERED BY ZAID", color = Pal.TextDim.copy(alpha = 0.7f), fontSize = 10.sp, letterSpacing = 3.sp, modifier = Modifier.padding(vertical = 6.dp))
    }
}

fun statusText(s: TransportStatus): String = when (s) {
    is TransportStatus.Unavailable -> s.reason
    is TransportStatus.Error -> s.message
    is TransportStatus.Connected -> "connected to ${s.name}"
    else -> s.label
}
