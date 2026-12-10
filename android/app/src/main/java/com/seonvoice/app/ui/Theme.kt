package com.seonvoice.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val bg = Color(0xFF0B0D11)
    val panel = Color(0xFF0F1115)
    val grid = Color(0xFF232733)
    val gridStrong = Color(0xFF343A4A)
    val text = Color(0xFF9AA3B5)
    val textStrong = Color(0xFFE6E9EF)
    val good = Color(0xFF3CCF8E)
    val warn = Color(0xFFF2C14E)
    val bad = Color(0xFFEF5B5B)
    val accent = Color(0xFF5AA9FF)
    val formant = Color(0xFFFF8A3D)
    val barFuture = Color(0xFF56607A)
    val barPast = Color(0xFF3A4152)
}

fun centsColor(cents: Double): Color = when {
    kotlin.math.abs(cents) <= 10 -> Palette.good
    kotlin.math.abs(cents) <= 25 -> Palette.warn
    else -> Palette.bad
}

@Composable
fun SeonVoiceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.accent,
            onPrimary = Color(0xFF06101E),
            background = Palette.bg,
            surface = Palette.panel,
            onSurface = Palette.textStrong,
            onBackground = Palette.textStrong,
            surfaceVariant = Color(0xFF1A1E27),
            onSurfaceVariant = Palette.text,
        ),
        content = content,
    )
}
