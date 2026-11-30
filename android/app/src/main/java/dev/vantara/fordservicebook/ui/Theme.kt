package dev.vantara.fordservicebook.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Blue = Color(0xFF003478)
private val BlueLight = Color(0xFF8AB4FF)

private val Light = lightColorScheme(
    primary = Blue, onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E2FF), onPrimaryContainer = Color(0xFF001A43),
    secondary = Color(0xFF5B6470), secondaryContainer = Color(0xFFE3E7EC),
    background = Color(0xFFF6F7F9), surface = Color.White, surfaceVariant = Color(0xFFEEF0F3),
)
private val Dark = darkColorScheme(
    primary = BlueLight, onPrimary = Color(0xFF002E6A),
    primaryContainer = Color(0xFF00448F), onPrimaryContainer = Color(0xFFD8E2FF),
    secondary = Color(0xFF9AA4B0), secondaryContainer = Color(0xFF2E3640),
    background = Color(0xFF101418), surface = Color(0xFF15191E), surfaceVariant = Color(0xFF1F252C),
)

@Composable
fun FordTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
