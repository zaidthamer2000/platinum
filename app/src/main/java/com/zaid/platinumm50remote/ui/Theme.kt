package com.zaid.platinumm50remote.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object Pal {
    val Bg = Color(0xFF0B0B0D)
    val Surface = Color(0xFF16161A)
    val KeyTop = Color(0xFF2A2A30)
    val KeyBottom = Color(0xFF1B1B1F)
    val Border = Color(0xFF3A3A42)
    val Text = Color(0xFFE6E6EA)
    val TextDim = Color(0xFF8E8E98)
    val Red = Color(0xFFD32F3A)
    val RedDark = Color(0xFF8E1B24)
    val Green = Color(0xFF2E9E57)
    val GreenDark = Color(0xFF1B6636)
    val Amber = Color(0xFFE0A030)
    val KeyBrush = Brush.verticalGradient(listOf(KeyTop, KeyBottom))
    val RedBrush = Brush.verticalGradient(listOf(Red, RedDark))
    val GreenBrush = Brush.verticalGradient(listOf(Green, GreenDark))
}

@Composable
fun M50Theme(content: @Composable () -> Unit) {
    // The design is intentionally dark-only (matches the physical black remote).
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Pal.Bg, surface = Pal.Surface, onBackground = Pal.Text, onSurface = Pal.Text,
            primary = Pal.Amber, onPrimary = Color.Black, secondary = Pal.Green, error = Pal.Red,
            surfaceVariant = Pal.KeyBottom, onSurfaceVariant = Pal.TextDim, outline = Pal.Border,
        ),
        content = content,
    )
}
