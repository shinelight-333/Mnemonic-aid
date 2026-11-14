package ru.myaid.planner

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF435D8B), onPrimary = Color.White,
    primaryContainer = Color(0xFFEDF1F8), onPrimaryContainer = Color(0xFF233143),
    background = Color(0xFFF8F7F3), onBackground = Color(0xFF233143),
    surface = Color.White, onSurface = Color(0xFF233143),
    surfaceVariant = Color(0xFFF0F1F3), onSurfaceVariant = Color(0xFF596574),
    error = Color(0xFFA33F3C), errorContainer = Color(0xFFFBECEB),
    onErrorContainer = Color(0xFFA33F3C), outlineVariant = Color(0xFFE4E6E9),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFAEC8F6), onPrimary = Color(0xFF172C49),
    primaryContainer = Color(0xFF2A374C), onPrimaryContainer = Color(0xFFEDF1F6),
    background = Color(0xFF191D22), onBackground = Color(0xFFEDF1F6),
    surface = Color(0xFF242A32), onSurface = Color(0xFFEDF1F6),
    surfaceVariant = Color(0xFF303741), onSurfaceVariant = Color(0xFFB3BFCE),
    error = Color(0xFFFFBBB5), errorContainer = Color(0xFF482A2C),
    onErrorContainer = Color(0xFFFFBBB5), outlineVariant = Color(0xFF39414D),
)

@Composable
fun MyDayTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
