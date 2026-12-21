package com.geosoftbr.velocimetro.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Vel {
    val acc = Color(0xFF38E1A0)
    val warn = Color(0xFFFFB020)
    val bad = Color(0xFFFF4D4D)
    val dim = Color(0xFF7C8790)
    val line = Color(0xFF1C2226)
    val panel = Color(0xFF111619)
}

@Composable
fun VelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Vel.acc, onPrimary = Color(0xFF002200), background = Color.Black, surface = Color(0xFF0D1114),
            onSurface = Color.White, onBackground = Color.White,
            secondaryContainer = Color(0xFF14513B), onSecondaryContainer = Color.White,
        ),
        content = content,
    )
}
