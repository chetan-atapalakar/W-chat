package com.wchat.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val WChatColors = lightColorScheme(
    primary = Color(0xFF171717),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF5D5D5D),
    background = Color(0xFFFAFAF8),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF171717),
    onSurfaceVariant = Color(0xFF666666),
    error = Color(0xFFB3261E)
)

@Composable
fun WChatTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = WChatColors, content = content)
}
