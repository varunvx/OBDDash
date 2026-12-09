package com.obddash.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkFallback = darkColorScheme(
    primary = Color(0xFF7DD3FC),
    onPrimary = Color(0xFF00344A),
    primaryContainer = Color(0xFF004C6A),
    onPrimaryContainer = Color(0xFFC6E7FF),
    secondary = Color(0xFFB5C9D7),
    background = Color(0xFF0F1417),
    surface = Color(0xFF0F1417),
    surfaceContainer = Color(0xFF1B2023),
    surfaceContainerHigh = Color(0xFF252B2E),
)

private val LightFallback = lightColorScheme(
    primary = Color(0xFF00658B),
    primaryContainer = Color(0xFFC6E7FF),
    onPrimaryContainer = Color(0xFF001E2D),
)

/** Status colours that stay readable on both themes, beside the Material scheme. */
@Immutable
data class StatusColors(val good: Color, val warn: Color, val bad: Color)

val LocalStatus = staticCompositionLocalOf { StatusColors(Color(0xFF4CAF50), Color(0xFFFFB300), Color(0xFFE53935)) }

@Composable
fun ObdTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme: ColorScheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkFallback
        else -> LightFallback
    }
    val status = if (dark) StatusColors(Color(0xFF81C784), Color(0xFFFFD54F), Color(0xFFEF9A9A))
    else StatusColors(Color(0xFF2E7D32), Color(0xFFB26A00), Color(0xFFC62828))
    androidx.compose.runtime.CompositionLocalProvider(LocalStatus provides status) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
